package dev.mekenthalpy.tests;

import java.util.function.Predicate;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.util.WorldUtils;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

final class Dismantling {
    private Dismantling() {
    }

    @SuppressWarnings("removal")
    static BlockEntity dismantleAndPlace(GameTestHelper test, TileEntityMekanism machine) {
        var level = test.getLevel();
        var pos = machine.getBlockPos();
        var state = machine.getBlockState();
        var expected = state.getBlock().asItem();
        Predicate<ItemEntity> owned = item -> item.blockPosition().distManhattan(pos) <= 1;
        WorldUtils.dismantleBlock(state, level, pos, machine, null, new ItemStack(Items.DIAMOND_PICKAXE));
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1), owned);
        test.assertTrue(drops.size() == 1 && drops.getFirst().getItem().is(expected) && drops.getFirst().getItem().getCount() == 1,
                "Dismantling must yield one carried block and no loose contents");
        var drop = drops.getFirst();
        var item = drop.getItem().copy();
        drop.discard();
        var player = test.makeMockServerPlayerInLevel();
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        try {
            player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2);
            var ground = pos.below();
            level.setBlockAndUpdate(ground, Blocks.STONE.defaultBlockState());
            player.setItemInHand(InteractionHand.MAIN_HAND, item);
            var hit = new BlockHitResult(Vec3.atCenterOf(ground).add(0, 0.5, 0), Direction.UP, ground, false);
            test.assertTrue(((BlockItem) item.getItem()).place(new BlockPlaceContext(new UseOnContext(player, InteractionHand.MAIN_HAND, hit))).consumesAction(),
                    "The carried block must be placeable by the actual block item");
            return level.getBlockEntity(pos);
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
    }
}
