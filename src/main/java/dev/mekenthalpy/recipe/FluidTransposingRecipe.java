package dev.mekenthalpy.recipe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.fluid.PotionFluid;
import dev.mekenthalpy.machine.FluidTransposerBlocks;
import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public record FluidTransposingRecipe(SizedIngredient input, ItemStack result, Optional<SizedFluidIngredient> fluidInput,
                                     Optional<FluidStack> fluidOutput, Optional<Integer> meteringFloor, int ticks, int energyPerTick,
                                     int maximumInputCount, boolean copyPotionContents)
        implements Recipe<SingleRecipeInput> {
    public static final int TANK_CAPACITY = 8_000;
    private static final String ID = "fluid_transposing";
    private static final DeferredRegister<RecipeType<?>> TYPES = DeferredRegister.create(Registries.RECIPE_TYPE, Enthalpy.MOD_ID);
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS = DeferredRegister.create(Registries.RECIPE_SERIALIZER, Enthalpy.MOD_ID);
    public static final DeferredHolder<RecipeType<?>, RecipeType<FluidTransposingRecipe>> TYPE =
            TYPES.register(ID, () -> RecipeType.simple(ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, ID)));
    private static final DeferredHolder<RecipeSerializer<?>, Serializer> SERIALIZER = SERIALIZERS.register(ID, Serializer::new);

    public static final MapCodec<FluidTransposingRecipe> CODEC = RecordCodecBuilder.<FluidTransposingRecipe>mapCodec(builder -> builder.group(
            SizedIngredient.FLAT_CODEC.fieldOf("input").forGetter(FluidTransposingRecipe::input),
            ItemStack.STRICT_CODEC.fieldOf("result").forGetter(FluidTransposingRecipe::result),
            SizedFluidIngredient.FLAT_CODEC.optionalFieldOf("fluid_input").forGetter(FluidTransposingRecipe::fluidInput),
            FluidStack.CODEC.optionalFieldOf("fluid_output").forGetter(FluidTransposingRecipe::fluidOutput),
            Codec.intRange(1, TANK_CAPACITY).optionalFieldOf("metering_floor").forGetter(FluidTransposingRecipe::meteringFloor),
            Codec.intRange(1, 72_000).fieldOf("ticks").forGetter(FluidTransposingRecipe::ticks),
            Codec.intRange(1, 1_000_000_000).fieldOf("energy_per_tick").forGetter(FluidTransposingRecipe::energyPerTick),
            Codec.intRange(1, 64).optionalFieldOf("maximum_input_count", 64).forGetter(FluidTransposingRecipe::maximumInputCount),
            Codec.BOOL.optionalFieldOf("copy_potion_contents", false).forGetter(FluidTransposingRecipe::copyPotionContents)
    ).apply(builder, FluidTransposingRecipe::new)).validate(FluidTransposingRecipe::validate);

    private static DataResult<FluidTransposingRecipe> validate(FluidTransposingRecipe recipe) {
        if (recipe.fluidInput.isPresent() == recipe.fluidOutput.isPresent()) {
            return DataResult.error(() -> "Fluid transposing requires exactly one of fluid_input or fluid_output");
        }
        int inputAmount = recipe.fluidInput.map(SizedFluidIngredient::amount).orElse(0);
        if (recipe.input.count() > recipe.maximumInputCount || inputAmount > TANK_CAPACITY
                || recipe.fluidOutput.filter(output -> output.isEmpty() || output.getAmount() > TANK_CAPACITY).isPresent()) {
            return DataResult.error(() -> "Fluid transposing input or output exceeds slot or tank limits");
        }
        if (recipe.meteringFloor.orElse(0) > inputAmount) {
            return DataResult.error(() -> "metering_floor applies only to infusion and cannot exceed the nominal fluid input");
        }
        if (recipe.copyPotionContents && (inputAmount != PotionFluid.BOTTLE || recipe.meteringFloor.isPresent()
                || recipe.input.count() != 1 || !recipe.result.is(Items.POTION) || recipe.result.getCount() != 1)) {
            return DataResult.error(() -> "Potion bottling fills one potion from one full 250 mB dose");
        }
        return DataResult.success(recipe);
    }

    public boolean acceptsInputFluid(FluidStack fluid) {
        return fluidInput.filter(ingredient -> ingredient.ingredient().test(fluid)).isPresent()
                && (!copyPotionContents || PotionFluid.hasContents(fluid));
    }

    public ItemStack resolveResult(FluidStack fluid) {
        if (!copyPotionContents) {
            return result;
        }
        var bottled = result.copy();
        bottled.set(DataComponents.POTION_CONTENTS, PotionFluid.contents(fluid));
        return bottled;
    }

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        SERIALIZERS.register(bus);
    }

    @Override
    public boolean matches(SingleRecipeInput inventory, Level level) {
        return inventory.item().getCount() <= maximumInputCount && input.test(inventory.item());
    }

    @Override
    public ItemStack assemble(SingleRecipeInput inventory, HolderLookup.Provider registries) {
        return result.copy();
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return false;
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        return result.copy();
    }

    @Override
    public ItemStack getToastSymbol() {
        return new ItemStack(FluidTransposerBlocks.BLOCK.get().asItem());
    }

    @Override
    public boolean isSpecial() {
        return true;
    }

    @Override
    public boolean isIncomplete() {
        return false;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return SERIALIZER.get();
    }

    @Override
    public RecipeType<?> getType() {
        return TYPE.get();
    }

    private static final class Serializer implements RecipeSerializer<FluidTransposingRecipe> {
        private static final StreamCodec<RegistryFriendlyByteBuf, FluidTransposingRecipe> STREAM_CODEC =
                ByteBufCodecs.fromCodecWithRegistries(CODEC.codec());

        @Override
        public MapCodec<FluidTransposingRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, FluidTransposingRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }
}
