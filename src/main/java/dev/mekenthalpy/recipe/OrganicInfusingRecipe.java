package dev.mekenthalpy.recipe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.machine.OrganicInfuserBlocks;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public record OrganicInfusingRecipe(SizedIngredient seed, Optional<SizedIngredient> nutrient, SizedFluidIngredient liquid,
                                    ItemStack harvest, int ticks, int energyPerTick, boolean allowSeedRecovery,
                                    Optional<Cultivation> cultivation, boolean retainSeed, boolean resumeOnly)
        implements Recipe<OrganicInfusingRecipe.Input> {
    public static final int TANK_CAPACITY = 8_000;
    private static final int UNIT = OrganicCatalystRecipe.UNIT;
    private static final Codec<Integer> YIELD = Codec.intRange(1, 64 * UNIT);
    private static final DeferredRegister<RecipeType<?>> TYPES = DeferredRegister.create(Registries.RECIPE_TYPE, Enthalpy.MOD_ID);
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS = DeferredRegister.create(Registries.RECIPE_SERIALIZER, Enthalpy.MOD_ID);
    public static final DeferredHolder<RecipeType<?>, RecipeType<OrganicInfusingRecipe>> TYPE =
            TYPES.register("organic_infusing", () -> RecipeType.simple(ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, "organic_infusing")));
    private static final DeferredHolder<RecipeSerializer<?>, Serializer> SERIALIZER = SERIALIZERS.register("organic_infusing", Serializer::new);

    public static final MapCodec<OrganicInfusingRecipe> CODEC = RecordCodecBuilder.<OrganicInfusingRecipe>mapCodec(builder -> builder.group(
            SizedIngredient.FLAT_CODEC.fieldOf("seed").forGetter(OrganicInfusingRecipe::seed),
            SizedIngredient.FLAT_CODEC.optionalFieldOf("nutrient").forGetter(OrganicInfusingRecipe::nutrient),
            SizedFluidIngredient.FLAT_CODEC.fieldOf("liquid").forGetter(OrganicInfusingRecipe::liquid),
            ItemStack.STRICT_CODEC.fieldOf("harvest").forGetter(OrganicInfusingRecipe::harvest),
            Codec.intRange(1, 72_000).fieldOf("ticks").forGetter(OrganicInfusingRecipe::ticks),
            Codec.intRange(1, 1_000_000_000).fieldOf("energy_per_tick").forGetter(OrganicInfusingRecipe::energyPerTick),
            Codec.BOOL.optionalFieldOf("allow_seed_recovery", false).forGetter(OrganicInfusingRecipe::allowSeedRecovery),
            Cultivation.CODEC.optionalFieldOf("cultivation").forGetter(OrganicInfusingRecipe::cultivation),
            Codec.BOOL.optionalFieldOf("retain_seed", false).forGetter(OrganicInfusingRecipe::retainSeed),
            MachineRecipeIndex.RESUME_ONLY.optionalFieldOf("resume_only", false).forGetter(OrganicInfusingRecipe::resumeOnly)
    ).apply(builder, OrganicInfusingRecipe::new)).validate(recipe -> {
        if (recipe.liquid.amount() > TANK_CAPACITY || recipe.seed.count() > 64
                || recipe.nutrient.map(SizedIngredient::count).orElse(0) > 64) {
            return DataResult.error(() -> "Organic infusing inputs exceed the machine's slot or tank limits");
        }
        if (recipe.retainSeed && (recipe.seed.count() != 1 || recipe.cultivation.flatMap(Cultivation::seedReturn).isPresent())) {
            return DataResult.error(() -> "A retained seed must be one item without a seed return output");
        }
        if (recipe.alternateChance() > 0 && recipe.cultivation.flatMap(Cultivation::byproduct).isEmpty()) {
            return DataResult.error(() -> "An alternate harvest requires a second item");
        }
        return DataResult.success(recipe);
    });
    public static final Codec<OrganicInfusingRecipe> PROCESSING_SIGNATURE = CODEC.codec().xmap(Function.identity(), recipe -> recipe.resumeOnly
            ? new OrganicInfusingRecipe(recipe.seed, recipe.nutrient, recipe.liquid, recipe.harvest, recipe.ticks,
                    recipe.energyPerTick, recipe.allowSeedRecovery, recipe.cultivation, recipe.retainSeed, false)
            : recipe);

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        SERIALIZERS.register(bus);
    }

    @Override
    public boolean matches(Input input, Level level) {
        return !resumeOnly && seed.test(input.seed()) && liquid.test(input.liquid())
                && nutrient.map(ingredient -> ingredient.test(input.nutrient())).orElse(true);
    }

    public ItemStack seedReturn() {
        return cultivation.flatMap(Cultivation::seedReturn).map(Product::stack).orElse(ItemStack.EMPTY);
    }

    public ItemStack byproduct() {
        return cultivation.flatMap(Cultivation::byproduct).map(Product::stack).orElse(ItemStack.EMPTY);
    }

    public int alternateChance() {
        return cultivation.map(Cultivation::alternateChance).orElse(0);
    }

    /** Select a single branch first. Fertilizer and bonus rolls only change the selected stack. */
    public Counts sample(Counts weights, RandomSource random) {
        int chance = alternateChance();
        if (chance == 0) return weights.sample(random);
        boolean second = random.nextInt(UNIT) < chance;
        return new Counts(second ? 0 : weights.harvest(), weights.seedReturn(), second ? weights.byproduct() : 0).sample(random);
    }

    public Counts yields(OrganicCatalystRecipe catalyst) {
        return yields(catalyst, ByproductChance.NONE);
    }

    public Counts yields(OrganicCatalystRecipe catalyst, ByproductChance chance) {
        var culture = cultivation.orElse(Cultivation.FIXED);
        return new Counts(
                weighted(harvest, culture.harvestWeight(), catalyst.harvestMultiplier(), catalyst.minimumChance()),
                weighted(culture.seedReturn(), catalyst),
                chance.apply(weighted(culture.byproduct(), catalyst)));
    }

    private static int weighted(Optional<Product> product, OrganicCatalystRecipe catalyst) {
        return product.map(value -> weighted(value.stack(), value.weight(), catalyst.byproductMultiplier(),
                catalyst.minimumChance())).orElse(0);
    }

    private static int weighted(ItemStack stack, int weight, int multiplier, int minimumChance) {
        long scaled = Math.ceilDiv((long) stack.getCount() * weight * multiplier, UNIT);
        long fraction = scaled % UNIT;
        if (fraction > 0 && fraction < minimumChance) {
            scaled += minimumChance - fraction;
        }
        return (int) Math.min(scaled, (long) stack.getMaxStackSize() * UNIT);
    }

    @Override
    public ItemStack assemble(Input input, HolderLookup.Provider registries) {
        return harvest.copy();
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return false;
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        return harvest.copy();
    }

    @Override
    public ItemStack getToastSymbol() {
        return new ItemStack(OrganicInfuserBlocks.BLOCK.get().asItem());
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

    public record Cultivation(int harvestWeight, Optional<Product> seedReturn, Optional<Product> byproduct, int alternateChance) {
        public Cultivation(int harvestWeight, Optional<Product> seedReturn, Optional<Product> byproduct) {
            this(harvestWeight, seedReturn, byproduct, 0);
        }

        private static final Cultivation FIXED = new Cultivation(UNIT, Optional.empty(), Optional.empty());
        private static final Codec<Cultivation> CODEC = RecordCodecBuilder.create(builder -> builder.group(
                YIELD.optionalFieldOf("harvest_per_10000", UNIT).forGetter(Cultivation::harvestWeight),
                Product.CODEC.optionalFieldOf("seed_return").forGetter(Cultivation::seedReturn),
                Product.CODEC.optionalFieldOf("byproduct").forGetter(Cultivation::byproduct),
                Codec.intRange(0, UNIT - 1).optionalFieldOf("alternate_per_10000", 0).forGetter(Cultivation::alternateChance)
        ).apply(builder, Cultivation::new));
    }

    public record Product(ItemStack stack, int weight) {
        private static final Codec<Product> CODEC = RecordCodecBuilder.create(builder -> builder.group(
                ItemStack.STRICT_CODEC.fieldOf("stack").forGetter(Product::stack),
                YIELD.optionalFieldOf("per_10000", UNIT).forGetter(Product::weight)
        ).apply(builder, Product::new));
    }

    public record Counts(int harvest, int seedReturn, int byproduct) {
        public Counts maximum() {
            return new Counts(Math.ceilDiv(harvest, UNIT), Math.ceilDiv(seedReturn, UNIT), Math.ceilDiv(byproduct, UNIT));
        }

        public Counts sample(RandomSource random) {
            return new Counts(sample(harvest, random), sample(seedReturn, random), sample(byproduct, random));
        }

        public boolean fitsIn(Counts limit) {
            return harvest >= 0 && harvest <= limit.harvest
                    && seedReturn >= 0 && seedReturn <= limit.seedReturn
                    && byproduct >= 0 && byproduct <= limit.byproduct;
        }

        private static int sample(int weight, RandomSource random) {
            int fraction = weight % UNIT;
            return weight / UNIT + (fraction > 0 && random.nextInt(UNIT) < fraction ? 1 : 0);
        }
    }

    public record Input(ItemStack seed, ItemStack nutrient, FluidStack liquid) implements RecipeInput {
        @Override
        public ItemStack getItem(int index) {
            return switch (index) {
                case 0 -> seed;
                case 1 -> nutrient;
                default -> throw new IndexOutOfBoundsException(index);
            };
        }

        @Override
        public int size() {
            return 2;
        }
    }

    private static final class Serializer implements RecipeSerializer<OrganicInfusingRecipe> {
        private static final MapCodec<OrganicInfusingRecipe> SAVED_INPUTS_CODEC = MaterialRecipeHistory.readWith(CODEC);
        private static final StreamCodec<RegistryFriendlyByteBuf, OrganicInfusingRecipe> STREAM_CODEC =
                ByteBufCodecs.fromCodecWithRegistries(CODEC.codec());

        @Override
        public MapCodec<OrganicInfusingRecipe> codec() {
            return SAVED_INPUTS_CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, OrganicInfusingRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }
}
