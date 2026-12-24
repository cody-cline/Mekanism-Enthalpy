package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.menu.MachineAugmentControl;
import dev.mekenthalpy.upgrade.MachineUpgrades;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import mekanism.api.SerializationConstants;
import mekanism.api.Upgrade;
import mekanism.api.inventory.IInventorySlot;
import mekanism.common.block.attribute.Attribute;
import mekanism.common.block.attribute.AttributeUpgradeable;
import mekanism.common.inventory.container.SelectedWindowData;
import mekanism.common.inventory.container.tile.MekanismTileContainer;
import mekanism.common.item.ItemTierInstaller;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.util.UpgradeUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Mekanism's own upgrades go in, come out and stay in on every registered machine. What they do is in UpgradeEffectTest and AnchorUpgradeTest. */
@GameTestHolder("mekenthalpyboostqa")
@PrefixGameTestTemplate(false)
public final class UtilityUpgradeTest {
    private static final BlockPos POS = new BlockPos(1, 2, 1);
    private static final int INVENTORY = 36;

    /** Collects what is wrong per machine, so that one bad machine does not hide the others. */
    private static final class Findings {
        private final List<String> wrong = new ArrayList<>();
        private String subject = "";

        private void check(boolean right, String what) {
            if (!right) wrong.add(subject + ": " + what);
        }

        private void finish(GameTestHelper test) {
            wrong.forEach(line -> LogUtils.getLogger().error("MKE_UPGRADE_WRONG {}", line));
            test.assertTrue(wrong.isEmpty(), wrong.size() + " problems, first " + wrong.stream().limit(3).toList());
            test.succeed();
        }
    }

    @GameTest(template = "phase2", batch = "utilityUpgradeWindow", timeoutTicks = 200)
    public static void everyMachineTakesAndReturnsItsUpgradesThroughOurWindow(GameTestHelper test) {
        var player = InnovationEquipmentTest.player(test);
        var found = new Findings();
        var takenBy = new EnumMap<Upgrade, Integer>(Upgrade.class);
        int refused = 0;
        try {
            for (var block : BuiltInRegistries.BLOCK) {
                var machine = place(test, block);
                if (machine == null) continue;
                found.subject = BuiltInRegistries.BLOCK.getKey(block).toString();
                var menu = open(player, machine);
                if (menu == null || ((MachineAugmentControl.MenuView) menu).mekenthalpy$parts() == null) continue;
                menu.setSelectedWindow(player.getUUID(), SelectedWindowData.UNSPECIFIED);
                var shown = ((MachineAugmentControl.MenuView) menu).mekenthalpy$parts().upgrades();
                for (var type : Upgrade.values()) {
                    boolean supported = machine.supportsUpgrades() && machine.getComponent().supports(type);
                    found.check(shown.contains(type) == supported && !(supported && type == Upgrade.SPEED), "shows " + type + " " + shown);
                    if (supported) {
                        exchange(test, player, menu, machine, type, found);
                        takenBy.merge(type, 1, Integer::sum);
                    } else {
                        refuse(test, player, menu, machine, type, found);
                        refused++;
                    }
                }
                player.closeContainer();
            }
            LogUtils.getLogger().info("MKE_UPGRADE_WINDOW machines per upgrade {}, refused pairs {}", takenBy, refused);
            for (var type : Upgrade.values()) {
                test.assertTrue(takenBy.containsKey(type) == (type != Upgrade.SPEED), type + " is taken by " + takenBy.get(type) + " machines");
            }
            found.finish(test);
        } finally {
            leave(test, player);
        }
    }

