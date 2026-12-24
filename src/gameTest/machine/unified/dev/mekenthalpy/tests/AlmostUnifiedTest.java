package dev.mekenthalpy.tests;

import com.almostreliable.unified.api.AlmostUnified;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.InductionReclaimerBlocks;
import dev.mekenthalpy.machine.SolidProcessorBlocks;
import dev.mekenthalpy.recipe.AdaptivePressingRecipes;
import dev.mekenthalpy.recipe.AdaptiveProcessingRecipes;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.conditions.ConditionalOps;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Runs with the real Almost Unified and a stand-in mod that has its own copy of every shared material. */
@GameTestHolder("mekenthalpyunifyqa")
@PrefixGameTestTemplate(false)
public final class AlmostUnifiedTest {
    private static final String PREFERRED = System.getProperty("mekenthalpy.preferredMod");
    private static final boolean OTHER_FIRST = PREFERRED.equals("othermod");
    /** These blocks do something, so no other mod's block can take their place. */
    private static final Set<String> FUNCTIONAL = Set.of("mekenthalpy:signalum_block", "mekenthalpy:lumium_block", "mekenthalpy:enderium_block");
    private static final Set<String> SWAPPED_TYPES = Set.of("mekenthalpy:dry_milling", "mekenthalpy:metal_reclaiming", "mekenthalpy:pressing",
            "mekenthalpy:centrifuging", "mekenthalpy:crystallizing", "mekenthalpy:reclaiming_sawing", "minecraft:crafting_shaped",
            "minecraft:crafting_shapeless", "minecraft:smelting", "minecraft:blasting", "mekanism:crushing", "mekanism:enriching");

    /** Reads our recipes from their files, as they are without Almost Unified, and compares them with the loaded ones. */
    @GameTest(template = "phase2", batch = "unifiedRecipes")
    public static void onlyMaterialsChangeInOurRecipes(GameTestHelper test) throws IOException {
        var level = test.getLevel();
        var server = level.getServer();
        var recipes = level.getRecipeManager();
        var ops = level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        var conditional = new ConditionalOps<>(ops, server.getServerResources().managers().getConditionContext());
        var swapped = new TreeMap<String, Integer>();
        var problems = new TreeSet<String>();
        int active = 0;
        for (var file : server.getResourceManager().listResources("recipe", id -> id.getNamespace().equals("mekenthalpy")).entrySet()) {
            var id = file.getKey().withPath(path -> path.substring("recipe/".length(), path.length() - ".json".length()));
            JsonElement json;
            try (var reader = file.getValue().openAsReader()) {
                json = JsonParser.parseReader(reader);
            }
            var original = Recipe.CONDITIONAL_CODEC.parse(conditional, json).getOrThrow();
            if (original.isEmpty()) continue;
            active++;
            var loaded = recipes.byKey(id);
            if (loaded.isEmpty()) {
                problems.add(id + " is gone");
                continue;
            }
            var before = Recipe.CODEC.encodeStart(ops, original.get().carrier()).getOrThrow().getAsJsonObject();
            compare(before, Recipe.CODEC.encodeStart(ops, loaded.get().value()).getOrThrow(), before.get("type").getAsString(), id.toString(), swapped, problems);
        }
        for (boolean milling : new boolean[]{false, true}) {
            for (var holder : AdaptiveProcessingRecipes.recipes(recipes, milling)) {
                if (holder.value().scrap().ingredient().test(holder.value().result())) problems.add(holder.id() + " makes its own input");
            }
        }
        for (var holder : AdaptivePressingRecipes.recipes(recipes)) {
            if (holder.value().input().ingredient().test(holder.value().primary())) problems.add(holder.id() + " makes its own input");
        }
        for (var holder : recipes.getRecipes()) {
            var result = holder.value().getResultItem(level.registryAccess());
            var inputs = holder.value().getIngredients().stream().filter(input -> !input.isEmpty()).toList();
            if (!inputs.isEmpty() && inputs.stream().allMatch(input -> input.test(result))) problems.add(holder.id() + " makes its own input");
        }
        System.out.println("MKE_UNIFIED preferred=" + PREFERRED + " active=" + active + " swapped=" + swapped + " problems=" + problems);
        test.assertTrue(active > 1_000 && problems.isEmpty(), active + " recipes, " + problems);
        test.assertTrue(swapped.keySet().equals(OTHER_FIRST ? SWAPPED_TYPES : Set.of()), "Swapped outputs: " + swapped);
        test.succeed();
    }

