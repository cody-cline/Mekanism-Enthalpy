package dev.mekenthalpy.tests;

import dev.mekenthalpy.fluid.ExperienceFluid;
import dev.mekenthalpy.fluid.PotionFluid;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.AlchemyDeviceBlocks;
import dev.mekenthalpy.machine.AquaticEntanglerTile;
import dev.mekenthalpy.machine.ExperienceCondenserTile;
import dev.mekenthalpy.machine.HarvestDeviceBlocks;
import dev.mekenthalpy.machine.PotionDiffuserTile;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tile.TileEntityFluidTank;
import mekanism.common.tile.interfaces.IRedstoneControl.RedstoneControl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class AlchemyDeviceTest {
    private static final String CHARGE = "mekenthalpy_reagent_charge";
    private static final String XP = "mekenthalpy_device_experience";

    @GameTest(template = "phase2", batch = "potionBottleRoundTrip")
    public static void aRegularPotionKeepsItsComponentsThroughABottleTankRoundTrip(GameTestHelper test) {
        var world = test.getLevel();
        var pos = origin(test, 132);
        world.setBlockAndUpdate(pos, MekanismBlocks.BASIC_FLUID_TANK.get().defaultBlockState());
        var tank = (TileEntityFluidTank) world.getBlockEntity(pos);
        var mixture = new PotionContents(Potions.SWIFTNESS).withEffectAdded(new MobEffectInstance(MobEffects.NIGHT_VISION, 400));
        var player = InnovationEquipmentTest.player(test);
        try {
            player.setPos(Vec3.atBottomCenterOf(pos.south()));
            player.setItemInHand(InteractionHand.MAIN_HAND, bottle(mixture));
            test.assertTrue(use(player, world, pos).consumesAction() && player.getMainHandItem().is(Items.GLASS_BOTTLE)
                            && tank.fluidTank.getFluidAmount() == 250 && PotionFluid.contents(tank.fluidTank.getFluid()).equals(mixture),
                    "Using an actual potion on a MEK tank must transfer exactly 250 mB and preserve all components");
            player.setItemInHand(InteractionHand.MAIN_HAND, bottle(new PotionContents(Potions.FIRE_RESISTANCE)));
            test.assertTrue(use(player, world, pos) == InteractionResult.FAIL && player.getMainHandItem().is(Items.POTION)
                            && tank.fluidTank.getFluidAmount() == 250 && PotionFluid.contents(tank.fluidTank.getFluid()).equals(mixture),
                    "A different potion must remain in its bottle without changing the tank");
            var loaded = (TileEntityFluidTank) reload(world, tank);
            world.setBlockEntity(loaded);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GLASS_BOTTLE));
            test.assertTrue(use(player, world, pos).consumesAction() && player.getMainHandItem().is(Items.POTION)
                            && mixture.equals(player.getMainHandItem().get(DataComponents.POTION_CONTENTS)) && loaded.fluidTank.isEmpty(),
                    "After disk readback an empty bottle must recover exactly the same potion");
            test.succeed();
        } finally {
            world.getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "phase2", batch = "potionPulseAndPipe", timeoutTicks = 245)
    public static void aPipeFedDiffuserPausesWithoutTargetsAndSavesItsReagentBudget(GameTestHelper test) {
        var world = test.getLevel();
        var pos = origin(test, 148);
        var tile = (PotionDiffuserTile) place(world, pos, AlchemyDeviceBlocks.DIFFUSER.get());
        tile.setControlType(RedstoneControl.HIGH);
        tile.getInventorySlots(null).getFirst().setStack(new ItemStack(Items.REDSTONE));
        var source = FluidSource.place(world, pos.south(2), Direction.NORTH, PotionFluid.dose(new PotionContents(Potions.SWIFTNESS), 250));
        world.setBlockAndUpdate(pos.south(), MekanismBlocks.BASIC_MECHANICAL_PIPE.get().defaultBlockState());
        test.runAfterDelay(50, () -> {
            test.assertTrue(source.isEmpty() && tile.potion().getFluidAmount() == 250
                            && PotionFluid.contents(tile.potion().getFluid()).equals(new PotionContents(Potions.SWIFTNESS)),
                    "The physical MEK pipe must preserve the potion identity");
            pulse(world, pos, true);
            test.runAfterDelay(64, () -> {
                test.assertTrue(tile.potion().getFluidAmount() == 250 && tile.getInventorySlots(null).getFirst().getCount() == 1,
                        "An allowed but empty area must spend neither potion nor reagent");
                pulse(world, pos, false);
                var pig = pig(world, pos.east(2));
                test.runAfterDelay(5, () -> {
                    pulse(world, pos, true);
                    test.runAfterDelay(1, () -> {
                        var speed = pig.getEffect(MobEffects.MOVEMENT_SPEED);
                        test.assertTrue(speed != null && speed.getAmplifier() == 0 && speed.getDuration() >= 1798 && speed.getDuration() <= 1800
                                        && tile.potion().getFluidAmount() == 225 && tile.getInventorySlots(null).getFirst().isEmpty()
                                        && tag(world, tile).getCompound(CHARGE).getInt("left") == 15,
                                "One tick of redstone must apply half-duration speed for 25 mB and pay exactly one 16-pulse reagent");
                        pig.discard();
                        var restored = (PotionDiffuserTile) reload(world, tile);
                        world.setBlockEntity(restored);
                        var next = pig(world, pos.east(2));
                        test.runAfterDelay(5, () -> {
                            test.assertTrue(tag(world, restored).getCompound(CHARGE).getInt("left") == 15
                                            && restored.potion().getFluidAmount() == 225 && !next.hasEffect(MobEffects.MOVEMENT_SPEED),
                                    "Powered readback must retain the cooldown, reagent remainder, and potion");
                            pulse(world, pos, false);
                            test.runAfterDelay(4, () -> {
                                pulse(world, pos, true);
                                test.runAfterDelay(1, () -> {
                                    pulse(world, pos, false);
                                    test.assertTrue(restored.potion().getFluidAmount() == 200 && next.hasEffect(MobEffects.MOVEMENT_SPEED)
                                                    && tag(world, restored).getCompound(CHARGE).getInt("left") == 14,
                                            "The saved run must settle a second pulse without charging a second reagent");
                                    next.discard();
                                    test.succeed();
                                });
                            });
                        });
                    });
                });
            });
        });
    }

    @GameTest(template = "phase2", batch = "potionSpecializations", timeoutTicks = 72)
    public static void twoAlchemicalAugmentsAndGlowstoneRespectStrengthRangeAndDuration(GameTestHelper test) {
        var world = test.getLevel();
        var pos = origin(test, 166);
        var tile = (PotionDiffuserTile) place(world, pos, AlchemyDeviceBlocks.DIFFUSER.get());
        var inside = pig(world, pos.east(2));
        var outside = pig(world, pos.east(5));
        var mixture = PotionContents.EMPTY.withEffectAdded(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 400, 1));
        tile.potion().setStack(PotionFluid.dose(mixture, 50));
        tile.getInventorySlots(null).getFirst().setStack(new ItemStack(Items.GLOWSTONE_DUST));
        tile.setControlType(RedstoneControl.HIGH);
        test.assertTrue(MachineUpgrades.installComponent(tile, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack())
                        == MachineUpgrades.InstallResult.INSTALLED
                        && MachineUpgrades.installAugment(tile, 0, EnthalpyItems.ALCHEMICAL_AMPLIFIER_AUGMENT.toStack())
                        == MachineUpgrades.InstallResult.INSTALLED, "The amplifier must be installable on the diffuser");
        pulse(world, pos, true);
        test.runAfterDelay(2, () -> {
            pulse(world, pos, false);
            var first = inside.getEffect(MobEffects.MOVEMENT_SPEED);
            test.assertTrue(first != null && first.getAmplifier() == 3 && first.getDuration() >= 53 && first.getDuration() <= 56
                            && !outside.hasEffect(MobEffects.MOVEMENT_SPEED) && tile.potion().getFluidAmount() == 25,
                    "Amplifier and glowstone must reach strength IV, each applying its duration reduction, only in range");
            MachineUpgrades.removeAugment(tile, 0);
            test.assertTrue(MachineUpgrades.installAugment(tile, 0, EnthalpyItems.ALCHEMICAL_EXTENDER_AUGMENT.toStack())
                            == MachineUpgrades.InstallResult.INSTALLED, "The extender must fit the now-free slot");
            inside.removeEffect(MobEffects.MOVEMENT_SPEED);
            test.runAfterDelay(5, () -> {
                pulse(world, pos, true);
                test.runAfterDelay(2, () -> {
                    pulse(world, pos, false);
                    var last = inside.getEffect(MobEffects.MOVEMENT_SPEED);
                    test.assertTrue(last != null && last.getAmplifier() == 2 && last.getDuration() >= 147 && last.getDuration() <= 150
                                    && tile.potion().isEmpty(),
                            "Extender must double the duration, preserve the paid glowstone run and spend the last 25 mB");
                    inside.discard();
                    outside.discard();
                    test.succeed();
                });
            });
        });
    }

    @GameTest(template = "phase2", batch = "deviceExperienceCondensation", timeoutTicks = 225)
    public static void theCondenserTakesOnlyIntegralEarnedPointsAndExportsTheirExactVolume(GameTestHelper test) {
        var world = test.getLevel();
        var pos = origin(test, 182);
        var fisher = (AquaticEntanglerTile) place(world, pos.west(2), HarvestDeviceBlocks.FISHER.get());
        var condenser = (ExperienceCondenserTile) place(world, pos, AlchemyDeviceBlocks.CONDENSER.get());
        condenser.setControlType(RedstoneControl.HIGH);
        condenser.output().setStack(new FluidStack(ExperienceFluid.SOURCE.get(), 31_965));
        test.assertTrue(MachineUpgrades.installComponent(fisher, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack())
                        == MachineUpgrades.InstallResult.INSTALLED
                        && MachineUpgrades.installAugment(fisher, 0, EnthalpyItems.KNOWLEDGE_CONCENTRATOR_AUGMENT.toStack())
                        == MachineUpgrades.InstallResult.INSTALLED, "An experience source must accept the knowledge augment");
        var earned = tag(world, fisher);
        earned.putInt(XP, 2);
        fisher.loadWithComponents(earned, world.registryAccess());
        test.runAfterDelay(70, () -> {
            test.assertTrue(tag(world, fisher).getInt(XP) == 2 && condenser.output().getFluidAmount() == 31_965,
                    "Two stored points must wait while the condenser is paused");
            var saved = (AquaticEntanglerTile) reload(world, fisher);
            world.setBlockEntity(saved);
            MachineUpgrades.removeAugment(saved, 0);
            pulse(world, pos, true);
            test.runAfterDelay(2, () -> {
                pulse(world, pos, false);
                test.assertTrue(tag(world, saved).getInt(XP) == 1 && condenser.output().getFluidAmount() == 31_985,
                        "With 35 mB free one whole stored point must convert, leaving the other after augment removal");
                condenser.output().extract(31_965, Action.EXECUTE, AutomationType.INTERNAL);
                var targetPos = pos.south(2);
                world.setBlockAndUpdate(targetPos, MekanismBlocks.BASIC_FLUID_TANK.get().defaultBlockState());
                var target = (TileEntityFluidTank) world.getBlockEntity(targetPos);
                world.setBlockAndUpdate(pos.south(), MekanismBlocks.BASIC_MECHANICAL_PIPE.get().defaultBlockState());
                test.runAfterDelay(5, () -> {
                    pulse(world, pos, true);
                    test.runAfterDelay(1, () -> {
                        pulse(world, pos, false);
                        test.runAfterDelay(72, () -> {
                            test.assertTrue(target.fluidTank.getFluid().is(ExperienceFluid.SOURCE.get())
                                            && target.fluidTank.getFluidAmount() == 40 && condenser.output().isEmpty()
                                            && tag(world, saved).getInt(XP) == 0,
                                    "Both points must arrive as exactly 40 mB through a real MEK mechanical pipe");
                            test.succeed();
                        });
                    });
                });
            });
        });
    }

    private static ItemStack bottle(PotionContents mixture) {
        var bottle = new ItemStack(Items.POTION);
        bottle.set(DataComponents.POTION_CONTENTS, mixture);
        return bottle;
    }

    private static InteractionResult use(ServerPlayer player, ServerLevel world, BlockPos pos) {
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0, .49), Direction.SOUTH, pos, false);
        return player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
    }

    private static Pig pig(ServerLevel world, BlockPos pos) {
        var pig = EntityType.PIG.create(world);
        pig.setPos(Vec3.atBottomCenterOf(pos));
        pig.setNoAi(true);
        pig.setNoGravity(true);
        world.addFreshEntity(pig);
        return pig;
    }

    private static void pulse(ServerLevel world, BlockPos pos, boolean powered) {
        world.setBlockAndUpdate(pos.below(), (powered ? Blocks.REDSTONE_BLOCK : Blocks.STONE).defaultBlockState());
    }

    private static net.minecraft.nbt.CompoundTag tag(ServerLevel world, BlockEntity tile) {
        return tile.saveWithoutMetadata(world.registryAccess());
    }

    private static BlockEntity reload(ServerLevel world, BlockEntity tile) {
        return BlockEntity.loadStatic(tile.getBlockPos(), tile.getBlockState(), tile.saveWithFullMetadata(world.registryAccess()),
                world.registryAccess());
    }

    private static BlockPos origin(GameTestHelper test, int height) {
        var at = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(at);
        return new BlockPos(chunk.getMinBlockX() + 7, at.getY() + height, chunk.getMinBlockZ() + 8);
    }

    private static BlockEntity place(ServerLevel world, BlockPos pos, Block block) {
        world.setBlockAndUpdate(pos, block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        return world.getBlockEntity(pos);
    }
}
