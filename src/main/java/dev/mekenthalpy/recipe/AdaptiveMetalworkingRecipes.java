package dev.mekenthalpy.recipe;

import com.google.common.collect.MapMaker;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.integration.forgebound.ForgeboundMeltingBridge;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Function;
import java.util.stream.Stream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/** Uses the loaded Productive Metalworks recipes as fallbacks for the Rock Melter. */
public final class AdaptiveMetalworkingRecipes {
    private static final String PROVIDER = "productivemetalworks";
    private static final String MELTING = "adaptive/metalworks/melting/";
    private static final int STANDARD_FOUNDRY_TEMPERATURE = 1_000;
    private static final Map<RecipeManager, List<RecipeHolder<RockMeltingRecipe>>> MELTING_CACHE = new WeakHashMap<>();
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<RockMeltingRecipe, SizedIngredient> MELTING_SOURCES = new MapMaker().weakKeys().makeMap();

    // Exclusions are checked against the current batch, independent of the source's saved processing definition.
    public static final Codec<RockMeltingRecipe> MELTING_SIGNATURE = RockMeltingRecipe.CODEC.codec().xmap(Function.identity(), recipe -> {
        var source = MELTING_SOURCES.get(recipe);
        return source == null ? recipe : new RockMeltingRecipe(source, recipe.output(), recipe.ticks(),
                recipe.energyPerTick(), recipe.minimumEnergy(), recipe.heatRetentionTicks());
    });

    private AdaptiveMetalworkingRecipes() {}

    public static synchronized List<RecipeHolder<RockMeltingRecipe>> melting(RecipeManager manager) {
        return MELTING_CACHE.computeIfAbsent(manager, AdaptiveMetalworkingRecipes::buildMelting);
    }

    public static synchronized void invalidate(RecipeManager manager) {
        MELTING_CACHE.remove(manager);
    }

    public static boolean isMetalworksMelting(ResourceLocation id) {
        return id.getNamespace().equals(Enthalpy.MOD_ID) && id.getPath().startsWith(MELTING);
    }

    public static boolean canChooseMeltingSource(RecipeManager manager) {
        return ModList.get().isLoaded("forgebound") && ModList.get().isLoaded(PROVIDER) && Access.BINDING != null
                && AdaptiveProcessingRule.active(manager, "metalworks_melting") != null;
    }

    private static List<RecipeHolder<RockMeltingRecipe>> buildMelting(RecipeManager manager) {
        var explicit = ForgeboundMeltingBridge.orderedRecipes(manager);
        var rule = AdaptiveProcessingRule.active(manager, "metalworks_melting");
        if (rule == null || !ModList.get().isLoaded(PROVIDER) || Access.BINDING == null) return explicit;
        var access = Access.BINDING;
        var claimed = new ClaimedRecipeInputs();
        explicit.stream().filter(holder -> !ForgeboundMeltingBridge.isGenerated(holder.id()))
                .forEach(holder -> claimed.add(holder.value().input().ingredient()));

        var result = new ArrayList<>(explicit);
        try {
            for (var holder : recipes(manager, "item_melting").sorted(Comparator.comparing(RecipeHolder::id)).toList()) {
                var source = holder.value();
                if (source.getClass() != access.meltingType || access.minTemperature.getInt(source) > STANDARD_FOUNDRY_TEMPERATURE
                        || access.maxTemperature.getInt(source) != 0) continue;
                var nativeOutput = (List<?>) access.melted.get(source);
                if (nativeOutput.size() != 1 || !(nativeOutput.getFirst() instanceof FluidStack output)
                        || output.isEmpty() || output.getAmount() > RockMeltingRecipe.TANK_CAPACITY) continue;
                var input = (Ingredient) access.meltingInput.get(source);
                var remaining = claimed.remaining(input);
                var id = id(MELTING, holder.id());
                if (remaining == null || manager.byKey(id).isPresent()) continue;
                var recipe = new RockMeltingRecipe(new SizedIngredient(remaining, 1), output.copy(),
                        rule.ticks(), rule.energyPerTick(), (long) rule.ticks() * rule.energyPerTick(), 0);
                if (remaining != input) MELTING_SOURCES.put(recipe, new SizedIngredient(input, 1));
                result.add(new RecipeHolder<>(id, recipe));
                claimed.add(input);
            }
        } catch (IllegalAccessException | ClassCastException failure) {
            LOGGER.warn("Could not read Productive Metalworks melting recipes", failure);
            return explicit;
        }
        return List.copyOf(result);
    }

    private static Stream<? extends RecipeHolder<?>> recipes(RecipeManager manager, String name) {
        var type = BuiltInRegistries.RECIPE_TYPE.getOptional(ResourceLocation.fromNamespaceAndPath(PROVIDER, name));
        return type.map(value -> manager.getRecipes().stream().filter(holder -> holder.value().getType() == value))
                .orElseGet(Stream::empty);
    }

    private static ResourceLocation id(String prefix, ResourceLocation source) {
        return ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, prefix + source.getNamespace() + "/" + source.getPath());
    }

    /** Binds only the public recipe data of the optional provider. */
    private static final class Access {
        private static final String PACKAGE = "cy.jdkdigital.productivemetalworks.recipe.";
        private static final Access BINDING = bind();

        private final Class<?> meltingType = Class.forName(PACKAGE + "ItemMeltingRecipe");
        private final Field meltingInput = meltingType.getField("item");
        private final Field melted = meltingType.getField("result");
        private final Field minTemperature = meltingType.getField("minTemperature");
        private final Field maxTemperature = meltingType.getField("maxTemperature");

        private Access() throws ReflectiveOperationException {}

        @Nullable
        private static Access bind() {
            try {
                return new Access();
            } catch (ReflectiveOperationException | LinkageError failure) {
                LOGGER.warn("This Productive Metalworks build does not expose the compatible recipe fields", failure);
                return null;
            }
        }
    }
}
