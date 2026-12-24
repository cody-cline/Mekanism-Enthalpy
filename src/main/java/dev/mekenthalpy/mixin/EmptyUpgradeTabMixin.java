package dev.mekenthalpy.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import mekanism.client.gui.GuiMekanismTile;
import mekanism.common.tile.base.TileEntityMekanism;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = GuiMekanismTile.class, remap = false)
abstract class EmptyUpgradeTabMixin {
    @Shadow
    @Final
    protected TileEntityMekanism tile;

    // Machines that only took Speed have nothing left to install.
    @ModifyExpressionValue(method = "addGenericTabs", at = @At(value = "INVOKE",
            target = "Lmekanism/common/tile/base/TileEntityMekanism;supportsUpgrades()Z"))
    private boolean mekenthalpy$hideEmptyTab(boolean supported) {
        return supported && !tile.getComponent().getSupportedTypes().isEmpty();
    }
}
