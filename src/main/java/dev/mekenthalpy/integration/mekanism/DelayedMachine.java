package dev.mekenthalpy.integration.mekanism;

import dev.mekenthalpy.upgrade.MachineUpgrades;
import mekanism.common.tile.base.TileEntityMekanism;

/** A machine that waits between single actions, like the electric pump. Speed shortens the wait, down to one action per tick. */
public interface DelayedMachine {
    /** Ticks between two actions at normal speed. */
    int mekenthalpy$nativeDelay();

    static int delay(TileEntityMekanism tile, int nativeDelay) {
        return Math.max(1, (int) Math.ceil(nativeDelay / speed(tile, nativeDelay)));
    }

    /** Speed past one action per tick does nothing, so it is not charged either. */
    static double speed(TileEntityMekanism tile, int nativeDelay) {
        return LaneStats.active(tile) ? Math.clamp(LaneStats.of(tile).speed(), 1, Math.max(1, nativeDelay)) : 1;
    }

    /** Each action costs speed times its normal energy, spread over the ticks it really takes. */
    static long energyPerTick(TileEntityMekanism tile, long usage) {
        int nativeDelay = ((DelayedMachine) tile).mekenthalpy$nativeDelay();
        double speed = speed(tile, nativeDelay);
        return speed == 1 ? usage : (long) Math.ceil(usage * speed * MachineUpgrades.amplifierPower(tile) * nativeDelay / delay(tile, nativeDelay));
    }
}
