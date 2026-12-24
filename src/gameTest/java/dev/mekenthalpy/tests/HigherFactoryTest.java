package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.integration.mekanism.MekanismMachineSupport;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.EnthalpyConfigurableTile;
import dev.mekenthalpy.machine.HigherFactories.Tier;
import dev.mekenthalpy.machine.FluidTransposerTile;
import dev.mekenthalpy.machine.InductionReclaimerTile;
import dev.mekenthalpy.machine.OrganicInfuserTile;
import dev.mekenthalpy.machine.RockMelterTile;
import dev.mekenthalpy.machine.SolidProcessorTile;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.RelativeSide;
import mekanism.common.inventory.slot.EnergyInventorySlot;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismFluids;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.prefab.TileEntityConfigurableMachine;
import mekanism.common.util.StorageUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpypowerqa")
@PrefixGameTestTemplate(false)
public final class HigherFactoryTest {
    private static final List<String> FAMILIES = List.of("rock_melting", "metal_reclaiming", "centrifuging",
            "pressing", "crystallizing", "brewing", "fluid_transposing",
            "organic_infusing", "pulverizing");
    private static final List<List<Tier>> PATHS = List.of(List.of(Tier.ABSOLUTE, Tier.SUPREME, Tier.COSMIC, Tier.INFINITE),
            List.of(Tier.OVERCLOCKED, Tier.QUANTUM, Tier.DENSE, Tier.MULTIVERSAL, Tier.CREATIVE));

    @GameTest(template = "power", batch = "highBranches")
    public static void availableTiersFollowInstalledMods(GameTestHelper test) {
        var manager = test.getLevel().getRecipeManager();
        if (ModList.get().isLoaded("mekanism_extras")) {
            boolean generators = ModList.get().isLoaded("mekanismgenerators");
            boolean recipe = manager.byKey(ResourceLocation.parse("mekanism_extras:processing/lategame/polonium")).isPresent();
            test.assertTrue(generators == recipe, "The reactor activation recipe must follow its optional chemical");
            try {
                var mapper = mekanism.common.inventory.container.sync.dynamic.SyncMapper.INSTANCE;
                var maps = mapper.getClass().getDeclaredField("syncablePropertyMap");
                maps.setAccessible(true);
                var cache = (java.util.Map<?, ?>) maps.get(mapper);
                test.assertTrue(cache.containsKey(mekanism.common.content.boiler.BoilerMultiblockData.class)
                                && cache.containsKey(mekanism.common.content.matrix.MatrixMultiblockData.class),
                        "Native boiler and matrix must retain their real MEK field mappings");
                boolean reactor = cache.keySet().stream().anyMatch(k -> ((Class<?>) k).getName()
                        .equals("com.jerry.genextras.common.content.naquadah.NaquadahReactorMultiblockData"));
                test.assertTrue(reactor == generators, "Only the registered Extras reactor should retain its mapping");
                LogUtils.getLogger().info("MKE_OPTIONAL_REACTOR generators={} mapping={} recipe={} fields={}",
                        generators, reactor, recipe, cache.size());
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException("Unexpected MEK SyncMapper layout", ex);
            }
        }
        for (var tier : Tier.values()) {
            boolean available = ModList.get().isLoaded(tier.modId());
            for (var family : FAMILIES) {
                var id = id(tier.prefix(), family);
                test.assertTrue(BuiltInRegistries.BLOCK.containsKey(id) == available
                                && BuiltInRegistries.ITEM.containsKey(id) == available
                                && BuiltInRegistries.BLOCK_ENTITY_TYPE.containsKey(id) == available
                                && manager.byKey(ResourceLocation.parse("mekenthalpy:factory/" + tier.prefix() + "/" + family))
                                .isPresent() == available, "Unexpected optional factory registration for " + id);
            }
        }
        test.succeed();
    }

