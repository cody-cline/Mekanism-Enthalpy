package dev.mekenthalpy.material;

import dev.mekenthalpy.Enthalpy;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class OrganicResources {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Enthalpy.MOD_ID);

    public static final DeferredItem<BoneMealItem> PHYTOGRO = ITEMS.register("phytogro",
            () -> new BoneMealItem(new Item.Properties()));

    private OrganicResources() {
    }

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
    }
}
