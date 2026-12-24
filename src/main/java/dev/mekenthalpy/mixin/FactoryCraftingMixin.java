package dev.mekenthalpy.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.machine.EnthalpyConfigurableTile;
import dev.mekenthalpy.machine.HigherFactories;
import dev.mekenthalpy.machine.InductionReclaimerTile;
import java.util.ArrayList;
import java.util.Collections;
import mekanism.common.attachments.containers.fluid.AttachedFluids;
import mekanism.common.attachments.containers.item.AttachedItems;
import mekanism.common.block.attribute.Attribute;
import mekanism.common.block.attribute.AttributeTier;
import mekanism.common.block.attribute.AttributeUpgradeable;
import mekanism.common.recipe.upgrade.MekanismShapedRecipe;
import mekanism.common.registries.MekanismDataComponents;
import mekanism.common.tier.FactoryTier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.level.block.EntityBlock;
import net.neoforged.neoforge.fluids.FluidStack;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = MekanismShapedRecipe.class, remap = false)
abstract class FactoryCraftingMixin {
    @WrapMethod(method = "assemble")
    private ItemStack mekenthalpy$upgradeCarriedFactory(CraftingInput input, HolderLookup.Provider registries, Operation<ItemStack> original) {
        ItemStack result = ((MekanismShapedRecipe) (Object) this).getResultItem(registries);
        if (input.width() != 3 || input.height() != 3 || !(result.getItem() instanceof BlockItem product)
                || !BuiltInRegistries.BLOCK.getKey(product.getBlock()).getNamespace().equals(Enthalpy.MOD_ID)) {
            return original.call(input, registries);
        }
        var destination = product.getBlock().defaultBlockState();
        var tier = Attribute.get(destination, AttributeTier.class);
        ItemStack source = input.getItem(1, 1);
        if (!(source.getItem() instanceof BlockItem previous)
                || !(product.getBlock() instanceof EntityBlock destinationBlock)) {
            return original.call(input, registries);
        }
        var base = previous.getBlock().defaultBlockState();
        var higher = HigherFactories.extension(product.getBlock());
        if (higher != null) {
            if (!higher.previous().equals(BuiltInRegistries.BLOCK.getKey(previous.getBlock()))) return ItemStack.EMPTY;
        } else {
            var upgrade = Attribute.get(base, AttributeUpgradeable.class);
            if (tier == null || !(tier.tier() instanceof FactoryTier factoryTier) || upgrade == null
                    || upgrade.upgradeResult(base, factoryTier.getBaseTier()).getBlock() != product.getBlock()) {
                return original.call(input, registries);
            }
        }
        if (source.isComponentsPatchEmpty()) {
            return result.copy();
        }
        if (result.getCount() != 1 || source.has(DataComponents.BLOCK_ENTITY_DATA)) {
            return ItemStack.EMPTY;
        }

        ItemStack output = result.copy();
        output.applyComponents(source.getComponentsPatch());
        var items = source.get(MekanismDataComponents.ATTACHED_ITEMS);
        var fluids = source.get(MekanismDataComponents.ATTACHED_FLUIDS);
        if (items == null && fluids == null) {
            return output;
        }
        // Mekanism only applies attachments whose sizes match the placed block's layout.
        if (!(destinationBlock.newBlockEntity(BlockPos.ZERO, destination) instanceof EnthalpyConfigurableTile layout)) {
            return ItemStack.EMPTY;
        }
        if (items != null) {
            if (!(previous.getBlock() instanceof EntityBlock sourceBlock)
                    || !(sourceBlock.newBlockEntity(BlockPos.ZERO, base) instanceof EnthalpyConfigurableTile previousLayout)) {
                return ItemStack.EMPTY;
            }
            int size = layout.getInventorySlots(null).size();
            var existing = items.containers();
            // Match the installer: the shared slots start after the old lanes, even when more
            // third-input slots are appended after the residue slot on the new tier.
            int firstMoved = previousLayout.upgradeTailStart();
            int offset = firstMoved < 0 ? 0 : layout.upgradeTailStart() - firstMoved;
            if (existing.size() > previousLayout.getInventorySlots(null).size() || offset < 0 || existing.size() + offset > size) {
                return ItemStack.EMPTY;
            }
            // Preserve the old layout marker until the first server tick can distribute the shared additive.
            if (previousLayout instanceof InductionReclaimerTile furnace && furnace.hasLegacySharedAdditive(items)) {
                size = existing.size() + offset;
            }
            var contents = new ArrayList<>(Collections.nCopies(size, ItemStack.EMPTY));
            for (int slot = 0; slot < existing.size(); slot++) {
                int target = slot < firstMoved ? slot : slot + offset;
                contents.set(target, existing.get(slot).copy());
            }
            output.set(MekanismDataComponents.ATTACHED_ITEMS, new AttachedItems(contents));
        }
        if (fluids != null) {
            int size = layout.getFluidTanks(null).size();
            if (fluids.size() > size) {
                return ItemStack.EMPTY;
            }
            var contents = new ArrayList<>(Collections.nCopies(size, FluidStack.EMPTY));
            for (int tank = 0; tank < fluids.size(); tank++) {
                contents.set(tank, fluids.containers().get(tank).copy());
            }
            output.set(MekanismDataComponents.ATTACHED_FLUIDS, new AttachedFluids(contents));
        }
        return output;
    }
}
