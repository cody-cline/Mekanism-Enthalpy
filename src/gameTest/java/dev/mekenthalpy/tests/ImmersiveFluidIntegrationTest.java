package dev.mekenthalpy.tests;

import dev.mekenthalpy.machine.OrganicInfuserBlocks;
import dev.mekenthalpy.machine.OrganicInfuserTile;
import mekanism.api.RelativeSide;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

@GameTestHolder("mekenthalpycreateqa")
@PrefixGameTestTemplate(false)
public final class ImmersiveFluidIntegrationTest {
    @GameTest(template = "phase2", batch = "immersiveFluidIntegration", timeoutTicks = 103)
    public static void hempGrowsWithoutFertilizerAndKeepsThePaidSample(GameTestHelper test) {
        var level = test.getLevel();
        var enabled = ModList.get().isLoaded("immersiveengineering");
        var recipe = id("cultivation/hemp");
        test.assertTrue(level.getRecipeManager().byKey(recipe).isPresent() == enabled, "Hemp processing must follow the mod condition");
        if (!enabled) {
            test.succeed();
            return;
        }
        var pos = origin(test, 294);
        level.setBlockAndUpdate(pos, OrganicInfuserBlocks.Variant.MACHINE.block().defaultBlockState());
        var tile = (OrganicInfuserTile) level.getBlockEntity(pos);
        var fluidSide = RelativeSide.BACK.getDirection(tile.getDirection());
        var water = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, fluidSide);
        test.assertTrue(water != null && water.fill(new FluidStack(Fluids.WATER, 250), FluidAction.EXECUTE) == 250
                        && port(test, tile, RelativeSide.LEFT).insertItem(0, stack("immersiveengineering:seed", 1), false).isEmpty(),
                "Existing sided automation must accept the actual hemp and water");
        tile.energy().setEnergy(300);
        test.runAfterDelay(14, () -> {
            var saved = tile.saveWithFullMetadata(level.registryAccess());
            String workKey = "mekenthalpy_organic_infusing_work";
            var work = saved.getCompound(workKey);
            var sample = work.getCompound("sample");
            test.assertTrue(work.getInt("ticks") == 10 && work.getString("recipe").equals(recipe.toString())
                            && work.getString("catalyst").isEmpty()
                            && sample.getInt("harvest") >= 1 && sample.getInt("harvest") <= 2
                            && sample.getInt("seed_return") >= 1 && sample.getInt("seed_return") <= 2
                            && tile.energy().getEnergy() == 0,
                    "Hemp must save its first paid sample and the expected unfertilized yields");
            var restored = (OrganicInfuserTile) BlockEntity.loadStatic(pos, tile.getBlockState(), saved, level.registryAccess());
            level.setBlockEntity(restored);
            test.assertTrue(restored.saveWithoutMetadata(level.registryAccess()).getCompound(workKey).equals(work),
                    "The trace must preserve the real optional hemp recipe and all its decisions");
            restored.energy().setEnergy(2_100);
            test.runAfterDelay(76, () -> {
                var output = port(test, restored, RelativeSide.FRONT);
                test.assertTrue(ItemStack.matches(output.getStackInSlot(0), stack("immersiveengineering:hemp_fiber", sample.getInt("harvest")))
                                && ItemStack.matches(output.getStackInSlot(1), stack("immersiveengineering:seed", sample.getInt("seed_return")))
                                && port(test, restored, RelativeSide.LEFT).getStackInSlot(0).isEmpty() && restored.liquid().isEmpty()
                                && port(test, restored, RelativeSide.RIGHT).getStackInSlot(0).isEmpty()
                                && restored.energy().getEnergy() == 0,
                        "The original hemp and seed IDs must settle exactly with the stored sample and no fertilizer");
                test.succeed();
            });
        });
    }

    private static ItemStack stack(String id, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElseThrow(), count);
    }

    private static IItemHandler port(GameTestHelper test, OrganicInfuserTile tile, RelativeSide side) {
        var handler = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, tile.getBlockPos(), side.getDirection(tile.getDirection()));
        test.assertTrue(handler != null, "The natural item port must exist on " + side);
        return handler;
    }

    private static BlockPos origin(GameTestHelper test, int height) {
        var reference = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(reference);
        return new BlockPos(chunk.getMinBlockX() + 4, reference.getY() + height, chunk.getMinBlockZ() + 4);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("mekenthalpy", "integration/immersiveengineering/" + path);
    }
}
