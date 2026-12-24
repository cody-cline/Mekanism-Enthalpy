package dev.mekenthalpy.integration.forgebound;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.recipe.RockMeltingRecipe;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import org.slf4j.Logger;

@EventBusSubscriber(modid = Enthalpy.MOD_ID)
public final class ForgeboundMeltingBridge {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String PREFIX = "integration/forgebound/rock_melting/generated/";
    private static final String DATA_RECYCLING = PREFIX + "parts/";
    private static final String NATIVE_MELTING = PREFIX + "authored/";
    private static final int MAX_FURNACE_TEMPERATURE = 1_300;
    private static final int ENERGY_PER_TICK = 50;

    private ForgeboundMeltingBridge() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void addReloadListener(AddReloadListenerEvent event) {
        if (!ModList.get().isLoaded("forgebound") || Binding.PROVIDER == null) {
            return;
        }
        var recipes = event.getServerResources().getRecipeManager();
        event.addListener(new SimplePreparableReloadListener<ResourceManager>() {
            @Override
            protected ResourceManager prepare(ResourceManager resources, ProfilerFiller profiler) {
                return resources;
            }

            @Override
            protected void apply(ResourceManager resources, ResourceManager manager, ProfilerFiller profiler) {
                importRecipes(resources, recipes);
            }
        });
    }

    private static void importRecipes(ResourceManager resources, RecipeManager manager) {
        var provider = Binding.PROVIDER;
        if (provider == null) {
            return;
        }
        try {
            var all = new ArrayList<>(manager.getRecipes());
            var ids = new HashSet<ResourceLocation>();
            all.forEach(holder -> ids.add(holder.id()));
            var existing = manager.getAllRecipesFor(RockMeltingRecipe.TYPE.get());
            var authored = all.stream().filter(holder -> provider.meltingType().isInstance(holder.value()))
                    .map(holder -> new NativeRecipe(holder, false));
            var defaults = provider.defaults(resources).values().stream().map(holder -> new NativeRecipe(holder, true));
            int count = 0;
            for (var entry : Stream.concat(authored, defaults).sorted(Comparator.comparing(recipe -> recipe.holder().id())).toList()) {
                var source = provider.read(entry.holder().value());
                if (source.fluid().isEmpty() || source.fluid().getAmount() > RockMeltingRecipe.TANK_CAPACITY
                        || source.temperature() > MAX_FURNACE_TEMPERATURE
                        || existing.stream().map(RecipeHolder::value)
                                .anyMatch(recipe -> recipe.input().count() == 1 && recipe.input().ingredient().equals(source.ingredient()))) {
                    continue;
                }
                var id = bridgedId(entry.holder().id(), entry.recycling());
                if (ids.add(id)) {
                    int ticks = Math.ceilDiv(source.temperature(), 10);
                    var recipe = new RockMeltingRecipe(new SizedIngredient(source.ingredient(), 1), source.fluid().copy(),
                            ticks, ENERGY_PER_TICK, (long) ticks * ENERGY_PER_TICK, 0);
                    all.add(new RecipeHolder<>(id, recipe));
                    count++;
                }
            }
            if (count > 0) {
                manager.replaceRecipes(all);
            }
            LOGGER.info("Imported {} Forgebound melting recipes into rock melting", count);
        } catch (ReflectiveOperationException exception) {
            LOGGER.error("Could not load the current Forgebound melting catalog", exception);
        }
    }

