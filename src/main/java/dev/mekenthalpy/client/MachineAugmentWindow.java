package dev.mekenthalpy.client;

import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.miner.MinerBridge;
import dev.mekenthalpy.miner.VeinResonatorItem;
import dev.mekenthalpy.menu.MachineAugmentControl;
import dev.mekenthalpy.menu.MachineAugmentPreview;
import dev.mekenthalpy.menu.MachineSpeedPreview;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import dev.mekenthalpy.upgrade.UpgradeTooltips;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.stream.IntStream;
import mekanism.api.Upgrade;
import mekanism.client.SpecialColors;
import mekanism.client.gui.GuiMekanism;
import mekanism.client.gui.IGuiWrapper;
import mekanism.client.gui.element.GuiElement;
import mekanism.client.gui.element.GuiElementHolder;
import mekanism.client.gui.element.GuiInnerScreen;
import mekanism.client.gui.element.GuiInsetElement;
import mekanism.client.gui.element.button.MekanismButton;
import mekanism.client.gui.element.slot.GuiSlot;
import mekanism.client.gui.element.slot.SlotType;
import mekanism.client.gui.element.window.GuiWindow;
import mekanism.client.render.MekanismRenderer;
import mekanism.common.inventory.container.SelectedWindowData;
import mekanism.common.inventory.container.slot.SlotOverlay;
import mekanism.common.inventory.container.tile.MekanismTileContainer;
import mekanism.common.lib.Color;
import mekanism.common.tile.machine.TileEntityDigitalMiner;
import mekanism.common.util.MekanismUtils;
import mekanism.common.util.MekanismUtils.ResourceType;
import mekanism.common.util.UpgradeUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

public final class MachineAugmentWindow extends GuiWindow {
    private static final Component TITLE = Component.translatable("menu.mekenthalpy.machine_components");
    private static final Component COMPATIBILITY_TITLE = Component.translatable("menu.mekenthalpy.compatible_augments");
    private static final Component ONE_PER_LANE = Component.translatable("tooltip.mekenthalpy.stat.per_lane").withStyle(ChatFormatting.GRAY);
    private static final int SLOT_SIZE = 18;
    private static final int MARGIN = 7;
    private static final int GAP = 4;
    private static final int WIDTH = 2 * MARGIN + MachineUpgrades.AUGMENT_SLOT_COUNT * SLOT_SIZE;
    private static final int ROW_TOP = 18;
    /** The component sits above the amplifiers. */
    private static final int SPEED_HEIGHT = 2 * SLOT_SIZE + 2;
    private static final int SPEED_WIDTH = MachineUpgrades.SPEED_SOCKETS * SLOT_SIZE;
    /** From the top of the hotbar slots up to the top edge of the inventory panel above them. */
    private static final int INVENTORY_HEIGHT = 62;
    private static final ResourceLocation LOCK = MekanismUtils.getResource(ResourceType.GUI_BUTTON, "private.png");
    private static final ResourceLocation AUTO_EJECT = MekanismUtils.getResource(ResourceType.GUI_BUTTON, "auto_eject.png");
    private final int menuId;
    private final MekanismTileContainer<?> menu;
    private final MachineAugmentControl.View parts;
    private final List<GuiElement> contents = new ArrayList<>();
    private final GuiSlot experience;
    private final GuiAugmentCatalogue catalogue;
    private final MekanismButton compatibilityButton;
    private final boolean trackMinerCounts;
    private final TileEntityDigitalMiner miner;
    private boolean showingCompatibility;

