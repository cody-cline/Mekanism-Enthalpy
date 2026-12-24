package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.integration.mekanism.AugmentableChemicalTank;
import dev.mekenthalpy.integration.mekanism.AugmentableMachineEnergy;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.integration.mekanism.ForeignFactoryTiming;
import dev.mekenthalpy.integration.mekanism.LaneStats;
import dev.mekenthalpy.integration.mekanism.MekanismMachineSupport;
import dev.mekenthalpy.machine.FluidTransposerBlocks;
import dev.mekenthalpy.machine.FluidTransposerTile;
import dev.mekenthalpy.machine.SolidProcessorBlocks;
import dev.mekenthalpy.machine.SolidProcessorTile;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.List;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.Upgrade;
import mekanism.api.inventory.IInventorySlot;
import mekanism.common.content.blocktype.FactoryType;
import mekanism.common.capabilities.energy.MachineEnergyContainer;
import mekanism.common.inventory.slot.InputInventorySlot;
import mekanism.common.inventory.slot.OutputInventorySlot;
import mekanism.common.item.interfaces.IUpgradeItem;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismChemicals;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tier.FactoryTier;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.factory.TileEntityFactory;
import mekanism.common.tile.machine.TileEntityEnergizedSmelter;
import mekanism.common.tile.prefab.TileEntityProgressMachine;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.component.config.slot.InventorySlotInfo;
import mekanism.common.tile.interfaces.ISideConfiguration;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.util.MekanismUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpyspeedqa")
@PrefixGameTestTemplate(false)
public final class ProcessingThroughputTest {
    @GameTest(template = "phase2", batch = "linkedThroughput")
    public static void linkedStacksPayTheSameAsTwoIndependentStages(GameTestHelper test) {
        checkLinkedStack(test, SolidProcessorBlocks.Variant.CENTRIFUGE, new ItemStack(Items.MUDDY_MANGROVE_ROOTS),
                new ItemStack(Items.MUD), new ItemStack(Items.DIRT), 125, 2);
        test.succeed();
    }

    private static void checkLinkedStack(GameTestHelper test, SolidProcessorBlocks.Variant machine, ItemStack raw,
            ItemStack intermediate, ItemStack product, int liquid, int pairsPerTick) {
        var pos = new BlockPos(1, 1, 1);
        long separate = 0;
        for (int step = 0; step < 3; step++) {
            test.setBlock(pos, Blocks.AIR);
            test.setBlock(pos, machine.block());
            SolidProcessorTile tile = test.getBlockEntity(pos);
            upgrade(test, tile, 8);
            installComponent(test, tile);
            for (int i = 0; i < MachineUpgrades.SPEED_SOCKETS; i++) installAmplifier(test, tile, i);
            var slots = tile.getInventorySlots(null);
            long start = tile.energy().getMaxEnergy();
            tile.energy().setEnergy(start);
            if (step < 2) {
                slots.getFirst().setStack((step == 0 ? raw : intermediate).copy());
                tick(test, tile);
                test.assertTrue(slots.getFirst().isEmpty() && ItemStack.matches(slots.get(1).getStack(), step == 0 ? intermediate : product),
                        "The two unlinked reference stages must finish independently");
                separate += start - tile.energy().getEnergy();
                continue;
            }
            test.assertTrue(MachineUpgrades.installAugment(tile, 4, EnthalpyItems.CYCLICAL_PROCESSING_AUGMENT.toStack())
                    == MachineUpgrades.InstallResult.INSTALLED, "Install the cycle in the fifth socket");
            slots.getFirst().setStack(raw.copyWithCount(64));
            tick(test, tile);
            test.assertTrue(slots.getFirst().getCount() == 64 - pairsPerTick && slots.get(1).getCount() == pairsPerTick,
                    "At x120 the first tick must finish " + pairsPerTick + " pairs");
            long paid = start - tile.energy().getEnergy();
            int ticks = 1;
            while (!slots.getFirst().isEmpty() && ticks < 64) {
                tile.energy().setEnergy(start);
                tick(test, tile);
                paid += start - tile.energy().getEnergy();
                ticks++;
            }
            test.assertTrue(slots.getFirst().isEmpty() && ItemStack.matches(slots.get(1).getStack(), product.copyWithCount(64))
                    && tile.liquid().getFluidAmount() == liquid * 64 && separate > 0 && paid == separate * 64,
                    "A full stack must match 64 single pairs on " + machine + ", cost " + paid + " vs " + separate * 64);
            LogUtils.getLogger().info("MKE_LINKED_STACK_OK {} pairs={} ticks={} paid={} separate={}", machine, pairsPerTick, ticks, paid, separate);
        }
    }

