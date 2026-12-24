package dev.mekenthalpy.upgrade;

import dev.mekenthalpy.integration.mekanism.NativeItemFactory;

import java.math.BigDecimal;
import java.util.List;

import mekanism.api.Upgrade;
import mekanism.common.attachments.containers.energy.AttachedEnergy;
import mekanism.common.block.attribute.Attribute;
import mekanism.common.block.attribute.AttributeEnergy;
import mekanism.common.block.prefab.BlockTile;
import mekanism.common.registries.MekanismDataComponents;
import mekanism.common.util.MekanismUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;

/**
 * Carries the centre machine through a native one-tier factory recipe. Mekanism processes the other ingredients.
 */
public final class NativeItemFactoryCrafting {
    private NativeItemFactoryCrafting() {
    }

    public static boolean isUpgrade(ItemStack source, ItemStack output) {
        if (source.isEmpty() || source.isComponentsPatchEmpty() || !(source.getItem() instanceof BlockItem old)
                || !(output.getItem() instanceof BlockItem product)) return false;
        var from = NativeItemFactory.of(old.getBlock().defaultBlockState());
        return from != null && from.upgradesTo(NativeItemFactory.of(product.getBlock().defaultBlockState()));
    }

    public static boolean prepare(ItemStack source, ItemStack output) {
        if (output.getCount() != 1 || source.has(DataComponents.BLOCK_ENTITY_DATA) || output.has(DataComponents.BLOCK_ENTITY_DATA)
                || source.has(MachineUpgrades.FACTORY_WORK) && output.has(MachineUpgrades.FACTORY_WORK)) return false;
        var from = NativeItemFactory.of(((BlockItem) source.getItem()).getBlock().defaultBlockState());
        var to = NativeItemFactory.of(((BlockItem) output.getItem()).getBlock().defaultBlockState());
        if (!from.transferInventory(source, output, to)) return false;
        copy(source, output, DataComponents.CUSTOM_NAME);
        copy(source, output, MekanismDataComponents.SIDE_CONFIG.get());
        copy(source, output, MekanismDataComponents.EJECTOR.get());
        copy(source, output, MekanismDataComponents.REDSTONE_CONTROL.get());
        copy(source, output, MekanismDataComponents.SORTING.get());
        copy(source, output, MachineUpgrades.FACTORY_WORK.get());
        return true;
    }

    private static <T> void copy(ItemStack source, ItemStack output, DataComponentType<T> type) {
        var value = source.get(type);
        if (value != null) output.set(type, value);
    }

    /** Every other recipe that uses up a machine. The parts move along with it, or it can't be crafted until they are taken out. */
    public static ItemStack finishMachine(CraftingInput input, ItemStack output) {
        if (output.isEmpty() || MachineUpgrades.carriedState(output) != null
                || input.items().stream().allMatch(item -> MachineUpgrades.carriedState(item) == null)) return output;
        var center = input.width() == 3 && input.height() == 3 ? input.getItem(1, 1) : ItemStack.EMPTY;
        var host = MachineUpgrades.carriedHost(output);
        if (MachineUpgrades.carriedState(center) == null || host == null
                || !Attribute.has(host.getBlockState(), AttributeEnergy.class)) return ItemStack.EMPTY;
        return finish(input, center, output);
    }

    public static ItemStack finish(CraftingInput input, ItemStack source, ItemStack output) {
        if (output.isEmpty()) return output;
        var parts = MachineUpgrades.carriedState(source);
        var preset = MachineUpgrades.carriedState(output);
        if (parts != null && preset != null) return ItemStack.EMPTY;
        if (parts == null) parts = preset;
        long incoming = 0, own = 0;
        for (int i = 0; i < input.size(); i++) {
            var ingredient = input.getItem(i);
            if (i != 4 && (MachineUpgrades.carriedState(ingredient) != null || ingredient.has(MachineUpgrades.FACTORY_WORK)))
                return ItemStack.EMPTY;
            var charge = ingredient.get(MekanismDataComponents.ATTACHED_ENERGY);
            if (charge != null) {
                for (long value : charge.containers()) {
                    if (value > Long.MAX_VALUE - incoming) return ItemStack.EMPTY;
                    incoming += value;
                    if (i == 4) own += value;
                }
            }
        }
        var existing = output.get(MekanismDataComponents.ATTACHED_ENERGY);
        if (existing != null && existing.size() == 1) incoming = Math.max(incoming, existing.get(0));
        long reserve = parts == null ? 0 : parts.energyReserve();
        if (reserve > Long.MAX_VALUE - incoming) return ItemStack.EMPTY;
        long total = incoming + reserve;
        // A fast machine can hold more than its parts alone allow. Its own charge always moves along.
        boolean extra = total > own + reserve;
        var block = (BlockTile<?, ?>) ((BlockItem) output.getItem()).getBlock();
        var upgrades = output.get(MekanismDataComponents.UPGRADES);
        long nativeLimit = MekanismUtils.getMaxEnergy(upgrades == null ? 0 : upgrades.getUpgradeCount(Upgrade.ENERGY),
                Attribute.getOrThrow(block.defaultBlockState().getBlockHolder(), AttributeEnergy.class).getStorage());
        var installed = parts == null ? InstalledUpgrades.EMPTY : parts.installed();
        if (total > nativeLimit) {
            if (installed.component().isEmpty() && installed.speed().isEmpty()) return ItemStack.EMPTY;
            var level = MachineUpgrades.currentRulesLevel();
            if (level != null) {
                var destination = block.newBlockEntity(BlockPos.ZERO, block.defaultBlockState());
                if (destination == null || extra && total > MachineUpgrades.stats(level, destination, installed).energyCapacity(nativeLimit))
                    return ItemStack.EMPTY;
            }
        }
        long charge = Math.min(nativeLimit, total);
        if (charge > 0) output.set(MekanismDataComponents.ATTACHED_ENERGY, new AttachedEnergy(List.of(charge)));
        MachineUpgrades.updateCarried(output, installed, total - charge, BigDecimal.ONE);
        return output;
    }
}
