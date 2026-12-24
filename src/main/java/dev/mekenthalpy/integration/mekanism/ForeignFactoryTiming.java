package dev.mekenthalpy.integration.mekanism;

import java.util.List;
import mekanism.api.inventory.IInventorySlot;

/** An optional factory that uses the Mekanism recipe cache with its own tile base. */
public interface ForeignFactoryTiming {
    int mekenthalpy$baseTicks();

    boolean mekenthalpy$hasPaidLine();

    int[] mekenthalpy$progress();

    int mekenthalpy$operationsPerTick();

    List<IInventorySlot> mekenthalpy$inputs();

    List<IInventorySlot> mekenthalpy$outputs();

    default int mekenthalpy$nativeBatches() {
        return 1;
    }
}
