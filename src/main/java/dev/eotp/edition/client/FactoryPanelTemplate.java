package dev.eotp.edition.client;

import cn.howxu.mmcr.client.ui.UiTemplates;
import cn.howxu.mmcr.client.ui.UiView;
import java.util.ArrayList;
import java.util.List;

/**
 * Geometry contract for the two EOTP factory screens. The menu keeps its player
 * slots. A template may move a whole control (including its hit box), never
 * split a sprite or turn a readout into a slot. Mutually exclusive layers may
 * share pixels, e.g. the Spiritus selector and its book.
 */
public record FactoryPanelTemplate(int width, int height, int inventoryX, int inventoryY, List<Part> parts) {
    public FactoryPanelTemplate {
        parts = List.copyOf(parts);
    }

    public record Part(String id, String type, int x, int y, int width, int height, int layers) {
        public Part(String id, String type, int x, int y, int width, int height) {
            this(id, type, x, y, width, height, -1);
        }

        private boolean overlaps(Part other) {
            return (layers & other.layers) != 0 && x < other.x + other.width && other.x < x + width
                    && y < other.y + other.height && other.y < y + height;
        }
    }

    /** Validate every possible state before mounting any controls. A broken skin cannot move half a panel. */
    public UiView checked(UiView view) {
        if (view.empty()) return view; // Theme without a layout uses the built-in geometry.
        String problem = problem(view);
        if (problem == null) return view;
        UiTemplates.warn(view, problem + "; using the built-in factory panel");
        return UiView.EMPTY;
    }

    private String problem(UiView view) {
        if (view.width() != width || view.height() != height) return "Expected panel " + width + "x" + height;
        if (view.widgets().size() != parts.size()) return "Unexpected set of factory controls";
        var placed = new ArrayList<Part>(parts.size() + 1);
        // Reserve the full inventory column from its top rim through the bottom of the panel.
        placed.add(new Part("player_inventory", "reserved", inventoryX - 1, inventoryY - 1, 162,
                height - inventoryY + 1));
        for (var rule : parts) {
            var w = view.widget(rule.id);
            if (w == null || !rule.type.equals(w.type())) return "Missing or invalid " + rule.type + " " + rule.id;
            if (!w.bind().isEmpty() && !rule.id.equals(w.bind()))
                return rule.id + " cannot be rebound to " + w.bind();
            if (!w.text().isEmpty() || !w.style().isEmpty())
                return rule.id + " uses the machine's own translations and theme keys";
            if (w.width() != rule.width || w.height() != rule.height)
                return rule.id + " requires " + rule.width + "x" + rule.height;
            if (w.y() < 0 || w.y() > height - w.height()) return rule.id + " exceeds the panel vertically";
            if (rule.type.equals("side_button")) {
                // Retain the original edge and fit within the smallest normal GUI viewport.
                if (rule.x < 0 ? w.x() < -18 || w.x() > -w.width() : w.x() < width || w.x() > width + 2)
                    return rule.id + " must stay in its outer sidebar";
            } else if (w.x() < 0 || w.x() > width - w.width()) return rule.id + " exceeds the panel horizontally";
            var next = new Part(rule.id, rule.type, w.x(), w.y(), w.width(), w.height(), rule.layers);
            for (var previous : placed)
                if (next.overlaps(previous)) return rule.id + " overlaps " + previous.id;
            placed.add(next);
        }
        return null;
    }
}
