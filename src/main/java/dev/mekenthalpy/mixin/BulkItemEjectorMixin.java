package dev.mekenthalpy.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.mekenthalpy.machine.EnthalpyConfigurableTile;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import mekanism.api.text.EnumColor;
import mekanism.common.content.network.transmitter.LogisticalTransporterBase;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.component.TileComponentEjector;
import mekanism.common.tile.component.config.ConfigInfo;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.component.config.slot.FluidSlotInfo;
import mekanism.common.tile.component.config.slot.ISlotInfo;
import mekanism.common.tile.component.config.slot.InventorySlotInfo;
import mekanism.common.util.InventoryUtils;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TileComponentEjector.class, remap = false)
abstract class BulkItemEjectorMixin {
    @Shadow @Final private TileEntityMekanism tile;
    @Shadow @Final private Function<LogisticalTransporterBase, EnumColor> outputColorFunction;
    @Shadow @Final private Map<TransmissionType, Map<Direction, BlockCapabilityCache<?, Direction>>> capabilityCaches;
    @Shadow private int tickDelay;
    @Unique private final long[] mekenthalpy$blockedUntil = new long[Direction.values().length];

    @Shadow private Set<Direction> getSidesForData(ConfigInfo info, Direction facing, DataType type) {
        throw new AssertionError("Mixin shadow not applied");
    }

    @Shadow private IItemHandler getHandler(Direction side) {
        throw new AssertionError("Mixin shadow not applied");
    }

    // A combined port exposes both tank groups for capabilities. The native ejector drains
    // with INTERNAL access, so its view must contain only product tanks, never incoming feed.
    @WrapOperation(method = "eject", at = @At(value = "INVOKE",
            target = "Lmekanism/common/tile/component/config/ConfigInfo;getSlotInfo(Lmekanism/common/tile/component/config/DataType;)Lmekanism/common/tile/component/config/slot/ISlotInfo;"))
    private ISlotInfo mekenthalpy$productTanksOnly(ConfigInfo config, DataType type, Operation<ISlotInfo> original) {
        var view = original.call(config, type);
        if (type == DataType.INPUT_OUTPUT && tile instanceof EnthalpyConfigurableTile && view instanceof FluidSlotInfo
                && config.getSlotInfo(DataType.OUTPUT) instanceof FluidSlotInfo output) {
            return output;
        }
        return view;
    }

    @Inject(method = "outputItems", at = @At("HEAD"), cancellable = true)
    private void mekenthalpy$ejectBatches(Direction facing, ConfigInfo info, CallbackInfo callback) {
        if (!(tile.getLevel() instanceof ServerLevel level) || !MachineUpgrades.hasInstalledParts(tile)) {
            return;
        }
        var rule = MachineUpgrades.bulkEjection(tile).orElse(null);
        if (rule == null) {
            return;
        }
        callback.cancel();

        int budget = rule.requestsPerCycle();
        int retryIn = rule.blockedTicks();
        long now = level.getGameTime();
        boolean waiting = false;
        boolean moved = false;
        for (var dataType : info.getSupportedDataTypes()) {
            if (!dataType.canOutput() || !(info.getSlotInfo(dataType) instanceof InventorySlotInfo inventory)
                    || inventory.getSlots().stream().allMatch(slot -> slot.isEmpty())) {
                continue;
            }
            waiting = true;
            for (Direction side : getSidesForData(info, facing, dataType)) {
                if (budget == 0) {
                    break;
                }
                int index = side.ordinal();
                if (mekenthalpy$blockedUntil[index] > now) {
                    retryIn = (int) Math.min(retryIn, mekenthalpy$blockedUntil[index] - now);
                    continue;
                }
                var capability = mekenthalpy$target(level, side);
                if (capability == null) {
                    mekenthalpy$blockedUntil[index] = now + rule.blockedTicks();
                    continue;
                }
                var handler = getHandler(side);
                if (handler == null) {
                    mekenthalpy$blockedUntil[index] = now + rule.blockedTicks();
                    continue;
                }
                // Build one request per outlet, then reuse its item groups as each transfer commits.
                var request = InventoryUtils.getEjectItemMap(handler, inventory.getSlots());
                while (budget > 0 && !request.isEmpty()) {
                    budget--;
                    var response = request.eject(tile, capability, 0, outputColorFunction);
                    if (response.isEmpty()) {
                        mekenthalpy$blockedUntil[index] = now + rule.blockedTicks();
                        break;
                    }
                    response.useAll();
                    moved = true;
                }
            }
            if (budget == 0) {
                break;
            }
        }
        tickDelay = moved ? 0 : (waiting ? retryIn : rule.idleTicks()) - 1;
    }

    @SuppressWarnings("unchecked")
    private IItemHandler mekenthalpy$target(ServerLevel level, Direction side) {
        var caches = capabilityCaches.computeIfAbsent(TransmissionType.ITEM, type -> new EnumMap<>(Direction.class));
        var entry = (BlockCapabilityCache<IItemHandler, Direction>) caches.computeIfAbsent(side,
                direction -> BlockCapabilityCache.create(Capabilities.ItemHandler.BLOCK, level, tile.getBlockPos().relative(direction),
                        direction.getOpposite()));
        return entry.getCapability();
    }
}
