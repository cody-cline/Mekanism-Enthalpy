package dev.mekenthalpy.tests;

import blusunrize.immersiveengineering.api.excavator.ExcavatorHandler;
import blusunrize.immersiveengineering.api.excavator.MineralVein;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.miner.MinerBridge;
import dev.mekenthalpy.miner.VeinAccessEvent;
import dev.mekenthalpy.miner.VeinCatalogue;
import dev.mekenthalpy.miner.VeinLedger;
import dev.mekenthalpy.miner.VeinResonatorItem;
import dev.mekenthalpy.miner.VeinRules;
import dev.mekenthalpy.miner.VeinSources;
import dev.mekenthalpy.miner.VirtualMining;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.List;
import java.util.function.Consumer;
import mekanism.common.item.interfaces.IModeItem.DisplayChange;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tile.machine.TileEntityDigitalMiner;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ColumnPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpyveinqa")
@PrefixGameTestTemplate(false)
public final class VeinSourceChoiceTest {
    private static final BlockPos HERE = new BlockPos(2, 1, 2);
    private static final ResourceLocation ORE = ResourceLocation.parse("immersiveengineering:mineral/galena");
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    private static TileEntityDigitalMiner place(GameTestHelper test, ServerPlayer owner) {
        test.setBlock(HERE, MekanismBlocks.DIGITAL_MINER.get());
        var tile = (TileEntityDigitalMiner) test.getBlockEntity(HERE);
        tile.setOwnerUUID(owner.getUUID());
        owner.setPos(tile.getBlockPos().getCenter());
        test.assertTrue(MachineUpgrades.installComponent(tile, EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT.toStack())
                == MachineUpgrades.InstallResult.INSTALLED, "Fit the original digital miner");
        return tile;
    }

    private static void fit(GameTestHelper test, TileEntityDigitalMiner tile, ItemStack part) {
        test.assertTrue(MachineUpgrades.installAugment(tile, 0, part) == MachineUpgrades.InstallResult.INSTALLED,
                "Install a single resonator");
    }

    private static MineralVein insert(ServerLevel level, int x, int z, int radius) {
        var vein = new MineralVein(new ColumnPos(x, z), ORE, radius);
        ExcavatorHandler.addVein(level.dimension(), vein);
        ExcavatorHandler.resetCache();
        return vein;
    }

    private static int count(TileEntityDigitalMiner tile) {
        return tile.getInventorySlots(null).stream().mapToInt(slot -> slot.getCount()).sum();
    }