    private MachineAugmentWindow(IGuiWrapper gui, MekanismTileContainer<?> menu, MachineAugmentControl.View parts) {
        super(gui, windowLeft(gui, menu), windowTop(gui, menu, windowHeight(parts)), WIDTH, windowHeight(parts), SelectedWindowData.UNSPECIFIED);
        menuId = menu.containerId;
        this.menu = menu;
        this.parts = parts;
        interactionStrategy = InteractionStrategy.ALL;
        // Miner socket tooltips and the catalogue need the same tier-dependent limits.
        miner = menu.getTileEntity() instanceof TileEntityDigitalMiner digital ? digital : null;
        trackMinerCounts = miner != null;
        int y = ROW_TOP;
        if (showsParts(parts)) {
            boolean amplifiers = showsAmplifiers(parts);
            int height = amplifiers ? SPEED_HEIGHT : SLOT_SIZE;
            int left = MARGIN + (amplifiers ? SPEED_WIDTH : storesExperience(menu) ? 2 * SLOT_SIZE : SLOT_SIZE) + GAP;
            addPart(0, amplifiers ? MARGIN + (SPEED_WIDTH - SLOT_SIZE) / 2 : MARGIN, y);
            if (amplifiers) {
                for (int slot = 0; slot < MachineUpgrades.SPEED_SOCKETS; slot++) {
                    addPart(MachineAugmentControl.SPEED_PART + slot, MARGIN + slot * SLOT_SIZE, y + height - SLOT_SIZE);
                }
            }
            contents.add(addChild(new GuiInnerScreen(gui, relativeX + left, relativeY + y, WIDTH - MARGIN - left, height, this::readout)
                    .padding(4).clearSpacing().tooltip(() -> partlyFilled() ? List.of(ONE_PER_LANE) : List.of())));
            y += height + GAP;
            for (int index = 1; index < MachineAugmentControl.PARTS; index++) {
                addPart(index, MARGIN + (index - 1) * SLOT_SIZE, y);
            }
            y += SLOT_SIZE + GAP;
        }
        int x = MARGIN;
        for (var upgrade : parts.upgrades()) {
            addUpgrade(upgrade, x, y);
            x += SLOT_SIZE;
        }
        experience = addChild(experienceSlot(menu, parts));
        catalogue = addChild(new GuiAugmentCatalogue(gui, relativeX + MARGIN,
                relativeY + (ROW_TOP + getHeight() - MARGIN) / 2 - SLOT_SIZE, parts));
        compatibilityButton = addChild(new MekanismButton(gui, relativeX + WIDTH - MARGIN - 14, relativeY + 4, 14, 12,
                Component.literal("?"), (element, mouseX, mouseY) -> {
                    ((SocketClickState) gui()).mekenthalpy$consumeSocketClick();
                    showCompatibility(!showingCompatibility);
                    return true;
                }, null));
        compatibilityButton.setTooltip(Tooltip.create(COMPATIBILITY_TITLE));
        compatibilityButton.visible = showsParts(parts);
        if (trackMinerCounts) trackCompatibility(true);
    }

    private static boolean showsParts(MachineAugmentControl.View parts) {
        return parts.showParts() || parts.preview().experience() > 0;
    }

    private static boolean showsAmplifiers(MachineAugmentControl.View parts) {
        return parts.speed().supported() || IntStream.range(MachineAugmentControl.SPEED_PART, MachineAugmentControl.NATIVE_PART)
                .anyMatch(index -> !parts.part(index).isEmpty());
    }

    private static boolean storesExperience(MekanismTileContainer<?> menu) {
        return MachineAugmentControl.experienceSource(menu.getTileEntity()) != null;
    }

    private static int windowHeight(MachineAugmentControl.View parts) {
        int partRows = !showsParts(parts) ? 0 : (showsAmplifiers(parts) ? SPEED_HEIGHT : SLOT_SIZE) + GAP + SLOT_SIZE;
        int upgradeRow = parts.upgrades().isEmpty() ? 0 : SLOT_SIZE + (partRows == 0 ? 0 : GAP);
        return ROW_TOP + partRows + upgradeRow + MARGIN;
    }

    private void trackCompatibility(boolean open) {
        parts.clearCompatibility();
        PacketDistributor.sendToServer(new MachineAugmentControl.CompatibilityPage(menuId, open));
    }

