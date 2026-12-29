package dev.eotp.edition.integration.hymn;

import cn.howxu.mmcr.publicapi.client.render.*;
import cn.howxu.mmcr.publicapi.event.RegisterControllerRenderersEvent;
import cn.howxu.mmcr.registry.ModBlockEntities;
import com.google.gson.Gson;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import dev.eotp.core.EOTPCore;
import dev.eotp.core.client.fx.*;
import java.io.*;
import java.util.zip.GZIPInputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import org.joml.Matrix4f;

public final class HymnDriveRenderer implements ControllerRenderer {
    private static final float CORE_HEIGHT=28;
    private static Passage passage;
    private static float[][] outline={};
    private static final RenderType aurorianRift=HymnSurface.solid(HymnRiftScene.AURORIAN);
    private static final RenderType twilightRift=HymnSurface.solid(HymnRiftScene.TWILIGHT);
    static final int[] colors=Passage.FOREST;
    public static void register(IEventBus bus){
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.LevelEvent.Unload event) -> {
            if(event.getLevel() instanceof net.minecraft.client.multiplayer.ClientLevel) HymnRiftScene.discardPending();
        });
        bus.addListener((RegisterControllerRenderersEvent e)->{
            if(ModBlockEntities.controllerMachineIds().contains(HymnGate.MACHINE))e.register(HymnGate.MACHINE,new HymnDriveRenderer());
        });
        bus.addListener((RegisterClientReloadListenersEvent e)->e.registerReloadListener((ResourceManagerReloadListener)HymnDriveRenderer::load));
        bus.addListener((net.neoforged.neoforge.client.event.RegisterShadersEvent e)->{try { HymnSurface.register(e); } catch(IOException ex) { throw new UncheckedIOException(ex); }});
    }
    private static void load(ResourceManager r){
        try(var in=new DataInputStream(new GZIPInputStream(r.open(EOTPCore.id("hymn/orbit_pose.bin.gz"))));
            var reader=r.openAsReader(EOTPCore.id("hymn/outline.json"))){
            passage=new Passage(in);
            outline=new Gson().fromJson(reader,float[][].class);
            try(var arcs=r.openAsReader(EOTPCore.id("hymn/void_arcs.json"))){VoidRiftArcs.load(arcs);}
            HymnRiftScene.reload(r);
            HymnFlightRenderer.load(r);
        } catch(IOException ex){throw new UncheckedIOException(ex);}
    }
    public boolean shouldRenderOffScreen(){return true;}
    public int getViewDistance(){return 64;}
    public void render(ControllerRenderContext c,PoseStack p,MultiBufferSource buffers,int light,int overlay){
        var level=Minecraft.getInstance().level;
        if(level==null||!c.structure().formed()||!c.structure().structureAreaLoaded()||c.facing()==null)return;
        float tick=level.getGameTime()%5760+c.partialTick();
        p.pushPose();
        p.translate(.5,CORE_HEIGHT,.5);
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()
            .subtract(net.minecraft.world.phys.Vec3.atBottomCenterOf(c.controllerPos()).add(0, CORE_HEIGHT, 0));
        double distance=camera.length();
        if(passage!=null){
            var v=camera.normalize();
            var facing=new Sight(distance>.001 ? new org.joml.Quaternionf().rotationTo(0,0,1,(float)v.x,(float)v.y,(float)v.z) : new org.joml.Quaternionf());
            double seconds=tick/20.;
            if(distance>6)Passage.core(InkPass.solid(p,buffers,LiveInk.Family.PASSAGE),facing,distance,seconds);
            Passage.glints(new InkPass(p,buffers,LiveInk.Family.PASSAGE,false),facing,distance,seconds);
            passage.rings(new InkPass(p,buffers,LiveInk.Family.ORBIT,false),seconds);
        }
        p.popPose();
        boolean spirit = HymnGate.MACHINE_VOID_RECIPE.equals(c.crafting().recipeId());
        boolean soul=HymnGate.AURORIAN_RECIPE.equals(c.crafting().recipeId());
        var destination=HymnGate.destination(c.crafting().recipeId());
        if (destination==null || c.crafting().status()!=ControllerRenderContext.Status.CRAFTING
                || level.dimension().location().equals(destination)) return;
        var anchor=HymnGate.center(c.controllerPos()).subtract(c.controllerPos().getX(),c.controllerPos().getY(),c.controllerPos().getZ());
        p.pushPose();p.translate(anchor.x,anchor.y,anchor.z);p.mulPose(Axis.YP.rotationDegrees(-c.facing().toYRot()));
        p.scale(HymnGate.PORTAL_X_SCALE,HymnGate.PORTAL_Y_SCALE,1);
        float t=tick%320;
        int shot=Passage.shot(t);
        float flash=spirit?0:Passage.flash(t,shot);
        if(!spirit)HymnRiftScene.update(!soul,shot,Passage.progress(t,shot),tick,flash);
        var face=buffers.getBuffer(spirit?LiveInk.Family.PASSAGE.solidType():soul?aurorianRift:twilightRift);
        if(spirit)face=LiveInk.brush(face,6,0,tick/20.,false);
        for(int i=1;i<outline.length;i++){
            float[] a=outline[i-1],b=outline[i];
            for(int sign=-1;sign<=1;sign+=2){
                float xa=HymnGate.edge(a,sign,t),xb=HymnGate.edge(b,sign,t);
                panel(face,p,a[1]*2.15f,a[0],spirit);panel(face,p,xa,a[0],spirit);
                panel(face,p,xb,b[0],spirit);panel(face,p,b[1]*2.15f,b[0],spirit);
            }
        }
        int side=(camera.x*Math.sin(-Math.toRadians(c.facing().toYRot()))+
            camera.z*Math.cos(-Math.toRadians(c.facing().toYRot())))>=0?1:-1;
        var ray=new InkPass(p,buffers,LiveInk.Family.PASSAGE,false);
        Passage.rim(ray,outline,tick,Passage.tint(soul,spirit,shot,flash),side);
        if(spirit)VoidRiftArcs.draw(ray,outline,tick,side);
        p.popPose();
    }

    /** The JEI window samples the same detached scene as the active Twilight gate. */
    public static void drawJeiOpening(net.minecraft.client.gui.GuiGraphics gui, int x, int y, long millis) {
        if (outline.length < 2) return;
        float tick=Math.floorMod(millis,16000L)/50f;
        int shot=Passage.shot(tick);
        var matrix=gui.pose().last().pose();
        gui.flush();
        HymnRiftScene.update(true,shot,Passage.progress(tick,shot),tick,Passage.flash(tick,shot));
        com.mojang.blaze3d.systems.RenderSystem.setShader(GameRenderer::getPositionTexShader);
        com.mojang.blaze3d.systems.RenderSystem.setShaderTexture(0, HymnRiftScene.TWILIGHT);
        var surface = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        for (int i = 1; i < outline.length; i++) {
            var lower = outline[i - 1];
            var upper = outline[i];
            jeiVertex(surface, matrix, x, y, lower, -1, tick);
            jeiVertex(surface, matrix, x, y, lower, 1, tick);
            jeiVertex(surface, matrix, x, y, upper, 1, tick);
            jeiVertex(surface, matrix, x, y, upper, -1, tick);
        }
        BufferUploader.drawWithShader(surface.buildOrThrow());
        com.mojang.blaze3d.systems.RenderSystem.setShader(GameRenderer::getPositionColorShader);
        var border = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 1; i < outline.length; i++) {
            var a = outline[i - 1];
            var b = outline[i];
            for (int side = -1; side <= 1; side += 2) {
                float xa = x + 14 * HymnGate.edge(a, side, tick), xb = x + 14 * HymnGate.edge(b, side, tick);
                float ya = y - 28 * a[0], yb = y - 28 * b[0];
                jeiRim(border, matrix, xa, ya, xb, yb, 1f, colors[shot]);
                jeiRim(border, matrix, xa, ya, xb, yb, .25f, 0xffeefbff);
            }
        }
        BufferUploader.drawWithShader(border.buildOrThrow());
    }

    private static void jeiVertex(VertexConsumer out, Matrix4f pose, int x, int y, float[] row,
                                  int side, float tick) {
        float edge = HymnGate.edge(row, side, tick);
        out.addVertex(pose, x + 14 * edge, y - 28 * row[0], 0)
            .setUv(.5f + edge * .21f, .5f + row[0] * .47f);
    }

    private static void jeiRim(VertexConsumer out, Matrix4f pose, float xa, float ya, float xb, float yb,
                               float width, int color) {
        out.addVertex(pose, xa - width, ya, 0).setColor(color);
        out.addVertex(pose, xa + width, ya, 0).setColor(color);
        out.addVertex(pose, xb + width, yb, 0).setColor(color);
        out.addVertex(pose, xb - width, yb, 0).setColor(color);
    }

    private static void panel(VertexConsumer v,PoseStack p,float x,float y,boolean spirit){
        float u=.5f+x*(spirit?.225f:.21f),vv=.5f+y*(spirit?-.485f:.47f);
        v.addVertex(p.last(),x,1.24f*y,0).setColor(-1).setUv(u,vv);
    }
}
