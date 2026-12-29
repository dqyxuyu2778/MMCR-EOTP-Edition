package dev.eotp.core.integration.meteor;

import cn.howxu.mmcr.api.machine.BlockRotator;
import cn.howxu.mmcr.publicapi.client.render.ControllerRenderContext;
import cn.howxu.mmcr.publicapi.client.render.ControllerRenderer;
import cn.howxu.mmcr.publicapi.event.RegisterControllerRenderersEvent;
import cn.howxu.mmcr.registry.ModBlockEntities;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** MMCR-native controller renderer. Only baked faces and transient buffer vertices, never falling entities. */
@EventBusSubscriber(modid = "mmcr_extra", value = Dist.CLIENT)
public final class MeteorProjection implements ControllerRenderer {
    private static final ResourceLocation MACHINE = ResourceLocation.parse(MeteorPlan.MACHINE);
    private static final ResourceLocation RECIPE = ResourceLocation.parse(MeteorPlan.Type.METEOR.recipe);
    private static final Map<BlockPos, Scene> SCENES = new HashMap<>();
    private static ClientLevel world;
    private static long clock;

    private static final class Scene {
        final MeteorFlight.Clip clip = new MeteorFlight.Clip();
        int facing;
        long serial;
        List<Piece> pieces;
    }
    private record Side(Direction direction, List<BakedQuad> faces) {}
    private record Piece(BlockPos offset, List<Side> sides) {}

    @SubscribeEvent public static void register(RegisterControllerRenderersEvent event) {
        if (ModBlockEntities.controllerMachineIds().contains(MACHINE) && !event.renderers().containsKey(MACHINE))
            event.register(MACHINE, new MeteorProjection());
    }

