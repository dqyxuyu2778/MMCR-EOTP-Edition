package cn.howxu.mmcr.client.ui;

import com.mojang.logging.LogUtils;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.slf4j.Logger;

/**
 * The active GUI generation is captured on open. JEI pins one generation for the lifetime
 * of its categories: late resource updates cannot detach a true slot from its hit box.
 */
public final class UiTemplates {
    private static final Logger LOG = LogUtils.getLogger();
    private static UiBindings scripts = UiBindings.EMPTY;
    private static final Selection UNBOUND = new Selection(UiView.EMPTY, UiBindings.Mode.PROTECT);
    private static volatile Generation current = new Generation(UiResources.EMPTY, scripts);
    private static volatile Generation recipes;
    private static final Set<String> WARNINGS = ConcurrentHashMap.newKeySet();

    private UiTemplates() {}

    public record Selection(UiView view, UiBindings.Mode mode) {
        public boolean nativePage() { return mode == UiBindings.Mode.NATIVE; }
        public boolean replacePage() { return mode == UiBindings.Mode.REPLACE; }
    }

    public static void reload(ResourceManager manager) {
        publish(UiResources.read(manager, message -> LOG.warn("[mmcr_ui] {}", message)));
    }

    static synchronized void publish(UiResources resources) {
        WARNINGS.clear();
        current = new Generation(resources, scripts);
        LOG.debug("[mmcr_ui] Reloaded client resources. Existing JEI slots keep their original generation.");
    }

    public static synchronized void replaceScriptBindings(UiBindings bindings) {
        scripts = bindings;
        current = new Generation(current.resources, bindings);
    }

    public static void beginJei() {
        recipes = new Generation(current);
    }

    public static void endJei() { recipes = null; }

    /** Use only unambiguous machines, never whichever one happened to be registered first. */
    public static void machines(Map<ResourceLocation, ? extends Collection<ResourceLocation>> byPool) {
        var pinned = recipes;
        if (pinned != null && !pinned.rules.isEmpty()) pinned.machines(byPool);
    }

    /** The sync payload is machine -> physical pools, even when JEI groups several pools under one tab. */
    public static void machinePools(Map<ResourceLocation, ? extends Collection<ResourceLocation>> byMachine) {
        var pinned = recipes;
        if (pinned == null || pinned.rules.isEmpty()) return;
        pinned.resetMachines();
        byMachine.forEach((machine, pools) -> {
            for (var pool : pools) pinned.recordMachine(pool, machine);
        });
    }

    public static UiView gui(ResourceLocation machine, String renderer) {
        var active = current;
        return machine == null || active.rules.isEmpty() ? UiView.EMPTY : forRenderer(active.gui(machine), renderer);
    }

    public static UiView jei(ResourceLocation pool, ResourceLocation recipe, String renderer) {
        return forRenderer(select(pool, pool, recipe).view(), renderer);
    }

    private static UiView forRenderer(UiView view, String renderer) {
        return view.empty() || view.renderer().equals(renderer) ? view : view.themeOnly();
    }

    public static Selection select(ResourceLocation category, ResourceLocation pool, ResourceLocation recipe) {
        var pinned = recipes;
        var active = pinned != null ? pinned : current;
        return active.rules.isEmpty() ? UNBOUND : active.resolve(category, pool, recipe);
    }

    /** A layout file alone never enables a template. Existing Java pages keep their old routing. */
    public static boolean hasJeiBindings() {
        var pinned = recipes;
        return !(pinned != null ? pinned : current).rules.isEmpty();
    }

    public static void warn(UiView view, String reason) { warn(view.id() + " " + reason); }

    private static void warn(String message) {
        if (WARNINGS.size() < 256 && WARNINGS.add(message)) LOG.warn("[mmcr_ui] {}", message);
    }

    private record Style(boolean jei, ResourceLocation layout, ResourceLocation theme) {}
    private record Path(ResourceLocation category, ResourceLocation physical, ResourceLocation specific) {}

