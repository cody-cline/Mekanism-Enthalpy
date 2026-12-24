package dev.mekenthalpy.tests;

import com.google.common.util.concurrent.Uninterruptibles;
import com.mojang.logging.LogUtils;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.FluidTransposerBlocks;
import dev.mekenthalpy.machine.OrganicInfuserBlocks;
import dev.mekenthalpy.machine.RockMelterBlocks;
import dev.mekenthalpy.machine.SolidProcessorBlocks;
import dev.mekenthalpy.miner.MinerBridge;
import dev.mekenthalpy.miner.VirtualMining;
import dev.mekenthalpy.upgrade.MachineUpgrades;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import mekanism.api.Upgrade;
import mekanism.api.chemical.Chemical;
import mekanism.api.chemical.ChemicalStack;
import mekanism.common.block.attribute.Attribute;
import mekanism.common.block.attribute.AttributeUpgradeSupport;
import mekanism.common.capabilities.energy.FixedUsageEnergyContainer;
import mekanism.common.capabilities.energy.MachineEnergyContainer;
import mekanism.common.content.blocktype.FactoryType;
import mekanism.common.content.miner.MinerItemStackFilter;
import mekanism.common.content.miner.ThreadMinerSearch;
import mekanism.common.inventory.slot.InputInventorySlot;
import mekanism.common.inventory.slot.OutputInventorySlot;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismChemicals;
import mekanism.common.registries.MekanismFluids;
import mekanism.common.registries.MekanismItems;
import mekanism.common.resource.PrimaryResource;
import mekanism.common.tier.FactoryTier;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.machine.TileEntityDigitalMiner;
import mekanism.common.tile.machine.TileEntityElectricPump;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What Mekanism's stone generator, filter, energy and chemical upgrades do, with and without our speed parts. */
@GameTestHolder("mekenthalpyboostqa")
@PrefixGameTestTemplate(false)
public final class UpgradeEffectTest {
    private static final BlockPos POS = new BlockPos(1, 2, 1);

    /** The parts next to the upgrades: none, the fastest set, and the set that saves the most energy. */
    private enum Parts {
        NONE, FASTEST, CHEAPEST;

        private void fit(GameTestHelper test, TileEntityMekanism machine) {
            if (this == NONE) return;
            AddonPowerTest.component(test, machine, EnthalpyItems.STELLAR_INTEGRAL_COMPONENT.toStack());
            var amplifier = this == FASTEST ? EnthalpyItems.STELLAR_FLUX_LINKAGE_AMPLIFIER : EnthalpyItems.ABYSSAL_FLUX_LINKAGE_AMPLIFIER;
            for (int slot = 0; slot < MachineUpgrades.SPEED_SOCKETS; slot++) {
                AddonPowerTest.amplify(test, machine, slot, amplifier.toStack(MachineUpgrades.lanes(machine)));
            }
        }
    }

    // ---- stone generator

    @GameTest(template = "phase2", batch = "upgradeStoneGenerator", timeoutTicks = 100)
    public static void stoneGeneratorFillsWhatTheMinerTakesOut(GameTestHelper test) {
        for (var target : List.of(Items.COBBLESTONE, Items.STONE)) {
            for (boolean silk : new boolean[]{false, true}) {
                for (boolean inverse : new boolean[]{false, true}) {
                    for (var parts : new Parts[]{Parts.NONE, Parts.FASTEST}) {
                        for (boolean generator : new boolean[]{false, true}) {
                            for (boolean required : new boolean[]{false, true}) {
                                var name = "%s silk=%s inverse=%s parts=%s generator=%s required=%s".formatted(target, silk, inverse, parts, generator, required);
                                var miner = miner(test, target, required, silk, inverse);
                                parts.fit(test, miner);
                                if (generator) miner.getComponent().addUpgrades(Upgrade.STONE_GENERATOR, 1);
                                mine(miner);
                                boolean mined = generator || !required;
                                var left = generator ? Block.byItem(target) : required ? Blocks.IRON_ORE : Blocks.AIR;
                                test.assertTrue(ores(miner).stream().allMatch(pos -> test.getLevel().getBlockState(pos).is(left)), name + " must leave " + left);
                                test.assertTrue(count(miner, silk ? Items.IRON_ORE : Items.RAW_IRON) == (mined ? 9 : 0) && count(miner, target) == 0,
                                        name + " holds " + contents(miner));
                                test.assertTrue(miner.missingStack.is(mined ? Items.AIR : target), name + " reports as missing " + miner.missingStack);
                                clear(test, miner);
                            }
                        }
                    }
                }
            }
        }
        // It makes nothing but stone and cobblestone.
        var other = miner(test, Items.DIRT, true, false, false);
        other.getComponent().addUpgrades(Upgrade.STONE_GENERATOR, 1);
        mine(other);
        test.assertTrue(ores(other).stream().allMatch(pos -> test.getLevel().getBlockState(pos).is(Blocks.IRON_ORE)), "The generator must not make dirt");
        clear(test, other);
        LogUtils.getLogger().info("MKE_EFFECT stone generator: every miner replaced or refused as expected");
        test.succeed();
    }

