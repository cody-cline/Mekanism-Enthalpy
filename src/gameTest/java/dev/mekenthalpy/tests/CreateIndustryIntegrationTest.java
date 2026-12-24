package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.machine.InductionReclaimerBlocks;
import dev.mekenthalpy.machine.InductionReclaimerTile;
import dev.mekenthalpy.machine.SolidProcessorBlocks;
import dev.mekenthalpy.machine.SolidProcessorTile;
import dev.mekenthalpy.recipe.MetalReclaimingRecipe;
import dev.mekenthalpy.recipe.SolidProcessingRecipe;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.RelativeSide;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

@GameTestHolder("mekenthalpycreateqa")
@PrefixGameTestTemplate(false)
public final class CreateIndustryIntegrationTest {
    private static final String MKE = "mekenthalpy:";
    private static final String CREATE = "create:";
    private static final String MEK = "mekanism:";
    private static final String MC = "minecraft:";
    private static final boolean IMMERSIVE = ModList.get().isLoaded("immersiveengineering");
    private static final String SILVER_NUGGET = IMMERSIVE ? "immersiveengineering:nugget_silver" : MKE + "silver_nugget";
    private static final String SOLID_WORK = "mekenthalpy_solid_processing_work";
    private static final String MINERAL_WORK = "mekenthalpy_metal_reclaiming_work";
    private static final List<Crushed> CRUSHED = List.of(
            new Crushed("copper", CREATE + "copper_nugget", MC + "clay_ball", 5_000, MC + "copper_ingot"),
            new Crushed("gold", MC + "gold_nugget", MC + "quartz", 5_000, MC + "gold_ingot"),
            new Crushed("iron", MC + "iron_nugget", MC + "redstone", 1_200, MC + "iron_ingot"),
            new Crushed("lead", MEK + "nugget_lead", SILVER_NUGGET, 2_500, MEK + "ingot_lead"),
            new Crushed("nickel", IMMERSIVE ? "immersiveengineering:nugget_nickel" : MKE + "nickel_nugget",
                    CREATE + "copper_nugget", 2_500, IMMERSIVE ? "immersiveengineering:ingot_nickel" : MKE + "nickel_ingot"),
            new Crushed("silver", SILVER_NUGGET, MEK + "nugget_lead", 2_500,
                    IMMERSIVE ? "immersiveengineering:ingot_silver" : MKE + "silver_ingot"),
            new Crushed("tin", MEK + "nugget_tin", MKE + "apatite", 1_200, MEK + "ingot_tin"),
            new Crushed("zinc", CREATE + "zinc_nugget", MC + "gunpowder", 2_500, CREATE + "zinc_ingot"));

