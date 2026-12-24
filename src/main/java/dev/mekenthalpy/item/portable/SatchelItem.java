package dev.mekenthalpy.item.portable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.item.AugmentableEquipment;
import dev.mekenthalpy.item.EquipmentAugment;
import dev.mekenthalpy.item.Holding;
import dev.mekenthalpy.item.filter.IngressFilter;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import dev.mekenthalpy.upgrade.MachineUpgrades.InstallResult;
import java.util.List;
import mekanism.api.security.IItemSecurityUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

public final class SatchelItem extends Item implements AugmentableEquipment {
    static final int BASE_SLOTS = 9;
    static final int HARDENED_SLOTS = 18;
    private static final int MAX_SLOTS = 256; // ItemContainerContents slot limit.
    static final int AUTO = 1;
    static final int ALLOW = 2;
    static final int EXACT = 4;
    static final int HARDENED = 8;
    private static final TagKey<Item> BLACKLIST =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, "satchel_blacklist"));
    private static final TagKey<Item> INTEGRALS =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, "satchel_integral_components"));

    SatchelItem() {
        super(new Properties().stacksTo(1));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var bag = player.getItemInHand(hand);
        if (player.isSpectator() || !IItemSecurityUtils.INSTANCE.canAccessOrDisplayError(player, bag)) {
            return InteractionResultHolder.fail(bag);
        }
        boolean filtering = player.isShiftKeyDown();
        var other = player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        if (filtering && other.is(INTEGRALS)) {
            if (level instanceof ServerLevel server) {
                var previous = integralPart(bag);
                if (installIntegral(server, bag, other) != InstallResult.INSTALLED) {
                    return InteractionResultHolder.fail(bag);
                }
                other.consume(1, player);
                if (!previous.isEmpty()) {
                    player.getInventory().placeItemBackInInventory(previous);
                }
                player.displayClientMessage(Component.translatable("message.mekenthalpy.satchel.hardened"), true);
            }
            return InteractionResultHolder.sidedSuccess(bag, level.isClientSide());
        }
        if (player instanceof ServerPlayer serverPlayer) {
            int inventorySlot = hand == InteractionHand.MAIN_HAND ? player.getInventory().selected : Inventory.SLOT_OFFHAND;
            int capacity = size(bag);
            int storedSlots = Math.max(capacity, storedSlots(bag));
            Component title = filtering ? Component.translatable("menu.mekenthalpy.satchel.filter") : bag.getHoverName();
            serverPlayer.openMenu(new SimpleMenuProvider(
                    (id, inventory, owner) -> new SatchelMenu(id, inventory, inventorySlot, capacity, storedSlots, filtering), title), data -> {
                        data.writeVarInt(inventorySlot);
                        data.writeVarInt(capacity);
                        data.writeVarInt(storedSlots);
                        data.writeBoolean(filtering);
                    });
        }
        return InteractionResultHolder.sidedSuccess(bag, level.isClientSide());
    }

    public static int size(ItemStack bag) {
        return Math.min(MAX_SLOTS, Holding.capacity(bag, integralSlots(bag)));
    }

    private static int integralSlots(ItemStack bag) {
        var integral = bag.get(PortableEquipment.SATCHEL_INTEGRAL);
        if (integral != null) {
            return integral.rows() * BASE_SLOTS;
        }
        return bag.getOrDefault(PortableEquipment.SATCHEL_HARDENED, false) ? HARDENED_SLOTS : BASE_SLOTS;
    }

    private static int storedSlots(ItemStack bag) {
        return bag.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).getSlots();
    }

    @Override
    public boolean isEnchantable(ItemStack stack) {
        return stack.is(Holding.CONTAINERS) || super.isEnchantable(stack);
    }

    @Override
    public int getEnchantmentValue() {
        return 10;
    }

    @Override
    public ItemStack integralPart(ItemStack stack) {
        var integral = stack.get(PortableEquipment.SATCHEL_INTEGRAL);
        return integral == null ? AugmentableEquipment.super.integralPart(stack) : integral.part().copy();
    }

    @Override
    public InstallResult installIntegral(ServerLevel level, ItemStack bag, ItemStack source) {
        int rows = source.is(INTEGRALS) ? MachineUpgrades.satchelRows(level, source) : 0;
        if (rows == 0) {
            return InstallResult.WRONG_MACHINE;
        }
        if (rows * BASE_SLOTS <= integralSlots(bag)) {
            return InstallResult.OCCUPIED_SLOT;
        }
        bag.set(PortableEquipment.SATCHEL_INTEGRAL, new Integral(source.copyWithCount(1), rows));
        bag.remove(PortableEquipment.SATCHEL_HARDENED);
        return InstallResult.INSTALLED;
    }

    @Override
    public boolean isHardened(ItemStack stack) {
        return integralSlots(stack) > BASE_SLOTS;
    }

    @Override
    public void setHardened(ItemStack stack, boolean hardened) {
        if (hardened) {
            if (stack.get(PortableEquipment.SATCHEL_INTEGRAL) == null) {
                stack.set(PortableEquipment.SATCHEL_HARDENED, true);
            }
        } else {
            stack.remove(PortableEquipment.SATCHEL_HARDENED);
            stack.remove(PortableEquipment.SATCHEL_INTEGRAL);
        }
    }

    @Override
    public boolean canRemoveHardening(ItemStack stack) {
        return installedAugment(stack) == null && storedSlots(stack) <= Holding.capacity(stack, BASE_SLOTS);
    }

    @Override
    public boolean supportsAugment(AugmentType type) {
        return type == AugmentType.ITEM_FILTER;
    }

    @Override
    public EquipmentAugment installedAugment(ItemStack stack) {
        return stack.get(PortableEquipment.SATCHEL_AUGMENT);
    }

    @Override
    public void fitAugment(ItemStack stack, EquipmentAugment augment) {
        stack.set(PortableEquipment.SATCHEL_AUGMENT, augment);
    }

    @Override
    public boolean removeAugment(ItemStack stack) {
        return stack.remove(PortableEquipment.SATCHEL_AUGMENT) != null;
    }

    static int mode(ItemStack bag) {
        return bag.getOrDefault(PortableEquipment.SATCHEL_MODE, 0);
    }

    static boolean accepts(ItemStack stack) {
        return stack.isEmpty() || (stack.getItem().canFitInsideContainerItems() && !stack.is(BLACKLIST)
                && !stack.is(PortableEquipment.SATCHEL.get()) && !stack.has(DataComponents.CONTAINER)
                && !stack.has(DataComponents.BUNDLE_CONTENTS));
    }

    static SimpleContainer inventory(ItemStack bag, int count, boolean filter) {
        var component = filter ? PortableEquipment.SATCHEL_FILTER.get() : DataComponents.CONTAINER;
        var saved = bag.getOrDefault(component, ItemContainerContents.EMPTY);
        var items = NonNullList.withSize(count, ItemStack.EMPTY);
        saved.copyInto(items);
        var storage = new SimpleContainer(count);
        for (int slot = 0; slot < count; slot++) {
            storage.setItem(slot, items.get(slot));
        }
        storage.addListener(updated -> {
            for (int slot = 0; slot < count; slot++) {
                items.set(slot, updated.getItem(slot));
            }
            var contents = ItemContainerContents.fromItems(items);
            if (contents.equals(ItemContainerContents.EMPTY)) {
                bag.remove(component);
            } else {
                bag.set(component, contents);
            }
        });
        return storage;
    }

    static void collectPickup(ItemEntityPickupEvent.Pre event) {
        var entity = event.getItemEntity();
        var player = event.getPlayer();
        if (player.level().isClientSide() || player.isSpectator() || entity.isRemoved() || event.canPickup().isFalse()
                || entity.hasPickUpDelay() || (entity.getTarget() != null && !entity.getTarget().equals(player.getUUID()))) {
            return;
        }
        var stack = entity.getItem();
        if (stack.isEmpty() || !accepts(stack)) {
            return;
        }
        int originalCount = stack.getCount();
        Item item = stack.getItem();
        var inventory = player.getInventory();
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE && !stack.isEmpty(); slot++) {
            collectInBag(player, inventory.getItem(slot), stack);
        }
        if (!stack.isEmpty()) {
            collectInBag(player, player.getOffhandItem(), stack);
        }
        int collected = originalCount - stack.getCount();
        if (collected > 0) {
            inventory.setChanged();
            player.take(entity, collected);
            player.awardStat(Stats.ITEM_PICKED_UP.get(item), collected);
            if (stack.isEmpty()) {
                // As in vanilla, expose the captured stack to pickup callbacks before discarding the entity.
                stack.setCount(collected);
                entity.discard();
                player.onItemPickup(entity);
                event.setCanPickup(TriState.FALSE);
            }
        }
    }

    private static void collectInBag(Player player, ItemStack bag, ItemStack stack) {
        if (!bag.is(PortableEquipment.SATCHEL.get()) || (mode(bag) & AUTO) == 0
                || !IItemSecurityUtils.INSTANCE.canAccess(player, bag) || !matchesFilter(bag, stack)) {
            return;
        }
        var open = player.containerMenu instanceof SatchelMenu menu ? menu.openStorage(bag) : null;
        int capacity = size(bag);
        var storage = open == null ? inventory(bag, Math.max(capacity, storedSlots(bag)), false) : open;
        ItemStack remainder;
        if (storage.getContainerSize() == capacity) {
            remainder = storage.addItem(stack);
        } else {
            remainder = ItemHandlerHelper.insertItemStacked(new InvWrapper(storage) {
                @Override
                public int getSlots() {
                    return capacity;
                }
            }, stack, false);
        }
        // ItemEntity.playerTouch holds this exact reference for its native pickup pass.
        stack.setCount(remainder.getCount());
    }

    private static boolean matchesFilter(ItemStack bag, ItemStack stack) {
        var augment = EquipmentAugment.filter(integralSlots(bag) > BASE_SLOTS, bag.get(PortableEquipment.SATCHEL_AUGMENT), IngressFilter.Kind.ITEM);
        if (augment != null) {
            return augment.admits(stack);
        }
        int mode = mode(bag);
        var filter = bag.getOrDefault(PortableEquipment.SATCHEL_FILTER, ItemContainerContents.EMPTY);
        boolean match = filter.nonEmptyStream().anyMatch(sample -> (mode & EXACT) == 0
                ? sample.is(stack.getItem()) : ItemStack.isSameItemSameComponents(sample, stack));
        return ((mode & ALLOW) != 0) == match;
    }

    @Override
    public boolean canFitInsideContainerItems() {
        return false;
    }

    @Override
    public void appendHoverText(ItemStack bag, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.mekenthalpy.satchel.capacity", size(bag)).withStyle(ChatFormatting.GRAY));
        if ((mode(bag) & AUTO) != 0) {
            tooltip.add(Component.translatable("tooltip.mekenthalpy.satchel.auto").withStyle(ChatFormatting.GRAY));
        }
        if (IItemSecurityUtils.INSTANCE.getOwnerUUID(bag) != null) {
            IItemSecurityUtils.INSTANCE.addSecurityTooltip(bag, tooltip);
        }
        var integral = integralPart(bag);
        if (!integral.isEmpty()) {
            tooltip.add(integral.getHoverName().copy().withStyle(ChatFormatting.GRAY));
        }
        var part = augmentPart(bag);
        if (!part.isEmpty()) {
            tooltip.add(part.getHoverName().copy().withStyle(ChatFormatting.GRAY));
        }
    }

    record Integral(ItemStack part, int rows) {
        static final Codec<Integral> CODEC = RecordCodecBuilder.create(builder -> builder.group(
                ItemStack.SINGLE_ITEM_CODEC.fieldOf("part").forGetter(Integral::part),
                Codec.intRange(2, 6).fieldOf("rows").forGetter(Integral::rows)
        ).apply(builder, Integral::new));

        @Override
        public boolean equals(Object other) {
            return other instanceof Integral integral && rows == integral.rows && ItemStack.matches(part, integral.part);
        }

        @Override
        public int hashCode() {
            return 31 * rows + ItemStack.hashItemAndComponents(part);
        }
    }
}
