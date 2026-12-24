package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.machine.FluidTransposerBlocks;
import dev.mekenthalpy.machine.FluidTransposerTile;
import dev.mekenthalpy.machine.InductionReclaimerBlocks;
import dev.mekenthalpy.machine.OrganicInfuserBlocks;
import dev.mekenthalpy.machine.OrganicInfuserTile;
import dev.mekenthalpy.machine.RockMelterBlocks;
import dev.mekenthalpy.machine.SolidProcessorBlocks;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import mekanism.common.content.blocktype.FactoryType;
import mekanism.common.inventory.slot.InputInventorySlot;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismChemicals;
import mekanism.common.tier.FactoryTier;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Adds and removes amplifiers while machines are busy. The item in progress has to follow at once and keep its finished share. */
@GameTestHolder("mekenthalpyboostqa")
@PrefixGameTestTemplate(false)
public final class SpeedChangeTest {
    private static final double SPEED = 4;
    private static final double PRICE = SPEED * 1.1 * 1.1 * 1.1;
    private static final int FASTER_AT = 20;
    private static final int SLOWER_AT = 6;

    private record Case(String name, Block block, Consumer<TileEntityMekanism> feed, Predicate<TileEntityMekanism> done) {
    }

    private static final class Run {
        private final TileEntityMekanism tile;
        private final Case machine;
        private int ticks;
        private int finished;
        private long energy, charge;

        private Run(TileEntityMekanism tile, Case machine) {
            this.tile = tile;
            this.machine = machine;
            refill();
        }

        private void refill() {
            charge = 0;
            for (var buffer : tile.getEnergyContainers(null)) {
                buffer.setEnergy(buffer.getMaxEnergy());
                charge += buffer.getEnergy();
            }
        }

        private void tick() {
            ticks++;
            energy += charge;
            for (var buffer : tile.getEnergyContainers(null)) energy -= buffer.getEnergy();
            if (finished == 0 && machine.done.test(tile)) finished = ticks;
            refill();
        }
    }

