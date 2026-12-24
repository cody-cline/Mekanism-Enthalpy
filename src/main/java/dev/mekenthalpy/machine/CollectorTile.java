package dev.mekenthalpy.machine;

import dev.mekenthalpy.fluid.ExperienceFluid;
import dev.mekenthalpy.mixin.ExperienceOrbAccessor;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.ArrayList;
import java.util.List;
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
import mekanism.common.tile.component.config.slot.InventorySlotInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;

public final class CollectorTile extends FilteredDeviceTile implements MachineUpgrades.RadialHost, MachineUpgrades.KnowledgeHost {
    private static final int BASE_CAPACITY = 8_000;
    private static final int PERIOD = 20;
    private List<OutputInventorySlot> outputs;
    private IExtendedFluidTank experience;
    private int syncedCapacity = BASE_CAPACITY;
    private boolean wasPermitted;

    CollectorTile(BlockPos pos, BlockState state) {
        super(pos, state);
        var items = configComponent.getConfig(TransmissionType.ITEM);
        items.addSlotInfo(DataType.OUTPUT, new InventorySlotInfo(false, true, outputs.toArray(OutputInventorySlot[]::new)));
        items.setDataType(DataType.OUTPUT, RelativeSide.BACK);
        items.setEjecting(true);
        var fluids = configComponent.setupOutputConfig(TransmissionType.FLUID, experience);
        fluids.setDataType(DataType.OUTPUT, RelativeSide.RIGHT);
        fluids.setEjecting(true);
        ejectorComponent = new TileComponentEjector(this, () -> 0, () -> 1_000)
                .setOutputData(configComponent, TransmissionType.ITEM, TransmissionType.FLUID);
    }

    @Override
    protected IInventorySlotHolder getInitialInventory(IContentsListener listener) {
        var holder = InventorySlotHelper.forSideWithConfig(this);
        var slots = new ArrayList<OutputInventorySlot>(15);
        for (int i = 0; i < 15; i++) {
            var slot = OutputInventorySlot.at(listener, 21 + 18 * (i % 5), 18 + 18 * (i / 5));
            slots.add(slot);
            holder.addSlot(slot);
        }
        outputs = List.copyOf(slots);
        return holder.build();
    }

    @Override
    protected IFluidTankHolder getInitialFluidTanks(IContentsListener listener) {
        var holder = FluidTankHelper.forSideWithConfig(this);
        experience = holder.addTank(VariableCapacityFluidTank.output(this::capacity,
                stack -> stack.is(ExperienceFluid.SOURCE.get()), listener));
        return holder.build();
    }

    private int capacity() {
        return getLevel() instanceof ServerLevel && !isRemoved() ? MachineUpgrades.stats(this).deviceTankCapacity(BASE_CAPACITY)
                : Math.max(BASE_CAPACITY, syncedCapacity);
    }

    public IExtendedFluidTank experience() {
        return experience;
    }

    @Override
    protected boolean onUpdateServer() {
        boolean update = super.onUpdateServer();
        boolean permitted = canFunction();
        if (permitted && (!wasPermitted || Math.floorMod(getLevel().getGameTime() + worldPosition.asLong(), PERIOD) == 0)) {
            collect((ServerLevel) getLevel());
        }
        wasPermitted = permitted;
        setActive(permitted);
        return update;
    }

    private void collect(ServerLevel world) {
        var stats = MachineUpgrades.stats(this);
        var area = workArea(stats.areaRadiusBonus()).bounds();
        for (var item : world.getEntitiesOfClass(ItemEntity.class, area, this::eligible)) {
            var original = item.getItem();
            var remainder = original;
            for (var slot : outputs) {
                if (remainder.isEmpty()) {
                    break;
                }
                remainder = slot.insertItem(remainder, Action.EXECUTE, AutomationType.INTERNAL);
            }
            if (remainder.isEmpty()) {
                item.discard();
            } else if (remainder.getCount() < original.getCount()) {
                item.setItem(remainder);
            }
        }
        if (stats.knowledgeStorage()) {
            for (var orb : world.getEntitiesOfClass(ExperienceOrb.class, area, ExperienceOrb::isAlive)) {
                collectExperience(orb);
            }
        }
    }

    @Override
    public WorkArea workArea(int radiusBonus) {
        int radius = 4 + radiusBonus;
        return WorkArea.around(worldPosition, radius, 1, radius);
    }

    private boolean eligible(ItemEntity item) {
        var data = item.getPersistentData();
        return item.isAlive() && !item.hasPickUpDelay() && item.getTarget() == null && accepts(item.getItem())
                && (!data.getBoolean("PreventRemoteMovement") || data.getBoolean("AllowMachineRemoteMovement"));
    }

    private void collectExperience(ExperienceOrb orb) {
        long dose = (long) ExperienceFluid.MILLIBUCKETS_PER_POINT * orb.getValue();
        if (dose <= 0 || experience.getNeeded() < dose) {
            return;
        }
        var counts = (ExperienceOrbAccessor) orb;
        int remaining = counts.mekenthalpy$getCount();
        int taken = (int) Math.min(remaining, experience.getNeeded() / dose);
        if (taken <= 0) {
            return;
        }
        var produced = new FluidStack(ExperienceFluid.SOURCE.get(), (int) (taken * dose));
        if (!experience.insert(produced, Action.SIMULATE, AutomationType.INTERNAL).isEmpty()) {
            return;
        }
        experience.insert(produced, Action.EXECUTE, AutomationType.INTERNAL);
        if (remaining == taken) {
            orb.discard();
        } else {
            counts.mekenthalpy$setCount(remaining - taken);
        }
    }

    @Override
    public void addContainerTrackers(MekanismContainer menu) {
        super.addContainerTrackers(menu);
        menu.track(SyncableInt.create(this::capacity, limit -> syncedCapacity = limit));
    }
}
