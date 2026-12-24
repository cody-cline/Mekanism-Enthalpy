package dev.mekenthalpy.tests;

import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.EnvironmentalGeneratorBlocks.Variant;
import dev.mekenthalpy.machine.EnvironmentalGeneratorTile;
import dev.mekenthalpy.menu.MachineAugmentPreview;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.List;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.RelativeSide;
import mekanism.api.inventory.IInventorySlot;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tile.TileEntityFluidTank;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.interfaces.IRedstoneControl.RedstoneControl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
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
public final class EnvironmentalGeneratorTest {
    @GameTest(template = "phase2", batch = "aqueousConditions", timeoutTicks = 100)
    public static void onlyTwoHorizontalSourcesAndPermittedRedstoneCanGenerateWater(GameTestHelper test) {
        var tile = place(test, Variant.WATER);
        var level = test.getLevel();
        var pos = tile.getBlockPos();
        contain(level, pos.west(), pos, Blocks.WATER.defaultBlockState());
        contain(level, pos.above(), pos, Blocks.WATER.defaultBlockState());
        contain(level, pos.east(), pos, Fluids.FLOWING_WATER.getFlowing(3, false).createLegacyBlock());
        test.runAfterDelay(10, () -> {
            test.assertTrue(tile.tank().isEmpty(), "An upper source and horizontal flowing water must not qualify");
            contain(level, pos.east(), pos, Blocks.WATER.defaultBlockState());
            tile.setControlType(RedstoneControl.HIGH);
            test.runAfterDelay(6, () -> {
                test.assertTrue(tile.tank().isEmpty(), "An unpowered high-mode device must pause");
                level.setBlockAndUpdate(pos.above(), Blocks.REDSTONE_BLOCK.defaultBlockState());
                test.runAfterDelay(21, () -> {
                    test.assertTrue(tile.tank().getFluidAmount() == 4_000 && tile.tank().getFluid().is(Fluids.WATER)
                                    && level.getFluidState(pos.east()).isSource() && level.getFluidState(pos.west()).isSource(),
                            "The device fills to exactly 4,000 mB and leaves both actual world sources intact");
                    level.setBlockAndUpdate(pos.east(), Blocks.STONE.defaultBlockState());
                    var port = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, Direction.SOUTH);
                    test.assertTrue(port.fill(new FluidStack(Fluids.WATER, 250), FluidAction.EXECUTE) == 0
                                    && port.drain(1_000, FluidAction.EXECUTE).getAmount() == 1_000,
                            "The device port is extraction-only");
                    test.runAfterDelay(10, () -> {
                        test.assertTrue(tile.tank().getFluidAmount() == 3_000,
                                "Taking one source away must pause generation without deleting stored water");
                        test.succeed();
                    });
                });
            });
        });
    }

    @GameTest(template = "phase2", batch = "aqueousNativePipe", timeoutTicks = 110)
    public static void aMeteredWaterRunIsDeliveredByAMekMechanicalPipe(GameTestHelper test) {
        var tile = place(test, Variant.WATER);
        var level = test.getLevel();
        var pos = tile.getBlockPos();
        contain(level, pos.west(), pos, Blocks.WATER.defaultBlockState());
        contain(level, pos.east(), pos, Blocks.WATER.defaultBlockState());
        var control = tile.getConfig().getConfig(TransmissionType.FLUID);
        control.setEjecting(false);
        test.runAfterDelay(8, () -> {
            int made = tile.tank().getFluidAmount();
            test.assertTrue(made == 2_000, "Base water generation must yield 250 mB per tick, got " + made);
            level.setBlockAndUpdate(pos.east(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(pos.south(2), MekanismBlocks.BASIC_FLUID_TANK.get().defaultBlockState());
            var destination = (TileEntityFluidTank) level.getBlockEntity(pos.south(2));
            level.setBlockAndUpdate(pos.south(), MekanismBlocks.BASIC_MECHANICAL_PIPE.get().defaultBlockState());
            control.setEjecting(true);
            test.runAfterDelay(45, () -> {
                test.assertTrue(tile.tank().isEmpty() && destination.fluidTank.getFluid().is(Fluids.WATER)
                                && destination.fluidTank.getFluidAmount() == made,
                        "The entire batch must reach the actual MEK tank through a real mechanical pipe");
                test.succeed();
            });
        });
    }

    @GameTest(template = "phase2", batch = "aqueousCapacity", timeoutTicks = 65)
    public static void hardeningAndDiskReadbackPreserveWaterAboveReducedCapacity(GameTestHelper test) {
        var tile = place(test, Variant.WATER);
        var level = test.getLevel();
        var pos = tile.getBlockPos();
        var hardening = EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack();
        test.assertTrue(MachineUpgrades.installComponent(tile, hardening) == MachineUpgrades.InstallResult.INSTALLED
                        && tile.tank().getCapacity() == 6_000 && hardening.isEmpty(),
                "The data-driven hardening component expands the 4,000 mB tank to 6,000 mB");
        contain(level, pos.west(), pos, Blocks.WATER.defaultBlockState());
        contain(level, pos.east(), pos, Blocks.WATER.defaultBlockState());
        test.runAfterDelay(15, () -> {
            test.assertTrue(tile.tank().getFluidAmount() == 5_625, "Hardening must generate 375 mB per tick");
            var readBack = reload(test, tile);
            test.assertTrue(readBack.tank().getFluidAmount() == 5_625 && readBack.tank().getCapacity() == 6_000
                            && MachineUpgrades.removeComponent(readBack).is(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.get()),
                    "Loading must retain precisely the stored water and the component");
            test.assertTrue(readBack.tank().getCapacity() == 4_000
                            && readBack.tank().extract(250, Action.EXECUTE, AutomationType.EXTERNAL).getAmount() == 250
                            && readBack.tank().getFluidAmount() == 5_375,
                    "Lower capacity preserves excess water, including after partial extraction");
            var overfull = reload(test, readBack);
            test.assertTrue(overfull.tank().getFluidAmount() == 5_375 && overfull.tank().getCapacity() == 4_000,
                    "An over-capacity amount must remain conserved across another disk readback");
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "rockGenerationRecipes", timeoutTicks = 166)
    public static void allSixLoadedCoolantAndFoundationRecipesMatchOnThePhysicalBlocks(GameTestHelper test) {
        var tile = place(test, Variant.ROCK);
        var pos = tile.getBlockPos();
        contain(test.getLevel(), pos.west(), pos, Blocks.LAVA.defaultBlockState());
        var recipes = List.of(
                new Setup(Blocks.WATER, Blocks.STONE, Blocks.COBBLESTONE),
                new Setup(Blocks.WATER, Blocks.MAGMA_BLOCK, Blocks.STONE),
                new Setup(Blocks.BLUE_ICE, Blocks.STONE, Blocks.BLACKSTONE),
                new Setup(Blocks.BLUE_ICE, Blocks.SOUL_SOIL, Blocks.BASALT),
                new Setup(Blocks.PACKED_ICE, Blocks.STONE, Blocks.COBBLED_DEEPSLATE),
                new Setup(Blocks.PACKED_ICE, Blocks.MAGMA_BLOCK, Blocks.DEEPSLATE)
        );
        nextRecipe(test, tile, recipes, 0);
    }

    @GameTest(template = "phase2", batch = "aqueousDismantling")
    public static void anUnpoweredAccumulatorCarriesItsComponentAndExactWaterWhenDismantled(GameTestHelper test) {
        var tile = place(test, Variant.WATER);
        var level = test.getLevel();
        var pos = tile.getBlockPos();
        var player = InnovationEquipmentTest.player(test);
        try {
            test.assertTrue(MachineUpgrades.installComponent(tile, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack())
                            == MachineUpgrades.InstallResult.INSTALLED,
                    "The device must accept its integral component before dismantling");
            tile.tank().setStack(new FluidStack(Fluids.WATER, 5_235));
            var drops = Block.getDrops(tile.getBlockState(), level, pos, tile, player, new ItemStack(Items.DIAMOND_PICKAXE));
            test.assertTrue(drops.size() == 1 && drops.getFirst().is(Variant.WATER.block().asItem()),
                    "An unpowered device must produce one ordinary block drop with its contents");
            level.removeBlock(pos, false);
            level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
            var drop = drops.getFirst();
            player.setItemInHand(InteractionHand.MAIN_HAND, drop);
            var hit = new BlockHitResult(Vec3.atCenterOf(pos.below()).add(0, 0.49, 0), Direction.UP, pos.below(), false);
            test.assertTrue(((BlockItem) drop.getItem()).place(new BlockPlaceContext(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)))
                            .consumesAction(), "The actual block item must place the stored device");
            var placed = (EnvironmentalGeneratorTile) level.getBlockEntity(pos);
            test.assertTrue(placed != tile && placed.tank().getCapacity() == 6_000 && placed.tank().getFluidAmount() == 5_235
                            && MachineUpgrades.component(placed).is(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.get()),
                    "Placement must return precisely the fluid and component without requiring an energy container");
            test.succeed();
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "phase2", batch = "rockOutputBlocked", timeoutTicks = 180)
    public static void aBlockedExtruderRetainsWorkAndNeverVoidsOldOutputWhenTheRecipeChanges(GameTestHelper test) {
        var tile = place(test, Variant.ROCK);
        var level = test.getLevel();
        var pos = tile.getBlockPos();
        contain(level, pos.west(), pos, Fluids.FLOWING_LAVA.getFlowing(3, false).createLegacyBlock());
        contain(level, pos.east(), pos, Blocks.WATER.defaultBlockState());
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        test.runAfterDelay(25, () -> {
            test.assertTrue(slot(tile).isEmpty() && tile.progress() == 0, "Flowing lava must not satisfy the heat source");
            contain(level, pos.west(), pos, Blocks.LAVA.defaultBlockState());
            test.runAfterDelay(10, () -> {
                test.assertTrue(tile.progress() == 0.5 && slot(tile).isEmpty(), "Half of one 20-tick cycle must be accrued");
                slot(tile).setStack(new ItemStack(Items.COBBLESTONE, 64));
                var restored = reload(test, tile);
                level.setBlockEntity(restored);
                test.runAfterDelay(24, () -> {
                    test.assertTrue(restored.progress() == 0.5 && slot(restored).getCount() == 64,
                            "A full output slot must retain the exact half-cycle through a save and load");
                    slot(restored).setStack(ItemStack.EMPTY);
                    test.runAfterDelay(10, () -> {
                        test.assertTrue(slot(restored).getCount() == 1 && slot(restored).getStack().is(Items.COBBLESTONE),
                                "Unblocking must finish the one pending batch in ten remaining ticks");
                        level.setBlockAndUpdate(pos.below(), Blocks.MAGMA_BLOCK.defaultBlockState());
                        test.runAfterDelay(24, () -> {
                            test.assertTrue(slot(restored).getCount() == 1 && slot(restored).getStack().is(Items.COBBLESTONE),
                                    "Changing the recipe must not void the existing one cobblestone");
                            slot(restored).setStack(ItemStack.EMPTY);
                            test.runAfterDelay(20, () -> {
                                test.assertTrue(slot(restored).getCount() == 1 && slot(restored).getStack().is(Items.STONE),
                                        "After clearing the old output the new recipe should make one stone");
                                test.succeed();
                            });
                        });
                    });
                });
            });
        });
    }

    @GameTest(template = "phase2", batch = "rockNativeTransport", timeoutTicks = 155)
    public static void amplifierAndIntegralComponentDriveMekLogisticalTransport(GameTestHelper test) {
        var tile = place(test, Variant.ROCK);
        var level = test.getLevel();
        var pos = tile.getBlockPos();
        contain(level, pos.west(), pos, Blocks.LAVA.defaultBlockState());
        contain(level, pos.east(), pos, Blocks.WATER.defaultBlockState());
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        var component = EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack();
        test.assertTrue(MachineUpgrades.installComponent(tile, component) == MachineUpgrades.InstallResult.INSTALLED,
                "The extruder must accept the same device-rate component");
        test.assertTrue(MachineUpgrades.installAugment(tile, MachineUpgrades.EJECTION_SOCKET, EnthalpyItems.BULK_EJECTION_AUGMENT.toStack())
                == MachineUpgrades.InstallResult.INSTALLED && MachineUpgrades.bulkEjection(tile).isPresent(), "Use the real bulk ejector on the extruder outlet");
        AddonPowerTest.amplify(test, tile, 0, EnthalpyItems.MACHINE_SPEED_AUGMENT.toStack());
        // A 20-tick block needs 20,000 work. The component gives x1.5 and the amplifier x2.
        int batch = Math.ceilDiv(20_000, 3_000);
        level.setBlockAndUpdate(pos.south(), MekanismBlocks.BASIC_LOGISTICAL_TRANSPORTER.get().defaultBlockState());
        level.setBlockAndUpdate(pos.south(2), Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity) level.getBlockEntity(pos.south(2));
        test.runAfterDelay(batch * 2, () -> {
            tile.setControlType(RedstoneControl.HIGH);
            test.runAfterDelay(100, () -> {
                test.assertTrue(chest.countItem(Items.COBBLESTONE) == 2 && slot(tile).isEmpty()
                                && level.getFluidState(pos.west()).isSource(),
                        "Exactly two completed upgraded batches must arrive through the real MEK transporter");
                test.succeed();
            });
        });
    }

    @GameTest(template = "phase2", batch = "multiSourcePipe", timeoutTicks = 125)
    public static void boostedWaterCanLeaveThroughAVerticalMechanicalPipe(GameTestHelper test) {
        var tile = place(test, Variant.WATER);
        var level = test.getLevel();
        var pos = tile.getBlockPos();
        tile.setControlType(RedstoneControl.HIGH);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            contain(level, pos.relative(side), pos, Blocks.WATER.defaultBlockState());
        }
        test.assertTrue(MachineUpgrades.installComponent(tile, EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT.toStack())
                == MachineUpgrades.InstallResult.INSTALLED
                && MachineUpgrades.installAugment(tile, 0, EnthalpyItems.MULTI_SOURCE_AUGMENT.toStack()) == MachineUpgrades.InstallResult.INSTALLED,
                "Enable 1,500 mB/t");
        var config = tile.getConfig().getConfig(TransmissionType.FLUID);
        config.setDataType(DataType.OUTPUT, RelativeSide.TOP);
        tile.getConfig().sideChanged(TransmissionType.FLUID, RelativeSide.TOP);
        level.setBlockAndUpdate(pos.above(2), MekanismBlocks.ULTIMATE_FLUID_TANK.get().defaultBlockState());
        var destination = (TileEntityFluidTank) level.getBlockEntity(pos.above(2));
        level.setBlockAndUpdate(pos.above(), MekanismBlocks.ULTIMATE_MECHANICAL_PIPE.get().defaultBlockState());
        test.runAfterDelay(12, () -> {
            test.assertTrue(tile.tank().isEmpty(), "No banked water while redstone stopped");
            tile.setControlType(RedstoneControl.DISABLED);
            test.runAfterDelay(20, () -> {
                tile.setControlType(RedstoneControl.HIGH);
                int held = tile.tank().getFluidAmount();
                test.assertTrue(held <= 3_000, "The original outlet cap must not choke a boosted water line, held " + held);
                test.runAfterDelay(35, () -> {
                    test.assertTrue(tile.tank().isEmpty() && destination.fluidTank.getFluidAmount() == 30_000,
                            "20 ticks must deliver 30,000 mB to the actual MEK tank, got " + destination.fluidTank.getFluidAmount());
                    test.succeed();
                });
            });
        });
    }

    @GameTest(template = "phase2", batch = "multiSourceWater", timeoutTicks = 90)
    public static void thirdAndFourthSourcesChangeRealRateAndPreserveFractionOnReload(GameTestHelper test) {
        var tile = place(test, Variant.WATER);
        var level = test.getLevel();
        var pos = tile.getBlockPos();
        tile.getConfig().getConfig(TransmissionType.FLUID).setEjecting(false);
        contain(level, pos.west(), pos, Blocks.WATER.defaultBlockState());
        contain(level, pos.east(), pos, Blocks.WATER.defaultBlockState());
        contain(level, pos.above(), pos, Blocks.WATER.defaultBlockState());
        test.assertTrue(MachineUpgrades.installComponent(tile, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack()) == MachineUpgrades.InstallResult.INSTALLED
                && MachineUpgrades.installAugment(tile, 0, EnthalpyItems.MULTI_SOURCE_AUGMENT.toStack()) == MachineUpgrades.InstallResult.INSTALLED,
                "The accumulator accepts the new source augment");
        var preview = MachineAugmentPreview.capture(tile);
        test.assertTrue(preview.standbyMask() == 1 && preview.activeMask() == 0 && preview.capacity() == 1500
                && !preview.ejectionSocket(), "Only the horizontal sources count. Do not expose an item ejector on a water-only device.");
        test.runAfterDelay(4, () -> {
            test.assertTrue(tile.tank().getFluidAmount() == 1500, "Two sources keep 375 mB/t");
            contain(level, pos.north(), pos, Blocks.WATER.defaultBlockState());
            test.runAfterDelay(1, () -> {
                test.assertTrue(tile.tank().getFluidAmount() == 2062 && MachineAugmentPreview.capture(tile).capacity() == 2250,
                        "The third source must add 562.5 mB per tick");
                var restored = reload(test, tile);
                level.setBlockEntity(restored);
                test.runAfterDelay(1, () -> {
                    test.assertTrue(restored.tank().getFluidAmount() == 2625, "Persist the fractional half mB across NBT");
                    contain(level, pos.south(), pos, Blocks.WATER.defaultBlockState());
                    test.runAfterDelay(3, () -> {
                        test.assertTrue(restored.tank().getFluidAmount() == 4875 && MachineAugmentPreview.capture(restored).capacity() == 3000,
                                "Four sources supply 750 mB/t");
                        level.setBlockAndUpdate(pos.north(), Blocks.STONE.defaultBlockState());
                        level.setBlockAndUpdate(pos.south(), Blocks.STONE.defaultBlockState());
                        test.runAfterDelay(2, () -> {
                            test.assertTrue(restored.tank().getFluidAmount() == 5625 && MachineAugmentPreview.capture(restored).standbyMask() == 1,
                                    "Removing extra sources must not keep the accelerated rate");
                            MachineUpgrades.removeAugment(restored, 0);
                            test.assertTrue(MachineUpgrades.installAugment(restored, 0, EnthalpyItems.FLUID_CAPACITY_AUGMENT.toStack())
                                    == MachineUpgrades.InstallResult.INSTALLED && restored.tank().getCapacity() == 9000
                                    && MachineAugmentPreview.capture(restored).usage() == 2250, "4,000 x 1.5 x 1.5 at both ends");
                            restored.tank().setStack(new FluidStack(Fluids.WATER, 8500));
                            MachineUpgrades.removeAugment(restored, 0);
                            var saved = reload(test, restored);
                            test.assertTrue(saved.tank().getCapacity() == 6000 && saved.tank().getFluidAmount() == 8500,
                                    "Shrinking the device must preserve stored water");
                            test.succeed();
                        });
                    });
                });
            });
        });
    }

    @GameTest(template = "phase2", batch = "fractionalRock", timeoutTicks = 100)
    public static void rockPreservesItsFractionWithoutTheSourceAugment(GameTestHelper test) {
        var tile = place(test, Variant.ROCK);
        var world = test.getLevel();
        var pos = tile.getBlockPos();
        tile.getConfig().getConfig(TransmissionType.ITEM).setEjecting(false);
        contain(world, pos.west(), pos, Blocks.LAVA.defaultBlockState());
        contain(world, pos.east(), pos, Blocks.WATER.defaultBlockState());
        world.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        AddonPowerTest.amplify(test, tile, 0, EnthalpyItems.SOUL_INFUSED_FLUX_LINKAGE_AMPLIFIER.toStack());
        // 2,100 of the 20,000 work per tick, so the 10th tick leaves 1,000 over.
        int ticks = 10;
        test.runAfterDelay(ticks - 1, () -> {
            test.assertTrue(slot(tile).isEmpty() && tile.progress() > 0, "No premature block");
            var restored = reload(test, tile);
            world.setBlockEntity(restored);
            test.runAfterDelay(1, () -> {
                test.assertTrue(slot(restored).getCount() == 1 && restored.progress() == 1_000 / 20_000D,
                        "Finish on the exact tick and keep the excess even after a save");
                for (int slot = 1; slot < MachineUpgrades.SPEED_SOCKETS; slot++) {
                    AddonPowerTest.amplify(test, restored, slot, EnthalpyItems.STELLAR_FLUX_LINKAGE_AMPLIFIER.toStack());
                }
                test.assertTrue(MachineUpgrades.installComponent(restored, EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT.toStack())
                        == MachineUpgrades.InstallResult.INSTALLED, "Maximal integral tier");
                test.runAfterDelay(2, () -> {
                    test.assertTrue(slot(restored).getCount() == 3 && restored.progress() == 9_600 / 20_000D,
                            "Two ticks at 3 x 8.1 produce two blocks without extra lava");
                    test.succeed();
                });
            });
        });
    }

    @GameTest(template = "phase2", batch = "multiSourceRock", timeoutTicks = 100)
    public static void boostedRockSupportsMultipleBatchesAndNeverStoresBlockedProduction(GameTestHelper test) {
        var tile = place(test, Variant.ROCK);
        var world = test.getLevel();
        var pos = tile.getBlockPos();
        var config = tile.getConfig().getConfig(TransmissionType.ITEM);
        config.setEjecting(false);
        contain(world, pos.west(), pos, Blocks.LAVA.defaultBlockState());
        contain(world, pos.east(), pos, Blocks.PACKED_ICE.defaultBlockState());
        contain(world, pos.north(), pos, Blocks.LAVA.defaultBlockState());
        contain(world, pos.south(), pos, Blocks.LAVA.defaultBlockState());
        world.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        AddonPowerTest.fillSpeedSlots(test, tile);
        test.assertTrue(MachineUpgrades.installComponent(tile, EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT.toStack()) == MachineUpgrades.InstallResult.INSTALLED
                && MachineUpgrades.installAugment(tile, 0, EnthalpyItems.MULTI_SOURCE_AUGMENT.toStack()) == MachineUpgrades.InstallResult.INSTALLED
                && MachineUpgrades.installAugment(tile, 1, EnthalpyItems.MULTI_SOURCE_AUGMENT.toStack()) == MachineUpgrades.InstallResult.INSTALL_LIMIT
                && MachineUpgrades.installAugment(tile, 1, EnthalpyItems.FLUID_CAPACITY_AUGMENT.toStack()) == MachineUpgrades.InstallResult.WRONG_MACHINE
                && MachineUpgrades.installAugment(tile, MachineUpgrades.EJECTION_SOCKET, EnthalpyItems.BULK_EJECTION_AUGMENT.toStack())
                    == MachineUpgrades.InstallResult.INSTALLED, "Only eligible upgrades can coexist in their respective slots");
        int ejectBit = 1 << MachineUpgrades.EJECTION_SOCKET;
        test.assertTrue(MachineAugmentPreview.capture(tile).standbyMask() == ejectBit,
                "The bulk ejector should show standby while item auto-ejection is off");
        config.setEjecting(true);
        for (var side : RelativeSide.values()) config.setDataType(DataType.NONE, side);
        test.assertTrue(MachineAugmentPreview.capture(tile).standbyMask() == ejectBit, "Auto-eject also needs an output side");
        config.setDataType(DataType.OUTPUT, RelativeSide.BACK);
        test.assertTrue(MachineAugmentPreview.capture(tile).activeMask() == (1 | ejectBit)
                && MachineAugmentPreview.capture(tile).capacity() == 6_000
                && MachineUpgrades.bulkEjection(tile).isPresent(), "Two extra sources double the 3x environmental device rate");
        int expected = 6 * 13 / 20;
        test.runAfterDelay(1, () -> {
            test.assertTrue(slot(tile).getStack().is(Items.COBBLED_DEEPSLATE) && slot(tile).getCount() == expected,
                    "Charge speed, integral and source bonuses at their actual tick rate");
            slot(tile).setStack(new ItemStack(Items.COBBLED_DEEPSLATE, 63));
            test.runAfterDelay(6, () -> {
                test.assertTrue(slot(tile).getCount() == 64, "Only one complete batch can still fit");
                slot(tile).setStack(ItemStack.EMPTY);
                test.runAfterDelay(1, () -> {
                    test.assertTrue(slot(tile).getCount() == expected, "Output obstruction cannot accumulate free production");
                    world.setBlockAndUpdate(pos.east(), Blocks.STONE.defaultBlockState());
                    test.runAfterDelay(4, () -> {
                        test.assertTrue(slot(tile).getCount() == expected && MachineAugmentPreview.capture(tile).standbyMask() == 1,
                                "No coolant prevents both operation and an active bonus");
                        test.succeed();
                    });
                });
            });
        });
    }

    private static EnvironmentalGeneratorTile place(GameTestHelper test, Variant variant) {
        var level = test.getLevel();
        var at = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(at);
        var pos = new BlockPos(Math.clamp(at.getX(), chunk.getMinBlockX() + 3, chunk.getMaxBlockX() - 3), at.getY(),
                Math.clamp(at.getZ(), chunk.getMinBlockZ() + 3, chunk.getMaxBlockZ() - 4));
        level.setBlockAndUpdate(pos, variant.block().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        test.assertTrue(level.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath("mekenthalpy",
                variant == Variant.WATER ? "aqueous_accumulator" : "igneous_extruder")).isPresent(), "The live crafting recipe must register");
        return (EnvironmentalGeneratorTile) level.getBlockEntity(pos);
    }

    static void contain(ServerLevel world, BlockPos cell, BlockPos machine, BlockState state) {
        for (var side : Direction.values()) {
            if (!cell.relative(side).equals(machine)) {
                world.setBlock(cell.relative(side), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        world.setBlockAndUpdate(cell, state);
    }

    private static void nextRecipe(GameTestHelper test, EnvironmentalGeneratorTile tile, List<Setup> cases, int index) {
        var level = test.getLevel();
        var pos = tile.getBlockPos();
        var setup = cases.get(index);
        slot(tile).setStack(ItemStack.EMPTY);
        contain(level, pos.east(), pos, setup.coolant().defaultBlockState());
        level.setBlockAndUpdate(pos.below(), setup.floor().defaultBlockState());
        test.runAfterDelay(20, () -> {
            test.assertTrue(slot(tile).getStack().is(setup.output().asItem()) && slot(tile).getCount() == 1
                            && level.getFluidState(pos.west()).isSource() && level.getBlockState(pos.east()).is(setup.coolant()),
                    "Expected one " + setup.output() + " while both world inputs remain, got " + slot(tile).getStack());
            if (index + 1 == cases.size()) {
                test.succeed();
            } else {
                nextRecipe(test, tile, cases, index + 1);
            }
        });
    }

    private static EnvironmentalGeneratorTile reload(GameTestHelper test, EnvironmentalGeneratorTile tile) {
        var level = test.getLevel();
        var data = tile.saveWithFullMetadata(level.registryAccess());
        var restored = (EnvironmentalGeneratorTile) BlockEntity.loadStatic(tile.getBlockPos(), tile.getBlockState(), data, level.registryAccess());
        restored.setLevel(level);
        return restored;
    }

    private static IInventorySlot slot(EnvironmentalGeneratorTile tile) {
        return tile.getInventorySlots(null).getFirst();
    }

    private record Setup(Block coolant, Block floor, Block output) {
    }
}
