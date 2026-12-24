package dev.mekenthalpy.machine;

import dev.mekenthalpy.fluid.ExperienceFluid;
import dev.mekenthalpy.integration.mekanism.NativeProcessingExperience;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.IContentsListener;
import mekanism.api.RelativeSide;
import mekanism.api.fluid.IExtendedFluidTank;
import mekanism.common.capabilities.fluid.VariableCapacityFluidTank;
import mekanism.common.capabilities.holder.fluid.FluidTankHelper;
import mekanism.common.capabilities.holder.fluid.IFluidTankHolder;
import mekanism.common.inventory.container.MekanismContainer;
import mekanism.common.inventory.container.sync.SyncableInt;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.tile.component.TileComponentEjector;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;

public final class ExperienceCondenserTile extends EnthalpyConfigurableTile implements MachineUpgrades.RadialHost {
    private static final int CAPACITY = 32_000;
    private static final int PERIOD = 400;
    private IExtendedFluidTank output;
    private int clientCapacity = CAPACITY;
    private boolean wasPermitted;

    ExperienceCondenserTile(BlockPos pos, BlockState state) {
        super(state.getBlockHolder(), pos, state);
        var fluids = configComponent.setupOutputConfig(TransmissionType.FLUID, output);
        fluids.setDataType(DataType.OUTPUT, RelativeSide.BACK);
        fluids.setEjecting(true);
        ejectorComponent = new TileComponentEjector(this, () -> 0, () -> 1_000).setOutputData(configComponent, TransmissionType.FLUID);
    }

    @Override
    protected IFluidTankHolder getInitialFluidTanks(IContentsListener listener) {
        var holder = FluidTankHelper.forSideWithConfig(this);
        output = holder.addTank(VariableCapacityFluidTank.output(this::capacity, fluid -> fluid.is(ExperienceFluid.SOURCE.get()), listener));
        return holder.build();
    }

    private int capacity() {
        return getLevel() instanceof ServerLevel && !isRemoved() ? MachineUpgrades.stats(this).deviceTankCapacity(CAPACITY)
                : Math.max(CAPACITY, clientCapacity);
    }

    public IExtendedFluidTank output() {
        return output;
    }

    @Override
    protected boolean onUpdateServer() {
        boolean update = super.onUpdateServer();
        boolean permitted = canFunction();
        var world = (ServerLevel) getLevel();
        if (permitted && (!wasPermitted || Math.floorMod(world.getGameTime() + worldPosition.asLong(), PERIOD) == 0)) {
            condense(world, workArea(MachineUpgrades.stats(this).areaRadiusBonus()));
        }
        wasPermitted = permitted;
        setActive(permitted);
        return update;
    }

    @Override
    public WorkArea workArea(int radiusBonus) {
        int radius = 2 + radiusBonus;
        return WorkArea.around(worldPosition, radius, radius, radius);
    }

    private void condense(ServerLevel world, WorkArea area) {
        for (var pos : area.blocks()) {
            int free = output.getNeeded() / ExperienceFluid.MILLIBUCKETS_PER_POINT;
            if (free <= 0) {
                return;
            }
            if (!world.isLoaded(pos)) {
                continue;
            }
            var tile = world.getBlockEntity(pos);
            if (tile == null || tile.isRemoved()) {
                continue;
            }
            ExperienceSource source = switch (tile) {
                case ExperienceSource direct -> direct;
                case TileEntityMekanism nativeTile -> NativeProcessingExperience.find(nativeTile);
                default -> null;
            };
            if (source == null) {
                continue;
            }
            int requested = Math.min(source.storedExperience(), free);
            if (requested > 0) {
                var fluid = new FluidStack(ExperienceFluid.SOURCE.get(), requested * ExperienceFluid.MILLIBUCKETS_PER_POINT);
                int remainder = output.insert(fluid, Action.EXECUTE, AutomationType.INTERNAL).getAmount();
                if (remainder < fluid.getAmount()) {
                    source.takeExperience((fluid.getAmount() - remainder) / ExperienceFluid.MILLIBUCKETS_PER_POINT);
                }
            }
        }
    }

    @Override
    public void addContainerTrackers(MekanismContainer menu) {
        super.addContainerTrackers(menu);
        menu.track(SyncableInt.create(this::capacity, value -> clientCapacity = value));
    }
}
