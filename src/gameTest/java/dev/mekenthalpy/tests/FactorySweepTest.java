package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.integration.mekanism.MekanismMachineSupport;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.FluidTransposerTile;
import dev.mekenthalpy.machine.OrganicInfuserTile;
import dev.mekenthalpy.machine.RockMelterTile;
import dev.mekenthalpy.machine.SolidProcessorTile;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.IntUnaryOperator;
import java.util.stream.IntStream;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.IChemicalTank;
import mekanism.api.fluid.IExtendedFluidTank;
import mekanism.api.inventory.IInventorySlot;
import mekanism.common.block.attribute.Attribute;
import mekanism.common.block.attribute.AttributeTier;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismChemicals;
import mekanism.common.registries.MekanismFluids;
import mekanism.common.registries.MekanismItems;
import mekanism.common.resource.PrimaryResource;
import mekanism.common.resource.ResourceType;
import mekanism.common.tier.FactoryTier;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.component.config.slot.InventorySlotInfo;
import mekanism.common.tile.interfaces.IRedstoneControl.RedstoneControl;
import mekanism.common.tile.interfaces.ISideConfiguration;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Every factory in the registry does one real recipe of its family. A family without a job here fails the tests. */
@GameTestHolder("mekenthalpyboostqa")
@PrefixGameTestTemplate(false)
public final class FactorySweepTest {
    private static final int NATIVE_TICKS = 200;
    private static final int RUN_TICKS = 400;

    /** OVER_TIME is taken bit by bit while an item is worked on. PER_TICK too, but the total grows with the speed. */
    enum Use { PER_ITEM, OVER_TIME, PER_TICK, KEPT, RANDOM }

    /** What one finished item takes from its places or puts into them. Every lane has its own place, or all share a single one. */
    record Flow(Function<TileEntityMekanism, List<?>> places, Object dose, Use use) {
    }

    /** One recipe with its normal time and power. The first output shows how much a machine has made. */
    record Job(int ticks, int power, List<Flow> inputs, List<Flow> outputs) {
    }

