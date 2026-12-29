package dev.eotp.edition.integration.excavator.client;

import dev.eotp.core.integration.excavator.VeinExcavator;
import cn.howxu.mmcr.api.machine.BlockRotator;
import java.util.Arrays;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class RenderVeinExcavatorTest {
    @Test void eachDigGroupMovesFromBottomToTopAndHoldsDuringAPause() {
        for (int ticks : new int[]{45, 90, 23}) {
            var wheel = new WheelScene.Wheel(null);
            for (int step = 0; step < 8; step++) {
                var ore = ResourceLocation.parse("minecraft:iron_ore");
                int expected = (step + 4) % 8;
                wheel.load(ore);
                assertEquals(ore, wheel.ores[expected]);
                float saved = wheel.angle(0);
                for (int i = 0; i < ticks; i++) wheel.advance(false, ticks);
                assertEquals(saved, wheel.angle(.5F), .001);
                assertEquals(ore, wheel.ores[expected]);
                for (int i = 0; i < ticks; i++) wheel.advance(true, ticks);
                assertTrue(Math.abs(wheel.angle(0) - (step+1)*45F) < .01F
                        || Math.abs(wheel.angle(0) - (step+1)*45F + 360F) < .01F);
            }
            for (int i = 0; i < 5*ticks; i++) wheel.advance(true,ticks);
            assertTrue(Arrays.stream(wheel.ores).allMatch(java.util.Objects::isNull));
        }
    }

    @Test void facingAndRotationMapTheIeObjToTheCorrectPlane() {
        for (var side : Direction.Plane.HORIZONTAL) {
            float yaw = (float)Math.toRadians(ExcavatorRenderer.yaw(side));
            var normal = new Vector3f(1,0,0).rotateY((float)-Math.PI/2).rotateY(yaw);
            assertEquals(side.getStepX(),normal.x, .001);
            assertEquals(side.getStepZ(),normal.z, .001);
            var axis = BlockRotator.rotateSouthTo(VeinExcavator.AXLE,side);
            assertEquals(0, normal.dot(axis.getX(),axis.getY(),axis.getZ()), .001);
        }
    }
}
