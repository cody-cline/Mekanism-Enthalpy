package dev.mekenthalpy.tests;

import com.mojang.authlib.GameProfile;
import dev.mekenthalpy.fluid.ExperienceFluid;
import dev.mekenthalpy.item.CreatureCapsules;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.AutomationBlocks.Variant;
import dev.mekenthalpy.machine.AutomationTile;
import dev.mekenthalpy.machine.SolidProcessorBlocks;
import dev.mekenthalpy.machine.SolidProcessorTile;
import dev.mekenthalpy.recipe.ArcaneRecipe;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.util.UUID;
import java.util.function.Consumer;
import mekanism.api.RelativeSide;
import mekanism.common.attachments.FormulaAttachment;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismDataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpyautomationqa")
@PrefixGameTestTemplate(false)
public final class AutomationIntegrationTest {
    private static BlockPos at(GameTestHelper t) { return t.absolutePos(new BlockPos(2, 2, 2)).above(6); }
    private static ItemStack item(String id) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElseThrow().getDefaultInstance();
    }
    private static AutomationTile device(GameTestHelper t, Variant variant) {
        var pos = at(t);
        t.getLevel().setBlockAndUpdate(pos, variant.block().defaultBlockState());
        var machine = (AutomationTile) t.getLevel().getBlockEntity(pos);
        if (!variant.tank) {
            var owner = t.makeMockServerPlayerInLevel();
            net.neoforged.neoforge.network.registration.NetworkRegistry.configureMockConnection(owner.connection.getConnection());
            try {
                machine.setOwnerUUID(owner.getUUID());
            } finally {
                t.getLevel().getServer().getPlayerList().remove(owner);
            }
        }
        machine.energy().setEnergy(100000);
        return machine;
    }
    private static BlockPos front(AutomationTile tile) { return tile.getBlockPos().relative(tile.getDirection()); }

    @GameTest(template = "phase2", batch = "autoPlace")
    public static void placeAndUseAtFront(GameTestHelper t) {
        var device = device(t, Variant.ACTIVATOR);
        var pos = front(device);
        var slot = device.getInventorySlots(null).getFirst();
        slot.setStack(new ItemStack(Items.DIRT, 2));
        t.runAfterDelay(7, () -> {
            t.assertTrue(t.getLevel().getBlockState(pos).is(Blocks.DIRT) && slot.getCount() == 1
                  && device.energy().getEnergy() == 99200, "Front placement and payment " + slot.getCount());
            slot.setStack(new ItemStack(Items.IRON_HOE));
            t.runAfterDelay(11, () -> {
                t.assertTrue(t.getLevel().getBlockState(pos).is(Blocks.FARMLAND) && slot.getStack().getDamageValue() == 1
                      && device.energy().getEnergy() == 98400, "Native use did not till or charged twice");
                t.succeed();
            });
        });
    }

    @GameTest(template = "phase2", batch = "autoBreak")
    public static void deniedBlockedAndSuccessfulBreak(GameTestHelper t) {
        var machine = device(t, Variant.BREAKER);
        var pos = front(machine);
        var slots = machine.getInventorySlots(null);
        slots.get(0).setStack(new ItemStack(Items.IRON_PICKAXE));
        t.getLevel().setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        Consumer<BlockEvent.BreakEvent> deny = event -> {
            if (event.getPos().equals(pos)) event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(deny);
        t.runAfterDelay(7, () -> {
            NeoForge.EVENT_BUS.unregister(deny);
            t.assertTrue(machine.energy().getEnergy() == 100000 && t.getLevel().getBlockState(pos).is(Blocks.STONE)
                  && slots.get(0).getStack().getDamageValue() == 0, "Protection failed");
            slots.get(1).setStack(new ItemStack(Items.DIRT, 64));
            t.runAfterDelay(7, () -> {
                t.assertTrue(t.getLevel().getBlockState(pos).is(Blocks.STONE), "Output blockage ignored");
                slots.get(1).setStack(ItemStack.EMPTY);
                t.runAfterDelay(7, () -> {
                    t.assertTrue(t.getLevel().isEmptyBlock(pos) && machine.energy().getEnergy() == 97600
                          && slots.get(0).getStack().getDamageValue() == 1 && slots.get(1).getStack().is(Items.COBBLESTONE)
                          && slots.get(1).getCount() == 1, "Expected one drop, one tool use and one fee " + slots.get(1).getStack());
                    t.succeed();
                });
            });
        });
    }

    @GameTest(template = "phase2", batch = "autoCapture")
    public static void captureAndRestoreOriginalCreature(GameTestHelper t) {
        var level = t.getLevel();
        var machine = device(t, Variant.CAPTURE);
        var pos = front(machine).relative(machine.getDirection());
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        var cow = EntityType.COW.create(level);
        cow.moveTo(pos.getX()+0.5, pos.getY(), pos.getZ()+0.5, 0, 0);
        cow.setNoAi(true);
        cow.setHealth(7);
        cow.setCustomName(Component.literal("Protected"));
        t.assertTrue(!CreatureCapsules.eligible(cow), "Named cow eligible");
        cow.setCustomName(null);
        cow.setBaby(true);
        t.assertTrue(!CreatureCapsules.eligible(cow), "Calf eligible");
        cow.setAge(0);
        t.assertTrue(CreatureCapsules.eligible(cow) && level.addFreshEntity(cow), "Cannot add cow");
        var slots = machine.getInventorySlots(null);
        slots.get(0).setStack(CreatureCapsules.EMPTY.toStack(2));
        t.runAfterDelay(9, () -> {
            t.assertTrue(cow.isRemoved() && slots.get(0).getCount() == 1 && machine.energy().getEnergy() == 92000
                  && slots.get(1).getStack().is(CreatureCapsules.Species.COW.filled.get()), "Capture failed");
            var actor = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "[MKE Test]"));
            actor.moveTo(pos.getX()+3, pos.getY(), pos.getZ(), 0, 0);
            actor.setItemInHand(InteractionHand.MAIN_HAND, InnovationEquipmentTest.reload(t, slots.get(1).getStack()));
            slots.get(1).setStack(ItemStack.EMPTY);
            var hit = new BlockHitResult(pos.getCenter(), Direction.UP, pos.below(), false);
            var ctx = new UseOnContext(actor, InteractionHand.MAIN_HAND, hit);
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            t.assertTrue(!actor.getMainHandItem().getItem().useOn(ctx).consumesAction()
                  && CreatureCapsules.occupied(actor.getMainHandItem()), "Release inside stone");
            level.removeBlock(pos, false);
            var result = actor.getMainHandItem().getItem().useOn(ctx);
            t.assertTrue(result.consumesAction() && level.getEntity(cow.getUUID()) instanceof net.minecraft.world.entity.animal.Cow restored
                  && restored.getHealth() == 7 && actor.getMainHandItem().is(CreatureCapsules.EMPTY.get()), "Mob not restored");
            level.getEntity(cow.getUUID()).discard();
            t.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "autoSeparate", timeoutTicks = 240)
    public static void realCapsuleRequiresSpecializationAndPaysOnce(GameTestHelper t) {
        var level = t.getLevel();
        var pos = at(t);
        var actor = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "[MKE Test]"));
        var pig = EntityType.PIG.create(level);
        pig.moveTo(pos.getX()+2, pos.getY(), pos.getZ(), 0, 0);
        level.addFreshEntity(pig);
        actor.setItemInHand(InteractionHand.MAIN_HAND, CreatureCapsules.EMPTY.toStack());
        var hand = actor.getMainHandItem();
        t.assertTrue(hand.getItem().interactLivingEntity(hand, actor, pig, InteractionHand.MAIN_HAND).consumesAction()
              && pig.isRemoved() && actor.getMainHandItem().is(CreatureCapsules.Species.PIG.filled.get()), "Manual capture");
        level.setBlockAndUpdate(pos, SolidProcessorBlocks.Variant.BASIC_CENTRIFUGING.block().defaultBlockState());
        var machine = (SolidProcessorTile) level.getBlockEntity(pos);
        var slots = machine.getInventorySlots(null);
        slots.getFirst().setStack(actor.getMainHandItem().copy());
        actor.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        machine.energy().setEnergy(30000);
        t.runAfterDelay(6, () -> {
            t.assertTrue(machine.progressTicks(0) == 0 && machine.energy().getEnergy() == 30000, "Processed without separator");
            t.assertTrue(MachineUpgrades.installComponent(machine, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack(3)) == MachineUpgrades.InstallResult.INSTALLED
                  && MachineUpgrades.installAugment(machine, 0, EnthalpyItems.CREATURE_PROCESSING_AUGMENT.toStack()) == MachineUpgrades.InstallResult.INSTALLED,
                  "Specialization install");
            t.runAfterDelay(145, () -> {
                t.assertTrue(slots.getFirst().isEmpty() && slots.get(1).getStack().is(Items.PORKCHOP)
                      && slots.get(1).getCount() == 2 && slots.get(2).getStack().is(CreatureCapsules.EMPTY.get())
                      && machine.liquid().getFluidAmount() == 40 && machine.energy().getEnergy() == 1200,
                      "Wrong creature yield or power " + machine.energy().getEnergy() + " " + machine.liquid().getFluidAmount());
                t.succeed();
            });
        });
    }

    @GameTest(template = "phase2", batch = "autoArcane")
    public static void arcaneSideInputsShortFluidBlockageAndReload(GameTestHelper t) {
        var level = t.getLevel();
        t.assertTrue(level.getRecipeManager().getAllRecipesFor(ArcaneRecipe.TYPE.get()).size() == 12, "Arcane recipe count");
        var machine = device(t, Variant.ARCANE);
        var pos = machine.getBlockPos();
        machine.energy().setEnergy(150000);
        var in = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, RelativeSide.LEFT.getDirection(machine.getDirection()));
        var fluid = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, RelativeSide.BACK.getDirection(machine.getDirection()));
        var gear = item("mekenthalpy:invar_gear").copyWithCount(2);
        t.assertTrue(in != null && fluid != null && in.insertItem(0, gear, false).getCount() == 2
              && in.insertItem(1, gear, false).isEmpty() && in.insertItem(0, new ItemStack(Items.BOOK), false).isEmpty(), "Arcane input ports");
        t.assertTrue(fluid.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE) == 0
              && fluid.fill(new FluidStack(ExperienceFluid.SOURCE.get(), 1199), FluidAction.EXECUTE) == 1199, "Experience inlet");
        var slots = machine.getInventorySlots(null);
        t.runAfterDelay(7, () -> {
            t.assertTrue(slots.get(2).isEmpty() && machine.energy().getEnergy() == 150000, "Insufficient experience");
            slots.get(2).setStack(new ItemStack(Items.STONE, 64));
            fluid.fill(new FluidStack(ExperienceFluid.SOURCE.get(), 1), FluidAction.EXECUTE);
            t.runAfterDelay(6, () -> {
                t.assertTrue(machine.tank().getFluidAmount() == 1200 && machine.energy().getEnergy() == 150000, "Full output");
                slots.get(2).setStack(ItemStack.EMPTY);
                t.runAfterDelay(6, () -> {
                    var data = machine.saveWithFullMetadata(level.registryAccess());
                    var loaded = (AutomationTile) BlockEntity.loadStatic(pos, machine.getBlockState(), data, level.registryAccess());
                    level.setBlockEntity(loaded);
                    var book = loaded.getInventorySlots(null).get(2).getStack();
                    var expected = level.getRecipeManager().byKey(ResourceLocation.parse("mekenthalpy:arcane_infusing/holding")).orElseThrow();
                    t.assertTrue(book.is(Items.ENCHANTED_BOOK) && ItemStack.matches(book, expected.value().getResultItem(level.registryAccess()))
                          && loaded.tank().isEmpty() && loaded.energy().getEnergy() == 34800 && loaded.progress() > 0
                          && loaded.getInventorySlots(null).get(1).isEmpty() && loaded.getInventorySlots(null).get(0).isEmpty(),
                          "Wrong stored enchantment or fee " + book + " " + loaded.energy().getEnergy());
                    t.succeed();
                });
            });
        });
    }

    @GameTest(template = "phase2", batch = "autoFormula")
    public static void formulaTankAndPhysicalBucketAreNotDoublePaid(GameTestHelper t) {
        var machine = device(t, Variant.FABRICATOR);
        var slots = machine.getInventorySlots(null);
        var pattern = NonNullList.withSize(9, ItemStack.EMPTY);
        pattern.set(0, new ItemStack(Items.FLINT));
        pattern.set(1, new ItemStack(Items.WATER_BUCKET));
        var card = item("mekanism:crafting_formula");
        card.set(MekanismDataComponents.FORMULA_HOLDER, new FormulaAttachment(pattern, false));
        slots.get(9).setStack(card);
        slots.get(0).setStack(new ItemStack(Items.FLINT, 2));
        machine.tank().setStack(new FluidStack(Fluids.WATER, 999));
        t.runAfterDelay(6, () -> {
            t.assertTrue(slots.get(10).isEmpty() && machine.tank().getFluidAmount() == 999 && slots.get(0).getCount() == 2, "Short tank");
            machine.tank().setStack(new FluidStack(Fluids.WATER, 1000));
            t.runAfterDelay(6, () -> {
                t.assertTrue(slots.get(10).getCount() == 4 && slots.get(10).getStack().is(Items.CLAY_BALL)
                      && machine.tank().isEmpty() && slots.get(11).isEmpty() && machine.energy().getEnergy() == 96800, "Virtual bucket created a container");
                slots.get(1).setStack(new ItemStack(Items.WATER_BUCKET));
                slots.get(11).setStack(new ItemStack(Items.STONE, 64));
                t.runAfterDelay(23, () -> {
                    t.assertTrue(slots.get(1).getStack().is(Items.WATER_BUCKET) && machine.energy().getEnergy() == 96800, "Return slot blocked");
                    slots.get(11).setStack(ItemStack.EMPTY);
                    t.runAfterDelay(7, () -> {
                        t.assertTrue(slots.get(10).getCount() == 8 && slots.get(11).getStack().is(Items.BUCKET)
                              && slots.get(11).getCount() == 1 && slots.get(1).isEmpty() && slots.get(0).isEmpty()
                              && !slots.get(9).isEmpty() && machine.energy().getEnergy() == 93600, "Physical bucket return");
                        t.succeed();
                    });
                });
            });
        });
    }
    @GameTest(template = "phase2", batch = "autoAllBooks")
    public static void everyArcaneResultIsChargedAndEnchanted(GameTestHelper t) {
        var level = t.getLevel();
        var list = level.getRecipeManager().getAllRecipesFor(ArcaneRecipe.TYPE.get());
        var machines = new java.util.ArrayList<AutomationTile>();
        for (var holder : list) {
            var r = holder.value();
            var pos = at(t).above(machines.size() * 2);
            level.setBlockAndUpdate(pos, Variant.ARCANE.block().defaultBlockState());
            var tile = (AutomationTile) level.getBlockEntity(pos);
            machines.add(tile);
            var slots = tile.getInventorySlots(null);
            slots.get(0).setStack(new ItemStack(Items.BOOK));
            slots.get(1).setStack(r.reagent().ingredient().getItems()[0].copyWithCount(r.reagent().count()));
            tile.tank().setStack(r.liquid());
            tile.energy().setEnergy((long) r.energyPerTick() * r.ticks());
        }
        t.runAfterDelay(8, () -> {
            for (int i = 0; i < list.size(); i++) {
                var tile = machines.get(i);
                var slots = tile.getInventorySlots(null);
                var book = slots.get(2).getStack();
                var enchantments = book.get(DataComponents.STORED_ENCHANTMENTS);
                t.assertTrue(enchantments != null && enchantments.size() == 1
                      && ItemStack.matches(book, list.get(i).value().result())
                      && slots.get(0).isEmpty() && slots.get(1).isEmpty()
                      && tile.tank().isEmpty() && tile.energy().getEnergy() == 0, "Unpaid book " + list.get(i).id());
            }
            t.succeed();
        });
    }

    @GameTest(template = "phase2", batch = "autoAllCreatures", timeoutTicks = 220)
    public static void allSpeciesReachSingleCentrifuges(GameTestHelper t) {
        var level = t.getLevel();
        var actor = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "[MKE Test]"));
        var machines = new java.util.ArrayList<SolidProcessorTile>();
        var types = CreatureCapsules.Species.values();
        for (var entry : types) {
            var pos = at(t).above(machines.size() * 2);
            var mob = entry.type.create(level);
            mob.moveTo(pos.getX()+1, pos.getY(), pos.getZ(), 0, 0);
            t.assertTrue(level.addFreshEntity(mob), "Spawn " + entry);
            var ball = CreatureCapsules.capture(level, actor, mob, false);
            t.assertTrue(ball.is(entry.filled.get()) && mob.isRemoved(), "Capture " + entry);
            level.setBlockAndUpdate(pos, SolidProcessorBlocks.Variant.CENTRIFUGE.block().defaultBlockState());
            var tile = (SolidProcessorTile) level.getBlockEntity(pos);
            machines.add(tile);
            MachineUpgrades.installComponent(tile, EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack());
            MachineUpgrades.installAugment(tile, 0, EnthalpyItems.CREATURE_PROCESSING_AUGMENT.toStack());
            tile.energy().setEnergy(28800);
            tile.getInventorySlots(null).getFirst().setStack(ball);
        }
        t.runAfterDelay(135, () -> {
            for (int i = 0; i < types.length; i++) {
                var tile = machines.get(i);
                var key = BuiltInRegistries.ITEM.getKey(types[i].filled.get());
                var recipe = (dev.mekenthalpy.recipe.SolidProcessingRecipe) level.getRecipeManager()
                      .byKey(key.withPrefix("centrifuging/")).orElseThrow().value();
                var slots = tile.getInventorySlots(null);
                t.assertTrue(slots.getFirst().isEmpty() && ItemStack.matches(recipe.primary(), slots.get(1).getStack())
                      && ItemStack.matches(CreatureCapsules.EMPTY.toStack(), slots.get(2).getStack())
                      && tile.liquid().getFluid().is(ExperienceFluid.SOURCE.get())
                      && tile.liquid().getFluidAmount() == recipe.liquid().orElseThrow().getAmount()
                      && tile.energy().getEnergy() == 0, "Separation " + key);
            }
            t.succeed();
        });
    }
}
