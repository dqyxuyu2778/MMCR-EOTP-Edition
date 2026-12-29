package dev.eotp.edition.integration.voidschool;

import dev.eotp.core.integration.voidschool.VoidRingRenderer;
import cn.howxu.mmcr.registry.ModBlockEntities;
import cn.howxu.mmcr.publicapi.client.render.*;
import cn.howxu.mmcr.publicapi.event.RegisterControllerRenderersEvent;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.eotp.core.EOTPCore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;

/** Opt-in native MMCR renderer for the KubeJS example only. No global block-entity scans or patches. */
public final class VoidArrayMachineRenderer implements ControllerRenderer {
    public static final ResourceLocation MACHINE=EOTPCore.id("void_array_demonstrator");
    private VoidRingRenderer array;
    public static void register(IEventBus bus){bus.addListener(VoidArrayMachineRenderer::registerRenderers);}
    private static void registerRenderers(RegisterControllerRenderersEvent event){
        if(ModBlockEntities.controllerMachineIds().contains(MACHINE)){
            event.register(MACHINE,new VoidArrayMachineRenderer());
            com.mojang.logging.LogUtils.getLogger().info("Registered ground array renderer for {}",MACHINE);
        }
    }
    @Override public void render(ControllerRenderContext context,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        var level=Minecraft.getInstance().level;
        if(level==null||!context.structure().formed()||!context.structure().structureAreaLoaded()||context.crafting().status()!=ControllerRenderContext.Status.CRAFTING)return;
        if(array==null)array=new VoidRingRenderer();
        pose.pushPose();
        // Example is a 3x3x3 cube; its controller is front-center, one block above the base.
        var facing=context.facing();pose.translate(.5+facing.getStepX(),-.985,.5+facing.getStepZ());
        pose.mulPose(Axis.XP.rotationDegrees(90));float scale=8f/746f;pose.scale(scale,scale,scale);
        array.renderArray(pose,buffers,(level.getGameTime()+context.partialTick())/20.0);
        pose.popPose();
    }
    @Override public boolean shouldRenderOffScreen(){return true;}
    @Override public int getViewDistance(){return 64;}
}
