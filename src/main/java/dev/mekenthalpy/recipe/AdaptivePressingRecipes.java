package dev.mekenthalpy.recipe;

import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.item.EnthalpyItems;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.neoforged.neoforge.common.crafting.CompoundIngredient;
import net.neoforged.neoforge.common.crafting.DataComponentIngredient;
import net.neoforged.neoforge.common.crafting.DifferenceIngredient;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import org.jetbrains.annotations.Nullable;

/** Adapts ordinary compacting crafts when the same items can be separated at exactly the original ratio. */
public final class AdaptivePressingRecipes {
    private static final Map<RecipeManager, List<RecipeHolder<SolidProcessingRecipe>>> CACHE = new WeakHashMap<>();

    private AdaptivePressingRecipes() {}

    public static synchronized void invalidate(RecipeManager manager) {
        CACHE.remove(manager);
    }

    public static synchronized List<RecipeHolder<SolidProcessingRecipe>> recipes(RecipeManager manager) {
        return CACHE.computeIfAbsent(manager, AdaptivePressingRecipes::build);
    }

    private static List<RecipeHolder<SolidProcessingRecipe>> build(RecipeManager manager) {
        var explicit = explicitRecipes(manager);
        var rule = AdaptiveProcessingRule.active(manager, "reversible_packing");
        if (rule == null) return explicit;

        var crafts = manager.getAllRecipesFor(RecipeType.CRAFTING).stream().sorted(Comparator.comparing(RecipeHolder::id))
                .map(RecipeHolder::value).filter(AdaptivePressingRecipes::isOrdinary).toList();
        var reverse = new HashMap<Item, Set<Product>>();
        for (var craft : crafts) {
            var ingredients = craft.getIngredients();
            if (ingredients.size() != 1) continue;
            var result = craft.getResultItem(RegistryAccess.EMPTY);
            if (!standard(result) || result.getCount() != 4 && result.getCount() != 9) continue;

            var unpacked = new Product(result.getItem(), result.getCount());
            for (var sample : ingredients.getFirst().getItems()) {
                if (standard(sample) && !sample.is(unpacked.item())) {
                    reverse.computeIfAbsent(sample.getItem(), ignored -> new LinkedHashSet<>()).add(unpacked);
                }
            }
        }

        var products = new LinkedHashMap<Route, Set<Product>>();
        var pairs = new LinkedHashSet<Pair>();
        for (var craft : crafts) {
            var ingredients = craft.getIngredients();
            var packed = craft.getResultItem(RegistryAccess.EMPTY);
            int count = ingredients.size();
            if ((count != 4 && count != 9) || packed.getCount() != 1 || !standard(packed)) continue;
            if (craft instanceof ShapedRecipe shaped && (shaped.getWidth() != shaped.getHeight() || shaped.getWidth() * shaped.getHeight() != count)) continue;

            for (var loose : reverse.getOrDefault(packed.getItem(), Set.of())) {
                var material = loose.item().getDefaultInstance();
                if (loose.count() != count || !ingredients.stream().allMatch(ingredient -> ingredient.test(material))) continue;
                var pack = new Route(loose.item(), count, count == 4 ? EnthalpyItems.PACKING_2X2_DIE.get() : EnthalpyItems.PACKING_3X3_DIE.get());
                var unpack = new Route(packed.getItem(), 1, EnthalpyItems.UNPACKING_DIE.get());
                var block = new Product(packed.getItem(), 1);
                pairs.add(new Pair(pack, unpack, block, loose));
                products.computeIfAbsent(pack, ignored -> new LinkedHashSet<>()).add(block);
                products.computeIfAbsent(unpack, ignored -> new LinkedHashSet<>()).add(loose);
            }
        }

        var result = new ArrayList<>(explicit);
        for (var pair : pairs) {
            // One input and die must identify a single result in both directions.
            if (products.get(pair.pack()).size() == 1 && products.get(pair.unpack()).size() == 1) {
                add(manager, result, explicit, rule, pair.pack(), pair.block());
                add(manager, result, explicit, rule, pair.unpack(), pair.loose());
            }
        }
        return List.copyOf(result);
    }