    static final Map<String, Job> JOBS = Map.ofEntries(
            Map.entry("smelting", nativeJob(50, new ItemStack(Items.RAW_IRON), new ItemStack(Items.IRON_INGOT))),
            Map.entry("enriching", nativeJob(50, new ItemStack(Items.GLOWSTONE), new ItemStack(Items.GLOWSTONE_DUST, 4))),
            Map.entry("crushing", nativeJob(50, new ItemStack(Items.BONE), new ItemStack(Items.BONE_MEAL, 6))),
            Map.entry("compressing", nativeJob(100, MekanismItems.REFINED_OBSIDIAN_DUST.asStack(), MekanismItems.REFINED_OBSIDIAN_INGOT.asStack(),
                    new Flow(FactorySweepTest::chemical, MekanismChemicals.OSMIUM.asStack(NATIVE_TICKS), Use.OVER_TIME))),
            Map.entry("combining", nativeJob(50, new ItemStack(Items.FLINT), new ItemStack(Items.GRAVEL),
                    new Flow(shared(DataType.EXTRA), new ItemStack(Items.COBBLESTONE), Use.PER_ITEM))),
            Map.entry("purifying", nativeJob(200, new ItemStack(Items.RAW_IRON), processed(ResourceType.CLUMP, 2),
                    new Flow(FactorySweepTest::chemical, MekanismChemicals.OXYGEN.asStack(1), Use.PER_TICK))),
            Map.entry("injecting", nativeJob(400, new ItemStack(Items.RAW_IRON, 3), processed(ResourceType.SHARD, 8),
                    new Flow(FactorySweepTest::chemical, MekanismChemicals.HYDROGEN_CHLORIDE.asStack(1), Use.PER_TICK))),
            Map.entry("infusing", nativeJob(50, new ItemStack(Items.IRON_INGOT), MekanismItems.ENRICHED_IRON.asStack(),
                    new Flow(FactorySweepTest::chemical, MekanismChemicals.CARBON.asStack(10), Use.PER_ITEM))),
            Map.entry("sawing", new Job(NATIVE_TICKS, 50, List.of(each(DataType.INPUT, new ItemStack(Items.OAK_LOG))),
                    List.of(new Flow(tile -> every(tile, DataType.OUTPUT, 0, 2), new ItemStack(Items.OAK_PLANKS, 6), Use.PER_ITEM),
                            new Flow(tile -> every(tile, DataType.OUTPUT, 1, 2), MekanismItems.SAWDUST.asStack(), Use.RANDOM)))),
            Map.entry("centrifuging", new Job(50, 60, List.of(each(DataType.INPUT, new ItemStack(Items.PACKED_MUD))),
                    List.of(each(DataType.OUTPUT_1, new ItemStack(Items.DIRT)), each(DataType.OUTPUT_2, new ItemStack(Items.WHEAT)),
                            fluid(tile -> ((SolidProcessorTile) tile).liquid(), new FluidStack(Fluids.WATER, 125))))),
            Map.entry("pressing", new Job(120, 50, List.of(each(DataType.INPUT, new ItemStack(Items.GOLD_INGOT, 4)),
                    new Flow(shared(DataType.EXTRA), EnthalpyItems.GEAR_DIE.toStack(), Use.KEPT)),
                    List.of(each(DataType.OUTPUT, stack("gold_gear", 1))))),
            Map.entry("brewing", new Job(80, 30, List.of(each(DataType.INPUT, PotionContents.createItemStack(Items.POTION, Potions.WATER)),
                    new Flow(shared(DataType.EXTRA), new ItemStack(Items.NETHER_WART), Use.PER_ITEM)),
                    List.of(each(DataType.OUTPUT, PotionContents.createItemStack(Items.POTION, Potions.AWKWARD))))),
            Map.entry("crystallizing", new Job(60, 60, List.of(each(DataType.INPUT, MekanismItems.SALT.asStack()),
                    fluid(tile -> ((SolidProcessorTile) tile).liquid(), MekanismFluids.BRINE.asStack(2_000))),
                    List.of(each(DataType.OUTPUT, MekanismItems.SALT.asStack(2))))),
            Map.entry("pulverizing", new Job(80, 80, List.of(each(DataType.INPUT_1, new ItemStack(Items.ANDESITE, 2))),
                    List.of(each(DataType.OUTPUT_1, new ItemStack(Items.COBBLESTONE, 2)), each(DataType.OUTPUT_2, MekanismItems.QUARTZ_DUST.asStack())))),
            Map.entry("metal_reclaiming", new Job(600, 50, List.of(each(DataType.INPUT_1, new ItemStack(Items.COPPER_INGOT, 3)),
                    each(DataType.INPUT_2, stack("silver_ingot", 1)), each(DataType.EXTRA, new ItemStack(Items.REDSTONE, 4))),
                    List.of(each(DataType.OUTPUT_1, stack("signalum_ingot", 4))))),
            Map.entry("rock_melting", new Job(60, 500, List.of(each(DataType.INPUT, new ItemStack(Items.NETHERRACK))),
                    List.of(fluid(tile -> ((RockMelterTile) tile).outputPort(), new FluidStack(Fluids.LAVA, 125))))),
            Map.entry("fluid_transposing", new Job(60, 40, List.of(each(DataType.INPUT, new ItemStack(Items.DIRT, 4)),
                    fluids(tile -> ((FluidTransposerTile) tile)::inputTank, new FluidStack(Fluids.WATER, 1_000))),
                    List.of(each(DataType.OUTPUT, new ItemStack(Items.MUD, 4))))),
            Map.entry("organic_infusing", new Job(500, 100, List.of(each(DataType.INPUT_1, new ItemStack(Items.WHEAT_SEEDS)),
                    fluids(tile -> ((OrganicInfuserTile) tile)::liquid, new FluidStack(Fluids.WATER, 250))),
                    List.of(each(DataType.OUTPUT, new ItemStack(Items.WHEAT, 2)),
                            new Flow(tile -> tile.getInventorySlots(null).stream().filter(((OrganicInfuserTile) tile)::isSeedReturnSlot).toList(),
                                    new ItemStack(Items.WHEAT_SEEDS), Use.RANDOM)))));

    /** How many lanes the component and each of the three amplifiers cover, given the number of lanes. */
    record Setup(String name, ItemLike component, double factor, ItemLike amplifier, double bonus, double power, IntUnaryOperator... covered) {
        double speed(int lanes) {
            return mean(lanes, false);
        }

        double price(int lanes) {
            return mean(lanes, true);
        }

        /** Each covered lane counts with its component times one plus its amplifiers, the others with what is left. */
        private double mean(int lanes, boolean withPower) {
            double sum = 0;
            for (int lane = 0; lane < lanes; lane++) {
                double speed = 1, power = 1;
                for (int socket = 1; socket < covered.length; socket++) {
                    if (lane < covered[socket].applyAsInt(lanes)) {
                        speed += bonus;
                        power *= this.power;
                    }
                }
                if (covered.length > 0 && lane < covered[0].applyAsInt(lanes)) speed *= factor;
                sum += withPower ? speed * power : speed;
            }
            return sum / lanes;
        }

