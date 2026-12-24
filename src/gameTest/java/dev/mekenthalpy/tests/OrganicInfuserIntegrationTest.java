package dev.mekenthalpy.tests;

import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.OrganicInfuserBlocks;
import dev.mekenthalpy.machine.OrganicInfuserBlocks.Variant;
import dev.mekenthalpy.machine.OrganicInfuserTile;
import dev.mekenthalpy.machine.RockMelterBlocks;
import dev.mekenthalpy.menu.MachineAugmentControl;
import mekanism.common.inventory.container.tile.MekanismTileContainer;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import dev.mekenthalpy.upgrade.MachineUpgrades.InstallResult;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.RelativeSide;
import mekanism.api.Upgrade;
import mekanism.api.inventory.IInventorySlot;
import mekanism.api.security.SecurityMode;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.util.UnitDisplayUtils.EnergyUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.LevelResource;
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
public final class OrganicInfuserIntegrationTest {
    private static final BlockPos MACHINE = new BlockPos(0, 1, 0);

    @GameTest(template = "phase2", timeoutTicks = 420)
    public static void harvestAndReuseConserveItemsAndPower(GameTestHelper test) {
        for (String id : List.of("organic_infuser", "seed_recovery_augment", "organic_infusing/wheat", "organic_infusing/beetroot")) {
            test.assertTrue(test.getLevel().getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath("mekenthalpy", id)).isPresent(),
                    "Missing working recipe " + id);
        }
        var plain = place(test, MACHINE);
        var equipped = place(test, new BlockPos(1, 1, 0));
        var incompatiblePos = new BlockPos(0, 1, 1);
        test.setBlock(incompatiblePos, RockMelterBlocks.Variant.MACHINE.block());
        var incompatible = test.getBlockEntity(incompatiblePos);
        ItemStack probe = new ItemStack(EnthalpyItems.SEED_RECOVERY_AUGMENT.get());
        test.assertTrue(MachineUpgrades.installAugment(incompatible, 0, probe) == InstallResult.WRONG_MACHINE && probe.getCount() == 1,
                "Attempting to fit a specialist augment on another machine must preserve it");
        test.assertTrue(MachineUpgrades.installAugment(equipped, 0, probe) == InstallResult.COMPONENT_REQUIRED && probe.getCount() == 1,
                "Seed recovery must require its integral component");
        installRecovery(test, equipped);
        ItemStack originalSeed = namedSeed(Items.WHEAT_SEEDS.getDefaultInstance());
        supply(test, plain, originalSeed.copy(), 1, 250);
        supply(test, equipped, originalSeed.copy(), 2, 500);
        slot(equipped, 2).setStack(new ItemStack(Items.STONE, 64));

