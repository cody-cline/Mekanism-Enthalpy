package dev.mekenthalpy.tests;

import dev.mekenthalpy.machine.FluidTransposerBlocks;
import dev.mekenthalpy.machine.FluidTransposerTile;
import dev.mekenthalpy.recipe.FluidTransposingRecipe;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.RelativeSide;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class FluidCoverageTest {

    @GameTest(template = "phase2", batch = "bottlingCatalogue", timeoutTicks = 95)
    public static void allTwentyTwoBottlerRoutesSettleAndTheOldMudBatchRemains(GameTestHelper test) {
        var level = test.getLevel();
        var manager = level.getRecipeManager();
        var recipes = manager.getAllRecipesFor(FluidTransposingRecipe.TYPE.get()).stream().filter(holder -> {
            String path = holder.id().getPath();
            return path.startsWith("fluid_transposing/bottling/") || List.of("fluid_transposing/mud_single",
                    "harvest/bottle_honey", "portable_fluids/bottle_experience").contains(path);
        }).toList();
        test.assertTrue(recipes.size() == 22, "All bottling processes must appear in the live recipe manager");
        var field = origin(test, 340);
        var loaded = new ArrayList<FluidTransposerTile>();
        for (int i = 0; i < recipes.size(); i++) {
            var recipe = recipes.get(i).value();
            var tile = transposer(test, grid(field, i));
            var ingredient = recipe.fluidInput().orElseThrow();
            var feed = ingredient.getFluids()[0].copy();
            feed.setAmount(ingredient.amount());
            var material = recipe.input().getItems()[0].copyWithCount(1);
            test.assertTrue(itemPort(test, tile, RelativeSide.LEFT).insertItem(0, material, false).isEmpty()
                            && fluidPort(test, tile, RelativeSide.BACK).fill(feed, FluidAction.EXECUTE) == ingredient.amount(),
                    "The separate native material and fluid ports must accept their recipe inputs for " + recipes.get(i).id());
            tile.energy().setEnergy((long) recipe.ticks() * recipe.energyPerTick());
            loaded.add(tile);
        }
        var old = transposer(test, field.above(9));
        test.assertTrue(itemPort(test, old, RelativeSide.LEFT).insertItem(0, new ItemStack(Items.DIRT, 4), false).isEmpty()
                        && fluidPort(test, old, RelativeSide.BACK).fill(new FluidStack(Fluids.WATER, 1_000), FluidAction.EXECUTE) == 1_000,
                "The original four-item route must still accept automation");
        old.energy().setEnergy(2_400);
        test.runAfterDelay(8, () -> {
            var batch = old.saveWithoutMetadata(level.registryAccess()).getCompound("mekenthalpy_fluid_transposing_work");
            test.assertTrue(batch.getString("recipe").equals("mekenthalpy:fluid_transposing/infuse_mud"),
                    "The original bulk mud process must take priority when it can operate");
            test.runAfterDelay(59, () -> {
                for (int i = 0; i < loaded.size(); i++) {
                    var tile = loaded.get(i);
                    var holder = recipes.get(i);
                    var output = itemPort(test, tile, RelativeSide.FRONT).extractItem(0, 64, false);
                    test.assertTrue(ItemStack.matches(output, holder.value().result()) && tile.energy().getEnergy() == 0
                                    && tile.inputTank().isEmpty() && tile.outputTank().isEmpty()
                                    && itemPort(test, tile, RelativeSide.LEFT).getStackInSlot(0).isEmpty(),
                            "The full material, liquid and charge must settle exactly once for " + holder.id());
                    if (holder.id().getPath().endsWith("/water_bottle")) {
                        var potion = output.get(DataComponents.POTION_CONTENTS);
                        test.assertTrue(output.is(Items.POTION) && potion != null && potion.is(Potions.WATER),
                                "Filling plain water must make the vanilla water potion component");
                    }
                }
                test.assertTrue(ItemStack.matches(itemPort(test, old, RelativeSide.FRONT).extractItem(0, 64, false),
                                new ItemStack(Items.MUD, 4)) && old.energy().getEnergy() == 0,
                        "The inherited bulk mud batch must still finish at its previous price");
                test.succeed();
            });
        });
    }

    private static FluidTransposerTile transposer(GameTestHelper test, BlockPos pos) {
        var level = test.getLevel();
        level.setBlockAndUpdate(pos, FluidTransposerBlocks.Variant.MACHINE.block().defaultBlockState());
        return (FluidTransposerTile) level.getBlockEntity(pos);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("mekenthalpy", path);
    }

    private static BlockPos grid(BlockPos start, int i) {
        return start.offset(2 * (i % 4), 2 * (i / 16), 2 * ((i / 4) % 4));
    }

    private static BlockPos origin(GameTestHelper test, int height) {
        var base = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(base);
        return new BlockPos(chunk.getMinBlockX() + 5, base.getY() + height, chunk.getMinBlockZ() + 5);
    }

    private static IItemHandler itemPort(GameTestHelper test, TileEntityMekanism tile, RelativeSide side) {
        var port = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, tile.getBlockPos(), side.getDirection(tile.getDirection()));
        test.assertTrue(port != null, "Missing configured item port " + side);
        return port;
    }

    private static IFluidHandler fluidPort(GameTestHelper test, TileEntityMekanism tile, RelativeSide side) {
        var port = test.getLevel().getCapability(Capabilities.FluidHandler.BLOCK, tile.getBlockPos(), side.getDirection(tile.getDirection()));
        test.assertTrue(port != null, "Missing configured fluid port " + side);
        return port;
    }
}
