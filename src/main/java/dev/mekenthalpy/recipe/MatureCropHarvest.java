package dev.mekenthalpy.recipe;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.GrowingPlantBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jetbrains.annotations.Nullable;

/** Read the loaded loot data without placing blocks, rolling random drops or firing global loot modifiers. */
final class MatureCropHarvest {
    private static final JsonArray EMPTY = new JsonArray();

    private MatureCropHarvest() {}

    private static final int UNIT = OrganicCatalystRecipe.UNIT;

    record Harvest(Item item, Optional<OrganicInfusingRecipe.Cultivation> cultivation) {
        Harvest(Item item) {
            this(item, Optional.empty());
        }

        static Harvest pair(Item main, Item second, int alternateChance) {
            var extra = new OrganicInfusingRecipe.Product(second.getDefaultInstance(), UNIT);
            return new Harvest(main, Optional.of(new OrganicInfusingRecipe.Cultivation(UNIT, Optional.empty(),
                    Optional.of(extra), alternateChance)));
        }

        static Harvest chance(Item main, int weight) {
            return new Harvest(main, Optional.of(new OrganicInfusingRecipe.Cultivation(weight, Optional.empty(), Optional.empty())));
        }
    }

    @Nullable
    static Item find(RegistryAccess access, Block plant, Item seed) {
        var result = resolve(access, plant, seed);
        return result == null || result.cultivation().isPresent() ? null : result.item();
    }

    @Nullable
    static Harvest resolve(RegistryAccess access, Block plant, Item seed) {
        var direct = inspect(access, plant, seed);
        if (direct != null || plant instanceof CropBlock) return direct;
        // Some berry plants switch to a different, unplaceable body at maturity.
        var id = BuiltInRegistries.BLOCK.getKey(plant);
        var target = plant instanceof GrowingPlantBlock ? id.withSuffix("_plant") : id.withPrefix("tall_");
        var body = BuiltInRegistries.BLOCK.getOptional(target).orElse(null);
        if (body != null && body.asItem() == Items.AIR && (body instanceof DoublePlantBlock || plant instanceof GrowingPlantBlock)) {
            var harvest = inspect(access, body, seed);
            if (harvest != null && harvest.item() == seed) return harvest;
        }
        // Some vines are picked by interaction rather than block loot. A berry-bearing vine
        // planted with its own edible berries uses the berries as its crop.
        if (plant instanceof GrowingPlantBlock && plant.asItem() == seed
                && plant.defaultBlockState().hasProperty(BlockStateProperties.BERRIES)
                && seed.components().has(net.minecraft.core.component.DataComponents.FOOD)) return new Harvest(seed);
        return null;
    }

