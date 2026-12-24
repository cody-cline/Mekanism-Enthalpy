package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.fluid.EnthalpyFluids;
import dev.mekenthalpy.fluid.PotionFluid;
import dev.mekenthalpy.machine.FluidTransposerBlocks;
import dev.mekenthalpy.machine.FluidTransposerTile;
import dev.mekenthalpy.machine.OrganicInfuserBlocks;
import dev.mekenthalpy.machine.OrganicInfuserTile;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.RelativeSide;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

@GameTestHolder("mekenthalpycreateqa")
@PrefixGameTestTemplate(false)
public final class CreateFluidIntegrationTest {
    @GameTest(template = "phase2", batch = "createFluidIntegration", timeoutTicks = 71)
    public static void eightInfusionsAndChocolateCoolingConsumeOnlyTheirNamedDoses(GameTestHelper test) {
        var recipeManager = test.getLevel().getRecipeManager();
        var names = List.of("blaze_cake", "builders_tea", "chocolate_glazed_berries", "glowstone",
                "gunpowder", "honeyed_apple", "redstone", "sweet_roll");
        boolean enabled = ModList.get().isLoaded("create");
        for (var name : names) {
            test.assertTrue(recipeManager.byKey(recipe("bottling/" + name)).isPresent() == enabled,
                    "The infusion condition must follow actual Create availability");
        }
        if (!enabled) {
            test.succeed();
            return;
        }
        var cases = List.of(
                new Dose("create:blaze_cake_base", new FluidStack(Fluids.LAVA, 250), "create:blaze_cake"),
                new Dose("minecraft:glass_bottle", fluid("create:tea", 250), "create:builders_tea"),
                new Dose("minecraft:sweet_berries", fluid("create:chocolate", 250), "create:chocolate_glazed_berries"),
                new Dose("create:cinder_flour", PotionFluid.dose(new PotionContents(Potions.NIGHT_VISION), 25), "minecraft:glowstone_dust"),
                new Dose("create:cinder_flour", PotionFluid.dose(new PotionContents(Potions.HARMING), 25), "minecraft:gunpowder"),
                new Dose("minecraft:apple", new FluidStack(EnthalpyFluids.HONEY.get(), 250), "create:honeyed_apple"),
                new Dose("create:cinder_flour", PotionFluid.dose(new PotionContents(Potions.STRENGTH), 25), "minecraft:redstone"),
                new Dose("minecraft:bread", fluid("minecraft:milk", 250), "create:sweet_roll"));
        var origin = origin(test, 275);
        var machines = new ArrayList<FluidTransposerTile>();
        var level = test.getLevel();
        for (int i = 0; i < cases.size(); i++) {
            var plan = cases.get(i);
            var tile = placeTransposer(test, origin.offset(2 * (i % 4), 0, 2 * (i / 4)));
            test.assertTrue(items(test, tile, RelativeSide.LEFT).insertItem(0, stack(plan.input()), false).isEmpty()
                            && liquid(test, tile).fill(plan.liquid(), FluidAction.EXECUTE) == plan.liquid().getAmount(),
                    "Native sides must accept the original recipe's real ingredients and exact dose");
            tile.energy().setEnergy(2_000);
            machines.add(tile);
        }
        var wrong = placeTransposer(test, origin.south(4));
        var wrongPotion = PotionFluid.dose(new PotionContents(Potions.STRONG_STRENGTH), 25);
        test.assertTrue(items(test, wrong, RelativeSide.LEFT).insertItem(0, stack("create:cinder_flour"), false).isEmpty()
                        && liquid(test, wrong).fill(wrongPotion, FluidAction.EXECUTE) == 25,
                "The fluid interface may store a potion that has no applicable cinder recipe");
        wrong.energy().setEnergy(2_000);

        test.runAfterDelay(47, () -> {
            for (int i = 0; i < cases.size(); i++) {
                var tile = machines.get(i);
                var plan = cases.get(i);
                test.assertTrue(ItemStack.matches(items(test, tile, RelativeSide.FRONT).getStackInSlot(0), stack(plan.output()))
                                && items(test, tile, RelativeSide.LEFT).getStackInSlot(0).isEmpty()
                                && tile.inputTank(0).isEmpty() && tile.energy().getEnergy() == 0,
                        "Every transfer must consume the exact original input, dose, and energy for the real output");
            }
            test.assertTrue(items(test, wrong, RelativeSide.FRONT).getStackInSlot(0).isEmpty() && wrong.energy().getEnergy() == 2_000
                            && wrong.progressTicks(0) == 0 && FluidStack.matches(wrong.inputTank(0).getFluid(), wrongPotion),
                    "A different potion component cannot be substituted for the matching cinder recipe");
            LogUtils.getLogger().info("MKE_CREATE_FLUID_QA: eight actual infusions completed");
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "createFluidIntegration", timeoutTicks = 105)
    public static void treeFertilizerKeepsItsPaidConsumptionChoice(GameTestHelper test) {
        var level = test.getLevel();
        boolean enabled = ModList.get().isLoaded("create");
        var catalystId = recipe("cultivation/tree_fertilizer");
        test.assertTrue(level.getRecipeManager().byKey(catalystId).isPresent() == enabled,
                "The real fertilizer catalyst must follow the Create visibility condition");
        if (!enabled) {
            test.succeed();
            return;
        }
        var pos = origin(test, 280);
        level.setBlockAndUpdate(pos, OrganicInfuserBlocks.Variant.MACHINE.block().defaultBlockState());
        var tile = (OrganicInfuserTile) level.getBlockEntity(pos);
        test.assertTrue(items(test, tile, RelativeSide.LEFT).insertItem(0, new ItemStack(Items.WHEAT_SEEDS), false).isEmpty()
                        && items(test, tile, RelativeSide.RIGHT).insertItem(0, stack("create:tree_fertilizer"), false).isEmpty()
                        && liquid(test, tile).fill(new FluidStack(Fluids.WATER, 250), FluidAction.EXECUTE) == 250,
                "The normal ports must accept one Create tree fertilizer and one seed");
        tile.energy().setEnergy(180);
        test.runAfterDelay(14, () -> {
            var saved = tile.saveWithFullMetadata(level.registryAccess());
            var work = saved.getCompound("mekenthalpy_organic_infusing_work");
            var sample = work.getCompound("sample");
            test.assertTrue(work.getInt("ticks") == 10 && work.getString("catalyst").startsWith(catalystId.toString())
                            && sample.getInt("harvest") == 2 && tile.energy().getEnergy() == 0,
                    "The registered fertilizer must double the crop and charge exactly eighteen joules per tick");
            var restored = (OrganicInfuserTile) BlockEntity.loadStatic(pos, tile.getBlockState(), saved, level.registryAccess());
            level.setBlockEntity(restored);
            test.assertTrue(restored.saveWithoutMetadata(level.registryAccess()).getCompound("mekenthalpy_organic_infusing_work").equals(work),
                    "The actual fertilizer consumption decision must survive loading");
            restored.energy().setEnergy(1_260);
            test.runAfterDelay(76, () -> {
                test.assertTrue(ItemStack.matches(items(test, restored, RelativeSide.FRONT).getStackInSlot(0), new ItemStack(Items.WHEAT, 2))
                                && items(test, restored, RelativeSide.LEFT).getStackInSlot(0).isEmpty()
                                && items(test, restored, RelativeSide.RIGHT).getStackInSlot(0).getCount()
                                    == (sample.getBoolean("consume_nutrient") ? 0 : 1)
                                && restored.liquid().isEmpty() && restored.energy().getEnergy() == 0,
                        "The preserved crop must consume the exact energy, liquid and saved fertilizer quantity");
                test.succeed();
            });
        });
    }

    private static FluidTransposerTile placeTransposer(GameTestHelper test, BlockPos pos) {
        test.getLevel().setBlockAndUpdate(pos, FluidTransposerBlocks.Variant.MACHINE.block().defaultBlockState());
        return (FluidTransposerTile) test.getLevel().getBlockEntity(pos);
    }

    private static IFluidHandler liquid(GameTestHelper test, TileEntityMekanism tile) {
        var cap = test.getLevel().getCapability(Capabilities.FluidHandler.BLOCK, tile.getBlockPos(),
                RelativeSide.BACK.getDirection(tile.getDirection()));
        test.assertTrue(cap != null, "Expected a real fluid feed on the back");
        return cap;
    }

    private static IItemHandler items(GameTestHelper test, TileEntityMekanism tile, RelativeSide side) {
        var cap = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, tile.getBlockPos(), side.getDirection(tile.getDirection()));
        test.assertTrue(cap != null, "Expected a real item port on " + side);
        return cap;
    }

    private static FluidStack fluid(String id, int dose) {
        return new FluidStack(BuiltInRegistries.FLUID.getOptional(ResourceLocation.parse(id)).orElseThrow(), dose);
    }

    private static ItemStack stack(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElseThrow());
    }

    private static ResourceLocation recipe(String name) {
        return ResourceLocation.fromNamespaceAndPath("mekenthalpy", "integration/create/" + name);
    }

    private static BlockPos origin(GameTestHelper test, int height) {
        var ref = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(ref);
        return new BlockPos(chunk.getMinBlockX() + 4, ref.getY() + height, chunk.getMinBlockZ() + 4);
    }

    private record Dose(String input, FluidStack liquid, String output) {
    }
}
