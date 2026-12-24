package dev.mekenthalpy.client;

import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.machine.InductionReclaimerBlocks;
import dev.mekenthalpy.machine.InductionReclaimerTile;
import dev.mekenthalpy.machine.SingleMachineLayout;
import java.math.BigDecimal;
import mekanism.api.inventory.IInventorySlot;
import mekanism.client.gui.element.progress.GuiProgress;
import mekanism.client.gui.element.progress.IProgressInfoHandler;
import mekanism.client.gui.element.progress.ProgressType;
import mekanism.client.gui.element.tab.GuiEnergyTab;
import mekanism.common.inventory.container.tile.MekanismTileContainer;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = Enthalpy.MOD_ID, value = Dist.CLIENT)
public final class InductionReclaimerScreen
        extends FactoryProcessingScreen<InductionReclaimerTile> {
    public InductionReclaimerScreen(MekanismTileContainer<InductionReclaimerTile> menu, Inventory inventory, Component title) {
        super(menu, inventory, title, menu.getTileEntity().lineCount(), menu.getTileEntity().factoryLayout());
    }

    @SubscribeEvent
    public static void register(RegisterMenuScreensEvent event) {
        event.register(InductionReclaimerBlocks.MENU.get(), InductionReclaimerScreen::new);
        event.register(InductionReclaimerBlocks.FACTORY_MENU.get(), InductionReclaimerScreen::new);
    }

    @Override
    protected void addGuiElements() {
        super.addGuiElements();
        addRenderableWidget(new GuiEnergyTab(this, tile.energy(), tile::energyUsed));
        if (factory) {
            addFactoryPower(tile.energy());
        } else {
            addSinglePower(tile.energy());
            addRenderableWidget(new GuiProgress((IProgressInfoHandler) tile::scaledProgress, ProgressType.BAR, this,
                    SingleMachineLayout.PROGRESS_X, SingleMachineLayout.PROGRESS_Y) {
                @Override
                public void updateTooltip(int mouseX, int mouseY) {
                    if (tile.byproductChance() > 0) {
                        setTooltip(Tooltip.create(laneStatus(0)));
                    } else {
                        super.updateTooltip(mouseX, mouseY);
                    }
                }
            });
        }
    }

    @Override
    protected double laneProgress(int line) {
        return tile.scaledProgress(line);
    }

    @Override
    protected Component emptySlotTooltip(IInventorySlot slot) {
        if (tile.isAdditiveSlot(slot)) {
            return Component.translatable("menu.mekenthalpy.additive_input");
        }
        return tile.isSharedTailingsSlot(slot) ? Component.translatable("menu.mekenthalpy.shared_tailings") : null;
    }

    @Override
    protected Component laneStatus(int line) {
        int chance = tile.byproductChance(line);
        return chance > 0 ? Component.translatable("menu.mekenthalpy.reclaimer_chance", percentage(chance)) : Component.empty();
    }

    private static String percentage(int chance) {
        return BigDecimal.valueOf(chance, 2).stripTrailingZeros().toPlainString();
    }

}