    private void showCompatibility(boolean show) {
        showingCompatibility = show;
        if (!trackMinerCounts) trackCompatibility(show);
        contents.forEach(element -> element.visible = !show);
        experience.visible = !show && parts.preview().experience() > 0;
        catalogue.setOpen(show);
        compatibilityButton.setMessage(Component.literal(show ? "<" : "?"));
        compatibilityButton.setTooltip(Tooltip.create(show ? TITLE : COMPATIBILITY_TITLE));
    }

    @Override
    public void close() {
        if (showingCompatibility) {
            showCompatibility(false);
        }
        if (trackMinerCounts) trackCompatibility(false);
        super.close();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        boolean inside = isMouseOver(mouseX, mouseY);
        if (inside && showingCompatibility && (button == 0 || button == 1)) {
            ((SocketClickState) gui()).mekenthalpy$consumeSocketClick();
        }
        return super.mouseClicked(mouseX, mouseY, button) || inside;
    }

    private static int windowLeft(IGuiWrapper gui, MekanismTileContainer<?> menu) {
        var hotbar = menu.getHotBarSlots();
        return hotbar.isEmpty() ? (gui.getXSize() - WIDTH) / 2 : hotbar.getFirst().x - 1 - MARGIN;
    }

    /** Sits above the player's inventory as far as the screen allows, so parts can be picked up while it is open. */
    private static int windowTop(IGuiWrapper gui, MekanismTileContainer<?> menu, int height) {
        var hotbar = menu.getHotBarSlots();
        int inventory = hotbar.isEmpty() ? gui.getYSize() : hotbar.getFirst().y - INVENTORY_HEIGHT;
        return Math.max(-gui.getGuiTop(), Math.min(0, inventory - height));
    }

    public static GuiInsetElement<MachineAugmentControl.View> tab(GuiMekanism<?> gui, MekanismTileContainer<?> menu,
                                                                 MachineAugmentControl.View parts) {
        var tab = new AdaptiveMachineTab<>(gui, parts, 6) {
            private final ItemStack icon = EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack();

            private GuiWindow componentWindow() {
                return gui.getWindows().stream().filter(MachineAugmentWindow.class::isInstance).findFirst().orElse(null);
            }

            @Override
            public void tick() {
                boolean show = dataSource.showTab();
                if (visible && !show) {
                    var open = componentWindow();
                    if (open != null) open.close();
                }
                visible = show;
                super.tick();
            }

            @Override
            public void onClick(double mouseX, double mouseY, int button) {
                var open = componentWindow();
                if (open == null) {
                    gui.addWindow(new MachineAugmentWindow(gui, menu, dataSource));
                } else {
                    open.close();
                }
            }

            @Override
            protected void drawBackgroundOverlay(GuiGraphics graphics) {
                gui.renderItem(graphics, icon, getButtonX() + 1, getButtonY() + 1);
            }

            @Override
            protected void drawButtonText(GuiGraphics graphics, int mouseX, int mouseY) {
                // Keep the message for narration while rendering only the item icon on the tab.
            }

            @Override
            protected void colorTab(GuiGraphics graphics) {
                MekanismRenderer.color(graphics, SpecialColors.TAB_UPGRADE);
            }
        };
        tab.setMessage(TITLE);
        tab.setTooltip(Tooltip.create(TITLE));
        tab.visible = parts.showTab();
        return tab;
    }

    private void addPart(int index, int x, int y) {
        contents.add(addChild(new PartSlot(x, y, index, () -> parts.part(index).isEmpty()) {
            @Override
            protected void drawContents(GuiGraphics graphics) {
                var part = parts.part(index);
                if (!part.isEmpty()) {
                    // Factories show a single part as 1, so a missing lane stands out.
                    drawPart(graphics, part, perLane(index) && parts.speed().lanes() > 1 ? String.valueOf(part.getCount()) : null);
                } else if (!parts.usable(index)) {
                    // The lock is in the middle of a wide button texture.
                    graphics.blit(LOCK, relativeX + 1, relativeY + 1, 12, 0, 16, 16, 40, 16);
                } else if (index == MachineAugmentControl.EJECTION_PART) {
                    graphics.blit(AUTO_EJECT, relativeX + 2, relativeY + 2, 0, 0, 14, 14, 14, 14);
                }
            }
        }.with(() -> !parts.part(index).isEmpty() || !parts.usable(index) || !perLane(index) ? null
                : index == 0 ? SlotOverlay.MODULE : SlotOverlay.UPGRADE).hover(slot -> socketTooltip(menu, parts, index))));
    }

