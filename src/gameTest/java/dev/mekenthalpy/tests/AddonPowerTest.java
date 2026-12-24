package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.integration.mekanism.AugmentableEnergyBuffer;
import dev.mekenthalpy.integration.mekanism.MekanismMachineSupport;
import dev.mekenthalpy.integration.mekanism.NativeCubeEnergy;
import dev.mekenthalpy.integration.mekanism.NativeGenerator;
import dev.mekenthalpy.integration.mekanism.NativeStorageHolding;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.item.Holding;
import dev.mekenthalpy.menu.MachineAugmentPreview;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.RelativeSide;
import mekanism.api.math.MathUtils;
import mekanism.common.block.attribute.Attribute;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismChemicals;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.interfaces.ISideConfiguration;
import mekanism.common.tile.interfaces.IRedstoneControl.RedstoneControl;
import mekanism.common.util.StorageUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpypowerqa")
@PrefixGameTestTemplate(false)
public final class AddonPowerTest {
    private static final BlockPos SOURCE = new BlockPos(1, 1, 5);
    private static final String GENERATORS = "mekanismgenerators";
    private static final List<String> RENEWABLE_PATHS = List.of("solar_generator", "advanced_solar_generator", "wind_generator");
    private static final List<String> GENERATOR_PATHS = List.of("heat_generator", "bio_generator", "gas_burning_generator",
            "solar_generator", "advanced_solar_generator", "wind_generator");

    @GameTest(template = "power", batch = "nativeGasBurnRate")
    public static void gasBurnRatePreservesFuelYieldAndStorageBackpressure(GameTestHelper test) {
        var level = test.getLevel();
        boolean installed = ModList.get().isLoaded(GENERATORS);
        var recipe = level.getRecipeManager().byKey(ResourceLocation.parse("mekenthalpy:gas_burn_rate_augment"));
        test.assertTrue(recipe.isPresent() == installed, "The booster recipe is conditional on Mekanism Generators");
        if (!installed) {
            test.succeed();
            return;
        }

        var gas = place(test, SOURCE, GENERATORS + ":gas_burning_generator");
        var booster = EnthalpyItems.GAS_BURN_RATE_AUGMENT.toStack();
        test.assertTrue(MachineUpgrades.installAugment(gas, 0, booster) == MachineUpgrades.InstallResult.COMPONENT_REQUIRED,
                "The booster requires an integral component");
        var fuel = gas.getChemicalTanks(null).getFirst();
        var energy = MekanismMachineSupport.energy(gas);
        long fill = fuel.getCapacity() / 2;
        fuel.setStack(MekanismChemicals.HYDROGEN.asStack(fill));
        tick(test, gas);
        long stockFuel = fill - fuel.getStored();
        long stockEnergy = energy.getEnergy();
        test.assertTrue(stockFuel > 0 && stockEnergy % stockFuel == 0, "Record the native hydrogen fuel debit and FE");
        long energyPerMillibucket = stockEnergy / stockFuel;

        component(test, gas, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack());
        augment(test, gas, 0, booster);
        fuel.setStack(MekanismChemicals.HYDROGEN.asStack(fill));
        energy.setEnergy(0);
        tick(test, gas);
        test.assertTrue(fill - fuel.getStored() == 2 * stockFuel && energy.getEnergy() == 2 * stockEnergy,
                "Doubling the native burn budget doubles fuel and FE together");

        long limit = energy.getMaxEnergy();
        long remainingFuel = fuel.getStored();
        energy.setEnergy(limit - 3 * energyPerMillibucket);
        tick(test, gas);
        test.assertTrue(energy.getEnergy() == limit && fuel.getStored() == remainingFuel - 3,
                "The real amount of free power storage limits the fuel debit");
        tick(test, gas);
        test.assertTrue(energy.getEnergy() == limit && fuel.getStored() == remainingFuel - 3,
                "The booster cannot burn more fuel while the buffer is full");

        var saved = gas.saveWithFullMetadata(level.registryAccess());
        var restored = (TileEntityMekanism) BlockEntity.loadStatic(gas.getBlockPos(), gas.getBlockState(), saved, level.registryAccess());
        level.setBlockEntity(restored);
        energy = MekanismMachineSupport.energy(restored);
        fuel = restored.getChemicalTanks(null).getFirst();
        test.assertTrue(MachineUpgrades.augment(restored, 0).is(EnthalpyItems.GAS_BURN_RATE_AUGMENT.get())
                        && energy.getEnergy() == limit && fuel.getStored() == remainingFuel - 3,
                "Read back the booster, gas and FE from normal block entity data");
        test.assertTrue(MachineUpgrades.removeAugment(restored, 0).is(EnthalpyItems.GAS_BURN_RATE_AUGMENT.get()),
                "The booster comes out of the regular augment socket");
        fuel.setStack(MekanismChemicals.HYDROGEN.asStack(fill));
        energy.setEnergy(0);
        tick(test, restored);
        test.assertTrue(fill - fuel.getStored() == stockFuel && energy.getEnergy() == stockEnergy,
                "Uninstall immediately restores the native fuel rate");

        LogUtils.getLogger().info("MKE_GAS_BURN_RATE_OK stock={}mB:{}FE boosted={}mB:{}FE yield={}FE/mB",
                stockFuel, stockEnergy, 2 * stockFuel, 2 * stockEnergy, energyPerMillibucket);
        test.succeed();
    }

