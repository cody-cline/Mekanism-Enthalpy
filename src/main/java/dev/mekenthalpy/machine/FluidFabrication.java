package dev.mekenthalpy.machine;

import java.util.List;
import mekanism.common.attachments.FormulaAttachment;
import mekanism.common.content.assemblicator.RecipeFormula;
import mekanism.common.inventory.slot.BasicInventorySlot;
import mekanism.common.registries.MekanismDataComponents;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MobBucketItem;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidType;

/** Read a MEK formula as a pattern only. Every occupied grid cell must be paid for. */
final class FluidFabrication {
    record Plan(int[] used, int amount, ItemStack result, ItemStack returns) {}

    static Plan plan(ServerLevel level, ItemStack card, List<BasicInventorySlot> stock, FluidStack tank) {
        var template = card.getOrDefault(MekanismDataComponents.FORMULA_HOLDER, FormulaAttachment.EMPTY);
        if (template.isEmpty() || template.invalid()) return null;
        var formula = RecipeFormula.create(level, template);
        if (!formula.valid() || formula.recipe() == null) return null;
        var recipe = formula.recipe().value();
        if (recipe.isSpecial() || !(recipe instanceof ShapedRecipe || recipe instanceof ShapelessRecipe)) return null;
        var grid = formula.craftingInput().input();
        var paid = NonNullList.withSize(grid.size(), ItemStack.EMPTY);
        boolean[] synthetic = new boolean[grid.size()];
        int[] used = new int[stock.size()];
        int amount = 0;
        for (int i = 0; i < grid.size(); i++) {
            var sample = grid.getItem(i);
            if (sample.isEmpty()) continue;
            if (tank.getAmount() - amount >= FluidType.BUCKET_VOLUME && tank.getComponentsPatch().isEmpty()
                  && sample.getComponentsPatch().isEmpty() && sample.is(tank.getFluid().getBucket())
                  && !(sample.getItem() instanceof MobBucketItem)
                  && (sample.getItem() instanceof BucketItem || sample.is(Items.MILK_BUCKET))) {
                amount += FluidType.BUCKET_VOLUME;
                synthetic[i] = true;
                paid.set(i, sample.copyWithCount(1));
                continue;
            }
            for (int k = 0; k < stock.size(); k++) {
                var stack = stock.get(k).getStack();
                if (used[k] < stack.getCount() && ItemStack.isSameItemSameComponents(sample, stack)) {
                    used[k]++;
                    paid.set(i, stack.copyWithCount(1));
                    break;
                }
            }
            if (paid.get(i).isEmpty()) return null;
        }
        var craft = CraftingInput.of(grid.width(), grid.height(), paid);
        if (!recipe.matches(craft, level)) return null;
        var result = recipe.assemble(craft, level.registryAccess());
        if (result.isEmpty() || result.getCount() > result.getMaxStackSize()) return null;
        var remains = recipe.getRemainingItems(craft);
        ItemStack returns = ItemStack.EMPTY;
        for (int i = 0; i < remains.size(); i++) {
            var stack = remains.get(i);
            if (synthetic[i]) {
                if (!stack.is(Items.BUCKET) || stack.getCount() != 1) return null;
            } else if (!stack.isEmpty()) {
                if (returns.isEmpty()) returns = stack.copy();
                else if (ItemStack.isSameItemSameComponents(returns, stack)) returns.grow(stack.getCount());
                else return null;
                if (returns.getCount() > returns.getMaxStackSize()) return null;
            }
        }
        return new Plan(used, amount, result, returns);
    }

    private FluidFabrication() {}
}
