package dev.mekenthalpy.integration.viewer;

import dev.mekenthalpy.integration.forgebound.ForgeboundMeltingBridge;
import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.fluid.PotionFluid;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.AlchemyDeviceBlocks;
import dev.mekenthalpy.machine.EnvironmentalGeneratorBlocks;
import dev.mekenthalpy.machine.FluidTransposerBlocks;
import dev.mekenthalpy.machine.HarvestDeviceBlocks;
import dev.mekenthalpy.machine.HigherFactories;
import dev.mekenthalpy.machine.InductionReclaimerBlocks;
import dev.mekenthalpy.machine.OrganicInfuserBlocks;
import dev.mekenthalpy.machine.RockMelterBlocks;
import dev.mekenthalpy.machine.SolidProcessorBlocks;
import dev.mekenthalpy.recipe.AdaptiveBrewingRecipes;
import dev.mekenthalpy.recipe.BulkBrewingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import dev.mekenthalpy.recipe.ContainerTransposingRecipes;
import dev.mekenthalpy.recipe.FluidTransposingRecipe;
import dev.mekenthalpy.recipe.AdaptiveMetalworkingRecipes;
import dev.mekenthalpy.recipe.AdaptivePressingRecipes;
import dev.mekenthalpy.recipe.AdaptiveProcessingRecipes;
import dev.mekenthalpy.recipe.MetalReclaimingRecipe;
import dev.mekenthalpy.recipe.OrganicCatalystRecipe;
import dev.mekenthalpy.recipe.OrganicInfusingRecipe;
import dev.mekenthalpy.recipe.ReclaimingSawingRecipe;
import dev.mekenthalpy.recipe.RockMeltingRecipe;
import dev.mekenthalpy.recipe.SolidProcessingRecipe;
import dev.mekenthalpy.recipe.SolidRecipeLink;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import mekanism.common.content.blocktype.FactoryType;
import mekanism.common.recipe.MekanismRecipeType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tier.FactoryTier;
import mekanism.common.util.text.EnergyDisplay;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

/** Machine recipe categories, shared by the JEI and EMI plugins. */
public enum RecipeCatalog {
    VIRTUAL_MINING("virtual_mining", () -> List.of(MekanismBlocks.DIGITAL_MINER.get(),
            EnthalpyItems.VEIN_RESONATOR.get(), EnthalpyItems.REMOTE_VEIN_RESONATOR.get())),
    INDUCTION("metal_reclaiming", () -> reclaimers(false)),
    PULVERIZER("dry_milling", () -> reclaimers(true)),
    ORGANIC("organic_infusing", () -> blocks(OrganicInfuserBlocks.Variant.values(), OrganicInfuserBlocks.Variant::block)),
    TRANSPOSER("fluid_transposing", () -> blocks(FluidTransposerBlocks.Variant.values(), FluidTransposerBlocks.Variant::block)),
    ROCK_MELTER("rock_melting", () -> blocks(RockMelterBlocks.Variant.values(), RockMelterBlocks.Variant::block)),
    ARCANE("arcane_infusing", () -> List.of(dev.mekenthalpy.machine.AutomationBlocks.Variant.ARCANE.block())),
    CENTRIFUGE("centrifuging", SolidProcessingRecipe.Kind.CENTRIFUGING),
    PRESS("pressing", SolidProcessingRecipe.Kind.PRESSING),
    CRYSTALLIZER("crystallizing", SolidProcessingRecipe.Kind.CRYSTALLIZING),
    BREWER("brewing", SolidProcessingRecipe.Kind.BREWING),
    ROCK_EXTRUDER("rock_generating", () -> List.of(EnvironmentalGeneratorBlocks.Variant.ROCK.block())),
    WATER_ACCUMULATOR("water_accumulating", () -> List.of(EnvironmentalGeneratorBlocks.Variant.WATER.block())),
    HIVE_HARVEST("hive_harvest", () -> List.of(HarvestDeviceBlocks.HIVE.get())),
    FISHING("fishing_bait", () -> List.of(HarvestDeviceBlocks.FISHER.get())),
    POTION_DIFFUSER("diffuser_reagent", () -> List.of(AlchemyDeviceBlocks.DIFFUSER.get())),
    INDUCTION_CATALYST("induction_catalyst", () -> reclaimers(false)),
    MILLING_CATALYST("dry_milling_catalyst", () -> reclaimers(true)),
    ORGANIC_CATALYST("organic_catalyst", () -> blocks(OrganicInfuserBlocks.Variant.values(), OrganicInfuserBlocks.Variant::block)),
    RECLAIMING_SAW("reclaiming_sawing", RecipeCatalog::sawmills);

