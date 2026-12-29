package cn.howxu.mmcr.compat.jei;

import cn.howxu.mmcr.client.ui.UiTemplates;
import cn.howxu.mmcr.client.ui.UiView;
import dev.mmcrextra.api.client.jei.RecipePage;
import dev.mmcrextra.api.client.jei.RecipePages;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/** One selection for slots, extras, background content and tooltips, within the existing JEI category. */
public final class TemplatePages {
    private static final Map<UiView, TemplateRecipePage> TEMPLATES = new IdentityHashMap<>();
    private static Map<ResourceLocation, UiView> uniform = Map.of();
    private static long revision;

    private TemplatePages() {}

    public static void reset() {
        TEMPLATES.clear();
        uniform = Map.of();
        revision++;
    }

    static UiView frame(ResourceLocation pool) { return pool == null ? null : uniform.get(pool); }

    /** Only a nonempty group whose every recipe can render the same frame may change category geometry. */
    public static void refresh(Map<ResourceLocation, List<MachineRecipeDisplay>> groups) {
        if (!UiTemplates.hasJeiBindings()) {
            reset();
            return;
        }
        Map<ResourceLocation, UiView> next = new HashMap<>();
        groups.forEach((category, displays) -> {
            UiView first = null;
            for (var display : displays) {
                var select = UiTemplates.select(category, display.recipePoolId(), display.recipeId());
                UiView view = select.view();
                if (!generic(select, RecipePages.page(category, display.recipeId()))) return;
                if (first != null && (view.width() != first.width() || view.height() != first.height())) return;
                if (!template(view).matches(category, display, view.width(), view.height())) return;
                first = view;
            }
            if (first != null) next.put(category, first);
        });
        uniform = Map.copyOf(next);
        revision++;
    }

    private static boolean generic(UiTemplates.Selection selected, RecipePage existing) {
        return !selected.nativePage() && (existing == null || selected.replacePage())
                && selected.view().renderer().equals("generic");
    }

    private static TemplateRecipePage template(UiView view) {
        return TEMPLATES.computeIfAbsent(view, TemplateRecipePage::new);
    }

    /** Pair layouts must not claim a compact frame when a single opted-out entry needs native slots. */
    public static boolean keepsPage(ResourceLocation category, MachineRecipeDisplay display) {
        var select = UiTemplates.select(category, display.recipePoolId(), display.recipeId());
        return !select.nativePage() && !generic(select, RecipePages.page(category, display.recipeId()));
    }

    /**
     * A short per-category working set. Weak identity avoids keeping replaced recipes alive.
     * Direct Java registrations use their own guard and keep their original callback contract.
     */
    static final class Cache {
        private final Entry[] entries = new Entry[8];
        private int next;

        RecipePage resolve(ResourceLocation category, MachineRecipeDisplay display, MachineRecipeCategory owner) {
            var declared = RecipePages.page(category, display.recipeId());
            if (!UiTemplates.hasJeiBindings()) return declared;
            for (Entry entry : entries) {
                if (entry != null && entry.revision == revision && entry.declared == declared
                        && entry.display.get() == display
                        && (entry.width == 0 || entry.width == owner.getWidth() && entry.height == owner.getHeight()))
                    return entry.selected;
            }
            var selected = UiTemplates.select(category, display.recipePoolId(), display.recipeId());
            RecipePage result = selected.nativePage() ? null : declared;
            int width = 0, height = 0;
            if (generic(selected, declared)) {
                width = owner.getWidth();
                height = owner.getHeight();
                var template = template(selected.view());
                result = template.matches(category, display, width, height) ? template : null;
                if (result == null) UiTemplates.warn(selected.view(),
                        "category=" + category + " pool=" + display.recipePoolId() + " recipe=" + display.recipeId()
                                + " cannot fill frame " + width + "x" + height + ", using MMCR");
            }
            if (width == 0 && result instanceof TemplateRecipePage template) {
                width = owner.getWidth();
                height = owner.getHeight();
                if (!template.matches(category, display, width, height)) result = null;
            }
            entries[next] = new Entry(revision, new WeakReference<>(display), declared, width, height, result);
            next = (next + 1) % entries.length;
            return result;
        }
    }

    private record Entry(long revision, WeakReference<MachineRecipeDisplay> display, RecipePage declared,
                         int width, int height, RecipePage selected) {}
}