    @GameTest(template = "phase2", batch = "multiBatchProcessing")
    public static void amplifierCountsGiveDistinctThroughputAndLimitEachLane(GameTestHelper test) {
        var pos = new BlockPos(0, 1, 0);
        var factoryPos = new BlockPos(2, 1, 0);
        test.setBlock(pos, MekanismBlocks.ENERGIZED_SMELTER.get());
        test.setBlock(factoryPos, MekanismBlocks.getFactory(FactoryTier.BASIC, FactoryType.SMELTING).get());
        TileEntityEnergizedSmelter single = test.getBlockEntity(pos);
        TileEntityFactory<?> factory = test.getBlockEntity(factoryPos);

        // The dragonsteel component gives x5 and each amplifier adds that again: x10, x15 and x20. Fractions of a tick can round either way.
        double[] ticks = {20, 200 / 15.0, 10};
        for (var tile : List.of(single, factory)) {
            upgrade(test, tile, 8);
            test.assertTrue(MachineUpgrades.installComponent(tile, EnthalpyItems.DRAGONSTEEL_INTEGRAL_COMPONENT.toStack(MachineUpgrades.lanes(tile)))
                    == MachineUpgrades.InstallResult.INSTALLED, "Expected a working dragonsteel integral");
            for (int i = 0; i < ticks.length; i++) {
                AddonPowerTest.amplify(test, tile, i, EnthalpyItems.MACHINE_SPEED_AUGMENT.toStack(MachineUpgrades.lanes(tile)));
                int duration = tile == single ? single.getTicksRequired() : LaneStats.of(tile).ticks(0);
                test.assertTrue(Math.abs(duration - ticks[i]) < 1, "Expected " + ticks[i] + " ticks for " + (i + 1) + " amplifier(s), got " + duration);
            }
        }

        long fee = single.getEnergyContainer().getEnergyPerTick();
        test.assertTrue(fee == 2_662, "One smelt at x20 must cost 26.62 times its 1,000 J, got " + fee + " J per tick");
        boolean stackProcessor = ModList.get().isLoaded("mekanismstackprocessor");
        int singleBatches = stackProcessor ? 4 : 1;
        var singleInput = slots(single, InputInventorySlot.class).getFirst();
        var singleOutput = slots(single, OutputInventorySlot.class).getFirst();
        singleInput.setStack(new ItemStack(Items.RAW_IRON, 20));
        single.getEnergyContainer().setEnergy(20 * 10 * fee);
        for (int i = 0; i < 10; i++) tick(test, single);
        test.assertTrue(singleInput.getCount() == 20 - singleBatches && singleOutput.getCount() == singleBatches
                        && single.getEnergyContainer().getEnergy() == (20 - singleBatches) * 10 * fee,
                "Ten ticks must consume and produce each paid batch. Output=" + singleOutput.getCount()
                        + ", input=" + singleInput.getCount() + ", remaining energy=" + single.getEnergyContainer().getEnergy());

        var inputs = slots(factory, InputInventorySlot.class);
        var outputs = slots(factory, OutputInventorySlot.class);
        inputs.forEach(input -> input.setStack(new ItemStack(Items.RAW_IRON, 40)));
        int outputLimit = outputs.getFirst().getLimit(new ItemStack(Items.IRON_INGOT));
        outputs.get(0).setStack(new ItemStack(Items.IRON_INGOT, outputLimit - 1));
        outputs.get(1).setStack(new ItemStack(Items.IRON_INGOT, outputLimit));
        int openLaneBatches = stackProcessor ? 16 : 2;
        long factoryFee = LaneStats.recipeEnergy(factory, 0);
        factory.getEnergyContainer().setEnergy(40 * 10 * factoryFee);
        for (int i = 0; i < 20; i++) tick(test, factory);
        test.assertTrue(outputs.get(0).getCount() == outputLimit && inputs.get(0).getCount() == 39
                        && outputs.get(1).getCount() == outputLimit && inputs.get(1).getCount() == 40
                        && outputs.get(2).getCount() == openLaneBatches && inputs.get(2).getCount() == 40 - openLaneBatches
                        && factory.getEnergyContainer().getEnergy() == (40 - 1 - openLaneBatches) * 10 * factoryFee,
                "Partial and full lanes must conserve their inputs and fees while another lane continues");
        LogUtils.getLogger().info("MKE_BATCH_NATIVE_OK single {} batches at {} J/t; factory 1+0+{}", singleBatches, fee, openLaneBatches);
        test.succeed();
    }

