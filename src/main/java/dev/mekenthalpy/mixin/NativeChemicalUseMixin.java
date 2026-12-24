package dev.mekenthalpy.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.mekenthalpy.integration.mekanism.LaneStats;
import mekanism.api.recipes.cache.ItemStackConstantChemicalToObjectCachedRecipe.ChemicalUsageMultiplier;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.factory.TileEntityItemStackChemicalToItemStackFactory;
import mekanism.common.tile.machine.TileEntityChemicalDissolutionChamber;
import mekanism.common.tile.prefab.TileEntityAdvancedElectricMachine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = {TileEntityAdvancedElectricMachine.class, TileEntityChemicalDissolutionChamber.class,
        TileEntityItemStackChemicalToItemStackFactory.class}, remap = false)
abstract class NativeChemicalUseMixin {
    @ModifyExpressionValue(method = {
            "createNewCachedRecipe(Lmekanism/api/recipes/ItemStackChemicalToItemStackRecipe;I)Lmekanism/api/recipes/cache/CachedRecipe;",
            "createNewCachedRecipe(Lmekanism/api/recipes/ChemicalDissolutionRecipe;I)Lmekanism/api/recipes/cache/CachedRecipe;"}, at = {
            @At(value = "FIELD", target = "Lmekanism/common/tile/prefab/TileEntityAdvancedElectricMachine;gasUsageMultiplier:Lmekanism/api/recipes/cache/ItemStackConstantChemicalToObjectCachedRecipe$ChemicalUsageMultiplier;"),
            @At(value = "FIELD", target = "Lmekanism/common/tile/machine/TileEntityChemicalDissolutionChamber;injectUsageMultiplier:Lmekanism/api/recipes/cache/ItemStackConstantChemicalToObjectCachedRecipe$ChemicalUsageMultiplier;"),
            @At(value = "FIELD", target = "Lmekanism/common/tile/factory/TileEntityItemStackChemicalToItemStackFactory;chemicalUsageMultiplier:Lmekanism/api/recipes/cache/ItemStackConstantChemicalToObjectCachedRecipe$ChemicalUsageMultiplier;")})
    private ChemicalUsageMultiplier mekenthalpy$laneChemicalUse(ChemicalUsageMultiplier nativeUse, @Local(argsOnly = true) int lane) {
        return LaneStats.chemicalUse((TileEntityMekanism) (Object) this, lane, nativeUse);
    }
}
