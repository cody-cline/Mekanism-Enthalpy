package dev.mekenthalpy.integration.curios;

import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.item.innovation.InnovationItems;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.EntityCapability;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

@EventBusSubscriber(modid = Enthalpy.MOD_ID)
public final class CuriosEquipment {
    private static final EntityCapability<IItemHandler, Void> EQUIPPED = EntityCapability.createVoid(
            ResourceLocation.fromNamespaceAndPath("curios", "item_handler"), IItemHandler.class);

    private CuriosEquipment() {
    }

    public static @Nullable IItemHandler equipped(Player player) {
        return player.getCapability(EQUIPPED);
    }

    @SubscribeEvent
    public static void tickEquipped(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()) {
            return;
        }
        var items = equipped(player);
        if (items == null) {
            return;
        }
        for (int slot = 0; slot < items.getSlots(); slot++) {
            var stack = items.getStackInSlot(slot);
            if (stack.is(InnovationItems.MAGNET)) {
                stack.inventoryTick(player.level(), player, slot, false);
            }
        }
    }
}
