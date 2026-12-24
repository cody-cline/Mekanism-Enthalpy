package dev.mekenthalpy.tests;

import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.menu.MachineAugmentControl;
import dev.mekenthalpy.menu.MachineAugmentPreview;
import mekanism.common.network.to_client.container.PacketUpdateContainer;
import mekanism.common.registries.MekanismContainerTypes;
import mekanism.common.tile.base.TileEntityMekanism;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.Upgrade;
import mekanism.api.security.SecurityMode;
import mekanism.common.inventory.container.tile.MekanismTileContainer;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tile.factory.TileEntityFactory;
import mekanism.common.tile.machine.TileEntityEnergizedSmelter;
import mekanism.common.util.WorldUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class SmelterIntegrationTest {
    private static final BlockPos SMELTER = new BlockPos(0, 1, 0);

    @GameTest(template = "phase2", timeoutTicks = 600)
    public static void actualRecipeUsesAugmentedEnergy(GameTestHelper test) {
        for (String id : List.of("hardened_integral_component", "twinite_flux_linkage_amplifier")) {
            test.assertTrue(test.getLevel().getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath("mekenthalpy", id)).isPresent(),
                    "Missing crafting recipe " + id);
        }
        TileEntityEnergizedSmelter control = placeSmelter(test, SMELTER);
        TileEntityEnergizedSmelter equipped = placeSmelter(test, new BlockPos(1, 1, 0));
        for (TileEntityEnergizedSmelter tile : List.of(control, equipped)) {
            tile.getComponent().addUpgrades(Upgrade.ENERGY, 8);
        }
        test.assertTrue(MachineUpgrades.installComponent(equipped, new ItemStack(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.get()))
                == MachineUpgrades.InstallResult.INSTALLED, "Component installation failed");
        AddonPowerTest.amplify(test, equipped, 0, EnthalpyItems.MACHINE_SPEED_AUGMENT.toStack());

        var normal = control.getEnergyContainer();
        var augmented = equipped.getEnergyContainer();
        long normalCost = normal.getEnergyPerTick();
        long boostedCost = augmented.getEnergyPerTick();
        long normalStart = normal.getMaxEnergy();
        long boostedStart = augmented.getMaxEnergy();
        int ticks = equipped.getTicksRequired();
        test.assertTrue(control.getTicksRequired() == 200 && ticks == 100, "A basic amplifier must double the native speed");
        test.assertTrue(boostedCost == Math.ceilDiv(normalCost * 44, 10L), "Twice the speed must cost 2.2 times the energy per item on top of native energy upgrades");
        test.assertTrue(boostedStart == normalStart + normalStart / 2, "Expected 1.5x the native-upgraded capacity");
        normal.setEnergy(normalStart);
        augmented.setEnergy(boostedStart);
        for (TileEntityEnergizedSmelter tile : List.of(control, equipped)) {
            tile.getInventorySlots(null).getFirst().setStack(new ItemStack(Items.RAW_IRON));
        }
        test.runAfterDelay(215, () -> {
            for (TileEntityEnergizedSmelter tile : List.of(control, equipped)) {
                var slots = tile.getInventorySlots(null);
                test.assertTrue(slots.getFirst().isEmpty() && ItemStack.matches(slots.get(1).getStack(), new ItemStack(Items.IRON_INGOT)),
                        "The native recipe must consume one input and produce exactly one ingot");
            }
            test.assertTrue(normalStart - normal.getEnergy() == normalCost * 200, "Native control recipe energy did not match its tick cost");
            test.assertTrue(boostedStart - augmented.getEnergy() == boostedCost * ticks, "The amplified recipe did not debit its own cost");
            assertPowerRecovery(test, equipped, ticks, boostedCost);
        });
    }

    private static void assertPowerRecovery(GameTestHelper test, TileEntityEnergizedSmelter smelter, int ticks, long cost) {
        var slots = smelter.getInventorySlots(null);
        var energy = smelter.getEnergyContainer();
        energy.setEnergy(2 * cost);
        slots.getFirst().setStack(new ItemStack(Items.RAW_IRON));
        test.runAfterDelay(12, () -> {
            test.assertTrue(energy.getEnergy() == 0 && smelter.getOperatingTicks() == 2 && slots.get(1).getCount() == 1,
                    "The smelter must pause at two paid ticks when power runs out");
            energy.setEnergy((ticks - 2L) * cost + 1);
            test.runAfterDelay(ticks + 8, () -> {
                test.assertTrue(energy.getEnergy() == 1 && slots.getFirst().isEmpty() && slots.get(1).getCount() == 2,
                        "Refilling after a power cut must pay only the remaining ticks and produce one ingot");
                test.succeed();
            });
        });
    }

    @GameTest(template = "phase2", timeoutTicks = 600)
    public static void menuAndPersistentSmelterLifecycle(GameTestHelper test) throws IOException {
        TileEntityEnergizedSmelter tile = placeSmelter(test, SMELTER);
        BlockPos pos = tile.getBlockPos();
        ServerPlayer owner = nearbyPlayer(test, pos);
        ServerPlayer visitor = nearbyPlayer(test, pos);
        test.assertTrue(!sneakUse(owner, pos).isCanceled(), "The separate sneak-use menu must no longer intercept the machine");
        owner.setShiftKeyDown(false);
        var first = openParts(test, owner, tile);
        var second = openParts(test, visitor, tile);
        var ownerView = smelterClientMirror(first.containerId, owner, tile);
        var visitorView = smelterClientMirror(second.containerId, visitor, tile);
        receiveMenuPackets(owner, ownerView);
        receiveMenuPackets(visitor, visitorView);
        first.setCarried(new ItemStack(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.get(), 2));
        clickPart(owner, first, 0);
        test.assertTrue(first.getCarried().getCount() == 1, "Installing from the cursor must consume one component");
        first.setCarried(new ItemStack(EnthalpyItems.ENERGY_COIL_AUGMENT.get()));
        clickPart(owner, first, 1);
        test.assertTrue(first.getCarried().isEmpty(), "Installing from the cursor must consume the augment");
        first.broadcastChanges();
        second.broadcastChanges();
        receiveMenuPackets(owner, ownerView);
        receiveMenuPackets(visitor, visitorView);
        for (var view : List.of(ownerView, visitorView)) {
            var parts = ((MachineAugmentControl.MenuView) view).mekenthalpy$parts();
            test.assertTrue(!parts.part(0).isEmpty() && !parts.part(1).isEmpty() && parts.preview().capacity() == 6_000,
                    "Both independent connections must receive the new items and preview");
        }

        tile.setOwnerUUID(owner.getUUID());
        tile.getSecurity().setMode(SecurityMode.PRIVATE);
        clickPart(visitor, second, 1);
        test.assertTrue(second.getCarried().isEmpty() && !MachineUpgrades.augment(tile, 0).isEmpty(),
                "A visitor whose permission changed must not take the owner's augment");
        visitor.closeContainer();
        visitor.gameMode.useItemOn(visitor, test.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false));
        test.assertTrue(!(visitor.containerMenu instanceof MekanismTileContainer<?>), "A private smelter must reject a new visitor");
        owner.setPos(pos.getX() + 20, pos.getY(), pos.getZ());
        clickPart(owner, first, 1);
        test.assertTrue(first.getCarried().isEmpty() && !MachineUpgrades.augment(tile, 0).isEmpty(), "An out-of-range click must not take parts");
        moveNear(owner, pos);
        owner.closeContainer();
        first = openParts(test, owner, tile);

        var energy = tile.getEnergyContainer();
        long filled = energy.getMaxEnergy();
        long nativeCap = energy.getBaseMaxEnergy();
        energy.setEnergy(filled);
        clickPart(owner, first, 0);
        test.assertTrue(energy.getMaxEnergy() == nativeCap && energy.getEnergy() == filled && energy.getNeeded() == 0,
                "Removing the component must retain excess FE and prevent charging: current " + energy.getEnergy()
                        + ", limit " + energy.getMaxEnergy() + ", previous " + filled + ", base " + nativeCap + ", cursor " + first.getCarried());
        test.assertTrue(energy.insert(1, Action.EXECUTE, AutomationType.EXTERNAL) == 1 && energy.getEnergy() == filled,
                "An over-capacity buffer must refuse all additional FE");
        test.assertTrue(energy.extract(1, Action.EXECUTE, AutomationType.INTERNAL) == 1 && energy.getEnergy() == filled - 1,
                "Processing must still be able to draw excess FE");
        assertRegionReadback(test, tile, filled - 1, nativeCap);
        clickPart(owner, first, 0);
        test.assertTrue(first.getCarried().isEmpty() && energy.getMaxEnergy() == filled, "Reinstalling must restore the capacity without adding FE");
        owner.closeContainer();

        owner.setShiftKeyDown(false);
        tile.openGui(owner);
        test.assertTrue(owner.containerMenu instanceof MekanismTileContainer<?> original && original.getUpgradeSlot() != null,
                "The regular Mekanism menu and upgrade slot must remain available");
        owner.closeContainer();
        assertLiveReload(test, tile, nativeCap, filled - 1);
        tile = dismantleAndReinstall(test, owner, tile);
        test.assertTrue(tile.getEnergyContainer().getEnergy() == filled - 1 && !MachineUpgrades.component(tile).isEmpty()
                && !MachineUpgrades.augment(tile, 0).isEmpty(), "Dismantling and replacing must preserve both parts and all FE");
        // The installer refuses more energy than the plain factory holds, one and a half times the smelter's.
        long carried = nativeCap * 3 / 2 - 1;
        tile.getEnergyContainer().setEnergy(carried);
        assertFactoryMigration(test, owner, tile, carried);
        test.getLevel().getServer().getPlayerList().remove(owner);
        test.getLevel().getServer().getPlayerList().remove(visitor);
        test.succeed();
    }

    private static TileEntityEnergizedSmelter placeSmelter(GameTestHelper test, BlockPos relative) {
        test.setBlock(relative, MekanismBlocks.ENERGIZED_SMELTER.get());
        return test.getBlockEntity(relative);
    }

    @SuppressWarnings("removal")
    private static ServerPlayer nearbyPlayer(GameTestHelper test, BlockPos pos) {
        ServerPlayer player = test.makeMockServerPlayerInLevel();
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        moveNear(player, pos);
        return player;
    }

    private static void moveNear(ServerPlayer player, BlockPos pos) {
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2);
    }

    private static MekanismTileContainer<TileEntityEnergizedSmelter> smelterClientMirror(int id, ServerPlayer player, TileEntityEnergizedSmelter source) {
        // Applying client properties to the server tile would overwrite its unscaled Mekanism buffer limits.
        var mirror = new TileEntityEnergizedSmelter(source.getBlockPos(), source.getBlockState());
        mirror.setLevel(player.level());
        return new MekanismTileContainer<>(MekanismContainerTypes.ENERGIZED_SMELTER, id, new Inventory(player), mirror);
    }

    private static void receiveMenuPackets(ServerPlayer player, MekanismTileContainer<?> screenMenu) {
        EmbeddedChannel channel = (EmbeddedChannel) player.connection.getConnection().channel();
        channel.runPendingTasks();
        Object packet;
        while ((packet = channel.readOutbound()) != null) {
            try {
                if (packet instanceof ClientboundContainerSetContentPacket contents && contents.getContainerId() == screenMenu.containerId) {
                    screenMenu.initializeContents(contents.getStateId(), contents.getItems(), contents.getCarriedItem());
                } else if (packet instanceof ClientboundContainerSetSlotPacket slot && slot.getContainerId() == screenMenu.containerId) {
                    screenMenu.setItem(slot.getSlot(), slot.getStateId(), slot.getItem());
                } else if (packet instanceof ClientboundCustomPayloadPacket custom
                        && custom.payload() instanceof PacketUpdateContainer update && update.windowId() == screenMenu.containerId) {
                    update.data().forEach(property -> property.handleWindowProperty(screenMenu));
                }
            } finally {
                ReferenceCountUtil.release(packet);
            }
        }
    }

    private static void assertLiveReload(GameTestHelper test, TileEntityEnergizedSmelter tile, long nativeCap, long previous) throws IOException {
        var server = test.getLevel().getServer();
        var defaults = List.copyOf(server.getPackRepository().getSelectedIds());
        var pack = server.getWorldPath(LevelResource.DATAPACK_DIR).resolve("mke-phase3-test");
        var rule = pack.resolve("data/mekenthalpy/mekenthalpy/integral_components/hardened_integral_component.json");
        Files.createDirectories(rule.getParent());
        Files.writeString(pack.resolve("pack.mcmeta"), "{\"pack\":{\"pack_format\":48,\"description\":\"MKE smelter reload test\"}}");
        Files.writeString(rule, """
                {"machine_types":["mekanism:energized_smelter"],"augment_slots":1,"energy_capacity_multiplier":2}
                """);
        server.getPackRepository().reload();
        var overrides = new ArrayList<>(defaults);
        overrides.add("file/mke-phase3-test");
        var energy = tile.getEnergyContainer();
        try {
            server.reloadResources(overrides).join();
            test.assertTrue(energy.getMaxEnergy() == nativeCap * 8, "The same live smelter must adopt the new capacity after a resource reload");
            energy.setEnergy(energy.getMaxEnergy());
        } finally {
            server.reloadResources(defaults).join();
        }
        test.assertTrue(energy.getEnergy() == nativeCap * 8 && energy.getNeeded() == 0, "Rule reload must not erase existing FE");
        energy.setEnergy(previous);
    }

    private static MekanismTileContainer<?> openParts(GameTestHelper test, ServerPlayer player, TileEntityMekanism tile) {
        tile.openGui(player);
        test.assertTrue(player.containerMenu instanceof MekanismTileContainer<?>
                        && ((MachineAugmentControl.MenuView) player.containerMenu).mekenthalpy$parts() != null,
                "The standard machine menu must expose its integrated parts");
        return (MekanismTileContainer<?>) player.containerMenu;
    }

    private static void clickPart(ServerPlayer player, MekanismTileContainer<?> menu, int slot) {
        MachineAugmentControl.handle(player, new MachineAugmentControl.PartClick(menu.containerId, slot, false));
    }

    private static PlayerInteractEvent.RightClickBlock sneakUse(ServerPlayer player, BlockPos pos) {
        player.setShiftKeyDown(true);
        return NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, pos,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false)));
    }

    private static void assertRegionReadback(GameTestHelper test, TileEntityEnergizedSmelter source, long stored, long nativeCap) {
        ServerLevel level = test.getLevel();
        BlockPos pos = source.getBlockPos();
        level.getChunkSource().save(true);
        CompoundTag chunk = level.getChunkSource().chunkMap.read(new ChunkPos(pos)).join().orElseThrow();
        CompoundTag saved = chunk.getList("block_entities", Tag.TAG_COMPOUND).stream()
                .map(CompoundTag.class::cast)
                .filter(tag -> tag.getInt("x") == pos.getX() && tag.getInt("y") == pos.getY() && tag.getInt("z") == pos.getZ())
                .findFirst().orElseThrow();
        var copy = (TileEntityEnergizedSmelter) BlockEntity.loadStatic(pos, source.getBlockState(), saved, level.registryAccess());
        copy.setLevel(level);
        test.assertTrue(copy.getEnergyContainer().getEnergy() == stored && copy.getEnergyContainer().getMaxEnergy() == nativeCap
                && MachineUpgrades.component(copy).isEmpty() && !MachineUpgrades.augment(copy, 0).isEmpty(),
                "Region readback must retain over-capacity FE and the inactive augment");
    }

    private static TileEntityEnergizedSmelter dismantleAndReinstall(GameTestHelper test, ServerPlayer player, TileEntityEnergizedSmelter tile) {
        ServerLevel level = test.getLevel();
        BlockPos pos = tile.getBlockPos();
        WorldUtils.dismantleBlock(tile.getBlockState(), level, pos, tile, null, new ItemStack(Items.DIAMOND_PICKAXE));
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2),
                drop -> drop.getItem().is(MekanismBlocks.ENERGIZED_SMELTER.get().asItem()));
        test.assertTrue(drops.size() == 1 && drops.getFirst().getItem().getCount() == 1, "Dismantling must yield exactly one smelter item");
        ItemEntity entity = drops.getFirst();
        ItemStack machine = entity.getItem().copy();
        entity.discard();
        BlockPos ground = pos.below();
        level.setBlockAndUpdate(ground, Blocks.STONE.defaultBlockState());
        player.setItemInHand(InteractionHand.MAIN_HAND, machine);
        var context = new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(ground).add(0, 0.5, 0), Direction.UP, ground, false));
        var result = ((BlockItem) machine.getItem()).place(new BlockPlaceContext(context));
        test.assertTrue(result.consumesAction(), "The recovered block item must be placeable");
        return (TileEntityEnergizedSmelter) level.getBlockEntity(pos);
    }

    private static void assertFactoryMigration(GameTestHelper test, ServerPlayer owner, TileEntityEnergizedSmelter source, long stored) {
        BlockPos pos = source.getBlockPos();
        ItemStack tier = new ItemStack(MekanismItems.BASIC_TIER_INSTALLER.get());
        owner.setItemInHand(InteractionHand.MAIN_HAND, tier);
        UseOnContext context = new UseOnContext(owner, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false));
        test.assertTrue(tier.getItem().useOn(context).consumesAction(), "The native tier installer must convert the occupied smelter");
        var factory = (TileEntityFactory<?>) test.getLevel().getBlockEntity(pos);
        test.assertTrue(factory.getEnergyContainer().getEnergy() == stored && !MachineUpgrades.component(factory).isEmpty()
                && !MachineUpgrades.augment(factory, 0).isEmpty(), "The native conversion must transfer FE and both parts");
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        var menu = openParts(test, owner, factory);
        var preview = MachineAugmentPreview.capture(factory);
        test.assertTrue(!preview.recoveryOnly() && preview.sockets() == 1 && preview.capacity() == 6_000,
                "Inherited parts must remain active in the supported factory");
        clickPart(owner, menu, 1);
        test.assertTrue(menu.getCarried().is(EnthalpyItems.ENERGY_COIL_AUGMENT.get())
                && MachineUpgrades.augment(factory, 0).isEmpty(), "The factory must return the inherited augment");
        owner.closeContainer();
    }
}
