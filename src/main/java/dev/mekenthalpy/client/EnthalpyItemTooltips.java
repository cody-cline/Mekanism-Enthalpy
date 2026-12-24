package dev.mekenthalpy.client;

import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.integration.mekanism.EnthalpyEnergyDisplay;
import dev.mekenthalpy.machine.HigherFactories;
import dev.mekenthalpy.miner.VeinResonatorItem;
import dev.mekenthalpy.miner.VirtualMining;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import dev.mekenthalpy.upgrade.UpgradeTooltips;
import java.util.List;
import mekanism.api.text.EnumColor;
import mekanism.client.key.MekKeyHandler;
import mekanism.client.key.MekanismKeyHandler;
import mekanism.common.MekanismLang;
import mekanism.common.block.attribute.Attribute;
import mekanism.common.block.attribute.AttributeEnergy;
import mekanism.common.block.attribute.AttributeTier;
import mekanism.common.block.attribute.AttributeUpgradeSupport;
import mekanism.common.block.interfaces.IHasDescription;
import mekanism.common.block.prefab.BlockTile;
import mekanism.common.item.block.ItemBlockTooltip;
import mekanism.common.tier.FactoryTier;
import mekanism.common.util.text.EnergyDisplay;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

@EventBusSubscriber(modid = Enthalpy.MOD_ID, value = Dist.CLIENT)
public final class EnthalpyItemTooltips {
    private EnthalpyItemTooltips() {
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        dev.mekenthalpy.miner.VeinCatalogue.clearClient();
        UpgradeTooltips.clear();
    }

    @SubscribeEvent
    public static void tooltip(ItemTooltipEvent event) {
        var stack = event.getItemStack();
        var lines = event.getToolTip();
        boolean details = MekKeyHandler.isKeyPressed(MekanismKeyHandler.detailsKey);
        if (stack.getItem() instanceof BlockItem item && item.getBlock() instanceof BlockTile<?, ?>
                && BuiltInRegistries.ITEM.getKey(item).getNamespace().equals(Enthalpy.MOD_ID)) {
            if (MekKeyHandler.isKeyPressed(MekanismKeyHandler.descriptionKey)) {
                if (!(item instanceof ItemBlockTooltip<?>) && item.getBlock() instanceof IHasDescription described) {
                    lines.add(described.getDescription().translate());
                }
            } else if (details) {
                addMachineDetails(item.getBlock(), stack, lines);
            } else if (!(item instanceof ItemBlockTooltip<?>)) {
                addDetailsHint(lines);
                lines.add(MekanismLang.HOLD_FOR_DESCRIPTION.translateColored(EnumColor.GRAY, EnumColor.AQUA,
                        MekanismKeyHandler.descriptionKey.getTranslatedKeyMessage()));
            }
            return;
        }
        if (details && MachineUpgrades.hasCarriedParts(stack)) addInstalledParts(stack, lines);
        if (stack.getItem() instanceof VeinResonatorItem) {
            lines.add(VirtualMining.text("cycle_hint", MekanismKeyHandler.handModeSwitchKey.getTranslatedKeyMessage())
                    .withStyle(ChatFormatting.AQUA));
        }
        var upgrade = UpgradeTooltips.details(stack);
        if (!upgrade.isEmpty()) {
            if (details) {
                upgrade.stream().filter(line -> !lines.contains(line)).forEach(lines::add);
            } else {
                addDetailsHint(lines);
            }
        }
    }

    private static void addDetailsHint(List<Component> lines) {
        lines.add(MekanismLang.HOLD_FOR_DETAILS.translateColored(EnumColor.GRAY, EnumColor.INDIGO,
                MekanismKeyHandler.detailsKey.getTranslatedKeyMessage()));
    }

    private static void addMachineDetails(Block block, ItemStack stack, List<Component> lines) {
        var tier = Attribute.get(block, AttributeTier.class);
        var higher = HigherFactories.extension(block);
        if (higher != null) {
            lines.add(info("lanes", higher.tier().lines()));
        } else if (tier != null && tier.tier() instanceof FactoryTier factory) {
            lines.add(info("lanes", factory.processes));
        }
        var energy = Attribute.get(block, AttributeEnergy.class);
        if (energy != null) {
            if (energy.getStorage() > 0) lines.add(info("base_storage", EnergyDisplay.of(energy.getStorage()).getTextComponent()));
            if (energy.getUsage() > 0) lines.add(info("base_usage", EnthalpyEnergyDisplay.perTick(energy.getUsage())));
        }
        var upgrades = Attribute.get(block, AttributeUpgradeSupport.class);
        if (upgrades != null && !upgrades.supportedUpgrades().isEmpty()) {
            var names = Component.empty();
            for (var upgrade : upgrades.supportedUpgrades().stream().sorted().toList()) {
                if (!names.getSiblings().isEmpty()) names.append(", ");
                names.append(Component.translatable(upgrade.getTranslationKey()));
            }
            lines.add(info("mek_upgrades", names));
        }
        addInstalledParts(stack, lines);
    }

    private static void addInstalledParts(ItemStack stack, List<Component> lines) {
        var integral = MachineUpgrades.carriedPart(stack, -1);
        if (!integral.isEmpty()) lines.add(info("installed_integral", UpgradeTooltips.counted(integral)));
        var amplifiers = Component.empty();
        for (var part : UpgradeTooltips.carriedAmplifiers(stack)) {
            if (!amplifiers.getSiblings().isEmpty()) amplifiers.append(", ");
            amplifiers.append(UpgradeTooltips.counted(part));
        }
        if (!amplifiers.getSiblings().isEmpty()) lines.add(info("installed_amplifiers", amplifiers));
        var augments = Component.empty();
        for (int slot = 0; slot < MachineUpgrades.AUGMENT_SLOT_COUNT; slot++) {
            var part = MachineUpgrades.carriedPart(stack, slot);
            if (!part.isEmpty()) {
                if (!augments.getSiblings().isEmpty()) augments.append(", ");
                augments.append(part.getHoverName());
            }
        }
        if (!augments.getSiblings().isEmpty()) lines.add(info("installed_augments", augments));
    }

    private static Component info(String key, Object value) {
        return Component.translatable("tooltip.mekenthalpy.stat." + key, value).withStyle(ChatFormatting.GRAY);
    }
}
