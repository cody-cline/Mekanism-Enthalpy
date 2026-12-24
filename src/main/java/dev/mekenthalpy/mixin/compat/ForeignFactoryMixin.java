package dev.mekenthalpy.mixin.compat;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.mekenthalpy.integration.mekanism.AugmentableMachineEnergy;
import dev.mekenthalpy.integration.mekanism.ForeignFactoryTiming;
import dev.mekenthalpy.integration.mekanism.LaneStats;
import java.util.List;
import mekanism.api.IContentsListener;
import mekanism.api.inventory.IInventorySlot;
import mekanism.common.capabilities.energy.MachineEnergyContainer;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.util.MekanismUtils;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = {"com.jerry.mekextras.common.tile.factory.TileEntityExtraFactory",
        "com.jerry.mekmm.common.tile.factory.TileEntityMoreMachineFactory",
        "com.jerry.mekextras.common.integration.mekmm.tile.factory.TileEntityExtraMoreMachineFactory"}, remap = false)
abstract class ForeignFactoryMixin implements ForeignFactoryTiming {
    @Shadow(remap = false) @Final protected static int BASE_TICKS_REQUIRED;
    @Shadow(remap = false) @Final public int[] progress;
    @Shadow(remap = false) @Final protected List<IInventorySlot> inputSlots;
    @Shadow(remap = false) @Final protected List<IInventorySlot> outputSlots;
    @Shadow(remap = false) public abstract int getOperationsPerTick();

    @Override
    public int mekenthalpy$baseTicks() {
        return BASE_TICKS_REQUIRED;
    }

    @Override
    public boolean mekenthalpy$hasPaidLine() {
        for (int ticks : progress) {
            if (ticks > 0) {
                return true;
            }
        }
        return false;
    }

    @Override
    public int[] mekenthalpy$progress() {
        return progress;
    }

    @Override
    public List<IInventorySlot> mekenthalpy$inputs() {
        return inputSlots;
    }

    @Override
    public List<IInventorySlot> mekenthalpy$outputs() {
        return outputSlots;
    }

    @Override
    public int mekenthalpy$operationsPerTick() {
        return getOperationsPerTick();
    }

    @WrapOperation(method = "getInitialEnergyContainers", at = @At(value = "INVOKE",
            target = "Lmekanism/common/capabilities/energy/MachineEnergyContainer;input(Lmekanism/common/tile/base/TileEntityMekanism;Lmekanism/api/IContentsListener;)Lmekanism/common/capabilities/energy/MachineEnergyContainer;"))
    private MachineEnergyContainer<?> mekenthalpy$factoryEnergy(TileEntityMekanism tile, IContentsListener listener,
            Operation<MachineEnergyContainer<?>> original) {
        return new AugmentableMachineEnergy<>(tile, listener);
    }

    @ModifyReturnValue(method = "getTicksRequired", at = @At("RETURN"))
    private int mekenthalpy$factoryTicks(int nativeTicks) {
        var tile = (TileEntityMekanism) (Object) this;
        return LaneStats.active(tile) ? LaneStats.of(tile).stats(0).processingTicks(nativeTicks) : nativeTicks;
    }

    // Mekanism Extras spreads the chemical of an item over this duration. It must be the same as the real one.
    @ModifyReturnValue(method = "getChemicalTicksRequired", at = @At("RETURN"), require = 0)
    private int mekenthalpy$chemicalTicks(int nativeTicks) {
        return mekenthalpy$factoryTicks(nativeTicks);
    }

    @ModifyReturnValue(method = "getOperationsPerTick", at = @At("RETURN"))
    private int mekenthalpy$factoryOperations(int nativeOperations) {
        var tile = (TileEntityMekanism) (Object) this;
        if (!LaneStats.active(tile)) {
            return nativeOperations;
        }
        return LaneStats.of(tile).stats(0).processingOperations(MekanismUtils.getTicksD(tile, mekenthalpy$baseTicks()), nativeOperations, mekenthalpy$nativeBatches());
    }
}
