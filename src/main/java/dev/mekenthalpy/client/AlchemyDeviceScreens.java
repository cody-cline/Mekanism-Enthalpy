package dev.mekenthalpy.client;

import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.machine.AlchemyDeviceBlocks;
import dev.mekenthalpy.machine.PotionDiffuserTile;
import mekanism.client.gui.GuiConfigurableTile;
import mekanism.client.gui.element.gauge.GaugeType;
import mekanism.common.inventory.container.tile.MekanismTileContainer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = Enthalpy.MOD_ID, value = Dist.CLIENT)
public final class AlchemyDeviceScreens {
    @SubscribeEvent
    public static void register(RegisterMenuScreensEvent event) {
        event.register(AlchemyDeviceBlocks.DIFFUSER_MENU.get(), DiffuserScreen::new);
    }

    private static final class DiffuserScreen extends GuiConfigurableTile<PotionDiffuserTile, MekanismTileContainer<PotionDiffuserTile>> {
        private DiffuserScreen(MekanismTileContainer<PotionDiffuserTile> menu, Inventory inventory, Component title) {
            super(menu, inventory, title);
            dynamicSlots = true;
        }

        @Override
        protected void addGuiElements() {
            super.addGuiElements();
            addRenderableWidget(new FluidTankGauge(tile::potion, () -> tile.getFluidTanks(null), GaugeType.SMALL_MED, this, 57, 19));
        }

        @Override
        protected void drawForegroundText(GuiGraphics graphics, int mouseX, int mouseY) {
            renderTitleText(graphics);
            renderInventoryText(graphics);
            super.drawForegroundText(graphics, mouseX, mouseY);
        }
    }
}
