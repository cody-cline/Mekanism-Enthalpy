package dev.mekenthalpy.tests;

import dev.mekenthalpy.Enthalpy;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.machine.OrganicInfuserBlocks;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import dev.mekenthalpy.upgrade.MachineUpgrades.InstallResult;
import java.util.LinkedHashMap;
import java.util.Map;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tile.machine.TileEntityEnergizedSmelter;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class ServerUpgradeConfigTest {
    private static final Map<String, Object> DEFAULTS = Map.of(
            "enabled", true, "allowNativeMekanism", true, "allowSpecializations", true,
            "maxSlots", 8, "maxCapacityMultiplier", 16.0, "minEnergyUsageMultiplier", 0.0);
    private static ModConfig config;

    static void watchConfig() {
        ModList.get().getModContainerById(Enthalpy.MOD_ID).orElseThrow().getEventBus()
                .addListener(ServerUpgradeConfigTest::captureServerConfig);
    }

    private static void captureServerConfig(ModConfigEvent.Loading event) {
        if (event.getConfig().getFileName().equals("mekenthalpy-server.toml")) {
            config = event.getConfig();
        }
    }

    @GameTest(template = "phase2")
    public static void liveLimitsRetainEnergyAndInstalledParts(GameTestHelper test) {
        test.assertTrue(config != null && config.getType() == ModConfig.Type.SERVER && config.getLoadedConfig() != null,
                "NeoForge must load a registered world configuration before any test runs");
        var original = new LinkedHashMap<String, Object>();
        var loaded = config.getLoadedConfig().config();
        DEFAULTS.keySet().forEach(key -> original.put(key, loaded.get("upgrades." + key)));
        try {
            reload(DEFAULTS);
            exerciseLimits(test);
        } finally {
            reload(original);
        }
        test.succeed();
    }

    private static void exerciseLimits(GameTestHelper test) {
        var nativePos = new BlockPos(0, 1, 0);
        var infuserPos = new BlockPos(1, 1, 0);
        test.setBlock(nativePos, MekanismBlocks.ENERGIZED_SMELTER.get());
        test.setBlock(infuserPos, OrganicInfuserBlocks.BLOCK.get());
        var smelter = (TileEntityEnergizedSmelter) test.getBlockEntity(nativePos);
        var infuser = test.getBlockEntity(infuserPos);
        var coil = new ItemStack(EnthalpyItems.ENERGY_COIL_AUGMENT.get());
        var seed = new ItemStack(EnthalpyItems.SEED_RECOVERY_AUGMENT.get());
        test.assertTrue(MachineUpgrades.installComponent(smelter, component()) == InstallResult.INSTALLED
                        && MachineUpgrades.installAugment(smelter, 0, coil) == InstallResult.INSTALLED
                        && MachineUpgrades.installComponent(infuser, component()) == InstallResult.INSTALLED
                        && MachineUpgrades.installAugment(infuser, 0, seed) == InstallResult.INSTALLED,
                "Both a native machine and an Enthalpy machine must obey the default rules");
        var energy = smelter.getEnergyContainer();
        long baseCapacity = energy.getBaseMaxEnergy();
        long stored = energy.getMaxEnergy();
        energy.setEnergy(stored);
        reload(Map.of("maxCapacityMultiplier", 1.25));
        var stats = MachineUpgrades.stats(smelter);
        test.assertTrue(stats.slots() == 1 && stats.activeAugmentMask() == 1
                        && energy.getMaxEnergy() == baseCapacity * 5 / 4 && energy.getEnergy() == stored && energy.getNeeded() == 0,
                "Server settings must cap capacity without erasing existing energy");
        test.assertTrue(energy.insert(1, Action.EXECUTE, AutomationType.EXTERNAL) == 1
                        && energy.extract(1, Action.EXECUTE, AutomationType.INTERNAL) == 1 && energy.getEnergy() == stored - 1,
                "Above-capacity storage must reject charge and still allow work");

        int socket = MachineUpgrades.EJECTION_SOCKET;
        var ejector = EnthalpyItems.BULK_EJECTION_AUGMENT.toStack(2);
        test.assertTrue(MachineUpgrades.installAugment(smelter, socket, ejector) == InstallResult.INSTALLED
                        && ejector.getCount() == 1 && MachineUpgrades.bulkEjection(smelter).isPresent(),
                "The dedicated ejection socket must be available with a full regular row");
        reload(Map.of("maxSlots", 0));
        var newCoil = new ItemStack(EnthalpyItems.ENERGY_COIL_AUGMENT.get());
        test.assertTrue(MachineUpgrades.stats(smelter).slots() == 0 && MachineUpgrades.stats(smelter).activeAugmentMask() == 0
                        && MachineUpgrades.installAugment(smelter, 0, newCoil) == InstallResult.INVALID_SLOT
                        && newCoil.getCount() == 1 && !MachineUpgrades.augment(smelter, 0).isEmpty(),
                "A lowered socket limit must pause existing parts and leave rejected items in the cursor");
        test.assertTrue(!MachineUpgrades.ejectionSocketUsable(smelter) && MachineUpgrades.bulkEjection(smelter).isEmpty()
                        && MachineUpgrades.installAugment(smelter, socket, ejector) == InstallResult.INVALID_SLOT
                        && ejector.getCount() == 1 && ItemStack.matches(MachineUpgrades.augment(smelter, socket), ejector),
                "Disabling all sockets must pause the ejector while preserving its stack");

        reload(Map.of("maxSlots", 8, "allowNativeMekanism", false));
        test.assertTrue(!MachineUpgrades.canInstall(smelter) && MachineUpgrades.stats(smelter).energyCapacity(100) == 100
                        && MachineUpgrades.installAugment(smelter, 0, newCoil) == InstallResult.DISABLED_BY_SERVER
                        && MachineUpgrades.stats(infuser).seedRecovery(),
                "The native-Mekanism switch must only deactivate that namespace");

        reload(Map.of("allowNativeMekanism", true, "allowSpecializations", false));
        test.assertTrue(!MachineUpgrades.ejectionSocketUsable(smelter) && MachineUpgrades.bulkEjection(smelter).isEmpty(),
                "The dedicated socket must observe the specialist augment setting");
        var recovered = MachineUpgrades.removeAugment(infuser, 0);
        test.assertTrue(!MachineUpgrades.stats(infuser).seedRecovery() && recovered.is(EnthalpyItems.SEED_RECOVERY_AUGMENT.get())
                        && MachineUpgrades.removeAugment(infuser, 0).isEmpty()
                        && MachineUpgrades.installAugment(infuser, 0, recovered) == InstallResult.DISABLED_BY_SERVER && recovered.getCount() == 1,
                "A disabled specialist part must remain recoverable once and cannot be reinstalled while disabled");

        reload(Map.of("enabled", false));
        var replacement = component();
        test.assertTrue(!MachineUpgrades.canInstall(infuser) && MachineUpgrades.installComponent(infuser, replacement) == InstallResult.DISABLED_BY_SERVER
                        && replacement.getCount() == 1 && energy.getEnergy() == stored - 1,
                "Master switch must protect both cursor items and energy");
        reload(DEFAULTS);
        test.assertTrue(MachineUpgrades.stats(smelter).activeAugmentMask() == (1 | 1 << socket)
                        && MachineUpgrades.bulkEjection(smelter).isPresent()
                        && energy.getMaxEnergy() == stored && energy.getEnergy() == stored - 1,
                "Restoring defaults must reactivate the original part without adding energy");
    }

    private static ItemStack component() {
        return new ItemStack(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.get());
    }

    private static void reload(Map<String, Object> changes) {
        var loaded = config.getLoadedConfig();
        changes.forEach((key, value) -> loaded.config().set("upgrades." + key, value));
        config.getSpec().acceptConfig(loaded);
        ModList.get().getModContainerById(Enthalpy.MOD_ID).orElseThrow().acceptEvent(new ModConfigEvent.Reloading(config));
    }
}
