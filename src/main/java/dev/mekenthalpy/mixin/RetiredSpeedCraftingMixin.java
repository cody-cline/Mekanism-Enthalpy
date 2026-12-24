package dev.mekenthalpy.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import java.util.EnumSet;
import java.util.Set;

import mekanism.api.Upgrade;
import mekanism.common.recipe.upgrade.UpgradesRecipeData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = UpgradesRecipeData.class, remap = false)
abstract class RetiredSpeedCraftingMixin {
    // Mekanism refuses to craft a machine that carries unsupported upgrades. Let old Speed travel to the new machine.
    @ModifyExpressionValue(method = "applyToStack", at = @At(value = "INVOKE",
            target = "Lmekanism/common/block/attribute/AttributeUpgradeSupport;supportedUpgrades()Ljava/util/Set;"))
    private Set<Upgrade> mekenthalpy$carrySpeed(Set<Upgrade> supported) {
        var carried = EnumSet.of(Upgrade.SPEED);
        carried.addAll(supported);
        return carried;
    }
}
