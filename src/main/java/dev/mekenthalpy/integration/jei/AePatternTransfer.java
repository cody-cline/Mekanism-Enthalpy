package dev.mekenthalpy.integration.jei;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.integration.viewer.RecipeCatalog;
import dev.mekenthalpy.integration.viewer.RecipePage;
import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.transfer.IRecipeTransferError;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandler;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandlerHelper;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

/** JEI processing templates for AE2's encoding terminal. No AE2 classes in the mod's linkage. */
final class AePatternTransfer implements IRecipeTransferHandler<AbstractContainerMenu, RecipePage> {
    private final RecipeCatalog catalog;
    private final IRecipeTransferHandlerHelper errors;
    private final Binding ae;

    private AePatternTransfer(RecipeCatalog catalog, IRecipeTransferHandlerHelper errors, Binding ae) {
        this.catalog = catalog;
        this.errors = errors;
        this.ae = ae;
    }

    static void register(IRecipeTransferRegistration registration) {
        Binding binding;
        try {
            binding = Binding.resolve();
        } catch (ReflectiveOperationException | LinkageError ex) {
            LogUtils.getLogger().warn("AE2 processing pattern transfer unavailable for this version", ex);
            return;
        }
        for (var catalog : List.of(RecipeCatalog.INDUCTION, RecipeCatalog.PULVERIZER, RecipeCatalog.ORGANIC,
                RecipeCatalog.TRANSPOSER,
                RecipeCatalog.ROCK_MELTER, RecipeCatalog.CENTRIFUGE, RecipeCatalog.PRESS,
                RecipeCatalog.CRYSTALLIZER, RecipeCatalog.BREWER)) {
            registration.addRecipeTransferHandler(new AePatternTransfer(catalog, registration.getTransferHelper(), binding),
                    EnthalpyJeiPlugin.type(catalog));
        }
    }

    @Override
    public Class<? extends AbstractContainerMenu> getContainerClass() {
        return ae.menu();
    }

    @Override
    public Optional<MenuType<AbstractContainerMenu>> getMenuType() {
        return Optional.empty();
    }

    @Override
    public RecipeType<RecipePage> getRecipeType() {
        return EnthalpyJeiPlugin.type(catalog);
    }

