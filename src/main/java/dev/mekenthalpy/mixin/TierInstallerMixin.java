package dev.mekenthalpy.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.mekenthalpy.integration.mekanism.AugmentableEnergyBuffer;
import dev.mekenthalpy.integration.mekanism.GeneratorUpgradeData;
import dev.mekenthalpy.integration.mekanism.MekanismMachineSupport;
import dev.mekenthalpy.integration.mekanism.NativeStorageHolding;
import dev.mekenthalpy.item.Holding;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import mekanism.api.security.IBlockSecurityUtils;
import mekanism.common.block.attribute.Attribute;
import mekanism.common.block.attribute.AttributeEnergy;
import mekanism.common.block.prefab.BlockTile;
import mekanism.common.block.attribute.AttributeUpgradeable;
import mekanism.common.item.ItemTierInstaller;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.util.MekanismUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = ItemTierInstaller.class, remap = false)
abstract class TierInstallerMixin {
    @WrapMethod(method = "useOn")
    private InteractionResult mekenthalpy$migrateNativeUpgrades(UseOnContext context, Operation<InteractionResult> original) {
        if (!(context.getLevel() instanceof ServerLevel level) || context.getPlayer() == null
                || !(level.getBlockEntity(context.getClickedPos()) instanceof TileEntityMekanism source)) {
            return original.call(context);
        }
        boolean keepMachineState = MekanismMachineSupport.isNativeUpgradeHost(source) && MekanismMachineSupport.needsCarrying(source);
        ItemEnchantments storageEnchantments = NativeStorageHolding.supports(source)
                ? NativeStorageHolding.enchantments(source) : ItemEnchantments.EMPTY;
        if (!keepMachineState && storageEnchantments.isEmpty()) {
            return original.call(context);
        }

        ItemTierInstaller installer = (ItemTierInstaller) (Object) this;
        var state = source.getBlockState();
        AttributeUpgradeable upgradeable = Attribute.get(state, AttributeUpgradeable.class);
        Player player = context.getPlayer();
        if (upgradeable == null || Attribute.getBaseTier(state.getBlockHolder()) != installer.getFromTier()
                || installer.getFromTier() == installer.getToTier()
                || !IBlockSecurityUtils.INSTANCE.canAccess(player, level, context.getClickedPos(), source)) {
            return original.call(context);
        }

        var upgradedState = upgradeable.upgradeResult(state, installer.getToTier());
        var creativeStorage = NativeStorageHolding.creativeStorageKind(upgradedState.getBlock().asItem());
        if (creativeStorage != null && creativeStorage == NativeStorageHolding.kind(source)
                && (MachineUpgrades.hasInstalledParts(source) || Holding.present(storageEnchantments))) {
            player.displayClientMessage(Component.translatable("message.mekenthalpy.remove_parts_before_creative_storage"), true);
            return InteractionResult.FAIL;
        }
        if (GeneratorUpgradeData.handles(source) && GeneratorUpgradeData.isTieredFamily(upgradedState)) {
            if (GeneratorUpgradeData.isCreative(upgradedState) && MachineUpgrades.hasInstalledParts(source)) {
                player.displayClientMessage(Component.translatable("message.mekenthalpy.remove_parts_before_creative_generator"), true);
                return InteractionResult.FAIL;
            }
            return original.call(context);
        }
        AttributeEnergy targetEnergy = Attribute.get(upgradedState, AttributeEnergy.class);
        var sourceEnergy = keepMachineState ? MekanismMachineSupport.firstEnergy(source) : null;
        long stored = sourceEnergy == null ? 0 : sourceEnergy.getEnergy();
        if (sourceEnergy != null && !MekanismMachineSupport.isNativeEnergyCube(source) && upgradedState != state && targetEnergy != null) {
            long nativeLimit = MekanismUtils.getMaxEnergy(source, targetEnergy.getStorage());
            if (stored > nativeLimit && !(upgradedState.getBlock() instanceof BlockTile<?, ?> block
                    && block.newBlockEntity(context.getClickedPos(), upgradedState) instanceof TileEntityMekanism destination
                    && MekanismMachineSupport.isNativeUpgradeHost(destination)
                    && MekanismMachineSupport.firstEnergy(destination) instanceof AugmentableEnergyBuffer)) {
                player.displayClientMessage(Component.translatable("message.mekenthalpy.drain_before_factory"), true);
                return InteractionResult.FAIL;
            }
        }

        InteractionResult result = original.call(context);
        if (result.consumesAction() && level.getBlockEntity(context.getClickedPos()) instanceof TileEntityMekanism destination
                && destination != source) {
            if (!storageEnchantments.isEmpty() && NativeStorageHolding.supports(destination)) {
                NativeStorageHolding.applyEnchantments(destination, storageEnchantments);
            }
            if (keepMachineState && MekanismMachineSupport.isNativeUpgradeHost(destination)) {
                // Mekanism copies stored energy before restoring its native upgrade counts.
                var destinationEnergy = MekanismMachineSupport.firstEnergy(destination);
                MachineUpgrades.moveInstalledParts(source, destination);
                // The parts moved along, so a charge above the new limit stays until it is used up.
                if (sourceEnergy != null && destinationEnergy instanceof AugmentableEnergyBuffer buffer) buffer.restoreEnergy(stored);
                else if (sourceEnergy != null && destinationEnergy != null) destinationEnergy.setEnergy(stored);
            }
        }
        return result;
    }
}
