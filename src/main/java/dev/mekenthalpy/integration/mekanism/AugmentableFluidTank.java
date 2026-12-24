package dev.mekenthalpy.integration.mekanism;

import java.util.function.BiPredicate;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.IContentsListener;
import mekanism.api.functions.ConstantPredicates;
import mekanism.common.capabilities.fluid.VariableCapacityFluidTank;
import mekanism.common.inventory.container.MekanismContainer;
import mekanism.common.inventory.container.sync.SyncableInt;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.fluids.FluidStack;

public final class AugmentableFluidTank extends VariableCapacityFluidTank {
    private final TileEntityMekanism host;
    private int clientCapacity = -1;

    private AugmentableFluidTank(TileEntityMekanism host, IntSupplier base, boolean input, Predicate<FluidStack> canInsert,
                                 Predicate<FluidStack> validator, IContentsListener listener) {
        this(host, base, input ? ConstantPredicates.notExternal() : ConstantPredicates.alwaysTrueBi(),
                input ? (stack, automation) -> canInsert.test(stack) : ConstantPredicates.internalOnly(), validator, listener);
    }

    public AugmentableFluidTank(TileEntityMekanism host, IntSupplier base, BiPredicate<FluidStack, AutomationType> canExtract,
            BiPredicate<FluidStack, AutomationType> canInsert, Predicate<FluidStack> validator, IContentsListener listener) {
        super(base, canExtract, canInsert, validator, listener);
        this.host = host;
    }

    public static AugmentableFluidTank input(TileEntityMekanism host, int base, Predicate<FluidStack> validator,
                                           IContentsListener listener) {
        return input(host, base, ConstantPredicates.alwaysTrue(), validator, listener);
    }

    public static AugmentableFluidTank input(TileEntityMekanism host, int base, Predicate<FluidStack> canInsert,
                                           Predicate<FluidStack> validator, IContentsListener listener) {
        return new AugmentableFluidTank(host, () -> base, true, canInsert, validator, listener);
    }

    public static AugmentableFluidTank input(TileEntityMekanism host, IntSupplier base, Predicate<FluidStack> validator,
                                           IContentsListener listener) {
        return new AugmentableFluidTank(host, base, true, ConstantPredicates.alwaysTrue(), validator, listener);
    }

    public static AugmentableFluidTank output(TileEntityMekanism host, int base, IContentsListener listener) {
        return output(host, () -> base, ConstantPredicates.alwaysTrue(), listener);
    }

    public static AugmentableFluidTank output(TileEntityMekanism host, IntSupplier base, Predicate<FluidStack> validator,
                                            IContentsListener listener) {
        return new AugmentableFluidTank(host, base, false, ConstantPredicates.alwaysTrue(), validator, listener);
    }

    @Override
    public int getCapacity() {
        int capacity = nativeCapacity();
        if (host.getLevel() instanceof ServerLevel level && level.getServer().isSameThread() && !host.isRemoved()) {
            return LaneStats.of(host).fluidCapacity(capacity);
        }
        return clientCapacity >= 0 ? clientCapacity : capacity;
    }

    public int nativeCapacity() {
        return super.getCapacity();
    }

    @Override
    public int getNeeded() {
        return Math.max(0, getCapacity() - getFluidAmount());
    }

    @Override
    public int setStackSize(int amount, Action action) {
        int current = getFluidAmount();
        if (current == 0) {
            return 0;
        }
        // The authoritative client update can arrive before the new capacity. On the server, lowering capacity
        // blocks insertion but allows an overfilled tank to drain by the actual amount requested.
        boolean client = host.getLevel() != null && host.getLevel().isClientSide();
        int limit = client ? Integer.MAX_VALUE : Math.max(current, getCapacity());
        int next = Math.clamp(amount, 0, limit);
        if (action.execute() && next != current) {
            setStackUnchecked(getFluid().copyWithAmount(next));
        }
        return next;
    }

    public void trackCapacity(MekanismContainer menu) {
        menu.track(SyncableInt.create(this::getCapacity, capacity -> clientCapacity = capacity));
    }
}
