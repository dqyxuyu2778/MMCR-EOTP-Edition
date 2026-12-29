package dev.eotp.core.integration.meteor;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class MeteorPlanTest {
    private static final MeteorPlan.Site SITE = new MeteorPlan.Site("minecraft:overworld",
            new MeteorPlan.Pos(13, 74, 4), 0, 1, MeteorPlan.Type.METEOR);

    private static final class World implements MeteorPlan.Landing {
        int staged, cores = 1, rollbacks, publishes;
        int stopAt = -1;
        boolean allow = true, stock = true, failReceipt, failNotification;
        byte[] receipt;
        public boolean ready() { return true; }
        public boolean clear(MeteorPlan.Pos local) { return true; }
        public boolean stage(int index) { if (index == stopAt) return false; staged++; return true; }
        public boolean approve() { return allow; }
        public boolean pay() { if (!stock) return false; cores--; return true; }
        public void receipt(byte[] bytes) {
            if (failReceipt) throw new IllegalStateException("receipt rejected");
            receipt = bytes;
        }
        public void rollback() { rollbacks++; staged = 0; cores = 1; receipt = null; }
        public void publish() { publishes++; if (failNotification) throw new IllegalStateException("notification"); }
    }

    @Test void clearingProtectionOrReplenishingCoreResumesTheSameFrozenMeteor() {
        var rng = new AtomicInteger();
        var frozen = MeteorPlan.draw(SITE, n -> rng.getAndIncrement() % n).encode(false);
        var world = new World();
        world.stopAt = 137;
        assertFalse(MeteorPlan.commit(MeteorPlan.restore(SITE, frozen), world));
        world.stopAt = -1;
        world.allow = false;
        assertFalse(MeteorPlan.commit(MeteorPlan.restore(SITE, frozen), world));
        world.allow = true;
        world.stock = false;
        assertFalse(MeteorPlan.commit(MeteorPlan.restore(SITE, frozen), world));
        world.stock = true;
        world.failReceipt = true;
        assertThrows(IllegalStateException.class, () -> MeteorPlan.commit(MeteorPlan.restore(SITE, frozen), world));
        assertEquals(4, world.rollbacks);
        assertEquals(0, world.staged);
        assertEquals(1, world.cores);
        assertNull(world.receipt);
        world.failReceipt = false;
        assertTrue(MeteorPlan.commit(MeteorPlan.restore(SITE, frozen), world));
        assertTrue(MeteorPlan.commit(MeteorPlan.restore(SITE, world.receipt), world));
        assertEquals(0, world.cores);
        assertEquals(MeteorPlan.SIZE, world.staged);
        assertEquals(1, world.publishes);
        assertEquals(MeteorPlan.SIZE, rng.get());
        assertArrayEquals(frozen, MeteorPlan.restore(SITE, world.receipt).plan().encode(false));
    }

    @Test void lateNotificationFailureCannotChargeOrPlaceTwice() {
        var world = new World();
        world.failNotification = true;
        var frozen = MeteorPlan.draw(SITE, n -> n - 1).encode(false);
        assertThrows(IllegalStateException.class, () -> MeteorPlan.commit(MeteorPlan.restore(SITE, frozen), world));
        assertEquals(0, world.rollbacks);
        assertTrue(MeteorPlan.commit(MeteorPlan.restore(SITE, world.receipt), world));
        assertEquals(1, world.publishes);
        assertEquals(0, world.cores);
        var corrupt = frozen.clone();
        corrupt[0] = -1;
        assertNull(MeteorPlan.restore(SITE, corrupt));
        var foreign = new MeteorPlan.Site("minecraft:the_nether", SITE.controller(), 0, 1, SITE.type());
        assertNull(MeteorPlan.restore(foreign, frozen));
    }
}
