package dev.mekenthalpy.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.mekenthalpy.integration.mekanism.AugmentableEnergyBuffer;
import dev.mekenthalpy.integration.mekanism.DelayedMachine;
import dev.mekenthalpy.integration.mekanism.LaneStats;
import dev.mekenthalpy.miner.MinerBridge;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.function.Predicate;
import mekanism.api.AutomationType;
import mekanism.api.IContentsListener;
import mekanism.common.capabilities.energy.MachineEnergyContainer;
import mekanism.common.capabilities.energy.MinerEnergyContainer;
import mekanism.common.inventory.container.MekanismContainer;
import mekanism.common.inventory.container.sync.SyncableLong;
import mekanism.common.tile.machine.TileEntityDigitalMiner;
import mekanism.common.util.MekanismUtils;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Retain MEK's miner-specific silk/radius costs in physical mode. Apply capacity to the native buffer only once. */
@Mixin(value = MinerEnergyContainer.class, remap = false)
abstract class DigitalMinerEnergyMixin extends MachineEnergyContainer<TileEntityDigitalMiner> implements AugmentableEnergyBuffer {
    @Unique private boolean mekenthalpy$restoring;
    @Unique private long mekenthalpy$clientCapacity;

    protected DigitalMinerEnergyMixin(long max, long cost, Predicate<AutomationType> extract, Predicate<AutomationType> insert,
                                      TileEntityDigitalMiner tile, IContentsListener listener) {
        super(max, cost, extract, insert, tile, listener);
    }

    @Override
    public long getMaxEnergy() {
        long nativeMax = super.getMaxEnergy();
        if (tile != null && tile.getLevel() instanceof ServerLevel level && level.getServer().isSameThread() && !tile.isRemoved()
                && MachineUpgrades.hasInstalledParts(tile)) {
            long usage = getEnergyPerTick();
            return Math.max(LaneStats.of(tile).shared().energyCapacity(nativeMax), usage > Long.MAX_VALUE / 4 ? Long.MAX_VALUE : usage * 4);
        }
        return tile != null && tile.getLevel() != null && tile.getLevel().isClientSide && mekenthalpy$clientCapacity > 0
                ? mekenthalpy$clientCapacity : nativeMax;
    }

    @ModifyReturnValue(method = "getEnergyPerTick", at = @At("RETURN"))
    private long mekenthalpy$virtualDemand(long physical) {
        if (tile == null || tile.getLevel() == null) return physical;
        var miner = MinerBridge.of(tile);
        if (miner.virtual()) return miner.demand();
        if (tile.getLevel().isClientSide) {
            long displayed = miner.client().perTick();
            return displayed > 0 ? displayed : physical;
        }
        return DelayedMachine.energyPerTick(tile, miner.upgrades().physicalEnergy(physical, tile.getSilkTouch()));
    }

    @Override
    public long nativeCapacity() {
        return MekanismUtils.getMaxEnergy(tile, getBaseMaxEnergy());
    }

    @Override
    public void trackCapacity(MekanismContainer menu) {
        menu.track(SyncableLong.create(this::getMaxEnergy, value -> mekenthalpy$clientCapacity = value));
    }

    @Override
    public long getNeeded() {
        return Math.max(0, super.getNeeded());
    }

    @Override
    protected long clampEnergy(long value) {
        return mekenthalpy$restoring || value <= getEnergy() || tile != null && tile.getLevel() != null && tile.getLevel().isClientSide
                ? value : super.clampEnergy(value);
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider lookup, CompoundTag tag) {
        mekenthalpy$restoring = true;
        try {
            super.deserializeNBT(lookup, tag);
        } finally {
            mekenthalpy$restoring = false;
        }
    }

    @Override
    public void restoreEnergy(long value) {
        mekenthalpy$restoring = true;
        try {
            setEnergy(value);
        } finally {
            mekenthalpy$restoring = false;
        }
    }
}
