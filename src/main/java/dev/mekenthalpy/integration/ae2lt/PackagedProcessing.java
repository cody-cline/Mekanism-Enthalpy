package dev.mekenthalpy.integration.ae2lt;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import com.moakiee.ae2lt.packaged.blockentity.PackagedPatternProviderBlockEntity;
import com.moakiee.ae2lt.packaged.item.MultiblockAdapterItem;
import com.moakiee.ae2lt.packaged.logic.multiblock.AdapterRegistration;
import com.moakiee.ae2lt.packaged.logic.multiblock.DispatchPlan;
import com.moakiee.ae2lt.packaged.logic.multiblock.InsertionStrategy;
import com.moakiee.ae2lt.packaged.logic.multiblock.MultiblockAdapter;
import com.moakiee.ae2lt.packaged.logic.multiblock.MultiblockAdapterRegistry;
import com.moakiee.ae2lt.packaged.logic.multiblock.TargetSlot;
import com.moakiee.ae2lt.packaged.logic.multiblock.binding.BindingMode;
import com.moakiee.ae2lt.packaged.logic.multiblock.binding.BindingResult;
import com.moakiee.ae2lt.packaged.patternprovider.AllowedOutputFilter;
import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.machine.FluidTransposerTile;
import dev.mekenthalpy.machine.InductionReclaimerTile;
import dev.mekenthalpy.machine.OrganicInfuserTile;
import dev.mekenthalpy.machine.RockMelterTile;
import dev.mekenthalpy.machine.SolidProcessorTile;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jetbrains.annotations.Nullable;

/** Optional AE2LT PP bridge. Only the provider handles crafting requests, retries and return storage. */
public final class PackagedProcessing implements MultiblockAdapter {
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, "processing");

    public static void register(IEventBus bus) {
        var items = DeferredRegister.createItems(Enthalpy.MOD_ID);
        items.register("processing_packaged_core", () -> new MultiblockAdapterItem(new Item.Properties(), ID, Set.of(ID)) {
            @Override
            public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
                super.appendHoverText(stack, context, lines, flag);
                lines.add(Component.translatable("tooltip.mekenthalpy.processing_packaged_core").withStyle(ChatFormatting.GRAY));
            }
        });
        items.register(bus);
        bus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(() ->
                MultiblockAdapterRegistry.register(AdapterRegistration.of(ID, new PackagedProcessing()))));
    }

    @Override
    public int priority() {
        return 0;
    }

    @Override
    public ResourceLocation requiredAdapterId(ServerLevel level, BlockPos pos) {
        return ID;
    }

    @Override
    public boolean recognizesMain(ServerLevel level, BlockPos pos, BlockEntity tile) {
        return tile instanceof SolidProcessorTile || tile instanceof InductionReclaimerTile || tile instanceof OrganicInfuserTile
                || tile instanceof RockMelterTile || tile instanceof FluidTransposerTile
                || tile instanceof dev.mekenthalpy.machine.AutomationTile automation
                    && switch (automation.variant()) {
                        case ARCANE, FABRICATOR -> true;
                        default -> false;
                    };
    }

    @Override
    public @Nullable BindingResult bind(ServerLevel level, BlockPos pos, IPatternDetails pattern) {
        if (!level.isLoaded(pos) || !pattern.supportsPushInputsToExternalInventory()
                || pattern.getInputs().length == 0 || pattern.getOutputs().isEmpty()) return null;
        var tile = level.getBlockEntity(pos);
        if (tile == null || !recognizesMain(level, pos, tile)) return null;
        for (var input : pattern.getInputs()) {
            for (var possible : input.getPossibleInputs()) if (!supported(possible.what())) return null;
        }
        for (var stack : pattern.getOutputs()) if (!supported(stack.what())) return null;
        return new BindingResult(tile.getType(), BindingMode.REAL);
    }

    private static boolean supported(AEKey key) {
        return key instanceof AEItemKey || key instanceof AEFluidKey;
    }

    @Override
    public boolean canDispatch(ServerLevel level, BlockPos pos, Object handle) {
        if (!(handle instanceof BlockEntityType<?>) || !level.isLoaded(pos)) return false;
        var tile = level.getBlockEntity(pos);
        return tile != null && tile.getType() == handle && recognizesMain(level, pos, tile);
    }

    // Use only the actual shared face. Neither internal null-side access nor a different
    // configured face is a fallback when the provider cannot insert or extract here.
    private static @Nullable Direction face(ServerLevel level, BlockPos pos, IActionSource source) {
        // The provider passes an IActionHost for its node, which may itself be a lambda.
        var owner = source.machine().map(IActionHost::getActionableNode).map(IGridNode::getOwner).orElse(null);
        if (!(owner instanceof PackagedPatternProviderBlockEntity provider)
                || provider.isRemoved() || provider.getLevel() != level
                || !MultiblockAdapterItem.stackCovers(provider.getInstalledAdapterStack(), ID)) return null;
        for (var side : Direction.values()) {
            if (pos.relative(side).equals(provider.getBlockPos())) return side;
        }
        return null;
    }

    @Override
    public @Nullable DispatchPlan planWithBinding(ServerLevel level, BlockPos pos, IPatternDetails pattern,
            KeyCounter[] inputs, Object handle, IActionSource source) {
        var side = face(level, pos, source);
        if (side == null || !canDispatch(level, pos, handle)) return null;
        var totals = new LinkedHashMap<AEKey, Long>();
        pattern.pushInputsToExternalInventory(inputs, (key, amount) -> totals.merge(key, amount, Math::addExact));
        var batch = new ArrayList<GenericStack>();
        for (var entry : totals.entrySet()) {
            if (!supported(entry.getKey()) || entry.getValue() <= 0 || entry.getValue() > Integer.MAX_VALUE) return null;
            batch.add(new GenericStack(entry.getKey(), entry.getValue()));
        }
        if (batch.isEmpty()) return null;
        // A single shared target preserves AE's insertion order and MKE's combined input routing.
        // The provider's multi-port batch queue requires distinct positions for its inputs.
        var port = new TargetSlot(level, pos, side, List.copyOf(batch), InsertionStrategy.STANDARD);
        return new DispatchPlan(List.of(port), null);
    }

    @Override
    public List<GenericStack> extractOutputs(ServerLevel level, BlockPos pos, AllowedOutputFilter filter, IActionSource source) {
        var side = face(level, pos, source);
        if (side == null || filter.isEmpty() || !level.isLoaded(pos)
                || !recognizesMain(level, pos, level.getBlockEntity(pos))) return List.of();
        var returned = new ArrayList<GenericStack>();
        var items = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, side);
        if (items != null) {
            for (int i = 0; i < items.getSlots(); i++) {
                var stack = items.extractItem(i, Integer.MAX_VALUE, true);
                if (stack.isEmpty() || !filter.matches(AEItemKey.of(stack))) continue;
                var extracted = items.extractItem(i, stack.getCount(), false);
                if (!extracted.isEmpty()) returned.add(new GenericStack(AEItemKey.of(extracted), extracted.getCount()));
            }
        }
        var fluids = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, side);
        if (fluids != null) {
            for (int i = 0; i < fluids.getTanks(); i++) {
                var stack = fluids.getFluidInTank(i);
                if (stack.isEmpty() || !filter.matches(AEFluidKey.of(stack))) continue;
                var extracted = fluids.drain(stack.copy(), IFluidHandler.FluidAction.EXECUTE);
                if (!extracted.isEmpty()) returned.add(new GenericStack(AEFluidKey.of(extracted), extracted.getAmount()));
            }
        }
        return returned;
    }
}
