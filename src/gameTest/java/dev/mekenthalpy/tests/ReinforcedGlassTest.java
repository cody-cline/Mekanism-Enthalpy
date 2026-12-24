package dev.mekenthalpy.tests;

import dev.mekenthalpy.machine.InductionReclaimerBlocks.Variant;
import dev.mekenthalpy.machine.InductionReclaimerTile;
import dev.mekenthalpy.material.FoundationMaterials;
import java.util.List;
import mekanism.api.RelativeSide;
import mekanism.common.item.ItemConfigurator.ConfiguratorMode;
import mekanism.common.registries.MekanismDataComponents;
import mekanism.common.registries.MekanismItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.entity.projectile.WitherSkull;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class ReinforcedGlassTest {
    private static final int BATCH_ENERGY = 4_800;
    private static final int BASE_ENERGY = 12_000;
    private static final List<String> FINISHES = List.of("obsidian", "signalum", "lumium", "enderium");

    @GameTest(template = "phase2", batch = "reinforcedGlassManufacturing", timeoutTicks = 845)
    public static void baseGlassFeedsAllThreeFinishesThroughInduction(GameTestHelper test) {
        var basePos = origin(test, 322);
        var base = placeReclaimer(test, basePos);
        put(test, base, RelativeSide.LEFT, new ItemStack(Items.OBSIDIAN, 3));
        put(test, base, RelativeSide.BACK, new ItemStack(Items.QUARTZ, 3));
        put(test, base, RelativeSide.TOP, new ItemStack(Items.RED_SAND, 3));
        base.energy().setEnergy(3L * BASE_ENERGY);
        test.runAfterDelay(723, () -> {
            var clear = port(test, base, RelativeSide.FRONT).extractItem(0, 64, false);
            test.assertTrue(ItemStack.matches(clear, new ItemStack(glass("obsidian"), 6))
                            && base.energy().getEnergy() == 0 && port(test, base, RelativeSide.TOP).getStackInSlot(0).isEmpty(),
                    "Three batches must turn obsidian, quartz and red sand into six base glass blocks");
            var machines = List.of(placeReclaimer(test, basePos.above(3)), placeReclaimer(test, basePos.above(6)),
                    placeReclaimer(test, basePos.above(9)));
            var metals = List.of(material("signalum_dust"), material("lumium_ingot"), material("enderium_dust"));
            for (int i = 0; i < machines.size(); i++) {
                var tile = machines.get(i);
                put(test, tile, RelativeSide.LEFT, clear.copyWithCount(2));
                put(test, tile, RelativeSide.BACK, metals.get(i));
                tile.energy().setEnergy(BATCH_ENERGY);
            }
            test.runAfterDelay(85, () -> {
                for (int i = 0; i < machines.size(); i++) {
                    var tile = machines.get(i);
                    var result = port(test, tile, RelativeSide.FRONT).extractItem(0, 64, false);
                    test.assertTrue(ItemStack.matches(result, new ItemStack(glass(FINISHES.get(i + 1)), 2))
                                    && tile.energy().getEnergy() == 0
                                    && tile.getInventorySlots(null).get(0).isEmpty() && tile.getInventorySlots(null).get(1).isEmpty(),
                            "Each finish must consume two base blocks, one alloy, and exactly 4,800 J");
                }
                test.succeed();
            });
        });
    }

    @GameTest(template = "phase2", batch = "reinforcedGlassCraftingAndLoot")
    public static void fireChargeAndSilkTouchReturnTheCorrectVariant(GameTestHelper test) {
        var level = test.getLevel();
        var pos = origin(test, 335);
        var pick = new ItemStack(Items.IRON_PICKAXE);
        var silk = pick.copy();
        silk.enchant(level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.SILK_TOUCH), 1);
        for (String finish : FINISHES) {
            var block = glass(finish);
            var state = block.defaultBlockState();
            var glassItem = new ItemStack(glass("obsidian"));
            var grid = finish.equals("obsidian")
                    ? List.of(new ItemStack(Items.OBSIDIAN), new ItemStack(Items.SAND), new ItemStack(Items.QUARTZ), new ItemStack(Items.FIRE_CHARGE))
                    : List.of(glassItem, glassItem.copy(), material(finish + "_ingot"), new ItemStack(Items.FIRE_CHARGE));
            var recipe = (CraftingRecipe) level.getRecipeManager().byKey(FoundationMaterials.id("reinforced_glass/fire_charge/" + finish))
                    .orElseThrow().value();
            var input = CraftingInput.of(2, 2, grid);
            var expected = new ItemStack(block);
            var drops = Block.getDrops(state, level, pos, null, null, silk);
            test.assertTrue(recipe.matches(input, level) && ItemStack.matches(recipe.assemble(input, level.registryAccess()), expected.copyWithCount(2))
                            && drops.size() == 1 && ItemStack.matches(drops.getFirst(), expected)
                            && Block.getDrops(state, level, pos, null, null, pick).isEmpty(),
                    "Crafting and Silk Touch must return the correct finish, and an ordinary pick must drop nothing");
        }
        test.succeed();
    }

    @GameTest(template = "phase2", batch = "reinforcedGlassEffects", timeoutTicks = 145)
    public static void glassPowersLightsAndBlocksNaturallyTriggeredTeleport(GameTestHelper test) {
        var level = test.getLevel();
        var signal = origin(test, 342);
        var lumium = signal.above(5);
        var enderium = lumium.east(4);
        var lamp = signal.north();
        level.setBlockAndUpdate(lamp, Blocks.REDSTONE_LAMP.defaultBlockState());
        level.setBlockAndUpdate(signal, glass("signalum").defaultBlockState());
        level.setBlockAndUpdate(lumium, glass("lumium").defaultBlockState());
        level.setBlockAndUpdate(enderium, glass("enderium").defaultBlockState());
        var zombie = EntityType.ZOMBIE.create(level);
        var cow = EntityType.COW.create(level);
        var enderman = EntityType.ENDERMAN.create(level);
        for (var mob : List.of(zombie, cow, enderman)) {
            mob.setNoAi(true);
        }
        standOn(zombie, lumium);
        standOn(cow, lumium);
        standOn(enderman, enderium);
        test.assertTrue(zombie.isOnFire() && !cow.isOnFire(),
                "Foot contact on Lumium must ignite undead and spare other mobs");
        test.assertTrue(NeoForge.EVENT_BUS.post(new EntityTeleportEvent.EnderEntity(enderman, 0, 100, 0)).isCanceled(),
                "Enderman teleport must be interrupted by contact");
        var player = InnovationEquipmentTest.player(test);
        try {
            var hit = new BlockHitResult(Vec3.atCenterOf(enderium), Direction.UP, enderium, false);
            var pearl = new ThrownEnderpearl(level, player);
            test.assertTrue(!NeoForge.EVENT_BUS.post(new EntityTeleportEvent.EnderPearl(player, 0, 100, 0, pearl, 5, hit)).isCanceled(),
                    "The player may teleport before stepping on the glass");
            standOn(player, enderium);
            test.assertTrue(NeoForge.EVENT_BUS.post(new EntityTeleportEvent.EnderPearl(player, 0, 100, 0, pearl, 5, hit)).isCanceled()
                            && NeoForge.EVENT_BUS.post(new EntityTeleportEvent.ChorusFruit(player, 0, 100, 0)).isCanceled()
                            && !NeoForge.EVENT_BUS.post(new EntityTeleportEvent.TeleportCommand(player, 0, 100, 0)).isCanceled(),
                    "Enderium must stop pearl and chorus teleports while preserving the teleport command");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        // Put the entity on an ordinary block so real ticks can expire the effect without renewing it.
        var off = enderium.below(3);
        level.setBlockAndUpdate(off, Blocks.STONE.defaultBlockState());
        enderman.setPos(off.getX() + .5, off.getY() + 1, off.getZ() + .5);
        level.addFreshEntity(enderman);
        test.runAfterDelay(107, () -> {
            test.assertTrue(level.getBlockState(lamp).getValue(BlockStateProperties.LIT)
                            && level.getBrightness(LightLayer.BLOCK, lumium.north()) == 14
                            && level.getBlockState(enderium).getLightEmission() == 3
                            && !NeoForge.EVENT_BUS.post(new EntityTeleportEvent.EnderEntity(enderman, 0, 100, 0)).isCanceled(),
                    "Signalum must turn on the lamp, Lumium must light nearby blocks, and the teleport restriction must expire");
            enderman.discard();
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "reinforcedGlassProtection", timeoutTicks = 65)
    public static void explosionAndWitherCannotBreakGlassAndMekWrenchReturnsIt(GameTestHelper test) {
        var level = test.getLevel();
        var pos = origin(test, 355);
        var glass = glass("obsidian");
        var state = glass.defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        level.setBlockAndUpdate(pos.east(2), Blocks.STONE.defaultBlockState());
        var wither = EntityType.WITHER.create(level);
        var skull = new WitherSkull(EntityType.WITHER_SKULL, level);
        skull.setDangerous(true);
        var center = Vec3.atCenterOf(pos.east());
        var explosion = level.explode(null, center.x, center.y, center.z, 4, Level.ExplosionInteraction.TNT);
        test.assertTrue(level.getBlockState(pos).is(glass) && level.isEmptyBlock(pos.east(2))
                        && state.is(BlockTags.WITHER_IMMUNE) && !state.canEntityDestroy(level, pos, wither)
                        && skull.getBlockExplosionResistance(explosion, level, pos, state, state.getFluidState(), glass.getExplosionResistance()) == 1_000,
                "A destructive vanilla blast and both Wither protection paths must leave glass intact");
        var player = InnovationEquipmentTest.player(test);
        try {
            var configurator = MekanismItems.CONFIGURATOR.asStack();
            var hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0, .49, 0), Direction.UP, pos, false);
            player.setPos(pos.getX() + .5, pos.getY() + 1, pos.getZ() + 1.5);
            player.setItemInHand(InteractionHand.MAIN_HAND, configurator);
            player.setShiftKeyDown(true);
            player.gameMode.useItemOn(player, level, configurator, InteractionHand.MAIN_HAND, hit);
            test.assertTrue(level.getBlockState(pos).is(glass), "The default configuration mode must not dismantle glass");
            configurator.set(MekanismDataComponents.CONFIGURATOR_MODE, ConfiguratorMode.WRENCH);
            test.assertTrue(player.gameMode.useItemOn(player, level, configurator, InteractionHand.MAIN_HAND, hit).consumesAction()
                            && level.isEmptyBlock(pos), "The real Mekanism wrench mode must dismantle the block through normal interaction");
            var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1),
                    entity -> entity.getItem().is(glass.asItem()));
            test.assertTrue(drops.size() == 1 && drops.getFirst().getItem().getCount() == 1,
                    "Dismantling must create exactly one glass item");
            test.succeed();
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
    }

    private static Block glass(String finish) {
        return FoundationMaterials.block(finish + "_glass");
    }

    private static ItemStack material(String name) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("mekenthalpy", name)).orElseThrow());
    }

    private static void standOn(net.minecraft.world.entity.Entity entity, BlockPos block) {
        entity.setPos(block.getX() + .4, block.getY() + 1.05, block.getZ() + .5);
        entity.move(MoverType.SELF, new Vec3(.1, -.1, 0));
    }

    private static BlockPos origin(GameTestHelper test, int height) {
        var at = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(at);
        return new BlockPos(chunk.getMinBlockX() + 7, at.getY() + height, chunk.getMinBlockZ() + 7);
    }

    private static InductionReclaimerTile placeReclaimer(GameTestHelper test, BlockPos pos) {
        test.getLevel().setBlockAndUpdate(pos, Variant.MACHINE.block().defaultBlockState());
        return (InductionReclaimerTile) test.getLevel().getBlockEntity(pos);
    }

    private static void put(GameTestHelper test, InductionReclaimerTile tile, RelativeSide side, ItemStack stack) {
        test.assertTrue(port(test, tile, side).insertItem(0, stack, false).isEmpty(), "Native automation must accept the recipe material");
    }

    private static IItemHandler port(GameTestHelper test, InductionReclaimerTile tile, RelativeSide side) {
        return test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, tile.getBlockPos(), side.getDirection(tile.getDirection()));
    }
}
