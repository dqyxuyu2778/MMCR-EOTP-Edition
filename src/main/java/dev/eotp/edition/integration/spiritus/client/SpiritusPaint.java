package dev.eotp.edition.integration.spiritus.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.eotp.edition.integration.spiritus.SpiritusExtractor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import java.util.HashMap;
import java.util.Map;
import static dev.eotp.edition.integration.spiritus.client.SpiritusLayout.*;

/** The panels and card states are the approved source PNGs. Native item rendering keeps stack components. */
final class SpiritusPaint {
    private SpiritusPaint() {}
    private static final Map<String,ResourceLocation> SKINS = new HashMap<>();
    static MutableComponent text(String path,Object... args) {
        return Component.translatable("gui.eotp_core.spiritus_extractor."+path,args);
    }
    static MutableComponent type(int i) {return text("kind."+SpiritusExtractor.kind(i));}
    static Component product(int mask,ItemStack stack) {
        if(mask==0 || stack.isEmpty()) return text("unselected");
        return Integer.bitCount(mask)==1 ? text("single",type(Integer.numberOfTrailingZeros(mask))) : stack.getHoverName();
    }

    static void sprite(GuiGraphics g,String name,Box box) {
        sprite(g,name,box.x(),box.y(),box.w(),box.h());
    }
    static void sprite(GuiGraphics g,String name,int x,int y,int w,int h) {
        ResourceLocation file=SKINS.computeIfAbsent(name,s->ResourceLocation.fromNamespaceAndPath(
            "eotp_core","textures/gui/spiritus_extractor/"+s+".png"));
        sprite(g,file,x,y,w,h);
    }

    static void sprite(GuiGraphics g,ResourceLocation file,int x,int y,int w,int h) {
        RenderSystem.enableBlend();
        try {
            g.blit(file,x,y,0f,0f,w,h,w,h);
        } finally {
            RenderSystem.disableBlend();
        }
    }

    // Scale only when needed for alternate fonts, large balances, or a translated label.
    static void write(GuiGraphics g, Component message, int x,int y,int maxWidth,int color,int align) {
        var font=Minecraft.getInstance().font;
        int width=font.width(message);
        if(width<=0 || maxWidth<=0)return;
        float factor=Math.clamp((float)maxWidth/width,.65f,1f);
        int limit=(int)(maxWidth/factor);
        if(width>limit){
            message=Component.literal(font.substrByWidth(message,Math.max(0,limit-font.width("…"))).getString()+"…");
            width=font.width(message);
        }
        int start=x-(align>0?Math.round(width*factor):align==0?Math.round(width*factor*.5f):0);
        g.pose().pushPose();
        g.pose().translate(start,y+Math.round((1-factor)*4),0);
        g.pose().scale(factor,factor,1f);
        g.drawString(font,message,0,0,color,true);
        g.pose().popPose();
    }
    static void fill(GuiGraphics g,int x,int y,int w,int h,int c) {
        if(w>0&&h>0) g.fill(x,y,x+w,y+h,0xff000000|c);
    }
    static void cardArt(GuiGraphics g,Box r, int index,boolean active,boolean hover,boolean compact,boolean jei,
                        int quantity, ItemStack icon) {
        int x=r.x(),y=r.y(),tint=TINT[index];
        sprite(g,(compact?"short_":"pick_")+SpiritusExtractor.kind(index)
                +(active?"_on":"_off")+(hover?"_hover":""),r);
        write(g,type(index),x+14,y+4,24,active?tint:hover?(jei?0xf8d3cc:tint):jei?0xb39fa6:0xccb9ba,0);
        int ix=x+(compact?3:6), iy=y+(compact?13:15);
        if(!icon.isEmpty())g.renderItem(icon,ix,iy);
        if(!active && (jei||!hover)) {
            // Items sit above GUI paint. Tint their own 16x16 area, keeping the card border clear.
            g.pose().pushPose();
            g.pose().translate(0,0,210);
            g.fill(ix,iy,ix+16,iy+16,jei?(hover?0x24271420:0x78271420):0x2b271420);
            g.pose().popPose();
        }
        if(!compact)fill(g,x+5,y+35,jei?(active?18:0):meter(quantity),1,tint);
        int color=jei?(active?tint:compact?0x957782:0x927584):quantity<COST?0xff887e:active?tint:0xeadbce;
        write(g,Component.literal(jei&&!active?"-":Integer.toString(quantity)),
            x+(compact?22:14),y+(compact?17:38),compact?8:24,color,0);
    }

    static void bar(GuiGraphics g,int x,int y,int mask,int width,boolean jei) {
        if(mask==0||width<=0)return;
        int count=Integer.bitCount(mask),part=0;
        for(int i=0;i<5;i++)if(uses(mask,i)){
            int start=Math.round(66f*part/count);
            int end=Math.min(width,Math.round(66f*(++part)/count));
            fill(g,x+start,y,end-start,4,TINT[i]);
        }
        if(!jei)g.fill(x,y,x+width,y+1,0x66ffffff);
        g.fill(x,y+3,x+width,y+4,jei?0x5520091b:0x77401832);
        fill(g,x+width-1,y,1,4,0xfff4d8);
    }
    static void controllerWire(GuiGraphics g,int i,boolean missing,boolean moving,long ms) {
        int x=22+33*i,dir=Integer.compare(88,x),color=missing?0xf56762:TINT[i];
        fill(g,x,69,1,3,color);
        for(int n=1;n<=3;n++)fill(g,x+n*dir,71+n,1,1,color);
        fill(g,Math.min(x+3*dir,88),74,Math.abs(88-x-3*dir)+1,1,color);
        if(moving){
            double phase=(ms%1050/1050.+.33*i)%1;
            int a=(int)Math.round(x+(88-x)*Math.pow(phase,1.45));
            if(Math.abs(a-88)<1 || (Math.abs(a-x)>3&&phase*13>=5))fill(g,a,74,1,1,0xfff9f1);
        }
    }
    static void hub(GuiGraphics g) {
        fill(g,86,74,5,1,0xe7aa84);fill(g,87,73,3,3,0xd87e73);fill(g,88,74,1,1,0xfff1c2);
    }

    private static final int[] ROUTES={0,4,1,3,2};
    static void recipeWire(GuiGraphics g,int mask,boolean compact,int hub,int start,int end,long ms) {
        for(int pass=0;pass<2;pass++)for(int i:ROUTES){
            boolean active=uses(mask,i);
            if(active!=(pass==1))continue;
            int x=hub+30*(i-2),dir=Integer.compare(hub,x),turn=x+2*dir,c=active?TINT[i]:0x603043;
            fill(g,x,start,1,end-start-1,c);fill(g,x+dir,end-1,1,1,c);
            fill(g,Math.min(hub,turn),end,Math.abs(hub-turn)+1,1,c);
        }
        for(int i:ROUTES)if(uses(mask,i)&&i!=2) {
            int x=hub+30*(i-2),turn=x+2*Integer.compare(hub,x);
            int p=turn+Math.round((hub-turn)*(ms%1000)/1000f);
            if(Math.abs(p-hub)>2)fill(g,p,end,1,1,0xfff6ef);
        }
        int size=compact?2:3;
        for(int offset=-size;offset<=size;offset++){
            int n=size-Math.abs(offset);
            fill(g,hub-n,end+offset,n*2+1,1,0x69263d);
            if(n>0)fill(g,hub-n+1,end+offset,n*2-1,1,0xc6666c);
        }
        fill(g,hub-1,end,3,1,0xffaba1);fill(g,hub,end,1,1,0xffe8bb);
    }
}
