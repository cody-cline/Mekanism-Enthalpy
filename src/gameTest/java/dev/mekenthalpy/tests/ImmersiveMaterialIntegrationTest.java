package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.machine.InductionReclaimerBlocks;
import dev.mekenthalpy.machine.InductionReclaimerTile;
import dev.mekenthalpy.machine.SolidProcessorBlocks;
import dev.mekenthalpy.machine.SolidProcessorTile;
import dev.mekenthalpy.recipe.SolidProcessingRecipe;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.RelativeSide;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tile.TileEntityFluidTank;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

@GameTestHolder("mekenthalpycreateqa")
@PrefixGameTestTemplate(false)
public final class ImmersiveMaterialIntegrationTest {
    private static final String WORK = "mekenthalpy_metal_reclaiming_work";
    private static final String IE = "immersiveengineering:";
    private static final String MEK = "mekanism:";

    @GameTest(template = "phase2", batch = "immersiveMaterialIntegration", timeoutTicks = 145)
    public static void optionalPlatesAreDisjointAndHempOilLeavesThroughTheActualPipe(GameTestHelper test) {
        var level = test.getLevel();
        var recipes = level.getRecipeManager();
        boolean enabled = ModList.get().isLoaded("immersiveengineering");
        var nativeRecipes = recipes.getAllRecipesFor(SolidProcessingRecipe.Kind.PRESSING.type());
        var oldSteel = (SolidProcessingRecipe) recipes.byKey(ResourceLocation.parse(
                "mekenthalpy:integration/alloys/steel/press/ingot_to_plate")).orElseThrow().value();
        var nativeStock = stack(MEK + "ingot_steel", 1);
        test.assertTrue(oldSteel.resumeOnly()
                        && nativeRecipes.stream().map(entry -> entry.value()).filter(recipe -> !recipe.resumeOnly()
                            && recipe.input().test(nativeStock) && recipe.mold().isEmpty())
                            .count() == 1,
                "Legacy steel must be resumable and native steel must still have a unique new route");
        var oldLead = (SolidProcessingRecipe) recipes.byKey(ResourceLocation.parse(
                "mekenthalpy:pressing/foundation_parts/lead_plate")).orElseThrow().value();
        test.assertTrue(oldLead.resumeOnly() == enabled, "Prefer the real IE lead plate for new jobs when it exists");
        for (var metal : List.of("aluminum", "lead", "steel", "uranium")) {
            test.assertTrue(recipes.byKey(id("press/plate/" + metal)).isPresent() == enabled,
                    "Each provider plate must follow the optional mod condition");
        }
        test.assertTrue(recipes.byKey(id("press/plantoil")).isPresent() == enabled, "The optional hemp press must follow the actual mod");
        if (!enabled) {
            test.succeed();
            return;
        }

        var origin = origin(test, 302);
        var plates = new ArrayList<SolidProcessorTile>();
        var metals = List.of("aluminum", "lead", "steel", "uranium");
        for (int i = 0; i < metals.size(); i++) {
            var name = metals.get(i);
            var tile = solid(test, origin.east(2 * i), SolidProcessorBlocks.Variant.PRESS);
            var provider = stack(IE + "ingot_" + name, 1);
            test.assertTrue(nativeRecipes.stream().map(entry -> entry.value()).filter(recipe -> !recipe.resumeOnly()
                                && recipe.input().test(provider) && recipe.mold().isEmpty()).count() == 1,
                    "The provider ingot must have one active plate recipe");
            put(test, tile, RelativeSide.LEFT, provider);
            tile.energy().setEnergy(6_000);
            plates.add(tile);
        }
        var paint = solid(test, origin.south(2), SolidProcessorBlocks.Variant.PRESS);
        put(test, paint, RelativeSide.LEFT, stack(IE + "seed", 1));
        paint.energy().setEnergy(800);
        var back = RelativeSide.BACK.getDirection(paint.getDirection());
        var tankPos = paint.getBlockPos().relative(back, 2);
        level.setBlockAndUpdate(tankPos, MekanismBlocks.BASIC_FLUID_TANK.get().defaultBlockState());
        level.setBlockAndUpdate(paint.getBlockPos().relative(back), MekanismBlocks.BASIC_MECHANICAL_PIPE.get().defaultBlockState());
        paint.getConfig().getConfig(TransmissionType.FLUID).setEjecting(true);
        var tank = (TileEntityFluidTank) level.getBlockEntity(tankPos);
        test.runAfterDelay(125, () -> {
            for (int i = 0; i < plates.size(); i++) {
                var tile = plates.get(i);
                test.assertTrue(ItemStack.matches(port(test, tile, RelativeSide.FRONT).getStackInSlot(0), stack(IE + "plate_" + metals.get(i), 1))
                                && tile.energy().getEnergy() == 0,
                        "Each real press must commit one provider plate without a mold");
            }
            var oil = BuiltInRegistries.FLUID.getOptional(ResourceLocation.parse(IE + "plantoil")).orElseThrow();
            test.assertTrue(tank.fluidTank.getFluid().is(oil) && tank.fluidTank.getFluidAmount() == 120
                            && paint.liquid().isEmpty() && paint.energy().getEnergy() == 0
                            && port(test, paint, RelativeSide.LEFT).getStackInSlot(0).isEmpty(),
                    "One consumed hemp seed must deliver exactly 120 mB of the original oil through a mechanical pipe");
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "immersiveMaterialIntegration", timeoutTicks = 110)
    public static void bothOreFamiliesSaveAndReconcileNativeProductsAndByproducts(GameTestHelper test) {
        var level = test.getLevel();
        var definitions = level.getRecipeManager();
        boolean enabled = ModList.get().isLoaded("immersiveengineering");
        for (String metal : List.of("aluminum", "uranium")) {
            for (String path : List.of("milling/" + metal + "_ingot", "milling/" + metal + "_ore",
                    "smelter/" + metal + "_ore", "smelter/" + metal + "_raw", "smelter/" + metal + "_dust")) {
                test.assertTrue(definitions.byKey(id(path)).isPresent() == enabled, "Every optional material recipe must honor the provider");
            }
        }
        if (!enabled) {
            test.succeed();
            return;
        }
        var origin = origin(test, 310);
        var cases = new ArrayList<Ore>();
        for (var family : List.of(new Family("aluminum", "tin"), new Family("uranium", "lead"))) {
            String metal = family.metal();
            cases.add(new Ore("milling/" + metal + "_ingot", IE + "ingot_" + metal, IE + "dust_" + metal,
                    1, 1, null, null, 40, 60, 0, true, false));
            cases.add(new Ore("smelter/" + metal + "_dust", IE + "dust_" + metal, IE + "ingot_" + metal,
                    1, 1, null, null, 40, 60, 0, false, false));
            cases.add(new Ore("smelter/" + metal + "_raw", IE + "raw_" + metal, IE + "ingot_" + metal,
                    1, 2, null, null, 80, 80, 10, false, true));
            for (String prefix : List.of("", "deepslate_")) {
                String ore = IE + prefix + "ore_" + metal;
                boolean nativeLead = family.companion().equals("lead");
                String route = metal + (nativeLead ? "_ore_ie" : "_ore");
                String provider = nativeLead ? IE : MEK;
                cases.add(new Ore("milling/" + route, ore, IE + "dust_" + metal,
                        2, 2, provider + "dust_" + family.companion(), "minecraft:gravel", 80, 80, 20, true, true));
                cases.add(new Ore("smelter/" + route, ore, IE + "ingot_" + metal,
                        1, 1, provider + "ingot_" + family.companion(), "mekenthalpy:rich_slag", 80, 80, 20, false, true));
            }
        }
        var tiles = new ArrayList<InductionReclaimerTile>();
        var samples = new ArrayList<CompoundTag>();
        for (int i = 0; i < cases.size(); i++) {
            var plan = cases.get(i);
            var at = origin.offset(2 * (i % 4), 0, 2 * (i / 4));
            level.setBlockAndUpdate(at, (plan.milling() ? InductionReclaimerBlocks.Variant.PULVERIZER
                    : InductionReclaimerBlocks.Variant.MACHINE).block().defaultBlockState());
            var tile = (InductionReclaimerTile) level.getBlockEntity(at);
            put(test, tile, RelativeSide.LEFT, stack(plan.input(), 1));
            tile.energy().setEnergy(10L * plan.rate());
            tiles.add(tile);
        }
        test.runAfterDelay(14, () -> {
            for (int i = 0; i < cases.size(); i++) {
                var plan = cases.get(i);
                var tile = tiles.get(i);
                var saved = tile.saveWithFullMetadata(level.registryAccess());
                var work = saved.getCompound("mekenthalpy_metal_reclaiming_work");
                var sample = work.getCompound("mineral");
                int main = plan.sampled() ? sample.getInt("primary") : plan.minimum();
                test.assertTrue(work.getInt("ticks") == 10 && tile.energy().getEnergy() == 0
                                && work.getString("recipe").equals(id(plan.path()).toString())
                                && main >= plan.minimum() && main <= plan.maximum(),
                        "Both rock variants must save the correct bounded sample after ten paid ticks");
                var restored = (InductionReclaimerTile) BlockEntity.loadStatic(tile.getBlockPos(), tile.getBlockState(),
                        saved, level.registryAccess());
                level.setBlockEntity(restored);
                test.assertTrue(restored.saveWithoutMetadata(level.registryAccess()).getCompound("mekenthalpy_metal_reclaiming_work")
                                .equals(work), "Readback must preserve all original mineral decisions");
                restored.energy().setEnergy((plan.ticks() - 10L) * plan.rate());
                tiles.set(i, restored);
                samples.add(sample);
            }
        });
        test.runAfterDelay(92, () -> {
            for (int i = 0; i < cases.size(); i++) {
                var plan = cases.get(i);
                var tile = tiles.get(i);
                var sample = samples.get(i);
                var waste = port(test, tile, RelativeSide.RIGHT);
                int main = plan.sampled() ? sample.getInt("primary") : plan.minimum();
                test.assertTrue(ItemStack.matches(port(test, tile, RelativeSide.FRONT).getStackInSlot(0), stack(plan.output(), main))
                                && ItemStack.matches(waste.getStackInSlot(0), stack(plan.secondary(), sample.getBoolean("secondary") ? 1 : 0))
                                && ItemStack.matches(waste.getStackInSlot(1), stack(plan.tailings(), sample.getBoolean("tailings") ? 1 : 0))
                                && port(test, tile, RelativeSide.LEFT).getStackInSlot(0).isEmpty() && tile.energy().getEnergy() == 0
                                && tile.saveWithoutMetadata(level.registryAccess()).getInt("mekenthalpy_device_experience_hundredths") == plan.experience(),
                        "The exact saved stock, co-products, cost and experience must settle for " + plan.path());
            }
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "immersiveMaterialIntegration", timeoutTicks = 63)
    public static void bothCreateMetalsAreUsableWithoutConvertingTheProviderIdentity(GameTestHelper test) {
        var level = test.getLevel();
        var manager = level.getRecipeManager();
        var enabled = ModList.get().isLoaded("create") && ModList.get().isLoaded("immersiveengineering");
        var origin = origin(test, 317);
        var centrifuges = new ArrayList<SolidProcessorTile>();
        var smelters = new ArrayList<InductionReclaimerTile>();
        var metals = List.of("aluminum", "uranium");
        for (int i = 0; i < metals.size(); i++) {
            String metal = metals.get(i);
            test.assertTrue(manager.byKey(id("create/centrifuge/" + metal)).isPresent() == enabled
                            && manager.byKey(id("create/smelter/" + metal)).isPresent() == enabled,
                    "Both providers must be present before either cross route can load");
            if (!enabled) {
                continue;
            }
            var at = origin.east(3 * i);
            var centrifuge = solid(test, at, SolidProcessorBlocks.Variant.CENTRIFUGE);
            level.setBlockAndUpdate(at.south(2), InductionReclaimerBlocks.Variant.MACHINE.block().defaultBlockState());
            var smelter = (InductionReclaimerTile) level.getBlockEntity(at.south(2));
            put(test, centrifuge, RelativeSide.LEFT, stack("create:crushed_raw_" + metal, 1));
            put(test, smelter, RelativeSide.LEFT, stack("create:crushed_raw_" + metal, 1));
            centrifuge.energy().setEnergy(1_600);
            smelter.energy().setEnergy(2_400);
            centrifuges.add(centrifuge);
            smelters.add(smelter);
        }
        if (!enabled) {
            test.succeed();
            return;
        }
        test.runAfterDelay(47, () -> {
            for (int i = 0; i < metals.size(); i++) {
                var prep = centrifuges.get(i);
                var heat = smelters.get(i);
                test.assertTrue(ItemStack.matches(port(test, prep, RelativeSide.FRONT).getStackInSlot(0),
                                    stack(IE + "nugget_" + metals.get(i), 9))
                                && ItemStack.matches(port(test, heat, RelativeSide.FRONT).getStackInSlot(0),
                                    stack(IE + "ingot_" + metals.get(i), 1))
                                && prep.energy().getEnergy() == 0 && heat.energy().getEnergy() == 0
                                && port(test, prep, RelativeSide.LEFT).getStackInSlot(0).isEmpty()
                                && port(test, heat, RelativeSide.LEFT).getStackInSlot(0).isEmpty(),
                        "Both cross paths must use the exact Immersive Engineering item IDs");
            }
            LogUtils.getLogger().info("MKE_IE_QA: all four Create cross routes produced their original Immersive Engineering materials");
            test.succeed();
        });
    }

    private static SolidProcessorTile solid(GameTestHelper test, BlockPos pos, SolidProcessorBlocks.Variant variant) {
        var level = test.getLevel();
        level.setBlockAndUpdate(pos, variant.block().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        return (SolidProcessorTile) level.getBlockEntity(pos);
    }

    private static BlockPos origin(GameTestHelper test, int height) {
        var base = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(base);
        return new BlockPos(chunk.getMinBlockX() + 3, base.getY() + height, chunk.getMinBlockZ() + 3);
    }

    private static IItemHandler port(GameTestHelper test, TileEntityMekanism tile, RelativeSide side) {
        var value = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, tile.getBlockPos(), side.getDirection(tile.getDirection()));
        test.assertTrue(value != null, "Expected native item port on " + side);
        return value;
    }

    private static void put(GameTestHelper test, TileEntityMekanism tile, RelativeSide side, ItemStack item) {
        test.assertTrue(port(test, tile, side).insertItem(0, item, false).isEmpty(), "The real sided feed must accept " + item);
    }

    private static ItemStack stack(String id, int count) {
        return count == 0 ? ItemStack.EMPTY
                : new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElseThrow(), count);
    }

    private static ResourceLocation id(String id) {
        return ResourceLocation.fromNamespaceAndPath("mekenthalpy", "integration/immersiveengineering/" + id);
    }

    private record Family(String metal, String companion) {
    }

    private record Ore(String path, String input, String output, int minimum, int maximum, String secondary, String tailings,
                       int ticks, int rate, int experience, boolean milling, boolean sampled) {
    }
}
