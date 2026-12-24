package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.item.innovation.FieldEquipmentItem;
import dev.mekenthalpy.item.innovation.InnovationItems;
import dev.mekenthalpy.machine.WorkbenchBlocks;
import dev.mekenthalpy.machine.WorkbenchTile;
import dev.mekenthalpy.menu.WorkbenchMenu;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class FieldIntegralTest {
    private static final BlockPos BENCH = new BlockPos(1, 1, 1);

    @GameTest(template = "phase2", batch = "fieldIntegralTiers")
    public static void allThreeFieldToolsAcceptTheFiveProfilesAndReturnTheirPreviousParts(GameTestHelper test) {
        var player = InnovationEquipmentTest.player(test);
        try {
            var cases = List.of(InnovationItems.DRILL.toStack(), InnovationItems.SAW.toStack(), InnovationItems.MAGNET.toStack());
            var tiers = List.of(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack(), EnthalpyItems.REINFORCED_INTEGRAL_COMPONENT.toStack(),
                    EnthalpyItems.RESONANT_INTEGRAL_COMPONENT.toStack(), EnthalpyItems.DRAGONSTEEL_INTEGRAL_COMPONENT.toStack(),
                    EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT.toStack());
            for (int i = 0; i < tiers.size(); i++) {
                tiers.get(i).set(DataComponents.CUSTOM_NAME, Component.literal("Field integral " + (i + 1)));
            }

            for (var equipment : cases) {
                var item = (FieldEquipmentItem) equipment.getItem();
                InnovationEquipmentTest.fill(equipment, 1_000);
                for (int i = 0; i < tiers.size(); i++) {
                    var part = tiers.get(i);
                    fitInHands(test, player, equipment, part);
                    test.assertTrue(ItemStack.matches(item.integralPart(equipment), part)
                                    && (i == 0 || player.getInventory().contains(tiers.get(i - 1))),
                            "Each upgrade must retain the exact name and identity and return the previous component");
                    var energy = equipment.getCapability(Capabilities.EnergyStorage.ITEM);
                    test.assertTrue(energy.getMaxEnergyStored() == 50_000 * (i + 2) && energy.getEnergyStored() == 1_000
                                    && energy.receiveEnergy(20_000, true) == 1_000 * (i + 2) && energy.getEnergyStored() == 1_000,
                            "A held tool must apply the configured capacity and rate without writing on a probe");
                }
                var reloaded = InnovationEquipmentTest.reload(test, equipment);
                test.assertTrue(ItemStack.matches(equipment, reloaded), "The whole stack with the named profile must round trip");
                player.setItemInHand(InteractionHand.MAIN_HAND, reloaded);
                player.setItemInHand(InteractionHand.OFF_HAND, tiers.getFirst().copy());
                player.setShiftKeyDown(true);
                test.assertTrue(!item.use(test.getLevel(), player, InteractionHand.MAIN_HAND).getResult().consumesAction()
                                && ItemStack.matches(reloaded, equipment) && ItemStack.matches(player.getOffhandItem(), tiers.getFirst()),
                        "A lower tier must not consume the proposed part or mutate another setting on the tool");
            }
            LogUtils.getLogger().info("MKE_FIELD_INTEGRAL_QA: all 15 tier installations preserved inventory and original parts");
            test.succeed();
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "phase2", batch = "fieldIntegralTiers")
    public static void theWorkbenchMigratesLegacyEnergyAndRefusesLossWhenDetachingBothParts(GameTestHelper test) {
        test.setBlock(BENCH, WorkbenchBlocks.Variant.TINKER.block());
        WorkbenchTile bench = test.getBlockEntity(BENCH);
        var player = InnovationEquipmentTest.player(test);
        var menu = new WorkbenchMenu(1, player.getInventory(), bench);
        player.setPos(Vec3.atBottomCenterOf(bench.getBlockPos().south()));
        player.containerMenu = menu;
        try {
            test.assertTrue(menu.clickMenuButton(player, WorkbenchMenu.MODE), "Use the normal workbench assembly mode");
            var working = bench.getInventorySlots(null).getFirst();
            var staging = bench.getInventorySlots(null).getLast();
            var legacy = InnovationItems.DRILL.toStack();
            InnovationItems.DRILL.get().setHardened(legacy, true);
            InnovationEquipmentTest.fill(legacy, 90_000);
            working.setStack(InnovationEquipmentTest.reload(test, legacy));
            var named = EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT.toStack();
            named.set(DataComponents.CUSTOM_NAME, Component.literal("Original abyssal"));
            staging.setStack(named.copy());
            menu.clickMenuButton(player, WorkbenchMenu.INSTALL_COMPONENT);
            test.assertTrue(staging.isEmpty() && ItemStack.matches(bench.installedPart(-1), named)
                            && player.getInventory().contains(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack()),
                    "Exchange the saved legacy hardening for the real named component");

            staging.setStack(EnthalpyItems.HIGH_FLUX_ENERGY_COIL_AUGMENT.toStack());
            menu.clickMenuButton(player, WorkbenchMenu.INSTALL_SOCKET);
            var upgraded = working.getStack();
            var energy = upgraded.getCapability(Capabilities.EnergyStorage.ITEM);
            test.assertTrue(energy.getEnergyStored() == 90_000 && energy.getMaxEnergyStored() == 600_000
                            && energy.receiveEnergy(50_000, true) == 36_000,
                    "The high flux coil stacks with the new integral's energy capacity and transfer speed");
            var enchanted = upgraded.copy();
            enchanted.enchant(HoldingTest.enchantment(test), 4);
            test.assertTrue(enchanted.getCapability(Capabilities.EnergyStorage.ITEM).getMaxEnergyStored() == 1_800_000,
                    "Holding must triple the energy capacity already supplied by the integral and coil");
            InnovationEquipmentTest.fill(enchanted, 900_000);
            test.assertTrue(InnovationEquipmentTest.energy(InnovationEquipmentTest.reload(test, enchanted)) == 990_000,
                    "Energy above the unenchanted capacity must survive item serialization");
            InnovationEquipmentTest.fill(upgraded, 230_000);
            working.setStack(InnovationEquipmentTest.reload(test, upgraded));
            upgraded = working.getStack();
            energy = upgraded.getCapability(Capabilities.EnergyStorage.ITEM);
            menu.clickMenuButton(player, WorkbenchMenu.REMOVE_SOCKET);
            test.assertTrue(staging.isEmpty() && energy.getEnergyStored() == 320_000 && !bench.installedPart(0).isEmpty(),
                    "Withdrawing a coil cannot make 320000 FE overflow the remaining 300000 FE capacity");
            InnovationEquipmentTest.spend(upgraded, 20_000);
            menu.clickMenuButton(player, WorkbenchMenu.REMOVE_SOCKET);
            test.assertTrue(staging.getStack().is(EnthalpyItems.HIGH_FLUX_ENERGY_COIL_AUGMENT.get()) && energy.getMaxEnergyStored() == 300_000,
                    "Once the contents fit, return the coil and preserve the full remaining energy");
            staging.setEmpty();
            menu.clickMenuButton(player, WorkbenchMenu.REMOVE_COMPONENT);
            test.assertTrue(staging.isEmpty() && energy.getEnergyStored() == 300_000, "Removing the integral must also respect the base buffer");
            InnovationEquipmentTest.spend(upgraded, 250_000);
            menu.clickMenuButton(player, WorkbenchMenu.REMOVE_COMPONENT);
            test.assertTrue(ItemStack.matches(staging.getStack(), named) && energy.getEnergyStored() == 50_000 && energy.getMaxEnergyStored() == 50_000,
                    "Return the exact integral with all energy that fits the original portable device");
            test.succeed();
        } finally {
            player.closeContainer();
            test.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    private static void fitInHands(GameTestHelper test, ServerPlayer player, ItemStack device, ItemStack part) {
        player.setItemInHand(InteractionHand.MAIN_HAND, device);
        player.setItemInHand(InteractionHand.OFF_HAND, part.copy());
        player.setShiftKeyDown(true);
        test.assertTrue(device.getItem().use(test.getLevel(), player, InteractionHand.MAIN_HAND).getResult().consumesAction()
                        && player.getOffhandItem().isEmpty(), "Fit a real integral in hand and spend exactly the supplied component");
    }
}
