package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.menu.MachineAugmentControl;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import mekanism.api.Upgrade;
import mekanism.common.block.interfaces.IHasTileEntity;
import mekanism.common.content.blocktype.FactoryType;
import mekanism.common.inventory.container.tile.MekanismTileContainer;
import mekanism.common.network.to_client.PacketUpdateTile;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tier.FactoryTier;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class UpgradeWindowTest {
    private static final BlockPos POS = new BlockPos(1, 1, 1);

    @GameTest(template = "phase2", batch = "upgradeWindowBrokenSingle")
    public static void breakingAnOpenSingleMachineKeepsTheServerRunning(GameTestHelper test) {
        breakWhileOpen(test, MekanismBlocks.CRUSHER.get());
    }

    @GameTest(template = "phase2", batch = "upgradeWindowBrokenFactory")
    public static void breakingAnOpenFactoryKeepsTheServerRunning(GameTestHelper test) {
        breakWhileOpen(test, MekanismBlocks.getFactory(FactoryTier.ULTIMATE, FactoryType.CRUSHING).get());
    }

    @GameTest(template = "phase2", batch = "upgradeWindowBrokenEnthalpy")
    public static void breakingAnOpenEnthalpyMachineKeepsTheServerRunning(GameTestHelper test) {
        breakWhileOpen(test, BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("mekenthalpy", "rock_melter")));
    }

    /** The player's tick synchronizes the menu before it notices that the machine is gone. */
    private static void breakWhileOpen(GameTestHelper test, Block block) {
        var player = InnovationEquipmentTest.player(test);
        try {
            var machine = place(test, block);
            MachineUpgrades.installMachinePart(machine, EnthalpyItems.RESONANT_INTEGRAL_COMPONENT.toStack(), -1);
            var menu = open(test, player, machine);
            menu.broadcastChanges();
            test.getLevel().destroyBlock(machine.getBlockPos(), false);
            test.assertTrue(machine.isRemoved() && player.containerMenu == menu, "The menu is still open on a removed machine");
            menu.broadcastChanges();
            test.assertTrue(!menu.stillValid(player), "The next check closes the menu");
            test.succeed();
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "phase2", batch = "upgradeWindowTake")
    public static void shiftClickTakesWhatFitsAndTwoPlayersNeverDuplicateAPart(GameTestHelper test) {
        var first = InnovationEquipmentTest.player(test);
        var second = InnovationEquipmentTest.player(test);
        try {
            var machine = place(test, MekanismBlocks.getFactory(FactoryTier.ULTIMATE, FactoryType.CRUSHING).get());
            Item amplifier = EnthalpyItems.TWINITE_FLUX_LINKAGE_AMPLIFIER.get();
            MachineUpgrades.installMachinePart(machine, EnthalpyItems.RESONANT_INTEGRAL_COMPONENT.toStack(9), -1);
            MachineUpgrades.installMachinePart(machine, new ItemStack(amplifier, 9), -1);
            machine.getComponent().addUpgrades(Upgrade.ENERGY, 5);
            var firstMenu = open(test, first, machine);
            var secondMenu = open(test, second, machine);

            for (int slot = 0; slot < 36; slot++) first.getInventory().setItem(slot, new ItemStack(Items.STONE, 64));
            for (int slot : new int[]{0, MachineAugmentControl.SPEED_PART, MachineAugmentControl.NATIVE_PART + Upgrade.ENERGY.ordinal()}) {
                take(first, firstMenu, slot);
            }
            test.assertTrue(MachineUpgrades.component(machine).getCount() == 9 && MachineUpgrades.speedAmplifier(machine, 0).getCount() == 9
                    && machine.getComponent().getUpgrades(Upgrade.ENERGY) == 5, "A full inventory leaves every part installed");

            first.getInventory().setItem(20, new ItemStack(amplifier, 60));
            take(first, firstMenu, MachineAugmentControl.SPEED_PART);
            test.assertTrue(first.getInventory().countItem(amplifier) == 64 && MachineUpgrades.speedAmplifier(machine, 0).getCount() == 5,
                    "Only the amplifiers that fit come out");

            take(second, secondMenu, MachineAugmentControl.SPEED_PART);
            first.getInventory().setItem(21, ItemStack.EMPTY);
            take(first, firstMenu, MachineAugmentControl.SPEED_PART);
            test.assertTrue(second.getInventory().countItem(amplifier) == 5 && first.getInventory().countItem(amplifier) == 64
                    && MachineUpgrades.speedAmplifier(machine, 0).isEmpty(), "The second click on the same part gives nothing");

            take(second, secondMenu, MachineAugmentControl.NATIVE_PART + Upgrade.ENERGY.ordinal());
            take(second, secondMenu, 0);
            test.assertTrue(machine.getComponent().getUpgrades(Upgrade.ENERGY) == 0 && MachineUpgrades.component(machine).isEmpty()
                    && second.getInventory().countItem(MekanismItems.ENERGY_UPGRADE.get()) == 5
                    && second.getInventory().countItem(EnthalpyItems.RESONANT_INTEGRAL_COMPONENT.get()) == 9, "Mekanism's upgrades and the component come out whole");
            test.succeed();
        } finally {
            test.getLevel().getServer().getPlayerList().remove(first);
            test.getLevel().getServer().getPlayerList().remove(second);
        }
    }

    /** The sound volume comes from the count on each client, and only the player with the menu open gets that from the menu. */
    @GameTest(template = "phase2", batch = "upgradeWindowMuffling", timeoutTicks = 200)
    public static void takingMufflingOutTellsPlayersNearby(GameTestHelper test) {
        var player = InnovationEquipmentTest.player(test);
        var bystander = InnovationEquipmentTest.player(test);
        var machine = place(test, MekanismBlocks.CRUSHER.get());
        machine.getComponent().addUpgrades(Upgrade.MUFFLING, 1);
        // The bystander has to receive the chunk first, and a mock player never confirms the ones around the spawn point.
        test.getLevel().getChunkSource().move(bystander);
        bystander.connection.chunkSender.onChunkBatchReceivedByClient(64);
        test.runAfterDelay(40, () -> {
            try {
                var menu = open(test, player, machine);
                machineUpdates(bystander);
                machine.sendUpdatePacket();
                test.assertTrue(machineUpdates(bystander) == 1, "The bystander follows this machine");
                take(player, menu, MachineAugmentControl.NATIVE_PART + Upgrade.MUFFLING.ordinal());
                test.assertTrue(machine.getComponent().getUpgrades(Upgrade.MUFFLING) == 0 && machineUpdates(bystander) == 1,
                        "The bystander hears the machine again");
                test.succeed();
            } finally {
                test.getLevel().getServer().getPlayerList().remove(player);
                test.getLevel().getServer().getPlayerList().remove(bystander);
            }
        });
    }

    private static int machineUpdates(ServerPlayer player) {
        var channel = (EmbeddedChannel) player.connection.getConnection().channel();
        channel.runPendingTasks();
        // The server holds packets back until the end of its tick.
        channel.flushOutbound();
        int updates = 0;
        for (Object packet; (packet = channel.readOutbound()) != null; ) {
            if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof PacketUpdateTile) updates++;
        }
        return updates;
    }

    /** Every synced value of every machine has to survive this, also the ones added later. */
    @GameTest(template = "phase2", batch = "upgradeWindowBrokenAny", timeoutTicks = 400)
    public static void breakingAnyOpenMachineKeepsTheServerRunning(GameTestHelper test) {
        var player = InnovationEquipmentTest.player(test);
        var failed = new ArrayList<String>();
        int opened = 0;
        try {
            for (var block : BuiltInRegistries.BLOCK) {
                if (!(block instanceof IHasTileEntity<?>)) continue;
                try {
                    test.setBlock(POS, block);
                    if (!(test.getLevel().getBlockEntity(test.absolutePos(POS)) instanceof TileEntityMekanism machine)) continue;
                    player.setPos(Vec3.atBottomCenterOf(machine.getBlockPos().south()));
                    if (!machine.openGui(player).consumesAction() || !(player.containerMenu instanceof MekanismTileContainer<?> menu)) continue;
                    opened++;
                    menu.broadcastChanges();
                    test.getLevel().destroyBlock(machine.getBlockPos(), false);
                    menu.broadcastChanges();
                } catch (RuntimeException error) {
                    LogUtils.getLogger().error("Menu of {}", block, error);
                    failed.add(BuiltInRegistries.BLOCK.getKey(block).toString());
                } finally {
                    player.closeContainer();
                    test.setBlock(POS, Blocks.AIR);
                }
            }
            LogUtils.getLogger().info("MKE_BROKEN_MACHINE_MENUS opened={} failed={}", opened, failed);
            test.assertTrue(opened > 100 && failed.isEmpty(), "Opened " + opened + " menus, these failed: " + failed);
            test.succeed();
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    private static TileEntityMekanism place(GameTestHelper test, Block block) {
        test.setBlock(POS, block);
        return test.getBlockEntity(POS);
    }

    private static void take(ServerPlayer player, MekanismTileContainer<?> menu, int slot) {
        MachineAugmentControl.take(player, new MachineAugmentControl.PartTake(menu.containerId, slot));
    }

    private static MekanismTileContainer<?> open(GameTestHelper test, ServerPlayer player, TileEntityMekanism machine) {
        player.setPos(Vec3.atBottomCenterOf(machine.getBlockPos().south()));
        test.assertTrue(machine.openGui(player).consumesAction() && player.containerMenu instanceof MekanismTileContainer<?>, "Open the machine's own menu");
        return (MekanismTileContainer<?>) player.containerMenu;
    }
}