        test.runAfterDelay(10, () -> {
            test.assertTrue(equipped.energy().getEnergy() == 4_800 && equipped.progressTicks() == 0
                            && equipped.liquid().getFluidAmount() == 500 && slot(equipped, 1).getCount() == 2
                            && ItemStack.matches(slot(equipped, 0).getStack(), originalSeed),
                    "A blocked harvest slot must not debit or change any input");
            slot(equipped, 2).setStack(ItemStack.EMPTY);
            test.runAfterDelay(166, () -> {
                test.assertTrue(ItemStack.matches(slot(plain, 2).getStack(), new ItemStack(Items.WHEAT))
                                && slot(plain, 0).isEmpty() && slot(plain, 1).isEmpty()
                                && plain.liquid().isEmpty() && plain.energy().getEnergy() == 0,
                        "Unaugmented harvest must consume one seed, bone meal, water and its full energy");
                test.assertTrue(ItemStack.matches(slot(equipped, 2).getStack(), new ItemStack(Items.WHEAT, 2))
                                && ItemStack.matches(slot(equipped, 0).getStack(), originalSeed)
                                && slot(equipped, 1).isEmpty() && equipped.liquid().isEmpty() && equipped.energy().getEnergy() == 0,
                        "Two harvests from one named seed must still pay for two bone meals, water and all energy");
                var output = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, equipped.getBlockPos(),
                        RelativeSide.FRONT.getDirection(equipped.getDirection()));
                test.assertTrue(output != null && ItemStack.matches(output.extractItem(0, 3, false), new ItemStack(Items.WHEAT, 2))
                                && slot(equipped, 2).isEmpty(),
                        "The front automation port must extract exactly the harvest");
                test.succeed();
            });
        });
    }

    @GameTest(template = "phase2", timeoutTicks = 430)
    public static void factoriesKeepEachSeedWithItsOwnHarvest(GameTestHelper test) {
        List<Variant> tiers = List.of(Variant.BASIC, Variant.ADVANCED, Variant.ELITE, Variant.ULTIMATE);
        var factories = new ArrayList<OrganicInfuserTile>();
        var allSeeds = new ArrayList<List<ItemStack>>();
        for (int i = 0; i < tiers.size(); i++) {
            var pos = new BlockPos(i % 2, 1, i / 2);
            var variant = tiers.get(i);
            test.setBlock(pos, variant.block());
            OrganicInfuserTile tile = test.getBlockEntity(pos);
            test.assertTrue(tile.lineCount() == 3 + i * 2, "Unexpected factory line count for " + variant);
            installRecovery(test, tile);
            var seeds = new ArrayList<ItemStack>();
            for (int line = 0; line < tile.lineCount(); line++) {
                var seed = sample(line);
                feedFactoryLine(test, tile, line, seed.copy(), 2);
                seeds.add(seed);
            }
            fillFactoryWater(test, tile, 250 * tile.lineCount());
            fillFactoryWater(test, tile, 250 * tile.lineCount());
            for (int line = 0; line < tile.lineCount(); line++) {
                test.assertTrue(tile.liquid(line).getFluidAmount() == 500, "Each seeded line must get two batches of water");
            }
            tile.energy().setEnergy(4_800L * tile.lineCount());
            factories.add(tile);
            allSeeds.add(seeds);
        }

        OrganicInfuserTile basic = factories.getFirst();
        lineSlot(basic, 1, 2).setStack(new ItemStack(Items.STONE, 64));
        test.runAfterDelay(166, () -> {
            for (int tier = 0; tier < factories.size(); tier++) {
                var tile = factories.get(tier);
                var samples = allSeeds.get(tier);
                for (int line = 0; line < tile.lineCount(); line++) {
                    if (tile == basic && line == 1) {
                        test.assertTrue(ItemStack.matches(lineSlot(tile, line, 0).getStack(), samples.get(line))
                                        && lineSlot(tile, line, 1).getCount() == 2
                                        && tile.liquid(line).getFluidAmount() == 500 && tile.progressTicks(line) == 0,
                                "A blocked line must preserve its own resources and paid progress");
                    } else {
                        assertFactoryHarvest(test, tile, line, samples.get(line), 2);
                    }
                }
                test.assertTrue(tile.energy().getEnergy() == (tile == basic ? 4_800 : 0),
                        "Only lanes that made crops should pay energy");
            }
            lineSlot(basic, 1, 2).setStack(ItemStack.EMPTY);
            test.runAfterDelay(166, () -> {
                assertFactoryHarvest(test, basic, 1, allSeeds.getFirst().get(1), 2);
                test.assertTrue(basic.energy().getEnergy() == 0 && lineSlot(basic, 0, 2).getCount() == 2,
                        "Unblocking a line must not replay either neighbor");
                test.succeed();
            });
        });
    }

    @GameTest(template = "phase2", timeoutTicks = 340)
    public static void nativeTierUpgradesPreserveOldSingleAndIndependentFactoryWork(GameTestHelper test) {
        var single = place(test, MACHINE);
        installRecovery(test, single);
        single.getComponent().addUpgrades(Upgrade.MUFFLING, 1);
        ItemStack charger = new ItemStack(MekanismItems.ENERGY_TABLET.get());
        slot(single, 3).setStack(charger.copy());
        single.getConfig().getConfig(TransmissionType.ITEM).setDataType(DataType.INPUT_2, RelativeSide.TOP);
        feedFactoryLine(test, single, 0, sample(0), 1);
        fillFactoryWater(test, single, 250);
        lineSlot(single, 0, 2).setStack(new ItemStack(Items.WHEAT));
        single.energy().setEnergy(9_600);
        var player = nearbyPlayer(test, single);
        single.setOwnerUUID(player.getUUID());
        single.getSecurity().setMode(SecurityMode.PRIVATE);

        test.runAfterDelay(11, () -> {
            var registry = test.getLevel().registryAccess();
            var originalSave = single.saveWithoutMetadata(registry);
            test.assertTrue(single.progressTicks() > 0 && originalSave.contains("mekenthalpy_organic_infusing_work", Tag.TAG_COMPOUND)
                            && !originalSave.contains("mekenthalpy_organic_infusing_lines"),
                    "The source must persist in the alpha.5 single-machine layout");
            long singleEnergy = single.energy().getEnergy();
            var originalLine = capture(single, 0);
            OrganicInfuserTile basic = upgrade(test, player, single, MekanismItems.BASIC_TIER_INSTALLER.get(), Variant.BASIC);
            assertInherited(test, player, basic, List.of(originalLine), charger, singleEnergy);

            feedFactoryLine(test, basic, 1, sample(1), 1);
            feedFactoryLine(test, basic, 2, sample(2), 1);
            fillFactoryWater(test, basic, 500);
            test.runAfterDelay(13, () -> {
                try {
                    var inFlight = List.of(capture(basic, 0), capture(basic, 1), capture(basic, 2));
                    test.assertTrue(inFlight.get(0).progress() > inFlight.get(1).progress()
                                    && inFlight.get(1).progress() == inFlight.get(2).progress() && inFlight.get(2).progress() > 0,
                            "The existing line must retain its head start while both new lines progress");
                    long stored = basic.energy().getEnergy();
                    var advanced = upgrade(test, player, basic, MekanismItems.ADVANCED_TIER_INSTALLER.get(), Variant.ADVANCED);
                    assertInherited(test, player, advanced, inFlight, charger, stored);
                    var elite = upgrade(test, player, advanced, MekanismItems.ELITE_TIER_INSTALLER.get(), Variant.ELITE);
                    assertInherited(test, player, elite, inFlight, charger, stored);
                    var ultimate = upgrade(test, player, elite, MekanismItems.ULTIMATE_TIER_INSTALLER.get(), Variant.ULTIMATE);
                    assertInherited(test, player, ultimate, inFlight, charger, stored);
                    var restored = loadRegion(test, ultimate);
                    assertInherited(test, player, restored, inFlight, charger, stored);
                    test.getLevel().setBlockEntity(restored);
                    long remainingCost = inFlight.stream().mapToLong(line -> 30L * (80 - line.progress())).sum();
                    test.runAfterDelay(86, () -> {
                        for (int i = 0; i < inFlight.size(); i++) {
                            assertFactoryHarvest(test, restored, i, inFlight.get(i).seed(), i == 0 ? 2 : 1);
                        }
                        test.assertTrue(restored.energy().getEnergy() == stored - remainingCost,
                                "Resuming all three saved lanes must charge only the unpaid ticks");
                        test.succeed();
                    });
                } finally {
                    test.getLevel().getServer().getPlayerList().remove(player);
                }
            });
        });
    }

    @GameTest(template = "phase2", timeoutTicks = 290)
    public static void storedOperationResumesAndUninstalledAugmentCanBeRecovered(GameTestHelper test) {
        var source = place(test, MACHINE);
        installRecovery(test, source);
        ItemStack beet = namedSeed(Items.BEETROOT_SEEDS.getDefaultInstance());
        supply(test, source, beet.copy(), 1, 250);
        test.runAfterDelay(11, () -> {
            var stored = source.energy().getEnergy();
            var paid = source.progressTicks();
            test.assertTrue(paid > 0 && stored == 2_400 - 30L * paid, "Must have stored a partially paid operation");
            var restored = loadRegion(test, source);
            test.assertTrue(restored.energy().getEnergy() == stored && restored.progressTicks() == paid
                            && ItemStack.matches(slot(restored, 0).getStack(), beet)
                            && restored.liquid().getFluidAmount() == 250 && MachineUpgrades.stats(restored).seedRecovery(),
                    "Chunk readback must restore the augment, named seed, fluid, energy and paid progress");
            var level = test.getLevel();
            level.setBlockEntity(restored);
            var player = openMenu(test, restored);
            try {
                var menu = (MekanismTileContainer<?>) player.containerMenu;
                MachineAugmentControl.handle(player, new MachineAugmentControl.PartClick(menu.containerId, 1, false));
                test.assertTrue(menu.getCarried().is(EnthalpyItems.SEED_RECOVERY_AUGMENT.get())
                                && !MachineUpgrades.stats(restored).seedRecovery(),
                        "The recovered augment must be the original part and cease applying immediately");
                player.closeContainer();
            } finally {
                level.getServer().getPlayerList().remove(player);
            }
            test.runAfterDelay(84, () -> {
                test.assertTrue(ItemStack.matches(slot(restored, 2).getStack(), new ItemStack(Items.BEETROOT))
                                && slot(restored, 0).isEmpty() && restored.energy().getEnergy() == 0,
                        "Resuming from disk must spend only unpaid ticks, and removing the augment must consume the seed");
                test.succeed();
            });
        });
    }

    @GameTest(template = "phase2", batch = "organicInfuserReload", timeoutTicks = 280)
    public static void datapackCanDisallowSeedRecoveryOnAnIndividualRecipe(GameTestHelper test) {
        var tile = place(test, MACHINE);
        installRecovery(test, tile);
        var factoryPos = new BlockPos(1, 1, 0);
        test.setBlock(factoryPos, Variant.BASIC.block());
        OrganicInfuserTile factory = test.getBlockEntity(factoryPos);
        installRecovery(test, factory);
        var server = test.getLevel().getServer();
        var original = List.copyOf(server.getPackRepository().getSelectedIds());
        var pack = server.getWorldPath(LevelResource.DATAPACK_DIR).resolve("mke-organic-infuser-test");
        var recipe = pack.resolve("data/mekenthalpy/recipe/organic_infusing/wheat.json");
        try {
            Files.createDirectories(recipe.getParent());
            Files.writeString(pack.resolve("pack.mcmeta"), "{\"pack\":{\"pack_format\":48,\"description\":\"Organic infuser test\"}}");
            Files.writeString(recipe, """
                    {"type":"mekenthalpy:organic_infusing","seed":{"item":"minecraft:wheat_seeds","count":1},
                     "nutrient":{"item":"minecraft:bone_meal","count":1},"liquid":{"tag":"minecraft:water","amount":250},
                     "harvest":{"id":"minecraft:wheat","count":1},"ticks":20,"energy_per_tick":30,"allow_seed_recovery":false}
                    """);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        server.getPackRepository().reload();
        var selected = new ArrayList<>(original);
        selected.add("file/mke-organic-infuser-test");
        server.reloadResources(selected).join();
        supply(test, tile, new ItemStack(Items.WHEAT_SEEDS), 1, 250);
        tile.energy().setEnergy(600);
        feedFactoryLine(test, factory, 0, sample(0), 1);
        var beetSeed = sample(1);
        feedFactoryLine(test, factory, 1, beetSeed.copy(), 1);
        fillFactoryWater(test, factory, 500);
        factory.energy().setEnergy(3_000);
        test.runAfterDelay(86, () -> {
            try {
                test.assertTrue(ItemStack.matches(slot(tile, 2).getStack(), new ItemStack(Items.WHEAT))
                                && slot(tile, 0).isEmpty() && slot(tile, 1).isEmpty() && tile.liquid().isEmpty()
                                && tile.energy().getEnergy() == 0 && MachineUpgrades.stats(tile).seedRecovery(),
                        "A recipe opting out must consume seed even when the specialist augment is installed");
                test.assertTrue(lineSlot(factory, 0, 0).isEmpty()
                                && ItemStack.matches(lineSlot(factory, 0, 2).getStack(), new ItemStack(Items.WHEAT))
                                && factory.energy().getEnergy() == 0,
                        "Only the opt-out line should spend its seed, with no unpaid factory work");
                assertFactoryHarvest(test, factory, 1, beetSeed, 1);
            } finally {
                server.reloadResources(original).join();
            }
            test.succeed();
        });
    }

    private static OrganicInfuserTile place(GameTestHelper test, BlockPos pos) {
        test.setBlock(pos, OrganicInfuserBlocks.BLOCK.get());
        return test.getBlockEntity(pos);
    }

    private static void installRecovery(GameTestHelper test, OrganicInfuserTile tile) {
        test.assertTrue(MachineUpgrades.installComponent(tile, new ItemStack(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.get())) == InstallResult.INSTALLED,
                "Hardening component must fit");
        test.assertTrue(MachineUpgrades.installAugment(tile, 0, new ItemStack(EnthalpyItems.SEED_RECOVERY_AUGMENT.get())) == InstallResult.INSTALLED
                        && MachineUpgrades.stats(tile).seedRecovery() && MachineUpgrades.stats(tile).energyPerTick(30) == 30,
                "The specialist must activate without altering energy");
    }

    private static ItemStack namedSeed(ItemStack seed) {
        seed.set(DataComponents.CUSTOM_NAME, Component.literal("Original sample"));
        return seed;
    }

    private static void supply(GameTestHelper test, OrganicInfuserTile tile, ItemStack seed, int nutrients, int water) {
        var level = test.getLevel();
        var pos = tile.getBlockPos();
        var facing = tile.getDirection();
        var seedPort = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, RelativeSide.LEFT.getDirection(facing));
        var nutrientPort = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, RelativeSide.RIGHT.getDirection(facing));
        var liquidPort = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, RelativeSide.BACK.getDirection(facing));
        var power = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, Direction.UP);
        test.assertTrue(seedPort != null && seedPort.insertItem(0, seed, false).isEmpty(), "Seed insertion via the left port failed");
        test.assertTrue(nutrientPort != null && nutrientPort.insertItem(0, new ItemStack(Items.BONE_MEAL, nutrients), false).isEmpty(),
                "Nutrient insertion via the right port failed");
        test.assertTrue(liquidPort != null && liquidPort.fill(new FluidStack(Fluids.WATER, water), FluidAction.EXECUTE) == water,
                "Water filling via the rear port failed");
        int fe = EnergyUnit.FORGE_ENERGY.convertToAsInt(2_400L * nutrients);
        test.assertTrue(power != null && power.receiveEnergy(fe, false) == fe && tile.energy().getEnergy() == 2_400L * nutrients,
                "FE automation must provide exactly the requested Mekanism energy");
    }

    private static IInventorySlot slot(OrganicInfuserTile tile, int index) {
        return tile.getInventorySlots(null).get(index);
    }

    private static IInventorySlot lineSlot(OrganicInfuserTile tile, int line, int port) {
        return slot(tile, line * 3 + port + (line == 0 ? 0 : 1));
    }

    private static ItemStack sample(int lane) {
        var stack = new ItemStack(lane % 2 == 0 ? Items.WHEAT_SEEDS : Items.BEETROOT_SEEDS);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Sample " + (lane + 1)));
        return stack;
    }

    private static void feedFactoryLine(GameTestHelper test, OrganicInfuserTile tile, int line, ItemStack seed, int nutrients) {
        var level = test.getLevel();
        var pos = tile.getBlockPos();
        var direction = tile.getDirection();
        var seeds = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, RelativeSide.LEFT.getDirection(direction));
        var food = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, RelativeSide.RIGHT.getDirection(direction));
        test.assertTrue(seeds != null && seeds.getSlots() == tile.lineCount() && seeds.insertItem(line, seed, false).isEmpty()
                        && food != null && food.getSlots() == tile.lineCount()
                        && food.insertItem(line, new ItemStack(Items.BONE_MEAL, nutrients), false).isEmpty(),
                "Native item ports must expose and fill one numbered slot per line");
    }

    private static void fillFactoryWater(GameTestHelper test, OrganicInfuserTile tile, int amount) {
        var port = test.getLevel().getCapability(Capabilities.FluidHandler.BLOCK, tile.getBlockPos(),
                RelativeSide.BACK.getDirection(tile.getDirection()));
        var stack = new FluidStack(Fluids.WATER, amount);
        int before = tile.getFluidTanks(null).stream().mapToInt(tank -> tank.getFluidAmount()).sum();
        test.assertTrue(port != null && port.fill(stack, FluidAction.SIMULATE) == amount
                        && tile.getFluidTanks(null).stream().mapToInt(tank -> tank.getFluidAmount()).sum() == before
                        && port.fill(stack, FluidAction.EXECUTE) == amount,
                "Native rear fluid capability must stage water without effects during simulation");
    }

    private static void assertFactoryHarvest(GameTestHelper test, OrganicInfuserTile tile, int line, ItemStack seed, int amount) {
        var crop = seed.is(Items.WHEAT_SEEDS) ? Items.WHEAT : Items.BEETROOT;
        test.assertTrue(ItemStack.matches(lineSlot(tile, line, 0).getStack(), seed)
                        && lineSlot(tile, line, 1).isEmpty() && tile.liquid(line).isEmpty() && tile.progressTicks(line) == 0
                        && ItemStack.matches(lineSlot(tile, line, 2).getStack(), new ItemStack(crop, amount)),
                "Line " + (line + 1) + " must retain its own named seed, pay its own inputs and harvest the matching crop");
    }

    static OrganicInfuserTile upgrade(GameTestHelper test, ServerPlayer player, OrganicInfuserTile tile,
                                               net.minecraft.world.item.Item installer, Variant expected) {
        BlockPos pos = tile.getBlockPos();
        var held = new ItemStack(installer);
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
        test.assertTrue(installer.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction(),
                "Native Mekanism installer did not convert to " + expected);
        test.assertTrue(tile.isRemoved() && test.getLevel().getBlockState(pos).is(expected.block()),
                "Native conversion did not replace the previous tier");
        return (OrganicInfuserTile) test.getLevel().getBlockEntity(pos);
    }

    private static void assertInherited(GameTestHelper test, ServerPlayer player, OrganicInfuserTile tile, List<LineState> expected,
                                        ItemStack charger, long stored) {
        test.assertTrue(tile.energy().getEnergy() == stored && ItemStack.matches(slot(tile, 3).getStack(), charger)
                        && tile.getComponent().getUpgrades(Upgrade.MUFFLING) == 1
                        && MachineUpgrades.component(tile).is(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.get())
                        && MachineUpgrades.augment(tile, 0).is(EnthalpyItems.SEED_RECOVERY_AUGMENT.get())
                        && MachineUpgrades.stats(tile).seedRecovery()
                        && player.getUUID().equals(tile.getOwnerUUID()) && tile.getSecurity().getMode() == SecurityMode.PRIVATE
                        && tile.getConfig().getConfig(TransmissionType.ITEM).getDataType(RelativeSide.TOP) == DataType.INPUT_2,
                "Energy, charger, upgrades, active augment, permissions and side configuration must survive");
        for (int i = 0; i < tile.lineCount(); i++) {
            var before = i < expected.size() ? expected.get(i) : LineState.EMPTY;
            var after = capture(tile, i);
            test.assertTrue(ItemStack.matches(before.seed(), after.seed()) && ItemStack.matches(before.nutrient(), after.nutrient())
                            && ItemStack.matches(before.output(), after.output()) && before.water() == after.water()
                            && before.progress() == after.progress(),
                    "Line " + (i + 1) + " must preserve its state, or start empty if new");
        }
    }

    private static LineState capture(OrganicInfuserTile tile, int line) {
        return new LineState(lineSlot(tile, line, 0).getStack().copy(), lineSlot(tile, line, 1).getStack().copy(),
                lineSlot(tile, line, 2).getStack().copy(), tile.liquid(line).getFluidAmount(), tile.progressTicks(line));
    }

    private record LineState(ItemStack seed, ItemStack nutrient, ItemStack output, int water, int progress) {
        private static final LineState EMPTY = new LineState(ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, 0, 0);
    }

    private static OrganicInfuserTile loadRegion(GameTestHelper test, OrganicInfuserTile tile) {
        var level = test.getLevel();
        var pos = tile.getBlockPos();
        level.getChunkSource().save(true);
        var chunk = level.getChunkSource().chunkMap.read(new ChunkPos(pos)).join().orElseThrow();
        var saved = chunk.getList("block_entities", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast)
                .filter(tag -> tag.getInt("x") == pos.getX() && tag.getInt("y") == pos.getY() && tag.getInt("z") == pos.getZ())
                .findFirst().orElseThrow();
        var restored = (OrganicInfuserTile) BlockEntity.loadStatic(pos, tile.getBlockState(), saved, level.registryAccess());
        restored.setLevel(level);
        return restored;
    }

    @SuppressWarnings("removal")
    static ServerPlayer nearbyPlayer(GameTestHelper test, OrganicInfuserTile tile) {
        ServerPlayer player = test.makeMockServerPlayerInLevel();
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        var pos = tile.getBlockPos();
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2);
        return player;
    }

    private static ServerPlayer openMenu(GameTestHelper test, OrganicInfuserTile tile) {
        var player = nearbyPlayer(test, tile);
        tile.openGui(player);
        test.assertTrue(player.containerMenu instanceof MekanismTileContainer<?> menu
                        && ((MachineAugmentControl.MenuView) menu).mekenthalpy$parts() != null,
                "Organic infuser must expose its integrated component window in the standard menu");
        return player;
    }
}
