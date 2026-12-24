package dev.mekenthalpy.tests;

import dev.mekenthalpy.machine.SolidProcessorBlocks;
import dev.mekenthalpy.machine.SolidProcessorTile;
import dev.mekenthalpy.recipe.SolidProcessingRecipe;
import dev.mekenthalpy.recipe.SolidProcessingRecipe.Kind;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.RelativeSide;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.machine.TileEntityCrusher;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
public final class ColdCoverageTest {
    @GameTest(template = "phase2", batch = "crystallizingCatalogue", timeoutTicks = 480)
    public static void eightCrystalRoutesConsumeSeedsAndWaterAndSulfurReturnsToMekDust(GameTestHelper test) {
        var cases = List.of(
                new Crystal("amethyst", Items.AMETHYST_CLUSTER, 2_000, 20_000),
                new Crystal("apatite", item("mekenthalpy:apatite"), 500, 5_000),
                new Crystal("cinnabar", item("mekenthalpy:cinnabar"), 500, 12_500),
                new Crystal("diamond", Items.DIAMOND, 2_000, 20_000),
                new Crystal("emerald", Items.EMERALD, 2_000, 20_000),
                new Crystal("lapis", Items.LAPIS_LAZULI, 2_000, 20_000),
                new Crystal("quartz", Items.QUARTZ, 2_000, 20_000),
                new Crystal("sulfur", item("mekenthalpy:sulfur_crystal"), 500, 5_000));
        var level = test.getLevel();
        var pos = origin(test, 346);
        var tiles = new ArrayList<SolidProcessorTile>();
        for (int i = 0; i < cases.size(); i++) {
            var plan = cases.get(i);
            var at = grid(pos, i);
            level.setBlockAndUpdate(at, SolidProcessorBlocks.Variant.CRYSTALLIZER.block().defaultBlockState());
            var tile = (SolidProcessorTile) level.getBlockEntity(at);
            var rule = (SolidProcessingRecipe) level.getRecipeManager().byKey(id("crystallizing/catalog/" + plan.name())).orElseThrow().value();
            test.assertTrue(rule.kind() == Kind.CRYSTALLIZING && rule.fluidInput().orElseThrow().amount() == plan.amount()
                            && (long) rule.ticks() * rule.energyPerTick() == plan.energy() && rule.primary().is(plan.item()),
                    "The actual catalogue must retain the original water and energy for " + plan.name());
            var seed = rule.input().getItems()[0].copy();
            test.assertTrue(items(test, tile, RelativeSide.LEFT).insertItem(0, seed, false).isEmpty()
                            && fluids(test, tile, RelativeSide.BACK).fill(new FluidStack(Fluids.WATER, plan.amount()), FluidAction.EXECUTE)
                                    == plan.amount(),
                    "All eight seeds and water doses must enter through normal MEK ports");
            tile.energy().setEnergy(plan.energy());
            tiles.add(tile);
        }
        test.runAfterDelay(256, () -> {
            ItemStack sulfur = ItemStack.EMPTY;
            for (int i = 0; i < cases.size(); i++) {
                var plan = cases.get(i);
                var tile = tiles.get(i);
                var product = items(test, tile, RelativeSide.FRONT).extractItem(0, 64, false);
                test.assertTrue(ItemStack.matches(product, new ItemStack(plan.item())) && tile.liquid().isEmpty()
                                && tile.energy().getEnergy() == 0 && items(test, tile, RelativeSide.LEFT).getStackInSlot(0).isEmpty(),
                        "Water, power and one seed must match the exact crystallized output for " + plan.name());
                if (plan.name().equals("sulfur")) {
                    sulfur = product;
                }
            }
            var crusherPos = pos.south(7);
            level.setBlockAndUpdate(crusherPos, MekanismBlocks.CRUSHER.get().defaultBlockState());
            var crusher = (TileEntityCrusher) level.getBlockEntity(crusherPos);
            crusher.getInventorySlots(null).getFirst().setStack(sulfur);
            crusher.getEnergyContainer().setEnergy(crusher.getTicksRequired() * crusher.getEnergyContainer().getEnergyPerTick());
            test.runAfterDelay(crusher.getTicksRequired() + 7, () -> {
                test.assertTrue(crusher.getInventorySlots(null).getFirst().isEmpty()
                                && ItemStack.matches(crusher.getInventorySlots(null).get(1).getStack(), new ItemStack(item("mekanism:dust_sulfur")))
                                && crusher.getEnergyContainer().getEnergy() == 0,
                        "One crystallized sulfur must return exactly one native Mekanism dust");
                test.succeed();
            });
        });
    }

    private static Item item(String name) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(name)).orElseThrow();
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("mekenthalpy", path);
    }

    private static BlockPos grid(BlockPos start, int i) {
        return start.offset(2 * (i % 4), 0, 2 * (i / 4));
    }

    private static BlockPos origin(GameTestHelper test, int height) {
        var base = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(base);
        return new BlockPos(chunk.getMinBlockX() + 4, base.getY() + height, chunk.getMinBlockZ() + 5);
    }

    private static IItemHandler items(GameTestHelper test, TileEntityMekanism tile, RelativeSide side) {
        var cap = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, tile.getBlockPos(), side.getDirection(tile.getDirection()));
        test.assertTrue(cap != null, "Expected native item port " + side);
        return cap;
    }

    private static IFluidHandler fluids(GameTestHelper test, TileEntityMekanism tile, RelativeSide side) {
        var cap = test.getLevel().getCapability(Capabilities.FluidHandler.BLOCK, tile.getBlockPos(), side.getDirection(tile.getDirection()));
        test.assertTrue(cap != null, "Expected native fluid port " + side);
        return cap;
    }

    private record Crystal(String name, Item item, int amount, int energy) {
    }
}
