package dev.mekenthalpy.menu;

import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.integration.mekanism.MekanismMachineSupport;
import dev.mekenthalpy.machine.AutomationTile;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.nio.ByteBuffer;
import mekanism.api.Upgrade;
import mekanism.common.config.MekanismConfig;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.machine.TileEntityElectrolyticSeparator;
import mekanism.common.util.MekanismUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;

/**
 * What the speed parts do right now. All lanes of a factory run at the same speed.
 * The speed is 0 on machines without amplifier slots, the prices are 0 where speed does not change the cost.
 */
public record MachineSpeedPreview(int lanes, double speed, double powerPerItem, double chemicalPerItem) {
    static final MachineSpeedPreview EMPTY = new MachineSpeedPreview(1, 0, 0, 0);

    static MachineSpeedPreview capture(TileEntityMekanism machine) {
        if (!(machine.getLevel() instanceof ServerLevel) || machine.isRemoved()) return EMPTY;
        int lanes = MachineUpgrades.lanes(machine);
        if (!MachineUpgrades.supportsSpeed(machine)) return new MachineSpeedPreview(lanes, 0, 0, 0);
        // Enthalpy's devices take the component's own device rate instead of its processing speed, and that rate costs nothing extra.
        boolean device = !MekanismMachineSupport.supportsProcessingBoost(machine)
                && BuiltInRegistries.BLOCK.getKey(machine.getBlockState().getBlock()).getNamespace().equals(Enthalpy.MOD_ID);
        double paid = device ? MachineUpgrades.amplifierSpeed(machine) : MachineUpgrades.speed(machine);
        double speed = device && !(machine instanceof AutomationTile) ? paid * MachineUpgrades.stats(machine).deviceRateMultiplier().doubleValue() : paid;
        // The separator always pays the normal price, or burning its hydrogen could make free power.
        boolean power = !machine.getEnergyContainers(null).isEmpty() && !(machine instanceof TileEntityElectrolyticSeparator);
        return new MachineSpeedPreview(lanes, speed, power ? paid * MachineUpgrades.amplifierPower(machine) * factor(machine, Upgrade.ENERGY) : 0,
                machine.supportsUpgrade(Upgrade.CHEMICAL) ? paid * factor(machine, Upgrade.CHEMICAL) : 0);
    }

    private static double factor(TileEntityMekanism machine, Upgrade upgrade) {
        return Math.pow(MekanismConfig.general.maxUpgradeMultiplier.get(), -MekanismUtils.fractionUpgrades(machine, upgrade));
    }

    public boolean supported() {
        return speed > 0;
    }

    byte[] pack() {
        return ByteBuffer.allocate(Integer.BYTES + 3 * Double.BYTES)
                .putInt(lanes).putDouble(speed).putDouble(powerPerItem).putDouble(chemicalPerItem).array();
    }

    static MachineSpeedPreview unpack(byte[] data) {
        var buffer = ByteBuffer.wrap(data);
        return new MachineSpeedPreview(buffer.getInt(), buffer.getDouble(), buffer.getDouble(), buffer.getDouble());
    }
}
