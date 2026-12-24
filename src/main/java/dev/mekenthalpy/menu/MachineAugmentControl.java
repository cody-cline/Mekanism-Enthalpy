package dev.mekenthalpy.menu;

import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.integration.mekanism.MekanismMachineSupport;
import dev.mekenthalpy.integration.mekanism.MultiblockGeneratorSupport;
import dev.mekenthalpy.item.filter.IngressFilterItem;
import dev.mekenthalpy.machine.EnthalpyConfigurableTile;
import dev.mekenthalpy.miner.MinerBridge;
import dev.mekenthalpy.miner.VeinResonatorItem;
import dev.mekenthalpy.miner.VirtualMining;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import dev.mekenthalpy.upgrade.MachineUpgrades.CompatibleAugment;
import dev.mekenthalpy.upgrade.MachineUpgrades.InstallResult;
import dev.mekenthalpy.upgrade.UpgradeTooltips;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import java.util.Arrays;
import java.util.List;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.Upgrade;
import mekanism.api.security.IBlockSecurityUtils;
import mekanism.common.Mekanism;
import mekanism.common.block.BlockBounding;
import mekanism.common.inventory.container.SelectedWindowData;
import mekanism.common.inventory.container.sync.SyncableByteArray;
import mekanism.common.inventory.container.sync.SyncableItemStack;
import mekanism.common.inventory.container.tile.MekanismTileContainer;
import mekanism.common.item.interfaces.IUpgradeItem;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.machine.TileEntityFormulaicAssemblicator;
import mekanism.common.util.UpgradeUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.UseItemOnBlockEvent;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.wrapper.PlayerMainInvWrapper;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.jetbrains.annotations.Nullable;

public final class MachineAugmentControl {
    public static final int EJECTION_PART = MachineUpgrades.EJECTION_SOCKET + 1;
    public static final int PARTS = MachineUpgrades.AUGMENT_SLOT_COUNT + 1;
    public static final int SPEED_PART = PARTS;
    /** Mekanism's own upgrades follow, in the order of its enum. */
    public static final int NATIVE_PART = SPEED_PART + MachineUpgrades.SPEED_SOCKETS;

    private MachineAugmentControl() {
    }

    public static void register(IEventBus bus) {
        bus.addListener(MachineAugmentControl::registerPackets);
        NeoForge.EVENT_BUS.addListener(MachineAugmentControl::returnLooseUpgrades);
        NeoForge.EVENT_BUS.addListener(MachineAugmentControl::installFromHand);
    }

