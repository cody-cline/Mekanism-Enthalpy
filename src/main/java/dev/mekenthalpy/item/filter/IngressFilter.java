package dev.mekenthalpy.item.filter;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

public record IngressFilter(List<ItemStack> items, List<FluidStack> fluids, int flags) {
    public static final int SAMPLES = 15;
    public static final int ALLOW = 1;
    public static final int EXACT = 2;
    public static final IngressFilter OPEN = new IngressFilter(List.of(), List.of(), 0);
    public static final Codec<IngressFilter> CODEC = RecordCodecBuilder.create(builder -> builder.group(
            ItemStack.OPTIONAL_CODEC.listOf(0, SAMPLES).optionalFieldOf("items", List.of()).forGetter(IngressFilter::items),
            FluidStack.OPTIONAL_CODEC.listOf(0, SAMPLES).optionalFieldOf("fluids", List.of()).forGetter(IngressFilter::fluids),
            Codec.intRange(0, ALLOW | EXACT).optionalFieldOf("flags", 0).forGetter(IngressFilter::flags)
    ).apply(builder, IngressFilter::new));

    public enum Kind { ITEM, FLUID }

    // ItemStack and FluidStack use identity equality. Cards must compare by sample
    // value after a network round trip or a machine is dismantled and placed again.
    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof IngressFilter f) || flags != f.flags || items.size() != f.items.size()
              || fluids.size() != f.fluids.size()) return false;
        for (int i = 0; i < items.size(); i++) {
            if (!ItemStack.matches(items.get(i), f.items.get(i))) return false;
        }
        for (int i = 0; i < fluids.size(); i++) {
            if (!FluidStack.isSameFluidSameComponents(fluids.get(i), f.fluids.get(i))) return false;
        }
        return true;
    }

    @Override
    public int hashCode() {
        int hash = flags;
        for (var stack : items) hash = 31 * hash + ItemStack.hashItemAndComponents(stack);
        for (var stack : fluids) hash = 31 * hash + Objects.hash(stack.getFluid(), stack.getComponents());
        return hash;
    }

    public IngressFilter {
        items = items.stream().map(stack -> stack.copyWithCount(1)).toList();
        fluids = fluids.stream().map(stack -> stack.copyWithAmount(1)).toList();
    }

    public boolean admits(ItemStack stack) {
        boolean exact = (flags & EXACT) != 0;
        boolean matches = items.stream().anyMatch(sample -> !sample.isEmpty() && (exact
                ? ItemStack.isSameItemSameComponents(sample, stack) : ItemStack.isSameItem(sample, stack)));
        return ((flags & ALLOW) != 0) == matches;
    }

    public boolean admits(FluidStack stack) {
        boolean exact = (flags & EXACT) != 0;
        boolean matches = fluids.stream().anyMatch(sample -> !sample.isEmpty() && (exact
                ? FluidStack.isSameFluidSameComponents(sample, stack) : sample.is(stack.getFluid())));
        return ((flags & ALLOW) != 0) == matches;
    }

    public ItemStack item(int slot) {
        return slot < items.size() ? items.get(slot).copy() : ItemStack.EMPTY;
    }

    public FluidStack fluid(int slot) {
        return slot < fluids.size() ? fluids.get(slot).copy() : FluidStack.EMPTY;
    }

    public IngressFilter withItem(int slot, ItemStack stack) {
        return new IngressFilter(replace(items, slot, stack, ItemStack.EMPTY), fluids, flags);
    }

    public IngressFilter withFluid(int slot, FluidStack stack) {
        return new IngressFilter(items, replace(fluids, slot, stack, FluidStack.EMPTY), flags);
    }

    public IngressFilter withFlags(int flags) {
        return new IngressFilter(items, fluids, flags);
    }

    @Override
    public List<ItemStack> items() {
        return items.stream().map(ItemStack::copy).toList();
    }

    @Override
    public List<FluidStack> fluids() {
        return fluids.stream().map(FluidStack::copy).toList();
    }

    private static <T> List<T> replace(List<T> previous, int slot, T sample, T empty) {
        Objects.checkIndex(slot, SAMPLES);
        var values = new ArrayList<>(previous);
        while (values.size() <= slot) {
            values.add(empty);
        }
        values.set(slot, sample);
        return values;
    }
}
