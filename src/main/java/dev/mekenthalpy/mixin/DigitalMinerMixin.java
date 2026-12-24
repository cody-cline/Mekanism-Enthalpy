package dev.mekenthalpy.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.mekenthalpy.integration.mekanism.DelayedMachine;
import dev.mekenthalpy.miner.MinerBridge;
import dev.mekenthalpy.miner.VirtualMiner;
import java.util.List;
import java.util.function.Function;
import mekanism.api.text.EnumColor;
import mekanism.common.content.network.transmitter.LogisticalTransporterBase;
import mekanism.common.inventory.container.MekanismContainer;
import mekanism.common.lib.inventory.TransitRequest;
import mekanism.common.lib.inventory.TransitRequest.TransitResponse;
import mekanism.common.tile.machine.TileEntityDigitalMiner;
import mekanism.common.util.MekanismUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.items.IItemHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TileEntityDigitalMiner.class, remap = false)
abstract class DigitalMinerMixin implements MinerBridge, DelayedMachine {
    @Unique private VirtualMiner mekenthalpy$veins;
    @Unique private int mekenthalpy$nextEjectDelay = -1;

    @Shadow private boolean running;
    @Shadow private int delayLength;
    @Shadow private void add(List<ItemStack> stacks) {
        throw new AssertionError();
    }

    @Override
    public VirtualMiner mekenthalpy$miner() {
        if (mekenthalpy$veins == null) mekenthalpy$veins = new VirtualMiner((TileEntityDigitalMiner) (Object) this);
        return mekenthalpy$veins;
    }

    @Override
    public void mekenthalpy$deliver(List<ItemStack> stacks) {
        add(stacks);
    }

    @Override
    public int mekenthalpy$nativeDelay() {
        return delayLength;
    }

    @ModifyReturnValue(method = "getDelay", at = @At("RETURN"))
    private int mekenthalpy$delay(int nativeDelay) {
        return DelayedMachine.delay((TileEntityDigitalMiner) (Object) this, nativeDelay);
    }

