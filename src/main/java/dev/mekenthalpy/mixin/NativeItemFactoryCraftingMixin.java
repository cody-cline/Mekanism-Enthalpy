package dev.mekenthalpy.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import dev.mekenthalpy.upgrade.NativeItemFactoryCrafting;
import mekanism.common.recipe.upgrade.MekanismShapedRecipe;
import mekanism.common.recipe.upgrade.RecipeUpgradeData;
import mekanism.common.recipe.upgrade.RecipeUpgradeType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = MekanismShapedRecipe.class, remap = false)
abstract class NativeItemFactoryCraftingMixin {
    @ModifyExpressionValue(method = "assemble", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;copy()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack mekenthalpy$seedFactory(ItemStack output, CraftingInput input, @Share("factorySource") LocalRef<ItemStack> source) {
        if (input.width() == 3 && input.height() == 3) {
            var center = input.getItem(1, 1);
            if (NativeItemFactoryCrafting.isUpgrade(center, output)) {
                source.set(NativeItemFactoryCrafting.prepare(center, output) ? center : ItemStack.EMPTY);
            }
        }
        return output;
    }

    @WrapOperation(method = "assemble", at = @At(value = "INVOKE", target = "Lmekanism/common/recipe/upgrade/RecipeUpgradeData;getUpgradeData(Lmekanism/common/recipe/upgrade/RecipeUpgradeType;Lnet/minecraft/world/item/ItemStack;)Lmekanism/common/recipe/upgrade/RecipeUpgradeData;"))
    private RecipeUpgradeData<?> mekenthalpy$skipTransferredInventory(RecipeUpgradeType type, ItemStack stack, Operation<RecipeUpgradeData<?>> original,
                                                                      @Share("factorySource") LocalRef<ItemStack> source, @Share("itemsConsumed") LocalBooleanRef itemsConsumed) {
        if (type == RecipeUpgradeType.ITEM && stack == source.get() && !itemsConsumed.get()) {
            itemsConsumed.set(true);
            return null;
        }
        return original.call(type, stack);
    }

    @ModifyReturnValue(method = "assemble", at = @At("RETURN"))
    private ItemStack mekenthalpy$finishFactory(ItemStack output, CraftingInput input, @Share("factorySource") LocalRef<ItemStack> source) {
        var center = source.get();
        if (center == null) return NativeItemFactoryCrafting.finishMachine(input, output);
        return center.isEmpty() ? ItemStack.EMPTY : NativeItemFactoryCrafting.finish(input, center, output);
    }
}
