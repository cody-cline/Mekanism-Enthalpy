package dev.mekenthalpy.miner;

import dev.mekenthalpy.api.mining.VeinSource;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import dev.mekenthalpy.upgrade.MinerUpgrades;
import dev.mekenthalpy.upgrade.MinerUpgrades.Terms;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.Upgrade;
import mekanism.common.config.MekanismConfig;
import mekanism.common.content.miner.MinerItemStackFilter;
import mekanism.common.content.miner.ThreadMinerSearch;
import mekanism.common.inventory.container.MekanismContainer;
import mekanism.common.inventory.container.sync.SyncableByteArray;
import mekanism.common.tile.machine.TileEntityDigitalMiner;
import mekanism.common.util.MekanismUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Per-miner operation state. Physical search, native inventory and automatic ejection stay in MEK. */
public final class VirtualMiner {
    public static final String DATA = "mekenthalpy:virtual_miner";
    private final TileEntityDigitalMiner tile;
    private final MinerUpgrades upgrades;
    private Terms terms = Terms.STANDARD;
    private Terms paidTerms = Terms.STANDARD;
    private double remoteFactor = 1;
    private int conservationCredit;
    private boolean virtual;
    private boolean running;
    private boolean basic;
    private boolean paidSilk;
    private boolean paidVariable;
    private boolean silkAvailable;
    private boolean silkApplied;
    private int silkMultiplier = 1;
    private int selected;
    private CompoundTag alternate;
    private UUID owner;
    private String core = "";
    private String source = "";
    private MinerView.Source sourceView = MinerView.Source.DEFAULT;
    private Search search;
    private BlockPos foundColumn;
    private BlockPos extraction;
    private BlockPos paidColumn;
    private long nextSearch;
    private final Set<ResourceLocation> samples = new HashSet<>();
    private long paid;
    private int worked;
    // A paid round keeps its original speed. Unversioned saves always used a multiplier of one.
    private int paidSpeed = 1;
    private int roundSpeed = 1;
    private Remainder remainder = Remainder.EMPTY;
    private Remainder nextRemainder = Remainder.EMPTY;
    // The price the present shares of work and power belong to.
    private int paidTicks;
    private long paidJoules;
    // Jobs saved with another price version can never match, so they start over instead of locking the miner.
    private static final int PRICE_VERSION = 3;
    private String contract = "";
    private String status = "idle";
    private String label = "";
    private String name = "";
    private String target = "";
    private boolean external;
    private boolean remote;
    private boolean enabled;
    private long balance;
    private Quote quote;
    private List<MinerView.Entry> entries = List.of();
    private List<VeinRules.Product> options = List.of();
    private MinerView client = MinerView.EMPTY;
    private long queued = -1;
    private long refresh = -1;
    private VeinRules rules;
    private Plan cached;

    public VirtualMiner(TileEntityDigitalMiner tile) {
        this.tile = tile;
        upgrades = new MinerUpgrades(tile);
    }

    public MinerUpgrades.Profile upgrades() {
        return upgrades.current();
    }

    public boolean virtual() { return virtual; }
    public boolean hasSettings() { return virtual || alternate != null || owner != null; }
    public boolean running() { return virtual && running; }
    public long paid() { return paid; }
    public long demand() {
        return tile.getLevel() instanceof ServerLevel ? (quote == null ? 0 : quote.perTick) : client.perTick();
    }
    public double linkSurcharge() { return terms.remoteSurcharge(); }
    public String status() { return status; }
    public MinerView client() { return client; }
    public String address() { return tile.getLevel().dimension().location() + "/" + tile.getBlockPos().asLong(); }

    public void track(MekanismContainer menu) {
        menu.track(SyncableByteArray.create(() -> snapshot().pack(), bytes -> {
            client = MinerView.unpack(bytes);
            virtual = client.virtual();
            running = client.running();
        }));
    }

    public MinerView snapshot() {
        if (!(tile.getLevel() instanceof ServerLevel level) || tile.isRemoved()) return MinerView.EMPTY;
        var profile = upgrades.current();
        if (!virtual) {
            var part = MachineUpgrades.activeResonator(tile, MachineUpgrades.stats(tile));
            var physical = new MinerView.Effects(1, 0, 0, tile.getSilkTouch() ? 0 : profile.fortune(), profile.silkCost(), 1);
            return new MinerView(!part.isEmpty(), false, tile.isRunning(),
                    part.getItem() instanceof VeinResonatorItem resonator && resonator.remote(), false, false,
                    "idle", "", "", "", 0, 0, 0, tile.getEnergyContainer().getEnergyPerTick(), 0, 0,
                    MekanismConfig.general.minerSilkMultiplier.get(), true, tile.getSilkTouch(), false, List.of(), physical, MinerView.Source.DEFAULT);
        }
        if (!running && (rules != VeinRules.get(level) || refresh <= level.getGameTime())) prepare(level, false);
        var effects = new MinerView.Effects(terms.batches(), terms.conservation(), conservationCredit, 0,
                silkApplied ? terms.silkCost() : profile.silkCost(), remoteFactor);
        return new MinerView(enabled, true, running, remote, external, basic, status, name, label, target, balance, paid,
                quote == null ? 0 : quote.joules, quote == null ? 0 : quote.perTick, quote == null ? 0 : quote.ticks, selected, silkMultiplier, silkAvailable,
                silkApplied, !external && !contract.isEmpty() && paidSilk != tile.getSilkTouch(), entries, effects, sourceView);
    }

