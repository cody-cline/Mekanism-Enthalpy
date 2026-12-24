package dev.mekenthalpy.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.mekenthalpy.config.UpgradeServerConfig;
import dev.mekenthalpy.item.filter.IngressFilter;
import dev.mekenthalpy.item.filter.IngressFilterItem;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** The original part and the portable effects selected when it was fitted. */
public record EquipmentAugment(ItemStack part, double capacityMultiplier, double transferMultiplier, int areaRadiusBonus) {
    public static final Codec<EquipmentAugment> CODEC = RecordCodecBuilder.create(builder -> builder.group(
            ItemStack.SINGLE_ITEM_CODEC.fieldOf("part").forGetter(EquipmentAugment::part),
            Codec.doubleRange(1, 16).fieldOf("capacity_multiplier").forGetter(EquipmentAugment::capacityMultiplier),
            Codec.doubleRange(1, 16).fieldOf("transfer_multiplier").forGetter(EquipmentAugment::transferMultiplier),
            Codec.intRange(0, 3).optionalFieldOf("area_radius_bonus", 0).forGetter(EquipmentAugment::areaRadiusBonus)
    ).apply(builder, EquipmentAugment::new));

    public record Socket(int index, EquipmentAugment augment) {
        public static final Codec<Socket> CODEC = RecordCodecBuilder.create(builder -> builder.group(
                Codec.intRange(1, 2).fieldOf("slot").forGetter(Socket::index),
                EquipmentAugment.CODEC.fieldOf("augment").forGetter(Socket::augment)
        ).apply(builder, Socket::new));
    }

    public static int capacity(int base, boolean hardened, @Nullable EquipmentAugment augment) {
        return capacity(base, hardened ? 2 : 1, augment);
    }

    public static int capacity(int base, int integral, @Nullable EquipmentAugment augment) {
        int intrinsic = (int) Math.min(Integer.MAX_VALUE, (long) base * integral);
        if (!active(integral > 1, augment)) {
            return intrinsic;
        }
        double limit = UpgradeServerConfig.limits().maxCapacityMultiplier().doubleValue();
        return Math.max(intrinsic, (int) (base * Math.min(integral * augment.capacityMultiplier(), limit)));
    }

    public static int transfer(int base, boolean hardened, @Nullable EquipmentAugment augment) {
        return active(hardened, augment) ? (int) (base * augment.transferMultiplier()) : base;
    }

    public static boolean active(boolean hardened, @Nullable EquipmentAugment augment) {
        var limits = UpgradeServerConfig.limits();
        return augment != null && hardened && limits.enabled() && limits.allowSpecializations() && limits.maxSlots() > 0;
    }

    public static @Nullable IngressFilter filter(boolean hardened, @Nullable EquipmentAugment augment, IngressFilter.Kind kind) {
        if (!active(hardened, augment) || !(augment.part.getItem() instanceof IngressFilterItem item) || item.kind() != kind) {
            return null;
        }
        return IngressFilterItem.read(augment.part);
    }

    public @Nullable EquipmentAugment editFilter(ItemStack expected, IngressFilter preset) {
        if (!(part.getItem() instanceof IngressFilterItem) || !ItemStack.matches(part, expected)) {
            return null;
        }
        var updated = part.copy();
        IngressFilterItem.write(updated, preset);
        return new EquipmentAugment(updated, capacityMultiplier, transferMultiplier, areaRadiusBonus);
    }
}
