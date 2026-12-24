package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.fluid.PotionFluid;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.FluidTransposerBlocks;
import dev.mekenthalpy.machine.FluidTransposerTile;
import dev.mekenthalpy.machine.SolidProcessorBlocks;
import dev.mekenthalpy.machine.SolidProcessorBlocks.Variant;
import dev.mekenthalpy.machine.SolidProcessorTile;
import dev.mekenthalpy.recipe.AdaptiveBrewingRecipes;
import dev.mekenthalpy.recipe.BulkBrewingRecipe;
import java.util.List;
import java.util.function.Consumer;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.RelativeSide;
import mekanism.common.inventory.container.tile.MekanismTileContainer;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.transmitter.TileEntityMechanicalPipe;
import mekanism.common.util.UnitDisplayUtils.EnergyUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class BulkBrewingTest {
    @GameTest(template = "phase2", batch = "bottledBrewing")
    public static void bottleRecipesFollowTheBrewingRegistryAndKeepExplicitOverrides(GameTestHelper test) {
        record Mix(Item bottle, Holder<Potion> potion, Item reagent) {}
        var level = test.getLevel();
        var recipes = AdaptiveBrewingRecipes.recipes(level);
        for (var mix : List.of(new Mix(Items.POTION, Potions.WATER, Items.NETHER_WART),
                new Mix(Items.POTION, Potions.AWKWARD, Items.GLISTERING_MELON_SLICE),
                new Mix(Items.POTION, Potions.HEALING, Items.GLOWSTONE_DUST),
                new Mix(Items.POTION, Potions.NIGHT_VISION, Items.REDSTONE),
                new Mix(Items.POTION, Potions.HEALING, Items.GUNPOWDER),
                new Mix(Items.SPLASH_POTION, Potions.HEALING, Items.DRAGON_BREATH))) {
            var input = PotionContents.createItemStack(mix.bottle(), mix.potion());
            var reagent = new ItemStack(mix.reagent());
            var expected = level.potionBrewing().mix(reagent, input);
            var matches = recipes.stream().filter(holder -> {
                var recipe = holder.value();
                return !recipe.resumeOnly() && recipe.input().test(input) && recipe.reagent().orElseThrow().test(reagent);
            }).toList();
            test.assertTrue(!ItemStack.matches(expected, input) && matches.size() == 1
                            && ItemStack.matches(matches.getFirst().value().primary(), expected),
                    "Expected one usable bottle recipe with the original brewing result for " + input + " and " + reagent);
            if (mix.reagent() == Items.NETHER_WART) {
                test.assertTrue(matches.getFirst().id().equals(ResourceLocation.fromNamespaceAndPath("mekenthalpy", "brewing/awkward")),
                        "The existing explicit recipe must take precedence over a generated fallback");
            }
        }
        test.succeed();
    }

    @GameTest(template = "phase2", batch = "bottledBrewing", timeoutTicks = 110)
    public static void oneItemPortFeedsBottlesAndReagentIntoTheFactory(GameTestHelper test) {
        var tile = place(test, test.absolutePos(new BlockPos(1, 1, 1)), Variant.BASIC_BREWING);
        var inlet = items(test, tile, RelativeSide.LEFT);
        var outlet = items(test, tile, RelativeSide.FRONT);
        for (int lane = 0; lane < tile.lineCount(); lane++) {
            var bottle = PotionContents.createItemStack(Items.POTION, Potions.AWKWARD);
            test.assertTrue(inlet.insertItem(lane, bottle, false).isEmpty(), "The left-side port must accept a bottle on every lane");
        }
        int reagentSlot = tile.lineCount();
        test.assertTrue(inlet.getSlots() == tile.lineCount() + 3
                        && inlet.insertItem(reagentSlot, new ItemStack(Items.GLISTERING_MELON_SLICE, tile.lineCount()), false).isEmpty(),
                "The reagent follows the bottle lanes and precedes the two container inputs on the same port");
        power(test, tile, 2_400L * tile.lineCount());
        test.succeedWhen(() -> {
            for (int lane = 0; lane < tile.lineCount(); lane++) {
                var expected = PotionContents.createItemStack(Items.POTION, Potions.HEALING);
                test.assertTrue(ItemStack.matches(outlet.extractItem(lane, 1, true), expected),
                        "Each lane must make one healing potion at the normal output port");
            }
            test.assertTrue(inlet.getStackInSlot(reagentSlot).isEmpty() && tile.energy().getEnergy() == 0
                            && tile.liquid().isEmpty() && tile.brewedLiquid().isEmpty(),
                    "Bottled brewing must use the paid batch energy and one reagent per bottle without using the tanks");
        });
    }

    @GameTest(template = "phase2", batch = "brewingFactoryLayout")
    public static void allBrewingMenusKeepContainerSlotsClearOfLanesAndInventory(GameTestHelper test) {
        var pos = test.absolutePos(new BlockPos(1, 1, 1));
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        for (var variant : List.of(Variant.BREWER, Variant.BASIC_BREWING, Variant.ADVANCED_BREWING,
                Variant.ELITE_BREWING, Variant.ULTIMATE_BREWING)) {
            var tile = place(test, pos, variant);
            var menuType = tile.lineCount() == 1 ? SolidProcessorBlocks.MENU : SolidProcessorBlocks.FACTORY_MENU;
            var menu = (MekanismTileContainer<?>) menuType.getProvider(tile.getDisplayName(), tile, false)
                    .createMenu(1, player.getInventory(), player);
            var machineSlots = tile.getInventorySlots(null);
            var slots = menu.getInventoryContainerSlots().stream().filter(slot -> machineSlots.contains(slot.getInventorySlot())).toList();
            test.assertTrue(slots.size() == 2 * tile.lineCount() + 6, "Missing a lane, reagent, charger, or container slot: " + variant);
            int inventoryY = menu.getMainInventorySlots().getFirst().y;
            for (int i = 0; i < slots.size(); i++) {
                var slot = slots.get(i);
                test.assertTrue(slot.y + 18 <= inventoryY - 10, "Slot intersects the player inventory label: " + variant);
                for (int j = i + 1; j < slots.size(); j++) {
                    var next = slots.get(j);
                    test.assertTrue(Math.abs(slot.x - next.x) >= 18 || Math.abs(slot.y - next.y) >= 18,
                            "Brewing slots intersect at " + slot.x + "," + slot.y + " and " + next.x + "," + next.y + " in " + variant);
                }
            }
            menu.removed(player);
        }
        test.succeed();
    }

    @GameTest(template = "phase2", batch = "bottledBrewing", timeoutTicks = 115)
    public static void containerSlotsBrewOneBucketAndReturnFourBottles(GameTestHelper test) {
        var tile = place(test, test.absolutePos(new BlockPos(1, 1, 1)), Variant.BREWER);
        var slots = tile.getInventorySlots(null);
        int containers = slots.size() - 4;
        var inlet = slots.get(containers);
        var returned = slots.get(containers + 1);
        var bottling = slots.get(containers + 2);
        var bottled = slots.getLast();
        test.assertTrue(inlet.insertItem(new ItemStack(Items.WATER_BUCKET), Action.EXECUTE, AutomationType.MANUAL).isEmpty(),
                "The dedicated inlet slot must accept a water bucket");
        test.assertTrue(bottling.insertItem(new ItemStack(Items.GLASS_BOTTLE, 4), Action.EXECUTE, AutomationType.MANUAL).isEmpty(),
                "Queue four bottles before brewing");
        reagent(test, tile, Items.NETHER_WART, 1);
        power(test, tile, 7_200);
        test.runAfterDelay(7, () -> test.assertTrue(returned.getStack().is(Items.BUCKET) && inlet.isEmpty()
                        && FluidStack.matches(tile.liquid().getFluid(), new FluidStack(Fluids.WATER, 1_000)),
                "A bucket supplies a full batch and returns one empty bucket"));
        test.runAfterDelay(86, () -> {
            var expected = PotionContents.createItemStack(Items.POTION, Potions.AWKWARD);
            test.assertTrue(ItemStack.matches(bottled.getStack(), expected) && bottling.getCount() == 3
                            && tile.brewedLiquid().getFluidAmount() == 750 && tile.liquid().isEmpty() && tile.energy().getEnergy() == 0,
                    "A blocked result slot preserves the remaining three doses and three bottles");
            for (int i = 0; i < 4; i++) {
                test.runAfterDelay(1L + 2L * i, () -> test.assertTrue(
                        ItemStack.matches(bottled.extractItem(1, Action.EXECUTE, AutomationType.MANUAL), expected),
                        "Each 250 mB dose must return an awkward potion"));
            }
            test.runAfterDelay(10, () -> {
                test.assertTrue(bottled.isEmpty() && bottling.isEmpty() && tile.brewedLiquid().isEmpty(),
                        "Four bottles must settle into four doses with no residual fluid");
                test.succeed();
            });
        });
    }

    @GameTest(template = "phase2", batch = "bottledBrewing")
    public static void heldWaterAndPotionContainersUseTheConfiguredFaces(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(1, 1, 1));
        var tile = place(test, pos, Variant.BASIC_BREWING);
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        var rear = new BlockHitResult(Vec3.atCenterOf(pos).add(-.49, 0, 0), Direction.WEST, pos, false);
        var front = new BlockHitResult(Vec3.atCenterOf(pos).add(.49, 0, 0), Direction.EAST, pos, false);
        var hand = InteractionHand.MAIN_HAND;
        player.setItemInHand(hand, new ItemStack(Items.WATER_BUCKET));
        test.assertTrue(tile.getBlockState().useItemOn(player.getMainHandItem(), level, player, hand, rear).consumesAction()
                        && player.getMainHandItem().is(Items.BUCKET) && tile.liquid().getFluidAmount() == 1_000,
                "The configured rear inlet must empty a held water bucket");
        player.setItemInHand(hand, PotionContents.createItemStack(Items.POTION, Potions.WATER));
        test.assertTrue(!NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, hand, pos, front))
                        .getCancellationResult().consumesAction()
                        && tile.liquid().getFluidAmount() == 1_000, "The front outlet must not accept a filled water bottle");
        test.assertTrue(NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, hand, pos, rear))
                        .getCancellationResult().consumesAction()
                        && player.getMainHandItem().is(Items.GLASS_BOTTLE)
                        && FluidStack.matches(tile.liquid().getFluid(), new FluidStack(Fluids.WATER, 1_250)),
                "A held water bottle contributes 250 mB of the same water as the bucket");

        var nightVision = new PotionContents(Potions.LONG_NIGHT_VISION);
        tile.brewedLiquid().setStack(PotionFluid.dose(nightVision, 249));
        test.assertTrue(!NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, hand, pos, front)).isCanceled()
                        && tile.brewedLiquid().getFluidAmount() == 249, "A partial dose must not fill a bottle");
        tile.brewedLiquid().setStack(PotionFluid.dose(nightVision, 500));
        test.assertTrue(NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, hand, pos, front))
                        .getCancellationResult().consumesAction()
                        && player.getMainHandItem().is(Items.POTION)
                        && nightVision.equals(player.getMainHandItem().get(DataComponents.POTION_CONTENTS))
                        && tile.brewedLiquid().getFluidAmount() == 250,
                "The configured front outlet must bottle precisely one matching dose");
        test.succeed();
    }

    @GameTest(template = "phase2", batch = "bulkBrewing", timeoutTicks = 180)
    public static void aSealPausesPaidBulkWorkInOnlyOneColumn(GameTestHelper test) {
        var tile = place(test, test.absolutePos(new BlockPos(1, 1, 1)), Variant.BASIC_BREWING);
        var input = PotionFluid.dose(new PotionContents(Potions.NIGHT_VISION), 3_000);
        var output = PotionFluid.dose(new PotionContents(Potions.LONG_NIGHT_VISION), 3_000);
        addLiquid(test, tile, input);
        reagent(test, tile, Items.REDSTONE, 3);
        power(test, tile, 21_600);
        var first = tile.getInventorySlots(null).getFirst();
        var seal = EnthalpyItems.SLOT_SEAL.toStack();
        test.runAfterDelay(11, () -> {
            int paid = tile.progressTicks(0);
            test.assertTrue(paid > 0 && first.insertItem(seal, Action.EXECUTE, AutomationType.MANUAL).isEmpty(),
                    "An empty bottle slot can seal a column with bulk work already paid");
            test.runAfterDelay(81, () -> {
                test.assertTrue(tile.progressTicks(0) == paid && tile.progressTicks(1) == 0 && tile.progressTicks(2) == 0
                                && tile.energy().getEnergy() == 7_200 - 90L * paid
                                && FluidStack.matches(tile.liquid().getFluid(), input.copyWithAmount(1_000))
                                && FluidStack.matches(tile.brewedLiquid().getFluid(), output.copyWithAmount(2_000)),
                        "The two open columns must finish while the seal keeps the first column's " + paid + " paid ticks. Actual progress: "
                                + tile.progressTicks(0) + "/" + tile.progressTicks(1) + "/" + tile.progressTicks(2) + ", energy: "
                                + tile.energy().getEnergy() + ", fluid: " + tile.liquid().getFluidAmount() + "/" + tile.brewedLiquid().getFluidAmount());
                test.assertTrue(ItemStack.matches(first.extractItem(1, Action.EXECUTE, AutomationType.MANUAL), seal), "Recover the original seal");
                test.runAfterDelay(82 - paid, () -> {
                    test.assertTrue(tile.progressTicks(0) == 0 && tile.energy().getEnergy() == 0 && tile.liquid().isEmpty()
                                    && tile.getInventorySlots(null).get(3).isEmpty() && FluidStack.matches(tile.brewedLiquid().getFluid(), output),
                            "Reopening must finish the saved batch with only its unpaid energy and last reagent");
                    test.succeed();
                });
            });
        });
    }

    @GameTest(template = "phase2", batch = "bulkBrewing")
    public static void bulkRecipeMatchesAllEnabledVanillaPotionTransformations(GameTestHelper test) {
        var level = test.getLevel();
        var brewing = level.potionBrewing();
        var recipe = (BulkBrewingRecipe) level.getRecipeManager()
                .byKey(ResourceLocation.fromNamespaceAndPath("mekenthalpy", "bulk_brewing/vanilla")).orElseThrow().value();
        var reagents = BuiltInRegistries.ITEM.stream().map(Item::getDefaultInstance).filter(brewing::isPotionIngredient).toList();
        var potions = level.registryAccess().registryOrThrow(Registries.POTION).holders().toList();
        int transformations = 0;
        for (var potion : potions) {
            var input = potion.equals(Potions.WATER) ? new FluidStack(Fluids.WATER, 1_000)
                    : PotionFluid.dose(new PotionContents(potion), 1_000);
            for (var reagent : reagents) {
                var bottle = PotionContents.createItemStack(Items.POTION, potion);
                var actual = recipe.brew(new BulkBrewingRecipe.Input(input, reagent), level);
                if (brewing.hasPotionMix(bottle, reagent)) {
                    var expected = brewing.mix(reagent, bottle).getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
                    test.assertTrue(actual.getAmount() == 1_000 && PotionFluid.contents(actual).equals(expected),
                            "Bulk brewing must preserve the active potion registry result for " + bottle + " and " + reagent);
                    transformations++;
                } else {
                    test.assertTrue(actual.isEmpty(), "A reagent without a valid transformation must not yield liquid");
                }
            }
        }
        test.assertTrue(transformations >= 45
                        && recipe.brew(new BulkBrewingRecipe.Input(PotionFluid.dose(new PotionContents(Potions.HEALING), 1_000),
                            new ItemStack(Items.GUNPOWDER)), level).isEmpty(),
                "Check the full registry and exclude vanilla container-only transformations");
        LogUtils.getLogger().info("MKE_BULK_BREWING_QA: {} enabled potion transformations matched", transformations);
        test.succeed();
    }

    @GameTest(template = "phase2", batch = "bulkBrewing", timeoutTicks = 265)
    public static void realMechanicalPipesBrewAndFillFourMatchingBottles(GameTestHelper test) {
        var level = test.getLevel();
        var start = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(start);
        var sourcePos = new BlockPos(chunk.getMinBlockX() + 4, start.getY() + 279, chunk.getMinBlockZ() + 4);
        var source = FluidSource.place(level, sourcePos, Direction.EAST, new FluidStack(Fluids.WATER, 1_000));

        var base = place(test, sourcePos.east(2), Variant.BREWER);
        var finish = place(test, sourcePos.east(4), Variant.BASIC_BREWING);
        for (var brewer : List.of(base, finish)) {
            brewer.getConfig().getConfig(TransmissionType.FLUID).setEjecting(true);
            power(test, brewer, 7_200);
        }
        reagent(test, base, Items.NETHER_WART, 1);
        reagent(test, finish, Items.GOLDEN_CARROT, 1);
        var bottlerPos = sourcePos.east(6);
        level.setBlockAndUpdate(bottlerPos, FluidTransposerBlocks.Variant.ADVANCED.block().defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
        var bottler = (FluidTransposerTile) level.getBlockEntity(bottlerPos);
        var inlet = items(test, bottler, RelativeSide.LEFT);
        for (int line = 0; line < 4; line++) {
            test.assertTrue(inlet.insertItem(line, new ItemStack(Items.GLASS_BOTTLE), false).isEmpty(),
                    "The normal transposer inlet must accept glass bottles");
        }
        power(test, bottler, 1_600);
        for (int i : List.of(1, 3, 5)) {
            level.setBlockAndUpdate(sourcePos.east(i), MekanismBlocks.BASIC_MECHANICAL_PIPE.get().defaultBlockState());
        }
        test.succeedWhen(() -> {
            var outlet = items(test, bottler, RelativeSide.FRONT);
            var expected = PotionContents.createItemStack(Items.POTION, Potions.NIGHT_VISION);
            for (int i = 0; i < 4; i++) {
                test.assertTrue(ItemStack.matches(outlet.getStackInSlot(i), expected) && inlet.getStackInSlot(i).isEmpty()
                                && bottler.inputTank(i).isEmpty(),
                        "Each actual 250 mB dose must become one matching night vision bottle");
            }
            test.assertTrue(outlet.getStackInSlot(4).isEmpty() && source.isEmpty()
                            && base.liquid().isEmpty() && finish.liquid().isEmpty()
                            && base.brewedLiquid().isEmpty() && finish.brewedLiquid().isEmpty()
                            && base.energy().getEnergy() == 0 && finish.energy().getEnergy() == 0
                            && bottler.energy().getEnergy() == 0
                            && base.getInventorySlots(null).get(3).isEmpty() && finish.getInventorySlots(null).get(3).isEmpty(),
                    "One bucket, two individual reagents and exactly 16,000 J must settle into four bottles");
            for (int i : List.of(1, 3, 5)) {
                var pipe = (TileEntityMechanicalPipe) level.getBlockEntity(sourcePos.east(i));
                test.assertTrue(pipe.getTransmitter().getBufferWithFallback().isEmpty(),
                        "Every physical pipe network must have an empty buffer after bottling");
            }
        });
    }

    @GameTest(template = "phase2", batch = "bulkBrewing", timeoutTicks = 150)
    public static void threePaidLanesKeepSeparateProgressAndBothTanksDuringUpgrade(GameTestHelper test) {
        var pos = test.absolutePos(new BlockPos(1, 1, 1));
        var tile = place(test, pos, Variant.BASIC_BREWING);
        addLiquid(test, tile, PotionFluid.dose(new PotionContents(Potions.NIGHT_VISION), 3_000));
        reagent(test, tile, Items.REDSTONE, 3);
        var output = PotionFluid.dose(new PotionContents(Potions.LONG_NIGHT_VISION), 24_000);
        tile.brewedLiquid().setStack(output);
        power(test, tile, 2_700);
        test.runAfterDelay(15, () -> {
            test.assertTrue(tile.energy().getEnergy() == 2_700 && tile.progressTicks(0) == 0
                            && tile.liquid().getFluidAmount() == 3_000,
                    "A full outlet must leave all inputs, time and energy intact");
            var front = test.getLevel().getCapability(Capabilities.FluidHandler.BLOCK, pos, Direction.EAST);
            test.assertTrue(front != null && FluidStack.matches(front.drain(3_000, FluidAction.EXECUTE), output.copyWithAmount(3_000)),
                    "Exactly three bucket spaces must open through the native front outlet");
        });
        test.runAfterDelay(33, () -> {
            var glass = new ItemStack(Items.GLASS_BOTTLE, 4);
            var bottled = PotionContents.createItemStack(Items.POTION, Potions.LONG_NIGHT_VISION);
            var slots = tile.getInventorySlots(null);
            slots.get(slots.size() - 2).setStack(glass);
            slots.getLast().setStack(bottled);
            Consumer<SolidProcessorTile> verify = loaded -> test.assertTrue(loaded.progressTicks(0) == 10
                            && loaded.progressTicks(1) == 10 && loaded.progressTicks(2) == 10 && loaded.energy().getEnergy() == 0
                            && FluidStack.matches(loaded.liquid().getFluid(),
                                PotionFluid.dose(new PotionContents(Potions.NIGHT_VISION), 3_000))
                            && FluidStack.matches(loaded.brewedLiquid().getFluid(), output.copyWithAmount(21_000))
                            && ItemStack.matches(loaded.getInventorySlots(null).get(3).getStack(), new ItemStack(Items.REDSTONE, 3))
                            && ItemStack.matches(loaded.getInventorySlots(null).reversed().get(1).getStack(), glass)
                            && ItemStack.matches(loaded.getInventorySlots(null).getLast().getStack(), bottled),
                    "Paid batches, fluid and queued bottles must survive each factory upgrade and region reload");
            verify.accept(tile);
            var restored = SolidProcessorIntegrationTest.readRegion(test, SolidProcessorIntegrationTest.upgradeAll(test, tile,
                    List.of(Variant.ADVANCED_BREWING, Variant.ELITE_BREWING, Variant.ULTIMATE_BREWING), verify));
            verify.accept(restored);
            test.getLevel().setBlockEntity(restored);
            power(test, restored, 18_900);
            test.runAfterDelay(83, () -> {
                test.assertTrue(FluidStack.matches(restored.brewedLiquid().getFluid(), output) && restored.liquid().isEmpty()
                                && restored.getInventorySlots(null).get(3).isEmpty() && restored.energy().getEnergy() == 0
                                && restored.progressTicks(0) == 0 && restored.progressTicks(1) == 0 && restored.progressTicks(2) == 0,
                        "Resume all original batches with the remaining 70 ticks and exactly three bucket outputs");
                test.succeed();
            });
        });
    }

    @GameTest(template = "phase2", batch = "bulkBrewing", timeoutTicks = 90)
    public static void aDatapackCanSetTheExactReagentDoseVolumeAndFee(GameTestHelper test) {
        var tile = place(test, test.absolutePos(new BlockPos(1, 1, 1)), Variant.BREWER);
        addLiquid(test, tile, new FluidStack(Fluids.WATER, 500));
        reagent(test, tile, Items.PAPER, 1);
        power(test, tile, 800);
        test.runAfterDelay(12, () -> {
            test.assertTrue(tile.energy().getEnergy() == 800 && tile.liquid().getFluidAmount() == 500 && tile.progressTicks(0) == 0,
                    "One paper must not start the two-paper data-pack route");
            reagent(test, tile, Items.PAPER, 1);
        });
        test.succeedWhen(() -> test.assertTrue(tile.liquid().isEmpty() && tile.energy().getEnergy() == 0
                        && tile.getInventorySlots(null).get(3).isEmpty()
                        && FluidStack.matches(tile.brewedLiquid().getFluid(), PotionFluid.dose(new PotionContents(Potions.LUCK), 500)),
                "The explicit data-pack recipe must turn both papers and 800 J into exactly 500 mB of matching potion"));
    }

    private static SolidProcessorTile place(GameTestHelper test, BlockPos pos, Variant variant) {
        test.getLevel().setBlockAndUpdate(pos, variant.block().defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
        return (SolidProcessorTile) test.getLevel().getBlockEntity(pos);
    }

    private static IItemHandler items(GameTestHelper test, TileEntityMekanism tile, RelativeSide side) {
        var port = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, tile.getBlockPos(), side.getDirection(tile.getDirection()));
        test.assertTrue(port != null, "Expected native item capability " + side);
        return port;
    }

    private static void reagent(GameTestHelper test, SolidProcessorTile tile, Item item, int count) {
        test.assertTrue(items(test, tile, RelativeSide.RIGHT).insertItem(0, new ItemStack(item, count), false).isEmpty(),
                "The right-side reagent port must accept " + item);
    }

    private static void addLiquid(GameTestHelper test, SolidProcessorTile tile, FluidStack stack) {
        var port = test.getLevel().getCapability(Capabilities.FluidHandler.BLOCK, tile.getBlockPos(), Direction.WEST);
        test.assertTrue(port != null && port.fill(stack, FluidAction.EXECUTE) == stack.getAmount(),
                "The rear native inlet must accept the full batch");
    }

    private static void power(GameTestHelper test, TileEntityMekanism tile, long joules) {
        var port = test.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, tile.getBlockPos(), Direction.UP);
        int fe = EnergyUnit.FORGE_ENERGY.convertToAsInt(joules);
        test.assertTrue(port != null && port.receiveEnergy(fe, false) == fe, "Supply exact energy from the native top port");
    }
}
