package dev.mekenthalpy.tests;

import dev.mekenthalpy.integration.mekanism.AugmentableMachineEnergy;
import dev.mekenthalpy.integration.mekanism.MekanismMachineSupport;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import dev.mekenthalpy.upgrade.MachineUpgrades.InstallResult;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.RelativeSide;
import mekanism.api.Upgrade;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.inventory.IInventorySlot;
import mekanism.api.recipes.cache.CachedRecipe.OperationTracker.RecipeError;
import mekanism.api.recipes.inputs.InputHelper;
import mekanism.common.content.blocktype.FactoryType;
import mekanism.common.inventory.container.slot.InventoryContainerSlot;
import mekanism.common.inventory.container.tile.MekanismTileContainer;
import mekanism.common.inventory.slot.InputInventorySlot;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismChemicals;
import mekanism.common.registries.MekanismContainerTypes;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tier.FactoryTier;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.component.config.slot.InventorySlotInfo;
import mekanism.common.tile.factory.TileEntityFactory;
import mekanism.common.tile.factory.TileEntityItemStackChemicalToItemStackFactory;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.machine.TileEntityEnergizedSmelter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.fml.ModList;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class NativeFactoryIntegrationTest {
    private static final BlockPos MACHINE = new BlockPos(0, 1, 0);

    @GameTest(template = "phase2")
    public static void nativeMachineAndFactoryInputsOnlyAcceptSealsByHand(GameTestHelper test) {
        var seal = EnthalpyItems.SLOT_SEAL.toStack();
        for (FactoryType type : FactoryType.values()) {
            test.setBlock(MACHINE, type.getBaseBlock().get());
            TileEntityMekanism machine = test.getBlockEntity(MACHINE);
            var inputs = machine.getInventorySlots(null).stream().filter(InputInventorySlot.class::isInstance).toList();
            test.assertTrue(inputs.size() == (type == FactoryType.COMBINING ? 2 : 1), "Expected the native recipe inputs for " + type);
            for (var input : inputs) {
                assertSealable(test, input, seal);
            }
            for (FactoryTier tier : FactoryTier.values()) {
                var factory = place(test, MACHINE, tier, type);
                for (var input : slots(factory, DataType.INPUT)) {
                    assertSealable(test, input, seal);
                }
                if (type == FactoryType.COMBINING) {
                    assertSealable(test, slots(factory, DataType.EXTRA).getFirst(), seal);
                }
            }
        }
        test.succeed();
    }

    private static void assertSealable(GameTestHelper test, IInventorySlot input, ItemStack seal) {
        test.assertTrue(ItemStack.matches(input.insertItem(seal, Action.EXECUTE, AutomationType.EXTERNAL), seal)
                        && input.insertItem(seal, Action.SIMULATE, AutomationType.MANUAL).isEmpty() && input.isEmpty()
                        && input.insertItem(seal, Action.EXECUTE, AutomationType.MANUAL).isEmpty(),
                "The native slot must accept only manual placement and simulation must leave it empty");
        test.assertTrue(ItemStack.matches(input.getStack(), seal)
                        && InputHelper.getInputHandler(input, RecipeError.NOT_ENOUGH_INPUT).getInput().isEmpty()
                        && input.extractItem(1, Action.EXECUTE, AutomationType.INTERNAL).isEmpty()
                        && ItemStack.matches(input.extractItem(1, Action.EXECUTE, AutomationType.MANUAL), seal),
                "Inventory must retain the native seal while recipes see an empty input and only players can extract it");
    }

    @GameTest(template = "phase2", timeoutTicks = 520)
    @SuppressWarnings("removal")
    public static void nativeSortingSkipsNamedSealsAndInstallersKeepTheirPositions(GameTestHelper test) {
        test.setBlock(MACHINE, MekanismBlocks.ENERGIZED_SMELTER.get());
        TileEntityEnergizedSmelter smelter = test.getBlockEntity(MACHINE);
        var level = test.getLevel();
        var pos = smelter.getBlockPos();
        var player = test.makeMockServerPlayerInLevel();
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2);
        var firstSeal = EnthalpyItems.SLOT_SEAL.toStack();
        firstSeal.set(DataComponents.CUSTOM_NAME, Component.literal("First seal"));
        var secondSeal = EnthalpyItems.SLOT_SEAL.toStack();
        secondSeal.set(DataComponents.CUSTOM_NAME, Component.literal("Second seal"));
        try {
            var menu = new MekanismTileContainer<>(MekanismContainerTypes.ENERGIZED_SMELTER, 1, player.getInventory(), smelter);
            var input = smelter.getInventorySlots(null).stream().filter(InputInventorySlot.class::isInstance).findFirst().orElseThrow();
            test.assertTrue(clickInput(player, menu, input, firstSeal.copy()).isEmpty(), "The single machine menu must place the first seal");
            var tiers = List.of(FactoryTier.BASIC, FactoryTier.ADVANCED, FactoryTier.ELITE, FactoryTier.ULTIMATE);
            var installers = List.of(MekanismItems.BASIC_TIER_INSTALLER.asStack(), MekanismItems.ADVANCED_TIER_INSTALLER.asStack(),
                    MekanismItems.ELITE_TIER_INSTALLER.asStack(), MekanismItems.ULTIMATE_TIER_INSTALLER.asStack());
            for (int i = 0; i < tiers.size(); i++) {
                var installer = installers.get(i);
                player.setItemInHand(InteractionHand.MAIN_HAND, installer);
                var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
                test.assertTrue(installer.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction()
                                && level.getBlockState(pos).is(MekanismBlocks.getFactory(tiers.get(i), FactoryType.SMELTING).get()),
                        "The native installer must create the expected smelting factory");
                var tile = (TileEntityFactory<?>) level.getBlockEntity(pos);
                var slots = slots(tile, DataType.INPUT);
                test.assertTrue(ItemStack.matches(slots.getFirst().getStack(), firstSeal), "The first seal must survive every installer");
                if (i == 0) {
                    var factoryMenu = new MekanismTileContainer<>(MekanismContainerTypes.FACTORY, 1, player.getInventory(), tile);
                    test.assertTrue(clickInput(player, factoryMenu, slots.get(2), secondSeal.copy()).isEmpty(),
                            "The native factory menu must place a second distinguishable seal");
                    if (!tile.isSorting()) {
                        tile.toggleSorting();
                    }
                }
                test.assertTrue(tile.isSorting() && ItemStack.matches(slots.get(2).getStack(), secondSeal),
                        "The installer must retain sorting and the second seal at its original position");
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }

        var tile = (TileEntityFactory<?>) level.getBlockEntity(pos);
        tile.getConfig().getConfig(TransmissionType.ITEM).setDataType(DataType.INPUT, RelativeSide.LEFT);
        var port = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, RelativeSide.LEFT.getDirection(tile.getDirection()));
        var batch = new ItemStack(Items.RAW_IRON, 7);
        test.assertTrue(port != null && ItemStack.matches(port.insertItem(0, batch, false), batch)
                        && port.insertItem(1, batch, false).isEmpty(), "A native item capability must bypass the sealed input");
        test.runAfterDelay(5, () -> {
            var inputs = slots(tile, DataType.INPUT);
            for (int i = 0; i < inputs.size(); i++) {
                ItemStack expected = i == 0 ? firstSeal : i == 2 ? secondSeal : new ItemStack(Items.RAW_IRON);
                test.assertTrue(ItemStack.matches(inputs.get(i).getStack(), expected), "Native sorting must spread feed over open lanes only");
            }
            long fee = tile.getEnergyContainer().getEnergyPerTick() * tile.getTicksRequired();
            tile.getEnergyContainer().setEnergy(fee * 7);
            test.runAfterDelay(tile.getTicksRequired() + 5, () -> {
                var outputs = slots(tile, DataType.OUTPUT);
                for (int i = 0; i < outputs.size(); i++) {
                    var expected = i == 0 || i == 2 ? ItemStack.EMPTY : new ItemStack(Items.IRON_INGOT);
                    test.assertTrue(ItemStack.matches(outputs.get(i).getStack(), expected), "Exactly the open lanes must produce an ingot");
                }
                test.assertTrue(tile.getEnergyContainer().getEnergy() == 0
                                && ItemStack.matches(inputs.get(0).getStack(), firstSeal) && ItemStack.matches(inputs.get(2).getStack(), secondSeal),
                        "Seven recipes must consume exactly seven fees and preserve both seals");
                test.assertTrue(ItemStack.matches(inputs.getFirst().extractItem(1, Action.EXECUTE, AutomationType.MANUAL), firstSeal)
                                && port.insertItem(0, new ItemStack(Items.RAW_IRON), false).isEmpty(), "Manual removal must reopen the first lane");
                tile.getEnergyContainer().setEnergy(fee);
                test.runAfterDelay(tile.getTicksRequired() + 5, () -> {
                    test.assertTrue(ItemStack.matches(outputs.getFirst().getStack(), new ItemStack(Items.IRON_INGOT))
                                    && inputs.getFirst().isEmpty() && ItemStack.matches(inputs.get(2).getStack(), secondSeal)
                                    && tile.getEnergyContainer().getEnergy() == 0,
                            "Only the reopened lane must consume the eighth fee and produce its first ingot");
                    test.succeed();
                });
            });
        });
    }

    private static ItemStack clickInput(ServerPlayer player, AbstractContainerMenu menu, IInventorySlot input, ItemStack carried) {
        player.containerMenu = menu;
        var slot = menu.slots.stream().filter(candidate -> candidate instanceof InventoryContainerSlot machine && machine.getInventorySlot() == input)
                .findFirst().orElseThrow();
        menu.setCarried(carried);
        menu.clicked(slot.index, 0, ClickType.PICKUP, player);
        var result = menu.getCarried().copy();
        menu.setCarried(ItemStack.EMPTY);
        player.closeContainer();
        return result;
    }

    @GameTest(template = "phase2")
    public static void officialFactoryMatrixUsesBothPartsOnEveryTier(GameTestHelper test) {
        for (FactoryType type : FactoryType.values()) {
            if (!type.getBaseBlock().getId().getNamespace().equals("mekanism")) continue;
            test.setBlock(MACHINE, type.getBaseBlock().get());
            TileEntityMekanism single = test.getBlockEntity(MACHINE);
            test.assertTrue(MachineUpgrades.installComponent(single, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack()) == InstallResult.INSTALLED
                    && MachineUpgrades.installAugment(single, 0, EnthalpyItems.ENERGY_COIL_AUGMENT.toStack()) == InstallResult.INSTALLED,
                    "Every native factory family starts accepting these parts on its single machine: " + type);
        }
        for (FactoryTier tier : FactoryTier.values()) {
            for (FactoryType type : FactoryType.values()) {
                var tile = place(test, MACHINE, tier, type);
                equip(test, tile);
                test.assertTrue(slots(tile, DataType.INPUT).size() == tier.processes, "The upstream factory must retain its production line count");
            }
        }
        test.succeed();
    }

    @GameTest(template = "phase2", timeoutTicks = 300)
    public static void itemFactoriesDebitDiscountedEnergyAndIsolateABlockedLine(GameTestHelper test) {
        var smelting = new Job(FactoryType.SMELTING, new ItemStack(Items.RAW_IRON), new ItemStack(Items.IRON_INGOT));
        var enriching = new Job(FactoryType.ENRICHING, new ItemStack(Items.GLOWSTONE), new ItemStack(Items.GLOWSTONE_DUST, 4));
        var crushing = new Job(FactoryType.CRUSHING, new ItemStack(Items.BONE), new ItemStack(Items.BONE_MEAL, 6));
        verifyFullFactories(test, List.of(smelting, enriching, crushing));
    }

    @GameTest(template = "phase2", timeoutTicks = 300)
    public static void combiningAndSawingKeepSecondaryInputsAndOutputs(GameTestHelper test) {
        var combining = new Job(FactoryType.COMBINING, new ItemStack(Items.FLINT), new ItemStack(Items.GRAVEL));
        var sawing = new Job(FactoryType.SAWING, new ItemStack(Items.BOOKSHELF), new ItemStack(Items.OAK_PLANKS, 6));
        verifyFullFactories(test, List.of(combining, sawing));
    }

    @GameTest(template = "phase2", timeoutTicks = 300)
    public static void sharedChemicalsStillFeedAllLanesWithDiscountedEnergy(GameTestHelper test) {
        var compressing = new Job(FactoryType.COMPRESSING, new ItemStack(Items.GLOWSTONE_DUST), mekItem("ingot_refined_glowstone", 1));
        var purifying = new Job(FactoryType.PURIFYING, mekItem("osmium_ore", 1), mekItem("clump_osmium", 3));
        var injecting = new Job(FactoryType.INJECTING, new ItemStack(Items.DIRT), new ItemStack(Items.MUD));
        var infusing = new Job(FactoryType.INFUSING, new ItemStack(Items.BLACKSTONE), new ItemStack(Items.GILDED_BLACKSTONE));
        verifyFullFactories(test, List.of(compressing, purifying, injecting, infusing));
    }

    @GameTest(template = "phase2")
    @SuppressWarnings("removal")
    public static void extraTierInstallerProtectsPartsAndAllowsAnUnmodifiedConversion(GameTestHelper test) {
        if (!ModList.get().isLoaded("mekanism_extras")) {
            test.succeed();
            return;
        }
        var tile = place(test, MACHINE, FactoryTier.ULTIMATE, FactoryType.CRUSHING);
        equip(test, tile);
        var level = test.getLevel();
        var pos = tile.getBlockPos();
        var player = test.makeMockServerPlayerInLevel();
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2);
        var installerId = ResourceLocation.fromNamespaceAndPath("mekanism_extras", "absolute_tier_installer");
        var factoryId = ResourceLocation.fromNamespaceAndPath("mekanism_extras", "absolute_crushing_factory");
        var installer = new ItemStack(BuiltInRegistries.ITEM.get(installerId));
        player.setItemInHand(InteractionHand.MAIN_HAND, installer);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
        var context = new UseOnContext(player, InteractionHand.MAIN_HAND, hit);
        try {
            test.assertTrue(!installer.isEmpty() && installer.useOn(context) == InteractionResult.FAIL && !tile.isRemoved()
                            && MachineUpgrades.augment(tile, 0).is(EnthalpyItems.ENERGY_COIL_AUGMENT.get()),
                    "The Extras installer must preserve the native machine and its installed parts");
            MachineUpgrades.removeAugment(tile, 0);
            tile.getEnergyContainer().setEnergy(tile.getEnergyContainer().getMaxEnergy());
            MachineUpgrades.removeComponent(tile);
            test.assertTrue(installer.useOn(context) == InteractionResult.FAIL && !tile.isRemoved(),
                    "An over-capacity native buffer must also survive the attempted conversion");
            tile.getEnergyContainer().setEnergy(tile.getEnergyContainer().getMaxEnergy());
            test.assertTrue(installer.useOn(context).consumesAction()
                            && level.getBlockState(pos).is(BuiltInRegistries.BLOCK.get(factoryId))
                            && level.getBlockEntity(pos) instanceof TileEntityMekanism converted
                            && !MekanismMachineSupport.supports(converted)
                            && !(MekanismMachineSupport.energy(converted) instanceof AugmentableMachineEnergy<?>),
                    "An unmodified Extras upgrade must still work and use the original Extras energy implementation");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    @GameTest(template = "phase2", timeoutTicks = 290)
    @SuppressWarnings("removal")
    public static void nativeInstallersMigrateAnActiveCrushingLaneAndBothParts(GameTestHelper test) {
        var tile = place(test, MACHINE, FactoryTier.BASIC, FactoryType.CRUSHING);
        tile.getComponent().addUpgrades(Upgrade.ENERGY, 4);
        long rate = equip(test, tile);
        int duration = tile.getTicksRequired();
        slots(tile, DataType.INPUT).get(2).setStack(new ItemStack(Items.BONE));
        tile.getEnergyContainer().setEnergy(rate * duration);
        test.runAfterDelay(10, () -> {
            int paid = tile.getProgress(2);
            long stored = tile.getEnergyContainer().getEnergy();
            test.assertTrue(paid > 0 && stored == rate * (duration - paid), "The old line must have paid partial progress");
            var level = test.getLevel();
            var pos = tile.getBlockPos();
            var player = test.makeMockServerPlayerInLevel();
            NetworkRegistry.configureMockConnection(player.connection.getConnection());
            player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2);
            var installers = List.of(MekanismItems.ADVANCED_TIER_INSTALLER.asStack(), MekanismItems.ELITE_TIER_INSTALLER.asStack(),
                    MekanismItems.ULTIMATE_TIER_INSTALLER.asStack());
            var tiers = List.of(FactoryTier.ADVANCED, FactoryTier.ELITE, FactoryTier.ULTIMATE);
            try {
                for (int i = 0; i < tiers.size(); i++) {
                    player.setItemInHand(InteractionHand.MAIN_HAND, installers.get(i));
                    var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
                    test.assertTrue(installers.get(i).useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction()
                                    && level.getBlockState(pos).is(MekanismBlocks.getFactory(tiers.get(i), FactoryType.CRUSHING).get()),
                            "The native tool must advance to " + tiers.get(i));
                    var upgraded = (TileEntityFactory<?>) level.getBlockEntity(pos);
                    test.assertTrue(upgraded.getProgress(2) == paid && slots(upgraded, DataType.INPUT).get(2).getStack().is(Items.BONE)
                                    && upgraded.getEnergyContainer().getEnergy() == stored && upgraded.getEnergyContainer().getEnergyPerTick() == rate
                                    && MachineUpgrades.component(upgraded).is(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.get())
                                    && MachineUpgrades.augment(upgraded, 0).is(EnthalpyItems.ENERGY_COIL_AUGMENT.get()),
                            "Each upgraded factory must keep the correct lane, paid energy and active parts");
                    for (int line = 3; line < tiers.get(i).processes; line++) {
                        test.assertTrue(upgraded.getProgress(line) == 0 && slots(upgraded, DataType.INPUT).get(line).isEmpty(),
                                "New lanes must start empty");
                    }
                }
            } finally {
                level.getServer().getPlayerList().remove(player);
            }
            var ultimate = (TileEntityFactory<?>) level.getBlockEntity(pos);
            test.runAfterDelay(duration - paid + 5, () -> {
                test.assertTrue(ItemStack.matches(slots(ultimate, DataType.OUTPUT).get(2).getStack(), new ItemStack(Items.BONE_MEAL, 6))
                                && ultimate.getEnergyContainer().getEnergy() == 0 && slots(ultimate, DataType.INPUT).get(2).isEmpty(),
                        "The carried work must finish once and consume only its remaining discounted energy");
                test.succeed();
            });
        });
    }

    private static void verifyFullFactories(GameTestHelper test, List<Job> jobs) {
        var runs = new ArrayList<Run>();
        int duration = 0;
        for (int i = 0; i < jobs.size(); i++) {
            var job = jobs.get(i);
            var tile = place(test, MACHINE.offset(i % 2, 0, i / 2), FactoryTier.ULTIMATE, job.type());
            tile.getComponent().addUpgrades(Upgrade.ENERGY, 4);
            long rate = equip(test, tile);
            duration = Math.max(duration, tile.getTicksRequired());
            prepareSecondInput(tile, job.type());
            for (var slot : slots(tile, DataType.INPUT)) {
                slot.setStack(job.input().copy());
            }
            boolean blocked = job.type() == FactoryType.SMELTING;
            if (blocked) {
                slots(tile, DataType.OUTPUT).get(8).setStack(new ItemStack(Items.COBBLESTONE, 64));
            }
            long budget = 9L * rate * tile.getTicksRequired();
            tile.getEnergyContainer().setEnergy(budget);
            test.assertTrue(tile.getEnergyContainer().getEnergy() == budget, "The initial energy must cover exactly nine discounted batches");
            runs.add(new Run(tile, job, rate, budget));
        }
        int finish = duration + 4;
        test.runAfterDelay(10, () -> {
            for (var run : runs) {
                var tile = run.tile();
                boolean blocked = run.job().type() == FactoryType.SMELTING;
                int paid = tile.getProgress(0);
                test.assertTrue(paid > 0 && tile.getEnergyContainer().getEnergy() == run.budget() - paid * run.rate() * (blocked ? 8 : 9)
                                && tile.getProgress(8) == (blocked ? 0 : paid),
                        "Actual native recipe debits must use the energy upgrades and charge only advancing lanes");
                if (blocked) {
                    slots(tile, DataType.OUTPUT).get(8).setStack(ItemStack.EMPTY);
                }
            }
            test.runAfterDelay(finish, () -> {
                for (var run : runs) {
                    boolean sawing = run.job().type() == FactoryType.SAWING;
                    var outputs = slots(run.tile(), DataType.OUTPUT);
                    for (int i = 0; i < 9; i++) {
                        test.assertTrue(ItemStack.matches(outputs.get(sawing ? i * 2 : i).getStack(), run.job().output()),
                                run.job().type() + " must finish line " + (i + 1) + " with its native output");
                        if (sawing) {
                            test.assertTrue(ItemStack.matches(outputs.get(i * 2 + 1).getStack(), new ItemStack(Items.BOOK, 3)),
                                    "The upstream sawmill must preserve the secondary output");
                        }
                    }
                    test.assertTrue(run.tile().getEnergyContainer().getEnergy() == 0
                                    && slots(run.tile(), DataType.INPUT).stream().allMatch(IInventorySlot::isEmpty),
                            "Exactly nine completed batches must exhaust the test budget and inputs");
                }
                test.succeed();
            });
        });
    }

    private static void prepareSecondInput(TileEntityFactory<?> tile, FactoryType type) {
        if (type == FactoryType.COMBINING) {
            slots(tile, DataType.EXTRA).getFirst().setStack(new ItemStack(Items.COBBLESTONE, 9));
        }
        if (tile instanceof TileEntityItemStackChemicalToItemStackFactory chemical) {
            var reagent = switch (type) {
                case COMPRESSING -> MekanismChemicals.OSMIUM;
                case PURIFYING -> MekanismChemicals.OXYGEN;
                case INJECTING -> MekanismChemicals.WATER_VAPOR;
                case INFUSING -> MekanismChemicals.GOLD;
                default -> throw new IllegalArgumentException("Unexpected chemical factory " + type);
            };
            var tank = chemical.getChemicalTank();
            tank.setStack(new ChemicalStack(reagent, Math.min(10_000, tank.getCapacity())));
        }
    }

    private static long equip(GameTestHelper test, TileEntityFactory<?> tile) {
        var buffer = tile.getEnergyContainer();
        long capacity = buffer.getMaxEnergy();
        long usage = buffer.getEnergyPerTick();
        test.assertTrue(buffer instanceof AugmentableMachineEnergy<?>
                        && MachineUpgrades.installComponent(tile, new ItemStack(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.get())) == InstallResult.INSTALLED
                        && MachineUpgrades.installAugment(tile, 0, new ItemStack(EnthalpyItems.ENERGY_COIL_AUGMENT.get())) == InstallResult.INSTALLED
                        && buffer.getMaxEnergy() == capacity * 6 && buffer.getEnergyPerTick() == usage,
                "The component and energy coil must apply to the native energy container");
        return buffer.getEnergyPerTick();
    }

    private static TileEntityFactory<?> place(GameTestHelper test, BlockPos pos, FactoryTier tier, FactoryType type) {
        test.setBlock(pos, MekanismBlocks.getFactory(tier, type).get());
        return test.getBlockEntity(pos);
    }

    private static List<IInventorySlot> slots(TileEntityFactory<?> tile, DataType type) {
        return ((InventorySlotInfo) tile.getConfig().getConfig(TransmissionType.ITEM).getSlotInfo(type)).getSlots();
    }

    private static ItemStack mekItem(String id, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("mekanism", id)), count);
    }

    private record Job(FactoryType type, ItemStack input, ItemStack output) {
    }

    private record Run(TileEntityFactory<?> tile, Job job, long rate, long budget) {
    }
}
