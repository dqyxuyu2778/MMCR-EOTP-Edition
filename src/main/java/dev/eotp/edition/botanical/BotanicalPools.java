package dev.eotp.edition.botanical;

import dev.eotp.core.botanical.AlfheimTrade;
import dev.eotp.core.botanical.PlatformRecipe;
import cn.howxu.mmcr.api.machine.MachineRegistry;
import cn.howxu.mmcr.api.recipe.MachineRecipe;
import cn.howxu.mmcr.api.recipe.MachineRecipeBuilder;
import cn.howxu.mmcr.api.recipe.RecipeRegistry;
import cn.howxu.mmcr.compat.botania.ManaRequirement;
import cn.howxu.mmcr.internal.registration.MachineRecipeConverter;
import com.mojang.logging.LogUtils;
import dev.eotp.core.EOTPCore;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import velrondevs.botania.api.recipe.ElvenTradeRecipe;
import velrondevs.botania.api.recipe.TerrestrialAgglomerationRecipe;

/** Derive the active machine pools from the enabled, post-KubeJS recipe manager each reload. */
public final class BotanicalPools {
    private static final String PREFIX = "botanical_proxy/";
    static final int TRADE_TICKS = 4;
    static final int TRADE_MANA = 500;
    private BotanicalPools() {}

    public static void onReload(AddReloadListenerEvent event) {
        var resources = event.getServerResources();
        var registries = event.getRegistryAccess();
        event.addListener((ResourceManagerReloadListener) manager ->
                publish(resources.getRecipeManager().getRecipes(),registries));
    }

    private static void publish(Iterable<RecipeHolder<?>> source, HolderLookup.Provider registry) {
        if (!MachineRegistry.containsRecipePool(BotanicalRoutes.WOOD) ||
                !MachineRegistry.containsRecipePool(BotanicalRoutes.HAW) ||
                !MachineRegistry.containsRecipePool(BotanicalRoutes.SUN) ||
                BotanicalRoutes.BEDS.stream().anyMatch(bed -> !MachineRegistry.containsRecipePool(bed.pool()))) return;
        var layouts = new BotanicalLayouts(source);
        var recipes = new LinkedHashMap<>(RecipeRegistry.kubeJSSnapshot());
        recipes.keySet().removeIf(key -> key.getNamespace().equals(EOTPCore.MOD_ID) && key.getPath().startsWith(PREFIX));
        var count = new LinkedHashMap<ResourceLocation,Integer>();
        for (var holder : source) {
            var mirror = convert(holder,registry,layouts);
            if (mirror == null) continue;
            recipes.put(mirror.id(),mirror);
            count.merge(mirror.recipePoolId(),1,Integer::sum);
        }
        layouts.install(recipes);
        LogUtils.getLogger().info("Mechanical Botania recipe pools: {}",count);
    }

    static MachineRecipe convert(RecipeHolder<?> holder, HolderLookup.Provider registry) {
        return convert(holder,registry,new BotanicalLayouts(List.of(holder)));
    }

    static MachineRecipe convert(RecipeHolder<?> holder, HolderLookup.Provider registry, BotanicalLayouts layouts) {
        var source = holder.value();
        if (source instanceof TerrestrialAgglomerationRecipe plate) {
            var bed = PlatformRecipe.Platform.DEFAULT;
            if (plate instanceof PlatformRecipe custom) {
                if (!custom.rules().replace().equals(BotanicalLayouts.UNCHANGED)) return null;
                bed = custom.rules().platform();
            }
            return mirror(holder.id(),layouts.pool(bed),plate.getIngredients(),
                    List.of(plate.getResultItem(registry)),plate.getMana(),true);
        }
        if (!(source instanceof ElvenTradeRecipe trade)) return null;
        var pool = BotanicalRoutes.WOOD;
        int mana = TRADE_MANA;
        if (trade instanceof AlfheimTrade custom) {
            if (custom.change().isPresent()) return null;
            pool = layouts.pool(custom.gate());
            if (pool == null) return null;
            mana = custom.mana();
        } else if (!(trade instanceof velrondevs.botania.common.crafting.ElvenTradeRecipe)) {
            // Stateful trades such as a personalized Lexica Botania must preserve custom data at the actual portal.
            return null;
        }
        if (trade.isReturnRecipe()) return null;
        return mirror(holder.id(),pool,trade.getIngredients(),trade.getOutputs(),mana,false);
    }

    static MachineRecipe mirror(ResourceLocation origin, ResourceLocation pool, List<Ingredient> inputs,
                                List<ItemStack> outputs, int mana, boolean plate) {
        if (pool == null || mana < 0 || inputs.isEmpty() || outputs.isEmpty()
                || inputs.stream().anyMatch(Ingredient::isEmpty) || outputs.stream().anyMatch(ItemStack::isEmpty)) return null;
        int ticks = plate ? SparkFlow.time(mana) : TRADE_TICKS;
        var id = ResourceLocation.fromNamespaceAndPath(EOTPCore.MOD_ID,
                PREFIX + pool.getPath() + "/" + origin.getNamespace() + "/" + origin.getPath());
        var recipe = MachineRecipeBuilder.recipe(id).recipePool(pool).duration(ticks)
                .parallelized(true).cancelIfPerTickFails(false);
        // Preserve repeated ingredients (e.g. two manasteel ingots) and every output stack.
        inputs.forEach(input -> recipe.inputItem(input,1));
        if (plate && mana > 0) {
            recipe.requirement(new SparkFlow(mana / ticks,ticks));
            if (mana % ticks != 0) recipe.requirement(ManaRequirement.input(mana % ticks));
        } else if (mana > 0) {
            // The two real Natura pylons pay for opening. Only the per-trade cost goes here.
            recipe.requirement(ManaRequirement.input(mana));
        }
        outputs.forEach(output -> recipe.outputItem(output.copy()));
        return MachineRecipeConverter.toRecipe(recipe.build(),Map.of(),Map.of()).withId(id);
    }
}
