package dev.mekenthalpy.item.innovation;

import dev.mekenthalpy.integration.mekanism.EnthalpyEnergyDisplay;
import dev.mekenthalpy.config.UpgradeServerConfig;
import dev.mekenthalpy.item.AugmentableEquipment;
import dev.mekenthalpy.item.EquipmentAugment;
import dev.mekenthalpy.item.EquipmentIntegral;
import dev.mekenthalpy.item.Holding;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import dev.mekenthalpy.upgrade.MachineUpgrades.InstallResult;
import java.util.List;
import java.util.ArrayList;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.energy.IEnergyStorage;

public abstract class FieldEquipmentItem extends Item implements AugmentableEquipment {
    private static final int MAX_RECEIVE = 2_000;
    private final int baseEnergy;
    private final int maxExtract;
    private final String[] modes;

    protected FieldEquipmentItem(int baseEnergy, int maxExtract, String... modes) {
        super(new Properties().stacksTo(1));
        this.baseEnergy = baseEnergy;
        this.maxExtract = maxExtract;
        this.modes = modes;
    }

    IEnergyStorage energy(ItemStack stack) {
        return new FieldEnergy(stack);
    }

    public int remainingEnergy(ItemStack stack) {
        return Math.max(0, stack.getOrDefault(InnovationItems.ENERGY, 0));
    }

    boolean spend(ItemStack stack, int amount) {
        int stored = remainingEnergy(stack);
        if (stored < amount) {
            return false;
        }
        stack.set(InnovationItems.ENERGY, stored - amount);
        return true;
    }

    static int rating(ItemStack stack) {
        return integralProfile(stack).capacityMultiplier() > 1 ? 2 : 1;
    }

    protected static EquipmentIntegral.Profile integralProfile(ItemStack stack) {
        var integral = stack.get(InnovationItems.INTEGRAL);
        if (integral != null) {
            return integral.profile();
        }
        return stack.getOrDefault(InnovationItems.HARDENED, false) ? EquipmentIntegral.Profile.HARDENED : EquipmentIntegral.Profile.BASE;
    }

    @Override
    public ItemStack integralPart(ItemStack stack) {
        var integral = stack.get(InnovationItems.INTEGRAL);
        return integral == null ? AugmentableEquipment.super.integralPart(stack) : integral.part().copy();
    }

    @Override
    public InstallResult installIntegral(ServerLevel level, ItemStack stack, ItemStack source) {
        if (!source.is(EquipmentIntegral.COMPONENTS)) {
            return InstallResult.WRONG_MACHINE;
        }
        var profile = MachineUpgrades.equipmentIntegral(level, source).orElse(null);
        if (profile == null) {
            return InstallResult.WRONG_MACHINE;
        }
        if (!profile.expands(integralProfile(stack))) {
            return InstallResult.OCCUPIED_SLOT;
        }
        stack.set(InnovationItems.INTEGRAL, new EquipmentIntegral(source.copyWithCount(1), profile));
        stack.remove(InnovationItems.HARDENED);
        return InstallResult.INSTALLED;
    }

    @Override
    public boolean isHardened(ItemStack stack) {
        return rating(stack) > 1;
    }

    @Override
    public void setHardened(ItemStack stack, boolean hardened) {
        if (hardened) {
            if (!stack.has(InnovationItems.INTEGRAL)) {
                stack.set(InnovationItems.HARDENED, true);
            }
        } else {
            stack.remove(InnovationItems.HARDENED);
            stack.remove(InnovationItems.INTEGRAL);
        }
    }

    @Override
    public boolean canRemoveHardening(ItemStack stack) {
        return !stack.has(InnovationItems.ENERGY_COIL) && !stack.has(InnovationItems.ADDITIONAL_AUGMENTS)
                && remainingEnergy(stack) <= Holding.capacity(stack, baseEnergy);
    }

    @Override
    public boolean supportsAugment(AugmentType type) {
        return baseEnergy > 0 && type == AugmentType.ENERGY;
    }