    public void invalidate() {
        cached = null;
        refresh = -1;
    }

    private void changed() {
        invalidate();
        tile.markForSave();
    }

    public void start() {
        if (virtual && !running && tile.getLevel() instanceof ServerLevel level) {
            running = true;
            changed();
            prepare(level, true);
        }
    }

    public void stop() {
        running = false;
        queued = -1;
        status = "idle";
        tile.setActive(false);
        changed();
    }

    public void reset() {
        stop();
        clearPayment();
    }

    private void clearPayment() {
        contract = "";
        paid = 0;
        worked = 0;
        paidSpeed = 1;
        paidSilk = false;
        paidVariable = false;
        paidTerms = Terms.STANDARD;
        paidColumn = null;
    }

    /** A newly installed bound resonator selects the virtual plan. Never start mining or cancel a physical search. */
    public void bindingInstalled() {
        if (!(tile.getLevel() instanceof ServerLevel level) || tile.isRemoved() || running || tile.isRunning()
                || !contract.isEmpty() || tile.searcher.state != ThreadMinerSearch.State.IDLE || tile.searcher.isAlive()
                || tile.hasOverflow() || tile.getToMine() > 0) return;
        var part = MachineUpgrades.activeResonator(tile, MachineUpgrades.stats(tile));
        var token = VeinResonatorItem.token(part);
        if (token != null) {
            var binding = VeinLedger.get(level).lookup(token);
            if (binding == null || !binding.owner().equals(tile.getOwnerUUID())
                    || !(part.getItem() instanceof VeinResonatorItem item) || item.remote() != binding.remote()) return;
        } else if (!VeinResonatorItem.hasBindings(part)) return;
        selected = 0;
        basic = false;
        if (virtual) {
            changed();
            prepare(level, true);
        } else {
            switchMode(level);
        }
    }

    private void switchMode(ServerLevel level) {
        swapFilters(level);
        virtual = !virtual;
        source = "";
        status = "idle";
        search = null;
        changed();
        if (virtual) prepare(level, true);
    }

    public boolean control(ServerPlayer actor, VirtualMining.Action action) {
        if (!(tile.getLevel() instanceof ServerLevel level) || actor.serverLevel() != level || tile.isRemoved()
                || tile.searcher.state != ThreadMinerSearch.State.IDLE || tile.searcher.isAlive() || running || tile.isRunning()) {
            return notify(actor, "stop_first");
        }
        if (action == VirtualMining.Action.DISCARD && virtual) {
            reset();
            return true;
        }
        if (paid > 0 || worked > 0) return notify(actor, "locked_job");
        var part = MachineUpgrades.activeResonator(tile, MachineUpgrades.stats(tile));
        if (action == VirtualMining.Action.MODE) {
            if (!virtual && part.isEmpty()) return notify(actor, "component");
            if (!virtual && (tile.hasOverflow() || tile.getToMine() > 0)) return notify(actor, "stop_first");
            switchMode(level);
            return true;
        }
        if (!virtual || part.isEmpty()) return notify(actor, "component");
        if (!Objects.equals(tile.getOwnerUUID(), actor.getUUID())) return notify(actor, "denied");
        if (action == VirtualMining.Action.SOURCE) {
            if (!(part.getItem() instanceof VeinResonatorItem resonator) || resonator.remote()
                    || VeinResonatorItem.hasBindings(part)) return notify(actor, "source_locked");
            var zone = VeinRules.get(level).zone(level);
            if (zone == null) return notify(actor, "disabled");
            var choices = VeinSources.available(level, zone);
            if (choices.isEmpty()) return notify(actor, "disabled");
            var current = VeinResonatorItem.preferred(part);
            if (current == null) current = source.isEmpty() ? choices.getFirst() : VeinSources.id(source);
            var next = VeinSources.next(choices, current);
            if (next.equals(current) || !MachineUpgrades.selectLocalSource(tile, next)) return false;
            source = VeinSources.key(next);
            search = null;
            core = "";
            basic = false;
            selected = 0;
            changed();
            prepare(level, true);
            return true;
        }
        prepare(level, true);
        switch (action) {
            case LAYER -> {
                if (external) return false;
                basic = !basic;
                selected = 0;
            }
            case SELECT -> {
                if (external || options.isEmpty()) return false;
                selected = (selected + 1) % (options.size() + 1);
            }
            case CALIBRATE -> {
                if (external) return false;
                boolean added = false;
                for (var product : options) {
                    if (product.sample() && carries(actor, product.normal().item())) added |= samples.add(product.normal().id());
                }
                if (!added) return notify(actor, "need_sample");
                actor.displayClientMessage(VirtualMining.text("calibrated"), true);
            }
            case READ_CORE -> {
                if (!sourceView.needsCore() || sourceView.bound() || remote || !VirtualMining.allowed(level, tile.getBlockPos(), actor.getUUID(), false)) return false;
                try {
                    var site = ImmersiveVeins.query(level, tile.getBlockPos());
                    if (site == null || !(site.matches(actor.getMainHandItem()) || site.matches(actor.getOffhandItem())
                            || site.matches(actor.containerMenu.getCarried()))) return notify(actor, "core");
                    core = coreKey(level, tile.getBlockPos(), site);
                    actor.displayClientMessage(VirtualMining.text("core_ok"), true);
                } catch (ImmersiveVeins.Unavailable error) {
                    return notify(actor, "unavailable");
                }
            }
            default -> { return false; }
        }
        changed();
        prepare(level, true);
        return true;
    }

