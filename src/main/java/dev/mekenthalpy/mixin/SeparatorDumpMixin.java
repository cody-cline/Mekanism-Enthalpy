package dev.mekenthalpy.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.mekenthalpy.integration.mekanism.MeSingleMachine;
import mekanism.common.tile.machine.TileEntityElectrolyticSeparator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = TileEntityElectrolyticSeparator.class, remap = false)
abstract class SeparatorDumpMixin {
    @Shadow private long dumpRate;

    @ModifyExpressionValue(method = "handleTank", at = @At(value = "FIELD",
            target = "Lmekanism/common/tile/machine/TileEntityElectrolyticSeparator;dumpRate:J"))
    private long mekenthalpy$dumpRate(long nativeRate) {
        return nativeRate * MeSingleMachine.operations((TileEntityElectrolyticSeparator) (Object) this, 1);
    }

    @ModifyExpressionValue(method = "handleTank", at = @At(value = "INVOKE",
            target = "Lmekanism/common/config/value/CachedLongValue;get()J"))
    private long mekenthalpy$excessRate(long nativeRate) {
        int operations = MeSingleMachine.operations((TileEntityElectrolyticSeparator) (Object) this, 1);
        return operations == 1 ? nativeRate : Math.max(nativeRate, dumpRate * operations);
    }
}
