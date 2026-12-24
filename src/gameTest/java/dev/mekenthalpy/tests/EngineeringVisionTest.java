package dev.mekenthalpy.tests;

import dev.mekenthalpy.integration.mekanism.EngineeringVision;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.AlchemyDeviceBlocks;
import dev.mekenthalpy.machine.HarvestDeviceBlocks;
import dev.mekenthalpy.machine.LogisticsDeviceBlocks;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import mekanism.api.security.SecurityMode;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class EngineeringVisionTest {
    @GameTest(template = "phase2", batch = "engineeringVision")
    public static void previewUsesActualAreaFacingActiveUpgradesAndMekPermissions(GameTestHelper test) {
        var world = test.getLevel();
        var corner = test.absolutePos(new BlockPos(0, 1, 0));
        var fisher = corner.east();
        var diffuser = corner.south();
        var condenser = corner.south().east();
        var collector = corner.above();
        var privateDevice = corner.above(8);
        var distant = corner.above(18);
        world.setBlockAndUpdate(fisher, HarvestDeviceBlocks.FISHER.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
        world.setBlockAndUpdate(diffuser, AlchemyDeviceBlocks.DIFFUSER.get().defaultBlockState());
        world.setBlockAndUpdate(condenser, AlchemyDeviceBlocks.CONDENSER.get().defaultBlockState());
        world.setBlockAndUpdate(collector, LogisticsDeviceBlocks.COLLECTOR.get().defaultBlockState());
        world.setBlockAndUpdate(privateDevice, LogisticsDeviceBlocks.COLLECTOR.get().defaultBlockState());
        world.setBlockAndUpdate(distant, LogisticsDeviceBlocks.COLLECTOR.get().defaultBlockState());
        var locked = (TileEntityMekanism) world.getBlockEntity(privateDevice);
        var owner = InnovationEquipmentTest.player(test);
        var player = InnovationEquipmentTest.player(test);
        try {
            locked.setOwnerUUID(owner.getUUID());
            locked.getSecurity().setMode(SecurityMode.PRIVATE);
            player.setPos(corner.getX() + 0.5, corner.getY() + 0.5, corner.getZ() + 0.5);
            test.assertTrue(EngineeringVision.inspect(player).devices().isEmpty(), "A player without a configurator receives no ranges");
            player.setItemInHand(InteractionHand.OFF_HAND, MekanismItems.CONFIGURATOR.asStack());
            var base = EngineeringVision.inspect(player);
            test.assertTrue(base.dimension().equals(world.dimension().location())
                            && base.devices().stream().noneMatch(device -> device.device().equals(privateDevice) || device.device().equals(distant)),
                    "The snapshot must be dimension-scoped and exclude private and distant devices");
            assertArea(test, base, fisher, fisher.offset(0, -1, -2), fisher.offset(4, 1, 2));
            assertArea(test, base, diffuser, diffuser.offset(-4, -4, -4), diffuser.offset(4, 4, 4));
            assertArea(test, base, condenser, condenser.offset(-2, -2, -2), condenser.offset(2, 2, 2));
            assertArea(test, base, collector, collector.offset(-4, -1, -4), collector.offset(4, 4, 4));

            var device = world.getBlockEntity(fisher);
            test.assertTrue(MachineUpgrades.installComponent(device, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack())
                            == MachineUpgrades.InstallResult.INSTALLED
                            && MachineUpgrades.installAugment(device, 0, EnthalpyItems.RADIAL_ENHANCEMENT_AUGMENT.toStack())
                            == MachineUpgrades.InstallResult.INSTALLED,
                    "Install the actual radial enhancement with the project data pack");
            assertArea(test, EngineeringVision.inspect(player), fisher, fisher.offset(-2, -1, -4), fisher.offset(6, 1, 4));
            world.setBlockAndUpdate(fisher, world.getBlockState(fisher).setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
            assertArea(test, EngineeringVision.inspect(player), fisher, fisher.offset(-4, -1, -2), fisher.offset(4, 1, 6));
            MachineUpgrades.removeAugment(device, 0);
            assertArea(test, EngineeringVision.inspect(player), fisher, fisher.offset(-2, -1, 0), fisher.offset(2, 1, 4));
            locked.setOwnerUUID(player.getUUID());
            test.assertTrue(EngineeringVision.inspect(player).devices().stream().anyMatch(area -> area.device().equals(privateDevice)),
                    "The real owner can inspect the previously private device");
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            test.assertTrue(EngineeringVision.inspect(player).devices().isEmpty(), "Stowing the tool ends the inspection");
            test.succeed();
        } finally {
            world.getServer().getPlayerList().remove(player);
            world.getServer().getPlayerList().remove(owner);
        }
    }

    private static void assertArea(GameTestHelper test, EngineeringVision.Snapshot snapshot, BlockPos device, BlockPos min, BlockPos max) {
        var found = snapshot.devices().stream().filter(area -> area.device().equals(device)).findFirst().orElseThrow();
        var bounds = found.area().bounds();
        test.assertTrue(found.min().equals(min) && found.max().equals(max) && bounds.minX == min.getX()
                        && bounds.minY == min.getY() && bounds.minZ == min.getZ() && bounds.maxX == max.getX() + 1
                        && bounds.maxY == max.getY() + 1 && bounds.maxZ == max.getZ() + 1,
                "The visual bounds must include every candidate block of the shared working area at " + device + " " + found);
    }
}
