package dev.mekenthalpy.machine;

import dev.mekenthalpy.recipe.FishingBaitRecipe;
import dev.mekenthalpy.recipe.MachineRecipeIndex;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.api.IContentsListener;
import mekanism.api.RelativeSide;
import mekanism.common.capabilities.holder.slot.IInventorySlotHolder;
import mekanism.common.capabilities.holder.slot.InventorySlotHelper;
import mekanism.common.inventory.container.MekanismContainer;
import mekanism.common.inventory.container.sync.SyncableInt;
import mekanism.common.inventory.slot.InputInventorySlot;
import mekanism.common.inventory.slot.OutputInventorySlot;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.tile.component.TileComponentEjector;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.component.config.slot.InventorySlotInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

public final class AquaticEntanglerTile extends ExperienceProducerTile implements MachineUpgrades.RadialHost {
    private static final String WORK_KEY = "mekenthalpy_fishing_work";
    private static final int CHECK_INTERVAL = 20;
    private final MachineRecipeIndex<SingleRecipeInput, FishingBaitRecipe> recipes =
            new MachineRecipeIndex<>(FishingBaitRecipe.TYPE, FishingBaitRecipe.CODEC.codec());
    private InputInventorySlot bait;
    private List<OutputInventorySlot> catchSlots;
    private int elapsed;
    private int duration;
    private ItemStack cycleBait = ItemStack.EMPTY;
    private List<ItemStack> pending = List.of();
    private ItemStack pendingCost = ItemStack.EMPTY;
    private long nextWaterCheck = Long.MIN_VALUE;
    private boolean hasWater;

    AquaticEntanglerTile(BlockPos pos, BlockState state) {
        super(state.getBlockHolder(), pos, state);
        var items = configComponent.getConfig(TransmissionType.ITEM);
        items.addSlotInfo(DataType.INPUT, new InventorySlotInfo(true, false, bait));
        items.addSlotInfo(DataType.OUTPUT, new InventorySlotInfo(false, true, catchSlots.toArray(OutputInventorySlot[]::new)));
        MachinePortRoles.items(items);
        items.setDataType(DataType.INPUT, RelativeSide.LEFT);
        items.setDataType(DataType.OUTPUT, RelativeSide.BACK);
        items.setEjecting(true);
        ejectorComponent = new TileComponentEjector(this).setOutputData(configComponent, TransmissionType.ITEM);
    }

    @Override
    protected IInventorySlotHolder getInitialInventory(IContentsListener listener) {
        var holder = InventorySlotHelper.forSideWithConfig(this);
        bait = InputInventorySlot.at(this::acceptsBait, listener, 37, 36);
        holder.addSlot(bait);
        var slots = new ArrayList<OutputInventorySlot>(9);
        for (int i = 0; i < 9; i++) {
            var slot = OutputInventorySlot.at(listener, 100 + 18 * (i % 3), 18 + 18 * (i / 3));
            slots.add(slot);
            holder.addSlot(slot);
        }
        catchSlots = List.copyOf(slots);
        return holder.build();
    }

    private boolean acceptsBait(ItemStack stack) {
        var world = getLevel();
        return !(world instanceof ServerLevel server) || findBait(server, stack) != null;
    }

    private FishingBaitRecipe findBait(ServerLevel world, ItemStack stack) {
        for (var entry : recipes.entries(world)) {
            if (entry.holder().value().ingredient().test(stack)) {
                return entry.holder().value();
            }
        }
        return null;
    }

    @Override
    protected boolean onUpdateServer() {
        boolean update = super.onUpdateServer();
        var world = (ServerLevel) getLevel();
        setActive(canFunction() && fish(world));
        return update;
    }

    private boolean fish(ServerLevel world) {
        if (!pending.isEmpty()) {
            return settleCatch();
        }
        if (world.getGameTime() >= nextWaterCheck) {
            hasWater = hasFishingWater(world);
            nextWaterCheck = world.getGameTime() + CHECK_INTERVAL;
        }
        if (!hasWater) {
            return false;
        }
        var currentBait = bait.getStack();
        if (duration == 0 || !ItemStack.isSameItemSameComponents(cycleBait, currentBait)) {
            cycleBait = currentBait.copyWithCount(1);
            elapsed = 0;
            duration = cycleDuration(world, findBait(world, cycleBait) != null);
        }
        if (elapsed < duration) {
            elapsed++;
            setChanged();
        }
        if (elapsed < duration || !(hasWater = hasFishingWater(world))) {
            return hasWater;
        }
        sampleCatch(world, findBait(world, cycleBait));
        cycleBait = ItemStack.EMPTY;
        elapsed = 0;
        duration = 0;
        setChanged();
        return pending.isEmpty() || settleCatch();
    }

    private boolean hasFishingWater(ServerLevel world) {
        if (!sourceWater(world, worldPosition.relative(getDirection()))) {
            return false;
        }
        var center = worldPosition.relative(getDirection(), 2);
        int sources = 0;
        for (var at : BlockPos.betweenClosed(center.offset(-1, 0, -1), center.offset(1, 0, 1))) {
            if (sourceWater(world, at) && ++sources == 7) {
                return true;
            }
        }
        return false;
    }

