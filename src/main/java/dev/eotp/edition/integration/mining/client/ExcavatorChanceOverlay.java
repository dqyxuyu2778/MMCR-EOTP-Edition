package dev.eotp.edition.integration.mining.client;

import mezz.jei.api.gui.drawable.IDrawable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/** A precision label such as 61.75% is wider than one 16 px ingredient at MMCR's default scale. */
public record ExcavatorChanceOverlay(String text) implements IDrawable {
    private static final float NATIVE_SCALE = .6F;
    private static final int SIDE = 16;

    public static boolean tooWide(String text) {
        return Minecraft.getInstance().font.width(text) * NATIVE_SCALE > SIDE;
    }

    static float scale(int width) {
        return Math.min(NATIVE_SCALE, SIDE / (float)Math.max(1, width));
    }

    @Override public int getWidth() { return SIDE; }
    @Override public int getHeight() { return SIDE; }

    @Override public void draw(GuiGraphics gui, int x, int y) {
        var font = Minecraft.getInstance().font;
        var pose = gui.pose();
        float zoom = scale(font.width(text));
        pose.pushPose();
        try {
            pose.translate(x, y, 0);
            pose.scale(zoom, zoom, 1);
            gui.drawString(font, text, 0, 0, 0xffff4040, false);
        } finally {
            pose.popPose();
        }
    }
}
