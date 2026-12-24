package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.InductionReclaimerBlocks;
import dev.mekenthalpy.machine.InductionReclaimerTile;
import dev.mekenthalpy.machine.OrganicInfuserBlocks;
import dev.mekenthalpy.machine.OrganicInfuserTile;
import dev.mekenthalpy.machine.SolidProcessorBlocks;
import dev.mekenthalpy.machine.SolidProcessorTile;
import dev.mekenthalpy.recipe.OrganicInfusingRecipe;
import dev.mekenthalpy.recipe.MetalReclaimingRecipe;
import dev.mekenthalpy.recipe.ReclaimingSawingRecipe;
import dev.mekenthalpy.recipe.SolidProcessingRecipe;
import mekanism.api.RelativeSide;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

@GameTestHolder("mekenthalpycoverageqa")
@PrefixGameTestTemplate(false)
public final class ThermalRecipeCoverageTest {
    private static final String WORK = "mekenthalpy_organic_infusing_work";
    private static final String LINES = "mekenthalpy_organic_infusing_lines";

    @GameTest(template = "phase2", batch = "thermalRecipeCoverage", timeoutTicks = 620)
    public static void cultivationWorksWithoutCatalystAndResumesOldPaidWork(GameTestHelper test) {
        var level = test.getLevel();
        var manager = level.getRecipeManager();
        var cultures = manager.getAllRecipesFor(OrganicInfusingRecipe.TYPE.get()).stream()
                .filter(holder -> holder.id().getPath().startsWith("organic_infusing/cultivation/")).toList();
        test.assertTrue(cultures.size() == 66 && cultures.stream().allMatch(holder -> holder.value().nutrient().isEmpty()
                        && !holder.value().seed().ingredient().hasNoItems()),
                "All 66 source cultures must load with a valid seed and an optional catalyst");
        var pumpkin = (OrganicInfusingRecipe) manager.byKey(id("organic_infusing/cultivation/pumpkin")).orElseThrow().value();
        test.assertTrue(pumpkin.liquid().amount() == 1_000 && pumpkin.ticks() * pumpkin.energyPerTick() == 100_000
                        && pumpkin.cultivation().orElseThrow().harvestWeight() == 11_000 && pumpkin.experienceHundredths() == 25
                        && !pumpkin.seedReturn().isEmpty(), "Pumpkin must match the upstream unboosted harvest, water, cost, experience and seed return");

        var singlePos = new BlockPos(0, 1, 0);
        var factoryPos = new BlockPos(2, 1, 0);
        var legacyPos = new BlockPos(4, 1, 0);
        test.setBlock(singlePos, OrganicInfuserBlocks.Variant.MACHINE.block());
        test.setBlock(factoryPos, OrganicInfuserBlocks.Variant.BASIC.block());
        test.setBlock(legacyPos, OrganicInfuserBlocks.Variant.MACHINE.block());
        OrganicInfuserTile single = test.getBlockEntity(singlePos);
        OrganicInfuserTile factory = test.getBlockEntity(factoryPos);
        OrganicInfuserTile legacy = test.getBlockEntity(legacyPos);
        seed(test, single, 0);
        seed(test, factory, 0);
        seed(test, factory, 1);
        seed(test, legacy, 0);
        OrganicCatalogueTest.fill(test, single, 250);
        OrganicCatalogueTest.fill(test, factory, 500);
        OrganicCatalogueTest.fill(test, legacy, 250);
        test.assertTrue(factory.liquid(0).getFluidAmount() == 250 && factory.liquid(1).getFluidAmount() == 250
                        && factory.liquid(2).isEmpty(), "The rear pipe must provide the correct water per line");
        addBoneMeal(test, factory, 1);
        addBoneMeal(test, legacy, 0);
        CompoundTag oldWork = new CompoundTag();
        oldWork.putInt("ticks", 10);
        oldWork.putString("recipe", "mekenthalpy:organic_infusing/wheat");
        oldWork.putString("signature", "{allow_seed_recovery:1b,energy_per_tick:30,harvest:{count:1,id:\"minecraft:wheat\"},"
                + "liquid:{amount:250,tag:\"minecraft:water\"},nutrient:{count:1,item:\"minecraft:bone_meal\"},"
                + "seed:{count:1,item:\"minecraft:wheat_seeds\"},ticks:80}");
        var savedLegacy = legacy.saveWithoutMetadata(level.registryAccess());
        savedLegacy.put(WORK, oldWork);
        legacy.loadWithComponents(savedLegacy, level.registryAccess());
        OrganicCatalogueTest.power(test, legacy, 2_100);
        OrganicCatalogueTest.power(test, single, 25_000);
        OrganicCatalogueTest.power(test, factory, 90_000);

        test.runAfterDelay(30, () -> {
            var current = factory.saveWithFullMetadata(level.registryAccess());
            var lines = current.getList(LINES, Tag.TAG_COMPOUND);
            test.assertTrue(lines.getCompound(0).getString("catalyst").isEmpty()
                            && lines.getCompound(1).getString("catalyst").contains("bone_meal"),
                    "Every line must record its own catalyst and sampled harvest");
            var restored = (OrganicInfuserTile) BlockEntity.loadStatic(factory.getBlockPos(), factory.getBlockState(),
                    current, level.registryAccess());
            level.setBlockEntity(restored);
            test.assertTrue(restored.saveWithoutMetadata(level.registryAccess()).getList(LINES, Tag.TAG_COMPOUND).equals(lines),
                    "Both sampled batches must survive save and readback");
            addBoneMeal(test, single, 0);
        });
        test.runAfterDelay(260, () -> {
            test.assertTrue(single.progressTicks() == 250 && single.energy().getEnergy() == 0,
                    "Unboosted work must retain its original charging rate after a catalyst is inserted mid-batch");
            OrganicCatalogueTest.power(test, single, 25_000);
        });
        test.runAfterDelay(545, () -> {
            OrganicInfuserTile restored = test.getBlockEntity(factoryPos);
            test.assertTrue(harvest(test, single, 0) == 2 && single.liquid().isEmpty() && single.energy().getEnergy() == 0
                            && port(test, single, RelativeSide.RIGHT).getStackInSlot(0).is(Items.BONE_MEAL),
                    "Single machine must finish the unboosted batch and leave the newly inserted bone meal untouched");
            test.assertTrue(harvest(test, restored, 0) == 2 && harvest(test, restored, 1) == 3
                            && restored.liquid(0).isEmpty() && restored.liquid(1).isEmpty() && restored.energy().getEnergy() == 0,
                    "Both factory batches must settle with their own rates and charge exactly 90,000 J total");
            test.assertTrue(harvest(test, legacy, 0) == 1 && legacy.liquid().isEmpty() && legacy.energy().getEnergy() == 0
                            && port(test, legacy, RelativeSide.RIGHT).getStackInSlot(0).isEmpty(),
                    "Old paid work must still finish once using the previous recipe and remaining charge");
            LogUtils.getLogger().info("MKE_CULTIVATION_PARITY_OK 66 routes, 50000 J neutral, 40000 J with bone meal, old 2100 J remainder");
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "thermalRecipeCoverage", timeoutTicks = 980)
    public static void foundationPackagingRoundTripsAndGrinderRunsRestoredRecipes(GameTestHelper test) {
        var manager = test.getLevel().getRecipeManager();
        String prefix = "pressing/foundation_packing/";
        var packing = manager.getAllRecipesFor(SolidProcessingRecipe.Kind.PRESSING.type()).stream()
                .filter(holder -> holder.id().getPath().startsWith(prefix + "pack/")).toList();
        test.assertTrue(packing.size() == 20, "All 20 new packing definitions must load");
        var fixedMilling = manager.getAllRecipesFor(MetalReclaimingRecipe.MILLING_TYPE.get()).stream()
                .filter(holder -> holder.id().getPath().startsWith("dry_milling/fixed/")).toList();
        test.assertTrue(fixedMilling.size() == 44, "All grinding routes must load");
        for (var holder : fixedMilling) {
            test.assertTrue(holder.value().scrap().getItems().length > 0, "Missing grinding input for " + holder.id());
        }
        var pressPos = new BlockPos(0, 1, 0);
        var millPos = new BlockPos(2, 1, 0);
        test.setBlock(pressPos, SolidProcessorBlocks.Variant.PRESS.block());
        test.setBlock(millPos, InductionReclaimerBlocks.Variant.PULVERIZER.block());
        SolidProcessorTile press = test.getBlockEntity(pressPos);
        InductionReclaimerTile mill = test.getBlockEntity(millPos);
        ItemStack plate = new ItemStack(BuiltInRegistries.ITEM.get(id("invar_plate")));
        test.assertTrue(port(test, mill, RelativeSide.LEFT).insertItem(0, plate, false).isEmpty(),
                "The pulverizer must now accept invar plates through its input port");
        mill.energy().setEnergy(3_200);

        for (int i = 0; i < packing.size(); i++) {
            var holder = packing.get(i);
            var pack = holder.value();
            String path = holder.id().getPath().replace("/pack/", "/unpack/");
            var unpack = (SolidProcessingRecipe) manager.byKey(id(path)).orElseThrow().value();
            ItemStack unpacked = unpack.primary();
            test.assertTrue(unpacked.getCount() == 9 && pack.input().test(unpacked)
                            && unpack.input().test(pack.primary()), "Packing and unpacking must round trip: " + path);
            long start = 45L * i;
            test.runAfterDelay(start + 1, () -> press(test, press, unpacked.copy(), EnthalpyItems.PACKING_3X3_DIE.toStack()));
            test.runAfterDelay(start + 22, () -> {
                ItemStack packed = checkPressOutput(test, press, pack.primary());
                press(test, press, packed, EnthalpyItems.UNPACKING_DIE.toStack());
            });
            test.runAfterDelay(start + 44, () -> checkPressOutput(test, press, unpacked));
        }

        test.runAfterDelay(910, () -> {
            var mosaic = (ReclaimingSawingRecipe) manager.byKey(id("reclaiming_sawing/bamboo_mosaic")).orElseThrow().value();
            test.assertTrue(ItemStack.matches(mosaic.getMainOutputRaw().orElseThrow(), new ItemStack(Items.BAMBOO_SLAB))
                            && mosaic.getSecondaryOutputRaw().orElseThrow().is(BuiltInRegistries.ITEM.get(ResourceLocation.parse("mekanism:sawdust")))
                            && mosaic.getSecondaryChance() == 0.25, "Native sawing must show one slab and a 25% sawdust return");
            test.assertTrue(port(test, mill, RelativeSide.FRONT).getStackInSlot(0).is(BuiltInRegistries.ITEM.get(id("invar_dust")))
                            && mill.energy().getEnergy() == 0, "Milling a plate must produce one dust at the expected energy cost");
            LogUtils.getLogger().info("MKE_RECIPE_PARITY_OK 40 press routes, invar grinding and bamboo mosaic sawing");
            test.succeed();
        });
    }

    private static void seed(GameTestHelper test, OrganicInfuserTile tile, int line) {
        test.assertTrue(port(test, tile, RelativeSide.LEFT).insertItem(line, new ItemStack(Items.WHEAT_SEEDS), false).isEmpty(),
                "Seed must enter its line through the seed port");
    }

    private static void addBoneMeal(GameTestHelper test, OrganicInfuserTile tile, int line) {
        test.assertTrue(port(test, tile, RelativeSide.RIGHT).insertItem(line, new ItemStack(Items.BONE_MEAL), false).isEmpty(),
                "Bone meal must enter its line through the catalyst port");
    }

    private static int harvest(GameTestHelper test, OrganicInfuserTile tile, int line) {
        var stack = port(test, tile, RelativeSide.FRONT).getStackInSlot(line);
        test.assertTrue(stack.is(Items.WHEAT), "Expected wheat on line " + line);
        return stack.getCount();
    }

    private static void press(GameTestHelper test, SolidProcessorTile tile, ItemStack input, ItemStack mold) {
        test.assertTrue(port(test, tile, RelativeSide.LEFT).insertItem(0, input, false).isEmpty(), "Press must accept " + input);
        tile.getInventorySlots(null).get(3).setStack(mold);
        tile.energy().setEnergy(400);
    }

    private static ItemStack checkPressOutput(GameTestHelper test, SolidProcessorTile tile, ItemStack expected) {
        var output = port(test, tile, RelativeSide.FRONT).extractItem(0, 64, false);
        test.assertTrue(ItemStack.matches(output, expected) && tile.energy().getEnergy() == 0
                        && port(test, tile, RelativeSide.LEFT).getStackInSlot(0).isEmpty(),
                "Press must settle exactly one batch of " + expected);
        return output;
    }

    private static IItemHandler port(GameTestHelper test, TileEntityMekanism tile, RelativeSide side) {
        var handler = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, tile.getBlockPos(),
                side.getDirection(tile.getDirection()));
        test.assertTrue(handler != null, "Expected item port " + side);
        return handler;
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("mekenthalpy", path);
    }
}