    private static boolean carries(ServerPlayer actor, net.minecraft.world.item.Item item) {
        return actor.getMainHandItem().is(item) || actor.getOffhandItem().is(item) || actor.containerMenu.getCarried().is(item);
    }

    private static boolean notify(ServerPlayer player, String key) {
        player.displayClientMessage(VirtualMining.text(key), true);
        return false;
    }

    private void swapFilters(ServerLevel level) {
        var manager = tile.getFilterManager();
        var current = new CompoundTag();
        manager.writeToNBT(level.registryAccess(), current);
        current.putBoolean("inverse", tile.getInverse());
        current.putBoolean("silk", tile.getSilkTouch());
        // An existing physical silk setting must not silently raise the first virtual bill.
        boolean restoreSilk = alternate != null && alternate.getBoolean("silk");
        if (tile.getSilkTouch() != restoreSilk) tile.toggleSilkTouch();
        if (alternate != null) {
            manager.readFromNBT(level.registryAccess(), alternate);
            if (tile.getInverse() != alternate.getBoolean("inverse")) tile.toggleInverse();
        } else {
            // First opt-in copies the selection, never the physical replacement requirements.
            for (var filter : manager.getFilters()) {
                filter.requiresReplacement = false;
                filter.replaceTarget = Items.AIR;
            }
        }
        alternate = current;
    }

    private static String coreKey(ServerLevel level, BlockPos p, VeinSource.Site site) {
        return level.dimension().location() + "/" + p.getX() + "/" + p.getZ() + "/" + site.fingerprint();
    }

    public record Quote(int ticks, long joules, long perTick) {
        public static Quote of(TileEntityDigitalMiner tile, VeinRules.Cost cost, boolean remote, boolean cross) {
            var settings = Terms.of(MinerBridge.of(tile).upgrades(), false, false, false, remote);
            var base = basePrice(tile, cost, remote, cross, false, settings);
            return base == null ? null : base.accelerate(cost.speedMultiplier(), 0);
        }

        private static Quote basePrice(TileEntityDigitalMiner tile, VeinRules.Cost cost, boolean remote, boolean cross, boolean silk, Terms settings) {
            double speed = MachineUpgrades.speed(tile);
            double energy = Math.pow(MekanismConfig.general.maxUpgradeMultiplier.get(), MekanismUtils.fractionUpgrades(tile, Upgrade.ENERGY));
            double factor = !remote ? 1 : settings.remoteMultiplier(cross ? cost.cross() : cost.same());
            double required = Math.max(cost.minimum(), cost.joules() * (speed * MachineUpgrades.amplifierPower(tile) / energy)) * factor;
            if (silk) required *= Math.max(1, cost.silkMultiplier() * settings.silkCost());
            double duration = cost.ticks() * cost.referenceRate() / speed;
            if (!Double.isFinite(required) || required <= 0 || required >= Long.MAX_VALUE
                    || !Double.isFinite(duration) || duration <= 0 || duration > Integer.MAX_VALUE) return null;
            long unit = (long) Math.ceil(required);
            if (unit > Long.MAX_VALUE / settings.batches()) return null;
            long joules = unit * settings.batches();
            int ticks = Math.max(1, (int) Math.ceil(duration));
            return new Quote(ticks, joules, Math.ceilDiv(joules, ticks));
        }

        private Quote accelerate(int multiplier, int credit) {
            if (multiplier == 1) return this;
            int duration = Math.max(1, Math.ceilDiv(ticks - credit, multiplier));
            return new Quote(duration, joules, Math.ceilDiv(joules, duration));
        }

        long due(int elapsed, long paid) {
            long n = Math.min(ticks, (long) elapsed + 1);
            // Avoid both a rounded-up early finish and overflow from joules * n.
            long budget = (joules / ticks) * n + (joules % ticks) * n / ticks;
            return Math.min(perTick, Math.max(0, budget - paid));
        }
    }

    private record Remainder(String key, int credit) {
        private static final Remainder EMPTY = new Remainder("", 0);
    }

    private Quote price(VeinRules.Cost cost, boolean cross, boolean silk, String origin, ResourceLocation id) {
        var base = Quote.basePrice(tile, cost, remote, cross, silk, terms);
        roundSpeed = contract.isEmpty() ? cost.speedMultiplier() : paidSpeed;
        nextRemainder = Remainder.EMPTY;
        if (base == null || roundSpeed == 1) return base;
        if (base.ticks() <= roundSpeed || base.ticks() % roundSpeed == 0) return base.accelerate(roundSpeed, 0);

        // Each paid delivery still owns a full charge and a single roll. Carry only the rounding
        // difference, e.g. eight 13-tick buckets at 8x use 13 ticks instead of 16.
        String key = hash(origin + "/" + id + "/" + base + "/" + roundSpeed);
        int credit = key.equals(remainder.key()) && remainder.credit() < roundSpeed ? remainder.credit() : 0;
        var faster = base.accelerate(roundSpeed, credit);
        int left = (int) ((long) faster.ticks() * roundSpeed + credit - base.ticks());
        if (left > 0) nextRemainder = new Remainder(key, left);
        return faster;
    }

