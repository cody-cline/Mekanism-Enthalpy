package dev.mekenthalpy.machine;

import dev.mekenthalpy.integration.mekanism.AugmentableMachineEnergy;
import dev.mekenthalpy.integration.mekanism.AugmentableFluidTank;
import dev.mekenthalpy.recipe.MachineRecipeIndex;
import dev.mekenthalpy.recipe.OrganicCatalystRecipe;
import dev.mekenthalpy.recipe.OrganicInfusingRecipe;
import dev.mekenthalpy.recipe.OrganicInfusingRecipe.Counts;
import dev.mekenthalpy.recipe.OrganicRecipeLookup;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.IContentsListener;
import mekanism.api.RelativeSide;
import mekanism.api.SerializationConstants;
import mekanism.api.fluid.IExtendedFluidTank;
import mekanism.api.inventory.IInventorySlot;
import mekanism.common.capabilities.holder.energy.EnergyContainerHelper;
import mekanism.common.capabilities.holder.energy.IEnergyContainerHolder;
import mekanism.common.capabilities.holder.fluid.FluidTankHelper;
import mekanism.common.capabilities.holder.fluid.IFluidTankHolder;
import mekanism.common.capabilities.holder.slot.IInventorySlotHolder;
import mekanism.common.capabilities.holder.slot.InventorySlotHelper;
import mekanism.common.inventory.container.MekanismContainer;
import mekanism.common.inventory.container.sync.SyncableBoolean;
import mekanism.common.inventory.container.sync.SyncableInt;
import mekanism.common.inventory.container.sync.SyncableLong;
import mekanism.common.inventory.slot.EnergyInventorySlot;
import mekanism.common.inventory.slot.OutputInventorySlot;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.tile.component.TileComponentEjector;
import mekanism.common.tile.component.config.ConfigInfo;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.component.config.slot.InventorySlotInfo;
import mekanism.common.tile.component.config.slot.FluidSlotInfo;
import mekanism.common.upgrade.IUpgradeData;
import mekanism.common.util.MekanismUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.neoforge.fluids.FluidStack;

