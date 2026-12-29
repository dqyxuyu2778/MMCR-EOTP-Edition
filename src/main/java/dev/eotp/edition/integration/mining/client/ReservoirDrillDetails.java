package dev.eotp.edition.integration.mining.client;

import cn.howxu.mmcr.api.recipe.requirement.MachineRequirement;
import cn.howxu.mmcr.compat.jei.MachineRecipeDisplay;
import cn.howxu.mmcr.compat.jei.RecipeDetails;
import java.util.List;
import net.minecraft.network.chat.Component;

public final class ReservoirDrillDetails implements RecipeDetails {
    @Override public boolean handles(MachineRequirement requirement) { return false; }
    @Override public int order() { return 61; }

    @Override public void append(MachineRecipeDisplay display, List<Row> rows) {
        if (dev.mmcrextra.Integrations.has("immersivepetroleum")
                && dev.eotp.edition.integration.mining.client.MiningJei.well(display.recipeId())) {
            rows.add(new Row(Component.translatable("jei.eotp_core.reservoir_drill.column"), null,
                    List.of(Component.translatable("jei.eotp_core.reservoir_drill.rates"))));
        }
    }

}
