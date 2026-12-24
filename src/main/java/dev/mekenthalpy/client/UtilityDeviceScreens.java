package dev.mekenthalpy.client;

import dev.mekenthalpy.integration.mekanism.EnthalpyEnergyDisplay;
import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.machine.CollectorTile;
import dev.mekenthalpy.machine.FilteredDeviceTile;
import dev.mekenthalpy.machine.FlowRegulatorBlocks;
import dev.mekenthalpy.machine.FlowRegulatorTile;
import dev.mekenthalpy.machine.LogisticsDeviceBlocks;
import dev.mekenthalpy.machine.NullifierTile;
import dev.mekenthalpy.menu.UtilityDeviceMenu;
import mekanism.client.gui.GuiConfigurableTile;
import mekanism.client.gui.element.GuiElement;
import mekanism.client.gui.element.bar.GuiVerticalPowerBar;
import mekanism.client.gui.element.button.MekanismButton;
import mekanism.client.gui.element.gauge.GaugeType;
import mekanism.common.inventory.container.tile.MekanismTileContainer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidStack;

@EventBusSubscriber(modid = Enthalpy.MOD_ID, value = Dist.CLIENT)
public final class UtilityDeviceScreens {
    @SubscribeEvent
    public static void register(RegisterMenuScreensEvent event) {
        event.register(LogisticsDeviceBlocks.COLLECTOR_MENU.get(), CollectorScreen::new);
        event.register(LogisticsDeviceBlocks.NULLIFIER_MENU.get(), NullifierScreen::new);
        event.register(FlowRegulatorBlocks.MENU.get(), RegulatorScreen::new);
    }

    private abstract static class FilterScreen<TILE extends FilteredDeviceTile> extends GuiConfigurableTile<TILE, MekanismTileContainer<TILE>> {
        FilterScreen(MekanismTileContainer<TILE> menu, Inventory owner, Component title) {
            super(menu, owner, title);
            dynamicSlots = true;
        }

        @Override
        protected void drawForegroundText(GuiGraphics graphics, int mouseX, int mouseY) {
            renderTitleText(graphics);
            renderInventoryText(graphics);
            super.drawForegroundText(graphics, mouseX, mouseY);
        }

        final void addControl(int action, int x, int y, int width) {
            addRenderableWidget(new Control(action, x, y, width));
        }

        int fluidSampleIndex(int action) {
            return action >= UtilityDeviceMenu.FLUID_SAMPLE && action < UtilityDeviceMenu.ITEM_MODE
                    ? action - UtilityDeviceMenu.FLUID_SAMPLE : -1;
        }

        int packetButton(int action) {
            return action;
        }

        private boolean allow(int action) {
            return (tile.filterFlags() & (1 << (action - UtilityDeviceMenu.ITEM_MODE))) != 0;
        }

        private final class Control extends GuiElement {
            private final int action;

            private Control(int action, int x, int y, int width) {
                super(FilterScreen.this, x, y, width, 18, Component.empty());
                this.action = action;
            }

            @Override
            public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
                int color = action == UtilityDeviceMenu.DELETE_STAGING ? 0xFF81413E : 0xFF636D72;
                graphics.fill(relativeX, relativeY, relativeX + width, relativeY + height, color);
                int interior = isMouseOver(mouseX, mouseY) ? 0xFFC7CCCF : 0xFFA8AFB3;
                graphics.fill(relativeX + 1, relativeY + 1, relativeX + width - 1, relativeY + height - 1, interior);
            }