    @GameTest(template = "phase2", batch = "multiBatchProcessing")
    public static void separateAddonSpeedItemsContributeTheirRealTiming(GameTestHelper test) {
        String id;
        var mods = ModList.get();
        if (mods.isLoaded("mekanism_empowered")) {
            id = "mekanism_empowered:upgrade_empowered_speed";
        } else if (mods.isLoaded("mekoverclock")) {
            id = "mekoverclock:lossless_overclock_upgrade";
        } else {
            test.succeed();
            return;
        }
        var pos = new BlockPos(0, 1, 0);
        test.setBlock(pos, MekanismBlocks.ENERGIZED_SMELTER.get());
        TileEntityEnergizedSmelter tile = test.getBlockEntity(pos);
        upgrade(test, tile, 8);
        double nativeTiming = MekanismUtils.getTicksD(tile, 200);
        var stack = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)).getDefaultInstance();
        test.assertTrue(stack.getItem() instanceof IUpgradeItem, "Expected a real Mekanism upgrade item for " + id);
        var type = ((IUpgradeItem) stack.getItem()).getUpgradeType(stack);
        test.assertTrue(tile.getComponent().addUpgrades(type, 3) == 3 && MekanismUtils.getTicksD(tile, 200) < nativeTiming,
                "The addon must install its own upgrade and shorten the actual theoretical processing time");
        installComponent(test, tile);
        for (int i = 0; i < MachineUpgrades.SPEED_SOCKETS; i++) {
            installAmplifier(test, tile, i);
        }
        int operations = tile.getOperationsPerTick();
        var input = slots(tile, InputInventorySlot.class).getFirst();
        var output = slots(tile, OutputInventorySlot.class).getFirst();
        long fee = tile.getEnergyContainer().getEnergyPerTick();
        test.assertTrue(operations > 3 && operations <= 64 && fee * (operations + 1L) <= tile.getEnergyContainer().getMaxEnergy(),
                "Standalone amplifier throughput must rise with the addon's extra timing. Throttle=" + operations + ", fee=" + fee);
        input.setStack(new ItemStack(Items.RAW_IRON, 64));
        tile.getEnergyContainer().setEnergy((operations + 1L) * fee);
        tick(test, tile);
        test.assertTrue(input.getCount() == 64 - operations && output.getCount() == operations && tile.getEnergyContainer().getEnergy() == fee,
                "The extra speed must settle exactly the paid outputs from one invocation");
        LogUtils.getLogger().info("MKE_BATCH_SPECIAL_ADDON_OK {}: committed {} batches at {} J each", id, operations, fee);
        test.succeed();
    }

    @GameTest(template = "phase2", batch = "multiBatchProcessing")
    public static void transposingBatchesConserveFluidAndStopAtFullOutput(GameTestHelper test) {
        var pos = new BlockPos(0, 1, 0);
        test.setBlock(pos, FluidTransposerBlocks.Variant.BASIC.block());
        FluidTransposerTile tile = test.getBlockEntity(pos);
        tile.setSorting(false);
        upgrade(test, tile, 8);
        installComponent(test, tile);
        for (int slot = 0; slot < MachineUpgrades.SPEED_SOCKETS; slot++) {
            installAmplifier(test, tile, slot);
        }
        var stats = MachineUpgrades.stats(tile);
        int rounds = stats.processingOperations(tile, 80);
        long fee = stats.processingEnergyPerTick(tile, 80, MekanismUtils.getEnergyPerTick(tile, 30));
        test.assertTrue((rounds == 1 || rounds == 2) && fee == 3 * 80 * 405, "Each lane must finish 1.5 sponge batches per tick on average at 405 times its cost");
        var sponges = tile.getInventorySlots(null).get(0);
        var dried = tile.getInventorySlots(null).get(1);
        int capacity = tile.outputTank(0).getCapacity();
        tile.outputTank(0).setStack(new FluidStack(Fluids.WATER, capacity - 1_000));
        sponges.setStack(new ItemStack(Items.WET_SPONGE, 14));
        tile.energy().setEnergy(12 * fee);
        tick(test, tile);
        test.assertTrue(sponges.getCount() == 13 && tile.outputTank(0).getFluidAmount() == capacity
                        && dried.getCount() == 1 && tile.energy().getEnergy() == 11 * fee,
                "Only the single batch that fits the output tank may pay or consume input");
        tick(test, tile);
        test.assertTrue(sponges.getCount() == 13 && tile.energy().getEnergy() == 11 * fee, "A full outlet must not charge anything");
        tile.outputTank(0).extract(9_000, Action.EXECUTE, AutomationType.INTERNAL);
        for (int i = 0; i < 10; i++) tick(test, tile);
        test.assertTrue(sponges.getCount() == 4 && tile.outputTank(0).getFluidAmount() == capacity
                        && dried.getCount() == 10 && tile.energy().getEnergy() == 2 * fee,
                "Releasing space must resume exactly nine further batches");
        LogUtils.getLogger().info("MKE_BATCH_TRANSPOSER_OK 1+9 paid batches at {} J each", fee);
        test.succeed();
    }

    @GameTest(template = "phase2", batch = "externalFactories")
    public static void externalFactoryTiersKeepPartsAndProcessTheirOwnLanes(GameTestHelper test) {
        var mods = ModList.get();
        if (mods.isLoaded("mekanism_extras")) {
            for (String tier : List.of("absolute", "supreme", "cosmic", "infinite")) {
                checkExternalFactory(test, "mekanism_extras:" + tier + "_smelting_factory", Items.RAW_IRON, Items.IRON_INGOT, 4);
            }
        }
        if (mods.isLoaded("evolvedmekanism")) {
            for (String tier : List.of("overclocked", "quantum", "dense", "multiversal", "creative")) {
                checkExternalFactory(test, "evolvedmekanism:" + tier + "_smelting_factory", Items.RAW_IRON, Items.IRON_INGOT, 1);
            }
        }
        if (mods.isLoaded("mekmm")) {
            checkExternalFactory(test, "mekmm:ultimate_rolling_mill_factory", Items.GOLD_INGOT, Items.GOLD_NUGGET, 1);
            checkAdvancedOxidizingFactory(test, "mekmm:ultimate_oxidizing_factory");
            if (mods.isLoaded("mekanism_extras")) {
                checkExternalFactory(test, "mekanism_extras:absolute_rolling_mill_factory", Items.GOLD_INGOT, Items.GOLD_NUGGET, 4);
                checkAdvancedOxidizingFactory(test, "mekanism_extras:absolute_oxidizing_factory");
            }
        }
        test.succeed();
    }

    private static void checkAdvancedOxidizingFactory(GameTestHelper test, String id) {
        var pos = new BlockPos(0, 1, 0);
        var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
        test.assertTrue(block != Blocks.AIR, "Expected the registered chemical factory " + id);
        test.setBlock(pos, block);
        TileEntityMekanism factory = test.getBlockEntity(pos);
        test.assertTrue(MekanismMachineSupport.supports(factory) && MekanismMachineSupport.isFactory(factory),
                "The chemical factory must expose the component menu");
        var energy = (MachineEnergyContainer<?>) MekanismMachineSupport.energy(factory);
        long nativeCapacity = energy.getMaxEnergy();
        long nativeFee = energy.getEnergyPerTick();
        installComponent(test, factory);
        test.assertTrue(MachineUpgrades.installAugment(factory, 0, EnthalpyItems.FACTORY_ENERGY_CAPACITY_AUGMENT.toStack())
                        == MachineUpgrades.InstallResult.INSTALLED && energy.getMaxEnergy() == nativeCapacity * 18,
                "The chemical factory must accept factory energy capacity");
        upgrade(test, factory, 8);
        long discounted = energy.getEnergyPerTick();
        test.assertTrue(discounted > 0 && discounted < nativeFee, "Energy upgrades must affect the real addon energy container");

        var slotInfo = (InventorySlotInfo) ((ISideConfiguration) factory).getConfig().getConfig(TransmissionType.ITEM).getSlotInfo(DataType.INPUT);
        var input = slotInfo.getSlots().getFirst();
        input.setStack(MekanismItems.SULFUR_DUST.asStack(1));
        long atStart = energy.getMaxEnergy();
        energy.setEnergy(atStart);
        tick(test, factory);
        test.assertTrue(atStart - energy.getEnergy() == discounted, "The real oxidizing recipe must pay the discounted fee");
        for (int i = 0; i < 250 && !input.isEmpty(); i++) {
            tick(test, factory);
        }
        test.assertTrue(input.isEmpty() && factory.getChemicalTanks(null).stream()
                        .anyMatch(tank -> tank.getStack().is(MekanismChemicals.SULFUR_DIOXIDE.get()) && tank.getStored() > 0),
                "The oxidizing recipe must finish with actual sulfur dioxide");
        LogUtils.getLogger().info("MKE_ADDON_CHEMICAL_FACTORY_OK {} native_fee={} fee={} capacity={}", id, nativeFee, discounted, energy.getMaxEnergy());
    }

    @GameTest(template = "phase2", batch = "externalMachines")
    public static void addonSinglesUseTheirOwnRecipesAndComponentRules(GameTestHelper test) {
        var mods = ModList.get();
        if (mods.isLoaded("evolvedmekanism")) {
            checkAddonSingle(test, "evolvedmekanism:alloyer");
            var alloyer = checkAddonSingle(test, "evolvedmekanism:fluid_alloyer");
            var tanks = alloyer.getFluidTanks(null);
            int[] capacities = tanks.stream().mapToInt(tank -> tank.getCapacity()).toArray();
            test.assertTrue(tanks.size() == 4 && MachineUpgrades.installAugment(alloyer, 1, EnthalpyItems.FLUID_CAPACITY_AUGMENT.toStack())
                            == MachineUpgrades.InstallResult.INSTALLED, "The fluid alloyer must accept the capacity augment");
            for (int i = 0; i < tanks.size(); i++) {
                test.assertTrue(tanks.get(i).getCapacity() == capacities[i] * 3 / 2, "Each routed tank must grow without changing its role");
            }
            int volume = tanks.getFirst().getCapacity();
            tanks.getFirst().setStackUnchecked(new FluidStack(Fluids.WATER, volume));
            var level = test.getLevel();
            var saved = alloyer.saveWithFullMetadata(level.registryAccess());
            var restored = (TileEntityMekanism) BlockEntity.loadStatic(alloyer.getBlockPos(), alloyer.getBlockState(), saved, level.registryAccess());
            level.setBlockEntity(restored);
            test.assertTrue(restored.getFluidTanks(null).getFirst().getFluidAmount() == volume
                            && MachineUpgrades.augment(restored, 1).is(EnthalpyItems.FLUID_CAPACITY_AUGMENT.get()),
                    "The expanded routed tank and augment must survive a save/read cycle");
            LogUtils.getLogger().info("MKE_ADDON_FLUID_OK tanks=4 expanded_input={}", volume);
        }
        if (mods.isLoaded("mekmm")) {
            for (String machine : List.of("cnc_lathe", "presser", "recycler", "cnc_stamper")) {
                checkAddonSingle(test, "mekmm:" + machine);
            }
            for (String machine : List.of("replicator", "chemical_replicator", "fluid_replicator")) {
                var replicator = checkAddonSingle(test, "mekmm:" + machine);
                var chemicalTank = replicator.getChemicalTanks(null).getFirst();
                long capacity = chemicalTank.getCapacity();
                test.assertTrue(MachineUpgrades.installAugment(replicator, 1, EnthalpyItems.CHEMICAL_CAPACITY_AUGMENT.toStack())
                                == MachineUpgrades.InstallResult.INSTALLED && chemicalTank.getCapacity() == capacity * 3 / 2,
                        "Each replicator must support its native chemical tank");
                if (machine.equals("fluid_replicator")) {
                    var fluidTank = replicator.getFluidTanks(null).getFirst();
                    int fluidCapacity = fluidTank.getCapacity();
                    test.assertTrue(MachineUpgrades.installAugment(replicator, 2, EnthalpyItems.FLUID_CAPACITY_AUGMENT.toStack())
                                    == MachineUpgrades.InstallResult.INSTALLED && fluidTank.getCapacity() == fluidCapacity * 3 / 2,
                            "The fluid replicator must also expand its native fluid tanks");
                }
            }
            var mill = checkAddonSingle(test, "mekmm:cnc_rolling_mill");
            upgrade(test, mill, 8);
            for (int slot = 1; slot < MachineUpgrades.SPEED_SOCKETS; slot++) {
                installAmplifier(test, mill, slot);
            }
            var input = slots(mill, InputInventorySlot.class).getFirst();
            var output = slots(mill, OutputInventorySlot.class).getFirst();
            input.setStack(new ItemStack(Items.GOLD_INGOT, 10));
            var energy = (MachineEnergyContainer<?>) MekanismMachineSupport.energy(mill);
            long fee = energy.getEnergyPerTick();
            int ticks = mill.getTicksRequired();
            energy.setEnergy(2 * ticks * fee);
            for (int i = 0; i < ticks; i++) tick(test, mill);
            test.assertTrue(output.getStack().is(Items.GOLD_NUGGET) && output.getCount() == 1
                            && input.getCount() == 9 && energy.getEnergy() == ticks * fee,
                    "The rolling mill must settle exactly one addon recipe batch and its fees");
        }
        test.succeed();
    }

    private static TileEntityProgressMachine<?> checkAddonSingle(GameTestHelper test, String id) {
        var pos = new BlockPos(0, 1, 0);
        var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
        test.assertTrue(block != Blocks.AIR, "Expected the addon machine " + id);
        test.setBlock(pos, block);
        TileEntityProgressMachine<?> machine = test.getBlockEntity(pos);
        test.assertTrue(MekanismMachineSupport.supports(machine) && !MekanismMachineSupport.isFactory(machine)
                        && MekanismMachineSupport.energy(machine) instanceof AugmentableMachineEnergy<?>,
                "The single machine must use the augment-compatible energy container: " + id);
        int baseTicks = machine.getTicksRequired();
        installComponent(test, machine);
        installAmplifier(test, machine, 0);
        test.assertTrue(machine.getTicksRequired() < baseTicks, "The augment must change the real processing time: " + id);
        LogUtils.getLogger().info("MKE_ADDON_MACHINE_OK {} ticks={} -> {}", id, baseTicks, machine.getTicksRequired());
        return machine;
    }

    @GameTest(template = "phase2", batch = "externalFactoryMigration")
    public static void addonInstallersPreservePaidWorkAndCarriedParts(GameTestHelper test) {
        var mods = ModList.get();
        if (mods.isLoaded("evolvedmekanism")) {
            checkInstaller(test, "evolvedmekanism:max_tier_installer", "evolvedmekanism", FactoryType.SMELTING);
        }
        if (mods.isLoaded("mekanism_extras")) {
            checkInstaller(test, "mekanism_extras:absolute_tier_installer", "mekanism_extras", FactoryType.INFUSING);
        }
        test.succeed();
    }

    private static void checkInstaller(GameTestHelper test, String installerId, String targetNamespace, FactoryType family) {
        var pos = new BlockPos(0, 1, 0);
        test.setBlock(pos, MekanismBlocks.getFactory(FactoryTier.ULTIMATE, family).get());
        TileEntityFactory<?> source = test.getBlockEntity(pos);
        installComponent(test, source);
        var material = family == FactoryType.INFUSING ? Items.IRON_INGOT : Items.RAW_IRON;
        factoryInputs(source).getFirst().setStack(new ItemStack(material, 12));
        long chemical = 0;
        if (family == FactoryType.INFUSING) {
            var tank = (AugmentableChemicalTank) source.getChemicalTanks(null).getFirst();
            test.assertTrue(MachineUpgrades.installAugment(source, 0, EnthalpyItems.CHEMICAL_CAPACITY_AUGMENT.toStack())
                            == MachineUpgrades.InstallResult.INSTALLED, "The source must accept chemical capacity");
            chemical = tank.getCapacity() - 101;
            tank.setStackUnchecked(mekanism.common.registries.MekanismChemicals.CARBON.asStack(chemical));
        } else {
            installAmplifier(test, source, 0);
        }
        var energy = MekanismMachineSupport.energy(source);
        energy.setEnergy(energy.getMaxEnergy() - 10);
        tick(test, source);
        long stored = energy.getEnergy();
        chemical = family == FactoryType.INFUSING ? source.getChemicalTanks(null).getFirst().getStored() : chemical;
        int progress = source.getProgress(0);
        test.assertTrue(progress > 0 && factoryInputs(source).getFirst().getCount() == 12,
                "The fixture must have paid in-flight work");

        var player = test.makeMockPlayer(GameType.SURVIVAL);
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(installerId));
        var stack = new ItemStack(item, 1);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var worldPos = test.absolutePos(pos);
        var hit = new BlockHitResult(Vec3.atCenterOf(worldPos), Direction.UP, worldPos, false);
        test.assertTrue(item != Items.AIR && item.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction()
                        && stack.isEmpty(), "The real installer must succeed and be consumed: " + installerId);
        TileEntityMekanism target = test.getBlockEntity(pos);
        var blockId = BuiltInRegistries.BLOCK.getKey(target.getBlockState().getBlock());
        var saved = target.saveWithFullMetadata(test.getLevel().registryAccess());
        test.assertTrue(target != source && blockId.getNamespace().equals(targetNamespace) && factoryInputs(target).size() > 9
                        && factoryInputs(target).getFirst().getCount() == 12 && saved.getIntArray("progress")[0] == progress
                        && MekanismMachineSupport.energy(target).getEnergy() == stored
                        && MachineUpgrades.component(target).is(EnthalpyItems.STELLAR_INTEGRAL_COMPONENT.get()),
                "The real installer must preserve the paid progress, ingredients, integral and exact energy: " + blockId
                        + " lanes=" + factoryInputs(target).size() + " ingredients=" + factoryInputs(target).getFirst().getCount()
                        + " progress=" + saved.getIntArray("progress")[0] + "/" + progress
                        + " energy=" + MekanismMachineSupport.energy(target).getEnergy() + "/" + stored
                        + " part=" + MachineUpgrades.component(target));
        if (family == FactoryType.INFUSING) {
            test.assertTrue(target.getChemicalTanks(null).getFirst() instanceof AugmentableChemicalTank tank
                            && tank.getStored() == chemical && tank.getCapacity() > chemical
                            && MachineUpgrades.augment(target, 0).is(EnthalpyItems.CHEMICAL_CAPACITY_AUGMENT.get()),
                    "Extras must retain the extra chemical capacity, augment, and stored chemical");
        } else {
            test.assertTrue(MachineUpgrades.speedAmplifier(target, 0).is(EnthalpyItems.STELLAR_FLUX_LINKAGE_AMPLIFIER.get()), "Evolved must retain the amplifier");
        }
        LogUtils.getLogger().info("MKE_ADDON_TIER_OK {} target={} progress={} energy={} chemical={}", installerId, blockId, progress, stored, chemical);
    }

    private static void checkExternalFactory(GameTestHelper test, String id, net.minecraft.world.item.Item inputItem,
            net.minecraft.world.item.Item outputItem, int nativeBatches) {
        var level = test.getLevel();
        var pos = new BlockPos(0, 1, 0);
        var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
        test.assertTrue(block != Blocks.AIR, "Expected the declared external factory " + id);
        test.setBlock(pos, block);
        TileEntityMekanism tile = test.getBlockEntity(pos);
        test.assertTrue(MekanismMachineSupport.supports(tile) && MekanismMachineSupport.isFactory(tile), "Expected an adapted native factory " + id);
        upgrade(test, tile, 8);
        if (nativeBatches > 1) {
            var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse("mekanism_extras:upgrade_stack"));
            var upgrade = ((IUpgradeItem) item).getUpgradeType(item.getDefaultInstance());
            test.assertTrue(tile.getComponent().addUpgrades(upgrade, 2) == 2, "The Extras stack upgrade must retain its own four-batch effect");
        }
        installComponent(test, tile);
        for (int slot = 0; slot < MachineUpgrades.SPEED_SOCKETS; slot++) {
            installAmplifier(test, tile, slot);
        }
        var slots = factoryInputs(tile);
        var outputs = factoryOutputs(tile);
        test.assertTrue(slots.size() > 3 && slots.size() == outputs.size(), "Expected the real external factory's independent inputs and outputs");
        int baseTicks = MekanismMachineSupport.nativeProcessingBaseTicks(tile);
        int expected = MachineUpgrades.stats(tile).processingOperations(MekanismUtils.getTicksD(tile, baseTicks), nativeBatches, nativeBatches);
        int duration = MachineUpgrades.stats(tile).processingTicks(MekanismUtils.getTicks(tile, baseTicks));
        slots.getFirst().setStack(new ItemStack(inputItem, 64));
        slots.getLast().setStack(new ItemStack(inputItem, 64));
        int outputLimit = outputs.getFirst().getLimit(new ItemStack(outputItem));
        outputs.getFirst().setStack(new ItemStack(outputItem, outputLimit));
        var energy = (MachineEnergyContainer<?>) MekanismMachineSupport.energy(tile);
        long fee = energy.getEnergyPerTick();
        long budget = (expected + 1L) * duration * fee;
        energy.setEnergy(budget);
        test.assertTrue(energy.getEnergy() == budget, "The external buffer must accept the measured batch budget");
        var saved = tile.saveWithFullMetadata(level.registryAccess());
        var restored = (TileEntityMekanism) BlockEntity.loadStatic(tile.getBlockPos(), tile.getBlockState(), saved, level.registryAccess());
        level.setBlockEntity(restored);
        test.assertTrue(MachineUpgrades.speedAmplifier(restored, 3).is(EnthalpyItems.STELLAR_FLUX_LINKAGE_AMPLIFIER.get()),
                "The external factory must read back all four installed parts");
        var restoredEnergy = (MachineEnergyContainer<?>) MekanismMachineSupport.energy(restored);
        long storedBeforeTick = restoredEnergy.getEnergy();
        int restoredOperations = restored instanceof ForeignFactoryTiming foreign ? foreign.mekenthalpy$operationsPerTick()
                : ((TileEntityFactory<?>) restored).getOperationsPerTick();
        for (int i = 0; i < duration; i++) tick(test, restored);
        var restoredInputs = factoryInputs(restored);
        var restoredOutputs = factoryOutputs(restored);
        test.assertTrue(restoredOutputs.getFirst().getCount() == outputLimit && restoredInputs.getFirst().getCount() == 64
                        && restoredOutputs.getLast().getCount() == expected && restoredInputs.getLast().getCount() == 64 - expected
                        && MekanismMachineSupport.energy(restored).getEnergy() == duration * fee,
                "External paid output mismatch for " + id + " actual=" + restoredOutputs.getLast().getCount() + " expected=" + expected
                        + ", restored rate=" + restoredOperations + ", input left=" + restoredInputs.getLast().getCount()
                        + ", stored before=" + storedBeforeTick + ", stored after=" + restoredEnergy.getEnergy()
                        + ", fee=" + fee + ", restored fee=" + restoredEnergy.getEnergyPerTick());
        LogUtils.getLogger().info("MKE_BATCH_EXTERNAL_FACTORY_OK {} rows={}, free lane {} batches at {} J each after readback; full lane unchanged",
                id, slots.size(), expected, fee);
    }

    private static List<? extends IInventorySlot> factoryInputs(TileEntityMekanism tile) {
        return tile instanceof ForeignFactoryTiming factory ? factory.mekenthalpy$inputs() : slots(tile, InputInventorySlot.class);
    }

    private static List<? extends IInventorySlot> factoryOutputs(TileEntityMekanism tile) {
        return tile instanceof ForeignFactoryTiming factory ? factory.mekenthalpy$outputs() : slots(tile, OutputInventorySlot.class);
    }

    private static void upgrade(GameTestHelper test, TileEntityMekanism tile, int amount) {
        test.assertTrue(tile.getComponent().addUpgrades(Upgrade.ENERGY, amount) == amount, "Expected to install " + amount + " MEK energy upgrades");
    }

    private static void installComponent(GameTestHelper test, TileEntityMekanism tile) {
        test.assertTrue(MachineUpgrades.installComponent(tile, EnthalpyItems.STELLAR_INTEGRAL_COMPONENT.toStack(MachineUpgrades.lanes(tile)))
                == MachineUpgrades.InstallResult.INSTALLED, "Expected a working stellar integral");
    }

    private static void installAmplifier(GameTestHelper test, TileEntityMekanism tile, int slot) {
        AddonPowerTest.amplify(test, tile, slot, EnthalpyItems.STELLAR_FLUX_LINKAGE_AMPLIFIER.toStack(MachineUpgrades.lanes(tile)));
    }

    private static List<? extends IInventorySlot> slots(TileEntityMekanism tile, Class<? extends IInventorySlot> type) {
        return tile.getInventorySlots(null).stream().filter(type::isInstance).toList();
    }

    private static void tick(GameTestHelper test, TileEntityMekanism tile) {
        TileEntityMekanism.tickServer(test.getLevel(), tile.getBlockPos(), tile.getBlockState(), tile);
    }
}
