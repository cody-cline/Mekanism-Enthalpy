package dev.mekenthalpy.machine;

import dev.mekenthalpy.recipe.InductionCatalystRecipe;
import dev.mekenthalpy.recipe.MachineRecipeIndex;
import dev.mekenthalpy.recipe.MetalReclaimingRecipe;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;

record InductionMineralWork(int primary, boolean secondary, boolean tailings, boolean extraTailings, boolean consumeCatalyst,
                            ResourceLocation catalystId, String catalystSignature, int catalystEnergyMultiplier) {
    private static final int SCALE = MachineUpgrades.MAX_CHANCE;

    static long energy(long base, InductionCatalystRecipe catalyst) {
        return catalyst == null ? base : Math.max(1, Math.round(base * (catalyst.energy() / (double) SCALE)));
    }

    static Plan plan(MetalReclaimingRecipe recipe, MetalReclaimingRecipe.MineralYield mineral,
                     InductionCatalystRecipe catalyst, MachineUpgrades.Stats stats) {
        int guaranteed = mineral.primaryGuaranteed() ? recipe.result().getCount() * SCALE : 0;
        int primary = guaranteed + mineral.primaryBonus();
        if (catalyst != null && !mineral.primaryLocked()) {
            primary = factor(primary, catalyst.primary());
        }
        primary = Math.clamp(primary, mineral.primaryGuaranteed() ? SCALE : 0, recipe.result().getMaxStackSize() * SCALE);
        return new Plan(primary, chance(recipe.byproduct().orElse(null), catalyst, stats),
                chance(mineral.tailings().orElse(null), catalyst, stats),
                chance(mineral.extraTailings().orElse(null), catalyst, stats));
    }

    private static int chance(MetalReclaimingRecipe.Byproduct output, InductionCatalystRecipe catalyst, MachineUpgrades.Stats stats) {
        if (output == null || output.chance() == 0) {
            return 0;
        }
        int chance = output.allowSorting() ? stats.byproductChance(output.chance()) : output.chance();
        return catalyst == null || output.catalystLocked() ? chance
                : Math.min(SCALE, Math.max(catalyst.minimumChance(), factor(chance, catalyst.secondary())));
    }

    private static int factor(int amount, int multiplier) {
        return (int) ((long) amount * multiplier / SCALE);
    }

    record Plan(int primary, int secondaryChance, int tailingsChance, int extraTailingsChance) {
        int minPrimary() {
            return primary / SCALE;
        }

        int maxPrimary() {
            return Math.ceilDiv(primary, SCALE);
        }

        InductionMineralWork sample(RandomSource random, MachineRecipeIndex.Entry<InductionCatalystRecipe> catalyst, MachineUpgrades.Stats stats) {
            int count = primary / SCALE + (random.nextInt(SCALE) < primary % SCALE ? 1 : 0);
            boolean secondary = random.nextInt(SCALE) < secondaryChance;
            boolean tailings = random.nextInt(SCALE) < tailingsChance;
            boolean extra = extraTailingsChance > 0 && random.nextInt(SCALE) < extraTailingsChance;
            return catalyst == null
                    ? new InductionMineralWork(count, secondary, tailings, extra, false, null, "", SCALE)
                    : new InductionMineralWork(count, secondary, tailings, extra,
                            random.nextInt(SCALE) < stats.catalystUseChance(catalyst.holder().value().useChance()),
                            catalyst.holder().id(), catalyst.signature(), stats.catalystEnergyMultiplier());
        }
    }

    CompoundTag save() {
        var stored = new CompoundTag();
        stored.putInt("primary", primary);
        stored.putBoolean("secondary", secondary);
        stored.putBoolean("tailings", tailings);
        if (extraTailings) {
            stored.putBoolean("extra_tailings", true);
        }
        stored.putBoolean("consume_catalyst", consumeCatalyst);
        if (catalystId != null) {
            stored.putString("catalyst", catalystId.toString());
            stored.putString("catalyst_signature", catalystSignature);
            if (catalystEnergyMultiplier != SCALE) {
                stored.putInt("catalyst_energy_multiplier", catalystEnergyMultiplier);
            }
        }
        return stored;
    }

    static InductionMineralWork load(CompoundTag stored) {
        int count = stored.getInt("primary");
        boolean hasCatalyst = stored.contains("catalyst", Tag.TAG_STRING);
        var catalyst = hasCatalyst ? ResourceLocation.tryParse(stored.getString("catalyst")) : null;
        String signature = stored.getString("catalyst_signature");
        boolean consume = stored.getBoolean("consume_catalyst");
        if (!stored.contains("primary", Tag.TAG_INT) || count < 0 || count > 99
                || hasCatalyst && (catalyst == null || signature.isEmpty())
                || consume && catalyst == null) {
            return null;
        }
        return new InductionMineralWork(count, stored.getBoolean("secondary"), stored.getBoolean("tailings"),
                stored.getBoolean("extra_tailings"), consume, catalyst, signature,
                catalyst == null ? SCALE : Math.clamp(stored.getInt("catalyst_energy_multiplier"), SCALE, 4 * SCALE));
    }
}
