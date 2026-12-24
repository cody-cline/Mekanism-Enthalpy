package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.miner.MinerBridge;
import dev.mekenthalpy.miner.VeinLedger;
import dev.mekenthalpy.miner.VeinRules;
import dev.mekenthalpy.miner.VirtualMiner;
import dev.mekenthalpy.miner.VirtualMining;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import mekanism.common.block.attribute.Attribute;
import mekanism.common.block.attribute.AttributeHasBounding;
import mekanism.common.config.MekanismConfig;
import mekanism.common.content.miner.MinerItemStackFilter;
import mekanism.common.content.miner.ThreadMinerSearch;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tile.machine.TileEntityDigitalMiner;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpyveinqa")
@PrefixGameTestTemplate(false)
public final class VirtualMinerTest {
    private static final BlockPos POS = new BlockPos(2, 1, 2);

    private static TileEntityDigitalMiner miner(GameTestHelper test, ServerPlayer player, boolean dragonsteel) {
        return miner(test, player, dragonsteel, POS);
    }

    private static TileEntityDigitalMiner miner(GameTestHelper test, ServerPlayer player, boolean dragonsteel, BlockPos position) {
        test.setBlock(position, MekanismBlocks.DIGITAL_MINER.get());
        var tile = (TileEntityDigitalMiner) test.getBlockEntity(position);
        tile.setOwnerUUID(player.getUUID());
        test.assertTrue(MachineUpgrades.canInstall(tile), "The original miner must expose the component tab");
        var component = dragonsteel ? EnthalpyItems.DRAGONSTEEL_INTEGRAL_COMPONENT.toStack() : EnthalpyItems.RESONANT_INTEGRAL_COMPONENT.toStack();
        test.assertTrue(MachineUpgrades.installComponent(tile, component) == MachineUpgrades.InstallResult.INSTALLED, "Install integral");
        return tile;
    }

    private static void equip(GameTestHelper test, ServerPlayer player, TileEntityDigitalMiner tile, ItemStack part) {
        boolean bound = dev.mekenthalpy.miner.VeinResonatorItem.token(part) != null;
        test.assertTrue(MachineUpgrades.installAugment(tile, 0, part) == MachineUpgrades.InstallResult.INSTALLED, "Install resonator");
        var miner = MinerBridge.of(tile);
        if (bound) test.assertTrue(miner.virtual() && !miner.running(), "An idle miner selects its bound site automatically");
        else test.assertTrue(!miner.virtual() && miner.control(player, VirtualMining.Action.MODE), "Unbound machines retain explicit opt-in");
    }

    private static int count(TileEntityDigitalMiner tile, Item item) {
        return tile.getInventorySlots(null).stream().filter(slot -> slot.getStack().is(item)).mapToInt(slot -> slot.getCount()).sum();
    }

    @GameTest(template = "phase2", batch = "veins")
    public static void packOverridesFiltersAndComponentGates(GameTestHelper test) {
        var world = test.getLevel();
        var owner = MinerOwner.create(test);
        var tile = miner(test, owner, false);
        var filter = new MinerItemStackFilter();
        filter.setItemStack(new ItemStack(Items.DEEPSLATE_IRON_ORE));
        filter.replaceTarget = Items.STONE;
        filter.requiresReplacement = true;
        tile.getFilterManager().addFilter(filter);
        test.assertTrue(MachineUpgrades.installAugment(tile, 0, EnthalpyItems.REMOTE_VEIN_RESONATOR.toStack())
                == MachineUpgrades.InstallResult.COMPONENT_REQUIRED, "Remote requires dragonsteel or better");
        equip(test, owner, tile, EnthalpyItems.VEIN_RESONATOR.toStack());
        var state = MinerBridge.of(tile);
        var view = state.snapshot();
        test.assertTrue(view.name().equals("packprobe:field") && view.ticks() == 4 && view.energy() == 16_000
                && view.entries().get(1).locked(), "External namespace, custom cost and sample gate: " + view);
        test.assertTrue(!tile.getFilterManager().getFilters().get(0).requiresReplacement, "No replacement material in virtual mode");
        test.assertTrue(VeinRules.get(world).available(VeinRules.get(world).zone(world)).size() == 2, "Disabled and unavailable rules excluded");
        test.assertTrue(state.control(owner, VirtualMining.Action.LAYER) && state.snapshot().name().equals("packprobe:sediment"),
                "Tag-only output in the base layer");
        test.assertTrue(state.control(owner, VirtualMining.Action.MODE) && !state.virtual() && tile.isReplaceTarget(Items.STONE)
                && tile.getFilterManager().getFilters().get(0).requiresReplacement, "Original filter and replacement target restored");
        test.assertTrue(VeinLedger.Region.at(world, new BlockPos(-65, 3, -1)).x() == -2
                && VeinLedger.Region.at(world, new BlockPos(-65, 73, -1)).z() == -1, "Floor division for negative regions");
        test.succeed();
    }