    @Nullable
    private static Harvest inspect(RegistryAccess access, Block plant, Item seed) {
        BlockState mature = plant.defaultBlockState();
        if (plant instanceof CropBlock crop) {
            if (crop.getMaxAge() <= 0) return null;
            mature = crop.getStateForAge(crop.getMaxAge());
            if (mature.getBlock() != crop) {
                return mature.getBlock() instanceof FlowerBlock ? new Harvest(mature.getBlock().asItem()) : null;
            }
            if (!crop.isMaxAge(mature)) return null;
        } else if (plant.getStateDefinition().getProperty("age") instanceof IntegerProperty age) {
            int last = age.getPossibleValues().stream().mapToInt(Integer::intValue).max().orElse(0);
            if (last <= 0) return null;
            mature = mature.setValue(age, last);
        } else if (!mature.hasProperty(BlockStateProperties.BERRIES)) {
            return null;
        }
        if (mature.hasProperty(BlockStateProperties.BERRIES)) mature = mature.setValue(BlockStateProperties.BERRIES, true);
        if (plant.getStateDefinition().getProperty("double") instanceof BooleanProperty doubled) {
            mature = mature.setValue(doubled, true);
        }
        var loot = access.registryOrThrow(Registries.LOOT_TABLE).get(plant.getLootTable());
        if (loot == null || loot == LootTable.EMPTY) return null;
        var json = LootTable.DIRECT_CODEC.encodeStart(access.createSerializationContext(JsonOps.INSTANCE), loot)
                .result().orElse(null);
        if (json == null || !json.isJsonObject() || !simpleFunctions(json.getAsJsonObject())) return null;
        var pools = GsonHelper.getAsJsonArray(json.getAsJsonObject(), "pools", EMPTY);
        var harvest = inspectPools(pools, mature, seed);
        if (harvest == null && mature.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            harvest = inspectPools(pools, mature.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), seed);
        }
        return harvest;
    }

    @Nullable
    private static Harvest inspectPools(JsonArray pools, BlockState mature, Item seed) {
        Set<Item> results = new LinkedHashSet<>();
        boolean edibleSeed = false;
        Harvest choice = null;
        for (var element : pools) {
            var pool = element.getAsJsonObject();
            var entries = GsonHelper.getAsJsonArray(pool, "entries", EMPTY);
            if (entries.isEmpty() || !simpleFunctions(pool) || !unitRoll(pool)) continue;
            var when = matches(pool, mature);
            if (when == Condition.UNSUPPORTED || when == Condition.NO) continue;
            if (entries.size() != 1) {
                // Separate pools drop together; entries in a single pool are alternatives.
                if (when == Condition.MATURE) {
                    if (choice != null) return null;
                    choice = choice(entries, mature, seed);
                    if (choice == null) return null;
                }
                continue;
            }
            boolean stem = mature.getBlock() instanceof SugarCaneBlock || mature.getBlock() instanceof CactusBlock;
            var value = primary(entries.get(0).getAsJsonObject(), mature, when == Condition.MATURE || stem);
            if (value == seed) edibleSeed = true;
            else if (value != null && value != Items.AIR && !stem) results.add(value);
        }
        if (choice != null) return results.isEmpty() ? choice : null;
        if (results.isEmpty() && edibleSeed) return new Harvest(seed);
        if (results.size() == 1) return new Harvest(results.iterator().next());
        if (results.size() == 2) {
            var pair = results.iterator();
            return Harvest.pair(pair.next(), pair.next(), 0);
        }
        return null;
    }

    @Nullable
    private static Harvest choice(JsonArray entries, BlockState state, Item seed) {
        if (entries.size() != 2) return null;
        var first = entries.get(0).getAsJsonObject();
        var second = entries.get(1).getAsJsonObject();
        if (GsonHelper.getAsInt(first, "quality", 0) != 0 || GsonHelper.getAsInt(second, "quality", 0) != 0) return null;
        int a = GsonHelper.getAsInt(first, "weight", 1);
        int b = GsonHelper.getAsInt(second, "weight", 1);
        if (a <= 0 || b <= 0 || (long) b * UNIT % ((long) a + b) != 0) return null;
        int chance = (int) ((long) b * UNIT / ((long) a + b));
        Item left = primary(first, state, true);
        Item right = primary(second, state, true);
        if (left == null || right == null || left == Items.AIR || right == Items.AIR) return null;
        if (left == right) return new Harvest(left);
        // Returning the retained seed as an extra product would multiply it.
        if (left == seed) return Harvest.chance(right, chance);
        if (right == seed) return Harvest.chance(left, UNIT - chance);
        return Harvest.pair(left, right, chance);
    }

    private static boolean unitRoll(JsonObject pool) {
        var rolls = pool.get("rolls");
        return rolls != null && rolls.isJsonPrimitive() && rolls.getAsDouble() == 1;
    }

    private static boolean simpleFunctions(JsonObject owner) {
        for (var f : GsonHelper.getAsJsonArray(owner, "functions", EMPTY)) {
            var function = f.getAsJsonObject();
            switch (GsonHelper.getAsString(function, "function", "")) {
                case "minecraft:explosion_decay", "minecraft:apply_bonus" -> { }
                case "minecraft:set_count" -> {
                    // Infer the product, not the yield. Never turn a possibly empty roll into a guaranteed item.
                    var count = function.get("count");
                    if (count == null) return false;
                    if (count.isJsonPrimitive()) {
                        if (count.getAsDouble() < 1) return false;
                    } else if (!count.isJsonObject() || !GsonHelper.getAsString(count.getAsJsonObject(), "type", "").equals("minecraft:uniform")
                            || GsonHelper.getAsDouble(count.getAsJsonObject(), "min", 0) < 1) return false;
                }
                default -> { return false; }
            }
        }
        return true;
    }

    @Nullable
    private static Item primary(JsonObject entry, BlockState state, boolean mature) {
        var condition = matches(entry, state);
        if (condition == Condition.NO || condition == Condition.UNSUPPORTED || !simpleFunctions(entry)) return null;
        mature |= condition == Condition.MATURE;
        String type = GsonHelper.getAsString(entry, "type", "");
        if ("minecraft:alternatives".equals(type)) {
            for (var element : GsonHelper.getAsJsonArray(entry, "children", EMPTY)) {
                var child = element.getAsJsonObject();
                if (matches(child, state) != Condition.NO) return primary(child, state, mature);
            }
        } else if ("minecraft:item".equals(type)) {
            // Cocoa-like pods keep the same item but increase its count at maturity.
            if (!mature) {
                for (var f : GsonHelper.getAsJsonArray(entry, "functions", EMPTY)) {
                    var function = f.getAsJsonObject();
                    if ("minecraft:set_count".equals(GsonHelper.getAsString(function, "function", ""))
                            && matches(function, state) == Condition.MATURE && function.get("count").isJsonPrimitive()
                            && function.get("count").getAsDouble() > 1) mature = true;
                }
            }
            if (!mature) return null;
            var id = ResourceLocation.tryParse(GsonHelper.getAsString(entry, "name", ""));
            if (id != null) return BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        }
        return null;
    }

    private enum Condition { NO, YES, MATURE, UNSUPPORTED }

    private static Condition matches(JsonObject owner, BlockState state) {
        boolean mature = false;
        for (var element : GsonHelper.getAsJsonArray(owner, "conditions", EMPTY)) {
            var result = condition(element.getAsJsonObject(), state);
            if (result == Condition.NO || result == Condition.UNSUPPORTED) return result;
            mature |= result == Condition.MATURE;
        }
        return mature ? Condition.MATURE : Condition.YES;
    }

    private static Condition condition(JsonObject rule, BlockState state) {
        var type = GsonHelper.getAsString(rule, "condition", "");
        if (type.equals("minecraft:survives_explosion")) return Condition.YES;
        if (type.equals("minecraft:any_of")) {
            boolean unsupported = false;
            for (var term : GsonHelper.getAsJsonArray(rule, "terms", EMPTY)) {
                var result = condition(term.getAsJsonObject(), state);
                if (result == Condition.MATURE || result == Condition.YES) return result;
                unsupported |= result == Condition.UNSUPPORTED;
            }
            return unsupported ? Condition.UNSUPPORTED : Condition.NO;
        }
        if (type.equals("minecraft:inverted") && rule.has("term")) {
            return switch (condition(rule.getAsJsonObject("term"), state)) {
                case NO -> Condition.YES;
                case YES, MATURE -> Condition.NO;
                case UNSUPPORTED -> Condition.UNSUPPORTED;
            };
        }
        // A machine harvesting without a tool never meets a shears or enchantment requirement.
        if (type.equals("neoforge:can_item_perform_ability")) return Condition.NO;
        if (type.equals("minecraft:match_tool") && rule.has("predicate")) {
            var predicate = rule.getAsJsonObject("predicate");
            if (predicate.has("items")) return Condition.NO;
            if (predicate.has("predicates") && predicate.getAsJsonObject("predicates").has("minecraft:enchantments")) return Condition.NO;
        }
        boolean mature = false;
        if (!type.equals("minecraft:block_state_property")) return Condition.UNSUPPORTED;
        if (!BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals(GsonHelper.getAsString(rule, "block", ""))) {
            return Condition.NO;
        }
        if (!rule.has("properties")) return Condition.YES;
        for (var pair : rule.getAsJsonObject("properties").entrySet()) {
            var property = state.getBlock().getStateDefinition().getProperty(pair.getKey());
            if (property == null || !pair.getValue().isJsonPrimitive()) return Condition.UNSUPPORTED;
            if (!state.getValue(property).toString().equals(pair.getValue().getAsString())) return Condition.NO;
            if (property.getName().equals("age") || property == BlockStateProperties.BERRIES || property.getName().equals("double")
                    || property == BlockStateProperties.DOUBLE_BLOCK_HALF && state.hasProperty(BlockStateProperties.AGE_7)
                    && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) mature = true;
        }
        return mature ? Condition.MATURE : Condition.YES;
    }
}
