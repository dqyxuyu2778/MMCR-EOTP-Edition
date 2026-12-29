package dev.eotp.edition.integration.excavator.client;

import blusunrize.immersiveengineering.api.excavator.MineralMix;
import cn.howxu.mmcr.api.recipe.requirement.MachineRequirement;
import cn.howxu.mmcr.compat.jei.MachineRecipeDisplay;
import cn.howxu.mmcr.compat.jei.RecipeDetails;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

public final class ExcavatorDetails implements RecipeDetails {
    @Override public boolean handles(MachineRequirement requirement) { return false; }
    @Override public int order() { return 60; }

    @Override public void append(MachineRecipeDisplay display, List<Row> rows) {
        if (dev.mmcrextra.Integrations.has("immersiveengineering")
                && dev.eotp.edition.integration.mining.client.MiningJei.ore(display.recipeId())) {
            rows.add(new Row(Component.translatable("jei.eotp_core.vein_excavator.column"), null,
                    List.of(Component.translatable("jei.eotp_core.vein_excavator.products"))));
        }
    }

    public static List<ItemStack> alternatives(Stream<MineralMix> mixes) {
        var stacks = new ArrayList<ItemStack>();
        mixes.flatMap(mix -> Stream.concat(mix.outputs.stream(), mix.spoils.stream()))
                .filter(entry -> entry.chance() > 0).map(entry -> entry.stack().get())
                .filter(stack -> !stack.isEmpty()).forEach(stack -> {
                    if (stacks.stream().noneMatch(item -> ItemStack.matches(item, stack))) stacks.add(stack.copy());
                });
        return List.copyOf(stacks);
    }
}
