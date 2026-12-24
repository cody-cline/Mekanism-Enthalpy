package dev.mekenthalpy.tests;

import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.SolidProcessorBlocks;
import dev.mekenthalpy.machine.SolidProcessorBlocks.Variant;
import dev.mekenthalpy.machine.SolidProcessorTile;
import dev.mekenthalpy.recipe.FluidTransposingRecipe;
import dev.mekenthalpy.recipe.SolidProcessingRecipe;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import dev.mekenthalpy.upgrade.MachineUpgrades.InstallResult;
import java.util.List;
import java.util.function.Consumer;
import mekanism.common.inventory.container.slot.InventoryContainerSlot;
import mekanism.common.inventory.container.tile.MekanismTileContainer;
import mekanism.api.RelativeSide;
import mekanism.api.Upgrade;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismFluids;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.machine.TileEntityFormulaicAssemblicator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class SolidProcessorIntegrationTest {
    private static final BlockPos MACHINE = new BlockPos(0, 1, 0);
    private static final long SEPARATION_ENERGY = 3_000;
    private static final long PLATE_ENERGY = 6_000;
    private static final long GEAR_ENERGY = 6_000;
    private static final long SALT_ENERGY = 3_600;
    private static final long BREWING_ENERGY = 2_400;

    @GameTest(template = "phase2", timeoutTicks = 130)
    public static void slotSealStaysInItsLaneThroughFactoryInstallersAndRegionReadback(GameTestHelper test) {
        var level = test.getLevel();
        var nugget = new ItemStack(Items.IRON_NUGGET);
        var plate = EnthalpyItems.IRON_PLATE.toStack();
        var grid = CraftingInput.of(3, 3, List.of(nugget, nugget, nugget, ItemStack.EMPTY, plate, ItemStack.EMPTY, nugget, nugget, nugget));
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level).orElseThrow();
        var seal = recipe.value().assemble(grid, level.registryAccess());
        test.assertTrue(ItemStack.matches(seal, EnthalpyItems.SLOT_SEAL.toStack()) && seal.getMaxStackSize() == 1
                        && ItemStack.matches(seal.getCraftingRemainingItem(), seal),
                "The real plate recipe must produce a reusable individual seal");
        var tile = place(test, MACHINE, Variant.CENTRIFUGE);
        test.assertTrue(clickFirstInput(test, tile, seal.copy()).isEmpty(), "An empty input must accept one seal by hand");
        var restored = readRegion(test, upgradeAll(test, tile, List.of(Variant.BASIC_CENTRIFUGING, Variant.ADVANCED_CENTRIFUGING,
                Variant.ELITE_CENTRIFUGING, Variant.ULTIMATE_CENTRIFUGING), current -> test.assertTrue(
                ItemStack.matches(current.getInventorySlots(null).getFirst().getStack(), seal), "The installer must retain this lane's seal")));
        level.setBlockEntity(restored);
        var slots = restored.getInventorySlots(null);
        var feed = new ItemStack(Items.PACKED_MUD);
        var input = level.getCapability(Capabilities.ItemHandler.BLOCK, restored.getBlockPos(),
                RelativeSide.LEFT.getDirection(restored.getDirection()));
        test.assertTrue(ItemStack.matches(slots.getFirst().getStack(), seal) && input != null
                        && ItemStack.matches(input.insertItem(1, seal, false), seal)
                        && ItemStack.matches(input.insertItem(0, feed, false), feed)
                        && input.extractItem(0, 1, false).isEmpty()
                        && input.insertItem(1, feed, false).isEmpty(),
                "Readback must retain a manually removable seal and automation must use only the unsealed input");
        restored.energy().setEnergy(2 * SEPARATION_ENERGY);
        test.runAfterDelay(55, () -> {
            assertCentrifuged(test, restored, 1);
            test.assertTrue(ItemStack.matches(slots.getFirst().getStack(), seal) && slots.get(1).isEmpty()
                            && restored.progressTicks(0) == 0 && restored.energy().getEnergy() == SEPARATION_ENERGY,
                    "The sealed line must spend no energy or generate a product while its neighbor finishes");
            test.assertTrue(ItemStack.matches(clickFirstInput(test, restored, ItemStack.EMPTY), seal)
                            && input.insertItem(0, feed, false).isEmpty()
                            && ItemStack.matches(clickFirstInput(test, restored, seal.copy()), seal)
                            && ItemStack.matches(slots.getFirst().getStack(), feed),
                    "Hand removal must restore automation and applying a seal must not displace occupied feed");
            test.runAfterDelay(55, () -> {
                assertCentrifuged(test, restored, 0);
                test.assertTrue(restored.energy().getEnergy() == 0 && restored.liquid().getFluidAmount() == 250,
                        "Reopening the slot must settle exactly one more 3,000 J batch and 125 mB water");
                test.succeed();
            });
        });
    }

    private static ItemStack clickFirstInput(GameTestHelper test, SolidProcessorTile tile, ItemStack cursor) {
        var player = test.makeMockServerPlayerInLevel();
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        var pos = tile.getBlockPos();
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2);
        try {
            var type = tile.lineCount() == 1 ? SolidProcessorBlocks.MENU : SolidProcessorBlocks.FACTORY_MENU;
            var menu = new MekanismTileContainer<>(type, 1, player.getInventory(), tile);
            player.containerMenu = menu;
            var input = tile.getInventorySlots(null).getFirst();
            var slot = menu.slots.stream().filter(candidate -> candidate instanceof InventoryContainerSlot machine
                    && machine.getInventorySlot() == input).findFirst().orElseThrow();
            menu.setCarried(cursor);
            menu.clicked(slot.index, 0, ClickType.PICKUP, player);
            var result = menu.getCarried().copy();
            menu.setCarried(ItemStack.EMPTY);
            player.closeContainer();
            return result;
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "phase2", timeoutTicks = 110)
    public static void centrifugeSettlesTwoSolidsAndWaterThroughNativePorts(GameTestHelper test) {
        var tile = place(test, MACHINE, Variant.CENTRIFUGE);
        var level = test.getLevel();
        for (String id : List.of("centrifuge", "centrifuging/packed_mud")) {
            test.assertTrue(level.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath("mekenthalpy", id)).isPresent(),
                    "Machine and separation recipes must both load");
        }
        var centrifugal = (SolidProcessingRecipe) level.getRecipeManager().byKey(
                ResourceLocation.fromNamespaceAndPath("mekenthalpy", "centrifuging/packed_mud")).orElseThrow().value();
        var mud = (FluidTransposingRecipe) level.getRecipeManager().byKey(
                ResourceLocation.fromNamespaceAndPath("mekenthalpy", "fluid_transposing/infuse_mud")).orElseThrow().value();
        test.assertTrue(centrifugal.liquid().orElseThrow().getAmount() * mud.result().getCount() < mud.meteringFloor().orElseThrow(),
                "Recovering the water from every block must cost more feed water even with the transposer's metering floor");
        var input = level.getCapability(Capabilities.ItemHandler.BLOCK, tile.getBlockPos(), RelativeSide.LEFT.getDirection(tile.getDirection()));
        var rear = level.getCapability(Capabilities.FluidHandler.BLOCK, tile.getBlockPos(), RelativeSide.BACK.getDirection(tile.getDirection()));
        test.assertTrue(input != null && input.insertItem(0, new ItemStack(Items.COBBLESTONE), false).is(Items.COBBLESTONE)
                        && input.insertItem(0, new ItemStack(Items.PACKED_MUD), false).isEmpty()
                        && rear != null && rear.fill(new FluidStack(Fluids.WATER, 1), FluidAction.EXECUTE) == 0,
                "The native ports must accept the feed and expose a drain-only tank");
        tile.liquid().setStack(new FluidStack(Fluids.WATER, 7_876));
        tile.energy().setEnergy(SEPARATION_ENERGY);
        test.runAfterDelay(8, () -> {
            var slots = tile.getInventorySlots(null);
            test.assertTrue(tile.progressTicks(0) == 0 && slots.getFirst().getStack().is(Items.PACKED_MUD)
                            && slots.get(1).isEmpty() && slots.get(2).isEmpty() && tile.energy().getEnergy() == SEPARATION_ENERGY,
                    "Less than a complete outlet dose must block all three products and payment");
            test.assertTrue(rear.drain(1, FluidAction.SIMULATE).getAmount() == 1 && tile.liquid().getFluidAmount() == 7_876
                            && rear.drain(1, FluidAction.EXECUTE).getAmount() == 1,
                    "Simulated draining must leave the tank unchanged and actual draining must release the batch");
            test.runAfterDelay(57, () -> {
                assertCentrifuged(test, tile, 0);
                var front = level.getCapability(Capabilities.ItemHandler.BLOCK, tile.getBlockPos(), RelativeSide.FRONT.getDirection(tile.getDirection()));
                var right = level.getCapability(Capabilities.ItemHandler.BLOCK, tile.getBlockPos(), RelativeSide.RIGHT.getDirection(tile.getDirection()));
                test.assertTrue(front != null && right != null && front.extractItem(0, 1, false).is(Items.DIRT)
                                && right.extractItem(0, 1, false).is(Items.WHEAT)
                                && tile.liquid().getFluidAmount() == 8_000 && tile.energy().getEnergy() == 0,
                        "Each side must release its own product after exactly one paid batch");
                test.succeed();
            });
        });
    }

    @GameTest(template = "phase2", timeoutTicks = 155)
    public static void theNineCentrifugeLinesReserveOutletRoomAndIsolateBlockages(GameTestHelper test) {
        var tile = place(test, MACHINE, Variant.ULTIMATE_CENTRIFUGING);
        for (int line = 0; line < 9; line++) {
            tile.getInventorySlots(null).get(centrifugeInput(line)).setStack(new ItemStack(Items.PACKED_MUD));
        }
        var slots = tile.getInventorySlots(null);
        slots.get(centrifugeInput(8) + 2).setStack(new ItemStack(Items.WHEAT, 64));
        tile.liquid().setStack(new FluidStack(Fluids.WATER, 71_000));
        tile.energy().setEnergy(9 * SEPARATION_ENERGY);
        test.runAfterDelay(10, () -> {
            int paid = tile.progressTicks(0);
            test.assertTrue(paid > 0 && tile.progressTicks(8) == 0 && tile.energyUsed() == 480,
                    "Eight lines with unblocked outputs must advance together");
            slots.get(1).setStack(new ItemStack(Items.DIRT, 64));
            test.runAfterDelay(51, () -> {
                for (int line = 1; line < 8; line++) {
                    assertCentrifuged(test, tile, line);
                }
                test.assertTrue(tile.progressTicks(0) == paid && tile.progressTicks(8) == 0
                                && tile.energy().getEnergy() == 2 * SEPARATION_ENERGY - 60L * paid
                                && tile.liquid().getFluidAmount() == 71_875,
                        "A blocked paid line must preserve progress and room while other lines finish");
                slots.get(1).setStack(ItemStack.EMPTY);
                slots.get(centrifugeInput(8) + 2).setStack(ItemStack.EMPTY);
                var rear = test.getLevel().getCapability(Capabilities.FluidHandler.BLOCK, tile.getBlockPos(),
                        RelativeSide.BACK.getDirection(tile.getDirection()));
                test.assertTrue(rear != null && rear.drain(125, FluidAction.EXECUTE).getAmount() == 125,
                        "Draining one dose must leave room for both remaining batches");
                test.runAfterDelay(56, () -> {
                    for (int line = 0; line < 9; line++) {
                        assertCentrifuged(test, tile, line);
                    }
                    test.assertTrue(tile.liquid().getFluidAmount() == 72_000 && tile.energy().getEnergy() == 0,
                            "Nine batches must settle exactly 1,125 mB of byproduct and 27,000 J of energy");
                    test.succeed();
                });
            });
        });
    }

    @GameTest(template = "phase2", timeoutTicks = 100)
    public static void paidCentrifugingSurvivesEveryNativeInstallerAndARegionRead(GameTestHelper test) {
        var source = place(test, MACHINE, Variant.CENTRIFUGE);
        test.assertTrue(MachineUpgrades.installComponent(source, new ItemStack(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.get()))
                == InstallResult.INSTALLED, "The centrifuge must accept a hardened component");
        source.liquid().setStack(new FluidStack(Fluids.WATER, 250));
        source.getInventorySlots(null).getFirst().setStack(new ItemStack(Items.PACKED_MUD));
        source.energy().setEnergy(SEPARATION_ENERGY);
        test.runAfterDelay(12, () -> {
            int paid = source.progressTicks(0);
            long energy = source.energy().getEnergy();
            test.assertTrue(paid > 0 && energy == SEPARATION_ENERGY - 60L * paid, "The single machine must have paid part of its first batch");
            test.assertTrue(MachineUpgrades.installAugment(source, 0, new ItemStack(EnthalpyItems.ENERGY_COIL_AUGMENT.get()))
                    == InstallResult.INSTALLED, "The centrifuge must accept a standard energy coil");
            source.getComponent().addUpgrades(Upgrade.ENERGY, 8);
            var pos = source.getBlockPos();
            var player = test.makeMockServerPlayerInLevel();
            NetworkRegistry.configureMockConnection(player.connection.getConnection());
            player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2);
            SolidProcessorTile factory;
            try {
                var installers = List.of(MekanismItems.BASIC_TIER_INSTALLER.asStack(), MekanismItems.ADVANCED_TIER_INSTALLER.asStack(),
                        MekanismItems.ELITE_TIER_INSTALLER.asStack(), MekanismItems.ULTIMATE_TIER_INSTALLER.asStack());
                var tiers = List.of(Variant.BASIC_CENTRIFUGING, Variant.ADVANCED_CENTRIFUGING, Variant.ELITE_CENTRIFUGING, Variant.ULTIMATE_CENTRIFUGING);
                for (int i = 0; i < tiers.size(); i++) {
                    var installer = installers.get(i);
                    player.setItemInHand(InteractionHand.MAIN_HAND, installer);
                    var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
                    test.assertTrue(installer.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction()
                                    && test.getLevel().getBlockState(pos).is(tiers.get(i).block()), "The installer must advance to " + tiers.get(i));
                    var current = (SolidProcessorTile) test.getLevel().getBlockEntity(pos);
                    assertPaid(test, current, paid, energy);
                    test.assertTrue(current.lineCount() == tiers.get(i).lines(), "The new block must expose its native line count");
                }
                factory = (SolidProcessorTile) test.getLevel().getBlockEntity(pos);
            } finally {
                test.getLevel().getServer().getPlayerList().remove(player);
            }
            var restored = readRegion(test, factory);
            assertPaid(test, restored, paid, energy);
            test.getLevel().setBlockEntity(restored);
            test.runAfterDelay(56, () -> {
                assertCentrifuged(test, restored, 0);
                test.assertTrue(restored.liquid().getFluidAmount() == 375 && restored.energy().getEnergy() == 0,
                        "Saved work must finish its original 60 J rate even after energy upgrades are fitted");
                for (int i = 1; i < 9; i++) {
                    test.assertTrue(restored.progressTicks(i) == 0 && restored.getInventorySlots(null).get(centrifugeInput(i)).isEmpty(),
                            "New lanes must not duplicate the original input or paid progress");
                }
                test.succeed();
            });
        });
    }

    private static void assertPaid(GameTestHelper test, SolidProcessorTile tile, int ticks, long energy) {
        test.assertTrue(tile.progressTicks(0) == ticks && tile.energy().getEnergy() == energy && tile.liquid().getFluidAmount() == 250
                        && tile.getInventorySlots(null).getFirst().getStack().is(Items.PACKED_MUD)
                        && MachineUpgrades.augment(tile, 0).is(EnthalpyItems.ENERGY_COIL_AUGMENT.get()),
                "Upgrade and reload must preserve the input, liquid, augment, energy and paid work");
    }

    @GameTest(template = "phase2", timeoutTicks = 280)
    public static void pressChangesDiesAndSettlesExactMetalAndEnergy(GameTestHelper test) {
        var tile = place(test, MACHINE, Variant.PRESS);
        var level = test.getLevel();
        for (String id : List.of("mechanical_press", "foundation/gem_parts/gear_die", "pressing/iron_plate", "pressing/iron_gear", "brine_crystallizer")) {
            test.assertTrue(level.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath("mekenthalpy", id)).isPresent(),
                    "The metalworking progression must load " + id);
        }
        var pos = tile.getBlockPos();
        var input = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, RelativeSide.LEFT.getDirection(tile.getDirection()));
        var dieSide = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, RelativeSide.RIGHT.getDirection(tile.getDirection()));
        var output = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, RelativeSide.FRONT.getDirection(tile.getDirection()));
        test.assertTrue(input != null && dieSide != null && output != null
                        && level.getCapability(Capabilities.FluidHandler.BLOCK, pos, RelativeSide.BACK.getDirection(tile.getDirection())) != null
                        && input.insertItem(0, new ItemStack(Items.IRON_INGOT), false).isEmpty()
                        && dieSide.insertItem(0, new ItemStack(Items.FLINT), false).is(Items.FLINT)
                        && dieSide.insertItem(0, EnthalpyItems.GEAR_DIE.toStack(), false).isEmpty(),
                "The press must expose separate item feed and reusable die ports");
        var slots = tile.getInventorySlots(null);
        tile.energy().setEnergy(PLATE_ENERGY + GEAR_ENERGY);
        test.runAfterDelay(7, () -> {
            test.assertTrue(tile.progressTicks(0) == 0 && tile.energy().getEnergy() == PLATE_ENERGY + GEAR_ENERGY,
                    "One ingot and a gear die must not start either recipe");
            slots.get(3).setStack(ItemStack.EMPTY);
            test.runAfterDelay(126, () -> {
                test.assertTrue(slots.getFirst().isEmpty()
                                && ItemStack.matches(output.extractItem(0, 1, false), EnthalpyItems.IRON_PLATE.toStack())
                                && tile.energy().getEnergy() == GEAR_ENERGY,
                        "Plate forming must consume one ingot and 6,000 J with an empty die slot");
                slots.get(3).setStack(EnthalpyItems.GEAR_DIE.toStack());
                test.assertTrue(input.insertItem(0, new ItemStack(Items.IRON_INGOT, 4), false).isEmpty(), "Gear feed must fit");
                test.runAfterDelay(126, () -> {
                    test.assertTrue(slots.getFirst().isEmpty()
                                    && ItemStack.matches(output.extractItem(0, 1, false), EnthalpyItems.IRON_GEAR.toStack())
                                    && slots.get(3).getStack().is(EnthalpyItems.GEAR_DIE.get()) && tile.energy().getEnergy() == 0,
                            "Gear pressing must consume four ingots and 6,000 J while retaining the die");
                    test.succeed();
                });
            });
        });
    }

    @GameTest(template = "phase2", timeoutTicks = 180)
    public static void pressFactoriesPreserveTheDieAndPaidWorkThroughEveryUpgrade(GameTestHelper test) {
        var tile = place(test, MACHINE, Variant.PRESS);
        tile.getInventorySlots(null).getFirst().setStack(new ItemStack(Items.IRON_INGOT, 4));
        tile.getInventorySlots(null).get(3).setStack(EnthalpyItems.GEAR_DIE.toStack());
        tile.energy().setEnergy(GEAR_ENERGY * 2);
        test.runAfterDelay(12, () -> {
            int paid = tile.progressTicks(0);
            long energy = tile.energy().getEnergy();
            test.assertTrue(paid > 0 && energy == GEAR_ENERGY * 2 - 50L * paid, "The source must have partially paid for one gear");
            var restored = readRegion(test, upgradeAll(test, tile, List.of(
                    Variant.BASIC_PRESSING, Variant.ADVANCED_PRESSING, Variant.ELITE_PRESSING, Variant.ULTIMATE_PRESSING), current -> {
                var slots = current.getInventorySlots(null);
                test.assertTrue(current.progressTicks(0) == paid && current.energy().getEnergy() == energy
                                && ItemStack.matches(slots.getFirst().getStack(), new ItemStack(Items.IRON_INGOT, 4))
                                && slots.get(3).getStack().is(EnthalpyItems.GEAR_DIE.get()),
                        "Native tier installers must retain the shared die, feed and paid progress");
            }));
            test.assertTrue(restored.lineCount() == 9 && restored.progressTicks(0) == paid
                            && restored.getInventorySlots(null).get(3).getStack().is(EnthalpyItems.GEAR_DIE.get()),
                    "The nine-line factory must restore the shared die and paid progress from disk");
            test.getLevel().setBlockEntity(restored);
            var slots = restored.getInventorySlots(null);
            slots.get(4).setStack(new ItemStack(Items.IRON_INGOT, 4));
            slots.get(6).setStack(new ItemStack(Items.IRON_INGOT));
            test.runAfterDelay(127, () -> {
                test.assertTrue(slots.getFirst().isEmpty() && slots.get(4).isEmpty()
                                && slots.get(1).getStack().is(EnthalpyItems.IRON_GEAR.get())
                                && slots.get(5).getStack().is(EnthalpyItems.IRON_GEAR.get())
                                && slots.get(6).getStack().is(Items.IRON_INGOT) && slots.get(7).isEmpty()
                                && slots.get(3).getStack().is(EnthalpyItems.GEAR_DIE.get()) && restored.energy().getEnergy() == 0,
                        "Two columns must reuse one die and pay exactly two gear batches");
                test.succeed();
            });
        });
    }

    @GameTest(template = "phase2", timeoutTicks = 155)
    public static void crystallizingUsesOneSharedFeedAndBillsOnlyCompletedBatches(GameTestHelper test) {
        var tile = place(test, MACHINE, Variant.BASIC_CRYSTALLIZING);
        var level = test.getLevel();
        var pos = tile.getBlockPos();
        var rear = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, RelativeSide.BACK.getDirection(tile.getDirection()));
        var brine = MekanismFluids.BRINE.get();
        var slots = tile.getInventorySlots(null);
        test.assertTrue(rear != null && rear.getTanks() == 1
                        && rear.fill(new FluidStack(Fluids.WATER, 500), FluidAction.SIMULATE) == 500
                        && rear.fill(new FluidStack(Fluids.LAVA, 500), FluidAction.EXECUTE) == 0
                        && rear.fill(new FluidStack(brine, 1_999), FluidAction.EXECUTE) == 1_999
                        && rear.drain(2_000, FluidAction.EXECUTE).isEmpty(),
                "The rear capability must offer one fill-only water or brine tank and reject unlisted liquids");
        for (int line = 0; line < tile.lineCount(); line++) {
            slots.get(crystallizerInput(line)).setStack(MekanismItems.SALT.asStack());
        }
        slots.get(1).setStack(MekanismItems.SALT.asStack(63));
        tile.energy().setEnergy(3 * SALT_ENERGY);
        test.runAfterDelay(8, () -> {
            test.assertTrue(tile.progressTicks(1) == 0 && tile.progressTicks(2) == 0 && tile.energy().getEnergy() == 3 * SALT_ENERGY,
                    "Partial fluid doses must not advance any column");
            test.assertTrue(rear.fill(new FluidStack(brine, 2_001), FluidAction.EXECUTE) == 2_001, "The full two doses must fit");
            test.runAfterDelay(64, () -> {
                for (int line : List.of(1, 2)) {
                    int base = crystallizerInput(line);
                    test.assertTrue(slots.get(base).isEmpty()
                                    && ItemStack.matches(slots.get(base + 1).getStack(), MekanismItems.SALT.asStack(2)),
                            "Every available column must independently consume one seed and settle two salt");
                }
                test.assertTrue(slots.getFirst().getStack().is(MekanismItems.SALT.get())
                                && slots.get(1).getStack().getCount() == 63 && tile.progressTicks(0) == 0
                                && tile.liquid().isEmpty() && tile.energy().getEnergy() == SALT_ENERGY,
                        "The blocked column must spend neither fluid nor energy");
                slots.get(1).setStack(ItemStack.EMPTY);
                test.assertTrue(rear.fill(new FluidStack(brine, 2_000), FluidAction.EXECUTE) == 2_000, "One fresh dose must fit");
                test.runAfterDelay(64, () -> {
                    test.assertTrue(slots.getFirst().isEmpty() && ItemStack.matches(slots.get(1).getStack(), MekanismItems.SALT.asStack(2))
                                    && tile.liquid().isEmpty() && tile.energy().getEnergy() == 0,
                            "Unblocking the third column must settle exactly one additional dose and batch");
                    test.succeed();
                });
            });
        });
    }

    @GameTest(template = "phase2", timeoutTicks = 110)
    public static void paidCrystallizingAndBrineSurviveNativeInstallersAndRegionRead(GameTestHelper test) {
        var tile = place(test, MACHINE, Variant.CRYSTALLIZER);
        tile.getInventorySlots(null).getFirst().setStack(MekanismItems.SALT.asStack());
        tile.liquid().setStack(MekanismFluids.BRINE.asStack(3_000));
        tile.energy().setEnergy(SALT_ENERGY);
        test.runAfterDelay(12, () -> {
            int paid = tile.progressTicks(0);
            long energy = tile.energy().getEnergy();
            test.assertTrue(paid > 0 && energy == SALT_ENERGY - 60L * paid, "The single machine must have partially paid for crystallizing");
            test.assertTrue(MachineUpgrades.installComponent(tile, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack()) == InstallResult.INSTALLED
                            && MachineUpgrades.installAugment(tile, 0, EnthalpyItems.ENERGY_COIL_AUGMENT.toStack()) == InstallResult.INSTALLED,
                    "Both shared upgrades must be installable while a batch is paid");
            tile.getComponent().addUpgrades(Upgrade.ENERGY, 8);
            Consumer<SolidProcessorTile> assertState = current ->
                    test.assertTrue(current.progressTicks(0) == paid && current.energy().getEnergy() == energy
                                    && current.liquid().getFluidAmount() == 3_000 && current.liquid().getFluid().is(MekanismFluids.BRINE.get())
                                    && current.getInventorySlots(null).getFirst().getStack().is(MekanismItems.SALT.get())
                                    && MachineUpgrades.augment(current, 0).is(EnthalpyItems.ENERGY_COIL_AUGMENT.get()),
                            "Native upgrades and disk restore must retain brine, seed, paid work and augmentation");
            var restored = readRegion(test, upgradeAll(test, tile, List.of(
                    Variant.BASIC_CRYSTALLIZING, Variant.ADVANCED_CRYSTALLIZING, Variant.ELITE_CRYSTALLIZING, Variant.ULTIMATE_CRYSTALLIZING), assertState));
            assertState.accept(restored);
            test.getLevel().setBlockEntity(restored);
            test.runAfterDelay(63, () -> {
                var slots = restored.getInventorySlots(null);
                test.assertTrue(slots.getFirst().isEmpty() && ItemStack.matches(slots.get(1).getStack(), MekanismItems.SALT.asStack(2))
                                && restored.liquid().getFluidAmount() == 1_000 && restored.energy().getEnergy() == 0,
                        "The resumed batch must keep its original price and complete exactly once");
                test.succeed();
            });
        });
    }

    @GameTest(template = "phase2", timeoutTicks = 210)
    public static void brewingChecksPotionContentsAndCompletesTwoStagesThroughNativePorts(GameTestHelper test) {
        var tile = place(test, MACHINE, Variant.BREWER);
        var level = test.getLevel();
        var pos = tile.getBlockPos();
        var side = tile.getDirection();
        var input = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, RelativeSide.LEFT.getDirection(side));
        var reagent = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, RelativeSide.RIGHT.getDirection(side));
        var output = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, RelativeSide.FRONT.getDirection(side));
        var water = PotionContents.createItemStack(Items.POTION, Potions.WATER);
        var awkward = PotionContents.createItemStack(Items.POTION, Potions.AWKWARD);
        var nightVision = PotionContents.createItemStack(Items.POTION, Potions.NIGHT_VISION);
        var swiftness = PotionContents.createItemStack(Items.POTION, Potions.SWIFTNESS);
        var emptyBottle = new ItemStack(Items.GLASS_BOTTLE);
        test.assertTrue(input != null && reagent != null && output != null
                        && ItemStack.matches(input.insertItem(0, emptyBottle, false), emptyBottle)
                        && input.insertItem(0, swiftness, true).isEmpty()
                        && input.insertItem(0, water, false).isEmpty()
                        && reagent.insertItem(0, new ItemStack(Items.GOLDEN_CARROT), false).isEmpty(),
                "Each item port must enforce the data-driven potion or reagent ingredients");
        tile.energy().setEnergy(2 * BREWING_ENERGY);
        test.runAfterDelay(8, () -> {
            var slots = tile.getInventorySlots(null);
            test.assertTrue(tile.progressTicks(0) == 0 && tile.energy().getEnergy() == 2 * BREWING_ENERGY
                            && ItemStack.matches(slots.getFirst().getStack(), water),
                    "A water potion and golden carrot must not start brewing");
            slots.get(3).setStack(new ItemStack(Items.NETHER_WART));
            test.runAfterDelay(85, () -> {
                var product = output.extractItem(0, 1, false);
                test.assertTrue(ItemStack.matches(product, awkward) && slots.get(3).isEmpty()
                                && tile.energy().getEnergy() == BREWING_ENERGY,
                        "One nether wart and 2400 J must brew one awkward potion");
                test.assertTrue(input.insertItem(0, product, false).isEmpty()
                                && reagent.insertItem(0, new ItemStack(Items.GOLDEN_CARROT), false).isEmpty(),
                        "The first output must be a valid feed for the next stage");
                test.runAfterDelay(85, () -> {
                    test.assertTrue(ItemStack.matches(output.extractItem(0, 1, false), nightVision)
                                    && slots.getFirst().isEmpty() && slots.get(3).isEmpty() && tile.energy().getEnergy() == 0,
                            "The second stage must brew an actual night vision potion with one reagent and 2400 J");
                    test.succeed();
                });
            });
        });
    }

    @GameTest(template = "phase2", timeoutTicks = 205)
    public static void brewingPreservesPaidBatchesAndDoesNotReuseAReagentDose(GameTestHelper test) {
        var tile = place(test, MACHINE, Variant.BREWER);
        var water = PotionContents.createItemStack(Items.POTION, Potions.WATER);
        var awkward = PotionContents.createItemStack(Items.POTION, Potions.AWKWARD);
        tile.getInventorySlots(null).getFirst().setStack(water.copy());
        tile.getInventorySlots(null).get(3).setStack(new ItemStack(Items.NETHER_WART, 2));
        tile.energy().setEnergy(3 * BREWING_ENERGY);
        test.runAfterDelay(12, () -> {
            int paid = tile.progressTicks(0);
            long energy = tile.energy().getEnergy();
            test.assertTrue(paid > 0 && energy == 3 * BREWING_ENERGY - 30L * paid,
                    "The single brewer must have a paid batch");
            Consumer<SolidProcessorTile> verify = current -> test.assertTrue(current.progressTicks(0) == paid
                            && current.energy().getEnergy() == energy
                            && ItemStack.matches(current.getInventorySlots(null).getFirst().getStack(), water)
                            && ItemStack.matches(current.getInventorySlots(null).get(3).getStack(), new ItemStack(Items.NETHER_WART, 2)),
                    "Native upgrades and disk restore must keep potion contents, reagent quantity and paid work");
            var restored = readRegion(test, upgradeAll(test, tile, List.of(
                    Variant.BASIC_BREWING, Variant.ADVANCED_BREWING, Variant.ELITE_BREWING, Variant.ULTIMATE_BREWING), verify));
            verify.accept(restored);
            test.getLevel().setBlockEntity(restored);
            var slots = restored.getInventorySlots(null);
            slots.get(4).setStack(water.copy());
            slots.get(6).setStack(water.copy());
            slots.get(7).setStack(awkward.copy());
            test.runAfterDelay(85, () -> {
                test.assertTrue(ItemStack.matches(slots.get(1).getStack(), awkward) && ItemStack.matches(slots.get(5).getStack(), awkward)
                                && slots.get(3).isEmpty() && ItemStack.matches(slots.get(6).getStack(), water)
                                && restored.progressTicks(2) == 0 && restored.energy().getEnergy() == BREWING_ENERGY,
                        "Two doses must pay for exactly two columns while a blocked column keeps its bottle");
                slots.get(7).setStack(ItemStack.EMPTY);
                test.runAfterDelay(8, () -> {
                    test.assertTrue(restored.progressTicks(2) == 0 && restored.energy().getEnergy() == BREWING_ENERGY,
                            "An unblocked column still needs a complete reagent dose");
                    slots.get(3).setStack(new ItemStack(Items.NETHER_WART));
                    test.runAfterDelay(83, () -> {
                        test.assertTrue(slots.get(6).isEmpty() && slots.get(3).isEmpty() && restored.energy().getEnergy() == 0
                                        && ItemStack.matches(slots.get(7).getStack(), awkward),
                                "The third batch must only settle after receiving another dose");
                        test.succeed();
                    });
                });
            });
        });
    }

    @GameTest(template = "phase2", timeoutTicks = 245)
    public static void nativeAssemblicatorCraftsTheGearDieFromPressedParts(GameTestHelper test) {
        var press = place(test, MACHINE, Variant.ULTIMATE_PRESSING);
        var assemblerPos = new BlockPos(2, 1, 0);
        test.setBlock(assemblerPos, MekanismBlocks.FORMULAIC_ASSEMBLICATOR.get());
        TileEntityFormulaicAssemblicator assembler = test.getBlockEntity(assemblerPos);
        assembler.getFormulaSlot().setStack(MekanismItems.CRAFTING_FORMULA.asStack());
        var itemConfig = assembler.getConfig().getConfig(TransmissionType.ITEM);
        itemConfig.setDataType(DataType.OUTPUT, RelativeSide.FRONT);
        var level = test.getLevel();
        var pressOutput = level.getCapability(Capabilities.ItemHandler.BLOCK, press.getBlockPos(),
                RelativeSide.FRONT.getDirection(press.getDirection()));
        var assembledOutput = level.getCapability(Capabilities.ItemHandler.BLOCK, assembler.getBlockPos(),
                RelativeSide.FRONT.getDirection(assembler.getDirection()));
        test.assertTrue(pressOutput != null && assembledOutput != null, "Both machines must expose a native output");

        var pressSlots = press.getInventorySlots(null);
        for (int index : List.of(0, 4, 6, 8)) {
            pressSlots.get(index).setStack(new ItemStack(item("invar_ingot")));
        }
        press.energy().setEnergy(4 * PLATE_ENERGY);
        test.runAfterDelay(123, () -> {
            var assemblerSlots = assembler.getInventorySlots(null);
            int firstGridSlot = 19;
            int[] platePositions = {1, 3, 5, 7};
            for (int column = 0; column < platePositions.length; column++) {
                ItemStack plate = pressOutput.extractItem(column, 1, false);
                test.assertTrue(plate.is(item("invar_plate")), "The auto-crafter must receive a physically pressed plate");
                assemblerSlots.get(firstGridSlot + platePositions[column]).setStack(plate);
            }
            assemblerSlots.get(firstGridSlot + 4).setStack(new ItemStack(item("diamond_gear")));
            assembler.encodeFormula();
            test.runAfterDelay(3, () -> {
                assembler.nextMode();
                test.assertTrue(assembler.hasValidFormula() && assembler.getAutoMode() && press.energy().getEnergy() == 0,
                        "The unmodified Mekanism assembler must encode and start the MKE shaped recipe");
                var energy = assembler.getEnergyContainer();
                long supplied = energy.getMaxEnergy();
                energy.setEnergy(supplied);
                test.runAfterDelay(88, () -> {
                    test.assertTrue(ItemStack.matches(assembledOutput.extractItem(0, 2, false), EnthalpyItems.GEAR_DIE.toStack())
                                    && assemblerSlots.subList(1, firstGridSlot + 9).stream().allMatch(slot -> slot.isEmpty())
                                    && assembler.hasValidFormula() && energy.getEnergy() < supplied,
                            "The native automation must consume exactly four plates and one diamond gear, producing one gear die");
                    test.succeed();
                });
            });
        });
    }

    static SolidProcessorTile upgradeAll(GameTestHelper test, SolidProcessorTile tile, List<Variant> tiers,
                                                  Consumer<SolidProcessorTile> verify) {
        var pos = tile.getBlockPos();
        var player = test.makeMockServerPlayerInLevel();
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2);
        try {
            for (var tier : tiers) {
                var installer = switch (tier.lines()) {
                    case 3 -> MekanismItems.BASIC_TIER_INSTALLER.asStack();
                    case 5 -> MekanismItems.ADVANCED_TIER_INSTALLER.asStack();
                    case 7 -> MekanismItems.ELITE_TIER_INSTALLER.asStack();
                    case 9 -> MekanismItems.ULTIMATE_TIER_INSTALLER.asStack();
                    default -> throw new IllegalArgumentException("No installer for " + tier);
                };
                player.setItemInHand(InteractionHand.MAIN_HAND, installer);
                var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
                test.assertTrue(installer.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction()
                                && test.getLevel().getBlockState(pos).is(tier.block()), "The installer must advance to " + tier);
                tile = (SolidProcessorTile) test.getLevel().getBlockEntity(pos);
                test.assertTrue(tile.lineCount() == tier.lines(), "The new block must have its native line count");
                verify.accept(tile);
            }
            return tile;
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    static SolidProcessorTile readRegion(GameTestHelper test, SolidProcessorTile tile) {
        var level = test.getLevel();
        var pos = tile.getBlockPos();
        level.getChunkSource().save(true);
        var data = level.getChunkSource().chunkMap.read(new ChunkPos(pos)).join().orElseThrow();
        var saved = data.getList("block_entities", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast)
                .filter(tag -> tag.getInt("x") == pos.getX() && tag.getInt("y") == pos.getY() && tag.getInt("z") == pos.getZ())
                .findFirst().orElseThrow();
        var restored = (SolidProcessorTile) BlockEntity.loadStatic(pos, tile.getBlockState(), saved, level.registryAccess());
        restored.setLevel(level);
        return restored;
    }

    private static SolidProcessorTile place(GameTestHelper test, BlockPos pos, Variant variant) {
        test.setBlock(pos, variant.block());
        return test.getBlockEntity(pos);
    }

    private static void assertCentrifuged(GameTestHelper test, SolidProcessorTile tile, int line) {
        int base = centrifugeInput(line);
        var slots = tile.getInventorySlots(null);
        test.assertTrue(slots.get(base).isEmpty() && tile.progressTicks(line) == 0
                        && ItemStack.matches(slots.get(base + 1).getStack(), new ItemStack(Items.DIRT))
                        && ItemStack.matches(slots.get(base + 2).getStack(), new ItemStack(Items.WHEAT)),
                "Each completed centrifuging batch must produce one dirt and one wheat");
    }

    private static Item item(String name) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("mekenthalpy", name)).orElseThrow();
    }

    private static int centrifugeInput(int line) {
        return line == 0 ? 0 : 3 * line + 1;
    }

    private static int crystallizerInput(int line) {
        return line == 0 ? 0 : 2 * line + 1;
    }
}