    private static void exchange(GameTestHelper test, ServerPlayer player, MekanismTileContainer<?> menu, TileEntityMekanism machine, Upgrade type, Findings found) {
        int max = type.getMax();
        player.getInventory().clearContent();
        menu.setCarried(UpgradeUtils.getStack(type, max + 3));
        for (int click = 0; click < 2; click++) {
            click(player, menu, type, false);
            found.check(installed(machine, type) == max && menu.getCarried().getCount() == 3, "left click must keep what does not fit of " + type);
        }
        click(player, menu, type, true);
        found.check(installed(machine, type) == max && menu.getCarried().getCount() == 3, "right click on a full " + type + " slot");

        menu.setCarried(ItemStack.EMPTY);
        click(player, menu, type, true);
        found.check(installed(machine, type) == max - 1 && holds(menu, type, 1), "right click takes one " + type);
        click(player, menu, type, true);
        found.check(installed(machine, type) == max && menu.getCarried().isEmpty(), "right click puts one " + type + " back");
        click(player, menu, type, false);
        found.check(installed(machine, type) == 0 && holds(menu, type, max), "left click takes every " + type);
        click(player, menu, type, true);
        found.check(installed(machine, type) == 1 && menu.getCarried().getCount() == max - 1, "right click puts in one " + type);
        var wrong = UpgradeUtils.getStack(type == Upgrade.ENERGY ? Upgrade.MUFFLING : Upgrade.ENERGY, 2);
        menu.setCarried(wrong.copy());
        click(player, menu, type, false);
        found.check(installed(machine, type) == 1 && ItemStack.matches(menu.getCarried(), wrong), "another upgrade on the " + type + " slot stays on the cursor");
        menu.setCarried(ItemStack.EMPTY);
        take(player, menu, type);
        found.check(installed(machine, type) == 0 && carried(player, type) == 1, "shift-click takes " + type);

        // Shift-click in, once with room and once without.
        player.getInventory().clearContent();
        player.getInventory().setItem(9, UpgradeUtils.getStack(type, 64));
        shift(player, menu, type);
        found.check(installed(machine, type) == max && carried(player, type) == 64 - max, "shift-click fills " + type + " and keeps the rest, installed "
                + installed(machine, type) + " kept " + carried(player, type));
        // Full now, so the rest is an ordinary item, which the miner and the crafting machines put in their own inventory.
        shift(player, menu, type);
        found.check(installed(machine, type) == max && inMenu(menu, type) == 64 - max, "shift-click on a full " + type + " slot loses some, left " + inMenu(menu, type));
        clear(machine, type);

        for (int slot = 0; slot < INVENTORY; slot++) player.getInventory().setItem(slot, new ItemStack(Items.DIRT, 64));
        take(player, menu, type);
        found.check(installed(machine, type) == max && carried(player, type) == 0, "a full inventory leaves " + type + " in the machine");
        if (max > 1) {
            player.getInventory().setItem(20, UpgradeUtils.getStack(type, 62));
            take(player, menu, type);
            found.check(installed(machine, type) == max - 2 && carried(player, type) == 64, "only two " + type + " fit in the inventory");
        }
        int left = installed(machine, type);
        player.getInventory().clearContent();
        take(player, menu, type);
        take(player, menu, type);
        found.check(installed(machine, type) == 0 && carried(player, type) == left, "take the last " + type + " once");
        found.check(machine.getComponent().getUpgradeOutputSlot().isEmpty() && machine.getComponent().getUpgradeSlot().isEmpty() && dropped(test).isEmpty(),
                type + " left behind outside the inventory");
        player.getInventory().clearContent();
    }