        void fit(GameTestHelper test, TileEntityMekanism tile) {
            int lanes = MachineUpgrades.lanes(tile);
            for (int socket = 0; socket < covered.length; socket++) {
                int count = covered[socket].applyAsInt(lanes);
                if (count == 0) continue;
                if (socket == 0) AddonPowerTest.component(test, tile, new ItemStack(component, count));
                else AddonPowerTest.amplify(test, tile, socket - 1, new ItemStack(amplifier, count));
            }
        }
    }

    private static final Setup PLAIN = new Setup("no parts", Items.AIR, 1, Items.AIR, 0, 1);
    private static final Setup HALF = new Setup("half the lanes", EnthalpyItems.RESONANT_INTEGRAL_COMPONENT, 4,
            EnthalpyItems.TWINITE_FLUX_LINKAGE_AMPLIFIER, 1.1, 0.9, lanes -> lanes / 2, lanes -> lanes / 2, lanes -> lanes, lanes -> 1);
    /** Slow, so that every job lasts long enough to be interrupted. */
    private static final Setup SLOW = new Setup("slow parts", EnthalpyItems.HARDENED_INTEGRAL_COMPONENT, 2,
            EnthalpyItems.MACHINE_SPEED_AUGMENT, 1, 1.1, lanes -> 2, lanes -> 1, lanes -> 2, lanes -> 0);
    /** The same speed formula for a single machine and for a factory whose new lanes have no parts yet. */
    private static final Setup SINGLE = new Setup("parts for one lane", EnthalpyItems.HARDENED_INTEGRAL_COMPONENT, 2,
            EnthalpyItems.MACHINE_SPEED_AUGMENT, 1, 1.1, lanes -> 1, lanes -> 1);
    /** Plain Mekanism starts the current item again after breaking a machine, and so do all other families. */
    private static final Set<String> KEEP_PROGRESS_WHEN_BROKEN = Set.of("crushing", "enriching", "combining");
    static final Setup FULL = new Setup("all lanes", EnthalpyItems.DRAGONSTEEL_INTEGRAL_COMPONENT, 5,
            EnthalpyItems.SHELLITE_FLUX_LINKAGE_AMPLIFIER, 1.1, 0.8, lanes -> lanes, lanes -> lanes, lanes -> lanes, lanes -> lanes);
    private static final List<Setup> SETUPS = List.of(PLAIN,
            new Setup("one lane", EnthalpyItems.STELLAR_INTEGRAL_COMPONENT, 12,
                    EnthalpyItems.STELLAR_FLUX_LINKAGE_AMPLIFIER, 3, 1.5, lanes -> 1, lanes -> 1, lanes -> 1, lanes -> 1),
            HALF, FULL,
            new Setup("all lanes, best parts", EnthalpyItems.STELLAR_INTEGRAL_COMPONENT, 12,
                    EnthalpyItems.STELLAR_FLUX_LINKAGE_AMPLIFIER, 3, 1.5, lanes -> lanes, lanes -> lanes, lanes -> lanes, lanes -> lanes));

    /** Gives a machine a fixed amount of work and counts everything that goes in and comes out. */
    static final class Run {
        final Block block;
        final Job job;
        final int lanes;
        final long items;
        final long[][] used, made;
        private final long[][] held, left;
        final boolean[] worked;
        final int[] finished;
        TileEntityMekanism tile;
        long energy;
        int ticks;
        private long charge;

        Run(TileEntityMekanism tile, long items) {
            this(tile, items, family(tile.getBlockState().getBlock()));
        }

        Run(TileEntityMekanism tile, long items, String family) {
            this.tile = tile;
            this.items = items;
            block = tile.getBlockState().getBlock();
            job = JOBS.get(family);
            lanes = MachineUpgrades.lanes(tile);
            worked = new boolean[lanes];
            finished = new int[lanes];
            held = count(job.inputs);
            used = count(job.inputs);
            left = count(job.inputs);
            made = count(job.outputs);
            for (int i = 0; i < left.length; i++) {
                var flow = job.inputs.get(i);
                int size = left[i].length;
                Arrays.fill(left[i], flow.use == Use.KEPT ? 1 : flow.use == Use.OVER_TIME || flow.use == Use.PER_TICK ? Long.MAX_VALUE : items * dose(flow.dose) * lanes / size);
            }
            refill();
        }

        private long[][] count(List<Flow> flows) {
            return flows.stream().map(flow -> new long[flow.places.apply(tile).size()]).toArray(long[][]::new);
        }

        /** The tick in which half of the first item is done. */
        int halfway(Setup setup) {
            return (int) (job.ticks / setup.speed(lanes) / 2);
        }