    private void addUpgrade(Upgrade type, int x, int y) {
        contents.add(addChild(new PartSlot(x, y, MachineAugmentControl.NATIVE_PART + type.ordinal(), () -> parts.installed(type) == 0) {
            @Override
            protected void drawContents(GuiGraphics graphics) {
                drawPart(graphics, UpgradeUtils.getStack(type, Math.max(1, parts.installed(type))), null);
            }
        }.overlayColor(() -> parts.installed(type) == 0 ? fade() : 0).hover(slot -> upgradeTooltip(type))));
    }

    /** Mekanism lays the same colour over the upgrades a machine does not take. */
    static int fade() {
        return Color.argb(GuiElementHolder.getBackgroundColor()).alpha(0.5).argb();
    }

    private static boolean perLane(int index) {
        return index == 0 || index >= MachineAugmentControl.SPEED_PART;
    }

    private class PartSlot extends GuiSlot {
        private final int index;
        private final BooleanSupplier empty;

        PartSlot(int x, int y, int index, BooleanSupplier empty) {
            super(SlotType.NORMAL, MachineAugmentWindow.this.gui(), MachineAugmentWindow.this.relativeX + x, MachineAugmentWindow.this.relativeY + y);
            this.index = index;
            this.empty = empty;
            setRenderHover(true);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            // GuiSlot is inactive as a widget and handles clicks using the inset bounds.
            int inset = borderSize();
            if (!visible || button > 1 || mouseX < getX() + inset || mouseX >= getRight() - inset
                    || mouseY < getY() + inset || mouseY >= getBottom() - inset) return super.mouseClicked(mouseX, mouseY, button);
            ((SocketClickState) gui()).mekenthalpy$consumeSocketClick();
            if (Screen.hasShiftDown()) {
                if (!empty.getAsBoolean()) PacketDistributor.sendToServer(new MachineAugmentControl.PartTake(menuId, index));
            } else if (!menu.getCarried().isEmpty() || !empty.getAsBoolean()) {
                PacketDistributor.sendToServer(new MachineAugmentControl.PartClick(menuId, index, button == 1));
            }
            playDownSound(minecraft.getSoundManager());
            return true;
        }

        /** Like Mekanism's own item slots. Without a text it shows the count of a stack. */
        void drawPart(GuiGraphics graphics, ItemStack part, String count) {
            gui().renderItemWithOverlay(graphics, part, relativeX + 1, relativeY + 1, 1, count);
        }
    }

    private List<Component> readout() {
        var speed = parts.speed();
        var lines = new ArrayList<Component>();
        lines.add(speed.supported() ? Component.translatable("menu.mekenthalpy.speed", number(speed.speed()))
                : Component.translatable("menu.mekenthalpy.integral_component"));
        if (miner != null && MinerBridge.of(miner).client().outsideRange()) {
            lines.add(Component.translatable("miner.mekenthalpy.local_distance").withStyle(ChatFormatting.GOLD));
        }
        if (speed.lanes() > 1 && filledLanes() > 0) lines.add(coverage(filledLanes()));
        if (speed.powerPerItem() > 0) lines.add(Component.translatable("menu.mekenthalpy.power_per_item", number(speed.powerPerItem())));
        if (speed.chemicalPerItem() > 0) lines.add(Component.translatable("menu.mekenthalpy.gas_per_item", number(speed.chemicalPerItem())));
        return lines;
    }

