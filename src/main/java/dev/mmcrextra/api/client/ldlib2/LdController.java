package dev.mmcrextra.api.client.ldlib2;

import cn.howxu.mmcr.client.gui.MachineControllerScreen;
import cn.howxu.mmcr.internal.menu.MachineControllerMenu;
import cn.howxu.mmcr.publicapi.client.ui.ControllerUiSession;
import cn.howxu.mmcr.publicapi.event.RegisterControllerUisEvent;
import cn.howxu.mmcr.publicapi.client.ui.UiSubscription;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

/** Opt in a regular (non-factory) MMCR controller. Its stock screen remains the menu and scroll owner. */
public interface LdController {
    static void register(RegisterControllerUisEvent event, ResourceLocation machine) {
        event.register(machine, context -> {
            context.session().slots().setPlayerInventoryVisible(true);
            return new PanelControllerScreen((MachineControllerMenu) context.menu(),
                    context.inventory(), context.title(), context.session());
        });
    }

    LdPanel mmcrExtra$createPanel(ControllerUiSession session);
}

/** Loaded only by the optional registration above. The vanilla controller still owns the slots,
 * line cache, scrolling, title, button events and tooltip rendering. */
final class PanelControllerScreen extends MachineControllerScreen implements LdController {
    private final ControllerUiSession session;
    private LdPanel labels;
    private UiSubscription closeListener;

    PanelControllerScreen(MachineControllerMenu menu, Inventory inventory, Component title, ControllerUiSession session) {
        super(menu, inventory, title);
        this.session = session;
    }

    @Override
    protected void init() {
        releasePanel();
        super.init();
        if (!session.isOpen()) return;
        labels = mmcrExtra$createPanel(session);
        labels.mount(this);
        labels.view().setTickWhileRending(true);
        closeListener = session.onClosed(Minecraft.getInstance(), labels::close);
    }

    @Override
    public LdPanel mmcrExtra$createPanel(ControllerUiSession session) {
        var panel = new LdPanel(imageWidth, imageHeight);
        var title = controllerTitleRegion();
        panel.root().add("title", title.x(), title.y(), title.width(), title.height(),
                (g, r, x, y) -> renderControllerTitle(g));
        var region = scrollableTextViewport();
        panel.root().add("details", region.x(), region.y(), region.width(), region.height(),
                (g, r, x, y) -> renderControllerDetails(g, (int) x + leftPos, (int) y + topPos));
        return panel;
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        if (labels != null && labels.mounted()) {
            labels.draw(graphics, mouseX, mouseY, minecraft.getTimer().getGameTimeDeltaPartialTick(false));
        } else {
            super.renderLabels(graphics, mouseX, mouseY);
        }
    }

    @Override
    public void removed() {
        releasePanel();
        super.removed();
    }

    private void releasePanel() {
        if (closeListener != null) {
            closeListener.close();
            closeListener = null;
        }
        if (labels != null) {
            labels.close();
            labels = null;
        }
    }
}
