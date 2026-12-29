package cn.howxu.mmcr.compat.jei;

import dev.eotp.edition.botanical.BotanicalJeiGroups;
import dev.eotp.edition.client.MmcrRecipePages;
import dev.eotp.edition.integration.mining.client.MiningJei;
import dev.mmcrextra.Integrations;
import cn.howxu.mmcr.api.recipe.MachineRecipe;
import cn.howxu.mmcr.api.recipe.RecipeRegistry;
import cn.howxu.mmcr.internal.sync.RuntimeContentSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.RegistryAccess;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Collects and orders JEI machine recipe displays.
 *
 * @author howxu <dev@howxu.cn>
 */
public final class MachineRecipeDisplays {

    private static final Comparator<MachineRecipeDisplay> ORDER = Comparator
            .comparingInt((MachineRecipeDisplay display) -> display.recipe().priority()).reversed()
            .thenComparing(MachineRecipeDisplay::recipeId);

    private MachineRecipeDisplays() {
    }

    public static MachineRecipeDisplay forRecipe(MachineRecipe recipe) {
        return MachineRecipeDisplay.from(recipe, registryAccess());
    }

    public static List<MachineRecipeDisplay> all() {
        RegistryAccess registryAccess = registryAccess();
        return RecipeRegistry.recipes().stream()
                .map(recipe -> MachineRecipeDisplay.from(recipe, registryAccess))
                .sorted(ORDER)
                .toList();
    }

    public static Map<ResourceLocation, List<MachineRecipeDisplay>> byPool() {
        return finishPools(all().stream().collect(Collectors.groupingBy(
                MachineRecipeDisplay::recipePoolId,
                LinkedHashMap::new,
                Collectors.toList())));
    }

    public static Map<ResourceLocation, List<MachineRecipeDisplay>> byPool(RuntimeContentSnapshot snapshot) {
        cn.howxu.mmcr.client.ui.UiTemplates.machinePools(snapshot.machineRecipePools());
        RegistryAccess registryAccess = registryAccess();
        return finishPools(snapshot.recipes().values().stream()
                .map(recipe -> MachineRecipeDisplay.from(recipe, registryAccess))
                .sorted(ORDER)
                .collect(Collectors.groupingBy(
                        MachineRecipeDisplay::recipePoolId,
                        LinkedHashMap::new,
                        Collectors.toList())));
    }

    /** Only the presentation map is routed. Slot transfer and bookmarks keep the physical recipe ID. */
    private static Map<ResourceLocation, List<MachineRecipeDisplay>> finishPools(
            Map<ResourceLocation, List<MachineRecipeDisplay>> raw) {
        var grouped = Integrations.revived() ? BotanicalJeiGroups.group(raw, false) : raw;
        var displays = MachineRecipeDisplay.VEIN_PAGES ? MiningJei.expand(grouped) : grouped;
        // The category height is shared. Check the final set once on initial registration and every snapshot.
        MmcrRecipePages.refreshPairLayouts(displays);
        return displays;
    }

    private static RegistryAccess registryAccess() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft == null || minecraft.level == null ? null : minecraft.level.registryAccess();
    }

}
