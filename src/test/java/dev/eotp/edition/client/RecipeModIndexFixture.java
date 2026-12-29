package dev.eotp.edition.client;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.neoforged.fml.ModList;

/** Complete only the empty FML list left by a test that didn't run the container phase. */
final class RecipeModIndexFixture implements AutoCloseable {
    private final Map<Field, Object> saved = new LinkedHashMap<>();
    private ModList owner;

    void prepare() throws ReflectiveOperationException {
        var mods = ModList.get();
        // A missing loader is supported. Do not replace it or touch an initialized mod list.
        if (mods == null || mods.getSortedMods() != null || !mods.getMods().isEmpty()) return;
        owner = mods;
        for (String name : List.of("mods", "sortedContainers", "indexedMods")) {
            var field = ModList.class.getDeclaredField(name);
            field.setAccessible(true);
            saved.put(field, field.get(mods));
        }
        var initialize = ModList.class.getDeclaredMethod("setLoadedMods", List.class);
        initialize.setAccessible(true);
        initialize.invoke(mods, List.of());
    }

    @Override public void close() throws ReflectiveOperationException {
        for (var entry : saved.entrySet()) entry.getKey().set(owner, entry.getValue());
        saved.clear();
        owner = null;
    }
}