    @GameTest(template = "power", batch = "highMax")
    public static void evolvedMaximumInstallerCanSkipTiers(GameTestHelper test) {
        if (!ModList.get().isLoaded(Tier.MULTIVERSAL.modId())) {
            test.succeed();
            return;
        }
        var player = InnovationEquipmentTest.player(test);
        var operator = test.makeMockPlayer(GameType.SURVIVAL);
        operator.setUUID(player.getUUID());
        var pos = test.absolutePos(new BlockPos(1, 1, 1));
        var installer = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("evolvedmekanism:max_tier_installer")).orElseThrow();
        try {
            for (var family : FAMILIES) {
                var source = factory(test, player, pos, "ultimate", family);
                test.assertTrue(MachineUpgrades.installComponent(source, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack())
                        == MachineUpgrades.InstallResult.INSTALLED, "Fit " + family);
                MekanismMachineSupport.energy(source).setEnergy(75_231);
                var upgraded = (EnthalpyConfigurableTile) NativeStorageHoldingTest.upgrade(test, operator, pos, installer.getDefaultInstance());
                test.assertTrue(operator.getMainHandItem().isEmpty() && lanes(upgraded) == 17
                                && upgraded.getBlockState().is(BuiltInRegistries.BLOCK.get(id("multiversal", family)))
                                && MachineUpgrades.component(upgraded).is(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.get())
                                && MekanismMachineSupport.energy(upgraded).getEnergy() == 75_231,
                        "Default Evolved maximum installer must reach Multiversal with intact parts and charge for " + family);
            }
            LogUtils.getLogger().info("MKE_HIGH_MAX_INSTALLER checked={}", FAMILIES.size());
            test.succeed();
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "power", batch = "highInstall")
    public static void installEachTierInWorld(GameTestHelper test) {
        checkPaths(test, true);
    }

    @GameTest(template = "power", batch = "highCraft")
    public static void craftEveryUpgradeAndReplace(GameTestHelper test) {
        checkPaths(test, false);
    }

