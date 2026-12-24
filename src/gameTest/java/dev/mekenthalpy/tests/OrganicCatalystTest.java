package dev.mekenthalpy.tests;

import static dev.mekenthalpy.tests.OrganicCatalogueTest.fill;
import static dev.mekenthalpy.tests.OrganicCatalogueTest.port;
import static dev.mekenthalpy.tests.OrganicCatalogueTest.power;

import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.AlchemyDeviceBlocks;
import dev.mekenthalpy.machine.ExperienceCondenserTile;
import dev.mekenthalpy.machine.OrganicInfuserBlocks.Variant;
import dev.mekenthalpy.machine.OrganicInfuserTile;
import dev.mekenthalpy.material.OrganicResources;
import dev.mekenthalpy.recipe.OrganicCatalystRecipe;
import dev.mekenthalpy.recipe.OrganicInfusingRecipe;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.RelativeSide;
import mekanism.common.registries.MekanismItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class OrganicCatalystTest {
    private static final String WORK = "mekenthalpy_organic_infusing_work";
    private static final String LINES = "mekenthalpy_organic_infusing_lines";

    @GameTest(template = "phase2", batch = "organicCatalysts", timeoutTicks = 135)
    public static void sampledCulturesSettleTheirSavedCountsAndNutrientCharge(GameTestHelper test) {
        var routes = List.of(
                new Route("acacia", Items.ACACIA_SAPLING, Items.ACACIA_LOG, 72, 750, "bone_meal", Items.BONE_MEAL),
                new Route("azalea", Items.AZALEA, Items.OAK_LOG, 79, 750, "bone_meal", Items.BONE_MEAL),
                new Route("beetroot", Items.BEETROOT_SEEDS, Items.BEETROOT, 24, 250, "phytogro", OrganicResources.PHYTOGRO.get()),
                new Route("birch", Items.BIRCH_SAPLING, Items.BIRCH_LOG, 72, 750, "bone_meal", Items.BONE_MEAL),
                new Route("carrot", Items.CARROT, Items.CARROT, 24, 250, "bone_meal", Items.BONE_MEAL),
                new Route("cherry", Items.CHERRY_SAPLING, Items.CHERRY_LOG, 72, 750, "bone_meal", Items.BONE_MEAL),
                new Route("chorus", Items.CHORUS_FLOWER, Items.CHORUS_FRUIT, 48, 500, "bone_meal", Items.BONE_MEAL),
                new Route("cocoa_beans", Items.COCOA_BEANS, Items.COCOA_BEANS, 24, 250, "bone_meal", Items.BONE_MEAL),
                new Route("dark_oak", Items.DARK_OAK_SAPLING, Items.DARK_OAK_LOG, 72, 750, "bone_meal", Items.BONE_MEAL),
                new Route("flowering_azalea", Items.FLOWERING_AZALEA, Items.OAK_LOG, 79, 750, "bone_meal", Items.BONE_MEAL),
                new Route("jungle", Items.JUNGLE_SAPLING, Items.JUNGLE_LOG, 72, 750, "bone_meal", Items.BONE_MEAL),
                new Route("mangrove", Items.MANGROVE_PROPAGULE, Items.MANGROVE_LOG, 79, 750, "bone_meal", Items.BONE_MEAL),
                new Route("melon", Items.MELON_SEEDS, Items.MELON, 48, 500, "bone_meal", Items.BONE_MEAL),
                new Route("oak", Items.OAK_SAPLING, Items.OAK_LOG, 72, 750, "bone_meal", Items.BONE_MEAL),
                new Route("potato", Items.POTATO, Items.POTATO, 24, 250, "bone_meal", Items.BONE_MEAL),
                new Route("pumpkin", Items.PUMPKIN_SEEDS, Items.PUMPKIN, 48, 500, "bone_meal", Items.BONE_MEAL),
                new Route("spruce", Items.SPRUCE_SAPLING, Items.SPRUCE_LOG, 72, 750, "phytogro", OrganicResources.PHYTOGRO.get()),
                new Route("sweet_berries", Items.SWEET_BERRIES, Items.SWEET_BERRIES, 24, 250, "bone_meal", Items.BONE_MEAL),
                new Route("wheat", Items.WHEAT_SEEDS, Items.WHEAT, 24, 125, "phytogro", OrganicResources.PHYTOGRO.get()));
        var level = test.getLevel();
        var manager = level.getRecipeManager();
        test.assertTrue(manager.getAllRecipesFor(OrganicCatalystRecipe.TYPE.get()).size() == 2
                        && manager.getAllRecipesFor(OrganicInfusingRecipe.TYPE.get()).stream()
                            .filter(entry -> entry.id().getPath().startsWith("organic_infusing/sampled/")).count() == 19,
                "All sampled stock routes and both catalysts must be loaded");
        var base = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(base);
        var origin = new BlockPos(chunk.getMinBlockX() + 4, base.getY() + 235, chunk.getMinBlockZ() + 4);
        var machines = new ArrayList<OrganicInfuserTile>();
        var samples = new ArrayList<CompoundTag>();
        for (int i = 0; i < routes.size(); i++) {
            var route = routes.get(i);
            var pos = origin.offset(i % 5, 0, i / 5);
            level.setBlockAndUpdate(pos, Variant.MACHINE.block().defaultBlockState());
            var tile = (OrganicInfuserTile) level.getBlockEntity(pos);
            feed(test, tile, 0, new ItemStack(route.seed()), new ItemStack(route.nutrient()));
            fill(test, tile, route.water());
            power(test, tile, 10L * route.rate());
            machines.add(tile);
        }

        test.runAfterDelay(14, () -> {
            for (int i = 0; i < routes.size(); i++) {
                var route = routes.get(i);
                var tile = machines.get(i);
                var saved = tile.saveWithFullMetadata(level.registryAccess());
                var work = saved.getCompound(WORK);
                var sample = work.getCompound("sample");
                var id = id("organic_infusing/sampled/" + route.name());
                var recipe = (OrganicInfusingRecipe) manager.byKey(id).orElseThrow().value();
                var catalystId = id("organic_catalyst/" + route.catalyst());
                var catalyst = (OrganicCatalystRecipe) manager.byKey(catalystId).orElseThrow().value();
                var maximum = recipe.yields(catalyst).maximum();
                test.assertTrue(work.contains("sample", Tag.TAG_COMPOUND) && work.getString("recipe").equals(id.toString())
                                && work.getString("catalyst").startsWith(catalystId + ":") && work.getInt("ticks") == 10
                                && tile.liquid().getFluidAmount() == route.water() && tile.energy().getEnergy() == 0
                                && recipe.harvest().is(route.harvest())
                                && new OrganicInfusingRecipe.Counts(sample.getInt("harvest"), sample.getInt("seed_return"),
                                        sample.getInt("byproduct")).fitsIn(maximum),
                        "The paid sample and selected catalyst must match " + route.name());
                if (route.name().equals("carrot")) {
                    test.assertTrue(sample.getInt("harvest") >= 3 && sample.getInt("harvest") <= 4,
                            "Bone meal scales carrots to 3 or 4");
                } else if (route.name().equals("azalea")) {
                    test.assertTrue(sample.getInt("harvest") == 9,
                            "Bone meal scales azalea logs to 9");
                } else if (route.name().equals("spruce")) {
                    test.assertTrue(sample.getInt("harvest") == 18 && sample.getInt("seed_return") >= 3,
                            "Phyto-Gro triples spruce logs and seed returns");
                }
                var restored = (OrganicInfuserTile) BlockEntity.loadStatic(tile.getBlockPos(), tile.getBlockState(),
                        saved, level.registryAccess());
                level.setBlockEntity(restored);
                test.assertTrue(restored.saveWithoutMetadata(level.registryAccess()).getCompound(WORK).equals(work),
                        "The complete random outcome must survive loading");
                machines.set(i, restored);
                samples.add(sample);
                power(test, restored, 70L * route.rate());
            }
        });
        test.runAfterDelay(100, () -> {
            for (int i = 0; i < routes.size(); i++) {
                var route = routes.get(i);
                var tile = machines.get(i);
                var recipe = (OrganicInfusingRecipe) manager.byKey(id("organic_infusing/sampled/" + route.name())).orElseThrow().value();
                var sample = samples.get(i);
                var output = port(test, tile, RelativeSide.FRONT);
                test.assertTrue(ItemStack.matches(output.getStackInSlot(0), recipe.harvest().copyWithCount(sample.getInt("harvest")))
                                && ItemStack.matches(output.getStackInSlot(1), recipe.seedReturn().copyWithCount(sample.getInt("seed_return")))
                                && ItemStack.matches(output.getStackInSlot(2), recipe.byproduct().copyWithCount(sample.getInt("byproduct")))
                                && port(test, tile, RelativeSide.LEFT).getStackInSlot(0).isEmpty()
                                && port(test, tile, RelativeSide.RIGHT).getStackInSlot(0).getCount()
                                    == (sample.getBoolean("consume_nutrient") ? 0 : 1)
                                && tile.liquid().isEmpty() && tile.energy().getEnergy() == 0 && tile.progressTicks() == 0,
                        "The saved harvest, byproducts and nutrient charge must settle once for " + route.name());
            }
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "organicCatalysts", timeoutTicks = 230)
    public static void blockedExtrasAndTierUpgradesPreserveIndependentPaidHarvest(GameTestHelper test) {
        var pos = new BlockPos(1, 1, 1);
        test.setBlock(pos, Variant.BASIC.block());
        OrganicInfuserTile tile = test.getBlockEntity(pos);
        var oak = new ItemStack(Items.OAK_SAPLING);
        oak.set(DataComponents.CUSTOM_NAME, Component.literal("Original oak seed"));
        feed(test, tile, 0, oak.copy(), new ItemStack(Items.BONE_MEAL));
        feed(test, tile, 1, new ItemStack(Items.CARROT), new ItemStack(Items.BONE_MEAL));
        fill(test, tile, 1_000);
        tile.getInventorySlots(null).getLast().setStack(new ItemStack(Items.APPLE, 64));
        power(test, tile, 1_920);
        test.runAfterDelay(90, () -> {
            var out = port(test, tile, RelativeSide.FRONT);
            test.assertTrue(tile.progressTicks(0) == 0 && tile.liquid(0).getFluidAmount() == 750
                            && tile.energy().getEnergy() == 0
                            && work(tile, test, 0).isEmpty()
                            && out.getStackInSlot(1).is(Items.CARROT)
                            && out.getStackInSlot(1).getCount() >= 3 && out.getStackInSlot(1).getCount() <= 4,
                    "An obstructed apple slot must stop unpaid oak without stopping carrot");
            test.assertTrue(out.extractItem(4, 61, false).getCount() == 61, "The shared byproduct output must extract from the front");
            tile.getInventorySlots(null).get(tile.getInventorySlots(null).size() - 2).setStack(new ItemStack(Items.OAK_SAPLING, 5));
            test.assertTrue(MachineUpgrades.installComponent(tile, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack())
                            == MachineUpgrades.InstallResult.INSTALLED
                            && MachineUpgrades.installAugment(tile, 0, EnthalpyItems.SEED_RECOVERY_AUGMENT.toStack())
                            == MachineUpgrades.InstallResult.INSTALLED,
                    "The specialist must install through the normal upgrade mechanism");
            power(test, tile, 720);
        });
        var paid = new CompoundTag();
        test.runAfterDelay(107, () -> {
            var saved = work(tile, test, 0);
            test.assertTrue(saved.getInt("ticks") == 10 && saved.contains("sample", Tag.TAG_COMPOUND),
                    "Oak must purchase ten ticks before native tier upgrades");
            paid.merge(saved.getCompound("sample"));
            var player = OrganicInfuserIntegrationTest.nearbyPlayer(test, tile);
            var advanced = OrganicInfuserIntegrationTest.upgrade(test, player, tile,
                    MekanismItems.ADVANCED_TIER_INSTALLER.get(), Variant.ADVANCED);
            var elite = OrganicInfuserIntegrationTest.upgrade(test, player, advanced,
                    MekanismItems.ELITE_TIER_INSTALLER.get(), Variant.ELITE);
            var ultimate = OrganicInfuserIntegrationTest.upgrade(test, player, elite,
                    MekanismItems.ULTIMATE_TIER_INSTALLER.get(), Variant.ULTIMATE);
            var out = port(test, ultimate, RelativeSide.FRONT);
            test.assertTrue(work(ultimate, test, 0).equals(saved) && ultimate.liquid(0).getFluidAmount() == 750
                            && ItemStack.matches(port(test, ultimate, RelativeSide.LEFT).getStackInSlot(0), oak)
                            && ItemStack.matches(out.getStackInSlot(9), new ItemStack(Items.OAK_SAPLING, 5))
                            && ItemStack.matches(out.getStackInSlot(10), new ItemStack(Items.APPLE, 3))
                            && MachineUpgrades.stats(ultimate).seedRecovery(),
                    "The paid outcome and both common outputs must migrate with the original seed and augment");
            power(test, ultimate, 5_040);
        });
        test.runAfterDelay(184, () -> {
            OrganicInfuserTile tileAfter = test.getBlockEntity(pos);
            var out = port(test, tileAfter, RelativeSide.FRONT);
            test.assertTrue(ItemStack.matches(out.getStackInSlot(0), new ItemStack(Items.OAK_LOG, paid.getInt("harvest")))
                            && ItemStack.matches(out.getStackInSlot(9), new ItemStack(Items.OAK_SAPLING, 5 + paid.getInt("seed_return")))
                            && ItemStack.matches(out.getStackInSlot(10), new ItemStack(Items.APPLE, 3 + paid.getInt("byproduct")))
                            && ItemStack.matches(port(test, tileAfter, RelativeSide.LEFT).getStackInSlot(0), oak)
                            && tileAfter.liquid(0).isEmpty() && tileAfter.energy().getEnergy() == 0 && work(tileAfter, test, 0).isEmpty(),
                    "The promoted machine must settle the original sample and charge only its remaining fee");
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "organicCatalysts", timeoutTicks = 365)
    public static void fourMelonsProduceOneExperiencePointForTheExistingCondenser(GameTestHelper test) {
        var pos = new BlockPos(1, 1, 1);
        test.setBlock(pos, Variant.MACHINE.block());
        OrganicInfuserTile tile = test.getBlockEntity(pos);
        feed(test, tile, 0, new ItemStack(Items.MELON_SEEDS, 4), new ItemStack(Items.BONE_MEAL, 4));
        fill(test, tile, 2_000);
        power(test, tile, 15_360);
        test.runAfterDelay(330, () -> {
            test.assertTrue(tile.storedExperience() == 1 && tile.liquid().isEmpty() && tile.energy().getEnergy() == 0,
                    "Four crops must accumulate exactly one point through fractional accounting");
            test.setBlock(pos.east(), AlchemyDeviceBlocks.CONDENSER.get());
        });
        test.runAfterDelay(336, () -> {
            ExperienceCondenserTile condenser = test.getBlockEntity(pos.east());
            test.assertTrue(tile.storedExperience() == 0 && condenser.output().getFluidAmount() == 20,
                    "The condenser must withdraw that one point exactly once");
            test.succeed();
        });
    }

    private static CompoundTag work(OrganicInfuserTile tile, GameTestHelper test, int line) {
        return tile.saveWithoutMetadata(test.getLevel().registryAccess()).getList(LINES, Tag.TAG_COMPOUND).getCompound(line);
    }

    private static void feed(GameTestHelper test, OrganicInfuserTile tile, int line, ItemStack seed, ItemStack nutrient) {
        test.assertTrue(port(test, tile, RelativeSide.LEFT).insertItem(line, seed, false).isEmpty()
                        && port(test, tile, RelativeSide.RIGHT).insertItem(line, nutrient, false).isEmpty(),
                "An actual sided capability must accept the seed and catalyst");
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("mekenthalpy", path);
    }

    private record Route(String name, Item seed, Item harvest, int rate, int water, String catalyst, Item nutrient) {
    }
}