    private record Yield(VeinRules.Material item, int richMultiplier, VeinVariation.Range range, int index) {}

    /** Preflight the complete delivery for the number of rich credits actually available, including mixed cycles. */
    private static final class Delivery {
        private final List<Yield> yields;
        private final int batches;
        private final boolean rich;
        private int cachedCredits = -1;
        private List<ItemStack> stacks = List.of();

        Delivery(List<Yield> yields, int batches, boolean rich) {
            this.yields = yields;
            this.batches = batches;
            this.rich = rich;
        }

        List<ItemStack> draw(VeinLedger.Reserve reserve, int credits) {
            var result = new ArrayList<ItemStack>();
            for (var entry : yields) {
                int count = 0;
                for (int batch = 0; batch < batches; batch++) {
                    count += reserve.amount(entry.range, entry.index, batch) * (batch < credits ? entry.richMultiplier : 1);
                }
                add(result, entry.item(), count);
            }
            return result;
        }

        // Reserve room for the upper bound, without revealing or advancing the next roll.
        List<ItemStack> forCredits(int credits) {
            if (cachedCredits != credits) {
                var result = new ArrayList<ItemStack>();
                for (var entry : yields) {
                    add(result, entry.item(), entry.range.max() * (batches + credits * (entry.richMultiplier() - 1)));
                    if (result.size() > 27) break;
                }
                stacks = result;
                cachedCredits = credits;
            }
            return stacks;
        }
    }

    private record Plan(String fingerprint, String key, VeinRules.Zone zone, VeinLedger.Reserve reserve,
                        Delivery delivery, VeinSource.Site site) {
        int credits(long time) {
            return delivery != null && delivery.rich ? Math.min(delivery.batches, reserve.balance(time, zone)) : 0;
        }

        boolean fits(TileEntityDigitalMiner tile, long time) {
            if (site == null) {
                var stacks = delivery.forCredits(credits(time));
                return stacks.size() <= 27 && tile.canInsert(stacks);
            }
            for (var outcome : site.outcomes()) if (!tile.canInsert(outcome)) return false;
            return true;
        }
    }

    private Plan pause(String reason) {
        if (running && (reason.equals("local_distance") || reason.equals("local_dimension"))) {
            running = false;
            tile.setActive(false);
            tile.markForSave();
        }
        status = reason;
        return null;
    }

    /** New parts change the speed and price of a job at once. Its finished and paid shares stay the same. */
    private void followPrice() {
        worked = Math.min(quote.ticks - 1, (int) ((double) worked * quote.ticks / paidTicks));
        paid = Math.min(quote.joules - 1, (long) ((double) paid * quote.joules / paidJoules));
        paidTicks = quote.ticks;
        paidJoules = quote.joules;
        tile.markForSave();
    }

