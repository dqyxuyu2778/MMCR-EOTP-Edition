package dev.eotp.edition.integration.hymn;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Portal;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import twilightforest.world.NoReturnTeleporter;

/** One-way arrival for the two surface destinations of a running Hymn Drive.
 * Never invoke either portal block, edit the destination terrain or reuse a portal interior. */
final class HymnLanding {
    private HymnLanding() {}

    static DimensionTransition find(ServerPlayer player, BlockPos controller, ResourceLocation recipe) {
        boolean twilight = HymnGate.RECIPE.equals(recipe);
        if (!twilight && !HymnGate.AURORIAN_RECIPE.equals(recipe)) return null;
        var target = player.server.getLevel(ResourceKey.create(Registries.DIMENSION, HymnGate.destination(recipe)));
        if (target == null || target == player.serverLevel()) return null;
        double scale = twilight ? DimensionType.getTeleportationScale(player.level().dimensionType(), target.dimensionType()) : 1;
        var anchor = target.getWorldBorder().clampToBounds(controller.getX() * scale, controller.getY(), controller.getZ() * scale);
        if (twilight) {
            // Twilight's no-return route respects its progression and protected-biome checks.
            var selected = NoReturnTeleporter.createNoPortalTransition(target, player, anchor);
            if (selected == null || selected.newLevel() != target) return null;
            anchor = BlockPos.containing(selected.pos());
            // Existing portals can still be selected as landmarks. Step away from the portal itself.
            for (var pos : BlockPos.spiralAround(anchor, 4, Direction.EAST, Direction.SOUTH)) {
                for (int dy = -1; dy <= 1; dy++) {
                    var feet = pos.offset(0, dy, 0);
                    Vec3 point = safe(target, feet);
                    if (point != null) return arrive(target, player, point);
                }
            }
        }
        // Aurorian normally finds or builds a return portal. Resolve natural ground directly.
        for (var column : BlockPos.spiralAround(anchor, 24, Direction.EAST, Direction.SOUTH)) {
            if (!target.getWorldBorder().isWithinBounds(column)) continue;
            var feet = target.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
            Vec3 point = safe(target, feet);
            if (point != null) return arrive(target, player, point);
        }
        return null;
    }

    static Vec3 safe(CollisionGetter level, BlockPos feet) {
        if (level.isOutsideBuildHeight(feet.above()) || level.isOutsideBuildHeight(feet.below())
                || !level.getWorldBorder().isWithinBounds(feet)) return null;
        var floor = level.getBlockState(feet.below());
        if (!floor.isFaceSturdy(level, feet.below(), Direction.UP)
                || floor.is(Blocks.MAGMA_BLOCK) || floor.is(Blocks.POWDER_SNOW)) return null;
        for (int dy = -1; dy <= 1; dy++) {
            var state = level.getBlockState(feet.offset(0,dy,0));
            if (state.getBlock() instanceof Portal || !state.getFluidState().isEmpty()
                    || state.is(Blocks.POWDER_SNOW) || state.is(Blocks.SWEET_BERRY_BUSH)
                    || state.is(Blocks.WITHER_ROSE) || state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE)) return null;
        }
        var point = DismountHelper.findSafeDismountLocation(EntityType.PLAYER, level, feet, true);
        if (point == null || point.y() > feet.getY() + .01) return null;
        return level.noCollision(EntityType.PLAYER.getDimensions().makeBoundingBox(point)) ? point : null;
    }

    private static DimensionTransition arrive(ServerLevel level, ServerPlayer player, Vec3 point) {
        return new DimensionTransition(level, point, Vec3.ZERO, player.getYRot(), player.getXRot(),
                DimensionTransition.PLACE_PORTAL_TICKET);
    }
}
