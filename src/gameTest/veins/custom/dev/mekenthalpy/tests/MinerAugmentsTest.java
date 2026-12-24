package dev.mekenthalpy.tests;

import static dev.mekenthalpy.item.EnthalpyItems.*;
import static dev.mekenthalpy.upgrade.MachineUpgrades.InstallResult.*;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.menu.MachineAugmentPreview;
import dev.mekenthalpy.miner.MinerBridge;
import dev.mekenthalpy.miner.VeinLedger;
import dev.mekenthalpy.miner.VeinRules;
import dev.mekenthalpy.miner.VirtualMining;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import mekanism.api.Upgrade;
import mekanism.common.block.attribute.Attribute;
import mekanism.common.block.attribute.AttributeHasBounding;
import mekanism.common.config.MekanismConfig;
import mekanism.common.content.miner.MinerItemStackFilter;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tile.machine.TileEntityDigitalMiner;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpyveinqa")
@PrefixGameTestTemplate(false)
public final class MinerAugmentsTest {
    private static final BlockPos POS = new BlockPos(2, 1, 2);

    private static TileEntityDigitalMiner place(GameTestHelper test, BlockPos position, ServerPlayer owner, ItemStack integral) {
        test.setBlock(position, MekanismBlocks.DIGITAL_MINER.get());
        var tile = (TileEntityDigitalMiner) test.getBlockEntity(position);
        tile.setOwnerUUID(owner.getUUID());
        test.assertTrue(MachineUpgrades.installComponent(tile, integral) == INSTALLED, "Install miner integral");
        return tile;
    }

    private static void install(GameTestHelper test, TileEntityDigitalMiner tile, int slot, ItemStack part) {
        var name = part.getHoverName().getString();
        var action = MachineUpgrades.installAugment(tile, slot, part);
        test.assertTrue(action == INSTALLED && part.isEmpty(), "Install exactly one " + name + " in " + slot + ": " + action);
    }

    private static int count(TileEntityDigitalMiner tile, Item item) {
        return tile.getInventorySlots(null).stream().filter(slot -> slot.getStack().is(item)).mapToInt(slot -> slot.getCount()).sum();
    }

    private static ItemStack record(GameTestHelper test, ServerLevel target, ServerPlayer owner, BlockPos pos) {
        var visitor = new FakePlayer(target, owner.getGameProfile());
        var before = target.getBlockState(pos);
        try {
            target.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            visitor.setPos(pos.getCenter());
            var part = REMOTE_VEIN_RESONATOR.toStack();
            visitor.setItemInHand(InteractionHand.MAIN_HAND, part);
            test.assertTrue(REMOTE_VEIN_RESONATOR.get().survey(visitor, InteractionHand.MAIN_HAND, pos), "Bind " + pos);
            return part;
        } finally {
            target.setBlockAndUpdate(pos, before);
        }
    }

    @GameTest(template = "phase2", batch = "minerAugments")
    public static void prerequisitesMachineGateAndRecovery(GameTestHelper test) {
        var player = MinerOwner.create(test);
        var tile = place(test, POS, player, DRAGONSTEEL_INTEGRAL_COMPONENT.toStack());
        var options = new MachineUpgrades.AugmentCatalogue(tile);
        test.assertTrue(options.entries().size() >= 8, "Two resonators, five specialties and the existing ejection augment");
        test.assertTrue(parallelEntry(options).limit() == 3, "Dragonsteel has room for a resonator and three copies");
        var remote = REMOTE_EFFICIENCY_AUGMENT.toStack();
        var parallel = PARALLEL_MINING_AUGMENT.toStack();
        var fortune = MINING_FORTUNE_AUGMENT.toStack();
        test.assertTrue(MachineUpgrades.installAugment(tile, 1, parallel) == AUGMENT_REQUIRED && parallel.getCount() == 1,
                "Parallel operation needs either resonator");
        test.assertTrue(MachineUpgrades.installAugment(tile, MachineUpgrades.EJECTION_SOCKET, fortune) == WRONG_SOCKET
                && fortune.getCount() == 1, "Reserve the ejection socket");
        install(test, tile, 3, VEIN_RESONATOR.toStack());
        test.assertTrue(MachineUpgrades.installAugment(tile, 1, remote) == AUGMENT_REQUIRED && remote.getCount() == 1,
                "A local resonator cannot supply a remote link");
        install(test, tile, 0, parallel);
        install(test, tile, 1, VEIN_CONSERVATION_AUGMENT.toStack());
        test.assertTrue(MachineUpgrades.installAugment(tile, 2, VEIN_RESONATOR.toStack()) == INSTALL_LIMIT,
                "The resonator remains single-instance");
        install(test, tile, 2, PARALLEL_MINING_AUGMENT.toStack());
        var state = MinerBridge.of(tile);
        test.assertTrue(state.upgrades().batches() == 3 && state.upgrades().conservationPercent() == 25,
                "A higher-numbered prerequisite must be honored");
        test.assertTrue(MachineAugmentPreview.capture(tile).activeMask() == (1 << 3),
                "Parallel and conservation remain on standby during physical mining");
        var recovered = MachineUpgrades.removeAugment(tile, 3);
        test.assertTrue(state.upgrades().batches() == 1 && state.upgrades().conservationPercent() == 0
                && MachineUpgrades.augment(tile, 0).is(PARALLEL_MINING_AUGMENT.get()), "Dormant parts remain installed");
        install(test, tile, 3, recovered);
        test.assertTrue(state.upgrades().batches() == 3, "Reinstalling the prerequisite resumes both copies");
        var other = POS.above(4);
        test.setBlock(other, MekanismBlocks.ENERGIZED_SMELTER.get());
        var smelter = test.getBlockEntity(other);
        test.assertTrue(MachineUpgrades.installComponent(smelter, ABYSSAL_INTEGRAL_COMPONENT.toStack()) == INSTALLED, "Smelter fixture");
        for (var part : List.of(MINING_FORTUNE_AUGMENT, SILK_EFFICIENCY_AUGMENT, REMOTE_EFFICIENCY_AUGMENT,
                PARALLEL_MINING_AUGMENT, VEIN_CONSERVATION_AUGMENT)) {
            var stack = part.toStack();
            var id = BuiltInRegistries.ITEM.getKey(part.get());
            test.assertTrue(MachineUpgrades.installAugment(smelter, 0, stack) == WRONG_MACHINE && stack.getCount() == 1,
                    "Only the Digital Miner may take " + id);
            test.assertTrue(test.getLevel().getRecipeManager().byKey(id).isPresent(), "Missing recipe for " + id);
        }
        test.succeed();
    }

