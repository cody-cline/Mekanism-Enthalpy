package dev.mekenthalpy.tests;

import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.item.innovation.InnovationItems;
import dev.mekenthalpy.machine.WorkbenchBlocks;
import dev.mekenthalpy.machine.WorkbenchTile;
import dev.mekenthalpy.menu.WorkbenchMenu;
import dev.mekenthalpy.miner.ProspectorItem;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class WorkbenchInteractionTest {
    @GameTest(template = "phase2", batch = "toolWorkbench")
    public static void directSocketsAndShiftClickConserveParts(GameTestHelper test) {
        var at = new BlockPos(2, 1, 2);
        test.setBlock(at, WorkbenchBlocks.Variant.TINKER.block());
        WorkbenchTile bench = test.getBlockEntity(at);
        var player = InnovationEquipmentTest.player(test);
        var menu = new WorkbenchMenu(4, player.getInventory(), bench);
        player.containerMenu = menu;
        player.setPos(Vec3.atBottomCenterOf(bench.getBlockPos().south()));
        try {
            var input = bench.getInventorySlots(null).getFirst();
            input.setStack(new ItemStack(Items.STONE));
            menu.setCarried(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack());
            test.assertTrue(!menu.socketVisible(-1) && menu.socketCount() == 0
                    && !menu.clickMenuButton(player, WorkbenchMenu.SOCKET_CLICK)
                    && menu.getCarried().getCount() == 1, "Stone must not offer any upgrade slot");
            input.setStack(new ItemStack(BuiltInRegistries.BLOCK.get(ResourceLocation.parse("mekanism:ultimate_smelting_factory"))));
            test.assertTrue(menu.socketVisible(-1) && menu.socketCount() == 0, "A bare factory only accepts the integral");
            menu.setCarried(EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT.toStack());
            test.assertTrue(menu.clickMenuButton(player, WorkbenchMenu.SOCKET_CLICK) && menu.getCarried().isEmpty()
                    && menu.socketCount() == 6 && menu.socketVisible(4) && !menu.socketVisible(5)
                    && menu.socketVisible(MachineUpgrades.EJECTION_SOCKET), "Five regular slots plus a sparse ejection socket");
            menu.setCarried(EnthalpyItems.BULK_EJECTION_AUGMENT.toStack());
            int eject = WorkbenchMenu.SOCKET_CLICK + 1 + MachineUpgrades.EJECTION_SOCKET;
            test.assertTrue(menu.clickMenuButton(player, eject) && menu.getCarried().isEmpty()
                    && !bench.installedPart(MachineUpgrades.EJECTION_SOCKET).isEmpty(), "Compressed display retains ejection index");
            test.assertTrue(menu.clickMenuButton(player, WorkbenchMenu.SOCKET_CLICK)
                    && menu.getCarried().is(EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT.get())
                    && menu.socketCount() == 1 && menu.socketVisible(MachineUpgrades.EJECTION_SOCKET),
                    "Removing a component must keep a recovery path for an occupied socket");
            menu.setCarried(ItemStack.EMPTY);
            test.assertTrue(menu.clickMenuButton(player, eject) && menu.getCarried().is(EnthalpyItems.BULK_EJECTION_AUGMENT.get())
                    && menu.socketCount() == 0, "Return the original ejector exactly once");
            input.setStack(EnthalpyItems.VEIN_PROSPECTOR.toStack());
            test.assertTrue(menu.socketVisible(-1) && menu.socketCount() == 0, "Prospector only has the integral slot");
            test.assertTrue(ProspectorItem.diameter(bench.workpiece()) == 3, "Base 3 by 3");
            var part = EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack(2);
            part.set(DataComponents.CUSTOM_NAME, Component.literal("Custom"));
            menu.setCarried(part);
            int integral = WorkbenchMenu.SOCKET_CLICK;
            test.assertTrue(menu.clickMenuButton(player, integral) && menu.getCarried().getCount() == 1
                    && ProspectorItem.diameter(bench.workpiece()) == 5 && bench.stagedPart().isEmpty(), "Install one from cursor");
            player.getInventory().add(menu.getCarried());
            menu.setCarried(ItemStack.EMPTY);
            player.getInventory().setItem(9, EnthalpyItems.RESONANT_INTEGRAL_COMPONENT.toStack());
            int slot = menu.slots.stream().filter(s -> s.container == player.getInventory() && s.getContainerSlot() == 9).findFirst().orElseThrow().index;
            menu.quickMoveStack(player, slot);
            test.assertTrue(ProspectorItem.diameter(bench.workpiece()) == 7
                    && player.getInventory().countItem(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.get()) == 2
                    && player.getInventory().countItem(EnthalpyItems.RESONANT_INTEGRAL_COMPONENT.get()) == 0, "Swap and return previous");
            test.assertTrue(ProspectorItem.diameter(InnovationEquipmentTest.reload(test, bench.workpiece())) == 7, "Scanner range NBT");
            test.assertTrue(!menu.clickMenuButton(player, integral + 1), "No phantom augment slot on the scanner");
            menu.clickMenuButton(player, integral);
            test.assertTrue(menu.getCarried().is(EnthalpyItems.RESONANT_INTEGRAL_COMPONENT.get())
                    && ProspectorItem.diameter(bench.workpiece()) == 3, "Remove to cursor");
            menu.setCarried(new ItemStack(Items.DIRT, 4));
            menu.clickMenuButton(player, integral);
            test.assertTrue(menu.getCarried().getCount() == 4 && bench.installedPart(-1).isEmpty(), "Reject invalid input");
            input.setStack(InnovationItems.DRILL.toStack());
            menu.setCarried(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack());
            menu.clickMenuButton(player, integral);
            var incoming = EnthalpyItems.ENERGY_COIL_AUGMENT.toStack(2);
            player.getInventory().setItem(9, incoming);
            menu.quickMoveStack(player, slot);
            test.assertTrue(bench.installedPart(0).is(EnthalpyItems.ENERGY_COIL_AUGMENT.get()) && incoming.getCount() == 1,
                    "Automatic socket choice consumes only one augment");
            menu.clickMenuButton(player, integral + 1);
            test.assertTrue(bench.installedPart(0).isEmpty() && menu.getCarried().is(EnthalpyItems.ENERGY_COIL_AUGMENT.get()),
                    "Remove augment with a single click");
            player.containerMenu = player.inventoryMenu;
            test.assertTrue(!menu.clickMenuButton(player, integral + 1) && bench.installedPart(0).isEmpty(), "Refuse stale clicks");
            test.succeed();
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
    }
}
