package dev.mekenthalpy.recipe;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

/** The server and recipe viewer use the same sorted recipes and the same two-stage eligibility rules. */
public record SolidRecipeLink<T>(T target, SolidProcessingRecipe products) {
    @Nullable
    public static <T> SolidRecipeLink<T> find(List<T> recipes, T source, Function<T, SolidProcessingRecipe> value) {
        var first = value.apply(source);
        if (!first.kind().hasSecondary() || first.resumeOnly() || first.itemYields().isPresent()
                || first.primary().isEmpty() || first.primary().getCount() != 1) return null;
        for (var target : recipes) {
            var second = value.apply(target);
            if (target == source || second.resumeOnly() || !second.input().test(first.primary())) continue;
            // Follow the first matching recipe and never skip an incompatible route to get another result.
            if (second.kind() != first.kind() || second.primary().isEmpty() || second.input().count() != 1
                    || first.secondary().isPresent() && (second.secondary().isPresent() || second.itemYields().isPresent())
                    || first.input().ingredient().test(second.primary())) return null;
            var liquid = first.liquid().or(second::liquid);
            if (first.liquid().isPresent() && second.liquid().isPresent()) {
                var a = first.liquid().get();
                var b = second.liquid().get();
                if (!FluidStack.isSameFluidSameComponents(a, b) || a.getAmount() + b.getAmount() > SolidProcessingRecipe.TANK_CAPACITY) return null;
                liquid = Optional.of(a.copyWithAmount(a.getAmount() + b.getAmount()));
            }
            // This describes output slots only. The two original recipes remain authoritative for time and energy.
            var products = new SolidProcessingRecipe(first.kind(), first.input(), second.primary(),
                    first.secondary().or(second::secondary), liquid, Optional.empty(), Optional.empty(), Optional.empty(),
                    first.ticks(), first.energyPerTick(), first.experienceHundredths() + second.experienceHundredths(),
                    second.itemYields(), false);
            return new SolidRecipeLink<>(target, products);
        }
        return null;
    }
}
