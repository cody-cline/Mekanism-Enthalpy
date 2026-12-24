package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.item.filter.IngressFilterItem;
import dev.mekenthalpy.menu.MachineAugmentControl;
import dev.mekenthalpy.upgrade.MachineUpgrades;

import java.util.List;

import mekanism.api.Upgrade;
import mekanism.api.security.SecurityMode;
import mekanism.common.content.blocktype.FactoryType;
import mekanism.common.inventory.container.SelectedWindowData;
import mekanism.common.inventory.container.tile.MekanismTileContainer;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tier.FactoryTier;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.factory.TileEntityFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpyboostqa")
@PrefixGameTestTemplate(false)
public final class NativePartInputTest {
    private static final BlockPos POS = new BlockPos(1, 1, 1);
    private static final SelectedWindowData UPGRADE = new SelectedWindowData(SelectedWindowData.WindowType.UPGRADE);

    @GameTest(template = "phase2", batch = "nativePartInput")
    public static void nativeInputAndInventoryShortcutsEquipRealPartsAndRespectSocketLimits(GameTestHelper test) {
        var player = InnovationEquipmentTest.player(test);
        try {
            test.setBlock(POS, MekanismBlocks.getFactory(FactoryTier.ELITE, FactoryType.INFUSING).get());
            TileEntityFactory<?> factory = test.getBlockEntity(POS);
            var menu = open(test, player, factory);
            var inventory = playerSlot(menu, player, 9);
            // The output is never an installation input, including while the native window is selected.
            menu.setSelectedWindow(player.getUUID(), UPGRADE);
            int lanes = MachineUpgrades.lanes(factory);
            var part = EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT.toStack(lanes + 1);
            part.set(DataComponents.CUSTOM_NAME, Component.literal("Native port QA"));
            menu.setCarried(part.copy());
            menu.clicked(menu.getUpgradeOutputSlot().index, 0, ClickType.PICKUP, player);
            test.assertTrue(ItemStack.matches(menu.getCarried(), part) && MachineUpgrades.component(factory).isEmpty(), "Keep the part on the cursor over the native output");
            menu.setCarried(MekanismItems.ENERGY_UPGRADE.asStack());
            menu.clicked(menu.getUpgradeSlot().index, 0, ClickType.PICKUP, player);
            test.assertTrue(menu.getCarried().isEmpty() && menu.getUpgradeSlot().getItem().is(MekanismItems.ENERGY_UPGRADE.get()), "Native energy upgrade is staged in its original socket");

            menu.setCarried(part.copy());
            menu.clicked(menu.getUpgradeSlot().index, 1, ClickType.PICKUP, player);
            test.assertTrue(ItemStack.matches(menu.getCarried(), part.copyWithCount(1))
                    && ItemStack.matches(MachineUpgrades.component(factory), part.copyWithCount(lanes))
                    && menu.getUpgradeSlot().getItem().is(MekanismItems.ENERGY_UPGRADE.get()), "Install one named integral per lane without touching the staged native item");
            menu.clicked(menu.getUpgradeSlot().index, 0, ClickType.PICKUP, player);
            test.assertTrue(ItemStack.matches(menu.getCarried(), part.copyWithCount(1)), "An occupied integral must not consume the other item");
            menu.setCarried(ItemStack.EMPTY);
            for (int tick = 0; tick < 25; tick++) AddonPowerTest.tick(test, factory);
            test.assertTrue(factory.getComponent().getUpgrades(Upgrade.ENERGY) == 1 && menu.getUpgradeSlot().getItem().isEmpty(), "Stock MEK installation still completes");
            menu.setSelectedWindow(player.getUUID(), null);

            inventory.set(EnthalpyItems.MACHINE_SPEED_AUGMENT.toStack(3 * lanes + 2));
            for (int i = 0; i < 3; i++) {
                menu.clicked(inventory.index, 0, ClickType.QUICK_MOVE, player);
                test.assertTrue(inventory.getItem().getCount() == (2 - i) * lanes + 2
                        && ItemStack.matches(MachineUpgrades.speedAmplifier(factory, i), EnthalpyItems.MACHINE_SPEED_AUGMENT.toStack(lanes)), "Each shift-click fills one speed slot with an amplifier per lane");
            }
            menu.clicked(inventory.index, 0, ClickType.QUICK_MOVE, player);
            test.assertTrue(inventory.getItem().getCount() == 2 && MachineUpgrades.augment(factory, 0).isEmpty(), "The amplifiers left over must remain in the player's inventory");
            menu.setSelectedWindow(player.getUUID(), SelectedWindowData.UNSPECIFIED);
            MachineAugmentControl.handle(player, new MachineAugmentControl.PartClick(menu.containerId, MachineAugmentControl.SPEED_PART + 1, false));
            test.assertTrue(ItemStack.matches(menu.getCarried(), EnthalpyItems.MACHINE_SPEED_AUGMENT.toStack(lanes))
                    && MachineUpgrades.speedAmplifier(factory, 1).isEmpty(), "Empty one speed slot from the dedicated window");
            menu.setCarried(ItemStack.EMPTY);
            inventory.set(EnthalpyItems.TWINITE_FLUX_LINKAGE_AMPLIFIER.toStack(lanes + 1));
            menu.clicked(inventory.index, 0, ClickType.QUICK_MOVE, player);
            test.assertTrue(inventory.getItem().getCount() == 1 && MachineUpgrades.speedAmplifier(factory, 1).is(EnthalpyItems.TWINITE_FLUX_LINKAGE_AMPLIFIER.get())
                    && MachineUpgrades.speedAmplifier(factory, 2).is(EnthalpyItems.MACHINE_SPEED_AUGMENT.get()), "Reuse the hole without moving existing amplifiers");
            var saved = factory.saveWithFullMetadata(test.getLevel().registryAccess());
            player.closeContainer();
            var restored = (TileEntityFactory<?>) net.minecraft.world.level.block.entity.BlockEntity.loadStatic(factory.getBlockPos(), factory.getBlockState(), saved, test.getLevel().registryAccess());
            test.getLevel().setBlockEntity(restored);
            test.assertTrue(ItemStack.matches(MachineUpgrades.component(restored), part.copyWithCount(lanes))
                    && restored.getComponent().getUpgrades(Upgrade.ENERGY) == 1 && MachineUpgrades.speedAmplifier(restored, 1).is(EnthalpyItems.TWINITE_FLUX_LINKAGE_AMPLIFIER.get()), "Read back named integral, speed slot arrangement and native upgrade");
            LogUtils.getLogger().info("MKE_NATIVE_INPUT_RULES_OK pending_native_energy=1 filled_speed_slots=4 rest_retained=true named_integral_read=true");
            test.succeed();
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "phase2", batch = "nativePartSecurity")
    public static void nativePartShortcutsRejectLockedWrongAndPrivateInputsWithoutTakingAStack(GameTestHelper test) {
        var owner = InnovationEquipmentTest.player(test);
        var guest = InnovationEquipmentTest.player(test);
        try {
            test.setBlock(POS, MekanismBlocks.CRUSHER.get());
            TileEntityMekanism machine = test.getBlockEntity(POS);
            machine.setOwnerUUID(owner.getUUID());
            var ownerMenu = open(test, owner, machine);
            var guestMenu = open(test, guest, machine);
            var input = playerSlot(ownerMenu, owner, 9);
            input.set(EnthalpyItems.ENERGY_COIL_AUGMENT.toStack(2));
            ownerMenu.clicked(input.index, 0, ClickType.QUICK_MOVE, owner);
            test.assertTrue(input.getItem().getCount() == 2 && MachineUpgrades.augment(machine, 0).isEmpty(), "No integral means no charge to the source slot");

            // Physical pickup and drop use the native menu, not a test-only installation entry point.
            ownerMenu.setSelectedWindow(owner.getUUID(), UPGRADE);
            for (var component : List.of(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT, EnthalpyItems.REINFORCED_INTEGRAL_COMPONENT,
                    EnthalpyItems.RESONANT_INTEGRAL_COMPONENT, EnthalpyItems.DRAGONSTEEL_INTEGRAL_COMPONENT, EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT)) {
                ownerMenu.setCarried(component.toStack());
                ownerMenu.clicked(ownerMenu.getUpgradeSlot().index, 0, ClickType.PICKUP, owner);
                test.assertTrue(ownerMenu.getCarried().isEmpty() && MachineUpgrades.component(machine).is(component.get()), "The native upgrade input accepts every registered integral tier");
                MachineAugmentControl.handle(owner, new MachineAugmentControl.PartClick(ownerMenu.containerId, 0, false));
                test.assertTrue(ownerMenu.getCarried().is(component.get()), "Recover the same tier");
                ownerMenu.setCarried(ItemStack.EMPTY);
            }
            input.set(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack());
            ownerMenu.clicked(input.index, 0, ClickType.QUICK_MOVE, owner);
            input.set(EnthalpyItems.FACTORY_ENERGY_CAPACITY_AUGMENT.toStack(2));
            ownerMenu.clicked(input.index, 0, ClickType.QUICK_MOVE, owner);
            test.assertTrue(input.getItem().getCount() == 2 && MachineUpgrades.augment(machine, 0).isEmpty(), "A single crusher cannot consume a factory-only augment");
            machine.getSecurity().setMode(SecurityMode.PRIVATE);
            var visitor = playerSlot(guestMenu, guest, 9);
            visitor.set(EnthalpyItems.ENERGY_COIL_AUGMENT.toStack(2));
            guestMenu.clicked(visitor.index, 0, ClickType.QUICK_MOVE, guest);
            test.assertTrue(visitor.getItem().getCount() == 2 && MachineUpgrades.augment(machine, 0).isEmpty(), "Revoked access keeps both the machine and the player's stack untouched");
            var from = playerSlot(ownerMenu, owner, 10);
            from.set(EnthalpyItems.ENERGY_COIL_AUGMENT.toStack(2));
            ownerMenu.clicked(from.index, 0, ClickType.QUICK_MOVE, owner);
            input.set(IngressFilterItem.ITEM.toStack());
            ownerMenu.clicked(input.index, 0, ClickType.QUICK_MOVE, owner);
            test.assertTrue(from.getItem().getCount() == 1 && input.getItem().getCount() == 1 && MachineUpgrades.augment(machine, 0).is(EnthalpyItems.ENERGY_COIL_AUGMENT.get())
                    && MachineUpgrades.augment(machine, 1).isEmpty(), "The owner can fill exactly the single unlocked socket");
            LogUtils.getLogger().info("MKE_NATIVE_INPUT_SECURITY_OK five_component_tiers=true locked_full_wrong_private_retain_items=true");
            test.succeed();
        } finally {
            test.getLevel().getServer().getPlayerList().remove(guest);
            test.getLevel().getServer().getPlayerList().remove(owner);
        }
    }

    @GameTest(template = "phase2", batch = "nativeIntegralMatrix")
    public static void allFiveTiersPassThroughEveryStockProcessingMenu(GameTestHelper test) {
        var player = InnovationEquipmentTest.player(test);
        try {
            int singles = 0;
            int factories = 0;
            for (var family : FactoryType.values()) {
                if (!family.getBaseBlock().getId().getNamespace().equals("mekanism")) continue;
                test.setBlock(POS, family.getBaseBlock().get());
                verifyTiers(test, player, test.getBlockEntity(POS), false);
                singles++;
                for (var tier : List.of(FactoryTier.BASIC, FactoryTier.ADVANCED, FactoryTier.ELITE, FactoryTier.ULTIMATE)) {
                    test.setBlock(POS, MekanismBlocks.getFactory(tier, family).get());
                    verifyTiers(test, player, test.getBlockEntity(POS), true);
                    factories++;
                }
            }
            test.assertTrue(singles == 9 && factories == 36, "Check the complete Mekanism processing catalog");
            LogUtils.getLogger().info("MKE_NATIVE_INPUT_MATRIX_OK {} singles, {} factories, five integral tiers on each, native input and bag operations with exact stack counts", singles, factories);
            test.succeed();
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    private static void verifyTiers(GameTestHelper test, ServerPlayer player, TileEntityMekanism tile, boolean factory) {
        var menu = open(test, player, tile);
        var source = playerSlot(menu, player, 9);
        int lanes = MachineUpgrades.lanes(tile);
        for (var component : List.of(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT, EnthalpyItems.REINFORCED_INTEGRAL_COMPONENT,
                EnthalpyItems.RESONANT_INTEGRAL_COMPONENT, EnthalpyItems.DRAGONSTEEL_INTEGRAL_COMPONENT, EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT)) {
            menu.setSelectedWindow(player.getUUID(), UPGRADE);
            menu.setCarried(component.toStack(lanes + 1));
            menu.clicked(menu.getUpgradeSlot().index, 0, ClickType.PICKUP, player);
            test.assertTrue(ItemStack.matches(menu.getCarried(), component.toStack()) && MachineUpgrades.component(tile).is(component.get()),
                    "Install one integral per lane through the visible native input on " + tile.getBlockState());
            menu.setCarried(ItemStack.EMPTY);
            boolean canExpandFactory = factory && component != EnthalpyItems.HARDENED_INTEGRAL_COMPONENT;
            if (factory && !canExpandFactory) {
                source.set(EnthalpyItems.FACTORY_ENERGY_CAPACITY_AUGMENT.toStack(3));
                menu.clicked(source.index, 0, ClickType.QUICK_MOVE, player);
                test.assertTrue(source.getItem().getCount() == 3 && MachineUpgrades.augment(tile, 0).isEmpty(), "The factory capacitor requires reinforced or higher");
            }
            var augment = canExpandFactory ? EnthalpyItems.FACTORY_ENERGY_CAPACITY_AUGMENT : EnthalpyItems.ENERGY_COIL_AUGMENT;
            source.set(augment.toStack(3));
            menu.clicked(source.index, 0, ClickType.QUICK_MOVE, player);
            test.assertTrue(ItemStack.matches(source.getItem(), augment.toStack(2)) && MachineUpgrades.augment(tile, 0).is(augment.get()),
                    "One appropriate augment reaches the first socket on " + tile.getBlockState());
            menu.setSelectedWindow(player.getUUID(), SelectedWindowData.UNSPECIFIED);
            MachineAugmentControl.handle(player, new MachineAugmentControl.PartClick(menu.containerId, 1, false));
            test.assertTrue(ItemStack.matches(menu.getCarried(), augment.toStack()), "The original augment is returned exactly once");
            menu.setCarried(ItemStack.EMPTY);
            MachineAugmentControl.handle(player, new MachineAugmentControl.PartClick(menu.containerId, 0, false));
            test.assertTrue(ItemStack.matches(menu.getCarried(), component.toStack(lanes)) && MachineUpgrades.component(tile).isEmpty(), "Recover the original integrals");
            menu.setCarried(ItemStack.EMPTY);
        }
        player.closeContainer();
    }

    private static MekanismTileContainer<?> open(GameTestHelper test, ServerPlayer player, TileEntityMekanism machine) {
        player.setPos(Vec3.atBottomCenterOf(machine.getBlockPos().south()));
        test.assertTrue(machine.openGui(player).consumesAction() && player.containerMenu instanceof MekanismTileContainer<?>, "Use the original MEK menu");
        return (MekanismTileContainer<?>) player.containerMenu;
    }

    private static Slot playerSlot(MekanismTileContainer<?> menu, ServerPlayer player, int index) {
        return menu.slots.stream().filter(slot -> slot.container == player.getInventory() && slot.getContainerSlot() == index).findFirst().orElseThrow();
    }
}
