package cn.howxu.mmcr.client.ui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;

/**
 * Immutable, solved GUI-pixel geometry. No menu, world, callback, or recipe is kept here.
 * Renderers validate the meaning of bindings and their own topology before touching a builder.
 */
public final class UiView {
    public static final UiView EMPTY = parse(ResourceLocation.fromNamespaceAndPath("mmcr", "default"),
            new JsonObject(), new JsonObject());
    private static final Set<String> TYPES = Set.of("panel", "button", "label", "progress", "slot", "tank",
            "image", "region", "flow", "ingredient", "transfer", "side_button");
    private static final Set<String> INTERACTIVE = Set.of("ingredient", "transfer", "button", "side_button");

    public record Widget(String id, String type, int x, int y, int width, int height, String bind,
                         String style, int z, String text) {
        public boolean overlaps(Widget other) {
            return x < other.x + other.width && other.x < x + width
                    && y < other.y + other.height && other.y < y + height;
        }
        public boolean contains(double px, double py) {
            return px >= x && px < x + width && py >= y && py < y + height;
        }
    }

    private final UiView themeOnly;
    private final ResourceLocation id;
    private final String renderer;
    private final int width, height;
    private final List<Widget> widgets;
    private final Map<String, Widget> byId;
    private final Map<String, Integer> colors;
    private final Map<String, ResourceLocation> textures;

    private UiView(ResourceLocation id, String renderer, int width, int height, List<Widget> widgets,
                   Map<String, Widget> byId, Map<String, Integer> colors, Map<String, ResourceLocation> textures) {
        this.id = id;
        this.renderer = renderer;
        this.width = width;
        this.height = height;
        this.widgets = List.copyOf(widgets);
        this.byId = Map.copyOf(byId);
        this.colors = colors;
        this.textures = textures;
        this.themeOnly = width == 0 ? this : new UiView(id, "", 0, 0, List.of(), Map.of(), colors, textures);
    }

    public ResourceLocation id() { return id; }
    public String renderer() { return renderer; }
    public int width() { return width; }
    public int height() { return height; }
    public boolean empty() { return width == 0; }
    public List<Widget> widgets() { return widgets; }
    public Widget widget(String name) { return byId.get(name); }
    public int color(String key, int fallback) { return colors.getOrDefault(key, fallback); }
    public ResourceLocation texture(String key, ResourceLocation fallback) { return textures.getOrDefault(key, fallback); }

    /** A safe native geometry fallback may still use an independently selected theme. */
    public UiView themeOnly() {
        return themeOnly;
    }

