package dev.mekenthalpy.integration.mekanism;

import dev.mekenthalpy.config.UpgradeServerConfig;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.math.BigDecimal;
import java.math.RoundingMode;
import mekanism.common.capabilities.energy.FixedUsageEnergyContainer;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.interfaces.ISideConfiguration;
import mekanism.common.tile.prefab.TileEntityProgressMachine;
import mekanism.common.tile.prefab.TileEntityRecipeMachine;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Additional Mek Energistics processors. Their ME pattern inventories and grid power source stay with the addon. */
public final class MeSingleMachine {
    private static final TagKey<Block> PROCESSORS = TagKey.create(Registries.BLOCK, ResourceLocation.parse("mekenthalpy:me_single_processors"));

    private MeSingleMachine() {
    }

    public static boolean supports(BlockEntity tile) {
        return tile instanceof TileEntityMekanism && tile.getBlockState().is(PROCESSORS);
    }

    public static boolean unpowered(TileEntityMekanism tile) {
        return supports(tile) && tile.getEnergyContainers(null).isEmpty();
    }

    public static boolean acceptsEfficiency(BlockEntity tile) {
        // Electrolysis has a fixed cost per operation. Discounting it can make hydrogen a net energy source.
        return tile instanceof TileEntityMekanism machine && machine.getEnergyContainers(null).stream()
                .anyMatch(e -> e instanceof AugmentableEnergyBuffer && !(e instanceof FixedUsageEnergyContainer<?>));
    }

    public static boolean hasInput(TileEntityMekanism machine, TransmissionType type) {
        if (!supports(machine)) return true;
        if (!(machine instanceof ISideConfiguration side) || side.getConfig() == null) return false;
        var info = side.getConfig().getConfig(type);
        if (info == null) return false;
        for (var data : info.getSupportedDataTypes()) {
            var slot = info.getSlotInfo(data);
            if (slot != null && slot.canInput()) return true;
        }
        return false;
    }

    public static boolean continuous(BlockEntity tile) {
        return tile instanceof TileEntityRecipeMachine<?> && !(tile instanceof TileEntityProgressMachine<?>)
                && (supports(tile) && !unpowered((TileEntityMekanism) tile) || MekanismMachineSupport.isNativeSingle(tile));
    }

    public static int operations(TileEntityMekanism tile, int nativeOperations) {
        if (nativeOperations <= 0 || !LaneStats.active(tile)) return nativeOperations;
        double speed = LaneStats.of(tile).stats(0).processingBoost().speed();
        // Mekanism's speed upgrades took these machines to 256 operations at 10 times the speed of other machines.
        double rate = speed <= 10 ? Math.pow(speed, Math.log10(256)) : 25.6 * speed;
        int limit = UpgradeServerConfig.limits().maxProcessingOperationsPerTick();
        return Math.max(nativeOperations, (int) Math.min(limit, Math.round(nativeOperations * rate)));
    }

    public static long operationCost(BlockEntity tile, MachineUpgrades.Stats stats, long cost) {
        // CachedRecipe debits once per operation. Apply only the per-batch penalty, not the full power twice.
        // Electrolysis always pays the normal price, or burning its hydrogen could make free power.
        return tile instanceof TileEntityMekanism machine && MekanismMachineSupport.firstEnergy(machine) instanceof FixedUsageEnergyContainer<?>
                ? cost : stats.processingOperationEnergy(cost);
    }

    public static float solarRate(TileEntityMekanism tile, float rate) {
        if (rate <= 0 || !supports(tile) || !LaneStats.active(tile)) return rate;
        var boost = MachineUpgrades.stats(tile).processingBoost();
        return Math.max(rate, (float) Math.min(UpgradeServerConfig.limits().maxProcessingOperationsPerTick(), rate / boost.time().doubleValue()));
    }

    public static BigDecimal rate(MachineUpgrades.Stats stats) {
        return BigDecimal.ONE.divide(stats.processingBoost().time(), 6, RoundingMode.HALF_UP);
    }
}
