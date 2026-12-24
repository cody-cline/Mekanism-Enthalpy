package dev.mekenthalpy.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.mekenthalpy.integration.mekanism.AugmentableFluidTank;
import dev.mekenthalpy.integration.mekanism.MekanismMachineSupport;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import mekanism.api.AutomationType;
import mekanism.api.IContentsListener;
import mekanism.common.capabilities.fluid.BasicFluidTank;
import mekanism.common.tile.base.TileEntityMekanism;
import net.neoforged.neoforge.fluids.FluidStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = {
        "mekanism.common.tile.machine.TileEntityChemicalWasher",
        "mekanism.common.tile.machine.TileEntityElectricPump",
        "mekanism.common.tile.machine.TileEntityElectrolyticSeparator",
        "mekanism.common.tile.machine.TileEntityFluidicPlenisher",
        "com.jerry.meklm.common.tile.machine.TileEntityLargeElectrolyticSeparator",
        "com.jerry.meklm.common.tile.machine.TileEntityLargeRotaryCondensentrator",
        "mekanism.common.tile.machine.TileEntityNutritionalLiquifier",
        "mekanism.common.tile.machine.TileEntityPressurizedReactionChamber",
        "mekanism.common.tile.machine.TileEntityRotaryCondensentrator",
        "fr.iglee42.evolvedmekanism.tiles.machine.TileEntitySolidifier",
        "fr.iglee42.evolvedmekanism.tiles.machine.TileEntityMelter"
}, remap = false)
abstract class MeFluidTankMixin {
    @WrapOperation(method = "getInitialFluidTanks", require = 0, at = @At(value = "INVOKE",
            target = "Lmekanism/common/capabilities/fluid/BasicFluidTank;input(ILjava/util/function/Predicate;Ljava/util/function/Predicate;Lmekanism/api/IContentsListener;)Lmekanism/common/capabilities/fluid/BasicFluidTank;"))
    private BasicFluidTank mekenthalpy$meFluidInput(int capacity, Predicate<FluidStack> insert, Predicate<FluidStack> validator,
            IContentsListener listener, Operation<BasicFluidTank> original) {
        var host = (TileEntityMekanism) (Object) this;
        return MekanismMachineSupport.hasProcessTanks(host) ? AugmentableFluidTank.input(host, capacity, insert, validator, listener)
                : original.call(capacity, insert, validator, listener);
    }

    @WrapOperation(method = "getInitialFluidTanks", require = 0, at = @At(value = "INVOKE",
            target = "Lmekanism/common/capabilities/fluid/BasicFluidTank;input(ILjava/util/function/Predicate;Lmekanism/api/IContentsListener;)Lmekanism/common/capabilities/fluid/BasicFluidTank;"))
    private BasicFluidTank mekenthalpy$meSimpleFluidInput(int capacity, Predicate<FluidStack> validator, IContentsListener listener,
            Operation<BasicFluidTank> original) {
        var host = (TileEntityMekanism) (Object) this;
        return MekanismMachineSupport.hasProcessTanks(host) ? AugmentableFluidTank.input(host, capacity, validator, listener)
                : original.call(capacity, validator, listener);
    }

    @WrapOperation(method = "getInitialFluidTanks", require = 0, at = @At(value = "INVOKE",
            target = "Lmekanism/common/capabilities/fluid/BasicFluidTank;output(ILmekanism/api/IContentsListener;)Lmekanism/common/capabilities/fluid/BasicFluidTank;"))
    private BasicFluidTank mekenthalpy$meFluidOutput(int capacity, IContentsListener listener, Operation<BasicFluidTank> original) {
        var host = (TileEntityMekanism) (Object) this;
        return MekanismMachineSupport.hasProcessTanks(host) ? AugmentableFluidTank.output(host, capacity, listener) : original.call(capacity, listener);
    }

    @WrapOperation(method = "getInitialFluidTanks", require = 0, at = @At(value = "INVOKE",
            target = "Lmekanism/common/capabilities/fluid/BasicFluidTank;create(ILjava/util/function/BiPredicate;Ljava/util/function/BiPredicate;Ljava/util/function/Predicate;Lmekanism/api/IContentsListener;)Lmekanism/common/capabilities/fluid/BasicFluidTank;"))
    private BasicFluidTank mekenthalpy$meFluid(int capacity, BiPredicate<FluidStack, AutomationType> extract,
            BiPredicate<FluidStack, AutomationType> insert, Predicate<FluidStack> validator, IContentsListener listener,
            Operation<BasicFluidTank> original) {
        var host = (TileEntityMekanism) (Object) this;
        return MekanismMachineSupport.hasProcessTanks(host) ? new AugmentableFluidTank(host, () -> capacity, extract, insert, validator, listener)
                : original.call(capacity, extract, insert, validator, listener);
    }
}