        void refill() {
            for (int i = 0; i < held.length; i++) {
                var flow = job.inputs.get(i);
                var places = flow.places.apply(tile);
                for (int lane = 0; lane < held[i].length; lane++) {
                    long added = add(places.get(lane), flow.dose, left[i][lane]);
                    if (left[i][lane] != Long.MAX_VALUE) left[i][lane] -= added;
                    held[i][lane] = amount(places.get(lane), flow.dose);
                }
            }
            var buffer = MekanismMachineSupport.energy(tile);
            buffer.setEnergy(buffer.getMaxEnergy());
            charge = buffer.getEnergy();
        }

        void tick() {
            ticks++;
            // The buffer can grow with the speed, so measure against what it held after refilling.
            energy += charge - MekanismMachineSupport.energy(tile).getEnergy();
            for (int i = 0; i < held.length; i++) {
                var flow = job.inputs.get(i);
                var places = flow.places.apply(tile);
                for (int lane = 0; lane < held[i].length; lane++) used[i][lane] += held[i][lane] - amount(places.get(lane), flow.dose);
            }
            for (int i = 0; i < made.length; i++) {
                var flow = job.outputs.get(i);
                var places = flow.places.apply(tile);
                for (int lane = 0; lane < made[i].length; lane++) {
                    long product = amount(places.get(lane), flow.dose);
                    if (product == 0) continue;
                    empty(places.get(lane), product);
                    made[i][lane] += product;
                    if (i == 0) for (int line = 0; line < lanes; line++) if (made[i].length == 1 || line == lane) finished[line] = ticks;
                }
            }
            for (int lane = 0; lane < lanes; lane++) {
                worked[lane] |= finished[lane] > 0 && made[0].length == lanes || MekanismMachineSupport.hasPaidProcessing(tile, lane);
            }
            refill();
        }

        String check(Setup setup) {
            double speed = setup.speed(lanes);
            return check(setup.name, new Expected(speed, duration(setup), setup.price(lanes), speed, 1));
        }

        private double duration(Setup setup) {
            double speed = setup.speed(lanes);
            // A lane can't finish more items in a tick than fit in its slots.
            double rate = Math.min(speed, job.inputs.stream().filter(flow -> flow.dose instanceof ItemStack && flow.use == Use.PER_ITEM)
                    .mapToDouble(flow -> job.ticks * (((ItemStack) flow.dose).getMaxStackSize() / dose(flow.dose))).min().orElse(speed));
            return items * job.ticks / rate;
        }

        double late(Setup setup) {
            return Arrays.stream(finished).average().orElseThrow() / duration(setup);
        }

        String check(String setup, Expected expected) {
            double speed = MachineUpgrades.speed(tile);
            double paid = energy / ((double) items * lanes * job.ticks * job.power);
            int first = Arrays.stream(finished).min().orElseThrow(), last = Arrays.stream(finished).max().orElseThrow();
            var wrong = new ArrayList<String>();
            if (Math.abs(speed - expected.speed) > 1e-6) wrong.add("speed");
            // A lane rounds the ticks of each item up or down at random, which evens out over all lanes.
            double slack = 1 + 2 * Math.sqrt(Math.min(items, expected.ticks));
            if (Math.abs(first - expected.ticks) > slack || Math.abs(last - expected.ticks) > slack) wrong.add("time");
            if (Math.abs(paid / expected.price - 1) > slackShare(expected)) wrong.add("energy");
            if (IntStream.range(0, lanes).anyMatch(lane -> !worked[lane]) && expected.ticks > 2 * items) wrong.add("idle lane");
            amounts(job.inputs, used, expected, wrong);
            amounts(job.outputs, made, expected, wrong);
            var line = "%s with %s: %d items per lane in %d to %d ticks (expected %.1f), speed x%.2f (x%.2f), energy x%.3f (x%.3f)%s".formatted(name(block),
                    setup, items, first, last, expected.ticks, speed, expected.speed, paid, expected.price, wrong.isEmpty() ? "" : " WRONG " + wrong);
            LogUtils.getLogger().info("MKE_FACTORY_SWEEP {}", line);
            return wrong.isEmpty() ? null : line;
        }

        /** One or two ticks of a single item, next to nothing for many. */
        private double slackShare(Expected expected) {
            return items == 1 ? 0.01 + 1.5 / expected.ticks : 0.02;
        }