    private static MachineUpgrades.CompatibleAugment parallelEntry(MachineUpgrades.AugmentCatalogue catalogue) {
        return catalogue.entries().stream().filter(entry -> entry.item().equals(PARALLEL_MINING_AUGMENT.getId())).findFirst().orElseThrow();
    }

    @GameTest(template = "phase2", batch = "minerAugments", timeoutTicks = 120)
    public static void eachParallelSocketAddsOnePaidBatch(GameTestHelper test) {
        var owner = MinerOwner.create(test);
        var tile = place(test, POS, owner, ABYSSAL_INTEGRAL_COMPONENT.toStack());
        var state = MinerBridge.of(tile);
        var options = new MachineUpgrades.AugmentCatalogue(tile);
        install(test, tile, 0, VEIN_RESONATOR.toStack());
        test.assertTrue(state.control(owner, VirtualMining.Action.MODE) && state.control(owner, VirtualMining.Action.LAYER), "Use base layer");
        var supply = new ItemStack(PARALLEL_MINING_AUGMENT.get(), 5);
        var power = tile.getEnergyContainer();
        int duration = state.snapshot().ticks();
        for (int n = 0; n <= 4; n++) {
            int copies = n;
            test.runAtTickTime(2 + 10 * n, () -> {
                if (copies > 0) {
                    test.assertTrue(MachineUpgrades.installMachinePart(tile, supply, -1) == INSTALLED
                            && supply.getCount() == 5 - copies, "Take just one item per normal socket");
                }
                var option = parallelEntry(options);
                var view = state.snapshot();
                test.assertTrue(option.installed() == copies && option.limit() == 4
                        && option.availability() == (copies < 4 ? INSTALLED : NO_FREE_SOCKET), "Abyssal catalogue " + option);
                test.assertTrue(view.effects().batches() == copies + 1 && view.energy() == 24_000L * (copies + 1)
                        && view.ticks() == duration, "Linear batches at fixed duration: " + view);
                if (copies == 4) {
                    test.assertTrue(MachineUpgrades.installMachinePart(tile, supply, -1) == NO_FREE_SOCKET
                            && MachineUpgrades.installAugment(tile, MachineUpgrades.EJECTION_SOCKET, supply) == WRONG_SOCKET
                            && supply.getCount() == 1, "A fifth copy may not occupy the ejection socket");
                    install(test, tile, MachineUpgrades.EJECTION_SOCKET, BULK_EJECTION_AUGMENT.toStack());
                }
                power.setEnergy(view.energy());
                tile.start();
            });
            test.runAtTickTime(10 + 10 * n, () -> {
                tile.stop();
                int expected = (copies + 1) * (copies + 2);
                test.assertTrue(power.isEmpty() && state.paid() == 0 && count(tile, Items.RAW_IRON) == expected,
                        "Charge and deliver exactly " + (copies + 1) + " batches with " + copies + " copies");
                LogUtils.getLogger().info("MKE_MINER_LINEAR_OK copies={} batches={} ticks={} cost={}J totalIron={}",
                        copies, copies + 1, duration, 24_000L * (copies + 1), expected);
            });
        }
        test.runAtTickTime(52, () -> {
            var registry = test.getLevel().registryAccess();
            var saved = tile.saveWithFullMetadata(registry);
            for (int i = 1; i <= 4; i++) {
                var part = MachineUpgrades.removeAugment(tile, i);
                test.assertTrue(part.is(PARALLEL_MINING_AUGMENT.get()) && part.getCount() == 1
                        && state.snapshot().effects().batches() == 5 - i, "Remove one batch at a time");
            }
            tile.loadWithComponents(saved, registry);
            test.assertTrue(state.snapshot().effects().batches() == 5 && parallelEntry(options).installed() == 4
                    && MachineUpgrades.augment(tile, MachineUpgrades.EJECTION_SOCKET).is(BULK_EJECTION_AUGMENT.get()),
                    "Restore four parallel augments and a separate ejector");
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "minerAugments", timeoutTicks = 100)
    public static void paidParallelCycleUsesOnlyTheRequiredSockets(GameTestHelper test) {
        var owner = MinerOwner.create(test);
        var tile = place(test, POS, owner, DRAGONSTEEL_INTEGRAL_COMPONENT.toStack());
        var state = MinerBridge.of(tile);
        install(test, tile, 0, VEIN_RESONATOR.toStack());
        for (int i = 1; i <= 3; i++) install(test, tile, i, PARALLEL_MINING_AUGMENT.toStack());
        state.control(owner, VirtualMining.Action.MODE);
        state.control(owner, VirtualMining.Action.LAYER);
        var slots = tile.getInventorySlots(null);
        for (int i = 0; i < 27; i++) slots.get(i).setStack(new ItemStack(Items.STONE, 64));
        slots.getFirst().setStack(new ItemStack(Items.RAW_IRON, 58));
        var power = tile.getEnergyContainer();
        power.setEnergy(25_000);
        tile.start();
        test.runAtTickTime(9, () -> {
            var view = state.snapshot();
            test.assertTrue(view.effects().batches() == 3 && view.energy() == 60_000 && state.paid() == 25_000
                    && MachineAugmentPreview.capture(tile).activeMask() == 0b0111, "Stock fits three batches. Leave one socket idle.");
            slots.get(1).setStack(ItemStack.EMPTY);
            MachineUpgrades.removeAugment(tile, 3);
            MachineUpgrades.removeAugment(tile, 2);
            power.setEnergy(35_000);
        });
        test.runAtTickTime(17, () -> {
            test.assertTrue(state.status().equals("locked_job") && state.paid() == 25_000 && power.getEnergy() == 35_000
                    && count(tile, Items.RAW_IRON) == 58, "A two-batch limit cannot complete three paid batches");
            install(test, tile, 2, PARALLEL_MINING_AUGMENT.toStack());
            install(test, tile, 3, PARALLEL_MINING_AUGMENT.toStack());
        });
        test.runAtTickTime(25, () -> {
            tile.stop();
            test.assertTrue(count(tile, Items.RAW_IRON) == 64 && power.isEmpty() && state.paid() == 0
                    && state.snapshot().effects().batches() == 4 && MachineAugmentPreview.capture(tile).activeMask() == 0b1111,
                    "Finish the paid three, quote four next time");
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "minerAugments", timeoutTicks = 120)
    public static void lastCreditAndSampledMaterialsAreCountedPerBatch(GameTestHelper test) {
        var owner = MinerOwner.create(test);
        var tile = place(test, POS, owner, ABYSSAL_INTEGRAL_COMPONENT.toStack());
        var state = MinerBridge.of(tile);
        var site = tile.getBlockPos().offset(320, 0, 0);
        install(test, tile, 0, record(test, test.getLevel(), owner, site));
        install(test, tile, 1, REMOTE_EFFICIENCY_AUGMENT.toStack());
        install(test, tile, 2, SILK_EFFICIENCY_AUGMENT.toStack());
        install(test, tile, 3, PARALLEL_MINING_AUGMENT.toStack());
        install(test, tile, 4, VEIN_CONSERVATION_AUGMENT.toStack());
        test.assertTrue(state.virtual() && state.snapshot().remote(), "Select the remote target on install");
        owner.setItemInHand(InteractionHand.MAIN_HAND, Items.RAW_COPPER.getDefaultInstance());
        test.assertTrue(state.control(owner, VirtualMining.Action.CALIBRATE), "Use the original copper sample");
        tile.toggleSilkTouch();
        var view = state.snapshot();
        test.assertTrue(view.effects().batches() == 2 && view.balance() == 1 && view.effectiveSilk() == 6
                && view.effects().remoteCost() == 1.25 && view.energy() == 360_000, "The x6 component: 4000 x 6 x 1.25 x 6 x 2: " + view);
        tile.getEnergyContainer().setEnergy(360_000);
        tile.start();
        test.runAtTickTime(12, () -> {
            var done = state.snapshot();
            test.assertTrue(count(tile, Items.IRON_ORE) == 12 && count(tile, Items.COPPER_ORE) == 4
                    && tile.getEnergyContainer().isEmpty() && done.balance() == 0 && done.effects().credit() == 25,
                    "One 3x rich batch plus one normal, calibrated material never boosted: " + done);
            test.assertTrue(count(tile, Items.RAW_IRON) == 0 && count(tile, Items.RAW_COPPER) == 0, "Never give both forms");
            tile.stop();
            LogUtils.getLogger().info("MKE_MINER_MIXED_OK fee=360000J rich=1 normal=1 iron=12 copper=4 credit=25");
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "minerAugments", timeoutTicks = 100)
    public static void tightOutputFallsBackBeforePaymentOnly(GameTestHelper test) {
        var owner = MinerOwner.create(test);
        var tile = place(test, POS, owner, DRAGONSTEEL_INTEGRAL_COMPONENT.toStack());
        var state = MinerBridge.of(tile);
        install(test, tile, 0, VEIN_RESONATOR.toStack());
        install(test, tile, 1, PARALLEL_MINING_AUGMENT.toStack());
        install(test, tile, 2, SILK_EFFICIENCY_AUGMENT.toStack());
        install(test, tile, 3, VEIN_CONSERVATION_AUGMENT.toStack());
        state.control(owner, VirtualMining.Action.MODE);
        state.control(owner, VirtualMining.Action.LAYER);
        var slots = tile.getInventorySlots(null);
        for (int i = 0; i < 27; i++) slots.get(i).setStack(new ItemStack(Items.COBBLESTONE, 64));
        slots.getFirst().setStack(new ItemStack(Items.RAW_IRON, 62));
        var energy = tile.getEnergyContainer();
        energy.setEnergy(7_500);
        tile.start();
        test.runAtTickTime(7, () -> {
            test.assertTrue(state.snapshot().effects().batches() == 1 && state.paid() == 7_500, "Only one batch fits");
            slots.get(1).setStack(ItemStack.EMPTY);
            var saved = tile.saveWithFullMetadata(test.getLevel().registryAccess());
            tile.reset();
            tile.loadWithComponents(saved, test.getLevel().registryAccess());
            energy.setEnergy(12_500);
        });
        test.runAtTickTime(16, () -> {
            test.assertTrue(count(tile, Items.RAW_IRON) == 64 && state.paid() == 0 && energy.isEmpty(), "Do not enlarge a paid order");
            tile.toggleSilkTouch();
            energy.setEnergy(7_500);
        });
        test.runAtTickTime(23, () -> {
            var view = state.snapshot();
            test.assertTrue(view.effects().batches() == 2 && view.effectiveSilk() == 1.5 && view.energy() == 60_000
                    && view.effects().conservation() == 0, "Pack override 3x becomes 1.5x on the base layer: " + view);
            var saved = tile.saveWithFullMetadata(test.getLevel().registryAccess());
            tile.reset();
            tile.loadWithComponents(saved, test.getLevel().registryAccess());
            MachineUpgrades.removeAugment(tile, 1);
            energy.setEnergy(52_500);
        });
        test.runAtTickTime(31, () -> {
            test.assertTrue(state.paid() == 7_500 && energy.getEnergy() == 52_500 && state.status().equals("locked_job"),
                    "An unsupported paid job cannot be delivered or re-priced");
            install(test, tile, 1, PARALLEL_MINING_AUGMENT.toStack());
        });
        test.runAtTickTime(41, () -> {
            test.assertTrue(count(tile, Items.DEEPSLATE_IRON_ORE) == 2 && energy.isEmpty() && state.paid() == 0,
                    "Restore original hardware to finish one two-batch job");
            tile.stop();
            test.succeed();
        });
    }

    private static BlockPos findDeposit(ServerLevel end, String name) {
        return findDeposit(end, name, 4);
    }

    private static BlockPos findDeposit(ServerLevel end, String name, int start) {
        var ledger = VeinLedger.get(end);
        var rules = VeinRules.get(end);
        var zone = rules.zone(end);
        var marker = ResourceLocation.parse("packprobe:" + name);
        for (int x = start; x < start + 124; x++) {
            var candidate = new BlockPos(64 * x + 8, 64, 24);
            var layer = ledger.region(end, candidate, rules, zone, false);
            if (layer != null && marker.equals(layer.layer(false))) return candidate;
        }
        throw new AssertionError("Missing test deposit " + marker);
    }

    @GameTest(template = "phase2", batch = "minerAugments", timeoutTicks = 120)
    public static void depletedDepositCanRefillDuringAPaidLargeBatch(GameTestHelper test) {
        var owner = MinerOwner.create(test);
        var end = test.getLevel().getServer().getLevel(Level.END);
        var rules = VeinRules.get(end);
        var zone = rules.zone(end);
        var pos = findDeposit(end, "end_large_batch");
        var reserve = VeinLedger.get(end).region(end, pos, rules, zone, true);
        long now = test.getLevel().getGameTime();
        for (int i = 0; i < zone.richCapacity(); i++) test.assertTrue(reserve.spend(now, zone), "Prepare depleted zone");
        var tile = place(test, POS, owner, DRAGONSTEEL_INTEGRAL_COMPONENT.toStack());
        var state = MinerBridge.of(tile);
        install(test, tile, 0, record(test, end, owner, pos));
        install(test, tile, 1, PARALLEL_MINING_AUGMENT.toStack());
        test.assertTrue(state.virtual() && state.snapshot().remote(), "Activate test layer on install");
        tile.getEnergyContainer().setEnergy(20_000);
        tile.start();
        test.runAtTickTime(8, () -> {
            var view = state.snapshot();
            test.assertTrue(view.balance() == 0 && view.effects().batches() == 1 && view.energy() == 40_000 && state.paid() == 20_000,
                    "20 normal stacks fit now, but 40 rich stacks could never fit after recharge: " + view);
            test.assertTrue(reserve.balance(now + zone.rechargeTicks(), zone) == 1, "One credit recovered while short of power");
            tile.getEnergyContainer().setEnergy(20_000);
        });
        test.runAtTickTime(18, () -> {
            test.assertTrue(count(tile, Items.RAW_IRON) == 1280 && state.paid() == 0 && tile.getEnergyContainer().isEmpty()
                    && reserve.balance(now + zone.rechargeTicks(), zone) == 0, "Deliver all 20 rich stacks once");
            tile.stop();
            LogUtils.getLogger().info("MKE_MINER_REFILL_OK normal=640 rich=1280 fee=40000J");
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "minerAugments", timeoutTicks = 180)
    public static void crossDimensionalMinersShareConservationCredit(GameTestHelper test) {
        var owner = MinerOwner.create(test);
        var end = test.getLevel().getServer().getLevel(Level.END);
        var pos = findDeposit(end, "end_conservation");
        var a = place(test, POS, owner, DRAGONSTEEL_INTEGRAL_COMPONENT.toStack());
        var b = place(test, POS.above(4), owner, DRAGONSTEEL_INTEGRAL_COMPONENT.toStack());
        for (var tile : List.of(a, b)) {
            install(test, tile, 0, record(test, end, owner, pos));
            install(test, tile, 1, REMOTE_EFFICIENCY_AUGMENT.toStack());
            install(test, tile, 2, PARALLEL_MINING_AUGMENT.toStack());
            install(test, tile, 3, VEIN_CONSERVATION_AUGMENT.toStack());
            var state = MinerBridge.of(tile);
            test.assertTrue(state.virtual(), "The new resonator activated the miner");
            test.assertTrue(state.snapshot().energy() == 60_000 && state.snapshot().effects().remoteCost() == 1.5,
                    "Cross-dimensional surcharge only: 4000 x 5 x 1.5 x 2");
        }
        a.getEnergyContainer().setEnergy(60_000);
        a.start();
        test.runAtTickTime(10, () -> {
            a.stop();
            var first = MinerBridge.of(a).snapshot();
            test.assertTrue(first.balance() == 4094 && first.effects().credit() == 50 && count(a, Items.RAW_GOLD) == 4,
                    "Two eligible batches accrue half a credit");
            b.getEnergyContainer().setEnergy(60_000);
            b.start();
        });
        test.runAtTickTime(22, () -> {
            b.stop();
            var result = MinerBridge.of(b).snapshot();
            test.assertTrue(result.balance() == 4093 && result.effects().credit() == 0 && count(b, Items.RAW_GOLD) == 4,
                    "Four shared rich batches must cost three credits: " + result);
            test.assertTrue(a.getEnergyContainer().isEmpty() && b.getEnergyContainer().isEmpty(), "Charge both machines independently");
            LogUtils.getLogger().info("MKE_MINER_SHARED_REBATE_OK balance=4093 total=8 cost=120000J");
            test.runAfterDelay(45, test::succeed);
        });
    }

    @GameTest(template = "phase2", batch = "minerAugments", timeoutTicks = 90)
    public static void stackedLinksDiscountOnlyTheSurcharge(GameTestHelper test) {
        var owner = MinerOwner.create(test);
        var local = place(test, POS, owner, ABYSSAL_INTEGRAL_COMPONENT.toStack());
        var cross = place(test, POS.above(4), owner, ABYSSAL_INTEGRAL_COMPONENT.toStack());
        var nether = test.getLevel().getServer().getLevel(Level.NETHER);
        install(test, local, 0, record(test, test.getLevel(), owner, local.getBlockPos().offset(-512, 0, 0)));
        install(test, cross, 0, record(test, nether, owner, new BlockPos(-624, 70, 624)));
        for (var tile : List.of(local, cross)) {
            test.assertTrue(MinerBridge.of(tile).virtual() && !tile.isRunning(), "Enter remote mode without starting");
        }
        MinerBridge.of(local).control(owner, VirtualMining.Action.LAYER);
        int[] sameFees = {36_000, 30_000, 27_000, 25_500, 24_750};
        int[] crossFees = {48_000, 36_000, 30_000, 27_000, 25_500};
        for (int n = 0; n <= 4; n++) {
            int copies = n;
            test.runAtTickTime(1 + n * 12, () -> {
                for (var tile : List.of(local, cross)) {
                    if (copies > 0) install(test, tile, copies, REMOTE_EFFICIENCY_AUGMENT.toStack());
                    int price = tile == local ? sameFees[copies] : crossFees[copies];
                    var view = MinerBridge.of(tile).snapshot();
                    test.assertTrue(view.energy() == price && view.effects().remoteCost() == price / 24_000D,
                            "Stacked link quote " + copies + ": " + view);
                    tile.getEnergyContainer().setEnergy(price);
                    tile.start();
                }
            });
            test.runAtTickTime(10 + n * 12, () -> {
                local.stop();
                cross.stop();
                test.assertTrue(local.getEnergyContainer().isEmpty() && cross.getEnergyContainer().isEmpty()
                        && count(local, Items.RAW_IRON) == 2 * (copies + 1) && count(cross, Items.QUARTZ) == 4 * (copies + 1),
                        "Exact debit with a single delivery per mine");
                if (copies == 4) {
                    LogUtils.getLogger().info("MKE_MINER_LINKS_OK 4 copies same={}J cross={}J", sameFees[copies], crossFees[copies]);
                    test.succeed();
                }
            });
        }
    }

    @GameTest(template = "phase2", batch = "minerAugments", timeoutTicks = 90)
    public static void stackedConservationRoundsOnceAndSharesTheRemainder(GameTestHelper test) {
        var owner = MinerOwner.create(test);
        var end = test.getLevel().getServer().getLevel(Level.END);
        var tile = place(test, POS, owner, ABYSSAL_INTEGRAL_COMPONENT.toStack());
        var state = MinerBridge.of(tile);
        install(test, tile, 0, record(test, end, owner, findDeposit(end, "end_conservation", 132)));
        test.assertTrue(state.virtual(), "Select a fresh rich deposit on installation");
        int[] rate = {25, 44, 58, 68, 58};
        int[] remainder = {25, 69, 27, 95, 11};
        int[] left = {4095, 4094, 4094, 4093, 4093};
        for (int n = 0; n < rate.length; n++) {
            int cycle = n;
            test.runAtTickTime(1 + 12 * cycle, () -> {
                if (cycle < 4) {
                    install(test, tile, cycle + 1, VEIN_CONSERVATION_AUGMENT.toStack());
                } else {
                    MachineUpgrades.removeAugment(tile, 4);
                    install(test, tile, 4, PARALLEL_MINING_AUGMENT.toStack());
                }
                test.assertTrue(state.snapshot().effects().conservation() == rate[cycle], "Rebate for cycle " + cycle);
                tile.getEnergyContainer().setEnergy(cycle == 4 ? 96_000 : 48_000);
                tile.start();
            });
            test.runAtTickTime(10 + 12 * cycle, () -> {
                tile.stop();
                var view = state.snapshot();
                test.assertTrue(view.effects().credit() == remainder[cycle] && view.balance() == left[cycle]
                        && count(tile, Items.RAW_GOLD) == (cycle == 4 ? 12 : 2 * (cycle + 1)) && tile.getEnergyContainer().isEmpty(),
                        "Conservation only returns credits from paid rich batches: " + view);
                LogUtils.getLogger().info("MKE_MINER_REBATE_OK percent={} batches={} balance={} credit={}",
                        rate[cycle], view.effects().batches(), view.balance(), view.effects().credit());
                if (cycle == 4) test.succeed();
            });
        }
    }

    @GameTest(template = "phase2", batch = "minerAugments", timeoutTicks = 60)
    public static void silkFloorDoesNotPinRedundantCopies(GameTestHelper test) {
        var owner = MinerOwner.create(test);
        var tile = place(test, POS, owner, ABYSSAL_INTEGRAL_COMPONENT.toStack());
        var state = MinerBridge.of(tile);
        install(test, tile, 0, VEIN_RESONATOR.toStack());
        for (int i = 1; i <= 4; i++) install(test, tile, i, SILK_EFFICIENCY_AUGMENT.toStack());
        state.control(owner, VirtualMining.Action.MODE);
        state.control(owner, VirtualMining.Action.LAYER);
        tile.toggleSilkTouch();
        var power = tile.getEnergyContainer();
        power.setEnergy(9_000);
        tile.start();
        test.runAtTickTime(8, () -> {
            test.assertTrue(state.paid() == 9_000 && state.snapshot().energy() == 24_000 && state.snapshot().effectiveSilk() == 1
                    && MachineAugmentPreview.capture(tile).activeMask() == 0b00111, "A 3x pack price only needs two copies");
            MachineUpgrades.removeAugment(tile, 4);
            MachineUpgrades.removeAugment(tile, 3);
            power.setEnergy(15_000);
        });
        test.runAtTickTime(17, () -> {
            test.assertTrue(count(tile, Items.DEEPSLATE_IRON_ORE) == 1 && power.isEmpty() && state.paid() == 0,
                    "Removing unused copies at the floor cannot lock payment");
            tile.stop();
            MachineUpgrades.removeAugment(tile, 2);
            test.assertTrue(state.snapshot().energy() == 36_000 && state.snapshot().effectiveSilk() == 1.5, "Remove one effective copy");
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "minerAugments", timeoutTicks = 140)
    public static void bulkSocketCommitsSeparateGroupsThroughTheActualMinerPort(GameTestHelper test) {
        var owner = MinerOwner.create(test);
        var tile = place(test, POS, owner, RESONANT_INTEGRAL_COMPONENT.toStack());
        var world = test.getLevel();
        var origin = tile.getBlockPos();
        Attribute.get(tile.getBlockState(), AttributeHasBounding.class).placeBoundingBlocks(world, origin, tile.getBlockState());
        var output = origin.above().relative(tile.getOppositeDirection(), 2);
        world.setBlockAndUpdate(output, Blocks.BARREL.defaultBlockState());
        var chest = (BarrelBlockEntity) world.getBlockEntity(output);
        test.assertTrue(MachineUpgrades.ejectionSocketUsable(tile), "Expose the dedicated ejection slot");
        install(test, tile, MachineUpgrades.EJECTION_SOCKET, BULK_EJECTION_AUGMENT.toStack());
        var items = List.of(Items.IRON_ORE, Items.RAW_GOLD, Items.QUARTZ, Items.RAW_COPPER, Items.DIAMOND);
        for (int i = 0; i < items.size(); i++) {
            tile.getInventorySlots(null).get(i).setStack(new ItemStack(items.get(i), 17 + i));
        }
        for (int i = 0; i < chest.getContainerSize(); i++) chest.setItem(i, new ItemStack(Items.STONE, 64));
        tile.toggleAutoEject();
        test.runAtTickTime(3, () -> {
            test.assertTrue(count(tile, Items.DIAMOND) == 21, "Full target preserves stock");
            chest.clearContent();
        });
        test.runAtTickTime(7, () -> test.assertTrue(chest.isEmpty(), "Blocked port observes backoff"));
        test.runAtTickTime(16, () -> {
            for (int i = 0; i < items.size(); i++) {
                var item = items.get(i);
                test.assertTrue(chest.countItem(item) == 17 + i && count(tile, item) == 0, "Full group transferred once: " + item);
            }
            tile.toggleAutoEject();
            tile.getInventorySlots(null).getFirst().setStack(new ItemStack(Items.EMERALD));
        });
        test.runAtTickTime(25, () -> {
            test.assertTrue(count(tile, Items.EMERALD) == 1 && chest.countItem(Items.EMERALD) == 0, "Manual disable still wins");
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "minerAugments", timeoutTicks = 200)
    public static void physicalLootUsesOneRealToolAndHonorsSilkPriority(GameTestHelper test) {
        var world = test.getLevel();
        var owner = MinerOwner.create(test);
        var tile = place(test, POS, owner, ABYSSAL_INTEGRAL_COMPONENT.toStack());
        AddonPowerTest.fillSpeedSlots(test, tile);
        tile.getComponent().addUpgrades(Upgrade.ENERGY, 8);
        var pos = tile.getBlockPos().above(4);
        tile.setRadiusFromPacket(1);
        tile.setMinYFromPacket(pos.getY());
        tile.setMaxYFromPacket(pos.getY());
        var filter = new MinerItemStackFilter();
        filter.setItemStack(new ItemStack(Items.DIAMOND_ORE));
        tile.getFilterManager().addFilter(filter);
        var energy = tile.getEnergyContainer();
        long baseline = energy.getEnergyPerTick();
        install(test, tile, 0, MINING_FORTUNE_AUGMENT.toStack());
        install(test, tile, 1, SILK_EFFICIENCY_AUGMENT.toStack());
        test.assertTrue(energy.getEnergyPerTick() == baseline * 2 && MachineAugmentPreview.capture(tile).activeMask() == 1,
                "Charge for Fortune only and mark Silk Efficiency as waiting");
        var fortune = world.holder(Enchantments.FORTUNE).orElseThrow();
        var silk = world.holder(Enchantments.SILK_TOUCH).orElseThrow();
        var tools = new ArrayList<ItemStack>();
        var predicted = new ArrayList<Integer>();
        Consumer<BlockDropsEvent> watch = event -> {
            if (event.getLevel() == world && event.getPos().equals(pos) && event.getState().is(Blocks.DIAMOND_ORE)) {
                tools.add(event.getTool().copy());
                predicted.add(event.getDrops().stream().mapToInt(d -> d.getItem().getCount()).sum());
            }
        };
        NeoForge.EVENT_BUS.addListener(watch);
        test.runAtTickTime(3, () -> {
            world.setBlockAndUpdate(pos, Blocks.DIAMOND_ORE.defaultBlockState());
            energy.setEnergy(energy.getMaxEnergy());
            tile.start();
        });
        test.runAtTickTime(45, () -> {
            tile.reset();
            for (int slot = 2; slot < 5; slot++) install(test, tile, slot, MINING_FORTUNE_AUGMENT.toStack());
            test.assertTrue(energy.getEnergyPerTick() == baseline * 5 && MinerBridge.of(tile).snapshot().effects().fortune() == 6,
                    "Four Fortune copies grant level VI and charge 5x base");
            world.setBlockAndUpdate(pos, Blocks.DIAMOND_ORE.defaultBlockState());
            energy.setEnergy(energy.getMaxEnergy());
            tile.start();
        });
        test.runAtTickTime(88, () -> {
            tile.reset();
            tile.toggleSilkTouch();
            world.setBlockAndUpdate(pos, Blocks.DIAMOND_ORE.defaultBlockState());
            energy.setEnergy(energy.getMaxEnergy());
            tile.start();
        });
        test.runAtTickTime(136, () -> {
            NeoForge.EVENT_BUS.unregister(watch);
            tile.reset();
            test.assertTrue(tools.size() == 3 && world.isEmptyBlock(pos), "Expect one native loot event per block, got " + tools.size());
            test.assertTrue(EnchantmentHelper.getItemEnchantmentLevel(fortune, tools.getFirst()) == 3
                    && EnchantmentHelper.getItemEnchantmentLevel(silk, tools.getFirst()) == 0, "The first tool has Fortune III only");
            test.assertTrue(EnchantmentHelper.getItemEnchantmentLevel(fortune, tools.get(1)) == 6
                    && EnchantmentHelper.getItemEnchantmentLevel(silk, tools.get(1)) == 0, "Stacked levels reach the real loot context");
            test.assertTrue(EnchantmentHelper.getItemEnchantmentLevel(fortune, tools.getLast()) == 0
                    && EnchantmentHelper.getItemEnchantmentLevel(silk, tools.getLast()) == 1, "Silk must suppress Fortune entirely");
            test.assertTrue(count(tile, Items.DIAMOND) == predicted.getFirst() + predicted.get(1) && count(tile, Items.DIAMOND_ORE) == 1,
                    "Inventory equals the actual native draw without duplication");
            int multiplier = MekanismConfig.general.minerSilkMultiplier.get();
            test.assertTrue(energy.getEnergyPerTick() == Math.ceil(baseline * Math.max(1, multiplier * 0.5)),
                    "Silk efficiency applies once, Fortune surcharge pauses");
            test.assertTrue(MachineAugmentPreview.capture(tile).activeMask() == 2, "Only the Silk Touch saving is active");
            MachineUpgrades.removeAugment(tile, 1);
            test.assertTrue(energy.getEnergyPerTick() == baseline * multiplier, "Restore the native cost");
            for (int i = 2; i < 5; i++) MachineUpgrades.removeAugment(tile, i);
            for (int i = 1; i <= 4; i++) {
                install(test, tile, i, SILK_EFFICIENCY_AUGMENT.toStack());
                test.assertTrue(energy.getEnergyPerTick() == Math.ceil(baseline * Math.max(1, multiplier / (double) (1 << i))),
                        "Silk saving applies multiplicatively without crossing the floor: " + i);
            }
            MachineUpgrades.removeAugment(tile, 0);
            var excess = SILK_EFFICIENCY_AUGMENT.toStack();
            test.assertTrue(MachineUpgrades.installAugment(tile, 0, excess) == INSTALL_LIMIT && excess.getCount() == 1,
                    "The fifth copy cannot bypass the four-copy limit");
            LogUtils.getLogger().info("MKE_MINER_FORTUNE_OK nativeLevels=3,6,0 draws={} base={} silkFloor={}",
                    predicted, baseline, energy.getEnergyPerTick());
            test.succeed();
        });
    }
}
