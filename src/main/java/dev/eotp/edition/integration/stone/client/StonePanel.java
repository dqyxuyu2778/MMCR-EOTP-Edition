package dev.eotp.edition.integration.stone.client;

import cn.howxu.mmcr.client.ui.UiView;
import dev.eotp.edition.client.FactoryPanelTemplate;
import dev.eotp.edition.client.FactoryPanelTemplate.Part;
import java.util.List;
import java.util.stream.IntStream;

import static dev.eotp.edition.integration.stone.client.StoneLayout.*;

/** Fixed-size atlas groups. Read once on opening the screen, shared by drawing, hover and click. */
final class StonePanel {
    private static final Box INDEX = new Box(10, 10, 91, 10), TITLE = new Box(116, 13, 105, 10),
            INVENTORY = new Box(116, 118, 155, 10), FLOW = new Box(177, 31, 92, 50),
            RESERVE_LABEL = new Box(10, 98, 90, 10);
    private static final int NORMAL = 1, OTHERWORLD = 2;
    private static final Part ROWS = new Part("rows", "region", 8, 24, 96, 58),
            EXTRA_ROWS = new Part("extra_rows", "region", 8, 84, 96, 118, NORMAL),
            RESERVES = new Part("reserves", "region", 10, 98, 92, 100, OTHERWORLD),
            FLOW_GROUP = new Part("flow", "flow", 116, 31, 153, 50);
    private static final FactoryPanelTemplate TEMPLATE = new FactoryPanelTemplate(
            WIDTH, HEIGHT, player(0).x(), player(0).y(), List.of(
            part("index", "label", INDEX), part("title", "label", TITLE),
            part("toggle", "button", SWITCH), part("inventory", "label", INVENTORY),
            part("progress", "progress", PROCESS), part("status", "label", STATUS),
            part("check", "side_button", CHECK), part("isolate", "side_button", ISOLATE),
            ROWS, EXTRA_ROWS, RESERVES, FLOW_GROUP));

    final UiView style;
    final Box index, title, toggle, inventory, progress, status, check, isolate;
    final Box flow, water, second, single, product, reserveLabel;
    final List<Box> rows, reserves;

    StonePanel(UiView view, boolean other) {
        style = TEMPLATE.checked(view);
        index = move("index", INDEX);
        title = move("title", TITLE);
        toggle = move("toggle", SWITCH);
        inventory = move("inventory", INVENTORY);
        progress = move("progress", PROCESS);
        status = move("status", STATUS);
        check = move("check", CHECK);
        isolate = move("isolate", ISOLATE);
        // The flow texture contains both tank frames and the product surround.
        flow = move(FLOW_GROUP, FLOW);
        water = move(FLOW_GROUP, tank(0));
        second = move(FLOW_GROUP, tank(1));
        single = move(FLOW_GROUP, tank(1, false));
        product = move(FLOW_GROUP, RESULT);
        reserveLabel = move(RESERVES, RESERVE_LABEL);
        rows = IntStream.range(0, lanes(other).size())
                .mapToObj(i -> move(i < 2 ? ROWS : EXTRA_ROWS, row(i))).toList();
        reserves = other ? List.of(move(RESERVES, reserve(0)), move(RESERVES, reserve(1)),
                move(RESERVES, reserve(2))) : List.of();
    }

    private static Part part(String id, String type, Box b) {
        return new Part(id, type, b.x(), b.y(), b.w(), b.h());
    }

    private Box move(String id, Box fallback) {
        var w = style.widget(id);
        return w == null ? fallback : new Box(w.x(), w.y(), w.width(), w.height());
    }

    private Box move(Part origin, Box nativeBox) {
        var w = style.widget(origin.id());
        if (w == null) return nativeBox;
        return new Box(nativeBox.x() + w.x() - origin.x(), nativeBox.y() + w.y() - origin.y(),
                nativeBox.w(), nativeBox.h());
    }
}
