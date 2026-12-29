package dev.eotp.edition.integration.mining.client;

import blusunrize.immersiveengineering.api.crafting.StackWithChance;
import blusunrize.immersiveengineering.api.excavator.MineralMix;
import cn.howxu.mmcr.api.recipe.MachineOutput;
import cn.howxu.mmcr.api.recipe.MachineRecipe;
import cn.howxu.mmcr.api.recipe.requirement.EnergyRequirement;
import cn.howxu.mmcr.api.recipe.requirement.RequirementHandlerRegistry;
import cn.howxu.mmcr.compat.jei.JeiIngredientAdapterRegistry;
import cn.howxu.mmcr.compat.jei.MachineRecipeDisplay;
import cn.howxu.mmcr.compat.jei.MachineRecipeLayout;
import java.util.*;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MiningJeiTest {
    @BeforeAll @SuppressWarnings("deprecation") static void boot() throws ReflectiveOperationException {
        net.minecraft.SharedConstants.tryDetectVersion();
        if (net.neoforged.fml.loading.LoadingModList.get() == null)
            net.neoforged.fml.loading.LoadingModList.of(List.of(),List.of(),List.of(),List.of(),Map.of());
        if (net.neoforged.fml.ModList.get() == null) net.neoforged.fml.ModList.of(List.of(),List.of());
        // A plain JUnit launch never runs ModLoader's final setLoadedMods step.
        // Complete the same empty-mod bootstrap before MMCR probes for Mekanism.
        var list = net.neoforged.fml.ModList.get();
        var loaded = net.neoforged.fml.ModList.class.getDeclaredMethod("setLoadedMods", List.class);
        loaded.setAccessible(true);
        loaded.invoke(list, List.of());
        net.minecraft.server.Bootstrap.bootStrap();
        var types = (MappedRegistry<RecipeType<?>>) BuiltInRegistries.RECIPE_TYPE;
        var id = ResourceLocation.parse("immersiveengineering:mineral_mix");
        if (!types.containsKey(id)) {
            types.unfreeze();
            try { Registry.register(types, id, new RecipeType<MineralMix>() {}); }
            finally { types.freeze(); }
        }
        RequirementHandlerRegistry.registerBuiltIns();
        JeiIngredientAdapterRegistry.registerBuiltIns();
    }


    static MineralMix mix(float miss) {
        return new MineralMix(List.of(new StackWithChance(new ItemStack(Items.RAW_COPPER),.2F),
                new StackWithChance(new ItemStack(Items.RAW_IRON), .4F),
                new StackWithChance(new ItemStack(Items.RAW_IRON), .4F)),
                List.of(new StackWithChance(new ItemStack(Items.GRAVEL), .75F),
                        new StackWithChance(new ItemStack(Items.SAND), .25F)),1,miss,List.of(),Blocks.STONE);
    }
    @Test void probabilitiesAccountForSpoilsAndMergedRolls() {
        var ores = MiningJei.products(mix(.20F));
        assertEquals(4, ores.size());
        assertArrayEquals(new double[]{.16,.64,.15,.05},ores.stream().mapToDouble(MachineOutput::chance).toArray(),1E-6);
        assertEquals(1.0,ores.stream().mapToDouble(MachineOutput::chance).sum(),1E-6);
        assertEquals(0,MiningJei.products(mix(0)).getLast().chance(),1E-6);
        assertEquals(0,MiningJei.products(mix(1)).getFirst().chance(),1E-6);
    }
    @Test void distinguishesNamespacesAndRecipeKinds() {
        for (var name : List.of("kubejs:nether/copper", "immersiveengineering:nether/copper", "c:root")) {
            var id = ResourceLocation.parse(name);
            var first = MiningJei.page(true,id);
            var second = MiningJei.page(false,id);
            assertNotEquals(first, second);
            assertTrue(MiningJei.ore(first));
            assertFalse(MiningJei.well(first));
            assertEquals(id,MiningJei.original(first));
            assertEquals(id,MiningJei.original(second));
        }
    }
    @Test void naturalOutputsAndNoRealItemInput() {
        var id = ResourceLocation.parse("kubejs:vein_excavator");
        var proxy = new MachineRecipe(id.withSuffix("/bucket"),id,45,List.of(new EnergyRequirement(4096)),
                List.of(),List.of(),0,1,false,true,false,Set.of());
        var original=MachineRecipeDisplay.from(proxy);
        var source=ResourceLocation.parse("kubejs:vein/copper");
        var shown=MiningJei.view(null,original, MiningJei.page(true,source), MiningJei.products(mix(.2F)));
        assertTrue(original.itemOutputs().isEmpty());
        assertEquals(1,proxy.runtimeRequirements().size());
        assertTrue(shown.itemInputs().isEmpty());
        assertEquals(4,shown.itemOutputs().size());
        assertEquals(.64F,shown.itemOutputs().get(1).chance(),1E-6);
        assertEquals(1,shown.energyInputs().size());
        assertEquals(45,shown.durationTicks());
        var withSample = MiningJei.sample(shown,shown.entries());
        assertFalse(withSample.getLast().transferable());
        assertEquals(4,withSample.stream().filter(e -> e.role()==mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT).count());
        Map<ResourceLocation,List<MachineRecipeDisplay>> group = new LinkedHashMap<>();
        group.put(id,List.of(original));
        MiningJei.replace(group,id,proxy.id(),d -> List.of(shown));
        assertEquals(List.of(shown),group.get(id));
        MiningJei.replace(group,id,proxy.id(),d -> fail("A page must not expand twice"));
        var well=MiningJei.view(null,original,MiningJei.page(false,source),
                List.of(new MachineOutput.FluidOutput(new FluidStack(Fluids.WATER,300),1F)));
        ExcavatorPageSize.refresh(List.of(shown));
        try {
            var frame = ExcavatorPageSize.fit(shown, MachineRecipeLayout.forDisplay(shown, 4));
            int left = frame.transferButtonX();
            int top = frame.transferButtonY() - 3;
            assertTrue(ExcavatorPageSize.overTransfer(shown, frame, left, top));
            assertTrue(ExcavatorPageSize.overTransfer(shown, frame, left + 12.99, top + 12.99));
            assertFalse(ExcavatorPageSize.overTransfer(shown, frame, left + 13, top));
            assertFalse(ExcavatorPageSize.overTransfer(shown, frame, left, top + 13));
            assertFalse(ExcavatorPageSize.overTransfer(well, frame, left, top));
        } finally {
            ExcavatorPageSize.refresh(null);
        }
        assertEquals(1,well.fluidOutputs().size());
        assertEquals(300,well.fluidOutputs().getFirst().stack().getAmount());
    }
}
