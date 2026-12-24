package dev.mekenthalpy.machine;

import dev.mekenthalpy.Enthalpy;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.energy.IEnergyContainer;
import mekanism.api.security.IItemSecurityUtils;
import mekanism.common.integration.energy.EnergyCompatUtils;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Charge the actual carried stack and debit only the energy accepted after conversion. */
public final class PlayerCharging {
    private static final TagKey<Item> RECEIVERS = TagKey.create(Registries.ITEM,
          ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, "wireless_receivers"));

    public static long transfer(ServerPlayer player, IEnergyContainer bank, long budget) {
        if (!player.isAlive() || player.isSpectator() || budget <= 0) return 0;
        var inventory = player.getInventory();
        int size = inventory.getContainerSize();
        long spent = 0;
        for (int offset = 0; offset < size && spent < budget; offset++) {
            int index = Math.floorMod(player.tickCount + offset, size);
            ItemStack stack = inventory.getItem(index);
            if (stack.getCount() != 1 || !stack.is(RECEIVERS)
                  || !IItemSecurityUtils.INSTANCE.canAccess(player, stack)) continue;
            var target = EnergyCompatUtils.getStrictEnergyHandler(stack);
            if (target == null) continue;
            long offer = Math.min(bank.getEnergy(), budget - spent);
            if (offer <= 0) break;
            long accepted = offer - target.insertEnergy(offer, Action.SIMULATE);
            if (accepted <= 0 || accepted > offer || target.insertEnergy(accepted, Action.SIMULATE) != 0) continue;
            long paid = bank.extract(accepted, Action.EXECUTE, AutomationType.INTERNAL);
            long refund = Math.clamp(target.insertEnergy(paid, Action.EXECUTE), 0L, paid);
            if (refund > 0) bank.insert(refund, Action.EXECUTE, AutomationType.INTERNAL);
            spent += paid - refund;
        }
        if (spent > 0) inventory.setChanged();
        return spent;
    }

    private PlayerCharging() {}
}
