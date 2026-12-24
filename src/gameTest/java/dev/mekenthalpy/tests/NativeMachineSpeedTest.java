package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.ToLongFunction;
import mekanism.api.chemical.Chemical;
import mekanism.api.text.EnumColor;
import mekanism.common.inventory.slot.InputInventorySlot;
import mekanism.common.inventory.slot.OutputInventorySlot;
import mekanism.common.recipe.upgrade.MekanismShapedRecipe;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismChemicals;
import mekanism.common.registries.MekanismItems;
import mekanism.common.resource.PrimaryResource;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.machine.TileEntityDigitalMiner;
import mekanism.common.tile.qio.TileEntityQIOFilterHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Runs each Mekanism machine twice, plain and at x4, and compares what they make and use. */
@GameTestHolder("mekenthalpyboostqa")
@PrefixGameTestTemplate(false)
public final class NativeMachineSpeedTest {
    private static final double SPEED = 4;
    // One basic amplifier adds 10% to the price of an item.
    private static final double PRICE = SPEED * 1.1;
    // Mekanism's 256 operations at ten times the speed, on the same curve: 4^log10(256).
    private static final double OPERATIONS = 28;

    private record Case(Block block, double rate, double energy, double chemical, Consumer<TileEntityMekanism> feed,
                        ToLongFunction<TileEntityMekanism> take) {
    }

    private static final class Meter {
        private final TileEntityMekanism tile;
        private final Case machine;
        private long ticks, energy, chemical, made, charge;
        private double ticksPer, energyPer, chemicalPer;

        private Meter(TileEntityMekanism tile, Case machine) {
            this.tile = tile;
            this.machine = machine;
            refill();
        }

        private void refill() {
            machine.feed.accept(tile);
            charge = 0;
            for (var buffer : tile.getEnergyContainers(null)) {
                buffer.setEnergy(buffer.getMaxEnergy());
                charge += buffer.getEnergy();
            }
        }

        private long stored() {
            return machine.chemical == 0 ? 0 : tile.getChemicalTanks(null).getFirst().getStored();
        }

        private void tick() {
            ticks++;
            // The buffer can grow with the speed, so measure against what it held after refilling.
            energy += charge;
            for (var buffer : tile.getEnergyContainers(null)) energy -= buffer.getEnergy();
            long left = stored();
            long product = machine.take.applyAsLong(tile);
            // The tank may grow as soon as the machine speeds up, so measure against what it holds after refilling.
            chemical -= left;
            if (product > 0) {
                made += product;
                ticksPer = (double) ticks / made;
                energyPer = (double) energy / made;
                chemicalPer = (double) (chemical + held) / made;
            }
            refill();
            chemical += held;
            held = stored();
        }

        private long held;
    }