    @GameTest(template = "phase2", batch = "upgradeStoneGeneratorVirtual", timeoutTicks = 100)
    public static void stoneGeneratorHasNothingToDoInVirtualMining(GameTestHelper test) {
        var player = InnovationEquipmentTest.player(test);
        // Inverse mode without a filter takes whatever vein is below this spot.
        var miner = miner(test, Items.STONE, true, false, true);
        miner.setOwnerUUID(player.getUUID());
        Parts.FASTEST.fit(test, miner);
        miner.getComponent().addUpgrades(Upgrade.STONE_GENERATOR, 1);
        AddonPowerTest.augment(test, miner, 0, EnthalpyItems.VEIN_RESONATOR.toStack());
        var state = MinerBridge.of(miner);
        test.assertTrue(state.control(player, VirtualMining.Action.MODE) && state.virtual(), "Virtual mining must start with the upgrade in");
        miner.start();
        // It delivers at most once per game tick, so this cannot be sped up.
        test.onEachTick(() -> miner.getEnergyContainer().setEnergy(miner.getEnergyContainer().getMaxEnergy()));
        test.runAfterDelay(40, () -> {
            LogUtils.getLogger().info("MKE_EFFECT virtual mining with a stone generator: {}", contents(miner));
            test.assertTrue(!contents(miner).isEmpty() && count(miner, Items.STONE) + count(miner, Items.COBBLESTONE) == 0,
                    "Mined " + contents(miner) + " in " + state.snapshot());
            test.assertTrue(ores(miner).stream().allMatch(pos -> test.getLevel().getBlockState(pos).is(Blocks.IRON_ORE)), "Virtual mining must leave the world alone");
            miner.stop();
            // The next round is already paid in part.
            state.control(player, VirtualMining.Action.DISCARD);
            test.assertTrue(state.control(player, VirtualMining.Action.MODE) && !state.virtual()
                    && miner.getComponent().getUpgrades(Upgrade.STONE_GENERATOR) == 1, "Back to digging with the upgrade still in");
            miner.getInventorySlots(null).forEach(slot -> slot.setEmpty());
            mine(miner);
            test.assertTrue(ores(miner).stream().allMatch(pos -> test.getLevel().getBlockState(pos).is(Blocks.STONE)) && count(miner, Items.RAW_IRON) == 9,
                    "Digging fills with stone again, holds " + contents(miner));
            clear(test, miner);
            test.getLevel().getServer().getPlayerList().remove(player);
            test.succeed();
        });
    }

