package dev.mekenthalpy.tests;

import dev.mekenthalpy.machine.RockMelterBlocks;
import dev.mekenthalpy.machine.RockMelterTile;
import mekanism.api.RelativeSide;
import mekanism.api.fluid.IExtendedFluidTank;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.tile.component.config.DataType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.fluids.FluidStack;

/** An idle rock melter that ejects whatever its tank holds through its front. */
final class FluidSource {
    private FluidSource() {
    }

    static IExtendedFluidTank place(ServerLevel level, BlockPos pos, Direction outlet, FluidStack stored) {
        level.setBlockAndUpdate(pos, RockMelterBlocks.Variant.MACHINE.block().defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, outlet));
        var melter = (RockMelterTile) level.getBlockEntity(pos);
        var fluids = melter.getConfig().getConfig(TransmissionType.FLUID);
        fluids.setDataType(DataType.OUTPUT, RelativeSide.FRONT);
        melter.getConfig().sideChanged(TransmissionType.FLUID, RelativeSide.FRONT);
        fluids.setEjecting(true);
        melter.outputTank(0).setStack(stored);
        return melter.outputTank(0);
    }
}
