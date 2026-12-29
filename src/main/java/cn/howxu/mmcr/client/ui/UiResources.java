package cn.howxu.mmcr.client.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.stream.JsonReader;
import java.io.IOException;
import java.io.Reader;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/** One resource reload, top pack wins per path. No ResourceManager survives compilation. */
final class UiResources {
    static final UiResources EMPTY = new UiResources(Map.of(), Map.of(), Map.of(), UiBindings.EMPTY);
    private static final String ROOT = "mmcr_ui/";
    private static final ResourceLocation DEFAULT = UiView.resource("mmcr:default");
    private final Map<ResourceLocation, JsonObject> themes;
    private final Map<ResourceLocation, JsonObject> gui;
    private final Map<ResourceLocation, JsonObject> jei;
    final UiBindings bindings;

    private UiResources(Map<ResourceLocation, JsonObject> themes, Map<ResourceLocation, JsonObject> gui,
                        Map<ResourceLocation, JsonObject> jei, UiBindings bindings) {
        this.themes = Map.copyOf(themes);
        this.gui = Map.copyOf(gui);
        this.jei = Map.copyOf(jei);
        this.bindings = bindings;
    }

    static UiResources read(ResourceManager manager, Consumer<String> warning) {
        var raw = new TreeMap<ResourceLocation, JsonObject>();
        manager.listResources("mmcr_ui", p -> p.getPath().endsWith(".json")).forEach((id, file) -> {
            try (var reader = file.openAsReader()) {
                raw.put(id, readJson(reader));
            } catch (IOException | RuntimeException bad) {
                warning.accept(file.sourcePackId() + "/" + id + " ignored: " + bad.getMessage());
            }
        });
        return compile(raw, key -> manager.getResource(key).isPresent(), dev.mmcrextra.Integrations::has, warning);
    }

    // Gson's tree parser would silently keep the last duplicate member (including machine IDs).
    static JsonObject readJson(Reader reader) throws IOException {
        var in = new JsonReader(reader);
        var root = readElement(in, 0).getAsJsonObject();
        if (in.peek() != com.google.gson.stream.JsonToken.END_DOCUMENT) throw UiView.error("trailing JSON");
        return root;
    }

    private static JsonElement readElement(JsonReader in, int depth) throws IOException {
        if (depth > 24) throw UiView.error("JSON nesting exceeds 24 levels");
        return switch (in.peek()) {
            case BEGIN_OBJECT -> {
                var object = new JsonObject();
                in.beginObject();
                while (in.hasNext()) {
                    String name = in.nextName();
                    if (object.has(name)) throw UiView.error("duplicate key " + in.getPath());
                    object.add(name, readElement(in, depth + 1));
                }
                in.endObject();
                yield object;
            }
            case BEGIN_ARRAY -> {
                var list = new JsonArray();
                in.beginArray();
                while (in.hasNext()) {
                    if (list.size() >= 256) throw UiView.error("too many entries at " + in.getPath());
                    list.add(readElement(in, depth + 1));
                }
                in.endArray();
                yield list;
            }
            case STRING -> new JsonPrimitive(in.nextString());
            case BOOLEAN -> new JsonPrimitive(in.nextBoolean());
            case NUMBER -> new JsonPrimitive(in.nextInt());
            default -> throw UiView.error("unexpected token at " + in.getPath());
        };
    }

    private static boolean enabled(JsonObject json, String key, Predicate<String> loaded, boolean expected) {
        if (!json.has(key)) return true;
        for (var entry : json.remove(key).getAsJsonArray()) {
            if (!entry.isJsonPrimitive() || !entry.getAsJsonPrimitive().isString())
                throw UiView.error(key + " expects mod IDs");
            String id = UiView.key(entry.getAsString());
            if (loaded.test(id) != expected) return false;
        }
        return true;
    }

    static UiResources compile(Map<ResourceLocation, JsonObject> files, Predicate<ResourceLocation> textureExists,
                               Predicate<String> loaded, Consumer<String> warning) {
        var themes = new HashMap<ResourceLocation, JsonObject>();
        var gui = new HashMap<ResourceLocation, JsonObject>();
        var jei = new HashMap<ResourceLocation, JsonObject>();
        var widgets = new HashMap<ResourceLocation, JsonObject>();
        var bindings = new UiBindings.ResourceBindings();
        for (var entry : new TreeMap<>(files).entrySet()) {
            var source = entry.getKey();
            try {
                String path = source.getPath();
                if (!path.startsWith(ROOT) || !path.endsWith(".json")) throw UiView.error("invalid UI path");
                String name = path.substring(ROOT.length(), path.length() - 5);
                var object = entry.getValue();
                UiView.integer(object.get("schema"), "schema", 1, 1);
                if (name.startsWith("bindings/")) {
                    var routes = object.deepCopy();
                    if (!enabled(routes, "requires", loaded, true) || !enabled(routes, "unless", loaded, false)) continue;
                    bindings.add(source, routes, warning);
                } else if (name.startsWith("themes/")) {
                    themes.put(source.withPath(name.substring(7)), object);
                } else if (name.startsWith("widgets/")) {
                    widgets.put(source.withPath(name.substring(8)), object);
                } else if (name.startsWith("layouts/gui/") || name.startsWith("layouts/jei/")) {
                    String target = name.substring(8, 11);
                    if (!target.equals(UiView.string(object, "target", target))) throw UiView.error("target disagrees with directory");
                    (target.equals("gui") ? gui : jei).put(source.withPath(name.substring(12)), object);
                } else throw UiView.error("unknown resource folder");
            } catch (RuntimeException error) {
                warning.accept(source + " ignored: " + error.getMessage());
            }
        }
        var styles = flatten("themes", themes, widgets, warning);
        styles.entrySet().removeIf(entry -> {
            var theme = entry.getValue();
            if (theme.has("textures")) {
                for (var key : theme.getAsJsonObject("textures").entrySet()) {
                    if (!textureExists.test(UiView.resource(key.getValue().getAsString()))) {
                        warning.accept("themes/" + entry.getKey() + ".textures." + key.getKey()
                                + " missing " + key.getValue() + ", using native theme");
                        return true;
                    }
                }
            }
            return false;
        });
        return new UiResources(styles, flatten("gui", gui, widgets, warning), flatten("jei", jei, widgets, warning), bindings.build());
    }

