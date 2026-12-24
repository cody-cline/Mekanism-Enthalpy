package dev.mekenthalpy.integration.viewer;

import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.machine.EnvironmentalGeneratorTile;
import dev.mekenthalpy.recipe.DiffuserReagentRecipe;
import dev.mekenthalpy.recipe.FishingBaitRecipe;
import dev.mekenthalpy.recipe.HiveHarvestRecipe;
import dev.mekenthalpy.recipe.InductionCatalystRecipe;
import dev.mekenthalpy.recipe.OrganicCatalystRecipe;
import dev.mekenthalpy.recipe.RockGeneratingRecipe;
import java.math.BigDecimal;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.neoforged.neoforge.fluids.FluidStack;

final class DeviceRecipePages {
    private DeviceRecipePages() {
    }

    static void rock(Level level, List<RecipePage> pages) {
        for (var entry : RecipeCatalog.holders(level, RockGeneratingRecipe.TYPE.get())) {
            var rule = entry.value();
            var page = new RecipePage.Builder(entry.id()).condition(new FluidStack(Fluids.LAVA, 1_000), text("lava_source"));
            blockCondition(page, rule.adjacent().value(), text("adjacent_coolant"));
            rule.below().ifPresent(floor -> blockCondition(page, floor.value(), text("below_device")));
            page.output(rule.result()).line("interval", rule.ticks()).line("extra_lava").addTo(pages);
        }
    }

    static void water(List<RecipePage> pages) {
        new RecipePage.Builder(id("water_accumulating/sources"))
                .condition(new FluidStack(Fluids.WATER, 1_000), text("two_water_sources"))
                .output(new FluidStack(Fluids.WATER, EnvironmentalGeneratorTile.WATER_PER_TICK))
                .line("water_rate", EnvironmentalGeneratorTile.WATER_PER_TICK).line("extra_water").addTo(pages);
    }

    static void hive(Level level, List<RecipePage> pages) {
        for (var entry : RecipeCatalog.holders(level, HiveHarvestRecipe.TYPE.get())) {
            var rule = entry.value();
            new RecipePage.Builder(entry.id()).condition(blocks(level, rule.hives()), text("full_hive"))
                    .output(rule.result()).output(rule.fluid()).line("hive_requirement").addTo(pages);
        }
    }

    static void fishing(Level level, List<RecipePage> pages) {
        var water = new FluidStack(Fluids.WATER, 1_000);
        new RecipePage.Builder(id("fishing_bait/without_bait"))
                .condition(water, text("fishing_pool", BuiltInLootTables.FISHING_FISH.location().toString()))
                .line("unbaited").line("fishing_rolls", 1).addTo(pages);
        for (var entry : RecipeCatalog.holders(level, FishingBaitRecipe.TYPE.get())) {
            var rule = entry.value();
            new RecipePage.Builder(entry.id()).input(rule.ingredient())
                    .condition(water, text("fishing_pool", rule.lootTable().location().toString()))
                    .line("fishing_rolls", decimal(rule.rolls())).line("bait_chance", decimal(rule.consumeChance() * 100F)).addTo(pages);
        }
    }

    static void diffuser(Level level, List<RecipePage> pages) {
        for (var entry : RecipeCatalog.holders(level, DiffuserReagentRecipe.TYPE.get())) {
            var rule = entry.value();
            new RecipePage.Builder(entry.id()).input(rule.ingredient()).line("diffuser_pulses", rule.pulses())
                    .line("diffuser_effect", rule.amplifier(), decimal(rule.duration())).addTo(pages);
        }
    }

    static void mineralCatalysts(Level level, List<RecipePage> pages, boolean milling) {
        var type = milling ? InductionCatalystRecipe.MILLING_TYPE.get() : InductionCatalystRecipe.TYPE.get();
        for (var entry : RecipeCatalog.holders(level, type)) {
            var rule = entry.value();
            new RecipePage.Builder(entry.id()).input(rule.ingredient())
                    .line("catalyst_yields", percent(rule.primary()), percent(rule.secondary()))
                    .line("catalyst_energy", percent(rule.energy()))
                    .line("catalyst_chances", percent(rule.minimumChance()), percent(rule.useChance())).addTo(pages);
        }
    }

    static void organicCatalysts(Level level, List<RecipePage> pages) {
        for (var entry : RecipeCatalog.holders(level, OrganicCatalystRecipe.TYPE.get())) {
            var rule = entry.value();
            var page = new RecipePage.Builder(entry.id()).input(rule.ingredient());
            rule.substitutes().ifPresent(alternative -> page.condition(List.of(alternative.getItems()), text("substitute_nutrient")));
            page.line("organic_yields", percent(rule.harvestMultiplier()), percent(rule.byproductMultiplier()))
                    .line("catalyst_energy", percent(rule.energyMultiplier()))
                    .line("catalyst_chances", percent(rule.minimumChance()), percent(rule.useChance())).addTo(pages);
        }
    }

    private static void blockCondition(RecipePage.Builder page, Block block, Component tip) {
        var fluid = block.defaultBlockState().getFluidState();
        if (fluid.isEmpty()) {
            page.condition(List.of(new ItemStack(block)), tip);
        } else {
            page.condition(new FluidStack(fluid.getType(), 1_000), tip);
        }
    }

    private static List<ItemStack> blocks(Level level, TagKey<Block> tag) {
        return level.registryAccess().registryOrThrow(Registries.BLOCK).getTag(tag).stream()
                .flatMap(set -> set.stream()).map(holder -> new ItemStack(holder.value())).filter(stack -> !stack.isEmpty()).toList();
    }

    private static String percent(int basisPoints) {
        return BigDecimal.valueOf(basisPoints, 2).stripTrailingZeros().toPlainString();
    }

    private static String decimal(float value) {
        return new BigDecimal(Float.toString(value)).stripTrailingZeros().toPlainString();
    }

    private static Component text(String key, Object... values) {
        return Component.translatable("mekenthalpy.jei." + key, values);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, path);
    }
}
