package dev.mekenthalpy.tests;

import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.recipe.NativeSmeltingRecipe;
import dev.mekenthalpy.recipe.ReclaimingSawingRecipe;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.List;
import mekanism.common.recipe.MekanismRecipeType;
import mekanism.common.content.blocktype.FactoryType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tier.FactoryTier;
import mekanism.common.tile.factory.TileEntityItemStackToItemStackFactory;
import mekanism.common.tile.factory.TileEntitySawingFactory;
import mekanism.common.tile.machine.TileEntityEnergizedSmelter;
import mekanism.common.tile.machine.TileEntityPrecisionSawmill;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class NativeProcessingTest {
    @GameTest(template = "phase2", batch = "nativeLeatherSmelting", timeoutTicks = 325)
    public static void leatherChargesDoubleOnlyOnItsOwnNativeProcess(GameTestHelper test) {
        var level = test.getLevel();
        var pos = origin(test, 289);
        level.setBlockAndUpdate(pos, MekanismBlocks.ENERGIZED_SMELTER.get().defaultBlockState());
        var smelter = (TileEntityEnergizedSmelter) level.getBlockEntity(pos);
        level.setBlockAndUpdate(pos.east(3), MekanismBlocks.getFactory(FactoryTier.BASIC, FactoryType.SMELTING).get().defaultBlockState());
        var factory = (TileEntityItemStackToItemStackFactory) level.getBlockEntity(pos.east(3));
        var loaded = level.getRecipeManager().byKey(id("native_smelting/leather_from_rotten_flesh")).orElseThrow().value();
        test.assertTrue(loaded instanceof NativeSmeltingRecipe
                        && MekanismRecipeType.SMELTING.get().getInputCache().findFirstRecipe(level, new ItemStack(Items.ROTTEN_FLESH, 4)) == loaded
                        && MekanismRecipeType.SMELTING.get().getInputCache().findFirstRecipe(level, new ItemStack(Items.ROTTEN_FLESH, 3)) == null,
                "MEK's real recipe cache must require exactly four pieces before recognizing the new smelt");
        int ticks = smelter.getTicksRequired();
        long cost = smelter.getEnergyContainer().getEnergyPerTick();
        long factoryCost = factory.getEnergyContainer().getEnergyPerTick();
        var singleSlots = smelter.getInventorySlots(null);
        var factorySlots = factory.getInventorySlots(null);
        singleSlots.getFirst().setStack(new ItemStack(Items.ROTTEN_FLESH, 4));
        smelter.getEnergyContainer().setEnergy(12 * cost);
        factorySlots.get(0).setStack(new ItemStack(Items.ROTTEN_FLESH, 4));
        factorySlots.get(2).setStack(new ItemStack(Items.RAW_IRON));
        factory.getEnergyContainer().setEnergy(3L * factory.getTicksRequired() * factoryCost);
        test.runAfterDelay(12, () -> {
            test.assertTrue(smelter.getOperatingTicks() == 6 && smelter.getEnergyContainer().getEnergy() == 0
                            && singleSlots.get(1).isEmpty(),
                    "The leather recipe must pay double per tick");
            var saved = (TileEntityEnergizedSmelter) BlockEntity.loadStatic(pos, smelter.getBlockState(),
                    smelter.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
            level.setBlockEntity(saved);
            saved.getEnergyContainer().setEnergy((ticks - 6L) * 2L * cost);
            test.runAfterDelay(ticks + 5, () -> {
                var slots = saved.getInventorySlots(null);
                test.assertTrue(slots.getFirst().isEmpty() && ItemStack.matches(slots.get(1).getStack(), new ItemStack(Items.LEATHER))
                                && saved.getEnergyContainer().getEnergy() == 0,
                        "Reloaded single machine must finish once with exact energy");
                test.assertTrue(ItemStack.matches(factorySlots.get(1).getStack(), new ItemStack(Items.LEATHER))
                                && ItemStack.matches(factorySlots.get(3).getStack(), new ItemStack(Items.IRON_INGOT))
                                && factory.getEnergyContainer().getEnergy() == 0,
                        "Native factory must charge double for leather, and ordinary cost for vanilla iron");
                test.succeed();
            });
        });
    }

    @GameTest(template = "phase2", batch = "nativeWoodCatalog", timeoutTicks = 320)
    public static void allTenWoodsAndMelonRunOnTheNativeSawmill(GameTestHelper test) {
        var level = test.getLevel();
        var pos = origin(test, 306);
        var inputs = List.of(Items.STRIPPED_OAK_LOG, Items.ACACIA_LOG, Items.BIRCH_WOOD, Items.CHERRY_LOG, Items.CRIMSON_STEM,
                Items.DARK_OAK_LOG, Items.JUNGLE_LOG, Items.MANGROVE_LOG, Items.SPRUCE_LOG, Items.STRIPPED_WARPED_STEM, Items.MELON);
        var outputs = List.of(Items.OAK_PLANKS, Items.ACACIA_PLANKS, Items.BIRCH_PLANKS, Items.CHERRY_PLANKS, Items.CRIMSON_PLANKS,
                Items.DARK_OAK_PLANKS, Items.JUNGLE_PLANKS, Items.MANGROVE_PLANKS, Items.SPRUCE_PLANKS, Items.WARPED_PLANKS, Items.MELON_SLICE);
        var tiles = new java.util.ArrayList<TileEntityPrecisionSawmill>();
        int maxTicks = 0;
        for (int i = 0; i < inputs.size(); i++) {
            var at = pos.offset(2 * (i % 3), 2 * (i / 3), 0);
            level.setBlockAndUpdate(at, MekanismBlocks.PRECISION_SAWMILL.get().defaultBlockState());
            var saw = (TileEntityPrecisionSawmill) level.getBlockEntity(at);
            tiles.add(saw);
            saw.getInventorySlots(null).getFirst().setStack(new ItemStack(inputs.get(i)));
            saw.getEnergyContainer().setEnergy(saw.getEnergyContainer().getEnergyPerTick() * saw.getTicksRequired());
            maxTicks = Math.max(maxTicks, saw.getTicksRequired());
            var recipe = MekanismRecipeType.SAWING.get().getInputCache().findFirstRecipe(level, new ItemStack(inputs.get(i)));
            test.assertTrue(recipe instanceof ReclaimingSawingRecipe recovering && recovering.replaces().isPresent(),
                    "Native lookup must yield the MKE version of " + inputs.get(i));
        }
        test.runAfterDelay(maxTicks + 7, () -> {
            for (int i = 0; i < inputs.size(); i++) {
                var saw = tiles.get(i);
                var slots = saw.getInventorySlots(null);
                var extra = slots.get(2).getStack();
                boolean melon = i == inputs.size() - 1;
                test.assertTrue(slots.getFirst().isEmpty() && ItemStack.matches(slots.get(1).getStack(), new ItemStack(outputs.get(i), melon ? 8 : 6))
                                && saw.getEnergyContainer().getEnergy() == 0,
                        "Native saw must debit one operation and produce the requested output for " + inputs.get(i));
                test.assertTrue(melon ? extra.isEmpty() || extra.is(Items.MELON_SEEDS) && extra.getCount() == 1
                                : extra.is(MekanismItems.SAWDUST.get()) && extra.getCount() >= 1 && extra.getCount() <= 2,
                        "The output must include the guaranteed amount and at most one bonus");
            }
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "nativeSawBatch", timeoutTicks = 70)
    public static void sameTickSawingPaysEachCutAndSurvivesMoving(GameTestHelper test) {
        var level = test.getLevel();
        var pos = origin(test, 319);
        level.setBlockAndUpdate(pos, MekanismBlocks.PRECISION_SAWMILL.get().defaultBlockState());
        var saw = (TileEntityPrecisionSawmill) level.getBlockEntity(pos);
        test.assertTrue(MachineUpgrades.installComponent(saw, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack())
                        == MachineUpgrades.InstallResult.INSTALLED
                        && MachineUpgrades.installAugment(saw, 0, EnthalpyItems.SAWDUST_RECOVERY_AUGMENT.toStack())
                        == MachineUpgrades.InstallResult.INSTALLED,
                "The marked log recipe must support the existing recovery augment");
        var slots = saw.getInventorySlots(null);
        slots.getFirst().setStack(new ItemStack(Items.OAK_LOG, 8));
        var recipe = (ReclaimingSawingRecipe) level.getRecipeManager().byKey(id("native_sawing/oak")).orElseThrow().value();
        var cache = saw.createNewCachedRecipe(recipe, 0).setRequiredTicks(() -> 1).setBaselineMaxOperations(() -> 8);
        var energy = saw.getEnergyContainer();
        long cost = energy.getEnergyPerTick();
        energy.setEnergy(cost * 8);
        slots.get(2).setStack(MekanismItems.SAWDUST.asStack(63));
        cache.process();
        test.assertTrue(energy.getEnergy() == cost * 8,
                "A secondary slot with one free space must reserve the entire possible byproduct before processing");
        slots.get(2).setEmpty();
        saw.createNewCachedRecipe(recipe, 0).setRequiredTicks(() -> 1).setBaselineMaxOperations(() -> 8).process();
        test.assertTrue(energy.getEnergy() == 0 && slots.getFirst().isEmpty()
                        && ItemStack.matches(slots.get(1).getStack(), new ItemStack(Items.OAK_PLANKS, 48))
                        && ItemStack.matches(slots.get(2).getStack(), MekanismItems.SAWDUST.asStack(16)),
                "Eight cuts must supply sixteen sawdust; remaining power " + energy.getEnergy() + ", inventory "
                        + slots.stream().map(slot -> slot.getStack().toString()).toList());

        var player = InnovationEquipmentTest.player(test);
        try {
            player.setPos(Vec3.atBottomCenterOf(pos.south()));
            var installer = MekanismItems.BASIC_TIER_INSTALLER.asStack();
            player.setItemInHand(InteractionHand.MAIN_HAND, installer);
            var blockHit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
            test.assertTrue(installer.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, blockHit)).consumesAction(),
                    "The original tier installer must replace the sawmill");
            var factory = (TileEntitySawingFactory) level.getBlockEntity(pos);
            var drops = Block.getDrops(factory.getBlockState(), level, pos, factory, player, new ItemStack(Items.DIAMOND_PICKAXE));
            test.assertTrue(drops.size() == 1, "Moving the saw must produce only one drop");
            level.removeBlock(pos, false);
            var target = pos.east(2);
            level.setBlockAndUpdate(target.below(), Blocks.STONE.defaultBlockState());
            var drop = drops.getFirst();
            player.setItemInHand(InteractionHand.MAIN_HAND, drop);
            var floor = new BlockHitResult(Vec3.atCenterOf(target.below()).add(0, .49, 0), Direction.UP, target.below(), false);
            test.assertTrue(((BlockItem) drop.getItem()).place(new BlockPlaceContext(new UseOnContext(player, InteractionHand.MAIN_HAND, floor)))
                            .consumesAction() && drop.isEmpty(), "Place the native carried machine exactly once");
            var restored = (TileEntitySawingFactory) level.getBlockEntity(target);
            test.assertTrue(MachineUpgrades.stats(restored).sawdustRecovery(), "The moved factory must keep its installed augment");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("mekenthalpy", path);
    }

    private static BlockPos origin(GameTestHelper test, int height) {
        var at = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(at);
        return new BlockPos(chunk.getMinBlockX() + 5, at.getY() + height, chunk.getMinBlockZ() + 5);
    }
}
