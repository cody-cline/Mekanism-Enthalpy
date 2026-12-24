package dev.mekenthalpy.tests;

import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.function.Consumer;
import mekanism.api.Upgrade;
import mekanism.api.security.SecurityMode;
import mekanism.common.content.blocktype.FactoryType;
import mekanism.common.inventory.container.tile.MekanismTileContainer;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tier.FactoryTier;
import mekanism.common.tile.TileEntityBoundingBlock;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Sneaking and using a part on a machine installs it. */
@GameTestHolder("mekenthalpyspeedqa")
@PrefixGameTestTemplate(false)
public final class HandInstallTest {
    private static final BlockPos POS = new BlockPos(1, 1, 1);

    @GameTest(template = "phase2", batch = "handInstallSingle")
    public static void sneakUseFillsASingleMachine(GameTestHelper test) {
        with(test, player -> {
            var machine = place(test, MekanismBlocks.ENERGIZED_SMELTER.get());
            var coil = EnthalpyItems.ENERGY_COIL_AUGMENT.toStack();
            use(test, player, POS, coil, true);
            test.assertTrue(coil.getCount() == 1 && MachineUpgrades.augment(machine, 0).isEmpty(), "An augment needs its component first");

            var component = EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack(2);
            use(test, player, POS, component, false);
            test.assertTrue(component.getCount() == 2 && player.containerMenu instanceof MekanismTileContainer<?>, "Without sneaking the machine opens");
            player.closeContainer();
            use(test, player, POS, component, true);
            test.assertTrue(component.getCount() == 1 && MachineUpgrades.component(machine).getCount() == 1
                    && !(player.containerMenu instanceof MekanismTileContainer<?>), "One component goes in and nothing opens");
            use(test, player, POS, component, true);
            test.assertTrue(component.getCount() == 1, "A second component stays in the hand");

            use(test, player, POS, coil, true);
            test.assertTrue(coil.isEmpty() && !MachineUpgrades.augment(machine, 0).isEmpty(), "The augment goes in");

            var amplifiers = EnthalpyItems.MACHINE_SPEED_AUGMENT.toStack(5);
            for (int i = 0; i < 4; i++) use(test, player, POS, amplifiers, true);
            test.assertTrue(amplifiers.getCount() == 2 && MachineUpgrades.speed(machine) == 8, "Three amplifiers go in, not " + (5 - amplifiers.getCount()) + ", for x" + MachineUpgrades.speed(machine));

            var energy = new ItemStack(MekanismItems.ENERGY_UPGRADE.get(), 3);
            use(test, player, POS, energy, true);
            test.assertTrue(energy.isEmpty() && machine.getComponent().getUpgrades(Upgrade.ENERGY) == 3, "Mekanism's own upgrades still go in this way");
        });
    }

    @GameTest(template = "phase2", batch = "handInstallFactory")
    public static void sneakUseFillsAFactory(GameTestHelper test) {
        with(test, player -> {
            var factory = place(test, MekanismBlocks.getFactory(FactoryTier.ULTIMATE, FactoryType.SMELTING).get());
            var component = EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack(12);
            use(test, player, POS, component, true);
            test.assertTrue(component.getCount() == 3 && MachineUpgrades.component(factory).getCount() == 9, "One click fills the factory");

            player.setGameMode(GameType.CREATIVE);
            var amplifiers = EnthalpyItems.MACHINE_SPEED_AUGMENT.toStack(9);
            use(test, player, POS, amplifiers, true);
            test.assertTrue(amplifiers.getCount() == 9 && MachineUpgrades.speedAmplifier(factory, 0).getCount() == 9, "Creative mode keeps the stack");
        });
    }

    @GameTest(template = "phase2", batch = "handInstallMiner")
    public static void sneakUseReachesAMinerThroughItsOuterBlocks(GameTestHelper test) {
        with(test, player -> {
            var miner = place(test, MekanismBlocks.DIGITAL_MINER.get());
            var side = POS.above();
            test.setBlock(side, MekanismBlocks.BOUNDING_BLOCK.get());
            ((TileEntityBoundingBlock) test.getBlockEntity(side)).setMainLocation(miner.getBlockPos(), false);
            var component = EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack();
            use(test, player, side, component, true);
            test.assertTrue(component.isEmpty() && !MachineUpgrades.component(miner).isEmpty(), "The outer block passes the part on");

            var blank = EnthalpyItems.VEIN_RESONATOR.toStack();
            use(test, player, POS, blank, true);
            test.assertTrue(blank.getCount() == 1 && MachineUpgrades.augment(miner, 0).isEmpty(), "Sneak-use still binds a blank resonator");
            test.setBlock(side, Blocks.AIR);
        });
    }

    @GameTest(template = "phase2", batch = "handInstallPrivate")
    public static void sneakUseRespectsAPrivateMachine(GameTestHelper test) {
        with(test, visitor -> {
            var owner = InnovationEquipmentTest.player(test);
            var machine = place(test, MekanismBlocks.ENERGIZED_SMELTER.get());
            machine.setOwnerUUID(owner.getUUID());
            machine.getSecurity().setMode(SecurityMode.PRIVATE);
            var component = EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack();
            use(test, visitor, POS, component, true);
            test.assertTrue(component.getCount() == 1 && MachineUpgrades.component(machine).isEmpty(), "A stranger cannot install parts");
            test.getLevel().getServer().getPlayerList().remove(owner);
        });
    }

    private static void with(GameTestHelper test, Consumer<ServerPlayer> steps) {
        var player = InnovationEquipmentTest.player(test);
        try {
            steps.accept(player);
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static TileEntityMekanism place(GameTestHelper test, Block block) {
        test.setBlock(POS, Blocks.AIR);
        test.setBlock(POS, block);
        return test.getBlockEntity(POS);
    }

    private static void use(GameTestHelper test, ServerPlayer player, BlockPos where, ItemStack stack, boolean sneaking) {
        var pos = test.absolutePos(where);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        player.setShiftKeyDown(sneaking);
        player.gameMode.useItemOn(player, test.getLevel(), stack, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0.5, 0), Direction.UP, pos, false));
        player.setShiftKeyDown(false);
    }
}