    @GameTest(template = "phase2", batch = "veins", timeoutTicks = 120)
    public static void localAndRemoteSpendOneSharedCreditAndKeepSamples(GameTestHelper test) {
        var level = test.getLevel();
        var owner = MinerOwner.create(test);
        var tile = miner(test, owner, true);
        var state = MinerBridge.of(tile);
        equip(test, owner, tile, EnthalpyItems.VEIN_RESONATOR.toStack());
        test.assertTrue(MachineUpgrades.installAugment(tile, 1, EnthalpyItems.REMOTE_VEIN_RESONATOR.toStack())
                == MachineUpgrades.InstallResult.AUGMENT_CONFLICT, "Remote and local must be mutually exclusive");
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.RAW_COPPER));
        test.assertTrue(state.control(owner, VirtualMining.Action.CALIBRATE) && owner.getMainHandItem().getCount() == 1,
                "Matching sample is required and retained");
        tile.getEnergyContainer().setEnergy(20_000);
        tile.start();
        test.runAtTickTime(9, () -> {
            test.assertTrue(tile.getEnergyContainer().getEnergy() == 0 && count(tile, Items.RAW_IRON) == 9
                    && count(tile, Items.RAW_COPPER) == 2 && state.paid() == 0, "One rich batch, no boost on sample: " + state.snapshot());
            test.assertTrue(tile.searcher.state == ThreadMinerSearch.State.IDLE && !tile.searcher.isAlive(), "No physical search started");
            tile.stop();
            var old = MachineUpgrades.removeAugment(tile, 0);
            test.assertTrue(old.is(EnthalpyItems.VEIN_RESONATOR.get()), "Recover local resonator");
            var remote = EnthalpyItems.REMOTE_VEIN_RESONATOR.toStack();
            owner.setItemInHand(InteractionHand.MAIN_HAND, remote);
            var point = tile.getBlockPos();
            owner.setPos(point.getCenter());
            test.assertTrue(EnthalpyItems.REMOTE_VEIN_RESONATOR.get().survey(owner, InteractionHand.MAIN_HAND, point), "Record local point");
            var copy = ItemStack.parse(level.registryAccess(), remote.save(level.registryAccess())).orElseThrow();
            test.assertTrue(MachineUpgrades.installAugment(tile, 0, copy) == MachineUpgrades.InstallResult.INSTALLED, "Reinsert saved remote target");
            tile.getEnergyContainer().setEnergy(30_000);
            tile.start();
        });
        test.runAtTickTime(19, () -> {
            test.assertTrue(tile.getEnergyContainer().getEnergy() == 0 && count(tile, Items.RAW_IRON) == 12
                    && count(tile, Items.RAW_COPPER) == 4 && state.snapshot().balance() == 0, "Remote shares existing reserve: " + state.snapshot());
            tile.stop();
            test.assertTrue(state.control(owner, VirtualMining.Action.MODE) && !tile.isRunning(), "Can safely return to physical mode");
            LogUtils.getLogger().info("MKE_VEINS_SHARED_OK 20000+30000 J, iron=12, copper=4");
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "veins", timeoutTicks = 120)
    public static void paymentIsPausedOnBlockedOutputAndResumesAfterReload(GameTestHelper test) {
        var owner = MinerOwner.create(test);
        var tile = miner(test, owner, false);
        equip(test, owner, tile, EnthalpyItems.VEIN_RESONATOR.toStack());
        var state = MinerBridge.of(tile);
        state.control(owner, VirtualMining.Action.LAYER);
        tile.getEnergyContainer().setEnergy(6_000);
        tile.start();
        test.runAtTickTime(6, () -> {
            test.assertTrue(state.paid() == 6_000 && tile.getEnergyContainer().isEmpty(), "Only the available 6000 J is paid: " + state.snapshot());
            var saved = tile.saveWithFullMetadata(test.getLevel().registryAccess());
            tile.reset();
            tile.loadWithComponents(saved, test.getLevel().registryAccess());
            test.assertTrue(state.paid() == 6_000 && tile.isRunning(), "Preserve paid progress and mode on reload");
            for (int i = 0; i < 27; i++) tile.getInventorySlots(null).get(i).setStack(new ItemStack(Items.COBBLESTONE, 64));
            tile.getEnergyContainer().setEnergy(10_000);
        });
        test.runAtTickTime(13, () -> {
            test.assertTrue(state.paid() == 6_000 && tile.getEnergyContainer().getEnergy() == 10_000, "No charge while full");
            tile.getInventorySlots(null).getFirst().setStack(ItemStack.EMPTY);
        });
        test.runAtTickTime(22, () -> {
            test.assertTrue(tile.getEnergyContainer().isEmpty() && state.paid() == 0 && count(tile, Items.RAW_IRON) == 2,
                    "Deliver one base batch for exactly 16000 J: " + state.snapshot());
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "veins", timeoutTicks = 240)
    public static void crossDimensionUsesBoundColumnAndRefusesOtherOwners(GameTestHelper test) {
        var world = test.getLevel();
        var nether = world.getServer().getLevel(Level.NETHER);
        test.assertTrue(nether != null, "The test uses a second dimension");
        var owner = MinerOwner.create(test);
        var visitor = new FakePlayer(nether, owner.getGameProfile());
        var pos = new BlockPos(-65, 70, 130);
        var before = nether.getBlockState(pos);
        nether.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        visitor.setPos(pos.getCenter());
        var remote = EnthalpyItems.REMOTE_VEIN_RESONATOR.toStack();
        visitor.setItemInHand(InteractionHand.MAIN_HAND, remote);
        test.assertTrue(EnthalpyItems.REMOTE_VEIN_RESONATOR.get().survey(visitor, InteractionHand.MAIN_HAND, pos), "Remote binding in the Nether");
        var tile = miner(test, owner, true);
        equip(test, owner, tile, remote);
        tile.toggleSilkTouch();
        test.assertTrue(!MinerBridge.of(tile).snapshot().silkAvailable(), "Explicit pack opt-out overrides the source ore");
        tile.getEnergyContainer().setEnergy(40_000);
        tile.start();
        test.runAtTickTime(10, () -> {
            var state = MinerBridge.of(tile);
            test.assertTrue(count(tile, Items.QUARTZ) == 4 && tile.getEnergyContainer().isEmpty() && nether.getBlockState(pos).is(Blocks.STONE),
                    "Nether output, 2x energy, no block change: " + state.snapshot());
            tile.stop();
            var other = MinerOwner.create(test);
            tile.setOwnerUUID(other.getUUID());
            tile.getEnergyContainer().setEnergy(40_000);
            tile.start();
        });
        test.runAtTickTime(20, () -> {
            test.assertTrue(tile.getEnergyContainer().getEnergy() == 40_000 && count(tile, Items.QUARTZ) == 4,
                    "Transferring the miner cannot grant remote access");
            tile.stop();
            nether.setBlockAndUpdate(pos, before);
            // Allow the fixture's newly generated Nether chunk to finish unloading.
            test.runAfterDelay(60, test::succeed);
        });
    }

    @GameTest(template = "phase2", batch = "veins", timeoutTicks = 160)
    public static void lastRichBatchIsNotDuplicatedByTwoConcurrentMiners(GameTestHelper test) {
        var world = test.getLevel();
        var owner = MinerOwner.create(test);
        var pos = test.absolutePos(POS).offset(128, 0, 0);
        var original = world.getBlockState(pos);
        world.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        var first = miner(test, owner, true);
        var second = miner(test, owner, true, POS.above(4));
        for (var machine : java.util.List.of(first, second)) {
            owner.setPos(pos.getCenter());
            var remote = EnthalpyItems.REMOTE_VEIN_RESONATOR.toStack();
            owner.setItemInHand(InteractionHand.MAIN_HAND, remote);
            test.assertTrue(EnthalpyItems.REMOTE_VEIN_RESONATOR.get().survey(owner, InteractionHand.MAIN_HAND, pos), "Record shared point");
            equip(test, owner, machine, remote);
            machine.getEnergyContainer().setEnergy(30_000);
            machine.start();
        }
        test.runAtTickTime(15, () -> {
            int a = count(first, Items.RAW_IRON);
            int b = count(second, Items.RAW_IRON);
            test.assertTrue(Math.min(a, b) == 3 && Math.max(a, b) == 9 && first.getEnergyContainer().isEmpty()
                    && second.getEnergyContainer().isEmpty(), "One credit for two complete batches, got " + a + "/" + b);
            first.stop();
            second.stop();
            world.setBlockAndUpdate(pos, original);
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "veins")
    public static void componentRemovalDoesNotVoidStoredJoules(GameTestHelper test) {
        var owner = MinerOwner.create(test);
        var tile = miner(test, owner, true);
        var energy = tile.getEnergyContainer();
        long maximum = energy.getMaxEnergy();
        energy.setEnergy(maximum);
        var recovered = MachineUpgrades.removeComponent(tile);
        test.assertTrue(energy.getMaxEnergy() * 5 == maximum && energy.getEnergy() == maximum && energy.getNeeded() == 0,
                "Keep surplus when removing dragonsteel integral");
        test.assertTrue(energy.insert(1, mekanism.api.Action.EXECUTE, mekanism.api.AutomationType.EXTERNAL) == 1,
                "Do not accept incoming energy while over capacity");
        test.assertTrue(energy.extract(17, mekanism.api.Action.EXECUTE, mekanism.api.AutomationType.INTERNAL) == 17
                && energy.getEnergy() == maximum - 17, "Draining surplus must not clamp it to the new limit");
        MachineUpgrades.installComponent(tile, recovered);
        test.assertTrue(energy.getMaxEnergy() == maximum && energy.getNeeded() == 17, "Restore integral capacity exactly");
        test.succeed();
    }

    @GameTest(template = "phase2", batch = "veins")
    public static void silkUsesNativePriceAndPreservesPhysicalSwitches(GameTestHelper test) {
        var owner = MinerOwner.create(test);
        var tile = miner(test, owner, false);
        tile.toggleSilkTouch();
        tile.toggleAutoPull();
        tile.toggleAutoEject();
        equip(test, owner, tile, EnthalpyItems.VEIN_RESONATOR.toStack());
        var state = MinerBridge.of(tile);
        test.assertTrue(!tile.getSilkTouch() && !tile.getDoPull() && tile.getDoEject(), "Virtual mode keeps ejection and has no pull");
        tile.toggleAutoPull();
        test.assertTrue(!tile.getDoPull(), "Even a direct pull command cannot change the physical setting");
        tile.toggleSilkTouch();
        var view = state.snapshot();
        long multiplier = MekanismConfig.general.minerSilkMultiplier.get();
        test.assertTrue(view.silkAvailable() && view.silkApplied() && view.energy() == 16_000 * multiplier
                && view.perTick() == 4_000 * multiplier && view.ticks() == 4, "Read the configurable MEK price once: " + view);
        test.assertTrue(view.entries().getFirst().item().equals(ResourceLocation.parse("minecraft:iron_ore"))
                && view.entries().get(1).locked(), "Switch to original ore, retaining the sample gate");
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COPPER_ORE));
        test.assertTrue(!state.control(owner, VirtualMining.Action.CALIBRATE), "Silk output cannot bypass the raw copper sample");
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.RAW_COPPER));
        test.assertTrue(state.control(owner, VirtualMining.Action.CALIBRATE) && !state.snapshot().entries().get(1).locked(),
                "The original calibration still works");
        test.assertTrue(state.control(owner, VirtualMining.Action.MODE) && tile.getDoPull() && tile.getDoEject() && tile.getSilkTouch(),
                "Physical pull and silk restored on exit");
        tile.toggleSilkTouch();
        test.assertTrue(state.control(owner, VirtualMining.Action.MODE) && tile.getSilkTouch() && !tile.getDoPull(),
                "Virtual silk setting is independent and survives a round trip");
        test.succeed();
    }

    @GameTest(template = "phase2", batch = "veins", timeoutTicks = 100)
    public static void togglingSilkDoesNotRepriceAnInFlightBatch(GameTestHelper test) {
        var owner = MinerOwner.create(test);
        var tile = miner(test, owner, false);
        equip(test, owner, tile, EnthalpyItems.VEIN_RESONATOR.toStack());
        var state = MinerBridge.of(tile);
        state.control(owner, VirtualMining.Action.LAYER);
        var energy = tile.getEnergyContainer();
        energy.setEnergy(6_000);
        tile.start();
        test.runAtTickTime(7, () -> {
            test.assertTrue(state.paid() == 6_000, "Initial normal debit");
            tile.toggleSilkTouch();
            var saved = tile.saveWithFullMetadata(test.getLevel().registryAccess());
            tile.reset();
            tile.loadWithComponents(saved, test.getLevel().registryAccess());
        });
        test.runAtTickTime(12, () -> {
            var view = state.snapshot();
            test.assertTrue(view.pendingSilk() && !view.silkApplied() && view.energy() == 16_000 && state.paid() == 6_000,
                    "Old quote must survive a toggle and NBT reload: " + view);
            energy.setEnergy(22_000);
        });
        test.runAtTickTime(22, () -> {
            var view = state.snapshot();
            test.assertTrue(count(tile, Items.RAW_IRON) == 2 && count(tile, Items.DEEPSLATE_IRON_ORE) == 0
                    && view.silkApplied() && state.paid() == 12_000 && view.energy() == 48_000,
                    "Old output delivered, next batch uses the pack price and item: " + view);
            tile.toggleSilkTouch();
            var saved = tile.saveWithFullMetadata(test.getLevel().registryAccess());
            tile.reset();
            tile.loadWithComponents(saved, test.getLevel().registryAccess());
            energy.setEnergy(36_000);
        });
        test.runAtTickTime(34, () -> {
            test.assertTrue(count(tile, Items.RAW_IRON) == 2 && count(tile, Items.DEEPSLATE_IRON_ORE) == 1
                    && count(tile, Items.IRON_ORE) == 0 && state.paid() == 0 && energy.isEmpty() && !tile.getSilkTouch(),
                    "Finish exactly one silk batch for 48000 J after turning it off");
            tile.stop();
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "veins", timeoutTicks = 60)
    public static void newAmplifiersSpeedUpTheRunningJobAtOnce(GameTestHelper test) {
        var owner = MinerOwner.create(test);
        var tile = miner(test, owner, false);
        equip(test, owner, tile, EnthalpyItems.VEIN_RESONATOR.toStack());
        var state = MinerBridge.of(tile);
        state.control(owner, VirtualMining.Action.LAYER);
        var energy = tile.getEnergyContainer();
        energy.setEnergy(6_000);
        tile.start();
        test.runAtTickTime(7, () -> {
            test.assertTrue(state.paid() == 6_000 && state.snapshot().energy() == 16_000, "Three eighths of the job are paid");
            AddonPowerTest.amplify(test, tile, 0, EnthalpyItems.MACHINE_SPEED_AUGMENT.toStack());
        });
        test.runAtTickTime(9, () -> {
            test.assertTrue(state.snapshot().energy() == 35_200 && state.paid() == 13_200 && state.status().equals("power"),
                    "Twice the speed costs 2.2 times the power, with the same share paid: " + state.paid() + " " + state.snapshot());
            energy.setEnergy(22_000);
        });
        test.runAtTickTime(16, () -> {
            test.assertTrue(count(tile, Items.RAW_IRON) == 2 && energy.isEmpty() && state.paid() == 0, "The rest of the price must finish the job");
            tile.stop();
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "veins", timeoutTicks = 140)
    public static void actualBackPortEjectsWithoutPullingReplacementItems(GameTestHelper test) {
        var owner = MinerOwner.create(test);
        var tile = miner(test, owner, false);
        var world = test.getLevel();
        var origin = tile.getBlockPos();
        var block = tile.getBlockState();
        Attribute.get(block, AttributeHasBounding.class).placeBoundingBlocks(world, origin, block);
        var back = tile.getOppositeDirection();
        var output = origin.above().relative(back, 2);
        var input = origin.above(2);
        world.setBlockAndUpdate(output, Blocks.BARREL.defaultBlockState());
        world.setBlockAndUpdate(input, Blocks.BARREL.defaultBlockState());
        var receiver = (BarrelBlockEntity) world.getBlockEntity(output);
        var supply = (BarrelBlockEntity) world.getBlockEntity(input);
        supply.setItem(0, new ItemStack(Items.STONE, 16));
        tile.toggleAutoPull();
        equip(test, owner, tile, EnthalpyItems.VEIN_RESONATOR.toStack());
        var state = MinerBridge.of(tile);
        state.control(owner, VirtualMining.Action.LAYER);
        tile.toggleSilkTouch();
        tile.getEnergyContainer().setEnergy(48_000);
        tile.start();
        test.runAtTickTime(14, () -> {
            test.assertTrue(count(tile, Items.DEEPSLATE_IRON_ORE) == 1 && receiver.isEmpty(), "Keep output when ejection is off");
            tile.toggleAutoEject();
        });
        test.runAtTickTime(32, () -> {
            test.assertTrue(count(tile, Items.DEEPSLATE_IRON_ORE) == 0 && receiver.countItem(Items.DEEPSLATE_IRON_ORE) == 1
                    && supply.countItem(Items.STONE) == 16 && tile.getEnergyContainer().isEmpty(), "Real upper rear port, exact charge, no pull");
            tile.toggleAutoEject();
            tile.getEnergyContainer().setEnergy(48_000);
        });
        test.runAtTickTime(48, () -> {
            test.assertTrue(receiver.countItem(Items.DEEPSLATE_IRON_ORE) == 1 && count(tile, Items.DEEPSLATE_IRON_ORE) == 1
                    && !tile.getDoPull(), "Disabling ejection must leave the second batch in the miner");
            tile.stop();
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "veins")
    public static void defaultSpeedKeepsTheBatchPriceAndRechargeInterval(GameTestHelper test) {
        var end = test.getLevel().getServer().getLevel(Level.END);
        var rules = VeinRules.get(end);
        var zone = rules.zone(end);
        long now = end.getServer().overworld().getGameTime();
        var reserve = VeinLedger.get(end).region(end, new BlockPos(65, 64, -1), rules, zone, false);
        test.assertTrue(reserve != null && reserve.balance(now, zone) == 4096 && zone.rechargeTicks() == 1200,
                "Use the actual built-in reserve and recovery interval");
        // Dragonsteel x5 and three stellar amplifiers give x50 speed and x50 times 1.5 cubed energy, a tenth of it with eight energy upgrades.
        var tile = miner(test, MinerOwner.create(test), true);
        for (int slot = 0; slot < 3; slot++) {
            AddonPowerTest.amplify(test, tile, slot, EnthalpyItems.STELLAR_FLUX_LINKAGE_AMPLIFIER.toStack());
        }
        tile.getComponent().addUpgrades(mekanism.api.Upgrade.ENERGY, 8);
        int duration = 16;
        var price = VirtualMiner.Quote.of(tile, rules.cost(ResourceLocation.parse("mekenthalpy:a")), false, false);
        test.assertTrue(price.ticks() == duration && price.joules() == 54_000_000 && price.perTick() == 3_375_000,
                "An amplified A-tier job should run eight times faster without raising its price again " + price);
        for (var entry : java.util.Map.of("a", 16, "b", 24, "c", 32, "d", 48, "ie", 2).entrySet()) {
            var cost = rules.cost(ResourceLocation.parse("mekenthalpy:" + entry.getKey()));
            var quote = VirtualMiner.Quote.of(tile, cost, false, false);
            test.assertTrue(cost.speedMultiplier() == 8 && quote.ticks() == entry.getValue() && 1_000 * quote.joules() == 16_875 * cost.joules(),
                    "Expected 16.875 times the joules and faster first delivery for " + entry.getKey() + ": " + quote);
        }
        test.assertTrue(rules.cost(ResourceLocation.parse("packprobe:cheap")).speedMultiplier() == 1,
                "An existing pack's own price file keeps its original speed");
        int batches = 0;
        while (batches < 5000 && reserve.spend(now + (long) duration * (batches + 1), zone)) batches++;
        test.assertTrue(batches == 4151, "A 16-tick job should run rich for 4151 cycles including recovery: " + batches);
        long endTime = now + (long) batches * duration;
        test.assertTrue(reserve.balance(endTime, zone) == 0 && reserve.balance(endTime + 1200, zone) == 1,
                "One credit after another 1200 game ticks");
        LogUtils.getLogger().info("MKE_VEINS_RESERVE_OK capacity=4096 jobs={} durationTicks={}", batches, endTime - now);
        test.succeed();
    }
}
