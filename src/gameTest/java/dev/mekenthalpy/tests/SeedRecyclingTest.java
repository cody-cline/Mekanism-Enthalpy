package dev.mekenthalpy.tests;

import dev.mekenthalpy.machine.OrganicInfuserBlocks.Variant;
import dev.mekenthalpy.machine.OrganicInfuserTile;
import dev.mekenthalpy.menu.OrganicInfuserMenu;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;
import mekanism.api.inventory.IInventorySlot;
import mekanism.common.recipe.MekanismRecipeType;
import mekanism.common.registries.MekanismItems;
import mekanism.common.resource.PrimaryResource;
import mekanism.common.resource.ResourceType;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpycoverageqa")
@PrefixGameTestTemplate(false)
public final class SeedRecyclingTest {
    private static final BlockPos POS = new BlockPos(1, 1, 1);
    private static final int RESERVE = 8;

    private record Harvest(int crop, int seeds) {
    }

    @GameTest(template = "phase2", batch = "seedRecycling")
    public static void oneSeedKeepsEveryLaneRunning(GameTestHelper test) {
        for (var variant : List.of(Variant.MACHINE, Variant.BASIC, Variant.ULTIMATE)) {
            var tile = place(test, variant);
            var crops = List.of(Items.WHEAT_SEEDS, Items.CARROT, Items.POTATO);
            var expected = new int[tile.lineCount()];
            var wheat = new int[tile.lineCount()];
            tile.setRecycling(true);
            for (int line = 0; line < tile.lineCount(); line++) {
                slot(tile, line, 0).setStack(new ItemStack(crops.get(line % 3)));
                expected[line] = 1;
            }
            int returned = 0;
            for (int cycle = 1; cycle <= 25; cycle++) {
                var harvests = cycle(test, tile);
                for (int line = 0; line < tile.lineCount(); line++) {
                    var seed = slot(tile, line, 0).getStack();
                    test.assertTrue(seed.is(crops.get(line % 3)), "Lane " + line + " ran out of seeds after cycle " + cycle);
                    if (line % 3 == 0) {
                        wheat[line] += harvests.get(line).crop();
                        returned += harvests.get(line).seeds() - 1;
                        test.assertTrue(slot(tile, line, 2).getCount() == wheat[line], "Recycling must leave the wheat alone");
                    } else {
                        expected[line] += harvests.get(line).crop() - 1;
                        test.assertTrue(seed.getCount() + slot(tile, line, 2).getCount() == expected[line]
                                        && seed.getCount() == Math.min(expected[line], RESERVE),
                                "Lane " + line + " must refill its reserve first and lose or create nothing, cycle " + cycle);
                    }
                }
                int seeds = tile.getInventorySlots(null).get(tile.getInventorySlots(null).size() - 2).getCount();
                int planted = IntStream.range(0, tile.lineCount()).filter(line -> line % 3 == 0).map(line -> slot(tile, line, 0).getCount()).sum();
                int lanes = (tile.lineCount() + 2) / 3;
                test.assertTrue(seeds + planted == lanes + returned, "Wheat seeds must be conserved in cycle " + cycle);
            }
        }
        test.succeed();
    }

    @GameTest(template = "phase2", batch = "seedRecycling")
    public static void withoutTheToggleSeedsAreUsedUp(GameTestHelper test) {
        var tile = place(test, Variant.MACHINE);
        test.assertTrue(!tile.isRecycling(), "Recycling must be off by default");
        for (var seed : List.of(Items.WHEAT_SEEDS, Items.CARROT)) {
            slot(tile, 0, 0).setStack(new ItemStack(seed));
            cycle(test, tile);
            test.assertTrue(slot(tile, 0, 0).isEmpty() && !slot(tile, 0, 2).isEmpty(), "The ordinary machine must use up " + seed);
            slot(tile, 0, 2).setStack(ItemStack.EMPTY);
        }
        test.succeed();
    }

