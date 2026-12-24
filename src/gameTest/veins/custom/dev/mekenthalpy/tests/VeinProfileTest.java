package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.miner.MinerBridge;
import dev.mekenthalpy.miner.VeinCatalogue;
import dev.mekenthalpy.miner.VeinLedger;
import dev.mekenthalpy.miner.VeinRules;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.HashSet;
import mekanism.api.Upgrade;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tile.machine.TileEntityDigitalMiner;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpyveinqa")
@PrefixGameTestTemplate(false)
public final class VeinProfileTest {
    @GameTest(template = "phase2", batch = "veinProfiles", timeoutTicks = 900)
    public static void surveysAndRealParallelBatches(GameTestHelper test) {
        var level = test.getLevel();
        var end = level.getServer().getLevel(Level.END);
        var rules = VeinRules.get(end);
        var zone = rules.zone(end);
        var ledger = VeinLedger.get(end);
        var grades = new HashSet<Integer>();
        var companions = new HashSet<String>();
        BlockPos sample = null;
        var snapshot = ledger.save(new CompoundTag(), level.registryAccess());
        for (int i = 0; i < 256; i++) {
            var point = new BlockPos((i - 81) * 64 + 14, 93, 2723);
            boolean loaded = end.hasChunkAt(point);
            var reserve = ledger.region(end, point, rules, zone, false);
            var vein = rules.existing(zone, reserve.layer(false));
            var first = reserve.deposit(rules, vein, false);
            var other = ledger.region(end, point.east(4), rules, zone, false).deposit(rules, vein, false);
            test.assertTrue(first.equals(other) && loaded == end.hasChunkAt(point),
                    "Read-only survey must return the same region without loading a chunk");
            test.assertTrue(reserve.deposit(rules, rules.existing(zone, reserve.layer(true)), false).grade() == 0, "Base layer stays fixed");
            if (rules.profile(vein) == null) {
                test.assertTrue(first.grade() == 0 && first.associate() == null, "Unconfigured recipes stay fixed");
            } else {
                test.assertTrue(first.grade() > 0 && first.associate() != null, "Profile must resolve a grade and companion");
            }
            if (vein.id().getPath().equals("end_profile")) {
                grades.add(first.grade());
                companions.add(first.associate().normal().id().toString());
                sample = point;
            }
        }
        test.assertTrue(snapshot.equals(ledger.save(new CompoundTag(), level.registryAccess())), "Preview created a saved region");
        test.assertTrue(sample != null && grades.size() > 1 && companions.size() > 1, "Independent grades and companions for one vein type");
        var here = new BlockPos(2, 1, 2);
        test.setBlock(here, MekanismBlocks.DIGITAL_MINER.get());
        var owner = MinerOwner.create(test);
        var visitor = new FakePlayer(end, owner.getGameProfile());
        var point = sample;
        var old = end.getBlockState(point);
        var part = EnthalpyItems.REMOTE_VEIN_RESONATOR.toStack();
        try {
            end.setBlockAndUpdate(point, Blocks.STONE.defaultBlockState());
            visitor.setPos(point.getCenter());
            visitor.setItemInHand(InteractionHand.MAIN_HAND, part);
            test.assertTrue(EnthalpyItems.REMOTE_VEIN_RESONATOR.get().survey(visitor, InteractionHand.MAIN_HAND, point), "Bind a varied deposit");
        } finally {
            end.setBlockAndUpdate(point, old);
        }
        var reserve = ledger.region(end, point, rules, zone, false);
        var tile = (TileEntityDigitalMiner) test.getBlockEntity(here);
        tile.setOwnerUUID(owner.getUUID());
        AddonPowerTest.fillSpeedSlots(test, tile);
        tile.getComponent().addUpgrades(Upgrade.ENERGY, 8);
        MachineUpgrades.installComponent(tile, EnthalpyItems.DRAGONSTEEL_INTEGRAL_COMPONENT.toStack());
        MachineUpgrades.installAugment(tile, 0, part);
        MachineUpgrades.installAugment(tile, 1, EnthalpyItems.PARALLEL_MINING_AUGMENT.toStack());
        var state = MinerBridge.of(tile);
        var view = state.snapshot();
        var start = reserve.balance(level.getGameTime(), zone);
        test.assertTrue(view.source().grade() > 0 && view.entries().stream().anyMatch(e -> e.associate()) && view.effects().batches() == 2,
                "Actual machine received grade, companion and two batches");
        test.assertTrue(VeinCatalogue.list(level.getServer()).stream().anyMatch(card -> card.id().getPath().equals("end_profile")
                && card.outputs().stream().anyMatch(y -> y.associate()) && card.outputs().stream().anyMatch(y -> y.min() < y.max())),
                "JEI catalogue exposes bounds and associate candidates");
        int rounds = 8;
        long[] budget = {view.energy() * rounds};
        var energy = tile.getEnergyContainer();
        test.onEachTick(() -> {
            long pay = Math.min(budget[0], energy.getNeeded());
            if (pay > 0) {
                budget[0] -= pay;
                energy.setEnergy(energy.getEnergy() + pay);
            }
        });
        tile.start();
        test.runAfterDelay(view.ticks() * rounds + 18, () -> {
            tile.stop();
            test.assertTrue(budget[0] == 0 && energy.isEmpty() && state.paid() == 0
                    && reserve.balance(level.getGameTime(), zone) == start - 16, "Eight rounds paid and debited exactly");
            for (var entry : view.entries()) {
                int count = tile.getInventorySlots(null).stream().filter(slot -> slot.getStack().is(BuiltInRegistries.ITEM.get(entry.item())))
                        .mapToInt(slot -> slot.getCount()).sum();
                test.assertTrue(count >= 32 * entry.count() && count <= 32 * entry.maximum(), "Real rich output outside range " + entry + " x" + count);
            }
            var rows = ledger.save(new CompoundTag(), level.registryAccess()).getList("regions", Tag.TAG_COMPOUND);
            var key = VeinLedger.Region.at(end, point);
            boolean saved = false;
            for (int i = 0; i < rows.size(); i++) {
                var row = rows.getCompound(i);
                if (row.getString("dimension").equals(key.dimension().toString()) && row.getInt("x") == key.x() && row.getInt("z") == key.z()) {
                    saved = row.getInt("grade") == view.source().grade() && row.getLong("batch_sequence") == 16 && row.contains("associate");
                }
            }
            test.assertTrue(saved, "Persist the grade, companion and 16 committed draws");
            LogUtils.getLogger().info("MKE_PROFILE_OK grades={} companions={} batches=16 energy={}", grades, companions, view.energy() * rounds);
            test.succeed();
        });
    }
}
