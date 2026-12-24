package dev.mekenthalpy.item;

import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public interface AugmentableEquipment extends HardenableEquipment {
    enum AugmentType { ENERGY, AREA, ITEM_FILTER }

    boolean supportsAugment(AugmentType type);

    @Nullable EquipmentAugment installedAugment(ItemStack stack);

    void fitAugment(ItemStack stack, EquipmentAugment augment);

    boolean removeAugment(ItemStack stack);

    default int augmentSlots() {
        return 1;
    }

    default @Nullable EquipmentAugment installedAugment(ItemStack stack, int slot) {
        return slot == 0 ? installedAugment(stack) : null;
    }

    default void fitAugment(ItemStack stack, int slot, EquipmentAugment augment) {
        if (slot != 0) {
            throw new IndexOutOfBoundsException(slot);
        }
        fitAugment(stack, augment);
    }

    default boolean removeAugment(ItemStack stack, int slot) {
        return slot == 0 && removeAugment(stack);
    }

    default ItemStack augmentPart(ItemStack stack, int slot) {
        var augment = installedAugment(stack, slot);
        return augment == null ? ItemStack.EMPTY : augment.part().copy();
    }

    default ItemStack augmentPart(ItemStack stack) {
        return augmentPart(stack, 0);
    }
}
