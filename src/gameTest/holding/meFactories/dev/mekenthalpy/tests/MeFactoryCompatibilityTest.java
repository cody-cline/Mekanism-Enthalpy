package dev.mekenthalpy.tests;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import com.beipuo.mekenergistics.blockentity.api.MeAeMachine;
import com.beipuo.mekenergistics.item.MeTierInstallerItem;
import dev.mekenthalpy.integration.mekanism.MekanismMachineSupport;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.List;
import mekanism.common.capabilities.energy.MachineEnergyContainer;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpyholdingqa")
@PrefixGameTestTemplate(false)
public final class MeFactoryCompatibilityTest {
    private static final BlockPos POS = new BlockPos(1, 1, 1);

    @GameTest(template = "phase2", batch = "meFactories")
    public static void meFactoryRulesAndBuffers(GameTestHelper test) {
        int covered = 0;
        for (String tier : List.of("basic", "advanced", "elite", "ultimate", "absolute", "supreme", "cosmic", "infinite")) {
            for (String family : List.of("smelting", "crushing", "enriching", "combining", "compressing", "purifying", "injecting", "infusing", "sawing")) {
                var id = ResourceLocation.parse("mekenergistics:me_" + tier + "_" + family + "_factory");
                var block = BuiltInRegistries.BLOCK.getOptional(id);
                if (block.isEmpty()) continue;
                test.setBlock(POS, block.get());
                TileEntityMekanism tile = test.getBlockEntity(POS);
                var energy = (MachineEnergyContainer<?>) MekanismMachineSupport.energy(tile);
                long capacity = energy.getMaxEnergy();
                long cost = energy.getEnergyPerTick();
                install(test, tile);
                test.assertTrue(energy.getMaxEnergy() > capacity && energy.getEnergyPerTick() > cost, "ME buffer unchanged " + id);
                test.assertTrue(MachineUpgrades.removeAugment(tile, 0).is(EnthalpyItems.MACHINE_SPEED_AUGMENT.get())
                        && MachineUpgrades.removeComponent(tile).is(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.get())
                        && energy.getMaxEnergy() == capacity && energy.getEnergyPerTick() == cost, "Removal failed " + id);
                covered++;
            }
        }
        test.assertTrue(covered >= 36, "Expected all standard ME factory variants");
        test.succeed();
    }

    private static void install(GameTestHelper test, TileEntityMekanism tile) {
        test.assertTrue(MekanismMachineSupport.supports(tile) && MachineUpgrades.canInstall(tile)
                && MachineUpgrades.installComponent(tile, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack()) == MachineUpgrades.InstallResult.INSTALLED
                && MachineUpgrades.installAugment(tile, 0, EnthalpyItems.MACHINE_SPEED_AUGMENT.toStack()) == MachineUpgrades.InstallResult.INSTALLED
                && MachineUpgrades.stats(tile).activeAugmentMask() == 1, "ME machine cannot equip parts " + tile.getBlockState());
    }

    @GameTest(template = "phase2", batch = "meFactories")
    public static void conversionAndTierUpgradesRetainPartsAndPattern(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(POS);
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2.5);
        player.setShiftKeyDown(true);
        test.setBlock(POS, BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("mekanism:basic_smelting_factory")).orElseThrow());
        TileEntityMekanism tile = test.getBlockEntity(POS);
        install(test, tile);
        var pattern = PatternDetailsHelper.encodeProcessingPattern(List.of(new GenericStack(AEItemKey.of(Items.RAW_IRON), 1)),
                List.of(new GenericStack(AEItemKey.of(Items.IRON_INGOT), 1)));
        boolean converting = true;
        for (String id : List.of("mekenergistics:me_factory_installer", "mekanism:advanced_tier_installer",
                "mekanism:elite_tier_installer", "mekanism:ultimate_tier_installer", "mekanism_extras:absolute_tier_installer",
                "mekanism_extras:supreme_tier_installer", "mekanism_extras:cosmic_tier_installer", "mekanism_extras:infinite_tier_installer")) {
            var item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id));
            if (item.isEmpty() && id.startsWith("mekanism_extras:")) continue;
            var energy = MekanismMachineSupport.energy(tile);
            long stored = energy.getMaxEnergy() - 10;
            energy.setEnergy(stored);
            var tool = item.orElseThrow().getDefaultInstance();
            player.setItemInHand(InteractionHand.MAIN_HAND, tool);
            var result = MeTierInstallerItem.tryInstall(tool, level, pos, player);
            TileEntityMekanism next = test.getBlockEntity(POS);
            test.assertTrue(result.consumesAction() && tool.isEmpty() && next != tile && next instanceof MeAeMachine, "Upgrade failed " + id);
            var slots = ((MeAeMachine) next).getPatternSlots();
            if (converting) {
                slots.getFirst().setStack(pattern.copy());
                converting = false;
            }
            test.assertTrue(ItemStack.matches(pattern, slots.getFirst().getStack()) && slots.stream().filter(slot -> !slot.isEmpty()).count() == 1
                    && MachineUpgrades.component(next).is(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.get())
                    && MachineUpgrades.augment(next, 0).is(EnthalpyItems.MACHINE_SPEED_AUGMENT.get())
                    && MekanismMachineSupport.energy(next).getEnergy() == stored, "Lost ME upgrade data " + id);
            tile = next;
        }
        test.succeed();
    }
}