    private static Map<ResourceLocation, JsonObject> flatten(String kind, Map<ResourceLocation, JsonObject> all,
                    Map<ResourceLocation, JsonObject> widgets, Consumer<String> warning) {
        var flat = new HashMap<ResourceLocation, JsonObject>();
        for (var key : all.keySet()) {
            try {
                expand(kind, key, all, widgets, flat, new HashSet<>());
            } catch (RuntimeException bad) {
                warning.accept(kind + "/" + key + " ignored: " + bad.getMessage());
            }
        }
        return flat;
    }

    private static JsonObject expand(String kind, ResourceLocation key, Map<ResourceLocation, JsonObject> all,
                Map<ResourceLocation, JsonObject> widgets, Map<ResourceLocation, JsonObject> cached,
                Set<ResourceLocation> path) {
        if (cached.containsKey(key)) return cached.get(key);
        if (!path.add(key) || path.size() > 32) throw UiView.error("inheritance loop or depth at " + key);
        var child = all.get(key);
        if (child == null) throw UiView.error("unknown parent " + key);
        var parent = UiView.resource(UiView.string(child, "parent", "mmcr:default"));
        var result = parent.equals(DEFAULT) ? new JsonObject()
                : expand(kind, parent, all, widgets, cached, path).deepCopy();
        for (var pair : child.entrySet()) {
            String field = pair.getKey();
            if (field.equals("parent")) continue;
            if (kind.equals("themes") && (field.equals("colors") || field.equals("textures"))) {
                JsonObject values = result.has(field) ? result.getAsJsonObject(field) : new JsonObject();
                pair.getValue().getAsJsonObject().entrySet().forEach(value -> values.add(value.getKey(), value.getValue()));
                result.add(field, values);
            } else if (!kind.equals("themes") && field.equals("widgets")) {
                result.add("widgets", mergeWidgets(result.getAsJsonArray("widgets"), pair.getValue().getAsJsonArray(), widgets));
            } else result.add(field, pair.getValue());
        }
        if (kind.equals("themes")) UiView.parse(key, new JsonObject(), result);
        else UiView.parse(key, result, new JsonObject());
        cached.put(key, result);
        return result;
    }

    private static JsonArray mergeWidgets(JsonArray base, JsonArray overrides, Map<ResourceLocation, JsonObject> parts) {
        var ordered = new LinkedHashMap<String, JsonObject>();
        if (base != null) for (var item : base) {
            var widget = item.getAsJsonObject();
            ordered.put(widget.get("id").getAsString(), widget);
        }
        var seen = new HashSet<String>();
        for (var item : overrides) {
            var patch = item.getAsJsonObject();
            String id = UiView.key(UiView.string(patch, "id", ""));
            if (!seen.add(id)) throw UiView.error("duplicate widget " + id);
            if (patch.has("remove")) {
                UiView.checkKeys(patch, "id", "remove");
                if (!new JsonPrimitive(true).equals(patch.get("remove")) || ordered.remove(id) == null)
                    throw UiView.error("cannot remove " + id);
                continue;
            }
            var widget = ordered.containsKey(id) ? ordered.get(id).deepCopy() : new JsonObject();
            if (patch.has("widget")) {
                var ref = UiView.resource(UiView.string(patch, "widget", ""));
                if (!parts.containsKey(ref)) throw UiView.error("missing widget " + ref);
                parts.get(ref).entrySet().forEach(e -> {
                    if (!e.getKey().equals("schema")) widget.add(e.getKey(), e.getValue());
                });
            }
            patch.entrySet().forEach(e -> { if (!e.getKey().equals("widget")) widget.add(e.getKey(), e.getValue()); });
            ordered.put(id, widget);
        }
        var items = new JsonArray();
        ordered.values().forEach(items::add);
        return items;
    }

    UiView view(boolean recipe, ResourceLocation layout, ResourceLocation theme, Consumer<String> warning) {
        var definition = lookup(recipe ? jei : gui, layout, recipe ? "jei" : "gui", warning);
        var style = lookup(themes, theme, "theme", warning);
        if (definition == null && style == null) return UiView.EMPTY;
        return UiView.parse(definition == null ? theme : layout, definition == null ? new JsonObject() : definition,
                style == null ? new JsonObject() : style);
    }

    private static JsonObject lookup(Map<ResourceLocation, JsonObject> map, ResourceLocation id, String kind,
                                     Consumer<String> warning) {
        if (id == null || id.equals(DEFAULT)) return null;
        var value = map.get(id);
        if (value == null) warning.accept("unknown " + kind + " " + id + ", using native default");
        return value;
    }
}
