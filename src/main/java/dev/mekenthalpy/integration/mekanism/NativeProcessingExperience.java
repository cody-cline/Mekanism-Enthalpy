package dev.mekenthalpy.integration.mekanism;

import com.mojang.serialization.Codec;
import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.machine.ExperienceSource;
import mekanism.api.recipes.cache.CachedRecipe.OperationTracker;
import mekanism.api.recipes.outputs.IOutputHandler;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.component.ITileComponent;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jetbrains.annotations.Nullable;

public final class NativeProcessingExperience implements ITileComponent, ExperienceSource {
    private static final int HUNDREDTHS = 100;
    private static final int CAPACITY = 1_600 * HUNDREDTHS;
    private static final String KEY = "mekenthalpy_native_processing_experience";
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Enthalpy.MOD_ID);
    private static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> CARRIED =
            COMPONENTS.registerComponentType("native_processing_experience", builder -> builder.persistent(Codec.intRange(0, CAPACITY)));
    private final TileEntityMekanism tile;
    private int amount;

    public NativeProcessingExperience(TileEntityMekanism tile) {
        this.tile = tile;
    }

    public static void register(IEventBus bus) {
        COMPONENTS.register(bus);
    }

    @Nullable
    public static NativeProcessingExperience find(TileEntityMekanism tile) {
        for (var component : tile.getComponents()) {
            if (component instanceof NativeProcessingExperience experience) {
                return experience;
            }
        }
        return null;
    }

    public static <OUTPUT> IOutputHandler<OUTPUT> credit(TileEntityMekanism tile, int reward, IOutputHandler<OUTPUT> handler) {
        var experience = find(tile);
        return reward <= 0 || experience == null ? handler : experience.crediting(reward, handler);
    }

    private <OUTPUT> IOutputHandler<OUTPUT> crediting(int reward, IOutputHandler<OUTPUT> handler) {
        return new IOutputHandler<>() {
            @Override
            public void calculateOperationsCanSupport(OperationTracker tracker, OUTPUT output) {
                handler.calculateOperationsCanSupport(tracker, output);
            }

            @Override
            public void handleOutput(OUTPUT output, int operations) {
                handler.handleOutput(output, operations);
                if (operations > 0 && amount < CAPACITY) {
                    amount += (int) Math.min((long) operations * reward, CAPACITY - amount);
                    tile.setChanged();
                }
            }
        };
    }

    @Override
    public int storedExperience() {
        return amount / HUNDREDTHS;
    }

    @Override
    public void takeExperience(int points) {
        if (points > 0) {
            amount -= Math.min(points, storedExperience()) * HUNDREDTHS;
            tile.setChanged();
        }
    }

    boolean hasBalance() {
        return amount > 0;
    }

    void saveToDrop(ItemStack drop) {
        if (amount > 0) {
            drop.set(CARRIED.get(), amount);
        }
    }

    void restoreFromItem(DataComponentMap components) {
        amount = components.getOrDefault(CARRIED.get(), 0);
    }

    @Override
    public String getComponentKey() {
        return KEY;
    }

    @Override
    public void deserialize(CompoundTag componentTag, HolderLookup.Provider provider) {
        amount = Math.clamp(componentTag.getInt("hundredths"), 0, CAPACITY);
    }

    @Override
    public CompoundTag serialize(HolderLookup.Provider provider) {
        var tag = new CompoundTag();
        if (amount > 0) {
            tag.putInt("hundredths", amount);
        }
        return tag;
    }
}
