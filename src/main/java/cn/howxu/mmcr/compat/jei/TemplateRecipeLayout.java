package cn.howxu.mmcr.compat.jei;

import cn.howxu.mmcr.client.ui.UiView;
import cn.howxu.mmcr.client.ui.UiView.Widget;
import net.minecraft.locale.Language;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Solved geometry shared by every display choosing this template. Never stores a recipe. */
record TemplateRecipeLayout(Map<String, Widget> ingredients, Map<String, Widget> labels,
                            List<Widget> captions, List<Widget> arrows, List<Decoration> decorations,
                            Widget transfer) {

    record Decoration(Widget box, int color, @Nullable ResourceLocation texture) {}

    static TemplateRecipeLayout compile(UiView view) {
        if (view.empty() || !"generic".equals(view.renderer())) throw new IllegalArgumentException("not a generic JEI view");
        var ingredients = new HashMap<String, Widget>();
        var labels = new HashMap<String, Widget>();
        var captions = new ArrayList<Widget>();
        var arrows = new ArrayList<Widget>();
        var decorations = new ArrayList<Decoration>();
        var occupied = new ArrayList<Widget>();
        Widget transfer = null;
        for (var widget : view.widgets()) {
            boolean bound = !widget.bind().isEmpty();
            boolean styled = !widget.style().isEmpty();
            if (!widget.type().equals("label") && !widget.text().isEmpty()) throw error(widget, "unexpected text");
            switch (widget.type()) {
                case "ingredient" -> {
                    if (!bound || widget.width() != 16 || widget.height() != 16)
                        throw error(widget, "expected a bound 16x16 ingredient");
                    if (styled) requireTexture(view, widget);
                    bind(ingredients, widget);
                }
                case "label" -> {
                    if (bound != widget.text().isEmpty() || widget.height() < 9)
                        throw error(widget, "expected either a binding or a translation key and at least 9px height");
                    requireColor(view, widget);
                    if (bound) bind(labels, widget);
                    else {
                        if (!Language.getInstance().has(widget.text())) throw error(widget, "missing translation " + widget.text());
                        captions.add(widget);
                    }
                }
                case "transfer" -> {
                    if (transfer != null || bound || styled || widget.width() != 13 || widget.height() != 13)
                        throw error(widget, "expected one native 13x13 transfer button");
                    transfer = widget;
                }
                case "flow" -> {
                    if (styled || (bound && !"duration".equals(widget.bind())) || widget.width() < 22 || widget.height() < 16)
                        throw error(widget, "native arrow needs 22x16 or larger");
                    arrows.add(widget);
                }
                case "progress", "panel", "image" -> {
                    if ("progress".equals(widget.type()) ? !"duration".equals(widget.bind()) : bound)
                        throw error(widget, "invalid decoration binding");
                    var texture = view.texture(widget.style(), null);
                    if ("image".equals(widget.type()) || ("panel".equals(widget.type()) && texture != null)) {
                        requireTexture(view, widget);
                        decorations.add(new Decoration(widget, 0, texture));
                    } else {
                        requireColor(view, widget);
                        int fallback = "panel".equals(widget.type()) ? 0xC6C6C6 : 0x538642;
                        String key = styled ? widget.style() : widget.type();
                        decorations.add(new Decoration(widget, 0xFF000000 | view.color(key, fallback), null));
                    }
                }
                default -> throw error(widget, "unsupported JEI widget " + widget.type());
            }
            // Only panels may sit under other widgets. A late panel must not paint over earlier content.
            if (widget.type().equals("panel")) {
                checkOverlap(occupied, widget);
            } else {
                Widget box = widget;
                if (widget.type().equals("ingredient")) {
                    // JEI places the 18x18 frame one pixel above and left of the 16x16 ingredient.
                    box = new Widget(widget.id(), widget.type(), widget.x() - 1, widget.y() - 1,
                            18, 18, "", "", 0, "");
                    if (box.x() < 0 || box.y() < 0 || box.x() + 18 > view.width() || box.y() + 18 > view.height())
                        throw error(widget, "slot frame outside page");
                }
                checkOverlap(occupied, box);
                occupied.add(box);
            }
        }
        if (transfer == null) {
            transfer = new Widget("default_transfer", "transfer", view.width() - 15, view.height() - 15,
                    13, 13, "", "", 0, "");
            checkOverlap(occupied, transfer);
        }
        // JEI 19.64 RecipeLayout.getSideButtonArea(1) places the optional bookmark
        // one 13px button plus a 2px gap above the transfer button.
        if (transfer.y() < 15) throw error(transfer, "no space for the JEI bookmark");
        checkOverlap(occupied, new Widget("jei_bookmark", "bookmark", transfer.x(), transfer.y() - 15,
                13, 13, "", "", 0, ""));
        if (!labels.containsKey("duration")) throw new IllegalArgumentException("missing duration label");
        return new TemplateRecipeLayout(Map.copyOf(ingredients), Map.copyOf(labels), List.copyOf(captions),
                List.copyOf(arrows), List.copyOf(decorations), transfer);
    }

    private static void checkOverlap(List<Widget> occupied, Widget box) {
        for (var other : occupied) if (box.overlaps(other)) throw error(box, "overlaps " + other.id());
    }

    private static void bind(Map<String, Widget> bindings, Widget widget) {
        if (bindings.putIfAbsent(widget.bind(), widget) != null) throw error(widget, "duplicate binding " + widget.bind());
    }

    private static void requireTexture(UiView view, Widget widget) {
        // UiResources has verified the actual file against this generation's ResourceManager.
        if (view.texture(widget.style(), null) == null) throw error(widget, "missing texture " + widget.style());
    }

    private static void requireColor(UiView view, Widget widget) {
        if (!widget.style().isEmpty() && view.color(widget.style(), -1) == -1)
            throw error(widget, "missing color " + widget.style());
    }

    private static IllegalArgumentException error(Widget widget, String detail) {
        return new IllegalArgumentException(widget.id() + ": " + detail);
    }
}
