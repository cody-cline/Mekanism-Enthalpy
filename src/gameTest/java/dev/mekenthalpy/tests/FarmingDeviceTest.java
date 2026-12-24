package dev.mekenthalpy.tests;

import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.AquaticEntanglerTile;
import dev.mekenthalpy.machine.HarvestDeviceBlocks;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class FarmingDeviceTest {
    private static BlockPos origin(GameTestHelper test, int height) {
        var at = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(at);
        return new BlockPos(chunk.getMinBlockX() + 7, at.getY() + height, chunk.getMinBlockZ() + 8);
    }

    @GameTest(template = "phase2", batch = "radialFishingWater", timeoutTicks = 65)
    public static void radialEnhancementCountsAdditionalWaterInTheNextFishingCycle(GameTestHelper test) {
        var world = test.getLevel();
        var pos = origin(test, 88);
        var center = pos.north(2);
        for (var at : BlockPos.betweenClosed(center.offset(-5, -1, -5), center.offset(5, 1, 5))) {
            world.setBlock(at, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        for (var at : BlockPos.betweenClosed(center.offset(-1, 0, -1), center.offset(1, 0, 1))) {
            world.setBlock(at, Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        for (var at : BlockPos.betweenClosed(center.offset(3, 0, -2), center.offset(4, 0, 2))) {
            world.setBlock(at, Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        var basic = fishingWithIntegral(world, pos);
        test.runAfterDelay(9, () -> {
            int initial = fishingDuration(world, basic);
            test.assertTrue(initial > 0, "The same near pond must let the basic machine start a cycle");
            world.removeBlock(pos, false);
            var radial = fishingWithIntegral(world, pos);
            test.assertTrue(MachineUpgrades.installAugment(radial, 0, EnthalpyItems.RADIAL_ENHANCEMENT_AUGMENT.toStack())
                            == MachineUpgrades.InstallResult.INSTALLED,
                    "The fishing basin must also accept radial enhancement");
            test.runAfterDelay(9, () -> {
                int widened = fishingDuration(world, radial);
                test.assertTrue(widened > 0 && widened < initial,
                        "Additional source water outside the basic sample must speed up the next cycle, got " + initial + " to " + widened);
                test.succeed();
            });
        });
    }

    private static AquaticEntanglerTile fishingWithIntegral(ServerLevel world, BlockPos pos) {
        var tile = (AquaticEntanglerTile) place(world, pos, HarvestDeviceBlocks.FISHER.get());
        MachineUpgrades.installComponent(tile, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack());
        tile.getInventorySlots(null).getFirst().setStack(HarvestDeviceBlocks.AQUACHOW.toStack());
        return tile;
    }

    private static int fishingDuration(ServerLevel world, AquaticEntanglerTile tile) {
        return tile.saveWithoutMetadata(world.registryAccess()).getCompound("mekenthalpy_fishing_work").getInt("duration");
    }

    private static BlockEntity place(ServerLevel world, BlockPos at, Block block) {
        world.setBlockAndUpdate(at, block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        return world.getBlockEntity(at);
    }
}
