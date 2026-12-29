package dev.eotp.edition.integration.refiner.client;

import cn.howxu.mmcr.api.recipe.requirement.MachineRequirement;
import cn.howxu.mmcr.compat.jei.MachineRecipeDisplay;
import cn.howxu.mmcr.compat.jei.RecipeDetails;
import cn.howxu.mmcr.compat.jei.recipe.layout.FixedRecipeLayout;
import dev.eotp.core.integration.refiner.RefinerRequirement;
import dev.eotp.edition.integration.resonance.ResonantOutput;
import net.minecraft.network.chat.Component;

import java.util.List;

/** Conditions have no transfer slot. Native JEI pages place and clip every row. */
public final class RefinerDetails implements RecipeDetails {
    @Override public int order() { return 50; }

    @Override public boolean handles(MachineRequirement requirement) {
        return requirement instanceof RefinerRequirement r && r.kind() != RefinerRequirement.Kind.STEAM;
    }

    @Override public void append(MachineRecipeDisplay display, List<Row> rows) {
        if (ResonantOutput.RECIPE.equals(display.recipeId())) {
            List<Component> info = List.of(
                    Component.translatable("jei.eotp_core.resonance.multiplier"),
                    Component.translatable("jei.eotp_core.resonance.source_per_tick"),
                    Component.translatable("jei.eotp_core.resonance.window"));
            var fixed = FixedRecipeLayout.forPool(display.recipePoolId());
            int count = fixed == null ? info.size() : Math.min(info.size(), Math.max(1, fixed.textRows() - 1 - rows.size()));
            for (int i = 0; i < count; ++i) rows.add(new Row(info.get(i), null, info));
            return;
        }
        for (var requirement : display.recipe().runtimeRequirements()) {
            if (!(requirement instanceof RefinerRequirement r)) continue;
            Component label = switch (r.kind()) {
                case STEAM -> Component.translatable("jei.eotp_core.hymn.steam", RefinerRequirement.STEAM_COST);
                case GATE -> Component.translatable("jei.eotp_core.hymn.fuels");
                case COKE_GATE -> Component.translatable("jei.eotp_core.aether_coke_oven.fuel");
                case BLUE_BOUNCE -> Component.translatable("jei.eotp_core.aercloud.bounce");
            };
            rows.add(new Row(label, null, List.of(label)));
        }
    }
}
