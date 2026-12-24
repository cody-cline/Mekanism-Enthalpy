package dev.mekenthalpy.tests;

import dev.mekenthalpy.fluid.PotionFluid;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.item.filter.IngressFilter;
import dev.mekenthalpy.item.filter.IngressFilterItem;
import dev.mekenthalpy.machine.FluidTransposerBlocks;
import dev.mekenthalpy.machine.FluidTransposerTile;
import dev.mekenthalpy.menu.MachineAugmentControl;
import mekanism.common.inventory.container.tile.MekanismTileContainer;
import dev.mekenthalpy.menu.IngressFilterMenu;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.RelativeSide;
import mekanism.api.fluid.IExtendedFluidHandler;
import mekanism.common.lib.transmitter.ConnectionType;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tile.TileEntityFluidTank;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.factory.TileEntityItemStackToItemStackFactory;
import mekanism.common.tile.transmitter.TileEntityLogisticalTransporter;
import mekanism.common.tile.transmitter.TileEntityMechanicalPipe;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class IngressFilterTest {
    private static final BlockPos MACHINE = new BlockPos(1, 1, 1);

    @GameTest(template = "phase2", batch = "ingressItemTransport", timeoutTicks = 265)
    public static void nativeFactoryUpgradeRetainsFilterAndRealTransporterRespectsIt(GameTestHelper test) {
        var world = test.getLevel();
        var pos = test.absolutePos(MACHINE);
        test.setBlock(MACHINE, MekanismBlocks.ENERGIZED_SMELTER.get());
        var smelter = (TileEntityMekanism) world.getBlockEntity(pos);
        var itemPart = IngressFilterItem.ITEM.toStack();
        var rawIron = new ItemStack(Items.RAW_IRON, 8);
        var markedIron = new ItemStack(Items.RAW_IRON, 4);
        markedIron.set(DataComponents.CUSTOM_NAME, Component.literal("Marked"));
        IngressFilterItem.write(itemPart, IngressFilter.OPEN.withItem(14, rawIron).withFlags(IngressFilter.ALLOW | IngressFilter.EXACT));
        install(test, smelter, 0, itemPart);
        var player = InnovationEquipmentTest.player(test);
        try {
            var installer = MekanismItems.BASIC_TIER_INSTALLER.asStack();
            player.setItemInHand(InteractionHand.MAIN_HAND, installer);
            var hit = new BlockHitResult(Vec3.atCenterOf(pos), smelter.getDirection(), pos, false);
            test.assertTrue(installer.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction(),
                    "The real tier installer must move the filter with the factory");
        } finally {
            world.getServer().getPlayerList().remove(player);
        }
        var factory = (TileEntityItemStackToItemStackFactory) world.getBlockEntity(pos);
        var part = MachineUpgrades.augment(factory, 0);
        test.assertTrue(factory != smelter && IngressFilterItem.read(part).item(14).is(Items.RAW_IRON), "The exact preset must survive native replacement");
        var side = RelativeSide.LEFT.getDirection(factory.getDirection());
        factory.getConfig().getConfig(TransmissionType.ITEM).setDataType(DataType.INPUT, RelativeSide.LEFT);
        var inlet = world.getCapability(Capabilities.ItemHandler.BLOCK, pos, side);
        test.assertTrue(inlet != null && !inlet.isItemValid(0, markedIron) && inlet.insertItem(0, markedIron, true).getCount() == 4
                        && inlet.insertItem(0, rawIron, true).isEmpty(),
                "Mek capability validity and simulation must apply the same exact item rules without insertion");
        var pipePos = pos.relative(side);
        var chestPos = pipePos.relative(side);
        world.setBlockAndUpdate(chestPos, Blocks.CHEST.defaultBlockState());
        world.setBlockAndUpdate(pipePos, MekanismBlocks.ADVANCED_LOGISTICAL_TRANSPORTER.get().defaultBlockState());
        var chest = (ChestBlockEntity) world.getBlockEntity(chestPos);
        var pipe = (TileEntityLogisticalTransporter) world.getBlockEntity(pipePos);
        chest.setItem(0, markedIron);
        chest.setItem(1, new ItemStack(Items.RAW_GOLD, 7));
        chest.setItem(2, rawIron);
        pipe.getTransmitter().setConnectionTypeRaw(side, ConnectionType.PULL);
        test.runAfterDelay(100, () -> {
            test.assertTrue(chest.getItem(0).getCount() == 4 && chest.getItem(1).getCount() == 7 && chest.getItem(2).isEmpty()
                            && factory.getInventorySlots(side).stream().mapToInt(slot -> slot.getCount()).sum() == 8,
                    "Only eight plain raw iron may travel across the actual logistics transporter");
            var openSlot = factory.getInventorySlots(side).stream().filter(slot -> slot.isEmpty()).findFirst().orElseThrow();
            var manualGold = new ItemStack(Items.RAW_GOLD);
            test.assertTrue(openSlot.insertItem(manualGold, Action.EXECUTE, AutomationType.MANUAL).isEmpty(),
                    "The same machine must still accept hand-loaded ingredients");
            var removed = MachineUpgrades.removeAugment(factory, 0);
            test.assertTrue(IngressFilterItem.read(removed).flags() == (IngressFilter.ALLOW | IngressFilter.EXACT), "Uninstalling must return the original settings");
            test.runAfterDelay(120, () -> {
                test.assertTrue(chest.isEmpty() && factory.getInventorySlots(side).stream().mapToInt(slot -> slot.getCount()).sum() == 20,
                        "A cached native capability must resume the original admissions after the filter is removed");
                test.succeed();
            });
        });
    }

    @GameTest(template = "phase2", batch = "ingressFluidTransport", timeoutTicks = 170)
    public static void nativeMechanicalPipePreservesRejectedFluidAndDeliversAfterEdit(GameTestHelper test) {
        var world = test.getLevel();
        var pos = test.absolutePos(MACHINE);
        test.setBlock(MACHINE, FluidTransposerBlocks.Variant.MACHINE.block());
        var tile = (FluidTransposerTile) world.getBlockEntity(pos);
        var side = RelativeSide.BACK.getDirection(tile.getDirection());
        var inlet = (IExtendedFluidHandler) world.getCapability(Capabilities.FluidHandler.BLOCK, pos, side);
        var lava = new FluidStack(Fluids.LAVA, 750);
        var water = new FluidStack(Fluids.WATER, 250);
        test.assertTrue(inlet != null && inlet.fill(lava, FluidAction.SIMULATE) == 750, "The native capability must normally accept lava");
        var part = IngressFilterItem.FLUID.toStack();
        IngressFilterItem.write(part, IngressFilter.OPEN.withFluid(14, water).withFlags(IngressFilter.ALLOW));
        install(test, tile, 0, part);
        test.assertTrue(!inlet.isFluidValid(0, lava) && inlet.fill(lava, FluidAction.SIMULATE) == 0
                        && inlet.insertFluid(0, lava, Action.EXECUTE).getAmount() == 750 && inlet.fill(water, FluidAction.SIMULATE) == 250,
                "Whole-handler and single-tank insertion must both honor the active filter");
        var pipePos = pos.relative(side);
        var sourcePos = pipePos.relative(side);
        world.setBlockAndUpdate(sourcePos, MekanismBlocks.BASIC_FLUID_TANK.get().defaultBlockState());
        world.setBlockAndUpdate(pipePos, MekanismBlocks.ADVANCED_MECHANICAL_PIPE.get().defaultBlockState());
        var source = (TileEntityFluidTank) world.getBlockEntity(sourcePos);
        var pipe = (TileEntityMechanicalPipe) world.getBlockEntity(pipePos);
        source.fluidTank.setStack(lava);
        pipe.getTransmitter().setConnectionTypeRaw(side, ConnectionType.PULL);
        test.runAfterDelay(50, () -> {
            test.assertTrue(tile.inputTank().isEmpty() && source.fluidTank.getFluidAmount() + pipe.getTransmitter().getBufferWithFallback().getAmount() == 750,
                    "Rejected lava must stay upstream or in the network without any appearing in the transposer");
            var installed = MachineUpgrades.augment(tile, 0);
            var next = IngressFilterItem.read(installed).withFluid(14, lava);
            test.assertTrue(MachineUpgrades.editInstalledFilter(tile, 0, installed, next) && inlet.fill(lava, FluidAction.SIMULATE) == 750,
                    "Changing the installed preset must immediately update the cached native capability");
            test.runAfterDelay(75, () -> {
                test.assertTrue(FluidStack.matches(tile.inputTank().getFluid(), lava) && source.fluidTank.isEmpty()
                                && pipe.getTransmitter().getBufferWithFallback().isEmpty(),
                        "Exactly 750 mB must enter the newly allowed tank through the same pipe");
                test.succeed();
            });
        });
    }

    @GameTest(template = "phase2", batch = "ingressFilterMenu")
    public static void heldAndInstalledMenusShareACarriedPresetAndRejectStaleEdits(GameTestHelper test) {
        var world = test.getLevel();
        var pos = test.absolutePos(MACHINE);
        test.setBlock(MACHINE, FluidTransposerBlocks.Variant.MACHINE.block());
        var tile = (FluidTransposerTile) world.getBlockEntity(pos);
        var player = InnovationEquipmentTest.player(test);
        try {
            player.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + 2);
            var filter = IngressFilterItem.FLUID.toStack();
            player.setItemInHand(InteractionHand.MAIN_HAND, filter);
            filter.use(world, player, InteractionHand.MAIN_HAND);
            var held = (IngressFilterMenu) player.containerMenu;
            var bucket = new ItemStack(Items.WATER_BUCKET);
            held.setCarried(bucket);
            test.assertTrue(held.clickMenuButton(player, 14) && held.clickMenuButton(player, IngressFilterMenu.TOGGLE_LIST)
                            && held.clickMenuButton(player, IngressFilterMenu.TOGGLE_EXACT) && held.getCarried() == bucket
                            && FluidStack.matches(held.view().fluid(14), new FluidStack(Fluids.WATER, 1))
                            && !held.clickMenuButton(player, IngressFilterMenu.TOGGLE_EXACT + 1),
                    "The real air-use menu must bind the held filter, sample without consuming, and reject invalid buttons");
            held.setCarried(ItemStack.EMPTY);
            player.closeContainer();
            var restored = InnovationEquipmentTest.reload(test, filter);
            var night = PotionFluid.dose(new PotionContents(Potions.LONG_NIGHT_VISION), 250);
            var healing = PotionFluid.dose(new PotionContents(Potions.HEALING), 250);
            IngressFilterItem.write(restored, IngressFilterItem.read(restored).withFluid(14, night));
            install(test, tile, 0, restored);
            var side = RelativeSide.BACK.getDirection(tile.getDirection());
            var inlet = world.getCapability(Capabilities.FluidHandler.BLOCK, pos, side);
            test.assertTrue(inlet.fill(healing, FluidAction.EXECUTE) == 0 && inlet.fill(night, FluidAction.EXECUTE) == 250,
                    "Equal potion fluid types must separate by their saved effect components");
            var augments = new MekanismTileContainer<>(FluidTransposerBlocks.MENU, 27, player.getInventory(), tile);
            player.containerMenu = augments;
            MachineAugmentControl.handle(player, new MachineAugmentControl.PartClick(augments.containerId, 1, true));
            var installed = (IngressFilterMenu) player.containerMenu;
            test.assertTrue(FluidStack.isSameFluidSameComponents(installed.view().fluid(14), night)
                            && installed.clickMenuButton(player, IngressFilterMenu.TOGGLE_EXACT),
                    "The ordinary right-click on an installed socket must open its actual preset");
            tile.inputTank().setEmpty();
            test.assertTrue(inlet.fill(healing, FluidAction.EXECUTE) == 250, "Items and fluids can use type-only matching after editing the settings");
            var removed = MachineUpgrades.removeAugment(tile, 0);
            test.assertTrue(IngressFilterItem.read(removed).flags() == IngressFilter.ALLOW
                            && !installed.clickMenuButton(player, IngressFilterMenu.CLEAR + 14),
                    "Closing or removing the socket must invalidate stale edit requests without losing the preset");
            test.succeed();
        } finally {
            world.getServer().getPlayerList().remove(player);
        }
    }

    private static void install(GameTestHelper test, TileEntityMekanism tile, int index, ItemStack part) {
        test.assertTrue(MachineUpgrades.installComponent(tile, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack())
                        == MachineUpgrades.InstallResult.INSTALLED && MachineUpgrades.installAugment(tile, index, part)
                        == MachineUpgrades.InstallResult.INSTALLED,
                "The actual machine must support the datapack augment and integral tier");
    }
}