    @GameTest(template = "phase2", batch = "seedRecycling")
    public static void aFullOutputTurnsIntoSeedsBeforeTheLaneWaits(GameTestHelper test) {
        var tile = place(test, Variant.MACHINE);
        tile.setRecycling(true);
        var seed = slot(tile, 0, 0);
        var output = slot(tile, 0, 2);
        seed.setStack(new ItemStack(Items.CARROT));
        output.setStack(new ItemStack(Items.CARROT, 64));
        int total = 65;
        int cycles = 0;
        while (run(tile)) {
            total += last.crop() - 1;
            cycles++;
            test.assertTrue(output.getCount() == 64 && seed.getCount() + output.getCount() == total, "Carrots lost with a full output");
        }
        test.assertTrue(cycles >= 20 && seed.getCount() >= 62, "The seed slot must take the harvest until it is full, not " + seed.getStack());
        output.setStack(new ItemStack(Items.CARROT, 32));
        test.assertTrue(run(tile), "Taking carrots out must start the lane again");

        var returned = tile.getInventorySlots(null).get(tile.getInventorySlots(null).size() - 2);
        seed.setStack(new ItemStack(Items.WHEAT_SEEDS));
        output.setStack(ItemStack.EMPTY);
        returned.setStack(new ItemStack(Items.WHEAT_SEEDS, 64));
        for (int i = 0; i < 25; i++) {
            test.assertTrue(run(tile), "Unwanted seeds must not stop the wheat, cycle " + i);
        }
        test.assertTrue(output.getStack().is(Items.WHEAT) && output.getCount() >= 40, "The wheat harvest must continue");
        test.succeed();
    }

