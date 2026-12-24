package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.InductionReclaimerBlocks.Variant;
import dev.mekenthalpy.machine.InductionReclaimerTile;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.RelativeSide;
import mekanism.api.inventory.IInventorySlot;
import mekanism.common.lib.transmitter.ConnectionType;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.component.config.slot.InventorySlotInfo;
import mekanism.common.tile.transmitter.TileEntityLogisticalTransporter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class InductionAlloysTest {
    private static final int SIGNALUM_COST = 30_000;
    private static final int LUMIUM_COST = 30_000;
    private static final int ALLOY_TICK_COST = 50;
    private static final int ALLOY_TICKS = 600;

    @GameTest(template = "phase2", templateNamespace = "mekenthalpycoverageqa", batch = "inductionGroupedPorts", timeoutTicks = 840)
    public static void oneInputAndOneOutputFaceSupplyAllInductionSlots(GameTestHelper test) {
        var machines = new ArrayList<GroupedPorts>();
        var variants = List.of(Variant.MACHINE, Variant.BASIC, Variant.ADVANCED, Variant.ELITE, Variant.ULTIMATE);
        var origin = origin(test, 270);
        for (int i = 0; i < variants.size(); i++) {
            var tile = place(test, origin.above(3 * i), variants.get(i));
            var items = tile.getConfig().getConfig(TransmissionType.ITEM);
            int lines = tile.lineCount();
            var input = (InventorySlotInfo) items.getSlotInfo(DataType.INPUT);
            var output = (InventorySlotInfo) items.getSlotInfo(DataType.OUTPUT);
            var both = (InventorySlotInfo) items.getSlotInfo(DataType.INPUT_OUTPUT);
            test.assertTrue(input != null && output != null && both != null && input.getSlots().size() == 3 * lines
                            && output.getSlots().size() == 2 * lines + 1 && both.getSlots().size() == 5 * lines + 1,
                    "Every tier must expose nonduplicated input slots, line results and shared tailings");
            test.assertTrue(items.getDataType(RelativeSide.LEFT) == DataType.INPUT_1
                            && items.getDataType(RelativeSide.BACK) == DataType.INPUT_2
                            && items.getDataType(RelativeSide.TOP) == DataType.EXTRA
                            && items.getDataType(RelativeSide.FRONT) == DataType.OUTPUT_1
                            && items.getDataType(RelativeSide.RIGHT) == DataType.OUTPUT_2
                            && items.getDataType(RelativeSide.BOTTOM) == DataType.ENERGY,
                    "Adding groups must preserve the existing separate roles and default faces");
            if (i == 0 || i == variants.size() - 1) {
                for (RelativeSide side : RelativeSide.values()) {
                    items.setDataType(switch (side) {
                        case BACK -> DataType.INPUT;
                        case FRONT -> DataType.OUTPUT;
                        default -> DataType.NONE;
                    }, side);
                    tile.getConfig().sideChanged(TransmissionType.ITEM, side);
                }
                items.setEjecting(true);
                var supply = attachPipe(test, tile, RelativeSide.BACK, true);
                var receiver = attachPipe(test, tile, RelativeSide.FRONT, false);
                supply.setItem(0, new ItemStack(Items.COPPER_INGOT, 3));
                supply.setItem(1, stack("mekenthalpy:silver_ingot", 1));
                supply.setItem(2, new ItemStack(Items.REDSTONE, 4));
                tile.energy().setEnergy(SIGNALUM_COST);
                machines.add(new GroupedPorts(tile, supply, receiver));
            }
        }

        var signalum = stack("mekenthalpy:signalum_ingot", 1).getItem();
        var nickel = stack("mekenthalpy:nickel_nugget", 1).getItem();
        test.startSequence().thenWaitUntil(() -> {
            for (var machine : machines) {
                test.assertTrue(machine.supply().isEmpty() && count(machine.receiver(), signalum) == 4
                                && machine.tile().energy().getEnergy() == 0,
                        "Three real ingredients must arrive on one transporter and craft exactly one signalum batch on "
                                + machine.tile().lineCount() + " lines: " + machine.tile().getInventorySlots(null).stream()
                                .map(IInventorySlot::getStack).filter(stack -> !stack.isEmpty()).toList());
            }
        }).thenExecute(() -> machines.forEach(machine -> {
            machine.supply().setItem(0, new ItemStack(Items.RAW_IRON));
            machine.tile().energy().setEnergy(6_400);
        })).thenWaitUntil(() -> {
            for (var machine : machines) {
                int iron = count(machine.receiver(), Items.IRON_INGOT);
                test.assertTrue(machine.supply().isEmpty() && count(machine.receiver(), nickel) == 1 && iron >= 1 && iron <= 2
                                && count(machine.receiver(), signalum) == 4 && machine.tile().energy().getEnergy() == 0,
                        "Both the primary iron and guaranteed nickel byproduct must leave through the same output face");
            }
            LogUtils.getLogger().info("MKE_INDUCTION_GROUPED_PORTS_OK all five tiers configured; single and ultimate transferred all three inputs and both products through native pipes");
        }).thenSucceed();
    }

    private static ChestBlockEntity attachPipe(GameTestHelper test, InductionReclaimerTile tile, RelativeSide side, boolean pull) {
        var level = test.getLevel();
        var direction = side.getDirection(tile.getDirection());
        var pipe = tile.getBlockPos().relative(direction);
        var chest = pipe.relative(direction);
        level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(pipe, MekanismBlocks.ADVANCED_LOGISTICAL_TRANSPORTER.get().defaultBlockState());
        if (pull) {
            var transporter = (TileEntityLogisticalTransporter) level.getBlockEntity(pipe);
            transporter.getTransmitter().setConnectionTypeRaw(direction, ConnectionType.PULL);
        }
        return (ChestBlockEntity) level.getBlockEntity(chest);
    }

    private static int count(ChestBlockEntity chest, Item item) {
        int count = 0;
        for (int i = 0; i < chest.getContainerSize(); i++) {
            var stack = chest.getItem(i);
            if (stack.is(item)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    @GameTest(template = "phase2", batch = "inductionAlloys", timeoutTicks = 840)
    public static void smeltsEightAlloysThroughNativeItemPorts(GameTestHelper test) {
        var redstone = new ItemStack(Items.REDSTONE, 4);
        var alloys = List.of(
                new Alloy(stack("mekanism:dust_iron", 2), stack("mekenthalpy:nickel_ingot", 1), ItemStack.EMPTY,
                        stack("mekenthalpy:invar_ingot", 3), 12_000),
                new Alloy(new ItemStack(Items.GOLD_INGOT), stack("mekenthalpy:silver_dust", 1), ItemStack.EMPTY,
                        stack("mekenthalpy:electrum_ingot", 2), 8_000),
                new Alloy(stack("mekanism:dust_copper", 1), stack("mekenthalpy:nickel_dust", 1), ItemStack.EMPTY,
                        stack("mekenthalpy:constantan_ingot", 2), 8_000),
                new Alloy(new ItemStack(Items.COPPER_INGOT, 3), stack("mekanism:dust_tin", 1), ItemStack.EMPTY,
                        stack("mekanism:ingot_bronze", 4), 4_800),
                new Alloy(new ItemStack(Items.GOLD_INGOT, 4), new ItemStack(Items.NETHERITE_SCRAP, 4), ItemStack.EMPTY,
                        new ItemStack(Items.NETHERITE_INGOT), 2_000),
                new Alloy(new ItemStack(Items.COPPER_INGOT, 3), stack("mekenthalpy:silver_ingot", 1), redstone,
                        stack("mekenthalpy:signalum_ingot", 4), SIGNALUM_COST),
                new Alloy(stack("mekanism:ingot_tin", 3), stack("mekenthalpy:silver_ingot", 1), new ItemStack(Items.GLOWSTONE_DUST, 2),
                        stack("mekenthalpy:lumium_ingot", 4), LUMIUM_COST),
                new Alloy(stack("mekanism:ingot_lead", 3), stack("mekanism:dust_diamond", 1), new ItemStack(Items.ENDER_PEARL, 2),
                        stack("mekenthalpy:enderium_ingot", 2), 40_000));
        var origin = origin(test, 264);
        var tiles = new ArrayList<InductionReclaimerTile>();
        for (int i = 0; i < alloys.size(); i++) {
            var alloy = alloys.get(i);
            var tile = place(test, origin.above(3 * i), Variant.MACHINE);
            tiles.add(tile);
            putLine(test, tile, 0, alloy.primary(), alloy.secondary());
            if (!alloy.additive().isEmpty()) {
                putAdditive(test, tile, 0, alloy.additive());
            } else if (i == 0) {
                putAdditive(test, tile, 0, redstone);
            }
            tile.energy().setEnergy(alloy.energy());
        }
        test.runAfterDelay(806, () -> {
            for (int i = 0; i < alloys.size(); i++) {
                var tile = tiles.get(i);
                var alloy = alloys.get(i);
                var output = port(test, tile, RelativeSide.FRONT).extractItem(0, 64, false);
                test.assertTrue(ItemStack.matches(output, alloy.result()) && tile.energy().getEnergy() == 0
                                && slot(tile, 0).isEmpty() && slot(tile, 1).isEmpty() && slot(tile, 3).isEmpty()
                                && tile.progressTicks() == 0 && ItemStack.matches(third(tile, 0).getStack(), i == 0 ? redstone : ItemStack.EMPTY),
                        "Alloy must produce exactly " + alloy.result() + " for the specified ingredients and energy");
            }
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "inductionAlloyIsolation", timeoutTicks = 670)
    public static void eachLineKeepsItsOwnThirdInputAndPaidWork(GameTestHelper test) {
        var tile = place(test, origin(test, 293), Variant.BASIC);
        var copper = new ItemStack(Items.COPPER_INGOT, 3);
        var tin = stack("mekanism:ingot_tin", 3);
        var silver = stack("mekenthalpy:silver_ingot", 1);
        var redstone = new ItemStack(Items.REDSTONE, 4);
        var glowstone = new ItemStack(Items.GLOWSTONE_DUST, 3);
        var signalum = stack("mekenthalpy:signalum_ingot", 4);
        var lumium = stack("mekenthalpy:lumium_ingot", 4);
        putLine(test, tile, 0, copper, silver);
        putLine(test, tile, 1, tin, silver);
        putLine(test, tile, 2, copper, silver);
        putAdditive(test, tile, 0, redstone);
        putAdditive(test, tile, 1, glowstone);
        tile.energy().setEnergy(2L * (SIGNALUM_COST - ALLOY_TICK_COST));

        test.runAfterDelay(ALLOY_TICKS + 5, () -> {
            test.assertTrue(tile.progressTicks(0) == ALLOY_TICKS - 1 && tile.progressTicks(1) == ALLOY_TICKS - 1 && tile.progressTicks(2) == 0
                            && tile.energy().getEnergy() == 0 && third(tile, 2).isEmpty(),
                    "Only the two lines with their own additives can advance");
            var restored = loadRegion(test, tile);
            test.assertTrue(restored.progressTicks(0) == ALLOY_TICKS - 1 && restored.progressTicks(1) == ALLOY_TICKS - 1
                            && ItemStack.matches(third(restored, 0).getStack(), redstone)
                            && ItemStack.matches(third(restored, 1).getStack(), glowstone),
                    "The chunk must restore both paid batches and the corresponding additive slots");

            var blocked = slot(restored, lineBase(1) + 2);
            blocked.setStack(lumium.copyWithCount(64));
            restored.energy().setEnergy(2L * ALLOY_TICK_COST);
            test.runAfterDelay(10, () -> {
                var front = port(test, restored, RelativeSide.FRONT);
                test.assertTrue(ItemStack.matches(front.extractItem(0, 64, false), signalum)
                                && restored.progressTicks(0) == 0 && third(restored, 0).isEmpty()
                                && restored.progressTicks(1) == ALLOY_TICKS - 1 && restored.energy().getEnergy() == ALLOY_TICK_COST
                                && ItemStack.matches(third(restored, 1).getStack(), glowstone) && blocked.getCount() == 64
                                && ItemStack.matches(slot(restored, lineBase(2)).getStack(), copper),
                        "The blocked and unfed lines must keep their own materials and fees");
                blocked.setEmpty();
                test.runAfterDelay(4, () -> {
                    test.assertTrue(ItemStack.matches(front.extractItem(1, 64, false), lumium)
                                    && front.extractItem(2, 64, false).isEmpty()
                                    && ItemStack.matches(third(restored, 1).getStack(), new ItemStack(Items.GLOWSTONE_DUST))
                                    && restored.energy().getEnergy() == 0 && restored.progressTicks(1) == 0,
                            "The unblocked line must settle once using exactly two glowstone");
                    test.succeed();
                });
            });
        });
    }

    @GameTest(template = "phase2", batch = "inductionAlloyIsolation")
    public static void sortingBalancesThreeMatchingIngredientsTogether(GameTestHelper test) {
        var tile = place(test, origin(test, 315), Variant.BASIC);
        putLine(test, tile, 0, new ItemStack(Items.COPPER_INGOT, 6), stack("mekenthalpy:silver_ingot", 2));
        putAdditive(test, tile, 0, new ItemStack(Items.REDSTONE, 8));
        tile.setSorting(true);
        test.runAfterDelay(4, () -> {
            for (int line = 0; line < 2; line++) {
                test.assertTrue(slot(tile, lineBase(line)).getCount() == 3 && slot(tile, lineBase(line) + 1).getCount() == 1
                                && third(tile, line).getCount() == 4 && tile.progressTicks(line) == 0,
                        "Sorting must place a complete three-material dose in each available line");
            }
            test.assertTrue(slot(tile, lineBase(2)).isEmpty() && third(tile, 2).isEmpty(),
                    "The idle line must remain empty when only two complete batches are present");
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "inductionAlloyUpgrade", timeoutTicks = 650)
    public static void migratingFourTiersKeepsTheThirdInputsOnTheirLines(GameTestHelper test) {
        var pos = origin(test, 303);
        var source = place(test, pos, Variant.MACHINE);
        var tin = stack("mekanism:ingot_tin", 3);
        var silver = stack("mekenthalpy:silver_ingot", 1);
        var glowstone = new ItemStack(Items.GLOWSTONE_DUST, 3);
        putLine(test, source, 0, tin, silver);
        putAdditive(test, source, 0, glowstone);
        var component = new ItemStack(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.get());
        var augment = new ItemStack(EnthalpyItems.SLAG_SORTING_AUGMENT.get());
        test.assertTrue(MachineUpgrades.installComponent(source, component) == MachineUpgrades.InstallResult.INSTALLED
                        && MachineUpgrades.installAugment(source, 0, augment) == MachineUpgrades.InstallResult.INSTALLED,
                "The existing upgrade state must be exercised during migration");
        source.energy().setEnergy(12L * ALLOY_TICK_COST);
        var tiers = List.of(new Tier(Variant.BASIC, MekanismItems.BASIC_TIER_INSTALLER.asStack()),
                new Tier(Variant.ADVANCED, MekanismItems.ADVANCED_TIER_INSTALLER.asStack()),
                new Tier(Variant.ELITE, MekanismItems.ELITE_TIER_INSTALLER.asStack()),
                new Tier(Variant.ULTIMATE, MekanismItems.ULTIMATE_TIER_INSTALLER.asStack()));

        test.runAfterDelay(17, () -> {
            var player = InnovationEquipmentTest.player(test);
            player.setPos(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 1.25);
            var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
            var tile = source;
            try {
                for (var tier : tiers) {
                    var installer = tier.installer();
                    player.setItemInHand(InteractionHand.MAIN_HAND, installer);
                    test.assertTrue(installer.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction()
                                    && tile.isRemoved() && test.getLevel().getBlockState(pos).is(tier.variant().block()),
                            "Native installer must replace the machine at each tier");
                    tile = (InductionReclaimerTile) test.getLevel().getBlockEntity(pos);
                    test.assertTrue(tile.lineCount() == tier.variant().lines() && tile.progressTicks() == 12
                                    && tile.energy().getEnergy() == 0 && ItemStack.matches(third(tile, 0).getStack(), glowstone)
                                    && ItemStack.matches(slot(tile, 0).getStack(), tin) && ItemStack.matches(slot(tile, 1).getStack(), silver)
                                    && MachineUpgrades.component(tile).is(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.get())
                                    && MachineUpgrades.augment(tile, 0).is(EnthalpyItems.SLAG_SORTING_AUGMENT.get()),
                            "Each tier must retain the exact paid work, ingredients, third input and installed improvements");
                    for (int line = 1; line < tile.lineCount(); line++) {
                        var expected = line == 1 && tier.variant() != Variant.BASIC ? new ItemStack(Items.REDSTONE, 5) : ItemStack.EMPTY;
                        test.assertTrue(slot(tile, lineBase(line)).isEmpty() && tile.progressTicks(line) == 0
                                        && ItemStack.matches(third(tile, line).getStack(), expected),
                                "Later third inputs must move with their own lines and stay clear of the primary inputs");
                    }
                    if (tier.variant() == Variant.BASIC) {
                        putAdditive(test, tile, 1, new ItemStack(Items.REDSTONE, 5));
                    }
                }
            } finally {
                test.getLevel().getServer().getPlayerList().remove(player);
            }
            var restored = loadRegion(test, tile);
            restored.energy().setEnergy(LUMIUM_COST - 12L * ALLOY_TICK_COST);
            test.runAfterDelay(ALLOY_TICKS - 8, () -> {
                test.assertTrue(ItemStack.matches(port(test, restored, RelativeSide.FRONT).extractItem(0, 64, false),
                                        stack("mekenthalpy:lumium_ingot", 4))
                                && ItemStack.matches(third(restored, 0).getStack(), new ItemStack(Items.GLOWSTONE_DUST))
                                && ItemStack.matches(third(restored, 1).getStack(), new ItemStack(Items.REDSTONE, 5))
                                && slot(restored, 0).isEmpty() && slot(restored, 1).isEmpty()
                                && restored.energy().getEnergy() == 0 && restored.progressTicks() == 0,
                        "The final tier must spend only the remaining work, consume exactly two glowstone and finish one batch");
                test.succeed();
            });
        });
    }

    private static ItemStack stack(String id, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElseThrow(), count);
    }

    private static BlockPos origin(GameTestHelper test, int height) {
        var at = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(at);
        return new BlockPos(chunk.getMinBlockX() + 7, at.getY() + height, chunk.getMinBlockZ() + 8);
    }

    private static InductionReclaimerTile place(GameTestHelper test, BlockPos pos, Variant variant) {
        test.getLevel().setBlockAndUpdate(pos, variant.block().defaultBlockState());
        return (InductionReclaimerTile) test.getLevel().getBlockEntity(pos);
    }

    private static int lineBase(int line) {
        return line == 0 ? 0 : line * 4 + 1;
    }

    private static IInventorySlot slot(InductionReclaimerTile tile, int slot) {
        return tile.getInventorySlots(null).get(slot);
    }

    private static IInventorySlot third(InductionReclaimerTile tile, int line) {
        int firstThird = 4 * tile.lineCount() + 1;
        return slot(tile, firstThird + (line == 0 ? 0 : line + 1));
    }

    private static IItemHandler port(GameTestHelper test, InductionReclaimerTile tile, RelativeSide side) {
        var port = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, tile.getBlockPos(), side.getDirection(tile.getDirection()));
        test.assertTrue(port != null, "Missing native item port " + side);
        return port;
    }

    private static void putLine(GameTestHelper test, InductionReclaimerTile tile, int line, ItemStack primary, ItemStack secondary) {
        test.assertTrue(port(test, tile, RelativeSide.LEFT).insertItem(line, primary.copy(), false).isEmpty()
                        && port(test, tile, RelativeSide.BACK).insertItem(line, secondary.copy(), false).isEmpty(),
                "The separate native input ports must accept the alloy ingredients");
    }

    private static void putAdditive(GameTestHelper test, InductionReclaimerTile tile, int line, ItemStack ingredient) {
        var top = port(test, tile, RelativeSide.TOP);
        test.assertTrue(top.getSlots() == tile.lineCount() && top.insertItem(line, ingredient.copy(), false).isEmpty(),
                "The native extra port must accept a third ingredient for the requested line");
    }

    private static InductionReclaimerTile loadRegion(GameTestHelper test, InductionReclaimerTile source) {
        var level = test.getLevel();
        var pos = source.getBlockPos();
        var chunks = level.getChunkSource();
        chunks.save(true);
        var chunk = chunks.chunkMap.read(new ChunkPos(pos)).join().orElseThrow();
        var saved = chunk.getList("block_entities", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast)
                .filter(tag -> tag.getInt("x") == pos.getX() && tag.getInt("y") == pos.getY() && tag.getInt("z") == pos.getZ())
                .findFirst().orElseThrow();
        var restored = (InductionReclaimerTile) BlockEntity.loadStatic(pos, source.getBlockState(), saved, level.registryAccess());
        level.setBlockEntity(restored);
        return restored;
    }

    private record Alloy(ItemStack primary, ItemStack secondary, ItemStack additive, ItemStack result, int energy) {
    }

    private record Tier(Variant variant, ItemStack installer) {
    }

    private record GroupedPorts(InductionReclaimerTile tile, ChestBlockEntity supply, ChestBlockEntity receiver) {
    }
}