    @GameTest(template = "phase2", batch = "selectProvider", timeoutTicks = 135)
    public static void regionalSelectionResumesAnExactSiteAndDoesNotSpendMkeCredits(GameTestHelper test) {
        var level = test.getLevel();
        var owner = MinerOwner.create(test);
        var tile = place(test, owner);
        var home = tile.getBlockPos();
        var point = home.offset(Math.floorMod(home.getX(), 64) < 32 ? 25 : -25, 0, 0);
        var pool = ExcavatorHandler.getMineralVeinList().get(level.dimension());
        var saved = List.copyOf(pool);
        pool.clear();
        var vein = insert(level, point.getX(), point.getZ(), 5);
        int cap = ExcavatorHandler.mineralVeinYield;
        vein.setDepletion(cap - 2);
        var cards = VeinCatalogue.list(level.getServer());
        test.assertTrue(cards.stream().anyMatch(c -> c.ie() && c.id().equals(ORE))
                        && cards.stream().anyMatch(c -> !c.ie() && c.dimension().equals("minecraft:overworld")),
                "Both real IE deposits and MKE recipes must remain in the same catalogue");
        test.assertTrue(ExcavatorHandler.getMineralWorldInfo(level, home).getAllVeins().isEmpty(), "Miner is outside the radius");
        fit(test, tile, EnthalpyItems.VEIN_RESONATOR.toStack());
        var machine = MinerBridge.of(tile);
        test.assertTrue(machine.control(owner, VirtualMining.Action.MODE) && !machine.snapshot().ie()
                && machine.snapshot().source().switchable(), "A fresh local resonator prefers MKE");
        var original = machine.snapshot();
        var rules = VeinRules.get(level);
        var zone = rules.zone(level);
        var reserve = VeinLedger.get(level).region(level, home, rules, zone, false);
        int stock = reserve.balance(level.getGameTime(), zone);
        test.assertTrue(!machine.control(MinerOwner.create(test), VirtualMining.Action.SOURCE), "Only the owner selects the source");
        test.assertTrue(machine.control(owner, VirtualMining.Action.SOURCE) && machine.snapshot().ie()
                && machine.snapshot().source().regional() && !machine.snapshot().source().needsCore()
                && machine.snapshot().target().endsWith(point.toShortString()) && machine.snapshot().energy() == 4000,
                "Use a real deposit 25 blocks away without a core " + machine.snapshot());
        test.assertTrue(!machine.control(owner, VirtualMining.Action.READ_CORE), "No unnecessary core operation");
        tile.getEnergyContainer().setEnergy(2000);
        tile.start();
        test.assertTrue(!machine.control(owner, VirtualMining.Action.SOURCE), "No running switch");
        test.runAfterDelay(8, () -> {
            tile.stop();
            test.assertTrue(machine.paid() == 2000 && !machine.control(owner, VirtualMining.Action.SOURCE)
                    && vein.getDepletion() == cap - 2, "A partial payment pins the source and has no drops");
            var tag = tile.saveWithFullMetadata(level.registryAccess());
            var restored = (TileEntityDigitalMiner) BlockEntity.loadStatic(home, tile.getBlockState(), tag, level.registryAccess());
            level.setBlockEntity(restored);
            var state = MinerBridge.of(restored);
            test.assertTrue(state.snapshot().target().endsWith(point.toShortString()) && state.paid() == 2000 && state.snapshot().ie(),
                    "Reload the selected source, payment and actual extraction point");
            restored.getEnergyContainer().setEnergy(2000);
            restored.start();
            test.runAfterDelay(7, () -> {
                restored.stop();
                test.assertTrue(count(restored) == 1 && restored.getEnergyContainer().isEmpty() && vein.getDepletion() == cap - 1,
                        "One real IE debit after resuming");
                test.assertTrue(state.control(owner, VirtualMining.Action.SOURCE) && !state.snapshot().ie()
                        && state.snapshot().name().equals(original.name()) && reserve.balance(level.getGameTime(), zone) == stock,
                        "The same MKE deposit and rich balance must still be available");
                MachineUpgrades.removeAugment(restored, 0);
                var remote = EnthalpyItems.REMOTE_VEIN_RESONATOR.toStack();
                owner.setItemInHand(HAND, remote);
                var item = EnthalpyItems.REMOTE_VEIN_RESONATOR.get();
                item.changeMode(owner, owner.getMainHandItem(), 1, DisplayChange.NONE);
                test.assertTrue(item.survey(owner, HAND, home), "Bind outside the vein radius without a core");
                var token = VeinResonatorItem.token(remote);
                var binding = VeinLedger.get(level).lookup(token);
                test.assertTrue(binding.pos().equals(home) && binding.extraction().equals(point)
                        && binding.provider().equals(VeinSources.IE) && !binding.verifiedCore(), "Store both authorized columns");
                item.changeMode(owner, owner.getMainHandItem(), 1, DisplayChange.NONE);
                test.assertTrue(VeinResonatorItem.token(remote) == null && VeinLedger.get(level).lookup(token) != null,
                        "The second source starts unlinked without destroying the original");
                test.assertTrue(item.survey(owner, HAND, home), "Save a second provider on the same card");
                var mkeToken = VeinResonatorItem.token(remote);
                test.assertTrue(!token.equals(mkeToken) && VeinLedger.get(level).lookup(mkeToken).provider().equals(VeinSources.MKE),
                        "The MKE destination has its own credential");
                item.changeMode(owner, remote, 1, DisplayChange.NONE);
                test.assertTrue(token.equals(VeinResonatorItem.token(remote)), "Switch back without a new survey");
                fit(test, restored, remote);
                test.assertTrue(state.snapshot().ie() && state.snapshot().energy() == 6000
                        && !state.control(owner, VirtualMining.Action.SOURCE), "A remote machine must use its actual bound source");
                restored.getEnergyContainer().setEnergy(12000);
                restored.start();
                test.runAfterDelay(12, () -> {
                    try {
                        test.assertTrue(count(restored) == 2 && vein.isDepleted() && state.status().equals("exhausted")
                                && restored.getEnergyContainer().getEnergy() == 6000 && reserve.balance(level.getGameTime(), zone) == stock,
                                "Stay depleted and never fall back to a second account " + state.snapshot());
                        com.mojang.logging.LogUtils.getLogger().info("MKE_VEIN_REGION_OK local=4000 remote=6000 offset=25 IE=2 MKE={} saved=true", stock);
                        test.succeed();
                    } finally {
                        restored.stop();
                        pool.clear();
                        pool.addAll(saved);
                        ExcavatorHandler.resetCache();
                    }
                });
            });
        });
    }

