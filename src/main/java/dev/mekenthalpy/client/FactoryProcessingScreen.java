package dev.mekenthalpy.client;

import dev.mekenthalpy.machine.EnthalpyConfigurableTile;
import dev.mekenthalpy.machine.FactoryFluidTank;
import dev.mekenthalpy.machine.FactoryGridLayout;
import dev.mekenthalpy.machine.SingleMachineLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import mekanism.api.energy.IEnergyContainer;
import mekanism.api.fluid.IExtendedFluidTank;
import mekanism.api.inventory.IInventorySlot;
import mekanism.client.gui.GuiConfigurableTile;
import mekanism.client.gui.GuiUtils.TilingDirection;
import mekanism.client.gui.element.GuiElement;
import mekanism.client.gui.element.bar.GuiVerticalPowerBar;
import mekanism.client.gui.element.gauge.GaugeType;
import mekanism.client.gui.element.gauge.GuiFluidGauge;
import mekanism.client.gui.element.progress.GuiProgress;
import mekanism.client.gui.element.progress.ProgressType;
import mekanism.client.gui.element.tab.GuiEnergyTab;
import mekanism.client.gui.element.tab.GuiRedstoneControlTab;
import mekanism.client.gui.element.window.GuiWindow;
import mekanism.client.recipe_viewer.GuiElementHandler;
import mekanism.client.render.MekanismRenderer;
import mekanism.common.MekanismLang;
import mekanism.common.inventory.container.tile.MekanismTileContainer;
import mekanism.common.inventory.container.slot.InventoryContainerSlot;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.interfaces.ISideConfiguration;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import mekanism.common.util.text.TextUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.fluids.FluidStack;
import org.lwjgl.glfw.GLFW;

