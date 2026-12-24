package dev.mekenthalpy.tests;

import dev.mekenthalpy.fluid.EnthalpyFluids;
import dev.mekenthalpy.fluid.ExperienceFluid;
import dev.mekenthalpy.item.portable.PortableEquipment;
import dev.mekenthalpy.machine.FluidTransposerBlocks;
import dev.mekenthalpy.machine.FluidTransposerTile;
import dev.mekenthalpy.machine.RockMelterBlocks;
import dev.mekenthalpy.machine.RockMelterTile;
import dev.mekenthalpy.machine.SolidProcessorBlocks;
import dev.mekenthalpy.machine.SolidProcessorTile;
import java.util.List;
import mekanism.api.RelativeSide;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tile.component.config.DataType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class PortableFluidsIntegrationTest {
    private static final BlockPos MACHINE = new BlockPos(1, 1, 1);

    @GameTest(template = "phase2", timeoutTicks = 125, batch = "redstoneLiquid")
    public static void redstoneMeltsAndPlacedFluidsHaveTheirNativeEffects(GameTestHelper test) {
        var level = test.getLevel();
        test.setBlock(MACHINE, RockMelterBlocks.Variant.MACHINE.block());
        RockMelterTile melter = test.getBlockEntity(MACHINE);
        melter.getInventorySlots(null).get(1).setStack(new ItemStack(Items.REDSTONE));
        melter.energy().setEnergy(8_000);
        var redstone = test.absolutePos(MACHINE.above(2));
        var glowstone = redstone.west(2);
        var lamp = redstone.east();
        for (var direction : Direction.values()) {
            if (direction != Direction.EAST) {
                level.setBlockAndUpdate(redstone.relative(direction), Blocks.STONE.defaultBlockState());
            }
        }
        level.setBlockAndUpdate(lamp, Blocks.REDSTONE_LAMP.defaultBlockState());
        level.setBlockAndUpdate(redstone, EnthalpyFluids.REDSTONE.get().defaultFluidState().createLegacyBlock());
        level.setBlockAndUpdate(glowstone, EnthalpyFluids.GLOWSTONE.get().defaultFluidState().createLegacyBlock());
        test.assertTrue(level.getBlockState(lamp).getValue(BlockStateProperties.LIT),
                "Liquid redstone must power its neighboring lamp");
        test.assertTrue(level.getBlockState(glowstone).getLightEmission(level, glowstone) == 15,
                "Liquid glowstone must emit light level 15");
        level.removeBlock(redstone, false);
        level.removeBlock(glowstone, false);
        test.runAfterDelay(100, () -> {
            test.assertTrue(melter.outputTank(0).getFluid().is(EnthalpyFluids.REDSTONE.get())
                            && melter.outputTank(0).getFluidAmount() == 100
                            && melter.getInventorySlots(null).get(1).isEmpty() && melter.energy().getEnergy() == 0,
                    "The melter must spend 8,000 J and produce exactly 100 mB from one redstone dust");
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "enderLiquid")
    public static void placedResonantEnderUsesTheLivingEntityTeleport(GameTestHelper test) {
        var level = test.getLevel();
        var origin = test.absolutePos(MACHINE);
        for (var floor : BlockPos.betweenClosed(origin.offset(-9, -1, -9), origin.offset(9, -1, 9))) {
            level.setBlock(floor, Blocks.STONE.defaultBlockState(), 3);
        }
        var ender = EnthalpyFluids.ENDER.get().defaultFluidState().createLegacyBlock();
        level.setBlockAndUpdate(origin, ender);
        var pig = EntityType.PIG.create(level);
        pig.setPos(Vec3.atBottomCenterOf(origin));
        pig.getRandom().setSeed(3481);
        pig.tickCount = 25;
        test.assertTrue(level.addFreshEntity(pig), "The teleport requires a live entity");
        ender.entityInside(level, origin, pig);
        test.assertTrue(pig.blockPosition().distManhattan(origin) >= 4, "Contact with resonant ender must teleport a live entity");
        pig.discard();
        test.succeed();
    }

    @GameTest(template = "phase2", timeoutTicks = 270, batch = "liquidExperiencePipe")
    public static void aCentrifugeSendsExperienceThroughMekPipeForExactBottleRecovery(GameTestHelper test) {
        var world = test.getLevel();
        test.setBlock(MACHINE, SolidProcessorBlocks.Variant.CENTRIFUGE.block());
        SolidProcessorTile centrifuge = test.getBlockEntity(MACHINE);
        var origin = centrifuge.getBlockPos();
        var side = RelativeSide.BACK.getDirection(centrifuge.getDirection());
        var target = origin.relative(side, 2);
        world.setBlockAndUpdate(origin.relative(side), MekanismBlocks.BASIC_MECHANICAL_PIPE.get().defaultBlockState());
        world.setBlockAndUpdate(target, FluidTransposerBlocks.Variant.MACHINE.block().defaultBlockState());
        var transposer = (FluidTransposerTile) world.getBlockEntity(target);
        var inlet = List.of(RelativeSide.values()).stream()
                .filter(port -> port.getDirection(transposer.getDirection()) == side.getOpposite()).findFirst().orElseThrow();
        transposer.getConfig().getConfig(TransmissionType.FLUID).setDataType(DataType.INPUT, inlet);
        transposer.getConfig().sideChanged(TransmissionType.FLUID, inlet);
        centrifuge.getConfig().getConfig(TransmissionType.FLUID).setEjecting(true);
        centrifuge.getInventorySlots(null).get(0).setStack(new ItemStack(Items.EXPERIENCE_BOTTLE));
        transposer.getInventorySlots(null).get(0).setStack(new ItemStack(Items.GLASS_BOTTLE));
        centrifuge.energy().setEnergy(2_500);
        test.runAfterDelay(120, () -> {
            test.assertTrue(centrifuge.getInventorySlots(null).get(1).getStack().is(Items.GLASS_BOTTLE)
                            && centrifuge.liquid().isEmpty() && centrifuge.energy().getEnergy() == 0
                            && transposer.inputTank().getFluid().is(ExperienceFluid.SOURCE.get())
                            && transposer.inputTank().getFluidAmount() == 250,
                    "A centrifuged XP bottle must send exactly 250 mB through the physical pipe");
            test.assertTrue(ExperienceFluid.SOURCE.get().defaultFluidState().createLegacyBlock().isAir(),
                    "Liquid XP must stay inside inventory and machine tanks");
            transposer.energy().setEnergy(2_000);
            test.runAfterDelay(74, () -> {
                test.assertTrue(transposer.getInventorySlots(null).get(1).getStack().is(Items.EXPERIENCE_BOTTLE)
                                && transposer.inputTank().isEmpty() && transposer.energy().getEnergy() == 0,
                        "Packaging must consume the same volume and return one bottle");
                test.succeed();
            });
        });
    }
}
