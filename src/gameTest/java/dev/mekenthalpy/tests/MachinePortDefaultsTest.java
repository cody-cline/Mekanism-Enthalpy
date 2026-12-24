package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.machine.AlchemyDeviceBlocks;
import dev.mekenthalpy.machine.FluidTransposerBlocks;
import dev.mekenthalpy.machine.FluidTransposerTile;
import dev.mekenthalpy.machine.RockMelterBlocks;
import dev.mekenthalpy.machine.SolidProcessorBlocks;
import dev.mekenthalpy.machine.SolidProcessorTile;
import java.util.List;
import java.util.Map;
import mekanism.api.RelativeSide;
import mekanism.common.attachments.component.AttachedSideConfig;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismDataComponents;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tile.component.config.ConfigInfo;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.interfaces.ISideConfiguration;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class MachinePortDefaultsTest {
    @GameTest(template = "phase2", timeoutTicks = 180)
    public static void crystallizingChargesBelowAndPushesSaltThroughTheFrontPipe(GameTestHelper test) {
        var relative = new BlockPos(1, 1, 1);
        var block = SolidProcessorBlocks.Variant.ULTIMATE_CRYSTALLIZING.block();
        test.setBlock(relative, block);
        SolidProcessorTile factory = test.getBlockEntity(relative);
        var items = factory.getConfig().getConfig(TransmissionType.ITEM);
        var level = test.getLevel();
        var pos = factory.getBlockPos();
        var front = RelativeSide.FRONT.getDirection(factory.getDirection());
        var down = RelativeSide.BOTTOM.getDirection(factory.getDirection());
        var charger = factory.getInventorySlots(null).get(2);

        test.assertTrue(items.canEject() && !items.isEjecting() && items.getDataType(RelativeSide.FRONT) == DataType.OUTPUT,
                "The front product port must offer automatic output as an opt-in");
        test.assertTrue(items.getDataType(RelativeSide.BOTTOM) == DataType.ENERGY && factory.getActiveDataType(charger) == DataType.ENERGY,
                "The default bottom item port and the charging GUI slot must use Mekanism's energy role");
        var bottom = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, down);
        test.assertTrue(bottom != null && bottom.getSlots() == 1
                        && bottom.insertItem(0, new ItemStack(Items.COBBLESTONE), true).is(Items.COBBLESTONE)
                        && bottom.insertItem(0, new ItemStack(Items.REDSTONE), false).isEmpty(),
                "The default bottom port must route charge items and reject unrelated stacks");

        var outputs = factory.getInventorySlots(front);
        test.assertTrue(outputs.size() == 9, "Expose the nine outputs together through the front port");
        outputs.getFirst().setStack(MekanismItems.SALT.asStack(2));
        outputs.getLast().setStack(MekanismItems.SALT.asStack(3));
        BlockPos pipe = pos.relative(front);
        level.setBlockAndUpdate(pipe, MekanismBlocks.BASIC_LOGISTICAL_TRANSPORTER.get().defaultBlockState());
        level.setBlockAndUpdate(pipe.above(), Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity) level.getBlockEntity(pipe.above());

        test.runAfterDelay(12, () -> {
            test.assertTrue(chest.isEmpty() && outputs.getFirst().getCount() == 2 && outputs.getLast().getCount() == 3
                            && factory.energy().getEnergy() == 10_000 && charger.isEmpty(),
                    "Redstone must charge the buffer while the products wait until ejection is enabled");
            items.setEjecting(true);
            test.succeedWhen(() -> {
                int received = 0;
                for (int slot = 0; slot < chest.getContainerSize(); slot++) {
                    var stack = chest.getItem(slot);
                    if (stack.is(MekanismItems.SALT.get())) {
                        received += stack.getCount();
                    } else {
                        test.assertTrue(stack.isEmpty(), "Only salt belongs in the output chest");
                    }
                }
                test.assertTrue(received == 5 && outputs.getFirst().isEmpty() && outputs.getLast().isEmpty(),
                        "Send both lanes' products through the native transporter exactly once");
                LogUtils.getLogger().info("MKE_FACTORY_PORTS_OK charging face and 5 items from lanes 1 and 9");
            });
        });
    }

    @GameTest(template = "phase2")
    public static void automaticOutputControlsMatchTheAvailableOutputs(GameTestHelper test) {
        var ports = List.of(
                new Port(RockMelterBlocks.Variant.ULTIMATE.block(), TransmissionType.ITEM, false),
                new Port(RockMelterBlocks.Variant.ULTIMATE.block(), TransmissionType.FLUID, true),
                new Port(SolidProcessorBlocks.Variant.ULTIMATE_CRYSTALLIZING.block(), TransmissionType.FLUID, false),
                new Port(SolidProcessorBlocks.Variant.ULTIMATE_BREWING.block(), TransmissionType.FLUID, true),
                new Port(AlchemyDeviceBlocks.DIFFUSER.get(), TransmissionType.ITEM, false));
        var pos = new BlockPos(0, 1, 0);
        for (var port : ports) {
            test.setBlock(pos, port.block());
            var tile = (ISideConfiguration) test.getLevel().getBlockEntity(test.absolutePos(pos));
            var config = tile.getConfig().getConfig(port.transmission());
            test.assertTrue(config != null && config.canEject() == port.automaticOutput(),
                    BuiltInRegistries.BLOCK.getKey(port.block()) + " has the wrong automatic output control for " + port.transmission());
        }
        test.succeed();
    }

    @GameTest(template = "phase2")
    public static void aSavedEmptyTransmissionClosesItsFacesWithoutOverridingOtherDefaults(GameTestHelper test) {
        var relative = new BlockPos(1, 1, 1);
        var block = FluidTransposerBlocks.Variant.BASIC.block();
        test.setBlock(relative, block);
        FluidTransposerTile factory = test.getBlockEntity(relative);
        var carried = new ItemStack(block);
        carried.set(MekanismDataComponents.SIDE_CONFIG, AttachedSideConfig.create(Map.of(TransmissionType.ITEM, new ConfigInfo())));
        factory.applyComponentsFromItemStack(carried);

        var items = factory.getConfig().getConfig(TransmissionType.ITEM);
        var power = factory.getConfig().getConfig(TransmissionType.ENERGY);
        for (RelativeSide side : RelativeSide.values()) {
            test.assertTrue(items.getDataType(side) == DataType.NONE, "A saved empty item configuration must close " + side);
            test.assertTrue(power.getDataType(side) == DataType.INPUT, "An unspecified energy configuration must retain the input default on " + side);
        }
        var fluids = factory.getConfig().getConfig(TransmissionType.FLUID);
        test.assertTrue(fluids.getDataType(RelativeSide.BACK) == DataType.INPUT
                        && fluids.getDataType(RelativeSide.RIGHT) == DataType.OUTPUT,
                "An unspecified fluid configuration must retain its default feed and product outlet");
        test.succeed();
    }

    private record Port(Block block, TransmissionType transmission, boolean automaticOutput) {
    }
}
