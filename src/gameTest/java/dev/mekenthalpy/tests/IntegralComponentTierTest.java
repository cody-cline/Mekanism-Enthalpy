package dev.mekenthalpy.tests;

import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.OrganicInfuserBlocks.Variant;
import dev.mekenthalpy.machine.OrganicInfuserTile;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import dev.mekenthalpy.upgrade.MachineUpgrades.InstallResult;
import java.util.List;
import java.util.Map;
import mekanism.api.Action;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class IntegralComponentTierTest {
    @GameTest(template = "phase2", timeoutTicks = 40)
    public static void theFiveComponentTiersKeepRecipesSlotsAndExistingAugments(GameTestHelper test) {
        var level = test.getLevel();
        var tiers = List.of(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.get(), EnthalpyItems.REINFORCED_INTEGRAL_COMPONENT.get(),
                EnthalpyItems.RESONANT_INTEGRAL_COMPONENT.get(), EnthalpyItems.DRAGONSTEEL_INTEGRAL_COMPONENT.get(),
                EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT.get());
        int[] energyNumerators = {3, 4, 6, 8, 12};
        assertRecipe(test, tiers.get(1), "ESEQHQESE", tiers.get(0), Map.of('E', "mekenthalpy:electrum_ingot",
                'S', "mekenthalpy:signalum_gear", 'Q', "minecraft:quartz"));
        assertRecipe(test, tiers.get(2), "ELEGHGELE", tiers.get(1), Map.of('E', "mekenthalpy:enderium_ingot",
                'L', "mekenthalpy:lumium_gear", 'G', "mekenthalpy:enderium_glass"));

        var pos = new BlockPos(1, 1, 1);
        test.setBlock(pos, Variant.MACHINE.block());
        OrganicInfuserTile tile = test.getBlockEntity(pos);
        var buffer = tile.energy();
        long base = buffer.getMaxEnergy();
        var coil = EnthalpyItems.ENERGY_COIL_AUGMENT.get();
        for (int i = 0; i < tiers.size(); i++) {
            if (i > 0) {
                test.assertTrue(ItemStack.matches(MachineUpgrades.removeComponent(tile), new ItemStack(tiers.get(i - 1)))
                                && MachineUpgrades.stats(tile).activeAugmentMask() == 0
                                && MachineUpgrades.augment(tile, 0).is(coil),
                        "Removing the current component must return one item and keep the existing augment recoverable");
            }
            var component = new ItemStack(tiers.get(i), 2);
            test.assertTrue(MachineUpgrades.installComponent(tile, component) == InstallResult.INSTALLED && component.getCount() == 1,
                    "Installation must consume one of the actual component items");
            if (i == 0) {
                test.assertTrue(MachineUpgrades.installAugment(tile, 0, new ItemStack(coil)) == InstallResult.INSTALLED,
                        "The oldest tier must accept its original lower requirement");
            }
            var stats = MachineUpgrades.stats(tile);
            test.assertTrue(stats.slots() == i + 1 && stats.activeAugmentMask() == 1
                            // The server config stops at sixteen times the capacity.
                            && buffer.getMaxEnergy() == base * Math.min(energyNumerators[i] * 2, 16),
                    "Incorrect capacity, slots, or inherited effect at tier " + (i + 1));
        }
        test.assertTrue(MachineUpgrades.installAugment(tile, 4, EnthalpyItems.SEED_RECOVERY_AUGMENT.toStack()) == InstallResult.INSTALLED
                        && MachineUpgrades.stats(tile).activeAugmentMask() == 17,
                "The highest tier must expose its fifth slot for an existing specialist augment");
        buffer.setEnergy(base * 10);
        var saved = tile.saveWithFullMetadata(level.registryAccess());
        var reloaded = (OrganicInfuserTile) BlockEntity.loadStatic(tile.getBlockPos(), tile.getBlockState(), saved, level.registryAccess());
        level.setBlockEntity(reloaded);
        test.assertTrue(reloaded.energy().getEnergy() == base * 10 && MachineUpgrades.stats(reloaded).activeAugmentMask() == 17
                        && MachineUpgrades.component(reloaded).is(tiers.getLast()),
                "The highest component, both augments and over-base storage must round-trip through block entity NBT");
        MachineUpgrades.removeComponent(reloaded);
        test.assertTrue(MachineUpgrades.installComponent(reloaded, new ItemStack(tiers.getFirst())) == InstallResult.INSTALLED
                        && MachineUpgrades.stats(reloaded).activeAugmentMask() == 1
                        && MachineUpgrades.augment(reloaded, 4).is(EnthalpyItems.SEED_RECOVERY_AUGMENT.get())
                        && reloaded.energy().getEnergy() == base * 10 && reloaded.energy().getNeeded() == 0
                        && reloaded.insertEnergy(1, null, Action.SIMULATE) == 1,
                "Downgrading must keep stored energy and inactive parts without allowing new over-capacity insertion");

        var nativePos = new BlockPos(3, 1, 1);
        test.setBlock(nativePos, MekanismBlocks.ENERGIZED_SMELTER.get());
        TileEntityMekanism nativeSmelter = test.getBlockEntity(nativePos);
        var nativeBuffer = nativeSmelter.getEnergyContainers(null).getFirst();
        long nativeBase = nativeBuffer.getMaxEnergy();
        test.assertTrue(MachineUpgrades.installComponent(nativeSmelter, new ItemStack(tiers.get(2))) == InstallResult.INSTALLED
                        && MachineUpgrades.installAugment(nativeSmelter, 2, new ItemStack(coil)) == InstallResult.INSTALLED
                        && nativeBuffer.getMaxEnergy() == nativeBase * 3 * 4 && MachineUpgrades.stats(nativeSmelter).activeAugmentMask() == 4,
                "The actual Mekanism smelter must inherit its supported machine list and use the data-driven slots");
        test.succeed();
    }

    @GameTest(template = "phase2", timeoutTicks = 145)
    public static void integralTierAndPaidBatchSurviveIndependentFactoryConversion(GameTestHelper test) {
        var pos = new BlockPos(1, 1, 1);
        var level = test.getLevel();
        test.setBlock(pos, Variant.MACHINE.block());
        OrganicInfuserTile single = test.getBlockEntity(pos);
        test.assertTrue(MachineUpgrades.installComponent(single, EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT.toStack()) == InstallResult.INSTALLED
                        && MachineUpgrades.installAugment(single, 0, EnthalpyItems.ENERGY_COIL_AUGMENT.toStack()) == InstallResult.INSTALLED
                        && MachineUpgrades.installAugment(single, 4, EnthalpyItems.SEED_RECOVERY_AUGMENT.toStack()) == InstallResult.INSTALLED,
                "The highest component must accept both existing augments before factory conversion");
        single.getInventorySlots(null).getFirst().setStack(new ItemStack(Items.WHEAT_SEEDS));
        single.getInventorySlots(null).get(1).setStack(new ItemStack(Items.BONE_MEAL));
        single.liquid().setStack(new FluidStack(Fluids.WATER, 250));
        single.energy().setEnergy(300);
        test.runAfterDelay(14, () -> {
            test.assertTrue(single.progressTicks() == 10 && single.energy().getEnergy() == 0,
                    "The original machine must pay exactly ten ticks");
            var player = test.makeMockServerPlayerInLevel();
            NetworkRegistry.configureMockConnection(player.connection.getConnection());
            OrganicInfuserTile factory;
            try {
                var absolute = single.getBlockPos();
                player.setPos(absolute.getX() + 0.5, absolute.getY(), absolute.getZ() + 2);
                factory = OrganicInfuserIntegrationTest.upgrade(test, player, single, MekanismItems.BASIC_TIER_INSTALLER.get(), Variant.BASIC);
            } finally {
                level.getServer().getPlayerList().remove(player);
            }
            var stats = MachineUpgrades.stats(factory);
            test.assertTrue(factory.lineCount() == 3 && stats.slots() == 5 && stats.activeAugmentMask() == 17
                            && MachineUpgrades.component(factory).is(EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT.get())
                            && factory.progressTicks(0) == 10 && factory.liquid(0).getFluidAmount() == 250,
                    "The production line count and component sockets must remain independent through the actual installer");
            factory.energy().setEnergy(2_100);
            test.runAfterDelay(79, () -> {
                var slots = factory.getInventorySlots(null);
                test.assertTrue(slots.getFirst().getStack().is(Items.WHEAT_SEEDS) && slots.get(1).isEmpty()
                                && ItemStack.matches(slots.get(2).getStack(), new ItemStack(Items.WHEAT))
                                && factory.energy().getEnergy() == 0 && factory.liquid(0).isEmpty(),
                        "The migrated batch must consume the precise remaining energy and recover its original seed");
                test.succeed();
            });
        });
    }

    private static void assertRecipe(GameTestHelper test, Item expected, String pattern, Item old, Map<Character, String> ingredients) {
        var level = test.getLevel();
        var inputs = pattern.chars().mapToObj(key -> {
            if (key == 'H') {
                return new ItemStack(old);
            }
            var id = ResourceLocation.parse(ingredients.get((char) key));
            return new ItemStack(BuiltInRegistries.ITEM.getOptional(id).orElseThrow());
        }).toList();
        var grid = CraftingInput.of(3, 3, inputs);
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level).orElseThrow().value();
        test.assertTrue(ItemStack.matches(recipe.assemble(grid, level.registryAccess()), new ItemStack(expected)),
                "Incorrect native crafting result for " + expected);
    }
}
