package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.InductionReclaimerBlocks;
import dev.mekenthalpy.machine.InductionReclaimerTile;
import dev.mekenthalpy.machine.OrganicInfuserBlocks;
import dev.mekenthalpy.machine.OrganicInfuserTile;
import dev.mekenthalpy.machine.RockMelterBlocks;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import dev.mekenthalpy.upgrade.MachineUpgrades.InstallResult;
import java.util.List;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.RelativeSide;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class CatalystReclamationTest {
    private static final BlockPos MACHINE = new BlockPos(1, 1, 1);

    @GameTest(template = "phase2", batch = "catalystReclamation")
    public static void theSurvivalAugmentCraftsAndMultipliesUseChanceOnTheThreeMachineFamilies(GameTestHelper test) {
        var level = test.getLevel();
        var gear = stack("mekenthalpy:constantan_gear");
        var lead = stack("mekanism:ingot_lead");
        var control = stack("mekanism:basic_control_circuit");
        var empty = ItemStack.EMPTY;
        var input = CraftingInput.of(3, 3, List.of(empty, gear, empty, lead, control, lead, empty, gear, empty));
        var crafted = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow()
                .value().assemble(input, level.registryAccess());
        test.assertTrue(crafted.is(EnthalpyItems.CATALYST_RECLAMATION_AUGMENT.get()), "The real default materials must craft the survival augment");

        var machines = List.of(OrganicInfuserBlocks.Variant.ADVANCED.block(), InductionReclaimerBlocks.Variant.ELITE.block(),
                InductionReclaimerBlocks.Variant.ULTIMATE_PULVERIZING.block());
        for (int i = 0; i < machines.size(); i++) {
            var pos = MACHINE.east(i);
            test.setBlock(pos, machines.get(i));
            var tile = test.getBlockEntity(pos);
            test.assertTrue(MachineUpgrades.installAugment(tile, 0, crafted.copy()) == InstallResult.COMPONENT_REQUIRED,
                    "An empty machine must require the existing integral component");
            install(test, tile, crafted.copy());
            var stats = MachineUpgrades.stats(tile);
            test.assertTrue(stats.catalystUseChance(10_000) == 8_000 && stats.catalystUseChance(2_500) == 2_000
                            && stats.catalystUseChance(0) == 0
                            && MachineUpgrades.Stats.catalystEnergyPerTick(24, stats.catalystEnergyMultiplier()) == 30,
                    "The data-defined default multiplies existing use probability and energy by the documented factors");
        }
        test.setBlock(MACHINE.south(), RockMelterBlocks.Variant.MACHINE.block());
        var melter = test.getBlockEntity(MACHINE.south());
        test.assertTrue(MachineUpgrades.installComponent(melter, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack()) == InstallResult.INSTALLED
                        && MachineUpgrades.installAugment(melter, 0, crafted.copy()) == InstallResult.WRONG_MACHINE,
                "An unrelated processing host cannot install the catalyst augment");
        test.succeed();
    }

    @GameTest(template = "phase2", batch = "catalystReclamation", timeoutTicks = 110)
    public static void organicReclamationKeepsThePaidCatalystDecisionAndFeeThroughAnInstaller(GameTestHelper test) {
        test.setBlock(MACHINE, OrganicInfuserBlocks.Variant.MACHINE.block());
        var original = (OrganicInfuserTile) test.getBlockEntity(MACHINE);
        install(test, original, new ItemStack(Items.CYAN_DYE));
        put(test, original, RelativeSide.LEFT, new ItemStack(Items.CARROT));
        put(test, original, RelativeSide.RIGHT, new ItemStack(Items.BONE_MEAL));
        test.assertTrue(original.liquid().insert(new FluidStack(Fluids.WATER, 250), Action.EXECUTE, AutomationType.EXTERNAL).isEmpty(),
                "Supply exactly one recipe volume");
        original.energy().setEnergy(300);
        test.runAfterDelay(13, () -> {
            var saved = original.saveWithoutMetadata(test.getLevel().registryAccess()).getCompound("mekenthalpy_organic_infusing_work");
            var sample = saved.getCompound("sample");
            test.assertTrue(saved.getInt("ticks") == 10 && sample.getInt("catalyst_energy_multiplier") == 12_500
                            && !sample.getBoolean("consume_nutrient") && original.energy().getEnergy() == 0,
                    "The first ten paid ticks must save the configured fee and a deterministic retention result");

            var factory = (OrganicInfuserTile) installBasicFactory(test, original);
            test.assertTrue(MachineUpgrades.removeAugment(factory, 0).is(Items.CYAN_DYE), "Withdraw the actual installed component mid-batch");
            var restored = (OrganicInfuserTile) restore(test, factory);
            var job = restored.saveWithoutMetadata(test.getLevel().registryAccess()).getList("mekenthalpy_organic_infusing_lines", Tag.TAG_COMPOUND).getCompound(0);
            test.assertTrue(job.equals(saved), "The complete paid sample must survive the actual installer, unload and readback");
            restored.energy().setEnergy(30L * 70 - 1);
            test.runAfterDelay(73, () -> {
                test.assertTrue(restored.progressTicks(0) == 79 && restored.energy().getEnergy() == 29
                                && restored.liquid().getFluidAmount() == 250,
                        "A paid batch remains on its original rate after removing the augment");
                restored.energy().setEnergy(30);
                test.runAfterDelay(3, () -> {
                    var harvest = items(test, restored, RelativeSide.FRONT).getStackInSlot(0);
                    test.assertTrue(harvest.is(Items.CARROT) && harvest.getCount() == sample.getInt("harvest")
                                    && items(test, restored, RelativeSide.RIGHT).getStackInSlot(0).is(Items.BONE_MEAL)
                                    && items(test, restored, RelativeSide.LEFT).getStackInSlot(0).isEmpty()
                                    && restored.liquid().isEmpty() && restored.energy().getEnergy() == 0,
                            "Commit only the saved harvest, retain its catalyst and bill the exact final tick");
                    test.succeed();
                });
            });
        });
    }

    @GameTest(template = "phase2", batch = "catalystReclamation", timeoutTicks = 110)
    public static void refractoryAndMillingBatchesEachSettleTheirOwnSavedCatalyst(GameTestHelper test) {
        var inputPlans = List.of(
                new Plan(InductionReclaimerBlocks.Variant.BASIC, new ItemStack(Items.PAPER), new ItemStack(Items.PRISMARINE_SHARD),
                        stack("minecraft:iron_ingot"), 150, 40),
                new Plan(InductionReclaimerBlocks.Variant.PULVERIZER, new ItemStack(Blocks.COPPER_ORE), new ItemStack(Items.FLINT),
                        stack("mekanism:dust_copper"), 110, 80));
        for (int i = 0; i < inputPlans.size(); i++) {
            var plan = inputPlans.get(i);
            var pos = MACHINE.east(i);
            test.setBlock(pos, plan.variant().block());
            var tile = (InductionReclaimerTile) test.getBlockEntity(pos);
            install(test, tile, new ItemStack(Items.CYAN_DYE));
            put(test, tile, RelativeSide.LEFT, plan.scrap());
            put(test, tile, RelativeSide.BACK, plan.catalyst());
            tile.energy().setEnergy(10L * plan.fee());
            test.runAfterDelay(13, () -> {
                var before = mineralSample(test, tile);
                test.assertTrue(tile.progressTicks(0) == 10 && tile.energy().getEnergy() == 0
                                && !before.getBoolean("consume_catalyst") && before.getInt("catalyst_energy_multiplier") == 12_500,
                        "Each machine must store an independent retained catalyst outcome with the new fee");
                test.assertTrue(MachineUpgrades.removeAugment(tile, 0).is(Items.CYAN_DYE), "Remove the fixture before loading its paid work");
                var restored = (InductionReclaimerTile) restore(test, tile);
                test.assertTrue(mineralSample(test, restored).equals(before), "Read the original sample from the actual block entity codec");
                restored.energy().setEnergy((long) (plan.ticks() - 10) * plan.fee());
            });
        }

        var normalPos = MACHINE.south();
        test.setBlock(normalPos, InductionReclaimerBlocks.Variant.MACHINE.block());
        var withoutCatalyst = (InductionReclaimerTile) test.getBlockEntity(normalPos);
        install(test, withoutCatalyst, EnthalpyItems.CATALYST_RECLAMATION_AUGMENT.toStack());
        put(test, withoutCatalyst, RelativeSide.LEFT, new ItemStack(Blocks.GRAVEL));
        withoutCatalyst.energy().setEnergy(6_400);
        test.runAfterDelay(91, () -> {
            for (int i = 0; i < inputPlans.size(); i++) {
                var plan = inputPlans.get(i);
                var tile = (InductionReclaimerTile) test.getBlockEntity(MACHINE.east(i));
                var out = items(test, tile, RelativeSide.FRONT).getStackInSlot(0);
                test.assertTrue(out.is(plan.product().getItem()) && out.getCount() > 0 && tile.energy().getEnergy() == 0 && tile.progressTicks(0) == 0
                                && ItemStack.matches(items(test, tile, RelativeSide.BACK).getStackInSlot(0), plan.catalyst())
                                && items(test, tile, RelativeSide.LEFT).getStackInSlot(0).isEmpty(),
                        "Each sample must finish on the original fee and release its retained catalyst");
            }
            test.assertTrue(items(test, withoutCatalyst, RelativeSide.FRONT).getStackInSlot(0).is(Items.FLINT)
                            && withoutCatalyst.energy().getEnergy() == 0,
                    "An uncatalyzed recipe still bills its published native fee while the augment is installed");
            LogUtils.getLogger().info("MKE_CATALYST_RECLAMATION_QA: mineral and milling paid fees settled independently with retained catalysts");
            test.succeed();
        });
    }

    private static CompoundTag mineralSample(GameTestHelper test, InductionReclaimerTile tile) {
        var saved = tile.saveWithoutMetadata(test.getLevel().registryAccess());
        var work = tile.lineCount() == 1 ? saved.getCompound("mekenthalpy_metal_reclaiming_work")
                : saved.getList("mekenthalpy_metal_reclaiming_lines", Tag.TAG_COMPOUND).getCompound(0);
        return work.getCompound("mineral");
    }

    private static void install(GameTestHelper test, BlockEntity tile, ItemStack augment) {
        test.assertTrue(MachineUpgrades.installComponent(tile, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack()) == InstallResult.INSTALLED
                        && MachineUpgrades.installAugment(tile, 0, augment) == InstallResult.INSTALLED,
                "Install the real integral and the data-defined catalyst part into socket zero");
    }

    private static BlockEntity installBasicFactory(GameTestHelper test, TileEntityMekanism tile) {
        var level = test.getLevel();
        var player = InnovationEquipmentTest.player(test);
        var pos = tile.getBlockPos();
        var installer = MekanismItems.BASIC_TIER_INSTALLER.asStack();
        try {
            player.setPos(pos.getX() + .5, pos.getY() + 1, pos.getZ() + 1.25);
            player.setItemInHand(InteractionHand.MAIN_HAND, installer);
            var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
            test.assertTrue(installer.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction() && tile.isRemoved(),
                    "Use the actual MEK factory installation path");
            return level.getBlockEntity(pos);
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
    }

    private static BlockEntity restore(GameTestHelper test, TileEntityMekanism tile) {
        var level = test.getLevel();
        var snapshot = tile.saveWithFullMetadata(level.registryAccess());
        var restored = BlockEntity.loadStatic(tile.getBlockPos(), tile.getBlockState(), snapshot, level.registryAccess());
        level.setBlockEntity(restored);
        return restored;
    }

    private static void put(GameTestHelper test, TileEntityMekanism tile, RelativeSide side, ItemStack stack) {
        test.assertTrue(items(test, tile, side).insertItem(0, stack, false).isEmpty(), "Feed the real side " + side);
    }

    private static IItemHandler items(GameTestHelper test, TileEntityMekanism tile, RelativeSide side) {
        var port = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, tile.getBlockPos(), side.getDirection(tile.getDirection()));
        test.assertTrue(port != null, "Expected a real machine port " + side);
        return port;
    }

    private static ItemStack stack(String name) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(name)).orElseThrow());
    }

    private record Plan(InductionReclaimerBlocks.Variant variant, ItemStack scrap, ItemStack catalyst, ItemStack product, int fee, int ticks) {
    }
}