        private void amounts(List<Flow> flows, long[][] counted, Expected expected, List<String> wrong) {
            for (int i = 0; i < counted.length; i++) {
                var flow = flows.get(i);
                if (flow.use == Use.RANDOM) continue;
                int size = counted[i].length;
                double wanted = flow.use == Use.KEPT ? 0 : (double) items * dose(flow.dose) * lanes / size;
                double slack = 0;
                if (flow.use == Use.OVER_TIME) {
                    wanted *= expected.done;
                    slack = wanted * slackShare(expected);
                } else if (flow.use == Use.PER_TICK) {
                    // These two use as many times more per item as they are faster, like Mekanism's speed upgrades. The use of a tick is random.
                    wanted *= job.ticks * expected.use;
                    slack = wanted * (expected.speed == 1 ? 0.25 : slackShare(expected));
                } else if (size == lanes && job.inputs.stream().noneMatch(input -> input.use == Use.PER_ITEM && input.places.apply(tile).size() >= lanes)) {
                    // Only the shared supply is limited, so a lane that rounds its ticks down more often gets more of it.
                    // That is up to half a tick per item, or half an item per tick when faster. Allow five standard deviations.
                    slack = (1 + 2.5 * Math.sqrt(Math.min(items, expected.ticks)) / Math.max(1, expected.ticks / items)) * dose(flow.dose);
                    if (Arrays.stream(counted[i]).sum() != items * lanes * dose(flow.dose)) wrong.add("total of " + flow.dose);
                }
                for (long amount : counted[i]) {
                    if (Math.abs(amount - wanted) > slack) {
                        wrong.add("%s: %s instead of %.0f".formatted(flow.dose, Arrays.toString(counted[i]), wanted));
                        break;
                    }
                }
            }
        }
    }

    /** Price and use are per item and relative to a machine without parts. Work that has to be done again counts twice in done. */
    record Expected(double speed, double ticks, double price, double use, double done) {
    }

    @GameTest(template = "phase2", batch = "factorySweepWork", timeoutTicks = 800)
    public static void everyFactoryWorksInAllLanesAtTheSharedSpeed(GameTestHelper test) {
        var yard = new Yard(test);
        var runs = new ArrayList<Run>();
        var setups = new ArrayList<Setup>();
        for (var block : factories(test)) {
            for (var setup : SETUPS) {
                var tile = yard.place(block);
                setup.fit(test, tile);
                int ticks = job(block).ticks;
                runs.add(new Run(tile, Math.max(1, (long) (RUN_TICKS * Math.min(ticks, setup.speed(MachineUpgrades.lanes(tile))) / ticks))));
                setups.add(setup);
            }
        }
        test.onEachTick(() -> runs.forEach(Run::tick));
        test.runAfterDelay(660, () -> {
            var wrong = new ArrayList<>(IntStream.range(0, runs.size()).mapToObj(i -> runs.get(i).check(setups.get(i))).filter(line -> line != null).toList());
            for (var setup : SETUPS) {
                // Rounding may not favour one direction.
                double late = IntStream.range(0, runs.size()).filter(i -> setups.get(i) == setup).mapToDouble(i -> runs.get(i).late(setup)).average().orElseThrow();
                LogUtils.getLogger().info("MKE_FACTORY_WORK all factories with {} take {} times as long as expected", setup.name, late);
                if (Math.abs(late - 1) > 0.015) wrong.add("All factories with " + setup.name + " take " + late + " times as long as expected");
            }
            yard.clear();
            finish(test, "WORK", runs.size(), wrong);
        });
    }

    /** Halfway through one item per lane, the first machine is saved and loaded, the second broken and placed again. */
    @GameTest(template = "phase2", batch = "factorySweepKeep", timeoutTicks = 800)
    public static void factoriesKeepEverythingWhenReloadedOrBrokenMidJob(GameTestHelper test) {
        var yard = new Yard(test);
        var runs = new ArrayList<Run>();
        for (var block : factories(test)) {
            for (int i = 0; i < 2; i++) {
                var tile = yard.place(block);
                SLOW.fit(test, tile);
                runs.add(new Run(tile, 1));
            }
        }
        var wrong = new ArrayList<String>();
        test.onEachTick(() -> {
            for (int i = 0; i < runs.size(); i++) {
                var run = runs.get(i);
                run.tick();
                if (run.ticks != run.halfway(SLOW)) continue;
                var parts = parts(run.tile);
                var before = contents(run.tile, run.job);
                run.tile = i % 2 == 0 ? reload(test, run.tile) : replace(test, run.tile);
                var change = name(run.block) + (i % 2 == 0 ? " after a reload" : " after breaking");
                if (!parts(run.tile).equals(parts)) wrong.add(change + ": parts " + parts + " became " + parts(run.tile));
                if (!contents(run.tile, run.job).equals(before)) wrong.add(change + ": " + before + " became " + contents(run.tile, run.job));
            }
        });
        test.runAfterDelay(660, () -> {
            for (int i = 0; i < runs.size(); i++) {
                var run = runs.get(i);
                boolean restarts = i % 2 == 1 && !KEEP_PROGRESS_WHEN_BROKEN.contains(family(run.block));
                double speed = SLOW.speed(run.lanes), price = SLOW.price(run.lanes);
                double done = restarts ? 1 + run.halfway(SLOW) * speed / run.job.ticks : 1;
                var line = run.check(SLOW.name, new Expected(speed, done * run.job.ticks / speed, done * price, done * speed, done));
                if (line != null) wrong.add((i % 2 == 0 ? "reloaded " : "broken ") + line);
            }
            wrong.addAll(yard.loose());
            yard.clear();
            finish(test, "KEEP", runs.size(), wrong);
        });
    }

