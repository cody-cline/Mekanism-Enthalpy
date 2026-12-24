package dev.mekenthalpy.tests;

import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.InductionReclaimerBlocks;
import dev.mekenthalpy.machine.SolidProcessorBlocks;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import mekanism.api.recipes.MekanismRecipeTypes;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegisterEvent;

/** A stand-in mod with its own nickel, apatite and a metal we have never heard of. It only shares tags with us. */
@EventBusSubscriber(modid = "mekenthalpytest", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("mekenthalpymaterialqa")
@PrefixGameTestTemplate(false)
public final class OtherModMaterialsTest {
    private static final List<String> ITEMS = List.of("nickel_ore", "raw_nickel", "nickel_dust", "nickel_ingot", "nickel_block",
            "testium_ore", "raw_testium", "testium_dust", "testium_ingot", "testium_block", "diamond_gear", "apatite_ore");

    @SubscribeEvent
    static void register(RegisterEvent event) {
        var names = new TreeSet<>(ITEMS);
        // The unified profile adds one of every shared material.
        try (var more = OtherModMaterialsTest.class.getResourceAsStream("/othermod-items.txt")) {
            if (more != null) names.addAll(new String(more.readAllBytes(), StandardCharsets.UTF_8).lines().toList());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        event.register(Registries.ITEM, helper -> names.forEach(name -> helper.register(ResourceLocation.fromNamespaceAndPath("othermod", name),
                new Item(new Item.Properties()))));
    }

    @GameTest(template = "phase2", batch = "otherModMachines", timeoutTicks = 260)
    public static void machinesProcessAnotherModsMaterials(GameTestHelper test) {
        var mill = InductionReclaimerBlocks.Variant.BASIC_PULVERIZING.block();
        var furnace = InductionReclaimerBlocks.Variant.BASIC.block();
        var press = SolidProcessorBlocks.Variant.PRESS.block();
        var jobs = new ArrayList<Job>();
        // Nickel is ours too, so our recipe takes theirs.
        jobs.add(run(test, 0, mill, "othermod:nickel_ore", 1, null, "mekenthalpy:nickel_dust", 2));
        jobs.add(run(test, 1, mill, "othermod:raw_nickel", 1, null, "mekenthalpy:nickel_dust", 1));
        jobs.add(run(test, 2, furnace, "othermod:raw_nickel", 1, null, "mekenthalpy:nickel_ingot", 1));
        jobs.add(run(test, 3, press, "othermod:nickel_ingot", 1, null, "mekenthalpy:nickel_plate", 1));
        // Their block unpacks into their ingots.
        jobs.add(run(test, 4, press, "othermod:nickel_block", 1, EnthalpyItems.UNPACKING_DIE.toStack(), "othermod:nickel_ingot", 9));
        // A metal without any recipe of ours keeps its own dust and ingot.
        jobs.add(run(test, 5, mill, "othermod:testium_ore", 1, null, "othermod:testium_dust", 2));
        jobs.add(run(test, 6, mill, "othermod:testium_ingot", 1, null, "othermod:testium_dust", 1));
        jobs.add(run(test, 7, furnace, "othermod:testium_dust", 1, null, "othermod:testium_ingot", 1));
        jobs.add(run(test, 8, press, "othermod:testium_ingot", 9, EnthalpyItems.PACKING_3X3_DIE.toStack(), "othermod:testium_block", 1));
        test.runAfterDelay(240, () -> {
            var wrong = jobs.stream().filter(job -> !job.done()).map(Job::toString).toList();
            test.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "otherModMachines")
    public static void craftingSmeltingAndMekanismTakeThemToo(GameTestHelper test) {
        var level = test.getLevel();
        var recipes = level.getRecipeManager();
        var smelted = recipes.getRecipeFor(RecipeType.SMELTING, new SingleRecipeInput(stack("othermod:apatite_ore", 1)), level).orElseThrow();
        test.assertTrue(smelted.value().getResultItem(level.registryAccess()).is(item("mekenthalpy:apatite")), "Their apatite ore smelts, " + smelted.id());

        var ours = ResourceLocation.parse("mekenthalpy:parallel_mining_augment");
        var pattern = (net.minecraft.world.item.crafting.ShapedRecipe) recipes.byKey(ours).orElseThrow().value();
        var grid = new ArrayList<ItemStack>();
        int swapped = 0;
        for (var ingredient : pattern.getIngredients()) {
            boolean gear = ingredient.test(stack("othermod:diamond_gear", 1));
            if (gear) swapped++;
            grid.add(gear ? stack("othermod:diamond_gear", 1) : ingredient.isEmpty() ? ItemStack.EMPTY : ingredient.getItems()[0].copyWithCount(1));
        }
        var made = recipes.getRecipeFor(RecipeType.CRAFTING, CraftingInput.of(pattern.getWidth(), pattern.getHeight(), grid), level);
        test.assertTrue(swapped > 0 && made.isPresent() && made.get().id().equals(ours), "Their diamond gear fits our augment: " + swapped + ", " + made);

        for (var input : List.of("othermod:nickel_ore", "othermod:raw_nickel")) {
            var dust = recipes.getAllRecipesFor(MekanismRecipeTypes.TYPE_ENRICHING.get()).stream()
                    .filter(holder -> holder.value().getInput().testType(stack(input, 1))).toList();
            test.assertTrue(dust.size() == 1 && dust.getFirst().value().getOutputDefinition().getFirst().is(item("mekenthalpy:nickel_dust")),
                    input + " in Mekanism's Enrichment Chamber: " + dust);
        }
        test.succeed();
    }

    private static Job run(GameTestHelper test, int index, Block block, String input, int count, ItemStack die, String output, int amount) {
        var pos = new BlockPos(index % 3, 1 + index / 9, index / 3);
        test.setBlock(pos, block);
        TileEntityMekanism tile = test.getBlockEntity(pos);
        var slots = tile.getInventorySlots(null);
        slots.get(0).setStack(stack(input, count));
        if (die != null) slots.get(3).setStack(die);
        for (var container : tile.getEnergyContainers(null)) container.setEnergy(container.getMaxEnergy());
        return new Job(tile, item(input), item(output), amount);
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

        /** Raw nickel can give a bonus ingot. */
        private boolean done() {
            return count(input) == 0 && count(output) >= amount;
        }

        @Override
        public String toString() {
            return input + " left " + count(input) + ", " + output + " made " + count(output) + " of " + amount;
        }
    }
}
