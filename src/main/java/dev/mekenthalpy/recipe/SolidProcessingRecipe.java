package dev.mekenthalpy.recipe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.machine.SolidProcessorBlocks.Variant;
import java.util.EnumMap;
import java.util.Map;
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
import net.minecraft.world.item.crafting.Ingredient;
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

public record SolidProcessingRecipe(Kind kind, SizedIngredient input, ItemStack primary, Optional<ItemStack> secondary,
                                    Optional<FluidStack> liquid, Optional<Ingredient> mold, Optional<SizedFluidIngredient> fluidInput,
                                    Optional<SizedIngredient> reagent, int ticks, int energyPerTick,
                                    int experienceHundredths, Optional<YieldRules> itemYields,
                                    boolean resumeOnly) implements Recipe<SingleRecipeInput> {
    public static final int TANK_CAPACITY = 8_000;
    private static final int CERTAIN = 10_000;
    private static final Codec<Integer> YIELD = Codec.intRange(1, 10 * CERTAIN);
    private static final DeferredRegister<RecipeType<?>> TYPES = DeferredRegister.create(Registries.RECIPE_TYPE, Enthalpy.MOD_ID);
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS = DeferredRegister.create(Registries.RECIPE_SERIALIZER, Enthalpy.MOD_ID);
    private static final Map<Kind, Registration> REGISTRATIONS = new EnumMap<>(Kind.class);

    static {
        for (Kind kind : Kind.values()) {
            var codec = createCodec(kind);
            var type = TYPES.<RecipeType<SolidProcessingRecipe>>register(kind.id,
                    () -> RecipeType.simple(ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, kind.id)));
            var serializer = SERIALIZERS.register(kind.id, () -> new Serializer(codec));
            REGISTRATIONS.put(kind, new Registration(type, serializer, codec));
        }
    }

    public static MapCodec<SolidProcessingRecipe> codecFor(Kind kind) {
        return REGISTRATIONS.get(kind).codec();
    }

    public static Codec<SolidProcessingRecipe> signatureCodecFor(Kind kind) {
        return codecFor(kind).codec().xmap(Function.identity(), recipe -> recipe.withResumeOnly(false));
    }

    SolidProcessingRecipe withResumeOnly(boolean value) {
        return value == resumeOnly ? this : new SolidProcessingRecipe(kind, input, primary, secondary, liquid, mold,
                fluidInput, reagent, ticks, energyPerTick, experienceHundredths, itemYields, value);
    }

    SolidProcessingRecipe withInput(SizedIngredient value) {
        return new SolidProcessingRecipe(kind, value, primary, secondary, liquid, mold, fluidInput, reagent, ticks,
                energyPerTick, experienceHundredths, itemYields, resumeOnly);
    }

    private static MapCodec<SolidProcessingRecipe> createCodec(Kind kind) {
        return RecordCodecBuilder.<SolidProcessingRecipe>mapCodec(builder -> builder.group(
                SizedIngredient.FLAT_CODEC.fieldOf("input").forGetter(SolidProcessingRecipe::input),
                ItemStack.STRICT_CODEC.optionalFieldOf("primary", ItemStack.EMPTY).forGetter(SolidProcessingRecipe::primary),
                ItemStack.STRICT_CODEC.optionalFieldOf("secondary").forGetter(SolidProcessingRecipe::secondary),
                FluidStack.CODEC.optionalFieldOf("liquid").forGetter(SolidProcessingRecipe::liquid),
                Ingredient.CODEC_NONEMPTY.optionalFieldOf("mold").forGetter(SolidProcessingRecipe::mold),
                SizedFluidIngredient.FLAT_CODEC.optionalFieldOf("fluid_input").forGetter(SolidProcessingRecipe::fluidInput),
                SizedIngredient.FLAT_CODEC.optionalFieldOf("reagent").forGetter(SolidProcessingRecipe::reagent),
                Codec.intRange(1, 72_000).fieldOf("ticks").forGetter(SolidProcessingRecipe::ticks),
                Codec.intRange(1, 1_000_000_000).fieldOf("energy_per_tick").forGetter(SolidProcessingRecipe::energyPerTick),
                Codec.intRange(0, 10_000).optionalFieldOf("experience_hundredths", 0).forGetter(SolidProcessingRecipe::experienceHundredths),
                YieldRules.CODEC.optionalFieldOf("item_yields").forGetter(SolidProcessingRecipe::itemYields),
                MachineRecipeIndex.RESUME_ONLY.optionalFieldOf("resume_only", false).forGetter(SolidProcessingRecipe::resumeOnly)
        ).apply(builder, (input, primary, secondary, liquid, mold, fluidInput, reagent, ticks, energy, experience, itemYields, resumeOnly) ->
                new SolidProcessingRecipe(kind, input, primary, secondary, liquid, mold, fluidInput, reagent, ticks,
                        energy, experience, itemYields, resumeOnly))).validate(recipe -> {
            if (recipe.input().count() > 64 || recipe.liquid().filter(stack -> stack.isEmpty() || stack.getAmount() > TANK_CAPACITY).isPresent()
                    || recipe.fluidInput().filter(ingredient -> ingredient.amount() > TANK_CAPACITY).isPresent()
                    || recipe.reagent().filter(ingredient -> ingredient.count() > 64).isPresent()) {
                return DataResult.error(() -> "Solid processing input, reagent or liquid exceeds the machine's capacity");
            }
            if (!kind.hasSecondary() && recipe.secondary().isPresent()) {
                return DataResult.error(() -> kind.id + " provides one solid output slot");
            }
            if (recipe.primary().isEmpty() && !(kind.hasFluidOutput() && recipe.liquid().isPresent())) {
                return DataResult.error(() -> "A solid processing recipe must provide its required output");
            }
            if (recipe.itemYields().isPresent() && !kind.hasSecondary()) {
                return DataResult.error(() -> kind.id + " supports fixed item yields only");
            }
            if (!recipe.outputsFit()) {
                return DataResult.error(() -> "Maximum solid output exceeds an item stack");
            }
            boolean sharedItemMatches = kind.hasMold()
                    ? recipe.mold().isPresent() && recipe.reagent().isEmpty()
                        || recipe.reagent().isPresent() && recipe.mold().isEmpty() && recipe.liquid().isEmpty()
                        || recipe.mold().isEmpty() && recipe.reagent().isEmpty()
                    : recipe.mold().isEmpty() && recipe.reagent().isPresent() == kind.hasReagent();
            if (!sharedItemMatches || recipe.fluidInput().isPresent() != kind.hasFluidInput()
                    || recipe.liquid().isPresent() && !kind.hasFluidOutput()) {
                return DataResult.error(() -> kind.id + " requires the inputs and outputs provided by its machine");
            }
            return DataResult.success(recipe);
        });
    }

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        SERIALIZERS.register(bus);
    }

    @Override
    public boolean matches(SingleRecipeInput batch, Level level) {
        return !resumeOnly && input.test(batch.item());
    }

    @Override
    public ItemStack assemble(SingleRecipeInput batch, HolderLookup.Provider registries) {
        return primary.copy();
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return false;
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        return primary.copy();
    }

    @Override
    public ItemStack getToastSymbol() {
        return new ItemStack(switch (kind) {
            case CENTRIFUGING -> Variant.CENTRIFUGE.block();
            case PRESSING -> Variant.PRESS.block();
            case CRYSTALLIZING -> Variant.CRYSTALLIZER.block();
            case BREWING -> Variant.BREWER.block();
        });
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
        return REGISTRATIONS.get(kind).serializer().get();
    }

    @Override
    public RecipeType<?> getType() {
        return kind.type();
    }

    private boolean outputsFit() {
        var counts = maximumOutput();
        return counts.primary() <= primary.getMaxStackSize()
                && counts.secondary() <= secondary.orElse(ItemStack.EMPTY).getMaxStackSize()
                && counts.shared() <= sharedProduct().getMaxStackSize();
    }

    public ItemStack sharedProduct() {
        return itemYields.flatMap(YieldRules::shared).map(YieldProduct::stack).orElse(ItemStack.EMPTY);
    }

    public OutputCounts maximumOutput() {
        var amounts = itemYields.orElse(YieldRules.FIXED);
        return new OutputCounts(maximum(primary, amounts.primary()),
                maximum(secondary.orElse(ItemStack.EMPTY), amounts.secondary()),
                maximum(sharedProduct(), amounts.shared().map(YieldProduct::weight).orElse(CERTAIN)));
    }

    public OutputCounts sampleOutput(RandomSource random) {
        return sampleOutput(random, ByproductChance.NONE);
    }

    public OutputCounts sampleOutput(RandomSource random, ByproductChance chance) {
        var amounts = itemYields.orElse(YieldRules.FIXED);
        return new OutputCounts(sample(primary, amounts.primary(), random),
                sample(secondary.orElse(ItemStack.EMPTY), chance.apply(amounts.secondary()), random),
                sample(sharedProduct(), chance.apply(amounts.shared().map(YieldProduct::weight).orElse(CERTAIN)), random));
    }

    private static int maximum(ItemStack stack, int weight) {
        return stack.getCount() * Math.ceilDiv(weight, CERTAIN);
    }

    private static int sample(ItemStack stack, int weight, RandomSource random) {
        if (stack.isEmpty()) {
            return 0;
        }
        int fraction = weight % CERTAIN;
        return stack.getCount() * (weight / CERTAIN + (fraction > 0 && random.nextInt(CERTAIN) < fraction ? 1 : 0));
    }

    public record OutputCounts(int primary, int secondary, int shared) {
        public boolean fitsIn(OutputCounts limit) {
            return primary >= 0 && primary <= limit.primary && secondary >= 0 && secondary <= limit.secondary
                    && shared >= 0 && shared <= limit.shared;
        }
    }

    public record YieldRules(int primary, int secondary, Optional<YieldProduct> shared) {
        private static final YieldRules FIXED = new YieldRules(CERTAIN, CERTAIN, Optional.empty());
        private static final Codec<YieldRules> CODEC = RecordCodecBuilder.create(builder -> builder.group(
                YIELD.optionalFieldOf("primary_per_10000", CERTAIN).forGetter(YieldRules::primary),
                YIELD.optionalFieldOf("secondary_per_10000", CERTAIN).forGetter(YieldRules::secondary),
                YieldProduct.CODEC.optionalFieldOf("shared").forGetter(YieldRules::shared)
        ).apply(builder, YieldRules::new));
    }

    public record YieldProduct(ItemStack stack, int weight) {
        private static final Codec<YieldProduct> CODEC = RecordCodecBuilder.create(builder -> builder.group(
                ItemStack.STRICT_CODEC.fieldOf("stack").forGetter(YieldProduct::stack),
                YIELD.optionalFieldOf("per_10000", CERTAIN).forGetter(YieldProduct::weight)
        ).apply(builder, YieldProduct::new));
    }

    public enum Kind {
        CENTRIFUGING("centrifuging"),
        PRESSING("pressing"),
        CRYSTALLIZING("crystallizing"),
        BREWING("brewing");

        private final String id;

        Kind(String id) {
            this.id = id;
        }

        public boolean hasSecondary() {
            return this == CENTRIFUGING;
        }

        public boolean hasMold() {
            return this == PRESSING;
        }

        public boolean hasReagent() {
            return this == BREWING;
        }

        public boolean hasSharedItem() {
            return hasMold() || hasReagent();
        }

        public boolean hasFluidInput() {
            return this == CRYSTALLIZING;
        }

        public boolean hasFluidOutput() {
            return this == CENTRIFUGING || this == PRESSING;
        }

        public boolean hasTank() {
            return hasFluidInput() || hasFluidOutput();
        }

        public RecipeType<SolidProcessingRecipe> type() {
            return REGISTRATIONS.get(this).type().get();
        }
    }

    private record Registration(DeferredHolder<RecipeType<?>, RecipeType<SolidProcessingRecipe>> type,
                                DeferredHolder<RecipeSerializer<?>, Serializer> serializer,
                                MapCodec<SolidProcessingRecipe> codec) {
    }

    private static final class Serializer implements RecipeSerializer<SolidProcessingRecipe> {
        private final MapCodec<SolidProcessingRecipe> codec;
        private final StreamCodec<RegistryFriendlyByteBuf, SolidProcessingRecipe> stream;

        private Serializer(MapCodec<SolidProcessingRecipe> codec) {
            this.codec = MaterialRecipeHistory.readWith(codec);
            stream = ByteBufCodecs.fromCodecWithRegistries(codec.codec());
        }

        @Override
        public MapCodec<SolidProcessingRecipe> codec() {
            return codec;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, SolidProcessingRecipe> streamCodec() {
            return stream;
        }
    }
}
