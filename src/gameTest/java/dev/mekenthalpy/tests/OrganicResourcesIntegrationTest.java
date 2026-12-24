package dev.mekenthalpy.tests;

import dev.mekenthalpy.material.OrganicResources;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class OrganicResourcesIntegrationTest {
    @GameTest(template = "phase2")
    public static void apatiteAndBoneMealMakePhytoGroByHand(GameTestHelper test) {
        var world = test.getLevel();
        var apatite = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("mekenthalpy:apatite")).orElseThrow();
        var grid = CraftingInput.of(2, 1, List.of(new ItemStack(apatite), new ItemStack(Items.BONE_MEAL)));
        var recipe = world.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, world).orElseThrow();
        test.assertTrue(recipe.id().equals(ResourceLocation.parse("mekenthalpy:organics/phytogro"))
                        && ItemStack.matches(recipe.value().assemble(grid, world.registryAccess()), OrganicResources.PHYTOGRO.toStack()),
                "One apatite and one bone meal must make one Phyto-Gro");
        test.succeed();
    }
}
