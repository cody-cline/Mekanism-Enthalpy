package dev.mekenthalpy.integration.mekanism;

import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.config.UpgradeServerConfig;
import dev.mekenthalpy.mixin.NativeEnergyUsageAccessor;
import dev.mekenthalpy.mixin.NativeRecipeOperationsAccessor;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import dev.mekenthalpy.upgrade.MachineUpgrades.PaceChange;
import dev.mekenthalpy.upgrade.MachineUpgrades.Stats;
import java.math.BigDecimal;
import java.math.RoundingMode;
import mekanism.api.Upgrade;
import mekanism.api.chemical.IChemicalTank;
import mekanism.api.recipes.cache.CachedRecipe;
import mekanism.api.recipes.cache.ItemStackConstantChemicalToObjectCachedRecipe.ChemicalUsageMultiplier;
import mekanism.common.capabilities.energy.MachineEnergyContainer;
import mekanism.common.config.MekanismConfig;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.factory.TileEntityFactory;
import mekanism.common.tile.prefab.TileEntityProgressMachine;
import mekanism.common.util.MekanismUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * What each lane of a machine does and costs per tick at its present speed.
 * Recipes and buffers ask several times per lane per tick, so the installed parts are only read once per tick.
 */
public final class LaneStats {
    private static final int BUFFERED_TICKS = 4;
    // Mekanism's smallest tank, 1,000 mB in the pigment mixer, holds four ticks of this many operations.
    private static final int NATIVE_TANK_OPERATIONS = 250;
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<Object>> PARTS = attachment("installed_upgrades");
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<Object>> PROFILE = attachment("processing_profile");

    public interface Host {
        LaneStats mekenthalpy$laneStats();
    }

    /** Short work uses more in one tick than in the next. The buffers follow the highest use of the last second. */
    private static final class Peak {
        private long value, until;

        private long of(long present, long now) {
            if (present >= value || now > until) {
                value = present;
                until = now + 20;
            }
            return value;
        }
    }

    private static final class Lane {
        private Stats stats;
        private boolean paid;
        private int recipeCost = 1;
        private CachedRecipe<?> work;
        private int baseTicks;
        private long nativeUsage = -1;
        private long energy;
    }

    private final TileEntityMekanism tile;
    private final Lane[] lanes;
    private long tick;
    private Object parts, profile, limits, rules;
    private Stats base;
    private double speed;
    private long totalUsage = -1, totalEnergy, totalChemical = -1;
    private Peak energyPeak = new Peak(), chemicalPeak = new Peak();

    public LaneStats(TileEntityMekanism tile) {
        this.tile = tile;
        lanes = new Lane[MachineUpgrades.lanes(tile)];
        for (int line = 0; line < lanes.length; line++) {
            lanes[line] = new Lane();
        }
    }

