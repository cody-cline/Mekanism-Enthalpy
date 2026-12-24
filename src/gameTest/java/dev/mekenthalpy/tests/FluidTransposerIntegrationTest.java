package dev.mekenthalpy.tests;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.mekenthalpy.fluid.EnthalpyFluids;
import dev.mekenthalpy.fluid.ExperienceFluid;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.FluidTransposerBlocks;
import dev.mekenthalpy.machine.FluidTransposerBlocks.Variant;
import dev.mekenthalpy.machine.FluidTransposerTile;
import dev.mekenthalpy.machine.OrganicInfuserBlocks;
import dev.mekenthalpy.recipe.ContainerTransposingRecipes;
import dev.mekenthalpy.recipe.FluidTransposingRecipe;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import dev.mekenthalpy.upgrade.MachineUpgrades.InstallResult;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.RelativeSide;
import mekanism.api.Upgrade;
import mekanism.api.inventory.IInventorySlot;
import mekanism.api.security.SecurityMode;
import mekanism.common.lib.transmitter.ConnectionType;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tile.TileEntityFluidTank;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.transmitter.TileEntityMechanicalPipe;
import mekanism.common.util.UnitDisplayUtils.EnergyUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class FluidTransposerIntegrationTest {
    private static final BlockPos MACHINE = new BlockPos(0, 1, 0);

    @GameTest(template = "phase2", timeoutTicks = 180)
    public static void nativePipeFeedsBucketsWithoutCrossingFactoryTanks(GameTestHelper test) {
        test.setBlock(MACHINE, Variant.BASIC.block());
        FluidTransposerTile tile = test.getBlockEntity(MACHINE);
        installMetering(test, tile);
        putFactoryInput(test, tile, 0, new ItemStack(Items.BUCKET, 16));
        putFactoryInput(test, tile, 1, new ItemStack(Items.BUCKET));
        lineSlot(tile, 1, 1).setStack(new ItemStack(Items.STONE, 64));
        var rear = RelativeSide.BACK.getDirection(tile.getDirection());
        var pipePos = tile.getBlockPos().relative(rear);
        var sourcePos = pipePos.relative(rear);
        var level = test.getLevel();
        level.setBlockAndUpdate(sourcePos, MekanismBlocks.BASIC_FLUID_TANK.get().defaultBlockState());
        level.setBlockAndUpdate(pipePos, MekanismBlocks.BASIC_MECHANICAL_PIPE.get().defaultBlockState());
        var pipe = (TileEntityMechanicalPipe) level.getBlockEntity(pipePos);
        var source = (TileEntityFluidTank) level.getBlockEntity(sourcePos);
        pipe.getTransmitter().setConnectionTypeRaw(rear, ConnectionType.PULL);
        source.fluidTank.setStack(new FluidStack(Fluids.WATER, 2_000));
        power(test, tile, 2_000);
        test.runAfterDelay(90, () -> {
            test.assertTrue(source.fluidTank.isEmpty() && pipe.getTransmitter().getBufferWithFallback().isEmpty()
                            && tile.inputTank(0).isEmpty() && isFluid(tile.inputTank(1).getFluid(), Fluids.WATER, 1_000)
                            && tile.inputTank(2).isEmpty() && tile.energy().getEnergy() == 1_000
                            && lineSlot(tile, 0, 1).getStack().is(Items.WATER_BUCKET) && lineSlot(tile, 0, 0).getCount() == 15
                            && tile.progressTicks(1) == 0 && !tile.metered(0) && !tile.metered(1),
                    "The pipe must deliver two complete doses, and only the unblocked line may pay for one bucket");
            lineSlot(tile, 1, 1).setStack(ItemStack.EMPTY);
            test.runAfterDelay(45, () -> {
                test.assertTrue(lineSlot(tile, 1, 1).getStack().is(Items.WATER_BUCKET)
                                && tile.inputTank(1).isEmpty() && lineSlot(tile, 1, 0).isEmpty() && tile.energy().getEnergy() == 0,
                        "The unblocked line must take exactly its own full dose without consuming another empty bucket");
                test.succeed();
            });
        });
    }

    @GameTest(template = "phase2", timeoutTicks = 125)
    public static void industrialContainerBatchKeepsPaidWorkThroughTierChangeAndDiskLoad(GameTestHelper test) {
        var tile = place(test, MACHINE);
        var registry = test.getLevel().registryAccess();
        var recipes = ContainerTransposingRecipes.available(test.getLevel().getRecipeManager());
        var generated = recipes.stream().filter(holder -> holder.id().getPath().contains("/container/")).toList();
        test.assertTrue(generated.stream().map(holder -> holder.id()).distinct().count() == generated.size()
                        && generated.stream().noneMatch(holder -> holder.value()
                                .acceptsInputFluid(new FluidStack(ExperienceFluid.SOURCE.get(), 1_000))),
                "Generated IDs must be unique and a fluid without a supported container must not acquire a default route");
        putInput(test, tile, new ItemStack(Items.BUCKET));
        var dose = new FluidStack(EnthalpyFluids.HONEY.get(), 1_000);
        var inlet = port(test, tile, RelativeSide.BACK);
        test.assertTrue(inlet.fill(dose.copyWithAmount(999), FluidAction.EXECUTE) == 999, "Accept a partial honey dose");
        power(test, tile, 1_000);
        test.runAfterDelay(6, () -> {
            test.assertTrue(tile.energy().getEnergy() == 1_000 && tile.progressTicks() == 0
                            && inlet.fill(dose.copyWithAmount(1), FluidAction.EXECUTE) == 1,
                    "A container cannot pay for or consume a partial full-bucket dose");
            test.runAfterDelay(8, () -> {
                int paid = tile.progressTicks();
                test.assertTrue(paid > 0 && paid < 40 && tile.energy().getEnergy() == 1_000 - 25L * paid
                                && tile.inputTank().getFluidAmount() == 1_000,
                        "The container and liquid must remain unconsumed until the work is complete");
                var player = nearbyPlayer(test, tile);
                try {
                    var factory = upgrade(test, player, tile, Variant.BASIC, MekanismItems.BASIC_TIER_INSTALLER.get());
                    var restored = loadRegion(test, factory);
                    test.assertTrue(restored.progressTicks(0) == paid && restored.energy().getEnergy() == 1_000 - 25L * paid
                                    && FluidStack.matches(restored.inputTank(0).getFluid(), dose)
                                    && restored.saveWithoutMetadata(registry).getList("mekenthalpy_fluid_transposing_lines", Tag.TAG_COMPOUND)
                                            .getCompound(0).getString("recipe").endsWith("/bucket/mekenthalpy/honey"),
                            "Paid work and its registry-based ID must survive a real installer and region read");
                    test.getLevel().setBlockEntity(restored);
                    test.runAfterDelay(45, () -> {
                        takeOutput(test, restored, EnthalpyFluids.HONEY.getBucket().asStack());
                        test.assertTrue(restored.energy().getEnergy() == 0 && restored.inputTank(0).isEmpty()
                                        && lineSlot(restored, 0, 0).isEmpty() && restored.outputTank(0).isEmpty(),
                                "The restored batch must settle once with only the unpaid power");
                        test.succeed();
                    });
                } finally {
                    test.getLevel().getServer().getPlayerList().remove(player);
                }
            });
        });
    }

    @GameTest(template = "phase2")
    public static void explicitTransposingRecipesOverrideOnlyMatchingContainerDefaults(GameTestHelper test) {
        var water = new FluidStack(Fluids.WATER, 1_000);
        var lava = new FluidStack(Fluids.LAVA, 1_000);
        var ops = test.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE);
        var custom = FluidTransposingRecipe.CODEC.codec().parse(ops, JsonParser.parseString("""
                {"input":{"item":"minecraft:bucket","count":1},"fluid_input":{"fluid":"minecraft:water","amount":2000},
                 "result":{"id":"minecraft:water_bucket"},"ticks":80,"energy_per_tick":30}
                """)).getOrThrow();
        var manager = new RecipeManager(test.getLevel().registryAccess());
        var id = ResourceLocation.fromNamespaceAndPath("mekenthalpytest", "custom_bucket");
        manager.replaceRecipes(List.of(new RecipeHolder<>(id, custom)));
        var recipes = ContainerTransposingRecipes.available(manager);
        var waterBucket = recipes.stream().filter(holder -> holder.value().acceptsInputFluid(water)
                && holder.value().input().test(new ItemStack(Items.BUCKET))).toList();
        test.assertTrue(waterBucket.size() == 1 && waterBucket.getFirst().id().equals(id)
                        && !waterBucket.getFirst().value().fluidInput().orElseThrow().test(water)
                        && recipes.stream().anyMatch(holder -> holder.value().acceptsInputFluid(lava)
                                && holder.value().input().test(new ItemStack(Items.BUCKET))),
                "A pack can replace the default dose, with other registered fluids still available");
        test.succeed();
    }

    @GameTest(template = "phase2", timeoutTicks = 150)
    public static void sealedTransposerLinesKeepTheirStoredLiquidAndReceiveNoNewFeed(GameTestHelper test) {
        test.setBlock(MACHINE, Variant.BASIC.block());
        FluidTransposerTile tile = test.getBlockEntity(MACHINE);
        var seal = EnthalpyItems.SLOT_SEAL.toStack();
        var first = lineSlot(tile, 0, 0);
        test.assertTrue(first.insertItem(seal, Action.EXECUTE, AutomationType.MANUAL).isEmpty()
                        && lineSlot(tile, 2, 0).insertItem(seal, Action.EXECUTE, AutomationType.MANUAL).isEmpty(),
                "Seal the two unused input columns");
        tile.inputTank(0).setStack(new FluidStack(Fluids.WATER, 333));
        putFactoryInput(test, tile, 1, new ItemStack(Items.DIRT, 4));
        var rear = port(test, tile, RelativeSide.BACK);
        var supply = new FluidStack(Fluids.WATER, 1_000);
        test.assertTrue(rear.fill(supply, FluidAction.SIMULATE) == 1_000 && tile.inputTank(1).isEmpty()
                        && rear.fill(supply, FluidAction.EXECUTE) == 1_000 && tile.inputTank(1).getFluidAmount() == 1_000
                        && tile.inputTank(0).getFluidAmount() == 333 && tile.inputTank(2).isEmpty(),
                "Simulation and actual filling must route one dose to the open column without moving existing liquid");
        power(test, tile, 4_800);
        test.runAfterDelay(65, () -> {
            var mud = new ItemStack(Items.MUD, 4);
            test.assertTrue(ItemStack.matches(lineSlot(tile, 1, 1).getStack(), mud) && tile.energy().getEnergy() == 2_400
                            && tile.inputTank(0).getFluidAmount() == 333 && tile.progressTicks(0) == 0,
                    "Only the unsealed column must pay and process the first batch");
            test.assertTrue(ItemStack.matches(first.extractItem(1, Action.EXECUTE, AutomationType.MANUAL), seal), "Recover the first seal");
            putFactoryInput(test, tile, 0, new ItemStack(Items.DIRT, 4));
            test.assertTrue(rear.fill(new FluidStack(Fluids.WATER, 667), FluidAction.EXECUTE) == 667
                            && tile.inputTank(0).getFluidAmount() == 1_000,
                    "The reopened column must top up the retained liquid to one complete dose");
            test.runAfterDelay(65, () -> {
                test.assertTrue(ItemStack.matches(lineSlot(tile, 0, 1).getStack(), mud) && tile.energy().getEnergy() == 0
                                && tile.inputTank(0).isEmpty() && tile.inputTank(2).isEmpty(),
                        "The reopened column must settle one separate batch");
                test.succeed();
            });
        });
    }

    @GameTest(template = "phase2", timeoutTicks = 320)
    public static void mudRoundTripConsumesNetWaterWithOrWithoutMetering(GameTestHelper test) {
        assertRecipes(test);
        var plain = place(test, MACHINE);
        var metered = place(test, new BlockPos(1, 1, 0));
        var otherPos = new BlockPos(0, 1, 1);
        test.setBlock(otherPos, OrganicInfuserBlocks.BLOCK.get());
        var probe = new ItemStack(EnthalpyItems.METERED_INFUSION_AUGMENT.get());
        test.assertTrue(MachineUpgrades.installAugment(test.getBlockEntity(otherPos), 0, probe) == InstallResult.WRONG_MACHINE
                        && probe.getCount() == 1,
                "The specialist must not consume an item when fitted to another machine type");
        test.assertTrue(MachineUpgrades.installAugment(metered, 0, probe) == InstallResult.COMPONENT_REQUIRED,
                "Metering must require its integral component");
        installMetering(test, metered);
        for (var tile : List.of(plain, metered)) {
            putInput(test, tile, new ItemStack(Items.DIRT, 4));
            fillWater(test, tile, 800);
            power(test, tile, 4_800);
        }

        test.runAfterDelay(10, () -> {
            test.assertTrue(plain.progressTicks() == 0 && plain.fluidAmount() == 1_000 && plain.energy().getEnergy() == 4_800,
                    "Ordinary infusion must wait for the full nominal 1,000 mB");
            test.assertTrue(metered.progressTicks() > 0 && metered.fluidAmount() == 800 && metered.metered(),
                    "Metering must start and preview the 800 mB cost");
            fillWater(test, plain, 200);
            test.runAfterDelay(64, () -> {
                for (var tile : List.of(plain, metered)) {
                    test.assertTrue(tile.inputTank().isEmpty() && tile.outputTank().isEmpty() && tile.energy().getEnergy() == 2_400,
                            "Each infusion must spend its own water and the full energy budget");
                    ItemStack mud = takeOutput(test, tile, new ItemStack(Items.MUD, 4));
                    putInput(test, tile, mud);
                }
                test.runAfterDelay(64, () -> {
                    for (var tile : List.of(plain, metered)) {
                        takeOutput(test, tile, new ItemStack(Items.DIRT, 4));
                        var output = port(test, tile, RelativeSide.RIGHT);
                        var recovered = output.drain(1_000, FluidAction.EXECUTE);
                        int originalWater = tile == metered ? 800 : 1_000;
                        test.assertTrue(recovered.getFluid() == Fluids.WATER && recovered.getAmount() == 500
                                        && originalWater - recovered.getAmount() == (tile == metered ? 300 : 500)
                                        && tile.outputTank().isEmpty() && tile.energy().getEnergy() == 0 && !tile.metered(),
                                "Extraction must restore the soil, pay power and return less water than infusion consumed");
                    }
                    test.succeed();
                });
            });
        });
    }

    @GameTest(template = "phase2", timeoutTicks = 300)
    public static void factoriesInfuseAndExtractConcurrentlyInIsolatedLines(GameTestHelper test) {
        var variants = List.of(Variant.BASIC, Variant.ADVANCED, Variant.ELITE, Variant.ULTIMATE);
        var machines = new ArrayList<FluidTransposerTile>();
        for (int tier = 0; tier < variants.size(); tier++) {
            var pos = new BlockPos(tier % 2, 1, tier / 2);
            var variant = variants.get(tier);
            test.setBlock(pos, variant.block());
            FluidTransposerTile factory = test.getBlockEntity(pos);
            test.assertTrue(factory.lineCount() == 3 + 2 * tier, "Unexpected line count for " + variant);
            installMetering(test, factory);
            int infusing = 0;
            for (int i = 0; i < factory.lineCount(); i++) {
                putFactoryInput(test, factory, i, feedFor(i));
                if (i % 3 == 0) {
                    infusing++;
                    factory.outputTank(i).setStack(new FluidStack(Fluids.LAVA, 125 + i));
                } else {
                    factory.inputTank(i).setStack(new FluidStack(Fluids.WATER, 175 + i));
                }
            }
            fillWater(test, factory, infusing * 800);
            for (int i = 0; i < factory.lineCount(); i++) {
                test.assertTrue(factory.inputTank(i).getFluidAmount() == (i % 3 == 0 ? 800 : 175 + i),
                        "Rear liquid intake must target infusion recipes without adding water to extraction lanes");
            }
            test.assertTrue(port(test, factory, RelativeSide.BACK).getTanks() == factory.lineCount()
                            && port(test, factory, RelativeSide.RIGHT).getTanks() == factory.lineCount(),
                    "Separate automation ports must expose one input and one output tank per line");
            power(test, factory, 2_400L * factory.lineCount());
            machines.add(factory);
        }

        var basic = machines.getFirst();
        basic.outputTank(1).setStack(new FluidStack(Fluids.WATER, 7_001));
        test.runAfterDelay(10, () -> {
            for (var tile : machines) {
                for (int i = 0; i < tile.lineCount(); i++) {
                    boolean infusion = i % 3 == 0;
                    test.assertTrue(tile.mode(i) == (infusion ? FluidTransposerTile.INFUSION : FluidTransposerTile.EXTRACTION)
                                    && tile.metered(i) == infusion
                                    && (tile == basic && i == 1 ? tile.progressTicks(i) == 0 : tile.progressTicks(i) > 0),
                            "Infusion and extraction must advance together with independent mode and metering");
                }
            }
            test.runAfterDelay(78, () -> {
                for (var tile : machines) {
                    for (int i = 0; i < tile.lineCount(); i++) {
                        if (tile == basic && i == 1) {
                            test.assertTrue(ItemStack.matches(lineSlot(tile, i, 0).getStack(), feedFor(i))
                                            && lineSlot(tile, i, 1).isEmpty() && tile.inputTank(i).getFluidAmount() == 176
                                            && tile.outputTank(i).getFluidAmount() == 7_001 && tile.progressTicks(i) == 0,
                                    "The full extraction lane must preserve its item, both tanks and energy allowance");
                        } else {
                            assertMixedProduct(test, tile, i);
                        }
                    }
                    test.assertTrue(tile.energy().getEnergy() == (tile == basic ? 2_400 : 0),
                            "Only completed independent batches should spend their energy");
                }
                basic.outputTank(1).setStack(FluidStack.EMPTY);
                test.runAfterDelay(85, () -> {
                    assertMixedProduct(test, basic, 1);
                    test.assertTrue(basic.energy().getEnergy() == 0 && lineSlot(basic, 0, 1).getCount() == 4
                                    && lineSlot(basic, 2, 1).getCount() == 4,
                            "Clearing a blocked lane must not replay alternate lines");
                    test.succeed();
                });
            });
        });
    }

    @GameTest(template = "phase2", timeoutTicks = 310)
    public static void nativeInstallersMigrateMixedBatchesAndResumeAfterDiskLoad(GameTestHelper test) {
        var single = place(test, MACHINE);
        installMetering(test, single);
        single.getComponent().addUpgrades(Upgrade.MUFFLING, 1);
        var tablet = new ItemStack(MekanismItems.ENERGY_TABLET.get());
        single.getInventorySlots(null).get(2).setStack(tablet.copy());
        single.getConfig().getConfig(TransmissionType.FLUID).setDataType(DataType.OUTPUT, RelativeSide.TOP);
        putInput(test, single, feedFor(0));
        fillWater(test, single, 800);
        single.outputTank().setStack(new FluidStack(Fluids.LAVA, 250));
        lineSlot(single, 0, 1).setStack(new ItemStack(Items.MUD));
        single.energy().setEnergy(9_600);
        ServerPlayer player = nearbyPlayer(test, single);
        single.setOwnerUUID(player.getUUID());
        single.getSecurity().setMode(SecurityMode.PRIVATE);
        test.runAfterDelay(11, () -> {
            var original = capture(single, 0);
            var oldFormat = single.saveWithoutMetadata(test.getLevel().registryAccess());
            test.assertTrue(original.progress() > 0 && oldFormat.contains("mekenthalpy_fluid_transposing_work", Tag.TAG_COMPOUND)
                            && !oldFormat.contains("mekenthalpy_fluid_transposing_lines"),
                    "The single machine must retain the original alpha.7 work format");
            long stored = single.energy().getEnergy();
            var basic = upgrade(test, player, single, Variant.BASIC, MekanismItems.BASIC_TIER_INSTALLER.get());
            assertInherited(test, basic, player, List.of(original), tablet, stored);

            putFactoryInput(test, basic, 1, feedFor(1));
            basic.outputTank(1).setStack(new FluidStack(Fluids.WATER, 125));
            putFactoryInput(test, basic, 2, feedFor(2));
            basic.inputTank(2).setStack(new FluidStack(Fluids.WATER, 91));
            basic.outputTank(2).setStack(new FluidStack(Fluids.WATER, 300));
            test.runAfterDelay(13, () -> {
                try {
                    var before = List.of(capture(basic, 0), capture(basic, 1), capture(basic, 2));
                    test.assertTrue(before.get(0).progress() > before.get(1).progress() && before.get(1).progress() > 0
                                    && before.get(2).progress() == before.get(1).progress(),
                            "The older infusion must have different paid work from the extracts");
                    long power = basic.energy().getEnergy();
                    var advanced = upgrade(test, player, basic, Variant.ADVANCED, MekanismItems.ADVANCED_TIER_INSTALLER.get());
                    assertInherited(test, advanced, player, before, tablet, power);
                    var elite = upgrade(test, player, advanced, Variant.ELITE, MekanismItems.ELITE_TIER_INSTALLER.get());
                    assertInherited(test, elite, player, before, tablet, power);
                    var ultimate = upgrade(test, player, elite, Variant.ULTIMATE, MekanismItems.ULTIMATE_TIER_INSTALLER.get());
                    assertInherited(test, ultimate, player, before, tablet, power);
                    var restored = loadRegion(test, ultimate);
                    assertInherited(test, restored, player, before, tablet, power);
                    test.getLevel().setBlockEntity(restored);
                    long unpaid = 40L * (60 - before.get(0).progress()) + 30L * (80 - before.get(1).progress())
                            + 40L * (60 - before.get(2).progress());
                    test.runAfterDelay(86, () -> {
                        test.assertTrue(ItemStack.matches(lineSlot(restored, 0, 1).getStack(), new ItemStack(Items.MUD, 5))
                                        && restored.inputTank(0).isEmpty() && isFluid(restored.outputTank(0).getFluid(), Fluids.LAVA, 250)
                                        && ItemStack.matches(lineSlot(restored, 1, 1).getStack(), new ItemStack(Items.SPONGE))
                                        && isFluid(restored.outputTank(1).getFluid(), Fluids.WATER, 1_125)
                                        && ItemStack.matches(lineSlot(restored, 2, 1).getStack(), new ItemStack(Items.DIRT, 4))
                                        && isFluid(restored.inputTank(2).getFluid(), Fluids.WATER, 91)
                                        && isFluid(restored.outputTank(2).getFluid(), Fluids.WATER, 800)
                                        && restored.energy().getEnergy() == power - unpaid,
                                "Restored mixed batches must finish only once, with their own fluids and unpaid energy");
                        test.succeed();
                    });
                } finally {
                    test.getLevel().getServer().getPlayerList().remove(player);
                }
            });
        });
    }

    @GameTest(template = "phase2", timeoutTicks = 220)
    public static void spongeExtractionWaitsForBothOutputsThenCommitsOnce(GameTestHelper test) {
        var tile = place(test, MACHINE);
        putInput(test, tile, new ItemStack(Items.WET_SPONGE));
        tile.outputTank().setStack(new FluidStack(Fluids.WATER, 7_001));
        power(test, tile, 2_400);
        test.runAfterDelay(9, () -> {
            assertBlocked(test, tile, 7_001);
            tile.outputTank().setStack(new FluidStack(Fluids.WATER, 7_000));
            tile.getInventorySlots(null).get(1).setStack(new ItemStack(Items.STONE, 64));
            test.runAfterDelay(9, () -> {
                assertBlocked(test, tile, 7_000);
                tile.getInventorySlots(null).get(1).setStack(ItemStack.EMPTY);
                test.runAfterDelay(86, () -> {
                    takeOutput(test, tile, new ItemStack(Items.SPONGE));
                    test.assertTrue(tile.getInventorySlots(null).getFirst().isEmpty() && tile.inputTank().isEmpty()
                                    && tile.outputTank().getFluidAmount() == 8_000 && tile.energy().getEnergy() == 0,
                            "Both extraction outputs must commit together after clearing both blocks");
                    test.succeed();
                });
            });
        });
    }

    @GameTest(template = "phase2", timeoutTicks = 240)
    public static void loadedWorkPausesWhenRemovingMeteringMakesWaterInsufficient(GameTestHelper test) {
        var tile = place(test, MACHINE);
        installMetering(test, tile);
        putInput(test, tile, new ItemStack(Items.DIRT, 4));
        fillWater(test, tile, 800);
        tile.outputTank().setStack(new FluidStack(Fluids.WATER, 375));
        power(test, tile, 2_400);
        test.runAfterDelay(11, () -> {
            int paid = tile.progressTicks();
            long stored = tile.energy().getEnergy();
            test.assertTrue(paid > 0 && stored == 2_400 - 40L * paid, "Must have a partially paid infusion");
            var restored = loadRegion(test, tile);
            test.assertTrue(restored.progressTicks() == paid && restored.energy().getEnergy() == stored
                            && restored.inputTank().getFluidAmount() == 800 && restored.outputTank().getFluidAmount() == 375
                            && ItemStack.matches(restored.getInventorySlots(null).getFirst().getStack(), new ItemStack(Items.DIRT, 4))
                            && MachineUpgrades.stats(restored).fluidInput(1_000, 600) == 800,
                    "Disk readback must preserve both fluids, item, paid progress, energy and installed metering");
            test.getLevel().setBlockEntity(restored);
            test.assertTrue(MachineUpgrades.removeAugment(restored, 0).is(EnthalpyItems.METERED_INFUSION_AUGMENT.get())
                            && MachineUpgrades.removeAugment(restored, 0).isEmpty(),
                    "Removing the specialist must return exactly one original item");
            test.runAfterDelay(8, () -> {
                test.assertTrue(restored.progressTicks() == paid && restored.energy().getEnergy() == stored
                                && restored.inputTank().getFluidAmount() == 800 && restored.fluidAmount() == 1_000,
                        "Changing fluid costs during work must keep paid progress while waiting for water");
                fillWater(test, restored, 200);
                test.runAfterDelay(65, () -> {
                    takeOutput(test, restored, new ItemStack(Items.MUD, 4));
                    test.assertTrue(restored.inputTank().isEmpty() && restored.outputTank().getFluidAmount() == 375
                                    && restored.energy().getEnergy() == 0,
                            "Resumed infusion must spend only unpaid energy and must not change the extraction tank");
                    test.succeed();
                });
            });
        });
    }

    @GameTest(template = "phase2", batch = "meteredInfusionReload", timeoutTicks = 250)
    public static void recipeFloorKeepsAnAggressivelyTunedCycleLossy(GameTestHelper test) throws IOException {
        var tile = place(test, MACHINE);
        installMetering(test, tile);
        var server = test.getLevel().getServer();
        var original = List.copyOf(server.getPackRepository().getSelectedIds());
        var pack = server.getWorldPath(LevelResource.DATAPACK_DIR).resolve("mke-metered-infusion-test");
        var rule = pack.resolve("data/mekenthalpy/mekenthalpy/augments/metered_infusion_augment.json");
        Files.createDirectories(rule.getParent());
        Files.writeString(pack.resolve("pack.mcmeta"), "{\"pack\":{\"pack_format\":48,\"description\":\"Metering floor test\"}}");
        Files.writeString(rule, """
                {"machine_types":["mekenthalpy:fluid_transposer"],"required_component":"mekenthalpy:hardened_integral_component",
                 "max_per_machine":1,"specialization":"metered_infusion","fluid_usage_multiplier":0.1}
                """);
        server.getPackRepository().reload();
        var selected = new ArrayList<>(original);
        selected.add("file/mke-metered-infusion-test");
        server.reloadResources(selected).join();
        test.assertTrue(MachineUpgrades.stats(tile).fluidInput(1_000, 600) == 600, "Reloaded multiplier must honor the recipe floor");
        putInput(test, tile, new ItemStack(Items.DIRT, 4));
        fillWater(test, tile, 600);
        power(test, tile, 4_800);
        test.runAfterDelay(65, () -> {
            putInput(test, tile, takeOutput(test, tile, new ItemStack(Items.MUD, 4)));
            test.runAfterDelay(65, () -> {
                try {
                    takeOutput(test, tile, new ItemStack(Items.DIRT, 4));
                    test.assertTrue(tile.inputTank().isEmpty() && tile.outputTank().getFluidAmount() == 500
                                    && tile.energy().getEnergy() == 0,
                            "Even the stronger multiplier must spend 600 mB and recover only 500 mB over a full cycle");
                } finally {
                    server.reloadResources(original).join();
                }
                test.succeed();
            });
        });
    }

    private static void assertRecipes(GameTestHelper test) {
        for (String id : List.of("fluid_transposer", "metered_infusion_augment", "fluid_transposing/infuse_mud",
                "fluid_transposing/extract_mud", "fluid_transposing/extract_sponge")) {
            test.assertTrue(test.getLevel().getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath("mekenthalpy", id)).isPresent(),
                    "Missing recipe " + id);
        }
        var ops = test.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE);
        var inconsistent = JsonParser.parseString("""
                {"input":{"item":"minecraft:dirt","count":1},"fluid_input":{"tag":"minecraft:water","amount":100},
                 "fluid_output":{"id":"minecraft:water","amount":100},"result":{"id":"minecraft:mud","count":1},
                 "ticks":60,"energy_per_tick":40}
                """);
        test.assertTrue(FluidTransposingRecipe.CODEC.codec().parse(ops, inconsistent).error().isPresent(),
                "A transposing recipe must select exactly one fluid direction");
    }

    private static ItemStack feedFor(int line) {
        return switch (line % 3) {
            case 0 -> new ItemStack(Items.DIRT, 4);
            case 1 -> new ItemStack(Items.WET_SPONGE);
            default -> new ItemStack(Items.MUD, 4);
        };
    }

    private static boolean isFluid(FluidStack stack, net.minecraft.world.level.material.Fluid fluid, int amount) {
        return stack.getFluid() == fluid && stack.getAmount() == amount;
    }

    private static IInventorySlot lineSlot(FluidTransposerTile tile, int line, int port) {
        return tile.getInventorySlots(null).get(2 * line + port + (line == 0 ? 0 : 1));
    }

    private static void putFactoryInput(GameTestHelper test, FluidTransposerTile tile, int line, ItemStack item) {
        var handler = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, tile.getBlockPos(),
                RelativeSide.LEFT.getDirection(tile.getDirection()));
        test.assertTrue(handler != null && handler.getSlots() == tile.lineCount() && handler.insertItem(line, item, false).isEmpty(),
                "Native item automation must address individual factory input lines");
    }

    private static void assertMixedProduct(GameTestHelper test, FluidTransposerTile tile, int line) {
        var product = switch (line % 3) {
            case 0 -> new ItemStack(Items.MUD, 4);
            case 1 -> new ItemStack(Items.SPONGE);
            default -> new ItemStack(Items.DIRT, 4);
        };
        boolean infusing = line % 3 == 0;
        var output = tile.outputTank(line).getFluid();
        test.assertTrue(lineSlot(tile, line, 0).isEmpty() && tile.progressTicks(line) == 0
                        && ItemStack.matches(lineSlot(tile, line, 1).getStack(), product)
                        && (infusing
                            ? tile.inputTank(line).isEmpty() && isFluid(output, Fluids.LAVA, 125 + line)
                            : tile.inputTank(line).getFluidAmount() == 175 + line
                                && isFluid(output, Fluids.WATER, line % 3 == 1 ? 1_000 : 500)),
                "Line " + (line + 1) + " must commit its own product, input and output tanks");
    }

    @SuppressWarnings("removal")
    private static ServerPlayer nearbyPlayer(GameTestHelper test, FluidTransposerTile tile) {
        var player = test.makeMockServerPlayerInLevel();
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        var pos = tile.getBlockPos();
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2);
        return player;
    }

    static FluidTransposerTile upgrade(GameTestHelper test, ServerPlayer player, FluidTransposerTile source,
                                               Variant expected, Item installer) {
        var pos = source.getBlockPos();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(installer));
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
        test.assertTrue(installer.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction()
                        && source.isRemoved() && test.getLevel().getBlockState(pos).is(expected.block()),
                "The original Mekanism installer must replace the block with " + expected);
        return (FluidTransposerTile) test.getLevel().getBlockEntity(pos);
    }

    private static void assertInherited(GameTestHelper test, FluidTransposerTile tile, ServerPlayer owner, List<LineState> expected,
                                        ItemStack charger, long stored) {
        test.assertTrue(tile.energy().getEnergy() == stored
                        && ItemStack.matches(tile.getInventorySlots(null).get(2).getStack(), charger)
                        && tile.getComponent().getUpgrades(Upgrade.MUFFLING) == 1 && owner.getUUID().equals(tile.getOwnerUUID())
                        && tile.getSecurity().getMode() == SecurityMode.PRIVATE
                        && tile.getConfig().getConfig(TransmissionType.FLUID).getDataType(RelativeSide.TOP) == DataType.OUTPUT
                        && MachineUpgrades.component(tile).is(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.get())
                        && MachineUpgrades.augment(tile, 0).is(EnthalpyItems.METERED_INFUSION_AUGMENT.get())
                        && MachineUpgrades.stats(tile).fluidInput(1_000, 600) == 800,
                "The charger, energy, native upgrades, permissions, side configuration and active augment must survive");
        for (int i = 0; i < tile.lineCount(); i++) {
            var before = i < expected.size() ? expected.get(i) : LineState.EMPTY;
            var after = capture(tile, i);
            test.assertTrue(ItemStack.matches(before.input(), after.input()) && ItemStack.matches(before.output(), after.output())
                            && sameFluid(before.feed(), after.feed()) && sameFluid(before.recovered(), after.recovered())
                            && before.progress() == after.progress(),
                    "Line " + (i + 1) + " must preserve both fluids and paid work or be empty when newly added");
        }
    }

    private static boolean sameFluid(FluidStack expected, FluidStack actual) {
        return FluidStack.isSameFluidSameComponents(expected, actual) && expected.getAmount() == actual.getAmount();
    }

    private static LineState capture(FluidTransposerTile tile, int i) {
        return new LineState(lineSlot(tile, i, 0).getStack().copy(), lineSlot(tile, i, 1).getStack().copy(),
                tile.inputTank(i).getFluid().copy(), tile.outputTank(i).getFluid().copy(), tile.progressTicks(i));
    }

    private record LineState(ItemStack input, ItemStack output, FluidStack feed, FluidStack recovered, int progress) {
        private static final LineState EMPTY = new LineState(ItemStack.EMPTY, ItemStack.EMPTY, FluidStack.EMPTY, FluidStack.EMPTY, 0);
    }

    private static FluidTransposerTile place(GameTestHelper test, BlockPos pos) {
        test.setBlock(pos, FluidTransposerBlocks.BLOCK.get());
        return test.getBlockEntity(pos);
    }

    private static void installMetering(GameTestHelper test, FluidTransposerTile tile) {
        test.assertTrue(MachineUpgrades.installComponent(tile, new ItemStack(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.get())) == InstallResult.INSTALLED
                        && MachineUpgrades.installAugment(tile, 0, new ItemStack(EnthalpyItems.METERED_INFUSION_AUGMENT.get())) == InstallResult.INSTALLED,
                "The supported machine must accept the component and metering augment");
    }

    private static void putInput(GameTestHelper test, FluidTransposerTile tile, ItemStack stack) {
        var handler = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, tile.getBlockPos(),
                RelativeSide.LEFT.getDirection(tile.getDirection()));
        test.assertTrue(handler != null && handler.insertItem(0, stack, false).isEmpty(), "Left item input must accept a supported substrate");
    }

    private static ItemStack takeOutput(GameTestHelper test, FluidTransposerTile tile, ItemStack expected) {
        var handler = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, tile.getBlockPos(),
                RelativeSide.FRONT.getDirection(tile.getDirection()));
        test.assertTrue(handler != null, "Missing front item output");
        ItemStack stack = handler.extractItem(0, 64, false);
        test.assertTrue(ItemStack.matches(stack, expected), "Unexpected transposed item or quantity");
        return stack;
    }

    private static IFluidHandler port(GameTestHelper test, FluidTransposerTile tile, RelativeSide side) {
        var handler = test.getLevel().getCapability(Capabilities.FluidHandler.BLOCK, tile.getBlockPos(),
                side.getDirection(tile.getDirection()));
        test.assertTrue(handler != null, "Missing transposer fluid capability on " + side);
        return handler;
    }

    private static void fillWater(GameTestHelper test, FluidTransposerTile tile, int amount) {
        var input = port(test, tile, RelativeSide.BACK);
        var output = port(test, tile, RelativeSide.RIGHT);
        FluidStack water = new FluidStack(Fluids.WATER, amount);
        int before = tile.inputTank().getFluidAmount();
        test.assertTrue(input.fill(water, FluidAction.SIMULATE) == amount && tile.inputTank().getFluidAmount() == before
                        && output.fill(water, FluidAction.EXECUTE) == 0 && input.fill(water, FluidAction.EXECUTE) == amount,
                "Only the rear fluid port may accept water, with no mutation during simulation");
    }

    private static void power(GameTestHelper test, FluidTransposerTile tile, long joules) {
        var handler = test.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, tile.getBlockPos(), Direction.UP);
        int fe = EnergyUnit.FORGE_ENERGY.convertToAsInt(joules);
        test.assertTrue(handler != null && handler.receiveEnergy(fe, false) == fe && tile.energy().getEnergy() == joules,
                "Top FE port must power the machine via Mekanism's conversion");
    }

    private static void assertBlocked(GameTestHelper test, FluidTransposerTile tile, int fluid) {
        test.assertTrue(tile.progressTicks() == 0 && tile.energy().getEnergy() == 2_400
                        && tile.getInventorySlots(null).getFirst().getStack().is(Items.WET_SPONGE)
                        && tile.outputTank().getFluidAmount() == fluid,
                "Blocked extraction must not spend the wet sponge, change fluid or pay energy");
    }

    private static FluidTransposerTile loadRegion(GameTestHelper test, FluidTransposerTile tile) {
        var level = test.getLevel();
        var pos = tile.getBlockPos();
        level.getChunkSource().save(true);
        var chunk = level.getChunkSource().chunkMap.read(new ChunkPos(pos)).join().orElseThrow();
        var saved = chunk.getList("block_entities", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast)
                .filter(tag -> tag.getInt("x") == pos.getX() && tag.getInt("y") == pos.getY() && tag.getInt("z") == pos.getZ())
                .findFirst().orElseThrow();
        var restored = (FluidTransposerTile) BlockEntity.loadStatic(pos, tile.getBlockState(), saved, level.registryAccess());
        restored.setLevel(level);
        return restored;
    }
}
