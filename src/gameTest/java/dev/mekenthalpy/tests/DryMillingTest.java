package dev.mekenthalpy.tests;

import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.InductionReclaimerBlocks.Variant;
import dev.mekenthalpy.machine.InductionReclaimerTile;
import dev.mekenthalpy.recipe.InductionCatalystRecipe;
import dev.mekenthalpy.recipe.MetalReclaimingRecipe;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.RelativeSide;
import mekanism.common.recipe.MekanismRecipeType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tile.machine.TileEntityCrusher;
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
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class DryMillingTest {
    private static final String XP = "mekenthalpy_device_experience";
    private static final String FRACTION = "mekenthalpy_device_experience_hundredths";

    @GameTest(template = "phase2", templateNamespace = "mekenthalpycreateqa", batch = "dryMillingCatalog", timeoutTicks = 245)
    public static void allOriginalCatalogueRulesFireAndMatchTheirPaidSample(GameTestHelper test) {
        var level = test.getLevel();
        var manager = level.getRecipeManager();
        var recipes = manager.getAllRecipesFor(MetalReclaimingRecipe.MILLING_TYPE.get()).stream()
                .filter(holder -> holder.id().getNamespace().equals("mekenthalpy")
                        && holder.id().getPath().startsWith("dry_milling/")
                        && !holder.id().getPath().startsWith("dry_milling/fixed/")
                        // Alloy ingredients added later, 2,500 ticks each.
                        && !List.of("dry_milling/dragon_head", "dry_milling/soul_sand").contains(holder.id().getPath())).toList();
        int expected = ModList.get().isLoaded("ae2") ? 38 : 39;
        test.assertTrue(recipes.size() == expected && manager.byKey(id("pulverizer")).isPresent(),
                "The complete powder catalogue must resolve for the actual material providers");
        var origin = origin(test, 338);
        var staged = new ArrayList<Feed>();
        for (int i = 0; i < recipes.size(); i++) {
            var holder = recipes.get(i);
            var recipe = holder.value();
            var inputs = recipe.scrap().getItems();
            test.assertTrue(inputs.length > 0 && recipe.dryMilling(), "Missing dry feed for " + holder.id());
            var tile = place(test, origin.offset(2 * (i % 4), 3 * (i / 12), 2 * ((i / 4) % 3)), Variant.PULVERIZER);
            put(test, tile, RelativeSide.LEFT, 0, inputs[0].copyWithCount(recipe.scrap().count()));
            tile.energy().setEnergy(10L * recipe.energyPerTick());
            staged.add(new Feed(tile, holder));
        }
        test.runAfterDelay(14, () -> {
            var samples = new ArrayList<CompoundTag>();
            for (var entry : staged) {
                var tile = entry.tile();
                var recipe = entry.recipe();
                var saved = work(test, tile, 0);
                var sampled = saved.getCompound("mineral");
                int count = recipe.value().result().getCount();
                test.assertTrue(saved.getInt("ticks") == 10 && saved.getString("recipe").equals(recipe.id().toString())
                                && (sampled.getInt("primary") == count || recipe.value().mineral().orElseThrow().primaryBonus() > 0
                                && sampled.getInt("primary") == count + 1) && tile.energy().getEnergy() == 0,
                        "The correct dry rule, sampling and partial energy must be recorded for " + recipe.id());
                samples.add(sampled);
                tile.energy().setEnergy((recipe.value().ticks() - 10L) * recipe.value().energyPerTick());
            }
            test.runAfterDelay(195, () -> {
                for (int i = 0; i < staged.size(); i++) {
                    var entry = staged.get(i);
                    var tile = entry.tile();
                    var recipe = entry.recipe().value();
                    var sample = samples.get(i);
                    var waste = port(test, tile, RelativeSide.RIGHT);
                    var secondary = sample.getBoolean("secondary") ? recipe.byproduct().orElseThrow().stack() : ItemStack.EMPTY;
                    var residue = sample.getBoolean("tailings") ? recipe.mineral().orElseThrow().tailings().orElseThrow().stack() : ItemStack.EMPTY;
                    test.assertTrue(ItemStack.matches(port(test, tile, RelativeSide.FRONT).extractItem(0, 64, false),
                                        recipe.result().copyWithCount(sample.getInt("primary")))
                                    && ItemStack.matches(waste.extractItem(0, 64, false), secondary)
                                    && ItemStack.matches(waste.extractItem(1, 64, false), residue)
                                    && tile.energy().getEnergy() == 0 && tile.progressTicks() == 0
                                    && port(test, tile, RelativeSide.LEFT).getStackInSlot(0).isEmpty()
                                    && experience(test, tile) == recipe.experienceHundredths(),
                            "All three outputs, resources and experience must match the saved sample for " + entry.recipe().id());
                }
                test.succeed();
            });
        });
    }

    @GameTest(template = "phase2", templateNamespace = "mekenthalpycreateqa", batch = "dryMillingNativeCrushing", timeoutTicks = 260)
    public static void allFixedRecipesKeepTheActualMekCrusher(GameTestHelper test) {
        var level = test.getLevel();
        var origin = origin(test, 352);
        var recipes = level.getRecipeManager().getAllRecipesFor(MekanismRecipeType.CRUSHING.get()).stream()
                .filter(holder -> holder.id().getNamespace().equals("mekenthalpy") && holder.id().getPath().startsWith("native_crushing/")).toList();
        test.assertTrue(recipes.size() == 17, "All fixed rules must be registered directly with Mekanism");
        var tiles = new ArrayList<TileEntityCrusher>();
        var results = new ArrayList<ItemStack>();
        int max = 0;
        for (int i = 0; i < recipes.size(); i++) {
            var recipe = recipes.get(i).value();
            var pos = origin.offset(2 * (i % 3), 2 * (i / 3), 0);
            level.setBlockAndUpdate(pos, MekanismBlocks.CRUSHER.get().defaultBlockState());
            var tile = (TileEntityCrusher) level.getBlockEntity(pos);
            var input = recipe.getInput().getRepresentations().getFirst().copy();
            test.assertTrue(MekanismRecipeType.CRUSHING.get().getInputCache().findFirstRecipe(level, input) == recipe,
                    "The fixed addition must resolve without overlapping another crusher rule: " + recipes.get(i).id());
            tile.getInventorySlots(null).getFirst().setStack(input);
            tile.getEnergyContainer().setEnergy(tile.getTicksRequired() * tile.getEnergyContainer().getEnergyPerTick());
            tiles.add(tile);
            results.add(recipe.getOutput(input));
            max = Math.max(max, tile.getTicksRequired());
        }
        var normalQuartz = MekanismRecipeType.CRUSHING.get().getInputCache().findFirstRecipe(level, new ItemStack(Items.QUARTZ_BLOCK));
        test.assertTrue(normalQuartz != null && normalQuartz.getOutput(new ItemStack(Items.QUARTZ_BLOCK)).is(Items.SMOOTH_QUARTZ),
                "The original native quartz shaping recipe must remain in the original machine");
        test.runAfterDelay(max + 7, () -> {
            for (int i = 0; i < tiles.size(); i++) {
                var tile = tiles.get(i);
                var slots = tile.getInventorySlots(null);
                test.assertTrue(slots.getFirst().isEmpty() && ItemStack.matches(slots.get(1).getStack(), results.get(i))
                                && tile.getEnergyContainer().getEnergy() == 0,
                        "The original crusher must finish the added fixed recipe for " + results.get(i));
            }
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "dryMillingCatalystTiers", timeoutTicks = 140)
    public static void realCatalystsAreScopedAndEachTierInheritsTheOriginalSample(GameTestHelper test) {
        var level = test.getLevel();
        var pos = origin(test, 362);
        var tile = place(test, pos, Variant.PULVERIZER);
        var furnace = place(test, pos.south(3), Variant.MACHINE);
        var powder = itemFromRecipe(test, "flint");
        test.assertTrue(!port(test, furnace, RelativeSide.BACK).insertItem(0, powder.copy(), true).isEmpty()
                        && !port(test, tile, RelativeSide.BACK).insertItem(0, itemFromRecipe(test, "calcite"), true).isEmpty(),
                "Dry and induction catalysts must stay independent");
        put(test, tile, RelativeSide.LEFT, 0, new ItemStack(Items.GOLD_ORE));
        put(test, tile, RelativeSide.BACK, 0, powder);
        tile.getInventorySlots(null).get(4 * tile.lineCount() + 1).setStack(new ItemStack(Items.GRAVEL, 4));
        tile.energy().setEnergy(880);
        var tierBlocks = List.of(Variant.BASIC_PULVERIZING, Variant.ADVANCED_PULVERIZING, Variant.ELITE_PULVERIZING, Variant.ULTIMATE_PULVERIZING);
        var installers = List.of(MekanismItems.BASIC_TIER_INSTALLER.asStack(), MekanismItems.ADVANCED_TIER_INSTALLER.asStack(),
                MekanismItems.ELITE_TIER_INSTALLER.asStack(), MekanismItems.ULTIMATE_TIER_INSTALLER.asStack());
        test.runAfterDelay(14, () -> {
            var recorded = work(test, tile, 0);
            var sample = recorded.getCompound("mineral");
            test.assertTrue(tile.progressTicks() == 10 && tile.energy().getEnergy() == 0 && tile.byproductChance() == 500
                            && sample.getString("catalyst").equals("mekenthalpy:dry_milling_catalyst/flint"),
                    "Flint must apply its energy surcharge without changing locked cinnabar rolls");
            var player = InnovationEquipmentTest.player(test);
            var upgraded = tile;
            try {
                player.setPos(Vec3.atBottomCenterOf(pos.south()));
                var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false);
                for (int i = 0; i < installers.size(); i++) {
                    var installer = installers.get(i);
                    player.setItemInHand(InteractionHand.MAIN_HAND, installer);
                    test.assertTrue(installer.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction()
                                    && level.getBlockState(pos).is(tierBlocks.get(i).block()),
                            "Each native installer must stay in the same dry milling family");
                    upgraded = (InductionReclaimerTile) level.getBlockEntity(pos);
                    test.assertTrue(work(test, upgraded, 0).equals(recorded)
                                    && ItemStack.matches(port(test, upgraded, RelativeSide.BACK).getStackInSlot(0), powder)
                                    && ItemStack.matches(upgraded.getInventorySlots(null).get(4 * upgraded.lineCount() + 1).getStack(),
                                        new ItemStack(Items.GRAVEL, 4))
                                    && upgraded.getInventorySlots(null).size() == 4 * upgraded.lineCount() + 3,
                            "Paid work and the one shared outlet must migrate without a spare input slot");
                }
                test.assertTrue(MachineUpgrades.installComponent(upgraded, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack())
                                == MachineUpgrades.InstallResult.INSTALLED
                                && MachineUpgrades.installAugment(upgraded, 0, EnthalpyItems.ENERGY_COIL_AUGMENT.toStack())
                                == MachineUpgrades.InstallResult.INSTALLED,
                        "The dry factory must accept its MEK-compatible component and energy coil");
                MachineUpgrades.removeAugment(upgraded, 0);
            } finally {
                level.getServer().getPlayerList().remove(player);
            }
            var finalTile = upgraded;
            finalTile.energy().setEnergy(6_160);
            test.runAfterDelay(75, () -> {
                var waste = port(test, finalTile, RelativeSide.RIGHT);
                test.assertTrue(ItemStack.matches(port(test, finalTile, RelativeSide.FRONT).extractItem(0, 64, false),
                                        named("mekanism:dust_gold").copyWithCount(sample.getInt("primary")))
                                && ItemStack.matches(waste.extractItem(0, 64, false), sample.getBoolean("secondary")
                                        ? named("mekenthalpy:cinnabar") : ItemStack.EMPTY)
                                && ItemStack.matches(waste.extractItem(finalTile.lineCount(), 64, false),
                                        new ItemStack(Items.GRAVEL, sample.getBoolean("tailings") ? 5 : 4))
                                && ItemStack.matches(port(test, finalTile, RelativeSide.BACK).getStackInSlot(0),
                                        sample.getBoolean("consume_catalyst") ? ItemStack.EMPTY : powder)
                                && finalTile.energy().getEnergy() == 0,
                        "Exactly the original sampled outputs and powder usage must settle at the final tier");
                test.succeed();
            });
        });
    }

    @GameTest(template = "phase2", batch = "dryMillingBlockedResidue", timeoutTicks = 165)
    public static void blockedResiduePausesOneLineAndFlintCannotBoostReversibleFeed(GameTestHelper test) {
        var tile = place(test, origin(test, 370), Variant.BASIC_PULVERIZING);
        put(test, tile, RelativeSide.LEFT, 0, new ItemStack(Items.GOLDEN_CARROT));
        put(test, tile, RelativeSide.LEFT, 1, new ItemStack(Items.SANDSTONE));
        put(test, tile, RelativeSide.BACK, 1, new ItemStack(Items.FLINT));
        put(test, tile, RelativeSide.LEFT, 2, new ItemStack(Items.GRAVEL));
        put(test, tile, RelativeSide.BACK, 2, new ItemStack(Items.FLINT));
        tile.energy().setEnergy(3_200L + 6_400 + 7_040);
        test.runAfterDelay(12, () -> {
            int paid = tile.progressTicks(0);
            var saved = work(test, tile, 0);
            test.assertTrue(paid > 0 && !work(test, tile, 1).getCompound("mineral").contains("catalyst")
                            && work(test, tile, 2).getCompound("mineral").getString("catalyst").endsWith("/flint")
                            && tile.byproductChance(2) == 3000,
                    "Flint must apply to gravel and leave reversible sandstone alone");
            tile.getInventorySlots(null).get(4 * tile.lineCount() + 1).setStack(new ItemStack(Items.GRAVEL, 64));
            var level = test.getLevel();
            var pos = tile.getBlockPos();
            var restored = (InductionReclaimerTile) BlockEntity.loadStatic(pos, tile.getBlockState(),
                    tile.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
            level.setBlockEntity(restored);
            test.runAfterDelay(78, () -> {
                var front = port(test, restored, RelativeSide.FRONT);
                test.assertTrue(work(test, restored, 0).equals(saved) && restored.energy().getEnergy() == (40L - paid) * 80
                                && ItemStack.matches(front.extractItem(1, 64, false), new ItemStack(Items.SAND, 2))
                                && port(test, restored, RelativeSide.BACK).getStackInSlot(1).is(Items.FLINT)
                                && front.extractItem(2, 64, false).is(Items.SAND),
                        "Both other lines must finish with their own cost while the shared outlet is full");
                restored.getInventorySlots(null).get(4 * restored.lineCount() + 1).setEmpty();
                test.runAfterDelay(42, () -> {
                    var waste = port(test, restored, RelativeSide.RIGHT);
                    test.assertTrue(ItemStack.matches(front.extractItem(0, 64, false), new ItemStack(Items.SAND, 2))
                                    && waste.extractItem(0, 64, false).is(Items.FLINT)
                                    && waste.extractItem(3, 64, false).is(Items.GRAVEL) && restored.energy().getEnergy() == 0,
                            "Opening the shared outlet must settle both different byproducts once without re-rolling");
                    test.succeed();
                });
            });
        });
    }

    private static ItemStack named(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElseThrow());
    }

    private static ItemStack itemFromRecipe(GameTestHelper test, String name) {
        var group = name.equals("calcite") ? "induction_catalyst/" : "dry_milling_catalyst/";
        var recipe = (InductionCatalystRecipe) test.getLevel().getRecipeManager().byKey(id(group + name)).orElseThrow().value();
        return recipe.ingredient().getItems()[0].copy();
    }

    private static CompoundTag work(GameTestHelper test, InductionReclaimerTile tile, int line) {
        var tag = tile.saveWithoutMetadata(test.getLevel().registryAccess());
        return tile.lineCount() == 1 ? tag.getCompound("mekenthalpy_metal_reclaiming_work")
                : tag.getList("mekenthalpy_metal_reclaiming_lines", Tag.TAG_COMPOUND).getCompound(line);
    }

    private static int experience(GameTestHelper test, InductionReclaimerTile tile) {
        var tag = tile.saveWithoutMetadata(test.getLevel().registryAccess());
        return tag.getInt(XP) * 100 + tag.getInt(FRACTION);
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath("mekenthalpy", name);
    }

    private static BlockPos origin(GameTestHelper test, int height) {
        var base = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(base);
        return new BlockPos(chunk.getMinBlockX() + 4, base.getY() + height, chunk.getMinBlockZ() + 5);
    }

    private static InductionReclaimerTile place(GameTestHelper test, BlockPos pos, Variant variant) {
        var level = test.getLevel();
        level.setBlockAndUpdate(pos, variant.block().defaultBlockState());
        return (InductionReclaimerTile) level.getBlockEntity(pos);
    }

    private static void put(GameTestHelper test, InductionReclaimerTile tile, RelativeSide side, int line, ItemStack stack) {
        test.assertTrue(port(test, tile, side).insertItem(line, stack.copy(), false).isEmpty(), "Native feed rejected " + stack);
    }

    private static IItemHandler port(GameTestHelper test, InductionReclaimerTile tile, RelativeSide side) {
        var port = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, tile.getBlockPos(), side.getDirection(tile.getDirection()));
        test.assertTrue(port != null, "Missing native route for " + side);
        return port;
    }

    private record Feed(InductionReclaimerTile tile, RecipeHolder<MetalReclaimingRecipe> recipe) {
    }
}
