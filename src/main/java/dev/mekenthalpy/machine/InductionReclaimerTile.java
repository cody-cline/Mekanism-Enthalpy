package dev.mekenthalpy.machine;

import dev.mekenthalpy.integration.mekanism.AugmentableMachineEnergy;
import dev.mekenthalpy.recipe.AdaptiveProcessingRecipes;
import dev.mekenthalpy.recipe.InductionCatalystRecipe;
import dev.mekenthalpy.recipe.MachineRecipeIndex;
import dev.mekenthalpy.recipe.MetalReclaimingRecipe;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.IContentsListener;
import mekanism.api.RelativeSide;
import mekanism.api.SerializationConstants;
import mekanism.api.inventory.IInventorySlot;
import mekanism.common.attachments.containers.item.AttachedItems;
import mekanism.common.capabilities.holder.energy.EnergyContainerHelper;
import mekanism.common.capabilities.holder.energy.IEnergyContainerHolder;
import mekanism.common.capabilities.holder.slot.IInventorySlotHolder;
import mekanism.common.capabilities.holder.slot.InventorySlotHelper;
import mekanism.common.inventory.container.MekanismContainer;
import mekanism.common.inventory.container.sync.SyncableInt;
import mekanism.common.inventory.container.sync.SyncableLong;
import mekanism.common.inventory.slot.EnergyInventorySlot;
import mekanism.common.inventory.slot.OutputInventorySlot;
import mekanism.common.inventory.container.slot.ContainerSlotType;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.tile.component.TileComponentEjector;
import mekanism.common.tile.component.config.ConfigInfo;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.component.config.slot.InventorySlotInfo;
import mekanism.common.upgrade.IUpgradeData;
import mekanism.common.util.MekanismUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import org.jetbrains.annotations.Nullable;

