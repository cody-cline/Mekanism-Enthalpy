package dev.mekenthalpy.tests;

import dev.mekenthalpy.integration.mekanism.AugmentableChemicalTank;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import dev.mekenthalpy.upgrade.MachineUpgrades.InstallResult;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.RelativeSide;
import mekanism.api.chemical.ChemicalStack;
import mekanism.common.content.blocktype.FactoryType;
import mekanism.common.lib.transmitter.ConnectionType;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.registries.MekanismChemicals;
import mekanism.common.registries.MekanismItems;
import mekanism.common.tier.FactoryTier;
import mekanism.common.tile.TileEntityChemicalTank;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.machine.TileEntityMetallurgicInfuser;
import mekanism.common.tile.transmitter.TileEntityPressurizedTube;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class NativeChemicalCapacityTest {
    @GameTest(template = "phase2", batch = "chemicalCapacity", timeoutTicks = 45)
    public static void allFourNativeFamiliesAndTheirTiersKeepValidationAndOverCapacityCounts(GameTestHelper test) {
        var level = test.getLevel();
        var families = List.of(
                new Family(MekanismBlocks.OSMIUM_COMPRESSOR.get(), FactoryType.COMPRESSING, MekanismChemicals.OSMIUM.asStack(1)),
                new Family(MekanismBlocks.PURIFICATION_CHAMBER.get(), FactoryType.PURIFYING, MekanismChemicals.OXYGEN.asStack(1)),
                new Family(MekanismBlocks.CHEMICAL_INJECTION_CHAMBER.get(), FactoryType.INJECTING, MekanismChemicals.HYDROGEN_CHLORIDE.asStack(1)),
                new Family(MekanismBlocks.METALLURGIC_INFUSER.get(), FactoryType.INFUSING, MekanismChemicals.REDSTONE.asStack(1)));
        var relative = test.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new ChunkPos(relative);
        var origin = new BlockPos(chunk.getMinBlockX() + 2, relative.getY() + 95, chunk.getMinBlockZ() + 2);
        test.assertTrue(level.getRecipeManager().byKey(ResourceLocation.parse("mekenthalpy:chemical_capacity_augment")).isPresent(),
                "Expansion needs its shipped survival recipe");
        for (int row = 0; row < families.size(); row++) {
            var family = families.get(row);
            var variants = new ArrayList<Block>();
            variants.add(family.single());
            for (var tier : FactoryTier.values()) {
                variants.add(MekanismBlocks.getFactory(tier, family.type()).get());
            }
            for (int column = 0; column < variants.size(); column++) {
                var pos = origin.offset(column * 2, 0, row * 2);
                var block = variants.get(column);
                level.setBlockAndUpdate(pos, block.defaultBlockState());
                var tile = (TileEntityMekanism) level.getBlockEntity(pos);
                var tank = tile.getChemicalTanks(null).getFirst();
                long base = tank.getCapacity();
                var energy = tile.getEnergyContainers(null).getFirst();
                long nativeEnergy = energy.getMaxEnergy();
                test.assertTrue(tank instanceof AugmentableChemicalTank && base > 0 && tank.isValid(family.chemical()),
                        "The actual native input tank must keep its chemical validator for " + block);
                equip(test, tile);
                test.assertTrue(tank.getCapacity() == base * 3 && energy.getMaxEnergy() == nativeEnergy * 6,
                        "The two separate capacity attributes must apply to " + block);
                long supplied = base * 3;
                var full = family.chemical().copyWithAmount(supplied);
                test.assertTrue(tank.insert(full, Action.EXECUTE, AutomationType.EXTERNAL).isEmpty(),
                        "The normal chemical automation input must accept the expanded quantity for " + block);
                MachineUpgrades.removeComponent(tile);
                test.assertTrue(tank.getStored() == supplied && tank.getCapacity() == base && tank.getNeeded() == 0
                                && tank.insert(family.chemical().copy(), Action.EXECUTE, AutomationType.EXTERNAL).getAmount() == 1
                                && tank.growStack(1, Action.EXECUTE) == 0
                                && tank.shrinkStack(1, Action.SIMULATE) == 1 && tank.getStored() == supplied
                                && tank.shrinkStack(1, Action.EXECUTE) == 1 && tank.getStored() == supplied - 1,
                        "Lowering capacity must neither admit more chemical nor clip the reserve when one unit is withdrawn for " + block);
            }
        }
        test.succeed();
    }

    @GameTest(template = "phase2", batch = "chemicalCapacity", timeoutTicks = 160)
    public static void nativeTubeTransferInstallerAndDismantlePreserveTheSameChemical(GameTestHelper test) {
        var level = test.getLevel();
        var relative = new BlockPos(1, 1, 1);
        test.setBlock(relative, MekanismBlocks.METALLURGIC_INFUSER.get());
        TileEntityMetallurgicInfuser machine = test.getBlockEntity(relative);
        var tank = machine.getChemicalTanks(null).getFirst();
        long base = tank.getCapacity();
        equip(test, machine);
        var pos = machine.getBlockPos();
        var inputSide = RelativeSide.BACK;
        machine.getConfig().getConfig(TransmissionType.CHEMICAL).setDataType(DataType.INPUT, inputSide);
        machine.getConfig().sideChanged(TransmissionType.CHEMICAL, inputSide);
        var feed = inputSide.getDirection(machine.getDirection());
        var pipe = pos.relative(feed);
        var sourcePos = pos.relative(feed, 2);
        level.setBlockAndUpdate(sourcePos, MekanismBlocks.BASIC_CHEMICAL_TANK.get().defaultBlockState());
        var source = (TileEntityChemicalTank) level.getBlockEntity(sourcePos);
        var sourceConfig = source.getConfig().getConfig(TransmissionType.CHEMICAL);
        var outlet = RelativeSide.fromDirections(source.getDirection(), feed.getOpposite());
        sourceConfig.setDataType(DataType.OUTPUT, outlet);
        source.getConfig().sideChanged(TransmissionType.CHEMICAL, outlet);
        sourceConfig.setEjecting(false);
        source.getChemicalTanks(null).getFirst().setStack(MekanismChemicals.REDSTONE.asStack(base * 3));
        level.setBlockAndUpdate(pipe, MekanismBlocks.ADVANCED_PRESSURIZED_TUBE.get().defaultBlockState());
        var tube = (TileEntityPressurizedTube) level.getBlockEntity(pipe);
        tube.getTransmitter().setConnectionTypeRaw(feed, ConnectionType.PULL);
        tube.getTransmitter().onModeChange(feed);
        tube.getTransmitter().refreshConnections();
        test.runAfterDelay(75, () -> {
            long inTube = tube.getTransmitter().getBufferWithFallback().getAmount();
            long inSource = source.getChemicalTanks(null).getFirst().getStored();
            test.assertTrue(tank.getStored() == base * 3 && inTube == 0 && inSource == 0,
                    "Native tube delivery expected " + base * 3 + " in the processor, got " + tank.getStored()
                            + ", with " + inTube + " in the tube and " + inSource + " at the source");
            var owner = test.makeMockServerPlayerInLevel();
            NetworkRegistry.configureMockConnection(owner.connection.getConnection());
            try {
                owner.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2);
                owner.setItemInHand(InteractionHand.MAIN_HAND, MekanismItems.BASIC_TIER_INSTALLER.asStack());
                var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
                var result = MekanismItems.BASIC_TIER_INSTALLER.get().useOn(new UseOnContext(owner, InteractionHand.MAIN_HAND, hit));
                test.assertTrue(result.consumesAction() && level.getBlockState(pos).is(MekanismBlocks.getFactory(FactoryTier.BASIC, FactoryType.INFUSING).get()),
                        "The real basic installer must form the native infusing factory");
            } finally {
                level.getServer().getPlayerList().remove(owner);
            }
            var factory = (TileEntityMekanism) level.getBlockEntity(pos);
            var factoryTank = factory.getChemicalTanks(null).getFirst();
            test.assertTrue(factoryTank.getStored() == base * 3
                            && MachineUpgrades.augment(factory, 0).is(EnthalpyItems.CHEMICAL_CAPACITY_AUGMENT.get()),
                    "Factory migration must keep both expanded chemical stock and the installed augment");
            long fullFactory = factoryTank.getCapacity();
            test.assertTrue(factoryTank.insert(MekanismChemicals.REDSTONE.asStack(factoryTank.getNeeded()),
                    Action.EXECUTE, AutomationType.EXTERNAL).isEmpty(), "The native factory must fill to its extended limit");
            MachineUpgrades.removeComponent(factory);
            var moved = (TileEntityMekanism) Dismantling.dismantleAndPlace(test, factory);
            var saved = moved.saveWithFullMetadata(level.registryAccess());
            var readBack = (TileEntityMekanism) BlockEntity.loadStatic(pos, moved.getBlockState(), saved, level.registryAccess());
            level.setBlockEntity(readBack);
            var loaded = readBack.getChemicalTanks(null).getFirst();
            test.assertTrue(loaded.getStored() == fullFactory && loaded.isTypeEqual(MekanismChemicals.REDSTONE.asStack(1))
                            && MachineUpgrades.augment(readBack, 0).is(EnthalpyItems.CHEMICAL_CAPACITY_AUGMENT.get())
                            && loaded.getCapacity() == fullFactory / 3,
                    "The physical drop and block-entity readback must carry one intact chemical stock and the inactive augment");
            test.succeed();
        });
    }

    private static void equip(GameTestHelper test, TileEntityMekanism tile) {
        test.assertTrue(MachineUpgrades.installComponent(tile, EnthalpyItems.ABYSSAL_INTEGRAL_COMPONENT.toStack()) == InstallResult.INSTALLED
                        && MachineUpgrades.installAugment(tile, 0, EnthalpyItems.CHEMICAL_CAPACITY_AUGMENT.toStack()) == InstallResult.INSTALLED,
                "Expected this Mekanism device to accept the two parts");
    }

    private record Family(Block single, FactoryType type, ChemicalStack chemical) {
    }
}
