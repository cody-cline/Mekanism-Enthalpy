package dev.mekenthalpy.upgrade;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.mekenthalpy.integration.mekanism.MekanismMachineSupport;
import dev.mekenthalpy.integration.mekanism.NativeItemFactory;
import dev.mekenthalpy.mixin.NativeFactoryTimingAccessor;
import dev.mekenthalpy.mixin.NativeProgressTimingAccessor;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import mekanism.common.content.blocktype.FactoryType;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.factory.TileEntityFactory;
import mekanism.common.tile.prefab.TileEntityProgressMachine;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Paid native ticks carried by a dismantled processor. A different input cannot claim the saved work.
 */
public record NativeFactoryWork(ResourceLocation family, List<Lane> lanes, Optional<ItemStack> secondary,
                                MachineUpgrades.LaneBoosts boost) {
    static final Codec<NativeFactoryWork> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.fieldOf("family").forGetter(NativeFactoryWork::family),
            Lane.CODEC.listOf(1, 9).fieldOf("lanes").forGetter(NativeFactoryWork::lanes),
            ItemStack.SINGLE_ITEM_CODEC.optionalFieldOf("secondary").forGetter(NativeFactoryWork::secondary),
            MachineUpgrades.LaneBoosts.CODEC.optionalFieldOf("boost", MachineUpgrades.LaneBoosts.NONE).forGetter(NativeFactoryWork::boost)
    ).apply(i, NativeFactoryWork::new));

    public record Lane(int index, int ticks, ItemStack input) {
        private static final Codec<Lane> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(0, 8).fieldOf("line").forGetter(Lane::index),
                Codec.intRange(1, Integer.MAX_VALUE).fieldOf("ticks").forGetter(Lane::ticks),
                ItemStack.SINGLE_ITEM_CODEC.fieldOf("input").forGetter(Lane::input)
        ).apply(i, Lane::new));
    }

    public static boolean hasPaidWork(TileEntityMekanism tile) {
        return MekanismMachineSupport.hasPaidProcessing(tile) && NativeItemFactory.of(tile.getBlockState()) != null;
    }

    public static void save(TileEntityMekanism tile, ItemStack drop) {
        var layout = NativeItemFactory.of(tile.getBlockState());
        if (layout == null) return;
        var slots = tile.getInventorySlots(null);
        var lanes = new ArrayList<Lane>();
        for (int line = 0; line < layout.lines(); line++) {
            int ticks = tile instanceof TileEntityFactory<?> factory ? factory.getProgress(line) : ((TileEntityProgressMachine<?>) tile).getOperatingTicks();
            var input = slots.get(layout.input(line)).getStack();
            if (ticks > 0 && !input.isEmpty()) lanes.add(new Lane(line, ticks, input.copyWithCount(1)));
        }
        if (lanes.isEmpty()) return;
        ItemStack extra = layout.type() == FactoryType.COMBINING ? slots.get(layout.secondary()).getStack() : ItemStack.EMPTY;
        var boost = tile.getExistingDataOrNull(MachineUpgrades.PROCESSING_PROFILE);
        drop.set(MachineUpgrades.FACTORY_WORK, new NativeFactoryWork(layout.type().getBaseBlock().getId(), List.copyOf(lanes),
                extra.isEmpty() ? Optional.empty() : Optional.of(extra.copyWithCount(1)), boost == null ? MachineUpgrades.LaneBoosts.NONE : boost));
    }

    public static void restore(TileEntityMekanism tile, DataComponentMap input) {
        var work = input.get(MachineUpgrades.FACTORY_WORK.get());
        if (work == null) return;
        tile.setComponents(tile.components().filter(type -> type != MachineUpgrades.FACTORY_WORK.get()));
        var layout = NativeItemFactory.of(tile.getBlockState());
        if (layout == null || !layout.type().getBaseBlock().getId().equals(work.family)) return;
        var slots = tile.getInventorySlots(null);
        if (layout.type() == FactoryType.COMBINING &&
                !ItemStack.isSameItemSameComponents(work.secondary.orElse(ItemStack.EMPTY), slots.get(layout.secondary()).getStack()))
            return;
        boolean restored = false;
        for (var lane : work.lanes) {
            if (lane.index >= layout.lines() || !ItemStack.isSameItemSameComponents(lane.input, slots.get(layout.input(lane.index)).getStack()))
                continue;
            if (tile instanceof NativeFactoryTimingAccessor factory)
                factory.mekenthalpy$laneProgress()[lane.index] = lane.ticks;
            else ((NativeProgressTimingAccessor) tile).mekenthalpy$restoreProgress(lane.ticks);
            restored = true;
        }
        if (restored && !work.boost.isEmpty())
            tile.setData(MachineUpgrades.PROCESSING_PROFILE, work.boost);
    }
}