    private int cycleDuration(ServerLevel world, boolean hasBait) {
        var center = worldPosition.relative(getDirection(), 2);
        var stats = MachineUpgrades.stats(this);
        int water = 0;
        for (var at : workArea(stats.areaRadiusBonus()).blocks()) {
            if (sourceWater(world, at)) {
                water++;
            }
        }
        int ticks = FishingWork.MAX_DURATION - 20 * water;
        var biome = world.getBiome(worldPosition);
        if (biome.is(BiomeTags.IS_OCEAN)) {
            ticks /= 3;
        } else if (biome.is(BiomeTags.IS_RIVER)) {
            ticks /= 2;
        }
        if (world.isRainingAt(center.above(2))) {
            ticks /= 2;
        }
        ticks = Math.clamp(hasBait ? ticks : ticks * 2, 240, FishingWork.MAX_DURATION);
        return deviceTicks(ticks);
    }

    @Override
    public WorkArea workArea(int radiusBonus) {
        return WorkArea.around(worldPosition.relative(getDirection(), 2), 2 + radiusBonus, 1, 1);
    }

    private static boolean sourceWater(ServerLevel world, BlockPos pos) {
        return world.isLoaded(pos) && world.getFluidState(pos).is(Fluids.WATER) && world.getFluidState(pos).isSource();
    }

    private void sampleCatch(ServerLevel world, FishingBaitRecipe recipe) {
        var center = worldPosition.relative(getDirection(), 2);
        var table = world.getServer().reloadableRegistries().getLootTable(recipe == null ? BuiltInLootTables.FISHING_FISH : recipe.lootTable());
        var params = new LootParams.Builder(world).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(center))
                .withParameter(LootContextParams.TOOL, new ItemStack(Items.FISHING_ROD)).create(LootContextParamSets.FISHING);
        float rolls = recipe == null ? 1 : recipe.rolls();
        int count = (int) rolls;
        if (world.random.nextFloat() < rolls - count) {
            count++;
        }
        var sampled = new ArrayList<ItemStack>();
        for (int i = 0; i < count; i++) {
            sampled.addAll(table.getRandomItems(params, world.random.nextLong()));
        }
        pending = sampled.stream().filter(stack -> !stack.isEmpty()).toList();
        pendingCost = !pending.isEmpty() && recipe != null && world.random.nextFloat() < recipe.consumeChance()
                ? cycleBait.copyWithCount(1) : ItemStack.EMPTY;
    }

    private boolean settleCatch() {
        if (!pendingCost.isEmpty() && !ItemStack.isSameItemSameComponents(pendingCost, bait.getStack())) {
            return false;
        }
        int moved = 0;
        var remaining = new ArrayList<ItemStack>();
        for (var stack : pending) {
            var rest = stack;
            for (var slot : catchSlots) {
                if (rest.isEmpty()) {
                    break;
                }
                rest = slot.insertItem(rest, Action.EXECUTE, AutomationType.INTERNAL);
            }
            moved += stack.getCount() - rest.getCount();
            if (!rest.isEmpty()) {
                remaining.add(rest);
            }
        }
        if (moved > 0) {
            if (!pendingCost.isEmpty()) {
                bait.shrinkStack(1, Action.EXECUTE);
                pendingCost = ItemStack.EMPTY;
            }
            pending = List.copyOf(remaining);
            storeExperience(moved);
            setChanged();
        }
        return moved > 0;
    }

    public double progress() {
        return duration == 0 ? 0 : (double) elapsed / duration;
    }

    @Override
    public void addContainerTrackers(MekanismContainer menu) {
        super.addContainerTrackers(menu);
        menu.track(SyncableInt.create(() -> elapsed, value -> elapsed = value));
        menu.track(SyncableInt.create(() -> duration, value -> duration = value));
    }

    private FishingWork snapshot() {
        return new FishingWork(elapsed, duration, cycleBait, pending, pendingCost);
    }

    private void restore(FishingWork work) {
        elapsed = work.elapsed();
        duration = work.duration();
        cycleBait = work.cycleBait();
        pending = work.pending();
        pendingCost = work.pendingCost();
    }

    @Override
    public void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        var work = snapshot();
        if (!work.isEmpty()) {
            tag.put(WORK_KEY, FishingWork.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), work).getOrThrow());
        }
    }

    @Override
    public void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        restore(tag.contains(WORK_KEY) ? FishingWork.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag.get(WORK_KEY))
                .result().orElse(FishingWork.EMPTY) : FishingWork.EMPTY);
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder);
        var work = snapshot();
        if (!work.isEmpty()) {
            builder.set(FishingWork.CARRIED.get(), work);
        }
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        restore(input.getOrDefault(FishingWork.CARRIED.get(), FishingWork.EMPTY));
    }
}