    static void accept(MeteorFrame frame) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null || !level.dimension().location().equals(frame.dimension())) return;
        if (world != level) reset(level);
        var scene = SCENES.computeIfAbsent(frame.controller(), key -> new Scene());
        if (!scene.clip.accept(frame.serial(), frame.sequence(), frame.tick(), frame.outer(), clock)) return;
        if (scene.serial != frame.serial() || scene.facing != frame.facing() || frame.tick() == MeteorFlight.CLEAR
                || scene.clip.landed()) scene.pieces = null;
        scene.serial = frame.serial();
        scene.facing = frame.facing();
    }

    private static void reset(ClientLevel level) {
        SCENES.clear();
        world = level;
        clock = 0;
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level != world) reset(mc.level);
        if (world == null || mc.isPaused()) return;
        ++clock;
        SCENES.values().removeIf(scene -> scene.clip.expired(clock));
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel level && level == world) reset(null);
    }

    @SubscribeEvent public static void chunk(ChunkEvent.Unload event) {
        if (!(event.getLevel() instanceof ClientLevel level) || level != world) return;
        ChunkPos chunk = event.getChunk().getPos();
        Minecraft.getInstance().execute(() -> {
            if (world == level) SCENES.keySet().removeIf(p -> chunk.x == p.getX() >> 4 && chunk.z == p.getZ() >> 4);
        });
    }

    @SubscribeEvent public static void leave(ClientPlayerNetworkEvent.LoggingOut event) { reset(null); }

    @SubscribeEvent public static void reload(RegisterClientReloadListenersEvent event) {
        // Discard all baked resource references. A subsequent self-contained frame restores a flight in progress.
        event.registerReloadListener((ResourceManagerReloadListener) manager -> reset(null));
    }

    @Override public int getViewDistance() { return 96; }
    @Override public boolean shouldRenderOffScreen() { return true; }

    @Override public void render(ControllerRenderContext c, PoseStack poses, MultiBufferSource buffers, int light, int overlay) {
        if (world == null || world != Minecraft.getInstance().level || !MACHINE.equals(c.machineId())
                || !c.structure().formed() || !c.structure().structureAreaLoaded()) return;
        Scene scene = SCENES.get(c.controllerPos());
        if (scene == null || !scene.clip.visible(clock) || !c.facing().getAxis().isHorizontal()
                || c.facing().get2DDataValue() != scene.facing) return;
        if (!scene.clip.landed() && c.crafting().recipeId() != null && !RECIPE.equals(c.crafting().recipeId())) return;
        var facing = c.facing();
        var base = c.controllerPos().relative(facing.getOpposite(), MeteorPlan.FRONT);
        if (!world.hasChunk(base.getX() >> 4, base.getZ() >> 4)) return;
        double tick = scene.clip.sample(clock, c.partialTick());
        double height = MeteorFlight.height(tick);
        poses.pushPose();
        try {
            poses.translate(base.getX() - c.controllerPos().getX(), 0, base.getZ() - c.controllerPos().getZ());
            if (!scene.clip.landed()) {
                if (scene.pieces == null) scene.pieces = mesh(scene.clip.copyShell(), facing);
                int sky = LevelRenderer.getLightColor(world, base.above((int) Math.round(height) + 5));
                var output = buffers.getBuffer(RenderType.entityCutout(InventoryMenu.BLOCK_ATLAS));
                for (Piece piece : scene.pieces) {
                    BlockPos off = piece.offset();
                    poses.pushPose();
                    try {
                        poses.translate(off.getX(), off.getY() + height, off.getZ());
                        for (var side : piece.sides()) {
                            float shade = world.getShade(side.direction(), true);
                            for (var q : side.faces())
                                output.putBulkData(poses.last(), q, shade, shade, shade, 1, sky, overlay);
                        }
                    } finally {
                        poses.popPose();
                    }
                }
            }
            poses.translate(.5, 0, .5);
            MeteorFlight.draw(tick, new Lights(buffers.getBuffer(RenderType.lightning()), poses.last().pose(), base));
        } finally {
            poses.popPose();
        }
    }

    // The two installed output models are cube_all. Build twelve directional lists once per visible order.
    private static List<Piece> mesh(byte[] shell, Direction facing) {
        var renderer = Minecraft.getInstance().getBlockRenderer();
        var table = new ArrayList<List<Side>>();
        for (String id : MeteorPlan.Type.METEOR.blocks) {
            var block = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(id)).orElse(null);
            if (block == null) return List.of();
            var state = block.defaultBlockState();
            var model = renderer.getBlockModel(state);
            var sides = new ArrayList<Side>();
            for (Direction local : Direction.values()) {
                var off = BlockRotator.rotateSouthTo(BlockPos.ZERO.relative(local), facing);
                var dir = Direction.fromDelta(off.getX(), off.getY(), off.getZ());
                if (dir == null) return List.of();
                var faces = model.getQuads(state, dir, RandomSource.create(42L), ModelData.EMPTY, null);
                if (faces.isEmpty()) {
                    faces = model.getQuads(state, null, RandomSource.create(42L), ModelData.EMPTY, null)
                            .stream().filter(q -> q.getDirection() == dir).toList();
                }
                sides.add(new Side(dir, List.copyOf(faces)));
            }
            table.add(sides);
        }
        var pieces = new ArrayList<Piece>();
        for (int i = 0; i < MeteorFlight.SURFACE.size(); ++i) {
            var cell = MeteorFlight.SURFACE.get(i);
            var point = cell.position();
            var offset = BlockRotator.rotateSouthTo(new BlockPos(point.x(), point.y(), point.z()), facing);
            var sides = new ArrayList<Side>();
            var all = table.get(MeteorFlight.kind(shell, i));
            for (int face = 0; face < 6; ++face) if ((cell.mask() & (1 << face)) != 0) sides.add(all.get(face));
            pieces.add(new Piece(offset, List.copyOf(sides)));
        }
        return List.copyOf(pieces);
    }

    /** Camera-facing ribbons with ordinary depth testing. No global state switches or separate framebuffers. */
    private static final class Lights implements MeteorFlight.Ink {
        final VertexConsumer out;
        final Matrix4f pose;
        final Vector3f left, up;
        final Vec3 eye;
        final double units;

        Lights(VertexConsumer out, Matrix4f pose, BlockPos base) {
            this.out = out;
            this.pose = pose;
            var mc = Minecraft.getInstance();
            var camera = mc.gameRenderer.getMainCamera();
            left = camera.getLeftVector();
            up = camera.getUpVector();
            eye = camera.getPosition().subtract(Vec3.atBottomCenterOf(base));
            units = 2 * Math.tan(Math.toRadians(mc.options.fov().get() * .5)) / Math.max(1, mc.getWindow().getHeight());
        }

        private double pixel(double x, double y, double z) {
            double d = eye.distanceToSqr(x, y, z);
            return Math.clamp(Math.sqrt(d) * units, .006, .07);
        }

        private void vertex(double x, double y, double z, int rgb, double alpha) {
            out.addVertex(pose, (float)x, (float)y, (float)z)
                    .setColor(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, (int)Math.round(Math.clamp(alpha, 0, 1) * 255));
        }

        @Override public void line(double x, double y, double z, double a, double b, double c,
                                   double width, int rgb, double alpha) {
            if (alpha <= 0) return;
            double dx = a - x, dy = b - y, dz = c - z;
            double vx = eye.x - x, vy = eye.y - y, vz = eye.z - z;
            double i = dy * vz - dz * vy, j = dz * vx - dx * vz, k = dx * vy - dy * vx;
            double length = Math.sqrt(i * i + j * j + k * k);
            if (length < 1e-7) return;
            double w = .5 * width * pixel(x, y, z) / length;
            i *= w; j *= w; k *= w;
            vertex(x - i, y - j, z - k, rgb, alpha);
            vertex(x + i, y + j, z + k, rgb, alpha);
            vertex(a + i, b + j, c + k, rgb, alpha);
            vertex(a - i, b - j, c - k, rgb, alpha);
        }

        @Override public void spark(double x, double y, double z, double size, double alpha, boolean warm) {
            double r = Math.max(size, pixel(x, y, z));
            square(x,y,z,r,warm ? 0xffd9a2 : 0x7ddeff, alpha * .18);
            square(x,y,z,r * .5,warm ? 0xffe8bc : 0xd2feff, alpha);
        }

        private void square(double x, double y, double z, double r, int rgb, double alpha) {
            for (int i = 0; i < 4; ++i) {
                double h = (i == 0 || i == 3) ? -r : r;
                double v = i < 2 ? -r : r;
                vertex(x + left.x * h + up.x * v, y + left.y * h + up.y * v,
                        z + left.z * h + up.z * v, rgb, alpha);
            }
        }
    }
}
