package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.machine.AlchemyDeviceBlocks;
import dev.mekenthalpy.machine.FluidTransposerBlocks;
import dev.mekenthalpy.machine.InductionReclaimerBlocks;
import dev.mekenthalpy.machine.OrganicInfuserBlocks;
import dev.mekenthalpy.machine.OrganicInfuserTile;
import dev.mekenthalpy.machine.RockMelterBlocks;
import dev.mekenthalpy.machine.SolidProcessorBlocks;
import dev.mekenthalpy.machine.SolidProcessorTile;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Stream;
import mekanism.api.RelativeSide;
import mekanism.common.lib.transmitter.ConnectionType;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.component.config.ConfigInfo;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.component.config.slot.FluidSlotInfo;
import mekanism.common.tile.component.config.slot.ISlotInfo;
import mekanism.common.tile.component.config.slot.InventorySlotInfo;
import mekanism.common.tile.interfaces.ISideConfiguration;
import mekanism.common.tile.transmitter.TileEntityLogisticalTransporter;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpycoverageqa")
@PrefixGameTestTemplate(false)
public final class MachineGroupedPortsTest {
    @GameTest(template = "phase2", batch = "machineGroupedPorts")
    public static void everyProcessorTierIncludesItsExistingAutomationPortsInTheGroups(GameTestHelper test) {
        var blocks = Stream.<Stream<? extends Block>>of(
                Arrays.stream(InductionReclaimerBlocks.Variant.values()).map(InductionReclaimerBlocks.Variant::block),
                Arrays.stream(OrganicInfuserBlocks.Variant.values()).map(OrganicInfuserBlocks.Variant::block),
                Arrays.stream(SolidProcessorBlocks.Variant.values()).map(SolidProcessorBlocks.Variant::block),
                Arrays.stream(FluidTransposerBlocks.Variant.values()).map(FluidTransposerBlocks.Variant::block),
                Arrays.stream(RockMelterBlocks.Variant.values()).map(RockMelterBlocks.Variant::block))
                .flatMap(stream -> stream).toList();
        BlockPos pos = new BlockPos(1, 1, 1);
        for (var block : blocks) {
            test.setBlock(pos, block);
            ISideConfiguration tile = (ISideConfiguration) test.getLevel().getBlockEntity(test.absolutePos(pos));
            verifyGroups(test, tile.getConfig().getConfig(TransmissionType.ITEM), block.getDescriptionId());
            verifyGroups(test, tile.getConfig().getConfig(TransmissionType.FLUID), block.getDescriptionId());
        }

        test.setBlock(pos, AlchemyDeviceBlocks.DIFFUSER.get());
        ISideConfiguration diffuser = (ISideConfiguration) test.getLevel().getBlockEntity(test.absolutePos(pos));
        var fluids = diffuser.getConfig().getConfig(TransmissionType.FLUID);
        verifyGroups(test, fluids, "potion diffuser");
        test.assertTrue(containers(fluids.getSlotInfo(DataType.INPUT)).size() == 1
                        && containers(fluids.getSlotInfo(DataType.OUTPUT)).size() == 1 && !fluids.canEject(),
                "The diffuser must allow separately assigned fill and drain faces with no automatic discharge");
        LogUtils.getLogger().info("MKE_MACHINE_GROUPS_CENSUS_OK processor variants={} and the diffuser verified", blocks.size());
        test.succeed();
    }

    private static void verifyGroups(GameTestHelper test, ConfigInfo config, String id) {
        if (config == null) return;
        var inputs = containers(config.getSlotInfo(DataType.INPUT));
        var outputs = containers(config.getSlotInfo(DataType.OUTPUT));
        for (var role : List.of(DataType.INPUT_1, DataType.INPUT_2, DataType.EXTRA)) {
            test.assertTrue(inputs.containsAll(containers(config.getSlotInfo(role))), id + " all-input omits " + role);
        }
        for (var role : List.of(DataType.OUTPUT_1, DataType.OUTPUT_2)) {
            test.assertTrue(outputs.containsAll(containers(config.getSlotInfo(role))), id + " all-output omits " + role);
        }
        if (!inputs.isEmpty() && !outputs.isEmpty()) {
            var combined = containers(config.getSlotInfo(DataType.INPUT_OUTPUT));
            var expected = new HashSet<Object>(inputs);
            expected.addAll(outputs);
            test.assertTrue(combined.size() == expected.size() && expected.containsAll(combined),
                    id + " combined faces must expose the same containers exactly once");
        }
    }

    private static List<?> containers(ISlotInfo information) {
        if (information instanceof InventorySlotInfo items) return items.getSlots();
        if (information instanceof FluidSlotInfo fluids) return fluids.getTanks();
        return List.of();
    }