    private static List<RecipeHolder<SolidProcessingRecipe>> explicitRecipes(RecipeManager manager) {
        var sorted = manager.getAllRecipesFor(SolidProcessingRecipe.Kind.PRESSING.type()).stream()
                .sorted(Comparator.comparing(RecipeHolder::id)).toList();
        var nativePacking = new HashMap<Packing, ClaimedRecipeInputs>();
        for (var holder : sorted) {
            var path = holder.id().getPath();
            var recipe = holder.value();
            var operation = operation(recipe);
            if (operation != null && holder.id().getNamespace().equals(Enthalpy.MOD_ID) && path.startsWith("integration/")
                    && (path.contains("/press/pack/") || path.contains("/press/unpack/"))) {
                nativePacking.computeIfAbsent(new Packing(operation.mold(), operation.inputCount()), ignored -> new ClaimedRecipeInputs())
                        .add(recipe.input().ingredient());
            }
        }
        var coverage = new HashMap<Operation, ClaimedRecipeInputs>();
        var catalog = new ArrayList<RecipeHolder<SolidProcessingRecipe>>(sorted.size());
        for (var holder : sorted) {
            var recipe = holder.value();
            var operation = operation(recipe);
            if (operation != null && holder.id().getNamespace().equals(Enthalpy.MOD_ID)
                    && holder.id().getPath().startsWith("pressing/foundation_packing/")) {
                var claimed = nativePacking.get(new Packing(operation.mold(), operation.inputCount()));
                if (claimed != null) {
                    var input = recipe.input();
                    var remaining = claimed.remaining(input.ingredient());
                    if (remaining == null) {
                        recipe = recipe.withResumeOnly(true);
                    } else if (remaining != input.ingredient()) {
                        recipe = recipe.withInput(new SizedIngredient(remaining, input.count()));
                    }
                    operation = operation(recipe);
                }
            }
            if (operation != null) {
                var covered = coverage.computeIfAbsent(operation, ignored -> new ClaimedRecipeInputs());
                var input = recipe.input().ingredient();
                if (covered.remaining(input) == null) {
                    recipe = recipe.withResumeOnly(true);
                } else {
                    covered.add(input);
                }
            }
            if (recipe == holder.value()) {
                catalog.add(holder);
            } else {
                // Batches paid before a native route claimed their input can still finish under the original definition.
                MaterialRecipeHistory.keepDefinition(holder.value(), recipe);
                catalog.add(new RecipeHolder<>(holder.id(), recipe));
            }
        }
        return List.copyOf(catalog);
    }

    @Nullable
    private static Operation operation(SolidProcessingRecipe recipe) {
        if (recipe.resumeOnly() || recipe.mold().isEmpty() || recipe.primary().isEmpty() || recipe.secondary().isPresent()
                || recipe.liquid().isPresent() || recipe.fluidInput().isPresent() || recipe.reagent().isPresent()
                || recipe.itemYields().isPresent()) return null;
        var output = recipe.primary();
        return new Operation(recipe.mold().orElseThrow(), recipe.input().count(), output.getItem(), output.getComponents(),
                output.getCount(), recipe.ticks(), recipe.energyPerTick(), recipe.experienceHundredths());
    }

    private static boolean isOrdinary(CraftingRecipe recipe) {
        if (recipe.getClass() != ShapedRecipe.class && recipe.getClass() != ShapelessRecipe.class) return false;
        var ingredients = recipe.getIngredients();
        int count = ingredients.size();
        return (count == 1 || count == 4 || count == 9) && !recipe.isSpecial() && !recipe.isIncomplete()
                && ingredients.stream().allMatch(ingredient -> !ingredient.isEmpty() && ingredient.isSimple());
    }

    private static boolean standard(ItemStack stack) {
        return !stack.isEmpty() && stack.getCount() <= stack.getMaxStackSize()
                && stack.getComponentsPatch().isEmpty() && !stack.hasCraftingRemainingItem();
    }

    private static void add(RecipeManager manager, List<RecipeHolder<SolidProcessingRecipe>> result,
                            List<RecipeHolder<SolidProcessingRecipe>> explicit, AdaptiveProcessingRule rule, Route route, Product product) {
        var materialId = BuiltInRegistries.ITEM.getKey(route.item());
        String mode = route.count() == 1 ? "unpack" : "pack_" + route.count();
        var id = ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID,
                "adaptive/press/" + mode + "/" + materialId.getNamespace() + "/" + materialId.getPath());
        if (manager.byKey(id).isPresent()) return;
        var input = route.item().getDefaultInstance();
        var die = remainingDies(explicit, input, route.die());
        if (die == null) return;
        var recipe = new SolidProcessingRecipe(SolidProcessingRecipe.Kind.PRESSING,
                new SizedIngredient(DataComponentIngredient.of(true, input), route.count()), new ItemStack(product.item(), product.count()),
                Optional.empty(), Optional.empty(), Optional.of(die), Optional.empty(), Optional.empty(),
                rule.ticks(), rule.energyPerTick(), 0, Optional.empty(), false);
        result.add(new RecipeHolder<>(id, recipe));
    }

    @Nullable
    private static Ingredient remainingDies(List<RecipeHolder<SolidProcessingRecipe>> explicit, ItemStack input, Item die) {
        var exclusions = new ArrayList<Ingredient>();
        var dieStack = die.getDefaultInstance();
        for (var holder : explicit) {
            var recipe = holder.value();
            if (recipe.resumeOnly() || !recipe.input().ingredient().test(input)) continue;
            // Plates are only pressed while the die slot is empty, so they never compete with a die.
            if (recipe.mold().isEmpty() && recipe.reagent().isEmpty() && !recipe.primary().isEmpty()) continue;
            if (recipe.mold().isEmpty()) return null;
            var other = recipe.mold().orElseThrow();
            if (other.isSimple()) {
                if (other.test(dieStack)) return null;
            } else {
                exclusions.add(other);
            }
        }
        var base = Ingredient.of(die);
        return exclusions.isEmpty() ? base : DifferenceIngredient.of(base, CompoundIngredient.of(exclusions.toArray(Ingredient[]::new)));
    }

    private record Operation(Ingredient mold, int inputCount, Item output, DataComponentMap components,
                             int outputCount, int ticks, int energyPerTick, int experience) {}

    private record Packing(Ingredient mold, int inputCount) {}

    private record Route(Item item, int count, Item die) {}

    private record Product(Item item, int count) {}

    private record Pair(Route pack, Route unpack, Product block, Product loose) {}
}
