package dev.mekenthalpy.recipe;

import com.google.common.collect.MapMaker;
import dev.mekenthalpy.Enthalpy;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import mekanism.api.recipes.MekanismRecipeTypes;
import mekanism.api.recipes.basic.BasicCrushingRecipe;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.BlastingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.crafting.CompoundIngredient;
import net.neoforged.neoforge.common.crafting.SizedIngredient;

/** Materializes fallbacks from the active recipe set, shared by machines, factories and JEI. */
public final class AdaptiveProcessingRecipes {
    private static final Map<RecipeManager, Map<Boolean, List<RecipeHolder<MetalReclaimingRecipe>>>> CACHE = new WeakHashMap<>();

    private static final Map<RecipeManager, Map<Boolean, ProcessingIndex>> SERVER_INDICES = new WeakHashMap<>();

    public static synchronized ProcessingIndex index(ServerLevel level, boolean milling) {
        return SERVER_INDICES.computeIfAbsent(level.getRecipeManager(), ignored -> new HashMap<>())
                .computeIfAbsent(milling, ignored -> new ProcessingIndex(new MachineRecipeIndex<MetalReclaimingRecipe.Input, MetalReclaimingRecipe>(
                        manager -> recipes(manager, milling), MetalReclaimingRecipe.PROCESSING_SIGNATURE).entries(level)));
    }

    /** One ordered candidate list per item per reload. Component-sensitive predicates are still evaluated on the real input. */
    public static final class ProcessingIndex {
        private final List<MachineRecipeIndex.Entry<MetalReclaimingRecipe>> all;
        private final Map<Item, List<MachineRecipeIndex.Entry<MetalReclaimingRecipe>>> byItem = new java.util.concurrent.ConcurrentHashMap<>();

        private ProcessingIndex(List<MachineRecipeIndex.Entry<MetalReclaimingRecipe>> all) {
            this.all = all;
        }

        public List<MachineRecipeIndex.Entry<MetalReclaimingRecipe>> all() {
            return all;
        }

        public List<MachineRecipeIndex.Entry<MetalReclaimingRecipe>> candidates(ItemStack stack) {
            if (stack.isEmpty()) return List.of();
            return byItem.computeIfAbsent(stack.getItem(), item -> all.stream()
                    .filter(entry -> canContain(entry, stack) || entry.previous().stream().anyMatch(prior -> canContain(prior, stack))).toList());
        }

        private static boolean canContain(MachineRecipeIndex.Entry<MetalReclaimingRecipe> entry, ItemStack stack) {
            var ingredient = entry.holder().value().scrap().ingredient();
            return !ingredient.isSimple() || ingredient.test(stack);
        }
    }

    private static final Map<MetalReclaimingRecipe, SizedIngredient> SOURCE_INPUTS = new MapMaker().weakKeys().makeMap();

    static SizedIngredient signatureInput(MetalReclaimingRecipe recipe) {
        return SOURCE_INPUTS.getOrDefault(recipe, recipe.scrap());
    }

    private AdaptiveProcessingRecipes() {}

    public static synchronized void invalidate(RecipeManager manager) {
        CACHE.remove(manager);
        SERVER_INDICES.remove(manager);
    }

    public static synchronized List<RecipeHolder<MetalReclaimingRecipe>> recipes(RecipeManager manager, boolean milling) {
        return CACHE.computeIfAbsent(manager, ignored -> new HashMap<>())
                .computeIfAbsent(milling, ignored -> build(manager, milling));
    }

    private static List<RecipeHolder<MetalReclaimingRecipe>> build(RecipeManager manager, boolean milling) {
        var explicit = manager.getAllRecipesFor((milling ? MetalReclaimingRecipe.MILLING_TYPE : MetalReclaimingRecipe.TYPE).get())
                .stream().sorted(Comparator.comparing(RecipeHolder::id)).toList();
        var result = new ArrayList<>(explicit);
        var covered = new ClaimedRecipeInputs();
        var reservedIds = new HashSet<ResourceLocation>();
        for (var holder : explicit) {
            reservedIds.add(holder.id());
            if (!holder.value().resumeOnly()) covered.add(holder.value().scrap().ingredient());
        }
        var output = new Builder(result, covered, reservedIds, milling);
        var crushing = milling ? AdaptiveProcessingRule.active(manager, "mekanism_crushing") : null;
        if (crushing != null) {
            var sources = manager.getAllRecipesFor(MekanismRecipeTypes.TYPE_CRUSHING.get()).stream()
                    .sorted(Comparator.comparing(RecipeHolder::id)).toList();
            for (var holder : sources) {
                // Custom serializers can compute the output from the actual stack. A display example is insufficient.
                if (holder.value().getClass() == BasicCrushingRecipe.class && !holder.value().isIncomplete()) {
                    var recipe = (BasicCrushingRecipe) holder.value();
                    output.add("crushing", holder.id(), recipe.getInput().ingredient(), recipe.getOutputRaw(),
                            crushing, crushing.ticks(), 0, false);
                }
            }
        }
        var blastRule = AdaptiveProcessingRule.active(manager, milling ? "blasting_to_milling" : "metal_blasting");
        if (blastRule != null) addBlasting(manager, output, blastRule);
        return List.copyOf(result);
    }

