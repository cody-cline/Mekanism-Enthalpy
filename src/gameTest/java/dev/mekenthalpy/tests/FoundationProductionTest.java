package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.FrontAndTop;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpycreateqa")
@PrefixGameTestTemplate(false)
public final class FoundationProductionTest {
    @GameTest(template = "phase2", batch = "foundationProduction", timeoutTicks = 240)
    public static void sixIndustrialOreVariantsCookInBothVanillaFurnaces(GameTestHelper test) {
        var level = test.getLevel();
        var start = origin(test, 44);
        var furnaces = new ArrayList<FurnaceCharge>();
        for (String mineral : List.of("apatite", "cinnabar", "sulfur")) {
            String result = mineral.equals("sulfur") ? "mekanism:dust_sulfur" : "mekenthalpy:" + mineral;
            for (String prefix : List.of("", "deepslate_")) {
                var ore = stack("mekenthalpy:" + prefix + mineral + "_ore", 1);
                for (boolean blast : new boolean[]{false, true}) {
                    int index = furnaces.size();
                    var pos = start.offset(index % 4, 0, index / 4);
                    level.setBlockAndUpdate(pos, (blast ? Blocks.BLAST_FURNACE : Blocks.FURNACE).defaultBlockState());
                    var furnace = (AbstractFurnaceBlockEntity) level.getBlockEntity(pos);
                    furnace.setItem(0, ore.copy());
                    furnace.setItem(1, new ItemStack(Items.COAL));
                    furnaces.add(new FurnaceCharge(furnace, stack(result, 1), blast));
                }
            }
        }
        test.runAfterDelay(110, () -> {
            for (var charge : furnaces) {
                var furnace = charge.furnace();
                test.assertTrue(charge.blast() ? ItemStack.matches(furnace.getItem(2), charge.product())
                                : furnace.getItem(2).isEmpty() && !furnace.getItem(0).isEmpty(),
                        "Only the blast furnace finishes within the first 110 ticks: " + charge.product());
            }
        });
        test.runAfterDelay(210, () -> {
            for (var charge : furnaces) {
                var furnace = charge.furnace();
                test.assertTrue(ItemStack.matches(furnace.getItem(2), charge.product())
                                && furnace.getItem(0).isEmpty() && furnace.getItem(1).isEmpty(),
                        "One actual ore and one piece of fuel must produce one matching mineral");
            }
            LogUtils.getLogger().info("MKE_FOUNDATION_FURNACE_QA: twelve actual furnaces finished both stone variants");
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "foundationProduction", timeoutTicks = 28)
    public static void vanillaCraftersSettleAllNewAlloysAndGears(GameTestHelper test) {
        var work = new ArrayList<WorkbenchCharge>();
        var metals = List.of("iron", "copper", "gold", "tin", "lead", "silver",
                "nickel", "constantan", "electrum", "invar", "signalum", "lumium", "enderium");
        for (String metal : metals) {
            var ingot = switch (metal) {
                case "iron", "copper", "gold" -> stack("minecraft:" + metal + "_ingot", 1);
                case "tin", "lead" -> stack("mekanism:ingot_" + metal, 1);
                default -> stack("mekenthalpy:" + metal + "_ingot", 1);
            };
            var empty = ItemStack.EMPTY;
            work.add(new WorkbenchCharge("foundation/workbench_gears/" + metal,
                    List.of(empty, ingot, empty, ingot, new ItemStack(Items.IRON_NUGGET), ingot, empty, ingot, empty),
                    stack("mekenthalpy:" + metal + "_gear", 1)));
        }
        work.add(alloy("bronze", "mekanism:ingot_bronze", "minecraft:copper_ingot", "mekanism:dust_copper",
                "minecraft:copper_ingot", "mekanism:ingot_tin"));
        work.add(alloy("constantan", "mekenthalpy:constantan_ingot", "mekanism:dust_copper", "mekenthalpy:nickel_ingot"));
        work.add(alloy("electrum", "mekenthalpy:electrum_ingot", "minecraft:gold_ingot", "mekenthalpy:silver_dust"));
        work.add(alloy("invar", "mekenthalpy:invar_ingot", "mekanism:dust_iron", "minecraft:iron_ingot", "mekenthalpy:nickel_dust"));
        work.add(new WorkbenchCharge("foundation/bronze/blend", List.of(stack("mekanism:dust_copper", 1),
                stack("mekanism:dust_copper", 1), stack("mekanism:dust_copper", 1), stack("mekanism:dust_tin", 1)),
                stack("mekanism:dust_bronze", 4)));

        var level = test.getLevel();
        var start = origin(test, 61);
        var stations = new ArrayList<CrafterRun>();
        for (int i = 0; i < work.size(); i++) {
            var charge = work.get(i);
            var recipeId = id("mekenthalpy:" + charge.recipe());
            var grid = new ArrayList<>(charge.inputs());
            while (grid.size() < 9) {
                grid.add(ItemStack.EMPTY);
            }
            var input = CraftingInput.of(3, 3, grid);
            var matches = level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING).stream()
                    .filter(holder -> holder.value().matches(input, level)).toList();
            test.assertTrue(matches.size() == 1 && matches.getFirst().id().equals(recipeId),
                    "Only the intended workbench recipe should match " + recipeId + ": " + matches);
            test.assertTrue(level.getServer().getAdvancements().get(id("mekenthalpy:recipes/" + charge.recipe())) != null,
                    "The recipe book must load the advancement for " + recipeId);

            var pos = start.offset((i % 4) * 3, 0, (i / 4) * 3);
            level.setBlockAndUpdate(pos.north(), Blocks.CHEST.defaultBlockState());
            level.setBlockAndUpdate(pos, Blocks.CRAFTER.defaultBlockState().setValue(BlockStateProperties.ORIENTATION, FrontAndTop.NORTH_UP));
            var crafter = (CrafterBlockEntity) level.getBlockEntity(pos);
            for (int slot = 0; slot < 9; slot++) {
                crafter.setItem(slot, grid.get(slot).copy());
            }
            var output = (ChestBlockEntity) level.getBlockEntity(pos.north());
            stations.add(new CrafterRun(crafter, output, charge.product(), recipeId));
            level.setBlockAndUpdate(pos.south(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        }
        test.runAfterDelay(15, () -> {
            for (var station : stations) {
                test.assertTrue(station.crafter().isEmpty()
                                && ItemStack.matches(station.output().getItem(0), station.product())
                                && station.output().getItem(1).isEmpty(),
                        "The real crafter consumes all ingredients and emits exactly one batch for " + station.recipe());
            }
            LogUtils.getLogger().info("MKE_FOUNDATION_WORKBENCH_QA: {} actual crafters settled canonical gear and alloy outputs", stations.size());
            test.succeed();
        });
    }

    private static WorkbenchCharge alloy(String metal, String result, String... ingredients) {
        var inputs = new ArrayList<ItemStack>();
        for (String ingredient : ingredients) {
            inputs.add(stack(ingredient, 1));
        }
        inputs.add(new ItemStack(Items.FIRE_CHARGE));
        return new WorkbenchCharge("charge_crafting/fire/" + metal, inputs, stack(result, ingredients.length));
    }

    private static BlockPos origin(GameTestHelper test, int height) {
        var base = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(base);
        return new BlockPos(chunk.getMinBlockX() + 1, base.getY() + height, chunk.getMinBlockZ() + 2);
    }

    private static ItemStack stack(String item, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(id(item)).orElseThrow(), count);
    }

    private static ResourceLocation id(String value) {
        return ResourceLocation.parse(value);
    }

    private record FurnaceCharge(AbstractFurnaceBlockEntity furnace, ItemStack product, boolean blast) {
    }

    private record WorkbenchCharge(String recipe, List<ItemStack> inputs, ItemStack product) {
    }

    private record CrafterRun(CrafterBlockEntity crafter, ChestBlockEntity output, ItemStack product, ResourceLocation recipe) {
    }
}
