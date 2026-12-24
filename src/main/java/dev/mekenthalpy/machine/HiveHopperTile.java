package dev.mekenthalpy.machine;

import dev.mekenthalpy.recipe.HiveHarvestRecipe;
import dev.mekenthalpy.recipe.MachineRecipeIndex;
import dev.mekenthalpy.upgrade.MachineUpgrades;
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
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class HiveHopperTile extends EnthalpyConfigurableTile implements MachineUpgrades.DeviceTankHost {
    private final MachineRecipeIndex<SingleRecipeInput, HiveHarvestRecipe> recipes =
            new MachineRecipeIndex<>(HiveHarvestRecipe.TYPE, HiveHarvestRecipe.CODEC.codec());
    private IExtendedFluidTank tank;
    private OutputInventorySlot comb;
    private int syncedCapacity = HiveHarvestRecipe.BASE_CAPACITY;

    HiveHopperTile(BlockPos pos, BlockState state) {
        super(state.getBlockHolder(), pos, state);
        var items = configComponent.setupOutputConfig(TransmissionType.ITEM, comb);
        items.setDataType(DataType.OUTPUT, RelativeSide.BACK);
        items.setEjecting(true);
        var fluids = configComponent.setupOutputConfig(TransmissionType.FLUID, tank);
        fluids.setDataType(DataType.OUTPUT, RelativeSide.RIGHT);
        fluids.setEjecting(true);
        ejectorComponent = new TileComponentEjector(this, () -> 0, () -> 1_000)
                .setOutputData(configComponent, TransmissionType.ITEM, TransmissionType.FLUID);
    }

    @Override
    protected IFluidTankHolder getInitialFluidTanks(IContentsListener listener) {
        var holder = FluidTankHelper.forSideWithConfig(this);
        tank = holder.addTank(VariableCapacityFluidTank.output(this::capacity, stack -> true, listener));
        return holder.build();
    }

    @Override
    protected IInventorySlotHolder getInitialInventory(IContentsListener listener) {
        var holder = InventorySlotHelper.forSideWithConfig(this);
        comb = OutputInventorySlot.at(listener, 86, 35);
        holder.addSlot(comb);
        return holder.build();
    }

    private int capacity() {
        return getLevel() instanceof ServerLevel && !isRemoved() ? MachineUpgrades.stats(this).deviceTankCapacity(HiveHarvestRecipe.BASE_CAPACITY)
                : Math.max(HiveHarvestRecipe.BASE_CAPACITY, syncedCapacity);
    }

    public IExtendedFluidTank tank() {
        return tank;
    }

    @Override
    protected boolean onUpdateServer() {
        boolean update = super.onUpdateServer();
        if (Math.floorMod(getLevel().getGameTime() + worldPosition.asLong(), 4) == 0) {
            setActive(canFunction() && collect((ServerLevel) getLevel()));
        }
        return update;
    }

    private boolean collect(ServerLevel world) {
        var above = worldPosition.above();
        var hive = world.getBlockState(above);
        if (!hive.hasProperty(BlockStateProperties.LEVEL_HONEY) || hive.getValue(BlockStateProperties.LEVEL_HONEY) != 5) {
            return false;
        }
        for (var entry : recipes.entries(world)) {
            var recipe = entry.holder().value();
            if (!hive.is(recipe.hives())) {
                continue;
            }
            if (!comb.insertItem(recipe.result(), Action.SIMULATE, AutomationType.INTERNAL).isEmpty()
                    || !tank.insert(recipe.fluid(), Action.SIMULATE, AutomationType.INTERNAL).isEmpty()
                    || !world.setBlockAndUpdate(above, hive.setValue(BlockStateProperties.LEVEL_HONEY, 0))) {
                return false;
            }
            comb.insertItem(recipe.result(), Action.EXECUTE, AutomationType.INTERNAL);
            tank.insert(recipe.fluid(), Action.EXECUTE, AutomationType.INTERNAL);
            return true;
        }
        return false;
    }

    @Override
    public void addContainerTrackers(MekanismContainer menu) {
        super.addContainerTrackers(menu);
        menu.track(SyncableInt.create(this::capacity, value -> syncedCapacity = value));
    }
}