            @Override
            public void renderForeground(GuiGraphics graphics, int mouseX, int mouseY) {
                if (action < UtilityDeviceMenu.FLUID_SAMPLE) {
                    graphics.renderItem(tile.filterItem(action), relativeX + 1, relativeY + 1);
                } else if (fluidSampleIndex(action) >= 0) {
                    var sample = fluid();
                    if (!sample.isEmpty()) {
                        var bucket = sample.getFluid().getBucket();
                        if (bucket == Items.AIR) {
                            int tint = IClientFluidTypeExtensions.of(sample.getFluid()).getTintColor(sample);
                            graphics.fill(relativeX + 4, relativeY + 5, relativeX + 14, relativeY + 13, tint);
                        } else {
                            graphics.renderItem(new ItemStack(bucket), relativeX + 1, relativeY + 1);
                        }
                    }
                } else {
                    Component label = switch (action) {
                        case UtilityDeviceMenu.EXACT_MODE -> Component.literal(allow(action) ? "=" : "~");
                        case UtilityDeviceMenu.DELETE_STAGING -> Component.translatable("menu.mekenthalpy.void_staging");
                        case UtilityDeviceMenu.FLOW_PULL -> Component.literal(tile instanceof FlowRegulatorTile regulator
                                && regulator.pulling() ? "←●" : "←○");
                        case UtilityDeviceMenu.FLOW_FILTER_DIRECTION -> Component.literal(directionGlyph((FlowRegulatorTile) tile));
                        default -> Component.literal(allow(action) ? "+" : "−");
                    };
                    graphics.drawString(font, label, relativeX + (width - font.width(label)) / 2, relativeY + 5, 0xFF272D30, false);
                    if (action == UtilityDeviceMenu.FLOW_FILTER_DIRECTION && ((FlowRegulatorTile) tile).redstoneBypassesFilter()) {
                        graphics.fill(relativeX + width - 4, relativeY + 2, relativeX + width - 2, relativeY + 4, 0xFFB16A36);
                    }
                }
            }

            private FluidStack fluid() {
                return tile.filterFluid(fluidSampleIndex(action));
            }

            @Override
            public void updateTooltip(int mouseX, int mouseY) {
                Component text;
                if (action < UtilityDeviceMenu.FLUID_SAMPLE) {
                    text = Component.translatable("menu.mekenthalpy.item_sample");
                } else if (fluidSampleIndex(action) >= 0) {
                    var current = fluid();
                    text = current.isEmpty() ? Component.translatable("menu.mekenthalpy.fluid_sample")
                            : current.getHoverName().copy().append("\n").append(Component.translatable("menu.mekenthalpy.fluid_sample"));
                } else {
                    text = switch (action) {
                        case UtilityDeviceMenu.EXACT_MODE -> Component.translatable(allow(action)
                                ? "menu.mekenthalpy.filter_exact" : "menu.mekenthalpy.filter_base");
                        case UtilityDeviceMenu.DELETE_STAGING -> Component.translatable("menu.mekenthalpy.void_staging_hint");
                        case UtilityDeviceMenu.FLOW_PULL -> Component.translatable(tile instanceof FlowRegulatorTile regulator
                                && regulator.pulling() ? "menu.mekenthalpy.flow_pull_on" : "menu.mekenthalpy.flow_pull_off");
                        case UtilityDeviceMenu.FLOW_FILTER_DIRECTION -> filterDirectionTooltip((FlowRegulatorTile) tile);
                        default -> Component.translatable(allow(action)
                                ? "menu.mekenthalpy.filter_allow" : "menu.mekenthalpy.filter_deny");
                    };
                }
                setTooltip(Tooltip.create(text));
            }