    /** A miner that wants the nine iron ores above it. */
    private static TileEntityDigitalMiner miner(GameTestHelper test, Item replacement, boolean required, boolean silk, boolean inverse) {
        test.setBlock(POS, MekanismBlocks.DIGITAL_MINER.get());
        TileEntityDigitalMiner miner = test.getBlockEntity(POS);
        ores(miner).forEach(pos -> test.getLevel().setBlockAndUpdate(pos, Blocks.IRON_ORE.defaultBlockState()));
        miner.setRadiusFromPacket(1);
        miner.setMinYFromPacket(miner.getBlockPos().getY() + 4);
        miner.setMaxYFromPacket(miner.getBlockPos().getY() + 4);
        if (silk) miner.toggleSilkTouch();
        if (inverse) {
            miner.toggleInverse();
            if (required) miner.toggleInverseRequiresReplacement();
            miner.setInverseReplaceTarget(replacement);
        } else {
            var filter = new MinerItemStackFilter();
            filter.setItemStack(new ItemStack(Items.IRON_ORE));
            filter.replaceTarget = replacement;
            filter.requiresReplacement = required;
            miner.getFilterManager().addFilter(filter);
        }
        return miner;
    }

    private static List<BlockPos> ores(TileEntityDigitalMiner miner) {
        var center = miner.getBlockPos().above(4);
        return BlockPos.betweenClosedStream(center.offset(-1, 0, -1), center.offset(1, 0, 1)).map(BlockPos::immutable).toList();
    }

    private static void mine(TileEntityDigitalMiner miner) {
        // A new miner starts its search over on the first tick.
        TileEntityMekanism.tickServer(miner.getLevel(), miner.getBlockPos(), miner.getBlockState(), miner);
        miner.start();
        Uninterruptibles.joinUninterruptibly(miner.searcher);
        for (int tick = 0; tick < 10 * miner.getDelay() && miner.searcher.state == ThreadMinerSearch.State.FINISHED; tick++) {
            miner.getEnergyContainer().setEnergy(miner.getEnergyContainer().getMaxEnergy());
            TileEntityMekanism.tickServer(miner.getLevel(), miner.getBlockPos(), miner.getBlockState(), miner);
        }
    }

    private static List<ItemStack> contents(TileEntityMekanism machine) {
        return machine.getInventorySlots(null).stream().map(slot -> slot.getStack()).filter(stack -> !stack.isEmpty()).toList();
    }

