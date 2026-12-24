package dev.mekenthalpy.tests;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Other mods and Almost Unified find our materials through the common tags, and our recipes find theirs. */
@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class MaterialTagsTest {
    private static final Map<String, String> ENDINGS = Map.of("_ingot", "ingots", "_nugget", "nuggets", "_dust", "dusts", "_gear", "gears",
            "_plate", "plates", "_ore", "ores", "_block", "storage_blocks");
    private static final Map<String, String> STARTS = Map.of("raw_", "raw_materials", "clump_", "clumps", "shard_", "shards",
            "crystal_", "crystals", "dirty_dust_", "dirty_dusts");
    private static final Map<String, String> GEMS = Map.of("apatite", "apatite", "cinnabar", "cinnabar", "sulfur_crystal", "sulfur");
    private static final Set<String> FORMS = Stream.of(ENDINGS.values().stream(), STARTS.values().stream(), Stream.of("gems"))
            .flatMap(names -> names).collect(Collectors.toSet());
    /** Only this mod has it, and it has no other forms. */
    private static final Set<String> UNIQUE = Set.of("ancient_dust");
    /** This test pack tags it as a cinnabar ore. */
    private static final String STAND_IN_ORE = "minecraft:echo_shard";

    @GameTest(template = "phase2", batch = "materialTags")
    public static void everySharedMaterialHasItsCommonTags(GameTestHelper test) {
        var missing = new TreeSet<String>();
        int checked = 0;
        for (var item : BuiltInRegistries.ITEM) {
            var id = BuiltInRegistries.ITEM.getKey(item);
            if (!id.getNamespace().equals("mekenthalpy") || UNIQUE.contains(id.getPath())) continue;
            var expected = expectedTag(id.getPath());
            if (item instanceof BucketItem) expected = "buckets/" + id.getPath().replace("_bucket", "");
            if (expected == null) continue;
            checked++;
            var tags = commonTags(item);
            for (var tag : List.of(expected, expected.substring(0, expected.indexOf('/')))) {
                if (!tags.contains(tag)) missing.add(id.getPath() + " needs c:" + tag);
            }
        }
        test.assertTrue(checked > 130 && missing.isEmpty(), checked + " materials checked. " + missing);
        test.succeed();
    }

    /** Packing and unpacking keep the exact item, as Mekanism's own recipes do. */
    @GameTest(template = "phase2", batch = "materialTags")
    public static void recipesTakeSharedMaterialsByTag(GameTestHelper test) {
        var direct = new TreeSet<String>();
        var recipes = test.getLevel().getServer().getResourceManager().listResources("recipe", id -> id.getNamespace().equals("mekenthalpy"));
        recipes.forEach((file, resource) -> {
            JsonObject recipe;
            try (var reader = resource.openAsReader()) {
                recipe = JsonParser.parseReader(reader).getAsJsonObject();
            } catch (IOException e) {
                throw new IllegalStateException(file.toString(), e);
            }
            if (recipe.get("type").getAsString().equals("mekenthalpy:functional_storage")
                    || recipe.get("mold") instanceof JsonObject mold && mold.toString().matches(".*mekenthalpy:(un)?packing_.*")) return;
            var made = new TreeSet<String>();
            for (var key : List.of("result", "output", "primary")) {
                if (recipe.get(key) instanceof JsonObject stack && stack.has("id")) materials(stack.get("id").getAsString()).forEach(made::add);
            }
            for (var entry : recipe.entrySet()) {
                if (!Set.of("neoforge:conditions", "resume_only", "mekenthalpy:previous_material_fields").contains(entry.getKey())) {
                    findDirect(entry.getValue(), made, file.getPath(), direct);
                }
            }
        });
        test.assertTrue(recipes.size() > 1_000 && direct.isEmpty(), recipes.size() + " recipes checked. " + direct);
        test.succeed();
    }

    private static void findDirect(JsonElement element, Set<String> made, String file, Set<String> direct) {
        if (element.isJsonArray()) {
            element.getAsJsonArray().forEach(child -> findDirect(child, made, file, direct));
        } else if (element instanceof JsonObject object) {
            if (object.has("item") && !object.get("item").getAsString().equals(STAND_IN_ORE) && materials(object.get("item").getAsString()).anyMatch(material -> !made.contains(material))) {
                direct.add(object.get("item").getAsString() + " in " + file);
            }
            for (var key : object.keySet()) {
                if (!key.equals("subtracted")) findDirect(object.get(key), made, file, direct);
            }
        }
    }

    private static Stream<String> materials(String id) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).stream().flatMap(item -> commonTags(item).stream())
                .filter(tag -> tag.contains("/") && FORMS.contains(tag.substring(0, tag.indexOf('/'))))
                .map(tag -> tag.substring(tag.indexOf('/') + 1).replaceFirst("^raw_", ""));
    }

    private static Set<String> commonTags(Item item) {
        return item.builtInRegistryHolder().tags().map(tag -> tag.location()).filter(tag -> tag.getNamespace().equals("c"))
                .map(ResourceLocation::getPath).collect(Collectors.toSet());
    }

    private static String expectedTag(String path) {
        if (GEMS.containsKey(path)) return "gems/" + GEMS.get(path);
        for (var end : ENDINGS.entrySet()) {
            if (path.endsWith(end.getKey())) return end.getValue() + "/" + path.replace("deepslate_", "").replace(end.getKey(), "");
        }
        for (var start : STARTS.entrySet()) {
            if (path.startsWith(start.getKey())) return start.getValue() + "/" + path.replace(start.getKey(), "");
        }
        return null;
    }
}
