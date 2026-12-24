package dev.mekenthalpy.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import java.util.EnumSet;
import java.util.Set;

import mekanism.api.Upgrade;
import mekanism.common.block.attribute.AttributeUpgradeSupport;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The attribute itself keeps Speed: blocks without it have no upgrade component, and would drop saved upgrades. */
@Mixin(value = AttributeUpgradeSupport.class, remap = false)
abstract class RetiredSpeedSupportMixin {
    @ModifyReturnValue(method = "supportedUpgrades", at = @At("RETURN"))
    private Set<Upgrade> mekenthalpy$withoutSpeed(Set<Upgrade> supported) {
        if (!supported.contains(Upgrade.SPEED)) return supported;
        var remaining = EnumSet.copyOf(supported);
        remaining.remove(Upgrade.SPEED);
        return remaining;
    }
}
