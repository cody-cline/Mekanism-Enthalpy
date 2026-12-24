package dev.mekenthalpy.upgrade;

import dev.mekenthalpy.item.EquipmentIntegral;
import dev.mekenthalpy.integration.mekanism.CustomMachineHost;
import dev.mekenthalpy.integration.mekanism.MagicMachineHost;
import dev.mekenthalpy.integration.mekanism.MekanismMachineSupport;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.io.IOException;
import java.io.Reader;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import mekanism.common.tile.prefab.TileEntityProgressMachine;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.tags.TagKey;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

record UpgradeRules(Map<ResourceLocation, Component> components, Map<ResourceLocation, Augment> augments,
                    Map<ResourceLocation, Set<ResourceLocation>> componentRequirements,
                    Map<ResourceLocation, MachineUpgrades.Amplifier> amplifiers) {
    static final int MAX_SLOTS = 8;
    private static final UpgradeRules EMPTY = new UpgradeRules(Map.of(), Map.of(), Map.of(), Map.of());
    private static final Map<RecipeManager, UpgradeRules> BY_RELOAD = Collections.synchronizedMap(new WeakHashMap<>());
    private static final FileToIdConverter COMPONENT_FILES = FileToIdConverter.json("mekenthalpy/integral_components");
    private static final FileToIdConverter AUGMENT_FILES = FileToIdConverter.json("mekenthalpy/augments");
    private static final FileToIdConverter SPEED_FILES = FileToIdConverter.json("mekenthalpy/speed_amplifiers");
    private static final Codec<Set<ResourceLocation>> MACHINES = ResourceLocation.CODEC.listOf()
            .validate(ids -> ids.isEmpty() ? DataResult.error(() -> "machine_types must not be empty") : DataResult.success(ids))
            .xmap(Set::copyOf, List::copyOf);
    private static final Codec<Set<ResourceLocation>> AUGMENT_IDS = ResourceLocation.CODEC.listOf(0, MAX_SLOTS)
            .xmap(Set::copyOf, List::copyOf);
    private static final Codec<Set<ResourceLocation>> TARGET_IDS = ResourceLocation.CODEC.listOf().xmap(Set::copyOf, List::copyOf);
    private static final Codec<Set<TagKey<Block>>> MACHINE_TAGS = TagKey.codec(Registries.BLOCK).listOf().xmap(Set::copyOf, List::copyOf);
    private static final Codec<Set<MachineKind>> MACHINE_KINDS = StringRepresentable.fromEnum(MachineKind::values).listOf()
            .xmap(Set::copyOf, List::copyOf);

    static UpgradeRules current(ServerLevel level) {
        // The server installs a new recipe manager only after a successful resource reload.
        return BY_RELOAD.getOrDefault(level.getRecipeManager(), EMPTY);
    }

    static void addReloadListener(AddReloadListenerEvent event) {
        RecipeManager recipes = event.getServerResources().getRecipeManager();
        event.addListener(new SimplePreparableReloadListener<UpgradeRules>() {
            @Override
            protected UpgradeRules prepare(ResourceManager resources, ProfilerFiller profiler) {
                var components = read(resources, COMPONENT_FILES, Component.CODEC);
                var augments = read(resources, AUGMENT_FILES, Augment.CODEC);
                var speed = read(resources, SPEED_FILES, MachineUpgrades.Amplifier.CODEC);
                for (ResourceLocation id : speed.keySet()) {
                    if (components.containsKey(id) || augments.containsKey(id)) {
                        throw new IllegalArgumentException("Speed amplifier also has a component or augment rule: " + id);
                    }
                }
                for (ResourceLocation id : augments.keySet()) {
                    if (components.containsKey(id)) {
                        throw new IllegalArgumentException("Upgrade item has both a component and an augment rule: " + id);
                    }
                }
                Set<ResourceLocation> verifiedAugments = new LinkedHashSet<>();
                for (ResourceLocation id : augments.keySet()) {
                    validateAugmentRequirements(id, augments, verifiedAugments, new LinkedHashSet<>());
                }
                Map<ResourceLocation, Component> resolved = new LinkedHashMap<>();
                Map<ResourceLocation, Set<ResourceLocation>> requirements = new LinkedHashMap<>();
                for (ResourceLocation id : components.keySet()) {
                    resolveComponent(id, components, resolved, requirements, new LinkedHashSet<>());
                }
                return new UpgradeRules(Map.copyOf(resolved), augments, Map.copyOf(requirements), speed);
            }

            @Override
            protected void apply(UpgradeRules rules, ResourceManager resources, ProfilerFiller profiler) {
                BY_RELOAD.put(recipes, rules);
            }
        });
    }

    boolean satisfiesComponent(ResourceLocation installed, ResourceLocation required) {
        return componentRequirements.getOrDefault(installed, Set.of()).contains(required);
    }

    private static void validateAugmentRequirements(ResourceLocation id, Map<ResourceLocation, Augment> augments,
                                                    Set<ResourceLocation> verified, Set<ResourceLocation> path) {
        if (verified.contains(id)) {
            return;
        }
        var augment = augments.get(id);
        if (augment == null) {
            throw new IllegalArgumentException("Missing required MKE augment " + id + " referenced by " + path);
        }
        if (!path.add(id)) {
            throw new IllegalArgumentException("Circular MKE augment requirements " + path + " -> " + id);
        }
        if (augment.installRules().requirements().conflicts().contains(id)) {
            throw new IllegalArgumentException("MKE augment conflicts with itself: " + id);
        }
        var dependencies = new LinkedHashSet<>(augment.installRules().requirements().all());
        dependencies.addAll(augment.installRules().requirements().any());
        for (var required : dependencies) {
            var prerequisite = augments.get(required);
            if (augment.installRules().requirements().conflicts().contains(required)
                    || prerequisite != null && prerequisite.installRules().requirements().conflicts().contains(id)) {
                throw new IllegalArgumentException("MKE augment " + id + " requires conflicting augment " + required);
            }
            validateAugmentRequirements(required, augments, verified, path);
        }
        path.remove(id);
        verified.add(id);
    }

    private static Component resolveComponent(ResourceLocation id, Map<ResourceLocation, Component> definitions,
                                              Map<ResourceLocation, Component> resolved,
                                              Map<ResourceLocation, Set<ResourceLocation>> requirements,
                                              Set<ResourceLocation> path) {
        var existing = resolved.get(id);
        if (existing != null) {
            return existing;
        }
        var definition = definitions.get(id);
        if (definition == null) {
            throw new IllegalArgumentException("Missing MKE integral component " + id + " inherited by " + path);
        }
        if (!path.add(id)) {
            throw new IllegalArgumentException("Circular MKE integral component inheritance " + path + " -> " + id);
        }
        var supported = definition.machineTypes();
        var tags = definition.machineTags();
        var kinds = definition.machineKinds();
        Set<ResourceLocation> accepted = new LinkedHashSet<>();
        if (definition.parent().isPresent()) {
            var parentId = definition.parent().orElseThrow();
            var parent = resolveComponent(parentId, definitions, resolved, requirements, path);
            accepted.addAll(requirements.get(parentId));
            if (supported.isEmpty() && tags.isEmpty() && kinds.isEmpty()) {
                supported = parent.machineTypes();
                tags = parent.machineTags();
                kinds = parent.machineKinds();
            }
        }
        accepted.add(id);
        var component = new Component(supported, definition.slots(), definition.capacityMultiplier(),
                definition.deviceRateMultiplier(), definition.deviceTankMultiplier(), definition.itemStorageMultiplier(), definition.processingFluidMultiplier(),
                definition.processingChemicalMultiplier(), definition.processingRateMultiplier(), definition.parent(), definition.satchelRows(),
                definition.equipmentIntegral(), tags, kinds);
        resolved.put(id, component);
        requirements.put(id, Set.copyOf(accepted));
        path.remove(id);
        return component;
    }

    private static <T> Map<ResourceLocation, T> read(ResourceManager resources, FileToIdConverter files, Codec<T> codec) {
        Map<ResourceLocation, T> definitions = new LinkedHashMap<>();
        for (Map.Entry<ResourceLocation, Resource> entry : files.listMatchingResources(resources).entrySet()) {
            ResourceLocation file = entry.getKey();
            ResourceLocation id = files.fileToId(file);
            try (Reader reader = entry.getValue().openAsReader()) {
                if (BuiltInRegistries.ITEM.get(id) == Items.AIR) {
                    throw new IllegalArgumentException("Rule must match a registered, non-air item ID");
                }
                definitions.put(id, codec.parse(JsonOps.INSTANCE, JsonParser.parseReader(reader)).getOrThrow());
            } catch (IOException | RuntimeException exception) {
                throw new IllegalStateException("Invalid MKE upgrade rule " + file + " from "
                        + entry.getValue().sourcePackId() + ": " + exception.getMessage(), exception);
            }
        }
        return Map.copyOf(definitions);
    }

    static Codec<Integer> wholeNumber(int min, int max) {
        return Codec.doubleRange(min, max).flatXmap(value -> {
            int whole = value.intValue();
            return value == whole ? DataResult.success(whole) : DataResult.error(() -> "Expected a whole number");
        }, value -> DataResult.success(value.doubleValue()));
    }

    record Component(Set<ResourceLocation> machineTypes, int slots, BigDecimal capacityMultiplier,
                     BigDecimal deviceRateMultiplier, BigDecimal deviceTankMultiplier, BigDecimal itemStorageMultiplier, BigDecimal processingFluidMultiplier,
                     BigDecimal processingChemicalMultiplier, BigDecimal processingRateMultiplier, Optional<ResourceLocation> parent, Optional<Integer> satchelRows,
                     Optional<EquipmentIntegral.Profile> equipmentIntegral, Set<TagKey<Block>> machineTags, Set<MachineKind> machineKinds) {
        private static final Codec<BigDecimal> MULTIPLIER =
                Codec.doubleRange(1.0, 16.0).xmap(BigDecimal::valueOf, BigDecimal::doubleValue);
        private static final Codec<Component> CODEC = RecordCodecBuilder.<Component>create(builder -> builder.group(
                MACHINES.optionalFieldOf("machine_types", Set.of()).forGetter(Component::machineTypes),
                wholeNumber(0, MAX_SLOTS).fieldOf("augment_slots").forGetter(Component::slots),
                MULTIPLIER.fieldOf("energy_capacity_multiplier").forGetter(Component::capacityMultiplier),
                MULTIPLIER.optionalFieldOf("device_rate_multiplier", BigDecimal.ONE).forGetter(Component::deviceRateMultiplier),
                MULTIPLIER.optionalFieldOf("device_tank_multiplier", BigDecimal.ONE).forGetter(Component::deviceTankMultiplier),
                MULTIPLIER.optionalFieldOf("item_storage_multiplier", BigDecimal.ONE).forGetter(Component::itemStorageMultiplier),
                MULTIPLIER.optionalFieldOf("processing_fluid_capacity_multiplier", BigDecimal.ONE).forGetter(Component::processingFluidMultiplier),
                MULTIPLIER.optionalFieldOf("processing_chemical_capacity_multiplier", BigDecimal.ONE).forGetter(Component::processingChemicalMultiplier),
                MULTIPLIER.optionalFieldOf("processing_rate_multiplier", BigDecimal.ONE).forGetter(Component::processingRateMultiplier),
                ResourceLocation.CODEC.optionalFieldOf("inherits").forGetter(Component::parent),
                wholeNumber(2, 6).optionalFieldOf("satchel_rows").forGetter(Component::satchelRows),
                EquipmentIntegral.Profile.CODEC.optionalFieldOf("equipment_integral").forGetter(Component::equipmentIntegral),
                MACHINE_TAGS.optionalFieldOf("machine_tags", Set.of()).forGetter(Component::machineTags),
                MACHINE_KINDS.optionalFieldOf("machine_kinds", Set.of()).forGetter(Component::machineKinds)
        ).apply(builder, Component::new)).validate(component -> component.machineTypes().isEmpty()
                && component.machineTags().isEmpty() && component.machineKinds().isEmpty() && component.parent().isEmpty()
                ? DataResult.error(() -> "Specify machine_types, machine_tags, machine_kinds or inherit the targets from another component")
                : DataResult.success(component));
    }

    enum MachineKind implements StringRepresentable {
        CUSTOM_MACHINE("custom_machine"),
        TIMED_CUSTOM_MACHINE("timed_custom_machine"),
        MAGIC_MACHINE("magic_machine"),
        MAGIC_FACTORY("magic_factory");

        private final String id;

        MachineKind(String id) {
            this.id = id;
        }

        boolean matches(BlockEntity host) {
            return switch (this) {
                case CUSTOM_MACHINE -> host instanceof CustomMachineHost;
                case TIMED_CUSTOM_MACHINE -> host instanceof CustomMachineHost && host instanceof TileEntityProgressMachine<?>;
                case MAGIC_MACHINE -> host instanceof MagicMachineHost;
                case MAGIC_FACTORY -> host instanceof MagicMachineHost && MekanismMachineSupport.isFactory(host);
            };
        }

        @Override
        public String getSerializedName() {
            return id;
        }
    }

    enum Specialization implements StringRepresentable {
        SEED_RECOVERY("seed_recovery"),
        METERED_INFUSION("metered_infusion"),
        SLAG_SORTING("slag_sorting"),
        HEAT_RECOVERY("heat_recovery"),
        CATALYST_RECLAMATION("catalyst_reclamation"),
        SAWDUST_RECOVERY("sawdust_recovery"),
        GENERATOR_FUEL_RECOVERY("generator_fuel_recovery"),
        GENERATOR_OUTPUT("generator_output"),
        GAS_BURN_RATE("gas_burn_rate"),
        GENERATOR_EFFICIENCY("generator_efficiency"),
        RENEWABLE_GENERATION("renewable_generation"),
        MOONLIGHT_GENERATION("moonlight_generation"),
        GENERATOR_THROTTLE("generator_throttle"),
        RADIAL_ENHANCEMENT("radial_enhancement"),
        KNOWLEDGE_CONCENTRATOR("knowledge_concentrator"),
        ALCHEMICAL_AMPLIFIER("alchemical_amplifier"),
        ALCHEMICAL_EXTENDER("alchemical_extender"),
        CYCLICAL_PROCESSING("cyclical_processing"),
        BYPRODUCT_OVERFLOW("byproduct_overflow"),
        BYPRODUCT_ENRICHMENT("byproduct_enrichment"),
        FLUID_CAPACITY("fluid_capacity"),
        CHEMICAL_CAPACITY("chemical_capacity"),
        BULK_EJECTION("bulk_ejection"),
        ENERGY_CAPACITY("energy_capacity"),
        ENERGY_COIL("energy_coil"),
        ITEM_FILTER("item_filter"),
        FLUID_FILTER("fluid_filter"),
        VEIN_RESONATOR("vein_resonator"),
        MINING_FORTUNE("mining_fortune"),
        SILK_EFFICIENCY("silk_efficiency"),
        REMOTE_EFFICIENCY("remote_efficiency"),
        PARALLEL_MINING("parallel_mining"),
        VEIN_CONSERVATION("vein_conservation"),
        RECONSTRUCTION("reconstruction"),
        WIRELESS_CHARGING("wireless_charging"),
        CREATURE_PROCESSING("creature_processing"),
        MULTI_SOURCE("multi_source");

        private static final Codec<Specialization> CODEC = StringRepresentable.fromEnum(Specialization::values);
        private final String id;

        Specialization(String id) {
            this.id = id;
        }

        @Override
        public String getSerializedName() {
            return id;
        }
    }

    enum Scope implements StringRepresentable {
        PROCESS("process"), MACHINE("machine"), FACTORY("factory"), SPECIALIZATION("specialization");

        private final String id;

        Scope(String id) {
            this.id = id;
        }

        @Override
        public String getSerializedName() {
            return id;
        }
    }

    record CatalystReclamation(int useMultiplier, int energyMultiplier) {
        private static final Codec<CatalystReclamation> CODEC = RecordCodecBuilder.create(builder -> builder.group(
                wholeNumber(0, MachineUpgrades.MAX_CHANCE).fieldOf("use_multiplier").forGetter(CatalystReclamation::useMultiplier),
                wholeNumber(MachineUpgrades.MAX_CHANCE, 4 * MachineUpgrades.MAX_CHANCE)
                        .fieldOf("energy_multiplier").forGetter(CatalystReclamation::energyMultiplier)
        ).apply(builder, CatalystReclamation::new));
    }

    record NativeGeneration(Optional<BigDecimal> gasBurnRateMultiplier, Optional<BigDecimal> renewableGenerationMultiplier,
                            Optional<BigDecimal> moonlightGenerationMultiplier, Optional<BigDecimal> generatorEfficiencyMultiplier,
                            Optional<BigDecimal> sourceRateBonus) {
        private static final MapCodec<NativeGeneration> CODEC = RecordCodecBuilder.mapCodec(builder -> builder.group(
                Codec.doubleRange(1, 4).xmap(BigDecimal::valueOf, BigDecimal::doubleValue)
                        .optionalFieldOf("gas_burn_rate_multiplier").forGetter(NativeGeneration::gasBurnRateMultiplier),
                Codec.doubleRange(1, 2).xmap(BigDecimal::valueOf, BigDecimal::doubleValue)
                        .optionalFieldOf("renewable_generation_multiplier").forGetter(NativeGeneration::renewableGenerationMultiplier),
                Codec.doubleRange(0, 1).xmap(BigDecimal::valueOf, BigDecimal::doubleValue)
                        .optionalFieldOf("moonlight_generation_multiplier").forGetter(NativeGeneration::moonlightGenerationMultiplier),
                Codec.doubleRange(1, 1.5).xmap(BigDecimal::valueOf, BigDecimal::doubleValue)
                        .optionalFieldOf("generator_efficiency_multiplier").forGetter(NativeGeneration::generatorEfficiencyMultiplier),
                Codec.doubleRange(0.01, 1).xmap(BigDecimal::valueOf, BigDecimal::doubleValue)
                        .optionalFieldOf("source_rate_bonus").forGetter(NativeGeneration::sourceRateBonus)
        ).apply(builder, NativeGeneration::new));
    }

    record ByproductEnrichment(BigDecimal chanceMultiplier, BigDecimal energyMultiplier) {
        private static final Codec<ByproductEnrichment> CODEC = RecordCodecBuilder.create(builder -> builder.group(
                Codec.doubleRange(1, 2).xmap(BigDecimal::valueOf, BigDecimal::doubleValue)
                        .fieldOf("chance_multiplier").forGetter(ByproductEnrichment::chanceMultiplier),
                Codec.doubleRange(1, 2).xmap(BigDecimal::valueOf, BigDecimal::doubleValue)
                        .fieldOf("energy_multiplier").forGetter(ByproductEnrichment::energyMultiplier)
        ).apply(builder, ByproductEnrichment::new));
    }

    record Requirements(Set<ResourceLocation> all, Set<ResourceLocation> any, Set<ResourceLocation> conflicts) {
        private static final MapCodec<Requirements> CODEC = RecordCodecBuilder.mapCodec(builder -> builder.group(
                AUGMENT_IDS.optionalFieldOf("requires_augments", Set.of()).forGetter(Requirements::all),
                AUGMENT_IDS.optionalFieldOf("requires_any_augments", Set.of()).forGetter(Requirements::any),
                AUGMENT_IDS.optionalFieldOf("conflicts_with", Set.of()).forGetter(Requirements::conflicts)
        ).apply(builder, Requirements::new));

        boolean required() {
            return !all.isEmpty() || !any.isEmpty();
        }

        boolean satisfiedBy(Set<ResourceLocation> installed) {
            return installed.containsAll(all) && (any.isEmpty() || !Collections.disjoint(any, installed));
        }
    }

    record InstallRules(Optional<Scope> scope, Requirements requirements, MinerUpgrades.Options mining,
                        Optional<BigDecimal> energyCapacityMultiplier, Optional<Double> throttleMinimumRate,
                        Optional<BigDecimal> energyTransferMultiplier, Set<ResourceLocation> equipmentTypes, Set<TagKey<Block>> machineTags,
                        Optional<CatalystReclamation> catalystReclamation,
                        Optional<MachineUpgrades.BulkEjection> bulkEjection, Set<MachineKind> machineKinds,
                        NativeGeneration nativeGeneration, Optional<ByproductEnrichment> byproductEnrichment) {
        private static final MapCodec<InstallRules> CODEC = RecordCodecBuilder.mapCodec(builder -> builder.group(
                StringRepresentable.fromEnum(Scope::values).optionalFieldOf("scope").forGetter(InstallRules::scope),
                Requirements.CODEC.forGetter(InstallRules::requirements),
                MinerUpgrades.Options.CODEC.forGetter(InstallRules::mining),
                Codec.doubleRange(1, 16).xmap(BigDecimal::valueOf, BigDecimal::doubleValue)
                        .optionalFieldOf("energy_capacity_multiplier").forGetter(InstallRules::energyCapacityMultiplier),
                Codec.doubleRange(0, 1).optionalFieldOf("throttle_minimum_rate").forGetter(InstallRules::throttleMinimumRate),
                Codec.doubleRange(1, 16).xmap(BigDecimal::valueOf, BigDecimal::doubleValue)
                        .optionalFieldOf("energy_transfer_multiplier").forGetter(InstallRules::energyTransferMultiplier),
                TARGET_IDS.optionalFieldOf("equipment_types", Set.of()).forGetter(InstallRules::equipmentTypes),
                MACHINE_TAGS.optionalFieldOf("machine_tags", Set.of()).forGetter(InstallRules::machineTags),
                CatalystReclamation.CODEC.optionalFieldOf("catalyst_reclamation").forGetter(InstallRules::catalystReclamation),
                MachineUpgrades.BulkEjection.CODEC.optionalFieldOf("bulk_ejection").forGetter(InstallRules::bulkEjection),
                MACHINE_KINDS.optionalFieldOf("machine_kinds", Set.of()).forGetter(InstallRules::machineKinds),
                NativeGeneration.CODEC.forGetter(InstallRules::nativeGeneration),
                ByproductEnrichment.CODEC.optionalFieldOf("byproduct_enrichment").forGetter(InstallRules::byproductEnrichment)
        ).apply(builder, InstallRules::new));
    }

    record Augment(Set<ResourceLocation> machineTypes, ResourceLocation requiredComponent, int maxPerMachine,
                   Optional<BigDecimal> usageMultiplier, Optional<Specialization> specialization,
                   Optional<BigDecimal> fluidUsageMultiplier, Optional<Integer> byproductChanceBonus,
                   Optional<BigDecimal> warmEnergyMultiplier, Optional<BigDecimal> fuelDurationMultiplier,
                   Optional<BigDecimal> exportMultiplier, Optional<Integer> areaRadiusBonus,
                   Optional<Integer> potionAmplifierBonus, Optional<BigDecimal> potionDurationMultiplier,
                   Optional<BigDecimal> fluidCapacityMultiplier, Optional<BigDecimal> chemicalCapacityMultiplier,
                   InstallRules installRules) {
        private static final Codec<Augment> CODEC = RecordCodecBuilder.<Augment>create(builder -> builder.group(
                TARGET_IDS.optionalFieldOf("machine_types", Set.of()).forGetter(Augment::machineTypes),
                ResourceLocation.CODEC.fieldOf("required_component").forGetter(Augment::requiredComponent),
                wholeNumber(1, MAX_SLOTS).fieldOf("max_per_machine").forGetter(Augment::maxPerMachine),
                Codec.doubleRange(0.01, 1.0).xmap(BigDecimal::valueOf, BigDecimal::doubleValue)
                        .optionalFieldOf("energy_usage_multiplier").forGetter(Augment::usageMultiplier),
                Specialization.CODEC.optionalFieldOf("specialization").forGetter(Augment::specialization),
                Codec.doubleRange(0.01, 1.0).xmap(BigDecimal::valueOf, BigDecimal::doubleValue)
                        .optionalFieldOf("fluid_usage_multiplier").forGetter(Augment::fluidUsageMultiplier),
                wholeNumber(0, MachineUpgrades.MAX_CHANCE)
                        .optionalFieldOf("byproduct_chance_bonus").forGetter(Augment::byproductChanceBonus),
                Codec.doubleRange(0.5, 1.0).xmap(BigDecimal::valueOf, BigDecimal::doubleValue)
                        .optionalFieldOf("warm_energy_multiplier").forGetter(Augment::warmEnergyMultiplier),
                Codec.doubleRange(1.0, 1.5).xmap(BigDecimal::valueOf, BigDecimal::doubleValue)
                        .optionalFieldOf("fuel_duration_multiplier").forGetter(Augment::fuelDurationMultiplier),
                Codec.doubleRange(1.0, 4.0).xmap(BigDecimal::valueOf, BigDecimal::doubleValue)
                        .optionalFieldOf("energy_export_multiplier").forGetter(Augment::exportMultiplier),
                wholeNumber(1, 3).optionalFieldOf("area_radius_bonus").forGetter(Augment::areaRadiusBonus),
                wholeNumber(1, 3).optionalFieldOf("potion_amplifier_bonus").forGetter(Augment::potionAmplifierBonus),
                Codec.doubleRange(0.25, 4).xmap(BigDecimal::valueOf, BigDecimal::doubleValue)
                        .optionalFieldOf("potion_duration_multiplier").forGetter(Augment::potionDurationMultiplier),
                Codec.doubleRange(1, 4).xmap(BigDecimal::valueOf, BigDecimal::doubleValue)
                        .optionalFieldOf("fluid_capacity_multiplier").forGetter(Augment::fluidCapacityMultiplier),
                Codec.doubleRange(1, 4).xmap(BigDecimal::valueOf, BigDecimal::doubleValue)
                        .optionalFieldOf("chemical_capacity_multiplier").forGetter(Augment::chemicalCapacityMultiplier),
                InstallRules.CODEC.forGetter(Augment::installRules)
        ).apply(builder, Augment::new)).validate(Augment::validate);

        Scope scope() {
            return installRules.scope().orElse(specialization.isPresent() ? Scope.SPECIALIZATION : Scope.PROCESS);
        }

        int copyLimit(int slots, int batchLimit) {
            return installRules.mining().copyLimit(maxPerMachine, slots, batchLimit);
        }

        private static DataResult<Augment> validate(Augment augment) {
            if (augment.machineTypes.isEmpty() && augment.installRules.equipmentTypes().isEmpty()
                    && augment.installRules.machineTags().isEmpty() && augment.installRules.machineKinds().isEmpty()) {
                return DataResult.error(() -> "Specify at least one machine or equipment type");
            }
            if (augment.usageMultiplier.isPresent() == augment.specialization.isPresent()) {
                return DataResult.error(() -> "Specify exactly one of energy_usage_multiplier or specialization");
            }
            Specialization effect = augment.specialization.orElse(null);
            var mining = augment.installRules.mining();
            if (!mining.matches(effect)) {
                return DataResult.error(() -> "Expected exactly the mining settings for specialization " + effect);
            }
            if ((effect == Specialization.BULK_EJECTION) != augment.installRules.bulkEjection().isPresent()) {
                return DataResult.error(() -> "bulk_ejection settings are required only for bulk_ejection specialization");
            }
            if ((effect == Specialization.METERED_INFUSION) != augment.fluidUsageMultiplier.isPresent()) {
                return DataResult.error(() -> "fluid_usage_multiplier is required only for metered_infusion");
            }
            boolean enrichment = augment.installRules.byproductEnrichment().isPresent();
            boolean usesFlatBonus = effect == Specialization.SLAG_SORTING || effect == Specialization.BYPRODUCT_ENRICHMENT && !enrichment;
            if (usesFlatBonus != augment.byproductChanceBonus.isPresent() || enrichment && effect != Specialization.BYPRODUCT_ENRICHMENT) {
                return DataResult.error(() -> "byproduct_enrichment requires a multiplier pair or a legacy chance bonus; slag_sorting requires a chance bonus");
            }
            boolean heatRecovery = effect == Specialization.HEAT_RECOVERY;
            if (heatRecovery != augment.warmEnergyMultiplier.isPresent()) {
                return DataResult.error(() -> "warm_energy_multiplier is required only for heat_recovery");
            }
            if ((effect == Specialization.CATALYST_RECLAMATION) != augment.installRules.catalystReclamation().isPresent()) {
                return DataResult.error(() -> "catalyst_reclamation settings are required only for catalyst_reclamation");
            }
            if ((effect == Specialization.GENERATOR_FUEL_RECOVERY) != augment.fuelDurationMultiplier.isPresent()) {
                return DataResult.error(() -> "fuel_duration_multiplier is required only for generator_fuel_recovery");
            }
            if ((effect == Specialization.GENERATOR_OUTPUT) != augment.exportMultiplier.isPresent()) {
                return DataResult.error(() -> "energy_export_multiplier is required only for generator_output");
            }
            var nativeGeneration = augment.installRules.nativeGeneration();
            if ((effect == Specialization.GAS_BURN_RATE) != nativeGeneration.gasBurnRateMultiplier().isPresent()) {
                return DataResult.error(() -> "gas_burn_rate_multiplier is required only for gas_burn_rate");
            }
            if ((effect == Specialization.GENERATOR_EFFICIENCY) != nativeGeneration.generatorEfficiencyMultiplier().isPresent()) {
                return DataResult.error(() -> "generator_efficiency_multiplier is required only for generator_efficiency");
            }
            if ((effect == Specialization.RENEWABLE_GENERATION) != nativeGeneration.renewableGenerationMultiplier().isPresent()) {
                return DataResult.error(() -> "renewable_generation_multiplier is required only for renewable_generation");
            }
            if ((effect == Specialization.MOONLIGHT_GENERATION) != nativeGeneration.moonlightGenerationMultiplier().isPresent()) {
                return DataResult.error(() -> "moonlight_generation_multiplier is required only for moonlight_generation");
            }
            if ((effect == Specialization.MULTI_SOURCE) != nativeGeneration.sourceRateBonus().isPresent()
                    || effect == Specialization.MULTI_SOURCE && augment.maxPerMachine != 1) {
                return DataResult.error(() -> "Only multi_source accepts source_rate_bonus and it requires a single copy");
            }
            if ((effect == Specialization.GENERATOR_THROTTLE) != augment.installRules.throttleMinimumRate().isPresent()) {
                return DataResult.error(() -> "throttle_minimum_rate is required only for generator_throttle");
            }
            if ((effect == Specialization.RADIAL_ENHANCEMENT) != augment.areaRadiusBonus.isPresent()) {
                return DataResult.error(() -> "area_radius_bonus is required only for radial_enhancement");
            }
            if ((effect == Specialization.ALCHEMICAL_AMPLIFIER) != augment.potionAmplifierBonus.isPresent()) {
                return DataResult.error(() -> "potion_amplifier_bonus is required only for alchemical_amplifier");
            }
            var potionDuration = augment.potionDurationMultiplier;
            if (effect == Specialization.ALCHEMICAL_EXTENDER) {
                if (potionDuration.isEmpty() || potionDuration.orElseThrow().compareTo(BigDecimal.ONE) < 0) {
                    return DataResult.error(() -> "alchemical_extender requires potion_duration_multiplier of at least one");
                }
            } else if (potionDuration.isPresent() && (effect != Specialization.ALCHEMICAL_AMPLIFIER
                    || potionDuration.orElseThrow().compareTo(BigDecimal.ONE) > 0)) {
                return DataResult.error(() -> "only alchemical_amplifier accepts a potion_duration_multiplier at or below one");
            }
            if ((effect == Specialization.FLUID_CAPACITY) != augment.fluidCapacityMultiplier.isPresent()) {
                return DataResult.error(() -> "fluid_capacity_multiplier is required only for fluid_capacity");
            }
            if ((effect == Specialization.CHEMICAL_CAPACITY) != augment.chemicalCapacityMultiplier.isPresent()) {
                return DataResult.error(() -> "chemical_capacity_multiplier is required only for chemical_capacity");
            }
            boolean coil = effect == Specialization.ENERGY_COIL;
            if ((effect == Specialization.ENERGY_CAPACITY || coil) != augment.installRules.energyCapacityMultiplier().isPresent()) {
                return DataResult.error(() -> "energy_capacity_multiplier is required only for energy_capacity or energy_coil");
            }
            if (effect == Specialization.ENERGY_CAPACITY && augment.installRules.energyCapacityMultiplier().orElseThrow().doubleValue() > 4) {
                return DataResult.error(() -> "energy_capacity supports a capacity multiplier up to 4");
            }
            if (coil != augment.installRules.energyTransferMultiplier().isPresent()) {
                return DataResult.error(() -> "energy_transfer_multiplier belongs to energy_coil");
            }
            boolean supportsEquipment = coil || effect == Specialization.FLUID_CAPACITY || effect == Specialization.RADIAL_ENHANCEMENT
                    || effect == Specialization.ITEM_FILTER;
            if (!supportsEquipment && !augment.installRules.equipmentTypes().isEmpty()) {
                return DataResult.error(() -> "equipment_types is only valid for an augment with a portable effect");
            }
            return DataResult.success(augment);
        }
    }
}
