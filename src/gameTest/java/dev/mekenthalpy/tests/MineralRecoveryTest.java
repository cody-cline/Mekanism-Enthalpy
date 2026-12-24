package dev.mekenthalpy.tests;

import dev.mekenthalpy.machine.InductionReclaimerBlocks.Variant;
import dev.mekenthalpy.machine.InductionReclaimerTile;
import java.util.List;
import mekanism.api.RelativeSide;
import mekanism.common.registries.MekanismItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class MineralRecoveryTest {
    private static final int NORMAL_ENERGY = 6_400;
    private static final int THERMAL_ENERGY = 8_000;
    private static final int FIXTURE_ENERGY = 4_800;
    private static final String FACTORY_WORK = "mekenthalpy_metal_reclaiming_lines";
    private static final String SINGLE_WORK = "mekenthalpy_metal_reclaiming_work";

    @GameTest(template = "phase2", templateNamespace = "mekenthalpycreateqa", batch = "mineralRecoveryCatalog", timeoutTicks = 185)
    public static void runsTheWholeMineralCatalogThroughNativePorts(GameTestHelper test) {
        var cases = List.of(
                new Ore(new ItemStack(Items.ANCIENT_DEBRIS), "minecraft:netherite_scrap", 2, 2, 14_400),
                new Ore(item("mekenthalpy:apatite_ore"), "mekenthalpy:apatite", 6, 7),
                new Ore(item("mekenthalpy:deepslate_cinnabar_ore"), "mekenthalpy:cinnabar", 1, 2, THERMAL_ENERGY),
                new Ore(new ItemStack(Items.COAL_ORE), "minecraft:coal", 1, 2),
                new Ore(new ItemStack(Items.DEEPSLATE_COPPER_ORE), "minecraft:copper_ingot", 5, 5),
                new Ore(new ItemStack(Items.DIAMOND_ORE), "minecraft:diamond", 1, 2),
                new Ore(new ItemStack(Items.EMERALD_ORE), "minecraft:emerald", 1, 2),
                new Ore(new ItemStack(Items.GOLD_ORE), "minecraft:gold_ingot", 1, 1),
                new Ore(new ItemStack(Items.DEEPSLATE_IRON_ORE), "minecraft:iron_ingot", 1, 1),
                new Ore(new ItemStack(Items.LAPIS_ORE), "minecraft:lapis_lazuli", 8, 9),
                new Ore(new ItemStack(Items.NETHER_QUARTZ_ORE), "minecraft:quartz", 1, 2),
                new Ore(new ItemStack(Items.REDSTONE_ORE), "minecraft:redstone", 3, 4),
                new Ore(item("mekenthalpy:sulfur_ore"), "mekanism:dust_sulfur", 3, 4),
                new Ore(new ItemStack(Items.RAW_IRON), "minecraft:iron_ingot", 1, 2),
                new Ore(new ItemStack(Items.RAW_GOLD), "minecraft:gold_ingot", 1, 2),
                new Ore(new ItemStack(Items.RAW_COPPER), "minecraft:copper_ingot", 1, 2),
                new Ore(item("mekanism:deepslate_tin_ore"), "mekanism:ingot_tin", 1, 1),
                new Ore(item("mekanism:lead_ore"), "mekanism:ingot_lead", 1, 1),
                new Ore(item("mekenthalpy:deepslate_nickel_ore"), "mekenthalpy:nickel_ingot", 1, 1, THERMAL_ENERGY),
                new Ore(item("mekenthalpy:silver_ore"), "mekenthalpy:silver_ingot", 1, 1, THERMAL_ENERGY),
                new Ore(item("mekanism:raw_tin"), "mekanism:ingot_tin", 1, 2),
                new Ore(item("mekanism:raw_lead"), "mekanism:ingot_lead", 1, 2),
                new Ore(item("mekenthalpy:raw_nickel"), "mekenthalpy:nickel_ingot", 1, 2, THERMAL_ENERGY),
                new Ore(item("mekenthalpy:raw_silver"), "mekenthalpy:silver_ingot", 1, 2, THERMAL_ENERGY),
                new Ore(new ItemStack(Items.GRAVEL), "minecraft:flint", 1, 1));
        var origin = origin(test, 363);
        var tiles = new java.util.ArrayList<InductionReclaimerTile>();
        for (int i = 0; i < cases.size(); i++) {
            var ore = cases.get(i);
            var tile = place(test, origin.offset(2 * (i % 3), 2 * (i / 9), 2 * ((i / 3) % 3)), Variant.MACHINE);
            put(test, tile, RelativeSide.LEFT, 0, ore.source());
            tile.energy().setEnergy(ore.energy());
            tiles.add(tile);
        }
        test.runAfterDelay(165, () -> {
            for (int i = 0; i < cases.size(); i++) {
                var ore = cases.get(i);
                var tile = tiles.get(i);
                var output = port(test, tile, RelativeSide.FRONT).extractItem(0, 64, false);
                test.assertTrue(output.is(item(ore.output()).getItem()) && output.getCount() >= ore.minimum()
                                && output.getCount() <= ore.maximum() && tile.energy().getEnergy() == 0
                                && port(test, tile, RelativeSide.LEFT).getStackInSlot(0).isEmpty(),
                        "Wrong fired result, input or energy for " + ore.source());
                String guaranteed = switch (BuiltInRegistries.ITEM.getKey(ore.source().getItem()).toString()) {
                    case "mekanism:raw_lead" -> "mekenthalpy:silver_nugget";
                    case "mekenthalpy:raw_nickel" -> "mekenthalpy:copper_nugget";
                    case "mekenthalpy:raw_silver" -> "mekanism:nugget_lead";
                    default -> null;
                };
                if (guaranteed != null) {
                    var side = port(test, tile, RelativeSide.RIGHT).extractItem(0, 64, false);
                    test.assertTrue(ItemStack.matches(side, item(guaranteed)), "One original byproduct must settle for " + ore.source());
                }
            }
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "mineralRecoveryFactory", timeoutTicks = 220)
    public static void blockedTailingsAndMissingCatalystPauseOneLineWithoutReroll(GameTestHelper test) {
        var tile = place(test, origin(test, 371), Variant.BASIC);
        put(test, tile, RelativeSide.LEFT, 0, new ItemStack(Items.PAPER));
        put(test, tile, RelativeSide.BACK, 0, new ItemStack(Items.PRISMARINE_SHARD));
        put(test, tile, RelativeSide.LEFT, 1, new ItemStack(Items.GRAVEL));
        tile.energy().setEnergy(FIXTURE_ENERGY + NORMAL_ENERGY);
        test.runAfterDelay(14, () -> {
            int paid = tile.progressTicks(0);
            var work = work(test, tile);
            var sampled = work.getCompound("mineral");
            test.assertTrue(paid > 0 && paid < 40 && sampled.getInt("primary") == 4 && sampled.getBoolean("secondary")
                            && sampled.getBoolean("tailings") && sampled.getBoolean("consume_catalyst"),
                    "The batch must record both products and catalyst consumption on its first paid tick");
            tile.getInventorySlots(null).get(1).setEmpty();
            test.runAfterDelay(6, () -> {
                test.assertTrue(tile.progressTicks(0) == paid && tile.progressTicks(1) > paid && work(test, tile).equals(work),
                        "Removing the catalyst must pause only the affected production line");
                int gravelPaid = tile.progressTicks(1);
                var restored = loadRegion(test, tile);
                test.assertTrue(work(test, restored).equals(work) && restored.progressTicks(1) == gravelPaid,
                        "Both affected and unaffected lines must retain paid ticks and samples across a chunk save");
                put(test, restored, RelativeSide.BACK, 0, new ItemStack(Items.PRISMARINE_SHARD));
                var slag = stack("mekenthalpy:rich_slag", 64);
                tailings(restored).setStack(slag);
                test.runAfterDelay(83, () -> {
                    test.assertTrue(work(test, restored).equals(work)
                                    && port(test, restored, RelativeSide.BACK).getStackInSlot(0).is(Items.PRISMARINE_SHARD),
                            "A full shared slag outlet must preserve the sampled batch and its restored catalyst");
                    var flint = port(test, restored, RelativeSide.FRONT).extractItem(1, 64, false);
                    var normalSlag = port(test, restored, RelativeSide.RIGHT).extractItem(1, 64, false);
                    test.assertTrue(flint.is(Items.FLINT) && ItemStack.matches(normalSlag, item("mekenthalpy:slag")),
                            "Unrelated gravel processing must complete; outputs: " + flint + ", " + normalSlag);
                    test.assertTrue(restored.energy().getEnergy() == FIXTURE_ENERGY - 120L * paid,
                            "Only the cost of completed gravel and the saved paper work may be spent; remaining: " + restored.energy().getEnergy());
                    tailings(restored).setEmpty();
                    test.runAfterDelay(43, () -> {
                        assertFixtureOutputs(test, restored, 4, 1);
                        test.assertTrue(port(test, restored, RelativeSide.BACK).getStackInSlot(0).isEmpty(),
                                "The consumed catalyst must be charged exactly once upon final output");
                        test.succeed();
                    });
                });
            });
        });
    }

    @GameTest(template = "phase2", batch = "mineralRecoveryInstallers", timeoutTicks = 130)
    public static void everyInstallerInheritsCatalystSamplesAndSharedOutput(GameTestHelper test) {
        var pos = origin(test, 375);
        var start = place(test, pos, Variant.MACHINE);
        put(test, start, RelativeSide.LEFT, 0, new ItemStack(Items.PAPER));
        put(test, start, RelativeSide.BACK, 0, new ItemStack(Items.AMETHYST_SHARD));
        put(test, start, RelativeSide.TOP, 0, new ItemStack(Items.REDSTONE, 2));
        tailings(start).setStack(stack("mekenthalpy:rich_slag", 5));
        start.energy().setEnergy(120 * 12L);
        var target = List.of(Variant.BASIC, Variant.ADVANCED, Variant.ELITE, Variant.ULTIMATE);
        var installers = List.of(MekanismItems.BASIC_TIER_INSTALLER.asStack(), MekanismItems.ADVANCED_TIER_INSTALLER.asStack(),
                MekanismItems.ELITE_TIER_INSTALLER.asStack(), MekanismItems.ULTIMATE_TIER_INSTALLER.asStack());
        test.runAfterDelay(15, () -> {
            var before = work(test, start);
            test.assertTrue(before.getInt("ticks") == 12 && !before.getCompound("mineral").getBoolean("consume_catalyst"),
                    "The free retention case must reserve a fixed, paid batch");
            var player = InnovationEquipmentTest.player(test);
            player.setPos(pos.getX() + .5, pos.getY() + 1, pos.getZ() + 1.25);
            var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
            var tile = start;
            try {
                for (int i = 0; i < target.size(); i++) {
                    var installer = installers.get(i);
                    player.setItemInHand(InteractionHand.MAIN_HAND, installer);
                    test.assertTrue(installer.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction()
                                    && tile.isRemoved() && test.getLevel().getBlockState(pos).is(target.get(i).block()),
                            "The Mekanism installer must replace each old tier");
                    tile = (InductionReclaimerTile) test.getLevel().getBlockEntity(pos);
                    test.assertTrue(work(test, tile).equals(before) && tile.energy().getEnergy() == 0
                                    && port(test, tile, RelativeSide.LEFT).getStackInSlot(0).is(Items.PAPER)
                                    && port(test, tile, RelativeSide.BACK).getStackInSlot(0).is(Items.AMETHYST_SHARD)
                                    && ItemStack.matches(port(test, tile, RelativeSide.TOP).getStackInSlot(0), new ItemStack(Items.REDSTONE, 2))
                                    && ItemStack.matches(tailings(tile).getStack(), stack("mekenthalpy:rich_slag", 5)),
                            "Paid work, catalyst, all three inputs and the shared tailings must migrate");
                }
            } finally {
                test.getLevel().getServer().getPlayerList().remove(player);
            }
            var restored = loadRegion(test, tile);
            restored.energy().setEnergy(FIXTURE_ENERGY - 120 * 12L);
            test.runAfterDelay(33, () -> {
                assertFixtureOutputs(test, restored, 8, 6);
                test.assertTrue(port(test, restored, RelativeSide.BACK).getStackInSlot(0).is(Items.AMETHYST_SHARD),
                        "The retained catalyst must still be present after production");
                test.succeed();
            });
        });
    }

    private static void assertFixtureOutputs(GameTestHelper test, InductionReclaimerTile tile, int iron, int richSlag) {
        var waste = port(test, tile, RelativeSide.RIGHT);
        test.assertTrue(ItemStack.matches(port(test, tile, RelativeSide.FRONT).extractItem(0, 64, false), new ItemStack(Items.IRON_INGOT, iron))
                        && ItemStack.matches(waste.extractItem(0, 64, false), item("mekenthalpy:nickel_ingot"))
                        && ItemStack.matches(waste.extractItem(tile.lineCount(), 64, false), stack("mekenthalpy:rich_slag", richSlag))
                        && tile.energy().getEnergy() == 0 && tile.progressTicks(0) == 0
                        && port(test, tile, RelativeSide.LEFT).getStackInSlot(0).isEmpty(),
                "One committed batch must debit exact energy and emit both of its independent secondary products");
    }

    private static CompoundTag work(GameTestHelper test, InductionReclaimerTile tile) {
        var saved = tile.saveWithoutMetadata(test.getLevel().registryAccess());
        return tile.lineCount() == 1 ? saved.getCompound(SINGLE_WORK)
                : saved.getList(FACTORY_WORK, Tag.TAG_COMPOUND).getCompound(0);
    }

    private static InductionReclaimerTile loadRegion(GameTestHelper test, InductionReclaimerTile tile) {
        var level = test.getLevel();
        var pos = tile.getBlockPos();
        var chunks = level.getChunkSource();
        chunks.save(true);
        var saved = chunks.chunkMap.read(new ChunkPos(pos)).join().orElseThrow().getList("block_entities", Tag.TAG_COMPOUND)
                .stream().map(CompoundTag.class::cast).filter(tag -> tag.getInt("x") == pos.getX() && tag.getInt("y") == pos.getY()
                        && tag.getInt("z") == pos.getZ()).findFirst().orElseThrow();
        var restored = (InductionReclaimerTile) BlockEntity.loadStatic(pos, tile.getBlockState(), saved, level.registryAccess());
        level.setBlockEntity(restored);
        return restored;
    }

    private static ItemStack item(String id) {
        return stack(id, 1);
    }

    private static ItemStack stack(String id, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElseThrow(), count);
    }

    private static BlockPos origin(GameTestHelper test, int height) {
        var at = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(at);
        return new BlockPos(chunk.getMinBlockX() + 6, at.getY() + height, chunk.getMinBlockZ() + 6);
    }

    private static InductionReclaimerTile place(GameTestHelper test, BlockPos pos, Variant variant) {
        test.getLevel().setBlockAndUpdate(pos, variant.block().defaultBlockState());
        return (InductionReclaimerTile) test.getLevel().getBlockEntity(pos);
    }

    private static void put(GameTestHelper test, InductionReclaimerTile tile, RelativeSide side, int line, ItemStack stack) {
        test.assertTrue(port(test, tile, side).insertItem(line, stack, false).isEmpty(), "Native input rejected " + stack);
    }

    private static mekanism.api.inventory.IInventorySlot tailings(InductionReclaimerTile tile) {
        return tile.getInventorySlots(null).stream().filter(tile::isSharedTailingsSlot).findFirst().orElseThrow();
    }

    private static IItemHandler port(GameTestHelper test, InductionReclaimerTile tile, RelativeSide side) {
        return test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, tile.getBlockPos(), side.getDirection(tile.getDirection()));
    }

    private record Ore(ItemStack source, String output, int minimum, int maximum, int energy) {
        Ore(ItemStack source, String output, int minimum, int maximum) {
            this(source, output, minimum, maximum, NORMAL_ENERGY);
        }
    }
}
