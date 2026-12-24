package dev.mekenthalpy.tests;

import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.item.filter.IngressFilterItem;
import dev.mekenthalpy.item.portable.PortableEquipment;
import dev.mekenthalpy.item.portable.SatchelItem;
import dev.mekenthalpy.item.portable.SatchelMenu;
import dev.mekenthalpy.machine.WorkbenchBlocks;
import dev.mekenthalpy.machine.WorkbenchTile;
import dev.mekenthalpy.material.FoundationMaterials;
import dev.mekenthalpy.material.Rockwool;
import dev.mekenthalpy.menu.WorkbenchMenu;
import dev.mekenthalpy.upgrade.MachineUpgrades.InstallResult;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.security.IItemSecurityUtils;
import mekanism.api.security.SecurityMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class SatchelIntegrationTest {
    @GameTest(template = "phase2", batch = "holdingNativeMenus")
    public static void holdingAddsSatchelPagesAndPreservesOverflowInventory(GameTestHelper test) {
        var player = player(test);
        try {
            var satchel = PortableEquipment.SATCHEL.get();
            var bag = PortableEquipment.SATCHEL.toStack();
            var enchantment = HoldingTest.enchantment(test);
            test.assertTrue(bag.isEnchantable() && bag.getEnchantmentValue() > 0 && bag.isPrimaryItemFor(enchantment),
                    "A satchel must be eligible for Holding at the enchanting table");
            bag.enchant(enchantment, 4);
            test.assertTrue(SatchelItem.size(bag) == 27 && !satchel.isHardened(bag),
                    "An enchanted basic satchel has 27 slots without an installed integral component");
            test.assertTrue(satchel.installIntegral(test.getLevel(), bag, EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT.toStack())
                            == InstallResult.INSTALLED && SatchelItem.size(bag) == 162,
                    "Holding triples the 54 slots of the installed integral");
            var contents = NonNullList.withSize(54, ItemStack.EMPTY);
            for (int i = 0; i < contents.size(); i++) {
                contents.set(i, new ItemStack(Items.COBBLESTONE, 64));
            }
            bag.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(contents));
            player.setItemInHand(InteractionHand.MAIN_HAND, bag);
            var menu = open(test, player, InteractionHand.MAIN_HAND, false);
            test.assertTrue(menu.rows() == 6 && menu.pages() == 3 && !menu.getSlot(161).isActive()
                            && !menu.clickMenuButton(player, SatchelMenu.PREVIOUS_PAGE),
                    "Expanded storage must use six rows per page and hide later slot IDs");
            put(menu, player, 161, new ItemStack(Items.DIAMOND, 11));
            test.assertTrue(menu.getSlot(161).getItem().isEmpty() && menu.getCarried().getCount() == 11,
                    "A hidden slot ID must not accept a click before its page is open");
            test.assertTrue(menu.clickMenuButton(player, SatchelMenu.NEXT_PAGE) && menu.clickMenuButton(player, SatchelMenu.NEXT_PAGE)
                            && menu.visibleSlots() == 54 && menu.getSlot(161).isActive() && !menu.getSlot(0).isActive()
                            && !menu.clickMenuButton(player, SatchelMenu.NEXT_PAGE), "The last page must expose its own fifty-four slots");
            menu.clicked(161, 0, ClickType.PICKUP, player);
            test.assertTrue(menu.getCarried().isEmpty() && menu.getSlot(161).getItem().getCount() == 11,
                    "The active last slot must actually store the carried contents");
            player.closeContainer();

            test.setBlock(new BlockPos(1, 1, 1), Blocks.GRINDSTONE);
            var reduced = HoldingTest.disenchant(test, player, reload(test, bag));
            player.getInventory().clearContent();
            player.setItemInHand(InteractionHand.MAIN_HAND, reduced);
            test.assertTrue(SatchelItem.size(reduced) == 54 && total(reduced, new ItemStack(Items.DIAMOND)) == 11,
                    "Saving and disenchanting must keep stock in the last occupied slot");
            var filter = open(test, player, InteractionHand.MAIN_HAND, true);
            test.assertTrue(filter.clickMenuButton(player, SatchelMenu.TOGGLE_AUTO), "Enable the normal pickup feature");
            player.closeContainer();
            menu = open(test, player, InteractionHand.MAIN_HAND, false);
            test.assertTrue(menu.clickMenuButton(player, SatchelMenu.NEXT_PAGE) && menu.clickMenuButton(player, SatchelMenu.NEXT_PAGE),
                    "Stored overflow must remain reachable after the slot limit is reduced");
            put(menu, player, 142, new ItemStack(Items.IRON_INGOT));
            test.assertTrue(menu.getSlot(142).getItem().isEmpty() && menu.getCarried().is(Items.IRON_INGOT),
                    "Direct clicks cannot insert into the overflow page");
            menu.setCarried(ItemStack.EMPTY);
            drop(test, new ItemStack(Items.BREAD, 3)).playerTouch(player);
            test.assertTrue(total(reduced, new ItemStack(Items.BREAD)) == 0 && player.getInventory().countItem(Items.BREAD) == 3,
                    "Pickup must leave new items to the player when the regular storage is full");
            menu.clicked(161, 0, ClickType.PICKUP, player);
            test.assertTrue(total(reduced, new ItemStack(Items.DIAMOND)) == 0
                            && ItemStack.matches(menu.getCarried(), new ItemStack(Items.DIAMOND, 11))
                            && total(reduced, new ItemStack(Items.COBBLESTONE)) == 54 * 64,
                    "Withdrawing the overflow must recover the exact original stack and leave the lower pages intact");
            test.succeed();
        } finally {
            remove(player);
        }
    }

    @GameTest(template = "phase2", batch = "satchelIntegralTiers")
    public static void allFiveHeldInstallationsKeepCargoOwnershipColorAndTheOriginalParts(GameTestHelper test) {
        var player = player(test);
        var satchel = PortableEquipment.SATCHEL.get();
        try {
            var bag = PortableEquipment.SATCHEL.toStack();
            player.setItemInHand(InteractionHand.MAIN_HAND, bag);
            lock(player, bag);
            var filter = open(test, player, InteractionHand.MAIN_HAND, true);
            put(filter, player, 0, new ItemStack(Items.REDSTONE));
            filter.setCarried(ItemStack.EMPTY);
            test.assertTrue(filter.clickMenuButton(player, SatchelMenu.TOGGLE_AUTO), "Preserve the original pickup flag over all five tiers");
            player.closeContainer();

            var parts = List.of(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack(), EnthalpyItems.REINFORCED_INTEGRAL_COMPONENT.toStack(),
                    EnthalpyItems.RESONANT_INTEGRAL_COMPONENT.toStack(), EnthalpyItems.DRAGONSTEEL_INTEGRAL_COMPONENT.toStack(),
                    EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT.toStack());
            var cargo = new ArrayList<ItemStack>();
            for (int i = 0; i < parts.size(); i++) {
                var component = parts.get(i);
                component.set(DataComponents.CUSTOM_NAME, Component.literal("Integral " + (i + 1)));
                player.setItemInHand(InteractionHand.OFF_HAND, component.copy());
                player.setShiftKeyDown(true);
                test.assertTrue(satchel.use(test.getLevel(), player, InteractionHand.MAIN_HAND).getResult().consumesAction()
                                && player.getOffhandItem().isEmpty() && SatchelItem.size(bag) == 18 + 9 * i
                                && ItemStack.matches(satchel.integralPart(bag), component)
                                && (i == 0 || player.getInventory().contains(parts.get(i - 1))),
                        "Upgrade in hand with cargo, spend only the incoming component, and return the exact previous part");
                var inventory = open(test, player, InteractionHand.MAIN_HAND, false);
                test.assertTrue(inventory.rows() == i + 2 && inventory.slots.size() == 54 + 9 * i,
                        "The actual open menu must allocate one more full row and keep its player slots");
                for (int older = 0; older < cargo.size(); older++) {
                    test.assertTrue(ItemStack.matches(inventory.getSlot(17 + 9 * older).getItem(), cargo.get(older)),
                            "Upgrading must preserve all previous cargo in place");
                }
                var added = new ItemStack(Items.COPPER_INGOT, i + 2);
                cargo.add(added.copy());
                put(inventory, player, 17 + 9 * i, added);
                player.closeContainer();
            }

            var dyed = craft(test, CraftingInput.of(2, 1, List.of(bag, new ItemStack(Items.BLUE_DYE))));
            var readback = reload(test, dyed);
            var security = IItemSecurityUtils.INSTANCE.securityCapability(readback);
            test.assertTrue(readback.has(DataComponents.DYED_COLOR) && SatchelItem.size(readback) == 54
                            && ItemStack.matches(satchel.integralPart(readback), parts.getLast())
                            && security.getOwnerUUID().equals(player.getUUID()) && security.getSecurityMode() == SecurityMode.PRIVATE,
                    "Native dyeing and the disk codec must retain the locked six-row bag and named integral");
            player.setItemInHand(InteractionHand.MAIN_HAND, readback);
            filter = open(test, player, InteractionHand.MAIN_HAND, true);
            test.assertTrue(filter.enabled(SatchelMenu.TOGGLE_AUTO) && filter.getSlot(0).getItem().is(Items.REDSTONE)
                            && !filter.clickMenuButton(player, SatchelMenu.REMOVE_INTEGRAL),
                    "Dyeing must retain the pickup filter, and cargo must prevent a destructive downgrade");
            var inventory = open(test, player, InteractionHand.MAIN_HAND, false);
            for (int i = 0; i < cargo.size(); i++) {
                int slot = 17 + 9 * i;
                test.assertTrue(ItemStack.matches(inventory.getSlot(slot).getItem(), cargo.get(i))
                                && ItemStack.matches(inventory.quickMoveStack(player, slot), cargo.get(i)) && inventory.getSlot(slot).getItem().isEmpty(),
                        "The saved row, including slot 54, must be accessible once through the normal shift click");
            }
            filter = open(test, player, InteractionHand.MAIN_HAND, true);
            test.assertTrue(filter.clickMenuButton(player, SatchelMenu.REMOVE_INTEGRAL) && SatchelItem.size(readback) == 9
                            && player.getInventory().contains(parts.getLast()),
                    "After unloading the added rows, the owner gets their exact top tier component back");
            test.succeed();
        } finally {
            remove(player);
        }
    }

    @GameTest(template = "phase2", batch = "satchelIntegralTiers")
    public static void theWorkbenchUpgradesLegacyHardeningAndReturnsTheExactNewPart(GameTestHelper test) {
        var player = player(test);
        var satchel = PortableEquipment.SATCHEL.get();
        try {
            var bag = PortableEquipment.SATCHEL.toStack();
            satchel.setHardened(bag, true);
            var contents = NonNullList.withSize(18, ItemStack.EMPTY);
            contents.set(17, new ItemStack(Items.GOLD_INGOT, 7));
            bag.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(contents));
            bag = reload(test, bag);
            var position = new BlockPos(1, 1, 1);
            test.setBlock(position, WorkbenchBlocks.Variant.TINKER.block());
            WorkbenchTile bench = test.getBlockEntity(position);
            player.setPos(Vec3.atBottomCenterOf(bench.getBlockPos().south()));
            var menu = new WorkbenchMenu(1, player.getInventory(), bench);
            player.containerMenu = menu;
            test.assertTrue(menu.clickMenuButton(player, WorkbenchMenu.MODE), "Switch the real workbench to assembly mode");
            var target = bench.getInventorySlots(null).getFirst();
            var staging = bench.getInventorySlots(null).getLast();
            target.setStack(bag);
            test.assertTrue(bench.installedPart(-1).is(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.get()),
                    "A legacy boolean record exposes the original hardened integral");

            var resonant = EnthalpyItems.RESONANT_INTEGRAL_COMPONENT.toStack();
            resonant.set(DataComponents.CUSTOM_NAME, Component.literal("Named resonant"));
            staging.setStack(resonant.copy());
            menu.clickMenuButton(player, WorkbenchMenu.INSTALL_COMPONENT);
            var upgraded = target.getStack();
            test.assertTrue(staging.isEmpty() && SatchelItem.size(upgraded) == 36 && ItemStack.matches(bench.installedPart(-1), resonant)
                            && player.getInventory().contains(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack())
                            && total(upgraded, new ItemStack(Items.GOLD_INGOT)) == 7,
                    "Workbench exchange must upgrade the real legacy stack, keep cargo, and return one hardened component");
            menu.clickMenuButton(player, WorkbenchMenu.REMOVE_COMPONENT);
            test.assertTrue(staging.isEmpty() && SatchelItem.size(upgraded) == 36, "The workbench may not hide an occupied upper row");

            upgraded.remove(DataComponents.CONTAINER);
            staging.setStack(IngressFilterItem.ITEM.toStack());
            menu.clickMenuButton(player, WorkbenchMenu.INSTALL_SOCKET);
            menu.clickMenuButton(player, WorkbenchMenu.REMOVE_COMPONENT);
            test.assertTrue(staging.isEmpty() && SatchelItem.size(upgraded) == 36 && !bench.installedPart(0).isEmpty(),
                    "A higher integral meets the hardening prerequisite and must not leave its installed filter orphaned");
            menu.clickMenuButton(player, WorkbenchMenu.REMOVE_SOCKET);
            test.assertTrue(staging.getStack().is(IngressFilterItem.ITEM.get()), "Return the installed filter before withdrawing its prerequisite");
            staging.setEmpty();
            menu.clickMenuButton(player, WorkbenchMenu.REMOVE_COMPONENT);
            test.assertTrue(ItemStack.matches(staging.getStack(), resonant) && SatchelItem.size(upgraded) == 9,
                    "The workbench must return the exact saved named integral");
            test.succeed();
        } finally {
            remove(player);
        }
    }

    @GameTest(template = "phase2", batch = "satchelStorage")
    public static void anOpenSatchelGuardsItsHeldSlotAndPreservesContentsThroughCapacityChanges(GameTestHelper test) {
        var player = player(test);
        try {
            var bag = PortableEquipment.SATCHEL.toStack();
            player.setItemInHand(InteractionHand.MAIN_HAND, bag);
            var base = open(test, player, InteractionHand.MAIN_HAND, false);
            test.assertTrue(base.rows() == 1 && base.getSlot(0).mayPlace(new ItemStack(Items.COPPER_INGOT))
                            && !base.getSlot(0).mayPlace(PortableEquipment.SATCHEL.toStack())
                            && !base.getSlot(0).mayPlace(new ItemStack(Items.SHULKER_BOX)),
                    "Nine storage slots must take materials and exclude nested storage");

            put(base, player, 0, new ItemStack(Items.COPPER_INGOT, 19));
            base.clicked(0, player.getInventory().selected, ClickType.SWAP, player);
            test.assertTrue(player.getMainHandItem() == bag && base.getSlot(0).getItem().getCount() == 19,
                    "A hotbar swap must never move the bag while its contents are open");
            int ownSlot = 9 + 27 + player.getInventory().selected;
            base.clicked(ownSlot, 0, ClickType.PICKUP, player);
            test.assertTrue(base.getCarried().isEmpty() && player.getMainHandItem() == bag,
                    "The bag's own slot stays locked for normal clicks");
            player.closeContainer();
            player.setItemInHand(InteractionHand.OFF_HAND, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack());
            player.setShiftKeyDown(true);
            test.assertTrue(bag.getItem().use(test.getLevel(), player, InteractionHand.MAIN_HAND).getResult().consumesAction()
                            && SatchelItem.size(bag) == 18 && player.getOffhandItem().isEmpty(),
                    "Installing the integral component must spend one item and add one row");
            var expanded = open(test, player, InteractionHand.MAIN_HAND, false);
            test.assertTrue(expanded.rows() == 2 && expanded.getSlot(0).getItem().getCount() == 19,
                    "Expanding must keep the first row");
            put(expanded, player, 17, new ItemStack(Items.GOLD_INGOT, 7));
            var replacement = reload(test, bag);
            player.setItemInHand(InteractionHand.MAIN_HAND, replacement);
            test.assertTrue(!expanded.stillValid(player) && expanded.quickMoveStack(player, 17).isEmpty(),
                    "Replacing the held stack invalidates its previous menu");
            var filter = open(test, player, InteractionHand.MAIN_HAND, true);
            test.assertTrue(SatchelItem.size(replacement) == 18 && !filter.clickMenuButton(player, SatchelMenu.REMOVE_INTEGRAL),
                    "Removing a component with second-row items must fail");
            expanded = open(test, player, InteractionHand.MAIN_HAND, false);
            test.assertTrue(expanded.getSlot(17).getItem().is(Items.GOLD_INGOT) && expanded.getSlot(17).getItem().getCount() == 7
                            && expanded.quickMoveStack(player, 17).getCount() == 7 && expanded.getSlot(17).getItem().isEmpty(),
                    "The saved second row must read back and shift-click into inventory once");
            filter = open(test, player, InteractionHand.MAIN_HAND, true);
            test.assertTrue(filter.clickMenuButton(player, SatchelMenu.REMOVE_INTEGRAL) && SatchelItem.size(replacement) == 9
                            && player.getInventory().contains(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack())
                            && total(replacement, Items.COPPER_INGOT.getDefaultInstance()) == 19,
                    "Detaching must return one component and preserve the first row");
            test.succeed();
        } finally {
            remove(player);
        }
    }

    @GameTest(template = "phase2", batch = "satchelPickup")
    public static void autoCollectKeepsLiveMenuAndGroundRemainderConsistent(GameTestHelper test) {
        var player = player(test);
        try {
            fillOrdinaryInventory(player);
            var bag = PortableEquipment.SATCHEL.toStack();
            player.setItemInHand(InteractionHand.MAIN_HAND, bag);
            var filter = open(test, player, InteractionHand.MAIN_HAND, true);
            test.assertTrue(filter.clickMenuButton(player, SatchelMenu.TOGGLE_AUTO), "The server should enable pickup");
            var menu = open(test, player, InteractionHand.MAIN_HAND, false);
            put(menu, player, 0, new ItemStack(Items.APPLE, 62));
            for (int i = 1; i < 9; i++) {
                put(menu, player, i, new ItemStack(Items.COBBLESTONE, 64));
            }
            var ground = drop(test, new ItemStack(Items.APPLE, 5));
            ground.playerTouch(player);
            test.assertTrue(!ground.isRemoved() && ground.getItem().getCount() == 3
                            && menu.getSlot(0).getItem().getCount() == 64 && total(bag, new ItemStack(Items.APPLE)) == 64,
                    "When only two fit, two must appear in the live bag and exactly three must remain on the ground");
            menu.clicked(0, 0, ClickType.PICKUP, player);
            test.assertTrue(menu.getCarried().getCount() == 64 && total(bag, new ItemStack(Items.APPLE)) == 0,
                    "Moving the just-updated row must not write back a stale inventory");
            ground.playerTouch(player);
            test.assertTrue(ground.isRemoved() && menu.getSlot(0).getItem().getCount() == 3,
                    "The bag can collect the remaining three once a slot is free");
            menu.setCarried(ItemStack.EMPTY);
            test.succeed();
        } finally {
            remove(player);
        }
    }

    @GameTest(template = "phase2", batch = "satchelFilter")
    public static void offhandSatchelFiltersExactComponentsAndHonorsPickupRestrictions(GameTestHelper test) {
        var player = player(test);
        try {
            fillOrdinaryInventory(player);
            var bag = PortableEquipment.SATCHEL.toStack();
            var sample = new ItemStack(Items.REDSTONE, 7);
            sample.set(DataComponents.CUSTOM_NAME, Component.literal("Calibrated"));
            player.setItemInHand(InteractionHand.OFF_HAND, bag);
            var filter = open(test, player, InteractionHand.OFF_HAND, true);
            filter.setCarried(sample);
            filter.clicked(0, 0, ClickType.PICKUP, player);
            test.assertTrue(sample.getCount() == 7 && filter.getSlot(0).getItem().getCount() == 1
                            && ItemStack.isSameItemSameComponents(sample, filter.getSlot(0).getItem()),
                    "Filter samples preserve components without consuming the cursor stack");
            filter.setCarried(ItemStack.EMPTY);
            test.assertTrue(filter.clickMenuButton(player, SatchelMenu.TOGGLE_AUTO)
                            && filter.clickMenuButton(player, SatchelMenu.TOGGLE_ALLOW)
                            && filter.clickMenuButton(player, SatchelMenu.TOGGLE_EXACT),
                    "Each filter control must apply on the server");
            player.closeContainer();
            var reloaded = reload(test, bag);
            player.setItemInHand(InteractionHand.OFF_HAND, reloaded);
            var ordinary = drop(test, new ItemStack(Items.REDSTONE, 7));
            var reserved = drop(test, sample.copy());
            var delayed = drop(test, sample.copy());
            reserved.setTarget(java.util.UUID.randomUUID());
            delayed.setPickUpDelay(20);
            ordinary.playerTouch(player);
            reserved.playerTouch(player);
            delayed.playerTouch(player);
            test.assertTrue(ordinary.getItem().getCount() == 7 && reserved.getItem().getCount() == 7 && delayed.getItem().getCount() == 7
                            && total(reloaded, sample) == 0,
                    "An exact filter must skip ordinary redstone, reserved items and delayed pickup");
            var matching = drop(test, sample.copy());
            matching.playerTouch(player);
            test.assertTrue(matching.isRemoved() && total(reloaded, sample) == 7,
                    "The saved matching item must collect in the offhand bag");
            var reopened = open(test, player, InteractionHand.OFF_HAND, true);
            reopened.clicked(0, 1, ClickType.PICKUP, player);
            test.assertTrue(reopened.getSlot(0).getItem().isEmpty()
                            && reopened.clickMenuButton(player, SatchelMenu.TOGGLE_ALLOW),
                    "The ghost sample can be cleared and the filter switched back to deny mode");
            ordinary.playerTouch(player);
            test.assertTrue(ordinary.isRemoved() && total(reloaded, new ItemStack(Items.REDSTONE)) == 7,
                    "A deny list with no samples should collect ordinary redstone without altering the named stack");
            test.succeed();
        } finally {
            remove(player);
        }
    }

    @GameTest(template = "phase2", batch = "satchelLock")
    public static void aPrivateSatchelUsesNativeMekSecurityForMenusAndAutoPickup(GameTestHelper test) {
        var player = player(test);
        try {
            var bag = PortableEquipment.SATCHEL.toStack();
            player.setItemInHand(InteractionHand.MAIN_HAND, bag);
            var filter = open(test, player, InteractionHand.MAIN_HAND, true);
            test.assertTrue(filter.clickMenuButton(player, SatchelMenu.TOGGLE_AUTO), "The owner should enable pickup");
            player.closeContainer();
            lock(player, bag);
            var persisted = reload(test, bag);
            var security = IItemSecurityUtils.INSTANCE;
            test.assertTrue(player.getUUID().equals(security.getOwnerUUID(persisted))
                            && security.securityCapability(persisted).getSecurityMode() == SecurityMode.PRIVATE,
                    "Mekanism must read the owner and private mode from the saved item");
            var visitor = test.makeMockPlayer(GameType.SURVIVAL);
            fillOrdinaryInventory(visitor);
            visitor.setItemInHand(InteractionHand.MAIN_HAND, persisted);
            test.assertTrue(!security.canAccess(visitor, persisted)
                            && !persisted.getItem().use(test.getLevel(), visitor, InteractionHand.MAIN_HAND).getResult().consumesAction(),
                    "Another player must not open the locked bag");
            var ground = drop(test, new ItemStack(Items.DIAMOND, 4));
            ground.playerTouch(visitor);
            test.assertTrue(!ground.isRemoved() && ground.getItem().getCount() == 4 && total(persisted, new ItemStack(Items.DIAMOND)) == 0,
                    "A locked bag must not automatically collect for an unauthorized carrier");
            player.setItemInHand(InteractionHand.MAIN_HAND, persisted);
            ground.playerTouch(player);
            test.assertTrue(ground.isRemoved() && total(persisted, new ItemStack(Items.DIAMOND)) == 4,
                    "The owner retains collection access after loading the same bag");
            test.succeed();
        } finally {
            remove(player);
        }
    }

    @GameTest(template = "phase2", batch = "satchelRockwool")
    public static void slagRockwoolSatchelAndVanillaDyeingUseTheirLiveRecipes(GameTestHelper test) {
        var level = test.getLevel();
        var recipes = level.getRecipeManager();
        var slag = new SingleRecipeInput(new ItemStack(BuiltInRegistries.ITEM.get(FoundationMaterials.id("slag"))));
        var white = new ItemStack(Rockwool.WHITE.get());
        var state = Rockwool.WHITE.get().defaultBlockState();
        test.assertTrue(state.is(BlockTags.OCCLUDES_VIBRATION_SIGNALS) && state.is(BlockTags.DAMPENS_VIBRATIONS),
                "Rockwool must isolate vibrations");
        test.assertTrue(recipes.getRecipeFor(RecipeType.SMELTING, slag, level).orElseThrow().value().assemble(slag, level.registryAccess()).is(white.getItem())
                        && recipes.getRecipeFor(RecipeType.BLASTING, slag, level).orElseThrow().value().assemble(slag, level.registryAccess()).is(white.getItem()),
                "Actual furnace and blast furnace recipes must recover rockwool from slag");
        var leather = new ItemStack(Items.LEATHER);
        var tin = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("mekanism:ingot_tin")));
        var input = CraftingInput.of(3, 3, List.of(leather, white, leather, white, tin, white, leather, white, leather));
        var bag = craft(test, input);
        var dyed = craft(test, CraftingInput.of(2, 1, List.of(bag, new ItemStack(Items.BLUE_DYE))));
        test.assertTrue(bag.is(PortableEquipment.SATCHEL.get())
                        && dyed.is(PortableEquipment.SATCHEL.get()) && dyed.has(DataComponents.DYED_COLOR),
                "White rockwool must craft a satchel that supports the native dyeing recipe");
        test.succeed();
    }

    @SuppressWarnings("removal")
    private static ServerPlayer player(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        player.getAbilities().instabuild = false;
        return player;
    }

    /** What Mekanism's Security Desk does to an item in its lock slot. */
    private static void lock(ServerPlayer player, ItemStack stack) {
        IItemSecurityUtils.INSTANCE.ownerCapability(stack).setOwnerUUID(player.getUUID());
        IItemSecurityUtils.INSTANCE.securityCapability(stack).setSecurityMode(SecurityMode.PRIVATE);
    }

    private static void remove(ServerPlayer player) {
        player.closeContainer();
        player.getServer().getPlayerList().remove(player);
    }

    private static SatchelMenu open(GameTestHelper test, ServerPlayer player, InteractionHand hand, boolean filtering) {
        player.setShiftKeyDown(filtering);
        player.getItemInHand(hand).getItem().use(test.getLevel(), player, hand);
        test.assertTrue(player.containerMenu instanceof SatchelMenu menu && menu.filtering() == filtering,
                "Using the satchel must open the requested native menu");
        return (SatchelMenu) player.containerMenu;
    }

    private static void put(SatchelMenu menu, Player player, int index, ItemStack stack) {
        menu.setCarried(stack);
        menu.clicked(index, 0, ClickType.PICKUP, player);
    }

    private static ItemStack reload(GameTestHelper test, ItemStack stack) {
        var registry = test.getLevel().registryAccess();
        return ItemStack.parse(registry, stack.save(registry)).orElseThrow();
    }

    private static ItemStack craft(GameTestHelper test, CraftingInput input) {
        var level = test.getLevel();
        return level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow().value().assemble(input, level.registryAccess());
    }

    private static int total(ItemStack bag, ItemStack probe) {
        return bag.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyStream()
                .filter(stack -> ItemStack.isSameItemSameComponents(stack, probe)).mapToInt(ItemStack::getCount).sum();
    }

    private static void fillOrdinaryInventory(Player player) {
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            player.getInventory().setItem(i, new ItemStack(Items.COBBLESTONE, 64));
        }
    }

    private static ItemEntity drop(GameTestHelper test, ItemStack stack) {
        var pos = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(1, 1, 1)));
        var entity = new ItemEntity(test.getLevel(), pos.x, pos.y, pos.z, stack);
        entity.setNoPickUpDelay();
        test.assertTrue(test.getLevel().addFreshEntity(entity), "A real dropped item is required");
        return entity;
    }
}
