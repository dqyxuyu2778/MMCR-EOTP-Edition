package dev.eotp.edition.client;

import cn.howxu.mmcr.client.ui.UiTemplates;
import cn.howxu.mmcr.client.ui.UiView;
import cn.howxu.mmcr.compat.jei.MachineRecipeDisplay;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import java.util.function.Function;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/**
 * Validates a complete set of semantic anchors before JEI creates any slots. Pixel-art groups
 * move as units. A bad override never mixes a configured slot with the stock frame or tooltip.
 * Only cache geometry and colors, never a display, UI tree, or reference back to a resource view.
 */
public final class JeiTemplate<T> {
    public record Rect(int x, int y, int w, int h) {
        public boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
        public Rect child(int dx, int dy, int width, int height) {
            return new Rect(x + dx, y + dy, width, height);
        }
        private Rect expand(int rim) {
            return rim == 0 ? this : new Rect(x - rim, y - rim, w + 2 * rim, h + 2 * rim);
        }
        private boolean overlaps(Rect other) {
            return x < other.x + other.w && x + w > other.x && y < other.y + other.h && y + h > other.y;
        }
    }

    private record Move(Rect from, Rect to) {}

    /** A background already contains its rims. When moved, restore the vacated pixels using
     * the blank column of the same artwork, then blit all moved rims from the pristine texture. */
    public static final class Plate {
        private final ResourceLocation texture;
        private final int width, height, blank;
        private final List<Move> moves;

        private Plate(ResourceLocation texture, int width, int height, int blank, List<Move> moves) {
            this.texture = texture;
            this.width = width;
            this.height = height;
            this.blank = blank;
            this.moves = List.copyOf(moves);
        }

        public void draw(GuiGraphics g) {
            g.blit(texture, 0, 0, 0F, 0F, width, height, width, height);
            if (moves.isEmpty()) return;
            for (var move : moves) {
                var r = move.from;
                g.blit(texture, r.x, r.y, r.w, r.h, (float) blank, (float) r.y, 1, r.h, width, height);
            }
            for (var move : moves) {
                var r = move.to;
                g.blit(texture, r.x, r.y, (float) move.from.x, (float) move.from.y, r.w, r.h, width, height);
            }
        }
    }

    public static final class Frame {
        private final int width, height;
        private final UiView view;
        private final List<Rect> reserved = new ArrayList<>();
        private final List<Move> moves = new ArrayList<>();
        private int count;

        private Frame(int width, int height, UiView view) {
            this.width = width;
            this.height = height;
            this.view = view;
            if (!view.empty() && (view.width() != width || view.height() != height)) {
                throw new IllegalArgumentException("expected a " + width + "x" + height + " page");
            }
        }

        public UiView theme() { return view; }

        public Rect part(String id, String type, int x, int y, int w, int h) {
            return place(id, type, new Rect(x, y, w, h), 0, false);
        }

        public Rect part(String id, String type, int x, int y, int w, int h, int rim) {
            return place(id, type, new Rect(x, y, w, h), rim, false);
        }

        /** The logical rectangle excludes the fixed border already painted in the PNG. */
        public Rect baked(String id, String type, int x, int y, int w, int h, int rim) {
            return place(id, type, new Rect(x, y, w, h), rim, true);
        }

        private Rect place(String id, String type, Rect base, int rim, boolean baked) {
            Rect box = base;
            if (!view.empty()) {
                var widget = view.widget(id);
                if (widget == null || !type.equals(widget.type()) || widget.width() != base.w
                        || widget.height() != base.h || !widget.bind().isEmpty()) {
                    throw new IllegalArgumentException(id + " requires a " + base.w + "x" + base.h
                            + " " + type + " with its built-in binding");
                }
                box = new Rect(widget.x(), widget.y(), base.w, base.h);
            }
            count++;
            var bounds = box.expand(rim);
            reserve(id, bounds);
            if (baked && !base.equals(box)) moves.add(new Move(base.expand(rim), bounds));
            return box;
        }

        public void reserve(String id, Rect box) {
            if (box.x < 0 || box.y < 0 || box.x > width - box.w || box.y > height - box.h) {
                throw new IllegalArgumentException(id + " extends outside the page");
            }
            for (var other : reserved) {
                if (box.overlaps(other)) throw new IllegalArgumentException(id + " overlaps " + other);
            }
            reserved.add(box);
        }

        public Plate plate(ResourceLocation texture, int blankColumn) {
            return new Plate(texture, width, height, blankColumn, moves);
        }
    }

    private final String renderer;
    private final int width, height;
    private final Function<Frame, T> compiler;
    private final T fallback;
    // UiView has identity equality. Old generations can be reclaimed on resource/JEI reload.
    private final WeakHashMap<UiView, T> layouts = new WeakHashMap<>();

    public JeiTemplate(String renderer, int width, int height, Function<Frame, T> compiler) {
        this.renderer = renderer;
        this.width = width;
        this.height = height;
        this.compiler = compiler;
        this.fallback = compile(UiView.EMPTY);
    }

    public T forRecipe(MachineRecipeDisplay display) {
        return resolve(UiTemplates.jei(display.recipePoolId(), display.recipeId(), renderer));
    }

    public synchronized T resolve(UiView view) {
        if (view == UiView.EMPTY) return fallback;
        var cached = layouts.get(view);
        if (cached != null) return cached;
        T value;
        try {
            value = compile(view);
        } catch (IllegalArgumentException badLayout) {
            UiTemplates.warn(view, badLayout.getMessage() + " | restored built-in " + renderer + " page");
            value = compile(view.themeOnly());
        }
        layouts.put(view, value);
        return value;
    }

    private T compile(UiView view) {
        var frame = new Frame(width, height, view);
        T value = compiler.apply(frame);
        if (!view.empty() && frame.count != view.widgets().size()) {
            throw new IllegalArgumentException("unexpected widget in " + renderer);
        }
        return value;
    }
}
