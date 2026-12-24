package dev.mekenthalpy.machine;

import dev.mekenthalpy.fluid.ExperienceFluid;
import dev.mekenthalpy.integration.mekanism.AugmentableMachineEnergy;
import dev.mekenthalpy.item.CreatureCapsules;
import dev.mekenthalpy.machine.AutomationBlocks.Variant;
import dev.mekenthalpy.recipe.ArcaneRecipe;
import dev.mekenthalpy.recipe.MachineRecipeIndex;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.IContentsListener;
import mekanism.api.RelativeSide;
import mekanism.api.fluid.IExtendedFluidTank;
import mekanism.api.inventory.IInventorySlot;
import mekanism.common.capabilities.fluid.BasicFluidTank;
import mekanism.common.capabilities.holder.energy.EnergyContainerHelper;
import mekanism.common.capabilities.holder.energy.IEnergyContainerHolder;
import mekanism.common.capabilities.holder.fluid.FluidTankHelper;
import mekanism.common.capabilities.holder.fluid.IFluidTankHolder;
import mekanism.common.capabilities.holder.slot.IInventorySlotHolder;
import mekanism.common.capabilities.holder.slot.InventorySlotHelper;
import mekanism.common.inventory.container.MekanismContainer;
import mekanism.common.inventory.container.slot.ContainerSlotType;
import mekanism.common.inventory.container.sync.SyncableInt;
import mekanism.common.inventory.container.sync.SyncableLong;
import mekanism.common.inventory.slot.BasicInventorySlot;
import mekanism.common.inventory.slot.OutputInventorySlot;
import mekanism.common.item.ItemCraftingFormula;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.tile.component.TileComponentEjector;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.component.config.slot.InventorySlotInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

public final class AutomationTile extends EnthalpyConfigurableTile {
    private AugmentableMachineEnergy<AutomationTile> energy;
    private IExtendedFluidTank tank;
    private List<BasicInventorySlot> inputs;
    private BasicInventorySlot extra;
    private OutputInventorySlot product, returned;
    private int cooldown, duration;
    private long energyUsed;
    private final MachineRecipeIndex<ArcaneRecipe.Input, ArcaneRecipe> recipes =
          new MachineRecipeIndex<>(ArcaneRecipe.TYPE, ArcaneRecipe.CODEC.codec());
    private final FieldActions actions = new FieldActions();

    AutomationTile(BlockPos pos, BlockState state) {
        super(state.getBlockHolder(), pos, state);
        setupEnergyInput(energy);
        var config = configComponent.getConfig(TransmissionType.ITEM);
        List<IInventorySlot> in = new ArrayList<>(inputs);
        if (extra != null) {
            if (variant() == Variant.ARCANE) in.add(extra);
            config.addSlotInfo(DataType.EXTRA, new InventorySlotInfo(true, false, extra));
            config.setDataType(DataType.EXTRA, RelativeSide.TOP);
        }
        MachinePortRoles.groupedItems(config, in, returned == null ? List.of(product) : List.of(product, returned));
        config.setDataType(DataType.INPUT, RelativeSide.LEFT);
        config.setDataType(DataType.OUTPUT, RelativeSide.RIGHT);
        config.setEjecting(true);
        if (tank != null) configComponent.setupInputConfig(TransmissionType.FLUID, tank)
              .setDataType(DataType.INPUT, RelativeSide.BACK);
        ejectorComponent = new TileComponentEjector(this);
        ejectorComponent.setOutputData(configComponent, TransmissionType.ITEM);
    }

    public Variant variant() { return ((AutomationBlocks.DeviceBlock) getBlockHolder().value()).variant; }
    public AugmentableMachineEnergy<AutomationTile> energy() { return energy; }
    public IExtendedFluidTank tank() { return tank; }
    public long energyUsed() { return energyUsed; }
    public boolean isContainerReturn(IInventorySlot slot) { return returned != null && slot == returned; }

    public double progress() { return cooldown <= 0 || duration <= 0 ? 0 : 1D - (double) cooldown / duration; }

    @Override
    protected IEnergyContainerHolder getInitialEnergyContainers(IContentsListener listener) {
        var holder = EnergyContainerHelper.forSideWithConfig(this);
        energy = new AugmentableMachineEnergy<>(this, listener);
        holder.addContainer(energy);
        return holder.build();
    }

