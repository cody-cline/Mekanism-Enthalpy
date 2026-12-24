package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.machine.SolidProcessorBlocks;
import dev.mekenthalpy.machine.SolidProcessorTile;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.RelativeSide;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

@GameTestHolder("mekenthalpyforgeboundqa")
@PrefixGameTestTemplate(false)
public final class ForgeboundImmersiveCastingTest {
    private static final String CROSS = "mekenthalpy:integration/forgebound_immersiveengineering/";
    private static final String ROD_MOLD = "immersiveengineering:mold_rod";

    @GameTest(template = "phase2", batch = "forgeboundImmersiveCasting", timeoutTicks = 70)
    public static void theImmersiveRodMoldPressesSteelFromAllInstalledProviders(GameTestHelper test) {
        var level = test.getLevel();
        boolean enabled = ModList.get().isLoaded("immersiveengineering");
        String recipe = "mekenthalpy:integration/immersiveengineering/press/rod/steel";
        test.assertTrue(level.getRecipeManager().byKey(id(recipe)).isPresent() == enabled, "The steel pressing route must follow IE availability");
        for (String remelting : List.of("remelting/aluminum_rod", "remelting/iron_rod")) {
            test.assertTrue(level.getRecipeManager().byKey(id(CROSS + remelting)).isPresent() == (enabled && ModList.get().isLoaded("forgebound")),
                    "The foreign serializer must require both providers: " + remelting);
        }
        if (!enabled) {
            test.succeed();
            return;
        }
        var charges = new ArrayList<>(List.of("mekanism:ingot_steel", "immersiveengineering:ingot_steel"));
        if (ModList.get().isLoaded("forgebound_metallurgy")) {
            charges.add("forgebound_metallurgy:steel_ingot");
        }
        var origin = origin(test, 214);
        var machines = new ArrayList<SolidProcessorTile>();
        for (int i = 0; i < charges.size(); i++) {
            var pos = origin.east(3 * i);
            level.setBlockAndUpdate(pos, SolidProcessorBlocks.Variant.PRESS.block().defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
            var tile = (SolidProcessorTile) level.getBlockEntity(pos);
            test.assertTrue(itemPort(test, pos, RelativeSide.LEFT.getDirection(Direction.NORTH)).insertItem(0, stack(charges.get(i), 1), false).isEmpty()
                            && itemPort(test, pos, RelativeSide.RIGHT.getDirection(Direction.NORTH)).insertItem(0, stack(ROD_MOLD, 1), false).isEmpty(),
                    "Load one actual steel ingot and the original rod mold: " + charges.get(i));
            tile.energy().setEnergy(1_600);
            machines.add(tile);
        }
        test.runAfterDelay(48, () -> {
            for (var tile : machines) {
                var pos = tile.getBlockPos();
                test.assertTrue(ItemStack.matches(itemPort(test, pos, Direction.NORTH).getStackInSlot(0), stack("immersiveengineering:stick_steel", 2))
                                && ItemStack.matches(itemPort(test, pos, RelativeSide.RIGHT.getDirection(Direction.NORTH)).getStackInSlot(0), stack(ROD_MOLD, 1))
                                && itemPort(test, pos, RelativeSide.LEFT.getDirection(Direction.NORTH)).getStackInSlot(0).isEmpty()
                                && tile.energy().getEnergy() == 0,
                        "Pressing must consume one steel ingot and exactly 1,600 J while retaining its tool");
            }
            LogUtils.getLogger().info("MKE_FORGEBOUND_IE_QA: steel rods pressed with the actual IE tool and {} steel providers", machines.size());
            test.succeed();
        });
    }

    private static BlockPos origin(GameTestHelper test, int height) {
        var base = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(base);
        return new BlockPos(chunk.getMinBlockX() + 2, base.getY() + height, chunk.getMinBlockZ() + 6);
    }

    private static IItemHandler itemPort(GameTestHelper test, BlockPos pos, Direction side) {
        var port = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, pos, side);
        test.assertTrue(port != null, "Expected the actual item capability at " + pos);
        return port;
    }

    private static ItemStack stack(String item, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(id(item)).orElseThrow(), count);
    }

    private static ResourceLocation id(String value) {
        return ResourceLocation.parse(value);
    }
}
