package dev.mekenthalpy.mixin;

import dev.mekenthalpy.integration.mekanism.LaneStats;
import mekanism.common.tile.base.TileEntityMekanism;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = TileEntityMekanism.class, remap = false)
abstract class LaneStatsMixin implements LaneStats.Host {
    @Unique private LaneStats mekenthalpy$laneStats;

    @Override
    public LaneStats mekenthalpy$laneStats() {
        if (mekenthalpy$laneStats == null) mekenthalpy$laneStats = new LaneStats((TileEntityMekanism) (Object) this);
        return mekenthalpy$laneStats;
    }
}
