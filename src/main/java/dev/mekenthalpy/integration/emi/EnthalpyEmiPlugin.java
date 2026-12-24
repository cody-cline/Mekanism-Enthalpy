package dev.mekenthalpy.integration.emi;

import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.stack.Comparison;
import dev.emi.emi.api.stack.EmiStack;
import dev.mekenthalpy.fluid.PotionFluid;
import dev.mekenthalpy.integration.viewer.RecipeCatalog;
import dev.mekenthalpy.integration.viewer.RecipePage;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** EMI finds this class by its annotation. With JEI also installed, EMI then leaves out this mod's JEI categories. */
@EmiEntrypoint
public final class EnthalpyEmiPlugin implements EmiPlugin {
    @Override
    public void register(EmiRegistry registry) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        registry.setDefaultComparison(PotionFluid.SOURCE.get(), Comparison.compareData(stack -> stack.get(DataComponents.POTION_CONTENTS)));
        for (var catalog : RecipeCatalog.values()) {
            var machines = catalog.machines();
            var title = catalog.title(machines.getFirst());
            var category = new EmiRecipeCategory(catalog.id, EmiStack.of(machines.getFirst())) {
                @Override
                public Component getName() {
                    return title;
                }
            };
            registry.addCategory(category);
            machines.forEach(machine -> registry.addWorkstation(category, EmiStack.of(machine)));
            var pages = catalog.recipes(level);
            for (var page : pages) {
                // EMI expects a leading slash on ids that are not in the recipe manager.
                var id = registry.getRecipeManager().byKey(page.id()).isPresent() ? page.id() : page.id().withPrefix("/");
                registry.addRecipe(new MachineEmiRecipe(category, catalog, page, id));
            }
            if (catalog == RecipeCatalog.RECLAIMING_SAW) {
                var recovery = pages.stream().map(RecipePage::id).collect(Collectors.toUnmodifiableSet());
                var sawing = ResourceLocation.fromNamespaceAndPath("mekanism", "sawing");
                registry.removeRecipes(recipe -> recipe.getCategory().getId().equals(sawing) && recovery.contains(recipe.getId()));
            }
        }
    }
}
