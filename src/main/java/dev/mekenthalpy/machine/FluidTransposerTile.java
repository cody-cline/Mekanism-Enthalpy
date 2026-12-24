package dev.mekenthalpy.machine;

import dev.mekenthalpy.integration.mekanism.AugmentableMachineEnergy;
import dev.mekenthalpy.integration.mekanism.AugmentableFluidTank;
import dev.mekenthalpy.recipe.ContainerTransposingRecipes;
import dev.mekenthalpy.recipe.FluidTransposingRecipe;
import dev.mekenthalpy.recipe.MachineRecipeIndex;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.IContentsListener;
import mekanism.api.RelativeSide;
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
import mekanism.common.tile.component.config.slot.FluidSlotInfo;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;

public final class FluidTransposerTile extends ExperienceProducerTile
        implements MachineUpgrades.MeteredInfusionHost, MachineUpgrades.CyclicalProcessingHost {
    public static final int INFUSION = 1;
    public static final int EXTRACTION = 2;
    private static final String WORK = "mekenthalpy_fluid_transposing_work";
    private static final String FACTORY_WORK = "mekenthalpy_fluid_transposing_lines";
    private static final MachineRecipeIndex<SingleRecipeInput, FluidTransposingRecipe> RECIPES =
            new MachineRecipeIndex<>(ContainerTransposingRecipes::available, FluidTransposingRecipe.PROCESSING_SIGNATURE);

    private static final ProcessingReturn.Routes<FluidTransposingRecipe> ROUTES = new ProcessingReturn.Routes<>(
            (first, next) -> first != next && next.input().ingredient().test(first.result())
                    && first.result().getCount() <= next.maximumInputCount());

    @Override
    public boolean hasCycleRoute(ServerLevel level) {
        return ROUTES.available(RECIPES.entries(level));
    }

    private AugmentableMachineEnergy<FluidTransposerTile> energy;
    // Mekanism initializes the tank holder before the item holder during construction.
    private List<Line> lines;
    private EnergyInventorySlot chargeSlot;
    private int firstLine;
    private long energyUsed;

    public FluidTransposerTile(BlockPos pos, BlockState state) {
        super(state.getBlockHolder(), pos, state);
        ConfigInfo items = configComponent.getConfig(TransmissionType.ITEM);
        items.addSlotInfo(DataType.INPUT, new InventorySlotInfo(true, false, lines.stream().<IInventorySlot>map(line -> line.inputItem).toList()));
        items.addSlotInfo(DataType.OUTPUT, new InventorySlotInfo(false, true, lines.stream().<IInventorySlot>map(line -> line.outputItem).toList()));
        items.addSlotInfo(DataType.ENERGY, new InventorySlotInfo(true, true, chargeSlot));
        MachinePortRoles.items(items);
        items.setDataType(DataType.INPUT, RelativeSide.LEFT);
        items.setDataType(DataType.OUTPUT, RelativeSide.FRONT);
        items.setDataType(DataType.ENERGY, RelativeSide.BOTTOM);

        ConfigInfo fluid = configComponent.getConfig(TransmissionType.FLUID);
        fluid.addSlotInfo(DataType.INPUT, new FluidSlotInfo(true, false, lines.stream().map(line -> line.inputTank).toList()));
        fluid.addSlotInfo(DataType.OUTPUT, new FluidSlotInfo(false, true, lines.stream().map(line -> line.outputTank).toList()));
        MachinePortRoles.fluids(fluid);
        fluid.setDataType(DataType.INPUT, RelativeSide.BACK);
        fluid.setDataType(DataType.OUTPUT, RelativeSide.RIGHT);

        setupEnergyInput(energy);
        ejectorComponent = new TileComponentEjector(this);
        ejectorComponent.setOutputData(configComponent, TransmissionType.ITEM, TransmissionType.FLUID);
    }

    @Override
    protected IFluidTankHolder getInitialFluidTanks(IContentsListener listener) {
        var holder = FluidTankHelper.forSideWithConfig(this);
        int count = factoryLines(((FluidTransposerBlocks.TransposerBlock) getBlockHolder().value()).variant().lines());
        var allocated = new ArrayList<Line>(count);
        for (int i = 0; i < count; i++) {
            allocated.add(new Line(holder.addTank(AugmentableFluidTank.input(this, FluidTransposingRecipe.TANK_CAPACITY, this::acceptsFluid, listener)),
                    holder.addTank(AugmentableFluidTank.output(this, FluidTransposingRecipe.TANK_CAPACITY, listener))));
        }
        lines = List.copyOf(allocated);
        return holder.build();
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
        boolean factory = lineCount() > 1;
        var layout = FactoryGridLayout.FLUID_TRANSPOSING;
        chargeSlot = EnergyInventorySlot.fillOrConvert(energy, this::getLevel, listener,
                factory ? FactoryGridLayout.FLUID_POWER_X : SingleMachineLayout.CENTER_X,
                factory ? FactoryGridLayout.FLUID_POWER_Y : SingleMachineLayout.BOTTOM_Y);
        for (int i = 0; i < lineCount(); i++) {
            Line line = lines.get(i);
            int x = layout.laneX(i, lineCount());
            line.inputItem = new SealableInputSlot(this::acceptsItem, listener, factory ? x : SingleMachineLayout.INPUT_X,
                    factory ? FactoryGridLayout.FLUID_INPUT_Y : SingleMachineLayout.MIDDLE_Y);
            line.outputItem = OutputInventorySlot.at(listener, factory ? x : SingleMachineLayout.OUTPUT_X,
                    factory ? layout.outputY() : SingleMachineLayout.MIDDLE_Y);
            holder.addSlot(line.inputItem);
            holder.addSlot(line.outputItem);
            if (i == 0) {
                // Preserve the single-machine charge slot at index 2.
                holder.addSlot(chargeSlot);
            }
        }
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
        var indexed = RECIPES.entries((ServerLevel) getLevel());
        if (isSorting()) {
            var idle = lines.stream().filter(line -> line.progress == 0 && !line.inputItem.sealed()).toList();
            FactoryInputSorting.commonFluid(idle.stream().map(line -> line.inputTank.getFluid()).toList()).ifPresent(fluid ->
                    FactoryInputSorting.single(idle.stream().map(line -> line.inputItem).toList(),
                            stack -> indexed.stream().map(entry -> entry.holder().value())
                                    .filter(recipe -> recipe.input().ingredient().test(stack)
                                            && (fluid.isEmpty() || recipe.fluidInput().isEmpty() || recipe.acceptsInputFluid(fluid)))
                                    .mapToInt(recipe -> recipe.input().count()).min().orElse(0)));
        }
        var stats = MachineUpgrades.stats(this);
        boolean enabled = canFunction();
        for (int i = 0; i < lineCount(); i++) {
            int index = (firstLine + i) % lineCount();
            var line = lines.get(index);
            var laneStats = stats.forLane(this, index);
            energyUsed += ProcessingRounds.process(rounds -> process(line, indexed, laneStats, enabled, rounds));
        }
        firstLine = (firstLine + 1) % lineCount();
    }

    private long process(Line line, List<MachineRecipeIndex.Entry<FluidTransposingRecipe>> indexed, MachineUpgrades.Stats stats,
                         boolean enabled, ProcessingRounds rounds) {
        var match = findMatch(line, indexed, stats);
        if (match == null) {
            resetWork(line);
            line.duration = line.mode = line.fluidAmount = 0;
            line.metered = false;
            return 0;
        }
        var recipe = match.holder().value();
        var inputFluid = line.inputTank.getFluid();
        String processingSignature = match.signature();
        if (recipe.copyPotionContents() && !inputFluid.isEmpty()) {
            processingSignature += inputFluid.copyWithAmount(1).save(getLevel().registryAccess());
        }
        if (line.progress > 0 && (!match.holder().id().equals(line.activeRecipe) || !processingSignature.equals(line.signature))) {
            resetWork(line);
        }

        var extracted = recipe.fluidOutput().orElse(FluidStack.EMPTY);
        int consumedFluid = fluidCost(recipe, stats);
        line.mode = consumedFluid > 0 ? INFUSION : EXTRACTION;
        line.fluidAmount = consumedFluid > 0 ? consumedFluid : extracted.getAmount();
        line.metered = recipe.fluidInput().filter(ingredient -> consumedFluid < ingredient.amount()).isPresent();
        line.duration = stats.processingTicks(MekanismUtils.getTicks(this, recipe.ticks()));
        if (!rounds.permits(this, stats, match.holder().id(), recipe.ticks(), line.duration, line.progress)) {
            return 0;
        }
        long cost = stats.processingEnergyPerTick(this, recipe.ticks(), MekanismUtils.getEnergyPerTick(this, recipe.energyPerTick()));
        rounds.wants(this, cost);
        int earned = line.progress + 1 >= line.duration ? recipe.experienceHundredths() : 0;
        var result = recipe.resolveResult(inputFluid);
        boolean cycle = stats.cyclicalProcessing() && ProcessingReturn.fits(line.inputItem, recipe.input().count(), result)
                && hasFollowUp(indexed, recipe, result, line, consumedFluid);
        if (!enabled || !recipe.input().test(line.inputItem.recipeStack()) || line.inputTank.getFluidAmount() < consumedFluid
                || energy.extract(cost, Action.SIMULATE, AutomationType.INTERNAL) != cost
                || !cycle && !line.outputItem.insertItem(result, Action.SIMULATE, AutomationType.INTERNAL).isEmpty()
                || !line.outputTank.insert(extracted, Action.SIMULATE, AutomationType.INTERNAL).isEmpty()) {
            return 0;
        }

        energy.extract(cost, Action.EXECUTE, AutomationType.INTERNAL);
        line.activeRecipe = match.holder().id();
        line.signature = processingSignature;
        if (++line.progress >= line.duration) {
            line.inputItem.shrinkStack(recipe.input().count(), Action.EXECUTE);
            if (consumedFluid > 0) {
                line.inputTank.extract(consumedFluid, Action.EXECUTE, AutomationType.INTERNAL);
            } else {
                line.outputTank.insert(extracted, Action.EXECUTE, AutomationType.INTERNAL);
            }
            if (cycle) {
                ProcessingReturn.insert(line.inputItem, result);
            } else {
                line.outputItem.insertItem(result, Action.EXECUTE, AutomationType.INTERNAL);
            }
            storeExperienceHundredths(earned);
            line.clearWork();
        }
        markForSave();
        return cost;
    }

    private static boolean hasFollowUp(List<MachineRecipeIndex.Entry<FluidTransposingRecipe>> indexed,
                                       FluidTransposingRecipe recipe, ItemStack product, Line line, int fluidConsumed) {
        int count = line.inputItem.getStack().getCount() - recipe.input().count() + product.getCount();
        var fluid = line.inputTank.getFluid();
        for (var entry : indexed) {
            var candidate = entry.holder().value();
            if (candidate != recipe && candidate.input().ingredient().test(product) && count <= candidate.maximumInputCount()
                    && (candidate.fluidInput().isEmpty() || fluid.getAmount() <= fluidConsumed || candidate.acceptsInputFluid(fluid))) {
                return true;
            }
        }
        return false;
    }

    private static MachineRecipeIndex.Entry<FluidTransposingRecipe> findMatch(Line line, List<MachineRecipeIndex.Entry<FluidTransposingRecipe>> indexed,
                                                                             MachineUpgrades.Stats stats) {
        ItemStack input = line.inputItem.recipeStack();
        if (input.isEmpty()) {
            return null;
        }
        FluidStack fluid = line.inputTank.getFluid();
        MachineRecipeIndex.Entry<FluidTransposingRecipe> first = null;
        MachineRecipeIndex.Entry<FluidTransposingRecipe> ready = null;
        for (var entry : indexed) {
            var recipe = entry.holder().value();
            if (!recipe.input().ingredient().test(input)
                    || !fluid.isEmpty() && recipe.fluidInput().isPresent() && !recipe.acceptsInputFluid(fluid)) {
                continue;
            }
            if (entry.holder().id().equals(line.activeRecipe)) {
                return entry;
            }
            if (input.getCount() > recipe.maximumInputCount()) {
                continue;
            }
            if (first == null) {
                first = entry;
            }
            if (ready == null && recipe.input().test(input) && fluid.getAmount() >= fluidCost(recipe, stats)) {
                ready = entry;
            }
        }
        return ready == null ? first : ready;
    }

    private static int fluidCost(FluidTransposingRecipe recipe, MachineUpgrades.Stats stats) {
        return recipe.fluidInput().map(ingredient -> recipe.meteringFloor()
                .map(floor -> stats.fluidInput(ingredient.amount(), floor)).orElse(ingredient.amount())).orElse(0);
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, Direction side, Action action) {
        if (lines.size() > 1 && slot >= 0 && slot < lines.size() && groupedFace(side)
                && getLevel() instanceof ServerLevel level && !stack.isEmpty()) {
            var line = lines.get(slot);
            if (getInventorySlot(slot, side) != line.inputItem || !line.inputItem.hasSpaceFor(stack)) return stack;
            var recipes = RECIPES.entries(level);
            int rank = intakePriority(line, stack, recipes);
            if (rank < 0) return stack;
            if (rank == 0) {
                for (var other : lines) {
                    if (other != line && other.inputItem.hasSpaceFor(stack)
                            && intakePriority(other, stack, recipes) > rank) return stack;
                }
            }
        }
        return super.insertItem(slot, stack, side, action);
    }

    private static int intakePriority(Line line, ItemStack stack, List<MachineRecipeIndex.Entry<FluidTransposingRecipe>> recipes) {
        if (line.inputTank.isEmpty()) return 0;
        int rank = -1;
        for (var entry : recipes) {
            var recipe = entry.holder().value();
            if (!recipe.input().ingredient().test(stack)) continue;
            if (recipe.fluidInput().isEmpty()) rank = 0;
            else if (recipe.acceptsInputFluid(line.inputTank.getFluid())) return 1;
        }
        return rank;
    }

    private boolean acceptsItem(ItemStack stack) {
        return !(getLevel() instanceof ServerLevel level) || RECIPES.entries(level).stream()
                .anyMatch(entry -> entry.holder().value().input().ingredient().test(stack));
    }

    private boolean acceptsFluid(FluidStack stack) {
        return !(getLevel() instanceof ServerLevel level) || RECIPES.entries(level).stream()
                .anyMatch(entry -> entry.holder().value().acceptsInputFluid(stack));
    }

    @Override
    public FluidStack insertFluid(FluidStack stack, Direction side, Action action) {
        if (lineCount() == 1) {
            return !lines.getFirst().inputItem.sealed() && getFluidTanks(side).contains(inputTank())
                    ? inputTank().insert(stack, action, AutomationType.handler(side)) : stack;
        }
        if (stack.isEmpty() || !(getLevel() instanceof ServerLevel level)) {
            return stack;
        }
        var matching = RECIPES.entries(level).stream().map(entry -> entry.holder().value())
                .filter(recipe -> recipe.acceptsInputFluid(stack)).toList();
        if (matching.isEmpty()) {
            return stack;
        }
        var exposed = getFluidTanks(side);
        var stats = MachineUpgrades.stats(this);
        var targets = lines.stream().filter(line -> !line.inputItem.sealed() && exposed.contains(line.inputTank))
                .sorted(Comparator.comparing((Line line) -> line.inputItem.isEmpty()).thenComparingInt(line -> line.inputTank.getFluidAmount()))
                .<BatchFluidIntake.Target>mapMulti((line, target) -> {
                    ItemStack item = line.inputItem.getStack();
                    for (var recipe : matching) {
                        if (item.isEmpty() || recipe.input().ingredient().test(item)) {
                            target.accept(new BatchFluidIntake.Target(line.inputTank, fluidCost(recipe, stats)));
                            break;
                        }
                    }
                }).toList();
        return BatchFluidIntake.insert(stack, targets, action, AutomationType.handler(side));
    }

    private void resetWork(Line line) {
        if (line.progress > 0) {
            line.clearWork();
            markForSave();
        }
    }

    public IExtendedFluidTank inputTank() {
        return inputTank(0);
    }

    public IExtendedFluidTank outputTank() {
        return outputTank(0);
    }

    public IExtendedFluidTank inputTank(int line) {
        return lines.get(line).inputTank;
    }

    public IExtendedFluidTank outputTank(int line) {
        return lines.get(line).outputTank;
    }

    public int lineCount() {
        return lines.size();
    }

    public AugmentableMachineEnergy<FluidTransposerTile> energy() {
        return energy;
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
        Line state = lines.get(line);
        return state.duration == 0 ? 0 : Math.min(1, (double) state.progress / state.duration);
    }

    public int mode() {
        return mode(0);
    }

    public int mode(int line) {
        return lines.get(line).mode;
    }

    public int fluidAmount() {
        return lines.getFirst().fluidAmount;
    }

    public boolean metered() {
        return metered(0);
    }

    public boolean metered(int line) {
        return lines.get(line).metered;
    }

    @Override
    public void addContainerTrackers(MekanismContainer menu) {
        super.addContainerTrackers(menu);
        menu.track(SyncableLong.create(this::energyUsed, value -> energyUsed = value));
        for (Line line : lines) {
            menu.track(SyncableInt.create(() -> line.progress, value -> line.progress = value));
            menu.track(SyncableInt.create(() -> line.duration, value -> line.duration = value));
            menu.track(SyncableInt.create(() -> line.mode, value -> line.mode = value));
            menu.track(SyncableInt.create(() -> line.fluidAmount, value -> line.fluidAmount = value));
            menu.track(SyncableBoolean.create(() -> line.metered, value -> line.metered = value));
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
    }

    @Override
    public IUpgradeData getUpgradeData(HolderLookup.Provider registries) {
        return new UpgradeData(saveWithoutMetadata(registries));
    }

    @Override
    public void parseUpgradeData(HolderLookup.Provider registries, IUpgradeData data) {
        if (data instanceof UpgradeData snapshot) {
            loadWithComponents(snapshot.state(), registries);
        } else {
            super.parseUpgradeData(registries, data);
        }
    }

    private record UpgradeData(CompoundTag state) implements IUpgradeData {
    }

    private static final class Line {
        private final IExtendedFluidTank inputTank;
        private final IExtendedFluidTank outputTank;
        private SealableInputSlot inputItem;
        private OutputInventorySlot outputItem;
        private ResourceLocation activeRecipe;
        private String signature = "";
        private int progress;
        private int duration;
        private int mode;
        private int fluidAmount;
        private boolean metered;

        private Line(IExtendedFluidTank inputTank, IExtendedFluidTank outputTank) {
            this.inputTank = inputTank;
            this.outputTank = outputTank;
        }

        private void clearWork() {
            progress = 0;
            activeRecipe = null;
            signature = "";
        }

        private CompoundTag saveWork() {
            var tag = new CompoundTag();
            if (progress > 0 && activeRecipe != null) {
                tag.putInt("ticks", progress);
                tag.putString("recipe", activeRecipe.toString());
                tag.putString("signature", signature);
            }
            return tag;
        }

        private void loadWork(CompoundTag tag) {
            activeRecipe = ResourceLocation.tryParse(tag.getString("recipe"));
            signature = tag.getString("signature");
            progress = activeRecipe == null || signature.isEmpty() ? 0 : Math.clamp(tag.getInt("ticks"), 0, 72_000);
            duration = mode = fluidAmount = 0;
            metered = false;
        }
    }
}