    private Plan prepare(ServerLevel level, boolean commit) {
        rules = VeinRules.get(level);
        refresh = level.getGameTime() + 10;
        name = label = target = "";
        terms = Terms.STANDARD;
        remoteFactor = 1;
        conservationCredit = 0;
        silkAvailable = silkApplied = false;
        silkMultiplier = 1;
        external = false;
        remote = false;
        sourceView = MinerView.Source.DEFAULT;
        balance = 0;
        quote = null;
        entries = List.of();
        options = List.of();
        cached = null;
        var part = MachineUpgrades.activeResonator(tile, MachineUpgrades.stats(tile));
        enabled = !part.isEmpty();
        if (!(part.getItem() instanceof VeinResonatorItem item)) return pause("component");
        remote = item.remote();
        UUID machineOwner = tile.getOwnerUUID();
        if (machineOwner == null) return pause("denied");
        if (!machineOwner.equals(owner)) {
            samples.clear();
            owner = machineOwner;
            core = "";
            tile.markForSave();
        }

        var ledger = VeinLedger.get(level);
        var world = level;
        var pos = tile.getBlockPos();
        VeinLedger.Binding binding = null;
        var token = VeinResonatorItem.token(part);
        if (token == null && (remote || VeinResonatorItem.hasBindings(part))) {
            var selectedSource = VeinResonatorItem.preferred(part);
            if (selectedSource != null) {
                external = !VeinSources.MKE.equals(selectedSource);
                sourceView = new MinerView.Source(selectedSource, false, false, false, false);
            }
            return pause("unbound");
        }
        if (token != null) {
            binding = ledger.lookup(token);
            if (binding == null || !binding.owner().equals(owner) || binding.remote() != remote) return pause("denied");
            external = !VeinSources.MKE.equals(binding.provider());
            sourceView = new MinerView.Source(binding.provider(), false, false, false, true);
            pos = binding.pos();
            target = binding.dimension() + " · " + pos.toShortString();
            if (!remote) {
                if (!binding.dimension().equals(level.dimension().location())) return pause("local_dimension");
                // Horizontal block coordinates only. A different height or an adjacent region is fine.
                long dx = (long) pos.getX() - tile.getBlockPos().getX();
                long dz = (long) pos.getZ() - tile.getBlockPos().getZ();
                sourceView = sourceView.withDistance(dx * dx + dz * dz);
                if (sourceView.horizontalSquared() > VeinResonatorItem.LOCAL_RADIUS * VeinResonatorItem.LOCAL_RADIUS) return pause("local_distance");
            }
            world = level.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, binding.dimension()));
            if (world == null) return pause("unavailable");
        }
        var zone = rules.zone(world);
        if (zone == null || remote && (!zone.allowRemote() || level != world && !zone.allowCrossDimension())) return pause("disabled");
        if (!VirtualMining.allowed(world, pos, owner, remote)) return pause("denied");
        var choices = VeinSources.available(world, zone);
        var provider = binding == null ? VeinResonatorItem.preferred(part) : binding.provider();
        if (provider == null && !source.isEmpty()) provider = VeinSources.id(source);
        if (provider == null) {
            if (choices.isEmpty()) return pause("disabled");
            provider = choices.getFirst();
        }
        external = !VeinSources.MKE.equals(provider);
        var key = VeinSources.key(provider);
        sourceView = new MinerView.Source(provider, binding == null && !remote && !choices.isEmpty() && (choices.size() > 1 || !choices.contains(provider)),
                VeinSources.core(provider, zone), VeinSources.regional(provider, zone), binding != null).withDistance(sourceView.horizontalSquared());
        if (!choices.contains(provider)) return pause(zone.providers().contains(provider) ? "unavailable" : "disabled");
        if (!contract.isEmpty() && !source.isEmpty() && !key.equals(source)) return pause("changed");
        if (commit && !source.equals(key)) {
            source = key;
            tile.markForSave();
        }
        Plan plan;
        try {
            var point = binding != null ? binding.extraction() : localColumn(world, pos, zone, provider);
            if (point == null) return pause("empty");
            if (!VeinSources.validColumn(world, pos, point, provider, zone)) return pause("changed");
            if (!point.equals(pos) && !VirtualMining.allowed(world, point, owner, remote)) return pause("denied");
            extraction = point;
            String column = world.dimension().location() + " · " + point.toShortString();
            if (binding == null) target = column;
            var prefix = owner + "/" + column + "/" + remote + "/" + key;
            plan = external ? external(level, world, point, zone, binding, prefix, provider)
                    : deposit(level, world, point, zone, binding, prefix, commit);
        } catch (RuntimeException | LinkageError error) {
            if (!external) throw error;
            VeinSources.report(provider, error);
            return pause("unavailable");
        }
        if (plan == null) return null;
        if (quote == null) return pause("disabled");
        if (!contract.isEmpty()) {
            if (!contract.equals(plan.fingerprint)) return pause("locked_job");
            if (paidTicks != quote.ticks || paidJoules != quote.joules) followPrice();
        }
        status = running ? "working" : "idle";
        if (commit) cached = plan;
        return plan;
    }

    private record Search(ResourceLocation provider, ResourceLocation dimension, BlockPos origin, VeinRules.Zone zone) {}

    private BlockPos localColumn(ServerLevel world, BlockPos pos, VeinRules.Zone zone, ResourceLocation provider) {
        if (!external) return pos;
        // Old paid IE orders have no stored column. Their only valid target was the exact machine column.
        if (!contract.isEmpty()) return paidColumn == null ? pos : paidColumn;
        if (!VeinSources.regional(provider, zone)) return pos;
        var key = new Search(provider, world.dimension().location(), pos, zone);
        if (!key.equals(search) || foundColumn == null && world.getGameTime() >= nextSearch) {
            foundColumn = VeinSources.locate(world, pos, provider, zone);
            nextSearch = world.getGameTime() + 100;
            search = key;
        }
        return foundColumn;
    }

    private Plan deposit(ServerLevel level, ServerLevel world, BlockPos pos, VeinRules.Zone zone,
                         VeinLedger.Binding binding, String prefix, boolean commit) {
        var reserve = VeinLedger.get(level).region(world, pos, rules, zone, commit);
        if (reserve == null) return pause("empty");
        var first = reserve.layer(false) == null ? reserve.layer(true) : reserve.layer(false);
        if (binding != null && !binding.fingerprint().equals(String.valueOf(first))) return pause("changed");
        // A custom region may supply only the base layer. The card still points to a valid deposit.
        if (!basic && first != null && reserve.layer(false) == null) basic = true;
        var id = reserve.layer(basic);
        if (id == null) return pause("empty");
        var vein = rules.existing(zone, id);
        if (vein == null) return pause("disabled");
        name = id.toString();
        label = vein.name();
        var cost = rules.cost(vein.costId());
        silkMultiplier = cost.silkMultiplier();
        // A toggle, including a computer-controlled change, only affects the next unpaid batch.
        boolean silk = contract.isEmpty() ? tile.getSilkTouch() : paidSilk;
        balance = basic ? 0 : reserve.balance(level.getServer().overworld().getGameTime(), zone);
        // A fixed-yield job paid before this feature finishes with the exact previous contract.
        var deposit = !contract.isEmpty() && !paidVariable ? VeinVariation.Deposit.fixed(rules.products(vein))
                : reserve.deposit(rules, vein, commit);
        sourceView = sourceView.withGrade(deposit.grade());
        options = deposit.products();
        var rows = new ArrayList<MinerView.Entry>();
        var yields = new ArrayList<Yield>();
        boolean anyBonus = false;
        boolean locked = false;
        var outputs = new StringBuilder();
        int index = 0;
        for (var product : options) {
            var material = product.result(silk);
            var sample = product.normal().id();
            boolean needsSample = product.sample() && !samples.contains(sample);
            index++;
            boolean include = selected > 0 ? selected == index : matches(material.stack(), product);
            var range = deposit.range(product, silk);
            rows.add(new MinerView.Entry(material.id(), range.min(), needsSample ? sample : null, include, range.max(),
                    product == deposit.associate()));
            silkAvailable |= product.canSilk();
            if (!include) continue;
            if (needsSample) {
                locked = true;
                continue;
            }
            silkApplied |= silk && product.canSilk();
            int bonus = basic || product.sample() ? 1 : zone.richMultiplier();
            anyBonus |= bonus > 1;
            yields.add(new Yield(material, bonus, range, index));
            outputs.append('/').append(material.id()).append('*').append(material.count()).append('*').append(bonus);
            if (deposit.grade() > 0) outputs.append('@').append(index).append(':').append(range.min()).append('-').append(range.max());
        }
        entries = List.copyOf(rows);
        boolean rich = anyBonus && zone.richCapacity() > 0;
        double link = !remote ? 1 : level != world ? cost.cross() : cost.same();
        var current = Terms.of(upgrades.current(), true, rich, silkApplied && silkMultiplier > 1, link > 1);
        if (yields.isEmpty()) return pause(locked ? "need_sample" : "no_match");
        if (!contract.isEmpty() && !paidTerms.available(current, silkMultiplier)) return pause("locked_job");
        terms = contract.isEmpty() ? current : paidTerms;
        var delivery = new Delivery(yields, terms.batches(), rich);
        // A tight inventory can start a smaller job. Never resize after the first payment.
        if (contract.isEmpty()) {
            while (terms.batches() > 1) {
                // A long interruption can refill the reserve. Even then a paid cycle must fit an empty miner.
                int mostRich = rich ? Math.min(terms.batches(), zone.richCapacity()) : 0;
                if (delivery.forCredits(mostRich).size() <= 27
                        && tile.canInsert(delivery.forCredits(Math.min(mostRich, (int) balance)))) break;
                terms = terms.withBatches(terms.batches() - 1);
                delivery = new Delivery(yields, terms.batches(), rich);
            }
        }
        if (rich) conservationCredit = reserve.conservationCredit();
        remoteFactor = terms.remoteMultiplier(link);
        quote = price(cost, level != world, silkApplied, prefix, id);
        if (quote == null) return pause("disabled");
        var fingerprint = new StringBuilder(prefix).append('/').append(id).append('/').append(outputs);
        if (!terms.equals(Terms.STANDARD)) fingerprint.append('/').append(terms);
        return new Plan(hash(fingerprint.toString()), VeinLedger.Region.at(world, pos).toString(), zone, reserve, delivery, null);
    }

    private static void add(List<ItemStack> into, VeinRules.Material product, int count) {
        var stack = new ItemStack(product.item());
        int limit = Math.max(1, stack.getMaxStackSize());
        // More than 27 split stacks always fails the entire preflight, never deliver a truncated batch.
        for (int left = count; left > 0 && into.size() <= 27; left -= limit) {
            into.add(stack.copyWithCount(Math.min(left, limit)));
        }
    }

    private boolean matches(ItemStack item, VeinRules.Product product) {
        var manager = tile.getFilterManager();
        if (!manager.hasEnabledFilters()) return true;
        var origin = product == null ? Block.byItem(item.getItem()) : product.source();
        boolean accepted = manager.anyEnabledMatch(filter -> {
            if (filter instanceof MinerItemStackFilter stack && (stack.getItemStack().is(item.getItem())
                    || product != null && stack.getItemStack().is(product.normal().item()))) return true;
            if (origin != Blocks.AIR && filter.canFilter(origin.defaultBlockState())) return true;
            if (product != null && product.sourceTag() != null) {
                for (var holder : BuiltInRegistries.BLOCK.getTagOrEmpty(product.sourceTag())) {
                    if (filter.canFilter(holder.value().defaultBlockState())) return true;
                }
            }
            return false;
        });
        return accepted != tile.getInverse();
    }

    private Plan external(ServerLevel level, ServerLevel world, BlockPos pos, VeinRules.Zone zone,
                          VeinLedger.Binding binding, String prefix, ResourceLocation provider) {
        var site = VeinSources.lookup(provider, world, pos);
        if (site == null) return pause("empty");
        if (site instanceof ImmersiveVeins.Site nativeSite) sourceView = sourceView.withMinerals(nativeSite.minerals());
        name = site.mineralId().toString();
        label = site.mineralId().getPath();
        balance = site.remaining();
        if (balance == 0) return pause("exhausted");
        if (binding != null && !binding.fingerprint().equals(site.fingerprint())) return pause("changed");
        if (sourceView.needsCore() && (binding == null ? !coreKey(world, pos, site).equals(core) : !binding.verifiedCore())) return pause("core");
        var cost = rules.cost(VeinSources.costId(provider, zone));
        if (cost == null) return pause("disabled");
        // External sites own their single attempt and reserve. Only the remote link affects this price.
        double link = !remote ? 1 : level != world ? cost.cross() : cost.same();
        var current = Terms.of(upgrades.current(), false, false, false, link > 1);
        if (!contract.isEmpty() && !paidTerms.available(current, silkMultiplier)) return pause("locked_job");
        terms = contract.isEmpty() ? current : paidTerms;
        remoteFactor = terms.remoteMultiplier(link);
        quote = price(cost, level != world, false, prefix, provider);
        if (!VeinSources.allowedDrops(site)) return pause("denied");
        if (site.ores().stream().noneMatch(ore -> matches(ore, null))) return pause("no_match");
        entries = site.ores().stream().limit(27).map(ore -> new MinerView.Entry(BuiltInRegistries.ITEM.getKey(ore.getItem()),
                ore.getCount(), null, true)).toList();
        String key = world.dimension().location() + "/" + site.fingerprint();
        if (!provider.equals(VeinSources.IE)) key = provider + "/" + key;
        // Depletion of one overlapping vein changes the live drops but does not reprice another paid bucket.
        var pool = site instanceof ImmersiveVeins.Site ie ? ie.contractResults() : site.outcomes();
        var start = prefix + "/" + key + "/";
        var suffix = terms.equals(Terms.STANDARD) ? "" : "/" + terms;
        String fingerprint = hash(start + pool + suffix);
        if (site instanceof ImmersiveVeins.Site && !contract.isEmpty() && !contract.equals(fingerprint)
                && contract.equals(hash(start + site.outcomes().stream().flatMap(List::stream).toList() + suffix))) {
            fingerprint = contract; // Older releases signed only the remaining live pools.
        }
        return new Plan(fingerprint, key, zone, null, null, site);
    }

    private static String hash(String value) {
        return UUID.nameUUIDFromBytes(value.getBytes(StandardCharsets.UTF_8)).toString();
    }

    public boolean tick() {
        if (!running() || !(tile.getLevel() instanceof ServerLevel level)) return false;
        if (!tile.canFunction() || tile.hasOverflow()) {
            status = tile.hasOverflow() ? "full" : "redstone";
            return false;
        }
        var now = level.getGameTime();
        if (queued == now) return false;
        if (refresh <= now || rules != VeinRules.get(level) || !Objects.equals(owner, tile.getOwnerUUID())) prepare(level, true);
        var plan = cached;
        if (plan == null) return false;
        long time = level.getServer().overworld().getGameTime();
        if (!plan.fits(tile, time)) {
            status = "full";
            return false;
        }
        var power = tile.getEnergyContainer();
        long due = quote.due(worked, paid);
        long available = power.extract(due, Action.SIMULATE, AutomationType.INTERNAL);
        if (power.isEmpty() || due > 0 && available == 0) {
            status = "power";
            return false;
        }
        if (worked + 1 >= quote.ticks && available >= quote.joules - paid) {
            queued = now;
            VirtualMining.ready(plan.key, this);
            return true;
        }
        if (available > 0) paid += power.extract(available, Action.EXECUTE, AutomationType.INTERNAL);
        worked = Math.min(quote.ticks - 1, worked + 1);
        if (contract.isEmpty()) {
            paidColumn = external ? extraction : null;
            paidSilk = tile.getSilkTouch();
            paidVariable = sourceView.grade() > 0;
            paidTerms = terms;
            paidSpeed = roundSpeed;
            paidTicks = quote.ticks;
            paidJoules = quote.joules;
        }
        contract = plan.fingerprint;
        status = available < due ? "limited" : "working";
        tile.markForSave();
        return true;
    }

    private static boolean sameDelivery(List<ItemStack> expected, List<ItemStack> actual) {
        if (expected.size() != actual.size()) return false;
        for (int i = 0; i < expected.size(); i++) if (!ItemStack.matches(expected.get(i), actual.get(i))) return false;
        return true;
    }

    void complete() {
        if (!running() || tile.isRemoved() || !(tile.getLevel() instanceof ServerLevel level) || queued != level.getGameTime()
                || !level.hasChunkAt(tile.getBlockPos()) || level.getBlockEntity(tile.getBlockPos()) != tile || tile.hasOverflow()) return;
        queued = -1;
        var expected = cached;
        var plan = prepare(level, true);
        if (expected == null || plan == null || !plan.fingerprint.equals(expected.fingerprint)) return;
        var power = tile.getEnergyContainer();
        long remaining = quote.joules - paid;
        if (remaining <= 0 || remaining > quote.perTick || power.extract(remaining, Action.SIMULATE, AutomationType.INTERNAL) != remaining) {
            status = "power";
            return;
        }
        long time = level.getServer().overworld().getGameTime();
        if (!plan.fits(tile, time)) {
            status = "full";
            return;
        }
        List<ItemStack> deliver;
        try {
            if (plan.site != null) {
                var draw = plan.site.draw();
                if (draw == null) {
                    // The live site still has ore, but IE selected an exhausted overlap. Complete
                    // this empty attempt once; never reuse its paid progress to roll another vein.
                    deliver = List.of();
                } else {
                    var result = draw.delivery().stream().map(ItemStack::copy).toList();
                    if (!result.isEmpty() && (plan.site.outcomes().stream().noneMatch(option -> sameDelivery(option, result))
                            || !tile.canInsert(result)) || !draw.deplete()) {
                        stop();
                        status = "unavailable";
                        return;
                    }
                    deliver = result;
                    if (balance > 0) balance--;
                }
            } else {
                int credits = plan.credits(time);
                deliver = sourceView.grade() > 0 ? plan.delivery.draw(plan.reserve, credits) : plan.delivery.forCredits(credits);
                if (!tile.canInsert(deliver)) return;
                if (credits > 0) {
                    if (!plan.reserve.spend(time, plan.zone, credits, terms.conservation())) return;
                    balance = plan.reserve.balance(time, plan.zone);
                    conservationCredit = plan.reserve.conservationCredit();
                }
            }
        } catch (RuntimeException | LinkageError error) {
            if (plan.site == null) throw error;
            VeinSources.report(sourceView.id(), error);
            stop();
            status = "unavailable";
            return;
        }
        // No world interaction between the final simulation and payment. Never expose a result on a short debit.
        if (power.extract(remaining, Action.EXECUTE, AutomationType.INTERNAL) != remaining) {
            stop();
            clearPayment();
            return;
        }
        if (plan.reserve != null && sourceView.grade() > 0) plan.reserve.delivered(plan.delivery.batches);
        remainder = nextRemainder;
        clearPayment();
        ((MinerBridge) tile).mekenthalpy$deliver(deliver);
        status = "working";
        changed();
    }

    public CompoundTag save() {
        var tag = new CompoundTag();
        if (!hasSettings()) return tag;
        tag.putBoolean("virtual", virtual);
        tag.putBoolean("running", running);
        tag.putBoolean("basic", basic);
        tag.putBoolean("paid_silk", paidSilk);
        if (paidVariable) tag.putBoolean("paid_variable", true);
        if (!paidTerms.equals(Terms.STANDARD)) tag.put("paid_mining", paidTerms.save());
        tag.putInt("selected", selected);
        tag.putLong("paid", paid);
        tag.putInt("worked", worked);
        if (!contract.isEmpty() && paidSpeed > 1) tag.putInt("paid_speed", paidSpeed);
        if (remainder.credit() > 0) {
            tag.putString("cadence_key", remainder.key());
            tag.putInt("cadence_credit", remainder.credit());
        }
        tag.putString("contract", contract);
        tag.putInt("price_version", PRICE_VERSION);
        if (!contract.isEmpty()) {
            tag.putInt("paid_ticks", paidTicks);
            tag.putLong("paid_joules", paidJoules);
        }
        tag.putString("core", core);
        tag.putString("source", source);
        if (paidColumn != null) tag.putLong("paid_column", paidColumn.asLong());
        if (owner != null) tag.putUUID("owner", owner);
        if (alternate != null) tag.put("alternate", alternate.copy());
        var list = new ListTag();
        for (var sample : samples) list.add(StringTag.valueOf(sample.toString()));
        tag.put("samples", list);
        return tag;
    }

    public void load(CompoundTag tag) {
        virtual = tag.getBoolean("virtual");
        running = virtual && tag.getBoolean("running");
        basic = tag.getBoolean("basic");
        paidSilk = tag.getBoolean("paid_silk");
        paidVariable = tag.getBoolean("paid_variable");
        selected = Math.clamp(tag.getInt("selected"), 0, 27);
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
        contract = tag.getInt("price_version") == PRICE_VERSION ? tag.getString("contract") : "";
        paidTerms = contract.isEmpty() ? Terms.STANDARD : Terms.read(tag.getCompound("paid_mining"));
        paid = contract.isEmpty() ? 0 : Math.max(0L, tag.getLong("paid"));
        worked = contract.isEmpty() ? 0 : Math.max(0, tag.getInt("worked"));
        paidTicks = Math.max(1, tag.getInt("paid_ticks"));
        paidJoules = Math.max(1, tag.getLong("paid_joules"));
        paidSpeed = contract.isEmpty() ? 1 : Math.clamp(tag.getInt("paid_speed"), 1, 1024);
        remainder = new Remainder(tag.getString("cadence_key"), Math.clamp(tag.getInt("cadence_credit"), 0, 1023));
        nextRemainder = Remainder.EMPTY;
        core = tag.getString("core");
        source = tag.getString("source");
        paidColumn = !contract.isEmpty() && tag.contains("paid_column", Tag.TAG_LONG) ? BlockPos.of(tag.getLong("paid_column")) : null;
        search = null;
        foundColumn = null;
        alternate = tag.contains("alternate", Tag.TAG_COMPOUND) ? tag.getCompound("alternate").copy() : null;
        samples.clear();
        for (var value : tag.getList("samples", Tag.TAG_STRING)) {
            var id = ResourceLocation.tryParse(value.getAsString());
            if (id != null) samples.add(id);
        }
        queued = -1;
        invalidate();
    }

    public void saveToItem(ItemStack drop) {
        var data = save();
        if (data.isEmpty()) return;
        data.putBoolean("running", false);
        CustomData.update(DataComponents.CUSTOM_DATA, drop, tag -> tag.put(DATA, data));
    }

    public void restore(CustomData data) {
        var tag = data.copyTag();
        if (tag.contains(DATA, Tag.TAG_COMPOUND)) load(tag.getCompound(DATA));
    }
}
