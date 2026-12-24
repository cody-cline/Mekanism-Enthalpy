package dev.mekenthalpy.tests;

import com.mojang.authlib.GameProfile;
import dev.mekenthalpy.integration.curios.CuriosEquipment;
import dev.mekenthalpy.item.innovation.InnovationItems;
import dev.mekenthalpy.item.innovation.PortableMagnetItem;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

@GameTestHolder("mekenthalpycreateqa")
@PrefixGameTestTemplate(false)
public final class InnovationCuriosTest {
    @GameTest(template = "phase2", batch = "innovationCurios", timeoutTicks = 70)
    public static void aWornMagnetPaysForAndDeliversOneDistantItem(GameTestHelper test) {
        if (!ModList.get().isLoaded("curios")) {
            test.succeed();
            return;
        }
        var level = test.getLevel();
        var player = connectPlayer(test);
        try {
            var equipped = CuriosEquipment.equipped(player);
            test.assertTrue(equipped != null && equipped.getSlots() >= 1, "The actual Curios entity capability must expose the test slots");

            var magnet = InnovationItems.MAGNET.toStack();
            InnovationEquipmentTest.fill(magnet, PortableMagnetItem.COST);
            InnovationEquipmentTest.activate(player, magnet);
            var wornMagnet = equip(equipped, magnet);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

            var origin = test.absolutePos(InnovationEquipmentTest.CENTER).above(40);
            for (var floor : BlockPos.betweenClosed(origin.offset(-1, 0, -1), origin.offset(4, 0, 1))) {
                level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
            }
            player.setPos(Vec3.atBottomCenterOf(origin.above()));
            var drop = new ItemEntity(level, player.getX() + 3, player.getY(), player.getZ(), new ItemStack(Items.IRON_INGOT));
            drop.setDeltaMovement(Vec3.ZERO);
            drop.setNoPickUpDelay();
            test.assertTrue(level.addFreshEntity(drop), "The magnet requires an actual dropped item");

            // The embedded connection has no network tick to drive the normal player tick.
            test.onEachTick(player::doTick);
            test.runAfterDelay(28, () -> {
                try {
                    int stored = InnovationEquipmentTest.energy(wornMagnet);
                    test.assertTrue(stored == 0 && drop.getX() < player.getX() + 2.5,
                            "The worn magnet must pay for one pull and move the item. Magnet FE " + stored + ", item at " + drop.position()
                                    + ", player at " + player.position());
                    test.succeed();
                } finally {
                    level.getServer().getPlayerList().remove(player);
                }
            });
        } catch (RuntimeException | Error failure) {
            level.getServer().getPlayerList().remove(player);
            throw failure;
        }
    }

    private static ServerPlayer connectPlayer(GameTestHelper test) {
        var level = test.getLevel();
        var profile = new GameProfile(UUID.randomUUID(), "curios-test");
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        // Curios sends its slot definitions during login, before GameTest usually configures the mock connection.
        NetworkRegistry.configureMockConnection(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(Vec3.atBottomCenterOf(test.absolutePos(InnovationEquipmentTest.CENTER).above()));
        return player;
    }

    private static ItemStack equip(IItemHandler handler, ItemStack stack) {
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            if (handler.getStackInSlot(slot).isEmpty() && handler.isItemValid(slot, stack)
                    && handler.insertItem(slot, stack.copy(), false).isEmpty()) {
                return handler.getStackInSlot(slot);
            }
        }
        throw new IllegalStateException("Missing real Curios slot for " + stack);
    }
}
