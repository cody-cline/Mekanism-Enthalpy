package dev.mekenthalpy.mixin;

import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import mekanism.api.recipes.cache.CachedRecipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = CachedRecipe.class, remap = false)
public interface NativeRecipeOperationsAccessor {
    @Accessor("baselineMaxOperations")
    IntSupplier mekenthalpy$baselineOperations();

    @Accessor("perTickEnergy")
    void mekenthalpy$setEnergyPerTick(LongSupplier energy);

    @Accessor("operatingTicks")
    void mekenthalpy$setOperatingTicks(int ticks);
}