public final class OrganicInfuserTile extends ExperienceProducerTile
        implements MachineUpgrades.SeedRecoveryHost, MachineUpgrades.ByproductOverflowHost, MachineUpgrades.ByproductEnrichmentHost,
        MachineUpgrades.CatalystReclamationHost {
    private static final String WORK = "mekenthalpy_organic_infusing_work";
    private static final String FACTORY_WORK = "mekenthalpy_organic_infusing_lines";
    private static final String RECYCLING = "mekenthalpy_seed_recycling";
    private static final int SEED_RESERVE = 8;
    private final MachineRecipeIndex<SingleRecipeInput, OrganicCatalystRecipe> catalysts =
            new MachineRecipeIndex<>(OrganicCatalystRecipe.TYPE, OrganicCatalystRecipe.CODEC.codec());

    private AugmentableMachineEnergy<OrganicInfuserTile> energy;
    // Mekanism calls the virtual container factories from its constructor, fluids before items.
    private List<Line> lines;
    private EnergyInventorySlot chargeSlot;
    private OutputInventorySlot returnedSeeds;
    private OutputInventorySlot byproducts;
    private int firstLine;
    private long energyUsed;
    private boolean recycling;

    public OrganicInfuserTile(BlockPos pos, BlockState state) {
        super(state.getBlockHolder(), pos, state);
        ConfigInfo items = configComponent.getConfig(TransmissionType.ITEM);
        items.addSlotInfo(DataType.INPUT_1, new InventorySlotInfo(true, false, lines.stream().<IInventorySlot>map(line -> line.seed).toList()));
        items.addSlotInfo(DataType.INPUT_2, new InventorySlotInfo(true, false, lines.stream().<IInventorySlot>map(line -> line.nutrient).toList()));
        List<IInventorySlot> inputs = new ArrayList<>(2 * lines.size());
        List<IInventorySlot> outputs = new ArrayList<>(lines.size() + 2);
        for (var line : lines) {
            inputs.add(line.seed);
            inputs.add(line.nutrient);
            outputs.add(line.harvest);
        }
        outputs.add(returnedSeeds);
        outputs.add(byproducts);
        MachinePortRoles.groupedItems(items, inputs, outputs);
        items.addSlotInfo(DataType.ENERGY, new InventorySlotInfo(true, true, chargeSlot));
        items.setDataType(DataType.INPUT_1, RelativeSide.LEFT);
        items.setDataType(DataType.INPUT_2, RelativeSide.RIGHT);
        items.setDataType(DataType.OUTPUT, RelativeSide.FRONT);
        items.setDataType(DataType.ENERGY, RelativeSide.BOTTOM);

        ConfigInfo fluids = configComponent.getConfig(TransmissionType.FLUID);
        fluids.addSlotInfo(DataType.INPUT, new FluidSlotInfo(true, false, lines.stream().map(line -> line.liquid).toList()));
        fluids.setCanEject(false);
        fluids.setDataType(DataType.INPUT, RelativeSide.BACK);
        setupEnergyInput(energy);
        ejectorComponent = new TileComponentEjector(this);
        ejectorComponent.setOutputData(configComponent, TransmissionType.ITEM);
    }

    @Override
    protected IEnergyContainerHolder getInitialEnergyContainers(IContentsListener listener) {
        EnergyContainerHelper holder = EnergyContainerHelper.forSideWithConfig(this);
        energy = new AugmentableMachineEnergy<>(this, listener);
        holder.addContainer(energy);
        return holder.build();
    }

    @Override
    protected IFluidTankHolder getInitialFluidTanks(IContentsListener listener) {
        FluidTankHelper holder = FluidTankHelper.forSideWithConfig(this);
        int count = factoryLines(((OrganicInfuserBlocks.InfuserBlock) getBlockHolder().value()).variant().lines());
        var allocated = new ArrayList<Line>(count);
        for (int i = 0; i < count; i++) {
            allocated.add(new Line(holder.addTank(AugmentableFluidTank.input(this, OrganicInfusingRecipe.TANK_CAPACITY, this::acceptsLiquid, listener))));
        }
        lines = List.copyOf(allocated);
        return holder.build();
    }

    @Override
    protected IInventorySlotHolder getInitialInventory(IContentsListener listener) {
        InventorySlotHelper holder = InventorySlotHelper.forSideWithConfig(this);
        boolean factory = lineCount() > 1;
        var layout = FactoryGridLayout.ORGANIC_INFUSING;
        chargeSlot = EnergyInventorySlot.fillOrConvert(energy, this::getLevel, listener,
                factory ? FactoryGridLayout.FLUID_POWER_X : SingleMachineLayout.RIGHT_X,
                factory ? FactoryGridLayout.FLUID_POWER_Y : SingleMachineLayout.MIDDLE_Y);
        for (int i = 0; i < lineCount(); i++) {
            var line = lines.get(i);
            int x = layout.laneX(i, lineCount());
            line.seed = new SealableInputSlot(stack -> acceptsItem(stack, true), listener, factory ? x : SingleMachineLayout.INPUT_X,
                    factory ? FactoryGridLayout.FLUID_INPUT_Y : SingleMachineLayout.TOP_Y);
            line.nutrient = new SealableInputSlot(stack -> acceptsItem(stack, false), listener, factory ? x : SingleMachineLayout.INPUT_X,
                    factory ? FactoryGridLayout.FLUID_SECONDARY_INPUT_Y : SingleMachineLayout.BOTTOM_Y);
            line.harvest = OutputInventorySlot.at(listener, factory ? x : SingleMachineLayout.OUTPUT_X,
                    factory ? layout.outputY() : SingleMachineLayout.TOP_Y);
            holder.addSlot(line.seed);
            holder.addSlot(line.nutrient);
            holder.addSlot(line.harvest);
            if (i == 0) {
                // Keep the original machine's first three item slots and its charger at index 3.
                holder.addSlot(chargeSlot);
            }
        }
        int extrasX = factory ? layout.rightSlotX(lineCount()) : SingleMachineLayout.OUTPUT_X;
        returnedSeeds = OutputInventorySlot.at(listener, extrasX, factory ? FactoryGridLayout.FLUID_BUCKET_Y : SingleMachineLayout.MIDDLE_Y);
        byproducts = OutputInventorySlot.at(listener, extrasX, factory ? FactoryGridLayout.FLUID_CONTAINER_RETURN_Y : SingleMachineLayout.BOTTOM_Y);
        holder.addSlot(returnedSeeds);
        holder.addSlot(byproducts);
        return holder.build();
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
        var indexed = OrganicRecipeLookup.get(level);
        if (isSorting()) {
            sortInputs(indexed);
        }
        var stats = MachineUpgrades.stats(this);
        boolean enabled = canFunction();
        for (int offset = 0; offset < lineCount(); offset++) {
            int index = (firstLine + offset) % lineCount();
            var line = lines.get(index);
            var laneStats = stats.forLane(this, index);
            energyUsed += ProcessingRounds.process(rounds -> process(line, level, indexed, laneStats, enabled, rounds));
        }
        firstLine = (firstLine + 1) % lineCount();
    }

    private void sortInputs(OrganicRecipeLookup indexed) {
        var idle = lines.stream().filter(line -> line.progress == 0 && !line.sealed()).toList();
        FactoryInputSorting.commonFluid(idle.stream().map(line -> line.liquid.getFluid()).toList()).ifPresent(fluid ->
                FactoryInputSorting.sort(idle.stream().map(line -> List.of(line.seed, line.nutrient)).toList(),
                        stacks -> indexed.candidates(stacks.get(0)).stream().map(entry -> entry.holder().value())
                                .filter(recipe -> !recipe.resumeOnly() && recipe.seed().ingredient().test(stacks.get(0))
                                        && (fluid.isEmpty() || recipe.liquid().ingredient().test(fluid))
                                        && recipe.nutrient().map(item -> item.ingredient().test(stacks.get(1))).orElse(true))
                                .map(recipe -> new int[]{recipe.seed().count(), recipe.nutrient().map(SizedIngredient::count).orElse(-1)})
                                .findFirst().orElse(null)));
    }

    private long process(Line line, ServerLevel level, OrganicRecipeLookup indexed,
                         MachineUpgrades.Stats stats, boolean enabled, ProcessingRounds rounds) {
        var input = new OrganicInfusingRecipe.Input(line.seed.recipeStack(), line.nutrient.recipeStack(), line.liquid.getFluid());
        var match = line.sealed() ? null : findMatch(line, input, indexed.candidates(input.seed()), findCatalyst(level, input.nutrient()));
        if (match == null) {
            line.recoveringSeed = false;
            resetWork(line);
            line.duration = 0;
            return 0;
        }

        var recipe = match.recipe().holder().value();
        line.recoveringSeed = recipe.retainSeed() || (stats.seedRecovery() && recipe.allowSeedRecovery());
        var catalyst = match.catalyst() == null ? OrganicCatalystRecipe.NEUTRAL : match.catalyst().holder().value();
        var weights = recipe.yields(catalyst, stats.enrichmentChance());
        var maximum = weights.maximum();
        boolean sampled = recipe.cultivation().isPresent() || match.catalyst() != null;
        if (line.progress > 0 && (!match.recipe().holder().id().equals(line.activeRecipe)
                || !match.recipe().signature().equals(line.signature) || !match.catalystSignature().equals(line.catalystSignature)
                || sampled != (line.sample != null) || line.sample != null && (!line.sample.fitsIn(maximum)
                || recipe.alternateChance() > 0 && line.sample.harvest() != 0 && line.sample.byproduct() != 0))) {
            resetWork(line);
            if (recipe.resumeOnly() || match.recipe().historical()) {
                return 0;
            }
        }
        line.duration = stats.processingTicks(MekanismUtils.getTicks(this, recipe.ticks()));
        if (!rounds.permits(this, stats, match.recipe().holder().id(), recipe.ticks(), line.duration, line.progress)) {
            return 0;
        }
        int enrichmentEnergy = line.progress > 0 ? line.enrichmentEnergyMultiplier : stats.enrichmentEnergyMultiplier();
        long cost = stats.processingEnergyPerTick(this, recipe.ticks(),
                MekanismUtils.getEnergyPerTick(this, catalyst.energyPerTick(recipe.energyPerTick())), enrichmentEnergy);
        int catalystEnergy = line.progress > 0 ? line.catalystEnergyMultiplier
                : match.catalyst() == null ? OrganicCatalystRecipe.UNIT : stats.catalystEnergyMultiplier();
        cost = MachineUpgrades.Stats.catalystEnergyPerTick(cost, catalystEnergy);
        rounds.wants(this, cost);
        Counts outputs = line.sample == null ? maximum : line.sample;
        int experience = line.progress + 1 >= line.duration ? recipe.experienceHundredths() : 0;
        int consumedSeeds = recipe.seed().count() - (line.recoveringSeed ? 1 : 0);
        if (!enabled || energy.extract(cost, Action.SIMULATE, AutomationType.INTERNAL) != cost
                || !output(line, recipe, outputs, consumedSeeds, Action.SIMULATE, stats.byproductOverflow())) {
            return 0;
        }

        energy.extract(cost, Action.EXECUTE, AutomationType.INTERNAL);
        if (line.progress == 0) {
            line.activeRecipe = match.recipe().holder().id();
            line.signature = match.recipe().signature();
            line.catalystSignature = match.catalystSignature();
            line.catalystEnergyMultiplier = catalystEnergy;
            line.enrichmentEnergyMultiplier = enrichmentEnergy;
            if (sampled) {
                var random = level.getRandom();
                line.sample = recipe.sample(weights, random);
                int useChance = match.catalyst() == null ? recipe.nutrient().isPresent() ? OrganicCatalystRecipe.UNIT : 0
                        : stats.catalystUseChance(catalyst.useChance());
                line.consumeNutrient = useChance == OrganicCatalystRecipe.UNIT
                        || useChance > 0 && random.nextInt(OrganicCatalystRecipe.UNIT) < useChance;
                outputs = line.sample;
            }
        }
        if (++line.progress >= line.duration) {
            if (consumedSeeds > 0) {
                line.seed.shrinkStack(consumedSeeds, Action.EXECUTE);
            }
            if (line.sample == null || line.consumeNutrient) {
                int dose = recipe.nutrient().map(SizedIngredient::count).orElse(match.catalyst() == null ? 0 : 1);
                if (dose > 0) {
                    line.nutrient.shrinkStack(dose, Action.EXECUTE);
                }
            }
            line.liquid.extract(recipe.liquid().amount(), Action.EXECUTE, AutomationType.INTERNAL);
            output(line, recipe, outputs, 0, Action.EXECUTE, stats.byproductOverflow());
            storeExperienceHundredths(experience);
            line.clearWork();
        }
        markForSave();
        return cost;
    }

    /** consumedSeeds are the ones still in the slot that this harvest will use up. */
    private boolean output(Line line, OrganicInfusingRecipe recipe, Counts counts, int consumedSeeds, Action action, boolean overflow) {
        int harvest = counts.harvest();
        int seeds = counts.seedReturn();
        if (recycling) {
            // Carrots and potatoes are their own seed and have no separate seed return.
            if (recipe.seedReturn().isEmpty()) {
                harvest -= replant(line, recipe, line.harvest, recipe.harvest(), harvest, consumedSeeds, action);
            } else {
                seeds -= replant(line, recipe, returnedSeeds, recipe.seedReturn(), seeds, consumedSeeds, action);
            }
        }
        return output(line.harvest, recipe.harvest(), harvest, action)
                && output(returnedSeeds, recipe.seedReturn(), seeds, action)
                && (overflow && !action.execute() || output(byproducts, recipe.byproduct(), counts.byproduct(), action));
    }

    /** Puts seeds back in their own lane: first up to the reserve, then what the output slot has no room for. */
    private static int replant(Line line, OrganicInfusingRecipe recipe, OutputInventorySlot output, ItemStack product, int count,
                               int consumedSeeds, Action action) {
        if (count == 0 || !recipe.seed().ingredient().test(product)) {
            return 0;
        }
        int reserve = Math.min(line.seed.getLimit(product), Math.max(SEED_RESERVE, recipe.seed().count()));
        int kept = Math.clamp(reserve - (line.seed.getCount() - consumedSeeds), 0, count);
        kept += output.insertItem(product.copyWithCount(count - kept), Action.SIMULATE, AutomationType.INTERNAL).getCount();
        var seeds = product.copyWithCount(kept);
        if (!ProcessingReturn.fits(line.seed, consumedSeeds, seeds)) {
            return 0;
        }
        if (action.execute()) {
            ProcessingReturn.insert(line.seed, seeds);
        }
        return kept;
    }

    private static boolean output(OutputInventorySlot slot, ItemStack stack, int count, Action action) {
        return count == 0 || slot.insertItem(stack.copyWithCount(count), action, AutomationType.INTERNAL).isEmpty();
    }

    private static Match findMatch(Line line, OrganicInfusingRecipe.Input input,
                                   List<MachineRecipeIndex.Entry<OrganicInfusingRecipe>> indexed,
                                   MachineRecipeIndex.Entry<OrganicCatalystRecipe> catalyst) {
        Match direct = null;
        Match substitute = null;
        Match optional = null;
        for (var entry : indexed) {
            if (line.progress > 0 && entry.holder().id().equals(line.activeRecipe)) {
                var paid = entry.paid(line.signature);
                if (paid != null) {
                    var paidCatalyst = paid.holder().value().nutrient().isEmpty() && line.catalystSignature.isEmpty() ? null : catalyst;
                    var resumed = matchInputs(paid, input, paidCatalyst);
                    if (resumed != null && resumed.catalystSignature().equals(line.catalystSignature)) {
                        return resumed;
                    }
                }
            }
            var recipe = entry.holder().value();
            if (recipe.resumeOnly()) {
                continue;
            }
            var match = matchInputs(entry, input, catalyst);
            if (match == null) {
                continue;
            }
            var nutrient = recipe.nutrient().orElse(null);
            if (nutrient == null) {
                if (optional == null) {
                    optional = match;
                }
            } else if (nutrient.test(input.nutrient())) {
                if (direct == null) {
                    direct = match;
                }
            } else if (substitute == null) {
                substitute = match;
            }
        }
        return direct != null ? direct : substitute != null ? substitute : optional;
    }

    private static Match matchInputs(MachineRecipeIndex.Entry<OrganicInfusingRecipe> entry, OrganicInfusingRecipe.Input input,
                                    MachineRecipeIndex.Entry<OrganicCatalystRecipe> catalyst) {
        var recipe = entry.holder().value();
        if (!recipe.seed().test(input.seed()) || !recipe.liquid().test(input.liquid())) {
            return null;
        }
        var nutrient = recipe.nutrient().orElse(null);
        if (nutrient == null) {
            return new Match(entry, catalyst);
        }
        boolean explicit = nutrient.test(input.nutrient());
        if (input.nutrient().getCount() < nutrient.count() || !explicit && !substitutes(catalyst, nutrient)) {
            return null;
        }
        return new Match(entry, explicit && recipe.cultivation().isEmpty() ? null : catalyst);
    }

    private MachineRecipeIndex.Entry<OrganicCatalystRecipe> findCatalyst(ServerLevel level, ItemStack stack) {
        if (!stack.isEmpty()) {
            for (var entry : catalysts.entries(level)) {
                if (entry.holder().value().ingredient().test(stack)) {
                    return entry;
                }
            }
        }
        return null;
    }

    private static boolean substitutes(MachineRecipeIndex.Entry<OrganicCatalystRecipe> catalyst, SizedIngredient required) {
        return catalyst != null && catalyst.holder().value().canSubstituteFor(required.ingredient());
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, Direction side, Action action) {
        if (lines.size() > 1 && slot >= 0 && slot < 2 * lines.size() && groupedFace(side)
                && getLevel() instanceof ServerLevel level && !stack.isEmpty()) {
            var line = lines.get(slot / 2);
            boolean seed = slot % 2 == 0;
            var input = seed ? line.seed : line.nutrient;
            if (getInventorySlot(slot, side) != input || !input.hasSpaceFor(stack)
                    || !input.isItemValidForInsertion(stack, AutomationType.EXTERNAL)) return stack;
            int rank = intakePriority(level, line, stack, seed);
            if (rank < 0) return stack;
            for (var other : lines) {
                if (other != line && (seed ? other.seed : other.nutrient).hasSpaceFor(stack)
                        && intakePriority(level, other, stack, seed) > rank) return stack;
            }
        }
        return super.insertItem(slot, stack, side, action);
    }

    private int intakePriority(ServerLevel level, Line line, ItemStack stack, boolean isSeed) {
        if (line.sealed()) return -1;
        var seed = isSeed ? stack : line.seed.getStack();
        var nutrient = isSeed ? line.nutrient.getStack() : stack;
        // Fertilizer follows the seed, seeds follow existing fertilizer, and both prefer a primed water tank.
        int rank = (isSeed ? !nutrient.isEmpty() : !seed.isEmpty()) ? 2 : 0;
        if (!line.liquid.isEmpty()) rank++;
        if (seed.isEmpty() || rank == 0) return rank;
        var catalyst = findCatalyst(level, nutrient);
        for (var entry : OrganicRecipeLookup.get(level).candidates(seed)) {
            var recipe = entry.holder().value();
            if (recipe.resumeOnly() || !recipe.seed().ingredient().test(seed)
                    || !line.liquid.isEmpty() && !recipe.liquid().ingredient().test(line.liquid.getFluid())) continue;
            if (nutrient.isEmpty() || recipe.nutrient().map(n -> n.ingredient().test(nutrient)
                    || substitutes(catalyst, n)).orElse(catalyst != null)) return rank;
        }
        return -1;
    }

    private boolean acceptsItem(ItemStack stack, boolean seed) {
        if (!(getLevel() instanceof ServerLevel level)) {
            return true;
        }
        var catalyst = seed ? null : findCatalyst(level, stack);
        var lookup = OrganicRecipeLookup.get(level);
        return (seed ? lookup.candidates(stack) : lookup.all()).stream().anyMatch(entry -> {
            OrganicInfusingRecipe recipe = entry.holder().value();
            if (seed && recipe.resumeOnly()) return false;
            return seed ? recipe.seed().ingredient().test(stack)
                    : recipe.nutrient().map(item -> item.ingredient().test(stack) || substitutes(catalyst, item)).orElse(catalyst != null);
        });
    }

    private boolean acceptsLiquid(FluidStack stack) {
        return !(getLevel() instanceof ServerLevel level) || OrganicRecipeLookup.get(level).all().stream()
                .anyMatch(entry -> entry.holder().value().liquid().ingredient().test(stack));
    }

    private void resetWork(Line line) {
        if (line.progress > 0) {
            line.clearWork();
            markForSave();
        }
    }

    @Override
    public FluidStack insertFluid(FluidStack stack, Direction side, Action action) {
        if (lineCount() == 1) {
            return !lines.getFirst().sealed() && getFluidTanks(side).contains(liquid())
                    ? liquid().insert(stack, action, AutomationType.handler(side)) : stack;
        }
        if (stack.isEmpty() || !(getLevel() instanceof ServerLevel level)) {
            return stack;
        }
        var lookup = OrganicRecipeLookup.get(level);
        int fallback = lookup.all().stream().map(entry -> entry.holder().value())
                .filter(recipe -> !recipe.resumeOnly() && recipe.liquid().ingredient().test(stack))
                .mapToInt(recipe -> recipe.liquid().amount()).findFirst().orElse(0);
        if (fallback == 0) {
            return stack;
        }
        var exposed = getFluidTanks(side);
        var targets = lines.stream().filter(line -> !line.sealed() && exposed.contains(line.liquid))
                .sorted(Comparator.comparing((Line line) -> line.seed.isEmpty()).thenComparing(line -> line.nutrient.isEmpty())
                      .thenComparingInt(line -> line.liquid.getFluidAmount()))
                .map(line -> new BatchFluidIntake.Target(line.liquid, intakeBatch(line, lookup, stack, fallback,
                        findCatalyst(level, line.nutrient.getStack())))).toList();
        return BatchFluidIntake.insert(stack, targets, action, AutomationType.handler(side));
    }

    private static int intakeBatch(Line line, OrganicRecipeLookup lookup, FluidStack fluid, int fallback,
            MachineRecipeIndex.Entry<OrganicCatalystRecipe> catalyst) {
        int substitute = 0;
        int optional = 0;
        for (var entry : lookup.candidates(line.seed.getStack())) {
            var recipe = entry.holder().value();
            if (recipe.resumeOnly() || !recipe.liquid().ingredient().test(fluid) || !recipe.seed().ingredient().test(line.seed.getStack())) {
                continue;
            }
            var nutrient = recipe.nutrient().orElse(null);
            if (nutrient == null) {
                if (optional == 0) {
                    optional = recipe.liquid().amount();
                }
            } else if (nutrient.ingredient().test(line.nutrient.getStack())) {
                return recipe.liquid().amount();
            } else if (substitute == 0 && substitutes(catalyst, nutrient)) {
                substitute = recipe.liquid().amount();
            }
        }
        return substitute != 0 ? substitute : optional != 0 ? optional : fallback;
    }

    public AugmentableMachineEnergy<OrganicInfuserTile> energy() {
        return energy;
    }

    public IExtendedFluidTank liquid() {
        return liquid(0);
    }

    public IExtendedFluidTank liquid(int line) {
        return lines.get(line).liquid;
    }

    public int lineCount() {
        return lines.size();
    }

    public boolean isSeedReturnSlot(IInventorySlot slot) {
        return returnedSeeds == slot;
    }

    public boolean isByproductSlot(IInventorySlot slot) {
        return byproducts == slot;
    }

    public long energyUsed() {
        return energyUsed;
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
        var state = lines.get(line);
        return state.duration == 0 ? 0 : Math.min(1, (double) state.progress / state.duration);
    }

    public boolean recoveringSeed() {
        return recoveringSeed(0);
    }

    public boolean recoveringSeed(int line) {
        return lines.get(line).recoveringSeed;
    }

    public boolean isRecycling() {
        return recycling;
    }

    public void setRecycling(boolean enabled) {
        if (recycling != enabled) {
            recycling = enabled;
            markForSave();
        }
    }

    @Override
    public CompoundTag getConfigurationData(HolderLookup.Provider registries, Player player) {
        var data = super.getConfigurationData(registries, player);
        data.putBoolean(RECYCLING, recycling);
        return data;
    }

    @Override
    public void setConfigurationData(HolderLookup.Provider registries, Player player, CompoundTag data) {
        super.setConfigurationData(registries, player, data);
        if (data.contains(RECYCLING, Tag.TAG_BYTE)) {
            setRecycling(data.getBoolean(RECYCLING));
        }
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder);
        if (recycling) {
            builder.set(OrganicInfuserBlocks.SEED_RECYCLING.get(), true);
        }
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        recycling = input.getOrDefault(OrganicInfuserBlocks.SEED_RECYCLING.get(), false);
    }

    @Override
    public void addContainerTrackers(MekanismContainer menu) {
        super.addContainerTrackers(menu);
        menu.track(SyncableBoolean.create(this::isRecycling, value -> recycling = value));
        menu.track(SyncableLong.create(this::energyUsed, value -> energyUsed = value));
        for (Line line : lines) {
            menu.track(SyncableInt.create(() -> line.progress, value -> line.progress = value));
            menu.track(SyncableInt.create(() -> line.duration, value -> line.duration = value));
            menu.track(SyncableBoolean.create(() -> line.recoveringSeed, value -> line.recoveringSeed = value));
        }
    }

    @Override
    public void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (recycling) {
            tag.putBoolean(RECYCLING, true);
        }
        if (lineCount() == 1) {
            var work = lines.getFirst().saveWork();
            if (!work.isEmpty()) {
                tag.put(WORK, work);
            }
        } else {
            ListTag stored = new ListTag();
            lines.forEach(line -> stored.add(line.saveWork()));
            tag.put(FACTORY_WORK, stored);
        }
    }

    @Override
    public void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        recycling = tag.getBoolean(RECYCLING);
        ListTag stored = tag.getList(FACTORY_WORK, Tag.TAG_COMPOUND);
        for (int i = 0; i < lineCount(); i++) {
            var work = i < stored.size() ? stored.getCompound(i) : i == 0 ? tag.getCompound(WORK) : new CompoundTag();
            lines.get(i).loadWork(work);
        }
    }

    @Override
    public IUpgradeData getUpgradeData(HolderLookup.Provider registries) {
        return new UpgradeData(saveWithoutMetadata(registries), upgradeTailStart());
    }

    @Override
    public void parseUpgradeData(HolderLookup.Provider registries, IUpgradeData data) {
        if (data instanceof UpgradeData snapshot) {
            var state = snapshot.state().copy();
            int target = upgradeTailStart();
            for (Tag entry : state.getList(SerializationConstants.ITEMS, Tag.TAG_COMPOUND)) {
                var slot = (CompoundTag) entry;
                int index = slot.getByte(SerializationConstants.SLOT) - snapshot.extraSlotIndex();
                if (index == 0 || index == 1) {
                    slot.putByte(SerializationConstants.SLOT, (byte) (target + index));
                }
            }
            loadWithComponents(state, registries);
        } else {
            super.parseUpgradeData(registries, data);
        }
    }

    @Override
    public int upgradeTailStart() {
        return getInventorySlots(null).size() - 2;
    }

    private record UpgradeData(CompoundTag state, int extraSlotIndex) implements IUpgradeData {
    }

    private record Match(MachineRecipeIndex.Entry<OrganicInfusingRecipe> recipe,
                         MachineRecipeIndex.Entry<OrganicCatalystRecipe> catalyst) {
        private String catalystSignature() {
            return catalyst == null ? "" : catalyst.holder().id() + ":" + catalyst.signature();
        }
    }

    private static final class Line {
        private final IExtendedFluidTank liquid;
        private SealableInputSlot seed;
        private SealableInputSlot nutrient;
        private OutputInventorySlot harvest;
        private ResourceLocation activeRecipe;
        private String signature = "";
        private String catalystSignature = "";
        private Counts sample;
        private boolean consumeNutrient;
        private int catalystEnergyMultiplier = OrganicCatalystRecipe.UNIT;
        private int enrichmentEnergyMultiplier = MachineUpgrades.MAX_CHANCE;
        private int progress;
        private int duration;
        private boolean recoveringSeed;

        private Line(IExtendedFluidTank liquid) {
            this.liquid = liquid;
        }

        private boolean sealed() {
            return seed.sealed() || nutrient.sealed();
        }

        private void clearWork() {
            progress = 0;
            activeRecipe = null;
            signature = "";
            catalystSignature = "";
            sample = null;
            consumeNutrient = false;
            catalystEnergyMultiplier = OrganicCatalystRecipe.UNIT;
            enrichmentEnergyMultiplier = MachineUpgrades.MAX_CHANCE;
        }

        private CompoundTag saveWork() {
            CompoundTag tag = new CompoundTag();
            if (progress > 0 && activeRecipe != null) {
                tag.putInt("ticks", progress);
                tag.putString("recipe", activeRecipe.toString());
                tag.putString("signature", signature);
                if (enrichmentEnergyMultiplier != MachineUpgrades.MAX_CHANCE) {
                    tag.putInt("enrichment_energy", enrichmentEnergyMultiplier);
                }
                if (sample != null) {
                    var sampled = new CompoundTag();
                    sampled.putInt("harvest", sample.harvest());
                    sampled.putInt("seed_return", sample.seedReturn());
                    sampled.putInt("byproduct", sample.byproduct());
                    sampled.putBoolean("consume_nutrient", consumeNutrient);
                    if (catalystEnergyMultiplier != OrganicCatalystRecipe.UNIT) {
                        sampled.putInt("catalyst_energy_multiplier", catalystEnergyMultiplier);
                    }
                    tag.put("sample", sampled);
                    tag.putString("catalyst", catalystSignature);
                }
            }
            return tag;
        }

        private void loadWork(CompoundTag tag) {
            activeRecipe = ResourceLocation.tryParse(tag.getString("recipe"));
            signature = tag.getString("signature");
            progress = activeRecipe == null || signature.isEmpty() ? 0 : Math.clamp(tag.getInt("ticks"), 0, 72_000);
            catalystSignature = tag.getString("catalyst");
            sample = null;
            consumeNutrient = false;
            catalystEnergyMultiplier = OrganicCatalystRecipe.UNIT;
            enrichmentEnergyMultiplier = Math.clamp(tag.getInt("enrichment_energy"), MachineUpgrades.MAX_CHANCE,
                    MachineUpgrades.MAX_ENRICHMENT_ENERGY_MULTIPLIER);
            if (progress > 0 && tag.contains("sample", Tag.TAG_COMPOUND)) {
                var stored = tag.getCompound("sample");
                sample = new Counts(stored.getInt("harvest"), stored.getInt("seed_return"), stored.getInt("byproduct"));
                consumeNutrient = stored.getBoolean("consume_nutrient");
                if (!catalystSignature.isEmpty()) {
                    catalystEnergyMultiplier = Math.clamp(stored.getInt("catalyst_energy_multiplier"),
                            OrganicCatalystRecipe.UNIT, 4 * OrganicCatalystRecipe.UNIT);
                }
            }
            duration = 0;
            recoveringSeed = false;
        }
    }
}
