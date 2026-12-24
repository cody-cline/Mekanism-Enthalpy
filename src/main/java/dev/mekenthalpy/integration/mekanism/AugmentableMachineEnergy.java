package dev.mekenthalpy.integration.mekanism;

import dev.mekenthalpy.upgrade.MachineUpgrades;
import mekanism.api.IContentsListener;
import mekanism.api.functions.ConstantPredicates;
import mekanism.common.block.attribute.AttributeEnergy;
import mekanism.common.capabilities.energy.MachineEnergyContainer;
import mekanism.common.inventory.container.MekanismContainer;
import mekanism.common.inventory.container.sync.SyncableLong;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.util.MekanismUtils;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

/** Uses Mekanism's native buffer and its native upgrade-adjusted values. */
public final class AugmentableMachineEnergy<TILE extends TileEntityMekanism> extends MachineEnergyContainer<TILE> implements AugmentableEnergyBuffer {
    private final boolean fixedNativeCapacity;
    private boolean restoring;
    private long clientCapacity;

    public AugmentableMachineEnergy(TILE tile, IContentsListener listener) {
        this(tile, validateBlock(tile), listener, false);
    }

    public static <TILE extends TileEntityMekanism> AugmentableMachineEnergy<TILE> output(TILE tile, IContentsListener listener) {
        return new AugmentableMachineEnergy<>(tile, validateBlock(tile), listener, true);
    }

    private AugmentableMachineEnergy(TILE tile, AttributeEnergy energy, IContentsListener listener, boolean output) {
        this(tile, energy.getStorage(), energy.getUsage(), listener, output, false);
    }

    public static <TILE extends TileEntityMekanism> AugmentableMachineEnergy<TILE> generatorOutput(TILE tile, long nativeCapacity,
                                                                                                  IContentsListener listener) {
        return new AugmentableMachineEnergy<>(tile, nativeCapacity, 0, listener, true, true);
    }

    private AugmentableMachineEnergy(TILE tile, long capacity, long usage, IContentsListener listener, boolean output, boolean fixedNativeCapacity) {
        super(capacity, usage, output ? ConstantPredicates.alwaysTrue() : notExternal,
                output ? internalOnly : ConstantPredicates.alwaysTrue(), tile, listener);
        this.fixedNativeCapacity = fixedNativeCapacity;
    }

    @Override
    public long getMaxEnergy() {
        long nativeCapacity = fixedNativeCapacity ? getBaseMaxEnergy() : super.getMaxEnergy();
        if (onServer()) {
            return fixedNativeCapacity && !MachineUpgrades.hasInstalledParts(tile) ? nativeCapacity
                    : LaneStats.of(tile).energyCapacity(nativeCapacity, super.getEnergyPerTick());
        }
        return tile.getLevel() != null && tile.getLevel().isClientSide() && clientCapacity > 0 ? clientCapacity : nativeCapacity;
    }

    @Override
    public long nativeCapacity() {
        return fixedNativeCapacity ? getBaseMaxEnergy() : MekanismUtils.getMaxEnergy(tile, getBaseMaxEnergy());
    }

    @Override
    public void trackCapacity(MekanismContainer menu) {
        menu.track(SyncableLong.create(this::getMaxEnergy, capacity -> clientCapacity = capacity));
    }

    @Override
    public long getEnergyPerTick() {
        long nativeUsage = super.getEnergyPerTick();
        return onServer() ? LaneStats.of(tile).sharedEnergy(nativeUsage) : nativeUsage;
    }

    @Override
    public long getNeeded() {
        return Math.max(0, super.getNeeded());
    }

    @Override
    protected long clampEnergy(long energy) {
        // A capacity reduction can leave valid stored FE above the new limit.
        // Preserve it while draining, restoring or applying the server's client-side sync.
        return restoring || energy <= getEnergy() || tile.getLevel() != null && tile.getLevel().isClientSide()
                ? energy : super.clampEnergy(energy);
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        restoring = true;
        try {
            super.deserializeNBT(provider, tag);
        } finally {
            restoring = false;
        }
    }

    @Override
    public void restoreEnergy(long energy) {
        restoring = true;
        try {
            setEnergy(energy);
        } finally {
            restoring = false;
        }
    }

    public void refund(long reserved) {
        if (reserved <= 0) {
            return;
        }
        long current = getEnergy();
        restoreEnergy(current + Math.min(reserved, Long.MAX_VALUE - current));
    }

    private boolean onServer() {
        return tile.getLevel() instanceof ServerLevel level && level.getServer().isSameThread() && !tile.isRemoved();
    }
}