    private static void registerPackets(RegisterPayloadHandlersEvent event) {
        event.registrar("3")
                .playToServer(PartClick.TYPE, PartClick.CODEC, (packet, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        handle(player, packet);
                    }
                })
                .playToServer(PartTake.TYPE, PartTake.CODEC, (packet, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        take(player, packet);
                    }
                })
                .playToServer(SortToggle.TYPE, SortToggle.CODEC, (packet, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        toggleSorting(player, packet.menuId());
                    }
                })
                .playToServer(CompatibilityPage.TYPE, CompatibilityPage.CODEC, (packet, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        var menu = usableMenu(player, packet.menuId());
                        if (menu != null && ((MenuView) menu).mekenthalpy$parts() instanceof View view) {
                            view.trackCompatibility = packet.open();
                            menu.broadcastChanges();
                        }
                    }
                });
    }

    public static void toggleSorting(ServerPlayer player, int menuId) {
        var menu = usableMenu(player, menuId);
        if (menu != null && menu.getTileEntity() instanceof EnthalpyConfigurableTile tile) {
            tile.setSorting(!tile.isSorting());
        }
    }

    public static void handle(ServerPlayer player, PartClick packet) {
        var menu = partMenu(player, packet.menuId(), packet.slot());
        if (menu == null) return;
        var machine = menu.getTileEntity();
        if (packet.slot() >= NATIVE_PART) {
            changeUpgrade(menu, machine, packet.slot(), packet.single(), player);
        } else if (packet.single() && menu.getCarried().isEmpty() && isFilterPart(packet.slot(), installedPart(machine, packet.slot()))) {
            IngressFilterMenu.openInstalled(player, machine, packet.slot() - 1);
            return;
        } else {
            changePart(menu, machine, packet.slot(), packet.single(), player);
        }
        menu.broadcastChanges();
    }

    /** Moves everything in one slot to the player's inventory. What does not fit stays in the machine. */
    public static void take(ServerPlayer player, PartTake packet) {
        var menu = partMenu(player, packet.menuId(), packet.slot());
        if (menu == null) return;
        var machine = menu.getTileEntity();
        var upgrade = packet.slot() >= NATIVE_PART ? upgradeAt(machine, packet.slot()) : null;
        if (packet.slot() >= NATIVE_PART && upgrade == null) return;
        var part = upgrade == null ? installedPart(machine, packet.slot())
                : UpgradeUtils.getStack(upgrade, machine.getComponent().getUpgrades(upgrade));
        if (part.isEmpty()) return;
        int room = part.getCount() - ItemHandlerHelper.insertItemStacked(new PlayerMainInvWrapper(player.getInventory()), part, true).getCount();
        if (room == 0) {
            player.displayClientMessage(Component.translatable("message.mekenthalpy.inventory_full"), true);
            return;
        }
        ItemHandlerHelper.giveItemToPlayer(player,
                upgrade == null ? removePart(player, machine, packet.slot(), room) : removeUpgrade(machine, upgrade, room));
        menu.broadcastChanges();
    }

    @Nullable
    private static MekanismTileContainer<?> partMenu(ServerPlayer player, int menuId, int slot) {
        var menu = usableMenu(player, menuId);
        return menu != null && slot >= 0 && MekanismMachineSupport.supports(menu.getTileEntity()) ? menu : null;
    }

    public static boolean isFilterPart(int slot, ItemStack part) {
        return slot > 0 && slot < EJECTION_PART && part.getItem() instanceof IngressFilterItem;
    }

    @Nullable
    public static MekanismTileContainer<?> usableMenu(ServerPlayer player, int menuId) {
        return player.containerMenu instanceof MekanismTileContainer<?> menu && menu.containerId == menuId
                && canUse(player, menu) ? menu : null;
    }

    private static boolean canUse(Player player, MekanismTileContainer<?> menu) {
        var machine = menu.getTileEntity();
        var level = machine.getLevel();
        var pos = machine.getBlockPos();
        if (level == null || player.isSpectator() || machine.isRemoved() || player.level() != level
                || !level.hasChunkAt(pos) || level.getBlockEntity(pos) != machine
                || MultiblockGeneratorSupport.isPart(machine) && !MultiblockGeneratorSupport.ready(machine)
                || !IBlockSecurityUtils.INSTANCE.canAccess(player, level, pos, machine)) return false;
        var view = ((MenuView) menu).mekenthalpy$parts();
        if (view == null || view.accessPort == null) return player.canInteractWithBlock(pos, 0);
        var portPos = view.accessPort;
        if (!player.canInteractWithBlock(portPos, 0) || !level.hasChunkAt(portPos)) return false;
        var port = level.getBlockEntity(portPos);
        return MultiblockGeneratorSupport.connectsToController(port, machine)
                && IBlockSecurityUtils.INSTANCE.canAccess(player, level, portPos, port);
    }

    static boolean canEquip(TileEntityMekanism machine) {
        return MekanismMachineSupport.supports(machine) && MachineUpgrades.canInstall(machine);
    }

    private static ItemStack installedPart(TileEntityMekanism machine, int slot) {
        if (slot == 0) return MachineUpgrades.component(machine);
        return slot < SPEED_PART ? MachineUpgrades.augment(machine, slot - 1) : MachineUpgrades.speedAmplifier(machine, slot - SPEED_PART);
    }

    private static ItemStack removePart(ServerPlayer player, TileEntityMekanism machine, int slot, int max) {
        var removed = slot == 0 ? MachineUpgrades.removeComponent(machine, max)
                : slot < SPEED_PART ? MachineUpgrades.removeAugment(machine, slot - 1) : MachineUpgrades.removeSpeed(machine, slot - SPEED_PART, max);
        if (removed.isEmpty() && MultiblockGeneratorSupport.isPart(machine) && !installedPart(machine, slot).isEmpty()) {
            player.displayClientMessage(Component.translatable("message.mekenthalpy.multiblock_drain_before_removal"), true);
        }
        return removed;
    }

    private static ItemStack removeUpgrade(TileEntityMekanism machine, Upgrade type, int max) {
        var component = machine.getComponent();
        int amount = Math.min(max, component.getUpgrades(type));
        // Mekanism hands removed upgrades to its output slot, all of them or one at a time.
        for (int i = 0; i < amount; i++) component.removeUpgrade(type, false);
        // It only tells players nearby about added mufflers, and their volume depends on the count.
        if (type == Upgrade.MUFFLING && amount > 0) machine.sendUpdatePacket();
        return component.getUpgradeOutputSlot().extractItem(amount, Action.EXECUTE, AutomationType.MANUAL);
    }

    private static void changePart(AbstractContainerMenu menu, TileEntityMekanism machine, int slot, boolean single, ServerPlayer player) {
        var carried = menu.getCarried();
        if (carried.isEmpty()) {
            menu.setCarried(removePart(player, machine, slot, single ? 1 : Integer.MAX_VALUE));
        } else if (canEquip(machine)) {
            boolean local = carried.getItem() instanceof VeinResonatorItem card && !card.remote();
            var result = MachineUpgrades.installMachinePart(machine, carried, slot - 1, single ? 1 : Integer.MAX_VALUE);
            if (result == MachineUpgrades.InstallResult.INSTALLED) {
                // Give menu synchronization a fresh cursor value after the install.
                menu.setCarried(carried.isEmpty() ? ItemStack.EMPTY : carried.copy());
                if (local) warnAboutRange(player, machine);
            } else {
                player.displayClientMessage(UpgradeTooltips.installationFailure(player.serverLevel(), carried, result), true);
            }
        } else {
            player.displayClientMessage(Component.translatable("message.mekenthalpy.recovery_only"), true);
        }
    }

    @Nullable
    private static Upgrade supportedUpgrade(TileEntityMekanism machine, ItemStack stack) {
        var type = stack.getItem() instanceof IUpgradeItem item ? item.getUpgradeType(stack) : null;
        return type != null && acceptsUpgrade(machine, type) ? type : null;
    }

    private static boolean acceptsUpgrade(TileEntityMekanism machine, Upgrade type) {
        return type != Upgrade.SPEED && machine.supportsUpgrades() && machine.getComponent().supports(type);
    }

    @Nullable
    private static Upgrade upgradeAt(TileEntityMekanism machine, int slot) {
        int ordinal = slot - NATIVE_PART;
        return ordinal < Upgrade.values().length && acceptsUpgrade(machine, Upgrade.values()[ordinal]) ? Upgrade.values()[ordinal] : null;
    }

    private static void changeUpgrade(AbstractContainerMenu menu, TileEntityMekanism machine, int slot, boolean single, ServerPlayer player) {
        var type = upgradeAt(machine, slot);
        if (type == null) return;
        var carried = menu.getCarried();
        if (carried.isEmpty()) {
            menu.setCarried(removeUpgrade(machine, type, single ? 1 : Integer.MAX_VALUE));
        } else if (supportedUpgrade(machine, carried) == type) {
            int added = machine.getComponent().addUpgrades(type, single ? 1 : carried.getCount());
            if (added > 0) {
                menu.setCarried(carried.getCount() == added ? ItemStack.EMPTY : carried.copyWithCount(carried.getCount() - added));
            } else {
                player.displayClientMessage(Component.translatable("message.mekenthalpy.install.upgrade_full"), true);
            }
        } else {
            player.displayClientMessage(Component.translatable("message.mekenthalpy.install.wrong_socket"), true);
        }
    }

    /** The hidden Mekanism tab could still hold upgrades from an older save in its two slots. */
    private static void returnLooseUpgrades(PlayerContainerEvent.Open event) {
        var player = event.getEntity();
        if (player.isFakePlayer() || !(event.getContainer() instanceof MekanismTileContainer<?> menu)
                || ((MenuView) menu).mekenthalpy$parts() == null || !menu.getTileEntity().supportsUpgrades()
                || !canUse(player, menu)) return;
        var component = menu.getTileEntity().getComponent();
        for (var slot : List.of(component.getUpgradeSlot(), component.getUpgradeOutputSlot())) {
            var stack = slot.getStack().copy();
            slot.setEmpty();
            ItemHandlerHelper.giveItemToPlayer(player, stack);
        }
    }

    private static boolean warnAboutRange(ServerPlayer player, TileEntityMekanism tile) {
        if (!(tile instanceof MinerBridge miner)) return false;
        var view = miner.mekenthalpy$miner().snapshot();
        if (!view.outsideRange()) return false;
        player.displayClientMessage(VirtualMining.text("local_distance").append(" · ").append(view.rangeDetails())
                .withStyle(net.minecraft.ChatFormatting.RED), true);
        return true;
    }

    /** Route native upgrade-slot pickup and shift-click from the player's inventory through the same installation rules. */
    public static boolean handleNativePartClick(MekanismTileContainer<?> menu, int slotId, int button, ClickType action, Player player) {
        if (slotId < 0 || slotId >= menu.slots.size() || button < 0 || button > 1) return false;
        var tile = menu.getTileEntity();
        var window = player instanceof ServerPlayer ? menu.getSelectedWindow(player.getUUID()) : menu.getSelectedWindow();
        // Other machines can use these items as ingredients, so they only take them as parts while a window is open.
        if (window == null && (tile instanceof TileEntityFormulaicAssemblicator || tile.getBlockState().getBlockHolder().unwrapKey()
                .filter(key -> key.location().getNamespace().equals(Mekanism.MODID)).isEmpty())) return false;
        Slot slot = menu.getSlot(slotId);
        boolean fromInventory = action == ClickType.QUICK_MOVE && slot.container == player.getInventory()
                && slot.getContainerSlot() < 36 && slot.mayPickup(player);
        if (fromInventory) {
            if (window != null && window.type != SelectedWindowData.WindowType.UPGRADE && window.type != SelectedWindowData.WindowType.UNSPECIFIED) return false;
        } else if (action != ClickType.PICKUP || slot != menu.getUpgradeSlot() || window == null
                || window.type != SelectedWindowData.WindowType.UPGRADE) {
            return false;
        }
        var source = fromInventory ? slot.getItem() : menu.getCarried();
        if (source.isEmpty()) return false;
        var upgrade = fromInventory ? supportedUpgrade(tile, source) : null;
        // The server sends the exact remainder through normal menu synchronization.
        if (!(player instanceof ServerPlayer serverPlayer)) return upgrade != null || UpgradeTooltips.isClientMachinePart(source);
        if (upgrade == null && !MachineUpgrades.isMachinePart(serverPlayer.serverLevel(), source)) return false;
        if (serverPlayer.containerMenu != menu || !canUse(player, menu)) return true;
        if (upgrade != null) {
            int added = tile.getComponent().addUpgrades(upgrade, source.getCount());
            if (added == 0) return false;
            var installed = source.copyWithCount(added);
            slot.setByPlayer(source.getCount() == added ? ItemStack.EMPTY : source.copyWithCount(source.getCount() - added));
            player.displayClientMessage(Component.translatable("message.mekenthalpy.part_installed", UpgradeTooltips.counted(installed)), true);
            return true;
        }
        int moved = installPart(serverPlayer, tile, source);
        if (moved > 0) {
            var left = source.getCount() == moved ? ItemStack.EMPTY : source.copyWithCount(source.getCount() - moved);
            if (fromInventory) slot.setByPlayer(left);
            else menu.setCarried(left);
        }
        return true;
    }

    /** Installs as many as fit and tells the player the outcome. The caller takes the returned amount from the stack. */
    private static int installPart(ServerPlayer player, TileEntityMekanism tile, ItemStack source) {
        var remainder = source.copy();
        var result = MachineUpgrades.installMachinePart(tile, remainder, -1);
        if (result != MachineUpgrades.InstallResult.INSTALLED) {
            player.displayClientMessage(UpgradeTooltips.installationFailure(player.serverLevel(), source, result), true);
            return 0;
        }
        int moved = source.getCount() - remainder.getCount();
        if (!(source.getItem() instanceof VeinResonatorItem card && !card.remote() && warnAboutRange(player, tile))) {
            player.displayClientMessage(Component.translatable("message.mekenthalpy.part_installed",
                    UpgradeTooltips.counted(source.copyWithCount(moved))), true);
        }
        return moved;
    }

    /** Sneaking with a part in hand installs it without opening the machine, as with Mekanism's own upgrades. */
    private static void installFromHand(UseItemOnBlockEvent event) {
        var player = event.getPlayer();
        if (event.getUsePhase() != UseItemOnBlockEvent.UsePhase.ITEM_AFTER_BLOCK || player == null || !player.isShiftKeyDown() || !player.mayBuild()) return;
        var level = event.getLevel();
        var main = BlockBounding.getMainBlockPos(level, event.getPos());
        var pos = main == null ? event.getPos() : main;
        if (!(level.getBlockEntity(pos) instanceof TileEntityMekanism clicked) || !MekanismMachineSupport.supports(clicked)
                || MultiblockGeneratorSupport.isPart(clicked) && !MultiblockGeneratorSupport.ready(clicked)) return;
        var stack = event.getItemStack();
        // Sneak-use binds a resonator. Only the miner takes it, once it is bound.
        if (stack.getItem() instanceof VeinResonatorItem && !(clicked instanceof MinerBridge && VeinResonatorItem.hasBindings(stack))) return;
        if (player instanceof ServerPlayer serverPlayer) {
            if (!MachineUpgrades.isMachinePart(serverPlayer.serverLevel(), stack)) return;
            var host = MultiblockGeneratorSupport.isFormedFusionPort(clicked) ? MultiblockGeneratorSupport.ruleHost(clicked) : clicked;
            if (host instanceof TileEntityMekanism machine && IBlockSecurityUtils.INSTANCE.canAccessOrDisplayError(player, level, pos, clicked)
                    && IBlockSecurityUtils.INSTANCE.canAccessOrDisplayError(player, level, machine.getBlockPos(), machine)) {
                stack.shrink(installPart(serverPlayer, machine, stack));
            }
        } else if (!UpgradeTooltips.isClientMachinePart(stack)) {
            return;
        }
        event.cancelWithResult(ItemInteractionResult.sidedSuccess(level.isClientSide()));
    }

    public interface MenuView {
        View mekenthalpy$parts();
    }

    public static final class View {
        private static final byte[] NOT_TRACKING = new byte[0];
        private static final StreamCodec<ByteBuf, InstallResult> AVAILABILITY_CODEC =
                ByteBufCodecs.VAR_INT.map(index -> InstallResult.values()[index], InstallResult::ordinal);
        private static final StreamCodec<ByteBuf, List<CompatibleAugment>> COMPATIBILITY_CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, CompatibleAugment::item,
                ResourceLocation.STREAM_CODEC, CompatibleAugment::requiredComponent,
                ByteBufCodecs.VAR_INT, CompatibleAugment::installed,
                ByteBufCodecs.VAR_INT, CompatibleAugment::limit,
                AVAILABILITY_CODEC, CompatibleAugment::availability,
                CompatibleAugment::new
        ).apply(ByteBufCodecs.list());

        private final ItemStack[] parts = new ItemStack[NATIVE_PART];
        private final TileEntityMekanism machine;
        private MachineAugmentPreview preview = MachineAugmentPreview.EMPTY;
        private MachineSpeedPreview speed = MachineSpeedPreview.EMPTY;
        private boolean trackCompatibility;
        @Nullable private BlockPos accessPort;
        private final MachineUpgrades.AugmentCatalogue catalogue;
        @Nullable private List<CompatibleAugment> lastSent;
        private byte[] encodedCompatibility = NOT_TRACKING;
        @Nullable private List<CompatibleAugment> compatibleAugments;

        public View(MekanismTileContainer<?> menu) {
            Arrays.fill(parts, ItemStack.EMPTY);
            machine = menu.getTileEntity();
            catalogue = new MachineUpgrades.AugmentCatalogue(machine);
            for (int slot = 0; slot < parts.length; slot++) {
                int index = slot;
                // When only the count changes, the client resizes the stack this getter returns.
                // A player's menu is still synchronized once after the machine is broken.
                menu.track(SyncableItemStack.create(() -> machine.isRemote() ? parts[index]
                        : machine.isRemoved() ? ItemStack.EMPTY : installedPart(machine, index), stack -> parts[index] = stack));
            }
            menu.track(SyncableByteArray.create(() -> MachineSpeedPreview.capture(machine).pack(),
                    data -> speed = MachineSpeedPreview.unpack(data)));
            // Mekanism only sends these while its own upgrade window is open.
            if (machine.supportsUpgrades()) machine.getComponent().getSpecificSyncableData().forEach(menu::track);
            menu.track(SyncableByteArray.create(() -> MachineAugmentPreview.capture(machine).pack(),
                    data -> preview = MachineAugmentPreview.unpack(data)));
            menu.track(SyncableByteArray.create(() -> trackCompatibility && !machine.isRemoved() ? packCompatibility() : NOT_TRACKING,
                    data -> compatibleAugments = unpackCompatibility(data)));
        }

        public ItemStack part(int slot) {
            return parts[slot];
        }

        /** Mekanism upgrades this machine takes, in their native order. */
        public List<Upgrade> upgrades() {
            return Arrays.stream(Upgrade.values()).filter(type -> acceptsUpgrade(machine, type)).toList();
        }

        public int installed(Upgrade upgrade) {
            return machine.getComponent().getUpgrades(upgrade);
        }

        public void openedFromPort(BlockPos position) {
            accessPort = position.immutable();
        }

        public boolean showTab() {
            return showParts() || !upgrades().isEmpty();
        }

        /** Installed parts stay reachable when the server no longer allows new ones. */
        public boolean showParts() {
            return !preview.recoveryOnly() || Arrays.stream(parts).anyMatch(stack -> !stack.isEmpty());
        }

        public boolean usable(int slot) {
            return !preview.recoveryOnly() && (slot >= SPEED_PART ? speed.supported()
                    : slot == EJECTION_PART ? preview.ejectionSocket() : preview.sockets() >= slot);
        }

        public boolean active(int slot) {
            return slot == 0 || slot >= SPEED_PART ? usable(slot) : usable(slot) && (preview.activeMask() & 1 << (slot - 1)) != 0;
        }

        public MachineAugmentPreview preview() {
            return preview;
        }

        public MachineSpeedPreview speed() {
            return speed;
        }

        @Nullable
        public List<CompatibleAugment> compatibleAugments() {
            return compatibleAugments;
        }

        public void clearCompatibility() {
            compatibleAugments = null;
        }

        private byte[] packCompatibility() {
            var entries = catalogue.entries();
            if (entries != lastSent) {
                var buffer = Unpooled.buffer();
                try {
                    COMPATIBILITY_CODEC.encode(buffer, entries);
                    encodedCompatibility = ByteBufUtil.getBytes(buffer);
                    lastSent = entries;
                } finally {
                    buffer.release();
                }
            }
            return encodedCompatibility;
        }

        @Nullable
        private static List<CompatibleAugment> unpackCompatibility(byte[] data) {
            if (data.length == 0) {
                return null;
            }
            var buffer = Unpooled.wrappedBuffer(data);
            try {
                return List.copyOf(COMPATIBILITY_CODEC.decode(buffer));
            } finally {
                buffer.release();
            }
        }
    }

    public record CompatibilityPage(int menuId, boolean open) implements CustomPacketPayload {
        public static final Type<CompatibilityPage> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, "machine_augment_compatibility"));
        private static final StreamCodec<ByteBuf, CompatibilityPage> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, CompatibilityPage::menuId,
                ByteBufCodecs.BOOL, CompatibilityPage::open,
                CompatibilityPage::new
        );

        @Override
        public Type<CompatibilityPage> type() {
            return TYPE;
        }
    }

    /** A single click (right button) moves one item, or opens the filter when the cursor is empty. */
    public record PartClick(int menuId, int slot, boolean single) implements CustomPacketPayload {
        public static final Type<PartClick> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, "machine_part_click"));
        private static final StreamCodec<ByteBuf, PartClick> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, PartClick::menuId,
                ByteBufCodecs.VAR_INT, PartClick::slot,
                ByteBufCodecs.BOOL, PartClick::single,
                PartClick::new);

        @Override
        public Type<PartClick> type() {
            return TYPE;
        }
    }

    /** A shift-click on an installed part. */
    public record PartTake(int menuId, int slot) implements CustomPacketPayload {
        public static final Type<PartTake> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, "machine_part_take"));
        private static final StreamCodec<ByteBuf, PartTake> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, PartTake::menuId,
                ByteBufCodecs.VAR_INT, PartTake::slot,
                PartTake::new);

        @Override
        public Type<PartTake> type() {
            return TYPE;
        }
    }

    public record SortToggle(int menuId) implements CustomPacketPayload {
        public static final Type<SortToggle> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, "factory_sort_toggle"));
        private static final StreamCodec<ByteBuf, SortToggle> CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_INT, SortToggle::menuId, SortToggle::new);

        @Override
        public Type<SortToggle> type() {
            return TYPE;
        }
    }
}
