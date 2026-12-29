package dev.mmcrextra.pattern;

import appeng.menu.SlotSemantics;
import appeng.menu.slot.AppEngSlot;
import cn.howxu.mmcr.compat.appliedenergistics2.loaded.menu.PatternInterfaceMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import java.util.List;
import java.util.function.Consumer;

/** Extra data only. MMCR owns its menu, return slots, button validation and input isolation. */
public final class ExtraPatternMenu {
    public static ExtraPatternMenu of(PatternInterfaceMenu menu) {
        return menu.pages();
    }
    public static final int PAGE = 100;
    private final ExtraPatternKind kind;
    private final List<? extends Slot> patterns;
    private final int pageSize;
    private int page;

    public ExtraPatternMenu(PatternInterfaceMenu menu,
                            ExtraPatternKind kind, Consumer<DataSlot> add) {
        this.kind = kind;
        this.patterns = menu.getSlots(SlotSemantics.ENCODED_PATTERN);
        this.pageSize = kind.slots() > 9 && dev.mmcrextra.Integrations.has("extendedae") ? 36 : 9;
        if (pages() > 1) {
            add.accept(new DataSlot() {
                public int get() { return page; }
                public void set(int value) { setPage(value); }
            });
            setPage(0);
        }
    }

    public boolean setPage(int requested) {
        if (requested < 0 || requested >= pages()) return false;
        page = requested;
        for (int i=0; i<patterns.size(); ++i)
            if (patterns.get(i) instanceof AppEngSlot slot) slot.setActive(i / pageSize == page);
        return true;
    }
    public List<? extends Slot> patterns() { return patterns; }
    public int pages() { return Math.ceilDiv(kind.slots(), pageSize); }
    public int pageSize() { return pageSize; }
    public int page() { return page; }
}