    private static DeferredHolder<AttachmentType<?>, AttachmentType<Object>> attachment(String name) {
        return DeferredHolder.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, name));
    }

    /** Only for a machine in a world, on the server thread. */
    public static LaneStats of(TileEntityMekanism tile) {
        return ((Host) tile).mekenthalpy$laneStats();
    }

    public static boolean active(TileEntityMekanism tile) {
        return tile.getLevel() instanceof ServerLevel level && level.getServer().isSameThread() && !tile.isRemoved()
                && (MachineUpgrades.hasInstalledParts(tile) || MachineUpgrades.carriesProcessingProfile(tile));
    }

    private void refresh() {
        long now = tile.getLevel().getGameTime();
        var installed = tile.getExistingDataOrNull(PARTS);
        var saved = tile.getExistingDataOrNull(PROFILE);
        var config = UpgradeServerConfig.limits();
        var loaded = tile.getLevel() instanceof ServerLevel level ? MachineUpgrades.loadedRules(level) : null;
        if (base != null && tick == now && parts == installed && profile == saved && limits == config && rules == loaded) {
            return;
        }
        for (var lane : lanes) {
            lane.stats = null;
        }
        if (parts != installed || limits != config || rules != loaded) {
            energyPeak = new Peak();
            chemicalPeak = new Peak();
        }
        base = MachineUpgrades.stats(tile);
        speed = 0;
        totalUsage = totalChemical = -1;
        tick = now;
        parts = installed;
        limits = config;
        rules = loaded;
        profile = tile.getExistingDataOrNull(PROFILE);
    }

    /** Values that are the same for every lane. */
    public Stats shared() {
        refresh();
        return base;
    }

    /** Live speed from the installed parts, for machines without work in progress. */
    public double speed() {
        refresh();
        if (speed == 0) {
            speed = MachineUpgrades.speed(tile);
        }
        return speed;
    }

    public Stats stats(int line) {
        return lane(line).stats;
    }

    private Lane lane(int line) {
        refresh();
        // Addon factories only have one duration for all their lanes.
        int index = tile instanceof ForeignFactoryTiming ? 0 : line;
        var lane = lanes[index];
        boolean paid = MekanismMachineSupport.hasPaidProcessing(tile, index);
        if (lane.stats == null || lane.paid != paid) {
            lane.stats = base.forLane(tile, index);
            lane.paid = paid;
            lane.nativeUsage = -1;
            totalUsage = totalChemical = -1;
            // Reading a lane can save its new speed. The other lanes are still right.
            profile = tile.getExistingDataOrNull(PROFILE);
        }
        return lane;
    }

    /** A smelting recipe can cost several times the machine's normal power. */
    public void recipe(int line, CachedRecipe<?> work, int multiplier) {
        lanes[line].work = work;
        lanes[line].recipeCost = multiplier;
        totalUsage = -1;
    }

    /** The recipe counts its own ticks and overwrites what the machine shows and saves, so both have to change. */
    void changeProgress(int[] progress, int line, PaceChange change) {
        progress[line] = change.progress(progress[line]);
        if (lanes[line].work != null) ((NativeRecipeOperationsAccessor) lanes[line].work).mekenthalpy$setOperatingTicks(progress[line]);
    }

    public int ticks(int line) {
        int nativeTicks = tile instanceof TileEntityFactory<?> factory ? factory.getTicksRequired()
                : MekanismUtils.getTicks(tile, MekanismMachineSupport.nativeProcessingBaseTicks(tile));
        return stats(line).processingTicks(nativeTicks);
    }

    /** Batches of one lane that can finish in the same tick. */
    public int operations(int line) {
        if (MeSingleMachine.continuous(tile)) {
            return MeSingleMachine.operations(tile, 1);
        }
        return switch (tile) {
            case TileEntityProgressMachine<?> machine -> machine.getOperationsPerTick();
            case ForeignFactoryTiming factory -> factory.mekenthalpy$operationsPerTick();
            case TileEntityFactory<?> factory -> stats(line).processingOperations(
                    MekanismUtils.getTicksD(tile, MekanismMachineSupport.nativeProcessingBaseTicks(tile)), factory.getOperationsPerTick());
            default -> 1;
        };
    }

    /** The machine's own usage. Each lane of a factory adds the price of its speed, so that is left out there. */
    public long sharedEnergy(long nativeUsage) {
        if (nativeUsage <= 0 || !(tile instanceof TileEntityFactory<?>)) return energy(0, nativeUsage);
        var stats = shared();
        return stats.effectiveUsageMultiplier().divide(stats.processingBoost().energy(), 12, RoundingMode.HALF_UP)
                .multiply(BigDecimal.valueOf(nativeUsage)).setScale(0, RoundingMode.UP).longValue();
    }

    /** Joules per tick for each batch of this lane, from the machine's usage with only Mekanism's energy upgrades. */
    public long energy(int line, long nativeUsage) {
        if (nativeUsage <= 0) return nativeUsage;
        if (tile instanceof DelayedMachine) {
            return DelayedMachine.energyPerTick(tile, shared().energyPerTick(nativeUsage));
        }
        var lane = lane(line);
        int baseTicks = MekanismMachineSupport.nativeProcessingBaseTicks(tile);
        if (lane.nativeUsage != nativeUsage || lane.baseTicks != baseTicks) {
            lane.energy = MeSingleMachine.continuous(tile) ? MeSingleMachine.operationCost(tile, lane.stats, nativeUsage)
                    : baseTicks == 0 ? lane.stats.energyPerTick(nativeUsage) : lane.stats.processingEnergyPerTick(tile, baseTicks, nativeUsage);
            lane.nativeUsage = nativeUsage;
            lane.baseTicks = baseTicks;
        }
        return lane.energy;
    }

    public static long recipeEnergy(TileEntityFactory<?> factory, int line) {
        var stats = of(factory);
        return times(stats.energy(line, nativeUsage(factory.getEnergyContainer())), stats.lanes[line].recipeCost);
    }

    public static long nativeUsage(MachineEnergyContainer<?> energy) {
        return ((NativeEnergyUsageAccessor) energy).mekenthalpy$nativeUsage();
    }

    /** Fast lanes would stall between deliveries if the buffer held less than a few ticks of what they use together. */
    public long energyCapacity(long nativeCapacity, long nativeUsage) {
        long present = tile instanceof LaneEnergyUser user ? user.mekenthalpy$laneUsage() : active(tile) ? usage(nativeUsage) : 0;
        return Math.max(shared().energyCapacity(nativeCapacity), times(energyPeak.of(present, tick), BUFFERED_TICKS));
    }

    private long usage(long nativeUsage) {
        refresh();
        if (totalUsage != nativeUsage) {
            long sum = 0;
            for (int line = 0; line < lanes.length; line++) {
                long lane = times(times(energy(line, nativeUsage), lanes[line].recipeCost), operations(line));
                sum += Math.min(lane, Long.MAX_VALUE - sum);
            }
            totalUsage = nativeUsage;
            totalEnergy = sum;
        }
        return totalEnergy;
    }

    public long chemicalCapacity(long nativeCapacity, IChemicalTank tank) {
        long capacity = Math.max(shared().processingChemicalCapacity(nativeCapacity), operationTank(nativeCapacity));
        // The first tank pays for the work, a second one holds the product.
        if (!active(tile) || !tile.supportsUpgrade(Upgrade.CHEMICAL) || tile.getChemicalTanks(null).getFirst() != tank) return capacity;
        if (totalChemical < 0) {
            long sum = 0;
            for (int line = 0; line < lanes.length; line++) {
                sum += Math.ceilDiv(chemicalPerItem(line), ticks(line)) * operations(line);
            }
            totalChemical = sum;
        }
        return Math.max(capacity, times(chemicalPeak.of(totalChemical, tick), BUFFERED_TICKS));
    }

    public int fluidCapacity(int nativeCapacity) {
        return (int) Math.min(Integer.MAX_VALUE, Math.max(shared().processingFluidCapacity(nativeCapacity), operationTank(nativeCapacity)));
    }

    private long operationTank(long nativeCapacity) {
        return MeSingleMachine.continuous(tile) ? Math.ceilDiv(times(nativeCapacity, operations(0)), NATIVE_TANK_OPERATIONS) : 0;
    }

    private long chemicalPerItem(int line) {
        int baseTicks = MekanismMachineSupport.nativeProcessingBaseTicks(tile);
        if (!tile.supportsUpgrade(Upgrade.CHEMICAL)) return baseTicks;
        return Math.round(baseTicks * stats(line).processingBoost().speed()
                * Math.pow(MekanismConfig.general.maxUpgradeMultiplier.get(), -MekanismUtils.fractionUpgrades(tile, Upgrade.CHEMICAL)));
    }

    /**
     * Mekanism's random chemical use is an average per tick, so a shorter recipe would use less.
     * Accelerated lanes use a fixed amount per item instead, split evenly over their ticks.
     */
    public static ChemicalUsageMultiplier chemicalUse(TileEntityMekanism tile, int line, ChemicalUsageMultiplier nativeUse) {
        return (usedSoFar, operatingTicks) -> {
            if (!boosted(tile, line)) return nativeUse.getToUse(usedSoFar, operatingTicks);
            var stats = of(tile);
            long total = stats.chemicalPerItem(line);
            int ticks = stats.ticks(line);
            return total * (operatingTicks + 1) / ticks - total * operatingTicks / ticks;
        };
    }

    public static boolean boosted(TileEntityMekanism tile, int line) {
        return active(tile) && of(tile).stats(line).processingBoost().time().compareTo(BigDecimal.ONE) != 0;
    }

    /** For addon factories that do not say how far the item is. The average is exact, the rest is rounded at random. */
    public int averageChemicalUse() {
        int ticks = ticks(0);
        return (int) ((chemicalPerItem(0) + tile.getLevel().random.nextInt(ticks)) / ticks);
    }

    private static long times(long value, int factor) {
        return value > Long.MAX_VALUE / factor ? Long.MAX_VALUE : value * factor;
    }
}
