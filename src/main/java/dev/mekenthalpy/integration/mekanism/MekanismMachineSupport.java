package dev.mekenthalpy.integration.mekanism;

import dev.mekenthalpy.mixin.UpgradeSupportAccessor;
import mekanism.common.block.attribute.AttributeUpgradeSupport;
import mekanism.api.Upgrade;
import dev.mekenthalpy.machine.AquaticEntanglerTile;
import dev.mekenthalpy.machine.CollectorTile;
import dev.mekenthalpy.machine.EnthalpyConfigurableTile;
import dev.mekenthalpy.machine.EnvironmentalGeneratorTile;
import dev.mekenthalpy.machine.ExperienceCondenserTile;
import dev.mekenthalpy.machine.HigherFactories;
import dev.mekenthalpy.machine.HiveHopperTile;
import dev.mekenthalpy.machine.FluidTransposerTile;
import dev.mekenthalpy.machine.InductionReclaimerTile;
import dev.mekenthalpy.machine.OrganicInfuserTile;
import dev.mekenthalpy.machine.PotionDiffuserTile;
import dev.mekenthalpy.machine.RockMelterTile;
import dev.mekenthalpy.machine.SolidProcessorTile;
import dev.mekenthalpy.machine.WorkbenchTile;
import dev.mekenthalpy.mixin.NativeFactoryTimingAccessor;
import dev.mekenthalpy.mixin.NativeProgressTimingAccessor;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import dev.mekenthalpy.miner.MinerBridge;
import dev.mekenthalpy.upgrade.NativeFactoryWork;
import java.util.List;
import java.util.Set;
import java.util.function.IntUnaryOperator;
import mekanism.api.energy.IEnergyContainer;
import mekanism.common.Mekanism;
import mekanism.common.attachments.containers.energy.AttachedEnergy;
import mekanism.common.registries.MekanismDataComponents;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.factory.TileEntityFactory;
import mekanism.common.tile.factory.TileEntityItemStackChemicalToItemStackFactory;
import mekanism.common.tile.factory.TileEntitySawingFactory;
import mekanism.common.block.attribute.Attribute;
import mekanism.common.block.attribute.AttributeFactoryType;
import mekanism.common.block.attribute.AttributeTier;
import mekanism.common.content.blocktype.FactoryType;
import mekanism.common.tier.FactoryTier;
import mekanism.common.tile.machine.TileEntityEnergizedSmelter;
import mekanism.common.tile.machine.TileEntityDigitalMiner;
import mekanism.common.tile.machine.TileEntityChemicalInjectionChamber;
import mekanism.common.tile.machine.TileEntityCombiner;
import mekanism.common.tile.machine.TileEntityFormulaicAssemblicator;
import mekanism.common.tile.machine.TileEntityMetallurgicInfuser;
import mekanism.common.tile.machine.TileEntityOsmiumCompressor;
import mekanism.common.tile.machine.TileEntityPrecisionSawmill;
import mekanism.common.tile.machine.TileEntityPurificationChamber;
import mekanism.common.tile.prefab.TileEntityAdvancedElectricMachine;
import mekanism.common.tile.prefab.TileEntityElectricMachine;
import mekanism.common.tile.prefab.TileEntityProgressMachine;
import org.jetbrains.annotations.Nullable;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class MekanismMachineSupport {
    private static final Set<String> NATIVE_FACTORY_FAMILIES = Set.of("smelting", "enriching", "crushing", "compressing", "combining",
            "purifying", "injecting", "infusing", "sawing");
    // Mekanism's other machines with a speed upgrade. Their ME versions are covered by MeSingleMachine.
    private static final Set<String> NATIVE_SINGLES = Set.of("pressurized_reaction_chamber", "chemical_crystallizer",
            "chemical_dissolution_chamber", "chemical_oxidizer", "nutritional_liquifier", "pigment_extractor", "painting_machine",
            "chemical_infuser", "chemical_washer", "rotary_condensentrator", "electrolytic_separator", "isotopic_centrifuge", "pigment_mixer",
            "formulaic_assemblicator", "electric_pump", "fluidic_plenisher", "qio_importer", "qio_exporter");
    private static final TagKey<Block> ADDON_PROCESSING_MACHINES = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath("mekenthalpy", "addon_processing_machines"));
    private static final TagKey<Block> ADDON_PROCESSING_FACTORIES = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath("mekenthalpy", "addon_processing_factories"));
    private static final TagKey<Block> ADDON_ADVANCED_FACTORIES = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath("mekenthalpy", "addon_advanced_factories"));
    private static final TagKey<Block> ADDON_CHEMICAL_FACTORIES = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath("mekenthalpy", "addon_chemical_factories"));
    private static final TagKey<Block> MAGIC_FACTORIES = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath("mekenthalpy", "magic_factories"));
    private MekanismMachineSupport() {
    }

    public static boolean supports(BlockEntity tile) {
        return tile instanceof OrganicInfuserTile || tile instanceof FluidTransposerTile
                || tile instanceof InductionReclaimerTile || tile instanceof RockMelterTile
                || tile instanceof SolidProcessorTile
                || tile instanceof EnvironmentalGeneratorTile || tile instanceof HiveHopperTile
                || tile instanceof AquaticEntanglerTile
                || tile instanceof CollectorTile
                || tile instanceof PotionDiffuserTile || tile instanceof ExperienceCondenserTile
                || tile instanceof WorkbenchTile || tile instanceof dev.mekenthalpy.machine.AutomationTile
                || isNativeUpgradeHost(tile);
    }

    public static boolean isNativeUpgradeHost(BlockEntity tile) {
        return isNativeItemProcessor(tile) || tile instanceof TileEntityPrecisionSawmill
                || tile instanceof TileEntityDigitalMiner || isNativeSingle(tile)
                || isNativeFactory(tile) || tile instanceof ForeignFactoryTiming || isNativeChemicalMachine(tile) || NativeStorageHolding.supports(tile)
                || MeSingleMachine.supports(tile) || isAddonProcessingMachine(tile) || tile instanceof AddonAdvancedFactory || tile instanceof MagicMachineHost
                || tile instanceof NativeGenerator || tile instanceof MachineUpgrades.ReactorCoolantHost
                || MultiblockGeneratorSupport.isPart(tile);
    }

    public static boolean isNativeItemProcessor(BlockEntity tile) {
        return tile instanceof TileEntityEnergizedSmelter || NativeItemFactory.isSingle(tile.getBlockState())
                || (tile instanceof TileEntityElectricMachine || tile instanceof TileEntityCombiner)
                && switch (meVariant(tile.getBlockState())) {
                    case "energized_smelter", "crusher", "enrichment_chamber", "combiner" -> true;
                    default -> false;
                };
    }

    public static boolean isNativeSingle(BlockEntity tile) {
        var id = BuiltInRegistries.BLOCK.getKey(tile.getBlockState().getBlock());
        return id.getNamespace().equals(Mekanism.MODID) && NATIVE_SINGLES.contains(id.getPath());
    }

    /** Machines whose tanks grow with the component. */
    public static boolean hasProcessTanks(BlockEntity tile) {
        return MeSingleMachine.supports(tile) || isNativeSingle(tile);
    }

    public static boolean isAddonProcessingMachine(BlockEntity tile) {
        return tile instanceof CustomMachineHost
                || tile instanceof TileEntityProgressMachine<?> && matchesRuleTag(tile.getBlockState(), ADDON_PROCESSING_MACHINES);
    }

    public static boolean isNativeEnergyCube(BlockEntity tile) {
        return tile instanceof TileEntityMekanism && NativeStorageHolding.supportsEnergyCube(tile.getBlockState().getBlock().asItem());
    }

    public static boolean isNativeChemicalMachine(BlockEntity tile) {
        if ((tile instanceof TileEntityAdvancedElectricMachine || tile instanceof TileEntityMetallurgicInfuser)
                && switch (meVariant(tile.getBlockState())) {
                    case "osmium_compressor", "purification_chamber", "chemical_injection_chamber", "metallurgic_infuser" -> true;
                    default -> false;
                }) return true;
        return (tile instanceof TileEntityOsmiumCompressor || tile instanceof TileEntityPurificationChamber
                || tile instanceof TileEntityChemicalInjectionChamber || tile instanceof TileEntityMetallurgicInfuser)
                && ((TileEntityMekanism) tile).getBlockHolder().unwrapKey()
                        .filter(key -> key.location().getNamespace().equals(Mekanism.MODID)).isPresent();
    }

    public static boolean supportsChemicalCapacity(BlockEntity tile) {
        return NativeStorageHolding.kind(tile) == NativeStorageHolding.Kind.CHEMICAL || isNativeChemicalMachine(tile)
                || tile instanceof TileEntityItemStackChemicalToItemStackFactory && isNativeFactory(tile)
                || (tile instanceof ForeignFactoryTiming || tile instanceof NativeGenerator || tile instanceof MachineUpgrades.ReactorCoolantHost
                        || isAddonProcessingMachine(tile) || hasProcessTanks(tile))
                && tile instanceof TileEntityMekanism machine
                && machine.getChemicalTanks(null).stream().anyMatch(AugmentableChemicalTank.class::isInstance);
    }

    public static boolean isNativeSawing(BlockEntity tile) {
        return tile instanceof TileEntityPrecisionSawmill || tile instanceof TileEntitySawingFactory && isNativeFactory(tile)
              || tile instanceof ForeignFactoryTiming && isExternalSawingId(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(tile.getBlockState().getBlock()));
    }

    public static boolean isExternalSawingId(net.minecraft.resources.ResourceLocation id) {
        return id.getNamespace().equals("evolvedmekanism") && id.getPath().matches("(dense|overclocked|quantum|multiversal|creative)_sawing_factory")
              || id.getNamespace().equals("mekanism_extras") && id.getPath().matches("(absolute|supreme|cosmic|infinite)_sawing_factory")
              || id.getNamespace().equals("mekenergistics") && (id.getPath().equals("me_precision_sawmill")
                  || id.getPath().matches("me_(basic|advanced|elite|ultimate|dense|overclocked|quantum|multiversal|creative|absolute|supreme|cosmic|infinite|absolute_overclocked|supreme_quantum|cosmic_dense|infinite_multiversal)_sawing_factory"));
    }

    public static boolean isNativeSmelting(BlockEntity tile) {
        if (tile instanceof TileEntityEnergizedSmelter || meVariant(tile.getBlockState()).equals("energized_smelter")) {
            return true;
        }
        var factory = Attribute.get(tile.getBlockState(), AttributeFactoryType.class);
        return isNativeFactory(tile) && factory != null && factory.getFactoryType() == FactoryType.SMELTING;
    }

    public static boolean isNativeFactory(BlockEntity tile) {
        return tile instanceof TileEntityFactory<?> factory && factory.getBlockHolder().unwrapKey()
                .filter(key -> key.location().getNamespace().equals(Mekanism.MODID)
                        || key.location().getNamespace().equals("evolvedmekanism") || tile instanceof MagicMachineHost
                        || key.location().getNamespace().equals("mekenergistics")
                        && isMeFactory(tile.getBlockState())).isPresent();
    }

    // ME machines have their own registry ids, even for the original nine Mekanism families.
    private static String meVariant(BlockState state) {
        var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return id.getNamespace().equals("mekenergistics") && id.getPath().startsWith("me_") ? id.getPath().substring(3) : "";
    }

    private static boolean isMeFactory(BlockState state) {
        String variant = meVariant(state);
        return !variant.isEmpty() && (NATIVE_FACTORY_FAMILIES.contains(factoryFamily(variant))
                || matchesRuleTag(state, ADDON_PROCESSING_FACTORIES) || matchesRuleTag(state, ADDON_ADVANCED_FACTORIES));
    }

    /** Only inherit the four processing capability tags, never storage, generator or pack-specific tags. */
    public static boolean matchesRuleTag(BlockState state, TagKey<Block> tag) {
        if (state.is(tag)) return true;
        if (tag != ADDON_PROCESSING_MACHINES && tag != ADDON_PROCESSING_FACTORIES
                && tag != ADDON_ADVANCED_FACTORIES && tag != ADDON_CHEMICAL_FACTORIES) return false;
        String variant = meVariant(state);
        if (variant.isEmpty()) return false;
        for (String mod : java.util.List.of("mekmm", "evolvedmekanism", "mekanism_extras")) {
            var base = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath(mod, variant));
            if (base.isPresent() && base.get().defaultBlockState().is(tag)) return true;
        }
        return false;
    }

    public static ResourceLocation factoryRuleParent(BlockEntity tile) {
        String variant = meVariant(tile.getBlockState());
        if (!variant.isEmpty()) {
            if (isNativeItemProcessor(tile) || isNativeChemicalMachine(tile) || tile instanceof TileEntityPrecisionSawmill) {
                return Mekanism.rl(variant);
            }
            String family = factoryFamily(variant);
            if ((tile instanceof TileEntityFactory<?> || tile instanceof ForeignFactoryTiming) && NATIVE_FACTORY_FAMILIES.contains(family)) {
                // Higher tiers inherit the same fallback as the corresponding non-ME addon factory.
                return BuiltInRegistries.BLOCK.containsKey(Mekanism.rl(variant)) ? Mekanism.rl(variant) : Mekanism.rl("ultimate_" + family + "_factory");
            }
        }
        var higher = HigherFactories.extension(tile.getBlockState().getBlock());
        if (higher != null) return higher.parent();
        var block = BuiltInRegistries.BLOCK.getKey(tile.getBlockState().getBlock());
        if (!(tile instanceof ForeignFactoryTiming) && !(isNativeFactory(tile) && block.getNamespace().equals("evolvedmekanism"))) {
            return null;
        }
        String family = factoryFamily(block.getPath());
        return NATIVE_FACTORY_FAMILIES.contains(family) ? Mekanism.rl("ultimate_" + family + "_factory") : null;
    }

    public static boolean supportsAddonTierDestination(BlockState state) {
        var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return GeneratorUpgradeData.isTieredFamily(state) && !GeneratorUpgradeData.isCreative(state) || NativeStorageHolding.supports(state.getBlock().asItem())
                || isMeFactory(state) || state.is(ADDON_PROCESSING_FACTORIES) || state.is(ADDON_ADVANCED_FACTORIES) || state.is(MAGIC_FACTORIES)
                || NATIVE_FACTORY_FAMILIES.contains(factoryFamily(id.getPath()))
                && (id.getNamespace().equals(Mekanism.MODID) || id.getNamespace().equals("evolvedmekanism")
                        || id.getNamespace().equals("mekanism_extras"));
    }

    private static String factoryFamily(String path) {
        int start = path.indexOf('_') + 1;
        int end = path.length() - "_factory".length();
        return path.endsWith("_factory") && start < end ? path.substring(start, end) : "";
    }

    public static boolean isFactory(BlockEntity tile) {
        if (isNativeFactory(tile) || tile instanceof ForeignFactoryTiming || tile instanceof AddonAdvancedFactory) {
            return true;
        }
        var tier = Attribute.get(tile.getBlockState(), AttributeTier.class);
        return supports(tile) && (tier != null && tier.tier() instanceof FactoryTier || HigherFactories.extension(tile.getBlockState().getBlock()) != null);
    }

    public static boolean needsCarrying(TileEntityMekanism tile) {
        var processing = NativeProcessingExperience.find(tile);
        var energy = firstEnergy(tile);
        return MachineUpgrades.hasInstalledParts(tile) || MachineUpgrades.carriesProcessingProfile(tile)
                || tile instanceof MinerBridge bridge && bridge.mekenthalpy$miner().hasSettings()
                || processing != null && processing.hasBalance()
                || NativeStorageHolding.supports(tile) && !NativeStorageHolding.enchantments(tile).isEmpty()
                || energy instanceof AugmentableEnergyBuffer buffer && energy.getEnergy() > buffer.nativeCapacity();
    }

    /** Restore expanded contents after an addon's native upgrade copied the vanilla-size buffers. */
    public static void carryAddonParts(BlockEntity previous, TileEntityMekanism destination) {
        if (!(previous instanceof TileEntityMekanism source) || source == destination || !isNativeUpgradeHost(source)
                || !isNativeUpgradeHost(destination) || !needsCarrying(source)) {
            return;
        }

        MachineUpgrades.moveInstalledParts(source, destination);
        if (NativeStorageHolding.supports(source) && NativeStorageHolding.supports(destination)) {
            var enchantments = NativeStorageHolding.enchantments(source);
            if (!enchantments.isEmpty()) {
                NativeStorageHolding.applyEnchantments(destination, enchantments);
            }
        }
        var sourceEnergy = firstEnergy(source);
        if (sourceEnergy != null && firstEnergy(destination) instanceof AugmentableEnergyBuffer buffer) {
            buffer.restoreEnergy(sourceEnergy.getEnergy());
        }
        var sourceTanks = source.getChemicalTanks(null);
        var targetTanks = destination.getChemicalTanks(null);
        if (sourceTanks.size() == 1 && targetTanks.size() == 1
                && sourceTanks.getFirst() instanceof AugmentableChemicalTank oldTank
                && targetTanks.getFirst() instanceof AugmentableChemicalTank newTank) {
            newTank.setStackUnchecked(oldTank.getStack().copy());
        }
    }

    public static int nativeProcessingBaseTicks(TileEntityMekanism tile) {
        if (tile instanceof NativeProgressTimingAccessor timing) {
            return timing.mekenthalpy$baseTicksRequired();
        }
        if (tile instanceof ForeignFactoryTiming timing) {
            return timing.mekenthalpy$baseTicks();
        }
        return tile instanceof TileEntityFactory<?> ? NativeFactoryTimingAccessor.mekenthalpy$baseTicksRequired() : 0;
    }

    public static boolean supportsProcessingBoost(BlockEntity tile) {
        // Delayed machines read their live speed, there is no recipe that could have paid for a faster one.
        if (tile instanceof MagicMachineHost || tile instanceof DelayedMachine) {
            return false;
        }
        return tile instanceof OrganicInfuserTile || tile instanceof FluidTransposerTile
                || tile instanceof InductionReclaimerTile || tile instanceof RockMelterTile
                || tile instanceof SolidProcessorTile || isNativeFactory(tile) || tile instanceof ForeignFactoryTiming
                || MeSingleMachine.supports(tile) || MeSingleMachine.continuous(tile) || tile instanceof TileEntityProgressMachine<?> && supports(tile);
    }

    public static int lanes(BlockEntity tile) {
        return switch (tile) {
            case OrganicInfuserTile host -> host.lineCount();
            case FluidTransposerTile host -> host.lineCount();
            case InductionReclaimerTile host -> host.lineCount();
            case RockMelterTile host -> host.lineCount();
            case SolidProcessorTile host -> host.lineCount();
            case ForeignFactoryTiming host -> host.mekenthalpy$inputs().size();
            case TileEntityFactory<?> host -> host.tier.processes;
            default -> 1;
        };
    }

    /** Every supported machine that used to take Mekanism's speed upgrade takes speed amplifiers instead. */
    public static boolean supportsSpeed(BlockEntity tile) {
        if (tile instanceof MagicMachineHost || tile instanceof AddonAdvancedFactory || !supports(tile)) return false;
        var upgrades = Attribute.get(tile.getBlockState(), AttributeUpgradeSupport.class);
        return upgrades != null && ((UpgradeSupportAccessor) (Object) upgrades).mekenthalpy$declaredUpgrades().contains(Upgrade.SPEED);
    }

    public static boolean hasPaidProcessing(BlockEntity tile, int lane) {
        return switch (tile) {
            case OrganicInfuserTile host -> host.progressTicks(lane) > 0;
            case FluidTransposerTile host -> host.progressTicks(lane) > 0;
            case InductionReclaimerTile host -> host.progressTicks(lane) > 0;
            case RockMelterTile host -> host.progressTicks(lane) > 0;
            case SolidProcessorTile host -> host.progressTicks(lane) > 0;
            case TileEntityFactory<?> host -> host.getProgress(lane) > 0;
            default -> hasPaidProcessing(tile);
        };
    }

    public static boolean hasPaidProcessing(BlockEntity tile) {
        return switch (tile) {
            case OrganicInfuserTile host -> anyPaid(host.lineCount(), host::progressTicks);
            case FluidTransposerTile host -> anyPaid(host.lineCount(), host::progressTicks);
            case InductionReclaimerTile host -> anyPaid(host.lineCount(), host::progressTicks);
            case RockMelterTile host -> anyPaid(host.lineCount(), host::progressTicks);
            case SolidProcessorTile host -> anyPaid(host.lineCount(), host::progressTicks);
            case ForeignFactoryTiming host -> host.mekenthalpy$hasPaidLine();
            case TileEntityFormulaicAssemblicator host -> host.getOperatingTicks() > 0;
            case TileEntityProgressMachine<?> host -> host.getOperatingTicks() > 0;
            case TileEntityFactory<?> host -> anyPaid(host.tier.processes, host::getProgress);
            default -> false;
        };
    }

    /** Keeps the finished share of a lane's item when the speed changes. */
    public static void changePace(BlockEntity tile, int lane, MachineUpgrades.PaceChange change) {
        switch (tile) {
            case EnthalpyConfigurableTile host -> host.changePace(lane, change);
            case ForeignFactoryTiming host -> {
                // Its lanes share one duration, so the first one stands for all of them.
                for (int line = 0; lane == 0 && line < host.mekenthalpy$progress().length; line++) {
                    LaneStats.of((TileEntityMekanism) tile).changeProgress(host.mekenthalpy$progress(), line, change);
                }
            }
            case NativeFactoryTimingAccessor host -> LaneStats.of((TileEntityMekanism) tile).changeProgress(host.mekenthalpy$laneProgress(), lane, change);
            case TileEntityProgressMachine<?> host -> {
                int[] progress = {host.getOperatingTicks()};
                LaneStats.of(host).changeProgress(progress, 0, change);
                ((NativeProgressTimingAccessor) host).mekenthalpy$restoreProgress(progress[0]);
            }
            default -> { }
        }
    }

    private static boolean anyPaid(int lines, IntUnaryOperator progress) {
        for (int line = 0; line < lines; line++) {
            if (progress.applyAsInt(line) > 0) {
                return true;
            }
        }
        return false;
    }

    public static IEnergyContainer energy(TileEntityMekanism tile) {
        return tile.getEnergyContainers(null).getFirst();
    }

    @Nullable
    public static IEnergyContainer firstEnergy(TileEntityMekanism tile) {
        var containers = tile.getEnergyContainers(null);
        return containers.isEmpty() ? null : containers.getFirst();
    }

    public static void saveToDrop(TileEntityMekanism tile, ItemStack drop) {
        if (MultiblockGeneratorSupport.isPart(tile)) return;
        if (tile instanceof MinerBridge bridge) bridge.mekenthalpy$miner().saveToItem(drop);
        var processing = NativeProcessingExperience.find(tile);
        if (processing != null) {
            processing.saveToDrop(drop);
        }
        if (NativeStorageHolding.supports(tile) && !NativeStorageHolding.enchantments(tile).isEmpty()) {
            drop.set(DataComponents.ENCHANTMENTS, NativeStorageHolding.enchantments(tile));
        }
        long reserve = 0;
        AttachedEnergy attached = drop.get(MekanismDataComponents.ATTACHED_ENERGY.get());
        if (!isNativeEnergyCube(tile) && firstEnergy(tile) instanceof AugmentableEnergyBuffer buffer
                && attached != null && attached.containers().size() == 1) {
            long nativeCapacity = buffer.nativeCapacity();
            long stored = attached.containers().getFirst();
            if (stored > nativeCapacity) {
                reserve = stored - nativeCapacity;
                drop.set(MekanismDataComponents.ATTACHED_ENERGY.get(), new AttachedEnergy(List.of(nativeCapacity)));
            }
        }
        MachineUpgrades.writeCarriedParts(tile, drop, reserve);
        NativeFactoryWork.save(tile, drop);
    }

    public static void restoreFromItem(TileEntityMekanism tile, DataComponentMap input) {
        if (tile.getLevel() instanceof ServerLevel && !MultiblockGeneratorSupport.isPart(tile) && supports(tile)) {
            if (tile instanceof MinerBridge bridge && input.get(DataComponents.CUSTOM_DATA) != null) {
                bridge.mekenthalpy$miner().restore(input.get(DataComponents.CUSTOM_DATA));
            }
            var processing = NativeProcessingExperience.find(tile);
            if (processing != null) {
                processing.restoreFromItem(input);
            }
            long reserve = MachineUpgrades.restoreCarriedParts(tile, input);
            if (tile instanceof MinerBridge bridge && !bridge.mekenthalpy$miner().hasSettings()) {
                bridge.mekenthalpy$miner().bindingInstalled();
            }
            NativeFactoryWork.restore(tile, input);
            AttachedEnergy attached = input.get(MekanismDataComponents.ATTACHED_ENERGY.get());
            if ((reserve > 0 || isNativeEnergyCube(tile) && attached != null)
                    && firstEnergy(tile) instanceof AugmentableEnergyBuffer buffer) {
                long stored = attached != null && attached.containers().size() == 1 ? attached.containers().getFirst() : 0;
                buffer.restoreEnergy(stored + Math.min(reserve, Long.MAX_VALUE - stored));
            }
        }
    }

}
