package dev.eotp.edition.integration.stormflash;

import cn.howxu.mmcr.api.machine.MachineRegistry;
import cn.howxu.mmcr.api.recipe.MachineRecipe;
import cn.howxu.mmcr.api.recipe.MachineRecipeBuilder;
import cn.howxu.mmcr.api.recipe.RecipeRegistry;
import cn.howxu.mmcr.internal.registration.MachineRecipeConverter;
import cn.howxu.mmcr.internal.registration.RuntimeContentCoordinator;
import com.aetherteam.aether.recipe.recipes.item.EnchantingRecipe;
import com.mojang.logging.LogUtils;
import com.nred.nuclearcraft.handler.BlockEntityInfoHandler;
import com.nred.nuclearcraft.recipe.SizedChanceItemIngredient;
import com.nred.nuclearcraft.recipe.processor.AlloyFurnaceRecipe;
import dev.eotp.core.EOTPCore;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import org.slf4j.Logger;

/** Adapt the final recipe objects once per data reload. MMCR owns lookup, JEI sync, IO and runtime. */
public final class StormflashPools {
    private static final Logger LOG = LogUtils.getLogger();
    static final ResourceLocation FURNACE = pool("furnace");
    static final ResourceLocation BLAST = pool("blast_furnace");
    static final ResourceLocation ALTAR = pool("altar");
    private static final String PREFIX = "stormflash_proxy/";

    private StormflashPools() {}

    private static ResourceLocation pool(String suffix) {
        return ResourceLocation.fromNamespaceAndPath("kubejs", "stormflash_electric_" + suffix);
    }

    public static void onReload(AddReloadListenerEvent event) {
        var resources = event.getServerResources();
        var tags = event.getConditionContext();
        var registries = event.getRegistryAccess();
        event.addListener((ResourceManagerReloadListener) manager ->
                publish(resources.getRecipeManager().getRecipes(), registries, tags));
    }

    private static void publish(Iterable<RecipeHolder<?>> source, HolderLookup.Provider registries, ICondition.IContext tags) {
        if (!MachineRegistry.containsRecipePool(FURNACE) || !MachineRegistry.containsRecipePool(BLAST)
                || !MachineRegistry.containsRecipePool(ALTAR)) return;
        var recipes = new LinkedHashMap<>(RecipeRegistry.kubeJSSnapshot());
        // Rebuild only our namespace. A removed source must not survive /reload.
        recipes.keySet().removeIf(id -> EOTPCore.MOD_ID.equals(id.getNamespace()) && id.getPath().startsWith(PREFIX));
        int smelting = 0, alloy = 0, enchanting = 0;
        var mods = ModList.get();
        boolean aether = mods.isLoaded("aether");
        boolean nuclear = mods.isLoaded("nuclearcraftneohaul");
        double baseTime = nuclear ? BlockEntityInfoHandler.getProcessorMenuInfo("alloy_furnace").getDefaultProcessTime() : 0;
        for (var holder : source) {
            MachineRecipe mirrored = convert(holder, registries, tags, baseTime, aether, nuclear);
            if (mirrored == null) continue;
            recipes.put(mirrored.id(), mirrored);
            if (mirrored.recipePoolId().equals(FURNACE)) smelting++;
            else if (mirrored.recipePoolId().equals(BLAST)) alloy++;
            else enchanting++;
        }
        RuntimeContentCoordinator.replaceKubeJSRecipesAndSnapshot(recipes);
        LOG.info("Stormflash pools reloaded: {} furnace, {} Aether altar, {} NC alloy", smelting, enchanting, alloy);
    }

    static MachineRecipe convert(RecipeHolder<?> holder, HolderLookup.Provider registries, ICondition.IContext tags, double baseTime) {
        return convert(holder, registries, tags, baseTime, true, true);
    }

    static MachineRecipe convert(RecipeHolder<?> holder, HolderLookup.Provider registries, ICondition.IContext tags,
                                 double baseTime, boolean aether, boolean nuclear) {
        var recipe = holder.value();
        if (recipe instanceof AbstractCookingRecipe cook) {
            boolean altar = aether && cook instanceof EnchantingRecipe;
            if (!altar && cook.getType() != RecipeType.SMELTING) return null;
            var inputs = cook.getIngredients();
            var result = cook.getResultItem(registries);
            if (inputs.size() != 1 || inputs.getFirst().isEmpty() || result.isEmpty() || cook.getCookingTime() <= 0) return null;
            return finish(prepare(altar ? ALTAR : FURNACE, holder.id(), cook.getCookingTime(), altar ? 64 : 32)
                    .parallelized(true).inputItem(inputs.getFirst(), 1).outputItem(result.copy()));
        }
        if (!nuclear || !(recipe instanceof AlloyFurnaceRecipe nc)
                || nc.itemIngredients.size() != 2 || nc.itemProducts.size() != 1
                || !nc.fluidIngredients.isEmpty() || !nc.fluidProducts.isEmpty()) return null;
        var left = nc.itemIngredients.getFirst();
        var right = nc.itemIngredients.getLast();
        var product = nc.itemProducts.getFirst();
        // Never turn stochastic products or catalysts into guaranteed, free materials.
        if (left.count() <= 0 || right.count() <= 0 || product.count() <= 0
                || left.ingredient().isEmpty() || right.ingredient().isEmpty()
                || product.chancePercent() != 100 || left.chancePercent() != 100 || right.chancePercent() != 100) return null;
        var stack = alloyOutput(product, tags);
        if (stack.isEmpty()) {
            LOG.warn("Stormflash: skipping alloy recipe {} with no enabled product", holder.id());
            return null;
        }
        return finish(prepare(BLAST, holder.id(), positiveCeil(nc.getBaseProcessTime(baseTime)), positiveCeil(nc.getBaseProcessPower(64)))
                .inputItem(left.ingredient(), left.count()).inputItem(right.ingredient(), right.count()).outputItem(stack));
    }

    static int positiveCeil(double value) {
        return Math.max(1, (int)Math.ceil(value));
    }

    static ItemStack alloyOutput(SizedChanceItemIngredient product, ICondition.IContext tags) {
        // The new tags have been loaded, but the built-in item registry still has the previous binding.
        // Reading Ingredient.getItems() for #c:ingots/... here can cache the NeoForge "empty tag" barrier.
        var ingredient = product.ingredient();
        if (ingredient.isCustom()) return product.getStackRaw().copyWithCount(product.count());
        for (var value : ingredient.getValues()) {
            if (value instanceof Ingredient.ItemValue item) return item.item().copyWithCount(product.count());
            if (value instanceof Ingredient.TagValue tag) {
                for (var holder : tags.getTag(tag.tag())) {
                    var output = new ItemStack(holder, product.count());
                    if (!output.isEmpty()) return output;
                }
            }
        }
        return ItemStack.EMPTY;
    }

    private static MachineRecipeBuilder prepare(ResourceLocation pool, ResourceLocation source, int ticks, long fe) {
        var id = ResourceLocation.fromNamespaceAndPath(EOTPCore.MOD_ID,
                PREFIX + pool.getPath() + "/" + source.getNamespace() + "/" + source.getPath());
        return MachineRecipeBuilder.recipe(id).recipePool(pool).duration(ticks).inputEnergy(fe);
    }

    private static MachineRecipe finish(MachineRecipeBuilder builder) {
        var definition = builder.build();
        return MachineRecipeConverter.toRecipe(definition, Map.of(), Map.of()).withId(definition.id());
    }
}