    /** Compile a flattened definition. Coordinates are relative to the top-left after resolving anchors. */
    public static UiView parse(ResourceLocation id, JsonObject layout, JsonObject theme) {
        checkKeys(theme, "schema", "colors", "textures");
        var colors = values(theme, "colors", value -> {
            if (!value.matches("#[0-9a-fA-F]{6}")) throw error("expected #RRGGBB, got " + value);
            return Integer.parseInt(value.substring(1), 16);
        });
        var textures = values(theme, "textures", value -> {
            var key = resource(value);
            if (!key.getPath().startsWith("textures/") || !key.getPath().endsWith(".png"))
                throw error("expected textures/...png, got " + key);
            return key;
        });
        if (layout.size() == 0) return new UiView(id, "", 0, 0, List.of(), Map.of(), colors, textures);
        checkKeys(layout, "schema", "renderer", "size", "widgets", "target");
        if (layout.has("target") && !Set.of("gui", "jei").contains(string(layout, "target", "")))
            throw error("invalid layout target");
        var size = layout.getAsJsonArray("size");
        if (size == null || size.size() != 2) throw error("size must be [width,height]");
        int width = integer(size.get(0), "width", 16, 2048);
        int height = integer(size.get(1), "height", 16, 2048);
        String renderer = key(string(layout, "renderer", "generic"));
        var elements = layout.getAsJsonArray("widgets");
        if (elements == null || elements.size() > 256) throw error("widgets must be an array of at most 256 entries");
        var widgets = new ArrayList<Widget>(elements.size());
        var byId = new HashMap<String, Widget>();
        for (var element : elements) {
            var raw = element.getAsJsonObject();
            checkKeys(raw, "id", "type", "x", "y", "width", "height", "bind", "style", "z", "text", "anchor");
            String name = key(string(raw, "id", ""));
            String type = string(raw, "type", "");
            if (!TYPES.contains(type)) throw error(name + ".type unknown " + type);
            int w = integer(raw.get("width"), name + ".width", 1, 2048);
            int h = integer(raw.get("height"), name + ".height", 1, 2048);
            int x = integer(raw.get("x"), name + ".x", -2048, 2048);
            int y = integer(raw.get("y"), name + ".y", -2048, 2048);
            int z = raw.has("z") ? integer(raw.get("z"), name + ".z", -128, 127) : 0;
            switch (string(raw, "anchor", "top_left")) {
                case "top_left" -> {}
                case "top_right" -> x += width - w;
                case "bottom_left" -> y += height - h;
                case "bottom_right" -> { x += width - w; y += height - h; }
                case "center" -> { x += (width - w) / 2; y += (height - h) / 2; }
                default -> throw error(name + ".anchor unknown");
            }
            boolean side = "side_button".equals(type);
            if (y < 0 || y + h > height || x < (side ? -32 : 0) || x + w > width + (side ? 32 : 0))
                throw error(name + " outside " + width + "x" + height);
            var widget = new Widget(name, type, x, y, w, h, string(raw, "bind", ""),
                    string(raw, "style", ""), z, string(raw, "text", ""));
            if (byId.putIfAbsent(name, widget) != null) throw error("duplicate widget " + name);
            if (INTERACTIVE.contains(type)) {
                for (var other : widgets) {
                    if (INTERACTIVE.contains(other.type()) && widget.overlaps(other))
                        throw error(name + " overlaps " + other.id());
                }
            }
            widgets.add(widget);
        }
        widgets.sort(Comparator.comparingInt(Widget::z));
        return new UiView(id, renderer, width, height, widgets, byId, colors, textures);
    }

    private static <T> Map<String, T> values(JsonObject source, String name, Function<String, T> convert) {
        if (!source.has(name)) return Map.of();
        var object = source.getAsJsonObject(name);
        var result = new HashMap<String, T>();
        for (var nameKey : object.keySet()) result.put(key(nameKey), convert.apply(string(object, nameKey, "")));
        return Map.copyOf(result);
    }

    static ResourceLocation resource(String value) {
        if (value == null || !value.contains(":") || value.startsWith(":") || value.contains("..")
                || value.endsWith(":") || value.contains(":/") || value.length() > 256)
            throw error("invalid namespaced resource " + value);
        ResourceLocation id = ResourceLocation.tryParse(value);
        if (id == null) throw error("invalid resource " + value);
        return id;
    }

    static String string(JsonObject source, String name, String fallback) {
        var element = source.get(name);
        if (element == null) return fallback;
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()
                || element.getAsString().length() > 256) throw error(name + " must be a string up to 256 characters");
        return element.getAsString();
    }

    static int integer(JsonElement element, String name, int min, int max) {
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber())
            throw error(name + " must be an integer");
        int value;
        try { value = element.getAsBigDecimal().intValueExact(); }
        catch (ArithmeticException failure) { throw error(name + " must be an integer"); }
        if (value < min || value > max) throw error(name + " out of bounds " + value);
        return value;
    }

    static String key(String key) {
        if (!key.matches("[a-zA-Z0-9_.-]{1,96}")) throw error("invalid key " + key);
        return key;
    }

    static void checkKeys(JsonObject object, String... names) {
        var allowed = Set.of(names);
        for (String key : object.keySet()) if (!allowed.contains(key)) throw error("unknown field " + key);
        if (object.has("schema")) integer(object.get("schema"), "schema", 1, 1);
    }

    static IllegalArgumentException error(String message) { return new IllegalArgumentException(message); }
}
