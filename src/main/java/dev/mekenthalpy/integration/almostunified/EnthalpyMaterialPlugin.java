package dev.mekenthalpy.integration.almostunified;

import com.almostreliable.unified.api.plugin.AlmostUnifiedNeoPlugin;
import com.almostreliable.unified.api.plugin.AlmostUnifiedPlugin;
import com.almostreliable.unified.api.unification.recipe.RecipeJson;
import com.almostreliable.unified.api.unification.recipe.RecipeUnifier;
import com.almostreliable.unified.api.unification.recipe.RecipeUnifierRegistry;
import com.almostreliable.unified.api.unification.recipe.UnificationHelper;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.material.FunctionalAlloyBlock;
import dev.mekenthalpy.recipe.MaterialRecipeHistory;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;

@AlmostUnifiedNeoPlugin
public final class EnthalpyMaterialPlugin implements AlmostUnifiedPlugin {
    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, path);
    }

    @Override
    public ResourceLocation getPluginId() {
        return id("materials");
    }

    @Override
    public void registerRecipeUnifiers(RecipeUnifierRegistry registry) {
        RecipeUnifier solid = (helper, recipe) -> {
            var fields = new Fields(helper, recipe);
            fields.input("input", true);
            fields.input("reagent", false);
            fields.output(false, "primary");
            fields.output(false, "secondary");
            fields.output(false, "item_yields", "shared", "stack");
            fields.finish();
        };
        for (String type : List.of("pressing", "centrifuging", "crystallizing", "brewing")) {
            registry.registerForRecipeType(id(type), solid);
        }
        RecipeUnifier reclaiming = (helper, recipe) -> {
            var fields = new Fields(helper, recipe);
            fields.input("scrap", false);
            fields.input("flux", false);
            fields.input("additive", false);
            fields.output(true, "result");
            fields.output(false, "byproduct", "stack");
            fields.output(false, "mineral_yield", "tailings", "stack");
            fields.output(false, "mineral_yield", "extra_tailings", "stack");
            fields.finish();
        };
        registry.registerForRecipeType(id("metal_reclaiming"), reclaiming);
        registry.registerForRecipeType(id("dry_milling"), reclaiming);
        registry.registerForRecipeType(id("reclaiming_sawing"), (helper, recipe) -> {
            helper.unifyInputs(recipe, "input");
            helper.unifyOutputs(recipe, "main_output", "secondary_output");
        });
        // Both the centre material and the resulting block define the functional hand craft.
        registry.registerForRecipeType(id("functional_storage"), (helper, recipe) -> {});
    }

    private static final class Fields {
        private final UnificationHelper helper;
        private final RecipeJson recipe;
        private final JsonObject original;
        private final JsonObject oldAdapter;

        Fields(UnificationHelper helper, RecipeJson recipe) {
            this.helper = helper;
            this.recipe = recipe;
            JsonElement prior = recipe.getProperty(MaterialRecipeHistory.FIELD);
            var saved = prior instanceof JsonArray array && array.size() == 2 ? array : null;
            oldAdapter = saved != null && saved.get(0) instanceof JsonObject obj ? obj.deepCopy() : new JsonObject();
            original = saved != null && saved.get(1) instanceof JsonObject obj ? obj.deepCopy() : new JsonObject();
        }

        void input(String key, boolean previouslyUnified) {
            var value = recipe.getProperty(key);
            if (value == null) return;
            var before = value.deepCopy();
            if (helper.unifyInputs(recipe, key)) remember(key, before, previouslyUnified);
        }

        void output(boolean previouslyUnified, String key, String... path) {
            var root = recipe.getProperty(key);
            if (!(root instanceof JsonObject object)) return;
            JsonObject stack = object;
            for (String part : path) {
                if (!(stack.get(part) instanceof JsonObject child)) return;
                stack = child;
            }
            if (stack.get("id") == null || !stack.get("id").isJsonPrimitive()) return;
            var item = ResourceLocation.tryParse(stack.get("id").getAsString());
            if (item == null || BuiltInRegistries.ITEM.get(item) instanceof BlockItem block
                    && block.getBlock() instanceof FunctionalAlloyBlock) return;
            var before = root.deepCopy();
            if (helper.unifyOutputItem(stack)) remember(key, before, previouslyUnified);
        }

        private void remember(String key, JsonElement before, boolean previouslyUnified) {
            if (!original.has(key)) original.add(key, before);
            if (!previouslyUnified && !oldAdapter.has(key)) oldAdapter.add(key, before);
        }

        void finish() {
            if (original.isEmpty()) return;
            var snapshots = new JsonArray(2);
            snapshots.add(oldAdapter);
            snapshots.add(original);
            recipe.setProperty(MaterialRecipeHistory.FIELD, snapshots);
        }
    }
}