    @GameTest(template = "phase2", batch = "boundMke", timeoutTicks = 540)
    public static void mkeCanBePickedAtAnExistingImmersiveDeposit(GameTestHelper test) {
        var level = test.getLevel();
        var owner = MinerOwner.create(test);
        var tile = place(test, owner);
        var pos = tile.getBlockPos().above(7);
        var before = level.getBlockState(pos);
        var vein = insert(level, pos.getX(), pos.getZ(), 12);
        level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        owner.setPos(pos.getCenter());
        var stack = EnthalpyItems.VEIN_RESONATOR.toStack();
        owner.setItemInHand(HAND, stack);
        var card = EnthalpyItems.VEIN_RESONATOR.get();
        card.changeMode(owner, stack, 1, DisplayChange.NONE);
        card.changeMode(owner, stack, -1, DisplayChange.NONE);
        test.assertTrue(card.survey(owner, HAND, pos) && VeinLedger.get(level).lookup(VeinResonatorItem.token(stack))
                .provider().equals(VeinSources.MKE), "Select MKE even when IE has ore at the same position");
        tile.getComponent().addUpgrades(mekanism.api.Upgrade.SPEED, 8);
        tile.getComponent().addUpgrades(mekanism.api.Upgrade.ENERGY, 8);
        fit(test, tile, stack);
        var miner = MinerBridge.of(tile);
        var start = miner.snapshot();
        test.assertTrue(miner.virtual() && start.source().bound() && !start.external() && start.source().horizontalSquared() == 0
                && start.energy() > 0 && start.balance() == 4096, "Automatically select the local MKE vein");
        var buffer = tile.getEnergyContainer();
        long[] budget = {start.energy()};
        test.onEachTick(() -> {
            long energy = Math.min(budget[0], buffer.getNeeded());
            if (energy > 0) {
                buffer.setEnergy(buffer.getEnergy() + energy);
                budget[0] -= energy;
            }
        });
        tile.start();
        test.runAfterDelay(start.ticks() + 18, () -> {
            try {
                tile.stop();
                test.assertTrue(count(tile) > 0 && budget[0] == 0 && buffer.isEmpty() && miner.paid() == 0
                        && miner.snapshot().balance() == 4095 && vein.getDepletion() == 0,
                        "MKE uses only its own reserve and price, leaving IE intact " + miner.snapshot());
                test.succeed();
            } finally {
                ExcavatorHandler.getMineralVeinList().get(level.dimension()).remove(vein);
                ExcavatorHandler.resetCache();
                level.setBlockAndUpdate(pos, before);
            }
        });
    }

