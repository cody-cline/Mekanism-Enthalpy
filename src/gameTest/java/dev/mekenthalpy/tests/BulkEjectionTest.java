package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.RelativeSide;
import mekanism.api.Upgrade;
import mekanism.api.inventory.IInventorySlot;
import mekanism.common.block.attribute.Attribute;
import mekanism.common.inventory.slot.InputInventorySlot;
import mekanism.common.inventory.slot.OutputInventorySlot;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tile.TileEntityEnergyCube;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.factory.TileEntityFactory;
import mekanism.common.tile.transmitter.TileEntityLogisticalTransporter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

@GameTestHolder("mekenthalpyejectqa")
@PrefixGameTestTemplate(false)
public final class BulkEjectionTest {
    static final int STACK = 1024;
    private static final int NATIVE_POLL_PERIOD = 11;
    private static final int LATENCY_SAMPLES = 12;
    private static final int RESERVE_PER_LANE = 42;
    private static final int PARTIAL_RECEIVER_SPACE = 37;
    private static final List<Item> PRODUCTS = List.of(Items.IRON_INGOT, Items.GOLD_INGOT, Items.COPPER_INGOT, Items.REDSTONE,
            Items.LAPIS_LAZULI, Items.EMERALD, Items.DIAMOND, Items.QUARTZ, Items.COBBLESTONE, Items.COBBLED_DEEPSLATE,
            Items.NETHERRACK, Items.GRAVEL, Items.SAND, Items.RAW_IRON, Items.RAW_GOLD, Items.RAW_COPPER, Items.CHARCOAL);

    @GameTest(template = "phase2", batch = "advancedBulkEjection", timeoutTicks = 1800)
    public static void compareTenThousandItemsThroughChestAndMekPipes(GameTestHelper test) {
        var direct = setup(test, "direct_stock", 0, 0, false);
        var directFast = setup(test, "direct_augment", 4, 0, true);
        var pipe = setup(test, "pipe_stock", 8, 4, false);
        var pipeFast = setup(test, "pipe_augment", 12, 4, true);
        var blocked = setup(test, "blocked_augment", 16, 0, true);
        blocked.fillReceiver(test);
        List<Trial> trials = List.of(direct, directFast, pipe, pipeFast, blocked);
        test.runAfterDelay(22, () -> {
            long start = test.getLevel().getGameTime();
            trials.forEach(trial -> trial.begin(start, test));
            test.runAfterDelay(30, () -> {
                test.assertTrue(blocked.stored() == PRODUCTS.size() * STACK && blocked.delivered() == 0,
                        "All items must stay in the advanced factory while the exit is full");
                blocked.clearReceiver(test);
                blocked.start = test.getLevel().getGameTime();
            });
            test.succeedWhen(() -> {
                long now = test.getLevel().getGameTime();
                for (var trial : trials) {
                    trial.observe(now);
                }
                test.assertTrue(trials.stream().allMatch(trial -> trial.complete >= 0),
                        "Await all large transfers: " + trials.stream().map(trial -> trial.name + "=" + trial.delivered()).toList());
                for (var trial : trials) {
                    test.assertTrue(trial.fullyDelivered() && PRODUCTS.stream().allMatch(item -> trial.count(item) == STACK),
                            "Every item type must be present exactly once in " + trial.name);
                    LogUtils.getLogger().info("MKE_BULK_EJECT_OK {} items={} first_ticks={} last_ticks={} transfers_observed={} peak_in_transit={}",
                            trial.name, trial.delivered(), trial.first, trial.complete, trial.receipts, trial.peakTransit);
                }
                test.assertTrue(directFast.complete < direct.complete && pipeFast.complete < pipe.complete
                                && blocked.first >= 0 && blocked.first <= 12,
                        "Accelerated trials must drain faster and the blocked outlet must recover within its configured retry interval");
            });
        });
    }