    @Nullable
    @Override
    public IRecipeTransferError transferRecipe(AbstractContainerMenu menu, RecipePage recipe, IRecipeSlotsView slots,
            Player player, boolean maxTransfer, boolean doTransfer) {
        if (!ae.menu().isInstance(menu)) return errors.createInternalError();
        List<RecipePage.Slot> inputs = new ArrayList<>();
        List<RecipePage.Slot> outputs = new ArrayList<>();
        ItemStack setup = ItemStack.EMPTY;
        boolean recoverSeed = false;
        for (var slot : recipe.slots()) {
            if (slot.patternUse() == RecipePage.PatternUse.SKIP) continue;
            if (slot.patternUse() == RecipePage.PatternUse.RECOVER_SEED) {
                if (slot.items().isEmpty()) return problem("unsupported");
                setup = slot.items().getFirst();
                recoverSeed = true;
            } else if (slot.patternUse() == RecipePage.PatternUse.SETUP) {
                if (!slot.items().isEmpty()) setup = slot.items().getFirst();
            } else if (slot.role() == RecipePage.Role.INPUT) {
                inputs.add(slot);
            } else if (slot.role() == RecipePage.Role.OUTPUT) {
                outputs.add(slot);
            }
        }
        // Keep one crystal in a cycling crystallizer and request the net gain. This avoids an
        // input dependency on the very same key that the CPU is attempting to craft.
        int recycle = 0;
        if (catalog == RecipeCatalog.CRYSTALLIZER && inputs.size() == 2 && !inputs.get(0).items().isEmpty()
                && !inputs.get(1).fluids().isEmpty() && !outputs.isEmpty() && outputs.getFirst().items().size() == 1) {
            var product = outputs.getFirst().items().getFirst();
            for (var seed : inputs.getFirst().items()) {
                if (ItemStack.isSameItemSameComponents(seed, product) && product.getCount() > seed.getCount()) {
                    setup = seed;
                    recycle = seed.getCount();
                    inputs.removeFirst();
                    break;
                }
            }
        }
        // Never ask a crafting CPU to wait for a chance-only drop or a returned input.
        outputs.removeIf(output -> inputs.stream().anyMatch(input -> sameKey(input, output)));
        if (outputs.isEmpty() || inputs.isEmpty()) return problem("no_output");
        try {
            if (inputs.size() > Array.getLength(ae.inputs().invoke(menu)) || outputs.size() > Array.getLength(ae.outputs().invoke(menu))) {
                return problem("size");
            }
            Component notice = setup.isEmpty() ? null : Component.translatable(
                    recycle > 0 ? "mekenthalpy.jei.ae_crystal" : recoverSeed ? "mekenthalpy.jei.ae_seed" : "mekenthalpy.jei.ae_setup",
                    setup.getHoverName(), setup.getCount());
            if (!doTransfer) return notice == null ? null : new SetupTip(notice);
            var in = new ArrayList<List<Object>>();
            for (var input : inputs) {
                var alternatives = new ArrayList<>();
                for (var item : input.items()) alternatives.add(ae.item().invoke(null, item));
                for (var fluid : input.fluids()) alternatives.add(ae.fluid().invoke(null, fluid));
                if (alternatives.isEmpty() || alternatives.contains(null)) return problem("unsupported");
                in.add(alternatives);
            }
            var out = new ArrayList<>();
            for (var output : outputs) {
                if (output.items().size() == 1) {
                    var item = output.items().getFirst();
                    out.add(ae.item().invoke(null, recycle == 0 ? item : item.copyWithCount(item.getCount() - recycle)));
                } else if (output.fluids().size() == 1) {
                    out.add(ae.fluid().invoke(null, output.fluids().getFirst()));
                } else {
                    return problem("unsupported");
                }
                recycle = 0;
            }
            if (out.contains(null)) return problem("unsupported");
            // AE2 selects available alternatives, changes mode and synchronizes its own ghost slots.
            // A shift click still encodes exactly one production batch.
            ae.encode().invoke(null, menu, in, out);
            if (notice != null) player.displayClientMessage(notice, true);
            return null;
        } catch (ReflectiveOperationException | LinkageError ex) {
            LogUtils.getLogger().warn("AE2 could not transfer processing recipe {}", recipe.id(), ex);
            return problem("unsupported");
        }
    }

    private static boolean sameKey(RecipePage.Slot input, RecipePage.Slot output) {
        for (var in : input.items()) {
            for (var out : output.items()) if (ItemStack.isSameItemSameComponents(in, out)) return true;
        }
        for (var in : input.fluids()) {
            for (var out : output.fluids()) if (FluidStack.isSameFluidSameComponents(in, out)) return true;
        }
        return false;
    }

    private IRecipeTransferError problem(String key) {
        return errors.createUserErrorWithTooltip(Component.translatable("mekenthalpy.jei.ae_" + key));
    }

    private record SetupTip(Component message) implements IRecipeTransferError {
        @Override
        public Type getType() {
            return Type.COSMETIC;
        }

        @Override
        public void getTooltip(ITooltipBuilder tooltip) {
            tooltip.add(message);
        }
    }

    private record Binding(Class<? extends AbstractContainerMenu> menu, Method item, Method fluid, Method inputs,
                           Method outputs, Method encode) {
        static Binding resolve() throws ReflectiveOperationException {
            var menu = Class.forName("appeng.menu.me.items.PatternEncodingTermMenu").asSubclass(AbstractContainerMenu.class);
            var stack = Class.forName("appeng.api.stacks.GenericStack");
            var helper = Class.forName("appeng.integration.modules.itemlists.EncodingHelper");
            return new Binding(menu, stack.getMethod("fromItemStack", ItemStack.class), stack.getMethod("fromFluidStack", FluidStack.class),
                    menu.getMethod("getProcessingInputSlots"), menu.getMethod("getProcessingOutputSlots"),
                    helper.getMethod("encodeProcessingRecipe", menu, List.class, List.class));
        }
    }
}
