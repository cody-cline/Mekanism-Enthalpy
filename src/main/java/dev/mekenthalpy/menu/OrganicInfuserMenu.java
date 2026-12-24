package dev.mekenthalpy.menu;

import dev.mekenthalpy.machine.FactoryGridLayout;
import dev.mekenthalpy.machine.OrganicInfuserTile;
import mekanism.common.inventory.container.tile.MekanismTileContainer;
import mekanism.common.registration.impl.ContainerTypeRegistryObject;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;

public final class OrganicInfuserMenu extends MekanismTileContainer<OrganicInfuserTile> {
    public static final int TOGGLE_RECYCLING = 0;

    public OrganicInfuserMenu(ContainerTypeRegistryObject<MekanismTileContainer<OrganicInfuserTile>> type, int id,
                              Inventory inventory, OrganicInfuserTile tile) {
        super(type, id, inventory, tile);
    }

    @Override
    protected int getInventoryXOffset() {
        return super.getInventoryXOffset() + FactoryGridLayout.ORGANIC_INFUSING.playerInventoryOffset(getTileEntity().lineCount());
    }

    @Override
    protected int getInventoryYOffset() {
        return super.getInventoryYOffset() + (getTileEntity().lineCount() > 1 ? FactoryGridLayout.ORGANIC_INFUSING.inventoryOffset : 0);
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (button != TOGGLE_RECYCLING || !(player instanceof ServerPlayer owner) || owner.containerMenu != this
                || !stillValid(owner) || !canPlayerAccess(owner)) {
            return false;
        }
        getTileEntity().setRecycling(!getTileEntity().isRecycling());
        return true;
    }
}