    @GameTest(template = "phase2", batch = "createIndustryIntegration", timeoutTicks = 71)
    public static void allEightCentrifugeFeedsRetainTheirPaidSamples(GameTestHelper test) {
        var level = test.getLevel();
        var manager = level.getRecipeManager();
        boolean installed = installed();
        for (var expected : CRUSHED) {
            test.assertTrue(manager.byKey(id("centrifuge/" + expected.metal())).isPresent() == installed,
                    "Each optional centrifuge input must follow the Create condition");
        }
        if (!installed) {
            test.succeed();
            return;
        }
        var origin = origin(test, 305);
        var tiles = new ArrayList<SolidProcessorTile>();
        var secondaryCounts = new ArrayList<Integer>();
        for (int i = 0; i < CRUSHED.size(); i++) {
            var expected = CRUSHED.get(i);
            var slot = grid(origin, i);
            var definition = (SolidProcessingRecipe) manager.byKey(expected.centrifugeId()).orElseThrow().value();
            test.assertTrue(!definition.resumeOnly() && definition.itemYields().orElseThrow().secondary() == expected.chance(),
                    "Each residue must have the exact reference probability");
            level.setBlockAndUpdate(slot, SolidProcessorBlocks.Variant.CENTRIFUGE.block().defaultBlockState());
            var tile = (SolidProcessorTile) level.getBlockEntity(slot);
            feed(test, tile, RelativeSide.LEFT, stack(CREATE + "crushed_raw_" + expected.metal(), 1));
            tile.energy().setEnergy(400);
            tiles.add(tile);
        }
        test.runAfterDelay(13, () -> {
            for (int i = 0; i < tiles.size(); i++) {
                var tile = tiles.get(i);
                var saved = tile.saveWithFullMetadata(level.registryAccess());
                var work = saved.getCompound(SOLID_WORK);
                var values = work.getList("lines", Tag.TAG_COMPOUND).getCompound(0).getIntArray("item_sample");
                test.assertTrue(tile.progressTicks(0) == 10 && tile.energy().getEnergy() == 0
                                && work.getString("recipe").equals(CRUSHED.get(i).centrifugeId().toString())
                                && values.length == 3 && values[0] == 9 && (values[1] == 0 || values[1] == 1) && values[2] == 0,
                        "Ten paid ticks must reserve exactly nine nuggets and a bounded residue");
                var restored = (SolidProcessorTile) BlockEntity.loadStatic(tile.getBlockPos(), tile.getBlockState(), saved,
                        level.registryAccess());
                level.setBlockEntity(restored);
                test.assertTrue(restored.saveWithoutMetadata(level.registryAccess()).getCompound(SOLID_WORK).equals(work),
                        "All Create centrifuge samples must survive a save/read cycle");
                restored.energy().setEnergy(1_200);
                tiles.set(i, restored);
                secondaryCounts.add(values[1]);
            }
        });
        test.runAfterDelay(49, () -> {
            for (int i = 0; i < CRUSHED.size(); i++) {
                var tile = tiles.get(i);
                var expected = CRUSHED.get(i);
                test.assertTrue(ItemStack.matches(port(test, tile, RelativeSide.FRONT).getStackInSlot(0), stack(expected.nugget(), 9))
                                && ItemStack.matches(port(test, tile, RelativeSide.RIGHT).getStackInSlot(0),
                                    stack(expected.secondary(), secondaryCounts.get(i)))
                                && port(test, tile, RelativeSide.LEFT).getStackInSlot(0).isEmpty() && tile.energy().getEnergy() == 0,
                        "Each paid centrifuge recipe must settle exactly the saved ingot equivalent and byproduct");
            }
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "createIndustryIntegration", timeoutTicks = 110)
    public static void paidCopperBatchesFinishWithTheirOriginalItemAndNextBatchUsesCreate(GameTestHelper test) {
        if (!installed()) {
            test.succeed();
            return;
        }
        var level = test.getLevel();
        var centrifugeId = id("centrifuge/copper");
        var millId = id("milling/tuff");
        var centrifugeRule = (SolidProcessingRecipe) level.getRecipeManager().byKey(centrifugeId).orElseThrow().value();
        var millRule = (MetalReclaimingRecipe) level.getRecipeManager().byKey(millId).orElseThrow().value();
        var ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        var solidSignature = SolidProcessingRecipe.signatureCodecFor(centrifugeRule.kind()).encodeStart(ops, centrifugeRule).getOrThrow();
        var millSignature = MetalReclaimingRecipe.PROCESSING_SIGNATURE.encodeStart(ops, millRule).getOrThrow();
        test.assertTrue(centrifugeRule.resumeOnly() && millRule.resumeOnly()
                        && solidSignature instanceof CompoundTag solid && !solid.contains("resume_only")
                        && millSignature instanceof CompoundTag mineral && !mineral.contains("resume_only"),
                "Original IDs and signatures must remain usable only for previously paid work");

        var pos = origin(test, 298);
        level.setBlockAndUpdate(pos, SolidProcessorBlocks.Variant.CENTRIFUGE.block().defaultBlockState());
        var centrifuge = (SolidProcessorTile) level.getBlockEntity(pos);
        var mill = reclaimer(test, pos.east(2), InductionReclaimerBlocks.Variant.PULVERIZER);
        feed(test, centrifuge, RelativeSide.LEFT, stack(CREATE + "crushed_raw_copper", 2));
        feed(test, mill, RelativeSide.LEFT, stack(MC + "tuff", 2));
        centrifuge.energy().setEnergy(400);
        mill.energy().setEnergy(800);
        test.runAfterDelay(15, () -> {
            // Reconstruct the ten-tick records saved before the provider update, including a paid positive roll.
            var oldSolid = centrifuge.saveWithFullMetadata(level.registryAccess());
            var solid = oldSolid.getCompound(SOLID_WORK);
            solid.putString("recipe", centrifugeId.toString());
            solid.putString("signature", solidSignature.toString());
            solid.getList("lines", Tag.TAG_COMPOUND).getCompound(0).putIntArray("item_sample", new int[]{9, 1, 0});
            var oldMill = mill.saveWithFullMetadata(level.registryAccess());
            var mineral = oldMill.getCompound(MINERAL_WORK);
            mineral.putString("recipe", millId.toString());
            mineral.putString("signature", millSignature.toString());
            test.assertTrue(mineral.getInt("ticks") == 10 && centrifuge.progressTicks(0) == 10, "Both records must be paid");
            mineral.getCompound("mineral").putInt("primary", 1);
            var restoredSolid = (SolidProcessorTile) BlockEntity.loadStatic(pos, centrifuge.getBlockState(), oldSolid, level.registryAccess());
            var restoredMill = (InductionReclaimerTile) BlockEntity.loadStatic(mill.getBlockPos(), mill.getBlockState(), oldMill, level.registryAccess());
            level.setBlockEntity(restoredSolid);
            level.setBlockEntity(restoredMill);
            restoredSolid.energy().setEnergy(1_200);
            restoredMill.energy().setEnergy(5_600);
        });
        test.runAfterDelay(91, () -> {
            var restoredSolid = (SolidProcessorTile) level.getBlockEntity(pos);
            var restoredMill = (InductionReclaimerTile) level.getBlockEntity(pos.east(2));
            test.assertTrue(ItemStack.matches(port(test, restoredSolid, RelativeSide.FRONT).extractItem(0, 64, false), stack(MKE + "copper_nugget", 9))
                            && ItemStack.matches(port(test, restoredSolid, RelativeSide.RIGHT).getStackInSlot(0), stack(MC + "clay_ball", 1))
                            && ItemStack.matches(port(test, restoredMill, RelativeSide.FRONT).extractItem(0, 64, false), stack(MKE + "copper_nugget", 1))
                            && restoredSolid.energy().getEnergy() == 0 && restoredMill.energy().getEnergy() == 0,
                    "The original products and saved rolls must settle with only the outstanding energy");
            restoredSolid.energy().setEnergy(40);
            restoredMill.energy().setEnergy(80);
        });
        test.runAfterDelay(97, () -> {
            var solid = level.getBlockEntity(pos).saveWithoutMetadata(level.registryAccess()).getCompound(SOLID_WORK);
            var mineral = level.getBlockEntity(pos.east(2)).saveWithoutMetadata(level.registryAccess()).getCompound(MINERAL_WORK);
            test.assertTrue(solid.getString("recipe").equals(id("centrifuge/copper_create").toString())
                            && mineral.getString("recipe").equals(id("milling/tuff_create").toString()),
                    "The next copper and tuff batches on the same machines must use the provider's item");
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "createIndustryIntegration", timeoutTicks = 105)
    public static void crushedMetalsAndAlloysUseExistingCreateOutputs(GameTestHelper test) {
        var level = test.getLevel();
        var manager = level.getRecipeManager();
        var routes = new ArrayList<Heat>();
        for (var material : CRUSHED) {
            routes.add(new Heat("crushed_" + material.metal(), stack(CREATE + "crushed_raw_" + material.metal(), 1),
                    ItemStack.EMPTY, ItemStack.EMPTY, material.ingot(), 1, 2_400));
        }
        routes.add(new Heat("andesite_alloy", new ItemStack(net.minecraft.world.item.Items.ANDESITE), stack(CREATE + "zinc_nugget", 1),
                ItemStack.EMPTY, CREATE + "andesite_alloy", 1, 3_200));
        routes.add(new Heat("brass", stack(MEK + "dust_copper", 1), stack(CREATE + "zinc_ingot", 1),
                ItemStack.EMPTY, CREATE + "brass_ingot", 2, 3_200));
        routes.add(new Heat("chromatic_compound", stack(CREATE + "powdered_obsidian", 3), stack(MC + "glowstone_dust", 3),
                stack(CREATE + "polished_rose_quartz", 1), CREATE + "chromatic_compound", 1, 3_200));
        var machines = new ArrayList<InductionReclaimerTile>();
        var origin = origin(test, 310);
        for (int i = 0; i < routes.size(); i++) {
            var route = routes.get(i);
            test.assertTrue(manager.byKey(id("smelter/" + route.name())).isPresent() == installed(),
                    "Each optional metal route must respect the Create presence");
            if (!installed()) {
                continue;
            }
            var tile = reclaimer(test, grid(origin, i), InductionReclaimerBlocks.Variant.MACHINE);
            feed(test, tile, RelativeSide.LEFT, route.base());
            feed(test, tile, RelativeSide.BACK, route.flux());
            feed(test, tile, RelativeSide.TOP, route.additive());
            tile.energy().setEnergy(route.charge());
            machines.add(tile);
        }
        if (!installed()) {
            test.succeed();
            return;
        }
        test.runAfterDelay(47, () -> {
            for (int i = 0; i < routes.size(); i++) {
                var tile = machines.get(i);
                var route = routes.get(i);
                test.assertTrue(ItemStack.matches(port(test, tile, RelativeSide.FRONT).getStackInSlot(0), stack(route.result(), route.count()))
                                && port(test, tile, RelativeSide.LEFT).getStackInSlot(0).isEmpty()
                                && port(test, tile, RelativeSide.BACK).getStackInSlot(0).isEmpty() && tile.energy().getEnergy() == 0,
                        "The full alloy or crushed-material batch must spend its exact inputs and deliver the named material");
                if (!route.additive().isEmpty()) {
                    test.assertTrue(port(test, tile, RelativeSide.TOP).getStackInSlot(0).isEmpty(),
                            "The actual polished rose quartz must be consumed");
                }
            }
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "createIndustryIntegration", timeoutTicks = 107)
    public static void zincAndCinderRoutesKeepTheirExactSampleThroughReadback(GameTestHelper test) {
        var level = test.getLevel();
        var manager = level.getRecipeManager();
        var routes = List.of(
                new Ore("smelter/raw_zinc", CREATE + "raw_zinc", CREATE + "zinc_ingot", 1, 2, MEK + "dust_sulfur", null, false),
                new Ore("smelter/zinc_ore", CREATE + "deepslate_zinc_ore", CREATE + "zinc_ingot", 1, 1,
                        MEK + "dust_sulfur", MKE + "rich_slag", false),
                new Ore("milling/netherrack", MC + "netherrack", CREATE + "cinder_flour", 1, 2, null, null, true),
                new Ore("milling/raw_zinc", CREATE + "raw_zinc", CREATE + "crushed_raw_zinc", 1, 2, MEK + "dust_sulfur", null, true),
                new Ore("milling/zinc_ore", CREATE + "zinc_ore", CREATE + "crushed_raw_zinc", 2, 2, MC + "gravel", null, true));
        var origin = origin(test, 318);
        var tiles = new ArrayList<InductionReclaimerTile>();
        var samples = new ArrayList<CompoundTag>();
        for (int i = 0; i < routes.size(); i++) {
            var rule = routes.get(i);
            test.assertTrue(manager.byKey(id(rule.name())).isPresent() == installed(), "The optional mineral recipe must observe its condition");
            if (!installed()) {
                continue;
            }
            var tile = reclaimer(test, grid(origin, i),
                    rule.milling() ? InductionReclaimerBlocks.Variant.PULVERIZER : InductionReclaimerBlocks.Variant.MACHINE);
            feed(test, tile, RelativeSide.LEFT, stack(rule.feed(), 1));
            tile.energy().setEnergy(800);
            tiles.add(tile);
        }
        if (!installed()) {
            test.succeed();
            return;
        }
        test.runAfterDelay(13, () -> {
            for (int i = 0; i < tiles.size(); i++) {
                var tile = tiles.get(i);
                var rule = routes.get(i);
                var saved = tile.saveWithFullMetadata(level.registryAccess());
                var work = saved.getCompound(MINERAL_WORK);
                var stored = work.getCompound("mineral");
                test.assertTrue(work.getInt("ticks") == 10 && work.getString("recipe").equals(id(rule.name()).toString())
                                && stored.getInt("primary") >= rule.minimum() && stored.getInt("primary") <= rule.maximum()
                                && tile.energy().getEnergy() == 0,
                        "The correct route must preserve a bounded first sample after ten paid ticks");
                var restored = (InductionReclaimerTile) BlockEntity.loadStatic(tile.getBlockPos(), tile.getBlockState(), saved,
                        level.registryAccess());
                level.setBlockEntity(restored);
                test.assertTrue(restored.saveWithoutMetadata(level.registryAccess()).getCompound(MINERAL_WORK).equals(work),
                        "A mineral save must preserve the original sample");
                restored.energy().setEnergy(5_600);
                tiles.set(i, restored);
                samples.add(stored);
            }
        });
        test.runAfterDelay(91, () -> {
            for (int i = 0; i < tiles.size(); i++) {
                var tile = tiles.get(i);
                var route = routes.get(i);
                var sample = samples.get(i);
                var waste = port(test, tile, RelativeSide.RIGHT);
                test.assertTrue(ItemStack.matches(port(test, tile, RelativeSide.FRONT).getStackInSlot(0),
                                    stack(route.result(), sample.getInt("primary")))
                                && ItemStack.matches(waste.getStackInSlot(0), stack(route.secondary(), sample.getBoolean("secondary") ? 1 : 0))
                                && ItemStack.matches(waste.getStackInSlot(1), stack(route.tailings(), sample.getBoolean("tailings") ? 1 : 0))
                                && tile.energy().getEnergy() == 0 && port(test, tile, RelativeSide.LEFT).getStackInSlot(0).isEmpty(),
                        "The saved zinc and cinder batches must settle exactly once");
            }
            LogUtils.getLogger().info("MKE_CREATE_INDUSTRY_QA: the native zinc and cinder routes reconciled their saved samples");
            test.succeed();
        });
    }

    private static boolean installed() {
        return ModList.get().isLoaded("create");
    }

    private static void feed(GameTestHelper test, TileEntityMekanism tile, RelativeSide side, ItemStack value) {
        if (!value.isEmpty()) {
            test.assertTrue(port(test, tile, side).insertItem(0, value, false).isEmpty(), "The native port must accept " + value);
        }
    }

    private static IItemHandler port(GameTestHelper test, TileEntityMekanism tile, RelativeSide side) {
        var handler = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK,
                tile.getBlockPos(), side.getDirection(tile.getDirection()));
        test.assertTrue(handler != null, "Expected a native capability on " + side);
        return handler;
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("mekenthalpy", "integration/create/" + path);
    }

    private static ItemStack stack(String id, int count) {
        return id == null || count == 0 ? ItemStack.EMPTY : BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id))
                .map(item -> new ItemStack(item, count)).orElse(ItemStack.EMPTY);
    }

    private static InductionReclaimerTile reclaimer(GameTestHelper test, BlockPos at, InductionReclaimerBlocks.Variant variant) {
        test.getLevel().setBlockAndUpdate(at, variant.block().defaultBlockState());
        return (InductionReclaimerTile) test.getLevel().getBlockEntity(at);
    }

    private static BlockPos origin(GameTestHelper test, int height) {
        var base = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(base);
        return new BlockPos(chunk.getMinBlockX() + 4, base.getY() + height, chunk.getMinBlockZ() + 4);
    }

    private static BlockPos grid(BlockPos start, int index) {
        return start.offset(2 * (index % 4), 0, 2 * (index / 4));
    }

    private record Crushed(String metal, String nugget, String secondary, int chance, String ingot) {
        ResourceLocation centrifugeId() {
            String suffix = switch (metal) {
                case "copper" -> "_create";
                case "nickel" -> IMMERSIVE ? "_create_ie" : "_create";
                case "lead", "silver" -> IMMERSIVE ? "_ie" : "";
                default -> "";
            };
            return id("centrifuge/" + metal + suffix);
        }
    }

    private record Heat(String name, ItemStack base, ItemStack flux, ItemStack additive, String result, int count, long charge) {
    }

    private record Ore(String name, String feed, String result, int minimum, int maximum, String secondary, String tailings,
                       boolean milling) {
    }
}
