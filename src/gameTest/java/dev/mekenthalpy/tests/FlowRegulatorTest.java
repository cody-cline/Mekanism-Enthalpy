package dev.mekenthalpy.tests;

import dev.mekenthalpy.machine.FlowRegulatorBlocks.Variant;
import dev.mekenthalpy.machine.FlowRegulatorTile;
import dev.mekenthalpy.machine.FlowRegulatorTile.FilterDirection;
import dev.mekenthalpy.menu.UtilityDeviceMenu;
import mekanism.api.Action;
import mekanism.api.RelativeSide;
import mekanism.api.energy.IStrictEnergyHandler;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tile.TileEntityEnergyCube;
import mekanism.common.tile.TileEntityFluidTank;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.interfaces.IRedstoneControl.RedstoneControl;
import mekanism.common.tile.transmitter.TileEntityMechanicalPipe;
import mekanism.common.tile.transmitter.TileEntityUniversalCable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class FlowRegulatorTest {
    private static final BlockPos MACHINE = new BlockPos(1, 3, 1);
    private static final int ALLOW_FLUID = 1 << (UtilityDeviceMenu.FLUID_MODE - UtilityDeviceMenu.ITEM_MODE);

    @GameTest(template = "phase2", batch = "valveRedstoneBypass", timeoutTicks = 78)
    public static void valveCanBypassOnlyItsFilterWhileBothRateLimitsStayActive(GameTestHelper test) {
        var valve = place(test, Variant.FLUID, Direction.NORTH);
        var level = test.getLevel();
        var pos = valve.getBlockPos();
        valve.setControlType(RedstoneControl.HIGH);
        valve.setRate(true, 60);
        valve.setRate(false, 20);
        valve.setFilterFluid(0, new FluidStack(Fluids.WATER, 1));
        valve.toggleFilterMode(ALLOW_FLUID);
        var inlet = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, Direction.SOUTH);
        var lava = new FluidStack(Fluids.LAVA, 200);
        test.assertTrue(inlet.fill(lava, FluidAction.EXECUTE) == 0, "The original default must stop the valve without a signal");
        var player = InnovationEquipmentTest.player(test);
        try {
            player.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + 2);
            var menu = UtilityDeviceMenu.regulator(31, player.getInventory(), valve);
            player.containerMenu = menu;
            test.assertTrue(menu.clickMenuButton(player, UtilityDeviceMenu.FLOW_FILTER_BYPASS) && valve.redstoneBypassesFilter()
                            && inlet.fill(lava, FluidAction.SIMULATE) == 60 && inlet.fill(lava, FluidAction.EXECUTE) == 60
                            && inlet.fill(lava, FluidAction.EXECUTE) == 0,
                    "The menu can relax the filter without changing the same-tick input limit");
        } finally {
            player.closeContainer();
            level.getServer().getPlayerList().remove(player);
        }
        var updated = restore(test, valve);
        test.assertTrue(updated.redstoneBypassesFilter() && updated.tank().getFluidAmount() == 60,
                "Saving the alternate gate must preserve both the selected mode and existing fluid");
        level.setBlockAndUpdate(pos.above(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        var target = tank(test, pos.north(2), FluidStack.EMPTY);
        level.setBlockAndUpdate(pos.north(), MekanismBlocks.ADVANCED_MECHANICAL_PIPE.get().defaultBlockState());
        var pipe = (TileEntityMechanicalPipe) level.getBlockEntity(pos.north());
        test.runAfterDelay(8, () -> {
            var outlet = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, Direction.NORTH);
            test.assertTrue(target.fluidTank.isEmpty() && pipe.getTransmitter().getBufferWithFallback().isEmpty()
                            && updated.tank().getFluidAmount() == 60 && outlet.drain(100, FluidAction.SIMULATE).isEmpty(),
                    "A powered filter must hold the now-rejected contents of the valve");
            level.removeBlock(pos.above(), false);
            test.runAfterDelay(1, () -> {
                int exported = target.fluidTank.getFluidAmount() + pipe.getTransmitter().getBufferWithFallback().getAmount();
                test.assertTrue(exported <= 20 && exported + updated.tank().getFluidAmount() == 60,
                        "The first bypass tick must keep the 20 mB output rate and conserve resource");
                test.succeedWhen(() -> test.assertTrue(updated.tank().isEmpty() && pipe.getTransmitter().getBufferWithFallback().isEmpty()
                                && FluidStack.matches(target.fluidTank.getFluid(), new FluidStack(Fluids.LAVA, 60)),
                        "With filtering bypassed, all 60 mB must cross the same output pipe"));
            });
        });
    }

    @GameTest(template = "phase2", batch = "flowRegulators", timeoutTicks = 195)
    public static void nativeCableEnergyIsLimitedAcrossAllPortsAndConservedThroughRedstone(GameTestHelper test) {
        var limiter = place(test, Variant.ENERGY, Direction.EAST);
        var level = test.getLevel();
        var pos = limiter.getBlockPos();
        limiter.setRate(true, 100);
        limiter.setRate(false, 40);
        side(limiter, TransmissionType.ENERGY, RelativeSide.TOP, DataType.INPUT);
        side(limiter, TransmissionType.ENERGY, RelativeSide.BOTTOM, DataType.OUTPUT);
        var input = power(test, pos, Direction.WEST);
        var otherInput = power(test, pos, Direction.UP);
        var output = power(test, pos, Direction.EAST);
        var otherOutput = power(test, pos, Direction.DOWN);
        test.assertTrue(level.getRecipeManager().byKey(ResourceLocation.parse("mekenthalpy:energy_limiter")).isPresent()
                        && input.insertEnergy(120, Action.SIMULATE) == 20L && limiter.energy().getEnergy() == 0
                        && otherInput.insertEnergy(70, Action.EXECUTE) == 0L
                        && input.insertEnergy(120, Action.EXECUTE) == 90L && input.extractEnergy(10, Action.EXECUTE) == 0L
                        && output.insertEnergy(120, Action.EXECUTE) == 120L
                        && output.extractEnergy(120, Action.SIMULATE) == 40L
                        && otherOutput.extractEnergy(19, Action.EXECUTE) == 19L
                        && output.extractEnergy(120, Action.EXECUTE) == 21L && limiter.energy().getEnergy() == 60,
                "Both native input faces and both output faces must share one per-tick allowance each");

        limiter.setRate(true, 299);
        limiter.setRate(false, 137);
        limiter.setControlType(RedstoneControl.HIGH);
        var restored = restore(test, limiter);
        test.assertTrue(restored.rate(true) == 299 && restored.rate(false) == 137 && restored.energy().getEnergy() == 60
                        && restored.getControlType() == RedstoneControl.HIGH,
                "The stage must restore exact stored joules, both rates, and its redstone mode");
        var source = cube(test, pos.west(2), DataType.OUTPUT);
        var sink = cube(test, pos.east(2), DataType.INPUT);
        var inbound = cable(test, pos.west());
        var outbound = cable(test, pos.east());
        source.getEnergyContainer().setEnergy(6_000);
        test.runAfterDelay(20, () -> {
            test.assertTrue(sink.getEnergyContainer().getEnergy() == 0 && restored.energy().getEnergy() == 60
                            && source.getEnergyContainer().getEnergy() + inbound.getTransmitter().getBufferWithFallback() == 6_000,
                    "With no signal, stored power upstream and inside the limiter must stay on their own side");
            level.setBlockAndUpdate(pos.above(), Blocks.REDSTONE_BLOCK.defaultBlockState());
            test.runAfterDelay(13, () -> {
                long upstream = source.getEnergyContainer().getEnergy() + inbound.getTransmitter().getBufferWithFallback();
                long downstream = sink.getEnergyContainer().getEnergy() + outbound.getTransmitter().getBufferWithFallback();
                test.assertTrue(upstream < 6_000 && 6_000 - upstream <= 14L * 299
                                && downstream > 0 && downstream <= 14L * 137
                                && upstream + downstream + restored.energy().getEnergy() == 6_060,
                        "Measured native cable flow must obey both limits and conserve power between both networks");
                test.succeedWhen(() -> test.assertTrue(sink.getEnergyContainer().getEnergy() == 6_060
                                && restored.energy().getEnergy() == 0 && source.getEnergyContainer().getEnergy() == 0
                                && inbound.getTransmitter().getBufferWithFallback() == 0
                                && outbound.getTransmitter().getBufferWithFallback() == 0,
                        "After all cables settle, the destination must hold exactly the power put into the system"));
            });
        });
    }

    @GameTest(template = "phase2", batch = "flowRegulators", timeoutTicks = 162)
    public static void activeValveRejectsTheOtherFluidAndDeliversExactDosesIntoNativePipes(GameTestHelper test) {
        var valve = place(test, Variant.FLUID, Direction.NORTH);
        var level = test.getLevel();
        var pos = valve.getBlockPos();
        valve.setRate(true, 75);
        valve.setRate(false, 25);
        valve.setFilterFluid(0, new FluidStack(Fluids.WATER, 1));
        valve.toggleFilterMode(ALLOW_FLUID);
        side(valve, TransmissionType.FLUID, RelativeSide.LEFT, DataType.INPUT);
        var water = new FluidStack(Fluids.WATER, 100);
        var lava = new FluidStack(Fluids.LAVA, 100);
        var secondarySide = RelativeSide.LEFT.getDirection(valve.getDirection());
        var secondaryInput = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, secondarySide);
        var south = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, Direction.SOUTH);
        var north = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, Direction.NORTH);
        test.assertTrue(level.getRecipeManager().byKey(ResourceLocation.parse("mekenthalpy:fluid_valve")).isPresent()
                        && secondaryInput != null && south != null && north != null
                        && south.fill(lava, FluidAction.SIMULATE) == 0 && secondaryInput.fill(water, FluidAction.SIMULATE) == 75
                        && secondaryInput.fill(water.copyWithAmount(20), FluidAction.EXECUTE) == 20
                        && south.fill(water, FluidAction.EXECUTE) == 55 && secondaryInput.fill(water, FluidAction.EXECUTE) == 0
                        && north.fill(water, FluidAction.EXECUTE) == 0 && south.drain(25, FluidAction.EXECUTE).isEmpty()
                        && north.drain(100, FluidAction.SIMULATE).getAmount() == 25
                        && north.drain(100, FluidAction.EXECUTE).getAmount() == 25
                        && north.drain(100, FluidAction.EXECUTE).isEmpty() && valve.tank().getFluidAmount() == 50,
                "Passive calls must obey port direction, ghost filtering and pooled rates across the two inputs");

        var allowedSource = tank(test, pos.relative(secondarySide), new FluidStack(Fluids.WATER, 1_000));
        var rejectedSource = tank(test, pos.south(), new FluidStack(Fluids.LAVA, 1_000));
        var target = tank(test, pos.north(2), FluidStack.EMPTY);
        level.setBlockAndUpdate(pos.north(), MekanismBlocks.ADVANCED_MECHANICAL_PIPE.get().defaultBlockState());
        var pipe = (TileEntityMechanicalPipe) level.getBlockEntity(pos.north());
        valve.setControlType(RedstoneControl.HIGH);
        valve.togglePull();
        var restored = restore(test, valve);
        test.assertTrue(restored.pulling() && restored.rate(true) == 75 && restored.rate(false) == 25
                        && restored.tank().getFluidAmount() == 50 && restored.accepts(water) && !restored.accepts(lava),
                "Round-trip state must restore the sampled valve and buffer without adjusting existing amounts");
        test.runAfterDelay(12, () -> {
            test.assertTrue(restored.tank().getFluidAmount() == 50 && allowedSource.fluidTank.getFluidAmount() == 1_000
                            && rejectedSource.fluidTank.getFluidAmount() == 1_000 && target.fluidTank.isEmpty(),
                    "Unpowered redstone gate must block active suction and passive ejection");
            level.setBlockAndUpdate(pos.above(), Blocks.REDSTONE_BLOCK.defaultBlockState());
            test.runAfterDelay(12, () -> {
                int movedIn = 1_000 - allowedSource.fluidTank.getFluidAmount();
                int movedOut = target.fluidTank.getFluidAmount() + pipe.getTransmitter().getBufferWithFallback().getAmount();
                test.assertTrue(movedIn > 0 && movedIn <= 13 * 75 && movedOut > 0 && movedOut <= 13 * 25
                                && movedIn + 50 == movedOut + restored.tank().getFluidAmount(),
                        "The active inlet and output pipe must honor their separate budgets and preserve each mB");
                test.succeedWhen(() -> test.assertTrue(allowedSource.fluidTank.isEmpty() && restored.tank().isEmpty()
                                && pipe.getTransmitter().getBufferWithFallback().isEmpty()
                                && FluidStack.matches(target.fluidTank.getFluid(), new FluidStack(Fluids.WATER, 1_050))
                                && FluidStack.matches(rejectedSource.fluidTank.getFluid(), new FluidStack(Fluids.LAVA, 1_000)),
                        "All accepted water must arrive in the destination while every mB of lava stays in its tank"));
            });
        });
    }

    @GameTest(template = "phase2", batch = "flowRegulators", timeoutTicks = 36)
    public static void configurationMenuAndCarriedBoxesKeepSettingsAndOnlyOneResourceCopy(GameTestHelper test) {
        var valve = place(test, Variant.FLUID, Direction.NORTH);
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        try {
            var pos = valve.getBlockPos();
            player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2);
            var menu = UtilityDeviceMenu.regulator(12, player.getInventory(), valve);
            player.containerMenu = menu;
            var sample = new ItemStack(Items.WATER_BUCKET);
            menu.setCarried(sample);
            int lastSample = UtilityDeviceMenu.FLOW_FLUID_SAMPLE + 14;
            test.assertTrue(menu.clickMenuButton(player, lastSample)
                            && menu.clickMenuButton(player, UtilityDeviceMenu.FLUID_MODE)
                            && menu.clickMenuButton(player, UtilityDeviceMenu.FLOW_PULL)
                            && menu.clickMenuButton(player, UtilityDeviceMenu.flowRateButton(true, true, 1))
                            && !menu.clickMenuButton(player, lastSample + 1)
                            && !menu.clickMenuButton(player, UtilityDeviceMenu.ITEM_SAMPLE)
                            && ItemStack.matches(sample, menu.getCarried()) && valve.rate(true) == 150
                            && valve.pulling() && valve.filterFluid(14).is(Fluids.WATER) && valve.filterFluid(0).isEmpty(),
                    "The real menu must configure the fifteenth ghost sample and reject nonexistent indices");
            menu.setCarried(ItemStack.EMPTY);
            var inlet = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, Direction.SOUTH);
            var outlet = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, Direction.NORTH);
            var lava = new FluidStack(Fluids.LAVA, 40);
            test.assertTrue(inlet != null && outlet != null
                            && menu.clickMenuButton(player, UtilityDeviceMenu.FLOW_FILTER_DIRECTION)
                            && menu.clickMenuButton(player, UtilityDeviceMenu.FLOW_FILTER_DIRECTION)
                            && valve.filterDirection() == FilterDirection.OUTPUT
                            && inlet.fill(lava, FluidAction.EXECUTE) == 40
                            && outlet.drain(40, FluidAction.EXECUTE).isEmpty() && valve.tank().getFluidAmount() == 40
                            && menu.clickMenuButton(player, UtilityDeviceMenu.FLOW_FILTER_DIRECTION)
                            && inlet.fill(lava, FluidAction.EXECUTE) == 0 && outlet.drain(40, FluidAction.EXECUTE).isEmpty()
                            && menu.clickMenuButton(player, UtilityDeviceMenu.FLOW_FILTER_DIRECTION)
                            && valve.filterDirection() == FilterDirection.INPUT && inlet.fill(lava, FluidAction.EXECUTE) == 0
                            && FluidStack.matches(outlet.drain(40, FluidAction.EXECUTE), lava) && valve.tank().isEmpty(),
                    "Output-only, both and input-only must apply separately and preserve held liquid on rule changes");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        valve.tank().setStack(new FluidStack(Fluids.WATER, 600));
        var movedValve = (FlowRegulatorTile) Dismantling.dismantleAndPlace(test, valve);
        test.assertTrue(movedValve.pulling() && movedValve.rate(true) == 150 && movedValve.rate(false) == 50
                        && movedValve.filterFluid(14).is(Fluids.WATER) && movedValve.tank().getFluidAmount() == 600
                        && movedValve.filterDirection() == FilterDirection.INPUT,
                "Moving one physical valve must preserve both configuration and liquid");
        var limiter = place(test, Variant.ENERGY, Direction.EAST);
        limiter.setRate(true, 1_337);
        limiter.setRate(false, 1_001);
        limiter.energy().setEnergy(7_025);
        var movedLimiter = (FlowRegulatorTile) Dismantling.dismantleAndPlace(test, limiter);
        test.assertTrue(movedLimiter.rate(true) == 1_337 && movedLimiter.rate(false) == 1_001
                        && movedLimiter.energy().getEnergy() == 7_025,
                "Moving one physical limiter must preserve its two rates and a single copy of its energy");
        test.succeed();
    }

    private static FlowRegulatorTile place(GameTestHelper test, Variant variant, Direction direction) {
        var pos = test.absolutePos(MACHINE);
        var level = test.getLevel();
        level.setBlockAndUpdate(pos, variant.block().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, direction));
        return (FlowRegulatorTile) level.getBlockEntity(pos);
    }

    private static FlowRegulatorTile restore(GameTestHelper test, FlowRegulatorTile previous) {
        var level = test.getLevel();
        var saved = previous.saveWithFullMetadata(level.registryAccess());
        var replacement = (FlowRegulatorTile) BlockEntity.loadStatic(previous.getBlockPos(), previous.getBlockState(), saved,
                level.registryAccess());
        level.setBlockEntity(replacement);
        return replacement;
    }

    private static void side(FlowRegulatorTile tile, TransmissionType type, RelativeSide side, DataType data) {
        tile.getConfig().getConfig(type).setDataType(data, side);
        tile.getConfig().sideChanged(type, side);
    }

    private static IStrictEnergyHandler power(GameTestHelper test, BlockPos pos, Direction side) {
        var handler = test.getLevel().getCapability(mekanism.common.capabilities.Capabilities.STRICT_ENERGY.block(), pos, side);
        test.assertTrue(handler != null, "Expected a real Mekanism power port on " + side);
        return handler;
    }

    private static TileEntityEnergyCube cube(GameTestHelper test, BlockPos pos, DataType type) {
        var level = test.getLevel();
        level.setBlockAndUpdate(pos, MekanismBlocks.BASIC_ENERGY_CUBE.get().defaultBlockState());
        var cube = (TileEntityEnergyCube) level.getBlockEntity(pos);
        var config = cube.getConfig().getConfig(TransmissionType.ENERGY);
        for (var side : RelativeSide.values()) {
            config.setDataType(type, side);
            cube.getConfig().sideChanged(TransmissionType.ENERGY, side);
        }
        config.setEjecting(type == DataType.OUTPUT);
        return cube;
    }

    private static TileEntityUniversalCable cable(GameTestHelper test, BlockPos pos) {
        var level = test.getLevel();
        level.setBlockAndUpdate(pos, MekanismBlocks.ULTIMATE_UNIVERSAL_CABLE.get().defaultBlockState());
        return (TileEntityUniversalCable) level.getBlockEntity(pos);
    }

    private static TileEntityFluidTank tank(GameTestHelper test, BlockPos pos, FluidStack contents) {
        var level = test.getLevel();
        level.setBlockAndUpdate(pos, MekanismBlocks.BASIC_FLUID_TANK.get().defaultBlockState());
        var tank = (TileEntityFluidTank) level.getBlockEntity(pos);
        tank.fluidTank.setStack(contents);
        return tank;
    }
}