    @GameTest(template = "phase2", batch = "speedChange", timeoutTicks = 700)
    public static void workInProgressFollowsNewPartsAtOnce(GameTestHelper test) {
        Predicate<TileEntityMekanism> inputsUsed = tile -> inputs(tile).stream().allMatch(slot -> slot.isEmpty());
        var cases = List.of(
                new Case("smelter", MekanismBlocks.ENERGIZED_SMELTER.get(), tile -> give(tile, Items.RAW_IRON), inputsUsed),
                new Case("factory", MekanismBlocks.getFactory(FactoryTier.ELITE, FactoryType.CRUSHING).get(), tile -> give(tile, Items.COBBLESTONE), inputsUsed),
                new Case("infuser", MekanismBlocks.METALLURGIC_INFUSER.get(), tile -> {
                    give(tile, Items.IRON_INGOT);
                    tile.getChemicalTanks(null).getFirst().setStackUnchecked(MekanismChemicals.CARBON.asStack(1_000));
                }, inputsUsed),
                new Case("centrifuge", SolidProcessorBlocks.Variant.CENTRIFUGE.block(), tile -> set(tile, 0, Items.PACKED_MUD), tile -> empty(tile, 0)),
                new Case("linked centrifuge", SolidProcessorBlocks.Variant.CENTRIFUGE.block(), tile -> {
                    MachineUpgrades.installMachinePart(tile, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack(), -1);
                    var cycle = EnthalpyItems.CYCLICAL_PROCESSING_AUGMENT.toStack();
                    if (MachineUpgrades.installMachinePart(tile, cycle, -1) != MachineUpgrades.InstallResult.INSTALLED) throw new IllegalStateException("No cycle");
                    set(tile, 0, Items.MUDDY_MANGROVE_ROOTS);
                }, tile -> empty(tile, 0)),
                new Case("rock melter", RockMelterBlocks.Variant.MACHINE.block(), tile -> set(tile, 1, Items.NETHERRACK), tile -> empty(tile, 1)),
                new Case("transposer", FluidTransposerBlocks.BLOCK.get(), tile -> {
                    set(tile, 0, Items.BUCKET);
                    ((FluidTransposerTile) tile).inputTank(0).setStack(new FluidStack(Fluids.WATER, 1_000));
                }, tile -> empty(tile, 0)),
                new Case("reclaimer", InductionReclaimerBlocks.BLOCK.get(), tile -> {
                    set(tile, 0, Items.IRON_PICKAXE);
                    set(tile, 1, Items.SAND);
                }, tile -> empty(tile, 0)),
                new Case("grower", OrganicInfuserBlocks.BLOCK.get(), tile -> {
                    set(tile, 0, Items.WHEAT_SEEDS);
                    ((OrganicInfuserTile) tile).liquid().setStack(new FluidStack(Fluids.WATER, 1_000));
                }, tile -> ((OrganicInfuserTile) tile).liquid().getFluidAmount() < 1_000));

        var runs = new ArrayList<Run[]>();
        for (int i = 0; i < cases.size(); i++) {
            var machine = cases.get(i);
            var row = new Run[] {place(test, new BlockPos(0, i + 1, 0), machine), place(test, new BlockPos(2, i + 1, 2), machine),
                    place(test, new BlockPos(2, i + 1, 0), machine)};
            amplify(test, row[2]);
            row[2].refill();
            runs.add(row);
        }
        test.onEachTick(() -> {
            for (var row : runs) {
                for (var run : row) run.tick();
                if (row[1].ticks == FASTER_AT) amplify(test, row[1]);
                if (row[2].ticks == SLOWER_AT) {
                    for (int slot = 0; slot < MachineUpgrades.SPEED_SOCKETS; slot++) MachineUpgrades.removeSpeed(row[2].tile, slot);
                }
                for (var run : row) run.refill();
            }
        });
        test.runAfterDelay(620, () -> {
            var wrong = new ArrayList<String>();
            for (int i = 0; i < cases.size(); i++) {
                var row = runs.get(i);
                double whole = row[0].finished;
                double energy = row[0].energy;
                double faster = FASTER_AT + (whole - FASTER_AT) / SPEED;
                double slower = SLOWER_AT + whole - SLOWER_AT * SPEED;
                double fasterCost = (FASTER_AT + PRICE * (whole - FASTER_AT)) / whole;
                double slowerCost = (SLOWER_AT * SPEED * PRICE + whole - SLOWER_AT * SPEED) / whole;
                // Two ticks at the high speed. Taking the parts out one by one rounds down three times.
                double slack = 2 * SPEED * PRICE / whole;
                var line = "%s takes %d ticks; sped up %d (expected %.1f) for x%.2f (x%.2f) energy; slowed down %d (%.1f) for x%.2f (x%.2f)".formatted(
                        cases.get(i).name, row[0].finished, row[1].finished, faster, row[1].energy / energy, fasterCost,
                        row[2].finished, slower, row[2].energy / energy, slowerCost);
                LogUtils.getLogger().info("MKE_SPEED_CHANGE {}", line);
                if (whole <= FASTER_AT + SPEED || Math.abs(row[1].finished - faster) > 2.5 || Math.abs(row[2].finished - slower) > 3 * SPEED
                        || Math.abs(row[1].energy / energy - fasterCost) > slack || Math.abs(row[2].energy / energy - slowerCost) > slack) {
                    wrong.add(line);
                }
                for (var run : row) test.getLevel().setBlockAndUpdate(run.tile.getBlockPos(), Blocks.AIR.defaultBlockState());
            }
            test.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
            test.succeed();
        });
    }

    private static Run place(GameTestHelper test, BlockPos pos, Case machine) {
        test.setBlock(pos, machine.block);
        TileEntityMekanism tile = test.getBlockEntity(pos);
        machine.feed.accept(tile);
        return new Run(tile, machine);
    }

    private static void amplify(GameTestHelper test, Run run) {
        double before = MachineUpgrades.speed(run.tile);
        for (int slot = 0; slot < MachineUpgrades.SPEED_SOCKETS; slot++) {
            AddonPowerTest.amplify(test, run.tile, slot, EnthalpyItems.MACHINE_SPEED_AUGMENT.toStack(MachineUpgrades.lanes(run.tile)));
        }
        test.assertTrue(Math.abs(MachineUpgrades.speed(run.tile) - before * SPEED) < 1e-6, run.machine.name + " must become four times as fast");
    }

    private static List<InputInventorySlot> inputs(TileEntityMekanism tile) {
        return tile.getInventorySlots(null).stream().filter(InputInventorySlot.class::isInstance).map(InputInventorySlot.class::cast).toList();
    }

    private static void give(TileEntityMekanism tile, Item item) {
        inputs(tile).forEach(slot -> slot.setStack(new ItemStack(item)));
    }

    private static void set(TileEntityMekanism tile, int slot, Item item) {
        tile.getInventorySlots(null).get(slot).setStack(new ItemStack(item));
    }

    private static boolean empty(TileEntityMekanism tile, int slot) {
        return tile.getInventorySlots(null).get(slot).isEmpty();
    }
}
