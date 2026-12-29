package dev.eotp.edition.integration.hymn;

import dev.eotp.core.client.fx.*;
import dev.eotp.core.EOTPCore;
import java.io.*;
import java.util.zip.GZIPInputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;

@EventBusSubscriber(modid="mmcr_extra",value=Dist.CLIENT)
public final class HymnFlightRenderer {
    private static FlightField field;
    static void load(ResourceManager r)throws IOException{
        try(var b=new DataInputStream(new GZIPInputStream(r.open(EOTPCore.id("hymn/transit.bin.gz"))))){
            field=new FlightField(b);
        }
    }
    @SubscribeEvent public static void draw(RenderGuiEvent.Pre e){
        var mc=Minecraft.getInstance();
        if(mc.player==null||mc.level==null||field==null||!mc.player.getPersistentData().contains(HymnTransit.CLOCK))return;
        double ticks=mc.level.getGameTime()-mc.player.getPersistentData().getLong(HymnTransit.CLOCK)
            +mc.getTimer().getGameTimeDeltaPartialTick(false);
        if(ticks<0||ticks>160)return;
        float t=(float)Math.min(5,ticks/20.);
        var gui=e.getGuiGraphics();gui.flush();e.setCanceled(true);
        var source=mc.renderBuffers().bufferSource();
        gui.pose().pushPose();
        try {
            gui.pose().translate(0,0,490);
            field.draw(new InkPass(gui.pose(),source,LiveInk.Family.PASSAGE,false),t,gui.guiWidth(),gui.guiHeight());
            LiveInk.Family.PASSAGE.end(source,false);
        } finally {
            gui.pose().popPose();
        }
    }
}
