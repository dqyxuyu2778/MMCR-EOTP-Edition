package cn.howxu.mmcr.compat.appliedenergistics2.loaded.client;

import appeng.client.gui.widgets.TabButton;
import dev.mmcrextra.client.ExtraPatternScreen;
import dev.mmcrextra.pattern.ExtraPatternMenu;
import appeng.client.gui.implementations.PatternProviderScreen;
import appeng.client.gui.style.ScreenStyle;
import cn.howxu.mmcr.compat.appliedenergistics2.InterfaceScreenTitles;
import cn.howxu.mmcr.internal.menu.InputIsolationMenuState;
import cn.howxu.mmcr.compat.appliedenergistics2.loaded.menu.PatternInterfaceMenu;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * MMCR title override for the native pattern-provider controls and layouts.
 *
 * @author howxu <dev@howxu.cn>
 */
public final class PatternInterfaceScreen extends PatternProviderScreen<PatternInterfaceMenu> {
    private final InputIsolationButton isolationButton;
    private final PatternRefundButton refundButton;
    private int toolbarGestureButton = -1;
    private int visiblePage = -1;
    private final ExtraPatternMenu pages;

    public PatternInterfaceScreen(PatternInterfaceMenu menu, Inventory inventory, Component title, ScreenStyle style) {
        super(menu, inventory, title, style);
        isolationButton = addToLeftToolbar(new InputIsolationButton(enabled -> {
            if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId,
                    enabled ? InputIsolationMenuState.ENABLE : InputIsolationMenuState.DISABLE);
            setFocused(null);
        }));
        refundButton = addToLeftToolbar(new PatternRefundButton(() -> {
            if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, PatternInterfaceMenu.REFUND_HOSTED);
            setFocused(null);
        }));
        refundButton.updateState(menu.hasHostedMaterials());
        isolationButton.updateState(menu.inputIsolation());
        setTextContent(TEXT_ID_DIALOG_TITLE, InterfaceScreenTitles.titleFor(menu.getTarget(), title));
        pages = ExtraPatternMenu.of(menu);
        if (pages != null && pages.pages() > 1) addToLeftToolbar(ExtraPatternScreen.pageButton(menu, pages));
    }

    @Override
    protected void init() {
        toolbarGestureButton = -1;
        super.init();
        if (pages == null) return;
        if (pages.pages() > 1) ExtraPatternScreen.layout(pages);
        // An ExtendedAE tab at negative Y would be partially unclickable on a 240 px canvas.
        for (var child : children()) {
            if (child instanceof TabButton tab && tab.getY() < 0) tab.setY(0);
        }
        visiblePage = -1;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        toolbarGestureButton = -1;
        boolean refund = refundButton.isMouseOver(mouseX, mouseY);
        boolean toolbar = refund || (button == 0 || button == 1)
                && isolationButton.isMouseOver(mouseX, mouseY);
        // AE normally translates a right click to a left click. Only primary clicks request refunds.
        boolean handled = refund && button != 0 || super.mouseClicked(mouseX, mouseY, button);
        if (toolbar && handled) {
            toolbarGestureButton = button;
            setFocused(null);
            setDragging(false);
        }
        return handled;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == toolbarGestureButton) return true;
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == toolbarGestureButton) {
            toolbarGestureButton = -1;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    protected void updateBeforeRender() {
        super.updateBeforeRender();
        refundButton.updateState(menu.hasHostedMaterials());
        isolationButton.updateState(menu.inputIsolation());
        if (pages != null && pages.pages() > 1 && visiblePage != pages.page()) {
            visiblePage = pages.page();
            setTextContent("interface_config", Component.translatable("gui.mmcr_extra.pattern_page", visiblePage + 1, pages.pages()));
        }
    }
}
