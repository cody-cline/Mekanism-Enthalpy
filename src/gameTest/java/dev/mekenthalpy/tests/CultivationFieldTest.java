package dev.mekenthalpy.tests;

import dev.mekenthalpy.crop.CultivationBlocks;
import dev.mekenthalpy.crop.CultivationBlocks.Mushroom;
import dev.mekenthalpy.item.CultivationItems;
import dev.mekenthalpy.machine.OrganicInfuserBlocks;
import dev.mekenthalpy.machine.OrganicInfuserTile;
import java.util.List;
import mekanism.api.RelativeSide;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class CultivationFieldTest {
    private static final BlockPos FIELD = new BlockPos(0, 1, 0);
    private static final BlockPos MACHINE = new BlockPos(2, 1, 2);

    @GameTest(template = "phase2", timeoutTicks = 210)
    public static void allFourResourceMushroomsFruitAndFeedTheInfuser(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(FIELD);
        preparePlot(level, pos);
        test.runAfterDelay(4, () -> {
            var batches = new java.util.ArrayList<Batch>();
            var random = RandomSource.create(6101L);
            for (Mushroom entry : Mushroom.values()) {
                var mushroom = CultivationBlocks.mushroom(entry);
                var spores = CultivationItems.spores(entry);
                level.setBlockAndUpdate(pos.below(), Blocks.MYCELIUM.defaultBlockState());
                test.assertTrue(mushroom.defaultBlockState().canSurvive(level, pos), "The vanilla substrate must still support " + entry.id);
                var seed = spores.toStack();
                plant(test, pos.below(), seed);
                test.assertTrue(seed.isEmpty() && level.getBlockState(pos).is(mushroom)
                                && count(drops(level, pos), spores.get()) == 1,
                        "An immature mushroom must preserve exactly one planted spore: " + entry.id);
                for (int i = 0; i < 250 && level.getBlockState(pos).getValue(BlockStateProperties.AGE_4) < 4; i++) {
                    level.getBlockState(pos).randomTick(level, pos, random);
                }
                var mature = level.getBlockState(pos);
                test.assertTrue(mature.getValue(BlockStateProperties.AGE_4) == 4
                                && (entry == Mushroom.GLOWSTONE ? mature.getLightEmission(level, pos) == 12 : true),
                        "A mushroom must grow on its vanilla substrate and keep its specified light: " + entry.id);
                level.destroyBlock(pos, true);
                var harvested = collect(level, pos);
                test.assertTrue(count(harvested, spores.get()) == 3, "A mature mushroom must return three spores");
                batches.add(new Batch(harvested.getFirst().split(1), spores.toStack(2)));
            }
            infuse(test, batches);
        });
    }

    private static void infuse(GameTestHelper test, List<Batch> batches) {
        test.setBlock(MACHINE, OrganicInfuserBlocks.Variant.ELITE.block());
        OrganicInfuserTile tile = test.getBlockEntity(MACHINE);
        var level = test.getLevel();
        var pos = tile.getBlockPos();
        var face = tile.getDirection();
        var seed = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, RelativeSide.LEFT.getDirection(face));
        var nutrient = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, RelativeSide.RIGHT.getDirection(face));
        var fluid = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, RelativeSide.BACK.getDirection(face));
        var output = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, RelativeSide.FRONT.getDirection(face));
        var energy = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, Direction.UP);
        int charge = 0;
        for (int line = 0; line < batches.size(); line++) {
            var batch = batches.get(line);
            charge += 3840;
            test.assertTrue(seed.insertItem(line, batch.seed(), false).isEmpty()
                            && nutrient.insertItem(line, new ItemStack(Items.BONE_MEAL), false).isEmpty(),
                    "Each crop must fit its own automation input");
        }
        int water = 250 * batches.size();
        test.assertTrue(fluid.fill(new FluidStack(Fluids.WATER, water), FluidAction.EXECUTE) == water
                && energy.receiveEnergy(charge, false) == charge, "Factory must accept exact water and FE charges");
        test.runAfterDelay(165, () -> {
            for (int line = 0; line < batches.size(); line++) {
                var batch = batches.get(line);
                var extracted = output.extractItem(line, batch.harvest().getCount(), false);
                test.assertTrue(ItemStack.matches(extracted, batch.harvest()) && seed.getStackInSlot(line).isEmpty()
                        && nutrient.getStackInSlot(line).isEmpty() && tile.liquid(line).isEmpty(),
                        "Each lane must return its own product and consume exactly its feed: " + batch.harvest());
            }
            test.assertTrue(tile.energy().getEnergy() == 0, "There must be no unaccounted water or energy");
            test.succeed();
        });
    }

    private static void plant(GameTestHelper test, BlockPos soil, ItemStack seed) {
        var player = test.makeMockServerPlayerInLevel();
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        try {
            player.setGameMode(GameType.SURVIVAL);
            player.setPos(soil.getX() + 0.5, soil.getY() + 1, soil.getZ() + 2);
            player.setItemInHand(InteractionHand.MAIN_HAND, seed);
            var hit = new BlockHitResult(Vec3.atCenterOf(soil).add(0, 0.5, 0), Direction.UP, soil, false);
            test.assertTrue(seed.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction(),
                    "Planting " + seed + " on " + test.getLevel().getBlockState(soil)
                            + " under " + test.getLevel().getBlockState(soil.above()) + " must succeed");
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    private static void preparePlot(ServerLevel level, BlockPos pos) {
        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(pos.below(), Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7));
        level.setBlockAndUpdate(pos.below().east(), Blocks.WATER.defaultBlockState());
        level.setBlockAndUpdate(pos.above(3), Blocks.SEA_LANTERN.defaultBlockState());
    }

    private static List<ItemStack> drops(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getDrops(new LootParams.Builder(level)
                .withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(pos))
                .withParameter(LootContextParams.TOOL, ItemStack.EMPTY));
    }

    private static List<ItemStack> collect(ServerLevel level, BlockPos pos) {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).expandTowards(0, 1, 0).inflate(.3)).stream()
                .map(entity -> {
                    var stack = entity.getItem().copy();
                    entity.discard();
                    return stack;
                }).toList();
    }

    private static int count(List<ItemStack> stacks, Item item) {
        return stacks.stream().filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    private record Batch(ItemStack seed, ItemStack harvest) {
    }
}
