package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.machine.EnthalpyConfigurableTile;
import mekanism.api.RelativeSide;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.tile.component.config.DataType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.EntityBlock;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class MachineEnergyInputDefaultsTest {
    @GameTest(template = "phase2", timeoutTicks = 100)
    public static void newPoweredMachinesAcceptEnergyFromAllSixFaces(GameTestHelper test) {
        BlockPos relative = new BlockPos(0, 1, 0);
        BlockPos position = test.absolutePos(relative);
        int checked = 0;
        for (var entry : BuiltInRegistries.BLOCK.entrySet()) {
            var id = entry.getKey().location();
            var block = entry.getValue();
            if (!id.getNamespace().equals(Enthalpy.MOD_ID) || !(block instanceof EntityBlock entityBlock)
                    || !(entityBlock.newBlockEntity(position, block.defaultBlockState()) instanceof EnthalpyConfigurableTile preview)) {
                continue;
            }
            var config = preview.getConfig().getConfig(TransmissionType.ENERGY);
            if (config == null || !config.supports(DataType.INPUT) || config.supports(DataType.OUTPUT) || config.supports(DataType.INPUT_OUTPUT)) {
                continue;
            }
            test.setBlock(relative, block);
            EnthalpyConfigurableTile tile = test.getBlockEntity(relative);
            tile.applyComponentsFromItemStack(block.asItem().getDefaultInstance());
            var energyConfig = tile.getConfig().getConfig(TransmissionType.ENERGY);
            for (Direction direction : Direction.values()) {
                var side = RelativeSide.fromDirections(tile.getDirection(), direction);
                test.assertTrue(energyConfig.getDataType(side) == DataType.INPUT, id + " must default to input on " + side);
                var port = test.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, position, direction);
                test.assertTrue(port != null && port.canReceive(), id + " must expose a receiving port on " + direction);
                int before = port.getEnergyStored();
                test.assertTrue(port.receiveEnergy(8, true) == 8 && port.getEnergyStored() == before,
                        id + " must simulate energy input on " + direction);
                test.assertTrue(port.receiveEnergy(8, false) == 8 && port.getEnergyStored() == before + 8
                                && port.extractEnergy(8, true) == 0,
                        id + " must accept power on " + direction + " as an input port");
            }
            checked++;
        }
        test.assertTrue(checked >= 47, "Cover the processing machine and factory variants and workbenches. Checked " + checked);
        LogUtils.getLogger().info("MKE_ENERGY_INPUT_DEFAULTS_OK blocks={} sides={}", checked, checked * Direction.values().length);
        test.succeed();
    }
}
