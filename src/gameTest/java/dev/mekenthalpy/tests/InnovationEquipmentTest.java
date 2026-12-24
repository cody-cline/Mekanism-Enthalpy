package dev.mekenthalpy.tests;

import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.item.innovation.InnovationItems;
import dev.mekenthalpy.item.innovation.InnovationMiningTool;
import dev.mekenthalpy.item.innovation.PortableMagnetItem;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.List;
import java.util.function.Consumer;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tile.TileEntityEnergyCube;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent.BlockToolModificationEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class InnovationEquipmentTest {
    static final BlockPos CENTER = new BlockPos(1, 1, 1);

    @GameTest(template = "phase2")
    public static void poweredSawUsesNativeAxeTransformationsAndChargesOnlyChangedBlocks(GameTestHelper test) {
        var level = test.getLevel();
        var center = test.absolutePos(CENTER).above(12);
        var player = player(test);
        var log = Blocks.OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
        level.setBlockAndUpdate(center, log);
        level.setBlockAndUpdate(center.east(), Blocks.OXIDIZED_COPPER.defaultBlockState());
        level.setBlockAndUpdate(center.west(), Blocks.WAXED_COPPER_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(center.south(), log);
        level.setBlockAndUpdate(center.north(), log);
        Consumer<BlockToolModificationEvent> deny = event -> {
            if (event.getLevel() == level && event.getPos().equals(center.south())) {
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(deny);
        try {
            player.setPos(Vec3.atBottomCenterOf(center.above()));
            var saw = InnovationItems.SAW.toStack();
            player.setItemInHand(InteractionHand.MAIN_HAND, saw);
            fill(saw, 600);
            test.assertTrue(!click(test, player, center.south(), saw) && energy(saw) == 600
                            && level.getBlockState(center.south()).equals(log),
                    "A canceled native tool modification must leave both charge and block untouched");
            test.assertTrue(click(test, player, center, saw)
                            && level.getBlockState(center).is(Blocks.STRIPPED_OAK_LOG)
                            && level.getBlockState(center).getValue(RotatedPillarBlock.AXIS) == Direction.Axis.X
                            && energy(saw) == 400, "Stripping must preserve direction and spend exactly one use");
            test.assertTrue(click(test, player, center.east(), saw) && level.getBlockState(center.east()).is(Blocks.WEATHERED_COPPER)
                            && energy(saw) == 200, "Copper scraping must remove one oxidation stage");
            test.assertTrue(click(test, player, center.west(), saw) && level.getBlockState(center.west()).is(Blocks.COPPER_BLOCK)
                            && energy(saw) == 0, "Wax removal must spend the final powered use");
            test.assertTrue(!click(test, player, center.north(), saw) && level.getBlockState(center.north()).equals(log),
                    "An empty saw must leave a convertible block unchanged");
            test.succeed();
        } finally {
            NeoForge.EVENT_BUS.unregister(deny);
            level.getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "phase2")
    public static void selectingSmallerRangesSurvivesReadbackAndLimitsDrillAndSaw(GameTestHelper test) {
        var level = test.getLevel();
        var center = test.absolutePos(CENTER).above(16);
        var tree = center.above(3);
        for (var at : BlockPos.betweenClosed(center.offset(-2, 0, -2), center.offset(2, 0, 2))) {
            level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
        }
        for (int i = 0; i < 20; i++) {
            level.setBlockAndUpdate(tree.above(i), Blocks.SPRUCE_LOG.defaultBlockState());
        }
        var player = player(test);
        try {
            var drill = InnovationItems.DRILL.toStack();
            var saw = InnovationItems.SAW.toStack();
            for (var tool : List.of(drill, saw)) {
                var equipment = (InnovationMiningTool) tool.getItem();
                test.assertTrue(equipment.installIntegral(level, tool, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack())
                                == MachineUpgrades.InstallResult.INSTALLED
                                && MachineUpgrades.installEquipmentAugment(level, tool, 0, EnthalpyItems.RADIAL_ENHANCEMENT_AUGMENT.toStack())
                                == MachineUpgrades.InstallResult.INSTALLED, "Install the actual integral and radial components");
                activate(player, tool);
                activate(player, tool);
            }
            drill = reload(test, drill);
            fill(drill, 2_000);
            player.setPos(Vec3.atBottomCenterOf(center.above(2)));
            player.setItemInHand(InteractionHand.MAIN_HAND, drill);
            player.setXRot(90);
            test.assertTrue(player.gameMode.destroyBlock(center) && energy(drill) == 200
                            && level.isEmptyBlock(center.offset(1, 0, 1))
                            && level.getBlockState(center.offset(2, 0, 0)).is(Blocks.STONE),
                    "The reloaded drill must use the smaller 3×3 plane despite having a 9×9 maximum");
            saw = reload(test, saw);
            fill(saw, 4_000);
            player.setPos(Vec3.atBottomCenterOf(tree.east()));
            player.setItemInHand(InteractionHand.MAIN_HAND, saw);
            test.assertTrue(player.gameMode.destroyBlock(tree) && energy(saw) == 600
                            && level.isEmptyBlock(tree.above(16)) && level.getBlockState(tree.above(17)).is(Blocks.SPRUCE_LOG),
                    "The reloaded saw must remove just sixteen additional connected logs");
            test.succeed();
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "phase2")
    public static void miningEnchantmentsUseNativeEligibilityAndDrops(GameTestHelper test) {
        var level = test.getLevel();
        var enchantments = level.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        var silk = enchantments.getHolderOrThrow(Enchantments.SILK_TOUCH);
        var candidates = List.<Holder<Enchantment>>of(silk, enchantments.getHolderOrThrow(Enchantments.FORTUNE),
                enchantments.getHolderOrThrow(Enchantments.EFFICIENCY));
        for (var item : List.of(InnovationItems.DRILL, InnovationItems.SAW)) {
            var tool = item.toStack();
            var offered = EnchantmentHelper.getAvailableEnchantmentResults(35, tool, candidates.stream()).stream()
                    .map(entry -> entry.enchantment).toList();
            test.assertTrue(offered.containsAll(candidates),
                    "Both powered tools must enter the native Efficiency, Silk Touch and Fortune slots");
        }
        var player = player(test);
        try {
            player.giveExperienceLevels(25);
            var center = test.absolutePos(CENTER).above(17);
            level.setBlockAndUpdate(center.west(), Blocks.ANVIL.defaultBlockState());
            level.setBlockAndUpdate(center, Blocks.DIAMOND_ORE.defaultBlockState());
            player.setPos(Vec3.atBottomCenterOf(center.east()));
            var menu = new AnvilMenu(43, player.getInventory(), ContainerLevelAccess.create(level, center.west()));
            player.containerMenu = menu;
            menu.getSlot(0).set(InnovationItems.DRILL.toStack());
            menu.getSlot(1).set(EnchantedBookItem.createForEnchantment(new EnchantmentInstance(silk, 1)));
            var drill = menu.getSlot(2).getItem().copy();
            player.closeContainer();
            test.assertTrue(EnchantmentHelper.getItemEnchantmentLevel(silk, drill) == 1, "Apply Silk Touch through the real anvil");
            fill(drill, InnovationMiningTool.COST);
            player.setItemInHand(InteractionHand.MAIN_HAND, drill);
            test.assertTrue(player.gameMode.destroyBlock(center) && energy(drill) == 0
                            && level.getEntitiesOfClass(ItemEntity.class, new AABB(center).inflate(1)).stream()
                                    .anyMatch(drop -> ItemStack.matches(drop.getItem(), new ItemStack(Blocks.DIAMOND_ORE))),
                    "A charged, enchanted drill must use the vanilla ore drop and pay exactly once");
            test.succeed();
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "phase2", timeoutTicks = 80)
    public static void poweredToolsChargeInTheNativeEnergyCube(GameTestHelper test) {
        test.setBlock(CENTER, MekanismBlocks.BASIC_ENERGY_CUBE.get());
        TileEntityEnergyCube cube = test.getBlockEntity(CENTER);
        var variants = List.of(InnovationItems.DRILL, InnovationItems.SAW, InnovationItems.MAGNET);
        for (var item : variants) {
            var id = item.getId();
            test.assertTrue(test.getLevel().getRecipeManager().byKey(id.withPath("innovation/" + id.getPath())).isPresent(),
                    "A survival crafting recipe must load for " + item.getId());
        }
        chargeNext(test, cube, variants.stream().map(item -> new ItemStack(item.get())).toList(), 0);
    }

    private static void chargeNext(GameTestHelper test, TileEntityEnergyCube cube, List<ItemStack> equipment, int index) {
        var storage = cube.getEnergyContainer();
        var slot = cube.getInventorySlots(null).get(1);
        var item = equipment.get(index);
        storage.setEnergy(5_000);
        slot.setStack(item);
        test.runAfterDelay(4, () -> {
            var charged = slot.getStack();
            test.assertTrue(charged.is(item.getItem()) && energy(charged) == 2_000 && storage.getEnergy() == 0,
                    "The native Mekanism charge slot must convert 5000 J into 2000 FE for " + item.getItem());
            if (index + 1 == equipment.size()) {
                test.succeed();
            } else {
                chargeNext(test, cube, equipment, index + 1);
            }
        });
    }

    @GameTest(template = "phase2", timeoutTicks = 70)
    public static void drillPaysForExactlyTheBlocksActuallyMined(GameTestHelper test) {
        var level = test.getLevel();
        var center = test.absolutePos(CENTER);
        for (var at : BlockPos.betweenClosed(center.offset(-1, 0, -1), center.offset(1, 0, 1))) {
            level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
        }
        var player = player(test);
        try {
            var drill = InnovationItems.DRILL.toStack();
            fill(drill, 3 * InnovationMiningTool.COST);
            activate(player, drill);
            player.setXRot(90);
            test.assertTrue(player.gameMode.destroyBlock(center), "Native digging must accept the powered drill");
            int remaining = 0;
            for (var at : BlockPos.betweenClosed(center.offset(-1, 0, -1), center.offset(1, 0, 1))) {
                if (level.getBlockState(at).is(Blocks.STONE)) {
                    remaining++;
                }
            }
            test.assertTrue(level.isEmptyBlock(center) && remaining == 6 && energy(drill) == 0
                            && !drill.isCorrectToolForDrops(Blocks.STONE.defaultBlockState()),
                    "A 600 FE drill in 3x3 mode must harvest three blocks, remaining blocks " + remaining
                            + ", energy " + energy(drill) + ", item " + drill.save(level.registryAccess()));
            test.succeed();
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "phase2")
    public static void sawFollowsMatchingLogsAndUpgradePreservesCharge(GameTestHelper test) {
        var level = test.getLevel();
        var center = test.absolutePos(CENTER);
        level.setBlockAndUpdate(center, Blocks.OAK_LOG.defaultBlockState());
        level.setBlockAndUpdate(center.above(), Blocks.OAK_LOG.defaultBlockState());
        level.setBlockAndUpdate(center.above(2), Blocks.OAK_LOG.defaultBlockState());
        level.setBlockAndUpdate(center.above().east(), Blocks.BIRCH_LOG.defaultBlockState());
        var player = player(test);
        try {
            var saw = InnovationItems.SAW.toStack();
            fill(saw, 1_000);
            player.setItemInHand(InteractionHand.MAIN_HAND, saw);
            var upgrade = EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack();
            player.setItemInHand(InteractionHand.OFF_HAND, upgrade);
            player.setShiftKeyDown(true);
            saw.getItem().use(level, player, InteractionHand.MAIN_HAND);
            player.setShiftKeyDown(false);
            test.assertTrue(upgrade.isEmpty() && saw.getCapability(Capabilities.EnergyStorage.ITEM).getMaxEnergyStored() == 100_000
                            && energy(saw) == 1_000,
                    "Installing one existing hardened component must double capacity while preserving charge");
            var saved = reload(test, saw);
            activate(player, saved);
            test.assertTrue(player.gameMode.destroyBlock(center) && level.isEmptyBlock(center.above())
                            && level.isEmptyBlock(center.above(2)) && level.getBlockState(center.above().east()).is(Blocks.BIRCH_LOG)
                            && energy(saved) == 400,
                    "The saw must pay per matching log and leave a neighboring species intact, center " + level.getBlockState(center)
                            + ", top " + level.getBlockState(center.above()) + ", saw " + saved.save(level.registryAccess()));
            test.succeed();
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "phase2", timeoutTicks = 40)
    public static void magnetFiltersItemsAndSpendsOnePullFee(GameTestHelper test) {
        var level = test.getLevel();
        test.runAfterDelay(5 - level.getGameTime() % 5, () -> {
            var player = player(test);
            try {
                var center = test.absolutePos(CENTER);
                for (var at : BlockPos.betweenClosed(center.offset(-1, 0, -1), center.offset(1, 3, 1))) {
                    level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
                }
                player.setPos(center.getX() + 0.5, center.getY() + 1, center.getZ() + 0.5);
                var magnet = InnovationItems.MAGNET.toStack();
                fill(magnet, PortableMagnetItem.COST);
                activate(player, magnet);
                player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.IRON_INGOT));
                player.setShiftKeyDown(true);
                magnet.getItem().use(level, player, InteractionHand.MAIN_HAND);
                player.setShiftKeyDown(false);
                var match = new ItemEntity(level, player.getX() + 1.1, player.getY() + 0.5, player.getZ(), new ItemStack(Items.IRON_INGOT));
                var other = new ItemEntity(level, player.getX() - 1.1, player.getY() + 0.5, player.getZ(), new ItemStack(Items.GOLD_INGOT));
                for (var entity : List.of(match, other)) {
                    entity.setDeltaMovement(Vec3.ZERO);
                    entity.setNoPickUpDelay();
                    test.assertTrue(level.addFreshEntity(entity) && player.hasLineOfSight(entity),
                            "A real visible dropped item is required for the attraction test");
                }
                InnovationItems.MAGNET.get().inventoryTick(magnet, level, player, 0, true);
                test.assertTrue(match.getDeltaMovement().x < 0 && other.getDeltaMovement().equals(Vec3.ZERO) && energy(magnet) == 0,
                        "One matching object must move and spend 25 FE, got time " + level.getGameTime() % 5
                                + ", matched " + match.getDeltaMovement() + ", rejected " + other.getDeltaMovement()
                                + ", magnet " + magnet.save(level.registryAccess()));
                test.succeed();
            } finally {
                level.getServer().getPlayerList().remove(player);
            }
        });
    }

    @GameTest(template = "phase2", batch = "magnetPulse")
    public static void magnetPulseMovesOnlyAnAffordableVisibleTarget(GameTestHelper test) {
        var level = test.getLevel();
        var player = player(test);
        try {
            var start = test.absolutePos(CENTER).above(24);
            var anchor = start.east(12).above();
            level.setBlockAndUpdate(anchor, Blocks.STONE.defaultBlockState());
            player.setPos(Vec3.atBottomCenterOf(start));
            player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(anchor));
            var magnet = InnovationItems.MAGNET.toStack();
            fill(magnet, 249);
            player.setItemInHand(InteractionHand.MAIN_HAND, magnet);
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.IRON_INGOT));
            player.setShiftKeyDown(true);
            magnet.getItem().use(level, player, InteractionHand.MAIN_HAND);
            player.setShiftKeyDown(false);
            var closest = pulseDrop(test, anchor.west(), Items.IRON_INGOT);
            var further = pulseDrop(test, anchor.west(2), Items.IRON_INGOT);
            var wrong = pulseDrop(test, anchor.north().west(), Items.GOLD_INGOT);
            var delayed = pulseDrop(test, anchor.south().west(), Items.IRON_INGOT);
            delayed.setDefaultPickUpDelay();
            test.assertTrue(player.gameMode.useItem(player, level, magnet, InteractionHand.MAIN_HAND).consumesAction(),
                    "A normal right-click must trigger the remote pulse over twelve blocks away");
            test.assertTrue(closest.distanceToSqr(player) == 0 && further.distanceToSqr(player) > 64
                            && wrong.distanceToSqr(player) > 64 && delayed.distanceToSqr(player) > 64 && energy(magnet) == 24,
                    "Only the affordable nearest accepted item may move and the pulse must cost exactly 225 FE");
            test.succeed();
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
    }

    private static ItemEntity pulseDrop(GameTestHelper test, BlockPos pos, net.minecraft.world.item.Item item) {
        var level = test.getLevel();
        var at = Vec3.atCenterOf(pos);
        var drop = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(item));
        drop.setNoPickUpDelay();
        test.assertTrue(level.addFreshEntity(drop), "The pulse requires an actual dropped item");
        return drop;
    }

    static ServerPlayer player(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        player.setGameMode(GameType.SURVIVAL);
        var home = test.absolutePos(CENTER);
        player.setPos(home.getX() + 0.5, home.getY() + 1.5, home.getZ() + 1.25);
        return player;
    }

    static void activate(ServerPlayer player, ItemStack item) {
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        player.setShiftKeyDown(true);
        item.getItem().use(player.level(), player, InteractionHand.MAIN_HAND);
        player.setShiftKeyDown(false);
    }

    static ItemStack reload(GameTestHelper test, ItemStack stack) {
        var registries = test.getLevel().registryAccess();
        return ItemStack.parse(registries, stack.save(registries)).orElseThrow();
    }

    static void fill(ItemStack stack, int amount) {
        var tank = stack.getCapability(Capabilities.EnergyStorage.ITEM);
        for (int remaining = amount; remaining > 0; ) {
            int accepted = tank.receiveEnergy(remaining, false);
            if (accepted == 0) throw new IllegalStateException("Fixture energy storage is full");
            remaining -= accepted;
        }
    }

    /** The tools never hand charge back, so set what remains after use directly. */
    @SuppressWarnings("unchecked")
    static void spend(ItemStack stack, int amount) {
        var charge = (DataComponentType<Integer>) BuiltInRegistries.DATA_COMPONENT_TYPE.get(ResourceLocation.parse("mekenthalpy:field_energy"));
        stack.set(charge, energy(stack) - amount);
    }

    static int energy(ItemStack stack) {
        return stack.getCapability(Capabilities.EnergyStorage.ITEM).getEnergyStored();
    }

    private static boolean click(GameTestHelper test, ServerPlayer player, BlockPos pos, ItemStack stack) {
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0.49, 0), Direction.UP, pos, false);
        return player.gameMode.useItemOn(player, test.getLevel(), stack, InteractionHand.MAIN_HAND, hit).consumesAction();
    }
}