    @GameTest(template = "phase2", batch = "advancedEjectionLatency", timeoutTicks = 3600)
    public static void measureLatencyAcrossPollPhases(GameTestHelper test) {
        var direct = setup(test, "latency_direct_stock", 0, 0, false);
        var directFast = setup(test, "latency_direct_augment", 4, 0, true);
        var pipe = setup(test, "latency_pipe_stock", 8, 4, false);
        var pipeFast = setup(test, "latency_pipe_augment", 12, 4, true);
        var blocked = setup(test, "latency_blocked_stock", 16, 0, false);
        var blockedFast = setup(test, "latency_blocked_augment", 20, 0, true);
        runLatencySample(test, List.of(direct, directFast, pipe, pipeFast, blocked, blockedFast),
                List.of(blocked, blockedFast), test.getLevel().getGameTime(), 0);
    }

    @GameTest(template = "phase2", batch = "advancedEjectionBackpressure", timeoutTicks = 800)
    public static void runningFactoriesSettleOnlyWhatFitsWhenReceiversReopen(GameTestHelper test) {
        var direct = new ProcessingTrial(test, "blocked_live_direct", 0, 0);
        var pipe = new ProcessingTrial(test, "blocked_live_pipe", 4, 4);
        var healthy = new ProcessingTrial(test, "open_live_pipe", 8, 4);
        var blocked = List.of(direct, pipe);
        var trials = List.of(direct, pipe, healthy);
        blocked.forEach(trial -> trial.transfer.fillReceiver(test));
        int fullOutput = PRODUCTS.size() * STACK;
        int allInput = PRODUCTS.size() * (STACK + RESERVE_PER_LANE);
        test.startSequence()
            .thenExecuteAfter(22, () -> trials.forEach(trial -> trial.addRawIron(test, STACK)))
            .thenExecuteAfter(24, () -> trials.forEach(trial -> trial.addRawIron(test, RESERVE_PER_LANE)))
            .thenExecuteAfter(STACK / 3 + 40, () -> {
                for (var trial : blocked) {
                    trial.assertState(test, fullOutput, fullOutput, 0);
                    trial.allowPartialDelivery(test);
                }
                healthy.assertState(test, allInput, 0, allInput);
            }).thenExecuteAfter(72, () -> {
                for (var trial : blocked) {
                    trial.assertState(test, fullOutput + PARTIAL_RECEIVER_SPACE, fullOutput, PARTIAL_RECEIVER_SPACE);
                    trial.unblockReceiver(test);
                }
            }).thenExecuteAfter(72, () -> {
                for (var trial : trials) {
                    trial.assertState(test, allInput, 0, allInput);
                    LogUtils.getLogger().info("MKE_LIVE_EJECT_OK {} ingots={} charged_joules={} peak_in_transit={}",
                            trial.transfer.name, allInput, trial.paid, trial.transfer.peakTransit);
                }
            }).thenSucceed();
    }