    /** The installer comes halfway through one item per lane. The finished half stays finished, the rest goes at the new speed. */
    @GameTest(template = "phase2", batch = "factorySweepInstall", timeoutTicks = 800)
    public static void installersKeepTheFinishedShareOfEveryLane(GameTestHelper test) {
        var yard = new Yard(test);
        var runs = new ArrayList<Run>();
        for (var family : JOBS.keySet()) {
            for (int tier = 0; tier < FactoryUpgradeSweepTest.TIERS.size(); tier++) {
                var tile = yard.place(FactoryUpgradeSweepTest.previous(test, tier, family));
                SINGLE.fit(test, tile);
                runs.add(new Run(tile, 1, family));
            }
        }
        test.onEachTick(() -> {
            var player = InnovationEquipmentTest.player(test);
            for (int i = 0; i < runs.size(); i++) {
                var run = runs.get(i);
                run.tick();
                if (run.ticks == run.halfway(SINGLE)) run.tile = FactoryUpgradeSweepTest.install(test, player, run.tile, i % FactoryUpgradeSweepTest.TIERS.size());
            }
            test.getLevel().getServer().getPlayerList().remove(player);
        });
        test.runAfterDelay(660, () -> {
            var wrong = new ArrayList<String>(yard.loose());
            for (var run : runs) {
                int lanes = MachineUpgrades.lanes(run.tile);
                double before = SINGLE.speed(run.lanes), after = SINGLE.speed(lanes);
                double share = run.halfway(SINGLE) * before / run.job.ticks;
                var line = run.check(SINGLE.name + " and an installer for " + lanes + " lanes", new Expected(after,
                        run.halfway(SINGLE) + (1 - share) * run.job.ticks / after, share * SINGLE.price(run.lanes) + (1 - share) * SINGLE.price(lanes),
                        share * before + (1 - share) * after, 1));
                if (line != null) wrong.add(line);
            }
            yard.clear();
            finish(test, "INSTALL", runs.size(), wrong);
        });
    }

    static void finish(GameTestHelper test, String name, int checked, List<String> wrong) {
        LogUtils.getLogger().info("MKE_FACTORY_{}_DONE {} checked, {} wrong", name, checked, wrong.size());
        wrong.forEach(line -> LogUtils.getLogger().info("MKE_FACTORY_{} {}", name, line));
        test.assertTrue(wrong.isEmpty(), wrong.size() + " wrong: " + String.join("; ", wrong));
        test.succeed();
    }

