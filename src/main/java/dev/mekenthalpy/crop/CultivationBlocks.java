package dev.mekenthalpy.crop;

import dev.mekenthalpy.Enthalpy;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class CultivationBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Enthalpy.MOD_ID);

    public enum Mushroom {
        GLOWSTONE("glowstone", 12), GUNPOWDER("gunpowder", 0), REDSTONE("redstone", 7), SLIME("slime", 0);

        public final String id;
        final int light;

        Mushroom(String id, int light) {
            this.id = id + "_mushroom";
            this.light = light;
        }
    }

    private static final Map<Mushroom, DeferredBlock<ResourceMushroom>> MUSHROOMS = new LinkedHashMap<>();


    static {
        for (Mushroom mushroom : Mushroom.values()) {
            MUSHROOMS.put(mushroom, BLOCKS.register(mushroom.id + "_crop", () -> new ResourceMushroom(
                    cropProperties().sound(SoundType.NETHER_WART).lightLevel(state ->
                            state.getValue(ResourceMushroom.AGE) == 4 ? mushroom.light : 0),
                    id(mushroom.id + "_spores"))));
        }
    }

    private CultivationBlocks() {
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
    }

    public static Block mushroom(Mushroom mushroom) {
        return MUSHROOMS.get(mushroom).get();
    }

    private static BlockBehaviour.Properties cropProperties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.PLANT).noCollission().noOcclusion()
                .randomTicks().instabreak().sound(SoundType.CROP).pushReaction(PushReaction.DESTROY);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, path);
    }
}
