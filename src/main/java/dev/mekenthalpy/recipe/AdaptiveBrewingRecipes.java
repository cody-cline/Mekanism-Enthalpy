package dev.mekenthalpy.recipe;

import com.google.common.hash.Hashing;
import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.recipe.SolidProcessingRecipe.Kind;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.brewing.BrewingRecipe;
import net.neoforged.neoforge.common.crafting.DataComponentIngredient;
import net.neoforged.neoforge.common.crafting.SizedIngredient;

/** Bottle recipes derived from the brewing registry for both machine processing and JEI. */
public final class AdaptiveBrewingRecipes {
    private static final List<Item> CONTAINERS = List.of(Items.POTION, Items.SPLASH_POTION, Items.LINGERING_POTION);
    private static final int TICKS = 80;
    private static final int ENERGY_PER_TICK = 30;
    private static final Map<RecipeManager, List<RecipeHolder<SolidProcessingRecipe>>> CACHE = new WeakHashMap<>();
    private static final Map<RecipeManager, List<MachineRecipeIndex.Entry<SolidProcessingRecipe>>> SERVER_INDEX = new WeakHashMap<>();

    private AdaptiveBrewingRecipes() {}

    public static synchronized List<RecipeHolder<SolidProcessingRecipe>> recipes(Level level) {
        return CACHE.computeIfAbsent(level.getRecipeManager(), manager -> build(level, manager));
    }

    public static synchronized List<MachineRecipeIndex.Entry<SolidProcessingRecipe>> entries(ServerLevel level) {
        return SERVER_INDEX.computeIfAbsent(level.getRecipeManager(), manager ->
                new MachineRecipeIndex<SingleRecipeInput, SolidProcessingRecipe>(ignored -> recipes(level),
                        SolidProcessingRecipe.signatureCodecFor(Kind.BREWING)).entries(level));
    }

    public static synchronized void invalidate(RecipeManager manager) {
        CACHE.remove(manager);
        SERVER_INDEX.remove(manager);
    }

    private static List<RecipeHolder<SolidProcessingRecipe>> build(Level level, RecipeManager manager) {
        var explicit = manager.getAllRecipesFor(Kind.BREWING.type()).stream()
                .sorted(Comparator.comparing(RecipeHolder::id)).toList();
        var result = new ArrayList<>(explicit);
        var ids = new HashSet<ResourceLocation>();
        explicit.forEach(holder -> ids.add(holder.id()));
        var brewing = level.potionBrewing();
        var inputs = ItemStackLinkedSet.createTypeAndComponentsSet();
        level.registryAccess().registryOrThrow(Registries.POTION).holders().forEach(potion -> {
            for (var bottle : CONTAINERS) {
                inputs.add(PotionContents.createItemStack(bottle, potion));
            }
        });
        var reagents = ItemStackLinkedSet.createTypeAndComponentsSet();
        BuiltInRegistries.ITEM.stream().map(Item::getDefaultInstance)
                .filter(stack -> !stack.isEmpty() && brewing.isIngredient(stack)).forEach(reagents::add);
        for (var recipe : brewing.getRecipes()) {
            if (recipe instanceof BrewingRecipe named) {
                for (var input : named.getInput().getItems()) {
                    if (!input.isEmpty()) inputs.add(input.copyWithCount(1));
                }
                for (var reagent : named.getIngredient().getItems()) {
                    if (!reagent.isEmpty()) reagents.add(reagent.copyWithCount(1));
                }
            }
        }

        var registries = level.registryAccess();
        for (var input : inputs) {
            for (var reagent : reagents) {
                if (!brewing.hasMix(input, reagent)) continue;
                var output = brewing.mix(reagent.copy(), input.copy());
                if (output.isEmpty() || output.getCount() > output.getMaxStackSize() || ItemStack.matches(input, output)) continue;
                String key = input.save(registries) + "\n" + reagent.save(registries);
                ResourceLocation id = ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID,
                        "brewing/adaptive/" + Hashing.sha256().hashString(key, StandardCharsets.UTF_8));
                if (!ids.add(id)) continue;
                // An explicit recipe owns the pair even if its required item count has not arrived yet.
                boolean covered = explicit.stream().map(RecipeHolder::value).anyMatch(recipe -> !recipe.resumeOnly()
                        && recipe.input().ingredient().test(input)
                        && recipe.reagent().orElseThrow().ingredient().test(reagent));
                var recipe = new SolidProcessingRecipe(Kind.BREWING,
                        new SizedIngredient(DataComponentIngredient.of(true, input), 1), output.copy(),
                        Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                        Optional.of(new SizedIngredient(DataComponentIngredient.of(true, reagent), 1)),
                        TICKS, ENERGY_PER_TICK, Optional.empty(), covered);
                result.add(new RecipeHolder<>(id, recipe));
            }
        }
        return List.copyOf(result);
    }
}
