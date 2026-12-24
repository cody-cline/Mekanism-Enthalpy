package dev.mekenthalpy.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.mekenthalpy.item.portable.ExperienceCrystalItem;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ExperienceOrb.class)
abstract class ExperienceCrystalPickupMixin {
    @WrapOperation(method = "playerTouch", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;giveExperiencePoints(I)V"))
    private void mekenthalpy$collectAfterMending(Player player, int points, Operation<Void> original) {
        int remaining = ExperienceCrystalItem.collectRemaining(player, points);
        if (remaining > 0) {
            original.call(player, remaining);
        }
    }
}
