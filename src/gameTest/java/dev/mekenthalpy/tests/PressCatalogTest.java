package dev.mekenthalpy.tests;

import dev.mekenthalpy.fluid.EnthalpyFluids;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.item.innovation.InnovationItems;
import dev.mekenthalpy.machine.SolidProcessorBlocks.Variant;
import dev.mekenthalpy.machine.SolidProcessorTile;
import dev.mekenthalpy.recipe.AdaptivePressingRecipes;
import dev.mekenthalpy.recipe.SolidProcessingRecipe;
import dev.mekenthalpy.recipe.SolidProcessingRecipe.Kind;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import mekanism.api.RelativeSide;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismItems;
import mekanism.common.recipe.MekanismRecipeType;
import mekanism.common.tile.TileEntityFluidTank;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class PressCatalogTest {
    private static final String FRACTION = "mekenthalpy_device_experience_hundredths";

    @GameTest(template = "phase2", batch = "foundationParts", timeoutTicks = 155)
    public static void nativeTinLeadAndBronzeSupplyFourPressedPartsAndTwoToolAssemblies(GameTestHelper test) {
        var parts = List.of("tin_gear", "lead_plate", "lead_gear", "bronze_plate");
        var machines = new ArrayList<SolidProcessorTile>();
        var area = origin(test, 349);
        for (var part : parts) {
            var metal = part.substring(0, part.indexOf('_'));
            boolean gear = part.endsWith("_gear");
            var press = place(test, grid(area, machines.size()), Variant.PRESS);
            var ingot = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("mekanism:ingot_" + metal)).orElseThrow();
            put(test, press, RelativeSide.LEFT, 0, new ItemStack(ingot, gear ? 4 : 1));
            if (gear) put(test, press, RelativeSide.RIGHT, 0, EnthalpyItems.GEAR_DIE.toStack());
            press.energy().setEnergy(6_000);
            machines.add(press);
        }
        test.runAfterDelay(124, () -> {
            var outputs = new ArrayList<ItemStack>();
            for (int i = 0; i < machines.size(); i++) {
                var press = machines.get(i);
                var part = parts.get(i);
                boolean plate = part.endsWith("_plate");
                var id = part.equals("lead_plate") && ModList.get().isLoaded("immersiveengineering")
                        ? ResourceLocation.parse("immersiveengineering:plate_lead") : id(part);
                var output = port(test, press, RelativeSide.FRONT).extractItem(0, 64, false);
                test.assertTrue(output.getCount() == 1 && BuiltInRegistries.ITEM.getKey(output.getItem()).equals(id)
                                && port(test, press, RelativeSide.LEFT).getStackInSlot(0).isEmpty()
                                && (plate ? mold(press).isEmpty() : mold(press).is(EnthalpyItems.GEAR_DIE.get()))
                                && press.energy().getEnergy() == 0,
                        "Each active recipe must consume its native material and energy, produce one part and retain the die: " + id);
                outputs.add(output);
            }
            var empty = ItemStack.EMPTY;
            var ironPlate = EnthalpyItems.IRON_PLATE.toStack();
            var copper = new ItemStack(Items.COPPER_INGOT);
            var drillHead = craft(test, List.of(empty, ironPlate, empty, ironPlate, copper, ironPlate, empty, ironPlate, empty));
            var sawBlade = craft(test, List.of(ironPlate, ironPlate, empty, ironPlate, copper, ironPlate, empty, ironPlate, ironPlate));
            test.assertTrue(drillHead.is(InnovationItems.DRILL_HEAD.get()) && sawBlade.is(InnovationItems.SAW_BLADE.get()),
                    "Both working heads must use the real plate and copper ingredients");
            var circuit = new ItemStack(MekanismItems.BASIC_CONTROL_CIRCUIT.get());
            var battery = new ItemStack(MekanismItems.ENERGY_TABLET.get());
            var casing = new ItemStack(MekanismBlocks.STEEL_CASING.get());
            var tinGear = outputs.getFirst();
            var bronzePlate = outputs.getLast();
            var drill = craft(test, List.of(empty, drillHead, circuit, bronzePlate, battery, casing, empty, tinGear, empty));
            var saw = craft(test, List.of(empty, circuit, sawBlade, casing, battery, bronzePlate, empty, tinGear, empty));
            test.assertTrue(drill.is(InnovationItems.DRILL.get()) && saw.is(InnovationItems.SAW.get())
                            && drill.getCapability(Capabilities.EnergyStorage.ITEM).getMaxEnergyStored() == 50_000
                            && saw.getCapability(Capabilities.EnergyStorage.ITEM).getMaxEnergyStored() == 50_000,
                    "The assembled parts must produce the existing chargeable tools");
            test.succeed();
        });
    }

    private static ItemStack craft(GameTestHelper test, List<ItemStack> grid) {
        var level = test.getLevel();
        var input = CraftingInput.of(3, 3, grid);
        return level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow().value()
                .assemble(input, level.registryAccess());
    }

    @GameTest(template = "phase2", batch = "foundationParts", timeoutTicks = 155)
    public static void threeVanillaGemGearsWorkAtThePressAndInTools(GameTestHelper test) {
        var inputs = List.of(Items.DIAMOND, Items.EMERALD, Items.LAPIS_LAZULI);
        var gears = List.of("diamond_gear", "emerald_gear", "lapis_gear");
        var presses = new ArrayList<SolidProcessorTile>();
        var empty = ItemStack.EMPTY;
        var ironNugget = new ItemStack(Items.IRON_NUGGET);
        var origin = origin(test, 363);
        for (int i = 0; i < inputs.size(); i++) {
            var gem = new ItemStack(inputs.get(i));
            var gearId = id(gears.get(i));
            var crafted = craft(test, List.of(empty, gem, empty, gem, ironNugget, gem, empty, gem, empty));
            test.assertTrue(BuiltInRegistries.ITEM.getKey(crafted.getItem()).equals(gearId), "Workbench gem gear: " + gearId);
            var press = place(test, grid(origin, i), Variant.PRESS);
            put(test, press, RelativeSide.LEFT, 0, gem.copyWithCount(4));
            put(test, press, RelativeSide.RIGHT, 0, EnthalpyItems.GEAR_DIE.toStack());
            press.energy().setEnergy(6_000);
            presses.add(press);
        }
        test.runAfterDelay(125, () -> {
            var products = new ArrayList<ItemStack>();
            for (int i = 0; i < presses.size(); i++) {
                var press = presses.get(i);
                var gear = port(test, press, RelativeSide.FRONT).extractItem(0, 64, false);
                test.assertTrue(gear.getCount() == 1 && BuiltInRegistries.ITEM.getKey(gear.getItem()).equals(id(gears.get(i)))
                                && port(test, press, RelativeSide.LEFT).getStackInSlot(0).isEmpty()
                                && mold(press).is(EnthalpyItems.GEAR_DIE.get()) && press.energy().getEnergy() == 0,
                        "Press exactly four gems, preserve the die and settle one tagged gear");
                products.add(gear);
            }
            var invar = new ItemStack(BuiltInRegistries.ITEM.getOptional(id("invar_plate")).orElseThrow());
            test.assertTrue(craft(test, List.of(empty, invar, empty, invar, products.getFirst(), invar, empty, invar, empty))
                    .is(EnthalpyItems.GEAR_DIE.get()), "The pressed diamond gear must work in the die assembly");
            var gold = new ItemStack(Items.GOLD_INGOT);
            var pane = new ItemStack(Items.GLASS_PANE);
            var control = new ItemStack(MekanismItems.BASIC_CONTROL_CIRCUIT.get());
            var condenser = craft(test, List.of(gold, products.get(2), gold, pane, new ItemStack(Items.EXPERIENCE_BOTTLE),
                    pane, gold, control, gold));
            test.assertTrue(BuiltInRegistries.ITEM.getKey(condenser.getItem()).equals(id("insightful_condenser")),
                    "The pressed lapis gear must work in the experience condenser");
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "pressPackagingCatalog", timeoutTicks = 90)
    public static void everyPackingRuleReturnsExactlyItsOriginalQuantity(GameTestHelper test) {
        var manager = test.getLevel().getRecipeManager();
        var packing = manager.getAllRecipesFor(Kind.PRESSING.type()).stream()
                .filter(holder -> holder.id().getPath().startsWith("pressing/catalog/pack/") && !holder.value().resumeOnly()).toList();
        test.assertTrue(packing.size() == 47, "All 47 original compression directions must load");
        var area = origin(test, 339);
        var pairs = new ArrayList<Pair>();
        for (int i = 0; i < packing.size(); i++) {
            var recipe = packing.get(i);
            var suffix = recipe.id().getPath().substring("pressing/catalog/pack/".length());
            var unpack = (SolidProcessingRecipe) manager.byKey(id("pressing/catalog/unpack/" + suffix)).orElseThrow().value();
            int amount = recipe.value().input().count();
            test.assertTrue(amount == 4 || amount == 9, "Packed feed must correspond with one original die");
            var expected = new ItemStack(amount == 4 ? EnthalpyItems.PACKING_2X2_DIE.get() : EnthalpyItems.PACKING_3X3_DIE.get());
            var machine = place(test, grid(area, i), Variant.PRESS);
            put(test, machine, RelativeSide.LEFT, 0, recipe.value().input().getItems()[0].copyWithCount(amount));
            put(test, machine, RelativeSide.RIGHT, 0, expected);
            machine.energy().setEnergy(400);
            pairs.add(new Pair(machine, recipe, unpack));
        }
        test.runAfterDelay(24, () -> {
            for (var pair : pairs) {
                var machine = pair.machine();
                var box = port(test, machine, RelativeSide.FRONT).extractItem(0, 64, false);
                test.assertTrue(ItemStack.matches(box, pair.pack().value().primary()) && machine.energy().getEnergy() == 0
                                && pair.pack().value().mold().orElseThrow().test(mold(machine)),
                        "Packing must pay 400 J and keep the die for " + pair.pack().id());
                put(test, machine, RelativeSide.LEFT, 0, box);
                machine.getInventorySlots(null).get(3).setStack(EnthalpyItems.UNPACKING_DIE.toStack());
                machine.energy().setEnergy(400);
            }
            test.runAfterDelay(24, () -> {
                for (var pair : pairs) {
                    var machine = pair.machine();
                    var loose = port(test, machine, RelativeSide.FRONT).extractItem(0, 64, false);
                    test.assertTrue(ItemStack.matches(loose, pair.unpack().primary()) && pair.pack().value().input().ingredient().test(loose)
                                    && loose.getCount() == pair.pack().value().input().count()
                                    && port(test, machine, RelativeSide.LEFT).getStackInSlot(0).isEmpty()
                                    && machine.energy().getEnergy() == 0 && mold(machine).is(EnthalpyItems.UNPACKING_DIE.get()),
                            "The round trip must conserve every original material for " + pair.pack().id());
                }
                test.succeed();
            });
        });
    }

    @GameTest(template = "phase2", batch = "mekanismMaterialIntegration", timeoutTicks = 98)
    public static void everyMekanismPackMatchesNativeQuantitiesAndKeepsItsPaidProgress(GameTestHelper test) {
        verifyNativePacking(test, "integration/mekanism/press/", 12, 335);
    }

    @GameTest(templateNamespace = "mekenthalpycreateqa", template = "phase2", batch = "createIndustryIntegration", timeoutTicks = 98)
    public static void everyCreatePackMatchesNativeQuantitiesAndKeepsItsPaidProgress(GameTestHelper test) {
        String folder = "integration/create/press/";
        if (!ModList.get().isLoaded("create")) {
            test.assertTrue(test.getLevel().getRecipeManager().getAllRecipesFor(Kind.PRESSING.type()).stream()
                            .noneMatch(entry -> entry.id().getPath().startsWith(folder)),
                    "Create packaging must stay disabled without its actual metal registry");
            test.succeed();
            return;
        }
        verifyNativePacking(test, folder, 5, 331);
    }

    @GameTest(templateNamespace = "mekenthalpycreateqa", template = "phase2", batch = "immersiveMaterialIntegration", timeoutTicks = 98)
    public static void everyImmersivePackMatchesNativeQuantitiesAndKeepsItsPaidProgress(GameTestHelper test) {
        String folder = "integration/immersiveengineering/press/";
        if (!ModList.get().isLoaded("immersiveengineering")) {
            test.assertTrue(test.getLevel().getRecipeManager().getAllRecipesFor(Kind.PRESSING.type()).stream()
                            .noneMatch(entry -> entry.id().getPath().startsWith(folder)),
                    "The optional plates and storage recipes must stay disabled");
            test.succeed();
            return;
        }
        verifyNativePacking(test, folder, 6, 327);
    }

    @GameTest(templateNamespace = "mekenthalpycreateqa", template = "phase2", batch = "quarkPressing", timeoutTicks = 98)
    public static void everyQuarkPackageMatchesNativeCraftingAndKeepsPaidProgress(GameTestHelper test) {
        String folder = "integration/quark/press/";
        if (!ModList.get().isLoaded("quark")) {
            test.assertTrue(test.getLevel().getRecipeManager().getAllRecipesFor(Kind.PRESSING.type()).stream()
                            .noneMatch(entry -> entry.id().getPath().startsWith(folder)),
                    "Quark packing must stay disabled without its registry");
            test.succeed();
            return;
        }
        verifyNativePacking(test, folder, 9, 324);
    }

    @GameTest(templateNamespace = "mekenthalpycreateqa", template = "phase2", batch = "quarkPressing", timeoutTicks = 95)
    public static void craftableNetherWartBlocksCannotReturnMoreThanTheirMaterials(GameTestHelper test) {
        var level = test.getLevel();
        var manager = level.getRecipeManager();
        boolean quark = ModList.get().isLoaded("quark");
        var wart = new ItemStack(Items.NETHER_WART);
        var block = new ItemStack(Items.NETHER_WART_BLOCK);
        int amount = quark ? 4 : 9;
        int size = quark ? 2 : 3;
        var grid = CraftingInput.of(size, size, Collections.nCopies(amount, wart));
        var craft = manager.getRecipeFor(RecipeType.CRAFTING, grid, level).orElseThrow().value();
        test.assertTrue(ItemStack.matches(craft.assemble(grid, level.registryAccess()), block),
                "A real crafting table must produce a wart block from the provider's actual dose");

        var origin = origin(test, 322);
        var fresh = place(test, origin, Variant.PRESS);
        put(test, fresh, RelativeSide.LEFT, 0, block.copyWithCount(2));
        put(test, fresh, RelativeSide.RIGHT, 0, EnthalpyItems.UNPACKING_DIE.toStack());
        fresh.energy().setEnergy(800);
        var legacy = place(test, origin.east(2), Variant.PRESS);
        put(test, legacy, RelativeSide.LEFT, 0, block.copyWithCount(2));
        put(test, legacy, RelativeSide.RIGHT, 0, EnthalpyItems.UNPACKING_DIE.toStack());
        var snapshot = legacy.saveWithFullMetadata(level.registryAccess());
        String work = """
                {recipe:"mekenthalpy:pressing/catalog/unpack/nether_wart",
                 signature:'{energy_per_tick:20,input:{count:1,item:"minecraft:nether_wart_block"},mold:{item:"mekenthalpy:unpacking_die"},primary:{count:9,id:"minecraft:nether_wart"},ticks:20}',
                 lines:[{progress:5,duration:20,fee:20L}]}
                """;
        try {
            snapshot.put("mekenthalpy_solid_processing_work", net.minecraft.nbt.TagParser.parseTag(work));
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException error) {
            throw new IllegalStateException(error);
        }
        var restored = (SolidProcessorTile) BlockEntity.loadStatic(legacy.getBlockPos(), legacy.getBlockState(), snapshot,
                level.registryAccess());
        level.setBlockEntity(restored);
        restored.energy().setEnergy(700);
        test.runAfterDelay(49, () -> {
            test.assertTrue(ItemStack.matches(port(test, fresh, RelativeSide.FRONT).getStackInSlot(0), wart.copyWithCount(2 * amount))
                            && fresh.energy().getEnergy() == 0,
                    "New wart blocks must return only their active recipe count");
            test.assertTrue(ItemStack.matches(port(test, restored, RelativeSide.FRONT).getStackInSlot(0), wart.copyWithCount(9 + amount))
                            && restored.energy().getEnergy() == 0,
                    "The persisted pre-change batch must finish once, then use the active material count");
            test.succeed();
        });
    }

    static void verifyNativePacking(GameTestHelper test, String folder, int pairsExpected, int height) {
        var level = test.getLevel();
        var manager = level.getRecipeManager();
        var allPressRules = AdaptivePressingRecipes.recipes(manager);
        var craftingRecipes = manager.getAllRecipesFor(RecipeType.CRAFTING);
        var pack = allPressRules.stream().filter(entry -> entry.id().getPath().startsWith(folder + "pack/")).toList();
        test.assertTrue(pack.size() == pairsExpected && allPressRules.stream()
                        .filter(entry -> entry.id().getPath().startsWith(folder + "unpack/")).count() == pairsExpected,
                "Every forward and reverse native material route must register");
        var pairs = new ArrayList<Pair>();
        var restored = new ArrayList<SolidProcessorTile>();
        var area = origin(test, height);
        for (int i = 0; i < pack.size(); i++) {
            var forward = pack.get(i);
            var rule = forward.value();
            var name = forward.id().getPath().substring((folder + "pack/").length());
            var reverse = (SolidProcessingRecipe) manager.byKey(id(folder + "unpack/" + name)).orElseThrow().value();
            int size = name.equals("salt") ? 2 : 3;
            int amount = size * size;
            var loose = rule.input().getItems()[0].copyWithCount(amount);
            var die = size == 2 ? EnthalpyItems.PACKING_2X2_DIE.toStack() : EnthalpyItems.PACKING_3X3_DIE.toStack();
            var unpackingDie = EnthalpyItems.UNPACKING_DIE.toStack();
            var bench = CraftingInput.of(size, size, Collections.nCopies(amount, loose.copyWithCount(1)));
            var crafted = craftingOutputs(craftingRecipes, bench, level);
            test.assertTrue(rule.input().count() == amount && rule.mold().orElseThrow().test(die)
                            && crafted.stream().anyMatch(output -> ItemStack.matches(output, rule.primary()))
                            && ItemStack.matches(reverse.primary(), loose)
                            && allPressRules.stream().map(RecipeHolder::value)
                                .filter(entry -> !entry.resumeOnly() && entry.input().test(loose)
                                        && entry.mold().filter(mold -> mold.test(die)).isPresent()).count() == 1
                            && allPressRules.stream().map(RecipeHolder::value)
                                .filter(entry -> !entry.resumeOnly() && entry.input().test(rule.primary())
                                        && entry.mold().filter(mold -> mold.test(unpackingDie)).isPresent()).count() == 1,
                    "Packing and unpacking must be unique and match " + rule.primary() + " for " + name
                            + ", with matching native crafting results " + crafted);
            if (size == 2) {
                var nativeSalt = MekanismRecipeType.ENRICHING.get().getInputCache().findFirstRecipe(level, rule.primary());
                test.assertTrue(nativeSalt != null && ItemStack.matches(nativeSalt.getOutput(rule.primary()), loose),
                        "The native enrichment chamber and the press must both return exactly four salts");
            } else {
                var boxed = CraftingInput.of(1, 1, List.of(rule.primary()));
                var unpacked = craftingOutputs(craftingRecipes, boxed, level);
                test.assertTrue(unpacked.stream().anyMatch(output -> ItemStack.matches(output, loose)),
                        "A native workbench recipe must return the same exact constituent items for " + name + ": " + unpacked);
            }
            var machine = place(test, grid(area, i), Variant.PRESS);
            put(test, machine, RelativeSide.LEFT, 0, loose);
            put(test, machine, RelativeSide.RIGHT, 0, die);
            machine.energy().setEnergy(100);
            pairs.add(new Pair(machine, forward, reverse));
        }

        test.runAfterDelay(10, () -> {
            for (var pair : pairs) {
                var machine = pair.machine();
                var saved = machine.saveWithFullMetadata(level.registryAccess());
                var work = saved.getCompound("mekenthalpy_solid_processing_work");
                test.assertTrue(machine.progressTicks(0) == 5 && machine.energy().getEnergy() == 0
                                && work.getString("recipe").equals(pair.pack().id().toString()),
                        "The short charge must pay exactly five ticks for " + pair.pack().id());
                var loaded = (SolidProcessorTile) BlockEntity.loadStatic(machine.getBlockPos(), machine.getBlockState(), saved,
                        level.registryAccess());
                level.setBlockEntity(loaded);
                test.assertTrue(loaded.saveWithoutMetadata(level.registryAccess()).getCompound("mekenthalpy_solid_processing_work").equals(work),
                        "Reloading must preserve the original press progress and recipe");
                loaded.energy().setEnergy(300);
                restored.add(loaded);
            }
        });
        test.runAfterDelay(33, () -> {
            for (int i = 0; i < pairs.size(); i++) {
                var pair = pairs.get(i);
                var machine = restored.get(i);
                var boxed = port(test, machine, RelativeSide.FRONT).extractItem(0, 64, false);
                test.assertTrue(ItemStack.matches(boxed, pair.pack().value().primary()) && machine.energy().getEnergy() == 0
                                && pair.pack().value().mold().orElseThrow().test(mold(machine)),
                        "Packing must complete with the remaining 300 J and retain the original die");
                put(test, machine, RelativeSide.LEFT, 0, boxed);
                machine.getInventorySlots(null).get(3).setStack(EnthalpyItems.UNPACKING_DIE.toStack());
                machine.energy().setEnergy(400);
            }
        });
        test.runAfterDelay(61, () -> {
            for (int i = 0; i < pairs.size(); i++) {
                var machine = restored.get(i);
                test.assertTrue(ItemStack.matches(port(test, machine, RelativeSide.FRONT).getStackInSlot(0), pairs.get(i).unpack().primary())
                                && port(test, machine, RelativeSide.LEFT).getStackInSlot(0).isEmpty()
                                && machine.energy().getEnergy() == 0 && mold(machine).is(EnthalpyItems.UNPACKING_DIE.get()),
                        "Unpacking must return the exact original quantity with a reusable die");
            }
            test.succeed();
        });
    }

    private static List<ItemStack> craftingOutputs(List<RecipeHolder<CraftingRecipe>> recipes, CraftingInput input, Level level) {
        // More than one provider can match the same tag-backed grid at runtime.
        return recipes.stream().map(RecipeHolder::value).filter(recipe -> recipe.matches(input, level))
                .map(recipe -> recipe.assemble(input, level.registryAccess())).toList();
    }

    @GameTest(template = "phase2", batch = "pressMetalCatalog", timeoutTicks = 150)
    public static void everyPlateAndGearCommitsExactly(GameTestHelper test) {
        var level = test.getLevel();
        var recipes = level.getRecipeManager().getAllRecipesFor(Kind.PRESSING.type()).stream().filter(holder -> {
            String path = holder.id().getPath();
            return path.startsWith("pressing/catalog/plate/") || path.startsWith("pressing/catalog/gear/")
                    || List.of("pressing/copper_plate", "pressing/iron_plate", "pressing/iron_gear").contains(path);
        }).toList();
        test.assertTrue(recipes.size() == 11, "Five plates and six gears must load");
        var pos = origin(test, 353);
        var machines = new ArrayList<SolidProcessorTile>();
        for (int i = 0; i < recipes.size(); i++) {
            var recipe = recipes.get(i).value();
            var tile = place(test, grid(pos, i), Variant.PRESS);
            put(test, tile, RelativeSide.LEFT, 0, recipe.input().getItems()[0].copyWithCount(recipe.input().count()));
            recipe.mold().ifPresent(die -> put(test, tile, RelativeSide.RIGHT, 0, die.getItems()[0]));
            tile.energy().setEnergy((long) recipe.ticks() * recipe.energyPerTick());
            machines.add(tile);
        }
        test.runAfterDelay(125, () -> {
            for (int i = 0; i < machines.size(); i++) {
                var tile = machines.get(i);
                var recipe = recipes.get(i).value();
                var output = port(test, tile, RelativeSide.FRONT).extractItem(0, 64, false);
                test.assertTrue(ItemStack.matches(output, recipe.primary()) && tile.energy().getEnergy() == 0
                                && recipe.mold().map(die -> die.test(mold(tile))).orElseGet(() -> mold(tile).isEmpty())
                                && port(test, tile, RelativeSide.LEFT).getStackInSlot(0).isEmpty(),
                        "Metal must settle once with the exact correct die, inventory and energy for " + recipes.get(i).id());
            }
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "pressTankReservation", timeoutTicks = 170)
    public static void liquidOutletReservesWholeBatchesAndFeedsAMekPipe(GameTestHelper test) {
        var level = test.getLevel();
        var pos = origin(test, 367);
        var tile = place(test, pos, Variant.BASIC_PRESSING);
        put(test, tile, RelativeSide.LEFT, 0, new ItemStack(Items.DANDELION));
        put(test, tile, RelativeSide.LEFT, 1, new ItemStack(Items.DANDELION));
        tile.getInventorySlots(null).get(1).setStack(new ItemStack(Items.STONE, 64));
        tile.getInventorySlots(null).get(5).setStack(new ItemStack(Items.STONE, 64));
        tile.liquid().setStack(new FluidStack(EnthalpyFluids.HONEY.get(), 23_950));
        tile.energy().setEnergy(160);
        test.runAfterDelay(12, () -> {
            int paid = tile.progressTicks(0) == 8 ? 0 : 1;
            int waiting = 1 - paid;
            test.assertTrue(tile.progressTicks(paid) == 8 && tile.progressTicks(waiting) == 0 && tile.liquid().getFluidAmount() == 23_950
                            && tile.energy().getEnergy() == 0 && fraction(test, tile) == 0,
                    "One lot of outlet space must be reserved for one batch, without incurring XP or material consumption early");
            var restored = (SolidProcessorTile) BlockEntity.loadStatic(pos, tile.getBlockState(), tile.saveWithFullMetadata(level.registryAccess()),
                    level.registryAccess());
            level.setBlockEntity(restored);
            test.assertTrue(restored.progressTicks(paid) == 8 && restored.liquid().getFluidAmount() == 23_950,
                    "Pressing must read back the paid work and shared fluid");
            restored.energy().setEnergy(640);
            test.runAfterDelay(22, () -> {
                test.assertTrue(restored.liquid().getFluidAmount() == 24_000 && restored.energy().getEnergy() == 400
                                && port(test, restored, RelativeSide.LEFT).getStackInSlot(waiting).is(Items.DANDELION)
                                && fraction(test, restored) == 15,
                        "The first lot must finish without touching blocked solid outputs and the next flower must remain unpaid");
                var back = RelativeSide.BACK.getDirection(restored.getDirection());
                var pipePos = pos.relative(back);
                var tankPos = pos.relative(back, 2);
                level.setBlockAndUpdate(tankPos, MekanismBlocks.BASIC_FLUID_TANK.get().defaultBlockState());
                level.setBlockAndUpdate(pipePos, MekanismBlocks.BASIC_MECHANICAL_PIPE.get().defaultBlockState());
                restored.getConfig().getConfig(TransmissionType.FLUID).setEjecting(true);
                var tank = (TileEntityFluidTank) level.getBlockEntity(tankPos);
                test.runAfterDelay(108, () -> {
                    test.assertTrue(tank.fluidTank.getFluid().is(EnthalpyFluids.HONEY.get()) && tank.fluidTank.getFluidAmount() == 24_050
                                    && restored.liquid().isEmpty() && restored.energy().getEnergy() == 0
                                    && fraction(test, restored) == 30
                                    && port(test, restored, RelativeSide.LEFT).getStackInSlot(waiting).isEmpty(),
                            "The real mechanical pipe must carry the old volume plus exactly two 50 mB lots");
                    test.succeed();
                });
            });
        });
    }

    @GameTest(template = "phase2", batch = "pressLiquidInstallers", timeoutTicks = 65)
    public static void everyNativeTierCarriesLiquidAndPaidVineWork(GameTestHelper test) {
        var level = test.getLevel();
        var pos = origin(test, 376);
        var start = place(test, pos, Variant.PRESS);
        put(test, start, RelativeSide.LEFT, 0, new ItemStack(Items.VINE, 2));
        put(test, start, RelativeSide.RIGHT, 0, EnthalpyItems.PACKING_2X2_DIE.toStack());
        start.energy().setEnergy(500);
        var variants = List.of(Variant.BASIC_PRESSING, Variant.ADVANCED_PRESSING, Variant.ELITE_PRESSING, Variant.ULTIMATE_PRESSING);
        var parts = List.of(MekanismItems.BASIC_TIER_INSTALLER.asStack(), MekanismItems.ADVANCED_TIER_INSTALLER.asStack(),
                MekanismItems.ELITE_TIER_INSTALLER.asStack(), MekanismItems.ULTIMATE_TIER_INSTALLER.asStack());
        test.runAfterDelay(28, () -> {
            test.assertTrue(start.liquid().getFluidAmount() == 50 && start.progressTicks(0) == 5 && start.energy().getEnergy() == 0
                            && fraction(test, start) == 15, "One completed vine and one partially paid vine must fit with a queued die");
            var player = InnovationEquipmentTest.player(test);
            var current = start;
            try {
                player.setPos(Vec3.atBottomCenterOf(pos.south()));
                var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false);
                for (int i = 0; i < parts.size(); i++) {
                    var installer = parts.get(i);
                    player.setItemInHand(InteractionHand.MAIN_HAND, installer);
                    test.assertTrue(installer.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction()
                                    && level.getBlockState(pos).is(variants.get(i).block()),
                            "Mekanism must install each native press tier");
                    current = (SolidProcessorTile) level.getBlockEntity(pos);
                    test.assertTrue(current.progressTicks(0) == 5 && current.liquid().getFluidAmount() == 50
                                    && fraction(test, current) == 15 && mold(current).is(EnthalpyItems.PACKING_2X2_DIE.get()),
                            "Every tier must inherit liquid, experience, original shared die, and the reserved work");
                }
            } finally {
                level.getServer().getPlayerList().remove(player);
            }
            var ultimate = current;
            ultimate.energy().setEnergy(300);
            test.runAfterDelay(19, () -> {
                test.assertTrue(ultimate.liquid().getFluidAmount() == 100 && ultimate.energy().getEnergy() == 0
                                && fraction(test, ultimate) == 30 && port(test, ultimate, RelativeSide.LEFT).getStackInSlot(0).isEmpty(),
                        "The final tier must produce only one extra 50 mB lot and pay the remaining 15 ticks");
                test.succeed();
            });
        });
    }

    private static BlockPos grid(BlockPos start, int i) {
        return start.offset(2 * (i % 4), 2 * (i / 16), 2 * ((i / 4) % 4));
    }

    private static BlockPos origin(GameTestHelper test, int height) {
        var base = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(base);
        return new BlockPos(chunk.getMinBlockX() + 3, base.getY() + height, chunk.getMinBlockZ() + 3);
    }

    private static SolidProcessorTile place(GameTestHelper test, BlockPos pos, Variant variant) {
        var level = test.getLevel();
        level.setBlockAndUpdate(pos, variant.block().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        return (SolidProcessorTile) level.getBlockEntity(pos);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("mekenthalpy", path);
    }

    private static int fraction(GameTestHelper test, SolidProcessorTile machine) {
        return machine.saveWithoutMetadata(test.getLevel().registryAccess()).getInt(FRACTION);
    }

    private static ItemStack mold(SolidProcessorTile machine) {
        return machine.getInventorySlots(null).get(3).getStack();
    }

    private static IItemHandler port(GameTestHelper test, SolidProcessorTile machine, RelativeSide side) {
        var cap = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, machine.getBlockPos(), side.getDirection(machine.getDirection()));
        test.assertTrue(cap != null, "Expected Mekanism port " + side);
        return cap;
    }

    private static void put(GameTestHelper test, SolidProcessorTile machine, RelativeSide side, int bay, ItemStack stack) {
        test.assertTrue(port(test, machine, side).insertItem(bay, stack.copy(), false).isEmpty(), "Machine refused " + stack);
    }

    private record Pair(SolidProcessorTile machine, RecipeHolder<SolidProcessingRecipe> pack, SolidProcessingRecipe unpack) {
    }
}
