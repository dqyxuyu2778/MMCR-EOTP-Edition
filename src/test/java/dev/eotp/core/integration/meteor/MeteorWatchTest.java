package dev.eotp.core.integration.meteor;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MeteorWatchTest {
    @Test void frameCadenceRetainsCurrentViewersAndReplaysForNewConnections() {
        var watchers = new MeteorWatch.Viewers<Object>();
        var first = new Object();
        var second = new Object();
        assertTrue(MeteorFlight.needsFrame(-1, 140, watchers.observe(first)));
        watchers.finish(true);
        assertFalse(MeteorFlight.needsFrame(140, 141, watchers.observe(first)));
        assertTrue(MeteorFlight.needsFrame(140, 141, watchers.observe(second)));
        watchers.finish(true);
        assertFalse(MeteorFlight.needsFrame(141, 142, watchers.observe(second)));
        watchers.finish(true);
        assertFalse(watchers.contains(first));
        assertTrue(watchers.contains(second));
        assertTrue(MeteorFlight.needsFrame(142, 143, watchers.observe(first)));
        watchers.finish(true);
        assertTrue(MeteorFlight.needsFrame(143, 144, watchers.observe(first)));
        watchers.finish(true);
        assertFalse(watchers.contains(second));
        watchers.finish(false);
        assertTrue(watchers.isEmpty());
        assertFalse(watchers.observe(first));
        watchers.finish(true);
        watchers.finish(true);
        assertTrue(watchers.isEmpty());
    }

    @Test void onlyOriginalMeteorIdsResolve() {
        for (var type : MeteorPlan.Type.values())
            assertSame(type, MeteorLanding.type(ResourceLocation.parse(type.recipe)));
        assertNull(MeteorLanding.type(ResourceLocation.parse("other:meteor_core")));
        assertNull(MeteorLanding.type(ResourceLocation.parse("kubejs:aether_meteor/other")));
        assertNull(MeteorLanding.type(null));
    }
}
