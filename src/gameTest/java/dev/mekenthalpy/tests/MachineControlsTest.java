package dev.mekenthalpy.tests;

import dev.mekenthalpy.integration.mekanism.NativeProcessingExperience;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.SolidProcessorBlocks;
import dev.mekenthalpy.machine.SolidProcessorTile;
import dev.mekenthalpy.menu.MachineAugmentControl;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import mekanism.api.RelativeSide;
import mekanism.common.inventory.container.tile.MekanismTileContainer;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismContainerTypes;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.component.config.slot.InventorySlotInfo;
import mekanism.common.tile.machine.TileEntityEnergizedSmelter;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class MachineControlsTest {
    @GameTest(template = "phase2")
    @SuppressWarnings("removal")
    public static void bothMachineMenusClaimWholeExperienceOnceAndKeepFractions(GameTestHelper test) {
        var level = test.getLevel();
        var registries = level.registryAccess();
        var pressPos = new BlockPos(1, 1, 1);
        var smelterPos = pressPos.east();
        test.setBlock(pressPos, SolidProcessorBlocks.Variant.PRESS.block());
        test.setBlock(smelterPos, MekanismBlocks.ENERGIZED_SMELTER.get());
        SolidProcessorTile press = test.getBlockEntity(pressPos);
        TileEntityEnergizedSmelter smelter = test.getBlockEntity(smelterPos);
        var existing = press.saveWithoutMetadata(registries);
        existing.putInt("mekenthalpy_device_experience", 13);
        existing.putInt("mekenthalpy_device_experience_hundredths", 85);
        press.loadWithComponents(existing, registries);
        var smelterBalance = NativeProcessingExperience.find(smelter);
        test.assertTrue(smelterBalance != null, "The original Mekanism smelter must have a native balance");
        var payload = new CompoundTag();
        payload.putInt("hundredths", 725);
        smelterBalance.deserialize(payload, registries);

        var player = test.makeMockServerPlayerInLevel();
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        var pos = press.getBlockPos();
        player.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + 1.5);
        try {
            var pressMenu = new MekanismTileContainer<>(SolidProcessorBlocks.MENU, 29, player.getInventory(), press);
            player.containerMenu = pressMenu;
            test.assertTrue(!MachineAugmentControl.claimExperience(player, 30) && press.storedExperience() == 13,
                    "A request with a mismatched container cannot touch the ledger");
            test.assertTrue(MachineAugmentControl.claimExperience(player, 29) && player.totalExperience == 13,
                    "The MKE machine must settle the stored whole points through its own menu");
            test.assertTrue(!MachineAugmentControl.claimExperience(player, 29) && player.totalExperience == 13
                            && press.saveWithoutMetadata(registries).getInt("mekenthalpy_device_experience_hundredths") == 85,
                    "A second call must preserve the original fraction and award nothing");
            player.closeContainer();

            var nativeMenu = new MekanismTileContainer<>(MekanismContainerTypes.ENERGIZED_SMELTER, 31, player.getInventory(), smelter);
            player.containerMenu = nativeMenu;
            player.setPos(pos.getX() + 20, pos.getY(), pos.getZ());
            test.assertTrue(!MachineAugmentControl.claimExperience(player, 31) && smelterBalance.storedExperience() == 7,
                    "Distance checks apply even when the original menu is still selected server-side");
            player.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + 1.5);
            test.assertTrue(MachineAugmentControl.claimExperience(player, 31) && player.totalExperience == 20
                            && smelterBalance.serialize(registries).getInt("hundredths") == 25,
                    "The native machine uses the same entry point and leaves its own fractional experience");
            player.closeContainer();
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    @GameTest(template = "phase2")
    @SuppressWarnings("removal")
    public static void nativeSmelterCanInstallAndRecoverPartsInItsOwnMenu(GameTestHelper test) {
        var local = new BlockPos(1, 1, 1);
        test.setBlock(local, MekanismBlocks.ENERGIZED_SMELTER.get());
        TileEntityEnergizedSmelter tile = test.getBlockEntity(local);
        var player = test.makeMockServerPlayerInLevel();
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        var pos = tile.getBlockPos();
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 1.5);
        try {
            var menu = new MekanismTileContainer<>(MekanismContainerTypes.ENERGIZED_SMELTER, 23, player.getInventory(), tile);
            player.containerMenu = menu;
            test.assertTrue(((MachineAugmentControl.MenuView) menu).mekenthalpy$parts() != null,
                    "The real Mekanism menu must track the new window");
            menu.setCarried(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack());
            MachineAugmentControl.handle(player, new MachineAugmentControl.PartClick(22, 0, false));
            test.assertTrue(MachineUpgrades.component(tile).isEmpty() && menu.getCarried().getCount() == 1,
                    "A stale menu ID must not install an item");
            MachineAugmentControl.handle(player, new MachineAugmentControl.PartClick(23, 0, false));
            test.assertTrue(!MachineUpgrades.component(tile).isEmpty() && menu.getCarried().isEmpty(), "Install from the native cursor");
            menu.setCarried(EnthalpyItems.ENERGY_COIL_AUGMENT.toStack());
            MachineAugmentControl.handle(player, new MachineAugmentControl.PartClick(23, 1, false));
            test.assertTrue(!MachineUpgrades.augment(tile, 0).isEmpty() && menu.getCarried().isEmpty(), "Use the native menu for the augment too");
            player.setPos(pos.getX() + 30, pos.getY(), pos.getZ());
            MachineAugmentControl.handle(player, new MachineAugmentControl.PartClick(23, 1, false));
            test.assertTrue(!MachineUpgrades.augment(tile, 0).isEmpty() && menu.getCarried().isEmpty(),
                    "A player outside interaction range must not remove the part");
            player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 1.5);
            MachineAugmentControl.handle(player, new MachineAugmentControl.PartClick(23, 1, false));
            test.assertTrue(player.containerMenu == menu && menu.getCarried().is(EnthalpyItems.ENERGY_COIL_AUGMENT.get())
                    && MachineUpgrades.augment(tile, 0).isEmpty(), "Recovery returns the item to the same menu cursor");
            menu.setCarried(ItemStack.EMPTY);
            player.closeContainer();
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    @GameTest(template = "phase2", timeoutTicks = 70)
    @SuppressWarnings("removal")
    public static void pressSortingLeavesPaidAndSealedLinesUntouchedAndHonorsMolds(GameTestHelper test) {
        var local = new BlockPos(1, 1, 1);
        test.setBlock(local, SolidProcessorBlocks.Variant.ADVANCED_PRESSING.block());
        SolidProcessorTile tile = test.getBlockEntity(local);
        var items = tile.getConfig().getConfig(TransmissionType.ITEM);
        var inputs = ((InventorySlotInfo) items.getSlotInfo(DataType.INPUT)).getSlots();
        var outputs = ((InventorySlotInfo) items.getSlotInfo(DataType.OUTPUT)).getSlots();
        var mold = ((InventorySlotInfo) items.getSlotInfo(DataType.EXTRA)).getSlots().getFirst();
        test.assertTrue(inputs.size() == tile.lineCount() + 1 && inputs.getLast() == mold,
                "The shared mold must be accessible after the five production inputs");
        var lastLane = inputs.get(tile.lineCount() - 1);
        mold.setStack(EnthalpyItems.PACKING_3X3_DIE.toStack());
        var seal = EnthalpyItems.SLOT_SEAL.toStack();
        lastLane.setStack(seal.copy());
        inputs.getFirst().setStack(new ItemStack(Items.GOLD_INGOT, 9));
        tile.energy().setEnergy(20);
        test.runAfterDelay(3, () -> {
            test.assertTrue(tile.progressTicks(0) == 1 && tile.energy().getEnergy() == 0, "Start exactly one paid press tick");
            var player = test.makeMockServerPlayerInLevel();
            NetworkRegistry.configureMockConnection(player.connection.getConnection());
            var pos = tile.getBlockPos();
            player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 1.5);
            try {
                var menu = new MekanismTileContainer<>(SolidProcessorBlocks.FACTORY_MENU, 24, player.getInventory(), tile);
                player.containerMenu = menu;
                MachineAugmentControl.toggleSorting(player, 23);
                test.assertTrue(!tile.isSorting(), "A stale menu must not change sorting");
                MachineAugmentControl.toggleSorting(player, 24);
                test.assertTrue(tile.isSorting(), "The real factory menu must enable sorting");
                player.closeContainer();
            } finally {
                test.getLevel().getServer().getPlayerList().remove(player);
            }
            inputs.get(1).setStack(new ItemStack(Items.GOLD_INGOT, 18));
            var face = RelativeSide.BACK;
            items.setDataType(DataType.INPUT_OUTPUT, face);
            tile.getConfig().sideChanged(TransmissionType.ITEM, face);
            var port = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, pos, face.getDirection(tile.getDirection()));
            test.assertTrue(port != null && port.getSlots() == inputs.size() + outputs.size()
                    && port.extractItem(0, 1, true).isEmpty()
                    && ItemStack.matches(port.getStackInSlot(tile.lineCount()), mold.getStack())
                    && !port.insertItem(inputs.size(), new ItemStack(Items.GOLD_INGOT), true).isEmpty(),
                    "The two-way face exposes inputs and outputs without reversing their slot restrictions");
            test.runAfterDelay(3, () -> {
                test.assertTrue(tile.progressTicks(0) == 1 && inputs.getFirst().getCount() == 9
                                && inputs.get(1).getCount() == 9 && inputs.get(2).getCount() == 9 && inputs.get(3).isEmpty()
                                && ItemStack.matches(lastLane.getStack(), seal),
                        "Sort two complete nine-ingredient batches across idle lines and preserve the paid one");
                var registries = test.getLevel().registryAccess();
                tile.loadWithComponents(tile.saveWithoutMetadata(registries), registries);
                test.assertTrue(tile.isSorting() && tile.progressTicks(0) == 1, "Read back both the switch and paid work");
                tile.energy().setEnergy(1_180);
                test.runAfterDelay(29, () -> {
                    test.assertTrue(outputs.stream().mapToInt(slot -> slot.getStack().is(Items.GOLD_BLOCK) ? slot.getCount() : 0).sum() == 3
                            && tile.energy().getEnergy() == 0 && ItemStack.matches(lastLane.getStack(), seal)
                            && mold.getStack().is(EnthalpyItems.PACKING_3X3_DIE.get()),
                            "All three batches must produce once and use exactly the remaining energy");
                    test.succeed();
                });
            });
        });
    }

    @GameTest(template = "phase2")
    @SuppressWarnings("removal")
    public static void machineRecipesUnlockFromTheirActualComponents(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        try {
            var casing = new ItemStack(MekanismBlocks.STEEL_CASING.get());
            player.getInventory().setItem(0, casing);
            CriteriaTriggers.INVENTORY_CHANGED.trigger(player, player.getInventory(), casing);
            test.assertTrue(player.getRecipeBook().contains(id("mechanical_press"))
                    && !player.getRecipeBook().contains(id("reinforced_integral_component")), "Casing reveals machines but not later components");
            var invar = BuiltInRegistries.ITEM.get(id("invar_ingot")).getDefaultInstance();
            player.getInventory().setItem(0, invar);
            CriteriaTriggers.INVENTORY_CHANGED.trigger(player, player.getInventory(), invar);
            test.assertTrue(player.getRecipeBook().contains(id("hardened_integral_component")), "An invar ingot unlocks hardened");
            var hardened = EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack();
            player.getInventory().setItem(0, hardened);
            CriteriaTriggers.INVENTORY_CHANGED.trigger(player, player.getInventory(), hardened);
            test.assertTrue(player.getRecipeBook().contains(id("reinforced_integral_component"))
                    && !player.getRecipeBook().contains(id("resonant_integral_component")), "One component reveals only its next tier");
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    @GameTest(template = "phase2", batch = "recipeDiscovery")
    @SuppressWarnings("removal")
    public static void ordinaryRecipesUnlockFromInventoryChanges(GameTestHelper test) {
        var level = test.getLevel();
        var manager = level.getRecipeManager();
        var player = test.makeMockServerPlayerInLevel();
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        try {
            var inventory = player.getInventory();
            var dust = BuiltInRegistries.ITEM.get(id("silver_dust")).getDefaultInstance();
            inventory.setItem(0, dust);
            CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, dust);
            for (String method : java.util.List.of("smelting", "blasting")) {
                test.assertTrue(player.getRecipeBook().contains(id("foundation/silver/ingot_from_dust_" + method)), "Silver dust must unlock " + method);
            }
            test.assertTrue(!player.getRecipeBook().contains(id("bulk_ejection_augment")), "Unrelated parts stay locked");
            var pipe = BuiltInRegistries.ITEM.get(ResourceLocation.parse("mekanism:basic_logistical_transporter")).getDefaultInstance();
            inventory.setItem(0, pipe);
            CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, pipe);
            test.assertTrue(player.getRecipeBook().contains(id("bulk_ejection_augment")), "Transporter reveals bulk ejection");
            for (var item : BuiltInRegistries.ITEM) {
                var sample = item.getDefaultInstance();
                if (sample.isEmpty()) continue;
                inventory.setItem(0, sample);
                CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, sample);
            }
            for (var holder : manager.getRecipes()) {
                var recipe = holder.value();
                if (!holder.id().getNamespace().equals("mekenthalpy") || recipe.isSpecial()
                        || !BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType()).getNamespace().equals("minecraft")) continue;
                test.assertTrue(!recipe.isIncomplete(), "Recipe with no valid input was loaded: " + holder.id());
                test.assertTrue(player.getRecipeBook().contains(holder.id()), "Missing ingredient-based unlock: " + holder.id());
            }
            for (var entry : level.getServer().getAdvancements().getAllAdvancements()) {
                if (!entry.id().getNamespace().equals("mekenthalpy")) continue;
                for (var reward : entry.value().rewards().recipes()) {
                    test.assertTrue(manager.byKey(reward).isPresent(), "Unknown recipe reward in " + entry.id() + ": " + reward);
                }
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("mekenthalpy", path);
    }
}