    @Override
    protected IFluidTankHolder getInitialFluidTanks(IContentsListener listener) {
        if (!variant().tank) return super.getInitialFluidTanks(listener);
        var holder = FluidTankHelper.forSideWithConfig(this);
        tank = holder.addTank(BasicFluidTank.input(16000, stack -> variant() == Variant.ARCANE
              ? stack.is(ExperienceFluid.SOURCE.get()) : stack.getFluid().getBucket() != Items.AIR, listener));
        return holder.build();
    }

    private BasicInventorySlot input(Predicate<ItemStack> accepts, IContentsListener listener, int x, int y) {
        return BasicInventorySlot.at((stack, type) -> type != AutomationType.EXTERNAL,
              (stack, type) -> accepts.test(stack), accepts, listener, x, y);
    }

    @Override
    protected IInventorySlotHolder getInitialInventory(IContentsListener listener) {
        var holder = InventorySlotHelper.forSideWithConfig(this);
        inputs = new ArrayList<>();
        if (variant() == Variant.FABRICATOR) {
            for (int i = 0; i < 9; i++) {
                var slot = input(stack -> !(stack.getItem() instanceof ItemCraftingFormula), listener,
                      SingleMachineLayout.INPUT_X + i % 3 * SingleMachineLayout.SLOT,
                      SingleMachineLayout.TOP_Y + i / 3 * SingleMachineLayout.SLOT);
                inputs.add(slot);
                holder.addSlot(slot);
            }
            extra = input(stack -> stack.getItem() instanceof ItemCraftingFormula, listener,
                  SingleMachineLayout.FABRICATOR_FORMULA_X, SingleMachineLayout.TOP_Y);
            returned = OutputInventorySlot.at(listener, SingleMachineLayout.RIGHT_X, SingleMachineLayout.PAIR_BOTTOM_Y);
            product = OutputInventorySlot.at(listener, SingleMachineLayout.RIGHT_X, SingleMachineLayout.PAIR_TOP_Y);
        } else {
            var slot = input(this::accepts, listener, SingleMachineLayout.INPUT_X,
                  variant() == Variant.ARCANE ? SingleMachineLayout.PAIR_TOP_Y : SingleMachineLayout.MIDDLE_Y);
            inputs.add(slot);
            holder.addSlot(slot);
            if (variant() == Variant.ARCANE) {
                extra = input(this::reagent, listener, SingleMachineLayout.INPUT_X, SingleMachineLayout.PAIR_BOTTOM_Y);
            }
            product = OutputInventorySlot.at(listener, SingleMachineLayout.OUTPUT_X, SingleMachineLayout.MIDDLE_Y);
        }
        if (extra != null) {
            extra.setSlotType(ContainerSlotType.EXTRA);
            holder.addSlot(extra);
        }
        holder.addSlot(product);
        if (returned != null) holder.addSlot(returned);
        return holder.build();
    }

    private boolean accepts(ItemStack stack) {
        return switch (variant()) {
            case CAPTURE -> stack.is(CreatureCapsules.EMPTY.get());
            case ARCANE -> stack.is(Items.BOOK);
            case BREAKER -> stack.is(net.minecraft.tags.ItemTags.PICKAXES) || stack.is(net.minecraft.tags.ItemTags.AXES)
                  || stack.is(net.minecraft.tags.ItemTags.SHOVELS) || stack.is(net.minecraft.tags.ItemTags.HOES);
            case ACTIVATOR -> FieldActions.canUse(stack);
            case FABRICATOR -> true;
        };
    }

    private boolean reagent(ItemStack stack) {
        return !(getLevel() instanceof ServerLevel server) || recipes.entries(server).stream()
              .anyMatch(r -> r.holder().value().reagent().ingredient().test(stack));
    }

    private record Batch(long cost, int ticks) {}

    private Batch price(int ticks, long rate) {
        var stats = dev.mekenthalpy.upgrade.MachineUpgrades.stats(this);
        int period = stats.processingTicks(mekanism.common.util.MekanismUtils.getTicks(this, ticks));
        // Speed amplifiers shorten the wait to one tick at most, and each action costs as many times more.
        double speed = Math.min(period, dev.mekenthalpy.upgrade.MachineUpgrades.amplifierSpeed(this));
        long unit = Math.max(1, stats.processingEnergyPerTick(this, ticks,
              mekanism.common.util.MekanismUtils.getEnergyPerTick(this, rate)));
        long cost = unit > Long.MAX_VALUE / period ? Long.MAX_VALUE : unit * period;
        // Higher than a full default disenchantment cycle even with energy upgrades.
        if (variant() == Variant.ARCANE) cost = Math.max(64000, cost);
        cost = mekanism.api.math.MathUtils.ceilToLong(cost * speed * dev.mekenthalpy.upgrade.MachineUpgrades.amplifierPower(this));
        setLaneUsage(cost);
        return new Batch(cost, (int) Math.ceil(period / speed));
    }

