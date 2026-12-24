package dev.mekenthalpy.upgrade;

import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.config.UpgradeServerConfig;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import mekanism.common.block.prefab.BlockTile;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class UpgradeTooltips {
    private static Map<ResourceLocation, List<Component>> clientDetails = Map.of();

    private UpgradeTooltips() {
    }

    public static void register(IEventBus bus) {
        bus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1")
                .playToClient(Details.TYPE, Details.CODEC, (packet, context) -> clientDetails = Map.copyOf(packet.entries())));
        NeoForge.EVENT_BUS.addListener(UpgradeTooltips::sync);
    }

    private static void sync(OnDatapackSyncEvent event) {
        var players = event.getRelevantPlayers().filter(player -> player.connection.hasChannel(Details.TYPE)).toList();
        if (!players.isEmpty()) {
            var payload = new Details(describe(players.getFirst().serverLevel()));
            for (var player : players) {
                PacketDistributor.sendToPlayer(player, payload);
            }
        }
    }

    public static Component installationFailure(ServerLevel level, ItemStack part, MachineUpgrades.InstallResult result) {
        if (result == MachineUpgrades.InstallResult.COMPONENT_REQUIRED) {
            var rule = UpgradeRules.current(level).augments().get(BuiltInRegistries.ITEM.getKey(part.getItem()));
            if (rule != null) return Component.translatable("message.mekenthalpy.install.required_integral", itemName(rule.requiredComponent()));
        }
        return Component.translatable("message.mekenthalpy.install." + result.name().toLowerCase(Locale.ROOT));
    }

    public static boolean isClientMachinePart(ItemStack stack) {
        return clientDetails.containsKey(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    public static List<Component> details(ItemStack stack) {
        return clientDetails.getOrDefault(BuiltInRegistries.ITEM.getKey(stack.getItem()), List.of());
    }

    /** The item's name, with the amount in front when there is more than one. */
    public static Component counted(ItemStack stack) {
        return stack.getCount() < 2 ? stack.getHoverName() : Component.literal(stack.getCount() + " × ").append(stack.getHoverName());
    }

    public static List<ItemStack> carriedAmplifiers(ItemStack machine) {
        var carried = MachineUpgrades.carriedState(machine);
        return carried == null ? List.of() : carried.installed().speed().stream().map(socket -> socket.stack().copy()).toList();
    }

    public static void clear() {
        clientDetails = Map.of();
    }

    private static Map<ResourceLocation, List<Component>> describe(ServerLevel level) {
        var rules = UpgradeRules.current(level);
        var details = new HashMap<ResourceLocation, List<Component>>();
        var examples = new MachineExamples(rules);
        var limits = UpgradeServerConfig.limits();
        rules.components().forEach((id, rule) -> {
            var lines = new ArrayList<Component>();
            lines.add(stat("sockets", Math.min(rule.slots(), limits.maxSlots())));
            lines.add(stat("energy_capacity", percent(rule.capacityMultiplier().min(limits.maxCapacityMultiplier()))));
            multiplier(lines, "device_rate", rule.deviceRateMultiplier());
            if (rule.processingRateMultiplier().compareTo(BigDecimal.ONE) != 0) {
                lines.add(stat("speed_multiplier", decimal(rule.processingRateMultiplier())));
                addSpeedNotes(lines);
            }
            multiplier(lines, "device_tank", rule.deviceTankMultiplier());
            multiplier(lines, "item_storage", rule.itemStorageMultiplier());
            multiplier(lines, "fluid_capacity", rule.processingFluidMultiplier());
            multiplier(lines, "chemical_capacity", rule.processingChemicalMultiplier());
            rule.equipmentIntegral().ifPresent(profile -> {
                lines.add(stat("equipment_capacity", percent(BigDecimal.valueOf(profile.capacityMultiplier()))));
                multiplier(lines, "equipment_transfer", BigDecimal.valueOf(profile.transferMultiplier()));
            });
            rule.satchelRows().ifPresent(rows -> lines.add(stat("satchel_slots", rows * 9)));
            examples.append(lines, id, rule.machineTypes(), rule.machineTags());
            details.put(id, lines);
        });
        rules.amplifiers().forEach((id, amplifier) -> {
            var lines = new ArrayList<Component>();
            lines.add(stat("speed_bonus", percent(BigDecimal.valueOf(amplifier.speedBonus()))));
            lines.add(stat("power_factor", decimal(BigDecimal.valueOf(amplifier.powerMultiplier()))));
            addSpeedNotes(lines);
            details.put(id, lines);
        });
        rules.augments().forEach((id, rule) -> {
            var lines = new ArrayList<Component>();
            var install = rule.installRules();
            rule.specialization().ifPresent(effect -> {
                switch (effect) {
                    case SEED_RECOVERY, SAWDUST_RECOVERY, KNOWLEDGE_CONCENTRATOR, CYCLICAL_PROCESSING, BYPRODUCT_OVERFLOW,
                            GAS_BURN_RATE, GENERATOR_EFFICIENCY, RENEWABLE_GENERATION, MOONLIGHT_GENERATION ->
                            lines.add(Component.translatable("tooltip.mekenthalpy." + effect.getSerializedName() + "_augment").withStyle(ChatFormatting.GRAY));
                    case ITEM_FILTER, FLUID_FILTER -> {
                        lines.add(Component.translatable("tooltip.mekenthalpy.ingress_filter").withStyle(ChatFormatting.GRAY));
                        lines.add(stat("filter_group"));
                    }
                    case ENERGY_CAPACITY -> lines.add(stat("capacity_highest"));
                    default -> { }
                }
            });
            var miner = install.mining();
            int limit = miner.present()
                    ? rule.copyLimit(Math.min(MinerUpgrades.maxSlots(rules, rule), limits.maxSlots()), limits.maxProcessingOperationsPerTick())
                    : Math.min(rule.maxPerMachine(), limits.maxSlots());
            miner.fortune().ifPresent(value -> {
                lines.add(stat("mining_fortune", value.effectiveLevel(level), percent(BigDecimal.valueOf(value.energyMultiplier()))));
                if (limit > 1) lines.add(stat("mining_fortune_extra", percent(BigDecimal.valueOf(value.energyMultiplier()).subtract(BigDecimal.ONE))));
                lines.add(stat("mining_fortune_silk"));
            });
            miner.silkCost().ifPresent(value -> {
                lines.add(stat("mining_silk", percent(BigDecimal.valueOf(value))));
                lines.add(stat("mining_silk_minimum"));
            });
            miner.remoteSurcharge().ifPresent(value -> lines.add(stat("mining_remote", percent(BigDecimal.valueOf(value)))));
            miner.batches().ifPresent(value -> {
                if (limit == 0) {
                    lines.add(Component.translatable("message.mekenthalpy.install.disabled_by_server").withStyle(ChatFormatting.GRAY));
                } else if (limit == 1) {
                    lines.add(stat("mining_parallel", Math.min(value, limits.maxProcessingOperationsPerTick())));
                } else {
                    lines.add(value == 2 ? stat("mining_parallel_stack") : stat("mining_parallel_first", value));
                    lines.add(stat("mining_parallel_cost"));
                }
                lines.add(stat("mining_native_veins"));
            });
            miner.conservationPercent().ifPresent(value -> {
                lines.add(stat("mining_conservation", value + "%"));
                if (limit > 1) lines.add(stat("mining_conservation_stack", miner.rebate(2) + "%"));
                lines.add(stat("mining_native_veins"));
            });
            rule.usageMultiplier().ifPresent(value -> lines.add(stat("energy_usage", percent(value))));
            rule.fluidUsageMultiplier().ifPresent(value -> multiplier(lines, "fluid_usage", value));
            rule.warmEnergyMultiplier().ifPresent(value -> multiplier(lines, "warm_usage", value));
            rule.byproductChanceBonus().ifPresent(value -> lines.add(stat("byproduct_chance", decimal(BigDecimal.valueOf(value, 2)))));
            install.byproductEnrichment().ifPresent(effect -> {
                multiplier(lines, "byproduct_chance_multiplier", effect.chanceMultiplier());
                multiplier(lines, "energy_usage", effect.energyMultiplier());
            });
            rule.fuelDurationMultiplier().ifPresent(value -> multiplier(lines, "fuel_yield", value));
            rule.exportMultiplier().ifPresent(value -> multiplier(lines, "energy_output", value));
            rule.areaRadiusBonus().ifPresent(value -> lines.add(stat("radius", value)));
            rule.potionAmplifierBonus().ifPresent(value -> lines.add(stat("potion_amplifier", value)));
            rule.potionDurationMultiplier().ifPresent(value -> multiplier(lines, "potion_duration", value));
            rule.fluidCapacityMultiplier().ifPresent(value -> multiplier(lines, "fluid_storage", value));
            rule.chemicalCapacityMultiplier().ifPresent(value -> multiplier(lines, "chemical_storage", value));
            install.energyCapacityMultiplier().ifPresent(value -> multiplier(lines, "energy_capacity", value));
            install.energyTransferMultiplier().ifPresent(value -> multiplier(lines, "equipment_transfer", value));
            install.bulkEjection().ifPresent(value -> lines.add(stat("bulk_ejection", value.requestsPerCycle(), value.blockedTicks())));
            install.throttleMinimumRate().ifPresent(value -> lines.add(stat("minimum_output", percent(BigDecimal.valueOf(value)))));
            install.catalystReclamation().ifPresent(effect -> {
                multiplier(lines, "catalyst_use", BigDecimal.valueOf(effect.useMultiplier(), 4));
                multiplier(lines, "energy_usage", BigDecimal.valueOf(effect.energyMultiplier(), 4));
            });
            var nativeGeneration = install.nativeGeneration();
            nativeGeneration.sourceRateBonus().ifPresent(value -> {
                lines.add(stat("source_bonus", percent(value)));
                lines.add(stat("source_water"));
                lines.add(stat("source_lava"));
            });
            nativeGeneration.gasBurnRateMultiplier().ifPresent(value -> multiplier(lines, "gas_burn_rate", value));
            nativeGeneration.generatorEfficiencyMultiplier().ifPresent(value -> multiplier(lines, "generator_efficiency", value));
            nativeGeneration.renewableGenerationMultiplier().ifPresent(value -> multiplier(lines, "generation", value));
            nativeGeneration.moonlightGenerationMultiplier().ifPresent(value -> lines.add(stat("moonlight_generation", percent(value))));
            lines.add(stat("component_required", itemName(rule.requiredComponent())));
            lines.add(stat("install_limit", limit));
            var required = install.requirements();
            if (!required.all().isEmpty()) lines.add(stat("requires", names(required.all())));
            if (!required.any().isEmpty()) lines.add(stat("requires_any", names(required.any().stream().sorted().toList())));
            if (!required.conflicts().isEmpty()) lines.add(stat("conflicts", names(required.conflicts())));
            examples.append(lines, id, rule.machineTypes(), install.machineTags());
            addEquipment(lines, install.equipmentTypes());
            details.put(id, lines);
        });
        return details;
    }

    private static void addSpeedNotes(List<Component> lines) {
        lines.add(stat("speed_cost"));
        lines.add(stat("factory_parts"));
    }

    /** A tag selects candidates. The actual installation check also inspects capabilities and server limits.
     * Keep a handful of detached machine probes only for the duration of a data sync. */
    private record MachineExamples(UpgradeRules rules, Map<ResourceLocation, Optional<BlockEntity>> probes) {
        MachineExamples(UpgradeRules rules) {
            this(rules, new HashMap<>());
        }

        void append(List<Component> lines, ResourceLocation part, Set<ResourceLocation> machines, Set<TagKey<Block>> tags) {
            var targets = new HashSet<>(machines);
            for (var tag : tags) {
                BuiltInRegistries.BLOCK.getTag(tag).ifPresent(blocks -> blocks.forEach(block -> targets.add(BuiltInRegistries.BLOCK.getKey(block.value()))));
            }
            var item = BuiltInRegistries.ITEM.get(part).getDefaultInstance();
            var accepted = targets.stream().sorted().filter(id -> accepts(id, item)).limit(3).toList();
            if (!accepted.isEmpty()) lines.add(stat("machines_with_examples", names(accepted)));
        }

        private boolean accepts(ResourceLocation id, ItemStack part) {
            try {
                return probes.computeIfAbsent(id, key -> {
                    if (BuiltInRegistries.BLOCK.get(key) instanceof BlockTile<?, ?> block && BuiltInRegistries.ITEM.containsKey(key)) {
                        return Optional.ofNullable(block.newBlockEntity(BlockPos.ZERO, block.defaultBlockState()));
                    }
                    return Optional.empty();
                }).filter(host -> MachineUpgrades.acceptsExample(host, rules, part)).isPresent();
            } catch (RuntimeException error) {
                // Some optional blocks need a world during construction. Their placed menu still has the authoritative list.
                probes.put(id, Optional.empty());
                com.mojang.logging.LogUtils.getLogger().debug("Cannot inspect {} as a detached machine", id, error);
                return false;
            }
        }
    }

    private static void addEquipment(List<Component> lines, Set<ResourceLocation> equipment) {
        if (!equipment.isEmpty()) {
            var ordered = equipment.stream().sorted().toList();
            var examples = names(ordered.subList(0, Math.min(3, ordered.size())));
            lines.add(ordered.size() > 3 ? stat("equipment", Component.translatable(
                    "tooltip.mekenthalpy.targets_more", examples, ordered.size() - 3)) : stat("equipment", examples));
        }
    }

    private static Component names(Iterable<ResourceLocation> ids) {
        var names = Component.empty();
        for (var id : ids) {
            if (!names.getSiblings().isEmpty()) names.append(", ");
            names.append(itemName(id));
        }
        return names;
    }

    private static Component itemName(ResourceLocation id) {
        return BuiltInRegistries.ITEM.getOptional(id).map(item -> item.getDefaultInstance().getHoverName())
                .orElseGet(() -> Component.literal(id.toString()));
    }

    private static void multiplier(List<Component> lines, String key, BigDecimal value) {
        if (value.compareTo(BigDecimal.ONE) != 0) lines.add(stat(key, percent(value)));
    }

    private static String percent(BigDecimal value) {
        return decimal(value.movePointRight(2)) + "%";
    }

    private static String decimal(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private static Component stat(String key, Object... value) {
        return Component.translatable("tooltip.mekenthalpy.stat." + key, value).withStyle(ChatFormatting.GRAY);
    }

    private record Details(Map<ResourceLocation, List<Component>> entries) implements CustomPacketPayload {
        private static final Type<Details> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, "upgrade_tooltips"));
        private static final StreamCodec<RegistryFriendlyByteBuf, Details> CODEC = StreamCodec.composite(
                ByteBufCodecs.map(HashMap::new, ResourceLocation.STREAM_CODEC, ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list())),
                Details::entries, Details::new);

        @Override
        public Type<Details> type() {
            return TYPE;
        }
    }
}
