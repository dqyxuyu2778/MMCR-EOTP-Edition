package dev.eotp.core.integration.meteor;

import cn.howxu.mmcr.api.recipe.ActiveMachineRecipe;
import cn.howxu.mmcr.internal.block.MachineControllerBlock;
import cn.howxu.mmcr.internal.runtime.CraftingRuntime;
import cn.howxu.mmcr.internal.tile.MachineControllerBlockEntity;
import com.mojang.logging.LogUtils;
import dev.eotp.core.integration.meteor.MeteorPlan.Pos;
import dev.eotp.core.integration.meteor.MeteorPlan.Site;
import dev.eotp.core.integration.meteor.MeteorPlan.Type;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Read-only observer. No inventory, block, RNG, timer or active recipe write paths. */
@EventBusSubscriber(modid = "mmcr_extra")
public final class MeteorWatch {
    // Runtime identity is native (CraftingRuntime has no value equality). A watch must
    // never keep the runtime alive via its controller, level, active order or connections.
    private static final Map<CraftingRuntime, MeteorWatch> LIVE = new WeakHashMap<>();
    private static final byte[] NONE = {};
    private static long ids;
    private final WeakReference<ServerLevel> level;
    private final BlockPos at;
    private final ChunkPos chunk;
    private final Direction facing;
    private final WeakReference<ActiveMachineRecipe> order;
    private final Site site;
    private final long serial;
    private long sequence;
    private final Viewers<ServerGamePacketListenerImpl> viewers = new Viewers<>();
    private byte[] bits;
    private int previous = -1;
    private boolean confirmed;

    private MeteorWatch(ServerLevel level, MachineControllerBlockEntity be, ActiveMachineRecipe order, Direction facing) {
        this.level = new WeakReference<>(level);
        this.at = be.getBlockPos().immutable();
        this.chunk = new ChunkPos(at);
        this.facing = facing;
        this.order = new WeakReference<>(order);
        this.site = new Site(level.dimension().location().toString(), new Pos(at.getX(), at.getY(), at.getZ()),
                facing.getStepX(), facing.getStepZ(), Type.METEOR);
        this.serial = ++ids;
    }

    public static void watch(CraftingRuntime runtime) {
        try {
            var c = runtime.controller();
            var order = runtime.activeRecipe();
            if (order == null || order.getRecipe() == null
                    || MeteorLanding.type(order.getRecipe().id()) != Type.METEOR
                    || !MeteorLanding.owns(c, order) || order.getTotalTick() != MeteorFlight.END
                    || !(c.getLevel() instanceof ServerLevel world) || !world.getServer().isSameThread()) return;
            var old = LIVE.get(runtime);
            if (old != null && old.order.get() == order) return;
            var state = c.getBlockState();
            if (!state.hasProperty(MachineControllerBlock.FACING)) return;
            Direction facing = state.getValue(MachineControllerBlock.FACING);
            if (!facing.getAxis().isHorizontal()) return;
            if (old != null) old.stop();
            LIVE.put(runtime, new MeteorWatch(world, c, order, facing));
        } catch (RuntimeException ex) {
            LogUtils.getLogger().warn("Could not observe a meteor visual", ex);
        }
    }

    /** Called after the existing settlement returns true. A blocked attempt never produces impact light. */
    public static void completed(CraftingRuntime runtime, ActiveMachineRecipe order) {
        var watch = LIVE.get(runtime);
        if (watch != null && watch.order.get() == order) watch.confirmed = true;
    }

    @SubscribeEvent public static void update(ServerTickEvent.Post event) {
        if (LIVE.isEmpty()) return;
        var iter = LIVE.entrySet().iterator();
        while (iter.hasNext()) {
            var entry = iter.next();
            var track = entry.getValue();
            try {
                var world = track.level.get();
                if (world != null && world.getServer() == event.getServer() && track.tick(entry.getKey(), world)) continue;
            } catch (RuntimeException failure) {
                LogUtils.getLogger().warn("Dropping a meteor projection at {}", track.at, failure);
            }
            iter.remove();
        }
    }

    private boolean tick(CraftingRuntime runtime, ServerLevel level) {
        var controller = runtime.controller();
        // A Level lookup at the FULL -> unloaded boundary can refresh an UNKNOWN
        // ticket every tick. The observer only needs the already resident identity.
        var resident = level.getChunkSource().getChunkNow(chunk.x, chunk.z);
        if (resident == null || controller.isRemoved() || controller.getLevel() != level
                || resident.getBlockEntities().get(at) != controller || !controller.getBlockState().hasProperty(MachineControllerBlock.FACING)
                || controller.getBlockState().getValue(MachineControllerBlock.FACING) != facing) {
            confirmed = false;
            stop();
            return false;
        }
        var order = runtime.activeRecipe();
        if (confirmed || order == null || order != this.order.get()) {
            stop();
            return false;
        }
        // This method includes MMCR's timer-only fast path. ActiveMachineRecipe.getTick alone does not.
        int progress = runtime.tickCount();
        if (progress < MeteorFlight.LEAD || progress >= MeteorFlight.END || runtime.finishPending()
                || controller.isRedstonePaused() || runtime.failure() != null || !runtime.snapshot().status().isCrafting()
                || !controller.getBlockState().getValue(MachineControllerBlock.FORMED)) {
            if (!viewers.isEmpty()) send(MeteorFlight.CLEAR, NONE);
            previous = -1;
            return true;
        }
        if (bits == null) {
            var frozen = MeteorPlan.restore(site, order.getDataCompound().getByteArray("eotpMeteorBatch"));
            if (frozen == null || frozen.paid()) return false;
            bits = MeteorFlight.shell(frozen.plan());
        }
        send(progress, bits);
        previous = progress;
        return true;
    }

    private void stop() {
        if (!viewers.isEmpty()) send(confirmed ? MeteorFlight.END : MeteorFlight.CLEAR, NONE);
    }

    // A mark per observation pass avoids constructing a set and copying all entries
    // every tick. Re-entering the tracking range must still send a frame immediately.
    static final class Viewers<T> {
        private final Map<T, Boolean> marks = new WeakHashMap<>();
        private boolean mark;

        boolean observe(T viewer) { return marks.put(viewer, mark) != null; }
        boolean contains(T viewer) { return marks.containsKey(viewer); }
        boolean isEmpty() { return marks.isEmpty(); }
        void finish(boolean moving) {
            if (!moving) {
                marks.clear();
                return;
            }
            if (!marks.isEmpty()) marks.values().removeIf(seen -> seen != mark);
            mark = !mark;
        }
    }

    private void send(int tick, byte[] shell) {
        var level = this.level.get();
        if (level == null) return;
        boolean moving = tick >= MeteorFlight.LEAD && tick < MeteorFlight.END;
        MeteorFrame packet = null;
        for (var player : level.getChunkSource().chunkMap.getPlayers(chunk, false)) {
            var connection = player.connection;
            if (!NetworkRegistry.hasChannel(connection, MeteorFrame.TYPE.id())) continue;
            if (moving) {
                if (!MeteorFlight.needsFrame(previous, tick, viewers.observe(connection))) continue;
            } else if (!viewers.contains(connection)) continue;
            if (packet == null) packet = new MeteorFrame(level.dimension().location(), at,
                    facing.get2DDataValue(), serial, ++sequence, tick, shell);
            PacketDistributor.sendToPlayer(player, packet);
        }
        viewers.finish(moving);
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) LIVE.values().removeIf(track -> track.level.get() == level);
    }

    @SubscribeEvent public static void stop(ServerStoppedEvent event) {
        LIVE.clear();
    }
}
