package dev.mekenthalpy.machine;

import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.recipe.SolidProcessingRecipe.Kind;
import mekanism.api.Upgrade;
import mekanism.common.block.attribute.AttributeEnergy;
import mekanism.common.block.attribute.AttributeGui;
import mekanism.common.block.attribute.AttributeSideConfig;
import mekanism.common.block.attribute.AttributeSound;
import mekanism.common.block.attribute.AttributeTier;
import mekanism.common.block.attribute.AttributeUpgradeSupport;
import mekanism.common.block.attribute.AttributeUpgradeable;
import mekanism.common.capabilities.Capabilities;
import mekanism.common.content.blocktype.Machine;
import mekanism.common.inventory.container.tile.MekanismTileContainer;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registration.impl.BlockDeferredRegister;
import mekanism.common.registration.impl.BlockRegistryObject;
import mekanism.common.registration.impl.ContainerTypeDeferredRegister;
import mekanism.common.registration.impl.ContainerTypeRegistryObject;
import mekanism.common.registration.impl.TileEntityTypeDeferredRegister;
import mekanism.common.registration.impl.TileEntityTypeRegistryObject;
import mekanism.common.registries.MekanismSounds;
import mekanism.common.tier.FactoryTier;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.neoforged.bus.api.IEventBus;

public final class SolidProcessorBlocks {
    public static final int BREWER_INVENTORY_OFFSET = 20;
    private static final BlockDeferredRegister BLOCKS = new BlockDeferredRegister(Enthalpy.MOD_ID);
    private static final TileEntityTypeDeferredRegister TILES = new TileEntityTypeDeferredRegister(Enthalpy.MOD_ID);
    private static final ContainerTypeDeferredRegister MENUS = new ContainerTypeDeferredRegister(Enthalpy.MOD_ID);
    public static final ContainerTypeRegistryObject<MekanismTileContainer<SolidProcessorTile>> MENU =
            MENUS.register("solid_processor", SolidProcessorTile.class, SolidProcessorBlocks::createSingleMenu);
    public static final ContainerTypeRegistryObject<MekanismTileContainer<SolidProcessorTile>> FACTORY_MENU =
            MENUS.register("solid_processing_factory", SolidProcessorTile.class, SolidProcessorBlocks::createFactoryMenu);

    private SolidProcessorBlocks() {
    }

    private static MekanismTileContainer<SolidProcessorTile> createSingleMenu(int id, Inventory inventory, SolidProcessorTile tile) {
        return new MekanismTileContainer<>(MENU, id, inventory, tile) {
            @Override
            protected int getInventoryYOffset() {
                return super.getInventoryYOffset() + (tile.variant().kind() == Kind.BREWING ? BREWER_INVENTORY_OFFSET : 0);
            }
        };
    }

    private static MekanismTileContainer<SolidProcessorTile> createFactoryMenu(int id, Inventory inventory, SolidProcessorTile tile) {
        return tile.variant().layout().createMenu(FACTORY_MENU, id, inventory, tile, tile.lineCount());
    }

    private static ProcessorBlock createBlock(Variant variant) {
        boolean centrifuge = variant.kind.hasSecondary();
        String description = "description.mekenthalpy." + switch (variant.kind) {
            case CENTRIFUGING -> "centrifuge";
            case PRESSING -> "mechanical_press";
            case CRYSTALLIZING -> "brine_crystallizer";
            case BREWING -> "potion_brewer";
        };
        var sound = centrifuge ? MekanismSounds.ROTARY_CONDENSENTRATOR : MekanismSounds.ENERGIZED_SMELTER;
        long baseUsage = switch (variant.kind) {
            case CENTRIFUGING, CRYSTALLIZING -> 60L;
            case PRESSING -> 40L;
            case BREWING -> 30L;
        };
        Machine<SolidProcessorTile> type = new Machine<>(() -> variant.tile, () -> description);
        type.add(variant.kind.hasTank() || variant.kind == Kind.BREWING
                        ? AttributeSideConfig.create(TransmissionType.ITEM, TransmissionType.FLUID, TransmissionType.ENERGY)
                        : AttributeSideConfig.create(TransmissionType.ITEM, TransmissionType.ENERGY),
                new AttributeGui(() -> variant.tier == null ? MENU : FACTORY_MENU, null),
                new AttributeSound(sound),
                new AttributeEnergy(() -> baseUsage, () -> 32_000L * variant.lines()),
                AttributeUpgradeSupport.create(Upgrade.SPEED, Upgrade.ENERGY, Upgrade.MUFFLING));
        if (variant.tier != null) {
            type.add(new AttributeTier<>(variant.tier));
        }
        if (variant.tier != FactoryTier.ULTIMATE) {
            type.add(new AttributeUpgradeable(() -> Variant.values()[variant.ordinal() + 1].block));
        }
        return new ProcessorBlock(type, variant);
    }

