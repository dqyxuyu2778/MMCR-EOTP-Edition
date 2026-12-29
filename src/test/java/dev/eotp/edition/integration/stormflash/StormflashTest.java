package dev.eotp.edition.integration.stormflash;

import cn.howxu.mmcr.api.recipe.MachineRecipe;
import cn.howxu.mmcr.api.recipe.requirement.EnergyRequirement;
import cn.howxu.mmcr.api.recipe.requirement.ItemRequirement;
import com.nred.nuclearcraft.recipe.SizedChanceItemIngredient;
import com.nred.nuclearcraft.recipe.processor.AlloyFurnaceRecipe;
import java.util.List;
import java.util.Map;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.*;
import net.neoforged.neoforge.common.conditions.ICondition;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class StormflashTest {
    @BeforeAll @SuppressWarnings("deprecation") static void boot() {
        net.minecraft.SharedConstants.tryDetectVersion();
        if (net.neoforged.fml.loading.LoadingModList.get() == null)
            net.neoforged.fml.loading.LoadingModList.of(List.of(),List.of(),List.of(),List.of(),Map.of());
        if (net.neoforged.fml.ModList.get() == null)
            net.neoforged.fml.ModList.of(List.of(),List.of());
        net.minecraft.server.Bootstrap.bootStrap();
    }
    private static ResourceLocation id(String name) { return ResourceLocation.parse(name); }
    private static MachineRecipe proxy(Recipe<?> src) {
        return StormflashPools.convert(new RecipeHolder<>(id("sample:smelt/metal"),src),
                RegistryAccess.EMPTY, ICondition.IContext.EMPTY, 400);
    }
    private static long energy(MachineRecipe m) {
        return m.requirements().stream().filter(EnergyRequirement.class::isInstance)
                .map(EnergyRequirement.class::cast).findFirst().orElseThrow().fePerTick();
    }
    private static List<ItemRequirement> items(MachineRecipe m) {
        return m.requirements().stream().filter(ItemRequirement.class::isInstance)
                .map(ItemRequirement.class::cast).toList();
    }
    @Test void optionalFamiliesDoNotGateOrdinarySmelting() {
        var oven = new SmeltingRecipe("",CookingBookCategory.MISC,Ingredient.of(Items.CLAY),
                new ItemStack(Items.BRICKS,4),0.1f,177);
        var vanilla = StormflashPools.convert(new RecipeHolder<>(id("sample:smelt/test"), oven),
                RegistryAccess.EMPTY, ICondition.IContext.EMPTY, 0, false, false);
        assertEquals(StormflashPools.FURNACE, vanilla.recipePoolId());
        assertEquals(177, vanilla.tickTime());
        assertEquals(32, energy(vanilla));
        var in = new SizedChanceItemIngredient(Ingredient.of(Items.GOLD_INGOT),1);
        var out = new SizedChanceItemIngredient(Ingredient.of(Items.GOLD_NUGGET),5);
        var alloy = new AlloyFurnaceRecipe(List.of(in,in),List.of(out),List.of(),List.of(),1.5,2,0);
        assertNull(StormflashPools.convert(new RecipeHolder<>(id("sample:alloy/off"),alloy),
                RegistryAccess.EMPTY, ICondition.IContext.EMPTY, 0, true, false));
    }

    @Test void smeltingKeepsAlternativesQuantityComponentsAndEnergy() {
        ItemStack out = new ItemStack(Items.BRICKS,4);
        out.set(DataComponents.CUSTOM_NAME, Component.literal("Test"));
        var ingredient = Ingredient.of(Items.CLAY,Items.CLAY_BALL);
        var cook = new SmeltingRecipe("",CookingBookCategory.MISC,ingredient,out,0.1f,177);
        var m = proxy(cook);
        assertTrue(m.isParallelized());
        assertEquals(StormflashPools.FURNACE,m.recipePoolId());
        assertEquals("eotp_core:stormflash_proxy/stormflash_electric_furnace/sample/smelt/metal",m.id().toString());
        assertEquals(177,m.tickTime());assertEquals(32,energy(m));
        assertTrue(items(m).getFirst().ingredient().test(Items.CLAY_BALL.getDefaultInstance()));
        assertTrue(items(m).getFirst().ingredient().test(Items.CLAY.getDefaultInstance()));
        assertTrue(ItemStack.matches(out,items(m).getLast().stack()));
    }
    @Test void electricAltarKeepsAetherEnchantingTimeAndResult() throws Exception {
        // Standalone tests do not run FML's mod registration. Temporarily bind just the
        // Aether type needed by the real constructor and leave the frozen registries alone.
        var type = com.aetherteam.aether.recipe.AetherRecipeTypes.ENCHANTING;
        var slot = net.neoforged.neoforge.registries.DeferredHolder.class.getDeclaredField("holder");
        slot.setAccessible(true);
        Object previous = slot.get(type);
        try {
            if (previous == null)
                slot.set(type, net.minecraft.core.Holder.direct(RecipeType.simple(id("aether:enchanting"))));
            var out = new ItemStack(Items.GLOWSTONE_DUST, 2);
            var recipe = new com.aetherteam.aether.recipe.recipes.item.EnchantingRecipe("",
                    com.aetherteam.aether.recipe.AetherBookCategory.ENCHANTING_MISC,
                    Ingredient.of(Items.REDSTONE),out,0.1f,315);
            var m = proxy(recipe);
            assertTrue(m.isParallelized());
            assertEquals(StormflashPools.ALTAR, m.recipePoolId());
            assertEquals(315,m.tickTime());assertEquals(64,energy(m));
            assertTrue(items(m).getFirst().ingredient().test(Items.REDSTONE.getDefaultInstance()));
            assertTrue(ItemStack.matches(out, items(m).getLast().stack()));
        } finally {
            slot.set(type, previous);
        }
    }
    @Test void electricBlastDoesNotUseVanillaBlasting() {
        assertNull(proxy(new BlastingRecipe("",CookingBookCategory.MISC,Ingredient.of(Items.CLAY),new ItemStack(Items.BRICK),0,100)));
        assertNull(proxy(new SmokingRecipe("",CookingBookCategory.MISC,Ingredient.of(Items.CLAY),new ItemStack(Items.BRICK),0,100)));
    }
    @Test void nuclearcraftUsesBothCountsAndMultipliers() {
        var a = new SizedChanceItemIngredient(Ingredient.of(Items.IRON_INGOT,Items.GOLD_INGOT),3);
        var b = new SizedChanceItemIngredient(Ingredient.of(Items.COPPER_INGOT),2);
        var product = new SizedChanceItemIngredient(Ingredient.of(Items.GOLD_NUGGET),5);
        var m = proxy(new AlloyFurnaceRecipe(List.of(a,b),List.of(product),List.of(),List.of(),1.5,2,0));
        assertFalse(m.isParallelized());
        assertEquals(StormflashPools.BLAST,m.recipePoolId());assertEquals(600,m.tickTime());assertEquals(128,energy(m));
        var io=items(m);assertEquals(3,io.size());
        assertEquals(3,io.get(0).count());assertEquals(2,io.get(1).count());
        assertTrue(io.get(0).ingredient().test(Items.GOLD_INGOT.getDefaultInstance()));
        assertTrue(ItemStack.matches(new ItemStack(Items.GOLD_NUGGET,5),io.get(2).stack()));
        assertNull(proxy(new AlloyFurnaceRecipe(List.of(a),List.of(product),List.of(),List.of(),1,1,0)));
    }
    @Test void ncOutputUsesNewReloadTagsWithCorrectCount() {
        var key = TagKey.create(Registries.ITEM,id("c:ingots/sample_alloy"));
        var tags = new ICondition.IContext() {
            @Override @SuppressWarnings({"unchecked","deprecation"})
            public <T> Map<ResourceLocation,java.util.Collection<net.minecraft.core.Holder<T>>> getAllTags(
                    net.minecraft.resources.ResourceKey<? extends net.minecraft.core.Registry<T>> registry) {
                if (!registry.equals(Registries.ITEM)) return Map.of();
                net.minecraft.core.Holder<T> output = (net.minecraft.core.Holder<T>)Items.GOLD_INGOT.builtInRegistryHolder();
                return Map.of(key.location(), List.of(output));
            }
        };
        var product = new SizedChanceItemIngredient(Ingredient.of(key),7);
        assertTrue(ItemStack.matches(new ItemStack(Items.GOLD_INGOT,7),StormflashPools.alloyOutput(product,tags)));
    }
    @Test void missingProductTagIsNeverAnEmptyTagBarrier() {
        var product=new SizedChanceItemIngredient(Ingredient.of(TagKey.create(Registries.ITEM, id("c:ingots/none"))),7);
        assertTrue(StormflashPools.alloyOutput(product,ICondition.IContext.EMPTY).isEmpty());
    }
}
