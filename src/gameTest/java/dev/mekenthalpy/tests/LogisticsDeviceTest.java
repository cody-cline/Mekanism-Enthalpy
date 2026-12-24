package dev.mekenthalpy.tests;

import dev.mekenthalpy.fluid.ExperienceFluid;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.CollectorTile;
import dev.mekenthalpy.machine.LogisticsDeviceBlocks;
import dev.mekenthalpy.machine.NullifierTile;
import dev.mekenthalpy.menu.UtilityDeviceMenu;
import dev.mekenthalpy.mixin.ExperienceOrbAccessor;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.UUID;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.RelativeSide;
import mekanism.common.content.blocktype.FactoryType;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tier.FactoryTier;
import mekanism.common.tile.TileEntityFluidTank;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.factory.TileEntityFactory;
import mekanism.common.tile.interfaces.IRedstoneControl.RedstoneControl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class LogisticsDeviceTest {
    @GameTest(template = "phase2", batch = "vacuumBackpressure", timeoutTicks = 90)
    public static void exactFiltersAndBackpressurePreserveTheGroundRemainder(GameTestHelper test) {
        var world = test.getLevel();
        var pos = origin(test, 16);
        var tile = (CollectorTile) place(world, pos, LogisticsDeviceBlocks.COLLECTOR.get());
        var label = new ItemStack(Items.DIAMOND, 3);
        label.set(DataComponents.CUSTOM_NAME, Component.literal("Keep marked samples"));
        tile.setFilterItem(0, label);
        tile.toggleFilterMode(1);
        tile.toggleFilterMode(4);
        var slots = tile.getInventorySlots(null);
        for (var slot : slots) {
            slot.setStack(new ItemStack(Items.STONE, 64));
        }
        slots.getFirst().setStack(label.copyWithCount(63));
        var marked = drop(world, pos.east(), label);
        var regular = drop(world, pos.west(), new ItemStack(Items.DIAMOND, 2));
        var reserved = drop(world, pos.north(), label.copyWithCount(4));
        reserved.setTarget(UUID.randomUUID());
        var protectedDrop = drop(world, pos.south(), label.copyWithCount(5));
        protectedDrop.getPersistentData().putBoolean("PreventRemoteMovement", true);
        test.runAfterDelay(26, () -> {
            test.assertTrue(slots.getFirst().getCount() == 64 && marked.isAlive() && marked.getItem().getCount() == 2
                            && regular.getItem().getCount() == 2 && reserved.getItem().getCount() == 4
                            && protectedDrop.getItem().getCount() == 5,
                    "One free place accepts only one matching item while all other ground quantities remain intact");
            var loaded = (CollectorTile) reload(world, tile);
            test.assertTrue(loaded.filterFlags() == 5 && loaded.filterItem(0).getCount() == 1
                            && loaded.accepts(label) && !loaded.accepts(new ItemStack(Items.DIAMOND)),
                    "Reload must preserve a non-physical one-item filter sample and component comparison");
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "vacuumPulse", timeoutTicks = 140)
    public static void aSingleRedstonePulseCatchesAtExpandedRangeAndUsesTheRealTransporter(GameTestHelper test) {
        var world = test.getLevel();
        var pos = origin(test, 24);
        var tile = (CollectorTile) place(world, pos, LogisticsDeviceBlocks.COLLECTOR.get());
        world.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        tile.setControlType(RedstoneControl.HIGH);
        var ground = drop(world, pos.east(5), new ItemStack(Items.IRON_INGOT, 7));
        world.setBlockAndUpdate(pos.south(), MekanismBlocks.BASIC_LOGISTICAL_TRANSPORTER.get().defaultBlockState());
        world.setBlockAndUpdate(pos.south(2), Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity) world.getBlockEntity(pos.south(2));
        test.assertTrue(MachineUpgrades.installComponent(tile, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack())
                        == MachineUpgrades.InstallResult.INSTALLED
                        && MachineUpgrades.installAugment(tile, 0, EnthalpyItems.RADIAL_ENHANCEMENT_AUGMENT.toStack())
                        == MachineUpgrades.InstallResult.INSTALLED,
                "The collector must accept its shared data-driven radius specialization");
        test.runAfterDelay(12, () -> {
            test.assertTrue(ground.isAlive() && chest.isEmpty(), "HIGH mode must wait for redstone");
            world.setBlockAndUpdate(pos.below(), Blocks.REDSTONE_BLOCK.defaultBlockState());
            test.runAfterDelay(1, () -> {
                world.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
                test.assertTrue(ground.isRemoved(), "The single tick must collect from its extended range");
                test.runAfterDelay(90, () -> {
                    test.assertTrue(chest.countItem(Items.IRON_INGOT) == 7 && tile.getInventorySlots(null).stream().allMatch(slot -> slot.isEmpty()),
                            "The captured seven ingots must reach the actual MEK transporter destination");
                    test.succeed();
                });
            });
        });
    }

    @GameTest(template = "phase2", batch = "vacuumExperience", timeoutTicks = 150)
    public static void knowledgeConcentratorCollectsOnlyWholeOrbUnitsAndPipesTheirMeasuredFluid(GameTestHelper test) {
        var world = test.getLevel();
        var pos = origin(test, 32);
        var tile = (CollectorTile) place(world, pos, LogisticsDeviceBlocks.COLLECTOR.get());
        world.removeBlock(pos.east(), false);
        var point = Vec3.atCenterOf(pos.east());
        var merged = new ExperienceOrb(world, point.x, point.y, point.z, 3);
        merged.setNoGravity(true);
        merged.setDeltaMovement(Vec3.ZERO);
        var counts = (ExperienceOrbAccessor) merged;
        counts.mekenthalpy$setCount(5);
        world.addFreshEntity(merged);
        test.runAfterDelay(24, () -> {
            test.assertTrue(counts.mekenthalpy$getCount() == 5 && tile.experience().isEmpty(),
                    "Without the specialization the collector must leave the real experience entity untouched");
            test.assertTrue(MachineUpgrades.installComponent(tile, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack())
                            == MachineUpgrades.InstallResult.INSTALLED
                            && MachineUpgrades.installAugment(tile, 0, EnthalpyItems.KNOWLEDGE_CONCENTRATOR_AUGMENT.toStack())
                            == MachineUpgrades.InstallResult.INSTALLED && tile.experience().getCapacity() == 12_000,
                    "The augment and component must activate the experience collector with expanded storage");
            tile.experience().setStack(new FluidStack(ExperienceFluid.SOURCE.get(), 11_875));
            test.runAfterDelay(25, () -> {
                test.assertTrue(merged.isAlive() && counts.mekenthalpy$getCount() == 3 && tile.experience().getFluidAmount() == 11_995,
                        "125 mB free must fit two 3-XP units exactly and leave three units on the ground");
                tile.experience().extract(11_875, Action.EXECUTE, AutomationType.INTERNAL);
                MachineUpgrades.removeAugment(tile, 0);
                var side = RelativeSide.RIGHT.getDirection(tile.getDirection());
                var tankPos = pos.relative(side, 2);
                world.setBlockAndUpdate(tankPos, MekanismBlocks.BASIC_FLUID_TANK.get().defaultBlockState());
                var destination = (TileEntityFluidTank) world.getBlockEntity(tankPos);
                world.setBlockAndUpdate(pos.relative(side), MekanismBlocks.BASIC_MECHANICAL_PIPE.get().defaultBlockState());
                test.runAfterDelay(62, () -> {
                    test.assertTrue(destination.fluidTank.getFluid().is(ExperienceFluid.SOURCE.get())
                                    && destination.fluidTank.getFluidAmount() == 120 && tile.experience().isEmpty()
                                    && counts.mekenthalpy$getCount() == 3,
                            "Removal must let the existing liquid drain through a mechanical pipe without collecting any more orbs");
                    test.succeed();
                });
            });
        });
    }

    @GameTest(template = "phase2", batch = "nullifierStaging")
    public static void manualBucketsAndMenuDeletionStaySeparateFromFilteredAutomation(GameTestHelper test) {
        var world = test.getLevel();
        var pos = origin(test, 40);
        var tile = (NullifierTile) place(world, pos, LogisticsDeviceBlocks.NULLIFIER.get());
        var player = InnovationEquipmentTest.player(test);
        try {
            player.setPos(Vec3.atBottomCenterOf(pos.south()));
            var menu = UtilityDeviceMenu.nullifier(32, player.getInventory(), tile);
            player.containerMenu = menu;
            var named = new ItemStack(Items.DIAMOND, 5);
            named.set(DataComponents.CUSTOM_NAME, Component.literal("sample"));
            menu.setCarried(named);
            test.assertTrue(menu.clickMenuButton(player, UtilityDeviceMenu.ITEM_SAMPLE)
                            && menu.clickMenuButton(player, UtilityDeviceMenu.ITEM_MODE)
                            && menu.clickMenuButton(player, UtilityDeviceMenu.EXACT_MODE) && named.getCount() == 5,
                    "The real menu must install an exact ghost sample without consuming the carried stack");
            menu.setCarried(new ItemStack(Items.WATER_BUCKET));
            test.assertTrue(menu.clickMenuButton(player, UtilityDeviceMenu.FLUID_SAMPLE)
                            && menu.clickMenuButton(player, UtilityDeviceMenu.FLUID_MODE)
                            && menu.getCarried().is(Items.WATER_BUCKET) && tile.filterFluid(0).is(Fluids.WATER),
                    "A filled container must set a ghost fluid without being drained");
            menu.setCarried(ItemStack.EMPTY);
            var itemPort = world.getCapability(Capabilities.ItemHandler.BLOCK, pos, Direction.NORTH);
            var fluidPort = world.getCapability(Capabilities.FluidHandler.BLOCK, pos, Direction.NORTH);
            test.assertTrue(itemPort != null && fluidPort != null
                            && itemPort.insertItem(0, named, true).isEmpty() && itemPort.insertItem(0, named, false).isEmpty()
                            && itemPort.insertItem(0, new ItemStack(Items.DIAMOND), false).is(Items.DIAMOND)
                            && fluidPort.fill(new FluidStack(Fluids.WATER, 225), FluidAction.SIMULATE) == 225
                            && fluidPort.fill(new FluidStack(Fluids.WATER, 225), FluidAction.EXECUTE) == 225
                            && fluidPort.fill(new FluidStack(Fluids.LAVA, 225), FluidAction.EXECUTE) == 0 && !tile.hasStaging(),
                    "Automatic acceptance and rejection must follow both rules and never affect the manual staging area");
            tile.setControlType(RedstoneControl.HIGH);
            test.assertTrue(itemPort.insertItem(0, named, false) == named
                            && fluidPort.fill(new FluidStack(Fluids.WATER, 100), FluidAction.EXECUTE) == 0,
                    "Unpowered HIGH mode must refuse otherwise permitted automation");
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.LAVA_BUCKET));
            var hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0, -.49), Direction.NORTH, pos, false);
            test.assertTrue(player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit).consumesAction()
                            && tile.stagedFluid().getFluid().is(Fluids.LAVA) && tile.stagedFluid().getFluidAmount() == 1_000
                            && player.getMainHandItem().is(Items.BUCKET),
                    "A manual bucket must stage and return its container even while automation rejects lava and is paused");
            test.assertTrue(player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit).consumesAction()
                            && player.getMainHandItem().is(Items.LAVA_BUCKET) && tile.stagedFluid().isEmpty(),
                    "An empty bucket must recover the whole manually staged dose");
            test.assertTrue(player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit).consumesAction()
                            && tile.stagedFluid().getFluidAmount() == 1_000,
                    "The recovered dose can be staged again exactly once");
            tile.getInventorySlots(null).getFirst().setStack(new ItemStack(Items.EMERALD, 3));
            var loaded = (NullifierTile) reload(world, tile);
            world.setBlockEntity(loaded);
            test.assertTrue(loaded.filterFlags() == 7 && loaded.stagedFluid().getFluidAmount() == 1_000
                            && loaded.getInventorySlots(null).getFirst().getCount() == 3,
                    "Readback must retain filters and both real staged amounts before deletion");
            var settingsOnly = (NullifierTile) place(world, pos.east(2), LogisticsDeviceBlocks.NULLIFIER.get());
            settingsOnly.setConfigurationData(world.registryAccess(), player, loaded.getConfigurationData(world.registryAccess(), player));
            settingsOnly.configurationDataSet();
            test.assertTrue(settingsOnly.filterFlags() == 7 && settingsOnly.accepts(named)
                            && settingsOnly.accepts(new FluidStack(Fluids.WATER, 1)) && !settingsOnly.hasStaging(),
                    "Configuration transfer must copy the two filters without copying staged resources");
            var rebound = UtilityDeviceMenu.nullifier(33, player.getInventory(), loaded);
            player.containerMenu = rebound;
            test.assertTrue(rebound.clickMenuButton(player, UtilityDeviceMenu.DELETE_STAGING) && !loaded.hasStaging()
                            && loaded.filterFlags() == 7 && loaded.getControlType() == RedstoneControl.HIGH,
                    "Only the manual staging button erases the held contents and leaves the rules in place");
            test.succeed();
        } finally {
            player.closeContainer();
            world.getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "phase2", batch = "nullifierNativePipes", timeoutTicks = 135)
    public static void bothActualMekNetworksDisposeOfAcceptedStockWithoutTouchingStaging(GameTestHelper test) {
        var world = test.getLevel();
        var pos = origin(test, 48);
        var terminal = (NullifierTile) place(world, pos, LogisticsDeviceBlocks.NULLIFIER.get());
        terminal.setFilterItem(0, new ItemStack(Items.IRON_INGOT));
        terminal.setFilterFluid(0, new FluidStack(Fluids.WATER, 1));
        terminal.toggleFilterMode(1);
        terminal.toggleFilterMode(2);
        terminal.getInventorySlots(null).getFirst().setStack(new ItemStack(Items.EMERALD, 9));
        terminal.stagedFluid().setStack(new FluidStack(Fluids.LAVA, 700));
        configureSide(terminal, TransmissionType.FLUID, Direction.WEST, DataType.INPUT);
        var itemSource = (TileEntityFactory<?>) place(world, pos.north(2), MekanismBlocks.getFactory(FactoryTier.BASIC, FactoryType.CRUSHING).get());
        configureSide(itemSource, TransmissionType.ITEM, Direction.SOUTH, DataType.OUTPUT);
        itemSource.getConfig().getConfig(TransmissionType.ITEM).setEjecting(true);
        var stock = FactorySweepTest.slots(itemSource, DataType.OUTPUT);
        stock.get(0).setStack(new ItemStack(Items.IRON_INGOT, 13));
        stock.get(1).setStack(new ItemStack(Items.GOLD_INGOT, 4));
        world.setBlockAndUpdate(pos.north(), MekanismBlocks.BASIC_LOGISTICAL_TRANSPORTER.get().defaultBlockState());
        var fluidSource = FluidSource.place(world, pos.west(2), Direction.EAST, new FluidStack(Fluids.WATER, 2_500));
        world.setBlockAndUpdate(pos.west(), MekanismBlocks.BASIC_MECHANICAL_PIPE.get().defaultBlockState());
        test.runAfterDelay(96, () -> {
            test.assertTrue(stock.get(0).isEmpty() && stock.get(1).getCount() == 4 && fluidSource.isEmpty()
                            && terminal.getInventorySlots(null).getFirst().getCount() == 9
                            && terminal.stagedFluid().getFluid().is(Fluids.LAVA) && terminal.stagedFluid().getFluidAmount() == 700,
                    "The native lines must dispose of thirteen iron and 2500 mB water, keeping rejected gold and staged emeralds and lava");
            test.succeed();
        });
    }

    private static ItemEntity drop(ServerLevel world, BlockPos pos, ItemStack stack) {
        world.removeBlock(pos, false);
        var point = Vec3.atCenterOf(pos);
        var entity = new ItemEntity(world, point.x, point.y, point.z, stack.copy());
        entity.setNoGravity(true);
        entity.setDeltaMovement(Vec3.ZERO);
        entity.setNoPickUpDelay();
        world.addFreshEntity(entity);
        return entity;
    }

    private static void configureSide(mekanism.common.tile.prefab.TileEntityConfigurableMachine tile, TransmissionType type,
                                      Direction direction, DataType dataType) {
        var side = RelativeSide.fromDirections(tile.getDirection(), direction);
        tile.getConfig().getConfig(type).setDataType(dataType, side);
        tile.getConfig().sideChanged(type, side);
    }

    private static BlockPos origin(GameTestHelper test, int height) {
        var cell = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(cell);
        return new BlockPos(chunk.getMinBlockX() + 7, cell.getY() + height, chunk.getMinBlockZ() + 8);
    }

    private static BlockEntity place(ServerLevel world, BlockPos pos, Block block) {
        world.setBlockAndUpdate(pos, block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        return world.getBlockEntity(pos);
    }

    private static BlockEntity reload(ServerLevel world, BlockEntity tile) {
        return BlockEntity.loadStatic(tile.getBlockPos(), tile.getBlockState(), tile.saveWithFullMetadata(world.registryAccess()), world.registryAccess());
    }
}
