package dev.mekenthalpy.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.mekenthalpy.Enthalpy;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public record EquipmentIntegral(ItemStack part, Profile profile) {
    public static final TagKey<Item> COMPONENTS = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, "equipment_integral_components"));
    public static final Codec<EquipmentIntegral> CODEC = RecordCodecBuilder.create(builder -> builder.group(
            ItemStack.SINGLE_ITEM_CODEC.fieldOf("part").forGetter(EquipmentIntegral::part),
            Profile.CODEC.fieldOf("profile").forGetter(EquipmentIntegral::profile)
    ).apply(builder, EquipmentIntegral::new));

    @Override
    public boolean equals(Object other) {
        return other instanceof EquipmentIntegral integral && profile.equals(integral.profile) && ItemStack.matches(part, integral.part);
    }

    @Override
    public int hashCode() {
        return 31 * profile.hashCode() + ItemStack.hashItemAndComponents(part);
    }

    public record Profile(int capacityMultiplier, double transferMultiplier) {
        public static final int MAX_CAPACITY_MULTIPLIER = 12;
        public static final Profile BASE = new Profile(1, 1);
        public static final Profile HARDENED = new Profile(2, 1);
        public static final Codec<Profile> CODEC = RecordCodecBuilder.create(builder -> builder.group(
                Codec.intRange(2, MAX_CAPACITY_MULTIPLIER).fieldOf("capacity_multiplier").forGetter(Profile::capacityMultiplier),
                Codec.doubleRange(1, 5).fieldOf("transfer_multiplier").forGetter(Profile::transferMultiplier)
        ).apply(builder, Profile::new));

        public boolean expands(Profile fitted) {
            return capacityMultiplier >= fitted.capacityMultiplier && transferMultiplier >= fitted.transferMultiplier
                    && (capacityMultiplier > fitted.capacityMultiplier || transferMultiplier > fitted.transferMultiplier);
        }

        public int transfer(int base) {
            return (int) (base * transferMultiplier);
        }
    }
}
