package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.machine.InductionReclaimerBlocks.Variant;
import dev.mekenthalpy.machine.InductionReclaimerTile;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import mekanism.api.RelativeSide;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class CopperEquipmentIntegrationTest {
    private static final String EQUIPMENT = "copperequipment";
    private static final String TOOLS_AND_ARMOUR = "copper_tools_and_armour";

    @GameTest(template = "phase2", batch = "copperEquipment", timeoutTicks = 110)
    public static void realCopperEquipmentUsesSidedInputAndPaysTheNormalRecyclingFee(GameTestHelper test) {
        var cases = new ArrayList<Gear>();
        if (ModList.get().isLoaded(EQUIPMENT)) {
            for (var item : List.of("axe", "hoe", "pickaxe", "shears", "shovel", "sword")) {
                cases.add(new Gear(EQUIPMENT, "copper_" + item, 1));
                cases.add(new Gear(EQUIPMENT, "waxed_copper_" + item, 1));
            }
            for (var item : List.of("boots", "chestplate", "helmet", "leggings")) {
                cases.add(new Gear(EQUIPMENT, "copper_" + item, 3));
                cases.add(new Gear(EQUIPMENT, "waxed_copper_" + item, 3));
            }
            cases.add(new Gear(EQUIPMENT, "copper_horse_armor", 3));
        }
        if (ModList.get().isLoaded(TOOLS_AND_ARMOUR)) {
            for (var item : List.of("axe", "hoe", "pickaxe", "shovel", "sword")) {
                cases.add(new Gear(TOOLS_AND_ARMOUR, "coppertools_" + item, 1));
            }
            for (var item : List.of("boots", "chestplate", "helmet", "leggings")) {
                cases.add(new Gear(TOOLS_AND_ARMOUR, "jikjj_armor_" + item, 3));
            }
        }
        if (cases.isEmpty()) {
            test.assertTrue(!BuiltInRegistries.ITEM.containsKey(ResourceLocation.fromNamespaceAndPath(EQUIPMENT, "copper_sword"))
                            && !BuiltInRegistries.ITEM.containsKey(ResourceLocation.fromNamespaceAndPath(TOOLS_AND_ARMOUR, "coppertools_sword")),
                    "The optional data must load without either equipment registry");
            test.succeed();
            return;
        }

        var level = test.getLevel();
        var reference = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(reference);
        var origin = new BlockPos(chunk.getMinBlockX() + 4, reference.getY() + 343, chunk.getMinBlockZ() + 4);
        var enchants = level.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        var machines = new ArrayList<InductionReclaimerTile>();
        for (int i = 0; i < cases.size(); i++) {
            var gear = cases.get(i);
            var id = ResourceLocation.fromNamespaceAndPath(gear.namespace(), gear.item());
            var input = new ItemStack(BuiltInRegistries.ITEM.getOptional(id).orElseThrow());
            if (input.isDamageableItem()) {
                input.setDamageValue(input.getMaxDamage() / 2);
            }
            if (gear.item().equals("waxed_copper_pickaxe")) {
                var efficiency = enchants.getHolderOrThrow(Enchantments.EFFICIENCY);
                input.enchant(efficiency, 2);
            }
            if (gear.item().equals("jikjj_armor_helmet")) {
                var protection = enchants.getHolderOrThrow(Enchantments.PROTECTION);
                input.enchant(protection, 2);
                input.enchant(enchants.getHolderOrThrow(Enchantments.BINDING_CURSE), 1);
            }
            var pos = origin.offset(i % 6, 0, i / 6);
            level.setBlockAndUpdate(pos, Variant.MACHINE.block().defaultBlockState());
            var tile = (InductionReclaimerTile) level.getBlockEntity(pos);
            test.assertTrue(itemPort(test, tile, RelativeSide.LEFT).insertItem(0, input, false).isEmpty(),
                    "The normal recycling inlet must accept " + id);
            tile.energy().setEnergy(4_800);
            machines.add(tile);
        }
        test.succeedWhen(() -> {
            for (int i = 0; i < cases.size(); i++) {
                var tile = machines.get(i);
                var expected = new ItemStack(Items.COPPER_INGOT, cases.get(i).ingots());
                test.assertTrue(ItemStack.matches(expected, itemPort(test, tile, RelativeSide.FRONT).getStackInSlot(0))
                                && itemPort(test, tile, RelativeSide.LEFT).getStackInSlot(0).isEmpty()
                                && tile.energy().getEnergy() == 0,
                        "Recycling must settle the exact copper once for " + cases.get(i));
            }
            LogUtils.getLogger().info("MKE_COPPER_QA: {} real optional gear items recycled", cases.size());
        });
    }

    @GameTest(template = "phase2", batch = "copperEquipment")
    public static void copperIngotHasOneNuggetProducerAndLegacyNuggetsStillCraft(GameTestHelper test) {
        var level = test.getLevel();
        var manager = level.getRecipeManager();
        var copper = CraftingInput.of(1, 1, List.of(new ItemStack(Items.COPPER_INGOT)));
        var routes = manager.getAllRecipesFor(RecipeType.CRAFTING).stream()
                .filter(entry -> entry.value().matches(copper, level))
                .filter(entry -> entry.value().assemble(copper, level.registryAccess()).getCount() == 9).toList();
        boolean supplier = ModList.get().isLoaded(EQUIPMENT);
        var expected = ResourceLocation.fromNamespaceAndPath(supplier ? EQUIPMENT : "mekenthalpy", "copper_nugget");
        var fallback = ResourceLocation.fromNamespaceAndPath("mekenthalpy", "mineral_materials/copper_nuggets");
        var remaining = ResourceLocation.fromNamespaceAndPath("mekenthalpy", "mineral_materials/copper_nuggets_tagged_ingots");
        test.assertTrue(routes.size() == 1 && manager.byKey(fallback).isPresent() != supplier
                        && manager.byKey(remaining).isPresent() == supplier
                        && routes.getFirst().value().assemble(copper, level.registryAccess()).is(
                                BuiltInRegistries.ITEM.getOptional(expected).orElseThrow()),
                "A vanilla copper ingot must have exactly one nine-nugget result in either configuration");

        var mkeNugget = BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("mekenthalpy", "copper_nugget")).orElseThrow();
        if (supplier) {
            var taggedIngot = (CraftingRecipe) manager.byKey(remaining).orElseThrow().value();
            for (var item : List.of("compressed_copper", "compressed_waxed_copper")) {
                var stack = new ItemStack(BuiltInRegistries.ITEM.getOptional(
                        ResourceLocation.fromNamespaceAndPath(EQUIPMENT, item)).orElseThrow());
                var grid = CraftingInput.of(1, 1, List.of(stack));
                test.assertTrue(taggedIngot.matches(grid, level) && ItemStack.matches(
                                taggedIngot.assemble(grid, level.registryAccess()), new ItemStack(mkeNugget, 9)),
                        "The alternate tagged ingot must retain its legacy nine-nugget recipe for " + item);
            }
        }
        var common = manager.byKey(ResourceLocation.fromNamespaceAndPath("mekenthalpy", "mineral_materials/copper_ingot")).orElseThrow();
        var grid = new ArrayList<>(Collections.nCopies(9, new ItemStack(mkeNugget)));
        if (supplier) {
            grid.set(0, new ItemStack(BuiltInRegistries.ITEM.getOptional(expected).orElseThrow()));
        }
        var nuggets = CraftingInput.of(3, 3, grid);
        var recipe = (CraftingRecipe) common.value();
        test.assertTrue(recipe.matches(nuggets, level) && ItemStack.matches(recipe.assemble(nuggets, level.registryAccess()),
                        new ItemStack(Items.COPPER_INGOT)),
                "Nine tagged nuggets, including legacy or mixed inventory, must return exactly one ingot");
        test.succeed();
    }

    private static IItemHandler itemPort(GameTestHelper test, InductionReclaimerTile tile, RelativeSide side) {
        var port = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, tile.getBlockPos(), side.getDirection(tile.getDirection()));
        test.assertTrue(port != null, "Missing item port " + side);
        return port;
    }

    private record Gear(String namespace, String item, int ingots) {
    }
}
