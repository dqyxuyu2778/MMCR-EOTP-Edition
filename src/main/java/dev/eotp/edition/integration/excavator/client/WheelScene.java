package dev.eotp.edition.integration.excavator.client;

import cn.howxu.mmcr.api.machine.BlockArray;
import cn.howxu.mmcr.api.machine.BlockRotator;
import cn.howxu.mmcr.api.recipe.helper.CraftingStatus;
import cn.howxu.mmcr.internal.block.MachineControllerBlock;
import cn.howxu.mmcr.internal.tile.MachineControllerBlockEntity;
import dev.eotp.core.EOTPCore;
import dev.eotp.core.integration.excavator.VeinExcavator;
import it.unimi.dsi.fastutil.longs.Long2CharMap;
import it.unimi.dsi.fastutil.longs.Long2CharOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/** The main thread publishes an immutable per-level membership map for chunk workers. */
@EventBusSubscriber(modid = "mmcr_extra", value = Dist.CLIENT)
public final class WheelScene {
    private static final Map<BlockPos, Wheel> WATCHED = new HashMap<>();
    private static volatile Long2CharMap members = new Long2CharOpenHashMap();
    private static boolean dirty;
    private WheelScene() {}

    static boolean matches(BlockAndTintGetter level, BlockPos pos, char code) {
        if (level instanceof Level world && world != Minecraft.getInstance().level) return false;
        return members.get(pos.asLong()) == code;
    }

    public static void watch(MachineControllerBlockEntity controller) {
        if (!(controller.getLevel() instanceof ClientLevel) || controller.isRemoved()) return;
        if (!Minecraft.getInstance().isSameThread()) {
            Minecraft.getInstance().execute(() -> watch(controller));
            return;
        }
        BlockPos at = controller.getBlockPos();
        var old = WATCHED.get(at);
        if (old == null || old.controller != controller) {
            WATCHED.put(at, new Wheel(controller));
            if (old != null) {
                old.mesh.release();
                dirty |= old.pattern != null;
            }
        }
    }

    public static void carry(MachineControllerBlockEntity controller, ResourceLocation block) {
        watch(controller);
        var wheel = WATCHED.get(controller.getBlockPos());
        if (wheel != null && wheel.controller == controller) wheel.load(block);
    }

    static Wheel get(BlockPos at) {
        return WATCHED.get(at);
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof ClientLevel level)) return;
        if (WATCHED.values().removeIf(w -> {
            if (w.controller.getLevel() != level) return false;
            w.mesh.release();
            return true;
        })) {
            members = new Long2CharOpenHashMap();
            dirty = !WATCHED.isEmpty();
        }
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || (WATCHED.isEmpty() && !dirty)) return;
        var it = WATCHED.values().iterator();
        while (it.hasNext()) {
            Wheel wheel = it.next();
            var be = wheel.controller;
            if (be.isRemoved() || be.getLevel() != level || !level.hasChunkAt(be.getBlockPos())
                    || level.getBlockEntity(be.getBlockPos()) != be) {
                it.remove();
                wheel.mesh.release();
                dirty |= wheel.pattern != null;
                continue;
            }
            var state = be.getBlockState();
            var view = be.runtimeSnapshot();
            var structure = view.structure();
            var machine = structure.configuredMachine();
            Direction facing = state.getOptionalValue(MachineControllerBlock.FACING).orElse(Direction.UP);
            BlockArray pattern = machine != null && structure.formed() && structure.structureAreaLoaded()
                    && state.getOptionalValue(MachineControllerBlock.FORMED).orElse(false) && facing.getAxis().isHorizontal() ? machine.pattern() : null;
            if (pattern != wheel.pattern || facing != wheel.facing) {
                wheel.bind(pattern, facing);
                dirty = true;
            }
            if (!mc.isPaused() && pattern != null) {
                var work = view.crafting();
                wheel.advance(work.status().getStatus() == CraftingStatus.Status.CRAFTING
                        && VeinExcavator.RECIPE.equals(work.recipeId()), work.totalTick());
            }
        }
        if (!dirty) return;
        var updated = new Long2CharOpenHashMap();
        for (var wheel : WATCHED.values()) updated.putAll(wheel.blocks);
        var previous = members;
        members = updated;
        dirty = false;
        var redraw = new LongOpenHashSet();
        diff(previous, updated, redraw);
        diff(updated, previous, redraw);
        for (long section : redraw) {
            mc.levelRenderer.setSectionDirty(SectionPos.x(section), SectionPos.y(section), SectionPos.z(section));
        }
    }

    private static void diff(Long2CharMap source, Long2CharMap other, LongOpenHashSet sections) {
        for (var item : source.long2CharEntrySet()) {
            long pos = item.getLongKey();
            if (item.getCharValue() != other.get(pos)) sections.add(SectionPos.blockToSection(pos));
        }
    }

    static final class Wheel {
        private final MachineControllerBlockEntity controller;
        final Long2CharMap blocks = new Long2CharOpenHashMap();
        final ExcavatorRenderer.Mesh mesh = new ExcavatorRenderer.Mesh();
        final ResourceLocation[] ores = new ResourceLocation[8];
        BlockArray pattern;
        Direction facing;
        private float angle;
        private float speed;

        Wheel(MachineControllerBlockEntity controller) { this.controller = controller; }

        void bind(BlockArray shape, Direction side) {
            mesh.release();
            pattern = shape;
            facing = side;
            blocks.clear();
            angle = speed = 0;
            java.util.Arrays.fill(ores, null);
            if (shape == null) return;
            // Use the real pattern symbols synchronized by MMCR. Never recolor by proximity.
            shape.forSymbols(ch -> "HLTRVGXF".indexOf(ch) >= 0, (offset, code) -> {
                var world = controller.getBlockPos().offset(BlockRotator.rotateSouthTo(offset, side));
                blocks.put(world.asLong(), code.charValue());
            });
        }

        float angle(float partial) { return angle + partial * speed; }

        void advance(boolean working, int ticks) {
            speed = working && ticks > 0 ? 45F / ticks : 0;
            if (speed == 0) return;
            angle = (angle + speed) % 360;
            for (int i = 0; i < 8; i++) {
                if (ores[i] != null && (i * 45F - angle + 360F) % 360F > 205F) {
                    ores[i] = null;
                    mesh.release();
                }
            }
        }

        void load(ResourceLocation block) {
            int bottom = (Math.round(angle / 45F) + 4) & 7;
            mesh.release();
            ores[bottom] = block.equals(ResourceLocation.withDefaultNamespace("air")) ? null : block;
        }
    }
}