            @Override
            public void onClick(double mouseX, double mouseY) {
                if (!currentlyQuickCrafting() && minecraft != null && minecraft.gameMode != null
                        && (action != UtilityDeviceMenu.DELETE_STAGING || tile instanceof NullifierTile terminal && terminal.hasStaging())) {
                    int command = action == UtilityDeviceMenu.FLOW_FILTER_DIRECTION && Screen.hasShiftDown()
                            ? UtilityDeviceMenu.FLOW_FILTER_BYPASS : packetButton(action);
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId, command);
                }
            }
        }

        private static String directionGlyph(FlowRegulatorTile regulator) {
            return switch (regulator.filterDirection()) {
                case BOTH -> "↔";
                case INPUT -> "↓";
                case OUTPUT -> "↑";
            };
        }

        private static Component filterDirectionTooltip(FlowRegulatorTile regulator) {
            return Component.translatable("menu.mekenthalpy.flow_filter_direction." + regulator.filterDirection().getSerializedName())
                    .append("\n").append(Component.translatable(regulator.redstoneBypassesFilter()
                            ? "menu.mekenthalpy.flow_redstone_filter" : "menu.mekenthalpy.flow_redstone_transfer"));
        }
    }

    private static final class CollectorScreen extends FilterScreen<CollectorTile> {
        private CollectorScreen(MekanismTileContainer<CollectorTile> menu, Inventory owner, Component title) {
            super(menu, owner, title);
        }

        @Override
        protected void addGuiElements() {
            super.addGuiElements();
            addControl(UtilityDeviceMenu.ITEM_SAMPLE, 118, 18, 18);
            addControl(UtilityDeviceMenu.ITEM_SAMPLE + 1, 118, 37, 18);
            addControl(UtilityDeviceMenu.ITEM_MODE, 109, 56, 18);
            addControl(UtilityDeviceMenu.EXACT_MODE, 128, 56, 18);
            addRenderableWidget(new FluidTankGauge(tile::experience, () -> tile.getFluidTanks(null), GaugeType.SMALL_MED, this, 151, 19));
        }
    }

    private static final class NullifierScreen extends FilterScreen<NullifierTile> {
        private NullifierScreen(MekanismTileContainer<NullifierTile> menu, Inventory owner, Component title) {
            super(menu, owner, title);
        }

        @Override
        protected void addGuiElements() {
            super.addGuiElements();
            addControl(UtilityDeviceMenu.ITEM_SAMPLE, 24, 17, 18);
            addControl(UtilityDeviceMenu.ITEM_SAMPLE + 1, 43, 17, 18);
            addControl(UtilityDeviceMenu.ITEM_MODE, 62, 17, 18);
            addControl(UtilityDeviceMenu.FLUID_SAMPLE, 99, 17, 18);
            addControl(UtilityDeviceMenu.FLUID_SAMPLE + 1, 118, 17, 18);
            addControl(UtilityDeviceMenu.FLUID_MODE, 137, 17, 18);
            addControl(UtilityDeviceMenu.EXACT_MODE, 137, 37, 18);
            addControl(UtilityDeviceMenu.DELETE_STAGING, 111, 58, 44);
            addRenderableWidget(new FluidTankGauge(tile::stagedFluid, () -> tile.getFluidTanks(null), GaugeType.SMALL, this, 82, 42));
        }
    }

    private static final class RegulatorScreen extends FilterScreen<FlowRegulatorTile> {
        private static final int PAGE_SIZE = 3;
        private int page;

        private RegulatorScreen(MekanismTileContainer<FlowRegulatorTile> menu, Inventory inventory, Component title) {
            super(menu, inventory, title);
        }

        @Override
        protected void addGuiElements() {
            super.addGuiElements();
            if (tile.hasFluidFilters()) {
                for (int i = 0; i < Math.min(PAGE_SIZE, tile.fluidFilterSamples()); i++) {
                    addControl(UtilityDeviceMenu.FLOW_FLUID_SAMPLE + i, 10 + 20 * i, 16, 18);
                }
                if (tile.fluidFilterSamples() > PAGE_SIZE) {
                    addPageButton();
                }
                int modeX = tile.fluidFilterSamples() > PAGE_SIZE ? 102 : 32;
                addControl(UtilityDeviceMenu.FLUID_MODE, modeX, 16, 18);
                addControl(UtilityDeviceMenu.EXACT_MODE, modeX + 21, 16, 18);
                addControl(UtilityDeviceMenu.FLOW_PULL, 7, 36, 17);
                addControl(UtilityDeviceMenu.FLOW_FILTER_DIRECTION, 7, 54, 17);
                addRenderableWidget(new FluidTankGauge(tile::tank, () -> tile.getFluidTanks(null), GaugeType.SMALL_MED, this, 151, 18));
            } else {
                addRenderableWidget(new GuiVerticalPowerBar(this, tile.energy(), 151, 18));
            }
            addRateButtons(true, inputY());
            addRateButtons(false, inputY() + 17);
        }

        @Override
        int fluidSampleIndex(int action) {
            int offset = action - UtilityDeviceMenu.FLOW_FLUID_SAMPLE;
            return offset >= 0 && offset < PAGE_SIZE ? page * PAGE_SIZE + offset : super.fluidSampleIndex(action);
        }

        @Override
        int packetButton(int action) {
            return fluidSampleIndex(action) < 0 ? action : UtilityDeviceMenu.FLOW_FLUID_SAMPLE + fluidSampleIndex(action);
        }

        private void addPageButton() {
            int pages = tile.fluidFilterSamples() / PAGE_SIZE;
            var toggle = new MekanismButton(this, 72, 17, 25, 16, pageLabel(pages), (button, mx, my) -> {
                page = Math.floorMod(page + (Screen.hasShiftDown() ? -1 : 1), pages);
                button.setMessage(pageLabel(pages));
                return true;
            });
            toggle.setTooltip(Tooltip.create(Component.translatable("menu.mekenthalpy.flow_filter_page")));
            addRenderableWidget(toggle);
        }

        private Component pageLabel(int pages) {
            return Component.literal((page + 1) + "/" + pages);
        }

        @Override
        protected void drawForegroundText(GuiGraphics graphics, int mouseX, int mouseY) {
            super.drawForegroundText(graphics, mouseX, mouseY);
            drawRate(graphics, true, inputY());
            drawRate(graphics, false, inputY() + 17);
        }

        private int inputY() {
            return tile.hasFluidFilters() ? 38 : 23;
        }

        private void drawRate(GuiGraphics graphics, boolean input, int y) {
            var name = Component.translatable(input ? "menu.mekenthalpy.flow_input" : "menu.mekenthalpy.flow_output");
            boolean fluid = tile.hasFluidFilters();
            var rate = fluid ? Component.literal(tile.rate(input) + " mB/t") : EnthalpyEnergyDisplay.perTick(tile.rate(input));
            graphics.drawString(font, name, fluid ? 26 : 15, y + 4, titleTextColor(), false);
            int numberX = fluid ? 80 : 64;
            int numberWidth = fluid ? 52 : 62;
            graphics.drawString(font, rate, numberX + (numberWidth - font.width(rate)) / 2, y + 4, titleTextColor(), false);
        }

        private void addRateButtons(boolean input, int y) {
            addRateButton(input, false, tile.hasFluidFilters() ? 65 : 51, y);
            addRateButton(input, true, tile.hasFluidFilters() ? 133 : 128, y);
        }

        private void addRateButton(boolean input, boolean increase, int x, int y) {
            var button = new MekanismButton(this, x, y, 13, 14, Component.literal(increase ? "+" : "−"), (element, mx, my) -> {
                if (minecraft == null || minecraft.gameMode == null || currentlyQuickCrafting()) {
                    return false;
                }
                int step = Screen.hasControlDown() ? 2 : Screen.hasShiftDown() ? 1 : 0;
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, UtilityDeviceMenu.flowRateButton(input, increase, step));
                return true;
            }) {
                @Override
                public void updateTooltip(int mouseX, int mouseY) {
                    var text = tile.hasFluidFilters() ? Component.translatable("menu.mekenthalpy.flow_rate_step")
                            : Component.translatable("menu.mekenthalpy.flow_energy_rate_step", EnthalpyEnergyDisplay.perTick(1),
                                    EnthalpyEnergyDisplay.perTick(100), EnthalpyEnergyDisplay.perTick(1_000));
                    setTooltip(Tooltip.create(text));
                }
            };
            addRenderableWidget(button);
        }
    }
}
