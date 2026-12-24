package dev.mekenthalpy.tests;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import dev.mekenthalpy.integration.mekanism.MekanismMachineSupport;
import dev.mekenthalpy.item.EnthalpyItems;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import mekanism.api.MekanismAPI;
import mekanism.api.inventory.IInventorySlot;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Every factory can be made, and a machine in use reaches every tier on the workbench and with the installers. */
@GameTestHolder("mekenthalpyboostqa")
@PrefixGameTestTemplate(false)
public final class FactoryUpgradeSweepTest {
    static final List<String> TIERS = List.of("basic", "advanced", "elite", "ultimate");

    @GameTest(template = "phase2", batch = "factorySweepUpgrade", timeoutTicks = 100)
    public static void filledMachinesReachEveryTierWithPartsAndContents(GameTestHelper test) {
        var yard = new FactorySweepTest.Yard(test);
        var player = InnovationEquipmentTest.player(test);
        var wrong = new ArrayList<String>();
        int steps = 0;
        try {
            for (var family : FactorySweepTest.JOBS.keySet()) {
                for (boolean crafted : new boolean[]{true, false}) {
                    var tile = yard.place(previous(test, 0, family));
                    FactorySweepTest.FULL.fit(test, tile);
                    AddonPowerTest.augment(test, tile, 0, EnthalpyItems.ENERGY_COIL_AUGMENT.toStack());
                    for (var tier : TIERS) {
                        var step = "%s %s %s".formatted(crafted ? "crafted" : "installed", tier, family);
                        fill(tile, family);
                        var parts = FactorySweepTest.parts(tile);
                        var before = stored(tile, family);
                        var pos = tile.getBlockPos();
                        var everything = everything(tile);
                        if (crafted) {
                            var product = craft(test, recipe(test, tier, family), NativeStorageHoldingTest.dismantle(test, tile));
                            if (product.isEmpty()) {
                                wrong.add(step + ": the workbench refuses the filled machine");
                                break;
                            }
                            tile = (TileEntityMekanism) NativeStorageHoldingTest.place(test, player, pos, product);
                        } else {
                            tile = install(test, player, tile, TIERS.indexOf(tier));
                        }
                        steps++;
                        if (!FactorySweepTest.name(tile.getBlockState().getBlock()).endsWith(":" + tier + "_" + family + "_factory"))
                            wrong.add(step + " became " + tile.getBlockState());
                        if (!FactorySweepTest.parts(tile).equals(parts)) wrong.add(step + ": parts " + parts + " became " + FactorySweepTest.parts(tile));
                        if (!everything(tile).equals(everything)) wrong.add(step + ": " + everything + " became " + everything(tile));
                        // Mekanism's own recipe fills the slots anew and may put things into other lanes.
                        if (crafted && !FactorySweepTest.name(tile.getBlockState().getBlock()).startsWith("mekenthalpy:")) {
                            tile.getInventorySlots(null).forEach(IInventorySlot::setEmpty);
                            FactorySweepTest.FULL.fit(test, tile);
                            continue;
                        }
                        var after = stored(tile, family);
                        for (int i = 0; i < before.size(); i++) {
                            // New lanes start empty.
                            if (!Arrays.equals(Arrays.copyOf(before.get(i), after.get(i).length), after.get(i)))
                                wrong.add("%s: place %d had %s and now has %s".formatted(step, i, Arrays.toString(before.get(i)), Arrays.toString(after.get(i))));
                        }
                        // Parts for the new lanes.
                        FactorySweepTest.FULL.fit(test, tile);
                    }
                }
            }
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
            wrong.addAll(yard.loose());
            yard.clear();
        }
        FactorySweepTest.finish(test, "UPGRADE", steps, wrong);
    }

    /** The machine that the recipe of this tier starts from. */
    static Block previous(GameTestHelper test, int tier, String family) {
        return ((BlockItem) recipe(test, TIERS.get(tier), family).value().getIngredients().get(4).getItems()[0].getItem()).getBlock();
    }

