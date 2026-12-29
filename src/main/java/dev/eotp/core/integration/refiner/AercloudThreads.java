package dev.eotp.core.integration.refiner;

import cn.howxu.mmcr.api.machine.FactoryThreadSpec;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

public final class AercloudThreads {
    public static final ResourceLocation ID = ResourceLocation.parse("kubejs:aercloud_generator");
    public static final ResourceLocation COLD = ID.withSuffix("/cold_aercloud");
    public static final ResourceLocation BLUE = ID.withSuffix("/blue_aercloud");

    // Stable names are part of saved MMCR core-lane IDs. Keep Blue first.
    public static final List<FactoryThreadSpec> EXTRA = List.of(
            new FactoryThreadSpec("blue_aercloud", List.of(BLUE)),
            dedicated("golden_aercloud"), dedicated("aersmog"), dedicated("sterling_aercloud"));

    private static FactoryThreadSpec dedicated(String name) {
        return new FactoryThreadSpec(name, List.of(ID.withSuffix("/" + name)));
    }

    public static boolean accepts(cn.howxu.mmcr.internal.recipe.FactoryRecipeThread lane, ResourceLocation recipe) {
        return accepts(lane.isBaseThread(), lane.isCoreThread(), lane.threadName(), recipe);
    }

    static boolean accepts(boolean base, boolean core, String name, ResourceLocation recipe) {
        if (base) return COLD.equals(recipe);
        if (!core) return true; // MMCR owns the filters for user-created lanes.
        for (var spec : EXTRA) if (spec.name().equals(name)) return spec.recipeIds().contains(recipe);
        return false;
    }

    public static String label(boolean base, String id) {
        if (base) return "cold_aercloud";
        if (id != null && id.startsWith("core-")) {
            String name = id.substring(5);
            for (var spec : EXTRA) if (spec.name().equals(name)) return name;
        }
        return null;
    }

    public static void onBounce(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos) {
        if (!dev.eotp.core.integration.resonance.SourceResonance.recordBlueBounce(level, pos)) return;
        int radius = dev.eotp.core.integration.resonance.SourceResonance.RADIUS;
        // Wake a waiting native recipe even when its water and output inventory have not changed.
        for (int x = (pos.getX()-radius)>>4; x <= (pos.getX()+radius)>>4; x++) {
            for (int z = (pos.getZ()-radius)>>4; z <= (pos.getZ()+radius)>>4; z++) {
                var chunk = level.getChunkSource().getChunkNow(x,z);
                if (chunk == null) continue;
                for (var tile : chunk.getBlockEntities().values()) {
                    if (tile instanceof cn.howxu.mmcr.internal.tile.MachineControllerBlockEntity controller
                            && pos.distSqr(tile.getBlockPos()) <= radius*radius && ID.equals(controller.machineId()))
                        controller.notifyResourceAvailability(
                                cn.howxu.mmcr.internal.runtime.ResourceAvailabilityNotifier.Reason.INPUT_AVAILABLE, null);
                }
            }
        }
    }

    private AercloudThreads() {}
}
