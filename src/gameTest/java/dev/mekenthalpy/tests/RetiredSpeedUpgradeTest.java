package dev.mekenthalpy.tests;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import mekanism.api.Upgrade;
import mekanism.api.security.SecurityMode;
import mekanism.common.attachments.component.UpgradeAware;
import mekanism.common.content.blocktype.FactoryType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismCreativeTabs;
import mekanism.common.registries.MekanismDataComponents;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tier.FactoryTier;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.factory.TileEntityFactory;
import mekanism.common.tile.machine.TileEntityChemicalInfuser;
import mekanism.common.tile.prefab.TileEntityProgressMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Mekanism's Speed upgrade does nothing, cannot be installed, and comes back from machines that already had it. */
@GameTestHolder("mekenthalpyboostqa")
@PrefixGameTestTemplate(false)
public final class RetiredSpeedUpgradeTest {
    private static final BlockPos POS = new BlockPos(1, 1, 1);
    /** Eight installed, two in the input slot and three in the output slot. */
    private static final int ALL_SPEED = 13;

    @GameTest(template = "phase2", batch = "retiredSpeedReturn")
    public static void openingAnOldMachineReturnsSpeedOnceAndKeepsEnergy(GameTestHelper test) throws ReflectiveOperationException {
        var player = InnovationEquipmentTest.player(test);
        var guest = InnovationEquipmentTest.player(test);
        try {
            // The importer only ever took Speed, so its supported set is now empty.
            for (ItemLike block : List.of(MekanismBlocks.CRUSHER, MekanismBlocks.CHEMICAL_INFUSER, MekanismBlocks.QIO_IMPORTER)) {
                player.getInventory().clearContent();
                var tile = reload(test, place(test, player, withOldUpgrades(block)));
                var name = tile.getBlockState().getBlock().getDescriptionId();
                requireBaseSpeed(test, tile, name + " on load");
                test.assertTrue(!tile.getSupportedUpgrade().contains(Upgrade.SPEED) && tile.getComponent().addUpgrades(Upgrade.SPEED, 1) == 0, "Speed cannot be installed: " + name);
                test.assertTrue(stored(tile, Upgrade.SPEED) == 8 && stored(tile, Upgrade.ENERGY) == 4, "Old counts survive placing, saving and loading: " + name);

                tile.setOwnerUUID(player.getUUID());
                tile.getSecurity().setMode(SecurityMode.PRIVATE);
                test.assertTrue(tile.openGui(guest) == InteractionResult.FAIL && speedItems(guest) == 0 && stored(tile, Upgrade.SPEED) == 8, "A stranger takes nothing: " + name);

                for (int visit = 0; visit < 2; visit++) {
                    test.assertTrue(tile.openGui(player).consumesAction(), "Open " + name);
                    player.closeContainer();
                    test.assertTrue(speedItems(player) == ALL_SPEED, "Return each Speed upgrade exactly once: " + name + " got " + speedItems(player));
                    tile = reload(test, tile);
                    test.assertTrue(stored(tile, Upgrade.SPEED) == 0 && stored(tile, Upgrade.ENERGY) == 4 && tile.getComponent().getUpgradeSlot().isEmpty()
                            && tile.getComponent().getUpgradeOutputSlot().isEmpty(), "Only Speed leaves the machine: " + name);
                    requireBaseSpeed(test, tile, name + " after the return");
                }
            }
            test.succeed();
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
            test.getLevel().getServer().getPlayerList().remove(guest);
        }
    }