    /** The lanes that every installed speed part covers. */
    private int filledLanes() {
        return IntStream.range(0, MachineAugmentControl.NATIVE_PART).filter(MachineAugmentWindow::perLane)
                .map(index -> parts.part(index).getCount()).filter(count -> count > 0).min().orElse(0);
    }

    private boolean partlyFilled() {
        return filledLanes() > 0 && filledLanes() < parts.speed().lanes();
    }

    private Component coverage(int filled) {
        var text = Component.translatable("menu.mekenthalpy.lanes_covered", filled, parts.speed().lanes());
        return filled < parts.speed().lanes() ? text.withStyle(ChatFormatting.GOLD) : text;
    }

    private void addCoverage(List<Component> lines, ItemStack part) {
        if (parts.speed().lanes() < 2) return;
        lines.add(coverage(part.getCount()));
        if (part.getCount() < parts.speed().lanes()) lines.add(ONE_PER_LANE);
    }

    private static String number(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private List<Component> amplifierTooltip(int index) {
        var item = parts.part(index);
        var lines = new ArrayList<Component>();
        lines.add(item.isEmpty() ? Component.translatable("menu.mekenthalpy.amplifier_slot") : item.getHoverName());
        if (!item.isEmpty()) {
            addCoverage(lines, item);
            UpgradeTooltips.details(item).stream().filter(line -> !line.equals(ONE_PER_LANE)).forEach(lines::add);
        } else if (parts.speed().lanes() > 1) {
            lines.add(ONE_PER_LANE);
        }
        lines.add(Component.translatable(!item.isEmpty() ? removeHint(item)
                : parts.usable(index) ? "menu.mekenthalpy.stack_ready" : "menu.mekenthalpy.recovery_only"));
        return lines;
    }

    private List<Component> upgradeTooltip(Upgrade type) {
        int installed = parts.installed(type);
        var lines = new ArrayList<Component>();
        lines.add(Component.translatable(type.getTranslationKey()));
        lines.add(Component.translatable("menu.mekenthalpy.compatible_copies", installed, type.getMax()));
        if (installed > 0) lines.addAll(UpgradeUtils.getInfo(menu.getTileEntity(), type));
        lines.add(type.getDescription().copy().withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable(installed == 0 ? "menu.mekenthalpy.stack_ready"
                : installed == 1 ? "menu.mekenthalpy.component_remove" : "menu.mekenthalpy.stack_remove"));
        return lines;
    }

    private static String removeHint(ItemStack part) {
        return part.getCount() > 1 ? "menu.mekenthalpy.stack_remove" : "menu.mekenthalpy.component_remove";
    }

    public interface SocketClickState {
        void mekenthalpy$consumeSocketClick();
    }

    private GuiSlot experienceSlot(MekanismTileContainer<?> menu, MachineAugmentControl.View parts) {
        var icon = new ItemStack(Items.EXPERIENCE_BOTTLE);
        int x = MARGIN + (showsAmplifiers(parts) ? 2 * SLOT_SIZE : SLOT_SIZE);
        var button = new GuiSlot(SlotType.NORMAL, gui(), relativeX + x, relativeY + ROW_TOP) {
            @Override
            public void tick() {
                super.tick();
                visible = !showingCompatibility && parts.preview().experience() > 0;
            }
        }.stored(() -> icon).hover(slot -> List.of(Component.translatable("menu.mekenthalpy.reclaimer_experience",
                parts.preview().experience()))).click((slot, mouseX, mouseY) -> {
            if (!slot.visible || parts.preview().experience() <= 0) return false;
            ((SocketClickState) gui()).mekenthalpy$consumeSocketClick();
            PacketDistributor.sendToServer(new MachineAugmentControl.ExperienceClaim(menu.containerId));
            return true;
        });
        button.visible = parts.preview().experience() > 0;
        return button;
    }

    private List<Component> socketTooltip(MekanismTileContainer<?> menu, MachineAugmentControl.View parts, int index) {
        if (index >= MachineAugmentControl.SPEED_PART) return amplifierTooltip(index);
        var item = parts.part(index);
        String key = slotHint(parts, index);
        if (index > 0 && !item.isEmpty() && parts.usable(index) && !parts.active(index)
                && menu.getTileEntity() instanceof TileEntityDigitalMiner miner) {
            key = VeinControls.standbyHint(miner, item, key);
        }
        var hint = Component.translatable(key);
        if (item.isEmpty()) {
            if (index == MachineAugmentControl.EJECTION_PART) {
                var title = Component.translatable("menu.mekenthalpy.ejection_socket");
                return parts.usable(index) ? List.of(title) : List.of(title, hint);
            }
            return index == 0 && parts.speed().lanes() > 1 ? List.of(hint, ONE_PER_LANE) : List.of(hint);
        }
        if (index != 0 || !parts.usable(index)) {
            var lines = new ArrayList<Component>();
            lines.add(item.getHoverName());
            lines.add(hint);
            if (item.getItem() instanceof VeinResonatorItem) {
                var view = menu.getTileEntity() instanceof TileEntityDigitalMiner miner ? MinerBridge.of(miner).client() : null;
                if (view != null && view.outsideRange()) {
                    lines.set(1, dev.mekenthalpy.miner.VirtualMining.text("local_distance").withStyle(net.minecraft.ChatFormatting.RED));
                    lines.add(view.rangeDetails().copy().withStyle(net.minecraft.ChatFormatting.GOLD));
                }
                VeinResonatorItem.bindingDetails(item, lines, view != null && view.source().bound() ? view.source().minerals() : List.of());
            }
            if (index > 0 && parts.active(index) && menu.getTileEntity() instanceof TileEntityDigitalMiner miner) {
                VeinControls.addActiveEffect(lines, miner, item);
            }
            if (parts.active(index) && item.is(EnthalpyItems.MULTI_SOURCE_AUGMENT.get())) {
                lines.add(metric("device_rate", parts.preview().capacity()).copy().withStyle(net.minecraft.ChatFormatting.AQUA));
            }
            if (parts.active(index) && item.is(EnthalpyItems.FLUID_CAPACITY_AUGMENT.get())
                    && (parts.preview().mode() == MachineAugmentPreview.Mode.RATE_AND_TANK
                    || parts.preview().mode() == MachineAugmentPreview.Mode.TANK_ONLY)) {
                lines.add(metric("device_tank", parts.preview().usage()).copy().withStyle(net.minecraft.ChatFormatting.AQUA));
            }
            var options = parts.compatibleAugments();
            var installed = options == null || !(menu.getTileEntity() instanceof TileEntityDigitalMiner) ? null
                    : options.stream().filter(entry -> entry.item().equals(BuiltInRegistries.ITEM.getKey(item.getItem()))).findFirst().orElse(null);
            for (var line : UpgradeTooltips.details(item)) {
                if (line.getContents() instanceof TranslatableContents target
                        && (target.getKey().equals("tooltip.mekenthalpy.stat.machines_with_examples")
                        || target.getKey().equals("tooltip.mekenthalpy.stat.equipment"))) continue;
                if (installed != null && line.getContents() instanceof TranslatableContents stat
                        && stat.getKey().equals("tooltip.mekenthalpy.stat.install_limit")) {
                    lines.add(Component.translatable("menu.mekenthalpy.compatible_copies", installed.installed(), installed.limit())
                            .withStyle(line.getStyle()));
                } else {
                    lines.add(line);
                }
            }
            if (MachineAugmentControl.isFilterPart(index, item)) {
                lines.add(Component.translatable("menu.mekenthalpy.edit_installed_filter"));
            }
            return lines;
        }
        var preview = parts.preview();
        var lines = new ArrayList<Component>();
        lines.add(item.getHoverName());
        addCoverage(lines, item);
        int sockets = preview.sockets() + (preview.ejectionSocket() ? 1 : 0);
        lines.add(Component.translatable("menu.mekenthalpy.socket_count", Integer.bitCount(preview.activeMask()), sockets));
        switch (preview.mode()) {
            case PROCESSOR -> addMetrics(lines, preview, "capacity", "energy");
            case ENERGY_CUBE -> addMetrics(lines, preview, "capacity", "energy_transfer");
            case STORAGE_BIN -> lines.add(metric("bin_capacity", preview.capacity()));
            case STORAGE_TANK -> lines.add(metric("tank_capacity", preview.capacity()));
            case RATE_AND_TANK -> addMetrics(lines, preview, "device_rate", "device_tank");
            case WORKBENCH -> addMetrics(lines, preview, "device_rate", "capacity");
            case RATE_ONLY -> lines.add(metric("device_rate", preview.capacity()));
            case TANK_ONLY -> lines.add(metric("device_tank", preview.usage()));
            case GENERATOR_STORAGE, MINER -> lines.add(metric("capacity", preview.capacity()));
            case REACTOR_COOLANT -> addMetrics(lines, preview, "device_tank", "chemical_capacity");
            case GENERATOR_OUTPUT -> {
                lines.add(metric("capacity", preview.capacity()));
                lines.add(metric("generator_export", preview.export()));
            }
        }
        lines.add(hint);
        return lines;
    }

    private static void addMetrics(List<Component> lines, MachineAugmentPreview preview, String primary, String secondary) {
        lines.add(metric(primary, preview.capacity()));
        lines.add(metric(secondary, preview.usage()));
    }

    private static Component metric(String type, int value) {
        return Component.translatable("menu.mekenthalpy.machine_metric", Component.translatable("menu.mekenthalpy." + type),
                Component.translatable("menu.mekenthalpy.percent", BigDecimal.valueOf(value, 1).stripTrailingZeros().toPlainString()));
    }

    private static String slotHint(MachineAugmentControl.View parts, int index) {
        if (!parts.part(index).isEmpty()) {
            if (index > 0 && (parts.preview().standbyMask() & (1 << (index - 1))) != 0) {
                if (parts.part(index).is(EnthalpyItems.CYCLICAL_PROCESSING_AUGMENT.get())) return "menu.mekenthalpy.no_cycle_route";
                if (index == MachineAugmentControl.EJECTION_PART) return "menu.mekenthalpy.no_ejection";
                if (parts.part(index).is(EnthalpyItems.MULTI_SOURCE_AUGMENT.get())) return "menu.mekenthalpy.no_extra_sources";
                if (parts.part(index).is(EnthalpyItems.FLUID_CAPACITY_AUGMENT.get())) return "menu.mekenthalpy.tank_at_limit";
                return parts.preview().mode() == MachineAugmentPreview.Mode.STORAGE_TANK
                        ? "menu.mekenthalpy.tank_at_limit" : "menu.mekenthalpy.capacity_covered";
            }
            return index == 0 ? removeHint(parts.part(0))
                    : parts.active(index) ? "menu.mekenthalpy.augment_active" : "menu.mekenthalpy.augment_paused";
        }
        if (!parts.usable(index)) {
            if (index > 0 && parts.part(0).isEmpty() && !parts.preview().recoveryOnly()) return "message.mekenthalpy.install.component_required";
            return index == 0 ? "menu.mekenthalpy.recovery_only" : "menu.mekenthalpy.socket_locked";
        }
        return index == 0 ? "menu.mekenthalpy.component_ready" : "menu.mekenthalpy.socket_ready";
    }

    @Override
    public void renderForeground(GuiGraphics graphics, int mouseX, int mouseY) {
        super.renderForeground(graphics, mouseX, mouseY);
        drawTitleText(graphics, showingCompatibility ? COMPATIBILITY_TITLE : TITLE, 5);
    }

    @Override
    protected int getTitlePadEnd() {
        return super.getTitlePadEnd() + (compatibilityButton.visible ? MARGIN + 14 : 0);
    }
}
