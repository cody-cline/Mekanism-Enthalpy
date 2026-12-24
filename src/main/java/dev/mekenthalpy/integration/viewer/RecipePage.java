package dev.mekenthalpy.integration.viewer;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import mekanism.common.util.text.EnergyDisplay;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.crafting.TagFluidIngredient;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;

public record RecipePage(ResourceLocation id, List<Slot> slots, List<Supplier<Component>> lines) {
    private static final int CERTAIN = 10_000;
    public Component lineText(int index) {
        return lines.get(index).get();
    }

    public enum Role { INPUT, CATALYST, OUTPUT }

    // Keep the machine's consumption rules separate from how a viewer renders each ingredient.
    public enum PatternUse { NORMAL, SETUP, RECOVER_SEED, SKIP }

    /** @param chance below one when the whole stack may not drop */
    public record Slot(Role role, List<ItemStack> items, List<FluidStack> fluids, Function<ItemStack, List<Component>> tooltip,
                List<FluidStack> otherFluids, PatternUse patternUse, float chance) {
        Slot(Role role, List<ItemStack> items, List<FluidStack> fluids, Function<ItemStack, List<Component>> tooltip,
                List<FluidStack> otherFluids) {
            this(role, items, fluids, tooltip, otherFluids, PatternUse.NORMAL, 1);
        }

        Slot(Role role, List<ItemStack> items, List<FluidStack> fluids, Function<ItemStack, List<Component>> tooltip) {
            this(role, items, fluids, tooltip, List.of());
        }
    }

    /** The same whole-stack roll is shown on the recipe and in the two-step preview. */
    static Component yieldText(ItemStack stack, int weight) {
        int guaranteed = (weight / CERTAIN) * stack.getCount();
        int fraction = weight % CERTAIN;
        if (fraction == 0) return Component.literal("×" + guaranteed);
        String chance = BigDecimal.valueOf(fraction, 2).stripTrailingZeros().toPlainString();
        return guaranteed == 0 ? Component.translatable("mekenthalpy.jei.yield_chance", chance, stack.getCount())
                : Component.translatable("mekenthalpy.jei.yield_extra", guaranteed, chance, stack.getCount());
    }

    static final class Builder {
        private final ResourceLocation id;
        private final List<Slot> slots = new ArrayList<>();
        private final List<Supplier<Component>> lines = new ArrayList<>();
        private boolean missingInput;
        private boolean exclusiveOutputs;

        Builder(ResourceLocation id) {
            this.id = id;
        }

        Builder input(SizedIngredient input) {
            return input(input, null);
        }

        Builder input(SizedIngredient input, Component tooltip) {
            return items(Role.INPUT, List.of(input.getItems()), tooltip);
        }

        Builder input(List<ItemStack> input) {
            return items(Role.INPUT, input, null);
        }

        Builder input(Ingredient input) {
            return input(List.of(input.getItems()));
        }

        Builder input(SizedFluidIngredient input) {
            return input(input, null);
        }

        Builder input(SizedFluidIngredient input, Component tooltip) {
            var options = List.of(input.getFluids());
            // A viewer can render a blank slot when a tag cycles to a flowing variant.
            // Keep it searchable, but show its source when both are valid inputs.
            var hidden = options.stream().filter(s -> !s.isEmpty() && s.getFluid() instanceof FlowingFluid f
                  && f != f.getSource() && options.stream().anyMatch(other -> other.getFluid() == f.getSource()
                  && other.getComponents().equals(s.getComponents()) && other.getAmount() == s.getAmount())).toList();
            if (hidden.isEmpty()) return fluids(Role.INPUT, options, tooltip);
            var visible = options.stream().filter(s -> !s.isEmpty() && !hidden.contains(s)).map(FluidStack::copy).toList();
            slots.add(new Slot(Role.INPUT, List.of(), visible, fixedTooltip(tooltip),
                  hidden.stream().map(FluidStack::copy).toList()));
            return this;
        }

        Builder irrigation(SizedFluidIngredient input) {
            if (input.ingredient() instanceof TagFluidIngredient tag && tag.tag().equals(FluidTags.WATER)) {
                var options = List.of(input.getFluids());
                var water = options.stream().filter(s -> s.getFluid() == Fluids.WATER).findFirst();
                if (water.isPresent()) {
                    var other = options.stream().filter(s -> !s.isEmpty() && s.getFluid() != Fluids.WATER).map(FluidStack::copy).toList();
                    var tip = other.stream().anyMatch(s -> s.getFluid() != Fluids.FLOWING_WATER)
                            ? Component.translatable("mekenthalpy.jei.organic_water_tag") : null;
                    slots.add(new Slot(Role.INPUT, List.of(), List.of(water.get().copy()), fixedTooltip(tip), other));
                    return this;
                }
            }
            return input(input);
        }

        Builder input(FluidStack input) {
            return input(input, null);
        }

        Builder input(FluidStack input, Component tooltip) {
            return fluids(Role.INPUT, List.of(input), tooltip);
        }

        private Builder fluids(Role role, List<FluidStack> input, Component tooltip) {
            var visible = input.stream().filter(stack -> !stack.isEmpty()).map(FluidStack::copy).toList();
            missingInput |= role != Role.OUTPUT && visible.isEmpty();
            slots.add(new Slot(role, List.of(), visible, fixedTooltip(tooltip)));
            return this;
        }

