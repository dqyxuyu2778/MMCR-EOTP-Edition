package dev.eotp.edition.integration.fruit.client;

import cn.howxu.mmcr.publicapi.client.render.ControllerRenderContext;
import cn.howxu.mmcr.publicapi.client.render.ControllerRenderer;
import cn.howxu.mmcr.publicapi.event.RegisterControllerRenderersEvent;
import cn.howxu.mmcr.registry.ModBlockEntities;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import static dev.eotp.edition.integration.fruit.client.ConfluencePaths.*;

/** Registered solely for the MMCR confluence tree. Positions are taken from the approved
 * hanging metal blocks, not from the output stack. No block or BE writes. */
public final class ConfluenceRenderer implements ControllerRenderer {
    static final ResourceLocation ID=ResourceLocation.parse("kubejs:world_tree");
    private static final Set<ResourceLocation> FRUIT = ALL.stream().map(Orbit::fruit).collect(java.util.stream.Collectors.toUnmodifiableSet());
    private static final Map<BlockPos,Display> ACTIVE=new HashMap<>();
    private static volatile Map<BlockPos,ResourceLocation> animated=Map.of();
    private static WeakReference<ClientLevel> world=new WeakReference<>(null);
    private static int epoch;
    public static void register(IEventBus bus) {
        bus.addListener(SolarCasingModel::add);
        bus.addListener(SolarCasingModel::bake);
        bus.addListener((RegisterControllerRenderersEvent e) -> {
            if(ModBlockEntities.controllerMachineIds().contains(ID)) e.register(ID,new ConfluenceRenderer());
        });
        NeoForge.EVENT_BUS.addListener(ConfluenceRenderer::tick);
    }

    static boolean isPendant(ResourceLocation id){return FRUIT.contains(id);}
    static boolean animated(BlockPos pos,BlockState state){
        var map=animated;
        if(map.isEmpty())return false;
        var id=map.get(pos);
        return id!=null && id.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
    }
    private static void select(ClientLevel level) {
        if(world.get()==level)return;
        world=new WeakReference<>(level);
        ACTIVE.clear();
        animated=Map.of();
    }
    private static void tick(ClientTickEvent.Post e) {
        var level=Minecraft.getInstance().level;
        select(level);
        epoch++;
        if (level==null || ACTIVE.isEmpty()) return;
        if(ACTIVE.values().removeIf(r->epoch-r.lastSeen>6 || !level.hasChunkAt(r.origin))) publish();
    }
    // Only invalidate the handful of affected render sections when the controller starts or stops.
    // The scaled blocks and all trails are dynamic draws, so a running machine needs no remesh per tick.
    private static void publish(){
        var next=new HashMap<BlockPos,ResourceLocation>();
        for(var view:ACTIVE.values())for(int i=0;i<COUNT;i++)next.put(view.anchors[i],ALL.get(i).fruit());
        var dirty=new HashSet<SectionPos>();
        var old=animated;
        animated=Map.copyOf(next);
        for(var p:old.keySet())if(!old.get(p).equals(next.get(p)))dirty.add(SectionPos.of(p));
        for(var p:next.keySet())if(!next.get(p).equals(old.get(p)))dirty.add(SectionPos.of(p));
        var renderer=Minecraft.getInstance().levelRenderer;
        for(var p:dirty)renderer.setSectionDirty(p.x(),p.y(),p.z());
    }
    private static final class Display {
        final Direction front;
        final BlockPos origin;
        final BlockPos[] anchors = new BlockPos[COUNT];
        int lastSeen, lastProgress = -1;
        long updated;
        double smoothed;
        Display(BlockPos origin, Direction front) {
            this.origin=origin;
            this.front=front;
            for(int i=0;i<COUNT;i++)anchors[i]=ALL.get(i).anchor(origin,front);
        }
        // A newly watching client can join mid-recipe. Bound prediction between MMCR progress packets.
        double clock(long now, float partial, int tick, int total) {
            if(tick!=lastProgress) {
                if(tick<lastProgress || lastProgress<0 || Math.abs(tick-smoothed)>20)smoothed=tick;
                lastProgress=tick;updated=now;
            }
            double n=Math.min(total, tick+Math.clamp(now-updated+partial,0,20));
            smoothed=Math.max(n,smoothed);
            int cycles=Math.max(1,(int)Math.round(total/(20*CYCLE)));
            return (smoothed/total*cycles%1)*CYCLE;
        }
    }
    @Override public boolean shouldRenderOffScreen(){return true;}
    @Override public int getViewDistance(){return 112;}
    @Override public void render(ControllerRenderContext c,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        var mc=Minecraft.getInstance();
        var level=mc.level;
        if(level==null)return;
        select(level);
        var base=c.controllerPos();
        var run=c.crafting();
        var front=c.facing();
        if(front==null || !front.getAxis().isHorizontal() || !c.structure().formed() || !c.structure().structureAreaLoaded()
                || run.status()!=ControllerRenderContext.Status.CRAFTING || run.recipeId()==null || run.totalTick()<=0){
            if(ACTIVE.remove(base)!=null)publish();
            return;
        }
        var display=ACTIVE.get(base);
        if(display==null || display.front!=front){
            display=new Display(base.immutable(),front);
            ACTIVE.put(display.origin,display);
            publish();
        }
        display.lastSeen=epoch;
        var now=level.getGameTime();
        double t=display.clock(now,c.partialTick(),run.tick(),run.totalTick());
        var cam=mc.gameRenderer.getMainCamera();
        var aim=cam.getPosition();
        double dist=aim.distanceToSqr(base.getCenter());
        for(int i=0;i<COUNT;i++){
            var orbit=ALL.get(i);
            float scale=(float)orbit.scale(t);
            if(scale<.003f)continue;
            BlockPos pos=display.anchors[i];
            if(!level.hasChunkAt(pos))continue;
            var state=level.getBlockState(pos);
            if(!orbit.fruit().equals(BuiltInRegistries.BLOCK.getKey(state.getBlock())))continue;
            pose.pushPose();
            try {
                pose.translate(pos.getX()-base.getX()+.5,pos.getY()-base.getY()+.5,pos.getZ()-base.getZ()+.5);
                pose.scale(scale,scale,scale);
                pose.translate(-.5,-.5,-.5);
                int packed=scale<1?LightTexture.FULL_BRIGHT:net.minecraft.client.renderer.LevelRenderer.getLightColor(level,pos);
                mc.getBlockRenderer().renderSingleBlock(state,pose,buffers,packed,OverlayTexture.NO_OVERLAY,
                        net.neoforged.neoforge.client.model.data.ModelData.EMPTY,null);
            } finally {pose.popPose();}
        }
        var left=cam.getLeftVector();var up=cam.getUpVector();
        pose.pushPose();
        try{
            pose.translate(.5,.5,.5);
            var field=new Field(buffers.getBuffer(Glow.LAYER),pose.last().pose(),front,
                    new Vec3(-left.x(),-left.y(),-left.z()),new Vec3(up.x(),up.y(),up.z()),dist>45*45);
            field.draw(t,(now+c.partialTick())*.05);
        }finally{pose.popPose();}
    }

