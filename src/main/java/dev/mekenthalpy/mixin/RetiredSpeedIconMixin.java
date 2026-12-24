package dev.mekenthalpy.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import java.util.Arrays;

import mekanism.api.Upgrade;
import mekanism.client.gui.element.custom.GuiSupportedUpgrades;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = GuiSupportedUpgrades.class, remap = false)
abstract class RetiredSpeedIconMixin {
    @Unique
    private static final Upgrade[] mekenthalpy$SHOWN = Arrays.stream(Upgrade.values()).filter(type -> type != Upgrade.SPEED).toArray(Upgrade[]::new);

    @ModifyExpressionValue(method = {"calculateNeededRows", "drawBackground", "updateTooltip"}, at = @At(value = "FIELD",
            target = "Lmekanism/common/util/EnumUtils;UPGRADES:[Lmekanism/api/Upgrade;", opcode = Opcodes.GETSTATIC))
    private static Upgrade[] mekenthalpy$hideSpeed(Upgrade[] all) {
        return mekenthalpy$SHOWN;
    }
}
