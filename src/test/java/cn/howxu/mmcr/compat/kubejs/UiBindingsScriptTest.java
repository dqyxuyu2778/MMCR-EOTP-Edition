package cn.howxu.mmcr.compat.kubejs;

import cn.howxu.mmcr.MMCR;
import cn.howxu.mmcr.client.ui.UiBindings;
import cn.howxu.mmcr.client.ui.UiTemplates;
import cn.howxu.mmcr.internal.client.RecipeInformationRegistry;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

class UiBindingsScriptTest {
    private final Object manager = new Object();
    private final ResourceLocation pool = MMCR.id("sample");

    @AfterEach void clear() {
        UiTemplates.endJei();
        UiTemplates.replaceScriptBindings(UiBindings.EMPTY);
        RecipeInformationRegistry.replaceKubeJS(List.of());
    }

    private void publish(boolean jei, int errors, Consumer<RecipeInformationEventJS> setup) {
        Plugin.beginClientReload(manager, 0);
        Plugin.completeClientReloadForTesting(manager, jei, setup, () -> errors);
    }

    @Test void oldScriptFailuresOrInvalidScopeLeaveTheLastGoodGenerationActive() {
        publish(true, 0, e -> {
            e.uiPool(pool.toString()).nativePage();
            e.addRecipePoolInfo(pool.toString(), "mmcr.test.old");
        });
        assertTrue(UiTemplates.select(pool, pool, null).nativePage());
        publish(true, 1, e -> e.uiPool(pool.toString()).replacePage());
        assertTrue(UiTemplates.select(pool, pool, null).nativePage());
        publish(true, 0, e -> e.uiRecipe("pack:recipe").uiLayout("pack:wrong"));
        assertTrue(UiTemplates.select(pool, pool, null).nativePage());
        assertEquals(1, RecipeInformationRegistry.componentsFor(pool, MMCR.id("recipe")).size());
        publish(true, 0, e -> {});
        assertFalse(UiTemplates.select(pool, pool, null).nativePage());
        assertTrue(RecipeInformationRegistry.componentsFor(pool, MMCR.id("recipe")).isEmpty());
    }

    @Test void clientEventAlsoBindsMachinesWithoutJei() {
        publish(false, 0, e -> {
            e.uiSeries("sample:series").nativePage();
            e.uiMachine("mmcr:controller").series("sample:series");
            e.uiRecipe("mmcr:exact").replacePage();
        });
        UiTemplates.beginJei();
        UiTemplates.machines(java.util.Map.of(pool, List.of(MMCR.id("controller"))));
        assertTrue(UiTemplates.select(pool, pool, null).nativePage());
        assertTrue(UiTemplates.select(pool, pool, MMCR.id("exact")).replacePage());
    }

    @Test void repeatedBindingsAndFieldsAreNotSilentlyOverwritten() {
        var event = new RecipeInformationEventJS(false);
        var entry = event.uiMachine("pack:machine").uiTheme("pack:theme");
        assertThrows(IllegalArgumentException.class, () -> entry.uiTheme("pack:another"));
        assertThrows(IllegalArgumentException.class, () -> event.uiMachine("pack:machine"));
        assertThrows(IllegalArgumentException.class, () -> event.uiSeries("Bad ID"));
        assertThrows(IllegalArgumentException.class, () -> event.uiPool("pack:pool").nativePage().replacePage());
    }
}
