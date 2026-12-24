package dev.mekenthalpy.tests;

import dev.mekenthalpy.integration.mekanism.MekanismMachineSupport;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.item.innovation.InnovationItems;
import dev.mekenthalpy.machine.WorkbenchBlocks;
import dev.mekenthalpy.machine.WorkbenchTile;
import dev.mekenthalpy.menu.MachineAugmentPreview;
import dev.mekenthalpy.menu.WorkbenchMenu;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import dev.mekenthalpy.upgrade.MachineUpgrades.InstallResult;
import java.util.List;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.RelativeSide;
import mekanism.common.content.blocktype.FactoryType;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tier.FactoryTier;
import mekanism.common.tile.TileEntityEnergyCube;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.component.config.DataType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class EnergyCoilTest {
    private static final BlockPos MACHINE = new BlockPos(0, 1, 0);

    @GameTest(template = "phase2", batch = "energyCoils")
    public static void factoryCapacityReportsOnlyTheWinningBonus(GameTestHelper test) {
        test.setBlock(MACHINE, MekanismBlocks.getFactory(FactoryTier.ULTIMATE, FactoryType.SMELTING).get());
        TileEntityMekanism tile = test.getBlockEntity(MACHINE);
        var buffer = MekanismMachineSupport.energy(tile);
        long base = buffer.getMaxEnergy();
        test.assertTrue(MachineUpgrades.installComponent(tile, EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT.toStack()) == InstallResult.INSTALLED
                        && MachineUpgrades.installAugment(tile, 0, EnthalpyItems.FACTORY_ENERGY_CAPACITY_AUGMENT.toStack()) == InstallResult.INSTALLED
                        && buffer.getMaxEnergy() == 9 * base, "Standalone factory capacity");
        test.assertTrue(MachineUpgrades.installAugment(tile, 1, EnthalpyItems.ENERGY_COIL_AUGMENT.toStack()) == InstallResult.INSTALLED,
                "The coil remains compatible with the factory augment");
        var preview = MachineAugmentPreview.capture(tile);
        test.assertTrue(preview.activeMask() == 2 && preview.standbyMask() == 1 && buffer.getMaxEnergy() == 16 * base,
                "The higher coil bonus wins, subject to the server cap");
        buffer.setEnergy(buffer.getMaxEnergy());
        MachineUpgrades.removeAugment(tile, 1);
        preview = MachineAugmentPreview.capture(tile);
        test.assertTrue(preview.activeMask() == 1 && preview.standbyMask() == 0
                        && buffer.getMaxEnergy() == 9 * base && buffer.getEnergy() == 16 * base && buffer.getNeeded() == 0,
                "Removing the coil resumes the capacity bonus without losing the excess charge");
        test.succeed();
    }

    @GameTest(template = "phase2", batch = "energyCoils")
    public static void theThreeCoilsUseOneSharedGroupAcrossTheMachineCatalog(GameTestHelper test) {
        var level = test.getLevel();
        var tag = TagKey.create(Registries.BLOCK, ResourceLocation.parse("mekenthalpy:energy_coil_hosts"));
        var hosts = BuiltInRegistries.BLOCK.getTag(tag).orElseThrow();
        long builtInHosts = hosts.stream().map(holder -> holder.unwrapKey().orElseThrow().location().getNamespace())
                .filter(namespace -> namespace.equals("mekenthalpy") || namespace.equals("mekanism")).count();
        for (var variant : dev.mekenthalpy.machine.AutomationBlocks.Variant.values()) {
            test.assertTrue(variant.block().defaultBlockState().is(tag), "Missing automation coil host: " + variant.id);
        }
        test.assertTrue(builtInHosts == 101 && MekanismBlocks.CRUSHER.get().defaultBlockState().is(tag)
                && MekanismBlocks.ENRICHMENT_CHAMBER.get().defaultBlockState().is(tag) && MekanismBlocks.COMBINER.get().defaultBlockState().is(tag),
                "All 101 built-in hosts must resolve independently of optional addon entries");
        for (var block : hosts) {
            test.setBlock(MACHINE, block.value());
            TileEntityMekanism tile = test.getBlockEntity(MACHINE);
            long nativeCapacity = MekanismMachineSupport.energy(tile).getMaxEnergy();
            var component = EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack();
            test.assertTrue(MachineUpgrades.installComponent(tile, component) == InstallResult.INSTALLED,
                    "Every listed host must support the hardening gate: " + block);
            for (var coil : List.of(new Coil(EnthalpyItems.ENERGY_COIL_AUGMENT.toStack(), 4, 4),
                    new Coil(EnthalpyItems.STABILIZED_ENERGY_COIL_AUGMENT.toStack(), 6, 2),
                    new Coil(EnthalpyItems.HIGH_FLUX_ENERGY_COIL_AUGMENT.toStack(), 2, 6))) {
                var part = coil.part.copy();
                var id = BuiltInRegistries.ITEM.getKey(part.getItem());
                test.assertTrue(level.getRecipeManager().byKey(id).isPresent()
                                && MachineUpgrades.installAugment(tile, 0, part) == InstallResult.INSTALLED && part.isEmpty()
                                && MekanismMachineSupport.energy(tile).getMaxEnergy() == nativeCapacity * 3 / 2 * coil.capacity
                                && MachineUpgrades.stats(tile).energyTransfer(20) == (tile instanceof TileEntityEnergyCube
                                    ? 30L * Math.max(coil.capacity, coil.transfer) : 20L * coil.transfer),
                        "Actual advertised capacity and transfer must match across all tagged hosts: " + id + " on " + block);
                test.assertTrue(ItemStack.matches(MachineUpgrades.removeAugment(tile, 0), coil.part), "Return one physical coil");
            }
        }
        test.setBlock(MACHINE, MekanismBlocks.BASIC_ENERGY_CUBE.get());
        TileEntityMekanism cube = test.getBlockEntity(MACHINE);
        test.assertTrue(MachineUpgrades.installComponent(cube, EnthalpyItems.REINFORCED_INTEGRAL_COMPONENT.toStack()) == InstallResult.INSTALLED
                        && MachineUpgrades.installAugment(cube, 0, EnthalpyItems.ENERGY_COIL_AUGMENT.toStack()) == InstallResult.INSTALLED
                        && MachineUpgrades.installAugment(cube, 1, EnthalpyItems.HIGH_FLUX_ENERGY_COIL_AUGMENT.toStack()) == InstallResult.AUGMENT_CONFLICT,
                "A second slot must not allow a second coil family member");
        test.succeed();
    }

    @GameTest(template = "phase2", batch = "energyCoils")
    public static void portableCoilsKeepChargeAndReturnTheOriginalPartThroughTheWorkbench(GameTestHelper test) {
        test.setBlock(MACHINE, WorkbenchBlocks.Variant.TINKER.block());
        WorkbenchTile bench = test.getBlockEntity(MACHINE);
        var player = InnovationEquipmentTest.player(test);
        player.setPos(Vec3.atBottomCenterOf(bench.getBlockPos().south()));
        try {
            var menu = new WorkbenchMenu(12, player.getInventory(), bench);
            player.containerMenu = menu;
            menu.clickMenuButton(player, WorkbenchMenu.MODE);
            var slots = bench.getInventorySlots(null);
            var equipment = slots.getFirst();
            var staging = slots.getLast();
            var named = EnthalpyItems.HIGH_FLUX_ENERGY_COIL_AUGMENT.toStack();
            named.set(DataComponents.CUSTOM_NAME, Component.literal("Measured coil"));
            for (var item : List.of(InnovationItems.DRILL, InnovationItems.SAW, InnovationItems.MAGNET)) {
                equipment.setStack(item.toStack());
                staging.setStack(named);
                test.assertTrue(bench.attachPart(player, 0) == InstallResult.COMPONENT_REQUIRED, "A powered item needs its component first");
                staging.setStack(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack());
                menu.clickMenuButton(player, WorkbenchMenu.INSTALL_COMPONENT);
                staging.setStack(named);
                menu.clickMenuButton(player, WorkbenchMenu.INSTALL_SOCKET);
                var stack = equipment.getStack();
                var cap = stack.getCapability(Capabilities.EnergyStorage.ITEM);
                test.assertTrue(staging.isEmpty() && ItemStack.matches(bench.installedPart(0), named)
                                && cap.getMaxEnergyStored() == 200_000 && cap.receiveEnergy(80_000, true) == 12_000 && cap.getEnergyStored() == 0,
                        "All three powered tools must share the real calibrated capacity and charge rate");
            }
            var magnet = equipment.getStack();
            var energy = magnet.getCapability(Capabilities.EnergyStorage.ITEM);
            for (int i = 0; i < 9; i++) {
                test.assertTrue(energy.receiveEnergy(12_000, false) == 12_000, "Powered capability must accept each measured dose");
            }
            equipment.setStack(InnovationEquipmentTest.reload(test, magnet));
            magnet = equipment.getStack();
            energy = magnet.getCapability(Capabilities.EnergyStorage.ITEM);
            menu.clickMenuButton(player, WorkbenchMenu.REMOVE_SOCKET);
            test.assertTrue(staging.isEmpty() && ItemStack.matches(bench.installedPart(0), named) && energy.getEnergyStored() == 108_000,
                    "A real menu cannot remove a coil above the hardened capacity, even after serialization");
            InnovationEquipmentTest.spend(magnet, 8_000);
            menu.clickMenuButton(player, WorkbenchMenu.REMOVE_SOCKET);
            test.assertTrue(ItemStack.matches(staging.getStack(), named) && bench.installedPart(0).isEmpty()
                            && energy.getMaxEnergyStored() == 100_000 && energy.getEnergyStored() == 100_000,
                    "Recovery must give back the exact physical component without losing any charge");
            test.succeed();
        } finally {
            player.closeContainer();
            test.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "phase2", batch = "energyCoils", timeoutTicks = 25)
    public static void aTransferCoilMakesTheChargeBenchPayTheActualHigherRate(GameTestHelper test) {
        test.setBlock(MACHINE, WorkbenchBlocks.Variant.CHARGER.block());
        WorkbenchTile bench = test.getBlockEntity(MACHINE);
        test.assertTrue(MachineUpgrades.installComponent(bench, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack()) == InstallResult.INSTALLED
                        && MachineUpgrades.installAugment(bench, 0, EnthalpyItems.HIGH_FLUX_ENERGY_COIL_AUGMENT.toStack()) == InstallResult.INSTALLED,
                "The powered charge bench must use the high-flow coil from game data");
        var slots = bench.getInventorySlots(null);
        slots.get(0).setStack(InnovationItems.DRILL.toStack());
        slots.get(1).setStack(InnovationItems.SAW.toStack());
        bench.energy().setEnergy(7_200);
        test.runAfterDelay(1, () -> {
            test.assertTrue(bench.energy().getEnergy() == 0
                            && slots.get(0).getStack().getCapability(Capabilities.EnergyStorage.ITEM).getEnergyStored() == 1_440
                            && slots.get(1).getStack().getCapability(Capabilities.EnergyStorage.ITEM).getEnergyStored() == 1_440,
                    "Two slots must each transfer and pay 3600 J in one tick through the real capability");
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "energyCoils", timeoutTicks = 62)
    public static void theNativeCubeRetainsReserveThroughUpgradeAndDismantlingThenExportsThroughMekCable(GameTestHelper test) {
        test.setBlock(MACHINE, MekanismBlocks.BASIC_ENERGY_CUBE.get());
        TileEntityEnergyCube basic = test.getBlockEntity(MACHINE);
        var level = test.getLevel();
        var pos = basic.getBlockPos();
        test.assertTrue(MachineUpgrades.installComponent(basic, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack()) == InstallResult.INSTALLED
                        && MachineUpgrades.installAugment(basic, 0, EnthalpyItems.STABILIZED_ENERGY_COIL_AUGMENT.toStack()) == InstallResult.INSTALLED,
                "Fit the original MEK storage cube");
        basic.getEnergyContainer().setEnergy(30_000_000);
        var player = InnovationEquipmentTest.player(test);
        try {
            player.setPos(Vec3.atBottomCenterOf(pos.south()));
            var installer = MekanismItems.ADVANCED_TIER_INSTALLER.asStack();
            player.setItemInHand(InteractionHand.MAIN_HAND, installer);
            test.assertTrue(installer.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false))).consumesAction(), "Use the actual tier installer");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        var upgraded = (TileEntityEnergyCube) level.getBlockEntity(pos);
        test.assertTrue(level.getBlockState(pos).is(MekanismBlocks.ADVANCED_ENERGY_CUBE.get())
                        && upgraded.getEnergyContainer().getEnergy() == 30_000_000 && upgraded.getEnergyContainer().getMaxEnergy() == 144_000_000,
                "Tier upgrade must preserve charge beyond the destination's base capacity");
        var cube = (TileEntityEnergyCube) Dismantling.dismantleAndPlace(test, upgraded);
        var energy = cube.getEnergyContainer();
        test.assertTrue(energy.getEnergy() == 30_000_000 && energy.getMaxEnergy() == 144_000_000
                        && energy.extract(Long.MAX_VALUE, Action.SIMULATE, AutomationType.INTERNAL) == 144_000,
                "Carrying must restore the full reserve, and simulated battery output reads the new rate without debiting it");
        var targetPos = pos.east(2);
        level.setBlockAndUpdate(targetPos, MekanismBlocks.ULTIMATE_ENERGY_CUBE.get().defaultBlockState());
        var target = (TileEntityEnergyCube) level.getBlockEntity(targetPos);
        var outputSide = RelativeSide.fromDirections(cube.getDirection(), Direction.EAST);
        cube.getConfig().getConfig(TransmissionType.ENERGY).setDataType(DataType.OUTPUT, outputSide);
        cube.getConfig().getConfig(TransmissionType.ENERGY).setEjecting(true);
        var targetSides = target.getConfig().getConfig(TransmissionType.ENERGY);
        for (var side : RelativeSide.values()) {
            targetSides.setDataType(DataType.INPUT, side);
        }
        level.setBlockAndUpdate(pos.east(), MekanismBlocks.ULTIMATE_UNIVERSAL_CABLE.get().defaultBlockState());
        test.runAfterDelay(10, () -> {
            long initial = energy.getEnergy();
            test.runAfterDelay(8, () -> {
                long after = energy.getEnergy();
                long received = target.getEnergyContainer().getEnergy();
                test.assertTrue(initial - after == 1_152_000 && Math.abs(30_000_000 - after - received) <= 144_000,
                        "The real MEK cable must export at 144,000 J/t while conserving buffered energy, got " + (initial - after));
                test.assertTrue(MachineUpgrades.removeAugment(cube, 0).is(EnthalpyItems.STABILIZED_ENERGY_COIL_AUGMENT.get())
                                && energy.getMaxEnergy() == 24_000_000 && energy.getNeeded() == 0 && energy.getEnergy() == after,
                        "Removing the coil must preserve the remaining overflow and prevent further charging");
                test.runAfterDelay(5, () -> {
                    test.assertTrue(after - energy.getEnergy() == 120_000, "The native line must drain overflow at the normal upgraded cube rate");
                    test.succeed();
                });
            });
        });
    }

    private record Coil(ItemStack part, int capacity, int transfer) {
    }
}
