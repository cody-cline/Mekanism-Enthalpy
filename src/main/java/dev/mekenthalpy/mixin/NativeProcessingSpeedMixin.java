package dev.mekenthalpy.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.mekenthalpy.integration.mekanism.LaneStats;
import dev.mekenthalpy.integration.mekanism.MekanismMachineSupport;
import java.math.BigDecimal;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.prefab.TileEntityProgressMachine;
import mekanism.common.util.MekanismUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Single machines only. Factories have a speed per lane, which NativeRecipeOperationsMixin gives to each lane's recipe. */
@Mixin(value = TileEntityProgressMachine.class, remap = false)
abstract class NativeProcessingSpeedMixin {
    @ModifyReturnValue(method = "getTicksRequired", at = @At("RETURN"))
    private int mekenthalpy$applyProcessingBoost(int nativeTicks) {
        var tile = (TileEntityMekanism) (Object) this;
        if (LaneStats.active(tile)) {
            return LaneStats.of(tile).stats(0).processingTicks(nativeTicks);
        }
        // The stock Mekanism menu already synchronizes the effective duration to the client.
        return nativeTicks;
    }

    @ModifyReturnValue(method = "getOperationsPerTick", at = @At("RETURN"))
    private int mekenthalpy$applyProcessingOperations(int nativeOperations) {
        var tile = (TileEntityMekanism) (Object) this;
        if (!LaneStats.active(tile)) {
            return nativeOperations;
        }
        var stats = LaneStats.of(tile).stats(0);
        if (stats.processingBoost().time().compareTo(BigDecimal.ONE) == 0) {
            return nativeOperations;
        }
        int baseTicks = MekanismMachineSupport.nativeProcessingBaseTicks(tile);
        double nativeTicks = MekanismUtils.getTicksD(tile, baseTicks);
        return stats.processingOperations(nativeTicks, nativeOperations);
    }
}
