package dev.mekenthalpy.menu;

import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.item.filter.IngressFilter;
import dev.mekenthalpy.item.filter.IngressFilterItem;
import dev.mekenthalpy.machine.WorkbenchTile;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.function.Supplier;
import mekanism.api.security.IBlockSecurityUtils;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class IngressFilterMenu extends AbstractContainerMenu {
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, Enthalpy.MOD_ID);
    public static final DeferredHolder<MenuType<?>, MenuType<IngressFilterMenu>> TYPE = MENUS.register("ingress_filter",
            () -> IMenuTypeExtension.create((id, inv, data) -> new IngressFilterMenu(id, inv, data.readVarInt(),
                    data.readBoolean(), null, ItemStack.EMPTY)));
    public static final int CLEAR = IngressFilter.SAMPLES;
    public static final int TOGGLE_LIST = CLEAR + IngressFilter.SAMPLES;
    public static final int TOGGLE_EXACT = TOGGLE_LIST + 1;

    private static final int HOTBAR_START = 28;
    private static final int PLAYER_END = HOTBAR_START + 9;
    private final Inventory inventory;
    private final int sourceIndex;
    private final boolean fluid;
    private final InstalledSource installed;
    private final SimpleContainer preview = new SimpleContainer(1);
    private ItemStack bound;

    private IngressFilterMenu(int id, Inventory inventory, int sourceIndex, boolean fluid, InstalledSource installed, ItemStack bound) {
        super(TYPE.get(), id);
        this.inventory = inventory;
        this.sourceIndex = sourceIndex;
        this.fluid = fluid;
        this.installed = installed;
        this.bound = bound;
        addSlot(new Slot(preview, 0, 146, 23) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }

            @Override
            public boolean mayPickup(Player player) {
                return false;
            }
        });
        for (int slot = 0; slot < 27; slot++) {
            addSlot(new Slot(inventory, 9 + slot, 8 + 18 * (slot % 9), 108 + 18 * (slot / 9)));
        }
        for (int slot = 0; slot < 9; slot++) {
            int hotbar = slot;
            addSlot(new Slot(inventory, hotbar, 8 + 18 * slot, 166) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return sourceIndex != hotbar;
                }

                @Override
                public boolean mayPickup(Player player) {
                    return sourceIndex != hotbar;
                }
            });
        }
        refresh();
    }

    public static void register(IEventBus bus) {
        MENUS.register(bus);
    }

    public static void openHeld(ServerPlayer player, int slot, IngressFilterItem filter, ItemStack stack) {
        open(player, slot, filter, stack, null);
    }

    static boolean openInstalled(ServerPlayer player, TileEntityMekanism tile, int slot) {
        return openInstalled(player, new InstalledSource(owner -> canEditBlock(owner, tile), () -> MachineUpgrades.augment(tile, slot),
                (expected, preset) -> MachineUpgrades.editInstalledFilter(tile, slot, expected, preset)));
    }

    public static boolean openWorkbench(ServerPlayer player, WorkbenchTile tile, int socket) {
        var workpiece = tile.filterWorkpiece(player);
        if (workpiece.isEmpty()) {
            return false;
        }
        return openInstalled(player, new InstalledSource(owner -> canEditBlock(owner, tile) && tile.filterWorkpiece(owner) == workpiece,
                () -> tile.installedPart(socket), (expected, preset) -> tile.editEquipmentFilter(player, socket, expected, preset)));
    }

    private static boolean openInstalled(ServerPlayer player, InstalledSource source) {
        if (!source.access().test(player)) {
            return false;
        }
        var stack = source.part().get();
        if (!(stack.getItem() instanceof IngressFilterItem filter)) {
            return false;
        }
        open(player, -1, filter, stack, source);
        return true;
    }

    private static void open(ServerPlayer player, int sourceIndex, IngressFilterItem filter, ItemStack stack, InstalledSource installed) {
        boolean fluid = filter.kind() == IngressFilter.Kind.FLUID;
        player.openMenu(new SimpleMenuProvider((id, inv, owner) -> new IngressFilterMenu(id, inv, sourceIndex, fluid, installed, stack),
                stack.getHoverName()), data -> {
                    data.writeVarInt(sourceIndex);
                    data.writeBoolean(fluid);
                });
    }

    private static boolean canEditBlock(Player owner, TileEntityMekanism tile) {
        var pos = tile.getBlockPos();
        var level = tile.getLevel();
        return !tile.isRemoved() && owner.level() == level && owner.canInteractWithBlock(pos, 0) && level.hasChunkAt(pos)
                && level.getBlockEntity(pos) == tile && IBlockSecurityUtils.INSTANCE.canAccess(owner, level, pos, tile);
    }

    private record InstalledSource(Predicate<Player> access, Supplier<ItemStack> part, BiPredicate<ItemStack, IngressFilter> replace) {
    }

    public IngressFilter view() {
        return IngressFilterItem.read(preview.getItem(0));
    }

    public boolean fluid() {
        return fluid;
    }

    private void refresh() {
        if (!inventory.player.level().isClientSide()) {
            preview.setItem(0, bound.copy());
        }
    }

    @Override
    public boolean stillValid(Player player) {
        if (player != inventory.player || player.isSpectator()) {
            return false;
        }
        if (player.level().isClientSide()) {
            return true;
        }
        if (installed == null) {
            return sourceIndex >= 0 && !bound.isEmpty() && inventory.getItem(sourceIndex) == bound;
        }
        return installed.access().test(player) && ItemStack.matches(installed.part().get(), bound);
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (!(player instanceof ServerPlayer owner) || owner.containerMenu != this || !stillValid(owner)
                || button < 0 || button > TOGGLE_EXACT) {
            return false;
        }
        var filter = IngressFilterItem.read(bound);
        if (button == TOGGLE_LIST || button == TOGGLE_EXACT) {
            filter = filter.withFlags(filter.flags() ^ (button == TOGGLE_LIST ? IngressFilter.ALLOW : IngressFilter.EXACT));
        } else {
            int slot = button % IngressFilter.SAMPLES;
            var sample = button >= CLEAR ? ItemStack.EMPTY : getCarried();
            if (fluid) {
                var contents = FluidUtil.getFluidContained(sample).orElse(FluidStack.EMPTY);
                if (!sample.isEmpty() && contents.isEmpty()) {
                    return false;
                }
                filter = filter.withFluid(slot, contents);
            } else {
                filter = filter.withItem(slot, sample);
            }
        }
        if (installed == null) {
            IngressFilterItem.write(bound, filter);
            inventory.setChanged();
        } else if (installed.replace().test(bound, filter)) {
            bound = installed.part().get();
        } else {
            return false;
        }
        refresh();
        return true;
    }

    @Override
    public void clicked(int slot, int button, ClickType type, Player player) {
        if (stillValid(player) && slot != 0 && (type != ClickType.SWAP || button != sourceIndex)) {
            super.clicked(slot, button, type, player);
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (!stillValid(player) || index <= 0 || index >= PLAYER_END) {
            return ItemStack.EMPTY;
        }
        var slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) {
            return ItemStack.EMPTY;
        }
        var stack = slot.getItem();
        var before = stack.copy();
        boolean moved = index < HOTBAR_START ? moveItemStackTo(stack, HOTBAR_START, PLAYER_END, false)
                : moveItemStackTo(stack, 1, HOTBAR_START, false);
        if (!moved) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.set(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return before;
    }
}
