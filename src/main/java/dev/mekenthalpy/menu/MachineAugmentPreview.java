package dev.mekenthalpy.menu;

import dev.mekenthalpy.integration.mekanism.MeSingleMachine;
import dev.mekenthalpy.integration.mekanism.MultiblockGeneratorSupport;
import dev.mekenthalpy.integration.mekanism.NativeBinStorage;
import dev.mekenthalpy.integration.mekanism.NativeGenerator;
import dev.mekenthalpy.integration.mekanism.NativeStorageHolding;
import dev.mekenthalpy.integration.mekanism.NativeTankCapacity;
import dev.mekenthalpy.item.Holding;
import dev.mekenthalpy.machine.AquaticEntanglerTile;
import dev.mekenthalpy.machine.CollectorTile;
import dev.mekenthalpy.machine.EnvironmentalGeneratorTile;
import dev.mekenthalpy.machine.ExperienceCondenserTile;
import dev.mekenthalpy.machine.HiveHopperTile;
import dev.mekenthalpy.machine.PotionDiffuserTile;
import dev.mekenthalpy.machine.WorkbenchTile;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.server.level.ServerLevel;

public record MachineAugmentPreview(int sockets, int activeMask, int capacity, int usage, boolean recoveryOnly,
                                    int export, Mode mode, int experience, boolean ejectionSocket, int standbyMask) {
    static final int FIELDS = 9;
    static final MachineAugmentPreview EMPTY = new MachineAugmentPreview(0, 0, 1_000, 1_000, true, 1_000,
            Mode.PROCESSOR, 0, false, 0);

    public enum Mode {
        PROCESSOR, RATE_AND_TANK, RATE_ONLY, TANK_ONLY, WORKBENCH, GENERATOR_OUTPUT, ENERGY_CUBE, STORAGE_TANK, STORAGE_BIN,
        GENERATOR_STORAGE, REACTOR_COOLANT, MINER
    }

    public static MachineAugmentPreview capture(TileEntityMekanism machine) {
        if (!(machine.getLevel() instanceof ServerLevel level) || machine.isRemoved()) {
            return EMPTY;
        }
        var stats = MachineUpgrades.stats(machine);
        var storage = NativeStorageHolding.kind(machine);
        int sources = machine instanceof MachineUpgrades.SourceBoostHost host && stats.sourceRateBonus().signum() > 0
                ? host.extraSources(level) : 0;
        var mode = MeSingleMachine.unpowered(machine) ? Mode.RATE_ONLY : switch (machine) {
            case mekanism.common.tile.machine.TileEntityDigitalMiner ignored -> Mode.MINER;
            case EnvironmentalGeneratorTile generator -> generator.isWater() ? Mode.RATE_AND_TANK : Mode.RATE_ONLY;
            case AquaticEntanglerTile ignored -> Mode.RATE_ONLY;
            case HiveHopperTile ignored -> Mode.TANK_ONLY;
            case CollectorTile ignored -> Mode.TANK_ONLY;
            case PotionDiffuserTile ignored -> Mode.RATE_AND_TANK;
            case ExperienceCondenserTile ignored -> Mode.TANK_ONLY;
            case WorkbenchTile ignored -> Mode.WORKBENCH;
            case MachineUpgrades.ReactorCoolantHost ignored -> Mode.REACTOR_COOLANT;
            case NativeGenerator.OutputLimit ignored -> Mode.GENERATOR_OUTPUT;
            case NativeGenerator ignored -> Mode.GENERATOR_STORAGE;
            default -> switch (storage) {
                case null -> switch (MultiblockGeneratorSupport.formed(machine)) {
                    case MultiblockGeneratorSupport.Power ignored -> Mode.GENERATOR_STORAGE;
                    case MultiblockGeneratorSupport.Generator ignored -> Mode.REACTOR_COOLANT;
                    case null, default -> Mode.PROCESSOR;
                };
                case ENERGY -> Mode.ENERGY_CUBE;
                case BIN -> Mode.STORAGE_BIN;
                case FLUID, CHEMICAL -> Mode.STORAGE_TANK;
            };
        };
        boolean recovery = !MachineAugmentControl.canEquip(machine);
        var capacity = switch (mode) {
            case RATE_ONLY -> MeSingleMachine.unpowered(machine) ? MeSingleMachine.rate(stats) : stats.deviceRateMultiplier(sources);
            case RATE_AND_TANK, TANK_ONLY, WORKBENCH -> stats.deviceRateMultiplier(sources);
            case STORAGE_BIN -> NativeBinStorage.ratio(machine);
            case STORAGE_TANK -> NativeTankCapacity.ratio(machine, storage);
            case REACTOR_COOLANT -> stats.processingFluidMultiplier();
            default -> stats.capacityMultiplier();
        };
        var usage = switch (mode) {
            case RATE_AND_TANK, TANK_ONLY -> stats.deviceTankMultiplier();
            case WORKBENCH -> stats.capacityMultiplier();
            case ENERGY_CUBE -> stats.energyTransferMultiplier();
            case REACTOR_COOLANT -> stats.processingChemicalMultiplier();
            default -> stats.effectiveUsageMultiplier();
        };
        if (mode == Mode.ENERGY_CUBE) {
            var holding = BigDecimal.valueOf(Holding.capacityMultiplier(NativeStorageHolding.enchantments(machine)));
            capacity = capacity.multiply(holding);
            usage = usage.multiply(holding);
        }
        var source = MachineAugmentControl.experienceSource(machine);
        int mask = recovery ? 0 : stats.activeAugmentMask();
        if (mask != 0 && machine instanceof mekanism.common.tile.machine.TileEntityDigitalMiner miner) {
            mask = dev.mekenthalpy.upgrade.MinerUpgrades.displayMask(miner, mask, dev.mekenthalpy.miner.MinerBridge.of(miner).snapshot());
        }
        int standby = mask == 0 ? 0 : MachineUpgrades.standbyMask(machine, stats, sources);
        return new MachineAugmentPreview(recovery ? 0 : stats.slots(), mask & ~standby,
                recovery ? 1_000 : partsPerThousand(capacity), recovery ? 1_000 : partsPerThousand(usage), recovery,
                partsPerThousand(stats.exportMultiplier()), mode,
                source == null ? 0 : source.storedExperience(),
                !recovery && stats.slots() > 0 && MachineUpgrades.ejectionSocketUsable(machine), standby);
    }

    private static int partsPerThousand(BigDecimal value) {
        return value.movePointRight(3).min(BigDecimal.valueOf(Integer.MAX_VALUE)).intValue();
    }

    int[] values() {
        return new int[]{sockets, activeMask, capacity, usage, recoveryOnly ? 1 : 0, export, mode.ordinal(), experience,
                ejectionSocket ? 1 : 0};
    }

    byte[] pack() {
        var buffer = ByteBuffer.allocate((FIELDS + (standbyMask == 0 ? 0 : 1)) * Integer.BYTES);
        for (int value : values()) {
            buffer.putInt(value);
        }
        if (standbyMask != 0) buffer.putInt(standbyMask);
        return buffer.array();
    }

    static MachineAugmentPreview unpack(byte[] data) {
        if (data.length != FIELDS * Integer.BYTES && data.length != (FIELDS + 1) * Integer.BYTES) {
            return EMPTY;
        }
        var buffer = ByteBuffer.wrap(data);
        int sockets = buffer.getInt();
        int active = buffer.getInt();
        int capacity = buffer.getInt();
        int usage = buffer.getInt();
        boolean recovery = buffer.getInt() != 0;
        int export = buffer.getInt();
        int mode = buffer.getInt();
        var modes = Mode.values();
        return new MachineAugmentPreview(sockets, active, capacity, usage, recovery, export,
                mode >= 0 && mode < modes.length ? modes[mode] : Mode.PROCESSOR, buffer.getInt(), buffer.getInt() != 0,
                buffer.hasRemaining() ? buffer.getInt() : 0);
    }
}
