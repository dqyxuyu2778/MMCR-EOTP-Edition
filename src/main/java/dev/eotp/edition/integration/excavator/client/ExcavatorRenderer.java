package dev.eotp.edition.integration.excavator.client;

import blusunrize.immersiveengineering.api.ApiUtils;
import blusunrize.immersiveengineering.api.client.IVertexBufferHolder;
import blusunrize.immersiveengineering.api.client.ieobj.IEOBJCallbacks;
import blusunrize.immersiveengineering.api.utils.client.ModelDataUtils;
import blusunrize.immersiveengineering.client.models.obj.callback.block.BucketWheelCallbacks;
import blusunrize.immersiveengineering.client.render.tile.BucketWheelRenderer;
import cn.howxu.mmcr.api.machine.BlockRotator;
import cn.howxu.mmcr.publicapi.client.render.ControllerRenderContext;
import cn.howxu.mmcr.publicapi.client.render.ControllerRenderer;
import cn.howxu.mmcr.publicapi.event.RegisterControllerRenderersEvent;
import cn.howxu.mmcr.registry.ModBlockEntities;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.eotp.core.EOTPCore;
import dev.eotp.core.integration.excavator.VeinExcavator;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.model.data.ModelData;

/** Reuses IE's baked OBJ, its individual dig0..dig7 groups and the native vertex buffer path. */
public final class ExcavatorRenderer implements ControllerRenderer {
    private static final ResourceLocation NAGA = EOTPCore.id("block/vein_excavator/bucket_wheel_naga");
    private static final ResourceLocation STEEL = ResourceLocation.parse("immersiveengineering:block/multiblocks/bucket_wheel");
    private static final BlockPos[] BACKS = {new BlockPos(-5, -1, -1), new BlockPos(-5, 2, -1), new BlockPos(-2, 2, -1)};

    public static void register(RegisterControllerRenderersEvent event) {
        if (ModBlockEntities.controllerMachineIds().contains(VeinExcavator.MACHINE)) {
            event.register(VeinExcavator.MACHINE, new ExcavatorRenderer());
        }
    }
    @Override public int getViewDistance() { return 96; }
    @Override public boolean shouldRenderOffScreen() { return true; }

    @Override public void render(ControllerRenderContext c, PoseStack poses, MultiBufferSource buffers, int light, int overlay) {
        if (!c.structure().formed() || !c.structure().structureAreaLoaded()) return;
        var wheel = WheelScene.get(c.controllerPos());
        var facing = c.facing();
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (wheel == null || wheel.pattern == null || wheel.facing != facing || level == null || BucketWheelRenderer.WHEEL == null) return;
        var sprite = mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(NAGA);
        var model = BucketWheelRenderer.WHEEL.get();
        if (!sprite.contents().name().equals(NAGA) || model == null) return;
        var axle = BlockRotator.rotateSouthTo(VeinExcavator.AXLE, facing);
        BlockPos center = c.controllerPos().offset(axle);
        if (!level.hasChunkAt(center)) return;
        int wheelLight = LevelRenderer.getLightColor(level, center.relative(facing));
        coverBacks(c.controllerPos(), facing, poses, buffers, overlay);
        poses.pushPose();
        try {
            poses.translate(axle.getX() + 0.5, axle.getY() + 0.5, axle.getZ() + 0.5);
            // In the south-facing review the original OBJ (x,y,z) becomes (-z,y,x).
            poses.mulPose(Axis.YP.rotationDegrees(yaw(facing)));
            poses.mulPose(Axis.ZP.rotationDegrees(wheel.angle(c.partialTick())));
            poses.mulPose(Axis.YP.rotationDegrees(-90));
            poses.translate(-0.5, -0.5, -0.5);
            wheel.mesh.get(model, sprite, wheel.ores).render(RenderType.solid(), wheelLight, overlay, buffers, poses, false);
        } finally {
            poses.popPose();
        }
    }

    static int yaw(Direction facing) {
        return switch (facing) {
            case WEST -> -90;
            case NORTH -> 180;
            case EAST -> 90;
            default -> 0;
        };
    }

    // Three full steel blocks in the build pattern would cull the support faces behind the
    // moving wheel. Restore just those faces, with the same baked skin and light as the frame.
    private static void coverBacks(BlockPos controller, Direction facing, PoseStack poses, MultiBufferSource buffers, int overlay) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        for (var delta : BACKS) {
            var offset = BlockRotator.rotateSouthTo(delta, facing);
            var pos = controller.offset(offset);
            if (!level.hasChunkAt(pos)) continue;
            var state = level.getBlockState(pos);
            var front = pos.relative(facing);
            if (!level.getBlockState(front).isSolidRender(level, front)) continue;
            var model = mc.getBlockRenderer().getBlockModel(state);
            var data = model.getModelData(level, pos, state, ModelData.EMPTY);
            int light = LevelRenderer.getLightColor(level, front.relative(facing));
            var faces = model.getQuads(state, facing, RandomSource.create(state.getSeed(pos)), data, null);
            poses.pushPose();
            try {
                poses.translate(offset.getX(), offset.getY(), offset.getZ());
                var out = buffers.getBuffer(RenderType.entityCutout(InventoryMenu.BLOCK_ATLAS));
                for (var face : faces) out.putBulkData(poses.last(), face, 1, 1, 1, 1, light, overlay);
            } finally {
                poses.popPose();
            }
        }
    }

    static final class Mesh {
        private BakedModel model;
        private TextureAtlasSprite sheet;
        private IVertexBufferHolder buffer;

        void release() {
            if (buffer != null) buffer.reset();
            buffer = null;
            model = null;
            sheet = null;
        }

        IVertexBufferHolder get(BakedModel wheel, TextureAtlasSprite naga, ResourceLocation[] loads) {
            if (buffer != null && model == wheel && sheet == naga) return buffer;
            release();
            var mc = Minecraft.getInstance();
            var skins = new HashMap<String, TextureAtlasSprite>();
            skins.put("bucketWheel", naga);
            for (int i = 0; i < loads.length; i++) {
                if (loads[i] == null) continue;
                var block = BuiltInRegistries.BLOCK.getOptional(loads[i]).orElse(Blocks.COBBLESTONE);
                var model = mc.getBlockRenderer().getBlockModel(block.defaultBlockState());
                skins.put("dig" + i, model.getParticleIcon(ModelData.EMPTY));
            }
            var key = new BucketWheelCallbacks.Key(Map.copyOf(skins));
            ModelData data = ModelDataUtils.single(IEOBJCallbacks.getModelProperty(BucketWheelCallbacks.INSTANCE), key);
            buffer = IVertexBufferHolder.create(() -> wheel.getQuads(null, null, ApiUtils.RANDOM_SOURCE, data, RenderType.solid())
                    .stream().map(q -> q.getSprite().contents().name().equals(STEEL) ? ExcavatorSkin.reskin(q, naga) : q).toList());
            model = wheel;
            sheet = naga;
            return buffer;
        }
    }
}
