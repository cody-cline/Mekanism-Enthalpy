package dev.mekenthalpy.mixin.compat;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.mekenthalpy.integration.mekanism.DelayedMachine;
import mekanism.common.tile.machine.TileEntityFormulaicAssemblicator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = TileEntityFormulaicAssemblicator.class, remap = false)
abstract class MeAssemblyTimingMixin implements DelayedMachine {
    @Shadow private int ticksRequired;
    @Shadow private int operatingTicks;
    @Shadow private int pulseOperations;
    @Shadow private boolean usedEnergy;
    @Shadow private boolean doSingleCraft() {
        throw new AssertionError("Mixin shadow not applied");
    }

    @Override
    public int mekenthalpy$nativeDelay() {
        return ticksRequired;
    }

    // The assemblicator reads the field directly when crafting and uses a getter for menu sync.
    @ModifyExpressionValue(method = {"onUpdateServer", "getTicksRequired"}, at = @At(value = "FIELD",
            target = "Lmekanism/common/tile/machine/TileEntityFormulaicAssemblicator;ticksRequired:I"))
    private int mekenthalpy$assemblyDuration(int ticks) {
        return DelayedMachine.delay((TileEntityFormulaicAssemblicator) (Object) this, ticks);
    }

    // Mekanism crafts in the tick after the last paid one. A fast assemblicator would lose half its speed to that.
    @ModifyReturnValue(method = "onUpdateServer", at = @At("RETURN"))
    private boolean mekenthalpy$craftInPaidTick(boolean sendUpdatePacket) {
        var tile = (TileEntityFormulaicAssemblicator) (Object) this;
        if (usedEnergy && DelayedMachine.speed(tile, ticksRequired) > 1
                && operatingTicks >= DelayedMachine.delay(tile, ticksRequired) && doSingleCraft()) {
            operatingTicks = 0;
            if (pulseOperations > 0) {
                pulseOperations--;
            }
        }
        return sendUpdatePacket;
    }
}
