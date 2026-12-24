package dev.mekenthalpy.tests;

import dev.mekenthalpy.machine.InductionReclaimerBlocks;
import dev.mekenthalpy.machine.InductionReclaimerTile;
import dev.mekenthalpy.material.FoundationMaterials;
import java.util.List;
import java.util.Set;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.MekanismAPI;
import mekanism.api.RelativeSide;
import mekanism.api.Upgrade;
import mekanism.api.chemical.ChemicalStack;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismChemicals;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tile.machine.TileEntityChemicalCrystallizer;
import mekanism.common.tile.machine.TileEntityChemicalDissolutionChamber;
import mekanism.common.tile.machine.TileEntityChemicalWasher;
import mekanism.common.tile.prefab.TileEntityElectricMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.TagKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class FoundationMaterialsTest {
    private static final BlockPos SECOND = new BlockPos(1, 1, 1);
    private static final BlockPos FIRST = SECOND.west();
    private static final BlockPos THIRD = SECOND.east();

    @GameTest(template = "phase2")
    public static void allFoundationOreFeaturesPlaceBothStoneVariantsAndDropTheRightResource(GameTestHelper test) {
        var level = test.getLevel();
        var registered = level.registryAccess();
        var configured = registered.registryOrThrow(Registries.CONFIGURED_FEATURE);
        var placed = registered.registryOrThrow(Registries.PLACED_FEATURE);
        var center = test.absolutePos(new BlockPos(1, 4, 1));
        var generator = level.getChunkSource().getGenerator();
        var silk = new ItemStack(Items.IRON_PICKAXE);
        var enchantment = registered.registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.SILK_TOUCH);
        EnchantmentHelper.updateEnchantments(silk, mutable -> mutable.set(enchantment, 1));
        for (String ore : FoundationMaterials.MINED) {
            var id = FoundationMaterials.id(ore + "_ore");
            var feature = configured.getOptional(id).orElseThrow();
            test.assertTrue(placed.containsKey(id), "Must register the biome-filtered placement for " + id);
            for (var host : List.of(Blocks.STONE, Blocks.DEEPSLATE)) {
                var block = FoundationMaterials.block((host == Blocks.STONE ? "" : "deepslate_") + ore + "_ore");
                var footprint = BlockPos.betweenClosed(center.offset(-3, -2, -3), center.offset(3, 3, 3));
                for (var pos : footprint) {
                    level.setBlock(pos, host.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
                for (int x : new int[]{-5, 0, 5}) {
                    for (int z : new int[]{-5, 0, 5}) {
                        var chunk = level.getChunkAt(center.offset(x, 0, z));
                        if (!chunk.hasPrimedHeightmap(Heightmap.Types.OCEAN_FLOOR_WG)) {
                            Heightmap.primeHeightmaps(chunk, Set.of(Heightmap.Types.OCEAN_FLOOR_WG));
                        }
                    }
                }
                var random = RandomSource.create(30719L);
                for (int attempt = 0; attempt < 16; attempt++) {
                    feature.place(level, generator, random, center);
                }
                var found = BlockPos.findClosestMatch(center, 3, 3, pos -> level.getBlockState(pos).is(block)).orElseThrow();
                var state = level.getBlockState(found);
                var tag = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("c", "ores/" + ore));
                test.assertTrue(new ItemStack(block).is(tag), "Both ore blocks must share the common material tag");
                Item resource = switch (ore) {
                    case "silver", "nickel" -> item("raw_" + ore);
                    case "sulfur" -> MekanismItems.SULFUR_DUST.get();
                    default -> item(ore);
                };
                test.assertTrue(sum(state.getDrops(loot(test, found, new ItemStack(Items.IRON_PICKAXE))), resource) == 1
                                && sum(state.getDrops(loot(test, found, silk)), block.asItem()) == 1,
                        "Standard harvest and Silk Touch must return their respective drops for " + id);
            }
        }
        test.succeed();
    }

    @GameTest(template = "phase2", timeoutTicks = 225)
    public static void bothNativeEnrichmentChambersProduceTwoDustsFromOneOre(GameTestHelper test) {
        var silver = placeEnricher(test, FIRST, "silver");
        var nickel = placeEnricher(test, THIRD, "nickel");
        test.runAfterDelay(208, () -> {
            for (var entry : List.of(new Run(silver, "silver"), new Run(nickel, "nickel"))) {
                var slots = entry.tile().getInventorySlots(null);
                test.assertTrue(slots.getFirst().isEmpty()
                                && ItemStack.matches(slots.get(1).getStack(), new ItemStack(item(entry.metal() + "_dust"), 2)),
                        "Actual native enrichment must spend one ore and yield two matching dusts: " + entry.metal());
            }
            test.succeed();
        });
    }

    @GameTest(template = "phase2", timeoutTicks = 650)
    public static void silverOreRunsThroughMekDissolutionWashingAndFiveCrystallizations(GameTestHelper test) {
        var level = test.getLevel();
        test.setBlock(FIRST, MekanismBlocks.CHEMICAL_DISSOLUTION_CHAMBER.get());
        test.setBlock(SECOND, MekanismBlocks.CHEMICAL_WASHER.get());
        test.setBlock(THIRD, MekanismBlocks.CHEMICAL_CRYSTALLIZER.get());
        TileEntityChemicalDissolutionChamber dissolver = test.getBlockEntity(FIRST);
        TileEntityChemicalWasher washer = test.getBlockEntity(SECOND);
        TileEntityChemicalCrystallizer crystallizer = test.getBlockEntity(THIRD);
        for (var machine : List.of(washer, crystallizer)) {
            AddonPowerTest.fillSpeedSlots(test, machine);
            machine.getComponent().addUpgrades(Upgrade.ENERGY, 8);
        }
        var dirty = level.registryAccess().registryOrThrow(MekanismAPI.CHEMICAL_REGISTRY_NAME).get(FoundationMaterials.id("dirty_silver"));
        var clean = level.registryAccess().registryOrThrow(MekanismAPI.CHEMICAL_REGISTRY_NAME).get(FoundationMaterials.id("clean_silver"));
        dissolver.getInventorySlots(null).get(1).setStack(new ItemStack(FoundationMaterials.block("silver_ore")));
        dissolver.getChemicalTanks(null).getFirst().setStack(new ChemicalStack(MekanismChemicals.SULFURIC_ACID.get(), 1_000));
        dissolver.getEnergyContainer().setEnergy(dissolver.getEnergyContainer().getMaxEnergy());

        test.runAfterDelay(110, () -> {
            var slurry = dissolver.getChemicalTanks(null).get(1).getStack();
            test.assertTrue(slurry.getChemical() == dirty && slurry.getAmount() == 1_000
                            && dissolver.getInventorySlots(null).get(1).isEmpty(),
                    "An actual dissolution chamber must consume one ore and generate 1000 mB of its own slurry");
            var feed = dissolver.getChemicalTanks(null).get(1).extract(1_000, Action.EXECUTE, AutomationType.INTERNAL);
            washer.getChemicalTanks(null).getFirst().setStack(feed);
            washer.getFluidTanks(null).getFirst().setStack(new FluidStack(Fluids.WATER, 5_000));
            washer.getEnergyContainer().setEnergy(washer.getEnergyContainer().getMaxEnergy());

            test.runAfterDelay(100, () -> {
                var washed = washer.getChemicalTanks(null).get(1).extract(1_000, Action.EXECUTE, AutomationType.INTERNAL);
                test.assertTrue(washed.getChemical() == clean && washed.getAmount() == 1_000
                                && washer.getChemicalTanks(null).getFirst().isEmpty()
                                && washer.getFluidTanks(null).getFirst().isEmpty(),
                        "Conserved material must wash from 1000 mB dirty to 1000 mB clean and spend 5000 mB water");
                crystallizer.getChemicalTanks(null).getFirst().setStack(washed);
                crystallizer.getEnergyContainer().setEnergy(crystallizer.getEnergyContainer().getMaxEnergy());
                test.runAfterDelay(420, () -> {
                    var crystals = crystallizer.getInventorySlots(null).get(1).getStack();
                    test.assertTrue(crystallizer.getChemicalTanks(null).getFirst().isEmpty()
                                    && ItemStack.matches(crystals, new ItemStack(item("crystal_silver"), 5)),
                            "Exactly five native crystallization batches must settle without leaving redundant feed");
                    test.succeed();
                });
            });
        });
    }

    @GameTest(template = "phase2", timeoutTicks = 260)
    public static void alloyingWithTheExistingInductionFurnaceConsumesBothInputs(GameTestHelper test) {
        var level = test.getLevel();
        test.setBlock(SECOND, InductionReclaimerBlocks.Variant.MACHINE.block());
        InductionReclaimerTile machine = test.getBlockEntity(SECOND);
        var pos = machine.getBlockPos();
        var facing = machine.getDirection();
        var base = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, RelativeSide.LEFT.getDirection(facing));
        var alloy = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, RelativeSide.BACK.getDirection(facing));
        var output = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, RelativeSide.FRONT.getDirection(facing));
        var power = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, Direction.UP);
        test.assertTrue(base.insertItem(0, new ItemStack(Items.IRON_INGOT, 2), false).isEmpty()
                        && alloy.insertItem(0, new ItemStack(item("nickel_ingot")), false).isEmpty()
                        && power.receiveEnergy(4_800, false) == 4_800,
                "The existing automated ports must accept all ingots and the exact charge");
        test.runAfterDelay(246, () -> {
            test.assertTrue(ItemStack.matches(output.extractItem(0, 64, false), new ItemStack(item("invar_ingot"), 3))
                            && base.getStackInSlot(0).isEmpty() && alloy.getStackInSlot(0).isEmpty()
                            && machine.energy().getEnergy() == 0,
                    "Two iron and one nickel must settle three invar ingots after exactly 12,000 J");
            test.succeed();
        });
    }

    @GameTest(template = "phase2")
    public static void allAlloysHaveBenchRecipesAndLumiumHasAWorkingUse(GameTestHelper test) {
        var level = test.getLevel();
        var recipes = level.getRecipeManager();
        for (String alloy : List.of("invar", "electrum", "constantan", "signalum", "lumium", "enderium")) {
            for (String kind : List.of("blend", "ingot_from_dust_smelting", "gear", "plate")) {
                test.assertTrue(recipes.byKey(FoundationMaterials.id("foundation/" + alloy + "/" + kind)).isPresent(),
                        "All alloy workstation routes must load for " + alloy + "/" + kind);
            }
        }
        var empty = ItemStack.EMPTY;
        var amethyst = new ItemStack(Items.AMETHYST_SHARD);
        var lumium = new ItemStack(item("lumium_ingot"));
        var grid = CraftingInput.of(3, 3, List.of(empty, amethyst, empty, lumium, new ItemStack(Items.EMERALD), lumium, empty, amethyst, empty));
        var found = recipes.getRecipeFor(RecipeType.CRAFTING, grid, level).orElseThrow();
        var result = found.value().assemble(grid, level.registryAccess());
        test.assertTrue(result.is(item("experience_crystal")) && result.getCount() == 1,
                "A new foundation alloy must be immediately usable in equipment");
        test.succeed();
    }

    private static TileEntityElectricMachine placeEnricher(GameTestHelper test, BlockPos pos, String ore) {
        test.setBlock(pos, MekanismBlocks.ENRICHMENT_CHAMBER.get());
        TileEntityElectricMachine tile = test.getBlockEntity(pos);
        tile.getInventorySlots(null).getFirst().setStack(new ItemStack(FoundationMaterials.block(ore + "_ore")));
        tile.getEnergyContainer().setEnergy(tile.getEnergyContainer().getMaxEnergy());
        return tile;
    }

    private static LootParams.Builder loot(GameTestHelper test, BlockPos pos, ItemStack tool) {
        return new LootParams.Builder(test.getLevel()).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(pos))
                .withParameter(LootContextParams.TOOL, tool);
    }

    private static int sum(List<ItemStack> drops, Item wanted) {
        return drops.stream().filter(stack -> stack.is(wanted)).mapToInt(ItemStack::getCount).sum();
    }

    private static Item item(String name) {
        return BuiltInRegistries.ITEM.getOptional(FoundationMaterials.id(name)).orElseThrow();
    }

    private record Run(TileEntityElectricMachine tile, String metal) {
    }
}
