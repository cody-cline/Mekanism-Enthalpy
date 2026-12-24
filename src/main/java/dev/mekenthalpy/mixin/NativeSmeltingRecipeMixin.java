package dev.mekenthalpy.mixin;

import dev.mekenthalpy.recipe.NativeSmeltingRecipe;
import mekanism.api.recipes.ItemStackToItemStackRecipe;
import mekanism.api.recipes.cache.CachedRecipe;
import mekanism.common.tile.factory.TileEntityItemStackToItemStackFactory;
import mekanism.common.tile.prefab.TileEntityElectricMachine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = {TileEntityElectricMachine.class, TileEntityItemStackToItemStackFactory.class}, remap = false)
abstract class NativeSmeltingRecipeMixin {
    @Inject(method = "createNewCachedRecipe(Lmekanism/api/recipes/ItemStackToItemStackRecipe;I)Lmekanism/api/recipes/cache/CachedRecipe;",
            at = @At("RETURN"))
    private void mekenthalpy$setSmeltingCost(ItemStackToItemStackRecipe recipe, int index,
                                            CallbackInfoReturnable<CachedRecipe<ItemStackToItemStackRecipe>> result) {
        if (recipe instanceof NativeSmeltingRecipe smelting) {
            var energy = (Object) this instanceof TileEntityElectricMachine machine ? machine.getEnergyContainer()
                    : ((TileEntityItemStackToItemStackFactory) (Object) this).getEnergyContainer();
            int multiplier = smelting.energyMultiplier();
            result.getReturnValue().setEnergyRequirements(
                    () -> Math.min(energy.getEnergyPerTick(), Long.MAX_VALUE / multiplier) * multiplier, energy);
        }
    }
}
