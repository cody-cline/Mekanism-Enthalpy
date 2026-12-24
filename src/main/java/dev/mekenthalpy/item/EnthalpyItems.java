package dev.mekenthalpy.item;

import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.miner.VeinResonatorItem;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class EnthalpyItems {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Enthalpy.MOD_ID);

    public static final DeferredItem<Item> HARDENED_INTEGRAL_COMPONENT =
            ITEMS.registerSimpleItem("hardened_integral_component", new Item.Properties());
    public static final DeferredItem<Item> REINFORCED_INTEGRAL_COMPONENT =
            ITEMS.registerSimpleItem("reinforced_integral_component");
    public static final DeferredItem<Item> RESONANT_INTEGRAL_COMPONENT =
            ITEMS.registerSimpleItem("resonant_integral_component");
    public static final DeferredItem<Item> DRAGONSTEEL_INTEGRAL_COMPONENT =
            ITEMS.registerSimpleItem("dragonsteel_integral_component");
    public static final DeferredItem<Item> ABYSSAL_INTEGRAL_COMPONENT =
            ITEMS.registerSimpleItem("abyssal_integral_component");
    public static final DeferredItem<Item> MELODIC_INTEGRAL_COMPONENT =
            ITEMS.registerSimpleItem("melodic_integral_component");
    public static final DeferredItem<Item> STELLAR_INTEGRAL_COMPONENT =
            ITEMS.registerSimpleItem("stellar_integral_component");
    public static final DeferredItem<Item> SOUL_INFUSED_FLUX_LINKAGE_AMPLIFIER =
            ITEMS.registerSimpleItem("soul_infused_flux_linkage_amplifier");
    public static final DeferredItem<Item> TWINITE_FLUX_LINKAGE_AMPLIFIER =
            ITEMS.registerSimpleItem("twinite_flux_linkage_amplifier");
    public static final DeferredItem<Item> SHELLITE_FLUX_LINKAGE_AMPLIFIER =
            ITEMS.registerSimpleItem("shellite_flux_linkage_amplifier");
    public static final DeferredItem<Item> DRAGONSTEEL_FLUX_LINKAGE_AMPLIFIER =
            ITEMS.registerSimpleItem("dragonsteel_flux_linkage_amplifier");
    public static final DeferredItem<Item> ABYSSAL_FLUX_LINKAGE_AMPLIFIER =
            ITEMS.registerSimpleItem("abyssal_flux_linkage_amplifier");
    public static final DeferredItem<Item> STELLAR_FLUX_LINKAGE_AMPLIFIER =
            ITEMS.registerSimpleItem("stellar_flux_linkage_amplifier");
    public static final DeferredItem<Item> AUGMENT_SMITHING_TEMPLATE = ITEMS.registerSimpleItem("augment_smithing_template");
    public static final DeferredItem<Item> REDSTONE_SERVO = ITEMS.registerSimpleItem("redstone_servo");
    public static final DeferredItem<Item> REDSTONE_FLUX_COIL = ITEMS.registerSimpleItem("redstone_flux_coil");
    public static final DeferredItem<Item> VIBRATING_CORE = ITEMS.registerSimpleItem("vibrating_core");
    public static final DeferredItem<Item> MACHINE_SPEED_AUGMENT = ITEMS.registerSimpleItem("machine_speed_augment");
    public static final DeferredItem<Item> MULTI_SOURCE_AUGMENT = ITEMS.registerSimpleItem("multi_source_augment");
    public static final DeferredItem<Item> BULK_EJECTION_AUGMENT = ITEMS.registerSimpleItem("bulk_ejection_augment");
    public static final DeferredItem<Item> CHEMICAL_CAPACITY_AUGMENT = ITEMS.registerSimpleItem("chemical_capacity_augment");
    public static final DeferredItem<Item> FACTORY_ENERGY_CAPACITY_AUGMENT = ITEMS.registerSimpleItem("factory_energy_capacity_augment");
    public static final DeferredItem<Item> ENERGY_COIL_AUGMENT = ITEMS.registerSimpleItem("energy_coil_augment");
    public static final DeferredItem<Item> STABILIZED_ENERGY_COIL_AUGMENT = ITEMS.registerSimpleItem("stabilized_energy_coil_augment");
    public static final DeferredItem<Item> HIGH_FLUX_ENERGY_COIL_AUGMENT = ITEMS.registerSimpleItem("high_flux_energy_coil_augment");
    public static final DeferredItem<Item> FLUID_CAPACITY_AUGMENT = ITEMS.register("fluid_capacity_augment",
            () -> new Item(new Item.Properties()) {
                @Override
                public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
                    tooltip.add(Component.translatable("tooltip.mekenthalpy.fluid_capacity_augment").withStyle(ChatFormatting.GRAY));
                }
            });
    public static final DeferredItem<Item> CYCLICAL_PROCESSING_AUGMENT = ITEMS.register("cyclical_processing_augment",
            () -> new Item(new Item.Properties()) {
                @Override
                public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
                    tooltip.add(Component.translatable("tooltip.mekenthalpy.cyclical_processing_augment").withStyle(ChatFormatting.GRAY));
                }
            });
    public static final DeferredItem<Item> BYPRODUCT_OVERFLOW_AUGMENT = ITEMS.register("byproduct_overflow_augment",
            () -> new Item(new Item.Properties()) {
                @Override
                public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
                    tooltip.add(Component.translatable("tooltip.mekenthalpy.byproduct_overflow_augment").withStyle(ChatFormatting.GRAY));
                }
            });
    public static final DeferredItem<Item> BYPRODUCT_ENRICHMENT_AUGMENT = ITEMS.register("byproduct_enrichment_augment",
            () -> new Item(new Item.Properties()) {
                @Override
                public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
                    tooltip.add(Component.translatable("tooltip.mekenthalpy.byproduct_enrichment_augment").withStyle(ChatFormatting.GRAY));
                }
            });
    public static final DeferredItem<Item> CATALYST_RECLAMATION_AUGMENT = ITEMS.register("catalyst_reclamation_augment",
            () -> new Item(new Item.Properties()) {
                @Override
                public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
                    tooltip.add(Component.translatable("tooltip.mekenthalpy.catalyst_reclamation_augment").withStyle(ChatFormatting.GRAY));
                }
            });
    public static final DeferredItem<Item> RADIAL_ENHANCEMENT_AUGMENT =
            ITEMS.registerSimpleItem("radial_enhancement_augment");
    public static final DeferredItem<Item> KNOWLEDGE_CONCENTRATOR_AUGMENT =
            ITEMS.registerSimpleItem("knowledge_concentrator_augment");
    public static final DeferredItem<Item> ALCHEMICAL_AMPLIFIER_AUGMENT =
            ITEMS.registerSimpleItem("alchemical_amplifier_augment");
    public static final DeferredItem<Item> ALCHEMICAL_EXTENDER_AUGMENT =
            ITEMS.registerSimpleItem("alchemical_extender_augment");
    public static final DeferredItem<Item> GENERATOR_FUEL_RECOVERY_AUGMENT =
            ITEMS.registerSimpleItem("generator_fuel_recovery_augment");
    public static final DeferredItem<Item> GENERATOR_OUTPUT_AUGMENT =
            ITEMS.registerSimpleItem("generator_output_augment");
    public static final DeferredItem<Item> GAS_BURN_RATE_AUGMENT = ITEMS.registerSimpleItem("gas_burn_rate_augment");
    public static final DeferredItem<Item> GENERATOR_EFFICIENCY_AUGMENT = ITEMS.registerSimpleItem("generator_efficiency_augment");
    public static final DeferredItem<Item> RENEWABLE_GENERATION_AUGMENT = ITEMS.registerSimpleItem("renewable_generation_augment");
    public static final DeferredItem<Item> MOONLIGHT_GENERATION_AUGMENT = ITEMS.registerSimpleItem("moonlight_generation_augment");
    public static final DeferredItem<Item> MINING_FORTUNE_AUGMENT = ITEMS.registerSimpleItem("mining_fortune_augment");
    public static final DeferredItem<Item> SILK_EFFICIENCY_AUGMENT = ITEMS.registerSimpleItem("silk_efficiency_augment");
    public static final DeferredItem<Item> REMOTE_EFFICIENCY_AUGMENT = ITEMS.registerSimpleItem("remote_efficiency_augment");
    public static final DeferredItem<Item> PARALLEL_MINING_AUGMENT = ITEMS.registerSimpleItem("parallel_mining_augment");
    public static final DeferredItem<Item> VEIN_CONSERVATION_AUGMENT = ITEMS.registerSimpleItem("vein_conservation_augment");
    public static final DeferredItem<dev.mekenthalpy.miner.ProspectorItem> VEIN_PROSPECTOR =
            ITEMS.register("vein_prospector", dev.mekenthalpy.miner.ProspectorItem::new);
    public static final DeferredItem<VeinResonatorItem> VEIN_RESONATOR =
            ITEMS.register("vein_resonator_augment", () -> new VeinResonatorItem(false));
    public static final DeferredItem<VeinResonatorItem> REMOTE_VEIN_RESONATOR =
            ITEMS.register("remote_vein_resonator_augment", () -> new VeinResonatorItem(true));
    private static DeferredItem<Item> elementalPart(String id) {
        return ITEMS.register(id, () -> new Item(new Item.Properties()) {
            @Override
            public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
                tooltip.add(Component.translatable("tooltip.mekenthalpy." + id).withStyle(ChatFormatting.GRAY));
            }
        });
    }

    public static final DeferredItem<Item> RECONSTRUCTION_AUGMENT = elementalPart("reconstruction_augment");
    public static final DeferredItem<Item> WIRELESS_CHARGING_AUGMENT = elementalPart("wireless_charging_augment");
    public static final DeferredItem<Item> CREATURE_PROCESSING_AUGMENT = elementalPart("creature_processing_augment");
    public static final DeferredItem<Item> GENERATOR_THROTTLE_AUGMENT =
            ITEMS.registerSimpleItem("generator_throttle_augment");
    public static final DeferredItem<Item> FORMING_MOLD =
            ITEMS.registerSimpleItem("forming_mold", new Item.Properties().stacksTo(1));
    public static final DeferredItem<Item> GEAR_DIE =
            ITEMS.registerSimpleItem("gear_die", new Item.Properties().stacksTo(1));
    public static final DeferredItem<Item> IRON_PLATE = ITEMS.registerSimpleItem("iron_plate");
    public static final DeferredItem<Item> IRON_GEAR = ITEMS.registerSimpleItem("iron_gear");
    public static final DeferredItem<Item> SLOT_SEAL = ITEMS.register("slot_seal", () -> new Item(new Item.Properties().stacksTo(1)) {
        @Override
        public boolean hasCraftingRemainingItem(ItemStack stack) {
            return true;
        }

        @Override
        public ItemStack getCraftingRemainingItem(ItemStack stack) {
            return stack.copyWithCount(1);
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            tooltip.add(Component.translatable("tooltip.mekenthalpy.slot_seal").withStyle(ChatFormatting.GRAY));
        }
    });
    public static final DeferredItem<Item> PACKING_2X2_DIE =
            ITEMS.registerSimpleItem("packing_2x2_die", new Item.Properties().stacksTo(1));
    public static final DeferredItem<Item> PACKING_3X3_DIE =
            ITEMS.registerSimpleItem("packing_3x3_die", new Item.Properties().stacksTo(1));
    public static final DeferredItem<Item> UNPACKING_DIE =
            ITEMS.registerSimpleItem("unpacking_die", new Item.Properties().stacksTo(1));
    public static final DeferredItem<Item> SEED_RECOVERY_AUGMENT = ITEMS.register("seed_recovery_augment", () -> new Item(new Item.Properties()) {
        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            tooltip.add(Component.translatable("tooltip.mekenthalpy.seed_recovery_augment").withStyle(ChatFormatting.GRAY));
        }
    });
    public static final DeferredItem<Item> METERED_INFUSION_AUGMENT = ITEMS.register("metered_infusion_augment", () -> new Item(new Item.Properties()) {
        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            tooltip.add(Component.translatable("tooltip.mekenthalpy.metered_infusion_augment").withStyle(ChatFormatting.GRAY));
        }
    });
    public static final DeferredItem<Item> SLAG_SORTING_AUGMENT = ITEMS.register("slag_sorting_augment", () -> new Item(new Item.Properties()) {
        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            tooltip.add(Component.translatable("tooltip.mekenthalpy.slag_sorting_augment").withStyle(ChatFormatting.GRAY));
        }
    });
    public static final DeferredItem<Item> HEAT_RECOVERY_AUGMENT = ITEMS.register("heat_recovery_augment", () -> new Item(new Item.Properties()) {
        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            tooltip.add(Component.translatable("tooltip.mekenthalpy.heat_recovery_augment").withStyle(ChatFormatting.GRAY));
        }
    });

    public static final DeferredItem<Item> SAWDUST_RECOVERY_AUGMENT =
            ITEMS.register("sawdust_recovery_augment", () -> new Item(new Item.Properties()) {
                @Override
                public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
                    tooltip.add(Component.translatable("tooltip.mekenthalpy.sawdust_recovery_augment").withStyle(ChatFormatting.GRAY));
                }
            });

    private EnthalpyItems() {
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }
}