    @GameTest(template = "phase2", batch = "nativeMachineSpeed", timeoutTicks = 700)
    public static void everyMachineWorksAndPaysAtItsNewSpeed(GameTestHelper test) {
        var cases = List.of(
                new Case(MekanismBlocks.CHEMICAL_INFUSER.get(), OPERATIONS, PRICE, 1,
                        tile -> { chemical(tile, 0, MekanismChemicals.HYDROGEN); chemical(tile, 1, MekanismChemicals.CHLORINE); }, tile -> takeChemical(tile, 2)),
                new Case(MekanismBlocks.CHEMICAL_WASHER.get(), OPERATIONS, PRICE, 1,
                        tile -> { water(tile); chemical(tile, 0, MekanismChemicals.PROCESSED_RESOURCES.get(PrimaryResource.IRON)); },
                        tile -> takeChemical(tile, 1)),
                new Case(MekanismBlocks.ROTARY_CONDENSENTRATOR.get(), OPERATIONS, PRICE, 1,
                        tile -> chemical(tile, 0, MekanismChemicals.HYDROGEN), NativeMachineSpeedTest::takeFluid),
                new Case(MekanismBlocks.ISOTOPIC_CENTRIFUGE.get(), OPERATIONS, PRICE, 1,
                        tile -> chemical(tile, 0, MekanismChemicals.URANIUM_HEXAFLUORIDE), tile -> takeChemical(tile, 1)),
                new Case(MekanismBlocks.PIGMENT_MIXER.get(), OPERATIONS, PRICE, 1,
                        tile -> { chemical(tile, 0, pigment(EnumColor.RED)); chemical(tile, 1, pigment(EnumColor.WHITE)); }, tile -> takeChemical(tile, 2)),
                // The separator always pays Mekanism's own price, or its hydrogen could make free power.
                new Case(MekanismBlocks.ELECTROLYTIC_SEPARATOR.get(), OPERATIONS, 1, 0,
                        NativeMachineSpeedTest::water, tile -> takeChemical(tile, 0) + 0 * takeChemical(tile, 1)),
                new Case(MekanismBlocks.CHEMICAL_CRYSTALLIZER.get(), SPEED, PRICE, 1,
                        tile -> chemical(tile, 0, MekanismChemicals.LITHIUM), NativeMachineSpeedTest::takeItem),
                new Case(MekanismBlocks.CHEMICAL_OXIDIZER.get(), SPEED, PRICE, 0,
                        tile -> item(tile, MekanismItems.SULFUR_DUST.get()), tile -> takeChemical(tile, 0)),
                new Case(MekanismBlocks.PIGMENT_EXTRACTOR.get(), SPEED, PRICE, 0,
                        tile -> item(tile, Items.RED_DYE), tile -> takeChemical(tile, 0)),
                new Case(MekanismBlocks.NUTRITIONAL_LIQUIFIER.get(), SPEED, PRICE, 0,
                        tile -> item(tile, Items.APPLE), NativeMachineSpeedTest::takeFluid),
                new Case(MekanismBlocks.PRESSURIZED_REACTION_CHAMBER.get(), SPEED, PRICE, 1,
                        tile -> { item(tile, MekanismItems.BIO_FUEL.get()); water(tile); chemical(tile, 0, MekanismChemicals.HYDROGEN); takeChemical(tile, 1); },
                        NativeMachineSpeedTest::takeItem),
                new Case(MekanismBlocks.CHEMICAL_DISSOLUTION_CHAMBER.get(), SPEED, PRICE, SPEED,
                        tile -> { item(tile, Items.RAW_IRON); chemical(tile, 0, MekanismChemicals.SULFURIC_ACID); }, tile -> takeChemical(tile, 1)),
                new Case(MekanismBlocks.PURIFICATION_CHAMBER.get(), SPEED, PRICE, SPEED,
                        tile -> { item(tile, Items.RAW_IRON); chemical(tile, 0, MekanismChemicals.OXYGEN); }, NativeMachineSpeedTest::takeItem),
                new Case(MekanismBlocks.PAINTING_MACHINE.get(), SPEED, PRICE, 1,
                        tile -> { item(tile, Items.WHITE_WOOL); chemical(tile, 0, pigment(EnumColor.RED)); }, NativeMachineSpeedTest::takeItem),
                new Case(MekanismBlocks.METALLURGIC_INFUSER.get(), SPEED, PRICE, 1,
                        tile -> { item(tile, Items.IRON_INGOT); chemical(tile, 0, MekanismChemicals.CARBON); }, NativeMachineSpeedTest::takeItem));

        var plain = new ArrayList<Meter>();
        var fast = new ArrayList<Meter>();
        for (int i = 0; i < cases.size(); i++) {
            var machine = cases.get(i);
            plain.add(new Meter(place(test, new BlockPos(0, i + 1, 0), machine.block, false), machine));
            fast.add(new Meter(place(test, new BlockPos(2, i + 1, 2), machine.block, true), machine));
        }
        plain.forEach(meter -> meter.held = meter.stored());
        fast.forEach(meter -> meter.held = meter.stored());
        test.onEachTick(() -> {
            plain.forEach(Meter::tick);
            fast.forEach(Meter::tick);
        });
        test.runAfterDelay(610, () -> {
            var wrong = new ArrayList<String>();
            for (int i = 0; i < cases.size(); i++) {
                var machine = cases.get(i);
                var slow = plain.get(i);
                var quick = fast.get(i);
                double rate = slow.ticksPer / quick.ticksPer;
                double energy = quick.energyPer / slow.energyPer;
                // Dissolution and purification use about 1 mB per tick at random at normal speed, so compare those with exactly 1 mB.
                double chemical = machine.chemical == 0 ? 0 : quick.chemicalPer / (machine.chemical == SPEED ? slow.ticksPer : slow.chemicalPer);
                var line = "%s made %d and %d: speed x%.2f (expected x%s), energy x%.2f (x%s), chemical x%.2f (x%s)".formatted(
                        machine.block.getDescriptionId(), slow.made, quick.made, rate, machine.rate, energy, machine.energy, chemical, machine.chemical);
                LogUtils.getLogger().info("MKE_NATIVE_SPEED {}", line);
                if (slow.made == 0 || off(rate, machine.rate, 0.05) || off(energy, machine.energy, 0.03) || off(chemical, machine.chemical, 0.03)) {
                    wrong.add(line);
                }
                test.setBlock(new BlockPos(0, i + 1, 0), Blocks.AIR);
                test.setBlock(new BlockPos(2, i + 1, 2), Blocks.AIR);
            }
            test.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "nativePumpSpeed", timeoutTicks = 500)
    public static void pumpsMinersAndQioBlocksFollowTheSameSpeed(GameTestHelper test) throws ReflectiveOperationException {
        var pump = new Case(MekanismBlocks.ELECTRIC_PUMP.get(), 19 / 5.0, PRICE, 0, tile -> { }, NativeMachineSpeedTest::takeFluid);
        var meters = new ArrayList<Meter>();
        for (int side = 0; side < 2; side++) {
            var pos = new BlockPos(2 * side, 2, 2 * side);
            test.setBlock(pos.below(), Blocks.WATER);
            meters.add(new Meter(place(test, pos, pump.block, side == 1), pump));
        }
        test.onEachTick(() -> meters.forEach(Meter::tick));

        var importer = place(test, new BlockPos(2, 4, 0), MekanismBlocks.QIO_IMPORTER.get(), true);
        var count = TileEntityQIOFilterHandler.class.getDeclaredMethod("getMaxTransitCount");
        count.setAccessible(true);
        test.assertTrue((int) count.invoke(importer) == 149, "A x4 importer moves 149 items at a time, got " + count.invoke(importer));
        var miner = (TileEntityDigitalMiner) place(test, new BlockPos(0, 5, 0), MekanismBlocks.DIGITAL_MINER.get(), true);
        test.assertTrue(miner.getDelay() == 20, "A x4 digital miner waits 20 ticks per block, got " + miner.getDelay());
        test.setBlock(new BlockPos(0, 5, 0), Blocks.AIR);

        test.runAfterDelay(400, () -> {
            var slow = meters.getFirst();
            var quick = meters.getLast();
            double rate = slow.ticksPer / quick.ticksPer;
            double energy = quick.energyPer / slow.energyPer;
            var line = "Pump made %d and %d mB: speed x%.2f (expected x%s), energy x%.2f (x%s)".formatted(
                    slow.made, quick.made, rate, pump.rate, energy, pump.energy);
            LogUtils.getLogger().info("MKE_NATIVE_SPEED {}", line);
            test.assertTrue(slow.made > 0 && !off(rate, pump.rate, 0.06) && !off(energy, pump.energy, 0.06), line);
            test.succeed();
        });
    }

    /** Whatever machine a player puts in, in whatever slot, crafting may refuse it but never eat its parts. */
    @GameTest(template = "phase2", batch = "nativeCraftingParts", timeoutTicks = 100)
    public static void craftingNeverDestroysInstalledParts(GameTestHelper test) {
        var level = test.getLevel();
        int kept = 0;
        for (var holder : level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
            if (!(holder.value() instanceof MekanismShapedRecipe recipe)) continue;
            var ingredients = recipe.getIngredients().stream().map(ingredient -> ingredient.hasNoItems() ? ItemStack.EMPTY
                    : ingredient.getItems()[0].copyWithCount(1)).toList();
            for (int slot = 0; slot < ingredients.size(); slot++) {
                var component = EnthalpyItems.REINFORCED_INTEGRAL_COMPONENT.toStack();
                var grid = new ArrayList<>(ingredients);
                var machine = grid.get(slot).copy();
                if (MachineUpgrades.installCarriedPart(level, machine, -1, component) != MachineUpgrades.InstallResult.INSTALLED) continue;
                grid.set(slot, machine);
                var output = recipe.assemble(CraftingInput.of(recipe.getInternal().getWidth(), recipe.getInternal().getHeight(), grid), level.registryAccess());
                test.assertTrue(output.isEmpty() || MachineUpgrades.carriedPart(output, -1).is(EnthalpyItems.REINFORCED_INTEGRAL_COMPONENT.get()),
                        holder.id() + " deletes the parts of " + machine);
                if (!output.isEmpty()) kept++;
            }
        }
        LogUtils.getLogger().info("MKE_CRAFTING {} recipes keep the installed parts", kept);
        // Nine factory families at four tiers, plus the purification, injection and reaction chambers and the plenisher.
        test.assertTrue(kept >= 40, "Factory and machine recipes must keep the parts, only " + kept + " did");
        test.succeed();
    }

    private static boolean off(double actual, double expected, double tolerance) {
        return !(Math.abs(actual - expected) <= expected * tolerance);
    }

    private static TileEntityMekanism place(GameTestHelper test, BlockPos pos, Block block, boolean boosted) {
        test.setBlock(pos, block);
        TileEntityMekanism tile = test.getBlockEntity(pos);
        if (boosted) {
            fit(test, tile, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack(),
                    EnthalpyItems.MACHINE_SPEED_AUGMENT.toStack(), SPEED);
        }
        return tile;
    }

    private static void fit(GameTestHelper test, TileEntityMekanism tile, ItemStack component, ItemStack amplifiers, double speed) {
        MachineUpgrades.installMachinePart(tile, component, -1);
        for (int left = amplifiers.getCount(); left > 0; left--) MachineUpgrades.installMachinePart(tile, amplifiers, -1);
        test.assertTrue(component.isEmpty() && amplifiers.isEmpty() && Math.abs(MachineUpgrades.speed(tile) - speed) < 1e-6,
                tile.getBlockState().getBlock().getDescriptionId() + " must take the parts, runs at x" + MachineUpgrades.speed(tile));
    }

    /** 200 ticks at x120 are 1.67 ticks. Always taking two would only be x100. */
    @GameTest(template = "phase2", batch = "topSpeed", timeoutTicks = 700)
    public static void theBestSetReachesItsFullSpeedAndPrice(GameTestHelper test) {
        double speed = 120;
        double price = speed * 1.5 * 1.5 * 1.5;
        var smelter = new Case(MekanismBlocks.ENERGIZED_SMELTER.get(), speed, price, 0, tile -> item(tile, Items.COBBLESTONE), NativeMachineSpeedTest::takeItem);
        var slow = new Meter(place(test, new BlockPos(0, 1, 0), smelter.block, false), smelter);
        var tile = place(test, new BlockPos(2, 1, 2), smelter.block, false);
        fit(test, tile, EnthalpyItems.STELLAR_INTEGRAL_COMPONENT.toStack(),
                EnthalpyItems.STELLAR_FLUX_LINKAGE_AMPLIFIER.toStack(MachineUpgrades.SPEED_SOCKETS), speed);
        var quick = new Meter(tile, smelter);
        test.onEachTick(() -> {
            slow.tick();
            quick.tick();
        });
        test.runAfterDelay(610, () -> {
            double rate = slow.ticksPer / quick.ticksPer;
            double energy = quick.energyPer / slow.energyPer;
            var line = "Smelter made %d and %d: speed x%.2f, energy x%.2f".formatted(slow.made, quick.made, rate, energy);
            LogUtils.getLogger().info("MKE_NATIVE_SPEED {}", line);
            test.assertTrue(!off(rate, speed, 0.06) && !off(energy, price, 0.001), line);
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "chargedInstaller", timeoutTicks = 100)
    @SuppressWarnings("removal")
    public static void chargedMachinesTakeEveryTierInstaller(GameTestHelper test) {
        var level = test.getLevel();
        var at = new BlockPos(1, 1, 1);
        var pos = test.absolutePos(at);
        var player = test.makeMockServerPlayerInLevel();
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2);
        try {
            for (var block : List.of(MekanismBlocks.ENERGIZED_SMELTER, MekanismBlocks.CRUSHER, MekanismBlocks.ENRICHMENT_CHAMBER, MekanismBlocks.COMBINER,
                    MekanismBlocks.PRECISION_SAWMILL, MekanismBlocks.OSMIUM_COMPRESSOR, MekanismBlocks.METALLURGIC_INFUSER,
                    MekanismBlocks.PURIFICATION_CHAMBER, MekanismBlocks.CHEMICAL_INJECTION_CHAMBER)) {
                test.setBlock(at, Blocks.AIR);
                var tile = place(test, at, block.get(), false);
                fit(test, tile, EnthalpyItems.STELLAR_INTEGRAL_COMPONENT.toStack(),
                        EnthalpyItems.STELLAR_FLUX_LINKAGE_AMPLIFIER.toStack(MachineUpgrades.SPEED_SOCKETS), 120);
                var energy = tile.getEnergyContainers(null).getFirst();
                energy.setEnergy(energy.getMaxEnergy());
                long stored = energy.getEnergy();
                for (var installer : List.of(MekanismItems.BASIC_TIER_INSTALLER, MekanismItems.ADVANCED_TIER_INSTALLER,
                        MekanismItems.ELITE_TIER_INSTALLER, MekanismItems.ULTIMATE_TIER_INSTALLER)) {
                    var stack = installer.asStack();
                    player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                    var used = stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                            new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false)));
                    var next = (TileEntityMekanism) level.getBlockEntity(pos);
                    test.assertTrue(used.consumesAction() && next.getEnergyContainers(null).getFirst().getEnergy() == stored
                                    && Math.abs(MachineUpgrades.speed(next) - (120.0 + MachineUpgrades.lanes(next) - 1) / MachineUpgrades.lanes(next)) < 1e-6,
                            "%s with %d J refuses or loses something with %s: now %s with %d J".formatted(block.getName(), stored, installer.getName(),
                                    next.getBlockState().getBlock(), next.getEnergyContainers(null).getFirst().getEnergy()));
                }
            }
            test.setBlock(at, Blocks.AIR);
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static Holder<Chemical> pigment(EnumColor color) {
        return MekanismChemicals.PIGMENT_COLOR_LOOKUP.get(color);
    }

    private static void chemical(TileEntityMekanism tile, int tank, Holder<Chemical> chemical) {
        var target = tile.getChemicalTanks(null).get(tank);
        target.setStackUnchecked(new mekanism.api.chemical.ChemicalStack(chemical, target.getCapacity()));
    }

    private static long takeChemical(TileEntityMekanism tile, int tank) {
        var target = tile.getChemicalTanks(null).get(tank);
        long stored = target.getStored();
        target.setEmpty();
        return stored;
    }

    private static void water(TileEntityMekanism tile) {
        var tank = tile.getFluidTanks(null).getFirst();
        tank.setStackUnchecked(new FluidStack(Fluids.WATER, tank.getCapacity()));
    }

    private static long takeFluid(TileEntityMekanism tile) {
        var tank = tile.getFluidTanks(null).getFirst();
        long stored = tank.getFluidAmount();
        tank.setEmpty();
        return stored;
    }

    private static void item(TileEntityMekanism tile, Item item) {
        tile.getInventorySlots(null).stream().filter(InputInventorySlot.class::isInstance).findFirst().orElseThrow()
                .setStack(new ItemStack(item, 64));
    }

    private static long takeItem(TileEntityMekanism tile) {
        long made = 0;
        for (var slot : tile.getInventorySlots(null)) {
            if (slot instanceof OutputInventorySlot && !slot.isEmpty()) {
                made += slot.getCount();
                slot.setEmpty();
            }
        }
        return made;
    }
}
