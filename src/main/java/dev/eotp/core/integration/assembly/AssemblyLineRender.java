package dev.eotp.core.integration.assembly;

import cn.howxu.mmcr.api.recipe.MachineOutput;
import cn.howxu.mmcr.api.recipe.MachineRecipe;
import cn.howxu.mmcr.publicapi.client.render.ControllerRenderContext;
import cn.howxu.mmcr.publicapi.client.render.ControllerRenderer;
import cn.howxu.mmcr.publicapi.event.RegisterControllerRenderersEvent;
import cn.howxu.mmcr.registry.ModBlockEntities;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;

/** Only decorates the active controller. The world blocks, transport and inventory stay in MMCR. */
public final class AssemblyLineRender implements ControllerRenderer {
    private static final ResourceLocation ID=ResourceLocation.parse(KnightmetalAssembly.POOL);
    public static void register(IEventBus bus) {
        bus.addListener((RegisterControllerRenderersEvent event)->{
            if(ModBlockEntities.controllerMachineIds().contains(ID)) event.register(ID,new AssemblyLineRender());
        });
    }
    @Override public boolean shouldRenderOffScreen(){return true;}
    private static float smooth(float input) {
        var t=Math.clamp(input,0f,1f);
        return t*t*(3-2*t);
    }
    @Override public void render(ControllerRenderContext c,PoseStack pose,MultiBufferSource buffers,int light,int overlay) {
        var run=c.crafting();
        var facing=c.facing();
        var client=Minecraft.getInstance();
        var world=client.level;
        if(world==null || facing==null || facing.getAxis()==Direction.Axis.Y
                || !c.structure().formed() || !c.structure().structureAreaLoaded()
                || run.recipeId()==null || run.status()!=ControllerRenderContext.Status.CRAFTING
                || run.totalTick()<=0) return;
        int length=KnightmetalAssembly.MIN+c.structure().matchedStage();
        if(length<5 || length>17) return;
        float step=Math.clamp((run.tick()+c.partialTick())/run.totalTick(),0f,1f)*length;
        int station=Math.min(length-1,Math.round(step));
        float gap=Math.abs(step-station);
        float pressure=1-smooth((gap-.116f)/.199f);
        float x=Math.min(length-1,(int)step+smooth((step-(int)step-.16f)/.68f));
        float exit=smooth((step-length+1)/.77f);
        float y=-.807f-.71f*exit;
        x+=.48f*exit;
        pose.pushPose();
        try {
            // Rotate the local X station axis and the two glass faces with the exact pattern.
            pose.translate(.5,0,.5);
            pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
            pose.translate(0,0,-1);
            Brush metal=new Brush(pose.last(),buffers.getBuffer(Surface.METAL));
            if(step<length-.20f) {
                metal.box(x,y,0,.66f,.056f,.6f,0xffb7a361);
                metal.box(x,y+.056f,0,.535f,.051f,.48f,0xff758e7c);
                if(step>.94f) metal.box(x,y+.107f,0,.44f,.036f,.38f,0xff45455c);
                if(step>=length-1.25f) {
                    var result=world.getRecipeManager().byKey(run.recipeId()).orElse(null);
                    ItemStack preview=ItemStack.EMPTY;
                    if(result!=null && result.value() instanceof MachineRecipe recipe)
                        for(var entry:recipe.machineOutputs()) if(entry instanceof MachineOutput.ItemOutput product) {
                            preview=product.stack();break;
                        }
                    if(!preview.isEmpty()) {
                        pose.pushPose();
                        try {
                            pose.translate(x,y+.18,0);
                            pose.mulPose(Axis.XP.rotationDegrees(-90));
                            pose.scale(.37f,.37f,.19f);
                            client.getItemRenderer().renderStatic(preview,ItemDisplayContext.FIXED,
                                    LightTexture.FULL_BRIGHT,overlay,pose,buffers,world,0);
                        } finally {pose.popPose();}
                    }
                }
            }
            if(pressure>0 && station<length-1){
                metal=new Brush(pose.last(),buffers.getBuffer(Surface.METAL));
                float bottom=-.498f-(station==0?.190f:.150f)*pressure;
                metal.box(station,bottom,0,.256f,-.42f-bottom,.256f,0xff51625e);
                metal.box(station,bottom-.009f,0,.31f,.035f,.27f,0xff859080);
            }
            var lamps=new Brush(pose.last(),buffers.getBuffer(Surface.LIGHT));
            for(int i=0;i<length && step+.58f>i;i++) {
                int alpha=(int)(197*smooth((step-i+.58f)/.97f));
                for(int side=-1;side<=1;side+=2){
                    lamps.box(i,-.870f,side*1.497f,.038f,.74f,.01f,(alpha<<24)|0x38baff);
                    if(Math.abs(step-i)<.48f)
                        lamps.box(i,-.087f,side*1.503f,.62f,.024f,.008f,0xc979efff);
                }
            }
            if(gap<.25f && station<length-1) {
                for(int i=0;i<14;++i) {
                    double angle=2.39996*i+station;
                    float radius=(gap+.045f)*(1.1f+(i%9)*.10f);
                    int alpha=(int)((1-gap*4)*255);
                    lamps.box(station+(float)Math.cos(angle)*radius,-.664f+radius*(i%4)*.23f,
                            (float)Math.sin(angle)*radius*1.37f,.012f,.019f+radius*.064f,.014f,(alpha<<24)|0xffab42);
                }
            }
        } finally {pose.popPose();}
    }
    private static class Surface extends RenderType {
        private Surface() {super("eotp_line",DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.QUADS,256,false,false,()->{},()->{});}
        static final RenderType METAL=build(false), LIGHT=build(true);
        private static RenderType build(boolean glow) {
            return create(glow?"eotp_line_lights":"eotp_line_tooling",DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.QUADS,
                    16384,false,false,CompositeState.builder().setShaderState(POSITION_COLOR_SHADER)
                    .setDepthTestState(LEQUAL_DEPTH_TEST).setCullState(NO_CULL)
                    .setWriteMaskState(glow?COLOR_WRITE:COLOR_DEPTH_WRITE)
                    .setTransparencyState(glow?LIGHTNING_TRANSPARENCY:NO_TRANSPARENCY).createCompositeState(false));
        }
    }
    private record Brush(PoseStack.Pose pose,VertexConsumer out) {
        private static final int[][] FACES={{0,1,5,4},{2,6,7,3},{0,2,3,1},{4,5,7,6},{1,3,7,5},{0,4,6,2}};
        void box(float x,float y,float z,float w,float h,float d,int color) {
            for(int face=0;face<FACES.length;face++){
                int tint=face==1 || color>>>24!=255 ? color : ((color&0xff000000)|((color&0x00fefefe)>>>1));
                for(int i:FACES[face]) out.addVertex(pose,x+((i&1)-.5f)*w,y+((i>>1)&1)*h,z+((i>>2)-.5f)*d)
                        .setColor(tint);
            }
        }
    }
}