    /** Client thread only. Keys are finite declarations, not world or display instances. */
    private static final class Generation {
        private final UiResources resources;
        private final UiBindings rules;
        private final Map<Style, UiView> views = new HashMap<>();
        private final Map<ResourceLocation, UiView> screens = new HashMap<>();
        private final Map<Path, Selection> pages = new HashMap<>();
        private final Map<ResourceLocation, Selection> defaultPages = new HashMap<>();
        private final Set<ResourceLocation> sharedPools = new HashSet<>();
        private final Map<ResourceLocation, ResourceLocation> machineByPool = new HashMap<>();

        Generation(UiResources resources, UiBindings overrides) {
            this.resources = resources;
            this.rules = resources.bindings.withScripts(overrides);
        }

        Generation(Generation other) {
            this.resources = other.resources;
            this.rules = other.rules;
        }

        void machines(Map<ResourceLocation, ? extends Collection<ResourceLocation>> byPool) {
            resetMachines();
            byPool.forEach((pool, machines) -> {
                for (var machine : machines) recordMachine(pool, machine);
            });
        }

        private void resetMachines() {
            machineByPool.clear();
            sharedPools.clear();
            pages.clear();
            defaultPages.clear();
        }

        private void recordMachine(ResourceLocation pool, ResourceLocation machine) {
            if (sharedPools.contains(pool)) return;
            var previous = machineByPool.putIfAbsent(pool, machine);
            if (previous != null && !previous.equals(machine)) {
                machineByPool.remove(pool);
                sharedPools.add(pool);
            }
        }

        UiView gui(ResourceLocation machine) {
            return screens.computeIfAbsent(machine, id -> {
                var rule = inherit(rules.get(UiBindings.Scope.MACHINE, id));
                return view(new Style(false, rule.uiLayout(), rule.uiTheme()), id.toString());
            });
        }

        private UiView view(Style style, String origin) {
            if (style.layout == null && style.theme == null) return UiView.EMPTY;
            return views.computeIfAbsent(style, s -> resources.view(s.jei, s.layout, s.theme,
                    message -> UiTemplates.warn(origin + " " + message)));
        }

        private UiBindings.Rule inherit(UiBindings.Rule rule) {
            if (rule.series() == null) return rule;
            var series = rules.get(UiBindings.Scope.SERIES, rule.series());
            if (series == UiBindings.Rule.EMPTY) UiTemplates.warn("unknown series " + rule.series() + ", using local fields");
            return series.with(rule);
        }

        Selection resolve(ResourceLocation category, ResourceLocation physical, ResourceLocation recipe) {
            var exact = rules.get(UiBindings.Scope.RECIPE, recipe);
            // Most pages repeatedly render the same category without an exact override.
            boolean common = exact == UiBindings.Rule.EMPTY && category != null && category.equals(physical);
            var key = common ? null : new Path(category, physical, exact == UiBindings.Rule.EMPTY ? null : recipe);
            var cached = common ? defaultPages.get(category) : pages.get(key);
            if (cached != null) return cached;
            ResourceLocation machine = machineByPool.get(physical);
            if (machine == null && !sharedPools.contains(physical)) machine = machineByPool.get(category);
            var rule = inherit(rules.get(UiBindings.Scope.MACHINE, machine));
            rule = rule.with(inherit(rules.get(UiBindings.Scope.POOL, category)));
            if (physical != null && !physical.equals(category))
                rule = rule.with(inherit(rules.get(UiBindings.Scope.POOL, physical)));
            rule = rule.with(inherit(exact));
            var theme = rule.jeiTheme() == null ? rule.uiTheme() : rule.jeiTheme();
            var style = new Style(true, rule.jeiLayout(), theme);
            var result = new Selection(view(style, "machine=" + machine + " category=" + category
                    + " pool=" + physical + " recipe=" + recipe),
                    rule.mode() == null ? UiBindings.Mode.PROTECT : rule.mode());
            if (common) defaultPages.put(category, result);
            else pages.put(key, result);
            return result;
        }
    }
}
