package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.integration.mekanism.MekanismMachineSupport;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.item.filter.IngressFilter;
import dev.mekenthalpy.item.filter.IngressFilterItem;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import dev.mekenthalpy.upgrade.MachineUpgrades.InstallResult;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.RelativeSide;
import mekanism.common.capabilities.energy.MachineEnergyContainer;
import mekanism.common.capabilities.heat.BasicHeatCapacitor;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.interfaces.ISideConfiguration;
import mekanism.common.tile.machine.TileEntityFormulaicAssemblicator;
import mekanism.common.tile.prefab.TileEntityProgressMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpyholdingqa")
@PrefixGameTestTemplate(false)
public final class MeSingleProcessorTest {
    private static final BlockPos POS = new BlockPos(2, 2, 2);
    private static final List<String> SINGLES = List.of(
            "me_antiprotonic_nucleosynthesizer",
            "me_chemical_crystallizer",
            "me_chemical_dissolution_chamber",
            "me_chemical_infuser",
            "me_chemical_oxidizer",
            "me_chemical_washer",
            "me_chemixer",
            "me_electrolytic_separator",
            "me_formulaic_assemblicator",
            "me_isotopic_centrifuge",
            "me_large_antiprotonic_nucleosynthesizer",
            "me_large_chemical_infuser",
            "me_large_electrolytic_separator",
            "me_large_rotary_condensentrator",
            "me_large_solar_neutron_activator",
            "me_nutritional_liquifier",
            "me_painting_machine",
            "me_pigment_extractor",
            "me_pigment_mixer",
            "me_planting_station",
            "me_pressurized_reaction_chamber",
            "me_rotary_condensentrator",
            "me_solar_neutron_activator",
            "me_solidification_chamber",
            "me_thermalizer");

