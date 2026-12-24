package dev.mekenthalpy.tests;

import dev.mekenthalpy.api.mining.VeinSource;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.miner.MinerBridge;
import dev.mekenthalpy.miner.VeinCatalogue;
import dev.mekenthalpy.miner.VeinLedger;
import dev.mekenthalpy.miner.VeinResonatorItem;
import dev.mekenthalpy.miner.VeinSources;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tile.machine.TileEntityDigitalMiner;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpyveinqa")
@PrefixGameTestTemplate(false)
public final class ExternalVeinSourceTest {
    private static final ResourceLocation ID = ResourceLocation.parse("packprobe:external");

    @GameTest(template = "phase2", batch = "customSource")
    public static void optionalAdapterWithItsOwnPriceAndFiniteSupply(GameTestHelper test) {
        var spent = new AtomicBoolean();
        VeinSources.register(ID, new VeinSource() {
            public ResourceLocation costId() { return ResourceLocation.parse("packprobe:cheap"); }
            public boolean available(ServerLevel level) { return level.dimension().equals(Level.END); }
            public Site lookup(ServerLevel level, BlockPos column) {
                return new Site() {
                    public ResourceLocation mineralId() { return ResourceLocation.parse("packprobe:quartz"); }
                    public String fingerprint() { return "quartz@" + column.asLong(); }
                    public long remaining() { return spent.get() ? 0 : 1; }
                    public List<ItemStack> ores() { return List.of(new ItemStack(Items.QUARTZ, 2)); }
                    public List<List<ItemStack>> outcomes() { return List.of(List.of(new ItemStack(Items.QUARTZ, 2), new ItemStack(Items.CLAY_BALL))); }
                    public Draw draw() {
                        return new Draw() {
                            public List<ItemStack> delivery() { return outcomes().getFirst(); }
                            public boolean deplete() { return spent.compareAndSet(false, true); }
                        };
                    }
                };
            }
        });
        var level = test.getLevel();
        test.assertTrue(VeinCatalogue.list(level.getServer()).stream().noneMatch(VeinCatalogue.Card::ie),
                "No IE cards or class-loading dependency in the base profile");
        var end = level.getServer().getLevel(Level.END);
        var owner = MinerOwner.create(test);
        var visitor = new FakePlayer(end, owner.getGameProfile());
        var at = new BlockPos(-16, 95, 22);
        var before = end.getBlockState(at);
        var hand = InteractionHand.MAIN_HAND;
        var item = EnthalpyItems.REMOTE_VEIN_RESONATOR.get();
        var part = new ItemStack(item);
        try {
            end.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
            visitor.setPos(at.getCenter());
            visitor.setItemInHand(hand, part);
            item.changeMode(visitor, part, 1, mekanism.common.item.interfaces.IModeItem.DisplayChange.NONE);
            test.assertTrue(item.survey(visitor, hand, at) && VeinLedger.get(level)
                    .lookup(VeinResonatorItem.token(part)).provider().equals(ID), "Skip unavailable optional adapters");
        } finally {
            end.setBlockAndUpdate(at, before);
        }
        var local = new BlockPos(2, 1, 2);
        test.setBlock(local, MekanismBlocks.DIGITAL_MINER.get());
        var tile = (TileEntityDigitalMiner) test.getBlockEntity(local);
        tile.setOwnerUUID(owner.getUUID());
        var endToken = VeinResonatorItem.token(part);
        visitor.setItemInHand(hand, ItemStack.EMPTY);
        owner.setPos(tile.getBlockPos().getCenter());
        owner.setItemInHand(hand, part);
        item.changeMode(owner, part, 1, mekanism.common.item.interfaces.IModeItem.DisplayChange.NONE);
        test.assertTrue(item.survey(owner, hand, tile.getBlockPos()), "Record MKE in the home dimension");
        var localToken = VeinResonatorItem.token(part);
        test.assertTrue(VeinLedger.get(level).lookup(localToken).provider().equals(VeinSources.MKE), "Separate MKE record");
        item.changeMode(owner, part, 1, mekanism.common.item.interfaces.IModeItem.DisplayChange.NONE);
        test.assertTrue(endToken.equals(VeinResonatorItem.token(part)) && VeinLedger.get(level).lookup(localToken) != null,
                "Select the bound End-only adapter outside its survey dimension without evicting MKE");
        MachineUpgrades.installComponent(tile, EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT.toStack());
        MachineUpgrades.installAugment(tile, 0, part);
        var state = MinerBridge.of(tile);
        test.assertTrue(state.virtual() && !state.running() && state.snapshot().external()
                && !state.snapshot().ie() && state.snapshot().source().id().equals(ID)
                && state.snapshot().energy() == 48_000 && !state.snapshot().silkAvailable(), "Use the adapter's cross-dimensional price");
        tile.getEnergyContainer().setEnergy(96_000);
        tile.start();
        test.runAfterDelay(12, () -> {
            test.assertTrue(spent.get() && state.status().equals("exhausted") && tile.getEnergyContainer().getEnergy() == 48_000
                    && tile.getInventorySlots(null).stream().anyMatch(s -> s.getStack().is(Items.CLAY_BALL) && s.getCount() == 1)
                    && tile.getInventorySlots(null).stream().filter(s -> s.getStack().is(Items.QUARTZ)).mapToInt(s -> s.getCount()).sum() == 2,
                    "One paid native attempt with no free MKE fallback");
            tile.stop();
            test.succeed();
        });
    }
}
