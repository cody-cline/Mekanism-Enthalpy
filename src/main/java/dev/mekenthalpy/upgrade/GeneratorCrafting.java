package dev.mekenthalpy.upgrade;

import dev.mekenthalpy.integration.mekanism.MekanismMachineSupport;
import dev.mekenthalpy.integration.mekanism.GeneratorUpgradeData;
import dev.mekenthalpy.integration.mekanism.NativeGenerator;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import mekanism.common.attachments.containers.energy.AttachedEnergy;
import mekanism.common.attachments.containers.item.AttachedItems;
import mekanism.common.block.prefab.BlockTile;
import mekanism.common.registries.MekanismDataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.level.block.Block;

public final class GeneratorCrafting {
    private static final TagKey<Block> GENERATORS = TagKey.create(Registries.BLOCK, ResourceLocation.parse("mekenthalpy:mekanism_generators"));

    private GeneratorCrafting() {
    }

    public static ItemStack preserve(CraftingInput input, ItemStack output) {
        if (!(output.getItem() instanceof BlockItem product) || !(product.getBlock() instanceof BlockTile<?, ?> block)) return output;
        var id = BuiltInRegistries.BLOCK.getKey(block);
        // The registered addon families can retain dormant parts even when a pack removes their eligibility tag.
        if (!block.defaultBlockState().is(GENERATORS) && !GeneratorUpgradeData.isTieredFamily(block.defaultBlockState())
                && !isCompressedWind(id)
                && !(id.getPath().endsWith("_generator") && id.getNamespace().equals("mekmm"))) return output;
        var productState = MachineUpgrades.carriedState(output);
        var preset = productState == null ? InstalledUpgrades.EMPTY : productState.installed();
        var component = preset.component();
        var sockets = new ArrayList<>(preset.augments());
        int occupied = 0;
        for (var socket : sockets) occupied |= 1 << socket.index();
        long reserve = productState == null ? 0 : productState.energyReserve();
        long incoming = 0;
        Component donorName = null;
        boolean conflictingNames = false;
        for (int i = 0; i < input.size(); i++) {
            var source = input.getItem(i);
            if (source.getItem() instanceof BlockItem named && source.has(DataComponents.CUSTOM_NAME) && named.getBlock().defaultBlockState().is(GENERATORS)) {
                var name = source.get(DataComponents.CUSTOM_NAME);
                if (donorName == null) donorName = name;
                else if (!donorName.equals(name)) conflictingNames = true;
            }
            var carried = MachineUpgrades.carriedState(source);
            if (carried != null) {
                if (!(source.getItem() instanceof BlockItem donor) || !(donor.getBlock() instanceof BlockTile<?, ?> donorBlock)
                        || !(donorBlock.newBlockEntity(BlockPos.ZERO, donorBlock.defaultBlockState()) instanceof NativeGenerator)) return ItemStack.EMPTY;
                if (!carried.installed().speed().isEmpty()) return ItemStack.EMPTY;
                if (carried.installed().component().isPresent()) {
                    if (component.isPresent()) return ItemStack.EMPTY;
                    component = carried.installed().component();
                }
                for (var socket : carried.installed().augments()) {
                    int mask = 1 << socket.index();
                    if ((occupied & mask) != 0) return ItemStack.EMPTY;
                    occupied |= mask;
                    sockets.add(socket);
                }
                if (carried.energyReserve() > Long.MAX_VALUE - reserve) return ItemStack.EMPTY;
                reserve += carried.energyReserve();
            }
            var charge = source.get(MekanismDataComponents.ATTACHED_ENERGY);
            if (charge != null) {
                for (long energy : charge.containers()) {
                    if (energy > Long.MAX_VALUE - incoming) return ItemStack.EMPTY;
                    incoming += energy;
                }
            }
        }
        if (!conflictingNames && donorName != null && !output.has(DataComponents.CUSTOM_NAME)) output.set(DataComponents.CUSTOM_NAME, donorName);
        var installed = new InstalledUpgrades(component, sockets, preset.speed());
        if (installed.isEmpty() && incoming == 0 && reserve == 0) return output;
        if (output.getCount() != 1) return ItemStack.EMPTY;
        if (GeneratorUpgradeData.isCreative(block.defaultBlockState())) {
            return installed.isEmpty() && reserve == 0 ? output : ItemStack.EMPTY;
        }
        var host = block.newBlockEntity(BlockPos.ZERO, block.defaultBlockState());
        if (!(host instanceof NativeGenerator)) return output;
        var buffer = MekanismMachineSupport.firstEnergy(host);
        if (buffer == null) return ItemStack.EMPTY;
        var existing = output.get(MekanismDataComponents.ATTACHED_ENERGY);
        if (existing != null && existing.containers().size() == 1) incoming = Math.max(incoming, existing.containers().getFirst());
        if (reserve > Long.MAX_VALUE - incoming) return ItemStack.EMPTY;
        long total = incoming + reserve;
        long nativeLimit = buffer.getMaxEnergy();
        var level = MachineUpgrades.currentRulesLevel();
        if (total > nativeLimit && (installed.component().isEmpty() ||
                level != null && total > MachineUpgrades.stats(level, host, installed).energyCapacity(nativeLimit))) return ItemStack.EMPTY;
        long nativeCharge = Math.min(total, nativeLimit);
        if (nativeCharge > 0) output.set(MekanismDataComponents.ATTACHED_ENERGY, new AttachedEnergy(List.of(nativeCharge)));
        MachineUpgrades.updateCarried(output, installed, total - nativeCharge, BigDecimal.ONE);
        return output;
    }

