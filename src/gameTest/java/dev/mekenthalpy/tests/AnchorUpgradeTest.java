package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.miner.MinerBridge;
import dev.mekenthalpy.miner.VirtualMining;

import java.util.ArrayList;
import java.util.Set;
import java.util.stream.Stream;

import mekanism.api.Upgrade;
import mekanism.common.content.miner.MinerItemStackFilter;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.machine.TileEntityDigitalMiner;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ForcedChunksSavedData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.world.chunk.ForcedChunkManager;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The anchor upgrade keeps chunks loaded when nobody is near, and lets go of them again. */
@GameTestHolder("mekenthalpyboostqa")
@PrefixGameTestTemplate(false)
public final class AnchorUpgradeTest {
    private enum End {TAKE_OUT, BREAK, NEVER_HELD}

    /** One machine in a chunk of its own, far from the others and from the test. */
    private record Site(String name, TileEntityMekanism machine, BlockPos pos, ChunkPos chunk, End end) {
    }

    @GameTest(template = "phase2", batch = "anchorUpgrade", timeoutTicks = 600)
    public static void anchorsHoldTheirChunksUntilTheyAreGone(GameTestHelper test) {
        var level = test.getLevel();
        var player = InnovationEquipmentTest.player(test);
        var anchored = BuiltInRegistries.BLOCK.stream().filter(block -> supportsAnchor(test, block)).toList();
        test.setBlock(new BlockPos(1, 2, 1), Blocks.AIR);
        test.assertTrue(Set.copyOf(anchored).equals(Set.of(MekanismBlocks.DIGITAL_MINER.get(), MekanismBlocks.TELEPORTER.get(), MekanismBlocks.QUANTUM_ENTANGLOPORTER.get())),
                "Anchors fit in " + anchored);

        var sites = new ArrayList<Site>();
        for (var block : anchored) {
            for (var end : End.values()) sites.add(site(test, sites.size(), block, end));
        }
        var virtual = site(test, sites.size(), MekanismBlocks.DIGITAL_MINER.get(), End.TAKE_OUT);
        sites.add(virtual);
        // Holds its chunk with power instead of an anchor.
        var stabilizer = site(test, sites.size(), MekanismBlocks.DIMENSIONAL_STABILIZER.get(), End.BREAK);
        stabilizer.machine.getComponent().addUpgrades(Upgrade.ENERGY, 8);
        sites.add(stabilizer);
        for (var site : sites) {
            if (site.end != End.NEVER_HELD && site != stabilizer) site.machine.getComponent().addUpgrades(Upgrade.ANCHOR, 1);
            if (site.machine instanceof TileEntityDigitalMiner miner && site != virtual) dig(miner);
        }
        var miner = (TileEntityDigitalMiner) virtual.machine;
        miner.setOwnerUUID(player.getUUID());
        AddonPowerTest.component(test, miner, EnthalpyItems.STELLAR_INTEGRAL_COMPONENT.toStack());
        AddonPowerTest.fillSpeedSlots(test, miner);
        AddonPowerTest.augment(test, miner, 0, EnthalpyItems.VEIN_RESONATOR.toStack());
        test.assertTrue(MinerBridge.of(miner).control(player, VirtualMining.Action.MODE) && MinerBridge.of(miner).virtual(), "Virtual mining with an anchor");
        // Everything the vein has, whatever is below this spot.
        miner.toggleInverse();
        miner.start();

        test.onEachTick(() -> sites.forEach(site -> site.machine.getEnergyContainers(null).forEach(buffer -> buffer.setEnergy(buffer.getMaxEnergy()))));
        test.startSequence().thenWaitUntil(() -> {
            for (var site : sites) {
                test.assertTrue(level.isPositionEntityTicking(site.pos) && forced(saved(level), site.chunk) == (site.end != End.NEVER_HELD),
                        site.name + " has a ticket: " + forced(saved(level), site.chunk));
            }
        }).thenExecute(() -> {
            for (var site : sites) level.setChunkForced(site.chunk.x, site.chunk.z, false);
        }).thenWaitUntil(() -> {
            for (var site : sites) test.assertTrue(site.end != End.NEVER_HELD || !loaded(level, site), site.name + " stays loaded without an anchor");
        }).thenExecuteAfter(90, () -> {
            var stored = ForcedChunksSavedData.load(saved(level).save(new CompoundTag(), level.registryAccess()), level.registryAccess());
            // What NeoForge does when it loads the world, including Mekanism's own check of every ticket.
            ForcedChunkManager.reinstatePersistentChunks(level, stored);
            for (var site : sites) {
                boolean held = site.end != End.NEVER_HELD;
                test.assertTrue(loaded(level, site) == held && level.isPositionEntityTicking(site.pos) == held, site.name + " is loaded: " + loaded(level, site));
                test.assertTrue(forced(stored, site.chunk) == held, site.name + " has a ticket after a restart: " + !held);
                if (!(site.machine instanceof TileEntityDigitalMiner digger)) continue;
                var next = new ChunkPos(site.chunk.x + 1, site.chunk.z);
                int mined = count(digger);
                LogUtils.getLogger().info("MKE_ANCHOR {} mined {} items, holds the chunk it digs in: {}", site.name, mined, forced(saved(level), next));
                if (site == virtual) test.assertTrue(mined > 0 && !forced(saved(level), next), "Virtual mining goes on while nobody is near: " + mined);
                else test.assertTrue((mined > 0 || !held) && forced(saved(level), next) == held, site.name + " mined " + mined);
            }
            for (var site : sites) {
                if (site.end == End.BREAK) level.destroyBlock(site.pos, false);
                if (site.end == End.TAKE_OUT) takeOut(test, player, site);
            }
        }).thenExecuteAfter(5, () -> {
            for (var site : sites) {
                test.assertTrue(!forced(saved(level), site.chunk) && !forced(saved(level), new ChunkPos(site.chunk.x + 1, site.chunk.z)), site.name + " keeps its ticket");
            }
        }).thenWaitUntil(() -> {
            for (var site : sites) test.assertTrue(!loaded(level, site), site.name + " stays loaded without its anchor");
        }).thenExecute(() -> {
            LogUtils.getLogger().info("MKE_ANCHOR {} sites held and released", sites.size());
            level.getServer().getPlayerList().remove(player);
        }).thenSucceed();
    }

