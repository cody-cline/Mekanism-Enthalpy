package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.integration.mekanism.AugmentableEnergyBuffer;
import dev.mekenthalpy.integration.mekanism.MekanismMachineSupport;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import dev.mekenthalpy.upgrade.MachineUpgrades.InstallResult;
import java.lang.reflect.Method;
import java.util.List;
import mekanism.common.capabilities.energy.MachineEnergyContainer;
import mekanism.common.inventory.slot.InputInventorySlot;
import mekanism.common.inventory.slot.OutputInventorySlot;
import mekanism.common.registries.MekanismChemicals;
import mekanism.common.registries.MekanismFluids;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.prefab.TileEntityProgressMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpyaddonqa")
@PrefixGameTestTemplate(false)
public final class AddonMachineCompatibilityTest {
    private static final BlockPos POS = new BlockPos(0, 1, 0);

    @GameTest(template = "phase2", batch = "custom_machine_registration")
    public static void customRegistrationsRunEveryRecipeShape(GameTestHelper test) {
        List<Fixture> machines = List.of(
                new Fixture("item", List.of(Items.COBBLESTONE), List.of(Items.STONE), false, false, false),
                new Fixture("inject", List.of(Items.COBBLESTONE), List.of(Items.GRAVEL), true, false, false),
                new Fixture("combine", List.of(Items.COBBLESTONE, Items.SAND), List.of(Items.CLAY), false, false, false),
                new Fixture("saw", List.of(Items.OAK_LOG), List.of(Items.OAK_PLANKS, Items.STICK), false, false, false),
                new Fixture("oxidize", List.of(Items.COBBLESTONE), List.of(), false, true, false),
                new Fixture("crystal", List.of(), List.of(Items.CLAY_BALL), true, false, false),
                new Fixture("chemical", List.of(), List.of(), true, true, false),
                new Fixture("fluid", List.of(), List.of(), false, false, true));
        if (ModList.get().isLoaded("mekanismcustommachines")) {
            for (var fixture : machines) {
                checkCustomMachine(test, fixture);
            }
        }
        test.succeed();
    }

    private static void checkCustomMachine(GameTestHelper test, Fixture fixture) {
        var tile = place(test, "mketestcustom:" + fixture.id());
        var energy = (MachineEnergyContainer<?>) MekanismMachineSupport.energy(tile);
        long nativeCapacity = energy.getMaxEnergy();
        int ticks = tile instanceof TileEntityProgressMachine<?> timed ? timed.getTicksRequired() : 1;
        test.assertTrue(MekanismMachineSupport.supports(tile) && !MekanismMachineSupport.isFactory(tile)
                        && energy instanceof AugmentableEnergyBuffer,
                "Arbitrary registration IDs must still have compatible single-machine energy and components");
        install(test, tile, -1, EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT.toStack());
        test.assertTrue(energy.getMaxEnergy() == nativeCapacity * 6, "Integral storage must be applied");
        install(test, tile, 0, EnthalpyItems.ENERGY_COIL_AUGMENT.toStack());
        var speed = EnthalpyItems.MACHINE_SPEED_AUGMENT.toStack();
        if (tile instanceof TileEntityProgressMachine<?> timed) {
            install(test, tile, 1, speed);
            test.assertTrue(timed.getTicksRequired() < ticks, "Timed recipes must expose their adapted duration");
            ticks = timed.getTicksRequired();
        } else {
            test.assertTrue(MachineUpgrades.installAugment(tile, 1, speed) == InstallResult.WRONG_MACHINE,
                    "Continuous chemistry must keep its native operation cadence");
        }

        var chemicals = tile.getChemicalTanks(null);
        if (fixture.chemicalInput() || fixture.chemicalOutput()) {
            var tank = chemicals.getFirst();
            long before = tank.getCapacity();
            install(test, tile, 2, EnthalpyItems.CHEMICAL_CAPACITY_AUGMENT.toStack());
            test.assertTrue(tank.getCapacity() == before * 3 / 2, "The real chemical tank must expand");
            if (fixture.chemicalInput()) {
                tank.setStackUnchecked(MekanismChemicals.OXYGEN.asStack(10));
            }
        }
        var fluids = tile.getFluidTanks(null);
        if (fixture.fluid()) {
            int before = fluids.getFirst().getCapacity();
            install(test, tile, 2, EnthalpyItems.FLUID_CAPACITY_AUGMENT.toStack());
            test.assertTrue(fluids.size() == 2 && fluids.getFirst().getCapacity() == before * 3 / 2, "The actual routed fluid tanks must expand");
            fluids.getFirst().setStackUnchecked(new FluidStack(Fluids.WATER, 100));
        }
        var inputs = tile.getInventorySlots(null).stream().filter(InputInventorySlot.class::isInstance).toList();
        for (int slot = 0; slot < fixture.input().size(); slot++) {
            inputs.get(slot).setStack(new ItemStack(fixture.input().get(slot)));
        }
        long fee = energy.getEnergyPerTick();
        long charged = fee * ticks;
        energy.setEnergy(charged + 101);
        for (int tick = 0; tick < ticks; tick++) {
            TileEntityMekanism.tickServer(test.getLevel(), tile.getBlockPos(), tile.getBlockState(), tile);
        }
        test.assertTrue(energy.getEnergy() == 101, fixture.id() + " must bill exactly " + charged + " J, remaining=" + energy.getEnergy());
        for (int slot = 0; slot < fixture.input().size(); slot++) {
            test.assertTrue(inputs.get(slot).isEmpty(), "The recipe must consume its declared item inputs");
        }
        var outputs = tile.getInventorySlots(null).stream().filter(OutputInventorySlot.class::isInstance).toList();
        for (int slot = 0; slot < fixture.output().size(); slot++) {
            test.assertTrue(ItemStack.matches(outputs.get(slot).getStack(), new ItemStack(fixture.output().get(slot))),
                    fixture.id() + " must produce its declared item output at " + slot);
        }
        if (fixture.chemicalInput()) {
            test.assertTrue(chemicals.getFirst().isEmpty(), "The recipe must consume ten units of its chemical");
        }
        if (fixture.chemicalOutput()) {
            test.assertTrue(chemicals.getLast().getStack().is(MekanismChemicals.HYDROGEN.get()) && chemicals.getLast().getStored() == 7,
                    "The exact chemical recipe amount must reach the output");
        }
        if (fixture.fluid()) {
            test.assertTrue(fluids.getFirst().isEmpty() && fluids.getLast().getFluid().getFluid() == MekanismFluids.BRINE.asStack(1).getFluid()
                            && fluids.getLast().getFluidAmount() == 75, "The custom fluid recipe must conserve the requested input and output volumes");
        }
        var restored = readBack(test, tile);
        test.assertTrue(MachineUpgrades.component(restored).is(EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT.get())
                        && MachineUpgrades.augment(restored, 0).is(EnthalpyItems.ENERGY_COIL_AUGMENT.get())
                        && MekanismMachineSupport.energy(restored).getEnergy() == 101, "Every shape must read back its parts and remaining energy");
        LogUtils.getLogger().info("MKE_CUSTOM_MACHINE_OK {} ticks={} energy={} chemical={} fluid={}", fixture.id(), ticks, charged,
                fixture.chemicalInput() || fixture.chemicalOutput(), fixture.fluid());
    }

