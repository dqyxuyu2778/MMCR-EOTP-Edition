package dev.eotp.edition.integration.dissolver.client;

import static org.junit.jupiter.api.Assertions.*;
import dev.eotp.edition.integration.dissolver.client.DissolverField.V;
import java.util.HashSet;
import org.junit.jupiter.api.Test;

class CelestialFieldTest {
    private final DissolverField buffers = new DissolverField();
    private final CelestialField sky = new CelestialField(buffers);

    private long frame(CelestialField.Kind kind, double tick, double p, boolean alongZ, boolean distant) {
        double yaw = p * Math.PI * 2, pitch = (p - .5) * Math.PI;
        var right = new V(Math.cos(yaw), 0, -Math.sin(yaw));
        var up = new V(-Math.sin(yaw)*Math.sin(pitch), Math.cos(pitch), -Math.cos(yaw)*Math.sin(pitch));
        sky.build(kind, tick, 6031, p, 0xaa99ee, alongZ, right, up, distant);
        long[] shape = {0};
        int[] sockets = {0};
        for (var mesh : new DissolverField.Mesh[]{buffers.solid, buffers.glow}) {
            assertTrue(mesh.vertices() > 0 && mesh.vertices() % 4 == 0);
            assertTrue(mesh.vertices() < (distant ? 7000 : 15500), kind::name);
            mesh.emit((x, y, z, color) -> {
                if (!(Math.abs(x) < 2.5 && Math.abs(y) < 2.5 && Math.abs(z) < 2.5))
                    fail("Outside the chamber or not finite " + kind);
                if (mesh == buffers.solid && (color >>> 24) != 255) fail("Incomplete depth mask");
                double a = alongZ ? z : x;
                if (Math.abs(a)>1.46 && Math.abs(y)<.08 && Math.abs(alongZ ? x : z)<.08)
                    sockets[0] |= a>0 ? 1 : 2;
                if (Math.abs(y)>1.46 && Math.abs(x)<.08 && Math.abs(z)<.08)
                    sockets[0] |= y>0 ? 4 : 8;
                // Deliberately exclude color so a palette swap alone never counts as a new effect.
                shape[0] = shape[0]*31 + Float.floatToIntBits(x) + Float.floatToIntBits(y) + Float.floatToIntBits(z);
            });
        }
        assertEquals(15, sockets[0]);
        return shape[0];
    }

    @Test void bothAxesAndDetailLevelsRemainInsideTheChamber() {
        for (var kind : CelestialField.Kind.values())
            for (int i = 0; i <= 40; i++)
                for (int mode = 0; mode < 4; mode++)
                    frame(kind, 3.42+i, i/40., (mode&1)!=0, (mode&2)!=0);
    }

    @Test void everyOutputHasItsOwnAnimatedGeometryAndCanShareOneBuffer() {
        var geometries = new HashSet<Long>();
        for (var kind : CelestialField.Kind.values()) {
            var shape = frame(kind, 105, .45, true, false);
            assertTrue(geometries.add(shape), kind::name);
            assertNotEquals(shape, frame(kind, 105.25, .45, true, false));
            assertEquals(shape, frame(kind, 105, .45, true, false));
        }
        assertEquals(10, geometries.size());
        assertNull(CelestialField.Kind.forElement("malonium"));
        assertNull(CelestialField.Kind.forElement("iron"));
    }
}
