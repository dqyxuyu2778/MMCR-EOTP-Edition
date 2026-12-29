package dev.eotp.edition.integration.refiner.client;

import cn.howxu.mmcr.api.recipe.MachineRecipe;
import cn.howxu.mmcr.api.recipe.modifier.RecipeModifier.IOType;
import cn.howxu.mmcr.api.recipe.requirement.FluidRequirement;
import cn.howxu.mmcr.api.recipe.requirement.ItemRequirement;
import cn.howxu.mmcr.api.recipe.requirement.MachineRequirement;
import cn.howxu.mmcr.compat.ars_nouveau.SourceRequirement;
import com.aetherteam.aether.data.resources.registries.AetherDataMaps;
import dev.eotp.edition.integration.hymn.HymnFlow;
import dev.eotp.edition.integration.hymn.HymnGate;
import dev.eotp.edition.integration.resonance.ResonantOutput;
import dev.mmcrextra.api.client.jei.RecipePages;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.fluids.FluidStack;

/** Only the display copy changes. MMCR still owns registry identity, payment and transfer. */
final class RefinerJeiProjections {
    private static final ResourceLocation TWILIGHT = ResourceLocation.parse("kubejs:hymn_drive/twilight");
    private static final ResourceLocation ICON = ResourceLocation.parse("kubejs:twilight_gate_display");

    private RefinerJeiProjections() {}

    static void register(RecipePages.Registration routes, ResourceLocation altar, ResourceLocation coke) {
        routes.projection(altar, RefinerJeiProjections::altarFuels);
        routes.projection(coke, RefinerJeiProjections::altarFuels);
        routes.projection(ResonantOutput.RECIPE, RefinerJeiProjections::resonance);
        routes.illustratedProjection(TWILIGHT, ICON, RefinerJeiProjections::gate);
        routes.illustratedProjection(HymnGate.AURORIAN_RECIPE, ICON, RefinerJeiProjections::gate);
        routes.illustratedProjection(HymnGate.MACHINE_VOID_RECIPE, ICON, RefinerJeiProjections::gate);
    }

    private static MachineRecipe resonance(MachineRecipe recipe) {
        // Show the input paid per working tick.
        var requirements = recipe.runtimeRequirements().stream()
                .map(req -> req instanceof SourceRequirement ? SourceRequirement.input(10) : req).toList();
        return view(recipe, requirements);
    }

    private static MachineRecipe gate(MachineRecipe recipe) {
        for (var req : recipe.runtimeRequirements()) {
            if (!(req instanceof HymnFlow flow)) continue;
            var input = new FluidRequirement(IOType.INPUT, flow.fluid(), flow.amount(), FluidStack.EMPTY);
            boolean spirit = HymnGate.MACHINE_VOID_RECIPE.equals(recipe.id());
            String name = spirit ? "dimension.kubejs.machine_void"
                    : HymnGate.AURORIAN_RECIPE.equals(recipe.id()) ? "dimension.theaurorian.the_aurorian"
                    : "jei.eotp_core.gate.twilight";
            var destination = Component.translatable(name)
                    .withStyle(spirit ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.DARK_PURPLE);
            var icon = new ItemStack(BuiltInRegistries.ITEM.get(ICON));
            icon.set(DataComponents.CUSTOM_NAME, Component.translatable("jei.eotp_core.gate.destination", destination)
                    .withStyle(style -> style.withItalic(false)));
            var output = new ItemRequirement(IOType.OUTPUT, Ingredient.EMPTY, 1, icon);
            return view(recipe, List.of(input, output));
        }
        return recipe;
    }

    private static MachineRecipe altarFuels(MachineRecipe recipe) {
        // Evaluate the current data map when building a display, including after a reload.
        var fuels = BuiltInRegistries.ITEM.holders().filter(holder -> {
            var fuel = holder.getData(AetherDataMaps.ALTAR_FUEL);
            return fuel != null && fuel.burnTime() > 0;
        }).map(ItemStack::new);
        var input = new ItemRequirement(IOType.INPUT, Ingredient.of(fuels), 1, ItemStack.EMPTY);
        return view(recipe, List.of(input));
    }

    private static MachineRecipe view(MachineRecipe recipe, List<MachineRequirement> requirements) {
        return new MachineRecipe(recipe.id(), recipe.recipePoolId(), recipe.tickTime(), requirements,
                recipe.machineOutputs(), recipe.modifiers(), recipe.priority(), recipe.maxThreads(),
                recipe.doesCancelRecipeOnPerTickFailure(), recipe.isParallelized(), recipe.allowPartialOutputs(),
                recipe.requiredHostIds());
    }
}