    @GameTest(template = "phase2", batch = "unifiedOther", timeoutTicks = 260)
    public static void machinesTakeTheOtherModsMaterials(GameTestHelper test) {
        runMachines(test, "othermod");
    }

    @GameTest(template = "phase2", batch = "unifiedOurs", timeoutTicks = 260)
    public static void machinesTakeOurMaterials(GameTestHelper test) {
        runMachines(test, "mekenthalpy");
    }

    @GameTest(template = "phase2", batch = "unifiedRecipes")
    public static void craftingAndFurnacesMakeThePreferredItem(GameTestHelper test) {
        for (var source : List.of("othermod", "mekenthalpy")) {
            var ingot = stack(source + ":nickel_ingot", 1);
            var nugget = new ItemStack(Items.IRON_NUGGET);
            var none = ItemStack.EMPTY;
            assertCrafts(test, 3, List.of(none, ingot, none, ingot, nugget, ingot, none, ingot, none), "nickel_gear");
            assertCrafts(test, 3, Collections.nCopies(9, ingot), "nickel_block");
            assertCrafts(test, 1, List.of(stack(source + ":raw_silver_block", 1)), "raw_silver");
            for (var type : List.of(RecipeType.SMELTING, RecipeType.BLASTING)) {
                for (var input : List.of("raw_nickel", "nickel_ore", "nickel_dust")) {
                    var made = test.getLevel().getRecipeManager().getRecipeFor(type, new SingleRecipeInput(stack(source + ":" + input, 1)), test.getLevel());
                    test.assertTrue(made.isPresent() && made.get().value().getResultItem(test.getLevel().registryAccess()).is(item(PREFERRED + ":nickel_ingot")),
                            source + ":" + input + " in " + type + ": " + made);
                }
            }
        }
        test.succeed();
    }

