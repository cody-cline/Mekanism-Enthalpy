package dev.mekenthalpy.machine;

import dev.mekenthalpy.recipe.MachineRecipeIndex.Entry;
import dev.mekenthalpy.recipe.SolidProcessingRecipe;
import dev.mekenthalpy.recipe.SolidRecipeLink;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import mekanism.common.tile.interfaces.IUpgradeTile;
import mekanism.common.util.MekanismUtils;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jetbrains.annotations.Nullable;

/**
 * A deterministic intermediate cannot share a slot with the next incoming stack.
 * Keep the original input until both stages have been paid and all products can be committed.
 * No extra inventory or stored intermediate is needed when moving or upgrading the machine.
 */
final class LinkedProcessing {
    private static final String PREFIX = "linked/";
    private List<Entry<SolidProcessingRecipe>> indexed;
    private final Map<Entry<SolidProcessingRecipe>, Pair> pairs = new IdentityHashMap<>();

    record Pair(Entry<SolidProcessingRecipe> order, SolidProcessingRecipe first, SolidProcessingRecipe second) {
        int rounds(IUpgradeTile machine, MachineUpgrades.Stats stats) {
            int a = stats.processingOperations(machine, first.ticks());
            int b = stats.processingOperations(machine, second.ticks());
            return (int) ((long) a * b / (a + b));
        }
    }

    static boolean isLinked(String signature) {
        return signature.startsWith(PREFIX);
    }

    @Nullable
    Pair lookup(List<Entry<SolidProcessingRecipe>> recipes, Entry<SolidProcessingRecipe> source) {
        if (indexed != recipes) {
            pairs.clear();
            indexed = recipes;
        }
        if (!pairs.containsKey(source)) {
            var pair = find(recipes, source);
            pairs.put(source, pair);
            if (pair != null) pairs.put(pair.order(), pair);
        }
        return pairs.get(source);
    }

    @Nullable
    private static Pair find(List<Entry<SolidProcessingRecipe>> recipes, Entry<SolidProcessingRecipe> source) {
        if (source.historical()) return null;
        var link = SolidRecipeLink.find(recipes, source, entry -> entry.holder().value());
        if (link == null) return null;
        var target = link.target();
        String key = PREFIX + target.holder().id() + "/" + source.signature().length() + "/" + source.signature() + target.signature();
        var order = new Entry<>(new RecipeHolder<>(source.holder().id(), link.products()), key);
        return new Pair(order, source.holder().value(), target.holder().value());
    }

    /** The phase boundary and both prices are written into the existing paid-line record. Each lane has its own. */
    record Price(int duration, long firstFee, int secondStart, long secondFee, int rounds) {
        static Price of(IUpgradeTile machine, MachineUpgrades.Stats lane, SolidProcessingRecipe recipe, @Nullable Pair pair, int progress) {
            var first = pair == null ? recipe : pair.first();
            int ticks = lane.processingTicks(MekanismUtils.getTicks(machine, first.ticks()));
            long fee = fee(machine, lane, first);
            boolean fresh = progress == 0;
            if (pair == null) {
                return new Price(ticks, fee, 0, 0, fresh && ticks == 1 ? lane.processingOperations(machine, first.ticks()) : 1);
            }
            var second = pair.second();
            int nextTicks = lane.processingTicks(MekanismUtils.getTicks(machine, second.ticks()));
            long nextFee = fee(machine, lane, second);
            if (ticks == 1 && nextTicks == 1 && fee <= Long.MAX_VALUE - nextFee && pair.rounds(machine, lane) > 0) {
                return new Price(1, fee + nextFee, 0, 0, fresh ? pair.rounds(machine, lane) : 1);
            }
            return new Price(ticks + nextTicks, fee, ticks, nextFee, 1);
        }

        private static long fee(IUpgradeTile machine, MachineUpgrades.Stats lane, SolidProcessingRecipe recipe) {
            return lane.processingEnergyPerTick(machine, recipe.ticks(), MekanismUtils.getEnergyPerTick(machine, recipe.energyPerTick()));
        }
    }
}