    @GameTest(template = "phase2", batch = "seedRecycling")
    public static void theToggleFollowsTheMachine(GameTestHelper test) {
        var level = test.getLevel();
        var registries = level.registryAccess();
        var tile = place(test, Variant.MACHINE);
        var player = OrganicInfuserIntegrationTest.nearbyPlayer(test, tile);
        try {
            tile.openGui(player);
            var menu = player.containerMenu;
            test.assertTrue(menu instanceof OrganicInfuserMenu && !menu.clickMenuButton(player, 1) && !tile.isRecycling()
                            && menu.clickMenuButton(player, OrganicInfuserMenu.TOGGLE_RECYCLING) && tile.isRecycling()
                            && menu.clickMenuButton(player, OrganicInfuserMenu.TOGGLE_RECYCLING) && !tile.isRecycling(),
                    "The button must switch recycling on and off");
            menu.clickMenuButton(player, OrganicInfuserMenu.TOGGLE_RECYCLING);
            player.closeContainer();

            var saved = tile.saveWithoutMetadata(registries);
            tile = place(test, Variant.MACHINE);
            tile.loadWithComponents(saved, registries);
            test.assertTrue(tile.isRecycling(), "Saving must keep the setting");

            var drop = drop(test, tile);
            var tier = Variant.MACHINE;
            for (var next : List.of(Variant.BASIC, Variant.ADVANCED, Variant.ELITE, Variant.ULTIMATE)) {
                var installer = switch (next) {
                    case BASIC -> MekanismItems.BASIC_TIER_INSTALLER;
                    case ADVANCED -> MekanismItems.ADVANCED_TIER_INSTALLER;
                    case ELITE -> MekanismItems.ELITE_TIER_INSTALLER;
                    default -> MekanismItems.ULTIMATE_TIER_INSTALLER;
                };
                tile = OrganicInfuserIntegrationTest.upgrade(test, player, tile, installer.asItem(), next);
                test.assertTrue(tile.isRecycling(), "The tier installer must keep the setting from " + tier);
                var item = drop(test, tile);
                test.assertTrue(placeItem(test, next, item).isRecycling(), "Breaking and placing must keep the setting of " + next);
                tile = test.getBlockEntity(POS);
                tier = next;
            }
            test.assertTrue(placeItem(test, Variant.MACHINE, drop).isRecycling()
                            && !placeItem(test, Variant.MACHINE, new ItemStack(Variant.MACHINE.block())).isRecycling(),
                    "The dropped machine must keep the setting and a new one must not have it");

            var recipe = level.getRecipeManager().byKey(id("factory/basic/organic_infusing")).orElseThrow();
            var grid = CraftingInput.of(3, 3, recipe.value().getIngredients().stream()
                    .map(ingredient -> ingredient.test(drop) ? drop : ingredient.getItems()[0].copy()).toList());
            var crafted = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level).orElseThrow()
                    .value().assemble(grid, registries);
            test.assertTrue(placeItem(test, Variant.BASIC, crafted).isRecycling(), "Crafting a factory must keep the setting");

            var from = test.absolutePos(POS);
            var to = from.east(2);
            level.setBlockAndUpdate(to, Variant.MACHINE.block().defaultBlockState());
            player.setItemInHand(InteractionHand.MAIN_HAND, MekanismItems.CONFIGURATION_CARD.asStack());
            player.setShiftKeyDown(true);
            click(player, from);
            player.setShiftKeyDown(false);
            click(player, to);
            test.assertTrue(((OrganicInfuserTile) level.getBlockEntity(to)).isRecycling(), "The configuration card must copy the setting");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    @GameTest(template = "phase2", batch = "seedRecycling")
    public static void upgradeMaterialsAlsoComeFromTheCrusherAndTheCraftingTable(GameTestHelper test) {
        var level = test.getLevel();
        var metals = List.of("soul_infused", "twinite", "shellite", "dragonsteel", "abyssal", "prismalium", "melodium", "stellarium");
        for (var metal : metals) {
            crush(test, item(metal + "_ingot"), item(metal + "_dust"));
        }
        crush(test, Items.DRAGON_HEAD, item("ancient_dust"));
        crush(test, Items.SOUL_SAND, item("soul_sand_dust"));

        var nickel = item("nickel_dust");
        var gold = MekanismItems.PROCESSED_RESOURCES.get(ResourceType.DUST,
                PrimaryResource.GOLD).asItem();
        var netherite = MekanismItems.NETHERITE_DUST.asItem();
        blend(test, "prismalium", 2, Items.PRISMARINE_CRYSTALS, Items.PRISMARINE_SHARD, Items.PRISMARINE_SHARD, Items.PRISMARINE_SHARD, nickel, nickel);
        blend(test, "melodium", 1, Items.AMETHYST_SHARD, Items.AMETHYST_SHARD, Items.CHORUS_FRUIT, Items.CHORUS_FRUIT, gold);
        blend(test, "stellarium", 4, netherite, netherite, netherite, netherite, Items.NETHER_STAR,
                Items.CLAY_BALL, Items.CLAY_BALL, Items.CLAY_BALL, Items.CLAY_BALL);
        for (var metal : metals) {
            test.assertTrue(level.getRecipeManager().byKey(id("foundation/" + metal + "/blend")).isPresent()
                    && level.getRecipeManager().byKey(id("foundation/" + metal + "/ingot_from_dust_smelting")).isPresent(), "No machine-free route to " + metal);
        }
        test.succeed();
    }

    private static void crush(GameTestHelper test, Item input, Item output) {
        var recipe = MekanismRecipeType.CRUSHING.get().getInputCache().findFirstRecipe(test.getLevel(), new ItemStack(input));
        test.assertTrue(recipe != null && ItemStack.matches(recipe.getOutput(new ItemStack(input)), new ItemStack(output)),
                "One " + input + " must crush into one " + output);
    }

    private static void blend(GameTestHelper test, String metal, int count, Item... items) {
        var stacks = new ArrayList<>(Collections.nCopies(9, ItemStack.EMPTY));
        for (int i = 0; i < items.length; i++) {
            stacks.set(i, new ItemStack(items[i]));
        }
        var level = test.getLevel();
        var grid = CraftingInput.of(3, 3, stacks);
        var result = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level).orElseThrow().value().assemble(grid, level.registryAccess());
        test.assertTrue(ItemStack.matches(result, new ItemStack(item(metal + "_dust"), count)), "Wrong blend for " + metal + ": " + result);
    }

