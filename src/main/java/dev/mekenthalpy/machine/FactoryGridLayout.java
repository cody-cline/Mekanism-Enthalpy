package dev.mekenthalpy.machine;

import mekanism.common.inventory.container.tile.MekanismTileContainer;
import mekanism.common.registration.impl.ContainerTypeRegistryObject;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.world.entity.player.Inventory;

/** Shared slot and gauge coordinates for the Mekanism menu and its screen. */
public enum FactoryGridLayout {
    // Tank columns, input rows (including shared feeds), output placement.
    DUAL_INPUT(0, 2, Output.DOUBLE),
    TRIPLE_INPUT(0, 3, Output.DOUBLE),
    SAWING(1, 1, Output.DOUBLE),
    COMPACT_PROCESSING(1, 1, Output.SINGLE),
    BREWING(2, 1, Output.LOWER),
    FLUID_TRANSPOSING(2, 1, Output.SINGLE),
    ORGANIC_INFUSING(1, 2, Output.LOWER),
    FLUID_OUTPUT(1, 1, Output.TANK),
    PRESSING(1, 1, Output.SINGLE);

    private enum Output { SINGLE, DOUBLE, LOWER, TANK }

    // Slot coordinates are the 16 px item area, one pixel inside the 18 px MEK frame.
    private static final int SLOT = 18;
    private static final int BASE_WIDTH = 176;
    private static final int PADDING = 7;
    private static final int COLUMN_GAP = 4;
    private static final int PORT_PITCH = SLOT + 2;
    private static final int ARROW_HEIGHT = 20; // ProgressType.DOWN is client-only.
    public static final int POWER_SLOT_X = PADDING + 1;
    public static final int HEADER_INSET = 6;
    public static final int PRIMARY_INPUT_Y = 13 + HEADER_INSET;
    public static final int SECONDARY_INPUT_Y = PRIMARY_INPUT_Y + SLOT;
    public static final int TERTIARY_INPUT_Y = SECONDARY_INPUT_Y + SLOT;
    public static final int FLUID_TANK_Y = 24;
    public static final int FLUID_INPUT_Y = FLUID_TANK_Y + 1;
    public static final int FLUID_SECONDARY_INPUT_Y = FLUID_INPUT_Y + SLOT;
    public static final int FLUID_POWER_X = POWER_SLOT_X;
    public static final int FLUID_POWER_Y = FLUID_INPUT_Y;
    public static final int FLUID_POWER_BAR_Y = FLUID_POWER_Y + SLOT + 1;
    public static final int SHARED_INPUT_X = POWER_SLOT_X + PORT_PITCH;
    public static final int FLUID_BUCKET_Y = FLUID_TANK_Y + 48 + 4 + 1;
    public static final int FLUID_CONTAINER_RETURN_Y = FLUID_BUCKET_Y + SLOT;

    public final int inventoryOffset;
    public final int progressY;
    public final int powerBarY;
    public final int powerBarHeight;
    private final int fluidColumns;
    private final int outputY;

    FactoryGridLayout(int fluidColumns, int inputRows, Output output) {
        this.fluidColumns = fluidColumns;
        int inputBottom = (fluidColumns == 0 ? PRIMARY_INPUT_Y : FLUID_INPUT_Y) - 1 + inputRows * SLOT;
        if (fluidColumns == 0) {
            outputY = inputBottom + ARROW_HEIGHT + 2 * 3 + 1;
        } else {
            outputY = output == Output.LOWER ? FLUID_CONTAINER_RETURN_Y : FLUID_BUCKET_Y;
        }
        // Reserve space under the arrowheads for the melter's horizontal collector.
        progressY = (inputBottom + outputY - 1 - ARROW_HEIGHT) / 2 - (output == Output.TANK ? 3 : 0);
        int bottom = outputY - 1 + (output == Output.DOUBLE ? 2 : 1) * SLOT;
        // The native inventory label starts at y=72. Leave a clear gap above it, including shared outputs.
        inventoryOffset = bottom + 4 - 72;
        powerBarY = fluidColumns == 0 ? PRIMARY_INPUT_Y + SLOT + 1 : FLUID_POWER_BAR_Y;
        powerBarHeight = bottom - powerBarY - 2;
    }

    public int outputY() {
        return outputY;
    }

    public int secondaryOutputY() {
        return outputY + SLOT;
    }

    public static int width(int lines) {
        return panelWidth(lines, 1);
    }

    public static int inventoryXOffset(int lines) {
        return (width(lines) - BASE_WIDTH) / 2;
    }

    public static int processX(int line, int lines) {
        return width(lines) / 2 + laneOffset(line, lines);
    }

    public boolean hasVerticalFluidPorts() {
        return fluidColumns != 0;
    }

    public int panelWidth(int lines) {
        return panelWidth(lines, this == PRESSING ? 2 : Math.max(1, fluidColumns));
    }

    private static int panelWidth(int lines, int columns) {
        if (lines == 1) {
            return BASE_WIDTH;
        }
        int side = PADDING + SLOT + COLUMN_GAP + (columns - 1) * PORT_PITCH;
        int lanes = SLOT + (lines - 1) * lanePitch(lines);
        return Math.max(BASE_WIDTH, lanes + 2 * side);
    }

    public int playerInventoryOffset(int lines) {
        return (panelWidth(lines) - BASE_WIDTH) / 2;
    }

    public int tankX(int port, int lines) {
        return panelWidth(lines) - PADDING - SLOT - (fluidColumns - 1 - port) * PORT_PITCH;
    }

    public int rightSlotX(int lines) {
        return panelWidth(lines) - PADDING - SLOT + 1;
    }

    public int sourceButtonX(int lines) {
        // Centre the 16 px button inside the last 18 px column next to the bucket.
        return tankX(0, lines) - COLUMN_GAP - SLOT + 1;
    }

    public int laneX(int line, int lines) {
        return panelWidth(lines) / 2 + laneOffset(line, lines);
    }

    private static int laneOffset(int line, int lines) {
        return (line - lines / 2) * lanePitch(lines) - 8;
    }

    private static int lanePitch(int lines) {
        return lines == 3 ? 2 * SLOT : SLOT;
    }

    public <TILE extends TileEntityMekanism> MekanismTileContainer<TILE> createMenu(
            ContainerTypeRegistryObject<MekanismTileContainer<TILE>> type, int id, Inventory inventory, TILE tile, int lines) {
        return new MekanismTileContainer<>(type, id, inventory, tile) {
            @Override
            protected int getInventoryXOffset() {
                return super.getInventoryXOffset() + playerInventoryOffset(lines);
            }

            @Override
            protected int getInventoryYOffset() {
                return super.getInventoryYOffset() + inventoryOffset;
            }
        };
    }
}