    @GameTest(template = "power", batch = "nativeLiquidFuelCapacity")
    public static void liquidFuelCapacityPreservesInputAndOverfilledFuel(GameTestHelper test) {
        if (!ModList.get().isLoaded(GENERATORS)) {
            test.succeed();
            return;
        }
        var bioethanol = BuiltInRegistries.FLUID.getOptional(ResourceLocation.parse(GENERATORS + ":bioethanol")).orElseThrow();
        for (String path : List.of("heat_generator", "bio_generator")) {
            var generator = place(test, SOURCE, GENERATORS + ":" + path);
            var fuelType = path.equals("heat_generator") ? Fluids.LAVA : bioethanol;
            var tank = generator.getFluidTanks(null).getFirst();
            int baseCapacity = tank.getCapacity();
            tank.setStack(new FluidStack(fuelType, 25));
            tick(test, generator);
            int nativeDebit = 25 - tank.getFluidAmount();
            test.assertTrue(nativeDebit > 0 && nativeDebit <= 25, "Record the native fuel charge on " + path);
            tank.setEmpty();
            component(test, generator, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack());
            test.assertTrue(MachineUpgrades.installAugment(generator, 0, EnthalpyItems.GAS_BURN_RATE_AUGMENT.toStack())
                    == MachineUpgrades.InstallResult.WRONG_MACHINE, "Gas booster cannot fit a liquid-fuel generator");
            augment(test, generator, 0, EnthalpyItems.FLUID_CAPACITY_AUGMENT.toStack());
            int expectedCapacity = baseCapacity + baseCapacity / 2;
            var side = RelativeSide.LEFT.getDirection(generator.getDirection());
            var inlet = test.getLevel().getCapability(Capabilities.FluidHandler.BLOCK, generator.getBlockPos(), side);
            test.assertTrue(inlet != null && inlet.getTankCapacity(0) == expectedCapacity
                            && inlet.fill(new FluidStack(Fluids.WATER, 100), net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE) == 0,
                    "The native sided capability has the expanded capacity and the original fuel validator");
            test.assertTrue(inlet.fill(new FluidStack(fuelType, expectedCapacity + 1),
                            net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE) == expectedCapacity,
                    "The input fills the expanded tank exactly to its capacity");

            test.assertTrue(MachineUpgrades.removeAugment(generator, 0).is(EnthalpyItems.FLUID_CAPACITY_AUGMENT.get())
                            && tank.getCapacity() == baseCapacity && tank.getFluidAmount() == expectedCapacity,
                    "Removing the augment preserves an overfilled tank");
            test.assertTrue(inlet.fill(new FluidStack(fuelType, 1),
                            net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.SIMULATE) == 0,
                    "An overfilled tank stops taking fuel immediately");

            var restored = (TileEntityMekanism) Dismantling.dismantleAndPlace(test, generator);
            var restoredTank = restored.getFluidTanks(null).getFirst();
            test.assertTrue(restoredTank.getCapacity() == baseCapacity && restoredTank.getFluidAmount() == expectedCapacity,
                    "Native dismantling and re-placement keep all fuel");
            tick(test, restored);
            test.assertTrue(restoredTank.getFluidAmount() == expectedCapacity - nativeDebit,
                    "Fuel above the new capacity drains only by the original per-tick debit");
            LogUtils.getLogger().info("MKE_LIQUID_FUEL_CAPACITY_OK {} base={} expanded={} native_debit={}",
                    path, baseCapacity, expectedCapacity, nativeDebit);
        }
        test.succeed();
    }

