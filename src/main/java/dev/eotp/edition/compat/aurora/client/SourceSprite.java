package dev.eotp.edition.compat.aurora.client;

import cn.howxu.mmcr.client.render.FluidGuiRenderer;
import dev.eotp.core.compat.aurora.SpecialSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.TextureAtlas;

public final class SourceSprite {
    public static void draw(SpecialSource kind,GuiGraphics g,int x,int y,int w,int h) {
        var sprite=Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(kind.texture());
        FluidGuiRenderer.drawSprite(g,sprite,0xffffffff,x,y,w,h);
    }
    private SourceSprite() {}
}
