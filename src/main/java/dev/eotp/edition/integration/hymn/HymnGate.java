package dev.eotp.edition.integration.hymn;

import cn.howxu.mmcr.internal.tile.MachineControllerBlockEntity;
import dev.eotp.core.EOTPCore;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid="mmcr_extra")
public final class HymnGate {
    static final ResourceLocation MACHINE=ResourceLocation.parse("kubejs:hymn_drive");
    static final ResourceLocation RECIPE=ResourceLocation.parse("kubejs:hymn_drive/twilight");
    static final ResourceLocation DEST=ResourceLocation.parse("twilightforest:twilight_forest");
    public static final ResourceLocation MACHINE_VOID_RECIPE=ResourceLocation.parse("kubejs:hymn_drive/machine_void");
    static final ResourceLocation MACHINE_VOID=ResourceLocation.parse("kubejs:machine_void");
    public static final ResourceLocation AURORIAN_RECIPE=ResourceLocation.parse("kubejs:hymn_drive/aurorian");
    private static final ResourceLocation AURORIAN=ResourceLocation.parse("theaurorian:the_aurorian");
    static ResourceLocation destination(ResourceLocation recipe){
        if(RECIPE.equals(recipe))return DEST;
        if(MACHINE_VOID_RECIPE.equals(recipe))return MACHINE_VOID;
        if(AURORIAN_RECIPE.equals(recipe))return AURORIAN;
        return null;
    }
    static final int DURATION=100;
    private record Passage(ServerLevel origin, BlockPos controller, ResourceLocation recipe, long start) {}
    private static final Map<ServerPlayer,Passage> passages=new WeakHashMap<>();

    // The controller is the upper block of the socket at blueprint coordinate (7, 2, 7).
    // The controller stands two blocks above the floor. The lower part of the
    // opening must overlap a walking player's body beside its raised socket.
    static final double PORTAL_HEIGHT = 3.15;
    static final float PORTAL_X_SCALE = 2.60f;
    static final float PORTAL_Y_SCALE = 2.70f;
    static final float PANEL_HEIGHT = 1.24f * PORTAL_Y_SCALE;

    static Vec3 center(BlockPos pos) {
        return Vec3.atBottomCenterOf(pos).add(0, PORTAL_HEIGHT, 0);
    }

    private static final class Silhouette {
        static final float[][] ROWS = load();
        static float[][] load() {
            var data = java.util.Objects.requireNonNull(dev.eotp.core.EOTPCore.class.getResourceAsStream(
                "/assets/eotp_core/hymn/outline.json"));
            try (var reader = new java.io.InputStreamReader(data, java.nio.charset.StandardCharsets.UTF_8)) {
                return new com.google.gson.Gson().fromJson(reader, float[][].class);
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }
    }

    static float edge(float[] row, int sign, float tick) {
        return 2.15f * (row[1] + sign * row[2] * (1 + .034f * (float)Math.sin(row[0]*17 + tick*.13)));
    }