    /** Real Evolved production, Sophia receivers and both transport paths under one server tick load. */
    public static void industrialStress(GameTestHelper test) {
        final int count = 16;
        var trials = new ArrayList<ProcessingTrial>();
        var level = test.getLevel();
        // Keep every row within the same compact four-by-four site and ticket the complete site.
        var chunks = new java.util.HashSet<net.minecraft.world.level.ChunkPos>();
        for (int x = 0; x <= 36; x += 4) for (int z = 0; z <= 16; z += 4) {
            var pos = test.absolutePos(new BlockPos(x, 3, z));
            var chunk = new net.minecraft.world.level.ChunkPos(pos);
            if (chunks.add(chunk)) level.setChunkForced(chunk.x, chunk.z, true);
        }
        for (int i = 0; i < count; i++) {
            var trial = new ProcessingTrial(test, "stress_" + i, (i % 4) * 4, i % 3 == 0 ? 0 : 4, (i / 4) * 9);
            trials.add(trial);
            if (i % 4 == 0) trial.transfer.fillReceiver(test);
        }
        int all = PRODUCTS.size() * (STACK + RESERVE_PER_LANE);
        int full = PRODUCTS.size() * STACK;
        var samples = new ArrayList<Long>();
        var server = test.getLevel().getServer();
        long start = test.getLevel().getGameTime();
        test.onEachTick(() -> {
            long elapsed = test.getLevel().getGameTime() - start;
            if (elapsed >= 120 && elapsed < 400) {
                var history = server.getTickTimesNanos();
                long nanos = history[Math.floorMod(server.getTickCount() - 1, history.length)];
                if (nanos > 0) samples.add(nanos);
            }
        });
        test.startSequence().thenExecuteAfter(60, () -> trials.forEach(trial -> trial.addRawIron(test, STACK)))
              .thenExecuteAfter(24, () -> trials.forEach(trial -> trial.addRawIron(test, RESERVE_PER_LANE)))
              .thenExecuteAfter(390, () -> {
                  for (int i = 0; i < count; i += 4) {
                      var trial = trials.get(i);
                      trial.assertState(test, full, full, 0);
                      trial.unblockReceiver(test);
                  }
              }).thenWaitUntil(() -> {
                  test.assertTrue(trials.stream().allMatch(trial -> trial.transfer.count(Items.IRON_INGOT) == all),
                        "Await all sixteen receivers: " + trials.stream().map(trial -> trial.transfer.count(Items.IRON_INGOT)).toList());
              }).thenExecute(() -> {
                  for (var trial : trials) trial.assertState(test, all, 0, all);
                  samples.sort(Long::compare);
                  test.assertTrue(samples.size() >= 250, "Insufficient completed tick samples");
                  double mean = samples.stream().mapToLong(Long::longValue).average().orElseThrow() / 1000000.0;
                  double p95 = samples.get((int) Math.ceil(samples.size() * 0.95) - 1) / 1000000.0;
                  double peak = samples.getLast() / 1000000.0;
                  long energy = trials.stream().mapToLong(trial -> trial.paid).sum();
                  for (var chunk : chunks) level.setChunkForced(chunk.x, chunk.z, false);
                  LogUtils.getLogger().info("MKE_STRESS_OK factories={} lines={} ingots={} joules={} samples={} mean_ms={} p95_ms={} peak_ms={}",
                        count, count * PRODUCTS.size(), count * all, energy, samples.size(), mean, p95, peak);
              }).thenSucceed();
    }

    private static void runLatencySample(GameTestHelper test, List<Trial> trials, List<Trial> blockedTrials,
            long phaseOrigin, int sample) {
        long earliestStart = test.getLevel().getGameTime() + 22;
        int phase = sample % NATIVE_POLL_PERIOD;
        long start = earliestStart + Math.floorMod(phase - (earliestStart - phaseOrigin), NATIVE_POLL_PERIOD);
        test.runAfterDelay(start - test.getLevel().getGameTime(), () -> {
            long now = test.getLevel().getGameTime();
            trials.forEach(trial -> trial.clearReceiver(test));
            blockedTrials.forEach(trial -> trial.fillReceiver(test));
            trials.forEach(trial -> trial.begin(now, test));
            test.runAfterDelay(30 + sample, () -> {
                for (var trial : blockedTrials) {
                    test.assertTrue(trial.stored() == PRODUCTS.size() * STACK && trial.delivered() == 0,
                            "The full receiver must retain all output in its source factory: " + trial.name);
                    trial.clearReceiver(test);
                    trial.start = test.getLevel().getGameTime();
                }
            });
            test.startSequence().thenWaitUntil(() -> {
                long tick = test.getLevel().getGameTime();
                trials.forEach(trial -> trial.observe(tick));
                test.assertTrue(trials.stream().allMatch(trial -> trial.complete >= 0),
                        "Await latency sample " + (sample + 1) + ": "
                                + trials.stream().map(trial -> trial.name + "=" + trial.delivered()).toList());
            }).thenExecute(() -> {
                for (var trial : trials) {
                    test.assertTrue(trial.fullyDelivered() && PRODUCTS.stream().allMatch(item -> trial.count(item) == STACK),
                            "Latency sample must conserve each product: " + trial.name);
                    LogUtils.getLogger().info("MKE_EJECT_LATENCY sample={} phase={} trial={} first_ticks={} last_ticks={} items={}",
                            sample + 1, phase, trial.name, trial.first, trial.complete, trial.delivered());
                }
                if (sample + 1 == LATENCY_SAMPLES) {
                    test.succeed();
                } else {
                    runLatencySample(test, trials, blockedTrials, phaseOrigin, sample + 1);
                }
            });
        });
    }

