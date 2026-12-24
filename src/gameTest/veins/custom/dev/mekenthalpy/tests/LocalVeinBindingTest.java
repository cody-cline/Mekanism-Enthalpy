package dev.mekenthalpy.tests;

import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.miner.MinerBridge;
import dev.mekenthalpy.miner.VeinLedger;
import dev.mekenthalpy.miner.VeinResonatorItem;
import dev.mekenthalpy.miner.VeinSources;
import dev.mekenthalpy.miner.VirtualMining;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tile.machine.TileEntityDigitalMiner;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpyveinqa")
@PrefixGameTestTemplate(false)
public final class LocalVeinBindingTest {
    private static final BlockPos POS = new BlockPos(2, 1, 2);
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    private static TileEntityDigitalMiner miner(GameTestHelper test, ServerPlayer owner) {
        test.setBlock(POS, MekanismBlocks.DIGITAL_MINER.get());
        var tile = (TileEntityDigitalMiner) test.getBlockEntity(POS);
        tile.setOwnerUUID(owner.getUUID());
        test.assertTrue(MachineUpgrades.installComponent(tile, EnthalpyItems.RESONANT_INTEGRAL_COMPONENT.toStack())
                == MachineUpgrades.InstallResult.INSTALLED, "Local requires only the resonant integral");
        return tile;
    }

    private static ItemStack bind(GameTestHelper test, ServerPlayer player, BlockPos at, int count) {
        var world = player.serverLevel();
        var before = world.getBlockState(at);
        world.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
        player.setPos(at.getCenter());
        var part = EnthalpyItems.VEIN_RESONATOR.toStack(count);
        player.setItemInHand(HAND, part);
        try {
            var item = EnthalpyItems.VEIN_RESONATOR.get();
            var wheel = item.getRadialData(part);
            test.assertTrue(wheel.fromNetworkRepresentation(-1) == null && wheel.fromNetworkRepresentation(100_000) == null,
                    "Undeclared radial choices carry no authority");
            test.assertTrue(item.survey(player, HAND, at) && part.getCount() == 1, "Bind one local resonator");
            var binding = VeinLedger.get(world).lookup(VeinResonatorItem.token(part));
            test.assertTrue(!binding.remote() && binding.provider().equals(VeinSources.MKE) && binding.pos().equals(at),
                    "An uninstalled IE provider cannot take over this MKE card");
            return part;
        } finally {
            world.setBlockAndUpdate(at, before);
        }
    }

    private static void install(GameTestHelper test, TileEntityDigitalMiner tile, ItemStack part) {
        test.assertTrue(MachineUpgrades.installAugment(tile, 0, part) == MachineUpgrades.InstallResult.INSTALLED
                && part.isEmpty() && MinerBridge.of(tile).virtual() && !tile.isRunning(), "Arm a bound card without starting");
    }

    @GameTest(template = "phase2", batch = "localCardEdge", timeoutTicks = 140)
    public static void boundaryIgnoresHeightAndUsesTheBoundRegionAfterReload(GameTestHelper test) {
        ServerLevel world = test.getLevel();
        var owner = MinerOwner.create(test);
        var tile = miner(test, owner);
        var origin = tile.getBlockPos();
        int x = Math.floorMod(origin.getX(), 64);
        var point = origin.offset(x < 32 ? -16 : 16, 96, 0);
        var part = bind(test, owner, point, 3);
        test.assertTrue(owner.getInventory().countItem(EnthalpyItems.VEIN_RESONATOR.get()) == 3
                && owner.getInventory().items.stream().filter(s -> s.is(EnthalpyItems.VEIN_RESONATOR.get())
                && VeinResonatorItem.token(s) == null).mapToInt(ItemStack::getCount).sum() == 2, "Two blank cards remain");
        install(test, tile, part);
        var info = MinerBridge.of(tile).snapshot();
        test.assertTrue(info.source().bound() && !info.remote() && !info.source().switchable()
                && info.target().endsWith(point.toShortString()) && info.energy() == 16_000,
                "A 16-block horizontal link is local even 96 blocks up " + info);
        var saved = tile.saveWithFullMetadata(world.registryAccess());
        var restored = (TileEntityDigitalMiner) BlockEntity.loadStatic(origin, tile.getBlockState(), saved, world.registryAccess());
        world.setBlockEntity(restored);
        restored.getEnergyContainer().setEnergy(16_000);
        restored.start();
        test.runAfterDelay(12, () -> {
            var current = MinerBridge.of(restored);
            restored.stop();
            test.assertTrue(restored.getEnergyContainer().isEmpty() && current.paid() == 0 && current.snapshot().source().bound()
                    && restored.getInventorySlots(null).stream().anyMatch(slot -> slot.getStack().is(Items.RAW_IRON)),
                    "Produce one real local batch for 4,000 J");
            test.assertTrue(!current.control(owner, VirtualMining.Action.SOURCE), "A bound machine cannot silently change its source");
            var original = MachineUpgrades.removeAugment(restored, 0);
            test.assertTrue(VeinLedger.get(world).lookup(VeinResonatorItem.token(original)).pos().equals(point), "Preserve the original card");
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "localCardLimits", timeoutTicks = 100)
    public static void neverChargeOutsideTheCircleOrInAnotherDimension(GameTestHelper test) {
        var owner = MinerOwner.create(test);
        var tile = miner(test, owner);
        var loc = tile.getBlockPos();
        var state = MinerBridge.of(tile);
        install(test, tile, bind(test, owner, loc.offset(16, 3, 1), 1));
        test.assertTrue(state.status().equals("local_distance") && state.snapshot().outsideRange()
                        && state.snapshot().source().horizontalSquared() == 257,
                "16,1 must not count as inside the circle, with a visible warning and exact distance");
        tile.getEnergyContainer().setEnergy(12000);
        tile.start();
        test.assertTrue(!tile.isRunning() && state.snapshot().outsideRange(), "Reject start and keep the range warning");
        test.runAfterDelay(10, () -> {
            tile.stop();
            test.assertTrue(tile.getEnergyContainer().getEnergy() == 12000 && state.paid() == 0, "No distant local charge");
            MachineUpgrades.removeAugment(tile, 0);
            var nether = test.getLevel().getServer().getLevel(Level.NETHER);
            var visitor = new FakePlayer(nether, owner.getGameProfile());
            install(test, tile, bind(test, visitor, new BlockPos(loc.getX(), 73, loc.getZ()), 1));
            test.assertTrue(state.snapshot().status().equals("local_dimension"), "Same X/Z in the Nether is not local");
            tile.start();
            test.runAfterDelay(10, () -> {
                tile.stop();
                test.assertTrue(tile.getEnergyContainer().getEnergy() == 12000 && state.paid() == 0
                        && tile.getInventorySlots(null).stream().allMatch(slot -> slot.isEmpty()), "No cross-dimensional local charge");
                test.succeed();
            });
        });
    }
}