public final class InductionReclaimerTile extends ExperienceProducerTile
        implements MachineUpgrades.SlagSortingHost, MachineUpgrades.ByproductOverflowHost, MachineUpgrades.CatalystReclamationHost {
    private static final String WORK = "mekenthalpy_metal_reclaiming_work";
    private static final String FACTORY_WORK = "mekenthalpy_metal_reclaiming_lines";
    private static final String LANE_ADDITIVES = "mekenthalpy_lane_additives";
    private static final int NO_ROLL = -1;
    private final MachineRecipeIndex<MetalReclaimingRecipe.Input, InductionCatalystRecipe> catalysts;

    private AugmentableMachineEnergy<InductionReclaimerTile> energy;
    private List<Line> lines;
    private EnergyInventorySlot chargeSlot;
    private boolean migrateSharedAdditive;
    private OutputInventorySlot tailings;
    private OutputInventorySlot extraTailings;
    private int firstLine;
    private long energyUsed;
    private int clientExperience;

    public InductionReclaimerTile(BlockPos pos, BlockState state) {
        super(state.getBlockHolder(), pos, state);
        boolean dryMilling = variant().dryMilling();
        catalysts = new MachineRecipeIndex<>(dryMilling ? InductionCatalystRecipe.MILLING_TYPE : InductionCatalystRecipe.TYPE,
                InductionCatalystRecipe.CODEC.codec());
        ConfigInfo items = configComponent.getConfig(TransmissionType.ITEM);
        items.addSlotInfo(DataType.INPUT_1, new InventorySlotInfo(true, false, lines.stream().<IInventorySlot>map(line -> line.scrap).toList()));
        items.addSlotInfo(DataType.INPUT_2, new InventorySlotInfo(true, false, lines.stream().<IInventorySlot>map(line -> line.flux).toList()));
        items.addSlotInfo(DataType.OUTPUT_1, new InventorySlotInfo(false, true, lines.stream().<IInventorySlot>map(line -> line.result).toList()));
        List<IInventorySlot> wasteOutputs = new ArrayList<>(lines.size() + 2);
        lines.forEach(line -> wasteOutputs.add(line.byproduct));
        wasteOutputs.add(tailings);
        if (extraTailings != null) {
            wasteOutputs.add(extraTailings);
        }
        items.addSlotInfo(DataType.OUTPUT_2, new InventorySlotInfo(false, true, wasteOutputs));
        items.addSlotInfo(DataType.ENERGY, new InventorySlotInfo(true, true, chargeSlot));
        if (!dryMilling) {
            items.addSlotInfo(DataType.EXTRA, new InventorySlotInfo(true, false, lines.stream().<IInventorySlot>map(line -> line.additive).toList()));
            items.setDataType(DataType.EXTRA, RelativeSide.TOP);
        }
        var inputs = lines.stream().<IInventorySlot>flatMap(line -> line.inputs().stream()).toList();
        MachinePortRoles.groupedItems(items, inputs);
        items.setDataType(DataType.INPUT_1, RelativeSide.LEFT);
        items.setDataType(DataType.INPUT_2, RelativeSide.BACK);
        items.setDataType(DataType.OUTPUT_1, RelativeSide.FRONT);
        items.setDataType(DataType.OUTPUT_2, RelativeSide.RIGHT);
        items.setDataType(DataType.ENERGY, RelativeSide.BOTTOM);
        setupEnergyInput(energy);
        ejectorComponent = new TileComponentEjector(this);
        ejectorComponent.setOutputData(configComponent, TransmissionType.ITEM);
    }

    @Override
    protected IEnergyContainerHolder getInitialEnergyContainers(IContentsListener listener) {
        var holder = EnergyContainerHelper.forSideWithConfig(this);
        energy = new AugmentableMachineEnergy<>(this, listener);
        holder.addContainer(energy);
        return holder.build();
    }

    @Override
    protected IInventorySlotHolder getInitialInventory(IContentsListener listener) {
        var holder = InventorySlotHelper.forSideWithConfig(this);
        var variant = variant();
        int count = factoryLines(variant.lines());
        boolean factory = count > 1;
        boolean milling = variant.dryMilling();
        var layout = factoryLayout();
        int chargeX = factory ? FactoryGridLayout.POWER_SLOT_X : 31;
        chargeSlot = EnergyInventorySlot.fillOrConvert(energy, this::getLevel, listener,
                chargeX, factory ? FactoryGridLayout.PRIMARY_INPUT_Y : SingleMachineLayout.MIDDLE_Y);
        var allocated = new ArrayList<Line>(count);
        for (int i = 0; i < count; i++) {
            int x = layout.laneX(i, count);
            int inputX = factory ? x : 52;
            int outputX = factory ? x : SingleMachineLayout.OUTPUT_X;
            var third = milling ? null : new SealableInputSlot(this::acceptsAdditive, listener, inputX,
                    factory ? FactoryGridLayout.TERTIARY_INPUT_Y : SingleMachineLayout.BOTTOM_Y);
            if (third != null) {
                third.setSlotType(ContainerSlotType.EXTRA);
            }
            var line = new Line(
                    new SealableInputSlot(stack -> acceptsItem(stack, true), listener, inputX,
                            factory ? FactoryGridLayout.PRIMARY_INPUT_Y : milling ? SingleMachineLayout.PAIR_TOP_Y : SingleMachineLayout.TOP_Y),
                    new SealableInputSlot(stack -> acceptsItem(stack, false), listener, inputX,
                            factory ? FactoryGridLayout.SECONDARY_INPUT_Y : milling ? SingleMachineLayout.PAIR_BOTTOM_Y : SingleMachineLayout.MIDDLE_Y),
                    third,
                    OutputInventorySlot.at(listener, outputX, factory ? layout.outputY() : SingleMachineLayout.PAIR_TOP_Y),
                    OutputInventorySlot.at(listener, outputX, factory ? layout.secondaryOutputY() : SingleMachineLayout.PAIR_BOTTOM_Y));
            allocated.add(line);
            holder.addSlot(line.scrap);
            holder.addSlot(line.flux);
            holder.addSlot(line.result);
            holder.addSlot(line.byproduct);
            if (i == 0) {
                // Keep the single-machine inventory and charger at their original indices.
                holder.addSlot(chargeSlot);
            }
        }
        lines = List.copyOf(allocated);
        // The first third-input slot inherits the old common slot. Keep the residue and milling slots at their saved indices.
        if (!milling) {
            holder.addSlot(lines.getFirst().additive);
        }
        int tailingsX = factory ? layout.rightSlotX(count) : SingleMachineLayout.OUTPUT_X + SingleMachineLayout.SLOT;
        int tailingsY = milling ? layout.outputY() : layout.secondaryOutputY();
        tailings = OutputInventorySlot.at(listener, tailingsX, factory ? tailingsY :
                milling ? SingleMachineLayout.PAIR_TOP_Y : SingleMachineLayout.PAIR_BOTTOM_Y);
        holder.addSlot(tailings);
        if (milling) {
            extraTailings = OutputInventorySlot.at(listener, tailingsX, factory ? layout.secondaryOutputY() : SingleMachineLayout.PAIR_BOTTOM_Y);
            holder.addSlot(extraTailings);
        } else {
            for (int i = 1; i < count; i++) {
                holder.addSlot(lines.get(i).additive);
            }
        }
        return holder.build();
    }

    private InductionReclaimerBlocks.Variant variant() {
        return ((InductionReclaimerBlocks.ReclaimerBlock) getBlockHolder().value()).variant();
    }

    public FactoryGridLayout factoryLayout() {
        return variant().dryMilling() ? FactoryGridLayout.DUAL_INPUT : FactoryGridLayout.TRIPLE_INPUT;
    }

    public boolean isAdditiveSlot(IInventorySlot slot) {
        return lines.stream().anyMatch(line -> line.additive == slot);
    }

    public boolean isSharedTailingsSlot(IInventorySlot slot) {
        return slot == tailings || slot == extraTailings;
    }

    @Override
    protected boolean onUpdateServer() {
        boolean sendUpdate = super.onUpdateServer();
        chargeSlot.fillContainerOrConvert();
        energyUsed = 0;
        processLanes(this::processWork);
        setActive(energyUsed > 0);
        return sendUpdate;
    }

    private void processWork() {
        var level = (ServerLevel) getLevel();
        var indexed = AdaptiveProcessingRecipes.index(level, variant().dryMilling());
        if (migrateSharedAdditive) {
            distributeLegacyAdditive(level, indexed);
        }
        if (isSorting()) {
            FactoryInputSorting.sort(lines.stream().filter(line -> line.progress == 0).map(Line::inputs).toList(),
                    stacks -> sortingDoses(indexed, stacks));
        }
        var stats = MachineUpgrades.stats(this);
        boolean enabled = canFunction();
        for (int i = 0; i < lineCount(); i++) {
            int index = (firstLine + i) % lineCount();
            var line = lines.get(index);
            var laneStats = stats.forLane(this, index);
            var candidates = indexed.candidates(line.scrap.recipeStack());
            energyUsed += ProcessingRounds.process(rounds -> process(level, line, candidates, laneStats, enabled, rounds));
        }
        firstLine = (firstLine + 1) % lineCount();
    }

    @Nullable
    private static int[] sortingDoses(AdaptiveProcessingRecipes.ProcessingIndex indexed, List<ItemStack> stacks) {
        var main = stacks.getFirst();
        var flux = stacks.get(1);
        var third = stacks.size() == 3 ? stacks.get(2) : ItemStack.EMPTY;
        return indexed.candidates(main).stream().map(entry -> entry.holder().value())
                .filter(recipe -> !recipe.resumeOnly() && recipe.scrap().ingredient().test(main)
                        && recipe.flux().map(ingredient -> ingredient.ingredient().test(flux)).orElse(flux.isEmpty())
                        && recipe.additive().map(ingredient -> ingredient.ingredient().test(third)).orElse(third.isEmpty()))
                .findFirst().map(recipe -> stacks.size() == 3
                        ? new int[]{recipe.scrap().count(), recipe.flux().map(SizedIngredient::count).orElse(0),
                                    recipe.additive().map(SizedIngredient::count).orElse(0)}
                        : new int[]{recipe.scrap().count(), recipe.flux().map(SizedIngredient::count).orElse(0)})
                .orElse(null);
    }

    private void distributeLegacyAdditive(ServerLevel level, AdaptiveProcessingRecipes.ProcessingIndex indexed) {
        migrateSharedAdditive = false;
        var first = lines.getFirst();
        var source = first.additive;
        var stored = source.recipeStack().copy();
        int reserved = 0;
        for (var line : lines.stream().sorted(Comparator.comparing(line -> line.progress == 0)).toList()) {
            var input = line.recipeInput(stored);
            var match = findRecipe(level, input, line, indexed.candidates(input.scrap()));
            if (match == null || !match.holder().value().matchesInputs(input)) {
                continue;
            }
            int dose = match.holder().value().additive().map(SizedIngredient::count).orElse(0);
            if (line == first) {
                reserved = dose;
            } else {
                int needed = dose - line.additive.getCount();
                if (needed > 0 && source.getCount() - reserved >= needed) {
                    var remaining = line.additive.insertItem(stored.copyWithCount(needed), Action.EXECUTE, AutomationType.INTERNAL);
                    source.shrinkStack(needed - remaining.getCount(), Action.EXECUTE);
                }
            }
        }
        markForSave();
    }

    private long process(ServerLevel level, Line line, List<MachineRecipeIndex.Entry<MetalReclaimingRecipe>> indexed,
                         MachineUpgrades.Stats stats, boolean enabled, ProcessingRounds rounds) {
        var input = line.recipeInput(line.additive == null ? ItemStack.EMPTY : line.additive.recipeStack());
        var match = findRecipe(level, input, line, indexed);
        if (match == null) {
            resetWork(line);
            line.duration = line.byproductChance = 0;
            return 0;
        }

        var recipe = match.holder().value();
        var byproduct = recipe.byproduct().orElse(null);
        if (line.progress > 0 && (!match.holder().id().equals(line.activeRecipe) || !match.signature().equals(line.signature))) {
            resetWork(line);
        }
        line.duration = stats.processingTicks(MekanismUtils.getTicks(this, recipe.ticks()));
        if (!rounds.permits(this, stats, match.holder().id(), recipe.ticks(), line.duration, line.progress)) {
            return 0;
        }
        long cost = stats.processingEnergyPerTick(this, recipe.ticks(), MekanismUtils.getEnergyPerTick(this, recipe.energyPerTick()));
        if (recipe.mineral().isPresent()) {
            return processMineral(level, line, match, input, stats, enabled, cost, rounds);
        }
        rounds.wants(this, cost);
        if (line.progress > 0 && byproduct != null && line.batchRoll == NO_ROLL) {
            resetWork(line);
            if (recipe.resumeOnly() || match.historical()) {
                return 0;
            }
        }
        line.byproductChance = byproduct == null ? 0
                : byproduct.allowSorting() ? stats.byproductChance(byproduct.chance()) : byproduct.chance();
        if (!enabled || !recipe.matchesInputs(input)
                || energy.extract(cost, Action.SIMULATE, AutomationType.INTERNAL) != cost
                || !line.result.insertItem(recipe.result(), Action.SIMULATE, AutomationType.INTERNAL).isEmpty()
                || !stats.byproductOverflow() && byproduct != null && line.byproductChance > 0
                    && !line.byproduct.insertItem(byproduct.stack(), Action.SIMULATE, AutomationType.INTERNAL).isEmpty()) {
            return 0;
        }
        int earned = line.progress + 1 >= line.duration ? experience(recipe, input.scrap()) : 0;

        energy.extract(cost, Action.EXECUTE, AutomationType.INTERNAL);
        if (line.progress == 0) {
            line.activeRecipe = match.holder().id();
            line.signature = match.signature();
            // Reserve one hidden sample for this paid batch. Compare it against the chance only at commit.
            line.batchRoll = byproduct == null ? NO_ROLL : level.getRandom().nextInt(MachineUpgrades.MAX_CHANCE);
        }
        if (++line.progress >= line.duration) {
            line.scrap.shrinkStack(recipe.scrap().count(), Action.EXECUTE);
            recipe.flux().ifPresent(ingredient -> line.flux.shrinkStack(ingredient.count(), Action.EXECUTE));
            recipe.additive().ifPresent(ingredient -> line.additive.shrinkStack(ingredient.count(), Action.EXECUTE));
            line.result.insertItem(recipe.result(), Action.EXECUTE, AutomationType.INTERNAL);
            if (byproduct != null && line.batchRoll < line.byproductChance) {
                line.byproduct.insertItem(byproduct.stack(), Action.EXECUTE, AutomationType.INTERNAL);
            }
            storeExperienceHundredths(earned);
            line.clearWork();
        }
        markForSave();
        return cost;
    }

    private long processMineral(ServerLevel level, Line line, MachineRecipeIndex.Entry<MetalReclaimingRecipe> match,
                                MetalReclaimingRecipe.Input input, MachineUpgrades.Stats stats, boolean enabled, long baseCost,
                                ProcessingRounds rounds) {
        var recipe = match.holder().value();
        var mineral = recipe.mineral().orElseThrow();
        var work = line.mineralWork;
        if (line.progress > 0 && work == null) {
            resetWork(line);
            if (recipe.resumeOnly() || match.historical()) {
                return 0;
            }
        }
        MachineRecipeIndex.Entry<InductionCatalystRecipe> catalyst = null;
        if (work != null && work.catalystId() != null) {
            catalyst = catalysts.entries(level).stream().filter(entry -> entry.holder().id().equals(work.catalystId()))
                    .findFirst().orElse(null);
            if (catalyst == null || !catalyst.signature().equals(work.catalystSignature())) {
                resetWork(line);
                return 0;
            }
            if (!catalyst.holder().value().matches(input, level)) {
                return 0;
            }
        } else if (work == null && mineral.allowCatalyst() && !input.flux().isEmpty()) {
            catalyst = catalysts.entries(level).stream().filter(entry -> entry.holder().value().matches(input, level))
                    .findFirst().orElse(null);
        }

        var rule = catalyst == null ? null : catalyst.holder().value();
        var plan = InductionMineralWork.plan(recipe, mineral, rule, stats);
        var secondary = recipe.byproduct().orElse(null);
        var residue = mineral.tailings().orElse(null);
        var extra = mineral.extraTailings().orElse(null);
        line.byproductChance = secondary == null ? plan.tailingsChance() : plan.secondaryChance();
        int catalystEnergy = work != null ? work.catalystEnergyMultiplier()
                : rule == null ? MachineUpgrades.MAX_CHANCE : stats.catalystEnergyMultiplier();
        long cost = MachineUpgrades.Stats.catalystEnergyPerTick(InductionMineralWork.energy(baseCost, rule), catalystEnergy);
        rounds.wants(this, cost);
        if (work != null && (work.primary() < plan.minPrimary() || work.primary() > plan.maxPrimary()
                || work.secondary() && secondary == null || work.tailings() && residue == null
                || work.extraTailings() && extra == null)) {
            resetWork(line);
            return 0;
        }
        if (!enabled || !recipe.matchesInputs(input) || energy.extract(cost, Action.SIMULATE, AutomationType.INTERNAL) != cost
                || !canStore(line.result, recipe.result(), plan.maxPrimary())
                || !stats.byproductOverflow() && (
                        !fits(line.byproduct, secondary, plan.secondaryChance() > 0 || work != null && work.secondary())
                        || !fits(tailings, residue, plan.tailingsChance() > 0 || work != null && work.tailings())
                        || !fits(extraTailings, extra, plan.extraTailingsChance() > 0 || work != null && work.extraTailings()))) {
            return 0;
        }
        int earned = line.progress + 1 >= line.duration ? experience(recipe, input.scrap()) : 0;
        energy.extract(cost, Action.EXECUTE, AutomationType.INTERNAL);
        if (work == null) {
            line.activeRecipe = match.holder().id();
            line.signature = match.signature();
            line.mineralWork = plan.sample(level.getRandom(), catalyst, stats);
        }
        if (++line.progress >= line.duration) {
            var paid = line.mineralWork;
            line.scrap.shrinkStack(recipe.scrap().count(), Action.EXECUTE);
            if (paid.consumeCatalyst()) {
                line.flux.shrinkStack(1, Action.EXECUTE);
            }
            if (paid.primary() > 0) {
                line.result.insertItem(recipe.result().copyWithCount(paid.primary()), Action.EXECUTE, AutomationType.INTERNAL);
            }
            if (paid.secondary()) {
                line.byproduct.insertItem(secondary.stack(), Action.EXECUTE, AutomationType.INTERNAL);
            }
            if (paid.tailings()) {
                tailings.insertItem(residue.stack(), Action.EXECUTE, AutomationType.INTERNAL);
            }
            if (paid.extraTailings()) {
                extraTailings.insertItem(extra.stack(), Action.EXECUTE, AutomationType.INTERNAL);
            }
            storeExperienceHundredths(earned);
            line.clearWork();
        }
        markForSave();
        return cost;
    }

    private static boolean fits(OutputInventorySlot slot, MetalReclaimingRecipe.Byproduct output, boolean needed) {
        return !needed || slot != null && output != null && canStore(slot, output.stack(), output.stack().getCount());
    }

    private static boolean canStore(OutputInventorySlot slot, ItemStack stack, int count) {
        return count == 0 || slot.insertItem(stack.copyWithCount(count), Action.SIMULATE, AutomationType.INTERNAL).isEmpty();
    }

    private static int experience(MetalReclaimingRecipe recipe, ItemStack input) {
        long earned = recipe.experienceHundredths();
        if (recipe.recoverEnchantments()) {
            for (var entry : EnchantmentHelper.getEnchantmentsForCrafting(input).entrySet()) {
                var enchantment = entry.getKey();
                if (!enchantment.is(EnchantmentTags.CURSE)) {
                    earned += (long) HUNDREDTHS_PER_POINT * Math.max(0, enchantment.value().getMinCost(entry.getIntValue()));
                }
            }
        }
        return (int) Math.min(earned, MAX_EXPERIENCE_HUNDREDTHS);
    }

    private static MachineRecipeIndex.Entry<MetalReclaimingRecipe> findRecipe(ServerLevel level, MetalReclaimingRecipe.Input input,
            Line line, List<MachineRecipeIndex.Entry<MetalReclaimingRecipe>> indexed) {
        if (input.scrap().isEmpty()) {
            return null;
        }
        MachineRecipeIndex.Entry<MetalReclaimingRecipe> first = null;
        MachineRecipeIndex.Entry<MetalReclaimingRecipe> ready = null;
        for (var entry : indexed) {
            var paid = line.progress > 0 && entry.holder().id().equals(line.activeRecipe) ? entry.paid(line.signature) : null;
            var recipe = paid == null ? entry.holder().value() : paid.holder().value();
            if (!recipe.scrap().ingredient().test(input.scrap())
                    || !input.flux().isEmpty() && recipe.flux().filter(ingredient -> !ingredient.ingredient().test(input.flux())).isPresent()
                    || !input.additive().isEmpty() && recipe.additive().filter(ingredient -> !ingredient.ingredient().test(input.additive())).isPresent()) {
                continue;
            }
            if (paid != null) return paid;
            if (recipe.resumeOnly()) {
                continue;
            }
            if (first == null) {
                first = entry;
            }
            if (recipe.matches(input, level) && (ready == null
                    || ready.holder().value().flux().isEmpty() && recipe.flux().isPresent())) {
                ready = entry;
            }
        }
        return ready == null ? first : ready;
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack, @Nullable Direction side) {
        if (super.isItemValid(slot, stack, side)) return true;
        // A previous ambiguous delivery can move to this free position as the real primary arrives.
        return groupedFace(side) && !stack.isEmpty() && insertItem(slot, stack, side, Action.SIMULATE).getCount() < stack.getCount();
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, @Nullable Direction side, Action action) {
        if (slot < 0 || stack.isEmpty() || !groupedFace(side) || !(getLevel() instanceof ServerLevel level)) {
            return super.insertItem(slot, stack, side, action);
        }
        int width = variant().dryMilling() ? 2 : 3;
        if (slot >= width * lines.size()) return super.insertItem(slot, stack, side, action);
        var line = lines.get(slot / width);
        int column = slot % width;
        var target = line.inputs().get(column);
        if (getInventorySlot(slot, side) != target || SealableInputSlot.isSeal(stack) || target.sealed()) return stack;
        if (!target.isEmpty()) {
            if (!ItemStack.isSameItemSameComponents(stack, target.getStack())) return stack;
            boolean flexible = target.canReassign();
            var remainder = super.insertItem(slot, stack, side, action);
            if (action.execute() && flexible) target.allowReassignment();
            return remainder;
        }
        if (line.progress > 0 || line.scrap.sealed()) return stack;
        boolean empty = line.emptyInputs();
        if (empty && !target.isItemValidForInsertion(stack, AutomationType.EXTERNAL)) return stack;
        var index = AdaptiveProcessingRecipes.index(level, variant().dryMilling());
        if (empty && !line.flux.sealed() && (line.additive == null || !line.additive.sealed())) {
            // A partially filled lane should receive its partner before an earlier idle lane starts.
            if (hasWaitingPartner(level, index, stack, line)) return stack;
            var remainder = super.insertItem(slot, stack, side, action);
            if (action.execute() && remainder.getCount() < stack.getCount()) target.allowReassignment();
            return remainder;
        }
        var plan = plan(level, index, line, column, stack);
        return plan == null ? stack : plan.apply(stack, action);
    }

    @Nullable
    private AlloyInputRouting.Plan plan(ServerLevel level, AdaptiveProcessingRecipes.ProcessingIndex index, Line line,
            int column, ItemStack stack) {
        return AlloyInputRouting.plan(line.inputs(), column, stack, index, part -> catalysts.entries(level).stream()
                .anyMatch(entry -> entry.holder().value().ingredient().test(part)));
    }

    private boolean hasWaitingPartner(ServerLevel level, AdaptiveProcessingRecipes.ProcessingIndex index, ItemStack stack, Line excluded) {
        for (var other : lines) {
            if (other == excluded || other.progress != 0 || other.emptyInputs() || other.scrap.sealed()) continue;
            var inputs = other.inputs();
            for (int i = 0; i < inputs.size(); i++) {
                if (inputs.get(i).isEmpty() && plan(level, index, other, i, stack) != null) return true;
            }
        }
        return false;
    }

    private boolean acceptsItem(ItemStack stack, boolean scrap) {
        if (!(getLevel() instanceof ServerLevel level)) {
            return true;
        }
        var indexed = AdaptiveProcessingRecipes.index(level, variant().dryMilling());
        return !scrap && catalysts.entries(level).stream().anyMatch(entry -> entry.holder().value().ingredient().test(stack))
                || (scrap ? indexed.candidates(stack) : indexed.all()).stream().anyMatch(entry -> {
            var recipe = entry.holder().value();
            return scrap ? recipe.scrap().ingredient().test(stack)
                    : recipe.flux().map(ingredient -> ingredient.ingredient().test(stack)).orElse(false);
        });
    }

    private boolean acceptsAdditive(ItemStack stack) {
        return !(getLevel() instanceof ServerLevel level) || AdaptiveProcessingRecipes.index(level, variant().dryMilling()).all().stream().anyMatch(entry ->
                entry.holder().value().additive().filter(ingredient -> ingredient.ingredient().test(stack)).isPresent());
    }

    @Override
    public int upgradeTailStart() {
        return 4 * lineCount() + 1;
    }

    private void resetWork(Line line) {
        if (line.progress > 0) {
            line.clearWork();
            markForSave();
        }
    }

    public int lineCount() {
        return lines.size();
    }

    public AugmentableMachineEnergy<InductionReclaimerTile> energy() {
        return energy;
    }

    public long energyUsed() {
        return energyUsed;
    }

    public int availableExperience() {
        return getLevel() instanceof ServerLevel ? storedExperience() : clientExperience;
    }

    public boolean claimExperience(ServerPlayer player) {
        return claimStoredExperience(player);
    }

    @Override
    public void changePace(int lane, MachineUpgrades.PaceChange change) {
        var line = lines.get(lane);
        line.progress = change.progress(line.progress);
    }

    public int progressTicks() {
        return progressTicks(0);
    }

    public int progressTicks(int line) {
        return lines.get(line).progress;
    }

    public double scaledProgress() {
        return scaledProgress(0);
    }

    public double scaledProgress(int line) {
        Line state = lines.get(line);
        return state.duration == 0 ? 0 : Math.min(1, (double) state.progress / state.duration);
    }

    public int byproductChance() {
        return byproductChance(0);
    }

    public int byproductChance(int line) {
        return lines.get(line).byproductChance;
    }

    @Override
    public void addContainerTrackers(MekanismContainer menu) {
        super.addContainerTrackers(menu);
        menu.track(SyncableLong.create(this::energyUsed, value -> energyUsed = value));
        menu.track(SyncableInt.create(this::availableExperience, value -> clientExperience = value));
        for (Line line : lines) {
            menu.track(SyncableInt.create(() -> line.progress, value -> line.progress = value));
            menu.track(SyncableInt.create(() -> line.duration, value -> line.duration = value));
            menu.track(SyncableInt.create(() -> line.byproductChance, value -> line.byproductChance = value));
        }
    }

    @Override
    public void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (lineCount() == 1) {
            var work = lines.getFirst().saveWork();
            if (!work.isEmpty()) {
                tag.put(WORK, work);
            }
        } else {
            var stored = new ListTag();
            lines.forEach(line -> stored.add(line.saveWork()));
            tag.put(FACTORY_WORK, stored);
            if (!variant().dryMilling() && !migrateSharedAdditive) {
                tag.putBoolean(LANE_ADDITIVES, true);
            }
        }
    }

    @Override
    public void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        ListTag stored = tag.getList(FACTORY_WORK, Tag.TAG_COMPOUND);
        for (int i = 0; i < lineCount(); i++) {
            var work = i < stored.size() ? stored.getCompound(i) : i == 0 ? tag.getCompound(WORK) : new CompoundTag();
            lines.get(i).loadWork(work);
        }
        migrateSharedAdditive = lineCount() > 1 && !variant().dryMilling()
                && !tag.getBoolean(LANE_ADDITIVES) && !lines.getFirst().additive.recipeStack().isEmpty();
    }

    public boolean hasLegacySharedAdditive(AttachedItems attached) {
        // Older factories stored one common additive and one residue after the original lanes.
        return !variant().dryMilling() && lineCount() > 1 && attached.size() == upgradeTailStart() + 2;
    }

    @Override
    public void applyInventorySlots(DataComponentInput input, List<IInventorySlot> slots, AttachedItems attached) {
        boolean legacy = hasLegacySharedAdditive(attached);
        super.applyInventorySlots(input, legacy ? slots.subList(0, attached.size()) : slots, attached);
        migrateSharedAdditive = legacy && !lines.getFirst().additive.recipeStack().isEmpty();
    }

    @Override
    public IUpgradeData getUpgradeData(HolderLookup.Provider registries) {
        return new UpgradeData(saveWithoutMetadata(registries), upgradeTailStart());
    }

    @Override
    public void parseUpgradeData(HolderLookup.Provider registries, IUpgradeData data) {
        if (data instanceof UpgradeData snapshot) {
            var moved = snapshot.state().copy();
            // The four original slots per line stay fixed. Shift the residue slots and the whole third-input section together.
            for (Tag entry : moved.getList(SerializationConstants.ITEMS, Tag.TAG_COMPOUND)) {
                var slot = (CompoundTag) entry;
                int index = slot.getByte(SerializationConstants.SLOT);
                if (index >= snapshot.sharedSlotIndex()) {
                    slot.putByte(SerializationConstants.SLOT, (byte) (upgradeTailStart() + (index - snapshot.sharedSlotIndex())));
                }
            }
            loadWithComponents(moved, registries);
        } else {
            super.parseUpgradeData(registries, data);
        }
    }

    private record UpgradeData(CompoundTag state, int sharedSlotIndex) implements IUpgradeData {
    }

    private static final class Line {
        private final List<SealableInputSlot> inputs;
        private final SealableInputSlot scrap;
        private final SealableInputSlot flux;
        @Nullable private final SealableInputSlot additive;
        private final OutputInventorySlot result;
        private final OutputInventorySlot byproduct;
        private ResourceLocation activeRecipe;
        private String signature = "";
        private int progress;
        private int duration;
        private int batchRoll = NO_ROLL;
        private int byproductChance;
        private InductionMineralWork mineralWork;

        private Line(SealableInputSlot scrap, SealableInputSlot flux, @Nullable SealableInputSlot additive,
                     OutputInventorySlot result, OutputInventorySlot byproduct) {
            this.scrap = scrap;
            this.flux = flux;
            this.additive = additive;
            this.inputs = additive == null ? List.of(scrap, flux) : List.of(scrap, flux, additive);
            this.result = result;
            this.byproduct = byproduct;
        }

        private List<SealableInputSlot> inputs() {
            return inputs;
        }

        private boolean emptyInputs() {
            return scrap.isEmpty() && flux.isEmpty() && (additive == null || additive.isEmpty());
        }

        private MetalReclaimingRecipe.Input recipeInput(ItemStack third) {
            return new MetalReclaimingRecipe.Input(scrap.recipeStack(), flux.recipeStack(), third);
        }

        private void clearWork() {
            activeRecipe = null;
            signature = "";
            progress = 0;
            batchRoll = NO_ROLL;
            mineralWork = null;
        }

        private CompoundTag saveWork() {
            var work = new CompoundTag();
            if (progress == 0) {
                int grouped = 0;
                for (int i = 0; i < inputs.size(); i++) if (inputs.get(i).canReassign()) grouped |= 1 << i;
                if (grouped != 0) work.putByte("grouped_inputs", (byte) grouped);
            }
            if (progress > 0 && activeRecipe != null) {
                work.putInt("ticks", progress);
                work.putString("recipe", activeRecipe.toString());
                work.putString("signature", signature);
                if (batchRoll != NO_ROLL) {
                    work.putInt("roll", batchRoll);
                }
                if (mineralWork != null) {
                    work.put("mineral", mineralWork.save());
                }
            }
            return work;
        }

        private void loadWork(CompoundTag work) {
            activeRecipe = ResourceLocation.tryParse(work.getString("recipe"));
            signature = work.getString("signature");
            progress = activeRecipe == null || signature.isEmpty() ? 0 : Math.clamp(work.getInt("ticks"), 0, 72_000);
            int savedRoll = work.contains("roll", Tag.TAG_INT) ? work.getInt("roll") : NO_ROLL;
            batchRoll = savedRoll >= 0 && savedRoll < MachineUpgrades.MAX_CHANCE ? savedRoll : NO_ROLL;
            mineralWork = progress > 0 && work.contains("mineral", Tag.TAG_COMPOUND)
                    ? InductionMineralWork.load(work.getCompound("mineral")) : null;
            if (progress == 0) {
                int grouped = work.getByte("grouped_inputs");
                for (int i = 0; i < inputs.size(); i++) {
                    if ((grouped & (1 << i)) != 0) inputs.get(i).allowReassignment();
                }
            }
            duration = byproductChance = 0;
        }
    }
}
