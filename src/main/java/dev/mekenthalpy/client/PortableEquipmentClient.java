package dev.mekenthalpy.client;

import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.fluid.ExperienceFluid;
import dev.mekenthalpy.fluid.PotionFluid;
import dev.mekenthalpy.item.portable.ExperienceCrystalItem;
import dev.mekenthalpy.item.portable.PortableEquipment;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.component.DyedItemColor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.fluids.FluidStack;

@EventBusSubscriber(modid = Enthalpy.MOD_ID, value = Dist.CLIENT)
public final class PortableEquipmentClient {
    @SubscribeEvent
    public static void models(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ItemProperties.register(PortableEquipment.EXPERIENCE_CRYSTAL.get(),
                ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, "experience_fill"),
                (stack, level, holder, seed) -> ExperienceCrystalItem.fillFraction(stack)));
    }

    @SubscribeEvent
    public static void screens(RegisterMenuScreensEvent event) {
        event.register(PortableEquipment.SATCHEL_MENU.get(), SatchelScreen::new);
    }

    @SubscribeEvent
    public static void colors(RegisterColorHandlersEvent.Item event) {
        event.register((stack, layer) -> layer == 1 ? DyedItemColor.getOrDefault(stack, 0xFF94664F) : -1,
                PortableEquipment.SATCHEL.get());
    }

    @SubscribeEvent
    public static void fluids(RegisterClientExtensionsEvent event) {
        event.registerFluidType(new IClientFluidTypeExtensions() {
            @Override
            public ResourceLocation getStillTexture() {
                return ResourceLocation.withDefaultNamespace("block/water_still");
            }

            @Override
            public ResourceLocation getFlowingTexture() {
                return ResourceLocation.withDefaultNamespace("block/water_flow");
            }

            @Override
            public int getTintColor() {
                return 0xFF7DCA3D;
            }
        }, ExperienceFluid.TYPE);
        event.registerFluidType(new IClientFluidTypeExtensions() {
            @Override
            public ResourceLocation getStillTexture() {
                return ResourceLocation.withDefaultNamespace("block/water_still");
            }

            @Override
            public ResourceLocation getFlowingTexture() {
                return ResourceLocation.withDefaultNamespace("block/water_flow");
            }

            @Override
            public int getTintColor(FluidStack stack) {
                return 0xFF000000 | PotionFluid.contents(stack).getColor();
            }
        }, PotionFluid.TYPE);
    }
}
