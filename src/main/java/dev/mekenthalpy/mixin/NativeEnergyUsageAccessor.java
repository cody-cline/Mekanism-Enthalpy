package dev.mekenthalpy.mixin;

import mekanism.common.capabilities.energy.MachineEnergyContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The usage with only Mekanism's own upgrades applied. The public getter also counts the speed of the first lane. */
@Mixin(value = MachineEnergyContainer.class, remap = false)
public interface NativeEnergyUsageAccessor {
    @Accessor("currentEnergyPerTick")
    long mekenthalpy$nativeUsage();
}