    private boolean canPay(long fee) {
        return energy.extract(fee, Action.SIMULATE, AutomationType.INTERNAL) == fee;
    }

    // Discrete operations: a successful action pays once and starts a refractory interval.
    // No progress or output reservation is kept for an action that has not happened.
    private void pay(long fee, int ticks) {
        energyUsed = energy.extract(fee, Action.EXECUTE, AutomationType.INTERNAL);
        cooldown = duration = ticks;
        markForSave();
    }

    @Override
    protected boolean onUpdateServer() {
        boolean update = super.onUpdateServer();
        energyUsed = 0;
        if (canFunction()) {
            if (cooldown > 0) cooldown--;
            if (cooldown == 0 && (duration > 0 || (getLevel().getGameTime() + worldPosition.asLong()) % 5 == 0)) {
                duration = 0;
                process((ServerLevel) getLevel());
            }
        }
        setActive(cooldown > 0 && canFunction());
        return update;
    }

    private void process(ServerLevel level) {
        setLaneUsage(0);
        var first = inputs.getFirst();
        if (variant() == Variant.ARCANE) {
            if (first.isEmpty() || extra.isEmpty() || tank.isEmpty()) return;
            var batch = new ArcaneRecipe.Input(first.getStack(), extra.getStack(), tank.getFluid());
            for (var entry : recipes.entries(level)) {
                var recipe = entry.holder().value();
                if (!recipe.matches(batch, level)) continue;
                var batchPrice = price(recipe.ticks(), recipe.energyPerTick());
                if (!canPay(batchPrice.cost) || !fits(product, recipe.result())) return;
                first.shrinkStack(1, Action.EXECUTE);
                extra.shrinkStack(recipe.reagent().count(), Action.EXECUTE);
                tank.extract(recipe.liquid().getAmount(), Action.EXECUTE, AutomationType.INTERNAL);
                insert(product, recipe.result());
                pay(batchPrice.cost, batchPrice.ticks);
                return;
            }
        } else if (variant() == Variant.FABRICATOR) {
            if (extra.isEmpty() || inputs.stream().allMatch(BasicInventorySlot::isEmpty) && tank.isEmpty()) return;
            var batch = price(20, 160);
            if (!canPay(batch.cost)) return;
            var plan = FluidFabrication.plan(level, extra.getStack(), inputs, tank.getFluid());
            if (plan == null || !fits(product, plan.result()) || !fits(returned, plan.returns())) return;
            for (int i = 0; i < inputs.size(); i++) {
                if (plan.used()[i] > 0) inputs.get(i).shrinkStack(plan.used()[i], Action.EXECUTE);
            }
            if (plan.amount() > 0) tank.extract(plan.amount(), Action.EXECUTE, AutomationType.INTERNAL);
            insert(product, plan.result());
            insert(returned, plan.returns());
            pay(batch.cost, batch.ticks);
        } else {
            if (first.isEmpty() || !product.isEmpty()) return;
            var batch = switch (variant()) {
                case BREAKER -> price(20, 120);
                case CAPTURE -> price(40, 200);
                default -> price(10, 80);
            };
            if (canPay(batch.cost) && actions.run(level, this, first, product)) pay(batch.cost, batch.ticks);
        }
    }

    static boolean fits(IInventorySlot slot, ItemStack stack) {
        return stack.isEmpty() || slot.insertItem(stack, Action.SIMULATE, AutomationType.INTERNAL).isEmpty();
    }

    static void insert(IInventorySlot slot, ItemStack stack) {
        if (!stack.isEmpty()) slot.insertItem(stack.copy(), Action.EXECUTE, AutomationType.INTERNAL);
    }

    @Override
    public void addContainerTrackers(MekanismContainer menu) {
        super.addContainerTrackers(menu);
        menu.track(SyncableInt.create(() -> cooldown, v -> cooldown = v));
        menu.track(SyncableInt.create(() -> duration, v -> duration = v));
        menu.track(SyncableLong.create(this::energyUsed, v -> energyUsed = v));
    }

    @Override
    public void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (cooldown > 0) {
            tag.putInt("next_action", cooldown);
            tag.putInt("interval", duration);
        }
    }

    @Override
    public void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        duration = Math.clamp(tag.getInt("interval"), 0, 1200);
        cooldown = Math.clamp(tag.getInt("next_action"), 0, duration);
    }
}
