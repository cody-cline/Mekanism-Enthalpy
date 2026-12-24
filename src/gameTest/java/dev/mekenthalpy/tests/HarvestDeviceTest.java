package dev.mekenthalpy.tests;

import dev.mekenthalpy.fluid.EnthalpyFluids;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.AquaticEntanglerTile;
import dev.mekenthalpy.machine.FluidTransposerBlocks;
import dev.mekenthalpy.machine.FluidTransposerTile;
import dev.mekenthalpy.machine.HarvestDeviceBlocks;
import dev.mekenthalpy.machine.HiveHopperTile;
import dev.mekenthalpy.recipe.FishingBaitRecipe;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import mekanism.api.RelativeSide;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.interfaces.IRedstoneControl.RedstoneControl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.loot.LootTable;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class HarvestDeviceTest {
    private static final String FISHING_WORK = "mekenthalpy_fishing_work";

    @GameTest(template = "phase2", batch = "hiveBackpressure", timeoutTicks = 110)
    public static void theHiveKeepsItsBeesAndMaturityUntilBothOutputsFit(GameTestHelper test) {
        var level = test.getLevel();
        var pos = origin(test, 96);
        var device = (HiveHopperTile) place(level, pos, HarvestDeviceBlocks.HIVE.get());
        var hive = hive(level, pos.above(), Blocks.BEE_NEST, 4);
        hive.addOccupant(EntityType.BEE.create(level));
        var slot = device.getInventorySlots(null).getFirst();
        test.runAfterDelay(10, () -> {
            test.assertTrue(honey(level, pos.above()) == 4 && slot.isEmpty() && device.tank().isEmpty(),
                    "A hive below level five cannot harvest");
            slot.setStack(new ItemStack(Items.HONEYCOMB, 63));
            level.setBlockAndUpdate(pos.above(), level.getBlockState(pos.above()).setValue(BlockStateProperties.LEVEL_HONEY, 5));
            test.runAfterDelay(10, () -> {
                test.assertTrue(honey(level, pos.above()) == 5 && slot.getCount() == 63 && device.tank().isEmpty(),
                        "One free item position cannot commit an entire two-comb batch");
                slot.setStack(ItemStack.EMPTY);
                device.tank().setStack(new FluidStack(EnthalpyFluids.HONEY.get(), 7_800));
                test.runAfterDelay(10, () -> {
                    test.assertTrue(honey(level, pos.above()) == 5 && slot.isEmpty() && device.tank().getFluidAmount() == 7_800,
                            "A tank with only 200 mB free must hold both products and the mature hive");
                    var fluid = level.getCapability(Capabilities.FluidHandler.BLOCK, pos,
                            RelativeSide.RIGHT.getDirection(device.getDirection()));
                    test.assertTrue(fluid.fill(new FluidStack(EnthalpyFluids.HONEY.get(), 25), FluidAction.EXECUTE) == 0
                                    && fluid.drain(100, FluidAction.EXECUTE).getAmount() == 100,
                            "The honey port allows withdrawal only");
                    test.runAfterDelay(13, () -> {
                        test.assertTrue(honey(level, pos.above()) == 0 && slot.getCount() == 2 && slot.getStack().is(Items.HONEYCOMB)
                                        && device.tank().getFluidAmount() == 7_950 && level.getBlockEntity(pos.above()) == hive
                                        && hive.getOccupantCount() == 1,
                                "One batch resets honey and keeps the same unemptied hive block entity");
                        test.succeed();
                    });
                });
            });
        });
    }

    @GameTest(template = "phase2", batch = "hiveNativeTransport", timeoutTicks = 155)
    public static void aMatureHiveSuppliesMekItemAndFluidPipesAndBottlesOneDose(GameTestHelper test) {
        var level = test.getLevel();
        var pos = origin(test, 104);
        var device = (HiveHopperTile) place(level, pos, HarvestDeviceBlocks.HIVE.get());
        test.assertTrue(MachineUpgrades.installComponent(device, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack())
                        == MachineUpgrades.InstallResult.INSTALLED && device.tank().getCapacity() == 12_000,
                "The hive hopper should accept its data-driven storage increase");
        test.assertTrue(MachineUpgrades.installAugment(device, 0, EnthalpyItems.FLUID_CAPACITY_AUGMENT.toStack()) == MachineUpgrades.InstallResult.INSTALLED
                        && MachineUpgrades.installAugment(device, MachineUpgrades.EJECTION_SOCKET, EnthalpyItems.BULK_EJECTION_AUGMENT.toStack())
                           == MachineUpgrades.InstallResult.INSTALLED && device.tank().getCapacity() == 18_000
                        && MachineUpgrades.bulkEjection(device).isPresent(), "Honey storage and item output must use separate sockets");
        var outlet = RelativeSide.RIGHT.getDirection(device.getDirection());
        var transposer = (FluidTransposerTile) place(level, pos.relative(outlet, 2), FluidTransposerBlocks.Variant.MACHINE.block());
        var fluid = transposer.getConfig().getConfig(TransmissionType.FLUID);
        var inlet = RelativeSide.fromDirections(transposer.getDirection(), outlet.getOpposite());
        fluid.setDataType(DataType.INPUT, inlet);
        transposer.getConfig().sideChanged(TransmissionType.FLUID, inlet);
        transposer.getInventorySlots(null).getFirst().setStack(new ItemStack(Items.GLASS_BOTTLE));
        transposer.energy().setEnergy(2_000);
        level.setBlockAndUpdate(pos.relative(outlet), MekanismBlocks.BASIC_MECHANICAL_PIPE.get().defaultBlockState());
        level.setBlockAndUpdate(pos.south(), MekanismBlocks.BASIC_LOGISTICAL_TRANSPORTER.get().defaultBlockState());
        level.setBlockAndUpdate(pos.south(2), Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity) level.getBlockEntity(pos.south(2));
        device.setControlType(RedstoneControl.HIGH);
        hive(level, pos.above(), Blocks.BEEHIVE, 5);
        test.runAfterDelay(12, () -> {
            test.assertTrue(honey(level, pos.above()) == 5 && chest.isEmpty(), "Redstone high must pause an unpowered hopper");
            level.setBlockAndUpdate(pos.below(), Blocks.REDSTONE_BLOCK.defaultBlockState());
            test.runAfterDelay(100, () -> {
                test.assertTrue(honey(level, pos.above()) == 0 && chest.countItem(Items.HONEYCOMB) == 2
                                && device.tank().isEmpty() && transposer.inputTank().isEmpty()
                                && transposer.getInventorySlots(null).get(1).getStack().is(Items.HONEY_BOTTLE)
                                && transposer.getInventorySlots(null).get(1).getCount() == 1 && transposer.energy().getEnergy() == 0,
                        "Actual pipes must carry two combs and precisely one 250 mB honey dose, got " + chest.countItem(Items.HONEYCOMB)
                                + " combs, " + device.tank().getFluid() + " held, " + transposer.inputTank().getFluid() + " received and "
                                + transposer.getInventorySlots(null).get(1).getStack() + " bottled");
                device.tank().setStack(EnthalpyFluids.HONEY.asStack(17_900));
                MachineUpgrades.removeAugment(device, 0);
                var loaded = (HiveHopperTile) BlockEntity.loadStatic(pos, device.getBlockState(),
                        device.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
                loaded.setLevel(level);
                test.assertTrue(loaded.tank().getCapacity() == 12_000 && loaded.tank().getFluidAmount() == 17_900
                        && MachineUpgrades.bulkEjection(loaded).isPresent(), "Overfilled honey and remaining ejector survive a reload");
                test.succeed();
            });
        });
    }

    @GameTest(template = "phase2", batch = "fisherSettlement", timeoutTicks = 720)
    public static void aRealCatchWaitsOnBlockedOutputAndOneBaitPaysOnceAcrossReadback(GameTestHelper test) {
        var level = test.getLevel();
        var pos = origin(test, 112);
        var tile = (AquaticEntanglerTile) place(level, pos, HarvestDeviceBlocks.FISHER.get());
        pond(level, pos);
        tile.getConfig().getConfig(TransmissionType.ITEM).setEjecting(false);
        AddonPowerTest.fillSpeedSlots(test, tile);
        test.assertTrue(MachineUpgrades.installComponent(tile, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack())
                        == MachineUpgrades.InstallResult.INSTALLED
                        && MachineUpgrades.installAugment(tile, 0, EnthalpyItems.KNOWLEDGE_CONCENTRATOR_AUGMENT.toStack())
                        == MachineUpgrades.InstallResult.INSTALLED, "The fisher should accept its device rate component and XP augment");
        var baitPort = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, RelativeSide.LEFT.getDirection(tile.getDirection()));
        test.assertTrue(baitPort != null && baitPort.insertItem(0, new ItemStack(Items.STONE), false).is(Items.STONE)
                        && baitPort.insertItem(0, new ItemStack(Items.WHEAT_SEEDS, 2), false).isEmpty(),
                "The real bait input only accepts declared baits");
        var slots = tile.getInventorySlots(null);
        for (int i = 1; i < slots.size(); i++) {
            slots.get(i).setStack(new ItemStack(Items.STONE, 64));
        }
        test.startSequence().thenWaitUntil(() -> {
            var staged = work(level, tile);
            test.assertTrue(staged.getList("pending", Tag.TAG_COMPOUND).size() == 2 && staged.contains("pending_cost"),
                    "The fully blocked device must stage both catches and the exact bait charge");
        }).thenExecute(() -> {
            test.assertTrue(slots.getFirst().getCount() == 2 && slots.get(1).getCount() == 64,
                    "A completely blocked catch does not consume bait or replace stock");
            var saved = tile.saveWithFullMetadata(level.registryAccess());
            var drops = Block.getDrops(tile.getBlockState(), level, pos, tile, null, new ItemStack(Items.DIAMOND_PICKAXE));
            test.assertTrue(drops.size() == 1 && drops.getFirst().save(level.registryAccess()) instanceof CompoundTag item
                            && item.getCompound("components").getCompound("mekenthalpy:fishing_work").equals(saved.getCompound(FISHING_WORK)),
                    "Dismantling stores the same outstanding catch and charge in one block item");
            var restored = (AquaticEntanglerTile) BlockEntity.loadStatic(pos, tile.getBlockState(), saved, level.registryAccess());
            level.setBlockEntity(restored);
            var restoredSlots = restored.getInventorySlots(null);
            test.assertTrue(restoredSlots.getFirst().getCount() == 2 && work(level, restored).equals(saved.getCompound(FISHING_WORK)),
                    "Reload must keep exactly the same pending list and charge");
            restoredSlots.get(1).setStack(ItemStack.EMPTY);
            test.runAfterDelay(4, () -> {
                test.assertTrue(restoredSlots.get(1).getStack().is(Items.SALMON) && restoredSlots.get(1).getCount() == 2
                                && restoredSlots.getFirst().getCount() == 1
                                && restored.saveWithoutMetadata(level.registryAccess()).getInt("mekenthalpy_device_experience") == 2
                                && work(level, restored).getList("pending", Tag.TAG_COMPOUND).size() == 1
                                && !work(level, restored).contains("pending_cost"),
                        "An accepted salmon stack charges one bait and keeps exactly the pending cod");
                restoredSlots.get(2).setStack(ItemStack.EMPTY);
                test.runAfterDelay(4, () -> {
                    test.assertTrue(restoredSlots.get(2).getStack().is(Items.COD) && restoredSlots.get(2).getCount() == 1
                                    && restoredSlots.getFirst().getCount() == 1 && !work(level, restored).contains("pending")
                                    && restored.saveWithoutMetadata(level.registryAccess()).getInt("mekenthalpy_device_experience") == 3,
                            "The rest unloads once without a second charge or a new draw");
                    restored.setControlType(RedstoneControl.HIGH);
                    level.setBlockAndUpdate(pos.south(), MekanismBlocks.BASIC_LOGISTICAL_TRANSPORTER.get().defaultBlockState());
                    level.setBlockAndUpdate(pos.south(2), Blocks.CHEST.defaultBlockState());
                    var chest = (ChestBlockEntity) level.getBlockEntity(pos.south(2));
                    restored.getConfig().getConfig(TransmissionType.ITEM).setEjecting(true);
                    test.runAfterDelay(110, () -> {
                        test.assertTrue(chest.countItem(Items.SALMON) == 2 && chest.countItem(Items.COD) == 1
                                        && restoredSlots.getFirst().getCount() == 1,
                                "The native transporter must deliver the same caught items without moving the bait");
                        test.succeed();
                    });
                });
            });
        });
    }

    @GameTest(template = "phase2", batch = "fisherConditions", timeoutTicks = 115, skyAccess = true)
    public static void facingWaterIsRequiredAndRealRainAcceleratesANewCycle(GameTestHelper test) {
        var level = test.getLevel();
        var pos = origin(test, 120);
        var first = (AquaticEntanglerTile) place(level, pos, HarvestDeviceBlocks.FISHER.get());
        pond(level, pos);
        level.setBlockAndUpdate(pos.north(), Blocks.STONE.defaultBlockState());
        first.getInventorySlots(null).getFirst().setStack(HarvestDeviceBlocks.AQUACHOW.toStack());
        test.runAfterDelay(22, () -> {
            test.assertTrue(first.progress() == 0, "A fishable area cannot replace the source directly in front");
            level.setBlockAndUpdate(pos.north(), Blocks.WATER.defaultBlockState());
            test.runAfterDelay(28, () -> {
                int dry = work(level, first).getInt("duration");
                test.assertTrue(dry > 240 && first.progress() > 0 && first.getInventorySlots(null).getFirst().getCount() == 1,
                        "A dry valid pond accrues work and keeps bait before sampling");
                var rainAt = pos.north(2).above(2);
                for (int y = rainAt.getY(); y <= rainAt.getY() + 18; y++) {
                    level.setBlock(new BlockPos(rainAt.getX(), y, rainAt.getZ()), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
                boolean weatherCycle = level.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE);
                level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
                level.setWeatherParameters(0, 4_800, true, false);
                level.setRainLevel(1F);
                level.removeBlock(pos, false);
                var wet = (AquaticEntanglerTile) place(level, pos, HarvestDeviceBlocks.FISHER.get());
                wet.getInventorySlots(null).getFirst().setStack(HarvestDeviceBlocks.AQUACHOW.toStack());
                test.runAfterDelay(10, () -> {
                    try {
                        int raining = work(level, wet).getInt("duration");
                        test.assertTrue(level.isRainingAt(rainAt) && raining > 0 && raining == dry / 2,
                                "Expected half the dry duration, got " + raining + " vs " + dry + ", global rain=" + level.isRaining()
                                        + ", visible sky=" + level.canSeeSky(rainAt) + ", local rain=" + level.isRainingAt(rainAt));
                        test.succeed();
                    } finally {
                        level.setWeatherParameters(20_000_000, 0, false, false);
                        level.setRainLevel(0F);
                        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(weatherCycle, level.getServer());
                    }
                });
            });
        });
    }

    @GameTest(template = "phase2", batch = "fisherBaitRules")
    public static void theRecipeManagerLoadsAllBaitRolesAndTheDeepLootTable(GameTestHelper test) {
        var level = test.getLevel();
        var manager = level.getRecipeManager();
        var normal = (FishingBaitRecipe) manager.byKey(ResourceLocation.parse("mekenthalpy:harvest/baits/aquachow")).orElseThrow().value();
        var deep = (FishingBaitRecipe) manager.byKey(ResourceLocation.parse("mekenthalpy:harvest/baits/deep_aquachow")).orElseThrow().value();
        var junk = (FishingBaitRecipe) manager.byKey(ResourceLocation.parse("mekenthalpy:harvest/baits/junk_net")).orElseThrow().value();
        test.assertTrue(normal.rolls() == 1.5F && normal.consumeChance() == 0.5F && deep.rolls() == 1.75F
                        && deep.consumeChance() == 0.4F && junk.consumeChance() == 0
                        && junk.lootTable().location().equals(ResourceLocation.withDefaultNamespace("gameplay/fishing/junk"))
                        && level.getServer().reloadableRegistries().getLootTable(deep.lootTable()) != LootTable.EMPTY,
                "The live recipes should provide different tables, output chances and bait consumption");
        test.succeed();
    }

    private static CompoundTag work(ServerLevel world, AquaticEntanglerTile tile) {
        return tile.saveWithoutMetadata(world.registryAccess()).getCompound(FISHING_WORK);
    }

    private static BlockPos origin(GameTestHelper test, int height) {
        var at = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(at);
        return new BlockPos(chunk.getMinBlockX() + 7, at.getY() + height, chunk.getMinBlockZ() + 8);
    }

    private static BlockEntity place(ServerLevel world, BlockPos at, Block block) {
        world.setBlockAndUpdate(at, block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        return world.getBlockEntity(at);
    }

    private static BeehiveBlockEntity hive(ServerLevel world, BlockPos at, Block type, int level) {
        world.setBlockAndUpdate(at, type.defaultBlockState().setValue(BlockStateProperties.LEVEL_HONEY, level));
        return (BeehiveBlockEntity) world.getBlockEntity(at);
    }

    private static int honey(ServerLevel world, BlockPos at) {
        return world.getBlockState(at).getValue(BlockStateProperties.LEVEL_HONEY);
    }

    private static void pond(ServerLevel world, BlockPos device) {
        var center = device.north(2);
        for (var at : BlockPos.betweenClosed(center.offset(-2, -1, -2), center.offset(2, 0, 2))) {
            if (at.equals(device)) {
                continue;
            }
            boolean isWater = at.getY() == center.getY() && Math.abs(at.getX() - center.getX()) <= 1 && Math.abs(at.getZ() - center.getZ()) <= 1;
            world.setBlockAndUpdate(at, (isWater ? Blocks.WATER : Blocks.STONE).defaultBlockState());
        }
    }
}