    private static Trial setup(GameTestHelper test, String name, int lane, int pipeCount, boolean fast) {
        return setup(test, name, lane, pipeCount, fast, 0);
    }

    private static Trial setup(GameTestHelper test, String name, int lane, int pipeCount, boolean fast, int column) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(1 + column, 3, lane));
        var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("evolvedmekanism:multiversal_smelting_factory"));
        test.assertTrue(block != Blocks.AIR, "The real multiversal factory must be present");
        Direction facing = Direction.EAST;
        level.setBlockAndUpdate(pos, Attribute.setFacing(block.defaultBlockState(), facing));
        var tile = (TileEntityFactory<?>) level.getBlockEntity(pos);
        var output = tile.getInventorySlots(null).stream().filter(OutputInventorySlot.class::isInstance).toList();
        test.assertTrue(output.size() == PRODUCTS.size(), "Expected seventeen real Evolved production lanes");
        var receiverPos = pos.relative(facing, pipeCount + 1);
        boolean sophisticated = ModList.get().isLoaded("sophisticatedstorage");
        var chest = sophisticated ? BuiltInRegistries.BLOCK.get(ResourceLocation.parse("sophisticatedstorage:netherite_chest")) : Blocks.CHEST;
        test.assertTrue(chest != Blocks.AIR, "Expected the real target chest");
        level.setBlockAndUpdate(receiverPos, chest.defaultBlockState());
        var pipes = new ArrayList<TileEntityLogisticalTransporter>(pipeCount);
        for (int step = pipeCount; step > 0; step--) {
            var pipePos = pos.relative(facing, step);
            level.setBlockAndUpdate(pipePos, MekanismBlocks.ULTIMATE_LOGISTICAL_TRANSPORTER.get().defaultBlockState());
            pipes.add((TileEntityLogisticalTransporter) level.getBlockEntity(pipePos));
        }
        if (sophisticated) {
            installStackUpgrade(test, level.getBlockEntity(receiverPos));
        }
        var receiver = level.getCapability(Capabilities.ItemHandler.BLOCK, receiverPos, facing.getOpposite());
        test.assertTrue(receiver != null && receiver.getSlotLimit(0) >= STACK, "The real chest port must accept large stacks");
        LogUtils.getLogger().info("MKE_BULK_EJECT_RECEIVER {} {} slots={}, slot_limit={}", name,
                BuiltInRegistries.BLOCK.getKey(chest), receiver.getSlots(), receiver.getSlotLimit(0));
        var items = tile.getConfig().getConfig(TransmissionType.ITEM);
        for (RelativeSide side : RelativeSide.values()) {
            items.setDataType(side == RelativeSide.FRONT ? DataType.OUTPUT : DataType.NONE, side);
        }
        if (fast) {
            var component = EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack();
            var ejector = EnthalpyItems.BULK_EJECTION_AUGMENT.toStack();
            test.assertTrue(MachineUpgrades.installComponent(tile, component) == MachineUpgrades.InstallResult.INSTALLED
                            && MachineUpgrades.installAugment(tile, MachineUpgrades.EJECTION_SOCKET, ejector) == MachineUpgrades.InstallResult.INSTALLED,
                    "The ejection augment must install on the external high-tier factory");
        }
        items.setEjecting(true);
        return new Trial(sophisticated ? "sophisticated_" + name : name, tile, output, receiver, pipes);
    }

    private static void installStackUpgrade(GameTestHelper test, BlockEntity chest) {
        try {
            var wrapper = chest.getClass().getMethod("getStorageWrapper").invoke(chest);
            var upgrades = (IItemHandler) wrapper.getClass().getMethod("getUpgradeHandler").invoke(wrapper);
            var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse("sophisticatedstorage:stack_upgrade_tier_4"));
            test.assertTrue(item != Items.AIR && upgrades.insertItem(0, item.getDefaultInstance(), false).isEmpty()
                            && upgrades.getStackInSlot(0).is(item), "Expected a real installed tier-four Sophisticated Storage stack upgrade");
        } catch (ReflectiveOperationException error) {
            throw new AssertionError("Sophisticated Storage public upgrade handler could not be resolved", error);
        }
    }

    private static final class Trial {
        private final String name;
        private final TileEntityFactory<?> factory;
        private final List<? extends IInventorySlot> source;
        private final IItemHandler receiver;
        private final List<TileEntityLogisticalTransporter> pipes;
        private int peakTransit;
        private long start;
        private long first = -1;
        private long complete = -1;
        private int previous;
        private int receipts;

        private Trial(String name, TileEntityFactory<?> factory, List<? extends IInventorySlot> source, IItemHandler receiver,
                      List<TileEntityLogisticalTransporter> pipes) {
            this.name = name;
            this.factory = factory;
            this.source = source;
            this.receiver = receiver;
            this.pipes = pipes;
        }

        private void begin(long tick, GameTestHelper test) {
            start = tick;
            first = -1;
            complete = -1;
            previous = 0;
            receipts = 0;
            peakTransit = 0;
            for (int i = 0; i < source.size(); i++) {
                var stack = new ItemStack(PRODUCTS.get(i), STACK);
                test.assertTrue(source.get(i).getLimit(stack) >= STACK, "BigStacks must supply real 1024-item outputs");
                source.get(i).setStack(stack);
            }
        }

        private void observe(long now) {
            int count = delivered();
            checkTransit(PRODUCTS.size() * STACK, count);
            if (count > previous) {
                receipts++;
                previous = count;
            }
            if (count > 0 && first < 0) {
                first = now - start;
            }
            if (count == PRODUCTS.size() * STACK && complete < 0) {
                complete = now - start;
            }
        }

        private int inTransit() {
            int moving = 0;
            for (var pipe : pipes) {
                for (var stack : pipe.getTransmitter().getTransit()) {
                    moving += stack.itemStack.getCount();
                }
            }
            return moving;
        }

        private void checkTransit(int produced, int arrived) {
            int waiting = stored();
            int moving = inTransit();
            peakTransit = Math.max(peakTransit, moving);
            // The wait sequence retries GameTest assertions. A single inconsistent tick must stay fatal.
            if (waiting + moving + arrived != produced) {
                throw new IllegalStateException(name + " produced=" + produced + " stored=" + waiting + " moving=" + moving + " received=" + arrived);
            }
        }

        private boolean fullyDelivered() {
            return stored() == 0 && inTransit() == 0 && (pipes.isEmpty() || peakTransit > 0);
        }

        private int stored() {
            return source.stream().mapToInt(IInventorySlot::getCount).sum();
        }

        private int delivered() {
            int count = 0;
            for (int slot = 0; slot < receiver.getSlots(); slot++) {
                var stack = receiver.getStackInSlot(slot);
                if (PRODUCTS.contains(stack.getItem())) {
                    count += stack.getCount();
                }
            }
            return count;
        }

        private int count(Item item) {
            int count = 0;
            for (int slot = 0; slot < receiver.getSlots(); slot++) {
                var stack = receiver.getStackInSlot(slot);
                if (stack.is(item)) {
                    count += stack.getCount();
                }
            }
            return count;
        }

        private void fillReceiver(GameTestHelper test) {
            for (int slot = 0; slot < receiver.getSlots(); slot++) {
                if (receiver.getSlotLimit(slot) > 0) {
                    var blocker = new ItemStack(Items.SNOW_BLOCK);
                    blocker.set(DataComponents.CUSTOM_NAME, Component.literal("Ejection test blocker " + slot));
                    test.assertTrue(receiver.insertItem(slot, blocker, false).isEmpty(), "Receiver rejected its blocker at slot " + slot);
                }
            }
            for (int slot = 0; slot < receiver.getSlots(); slot++) {
                if (receiver.getSlotLimit(slot) > 0) {
                    test.assertTrue(receiver.getStackInSlot(slot).is(Items.SNOW_BLOCK),
                            "Every usable receiver slot must contain a nonmatching stack: failed slot " + slot);
                }
            }
        }

        private void clearReceiver(GameTestHelper test) {
            for (int slot = 0; slot < receiver.getSlots(); slot++) {
                while (!receiver.getStackInSlot(slot).isEmpty()) {
                    test.assertTrue(!receiver.extractItem(slot, Integer.MAX_VALUE, false).isEmpty(), "The receiver must allow the blocker to be removed");
                }
            }
        }
    }

    private static final class ProcessingTrial {
        private final Trial transfer;
        private final List<? extends IInventorySlot> inputs;
        private final long feePerBatch;
        private int supplied;
        private int seededIron;
        private long paid;

        private ProcessingTrial(GameTestHelper test, String name, int lane, int pipeCount) {
            this(test, name, lane, pipeCount, 0);
        }

        private ProcessingTrial(GameTestHelper test, String name, int lane, int pipeCount, int column) {
            transfer = setup(test, name, lane, pipeCount, false, column);
            var factory = transfer.factory;
            factory.getComponent().addUpgrades(Upgrade.SPEED, 8);
            factory.getComponent().addUpgrades(Upgrade.ENERGY, 8);
            test.assertTrue(MachineUpgrades.installComponent(factory, EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT.toStack())
                    == MachineUpgrades.InstallResult.INSTALLED, "The running factory must accept the five-slot component");
            for (int slot = 0; slot < 4; slot++) {
                test.assertTrue(MachineUpgrades.installAugment(factory, slot, EnthalpyItems.MACHINE_SPEED_AUGMENT.toStack())
                        == MachineUpgrades.InstallResult.INSTALLED, "Each speed augment must install");
            }
            test.assertTrue(MachineUpgrades.installAugment(factory, MachineUpgrades.EJECTION_SOCKET, EnthalpyItems.BULK_EJECTION_AUGMENT.toStack())
                    == MachineUpgrades.InstallResult.INSTALLED, "The dedicated socket must accept bulk ejection");
            test.assertTrue(factory.getTicksRequired() == 1 && factory.getOperationsPerTick() == 3,
                    "The test must exercise one-tick smelting with three batches per lane");
            inputs = factory.getInventorySlots(null).stream().filter(InputInventorySlot.class::isInstance).toList();
            test.assertTrue(inputs.size() == PRODUCTS.size()
                            && transfer.source.stream().allMatch(slot -> slot.getLimit(Items.IRON_INGOT.getDefaultInstance()) == STACK),
                    "All seventeen lanes must have the expected input and output capacity");

            var level = test.getLevel();
            var cubePos = factory.getBlockPos().west();
            level.setBlockAndUpdate(cubePos, Attribute.setFacing(MekanismBlocks.CREATIVE_ENERGY_CUBE.get().defaultBlockState(), Direction.EAST));
            var cube = (TileEntityEnergyCube) level.getBlockEntity(cubePos);
            var supply = cube.getConfig().getConfig(TransmissionType.ENERGY);
            var target = factory.getConfig().getConfig(TransmissionType.ENERGY);
            for (var side : RelativeSide.values()) {
                supply.setDataType(side == RelativeSide.FRONT ? DataType.OUTPUT : DataType.NONE, side);
                target.setDataType(side == RelativeSide.BACK ? DataType.INPUT : DataType.NONE, side);
            }
            supply.setEjecting(true);
            cube.getEnergyContainer().setEnergy(cube.getEnergyContainer().getMaxEnergy());
            factory.getEnergyContainer().setEnergy(factory.getEnergyContainer().getMaxEnergy());
            feePerBatch = factory.getEnergyContainer().getEnergyPerTick();
            test.assertTrue(feePerBatch > 0, "Each batch must have a real energy cost");
            test.onEachTick(() -> {
                paid += factory.getLastUsage();
                int raw = inputs.stream().mapToInt(IInventorySlot::getCount).sum();
                transfer.checkTransit(supplied - raw, transfer.count(Items.IRON_INGOT) - seededIron);
            });
        }

        private void addRawIron(GameTestHelper test, int count) {
            for (var input : inputs) {
                var rawIron = new ItemStack(Items.RAW_IRON, input.getCount() + count);
                test.assertTrue(rawIron.getCount() <= input.getLimit(rawIron), "The supply must fit in its own input lane: " + transfer.name + " currently " + input.getCount());
                input.setStack(rawIron);
                supplied += count;
            }
        }

        private void allowPartialDelivery(GameTestHelper test) {
            var receiver = transfer.receiver;
            test.assertTrue(receiver.extractItem(0, 1, false).is(Items.SNOW_BLOCK), "The first receiver slot must be blocked");
            // Sophisticated Storage's item-specific capacity can exceed the handler's generic slot limit.
            var probe = new ItemStack(Items.IRON_INGOT, Integer.MAX_VALUE);
            int capacity = probe.getCount() - receiver.insertItem(0, probe, true).getCount();
            seededIron = capacity - PARTIAL_RECEIVER_SPACE;
            test.assertTrue(seededIron > 0 && receiver.insertItem(0, new ItemStack(Items.IRON_INGOT, seededIron), false).isEmpty(),
                    "The one open slot must accept a seed stack with exactly 37 pieces of space left");
            var overflow = new ItemStack(Items.IRON_INGOT, PARTIAL_RECEIVER_SPACE + 1);
            test.assertTrue(receiver.insertItem(0, overflow, true).getCount() == 1, "One open slot must have exactly 37 spaces left");
            LogUtils.getLogger().info("MKE_LIVE_EJECT_CAPACITY {} item_limit={} generic_slot_limit={}",
                    transfer.name, capacity, receiver.getSlotLimit(0));
        }

        private void unblockReceiver(GameTestHelper test) {
            var receiver = transfer.receiver;
            for (int slot = 0; slot < receiver.getSlots(); slot++) {
                if (receiver.getStackInSlot(slot).is(Items.SNOW_BLOCK)) {
                    test.assertTrue(receiver.extractItem(slot, 1, false).is(Items.SNOW_BLOCK), "The receiver must release its blocker");
                }
            }
        }

        private void assertState(GameTestHelper test, int processed, int waiting, int delivered) {
            int raw = inputs.stream().mapToInt(IInventorySlot::getCount).sum();
            int stored = transfer.stored();
            int arrived = transfer.count(Items.IRON_INGOT) - seededIron;
            test.assertTrue(raw == PRODUCTS.size() * (STACK + RESERVE_PER_LANE) - processed
                            && stored == waiting && arrived == delivered && paid == processed * feePerBatch
                            && transfer.inTransit() == 0 && (waiting != 0 || transfer.fullyDelivered()),
                    transfer.name + " must conserve raw iron, outputs and charged energy; actual raw=" + raw
                            + " waiting=" + stored + " arrived=" + arrived + " paid=" + paid + " fee=" + feePerBatch);
        }
    }
}
