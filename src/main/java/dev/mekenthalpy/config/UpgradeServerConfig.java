package dev.mekenthalpy.config;

import dev.mekenthalpy.upgrade.MachineUpgrades;
import java.math.BigDecimal;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class UpgradeServerConfig {
    private static final Limits DEFAULTS = new Limits(true, true, true, MachineUpgrades.SOCKET_COUNT,
            BigDecimal.valueOf(16), BigDecimal.ZERO, 4096);

    private static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue ENABLED;
    private static final ModConfigSpec.BooleanValue ALLOW_NATIVE_MEKANISM;
    private static final ModConfigSpec.BooleanValue ALLOW_SPECIALIZATIONS;
    private static final ModConfigSpec.IntValue MAX_SLOTS;
    private static final ModConfigSpec.DoubleValue MAX_CAPACITY;
    private static final ModConfigSpec.DoubleValue MIN_ENERGY_USAGE;
    private static final ModConfigSpec.IntValue MAX_PROCESSING_OPERATIONS;

    private static volatile Limits current = DEFAULTS;

    static {
        var builder = new ModConfigSpec.Builder();
        builder.push("upgrades");
        ENABLED = builder.comment("Enable Enthalpy components and augments. Installed items remain recoverable when disabled.")
                .define("enabled", DEFAULTS.enabled());
        ALLOW_NATIVE_MEKANISM = builder.comment("Allow Enthalpy components and augments on Mekanism's own machines and factories.")
                .define("allowNativeMekanism", DEFAULTS.allowNativeMekanism());
        ALLOW_SPECIALIZATIONS = builder.comment("Enable specialist augments such as seed recovery, metered infusion, slag sorting and heat recovery.")
                .define("allowSpecializations", DEFAULTS.allowSpecializations());
        MAX_SLOTS = builder.comment("Maximum number of regular augment slots per machine, within its data pack component limit. Zero also disables the bulk ejection socket.")
                .defineInRange("maxSlots", DEFAULTS.maxSlots(), 0, MachineUpgrades.SOCKET_COUNT);
        MAX_CAPACITY = builder.comment("Maximum effective energy, fluid and chemical capacity multiplier supplied by Enthalpy upgrades.")
                .defineInRange("maxCapacityMultiplier", DEFAULTS.maxCapacityMultiplier().doubleValue(), 1, 16);
        MIN_ENERGY_USAGE = builder.comment("Minimum combined energy usage multiplier from energy-efficiency augments. Zero uses the data pack limits.")
                .defineInRange("minEnergyUsageMultiplier", DEFAULTS.minEnergyUsageMultiplier().doubleValue(), 0, 1);
        MAX_PROCESSING_OPERATIONS = builder.comment("Maximum sequential batches per tick per lane for Enthalpy's own machines. Mekanism's native recipe cache uses its own input, output and energy constraints.")
                .defineInRange("maxProcessingOperationsPerTick", DEFAULTS.maxProcessingOperationsPerTick(), 1, 4096);
        builder.pop();
        SPEC = builder.build();
    }

    private UpgradeServerConfig() {
    }

    public static void register(IEventBus modBus, ModContainer mod) {
        modBus.addListener(UpgradeServerConfig::onLoading);
        modBus.addListener(UpgradeServerConfig::onReloading);
        modBus.addListener(UpgradeServerConfig::onUnloading);
        mod.registerConfig(ModConfig.Type.SERVER, SPEC);
    }

    public static Limits limits() {
        return current;
    }

    private static void onLoading(ModConfigEvent.Loading event) {
        refresh(event.getConfig());
    }

    private static void onReloading(ModConfigEvent.Reloading event) {
        refresh(event.getConfig());
    }

    private static void onUnloading(ModConfigEvent.Unloading event) {
        if (event.getConfig().getSpec() == SPEC) {
            current = DEFAULTS;
        }
    }

    private static void refresh(ModConfig config) {
        if (config.getSpec() == SPEC) {
            current = new Limits(ENABLED.get(), ALLOW_NATIVE_MEKANISM.get(), ALLOW_SPECIALIZATIONS.get(), MAX_SLOTS.get(),
                    BigDecimal.valueOf(MAX_CAPACITY.get()), BigDecimal.valueOf(MIN_ENERGY_USAGE.get()), MAX_PROCESSING_OPERATIONS.get());
        }
    }

    public record Limits(boolean enabled, boolean allowNativeMekanism, boolean allowSpecializations, int maxSlots,
                         BigDecimal maxCapacityMultiplier, BigDecimal minEnergyUsageMultiplier, int maxProcessingOperationsPerTick) {
        public boolean allowsMachine(ResourceLocation machine) {
            return enabled && (allowNativeMekanism || !machine.getNamespace().equals("mekanism"));
        }
    }
}
