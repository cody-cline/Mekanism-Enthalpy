package dev.mekenthalpy.recipe;

import dev.mekenthalpy.Enthalpy;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.crafting.DataComponentIngredient;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.fluids.crafting.DataComponentFluidIngredient;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;

/** Supplies the standard bucket recipes to the machine and recipe viewer. */
public final class ContainerTransposingRecipes {
    private ContainerTransposingRecipes() {
    }

    public static List<RecipeHolder<FluidTransposingRecipe>> available(RecipeManager manager) {
        var explicit = manager.getAllRecipesFor(FluidTransposingRecipe.TYPE.get()).stream()
                .sorted(Comparator.comparing(RecipeHolder::id)).toList();
        var defaults = Defaults.RECIPES.stream()
                .filter(candidate -> explicit.stream().noneMatch(recipe -> overrides(recipe, candidate)))
                .map(DefaultRecipe::holder);
        return Stream.concat(explicit.stream(), defaults).toList();
    }

    private static boolean overrides(RecipeHolder<FluidTransposingRecipe> recipe, DefaultRecipe candidate) {
        return recipe.id().equals(candidate.holder().id())
                || recipe.value().input().ingredient().test(candidate.empty())
                && recipe.value().acceptsInputFluid(candidate.fluid());
    }

    private static List<DefaultRecipe> generate() {
        var bucket = new ItemStack(Items.BUCKET);
        return BuiltInRegistries.FLUID.stream()
                .filter(fluid -> fluid instanceof FlowingFluid && fluid.isSource(fluid.defaultFluidState())
                        && !fluid.defaultFluidState().createLegacyBlock().isAir())
                .sorted(Comparator.comparing(BuiltInRegistries.FLUID::getKey))
                .flatMap(fluid -> create(fluid, bucket).stream())
                .toList();
    }

    private static Optional<DefaultRecipe> create(Fluid fluid, ItemStack empty) {
        var amount = new FluidStack(fluid, FluidType.BUCKET_VOLUME);
        if (amount.isEmpty()) {
            return Optional.empty();
        }
        var handler = empty.copy().getCapability(Capabilities.FluidHandler.ITEM);
        if (handler == null || handler.getTanks() != 1 || handler.fill(amount.copy(), FluidAction.EXECUTE) != amount.getAmount()
                || !FluidStack.matches(handler.getFluidInTank(0), amount)) {
            return Optional.empty();
        }
        var result = handler.getContainer();
        if (result.getCount() != 1 || ItemStack.matches(result, empty)) {
            return Optional.empty();
        }
        var key = BuiltInRegistries.FLUID.getKey(fluid);
        var id = ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, "fluid_transposing/container/bucket/"
                + key.getNamespace() + '/' + key.getPath());
        var input = new SizedIngredient(DataComponentIngredient.of(true, empty), 1);
        var liquid = new SizedFluidIngredient(DataComponentFluidIngredient.of(true, amount), amount.getAmount());
        var recipe = new FluidTransposingRecipe(input, result.copy(), Optional.of(liquid), Optional.empty(),
                Optional.empty(), 40, 25, 0, 64, false);
        return Optional.of(new DefaultRecipe(new RecipeHolder<>(id, recipe), empty, amount));
    }

    private static final class Defaults {
        private static final List<DefaultRecipe> RECIPES = generate();
    }

    private record DefaultRecipe(RecipeHolder<FluidTransposingRecipe> holder, ItemStack empty, FluidStack fluid) {
    }
}
