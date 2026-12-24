package dev.mekenthalpy.tests;

import blusunrize.immersiveengineering.api.excavator.ExcavatorHandler;
import blusunrize.immersiveengineering.api.excavator.MineralVein;
import blusunrize.immersiveengineering.common.items.CoresampleItem;
import blusunrize.immersiveengineering.common.register.IEDataComponents;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.miner.MinerBridge;
import dev.mekenthalpy.miner.VirtualMining;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.List;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tile.machine.TileEntityDigitalMiner;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ColumnPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpyveinqa")
@PrefixGameTestTemplate(false)
public final class ImmersiveMinerTest {
    @GameTest(template = "phase2", batch = "veins", timeoutTicks = 120)
    public static void exactCoreAndRemoteBindingsShareNativeDepletion(GameTestHelper test) {
        // A separate region rule retains the original exact-column, mandatory-core behaviour.
        var world = test.getLevel().getServer().getLevel(Level.END);
        var owner = new FakePlayer(world, MinerOwner.create(test).getGameProfile());
        var pos = new BlockPos(40, 104, 40);
        world.setChunkForced(2, 2, true);
        world.getChunk(pos);
        var mineral = ResourceLocation.parse("immersiveengineering:mineral/galena");
        var vein = new MineralVein(new ColumnPos(pos.getX(), pos.getZ()), mineral, 16);
        var all = ExcavatorHandler.getMineralVeinList().get(world.dimension());
        var previous = List.copyOf(all);
        int cap = ExcavatorHandler.mineralVeinYield;
        test.assertTrue(cap > 2 && vein.getMineral(world) != null, "Use the real finite IE galena recipe");
        // Isolate the fixture from randomly generated veins in this disposable test world.
        all.clear();
        ExcavatorHandler.resetCache();
        ExcavatorHandler.addVein(world.dimension(), vein);
        vein.setDepletion(cap - 2);
        world.setBlockAndUpdate(pos, MekanismBlocks.DIGITAL_MINER.get().defaultBlockState());
        var tile = (TileEntityDigitalMiner) world.getBlockEntity(pos);
        tile.setOwnerUUID(owner.getUUID());
        owner.setPos(pos.getCenter());
        MachineUpgrades.installComponent(tile, EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT.toStack());
        MachineUpgrades.installAugment(tile, 0, EnthalpyItems.VEIN_RESONATOR.toStack());
        for (var entry : java.util.Map.of(1, EnthalpyItems.PARALLEL_MINING_AUGMENT, 2, EnthalpyItems.VEIN_CONSERVATION_AUGMENT,
                3, EnthalpyItems.SILK_EFFICIENCY_AUGMENT, 4, EnthalpyItems.PARALLEL_MINING_AUGMENT).entrySet()) {
            test.assertTrue(MachineUpgrades.installAugment(tile, entry.getKey(), entry.getValue().toStack())
                    == MachineUpgrades.InstallResult.INSTALLED, "Fit the miner's conditional augments");
        }
        var miner = MinerBridge.of(tile);
        test.assertTrue(miner.control(owner, VirtualMining.Action.MODE) && miner.status().equals("core"), "No silent MKE fallback: " + miner.snapshot());
        var sample = new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("immersiveengineering:coresample")).orElseThrow());
        var ores = List.of(new CoresampleItem.VeinSample(mineral, 0, 1, 1));
        sample.set(IEDataComponents.CORESAMPLE.get(), new CoresampleItem.ItemData(
                new CoresampleItem.SamplePosition(world.dimension(), pos.getX() + 1, pos.getZ()), ores, 0));
        owner.setItemInHand(InteractionHand.OFF_HAND, sample);
        test.assertTrue(!miner.control(owner, VirtualMining.Action.READ_CORE), "Reject sample from an adjacent column");
        sample.set(IEDataComponents.CORESAMPLE.get(), new CoresampleItem.ItemData(
                new CoresampleItem.SamplePosition(world.dimension(), pos.getX(), pos.getZ()), ores, 0));
        test.assertTrue(miner.control(owner, VirtualMining.Action.READ_CORE) && sample.getCount() == 1, "Verify but do not consume real IE core");
        tile.toggleSilkTouch();
        tile.toggleAutoPull();
        var view = miner.snapshot();
        test.assertTrue(miner.upgrades().batches() == 3, "Two parallel parts fitted before checking IE's single native attempt");
        test.assertTrue(!view.silkAvailable() && !view.silkApplied() && !tile.getDoPull() && view.energy() == 4000
                && view.effects().batches() == 1 && view.effects().conservation() == 0,
                "IE mineral results must not be reinterpreted as a silk batch");
        tile.getEnergyContainer().setEnergy(4000);
        tile.start();
        // GameTestServer does not tick out-of-structure End block entities reliably. Drive the real
        // MEK ticker here, keeping the normal end-of-tick settlement and all world checks.
        test.onEachTick(() -> {
            if (miner.running()) TileEntityDigitalMiner.tickServer(world, pos, tile.getBlockState(), tile);
        });
        test.runAtTickTime(10, () -> {
            test.assertTrue(vein.getDepletion() == cap - 1 && count(tile) == 1 && tile.getEnergyContainer().isEmpty(),
                    "One bucket for 4000 J including spoil: " + miner.snapshot() + " energy=" + tile.getEnergyContainer().getEnergy()
                            + " loaded=" + world.hasChunkAt(pos) + " world=" + world.getGameTime());
            tile.stop();
            MachineUpgrades.removeAugment(tile, 0);
            var remote = EnthalpyItems.REMOTE_VEIN_RESONATOR.toStack();
            owner.setItemInHand(InteractionHand.MAIN_HAND, remote);
            test.assertTrue(EnthalpyItems.REMOTE_VEIN_RESONATOR.get().survey(owner, InteractionHand.MAIN_HAND, pos), "Bind remote at sampled point");
            MachineUpgrades.installAugment(tile, 0, remote);
            MachineUpgrades.removeAugment(tile, 3);
            test.assertTrue(miner.snapshot().energy() == 6000, "Unmodified same-dimension transfer");
            test.assertTrue(MachineUpgrades.installAugment(tile, 3, EnthalpyItems.REMOTE_EFFICIENCY_AUGMENT.toStack())
                    == MachineUpgrades.InstallResult.INSTALLED, "Install remote efficiency");
            test.assertTrue(miner.snapshot().energy() == 5000 && miner.snapshot().effects().batches() == 1, "Only the transfer surcharge changes");
            MachineUpgrades.removeAugment(tile, 4);
            test.assertTrue(MachineUpgrades.installAugment(tile, 4, EnthalpyItems.REMOTE_EFFICIENCY_AUGMENT.toStack())
                    == MachineUpgrades.InstallResult.INSTALLED, "Stack remote efficiency");
            test.assertTrue(miner.snapshot().energy() == 4500 && miner.snapshot().effects().remoteCost() == 1.125
                    && miner.snapshot().effects().batches() == 1 && miner.snapshot().effects().conservation() == 0,
                    "Two copies reduce only the extra 2000 J to 500 J");
            tile.getEnergyContainer().setEnergy(12000);
            tile.start();
        });
        test.runAtTickTime(27, () -> {
            try {
                test.assertTrue(vein.isDepleted() && vein.getDepletion() == cap && count(tile) == 2
                        && tile.getEnergyContainer().getEnergy() == 7500 && miner.status().equals("exhausted"),
                        "One remote bucket, no further charge, no refill: " + miner.snapshot());
                test.succeed();
            } finally {
                tile.stop();
                world.removeBlock(pos, false);
                world.setChunkForced(2, 2, false);
                all.remove(vein);
                all.addAll(previous);
                ExcavatorHandler.resetCache();
            }
        });
    }

    private static int count(TileEntityDigitalMiner miner) {
        return miner.getInventorySlots(null).stream().mapToInt(slot -> slot.getCount()).sum();
    }
}
