package dev.mekenthalpy.machine;

import dev.mekenthalpy.config.UpgradeServerConfig;
import dev.mekenthalpy.recipe.MachineRecipeIndex;
import dev.mekenthalpy.recipe.RockGeneratingRecipe;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.ArrayList;
import java.util.Comparator;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.IContentsListener;
import mekanism.api.RelativeSide;
import mekanism.api.fluid.IExtendedFluidTank;
import mekanism.common.capabilities.fluid.VariableCapacityFluidTank;
import mekanism.common.capabilities.holder.fluid.FluidTankHelper;
import mekanism.common.capabilities.holder.fluid.IFluidTankHolder;
import mekanism.common.capabilities.holder.slot.IInventorySlotHolder;
import mekanism.common.capabilities.holder.slot.InventorySlotHelper;
import mekanism.common.inventory.container.MekanismContainer;
import mekanism.common.inventory.container.sync.SyncableInt;
import mekanism.common.inventory.slot.OutputInventorySlot;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.tile.component.TileComponentEjector;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.util.MekanismUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

public final class EnvironmentalGeneratorTile extends EnthalpyConfigurableTile
        implements MachineUpgrades.DeviceTankHost, MachineUpgrades.SourceBoostHost {
    public static final int WATER_PER_TICK = 250;
    public static final int BASE_TANK_CAPACITY = 4_000;
    private static final int WORK_SCALE = 1_000;
    private static final String WORK_KEY = "mekenthalpy_environment_work";
    private static final String RECIPE_KEY = "mekenthalpy_environment_recipe";
    private static final Comparator<MachineRecipeIndex.Entry<RockGeneratingRecipe>> RECIPE_ORDER =
            Comparator.<MachineRecipeIndex.Entry<RockGeneratingRecipe>>comparingInt(entry -> entry.holder().value().priority())
                    .thenComparing(entry -> entry.holder().value().below().isPresent());

    private final MachineRecipeIndex<RockGeneratingRecipe.Environment, RockGeneratingRecipe> recipes =
            new MachineRecipeIndex<>(RockGeneratingRecipe.TYPE, RockGeneratingRecipe.CODEC.codec());
    private IExtendedFluidTank tank;
    private OutputInventorySlot product;
    private int syncedCapacity = BASE_TANK_CAPACITY;
    private int waterFraction;
    private int fluidOutputRate = 1_000;
    private int work;
    private int workRequired;
    private int workRemainder;
    private int workDivisor;
    private String recipeSignature = "";

    public EnvironmentalGeneratorTile(BlockPos pos, BlockState state) {
        super(state.getBlockHolder(), pos, state);
        var output = variant().output();
        if (isWater()) {
            configComponent.setupOutputConfig(output, tank).setDataType(DataType.OUTPUT, RelativeSide.BACK);
        } else {
            configComponent.setupOutputConfig(output, product).setDataType(DataType.OUTPUT, RelativeSide.BACK);
        }
        configComponent.getConfig(output).setEjecting(true);
        ejectorComponent = new TileComponentEjector(this, () -> 0, () -> fluidOutputRate).setOutputData(configComponent, output);
    }

    @Override
    protected IFluidTankHolder getInitialFluidTanks(IContentsListener listener) {
        if (!isWater()) {
            return super.getInitialFluidTanks(listener);
        }
        var holder = FluidTankHelper.forSideWithConfig(this);
        tank = holder.addTank(VariableCapacityFluidTank.output(this::waterCapacity, stack -> stack.is(Fluids.WATER), listener));
        return holder.build();
    }

    @Override
    protected IInventorySlotHolder getInitialInventory(IContentsListener listener) {
        if (isWater()) {
            return super.getInitialInventory(listener);
        }
        var holder = InventorySlotHelper.forSideWithConfig(this);
        product = OutputInventorySlot.at(listener, 114, 36);
        holder.addSlot(product);
        return holder.build();
    }

    public EnvironmentalGeneratorBlocks.Variant variant() {
        return ((EnvironmentalGeneratorBlocks.GeneratorBlock) getBlockHolder().value()).variant();
    }

    public boolean isWater() {
        return variant() == EnvironmentalGeneratorBlocks.Variant.WATER;
    }

    public IExtendedFluidTank tank() {
        return tank;
    }

    private int waterCapacity() {
        return getLevel() instanceof ServerLevel && !isRemoved() ? MachineUpgrades.stats(this).deviceTankCapacity(BASE_TANK_CAPACITY)
                : Math.max(BASE_TANK_CAPACITY, syncedCapacity);
    }

    @Override
    protected boolean onUpdateServer() {
        boolean update = super.onUpdateServer();
        fluidOutputRate = 1_000;
        var world = (ServerLevel) getLevel();
        boolean generating = canFunction() && (isWater() ? collectWater(world) : extrudeRock(world));
        setActive(generating);
        return update;
    }

    @Override
    public int extraSources(ServerLevel world) {
        if (isWater()) return Math.max(0, waterSources(world) - 2);
        var site = rockSite(world);
        return site == null ? 0 : site.extraSources();
    }

    private int waterSources(ServerLevel world) {
        int sources = 0;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            var at = worldPosition.relative(side);
            if (world.isLoaded(at) && isSource(world.getBlockState(at), Blocks.WATER)) sources++;
        }
        return sources;
    }

    private boolean collectWater(ServerLevel world) {
        if (tank.getNeeded() <= 0) return false;
        int sources = waterSources(world);
        if (sources < 2) return false;
        var stats = MachineUpgrades.stats(this);
        int rate = Math.toIntExact(stats.deviceRate(WATER_PER_TICK * WORK_SCALE, sources - 2));
        int units = rate + waterFraction;
        int amount = units / WORK_SCALE;
        // Do not let the original outlet cap choke a boosted accumulator. No idle or blocked production is banked.
        if (stats.sourceRateBonus().signum() > 0 && sources > 2) {
            fluidOutputRate = Math.max(1_000, Math.ceilDiv(rate, WORK_SCALE));
        }
        var remainder = tank.insert(new FluidStack(Fluids.WATER, amount), Action.EXECUTE, AutomationType.INTERNAL);
        if (remainder.getAmount() == amount) return false;
        waterFraction = remainder.isEmpty() ? units % WORK_SCALE : 0;
        return true;
    }

    private record RockSite(MachineRecipeIndex.Entry<RockGeneratingRecipe> match, int extraSources) {}

    @Nullable
    private RockSite rockSite(ServerLevel world) {
        int sources = 0;
        var coolants = new ArrayList<BlockState>(4);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            var at = worldPosition.relative(side);
            if (world.isLoaded(at)) {
                var state = world.getBlockState(at);
                if (state.is(Blocks.LAVA)) {
                    if (state.getFluidState().isSource()) sources++;
                } else if (!state.is(Blocks.WATER) || state.getFluidState().isSource()) {
                    coolants.add(state);
                }
            }
        }
        if (sources == 0 || coolants.isEmpty()) return null;
        var environment = new RockGeneratingRecipe.Environment(coolants, world.getBlockState(worldPosition.below()));
        var match = recipes.entries(world).stream().filter(entry -> entry.holder().value().matches(environment, world))
                .max(RECIPE_ORDER).orElse(null);
        return match == null ? null : new RockSite(match, sources - 1);
    }

    private boolean extrudeRock(ServerLevel world) {
        var site = rockSite(world);
        if (site == null) return false;
        var match = site.match();
        if (!match.signature().equals(recipeSignature)) {
            recipeSignature = match.signature();
            work = 0;
            workRemainder = 0;
            setChanged();
        }
        var recipe = match.holder().value();
        workRequired = recipe.ticks() * WORK_SCALE;
        var result = recipe.result();
        if (!product.insertItem(result, Action.SIMULATE, AutomationType.INTERNAL).isEmpty()) return false;
        var stats = MachineUpgrades.stats(this);
        int nativeTicks = Math.max(1, MekanismUtils.getTicks(this, recipe.ticks()));
        int limit = UpgradeServerConfig.limits().maxProcessingOperationsPerTick();
        int operations = nativeTicks == 1 ? Math.clamp(MekanismUtils.getOperationsPerTick(this, recipe.ticks(), 1), 1, limit) : 1;
        // Scale the full cycle before dividing. Rounding 20,000 / 14 down each tick used to delay a 14-tick cycle.
        long budget = (long) (stats.deviceRate((long) workRequired * operations, site.extraSources()) * MachineUpgrades.amplifierSpeed(this));
        long numerator = budget + (workDivisor == nativeTicks ? workRemainder : 0);
        long total = work + numerator / nativeTicks;
        int remainder = (int) (numerator % nativeTicks);
        if (total >= workRequired) {
            int fits = Math.max(0, product.getLimit(result) - product.getCount()) / result.getCount();
            int batches = (int) Math.min(total / workRequired, Math.min(limit, fits));
            if (batches == 0) return false;
            var produced = result.copyWithCount(result.getCount() * batches);
            if (!product.insertItem(produced, Action.SIMULATE, AutomationType.INTERNAL).isEmpty()) return false;
            product.insertItem(produced, Action.EXECUTE, AutomationType.INTERNAL);
            // Keep fractional progress, never a backlog of whole batches after filling the slot or hitting the server limit.
            boolean limited = total / workRequired > batches;
            work = limited ? 0 : (int) (total % workRequired);
            if (limited) remainder = 0;
        } else {
            work = (int) total;
        }
        workRemainder = remainder;
        workDivisor = nativeTicks;
        setChanged();
        return true;
    }

    private static boolean isSource(BlockState state, Block block) {
        return state.is(block) && state.getFluidState().isSource();
    }

    public double progress() {
        return workRequired == 0 ? 0 : (double) work / workRequired;
    }

    @Override
    public void addContainerTrackers(MekanismContainer menu) {
        super.addContainerTrackers(menu);
        if (isWater()) {
            menu.track(SyncableInt.create(this::waterCapacity, value -> syncedCapacity = value));
        } else {
            menu.track(SyncableInt.create(() -> work, value -> work = value));
            menu.track(SyncableInt.create(() -> workRequired, value -> workRequired = value));
        }
    }

    @Override
    public void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (isWater() && waterFraction > 0) tag.putInt("mekenthalpy_water_fraction", waterFraction);
        if (work > 0 && !recipeSignature.isEmpty()) {
            tag.putInt(WORK_KEY, work);
            tag.putString(RECIPE_KEY, recipeSignature);
            if (workRemainder != 0) {
                tag.putInt("mekenthalpy_environment_remainder", workRemainder);
                tag.putInt("mekenthalpy_environment_divisor", workDivisor);
            }
        }
    }

    @Override
    public void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        waterFraction = Math.clamp(tag.getInt("mekenthalpy_water_fraction"), 0, WORK_SCALE - 1);
        work = Math.clamp(tag.getInt(WORK_KEY), 0, 72_000 * WORK_SCALE);
        recipeSignature = tag.getString(RECIPE_KEY);
        workDivisor = Math.clamp(tag.getInt("mekenthalpy_environment_divisor"), 1, 72_000);
        workRemainder = Math.clamp(tag.getInt("mekenthalpy_environment_remainder"), 0, workDivisor - 1);
    }
}