    @GameTest(template = "phase2", batch = "meSingle")
    public static void installedEffectsAndStorage(GameTestHelper test) {
        int checked = 0;
        var failed = new ArrayList<String>();
        for (String name : SINGLES) {
            var block = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("mekenergistics:" + name));
            if (block.isEmpty()) continue;
            test.setBlock(POS, block.get());
            TileEntityMekanism tile = test.getBlockEntity(POS);
            try {
                checkMachine(test, tile, name);
                checked++;
            } catch (RuntimeException ex) {
                failed.add(name + " " + ex.getMessage());
                LogUtils.getLogger().error("ME single check failed for {}", name, ex);
            } finally {
                test.getLevel().removeBlockEntity(tile.getBlockPos());
                test.setBlock(POS, Blocks.AIR);
            }
        }
        test.assertTrue(failed.isEmpty(), "ME singles " + failed);
        test.assertTrue(checked >= 16, "Some core ME processors are missing: " + checked);
        LogUtils.getLogger().info("ME singles checked {}", checked);
        test.succeed();
    }

    private static void checkMachine(GameTestHelper test, TileEntityMekanism tile, String name) {
        boolean electric = !(name.contains("solar_neutron") || name.equals("me_thermalizer"));
        boolean fixed = name.contains("electrolytic_separator");
        var energy = (MachineEnergyContainer<?>) MekanismMachineSupport.firstEnergy(tile);
        long original = energy == null ? 0 : energy.getMaxEnergy();
        long charge = energy == null ? 0 : energy.getEnergyPerTick();
        int duration = ticks(tile);
        var fluids = tile.getFluidTanks(null);
        var chemicals = tile.getChemicalTanks(null);
        int[] fluid = fluids.stream().mapToInt(t -> t.getCapacity()).toArray();
        long[] chemical = chemicals.stream().mapToLong(t -> t.getCapacity()).toArray();
        test.assertTrue(electric == (energy != null) && MekanismMachineSupport.supports(tile) && MachineUpgrades.canInstall(tile), "Missing host");
        var integral = EnthalpyItems.REINFORCED_INTEGRAL_COMPONENT.toStack();
        test.assertTrue(MachineUpgrades.installComponent(tile, integral) == InstallResult.INSTALLED && integral.isEmpty(), "Integral");
        if (electric) test.assertTrue(energy.getMaxEnergy() == original * 2, "Energy capacity " + energy.getClass().getSimpleName());
        install(test, tile, EnthalpyItems.MACHINE_SPEED_AUGMENT.toStack(), true);
        if (duration > 1) test.assertTrue(ticks(tile) < duration, "Speed had no effect");
        if (fixed) test.assertTrue(energy.getEnergyPerTick() >= charge, "Fixed price discounted");
        var saved = tile.saveWithoutMetadata(test.getLevel().registryAccess());
        int boosted = ticks(tile);
        remove(test, tile, EnthalpyItems.MACHINE_SPEED_AUGMENT.toStack());
        for (var coil : List.of(EnthalpyItems.ENERGY_COIL_AUGMENT, EnthalpyItems.HIGH_FLUX_ENERGY_COIL_AUGMENT,
                EnthalpyItems.STABILIZED_ENERGY_COIL_AUGMENT)) {
            install(test, tile, coil.toStack(), electric);
            if (electric) {
                test.assertTrue(energy.getMaxEnergy() > original * 2, "No coil effect " + coil.getId());
                remove(test, tile, coil.toStack());
            }
        }
        install(test, tile, EnthalpyItems.CHEMICAL_CAPACITY_AUGMENT.toStack(), !chemicals.isEmpty());
        if (!chemicals.isEmpty()) {
            for (int i = 0; i < chemical.length; i++) {
                test.assertTrue(chemicals.get(i).getCapacity() == chemical[i] * 15 / 8, "Chemical capacity " + i);
            }
            remove(test, tile, EnthalpyItems.CHEMICAL_CAPACITY_AUGMENT.toStack());
        }
        install(test, tile, EnthalpyItems.FLUID_CAPACITY_AUGMENT.toStack(), !fluids.isEmpty());
        if (!fluids.isEmpty()) {
            for (int i = 0; i < fluid.length; i++) {
                test.assertTrue(fluids.get(i).getCapacity() == fluid[i] * 15L / 8, "Fluid capacity " + i);
            }
            remove(test, tile, EnthalpyItems.FLUID_CAPACITY_AUGMENT.toStack());
        }
        test.assertTrue(!MachineUpgrades.removeComponent(tile).isEmpty() && ticks(tile) == duration
                && (!electric || energy.getMaxEnergy() == original && energy.getEnergyPerTick() == charge), "Removal");
        tile.loadWithComponents(saved, test.getLevel().registryAccess());
        test.assertTrue(MachineUpgrades.component(tile).is(EnthalpyItems.REINFORCED_INTEGRAL_COMPONENT.get())
                && MachineUpgrades.augment(tile, 0).is(EnthalpyItems.MACHINE_SPEED_AUGMENT.get())
                && ticks(tile) == boosted && (!electric || energy.getMaxEnergy() == original * 2), "Readback");
        LogUtils.getLogger().info("MKE_ME_SINGLE {} energy={} usage={} duration={} boosted={} efficiency={} tanks={}/{}",
                name, original, normal, duration, boosted, efficient, chemical.length, fluid.length);
    }

    @GameTest(template = "phase2", batch = "meSingle")
    public static void externalFiltersAndOperationCost(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(POS);
        test.setBlock(POS, BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("mekenergistics:me_pigment_extractor")).orElseThrow());
        TileEntityMekanism extractor = test.getBlockEntity(POS);
        var side = RelativeSide.LEFT;
        ((ISideConfiguration) extractor).getConfig().getConfig(TransmissionType.ITEM).setDataType(DataType.INPUT, side);
        var itemIn = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, side.getDirection(extractor.getDirection()));
        var dye = new ItemStack(Items.RED_DYE);
        test.assertTrue(itemIn != null && itemIn.insertItem(0, dye, true).isEmpty(), "Missing dye input");
        MachineUpgrades.installComponent(extractor, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack());
        var filter = IngressFilterItem.ITEM.toStack();
        IngressFilterItem.write(filter, IngressFilter.OPEN.withItem(0, new ItemStack(Items.BLUE_DYE)).withFlags(IngressFilter.ALLOW));
        install(test, extractor, filter, true);
        test.assertTrue(!itemIn.insertItem(0, dye, false).isEmpty() && itemIn.insertItem(0, new ItemStack(Items.BLUE_DYE), false).isEmpty(),
                "Item filter failed on the ME input");

        test.setBlock(POS, BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("mekenergistics:me_electrolytic_separator")).orElseThrow());
        TileEntityMekanism separator = test.getBlockEntity(POS);
        ((ISideConfiguration) separator).getConfig().getConfig(TransmissionType.FLUID).setDataType(DataType.INPUT, side);
        var fluidIn = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, side.getDirection(separator.getDirection()));
        var water = new FluidStack(Fluids.WATER, 500);
        test.assertTrue(fluidIn != null && fluidIn.fill(water, FluidAction.SIMULATE) == 500, "Missing water input");
        MachineUpgrades.installComponent(separator, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack());
        var fluidFilter = IngressFilterItem.FLUID.toStack();
        IngressFilterItem.write(fluidFilter, IngressFilter.OPEN.withFluid(0, new FluidStack(Fluids.LAVA, 1)).withFlags(IngressFilter.ALLOW));
        install(test, separator, fluidFilter, true);
        test.assertTrue(fluidIn.fill(water, FluidAction.EXECUTE) == 0, "Fluid filter failed on the ME input");
        MachineUpgrades.removeAugment(separator, 0);
        test.assertTrue(fluidIn.fill(water, FluidAction.EXECUTE) == 500, "Filter stayed active after removal");

        var energy = (MachineEnergyContainer<?>) MekanismMachineSupport.energy(separator);
        energy.setEnergy(energy.getMaxEnergy());
        long before = energy.getEnergy();
        TileEntityMekanism.tickServer(level, pos, separator.getBlockState(), separator);
        long spent = before - energy.getEnergy();
        long hydrogen = separator.getChemicalTanks(null).getFirst().getStored();
        test.assertTrue(hydrogen == 4 && spent == 2 * energy.getEnergyPerTick(), "Incorrect double charge or throughput " + spent + "/" + hydrogen);
        test.succeed();
    }

    @GameTest(template = "phase2", batch = "meSingle")
    public static void coldAndHotMelting(GameTestHelper test) {
        var block = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("mekenergistics:me_thermalizer"));
        if (block.isEmpty()) {
            test.succeed();
            return;
        }
        test.setBlock(POS, block.get());
        TileEntityMekanism tile = test.getBlockEntity(POS);
        var level = test.getLevel();
        var pos = tile.getBlockPos();
        MachineUpgrades.installComponent(tile, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack());
        var iron = new ItemStack(Items.IRON_INGOT);
        var input = tile.getInventorySlots(null).stream().filter(slot -> slot.isItemValid(iron)).findFirst().orElseThrow();
        input.setStack(iron);
        var output = tile.getFluidTanks(null).getFirst();
        for (int i = 0; i < 5; i++) TileEntityMekanism.tickServer(level, pos, tile.getBlockState(), tile);
        test.assertTrue(!input.isEmpty() && output.isEmpty() && ((TileEntityProgressMachine<?>) tile).getOperatingTicks() == 0,
                "Cold melter bypassed its heat requirement");
        var heat = (BasicHeatCapacitor) tile.getHeatCapacitors(null).getFirst();
        heat.setHeat(2_000 * heat.getHeatCapacity());
        for (int i = 0; i < 50; i++) TileEntityMekanism.tickServer(level, pos, tile.getBlockState(), tile);
        test.assertTrue(input.isEmpty() && output.getFluidAmount() == 90, "Incorrect ME thermalizer output");
        test.succeed();
    }

    private static int ticks(TileEntityMekanism tile) {
        if (tile instanceof TileEntityProgressMachine<?> timed) return timed.getTicksRequired();
        return tile instanceof TileEntityFormulaicAssemblicator assembler ? assembler.getTicksRequired() : 0;
    }

    private static void install(GameTestHelper test, TileEntityMekanism tile, ItemStack item, boolean valid) {
        var original = item.copy();
        var result = MachineUpgrades.installAugment(tile, 0, item);
        test.assertTrue(valid ? result == InstallResult.INSTALLED && item.isEmpty() && MachineUpgrades.stats(tile).activeAugmentMask() == 1
                : result == InstallResult.WRONG_MACHINE && ItemStack.matches(original, item), original + " " + result);
    }

    private static void remove(GameTestHelper test, TileEntityMekanism tile, ItemStack expected) {
        test.assertTrue(ItemStack.matches(expected, MachineUpgrades.removeAugment(tile, 0)), "Cannot recover " + expected);
    }
}