    static TileEntityMekanism install(GameTestHelper test, Player player, TileEntityMekanism tile, int tier) {
        var installer = List.of(MekanismItems.BASIC_TIER_INSTALLER, MekanismItems.ADVANCED_TIER_INSTALLER,
                MekanismItems.ELITE_TIER_INSTALLER, MekanismItems.ULTIMATE_TIER_INSTALLER).get(tier);
        return (TileEntityMekanism) NativeStorageHoldingTest.upgrade(test, player, tile.getBlockPos(), installer.asStack());
    }

    /** One portion in the first lane, two in the second and so on, and a full battery. */
    private static void fill(TileEntityMekanism tile, String family) {
        var job = FactorySweepTest.JOBS.get(family);
        for (var flows : List.of(job.inputs(), job.outputs())) {
            for (var flow : flows) {
                var places = flow.places().apply(tile);
                for (int lane = 0; lane < places.size(); lane++) {
                    long wanted = FactorySweepTest.dose(flow.dose()) * (lane + 1);
                    FactorySweepTest.add(places.get(lane), flow.dose(), wanted - FactorySweepTest.amount(places.get(lane), flow.dose()));
                }
            }
        }
        var energy = MekanismMachineSupport.energy(tile);
        energy.setEnergy(energy.getMaxEnergy());
    }

    /** How much there is of each thing, wherever it is. */
    private static Map<String, Long> everything(TileEntityMekanism tile) {
        var all = new TreeMap<String, Long>();
        tile.getInventorySlots(null).forEach(slot -> all.merge(slot.getStack().copyWithCount(1).toString(), (long) slot.getCount(), Long::sum));
        tile.getFluidTanks(null).forEach(tank -> all.merge(tank.getFluid().getFluid().toString(), (long) tank.getFluidAmount(), Long::sum));
        tile.getChemicalTanks(null).forEach(tank -> all.merge(tank.getType().toString(), tank.getStored(), Long::sum));
        all.values().removeIf(amount -> amount == 0);
        all.put("energy", MekanismMachineSupport.energy(tile).getEnergy());
        return all;
    }

    private static List<long[]> stored(TileEntityMekanism tile, String family) {
        var job = FactorySweepTest.JOBS.get(family);
        var stored = new ArrayList<long[]>();
        for (var flows : List.of(job.inputs(), job.outputs())) {
            for (var flow : flows) {
                stored.add(flow.places().apply(tile).stream().mapToLong(place -> FactorySweepTest.amount(place, flow.dose())).toArray());
            }
        }
        stored.add(new long[]{MekanismMachineSupport.energy(tile).getEnergy()});
        return stored;
    }

