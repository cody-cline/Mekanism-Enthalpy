package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.InductionReclaimerBlocks;
import dev.mekenthalpy.machine.InductionReclaimerTile;
import dev.mekenthalpy.machine.OrganicInfuserBlocks;
import dev.mekenthalpy.machine.OrganicInfuserTile;
import dev.mekenthalpy.machine.RockMelterBlocks;
import dev.mekenthalpy.machine.RockMelterTile;
import dev.mekenthalpy.machine.SolidProcessorBlocks;
import dev.mekenthalpy.machine.SolidProcessorTile;
import dev.mekenthalpy.material.OrganicResources;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.Upgrade;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpyreloadqa")
@PrefixGameTestTemplate(false)
public final class MachinePackReloadTest {
    private static final String PACK = "mekenthalpy_machine_reload_qa";
    private static final BlockPos MELTER = new BlockPos(4, 1, 1);
    private static final BlockPos FARM = new BlockPos(1, 1, 4);
    private static final BlockPos MILL = new BlockPos(4, 1, 4);
    private static final BlockPos PRESS = new BlockPos(2, 1, 2);
    private static final BlockPos OLD_STONE = new BlockPos(3, 1, 3);

    @GameTest(template = "phase2", batch = "machinePackReload", timeoutTicks = 1_050)
    public static void paidMachinesSurviveChangingTheActivePack(GameTestHelper test) throws IOException {
        var server = test.getLevel().getServer();
        var original = new ArrayList<>(server.getPackRepository().getSelectedIds());
        if (original.remove("file/" + PACK)) {
            server.reloadResources(original).join();
        }
        writeOverrides(server.getWorldPath(LevelResource.DATAPACK_DIR).resolve(PACK));
        server.getPackRepository().reload();
        var overrides = new ArrayList<>(original);
        overrides.add("file/" + PACK);
        checkExtrasTables(test, false);
        prepare(test);
        test.startSequence()
                .thenExecuteAfter(14, () -> {
                    checkPaid(test);
                    RockMelterTile melter = test.getBlockEntity(MELTER);
                    test.assertTrue(melter.toggleMeltingSource() && melter.prefersMetalworks(), "Both iron routes must be selectable");
                    restoreFromRegion(test, MELTER, FARM, MILL, PRESS);
                    checkPaid(test);
                    server.reloadResources(overrides).join();
                    checkExtrasTables(test, true);
                    test.setBlock(OLD_STONE, RockMelterBlocks.Variant.MACHINE.block());
                    RockMelterTile stone = test.getBlockEntity(OLD_STONE);
                    stone.getComponent().addUpgrades(Upgrade.ENERGY, 8);
                    stone.getInventorySlots(null).get(1).setStack(new ItemStack(Items.STONE, 2));
                    stone.energy().setEnergy(75_000);
                })
                .thenExecuteAfter(5, () -> resume(test))
                .thenExecuteAfter(65, () -> drainFirstMelt(test))
                .thenExecuteAfter(135, () -> checkSecondMelt(test))
                .thenExecuteAfter(375, () -> {
                    checkCompleted(test);
                    restoreFromRegion(test, OLD_STONE);
                    RockMelterTile stone = test.getBlockEntity(OLD_STONE);
                    test.assertTrue(stone.progressTicks(0) == 100 && stone.energy().isEmpty() && stone.outputPort().isEmpty(),
                            "Read half of the original 150000 J job from the region");
                    server.reloadResources(original).join();
                    checkExtrasTables(test, false);
                    stone.energy().setEnergy(75_000);
                })
                .thenExecuteAfter(50, () -> checkRestoredRules(test))
                .thenExecuteAfter(60, () -> {
                    RockMelterTile stone = test.getBlockEntity(OLD_STONE);
                    test.assertTrue(stone.energy().isEmpty() && stone.outputPort().getFluidAmount() == 1_000
                                    && stone.getInventorySlots(null).get(1).getCount() == 1,
                            "An old stone batch must finish at its original cost after the minimum changes");
                    stone.energy().setEnergy(160_000);
                })
                .thenExecuteAfter(210, () -> {
                    RockMelterTile stone = test.getBlockEntity(OLD_STONE);
                    test.assertTrue(stone.energy().isEmpty() && stone.outputPort().getFluidAmount() == 2_000
                                    && stone.getInventorySlots(null).get(1).isEmpty(),
                            "Only the next stone must pay the current 160000 J floor");
                    LogUtils.getLogger().info("MKE_STONE_MIGRATION_OK old=75000+75000J new=160000J lava=2000mB");
                })
                .thenSucceed();
    }