    private static void refuse(GameTestHelper test, ServerPlayer player, MekanismTileContainer<?> menu, TileEntityMekanism machine, Upgrade type, Findings found) {
        player.getInventory().clearContent();
        for (boolean single : new boolean[]{false, true}) {
            menu.setCarried(UpgradeUtils.getStack(type, 2));
            click(player, menu, type, single);
            found.check(holds(menu, type, 2) && installed(machine, type) == 0, "must leave " + type + " on the cursor");
            menu.setCarried(ItemStack.EMPTY);
            click(player, menu, type, single);
            take(player, menu, type);
            found.check(menu.getCarried().isEmpty() && carried(player, type) == 0, "gives away " + type + " it never had");
        }
        player.getInventory().setItem(9, UpgradeUtils.getStack(type, 2));
        shift(player, menu, type);
        found.check(installed(machine, type) == 0 && inMenu(menu, type) == 2, "shift-click must not use up " + type);
        player.getInventory().clearContent();
        clear(machine, type);

        // Sneaking with the upgrade in hand is Mekanism's own shortcut.
        var held = UpgradeUtils.getStack(type, 2);
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        player.setShiftKeyDown(true);
        held.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(machine.getBlockPos()), Direction.UP, machine.getBlockPos(), false)));
        player.setShiftKeyDown(false);
        found.check(held.getCount() == 2 && installed(machine, type) == 0, "the item in hand must refuse " + type);
        player.getInventory().clearContent();
    }

    /** Blocks without our window keep Mekanism's own, with its one input and one output slot. */
    @GameTest(template = "phase2", batch = "utilityUpgradeNative", timeoutTicks = 100)
    public static void otherBlocksKeepMekanismsOwnUpgradeWindow(GameTestHelper test) {
        var player = InnovationEquipmentTest.player(test);
        var found = new Findings();
        var checked = new ArrayList<String>();
        try {
            for (var block : BuiltInRegistries.BLOCK) {
                var machine = place(test, block);
                if (machine == null || !machine.supportsUpgrades()) continue;
                found.subject = BuiltInRegistries.BLOCK.getKey(block).toString();
                var menu = open(player, machine);
                found.check(menu != null, "its menu does not open");
                if (menu == null || ((MachineAugmentControl.MenuView) menu).mekenthalpy$parts() != null) continue;
                menu.setSelectedWindow(player.getUUID(), new SelectedWindowData(SelectedWindowData.WindowType.UPGRADE));
                for (var type : Upgrade.values()) {
                    boolean supported = machine.getComponent().supports(type);
                    menu.setCarried(UpgradeUtils.getStack(type, type.getMax()));
                    menu.clicked(menu.getUpgradeSlot().index, 0, ClickType.PICKUP, player);
                    for (int tick = 0; tick < 25; tick++) machine.getComponent().tickServer();
                    found.check(supported != holds(menu, type, type.getMax()) && installed(machine, type) == (supported ? type.getMax() : 0), "installs " + type);
                    menu.setCarried(ItemStack.EMPTY);
                    if (!supported) continue;
                    machine.getComponent().removeUpgrade(type, true);
                    menu.clicked(menu.getUpgradeOutputSlot().index, 0, ClickType.PICKUP, player);
                    found.check(installed(machine, type) == 0 && holds(menu, type, type.getMax()), "returns " + type);
                    menu.setCarried(ItemStack.EMPTY);
                    checked.add(found.subject + "=" + type);
                }
                player.closeContainer();
            }
            LogUtils.getLogger().info("MKE_UPGRADE_NATIVE {}", checked);
            found.finish(test);
        } finally {
            leave(test, player);
        }
    }

    @GameTest(template = "phase2", batch = "utilityUpgradeStay", timeoutTicks = 200)
    public static void upgradesStayThroughSavingBreakingAndTierInstallers(GameTestHelper test) {
        var player = InnovationEquipmentTest.player(test);
        var found = new Findings();
        int broken = 0, raised = 0;
        try {
            test.setBlock(POS.below(), Blocks.STONE);
            for (var block : BuiltInRegistries.BLOCK) {
                var machine = place(test, block);
                if (machine == null || !machine.supportsUpgrades() || machine.getSupportedUpgrade().isEmpty()) continue;
                found.subject = BuiltInRegistries.BLOCK.getKey(block).toString();
                var counts = new EnumMap<Upgrade, Integer>(Upgrade.class);
                for (var type : machine.getSupportedUpgrade()) {
                    // One less than the maximum where possible, so a wrong refill would show as well.
                    int amount = Math.max(1, type.getMax() - 1);
                    machine.getComponent().addUpgrades(type, amount);
                    counts.put(type, amount);
                }
                machine = reload(test, machine);
                found.check(counts.equals(installed(machine)), "after a reload has " + installed(machine) + " instead of " + counts);

                var drop = breakByHand(test, player, machine);
                found.check(!drop.isEmpty(), "breaking it drops nothing");
                if (drop.isEmpty()) continue;
                machine = placeByHand(test, player, drop);
                found.check(machine != null, "cannot be placed again");
                if (machine == null) continue;
                found.check(counts.equals(installed(machine)), "after breaking and placing has " + installed(machine) + " instead of " + counts);
                broken++;

                if (Attribute.getBaseTier(machine.getBlockHolder()) != null || !Attribute.has(machine.getBlockHolder(), AttributeUpgradeable.class)) continue;
                for (var installer : List.of(MekanismItems.BASIC_TIER_INSTALLER, MekanismItems.ADVANCED_TIER_INSTALLER, MekanismItems.ELITE_TIER_INSTALLER,
                        MekanismItems.ULTIMATE_TIER_INSTALLER)) {
                    var tier = installer.get().getToTier();
                    machine = (TileEntityMekanism) raise(test, player, machine, installer.get());
                    found.check(Attribute.getBaseTier(machine.getBlockHolder()) == tier && counts.equals(installed(machine)), "after the " + tier + " installer has "
                            + installed(machine) + " instead of " + counts);
                    raised++;
                }
            }
            LogUtils.getLogger().info("MKE_UPGRADE_STAY {} machines broken and placed, {} tier installers", broken, raised);
            test.assertTrue(broken > 60 && raised >= 4 * 9, "Too few machines: " + broken + ", " + raised);
            found.finish(test);
        } finally {
            leave(test, player);
        }
    }

    /** Clients work out the volume from the number of muffling upgrades they are sent. The sound itself only exists there. */
    @GameTest(template = "phase2", batch = "utilityUpgradeMuffling")
    public static void mufflingReachesTheClientsVolumeOnEveryNoisyMachine(GameTestHelper test) throws ReflectiveOperationException {
        var player = InnovationEquipmentTest.player(test);
        var muffled = TileEntityMekanism.class.getDeclaredMethod("isFullyMuffled");
        muffled.setAccessible(true);
        var found = new Findings();
        int noisy = 0;
        // These take the upgrade, but it does nothing for them.
        var silent = new ArrayList<String>();
        try {
            for (var block : BuiltInRegistries.BLOCK) {
                var machine = place(test, block);
                if (machine == null) continue;
                found.subject = BuiltInRegistries.BLOCK.getKey(block).toString();
                boolean supported = machine.supportsUpgrades() && machine.supportsUpgrade(Upgrade.MUFFLING);
                if (supported && !machine.hasSound()) silent.add(found.subject);
                if (!supported || !machine.hasSound()) continue;
                noisy++;
                var menu = open(player, machine);
                boolean ours = ((MachineAugmentControl.MenuView) menu).mekenthalpy$parts() != null;
                for (int amount : new int[]{0, Upgrade.MUFFLING.getMax(), 0}) {
                    if (ours) {
                        menu.setCarried(UpgradeUtils.getStack(Upgrade.MUFFLING, amount));
                        click(player, menu, Upgrade.MUFFLING, false);
                    } else if (amount > 0) {
                        machine.getComponent().addUpgrades(Upgrade.MUFFLING, amount);
                    } else {
                        machine.getComponent().removeUpgrade(Upgrade.MUFFLING, true);
                    }
                    var sent = machine.getUpdateTag(test.getLevel().registryAccess());
                    // The client's copy of the machine, which its sound code asks.
                    var copy = (TileEntityMekanism) machine.getType().create(machine.getBlockPos(), machine.getBlockState());
                    copy.handleUpdateTag(sent, test.getLevel().registryAccess());
                    int count = copy.getComponent().getUpgrades(Upgrade.MUFFLING);
                    float volume = 1 - count / (float) Upgrade.MUFFLING.getMax();
                    found.check(sent.contains(SerializationConstants.MUFFLING_COUNT) && volume == (amount == 0 ? 1 : 0)
                            && (boolean) muffled.invoke(copy) == (amount > 0) && (boolean) muffled.invoke(machine) == (amount > 0),
                            "volume " + volume + " with " + amount + " muffling upgrades");
                    menu.setCarried(ItemStack.EMPTY);
                }
                player.closeContainer();
            }
            LogUtils.getLogger().info("MKE_UPGRADE_MUFFLING {} noisy machines, without a sound {}", noisy, silent);
            test.assertTrue(noisy > 60, "Only " + noisy + " noisy machines");
            found.finish(test);
        } finally {
            leave(test, player);
        }
    }

    /** The upgrade cannot be made any more. RetiredSpeedUpgradeTest covers installed ones, for three machines. */
    @GameTest(template = "phase2", batch = "utilityUpgradeSpeed", timeoutTicks = 100)
    public static void speedUpgradesCannotBeMadeAndEveryMachineGivesOldOnesBack(GameTestHelper test) throws ReflectiveOperationException {
        var level = test.getLevel();
        var player = InnovationEquipmentTest.player(test);
        var found = new Findings();
        int returned = 0;
        try {
            for (var holder : level.getRecipeManager().getRecipes()) {
                var result = holder.value().getResultItem(level.registryAccess());
                found.check(!isUpgrade(result, Upgrade.SPEED), "the recipe " + holder.id() + " makes speed upgrades");
            }
            for (var block : BuiltInRegistries.BLOCK) {
                var machine = place(test, block);
                if (machine == null || !machine.supportsUpgrades() || !MachineUpgrades.supportsSpeed(machine)) continue;
                found.subject = BuiltInRegistries.BLOCK.getKey(block).toString();
                var saved = machine.saveWithFullMetadata(level.registryAccess());
                var upgrades = new CompoundTag();
                Upgrade.saveMap(new EnumMap<>(Map.of(Upgrade.SPEED, 8)), upgrades);
                saved.put(SerializationConstants.COMPONENT_UPGRADE, upgrades);
                machine = (TileEntityMekanism) BlockEntity.loadStatic(machine.getBlockPos(), machine.getBlockState(), saved, level.registryAccess());
                level.setBlockEntity(machine);
                player.getInventory().clearContent();
                for (int visit = 0; visit < 2; visit++) {
                    open(player, machine);
                    player.closeContainer();
                    found.check(carried(player, Upgrade.SPEED) == 8, "visit " + visit + " hands back " + carried(player, Upgrade.SPEED) + " of 8 old speed upgrades");
                }
                found.check(MachineUpgrades.speed(machine) == 1, "runs at x" + MachineUpgrades.speed(machine));
                returned++;
            }
            LogUtils.getLogger().info("MKE_UPGRADE_SPEED {} machines gave their old speed upgrades back", returned);
            test.assertTrue(returned > 60, "Only " + returned + " machines");
            found.finish(test);
        } finally {
            leave(test, player);
        }
    }

    private static TileEntityMekanism place(GameTestHelper test, Block block) {
        var pos = test.absolutePos(POS);
        test.getLevel().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        if (!block.defaultBlockState().hasBlockEntity()) return null;
        test.getLevel().setBlockAndUpdate(pos, block.defaultBlockState());
        return test.getLevel().getBlockEntity(pos) instanceof TileEntityMekanism machine ? machine : null;
    }

    static MekanismTileContainer<?> open(ServerPlayer player, TileEntityMekanism machine) {
        player.setPos(Vec3.atBottomCenterOf(machine.getBlockPos().south(2)));
        player.getInventory().selected = 8;
        return machine.openGui(player).consumesAction() && player.containerMenu instanceof MekanismTileContainer<?> menu ? menu : null;
    }

    private static void click(ServerPlayer player, MekanismTileContainer<?> menu, Upgrade type, boolean single) {
        MachineAugmentControl.handle(player, new MachineAugmentControl.PartClick(menu.containerId, MachineAugmentControl.NATIVE_PART + type.ordinal(), single));
    }

    static void take(ServerPlayer player, MekanismTileContainer<?> menu, Upgrade type) {
        MachineAugmentControl.take(player, new MachineAugmentControl.PartTake(menu.containerId, MachineAugmentControl.NATIVE_PART + type.ordinal()));
    }

    private static void shift(ServerPlayer player, MekanismTileContainer<?> menu, Upgrade type) {
        menu.slots.stream().filter(slot -> slot.container == player.getInventory() && isUpgrade(slot.getItem(), type)).findFirst()
                .ifPresent(slot -> menu.clicked(slot.index, 0, ClickType.QUICK_MOVE, player));
    }

    private static boolean isUpgrade(ItemStack stack, Upgrade type) {
        return stack.is(UpgradeUtils.getStack(type, 1).getItem());
    }

    private static boolean holds(MekanismTileContainer<?> menu, Upgrade type, int amount) {
        return isUpgrade(menu.getCarried(), type) && menu.getCarried().getCount() == amount;
    }

    private static int carried(ServerPlayer player, Upgrade type) {
        return player.getInventory().countItem(UpgradeUtils.getStack(type, 1).getItem());
    }

    private static int inMenu(MekanismTileContainer<?> menu, Upgrade type) {
        return menu.slots.stream().map(Slot::getItem).filter(stack -> isUpgrade(stack, type)).mapToInt(ItemStack::getCount).sum();
    }

    private static void clear(TileEntityMekanism machine, Upgrade type) {
        machine.getInventorySlots(null).stream().filter(slot -> isUpgrade(slot.getStack(), type)).forEach(IInventorySlot::setEmpty);
    }

    private static int installed(TileEntityMekanism machine, Upgrade type) {
        return machine.supportsUpgrades() ? machine.getComponent().getUpgrades(type) : 0;
    }

    private static Map<Upgrade, Integer> installed(TileEntityMekanism machine) {
        var counts = new EnumMap<Upgrade, Integer>(Upgrade.class);
        Arrays.stream(Upgrade.values()).filter(type -> installed(machine, type) > 0).forEach(type -> counts.put(type, installed(machine, type)));
        return counts;
    }

    private static TileEntityMekanism reload(GameTestHelper test, TileEntityMekanism machine) {
        var registries = test.getLevel().registryAccess();
        var restored = (TileEntityMekanism) BlockEntity.loadStatic(machine.getBlockPos(), machine.getBlockState(), machine.saveWithFullMetadata(registries), registries);
        test.getLevel().setBlockEntity(restored);
        return restored;
    }

    private static ItemStack breakByHand(GameTestHelper test, ServerPlayer player, TileEntityMekanism machine) {
        dropped(test).forEach(ItemEntity::discard);
        player.setPos(Vec3.atBottomCenterOf(machine.getBlockPos().south(2)));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.NETHERITE_PICKAXE));
        player.gameMode.destroyBlock(machine.getBlockPos());
        var items = dropped(test);
        var found = items.stream().map(ItemEntity::getItem).filter(stack -> stack.getItem() instanceof BlockItem item && item.getBlock() == machine.getBlockState().getBlock())
                .toList();
        items.forEach(ItemEntity::discard);
        return found.size() == 1 && found.getFirst().getCount() == 1 ? found.getFirst().copy() : ItemStack.EMPTY;
    }

    private static TileEntityMekanism placeByHand(GameTestHelper test, ServerPlayer player, ItemStack stack) {
        var ground = test.absolutePos(POS.below());
        // The digital miner is three blocks wide.
        BlockPos.betweenClosed(ground.offset(-1, 1, -1), ground.offset(1, 2, 1)).forEach(pos -> test.getLevel().removeBlock(pos, false));
        player.setPos(Vec3.atBottomCenterOf(ground.south(5)));
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        player.gameMode.useItemOn(player, test.getLevel(), stack, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(ground).add(0, .5, 0), Direction.UP, ground, false));
        return test.getLevel().getBlockEntity(ground.above()) instanceof TileEntityMekanism machine ? machine : null;
    }

    private static List<ItemEntity> dropped(GameTestHelper test) {
        return test.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(test.absolutePos(POS)).inflate(6));
    }

    private static BlockEntity raise(GameTestHelper test, ServerPlayer player, TileEntityMekanism machine, ItemTierInstaller installer) {
        var pos = machine.getBlockPos();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(installer));
        installer.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false)));
        return test.getLevel().getBlockEntity(pos);
    }

    private static void leave(GameTestHelper test, ServerPlayer player) {
        test.getLevel().setBlockAndUpdate(test.absolutePos(POS), Blocks.AIR.defaultBlockState());
        dropped(test).forEach(ItemEntity::discard);
        test.getLevel().getServer().getPlayerList().remove(player);
    }
}
