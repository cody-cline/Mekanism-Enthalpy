package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.fluid.EnthalpyFluids;
import dev.mekenthalpy.fluid.PotionFluid;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.EnthalpyConfigurableTile;
import dev.mekenthalpy.machine.FluidTransposerBlocks;
import dev.mekenthalpy.machine.FluidTransposerTile;
import dev.mekenthalpy.machine.InductionReclaimerBlocks;
import dev.mekenthalpy.machine.InductionReclaimerTile;
import dev.mekenthalpy.machine.OrganicInfuserBlocks;
import dev.mekenthalpy.machine.RockMelterBlocks;
import dev.mekenthalpy.machine.RockMelterTile;
import dev.mekenthalpy.machine.SolidProcessorBlocks;
import dev.mekenthalpy.machine.SolidProcessorTile;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import mekanism.api.RelativeSide;
import mekanism.api.Upgrade;
import mekanism.api.security.SecurityMode;
import mekanism.common.attachments.containers.item.AttachedItems;
import mekanism.common.block.attribute.Attribute;
import mekanism.common.block.attribute.AttributeUpgradeable;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.recipe.upgrade.MekanismShapedRecipe;
import mekanism.common.registries.MekanismDataComponents;
import mekanism.common.registries.MekanismFluids;
import mekanism.common.tier.FactoryTier;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.component.config.slot.InventorySlotInfo;
import mekanism.common.util.WorldUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class FactoryCraftingTest {
    private static final List<FactoryTier> TIERS = List.of(FactoryTier.BASIC, FactoryTier.ADVANCED, FactoryTier.ELITE, FactoryTier.ULTIMATE);

    @GameTest(template = "phase2", timeoutTicks = 40)
    public static void everyFactoryMatchesItsNativeUpgradeAndUnlocks(GameTestHelper test) {
        var level = test.getLevel();
        var recipes = level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING);
        int checked = 0;
        for (var holder : recipes) {
            var id = holder.id();
            if (!id.getNamespace().equals(Enthalpy.MOD_ID) || !id.getPath().startsWith("factory/")) {
                continue;
            }
            var stage = id.getPath().split("/")[1];
            var tier = TIERS.stream().filter(value -> value.name().equalsIgnoreCase(stage)).findFirst().orElseThrow();
            var recipe = holder.value();
            test.assertTrue(recipe instanceof MekanismShapedRecipe, "Use the native factory recipe serializer for " + id);
            var previous = recipe.getIngredients().get(4).getItems()[0];
            var grid = CraftingInput.of(3, 3, ingredients(tier, previous));
            var found = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level).orElseThrow();
            var result = recipe.assemble(grid, level.registryAccess());
            var priorBlock = ((BlockItem) previous.getItem()).getBlock();
            var upgrade = Attribute.getOrThrow(priorBlock.defaultBlockState(), AttributeUpgradeable.class);
            var upgraded = upgrade.upgradeResult(priorBlock.defaultBlockState(), tier.getBaseTier()).getBlock();
            test.assertTrue(found.id().equals(id) && ItemStack.matches(result, new ItemStack(upgraded)),
                    "The installed recipe must match precisely the stock tier installer target for " + id);
            test.assertTrue(level.getServer().getAdvancements().get(ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, "recipes/" + id.getPath())) != null,
                    "The recipe book must have an unlock for " + id);
            checked++;
        }
        test.assertTrue(checked == 36 && level.getRecipeManager().byKey(ResourceLocation.parse("mekanism:factory/basic/smelting")).isPresent(),
                "All 9 lines of MKE factory recipes and the stock Mekanism recipes must load together");
        LogUtils.getLogger().info("MKE_FACTORY_CRAFT_CATALOGUE_OK {} workbench recipes and unlocks", checked);
        test.succeed();
    }

    @GameTest(template = "phase2", timeoutTicks = 40)
    @SuppressWarnings("removal")
    public static void craftedFactoriesRestoreTheirCarriedStores(GameTestHelper test) {
        var level = test.getLevel();
        var relative = new BlockPos(1, 1, 1);
        var pos = test.absolutePos(relative);
        var table = pos.east(2);
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(table, Blocks.CRAFTING_TABLE.defaultBlockState());
        var player = test.makeMockServerPlayerInLevel();
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2);
        try {
            test.setBlock(relative, FluidTransposerBlocks.BLOCK.get());
            FluidTransposerTile machine = test.getBlockEntity(relative);
            machine.setOwnerUUID(player.getUUID());
            machine.getSecurity().setMode(SecurityMode.PRIVATE);
            machine.getConfig().getConfig(TransmissionType.FLUID).setDataType(DataType.OUTPUT, RelativeSide.TOP);
            machine.getComponent().addUpgrades(Upgrade.MUFFLING, 1);
            test.assertTrue(MachineUpgrades.installComponent(machine, EnthalpyItems.REINFORCED_INTEGRAL_COMPONENT.toStack())
                            == MachineUpgrades.InstallResult.INSTALLED
                            && MachineUpgrades.installAugment(machine, 0, EnthalpyItems.ENERGY_COIL_AUGMENT.toStack())
                            == MachineUpgrades.InstallResult.INSTALLED, "The source machine must contain both parts");
            machine.energy().setEnergy(30_000);
            machine.inputTank(0).setStack(MekanismFluids.BRINE.asStack(7_000));
            machine.outputTank(0).setStack(EnthalpyFluids.HONEY.asStack(213));
            TIERS.forEach(tier -> {
                var source = (FluidTransposerTile) level.getBlockEntity(pos);
                source.getInventorySlots(null).get(1).setStack(new ItemStack(Items.IRON_NUGGET, 9));
                int priorLanes = source.lineCount();
                if (priorLanes > 1) {
                    source.getInventorySlots(RelativeSide.FRONT.getDirection(source.getDirection())).getLast()
                            .setStack(new ItemStack(Items.GOLD_NUGGET, priorLanes));
                }
                var output = craftCarried(test, player, table, source, tier);
                test.assertTrue(output.getCount() == 1, "A filled machine must produce exactly one factory");
                place(test, player, pos, output);
                var placed = (FluidTransposerTile) level.getBlockEntity(pos);
                test.assertTrue(placed.lineCount() == tier.processes && placed.energy().getEnergy() == 30_000
                                && player.getUUID().equals(placed.getOwnerUUID()) && placed.getSecurity().getMode() == SecurityMode.PRIVATE
                                && placed.getConfig().getConfig(TransmissionType.FLUID).getDataType(RelativeSide.TOP) == DataType.OUTPUT
                                && placed.getComponent().getUpgrades(Upgrade.MUFFLING) == 1
                                && MachineUpgrades.stats(placed).activeAugmentMask() == 1,
                        "Crafting must inherit native and custom machine components at every tier");
                test.assertTrue(placed.inputTank(0).getFluidAmount() == 7_000 && placed.outputTank(0).getFluidAmount() == 213
                                && placed.inputTank(1).isEmpty() && placed.outputTank(1).isEmpty()
                                && placed.getInventorySlots(null).get(1).getCount() == 9,
                        "Carried chambers must return to their original roles and lines");
                var outputs = placed.getInventorySlots(RelativeSide.FRONT.getDirection(placed.getDirection()));
                test.assertTrue(outputs.size() == tier.processes && outputs.getLast().isEmpty()
                                && (priorLanes == 1 || ItemStack.matches(outputs.get(priorLanes - 1).getStack(),
                                        new ItemStack(Items.GOLD_NUGGET, priorLanes))),
                        "Old products must remain on their line and newly added outputs must be empty");
            });
            for (var sourceBlock : List.<Block>of(OrganicInfuserBlocks.Variant.MACHINE.block(),
                    InductionReclaimerBlocks.Variant.PULVERIZER.block(),
                    SolidProcessorBlocks.Variant.CENTRIFUGE.block())) {
                test.setBlock(relative, sourceBlock);
                TileEntityMekanism source = test.getBlockEntity(relative);
                var outputSlots = source.getInventorySlots(null);
                outputSlots.getLast().setStack(new ItemStack(Items.GOLD_INGOT, 17));
                var output = craftCarried(test, player, table, source, FactoryTier.BASIC);
                place(test, player, pos, output);
                var target = (TileEntityMekanism) level.getBlockEntity(pos);
                var slots = target.getInventorySlots(null);
                test.assertTrue(ItemStack.matches(slots.getLast().getStack(), new ItemStack(Items.GOLD_INGOT, 17))
                                && slots.stream().filter(slot -> !slot.isEmpty()).count() == 1,
                        "A shared output must move past newly added line slots exactly once: " + sourceBlock);
            }
            test.setBlock(relative, Blocks.AIR);
            var originalMelter = new ItemStack(RockMelterBlocks.Variant.BASIC.block());
            originalMelter.set(MekanismDataComponents.ATTACHED_ITEMS, new AttachedItems(List.of(
                    ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, new ItemStack(Items.NETHERRACK, 14))));
            place(test, player, pos, originalMelter);
            var melter = (RockMelterTile) level.getBlockEntity(pos);
            var basicSlots = melter.getInventorySlots(null);
            test.assertTrue(basicSlots.get(3).getCount() == 14 && basicSlots.getLast().isEmpty(),
                    "A factory item from before the fluid ports must retain its last input");
            basicSlots.getLast().setStack(new ItemStack(Items.LAVA_BUCKET));
            var advancedMelter = craftCarried(test, player, table, melter, FactoryTier.ADVANCED);
            place(test, player, pos, advancedMelter);
            var upgradedSlots = ((RockMelterTile) level.getBlockEntity(pos)).getInventorySlots(null);
            test.assertTrue(upgradedSlots.get(3).getCount() == 14 && upgradedSlots.get(4).isEmpty() && upgradedSlots.get(5).isEmpty()
                            && upgradedSlots.getLast().getStack().is(Items.LAVA_BUCKET),
                    "Workbench upgrades must move only the outlet bucket past the new inputs");
            LogUtils.getLogger().info("MKE_FACTORY_CRAFT_CARRY_OK transposer tanks and melter buckets survived workbench upgrades");
            test.succeed();
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "phase2", batch = "factoryCraftingCarry")
    public static void workbenchKeepsThirdInputsAndResidueOnEveryTier(GameTestHelper test) {
        var level = test.getLevel();
        var local = new BlockPos(1, 1, 1);
        var pos = test.absolutePos(local);
        var player = InnovationEquipmentTest.player(test);
        try {
            var table = pos.east(2);
            test.setBlock(local.below(), Blocks.STONE);
            level.setBlockAndUpdate(table, Blocks.CRAFTING_TABLE.defaultBlockState());
            test.setBlock(local, InductionReclaimerBlocks.Variant.MACHINE.block());
            InductionReclaimerTile source = test.getBlockEntity(local);
            var residue = new ItemStack(Items.GOLD_NUGGET, 17);
            source.getInventorySlots(null).stream().filter(source::isSharedTailingsSlot).findFirst().orElseThrow().setStack(residue.copy());
            for (var tier : TIERS) {
                int previousLines = source.lineCount();
                var inputs = ((InventorySlotInfo) source.getConfig().getConfig(TransmissionType.ITEM).getSlotInfo(DataType.EXTRA)).getSlots();
                for (int line = 0; line < previousLines; line++) {
                    inputs.get(line).setStack(new ItemStack(Items.REDSTONE, line + 1));
                }
                place(test, player, pos, craftCarried(test, player, table, source, tier));
                InductionReclaimerTile upgraded = test.getBlockEntity(local);
                var slots = upgraded.getInventorySlots(null);
                var additives = ((InventorySlotInfo) upgraded.getConfig().getConfig(TransmissionType.ITEM).getSlotInfo(DataType.EXTRA)).getSlots();
                for (int line = 0; line < tier.processes; line++) {
                    var expected = line < previousLines ? new ItemStack(Items.REDSTONE, line + 1) : ItemStack.EMPTY;
                    test.assertTrue(ItemStack.matches(additives.get(line).getStack(), expected),
                            "Third ingredient moved to another lane during workbench upgrade to " + tier + ", lane " + line);
                }
                test.assertTrue(slots.stream().filter(upgraded::isSharedTailingsSlot).anyMatch(slot -> ItemStack.matches(slot.getStack(), residue))
                                && slots.stream().filter(slot -> !slot.isEmpty()).count() == previousLines + 1,
                        "Residue must stay in the common output exactly once after " + tier);
                source = upgraded;
            }
            test.succeed();
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "phase2", batch = "factoryCraftingCarry")
    public static void workbenchKeepsAllFourBrewerContainerSlotsOutOfNewLanes(GameTestHelper test) {
        var level = test.getLevel();
        var local = new BlockPos(1, 1, 1);
        var pos = test.absolutePos(local);
        var player = InnovationEquipmentTest.player(test);
        try {
            var table = pos.east(2);
            test.setBlock(local.below(), Blocks.STONE);
            level.setBlockAndUpdate(table, Blocks.CRAFTING_TABLE.defaultBlockState());
            test.setBlock(local, SolidProcessorBlocks.Variant.BREWER.block());
            SolidProcessorTile source = test.getBlockEntity(local);
            var inputFluid = new FluidStack(Fluids.WATER, 3_500);
            var outputFluid = PotionFluid.dose(new PotionContents(Potions.AWKWARD), 1_750);
            source.liquid().setStack(inputFluid.copy());
            source.brewedLiquid().setStack(outputFluid.copy());
            var containers = List.of(new ItemStack(Items.WATER_BUCKET), new ItemStack(Items.BUCKET),
                    new ItemStack(Items.GLASS_BOTTLE, 3), PotionContents.createItemStack(Items.POTION, Potions.HEALING));
            var original = source.getInventorySlots(null);
            for (int i = 0; i < containers.size(); i++) {
                original.get(original.size() - containers.size() + i).setStack(containers.get(i).copy());
            }
            for (var tier : TIERS) {
                place(test, player, pos, craftCarried(test, player, table, source, tier));
                source = test.getBlockEntity(local);
                test.assertTrue(FluidStack.matches(source.liquid().getFluid(), inputFluid)
                                && FluidStack.matches(source.brewedLiquid().getFluid(), outputFluid),
                        "Brewing must keep the exact water and potion contents across dismantling and crafting " + tier);
                var slots = source.getInventorySlots(null);
                for (int i = 0; i < containers.size(); i++) {
                    test.assertTrue(ItemStack.matches(slots.get(slots.size() - containers.size() + i).getStack(), containers.get(i)),
                            "Brewer container " + i + " moved into a new processing lane after " + tier);
                }
                test.assertTrue(slots.stream().filter(slot -> !slot.isEmpty()).count() == containers.size(),
                        "No container may be duplicated during crafting");
            }
            test.succeed();
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "phase2", batch = "factorySettingsCarry")
    public static void oldCarriedBrewersAndInductionFactoriesRestoreTheOriginalSlots(GameTestHelper test) {
        var pos = new BlockPos(1, 1, 1);
        var induction = InductionReclaimerBlocks.Variant.BASIC.block();
        test.setBlock(pos, induction);
        InductionReclaimerTile furnace = test.getBlockEntity(pos);
        var oldSlots = new ArrayList<>(Collections.nCopies(15, ItemStack.EMPTY));
        oldSlots.set(0, new ItemStack(Items.COPPER_INGOT, 3));
        oldSlots.set(13, new ItemStack(Items.REDSTONE, 4));
        oldSlots.set(14, new ItemStack(Items.GOLD_NUGGET, 5));
        var carried = new ItemStack(induction);
        carried.set(MekanismDataComponents.ATTACHED_ITEMS, new AttachedItems(oldSlots));
        furnace.applyComponentsFromItemStack(InnovationEquipmentTest.reload(test, carried));
        var inputs = furnace.getInventorySlots(null);
        test.assertTrue(inputs.size() == 17 && ItemStack.matches(inputs.getFirst().getStack(), oldSlots.getFirst())
                        && ItemStack.matches(inputs.get(13).getStack(), oldSlots.get(13))
                        && ItemStack.matches(inputs.get(14).getStack(), oldSlots.get(14))
                        && inputs.get(15).isEmpty() && inputs.get(16).isEmpty(),
                "A pre-three-row factory must retain its original material, shared additive and residue");

        var brewer = SolidProcessorBlocks.Variant.BASIC_BREWING.block();
        test.setBlock(pos, brewer);
        SolidProcessorTile factory = test.getBlockEntity(pos);
        var oldBrewer = new ItemStack(brewer);
        var reagent = new ItemStack(Items.NETHER_WART, 3);
        var potion = PotionContents.createItemStack(Items.POTION, Potions.AWKWARD);
        oldBrewer.set(MekanismDataComponents.ATTACHED_ITEMS, new AttachedItems(List.of(
                ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, reagent, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, potion)));
        factory.applyComponentsFromItemStack(InnovationEquipmentTest.reload(test, oldBrewer));
        var slots = factory.getInventorySlots(null);
        test.assertTrue(ItemStack.matches(slots.get(3).getStack(), reagent) && ItemStack.matches(slots.get(7).getStack(), potion)
                        && slots.subList(8, 12).stream().allMatch(slot -> slot.isEmpty()),
                "The original reagent and last output must survive the addition of four empty bottle slots");
        test.succeed();
    }

    @GameTest(template = "phase2", batch = "factorySettingsCarry")
    public static void directUpgradesOfLegacyFactoriesRetainTheSharedAdditive(GameTestHelper test) {
        var furnacePos = new BlockPos(1, 1, 1);
        var furnace = new ItemStack(InductionReclaimerBlocks.Variant.BASIC.block());
        var items = new ArrayList<>(Collections.nCopies(15, ItemStack.EMPTY));
        // Only the second lane has the materials for signalum. The old additive belongs there.
        items.set(5, new ItemStack(Items.COPPER_INGOT, 3));
        items.set(6, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("mekenthalpy:silver_ingot"))));
        items.set(13, new ItemStack(Items.REDSTONE, 4));
        items.set(14, new ItemStack(Items.GOLD_NUGGET, 5));
        furnace.set(MekanismDataComponents.ATTACHED_ITEMS, new AttachedItems(items));
        InductionReclaimerTile placed = upgradeLegacyFactory(test, furnacePos, furnace);

        test.runAfterDelay(4, () -> {
            var additives = ((InventorySlotInfo) placed.getConfig().getConfig(TransmissionType.ITEM).getSlotInfo(DataType.EXTRA)).getSlots();
            test.assertTrue(additives.size() == 5 && additives.getFirst().isEmpty()
                            && ItemStack.matches(additives.get(1).getStack(), items.get(13))
                            && placed.getInventorySlots(null).stream().filter(placed::isSharedTailingsSlot)
                            .anyMatch(slot -> ItemStack.matches(slot.getStack(), items.get(14))),
                    "A direct tier upgrade must keep the shared additive available to the correct lane");
            test.succeed();
        });
    }

    private static <T extends EnthalpyConfigurableTile> T upgradeLegacyFactory(GameTestHelper test, BlockPos pos, ItemStack previous) {
        var level = test.getLevel();
        var grid = CraftingInput.of(3, 3, ingredients(FactoryTier.ADVANCED, previous));
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level).orElseThrow();
        var output = recipe.value().assemble(grid, level.registryAccess());
        test.assertTrue(!output.isEmpty(), "Old carried factory must upgrade directly at the workbench: " + previous);
        test.setBlock(pos, ((BlockItem) output.getItem()).getBlock());
        T placed = test.getBlockEntity(pos);
        placed.applyComponentsFromItemStack(InnovationEquipmentTest.reload(test, output));
        return placed;
    }

    @GameTest(template = "phase2", batch = "factorySettingsCarry")
    public static void actualLootRetainsSortingMeltingSourceAndFractionalExperience(GameTestHelper test) {
        var level = test.getLevel();
        var registries = level.registryAccess();
        var pos = new BlockPos(1, 1, 1);
        var machines = new ArrayList<Block>();
        for (var recipe : level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
            var id = recipe.id();
            if (!id.getNamespace().equals(Enthalpy.MOD_ID) || !id.getPath().startsWith("factory/")) {
                continue;
            }
            machines.add(((BlockItem) recipe.value().getResultItem(registries).getItem()).getBlock());
            if (id.getPath().startsWith("factory/basic/")) {
                var previous = recipe.value().getIngredients().get(4).getItems()[0];
                machines.add(((BlockItem) previous.getItem()).getBlock());
            }
        }
        int sortable = 0;
        for (var block : machines) {
            test.setBlock(pos, block);
            EnthalpyConfigurableTile tile = test.getBlockEntity(pos);
            var state = tile.saveWithoutMetadata(registries);
            if (tile instanceof RockMelterTile) {
                state.putBoolean("mekenthalpy_metalworks_first", true);
            }
            boolean storesExperience = block instanceof OrganicInfuserBlocks.InfuserBlock || tile instanceof SolidProcessorTile;
            if (storesExperience) {
                state.putInt("mekenthalpy_device_experience", 7);
                state.putInt("mekenthalpy_device_experience_hundredths", 20);
            }
            tile.loadWithComponents(state, registries);
            var tanks = tile.getFluidTanks(null);
            for (int tank = 0; tank < tanks.size(); tank++) {
                // Distinct amounts make a dropped or transposed tank observable, including factory lanes.
                tanks.get(tank).setStackUnchecked(new FluidStack(Fluids.WATER, 100 + tank));
            }
            if (tile.supportsAutoSorting()) {
                tile.setSorting(true);
                sortable++;
            }
            var drop = Block.getDrops(tile.getBlockState(), level, tile.getBlockPos(), tile, null, new ItemStack(Items.DIAMOND_PICKAXE))
                    .stream().filter(stack -> stack.is(block.asItem())).findFirst().orElseThrow();
            test.setBlock(pos, Blocks.AIR);
            test.setBlock(pos, block);
            EnthalpyConfigurableTile placed = test.getBlockEntity(pos);
            placed.applyComponentsFromItemStack(InnovationEquipmentTest.reload(test, drop));
            var restored = placed.getFluidTanks(null);
            for (int tank = 0; tank < tanks.size(); tank++) {
                test.assertTrue(FluidStack.matches(restored.get(tank).getFluid(), new FluidStack(Fluids.WATER, 100 + tank)),
                        "Lost or moved fluid in tank " + tank + " of " + block);
            }
            test.assertTrue(placed.isSorting() == placed.supportsAutoSorting(), "Sorting changed on dismantle: " + block);
            if (placed instanceof RockMelterTile melter) {
                test.assertTrue(melter.prefersMetalworks(), "Lost the selected melting source: " + block);
            }
            if (storesExperience) {
                var readback = placed.saveWithoutMetadata(registries);
                test.assertTrue(readback.getInt("mekenthalpy_device_experience") == 7 && readback.getInt("mekenthalpy_device_experience_hundredths") == 20,
                        "Missing whole or fractional experience: " + block);
            }
        }
        test.assertTrue(machines.size() == 45 && sortable == 36, "Expected all processors and nine sortable families at four tiers");
        LogUtils.getLogger().info("MKE_FACTORY_LOOT_OK {} machine layouts, {} sortable factories", machines.size(), sortable);
        test.succeed();
    }

    private static ItemStack craftCarried(GameTestHelper test, ServerPlayer player, BlockPos table,
                                          TileEntityMekanism machine, FactoryTier tier) {
        var level = test.getLevel();
        var pos = machine.getBlockPos();
        WorldUtils.dismantleBlock(machine.getBlockState(), level, pos, machine, null, new ItemStack(Items.DIAMOND_PICKAXE));
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1),
                entity -> entity.getItem().is(machine.getBlockState().getBlock().asItem()));
        test.assertTrue(drops.size() == 1 && drops.getFirst().getItem().getCount() == 1, "Dismantling must drop one complete machine");
        var inputs = ingredients(tier, drops.getFirst().getItem().copy());
        drops.getFirst().discard();
        var menu = new CraftingMenu(1, player.getInventory(), ContainerLevelAccess.create(level, table));
        player.containerMenu = menu;
        for (int slot = 0; slot < inputs.size(); slot++) {
            menu.getSlot(slot + 1).set(inputs.get(slot));
        }
        menu.clicked(0, 0, ClickType.PICKUP, player);
        var result = menu.getCarried();
        test.assertTrue(!result.isEmpty(), "The stock workbench must produce an upgrade for carried input at " + tier);
        for (int slot = 1; slot <= 9; slot++) {
            test.assertTrue(menu.getSlot(slot).getItem().isEmpty(), "The workbench must consume original machine and tier materials");
        }
        menu.setCarried(ItemStack.EMPTY);
        player.closeContainer();
        return result;
    }

    private static void place(GameTestHelper test, ServerPlayer player, BlockPos pos, ItemStack output) {
        var hit = new BlockHitResult(Vec3.atBottomCenterOf(pos), Direction.UP, pos.below(), false);
        player.setItemInHand(InteractionHand.MAIN_HAND, output);
        test.assertTrue(((BlockItem) output.getItem()).place(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, output, hit)).consumesAction(),
                "The crafted result must place normally");
    }

    private static List<ItemStack> ingredients(FactoryTier tier, ItemStack previous) {
        int index = TIERS.indexOf(tier);
        String alloy = List.of("minecraft:redstone", "mekanism:alloy_infused", "mekanism:alloy_reinforced", "mekanism:alloy_atomic").get(index);
        String circuit = "mekanism:" + List.of("basic", "advanced", "elite", "ultimate").get(index) + "_control_circuit";
        String material = List.of("minecraft:iron_ingot", "mekanism:ingot_osmium", "minecraft:gold_ingot", "minecraft:diamond").get(index);
        var grid = new ArrayList<ItemStack>(9);
        for (String id : List.of(alloy, circuit, alloy, material, "minecraft:air", material, alloy, circuit, alloy)) {
            grid.add(new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElseThrow()));
        }
        grid.set(4, previous);
        return grid;
    }
}