    public static ItemStack protectSolarRecycling(CraftingInput input, ItemStack output) {
        if (output.getCount() > 1 && output.getItem() instanceof BlockItem product
                && GeneratorUpgradeData.isAdvancedSolar(BuiltInRegistries.BLOCK.getKey(product.getBlock()))) {
            for (int slot = 0; slot < input.size(); slot++) {
                var source = input.getItem(slot);
                var carried = MachineUpgrades.carriedState(source);
                if (source.getItem() instanceof BlockItem donor
                        && GeneratorUpgradeData.isAdvancedSolar(BuiltInRegistries.BLOCK.getKey(donor.getBlock()))
                        && carried != null && (!carried.installed().isEmpty() || carried.energyReserve() > 0)) {
                    // A stack of recycled panels cannot carry a single copy of the original panel's parts or reserve.
                    return ItemStack.EMPTY;
                }
            }
        }
        return output;
    }

    public static ItemStack preserveWindCompression(CraftingInput input, ItemStack output) {
        if (!(output.getItem() instanceof BlockItem item) || !isCompressedWind(BuiltInRegistries.BLOCK.getKey(item.getBlock()))) {
            return output;
        }
        ItemStack battery = ItemStack.EMPTY;
        for (int slot = 0; slot < input.size(); slot++) {
            var source = input.getItem(slot);
            if (!(source.getItem() instanceof BlockItem donor)) continue;
            var donorId = BuiltInRegistries.BLOCK.getKey(donor.getBlock());
            if (!isCompressedWind(donorId) && !donorId.equals(ResourceLocation.parse("mekanismgenerators:wind_generator"))) continue;
            var inventory = source.get(MekanismDataComponents.ATTACHED_ITEMS);
            if (inventory == null) continue;
            for (var stack : inventory.containers()) {
                if (!stack.isEmpty()) {
                    // A compressed wind generator has one battery slot.
                    if (!battery.isEmpty()) return ItemStack.EMPTY;
                    battery = stack;
                }
            }
        }
        var preserved = preserve(input, output);
        if (!preserved.isEmpty() && !battery.isEmpty()) {
            preserved.set(MekanismDataComponents.ATTACHED_ITEMS, new AttachedItems(List.of(battery.copy())));
        }
        return preserved;
    }

    private static boolean isCompressedWind(ResourceLocation id) {
        return id.getNamespace().equals("compactmekanismmachines") && id.getPath().startsWith("compressed_wind_generator_x");
    }
}