    private static int count(TileEntityMekanism machine, Item item) {
        return contents(machine).stream().filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    private static void clear(GameTestHelper test, TileEntityDigitalMiner miner) {
        ores(miner).forEach(pos -> test.getLevel().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
        test.setBlock(POS, Blocks.AIR);
    }

    // ---- filter

    @GameTest(template = "phase2", batch = "upgradeFilter")
    public static void filterMakesHeavyWaterAtEverySpeed(GameTestHelper test) {
        for (var parts : Parts.values()) {
            test.setBlock(POS.below(), Blocks.WATER);
            test.setBlock(POS, Blocks.AIR);
            test.setBlock(POS, MekanismBlocks.ELECTRIC_PUMP.get());
            TileEntityElectricPump pump = test.getBlockEntity(POS);
            parts.fit(test, pump);
            int water = pump(test, pump, Fluids.WATER);
            pump.getComponent().addUpgrades(Upgrade.FILTER, 1);
            int heavy = pump(test, pump, MekanismFluids.HEAVY_WATER.asStack(1).getFluid());
            pump.getComponent().removeUpgrade(Upgrade.FILTER, true);
            int again = pump(test, pump, Fluids.WATER);
            LogUtils.getLogger().info("MKE_EFFECT pump with parts {}: {} mB water, {} mB heavy water with a filter, {} mB water after taking it out", parts, water, heavy, again);
            // A bucket of water holds 10 mB of heavy water.
            test.assertTrue(water > 0 && heavy > 0 && Math.abs(water - 100 * heavy) <= 1_000 * MachineUpgrades.speed(pump) && Math.abs(water - again) <= 1_000 * MachineUpgrades.speed(pump),
                    parts + " pumped " + water + ", " + heavy + " and " + again);
        }
        test.setBlock(POS, Blocks.AIR);
        test.setBlock(POS.below(), Blocks.AIR);
        test.succeed();
    }

    private static int pump(GameTestHelper test, TileEntityElectricPump pump, Fluid expected) {
        int pumped = 0;
        for (int tick = 0; tick < 19 * 20; tick++) {
            pump.getEnergyContainer().setEnergy(pump.getEnergyContainer().getMaxEnergy());
            AddonPowerTest.tick(test, pump);
            var tank = pump.fluidTank;
            test.assertTrue(tank.isEmpty() || tank.getFluid().is(expected), "Expected " + expected + ", got " + tank.getFluid());
            pumped += tank.getFluidAmount();
            tank.setEmpty();
        }
        return pumped;
    }

    // ---- energy

    /** Every machine that takes energy upgrades: 10^(-n/8) of the energy, 10^(n/8) times the buffer. */
    @GameTest(template = "phase2", batch = "upgradeEnergyPrices", timeoutTicks = 200)
    public static void everyMachinePaysLessWithEnergyUpgradesButNeverNothing(GameTestHelper test) {
        var wrong = new ArrayList<String>();
        var fixed = new ArrayList<String>();
        var unpowered = new ArrayList<String>();
        int machines = 0;
        for (var block : BuiltInRegistries.BLOCK) {
            var id = BuiltInRegistries.BLOCK.getKey(block);
            if (!block.defaultBlockState().hasBlockEntity()) continue;
            var usual = new long[9];
            var usualRoom = new long[9];
            for (var parts : Parts.values()) {
                test.setBlock(POS, Blocks.AIR);
                test.setBlock(POS, block);
                if (!(test.getLevel().getBlockEntity(test.absolutePos(POS)) instanceof TileEntityMekanism machine) || !machine.supportsUpgrades()
                        || !machine.supportsUpgrade(Upgrade.ENERGY)) break;
                if (parts != Parts.NONE && !(MachineUpgrades.canInstall(machine) && MachineUpgrades.supportsSpeed(machine))) break;
                var energy = machine.getEnergyContainers(null).stream().filter(MachineEnergyContainer.class::isInstance)
                        .map(buffer -> (MachineEnergyContainer<?>) buffer).findFirst().orElse(null);
                if (energy == null) {
                    unpowered.add(id.toString());
                    break;
                }
                parts.fit(test, machine);
                boolean constant = energy instanceof FixedUsageEnergyContainer;
                if (parts == Parts.NONE) {
                    machines++;
                    if (constant) fixed.add(id.toString());
                }
                long price = energy.getEnergyPerTick(), room = energy.getMaxEnergy();
                for (int amount = 0; amount <= 8; amount++) {
                    if (amount > 0) machine.getComponent().addUpgrades(Upgrade.ENERGY, 1);
                    long paid = energy.getEnergyPerTick(), space = energy.getMaxEnergy();
                    if (parts == Parts.NONE) {
                        usual[amount] = paid;
                        usualRoom[amount] = space;
                    } else if (space < usualRoom[amount]) {
                        wrong.add("%s with %s and %d upgrades holds %d J, less than the %d J without parts".formatted(id, parts, amount, space, usualRoom[amount]));
                    }
                    // Mekanism rounds its price up to whole joules. Our parts multiply that rounded price.
                    double expected = parts != Parts.NONE ? (double) price * usual[amount] / usual[0] : constant ? price : price * Math.pow(10, -amount / 8.0);
                    if (paid < expected * 0.999 - 1 || paid > expected * 1.001 + 1 || price > 0 && paid <= 0) {
                        wrong.add("%s with %s and %d upgrades pays %d J/t instead of %.1f".formatted(id, parts, amount, paid, expected));
                    }
                    if (parts == Parts.NONE && Math.abs(space - room * Math.pow(10, amount / 8.0)) > 1 + room * 0.001) {
                        wrong.add("%s with %d upgrades holds %d J instead of %.0f".formatted(id, amount, space, room * Math.pow(10, amount / 8.0)));
                    }
                }
                if (parts == Parts.NONE) continue;
                // The buffer of a fast machine also follows its price and remembers the highest one, so compare how long a new machine can work on it.
                test.setBlock(POS, Blocks.AIR);
                test.setBlock(POS, block);
                TileEntityMekanism saving = test.getBlockEntity(POS);
                saving.getComponent().addUpgrades(Upgrade.ENERGY, 8);
                parts.fit(test, saving);
                var buffer = (MachineEnergyContainer<?>) saving.getEnergyContainers(null).stream().filter(MachineEnergyContainer.class::isInstance).findFirst().orElseThrow();
                long space = buffer.getMaxEnergy(), paid = buffer.getEnergyPerTick();
                var line = "%s with %s holds %d J at %d J/t, with 8 energy upgrades %d J at %d J/t".formatted(id, parts, room, price, space, paid);
                LogUtils.getLogger().info("MKE_EFFECT buffer: {}", line);
                if (space < usualRoom[8] || price > 0 && (double) space / paid < (double) room / price) wrong.add(line);
            }
        }
        test.setBlock(POS, Blocks.AIR);
        wrong.forEach(line -> LogUtils.getLogger().error("MKE_UPGRADE_WRONG {}", line));
        LogUtils.getLogger().info("MKE_EFFECT energy upgrades on {} machines, fixed price {}, no energy use {}", machines, fixed, unpowered);
        test.assertTrue(wrong.isEmpty() && machines > 60, machines + " machines, " + wrong.size() + " wrong, first " + wrong.stream().limit(3).toList());
        test.succeed();
    }

    private record Work(String name, Block block, Consumer<TileEntityMekanism> feed) {
    }

    /** What one unit of input costs, measured on machines that really run. */
    private record Cost(double energy, double chemical, double ticks) {
    }

    @GameTest(template = "phase2", batch = "upgradeEnergyWork", timeoutTicks = 200)
    public static void energyUpgradesLowerThePriceOfRealWork(GameTestHelper test) {
        var works = List.of(
                new Work("smelter", MekanismBlocks.ENERGIZED_SMELTER.get(), machine -> items(machine, Items.RAW_IRON)),
                new Work("smelting factory", MekanismBlocks.getFactory(FactoryTier.ULTIMATE, FactoryType.SMELTING).get(), machine -> items(machine, Items.RAW_IRON)),
                new Work("sawing factory", MekanismBlocks.getFactory(FactoryTier.BASIC, FactoryType.SAWING).get(), machine -> items(machine, Items.OAK_LOG)),
                new Work("infuser", MekanismBlocks.METALLURGIC_INFUSER.get(), machine -> { items(machine, Items.IRON_INGOT); chemical(machine, 0, MekanismChemicals.CARBON); }),
                new Work("purifier", MekanismBlocks.PURIFICATION_CHAMBER.get(), machine -> { items(machine, Items.RAW_IRON); chemical(machine, 0, MekanismChemicals.OXYGEN); }),
                new Work("oxidizer", MekanismBlocks.CHEMICAL_OXIDIZER.get(), machine -> items(machine, MekanismItems.SULFUR_DUST.get())),
                new Work("liquifier", MekanismBlocks.NUTRITIONAL_LIQUIFIER.get(), machine -> items(machine, Items.APPLE)),
                new Work("washer", MekanismBlocks.CHEMICAL_WASHER.get(),
                        machine -> { fluid(machine, 0, Fluids.WATER); chemical(machine, 0, MekanismChemicals.PROCESSED_RESOURCES.get(PrimaryResource.IRON)); }),
                new Work("reaction chamber", MekanismBlocks.PRESSURIZED_REACTION_CHAMBER.get(),
                        machine -> { items(machine, MekanismItems.BIO_FUEL.get()); fluid(machine, 0, Fluids.WATER); chemical(machine, 0, MekanismChemicals.HYDROGEN); }),
                new Work("centrifuge", SolidProcessorBlocks.Variant.CENTRIFUGE.block(), machine -> slot(machine, 0, Items.PACKED_MUD)),
                new Work("rock melter", RockMelterBlocks.Variant.MACHINE.block(), machine -> slot(machine, 1, Items.NETHERRACK)),
                new Work("transposer", FluidTransposerBlocks.BLOCK.get(), machine -> { slot(machine, 0, Items.BUCKET); fluid(machine, 0, Fluids.WATER); }),
                new Work("grower", OrganicInfuserBlocks.BLOCK.get(), machine -> { slot(machine, 0, Items.WHEAT_SEEDS); fluid(machine, 0, Fluids.WATER); }));
        var wrong = new ArrayList<String>();
        for (var work : works) {
            var usual = new double[9];
            for (var parts : Parts.values()) {
                Cost full = null;
                for (int amount : new int[]{0, 4, 8}) {
                    var cost = measure(test, work, parts, Upgrade.ENERGY, amount, 3);
                    if (amount == 0) full = cost;
                    if (parts == Parts.NONE) usual[amount] = cost.energy;
                    // The same share as without parts, which is Mekanism's price rounded up to a whole joule per tick.
                    double exact = full.energy * Math.pow(10, -amount / 8.0);
                    // Melting never costs less than the lava can give back, which is minimum_batch_energy in the recipe.
                    boolean melting = work.name.equals("rock melter");
                    double expected = melting ? Math.max(20_000, exact) : parts == Parts.NONE ? exact : full.energy * usual[amount] / usual[0];
                    var line = "%s with %s and %d energy upgrades: %.1f J in %.2f ticks each, expected %.1f J, unrounded %.1f J".formatted(
                            work.name, parts, amount, cost.energy, cost.ticks, expected, exact);
                    LogUtils.getLogger().info("MKE_EFFECT {}", line);
                    double rounding = parts == Parts.NONE ? Math.max(1, cost.ticks) : 1;
                    if (!(cost.energy > 0) || cost.energy < expected * 0.98 || cost.energy > expected * 1.02 + rounding) wrong.add(line);
                }
            }
        }
        test.assertTrue(wrong.isEmpty(), wrong.size() + " wrong, first " + wrong.stream().limit(3).toList());
        test.succeed();
    }

    // ---- chemical

    @GameTest(template = "phase2", batch = "upgradeChemical", timeoutTicks = 200)
    public static void chemicalUpgradesSaveGas(GameTestHelper test) {
        var works = new ArrayList<Work>();
        works.add(new Work("purification", MekanismBlocks.PURIFICATION_CHAMBER.get(), machine -> { items(machine, Items.RAW_IRON); chemical(machine, 0, MekanismChemicals.OXYGEN); }));
        works.add(new Work("injection", MekanismBlocks.CHEMICAL_INJECTION_CHAMBER.get(),
                machine -> { items(machine, Items.RAW_IRON); chemical(machine, 0, MekanismChemicals.HYDROGEN_CHLORIDE); }));
        works.add(new Work("dissolution", MekanismBlocks.CHEMICAL_DISSOLUTION_CHAMBER.get(),
                machine -> { items(machine, Items.RAW_IRON); chemical(machine, 0, MekanismChemicals.SULFURIC_ACID); }));
        for (var tier : FactoryTier.values()) {
            works.add(new Work(tier + " purifying", MekanismBlocks.getFactory(tier, FactoryType.PURIFYING).get(), works.get(0).feed));
            works.add(new Work(tier + " injecting", MekanismBlocks.getFactory(tier, FactoryType.INJECTING).get(), works.get(1).feed));
        }
        var covered = works.stream().map(Work::block).toList();
        var missing = BuiltInRegistries.BLOCK.stream().filter(block -> {
            var support = Attribute.get(block, AttributeUpgradeSupport.class);
            return support != null && support.supportedUpgrades().contains(Upgrade.CHEMICAL) && !covered.contains(block);
        }).toList();
        test.assertTrue(missing.isEmpty(), "These take chemical upgrades too: " + missing);

        var wrong = new ArrayList<String>();
        for (var work : works) {
            for (var parts : new Parts[]{Parts.NONE, Parts.FASTEST}) {
                Cost full = null;
                for (int amount : new int[]{0, 4, 8}) {
                    // Without our parts the use is random around its average, so that needs many items.
                    var cost = measure(test, work, parts, Upgrade.CHEMICAL, amount, parts == Parts.NONE ? 60 : 5);
                    if (amount == 0) full = cost;
                    double expected = full.chemical * Math.pow(10, -amount / 8.0);
                    var line = "%s with %s and %d chemical upgrades: %.1f mB in %.2f ticks each, expected %.1f mB".formatted(
                            work.name, parts, amount, cost.chemical, cost.ticks, expected);
                    LogUtils.getLogger().info("MKE_EFFECT {}", line);
                    if (!(cost.chemical > 0) || Math.abs(cost.chemical - expected) > expected * (parts == Parts.NONE ? 0.15 : 0.01) + 1
                            || Math.abs(cost.energy - full.energy) > 0.02 * full.energy) wrong.add(line);
                }
            }
        }
        test.assertTrue(wrong.isEmpty(), wrong.size() + " wrong, first " + wrong.stream().limit(3).toList());
        test.succeed();
    }

    /** Runs a machine that never lacks anything until it has used up enough inputs, and divides what it spent by them. */
    private static Cost measure(GameTestHelper test, Work work, Parts parts, Upgrade upgrade, int amount, int items) {
        test.setBlock(POS, Blocks.AIR);
        test.setBlock(POS, work.block);
        TileEntityMekanism machine = test.getBlockEntity(POS);
        parts.fit(test, machine);
        machine.getComponent().addUpgrades(upgrade, amount);
        boolean chemicalWork = machine.supportsUpgrade(Upgrade.CHEMICAL);
        long energy = 0, chemical = 0, used = 0;
        Cost cost = null;
        for (int tick = 1; cost == null; tick++) {
            test.assertTrue(tick < 40_000, work.name + " with " + parts + " used " + used + " inputs");
            for (var tank : machine.getChemicalTanks(null)) tank.setEmpty();
            for (var tank : machine.getFluidTanks(null)) tank.setEmpty();
            machine.getInventorySlots(null).stream().filter(OutputInventorySlot.class::isInstance).forEach(slot -> slot.setEmpty());
            work.feed.accept(machine);
            var power = machine.getEnergyContainers(null).getFirst();
            power.setEnergy(power.getMaxEnergy());
            long charge = power.getEnergy(), gas = chemicalWork ? machine.getChemicalTanks(null).getFirst().getStored() : 0;
            long inputs = inputs(machine);
            AddonPowerTest.tick(test, machine);
            energy += charge - power.getEnergy();
            if (chemicalWork) chemical += gas - machine.getChemicalTanks(null).getFirst().getStored();
            used += inputs - inputs(machine);
            // Only whole items count, and all lanes of a factory finish together.
            if (used >= items && inputs != inputs(machine)) cost = new Cost((double) energy / used, (double) chemical / used, (double) tick / used);
        }
        test.setBlock(POS, Blocks.AIR);
        return cost;
    }

    /** Items, or the first liquid or chemical for machines that work on those. */
    private static long inputs(TileEntityMekanism machine) {
        long items = machine.getInventorySlots(null).stream().filter(slot -> !(slot instanceof OutputInventorySlot)).mapToLong(slot -> slot.getCount()).sum();
        return items > 1 ? items : !machine.getFluidTanks(null).isEmpty() ? machine.getFluidTanks(null).getFirst().getFluidAmount() / 100
                : machine.getChemicalTanks(null).getFirst().getStored();
    }

    private static void items(TileEntityMekanism machine, Item item) {
        machine.getInventorySlots(null).stream().filter(InputInventorySlot.class::isInstance).forEach(slot -> slot.setStack(new ItemStack(item, item.getDefaultMaxStackSize())));
    }

    private static void slot(TileEntityMekanism machine, int slot, Item item) {
        machine.getInventorySlots(null).get(slot).setStack(new ItemStack(item, item.getDefaultMaxStackSize()));
    }

    private static void fluid(TileEntityMekanism machine, int tank, Fluid fluid) {
        var target = machine.getFluidTanks(null).get(tank);
        target.setStackUnchecked(new FluidStack(fluid, target.getCapacity()));
    }

    private static void chemical(TileEntityMekanism machine, int tank, Holder<Chemical> chemical) {
        var target = machine.getChemicalTanks(null).get(tank);
        target.setStackUnchecked(new ChemicalStack(chemical, target.getCapacity()));
    }
}