    @GameTest(template = "phase2", batch = "addon_machines")
    public static void magicKeepsNativeBillingAndComponents(GameTestHelper test) throws ReflectiveOperationException {
        if (!ModList.get().isLoaded("mekanism_magic")) {
            test.succeed();
            return;
        }
        var machine = place(test, "mekanism_magic:universal_magic_machine");
        var baseClass = machine.getClass().getSuperclass();
        Method billing = List.of(baseClass.getDeclaredMethods()).stream()
                .filter(method -> method.getName().equals("energyUsagePerTick") && method.getParameterCount() == 1)
                .findFirst().orElseThrow();
        billing.setAccessible(true);
        long plain = (long) billing.invoke(machine, (Object) null);
        install(test, machine, -1, EnthalpyItems.REINFORCED_INTEGRAL_COMPONENT.toStack());
        long adjusted = (long) billing.invoke(machine, (Object) null);
        test.assertTrue(plain > 0 && adjusted == MachineUpgrades.stats(machine).energyPerTick(plain),
                "Magic's own recipe billing must apply the installed parts exactly once");

        var factory = place(test, "mekanism_magic:basic_universal_conversion_factory");
        var energy = MekanismMachineSupport.energy(factory);
        long plainCapacity = energy.getMaxEnergy();
        test.assertTrue(MekanismMachineSupport.isFactory(factory) && energy instanceof AugmentableEnergyBuffer,
                "The real Magic workbench factory must expose factory capacity");
        install(test, factory, -1, EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT.toStack());
        install(test, factory, 0, EnthalpyItems.FACTORY_ENERGY_CAPACITY_AUGMENT.toStack());
        long expanded = energy.getMaxEnergy();
        energy.setEnergy(expanded - 1);
        var restored = readBack(test, factory);
        test.assertTrue(expanded == plainCapacity * 9 && MekanismMachineSupport.energy(restored).getEnergy() == expanded - 1
                        && MachineUpgrades.augment(restored, 0).is(EnthalpyItems.FACTORY_ENERGY_CAPACITY_AUGMENT.get()),
                "The Magic factory must preserve its expanded storage and component on save/read");
        LogUtils.getLogger().info("MKE_MAGIC_COMPAT_OK native_usage={} usage={} factory_capacity={}", plain, adjusted, expanded);
        test.succeed();
    }

    private static TileEntityMekanism place(GameTestHelper test, String id) {
        var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
        test.assertTrue(block != Blocks.AIR, "Expected the actual addon registration " + id);
        test.setBlock(POS, block);
        return test.getBlockEntity(POS);
    }

    private static void install(GameTestHelper test, TileEntityMekanism host, int slot, ItemStack part) {
        var result = slot < 0 ? MachineUpgrades.installComponent(host, part) : MachineUpgrades.installAugment(host, slot, part);
        test.assertTrue(result == InstallResult.INSTALLED, "Expected the part in slot " + slot + " on " + host.getClass().getSimpleName() + ", got " + result);
    }

    private static TileEntityMekanism readBack(GameTestHelper test, TileEntityMekanism tile) {
        var level = test.getLevel();
        var saved = tile.saveWithFullMetadata(level.registryAccess());
        var restored = (TileEntityMekanism) BlockEntity.loadStatic(tile.getBlockPos(), tile.getBlockState(), saved, level.registryAccess());
        level.setBlockEntity(restored);
        return restored;
    }

    private record Fixture(String id, List<Item> input, List<Item> output, boolean chemicalInput, boolean chemicalOutput, boolean fluid) {
    }
}