    private static RecipeHolder<?> recipe(GameTestHelper test, String tier, String family) {
        var found = test.getLevel().getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING).stream()
                .filter(holder -> holder.id().getPath().equals("factory/" + tier + "/" + family)).toList();
        test.assertTrue(found.size() == 1, "There must be one recipe for the " + tier + " " + family + " factory: " + found);
        return found.getFirst();
    }

    private static ItemStack craft(GameTestHelper test, RecipeHolder<?> recipe, ItemStack machine) {
        var items = new ArrayList<>(recipe.value().getIngredients().stream().map(ingredient -> ingredient.getItems()[0].copy()).toList());
        items.set(4, machine);
        var grid = CraftingInput.of(3, 3, items);
        var level = test.getLevel();
        var found = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level).orElse(null);
        return found == null || !found.id().equals(recipe.id()) ? ItemStack.EMPTY : found.value().assemble(grid, level.registryAccess());
    }

    /** What a recipe uses up, each with its alternatives, and what it makes. Fluids are taken for granted. */
    private record Making(List<Set<String>> needs, Set<String> products) {
    }

    @GameTest(template = "phase2", batch = "factorySweepObtain", timeoutTicks = 100)
    public static void everyFactoryCanBeMadeFromOresAndVanillaItems(GameTestHelper test) {
        var level = test.getLevel();
        var have = new HashSet<String>();
        for (var item : BuiltInRegistries.ITEM) {
            var id = BuiltInRegistries.ITEM.getKey(item);
            var tags = item.builtInRegistryHolder().tags().map(tag -> tag.location().toString()).toList();
            if (id.getNamespace().equals("minecraft") || tags.contains("c:ores") || tags.contains("c:raw_materials")) have.add(id.toString());
        }
        var makings = new ArrayList<Making>();
        for (var holder : level.getRecipeManager().getRecipes()) {
            Recipe.CODEC.encodeStart(level.registryAccess().createSerializationContext(JsonOps.INSTANCE), holder.value()).result().ifPresent(json -> {
                var making = new Making(new ArrayList<>(), new HashSet<>());
                read(json, making);
                var type = ResourceLocation.parse(json.getAsJsonObject().get("type").getAsString());
                var family = type.getPath().replace("metallurgic_", "");
                if (FactorySweepTest.JOBS.containsKey(family) && recipe(test, "basic", family).id().getNamespace().equals(type.getNamespace())) {
                    making.needs.add(Set.of(FactorySweepTest.name(previous(test, 0, family))));
                }
                makings.add(making);
            });
        }
        while (makings.removeIf(making -> making.needs.stream().allMatch(need -> need.stream().anyMatch(have::contains)) && have.addAll(making.products))) {
        }
        var missing = FactorySweepTest.factories(test).stream().map(FactorySweepTest::name).filter(name -> !have.contains(name)).toList();
        LogUtils.getLogger().info("MKE_FACTORY_OBTAIN_DONE {} things can be made, factories that can't: {}", have.size(), missing);
        for (var name : missing) {
            makings.stream().filter(making -> making.products.contains(name)).forEach(making -> LogUtils.getLogger().info("MKE_FACTORY_OBTAIN {} lacks {}",
                    name, making.needs.stream().filter(need -> need.stream().noneMatch(have::contains)).toList()));
        }
        test.assertTrue(missing.isEmpty(), "No way to make " + missing);
        test.succeed();
    }

    private static void read(JsonElement json, Making making) {
        if (json.isJsonArray()) {
            json.getAsJsonArray().forEach(element -> read(element, making));
        } else if (json.isJsonObject()) {
            var object = json.getAsJsonObject();
            if (object.get("id") != null) making.products.add((object.has("amount") ? "~" : "") + object.get("id").getAsString());
            var options = options(object);
            if (options != null) {
                making.needs.add(options);
                return;
            }
            for (var entry : object.entrySet()) {
                // A list of ingredients is needed as a whole, any other list names alternatives.
                if (entry.getValue().isJsonArray() && !entry.getKey().equals("ingredients") && alternatives(entry.getValue()) != null) making.needs.add(alternatives(entry.getValue()));
                else read(entry.getValue(), making);
            }
        }
    }

    private static Set<String> alternatives(JsonElement json) {
        var all = new HashSet<String>();
        for (var element : json.getAsJsonArray()) {
            var options = element.isJsonObject() ? options(element.getAsJsonObject()) : null;
            if (options == null) return null;
            all.addAll(options);
        }
        return all.isEmpty() ? null : all;
    }

    /** The items or chemicals that fit this ingredient, or null if this isn't one. */
    private static Set<String> options(JsonObject json) {
        if (json.has("children")) return alternatives(json.get("children"));
        if (json.has("item")) return json.get("item").isJsonPrimitive() ? Set.of(json.get("item").getAsString()) : null;
        if (json.has("chemical")) return json.get("chemical").isJsonPrimitive() ? Set.of("~" + json.get("chemical").getAsString()) : null;
        if (!json.has("tag")) return null;
        var tag = ResourceLocation.parse(json.get("tag").getAsString());
        var chemicals = members(MekanismAPI.CHEMICAL_REGISTRY, tag);
        if (!json.has("amount")) return members(BuiltInRegistries.ITEM, tag);
        if (chemicals.isEmpty()) return null;
        var options = new HashSet<String>();
        chemicals.forEach(id -> options.add("~" + id));
        return options;
    }

    private static <T> Set<String> members(Registry<T> registry, ResourceLocation tag) {
        var members = new HashSet<String>();
        registry.getTagOrEmpty(TagKey.create(registry.key(), tag)).forEach(holder -> members.add(holder.getRegisteredName()));
        return members;
    }
}
