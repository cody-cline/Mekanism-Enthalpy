package dev.mekenthalpy.client;

import dev.mekenthalpy.machine.OrganicInfuserTile;
import mekanism.client.SpecialColors;
import mekanism.client.gui.IGuiWrapper;
import mekanism.client.gui.element.GuiInsetElement;
import mekanism.client.render.MekanismRenderer;
import mekanism.common.util.MekanismUtils;
import mekanism.common.util.MekanismUtils.ResourceType;
import mekanism.common.util.text.BooleanStateDisplay.OnOff;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/** Same look and size as Mekanism's auto-sort tab, and placed right below it on a factory. */
final class SeedRecyclingTab extends GuiInsetElement<OrganicInfuserTile> {
    private static final int ICON = 14;
    private final Runnable toggle;

    SeedRecyclingTab(IGuiWrapper gui, OrganicInfuserTile tile, Runnable toggle) {
        super(MekanismUtils.getResource(ResourceType.GUI_BUTTON, "round_robin.png"), gui, tile, -26, tile.lineCount() > 1 ? 99 : 62, 35, 18, true);
        this.toggle = toggle;
        setTooltip(Tooltip.create(Component.translatable("menu.mekenthalpy.seed_recycling").append("\n")
                .append(Component.translatable("menu.mekenthalpy.seed_recycling_info"))));
    }

    @Override
    protected void drawBackgroundOverlay(GuiGraphics graphics) {
        int inset = (innerWidth - ICON) / 2;
        graphics.blit(getOverlay(), getButtonX() + inset, getButtonY() + inset, 0, 0, ICON, ICON, ICON, ICON);
    }

    @Override
    public void drawBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        super.drawBackground(graphics, mouseX, mouseY, partialTicks);
        drawScrollingString(graphics, OnOff.of(dataSource.isRecycling()).getTextComponent(), 0, 24, TextAlignment.CENTER, titleTextColor(), 3, false);
    }

    @Override
    protected void colorTab(GuiGraphics graphics) {
        MekanismRenderer.color(graphics, SpecialColors.TAB_FACTORY_SORT);
    }

    @Override
    public void onClick(double mouseX, double mouseY, int button) {
        toggle.run();
    }
}