    private static final class Glow extends RenderType {
        private Glow(){super("eotp_confluence",DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.TRIANGLES,262144,false,false,()->{},()->{});}
        static final RenderType LAYER=create("eotp_citrus_orbits",DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.TRIANGLES,262144,
                false,false,CompositeState.builder().setShaderState(POSITION_COLOR_SHADER).setCullState(NO_CULL)
                        .setTransparencyState(LIGHTNING_TRANSPARENCY).setDepthTestState(LEQUAL_DEPTH_TEST)
                        .setWriteMaskState(COLOR_WRITE).createCompositeState(false));
    }
    private record Field(VertexConsumer out, Matrix4f mat, Direction dir, Vec3 right, Vec3 up, boolean far) {
        private static final int WHITE=0xfffdf8, IVORY=0xffebb3;
        private static final double[] S={0,.5,.8660254,1,.8660254,.5,0,-.5,-.8660254,-1,-.8660254,-.5,0,.5,.8660254,1};
        private static int color(int rgb,double a) {return rgb|((int)Math.clamp(a*255,0,255)<<24);}
        private void point(Vec3 o,double x,double y,int c) {
            out.addVertex(mat,(float)(o.x+x*right.x+y*up.x),(float)(o.y+x*right.y+y*up.y),
                    (float)(o.z+x*right.z+y*up.z)).setColor(c);
        }
        private void spot(Vec3 p,double d,int rgb,double alpha) {
            if(d<.004||alpha<.006)return;
            int inc=d<.21?3:far||d<.65?2:1;
            double radius=d*.5;
            int c=color(rgb,alpha);
            for(int j=0;j<12;j+=inc) {
                point(p,0,0,c);
                point(p,S[j+3]*radius,S[j]*radius,rgb);
                point(p,S[j+inc+3]*radius,S[j+inc]*radius,rgb);
            }
        }
        private void ray(Vec3 center,double angle,double length,double width,int rgb,double opacity) {
            double x=Math.cos(angle),y=Math.sin(angle);
            int c=color(rgb,opacity);
            for(int k=-1;k<=1;k+=2){
                point(center,0,0,c);
                point(center,x*length,y*length,rgb);
                point(center,-k*y*width,k*x*width,rgb);
            }
        }
        void draw(double a,double t) {
            int arrived=0;
            for(int i=0;i<COUNT;i++) {
                var o=ALL.get(i);
                double age=o.age(a), u=o.flight(a);
                if(u>=1)arrived++;
                if(age<-.45||u>1.3)continue;
                var start=rotate(o.path()[0],dir);
                var hue=o.rgb();
                var pulse=smooth((age+.45)/.39)*(1-smooth((age-.06)/.36));
                spot(start.add(0,-.56,0),3.62,hue,.9*pulse);
                spot(start.add(0,-.58,0),1.35,IVORY,1.15*pulse);
                var rad=.94+.068*Math.cos(i)+.084*Math.sin(t*3.2+i);
                var arc=Math.min(.7,.45+o.seconds()*.056);
                int steps=far?10:24;
                for(int n=1;n<=steps;n++){
                    double lag=(double)n/steps, v=u-lag*arc/o.seconds();
                    if(v<=0||v>=1)continue;
                    double power=Math.pow(1-lag,1.63)*smooth(v*10)*(1-smooth((v-.94)/.12));
                    var q=rotate(o.sample(v),dir);
                    spot(q,(.13+.63*(1-lag))*rad,hue,.86*power);
                    if(n%3==1)spot(q,1.48*rad,hue,.27*power);
                    if(!far&&n%4==2) {
                        double angle=t*2.15+i*2.96+n*18.22,r=lag*.73;
                        var flake=q.add(r*Math.cos(angle),r*Math.cos(angle*5.13),r*Math.sin(angle));
                        spot(flake,.11+lag*.16,hue,.95*(1-lag)*smooth(v*11));
                        spot(flake,.72,hue,.25*(1-lag));
                    }
                }
                var p=rotate(o.sample(u),dir);
                var volume=smooth((age+.16)/.44)*(1-smooth((u-.94)/.088));
                spot(p,4.72*rad,hue,.28*volume);
                spot(p,2.44*rad,hue,.55*volume);
                spot(p,rad*volume,hue,volume);
                spot(p,.5*rad*volume,WHITE,.96*volume);
                if(age>0&&age<1.07&&!far)for(int n=0;n<7;n++){
                    double angle=n*Math.PI*2/7+i*11.3,r=.51+age*(.7+.44*Math.cos(n));
                    var q=start.add(Math.cos(angle)*r,-age*(1.07-.5*Math.cos(n*i+1.21)),Math.sin(angle)*r);
                    double fade=(1-smooth(age/1.07))*smooth(age/.23);
                    spot(q,.17,hue,fade);spot(q,.65,hue,.7*fade);
                }
            }
            Vec3 heart=rotate(HEART,dir);
            var burst=smooth((a-END+.44)/.52)*(1-smooth((a-END-.37)/1.17));
            var energy=(.17*smooth((a-1.1)/2.28)+.73*Math.pow(arrived/(double)COUNT,.69)+.1*burst)
                    *(1-smooth((a-END-.22)/1.53));
            var flare=Math.min(1,energy+.26*burst);
            if(flare<.002)return;
            double d=(.28+2.25*flare+1.1*burst)*(1+.032*Math.cos(a*7.25));
            spot(heart,15+4*burst,IVORY,.23*flare);
            spot(heart,8.2+4.9*burst,WHITE,.5*flare);
            spot(heart,d*1.72,WHITE,.9*flare);
            spot(heart,d,WHITE,1.1*smooth(flare/.44));
            spot(heart,d*.92,WHITE,1.64*flare);
            for(int n=0;n<8;n++){
                double angle=Math.PI*n/4+.014*Math.sin(t*1.25);
                double length=(n%4==0?4.8:n%2==0?3.16:2.23)*flare*(1+.77*burst);
                ray(heart,angle,length,n%2==0?.24:.12,WHITE,flare*.84);
                ray(heart,angle,length,.67,IVORY,flare*.18);
            }
            double progress=Math.clamp((a-END+.18)/1.48,0,1);
            double shock=Math.sin(Math.PI*progress);
            for(int i=0;i<(far?36:114);i++){
                double v=i*2.39996,part=(t*.47+i*.618034)%1,r=d*.43+3.38*part;
                var p=heart.add(r*Math.cos(v+t*.39),Math.sin(v*6.635)*r,r*Math.sin(v+t*.39));
                spot(p,.095+.085*part,IVORY,Math.pow(1-part,.67)*1.1*flare);
                if(shock>.01){
                    double rr=1+(3.45+2.9*(Math.sin(i*4.72)+1))*(1-(1-progress)*(1-progress));
                    p=heart.add(rr*Math.cos(v),rr*Math.sin(4.33*v),rr*Math.sin(v));
                    spot(p,.11+.156*(.5+.5*Math.cos(i*1.23)),WHITE,1.2*shock);
                    spot(p,1.13,IVORY,.43*shock);
                }
            }
        }
    }
}
