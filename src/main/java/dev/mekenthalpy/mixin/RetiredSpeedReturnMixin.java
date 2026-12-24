package dev.mekenthalpy.mixin;

import dev.mekenthalpy.upgrade.RetiredSpeedUpgrades;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = TileEntityMekanism.class, remap = false)
abstract class RetiredSpeedReturnMixin {
    // Past the security check and every case where the click does something other than open the machine.
    @Inject(method = "openGui", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;openMenu(Lnet/minecraft/world/MenuProvider;Ljava/util/function/Consumer;)Ljava/util/OptionalInt;"))
    private void mekenthalpy$returnSpeedUpgrades(Player player, CallbackInfoReturnable<InteractionResult> callback) {
        RetiredSpeedUpgrades.giveBack((TileEntityMekanism) (Object) this, player);
    }
}
