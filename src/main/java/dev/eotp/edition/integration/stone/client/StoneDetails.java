package dev.eotp.edition.integration.stone.client;

import cn.howxu.mmcr.api.recipe.requirement.MachineRequirement;
import cn.howxu.mmcr.compat.jei.MachineRecipeDisplay;
import cn.howxu.mmcr.compat.jei.RecipeDetails;
import cn.howxu.mmcr.publicapi.client.jei.RecipeLayoutSize;
import cn.howxu.mmcr.publicapi.client.jei.RegisterJeiRecipeLayoutsEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import java.util.List;
import static dev.eotp.edition.integration.stone.client.StoneLayout.*;

/** Adds three lines to MEDIUM's reserved four. Native JEI owns all fluid and output slots. */
@EventBusSubscriber(modid="mmcr_extra", value=Dist.CLIENT)
public final class StoneDetails implements RecipeDetails {
    @SubscribeEvent public static void layouts(RegisterJeiRecipeLayoutsEvent event) {
        event.setCategoryForRecipePool(PLAIN, RecipeLayoutSize.MEDIUM);
        event.setCategoryForRecipePool(OTHER, RecipeLayoutSize.MEDIUM);
    }

    @Override public int order() { return 46; }
    @Override public boolean handles(MachineRequirement requirement) { return false; }

    @Override public void append(MachineRecipeDisplay display, List<Row> rows) {
        if (display.recipePoolId() == null || display.recipeId() == null) return;
        String pool = display.recipePoolId().toString();
        if (!pool.equals(PLAIN) && !pool.equals(OTHER)) return;
        var recipes = lanes(pool.equals(OTHER));
        for (int i = 0; i < recipes.size(); i++) {
            var lane = recipes.get(i);
            if (!display.recipeId().toString().equals(lane.recipe(pool))) continue;
            Component result = BuiltInRegistries.ITEM.get(ResourceLocation.parse(lane.item())).getDescription();
            var lines = List.<Component>of(
                Component.translatable("gui.eotp_core.stone.thread", i+1, result),
                Component.translatable(lane.water() ? "jei.eotp_core.stone.both" : "jei.eotp_core.stone.lava"),
                Component.translatable("jei.eotp_core.stone.output"));
            for (var line : lines) rows.add(new Row(line, null, lines));
            return;
        }
    }
}
