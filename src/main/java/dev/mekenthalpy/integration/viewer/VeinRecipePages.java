package dev.mekenthalpy.integration.viewer;

import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.miner.VeinCatalogue;
import dev.mekenthalpy.miner.VeinRules;
import dev.mekenthalpy.miner.VirtualMining;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

final class VeinRecipePages {
    private VeinRecipePages() {}

    static void add(List<RecipePage> pages) {
        var catalysts = List.of(EnthalpyItems.VEIN_RESONATOR.toStack(), EnthalpyItems.REMOTE_VEIN_RESONATOR.toStack());
        for (var card : VeinCatalogue.client()) {
            int total = card.outputs().size();
            for (int start = 0; start < total; start += 4) {
                int end = Math.min(start + 4, total);
                var id = card.id().withPrefix(card.silk() ? "virtual_mining_silk/" : "virtual_mining/").withSuffix("/" + start / 4);
                var page = new RecipePage.Builder(id).condition(catalysts,
                        VirtualMining.text(card.silk() ? "silk_recipe" : "switch_hint"));
                for (var value : card.outputs().subList(start, end)) {
                    Component tip;
                    if (card.ie()) {
                        tip = VirtualMining.text(value.spoil() ? "spoil" : "ore", percent(value.chance()));
                    } else if (value.associate()) {
                        tip = VirtualMining.text("companion_option");
                    } else if (value.min() != value.max()) {
                        tip = VirtualMining.text("yield_range", value.min(), value.max(), value.min() * card.multiplier(),
                                value.max() * card.multiplier());
                    } else if (value.sample()) {
                        tip = VirtualMining.text("sample_only");
                    } else if (card.multiplier() > 1) {
                        tip = VirtualMining.text("boosted", value.stack().getCount() * card.multiplier());
                    } else {
                        tip = VirtualMining.text("no_boost");
                    }
                    page.output(value.stack(), tip);
                }
                var name = Component.empty().append(card.ie() ? VirtualMining.mineralName(card.id())
                        : VeinRules.display(card.id(), card.name()));
                if (total > 4) name.append(" (" + (start / 4 + 1) + "/" + Math.ceilDiv(total, 4) + ")");
                page.line("vein", name);
                if (card.ie()) {
                    page.line("vein_ie", percent(card.fail()));
                } else {
                    var dim = ResourceLocation.parse(card.dimension());
                    var kind = Component.empty().append(VirtualMining.text(card.base() ? "base" : "special"));
                    if (card.silk()) kind.append(" · ").append(mekanism.common.MekanismLang.MINER_SILK.translate());
                    page.line("vein_dimension", Component.translatableWithFallback(dim.toLanguageKey("miner_dimension"), card.dimension()), kind);
                }
                page.workTotal(card.ticks(), card.energy()).addTo(pages);
            }
        }
    }

    private static String percent(double value) {
        return BigDecimal.valueOf(value * 100).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + "%";
    }
}
