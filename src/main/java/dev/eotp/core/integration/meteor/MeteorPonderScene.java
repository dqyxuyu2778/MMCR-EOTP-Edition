package dev.eotp.core.integration.meteor;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import net.createmod.ponder.api.level.PonderLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;

/**
 * Client only. Call after the Ponder mod check. All parts share the caller's depth buffer.
 * Only detached position/UV arrays survive a bake. No reference to a Ponder world or baked model is saved.
 */
final class MeteorPonderScene {
    private static final ResourceLocation STONE = ResourceLocation.withDefaultNamespace("block/stone");
    private static final Direction[] FRONT = {Direction.UP, Direction.SOUTH, Direction.EAST};
    private static WeakReference<Level> owner = new WeakReference<>(null);
    private static WeakReference<TextureAtlasSprite> atlas = new WeakReference<>(null);
    private static Mesh ring, meteor, aether;
    private static int shown = -1;

    private MeteorPonderScene() {}

    static boolean draw(GuiGraphics gui, int x, int y, MeteorPlan.Type type, int revealMask, long millis) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null) return false;
        var sprite = mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(STONE);
        if (owner.get() != level || atlas.get() != sprite) {
            owner = new WeakReference<>(level);
            atlas = new WeakReference<>(sprite);
            ring = meteor = aether = null;
            shown = -1;
        }
        if (ring == null) ring = new Stage(level).bake(null, 0);
        int mask = revealMask & 7;
        Mesh ball;
        if (type == MeteorPlan.Type.AETHER) {
            if (shown != mask || aether == null) {
                aether = new Stage(level).bake(type, mask);
                shown = mask;
            }
            ball = aether;
        } else {
            if (meteor == null) meteor = new Stage(level).bake(type, 0);
            ball = meteor;
        }
        if (ring.empty() || ball.empty()) return false;

        var frame = MeteorDiorama.Frame.at(millis);
        var poses = gui.pose();
        gui.flush();
        poses.pushPose();
        try {
            poses.translate(x, y, 0);
            poses.pushPose();
            try {
                poses.translate(MeteorDiorama.WIDTH / 2., frame.ground(), 68);
                poses.scale((float)frame.scale(), (float)frame.scale(), 1);
                poses.mulPose(Axis.XP.rotation((float)-MeteorDiorama.PITCH));
                poses.mulPose(Axis.YP.rotation((float)-MeteorDiorama.YAW));
                poses.scale(1, -1, 1);
                var buffer = gui.bufferSource().getBuffer(RenderType.text(InventoryMenu.BLOCK_ATLAS));
                ring.emit(poses.last().pose(), buffer);
                if (frame.size() > .0001) {
                    float s = (float)frame.size();
                    poses.translate(0, frame.lift() + MeteorDiorama.PIVOT * (1 - s), 0);
                    poses.scale(s, s, s);
                    ball.emit(poses.last().pose(), buffer);
                }
            } finally {
                poses.popPose();
            }
            gui.flush();
            var lines = gui.bufferSource().getBuffer(RenderType.gui());
            var view = poses.last().pose();
            MeteorFlight.draw(frame.tick(), new MeteorDiorama.Lights(frame) {
                @Override void point(double x, double y, double z, int argb) {
                    lines.addVertex(view, (float)x, (float)y, (float)z).setColor(argb);
                }
            });
            gui.flush();
        } finally {
            poses.popPose();
        }
        return true;
    }

    /** A populated, read-only Ponder level for model data and neighbour-dependent face culling. */
    private static final class Stage extends PonderLevel implements MeteorDiorama.Cells {
        private static final int R = MeteorPlan.FRONT, SIDE = 2 * R + 1, HEIGHT = MeteorPlan.RADIUS * 2 + 1;
        private final BlockState[] cells = new BlockState[SIDE * SIDE * HEIGHT];
        private final Map<String, BlockState> palette = new HashMap<>();
        private boolean missing;

        Stage(Level source) { super(BlockPos.ZERO, source); }

        @Override public void add(int x, int y, int z, String id) {
            BlockState state = palette.computeIfAbsent(id, key -> BuiltInRegistries.BLOCK
                    .getOptional(ResourceLocation.parse(key)).orElse(Blocks.AIR).defaultBlockState());
            missing |= state.isAir();
            cells[(y * SIDE + z + R) * SIDE + x + R] = state;
        }

        @Override public BlockState getBlockState(BlockPos pos) {
            int x = pos.getX() + R, y = pos.getY(), z = pos.getZ() + R;
            if (cells == null || x < 0 || x >= SIDE || z < 0 || z >= SIDE || y < 0 || y >= HEIGHT)
                return Blocks.AIR.defaultBlockState();
            var state = cells[(y * SIDE + z) * SIDE + x];
            return state != null ? state : Blocks.AIR.defaultBlockState();
        }
        @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }

        Mesh bake(MeteorPlan.Type type, int mask) {
            if (type == null) MeteorDiorama.ring(this);
            else MeteorDiorama.sphere(type, mask, this);
            if (missing) return Mesh.EMPTY;
            var renderer = Minecraft.getInstance().getBlockRenderer();
            var random = RandomSource.create(42L);
            var pos = new BlockPos.MutableBlockPos();
            var neighbor = new BlockPos.MutableBlockPos();
            var mesh = new Mesh(type == null ? 1024 : 320);
            for (int i = 0; i < cells.length; i++) {
                var state = cells[i];
                if (state == null) continue;
                pos.set(i % SIDE - R, i / (SIDE * SIDE), i / SIDE % SIDE - R);
                int visible = 0;
                for (var face : FRONT) {
                    neighbor.setWithOffset(pos, face);
                    if (Block.shouldRenderFace(state, this, pos, face, neighbor)) visible |= 1 << face.ordinal();
                }
                if (visible == 0) continue;
                var model = renderer.getBlockModel(state);
                var data = model.getModelData(this, pos, state, ModelData.EMPTY);
                long seed = state.getSeed(pos);
                for (var face : FRONT) {
                    if ((visible & (1 << face.ordinal())) == 0) continue;
                    random.setSeed(seed);
                    for (var quad : model.getQuads(state, face, random, data, null)) mesh.add(pos, quad);
                }
                random.setSeed(seed);
                for (var quad : model.getQuads(state, null, random, data, null)) {
                    if ((visible & (1 << quad.getDirection().ordinal())) != 0) mesh.add(pos, quad);
                }
            }
            return mesh;
        }
    }

    /** Current palette uses untinted cube_all models. Keep original UVs and directional lighting. */
    private static final class Mesh {
        static final Mesh EMPTY = new Mesh(0);
        private float[] vertices;
        private int used;
        Mesh(int quads) { vertices = new float[quads * 24]; }
        boolean empty() { return used == 0; }

        void add(BlockPos pos, BakedQuad face) {
            if (used + 24 > vertices.length) vertices = Arrays.copyOf(vertices, Math.max(24, vertices.length * 2));
            int[] data = face.getVertices();
            int shade = switch (face.getDirection()) {
                case UP -> 255;
                case SOUTH -> 218;
                default -> 166;
            };
            for (int i = 0; i < 4; ++i) {
                int p = i * (data.length / 4);
                vertices[used++] = pos.getX() - .5f + Float.intBitsToFloat(data[p]);
                vertices[used++] = pos.getY() + Float.intBitsToFloat(data[p+1]);
                vertices[used++] = pos.getZ() - .5f + Float.intBitsToFloat(data[p+2]);
                vertices[used++] = Float.intBitsToFloat(data[p+4]);
                vertices[used++] = Float.intBitsToFloat(data[p+5]);
                vertices[used++] = shade;
            }
        }

        void emit(Matrix4f pose, VertexConsumer out) {
            for (int p = 0; p < used; p += 6) {
                int shade = (int)vertices[p+5];
                out.addVertex(pose, vertices[p], vertices[p+1], vertices[p+2])
                        .setColor(shade, shade, shade, 255)
                        .setUv(vertices[p+3], vertices[p+4]).setLight(LightTexture.FULL_BRIGHT);
            }
        }
    }
}
