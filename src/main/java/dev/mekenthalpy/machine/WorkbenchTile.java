package dev.mekenthalpy.machine;

import dev.mekenthalpy.item.filter.IngressFilter;

import com.mojang.serialization.Codec;
import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.integration.mekanism.AugmentableMachineEnergy;
import dev.mekenthalpy.item.AugmentableEquipment;
import dev.mekenthalpy.item.HardenableEquipment;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import dev.mekenthalpy.upgrade.MachineUpgrades.InstallResult;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.IContentsListener;
import mekanism.api.RelativeSide;
import mekanism.api.fluid.IExtendedFluidTank;
import mekanism.api.security.IItemSecurityUtils;
import mekanism.common.integration.energy.EnergyCompatUtils;
import mekanism.common.capabilities.fluid.BasicFluidTank;
import mekanism.common.capabilities.holder.energy.EnergyContainerHelper;
import mekanism.common.capabilities.holder.energy.IEnergyContainerHolder;
import mekanism.common.capabilities.holder.fluid.FluidTankHelper;
import mekanism.common.capabilities.holder.fluid.IFluidTankHolder;
import mekanism.common.capabilities.holder.slot.IInventorySlotHolder;
import mekanism.common.capabilities.holder.slot.InventorySlotHelper;
import mekanism.common.inventory.container.MekanismContainer;
import mekanism.common.inventory.container.sync.SyncableBoolean;
import mekanism.common.inventory.container.sync.SyncableLong;
import mekanism.common.inventory.slot.BasicInventorySlot;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.tile.component.TileComponentEjector;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.component.config.slot.InventorySlotInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class WorkbenchTile extends EnthalpyConfigurableTile {
    private static final String MODE = "mekenthalpy_workbench_augment_mode";
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Enthalpy.MOD_ID);
    private static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> CARRIED_MODE =
            COMPONENTS.registerComponentType("workbench_augment_mode", builder -> builder.persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL));

    private AugmentableMachineEnergy<WorkbenchTile> energy;
    private IExtendedFluidTank fluid;
    private List<ChargingSlot> chargingSlots;
    private BasicInventorySlot equipment;
    private BasicInventorySlot part;
    private boolean augmentMode;
    private int firstSlot;
    private int syncedService;
    public static final int REPAIR_COST = 800;
    public static final int REPAIR_FLUID = 5;
    private long energyUsed;

    WorkbenchTile(BlockPos pos, BlockState state) {
        super(state.getBlockHolder(), pos, state);
        setupEnergyInput(energy);
        ejectorComponent = new TileComponentEjector(this);
        if (tinker()) {
            var input = configComponent.setupInputConfig(TransmissionType.FLUID, fluid);
            input.setDataType(DataType.INPUT, RelativeSide.LEFT);
        } else {
            configComponent.setupInputConfig(TransmissionType.FLUID, fluid).setDataType(DataType.INPUT, RelativeSide.RIGHT);
            var items = configComponent.getConfig(TransmissionType.ITEM);
            items.addSlotInfo(DataType.INPUT, new InventorySlotInfo(true, false, chargingSlots.toArray(ChargingSlot[]::new)));
            items.addSlotInfo(DataType.OUTPUT, new InventorySlotInfo(false, true, chargingSlots.toArray(ChargingSlot[]::new)));
            items.setDataType(DataType.INPUT, RelativeSide.LEFT);
            items.setDataType(DataType.OUTPUT, RelativeSide.BACK);
            items.setEjecting(true);
            ejectorComponent.setOutputData(configComponent, TransmissionType.ITEM);
        }
    }

    static void register(IEventBus bus) {
        COMPONENTS.register(bus);
    }

    public boolean tinker() {
        return ((WorkbenchBlocks.BenchBlock) getBlockHolder().value()).variant == WorkbenchBlocks.Variant.TINKER;
    }

    @Override
    protected IEnergyContainerHolder getInitialEnergyContainers(IContentsListener listener) {
        var holder = EnergyContainerHelper.forSideWithConfig(this);
        energy = new AugmentableMachineEnergy<>(this, listener);
        holder.addContainer(energy);
        return holder.build();
    }

    @Override
    protected IFluidTankHolder getInitialFluidTanks(IContentsListener listener) {
        var holder = FluidTankHelper.forSideWithConfig(this);
        fluid = holder.addTank(tinker() ? BasicFluidTank.input(8_000, stack -> true, listener)
              : BasicFluidTank.input(8_000, stack -> service() == 1,
                    stack -> stack.is(dev.mekenthalpy.fluid.ExperienceFluid.SOURCE.get()), listener));
        return holder.build();
    }

    @Override
    protected IInventorySlotHolder getInitialInventory(IContentsListener listener) {
        if (tinker()) {
            var holder = InventorySlotHelper.forSide(this::getDirection);
            equipment = holder.addSlot(BasicInventorySlot.at(stack -> true, listener, 11, 20, 1));
            part = holder.addSlot(BasicInventorySlot.at(listener, 11, 47));
            return holder.build();
        }
        var holder = InventorySlotHelper.forSideWithConfig(this);
        var slots = new ArrayList<ChargingSlot>(9);
        for (int i = 0; i < 9; i++) {
            slots.add(holder.addSlot(new ChargingSlot(this, listener, 52 + (i % 3) * 18, 18 + (i / 3) * 18)));
        }
        chargingSlots = List.copyOf(slots);
        return holder.build();
    }

    public AugmentableMachineEnergy<WorkbenchTile> energy() {
        return energy;
    }

    public long energyUsed() {
        return energyUsed;
    }

    public IExtendedFluidTank fluid() {
        return fluid;
    }

    public boolean augmentMode() {
        return augmentMode;
    }

    public void toggleMode() {
        augmentMode = !augmentMode;
        setChanged();
    }

    public ItemStack installedPart(int socket) {
        var target = equipment.getStack();
        if (socket >= 0 && target.getItem() instanceof AugmentableEquipment equipment) {
            return equipment.augmentPart(target, socket);
        }
        if (target.getItem() instanceof HardenableEquipment portable && portable.supportsHardening()) {
            return socket < 0 ? portable.integralPart(target) : ItemStack.EMPTY;
        }
        return MachineUpgrades.carriedPart(target, socket);
    }

    public ItemStack filterWorkpiece(Player player) {
        var target = equipment.getStack();
        return augmentMode && target.getItem() instanceof AugmentableEquipment && IItemSecurityUtils.INSTANCE.canAccess(player, target)
                ? target : ItemStack.EMPTY;
    }

    public boolean editEquipmentFilter(Player player, int socket, ItemStack expected, IngressFilter preset) {
        var target = filterWorkpiece(player);
        if (!(getLevel() instanceof ServerLevel) || !(target.getItem() instanceof AugmentableEquipment portable)) {
            return false;
        }
        var existing = portable.installedAugment(target, socket);
        var updated = existing == null ? null : existing.editFilter(expected, preset);
        if (updated == null) {
            return false;
        }
        portable.fitAugment(target, socket, updated);
        equipment.onContentsChanged();
        return true;
    }

    public InstallResult attachPart(ServerPlayer player, int socket) {
        if (!tinker() || !augmentMode) return InstallResult.WRONG_MACHINE;
        return installFrom(player, socket, part.getStack());
    }

    public ItemStack workpiece() {
        return tinker() ? equipment.getStack() : ItemStack.EMPTY;
    }

    public ItemStack stagedPart() {
        return tinker() ? part.getStack() : ItemStack.EMPTY;
    }

    public InstallResult installFrom(ServerPlayer player, int socket, ItemStack incoming) {
        var target = workpiece();
        if (socket < -1 || socket >= MachineUpgrades.AUGMENT_SLOT_COUNT || target.isEmpty() || incoming.isEmpty()
                || target == incoming || !IItemSecurityUtils.INSTANCE.canAccess(player, target)) {
            return InstallResult.WRONG_MACHINE;
        }
        boolean staged = incoming == part.getStack();
        if (socket >= 0 && target.getItem() instanceof AugmentableEquipment) {
            var result = MachineUpgrades.installEquipmentAugment((ServerLevel) getLevel(), target, socket, incoming);
            if (result != InstallResult.INSTALLED) {
                return result;
            }
        } else if (socket < 0 && target.getItem() instanceof HardenableEquipment portable && portable.supportsHardening()) {
            var previous = portable.integralPart(target);
            var result = portable.installIntegral((ServerLevel) getLevel(), target, incoming);
            if (result != InstallResult.INSTALLED) {
                return result;
            }
            incoming.shrink(1);
            if (!previous.isEmpty()) {
                player.getInventory().placeItemBackInInventory(previous);
            }
        } else {
            var result = MachineUpgrades.installCarriedPart((ServerLevel) getLevel(), target, socket, incoming);
            if (result != InstallResult.INSTALLED) {
                return result;
            }
        }
        if (staged) part.onContentsChanged();
        equipment.onContentsChanged();
        return InstallResult.INSTALLED;
    }

    public boolean detachPart(ServerPlayer player, int socket) {
        if (!tinker() || !augmentMode || socket < -1 || socket >= MachineUpgrades.AUGMENT_SLOT_COUNT) return false;
        ItemStack installed = installedPart(socket);
        var staged = part.getStack();
        if (installed.isEmpty() || !staged.isEmpty() && (!ItemStack.isSameItemSameComponents(staged, installed)
                || staged.getCount() + installed.getCount() > staged.getMaxStackSize())) {
            return false;
        }
        if (removeToCursor(player, socket).isEmpty()) return false;
        part.setStack(installed.copyWithCount(staged.getCount() + installed.getCount()));
        return true;
    }

    public ItemStack removeToCursor(ServerPlayer player, int socket) {
        var target = workpiece();
        if (target.isEmpty() || socket < -1 || socket >= MachineUpgrades.AUGMENT_SLOT_COUNT
                || !IItemSecurityUtils.INSTANCE.canAccess(player, target)) return ItemStack.EMPTY;
        var installed = installedPart(socket);
        if (installed.isEmpty()) return ItemStack.EMPTY;
        if (socket >= 0 && target.getItem() instanceof AugmentableEquipment portable) {
            if (!portable.removeAugment(target, socket)) return ItemStack.EMPTY;
        } else if (socket < 0 && target.getItem() instanceof HardenableEquipment portable && portable.supportsHardening()) {
            if (!portable.canRemoveHardening(target)) return ItemStack.EMPTY;
            portable.setHardened(target, false);
        } else if (MachineUpgrades.removeCarriedPart(player.serverLevel(), target, socket).isEmpty()) {
            return ItemStack.EMPTY;
        }
        equipment.onContentsChanged();
        return installed.copy();
    }

    @Override
    protected boolean onUpdateServer() {
        boolean update = super.onUpdateServer();
        energyUsed = 0;
        boolean working = canFunction() && (tinker() ? !augmentMode && refillWorkbench() : chargeAll());
        setActive(working);
        return update;
    }

    public int service() {
        if (tinker()) return 0;
        if (!(getLevel() instanceof ServerLevel) || isRemoved()) return syncedService;
        return service(MachineUpgrades.stats(this));
    }

    private int service(MachineUpgrades.Stats stats) {
        return MachineUpgrades.reconstructing(this, stats) ? 1 : MachineUpgrades.wirelessCharging(this, stats) ? 2 : 0;
    }

    private static boolean repairable(ItemStack stack) {
        return stack.getCount() == 1 && stack.isDamageableItem() && stack.isRepairable();
    }

    private boolean repair() {
        for (int i = 0; i < chargingSlots.size(); i++) {
            var slot = chargingSlots.get((firstSlot + i) % chargingSlots.size());
            var stack = slot.getStack();
            if (!repairable(stack) || !stack.isDamaged()) continue;
            if (energy.extract(REPAIR_COST, Action.SIMULATE, AutomationType.INTERNAL) != REPAIR_COST
                  || fluid.extract(REPAIR_FLUID, Action.SIMULATE, AutomationType.INTERNAL).getAmount() != REPAIR_FLUID) break;
            energy.extract(REPAIR_COST, Action.EXECUTE, AutomationType.INTERNAL);
            fluid.extract(REPAIR_FLUID, Action.EXECUTE, AutomationType.INTERNAL);
            stack.setDamageValue(stack.getDamageValue() - 1);
            slot.onContentsChanged();
            energyUsed += REPAIR_COST;
        }
        firstSlot = (firstSlot + 1) % chargingSlots.size();
        return energyUsed > 0;
    }

    private boolean chargeAll() {
        boolean working = false;
        var stats = MachineUpgrades.stats(this);
        int mode = service(stats);
        if (mode == 1) return repair();
        if (mode == 2) {
            var owner = getOwnerUUID();
            if (owner == null || energy.isEmpty()) return false;
            var player = ((ServerLevel) getLevel()).getPlayerByUUID(owner);
            if (!(player instanceof ServerPlayer recipient) || recipient.distanceToSqr(worldPosition.getCenter()) > 32 * 32) return false;
            energyUsed = PlayerCharging.transfer(recipient, energy, stats.energyTransfer(stats.deviceRate(3600)));
            return energyUsed > 0;
        }
        long rate = stats.energyTransfer(stats.deviceRate(400));
        for (int lane = 0; lane < chargingSlots.size() && energy.getEnergy() > 0; lane++) {
            working |= charge(chargingSlots.get((firstSlot + lane) % chargingSlots.size()), rate);
        }
        firstSlot = (firstSlot + 1) % chargingSlots.size();
        return working;
    }

    private boolean refillWorkbench() {
        var stats = MachineUpgrades.stats(this);
        boolean charged = charge(equipment, stats.energyTransfer(stats.deviceRate(200)));
        return refillFluid() || charged;
    }

    private boolean charge(BasicInventorySlot slot, long rate) {
        if (slot.getCount() != 1) {
            return false;
        }
        var target = EnergyCompatUtils.getStrictEnergyHandler(slot.getStack());
        long available = Math.min(energy.getEnergy(), rate);
        if (target == null || available <= 0) {
            return false;
        }
        long accepted = available - target.insertEnergy(available, Action.SIMULATE);
        if (accepted <= 0 || target.insertEnergy(accepted, Action.SIMULATE) != 0) {
            return false;
        }
        long reserved = energy.extract(accepted, Action.EXECUTE, AutomationType.INTERNAL);
        long refund = target.insertEnergy(reserved, Action.EXECUTE);
        energy.refund(refund);
        if (reserved > refund) {
            energyUsed += reserved - refund;
            slot.onContentsChanged();
            return true;
        }
        return false;
    }

    private boolean refillFluid() {
        var stack = equipment.getStack();
        var available = fluid.getFluid().copyWithAmount(Math.min(1_000, fluid.getFluidAmount()));
        if (available.isEmpty() || stack.isEmpty()) {
            return false;
        }
        var slot = stack.getCapability(Capabilities.FluidHandler.ITEM);
        int amount = slot == null ? 0 : slot.fill(available, FluidAction.SIMULATE);
        if (amount <= 0) {
            return false;
        }
        var reserved = fluid.extract(amount, Action.EXECUTE, AutomationType.INTERNAL);
        int filled = slot.fill(reserved, FluidAction.EXECUTE);
        if (filled < reserved.getAmount()) {
            fluid.insert(reserved.copyWithAmount(reserved.getAmount() - filled), Action.EXECUTE, AutomationType.INTERNAL);
        }
        if (filled > 0) {
            if (slot.getContainer() != stack) {
                equipment.setStack(slot.getContainer());
            } else {
                equipment.onContentsChanged();
            }
        }
        return filled > 0;
    }

    @Override
    public void addContainerTrackers(MekanismContainer menu) {
        super.addContainerTrackers(menu);
        menu.track(SyncableLong.create(this::energyUsed, value -> energyUsed = value));
        if (!tinker()) menu.track(mekanism.common.inventory.container.sync.SyncableInt.create(this::service, v -> syncedService = v));
        if (tinker()) {
            menu.track(SyncableBoolean.create(this::augmentMode, value -> augmentMode = value));
        }
    }

    @Override
    public CompoundTag getConfigurationData(HolderLookup.Provider registries, Player player) {
        var data = super.getConfigurationData(registries, player);
        if (tinker()) {
            data.putBoolean(MODE, augmentMode);
        }
        return data;
    }

    @Override
    public void setConfigurationData(HolderLookup.Provider registries, Player player, CompoundTag data) {
        super.setConfigurationData(registries, player, data);
        augmentMode = data.getBoolean(MODE);
    }

    @Override
    public void saveAdditional(CompoundTag data, HolderLookup.Provider registries) {
        super.saveAdditional(data, registries);
        if (augmentMode) {
            data.putBoolean(MODE, true);
        }
    }

    @Override
    public void loadAdditional(CompoundTag data, HolderLookup.Provider registries) {
        super.loadAdditional(data, registries);
        augmentMode = data.getBoolean(MODE);
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder);
        if (augmentMode) {
            builder.set(CARRIED_MODE.get(), true);
        }
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        augmentMode = input.getOrDefault(CARRIED_MODE.get(), false);
    }

    private static boolean full(ItemStack stack) {
        var target = EnergyCompatUtils.getStrictEnergyHandler(stack);
        if (target == null || target.getEnergyContainerCount() == 0) {
            return false;
        }
        for (int i = 0; i < target.getEnergyContainerCount(); i++) {
            if (target.getNeededEnergy(i) > 0) {
                return false;
            }
        }
        return true;
    }

    private static final class ChargingSlot extends BasicInventorySlot {
        private ChargingSlot(WorkbenchTile bench, IContentsListener listener, int x, int y) {
            super(1, (stack, source) -> source == AutomationType.MANUAL || switch (bench.service()) {
                      case 1 -> repairable(stack) && !stack.isDamaged();
                      case 2 -> false;
                      default -> full(stack);
                  }, (stack, source) -> switch (bench.service()) {
                      case 1 -> repairable(stack) && stack.isDamaged();
                      case 2 -> false;
                      default -> EnergyCompatUtils.getStrictEnergyHandler(stack) != null && (source == AutomationType.MANUAL || !full(stack));
                  }, stack -> repairable(stack) || EnergyCompatUtils.getStrictEnergyHandler(stack) != null, listener, x, y);
        }
    }
}