    private static TileEntityMekanism reload(GameTestHelper test, TileEntityMekanism tile) {
        var level = test.getLevel();
        var restored = (TileEntityMekanism) BlockEntity.loadStatic(tile.getBlockPos(), tile.getBlockState(),
                tile.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
        level.setBlockEntity(restored);
        return restored;
    }

    private static TileEntityMekanism replace(GameTestHelper test, TileEntityMekanism tile) {
        var player = InnovationEquipmentTest.player(test);
        try {
            return (TileEntityMekanism) NativeStorageHoldingTest.place(test, player, tile.getBlockPos(), NativeStorageHoldingTest.dismantle(test, tile));
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    private record Stop(String reason, TileEntityMekanism tile, List<Long> before, Runnable release) {
    }

    @GameTest(template = "phase2", batch = "factorySweepStop", timeoutTicks = 200)
    public static void stoppedFactoriesEatNothing(GameTestHelper test) {
        var yard = new Yard(test);
        var stops = new ArrayList<Stop>();
        for (var block : factories(test)) {
            var job = job(block);
            for (var reason : List.of("full output", "no power", "redstone")) {
                var tile = yard.place(block);
                HALF.fit(test, tile);
                new Run(tile, 8);
                var energy = MekanismMachineSupport.energy(tile);
                Runnable release = switch (reason) {
                    case "full output" -> {
                        job.outputs.forEach(flow -> flow.places.apply(tile).forEach(place -> add(place, flow.dose, Long.MAX_VALUE)));
                        yield () -> job.outputs.forEach(flow -> flow.places.apply(tile).forEach(place -> empty(place, amount(place, flow.dose))));
                    }
                    case "no power" -> {
                        energy.setEnergy(1);
                        yield () -> energy.setEnergy(energy.getMaxEnergy());
                    }
                    default -> {
                        tile.setControlType(RedstoneControl.HIGH);
                        yield () -> tile.setControlType(RedstoneControl.DISABLED);
                    }
                };
                stops.add(new Stop(reason, tile, contents(tile, job), release));
            }
        }
        var wrong = new ArrayList<String>();
        test.runAfterDelay(60, () -> {
            for (var stop : stops) {
                var after = contents(stop.tile, job(stop.tile.getBlockState().getBlock()));
                if (!after.equals(stop.before)) wrong.add("%s, %s: %s became %s".formatted(name(stop.tile.getBlockState().getBlock()), stop.reason, stop.before, after));
                stop.release.run();
            }
        });
        // Each one has to start once its reason is gone, or something else had stopped it.
        test.runAfterDelay(70, () -> {
            for (var stop : stops) {
                if (contents(stop.tile, job(stop.tile.getBlockState().getBlock())).equals(stop.before) || !MekanismMachineSupport.hasPaidProcessing(stop.tile)
                        && MekanismMachineSupport.energy(stop.tile).getEnergy() == MekanismMachineSupport.energy(stop.tile).getMaxEnergy()) {
                    wrong.add("%s does not start again after %s".formatted(name(stop.tile.getBlockState().getBlock()), stop.reason));
                }
            }
            yard.clear();
            finish(test, "STOP", stops.size(), wrong);
        });
    }

    /** The component, the speed amplifiers and the other augments with their counts. */
    static List<String> parts(TileEntityMekanism tile) {
        return IntStream.rangeClosed(-MachineUpgrades.SPEED_SOCKETS, 1).mapToObj(slot -> slot < 0
                ? MachineUpgrades.speedAmplifier(tile, -1 - slot) : slot == 0 ? MachineUpgrades.component(tile) : MachineUpgrades.augment(tile, 0))
                .map(ItemStack::toString).toList();
    }

    /** Energy and every input and output. */
    static List<Long> contents(TileEntityMekanism tile, Job job) {
        var contents = new ArrayList<Long>();
        contents.add(MekanismMachineSupport.energy(tile).getEnergy());
        for (var flows : List.of(job.inputs, job.outputs)) {
            for (var flow : flows) flow.places.apply(tile).forEach(place -> contents.add(amount(place, flow.dose)));
        }
        return contents;
    }

    /** Machines on a grid with gaps, inside the one chunk that is sure to tick. */
    static final class Yard {
        private final GameTestHelper test;
        private final BlockPos corner;
        private final List<BlockPos> used = new ArrayList<>();

        Yard(GameTestHelper test) {
            this.test = test;
            var origin = test.absolutePos(BlockPos.ZERO);
            corner = new ChunkPos(origin).getBlockAt(0, origin.getY() + 2, 0);
        }

        TileEntityMekanism place(Block block) {
            int index = used.size();
            var pos = corner.offset(index % 8 * 2, index / 64 * 2, index / 8 % 8 * 2);
            used.add(pos);
            test.getLevel().setBlockAndUpdate(pos, block.defaultBlockState());
            return (TileEntityMekanism) test.getLevel().getBlockEntity(pos);
        }

        /** Whatever a machine has dropped beside its own item would exist twice. */
        List<String> loose() {
            return test.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(corner).expandTowards(16, 24, 16)).stream()
                    .map(item -> "dropped " + item.getItem()).toList();
        }

        void clear() {
            for (var pos : used) {
                test.getLevel().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                test.getLevel().setBlockAndUpdate(pos.below(), Blocks.AIR.defaultBlockState());
            }
        }
    }

    /** All factories that exist, whoever registered them. */
    static List<Block> factories(GameTestHelper test) {
        var found = BuiltInRegistries.BLOCK.stream().filter(block -> name(block).endsWith("_factory")
                || Attribute.get(block, AttributeTier.class) instanceof AttributeTier<?> tier && tier.tier() instanceof FactoryTier).toList();
        var unknown = found.stream().filter(block -> !JOBS.containsKey(family(block))).map(FactorySweepTest::name).toList();
        test.assertTrue(unknown.isEmpty(), "Add a job for " + unknown);
        for (var family : JOBS.keySet()) {
            for (var tier : List.of("basic", "advanced", "elite", "ultimate")) {
                test.assertTrue(found.stream().filter(block -> BuiltInRegistries.BLOCK.getKey(block).getPath().equals(tier + "_" + family + "_factory")).count() == 1,
                        "There must be one " + tier + " " + family + " factory");
            }
        }
        return found;
    }

    static Job job(Block block) {
        return JOBS.get(family(block));
    }

    private static String family(Block block) {
        var path = BuiltInRegistries.BLOCK.getKey(block).getPath();
        return path.replaceAll("^[a-z]+_|_factory$", "");
    }

    static String name(Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).toString();
    }

    private static Job nativeJob(int power, ItemStack input, ItemStack output, Flow... more) {
        var inputs = new ArrayList<Flow>(List.of(each(DataType.INPUT, input)));
        inputs.addAll(List.of(more));
        return new Job(NATIVE_TICKS, power, inputs, List.of(each(DataType.OUTPUT, output)));
    }

    private static ItemStack processed(ResourceType type, int count) {
        return MekanismItems.PROCESSED_RESOURCES.get(type, PrimaryResource.IRON).asStack(count);
    }

    private static ItemStack stack(String path, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("mekenthalpy", path)).orElseThrow(), count);
    }

    private static Flow each(DataType role, ItemStack dose) {
        return new Flow(tile -> every(tile, role, 0, 1), dose, Use.PER_ITEM);
    }

    private static Flow fluid(Function<TileEntityMekanism, IExtendedFluidTank> tank, FluidStack dose) {
        return new Flow(tile -> List.of(tank.apply(tile)), dose, Use.PER_ITEM);
    }

    private static Flow fluids(Function<TileEntityMekanism, IntFunction<IExtendedFluidTank>> tanks, FluidStack dose) {
        return new Flow(tile -> IntStream.range(0, MachineUpgrades.lanes(tile)).mapToObj(tanks.apply(tile)).toList(), dose, Use.PER_ITEM);
    }

    private static Function<TileEntityMekanism, List<?>> shared(DataType role) {
        return tile -> slots(tile, role).subList(0, 1);
    }

    private static List<IInventorySlot> every(TileEntityMekanism tile, DataType role, int first, int step) {
        var slots = slots(tile, role);
        return IntStream.range(0, MachineUpgrades.lanes(tile)).mapToObj(lane -> slots.get(first + step * lane)).toList();
    }

    static List<IInventorySlot> slots(TileEntityMekanism tile, DataType role) {
        return ((InventorySlotInfo) ((ISideConfiguration) tile).getConfig().getConfig(TransmissionType.ITEM).getSlotInfo(role)).getSlots();
    }

    private static List<IChemicalTank> chemical(TileEntityMekanism tile) {
        return tile.getChemicalTanks(null).subList(0, 1);
    }

    static long dose(Object stack) {
        return switch (stack) {
            case ItemStack item -> item.getCount();
            case FluidStack fluid -> fluid.getAmount();
            case ChemicalStack chemical -> chemical.getAmount();
            default -> throw new IllegalArgumentException();
        };
    }

    /** Fails if there is anything else in this place. */
    static long amount(Object place, Object stack) {
        var held = switch (place) {
            case IInventorySlot slot -> slot.getStack();
            case IExtendedFluidTank tank -> tank.getFluid();
            case IChemicalTank tank -> tank.getStack();
            default -> throw new IllegalArgumentException();
        };
        long amount = dose(held);
        boolean same = switch (held) {
            case ItemStack item -> ItemStack.isSameItemSameComponents(item, (ItemStack) stack);
            case FluidStack fluid -> FluidStack.isSameFluidSameComponents(fluid, (FluidStack) stack);
            case ChemicalStack chemical -> ChemicalStack.isSameChemical(chemical, (ChemicalStack) stack);
            default -> false;
        };
        if (amount > 0 && !same) throw new IllegalStateException("Found " + held + " instead of " + stack);
        return amount;
    }

    /** Returns how much of it fitted in. */
    static long add(Object place, Object stack, long limit) {
        long held = amount(place, stack);
        long added = switch (place) {
            case IInventorySlot slot -> Math.min(limit, slot.getLimit((ItemStack) stack) - held);
            case IExtendedFluidTank tank -> Math.min(limit, tank.getNeeded());
            case IChemicalTank tank -> Math.min(limit, tank.getNeeded());
            default -> 0;
        };
        if (added <= 0) return 0;
        switch (place) {
            case IInventorySlot slot -> slot.setStack(((ItemStack) stack).copyWithCount((int) (held + added)));
            case IExtendedFluidTank tank -> tank.insert(((FluidStack) stack).copyWithAmount((int) added), Action.EXECUTE, AutomationType.INTERNAL);
            case IChemicalTank tank -> tank.setStackUnchecked(((ChemicalStack) stack).copyWithAmount(held + added));
            default -> { }
        }
        return added;
    }

    private static void empty(Object place, long amount) {
        switch (place) {
            case IInventorySlot slot -> slot.setEmpty();
            case IExtendedFluidTank tank -> tank.extract((int) amount, Action.EXECUTE, AutomationType.INTERNAL);
            case IChemicalTank tank -> tank.setEmpty();
            default -> { }
        }
    }
}
