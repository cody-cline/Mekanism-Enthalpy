package dev.mekenthalpy.recipe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.mekenthalpy.Enthalpy;
import java.util.Optional;
import mekanism.api.recipes.basic.BasicSawmillRecipe;
import mekanism.api.recipes.ingredients.ItemStackIngredient;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** A Mekanism sawing recipe that opts in to full recovery of its secondary product. */
public final class ReclaimingSawingRecipe extends BasicSawmillRecipe {
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, Enthalpy.MOD_ID);
    private static final DeferredHolder<RecipeSerializer<?>, Serializer> SERIALIZER =
            SERIALIZERS.register("reclaiming_sawing", Serializer::new);

    private static final MapCodec<ReclaimingSawingRecipe> CODEC = RecordCodecBuilder.<ReclaimingSawingRecipe>mapCodec(builder -> builder.group(
            ItemStackIngredient.CODEC.fieldOf("input").forGetter(ReclaimingSawingRecipe::getInput),
            ItemStack.STRICT_CODEC.fieldOf("main_output").forGetter(recipe -> recipe.getMainOutputRaw().orElseThrow()),
            ItemStack.STRICT_CODEC.fieldOf("secondary_output").forGetter(recipe -> recipe.getSecondaryOutputRaw().orElseThrow()),
            Codec.doubleRange(0.0001, 1.0).fieldOf("secondary_chance").forGetter(ReclaimingSawingRecipe::getSecondaryChance),
            Codec.intRange(0, 64).optionalFieldOf("secondary_minimum", 0).forGetter(recipe -> recipe.secondaryMinimum),
            ResourceLocation.CODEC.optionalFieldOf("replaces").forGetter(ReclaimingSawingRecipe::replaces)
    ).apply(builder, ReclaimingSawingRecipe::new)).validate(recipe -> {
        var secondary = recipe.getSecondaryOutputRaw().orElseThrow();
        return secondary.getCount() + recipe.secondaryMinimum <= secondary.getMaxStackSize()
                ? com.mojang.serialization.DataResult.success(recipe)
                : com.mojang.serialization.DataResult.error(() -> "The maximum sawing byproduct must fit its output slot");
    });

    private final int secondaryMinimum;
    private final Optional<ResourceLocation> replaces;

    ReclaimingSawingRecipe(ItemStackIngredient input, ItemStack main, ItemStack secondary, double chance,
                                   int secondaryMinimum, Optional<ResourceLocation> replaces) {
        super(input, main, secondary, chance);
        this.secondaryMinimum = secondaryMinimum;
        this.replaces = replaces;
    }

    public static void register(IEventBus bus) {
        SERIALIZERS.register(bus);
    }

    public ChanceOutput recoveredOutput() {
        return new BasicChanceOutput(0) {
            @Override
            public ItemStack getMaxSecondaryOutput() {
                return addMinimum(super.getMaxSecondaryOutput());
            }

            @Override
            public ItemStack getSecondaryOutput() {
                return getMaxSecondaryOutput();
            }

            @Override
            public ItemStack nextSecondaryOutput() {
                return getMaxSecondaryOutput();
            }
        };
    }

    @Override
    public ChanceOutput getOutput(ItemStack input) {
        var standard = super.getOutput(input);
        if (secondaryMinimum == 0) {
            return standard;
        }
        return new ChanceOutput() {
            @Override
            public ItemStack getMainOutput() {
                return standard.getMainOutput();
            }

            @Override
            public ItemStack getMaxSecondaryOutput() {
                return addMinimum(standard.getMaxSecondaryOutput());
            }

            @Override
            public ItemStack getSecondaryOutput() {
                return addMinimum(standard.getSecondaryOutput());
            }

            @Override
            public ItemStack nextSecondaryOutput() {
                return addMinimum(standard.nextSecondaryOutput());
            }
        };
    }

    private ItemStack addMinimum(ItemStack extra) {
        return secondaryMinimum == 0 ? extra
                : getSecondaryOutputRaw().orElseThrow().copyWithCount(secondaryMinimum + extra.getCount());
    }

    public Optional<ResourceLocation> replaces() {
        return replaces;
    }

    public int secondaryMinimum() {
        return secondaryMinimum;
    }

    @Override
    public RecipeSerializer<BasicSawmillRecipe> getSerializer() {
        return SERIALIZER.get();
    }

    private static final class Serializer implements RecipeSerializer<BasicSawmillRecipe> {
        private static final MapCodec<BasicSawmillRecipe> BASIC_CODEC =
                CODEC.xmap(recipe -> recipe, recipe -> (ReclaimingSawingRecipe) recipe);
        private static final StreamCodec<RegistryFriendlyByteBuf, BasicSawmillRecipe> STREAM_CODEC =
                ByteBufCodecs.fromCodecWithRegistries(BASIC_CODEC.codec());

        @Override
        public MapCodec<BasicSawmillRecipe> codec() {
            return BASIC_CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, BasicSawmillRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }
}
