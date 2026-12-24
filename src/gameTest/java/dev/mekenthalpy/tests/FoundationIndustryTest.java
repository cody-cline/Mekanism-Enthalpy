package dev.mekenthalpy.tests;

import dev.mekenthalpy.machine.FluidTransposerBlocks;
import dev.mekenthalpy.machine.FluidTransposerTile;
import dev.mekenthalpy.material.FoundationMaterials;
import java.util.List;
import mekanism.api.RelativeSide;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class FoundationIndustryTest {
    private static final BlockPos MACHINE = new BlockPos(0, 1, 0);

    @GameTest(template = "phase2", batch = "foundationIndustry", timeoutTicks = 60)
    public static void theFluidTransposerHardensConcretePowder(GameTestHelper test) {
        var blue = new ItemStack(Items.BLUE_CONCRETE_POWDER);
        test.setBlock(MACHINE, FluidTransposerBlocks.Variant.MACHINE.block());
        FluidTransposerTile transposer = test.getBlockEntity(MACHINE);
        var level = test.getLevel();
        var fluid = level.getCapability(Capabilities.FluidHandler.BLOCK, transposer.getBlockPos(), RelativeSide.BACK.getDirection(transposer.getDirection()));
        var items = level.getCapability(Capabilities.ItemHandler.BLOCK, transposer.getBlockPos(), RelativeSide.LEFT.getDirection(transposer.getDirection()));
        test.assertTrue(fluid != null && items != null && fluid.fill(new FluidStack(Fluids.WATER, 1_000), FluidAction.EXECUTE) == 1_000
                        && items.insertItem(0, blue, false).isEmpty(), "The normal items and fluid ports must take the powder and water");
        transposer.energy().setEnergy(2_000);
        test.runAfterDelay(44, () -> {
            test.assertTrue(ItemStack.matches(transposer.getInventorySlots(null).get(1).getStack(), new ItemStack(Items.BLUE_CONCRETE))
                            && transposer.inputTank().isEmpty() && transposer.energy().getEnergy() == 0,
                    "The existing transposer must harden the powder with its usual dose");
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "foundationIndustry", timeoutTicks = 25)
    public static void solidAlloysAndOrganicBlocksUseTheirMaterialPropertiesInTheWorld(GameTestHelper test) {
        var level = test.getLevel();
        var source = test.absolutePos(MACHINE).above(140);
        var lamp = source.east();
        var lumium = source.south();
        var enderium = lumium.east(2);
        var sulfur = source.above(3);
        level.setBlockAndUpdate(lamp, Blocks.REDSTONE_LAMP.defaultBlockState());
        level.setBlockAndUpdate(source, FoundationMaterials.block("signalum_block").defaultBlockState());
        level.setBlockAndUpdate(lumium, FoundationMaterials.block("lumium_block").defaultBlockState());
        level.setBlockAndUpdate(enderium, FoundationMaterials.block("enderium_block").defaultBlockState());
        var sulfurState = FoundationMaterials.block("sulfur_block").defaultBlockState();
        level.setBlockAndUpdate(sulfur, sulfurState);
        test.assertTrue(sulfurState.isFireSource(level, sulfur, Direction.UP) && !sulfurState.isFireSource(level, sulfur, Direction.EAST),
                "Packed sulfur supports a permanent fire on its top only");
        var undead = EntityType.ZOMBIE.create(level);
        var living = EntityType.COW.create(level);
        var enderman = EntityType.ENDERMAN.create(level);
        touch(undead, lumium);
        touch(living, lumium);
        touch(enderman, enderium);
        test.assertTrue(undead.isOnFire() && !living.isOnFire()
                        && NeoForge.EVENT_BUS.post(new EntityTeleportEvent.EnderEntity(enderman, 2D, 80D, 2D)).isCanceled()
                        && !NeoForge.EVENT_BUS.post(new EntityTeleportEvent.TeleportCommand(enderman, 2D, 80D, 2D)).isCanceled(),
                "Actual solid alloy contact must ignite only undead or interrupt natural ender movement");

        test.runAfterDelay(6, () -> {
            test.assertTrue(level.getBlockState(lamp).getValue(BlockStateProperties.LIT)
                            && level.getBlockState(lumium).getLightEmission() == 15
                            && level.getBlockState(enderium).getLightEmission() == 3,
                    "Signalum must power a real adjacent lamp and both other alloys must use the advertised light values");
            test.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "foundationIndustry")
    public static void sulfurBlocksKeepTheirFurnaceBurnTime(GameTestHelper test) {
        var stack = material("sulfur_block");
        test.assertTrue(stack.getItem().getBurnTime(stack, RecipeType.SMELTING) == 12_000, "Furnace burn time must match the material");
        test.succeed();
    }

    private static void touch(Entity entity, BlockPos block) {
        entity.setPos(block.getX() + 0.4, block.getY() + 1.05, block.getZ() + 0.5);
        entity.move(MoverType.SELF, new Vec3(0.1, -0.1, 0));
    }

    private static ItemStack craft(GameTestHelper test, int width, List<ItemStack> ingredients) {
        var level = test.getLevel();
        var input = CraftingInput.of(width, width, ingredients);
        return level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow().value().assemble(input, level.registryAccess());
    }

    private static ItemStack material(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(FoundationMaterials.id(id)));
    }

    private static ItemStack vanilla(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(id)));
    }
}
