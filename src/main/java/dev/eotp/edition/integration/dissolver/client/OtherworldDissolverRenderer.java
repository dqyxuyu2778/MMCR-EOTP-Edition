package dev.eotp.edition.integration.dissolver.client;

import cn.howxu.mmcr.api.recipe.MachineRecipe;
import cn.howxu.mmcr.api.recipe.MachineOutput;
import cn.howxu.mmcr.publicapi.client.render.ControllerRenderContext;
import cn.howxu.mmcr.publicapi.client.render.ControllerRenderer;
import cn.howxu.mmcr.publicapi.event.RegisterControllerRenderersEvent;
import cn.howxu.mmcr.registry.ModBlockEntities;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.renderer.MultiBufferSource;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.eotp.core.compat.chemlib.ElementCatalog;
import dev.eotp.edition.integration.dissolver.client.DissolverField.V;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;

/** Client-only MMCR callback. Nothing scans the world or ticks when no dissolver is visible. */
public final class OtherworldDissolverRenderer implements ControllerRenderer {
    private static final ResourceLocation MACHINE = ResourceLocation.parse("kubejs:otherworld_element_dissolver");
    private static final ResourceLocation COIL = ResourceLocation.parse("kubejs:otherworld_focus_coil");
    private final DissolverField field = new DissolverField();
    private record Appearance(int color, CelestialField.Kind kind) {}
    private static final Appearance UNKNOWN = new Appearance(0xffffff, null);
    private final CelestialField celestial = new CelestialField(field);
    private final Map<ResourceLocation, Appearance> appearances = new HashMap<>();
    private java.lang.ref.WeakReference<net.minecraft.world.item.crafting.RecipeManager> lastRecipes = new java.lang.ref.WeakReference<>(null);

    public static void register(IEventBus bus) {
        bus.addListener((RegisterControllerRenderersEvent event) -> {
            if (ModBlockEntities.controllerMachineIds().contains(MACHINE))
                event.register(MACHINE,new OtherworldDissolverRenderer());
        });
    }
    private Appearance appearance(ClientLevel level, ResourceLocation id) {
        var recipes = level.getRecipeManager();
        if (lastRecipes.get() != recipes) {
            appearances.clear();
            lastRecipes = new java.lang.ref.WeakReference<>(recipes);
        }
        var cached = appearances.get(id);
        if (cached != null) return cached;
        // Prefer the actual output, even if a datapack renames a recipe or changes its metal.
        var holder = recipes.byKey(id).orElse(null);
        ResourceLocation output = null;
        if (holder != null && holder.value() instanceof MachineRecipe recipe) {
            for (var entry : recipe.machineOutputs()) {
                if (entry instanceof MachineOutput.ItemOutput item) {
                    output = BuiltInRegistries.ITEM.getKey(item.stack().getItem());
                    break;
                }
            }
        }
        for (var def : ElementCatalog.INSTANCE.definitions()) {
            // Standard recipe paths also work when the server only syncs a controller ID.
            if (output != null ? output.equals(def.id()) : id.equals(MACHINE.withSuffix("/" + def.name()))) {
                var look = new Appearance(def.rgb(), CelestialField.Kind.forElement(def.name()));
                appearances.put(id, look);
                return look;
            }
        }
        return UNKNOWN;
    }

    private static boolean hasCoil(ClientLevel level, BlockPos p) {
        return level.hasChunkAt(p) && COIL.equals(BuiltInRegistries.BLOCK.getKey(level.getBlockState(p).getBlock()));
    }

    @Override public int getViewDistance() { return 72; }
    @Override public boolean shouldRenderOffScreen() { return true; }
    @Override public void render(ControllerRenderContext c, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        var run = c.crafting();
        if (!c.structure().formed() || !c.structure().structureAreaLoaded() || c.facing()==null
                || run.status()!=ControllerRenderContext.Status.CRAFTING || run.totalTick()<=0 || run.recipeId()==null) return;
        var client = Minecraft.getInstance();
        var level = client.level;
        if (level==null) return;
        var origin = c.controllerPos();
        var dir = c.facing().getOpposite();
        // The bottom coil sits one block above the power socket, three inward from the controller.
        var center = origin.relative(dir,3).above(3);
        if (!hasCoil(level,center.below(2))) {
            dir=dir.getOpposite();
            center=origin.relative(dir,3).above(3);
            if (!hasCoil(level,center.below(2))) return;
        }
        var camera=client.gameRenderer.getMainCamera();
        var left=camera.getLeftVector();
        var up=camera.getUpVector();
        double distanceSq=camera.getPosition().distanceToSqr(center.getCenter());
        // The client receives discrete recipe updates. Visual time still advances smoothly between packets.
        long packed=origin.asLong();
        var look = appearance(level, run.recipeId());
        double now = level.getGameTime() + (double)c.partialTick();
        double progress = (run.tick() + c.partialTick()) / (double)run.totalTick();
        int seed = (int)(packed ^ (packed >>> 32));
        boolean alongZ = dir.getStepX() != 0;
        var rightVector = new V(-left.x(), -left.y(), -left.z());
        var upVector = new V(up.x(), up.y(), up.z());
        if (look.kind() == null) {
            field.build(now, seed, progress, look.color(), alongZ, rightVector, upVector, distanceSq > 32*32);
        } else {
            celestial.build(look.kind(), now, seed, progress, look.color(), alongZ, rightVector, upVector, distanceSq > 32*32);
        }
        pose.pushPose();
        try {
            pose.translate(center.getX()-origin.getX()+.5,3.5,center.getZ()-origin.getZ()+.5);
            draw(field.solid,Layers.SOLID,pose,buffers);
            draw(field.glow,Layers.GLOW,pose,buffers);
        } finally {
            pose.popPose();
        }
    }

    private static void draw(DissolverField.Mesh mesh, RenderType type, PoseStack pose, MultiBufferSource buffers) {
        var out=buffers.getBuffer(type);
        var matrix=pose.last().pose();
        mesh.emit((x,y,z,c)->out.addVertex(matrix,x,y,z).setColor(c));
    }

    private static final class Layers extends RenderType {
        private Layers() {
            super("eotp_dissolver",DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.QUADS,256,false,false,()->{},()->{});
        }
        static final RenderType SOLID=layer(false), GLOW=layer(true);
        private static RenderType layer(boolean glow) {
            return create(glow?"eotp_dissolver_glow":"eotp_dissolver_core",DefaultVertexFormat.POSITION_COLOR,
                    VertexFormat.Mode.QUADS,65536,false,false,CompositeState.builder()
                        .setShaderState(POSITION_COLOR_SHADER).setCullState(NO_CULL)
                        .setDepthTestState(LEQUAL_DEPTH_TEST).setWriteMaskState(glow?COLOR_WRITE:COLOR_DEPTH_WRITE)
                        .setTransparencyState(glow?LIGHTNING_TRANSPARENCY:NO_TRANSPARENCY)
                        .createCompositeState(false));
        }
    }
}
