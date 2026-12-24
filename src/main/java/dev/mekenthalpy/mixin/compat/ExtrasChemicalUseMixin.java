package dev.mekenthalpy.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.mekenthalpy.integration.mekanism.LaneStats;
import mekanism.common.tile.base.TileEntityMekanism;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** These factories have their own chemical counter, so NativeChemicalUseMixin does not reach them. */
@Pseudo
@Mixin(targets = "com.jerry.mekextras.common.tile.factory.TileEntityExtraItemStackChemicalToItemStackFactory", remap = false)
abstract class ExtrasChemicalUseMixin {
    @WrapOperation(method = {"lambda$new$0", "lambda$new$1"}, require = 0, at = @At(value = "INVOKE",
            target = "Lmekanism/common/util/StatUtils;inversePoisson(D)I"))
    private int mekenthalpy$chemicalUse(double nativeMean, Operation<Integer> original) {
        var tile = (TileEntityMekanism) (Object) this;
        return LaneStats.boosted(tile, 0) ? LaneStats.of(tile).averageChemicalUse() : original.call(nativeMean);
    }
}