    private final Supplier<List<ItemLike>> machines;
    public final ResourceLocation id;
    private final SolidProcessingRecipe.Kind processor;

    RecipeCatalog(String path, Supplier<List<ItemLike>> machines) {
        this(path, machines, null);
    }

    RecipeCatalog(String path, SolidProcessingRecipe.Kind kind) {
        this(path, () -> Arrays.stream(SolidProcessorBlocks.Variant.values()).filter(variant -> variant.kind() == kind)
                .<ItemLike>map(SolidProcessorBlocks.Variant::block).toList(), kind);
    }

    RecipeCatalog(String path, Supplier<List<ItemLike>> machines, SolidProcessingRecipe.Kind processor) {
        this.id = ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, path);
        this.machines = machines;
        this.processor = processor;
    }

    public List<ItemLike> machines() {
        return HigherFactories.includeExtensions(machines.get());
    }

    public Component title(ItemLike icon) {
        var machine = new ItemStack(icon).getHoverName();
        return switch (this) {
            case VIRTUAL_MINING -> Component.translatable("miner.mekenthalpy.title");
            case INDUCTION_CATALYST, MILLING_CATALYST, ORGANIC_CATALYST -> Component.translatable("mekenthalpy.jei.catalyst_title", machine);
            case RECLAIMING_SAW -> Component.translatable("mekenthalpy.jei.sawing_title", machine);
            default -> machine;
        };
    }

    int detailLines() {
        return switch (this) {
            case INDUCTION_CATALYST, MILLING_CATALYST, ORGANIC_CATALYST, VIRTUAL_MINING -> 3;
            default -> 2;
        };
    }

    public List<RecipePage> recipes(Level level) {
        var pages = new ArrayList<RecipePage>();
        switch (this) {
            case VIRTUAL_MINING -> VeinRecipePages.add(pages);
            case INDUCTION, PULVERIZER -> AdaptiveProcessingRecipes.recipes(level.getRecipeManager(), this == PULVERIZER)
                    .forEach(holder -> reclaiming(holder, pages));
            case ORGANIC -> {
                var catalysts = holders(level, OrganicCatalystRecipe.TYPE.get()).stream().map(RecipeHolder::value).toList();
                var samples = ItemStackLinkedSet.createTypeAndComponentsSet();
                for (var catalyst : catalysts) {
                    Arrays.stream(catalyst.ingredient().getItems()).filter(stack -> !stack.isEmpty()).forEach(samples::add);
                }
                var options = List.copyOf(samples);
                holders(level, OrganicInfusingRecipe.TYPE.get()).forEach(holder -> infusing(holder, pages, catalysts, options));
            }
            case TRANSPOSER -> ContainerTransposingRecipes.available(level.getRecipeManager())
                    .forEach(holder -> transposing(level, holder, pages));
            case ROCK_MELTER -> rockMelting(level, pages);
            case PRESS -> AdaptivePressingRecipes.recipes(level.getRecipeManager()).forEach(holder -> solid(holder, pages));
            case CENTRIFUGE -> {
                var sources = holders(level, processor.type());
                sources.forEach(source -> solid(source, pages, SolidRecipeLink.find(sources, source, RecipeHolder::value)));
            }
            case CRYSTALLIZER -> holders(level, processor.type()).forEach(holder -> solid(holder, pages));
            case BREWER -> {
                AdaptiveBrewingRecipes.recipes(level).forEach(holder -> solid(holder, pages));
                holders(level, BulkBrewingRecipe.TYPE.get()).forEach(holder -> brewing(level, holder, pages));
            }
            case ARCANE -> holders(level, dev.mekenthalpy.recipe.ArcaneRecipe.TYPE.get()).forEach(holder -> {
                var r = holder.value();
                new RecipePage.Builder(holder.id()).input(Ingredient.of(net.minecraft.world.item.Items.BOOK))
                      .input(r.reagent()).input(r.liquid()).output(r.result()).work(r.ticks(), r.energyPerTick())
                      .line("arcane_charge").addTo(pages);
            });
            case ROCK_EXTRUDER -> DeviceRecipePages.rock(level, pages);
            case WATER_ACCUMULATOR -> DeviceRecipePages.water(pages);
            case HIVE_HARVEST -> DeviceRecipePages.hive(level, pages);
            case FISHING -> DeviceRecipePages.fishing(level, pages);
            case POTION_DIFFUSER -> DeviceRecipePages.diffuser(level, pages);
            case INDUCTION_CATALYST, MILLING_CATALYST -> DeviceRecipePages.mineralCatalysts(level, pages, this == MILLING_CATALYST);
            case ORGANIC_CATALYST -> DeviceRecipePages.organicCatalysts(level, pages);
            case RECLAIMING_SAW -> sawing(level, pages);
        }
        return List.copyOf(pages);
    }

    private static void rockMelting(Level level, List<RecipePage> pages) {
        var manager = level.getRecipeManager();
        var recipes = AdaptiveMetalworkingRecipes.melting(manager);
        Set<Item> sharedInputs = Set.of();
        if (AdaptiveMetalworkingRecipes.canChooseMeltingSource(manager)) {
            sharedInputs = ordinaryMeltingInputs(recipes, ForgeboundMeltingBridge::isAuthored);
            sharedInputs.retainAll(ordinaryMeltingInputs(recipes, AdaptiveMetalworkingRecipes::isMetalworksMelting));
        }

        for (var holder : recipes) {
            var id = holder.id();
            var recipe = holder.value();
            var page = new RecipePage.Builder(id).input(recipe.input()).output(recipe.output());
            long eachTick = Math.max(recipe.energyPerTick(), Math.ceilDiv(recipe.minimumEnergy(), recipe.ticks()));
            page.workTotal(recipe.ticks(), eachTick * recipe.ticks());
            if (ForgeboundMeltingBridge.isPartRecycling(id)) {
                page.line("forgebound_recycling");
            } else {
                boolean forgebound = ForgeboundMeltingBridge.isAuthored(id);
                if ((forgebound || AdaptiveMetalworkingRecipes.isMetalworksMelting(id)) && hasSharedMeltingInput(recipe, sharedInputs)) {
                    var source = Component.translatable(forgebound
                            ? "menu.mekenthalpy.melting_source_forgebound" : "menu.mekenthalpy.melting_source_metalworks");
                    page.line("select_melting_source", source);
                }
            }
            page.addTo(pages);
        }
    }

    private static Set<Item> ordinaryMeltingInputs(List<RecipeHolder<RockMeltingRecipe>> recipes, Predicate<ResourceLocation> source) {
        return recipes.stream().filter(holder -> source.test(holder.id()))
                .flatMap(holder -> Arrays.stream(holder.value().input().getItems()))
                .filter(stack -> stack.getComponentsPatch().isEmpty()).map(ItemStack::getItem)
                .collect(Collectors.toCollection(HashSet::new));
    }

    private static boolean hasSharedMeltingInput(RockMeltingRecipe recipe, Set<Item> sharedInputs) {
        return !sharedInputs.isEmpty() && Arrays.stream(recipe.input().getItems())
                .anyMatch(stack -> stack.getComponentsPatch().isEmpty() && sharedInputs.contains(stack.getItem()));
    }

    private static void sawing(Level level, List<RecipePage> pages) {
        for (var holder : MekanismRecipeType.SAWING.get().getRecipes(level)) {
            if (!(holder.value() instanceof ReclaimingSawingRecipe recipe)) {
                continue;
            }
            var secondary = recipe.getSecondaryOutputRaw().orElseThrow();
            var page = new RecipePage.Builder(holder.id()).input(recipe.getInput().getRepresentations())
                    .output(recipe.getMainOutputRaw().orElseThrow());
            if (recipe.getSecondaryChance() == 1) {
                page.output(secondary.copyWithCount(secondary.getCount() + recipe.secondaryMinimum()));
            } else {
                if (recipe.secondaryMinimum() > 0) {
                    page.output(secondary.copyWithCount(recipe.secondaryMinimum()));
                }
                String chance = BigDecimal.valueOf(recipe.getSecondaryChance()).movePointRight(2).stripTrailingZeros().toPlainString();
                page.output(secondary, Component.translatable("mekenthalpy.jei.sawing_chance", chance,
                        EnthalpyItems.SAWDUST_RECOVERY_AUGMENT.toStack().getHoverName()), (float) recipe.getSecondaryChance());
            }
            page.experience(recipe.experienceHundredths()).addTo(pages);
        }
    }

    private static void reclaiming(RecipeHolder<MetalReclaimingRecipe> holder, List<RecipePage> pages) {
        var recipe = holder.value();
        if (recipe.resumeOnly()) {
            return;
        }
        var page = new RecipePage.Builder(holder.id()).input(recipe.scrap());
        recipe.flux().ifPresent(page::input);
        recipe.additive().ifPresent(page::input);
        if (recipe.mineral().isPresent()) {
            var mineral = recipe.mineral().orElseThrow();
            int base = mineral.primaryGuaranteed() ? recipe.result().getCount() * 10_000 : 0;
            outputUnits(page, recipe.result(), Math.min(recipe.result().getMaxStackSize() * 10_000, base + mineral.primaryBonus()));
            recipe.byproduct().ifPresent(byproduct -> page.output(byproduct.stack(), byproduct.chance()));
            mineral.tailings().ifPresent(byproduct -> page.output(byproduct.stack(), byproduct.chance()));
            mineral.extraTailings().ifPresent(byproduct -> page.output(byproduct.stack(), byproduct.chance()));
        } else {
            page.output(recipe.result());
            recipe.byproduct().ifPresent(byproduct -> page.output(byproduct.stack(), byproduct.chance()));
        }
        page.work(recipe.ticks(), recipe.energyPerTick()).experience(recipe.experienceHundredths()).addTo(pages);
    }

    private static void infusing(RecipeHolder<OrganicInfusingRecipe> holder, List<RecipePage> pages,
                                 List<OrganicCatalystRecipe> catalysts, List<ItemStack> options) {
        var recipe = holder.value();
        if (recipe.resumeOnly()) {
            return;
        }
        var page = new RecipePage.Builder(holder.id());
        if (recipe.retainSeed()) {
            page.retainedInput(recipe.seed());
        } else if (recipe.allowSeedRecovery() && recipe.seed().count() == 1 && recipe.seed().ingredient().test(recipe.harvest())) {
            page.recoverableSeed(recipe.seed());
        } else {
            page.input(recipe.seed());
        }
        var yields = recipe.yields(OrganicCatalystRecipe.NEUTRAL);
        recipe.nutrient().ifPresent(ingredient -> page.input(ingredient, Component.translatable("mekenthalpy.jei.organic_nutrient_required")));
        page.irrigation(recipe.liquid());
        if (recipe.nutrient().isEmpty()) {
            page.optionalCatalyst(options, stack -> catalystPreview(recipe, catalysts, stack));
        }
        int alternate = recipe.alternateChance();
        if (alternate != 0) page.exclusiveOutputs().line("organic_choice", percentOfUnits(OrganicCatalystRecipe.UNIT - alternate), percentOfUnits(alternate));
        outputUnits(page, recipe.harvest(), yields.harvest());
        recipe.cultivation().flatMap(OrganicInfusingRecipe.Cultivation::seedReturn)
                .ifPresent(seed -> outputUnits(page, seed.stack(), yields.seedReturn()));
        outputUnits(page, recipe.byproduct(), yields.byproduct());
        page.work(recipe.ticks(), recipe.energyPerTick()).experience(recipe.experienceHundredths()).addTo(pages);
    }

    private static List<Component> catalystPreview(OrganicInfusingRecipe recipe, List<OrganicCatalystRecipe> catalysts, ItemStack stack) {
        var lines = new ArrayList<Component>();
        lines.add(Component.translatable("mekenthalpy.jei.organic_catalyst_optional"));
        catalysts.stream().filter(catalyst -> catalyst.ingredient().test(stack)).findFirst().ifPresent(catalyst -> {
            var yields = recipe.yields(catalyst);
            int alternate = recipe.alternateChance();
            if (alternate != 0) {
                lines.add(Component.translatable("mekenthalpy.jei.organic_choice",
                        percentOfUnits(OrganicCatalystRecipe.UNIT - alternate), percentOfUnits(alternate)));
            }
            previewYield(lines, recipe.harvest(), yields.harvest());
            previewYield(lines, recipe.seedReturn(), yields.seedReturn());
            previewYield(lines, recipe.byproduct(), yields.byproduct());
            long energy = (long) recipe.ticks() * catalyst.energyPerTick(recipe.energyPerTick());
            lines.add(Component.translatable("mekenthalpy.jei.organic_catalyst_cost", EnergyDisplay.of(energy).getTextComponent()));
            lines.add(switch (catalyst.useChance()) {
                case 0 -> Component.translatable("mekenthalpy.jei.organic_catalyst_kept");
                case OrganicCatalystRecipe.UNIT -> Component.translatable("mekenthalpy.jei.organic_catalyst_consumed");
                default -> Component.translatable("mekenthalpy.jei.organic_catalyst_use", percentOfUnits(catalyst.useChance()));
            });
        });
        return lines;
    }

    private static void previewYield(List<Component> lines, ItemStack stack, int weight) {
        if (weight <= 0) {
            return;
        }
        int guaranteed = weight / OrganicCatalystRecipe.UNIT;
        int extra = weight % OrganicCatalystRecipe.UNIT;
        var name = stack.getHoverName();
        if (extra == 0) {
            lines.add(Component.translatable("mekenthalpy.jei.organic_preview_fixed", name, guaranteed));
        } else if (guaranteed == 0) {
            lines.add(Component.translatable("mekenthalpy.jei.organic_preview_chance", name, percentOfUnits(extra)));
        } else {
            lines.add(Component.translatable("mekenthalpy.jei.organic_preview_roll", name, guaranteed, percentOfUnits(extra)));
        }
    }

    private static String percentOfUnits(int weight) {
        return BigDecimal.valueOf(weight, 2).stripTrailingZeros().toPlainString();
    }

    private static void transposing(Level level, RecipeHolder<FluidTransposingRecipe> holder, List<RecipePage> pages) {
        var recipe = holder.value();
        if (recipe.copyPotionContents() && recipe.fluidInput().isPresent()) {
            int amount = recipe.fluidInput().orElseThrow().amount();
            for (var potion : potions(level)) {
                var dose = PotionFluid.dose(new PotionContents(potion), amount);
                if (recipe.acceptsInputFluid(dose)) {
                    var id = holder.id().withSuffix("/" + potionKey(potion));
                    new RecipePage.Builder(id).input(recipe.input()).input(dose).output(recipe.resolveResult(dose))
                            .work(recipe.ticks(), recipe.energyPerTick()).experience(recipe.experienceHundredths()).addTo(pages);
                }
            }
        } else {
            var page = new RecipePage.Builder(holder.id()).input(recipe.input()).output(recipe.result());
            recipe.fluidInput().ifPresent(page::input);
            recipe.fluidOutput().ifPresent(page::output);
            page.work(recipe.ticks(), recipe.energyPerTick()).experience(recipe.experienceHundredths()).addTo(pages);
        }
    }

    private static void solid(RecipeHolder<SolidProcessingRecipe> holder, List<RecipePage> pages) {
        solid(holder, pages, null);
    }

    private static void solid(RecipeHolder<SolidProcessingRecipe> holder, List<RecipePage> pages,
            @Nullable SolidRecipeLink<RecipeHolder<SolidProcessingRecipe>> link) {
        var recipe = holder.value();
        if (recipe.resumeOnly()) {
            return;
        }
        var page = new RecipePage.Builder(holder.id());
        if (recipe.kind() == SolidProcessingRecipe.Kind.BREWING) {
            page.input(recipe.input(), Component.translatable("mekenthalpy.jei.brew_bottle"));
        } else {
            page.input(recipe.input());
        }
        recipe.fluidInput().ifPresent(page::input);
        if (recipe.kind() == SolidProcessingRecipe.Kind.CENTRIFUGING
              && java.util.Arrays.stream(recipe.input().ingredient().getItems()).anyMatch(dev.mekenthalpy.item.CreatureCapsules::occupied)) {
            page.catalyst(Ingredient.of(EnthalpyItems.CREATURE_PROCESSING_AUGMENT.get()));
        }
        recipe.mold().ifPresent(page::catalyst);
        recipe.reagent().ifPresent(page::input);
        if (link == null) {
            page.output(recipe.primary(), recipe.itemYields().map(SolidProcessingRecipe.YieldRules::primary).orElse(10_000));
        } else {
            page.outputDetails(recipe.primary(), () -> linkedOutput(recipe, link));
        }
        recipe.secondary().ifPresent(output -> page.output(output,
                recipe.itemYields().map(SolidProcessingRecipe.YieldRules::secondary).orElse(10_000)));
        recipe.itemYields().flatMap(SolidProcessingRecipe.YieldRules::shared).ifPresent(output -> page.output(output.stack(), output.weight()));
        recipe.liquid().ifPresent(page::output);
        page.work(recipe.ticks(), recipe.energyPerTick()).experience(recipe.experienceHundredths()).addTo(pages);
    }

    private static List<Component> linkedOutput(SolidProcessingRecipe first, SolidRecipeLink<RecipeHolder<SolidProcessingRecipe>> link) {
        var second = link.target().value();
        var output = link.products();
        long energy = (long) first.ticks() * first.energyPerTick() + (long) second.ticks() * second.energyPerTick();
        var lines = new ArrayList<Component>();
        lines.add(Component.translatable("mekenthalpy.jei.cycle_result",
                cycleStack(output.primary(), output.itemYields().map(SolidProcessingRecipe.YieldRules::primary).orElse(10_000))));
        output.secondary().ifPresent(stack -> lines.add(Component.translatable("mekenthalpy.jei.cycle_byproduct",
                cycleStack(stack, output.itemYields().map(SolidProcessingRecipe.YieldRules::secondary).orElse(10_000)))));
        output.itemYields().flatMap(SolidProcessingRecipe.YieldRules::shared).ifPresent(shared ->
                lines.add(Component.translatable("mekenthalpy.jei.cycle_byproduct", cycleStack(shared.stack(), shared.weight()))));
        output.liquid().ifPresent(fluid -> lines.add(Component.translatable("mekenthalpy.jei.cycle_fluid",
                fluid.getHoverName(), fluid.getAmount())));
        lines.add(Component.translatable("mekenthalpy.jei.cycle_cost", first.ticks() + second.ticks(), EnergyDisplay.of(energy).getTextComponent()));
        return lines;
    }

    private static Component cycleStack(ItemStack stack, int weight) {
        return stack.getHoverName().copy().append(" ").append(RecipePage.yieldText(stack, weight));
    }

    private static void brewing(Level level, RecipeHolder<BulkBrewingRecipe> holder, List<RecipePage> pages) {
        var recipe = holder.value();
        if (recipe.transformation().isPresent()) {
            var rule = recipe.transformation().orElseThrow();
            new RecipePage.Builder(holder.id()).input(rule.input(), Component.translatable("mekenthalpy.jei.brew_bulk"))
                    .input(rule.reagent()).output(rule.output())
                    .work(recipe.ticks(), recipe.energyPerTick()).addTo(pages);
            return;
        }
        var reagents = BuiltInRegistries.ITEM.stream().map(Item::getDefaultInstance)
                .filter(stack -> !stack.isEmpty() && recipe.acceptsReagent(stack, level)).toList();
        for (var potion : potions(level)) {
            var dose = potion.equals(Potions.WATER) ? new FluidStack(Fluids.WATER, recipe.batchVolume())
                    : PotionFluid.dose(new PotionContents(potion), recipe.batchVolume());
            for (var reagent : reagents) {
                var output = recipe.brew(new BulkBrewingRecipe.Input(dose, reagent), level);
                if (!output.isEmpty()) {
                    var reagentId = BuiltInRegistries.ITEM.getKey(reagent.getItem());
                    var id = holder.id().withSuffix("/" + potionKey(potion) + "/" + path(reagentId));
                    new RecipePage.Builder(id).input(dose, Component.translatable("mekenthalpy.jei.brew_bulk"))
                            .input(List.of(reagent)).output(output)
                            .work(recipe.ticks(), recipe.energyPerTick()).addTo(pages);
                }
            }
        }
    }

    private static void outputUnits(RecipePage.Builder page, ItemStack stack, int weight) {
        page.output(stack.copyWithCount(1), weight);
    }

    private static List<Holder.Reference<Potion>> potions(Level level) {
        return level.registryAccess().registryOrThrow(Registries.POTION).holders().toList();
    }

    private static String potionKey(Holder<Potion> potion) {
        return path(potion.unwrapKey().orElseThrow().location());
    }

    private static String path(ResourceLocation id) {
        return id.getNamespace() + "/" + id.getPath();
    }

    static <I extends RecipeInput, R extends Recipe<I>> List<RecipeHolder<R>> holders(Level level,
            net.minecraft.world.item.crafting.RecipeType<R> type) {
        return level.getRecipeManager().getAllRecipesFor(type).stream().sorted(Comparator.comparing(RecipeHolder::id)).toList();
    }

    private static List<ItemLike> sawmills() {
        var machines = new ArrayList<ItemLike>();
        machines.add(MekanismBlocks.PRECISION_SAWMILL.get());
        for (var tier : FactoryTier.values()) {
            var block = MekanismBlocks.getFactory(tier, FactoryType.SAWING);
            if (block != null) machines.add(block.get());
        }
        BuiltInRegistries.BLOCK.keySet().stream().filter(dev.mekenthalpy.integration.mekanism.MekanismMachineSupport::isExternalSawingId)
              .map(BuiltInRegistries.BLOCK::get).filter(block -> !machines.contains(block)).forEach(machines::add);
        return List.copyOf(machines);
    }

    private static List<ItemLike> reclaimers(boolean dryMilling) {
        return Arrays.stream(InductionReclaimerBlocks.Variant.values()).filter(variant -> variant.dryMilling() == dryMilling)
                .<ItemLike>map(InductionReclaimerBlocks.Variant::block).toList();
    }

    private static <T> List<ItemLike> blocks(T[] values, Function<T, ItemLike> block) {
        return Arrays.stream(values).map(block).toList();
    }
}
