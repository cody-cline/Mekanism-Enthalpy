package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.integration.mekanism.LaneStats;
import dev.mekenthalpy.integration.mekanism.MekanismMachineSupport;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.item.filter.IngressFilter;
import dev.mekenthalpy.item.filter.IngressFilterItem;
import dev.mekenthalpy.menu.MachineAugmentControl;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import dev.mekenthalpy.upgrade.MachineUpgrades.InstallResult;

import java.util.ArrayList;
import java.util.List;

import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.Upgrade;
import mekanism.api.inventory.IInventorySlot;
import mekanism.api.security.SecurityMode;
import mekanism.common.block.attribute.Attribute;
import mekanism.common.capabilities.energy.MachineEnergyContainer;
import mekanism.common.content.blocktype.FactoryType;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismDataComponents;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tier.FactoryTier;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.component.config.slot.InventorySlotInfo;
import mekanism.common.tile.factory.TileEntityFactory;
import mekanism.common.tile.interfaces.ISideConfiguration;
import mekanism.common.tile.prefab.TileEntityProgressMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpyboostqa")
@PrefixGameTestTemplate(false)
public final class NativeItemProcessorTest {
    private static final BlockPos SOURCE = new BlockPos(1, 1, 1);
    private static final List<Job> JOBS = List.of(new Job(FactoryType.CRUSHING, Items.BONE, Items.BONE_MEAL, 6),
            new Job(FactoryType.ENRICHING, Items.GLOWSTONE, Items.GLOWSTONE_DUST, 4), new Job(FactoryType.COMBINING, Items.FLINT, Items.GRAVEL, 1));
    private static final List<FactoryTier> TIERS = List.of(FactoryTier.BASIC, FactoryTier.ADVANCED, FactoryTier.ELITE, FactoryTier.ULTIMATE);

    private record Job(FactoryType family, Item input, Item output, int amount) {
        boolean combines() {
            return family == FactoryType.COMBINING;
        }
    }

