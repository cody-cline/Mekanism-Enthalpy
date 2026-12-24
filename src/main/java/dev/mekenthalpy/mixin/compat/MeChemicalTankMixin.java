package dev.mekenthalpy.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.mekenthalpy.integration.mekanism.AugmentableChemicalTank;
import dev.mekenthalpy.integration.mekanism.MekanismMachineSupport;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import mekanism.api.AutomationType;
import mekanism.api.IContentsListener;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.IChemicalTank;
import mekanism.api.chemical.attribute.ChemicalAttributeValidator;
import mekanism.api.functions.ConstantPredicates;
import mekanism.common.tile.base.TileEntityMekanism;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Preserve each native input, attribute and side predicate while constructing an expandable process tank. */
@Pseudo
@Mixin(targets = {
        "mekanism.common.tile.machine.TileEntityAntiprotonicNucleosynthesizer",
        "mekanism.common.tile.machine.TileEntityChemicalCrystallizer",
        "mekanism.common.tile.machine.TileEntityChemicalDissolutionChamber",
        "mekanism.common.tile.machine.TileEntityChemicalInfuser",
        "mekanism.common.tile.machine.TileEntityChemicalOxidizer",
        "mekanism.common.tile.machine.TileEntityChemicalWasher",
        "fr.iglee42.evolvedmekanism.tiles.machine.TileEntityChemixer",
        "mekanism.common.tile.machine.TileEntityElectrolyticSeparator",
        "mekanism.common.tile.machine.TileEntityIsotopicCentrifuge",
        "com.jerry.meklm.common.tile.machine.TileEntityLargeAntiprotonicNucleosynthesizer",
        "com.jerry.meklm.common.tile.machine.TileEntityLargeChemicalInfuser",
        "com.jerry.meklm.common.tile.machine.TileEntityLargeElectrolyticSeparator",
        "com.jerry.meklm.common.tile.machine.TileEntityLargeRotaryCondensentrator",
        "com.jerry.meklm.common.tile.machine.TileEntityLargeSolarNeutronActivator",
        "mekanism.common.tile.machine.TileEntityPaintingMachine",
        "mekanism.common.tile.machine.TileEntityPigmentExtractor",
        "mekanism.common.tile.machine.TileEntityPigmentMixer",
        "com.jerry.mekmm.common.tile.machine.TileEntityPlantingStation",
        "mekanism.common.tile.machine.TileEntityPressurizedReactionChamber",
        "mekanism.common.tile.machine.TileEntityRotaryCondensentrator",
        "mekanism.common.tile.machine.TileEntitySolarNeutronActivator"
}, remap = false)
abstract class MeChemicalTankMixin {
    @WrapOperation(method = "getInitialChemicalTanks", require = 0, at = @At(value = "INVOKE",
            target = "Lmekanism/api/chemical/BasicChemicalTank;inputModern(JLjava/util/function/Predicate;Ljava/util/function/Predicate;Lmekanism/api/IContentsListener;)Lmekanism/api/chemical/IChemicalTank;"))
    private IChemicalTank mekenthalpy$meInput(long capacity, Predicate<ChemicalStack> insert, Predicate<ChemicalStack> validator,
            IContentsListener listener, Operation<IChemicalTank> original) {
        var host = (TileEntityMekanism) (Object) this;
        if (!MekanismMachineSupport.hasProcessTanks(host)) return original.call(capacity, insert, validator, listener);
        return new AugmentableChemicalTank(host, capacity, ConstantPredicates.notExternal(), (stack, automation) -> insert.test(stack), validator, listener);
    }

    @WrapOperation(method = "getInitialChemicalTanks", require = 0, at = @At(value = "INVOKE",
            target = "Lmekanism/api/chemical/BasicChemicalTank;inputModern(JLjava/util/function/Predicate;Lmekanism/api/IContentsListener;)Lmekanism/api/chemical/IChemicalTank;"))
    private IChemicalTank mekenthalpy$meSimpleInput(long capacity, Predicate<ChemicalStack> validator, IContentsListener listener,
            Operation<IChemicalTank> original) {
        var host = (TileEntityMekanism) (Object) this;
        if (!MekanismMachineSupport.hasProcessTanks(host)) return original.call(capacity, validator, listener);
        return new AugmentableChemicalTank(host, capacity, ConstantPredicates.notExternal(), ConstantPredicates.alwaysTrueBi(), validator, listener);
    }

    @WrapOperation(method = "getInitialChemicalTanks", require = 0, at = @At(value = "INVOKE",
            target = "Lmekanism/api/chemical/BasicChemicalTank;output(JLmekanism/api/IContentsListener;)Lmekanism/api/chemical/IChemicalTank;"))
    private IChemicalTank mekenthalpy$meOutput(long capacity, IContentsListener listener, Operation<IChemicalTank> original) {
        var host = (TileEntityMekanism) (Object) this;
        if (!MekanismMachineSupport.hasProcessTanks(host)) return original.call(capacity, listener);
        return new AugmentableChemicalTank(host, capacity, ConstantPredicates.alwaysTrueBi(), ConstantPredicates.internalOnly(),
                ConstantPredicates.alwaysTrue(), ChemicalAttributeValidator.ALWAYS_ALLOW, listener);
    }

    @WrapOperation(method = "getInitialChemicalTanks", require = 0, at = @At(value = "INVOKE",
            target = "Lmekanism/api/chemical/BasicChemicalTank;createModern(JLjava/util/function/BiPredicate;Ljava/util/function/BiPredicate;Ljava/util/function/Predicate;Lmekanism/api/IContentsListener;)Lmekanism/api/chemical/IChemicalTank;"))
    private IChemicalTank mekenthalpy$meChemical(long capacity, BiPredicate<ChemicalStack, AutomationType> extract,
            BiPredicate<ChemicalStack, AutomationType> insert, Predicate<ChemicalStack> validator, IContentsListener listener,
            Operation<IChemicalTank> original) {
        var host = (TileEntityMekanism) (Object) this;
        return MekanismMachineSupport.hasProcessTanks(host) ? new AugmentableChemicalTank(host, capacity, extract, insert, validator, listener)
                : original.call(capacity, extract, insert, validator, listener);
    }

    @WrapOperation(method = "getInitialChemicalTanks", require = 0, at = @At(value = "INVOKE",
            target = "Lmekanism/api/chemical/BasicChemicalTank;createModern(JLjava/util/function/BiPredicate;Ljava/util/function/BiPredicate;Ljava/util/function/Predicate;Lmekanism/api/chemical/attribute/ChemicalAttributeValidator;Lmekanism/api/IContentsListener;)Lmekanism/api/chemical/IChemicalTank;"))
    private IChemicalTank mekenthalpy$meChemicalAttributes(long capacity, BiPredicate<ChemicalStack, AutomationType> extract,
            BiPredicate<ChemicalStack, AutomationType> insert, Predicate<ChemicalStack> validator, ChemicalAttributeValidator attributes,
            IContentsListener listener, Operation<IChemicalTank> original) {
        var host = (TileEntityMekanism) (Object) this;
        return MekanismMachineSupport.hasProcessTanks(host) ? new AugmentableChemicalTank(host, capacity, extract, insert, validator,
                attributes == null ? ChemicalAttributeValidator.DEFAULT : attributes, listener)
                : original.call(capacity, extract, insert, validator, attributes, listener);
    }
}
