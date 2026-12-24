package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.machine.FluidTransposerBlocks;
import dev.mekenthalpy.machine.FluidTransposerTile;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.RelativeSide;
import mekanism.api.fluid.IExtendedFluidTank;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tile.transmitter.TileEntityMechanicalPipe;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class DyenamicsIntegrationTest {
    private static final String WORK = "mekenthalpy_fluid_transposing_lines";
    private static final List<String> COLOURS = List.of(
            "amber", "aquamarine", "bubblegum", "cherenkov", "conifer", "fluorescent",
            "honey", "icy_blue", "lavender", "maroon", "mint", "navy", "peach",
            "persimmon", "rose", "spring_green", "ultramarine", "wine");

    @GameTest(template = "phase2", batch = "dyenamicsIntegration", timeoutTicks = 127)
    public static void bothRealFactoryBanksKeepAllEighteenColoursAndMeasureEachWaterDose(GameTestHelper test) {
        var level = test.getLevel();
        var manager = level.getRecipeManager();
        boolean installed = ModList.get().isLoaded("dyenamics");
        for (String colour : COLOURS) {
            test.assertTrue(manager.byKey(recipe(colour)).isPresent() == installed,
                    "Every actual colour must follow the optional loading condition for " + colour);
        }
        test.assertTrue(manager.byKey(ResourceLocation.fromNamespaceAndPath("mekenthalpy",
                "fluid_transposing/bottling/cyan_concrete")).isPresent(), "The original vanilla palette stays available");
        if (!installed) {
            test.succeed();
            return;
        }
        var ref = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(ref);
        var start = new BlockPos(chunk.getMinBlockX() + 3, ref.getY() + 294, chunk.getMinBlockZ() + 3);
        var sources = new ArrayList<IExtendedFluidTank>();
        var machines = new ArrayList<FluidTransposerTile>();
        for (int bank = 0; bank < 2; bank++) {
            var at = start.south(4 * bank);
            sources.add(FluidSource.place(level, at, Direction.EAST, new FluidStack(Fluids.WATER, 9_000)));
            level.setBlockAndUpdate(at.east(2), FluidTransposerBlocks.Variant.ULTIMATE.block().defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
            var tile = (FluidTransposerTile) level.getBlockEntity(at.east(2));
            var inlet = items(test, tile, RelativeSide.LEFT);
            for (int line = 0; line < 9; line++) {
                var powder = concrete(COLOURS.get(bank * 9 + line), true);
                test.assertTrue(inlet.insertItem(line, powder, false).isEmpty(),
                        "The native factory inlet must accept every original powder");
            }
            machines.add(tile);
            level.setBlockAndUpdate(at.east(), MekanismBlocks.BASIC_MECHANICAL_PIPE.get().defaultBlockState());
        }

        test.runAfterDelay(55, () -> {
            for (int bank = 0; bank < machines.size(); bank++) {
                var tile = machines.get(bank);
                test.assertTrue(sources.get(bank).isEmpty(), "The real source tank must distribute all 9,000 mB");
                for (int line = 0; line < 9; line++) {
                    test.assertTrue(tile.inputTank(line).getFluidAmount() == 1_000 && tile.progressTicks(line) == 0,
                            "Every seeded line must receive one measured dose, still unpaid");
                }
                tile.energy().setEnergy(4_500);
            }
        });
        test.runAfterDelay(70, () -> {
            for (int bank = 0; bank < machines.size(); bank++) {
                var tile = machines.get(bank);
                var saved = tile.saveWithFullMetadata(level.registryAccess());
                var work = saved.getList(WORK, Tag.TAG_COMPOUND);
                for (int line = 0; line < 9; line++) {
                    var paid = work.getCompound(line);
                    test.assertTrue(paid.getInt("ticks") == 10 && tile.energy().getEnergy() == 0
                                    && paid.getString("recipe").equals(recipe(COLOURS.get(bank * 9 + line)).toString()),
                            "Every line must save the correct colour and exactly ten paid ticks");
                }
                var replacement = (FluidTransposerTile) BlockEntity.loadStatic(tile.getBlockPos(), tile.getBlockState(),
                        saved, level.registryAccess());
                level.setBlockEntity(replacement);
                test.assertTrue(replacement.saveWithoutMetadata(level.registryAccess()).getList(WORK, Tag.TAG_COMPOUND).equals(work),
                        "The factory save must keep all separate recipe signatures and progress");
                replacement.energy().setEnergy(13_500);
                machines.set(bank, replacement);
            }
        });
        test.runAfterDelay(109, () -> {
            for (int bank = 0; bank < machines.size(); bank++) {
                var tile = machines.get(bank);
                var inlet = items(test, tile, RelativeSide.LEFT);
                var output = items(test, tile, RelativeSide.FRONT);
                for (int line = 0; line < 9; line++) {
                    var colour = COLOURS.get(bank * 9 + line);
                    test.assertTrue(ItemStack.matches(output.getStackInSlot(line), concrete(colour, false))
                                    && inlet.getStackInSlot(line).isEmpty()
                                    && tile.inputTank(line).isEmpty() && tile.outputTank(line).isEmpty(),
                            "One powder and one dose must become exactly one concrete of the same colour");
                }
                var pipe = (TileEntityMechanicalPipe) level.getBlockEntity(start.south(4 * bank).east());
                test.assertTrue(tile.energy().getEnergy() == 0 && pipe.getTransmitter().getBufferWithFallback().isEmpty()
                                && tile.saveWithoutMetadata(level.registryAccess()).getInt("mekenthalpy_device_experience_hundredths") == 90,
                        "The completed bank must leave zero energy and liquid, with the exact 0.90 XP remainder");
            }
            LogUtils.getLogger().info("MKE_DYE_QA: all eighteen real powders hydrated by mechanical pipes with zero residue");
            test.succeed();
        });
    }

    private static ItemStack concrete(String colour, boolean powder) {
        var id = ResourceLocation.fromNamespaceAndPath("dyenamics", colour + "_concrete" + (powder ? "_powder" : ""));
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(id).orElseThrow());
    }

    private static ResourceLocation recipe(String colour) {
        return ResourceLocation.fromNamespaceAndPath("mekenthalpy", "integration/dyenamics/" + colour + "_concrete");
    }

    private static IItemHandler items(GameTestHelper test, FluidTransposerTile tile, RelativeSide side) {
        var handler = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK,
                tile.getBlockPos(), side.getDirection(tile.getDirection()));
        test.assertTrue(handler != null, "The expected native item capability must exist on " + side);
        return handler;
    }
}
