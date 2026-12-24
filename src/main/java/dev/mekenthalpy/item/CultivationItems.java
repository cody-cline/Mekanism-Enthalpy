package dev.mekenthalpy.item;

import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.crop.CultivationBlocks;
import dev.mekenthalpy.crop.CultivationBlocks.Mushroom;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemNameBlockItem;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class CultivationItems {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Enthalpy.MOD_ID);
    private static final Map<Mushroom, DeferredItem<ItemNameBlockItem>> SPORES = new EnumMap<>(Mushroom.class);


    static {
        for (Mushroom mushroom : Mushroom.values()) {
            SPORES.put(mushroom, ITEMS.register(mushroom.id + "_spores",
                    () -> new ItemNameBlockItem(CultivationBlocks.mushroom(mushroom), new Item.Properties())));
        }
    }

    private CultivationItems() {
    }

    public static DeferredItem<ItemNameBlockItem> spores(Mushroom mushroom) {
        return SPORES.get(mushroom);
    }

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
    }
}
