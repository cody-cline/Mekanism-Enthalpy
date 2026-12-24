package dev.mekenthalpy.integration.viewer;

import java.util.function.ObjIntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** Slot positions and text of a page, the same in every recipe viewer. */
public final class PageLayout {
    public static final int WIDTH = 182;
    /** Top of the 16 pixel slot contents. */
    public static final int SLOT_Y = 6;
    private static final int DETAIL_X = 4;
    private static final int DETAIL_Y = 29;
    private static final int DETAIL_WIDTH = WIDTH - 2 * DETAIL_X;
    private static final int DETAIL_SPACING = 10;
    private static final int SLOT_PITCH = 19;

    private PageLayout() {
    }

    public static int height(RecipeCatalog catalog) {
        return 34 + DETAIL_SPACING * catalog.detailLines();
    }

    /** Passes each slot with the left edge of its contents. */
    public static void slots(RecipePage page, ObjIntConsumer<RecipePage.Slot> placer) {
        int outputs = (int) page.slots().stream().filter(entry -> entry.role() == RecipePage.Role.OUTPUT).count();
        int inputs = page.slots().size() - outputs;
        int inputX = outputs == 0 ? (WIDTH - groupWidth(inputs)) / 2 : leftGroupX(inputs);
        int outputX = outputs == 0 ? 0 : WIDTH - leftGroupX(outputs) - groupWidth(outputs);
        for (var entry : page.slots()) {
            if (entry.role() == RecipePage.Role.OUTPUT) {
                placer.accept(entry, outputX);
                outputX += SLOT_PITCH;
            } else {
                placer.accept(entry, inputX);
                inputX += SLOT_PITCH;
            }
        }
    }

    private static int groupWidth(int count) {
        return 16 + (count - 1) * SLOT_PITCH;
    }

    private static int leftGroupX(int count) {
        int width = groupWidth(count);
        // Align simple recipes with the machine axes and leave space for the arrow on four-output pages.
        return Math.min(WIDTH / 2 - 36 - width / 2, WIDTH / 2 - 10 - width);
    }

    public static void draw(RecipePage page, GuiGraphics graphics) {
        var font = Minecraft.getInstance().font;
        if (page.slots().stream().anyMatch(slot -> slot.role() == RecipePage.Role.OUTPUT)) {
            graphics.drawCenteredString(font, "→", WIDTH / 2, 10, 0xFF707070);
        }
        for (int index = 0; index < page.lines().size(); index++) {
            var detail = page.lineText(index);
            int y = DETAIL_Y + index * DETAIL_SPACING;
            if (font.width(detail) > DETAIL_WIDTH) {
                var clipped = font.substrByWidth(detail, DETAIL_WIDTH - font.width("…"));
                graphics.drawString(font, Component.literal(clipped.getString() + "…"), DETAIL_X, y, 0xFF404040, false);
            } else {
                graphics.drawString(font, detail, DETAIL_X, y, 0xFF404040, false);
            }
        }
    }

    /** The full text of the line under the mouse if it is drawn shortened. */
    @Nullable
    public static Component shortenedLine(RecipePage page, double mouseX, double mouseY) {
        if (mouseX >= DETAIL_X && mouseX < DETAIL_X + DETAIL_WIDTH && mouseY >= DETAIL_Y) {
            int row = (int) ((mouseY - DETAIL_Y) / DETAIL_SPACING);
            if (row < page.lines().size()) {
                var detail = page.lineText(row);
                if (Minecraft.getInstance().font.width(detail) > DETAIL_WIDTH) {
                    return detail;
                }
            }
        }
        return null;
    }
}
