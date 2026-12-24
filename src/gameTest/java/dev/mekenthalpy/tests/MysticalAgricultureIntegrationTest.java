package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.machine.OrganicInfuserBlocks;
import dev.mekenthalpy.machine.OrganicInfuserTile;
import dev.mekenthalpy.recipe.OrganicInfusingRecipe;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpycreateqa")
@PrefixGameTestTemplate(false)
public final class MysticalAgricultureIntegrationTest {
    private static final String PROVIDER = "mysticalagriculture";
    private static final String DIRECTORY = "integration/mysticalagriculture/cultivation/";
    private static final String WORK = "mekenthalpy_organic_infusing_work";

    @GameTest(template = "phase2", batch = "mysticalAgriculture", timeoutTicks = 260)
    public static void everyAvailableCropRetainsOneSeedAndPaysForOneEssence(GameTestHelper test) {
        var level = test.getLevel();
        var manager = level.getRecipeManager();
        var cultures = manager.getAllRecipesFor(OrganicInfusingRecipe.TYPE.get()).stream()
                .filter(rule -> rule.id().getNamespace().equals("mekenthalpy") && rule.id().getPath().startsWith(DIRECTORY))
                .sorted(Comparator.comparing(rule -> rule.id().toString())).toList();
        if (!ModList.get().isLoaded(PROVIDER)) {
            test.assertTrue(cultures.isEmpty(), "All provider codecs and cultivation must stay optional");
            test.succeed();
            return;
        }
        for (String material : List.of("air", "stone", "iron", "water", "armadillo", "breeze", "fluorite", "osmium")) {
            test.assertTrue(manager.byKey(id(material)).isPresent(), "The provider's actual active crop must load: " + material);
        }
        for (String material : List.of("chrome", "mithril", "tinkers_bronze", "titanium", "tungsten")) {
            test.assertTrue(manager.byKey(id(material)).isEmpty(), "An old removed crop must not supply a machine recipe: " + material);
        }
        var reference = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(reference);
        var origin = new BlockPos(chunk.getMinBlockX() + 2, reference.getY() + 312, chunk.getMinBlockZ() + 2);
        var crops = new ArrayList<Crop>();
        for (int i = 0; i < cultures.size(); i++) {
            var entry = cultures.get(i);
            String name = entry.id().getPath().substring(DIRECTORY.length());
            var seed = stack(name + "_seeds");
            var essence = stack(name + "_essence");
            var recipe = entry.value();
            test.assertTrue(recipe.retainSeed() && recipe.seedReturn().isEmpty() && recipe.seed().test(seed) && recipe.nutrient().isEmpty()
                            && ItemStack.matches(recipe.harvest(), essence) && recipe.ticks() == 200
                            && recipe.energyPerTick() == 500 && recipe.liquid().amount() == 1_000,
                    "Unexpected resource or seed rules for " + name);
            var pos = origin.offset(i % 11, 0, i / 11);
            level.setBlockAndUpdate(pos, OrganicInfuserBlocks.Variant.MACHINE.block().defaultBlockState());
            var tile = (OrganicInfuserTile) level.getBlockEntity(pos);
            var slots = tile.getInventorySlots(null);
            slots.getFirst().setStack(seed.copy());
            tile.liquid().setStack(new FluidStack(Fluids.WATER, 1_000));
            tile.energy().setEnergy(25_000);
            crops.add(new Crop(name, pos, seed, essence));
        }
        test.runAfterDelay(55, () -> {
            for (var crop : crops) {
                var tile = (OrganicInfuserTile) level.getBlockEntity(crop.pos());
                var slots = tile.getInventorySlots(null);
                test.assertTrue(tile.progressTicks() == 50 && tile.energy().getEnergy() == 0
                                && tile.liquid().getFluidAmount() == 1_000 && slots.get(2).isEmpty()
                                && slots.get(1).isEmpty(), "The first 25,000 J must accrue progress without bone meal for " + crop.name());
                var saved = tile.saveWithFullMetadata(level.registryAccess());
                var restored = (OrganicInfuserTile) BlockEntity.loadStatic(crop.pos(), tile.getBlockState(), saved, level.registryAccess());
                level.setBlockEntity(restored);
                test.assertTrue(saved.getCompound(WORK).equals(restored.saveWithoutMetadata(level.registryAccess()).getCompound(WORK)),
                        "Saved paid crop state changed for " + crop.name());
                restored.energy().setEnergy(25_000);
            }
        });
        for (int stage = 2; stage <= 3; stage++) {
            int paid = stage * 50;
            test.runAfterDelay(stage * 55, () -> {
                for (var crop : crops) {
                    var tile = (OrganicInfuserTile) level.getBlockEntity(crop.pos());
                    test.assertTrue(tile.progressTicks() == paid && tile.energy().getEnergy() == 0,
                            "Each charge must buy exactly 50 ticks for " + crop.name());
                    tile.energy().setEnergy(25_000);
                }
            });
        }
        test.runAfterDelay(225, () -> {
            for (var crop : crops) {
                var tile = (OrganicInfuserTile) level.getBlockEntity(crop.pos());
                var slots = tile.getInventorySlots(null);
                test.assertTrue(ItemStack.matches(slots.getFirst().getStack(), crop.seed()) && slots.get(1).isEmpty()
                                && ItemStack.matches(slots.get(2).getStack(), crop.essence()) && slots.get(4).isEmpty()
                                && tile.liquid().isEmpty() && tile.energy().getEnergy() == 0 && tile.progressTicks() == 0,
                        "The paid batch must keep one seed, settle one essence, and emit no additional seed for " + crop.name());
            }
            LogUtils.getLogger().info("MKE_MYSTICAL_QA: {} active crops paid 100,000 J each without fertilizer and kept their seeds", crops.size());
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "mysticalAgriculture", timeoutTicks = 40)
    public static void paidStableCropConsumesItsReservedBoneMealBeforeNewWorkUsesOptionalCatalysts(GameTestHelper test) {
        if (!ModList.get().isLoaded(PROVIDER)) {
            test.succeed();
            return;
        }
        var pos = new BlockPos(1, 1, 1);
        test.setBlock(pos, OrganicInfuserBlocks.Variant.MACHINE.block());
        OrganicInfuserTile tile = test.getBlockEntity(pos);
        var slots = tile.getInventorySlots(null);
        slots.getFirst().setStack(stack("iron_seeds"));
        slots.get(1).setStack(new ItemStack(Items.BONE_MEAL));
        tile.liquid().setStack(new FluidStack(Fluids.WATER, 1_000));

        // The published 0.1.0 recipe paid 500 J per tick and used one fixed dose of bone meal.
        var work = new CompoundTag();
        work.putInt("ticks", 198);
        work.putString("recipe", id("iron").toString());
        work.putString("signature", "{energy_per_tick:500,harvest:{count:1,id:\"mysticalagriculture:iron_essence\"},"
                + "liquid:{amount:1000,tag:\"minecraft:water\"},nutrient:{count:1,item:\"minecraft:bone_meal\"},"
                + "retain_seed:1b,seed:{count:1,item:\"mysticalagriculture:iron_seeds\"},ticks:200}");
        var registries = test.getLevel().registryAccess();
        var stored = tile.saveWithoutMetadata(registries);
        stored.put(WORK, work);
        tile.loadWithComponents(stored, registries);
        tile.energy().setEnergy(1_000);

        test.runAfterDelay(7, () -> {
            test.assertTrue(ItemStack.matches(slots.getFirst().getStack(), stack("iron_seeds"))
                            && slots.get(1).isEmpty() && ItemStack.matches(slots.get(2).getStack(), stack("iron_essence"))
                            && tile.energy().getEnergy() == 0 && tile.liquid().isEmpty() && tile.progressTicks() == 0,
                    "The exact old signature must finish once, spending its last 1,000 J, water and required bone meal");
            slots.get(1).setStack(new ItemStack(Items.BONE_MEAL));
            tile.liquid().setStack(new FluidStack(Fluids.WATER, 1_000));
            tile.energy().setEnergy(400);
        });
        test.runAfterDelay(13, () -> {
            var started = tile.saveWithoutMetadata(registries).getCompound(WORK);
            test.assertTrue(tile.progressTicks() == 1 && tile.energy().getEnergy() == 0
                            && started.getString("catalyst").contains("bone_meal") && !started.getString("signature").contains("nutrient:"),
                    "Fresh work may use bone meal as a probabilistic catalyst with a 400 J tick rather than requiring it");
            test.succeed();
        });
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath("mekenthalpy", DIRECTORY + name);
    }

    private static ItemStack stack(String name) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath(PROVIDER, name)).orElseThrow());
    }

    private record Crop(String name, BlockPos pos, ItemStack seed, ItemStack essence) {
    }
}
