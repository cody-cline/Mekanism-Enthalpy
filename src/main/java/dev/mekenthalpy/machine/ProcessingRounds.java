package dev.mekenthalpy.machine;

import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.function.IntConsumer;
import java.util.function.LongSupplier;
import java.util.function.ToLongFunction;
import java.util.stream.IntStream;
import mekanism.common.tile.interfaces.IUpgradeTile;
import mekanism.common.util.MekanismUtils;
import net.minecraft.resources.ResourceLocation;

/** Extra rounds reuse the machine's normal checks and settle only fresh one-tick batches. */
final class ProcessingRounds {
    private int round;
    private int limit = 1;
    private ResourceLocation recipe;

    static long process(ToLongFunction<ProcessingRounds> advance) {
        var rounds = new ProcessingRounds();
        long energy = 0;
        for (; rounds.round < rounds.limit; rounds.round++) {
            long paid = advance.applyAsLong(rounds);
            if (paid == 0) {
                break;
            }
            energy += paid;
        }
        return energy;
    }

    boolean permits(IUpgradeTile tile, MachineUpgrades.Stats stats, ResourceLocation match, int baseTicks, int duration, int progress) {
        if (round == 0) {
            if (duration == 1 && progress == 0) {
                recipe = match;
                limit = stats.processingOperations(tile, baseTicks);
            }
            return true;
        }
        return duration == 1 && progress == 0 && match.equals(recipe);
    }

    /** Notes the price of a full tick for this lane, whether or not it can pay it now. */
    void wants(EnthalpyConfigurableTile host, long cost) {
        if (round == 0) {
            host.countLaneUsage(cost, limit);
        }
    }

    /** One lane's own time, price and batches per tick for a recipe that all lanes share. */
    record Pace(int duration, long fee, int rounds) {
        static Pace of(IUpgradeTile tile, MachineUpgrades.Stats lane, int baseTicks, long baseEnergy, int progress) {
            int duration = lane.processingTicks(MekanismUtils.getTicks(tile, baseTicks));
            return new Pace(duration, lane.processingEnergyPerTick(tile, baseTicks, MekanismUtils.getEnergyPerTick(tile, baseEnergy)),
                    progress > 0 || duration > 1 ? 1 : lane.processingOperations(tile, baseTicks));
        }
    }

    /**
     * Round 0 advances every lane by one tick. Later rounds only start fresh one-tick batches in lanes fast enough for them,
     * and must keep the shared inputs that lanes already at work still need.
     */
    static void shared(IntStream laneRounds, LongSupplier used, IntConsumer advance) {
        int limit = laneRounds.max().orElse(1);
        for (int round = 0; round < limit; round++) {
            long before = used.getAsLong();
            advance.accept(round);
            if (used.getAsLong() == before) {
                break;
            }
        }
    }
}
