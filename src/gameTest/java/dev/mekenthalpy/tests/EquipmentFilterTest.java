package dev.mekenthalpy.tests;

import dev.mekenthalpy.item.filter.IngressFilter;
import dev.mekenthalpy.item.filter.IngressFilterItem;
import dev.mekenthalpy.item.innovation.InnovationItems;
import dev.mekenthalpy.item.innovation.PortableMagnetItem;
import dev.mekenthalpy.item.portable.PortableEquipment;
import dev.mekenthalpy.item.portable.SatchelMenu;
import dev.mekenthalpy.machine.WorkbenchBlocks;
import dev.mekenthalpy.machine.WorkbenchTile;
import dev.mekenthalpy.menu.IngressFilterMenu;
import dev.mekenthalpy.menu.WorkbenchMenu;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class EquipmentFilterTest {
    private static final BlockPos CENTER = new BlockPos(1, 1, 1);

    @GameTest(template = "phase2", batch = "equipmentItemFilters")
    public static void equippedItemFilterUsesItsExactPresetAndRestoresLegacyPickupRules(GameTestHelper test) {
        var level = test.getLevel();
        test.runAfterDelay(5 - level.getGameTime() % 5, () -> {
            var player = InnovationEquipmentTest.player(test);
            try {
                var center = test.absolutePos(CENTER);
                for (var at : BlockPos.betweenClosed(center.offset(-1, 0, -1), center.offset(1, 3, 1))) {
                    level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
                }
                player.setPos(Vec3.atBottomCenterOf(center.above()));
                var iron = new ItemStack(Items.IRON_INGOT);
                var gold = new ItemStack(Items.GOLD_INGOT, 3);
                gold.set(DataComponents.CUSTOM_NAME, Component.literal("Delivery"));
                var part = IngressFilterItem.ITEM.toStack();
                IngressFilterItem.write(part, IngressFilter.OPEN.withItem(14, gold).withFlags(IngressFilter.ALLOW | IngressFilter.EXACT));

                var magnet = InnovationItems.MAGNET.toStack();
                InnovationEquipmentTest.fill(magnet, 2 * PortableMagnetItem.COST);
                InnovationEquipmentTest.activate(player, magnet);
                player.setItemInHand(InteractionHand.OFF_HAND, iron);
                player.setShiftKeyDown(true);
                InnovationItems.MAGNET.get().use(level, player, InteractionHand.MAIN_HAND);
                player.setShiftKeyDown(false);
                player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                InnovationItems.MAGNET.get().setHardened(magnet, true);
                test.assertTrue(MachineUpgrades.installEquipmentAugment(level, magnet, 0, part.copy()) == MachineUpgrades.InstallResult.INSTALLED,
                        "The exact item part must be accepted by the portable augment rules");
                var restored = InnovationEquipmentTest.reload(test, magnet);
                player.setItemInHand(InteractionHand.MAIN_HAND, restored);
                var namedGold = drop(test, player.position().add(1.1, .5, 0), gold.copy());
                var plainGold = drop(test, player.position().add(0, .5, 1.1), new ItemStack(Items.GOLD_INGOT, 3));
                var legacyIron = drop(test, player.position().add(-1.1, .5, 0), iron.copy());
                InnovationItems.MAGNET.get().inventoryTick(restored, level, player, 0, true);
                test.assertTrue(namedGold.getDeltaMovement().x < 0 && plainGold.getDeltaMovement().equals(Vec3.ZERO)
                                && legacyIron.getDeltaMovement().equals(Vec3.ZERO) && InnovationEquipmentTest.energy(restored) == PortableMagnetItem.COST,
                        "Only the exact named stack may move and pay a single attraction cost");
                test.assertTrue(InnovationItems.MAGNET.get().removeAugment(restored), "The fitted item filter can be detached");
                InnovationItems.MAGNET.get().inventoryTick(restored, level, player, 0, true);
                test.assertTrue(legacyIron.getDeltaMovement().x > 0 && InnovationEquipmentTest.energy(restored) == 0,
                        "Removing the augment must restore the previous sample and charge only one pull");
                for (var entity : List.of(namedGold, plainGold, legacyIron)) {
                    entity.discard();
                }

                for (int slot = 0; slot < 36; slot++) {
                    player.getInventory().setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
                }
                var bag = PortableEquipment.SATCHEL.toStack();
                PortableEquipment.SATCHEL.get().setHardened(bag, true);
                player.setItemInHand(InteractionHand.MAIN_HAND, bag);
                player.setShiftKeyDown(true);
                PortableEquipment.SATCHEL.get().use(level, player, InteractionHand.MAIN_HAND);
                var legacy = (SatchelMenu) player.containerMenu;
                legacy.setCarried(iron);
                legacy.clicked(0, 0, ClickType.PICKUP, player);
                legacy.setCarried(ItemStack.EMPTY);
                test.assertTrue(legacy.clickMenuButton(player, SatchelMenu.TOGGLE_AUTO)
                                && legacy.clickMenuButton(player, SatchelMenu.TOGGLE_ALLOW), "Prepare the normal satchel pickup setting through its existing menu");
                player.closeContainer();
                player.setShiftKeyDown(false);
                test.assertTrue(MachineUpgrades.installEquipmentAugment(level, bag, 0, part.copy()) == MachineUpgrades.InstallResult.INSTALLED,
                        "A hardened satchel must also support the item filter");
                player.setShiftKeyDown(true);
                PortableEquipment.SATCHEL.get().use(level, player, InteractionHand.MAIN_HAND);
                var installedBag = (SatchelMenu) player.containerMenu;
                test.assertTrue(!installedBag.clickMenuButton(player, SatchelMenu.REMOVE_INTEGRAL)
                                && PortableEquipment.SATCHEL.get().isHardened(bag),
                        "The original satchel menu must keep the prerequisite integral component while the filter is fitted");
                player.closeContainer();
                player.setShiftKeyDown(false);
                var oldIron = drop(test, player.position(), iron.copyWithCount(2));
                var wantedGold = drop(test, player.position(), gold.copy());
                oldIron.playerTouch(player);
                wantedGold.playerTouch(player);
                test.assertTrue(wantedGold.isRemoved() && !oldIron.isRemoved() && inBag(bag, gold) == 3 && inBag(bag, iron) == 0,
                        "The auto-collector must honor the new exact sample and keep the old sample dormant");
                test.assertTrue(PortableEquipment.SATCHEL.get().removeAugment(bag), "The satchel must return to its built-in settings when detached");
                oldIron.playerTouch(player);
                test.assertTrue(oldIron.isRemoved() && inBag(bag, iron) == 2 && inBag(bag, gold) == 3,
                        "The legacy sample must become active without changing items already in the bag");
                test.succeed();
            } finally {
                player.closeContainer();
                level.getServer().getPlayerList().remove(player);
            }
        });
    }

    @GameTest(template = "phase2", batch = "equipmentWorkbenchFilters")
    public static void workbenchEditsAnInstalledMagnetFilterWithoutRemovingIt(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(CENTER);
        test.setBlock(CENTER, WorkbenchBlocks.Variant.TINKER.block());
        var bench = (WorkbenchTile) level.getBlockEntity(pos);
        var player = InnovationEquipmentTest.player(test);
        try {
            player.setPos(Vec3.atBottomCenterOf(pos.south(2)));
            var magnet = InnovationItems.MAGNET.toStack();
            var item = InnovationItems.MAGNET.get();
            item.setHardened(magnet, true);
            bench.toggleMode();
            var slots = bench.getInventorySlots(null);
            slots.getFirst().setStack(magnet);
            slots.getLast().setStack(IngressFilterItem.FLUID.toStack());
            test.assertTrue(bench.attachPart(player, 0) == MachineUpgrades.InstallResult.WRONG_MACHINE && slots.getLast().getCount() == 1,
                    "A magnet moves items, so it must refuse the fluid preset and leave it on the bench");
            slots.getLast().setStack(IngressFilterItem.ITEM.toStack());
            test.assertTrue(bench.attachPart(player, 0) == MachineUpgrades.InstallResult.INSTALLED && slots.getLast().isEmpty(),
                    "The workbench must consume one actual filter part into the magnet");
            var menu = new WorkbenchMenu(32, player.getInventory(), bench);
            player.containerMenu = menu;
            test.assertTrue(menu.clickMenuButton(player, WorkbenchMenu.EDIT_FILTER), "The workbench action must open the installed item filter");
            var edit = (IngressFilterMenu) player.containerMenu;
            selectSample(test, player, edit, Items.IRON_INGOT.getDefaultInstance());
            test.assertTrue(edit.clickMenuButton(player, IngressFilterMenu.TOGGLE_LIST), "Only the iron sample should be attracted");
            player.closeContainer();
            var fitted = IngressFilterItem.read(item.augmentPart(slots.getFirst().getStack()));
            test.assertTrue(fitted.admits(Items.IRON_INGOT.getDefaultInstance()) && !fitted.admits(Items.GOLD_INGOT.getDefaultInstance()),
                    "The edited list must take effect on the installed part");
            test.assertTrue(IngressFilterMenu.openWorkbench(player, bench, 0), "The installed preset can be edited without removing the tool");
            selectSample(test, player, (IngressFilterMenu) player.containerMenu, Items.GOLD_INGOT.getDefaultInstance());
            player.closeContainer();
            var restored = IngressFilterItem.read(item.augmentPart(InnovationEquipmentTest.reload(test, slots.getFirst().getStack())));
            test.assertTrue(restored.item(14).is(Items.GOLD_INGOT) && restored.admits(Items.GOLD_INGOT.getDefaultInstance())
                            && !restored.admits(Items.IRON_INGOT.getDefaultInstance()),
                    "The edited sample must survive item serialization");
            test.succeed();
        } finally {
            player.closeContainer();
            level.getServer().getPlayerList().remove(player);
        }
    }

    private static void selectSample(GameTestHelper test, ServerPlayer player, IngressFilterMenu edit, ItemStack sample) {
        edit.setCarried(sample);
        test.assertTrue(edit.clickMenuButton(player, 14) && edit.getCarried() == sample,
                "The installed preset must record the fifteenth sample without spending the carried item");
        edit.setCarried(ItemStack.EMPTY);
    }

    private static int inBag(ItemStack bag, ItemStack item) {
        return bag.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyStream()
                .filter(stack -> ItemStack.isSameItemSameComponents(stack, item)).mapToInt(ItemStack::getCount).sum();
    }

    private static ItemEntity drop(GameTestHelper test, Vec3 at, ItemStack item) {
        var entity = new ItemEntity(test.getLevel(), at.x, at.y, at.z, item);
        entity.setNoPickUpDelay();
        entity.setDeltaMovement(Vec3.ZERO);
        test.getLevel().addFreshEntity(entity);
        return entity;
    }
}
