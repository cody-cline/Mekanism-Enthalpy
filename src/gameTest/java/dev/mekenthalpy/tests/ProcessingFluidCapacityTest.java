package dev.mekenthalpy.tests;

import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.FluidTransposerBlocks.Variant;
import dev.mekenthalpy.machine.FluidTransposerTile;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import dev.mekenthalpy.upgrade.MachineUpgrades.InstallResult;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.RelativeSide;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tile.TileEntityFluidTank;
import mekanism.common.tile.transmitter.TileEntityMechanicalPipe;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class ProcessingFluidCapacityTest {
    @GameTest(template = "phase2", timeoutTicks = 210)
    public static void expandedTanksMigrateAndDrainAboveTheCurrentCapacityWithoutLosingFluid(GameTestHelper test) {
        var level = test.getLevel();
        var pos = new BlockPos(1, 1, 1);
        test.setBlock(pos, Variant.MACHINE.block());
        FluidTransposerTile single = test.getBlockEntity(pos);
        test.assertTrue(single.inputTank().getCapacity() == 8_000
                        && level.getRecipeManager().byKey(ResourceLocation.parse("mekenthalpy:fluid_capacity_augment")).isPresent(),
                "The original capacity and the new augment crafting recipe must both be available");
        test.assertTrue(MachineUpgrades.installComponent(single, EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT.toStack()) == InstallResult.INSTALLED
                        && single.inputTank().getCapacity() == 16_000
                        && MachineUpgrades.installAugment(single, 0, EnthalpyItems.FLUID_CAPACITY_AUGMENT.toStack()) == InstallResult.INSTALLED
                        && single.inputTank().getCapacity() == 24_000 && single.outputTank().getCapacity() == 24_000,
                "The component multiplier and the slot augment must stack on both tanks");
        var absolute = single.getBlockPos();
        var rear = RelativeSide.BACK.getDirection(single.getDirection());
        var inlet = level.getCapability(Capabilities.FluidHandler.BLOCK, absolute, rear);
        test.assertTrue(inlet != null && inlet.fill(water(23_500), FluidAction.EXECUTE) == 23_500,
                "A real native input must accept the expanded volume");
        single.outputTank().setStack(water(22_000));

        var player = test.makeMockServerPlayerInLevel();
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        FluidTransposerTile factory;
        try {
            player.setPos(absolute.getX() + 0.5, absolute.getY(), absolute.getZ() + 2);
            factory = FluidTransposerIntegrationTest.upgrade(test, player, single, Variant.BASIC, MekanismItems.BASIC_TIER_INSTALLER.get());
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.assertTrue(factory.lineCount() == 3 && factory.inputTank(1).getCapacity() == 24_000
                        && FluidStack.matches(factory.inputTank(0).getFluid(), water(23_500))
                        && FluidStack.matches(factory.outputTank(0).getFluid(), water(22_000))
                        && factory.inputTank(1).isEmpty() && factory.outputTank(1).isEmpty(),
                "The actual installer must preserve stored amounts and expand each factory line independently");
        MachineUpgrades.removeAugment(factory, 0);
        MachineUpgrades.removeComponent(factory);
        var saved = factory.saveWithFullMetadata(level.registryAccess());
        var restored = (FluidTransposerTile) BlockEntity.loadStatic(absolute, factory.getBlockState(), saved, level.registryAccess());
        level.setBlockEntity(restored);
        test.assertTrue(restored.inputTank(0).getCapacity() == 8_000 && restored.outputTank(0).getCapacity() == 8_000
                        && FluidStack.matches(restored.inputTank(0).getFluid(), water(23_500))
                        && FluidStack.matches(restored.outputTank(0).getFluid(), water(22_000))
                        && restored.inputTank(0).insert(water(250), Action.SIMULATE, AutomationType.EXTERNAL).getAmount() == 250
                        && restored.inputTank(0).insert(water(250), Action.EXECUTE, AutomationType.EXTERNAL).getAmount() == 250,
                "Downgrade and a saved block entity round trip must retain both over-capacity volumes and refuse new filling");
        test.assertTrue(restored.outputTank(0).shrinkStack(125, Action.SIMULATE) == 125
                        && restored.outputTank(0).getFluidAmount() == 22_000
                        && restored.outputTank(0).shrinkStack(125, Action.EXECUTE) == 125
                        && restored.outputTank(0).getFluidAmount() == 21_875
                        && FluidStack.matches(restored.inputTank(0).extract(500, Action.EXECUTE, AutomationType.INTERNAL), water(500))
                        && restored.inputTank(0).getFluidAmount() == 23_000,
                "Small drains must reduce old volumes by only the accepted amount, even while remaining above the current limit");
        var outlet = RelativeSide.RIGHT.getDirection(restored.getDirection());
        var pipePos = absolute.relative(outlet);
        var targetPos = absolute.relative(outlet, 2);
        level.setBlockAndUpdate(targetPos, MekanismBlocks.BASIC_FLUID_TANK.get().defaultBlockState());
        var target = (TileEntityFluidTank) level.getBlockEntity(targetPos);
        level.setBlockAndUpdate(pipePos, MekanismBlocks.ULTIMATE_MECHANICAL_PIPE.get().defaultBlockState());
        var pipe = (TileEntityMechanicalPipe) level.getBlockEntity(pipePos);
        restored.getConfig().getConfig(TransmissionType.FLUID).setEjecting(true);
        test.succeedWhen(() -> test.assertTrue(restored.outputTank(0).isEmpty()
                        && pipe.getTransmitter().getBufferWithFallback().isEmpty()
                        && FluidStack.matches(target.fluidTank.getFluid(), water(21_875))
                        && FluidStack.matches(restored.inputTank(0).getFluid(), water(23_000)),
                "The real output pipe must settle the remaining 21,875 mB exactly without touching the input tank"));
    }

    private static FluidStack water(int amount) {
        return new FluidStack(Fluids.WATER, amount);
    }
}
