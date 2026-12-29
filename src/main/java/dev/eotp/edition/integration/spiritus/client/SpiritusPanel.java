package dev.eotp.edition.integration.spiritus.client;

import cn.howxu.mmcr.client.ui.UiView;
import dev.eotp.edition.client.FactoryPanelTemplate;
import dev.eotp.edition.client.FactoryPanelTemplate.Part;
import java.util.List;
import java.util.stream.IntStream;

import static dev.eotp.edition.integration.spiritus.client.SpiritusLayout.*;

/** Geometry for one screen. Book and selector are mutually exclusive, status and backpack stay visible. */
final class SpiritusPanel {
    private static final int SELECT = 1, BOOK_OPEN = 2;
    private static final Box CARDS = new Box(8, 20, 160, 56), TITLE = new Box(36, 6, 104, 10),
            INVENTORY_LABEL = new Box(8, 107, 36, 10);
    private static final FactoryPanelTemplate TEMPLATE = new FactoryPanelTemplate(
            WIDTH, HEIGHT, PLAYER_X, PLAYER_Y, List.of(
            part("title", "label", TITLE, -1), part("cards", "region", CARDS, SELECT),
            part("result", "image", RESULT, SELECT), part("product", "label", NAME, SELECT),
            part("progress", "progress", PROGRESS, SELECT), part("toggle", "button", SWITCH, SELECT),
            part("book", "region", BOOK, BOOK_OPEN), part("status", "label", STATUS, -1),
            part("inventory", "label", INVENTORY_LABEL, -1), part("check", "side_button", CHECK, -1),
            part("isolate", "side_button", ISOLATE, -1), part("atlas", "side_button", ATLAS, -1)));

    final UiView style;
    final Box title, result, product, progress, toggle, book, close, inventory, status, check, isolate, atlasButton;
    final Box sidebar;
    final int wireX, wireY;
    final int titleColor, textColor, activeColor, idleColor, warningColor, errorColor, unformed, finishing;
    final int unselected, productColor, bookColor, bookTitle, bookClose, selected, hover, border, cell;
    final List<Box> cards, combinations;

    SpiritusPanel(UiView view) {
        style = TEMPLATE.checked(view);
        titleColor = style.color("title", 0xfae4c7);
        textColor = style.color("text", 0xdac7ba);
        activeColor = style.color("active", 0x80f2bb);
        idleColor = style.color("idle", 0xbad7bb);
        warningColor = style.color("warning", 0xffb473);
        errorColor = style.color("error", 0xff9c8e);
        unformed = style.color("unformed", 0xef9a84);
        finishing = style.color("finishing", 0xffc38c);
        unselected = style.color("unselected", 0xa68c99);
        productColor = style.color("product", 0xfff2d5);
        bookColor = style.color("book", 0x24151f);
        bookTitle = style.color("book_title", 0xffe7cb);
        bookClose = style.color("book_close", 0xffbbae);
        selected = style.color("selected", 0x84f4fa);
        hover = style.color("hover", 0xffceb4);
        border = style.color("border", 0x52303e);
        cell = style.color("cell", 0x190f17);
        title = move("title", TITLE);
        result = move("result", RESULT);
        product = move("product", NAME);
        progress = move("progress", PROGRESS);
        toggle = move("toggle", SWITCH);
        book = move("book", BOOK);
        close = relative(CLOSE, BOOK, book);
        inventory = move("inventory", INVENTORY_LABEL);
        status = move("status", STATUS);
        check = move("check", CHECK);
        isolate = move("isolate", ISOLATE);
        atlasButton = move("atlas", ATLAS);
        int x = Math.min(check.x(), Math.min(isolate.x(), atlasButton.x()));
        int y = Math.min(check.y(), Math.min(isolate.y(), atlasButton.y()));
        sidebar = new Box(x, y, Math.max(check.x(), Math.max(isolate.x(), atlasButton.x())) + 16 - x,
                Math.max(check.y(), Math.max(isolate.y(), atlasButton.y())) + 16 - y);
        Box group = move("cards", CARDS);
        wireX = group.x() - CARDS.x();
        wireY = group.y() - CARDS.y();
        cards = IntStream.range(0, 5).mapToObj(i -> relative(card(i), CARDS, group)).toList();
        combinations = IntStream.range(0, ORDER.length).mapToObj(i -> relative(atlas(i), BOOK, book)).toList();
    }

    private static Part part(String id, String type, Box box, int layers) {
        return new Part(id, type, box.x(), box.y(), box.w(), box.h(), layers);
    }

    private Box move(String id, Box fallback) {
        var w = style.widget(id);
        return w == null ? fallback : new Box(w.x(), w.y(), w.width(), w.height());
    }

    private static Box relative(Box b, Box origin, Box moved) {
        return new Box(moved.x() + b.x() - origin.x(), moved.y() + b.y() - origin.y(), b.w(), b.h());
    }

    boolean sidebarHit(double x, double y) {
        return check.has(x,y) || isolate.has(x,y) || atlasButton.has(x,y);
    }
    int cardAt(double x, double y) {
        for (int i = 0; i < cards.size(); i++) if (cards.get(i).has(x,y)) return i;
        return -1;
    }
    int combinationAt(double x, double y) {
        for (int i = 0; i < combinations.size(); i++) if (combinations.get(i).has(x,y)) return ORDER[i];
        return 0;
    }
}
