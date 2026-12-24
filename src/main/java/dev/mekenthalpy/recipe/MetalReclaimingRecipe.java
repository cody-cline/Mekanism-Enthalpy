package dev.mekenthalpy.recipe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.machine.InductionReclaimerBlocks;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public record MetalReclaimingRecipe(SizedIngredient scrap, Optional<SizedIngredient> flux, ItemStack result,
                                    Optional<Byproduct> byproduct, int ticks, int energyPerTick,
                                    Optional<SizedIngredient> additive, Optional<MineralYield> mineral,
                                    boolean dryMilling, boolean resumeOnly)
        implements Recipe<MetalReclaimingRecipe.Input> {
    private static final String ID = "metal_reclaiming";
    private static final String MILLING_ID = "dry_milling";

    public MetalReclaimingRecipe(SizedIngredient scrap, Optional<SizedIngredient> flux, ItemStack result,
                                 Optional<Byproduct> byproduct, int ticks, int energyPerTick,
                                 Optional<SizedIngredient> additive, Optional<MineralYield> mineral,
                                 boolean dryMilling) {
        this(scrap, flux, result, byproduct, ticks, energyPerTick, additive, mineral,
                dryMilling, false);
    }

    private static final DeferredRegister<RecipeType<?>> TYPES = DeferredRegister.create(Registries.RECIPE_TYPE, Enthalpy.MOD_ID);
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS = DeferredRegister.create(Registries.RECIPE_SERIALIZER, Enthalpy.MOD_ID);
    public static final DeferredHolder<RecipeType<?>, RecipeType<MetalReclaimingRecipe>> TYPE =
            TYPES.register(ID, () -> RecipeType.simple(ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, ID)));
    public static final DeferredHolder<RecipeType<?>, RecipeType<MetalReclaimingRecipe>> MILLING_TYPE =
            TYPES.register(MILLING_ID, () -> RecipeType.simple(ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, MILLING_ID)));

    public static final MapCodec<MetalReclaimingRecipe> CODEC = RecordCodecBuilder.<MetalReclaimingRecipe>mapCodec(builder -> builder.group(
            SizedIngredient.FLAT_CODEC.fieldOf("scrap").forGetter(MetalReclaimingRecipe::scrap),
            SizedIngredient.FLAT_CODEC.optionalFieldOf("flux").forGetter(MetalReclaimingRecipe::flux),
            ItemStack.STRICT_CODEC.fieldOf("result").forGetter(MetalReclaimingRecipe::result),
            Byproduct.CODEC.optionalFieldOf("byproduct").forGetter(MetalReclaimingRecipe::byproduct),
            Codec.intRange(1, 72_000).fieldOf("ticks").forGetter(MetalReclaimingRecipe::ticks),
            Codec.intRange(1, 1_000_000_000).fieldOf("energy_per_tick").forGetter(MetalReclaimingRecipe::energyPerTick),
            SizedIngredient.FLAT_CODEC.optionalFieldOf("additive").forGetter(MetalReclaimingRecipe::additive),
            MineralYield.CODEC.optionalFieldOf("mineral_yield").forGetter(MetalReclaimingRecipe::mineral),
            MachineRecipeIndex.RESUME_ONLY.optionalFieldOf("resume_only", false).forGetter(MetalReclaimingRecipe::resumeOnly)
    ).apply(builder, (scrap, flux, result, side, ticks, energy, additive, mineral, resumeOnly) ->
            new MetalReclaimingRecipe(scrap, flux, result, side, ticks, energy, additive, mineral, false, resumeOnly)))
            .validate(MetalReclaimingRecipe::validate);
    private static final MapCodec<MetalReclaimingRecipe> MILLING_CODEC = CODEC
            .xmap(MetalReclaimingRecipe::asDryMilling, Function.identity())
            .validate(recipe -> recipe.flux.isEmpty() && recipe.additive.isEmpty()
                    ? DataResult.success(recipe) : DataResult.error(() -> "Dry milling accepts one main ingredient and an optional catalyst"));
    private static final MapCodec<MetalReclaimingRecipe> RECLAIMING_CODEC = CODEC.validate(recipe ->
            recipe.mineral.flatMap(MineralYield::extraTailings).isPresent()
                    ? DataResult.error(() -> "The second shared residue slot is available only in dry milling")
                    : DataResult.success(recipe));
    private static final DeferredHolder<RecipeSerializer<?>, Serializer> SERIALIZER =
            SERIALIZERS.register(ID, () -> new Serializer(RECLAIMING_CODEC));
    private static final DeferredHolder<RecipeSerializer<?>, Serializer> MILLING_SERIALIZER =
            SERIALIZERS.register(MILLING_ID, () -> new Serializer(MILLING_CODEC));
    // Eligibility for new batches does not change a previously paid sample.
    public static final Codec<MetalReclaimingRecipe> PROCESSING_SIGNATURE =
            CODEC.codec().xmap(Function.identity(), MetalReclaimingRecipe::forSignature);

    private MetalReclaimingRecipe forSignature() {
        return new MetalReclaimingRecipe(AdaptiveProcessingRecipes.signatureInput(this), flux, result, byproduct, ticks, energyPerTick, additive, mineral, dryMilling);
    }

    private MetalReclaimingRecipe asDryMilling() {
        return new MetalReclaimingRecipe(scrap, flux, result, byproduct, ticks, energyPerTick, additive, mineral,
                true, resumeOnly);
    }

    private static DataResult<MetalReclaimingRecipe> validate(MetalReclaimingRecipe recipe) {
        if (recipe.scrap.count() > 64 || recipe.flux.map(SizedIngredient::count).orElse(0) > 64
                || recipe.additive.map(SizedIngredient::count).orElse(0) > 64) {
            return DataResult.error(() -> "Metal reclaiming inputs exceed the machine's slot limits");
        }
        if (recipe.mineral.isPresent() && (recipe.flux.isPresent() || recipe.additive.isPresent())) {
            return DataResult.error(() -> "Mineral recovery accepts a single required input and optional catalyst");
        }
        return DataResult.success(recipe);
    }

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        SERIALIZERS.register(bus);
    }

    @Override
    public boolean matches(Input input, Level level) {
        return !resumeOnly && matchesInputs(input);
    }

    public boolean matchesInputs(Input input) {
        return scrap.test(input.scrap()) && flux.map(ingredient -> ingredient.test(input.flux())).orElse(true)
                && additive.map(ingredient -> ingredient.test(input.additive())).orElse(true);
    }

    @Override
    public ItemStack assemble(Input input, HolderLookup.Provider registries) {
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
        return new ItemStack(dryMilling ? InductionReclaimerBlocks.Variant.PULVERIZER.block() : InductionReclaimerBlocks.BLOCK.get());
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
        return (dryMilling ? MILLING_SERIALIZER : SERIALIZER).get();
    }

    @Override
    public RecipeType<?> getType() {
        return (dryMilling ? MILLING_TYPE : TYPE).get();
    }

    public record Byproduct(ItemStack stack, int chance, boolean allowSorting, boolean catalystLocked) {
        private static final Codec<Byproduct> CODEC = RecordCodecBuilder.create(builder -> builder.group(
                ItemStack.STRICT_CODEC.fieldOf("stack").forGetter(Byproduct::stack),
                Codec.intRange(0, MachineUpgrades.MAX_CHANCE).fieldOf("chance_per_10000").forGetter(Byproduct::chance),
                Codec.BOOL.optionalFieldOf("allow_slag_sorting", false).forGetter(Byproduct::allowSorting),
                Codec.BOOL.optionalFieldOf("catalyst_locked", false).forGetter(Byproduct::catalystLocked)
        ).apply(builder, Byproduct::new));
    }

    public record MineralYield(int primaryBonus, boolean primaryLocked, boolean allowCatalyst, Optional<Byproduct> tailings,
                               boolean primaryGuaranteed, Optional<Byproduct> extraTailings) {
        private static final Codec<MineralYield> CODEC = RecordCodecBuilder.create(builder -> builder.group(
                Codec.intRange(0, MachineUpgrades.MAX_CHANCE - 1).optionalFieldOf("primary_bonus_per_10000", 0)
                        .forGetter(MineralYield::primaryBonus),
                Codec.BOOL.optionalFieldOf("primary_locked", false).forGetter(MineralYield::primaryLocked),
                Codec.BOOL.optionalFieldOf("allow_catalyst", true).forGetter(MineralYield::allowCatalyst),
                Byproduct.CODEC.optionalFieldOf("tailings").forGetter(MineralYield::tailings),
                Codec.BOOL.optionalFieldOf("primary_guaranteed", true).forGetter(MineralYield::primaryGuaranteed),
                Byproduct.CODEC.optionalFieldOf("extra_tailings").forGetter(MineralYield::extraTailings)
        ).apply(builder, MineralYield::new));
    }

    public record Input(ItemStack scrap, ItemStack flux, ItemStack additive) implements RecipeInput {
        @Override
        public ItemStack getItem(int index) {
            return switch (index) {
                case 0 -> scrap;
                case 1 -> flux;
                case 2 -> additive;
                default -> throw new IndexOutOfBoundsException(index);
            };
        }

        @Override
        public int size() {
            return 3;
        }
    }

    private static final class Serializer implements RecipeSerializer<MetalReclaimingRecipe> {
        private final MapCodec<MetalReclaimingRecipe> codec;
        private final StreamCodec<RegistryFriendlyByteBuf, MetalReclaimingRecipe> streamCodec;

        private Serializer(MapCodec<MetalReclaimingRecipe> codec) {
            this.codec = MaterialRecipeHistory.readWith(codec);
            streamCodec = ByteBufCodecs.fromCodecWithRegistries(codec.codec());
        }

        @Override
        public MapCodec<MetalReclaimingRecipe> codec() {
            return codec;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, MetalReclaimingRecipe> streamCodec() {
            return streamCodec;
        }
    }
}
