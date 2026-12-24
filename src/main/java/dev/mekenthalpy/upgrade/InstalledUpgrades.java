package dev.mekenthalpy.upgrade;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.mekenthalpy.item.EnthalpyItems;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.world.item.ItemStack;

// The stacks are owned by this attachment. Callers receive copies through MachineUpgrades.
// On a factory, the component and each speed amplifier hold one copy per covered lane.
record InstalledUpgrades(Optional<ItemStack> component, List<Socket> augments, List<Socket> speed) {
    static final InstalledUpgrades EMPTY = new InstalledUpgrades(Optional.empty(), List.of(), List.of());
    private static final int FORMAT_VERSION = 3;
    // Older saves can still hold a fourth amplifier.
    private static final int SAVED_SPEED_SOCKETS = MachineUpgrades.SPEED_SOCKETS + 1;
    static final Codec<InstalledUpgrades> CODEC = RecordCodecBuilder.create(builder -> builder.group(
            Codec.intRange(1, FORMAT_VERSION).fieldOf("version").forGetter(state -> FORMAT_VERSION),
            ItemStack.CODEC.optionalFieldOf("component").forGetter(InstalledUpgrades::component),
            sockets(MachineUpgrades.AUGMENT_SLOT_COUNT).fieldOf("augments").forGetter(InstalledUpgrades::augments),
            sockets(SAVED_SPEED_SOCKETS).optionalFieldOf("speed", List.of()).forGetter(InstalledUpgrades::speed)
    ).apply(builder, InstalledUpgrades::read));

    private static Codec<List<Socket>> sockets(int count) {
        return Socket.CODEC.listOf(0, count).validate(sockets -> sockets.stream().map(Socket::index).distinct().count() == sockets.size()
                && sockets.stream().allMatch(socket -> socket.index() < count)
                ? DataResult.success(sockets) : DataResult.error(() -> "Invalid upgrade slot indices"));
    }

    private static InstalledUpgrades read(int version, Optional<ItemStack> component, List<Socket> augments, List<Socket> speed) {
        var installed = new InstalledUpgrades(component, augments, speed);
        return version < 3 ? withSpeedSockets(withEjectionSocket(version, installed)) : installed;
    }

    /** Versions 1 and 2 kept speed augments in the ordinary sockets. */
    private static InstalledUpgrades withSpeedSockets(InstalledUpgrades installed) {
        var kept = new ArrayList<Socket>();
        var speed = new ArrayList<Socket>();
        for (var socket : installed.augments()) {
            if (speed.size() < MachineUpgrades.SPEED_SOCKETS && socket.stack().is(EnthalpyItems.MACHINE_SPEED_AUGMENT.get())) {
                speed.add(new Socket(speed.size(), socket.stack()));
            } else {
                kept.add(socket);
            }
        }
        return speed.isEmpty() ? installed : new InstalledUpgrades(installed.component(), kept, speed);
    }

    private static InstalledUpgrades withEjectionSocket(int version, InstalledUpgrades installed) {
        if (version != 1 || !installed.augmentAt(MachineUpgrades.EJECTION_SOCKET).isEmpty()) {
            return installed;
        }
        // Keep the original stack, including any custom item data. Extra legacy copies remain recoverable.
        for (var socket : installed.augments()) {
            if (MachineUpgrades.isBulkEjectionAugment(socket.stack())) {
                var migrated = new ArrayList<>(installed.augments());
                migrated.remove(socket);
                migrated.add(new Socket(MachineUpgrades.EJECTION_SOCKET, socket.stack()));
                return installed.withAugments(migrated);
            }
        }
        return installed;
    }

    InstalledUpgrades {
        augments = augments.stream().sorted(Comparator.comparingInt(Socket::index)).toList();
        speed = speed.stream().sorted(Comparator.comparingInt(Socket::index)).toList();
    }

    InstalledUpgrades withComponent(Optional<ItemStack> replacement) {
        return new InstalledUpgrades(replacement, augments, speed);
    }

    InstalledUpgrades withAugments(List<Socket> replacement) {
        return new InstalledUpgrades(component, replacement, speed);
    }

    /** An empty stack clears the slot. */
    InstalledUpgrades withSpeed(int slot, ItemStack stack) {
        var sockets = new ArrayList<>(speed);
        sockets.removeIf(socket -> socket.index == slot);
        if (!stack.isEmpty()) sockets.add(new Socket(slot, stack));
        return new InstalledUpgrades(component, augments, sockets);
    }

    boolean isEmpty() {
        return component.isEmpty() && augments.isEmpty() && speed.isEmpty();
    }

    ItemStack augmentAt(int slot) {
        return at(augments, slot);
    }

    ItemStack speedAt(int slot) {
        return at(speed, slot);
    }

    private static ItemStack at(List<Socket> sockets, int slot) {
        return sockets.stream().filter(socket -> socket.index == slot).map(Socket::stack).findFirst().orElse(ItemStack.EMPTY);
    }

    record Socket(int index, ItemStack stack) {
        static final Codec<Socket> CODEC = RecordCodecBuilder.create(builder -> builder.group(
                Codec.intRange(0, MachineUpgrades.AUGMENT_SLOT_COUNT - 1).fieldOf("slot").forGetter(Socket::index),
                ItemStack.CODEC.fieldOf("stack").forGetter(Socket::stack)
        ).apply(builder, Socket::new));
    }
}