    private static Harvest last;

    /** Runs one harvest on every lane, topping up water and energy, and returns what each lane rolled. */
    private static List<Harvest> cycle(GameTestHelper test, OrganicInfuserTile tile) {
        var rolls = new Harvest[tile.lineCount()];
        for (int line = 0; line < tile.lineCount(); line++) {
            tile.getFluidTanks(null).get(line).setStack(new FluidStack(Fluids.WATER, 1_000));
        }
        // Lanes start and finish together, so the sample of the first tick is the one they pay out.
        for (int tick = 0; tick < 500; tick++) {
            tick(tile);
            if (tick == 0) {
                for (int line = 0; line < rolls.length; line++) {
                    rolls[line] = roll(tile, line);
                }
            }
        }
        for (int line = 0; line < rolls.length; line++) {
            test.assertTrue(rolls[line] != null && tile.progressTicks(line) == 0, "Lane " + line + " must finish its harvest");
        }
        return List.of(rolls);
    }

    /** Runs one harvest of a single machine, or returns false when it waits. */
    private static boolean run(OrganicInfuserTile tile) {
        tile.getFluidTanks(null).getFirst().setStack(new FluidStack(Fluids.WATER, 1_000));
        for (int tick = 0; tick < 500; tick++) {
            tick(tile);
            if (tick == 0) {
                last = roll(tile, 0);
                if (last == null) return false;
            }
        }
        return tile.progressTicks() == 0;
    }

    private static Harvest roll(OrganicInfuserTile tile, int line) {
        var data = tile.saveWithoutMetadata(tile.getLevel().registryAccess());
        var work = tile.lineCount() == 1 ? data.getCompound("mekenthalpy_organic_infusing_work")
                : data.getList("mekenthalpy_organic_infusing_lines", Tag.TAG_COMPOUND).getCompound(line);
        CompoundTag sample = work.getCompound("sample");
        return sample.isEmpty() ? null : new Harvest(sample.getInt("harvest"), sample.getInt("seed_return"));
    }

    private static void tick(OrganicInfuserTile tile) {
        tile.energy().setEnergy(tile.energy().getMaxEnergy());
        TileEntityMekanism.tickServer(tile.getLevel(), tile.getBlockPos(), tile.getBlockState(), tile);
    }

    private static OrganicInfuserTile place(GameTestHelper test, Variant variant) {
        test.setBlock(POS, Blocks.AIR);
        test.setBlock(POS, variant.block());
        return test.getBlockEntity(POS);
    }

    private static OrganicInfuserTile placeItem(GameTestHelper test, Variant variant, ItemStack stack) {
        test.assertTrue(stack.is(variant.block().asItem()), "Expected " + variant + " instead of " + stack);
        var tile = place(test, variant);
        tile.applyComponentsFromItemStack(InnovationEquipmentTest.reload(test, stack));
        return tile;
    }

    private static ItemStack drop(GameTestHelper test, OrganicInfuserTile tile) {
        return Block.getDrops(tile.getBlockState(), test.getLevel(), tile.getBlockPos(), tile, null, new ItemStack(Items.DIAMOND_PICKAXE))
                .stream().filter(stack -> stack.is(tile.getBlockState().getBlock().asItem())).findFirst().orElseThrow();
    }

    private static void click(ServerPlayer player, BlockPos pos) {
        player.setPos(Vec3.atBottomCenterOf(pos.south()));
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0, .49, 0), Direction.UP, pos, false);
        player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
    }

    private static IInventorySlot slot(OrganicInfuserTile tile, int line, int port) {
        return tile.getInventorySlots(null).get(line * 3 + port + (line == 0 ? 0 : 1));
    }

    private static Item item(String name) {
        return BuiltInRegistries.ITEM.getOptional(id(name)).orElseThrow();
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("mekenthalpy", path);
    }
}