    private static void addBlasting(RecipeManager manager, Builder output, AdaptiveProcessingRule rule) {
        var sources = manager.getAllRecipesFor(RecipeType.BLASTING).stream().sorted(Comparator.comparing(RecipeHolder::id))
                .filter(holder -> holder.value().getClass() == BlastingRecipe.class && !holder.value().isSpecial()
                        && !holder.value().isIncomplete()).toList();
        // A reverse dust route requires a plain one-for-one dust -> ingot recipe for that specific metal.
        Map<Item, Item> dustForIngot = new HashMap<>();
        for (var holder : sources) {
            var recipe = holder.value();
            var ingot = recipe.getResultItem(RegistryAccess.EMPTY);
            if (!ingot.is(Tags.Items.INGOTS)) continue;
            var source = recipe.getIngredients().getFirst();
            if (!output.milling) {
                var metal = net.neoforged.neoforge.common.crafting.IntersectionIngredient.of(source,
                        CompoundIngredient.of(Ingredient.of(Tags.Items.DUSTS), Ingredient.of(Tags.Items.ORES),
                                Ingredient.of(Tags.Items.RAW_MATERIALS)));
                if (metal.getItems().length > 0) output.add("blasting", holder.id(), new SizedIngredient(metal, 1),
                        ingot, rule, rule.ticks(), 0, false);
            } else if (ingot.getCount() == 1 && ingot.getComponentsPatch().isEmpty() && source.isSimple()) {
                for (var sample : source.getItems()) {
                    if (sameMetal(sample, "dusts/", ingot)) {
                        dustForIngot.merge(ingot.getItem(), sample.getItem(), (a, b) -> preferredDust(ingot, a, b));
                    }
                }
            }
        }
        if (!output.milling) return;
        for (var holder : sources) {
            var recipe = holder.value();
            var ingot = recipe.getResultItem(RegistryAccess.EMPTY);
            var dust = dustForIngot.get(ingot.getItem());
            var input = recipe.getIngredients().getFirst();
            if (dust == null || ingot.getCount() != 1 || !ingot.getComponentsPatch().isEmpty() || !input.isSimple()) continue;
            // Derive only the tagged members of a mixed recipe ingredient.
            for (var stack : input.getItems()) {
                var source = BuiltInRegistries.ITEM.getKey(stack.getItem());
                if (sameMetal(stack, "ores/", ingot)) {
                    output.add("ore_to_dust", source, SizedIngredient.of(stack.getItem(), 1), new ItemStack(dust, 2),
                            rule, rule.ticks(), 0, true);
                } else if (sameMetal(stack, "raw_materials/", ingot)) {
                    output.add("raw_to_dust", source, SizedIngredient.of(stack.getItem(), 1), new ItemStack(dust),
                            rule, rule.ticks(), 2_500, false);
                }
            }
        }
        dustForIngot.entrySet().stream().sorted(Map.Entry.comparingByKey(Comparator.comparing(BuiltInRegistries.ITEM::getKey)))
                .forEach(entry -> output.add("ingot_to_dust", BuiltInRegistries.ITEM.getKey(entry.getKey()),
                        SizedIngredient.of(entry.getKey(), 1), new ItemStack(entry.getValue()), rule,
                        Math.max(1, rule.ticks() / 2), 0, false));
    }

    private static Item preferredDust(ItemStack ingot, Item a, Item b) {
        var metal = BuiltInRegistries.ITEM.getKey(ingot.getItem()).getNamespace();
        var left = BuiltInRegistries.ITEM.getKey(a);
        var right = BuiltInRegistries.ITEM.getKey(b);
        if (left.getNamespace().equals(metal) != right.getNamespace().equals(metal)) return left.getNamespace().equals(metal) ? a : b;
        return left.compareTo(right) <= 0 ? a : b;
    }

    private static boolean sameMetal(ItemStack input, String prefix, ItemStack ingot) {
        return input.getTags().anyMatch(tag -> {
            var name = tag.location();
            if (!name.getNamespace().equals("c") || !name.getPath().startsWith(prefix)) return false;
            var metal = name.getPath().substring(prefix.length());
            return ingot.getTags().anyMatch(other -> other.location().getNamespace().equals("c")
                    && other.location().getPath().equals("ingots/" + metal));
        });
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, path);
    }

    private record Builder(List<RecipeHolder<MetalReclaimingRecipe>> recipes, ClaimedRecipeInputs covered,
                           Set<ResourceLocation> reservedIds, boolean milling) {
        void add(String adapter, ResourceLocation source, SizedIngredient input, ItemStack stack, AdaptiveProcessingRule rule,
                 int ticks, int bonus, boolean gravel) {
            var key = id("adaptive/" + adapter + "/" + source.getNamespace() + "/" + source.getPath());
            if (reservedIds.contains(key) || input.count() > 64 || stack.isEmpty() || stack.getCount() > stack.getMaxStackSize()) return;
            var remaining = covered.remaining(input.ingredient());
            if (remaining == null) return;
            var residue = gravel ? Optional.of(new MetalReclaimingRecipe.Byproduct(new ItemStack(Items.GRAVEL), 2_000, false, true))
                    : Optional.<MetalReclaimingRecipe.Byproduct>empty();
            var yield = new MetalReclaimingRecipe.MineralYield(bonus, true, false, residue, true, Optional.empty());
            var recipe = new MetalReclaimingRecipe(new SizedIngredient(remaining, input.count()), Optional.empty(), stack.copy(),
                    Optional.empty(), ticks, rule.energyPerTick(), Optional.empty(), Optional.of(yield), milling);
            // An unrelated explicit recipe may change the exclusion list while a machine has paid work.
            // Match against the current exclusions but sign the original source ingredient.
            if (remaining != input.ingredient()) SOURCE_INPUTS.put(recipe, input);
            recipes.add(new RecipeHolder<>(key, recipe));
            reservedIds.add(key);
            covered.add(input.ingredient());
        }
    }

}
