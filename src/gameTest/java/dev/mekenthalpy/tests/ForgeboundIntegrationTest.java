package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.InductionReclaimerBlocks;
import dev.mekenthalpy.machine.InductionReclaimerTile;
import dev.mekenthalpy.machine.RockMelterBlocks;
import dev.mekenthalpy.machine.RockMelterTile;
import dev.mekenthalpy.machine.SolidProcessorBlocks;
import dev.mekenthalpy.machine.SolidProcessorTile;
import dev.mekenthalpy.machine.WorkbenchBlocks;
import dev.mekenthalpy.machine.WorkbenchTile;
import dev.mekenthalpy.recipe.RockMeltingRecipe;
import dev.mekenthalpy.recipe.SolidProcessingRecipe;
import dev.mekenthalpy.recipe.SolidProcessingRecipe.Kind;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.RelativeSide;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

@GameTestHolder("mekenthalpyforgeboundqa")
@PrefixGameTestTemplate(false)
public final class ForgeboundIntegrationTest {
    private static final String ROOT = "integration/forgebound/";

    @GameTest(template = "phase2", batch = "forgeboundPartRecycling", timeoutTicks = 312)
    public static void recordedPartsRemeltPerColumnFromTheirOwnReceipts(GameTestHelper test) {
        var level = test.getLevel();
        var manager = level.getRecipeManager();
        String prefix = ROOT + "rock_melting/generated/";
        var melts = manager.getAllRecipesFor(RockMeltingRecipe.TYPE.get());
        var imported = melts.stream().filter(holder -> holder.id().getPath().startsWith(prefix)).toList();
        if (!ModList.get().isLoaded("forgebound")) {
            test.assertTrue(imported.isEmpty(), "The crucible must work with no Forgebound runtime");
            test.succeed();
            return;
        }
        var remelt = imported.stream().filter(holder -> holder.id().getPath().startsWith(prefix + "parts/"))
                .map(holder -> holder.value())
                .filter(candidate -> {
                    var sample = candidate.input().getItems()[0];
                    return melts.stream().filter(holder -> !holder.id().getPath().startsWith(prefix + "parts/"))
                            .noneMatch(holder -> holder.value().input().test(sample));
                }).findFirst().orElseThrow();
        var sample = remelt.input().getItems()[0];
        var output = remelt.output();
        int partial = output.getAmount() / 2;
        var fluidId = BuiltInRegistries.FLUID.getKey(output.getFluid()).toString();

        var origin = origin(test, 328);
        level.setBlockAndUpdate(origin, RockMelterBlocks.Variant.BASIC.block().defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        var melter = (RockMelterTile) level.getBlockEntity(origin);
        var input = items(test, melter, RelativeSide.LEFT);
        var shortReceipt = withReceipt(test, sample, fluidId, partial);
        var fullReceipt = withReceipt(test, sample, fluidId, output.getAmount());
        var mismatched = withReceipt(test, sample, "minecraft:water", output.getAmount());
        test.assertTrue(imported.size() > 180 && input.insertItem(2, sample, true).getCount() == 1
                        && input.insertItem(2, mismatched, true).getCount() == 1
                        && input.insertItem(0, shortReceipt, false).isEmpty() && input.insertItem(1, fullReceipt, false).isEmpty(),
                "The actual generated recipe must require a correct receipt before accepting the item");
        melter.energy().setEnergy(8L * remelt.energyPerTick());
        test.runAfterDelay(10, () -> {
            test.assertTrue(melter.energy().getEnergy() == 0 && melter.progressTicks(0) == 4 && melter.progressTicks(1) == 4
                            && melter.progressTicks(2) == 0 && melter.outputPort().isEmpty(),
                    "Two columns must each pay four ticks without consuming their inputs or producing premature output");
            var lookup = level.registryAccess();
            var restored = (RockMelterTile) BlockEntity.loadStatic(origin, melter.getBlockState(), melter.saveWithFullMetadata(lookup), lookup);
            restored.setLevel(level);
            level.setBlockEntity(restored);
            long unpaid = 2L * (remelt.ticks() - 4) * remelt.energyPerTick();
            restored.energy().setEnergy(unpaid);
            test.runAfterDelay(remelt.ticks() + 5, () -> {
                var stored = items(test, restored, RelativeSide.LEFT);
                test.assertTrue(restored.energy().getEnergy() == 0
                                && FluidStack.matches(restored.outputPort().getFluid(), output.copyWithAmount(partial + output.getAmount()))
                                && stored.getStackInSlot(0).isEmpty() && stored.getStackInSlot(1).isEmpty(),
                        "Both paid columns must settle their exact balance into the shared outlet and pay the remaining ticks only");
                var drained = restored.outputPort().extract(partial, Action.EXECUTE, AutomationType.MANUAL);
                test.assertTrue(FluidStack.matches(drained, output.copyWithAmount(partial)), "Drain the short receipt's exact volume");
                LogUtils.getLogger().info("MKE_FORGEBOUND_REMELT_QA: {} recipes, {} and {} mB distinct yields",
                        imported.size(), partial, output.getAmount());
                test.succeed();
            });
        });
    }

    private static ItemStack withReceipt(GameTestHelper test, ItemStack part, String fluid, int amount) {
        var lookup = test.getLevel().registryAccess();
        var saved = (CompoundTag) part.save(lookup);
        var charge = new CompoundTag();
        charge.putString("fluid", fluid);
        charge.putInt("amount", amount);
        saved.getCompound("components").put("forgebound:cast_charge", charge);
        return ItemStack.parse(lookup, saved).orElseThrow();
    }

    private static CompoundTag components(GameTestHelper test, ItemStack stack) {
        return ((CompoundTag) stack.save(test.getLevel().registryAccess())).getCompound("components");
    }

    @GameTest(template = "phase2", batch = "forgeboundIntegration", timeoutTicks = 98)
    public static void everyForgeboundPackMatchesNativeQuantitiesAndKeepsItsPaidProgress(GameTestHelper test) {
        String folder = ROOT + "press/";
        if (!ModList.get().isLoaded("forgebound")) {
            test.assertTrue(test.getLevel().getRecipeManager().getAllRecipesFor(Kind.PRESSING.type()).stream()
                            .noneMatch(entry -> entry.id().getPath().startsWith(folder)),
                    "The packing routes require the real Forgebound material registry");
            test.succeed();
            return;
        }
        PressCatalogTest.verifyNativePacking(test, folder, 8, 323);
    }

    @GameTest(template = "phase2", batch = "forgeboundIntegration", timeoutTicks = 75)
    public static void forgeboundTinKeepsItsNativeOutputAndAllowsOldPaidPackingToFinish(GameTestHelper test) {
        if (!ModList.get().isLoaded("forgebound")) {
            test.succeed();
            return;
        }
        var level = test.getLevel();
        var first = new BlockPos(1, 1, 1);
        var second = new BlockPos(3, 1, 1);
        test.setBlock(first, SolidProcessorBlocks.Variant.PRESS.block());
        test.setBlock(second, SolidProcessorBlocks.Variant.PRESS.block());
        SolidProcessorTile fresh = test.getBlockEntity(first);
        SolidProcessorTile old = test.getBlockEntity(second);
        for (var press : List.of(fresh, old)) {
            var slots = press.getInventorySlots(null);
            slots.get(3).setStack(EnthalpyItems.PACKING_3X3_DIE.toStack());
            slots.get(1).setStack(stack("mekanism:block_tin", 1));
            slots.getFirst().setStack(stack("forgebound:tin_ingot", 9));
        }
        fresh.energy().setEnergy(400);
        old.energy().setEnergy(260);
        var legacyId = ResourceLocation.parse("mekenthalpy:pressing/foundation_packing/pack/tin");
        var original = (SolidProcessingRecipe) level.getRecipeManager().byKey(legacyId).orElseThrow().value();
        var registries = level.registryAccess();
        var tag = old.saveWithFullMetadata(registries);
        var work = new CompoundTag();
        work.putString("recipe", legacyId.toString());
        var codec = SolidProcessingRecipe.signatureCodecFor(Kind.PRESSING);
        work.putString("signature", codec.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), original).getOrThrow().toString());
        var paid = new CompoundTag();
        paid.putInt("progress", 7);
        paid.putInt("duration", 20);
        paid.putLong("fee", 20);
        var lines = new ListTag();
        lines.add(paid);
        work.put("lines", lines);
        tag.put("mekenthalpy_solid_processing_work", work);
        var restored = (SolidProcessorTile) BlockEntity.loadStatic(old.getBlockPos(), old.getBlockState(), tag, registries);
        level.setBlockEntity(restored);
        test.runAfterDelay(23, () -> {
            test.assertTrue(fresh.energy().getEnergy() == 400 && fresh.getInventorySlots(null).getFirst().getCount() == 9
                            && fresh.getInventorySlots(null).get(1).getStack().getCount() == 1,
                    "A mismatched output must stall a new native tin batch without choosing the fallback");
            test.assertTrue(restored.energy().getEnergy() == 0 && restored.getInventorySlots(null).getFirst().isEmpty()
                            && ItemStack.matches(restored.getInventorySlots(null).get(1).getStack(), stack("mekanism:block_tin", 2)),
                    "An old paid batch must finish under its original definition with exactly the remaining charge");
            fresh.getInventorySlots(null).get(1).setEmpty();
            test.runAfterDelay(23, () -> {
                test.assertTrue(fresh.energy().getEnergy() == 0 && fresh.getInventorySlots(null).getFirst().isEmpty()
                                && ItemStack.matches(fresh.getInventorySlots(null).get(1).getStack(), stack("forgebound:tin_block", 1)),
                        "Clearing the output must resume the native Forgebound route");
                test.succeed();
            });
        });
    }

    @GameTest(template = "phase2", batch = "forgeboundIntegration", timeoutTicks = 115)
    public static void forgeboundOresAndFluxToolUseNativeMachinePorts(GameTestHelper test) {
        boolean enabled = ModList.get().isLoaded("forgebound");
        var level = test.getLevel();
        var metals = List.of("cobalt", "ardite");
        for (var material : metals) {
            test.assertTrue(level.getRecipeManager().byKey(recipe("smelter/" + material)).isPresent() == enabled,
                    "The dedicated ore routes only load with Forgebound");
        }
        if (!enabled) {
            test.succeed();
            return;
        }

        var pos = origin(test, 312);
        var reclaimers = new ArrayList<InductionReclaimerTile>();
        for (int i = 0; i < metals.size(); i++) {
            var location = pos.east(2 * i);
            level.setBlockAndUpdate(location, InductionReclaimerBlocks.BLOCK.get().defaultBlockState());
            var tile = (InductionReclaimerTile) level.getBlockEntity(location);
            test.assertTrue(items(test, tile, RelativeSide.LEFT).insertItem(0, stack("forgebound:" + metals.get(i) + "_ore", 1), false).isEmpty(),
                    "Load the actual ore through the MEK inventory port");
            tile.energy().setEnergy(6_400);
            reclaimers.add(tile);
        }

        var battery = new CompoundTag();
        battery.putInt("capacity", 500);
        battery.putInt("charge", 0);
        var components = new CompoundTag();
        components.put("forgebound:flux_upgrade", battery);
        var tool = new CompoundTag();
        tool.putString("id", "forgebound:modular_pickaxe");
        tool.putInt("count", 1);
        tool.put("components", components);
        var pickaxe = ItemStack.parseOptional(level.registryAccess(), tool);
        var chargerPos = pos.east(4);
        level.setBlockAndUpdate(chargerPos, WorkbenchBlocks.Variant.CHARGER.block().defaultBlockState());
        var charger = (WorkbenchTile) level.getBlockEntity(chargerPos);
        test.assertTrue(!pickaxe.isEmpty() && items(test, charger, RelativeSide.LEFT).insertItem(0, pickaxe, false).isEmpty(),
                "The charging bench must admit a real Forgebound tool with its own Flux component");
        charger.energy().setEnergy(1_250);
        test.runAfterDelay(91, () -> {
            for (int i = 0; i < metals.size(); i++) {
                var tile = reclaimers.get(i);
                test.assertTrue(ItemStack.matches(items(test, tile, RelativeSide.FRONT).getStackInSlot(0),
                                stack("forgebound:" + metals.get(i) + "_ingot", 2))
                                && tile.energy().getEnergy() == 0 && items(test, tile, RelativeSide.LEFT).getStackInSlot(0).isEmpty(),
                        "Each ore must pay once for the same two ingots as the native melt-and-cast route");
            }
            var charged = items(test, charger, RelativeSide.BACK).extractItem(0, 1, false);
            test.assertTrue(!charged.isEmpty() && charged.getCapability(Capabilities.EnergyStorage.ITEM).getEnergyStored() == 500
                            && charger.energy().getEnergy() == 0,
                    "The real Forgebound tool must charge 500 FE for exactly 1250 J");
            LogUtils.getLogger().info("MKE_FORGEBOUND_QA: cobalt and ardite recoveries and 500 FE pickaxe charging completed");
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "forgeboundSolidAlloys", timeoutTicks = 145)
    public static void solidAlloysUseActualForgeboundYieldsAndPreservePartiallyPaidIron(GameTestHelper test) {
        boolean enabled = ModList.get().isLoaded("forgebound");
        var level = test.getLevel();
        for (var metal : List.of("manyullyn", "pig_iron")) {
            test.assertTrue(level.getRecipeManager().byKey(recipe("smelter/" + metal)).isPresent() == enabled,
                    "Each route requires the actual Forgebound output");
        }
        if (!enabled) {
            test.succeed();
            return;
        }

        var origin = origin(test, 328);
        level.setBlockAndUpdate(origin, InductionReclaimerBlocks.Variant.MACHINE.block().defaultBlockState());
        level.setBlockAndUpdate(origin.east(2), InductionReclaimerBlocks.Variant.BASIC.block().defaultBlockState());
        var manyullyn = (InductionReclaimerTile) level.getBlockEntity(origin);
        var pigIron = (InductionReclaimerTile) level.getBlockEntity(origin.east(2));
        test.assertTrue(items(test, manyullyn, RelativeSide.LEFT).insertItem(0, stack("forgebound:cobalt_ingot", 1), false).isEmpty()
                        && items(test, manyullyn, RelativeSide.BACK).insertItem(0, stack("forgebound:ardite_ingot", 1), false).isEmpty()
                        && items(test, pigIron, RelativeSide.LEFT).insertItem(0, stack("minecraft:iron_ingot", 1), false).isEmpty()
                        && items(test, pigIron, RelativeSide.BACK).insertItem(0, stack("minecraft:emerald", 1), false).isEmpty()
                        && items(test, pigIron, RelativeSide.TOP).insertItem(0, stack("minecraft:rotten_flesh", 15), false).isEmpty(),
                "Both routes must admit their original solids, including the distinct pig iron additive port");
        manyullyn.energy().setEnergy(6_400);
        pigIron.energy().setEnergy(8_000);
        test.runAfterDelay(8, () -> {
            test.assertTrue(pigIron.progressTicks(0) == 0 && pigIron.energy().getEnergy() == 8_000
                            && items(test, pigIron, RelativeSide.TOP).insertItem(0, stack("minecraft:rotten_flesh", 1), false).isEmpty(),
                    "Pig iron must keep all resources until all sixteen portions of blood feed are available");
            test.runAfterDelay(10, () -> {
                int paid = pigIron.progressTicks(0);
                var registry = level.registryAccess();
                var position = pigIron.getBlockPos();
                var restored = (InductionReclaimerTile) BlockEntity.loadStatic(position, pigIron.getBlockState(),
                        pigIron.saveWithFullMetadata(registry), registry);
                restored.setLevel(level);
                level.setBlockEntity(restored);
                test.assertTrue(paid > 0 && restored.progressTicks(0) == paid && restored.energy().getEnergy() == 8_000 - 80L * paid
                                && items(test, restored, RelativeSide.TOP).getStackInSlot(0).getCount() == 16,
                        "Loading a paid factory batch must preserve all additive and remaining energy");
                test.runAfterDelay(105, () -> {
                    test.assertTrue(ItemStack.matches(items(test, manyullyn, RelativeSide.FRONT).getStackInSlot(0),
                                    stack("forgebound:manyullyn_ingot", 1))
                                    && ItemStack.matches(items(test, restored, RelativeSide.FRONT).getStackInSlot(0),
                                            stack("forgebound:pig_iron_ingot", 1))
                                    && manyullyn.energy().getEnergy() == 0 && restored.energy().getEnergy() == 0
                                    && items(test, restored, RelativeSide.LEFT).getStackInSlot(0).isEmpty()
                                    && items(test, restored, RelativeSide.BACK).getStackInSlot(0).isEmpty()
                                    && items(test, restored, RelativeSide.TOP).getStackInSlot(0).isEmpty()
                                    && items(test, manyullyn, RelativeSide.LEFT).getStackInSlot(0).isEmpty()
                                    && items(test, manyullyn, RelativeSide.BACK).getStackInSlot(0).isEmpty(),
                            "Each line must settle exactly one native ingot and pay only its remaining energy");
                    LogUtils.getLogger().info("MKE_FORGEBOUND_SOLID_ALLOY_QA: manyullyn and pig iron use original Forgebound yields");
                    test.succeed();
                });
            });
        });
    }

    private static BlockPos origin(GameTestHelper test, int height) {
        var base = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(base);
        return new BlockPos(chunk.getMinBlockX() + 1, base.getY() + height, chunk.getMinBlockZ() + 1);
    }

    private static ResourceLocation recipe(String path) {
        return ResourceLocation.fromNamespaceAndPath("mekenthalpy", ROOT + path);
    }

    private static ResourceLocation id(String value) {
        return ResourceLocation.parse(value);
    }

    private static ItemStack stack(String value, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(id(value)).orElseThrow(), count);
    }

    private static IItemHandler items(GameTestHelper test, TileEntityMekanism tile, RelativeSide side) {
        var cap = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, tile.getBlockPos(), side.getDirection(tile.getDirection()));
        test.assertTrue(cap != null, "Expected a real MEK item port at " + side);
        return cap;
    }
}
