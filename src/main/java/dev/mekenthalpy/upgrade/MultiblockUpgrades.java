package dev.mekenthalpy.upgrade;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.integration.mekanism.MultiblockGeneratorSupport;
import java.util.ArrayList;
import java.util.List;
import mekanism.common.lib.multiblock.MultiblockData;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/** The component inventory follows Mekanism's single native cache for the entire structure. */
public final class MultiblockUpgrades {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String NBT_KEY = "mekenthalpy:parts";
    private InstalledUpgrades installed = InstalledUpgrades.EMPTY;

    static MultiblockUpgrades of(MultiblockData data) {
        return ((Carrier) data).mekenthalpy$multiblockParts();
    }

    InstalledUpgrades installed() {
        return installed;
    }

    void replace(InstalledUpgrades installed) {
        this.installed = installed;
    }

    public void copyFrom(MultiblockUpgrades source) {
        // InstalledUpgrades owns its stacks. A socket edit replaces the snapshot.
        installed = source.installed;
    }

    public void load(HolderLookup.Provider registries, CompoundTag tag) {
        installed = tag.contains(NBT_KEY) ? InstalledUpgrades.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag.get(NBT_KEY))
                .resultOrPartial(message -> LOGGER.error("Invalid multiblock components: {}", message)).orElse(InstalledUpgrades.EMPTY)
                : InstalledUpgrades.EMPTY;
    }

    public void save(HolderLookup.Provider registries, CompoundTag tag) {
        if (installed.isEmpty()) {
            tag.remove(NBT_KEY);
        } else {
            tag.put(NBT_KEY, InstalledUpgrades.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), installed).getOrThrow());
        }
    }

    public void merge(MultiblockUpgrades other, List<ItemStack> rejected) {
        if (other == this || other.installed.isEmpty()) {
            return;
        }
        var component = installed.component().or(other.installed::component);
        if (installed.component().isPresent()) {
            other.installed.component().ifPresent(stack -> rejected.add(stack.copy()));
        }
        var sockets = new ArrayList<>(installed.augments());
        for (var socket : other.installed.augments()) {
            if (installed.augmentAt(socket.index()).isEmpty()) {
                sockets.add(socket);
            } else {
                rejected.add(socket.stack().copy());
            }
        }
        other.installed.speed().forEach(socket -> rejected.add(socket.stack().copy()));
        installed = new InstalledUpgrades(component, sockets, installed.speed());
    }

    @Nullable
    public static MachineUpgrades.Stats activeStats(MultiblockData data) {
        if (data instanceof MultiblockGeneratorSupport.Generator && data.isFormed()
                && data.getLevel() instanceof ServerLevel level && level.getServer().isSameThread()) {
            var carrier = (LiveCarrier) data;
            var installed = carrier.mekenthalpy$multiblockParts().installed;
            var host = carrier.mekenthalpy$formationHost();
            if (!installed.isEmpty() && !host.isRemoved()) {
                return MachineUpgrades.stats(level, host, installed);
            }
        }
        return null;
    }

    public interface Carrier {
        MultiblockUpgrades mekenthalpy$multiblockParts();
    }

    public interface LiveCarrier extends Carrier {
        BlockEntity mekenthalpy$formationHost();

        void mekenthalpy$setFormationHost(BlockEntity host);
    }
}
