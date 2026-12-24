package dev.mekenthalpy.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.mekenthalpy.client.MachineAugmentWindow;
import dev.mekenthalpy.menu.MachineAugmentControl;
import mekanism.client.gui.GuiMekanism;
import mekanism.client.gui.GuiMekanismTile;
import mekanism.common.inventory.container.tile.MekanismTileContainer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GuiMekanismTile.class, remap = false)
abstract class MachineAugmentScreenMixin extends GuiMekanism<MekanismTileContainer<?>> {
    protected MachineAugmentScreenMixin(MekanismTileContainer<?> menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    // Our window lists Mekanism's upgrades too, so its own tab would be a duplicate.
    @ModifyExpressionValue(method = "addGenericTabs", at = @At(value = "INVOKE",
            target = "Lmekanism/common/tile/base/TileEntityMekanism;supportsUpgrades()Z"))
    private boolean mekenthalpy$hideUpgradeTab(boolean supported) {
        return supported && ((MachineAugmentControl.MenuView) getMenu()).mekenthalpy$parts() == null;
    }

    @Inject(method = "addGenericTabs", at = @At("TAIL"))
    private void mekenthalpy$addPartsTab(CallbackInfo callback) {
        var menu = getMenu();
        var parts = ((MachineAugmentControl.MenuView) menu).mekenthalpy$parts();
        if (parts != null) {
            addRenderableWidget(MachineAugmentWindow.tab(this, menu, parts));
        }
    }
}