    @GameTest(template = "phase2", batch = "mixedVeins", timeoutTicks = 410)
    public static void overlapUsesOneNativeDrawAndOneDebitPerPaidBucket(GameTestHelper test) {
        var level = test.getLevel();
        var owner = MinerOwner.create(test);
        var tile = place(test, owner);
        var pos = tile.getBlockPos();
        var veins = ExcavatorHandler.getMineralVeinList().get(level.dimension());
        var previous = List.copyOf(veins);
        veins.clear();
        var a = insert(level, pos.getX() + 4, pos.getZ(), 10);
        var second = ResourceLocation.parse("immersiveengineering:mineral/auricupride");
        var b = new MineralVein(new ColumnPos(pos.getX() - 6, pos.getZ()), second, 10);
        ExcavatorHandler.addVein(level.dimension(), b);
        var weights = ExcavatorHandler.getMineralWorldInfo(level, pos).getAllVeins();
        test.assertTrue(weights.size() == 2, "Two real intersecting IE veins");
        var local = EnthalpyItems.VEIN_RESONATOR.toStack();
        owner.setItemInHand(HAND, local);
        EnthalpyItems.VEIN_RESONATOR.get().changeMode(owner, local, 1, DisplayChange.NONE);
        test.assertTrue(EnthalpyItems.VEIN_RESONATOR.get().survey(owner, HAND, pos), "Survey both minerals with one resonator");
        fit(test, tile, local);
        var miner = MinerBridge.of(tile);
        test.assertTrue(miner.virtual() && !miner.running() && miner.snapshot().ie(), "Use the bound local IE source without a toggle");
        var view = miner.snapshot();
        var shares = view.source().minerals();
        test.assertTrue(view.target().endsWith(pos.toShortString()) && shares.size() == 2
                && weights.stream().allMatch(row -> shares.stream().anyMatch(entry ->
                entry.id().equals(row.getFirst().getMineralName()) && entry.weight() == row.getSecond()))
                && !miner.control(owner, VirtualMining.Action.SELECT) && !miner.control(owner, VirtualMining.Action.LAYER),
                "Preserve the clicked overlap, IE's two exact weights, and disable arbitrary product selection");
        var card = EnthalpyItems.REMOTE_VEIN_RESONATOR.toStack();
        var item = EnthalpyItems.REMOTE_VEIN_RESONATOR.get();
        owner.setItemInHand(HAND, card);
        item.changeMode(owner, owner.getMainHandItem(), 1, DisplayChange.NONE);
        test.assertTrue(item.survey(owner, HAND, pos), "Bind both minerals to a single native column");
        var tooltip = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        VeinResonatorItem.bindingDetails(card, tooltip);
        var label = tooltip.toString();
        test.assertTrue(label.contains("galena") && label.contains("auricupride")
                && tooltip.stream().filter(line -> line.getString().contains("%")).count() == 2,
                "Both mineral labels and shares must be on the card " + label);
        int attempts = 64;
        tile.getEnergyContainer().setEnergy(attempts * 4_000L);
        tile.start();
        test.runAfterDelay(220, () -> {
            tile.stop();
            test.assertTrue(a.getDepletion() > 0 && b.getDepletion() > 0 && a.getDepletion() + b.getDepletion() == attempts
                    && count(tile) == attempts && tile.getEnergyContainer().isEmpty() && miner.paid() == 0,
                    "Exactly one native attempt per bucket including spoil, got " + a.getDepletion() + "+" + b.getDepletion()
                            + " count " + count(tile) + " energy " + tile.getEnergyContainer().getEnergy());
            com.mojang.logging.LogUtils.getLogger().info("MKE_IE_MIX_OK shares={} paid={} debits={}+{}", shares,
                    attempts * 4_000L, a.getDepletion(), b.getDepletion());
            // A real excavator takes the last charge of A while the miner has an incomplete paid bucket.
            tile.getEnergyContainer().setEnergy(1000);
            tile.start();
            test.runAfterDelay(5, () -> {
                test.assertTrue(miner.paid() == 1000, "Start a paid mixed attempt");
                int cap = ExcavatorHandler.mineralVeinYield;
                a.setDepletion(cap - 1);
                a.deplete();
                int before = b.getDepletion();
                tile.getEnergyContainer().setEnergy(31_000);
                test.runAfterDelay(40, () -> {
                    try {
                        tile.stop();
                        int delivered = count(tile) - attempts;
                        test.assertTrue(miner.paid() == 0 && tile.getEnergyContainer().isEmpty()
                                && a.getDepletion() == cap && b.getDepletion() - before == delivered && delivered <= 8
                                && miner.snapshot().source().minerals().stream().anyMatch(row -> row.id().equals(ORE) && row.remaining() == 0),
                                "An exhausted overlap must not grant free rerolls, redirect a debit or lock the paid bucket");
                        com.mojang.logging.LogUtils.getLogger().info("MKE_IE_MIX_DEPLETED paidBuckets=8 live={} empty={}", delivered, 8 - delivered);
                        test.succeed();
                    } finally {
                        veins.clear();
                        veins.addAll(previous);
                        ExcavatorHandler.resetCache();
                    }
                });
            });
        });
    }

