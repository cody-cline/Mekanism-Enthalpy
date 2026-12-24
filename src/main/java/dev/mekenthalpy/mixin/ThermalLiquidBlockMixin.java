package dev.mekenthalpy.mixin;

import dev.mekenthalpy.Enthalpy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(LiquidBlock.class)
abstract class ThermalLiquidBlockMixin extends Block {
    private ThermalLiquidBlockMixin(Properties properties) {
        super(properties);
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return mekenthalpy$isFluid(state, "redstone") || super.isSignalSource(state);
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter world, BlockPos pos, Direction face) {
        return mekenthalpy$isFluid(state, "redstone") ? 15 : super.getSignal(state, world, pos, face);
    }

    @Override
    public int getLightEmission(BlockState state, BlockGetter world, BlockPos pos) {
        if (mekenthalpy$isFluid(state, "redstone") || mekenthalpy$isFluid(state, "glowstone") || mekenthalpy$isFluid(state, "ender")) {
            return state.getFluidState().getType().getFluidType().getLightLevel();
        }
        return super.getLightEmission(state, world, pos);
    }

    @Override
    protected void entityInside(BlockState state, Level world, BlockPos pos, Entity entity) {
        super.entityInside(state, world, pos, entity);
        if (!(world instanceof ServerLevel server) || !(entity instanceof LivingEntity living)) return;
        if (entity.tickCount % 25 != 0 || entity.isPassenger() || !mekenthalpy$isFluid(state, "ender")) {
            return;
        }
        var random = living.getRandom();
        for (int attempt = 0; attempt < 6; attempt++) {
            double x = living.getX() + random.nextIntBetweenInclusive(-8, 8);
            double y = living.getY() + random.nextIntBetweenInclusive(0, 6);
            double z = living.getZ() + random.nextIntBetweenInclusive(-8, 8);
            var candidate = BlockPos.containing(x, y, z);
            if (server.isLoaded(candidate) && server.getWorldBorder().isWithinBounds(candidate)
                    && candidate.distManhattan(pos) >= 4 && living.randomTeleport(x, y, z, true)) {
                return;
            }
        }
    }

    @Unique
    private static boolean mekenthalpy$isFluid(BlockState state, String fluid) {
        var id = BuiltInRegistries.FLUID.getKey(state.getFluidState().getType());
        return id != null && id.getNamespace().equals(Enthalpy.MOD_ID)
                && (id.getPath().equals(fluid) || id.getPath().equals("flowing_" + fluid));
    }
}
