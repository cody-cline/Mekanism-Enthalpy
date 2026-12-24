package dev.mekenthalpy.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.mekenthalpy.integration.mekanism.ExternalMachineBatch;
import dev.mekenthalpy.integration.mekanism.ForeignFactoryTiming;
import dev.mekenthalpy.integration.mekanism.LaneStats;
import dev.mekenthalpy.integration.mekanism.MeSingleMachine;
import dev.mekenthalpy.integration.mekanism.MekanismMachineSupport;
import dev.mekenthalpy.recipe.NativeSmeltingRecipe;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.function.IntSupplier;
import mekanism.api.recipes.cache.CachedRecipe;
import mekanism.common.recipe.lookup.IRecipeLookupHandler;
import mekanism.common.recipe.lookup.monitor.RecipeCacheLookupMonitor;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.factory.TileEntityFactory;
import mekanism.common.tile.prefab.TileEntityProgressMachine;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = RecipeCacheLookupMonitor.class, remap = false)
abstract class NativeRecipeOperationsMixin {
    @Shadow @Final private IRecipeLookupHandler<?> handler;

    @ModifyReturnValue(method = "createNewCachedRecipe", at = @At("RETURN"))
    private CachedRecipe<?> mekenthalpy$useProgressMachineOperations(CachedRecipe<?> cache, @Local(argsOnly = true) int lane) {
        if (cache != null && handler instanceof TileEntityMekanism tile && MekanismMachineSupport.supportsProcessingBoost(tile)) {
            if (MeSingleMachine.continuous(tile)) {
                var nativeLimit = ((NativeRecipeOperationsAccessor) cache).mekenthalpy$baselineOperations();
                cache.setBaselineMaxOperations(() -> MeSingleMachine.operations(tile, nativeLimit.getAsInt()));
                return cache;
            }
            LaneStats.of(tile).recipe(lane, cache, cache.getRecipe() instanceof NativeSmeltingRecipe smelting ? smelting.energyMultiplier() : 1);
            if (tile instanceof TileEntityFactory<?> factory) {
                cache.setRequiredTicks(() -> LaneStats.of(tile).ticks(lane));
                ((NativeRecipeOperationsAccessor) cache).mekenthalpy$setEnergyPerTick(() -> LaneStats.recipeEnergy(factory, lane));
            }
            IntSupplier operations = switch (tile) {
                case TileEntityProgressMachine<?> machine -> machine::getOperationsPerTick;
                case ForeignFactoryTiming factory -> factory::mekenthalpy$operationsPerTick;
                case TileEntityFactory<?> factory -> () -> LaneStats.of(tile).operations(lane);
                default -> null;
            };
            if (operations == null) {
                return cache;
            }
            // Several native single machines have a timing getter but leave the cache at its default of one batch.
            var previous = ((NativeRecipeOperationsAccessor) cache).mekenthalpy$baselineOperations();
            boolean externalBatch = ((ExternalMachineBatch) cache).mekenthalpy$hasExternalBatch();
            cache.setBaselineMaxOperations(() -> {
                int baseline = previous.getAsInt();
                if (!MachineUpgrades.hasInstalledParts(tile) && !MachineUpgrades.carriesProcessingProfile(tile)) {
                    return baseline;
                }
                int adjusted = operations.getAsInt();
                return externalBatch ? (int) Math.min(Integer.MAX_VALUE, (long) baseline * adjusted) : Math.max(baseline, adjusted);
            });
        }
        return cache;
    }
}
