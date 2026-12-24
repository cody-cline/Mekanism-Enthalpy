package dev.mekenthalpy.recipe;

import dev.mekenthalpy.Enthalpy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import mekanism.api.recipes.SawmillRecipe;
import mekanism.api.recipes.ingredients.ItemStackIngredient;
import mekanism.common.registries.MekanismItems;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.neoforged.neoforge.common.crafting.SizedIngredient;

/** Adds eligible one-log plank crafts to the existing Mekanism sawing cache, after all explicit recipes. */
public final class AdaptiveSawingRecipes {
    private static final TagKey<Item> LOGS = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, "adaptive_sawing_logs"));

    private AdaptiveSawingRecipes() {}

    public static List<? extends RecipeHolder<?>> supplement(RecipeManager manager, RegistryAccess registries,
                                                            List<? extends RecipeHolder<?>> explicit) {
        if (registries == null) return explicit;
        var claimed = new ClaimedRecipeInputs();
        var ids = new HashSet<ResourceLocation>();
        for (var holder : explicit) {
            ids.add(holder.id());
            if (holder.value() instanceof SawmillRecipe saw && !saw.isIncomplete()) claimed.add(saw.getInput().ingredient().ingredient());
        }
        var result = new ArrayList<RecipeHolder<?>>(explicit);
        var crafts = manager.getAllRecipesFor(RecipeType.CRAFTING).stream()
                .filter(holder -> holder.value().getClass() == ShapelessRecipe.class && holder.value().getIngredients().size() == 1)
                .sorted(Comparator.comparing(RecipeHolder::id)).toList();
        for (var holder : crafts) {
            var craft = holder.value();
            var planks = craft.getResultItem(registries);
            if (!planks.is(ItemTags.PLANKS) || craft.isSpecial() || craft.isIncomplete()) continue;
            int output = planks.getCount() + planks.getCount() / 2;
            if (output > planks.getMaxStackSize()) continue;
            var ingredient = craft.getIngredients().getFirst();
            if (!ingredient.isSimple()) continue;
            var logs = Arrays.stream(ingredient.getItems())
                    .filter(stack -> stack.is(ItemTags.LOGS) && stack.is(LOGS) && !stack.hasCraftingRemainingItem()).toList();
            if (logs.isEmpty()) continue;
            var selected = logs.size() == ingredient.getItems().length ? ingredient : Ingredient.of(logs.stream());
            var remaining = claimed.remaining(selected);
            var id = ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID,
                    "adaptive/sawing/" + holder.id().getNamespace() + "/" + holder.id().getPath());
            if (remaining == null || !ids.add(id)) continue;
            var recipe = new ReclaimingSawingRecipe(ItemStackIngredient.of(new SizedIngredient(remaining, 1)), planks.copyWithCount(output),
                    MekanismItems.SAWDUST.asStack(), 0.25, 1, Optional.empty());
            result.add(new RecipeHolder<>(id, recipe));
            claimed.add(selected);
        }
        return result;
    }
}
