package dev.mekenthalpy.item.innovation;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.item.EquipmentAugment;
import dev.mekenthalpy.item.EquipmentIntegral;
import java.util.List;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class InnovationItems {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Enthalpy.MOD_ID);
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Enthalpy.MOD_ID);

    static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> ENERGY = number("field_energy", Integer.MAX_VALUE);
    static final DeferredHolder<DataComponentType<?>, DataComponentType<EquipmentAugment>> ENERGY_COIL =
            COMPONENTS.registerComponentType("field_energy_coil", builder -> builder.persistent(EquipmentAugment.CODEC)
                    .networkSynchronized(ByteBufCodecs.fromCodecWithRegistries(EquipmentAugment.CODEC)));
    private static final Codec<List<EquipmentAugment.Socket>> ADDITIONAL_CODEC = EquipmentAugment.Socket.CODEC.listOf(0, 2)
            .validate(parts -> parts.stream().map(EquipmentAugment.Socket::index).distinct().count() == parts.size()
                    ? DataResult.success(parts) : DataResult.error(() -> "Duplicate field equipment augment slot"));
    static final DeferredHolder<DataComponentType<?>, DataComponentType<List<EquipmentAugment.Socket>>> ADDITIONAL_AUGMENTS =
            COMPONENTS.registerComponentType("field_additional_augments", builder -> builder.persistent(ADDITIONAL_CODEC)
                    .networkSynchronized(ByteBufCodecs.fromCodecWithRegistries(ADDITIONAL_CODEC)));
    static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> MODE = number("field_mode", 5);
    static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> FILTER_MODE = number("field_filter_mode", 2);
    static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> HARDENED = flag("field_hardened");
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<EquipmentIntegral>> INTEGRAL =
            COMPONENTS.registerComponentType("field_integral", builder -> builder.persistent(EquipmentIntegral.CODEC)
                    .networkSynchronized(ByteBufCodecs.fromCodecWithRegistries(EquipmentIntegral.CODEC)));
    static final DeferredHolder<DataComponentType<?>, DataComponentType<MagnetFilter>> FILTER =
            COMPONENTS.registerComponentType("field_filter",
                    builder -> builder.persistent(MagnetFilter.CODEC.codec())
                            .networkSynchronized(ByteBufCodecs.fromCodecWithRegistries(MagnetFilter.CODEC.codec())));

    public static final DeferredItem<Item> DRILL_HEAD = ITEMS.registerSimpleItem("drill_head");
    public static final DeferredItem<Item> SAW_BLADE = ITEMS.registerSimpleItem("saw_blade");
    public static final DeferredItem<InnovationMiningTool> DRILL = ITEMS.register("flux_drill",
            () -> new InnovationMiningTool(true));
    public static final DeferredItem<InnovationMiningTool> SAW = ITEMS.register("flux_saw",
            () -> new InnovationMiningTool(false));
    public static final DeferredItem<PortableMagnetItem> MAGNET = ITEMS.register("flux_magnet", PortableMagnetItem::new);

    private InnovationItems() {
    }

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
        COMPONENTS.register(bus);
        bus.addListener(InnovationItems::registerCapabilities);
    }

    private static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerItem(Capabilities.EnergyStorage.ITEM,
                (stack, context) -> ((FieldEquipmentItem) stack.getItem()).energy(stack),
                DRILL.get(), SAW.get(), MAGNET.get());
    }

    private static DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> number(String id, int max) {
        return COMPONENTS.registerComponentType(id,
                builder -> builder.persistent(Codec.intRange(0, max)).networkSynchronized(ByteBufCodecs.VAR_INT));
    }

    private static DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> flag(String id) {
        return COMPONENTS.registerComponentType(id,
                builder -> builder.persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL));
    }
}
