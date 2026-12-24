package dev.mekenthalpy.machine;

/** Coordinates shared by the single-block inventories and their Mekanism screens. */
public final class SingleMachineLayout {
    // Slot positions point to the item, one pixel inside the 18 px frame.
    public static final int SLOT = 18;
    public static final int CENTER_X = 80;
    public static final int INPUT_X = CENTER_X - 2 * SLOT;
    public static final int OUTPUT_X = CENTER_X + 2 * SLOT;
    public static final int LEFT_X = 18;
    public static final int RIGHT_X = 142;
    public static final int MIDDLE_Y = 35;
    public static final int TOP_Y = MIDDLE_Y - SLOT;
    public static final int BOTTOM_Y = MIDDLE_Y + SLOT;
    public static final int PAIR_TOP_Y = MIDDLE_Y - SLOT / 2;
    public static final int PAIR_BOTTOM_Y = PAIR_TOP_Y + SLOT;

    // The horizontal centre of a slot is x + 8. Retain MEK's native 25 x 9 progress bar.
    public static final int PROGRESS_X = CENTER_X + 8 - 13;
    public static final int PROGRESS_Y = MIDDLE_Y + 8 - 5;
    public static final int TANK_Y = MIDDLE_Y + 8 - 24;
    public static final int POWER_X = 164;
    public static final int POWER_Y = TOP_Y - 1;

    // Three columns of ingredients use the ordinary slot pitch. The formula and
    // processing bar fit between the grid and the pair of result slots.
    public static final int FABRICATOR_PROGRESS_X = RIGHT_X - 2 * SLOT;
    public static final int FABRICATOR_FORMULA_X = FABRICATOR_PROGRESS_X + 5;

    private SingleMachineLayout() {
    }
}