    // Modify only the temporary tool supplied to the original block loot roll.
    @ModifyExpressionValue(method = "getDrops", at = @At(value = "INVOKE",
            target = "Lmekanism/common/item/gear/ItemAtomicDisassembler;fullyChargedStack()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack mekenthalpy$fortune(ItemStack original) {
        var tile = (TileEntityDigitalMiner) (Object) this;
        if (tile.getSilkTouch() || mekenthalpy$miner().virtual() || !(tile.getLevel() instanceof ServerLevel level)) return original;
        int fortune = mekenthalpy$miner().upgrades().fortune();
        if (fortune == 0) return original;
        var tool = original.copy();
        level.holder(Enchantments.FORTUNE).ifPresent(enchantment -> tool.enchant(enchantment, fortune));
        return tool;
    }

    // The miner uses a bounding block and bypasses the general TileComponentEjector entirely.
    @WrapOperation(method = "onUpdateServer", at = @At(value = "INVOKE",
            target = "Lmekanism/common/lib/inventory/TransitRequest;eject(Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/core/BlockPos;Lnet/neoforged/neoforge/items/IItemHandler;ILjava/util/function/Function;)Lmekanism/common/lib/inventory/TransitRequest$TransitResponse;"))
    private TransitResponse mekenthalpy$bulkEject(TransitRequest request, BlockEntity host, BlockPos port, IItemHandler target,
                                                 int min, Function<LogisticalTransporterBase, EnumColor> color,
                                                 Operation<TransitResponse> original) {
        var rule = mekenthalpy$miner().upgrades().ejection();
        if (rule == null) return original.call(request, host, port, target, min, color);
        for (int n = 0; n < rule.requestsPerCycle() && !request.isEmpty(); n++) {
            var response = original.call(request, host, port, target, min, color);
            if (response.isEmpty()) {
                mekenthalpy$nextEjectDelay = rule.blockedTicks() - 1;
                return response;
            }
            // Commit each accepted amount exactly once before asking for another group.
            response.useAll();
            mekenthalpy$nextEjectDelay = 0;
        }
        return request.getEmptyResponse();
    }

    @ModifyConstant(method = "onUpdateServer", constant = @Constant(intValue = MekanismUtils.TICKS_PER_HALF_SECOND))
    private int mekenthalpy$ejectDelay(int original) {
        var rule = mekenthalpy$miner().upgrades().ejection();
        int delay = mekenthalpy$nextEjectDelay;
        mekenthalpy$nextEjectDelay = -1;
        return rule == null ? original : delay < 0 ? rule.idleTicks() - 1 : delay;
    }

    @Inject(method = "start", at = @At("HEAD"), cancellable = true)
    private void mekenthalpy$start(CallbackInfo ci) {
        if (mekenthalpy$miner().virtual()) {
            mekenthalpy$miner().start();
            ci.cancel();
        }
    }

    @Inject(method = "stop", at = @At("HEAD"), cancellable = true)
    private void mekenthalpy$stop(CallbackInfo ci) {
        if (mekenthalpy$miner().virtual()) {
            mekenthalpy$miner().stop();
            ci.cancel();
        }
    }

    @Inject(method = "reset", at = @At("HEAD"))
    private void mekenthalpy$reset(CallbackInfo ci) {
        if (mekenthalpy$miner().virtual()) mekenthalpy$miner().reset();
    }

    // The native running field remains false. MEK still charges its battery, handles overflow and ejects from the back.
    @ModifyArg(method = "onUpdateServer", at = @At(value = "INVOKE",
            target = "Lmekanism/common/tile/machine/TileEntityDigitalMiner;setActive(Z)V"), index = 0)
    private boolean mekenthalpy$advance(boolean physicalActive) {
        return mekenthalpy$miner().virtual() ? mekenthalpy$miner().tick() : physicalActive;
    }

    @ModifyReturnValue(method = "isRunning", at = @At("RETURN"))
    private boolean mekenthalpy$running(boolean physical) {
        return mekenthalpy$miner().virtual() ? mekenthalpy$miner().running() : physical;
    }

    @Inject(method = "setSilkTouch", at = @At("TAIL"))
    private void mekenthalpy$refreshSilk(boolean setting, CallbackInfo ci) {
        if (mekenthalpy$veins != null) mekenthalpy$veins.invalidate();
    }

    @Inject(method = "toggleAutoPull", at = @At("HEAD"), cancellable = true)
    private void mekenthalpy$disableReplacementPull(CallbackInfo ci) {
        if (mekenthalpy$miner().virtual()) ci.cancel();
    }

    @ModifyReturnValue(method = "getDoPull", at = @At("RETURN"))
    private boolean mekenthalpy$pullState(boolean physical) {
        return physical && !mekenthalpy$miner().virtual();
    }

    @ModifyReturnValue(method = "isReplaceTarget", at = @At("RETURN"))
    private boolean mekenthalpy$replace(boolean physical) {
        return physical && !mekenthalpy$miner().virtual();
    }

    @Inject(method = "saveAdditional", at = @At("TAIL"))
    private void mekenthalpy$save(CompoundTag nbt, HolderLookup.Provider registries, CallbackInfo ci) {
        var data = mekenthalpy$miner().save();
        if (!data.isEmpty()) nbt.put(VirtualMiner.DATA, data);
    }

    @Inject(method = "loadAdditional", at = @At("TAIL"))
    private void mekenthalpy$load(CompoundTag nbt, HolderLookup.Provider registries, CallbackInfo ci) {
        mekenthalpy$miner().load(nbt.getCompound(VirtualMiner.DATA));
        if (mekenthalpy$miner().virtual()) running = false;
    }

    @Inject(method = "addConfigContainerTrackers", at = @At("TAIL"))
    private void mekenthalpy$sync(MekanismContainer menu, CallbackInfo ci) {
        mekenthalpy$miner().track(menu);
    }
}