    @Override
    public EquipmentAugment installedAugment(ItemStack stack) {
        return stack.get(InnovationItems.ENERGY_COIL);
    }

    @Override
    public void fitAugment(ItemStack stack, EquipmentAugment augment) {
        stack.set(InnovationItems.ENERGY_COIL, augment);
    }

    @Override
    public boolean removeAugment(ItemStack stack) {
        return removeAugment(stack, 0);
    }

    @Override
    public int augmentSlots() {
        return 3;
    }

    @Override
    public EquipmentAugment installedAugment(ItemStack stack, int slot) {
        return slot == 0 ? installedAugment(stack) : additionalAugments(stack).stream()
                .filter(part -> part.index() == slot).map(EquipmentAugment.Socket::augment).findFirst().orElse(null);
    }

    @Override
    public void fitAugment(ItemStack stack, int slot, EquipmentAugment augment) {
        if (slot == 0) {
            fitAugment(stack, augment);
        } else {
            var parts = new ArrayList<>(additionalAugments(stack));
            parts.removeIf(part -> part.index() == slot);
            parts.add(new EquipmentAugment.Socket(slot, augment));
            stack.set(InnovationItems.ADDITIONAL_AUGMENTS, List.copyOf(parts));
        }
    }

    @Override
    public boolean removeAugment(ItemStack stack, int slot) {
        var augment = installedAugment(stack, slot);
        if (augment == null || !canRemoveAugment(stack, augment)) {
            return false;
        }
        if (slot == 0) {
            stack.remove(InnovationItems.ENERGY_COIL);
        } else {
            var parts = additionalAugments(stack).stream()
                    .filter(part -> part.index() != slot).toList();
            if (parts.isEmpty()) {
                stack.remove(InnovationItems.ADDITIONAL_AUGMENTS);
            } else {
                stack.set(InnovationItems.ADDITIONAL_AUGMENTS, parts);
            }
        }
        return true;
    }

    private static List<EquipmentAugment.Socket> additionalAugments(ItemStack stack) {
        return stack.getOrDefault(InnovationItems.ADDITIONAL_AUGMENTS.get(), List.of());
    }

    protected boolean canRemoveAugment(ItemStack stack, EquipmentAugment augment) {
        return augment.capacityMultiplier() == 1
                || remainingEnergy(stack) <= Holding.capacity(stack, baseEnergy * integralProfile(stack).capacityMultiplier());
    }

    private int energyCapacity(ItemStack stack) {
        int upgraded = EquipmentAugment.capacity(baseEnergy, integralProfile(stack).capacityMultiplier(),
                activePart(stack, part -> part.capacityMultiplier() > 1));
        return Holding.capacity(stack, upgraded);
    }

    @Override
    public boolean isEnchantable(ItemStack stack) {
        return stack.is(Holding.CONTAINERS) || super.isEnchantable(stack);
    }

    @Override
    public int getEnchantmentValue() {
        return 5;
    }

    protected static int areaBonus(ItemStack stack) {
        return activeAugments(stack).mapToInt(EquipmentAugment::areaRadiusBonus).sum();
    }

    protected static EquipmentAugment activePart(ItemStack stack, Predicate<EquipmentAugment> accepts) {
        return activeAugments(stack).filter(accepts).findFirst().orElse(null);
    }

    static Stream<EquipmentAugment> activeAugments(ItemStack stack) {
        if (!(stack.getItem() instanceof FieldEquipmentItem item) || rating(stack) <= 1) {
            return Stream.empty();
        }
        var limits = UpgradeServerConfig.limits();
        return limits.enabled() && limits.allowSpecializations()
                ? IntStream.range(0, Math.min(item.augmentSlots(), limits.maxSlots()))
                        .mapToObj(slot -> item.installedAugment(stack, slot)).filter(Objects::nonNull)
                : Stream.empty();
    }

    int transferLimit(ItemStack stack, int base) {
        var profile = integralProfile(stack);
        return EquipmentAugment.transfer(profile.transfer(base), profile.capacityMultiplier() > 1,
                activePart(stack, part -> part.transferMultiplier() > 1));
    }

