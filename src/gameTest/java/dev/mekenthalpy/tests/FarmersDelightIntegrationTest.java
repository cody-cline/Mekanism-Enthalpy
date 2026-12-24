package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.FluidTransposerBlocks;
import dev.mekenthalpy.machine.FluidTransposerTile;
import dev.mekenthalpy.machine.OrganicInfuserBlocks;
import dev.mekenthalpy.machine.OrganicInfuserTile;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.RelativeSide;
import mekanism.common.lib.transmitter.ConnectionType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tile.TileEntityFluidTank;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.transmitter.TileEntityMechanicalPipe;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

@GameTestHolder("mekenthalpycreateqa")
@PrefixGameTestTemplate(false)
public final class FarmersDelightIntegrationTest {
    private static final String MOD = "farmersdelight";
    private static final String WORK = "mekenthalpy_organic_infusing_work";
    private static final List<Crop> CROPS = List.of(
            new Crop("cabbage", "cabbage_seeds", "cabbage", true, false),
            new Crop("onion", "onion", "onion", false, false),
            new Crop("rice", "rice", "rice_panicle", true, false),
            new Crop("tomato", "tomato_seeds", "tomato", true, true));

    @GameTest(template = "phase2", batch = "farmersDelightIntegration", timeoutTicks = 105)
    public static void optionalCropsKeepNativeOutputsAndTheirSavedSamples(GameTestHelper test) {
        var level = test.getLevel();
        var manager = level.getRecipeManager();
        boolean enabled = ModList.get().isLoaded(MOD);
        for (var crop : CROPS) {
            test.assertTrue(manager.byKey(id("organic_infusing/" + crop.name())).isPresent() == enabled,
                    "Each third-party recipe must follow its mod condition");
        }
        if (!enabled) {
            test.succeed();
            return;
        }

        var area = origin(test, 301);
        var tiles = new ArrayList<OrganicInfuserTile>();
        var samples = new ArrayList<CompoundTag>();
        var seeds = new ArrayList<ItemStack>();
        for (int i = 0; i < CROPS.size(); i++) {
            var crop = CROPS.get(i);
            var pos = area.east(2 * i);
            var tile = placeInfuser(test, pos);
            var seed = item(crop.seed(), 1);
            if (crop.recover()) {
                seed.set(DataComponents.CUSTOM_NAME, Component.literal("Saved tomato seed"));
                test.assertTrue(MachineUpgrades.installComponent(tile, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack())
                                == MachineUpgrades.InstallResult.INSTALLED
                                && MachineUpgrades.installAugment(tile, 0, EnthalpyItems.SEED_RECOVERY_AUGMENT.toStack())
                                == MachineUpgrades.InstallResult.INSTALLED,
                        "The normal upgrade mechanism must accept seed recovery");
            }
            seed(test, tile, seed);
            tile.energy().setEnergy(300);
            tiles.add(tile);
            seeds.add(seed);
        }

        test.runAfterDelay(13, () -> {
            for (int i = 0; i < CROPS.size(); i++) {
                var tile = tiles.get(i);
                var crop = CROPS.get(i);
                var saved = tile.saveWithFullMetadata(level.registryAccess());
                var work = saved.getCompound(WORK);
                var sample = work.getCompound("sample");
                int harvest = sample.getInt("harvest");
                test.assertTrue(work.getString("recipe").equals(id("organic_infusing/" + crop.name()).toString())
                                && work.getInt("ticks") == 10 && tile.energy().getEnergy() == 0
                                && work.getString("catalyst").isEmpty()
                                && (harvest == 2 || crop.name().equals("onion") && harvest == 3)
                                && (!crop.returnSeed() || sample.getInt("seed_return") >= 1),
                        "The sample and ten paid ticks must come from an unfertilized crop: " + crop.name());
                var restored = (OrganicInfuserTile) BlockEntity.loadStatic(tile.getBlockPos(), tile.getBlockState(), saved,
                        level.registryAccess());
                level.setBlockEntity(restored);
                test.assertTrue(restored.saveWithoutMetadata(level.registryAccess()).getCompound(WORK).equals(work),
                        "Reading the save must keep the exact harvest, seed, byproduct and nutrient decisions");
                tiles.set(i, restored);
                samples.add(sample);
                restored.energy().setEnergy(2_100);
            }
        });

        test.runAfterDelay(92, () -> {
            for (int i = 0; i < CROPS.size(); i++) {
                var tile = tiles.get(i);
                var crop = CROPS.get(i);
                var sample = samples.get(i);
                var outputs = port(test, tile, RelativeSide.FRONT);
                var seedRemainder = crop.recover() ? seeds.get(i) : ItemStack.EMPTY;
                test.assertTrue(ItemStack.matches(outputs.getStackInSlot(0), item(crop.harvest(), sample.getInt("harvest")))
                                && ItemStack.matches(outputs.getStackInSlot(1), item(crop.seed(), sample.getInt("seed_return")))
                                && ItemStack.matches(outputs.getStackInSlot(2), item("rotten_tomato", sample.getInt("byproduct")))
                                && ItemStack.matches(port(test, tile, RelativeSide.LEFT).getStackInSlot(0), seedRemainder)
                                && port(test, tile, RelativeSide.RIGHT).getStackInSlot(0).isEmpty()
                                && tile.liquid().isEmpty() && tile.energy().getEnergy() == 0
                                && tile.saveWithoutMetadata(level.registryAccess()).getInt("mekenthalpy_device_experience_hundredths") == 15,
                        "The original IDs and exact saved results must settle once for " + crop.name());
            }
            LogUtils.getLogger().info("MKE_FD_QA: all four cultures settled saved samples without fertilizer");
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "farmersDelightIntegration", timeoutTicks = 100)
    public static void oneVanillaMilkBucketFillsExactlyFourBottlesThroughMekPipes(GameTestHelper test) {
        var level = test.getLevel();
        boolean enabled = ModList.get().isLoaded(MOD);
        test.assertTrue(level.getRecipeManager().byKey(id("milk_bottle")).isPresent() == enabled,
                "The milk route must load only with the real bottle provider");
        var at = origin(test, 312);
        var position = at.east(2);
        level.setBlockAndUpdate(position, FluidTransposerBlocks.Variant.ADVANCED.block().defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
        var bottler = (FluidTransposerTile) level.getBlockEntity(position);
        var milk = new ItemStack(Items.MILK_BUCKET);
        var liquid = FluidUtil.getFluidContained(milk).orElseThrow();
        test.assertTrue(liquid.getAmount() == 1_000, "Mekanism must provide one real thousand-millibucket milk bucket");
        if (!enabled) {
            var cap = level.getCapability(Capabilities.FluidHandler.BLOCK, position, Direction.WEST);
            test.assertTrue(cap != null && cap.fill(liquid, FluidAction.SIMULATE) == 0,
                    "The native milk fluid must be available while optional bottling stays disabled");
            test.succeed();
            return;
        }

        level.setBlockAndUpdate(at, MekanismBlocks.BASIC_FLUID_TANK.get().defaultBlockState());
        var source = ((TileEntityFluidTank) level.getBlockEntity(at)).fluidTank;
        var input = level.getCapability(Capabilities.FluidHandler.BLOCK, at, Direction.UP);
        test.assertTrue(input != null, "The MEK tank must expose the native fill side");
        var emptied = FluidUtil.tryEmptyContainer(milk, input, 1_000, null, true);
        test.assertTrue(emptied.isSuccess() && emptied.getResult().is(Items.BUCKET) && source.getFluidAmount() == 1_000,
                "The real vanilla bucket must return one empty bucket and deliver exactly one full dose source");
        level.setBlockAndUpdate(at.east(), MekanismBlocks.BASIC_MECHANICAL_PIPE.get().defaultBlockState());
        ((TileEntityMechanicalPipe) level.getBlockEntity(at.east())).getTransmitter().setConnectionTypeRaw(Direction.WEST, ConnectionType.PULL);
        var inlet = port(test, bottler, RelativeSide.LEFT);
        for (int line = 0; line < 4; line++) {
            test.assertTrue(inlet.insertItem(line, new ItemStack(Items.GLASS_BOTTLE), false).isEmpty(),
                    "The native bottler item inlet must accept each glass bottle");
        }
        bottler.energy().setEnergy(8_000);
        test.succeedWhen(() -> {
            var outputs = port(test, bottler, RelativeSide.FRONT);
            for (int line = 0; line < 4; line++) {
                test.assertTrue(ItemStack.matches(outputs.getStackInSlot(line), item("milk_bottle", 1))
                                && inlet.getStackInSlot(line).isEmpty() && bottler.inputTank(line).isEmpty(),
                        "Each fed bottle must contain one Farmer's Delight milk dose");
            }
            var pipe = (TileEntityMechanicalPipe) level.getBlockEntity(at.east());
            test.assertTrue(outputs.getStackInSlot(4).isEmpty() && bottler.inputTank(4).isEmpty() && source.isEmpty()
                            && pipe.getTransmitter().getBufferWithFallback().isEmpty() && bottler.energy().getEnergy() == 0,
                    "One milk bucket and 8,000 J must produce exactly four bottles and no liquid remainder");
            LogUtils.getLogger().info("MKE_FD_QA: the real milk bucket produced four bottles via a Mekanism pipe");
        });
    }

    private static OrganicInfuserTile placeInfuser(GameTestHelper test, BlockPos at) {
        test.getLevel().setBlockAndUpdate(at, OrganicInfuserBlocks.Variant.MACHINE.block().defaultBlockState());
        return (OrganicInfuserTile) test.getLevel().getBlockEntity(at);
    }

    private static void seed(GameTestHelper test, OrganicInfuserTile tile, ItemStack input) {
        var water = test.getLevel().getCapability(Capabilities.FluidHandler.BLOCK, tile.getBlockPos(),
                RelativeSide.BACK.getDirection(tile.getDirection()));
        test.assertTrue(port(test, tile, RelativeSide.LEFT).insertItem(0, input.copy(), false).isEmpty()
                        && water != null && water.fill(new FluidStack(Fluids.WATER, 250), FluidAction.EXECUTE) == 250,
                "The real crop and water must enter through native ports");
    }

    private static IItemHandler port(GameTestHelper test, TileEntityMekanism tile, RelativeSide side) {
        var port = test.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, tile.getBlockPos(), side.getDirection(tile.getDirection()));
        test.assertTrue(port != null, "Expected a native item port on " + side);
        return port;
    }

    private static ItemStack item(String name, int count) {
        return stack(MOD + ":" + name, count);
    }

    private static ItemStack stack(String name, int count) {
        return count == 0 ? ItemStack.EMPTY
                : new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(name)).orElseThrow(), count);
    }

    private static BlockPos origin(GameTestHelper test, int height) {
        var start = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(start);
        return new BlockPos(chunk.getMinBlockX() + 4, start.getY() + height, chunk.getMinBlockZ() + 4);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("mekenthalpy", "integration/farmersdelight/" + path);
    }

    private record Crop(String name, String seed, String harvest, boolean returnSeed, boolean recover) {
    }
}