    private static <M extends mekanism.api.radial.mode.IRadialMode> void pick(GameTestHelper test, ServerPlayer owner,
            ItemStack card, VeinResonatorItem item, mekanism.api.radial.RadialData<M> wheel, int number) {
        var mode = wheel.fromNetworkRepresentation(number);
        test.assertTrue(mode != null, "Registered radial provider");
        item.setMode(card, owner, wheel, mode);
        if (VeinResonatorItem.token(card) != null) {
            test.assertTrue(mode.equals(item.getMode(card, item.getRadialData(card))), "Selected and displayed source agree");
        }
    }

    @GameTest(template = "phase2", batch = "twoBoundSources")
    public static void localCardRetainsTwoPointsAndOnlyUsesTheActiveOne(GameTestHelper test) {
        var level = test.getLevel();
        var owner = MinerOwner.create(test);
        var tile = place(test, owner);
        var state = MinerBridge.of(tile);
        var iePoint = tile.getBlockPos().above(6);
        var mkePoint = iePoint.east(3);
        var pool = ExcavatorHandler.getMineralVeinList().get(level.dimension());
        var before = List.copyOf(pool);
        var oldIE = level.getBlockState(iePoint);
        var oldMke = level.getBlockState(mkePoint);
        pool.clear();
        try {
            level.setBlockAndUpdate(iePoint, Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(mkePoint, Blocks.STONE.defaultBlockState());
            insert(level, iePoint.getX(), iePoint.getZ(), 12);
            var item = EnthalpyItems.VEIN_RESONATOR.get();
            var card = new ItemStack(item);
            owner.setItemInHand(HAND, card);
            owner.setPos(iePoint.getCenter());
            pick(test, owner, card, item, item.getRadialData(card), 1);
            test.assertTrue(item.survey(owner, HAND, iePoint), "Record actual IE deposit");
            var ie = VeinResonatorItem.token(card);
            item.changeMode(owner, card, 1, DisplayChange.NONE);
            fit(test, tile, card);
            test.assertTrue(state.virtual() && state.snapshot().status().equals("unbound")
                    && !state.control(owner, VirtualMining.Action.SOURCE), "A missing second link must not mine a local fallback");
            card = MachineUpgrades.removeAugment(tile, 0);
            owner.setItemInHand(HAND, card);
            owner.setPos(mkePoint.getCenter());
            test.assertTrue(item.survey(owner, HAND, mkePoint), "Record MKE independently");
            var mke = VeinResonatorItem.token(card);
            fit(test, tile, card);
            test.assertTrue(!state.snapshot().ie() && state.snapshot().target().endsWith(mkePoint.toShortString()), "Active MKE point");
            var saved = tile.saveWithFullMetadata(level.registryAccess());
            var restored = (TileEntityDigitalMiner) BlockEntity.loadStatic(tile.getBlockPos(), tile.getBlockState(), saved, level.registryAccess());
            level.setBlockEntity(restored);
            card = MachineUpgrades.removeAugment(restored, 0);
            owner.setItemInHand(HAND, card);
            pick(test, owner, card, item, item.getRadialData(card), 1);
            test.assertTrue(ie.equals(VeinResonatorItem.token(card)), "No new token on a wheel switch");
            fit(test, restored, card);
            var ieView = MinerBridge.of(restored).snapshot();
            test.assertTrue(ieView.ie() && ieView.target().endsWith(iePoint.toShortString()), "The IE point survives a machine save");
            card = MachineUpgrades.removeAugment(restored, 0);
            owner.setItemInHand(HAND, card);
            pick(test, owner, card, item, item.getRadialData(card), 0);
            test.assertTrue(mke.equals(VeinResonatorItem.token(card)), "The MKE point survives a round trip");
            var ledger = VeinLedger.get(level);
            test.assertTrue(ledger.lookup(ie).pos().equals(iePoint) && ledger.lookup(mke).pos().equals(mkePoint),
                    "Both ledger entries stay independent");
            test.succeed();
        } finally {
            pool.clear();
            pool.addAll(before);
            ExcavatorHandler.resetCache();
            level.setBlockAndUpdate(iePoint, oldIE);
            level.setBlockAndUpdate(mkePoint, oldMke);
        }
    }

    @GameTest(template = "phase2", batch = "regionEdges")
    public static void negativeEdgesCheckBothPermissionsAndKeepOldTokensUntilConfirmed(GameTestHelper test) {
        var level = test.getLevel().getServer().getLevel(Level.NETHER);
        var owner = new FakePlayer(level, MinerOwner.create(test).getGameProfile());
        var origin = new BlockPos(-2, 75, -2);
        var edge = new BlockPos(-64, 75, -40);
        var previous = level.getBlockState(origin);
        var pool = ExcavatorHandler.getMineralVeinList().get(level.dimension());
        var saved = List.copyOf(pool);
        pool.clear();
        level.setBlockAndUpdate(origin, Blocks.STONE.defaultBlockState());
        owner.setPos(origin.getCenter());
        var remote = EnthalpyItems.REMOTE_VEIN_RESONATOR.toStack();
        var item = EnthalpyItems.REMOTE_VEIN_RESONATOR.get();
        owner.setItemInHand(HAND, remote);
        try {
            item.changeMode(owner, owner.getMainHandItem(), 1, DisplayChange.NONE);
            insert(level, -66, -40, 2);
            test.assertTrue(!item.survey(owner, HAND, origin) && VeinResonatorItem.token(remote) == null,
                    "A tangent outside the last included column must not leak across a region boundary");
            insert(level, -66, -40, 3);
            boolean loaded = level.hasChunkAt(edge);
            Consumer<VeinAccessEvent> deny = event -> {
                if (event.level() == level && event.target().equals(edge)) event.setCanceled(true);
            };
            NeoForge.EVENT_BUS.addListener(deny);
            try {
                test.assertTrue(!item.survey(owner, HAND, origin) && VeinResonatorItem.token(remote) == null,
                        "Permission at the clicked block must not authorize a protected deposit");
            } finally {
                NeoForge.EVENT_BUS.unregister(deny);
            }
            test.assertTrue(item.survey(owner, HAND, origin), "IE intersects the region at a real point");
            var ledger = VeinLedger.get(level);
            var old = VeinResonatorItem.token(remote);
            test.assertTrue(ledger.lookup(old).extraction().equals(edge) && level.hasChunkAt(edge) == loaded,
                    "Floor division and clipping must preserve the native boundary without loading the other chunk");
            item.changeMode(owner, owner.getMainHandItem(), 1, DisplayChange.NONE);
            test.assertTrue(item.survey(owner, HAND, origin), "First binding for MKE needs no replacement confirmation");
            var mke = VeinResonatorItem.token(remote);
            test.assertTrue(ledger.lookup(old).provider().equals(VeinSources.IE)
                    && ledger.lookup(mke).provider().equals(VeinSources.MKE), "Both providers remain bound");
            test.assertTrue(!item.survey(owner, HAND, origin) && mke.equals(VeinResonatorItem.token(remote)),
                    "Replacing a binding for the same provider still requires confirmation");
            test.assertTrue(item.survey(owner, HAND, origin) && ledger.lookup(mke) == null && ledger.lookup(old) != null,
                    "Confirmation retires only the active source");
            var replacement = VeinResonatorItem.token(remote);
            owner.setShiftKeyDown(true);
            item.use(level, owner, HAND);
            test.assertTrue(ledger.lookup(replacement) != null, "Unlink requires a second click");
            item.use(level, owner, HAND);
            test.assertTrue(ledger.lookup(replacement) == null && ledger.lookup(old) != null
                    && VeinResonatorItem.token(remote) == null && VeinResonatorItem.hasBindings(remote), "Clear only MKE");
            item.changeMode(owner, remote, -1, DisplayChange.NONE);
            test.assertTrue(old.equals(VeinResonatorItem.token(remote)), "The IE target remains on this same card");
        } finally {
            pool.clear();
            pool.addAll(saved);
            ExcavatorHandler.resetCache();
            level.setBlockAndUpdate(origin, previous);
        }
        test.succeed();
    }
}
