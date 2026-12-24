package dev.mekenthalpy.menu;

import dev.mekenthalpy.machine.CollectorTile;
import dev.mekenthalpy.machine.FilteredDeviceTile;
import dev.mekenthalpy.machine.FlowRegulatorBlocks;
import dev.mekenthalpy.machine.FlowRegulatorTile;
import dev.mekenthalpy.machine.LogisticsDeviceBlocks;
import dev.mekenthalpy.machine.NullifierTile;
import mekanism.api.security.IBlockSecurityUtils;
import mekanism.common.inventory.container.tile.MekanismTileContainer;
import mekanism.common.registration.impl.ContainerTypeRegistryObject;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;

public final class UtilityDeviceMenu<TILE extends FilteredDeviceTile> extends MekanismTileContainer<TILE> {
    public static final int ITEM_SAMPLE = 0;
    public static final int FLUID_SAMPLE = ITEM_SAMPLE + FilteredDeviceTile.FILTER_SAMPLES;
    public static final int ITEM_MODE = FLUID_SAMPLE + FilteredDeviceTile.FILTER_SAMPLES;
    public static final int FLUID_MODE = ITEM_MODE + 1;
    public static final int EXACT_MODE = FLUID_MODE + 1;
    public static final int DELETE_STAGING = EXACT_MODE + 1;
    private static final int FLOW_RATE = DELETE_STAGING + 1;
    private static final int RATE_ACTIONS = 6;
    public static final int FLOW_PULL = FLOW_RATE + 2 * RATE_ACTIONS;
    public static final int FLOW_FILTER_DIRECTION = FLOW_PULL + 1;
    public static final int FLOW_FLUID_SAMPLE = FLOW_FILTER_DIRECTION + 1;
    public static final int FLOW_FILTER_BYPASS = FLOW_FLUID_SAMPLE + 16;

    private UtilityDeviceMenu(ContainerTypeRegistryObject<MekanismTileContainer<TILE>> type, int id, Inventory player, TILE tile) {
        super(type, id, player, tile);
    }

    public static UtilityDeviceMenu<CollectorTile> collector(int id, Inventory player, CollectorTile tile) {
        return new UtilityDeviceMenu<>(LogisticsDeviceBlocks.COLLECTOR_MENU, id, player, tile);
    }

    public static UtilityDeviceMenu<NullifierTile> nullifier(int id, Inventory player, NullifierTile tile) {
        return new UtilityDeviceMenu<>(LogisticsDeviceBlocks.NULLIFIER_MENU, id, player, tile);
    }

    public static UtilityDeviceMenu<FlowRegulatorTile> regulator(int id, Inventory player, FlowRegulatorTile tile) {
        return new UtilityDeviceMenu<>(FlowRegulatorBlocks.MENU, id, player, tile);
    }

    public static int flowRateButton(boolean input, boolean increase, int stepIndex) {
        return FLOW_RATE + (input ? 0 : RATE_ACTIONS) + 2 * stepIndex + (increase ? 1 : 0);
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        var tile = getTileEntity();
        if (!(player instanceof ServerPlayer owner) || owner.containerMenu != this || !stillValid(owner)
                || tile.isRemoved() || !IBlockSecurityUtils.INSTANCE.canAccess(owner, owner.level(), tile.getBlockPos())) {
            return false;
        }
        if (tile.hasItemFilters() && button >= ITEM_SAMPLE && button < FLUID_SAMPLE) {
            tile.setFilterItem(button - ITEM_SAMPLE, getCarried());
            return true;
        }
        if (tile.hasFluidFilters() && button >= FLUID_SAMPLE && button < ITEM_MODE) {
            return updateFluidSample(tile, button - FLUID_SAMPLE);
        }
        if (button == ITEM_MODE && tile.hasItemFilters()
                || button == EXACT_MODE && (tile.hasItemFilters() || tile.hasFluidFilters())
                || button == FLUID_MODE && tile.hasFluidFilters()) {
            tile.toggleFilterMode(1 << (button - ITEM_MODE));
            return true;
        }
        if (button == DELETE_STAGING && tile instanceof NullifierTile nullifier) {
            nullifier.deleteStaging();
            return true;
        }
        if (tile instanceof FlowRegulatorTile regulator) {
            if (button >= FLOW_RATE && button < FLOW_PULL) {
                int action = button - FLOW_RATE;
                boolean input = action < RATE_ACTIONS;
                int step = switch ((action % RATE_ACTIONS) / 2) {
                    case 0 -> 1;
                    case 1 -> 100;
                    default -> 1_000;
                };
                regulator.setRate(input, regulator.rate(input) + (action % 2 == 0 ? -step : step));
                return true;
            }
            if (!regulator.hasFluidFilters()) {
                return false;
            }
            if (button == FLOW_PULL) {
                regulator.togglePull();
                return true;
            }
            if (button == FLOW_FILTER_DIRECTION) {
                regulator.cycleFilterDirection();
                return true;
            }
            if (button == FLOW_FILTER_BYPASS) {
                regulator.toggleRedstoneBypass();
                return true;
            }
            if (button >= FLOW_FLUID_SAMPLE && button < FLOW_FLUID_SAMPLE + regulator.fluidFilterSamples()) {
                return updateFluidSample(regulator, button - FLOW_FLUID_SAMPLE);
            }
        }
        return false;
    }

    private boolean updateFluidSample(FilteredDeviceTile tile, int slot) {
        var sample = getCarried();
        if (sample.isEmpty()) {
            tile.setFilterFluid(slot, FluidStack.EMPTY);
            return true;
        }
        var handler = FluidUtil.getFluidHandler(sample.copyWithCount(1)).orElse(null);
        if (handler != null) {
            for (int tank = 0; tank < handler.getTanks(); tank++) {
                var fluid = handler.getFluidInTank(tank);
                if (!fluid.isEmpty()) {
                    tile.setFilterFluid(slot, fluid);
                    return true;
                }
            }
        }
        return false;
    }
}
