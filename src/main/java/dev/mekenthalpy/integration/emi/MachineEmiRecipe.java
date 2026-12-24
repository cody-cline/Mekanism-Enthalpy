package dev.mekenthalpy.integration.emi;

import dev.emi.emi.api.neoforge.NeoForgeEmiStack;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.SlotWidget;
import dev.emi.emi.api.widget.WidgetHolder;
import dev.mekenthalpy.integration.viewer.PageLayout;
import dev.mekenthalpy.integration.viewer.RecipeCatalog;
import dev.mekenthalpy.integration.viewer.RecipePage;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.fluids.FluidStack;

final class MachineEmiRecipe implements EmiRecipe {
    private final EmiRecipeCategory category;
    private final RecipeCatalog catalog;
    private final RecipePage page;
    private final ResourceLocation id;
    private final Map<RecipePage.Slot, EmiIngredient> shown = new IdentityHashMap<>();
    private final List<EmiIngredient> inputs = new ArrayList<>();
    private final List<EmiIngredient> catalysts = new ArrayList<>();
    private final List<EmiStack> outputs = new ArrayList<>();

    MachineEmiRecipe(EmiRecipeCategory category, RecipeCatalog catalog, RecipePage page, ResourceLocation id) {
        this.category = category;
        this.catalog = catalog;
        this.page = page;
        this.id = id;
        for (var slot : page.slots()) {
            var visible = slot.fluids().isEmpty() ? EmiIngredient.of(slot.items().stream().map(EmiStack::of).toList()) : fluids(slot.fluids());
            visible.setChance(slot.chance());
            shown.put(slot, visible);
            // Tagged alternatives that are not drawn must still lead to this recipe.
            var accepted = slot.otherFluids().isEmpty() ? visible
                    : fluids(Stream.concat(slot.fluids().stream(), slot.otherFluids().stream()).toList());
            switch (slot.role()) {
                case INPUT -> inputs.add(accepted);
                case CATALYST -> catalysts.add(accepted);
                case OUTPUT -> outputs.addAll(accepted.getEmiStacks());
            }
        }
    }

    private static EmiIngredient fluids(List<FluidStack> fluids) {
        return EmiIngredient.of(fluids.stream().map(NeoForgeEmiStack::of).toList());
    }

    @Override
    public EmiRecipeCategory getCategory() {
        return category;
    }

    @Override
    public ResourceLocation getId() {
        return id;
    }

    @Override
    public List<EmiIngredient> getInputs() {
        return inputs;
    }

    @Override
    public List<EmiIngredient> getCatalysts() {
        return catalysts;
    }

    @Override
    public List<EmiStack> getOutputs() {
        return outputs;
    }

    @Override
    public int getDisplayWidth() {
        return PageLayout.WIDTH;
    }

    @Override
    public int getDisplayHeight() {
        return PageLayout.height(catalog);
    }

    @Override
    public void addWidgets(WidgetHolder widgets) {
        widgets.addDrawable(0, 0, getDisplayWidth(), getDisplayHeight(), (graphics, mouseX, mouseY, delta) -> PageLayout.draw(page, graphics));
        PageLayout.slots(page, (entry, x) -> {
            var slot = widgets.add(new PageSlot(entry, shown.get(entry), x - 1, PageLayout.SLOT_Y - 1));
            slot.catalyst(entry.role() == RecipePage.Role.CATALYST);
            if (entry.role() == RecipePage.Role.OUTPUT) slot.recipeContext(this);
        });
        widgets.addTooltip((mouseX, mouseY) -> {
            var line = PageLayout.shortenedLine(page, mouseX, mouseY);
            return line == null ? List.of() : List.of(ClientTooltipComponent.create(line.getVisualOrderText()));
        }, 0, 0, getDisplayWidth(), getDisplayHeight());
    }

    private static final class PageSlot extends SlotWidget {
        private final RecipePage.Slot entry;

        private PageSlot(RecipePage.Slot entry, EmiIngredient stack, int x, int y) {
            super(stack, x, y);
            this.entry = entry;
        }

        @Override
        public EmiIngredient getStack() {
            if (entry.role() != RecipePage.Role.CATALYST || entry.patternUse() != RecipePage.PatternUse.SKIP) return stack;
            // The note of an optional catalyst describes one item, so show single items and no tag.
            var options = stack.getEmiStacks();
            return options.get((int) (System.currentTimeMillis() / 1_000 % options.size()));
        }

        @Override
        protected void addSlotTooltip(List<ClientTooltipComponent> list) {
            // EMI adds the plain chance of a slot itself.
            boolean plainChance = entry.chance() < 1 && entry.patternUse() == RecipePage.PatternUse.SKIP;
            if (entry.tooltip() != null && !plainChance) {
                entry.tooltip().apply(getStack().getEmiStacks().getFirst().getItemStack())
                        .forEach(line -> list.add(ClientTooltipComponent.create(line.getVisualOrderText())));
            }
            super.addSlotTooltip(list);
        }
    }
}