    int mode(ItemStack stack) {
        return Math.min(stack.getOrDefault(InnovationItems.MODE, 0), modes.length - 1);
    }

    int nextMode(ItemStack stack) {
        return (mode(stack) + 1) % modes.length;
    }

    static InteractionHand otherHand(InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (!player.isShiftKeyDown()) {
            return InteractionResultHolder.pass(stack);
        }
        var other = player.getItemInHand(otherHand(hand));
        if (other.is(EquipmentIntegral.COMPONENTS)) {
            if (level instanceof ServerLevel server) {
                var previous = integralPart(stack);
                if (installIntegral(server, stack, other) != InstallResult.INSTALLED) {
                    return InteractionResultHolder.fail(stack);
                }
                other.consume(1, player);
                if (!previous.isEmpty()) {
                    player.getInventory().placeItemBackInInventory(previous);
                }
                player.displayClientMessage(Component.translatable("message.mekenthalpy.field.hardened"), true);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        if (modes.length > 1 && other.isEmpty()) {
            if (!level.isClientSide) {
                stack.set(InnovationItems.MODE, nextMode(stack));
                player.displayClientMessage(Component.translatable("message.mekenthalpy.field.mode", modeLabel(stack)), true);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        return InteractionResultHolder.pass(stack);
    }

    Component modeLabel(ItemStack stack) {
        return Component.translatable("mode.mekenthalpy.field." + modes[mode(stack)]);
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return baseEnergy > 0;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        var energy = energy(stack);
        return energy.getMaxEnergyStored() == 0 ? 0
                : Math.min(13, Math.round(13F * energy.getEnergyStored() / energy.getMaxEnergyStored()));
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return 0x5FD6CC;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        if (baseEnergy > 0) {
            var energy = energy(stack);
            tooltip.add(EnthalpyEnergyDisplay.forgeStorage(energy.getEnergyStored(), energy.getMaxEnergyStored())
                    .withStyle(ChatFormatting.GRAY));
        }
        if (modes.length > 1) {
            tooltip.add(modeLabel(stack).copy().withStyle(ChatFormatting.GRAY));
        }
        var integral = integralPart(stack);
        if (!integral.isEmpty()) {
            tooltip.add(integral.getHoverName().copy().withStyle(ChatFormatting.GRAY));
        }
        for (int slot = 0; slot < augmentSlots(); slot++) {
            var part = installedAugment(stack, slot);
            if (part != null) {
                tooltip.add(part.part().getHoverName().copy().withStyle(ChatFormatting.GRAY));
            }
        }
    }

    private final class FieldEnergy implements IEnergyStorage {
        private final ItemStack stack;

        private FieldEnergy(ItemStack stack) {
            this.stack = stack;
        }

        @Override
        public int receiveEnergy(int amount, boolean simulate) {
            int stored = getEnergyStored();
            int accepted = Math.max(0, Math.min(amount, Math.min(transferLimit(stack, MAX_RECEIVE), getMaxEnergyStored() - stored)));
            if (accepted > 0 && !simulate) {
                stack.set(InnovationItems.ENERGY, stored + accepted);
            }
            return accepted;
        }

        @Override
        public int extractEnergy(int amount, boolean simulate) {
            int stored = getEnergyStored();
            int extracted = Math.max(0, Math.min(amount, Math.min(transferLimit(stack, maxExtract), stored)));
            if (extracted > 0 && !simulate) {
                stack.set(InnovationItems.ENERGY, stored - extracted);
            }
            return extracted;
        }

        @Override
        public int getEnergyStored() {
            return remainingEnergy(stack);
        }

        @Override
        public int getMaxEnergyStored() {
            return energyCapacity(stack);
        }

        @Override
        public boolean canExtract() {
            return maxExtract > 0;
        }

        @Override
        public boolean canReceive() {
            return baseEnergy > 0;
        }
    }
}
