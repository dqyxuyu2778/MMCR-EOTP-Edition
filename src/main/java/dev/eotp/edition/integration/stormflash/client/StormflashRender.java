package dev.eotp.edition.integration.stormflash.client;

import cn.howxu.mmcr.publicapi.client.render.ControllerRenderContext;
import cn.howxu.mmcr.publicapi.client.render.ControllerRenderer;
import cn.howxu.mmcr.publicapi.event.RegisterControllerRenderersEvent;
import cn.howxu.mmcr.registry.ModBlockEntities;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.eotp.core.EOTPCore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/** Only the 12 exposed side faces of a powered ring change. No ticks, packets or world edits. */
@EventBusSubscriber(modid = "mmcr_extra", value = Dist.CLIENT)
public final class StormflashRender implements ControllerRenderer {
    private static final ResourceLocation ACTIVE = loc("block/stormflash_coil_active");
    private static final ResourceLocation COIL = loc("stormflash_coil");
    private static final Direction[] SIDES = {Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST};
    private static final float PUSH = 1.5015F;
    private final int layers;

    private StormflashRender(int layers) { this.layers = layers; }
    private static ResourceLocation loc(String name) { return ResourceLocation.fromNamespaceAndPath("kubejs", name); }

    @SubscribeEvent
    public static void register(RegisterControllerRenderersEvent event) {
        var machines = ModBlockEntities.controllerMachineIds();
        for (String name : new String[]{"stormflash_electric_furnace", "stormflash_electric_blast_furnace", "stormflash_electric_altar"}) {
            ResourceLocation id = loc(name);
            if (machines.contains(id)) {
                event.register(id, new StormflashRender(name.equals("stormflash_electric_blast_furnace") ? 2 : 1));
            }
        }
    }

    @Override public int getViewDistance() { return 48; }
    @Override public boolean shouldRenderOffScreen() { return true; }

    @Override
    public void render(ControllerRenderContext c, PoseStack matrices, MultiBufferSource buffers, int light, int overlay) {
        var state = c.crafting();
        if (!c.structure().formed() || !c.structure().structureAreaLoaded()
                || state.status() != ControllerRenderContext.Status.CRAFTING || state.totalTick() < 1
                || state.recipeId() == null || c.facing() == null || !c.facing().getAxis().isHorizontal()) return;
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null) return;
        Direction back = c.facing().getOpposite();
        // The controller is directly below the middle of the near edge.
        // Use the coil ring itself so a flat roof and arbitrary top ports work.
        var front = c.controllerPos().above();
        var coil = BuiltInRegistries.BLOCK.getOptional(COIL).orElse(null);
        if (coil == null || !coilAt(level, front, coil)) return;
        if (!matchesRing(level, front, back, coil)) {
            back = c.facing();
            if (!matchesRing(level, front, back, coil)) return;
        }
        var atlas = mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS);
        // A direct block/ asset is included by the vanilla block atlas. Read on demand for resource reloads.
        var sprite = atlas.apply(ACTIVE);
        if (!sprite.contents().name().equals(ACTIVE)) return;
        var vertices = buffers.getBuffer(RenderType.entityCutout(InventoryMenu.BLOCK_ATLAS));
        float cx = .5F + back.getStepX(), cz = .5F + back.getStepZ();
        var pose = matrices.last();
        for (Direction n : SIDES) {
            int nx = n.getStepX(), nz = n.getStepZ();
            for (int layer = 1; layer <= layers; layer++) {
                for (int i = 0; i < 3; i++) {
                    float left = i - 1.5F;
                    float x = cx + nx * PUSH + nz * left;
                    float z = cz + nz * PUSH - nx * left;
                    face(vertices, pose, sprite, x, layer, z, nx, nz, overlay);
                }
            }
        }
    }

    private static boolean matchesRing(ClientLevel level, BlockPos front, Direction inward, Block coil) {
        BlockPos center = front.relative(inward);
        return coilAt(level, center.relative(inward), coil)
                && coilAt(level, center.relative(inward.getClockWise()), coil)
                && coilAt(level, center.relative(inward.getCounterClockWise()), coil);
    }

    private static boolean coilAt(ClientLevel level, BlockPos pos, Block coil) {
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk != null && chunk.getBlockState(pos).is(coil);
    }

    private static void face(VertexConsumer out, PoseStack.Pose p, TextureAtlasSprite s,
                             float x, float y, float z, int nx, int nz, int overlay) {
        float u0 = s.getU0(), u1 = s.getU1(), v0 = s.getV0(), v1 = s.getV1();
        vertex(out,p,x,   y,   z,   u0,v1,nx,nz,overlay);
        vertex(out,p,x+nz,y,   z-nx,u1,v1,nx,nz,overlay);
        vertex(out,p,x+nz,y+1, z-nx,u1,v0,nx,nz,overlay);
        vertex(out,p,x,   y+1, z,   u0,v0,nx,nz,overlay);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z,
                               float u, float v, int nx, int nz, int overlay) {
        out.addVertex(pose.pose(), x, y, z).setColor(-1).setUv(u, v).setOverlay(overlay)
                .setLight(LightTexture.FULL_BRIGHT).setNormal(pose, nx, 0, nz);
    }
}
