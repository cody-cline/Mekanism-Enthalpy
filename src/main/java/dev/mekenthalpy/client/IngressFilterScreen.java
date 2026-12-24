package dev.mekenthalpy.client;

import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.item.filter.IngressFilter;
import dev.mekenthalpy.menu.IngressFilterMenu;
import mekanism.client.gui.GuiMekanism;
import mekanism.client.gui.element.GuiElement;
import mekanism.client.gui.element.slot.GuiSlot;
import mekanism.client.gui.element.slot.SlotType;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;

@EventBusSubscriber(modid = Enthalpy.MOD_ID, value = Dist.CLIENT)
public final class IngressFilterScreen extends GuiMekanism<IngressFilterMenu> {
    public IngressFilterScreen(IngressFilterMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageHeight = 190;
        inventoryLabelY = 96;
        dynamicSlots = true;
    }

    @SubscribeEvent
    public static void register(RegisterMenuScreensEvent event) {
        event.register(IngressFilterMenu.TYPE.get(), IngressFilterScreen::new);
    }

    @Override
    protected void addGuiElements() {
        super.addGuiElements();
        for (int slot = 0; slot < IngressFilter.SAMPLES; slot++) {
            addRenderableWidget(new FilterControl(slot, 44 + 18 * (slot % 5), 26 + 18 * (slot / 5)));
        }
        addRenderableWidget(new FilterControl(IngressFilterMenu.TOGGLE_LIST, 145, 46));
        addRenderableWidget(new FilterControl(IngressFilterMenu.TOGGLE_EXACT, 145, 64));
    }

    @Override
    protected void drawForegroundText(GuiGraphics graphics, int mouseX, int mouseY) {
        renderTitleText(graphics);
        renderInventoryText(graphics);
    }

    private void send(int button) {
        if (!currentlyQuickCrafting() && minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, button);
        }
    }

    private final class FilterControl extends GuiElement {
        private final int action;

        FilterControl(int action, int x, int y) {
            super(IngressFilterScreen.this, x, y, 18, 18, Component.translatable("menu.mekenthalpy.ingress.sample"));
            this.action = action;
            if (action >= IngressFilter.SAMPLES) setButtonBackground(ButtonBackground.DEFAULT);
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (action >= IngressFilter.SAMPLES) return;
            graphics.blit(SlotType.NORMAL.getTexture(), relativeX, relativeY, 0, 0, width, height, width, height);
        }

        @Override
        public void renderForeground(GuiGraphics graphics, int mouseX, int mouseY) {
            var view = menu.view();
            if (action < IngressFilter.SAMPLES) {
                if (!menu.fluid()) {
                    graphics.renderItem(view.item(action), relativeX + 1, relativeY + 1);
                } else {
                    var sample = view.fluid(action);
                    if (!sample.isEmpty()) {
                        var bucket = sample.getFluid().getBucket();
                        if (bucket == Items.AIR) {
                            int color = IClientFluidTypeExtensions.of(sample.getFluid()).getTintColor(sample);
                            graphics.fill(relativeX + 4, relativeY + 4, relativeX + 14, relativeY + 14, color);
                        } else {
                            graphics.renderItem(new ItemStack(bucket), relativeX + 1, relativeY + 1);
                        }
                    }
                }
                if (isMouseOver(mouseX, mouseY)) {
                    graphics.fill(RenderType.guiOverlay(), relativeX + 1, relativeY + 1, relativeX + 17, relativeY + 17, GuiSlot.DEFAULT_HOVER_COLOR);
                }
                return;
            }
            String icon = action == IngressFilterMenu.TOGGLE_LIST ? (enabled() ? "+" : "−") : (enabled() ? "=" : "~");
            graphics.drawString(font, icon, relativeX + (width - font.width(icon)) / 2, relativeY + 5, activeButtonTextColor(), true);
        }

        private boolean enabled() {
            return (menu.view().flags() & (action == IngressFilterMenu.TOGGLE_LIST ? IngressFilter.ALLOW : IngressFilter.EXACT)) != 0;
        }

        @Override
        public void updateTooltip(int mouseX, int mouseY) {
            Component text;
            if (action < IngressFilter.SAMPLES) {
                text = Component.translatable(menu.fluid() ? "menu.mekenthalpy.ingress.fluid_sample" : "menu.mekenthalpy.ingress.sample");
                var view = menu.view();
                if (menu.fluid() && !view.fluid(action).isEmpty()) {
                    text = view.fluid(action).getHoverName().copy().append("\n").append(text);
                } else if (!menu.fluid() && !view.item(action).isEmpty()) {
                    text = view.item(action).getHoverName().copy().append("\n").append(text);
                }
            } else if (action == IngressFilterMenu.TOGGLE_LIST) {
                text = Component.translatable(enabled() ? "menu.mekenthalpy.filter_allow" : "menu.mekenthalpy.filter_deny");
            } else {
                text = Component.translatable(enabled() ? "menu.mekenthalpy.filter_exact" : "menu.mekenthalpy.filter_base");
            }
            setTooltip(Tooltip.create(text));
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (button == 1 && action < IngressFilter.SAMPLES && isMouseOverCheckWindows(mouseX, mouseY)) {
                send(IngressFilterMenu.CLEAR + action);
                return true;
            }
            return super.mouseClicked(mouseX, mouseY, button);
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            send(action);
        }
    }
}
