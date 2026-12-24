package dev.mekenthalpy.tests;

import dev.mekenthalpy.machine.InductionReclaimerBlocks.Variant;
import dev.mekenthalpy.machine.InductionReclaimerTile;
import dev.mekenthalpy.machine.SolidProcessorBlocks;
import dev.mekenthalpy.machine.SolidProcessorTile;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.RelativeSide;
import mekanism.common.recipe.MekanismRecipeType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.machine.TileEntityCrusher;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class MekanismMaterialIntegrationTest {
    @GameTest(template = "phase2", batch = "mekanismMaterialIntegration", timeoutTicks = 135)
    public static void nativeOreVariantsHaveSeparatePaidMillingAndInductionSamples(GameTestHelper test) {
        var cases = List.of(
                new Processing("fluorite", Variant.PULVERIZER, "fluorite_ore_milling",
                        "mekanism:fluorite_gem", 6, 7, "minecraft:gravel", null, 50),
                new Processing("osmium", Variant.PULVERIZER, "osmium_ore_milling",
                        "mekanism:dust_osmium", 2, 2, "mekanism:dust_copper", "minecraft:gravel", 20),
                new Processing("osmium", Variant.MACHINE, "osmium_ore_recovery",
                        "mekanism:ingot_osmium", 1, 1, "minecraft:copper_ingot", "mekenthalpy:rich_slag", 20));
        var level = test.getLevel();
        var machines = new ArrayList<InductionReclaimerTile>();
        var samples = new ArrayList<CompoundTag>();
        var origin = origin(test, 323);
        for (int i = 0; i < 2 * cases.size(); i++) {
            var data = cases.get(i / 2);
            var raw = stack("mekanism:" + (i % 2 == 0 ? "" : "deepslate_") + data.ore() + "_ore", 1);
            var pos = origin.offset(2 * (i % 3), 0, 2 * (i / 3));
            level.setBlockAndUpdate(pos, data.machine().block().defaultBlockState());
            var tile = (InductionReclaimerTile) level.getBlockEntity(pos);
            test.assertTrue(items(test, tile, RelativeSide.LEFT).insertItem(0, raw, false).isEmpty(),
                    "The normal side feed must accept both native host rocks for " + data.recipe());
            var nativeEnriching = MekanismRecipeType.ENRICHING.get().getInputCache().findFirstRecipe(level, raw);
            var expected = data.ore().equals("fluorite") ? stack("mekanism:fluorite_gem", 6) : stack("mekanism:dust_osmium", 2);
            test.assertTrue(nativeEnriching != null && ItemStack.matches(nativeEnriching.getOutput(raw), expected),
                    "The ordinary native enrichment rule must retain its original result");
            if (data.machine() == Variant.MACHINE) {
                var cooking = new SingleRecipeInput(raw);
                var recipe = level.getRecipeManager().getRecipeFor(RecipeType.SMELTING, cooking, level).orElseThrow().value();
                test.assertTrue(ItemStack.matches(recipe.assemble(cooking, level.registryAccess()), stack("mekanism:ingot_osmium", 1)),
                        "The furnace must retain its one-ingot native recipe");
            }
            tile.energy().setEnergy(800);
            machines.add(tile);
        }

        test.runAfterDelay(14, () -> {
            for (int i = 0; i < machines.size(); i++) {
                var tile = machines.get(i);
                var snapshot = tile.saveWithFullMetadata(level.registryAccess());
                var work = snapshot.getCompound("mekenthalpy_metal_reclaiming_work");
                var definition = cases.get(i / 2);
                var sampled = work.getCompound("mineral");
                test.assertTrue(work.getInt("ticks") == 10 && tile.energy().getEnergy() == 0
                                && work.getString("recipe").equals("mekenthalpy:integration/mekanism/" + definition.recipe())
                                && sampled.getInt("primary") >= definition.minimum() && sampled.getInt("primary") <= definition.maximum(),
                        "The correct recipe must preserve the ten paid ticks and a bounded ore sample");
                var loaded = (InductionReclaimerTile) BlockEntity.loadStatic(tile.getBlockPos(), tile.getBlockState(),
                        snapshot, level.registryAccess());
                level.setBlockEntity(loaded);
                test.assertTrue(loaded.saveWithoutMetadata(level.registryAccess()).getCompound("mekenthalpy_metal_reclaiming_work").equals(work),
                        "Saving and reloading must preserve every sampled quantity");
                loaded.energy().setEnergy(5_600);
                machines.set(i, loaded);
                samples.add(sampled);
            }
        });
        test.runAfterDelay(93, () -> {
            for (int i = 0; i < machines.size(); i++) {
                var tile = machines.get(i);
                var data = cases.get(i / 2);
                var sampled = samples.get(i);
                var right = items(test, tile, RelativeSide.RIGHT);
                var secondary = sampled.getBoolean("secondary") ? stack(data.secondary(), 1) : ItemStack.EMPTY;
                var tailings = sampled.getBoolean("tailings") ? stack(data.tailings(), 1) : ItemStack.EMPTY;
                var experience = tile.saveWithoutMetadata(level.registryAccess()).getInt("mekenthalpy_device_experience_hundredths");
                test.assertTrue(ItemStack.matches(items(test, tile, RelativeSide.FRONT).getStackInSlot(0),
                                    stack(data.product(), sampled.getInt("primary")))
                                && ItemStack.matches(right.getStackInSlot(0), secondary)
                                && ItemStack.matches(right.getStackInSlot(1), tailings)
                                && items(test, tile, RelativeSide.LEFT).getStackInSlot(0).isEmpty()
                                && tile.energy().getEnergy() == 0 && experience == data.experience(),
                        "The new ore route must settle only the persisted products, energy and experience");
            }
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "mekanismMaterialIntegration", timeoutTicks = 344)
    public static void nativeFluoriteDustCrystallizesThroughAnActualWaterPipe(GameTestHelper test) {
        var level = test.getLevel();
        var at = origin(test, 314);
        var source = FluidSource.place(level, at, Direction.EAST, new FluidStack(Fluids.WATER, 2_000));
        level.setBlockAndUpdate(at.east(2), SolidProcessorBlocks.Variant.CRYSTALLIZER.block().defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
        level.setBlockAndUpdate(at.south(3), MekanismBlocks.CRUSHER.get().defaultBlockState());
        var crystallizer = (SolidProcessorTile) level.getBlockEntity(at.east(2));
        var crusher = (TileEntityCrusher) level.getBlockEntity(at.south(3));
        level.setBlockAndUpdate(at.east(), MekanismBlocks.BASIC_MECHANICAL_PIPE.get().defaultBlockState());

        var gem = stack("mekanism:fluorite_gem", 1);
        var crushing = MekanismRecipeType.CRUSHING.get().getInputCache().findFirstRecipe(level, gem);
        test.assertTrue(crushing != null && ItemStack.matches(crushing.getOutput(gem), stack("mekanism:dust_fluorite", 1)),
                "The official native crusher recipe already handles the powder route");
        crusher.getInventorySlots(null).getFirst().setStack(gem);
        crusher.getEnergyContainer().setEnergy(crusher.getTicksRequired() * crusher.getEnergyContainer().getEnergyPerTick());
        crystallizer.energy().setEnergy(20_000);
        test.runAfterDelay(215, () -> {
            var output = crusher.getInventorySlots(null).get(1);
            test.assertTrue(ItemStack.matches(output.getStack(), stack("mekanism:dust_fluorite", 1))
                            && crusher.getEnergyContainer().getEnergy() == 0 && source.isEmpty()
                            && crystallizer.liquid().getFluidAmount() == 2_000,
                    "The source pipe and native crusher must deliver one full batch");
            test.assertTrue(items(test, crystallizer, RelativeSide.LEFT).insertItem(0, output.getStack().copy(), false).isEmpty(),
                    "The crystallizer must receive the native powder through its normal inlet");
            output.setEmpty();
        });
        test.runAfterDelay(324, () -> {
            test.assertTrue(ItemStack.matches(items(test, crystallizer, RelativeSide.FRONT).getStackInSlot(0),
                                stack("mekanism:fluorite_gem", 1))
                            && crystallizer.energy().getEnergy() == 0 && crystallizer.liquid().isEmpty()
                            && items(test, crystallizer, RelativeSide.LEFT).getStackInSlot(0).isEmpty(),
                    "One powder, exactly 2,000 mB and 20,000 J must return exactly one gem");
            test.succeed();
        });
    }

    private static IItemHandler items(GameTestHelper test, TileEntityMekanism tile, RelativeSide side) {
        var port = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, tile.getBlockPos(), side.getDirection(tile.getDirection()));
        test.assertTrue(port != null, "Missing native item port " + side);
        return port;
    }

    private static ItemStack stack(String id, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElseThrow(), count);
    }

    private static BlockPos origin(GameTestHelper test, int height) {
        var pos = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(pos);
        return new BlockPos(chunk.getMinBlockX() + 4, pos.getY() + height, chunk.getMinBlockZ() + 4);
    }

    private record Processing(String ore, Variant machine, String recipe, String product, int minimum, int maximum,
                              String secondary, String tailings, int experience) {
    }
}
