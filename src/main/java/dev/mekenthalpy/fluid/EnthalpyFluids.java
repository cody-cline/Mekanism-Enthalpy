package dev.mekenthalpy.fluid;

import dev.mekenthalpy.Enthalpy;
import java.util.List;
import java.util.function.UnaryOperator;
import mekanism.common.registration.impl.FluidDeferredRegister;
import mekanism.common.registration.impl.FluidDeferredRegister.FluidTypeRenderProperties;
import mekanism.common.registration.impl.FluidDeferredRegister.MekanismFluidType;
import mekanism.common.registration.impl.FluidRegistryObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.level.block.LiquidBlock;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.fluids.BaseFlowingFluid;
import net.neoforged.neoforge.fluids.FluidType;

public final class EnthalpyFluids {
    private static final FluidDeferredRegister FLUIDS = new FluidDeferredRegister(Enthalpy.MOD_ID);
    public static final FluidRegistryObject<MekanismFluidType, BaseFlowingFluid.Source, BaseFlowingFluid.Flowing, LiquidBlock, BucketItem> REDSTONE =
            molten("redstone", 1250, 2050, 0xFFF0403A, 5);
    public static final FluidRegistryObject<MekanismFluidType, BaseFlowingFluid.Source, BaseFlowingFluid.Flowing, LiquidBlock, BucketItem> GLOWSTONE =
            molten("glowstone", 800, 1280, 0xFFFFF08A, 15);
    public static final FluidRegistryObject<MekanismFluidType, BaseFlowingFluid.Source, BaseFlowingFluid.Flowing, LiquidBlock, BucketItem> ENDER =
            thick("ender", 1040, 1650, 0xFF46A995, 3);
    public static final FluidRegistryObject<MekanismFluidType, BaseFlowingFluid.Source, BaseFlowingFluid.Flowing, LiquidBlock, BucketItem> HONEY =
            thick("honey", 1400, 5000, 0xFFE99737, 0);

    private EnthalpyFluids() {
    }

    public static void register(IEventBus bus) {
        FLUIDS.register(bus);
        ExperienceFluid.register(bus);
        PotionFluid.register(bus);
        bus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(FLUIDS::registerBucketDispenserBehavior));
    }

    public static FluidDeferredRegister registry() {
        return FLUIDS;
    }

    public static List<FluidRegistryObject<MekanismFluidType, BaseFlowingFluid.Source, BaseFlowingFluid.Flowing, LiquidBlock, BucketItem>> entries() {
        return List.of(REDSTONE, GLOWSTONE, ENDER, HONEY);
    }

    /** Glows from orange to white like lava. The tint is the brightest colour. */
    private static FluidRegistryObject<MekanismFluidType, BaseFlowingFluid.Source, BaseFlowingFluid.Flowing, LiquidBlock, BucketItem> molten(
            String name, int density, int viscosity, int tint, int light) {
        return register(name, density, viscosity, light, render -> opaque(render, "molten").tint(tint));
    }

    private static FluidRegistryObject<MekanismFluidType, BaseFlowingFluid.Source, BaseFlowingFluid.Flowing, LiquidBlock, BucketItem> thick(
            String name, int density, int viscosity, int tint, int light) {
        return register(name, density, viscosity, light, render -> opaque(render, "thick").tint(tint));
    }

    // Water's overlays, for glass and for the player's view, belong to see-through fluids.
    private static FluidTypeRenderProperties opaque(FluidTypeRenderProperties render, String texture) {
        return render.texture(ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, "block/fluid/" + texture + "_still"),
                ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, "block/fluid/" + texture + "_flow"), null).renderOverlay(null);
    }

    public static boolean isOpaque(FluidType type) {
        return type instanceof MekanismFluidType fluid && fluid.stillTexture.getNamespace().equals(Enthalpy.MOD_ID);
    }

    private static FluidRegistryObject<MekanismFluidType, BaseFlowingFluid.Source, BaseFlowingFluid.Flowing, LiquidBlock, BucketItem> register(
            String name, int density, int viscosity, int light, UnaryOperator<FluidTypeRenderProperties> look) {
        return FLUIDS.register(name, properties -> properties.density(density).viscosity(viscosity).lightLevel(light)
                        .temperature(300).canConvertToSource(false), look);
    }
}
