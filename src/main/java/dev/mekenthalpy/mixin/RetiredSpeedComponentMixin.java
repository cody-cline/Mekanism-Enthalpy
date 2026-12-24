package dev.mekenthalpy.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.mekenthalpy.upgrade.RetiredSpeedUpgrades;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import mekanism.api.Upgrade;
import mekanism.common.inventory.slot.UpgradeInventorySlot;
import mekanism.common.item.interfaces.IUpgradeItem;
import mekanism.common.tile.component.TileComponentUpgrade;
import mekanism.common.util.UpgradeUtils;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = TileComponentUpgrade.class, remap = false)
abstract class RetiredSpeedComponentMixin implements RetiredSpeedUpgrades.Holder {
    @Shadow
    @Final
    private Map<Upgrade, Integer> upgrades;
    @Shadow
    @Final
    private UpgradeInventorySlot upgradeSlot;
    @Shadow
    @Final
    private UpgradeInventorySlot upgradeOutputSlot;

    // Pumps, QIO blocks and multi-operation machines read the raw count without checking for support.
    @ModifyReturnValue(method = "getUpgrades", at = @At("RETURN"))
    private int mekenthalpy$ignoreSpeed(int installed, Upgrade upgrade) {
        return upgrade == Upgrade.SPEED ? 0 : installed;
    }

    @ModifyReturnValue(method = "getInstalledTypes", at = @At("RETURN"))
    private Set<Upgrade> mekenthalpy$hideSpeed(Set<Upgrade> installed) {
        if (!installed.contains(Upgrade.SPEED)) return installed;
        var visible = EnumSet.copyOf(installed);
        visible.remove(Upgrade.SPEED);
        return visible;
    }

    // The count above reads as zero, so installing another would overwrite the ones still waiting to be returned.
    @Inject(method = "addUpgrades(Lmekanism/api/Upgrade;II)I", at = @At("HEAD"), cancellable = true)
    private void mekenthalpy$refuseSpeed(Upgrade upgrade, int installed, int available, CallbackInfoReturnable<Integer> callback) {
        if (upgrade == Upgrade.SPEED) callback.setReturnValue(0);
    }

    @Override
    public List<ItemStack> mekenthalpy$takeSpeedUpgrades() {
        var taken = new ArrayList<ItemStack>();
        // No recalculation: Speed already counts as zero, so removing it changes nothing.
        Integer installed = upgrades.remove(Upgrade.SPEED);
        for (int left = installed == null ? 0 : installed; left > 0; ) {
            var stack = UpgradeUtils.getStack(Upgrade.SPEED, 1);
            stack.setCount(Math.min(left, stack.getMaxStackSize()));
            left -= stack.getCount();
            taken.add(stack);
        }
        for (var slot : List.of(upgradeSlot, upgradeOutputSlot)) {
            var stack = slot.getStack();
            if (stack.getItem() instanceof IUpgradeItem item && item.getUpgradeType(stack) == Upgrade.SPEED) {
                taken.add(stack.copy());
                slot.setEmpty();
            }
        }
        return taken;
    }
}
