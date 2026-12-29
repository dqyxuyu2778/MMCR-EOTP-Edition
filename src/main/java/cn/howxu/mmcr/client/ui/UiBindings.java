package cn.howxu.mmcr.client.ui;

import com.google.gson.JsonObject;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.resources.ResourceLocation;

/** ID-only client declarations. No references to KubeJS, widgets, players or client-only game classes. */
public final class UiBindings {
    public enum Scope { SERIES, MACHINE, POOL, RECIPE }
    public enum Mode { PROTECT, REPLACE, NATIVE }
    public static final UiBindings EMPTY = new Builder().build();

    public record Rule(ResourceLocation series, ResourceLocation uiTheme, ResourceLocation uiLayout,
                       ResourceLocation jeiTheme, ResourceLocation jeiLayout, Mode mode) {
        static final Rule EMPTY = new Rule(null, null, null, null, null, null);
        /** Overlay a more specific rule. A missing field inherits independently. */
        Rule with(Rule higher) {
            if (higher == null || higher == EMPTY) return this;
            if (this == EMPTY) return higher;
            return new Rule(higher.series != null ? higher.series : series,
                    higher.uiTheme != null ? higher.uiTheme : uiTheme,
                    higher.uiLayout != null ? higher.uiLayout : uiLayout,
                    higher.jeiTheme != null ? higher.jeiTheme : jeiTheme,
                    higher.jeiLayout != null ? higher.jeiLayout : jeiLayout,
                    higher.mode != null ? higher.mode : mode);
        }

        static Rule from(JsonObject json) {
            UiView.checkKeys(json, "series", "ui_theme", "ui_layout", "jei_theme", "jei_layout", "page");
            Mode mode = json.has("page") ? switch (UiView.string(json, "page", "")) {
                case "protect" -> Mode.PROTECT;
                case "replace" -> Mode.REPLACE;
                case "native" -> Mode.NATIVE;
                default -> throw UiView.error("page must be protect, replace or native");
            } : null;
            return new Rule(id(json, "series"), id(json, "ui_theme"), id(json, "ui_layout"),
                    id(json, "jei_theme"), id(json, "jei_layout"), mode);
        }

        private static ResourceLocation id(JsonObject json, String field) {
            return json.has(field) ? UiView.resource(UiView.string(json, field, "")) : null;
        }
    }

    /** Deliberately exposes only values, not executable code or generic packet creation. */
    public static final class Declaration {
        private final JsonObject fields = new JsonObject();
        private Declaration() {}
        private Declaration set(String key, String value) {
            if (fields.has(key)) throw UiView.error("duplicate setting " + key);
            if (!key.equals("page")) UiView.resource(value);
            fields.addProperty(key, value);
            return this;
        }
        public Declaration series(String id) { return set("series", id); }
        public Declaration uiTheme(String id) { return set("ui_theme", id); }
        public Declaration uiLayout(String id) { return set("ui_layout", id); }
        public Declaration jeiTheme(String id) { return set("jei_theme", id); }
        public Declaration jeiLayout(String id) { return set("jei_layout", id); }
        public Declaration replacePage() { return set("page", "replace"); }
        public Declaration nativePage() { return set("page", "native"); }
        public Declaration protectPage() { return set("page", "protect"); }
    }

    public static final class Builder {
        private final Map<Scope, Map<ResourceLocation, Declaration>> entries = new EnumMap<>(Scope.class);

        public Declaration add(Scope scope, String id) {
            var declaration = new Declaration();
            if (entries.computeIfAbsent(scope, ignore -> new HashMap<>()).putIfAbsent(
                    UiView.resource(id), declaration) != null) throw UiView.error("duplicate " + scope + " " + id);
            return declaration;
        }

        public UiBindings build() {
            Map<Scope, Map<ResourceLocation, Rule>> result = new EnumMap<>(Scope.class);
            entries.forEach((scope, declarations) -> {
                Map<ResourceLocation, Rule> layer = new HashMap<>();
                declarations.forEach((id, declaration) -> {
                    layer.put(id, validated(scope, id, declaration.fields));
                });
                result.put(scope, Map.copyOf(layer));
            });
            return new UiBindings(Map.copyOf(result));
        }
    }

    private static Rule validated(Scope scope, ResourceLocation id, JsonObject fields) {
        var rule = Rule.from(fields);
        if (scope == Scope.SERIES && rule.series != null) throw UiView.error("series cycle at " + id);
        if ((scope == Scope.POOL || scope == Scope.RECIPE) && (rule.uiTheme != null || rule.uiLayout != null))
            throw UiView.error("GUI requires machine or series, got " + scope + " " + id);
        return rule;
    }

    /** Resolve conflicts per selector. The resource manager has already chosen the pack for each individual path. */
    static final class ResourceBindings {
        private record Key(Scope scope, ResourceLocation id) {}
        private final Map<Key, ResourceLocation> sources = new HashMap<>();
        private final Map<Scope, Map<ResourceLocation, Rule>> layers = new EnumMap<>(Scope.class);

        void add(ResourceLocation source, JsonObject json, Consumer<String> warning) {
            UiView.checkKeys(json, "schema", "series", "machine", "pool", "recipe");
            for (var scope : Scope.values()) {
                String name = scope.name().toLowerCase(java.util.Locale.ROOT);
                if (!json.has(name)) continue;
                if (!json.get(name).isJsonObject()) {
                    warning.accept(source + "." + name + " must be an object");
                    continue;
                }
                var layer = layers.computeIfAbsent(scope, ignore -> new HashMap<>());
                for (var entry : json.getAsJsonObject(name).entrySet()) {
                    try {
                        var id = UiView.resource(entry.getKey());
                        var rule = validated(scope, id, entry.getValue().getAsJsonObject());
                        var first = sources.putIfAbsent(new Key(scope, id), source);
                        if (first == null) layer.put(id, rule);
                        else {
                            layer.remove(id);
                            warning.accept("duplicate " + scope + " " + id + " in " + first + " and " + source
                                    + ", disabled this selector");
                        }
                    } catch (IllegalArgumentException | IllegalStateException bad) {
                        warning.accept(source + "." + name + "." + entry.getKey() + " ignored: " + bad.getMessage());
                    }
                }
            }
        }

        UiBindings build() {
            var result = new EnumMap<Scope, Map<ResourceLocation, Rule>>(Scope.class);
            layers.forEach((scope, layer) -> result.put(scope, Map.copyOf(layer)));
            return new UiBindings(Map.copyOf(result));
        }
    }

    private final Map<Scope, Map<ResourceLocation, Rule>> entries;

    private UiBindings(Map<Scope, Map<ResourceLocation, Rule>> entries) { this.entries = entries; }

    boolean isEmpty() { return entries.isEmpty(); }

    Rule get(Scope scope, ResourceLocation id) {
        if (id == null) return Rule.EMPTY;
        return entries.getOrDefault(scope, Map.of()).getOrDefault(id, Rule.EMPTY);
    }

    UiBindings withScripts(UiBindings overrides) {
        if (overrides.entries.isEmpty()) return this;
        if (entries.isEmpty()) return overrides;
        Map<Scope, Map<ResourceLocation, Rule>> combined = new EnumMap<>(Scope.class);
        for (var scope : Scope.values()) {
            var layer = new HashMap<>(entries.getOrDefault(scope, Map.of()));
            overrides.entries.getOrDefault(scope, Map.of()).forEach((id, rule) -> {
                layer.merge(id, rule, Rule::with);
            });
            combined.put(scope, Map.copyOf(layer));
        }
        return new UiBindings(Map.copyOf(combined));
    }
}
