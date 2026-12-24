package dev.mekenthalpy.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.mekenthalpy.integration.mekanism.AugmentableMachineEnergy;
import dev.mekenthalpy.integration.mekanism.MekanismMachineSupport;
import mekanism.api.IContentsListener;
import mekanism.common.capabilities.energy.MachineEnergyContainer;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.machine.TileEntityChemicalCrystallizer;
import mekanism.common.tile.machine.TileEntityChemicalDissolutionChamber;
import mekanism.common.tile.machine.TileEntityChemicalInfuser;
import mekanism.common.tile.machine.TileEntityChemicalOxidizer;
import mekanism.common.tile.machine.TileEntityChemicalWasher;
import mekanism.common.tile.machine.TileEntityElectricPump;
import mekanism.common.tile.machine.TileEntityFluidicPlenisher;
import mekanism.common.tile.machine.TileEntityFormulaicAssemblicator;
import mekanism.common.tile.machine.TileEntityIsotopicCentrifuge;
import mekanism.common.tile.machine.TileEntityNutritionalLiquifier;
import mekanism.common.tile.machine.TileEntityPaintingMachine;
import mekanism.common.tile.machine.TileEntityPigmentExtractor;
import mekanism.common.tile.machine.TileEntityPigmentMixer;
import mekanism.common.tile.machine.TileEntityRotaryCondensentrator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The reaction chamber and the separator keep their own containers, see AddonAdvancedFactoryEnergyMixin. */
@Mixin(value = {TileEntityChemicalCrystallizer.class, TileEntityChemicalDissolutionChamber.class, TileEntityChemicalOxidizer.class,
        TileEntityNutritionalLiquifier.class, TileEntityPigmentExtractor.class, TileEntityPaintingMachine.class,
        TileEntityChemicalInfuser.class, TileEntityChemicalWasher.class, TileEntityRotaryCondensentrator.class,
        TileEntityIsotopicCentrifuge.class, TileEntityPigmentMixer.class, TileEntityFormulaicAssemblicator.class,
        TileEntityElectricPump.class, TileEntityFluidicPlenisher.class}, remap = false)
abstract class NativeSingleEnergyMixin {
    @WrapOperation(method = "getInitialEnergyContainers", at = @At(value = "INVOKE",
            target = "Lmekanism/common/capabilities/energy/MachineEnergyContainer;input(Lmekanism/common/tile/base/TileEntityMekanism;Lmekanism/api/IContentsListener;)Lmekanism/common/capabilities/energy/MachineEnergyContainer;"))
    private MachineEnergyContainer<?> mekenthalpy$createBuffer(TileEntityMekanism tile, IContentsListener listener,
            Operation<MachineEnergyContainer<?>> original) {
        return MekanismMachineSupport.isNativeSingle(tile) ? new AugmentableMachineEnergy<>(tile, listener) : original.call(tile, listener);
    }
}
