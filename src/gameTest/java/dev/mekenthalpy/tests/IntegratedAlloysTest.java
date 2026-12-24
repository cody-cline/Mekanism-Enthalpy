package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.InductionReclaimerBlocks;
import dev.mekenthalpy.machine.InductionReclaimerTile;
import dev.mekenthalpy.machine.SolidProcessorBlocks;
import dev.mekenthalpy.machine.SolidProcessorTile;
import dev.mekenthalpy.recipe.SolidProcessingRecipe.Kind;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import mekanism.api.RelativeSide;
import mekanism.common.recipe.MekanismRecipeType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.machine.TileEntityCrusher;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.core.Direction;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class IntegratedAlloysTest {
    private static final List<Metal> METALS = List.of(
            new Metal("steel", "mekanism:ingot_steel", "mekanism:nugget_steel", "mekanism:dust_steel", "mekanism:block_steel"));

    @GameTest(template = "phase2", batch = "integratedMetals", timeoutTicks = 285)
    public static void alloyingAndNativePowderRoutesReuseTheCorrectMaterials(GameTestHelper test) {
        var level = test.getLevel();
        var pos = origin(test, 302);
        // Only the GameTest pack tags the disc fragment as coal coke.
        var melts = List.of(
                new AlloyFeed("minecraft:iron_ingot", "minecraft:disc_fragment_5", METALS.get(0).ingot(), 1, 4_800),
                new AlloyFeed("mekanism:dust_iron", "minecraft:disc_fragment_5", METALS.get(0).ingot(), 1, 4_800));
        var alloying = new ArrayList<InductionReclaimerTile>();
        for (int i = 0; i < melts.size(); i++) {
            var sample = melts.get(i);
            var tile = recycler(test, pos.east(2 * i));
            feed(test, tile, RelativeSide.LEFT, stack(sample.base(), 1));
            feed(test, tile, RelativeSide.BACK, stack(sample.flux(), 1));
            tile.energy().setEnergy(sample.charge());
            alloying.add(tile);
        }
        test.assertTrue(List.of("steel_ingot", "steel_nugget", "steel_dust", "steel_block").stream()
                        .noneMatch(id -> BuiltInRegistries.ITEM.containsKey(ResourceLocation.fromNamespaceAndPath("mekenthalpy", id))),
                "Metal stock must come from the existing Mekanism registrations");
        var crushers = new ArrayList<TileEntityCrusher>();
        var remelts = new ArrayList<InductionReclaimerTile>();
        for (int i = 0; i < METALS.size(); i++) {
            var metal = METALS.get(i);
            var at = pos.offset(3 * i, 0, 3);
            level.setBlockAndUpdate(at, MekanismBlocks.CRUSHER.get().defaultBlockState());
            var crusher = (TileEntityCrusher) level.getBlockEntity(at);
            var ingot = stack(metal.ingot(), 1);
            var dust = stack(metal.dust(), 1);
            var nativeCrushing = MekanismRecipeType.CRUSHING.get().getInputCache().findFirstRecipe(level, ingot);
            test.assertTrue(nativeCrushing != null && ItemStack.matches(nativeCrushing.getOutput(ingot), dust),
                    "The native crusher must select the exact one-to-one route for " + metal.name());
            var input = new SingleRecipeInput(dust);
            var smelt = level.getRecipeManager().getRecipeFor(RecipeType.SMELTING, input, level).orElseThrow();
            var blast = level.getRecipeManager().getRecipeFor(RecipeType.BLASTING, input, level).orElseThrow();
            test.assertTrue(ItemStack.matches(smelt.value().assemble(input, level.registryAccess()), ingot)
                            && ItemStack.matches(blast.value().assemble(input, level.registryAccess()), ingot)
                            && smelt.id().getNamespace().equals("mekanism") && blast.id().getNamespace().equals("mekanism"),
                    "Recycling powder must preserve the native steel furnace routes and the one-to-one ratio");
            crusher.getInventorySlots(null).getFirst().setStack(ingot);
            crusher.getEnergyContainer().setEnergy(crusher.getTicksRequired() * crusher.getEnergyContainer().getEnergyPerTick());
            crushers.add(crusher);
            remelts.add(recycler(test, at.south(2)));
        }
        test.runAfterDelay(215, () -> {
            for (int i = 0; i < melts.size(); i++) {
                var plan = melts.get(i);
                var tile = alloying.get(i);
                test.assertTrue(ItemStack.matches(port(test, tile, RelativeSide.FRONT).getStackInSlot(0), stack(plan.result(), plan.count()))
                                && port(test, tile, RelativeSide.LEFT).getStackInSlot(0).isEmpty()
                                && port(test, tile, RelativeSide.BACK).getStackInSlot(0).isEmpty()
                                && tile.energy().getEnergy() == 0,
                        "The single metal batch must spend both ingredients and exactly its authored fee");
            }
            for (int i = 0; i < METALS.size(); i++) {
                var crusher = crushers.get(i);
                var powder = crusher.getInventorySlots(null).get(1);
                var tile = remelts.get(i);
                test.assertTrue(ItemStack.matches(powder.getStack(), stack(METALS.get(i).dust(), 1))
                                && crusher.getEnergyContainer().getEnergy() == 0,
                        "Both native crushers must actually deliver one powder");
                feed(test, tile, RelativeSide.LEFT, powder.getStack().copy());
                powder.setEmpty();
                tile.energy().setEnergy(2_400);
            }
        });
        test.runAfterDelay(263, () -> {
            for (int i = 0; i < METALS.size(); i++) {
                var tile = remelts.get(i);
                test.assertTrue(ItemStack.matches(port(test, tile, RelativeSide.FRONT).getStackInSlot(0), stack(METALS.get(i).ingot(), 1))
                                && port(test, tile, RelativeSide.LEFT).getStackInSlot(0).isEmpty() && tile.energy().getEnergy() == 0,
                        "Induction remelting must complete the one-to-one recovery path");
            }
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "integratedMetals", timeoutTicks = 150)
    public static void bothMetalSetsCompleteEveryPressRoute(GameTestHelper test) {
        var level = test.getLevel();
        var origin = origin(test, 300);
        var recipes = level.getRecipeManager();
        var presses = new ArrayList<SolidProcessorTile>();
        var products = new ArrayList<ItemStack>();
        var molds = new ArrayList<ItemStack>();
        test.assertTrue(recipes.getAllRecipesFor(Kind.PRESSING.type()).stream()
                        .filter(entry -> entry.id().getPath().startsWith("integration/alloys/")).count() == 5,
                "The five press routes for steel must load");
        for (var metal : METALS) {
            verifyWorkbench(test, metal);
            var possibilities = List.of(
                    new PressFeed("nugget_packing", metal.nugget(), 9, metal.ingot(), 1, EnthalpyItems.PACKING_3X3_DIE.toStack(), 400),
                    new PressFeed("block_packing", metal.ingot(), 9, metal.block(), 1, EnthalpyItems.PACKING_3X3_DIE.toStack(), 400),
                    new PressFeed("nugget_unpacking", metal.ingot(), 1, metal.nugget(), 9, EnthalpyItems.UNPACKING_DIE.toStack(), 400),
                    new PressFeed("block_unpacking", metal.block(), 1, metal.ingot(), 9, EnthalpyItems.UNPACKING_DIE.toStack(), 400),
                    new PressFeed("ingot_to_plate", metal.ingot(), 1, "mekenthalpy:" + metal.name() + "_plate", 1,
                            ItemStack.EMPTY, 6_000));
            for (var testCase : possibilities) {
                var pos = origin.offset(2 * (presses.size() % 4), 0, 2 * (presses.size() / 4));
                level.setBlockAndUpdate(pos, SolidProcessorBlocks.Variant.PRESS.block().defaultBlockState());
                var tile = (SolidProcessorTile) level.getBlockEntity(pos);
                test.assertTrue(recipes.byKey(id(metal.name() + "/press/" + testCase.recipe())).isPresent(),
                        "The named stock route must be present for " + testCase.recipe());
                feed(test, tile, RelativeSide.LEFT, stack(testCase.input(), testCase.amount()));
                feed(test, tile, RelativeSide.RIGHT, testCase.die().copy());
                tile.energy().setEnergy(testCase.charge());
                presses.add(tile);
                products.add(stack(testCase.output(), testCase.count()));
                molds.add(testCase.die());
            }
        }
        test.runAfterDelay(125, () -> {
            for (int i = 0; i < presses.size(); i++) {
                var machine = presses.get(i);
                test.assertTrue(ItemStack.matches(port(test, machine, RelativeSide.FRONT).getStackInSlot(0), products.get(i))
                                && ItemStack.matches(machine.getInventorySlots(null).get(3).getStack(), molds.get(i))
                                && machine.energy().getEnergy() == 0 && port(test, machine, RelativeSide.LEFT).getStackInSlot(0).isEmpty(),
                        "Every authored press route must pay fully, deliver the exact quantity, and retain its die");
            }
            test.succeed();
        });
    }

    @GameTest(template = "phase2", templateNamespace = "mekenthalpycreateqa", batch = "integratedMetals", timeoutTicks = 100)
    public static void realMekanismSteelAndBronzeEquipmentRecycleIndependently(GameTestHelper test) {
        var level = test.getLevel();
        var origin = origin(test, 287);
        var feeds = new ArrayList<RecycleFeed>();
        boolean tools = ModList.get().isLoaded("mekanismtools");
        var recipes = level.getRecipeManager();
        test.assertTrue(recipes.byKey(id("steel/recycle_tools")).isPresent() == tools
                        && recipes.byKey(id("steel/recycle_armor")).isPresent() == tools,
                "The steel equipment recipes must load when their optional inputs exist");
        for (String kind : List.of("tools", "armor")) {
            test.assertTrue(recipes.byKey(ResourceLocation.parse("mekenthalpy:induction_finishing/bronze_" + kind)).isPresent() == tools,
                    "Bronze equipment uses an optional material tag for " + kind);
        }
        if (tools) {
            for (String metal : List.of("steel", "bronze")) {
                for (String piece : List.of("axe", "hoe", "paxel", "pickaxe", "shield", "shovel", "sword",
                        "boots", "chestplate", "helmet", "leggings")) {
                    boolean armor = List.of("boots", "chestplate", "helmet", "leggings").contains(piece);
                    var item = stack("mekanismtools:" + metal + "_" + piece, 1);
                    int experience = (armor ? 3 : 1) * (metal.equals("bronze") ? 30 : 40);
                    if (piece.equals("helmet")) {
                        var enchantments = level.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
                        var protection = enchantments.getHolderOrThrow(Enchantments.PROTECTION);
                        item.enchant(protection, 2);
                        item.enchant(enchantments.getHolderOrThrow(Enchantments.BINDING_CURSE), 1);
                        experience += 100 * protection.value().getMinCost(2);
                    }
                    if (item.isDamageableItem()) {
                        item.setDamageValue(item.getMaxDamage() / 2);
                    }
                    feeds.add(new RecycleFeed(item, "mekanism:ingot_" + metal, armor ? 3 : 1, experience));
                }
            }
        }
        var machines = new ArrayList<InductionReclaimerTile>();
        for (int i = 0; i < feeds.size(); i++) {
            var tile = recycler(test, origin.offset(i % 5, 0, i / 5));
            feed(test, tile, RelativeSide.LEFT, feeds.get(i).stack());
            tile.energy().setEnergy(4_800);
            machines.add(tile);
        }
        test.runAfterDelay(88, () -> {
            for (int i = 0; i < feeds.size(); i++) {
                var feed = feeds.get(i);
                var tile = machines.get(i);
                int xp = tile.storedExperience() * 100 + tile.saveWithoutMetadata(level.registryAccess())
                        .getInt("mekenthalpy_device_experience_hundredths");
                test.assertTrue(ItemStack.matches(port(test, tile, RelativeSide.FRONT).getStackInSlot(0), stack(feed.result(), feed.count()))
                                && tile.energy().getEnergy() == 0 && port(test, tile, RelativeSide.LEFT).getStackInSlot(0).isEmpty()
                                && xp == feed.experience(),
                        "Each conditional recycling route must retain its counts, fee, and exact non-curse experience");
            }
            LogUtils.getLogger().info("MKE_ALLOY_QA: {} registered steel and bronze equipment items recycled with the official add-on",
                    feeds.size());
            test.succeed();
        });
    }

    private static void verifyWorkbench(GameTestHelper test, Metal metal) {
        var ingot = stack(metal.ingot(), 1);
        var nugget = stack(metal.nugget(), 1);
        var block = stack(metal.block(), 1);
        verifyCrafting(test, CraftingInput.of(3, 3, Collections.nCopies(9, ingot)), block);
        verifyCrafting(test, CraftingInput.of(3, 3, Collections.nCopies(9, nugget)), ingot);
        verifyCrafting(test, CraftingInput.of(1, 1, List.of(block)), ingot.copyWithCount(9));
        verifyCrafting(test, CraftingInput.of(1, 1, List.of(ingot)), nugget.copyWithCount(9));
    }

    private static void verifyCrafting(GameTestHelper test, CraftingInput input, ItemStack output) {
        var level = test.getLevel();
        var found = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow().value();
        test.assertTrue(ItemStack.matches(found.assemble(input, level.registryAccess()), output),
                "Workbench conversion must conserve the original quantities for " + output);
    }

    private static InductionReclaimerTile recycler(GameTestHelper test, BlockPos pos) {
        var level = test.getLevel();
        level.setBlockAndUpdate(pos, InductionReclaimerBlocks.Variant.MACHINE.block().defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
        return (InductionReclaimerTile) level.getBlockEntity(pos);
    }

    private static IItemHandler port(GameTestHelper test, TileEntityMekanism tile, RelativeSide side) {
        var handler = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, tile.getBlockPos(), side.getDirection(tile.getDirection()));
        test.assertTrue(handler != null, "Expected a native item port on " + side);
        return handler;
    }

    private static void feed(GameTestHelper test, TileEntityMekanism tile, RelativeSide side, ItemStack stack) {
        test.assertTrue(port(test, tile, side).insertItem(0, stack, false).isEmpty(), "The normal port must accept " + stack);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("mekenthalpy", "integration/alloys/" + path);
    }

    private static ItemStack stack(String id, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElseThrow(), count);
    }

    private static BlockPos origin(GameTestHelper test, int height) {
        var base = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(base);
        return new BlockPos(chunk.getMinBlockX() + 4, base.getY() + height, chunk.getMinBlockZ() + 4);
    }

    private record Metal(String name, String ingot, String nugget, String dust, String block) {
    }

    private record AlloyFeed(String base, String flux, String result, int count, long charge) {
    }

    private record PressFeed(String recipe, String input, int amount, String output, int count, ItemStack die, long charge) {
    }

    private record RecycleFeed(ItemStack stack, String result, int count, int experience) {
    }
}