    private static void checkExtrasTables(GameTestHelper test, boolean override) {
        var server = test.getLevel().getServer();
        var tables = server.reloadableRegistries().getKeys(Registries.LOOT_TABLE);
        for (String tier : List.of("absolute", "supreme", "cosmic", "infinite")) {
            var block = ResourceLocation.parse("mekanism_extras:" + tier + "_chemical_infusing_factory");
            var table = block.withPrefix("blocks/");
            boolean present = BuiltInRegistries.ITEM.containsKey(block) && BuiltInRegistries.BLOCK.containsKey(block);
            test.assertTrue(tables.contains(table) == (present || override && tier.equals("absolute")),
                    "Unexpected registered loot for " + table + " while override=" + override);
            var smelting = ResourceLocation.parse("mekanism_extras:blocks/" + tier + "_smelting_factory");
            test.assertTrue(tables.contains(smelting), "Missing unrelated registered factory loot " + smelting);
        }
        LogUtils.getLogger().info("MKE_EXTRAS_LOOT_OK tiers=4 datapack_override={}", override);
    }

    private static void prepare(GameTestHelper test) {
        test.setBlock(MELTER, RockMelterBlocks.Variant.MACHINE.block());
        RockMelterTile melter = test.getBlockEntity(MELTER);
        melter.getInventorySlots(null).get(1).setStack(new ItemStack(Items.IRON_INGOT, 2));
        melter.energy().setEnergy(250);

        test.setBlock(FARM, OrganicInfuserBlocks.Variant.BASIC.block());
        OrganicInfuserTile farm = test.getBlockEntity(FARM);
        farm.getInventorySlots(null).get(0).setStack(new ItemStack(Items.WHEAT_SEEDS));
        farm.getInventorySlots(null).get(1).setStack(new ItemStack(OrganicResources.PHYTOGRO.get()));
        OrganicCatalogueTest.fill(test, farm, 250);
        farm.energy().setEnergy(800);

        test.setBlock(MILL, InductionReclaimerBlocks.Variant.BASIC_PULVERIZING.block());
        InductionReclaimerTile mill = test.getBlockEntity(MILL);
        mill.getInventorySlots(null).get(0).setStack(new ItemStack(Items.HEART_OF_THE_SEA, 2));
        mill.energy().setEnergy(400);

        test.setBlock(PRESS, SolidProcessorBlocks.Variant.PRESS.block());
        SolidProcessorTile press = test.getBlockEntity(PRESS);
        press.getInventorySlots(null).get(0).setStack(new ItemStack(
                BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("mekenthalpy:nickel_ingot")).orElseThrow()));
        press.getInventorySlots(null).get(3).setStack(EnthalpyItems.FORMING_MOLD.toStack());
        press.energy().setEnergy(200);
    }

    private static void checkPaid(GameTestHelper test) {
        RockMelterTile melter = test.getBlockEntity(MELTER);
        test.assertTrue(melter.progressTicks(0) == 5 && melter.energy().isEmpty(), "Expected five Forgebound melting ticks");
        OrganicInfuserTile farm = test.getBlockEntity(FARM);
        test.assertTrue(farm.progressTicks(0) == 10 && farm.energy().isEmpty(), "Expected ten Phyto-Gro ticks, got " + farm.progressTicks(0));
        InductionReclaimerTile mill = test.getBlockEntity(MILL);
        test.assertTrue(mill.progressTicks(0) == 5 && mill.energy().isEmpty(), "Expected five MEK crushing ticks");
        SolidProcessorTile press = test.getBlockEntity(PRESS);
        test.assertTrue(press.progressTicks(0) == 5 && press.energy().isEmpty(), "Expected five nickel pressing ticks");
    }

    private static void restoreFromRegion(GameTestHelper test, BlockPos... positions) {
        var level = test.getLevel();
        level.getChunkSource().save(true);
        for (var relative : positions) {
            var pos = test.absolutePos(relative);
            var chunk = level.getChunkSource().chunkMap.read(new ChunkPos(pos)).join().orElseThrow();
            var saved = chunk.getList("block_entities", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast)
                    .filter(tag -> tag.getInt("x") == pos.getX() && tag.getInt("y") == pos.getY() && tag.getInt("z") == pos.getZ())
                    .findFirst().orElseThrow();
            var restored = BlockEntity.loadStatic(pos, level.getBlockState(pos), saved, level.registryAccess());
            test.assertTrue(restored != null, "Cannot restore " + pos + " from the saved region");
            level.setBlockEntity(restored);
        }
    }

    private static void resume(GameTestHelper test) {
        RockMelterTile melter = test.getBlockEntity(MELTER);
        test.assertTrue(melter.prefersMetalworks() && melter.progressTicks(0) == 5, "Switching routes lost the active melt");
        melter.energy().setEnergy(11_500);
        OrganicInfuserTile farm = test.getBlockEntity(FARM);
        var crops = farm.getInventorySlots(null);
        test.assertTrue(farm.progressTicks(0) == 0 && crops.get(0).getCount() == 1 && crops.get(1).getCount() == 1
                        && farm.liquid(0).getFluidAmount() == 250 && crops.get(2).isEmpty(),
                "A changed catalyst must invalidate the old sample without consuming materials");
        crops.get(2).setStack(new ItemStack(Items.APPLE, 64));
        farm.energy().setEnergy(25_000);
        InductionReclaimerTile mill = test.getBlockEntity(MILL);
        test.assertTrue(mill.progressTicks(0) == 0, "Disabling the MEK adapter must invalidate its cached batch");
        mill.energy().setEnergy(3_200);
        SolidProcessorTile press = test.getBlockEntity(PRESS);
        test.assertTrue(press.progressTicks(0) == 5, "An unchanged unified nickel recipe must keep its paid work");
        press.energy().setEnergy(1_400);
    }

    private static void drainFirstMelt(GameTestHelper test) {
        RockMelterTile melter = test.getBlockEntity(MELTER);
        var output = melter.outputPort();
        test.assertTrue(FluidStack.matches(output.getFluid(), iron("forgebound", 144)) && melter.energy().getEnergy() == 9_000
                        && melter.getInventorySlots(null).get(1).getCount() == 1 && melter.progressTicks(0) == 0,
                "The first iron must finish at 2750 J and block the incompatible second melt, tank=" + output.getFluid());
        test.assertTrue(FluidStack.matches(output.extract(144, Action.EXECUTE, AutomationType.INTERNAL), iron("forgebound", 144)),
                "The original 144 mB must be extractable exactly once");
        OrganicInfuserTile farm = test.getBlockEntity(FARM);
        var blocked = farm.getInventorySlots(null).get(2);
        test.assertTrue(blocked.getCount() == 64 && farm.energy().getEnergy() == 25_000 && farm.liquid(0).getFluidAmount() == 250,
                "A blocked harvest must not spend water or power");
        blocked.setStack(ItemStack.EMPTY);
        SolidProcessorTile press = test.getBlockEntity(PRESS);
        var slots = press.getInventorySlots(null);
        var plate = slots.get(1).getStack();
        test.assertTrue(BuiltInRegistries.ITEM.getKey(plate.getItem()).equals(ResourceLocation.parse("alltheores:nickel_plate"))
                        && plate.getCount() == 1 && slots.get(0).isEmpty() && slots.get(3).getStack().is(EnthalpyItems.FORMING_MOLD.get())
                        && press.energy().isEmpty(), "Almost Unified nickel output, mold or fee mismatch: " + plate);
    }

    private static void checkSecondMelt(GameTestHelper test) {
        RockMelterTile melter = test.getBlockEntity(MELTER);
        var fluid = melter.outputPort().getFluid();
        test.assertTrue(FluidStack.matches(fluid, iron("productivemetalworks", 90)) && melter.energy().isEmpty()
                        && melter.getInventorySlots(null).get(1).isEmpty(),
                "The selected second route must use 120 x 75 J and produce 90 mB, tank=" + fluid + " J=" + melter.energy().getEnergy());
    }

    private static void checkCompleted(GameTestHelper test) {
        OrganicInfuserTile farm = test.getBlockEntity(FARM);
        var crops = farm.getInventorySlots(null);
        test.assertTrue(crops.get(0).isEmpty() && crops.get(1).getCount() == 1 && crops.get(1).getStack().is(OrganicResources.PHYTOGRO.get())
                        && ItemStack.matches(crops.get(2).getStack(), new ItemStack(Items.WHEAT, 3))
                        && farm.liquid(0).isEmpty() && farm.energy().isEmpty(), "Check the 250 mB, 25000 J Phyto-Gro harvest");
        InductionReclaimerTile mill = test.getBlockEntity(MILL);
        test.assertTrue(mill.getInventorySlots(null).get(0).getCount() == 2 && mill.getInventorySlots(null).get(2).isEmpty()
                        && mill.energy().getEnergy() == 3_200, "Disabled recipes must never silently consume their inputs");
    }

    private static void checkRestoredRules(GameTestHelper test) {
        InductionReclaimerTile mill = test.getBlockEntity(MILL);
        var result = mill.getInventorySlots(null).get(2).getStack();
        test.assertTrue(result.is(Items.AMETHYST_SHARD) && result.getCount() == 3 && result.has(DataComponents.CUSTOM_DATA)
                        && mill.energy().isEmpty() && mill.getInventorySlots(null).get(0).isEmpty(),
                "Re-enabled MEK adapter must settle exactly once, retaining source components");
        LogUtils.getLogger().info("MKE_PACK_RELOAD_OK nickel=alltheores:nickel_plate forgebound=144mB/2750J metalworks=90mB/9000J "
                + "wheat=3/250mB/25000J crushing=3/3200J");
    }

    private static FluidStack iron(String namespace, int amount) {
        return new FluidStack(BuiltInRegistries.FLUID.getOptional(ResourceLocation.fromNamespaceAndPath(namespace, "molten_iron")).orElseThrow(), amount);
    }

    private static void writeOverrides(Path pack) throws IOException {
        var loot = Files.createDirectories(pack.resolve("data/mekanism_extras/loot_table/blocks"));
        Files.writeString(loot.resolve("absolute_chemical_infusing_factory.json"), """
                {"type":"minecraft:block","pools":[{"rolls":1,"entries":[{"type":"minecraft:item","name":"minecraft:iron_ingot"}]}]}
                """);
        var data = pack.resolve("data/mekenthalpy");
        var melting = Files.createDirectories(data.resolve("recipe/rock_melting/catalog"));
        Files.writeString(melting.resolve("stone.json"), """
                {"type":"mekenthalpy:rock_melting","input":{"item":"minecraft:stone","count":1},
                 "output":{"id":"minecraft:lava","amount":1000},"ticks":200,"energy_per_tick":1000,
                 "minimum_batch_energy":150000,"heat_retention_ticks":100}
                """);
        var adapters = Files.createDirectories(data.resolve("recipe/adaptive_processing"));
        var catalysts = Files.createDirectories(data.resolve("recipe/organic_catalyst"));
        Files.writeString(pack.resolve("pack.mcmeta"), """
                {"pack":{"pack_format":48,"description":"Machine reload GameTest"}}
                """);
        Files.writeString(adapters.resolve("metalworks_melting.json"), """
                {"type":"mekenthalpy:adaptive_processing","enabled":true,"ticks":120,"energy_per_tick":75}
                """);
        Files.writeString(adapters.resolve("mekanism_crushing.json"), """
                {"type":"mekenthalpy:adaptive_processing","enabled":false,"ticks":40,"energy_per_tick":80}
                """);
        Files.writeString(catalysts.resolve("phytogro.json"), """
                {"type":"mekenthalpy:organic_catalyst","ingredient":{"item":"mekenthalpy:phytogro"},
                 "substitutes_for":{"item":"minecraft:bone_meal"},"harvest_multiplier":15000,
                 "energy_multiplier":5000,"use_chance":0}
                """);
    }
}
