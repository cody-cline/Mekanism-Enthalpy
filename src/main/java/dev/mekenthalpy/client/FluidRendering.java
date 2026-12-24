package dev.mekenthalpy.client;

import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.fluid.EnthalpyFluids;
import mekanism.client.ClientRegistrationUtil;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

@EventBusSubscriber(modid = Enthalpy.MOD_ID, value = Dist.CLIENT)
public final class FluidRendering {
    private FluidRendering() {
    }

    @SubscribeEvent
    public static void registerFluid(RegisterClientExtensionsEvent event) {
        ClientRegistrationUtil.registerFluidExtensions(event, EnthalpyFluids.registry());
    }

    @SubscribeEvent
    public static void registerFluidLayers(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            for (var fluid : EnthalpyFluids.entries()) {
                if (EnthalpyFluids.isOpaque(fluid.getFluidType())) continue;
                ItemBlockRenderTypes.setRenderLayer(fluid.get(), RenderType.translucent());
                ItemBlockRenderTypes.setRenderLayer(fluid.getFlowingFluid().get(), RenderType.translucent());
            }
        });
    }

    /** Mekanism's fog lets a player look 24 blocks through every fluid. */
    @SubscribeEvent
    public static void thickenFog(ViewportEvent.RenderFog event) {
        var camera = event.getCamera();
        var level = camera.getEntity().level();
        var pos = camera.getBlockPosition();
        var fluid = level.getFluidState(pos);
        if (EnthalpyFluids.isOpaque(fluid.getFluidType()) && camera.getPosition().y < pos.getY() + fluid.getHeight(level, pos)) {
            event.setNearPlaneDistance(0.25F);
            event.setFarPlaneDistance(2);
            event.setCanceled(true);
        }
    }
}
