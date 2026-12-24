package dev.mekenthalpy.machine;

import com.mojang.serialization.Codec;
import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.menu.OrganicInfuserMenu;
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
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class OrganicInfuserBlocks {
    private static final BlockDeferredRegister BLOCKS = new BlockDeferredRegister(Enthalpy.MOD_ID);
    private static final TileEntityTypeDeferredRegister TILES = new TileEntityTypeDeferredRegister(Enthalpy.MOD_ID);
    private static final ContainerTypeDeferredRegister MENUS = new ContainerTypeDeferredRegister(Enthalpy.MOD_ID);
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Enthalpy.MOD_ID);
    static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> SEED_RECYCLING =
            COMPONENTS.registerComponentType("seed_recycling", builder -> builder.persistent(Codec.BOOL));
    public static final ContainerTypeRegistryObject<MekanismTileContainer<OrganicInfuserTile>> MENU =
            MENUS.register("organic_infuser", OrganicInfuserTile.class,
                    (id, inventory, tile) -> new OrganicInfuserMenu(OrganicInfuserBlocks.MENU, id, inventory, tile));
    public static final ContainerTypeRegistryObject<MekanismTileContainer<OrganicInfuserTile>> FACTORY_MENU =
            MENUS.register("organic_infusing_factory", OrganicInfuserTile.class,
                    (id, inventory, tile) -> new OrganicInfuserMenu(OrganicInfuserBlocks.FACTORY_MENU, id, inventory, tile));
    public static final BlockRegistryObject<InfuserBlock, BlockItem> BLOCK = Variant.MACHINE.block;

    private OrganicInfuserBlocks() {
    }

    private static InfuserBlock createBlock(Variant variant) {
        Machine<OrganicInfuserTile> machine = new Machine<>(() -> variant.tile, () -> "description.mekenthalpy.organic_infuser");
        machine.add(AttributeSideConfig.create(TransmissionType.ITEM, TransmissionType.FLUID, TransmissionType.ENERGY),
                new AttributeGui(() -> variant.tier == null ? MENU : FACTORY_MENU, null),
                new AttributeSound(MekanismSounds.NUTRITIONAL_LIQUIFIER),
                new AttributeEnergy(() -> 30L, () -> 32_000L * variant.lines()),
                AttributeUpgradeSupport.create(Upgrade.SPEED, Upgrade.ENERGY, Upgrade.MUFFLING));
        if (variant.tier != null) {
            machine.add(new AttributeTier<>(variant.tier));
        }
        if (variant != Variant.ULTIMATE) {
            machine.add(new AttributeUpgradeable(() -> Variant.values()[variant.ordinal() + 1].block));
        }
        return new InfuserBlock(machine, variant);
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        TILES.register(bus);
        MENUS.register(bus);
        COMPONENTS.register(bus);
    }

    public enum Variant {
        MACHINE("organic_infuser", null),
        BASIC("basic_organic_infusing_factory", FactoryTier.BASIC),
        ADVANCED("advanced_organic_infusing_factory", FactoryTier.ADVANCED),
        ELITE("elite_organic_infusing_factory", FactoryTier.ELITE),
        ULTIMATE("ultimate_organic_infusing_factory", FactoryTier.ULTIMATE);

        private final FactoryTier tier;
        private final BlockRegistryObject<InfuserBlock, BlockItem> block;
        private final TileEntityTypeRegistryObject<OrganicInfuserTile> tile;

        Variant(String id, FactoryTier tier) {
            this.tier = tier;
            block = BLOCKS.register(id, () -> createBlock(this));
            tile = TILES.mekBuilder(block, OrganicInfuserTile::new)
                    .clientTicker(TileEntityMekanism::tickClient)
                    .serverTicker(TileEntityMekanism::tickServer)
                    .withSimple(Capabilities.CONFIG_CARD)
                    .build();
            if (tier == FactoryTier.ULTIMATE) {
                HigherFactories.extend(block, OrganicInfuserTile::new, type -> new InfuserBlock(type, this));
            }
        }

        public InfuserBlock block() {
            return block.get();
        }

        public int lines() {
            return tier == null ? 1 : tier.processes;
        }
    }

    public static final class InfuserBlock extends FluidMachineBlock<OrganicInfuserTile> {
        private final Variant variant;

        private InfuserBlock(Machine<OrganicInfuserTile> machine, Variant variant) {
            super(machine);
            this.variant = variant;
        }

        public Variant variant() {
            return variant;
        }
    }
}