    private static ResourceLocation bridgedId(ResourceLocation nativeId, boolean recycling) {
        return ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID,
                (recycling ? DATA_RECYCLING : NATIVE_MELTING) + nativeId.getNamespace() + "/" + nativeId.getPath());
    }

    private static int priority(RecipeHolder<RockMeltingRecipe> holder) {
        return isGenerated(holder.id()) ? (isPartRecycling(holder.id()) ? 2 : 1) : 0;
    }

    public static List<RecipeHolder<RockMeltingRecipe>> orderedRecipes(RecipeManager manager) {
        return manager.getAllRecipesFor(RockMeltingRecipe.TYPE.get()).stream()
                .sorted(Comparator.comparingInt(ForgeboundMeltingBridge::priority).thenComparing(RecipeHolder::id)).toList();
    }

    public static boolean isGenerated(ResourceLocation id) {
        return id.getNamespace().equals(Enthalpy.MOD_ID) && id.getPath().startsWith(PREFIX);
    }

    public static boolean isAuthored(ResourceLocation id) {
        return id.getNamespace().equals(Enthalpy.MOD_ID) && id.getPath().startsWith(NATIVE_MELTING);
    }

    public static boolean isPartRecycling(ResourceLocation id) {
        return id.getNamespace().equals(Enthalpy.MOD_ID) && id.getPath().startsWith(DATA_RECYCLING);
    }

    public static FluidStack output(ServerLevel level, RecipeHolder<RockMeltingRecipe> recipe, ItemStack item) {
        var template = recipe.value().output();
        if (!isGenerated(recipe.id())) {
            return template;
        }
        var provider = Binding.PROVIDER;
        if (provider == null) {
            return FluidStack.EMPTY;
        }
        try {
            if (isPartRecycling(recipe.id())) {
                var nativeRecipe = provider.recyclingFor(level, new SingleRecipeInput(item));
                if (nativeRecipe.isEmpty() || !bridgedId(nativeRecipe.orElseThrow().id(), true).equals(recipe.id())) {
                    return FluidStack.EMPTY;
                }
                var result = provider.read(nativeRecipe.orElseThrow().value()).fluid();
                return FluidStack.isSameFluidSameComponents(result, template)
                        ? template.copyWithAmount(Math.min(result.getAmount(), template.getAmount())) : FluidStack.EMPTY;
            }
            var charge = provider.castCharge().invoke(null, item);
            if (charge == null) {
                return template;
            }
            var recordedFluid = (ResourceLocation) provider.chargeFluid().invoke(charge);
            return recordedFluid.equals(BuiltInRegistries.FLUID.getKey(template.getFluid()))
                    ? template.copyWithAmount(Math.min((int) provider.chargeAmount().invoke(charge), template.getAmount()))
                    : FluidStack.EMPTY;
        } catch (ReflectiveOperationException exception) {
            LOGGER.error("Could not resolve the Forgebound melting output for {}", recipe.id(), exception);
            return FluidStack.EMPTY;
        }
    }

    private record Source(Ingredient ingredient, FluidStack fluid, int temperature) {
    }

    private record NativeRecipe(RecipeHolder<?> holder, boolean recycling) {
    }

    private record Provider(Class<?> meltingType, Method ingredient, Method fluid, Method temperature, Method partMelts,
                            Method defaultPartRecyclingRecipe, Method castCharge, Method chargeFluid, Method chargeAmount) {
        @SuppressWarnings("unchecked")
        Map<ResourceLocation, RecipeHolder<?>> defaults(ResourceManager resources) throws ReflectiveOperationException {
            return (Map<ResourceLocation, RecipeHolder<?>>) partMelts.invoke(null, resources);
        }

        @SuppressWarnings("unchecked")
        Optional<RecipeHolder<?>> recyclingFor(ServerLevel level, SingleRecipeInput input) throws ReflectiveOperationException {
            return (Optional<RecipeHolder<?>>) defaultPartRecyclingRecipe.invoke(null, level, input);
        }

        Source read(Object recipe) throws ReflectiveOperationException {
            return new Source((Ingredient) ingredient.invoke(recipe), (FluidStack) fluid.invoke(recipe), (int) temperature.invoke(recipe));
        }
    }

    private static final class Binding {
        private static final Provider PROVIDER = bind();

        private static Provider bind() {
            try {
                var melting = Class.forName("dev.forgebound.metallurgy.MeltingRecipe");
                var metallurgy = Class.forName("dev.forgebound.metallurgy.MetallurgyContent");
                var materials = Class.forName("dev.forgebound.material.MaterialReload");
                var equipment = Class.forName("dev.forgebound.equipment.EquipmentContent");
                var charge = Class.forName("dev.forgebound.equipment.CastCharge");
                return new Provider(melting, melting.getMethod("ingredient"), melting.getMethod("fluid"), melting.getMethod("temperature"),
                        materials.getMethod("partMelts", ResourceManager.class),
                        metallurgy.getMethod("defaultPartRecyclingRecipe", ServerLevel.class, SingleRecipeInput.class),
                        equipment.getMethod("castCharge", ItemStack.class), charge.getMethod("fluid"), charge.getMethod("amount"));
            } catch (ReflectiveOperationException | LinkageError exception) {
                LOGGER.warn("This Forgebound build does not expose the compatible melting operations", exception);
                return null;
            }
        }
    }
}