    @GameTest(template = "power", batch = "addonPower")
    public static void generatorStorageAndOutputObeyTheNativeFuelCycle(GameTestHelper test) {
        if (!ModList.get().isLoaded(GENERATORS)) {
            test.succeed();
            return;
        }
        for (String path : GENERATOR_PATHS) {
            var tile = place(test, SOURCE, GENERATORS + ":" + path);
            var energy = MekanismMachineSupport.energy(tile);
            var generator = (NativeGenerator.OutputLimit) tile;
            long capacity = energy.getMaxEnergy();
            long output = generator.mekenthalpy$maxOutput();
            component(test, tile, EnthalpyItems.REINFORCED_INTEGRAL_COMPONENT.toStack());
            augment(test, tile, 0, EnthalpyItems.GENERATOR_OUTPUT_AUGMENT.toStack());
            test.assertTrue(capacity > 0 && output > 0 && energy.getMaxEnergy() == capacity * 2 && generator.mekenthalpy$maxOutput() == output * 2,
                    path + " must apply both rules at the native buffer and emitter");
            test.assertTrue(energy.insert(23, Action.EXECUTE, AutomationType.EXTERNAL) == 23 && energy.isEmpty(),
                    "The generator buffer must preserve its output-only electrical port");
            var fuelRecovery = path.equals("bio_generator") ? MachineUpgrades.InstallResult.INSTALLED : MachineUpgrades.InstallResult.WRONG_MACHINE;
            test.assertTrue(MachineUpgrades.installAugment(tile, 1, EnthalpyItems.GENERATOR_FUEL_RECOVERY_AUGMENT.toStack()) == fuelRecovery,
                    "Among the six native machines only the bio generator supports fuel recovery");
            var preview = MachineAugmentPreview.capture(tile);
            test.assertTrue(preview.mode() == MachineAugmentPreview.Mode.GENERATOR_OUTPUT && preview.capacity() == 2_000 && preview.export() == 2_000,
                    "Generator sockets must preview the installed storage and output multipliers");
        }

        var bio = place(test, SOURCE, GENERATORS + ":bio_generator");
        var energy = MekanismMachineSupport.energy(bio);
        long plainRate = ((NativeGenerator.OutputLimit) bio).mekenthalpy$maxOutput();
        var fuel = bio.getFluidTanks(null).getFirst();
        var bioethanol = BuiltInRegistries.FLUID.getOptional(ResourceLocation.parse(GENERATORS + ":bioethanol")).orElseThrow();
        test.assertTrue(fuel.insert(new FluidStack(bioethanol, 5), Action.EXECUTE, AutomationType.EXTERNAL).isEmpty(), "The native tank must accept bioethanol");
        tick(test, bio);
        long perUnit = energy.getEnergy();
        test.assertTrue(perUnit > 0 && fuel.getFluidAmount() == 4, "The unmodified generator must burn exactly one mB");
        component(test, bio, EnthalpyItems.REINFORCED_INTEGRAL_COMPONENT.toStack());
        augment(test, bio, 0, EnthalpyItems.GENERATOR_OUTPUT_AUGMENT.toStack());
        tick(test, bio);
        test.assertTrue(energy.getEnergy() == perUnit * 2 && fuel.getFluidAmount() == 3, "The output coil must preserve energy per mB");
        energy.setEnergy(energy.getMaxEnergy());
        tick(test, bio);
        test.assertTrue(energy.getEnergy() == energy.getMaxEnergy() && fuel.getFluidAmount() == 3, "Full storage must pause the native fuel debit");

        var restored = (TileEntityMekanism) Dismantling.dismantleAndPlace(test, bio);
        energy = MekanismMachineSupport.energy(restored);
        test.assertTrue(energy.getEnergy() == energy.getMaxEnergy() && restored.getFluidTanks(null).getFirst().getFluidAmount() == 3
                        && MachineUpgrades.augment(restored, 0).is(EnthalpyItems.GENERATOR_OUTPUT_AUGMENT.get()),
                "Placement must restore expanded energy, the actual fuel and both installed parts");
        var side = restored.getDirection();
        var sinkPos = restored.getBlockPos().relative(side);
        test.getLevel().setBlockAndUpdate(sinkPos, MekanismBlocks.ULTIMATE_ENERGY_CUBE.get().defaultBlockState());
        var receiver = (TileEntityMekanism) test.getLevel().getBlockEntity(sinkPos);
        inputOnly(receiver);
        long initial = energy.getEnergy();
        tick(test, restored);
        long delivered = MekanismMachineSupport.energy(receiver).getEnergy();
        test.assertTrue(delivered == plainRate * 2 && initial - energy.getEnergy() + perUnit == delivered
                        && restored.getFluidTanks(null).getFirst().getFluidAmount() == 2,
                "The native output face must charge the actual receiving cube and pay for the next fuel tick");
        MachineUpgrades.removeAugment(restored, 0);
        tick(test, restored);
        test.assertTrue(MekanismMachineSupport.energy(receiver).getEnergy() - delivered == plainRate,
                "Removing the coil must immediately restore the original cable-emission budget");
        LogUtils.getLogger().info("MKE_GENERATORS_OK hosts=6 bio_j_per_mb={} native_export={} augmented_export={} carried_capacity={}",
                perUnit, plainRate, delivered, energy.getMaxEnergy());
        test.succeed();
    }

    @GameTest(template = "power", batch = "nativeBioFuelYield")
    public static void bioFuelRecoveryPaysForExactlyOneMillibucket(GameTestHelper test) {
        if (!ModList.get().isLoaded(GENERATORS)) {
            test.succeed();
            return;
        }
        var bio = place(test, SOURCE, GENERATORS + ":bio_generator");
        var input = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, bio.getBlockPos(), bio.getDirection());
        test.assertTrue(input != null && input.insertItem(0, MekanismItems.BIO_FUEL.get().getDefaultInstance(), false).isEmpty(),
                "The original sided item input accepts a bio fuel item");
        var fuel = bio.getFluidTanks(null).getFirst();
        var energy = MekanismMachineSupport.energy(bio);
        tick(test, bio);
        long nativeYield = energy.getEnergy();
        test.assertTrue(nativeYield > 0 && fuel.getFluidAmount() == 199 && input.getStackInSlot(0).isEmpty(), "The original item converts to 200 mB and one mB is spent");
        component(test, bio, EnthalpyItems.REINFORCED_INTEGRAL_COMPONENT.toStack());
        test.assertTrue(MachineUpgrades.installAugment(bio, 0, EnthalpyItems.RENEWABLE_GENERATION_AUGMENT.toStack())
                        == MachineUpgrades.InstallResult.WRONG_MACHINE, "Wind and solar boost is not a fuel augment");
        augment(test, bio, 0, EnthalpyItems.GENERATOR_FUEL_RECOVERY_AUGMENT.toStack());
        long boostedYield = nativeYield + nativeYield / 4;
        tick(test, bio);
        test.assertTrue(fuel.getFluidAmount() == 198 && energy.getEnergy() == nativeYield + boostedYield
                        && ((NativeGenerator.BioFuel) bio).mekenthalpy$lastBioProduction() == boostedYield,
                "The upgraded millibucket pays the full boosted FE and the displayed production is actual");

        long capacity = energy.getMaxEnergy();
        energy.setEnergy(capacity - boostedYield + 1);
        tick(test, bio);
        test.assertTrue(fuel.getFluidAmount() == 198 && energy.getEnergy() == capacity - boostedYield + 1
                        && ((NativeGenerator.BioFuel) bio).mekenthalpy$lastBioProduction() == 0,
                "One FE short of the upgraded yield pauses the fuel debit");
        energy.setEnergy(capacity - boostedYield);
        tick(test, bio);
        tick(test, bio);
        test.assertTrue(fuel.getFluidAmount() == 197 && energy.getEnergy() == capacity,
                "An exact fit burns one millibucket and full storage pauses");

