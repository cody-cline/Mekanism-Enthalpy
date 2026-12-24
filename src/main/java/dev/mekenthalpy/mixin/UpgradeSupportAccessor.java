package dev.mekenthalpy.mixin;

import java.util.Set;
import mekanism.api.Upgrade;
import mekanism.common.block.attribute.AttributeUpgradeSupport;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Reads the declared upgrades, including the speed upgrade that the public accessor no longer reports. */
@Mixin(value = AttributeUpgradeSupport.class, remap = false)
public interface UpgradeSupportAccessor {
    @Accessor("supportedUpgrades")
    Set<Upgrade> mekenthalpy$declaredUpgrades();
}