        Builder condition(List<ItemStack> blocks, Component tooltip) {
            return items(Role.CATALYST, blocks, tooltip);
        }

        Builder condition(FluidStack fluid, Component tooltip) {
            return fluids(Role.CATALYST, List.of(fluid), tooltip);
        }

        Builder exclusiveOutputs() {
            exclusiveOutputs = true;
            return this;
        }

        Builder optionalCatalyst(List<ItemStack> options, Function<ItemStack, List<Component>> tooltip) {
            return options.isEmpty() ? this : itemsWithTooltip(Role.CATALYST, options, tooltip, PatternUse.SKIP);
        }

        Builder catalyst(Ingredient catalyst) {
            return items(Role.CATALYST, List.of(catalyst.getItems()), Component.translatable("mekenthalpy.jei.reused"));
        }

        Builder recoverableSeed(SizedIngredient seed) {
            // Ordinary processing consumes it. The ME template needs seed recovery to avoid
            // depending on its own output; keep the normal input role for other uses.
            return itemsWithTooltip(Role.INPUT, List.of(seed.getItems()), null, PatternUse.RECOVER_SEED);
        }

        Builder retainedInput(SizedIngredient ingredient) {
            return items(Role.CATALYST, List.of(ingredient.getItems()), Component.translatable("mekenthalpy.jei.reused"));
        }

        Builder output(ItemStack output) {
            return output(output, CERTAIN);
        }

        Builder output(ItemStack output, Component tooltip) {
            return output.isEmpty() ? this : items(Role.OUTPUT, List.of(output), tooltip);
        }

        Builder output(ItemStack output, Component tooltip, float chance) {
            return itemsWithTooltip(Role.OUTPUT, List.of(output), fixedTooltip(tooltip), PatternUse.NORMAL, chance);
        }

        Builder outputDetails(ItemStack output, Supplier<List<Component>> tooltip) {
            return itemsWithTooltip(Role.OUTPUT, List.of(output), ignored -> tooltip.get());
        }

        Builder output(ItemStack output, int weight) {
            if (weight <= 0 || output.isEmpty()) {
                return this;
            }
            // A successful roll awards the whole stack. Match the machine's fixed portion and one fractional roll.
            int amount = output.getCount();
            int guaranteed = (weight / CERTAIN) * amount;
            int fraction = weight % CERTAIN;
            if (fraction == 0) {
                return output(output.copyWithCount(guaranteed), null);
            }
            return itemsWithTooltip(Role.OUTPUT, List.of(guaranteed == 0 ? output : output.copyWithCount(guaranteed)),
                    fixedTooltip(yieldText(output, weight)), guaranteed == 0 ? PatternUse.SKIP : PatternUse.NORMAL,
                    guaranteed == 0 ? fraction / (float) CERTAIN : 1);
        }

        Builder output(FluidStack output) {
            if (!output.isEmpty()) {
                return fluids(Role.OUTPUT, List.of(output), null);
            }
            return this;
        }

        private Builder items(Role role, List<ItemStack> options, Component tooltip) {
            return itemsWithTooltip(role, options, fixedTooltip(tooltip));
        }

        private Builder itemsWithTooltip(Role role, List<ItemStack> options, Function<ItemStack, List<Component>> tooltip) {
            return itemsWithTooltip(role, options, tooltip, role == Role.CATALYST ? PatternUse.SETUP : PatternUse.NORMAL);
        }

        private Builder itemsWithTooltip(Role role, List<ItemStack> options, Function<ItemStack, List<Component>> tooltip,
                PatternUse use) {
            return itemsWithTooltip(role, options, tooltip, use, 1);
        }

        private Builder itemsWithTooltip(Role role, List<ItemStack> options, Function<ItemStack, List<Component>> tooltip,
                PatternUse use, float chance) {
            var items = options.stream().filter(stack -> !stack.isEmpty()).map(ItemStack::copy).toList();
            missingInput |= role != Role.OUTPUT && items.isEmpty();
            slots.add(new Slot(role, items, List.of(), tooltip, List.of(),
                    exclusiveOutputs && role == Role.OUTPUT ? PatternUse.SKIP : use, chance));
            return this;
        }

        private static Function<ItemStack, List<Component>> fixedTooltip(Component tooltip) {
            return tooltip == null ? null : ignored -> List.of(tooltip);
        }

        Builder line(String key, Object... args) {
            var text = Component.translatable("mekenthalpy.jei." + key, args);
            lines.add(() -> text);
            return this;
        }

        Builder work(int ticks, int energyPerTick) {
            return workTotal(ticks, (long) ticks * energyPerTick);
        }

        Builder workTotal(int ticks, long energy) {
            lines.add(() -> Component.translatable("mekenthalpy.jei.work", ticks, EnergyDisplay.of(energy).getTextComponent()));
            return this;
        }

        Builder experience(int hundredths) {
            if (hundredths > 0) {
                line("experience", BigDecimal.valueOf(hundredths, 2).stripTrailingZeros().toPlainString());
            }
            return this;
        }

        void addTo(List<RecipePage> pages) {
            if (!missingInput) {
                pages.add(new RecipePage(id, List.copyOf(slots), List.copyOf(lines)));
            }
        }
    }
}
