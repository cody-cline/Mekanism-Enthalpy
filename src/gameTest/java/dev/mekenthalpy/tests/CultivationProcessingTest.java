package dev.mekenthalpy.tests;

import dev.mekenthalpy.crop.CultivationBlocks;
import dev.mekenthalpy.item.CultivationItems;
import dev.mekenthalpy.machine.SolidProcessorBlocks.Variant;
import dev.mekenthalpy.machine.SolidProcessorTile;
import java.util.List;
import mekanism.api.RelativeSide;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class CultivationProcessingTest {
    private static final BlockPos SITE = new BlockPos(1, 1, 1);

    @GameTest(template = "phase2", timeoutTicks = 105)
    public static void bottlesAreSpentOnceAndSharedWithThePressFactory(GameTestHelper test) {
        test.setBlock(SITE, Variant.BASIC_PRESSING.block());
        SolidProcessorTile press = test.getBlockEntity(SITE);
        var level = test.getLevel();
        var facing = press.getDirection();
        var input = level.getCapability(Capabilities.ItemHandler.BLOCK, press.getBlockPos(), RelativeSide.LEFT.getDirection(facing));
        var bottles = level.getCapability(Capabilities.ItemHandler.BLOCK, press.getBlockPos(), RelativeSide.RIGHT.getDirection(facing));
        var output = level.getCapability(Capabilities.ItemHandler.BLOCK, press.getBlockPos(), RelativeSide.FRONT.getDirection(facing));
        var energy = level.getCapability(Capabilities.EnergyStorage.BLOCK, press.getBlockPos(), Direction.UP);
        for (int line = 0; line < 3; line++) {
            test.assertTrue(input.insertItem(line, new ItemStack(Items.SWEET_BERRIES, 3), false).isEmpty(),
                    "Each line must accept exactly one berry dose");
        }
        test.assertTrue(bottles.insertItem(0, new ItemStack(Items.GLASS_BOTTLE), false).isEmpty()
                && energy.receiveEnergy(1920, false) == 1920, "The factory must accept one bottle and the three prospective FE doses");
        test.runAfterDelay(45, () -> {
            int completed = 0;
            for (int line = 0; line < 3; line++) {
                if (output.getStackInSlot(line).is(Items.HONEY_BOTTLE)) {
                    completed++;
                }
            }
            test.assertTrue(completed == 1 && bottles.getStackInSlot(0).isEmpty() && press.energy().getEnergy() == 3200,
                    "Three lanes may consume the shared bottle only once and charge one batch");
            test.assertTrue(bottles.insertItem(0, new ItemStack(Items.GLASS_BOTTLE, 2), false).isEmpty(), "Supply the other two containers");
            test.runAfterDelay(45, () -> {
                for (int line = 0; line < 3; line++) {
                    test.assertTrue(input.getStackInSlot(line).isEmpty()
                                    && ItemStack.matches(output.extractItem(line, 1, false), new ItemStack(Items.HONEY_BOTTLE)),
                            "Each order must return its own filled bottle");
                }
                test.assertTrue(bottles.getStackInSlot(0).isEmpty() && press.energy().getEnergy() == 0,
                        "Three containers and exactly 4800 J must be accounted for");
                test.succeed();
            });
        });
    }

    @GameTest(template = "phase2")
    public static void everyMushroomRecipeLoadsAndSmeltsOneSporeIntoOneResource(GameTestHelper test) {
        var level = test.getLevel();
        var recipes = level.getRecipeManager();
        for (var mushroom : CultivationBlocks.Mushroom.values()) {
            assertRecipe(test, "cultivation/" + mushroom.id + "_spores");
            assertRecipe(test, "centrifuging/cultivation/" + mushroom.id + "_to_resource");
            var spores = new SingleRecipeInput(CultivationItems.spores(mushroom).toStack());
            var smelt = recipes.getRecipeFor(RecipeType.SMELTING, spores, level).orElseThrow();
            test.assertTrue(smelt.id().equals(CultivationBlocks.id("cultivation/" + mushroom.id + "_to_resource_smelting"))
                            && smelt.value().assemble(spores, level.registryAccess()).getCount() == 1,
                    "Furnace must consume a single spore for one resource");
        }
        test.succeed();
    }

    @GameTest(template = "phase2", timeoutTicks = 100)
    public static void centrifugingSpendsEachSporeForOneMatchingResource(GameTestHelper test) {
        var variants = CultivationBlocks.Mushroom.values();
        var resources = List.of(Items.GLOWSTONE_DUST, Items.GUNPOWDER, Items.REDSTONE, Items.SLIME_BALL);
        var machines = new java.util.ArrayList<SolidProcessorTile>();
        for (int i = 0; i < variants.length; i++) {
            var at = new BlockPos(i % 2 * 2, 1, i / 2 * 2);
            test.setBlock(at, Variant.CENTRIFUGE.block());
            SolidProcessorTile tile = test.getBlockEntity(at);
            machines.add(tile);
            tile.getInventorySlots(null).getFirst().setStack(CultivationItems.spores(variants[i]).toStack());
            tile.energy().setEnergy(4_000);
        }
        test.runAfterDelay(85, () -> {
            for (int i = 0; i < variants.length; i++) {
                var tile = machines.get(i);
                var slots = tile.getInventorySlots(null);
                test.assertTrue(slots.getFirst().isEmpty() && ItemStack.matches(slots.get(1).getStack(), new ItemStack(resources.get(i)))
                                && slots.get(2).isEmpty() && tile.energy().getEnergy() == 0,
                        "Every spore must spend its dose and yield exactly its own resource: " + variants[i].id);
            }
            test.succeed();
        });
    }

    private static void assertRecipe(GameTestHelper test, String path) {
        test.assertTrue(test.getLevel().getRecipeManager().byKey(CultivationBlocks.id(path)).isPresent(),
                "Missing common agriculture recipe: " + path);
    }
}
