package dev.mekenthalpy.client;

import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.menu.MachineAugmentControl;
import dev.mekenthalpy.upgrade.MachineUpgrades.CompatibleAugment;
import dev.mekenthalpy.upgrade.MachineUpgrades.InstallResult;
import dev.mekenthalpy.upgrade.UpgradeTooltips;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import mekanism.client.gui.IGuiWrapper;
import mekanism.client.gui.element.GuiElement;
import mekanism.client.gui.element.button.MekanismButton;
import mekanism.client.gui.element.slot.GuiSlot;
import mekanism.client.gui.element.slot.SlotType;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

final class GuiAugmentCatalogue extends GuiElement {
    private static final int SLOT_SIZE = 18;
    private static final int COLUMNS = 8;
    private static final int PAGE_SIZE = COLUMNS * 2;

    private final MachineAugmentControl.View parts;
    private final GuiSlot[] slots = new GuiSlot[PAGE_SIZE];
    private final MekanismButton previous;
    private final MekanismButton next;
    @Nullable private List<CompatibleAugment> entries;
    private List<ItemStack> icons = List.of();
    private int page;

    GuiAugmentCatalogue(IGuiWrapper gui, int x, int y, MachineAugmentControl.View parts) {
        super(gui, x, y, 162, 2 * SLOT_SIZE);
        this.parts = parts;
        for (int index = 0; index < PAGE_SIZE; index++) {
            int position = index;
            slots[index] = addChild(new GuiSlot(SlotType.NORMAL, gui, x + index % COLUMNS * SLOT_SIZE, y + index / COLUMNS * SLOT_SIZE)
                    .stored(() -> icon(position))
                    .overlayColor(() -> available(position) ? 0 : MachineAugmentWindow.fade())
                    .hover(slot -> tooltip(position)));
        }
        previous = addChild(pageButton(x + 146, y + 1, "<", "menu.mekenthalpy.compatible_previous", -1));
        next = addChild(pageButton(x + 146, y + 19, ">", "menu.mekenthalpy.compatible_next", 1));
        setOpen(false);
    }

    private MekanismButton pageButton(int x, int y, String icon, String title, int movement) {
        var button = new MekanismButton(gui(), x, y, 14, 16, Component.literal(icon),
                (element, mouseX, mouseY) -> changePage(movement), null);
        button.setTooltip(Tooltip.create(Component.translatable(title)));
        return button;
    }

    void setOpen(boolean open) {
        visible = open;
        page = 0;
        refresh();
    }

    @Override
    public void tick() {
        if (visible) {
            refresh();
            super.tick();
        }
    }

    private void refresh() {
        var updated = parts.compatibleAugments();
        if (entries != updated) {
            entries = updated;
            icons = entries == null ? List.of() : entries.stream()
                    .map(entry -> BuiltInRegistries.ITEM.get(entry.item()).getDefaultInstance())
                    .toList();
            arrangeSlots();
        }
        page = Math.min(page, lastPage());
        for (int index = 0; index < slots.length; index++) {
            slots[index].visible = visible && index + page * PAGE_SIZE < icons.size();
        }
        previous.visible = next.visible = visible && lastPage() > 0;
        previous.active = page > 0;
        next.active = page < lastPage();
    }

    private void arrangeSlots() {
        // A single page has the entire nine-slot width. Paged lists reserve the last column for navigation.
        boolean paged = lastPage() > 0;
        int count = Math.min(icons.size(), PAGE_SIZE);
        int columns = paged ? COLUMNS : count <= COLUMNS + 1 ? count : Math.ceilDiv(count, 2);
        int top = count > columns ? 0 : SLOT_SIZE / 2;
        for (int i = 0; i < count; i++) {
            int row = i / columns;
            int length = Math.min(columns, count - row * columns);
            int left = paged ? 0 : (getWidth() - length * SLOT_SIZE) / 2;
            var slot = slots[i];
            slot.move(getX() + left + i % columns * SLOT_SIZE - slot.getX(),
                    getY() + top + row * SLOT_SIZE - slot.getY());
        }
    }

    private int lastPage() {
        return Math.max(0, (icons.size() - 1) / PAGE_SIZE);
    }

    private boolean changePage(int movement) {
        int updated = Math.clamp(page + movement, 0, lastPage());
        if (updated == page) {
            return false;
        }
        page = updated;
        refresh();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        if (visible && deltaY != 0 && isMouseOverCheckWindows(mouseX, mouseY)) {
            return changePage(deltaY > 0 ? -1 : 1);
        }
        return false;
    }

    @Override
    public void renderForeground(GuiGraphics graphics, int mouseX, int mouseY) {
        super.renderForeground(graphics, mouseX, mouseY);
        if (icons.isEmpty()) {
            var status = Component.translatable(entries == null ? "menu.mekenthalpy.compatible_loading" : "menu.mekenthalpy.compatible_empty");
            graphics.drawString(font(), status, relativeX + (getWidth() - font().width(status)) / 2,
                    relativeY + 13, titleTextColor(), false);
        }
    }

    private ItemStack icon(int index) {
        int entryIndex = page * PAGE_SIZE + index;
        return entryIndex < icons.size() ? icons.get(entryIndex) : ItemStack.EMPTY;
    }

    private boolean available(int index) {
        int entryIndex = page * PAGE_SIZE + index;
        return entries != null && entryIndex < entries.size()
                && entries.get(entryIndex).availability() == InstallResult.INSTALLED;
    }

    private List<Component> tooltip(int index) {
        int entryIndex = page * PAGE_SIZE + index;
        if (entries == null || entryIndex >= entries.size()) {
            return List.of();
        }
        var option = entries.get(entryIndex);
        var icon = icons.get(entryIndex);
        var required = BuiltInRegistries.ITEM.getOptional(option.requiredComponent())
                .map(item -> item.getDefaultInstance().getHoverName())
                .orElseGet(() -> Component.literal(option.requiredComponent().toString()));
        var lines = new ArrayList<Component>();
        lines.add(icon.getHoverName());
        for (var line : UpgradeTooltips.details(icon)) {
            if (line.getContents() instanceof TranslatableContents key && switch (key.getKey()) {
                case "tooltip.mekenthalpy.stat.component_required", "tooltip.mekenthalpy.stat.install_limit",
                     "tooltip.mekenthalpy.stat.machines_with_examples", "tooltip.mekenthalpy.stat.equipment" -> true;
                default -> false;
            }) continue;
            lines.add(line);
        }
        lines.add(Component.translatable("tooltip.mekenthalpy.stat.component_required", required).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("menu.mekenthalpy.compatible_copies", option.installed(), option.limit()).withStyle(ChatFormatting.GRAY));
        if (icon.is(EnthalpyItems.BULK_EJECTION_AUGMENT.get())) {
            lines.add(Component.translatable("menu.mekenthalpy.ejection_socket").withStyle(ChatFormatting.GRAY));
        }
        var status = option.availability();
        String statusKey = switch (status) {
            case INSTALLED -> "menu.mekenthalpy.compatible_ready";
            case COMPONENT_REQUIRED -> "menu.mekenthalpy.compatible_needs_component";
            case NO_FREE_SOCKET -> "menu.mekenthalpy.compatible_no_socket";
            default -> "message.mekenthalpy.install." + status.name().toLowerCase(Locale.ROOT);
        };
        lines.add(Component.translatable(statusKey).withStyle(status == InstallResult.INSTALLED ? ChatFormatting.GREEN : ChatFormatting.GOLD));
        return lines;
    }
}
