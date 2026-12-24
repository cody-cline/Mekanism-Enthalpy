package dev.mekenthalpy.machine;

import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.menu.UtilityDeviceMenu;
import mekanism.common.block.attribute.AttributeGui;
import mekanism.common.block.attribute.AttributeSideConfig;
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
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.world.item.BlockItem;
import net.neoforged.bus.api.IEventBus;

public final class FlowRegulatorBlocks {
    private static final BlockDeferredRegister BLOCKS = new BlockDeferredRegister(Enthalpy.MOD_ID);
    private static final TileEntityTypeDeferredRegister TILES = new TileEntityTypeDeferredRegister(Enthalpy.MOD_ID);
    private static final ContainerTypeDeferredRegister MENUS = new ContainerTypeDeferredRegister(Enthalpy.MOD_ID);
    public static final ContainerTypeRegistryObject<MekanismTileContainer<FlowRegulatorTile>> MENU =
            MENUS.register("flow_regulator", FlowRegulatorTile.class, UtilityDeviceMenu::regulator);

    private FlowRegulatorBlocks() {
    }

    public static void register(IEventBus bus) {
        Variant.values();
        FlowRegulatorTile.registerSettings(bus);
        BLOCKS.register(bus);
        TILES.register(bus);
        MENUS.register(bus);
    }

    public enum Variant {
        ENERGY("energy_limiter", TransmissionType.ENERGY, 1_000, 64_000, 0),
        FLUID("fluid_valve", TransmissionType.FLUID, 50, 16_000, 15);

        final int defaultRate;
        final int maxRate;
        final int samples;
        private final String id;
        private final TransmissionType transmission;
        private final BlockRegistryObject<RegulatorBlock, BlockItem> block;
        private final TileEntityTypeRegistryObject<FlowRegulatorTile> tile;

        Variant(String id, TransmissionType transmission, int defaultRate, int maxRate, int samples) {
            this.id = id;
            this.transmission = transmission;
            this.defaultRate = defaultRate;
            this.maxRate = maxRate;
            this.samples = samples;
            block = BLOCKS.register(id, this::createBlock);
            tile = TILES.mekBuilder(block, FlowRegulatorTile::new)
                    .clientTicker(TileEntityMekanism::tickClient)
                    .serverTicker(TileEntityMekanism::tickServer)
                    .withSimple(Capabilities.CONFIG_CARD)
                    .build();
        }

        private RegulatorBlock createBlock() {
            var type = new Machine<>(() -> tile, () -> "description.mekenthalpy." + id);
            type.add(AttributeSideConfig.create(transmission), new AttributeGui(() -> MENU, null));
            return new RegulatorBlock(type, this);
        }

        public RegulatorBlock block() {
            return block.get();
        }

        public TransmissionType transmission() {
            return transmission;
        }
    }

    public static final class RegulatorBlock extends FluidMachineBlock<FlowRegulatorTile> {
        private final Variant variant;

        private RegulatorBlock(Machine<FlowRegulatorTile> type, Variant variant) {
            super(type);
            this.variant = variant;
        }

        Variant variant() {
            return variant;
        }
    }
}