    @GameTest(template = "phase2", batch = "machineGroupedProcessing", timeoutTicks = 180)
    public static void transportersFeedBothInfuserInputsAndExtractBothCentrifugeProducts(GameTestHelper test) {
        BlockPos pos = anchor(test);
        test.getLevel().setBlockAndUpdate(pos, OrganicInfuserBlocks.Variant.ADVANCED.block().defaultBlockState());
        var infuser = (OrganicInfuserTile) test.getLevel().getBlockEntity(pos);
        var sides = itemSides(infuser);
        var seeds = connect(test, infuser, RelativeSide.BACK, true);
        seeds.setItem(0, new ItemStack(Items.WHEAT_SEEDS));
        seeds.setItem(1, new ItemStack(Items.BONE_MEAL));

        BlockPos lower = pos.below(4);
        test.getLevel().setBlockAndUpdate(lower, SolidProcessorBlocks.Variant.BASIC_CENTRIFUGING.block().defaultBlockState());
        var centrifuge = (SolidProcessorTile) test.getLevel().getBlockEntity(lower);
        var centrifugeConfig = itemSides(centrifuge);
        centrifugeConfig.setEjecting(true);
        connect(test, centrifuge, RelativeSide.BACK, true).setItem(0, new ItemStack(Items.PACKED_MUD));
        var products = connect(test, centrifuge, RelativeSide.FRONT, false);
        centrifuge.energy().setEnergy(3_000);

        test.succeedWhen(() -> {
            test.assertTrue(seeds.isEmpty()
                            && containers(sides.getSlotInfo(DataType.INPUT_1)).contains(infuser.getInventorySlots(null).getFirst())
                            && infuser.getInventorySlots(null).getFirst().getStack().is(Items.WHEAT_SEEDS)
                            && infuser.getInventorySlots(null).get(1).getStack().is(Items.BONE_MEAL),
                    "Send seed and fertilizer through a single logistics transporter into the same production line");
            test.assertTrue(count(products, new ItemStack(Items.DIRT)) == 1 && count(products, new ItemStack(Items.WHEAT)) == 1
                            && centrifuge.energy().getEnergy() == 0,
                    "Packed mud must send its two real products through the sole grouped output");
            LogUtils.getLogger().info("MKE_MACHINE_GROUPS_ITEM_OK common pipe delivered seeds and fertilizer and extracted both centrifuge products");
        });
    }

    @GameTest(template = "phase2", batch = "machineGroupedBrewing", timeoutTicks = 205)
    public static void oneFaceHandlesAllBrewContainers(GameTestHelper test) {
        var level = test.getLevel();
        BlockPos pos = anchor(test);
        level.setBlockAndUpdate(pos, SolidProcessorBlocks.Variant.BREWER.block().defaultBlockState());
        var brewer = (SolidProcessorTile) level.getBlockEntity(pos);
        itemSides(brewer).setEjecting(true);
        var supply = connect(test, brewer, RelativeSide.BACK, true);
        var receiver = connect(test, brewer, RelativeSide.FRONT, false);
        supply.setItem(0, new ItemStack(Items.WATER_BUCKET));
        supply.setItem(1, new ItemStack(Items.GLASS_BOTTLE, 4));
        supply.setItem(2, new ItemStack(Items.NETHER_WART));
        brewer.energy().setEnergy(7_200);

        var awkward = PotionContents.createItemStack(Items.POTION, Potions.AWKWARD);
        test.startSequence().thenWaitUntil(() -> test.assertTrue(supply.isEmpty() && count(receiver, awkward) == 4
                        && count(receiver, new ItemStack(Items.BUCKET)) == 1 && brewer.energy().getEnergy() == 0,
                "A single pipe must supply bucket, bottles and reagent; the other must return bucket and all four potions"))
                .thenExecute(() -> LogUtils.getLogger().info("MKE_MACHINE_GROUPS_BREW_OK four potions and returned bucket through one face"))
                .thenSucceed();
    }

    private static ConfigInfo itemSides(TileEntityMekanism tile) {
        return sides(tile, TransmissionType.ITEM);
    }

    private static ConfigInfo sides(TileEntityMekanism tile, TransmissionType transmission) {
        var configuration = ((ISideConfiguration) tile).getConfig();
        var info = configuration.getConfig(transmission);
        for (RelativeSide side : RelativeSide.values()) {
            info.setDataType(switch (side) {
                case BACK -> DataType.INPUT;
                case FRONT -> DataType.OUTPUT;
                default -> DataType.NONE;
            }, side);
            configuration.sideChanged(transmission, side);
        }
        return info;
    }

    private static ChestBlockEntity connect(GameTestHelper test, TileEntityMekanism tile, RelativeSide side, boolean pull) {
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

    private static int count(ChestBlockEntity chest, ItemStack item) {
        int count = 0;
        for (int i = 0; i < chest.getContainerSize(); i++) {
            var stack = chest.getItem(i);
            if (ItemStack.isSameItemSameComponents(stack, item)) count += stack.getCount();
        }
        return count;
    }

    private static BlockPos anchor(GameTestHelper test) {
        var pos = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(pos);
        return new BlockPos(chunk.getMinBlockX() + 8, pos.getY() + 260, chunk.getMinBlockZ() + 8);
    }
}
