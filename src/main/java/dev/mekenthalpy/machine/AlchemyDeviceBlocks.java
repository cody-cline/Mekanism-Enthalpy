package dev.mekenthalpy.machine;

import dev.mekenthalpy.Enthalpy;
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

public final class AlchemyDeviceBlocks {
    private static final BlockDeferredRegister BLOCKS = new BlockDeferredRegister(Enthalpy.MOD_ID);
    private static final TileEntityTypeDeferredRegister TILES = new TileEntityTypeDeferredRegister(Enthalpy.MOD_ID);
    private static final ContainerTypeDeferredRegister MENUS = new ContainerTypeDeferredRegister(Enthalpy.MOD_ID);
    public static final ContainerTypeRegistryObject<MekanismTileContainer<PotionDiffuserTile>> DIFFUSER_MENU =
            MENUS.register("decoctive_diffuser", PotionDiffuserTile.class);
    public static final BlockRegistryObject<FluidMachineBlock<PotionDiffuserTile>, BlockItem> DIFFUSER =
            BLOCKS.register("decoctive_diffuser", AlchemyDeviceBlocks::diffuser);
    private static final TileEntityTypeRegistryObject<PotionDiffuserTile> DIFFUSER_TILE =
            TILES.mekBuilder(DIFFUSER, PotionDiffuserTile::new).clientTicker(TileEntityMekanism::tickClient)
                    .serverTicker(TileEntityMekanism::tickServer).withSimple(Capabilities.CONFIG_CARD).build();

    private AlchemyDeviceBlocks() {
    }

    private static FluidMachineBlock<PotionDiffuserTile> diffuser() {
        var type = new Machine<>(() -> DIFFUSER_TILE, () -> "description.mekenthalpy.decoctive_diffuser");
        type.add(AttributeSideConfig.create(TransmissionType.ITEM, TransmissionType.FLUID), new AttributeGui(() -> DIFFUSER_MENU, null));
        return new FluidMachineBlock<>(type);
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        TILES.register(bus);
        MENUS.register(bus);
        PotionDiffuserTile.register(bus);
    }
}
