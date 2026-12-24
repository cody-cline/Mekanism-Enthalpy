package dev.mekenthalpy.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.mekenthalpy.integration.mekanism.LaneStats;
import dev.mekenthalpy.integration.mekanism.MekanismMachineSupport;
import mekanism.common.inventory.container.MekanismContainer;
import mekanism.common.inventory.container.sync.SyncableInt;
import mekanism.common.tile.factory.TileEntityFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lanes can run at different speeds, so each progress bar needs its own duration. */
@Mixin(value = TileEntityFactory.class, remap = false)
abstract class NativeFactoryProgressMixin {
    @Unique private int[] mekenthalpy$clientTicks;
    @Shadow public abstract int getTicksRequired();

    @Inject(method = "addContainerTrackers", at = @At("TAIL"))
    private void mekenthalpy$trackLaneTicks(MekanismContainer menu, CallbackInfo callback) {
        var factory = (TileEntityFactory<?>) (Object) this;
        int lanes = factory.tier.processes;
        mekenthalpy$clientTicks = new int[lanes];
        for (int line = 0; line < lanes; line++) {
            int lane = line;
            menu.track(SyncableInt.create(() -> mekenthalpy$laneTicks(lane), ticks -> mekenthalpy$clientTicks[lane] = ticks));
        }
    }

    @ModifyExpressionValue(method = "getScaledProgress", at = @At(value = "FIELD",
            target = "Lmekanism/common/tile/factory/TileEntityFactory;ticksRequired:I"))
    private int mekenthalpy$laneDuration(int shared, @Local(argsOnly = true, ordinal = 1) int lane) {
        return mekenthalpy$laneTicks(lane);
    }

    @Unique
    private int mekenthalpy$laneTicks(int lane) {
        var factory = (TileEntityFactory<?>) (Object) this;
        if (LaneStats.active(factory) && MekanismMachineSupport.supportsProcessingBoost(factory)) return LaneStats.of(factory).ticks(lane);
        return mekenthalpy$clientTicks != null && mekenthalpy$clientTicks[lane] > 0 && factory.getLevel() != null && factory.getLevel().isClientSide()
                ? mekenthalpy$clientTicks[lane] : getTicksRequired();
    }
}
