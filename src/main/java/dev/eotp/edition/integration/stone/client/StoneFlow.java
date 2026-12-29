package dev.eotp.edition.integration.stone.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** Shared slot surrounds and flow arrow. Item placement stays with the screen or JEI. */
final class StoneFlow {
    private static final ResourceLocation ART = ResourceLocation.parse("eotp_core:textures/gui/stone/flow.png");

    private StoneFlow() {}

    static void draw(GuiGraphics g, int x, int y, boolean water, boolean other, int percent) {
        draw(g, ART, x, y, water, other, percent);
    }

    static void draw(GuiGraphics g, ResourceLocation art, int x, int y, boolean water, boolean other, int percent) {
        if (water) g.blit(art,x+61,y+18,0F,0F,92,50,92,100);
        else g.blit(art,x+61,y+30,0F,54F,92,26,92,100);
        arrow(g,art,x+96,y+37,other,percent);
    }

    static void arrow(GuiGraphics g, int x, int y, boolean other, int percent) {
        arrow(g, ART, x, y, other, percent);
    }

    static void arrow(GuiGraphics g, ResourceLocation art, int x, int y, boolean other, int percent) {
        int end=StoneLayout.bar(percent,100,26);
        if(end>0)g.blit(art,x,y,other?0F:29F,84F,end,13,92,100);
    }
}