    private static void checkPaths(GameTestHelper test, boolean installer) {
        var player = InnovationEquipmentTest.player(test);
        var level = test.getLevel();
        var operator = test.makeMockPlayer(GameType.SURVIVAL);
        operator.setUUID(player.getUUID());
        var pos = test.absolutePos(new BlockPos(1, 1, 1));
        int checked = 0;
        try {
            for (var path : PATHS) {
                if (!ModList.get().isLoaded(path.getFirst().modId())) continue;
                for (var family : FAMILIES) {
                    var current = factory(test, player, pos, "ultimate", family);
                    test.assertTrue(MachineUpgrades.installComponent(current, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack())
                            == MachineUpgrades.InstallResult.INSTALLED && MachineUpgrades.installAugment(current, 0,
                            EnthalpyItems.ENERGY_COIL_AUGMENT.toStack()) == MachineUpgrades.InstallResult.INSTALLED, "Fit " + family);
                    current.setSorting(true);
                    current.getConfig().getConfig(TransmissionType.ENERGY).setDataType(DataType.NONE, RelativeSide.LEFT);
                    var tablet = MekanismItems.ENERGY_TABLET.asStack();
                    StorageUtils.getEnergyContainer(tablet, 0).setEnergy(431);
                    current.getInventorySlots(null).stream().filter(EnergyInventorySlot.class::isInstance).findFirst().orElseThrow().setStack(tablet);
                    MekanismMachineSupport.energy(current).setEnergy(81_267);
                    int progress = 0;
                    if (current instanceof RockMelterTile melter) {
                        melter.setSorting(false);
                        melter.getInventorySlots(null).get(9).setStack(new ItemStack(Items.COBBLESTONE, 3));
                        if (installer) {
                            AddonPowerTest.tick(test, melter);
                            progress = melter.progressTicks(8);
                            test.assertTrue(progress > 0, "Start a paid batch on the former last lane");
                        }
                        melter.getInventorySlots(null).get(melter.upgradeTailStart()).setStack(new ItemStack(Items.BUCKET));
                    }
                    long energy = MekanismMachineSupport.energy(current).getEnergy();
                    boolean sorting = current.isSorting();
                    for (var tier : path) {
                        var id = id(tier.prefix(), family);
                        if (installer) {
                            var toolId = ResourceLocation.fromNamespaceAndPath(tier.modId(), tier.prefix() + "_tier_installer");
                            var tool = BuiltInRegistries.ITEM.getOptional(toolId).orElseThrow(() -> new IllegalStateException(toolId.toString()));
                            current = (EnthalpyConfigurableTile) NativeStorageHoldingTest.upgrade(test, operator, pos, tool.getDefaultInstance());
                            test.assertTrue(operator.getMainHandItem().isEmpty(), "Consume exactly one installer for " + id);
                        } else {
                            var input = NativeStorageHoldingTest.dismantle(test, current);
                            var recipeId = ResourceLocation.parse("mekenthalpy:factory/" + tier.prefix() + "/" + family);
                            var recipe = (CraftingRecipe) level.getRecipeManager().byKey(recipeId).orElseThrow().value();
                            var cells = new ArrayList<ItemStack>();
                            for (var ingredient : recipe.getIngredients()) {
                                test.assertTrue(ingredient.getItems().length > 0, "Missing recipe material for " + id + " at " + cells.size());
                                cells.add(ingredient.getItems()[0].copyWithCount(1));
                            }
                            cells.set(4, input);
                            var grid = CraftingInput.of(3, 3, cells);
                            test.assertTrue(recipe.matches(grid, level), "Workbench input for " + id);
                            var stack = recipe.assemble(grid, level.registryAccess());
                            test.assertTrue(stack.getCount() == 1 && stack.is(BuiltInRegistries.ITEM.get(id)), "Craft " + id);
                            current = (EnthalpyConfigurableTile) NativeStorageHoldingTest.place(test, player, pos, stack);
                        }
                        var state = level.getBlockState(pos);
                        var tag = current.saveWithFullMetadata(level.registryAccess());
                        current = (EnthalpyConfigurableTile) BlockEntity.loadStatic(pos, state, tag, level.registryAccess());
                        level.setBlockEntity(current);
                        int count = lanes(current);
                        test.assertTrue(state.is(BuiltInRegistries.BLOCK.get(id)) && count == tier.lines(),
                                "Expected " + id + ", got " + state + " with " + count + " lanes");
                        test.assertTrue(MachineUpgrades.component(current).is(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.get())
                                && MachineUpgrades.augment(current, 0).is(EnthalpyItems.ENERGY_COIL_AUGMENT.get())
                                && MachineUpgrades.stats(current).activeAugmentMask() == 1, "Installed and active parts at " + id);
                        test.assertTrue(MekanismMachineSupport.energy(current).getEnergy() == energy && current.isSorting() == sorting
                                && current.getConfig().getConfig(TransmissionType.ENERGY).getDataType(RelativeSide.LEFT) == DataType.NONE,
                                "Inherit energy and settings at " + id);
                        if (current instanceof RockMelterTile melter) {
                            test.assertTrue(melter.progressTicks(8) == progress && melter.getInventorySlots(null).get(9).getStack().getCount() == 3
                                    && melter.getInventorySlots(null).get(melter.upgradeTailStart()).getStack().is(Items.BUCKET)
                                    && melter.getInventorySlots(null).get(count).isEmpty(), "Reserved lane and shifted bucket on " + id);
                        } else {
                            test.assertTrue(current.getInventorySlots(null).stream().filter(slot -> ItemStack.matches(slot.getStack(), tablet)).count() == 1,
                                    "Keep exactly one charged tablet at " + id);
                        }
                        checked++;
                    }
                }
            }
            LogUtils.getLogger().info("MKE_HIGH_FACTORY_TIERS {} checked={}", installer ? "installer" : "crafting", checked);
            test.succeed();
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "power", batch = "highProcessing")
    public static void everyLaneMeltsAndPaysForItsOwnBatch(GameTestHelper test) {
        var player = InnovationEquipmentTest.player(test);
        try {
            for (var tier : Tier.values()) {
                if (!ModList.get().isLoaded(tier.modId())) continue;
                var tile = (RockMelterTile) factory(test, player, test.absolutePos(new BlockPos(1, 1, 1)), tier.prefix(), "rock_melting");
                for (int i = 1; i <= tier.lines(); i++) tile.getInventorySlots(null).get(i).setStack(new ItemStack(Items.COBBLESTONE));
                long energy = tile.energy().getMaxEnergy();
                tile.energy().setEnergy(energy);
                for (int tick = 0; tick < 80; tick++) AddonPowerTest.tick(test, tile);
                int output = tile.outputPort().getFluidAmount();
                long used = energy - tile.energy().getEnergy();
                test.assertTrue(used == 40_000L * tier.lines() && output == 125 * tier.lines(),
                        "Melting " + tier + " used " + used + " J for " + output + " mB, buffer " + energy);
                LogUtils.getLogger().info("MKE_HIGH_MELTER {} lines={} energy={} lava={}", tier, tier.lines(), used, output);
            }
            test.succeed();
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "power", batch = "highRecipes")
    public static void advancedLinesCanProcessEveryFamily(GameTestHelper test) {
        var player = InnovationEquipmentTest.player(test);
        try {
            int cases = 0;
            for (var tier : Tier.values()) {
                if (!ModList.get().isLoaded(tier.modId())) continue;
                for (String family : FAMILIES) {
                    if (family.equals("rock_melting")) continue; // All lanes tested together above.
                    var tile = factory(test, player, test.absolutePos(new BlockPos(1, 1, 1)), tier.prefix(), family);
                    var energy = MekanismMachineSupport.energy(tile);
                    long charge = energy.getMaxEnergy();
                    energy.setEnergy(charge);
                    var done = feed(tile, family, tier.lines() - 1);
                    int ticks = 0;
                    while (!done.getAsBoolean() && ticks++ < 510) AddonPowerTest.tick(test, tile);
                    long spent = charge - energy.getEnergy();
                    test.assertTrue(done.getAsBoolean() && spent > 0, "No paid result at " + id(tier.prefix(), family)
                            + " after " + ticks + " ticks, used " + spent + " J");
                    cases++;
                }
            }
            LogUtils.getLogger().info("MKE_HIGH_PROCESSING checked={}", cases);
            test.succeed();
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    // Target the newly added last lane, including its third material input and output.
    private static java.util.function.BooleanSupplier feed(EnthalpyConfigurableTile tile, String family, int lane) {
        var slots = tile.getInventorySlots(null);
        int pair = 2 * lane + 1;
        int triple = 3 * lane + 1;
        int quad = 4 * lane + 1;
        return switch (family) {
            case "metal_reclaiming" -> {
                slots.get(quad).setStack(stack("mekanism:ingot_tin", 3));
                slots.get(quad + 1).setStack(stack("mekenthalpy:silver_ingot", 1));
                slots.getLast().setStack(new ItemStack(Items.GLOWSTONE_DUST, 2));
                yield () -> ItemStack.matches(slots.get(quad + 2).getStack(), stack("mekenthalpy:lumium_ingot", 4));
            }
            case "pulverizing" -> {
                slots.get(quad).setStack(new ItemStack(Items.BONE));
                yield () -> slots.get(quad + 2).getStack().is(Items.BONE_MEAL);
            }
            case "organic_infusing" -> {
                slots.get(triple).setStack(new ItemStack(Items.WHEAT_SEEDS));
                ((OrganicInfuserTile) tile).liquid(lane).setStack(new FluidStack(Fluids.WATER, 250));
                yield () -> slots.get(triple + 2).getStack().is(Items.WHEAT);
            }
            case "fluid_transposing" -> {
                slots.get(pair).setStack(new ItemStack(Items.DIRT, 4));
                ((FluidTransposerTile) tile).inputTank(lane).setStack(new FluidStack(Fluids.WATER, 1_000));
                yield () -> ItemStack.matches(slots.get(pair + 1).getStack(), new ItemStack(Items.MUD, 4));
            }
            case "centrifuging" -> {
                slots.get(triple).setStack(new ItemStack(Items.MUD));
                yield () -> slots.get(triple + 1).getStack().is(Items.DIRT);
            }
            case "pressing" -> {
                slots.get(pair + 1).setStack(new ItemStack(Items.IRON_INGOT));
                slots.get(3).setStack(EnthalpyItems.FORMING_MOLD.toStack());
                yield () -> slots.get(pair + 2).getStack().is(EnthalpyItems.IRON_PLATE.get());
            }
            case "crystallizing" -> {
                slots.get(pair).setStack(MekanismItems.SALT.asStack());
                ((SolidProcessorTile) tile).liquid().setStack(MekanismFluids.BRINE.asStack(2_000));
                yield () -> slots.get(pair + 1).getStack().getCount() == 2;
            }
            case "brewing" -> {
                slots.get(pair + 1).setStack(PotionContents.createItemStack(Items.POTION, Potions.WATER));
                slots.get(3).setStack(new ItemStack(Items.NETHER_WART));
                var expected = PotionContents.createItemStack(Items.POTION, Potions.AWKWARD);
                yield () -> ItemStack.matches(slots.get(pair + 2).getStack(), expected);
            }
            default -> throw new IllegalArgumentException(family);
        };
    }

    private static ItemStack stack(String id, int amount) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElseThrow(), amount);
    }

    @GameTest(template = "power", batch = "highCards")
    public static void theConfigurationCardOnlyPastesSettingsWithinTheSameFamily(GameTestHelper test) {
        var player = InnovationEquipmentTest.player(test);
        var a = test.absolutePos(new BlockPos(0, 1, 1));
        var b = test.absolutePos(new BlockPos(2, 1, 1));
        int copies = 0;
        try {
            for (var family : FAMILIES) {
                var source = factory(test, player, a, "ultimate", family);
                source.setSorting(true);
                source.getConfig().getConfig(TransmissionType.ENERGY).setDataType(DataType.NONE, RelativeSide.FRONT);
                for (var tier : Tier.values()) {
                    if (!ModList.get().isLoaded(tier.modId())) continue;
                    var target = factory(test, player, b, tier.prefix(), family);
                    MekanismMachineSupport.energy(target).setEnergy(74_993);
                    target.setSorting(false);
                    var ports = target.getConfig().getConfig(TransmissionType.ENERGY);
                    ports.setDataType(DataType.INPUT, RelativeSide.FRONT);
                    player.setItemInHand(InteractionHand.MAIN_HAND, MekanismItems.CONFIGURATION_CARD.asStack());
                    player.setShiftKeyDown(true);
                    click(player, a);
                    player.setShiftKeyDown(false);
                    click(player, b);
                    test.assertTrue(ports.getDataType(RelativeSide.FRONT) == DataType.NONE && target.isSorting() == source.isSorting()
                            && MekanismMachineSupport.energy(target).getEnergy() == 74_993, "Paste to " + id(tier.prefix(), family));
                    copies++;
                }
            }
            LogUtils.getLogger().info("MKE_HIGH_FACTORY_CARDS copies={}", copies);
            test.succeed();
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "power", batch = "addonCards")
    public static void nativeAndAddonCardsRespectFactoryAndCubeFamilies(GameTestHelper test) throws ReflectiveOperationException {
        var player = InnovationEquipmentTest.player(test);
        var a = test.absolutePos(new BlockPos(0, 1, 1));
        var b = test.absolutePos(new BlockPos(2, 1, 1));
        int pairs = 0;
        try {
            for (var path : PATHS) {
                var top = path.get(3);
                if (!ModList.get().isLoaded(top.modId())) continue;
                String addon = top.modId() + ":" + top.prefix() + "_";
                String own = "mekenthalpy:" + top.prefix() + "_";
                for (String[] pair : List.of(
                        new String[]{"mekanism:basic_energy_cube", addon + "energy_cube"},
                        new String[]{addon + "energy_cube", "mekanism:ultimate_energy_cube"},
                        new String[]{"mekanism:advanced_smelting_factory", addon + "smelting_factory"},
                        new String[]{addon + "smelting_factory", "mekanism:elite_smelting_factory"},
                        new String[]{"mekenthalpy:ultimate_metal_reclaiming_factory", own + "metal_reclaiming_factory"},
                        new String[]{own + "pressing_factory", "mekenthalpy:basic_pressing_factory"},
                        new String[]{own + "pressing_factory", own + "centrifuging_factory", "deny"},
                        new String[]{own + "metal_reclaiming_factory", own + "pulverizing_factory", "deny"},
                        new String[]{addon + "smelting_factory", "mekanism:elite_crushing_factory", "deny"},
                        new String[]{addon + "energy_cube", own + "rock_melting_factory", "deny"})) {
                    var source = place(test, player, a, pair[0]);
                    var target = place(test, player, b, pair[1]);
                    boolean allow = pair.length == 2;
                    source.getConfig().getConfig(TransmissionType.ENERGY).setDataType(DataType.NONE, RelativeSide.LEFT);
                    var ports = target.getConfig().getConfig(TransmissionType.ENERGY);
                    for (int type = 0; type < (ModList.get().isLoaded("mekanism_card") ? 3 : 1); type++) {
                        ports.setDataType(DataType.INPUT, RelativeSide.LEFT);
                        if (type == 0) {
                            player.setItemInHand(InteractionHand.MAIN_HAND, MekanismItems.CONFIGURATION_CARD.asStack());
                            player.setShiftKeyDown(true);
                            click(player, a);
                            player.setShiftKeyDown(false);
                            click(player, b);
                        } else {
                            var card = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("mekanism_card:memory_card")).orElseThrow().getDefaultInstance();
                            player.setItemInHand(InteractionHand.MAIN_HAND, card);
                            var api = card.getItem().getClass();
                            api.getMethod("handleCopyStatic", Level.class, BlockPos.class, Player.class, ItemStack.class)
                                    .invoke(null, test.getLevel(), a, player, card);
                            if (type == 1) {
                                api.getMethod("handlePasteStatic", Level.class, BlockPos.class, Player.class, ItemStack.class)
                                        .invoke(null, test.getLevel(), b, player, card);
                            } else {
                                api.getMethod("handleBatchPasteStatic", Level.class, java.util.Collection.class, Player.class, ItemStack.class)
                                        .invoke(null, test.getLevel(), List.of(b), player, card);
                            }
                        }
                        test.assertTrue(ports.getDataType(RelativeSide.LEFT) == (allow ? DataType.NONE : DataType.INPUT),
                                "Card " + type + " from " + pair[0] + " to " + pair[1] + " expected allow=" + allow);
                        pairs++;
                    }
                }
            }
            LogUtils.getLogger().info("MKE_ADDON_CARD_CASES checked={}", pairs);
            test.succeed();
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    private static TileEntityConfigurableMachine place(GameTestHelper test, ServerPlayer player, BlockPos pos, String id) {
        test.getLevel().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        var stack = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElseThrow().getDefaultInstance();
        return (TileEntityConfigurableMachine) NativeStorageHoldingTest.place(test, player, pos, stack);
    }

    private static void click(ServerPlayer player, BlockPos pos) {
        player.setPos(Vec3.atBottomCenterOf(pos.south()));
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0, .49, 0), Direction.UP, pos, false);
        player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
    }

    private static ResourceLocation id(String tier, String family) {
        return ResourceLocation.parse("mekenthalpy:" + tier + "_" + family + "_factory");
    }

    private static EnthalpyConfigurableTile factory(GameTestHelper test, ServerPlayer player, BlockPos pos, String tier, String family) {
        return (EnthalpyConfigurableTile) place(test, player, pos, id(tier, family).toString());
    }

    private static int lanes(EnthalpyConfigurableTile tile) {
        return switch (tile) {
            case OrganicInfuserTile t -> t.lineCount();
            case InductionReclaimerTile t -> t.lineCount();
            case FluidTransposerTile t -> t.lineCount();
            case RockMelterTile t -> t.lineCount();
            case SolidProcessorTile t -> t.lineCount();
            default -> throw new IllegalArgumentException(tile.toString());
        };
    }
}
