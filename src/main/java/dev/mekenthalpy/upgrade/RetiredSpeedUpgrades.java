package dev.mekenthalpy.upgrade;

import dev.mekenthalpy.Enthalpy;

import java.util.ArrayList;
import java.util.List;

import mekanism.common.registries.MekanismItems;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/**
 * Mekanism's Speed upgrade stays registered so older saves load, but it has no effect and machines hand it back.
 */
@EventBusSubscriber(modid = Enthalpy.MOD_ID)
public final class RetiredSpeedUpgrades {
    private RetiredSpeedUpgrades() {
    }

    /** Added to Mekanism's upgrade component by a mixin. */
    public interface Holder {
        /** Removes and returns every Speed upgrade, both installed and waiting in the two upgrade slots. */
        List<ItemStack> mekenthalpy$takeSpeedUpgrades();
    }

    public static void giveBack(TileEntityMekanism tile, Player player) {
        // Automation can discard what it is handed, so the upgrades wait for a real player.
        if (!tile.supportsUpgrades() || player.isFakePlayer()) return;
        var returned = new ArrayList<>(((Holder) tile.getComponent()).mekenthalpy$takeSpeedUpgrades());
        var surplus = MachineUpgrades.takeSurplusAmplifiers(tile);
        if (!surplus.isEmpty()) returned.add(surplus);
        if (returned.isEmpty()) return;
        tile.markForSave();
        for (var stack : returned) {
            ItemHandlerHelper.giveItemToPlayer(player, stack);
        }
    }

    // JEI and EMI build their item lists from the creative tabs.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void hide(BuildCreativeModeTabContentsEvent event) {
        event.remove(MekanismItems.SPEED_UPGRADE.asStack(), CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
    }
}