        var restored = reloadGenerator(test, bio);
        var restoredFuel = restored.getFluidTanks(null).getFirst();
        var restoredEnergy = MekanismMachineSupport.energy(restored);
        test.assertTrue(restoredEnergy.getEnergy() == capacity && restoredFuel.getFluidAmount() == 197
                        && MachineUpgrades.augment(restored, 0).is(EnthalpyItems.GENERATOR_FUEL_RECOVERY_AUGMENT.get()),
                "The existing fuel recovery item, bioethanol and FE survive loading");
        restoredEnergy.setEnergy(0);
        tick(test, restored);
        test.assertTrue(restoredEnergy.getEnergy() == boostedYield && restoredFuel.getFluidAmount() == 196,
                "The restored augment still grants its yield");
        test.assertTrue(MachineUpgrades.removeAugment(restored, 0).is(EnthalpyItems.GENERATOR_FUEL_RECOVERY_AUGMENT.get()),
                "The recovery augment comes out of its slot");
        tick(test, restored);
        test.assertTrue(restoredEnergy.getEnergy() == boostedYield + nativeYield && restoredFuel.getFluidAmount() == 195,
                "Taking the augment out restores the yield for the next millibucket");
        LogUtils.getLogger().info("MKE_BIO_YIELD_OK fuel=1mB native={} boosted={} per_mb full_and_one_short_pause=true", nativeYield, boostedYield);
        test.succeed();
    }

    @GameTest(template = "power", batch = "nativeRenewableYield")
    public static void renewableGenerationUsesNativeConditions(GameTestHelper test) {
        if (!checkGeneratorRecipe(test, EnthalpyItems.RENEWABLE_GENERATION_AUGMENT.toStack())) {
            test.succeed();
            return;
        }
        test.setDayTime(6_000);
        test.getLevel().updateSkyBrightness();
        for (String path : RENEWABLE_PATHS) {
            var tile = place(test, SOURCE, GENERATORS + ":" + path);
            var augmentItem = EnthalpyItems.RENEWABLE_GENERATION_AUGMENT;
            test.assertTrue(MachineUpgrades.installAugment(tile, 0, augmentItem.toStack()) == MachineUpgrades.InstallResult.COMPONENT_REQUIRED,
                    "The renewable part requires an integral component");
            component(test, tile, EnthalpyItems.REINFORCED_INTEGRAL_COMPONENT.toStack());
            var energy = MekanismMachineSupport.energy(tile);
            long nativeProduction = measureRenewable(test, tile);
            test.assertTrue(nativeProduction > 0 && energy.getEnergy() == nativeProduction, "Record a native production tick for " + path);
            augment(test, tile, 0, augmentItem.toStack());
            test.assertTrue(MachineUpgrades.installAugment(tile, 1, augmentItem.toStack()) == MachineUpgrades.InstallResult.INSTALL_LIMIT,
                    "Exactly one generation augment fits a machine");
            long boosted = nativeProduction + nativeProduction / 4;
            energy.setEnergy(0);
            tick(test, tile);
            var generator = (NativeGenerator.Renewable) tile;
            test.assertTrue(generator.mekenthalpy$lastProduction() == boosted && energy.getEnergy() == boosted,
                    path + " must credit the increased native generation");

            augment(test, tile, 1, EnthalpyItems.GENERATOR_THROTTLE_AUGMENT.toStack());
            long capacity = energy.getMaxEnergy();
            long initial = capacity - capacity / 4;
            energy.setEnergy(initial);
            tick(test, tile);
            test.assertTrue(generator.mekenthalpy$lastProduction() == boosted / 4 && energy.getEnergy() == initial + boosted / 4,
                    "The existing throttle applies after the generation bonus");
            MachineUpgrades.removeAugment(tile, 1);
            energy.setEnergy(capacity - 3);
            tick(test, tile);
            test.assertTrue(generator.mekenthalpy$lastProduction() == 3 && energy.getEnergy() == capacity,
                    "The energy buffer accepts only the last three FE it can hold");
            tick(test, tile);
            test.assertTrue(generator.mekenthalpy$lastProduction() == 0 && energy.getEnergy() == capacity, "A full buffer credits zero");

            var restored = reloadGenerator(test, tile);
            var restoredEnergy = MekanismMachineSupport.energy(restored);
            test.assertTrue(restoredEnergy.getEnergy() == capacity && MachineUpgrades.augment(restored, 0).is(augmentItem.get()),
                    "The part and full buffer reload together");
            restoredEnergy.setEnergy(0);
            test.assertTrue(measureRenewable(test, restored) == boosted, "The reloaded block still generates at the augmented rate");
            test.assertTrue(MachineUpgrades.removeAugment(restored, 0).is(augmentItem.get()), "The augment can be removed after loading");
            restoredEnergy.setEnergy(0);
            test.assertTrue(measureRenewable(test, restored) == nativeProduction, "Removing the part restores production under the same conditions");
            augment(test, restored, 0, augmentItem.toStack());
            restoredEnergy.setEnergy(0);
            var restoredGenerator = (NativeGenerator.Renewable) restored;
            if (path.equals("wind_generator")) {
                test.getLevel().setBlockAndUpdate(restored.getBlockPos().above(5), Blocks.STONE.defaultBlockState());
                // Let the level update its skylight and the wind generator run its next periodic check.
                test.succeedWhen(() -> {
                    test.assertTrue(restoredGenerator.mekenthalpy$lastProduction() == 0, "A covered wind rotor must stop generating");
                    LogUtils.getLogger().info("MKE_RENEWABLE_YIELD_OK {} native={} boosted={} full=0 blocked=0", path, nativeProduction, boosted);
                });
                return;
            }
            test.setDayTime(18_000);
            test.getLevel().updateSkyBrightness();
            tick(test, restored);
            test.assertTrue(restoredGenerator.mekenthalpy$lastProduction() == 0, "The wind and solar boost alone cannot generate at night");
            test.setDayTime(6_000);
            test.getLevel().updateSkyBrightness();
            LogUtils.getLogger().info("MKE_RENEWABLE_YIELD_OK {} native={} boosted={} full=0 blocked_or_night=0", path, nativeProduction, boosted);
        }
    }

    @GameTest(template = "power", batch = "nativeMoonlight", timeoutTicks = 300)
    public static void ordinarySolarCanGenerateInMoonlight(GameTestHelper test) throws ReflectiveOperationException {
        checkMoonlight(test, "solar_generator", 12);
    }

    @GameTest(template = "power", batch = "nativeMoonlight", timeoutTicks = 300)
    public static void advancedSolarCanGenerateInMoonlight(GameTestHelper test) throws ReflectiveOperationException {
        checkMoonlight(test, "advanced_solar_generator", 75);
    }

    private static void checkMoonlight(GameTestHelper test, String path, long expected) throws ReflectiveOperationException {
        var part = EnthalpyItems.MOONLIGHT_GENERATION_AUGMENT;
        if (!checkGeneratorRecipe(test, part.toStack())) {
            test.succeed();
            return;
        }
        var level = test.getLevel();
        test.setDayTime(6_000);
        level.updateSkyBrightness();
        var solar = place(test, SOURCE, GENERATORS + ":" + path);
        var energy = MekanismMachineSupport.energy(solar);
        var generator = (NativeGenerator.Renewable) solar;
        long noon = measureRenewable(test, solar);
        test.assertTrue(noon > 0, "The daytime fixture needs unobstructed sun");
        component(test, solar, EnthalpyItems.REINFORCED_INTEGRAL_COMPONENT.toStack());
        augment(test, solar, 0, part.toStack());
        energy.setEnergy(0);
        tick(test, solar);
        test.assertTrue(generator.mekenthalpy$lastProduction() == noon, "A moonlight part leaves normal daylight production at its native rate");

        test.setDayTime(18_000);
        level.updateSkyBrightness();
        energy.setEnergy(0);
        tick(test, solar);
        test.assertTrue(generator.mekenthalpy$lastProduction() == expected && energy.getEnergy() == expected,
                "A clear night must credit the rounded quarter-power moonlight yield");
        test.assertTrue(!(boolean) solar.getClass().getMethod("canSeeSun").invoke(solar),
                "Moonlight does not report daylight to Mekanism's evaporation plant");

        solar.setControlType(RedstoneControl.HIGH);
        energy.setEnergy(0);
        tick(test, solar);
        test.assertTrue(energy.isEmpty(), "The original redstone mode can disable moonlight production");
        solar.setControlType(RedstoneControl.DISABLED);
        augment(test, solar, 1, EnthalpyItems.RENEWABLE_GENERATION_AUGMENT.toStack());
        long combined = expected + expected / 4;
        tick(test, solar);
        test.assertTrue(energy.getEnergy() == combined, "The wind and solar multiplier also applies to moonlight");
        energy.setEnergy(energy.getMaxEnergy());
        tick(test, solar);
        test.assertTrue(generator.mekenthalpy$lastProduction() == 0, "Full storage stops moonlight production");

        var restored = reloadGenerator(test, solar);
        var restoredEnergy = MekanismMachineSupport.energy(restored);
        test.assertTrue(MachineUpgrades.augment(restored, 0).is(part.get())
                        && MachineUpgrades.augment(restored, 1).is(EnthalpyItems.RENEWABLE_GENERATION_AUGMENT.get())
                        && restoredEnergy.getEnergy() == restoredEnergy.getMaxEnergy(), "Both augments and the buffer survive loading");
        restoredEnergy.setEnergy(0);
        tick(test, restored);
        test.assertTrue(restoredEnergy.getEnergy() == combined, "Reloaded moonlight produces the same FE");
        var recovered = MachineUpgrades.removeAugment(restored, 0);
        restoredEnergy.setEnergy(0);
        tick(test, restored);
        test.assertTrue(recovered.is(part.get()) && restoredEnergy.isEmpty(), "Removing the moonlight part turns night production off");
        augment(test, restored, 0, recovered);
        tick(test, restored);

        boolean advanced = path.equals("advanced_solar_generator");
        var samplingPosition = restored.getBlockPos().above(advanced ? 2 : 0);
        var center = samplingPosition.above();
        int radius = advanced ? 2 : 1;
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                level.setBlockAndUpdate(center.offset(x, 0, z), Blocks.STONE.defaultBlockState());
            }
        }
        var restoredGenerator = (NativeGenerator.Renewable) restored;
        test.succeedWhen(() -> {
            test.assertTrue(!level.canSeeSky(samplingPosition), "Wait for the server to update skylight under the roof");
            restoredEnergy.setEnergy(0);
            tick(test, restored);
            test.assertTrue(restoredGenerator.mekenthalpy$lastProduction() == 0 && restoredEnergy.isEmpty(), "A roof blocks the moonlight");
            LogUtils.getLogger().info("MKE_MOONLIGHT_YIELD_OK {} day={} moonlight={} combined={} blocked=0 redstone=0",
                    path, noon, expected, combined);
        });
    }

    static boolean checkGeneratorRecipe(GameTestHelper test, ItemStack result) {
        boolean installed = ModList.get().isLoaded(GENERATORS);
        var recipe = test.getLevel().getRecipeManager().byKey(BuiltInRegistries.ITEM.getKey(result.getItem()));
        test.assertTrue(recipe.isPresent() == installed, "The craft is conditional on Mekanism Generators");
        if (installed) {
            var craft = (CraftingRecipe) recipe.orElseThrow().value();
            var ingredients = craft.getIngredients().stream()
                    .map(ingredient -> ingredient.isEmpty() ? ItemStack.EMPTY : ingredient.getItems()[0].copy()).toList();
            var grid = CraftingInput.of(3, 3, ingredients);
            test.assertTrue(craft.matches(grid, test.getLevel()) && craft.assemble(grid, test.getLevel().registryAccess()).is(result.getItem()),
                    "The new augment is craftable using its registered ingredients");
        }
        return installed;
    }

    private static long measureRenewable(GameTestHelper test, TileEntityMekanism tile) {
        var generator = (NativeGenerator.Renewable) tile;
        for (int warmUp = 0; warmUp < 40; warmUp++) {
            tick(test, tile);
            long measured = generator.mekenthalpy$lastProduction();
            if (measured > 0) {
                return measured;
            }
        }
        return 0;
    }

    static TileEntityMekanism reloadGenerator(GameTestHelper test, TileEntityMekanism tile) {
        var level = test.getLevel();
        var saved = tile.saveWithFullMetadata(level.registryAccess());
        var restored = (TileEntityMekanism) BlockEntity.loadStatic(tile.getBlockPos(), tile.getBlockState(), saved, level.registryAccess());
        level.setBlockEntity(restored);
        return restored;
    }

    @GameTest(template = "power", batch = "renewableThrottle")
    public static void throttlingUsesRealSolarAndWindProduction(GameTestHelper test) {
        if (!ModList.get().isLoaded(GENERATORS)) {
            test.succeed();
            return;
        }
        test.setDayTime(6_000);
        test.getLevel().updateSkyBrightness();
        for (String path : RENEWABLE_PATHS) {
            var tile = place(test, SOURCE, GENERATORS + ":" + path);
            component(test, tile, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack());
            var energy = MekanismMachineSupport.energy(tile);
            var generator = (NativeGenerator.Renewable) tile;
            for (int i = 0; i < 40 && generator.mekenthalpy$lastProduction() == 0; i++) {
                tick(test, tile);
            }
            long potential = generator.mekenthalpy$lastProduction();
            test.assertTrue(potential > 1, "The fixture needs real daylight or wind for " + path + ", got " + potential);
            augment(test, tile, 0, EnthalpyItems.GENERATOR_THROTTLE_AUGMENT.toStack());
            long capacity = energy.getMaxEnergy();
            long room = capacity / 4;
            long initial = capacity - room;
            energy.setEnergy(initial);
            tick(test, tile);
            long actual = generator.mekenthalpy$lastProduction();
            test.assertTrue(actual == Math.max(1L, (long) (potential * (room / (double) capacity))) && energy.getEnergy() - initial == actual,
                    "Throttle and the real buffer must agree on " + path + ": potential=" + potential + ", actual=" + actual);
            energy.setEnergy(capacity);
            tick(test, tile);
            test.assertTrue(generator.mekenthalpy$lastProduction() == 0 && energy.getEnergy() == capacity, "Full storage must credit zero generation");
            MachineUpgrades.removeAugment(tile, 0);
            energy.setEnergy(0);
            tick(test, tile);
            test.assertTrue(generator.mekenthalpy$lastProduction() == potential && energy.getEnergy() == potential,
                    "Removing the throttle must restore native generation for " + path);
            LogUtils.getLogger().info("MKE_RENEWABLE_OK {} native_j={} quarter_room_j={} full_j=0", path, potential, actual);
        }
        test.succeed();
    }

    @GameTest(template = "power", batch = "cubeCoils")
    public static void highTierCubesTransferTheConfiguredAmountOnTheirActualFaces(GameTestHelper test) {
        for (var name : List.of("basic", "advanced", "elite", "ultimate")) {
            checkCubeOutput(test, "mekanism:" + name + "_energy_cube");
        }
        for (var family : CubeFamily.values()) {
            if (ModList.get().isLoaded(family.namespace)) {
                for (String tier : family.tiers) {
                    checkCubeOutput(test, family.id(tier, "_energy_cube"));
                }
            }
        }
        var creative = place(test, SOURCE, "mekanism:creative_energy_cube");
        test.assertFalse(MekanismMachineSupport.supports(creative), "Creative power must stay outside the finite storage rules");
        test.succeed();
    }

    private static void checkCubeOutput(GameTestHelper test, String id) {
        var source = place(test, SOURCE, id);
        var receiver = place(test, SOURCE.east(), id);
        inputOnly(receiver);
        var config = ((ISideConfiguration) source).getConfig().getConfig(TransmissionType.ENERGY);
        for (var side : RelativeSide.values()) {
            config.setDataType(side == RelativeSide.FRONT ? DataType.OUTPUT : DataType.NONE, side);
        }
        config.setEjecting(true);
        var energy = MekanismMachineSupport.energy(source);
        var target = MekanismMachineSupport.energy(receiver);
        test.assertTrue(energy instanceof NativeCubeEnergy && new ItemStack(source.getBlockState().getBlock()).is(Holding.CONTAINERS),
                "The actual storage buffer and enchantment tag must support " + id);
        long capacity = energy.getMaxEnergy();
        energy.setEnergy(capacity);
        long baseRate = energy.extract(Long.MAX_VALUE, Action.SIMULATE, AutomationType.INTERNAL);
        tick(test, source);
        test.assertTrue(baseRate > 0 && target.getEnergy() == baseRate && energy.getEnergy() == capacity - baseRate, "Native output mismatch for " + id);
        component(test, source, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack());
        augment(test, source, 0, EnthalpyItems.STABILIZED_ENERGY_COIL_AUGMENT.toStack());
        long expanded = MathUtils.multiplyClamped(capacity, 9);
        long offered = baseRate * 10;
        test.assertTrue(energy.insert(offered, Action.SIMULATE, AutomationType.INTERNAL) == baseRate
                && energy.getEnergy() == capacity - baseRate, "Battery input limit mismatch for " + id);
        test.assertTrue(energy.getMaxEnergy() == expanded && energy.extract(Long.MAX_VALUE, Action.SIMULATE, AutomationType.INTERNAL) == baseRate * 9,
                "Expanded capacity and battery transfer mismatch for " + id);
        energy.setEnergy(expanded);
        tick(test, source);
        test.assertTrue(target.getEnergy() == baseRate * 10 && energy.getEnergy() == expanded - baseRate * 9,
                "The actual ejection budget and received energy must match the coil on " + id);
        var preview = MachineAugmentPreview.capture(source);
        test.assertTrue(preview.mode() == MachineAugmentPreview.Mode.ENERGY_CUBE && preview.capacity() == 9_000 && preview.usage() == 9_000,
                "The cube's component window must report real capacity and transfer multipliers");
        MachineUpgrades.removeAugment(source, 0);
        long reserve = energy.getEnergy();
        test.assertTrue(energy.getMaxEnergy() < reserve && energy.getNeeded() == 0 && energy.insert(31, Action.EXECUTE, AutomationType.MANUAL) == 31
                        && energy.extract(19, Action.EXECUTE, AutomationType.MANUAL) == 19 && energy.getEnergy() == reserve - 19,
                "Discharging above the downgraded capacity must preserve the exact remainder");
        LogUtils.getLogger().info("MKE_CUBE_PORT_OK {} native_j={} expanded_j={} native_j_per_tick={} coil_j_per_tick={}",
                id, capacity, expanded, baseRate, baseRate * 9);
    }

    @GameTest(template = "power", batch = "cubeTiers")
    public static void installersAndWorkbenchCarryTheActualChargePartsAndHolding(GameTestHelper test) {
        var player = InnovationEquipmentTest.player(test);
        try {
            for (var family : CubeFamily.values()) {
                if (ModList.get().isLoaded(family.namespace)) {
                    upgradeCubes(test, player, family, true);
                    upgradeCubes(test, player, family, false);
                }
            }
            test.succeed();
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    private static void upgradeCubes(GameTestHelper test, ServerPlayer player, CubeFamily family, boolean installer) {
        var level = test.getLevel();
        var pos = test.absolutePos(SOURCE);
        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        var holding = HoldingTest.enchantment(test);
        var initial = NativeStorageHoldingTest.anvil(test, player, holding, new ItemStack(MekanismBlocks.ULTIMATE_ENERGY_CUBE.get()));
        var operator = test.makeMockPlayer(GameType.SURVIVAL);
        // The networked GameTest player supplies the resolvable owner profile, but always reports creative mode.
        operator.setUUID(player.getUUID());
        test.assertFalse(operator.isCreative(), "Tier installers must be exercised by a survival player");
        var source = (TileEntityMekanism) NativeStorageHoldingTest.place(test, player, pos, initial);
        component(test, source, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack());
        augment(test, source, 0, EnthalpyItems.STABILIZED_ENERGY_COIL_AUGMENT.toStack());
        long charge = 2_300_000_123L;
        MekanismMachineSupport.energy(source).setEnergy(charge);
        for (String tier : family.tiers) {
            ItemStack crafted = ItemStack.EMPTY;
            if (installer) {
                var tool = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(family.id(tier, "_tier_installer"))).orElseThrow().getDefaultInstance();
                source = (TileEntityMekanism) NativeStorageHoldingTest.upgrade(test, operator, pos, tool);
                test.assertTrue(operator.getItemInHand(InteractionHand.MAIN_HAND).isEmpty(), "Survival upgrade to " + tier
                        + " must consume the held installer; hand=" + operator.getItemInHand(InteractionHand.MAIN_HAND) + ", block=" + source.getBlockState());
            } else {
                var carried = NativeStorageHoldingTest.dismantle(test, source);
                var recipe = (CraftingRecipe) level.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath(family.namespace, "energy_cube/" + tier))
                        .orElseThrow().value();
                var ingredients = new ArrayList<ItemStack>();
                for (var ingredient : recipe.getIngredients()) {
                    ingredients.add(ingredient.getItems()[0].copy());
                }
                ingredients.set(4, carried);
                var grid = CraftingInput.of(3, 3, ingredients);
                var next = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level).orElseThrow().value().assemble(grid, level.registryAccess());
                test.assertTrue(!next.isEmpty() && EnchantmentHelper.getItemEnchantmentLevel(holding, next) == 4
                                && StorageUtils.getEnergyContainer(next, 0).getEnergy() == charge, "The actual workbench output must carry Holding and charge");
                crafted = InnovationEquipmentTest.reload(test, next.copy());
                source = (TileEntityMekanism) NativeStorageHoldingTest.place(test, player, pos, next);
            }
            var id = BuiltInRegistries.BLOCK.getKey(source.getBlockState().getBlock());
            var buffer = MekanismMachineSupport.energy(source);
            var saved = source.saveWithFullMetadata(level.registryAccess());
            source = (TileEntityMekanism) BlockEntity.loadStatic(pos, source.getBlockState(), saved, level.registryAccess());
            level.setBlockEntity(source);
            var restored = MekanismMachineSupport.energy(source);
            test.assertTrue(id.toString().equals(family.id(tier, "_energy_cube")), "Wrong tier after upgrade: " + id);
            test.assertTrue(buffer.getEnergy() == charge && restored.getEnergy() == charge,
                    "Charge changed on " + id + " before save=" + buffer.getEnergy() + " after restore=" + restored.getEnergy());
            test.assertTrue(NativeStorageHolding.enchantments(source).getLevel(holding) == 4, "Lost Holding IV on " + id);
            test.assertTrue(MachineUpgrades.component(source).is(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.get())
                            && MachineUpgrades.augment(source, 0).is(EnthalpyItems.STABILIZED_ENERGY_COIL_AUGMENT.get()),
                    "Lost the integral component or coil on " + id);
            // Production defaults: hardened (1.5) and stabilized coil (6), followed by Holding IV (3).
            long expected = MathUtils.multiplyClamped(((AugmentableEnergyBuffer) restored).nativeCapacity(), 9 * 3);
            test.assertTrue(restored.getMaxEnergy() == expected,
                    "Capacity changed on " + id + " expected=" + expected + " restored=" + restored.getMaxEnergy());
            // The default tiers all discharge their native buffer in 1,000 ticks.
            long rate = expected / 1_000;
            var display = MachineAugmentPreview.capture(source);
            test.assertTrue(display.capacity() == 27_000 && display.usage() == 27_000
                    && restored.extract(2 * rate, Action.SIMULATE, AutomationType.INTERNAL) == rate
                    && restored.insert(2 * rate, Action.SIMULATE, AutomationType.INTERNAL) == rate,
                    "Holding plus installed parts must scale both ports and their preview on " + id);
            if (!crafted.isEmpty()) {
                var battery = StorageUtils.getEnergyContainer(crafted, 0);
                test.assertTrue(battery.getMaxEnergy() == expected
                        && battery.extract(2 * rate, Action.EXECUTE, AutomationType.EXTERNAL) == rate
                        && battery.insert(2 * rate, Action.EXECUTE, AutomationType.EXTERNAL) == rate
                        && battery.getEnergy() == charge, "Carry both finite transfer budgets through crafting and readback on " + id);
            }
        }
        LogUtils.getLogger().info("MKE_CUBE_UPGRADE_OK {} path={} tiers={} joules={} holding=4", family.namespace, installer ? "installer" : "crafting", family.tiers.size(), charge);
    }

    static TileEntityMekanism place(GameTestHelper test, BlockPos relative, String id) {
        var block = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(id)).orElseThrow();
        var level = test.getLevel();
        var pos = test.absolutePos(relative);
        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(pos, Attribute.setFacing(block.defaultBlockState(), Direction.EAST));
        return (TileEntityMekanism) level.getBlockEntity(pos);
    }

    static void inputOnly(TileEntityMekanism receiver) {
        var config = ((ISideConfiguration) receiver).getConfig().getConfig(TransmissionType.ENERGY);
        for (var side : RelativeSide.values()) {
            config.setDataType(DataType.INPUT, side);
        }
        config.setEjecting(false);
    }

    static void component(GameTestHelper test, TileEntityMekanism host, ItemStack item) {
        var result = MachineUpgrades.installComponent(host, item);
        test.assertTrue(result == MachineUpgrades.InstallResult.INSTALLED, "Component must install on " + host.getBlockState() + ": " + result);
    }

    static void augment(GameTestHelper test, TileEntityMekanism host, int slot, ItemStack item) {
        test.assertTrue(MachineUpgrades.installAugment(host, slot, item) == MachineUpgrades.InstallResult.INSTALLED, "Augment must install on " + host.getBlockState());
    }

    static void amplify(GameTestHelper test, TileEntityMekanism host, int slot, ItemStack item) {
        test.assertTrue(MachineUpgrades.installSpeed(host, slot, item, Integer.MAX_VALUE) == MachineUpgrades.InstallResult.INSTALLED,
                "Amplifier must install on " + host.getBlockState());
    }

    /** Four stellar amplifiers per lane: 1 + 4 x 3 = 13 times the speed. */
    static void fillSpeedSlots(GameTestHelper test, TileEntityMekanism host) {
        for (int slot = 0; slot < MachineUpgrades.SPEED_SOCKETS; slot++) {
            amplify(test, host, slot, EnthalpyItems.STELLAR_FLUX_LINKAGE_AMPLIFIER.toStack(MachineUpgrades.lanes(host)));
        }
    }

    static void tick(GameTestHelper test, TileEntityMekanism tile) {
        TileEntityMekanism.tickServer(test.getLevel(), tile.getBlockPos(), tile.getBlockState(), tile);
    }

    private enum CubeFamily {
        EXTRAS("mekanism_extras", List.of("absolute", "supreme", "cosmic", "infinite")),
        EVOLVED("evolvedmekanism", List.of("overclocked", "quantum", "dense", "multiversal"));

        private final String namespace;
        private final List<String> tiers;

        CubeFamily(String namespace, List<String> tiers) {
            this.namespace = namespace;
            this.tiers = tiers;
        }

        private String id(String tier, String suffix) {
            return namespace + ":" + tier + suffix;
        }
    }
}