public abstract class FactoryProcessingScreen<TILE extends TileEntityMekanism & ISideConfiguration>
        extends GuiConfigurableTile<TILE, MekanismTileContainer<TILE>> {
    private static final int LOWER_TAB_INSET = 29;
    private static final int JEI_CORNER_WIDTH = 48;
    private static final int JEI_FOOTER_HEIGHT = 28;
    private static final int FLUID_OUTPUT_COLOR = 0xFF96764F;

    protected final boolean factory;
    private final int lines;
    private float scale = 1;
    private int layoutWidth;
    private int layoutHeight;
    private final FactoryGridLayout layout;
    private final List<Component> fluidTitles = new ArrayList<>();

    protected FactoryProcessingScreen(MekanismTileContainer<TILE> menu, Inventory inventory, Component title, int lines, FactoryGridLayout layout) {
        super(menu, inventory, title);
        this.lines = lines;
        this.layout = layout;
        factory = lines > 1;
        dynamicSlots = true;
        titleLabelY = 4;
        if (factory) {
            imageWidth = layout.panelWidth(lines);
            imageHeight += layout.inventoryOffset;
            inventoryLabelX += layout.playerInventoryOffset(lines);
            inventoryLabelY += layout.inventoryOffset;
        }
    }

    @Override
    protected void init() {
        // Keep native slot coordinates and one uninterrupted row. Shrink only this screen
        // when an addon tier plus its two banks of tabs would extend past the viewport.
        int screenWidth = width;
        int screenHeight = height;
        scale = lines <= 9 ? 1 : Math.min(1, Math.min(width / (imageWidth + 58F), height / (imageHeight + 8F)));
        layoutWidth = (int) (screenWidth / scale);
        layoutHeight = (int) (screenHeight / scale);
        try {
            width = layoutWidth;
            height = layoutHeight;
            super.init();
        } finally {
            width = screenWidth;
            height = screenHeight;
        }
        if (factory) {
            // JEI keeps its lower corner buttons even when the item list no longer fits.
            boolean avoidFooter = ModList.get().isLoaded("jei") && getGuiLeft() * scale < JEI_CORNER_WIDTH + 26;
            for (var child : children()) {
                if (child instanceof GuiElement tab && (tab instanceof GuiEnergyTab || tab instanceof GuiRedstoneControlTab)) {
                    int y = imageHeight - LOWER_TAB_INSET;
                    if (avoidFooter) {
                        y = Math.min(y, layoutHeight - getGuiTop() - (int) Math.ceil(JEI_FOOTER_HEIGHT / scale) - tab.getHeight());
                    }
                    tab.move(0, y - tab.getRelativeY());
                }
            }
        }
    }

    public final float panelScale() {
        return scale;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (scale == 1) {
            super.render(graphics, mouseX, mouseY, partialTick);
            return;
        }
        graphics.pose().pushPose();
        graphics.pose().scale(scale, scale, 1);
        try {
            super.render(graphics, (int) (mouseX / scale), (int) (mouseY / scale), partialTick);
        } finally {
            graphics.pose().popPose();
        }
    }

    @Override
    public void renderTransparentBackground(GuiGraphics graphics) {
        // The world dimmer covers the physical viewport, independently of panel size.
        graphics.pose().pushPose();
        graphics.pose().scale(1 / scale, 1 / scale, 1);
        super.renderTransparentBackground(graphics);
        graphics.pose().popPose();
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        return super.mouseClicked(x / scale, y / scale, button);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        return super.mouseReleased(x / scale, y / scale, button);
    }

    @Override
    public void mouseMoved(double x, double y) {
        super.mouseMoved(x / scale, y / scale);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        return super.mouseScrolled(x / scale, y / scale, dx, dy);
    }

    @Override
    protected void rebuildWidgets() {
        super.rebuildWidgets();
        getWindows().forEach(this::fitWindowToScreen);
    }

    @Override
    public void addWindow(GuiWindow window) {
        super.addWindow(window);
        fitWindowToScreen(window);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        boolean handled = super.mouseDragged(mouseX / scale, mouseY / scale, button, deltaX / scale, deltaY / scale);
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && getFocused() instanceof GuiWindow window && window.isDragging()) {
            fitWindowToScreen(window);
        }
        return handled;
    }

    private void fitWindowToScreen(GuiWindow window) {
        int left = window.getX();
        int top = window.getY();
        int right = window.getRight();
        int bottom = window.getBottom();
        // The transmission tabs extend beyond the native side-configuration window.
        for (var area : GuiElementHandler.getAreasFor(left, top, window.getWidth(), window.getHeight(), window.children())) {
            left = Math.min(left, area.getX());
            top = Math.min(top, area.getY());
            right = Math.max(right, area.getX() + area.getWidth());
            bottom = Math.max(bottom, area.getY() + area.getHeight());
        }
        int x = viewportShift(left, right, layoutWidth);
        int y = viewportShift(top, bottom, layoutHeight);
        if (x != 0 || y != 0) {
            window.move(x, y);
        }
    }

    private static int viewportShift(int start, int end, int limit) {
        if (start < 0 || end - start > limit) {
            return -start;
        }
        return Math.min(0, limit - end);
    }

    @Override
    protected void addGuiElements() {
        super.addGuiElements();
        fluidTitles.clear();
        if (tile instanceof EnthalpyConfigurableTile machine && machine.supportsAutoSorting()) {
            addRenderableWidget(new FactorySortingTab(this, machine, menu));
        }
        if (factory) {
            for (int i = 0; i < lines; i++) {
                int line = i;
                int x = layout.laneX(line, lines);
                addRenderableWidget(new GuiProgress(() -> laneProgress(line), ProgressType.DOWN, this,
                        x + 4, layout.progressY) {
                    @Override
                    public void updateTooltip(int mouseX, int mouseY) {
                        setTooltip(Tooltip.create(laneTooltip(line)));
                    }
                });
            }
        }
    }

    protected final void addFactoryPower(IEnergyContainer energy) {
        addRenderableWidget(new GuiVerticalPowerBar(this, energy, FactoryGridLayout.POWER_SLOT_X + 5,
                layout.powerBarY, layout.powerBarHeight));
    }

    protected final void addFactoryFluidTank(int port, IExtendedFluidTank tank, Component label) {
        var gauge = new GuiFluidGauge(() -> tank, () -> tile.getFluidTanks(null), GaugeType.SMALL_MED, this,
                layout.tankX(port, lines), FactoryGridLayout.FLUID_TANK_Y) {
            @Override
            public int getScaledLevel() {
                return Math.min(getHeight() - 2, super.getScaledLevel());
            }

            @Override
            public List<Component> getTooltipText() {
                if (tank instanceof FactoryFluidTank shared) {
                    var stored = shared.contents();
                    if (!stored.isEmpty()) {
                        return stored.stream().<Component>map(fluid -> MekanismLang.GENERIC_STORED_MB.translate(fluid, TextUtils.format(fluid.getAmount())))
                                .toList();
                    }
                }
                return super.getTooltipText();
            }
        };
        fluidTitles.add(label);
        addRenderableWidget(gauge.setLabel(label));
    }

    protected final void addSinglePower(IEnergyContainer energy) {
        addRenderableWidget(new GuiVerticalPowerBar(this, energy, SingleMachineLayout.POWER_X, SingleMachineLayout.POWER_Y));
    }

    protected final void addSingleFluidGauge(Supplier<IExtendedFluidTank> tank, int column) {
        addRenderableWidget(new FluidTankGauge(tank, () -> tile.getFluidTanks(null), GaugeType.SMALL_MED, this,
                column - 1, SingleMachineLayout.TANK_Y));
    }

    protected final void addFactoryFluidTank(int port, IntFunction<IExtendedFluidTank> tank, Component label) {
        List<IExtendedFluidTank> tanks = new ArrayList<>(lines);
        for (int line = 0; line < lines; line++) {
            tanks.add(tank.apply(line));
        }
        fluidTitles.add(label);
        addRenderableWidget(new CombinedFluidGauge(tanks, layout.tankX(port, lines), FactoryGridLayout.FLUID_TANK_Y).setLabel(label));
    }

    @Override
    protected void drawForegroundText(GuiGraphics graphics, int mouseX, int mouseY) {
        renderTitleText(graphics);
        if (!factory) {
            drawSingleMachine(graphics);
        } else if (!fluidTitles.isEmpty()) {
            drawVerticalFluidConnections(graphics);
            drawPortTitles(graphics);
        }
        renderInventoryText(graphics);
        super.drawForegroundText(graphics, mouseX, mouseY);
    }

    private void drawVerticalFluidConnections(GuiGraphics graphics) {
        int tankX = layout.tankX(0, lines);
        int first = layout.laneX(0, lines) + 8;
        if (layout == FactoryGridLayout.FLUID_OUTPUT) {
            int arrowEnd = layout.progressY + ProgressType.DOWN.getHeight();
            graphics.fill(first, arrowEnd + 2, tankX, arrowEnd + 4, FLUID_OUTPUT_COLOR);
            for (int lane = 0; lane < lines; lane++) {
                int x = layout.laneX(lane, lines) + 8;
                graphics.fill(x, arrowEnd, x + 1, arrowEnd + 2, FLUID_OUTPUT_COLOR);
            }
        }
    }

    private void drawPortTitles(GuiGraphics graphics) {
        if (fluidTitles.size() == 2) {
            drawPortTitle(graphics, Component.translatable("menu.mekenthalpy.fluid_in_compact"), layout.tankX(0, lines) + 9);
            drawPortTitle(graphics, Component.translatable("menu.mekenthalpy.fluid_out_compact"), layout.tankX(1, lines) + 9);
        } else {
            drawPortTitle(graphics, fluidTitles.getFirst(), layout.tankX(0, lines) + 9);
        }
    }

    private void drawPortTitle(GuiGraphics graphics, Component label, int centerX) {
        int width = font.width(label);
        int x = Mth.clamp(centerX - width / 2, 6, imageWidth - width - 6);
        graphics.drawString(font, label, x, FactoryGridLayout.FLUID_TANK_Y - 10, titleTextColor(), false);
    }

    private Component laneTooltip(int lane) {
        int progress = Mth.floor(100 * Mth.clamp(laneProgress(lane), 0, 1));
        var text = Component.translatable("menu.mekenthalpy.percent", progress);
        Component status = laneStatus(lane);
        if (!status.equals(Component.empty())) {
            text.append("\n").append(status);
        }
        return text;
    }

    protected abstract double laneProgress(int line);

    @Override
    protected void renderTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        super.renderTooltip(graphics, mouseX, mouseY);
        if (menu.getCarried().isEmpty() && getWindows().isEmpty()
                && hoveredSlot instanceof InventoryContainerSlot slot && !slot.hasItem()) {
            Component hint = emptySlotTooltip(slot.getInventorySlot());
            if (hint != null) {
                graphics.renderTooltip(font, hint, mouseX, mouseY);
            }
        }
    }

    protected Component emptySlotTooltip(IInventorySlot slot) {
        return null;
    }

    protected Component laneStatus(int line) {
        return Component.empty();
    }

    protected void drawSingleMachine(GuiGraphics graphics) {
    }

    private final class CombinedFluidGauge extends GuiFluidGauge {
        private final List<IExtendedFluidTank> tanks;

        private CombinedFluidGauge(List<IExtendedFluidTank> tanks, int x, int y) {
            super(tanks::getFirst, List::of, GaugeType.SMALL_MED, FactoryProcessingScreen.this, x, y);
            this.tanks = tanks;
        }

        @Override
        public int getScaledLevel() {
            return scale(tanks.stream().mapToLong(IExtendedFluidTank::getFluidAmount).sum(), capacity());
        }

        @Override
        public void renderContents(GuiGraphics graphics) {
            long capacity = capacity();
            long used = 0;
            int innerHeight = height - 2;
            int start = 0;
            for (var fluid : contents()) {
                used += fluid.amount();
                int end = scale(used, capacity);
                if (end > start) {
                    var icon = MekanismRenderer.getFluidTexture(fluid.stack(), MekanismRenderer.FluidTextureType.STILL);
                    int bandHeight = end - start;
                    if (icon != null) {
                        MekanismRenderer.color(graphics, fluid.stack());
                        drawTiledSprite(graphics, relativeX + 1, relativeY + 1 + innerHeight - end,
                                bandHeight, width - 2, bandHeight, icon, TilingDirection.UP_RIGHT);
                        MekanismRenderer.resetColor(graphics);
                    }
                    start = end;
                }
            }
            drawBarOverlay(graphics);
        }

        private int scale(long amount, long capacity) {
            if (amount == 0 || capacity == 0) {
                return 0;
            }
            int max = height - 2;
            return Math.clamp(amount * max / capacity, 1, max);
        }

        @Override
        public List<Component> getTooltipText() {
            var contents = contents();
            if (contents.isEmpty()) {
                return List.of(MekanismLang.EMPTY.translate());
            }
            return contents.stream().<Component>map(fluid -> MekanismLang.GENERIC_STORED_MB.translate(fluid.stack(), TextUtils.format(fluid.amount())))
                    .toList();
        }

        @Override
        public Optional<?> getIngredient(double mouseX, double mouseY) {
            var contents = contents();
            if (contents.size() == 1) {
                var fluid = contents.getFirst();
                return Optional.of(fluid.stack().copyWithAmount((int) Math.min(Integer.MAX_VALUE, fluid.amount())));
            }
            return Optional.empty();
        }

        private long capacity() {
            return tanks.stream().mapToLong(IExtendedFluidTank::getCapacity).sum();
        }

        private List<DisplayedFluid> contents() {
            var stacks = new ArrayList<DisplayedFluid>();
            for (var tank : tanks) {
                var fluid = tank.getFluid();
                if (fluid.isEmpty()) {
                    continue;
                }
                int index = 0;
                while (index < stacks.size() && !FluidStack.isSameFluidSameComponents(stacks.get(index).stack(), fluid)) {
                    index++;
                }
                if (index == stacks.size()) {
                    stacks.add(new DisplayedFluid(fluid, fluid.getAmount()));
                } else {
                    var stored = stacks.get(index);
                    stacks.set(index, new DisplayedFluid(stored.stack(), stored.amount() + fluid.getAmount()));
                }
            }
            return stacks;
        }
    }

    private record DisplayedFluid(FluidStack stack, long amount) {
    }
}
