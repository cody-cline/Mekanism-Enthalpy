package dev.mekenthalpy.tests;

import dev.mekenthalpy.item.AugmentableEquipment;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.item.innovation.InnovationItems;
import dev.mekenthalpy.machine.WorkbenchBlocks;
import dev.mekenthalpy.machine.WorkbenchTile;
import dev.mekenthalpy.menu.WorkbenchMenu;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import dev.mekenthalpy.upgrade.MachineUpgrades.InstallResult;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class PortableAugmentTest {
    @GameTest(template = "phase2", batch = "portableAugments")
    public static void theWorkbenchFitsAndSafelyRemovesPortableEnergyCapacity(GameTestHelper test) {
        var level = test.getLevel();
        var position = new BlockPos(0, 1, 0);
        test.setBlock(position, WorkbenchBlocks.Variant.TINKER.block());
        WorkbenchTile bench = test.getBlockEntity(position);
        var player = InnovationEquipmentTest.player(test);
        player.setPos(Vec3.atBottomCenterOf(bench.getBlockPos().south()));
        var menu = new WorkbenchMenu(1, player.getInventory(), bench);
        player.containerMenu = menu;
        try {
            test.assertTrue(menu.clickMenuButton(player, WorkbenchMenu.MODE), "The normal menu must enter assembly mode");
            var equipment = bench.getInventorySlots(null).getFirst();
            var staging = bench.getInventorySlots(null).getLast();
            equipment.setStack(InnovationItems.DRILL.toStack());
            staging.setStack(EnthalpyItems.ENERGY_COIL_AUGMENT.toStack());
            test.assertTrue(bench.attachPart(player, 0) == InstallResult.COMPONENT_REQUIRED, "The existing component prerequisite applies to a drill");
            staging.setStack(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack());
            menu.clickMenuButton(player, WorkbenchMenu.INSTALL_COMPONENT);
            staging.setStack(EnthalpyItems.ENERGY_COIL_AUGMENT.toStack());
            menu.clickMenuButton(player, WorkbenchMenu.INSTALL_SOCKET);
            var drill = equipment.getStack();
            test.assertTrue(staging.isEmpty() && drill.getCapability(Capabilities.EnergyStorage.ITEM).getMaxEnergyStored() == 400_000,
                    "The normal drill capability must use the additional stored space");
            InnovationEquipmentTest.fill(drill, 170_000);
            equipment.setStack(InnovationEquipmentTest.reload(test, drill));
            drill = equipment.getStack();
            menu.clickMenuButton(player, WorkbenchMenu.REMOVE_SOCKET);
            test.assertTrue(staging.isEmpty() && InnovationEquipmentTest.energy(drill) == 170_000 && !bench.installedPart(0).isEmpty(),
                    "Readback must keep all stored charge and refuse a destructive downgrade");
            InnovationEquipmentTest.spend(drill, 70_000);
            menu.clickMenuButton(player, WorkbenchMenu.REMOVE_SOCKET);
            drill = equipment.getStack();
            test.assertTrue(staging.getStack().is(EnthalpyItems.ENERGY_COIL_AUGMENT.get())
                            && drill.getCapability(Capabilities.EnergyStorage.ITEM).getMaxEnergyStored() == 100_000
                            && InnovationEquipmentTest.energy(drill) == 100_000, "Recover the physical part and leave all legal charge in the tool");
            test.succeed();
        } finally {
            player.closeContainer();
            level.getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "phase2", batch = "portableAugments", timeoutTicks = 28)
    public static void radialEnhancementExtendsPhysicalDrillSawAndMagnetBehavior(GameTestHelper test) {
        var level = test.getLevel();
        var player = InnovationEquipmentTest.player(test);
        var center = test.absolutePos(new BlockPos(1, 1, 1)).above(130);
        var radial = EnthalpyItems.RADIAL_ENHANCEMENT_AUGMENT;
        var drill = equip(test, InnovationItems.DRILL.toStack(), radial.toStack());
        InnovationEquipmentTest.fill(drill, 600);
        InnovationEquipmentTest.activate(player, drill);
        player.setPos(center.getX() + 0.5, center.getY(), center.getZ() - 2);
        player.setYRot(0F);
        player.setXRot(0F);
        for (int offset : new int[] {0, 1, 4, 5}) {
            level.setBlockAndUpdate(center.east(offset), Blocks.STONE.defaultBlockState());
        }
        test.assertTrue(player.gameMode.destroyBlock(center) && level.getBlockState(center.east(4)).isAir()
                        && level.getBlockState(center.east(5)).is(Blocks.STONE) && InnovationEquipmentTest.energy(drill) == 0,
                "A real drill cut must extend past the hardened range and pay for all three blocks");

        var saw = equip(test, InnovationItems.SAW.toStack(), radial.toStack());
        InnovationEquipmentTest.fill(saw, 6_800);
        InnovationEquipmentTest.activate(player, saw);
        var tree = center.south(3);
        for (int i = 0; i < 34; i++) {
            level.setBlockAndUpdate(tree.above(i), Blocks.OAK_LOG.defaultBlockState());
        }
        test.assertTrue(player.gameMode.destroyBlock(tree) && level.getBlockState(tree.above(33)).isAir()
                        && InnovationEquipmentTest.energy(saw) == 0, "An augmented saw must cut a connected 34th log and pay every cut");

        var magnet = equip(test, InnovationItems.MAGNET.toStack(), radial.toStack());
        InnovationEquipmentTest.fill(magnet, 25);
        var place = Vec3.atCenterOf(center.above(3));
        player.setPos(place);
        test.runAfterDelay(5 - level.getGameTime() % 5, () -> {
            try {
                InnovationEquipmentTest.activate(player, magnet);
                var near = new ItemEntity(level, place.x + 6.25, place.y, place.z, new ItemStack(Items.IRON_INGOT));
                var far = new ItemEntity(level, place.x + 7.5, place.y, place.z, new ItemStack(Items.GOLD_INGOT));
                near.setDeltaMovement(Vec3.ZERO);
                far.setDeltaMovement(Vec3.ZERO);
                level.addFreshEntity(near);
                level.addFreshEntity(far);
                InnovationItems.MAGNET.get().inventoryTick(magnet, level, player, 0, true);
                test.assertTrue(near.getDeltaMovement().x < 0 && far.getDeltaMovement().equals(Vec3.ZERO)
                                && InnovationEquipmentTest.energy(magnet) == 0,
                        "The in-world magnet must extend pickup reach for exactly one paid attraction");
                test.succeed();
            } finally {
                level.getServer().getPlayerList().remove(player);
            }
        });
    }

    private static ItemStack equip(GameTestHelper test, ItemStack gear, ItemStack part) {
        ((AugmentableEquipment) gear.getItem()).setHardened(gear, true);
        test.assertTrue(MachineUpgrades.installEquipmentAugment(test.getLevel(), gear, 0, part) == InstallResult.INSTALLED
                        && part.isEmpty(), "Install the actual data-backed portable augment");
        return gear;
    }
}
