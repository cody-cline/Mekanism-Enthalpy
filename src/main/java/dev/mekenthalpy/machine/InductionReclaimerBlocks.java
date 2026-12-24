package dev.mekenthalpy.machine;

import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.menu.InductionReclaimerMenu;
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
import net.minecraft.world.item.BlockItem;
import net.neoforged.bus.api.IEventBus;

public final class InductionReclaimerBlocks {
    private static final BlockDeferredRegister BLOCKS = new BlockDeferredRegister(Enthalpy.MOD_ID);
    private static final TileEntityTypeDeferredRegister TILES = new TileEntityTypeDeferredRegister(Enthalpy.MOD_ID);
    private static final ContainerTypeDeferredRegister MENUS = new ContainerTypeDeferredRegister(Enthalpy.MOD_ID);
    public static final ContainerTypeRegistryObject<InductionReclaimerMenu> MENU =
            MENUS.register("induction_reclaimer", InductionReclaimerTile.class, InductionReclaimerMenu::new);
    public static final ContainerTypeRegistryObject<InductionReclaimerMenu> FACTORY_MENU =
            MENUS.register("metal_reclaiming_factory", InductionReclaimerTile.class, InductionReclaimerMenu::new);
    public static final BlockRegistryObject<ReclaimerBlock, BlockItem> BLOCK = Variant.MACHINE.block;

    private InductionReclaimerBlocks() {
    }

    private static ReclaimerBlock createBlock(Variant variant) {
        boolean dryMilling = variant.dryMilling();
        Machine<InductionReclaimerTile> machine = new Machine<>(() -> variant.tile,
                () -> dryMilling ? "description.mekenthalpy.pulverizer" : "description.mekenthalpy.induction_reclaimer");
        machine.add(AttributeSideConfig.create(TransmissionType.ITEM, TransmissionType.ENERGY),
                new AttributeGui(() -> variant.tier == null ? MENU : FACTORY_MENU, null),
                new AttributeSound(dryMilling ? MekanismSounds.CRUSHER : MekanismSounds.ENERGIZED_SMELTER),
                new AttributeEnergy(() -> 60L, () -> 48_000L * variant.lines()),
                AttributeUpgradeSupport.create(Upgrade.SPEED, Upgrade.ENERGY, Upgrade.MUFFLING));
        if (variant.tier != null) {
            machine.add(new AttributeTier<>(variant.tier));
        }
        if (variant.tier != FactoryTier.ULTIMATE) {
            machine.add(new AttributeUpgradeable(() -> Variant.values()[variant.ordinal() + 1].block));
        }
        return new ReclaimerBlock(machine, variant);
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        TILES.register(bus);
        MENUS.register(bus);
    }

    public enum Variant {
        MACHINE("induction_reclaimer", null),
        BASIC("basic_metal_reclaiming_factory", FactoryTier.BASIC),
        ADVANCED("advanced_metal_reclaiming_factory", FactoryTier.ADVANCED),
        ELITE("elite_metal_reclaiming_factory", FactoryTier.ELITE),
        ULTIMATE("ultimate_metal_reclaiming_factory", FactoryTier.ULTIMATE),
        PULVERIZER("pulverizer", null, true),
        BASIC_PULVERIZING("basic_pulverizing_factory", FactoryTier.BASIC, true),
        ADVANCED_PULVERIZING("advanced_pulverizing_factory", FactoryTier.ADVANCED, true),
        ELITE_PULVERIZING("elite_pulverizing_factory", FactoryTier.ELITE, true),
        ULTIMATE_PULVERIZING("ultimate_pulverizing_factory", FactoryTier.ULTIMATE, true);

        private final FactoryTier tier;
        private final boolean dryMilling;
        private final BlockRegistryObject<ReclaimerBlock, BlockItem> block;
        private final TileEntityTypeRegistryObject<InductionReclaimerTile> tile;

        Variant(String id, FactoryTier tier) {
            this(id, tier, false);
        }

        Variant(String id, FactoryTier tier, boolean dryMilling) {
            this.tier = tier;
            this.dryMilling = dryMilling;
            block = BLOCKS.register(id, () -> createBlock(this));
            tile = TILES.mekBuilder(block, InductionReclaimerTile::new)
                    .clientTicker(TileEntityMekanism::tickClient).serverTicker(TileEntityMekanism::tickServer)
                    .withSimple(Capabilities.CONFIG_CARD).build();
            if (tier == FactoryTier.ULTIMATE) {
                HigherFactories.extend(block, InductionReclaimerTile::new, type -> new ReclaimerBlock(type, this));
            }
        }

        public ReclaimerBlock block() {
            return block.get();
        }

        public int lines() {
            return tier == null ? 1 : tier.processes;
        }

        public boolean dryMilling() {
            return dryMilling;
        }
    }

    public static final class ReclaimerBlock extends FluidMachineBlock<InductionReclaimerTile> {
        private final Variant variant;

        private ReclaimerBlock(Machine<InductionReclaimerTile> machine, Variant variant) {
            super(machine);
            this.variant = variant;
        }

        public Variant variant() {
            return variant;
        }
    }
}
