package dev.eotp.edition.compat.aurora.multisource;

import cn.howxu.mmcr.MMCR;
import cn.howxu.mmcr.client.render.FluidGuiRenderer;
import cn.howxu.mmcr.compat.ars_nouveau.client.SourceGuiRenderer;
import cn.howxu.mmcr.util.ReadableNumber;
import dev.eotp.edition.compat.aurora.client.SourceSprite;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

import java.util.List;

/** A compact row of MMCR gauges. Cell identity and exact amounts appear on demand. */
final class MultiSourceScreen extends AbstractContainerScreen<MultiSourceMenu> {
    private static final ResourceLocation GUI = MMCR.id("textures/gui/ars_nouveau/guibar.png");
    private static final int TOP = 20;
    private static final int HEIGHT = 54;
    private final int start;
    private final int pitch;
    private final int gaugeWidth;

    static void register(IEventBus bus) {
        bus.addListener((RegisterMenuScreensEvent event) -> {
            for (var kind : MultiSource.values()) event.register(kind.menu.get(), MultiSourceScreen::new);
        });
    }
    private MultiSourceScreen(MultiSourceMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        gaugeWidth = menu.size() == 4 ? 24 : 15;
        pitch = menu.size() == 4 ? 37 : 18;
        start = (imageWidth - (menu.size() - 1) * pitch - gaugeWidth) / 2;
    }
    @Override protected void renderLabels(GuiGraphics g, int mx, int my) {
        g.drawString(font, title, 8, 7, 0xff403e53, false);
    }
    @Override protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        g.blit(GUI, leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
        g.fill(leftPos + 7, topPos + 5, leftPos + 163, topPos + 75, 0xffcbccd4);
        int y = topPos + TOP;
        for (int i = 0; i < menu.size(); i++) {
            int x = leftPos + start + pitch * i;
            g.blit(GUI, x, y, gaugeWidth, HEIGHT, 13f, 8f, 24, 65, 256, 256);
            int fill = FluidGuiRenderer.fillHeight(menu.amount(i), menu.capacity(), HEIGHT - 4);
            if (fill > 0) {
                int top = y + HEIGHT - 2 - fill;
                var kind = menu.type(i);
                if (kind == null) SourceGuiRenderer.drawSource(g, x + 2, top, gaugeWidth - 4, fill);
                else SourceSprite.draw(kind, g, x + 2, top, gaugeWidth - 4, fill);
            }
            if (isHovering(x - leftPos, TOP, gaugeWidth, HEIGHT, mx, my))
                g.fill(x+1, y+1, x+gaugeWidth-1, y+HEIGHT-1, 0x30ffffff);
        }
    }
    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        renderTooltip(g, mx, my);
        for (int i = 0; i < menu.size(); i++) {
            if (!isHovering(start + pitch * i, TOP, gaugeWidth, HEIGHT, mx, my)) continue;
            var exact = ReadableNumber.formatExact(menu.amount(i)) + " / " + ReadableNumber.formatExact(menu.capacity());
            g.renderComponentTooltip(font, List.of(MultiSourceMenu.label(menu.amount(i), menu.type(i)),
                    Component.literal(exact).withStyle(ChatFormatting.GRAY)), mx, my);
            break;
        }
    }
}
