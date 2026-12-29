package cn.howxu.mmcr.compat.kubejs;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EditionPluginOwnershipTest {
    @Test
    void onlyTheFirstScanOfTheDualModFileMayDispatch() {
        var first = new Plugin(List.of());
        var second = new Plugin(List.of(first));
        // Null arguments deliberately fail on the first access: an inert duplicate
        // must never touch the registries or script manager (including on reload).
        assertThrows(NullPointerException.class, () -> first.beforeScriptsLoaded(null));
        for (int cycle = 0; cycle < 2; cycle++) {
            assertDoesNotThrow(() -> {
                second.registerBindings(null);
                second.registerEvents(null);
                second.registerRecipeFactories(null);
                second.registerRecipeComponents(null);
                second.registerRecipeSchemas(null);
                second.beforeScriptsLoaded(null);
                second.afterScriptsLoaded(null);
            });
        }
        var freshPluginList = new Plugin(List.of());
        assertThrows(NullPointerException.class, () -> freshPluginList.afterScriptsLoaded(null));
    }
}
