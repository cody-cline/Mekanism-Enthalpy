package dev.mekenthalpy.tests;

import dev.mekenthalpy.fluid.ExperienceFluid;
import dev.mekenthalpy.machine.AlchemyDeviceBlocks;
import dev.mekenthalpy.machine.ExperienceCondenserTile;
import dev.mekenthalpy.machine.InductionReclaimerBlocks.Variant;
import dev.mekenthalpy.machine.InductionReclaimerTile;
import dev.mekenthalpy.machine.SolidProcessorBlocks;
import dev.mekenthalpy.machine.SolidProcessorTile;
import dev.mekenthalpy.menu.InductionReclaimerMenu;
import dev.mekenthalpy.menu.MachineAugmentControl;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.RelativeSide;
import mekanism.api.security.SecurityMode;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tile.TileEntityFluidTank;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class InductionFinishingTest {
    private static final String XP = "mekenthalpy_device_experience";
    private static final String FRACTION = "mekenthalpy_device_experience_hundredths";

    @GameTest(template = "phase2", templateNamespace = "mekenthalpycreateqa", batch = "inductionFinishingCatalog", timeoutTicks = 190)
    public static void dustAndPlateReturnThroughInduction(GameTestHelper test) {
        var pos = origin(test, 313);
        var level = test.getLevel();
        var melts = new ArrayList<>(List.of(
                new Melt("mekanism:dust_iron", "minecraft:iron_ingot"), new Melt("mekanism:dust_gold", "minecraft:gold_ingot"),
                new Melt("mekanism:dust_copper", "minecraft:copper_ingot"), new Melt("mekenthalpy:signalum_dust", "mekenthalpy:signalum_ingot"),
                new Melt("mekenthalpy:lumium_dust", "mekenthalpy:lumium_ingot"), new Melt("mekenthalpy:enderium_dust", "mekenthalpy:enderium_ingot"),
                new Melt("mekenthalpy:iron_plate", "minecraft:iron_ingot"), new Melt("mekenthalpy:signalum_plate", "mekenthalpy:signalum_ingot"),
                new Melt("mekenthalpy:lumium_plate", "mekenthalpy:lumium_ingot"), new Melt("mekenthalpy:enderium_plate", "mekenthalpy:enderium_ingot")
        ));
        for (String metal : List.of("tin", "lead", "bronze", "silver", "nickel", "invar", "electrum", "constantan")) {
            boolean nativeMetal = List.of("tin", "lead", "bronze").contains(metal);
            String dust = nativeMetal ? "mekanism:dust_" + metal : "mekenthalpy:" + metal + "_dust";
            String ingot = nativeMetal ? "mekanism:ingot_" + metal : "mekenthalpy:" + metal + "_ingot";
            melts.add(new Melt(dust, ingot));
            if (!metal.equals("tin")) melts.add(new Melt("mekenthalpy:" + metal + "_plate", ingot));
        }
        var machines = new ArrayList<InductionReclaimerTile>();
        for (int i = 0; i < melts.size(); i++) {
            var tile = place(test, pos.offset((i % 3) * 2, (i / 3) * 2, 0), Variant.MACHINE);
            put(test, tile, RelativeSide.LEFT, 0, stack(melts.get(i).input(), 1));
            tile.energy().setEnergy(melts.get(i).output().startsWith("mekenthalpy:") ? 4_000 : 2_400);
            machines.add(tile);
        }
        var gearInputs = List.of(new ItemStack(Items.IRON_SWORD), new ItemStack(Items.IRON_LEGGINGS), new ItemStack(Items.GOLDEN_AXE),
                new ItemStack(Items.WOODEN_HOE), new ItemStack(Items.LEATHER_HELMET));
        var gearOutputs = List.of(new ItemStack(Items.IRON_INGOT), new ItemStack(Items.IRON_INGOT, 3), new ItemStack(Items.GOLD_INGOT),
                new ItemStack(Items.COPPER_INGOT), new ItemStack(Items.COPPER_INGOT, 3));
        var recyclers = new ArrayList<InductionReclaimerTile>();
        for (int i = 0; i < gearInputs.size(); i++) {
            var tile = place(test, pos.south(6).offset(2 * (i % 2), 2 * (i / 2), 0), Variant.MACHINE);
            put(test, tile, RelativeSide.LEFT, 0, gearInputs.get(i));
            tile.energy().setEnergy(4_800);
            recyclers.add(tile);
        }

        var presses = new ArrayList<SolidProcessorTile>();
        var metals = List.of("copper", "iron");
        for (int i = 0; i < metals.size(); i++) {
            var at = pos.south(2).above(2 * i);
            level.setBlockAndUpdate(at, SolidProcessorBlocks.Variant.PRESS.block().defaultBlockState());
            var press = (SolidProcessorTile) level.getBlockEntity(at);
            press.getInventorySlots(null).getFirst().setStack(stack("minecraft:" + metals.get(i) + "_ingot", 1));
            press.energy().setEnergy(6_000);
            presses.add(press);
        }
        test.runAfterDelay(125, () -> {
            for (int i = 0; i < melts.size(); i++) {
                checkOutput(test, machines.get(i), stack(melts.get(i).output(), 1));
            }
            var returns = new ArrayList<InductionReclaimerTile>();
            for (int i = 0; i < metals.size(); i++) {
                var press = presses.get(i);
                var plate = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, press.getBlockPos(),
                        RelativeSide.FRONT.getDirection(press.getDirection())).extractItem(0, 64, false);
                test.assertTrue(ItemStack.matches(plate, stack("mekenthalpy:" + metals.get(i) + "_plate", 1))
                                && press.energy().getEnergy() == 0,
                        "The mechanical press must make each plate without a die");
                var remelt = place(test, press.getBlockPos().east(2), Variant.MACHINE);
                put(test, remelt, RelativeSide.LEFT, 0, plate);
                remelt.energy().setEnergy(2_400);
                returns.add(remelt);
            }
            test.runAfterDelay(45, () -> {
                for (int i = 0; i < metals.size(); i++) {
                    checkOutput(test, returns.get(i), stack("minecraft:" + metals.get(i) + "_ingot", 1));
                }
                for (int i = 0; i < recyclers.size(); i++) {
                    checkOutput(test, recyclers.get(i), gearOutputs.get(i));
                }
                test.succeed();
            });
        });
    }

    @GameTest(template = "phase2", batch = "inductionExperienceClaims", timeoutTicks = 245)
    public static void extractionAndBothClaimPathsPreserveFractionalExperience(GameTestHelper test) {
        var level = test.getLevel();
        var pos = origin(test, 317);
        var tile = place(test, pos, Variant.BASIC);
        for (int line = 0; line < 3; line++) {
            put(test, tile, RelativeSide.LEFT, line, new ItemStack(Items.GRAVEL));
        }
        tile.energy().setEnergy(19_200);
        test.runAfterDelay(84, () -> {
            var front = port(test, tile, RelativeSide.FRONT);
            test.assertTrue(front.extractItem(0, 64, false).is(Items.FLINT) && front.extractItem(1, 64, false).is(Items.FLINT)
                            && front.extractItem(2, 64, false).is(Items.FLINT) && tile.availableExperience() == 1
                            && fraction(test, tile) == 50 && tile.energy().getEnergy() == 0,
                    "Three automated extractions must leave all 1.50 XP in the factory");
            var player = InnovationEquipmentTest.player(test);
            var guest = InnovationEquipmentTest.player(test);
            try {
                tile.setOwnerUUID(player.getUUID());
                tile.getSecurity().setMode(SecurityMode.PRIVATE);
                var forbidden = open(guest, tile);
                test.assertTrue(!MachineAugmentControl.claimExperience(guest, forbidden.containerId),
                        "An unauthorized viewer must not drain a private machine");
                var menu = open(player, tile);
                int before = player.totalExperience;
                test.assertTrue(MachineAugmentControl.claimExperience(player, menu.containerId)
                                && !MachineAugmentControl.claimExperience(player, menu.containerId)
                                && player.totalExperience == before + 1 && tile.availableExperience() == 0 && fraction(test, tile) == 50,
                        "The owner can claim one whole point once; the half point stays");
            } finally {
                level.getServer().getPlayerList().remove(guest);
                level.getServer().getPlayerList().remove(player);
            }
            tile.getSecurity().setMode(SecurityMode.PUBLIC);
            put(test, tile, RelativeSide.LEFT, 0, new ItemStack(Items.GRAVEL));
            tile.energy().setEnergy(6_400);
            test.runAfterDelay(84, () -> {
                test.assertTrue(tile.availableExperience() == 1 && fraction(test, tile) == 0,
                        "A fourth output must convert the retained halves into a whole point");
                var condenserPos = pos.west(2);
                level.setBlockAndUpdate(condenserPos, AlchemyDeviceBlocks.CONDENSER.get().defaultBlockState()
                        .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
                var condenser = (ExperienceCondenserTile) level.getBlockEntity(condenserPos);
                var tankPos = condenserPos.south(2);
                level.setBlockAndUpdate(tankPos, MekanismBlocks.BASIC_FLUID_TANK.get().defaultBlockState());
                level.setBlockAndUpdate(condenserPos.south(), MekanismBlocks.BASIC_MECHANICAL_PIPE.get().defaultBlockState());
                var tank = (TileEntityFluidTank) level.getBlockEntity(tankPos);
                test.runAfterDelay(45, () -> {
                    test.assertTrue(tile.availableExperience() == 0 && condenser.output().isEmpty()
                                    && tank.fluidTank.getFluid().is(ExperienceFluid.SOURCE.get()) && tank.fluidTank.getFluidAmount() == 20,
                            "The last point must reach the tank through a real MEK pipe as exactly 20 mB");
                    test.succeed();
                });
            });
        });
    }

    @GameTest(template = "phase2", batch = "inductionExperienceTransfer", timeoutTicks = 205)
    public static void recyclingPaysOnlyNonCurseEnchantmentsAndCarriesExperienceWhenMoved(GameTestHelper test) {
        var pos = origin(test, 324);
        var level = test.getLevel();
        var tile = place(test, pos, Variant.MACHINE);
        var helmet = new ItemStack(Items.GOLDEN_HELMET);
        helmet.setDamageValue(helmet.getMaxDamage() - 1);
        var enchants = level.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        var protection = enchants.getHolderOrThrow(Enchantments.PROTECTION);
        helmet.enchant(protection, 2);
        helmet.enchant(enchants.getHolderOrThrow(Enchantments.BINDING_CURSE), 1);
        int expected = protection.value().getMinCost(2) + 1;
        put(test, tile, RelativeSide.LEFT, 0, helmet);
        tile.energy().setEnergy(4_800);
        test.runAfterDelay(86, () -> {
            checkOutput(test, tile, new ItemStack(Items.GOLD_INGOT, 3));
            test.assertTrue(tile.availableExperience() == expected && fraction(test, tile) == 20,
                    "Enchantment recycling must exclude the curse and preserve the recipe's fractional reward");
            var restored = reload(test, tile);
            var player = InnovationEquipmentTest.player(test);
            try {
                player.setPos(Vec3.atBottomCenterOf(pos.south()));
                var installer = MekanismItems.BASIC_TIER_INSTALLER.asStack();
                player.setItemInHand(InteractionHand.MAIN_HAND, installer);
                var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false);
                test.assertTrue(installer.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction()
                                && restored.isRemoved(), "A native tier installer must replace the restored single machine");
                var upgraded = (InductionReclaimerTile) level.getBlockEntity(pos);
                test.assertTrue(upgraded.availableExperience() == expected && fraction(test, upgraded) == 20,
                        "The factory must retain whole points and remainder");
                var dropped = Block.getDrops(upgraded.getBlockState(), level, pos, upgraded, player, new ItemStack(Items.DIAMOND_PICKAXE));
                test.assertTrue(dropped.size() == 1 && dropped.getFirst().is(Variant.BASIC.block().asItem()),
                        "Loot for the factory must contain exactly one machine item");
                level.removeBlock(pos, false);
                var target = pos.east(2);
                level.setBlockAndUpdate(target.below(), Blocks.STONE.defaultBlockState());
                var item = dropped.getFirst();
                player.setItemInHand(InteractionHand.MAIN_HAND, item);
                var floor = new BlockHitResult(Vec3.atCenterOf(target.below()).add(0, .49, 0), Direction.UP, target.below(), false);
                test.assertTrue(((BlockItem) item.getItem()).place(new BlockPlaceContext(new UseOnContext(player, InteractionHand.MAIN_HAND, floor)))
                        .consumesAction() && item.isEmpty(), "Reinstall the actual loot item once");
                var newTile = (InductionReclaimerTile) level.getBlockEntity(target);
                test.assertTrue(newTile.availableExperience() == expected && fraction(test, newTile) == 20,
                        "The machine's loot and placement must preserve both experience components exactly once");
                test.succeed();
            } finally {
                level.getServer().getPlayerList().remove(player);
            }
        });
    }

    @GameTest(template = "phase2", batch = "inductionExperienceCapacity", timeoutTicks = 200)
    public static void fullExperienceKeepsProcessingAndCreditsNewRoom(GameTestHelper test) {
        var pos = origin(test, 331);
        var nearFull = loadWithExperience(test, pos, 1_599, 75);
        var full = loadWithExperience(test, pos.east(2), 1_600, 0);
        for (var tile : List.of(nearFull, full)) {
            put(test, tile, RelativeSide.LEFT, 0, new ItemStack(Items.GRAVEL));
            tile.energy().setEnergy(6_400);
        }

        var blocked = full.getInventorySlots(null).get(2);
        blocked.setStack(new ItemStack(Items.FLINT, 64));
        test.runAfterDelay(6, () -> {
            test.assertTrue(full.progressTicks() == 0 && full.energy().getEnergy() == 6_400
                            && full.getInventorySlots(null).getFirst().getCount() == 1 && blocked.getCount() == 64,
                    "A real output blockage must still pause without spending energy or inputs");
            blocked.setEmpty();
            test.runAfterDelay(86, () -> {
                for (var tile : List.of(nearFull, full)) {
                    checkOutput(test, tile, new ItemStack(Items.FLINT));
                    test.assertTrue(tile.availableExperience() == 1_600 && fraction(test, tile) == 0,
                            "Either finish at the cap or credit the part of the reward that fits");
                }

                var restored = reload(test, full);
                var player = InnovationEquipmentTest.player(test);
                try {
                    var menu = open(player, restored);
                    test.assertTrue(MachineAugmentControl.claimExperience(player, menu.containerId)
                                    && player.totalExperience == 1_600
                                    && !MachineAugmentControl.claimExperience(player, menu.containerId),
                            "Claim the saved maximum once, with no deferred overflow reward");
                } finally {
                    test.getLevel().getServer().getPlayerList().remove(player);
                }
                put(test, restored, RelativeSide.LEFT, 0, new ItemStack(Items.GRAVEL));
                restored.energy().setEnergy(6_400);
                test.runAfterDelay(86, () -> {
                    checkOutput(test, restored, new ItemStack(Items.FLINT));
                    test.assertTrue(restored.availableExperience() == 0 && fraction(test, restored) == 50,
                            "New processing must credit fresh fractional experience after the balance was taken");
                    test.succeed();
                });
            });
        });
    }

    private static InductionReclaimerTile loadWithExperience(GameTestHelper test, BlockPos pos, int points, int hundredths) {
        var level = test.getLevel();
        var base = place(test, pos, Variant.MACHINE);
        var saved = base.saveWithFullMetadata(level.registryAccess());
        saved.putInt(XP, points);
        saved.putInt(FRACTION, hundredths);
        var tile = (InductionReclaimerTile) BlockEntity.loadStatic(pos, base.getBlockState(), saved, level.registryAccess());
        level.setBlockEntity(tile);
        return tile;
    }

    private static InductionReclaimerMenu open(ServerPlayer player, InductionReclaimerTile tile) {
        player.setPos(Vec3.atBottomCenterOf(tile.getBlockPos().south()));
        var menu = new InductionReclaimerMenu(27, player.getInventory(), tile);
        player.containerMenu = menu;
        return menu;
    }

    private static InductionReclaimerTile reload(GameTestHelper test, InductionReclaimerTile old) {
        var level = test.getLevel();
        var tile = (InductionReclaimerTile) BlockEntity.loadStatic(old.getBlockPos(), old.getBlockState(),
                old.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
        level.setBlockEntity(tile);
        return tile;
    }

    private static int fraction(GameTestHelper test, InductionReclaimerTile tile) {
        return tile.saveWithoutMetadata(test.getLevel().registryAccess()).getInt(FRACTION);
    }

    private static void checkOutput(GameTestHelper test, InductionReclaimerTile tile, ItemStack expected) {
        var output = port(test, tile, RelativeSide.FRONT).extractItem(0, 64, false);
        test.assertTrue(ItemStack.matches(output, expected) && tile.energy().getEnergy() == 0 && tile.getInventorySlots(null).getFirst().isEmpty(),
                "Induction must finish exactly " + expected + " for the supplied inputs and energy");
    }

    private static ItemStack stack(String id, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElseThrow(), count);
    }

    private static BlockPos origin(GameTestHelper test, int height) {
        var at = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(at);
        return new BlockPos(chunk.getMinBlockX() + 4, at.getY() + height, chunk.getMinBlockZ() + 6);
    }

    private static InductionReclaimerTile place(GameTestHelper test, BlockPos pos, Variant variant) {
        // Another test may have left a filled machine here.
        test.getLevel().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        test.getLevel().setBlockAndUpdate(pos, variant.block().defaultBlockState());
        return (InductionReclaimerTile) test.getLevel().getBlockEntity(pos);
    }

    private static IItemHandler port(GameTestHelper test, InductionReclaimerTile tile, RelativeSide side) {
        return test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, tile.getBlockPos(), side.getDirection(tile.getDirection()));
    }

    private static void put(GameTestHelper test, InductionReclaimerTile tile, RelativeSide side, int lane, ItemStack stack) {
        test.assertTrue(port(test, tile, side).insertItem(lane, stack, false).isEmpty(), "Native input must accept " + stack);
    }

    private record Melt(String input, String output) {
    }
}