    public static void register(IEventBus bus) {
        Variant.values();
        BLOCKS.register(bus);
        TILES.register(bus);
        MENUS.register(bus);
    }

    public enum Variant {
        CENTRIFUGE("centrifuge", Kind.CENTRIFUGING, null),
        BASIC_CENTRIFUGING("basic_centrifuging_factory", Kind.CENTRIFUGING, FactoryTier.BASIC),
        ADVANCED_CENTRIFUGING("advanced_centrifuging_factory", Kind.CENTRIFUGING, FactoryTier.ADVANCED),
        ELITE_CENTRIFUGING("elite_centrifuging_factory", Kind.CENTRIFUGING, FactoryTier.ELITE),
        ULTIMATE_CENTRIFUGING("ultimate_centrifuging_factory", Kind.CENTRIFUGING, FactoryTier.ULTIMATE),
        PRESS("mechanical_press", Kind.PRESSING, null),
        BASIC_PRESSING("basic_pressing_factory", Kind.PRESSING, FactoryTier.BASIC),
        ADVANCED_PRESSING("advanced_pressing_factory", Kind.PRESSING, FactoryTier.ADVANCED),
        ELITE_PRESSING("elite_pressing_factory", Kind.PRESSING, FactoryTier.ELITE),
        ULTIMATE_PRESSING("ultimate_pressing_factory", Kind.PRESSING, FactoryTier.ULTIMATE),
        CRYSTALLIZER("brine_crystallizer", Kind.CRYSTALLIZING, null),
        BASIC_CRYSTALLIZING("basic_crystallizing_factory", Kind.CRYSTALLIZING, FactoryTier.BASIC),
        ADVANCED_CRYSTALLIZING("advanced_crystallizing_factory", Kind.CRYSTALLIZING, FactoryTier.ADVANCED),
        ELITE_CRYSTALLIZING("elite_crystallizing_factory", Kind.CRYSTALLIZING, FactoryTier.ELITE),
        ULTIMATE_CRYSTALLIZING("ultimate_crystallizing_factory", Kind.CRYSTALLIZING, FactoryTier.ULTIMATE),
        BREWER("potion_brewer", Kind.BREWING, null),
        BASIC_BREWING("basic_brewing_factory", Kind.BREWING, FactoryTier.BASIC),
        ADVANCED_BREWING("advanced_brewing_factory", Kind.BREWING, FactoryTier.ADVANCED),
        ELITE_BREWING("elite_brewing_factory", Kind.BREWING, FactoryTier.ELITE),
        ULTIMATE_BREWING("ultimate_brewing_factory", Kind.BREWING, FactoryTier.ULTIMATE);

        private final Kind kind;
        private final FactoryTier tier;
        private final BlockRegistryObject<ProcessorBlock, BlockItem> block;
        private final TileEntityTypeRegistryObject<SolidProcessorTile> tile;

        Variant(String id, Kind kind, FactoryTier tier) {
            this.kind = kind;
            this.tier = tier;
            block = BLOCKS.register(id, () -> createBlock(this));
            tile = TILES.mekBuilder(block, SolidProcessorTile::new)
                    .clientTicker(TileEntityMekanism::tickClient)
                    .serverTicker(TileEntityMekanism::tickServer)
                    .withSimple(Capabilities.CONFIG_CARD)
                    .build();
            if (tier == FactoryTier.ULTIMATE) {
                HigherFactories.extend(block, SolidProcessorTile::new, type -> new ProcessorBlock(type, this));
            }
        }

        public ProcessorBlock block() {
            return block.get();
        }

        public Kind kind() {
            return kind;
        }

        public int lines() {
            return tier == null ? 1 : tier.processes;
        }

        public FactoryGridLayout layout() {
            return switch (kind) {
                case BREWING -> FactoryGridLayout.BREWING;
                case PRESSING -> FactoryGridLayout.PRESSING;
                case CENTRIFUGING -> FactoryGridLayout.SAWING;
                default -> FactoryGridLayout.COMPACT_PROCESSING;
            };
        }
    }

    public static final class ProcessorBlock extends FluidMachineBlock<SolidProcessorTile> {
        private final Variant variant;

        private ProcessorBlock(Machine<SolidProcessorTile> type, Variant variant) {
            super(type);
            this.variant = variant;
        }

        public Variant variant() {
            return variant;
        }
    }
}