    private static void assertCrafts(GameTestHelper test, int size, List<ItemStack> grid, String output) {
        var input = CraftingInput.of(size, size, grid);
        var made = test.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, test.getLevel());
        test.assertTrue(made.isPresent() && made.get().value().assemble(input, test.getLevel().registryAccess()).is(item(PREFERRED + ":" + output)),
                grid + " should craft " + output + ": " + made);
    }

    private static void runMachines(GameTestHelper test, String source) {
        var mill = InductionReclaimerBlocks.Variant.BASIC_PULVERIZING.block();
        var smelter = InductionReclaimerBlocks.Variant.BASIC.block();
        var press = SolidProcessorBlocks.Variant.PRESS.block();
        var unpack = EnthalpyItems.UNPACKING_DIE.toStack();
        var jobs = new ArrayList<Job>();
        jobs.add(run(test, 0, mill, stack(source + ":nickel_ore", 1), null, PREFERRED + ":nickel_dust", 2));
        jobs.add(run(test, 1, mill, stack(source + ":apatite_ore", 1), null, PREFERRED + ":apatite", 12));
        jobs.add(run(test, 2, smelter, stack(source + ":raw_silver", 1), null, PREFERRED + ":silver_ingot", 1));
        jobs.add(run(test, 3, smelter, stack(source + ":nickel_dust", 1), null, PREFERRED + ":nickel_ingot", 1));
        jobs.add(run(test, 4, press, stack(source + ":nickel_ingot", 1), null, PREFERRED + ":nickel_plate", 1));
        jobs.add(run(test, 5, press, stack(source + ":nickel_ingot", 4), EnthalpyItems.GEAR_DIE.toStack(), PREFERRED + ":nickel_gear", 1));
        jobs.add(run(test, 6, press, stack(source + ":raw_nickel_block", 1), unpack, PREFERRED + ":raw_nickel", 9));
        // Always ours, whichever mod is preferred.
        jobs.add(run(test, 7, press, stack(source + ":enderium_ingot", 9), EnthalpyItems.PACKING_3X3_DIE.toStack(), "mekenthalpy:enderium_block", 1));
        jobs.add(run(test, 8, MekanismBlocks.PRECISION_SAWMILL.get(), new ItemStack(Items.BAMBOO_MOSAIC), null,
                OTHER_FIRST ? "othermod:wood_dust" : "mekanism:sawdust", 1));
        var sawmill = jobs.getLast().tile();
        MachineUpgrades.installComponent(sawmill, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack());
        MachineUpgrades.installAugment(sawmill, 0, EnthalpyItems.SAWDUST_RECOVERY_AUGMENT.toStack());
        test.runAfterDelay(240, () -> {
            var wrong = jobs.stream().filter(job -> !job.done()).map(Job::toString).toList();
            test.assertTrue(wrong.isEmpty(), "From " + source + ": " + String.join("; ", wrong));
            test.succeed();
        });
    }

    private static Job run(GameTestHelper test, int index, Block block, ItemStack input, ItemStack die, String output, int amount) {
        var pos = new BlockPos(index % 3, 1, index / 3);
        test.setBlock(pos, block);
        TileEntityMekanism tile = test.getBlockEntity(pos);
        var slots = tile.getInventorySlots(null);
        slots.get(0).setStack(input);
        if (die != null) slots.get(3).setStack(die);
        for (var container : tile.getEnergyContainers(null)) container.setEnergy(container.getMaxEnergy());
        return new Job(tile, input.getItem(), item(output), amount);
    }

    /** Allowed changes: an output becomes the preferred item, and an input item becomes a tag that contains it. */
    private static void compare(JsonElement before, JsonElement after, String type, String where, TreeMap<String, Integer> swapped, Set<String> problems) {
        if (before instanceof JsonObject old && after instanceof JsonObject now) {
            if (old.has("item") && now.has("tag") && !now.has("item")) {
                var tag = TagKey.create(Registries.ITEM, ResourceLocation.parse(now.get("tag").getAsString()));
                if (!item(old.get("item").getAsString()).builtInRegistryHolder().is(tag)) problems.add(where + " no longer takes " + old);
                return;
            }
            var functional = old.get("id") instanceof JsonElement id && FUNCTIONAL.contains(id.getAsString());
            if (functional || type.equals("mekenthalpy:functional_storage")) {
                if (!old.equals(now)) problems.add(where + " must stay " + old);
                return;
            }
            var keys = new TreeSet<>(old.keySet());
            keys.addAll(now.keySet());
            for (var key : keys) {
                if (old.has(key) && now.has(key)) compare(old.get(key), now.get(key), type, where + "." + key, swapped, problems);
                else problems.add(where + "." + key + " was " + old.get(key) + ", is " + now.get(key));
            }
        } else if (before instanceof JsonArray old && after instanceof JsonArray now && old.size() == now.size()) {
            for (int i = 0; i < old.size(); i++) compare(old.get(i), now.get(i), type, where, swapped, problems);
        } else {
            var expected = before.isJsonPrimitive() ? preferred(before.getAsString()) : null;
            if (!after.isJsonPrimitive() || !after.getAsString().equals(expected)) problems.add(where + " is " + after + ", not " + expected);
            else if (!after.equals(before)) swapped.merge(type, 1, Integer::sum);
        }
    }

    private static String preferred(String value) {
        var id = ResourceLocation.tryParse(value);
        var entry = id == null ? null : AlmostUnified.INSTANCE.getRuntimeOrThrow().getUnificationLookup().getVariantItemTarget(id);
        return entry == null ? value : entry.id().toString();
    }

    private static ItemStack stack(String id, int count) {
        return new ItemStack(item(id), count);
    }

    private static Item item(String id) {
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
        if (item == Items.AIR) throw new IllegalArgumentException(id);
        return item;
    }

    private record Job(TileEntityMekanism tile, Item input, Item output, int amount) {
        private int count(Item item) {
            return tile.getInventorySlots(null).stream().map(slot -> slot.getStack()).filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
        }

        private boolean done() {
            return count(input) == 0 && count(output) >= amount;
        }

        @Override
        public String toString() {
            return input + " left " + count(input) + ", " + output + " made " + count(output) + " of " + amount + ", holds "
                    + tile.getInventorySlots(null).stream().map(slot -> slot.getStack()).filter(stack -> !stack.isEmpty()).toList();
        }
    }
}
