package cn.howxu.mmcr.client.gui;

import cn.howxu.mmcr.api.controller.ui.ControllerUiSnapshot;
import cn.howxu.mmcr.client.ui.UiTemplates;
import cn.howxu.mmcr.client.ui.UiView;
import cn.howxu.mmcr.client.ui.UiView.Widget;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Client geometry for native MMCR controllers. The lower inventory and the factory's thread list
 * remain owned by the original menu. JSON cannot define packets, slots or event handlers.
 */
final class ControllerCanvas {
    private final UiView theme;
    private final Widget title;
    private final Widget details;
    private final Widget actions;
    private final List<Widget> decorations;

    private ControllerCanvas(UiView view, boolean factory, int x, int y) {
        theme = view;
        title = view.empty() ? new Widget("title", "label", x, y, 160, 10, "", "", 0, "")
                : view.widget("title");
        details = view.empty() ? new Widget("details", "region", x, y + 10, 160,
                (factory ? 122 : 125) - y - 10, "", "", 0, "") : view.widget("details");
        actions = view.widget("actions");
        decorations = view.widgets().stream().filter(w -> w != title && w != details && w != actions).toList();
    }

    static ControllerCanvas forMenu(ResourceLocation machine, boolean factory, int x, int y) {
        return compile(UiTemplates.gui(machine, factory ? "factory" : "controller"), factory, x, y);
    }

    static ControllerCanvas compile(UiView view, boolean factory, int x, int y) {
        if (!view.empty()) {
            String reason = check(view, factory);
            if (reason != null) {
                UiTemplates.warn(view, reason + ", restored native controller geometry");
                view = view.themeOnly();
            }
        }
        return new ControllerCanvas(view, factory, x, y);
    }

    private static String check(UiView view, boolean factory) {
        int width = factory ? 280 : 176;
        if (view.width() != width || view.height() != (factory ? 214 : 213)) return "incompatible inventory frame";
        Widget title = view.widget("title"), details = view.widget("details");
        if (title == null || !"label".equals(title.type()) || !"machine.name".equals(title.bind())
                || title.width() < 80 || title.height() < 10) return "missing title: machine.name";
        if (details == null || !"region".equals(details.type()) || !"machine.details".equals(details.bind())
                || details.width() < 96 || details.height() < 30) return "missing scroll region: machine.details";
        var widgets = view.widgets();
        for (int i = 0; i < widgets.size(); i++) {
            var w = widgets.get(i);
            if (w.id().equals("actions")) {
                if (!"side_button".equals(w.type()) || w.x() < width || w.width() != 16
                        || w.height() != 52 || !w.bind().equals("machine.actions")) return "invalid native action column";
                continue;
            }
            if (w.x() < (factory ? 111 : 3) || w.x() + w.width() > width - 2 || w.y() < 2
                    || w.y() + w.height() > (factory ? 125 : 127)) return w.id() + " covers inventory, thread list or frame";
            if (w != title && w != details) {
                boolean valid = switch (w.type()) {
                    case "image" -> w.bind().isEmpty() && view.texture(w.style(), null) != null;
                    case "panel" -> w.bind().isEmpty() && view.color(w.style(), -1) != -1;
                    case "progress" -> w.bind().equals("lane.progress") &&
                            List.of("left", "right", "up", "down", "").contains(w.style());
                    case "label" -> w.bind().isEmpty() && !w.text().isEmpty() && w.height() >= 10;
                    default -> false;
                };
                if (!valid) return "unsupported controller binding " + w.id();
            }
            if (w.type().equals("panel")) continue;
            for (int j = 0; j < i; j++) {
                var earlier = widgets.get(j);
                if (!earlier.type().equals("panel") && earlier.overlaps(w))
                    return w.id() + " overlaps " + earlier.id();
            }
        }
        return null;
    }

    boolean decorated() { return !decorations.isEmpty(); }
    Widget title() { return title; }
    Widget details() { return details; }
    int actionX(int original) { return actions == null ? original : actions.x(); }
    int actionY(int original) { return actions == null ? original : actions.y(); }
    int color(String key, int original) { return 0xFF000000 | theme.color(key, original); }

    /** Only replace MMCR's base inks. Item rarity styles, inline text and tooltip components stay native. */
    int detailColor(int original) {
        if (theme == UiView.EMPTY) return original;
        return switch (original) {
            case ControllerTextLine.DEFAULT_COLOR -> color("details_text", original);
            case MachineControllerScreen.FORMED_STATUS_COLOR -> color("running_text", original);
            case MachineControllerScreen.IDLE_STATUS_COLOR -> color("idle_text", original);
            case MachineControllerScreen.UNFORMED_STATUS_COLOR -> color("unformed_text", original);
            case 0xFFFFFFFF -> color("progress_text", original);
            default -> original;
        };
    }
    ResourceLocation texture(String key, ResourceLocation original) { return theme.texture(key, original); }

    void paint(GuiGraphics g, Font font, int left, int top, ControllerUiSnapshot snapshot, String selected) {
        if (decorations.isEmpty()) return;
        for (var w : decorations) {
            int x = left + w.x(), y = top + w.y();
            switch (w.type()) {
                case "panel" -> g.fill(x, y, x + w.width(), y + w.height(), color(w.style(), 0));
                case "image" -> g.blit(texture(w.style(), null), x, y, 0, 0, w.width(), w.height(), w.width(), w.height());
                case "label" -> {
                    var text = Component.translatable(w.text());
                    drawTitle(g, font, text, x, y, w.width(), 1, color(w.style(), ControllerTextLine.DEFAULT_COLOR));
                }
                case "progress" -> {
                    var lane = ControllerUiTextLines.selectedLane(snapshot, selected).orElse(null);
                    int tick = lane == null ? 0 : lane.tick();
                    int duration = lane == null ? 0 : lane.totalTick();
                    g.fill(x, y, x + w.width(), y + w.height(), color("track", 0x454455));
                    int filled = fillLength(w, tick, duration);
                    int accent = color("progress", 0x99DAC1);
                    if (filled == 0) continue;
                    switch (w.style()) {
                        case "left" -> g.fill(x + w.width() - filled, y, x + w.width(), y + w.height(), accent);
                        case "up" -> g.fill(x, y + w.height() - filled, x + w.width(), y + w.height(), accent);
                        case "down" -> g.fill(x, y, x + w.width(), y + filled, accent);
                        default -> g.fill(x, y, x + filled, y + w.height(), accent);
                    }
                }
                default -> throw new AssertionError(w.id());
            }
        }
    }

    static int fillLength(Widget w, int tick, int duration) {
        int length = "up".equals(w.style()) || "down".equals(w.style()) ? w.height() : w.width();
        return duration <= 0 ? 0 : (int) ((long) Math.clamp(tick, 0, duration) * length / duration);
    }

    void title(GuiGraphics g, Font font, Component value, float scale, int fallback) {
        drawTitle(g, font, value, title.x(), title.y(), theme == UiView.EMPTY ? 0 : title.width(), scale,
                color(title.style().isEmpty() ? "title" : title.style(), fallback));
    }

    private static void drawTitle(GuiGraphics g, Font font, Component value, int x, int y,
                                  int width, float nominal, int color) {
        float scale = width == 0 ? nominal : Math.min(nominal, (float) width / Math.max(1, font.width(value)));
        g.pose().pushPose();
        g.pose().scale(scale, scale, 1F);
        g.drawString(font, value, (int) (x / scale), (int) (y / scale), color, false);
        g.pose().popPose();
    }
}
