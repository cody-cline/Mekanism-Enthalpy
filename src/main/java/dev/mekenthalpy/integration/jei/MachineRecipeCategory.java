package dev.mekenthalpy.integration.jei;

import dev.mekenthalpy.integration.viewer.PageLayout;
import dev.mekenthalpy.integration.viewer.RecipeCatalog;
import dev.mekenthalpy.integration.viewer.RecipePage;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.neoforge.NeoForgeTypes;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ItemLike;
import net.neoforged.neoforge.fluids.FluidStack;

final class MachineRecipeCategory implements IRecipeCategory<RecipePage> {
    private final RecipeType<RecipePage> type;
    private final Component title;
    private final int height;
    private final IDrawable icon;

    MachineRecipeCategory(RecipeCatalog catalog, ItemLike machine, IGuiHelper gui) {
        this.type = EnthalpyJeiPlugin.type(catalog);
        this.title = catalog.title(machine);
        this.height = PageLayout.height(catalog);
        this.icon = gui.createDrawableItemLike(machine);
    }

    @Override
    public RecipeType<RecipePage> getRecipeType() {
        return type;
    }

    @Override
    public Component getTitle() {
        return title;
    }

    @Override
    public int getWidth() {
        return PageLayout.WIDTH;
    }

    @Override
    public int getHeight() {
        return height;
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public ResourceLocation getRegistryName(RecipePage recipe) {
        return recipe.id();
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, RecipePage recipe, IFocusGroup focuses) {
        PageLayout.slots(recipe, (entry, x) -> {
            var role = switch (entry.role()) {
                case INPUT -> RecipeIngredientRole.INPUT;
                case CATALYST -> RecipeIngredientRole.CATALYST;
                case OUTPUT -> RecipeIngredientRole.OUTPUT;
            };
            var slot = builder.addSlot(role, x, PageLayout.SLOT_Y).setStandardSlotBackground();
            if (!entry.fluids().isEmpty()) {
                int capacity = entry.fluids().stream().mapToInt(FluidStack::getAmount).max().orElseThrow();
                slot.addIngredients(NeoForgeTypes.FLUID_STACK, entry.fluids()).setFluidRenderer(capacity, true, 16, 16);
                if (!entry.otherFluids().isEmpty()) {
                    // Keep every tagged alternative searchable without cycling unrelated textures over the water gauge.
                    builder.addInvisibleIngredients(role).addIngredients(NeoForgeTypes.FLUID_STACK, entry.otherFluids());
                }
            } else {
                slot.addItemStacks(entry.items());
            }
            if (entry.tooltip() != null) {
                slot.addRichTooltipCallback((view, tips) -> entry.tooltip().apply(view.getDisplayedItemStack().orElse(ItemStack.EMPTY))
                        .forEach(tips::add));
            }
        });
    }

    @Override
    public void draw(RecipePage recipe, IRecipeSlotsView slots, GuiGraphics graphics, double mouseX, double mouseY) {
        PageLayout.draw(recipe, graphics);
    }

    @Override
    public void getTooltip(ITooltipBuilder tooltip, RecipePage recipe, IRecipeSlotsView slots, double mouseX, double mouseY) {
        var line = PageLayout.shortenedLine(recipe, mouseX, mouseY);
        if (line != null) {
            tooltip.add(line);
        }
    }
}
