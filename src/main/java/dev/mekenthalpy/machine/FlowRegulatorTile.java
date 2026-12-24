package dev.mekenthalpy.machine;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.mekenthalpy.Enthalpy;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.IContentsListener;
import mekanism.api.RelativeSide;
import mekanism.api.functions.ConstantPredicates;
import mekanism.common.capabilities.energy.BasicEnergyContainer;
import mekanism.common.capabilities.fluid.BasicFluidTank;
import mekanism.common.capabilities.holder.energy.EnergyContainerHelper;
import mekanism.common.capabilities.holder.energy.IEnergyContainerHolder;
import mekanism.common.capabilities.holder.fluid.FluidTankHelper;
import mekanism.common.capabilities.holder.fluid.IFluidTankHolder;
import mekanism.common.inventory.container.MekanismContainer;
import mekanism.common.inventory.container.sync.SyncableBoolean;
import mekanism.common.inventory.container.sync.SyncableInt;
import mekanism.common.tile.component.TileComponentEjector;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.component.config.slot.EnergySlotInfo;
import mekanism.common.tile.component.config.slot.FluidSlotInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class FlowRegulatorTile extends FilteredDeviceTile {
    public static final int ENERGY_CAPACITY = 64_000;
    public static final int FLUID_CAPACITY = 16_000;
    private static final String SETTINGS_KEY = "mekenthalpy_flow_settings";
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Enthalpy.MOD_ID);
    private static final Codec<Settings> SETTINGS_CODEC = RecordCodecBuilder.create(builder -> builder.group(
            Codec.intRange(0, ENERGY_CAPACITY).fieldOf("input").forGetter(Settings::input),
            Codec.intRange(0, ENERGY_CAPACITY).fieldOf("output").forGetter(Settings::output),
            Codec.BOOL.optionalFieldOf("pull", false).forGetter(Settings::pull),
            StringRepresentable.fromEnum(FilterDirection::values).optionalFieldOf("filter_direction", FilterDirection.BOTH)
                    .forGetter(Settings::filterDirection),
            Codec.BOOL.optionalFieldOf("redstone_bypasses_filter", false).forGetter(Settings::redstoneBypassesFilter)
    ).apply(builder, Settings::new));
    private static final DeferredHolder<DataComponentType<?>, DataComponentType<Settings>> CARRIED =
            COMPONENTS.registerComponentType("flow_settings", builder -> builder.persistent(SETTINGS_CODEC));

    private final TransferBudget inlet = new TransferBudget();
    private final TransferBudget outlet = new TransferBudget();
    private BasicEnergyContainer energy;
    private BasicFluidTank tank;
    private Settings settings;

    FlowRegulatorTile(BlockPos pos, BlockState state) {
        super(pos, state);
        settings = defaultSettings();
        var transmission = variant().transmission();
        var config = configComponent.getConfig(transmission);
        if (hasFluidFilters()) {
            config.addSlotInfo(DataType.INPUT, new FluidSlotInfo(true, false, tank));
            config.addSlotInfo(DataType.OUTPUT, new FluidSlotInfo(false, true, tank));
        } else {
            config.addSlotInfo(DataType.INPUT, new EnergySlotInfo(true, false, energy));
            config.addSlotInfo(DataType.OUTPUT, new EnergySlotInfo(false, true, energy));
        }
        config.setDataType(DataType.INPUT, RelativeSide.BACK);
        config.setDataType(DataType.OUTPUT, RelativeSide.FRONT);
        config.setEjecting(true);
        ejectorComponent = new TileComponentEjector(this, () -> 0, () -> remaining(false), () -> remaining(false))
                .setOutputData(configComponent, transmission).setCanEject(type -> transferEnabled());
    }

    static void registerSettings(IEventBus bus) {
        COMPONENTS.register(bus);
    }

    @Override
    public boolean hasItemFilters() {
        return false;
    }

    @Override
    public boolean hasFluidFilters() {
        return variant().samples > 0;
    }

    @Override
    public int fluidFilterSamples() {
        return variant().samples;
    }

    public FlowRegulatorBlocks.Variant variant() {
        return ((FlowRegulatorBlocks.RegulatorBlock) getBlockHolder().value()).variant();
    }

    public BasicEnergyContainer energy() {
        return energy;
    }

    public BasicFluidTank tank() {
        return tank;
    }

    public int rate(boolean input) {
        return input ? settings.input() : settings.output();
    }

    public boolean pulling() {
        return settings.pull();
    }

    public FilterDirection filterDirection() {
        return settings.filterDirection();
    }

    public boolean redstoneBypassesFilter() {
        return settings.redstoneBypassesFilter();
    }

    private boolean transferEnabled() {
        return redstoneBypassesFilter() || canFunction();
    }

    private boolean filterEnabled() {
        return !redstoneBypassesFilter() || canFunction();
    }

    public void setRate(boolean input, int rate) {
        if (getLevel() instanceof ServerLevel level && level.getServer().isSameThread() && !isRemoved()) {
            syncRate(input, rate);
            setChanged();
        }
    }

    private void syncRate(boolean input, int rate) {
        int bounded = Math.clamp(rate, 0, variant().maxRate);
        settings = input ? new Settings(bounded, settings.output(), settings.pull(), filterDirection(), redstoneBypassesFilter())
                : new Settings(settings.input(), bounded, settings.pull(), filterDirection(), redstoneBypassesFilter());
    }

    public void togglePull() {
        if (getLevel() instanceof ServerLevel level && level.getServer().isSameThread() && !isRemoved()
                && variant() == FlowRegulatorBlocks.Variant.FLUID) {
            syncPull(!pulling());
            setChanged();
        }
    }

    private void syncPull(boolean pull) {
        settings = new Settings(settings.input(), settings.output(), variant() == FlowRegulatorBlocks.Variant.FLUID && pull,
                filterDirection(), redstoneBypassesFilter());
    }

    public void cycleFilterDirection() {
        if (getLevel() instanceof ServerLevel level && level.getServer().isSameThread() && !isRemoved()
                && variant() == FlowRegulatorBlocks.Variant.FLUID) {
            int next = (filterDirection().ordinal() + 1) % FilterDirection.values().length;
            syncFilterDirection(FilterDirection.values()[next]);
            setChanged();
        }
    }

    private void syncFilterDirection(FilterDirection direction) {
        settings = new Settings(settings.input(), settings.output(), settings.pull(), hasFluidFilters() ? direction : FilterDirection.BOTH,
                redstoneBypassesFilter());
    }

    public void toggleRedstoneBypass() {
        if (getLevel() instanceof ServerLevel level && level.getServer().isSameThread() && !isRemoved()
                && variant() == FlowRegulatorBlocks.Variant.FLUID) {
            syncRedstoneBypass(!redstoneBypassesFilter());
            setChanged();
        }
    }

    private void syncRedstoneBypass(boolean bypass) {
        settings = new Settings(settings.input(), settings.output(), settings.pull(), filterDirection(),
                variant() == FlowRegulatorBlocks.Variant.FLUID && bypass);
    }

    @Override
    protected IEnergyContainerHolder getInitialEnergyContainers(IContentsListener listener) {
        if (hasFluidFilters()) {
            return super.getInitialEnergyContainers(listener);
        }
        var holder = EnergyContainerHelper.forSideWithConfig(this);
        energy = holder.addContainer(new BasicEnergyContainer(ENERGY_CAPACITY, ConstantPredicates.alwaysTrue(),
                ConstantPredicates.alwaysTrue(), listener) {
            @Override
            protected long getInsertRate(AutomationType automation) {
                return remaining(true);
            }

            @Override
            protected long getExtractRate(AutomationType automation) {
                return remaining(false);
            }

            @Override
            public long insert(long requested, Action action, AutomationType automation) {
                long remainder = super.insert(requested, action, automation);
                if (action.execute() && remainder < requested) {
                    recordTransfer(true, (int) (requested - remainder));
                }
                return remainder;
            }

            @Override
            public long extract(long requested, Action action, AutomationType automation) {
                long moved = super.extract(requested, action, automation);
                if (action.execute() && moved > 0) {
                    recordTransfer(false, (int) moved);
                }
                return moved;
            }
        });
        return holder.build();
    }

    @Override
    protected IFluidTankHolder getInitialFluidTanks(IContentsListener listener) {
        if (!hasFluidFilters()) {
            return super.getInitialFluidTanks(listener);
        }
        var holder = FluidTankHelper.forSideWithConfig(this);
        tank = holder.addTank(new BasicFluidTank(FLUID_CAPACITY, ConstantPredicates.alwaysTrueBi(),
                ConstantPredicates.alwaysTrueBi(), this::acceptsInput, listener) {
            @Override
            protected int getInsertRate(AutomationType automation) {
                return remaining(true);
            }

            @Override
            protected int getExtractRate(AutomationType automation) {
                return filterEnabled() && filterDirection() != FilterDirection.INPUT && !accepts(getFluid()) ? 0 : remaining(false);
            }

            @Override
            public FluidStack insert(FluidStack requested, Action action, AutomationType automation) {
                FluidStack remainder = super.insert(requested, action, automation);
                if (action.execute() && remainder.getAmount() < requested.getAmount()) {
                    recordTransfer(true, requested.getAmount() - remainder.getAmount());
                }
                return remainder;
            }

            @Override
            public FluidStack extract(int requested, Action action, AutomationType automation) {
                FluidStack extracted = super.extract(requested, action, automation);
                if (action.execute() && !extracted.isEmpty()) {
                    recordTransfer(false, extracted.getAmount());
                }
                return extracted;
            }
        });
        return holder.build();
    }

    @Override
    protected boolean onUpdateServer() {
        boolean sendUpdate = super.onUpdateServer();
        if (pulling()) {
            pullFluid((ServerLevel) getLevel());
        }
        long now = getLevel().getGameTime();
        setActive(inlet.hasMoved(now) || outlet.hasMoved(now));
        return sendUpdate;
    }

    private void pullFluid(ServerLevel level) {
        var config = getConfig().getConfig(variant().transmission());
        for (var entry : config.getSideConfig()) {
            int room = Math.min(remaining(true), tank.getNeeded());
            if (room <= 0) {
                return;
            }
            if (entry.getValue() != DataType.INPUT) {
                continue;
            }
            var side = entry.getKey().getDirection(getDirection());
            var sourcePos = worldPosition.relative(side);
            if (!level.isLoaded(sourcePos)) {
                continue;
            }
            var source = level.getCapability(Capabilities.FluidHandler.BLOCK, sourcePos, side.getOpposite());
            var destination = level.getCapability(Capabilities.FluidHandler.BLOCK, worldPosition, side);
            if (source == null || destination == null) {
                continue;
            }
            for (int i = 0; i < source.getTanks(); i++) {
                var fluid = source.getFluidInTank(i);
                if (acceptsInput(fluid) && (tank.isEmpty() || tank.isFluidEqual(fluid))
                        && !FluidUtil.tryFluidTransfer(destination, source, fluid.copyWithAmount(room), true).isEmpty()) {
                    break;
                }
            }
        }
    }

    private boolean acceptsInput(FluidStack fluid) {
        return !fluid.isEmpty() && (!filterEnabled() || filterDirection() == FilterDirection.OUTPUT || accepts(fluid));
    }

    private int remaining(boolean input) {
        if (!(getLevel() instanceof ServerLevel level) || !transferEnabled() || isRemoved()) {
            return 0;
        }
        return (input ? inlet : outlet).remaining(level.getGameTime(), rate(input));
    }

    private void recordTransfer(boolean input, int amount) {
        (input ? inlet : outlet).spend(getLevel().getGameTime(), amount);
    }

    @Override
    public void addContainerTrackers(MekanismContainer menu) {
        super.addContainerTrackers(menu);
        menu.track(SyncableInt.create(() -> rate(true), value -> syncRate(true, value)));
        menu.track(SyncableInt.create(() -> rate(false), value -> syncRate(false, value)));
        if (variant() == FlowRegulatorBlocks.Variant.FLUID) {
            menu.track(SyncableBoolean.create(this::pulling, this::syncPull));
            menu.track(SyncableBoolean.create(this::redstoneBypassesFilter, this::syncRedstoneBypass));
            menu.track(SyncableInt.create(() -> filterDirection().ordinal(), ordinal -> {
                var directions = FilterDirection.values();
                syncFilterDirection(directions[Math.clamp(ordinal, 0, directions.length - 1)]);
            }));
        }
    }

    @Override
    public CompoundTag getConfigurationData(HolderLookup.Provider registries, Player player) {
        var tag = super.getConfigurationData(registries, player);
        writeSettings(tag);
        return tag;
    }

    @Override
    public void setConfigurationData(HolderLookup.Provider registries, Player player, CompoundTag tag) {
        super.setConfigurationData(registries, player, tag);
        readSettings(tag);
        setChanged();
    }

    @Override
    public void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        writeSettings(tag);
    }

    @Override
    public void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        settings = defaultSettings();
        readSettings(tag);
    }

    private void writeSettings(CompoundTag tag) {
        tag.put(SETTINGS_KEY, SETTINGS_CODEC.encodeStart(NbtOps.INSTANCE, settings).getOrThrow());
    }

    private void readSettings(CompoundTag tag) {
        if (tag.contains(SETTINGS_KEY)) {
            SETTINGS_CODEC.parse(NbtOps.INSTANCE, tag.get(SETTINGS_KEY)).result().ifPresent(this::applySettings);
        }
    }

    private void applySettings(Settings saved) {
        syncRate(true, saved.input());
        syncRate(false, saved.output());
        syncPull(saved.pull());
        syncFilterDirection(saved.filterDirection());
        syncRedstoneBypass(saved.redstoneBypassesFilter());
    }

    private Settings defaultSettings() {
        return new Settings(variant().defaultRate, variant().defaultRate, false, FilterDirection.BOTH, false);
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder);
        builder.set(CARRIED.get(), settings);
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        applySettings(input.getOrDefault(CARRIED.get(), defaultSettings()));
    }

    @Override
    public void removeComponentsFromTag(CompoundTag tag) {
        super.removeComponentsFromTag(tag);
        tag.remove(SETTINGS_KEY);
    }

    public enum FilterDirection implements StringRepresentable {
        BOTH("both"),
        INPUT("input"),
        OUTPUT("output");

        private final String id;

        FilterDirection(String id) {
            this.id = id;
        }

        @Override
        public String getSerializedName() {
            return id;
        }
    }

    private record Settings(int input, int output, boolean pull, FilterDirection filterDirection, boolean redstoneBypassesFilter) {
    }

    private static final class TransferBudget {
        private long tick = Long.MIN_VALUE;
        private int used;

        int remaining(long now, int limit) {
            return tick == now ? Math.max(0, limit - used) : limit;
        }

        void spend(long now, int amount) {
            if (tick != now) {
                tick = now;
                used = 0;
            }
            used += amount;
        }

        boolean hasMoved(long now) {
            return tick == now && used > 0;
        }
    }
}