    @GameTest(template = "phase2", batch = "nativeItemProcessors")
    public static void threeSingleMenusEquipRemoveAndChargeForRealRecipes(GameTestHelper test) {
        var world = test.getLevel();
        var player = InnovationEquipmentTest.player(test);
        try {
            for (var job : JOBS) {
                var machine = fresh(test, job);
                player.setPos(Vec3.atBottomCenterOf(machine.getBlockPos().south()));
                var energy = buffer(machine);
                int rawTicks = machine.getTicksRequired();
                long rawFee = energy.getEnergyPerTick();
                long rawCap = energy.getMaxEnergy();
                test.assertTrue(machine.openGui(player).consumesAction() && player.containerMenu instanceof MachineAugmentControl.MenuView view
                        && view.mekenthalpy$parts() != null, "Native machine menu exposes the augment controls: " + job.family);
                var menu = player.containerMenu;
                fitThroughMenu(test, player, menu, 0, EnthalpyItems.REINFORCED_INTEGRAL_COMPONENT.toStack());
                fitThroughMenu(test, player, menu, 1, EnthalpyItems.ENERGY_COIL_AUGMENT.toStack());
                fitThroughMenu(test, player, menu, MachineAugmentControl.SPEED_PART, EnthalpyItems.MACHINE_SPEED_AUGMENT.toStack());
                // Reinforced x3 and one basic amplifier give x6 speed and x6.6 energy per item. The coil multiplies the x3 buffer by 4.
                // A fraction of a tick can round either way.
                int ticks = machine.getTicksRequired();
                long fee = Math.ceilDiv(rawFee * rawTicks * 66, 10L * ticks);
                test.assertTrue(Math.abs(ticks - rawTicks / 6.0) < 1 && energy.getEnergyPerTick() == fee && energy.getMaxEnergy() == rawCap * 12,
                        "Production data-pack multipliers must change the original timing, capacity and fee: " + job.family);
                for (int s : List.of(MachineAugmentControl.SPEED_PART, 1, 0)) {
                    var expected = s == 0 ? EnthalpyItems.REINFORCED_INTEGRAL_COMPONENT : s == 1 ? EnthalpyItems.ENERGY_COIL_AUGMENT : EnthalpyItems.MACHINE_SPEED_AUGMENT;
                    MachineAugmentControl.handle(player, new MachineAugmentControl.PartClick(menu.containerId, s, false));
                    test.assertTrue(menu.getCarried().is(expected.get()) && menu.getCarried().getCount() == 1, "Return exactly one installed part to the cursor");
                    menu.setCarried(ItemStack.EMPTY);
                }
                test.assertTrue(machine.getTicksRequired() == rawTicks && energy.getEnergyPerTick() == rawFee && energy.getMaxEnergy() == rawCap, "Restore all three native values");
                fitThroughMenu(test, player, menu, 0, EnthalpyItems.REINFORCED_INTEGRAL_COMPONENT.toStack());
                for (var invalid : List.of(EnthalpyItems.FACTORY_ENERGY_CAPACITY_AUGMENT.toStack(), EnthalpyItems.CHEMICAL_CAPACITY_AUGMENT.toStack(),
                        EnthalpyItems.FLUID_CAPACITY_AUGMENT.toStack(), EnthalpyItems.SAWDUST_RECOVERY_AUGMENT.toStack())) {
                    menu.setCarried(invalid.copy());
                    MachineAugmentControl.handle(player, new MachineAugmentControl.PartClick(menu.containerId, 1, false));
                    test.assertTrue(ItemStack.matches(menu.getCarried(), invalid) && MachineUpgrades.augment(machine, 0).isEmpty(), "Return an inapplicable part unchanged");
                }
                fitThroughMenu(test, player, menu, 1, EnthalpyItems.ENERGY_COIL_AUGMENT.toStack());
                fitThroughMenu(test, player, menu, MachineAugmentControl.SPEED_PART, EnthalpyItems.MACHINE_SPEED_AUGMENT.toStack());
                player.closeContainer();
                var input = slot(machine, DataType.INPUT, 0);
                var out = slot(machine, DataType.OUTPUT, 0);
                input.setStack(new ItemStack(job.input));
                out.setStack(new ItemStack(job.output, 64));
                long budget = fee * ticks;
                energy.setEnergy(budget);
                if (job.combines()) {
                    out.setEmpty();
                    tick(test, machine, 4);
                    test.assertTrue(energy.getEnergy() == budget && input.getCount() == 1 && machine.getOperatingTicks() == 0, "No secondary reagent, no payment");
                    out.setStack(new ItemStack(job.output, 64));
                    slot(machine, DataType.EXTRA, 0).setStack(new ItemStack(Items.COBBLESTONE, 2));
                }
                tick(test, machine, 5);
                test.assertTrue(machine.getOperatingTicks() == 0 && energy.getEnergy() == budget && input.getCount() == 1, "A full output cannot spend power or ingredients");
                out.setEmpty();
                tick(test, machine, ticks - 1);
                test.assertTrue(out.isEmpty() && machine.getOperatingTicks() == ticks - 1 && energy.getEnergy() == fee, "Charge once per working tick");
                tick(test, machine, 1);
                test.assertTrue(ItemStack.matches(out.getStack(), new ItemStack(job.output, job.amount)) && input.isEmpty() && energy.isEmpty()
                        && (!job.combines() || slot(machine, DataType.EXTRA, 0).getCount() == 1), "Finish once with the correct native product and budget");
                LogUtils.getLogger().info("MKE_NATIVE_ITEM_CYCLE {} plain_ticks={} fitted_ticks={} raw_j_per_tick={} fitted_j_per_tick={} paid_j={} result={}",
                        job.family, rawTicks, ticks, rawFee, fee, budget, out.getStack());
            }
            test.succeed();
        } finally {
            world.getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "phase2", batch = "nativeItemPromotion")
    public static void bothFactoryUpgradePathsKeepPaidWorkAndNativeSlotRolesAtEveryTier(GameTestHelper test) {
        var world = test.getLevel();
        var player = InnovationEquipmentTest.player(test);
        var operator = test.makeMockPlayer(GameType.SURVIVAL);
        operator.setUUID(player.getUUID());
        try {
            for (var job : JOBS)
                for (boolean craft : List.of(false, true)) {
                    var machine = fresh(test, job);
                    var pos = machine.getBlockPos();
                    machine.setOwnerUUID(player.getUUID());
                    machine.getSecurity().setMode(SecurityMode.PRIVATE);
                    machine.getComponent().addUpgrades(Upgrade.ENERGY, 1);
                    equip(test, machine);
                    var battery = MekanismItems.ENERGY_TABLET.asStack();
                    battery.set(DataComponents.CUSTOM_NAME, Component.literal("Paid processor cell"));
                    slot(machine, DataType.ENERGY, 0).setStack(battery);
                    slot(machine, DataType.INPUT, 0).setStack(new ItemStack(job.input));
                    slot(machine, DataType.OUTPUT, 0).setStack(new ItemStack(job.output, 2));
                    if (job.combines()) slot(machine, DataType.EXTRA, 0).setStack(new ItemStack(Items.COBBLESTONE, 3));
                    long fee = buffer(machine).getEnergyPerTick();
                    int ticks = machine.getTicksRequired();
                    int paid = 7;
                    long left = (ticks - paid) * fee + 113;
                    buffer(machine).setEnergy(ticks * fee + 113);
                    tick(test, machine, paid);
                    test.assertTrue(machine.getOperatingTicks() == paid && buffer(machine).getEnergy() == left, "Create seven actually paid ticks");
                    // The underway recipe follows the slower speed and keeps its finished share.
                    double share = (double) paid / ticks;
                    test.assertTrue(MachineUpgrades.removeSpeed(machine, 0).is(EnthalpyItems.MACHINE_SPEED_AUGMENT.get()), "Recover the amplifier");
                    TileEntityMekanism tile = reload(test, machine);
                    var single = (TileEntityProgressMachine<?>) tile;
                    test.assertTrue(single.getTicksRequired() > ticks && buffer(tile).getEnergyPerTick() < fee
                            && Math.abs((double) single.getOperatingTicks() / single.getTicksRequired() - share) < 0.02, "Single save/read keeps the finished share");
                    for (var tier : TIERS) {
                        if (craft) {
                            var drop = NativeStorageHoldingTest.dismantle(test, tile);
                            var result = craft(test, tier, job, drop);
                            test.assertTrue(result.is(MekanismBlocks.getFactory(tier, job.family).get().asItem()), "Stateful registered crafting recipe " + job.family + "/" + tier);
                            tile = (TileEntityMekanism) NativeStorageHoldingTest.place(test, player, pos, result);
                        } else {
                            var tool = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("mekanism:" + tier.getBaseTier().getLowerName() + "_tier_installer")).orElseThrow().getDefaultInstance();
                            tile = (TileEntityMekanism) NativeStorageHoldingTest.upgrade(test, operator, pos, tool);
                            test.assertTrue(operator.getMainHandItem().isEmpty(), "One survival installer is consumed");
                        }
                        var factory = (TileEntityFactory<?>) reload(test, tile);
                        tile = factory;
                        test.assertTrue(factory.tier == tier && factory.getFactoryType() == job.family && LaneStats.of(factory).ticks(0) > ticks
                                        && Math.abs((double) factory.getProgress(0) / LaneStats.of(factory).ticks(0) - share) < 0.03 && buffer(factory).getEnergy() == left,
                                "Retain the finished share and power " + job.family + "/" + tier + " craft=" + craft + " ticks=" + factory.getProgress(0) + " J=" + buffer(factory).getEnergy());
                        test.assertTrue(slot(factory, DataType.INPUT, 0).getStack().is(job.input) && slot(factory, DataType.OUTPUT, 0).getCount() == 2
                                        && ItemStack.matches(slot(factory, DataType.ENERGY, 0).getStack(), battery) && (!job.combines() || slot(factory, DataType.EXTRA, 0).getCount() == 3)
                                        && factory.getComponent().getUpgrades(Upgrade.ENERGY) == 1
                                        && player.getUUID().equals(factory.getOwnerUUID()) && factory.getSecurity().getMode() == SecurityMode.PRIVATE
                                        && MachineUpgrades.component(factory).is(EnthalpyItems.REINFORCED_INTEGRAL_COMPONENT.get()) && MachineUpgrades.augment(factory, 0).is(EnthalpyItems.ENERGY_COIL_AUGMENT.get()),
                                "Preserve both inputs, output, battery, owner, native upgrades and parts at " + tier + " craft=" + craft);
                        for (int line = 1; line < tier.processes; line++)
                            test.assertTrue(factory.getProgress(line) == 0 && slot(factory, DataType.INPUT, line).isEmpty()
                                    && slot(factory, DataType.OUTPUT, line).isEmpty(), "New lines start empty");
                    }
                    var last = (TileEntityFactory<?>) tile;
                    int rest = LaneStats.of(last).ticks(0) - last.getProgress(0);
                    long after = left - rest * LaneStats.recipeEnergy(last, 0);
                    tick(test, tile, rest);
                    test.assertTrue(slot(tile, DataType.OUTPUT, 0).getCount() == job.amount + 2 && slot(tile, DataType.INPUT, 0).isEmpty() && buffer(tile).getEnergy() == after
                            && (!job.combines() || slot(tile, DataType.EXTRA, 0).getCount() == 2), "Debit only the outstanding ticks after all four upgrades");
                    tick(test, tile, 3);
                    test.assertTrue(buffer(tile).getEnergy() == after && slot(tile, DataType.OUTPUT, 0).getCount() == job.amount + 2, "No repeated settlement");
                    LogUtils.getLogger().info("MKE_NATIVE_ITEM_PROMOTION {} path={} paid_ticks={} resumed_ticks={} final_j={}", job.family, craft ? "crafting" : "installer", paid, rest, after);
                }
            test.succeed();
        } finally {
            world.getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "phase2", batch = "nativeItemStorage")
    public static void fittedCapacitySurvivesFabricationAndInstallersWithoutClipping(GameTestHelper test) {
        var level = test.getLevel();
        var player = InnovationEquipmentTest.player(test);
        var operator = test.makeMockPlayer(GameType.SURVIVAL);
        operator.setUUID(player.getUUID());
        try {
            for (var job : JOBS)
                for (boolean crafting : List.of(false, true)) {
                    var factoryBlock = MekanismBlocks.getFactory(FactoryTier.BASIC, job.family).get();
                    var factoryLayout = factoryBlock.newBlockEntity(BlockPos.ZERO, factoryBlock.defaultBlockState());
                    long nativeLimit = buffer(factoryLayout).getMaxEnergy();
                    var machine = fresh(test, job);
                    var pos = machine.getBlockPos();
                    test.assertTrue(MachineUpgrades.installComponent(machine, EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT.toStack()) == InstallResult.INSTALLED
                            && MachineUpgrades.installAugment(machine, 0, EnthalpyItems.STABILIZED_ENERGY_COIL_AUGMENT.toStack()) == InstallResult.INSTALLED, "Equip a large-capacity battery");
                    long stored = nativeLimit + 37;
                    test.assertTrue(buffer(machine).insert(stored, Action.EXECUTE, AutomationType.EXTERNAL) == 0, "Fill above the next raw tier");
                    MachineUpgrades.removeComponent(machine);
                    var saved = NativeStorageHoldingTest.dismantle(test, machine);
                    test.assertTrue(craft(test, FactoryTier.BASIC, job, saved).isEmpty(), "An unfitted destination cannot silently truncate a charge");
                    machine = (TileEntityProgressMachine<?>) NativeStorageHoldingTest.place(test, player, pos, saved);
                    var tool = MekanismItems.BASIC_TIER_INSTALLER.asStack();
                    AddonPowerTest.component(test, machine, EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT.toStack());
                    TileEntityMekanism factory;
                    if (crafting) {
                        var product = craft(test, FactoryTier.BASIC, job, NativeStorageHoldingTest.dismantle(test, machine));
                        test.assertTrue(product.is(factoryBlock.asItem()), "A fitted target can hold the whole charge");
                        factory = (TileEntityMekanism) NativeStorageHoldingTest.place(test, player, pos, product);
                    } else {
                        factory = (TileEntityMekanism) NativeStorageHoldingTest.upgrade(test, operator, pos, tool);
                    }
                    factory = reload(test, factory);
                    test.assertTrue(factory.getBlockState().is(factoryBlock) && buffer(factory).getEnergy() == stored
                                    && buffer(factory).getMaxEnergy() >= stored && MachineUpgrades.augment(factory, 0).is(EnthalpyItems.STABILIZED_ENERGY_COIL_AUGMENT.get()),
                            "The real native storage and fitted coil must survive " + job.family + " crafting=" + crafting);
                    LogUtils.getLogger().info("MKE_NATIVE_ITEM_RESERVE {} path={} raw_factory_j={} carried_j={}", job.family, crafting ? "crafting" : "installer", nativeLimit, stored);
                }
            test.succeed();
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "phase2", batch = "nativeItemSlots")
    public static void automationAndCraftingKeepFiltersAndPaidLaneIdentity(GameTestHelper test) {
        var level = test.getLevel();
        for (var job : JOBS) {
            var machine = fresh(test, job);
            AddonPowerTest.component(test, machine, EnthalpyItems.REINFORCED_INTEGRAL_COMPONENT.toStack());
            var filter = IngressFilterItem.ITEM.toStack();
            var named = new ItemStack(job.input);
            named.set(DataComponents.CUSTOM_NAME, Component.literal("Allow only this input"));
            IngressFilterItem.write(filter, IngressFilter.OPEN.withItem(0, named).withFlags(IngressFilter.ALLOW | IngressFilter.EXACT));
            AddonPowerTest.augment(test, machine, 0, filter);
            AddonPowerTest.augment(test, machine, MachineUpgrades.EJECTION_SOCKET, EnthalpyItems.BULK_EJECTION_AUGMENT.toStack());
            var conf = ((ISideConfiguration) machine).getConfig().getConfig(TransmissionType.ITEM);
            conf.setDataType(DataType.INPUT, mekanism.api.RelativeSide.FRONT);
            var handler = level.getCapability(Capabilities.ItemHandler.BLOCK, machine.getBlockPos(), machine.getDirection());
            test.assertTrue(handler != null && !handler.insertItem(0, new ItemStack(job.input), false).isEmpty() && handler.insertItem(0, named.copy(), true).isEmpty()
                    && slot(machine, DataType.INPUT, 0).isEmpty() && handler.insertItem(0, named.copy(), false).isEmpty() && ItemStack.matches(slot(machine, DataType.INPUT, 0).getStack(), named)
                    && MachineUpgrades.bulkEjection(machine).isPresent(), "Original item port must enforce the actual installed filter and admit its sample");
            var out = slot(machine, DataType.OUTPUT, 0);
            out.setStack(new ItemStack(job.output, 32));
            conf.setEjecting(true);
            conf.setDataType(DataType.OUTPUT, mekanism.api.RelativeSide.RIGHT);
            var target = machine.getBlockPos().relative(mekanism.api.RelativeSide.RIGHT.getDirection(machine.getDirection()));
            level.setBlockAndUpdate(target, Blocks.CHEST.defaultBlockState());
            tick(test, machine, 16);
            var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) level.getBlockEntity(target);
            test.assertTrue(chest.countItem(job.output) == 32 && out.isEmpty(), "Bulk eject through the real configured outlet");
            level.setBlockAndUpdate(target, Blocks.AIR.defaultBlockState());
        }

        var job = JOBS.getLast();
        test.setBlock(SOURCE, MekanismBlocks.getFactory(FactoryTier.BASIC, job.family).get());
        TileEntityFactory<?> base = test.getBlockEntity(SOURCE);
        if (base.isSorting()) base.toggleSorting();
        equip(test, base);
        var flint = new ItemStack(Items.FLINT, 2);
        flint.set(DataComponents.CUSTOM_NAME, Component.literal("third line"));
        slot(base, DataType.INPUT, 2).setStack(flint);
        slot(base, DataType.OUTPUT, 1).setStack(new ItemStack(Items.GRAVEL, 64));
        slot(base, DataType.EXTRA, 0).setStack(new ItemStack(Items.COBBLESTONE, 3));
        buffer(base).setEnergy(LaneStats.recipeEnergy(base, 2) * 5);
        tick(test, base, 6);
        test.assertTrue(base.getProgress(2) == 5 && base.getProgress(0) == 0, "Only the third line has a paid batch");
        base.toggleSorting();
        var pos = base.getBlockPos();
        var drop = NativeStorageHoldingTest.dismantle(test, base);
        var before = drop.copy();
        var upgraded = craft(test, FactoryTier.ADVANCED, job, drop);
        test.assertTrue(!upgraded.isEmpty() && ItemStack.matches(drop, before), "Recipe previews cannot change the source");
        var changed = upgraded.copy();
        var contents = new ArrayList<>(changed.get(MekanismDataComponents.ATTACHED_ITEMS).containers());
        contents.set(4, new ItemStack(Items.FLINT, 2));
        changed.set(MekanismDataComponents.ATTACHED_ITEMS, new mekanism.common.attachments.containers.item.AttachedItems(contents));
        var player = InnovationEquipmentTest.player(test);
        try {
            var restored = (TileEntityFactory<?>) NativeStorageHoldingTest.place(test, player, pos, changed);
            test.assertTrue(restored.getProgress(2) == 0, "A different main input cannot spend another item's paid work");
            NativeStorageHoldingTest.dismantle(test, restored);
            changed = upgraded.copy();
            contents = new ArrayList<>(changed.get(MekanismDataComponents.ATTACHED_ITEMS).containers());
            contents.set(contents.size() - 2, new ItemStack(Items.COBBLED_DEEPSLATE));
            changed.set(MekanismDataComponents.ATTACHED_ITEMS, new mekanism.common.attachments.containers.item.AttachedItems(contents));
            restored = (TileEntityFactory<?>) NativeStorageHoldingTest.place(test, player, pos, changed);
            test.assertTrue(restored.getProgress(2) == 0, "Different shared reagent cannot claim an old combining operation");
            NativeStorageHoldingTest.dismantle(test, restored);
            restored = (TileEntityFactory<?>) NativeStorageHoldingTest.place(test, player, pos, upgraded);
            // Five of 75 ticks become six of 100, since the same parts now serve five lanes.
            test.assertTrue(restored.isSorting() && LaneStats.of(restored).ticks(2) == 100 && restored.getProgress(2) == 6 && restored.getProgress(1) == 0
                    && ItemStack.matches(slot(restored, DataType.INPUT, 2).getStack(), flint) && slot(restored, DataType.OUTPUT, 1).getCount() == 64
                    && slot(restored, DataType.INPUT, 0).isEmpty() && slot(restored, DataType.EXTRA, 0).getCount() == 3, "Sorting, third-lane paid work, full second output and shared reagent must keep their positions");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        LogUtils.getLogger().info("MKE_NATIVE_ITEM_PORTS_OK three filtered native item ports, three chest transfers, late-lane work preserved; mismatched primary/secondary rejected");
        test.succeed();
    }

    private static TileEntityProgressMachine<?> fresh(GameTestHelper test, Job job) {
        var level = test.getLevel();
        var pos = test.absolutePos(SOURCE);
        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(pos, Attribute.setFacing(job.family.getBaseBlock().get().defaultBlockState(), Direction.EAST));
        return (TileEntityProgressMachine<?>) level.getBlockEntity(pos);
    }

    private static MachineEnergyContainer<?> buffer(TileEntityMekanism tile) {
        return (MachineEnergyContainer<?>) MekanismMachineSupport.energy(tile);
    }

    private static IInventorySlot slot(TileEntityMekanism tile, DataType role, int index) {
        return ((InventorySlotInfo) ((ISideConfiguration) tile).getConfig().getConfig(TransmissionType.ITEM).getSlotInfo(role)).getSlots().get(index);
    }

    private static void tick(GameTestHelper test, TileEntityMekanism tile, int ticks) {
        for (int i = 0; i < ticks; i++) AddonPowerTest.tick(test, tile);
    }

    private static TileEntityMekanism reload(GameTestHelper test, TileEntityMekanism tile) {
        var level = test.getLevel();
        var data = tile.saveWithFullMetadata(level.registryAccess());
        var restored = (TileEntityMekanism) BlockEntity.loadStatic(tile.getBlockPos(), tile.getBlockState(), data, level.registryAccess());
        level.setBlockEntity(restored);
        return restored;
    }

    private static void equip(GameTestHelper test, TileEntityMekanism tile) {
        AddonPowerTest.component(test, tile, EnthalpyItems.REINFORCED_INTEGRAL_COMPONENT.toStack());
        AddonPowerTest.augment(test, tile, 0, EnthalpyItems.ENERGY_COIL_AUGMENT.toStack());
        AddonPowerTest.amplify(test, tile, 0, EnthalpyItems.MACHINE_SPEED_AUGMENT.toStack());
    }

    private static void fitThroughMenu(GameTestHelper test, ServerPlayer player, AbstractContainerMenu menu, int socket, ItemStack part) {
        menu.setCarried(part.copy());
        MachineAugmentControl.handle(player, new MachineAugmentControl.PartClick(menu.containerId, socket, false));
        test.assertTrue(menu.getCarried().isEmpty(), "Install into the native menu socket " + socket);
    }

    private static ItemStack craft(GameTestHelper test, FactoryTier tier, Job job, ItemStack machine) {
        var world = test.getLevel();
        var id = ResourceLocation.parse("mekanism:factory/" + tier.getBaseTier().getLowerName() + "/" + job.family.getRegistryNameComponent());
        var recipe = (CraftingRecipe) world.getRecipeManager().byKey(id).orElseThrow().value();
        var ingredients = new ArrayList<ItemStack>();
        for (var ingredient : recipe.getIngredients()) ingredients.add(ingredient.getItems()[0].copy());
        ingredients.set(4, machine);
        var input = CraftingInput.of(3, 3, ingredients);
        return world.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, world).map(holder -> holder.value().assemble(input, world.registryAccess())).orElse(ItemStack.EMPTY);
    }
}
