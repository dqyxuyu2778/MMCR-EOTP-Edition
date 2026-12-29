package dev.eotp.edition.integration.crystals.client;

import cn.howxu.mmcr.publicapi.client.render.ControllerRenderContext;
import cn.howxu.mmcr.publicapi.client.render.ControllerRenderer;
import cn.howxu.mmcr.publicapi.event.RegisterControllerRenderersEvent;
import cn.howxu.mmcr.registry.ModBlockEntities;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.eotp.core.EOTPCore;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.IEventBus;

/** One MMCR controller renderer. No particle spawns, network channel, world hooks or terrain writes. */
public final class GemFabricatorRenderer implements ControllerRenderer {
    private static final ResourceLocation MACHINE = ResourceLocation.parse("kubejs:gem_fabricator");
    // Weak keys distinguish a reloaded controller, a new dimension and a replacement at the same position.
    // A clock stores only numbers, never the level, block entity or render context.
    private final Map<BlockEntity, Playback> clocks = new WeakHashMap<>();

    public static void register(IEventBus bus) {
        bus.addListener((RegisterControllerRenderersEvent event) -> {
            if (ModBlockEntities.controllerMachineIds().contains(MACHINE))
                event.register(MACHINE, new GemFabricatorRenderer());
        });
    }

    @Override public int getViewDistance() { return 48; }
    @Override public boolean shouldRenderOffScreen() { return true; }

    // Match the actual MMCR recipe, not the output, pool prefix, former ingredients or block ACTIVE flag.
    static int effect(ControllerRenderContext context, ControllerRenderContext.CraftingView run) {
        var structure = context.structure();
        Direction front = context.facing();
        if (!MACHINE.equals(context.machineId()) || front == null || !front.getAxis().isHorizontal()
                || !structure.formed() || !structure.structureAreaLoaded()
                || run.status() != ControllerRenderContext.Status.CRAFTING || run.failure() != null
                || run.tick() < 0 || run.tick() >= run.totalTick()) return -1;
        ResourceLocation id = run.recipeId();
        if (id == null || !"kubejs".equals(id.getNamespace())) return -1;
        return switch (id.getPath()) {
            case "gem_fabricator/amethyst" -> 0;
            case "gem_fabricator/crystevia/ruby" -> 1;
            case "gem_fabricator/crystevia/sapphire" -> 2;
            case "gem_fabricator/crystevia/emerald" -> 3;
            case "gem_fabricator/crystevia/diamond" -> 4;
            case "gem_fabricator/crystevia/flight" -> 5;
            case "gem_fabricator/crystevia/terror" -> 6;
            case "gem_fabricator/crystevia/range" -> 7;
            case "gem_fabricator/crystevia/strength" -> 8;
            case "gem_fabricator/crystevia/resistance" -> 9;
            case "gem_fabricator/crystevia/speed" -> 10;
            case "gem_fabricator/certus_quartz" -> 11;
            default -> -1;
        };
    }

    static BlockPos center(BlockPos base, Direction front, Predicate<BlockPos> loadedColumn) {
        // Keep support for the two front conventions. Require the physical source-gem column.
        BlockPos rear = base.relative(front.getOpposite(), 2).above(2);
        if (loadedColumn.test(rear)) return rear;
        BlockPos other = base.relative(front, 2).above(2);
        return loadedColumn.test(other) ? other : null;
    }

    private static LevelChunk loaded(ClientLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ()));
    }

    private static boolean sourceColumn(ClientLevel level, BlockPos pos) {
        var chunk = loaded(level, pos);
        return chunk != null && GemCasingModel.isCore(chunk.getBlockState(pos))
                && GemCasingModel.isCore(chunk.getBlockState(pos.below(2)))
                && GemCasingModel.isCore(chunk.getBlockState(pos.above(2)));
    }

    static final class Playback {
        private int index = -1, progress, duration;
        private long updated;

        /** MMCR can publish a state change without publishing a new counter on every frame.
         *  Interpolate between observed counters and stop at the end. Never wrap a stale snapshot. */
        double sample(int effect, int tick, int total, long now, float partial) {
            if (index != effect || progress != tick || duration != total || now < updated) {
                index = effect;
                progress = tick;
                duration = total;
                updated = now;
            }
            double fraction = Float.isFinite(partial) ? Math.clamp(partial, 0f, 1f) : 0;
            return Math.min(total, tick + (double) (now - updated) + fraction);
        }
    }

    @Override public void render(ControllerRenderContext context, PoseStack pose, MultiBufferSource buffers,
                                 int light, int overlay) {
        var run = context.crafting();
        int index = effect(context, run);
        if (index < 0 && clocks.isEmpty()) return;
        var level = Minecraft.getInstance().level;
        BlockPos base = context.controllerPos();
        if (level == null) return;
        var chunk = loaded(level, base);
        if (chunk == null) return;
        BlockEntity controller = chunk.getBlockEntity(base, LevelChunk.EntityCreationType.CHECK);
        if (controller == null || controller.isRemoved()) return;
        if (index < 0) {
            clocks.remove(controller);
            return;
        }
        BlockPos anchor = center(base, context.facing(), pos -> sourceColumn(level, pos));
        if (anchor == null) {
            clocks.remove(controller);
            return;
        }
        var clock = clocks.computeIfAbsent(controller, ignored -> new Playback());
        double tick = clock.sample(index, run.tick(), run.totalTick(), level.getGameTime(), context.partialTick());
        if (tick <= 0 || tick >= run.totalTick()) return;
        draw(pose, buffers.getBuffer(Layer.LIGHT), base, anchor, index, tick, run.totalTick());
    }

    // A translucent, depth-tested two-sided pass over the real opaque gem. Omit the outline pass.
    private static final class Layer {
        static final RenderType LIGHT = RenderType.entityTranslucentEmissive(
                EOTPCore.id("textures/effect/convergence_v8/white.png"), false);
    }

    static void draw(PoseStack pose, VertexConsumer out, BlockPos base, BlockPos anchor,
                     int index, double tick, int total) {
        pose.pushPose();
        try {
            pose.translate(anchor.getX() - base.getX() + .5, anchor.getY() - base.getY() + .5,
                    anchor.getZ() - base.getZ() + .5);
            var matrix = pose.last().pose();
            GemFabricatorMotion.draw((x, y, z, argb) -> out.addVertex(matrix, (float) x, (float) y, (float) z)
                    .setColor(argb).setUv(.5f, .5f).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0), index, tick, total);
        } finally {
            pose.popPose();
        }
    }
}
