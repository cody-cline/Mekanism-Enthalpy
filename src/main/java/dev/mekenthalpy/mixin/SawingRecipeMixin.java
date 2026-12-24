package dev.mekenthalpy.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.mekenthalpy.integration.mekanism.RecoverySawingCache;
import dev.mekenthalpy.recipe.ReclaimingSawingRecipe;
import java.util.function.BooleanSupplier;
import mekanism.api.recipes.SawmillRecipe;
import mekanism.api.recipes.SawmillRecipe.ChanceOutput;
import mekanism.api.recipes.cache.OneInputCachedRecipe;
import mekanism.api.recipes.inputs.IInputHandler;
import mekanism.api.recipes.outputs.IOutputHandler;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.factory.TileEntitySawingFactory;
import mekanism.common.tile.machine.TileEntityPrecisionSawmill;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = {TileEntityPrecisionSawmill.class, TileEntitySawingFactory.class}, remap = false)
abstract class SawingRecipeMixin {
    @WrapOperation(
            method = "createNewCachedRecipe(Lmekanism/api/recipes/SawmillRecipe;I)Lmekanism/api/recipes/cache/CachedRecipe;",
            at = @At(value = "INVOKE",
                    target = "Lmekanism/api/recipes/cache/OneInputCachedRecipe;sawing(Lmekanism/api/recipes/SawmillRecipe;Ljava/util/function/BooleanSupplier;Lmekanism/api/recipes/inputs/IInputHandler;Lmekanism/api/recipes/outputs/IOutputHandler;)Lmekanism/api/recipes/cache/OneInputCachedRecipe;")
    )
    private OneInputCachedRecipe<ItemStack, ChanceOutput, SawmillRecipe> mekenthalpy$recoverSawingOffcuts(
            SawmillRecipe recipe, BooleanSupplier recheckAllErrors, IInputHandler<ItemStack> inputHandler,
            IOutputHandler<ChanceOutput> outputHandler,
            Operation<OneInputCachedRecipe<ItemStack, ChanceOutput, SawmillRecipe>> original) {
        var tile = (TileEntityMekanism) (Object) this;
        if (recipe instanceof ReclaimingSawingRecipe reclaiming) {
            return new RecoverySawingCache(tile, reclaiming, recheckAllErrors, inputHandler, outputHandler);
        }
        return original.call(recipe, recheckAllErrors, inputHandler, RecoverySawingCache.sawingOutput(outputHandler));
    }
}
