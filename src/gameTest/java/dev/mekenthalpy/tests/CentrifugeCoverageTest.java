package dev.mekenthalpy.tests;

import dev.mekenthalpy.fluid.EnthalpyFluids;
import dev.mekenthalpy.machine.SolidProcessorBlocks.Variant;
import dev.mekenthalpy.machine.SolidProcessorTile;
import dev.mekenthalpy.recipe.SolidProcessingRecipe;
import dev.mekenthalpy.recipe.SolidProcessingRecipe.Kind;
import dev.mekenthalpy.recipe.SolidProcessingRecipe.OutputCounts;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.RelativeSide;
import mekanism.common.registries.MekanismItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class CentrifugeCoverageTest {
    private static final String WORK = "mekenthalpy_solid_processing_work";
    private static final String SAMPLE = "item_sample";

    @GameTest(template = "phase2", batch = "centrifugeCatalogue", timeoutTicks = 135)
    public static void everyReleaseRouteUsesNativePortsAndPaysItsExactSample(GameTestHelper test) {
        var manager = test.getLevel().getRecipeManager();
        var catalogue = new ArrayList<RecipeHolder<SolidProcessingRecipe>>();
        catalogue.addAll(manager.getAllRecipesFor(Kind.CENTRIFUGING.type()).stream().filter(holder -> {
            String path = holder.id().getPath();
            return path.startsWith("centrifuging/catalog/") || List.of("harvest/centrifuge_honey",
                    "portable_fluids/centrifuge_experience").contains(path);
        }).toList());
        test.assertTrue(catalogue.size() == 41, "All 41 centrifuge counterparts must load");
        var origin = origin(test, 336);
        var tiles = new ArrayList<SolidProcessorTile>();
        for (int i = 0; i < catalogue.size(); i++) {
            var rule = catalogue.get(i).value();
            var tile = place(test, grid(origin, i), Variant.CENTRIFUGE);
            put(test, tile, 0, rule.input().getItems()[0].copyWithCount(rule.input().count()));
            tile.energy().setEnergy(10L * rule.energyPerTick());
            tiles.add(tile);
        }
        test.runAfterDelay(14, () -> {
            var outcomes = new ArrayList<OutputCounts>();
            for (int i = 0; i < catalogue.size(); i++) {
                var tile = tiles.get(i);
                var holder = catalogue.get(i);
                var rule = holder.value();
                var work = work(test, tile);
                var sample = work.getList("lines", Tag.TAG_COMPOUND).getCompound(0).getIntArray(SAMPLE);
                test.assertTrue(work.getString("recipe").equals(holder.id().toString()) && tile.progressTicks(0) == 10
                                && tile.energy().getEnergy() == 0 && experience(test, tile) == 0
                                && sample.length == (rule.itemYields().isPresent() ? 3 : 0),
                        "The exact rule, sample and paid ticks must be selected before completion for " + holder.id());
                var result = sample.length == 3 ? new OutputCounts(sample[0], sample[1], sample[2]) : rule.maximumOutput();
                test.assertTrue(result.fitsIn(rule.maximumOutput()), "The batch cannot reserve more than the maximum");
                outcomes.add(result);
                tile.energy().setEnergy((long) (rule.ticks() - 10) * rule.energyPerTick());
            }
            test.runAfterDelay(96, () -> {
                for (int i = 0; i < catalogue.size(); ++i) {
                    var holder = catalogue.get(i);
                    var tile = tiles.get(i);
                    var rule = holder.value();
                    var result = outcomes.get(i);
                    var right = items(test, tile, RelativeSide.RIGHT);
                    var primary = items(test, tile, RelativeSide.FRONT).extractItem(0, 64, false);
                    var secondary = rule.kind().hasSecondary() ? right.extractItem(0, 64, false) : ItemStack.EMPTY;
                    var shared = right.extractItem(right.getSlots() - 1, 64, false);
                    test.assertTrue(ItemStack.matches(primary, rule.primary().copyWithCount(result.primary()))
                                    && ItemStack.matches(secondary, rule.secondary().orElse(ItemStack.EMPTY).copyWithCount(result.secondary()))
                                    && ItemStack.matches(shared, rule.sharedProduct().copyWithCount(result.shared()))
                                    && tile.energy().getEnergy() == 0 && items(test, tile, RelativeSide.LEFT).getStackInSlot(0).isEmpty()
                                    && experience(test, tile) == rule.experienceHundredths(),
                            "All sampled solids, input and energy must settle once for " + holder.id());
                    var expectedFluid = rule.liquid().orElse(FluidStack.EMPTY);
                    var back = test.getLevel().getCapability(Capabilities.FluidHandler.BLOCK, tile.getBlockPos(),
                            RelativeSide.BACK.getDirection(tile.getDirection()));
                    test.assertTrue(back != null && FluidStack.matches(back.drain(expectedFluid.getAmount(), FluidAction.EXECUTE), expectedFluid)
                                    && tile.liquid().isEmpty(),
                            "The real output capability must settle the exact fluid for " + holder.id());
                }
                test.succeed();
            });
        });
    }

    @GameTest(template = "phase2", batch = "centrifugeSharedSample", timeoutTicks = 85)
    public static void sharedOutletNeverAllowsAnUnpaidRollAndReadbackRetainsBothPaidSamples(GameTestHelper test) {
        var tile = place(test, origin(test, 350), Variant.BASIC_CENTRIFUGING);
        put(test, tile, 0, new ItemStack(Items.BEETROOT));
        put(test, tile, 1, new ItemStack(Items.BEETROOT));
        tile.getInventorySlots(null).getLast().setStack(new ItemStack(Items.RED_SAND, 64));
        tile.energy().setEnergy(2_000);
        test.runAfterDelay(7, () -> {
            test.assertTrue(tile.energy().getEnergy() == 2_000 && work(test, tile).isEmpty(),
                    "The initially full shared slot must prevent a new sample before the first paid tick");
            tile.getInventorySlots(null).getLast().setStack(new ItemStack(Items.RED_SAND, 62));
            tile.energy().setEnergy(500);
            test.runAfterDelay(14, () -> {
                var before = work(test, tile);
                var lines = before.getList("lines", Tag.TAG_COMPOUND);
                int[] first = lines.getCompound(0).getIntArray(SAMPLE);
                int[] second = lines.getCompound(1).getIntArray(SAMPLE);
                test.assertTrue(tile.progressTicks(0) == 10 && tile.progressTicks(1) == 10 && first.length == 3 && second.length == 3,
                        "Both active lines must hold independently paid samples");
                tile.getInventorySlots(null).getLast().setStack(new ItemStack(Items.RED_SAND, 64));
                tile.energy().setEnergy(1_500);
                var level = test.getLevel();
                var restored = (SolidProcessorTile) BlockEntity.loadStatic(tile.getBlockPos(), tile.getBlockState(),
                        tile.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
                level.setBlockEntity(restored);
                test.runAfterDelay(6, () -> {
                    test.assertTrue(before.equals(work(test, restored)) && restored.energy().getEnergy() == 1_500
                                    && restored.liquid().isEmpty() && experience(test, restored) == 0,
                            "Both paid samples must wait through save/readback and a blocked outlet");
                    restored.getInventorySlots(null).getLast().setStack(new ItemStack(Items.RED_SAND, 62));
                    test.runAfterDelay(34, () -> {
                        var front = items(test, restored, RelativeSide.FRONT);
                        var right = items(test, restored, RelativeSide.RIGHT);
                        test.assertTrue(ItemStack.matches(front.extractItem(0, 64, false), new ItemStack(Items.GRAVEL, first[0]))
                                        && ItemStack.matches(front.extractItem(1, 64, false), new ItemStack(Items.GRAVEL, second[0]))
                                        && right.extractItem(0, 64, false).is(Items.FLINT) && right.extractItem(1, 64, false).is(Items.FLINT)
                                        && ItemStack.matches(right.extractItem(3, 64, false), new ItemStack(Items.RED_SAND, 64))
                                        && restored.liquid().getFluidAmount() == 200 && restored.energy().getEnergy() == 0
                                        && experience(test, restored) == 20,
                                "Reopening must commit exactly the two persistent batches with no duplicate fluid or XP");
                        test.succeed();
                    });
                });
            });
        });
    }

    @GameTest(template = "phase2", batch = "centrifugeSharedNativeTiers", timeoutTicks = 75)
    public static void allNativeInstallersMoveTheSharedOutletWithoutReSampling(GameTestHelper test) {
        var level = test.getLevel();
        var pos = origin(test, 364);
        var start = place(test, pos, Variant.CENTRIFUGE);
        put(test, start, 0, new ItemStack(Items.BEETROOT));
        start.getInventorySlots(null).getLast().setStack(new ItemStack(Items.RED_SAND, 2));
        start.energy().setEnergy(250);
        var tiers = List.of(Variant.BASIC_CENTRIFUGING, Variant.ADVANCED_CENTRIFUGING, Variant.ELITE_CENTRIFUGING, Variant.ULTIMATE_CENTRIFUGING);
        var installers = List.of(MekanismItems.BASIC_TIER_INSTALLER.asStack(), MekanismItems.ADVANCED_TIER_INSTALLER.asStack(),
                MekanismItems.ELITE_TIER_INSTALLER.asStack(), MekanismItems.ULTIMATE_TIER_INSTALLER.asStack());
        test.runAfterDelay(14, () -> {
            var paid = work(test, start);
            int[] sample = paid.getList("lines", Tag.TAG_COMPOUND).getCompound(0).getIntArray(SAMPLE);
            test.assertTrue(start.progressTicks(0) == 10 && sample.length == 3 && start.energy().getEnergy() == 0,
                    "Ten paid ticks must produce a persistent shared result");
            var player = InnovationEquipmentTest.player(test);
            var current = start;
            try {
                player.setPos(Vec3.atBottomCenterOf(pos.south()));
                var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false);
                for (int i = 0; i < installers.size(); i++) {
                    var installer = installers.get(i);
                    player.setItemInHand(InteractionHand.MAIN_HAND, installer);
                    test.assertTrue(installer.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction()
                                    && level.getBlockState(pos).is(tiers.get(i).block()),
                            "Every original Mekanism installer must create the correct centrifuge tier");
                    current = (SolidProcessorTile) level.getBlockEntity(pos);
                    var slots = current.getInventorySlots(null);
                    test.assertTrue(current.progressTicks(0) == 10 && slots.get(4).isEmpty()
                                    && ItemStack.matches(slots.getLast().getStack(), new ItemStack(Items.RED_SAND, 2))
                                    && work(test, current).getList("lines", Tag.TAG_COMPOUND).getCompound(0)
                                            .equals(paid.getList("lines", Tag.TAG_COMPOUND).getCompound(0)),
                            "The old end slot must migrate without moving its sand into a new material slot");
                }
            } finally {
                level.getServer().getPlayerList().remove(player);
            }
            var ultimate = current;
            ultimate.energy().setEnergy(750);
            test.runAfterDelay(45, () -> {
                test.assertTrue(ItemStack.matches(items(test, ultimate, RelativeSide.FRONT).extractItem(0, 64, false),
                                new ItemStack(Items.GRAVEL, sample[0]))
                                && ItemStack.matches(items(test, ultimate, RelativeSide.RIGHT).extractItem(9, 64, false),
                                new ItemStack(Items.RED_SAND, 2 + sample[2]))
                                && FluidStack.matches(ultimate.liquid().getFluid(), new FluidStack(EnthalpyFluids.HONEY.get(), 100))
                                && ultimate.energy().getEnergy() == 0 && experience(test, ultimate) == 10,
                        "The ultimate factory must pay only the remaining 750 J and settle the original sample");
                test.succeed();
            });
        });
    }

    private static CompoundTag work(GameTestHelper test, SolidProcessorTile tile) {
        return tile.saveWithoutMetadata(test.getLevel().registryAccess()).getCompound(WORK);
    }

    private static int experience(GameTestHelper test, SolidProcessorTile tile) {
        return tile.storedExperience() * 100 + tile.saveWithoutMetadata(test.getLevel().registryAccess())
                .getInt("mekenthalpy_device_experience_hundredths");
    }

    private static ItemStack item(String id, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElseThrow(), count);
    }

    private static SolidProcessorTile place(GameTestHelper test, BlockPos pos, Variant variant) {
        var level = test.getLevel();
        level.setBlockAndUpdate(pos, variant.block().defaultBlockState());
        return (SolidProcessorTile) level.getBlockEntity(pos);
    }

    private static void put(GameTestHelper test, SolidProcessorTile tile, int line, ItemStack stack) {
        test.assertTrue(items(test, tile, RelativeSide.LEFT).insertItem(line, stack.copy(), false).isEmpty(), "Native item input must accept " + stack);
    }

    private static IItemHandler items(GameTestHelper test, SolidProcessorTile tile, RelativeSide side) {
        var port = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, tile.getBlockPos(), side.getDirection(tile.getDirection()));
        test.assertTrue(port != null, "Missing configured Mekanism item port " + side);
        return port;
    }

    private static BlockPos grid(BlockPos base, int i) {
        return base.offset(2 * (i % 4), 2 * (i / 16), 2 * ((i / 4) % 4));
    }

    private static BlockPos origin(GameTestHelper test, int height) {
        var base = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(base);
        return new BlockPos(chunk.getMinBlockX() + 4, base.getY() + height, chunk.getMinBlockZ() + 4);
    }
}