    private static boolean touchesOpening(AABB player, Vec3 center, Direction front, float phase) {
        Direction right = front.getCounterClockWise();
        Vec3 offset = player.getCenter().subtract(center);
        double mid = offset.x * right.getStepX() + offset.z * right.getStepZ();
        double half = (right.getAxis() == Direction.Axis.X ? player.getXsize() : player.getZsize()) * .5;
        float[][] rows = Silhouette.ROWS;
        for (int i=1; i<rows.length; i++) {
            float[] a = rows[i-1], b = rows[i];
            double y0=center.y+a[0]*PANEL_HEIGHT, y1=center.y+b[0]*PANEL_HEIGHT;
            double lo=Math.max(player.minY,y0), hi=Math.min(player.maxY,y1);
            if (lo>hi) continue;
            double t0=(lo-y0)/(y1-y0), t1=(hi-y0)/(y1-y0);
            double l0=edge(a,-1,phase), l1=edge(b,-1,phase), r0=edge(a,1,phase), r1=edge(b,1,phase);
            double left=Math.min(l0+(l1-l0)*t0,l0+(l1-l0)*t1)*PORTAL_X_SCALE;
            double rightEdge=Math.max(r0+(r1-r0)*t0,r0+(r1-r0)*t1)*PORTAL_X_SCALE;
            if (mid+half>=left && mid-half<=rightEdge) return true;
        }
        return false;
    }
    private static boolean running(MachineControllerBlockEntity be, ResourceLocation recipe) {
        var state=be.runtimeSnapshot();
        return destination(recipe)!=null && MACHINE.equals(be.machineId()) && state.structure().formed() && state.structure().structureAreaLoaded()
            && recipe.equals(state.crafting().recipeId()) && state.crafting().status().isCrafting();
    }
    public static void afterTick(MachineControllerBlockEntity be) {
        if (!(be.getLevel() instanceof ServerLevel world) || !MACHINE.equals(be.machineId())) return;
        var recipe = be.runtimeSnapshot().crafting().recipeId();
        if (!running(be, recipe) || world.dimension().location().equals(destination(recipe))) return;
        Direction front=be.runtimeSnapshot().structure().facing();
        if(front==null || !front.getAxis().isHorizontal()) return;
        Vec3 c=center(be.getBlockPos());
        boolean x=front.getAxis()==Direction.Axis.X;
        var opening = AABB.ofSize(c, x ? .3 : 12, 2 * PANEL_HEIGHT, x ? 12 : .3);
        // A sprint or flight step can cross the whole plane between two samples.
        var nearby = opening.inflate(8, 8, 8);
        for (ServerPlayer player : world.getEntitiesOfClass(ServerPlayer.class, nearby)) {
            if(player.isSpectator() || !player.isAlive() || player.isPassenger() || player.isOnPortalCooldown() || passages.containsKey(player)) continue;
            AABB body = player.getBoundingBox();
            if (!body.intersects(opening)) {
                Vec3 step = player.position().subtract(player.xo, player.yo, player.zo);
                double normal = x ? step.x : step.z;
                if (Math.abs(normal) < 1e-6 || step.lengthSqr() > 64) continue;
                double after = x ? body.getCenter().x - c.x : body.getCenter().z - c.z;
                double fraction = after / normal;
                if (fraction < 0 || fraction > 1) continue;
                body = body.move(step.scale(-fraction));
            }
            if (!touchesOpening(body, c, front, world.getGameTime()%320)) continue;
            passages.put(player,new Passage(world,be.getBlockPos().immutable(),recipe,world.getGameTime()));
            PacketDistributor.sendToPlayer(player,new HymnTransit(world.getGameTime()));
        }
    }

    @SubscribeEvent public static void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        Passage travel=passages.get(p);
        if(travel==null)return;
        ServerLevel w=p.serverLevel();
        if(w!=travel.origin || !p.isAlive() || p.isSpectator() || !w.hasChunkAt(travel.controller)
            || !(w.getBlockEntity(travel.controller) instanceof MachineControllerBlockEntity be) || !running(be, travel.recipe)) {
            passages.remove(p);PacketDistributor.sendToPlayer(p,new HymnTransit(-1));return;
        }
        if(w.getGameTime()-travel.start<DURATION)return;
        passages.remove(p);
        if (MACHINE_VOID_RECIPE.equals(travel.recipe)) {
            if (p.canUsePortal(false)) {
                var source = p.createCommandSourceStack().withPermission(2).withSuppressedOutput();
                p.server.getCommands().performPrefixedCommand(source, "eotp_machine_void_arrive");
            }
        } else if (p.canUsePortal(false)) {
            var dest = HymnLanding.find(p, travel.controller, travel.recipe);
            p.setPortalCooldown();
            if (dest == null) {
                p.displayClientMessage(Component.translatable("message.eotp_core.hymn.no_landing"), true);
            } else {
                p.changeDimension(dest);
            }
        }
        PacketDistributor.sendToPlayer(p,new HymnTransit(-1));
    }
}