    @GameTest(template = "phase2", batch = "retiredSpeedDrop")
    public static void fullInventoryDropsReturnedSpeedAtThePlayersFeet(GameTestHelper test) {
        var player = InnovationEquipmentTest.player(test);
        try {
            var tile = place(test, player, withOldUpgrades(MekanismBlocks.CRUSHER));
            for (int slot = 0; slot < player.getInventory().items.size(); slot++) player.getInventory().items.set(slot, new ItemStack(Items.DIRT, 64));
            test.assertTrue(tile.openGui(player).consumesAction(), "Open the crusher");
            var dropped = test.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(1), item -> item.getItem().is(MekanismItems.SPEED_UPGRADE.get()));
            test.assertTrue(speedItems(player) == 0 && dropped.stream().mapToInt(item -> item.getItem().getCount()).sum() == ALL_SPEED, "Drop every upgrade that does not fit");
            test.assertTrue(stored(tile, Upgrade.SPEED) == 0 && stored(tile, Upgrade.ENERGY) == 4, "Energy stays installed");
            dropped.forEach(ItemEntity::discard);
            test.succeed();
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "phase2", batch = "retiredSpeedCrafting")
    public static void carriedMachineWithOldSpeedCraftsIntoAFactory(GameTestHelper test) throws ReflectiveOperationException {
        var player = InnovationEquipmentTest.player(test);
        try {
            var world = test.getLevel();
            var recipe = (CraftingRecipe) world.getRecipeManager().byKey(ResourceLocation.parse("mekanism:factory/basic/crushing")).orElseThrow().value();
            var ingredients = new ArrayList<ItemStack>();
            for (var ingredient : recipe.getIngredients()) ingredients.add(ingredient.getItems()[0].copy());
            ingredients.set(4, withOldUpgrades(MekanismBlocks.CRUSHER));
            var input = CraftingInput.of(3, 3, ingredients);
            var crafted = recipe.assemble(input, world.registryAccess());
            test.assertTrue(recipe.matches(input, world) && crafted.is(MekanismBlocks.getFactory(FactoryTier.BASIC, FactoryType.CRUSHING).asItem()), "Craft the old machine into a factory");
            var factory = (TileEntityFactory<?>) place(test, player, crafted);
            requireBaseSpeed(test, factory, "crafted factory");
            test.assertTrue(factory.getComponent().getUpgrades(Upgrade.ENERGY) == 4 && factory.openGui(player).consumesAction()
                    && speedItems(player) == ALL_SPEED && stored(factory, Upgrade.SPEED) == 0 && stored(factory, Upgrade.ENERGY) == 4, "The factory keeps Energy and returns Speed");
            test.succeed();
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "phase2", batch = "retiredSpeedCreative")
    public static void creativeTabHidesOnlySpeed(GameTestHelper test) {
        var tab = MekanismCreativeTabs.MEKANISM.get();
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(test.getLevel().enabledFeatures(), true, test.getLevel().registryAccess()));
        test.assertTrue(!tab.contains(MekanismItems.SPEED_UPGRADE.asStack()) && tab.contains(MekanismItems.ENERGY_UPGRADE.asStack()), "Hide Speed and keep Energy");
        test.succeed();
    }

    private static ItemStack withOldUpgrades(ItemLike block) {
        var stack = new ItemStack(block);
        stack.set(MekanismDataComponents.UPGRADES, new UpgradeAware(new EnumMap<>(Map.of(Upgrade.SPEED, 8, Upgrade.ENERGY, 4)),
                MekanismItems.SPEED_UPGRADE.asStack(2), MekanismItems.SPEED_UPGRADE.asStack(3)));
        return stack;
    }

    private static TileEntityMekanism place(GameTestHelper test, ServerPlayer player, ItemStack stack) {
        test.setBlock(POS, Blocks.AIR);
        return (TileEntityMekanism) NativeStorageHoldingTest.place(test, player, test.absolutePos(POS), stack);
    }

    private static TileEntityMekanism reload(GameTestHelper test, TileEntityMekanism tile) {
        var level = test.getLevel();
        var restored = (TileEntityMekanism) BlockEntity.loadStatic(tile.getBlockPos(), tile.getBlockState(), tile.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
        level.setBlockEntity(restored);
        return restored;
    }

    /** What the machine would save, unlike the live count, which reads zero for Speed. */
    private static int stored(TileEntityMekanism tile, Upgrade upgrade) {
        return tile.collectComponents().get(MekanismDataComponents.UPGRADES.get()).getUpgradeCount(upgrade);
    }

    private static int speedItems(ServerPlayer player) {
        return player.getInventory().countItem(MekanismItems.SPEED_UPGRADE.get());
    }

    private static void requireBaseSpeed(GameTestHelper test, TileEntityMekanism tile, String when) throws ReflectiveOperationException {
        tile.recalculateUpgrades(Upgrade.SPEED);
        if (tile instanceof TileEntityProgressMachine<?> machine) {
            test.assertTrue(machine.getTicksRequired() == 200, "Base time: " + when);
        } else if (tile instanceof TileEntityFactory<?> factory) {
            test.assertTrue(factory.getTicksRequired() == 200, "Base time: " + when);
        } else if (tile instanceof TileEntityChemicalInfuser) {
            var operations = TileEntityChemicalInfuser.class.getDeclaredField("baselineMaxOperations");
            operations.setAccessible(true);
            test.assertTrue(operations.getInt(tile) == 1, "Base operations: " + when);
        }
    }
}
