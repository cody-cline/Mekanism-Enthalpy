package dev.mekenthalpy;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.config.UpgradeServerConfig;
import dev.mekenthalpy.crop.CultivationBlocks;
import dev.mekenthalpy.fluid.EnthalpyFluids;
import dev.mekenthalpy.integration.mekanism.CarriedMachineLoot;
import dev.mekenthalpy.integration.mekanism.AddonStorageUpgrades;
import dev.mekenthalpy.integration.mekanism.EngineeringVision;
import dev.mekenthalpy.item.EnthalpyCreativeTab;
import dev.mekenthalpy.item.CultivationItems;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.item.Holding;
import dev.mekenthalpy.item.filter.IngressFilterItem;
import dev.mekenthalpy.item.innovation.InnovationItems;
import dev.mekenthalpy.item.portable.PortableEquipment;
import dev.mekenthalpy.menu.MachineAugmentControl;
import dev.mekenthalpy.miner.VirtualMining;
import dev.mekenthalpy.material.FoundationMaterials;
import dev.mekenthalpy.material.OrganicResources;
import dev.mekenthalpy.material.Rockwool;
import dev.mekenthalpy.machine.AlchemyDeviceBlocks;
import dev.mekenthalpy.machine.EnvironmentalGeneratorBlocks;
import dev.mekenthalpy.machine.FlowRegulatorBlocks;
import dev.mekenthalpy.machine.HarvestDeviceBlocks;
import dev.mekenthalpy.machine.LogisticsDeviceBlocks;
import dev.mekenthalpy.machine.WorkbenchBlocks;
import dev.mekenthalpy.machine.FluidTransposerBlocks;
import dev.mekenthalpy.machine.InductionReclaimerBlocks;
import dev.mekenthalpy.machine.OrganicInfuserBlocks;
import dev.mekenthalpy.machine.RockMelterBlocks;
import dev.mekenthalpy.machine.SolidProcessorBlocks;
import dev.mekenthalpy.machine.HigherFactories;
import dev.mekenthalpy.recipe.AdaptiveProcessingRule;
import dev.mekenthalpy.recipe.BulkBrewingRecipe;
import dev.mekenthalpy.recipe.DiffuserReagentRecipe;
import dev.mekenthalpy.recipe.FluidTransposingRecipe;
import dev.mekenthalpy.recipe.FishingBaitRecipe;
import dev.mekenthalpy.recipe.HiveHarvestRecipe;
import dev.mekenthalpy.recipe.InductionCatalystRecipe;
import dev.mekenthalpy.recipe.MetalReclaimingRecipe;
import dev.mekenthalpy.recipe.NativeSmeltingRecipe;
import dev.mekenthalpy.integration.mekanism.NativeProcessingExperience;
import dev.mekenthalpy.recipe.OrganicCatalystRecipe;
import dev.mekenthalpy.recipe.OrganicInfusingRecipe;
import dev.mekenthalpy.recipe.OptionalModCondition;
import dev.mekenthalpy.recipe.FunctionalStorageRecipe;
import dev.mekenthalpy.recipe.ReclaimingSawingRecipe;
import dev.mekenthalpy.recipe.RockMeltingRecipe;
import dev.mekenthalpy.recipe.RockGeneratingRecipe;
import dev.mekenthalpy.recipe.SolidProcessingRecipe;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import dev.mekenthalpy.upgrade.UpgradeTooltips;
import mekanism.api.MekanismAPI;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import org.slf4j.Logger;

@Mod(Enthalpy.MOD_ID)
public final class Enthalpy {
    public static final String MOD_ID = "mekenthalpy";
    private static final Logger LOGGER = LogUtils.getLogger();

    public Enthalpy(IEventBus modBus, ModContainer mod) {
        UpgradeServerConfig.register(modBus, mod);
        CultivationBlocks.register(modBus);
        EnthalpyItems.register(modBus);
        if (ModList.get().isLoaded("ae2ltpp")) {
            dev.mekenthalpy.integration.ae2lt.PackagedProcessing.register(modBus);
        }
        CultivationItems.register(modBus);
        InnovationItems.register(modBus);
        Holding.register(modBus);
        IngressFilterItem.register(modBus);
        PortableEquipment.register(modBus);
        FoundationMaterials.register(modBus);
        OrganicResources.register(modBus);
        Rockwool.register(modBus);
        EnthalpyCreativeTab.register(modBus);
        MachineUpgrades.register(modBus);
        UpgradeTooltips.register(modBus);
        CarriedMachineLoot.register(modBus);
        EngineeringVision.register(modBus);
        MachineAugmentControl.register(modBus);
        VirtualMining.register(modBus);
        EnthalpyFluids.register(modBus);
        OrganicInfusingRecipe.register(modBus);
        OrganicCatalystRecipe.register(modBus);
        OptionalModCondition.register(modBus);
        FunctionalStorageRecipe.register(modBus);
        OrganicInfuserBlocks.register(modBus);
        FluidTransposingRecipe.register(modBus);
        FluidTransposerBlocks.register(modBus);
        AdaptiveProcessingRule.register(modBus);
        MetalReclaimingRecipe.register(modBus);
        InductionCatalystRecipe.register(modBus);
        InductionReclaimerBlocks.register(modBus);
        RockMeltingRecipe.register(modBus);
        RockGeneratingRecipe.register(modBus);
        EnvironmentalGeneratorBlocks.register(modBus);
        HiveHarvestRecipe.register(modBus);
        FishingBaitRecipe.register(modBus);
        HarvestDeviceBlocks.register(modBus);
        LogisticsDeviceBlocks.register(modBus);
        FlowRegulatorBlocks.register(modBus);
        DiffuserReagentRecipe.register(modBus);
        AlchemyDeviceBlocks.register(modBus);
        WorkbenchBlocks.register(modBus);
        dev.mekenthalpy.machine.AutomationBlocks.register(modBus);
        dev.mekenthalpy.item.CreatureCapsules.register(modBus);
        dev.mekenthalpy.recipe.ArcaneRecipe.register(modBus);
        RockMelterBlocks.register(modBus);
        ReclaimingSawingRecipe.register(modBus);
        NativeSmeltingRecipe.register(modBus);
        NativeProcessingExperience.register(modBus);
        SolidProcessingRecipe.register(modBus);
        BulkBrewingRecipe.register(modBus);
        SolidProcessorBlocks.register(modBus);
        HigherFactories.register(modBus);
        modBus.addListener(this::onCommonSetup);
    }

    private void onCommonSetup(FMLCommonSetupEvent event) {
        AddonStorageUpgrades.onCommonSetup(event);
        LOGGER.info("Mekanism: Enthalpy initialized with Mekanism chemical registry key {}",
                MekanismAPI.CHEMICAL_REGISTRY_NAME.location());
    }
}
