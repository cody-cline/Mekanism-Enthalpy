package dev.mekenthalpy.tests;

import dev.mekenthalpy.machine.RockMelterBlocks;
import dev.mekenthalpy.machine.RockMelterTile;
import dev.mekenthalpy.menu.RockMelterMenu;
import dev.mekenthalpy.recipe.AdaptiveMetalworkingRecipes;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpyforgeboundqa")
@PrefixGameTestTemplate(false)
public final class AdaptiveMetalworkingTest {
    private static final String PREFIX = "adaptive/metalworks/";
    private static final String PROVIDER = "productivemetalworks";

    @GameTest(template = "phase2", batch = "adaptiveMetalworking", timeoutTicks = 360)
    public static void nativeIronMeltsAtItsOwnCost(GameTestHelper test) {
        var manager = test.getLevel().getRecipeManager();
        var melting = AdaptiveMetalworkingRecipes.melting(manager);
        if (!ModList.get().isLoaded(PROVIDER)) {
            test.assertTrue(melting.stream().noneMatch(holder -> holder.id().getPath().startsWith(PREFIX)),
                    "Foreign recipes must be optional");
            test.succeed();
            return;
        }
        test.assertTrue(melting.stream().anyMatch(holder -> holder.id().getPath().equals(PREFIX + "melting/productivemetalworks/melting/ingots/iron"))
                        && melting.stream().noneMatch(holder -> holder.id().getPath().endsWith("/melting/glass")
                                || holder.id().getPath().endsWith("/multiple_liquids") || holder.id().getPath().endsWith("/controlled_temperature")),
                "Import ordinary single-fluid melting and keep thermal or multi-fluid conditions intact");

        var start = new BlockPos(3, 1, 1);
        test.setBlock(start, RockMelterBlocks.Variant.MACHINE.block());
        RockMelterTile melter = test.getBlockEntity(start);
        if (ModList.get().isLoaded("forgebound")) {
            chooseMetalworks(test, melter);
        }
        melter.getInventorySlots(null).get(1).setStack(new ItemStack(Items.IRON_INGOT));
        melter.energy().setEnergy(8_000);

        test.succeedWhen(() -> test.assertTrue(FluidStack.matches(melter.outputTank(0).getFluid(), fluid("molten_iron", 90))
                        && melter.getInventorySlots(null).get(1).isEmpty() && melter.energy().getEnergy() == 0,
                "One ingot must melt into the provider's own 90 mB for its full cost: " + melter.outputTank(0).getFluid()));
    }

    @GameTest(template = "phase2", batch = "adaptiveMetalworking", timeoutTicks = 245)
    public static void meltingSourceChoiceAffectsOnlyNewBatchesAndSurvivesAnUpgrade(GameTestHelper test) {
        if (!ModList.get().isLoaded("forgebound") || !ModList.get().isLoaded(PROVIDER)) {
            test.succeed();
            return;
        }
        var level = test.getLevel();
        var pos = new BlockPos(1, 1, 1);
        test.setBlock(pos, RockMelterBlocks.Variant.MACHINE.block());
        RockMelterTile machine = test.getBlockEntity(pos);
        machine.getInventorySlots(null).get(1).setStack(new ItemStack(Items.IRON_INGOT, 2));
        machine.energy().setEnergy(250);
        test.runAfterDelay(9, () -> {
            test.assertTrue(machine.progressTicks(0) == 5 && machine.energy().getEnergy() == 0
                            && !machine.prefersMetalworks(), "The original Forgebound priority must pay the first five ticks");
            chooseMetalworks(test, machine);
            var saved = machine.saveWithFullMetadata(level.registryAccess());
            var restored = (RockMelterTile) BlockEntity.loadStatic(machine.getBlockPos(), machine.getBlockState(), saved, level.registryAccess());
            test.assertTrue(restored != null && restored.prefersMetalworks() && restored.progressTicks(0) == 5,
                    "Read back the explicit source choice and the existing batch");
            var carried = new ItemStack(machine.getBlockState().getBlock());
            carried.applyComponents(restored.collectComponents());
            var upgrade = restored.getUpgradeData(level.registryAccess());
            test.setBlock(pos, RockMelterBlocks.Variant.BASIC.block());
            RockMelterTile factory = test.getBlockEntity(pos);
            factory.applyComponentsFromItemStack(carried);
            test.assertTrue(factory.prefersMetalworks(), "The source preference must also be carried by a machine item");
            factory.parseUpgradeData(level.registryAccess(), upgrade);
            test.assertTrue(factory.prefersMetalworks() && factory.progressTicks(0) == 5,
                    "Migrating to a three-line factory must preserve both the current batch and the new preference");
            factory.energy().setEnergy(2_500);
            test.runAfterDelay(55, () -> {
                var output = factory.outputPort();
                var forgeboundIron = new FluidStack(BuiltInRegistries.FLUID.get(ResourceLocation.parse("forgebound:molten_iron")), 144);
                test.assertTrue(FluidStack.matches(output.getFluid(), forgeboundIron) && factory.energy().getEnergy() == 0
                                && factory.getInventorySlots(null).get(1).getCount() == 1,
                        "Only the original paid iron should finish as 144 mB of Forgebound liquid");
                output.extract(144, Action.EXECUTE, AutomationType.INTERNAL);
                factory.energy().setEnergy(8_000);
                test.runAfterDelay(108, () -> {
                    test.assertTrue(FluidStack.matches(output.getFluid(), fluid("molten_iron", 90))
                                    && factory.energy().getEnergy() == 0 && factory.getInventorySlots(null).get(1).isEmpty(),
                            "The next ingot must pay the full Productive Metalworks cost and produce its own 90 mB");
                    test.succeed();
                });
            });
        });
    }

    private static void chooseMetalworks(GameTestHelper test, RockMelterTile tile) {
        var player = FakePlayerFactory.getMinecraft(test.getLevel());
        var pos = tile.getBlockPos();
        player.setPos(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 1.5);
        var menu = new RockMelterMenu(RockMelterBlocks.MENU, 1, player.getInventory(), tile);
        player.containerMenu = menu;
        try {
            test.assertTrue(tile.canChooseMeltingSource() && menu.clickMenuButton(player, RockMelterMenu.TOGGLE_SOURCE)
                            && tile.prefersMetalworks(),
                    "The actual menu's source button must select Productive Metalworks");
        } finally {
            player.containerMenu = player.inventoryMenu;
        }
    }

    private static FluidStack fluid(String path, int amount) {
        return new FluidStack(BuiltInRegistries.FLUID.getOptional(id(path)).orElseThrow(), amount);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(PROVIDER, path);
    }
}
