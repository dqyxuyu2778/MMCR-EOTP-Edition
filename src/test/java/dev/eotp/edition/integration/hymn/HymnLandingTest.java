package dev.eotp.edition.integration.hymn;

import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HymnLandingTest {
    private static final BlockPos FEET = new BlockPos(4, 64, 2);

    @BeforeAll static void boot() {
        SharedConstants.tryDetectVersion();
        if (LoadingModList.get() == null) LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        if (ModList.get() == null) ModList.of(List.of(), List.of());
        Bootstrap.bootStrap();
    }

    /** A read-only column. Use the real player dismount and collision tests, without an integrated server. */
    private static final class Column implements CollisionGetter {
        final WorldBorder border = new WorldBorder();
        final Map<BlockPos, Block> states;
        Column(Block floor, Block feet, Block head) {
            states = Map.of(FEET.below(), floor, FEET, feet, FEET.above(), head);
        }
        public int getMinBuildHeight() { return -64; }
        public int getHeight() { return 384; }
        public WorldBorder getWorldBorder() { return border; }
        public BlockGetter getChunkForCollisions(int x, int z) { return this; }
        public BlockEntity getBlockEntity(BlockPos p) { return null; }
        public BlockState getBlockState(BlockPos p) { return states.getOrDefault(p, Blocks.AIR).defaultBlockState(); }
        public FluidState getFluidState(BlockPos p) { return getBlockState(p).getFluidState(); }
        public List<VoxelShape> getEntityCollisions(Entity e, AABB box) { return List.of(); }
    }

    @Test void safeGroundAndLowVegetationUseCenterOfBlock() {
        for (Block layer : List.of(Blocks.AIR, Blocks.SHORT_GRASS, Blocks.DANDELION)) {
            var level = new Column(Blocks.GRASS_BLOCK, layer, Blocks.AIR);
            assertEquals(Vec3.atBottomCenterOf(FEET), HymnLanding.safe(level, FEET));
        }
    }

    @Test void unsafeFloorsAndObstructedOrOccupiedAirspaceAreRejected() {
        for (Block floor : List.of(Blocks.AIR, Blocks.LAVA, Blocks.WATER, Blocks.MAGMA_BLOCK,
                Blocks.POWDER_SNOW, Blocks.NETHER_PORTAL, Blocks.END_PORTAL)) {
            assertNull(HymnLanding.safe(new Column(floor, Blocks.AIR, Blocks.AIR), FEET), floor.toString());
        }
        for (Block obstruction : List.of(Blocks.WATER, Blocks.LAVA, Blocks.NETHER_PORTAL,
                Blocks.END_PORTAL, Blocks.STONE, Blocks.SWEET_BERRY_BUSH, Blocks.POWDER_SNOW,
                Blocks.WITHER_ROSE, Blocks.FIRE, Blocks.SOUL_FIRE)) {
            assertNull(HymnLanding.safe(new Column(Blocks.STONE, obstruction, Blocks.AIR), FEET), obstruction.toString());
            assertNull(HymnLanding.safe(new Column(Blocks.STONE, Blocks.AIR, obstruction), FEET), obstruction.toString());
        }
    }

    @Test void borderAndBuildLimitsAreRespected() {
        var level = new Column(Blocks.DIRT, Blocks.AIR, Blocks.AIR);
        assertNull(HymnLanding.safe(level, FEET.atY(level.getMinBuildHeight())));
        assertNull(HymnLanding.safe(level, FEET.atY(level.getMaxBuildHeight() - 1)));
        level.border.setSize(2);
        assertNull(HymnLanding.safe(level, FEET));
    }

    @Test void keepThreeDestinationsAndFiveSecondAnimation() {
        assertEquals(100, HymnGate.DURATION);
        assertEquals("twilightforest:twilight_forest", HymnGate.destination(HymnGate.RECIPE).toString());
        assertEquals("theaurorian:the_aurorian", HymnGate.destination(HymnGate.AURORIAN_RECIPE).toString());
        assertEquals("kubejs:machine_void", HymnGate.destination(HymnGate.MACHINE_VOID_RECIPE).toString());
        assertNull(HymnGate.destination(ResourceLocation.parse("kubejs:hymn_drive/other")));
    }
}
