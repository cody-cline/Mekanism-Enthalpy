package dev.mekenthalpy.tests;

import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.List;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpyindustryqa")
@PrefixGameTestTemplate(false)
public final class IndustryIntegrationTest {
    private static BlockPos pos(GameTestHelper t) { return t.absolutePos(new BlockPos(1, 2, 1)).above(7); }
    private static void fit(GameTestHelper t, TileEntityMekanism tile, ItemStack part) {
        t.assertTrue(MachineUpgrades.installComponent(tile, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack(MachineUpgrades.lanes(tile)))
              == MachineUpgrades.InstallResult.INSTALLED, "Install integral " + tile.getBlockState());
        var result = MachineUpgrades.installAugment(tile, 0, part);
        t.assertTrue(result == MachineUpgrades.InstallResult.INSTALLED, "Specialization " + part + " " + result);
    }

    private static void tick(GameTestHelper t, TileEntityMekanism tile, int times) {
        for (int i = 0; i < times; i++) TileEntityMekanism.tickServer(t.getLevel(), tile.getBlockPos(), tile.getBlockState(), tile);
    }

    private static TileEntityMekanism restore(GameTestHelper t, TileEntityMekanism tile) {
        var level = t.getLevel();
        var saved = tile.saveWithFullMetadata(level.registryAccess());
        var next = (TileEntityMekanism) BlockEntity.loadStatic(tile.getBlockPos(), tile.getBlockState(), saved, level.registryAccess());
        level.setBlockEntity(next);
        return next;
    }

    @GameTest(template = "phase2", batch = "materialConverterRemoval")
    public static void retiredConvertersAreNotRegistered(GameTestHelper t) {
        for (String path : List.of("material_converter", "material_lexicon")) {
            var id = ResourceLocation.fromNamespaceAndPath("mekenthalpy", path);
            t.assertTrue(!net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(id)
                  && !net.minecraft.core.registries.BuiltInRegistries.BLOCK.containsKey(id)
                  && !net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE.containsKey(id)
                  && t.getLevel().getRecipeManager().byKey(id).isEmpty(), "Retired converter " + id);
        }
        t.succeed();
    }
}
