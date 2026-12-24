package dev.mekenthalpy.integration.mekanism;

import java.util.function.BiPredicate;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.IContentsListener;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.attribute.ChemicalAttributeValidator;
import mekanism.common.capabilities.chemical.VariableCapacityChemicalTank;
import mekanism.common.inventory.container.MekanismContainer;
import mekanism.common.inventory.container.sync.SyncableLong;
import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.server.level.ServerLevel;

public final class AugmentableChemicalTank extends VariableCapacityChemicalTank {
    private final TileEntityMekanism host;
    private long clientCapacity = -1;

    public AugmentableChemicalTank(TileEntityMekanism host, long capacity,
                                  BiPredicate<ChemicalStack, AutomationType> canExtract,
                                  BiPredicate<ChemicalStack, AutomationType> canInsert,
                                  Predicate<ChemicalStack> validator, IContentsListener listener) {
        this(host, capacity, canExtract, canInsert, validator, ChemicalAttributeValidator.DEFAULT, listener);
    }

    public AugmentableChemicalTank(TileEntityMekanism host, long capacity,
                                  BiPredicate<ChemicalStack, AutomationType> canExtract,
                                  BiPredicate<ChemicalStack, AutomationType> canInsert,
                                  Predicate<ChemicalStack> validator, ChemicalAttributeValidator attributes, IContentsListener listener) {
        this(host, () -> capacity, canExtract, canInsert, validator, attributes, listener);
    }

    public AugmentableChemicalTank(TileEntityMekanism host, LongSupplier capacity,
                                  BiPredicate<ChemicalStack, AutomationType> canExtract,
                                  BiPredicate<ChemicalStack, AutomationType> canInsert,
                                  Predicate<ChemicalStack> validator, ChemicalAttributeValidator attributes, IContentsListener listener) {
        super(capacity, canExtract, canInsert, validator, attributes, listener);
        this.host = host;
    }

    @Override
    public long getCapacity() {
        if (host != null && host.getLevel() instanceof ServerLevel level && level.getServer().isSameThread() && !host.isRemoved()) {
            return LaneStats.of(host).chemicalCapacity(super.getCapacity(), this);
        }
        return clientCapacity < 0 ? super.getCapacity() : clientCapacity;
    }

    @Override
    public long getNeeded() {
        return Math.max(0, getCapacity() - getStored());
    }

    @Override
    public long setStackSize(long amount, Action action) {
        long current = getStored();
        if (current == 0) {
            return 0;
        }
        boolean client = host.getLevel() != null && host.getLevel().isClientSide();
        long limit = client ? Long.MAX_VALUE : Math.max(current, getCapacity());
        long next = Math.clamp(amount, 0, limit);
        if (action.execute() && next != current) {
            setStackUnchecked(getStack().copyWithAmount(next));
        }
        return next;
    }

    public void trackCapacity(MekanismContainer menu) {
        menu.track(SyncableLong.create(this::getCapacity, capacity -> clientCapacity = capacity));
    }
}
