package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.item.innovation.InnovationItems;
import dev.mekenthalpy.item.innovation.PortableMagnetItem;
import dev.mekenthalpy.machine.OrganicInfuserBlocks;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import dev.mekenthalpy.upgrade.MachineUpgrades.InstallResult;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpyboostqa")
@PrefixGameTestTemplate(false)
public final class RepeatedAugmentTest {
    @GameTest(template = "phase2", batch = "repeatedAugments")
    public static void repeatedProcessingEffectsAccumulate(GameTestHelper test) {
        var process = new BlockPos(0, 1, 0);
        test.setBlock(process, OrganicInfuserBlocks.BLOCK.get());
        BlockEntity infuser = test.getBlockEntity(process);
        test.assertTrue(MachineUpgrades.installComponent(infuser, EnthalpyItems.DRAGONSTEEL_INTEGRAL_COMPONENT.toStack()) == InstallResult.INSTALLED,
                "Install the four-slot integral component");
        for (int slot = 0; slot < 2; slot++) {
            fit(test, infuser, slot, EnthalpyItems.BYPRODUCT_ENRICHMENT_AUGMENT.toStack());
            fit(test, infuser, slot + 2, EnthalpyItems.CATALYST_RECLAMATION_AUGMENT.toStack());
        }
        var processing = MachineUpgrades.stats(infuser);
        test.assertTrue(processing.enrichmentChance().apply(5_000) == 6_500 && processing.enrichmentEnergyMultiplier() == 15_625
                        && processing.catalystUseChance(5000) == 3200
                        && processing.catalystEnergyMultiplier() == 15625, "Both probability and charge must apply separately for every copy");
        test.succeed();
    }

    @GameTest(template = "phase2", batch = "repeatedAugments")
    public static void portableAugmentsMixAndSurviveItemReadback(GameTestHelper test) {
        var level = test.getLevel();
        var magnet = InnovationItems.MAGNET.toStack();
        var tool = InnovationItems.MAGNET.get();
        test.assertTrue(tool.installIntegral(level, magnet, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack()) == InstallResult.INSTALLED,
                "Fit an integral to the portable magnet");
        for (int slot = 0; slot < 2; slot++) {
            test.assertTrue(MachineUpgrades.installEquipmentAugment(level, magnet, slot, EnthalpyItems.RADIAL_ENHANCEMENT_AUGMENT.toStack())
                            == InstallResult.INSTALLED, "Both copies must fit into distinct portable sockets");
        }
        test.assertTrue(MachineUpgrades.installEquipmentAugment(level, magnet, 2, EnthalpyItems.ENERGY_COIL_AUGMENT.toStack())
                        == InstallResult.INSTALLED && MachineUpgrades.installEquipmentAugment(level, magnet, 3,
                                EnthalpyItems.RADIAL_ENHANCEMENT_AUGMENT.toStack()) == InstallResult.INVALID_SLOT,
                "A portable tool must hold three augments alongside its component");
        var loaded = InnovationEquipmentTest.reload(test, magnet);
        test.assertTrue(tool.augmentPart(loaded, 1).is(EnthalpyItems.RADIAL_ENHANCEMENT_AUGMENT.get())
                        && tool.augmentPart(loaded, 2).is(EnthalpyItems.ENERGY_COIL_AUGMENT.get())
                        && loaded.getCapability(Capabilities.EnergyStorage.ITEM).getMaxEnergyStored() == 400_000,
                "The added slots must be carried by the item through save and readback");
        InnovationEquipmentTest.fill(loaded, PortableMagnetItem.COST);
        var player = InnovationEquipmentTest.player(test);
        var place = Vec3.atCenterOf(test.absolutePos(new BlockPos(1, 1, 1)).above(133));
        player.setPos(place);
        test.runAfterDelay(5 - level.getGameTime() % 5, () -> {
            try {
                InnovationEquipmentTest.activate(player, loaded);
                var near = new ItemEntity(level, place.x + 8.25, place.y, place.z, new ItemStack(Items.IRON_INGOT));
                var far = new ItemEntity(level, place.x + 9.5, place.y, place.z, new ItemStack(Items.GOLD_INGOT));
                for (var drop : List.of(near, far)) {
                    drop.setDeltaMovement(Vec3.ZERO);
                    level.addFreshEntity(drop);
                }
                tool.inventoryTick(loaded, level, player, 0, true);
                test.assertTrue(near.getDeltaMovement().x < 0 && far.getDeltaMovement().equals(Vec3.ZERO)
                                && InnovationEquipmentTest.energy(loaded) == 0,
                        "Both range augments must apply to the one paid pull");
                near.discard();
                far.discard();
                test.assertTrue(tool.removeAugment(loaded, 1) && tool.augmentPart(loaded, 1).isEmpty()
                                && !tool.augmentPart(loaded, 0).isEmpty() && !tool.augmentPart(loaded, 2).isEmpty(),
                        "Removing a middle socket must leave the other saved parts installed");
                LogUtils.getLogger().info("MKE_REPEATED_PORTABLE_OK nine-block reach and 25 FE");
                test.succeed();
            } finally {
                level.getServer().getPlayerList().remove(player);
            }
        });
    }

    private static void fit(GameTestHelper test, BlockEntity tile, int slot, ItemStack part) {
        test.assertTrue(MachineUpgrades.installAugment(tile, slot, part) == InstallResult.INSTALLED && part.isEmpty(),
                "Consume exactly one valid augment for slot " + slot);
    }
}