    private static boolean loaded(ServerLevel level, Site site) {
        return level.getChunkSource().hasChunk(site.chunk.x, site.chunk.z);
    }

    private static boolean supportsAnchor(GameTestHelper test, Block block) {
        if (!block.defaultBlockState().hasBlockEntity()) return false;
        var pos = test.absolutePos(new BlockPos(1, 2, 1));
        test.getLevel().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        test.getLevel().setBlockAndUpdate(pos, block.defaultBlockState());
        return test.getLevel().getBlockEntity(pos) instanceof TileEntityMekanism machine && machine.supportsUpgrades() && machine.supportsUpgrade(Upgrade.ANCHOR);
    }

    /** Loads the chunk the way /forceload does, until the test lets go of it. */
    private static Site site(GameTestHelper test, int index, Block block, End end) {
        var level = test.getLevel();
        var home = new ChunkPos(test.absolutePos(BlockPos.ZERO));
        var chunk = new ChunkPos(home.x + 20 + 10 * index, home.z + 20);
        level.setChunkForced(chunk.x, chunk.z, true);
        var pos = new BlockPos(chunk.getMaxBlockX() - 1, test.absolutePos(BlockPos.ZERO).getY() + 1, chunk.getMinBlockZ() + 8);
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        return new Site(BuiltInRegistries.BLOCK.getKey(block).getPath() + " " + end, (TileEntityMekanism) level.getBlockEntity(pos), pos, chunk, end);
    }

    /** Ores in the next chunk, more than the miner can finish during the test. */
    private static void dig(TileEntityDigitalMiner miner) {
        var ores = miner.getBlockPos().offset(4, 3, 0);
        BlockPos.betweenClosed(ores.offset(0, 0, -3), ores.offset(0, 0, 3)).forEach(pos -> miner.getLevel().setBlockAndUpdate(pos, Blocks.IRON_ORE.defaultBlockState()));
        miner.setRadiusFromPacket(5);
        miner.setMinYFromPacket(ores.getY());
        miner.setMaxYFromPacket(ores.getY());
        var filter = new MinerItemStackFilter();
        filter.setItemStack(new ItemStack(Items.IRON_ORE));
        miner.getFilterManager().addFilter(filter);
        miner.start();
    }

    private static int count(TileEntityDigitalMiner miner) {
        return miner.getInventorySlots(null).stream().mapToInt(slot -> slot.getCount()).sum();
    }

    private static void takeOut(GameTestHelper test, ServerPlayer player, Site site) {
        if (site.machine instanceof TileEntityDigitalMiner) {
            UtilityUpgradeTest.take(player, UtilityUpgradeTest.open(player, site.machine), Upgrade.ANCHOR);
            player.closeContainer();
        } else {
            site.machine.getComponent().removeUpgrade(Upgrade.ANCHOR, true);
        }
        test.assertTrue(site.machine.getComponent().getUpgrades(Upgrade.ANCHOR) == 0, site.name + " must give its anchor back");
    }

    private static ForcedChunksSavedData saved(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(ForcedChunksSavedData.factory(), "chunks");
    }

    private static boolean forced(ForcedChunksSavedData data, ChunkPos chunk) {
        var tickets = data.getBlockForcedChunks();
        return Stream.concat(tickets.getChunks().values().stream(), tickets.getTickingChunks().values().stream()).anyMatch(chunks -> chunks.contains(chunk.toLong()));
    }
}
