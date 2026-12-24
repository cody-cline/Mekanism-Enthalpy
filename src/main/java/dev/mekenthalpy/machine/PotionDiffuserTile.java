package dev.mekenthalpy.machine;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.fluid.PotionFluid;
import dev.mekenthalpy.recipe.DiffuserReagentRecipe;
import dev.mekenthalpy.recipe.MachineRecipeIndex;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.IContentsListener;
import mekanism.api.RelativeSide;
import mekanism.api.fluid.IExtendedFluidTank;
import mekanism.api.functions.ConstantPredicates;
import mekanism.common.capabilities.fluid.VariableCapacityFluidTank;
import mekanism.common.capabilities.holder.fluid.FluidTankHelper;
import mekanism.common.capabilities.holder.fluid.IFluidTankHolder;
import mekanism.common.capabilities.holder.slot.IInventorySlotHolder;
import mekanism.common.capabilities.holder.slot.InventorySlotHelper;
import mekanism.common.inventory.container.MekanismContainer;
import mekanism.common.inventory.container.sync.SyncableInt;
import mekanism.common.inventory.slot.InputInventorySlot;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.tile.component.TileComponentEjector;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.component.config.slot.FluidSlotInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class PotionDiffuserTile extends EnthalpyConfigurableTile implements MachineUpgrades.RadialHost, MachineUpgrades.PotionDiffuserHost {
    private static final int CAPACITY = 8_000;
    private static final int DOSE = 25;
    private static final int PERIOD = 60;
    private static final String BOOST = "mekenthalpy_reagent_charge";
    private static final String DELAY = "mekenthalpy_diffusion_delay";
    private static final String PERMITTED = "mekenthalpy_diffusion_permitted";
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Enthalpy.MOD_ID);
    private static final DeferredHolder<DataComponentType<?>, DataComponentType<ReagentCharge>> CARRIED =
            COMPONENTS.registerComponentType("reagent_charge", builder -> builder.persistent(ReagentCharge.CODEC));

    private final MachineRecipeIndex<SingleRecipeInput, DiffuserReagentRecipe> recipes =
            new MachineRecipeIndex<>(DiffuserReagentRecipe.TYPE, DiffuserReagentRecipe.CODEC.codec());
    private InputInventorySlot reagent;
    private IExtendedFluidTank potion;
    private ReagentCharge charge = ReagentCharge.NONE;
    private int clientCapacity = CAPACITY;
    private int delay;
    private boolean wasPermitted;

    PotionDiffuserTile(BlockPos pos, BlockState state) {
        super(state.getBlockHolder(), pos, state);
        configComponent.setupInputConfig(TransmissionType.ITEM, reagent).setDataType(DataType.INPUT, RelativeSide.LEFT);
        var fluids = configComponent.getConfig(TransmissionType.FLUID);
        fluids.addSlotInfo(DataType.INPUT, new FluidSlotInfo(true, false, potion));
        fluids.addSlotInfo(DataType.OUTPUT, new FluidSlotInfo(false, true, potion));
        fluids.addSlotInfo(DataType.INPUT_OUTPUT, new FluidSlotInfo(true, true, potion));
        fluids.setDataType(DataType.INPUT_OUTPUT, RelativeSide.BACK);
        fluids.setCanEject(false);
        ejectorComponent = new TileComponentEjector(this);
    }

    static void register(IEventBus bus) {
        COMPONENTS.register(bus);
    }

    @Override
    protected IInventorySlotHolder getInitialInventory(IContentsListener listener) {
        var holder = InventorySlotHelper.forSideWithConfig(this);
        reagent = InputInventorySlot.at(stack -> !(getLevel() instanceof ServerLevel world) || findReagent(world, stack) != null,
                listener, 92, 35);
        holder.addSlot(reagent);
        return holder.build();
    }

    @Override
    protected IFluidTankHolder getInitialFluidTanks(IContentsListener listener) {
        var holder = FluidTankHelper.forSideWithConfig(this);
        potion = holder.addTank(VariableCapacityFluidTank.create(this::capacity, ConstantPredicates.alwaysTrueBi(),
                ConstantPredicates.alwaysTrueBi(), stack -> PotionFluid.contents(stack).hasEffects(), listener));
        return holder.build();
    }

    private int capacity() {
        return getLevel() instanceof ServerLevel && !isRemoved() ? MachineUpgrades.stats(this).deviceTankCapacity(CAPACITY)
                : Math.max(CAPACITY, clientCapacity);
    }

    public IExtendedFluidTank potion() {
        return potion;
    }

    private DiffuserReagentRecipe findReagent(ServerLevel world, ItemStack stack) {
        return recipes.entries(world).stream().map(entry -> entry.holder().value())
                .filter(rule -> rule.ingredient().test(stack)).findFirst().orElse(null);
    }

    @Override
    protected boolean onUpdateServer() {
        boolean update = super.onUpdateServer();
        boolean permitted = canFunction();
        if (!permitted || potion.getFluidAmount() < DOSE) {
            setActive(false);
        } else if (!wasPermitted || delay <= 0) {
            var stats = MachineUpgrades.stats(this);
            setActive(diffuse((ServerLevel) getLevel(), stats));
            delay = Math.ceilDiv(PERIOD * 1_000, stats.deviceRate(1_000));
        }
        wasPermitted = permitted;
        delay = Math.max(0, delay - 1);
        return update;
    }

    private boolean diffuse(ServerLevel world, MachineUpgrades.Stats stats) {
        var area = workArea(stats.areaRadiusBonus()).bounds();
        var targets = world.getEntitiesOfClass(LivingEntity.class, area, entity -> entity.isAlive() && !entity.isSpectator());
        if (targets.isEmpty()) {
            return false;
        }
        var mixture = PotionFluid.contents(potion.getFluid());
        if (!mixture.hasEffects()) {
            return false;
        }
        var candidate = charge.left() == 0 ? findReagent(world, reagent.getStack()) : null;
        var current = candidate == null ? charge : new ReagentCharge(candidate.pulses(), candidate.amplifier(), candidate.duration());
        var reserved = potion.extract(DOSE, Action.EXECUTE, AutomationType.INTERNAL);
        if (reserved.getAmount() != DOSE) {
            refund(reserved);
            return false;
        }
        boolean applied = false;
        try {
            for (var target : targets) {
                applied |= apply(target, mixture, current, stats);
            }
            return applied;
        } finally {
            if (applied) {
                if (candidate != null) {
                    reagent.shrinkStack(1, Action.EXECUTE);
                }
                charge = current.left() <= 1 ? ReagentCharge.NONE
                        : new ReagentCharge(current.left() - 1, current.amplifier(), current.duration());
                setChanged();
            } else {
                refund(reserved);
            }
        }
    }

    @Override
    public WorkArea workArea(int radiusBonus) {
        int radius = 4 + radiusBonus;
        return WorkArea.around(worldPosition, radius, radius, radius);
    }

    private static boolean apply(LivingEntity target, PotionContents mixture, ReagentCharge charge, MachineUpgrades.Stats stats) {
        boolean applied = false;
        for (var effect : mixture.getAllEffects()) {
            int original = effect.getAmplifier();
            int amplifier = original > 3 ? original : Math.min(3, original + charge.amplifier() + stats.potionAmplifierBonus());
            var type = effect.getEffect().value();
            if (type.isInstantenous()) {
                if (target.canBeAffected(effect)) {
                    type.applyInstantenousEffect(null, null, target, amplifier, 0.5D);
                    applied = true;
                }
            } else {
                long originalDuration = effect.isInfiniteDuration() ? 72_000 : effect.getDuration();
                double durationMultiplier = charge.duration() * stats.potionDurationMultiplier().doubleValue();
                int duration = Math.max(1, (int) Math.min(72_000, Math.round(originalDuration * durationMultiplier)) / 4);
                applied |= target.addEffect(new MobEffectInstance(effect.getEffect(), duration, amplifier,
                        effect.isAmbient(), effect.isVisible(), effect.showIcon()));
            }
        }
        return applied;
    }

    private void refund(FluidStack reserved) {
        if (reserved.isEmpty()) {
            return;
        }
        var current = potion.getFluid();
        if (current.isEmpty() || FluidStack.isSameFluidSameComponents(current, reserved)) {
            potion.setStack(reserved.copyWithAmount(reserved.getAmount() + current.getAmount()));
        }
    }

    @Override
    public void addContainerTrackers(MekanismContainer menu) {
        super.addContainerTrackers(menu);
        menu.track(SyncableInt.create(this::capacity, value -> clientCapacity = value));
    }

    @Override
    public void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt(DELAY, delay);
        tag.putBoolean(PERMITTED, wasPermitted);
        if (charge.left() > 0) {
            tag.put(BOOST, ReagentCharge.CODEC.encodeStart(NbtOps.INSTANCE, charge).getOrThrow());
        }
    }

    @Override
    public void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        delay = Math.clamp(tag.getInt(DELAY), 0, PERIOD);
        wasPermitted = tag.getBoolean(PERMITTED);
        charge = tag.contains(BOOST) ? ReagentCharge.CODEC.parse(NbtOps.INSTANCE, tag.get(BOOST)).result().orElse(ReagentCharge.NONE)
                : ReagentCharge.NONE;
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder);
        if (charge.left() > 0) {
            builder.set(CARRIED.get(), charge);
        }
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        charge = input.getOrDefault(CARRIED.get(), ReagentCharge.NONE);
    }

    private record ReagentCharge(int left, int amplifier, float duration) {
        static final ReagentCharge NONE = new ReagentCharge(0, 0, 1F);
        static final Codec<ReagentCharge> CODEC = RecordCodecBuilder.create(builder -> builder.group(
                Codec.intRange(0, 64).fieldOf("left").forGetter(ReagentCharge::left),
                Codec.intRange(0, 3).fieldOf("amplifier").forGetter(ReagentCharge::amplifier),
                Codec.floatRange(0.25F, 4F).fieldOf("duration").forGetter(ReagentCharge::duration)
        ).apply(builder, ReagentCharge::new));
    }
}
