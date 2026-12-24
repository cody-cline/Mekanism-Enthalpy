package dev.mekenthalpy.upgrade;

import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.config.UpgradeServerConfig;
import dev.mekenthalpy.integration.mekanism.AugmentableMachineEnergy;
import dev.mekenthalpy.integration.mekanism.AddonAdvancedFactory;
import dev.mekenthalpy.integration.mekanism.AugmentableEnergyBuffer;
import dev.mekenthalpy.integration.mekanism.AugmentableFluidTank;
import dev.mekenthalpy.integration.mekanism.MeSingleMachine;
import dev.mekenthalpy.integration.mekanism.MekanismMachineSupport;
import dev.mekenthalpy.integration.mekanism.MultiblockCapacities;
import dev.mekenthalpy.integration.mekanism.MultiblockGeneratorSupport;
import dev.mekenthalpy.integration.mekanism.NativeGenerator;
import dev.mekenthalpy.integration.mekanism.NativeStorageHolding;
import dev.mekenthalpy.integration.mekanism.NativeTankCapacity;
import dev.mekenthalpy.item.AugmentableEquipment;
import dev.mekenthalpy.item.HardenableEquipment;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.item.EquipmentAugment;
import dev.mekenthalpy.item.EquipmentIntegral;
import dev.mekenthalpy.item.Holding;
import dev.mekenthalpy.item.filter.IngressFilter;
import dev.mekenthalpy.item.filter.IngressFilterItem;
import dev.mekenthalpy.miner.MinerBridge;
import dev.mekenthalpy.miner.VeinResonatorItem;
import dev.mekenthalpy.machine.WorkArea;
import dev.mekenthalpy.recipe.ByproductChance;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.HashCommon;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import mekanism.api.math.MathUtils;
import mekanism.common.lib.multiblock.IMultiblock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import mekanism.common.block.prefab.BlockTile;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.machine.TileEntityDigitalMiner;
import mekanism.common.tile.interfaces.ISideConfiguration;
import mekanism.common.tile.component.config.slot.InventorySlotInfo;
import mekanism.common.tile.interfaces.IUpgradeTile;
import mekanism.common.util.MekanismUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Server-thread operations for a machine that opts in to the MKE upgrade system. */
public final class MachineUpgrades {
    public static final int SOCKET_COUNT = UpgradeRules.MAX_SLOTS;
    public static final int EJECTION_SOCKET = SOCKET_COUNT;
    public static final int AUGMENT_SLOT_COUNT = SOCKET_COUNT + 1;
    public static final int SPEED_SOCKETS = 3;
    public static final int MAX_CHANCE = 10_000;
    public static final int MAX_ENRICHMENT_ENERGY_MULTIPLIER = MAX_CHANCE << SOCKET_COUNT;
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, Enthalpy.MOD_ID);
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<InstalledUpgrades>> INSTALLED =
            ATTACHMENTS.register("installed_upgrades", () -> AttachmentType.builder(() -> InstalledUpgrades.EMPTY)
                    .serialize(InstalledUpgrades.CODEC, state -> !state.isEmpty()).build());
    static final DeferredHolder<AttachmentType<?>, AttachmentType<LaneBoosts>> PROCESSING_PROFILE =
            ATTACHMENTS.register("processing_profile", () -> AttachmentType.builder(() -> LaneBoosts.NONE)
                    .serialize(LaneBoosts.CODEC, boosts -> !boosts.isEmpty()).build());
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<LanePace>> LANE_PACE =
            ATTACHMENTS.register("lane_pace", () -> AttachmentType.builder(host -> new LanePace(lanes((BlockEntity) host))).build());
    private static final DeferredRegister.DataComponents ITEM_DATA = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Enthalpy.MOD_ID);
    private static final DeferredHolder<DataComponentType<?>, DataComponentType<CarriedUpgrades>> CARRIED =
            ITEM_DATA.registerComponentType("carried_upgrades", builder -> builder.persistent(CarriedUpgrades.CODEC));
    static final DeferredHolder<DataComponentType<?>, DataComponentType<NativeFactoryWork>> FACTORY_WORK =
            ITEM_DATA.registerComponentType("native_factory_work", builder -> builder.persistent(NativeFactoryWork.CODEC));
    private static final BigDecimal MAX_ENERGY = BigDecimal.valueOf(Long.MAX_VALUE);
    private static final Map<RecipeManager, StorageFactors> STORAGE_FACTORS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Stats BASE_STATS = baseStats(ProcessingBoost.NONE);

    private static Stats baseStats(ProcessingBoost boost) {
        return new Stats(0, 0, BigDecimal.ONE, BigDecimal.ONE,
            false, BigDecimal.ONE, 0, BigDecimal.ONE, false, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, 0, false,
            0, BigDecimal.ONE, false, false, ByproductChance.NONE, MAX_CHANCE, BigDecimal.ONE, BigDecimal.ONE,
            Optional.empty(), BigDecimal.ONE, MAX_CHANCE, MAX_CHANCE,
            boost, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ONE, BigDecimal.ZERO);
    }

    private MachineUpgrades() {
    }

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        ITEM_DATA.register(modBus);
        NeoForge.EVENT_BUS.addListener(UpgradeRules::addReloadListener);
    }

    public static ItemStack component(BlockEntity host) {
        requireServer(host);
        return state(host).component().map(ItemStack::copy).orElse(ItemStack.EMPTY);
    }

    public static ItemStack augment(BlockEntity host, int slot) {
        requireServer(host);
        return state(host).augmentAt(slot).copy();
    }

    /** The amount in the stack is the number of covered lanes. */
    public static ItemStack speedAmplifier(BlockEntity host, int slot) {
        requireServer(host);
        return state(host).speedAt(slot).copy();
    }

    /** Factories need one copy of the component and of each speed amplifier per lane. */
    public static int lanes(BlockEntity host) {
        return MekanismMachineSupport.lanes(host);
    }

    public static boolean supportsSpeed(BlockEntity host) {
        return MekanismMachineSupport.supportsSpeed(host);
    }

    /** Changes identity whenever a datapack reload replaces the upgrade rules. */
    public static Object loadedRules(ServerLevel level) {
        return UpgradeRules.current(level);
    }

    public static boolean isSpeedAmplifier(ServerLevel level, ItemStack stack) {
        return !stack.isEmpty() && UpgradeRules.current(level).amplifiers().containsKey(itemId(stack));
    }

    @Nullable
    public static Amplifier amplifier(ServerLevel level, ItemStack stack) {
        return stack.isEmpty() ? null : UpgradeRules.current(level).amplifiers().get(itemId(stack));
    }

    /** Consumes as many items from the supplied stack as there are uncovered lanes. */
    public static InstallResult installComponent(BlockEntity host, ItemStack source) {
        return installComponent(host, source, Integer.MAX_VALUE);
    }

    public static InstallResult installComponent(BlockEntity host, ItemStack source, int max) {
        UpgradeRules rules = rules(host);
        ResourceLocation machine = machineId(host);
        InstalledUpgrades installed = state(host);
        InstallResult result = verifyComponent(host, rules, machine, installed, source);
        if (result == InstallResult.INSTALLED) {
            var held = installed.component().orElse(ItemStack.EMPTY);
            write(host, installed.withComponent(Optional.of(fill(held, source, lanes(host), max))));
            applyPace(host);
        }
        return result;
    }

    public static InstallResult installSpeed(BlockEntity host, int slot, ItemStack source, int max) {
        var installed = state(host);
        InstallResult result = verifySpeed(host, installed, slot, source);
        if (result == InstallResult.INSTALLED) {
            write(host, installed.withSpeed(slot, fill(installed.speedAt(slot), source, lanes(host), max)));
            applyPace(host);
        }
        return result;
    }

    private static InstallResult verifySpeed(BlockEntity host, InstalledUpgrades installed, int slot, ItemStack source) {
        if (!UpgradeServerConfig.limits().allowsMachine(machineId(host))) return InstallResult.DISABLED_BY_SERVER;
        if (!isSpeedAmplifier(requireServer(host), source)) return InstallResult.UNKNOWN_ITEM;
        if (!supportsSpeed(host)) return InstallResult.WRONG_MACHINE;
        if (slot < 0 || slot >= SPEED_SOCKETS) return InstallResult.INVALID_SLOT;
        return hasRoom(installed.speedAt(slot), source, lanes(host)) ? InstallResult.INSTALLED : InstallResult.OCCUPIED_SLOT;
    }

    private static boolean hasRoom(ItemStack held, ItemStack source, int lanes) {
        return held.isEmpty() || held.getCount() < lanes && ItemStack.isSameItemSameComponents(held, source);
    }

    private static ItemStack fill(ItemStack held, ItemStack source, int lanes, int max) {
        int moved = Math.min(Math.min(source.getCount(), max), lanes - held.getCount());
        var filled = source.copyWithCount(held.getCount() + moved);
        source.shrink(moved);
        return filled;
    }

    /** Tops up a matching amplifier first, then takes the first empty slot. */
    private static int freeSpeedSocket(BlockEntity host, InstalledUpgrades installed, ItemStack source) {
        int empty = -1;
        for (int slot = SPEED_SOCKETS - 1; slot >= 0; slot--) {
            var held = installed.speedAt(slot);
            if (held.isEmpty()) empty = slot;
            else if (hasRoom(held, source, lanes(host))) return slot;
        }
        return empty;
    }

    private static InstallResult verifyComponent(BlockEntity host, UpgradeRules rules, ResourceLocation machine, InstalledUpgrades installed, ItemStack source) {
        if (!UpgradeServerConfig.limits().allowsMachine(machine)) {
            return InstallResult.DISABLED_BY_SERVER;
        }
        if (MultiblockGeneratorSupport.isPart(host) && !MultiblockGeneratorSupport.ready(host)) {
            return InstallResult.WRONG_MACHINE;
        }
        UpgradeRules.Component component = source.isEmpty() ? null : rules.components().get(itemId(source));
        if (component == null) {
            return InstallResult.UNKNOWN_ITEM;
        }
        if (!targetsComponent(host, machine, component)) {
            return InstallResult.WRONG_MACHINE;
        }
        if (!hasRoom(installed.component().orElse(ItemStack.EMPTY), source, lanes(host))) {
            return InstallResult.OCCUPIED_SLOT;
        }
        return InstallResult.INSTALLED;
    }

    public static boolean isMachinePart(ServerLevel level, ItemStack stack) {
        var rules = UpgradeRules.current(level);
        var id = itemId(stack);
        return rules.components().containsKey(id) || rules.augments().containsKey(id) || rules.amplifiers().containsKey(id);
    }

    /** The native upgrade input has no socket number; in that case use the first empty augment socket. */
    public static InstallResult installMachinePart(BlockEntity host, ItemStack stack, int preferredAugment) {
        return installMachinePart(host, stack, preferredAugment, Integer.MAX_VALUE);
    }

    /** Speed amplifier slots are numbered after the ejection socket. */
    public static InstallResult installMachinePart(BlockEntity host, ItemStack stack, int preferredAugment, int max) {
        if (preferredAugment == EJECTION_SOCKET) return installAugment(host, preferredAugment, stack);
        var rules = rules(host);
        var id = itemId(stack);
        if (rules.amplifiers().containsKey(id)) {
            int slot = preferredAugment >= AUGMENT_SLOT_COUNT ? preferredAugment - AUGMENT_SLOT_COUNT : freeSpeedSocket(host, state(host), stack);
            return slot < 0 ? InstallResult.NO_FREE_SOCKET : installSpeed(host, slot, stack, max);
        }
        if (preferredAugment >= AUGMENT_SLOT_COUNT) return InstallResult.WRONG_SOCKET;
        boolean augment = rules.augments().containsKey(id);
        if (rules.components().containsKey(id) && (preferredAugment < 0 || !augment)) return installComponent(host, stack, max);
        if (!augment) return InstallResult.UNKNOWN_ITEM;
        if (preferredAugment >= 0) return installAugment(host, preferredAugment, stack);
        if (isBulkEjectionAugment(stack)) return installAugment(host, EJECTION_SOCKET, stack);
        int slot = firstEmptyAugmentSocket(state(host));
        if (slot < 0) return InstallResult.NO_FREE_SOCKET;
        return whenTryingAnEmptySocket(installAugment(host, slot, stack));
    }

    private static int firstEmptyAugmentSocket(InstalledUpgrades installed) {
        for (int slot = 0; slot < SOCKET_COUNT; slot++) {
            if (installed.augmentAt(slot).isEmpty()) {
                return slot;
            }
        }
        return -1;
    }

    private static InstallResult whenTryingAnEmptySocket(InstallResult result) {
        return result == InstallResult.INVALID_SLOT ? InstallResult.NO_FREE_SOCKET : result;
    }

    /** Validate tooltip examples like a carried machine, without writing an attachment or consuming an item. */
    static boolean acceptsExample(BlockEntity host, UpgradeRules rules, ItemStack part) {
        if (!MekanismMachineSupport.supports(host) || MultiblockGeneratorSupport.isPart(host)) return false;
        var machine = machineId(host);
        if (rules.amplifiers().containsKey(itemId(part))) return supportsSpeed(host);
        var augment = rules.augments().get(itemId(part));
        if (augment == null) {
            return verifyComponent(host, rules, machine, InstalledUpgrades.EMPTY, part) == InstallResult.INSTALLED;
        }
        var component = BuiltInRegistries.ITEM.get(augment.requiredComponent()).getDefaultInstance();
        if (verifyComponent(host, rules, machine, InstalledUpgrades.EMPTY, component) != InstallResult.INSTALLED) return false;
        var installed = InstalledUpgrades.EMPTY.withComponent(Optional.of(component));
        var result = verifyAugment(host, rules, machine, installed, isBulkEjectionAugment(part) ? EJECTION_SOCKET : 0, part);
        return result == InstallResult.INSTALLED || result == InstallResult.AUGMENT_REQUIRED;
    }

    /** Consumes one item from the supplied stack after a successful installation. */
    public static InstallResult installAugment(BlockEntity host, int slot, ItemStack source) {
        UpgradeRules rules = rules(host);
        ResourceLocation machine = machineId(host);
        var installed = state(host);
        InstallResult result = verifyAugment(host, rules, machine, installed, slot, source);
        if (result == InstallResult.INSTALLED) {
            boolean bound = source.getItem() instanceof VeinResonatorItem && VeinResonatorItem.hasBindings(source);
            write(host, appendAugment(installed, slot, source));
            source.shrink(1);
            if (bound && host instanceof MinerBridge bridge) bridge.mekenthalpy$miner().bindingInstalled();
        }
        return result;
    }

    private static InstallResult verifyAugment(BlockEntity host, UpgradeRules rules, ResourceLocation machine,
                                               InstalledUpgrades installed, int slot, ItemStack source) {
        var limits = UpgradeServerConfig.limits();
        if (!limits.allowsMachine(machine)) {
            return InstallResult.DISABLED_BY_SERVER;
        }
        if ((slot == EJECTION_SOCKET) != isBulkEjectionAugment(source)) {
            return InstallResult.WRONG_SOCKET;
        }
        ResourceLocation id = itemId(source);
        UpgradeRules.Augment augment = source.isEmpty() ? null : rules.augments().get(id);
        if (augment == null) {
            return InstallResult.UNKNOWN_ITEM;
        }
        if (!supportsAugment(host, machine, augment)) {
            return InstallResult.WRONG_MACHINE;
        }
        if (!allowsAugment(augment, limits)) {
            return InstallResult.DISABLED_BY_SERVER;
        }
        UpgradeRules.Component component = activeComponent(host, installed, rules, machine);
        if (component == null || !rules.satisfiesComponent(itemId(installed.component().orElseThrow()), augment.requiredComponent())) {
            return InstallResult.COMPONENT_REQUIRED;
        }
        int slots = Math.min(component.slots(), limits.maxSlots());
        if (!socketUnlocked(slot, slots)) {
            return InstallResult.INVALID_SLOT;
        }
        if (!installed.augmentAt(slot).isEmpty()) {
            return InstallResult.OCCUPIED_SLOT;
        }
        if (slot != EJECTION_SOCKET && installed.augments().stream().anyMatch(socket -> socket.index() >= slots && socket.index() < SOCKET_COUNT)) {
            return InstallResult.OVER_CAPACITY;
        }
        if (tankAtLimit(host, component, augment, limits)) return InstallResult.CAPACITY_LIMIT;
        long copies = installed.augments().stream().filter(socket -> itemId(socket.stack()).equals(id)).count();
        int limit = augment.copyLimit(slots, limits.maxProcessingOperationsPerTick());
        if (limit == 0) return InstallResult.DISABLED_BY_SERVER;
        if (copies >= limit) {
            return InstallResult.INSTALL_LIMIT;
        }
        for (var socket : installed.augments()) {
            var other = itemId(socket.stack());
            if (conflicts(id, augment, other, rules.augments().get(other))) {
                return InstallResult.AUGMENT_CONFLICT;
            }
        }
        var requirements = augment.installRules().requirements();
        if (requirements.required()) {
            var active = activeAugments(host, machine, installed, rules, limits, slots, itemId(installed.component().orElseThrow()));
            var ids = new HashSet<ResourceLocation>();
            for (var part : active) ids.add(part.id());
            if (!requirements.satisfiedBy(ids)) return InstallResult.AUGMENT_REQUIRED;
        }
        return InstallResult.INSTALLED;
    }

    public static boolean isBulkEjectionAugment(ItemStack stack) {
        return stack.is(EnthalpyItems.BULK_EJECTION_AUGMENT.get());
    }

    /** Examine actual tank units, including the Holding enchantment. Never query the augmented
     * capacity here: that would call stats() from inside an eligibility check. */
    private static boolean tankAtLimit(BlockEntity host, UpgradeRules.Component component, UpgradeRules.Augment augment,
            UpgradeServerConfig.Limits limits) {
        var effect = augment.specialization().orElse(null);
        if (!(host instanceof TileEntityMekanism tile)
                || (effect != UpgradeRules.Specialization.FLUID_CAPACITY && effect != UpgradeRules.Specialization.CHEMICAL_CAPACITY)) {
            return false;
        }
        boolean fluid = effect == UpgradeRules.Specialization.FLUID_CAPACITY;
        if (fluid && host instanceof DeviceTankHost device && device.supportsProcessingFluidCapacity()) {
            return component.deviceTankMultiplier().compareTo(limits.maxCapacityMultiplier()) >= 0
                    || augment.fluidCapacityMultiplier().orElse(BigDecimal.ONE).compareTo(BigDecimal.ONE) <= 0;
        }
        if (NativeStorageHolding.kind(host) != (fluid ? NativeStorageHolding.Kind.FLUID : NativeStorageHolding.Kind.CHEMICAL)) return false;
        var tanks = fluid ? tile.getFluidTanks(null) : tile.getChemicalTanks(null);
        if (tanks.size() != 1 || !(tanks.getFirst() instanceof NativeTankCapacity.Container tank)) return false;
        var factor = fluid ? augment.fluidCapacityMultiplier() : augment.chemicalCapacityMultiplier();
        var before = component.deviceTankMultiplier().min(limits.maxCapacityMultiplier());
        var after = before.multiply(factor.orElse(BigDecimal.ONE)).min(limits.maxCapacityMultiplier());
        long base = tank.mekenthalpy$baseCapacity();
        var enchants = NativeStorageHolding.enchantments(host);
        long ceiling = fluid ? Integer.MAX_VALUE : Long.MAX_VALUE;
        long oldSize = Holding.capacity(enchants, Stats.scale(base, before, RoundingMode.DOWN));
        long newSize = Holding.capacity(enchants, Stats.scale(base, after, RoundingMode.DOWN));
        return Math.min(ceiling, newSize) <= Math.min(ceiling, oldSize);
    }

    /** This is presentation only. A stronger coil must not remove installed parts or break prerequisites. */
    public static int standbyMask(TileEntityMekanism tile, Stats stats, int extraSources) {
        if (stats.activeAugmentMask() == 0) return 0;
        var installed = state(tile);
        var rules = rules(tile);
        var component = activeComponent(tile, installed, rules, machineId(tile));
        if (component == null) return 0;
        var limits = UpgradeServerConfig.limits();
        int standby = 0, strongestSlot = 0;
        BigDecimal otherCapacity = BigDecimal.ONE;
        BigDecimal bestBonus = BigDecimal.ONE;
        for (var slot : installed.augments()) {
            int bit = 1 << slot.index();
            if ((stats.activeAugmentMask() & bit) == 0) continue;
            var rule = rules.augments().get(itemId(slot.stack()));
            if (rule == null) continue;
            if (tankAtLimit(tile, component, rule, limits)) standby |= bit;
            if (slot.index() == EJECTION_SOCKET && !itemEjectorEnabled(tile)) standby |= bit;
            if (extraSources == 0 && rule.specialization().orElse(null) == UpgradeRules.Specialization.MULTI_SOURCE) standby |= bit;
            if (rule.specialization().orElse(null) == UpgradeRules.Specialization.CYCLICAL_PROCESSING
                    && tile instanceof CyclicalProcessingHost cycling && tile.getLevel() instanceof ServerLevel level
                    && !cycling.hasCycleRoute(level)) standby |= bit;
            var factor = rule.installRules().energyCapacityMultiplier().orElse(BigDecimal.ONE);
            if (rule.specialization().orElse(null) == UpgradeRules.Specialization.ENERGY_CAPACITY) {
                standby |= bit;
                if (factor.compareTo(bestBonus) > 0) {
                    strongestSlot = bit;
                    bestBonus = factor;
                }
            } else {
                otherCapacity = otherCapacity.max(factor);
            }
        }
        var withoutBonus = component.capacityMultiplier().multiply(otherCapacity).min(limits.maxCapacityMultiplier());
        return stats.capacityMultiplier().compareTo(withoutBonus) > 0 ? standby & ~strongestSlot : standby;
    }

    private static boolean socketUnlocked(int slot, int slots) {
        return slot >= 0 && (slot == EJECTION_SOCKET ? slots > 0 : slot < slots);
    }

    public record CompatibleAugment(ResourceLocation item, ResourceLocation requiredComponent, int installed,
                                    int limit, InstallResult availability) {
    }

    /** A menu can keep this snapshot while its compatibility page is open. */
    public static final class AugmentCatalogue {
        private final BlockEntity host;
        private UpgradeRules lastRules;
        private InstalledUpgrades lastInstalled;
        private UpgradeServerConfig.Limits lastLimits;
        private BlockState lastBlockState;
        private ItemEnchantments lastEnchantments;
        private List<CompatibleAugment> entries = List.of();

        public AugmentCatalogue(BlockEntity host) {
            this.host = host;
        }

        public List<CompatibleAugment> entries() {
            var rules = rules(host);
            var installed = state(host);
            var limits = UpgradeServerConfig.limits();
            var blockState = host.getBlockState();
            var enchants = NativeStorageHolding.enchantments(host);
            if (rules != lastRules || installed != lastInstalled || limits != lastLimits || blockState != lastBlockState
                    || enchants != lastEnchantments) {
                lastEnchantments = enchants;
                entries = compatibleAugments(host, rules, installed);
                lastRules = rules;
                lastInstalled = installed;
                lastLimits = limits;
                lastBlockState = blockState;
            }
            return entries;
        }
    }

    private static List<CompatibleAugment> compatibleAugments(BlockEntity host, UpgradeRules rules, InstalledUpgrades installed) {
        var machine = machineId(host);
        int firstEmpty = firstEmptyAugmentSocket(installed);
        var entries = new ArrayList<CompatibleAugment>();
        rules.augments().forEach((id, augment) -> {
            var item = BuiltInRegistries.ITEM.getOptional(id).orElse(null);
            if (item == null || !supportsAugment(host, machine, augment)) {
                return;
            }
            var stack = item.getDefaultInstance();
            if (stack.isEmpty()) {
                return;
            }
            boolean ejection = isBulkEjectionAugment(stack);
            int slot = ejection ? EJECTION_SOCKET : firstEmpty;
            var result = slot < 0 ? InstallResult.NO_FREE_SOCKET : verifyAugment(host, rules, machine, installed, slot, stack);
            if (!ejection) {
                result = whenTryingAnEmptySocket(result);
            }
            int copies = (int) installed.augments().stream().filter(socket -> itemId(socket.stack()).equals(id)).count();
            int limit = augment.maxPerMachine();
            if (augment.installRules().mining().present()) {
                var limits = UpgradeServerConfig.limits();
                var component = activeComponent(host, installed, rules, machine);
                int slots = result == InstallResult.COMPONENT_REQUIRED || component == null
                        ? MinerUpgrades.maxSlots(rules, augment) : component.slots();
                limit = augment.copyLimit(Math.min(slots, limits.maxSlots()), limits.maxProcessingOperationsPerTick());
            }
            entries.add(new CompatibleAugment(id, augment.requiredComponent(), copies, limit, result));
        });
        entries.sort(Comparator.comparing(CompatibleAugment::item));
        return List.copyOf(entries);
    }

    public static boolean ejectionSocketUsable(BlockEntity host) {
        var installed = state(host);
        var ejector = installed.augmentAt(EJECTION_SOCKET);
        var result = verifyAugment(host, rules(host), machineId(host), installed, EJECTION_SOCKET,
                ejector.isEmpty() ? EnthalpyItems.BULK_EJECTION_AUGMENT.toStack() : ejector);
        return result == InstallResult.INSTALLED || result == InstallResult.OCCUPIED_SLOT;
    }

    private static InstalledUpgrades appendAugment(InstalledUpgrades installed, int slot, ItemStack source) {
        var augments = new ArrayList<>(installed.augments());
        augments.add(new InstalledUpgrades.Socket(slot, source.copyWithCount(1)));
        return installed.withAugments(augments);
    }

    public static ItemStack carriedPart(ItemStack machine, int slot) {
        var data = machine.get(CARRIED);
        if (data == null) {
            return ItemStack.EMPTY;
        }
        return slot < 0 ? data.installed().component().orElse(ItemStack.EMPTY).copy() : data.installed().augmentAt(slot).copy();
    }

    static CarriedUpgrades carriedState(ItemStack machine) {
        return machine.get(CARRIED);
    }

    public static boolean hasCarriedParts(ItemStack machine) {
        var carried = machine.get(CARRIED);
        return carried != null && !carried.installed().isEmpty();
    }

    /** Display state for one open workbench. Only the server evaluates block hosts, tags and pack limits. */
    public static final class WorkbenchSlots {
        public static final int INTEGRAL = 1 << AUGMENT_SLOT_COUNT;
        private ItemStack previous = ItemStack.EMPTY;
        private UpgradeRules rules;
        private UpgradeServerConfig.Limits limits;
        private int mask;

        public int visible(ServerLevel level, ItemStack stack) {
            var current = UpgradeRules.current(level);
            var config = UpgradeServerConfig.limits();
            if (current != rules || config != limits || !ItemStack.matches(stack, previous)) {
                previous = stack.copy();
                rules = current;
                limits = config;
                mask = compute(stack);
            }
            return mask;
        }

        private int compute(ItemStack stack) {
            if (stack.isEmpty()) return 0;
            if (stack.getItem() instanceof HardenableEquipment equipment) {
                int result = equipment.supportsHardening() || !equipment.integralPart(stack).isEmpty() ? INTEGRAL : 0;
                if (equipment instanceof AugmentableEquipment portable) {
                    int slots = Math.min(SOCKET_COUNT, portable.augmentSlots());
                    boolean enabled = !equipment.integralPart(stack).isEmpty() && limits.allowsMachine(itemId(stack))
                            && rules.augments().values().stream().anyMatch(augment -> allowsAugment(augment, limits)
                            && augment.installRules().equipmentTypes().contains(itemId(stack))
                            && rules.satisfiesComponent(itemId(equipment.integralPart(stack)), augment.requiredComponent()));
                    for (int i = 0; i < slots; i++) {
                        if (enabled && i < limits.maxSlots() || portable.installedAugment(stack, i) != null) result |= 1 << i;
                    }
                }
                return result;
            }
            var carried = carriedState(stack);
            var installed = carried == null ? InstalledUpgrades.EMPTY : carried.installed();
            // If a pack disables an installed socket the player must still be able to recover its contents.
            int result = installed.component().isPresent() ? INTEGRAL : 0;
            for (var socket : installed.augments()) result |= 1 << socket.index();
            var host = carriedHost(stack);
            if (host == null || MultiblockGeneratorSupport.isPart(host)) return result;
            var id = machineId(host);
            if (!limits.allowsMachine(id) || rules.components().values().stream().noneMatch(component ->
                    targetsComponent(host, id, component))) return result;
            result |= INTEGRAL;
            var component = activeComponent(host, installed, rules, id);
            if (component == null) return result;
            int ordinary = Math.min(component.slots(), limits.maxSlots());
            if (ordinary > 0) result |= (1 << ordinary) - 1;
            if (verifyAugment(host, rules, id, installed, EJECTION_SOCKET, EnthalpyItems.BULK_EJECTION_AUGMENT.toStack())
                    == InstallResult.INSTALLED) result |= 1 << EJECTION_SOCKET;
            return result;
        }
    }

    static @Nullable BlockEntity carriedHost(ItemStack machine) {
        if (machine.getCount() != 1 || !(machine.getItem() instanceof BlockItem item)
                || !(item.getBlock() instanceof BlockTile<?, ?> block)) return null;
        var host = block.newBlockEntity(BlockPos.ZERO, block.defaultBlockState());
        if (!MekanismMachineSupport.supports(host)) return null;
        if (NativeStorageHolding.isTank(machine.getItem())) {
            host.setComponents(DataComponentMap.builder().set(DataComponents.ENCHANTMENTS,
                    machine.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY)).build());
        }
        return host;
    }

    public static InstallResult installCarriedPart(ServerLevel level, ItemStack machine, int slot, ItemStack source) {
        var host = carriedHost(machine);
        if (host == null) return InstallResult.WRONG_MACHINE;
        var carried = machine.get(CARRIED);
        var installed = carried == null ? InstalledUpgrades.EMPTY : carried.installed();
        var rules = UpgradeRules.current(level);
        var id = machineId(host);
        var result = slot < 0 ? verifyComponent(host, rules, id, installed, source)
                : verifyAugment(host, rules, id, installed, slot, source);
        if (result == InstallResult.INSTALLED) {
            InstalledUpgrades next;
            if (slot < 0) {
                next = installed.withComponent(Optional.of(fill(installed.component().orElse(ItemStack.EMPTY), source, lanes(host), 1)));
            } else {
                next = appendAugment(installed, slot, source);
                source.shrink(1);
            }
            updateCarried(machine, next, carried == null ? 0 : carried.energyReserve(), storageRates(level, host, next));
        }
        return result;
    }

    public static ItemStack removeCarriedPart(ItemStack machine, int slot) {
        return removeCarriedPart(currentRulesLevel(), machine, slot);
    }

    public static ItemStack removeCarriedPart(@Nullable ServerLevel level, ItemStack machine, int slot) {
        var part = carriedPart(machine, slot);
        var carried = machine.get(CARRIED);
        if (part.isEmpty() || carried == null || machine.getCount() != 1) {
            return ItemStack.EMPTY;
        }
        var cached = carried.installed();
        var next = slot < 0 ? cached.withComponent(Optional.empty())
                : cached.withAugments(cached.augments().stream().filter(socket -> socket.index() != slot).toList());
        updateCarried(machine, next, carried.energyReserve(), carriedStorageRates(level, machine, next, StorageRates.BASE));
        return part;
    }

    public static boolean isIntegral(ServerLevel level, ItemStack stack) {
        return !stack.isEmpty() && UpgradeRules.current(level).components().containsKey(itemId(stack));
    }

    public static boolean isEquipmentAugment(ServerLevel level, ItemStack stack) {
        var definition = stack.isEmpty() ? null : UpgradeRules.current(level).augments().get(itemId(stack));
        return definition != null && !definition.installRules().equipmentTypes().isEmpty();
    }

    public static InstallResult installEquipmentAugment(ServerLevel level, ItemStack target, int slot, ItemStack source) {
        if (target.getCount() != 1 || !(target.getItem() instanceof AugmentableEquipment equipment)) {
            return InstallResult.WRONG_MACHINE;
        }
        var rules = UpgradeRules.current(level);
        var definition = source.isEmpty() ? null : rules.augments().get(itemId(source));
        if (definition == null) {
            return InstallResult.UNKNOWN_ITEM;
        }
        var type = definition.specialization().map(effect -> switch (effect) {
            case ENERGY_COIL -> AugmentableEquipment.AugmentType.ENERGY;
            case RADIAL_ENHANCEMENT -> AugmentableEquipment.AugmentType.AREA;
            case ITEM_FILTER -> source.getItem() instanceof IngressFilterItem item && item.kind() == IngressFilter.Kind.ITEM
                    ? AugmentableEquipment.AugmentType.ITEM_FILTER : null;
            default -> null;
        }).orElse(null);
        if (type == null || !equipment.supportsAugment(type) || definition.scope() == UpgradeRules.Scope.FACTORY
                || !definition.installRules().equipmentTypes().contains(itemId(target))) {
            return InstallResult.WRONG_MACHINE;
        }
        var limits = UpgradeServerConfig.limits();
        if (!limits.allowsMachine(itemId(target)) || !allowsAugment(definition, limits)) {
            return InstallResult.DISABLED_BY_SERVER;
        }
        var integral = equipment.integralPart(target);
        if (integral.isEmpty() || !rules.satisfiesComponent(itemId(integral), definition.requiredComponent())) {
            return InstallResult.COMPONENT_REQUIRED;
        }
        int slots = Math.min(equipment.augmentSlots(), limits.maxSlots());
        if (slot < 0 || slot >= slots) {
            return InstallResult.INVALID_SLOT;
        }
        if (equipment.installedAugment(target, slot) != null) {
            return InstallResult.OCCUPIED_SLOT;
        }
        var data = definition.installRules();
        var installed = new HashSet<ResourceLocation>();
        var id = itemId(source);
        int copies = 0;
        for (int index = 0; index < equipment.augmentSlots(); index++) {
            var existing = equipment.installedAugment(target, index);
            if (existing == null) {
                continue;
            }
            var other = itemId(existing.part());
            if (conflicts(id, definition, other, rules.augments().get(other))) {
                return InstallResult.AUGMENT_CONFLICT;
            }
            if (other.equals(id)) {
                copies++;
            }
            if (index < slots) {
                installed.add(other);
            }
        }
        if (copies >= definition.maxPerMachine()) {
            return InstallResult.INSTALL_LIMIT;
        }
        if (!data.requirements().satisfiedBy(installed)) {
            return InstallResult.AUGMENT_REQUIRED;
        }
        equipment.fitAugment(target, slot, new EquipmentAugment(source.copyWithCount(1), data.energyCapacityMultiplier().orElse(BigDecimal.ONE).doubleValue(),
                data.energyTransferMultiplier().orElse(BigDecimal.ONE).doubleValue(), definition.areaRadiusBonus().orElse(0)));
        source.shrink(1);
        return InstallResult.INSTALLED;
    }

    static void updateCarried(ItemStack machine, InstalledUpgrades installed, long reserve, BigDecimal multiplier) {
        updateCarried(machine, installed, reserve, new StorageRates(multiplier, BigDecimal.ONE));
    }

    private static void updateCarried(ItemStack machine, InstalledUpgrades installed, long reserve, StorageRates rates) {
        if (installed.isEmpty() && reserve == 0) {
            machine.remove(CARRIED);
        } else {
            machine.set(CARRIED, new CarriedUpgrades(installed, reserve, rates.capacity(), rates.transfer()));
        }
    }

    /** The caller takes ownership of the returned item. Installed augments stay in their sockets. */
    public static ItemStack removeComponent(BlockEntity host) {
        return removeComponent(host, Integer.MAX_VALUE);
    }

    /** Takes out up to the given amount. The rest stays installed. */
    public static ItemStack removeComponent(BlockEntity host, int max) {
        var level = requireServer(host);
        InstalledUpgrades installed = state(host);
        var held = installed.component().map(ItemStack::copy).orElse(ItemStack.EMPTY);
        var taken = held.split(max);
        if (taken.isEmpty()) return ItemStack.EMPTY;
        var next = installed.withComponent(held.isEmpty() ? Optional.empty() : Optional.of(held));
        if (!multiblockFits(level, host, installed, next)) return ItemStack.EMPTY;
        write(host, next);
        applyPace(host);
        return taken;
    }

    /** Also removes a deactivated augment whose socket is outside the currently available slot count. */
    public static ItemStack removeAugment(BlockEntity host, int slot) {
        var level = requireServer(host);
        InstalledUpgrades installed = state(host);
        ItemStack stack = installed.augmentAt(slot);
        if (stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        var augments = installed.augments().stream().filter(socket -> socket.index() != slot).toList();
        var next = installed.withAugments(augments);
        if (!multiblockFits(level, host, installed, next)) return ItemStack.EMPTY;
        write(host, next);
        return stack.copy();
    }

    /** The caller takes ownership of the returned stack. */
    public static ItemStack removeSpeed(BlockEntity host, int slot) {
        return removeSpeed(host, slot, Integer.MAX_VALUE);
    }

    /** Takes out up to the given amount. The rest stays installed. */
    public static ItemStack removeSpeed(BlockEntity host, int slot, int max) {
        requireServer(host);
        var installed = state(host);
        var held = installed.speedAt(slot).copy();
        var taken = held.split(max);
        if (!taken.isEmpty()) {
            write(host, installed.withSpeed(slot, held));
            applyPace(host);
        }
        return taken;
    }

    /** Machines had a fourth amplifier slot before. What it held has no effect and goes back to the player. */
    static ItemStack takeSurplusAmplifiers(BlockEntity host) {
        return removeSpeed(host, SPEED_SOCKETS);
    }

    public static Stats stats(BlockEntity host) {
        return stats(requireServer(host), host, state(host));
    }

    static Stats stats(ServerLevel level, BlockEntity host, InstalledUpgrades installed) {
        if (installed.component().isEmpty()) {
            return inactiveStats(level, host, installed);
        }
        ResourceLocation machine = machineId(host);
        var limits = UpgradeServerConfig.limits();
        if (!limits.allowsMachine(machine)) {
            return inactiveStats(level, host, installed);
        }
        UpgradeRules rules = UpgradeRules.current(level);
        UpgradeRules.Component component = activeComponent(host, installed, rules, machine);
        if (component == null) {
            return inactiveStats(level, host, installed);
        }
        int slots = Math.min(component.slots(), limits.maxSlots());
        ResourceLocation componentId = itemId(installed.component().orElseThrow());
        BigDecimal usage = BigDecimal.ONE;
        BigDecimal energyCapacity = BigDecimal.ONE;
        BigDecimal liquidUsage = BigDecimal.ONE;
        BigDecimal warmEnergy = BigDecimal.ONE;
        BigDecimal fuelDuration = BigDecimal.ONE;
        BigDecimal export = BigDecimal.ONE;
        BigDecimal gasBurnRate = BigDecimal.ONE;
        BigDecimal renewableGeneration = BigDecimal.ONE;
        BigDecimal moonlightGeneration = BigDecimal.ZERO;
        BigDecimal generatorEfficiency = BigDecimal.ONE;
        BigDecimal sourceRateBonus = BigDecimal.ZERO;
        BigDecimal energyTransfer = BigDecimal.ONE;
        Optional<Double> throttleMinimumRate = Optional.empty();
        boolean seedRecovery = false;
        boolean sawdustRecovery = false;
        int byproductChanceBonus = 0;
        int areaRadiusBonus = 0;
        boolean knowledgeStorage = false;
        int potionAmplifierBonus = 0;
        BigDecimal potionDurationMultiplier = BigDecimal.ONE;
        boolean cyclicalProcessing = false;
        boolean byproductOverflow = false;
        int enrichmentFlatBonus = 0;
        int enrichmentRelativeBonus = 0;
        BigDecimal enrichmentEnergy = BigDecimal.ONE;
        BigDecimal catalystUse = BigDecimal.ONE;
        BigDecimal catalystEnergy = BigDecimal.ONE;
        BigDecimal fluidCapacity = BigDecimal.ONE;
        BigDecimal chemicalCapacity = BigDecimal.ONE;
        int active = 0;
        for (var part : activeAugments(host, machine, installed, rules, limits, slots, componentId)) {
            var augment = part.definition();
            usage = usage.multiply(augment.usageMultiplier().orElse(BigDecimal.ONE));
            energyCapacity = energyCapacity.max(augment.installRules().energyCapacityMultiplier().orElse(BigDecimal.ONE));
            liquidUsage = liquidUsage.min(augment.fluidUsageMultiplier().orElse(BigDecimal.ONE));
            warmEnergy = warmEnergy.min(augment.warmEnergyMultiplier().orElse(BigDecimal.ONE));
            fuelDuration = fuelDuration.multiply(augment.fuelDurationMultiplier().orElse(BigDecimal.ONE));
            export = export.max(augment.exportMultiplier().orElse(BigDecimal.ONE));
            energyTransfer = energyTransfer.max(augment.installRules().energyTransferMultiplier().orElse(BigDecimal.ONE));
            var configuredThrottle = augment.installRules().throttleMinimumRate();
            if (configuredThrottle.isPresent()) {
                throttleMinimumRate = Optional.of(Math.min(throttleMinimumRate.orElse(1D), configuredThrottle.orElseThrow()));
            }
            var nativeGeneration = augment.installRules().nativeGeneration();
            sourceRateBonus = sourceRateBonus.max(nativeGeneration.sourceRateBonus().orElse(BigDecimal.ZERO));
            gasBurnRate = gasBurnRate.max(nativeGeneration.gasBurnRateMultiplier().orElse(BigDecimal.ONE));
            renewableGeneration = renewableGeneration.max(nativeGeneration.renewableGenerationMultiplier().orElse(BigDecimal.ONE));
            moonlightGeneration = moonlightGeneration.max(nativeGeneration.moonlightGenerationMultiplier().orElse(BigDecimal.ZERO));
            generatorEfficiency = generatorEfficiency.max(nativeGeneration.generatorEfficiencyMultiplier().orElse(BigDecimal.ONE));
            fluidCapacity = fluidCapacity.max(augment.fluidCapacityMultiplier().orElse(BigDecimal.ONE));
            chemicalCapacity = chemicalCapacity.max(augment.chemicalCapacityMultiplier().orElse(BigDecimal.ONE));
            var reclamation = augment.installRules().catalystReclamation();
            if (reclamation.isPresent()) {
                catalystUse = catalystUse.multiply(BigDecimal.valueOf(reclamation.orElseThrow().useMultiplier(), 4));
                catalystEnergy = catalystEnergy.multiply(BigDecimal.valueOf(reclamation.orElseThrow().energyMultiplier(), 4));
            }
            UpgradeRules.Specialization specialization = augment.specialization().orElse(null);
            if (specialization == UpgradeRules.Specialization.BYPRODUCT_ENRICHMENT) {
                var enrichment = augment.installRules().byproductEnrichment();
                if (enrichment.isPresent()) {
                    var effect = enrichment.orElseThrow();
                    enrichmentRelativeBonus += effect.chanceMultiplier().subtract(BigDecimal.ONE).movePointRight(4).intValue();
                    enrichmentEnergy = enrichmentEnergy.multiply(effect.energyMultiplier());
                } else {
                    enrichmentFlatBonus = Math.min(MAX_CHANCE, enrichmentFlatBonus + augment.byproductChanceBonus().orElseThrow());
                }
            } else {
                byproductChanceBonus = Math.max(byproductChanceBonus, augment.byproductChanceBonus().orElse(0));
            }
            areaRadiusBonus += augment.areaRadiusBonus().orElse(0);
            potionAmplifierBonus += augment.potionAmplifierBonus().orElse(0);
            potionDurationMultiplier = potionDurationMultiplier.add(augment.potionDurationMultiplier().orElse(BigDecimal.ONE)).subtract(BigDecimal.ONE);
            seedRecovery |= specialization == UpgradeRules.Specialization.SEED_RECOVERY;
            sawdustRecovery |= specialization == UpgradeRules.Specialization.SAWDUST_RECOVERY;
            knowledgeStorage |= specialization == UpgradeRules.Specialization.KNOWLEDGE_CONCENTRATOR;
            cyclicalProcessing |= specialization == UpgradeRules.Specialization.CYCLICAL_PROCESSING;
            byproductOverflow |= specialization == UpgradeRules.Specialization.BYPRODUCT_OVERFLOW;
            active |= 1 << part.slot();
        }
        var storage = NativeStorageHolding.kind(host);
        boolean deviceTank = host instanceof DeviceTankHost device && device.supportsProcessingFluidCapacity();
        var fluidBase = storage == NativeStorageHolding.Kind.FLUID || deviceTank ? component.deviceTankMultiplier() : component.processingFluidMultiplier();
        var fluidMultiplier = fluidBase.multiply(fluidCapacity).min(limits.maxCapacityMultiplier());
        var chemicalBase = storage == NativeStorageHolding.Kind.CHEMICAL ? component.deviceTankMultiplier() : component.processingChemicalMultiplier();
        var capacity = component.capacityMultiplier().multiply(energyCapacity).min(limits.maxCapacityMultiplier());
        if (storage == NativeStorageHolding.Kind.ENERGY) {
            // A capacity coil sets a floor for throughput. A faster transfer winding may exceed it,
            // but the same winding must never be multiplied into the rate twice.
            var base = component.capacityMultiplier().min(limits.maxCapacityMultiplier());
            energyTransfer = capacity.max(base.multiply(energyTransfer));
        }
        return new Stats(slots, active, capacity,
                usage.max(limits.minEnergyUsageMultiplier()), seedRecovery, liquidUsage, byproductChanceBonus, warmEnergy,
                sawdustRecovery, fuelDuration, export, component.deviceRateMultiplier(),
                deviceTank ? fluidMultiplier : component.deviceTankMultiplier().min(limits.maxCapacityMultiplier()), areaRadiusBonus, knowledgeStorage,
                potionAmplifierBonus, potionDurationMultiplier, cyclicalProcessing, byproductOverflow,
                new ByproductChance(enrichmentFlatBonus, enrichmentRelativeBonus),
                enrichmentEnergy.movePointRight(4).setScale(0, RoundingMode.UP).intValueExact(),
                fluidMultiplier,
                chemicalBase.multiply(chemicalCapacity).min(limits.maxCapacityMultiplier()), throttleMinimumRate, energyTransfer,
                catalystUse.movePointRight(4).intValue(),
                catalystEnergy.min(BigDecimal.valueOf(4)).movePointRight(4).setScale(0, RoundingMode.UP).intValueExact(),
                laneBoost(level, host, installed, 0), gasBurnRate, renewableGeneration, moonlightGeneration,
                generatorEfficiency, sourceRateBonus);
    }

    private static Stats inactiveStats(ServerLevel level, BlockEntity host, InstalledUpgrades installed) {
        var boost = laneBoost(level, host, installed, 0);
        return boost.equals(ProcessingBoost.NONE) ? BASE_STATS : baseStats(boost);
    }

    /** Live speed from the installed parts. It is the same for every lane. */
    public static double speed(BlockEntity host) {
        return pace(requireServer(host), host, state(host)).speed();
    }

    /** Devices apply the component through their own rate, so they only need the amplifiers. */
    public static double amplifierSpeed(BlockEntity host) {
        return pace(requireServer(host), host, state(host)).amplifiers();
    }

    /** What the amplifiers multiply the power per item by, on top of the speed. */
    public static double amplifierPower(BlockEntity host) {
        return pace(requireServer(host), host, state(host)).power();
    }

    private static Pace pace(ServerLevel level, BlockEntity host, InstalledUpgrades installed) {
        return installed.isEmpty() ? Pace.NONE : host.getData(LANE_PACE).of(level, host, installed);
    }

    /** Each stack counts for as many lanes as it holds items. All lanes then share the sum evenly. */
    private static Pace combine(BlockEntity host, InstalledUpgrades installed, UpgradeRules rules) {
        var machine = machineId(host);
        if (!UpgradeServerConfig.limits().allowsMachine(machine)) return Pace.NONE;
        var component = activeComponent(host, installed, rules, machine);
        int components = component == null ? 0 : installed.component().orElseThrow().getCount();
        int lanes = lanes(host);
        double speeds = 0, bonuses = 0, prices = 0;
        for (int lane = 0; lane < lanes; lane++) {
            double bonus = 1, power = 1;
            for (var socket : installed.speed()) {
                var amplifier = rules.amplifiers().get(itemId(socket.stack()));
                if (amplifier != null && socket.index() < SPEED_SOCKETS && socket.stack().getCount() > lane) {
                    bonus += amplifier.speedBonus();
                    power *= amplifier.powerMultiplier();
                }
            }
            double speed = lane < components ? bonus * component.processingRateMultiplier().doubleValue() : bonus;
            speeds += speed;
            bonuses += bonus;
            prices += speed * power;
        }
        return new Pace(speeds / lanes, bonuses / lanes, prices / speeds);
    }

    private static ProcessingBoost laneBoost(ServerLevel level, BlockEntity host, InstalledUpgrades installed, int lane) {
        var saved = host.getExistingDataOrNull(PROCESSING_PROFILE);
        if ((saved == null && installed.isEmpty()) || !MekanismMachineSupport.supportsProcessingBoost(host)) {
            return ProcessingBoost.NONE;
        }
        var previous = saved == null ? ProcessingBoost.NONE : saved.at(lane);
        var rounding = host.getData(LANE_PACE).rounding;
        var configured = ProcessingBoost.of(pace(level, host, installed));
        if (!MekanismMachineSupport.hasPaidProcessing(host, lane)) {
            saveBoost(host, saved, lane, previous, configured);
            // Unrelated values from tick to tick, or lanes would favour one direction.
            long seed = HashCommon.murmurHash3(level.getGameTime() * 64 + lane + host.getBlockPos().asLong());
            rounding[lane] = (seed >>> 11) * 0x1p-53;
            return configured.rounded(rounding[lane]);
        }
        // Work keeps the rounding it began with. Idle machines never save one.
        var present = configured.rounded(rounding[lane] >= 0 ? rounding[lane] : previous.rounding());
        rounding[lane] = -1;
        saveBoost(host, saved, lane, previous, present);
        if (!present.sameSpeed(previous)) {
            MekanismMachineSupport.changePace(host, lane, PaceChange.between(previous, present));
        }
        return present;
    }

    private static void saveBoost(BlockEntity host, @Nullable LaneBoosts saved, int lane, ProcessingBoost previous, ProcessingBoost next) {
        if (next.sameSpeed(previous) && next.rounding() == previous.rounding()) return;
        var boosts = (saved == null ? LaneBoosts.NONE : saved).with(lane, next);
        if (boosts.isEmpty()) {
            host.removeData(PROCESSING_PROFILE);
        } else {
            host.setData(PROCESSING_PROFILE, boosts);
        }
    }

    /** Work in progress continues at the new speed right away. */
    private static void applyPace(BlockEntity host) {
        for (int lane = 0; lane < lanes(host); lane++) {
            laneBoost(requireServer(host), host, state(host), lane);
        }
    }

    public static boolean carriesProcessingProfile(BlockEntity host) {
        return host.hasData(PROCESSING_PROFILE);
    }

    public static boolean admitsItemInput(BlockEntity host, ItemStack stack) {
        return admitsFilteredInput(host, IngressFilter.Kind.ITEM, UpgradeRules.Specialization.ITEM_FILTER, rules -> rules.admits(stack));
    }

    public static boolean admitsFluidInput(BlockEntity host, FluidStack stack) {
        return admitsFilteredInput(host, IngressFilter.Kind.FLUID, UpgradeRules.Specialization.FLUID_FILTER, rules -> rules.admits(stack));
    }

    private static boolean admitsFilteredInput(BlockEntity host, IngressFilter.Kind kind, UpgradeRules.Specialization effect,
            Predicate<IngressFilter> admission) {
        if (!(host.getLevel() instanceof ServerLevel level) || host.isRemoved()) {
            return true;
        }
        var installed = state(host);
        if (installed.component().isEmpty() || installed.augments().stream().noneMatch(socket -> isFilter(socket.stack(), kind))) {
            return true;
        }
        var limits = UpgradeServerConfig.limits();
        var machine = machineId(host);
        var rules = UpgradeRules.current(level);
        var component = activeComponent(host, installed, rules, machine);
        if (!limits.allowsMachine(machine) || component == null) {
            return true;
        }
        int sockets = Math.min(limits.maxSlots(), component.slots());
        for (var part : activeAugments(host, machine, installed, rules, limits, sockets, itemId(installed.component().orElseThrow()))) {
            var stack = installed.augmentAt(part.slot());
            if (part.definition().specialization().orElse(null) == effect && isFilter(stack, kind)
                    && !admission.test(IngressFilterItem.read(stack))) {
                return false;
            }
        }
        return true;
    }

    private static boolean isFilter(ItemStack stack, IngressFilter.Kind kind) {
        return stack.getItem() instanceof IngressFilterItem item && item.kind() == kind;
    }

    public static boolean editInstalledFilter(BlockEntity host, int index, ItemStack expected, IngressFilter filter) {
        requireServer(host);
        var installed = state(host);
        var current = installed.augmentAt(index);
        if (!(current.getItem() instanceof IngressFilterItem) || !ItemStack.matches(current, expected)) {
            return false;
        }
        var updated = current.copy();
        IngressFilterItem.write(updated, filter);
        var sockets = installed.augments().stream()
                .map(socket -> socket.index() == index ? new InstalledUpgrades.Socket(index, updated) : socket).toList();
        write(host, installed.withAugments(sockets));
        return true;
    }

    private static List<ActiveAugment> activeAugments(BlockEntity host, ResourceLocation machine, InstalledUpgrades installed,
                                                      UpgradeRules rules, UpgradeServerConfig.Limits limits, int slots,
                                                      ResourceLocation component) {
        if (installed.augments().isEmpty()) {
            return List.of();
        }
        var eligible = new ArrayList<ActiveAugment>();
        for (var socket : installed.augments()) {
            var id = itemId(socket.stack());
            var augment = rules.augments().get(id);
            if (socketUnlocked(socket.index(), slots) && (socket.index() == EJECTION_SOCKET) == isBulkEjectionAugment(socket.stack())
                    && augment != null && supportsAugment(host, machine, augment)
                    && allowsAugment(augment, limits) && rules.satisfiesComponent(component, augment.requiredComponent())) {
                eligible.add(new ActiveAugment(socket.index(), id, augment));
            }
        }
        var active = new ArrayList<ActiveAugment>();
        Map<ResourceLocation, Integer> counts = new HashMap<>();
        int activeMask = 0;
        // Lower sockets take priority among parts whose prerequisites are active.
        while (active.size() < eligible.size()) {
            ActiveAugment next = null;
            for (var part : eligible) {
                if ((activeMask & (1 << part.slot())) == 0
                        && counts.getOrDefault(part.id(), 0) < part.definition().copyLimit(slots, limits.maxProcessingOperationsPerTick())
                        && part.definition().installRules().requirements().satisfiedBy(counts.keySet())
                        && active.stream().noneMatch(other -> conflicts(part.id(), part.definition(), other.id(), other.definition()))) {
                    next = part;
                    break;
                }
            }
            if (next == null) {
                break;
            }
            active.add(next);
            activeMask |= 1 << next.slot();
            counts.merge(next.id(), 1, Integer::sum);
        }
        return active;
    }

    private static boolean conflicts(ResourceLocation first, UpgradeRules.Augment rule, ResourceLocation second, UpgradeRules.Augment other) {
        return rule.installRules().requirements().conflicts().contains(second)
                || other != null && (other.installRules().requirements().conflicts().contains(first) || isEnergyCoil(rule) && isEnergyCoil(other)
                        || isFilterAugment(rule) && isFilterAugment(other)
                        // Limits handle copies of one item. Different IDs cannot bypass a shared mining specialization.
                        || !first.equals(second) && rule.installRules().mining().present() && rule.specialization().equals(other.specialization()));
    }

    private static boolean isEnergyCoil(UpgradeRules.Augment augment) {
        return augment.specialization().orElse(null) == UpgradeRules.Specialization.ENERGY_COIL;
    }

    private static boolean isFilterAugment(UpgradeRules.Augment augment) {
        var effect = augment.specialization().orElse(null);
        return effect == UpgradeRules.Specialization.ITEM_FILTER || effect == UpgradeRules.Specialization.FLUID_FILTER;
    }

    private static boolean allowsAugment(UpgradeRules.Augment augment, UpgradeServerConfig.Limits limits) {
        return limits.allowSpecializations() || augment.specialization().isEmpty() && augment.scope() != UpgradeRules.Scope.SPECIALIZATION;
    }

    private record ActiveAugment(int slot, ResourceLocation id, UpgradeRules.Augment definition) {
    }

    public static boolean reconstructing(BlockEntity host, Stats stats) {
        return stats.activeAugmentMask() != 0 && hasActive(host, stats, UpgradeRules.Specialization.RECONSTRUCTION);
    }

    public static boolean wirelessCharging(BlockEntity host, Stats stats) {
        return stats.activeAugmentMask() != 0 && hasActive(host, stats, UpgradeRules.Specialization.WIRELESS_CHARGING);
    }

    public static boolean processesCreatures(BlockEntity host, Stats stats) {
        return hasActive(host, stats, UpgradeRules.Specialization.CREATURE_PROCESSING);
    }

    private static boolean hasActive(BlockEntity host, Stats stats, UpgradeRules.Specialization expected) {
        var rules = rules(host);
        for (var socket : state(host).augments()) {
            if ((stats.activeAugmentMask() & 1 << socket.index()) == 0) continue;
            var rule = rules.augments().get(itemId(socket.stack()));
            if (rule != null && rule.specialization().orElse(null) == expected) return true;
        }
        return false;
    }

    public static ItemStack activeResonator(BlockEntity host, Stats stats) {
        for (var socket : state(host).augments()) {
            if ((stats.activeAugmentMask() & 1 << socket.index()) != 0
                    && socket.stack().getItem() instanceof VeinResonatorItem) {
                return socket.stack().copy();
            }
        }
        return ItemStack.EMPTY;
    }

    /** Persist the server-selected source on the local resonator, including when the player takes it out. */
    public static boolean selectLocalSource(TileEntityDigitalMiner tile, ResourceLocation source) {
        var installed = state(tile);
        int mask = stats(tile).activeAugmentMask();
        for (var part : installed.augments()) {
            if ((mask & 1 << part.index()) != 0 && part.stack().getItem() instanceof VeinResonatorItem item && !item.remote()
                    && !VeinResonatorItem.hasBindings(part.stack())) {
                var copy = part.stack().copy();
                VeinResonatorItem.preference(copy, source);
                var sockets = installed.augments().stream().map(socket -> socket.index() == part.index()
                        ? new InstalledUpgrades.Socket(part.index(), copy) : socket).toList();
                write(tile, installed.withAugments(sockets));
                return true;
            }
        }
        return false;
    }

    public static boolean canInstall(BlockEntity host) {
        var level = requireServer(host);
        var machine = machineId(host);
        return (!MultiblockGeneratorSupport.isPart(host) || MultiblockGeneratorSupport.ready(host))
                && UpgradeServerConfig.limits().allowsMachine(machine) && UpgradeRules.current(level).components().values().stream()
                .anyMatch(component -> targetsComponent(host, machine, component));
    }

    public static Optional<BulkEjection> bulkEjection(BlockEntity host) {
        var installed = state(host);
        if (installed.component().isEmpty() || installed.augments().isEmpty()) {
            return Optional.empty();
        }
        var limits = UpgradeServerConfig.limits();
        var machine = machineId(host);
        if (!limits.allowsMachine(machine) || !limits.allowSpecializations()) {
            return Optional.empty();
        }
        var rules = rules(host);
        if (installed.augments().stream().noneMatch(socket -> {
            var rule = rules.augments().get(itemId(socket.stack()));
            return rule != null && rule.installRules().bulkEjection().isPresent();
        })) {
            return Optional.empty();
        }
        var component = activeComponent(host, installed, rules, machine);
        if (component == null) {
            return Optional.empty();
        }
        int slots = Math.min(component.slots(), limits.maxSlots());
        var componentId = itemId(installed.component().orElseThrow());
        return activeAugments(host, machine, installed, rules, limits, slots, componentId).stream()
                .flatMap(part -> part.definition().installRules().bulkEjection().stream()).findFirst();
    }

    public static int satchelRows(ServerLevel level, ItemStack part) {
        var definition = UpgradeRules.current(level).components().get(itemId(part));
        return definition == null ? 0
                : definition.satchelRows().orElse(part.is(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.get()) ? 2 : 0);
    }

    public static Optional<EquipmentIntegral.Profile> equipmentIntegral(ServerLevel level, ItemStack part) {
        var definition = UpgradeRules.current(level).components().get(itemId(part));
        return definition == null ? Optional.empty() : definition.equipmentIntegral().or(() ->
                part.is(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.get()) ? Optional.of(EquipmentIntegral.Profile.HARDENED) : Optional.empty());
    }

    private static boolean supportsAugment(BlockEntity host, ResourceLocation machine, UpgradeRules.Augment augment) {
        var ruleHost = MultiblockGeneratorSupport.ruleHost(host);
        boolean matching = targetsMachine(ruleHost, machine, augment.machineTypes())
                || augment.installRules().machineTags().stream().anyMatch(tag -> MekanismMachineSupport.matchesRuleTag(ruleHost.getBlockState(), tag))
                || augment.installRules().machineKinds().stream().anyMatch(kind -> kind.matches(ruleHost));
        if (MeSingleMachine.supports(host) && augment.usageMultiplier().orElse(BigDecimal.ONE).compareTo(BigDecimal.ONE) < 0
                && !MeSingleMachine.acceptsEfficiency(host)) return false;
        if (!matching || augment.scope() == UpgradeRules.Scope.FACTORY && !MekanismMachineSupport.isFactory(host)) {
            return false;
        }
        var multiblock = MultiblockGeneratorSupport.formed(host);
        return augment.specialization().map(effect -> switch (effect) {
            case VEIN_RESONATOR, MINING_FORTUNE, SILK_EFFICIENCY, REMOTE_EFFICIENCY,
                    PARALLEL_MINING, VEIN_CONSERVATION -> host instanceof TileEntityDigitalMiner;
            case SEED_RECOVERY -> host instanceof SeedRecoveryHost;
            case METERED_INFUSION -> host instanceof MeteredInfusionHost;
            case SLAG_SORTING -> host instanceof SlagSortingHost;
            case HEAT_RECOVERY -> host instanceof HeatRecoveryHost;
            case CATALYST_RECLAMATION -> host instanceof CatalystReclamationHost;
            case SAWDUST_RECOVERY -> MekanismMachineSupport.isNativeSawing(host);
            case GENERATOR_OUTPUT -> host instanceof NativeGenerator.OutputLimit;
            case GENERATOR_THROTTLE -> host instanceof NativeGenerator.Renewable;
            case GENERATOR_FUEL_RECOVERY -> host instanceof NativeGenerator.BioFuel;
            case RECONSTRUCTION, WIRELESS_CHARGING -> host instanceof dev.mekenthalpy.machine.WorkbenchTile bench && !bench.tinker();
            case CREATURE_PROCESSING -> host instanceof dev.mekenthalpy.machine.SolidProcessorTile tile
                  && tile.variant().kind() == dev.mekenthalpy.recipe.SolidProcessingRecipe.Kind.CENTRIFUGING;
            case GAS_BURN_RATE -> host instanceof NativeGenerator.Gas;
            case GENERATOR_EFFICIENCY -> host instanceof NativeGenerator.Gas || host instanceof NativeGenerator.ThermalConversion
                    || multiblock instanceof MultiblockGeneratorSupport.Heat;
            case RENEWABLE_GENERATION -> host instanceof NativeGenerator.BoostableRenewable;
            case MOONLIGHT_GENERATION -> host instanceof NativeGenerator.Solar && !(host instanceof NativeGenerator.Lunar);
            case RADIAL_ENHANCEMENT -> host instanceof RadialHost;
            case KNOWLEDGE_CONCENTRATOR -> host instanceof KnowledgeHost;
            case ALCHEMICAL_AMPLIFIER, ALCHEMICAL_EXTENDER -> host instanceof PotionDiffuserHost;
            case CYCLICAL_PROCESSING -> host instanceof CyclicalProcessingHost;
            case MULTI_SOURCE -> host instanceof SourceBoostHost;
            case BYPRODUCT_OVERFLOW -> host instanceof ByproductOverflowHost overflow && overflow.supportsByproductOverflow();
            case BYPRODUCT_ENRICHMENT -> host instanceof ByproductEnrichmentHost enrichment && enrichment.supportsByproductEnrichment();
            case FLUID_CAPACITY -> NativeStorageHolding.kind(host) == NativeStorageHolding.Kind.FLUID
                    || host instanceof NativeGenerator.LiquidFuel
                    || multiblock != null && MultiblockCapacities.supportsFluids(multiblock)
                    || host instanceof FluidCapacityHost fluidHost && fluidHost.supportsProcessingFluidCapacity()
                    || MeSingleMachine.supports(host) && host instanceof TileEntityMekanism machineTile
                    && machineTile.getFluidTanks(null).stream().anyMatch(AugmentableFluidTank.class::isInstance);
            case CHEMICAL_CAPACITY -> MekanismMachineSupport.supportsChemicalCapacity(host)
                    || multiblock != null && MultiblockCapacities.supportsChemicals(multiblock);
            case ENERGY_CAPACITY -> host instanceof TileEntityMekanism tile
                    && tile.getEnergyContainers(null).stream().anyMatch(energy -> energy instanceof AugmentableMachineEnergy
                            || host instanceof AddonAdvancedFactory && energy instanceof AugmentableEnergyBuffer);
            case ENERGY_COIL -> !(host instanceof NativeGenerator) && host instanceof TileEntityMekanism tile
                    && (MekanismMachineSupport.isNativeEnergyCube(tile)
                    || tile.getEnergyContainers(null).stream().anyMatch(AugmentableMachineEnergy.class::isInstance)
                    || MeSingleMachine.supports(host) && tile.getEnergyContainers(null).stream().anyMatch(AugmentableEnergyBuffer.class::isInstance));
            case ITEM_FILTER -> host instanceof TileEntityMekanism tile && tile.hasInventory() && MeSingleMachine.hasInput(tile, TransmissionType.ITEM);
            case BULK_EJECTION -> host instanceof TileEntityDigitalMiner || NativeStorageHolding.kind(host) == NativeStorageHolding.Kind.BIN
                    || supportsItemEjection(host);
            case FLUID_FILTER -> host instanceof TileEntityMekanism tile && tile.canHandleFluid() && MeSingleMachine.hasInput(tile, TransmissionType.FLUID);
        }).orElse(true);
    }

    private static boolean itemEjectorEnabled(TileEntityMekanism tile) {
        // Bins and the miner have dedicated ejectors and their own switches.
        if (tile instanceof TileEntityDigitalMiner || NativeStorageHolding.kind(tile) == NativeStorageHolding.Kind.BIN
                || !(tile instanceof ISideConfiguration side) || side.getConfig() == null) return true;
        var info = side.getConfig().getConfig(TransmissionType.ITEM);
        return info != null && info.isEjecting() && info.getSideConfig().stream().anyMatch(entry ->
                entry.getValue().canOutput() && info.getSlotInfo(entry.getKey()) instanceof InventorySlotInfo slots && !slots.getSlots().isEmpty());
    }

    private static boolean supportsItemEjection(BlockEntity host) {
        if (!(host instanceof ISideConfiguration side) || side.getEjector() == null || side.getConfig() == null) {
            return false;
        }
        var info = side.getConfig().getConfig(TransmissionType.ITEM);
        return info != null && info.getSupportedDataTypes().stream().anyMatch(type -> type.canOutput()
                && info.getSlotInfo(type) instanceof InventorySlotInfo slots && !slots.getSlots().isEmpty());
    }

    public interface SeedRecoveryHost {
    }

    public interface CatalystReclamationHost {
    }

    public interface MeteredInfusionHost {
    }

    public interface SlagSortingHost {
    }

    public interface HeatRecoveryHost {
    }

    public interface RadialHost {
        WorkArea workArea(int radiusBonus);
    }

    public interface KnowledgeHost {
    }

    public interface PotionDiffuserHost {
    }

    public interface CyclicalProcessingHost {
        boolean hasCycleRoute(ServerLevel level);
    }

    public interface ByproductOverflowHost {
        default boolean supportsByproductOverflow() {
            return true;
        }
    }

    public interface ByproductEnrichmentHost {
        default boolean supportsByproductEnrichment() {
            return true;
        }
    }

    public interface FluidCapacityHost {
        boolean supportsProcessingFluidCapacity();
    }

    /** Devices whose liquid volume follows device_tank_multiplier rather than processing_fluid_capacity_multiplier. */
    public interface DeviceTankHost extends FluidCapacityHost {
    }

    public interface SourceBoostHost {
        int extraSources(ServerLevel level);
    }

    public interface ReactorCoolantHost extends FluidCapacityHost {
    }

    public static long addonEnergyUsage(BlockEntity host, long nativeUsage) {
        if (nativeUsage <= 0 || host == null || !(host.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread()
                || host.isRemoved() || !(hasInstalledParts(host) || carriesProcessingProfile(host))) return nativeUsage;
        var profile = stats(host);
        if (MeSingleMachine.continuous(host)) return MeSingleMachine.operationCost(host, profile, nativeUsage);
        if (MeSingleMachine.supports(host) && host instanceof TileEntityMekanism machine) {
            int baseTicks = MekanismMachineSupport.nativeProcessingBaseTicks(machine);
            if (baseTicks > 0) return profile.processingEnergyPerTick(machine, baseTicks, nativeUsage);
        }
        return profile.energyPerTick(nativeUsage);
    }

    public static long generatorExportRate(BlockEntity host, long nativeRate) {
        return nativeRate > 0 && host.getLevel() instanceof ServerLevel level && level.getServer().isSameThread() && !host.isRemoved()
                && hasInstalledParts(host) ? stats(host).generatorExportRate(nativeRate) : nativeRate;
    }

    public static long heatGeneratorYield(BlockEntity host, long nativeYield, double releasedHeat) {
        if (nativeYield > 0 && releasedHeat > 0 && host.getLevel() instanceof ServerLevel level
                && level.getServer().isSameThread() && !host.isRemoved() && hasInstalledParts(host)) {
            return stats(host).efficientHeatYield(nativeYield, releasedHeat);
        }
        return nativeYield;
    }

    public static boolean hasInstalledParts(BlockEntity host) {
        return !state(host).isEmpty();
    }

    public static void moveInstalledParts(BlockEntity source, BlockEntity destination) {
        InstalledUpgrades installed = state(source);
        if (!installed.isEmpty()) {
            write(destination, installed);
            write(source, InstalledUpgrades.EMPTY);
        }
        var boost = source.getExistingDataOrNull(PROCESSING_PROFILE);
        if (boost != null) {
            destination.setData(PROCESSING_PROFILE, boost);
            source.removeData(PROCESSING_PROFILE);
        }
        // Before a native recipe loads its ticks, which would undo the change.
        applyPace(destination);
    }

    public static void writeCarriedParts(BlockEntity host, ItemStack drop, long energyReserve) {
        InstalledUpgrades installed = state(host);
        if (!installed.isEmpty() || energyReserve > 0) {
            var multiplier = host.getLevel() instanceof ServerLevel level ? storageRates(level, host, installed) : StorageRates.BASE;
            updateCarried(drop, installed, energyReserve, multiplier);
        }
    }

    public static void copyCarriedParts(ItemStack source, ItemStack destination) {
        CarriedUpgrades carried = source.get(CARRIED.get());
        if (carried != null) {
            if (NativeStorageHolding.hasContentCapacity(destination.getItem())) {
                updateCarried(destination, carried.installed(), carried.energyReserve(),
                        carriedStorageRates(currentRulesLevel(), destination, carried.installed(), carried.rates()));
            } else {
                destination.set(CARRIED.get(), carried);
            }
        }
    }

    private record StorageRates(BigDecimal capacity, BigDecimal transfer) {
        static final StorageRates BASE = new StorageRates(BigDecimal.ONE, BigDecimal.ONE);
    }

    private static StorageRates storageRates(ServerLevel level, BlockEntity host, InstalledUpgrades installed) {
        var kind = NativeStorageHolding.kind(host);
        if (kind == NativeStorageHolding.Kind.BIN) {
            var limits = UpgradeServerConfig.limits();
            var machine = machineId(host);
            if (!limits.allowsMachine(machine)) return StorageRates.BASE;
            var component = activeComponent(host, installed, UpgradeRules.current(level), machine);
            return component == null ? StorageRates.BASE : new StorageRates(component.itemStorageMultiplier().min(limits.maxCapacityMultiplier()), BigDecimal.ONE);
        }
        if (installed.component().isEmpty() || kind == null) return StorageRates.BASE;
        var active = stats(level, host, installed);
        if (kind == NativeStorageHolding.Kind.ENERGY) {
            return new StorageRates(active.capacityMultiplier().stripTrailingZeros(), active.energyTransferMultiplier().stripTrailingZeros());
        }
        var capacity = kind == NativeStorageHolding.Kind.FLUID ? active.processingFluidMultiplier() : active.processingChemicalMultiplier();
        return new StorageRates(capacity.stripTrailingZeros(), BigDecimal.ONE);
    }

    @Nullable
    static ServerLevel currentRulesLevel() {
        var server = ServerLifecycleHooks.getCurrentServer();
        return server != null && server.isSameThread() ? server.overworld() : null;
    }

    private static StorageRates carriedStorageRates(@Nullable ServerLevel level, ItemStack stack, InstalledUpgrades installed, StorageRates fallback) {
        if (installed.component().isEmpty() || !NativeStorageHolding.hasContentCapacity(stack.getItem())) return StorageRates.BASE;
        if (level == null || !level.getServer().isSameThread()) return fallback;
        var manager = level.getRecipeManager();
        var rules = UpgradeRules.current(level);
        var limits = UpgradeServerConfig.limits();
        var cache = STORAGE_FACTORS.get(manager);
        if (cache == null || cache.rules() != rules || cache.limits() != limits) {
            cache = new StorageFactors(rules, limits, new WeakHashMap<>());
            STORAGE_FACTORS.put(manager, cache);
        }
        // Only the immutable parts and destination tier determine eligibility. A lookup never modifies the item being simulated.
        return cache.byParts().computeIfAbsent(installed, key -> new HashMap<>()).computeIfAbsent(stack.getItem(), item -> {
            if (item instanceof BlockItem storage && storage.getBlock() instanceof BlockTile<?, ?> block) {
                var host = block.newBlockEntity(BlockPos.ZERO, block.defaultBlockState());
                if (host != null) return storageRates(level, host, installed);
            }
            return StorageRates.BASE;
        });
    }

    private record StorageFactors(UpgradeRules rules, UpgradeServerConfig.Limits limits, Map<InstalledUpgrades, Map<Item, StorageRates>> byParts) {
    }

    /** Bound to one bin slot. Inventory count changes never invalidate the capacity calculation. */
    public static final class BinCapacity {
        private InstalledUpgrades parts;
        private RecipeManager recipes;
        private UpgradeServerConfig.Limits limits;
        private ItemEnchantments enchantments;
        private int value;

        public int get(TileEntityMekanism host, int base) {
            var enchants = NativeStorageHolding.enchantments(host);
            if (!(host.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread() || host.isRemoved()) {
                return Holding.capacity(enchants, base);
            }
            var installed = state(host);
            if (installed.component().isEmpty() && enchants.isEmpty()) return base;
            var manager = level.getRecipeManager();
            var settings = UpgradeServerConfig.limits();
            if (installed != parts || manager != recipes || settings != limits || enchants != enchantments) {
                var factor = installed.component().isEmpty() ? BigDecimal.ONE : storageRates(level, host, installed).capacity();
                int upgraded = (int) Math.min(Integer.MAX_VALUE, Stats.scale(base, factor, RoundingMode.DOWN));
                value = Holding.capacity(enchants, upgraded);
                parts = installed;
                recipes = manager;
                limits = settings;
                enchantments = enchants;
            }
            return value;
        }
    }

    public static long carriedTankCapacity(ItemStack stack, long base) {
        return carriedStorageCapacity(stack, base);
    }

    public static long carriedStorageCapacity(ItemStack stack, long base) {
        var data = stack.get(CARRIED);
        var limits = UpgradeServerConfig.limits();
        if (data == null || !limits.allowsMachine(itemId(stack))) return base;
        var multiplier = carriedStorageRates(currentRulesLevel(), stack, data.installed(), data.rates()).capacity();
        return Stats.scale(base, multiplier.min(limits.maxCapacityMultiplier()), RoundingMode.DOWN);
    }

    public static long carriedCubeRate(ItemStack stack, long base) {
        var data = stack.get(CARRIED);
        if (data == null || !UpgradeServerConfig.limits().allowsMachine(itemId(stack))) return base;
        var rates = carriedStorageRates(currentRulesLevel(), stack, data.installed(), data.rates());
        return Stats.scale(base, rates.transfer(), RoundingMode.DOWN);
    }

    public static void syncCarriedTank(ItemStack stack) {
        if (NativeStorageHolding.isTank(stack.getItem())) syncCarriedStorage(stack);
    }

    public static void syncCarriedStorage(ItemStack stack) {
        if (!NativeStorageHolding.hasContentCapacity(stack.getItem())) return;
        var data = stack.get(CARRIED);
        if (data == null) return;
        var level = currentRulesLevel();
        if (level != null) {
            var multiplier = carriedStorageRates(level, stack, data.installed(), data.rates());
            if (multiplier.capacity().compareTo(data.tankMultiplier()) != 0 || multiplier.transfer().compareTo(data.transferMultiplier()) != 0) {
                updateCarried(stack, data.installed(), data.energyReserve(), multiplier);
            }
        }
    }

    public static long restoreCarriedParts(BlockEntity host, DataComponentMap input) {
        CarriedUpgrades carried = input.get(CARRIED.get());
        if (carried == null) {
            return 0;
        }
        write(host, carried.installed());
        host.setComponents(host.components().filter(type -> type != CARRIED.get()));
        return carried.energyReserve();
    }

    private static UpgradeRules.Component activeComponent(BlockEntity host, InstalledUpgrades installed, UpgradeRules rules, ResourceLocation machine) {
        UpgradeRules.Component component = installed.component().map(stack -> rules.components().get(itemId(stack))).orElse(null);
        return component != null && targetsComponent(host, machine, component) ? component : null;
    }

    private static boolean targetsComponent(BlockEntity host, ResourceLocation machine, UpgradeRules.Component component) {
        var ruleHost = MultiblockGeneratorSupport.ruleHost(host);
        return targetsMachine(ruleHost, machine, component.machineTypes())
                || component.machineTags().stream().anyMatch(tag -> MekanismMachineSupport.matchesRuleTag(ruleHost.getBlockState(), tag))
                || component.machineKinds().stream().anyMatch(kind -> kind.matches(ruleHost));
    }

    private static boolean targetsMachine(BlockEntity host, ResourceLocation machine, java.util.Set<ResourceLocation> targets) {
        if (targets.contains(machine)) {
            return true;
        }
        var reference = MekanismMachineSupport.factoryRuleParent(host);
        return reference != null && targets.contains(reference);
    }

    static InstalledUpgrades state(BlockEntity host) {
        var data = MultiblockGeneratorSupport.formed(host);
        if (data != null) {
            return MultiblockUpgrades.of(data).installed();
        }
        return host.hasData(INSTALLED) ? host.getData(INSTALLED) : InstalledUpgrades.EMPTY;
    }

    private static void write(BlockEntity host, InstalledUpgrades installed) {
        if (host instanceof MinerBridge bridge) bridge.mekenthalpy$miner().invalidate();
        var data = MultiblockGeneratorSupport.formed(host);
        if (data != null) {
            MultiblockUpgrades.of(data).replace(installed);
            MultiblockGeneratorSupport.syncParts((IMultiblock<?>) host);
        } else if (installed.isEmpty()) {
            host.removeData(INSTALLED);
        } else {
            host.setData(INSTALLED, installed);
        }
    }

    private static boolean multiblockFits(ServerLevel level, BlockEntity host, InstalledUpgrades current, InstalledUpgrades next) {
        var data = MultiblockGeneratorSupport.formed(host);
        return data == null || MultiblockCapacities.fits(data, stats(level, host, current), stats(level, host, next));
    }

    private static UpgradeRules rules(BlockEntity host) {
        return UpgradeRules.current(requireServer(host));
    }

    private static ServerLevel requireServer(BlockEntity host) {
        if (host.getLevel() instanceof ServerLevel level && level.getServer().isSameThread() && !host.isRemoved()) {
            return level;
        }
        throw new IllegalStateException("Machine upgrades require a live server-side block entity on the server thread");
    }

    private static ResourceLocation itemId(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem());
    }

    private static ResourceLocation machineId(BlockEntity host) {
        return BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(MultiblockGeneratorSupport.ruleHost(host).getType());
    }

    public enum InstallResult {
        INSTALLED,
        DISABLED_BY_SERVER,
        UNKNOWN_ITEM,
        WRONG_MACHINE,
        WRONG_SOCKET,
        COMPONENT_REQUIRED,
        INVALID_SLOT,
        OCCUPIED_SLOT,
        NO_FREE_SOCKET,
        OVER_CAPACITY,
        AUGMENT_REQUIRED,
        AUGMENT_CONFLICT,
        INSTALL_LIMIT,
        CAPACITY_LIMIT
    }

    record CarriedUpgrades(InstalledUpgrades installed, long energyReserve, BigDecimal tankMultiplier, BigDecimal transferMultiplier) {
        private StorageRates rates() {
            return new StorageRates(tankMultiplier, transferMultiplier);
        }

        // Keep the exact decimal product for chemical amounts beyond the precision of a double.
        private static final Codec<BigDecimal> TANK_MULTIPLIER = Codec.STRING.comapFlatMap(text -> {
            try {
                var value = new BigDecimal(text);
                if (value.compareTo(BigDecimal.ONE) >= 0 && value.compareTo(BigDecimal.valueOf(16)) <= 0) return DataResult.success(value);
            } catch (NumberFormatException ignored) {
            }
            return DataResult.error(() -> "Tank multiplier must be a decimal between 1 and 16");
        }, BigDecimal::toPlainString);
        private static final Codec<CarriedUpgrades> CODEC = RecordCodecBuilder.create(builder -> builder.group(
                InstalledUpgrades.CODEC.fieldOf("installed").forGetter(CarriedUpgrades::installed),
                Codec.LONG.validate(value -> value >= 0 ? DataResult.success(value) : DataResult.error(() -> "Negative energy reserve"))
                        .optionalFieldOf("energy_reserve", 0L).forGetter(CarriedUpgrades::energyReserve),
                TANK_MULTIPLIER.optionalFieldOf("tank_multiplier", BigDecimal.ONE).forGetter(CarriedUpgrades::tankMultiplier),
                Codec.doubleRange(1, 256).xmap(BigDecimal::valueOf, BigDecimal::doubleValue)
                        .optionalFieldOf("transfer_multiplier", BigDecimal.ONE).forGetter(CarriedUpgrades::transferMultiplier)
        ).apply(builder, CarriedUpgrades::new));
    }

    /** One flux linkage amplifier. Bonuses add up, power multipliers multiply. */
    public record Amplifier(double speedBonus, double powerMultiplier) {
        static final Codec<Amplifier> CODEC = RecordCodecBuilder.create(builder -> builder.group(
                Codec.doubleRange(0.01, 16).fieldOf("speed_bonus").forGetter(Amplifier::speedBonus),
                Codec.doubleRange(0.1, 10).optionalFieldOf("power_multiplier", 1D).forGetter(Amplifier::powerMultiplier)
        ).apply(builder, Amplifier::new));
    }

    /** Speed with and without the component, and the amplifiers' part of the price of an item. */
    private record Pace(double speed, double amplifiers, double power) {
        static final Pace NONE = new Pace(1, 1, 1);
    }

    /** Never saved. The rounding belongs to work that may start this tick and is -1 once that work has taken it. */
    private static final class LanePace {
        private final double[] rounding;
        private InstalledUpgrades installed;
        private Object rules, limits;
        private Pace pace;

        private LanePace(int lanes) {
            rounding = new double[lanes];
            Arrays.fill(rounding, -1);
        }

        private Pace of(ServerLevel level, BlockEntity host, InstalledUpgrades installed) {
            var rules = UpgradeRules.current(level);
            var limits = UpgradeServerConfig.limits();
            if (pace == null || this.installed != installed || this.rules != rules || this.limits != limits) {
                pace = combine(host, installed, rules);
                this.installed = installed;
                this.rules = rules;
                this.limits = limits;
            }
            return pace;
        }
    }

    /** A new speed for work in progress. Both factors compare a whole item with one at the old speed. */
    public record PaceChange(double time, double cost, double rounding) {
        static PaceChange between(ProcessingBoost before, ProcessingBoost after) {
            double time = after.time().doubleValue() / before.time().doubleValue();
            return new PaceChange(time, time * after.energy().doubleValue() / before.energy().doubleValue(), after.rounding());
        }

        /** Keeps the finished share of an item. Work that has begun never counts as unpaid. */
        public int progress(int ticks) {
            return ticks == 0 ? 0 : Math.max(1, (int) (ticks * time));
        }

        /** For machines that note the duration of their work. At least one tick is left. */
        public int duration(int ticks, int progress) {
            return Math.max(progress + 1, (int) (ticks * time + rounding));
        }

        public long fee(long fee, int ticksBefore, int ticksAfter) {
            return MathUtils.ceilToLong(fee * cost * ticksBefore / ticksAfter);
        }
    }

    /** The rounding is added to fractions of a tick before they are cut off. It differs for each piece of work, so the average is exact. */
    public record ProcessingBoost(BigDecimal time, BigDecimal energy, double rounding) {
        static final ProcessingBoost NONE = new ProcessingBoost(BigDecimal.ONE, BigDecimal.ONE, 0);
        private static final BigDecimal MIN_TIME = new BigDecimal("0.000000000001");
        private static final int MAX_SPEED = 1_000;
        private static final int MAX_POWER = 10 * MAX_SPEED * MAX_SPEED;
        private static final MathContext PRICE = new MathContext(12);
        static final Codec<ProcessingBoost> CODEC = RecordCodecBuilder.create(builder -> builder.group(
                Codec.doubleRange(MIN_TIME.doubleValue(), 1).xmap(BigDecimal::valueOf, BigDecimal::doubleValue)
                        .fieldOf("time_multiplier").forGetter(ProcessingBoost::time),
                Codec.doubleRange(0.001, MAX_POWER).xmap(BigDecimal::valueOf, BigDecimal::doubleValue).fieldOf("energy_multiplier").forGetter(ProcessingBoost::energy),
                Codec.doubleRange(0, 1).optionalFieldOf("rounding", 0D).forGetter(ProcessingBoost::rounding)
        ).apply(builder, ProcessingBoost::new));

        /** Each item costs speed times its normal energy, the same rule as Mekanism's own speed upgrade. */
        static ProcessingBoost of(Pace pace) {
            if (pace.speed() <= 1) return NONE;
            var speed = BigDecimal.valueOf(Math.min(pace.speed(), MAX_SPEED));
            return new ProcessingBoost(BigDecimal.ONE.divide(speed, 12, RoundingMode.DOWN).stripTrailingZeros(),
                    speed.multiply(speed).multiply(BigDecimal.valueOf(pace.power())).round(PRICE).stripTrailingZeros(), 0);
        }

        /** Saved values have another scale than fresh ones. */
        boolean sameSpeed(ProcessingBoost other) {
            return time.compareTo(other.time) == 0 && energy.compareTo(other.energy) == 0;
        }

        ProcessingBoost rounded(double next) {
            return this == NONE ? this : new ProcessingBoost(time, energy, next);
        }

        public double speed() {
            return 1 / time.doubleValue();
        }
    }

    /** The speed of each lane's current work. Lanes past the end run at base speed. */
    record LaneBoosts(List<ProcessingBoost> lanes) {
        static final LaneBoosts NONE = new LaneBoosts(List.of());
        // Saves from before per-lane speed hold one profile.
        static final Codec<LaneBoosts> CODEC = Codec.withAlternative(ProcessingBoost.CODEC.listOf(), ProcessingBoost.CODEC, List::of)
                .xmap(LaneBoosts::new, LaneBoosts::lanes);

        ProcessingBoost at(int lane) {
            return lane < lanes.size() ? lanes.get(lane) : ProcessingBoost.NONE;
        }

        LaneBoosts with(int lane, ProcessingBoost boost) {
            var next = new ArrayList<>(lanes);
            while (next.size() <= lane) next.add(ProcessingBoost.NONE);
            next.set(lane, boost);
            while (!next.isEmpty() && next.getLast().equals(ProcessingBoost.NONE)) next.removeLast();
            return new LaneBoosts(List.copyOf(next));
        }

        boolean isEmpty() {
            return lanes.isEmpty();
        }
    }

    public record BulkEjection(int requestsPerCycle, int idleTicks, int blockedTicks) {
        static final Codec<BulkEjection> CODEC = RecordCodecBuilder.create(builder -> builder.group(
                Codec.intRange(1, 32).fieldOf("requests_per_cycle").forGetter(BulkEjection::requestsPerCycle),
                Codec.intRange(1, 20).fieldOf("idle_ticks").forGetter(BulkEjection::idleTicks),
                Codec.intRange(1, 40).fieldOf("blocked_ticks").forGetter(BulkEjection::blockedTicks)
        ).apply(builder, BulkEjection::new));
    }

    public record Stats(int slots, int activeAugmentMask, BigDecimal capacityMultiplier, BigDecimal usageMultiplier,
                        boolean seedRecovery, BigDecimal liquidUsageMultiplier, int byproductChanceBonus, BigDecimal warmEnergyMultiplier,
                        boolean sawdustRecovery, BigDecimal fuelDurationMultiplier, BigDecimal exportMultiplier,
                        BigDecimal deviceRateMultiplier, BigDecimal deviceTankMultiplier, int areaRadiusBonus, boolean knowledgeStorage,
                        int potionAmplifierBonus, BigDecimal potionDurationMultiplier, boolean cyclicalProcessing,
                        boolean byproductOverflow, ByproductChance enrichmentChance, int enrichmentEnergyMultiplier,
                        BigDecimal processingFluidMultiplier,
                        BigDecimal processingChemicalMultiplier, Optional<Double> throttleMinimumRate, BigDecimal energyTransferMultiplier,
                        int catalystUseMultiplier, int catalystEnergyMultiplier, ProcessingBoost processingBoost, BigDecimal gasBurnRateMultiplier,
                        BigDecimal renewableGenerationMultiplier, BigDecimal moonlightGenerationMultiplier,
                        BigDecimal generatorEfficiencyMultiplier, BigDecimal sourceRateBonus) {
        /** The same machine-wide values with the speed of one factory lane. */
        public Stats forLane(BlockEntity host, int lane) {
            var boost = laneBoost(requireServer(host), host, state(host), lane);
            return boost.equals(processingBoost) ? this : withBoost(boost);
        }

        private Stats withBoost(ProcessingBoost boost) {
            return new Stats(slots, activeAugmentMask, capacityMultiplier, usageMultiplier, seedRecovery, liquidUsageMultiplier,
                    byproductChanceBonus, warmEnergyMultiplier, sawdustRecovery, fuelDurationMultiplier, exportMultiplier, deviceRateMultiplier,
                    deviceTankMultiplier, areaRadiusBonus, knowledgeStorage, potionAmplifierBonus, potionDurationMultiplier, cyclicalProcessing,
                    byproductOverflow, enrichmentChance, enrichmentEnergyMultiplier, processingFluidMultiplier, processingChemicalMultiplier,
                    throttleMinimumRate, energyTransferMultiplier, catalystUseMultiplier, catalystEnergyMultiplier, boost, gasBurnRateMultiplier, renewableGenerationMultiplier, moonlightGenerationMultiplier,
                    generatorEfficiencyMultiplier, sourceRateBonus);
        }

        public BigDecimal deviceRateMultiplier(int extraSources) {
            if (extraSources <= 0 || sourceRateBonus.signum() == 0) return deviceRateMultiplier;
            return deviceRateMultiplier.multiply(BigDecimal.ONE.add(sourceRateBonus.multiply(BigDecimal.valueOf(extraSources))));
        }

        public long deviceRate(long base, int extraSources) {
            return scale(base, deviceRateMultiplier(extraSources), RoundingMode.DOWN);
        }

        public int catalystUseChance(int nativeChance) {
            return nativeChance * catalystUseMultiplier / MAX_CHANCE;
        }

        public static long catalystEnergyPerTick(long base, int multiplier) {
            return scale(base, BigDecimal.valueOf(multiplier, 4), RoundingMode.UP);
        }

        public int deviceRate(int base) {
            return (int) scale(base, deviceRateMultiplier, RoundingMode.DOWN);
        }

        public int deviceTankCapacity(int base) {
            return (int) scale(base, deviceTankMultiplier, RoundingMode.DOWN);
        }

        public int processingFluidCapacity(int base) {
            return (int) Math.min(Integer.MAX_VALUE, scale(base, processingFluidMultiplier, RoundingMode.DOWN));
        }

        public long processingChemicalCapacity(long base) {
            return scale(base, processingChemicalMultiplier, RoundingMode.DOWN);
        }
        public int byproductChance(int baseChance) {
            return Math.min(MAX_CHANCE, baseChance + byproductChanceBonus);
        }

        public int fluidInput(int nominalAmount, int minimumAmount) {
            return Math.max(minimumAmount, (int) scale(nominalAmount, liquidUsageMultiplier, RoundingMode.UP));
        }

        public long energyCapacity(long nativeCapacity) {
            return scale(nativeCapacity, capacityMultiplier, RoundingMode.DOWN);
        }

        public long energyPerTick(long nativeUsage) {
            return scale(nativeUsage, effectiveUsageMultiplier(), RoundingMode.UP);
        }

        public long processingOperationEnergy(long nativeUsage) {
            return scale(nativeUsage, effectiveUsageMultiplier().multiply(processingBoost.time()), RoundingMode.UP);
        }

        public BigDecimal effectiveUsageMultiplier() {
            return effectiveUsageMultiplier(enrichmentEnergyMultiplier);
        }

        private BigDecimal effectiveUsageMultiplier(int enrichmentMultiplier) {
            return usageMultiplier.multiply(processingBoost.energy()).multiply(BigDecimal.valueOf(enrichmentMultiplier, 4));
        }

        /** Whole ticks for the present work. They vary by one, so that a lane reaches its exact speed on average. */
        public int processingTicks(int nativeTicks) {
            return Math.max(1, (int) (Math.max(1, nativeTicks) * processingBoost.time().doubleValue() + processingBoost.rounding()));
        }

        public int processingOperations(double nativeTicks, int nativeOperations) {
            return processingOperations(nativeTicks, nativeOperations, 1);
        }

        public int processingOperations(double nativeTicks, int nativeOperations, int nativeBatches) {
            if (Double.isNaN(nativeTicks)) {
                return nativeOperations;
            }
            // Unleashed represents sub-tick timing as a negative number of native operations.
            double nativeRate = (nativeTicks < 0 ? -nativeTicks : 1 / nativeTicks) * Math.max(1, nativeBatches);
            if (nativeOperations > 1) {
                nativeRate = Math.max(nativeRate, nativeTicks >= 1 ? nativeOperations / nativeTicks : nativeOperations);
            }
            // The native cache already limits its intake by the actual slot sizes and available power.
            int adjusted = (int) (nativeRate / processingBoost.time().doubleValue() + processingBoost.rounding());
            return Math.max(nativeOperations, adjusted);
        }

        public int processingOperations(IUpgradeTile tile, int baseTicks) {
            return Math.min(UpgradeServerConfig.limits().maxProcessingOperationsPerTick(),
                    processingOperations(MekanismUtils.getTicksD(tile, baseTicks), 1));
        }

        public long processingEnergyPerTick(IUpgradeTile tile, int baseTicks, long nativeUsage) {
            return processingEnergyPerTick(tile, baseTicks, nativeUsage, enrichmentEnergyMultiplier);
        }

        public long processingEnergyPerTick(IUpgradeTile tile, int baseTicks, long nativeUsage, int enrichmentMultiplier) {
            var usage = effectiveUsageMultiplier(enrichmentMultiplier);
            if (processingBoost.equals(ProcessingBoost.NONE)) {
                return scale(nativeUsage, usage, RoundingMode.UP);
            }
            // Spread the budget of one batch over the whole ticks it really takes. Batches finished within a tick each pay it in full.
            int nativeDuration = Math.max(1, MekanismUtils.getTicks(tile, baseTicks));
            var tickMultiplier = usage.multiply(processingBoost.time()).multiply(BigDecimal.valueOf(nativeDuration))
                    .divide(BigDecimal.valueOf(processingTicks(nativeDuration)), 12, RoundingMode.UP);
            return scale(nativeUsage, tickMultiplier, RoundingMode.UP);
        }

        public long warmEnergyPerTick(long nominalUsage) {
            return scale(nominalUsage, warmEnergyMultiplier, RoundingMode.UP);
        }

        public long bioFuelYield(long nativeYield) {
            return scale(nativeYield, fuelDurationMultiplier, RoundingMode.DOWN);
        }

        public long generatorExportRate(long nativeRate) {
            return scale(nativeRate, exportMultiplier, RoundingMode.DOWN);
        }

        public long gasBurnBudget(long nativeBudget) {
            return scale(nativeBudget, gasBurnRateMultiplier, RoundingMode.DOWN);
        }

        public long efficientGeneratorYield(long nativeYield) {
            return scale(nativeYield, generatorEfficiencyMultiplier, RoundingMode.DOWN);
        }

        public long efficientHeatYield(long nativeYield, double releasedHeat) {
            return nativeYield <= 0 || releasedHeat <= 0 ? nativeYield
                    : Math.max(nativeYield, Math.min(MathUtils.clampToLong(releasedHeat), efficientGeneratorYield(nativeYield)));
        }

        public long renewableGeneration(long nativeRate) {
            return scale(nativeRate, renewableGenerationMultiplier, RoundingMode.DOWN);
        }

        public boolean adjustsRenewableGeneration() {
            return throttleMinimumRate.isPresent() || renewableGenerationMultiplier.compareTo(BigDecimal.ONE) != 0;
        }

        public long energyTransfer(long nativeRate) {
            return scale(nativeRate, energyTransferMultiplier, RoundingMode.DOWN);
        }

        public long generatorProductionLimit(long nativeRate, long room, long capacity) {
            if (throttleMinimumRate.isEmpty()) {
                return nativeRate;
            }
            if (nativeRate <= 0 || room <= 0 || capacity <= 0) {
                return 0;
            }
            double fraction = Math.max(throttleMinimumRate.orElseThrow(), (double) room / capacity);
            return Math.min(Math.min(room, nativeRate), Math.max(1L, (long) (nativeRate * fraction)));
        }

        private static long scale(long value, BigDecimal multiplier, RoundingMode rounding) {
            if (value < 0) {
                throw new IllegalArgumentException("Native energy values must not be negative");
            }
            if (multiplier.compareTo(BigDecimal.ONE) == 0) {
                return value;
            }
            return BigDecimal.valueOf(value).multiply(multiplier).min(MAX_ENERGY).setScale(0, rounding).longValueExact();
        }
    }
}
