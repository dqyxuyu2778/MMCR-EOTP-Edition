package dev.eotp.edition.integration.dissolver.client;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import dev.eotp.edition.integration.dissolver.client.DissolverField.V;

class DissolverFieldTest {
    private final DissolverField field = new DissolverField();
    private long frame(double t,int seed,boolean z,boolean far) {
        field.build(t,seed,t%40/40,0xffa035,z,z?new V(0,0,1):new V(1,0,0),new V(0,1,0),far);
        long[] hash={0};
        int[] terminals={0};
        for (var mesh:new DissolverField.Mesh[]{field.solid,field.glow}) {
            assertTrue(mesh.vertices()>0 && mesh.vertices()%4==0);
            mesh.emit((x,y,v,c)-> {
                if (!(Math.abs(x)<2.5 && Math.abs(y)<2.5 && Math.abs(v)<2.5)) fail("Out of cavity "+x+","+y+","+v);
                if (mesh==field.solid && (c>>>24)!=255) fail("Non-opaque depth");
                double a=z?v:x;
                if (Math.abs(a)>1.46 && Math.abs(y)<.08 && Math.abs(z?x:v)<.08) terminals[0]|=a>0?1:2;
                if (Math.abs(y)>1.46 && Math.abs(x)<.08 && Math.abs(v)<.08) terminals[0]|=y>0?4:8;
                hash[0]=31*hash[0]+Float.floatToIntBits(x)+Float.floatToIntBits(y)+Float.floatToIntBits(v)+c;
            });
        }
        assertEquals(15,terminals[0]);
        return hash[0];
    }
    @Test void anchorsAndBoundsAcrossBothOrientations() {
        for(int i=0;i<400;i++) frame(i*.31,i*719,(i&1)>0,(i&2)>0);
    }
    @Test void recipeChangeRecolorsEveryLayerOnTheSameFrame() {
        int[] colors={0xff0012,0x3af4bd,0x7b164a,0x1ba963,0x218bcd,
                0xad64ff,0xffe6a0,0x84c232,0xa93f12,0xd33154,0xffaf08,0xd3865c,0x807299};
        for (int color : colors) {
            field.build(117.5,321,.8,color,false,new V(1,0,0),new V(0,1,0),false);
            // A matched material signal must be present at the core, each electrode, bolts and outer particles.
            int[] zones = {0};
            field.glow.emit((x,y,z,c)->{
                if ((c>>>24)<40 || (c&0xffffff)!=color) return;
                double radius = Math.sqrt(x*x+y*y+z*z);
                if (radius < .01) zones[0]|=1;
                if (x>1.48 && Math.abs(y)<.05 && Math.abs(z)<.05) zones[0]|=2;
                if (x< -1.48 && Math.abs(y)<.05 && Math.abs(z)<.05) zones[0]|=4;
                if (y>1.48 && Math.abs(x)<.05 && Math.abs(z)<.05) zones[0]|=8;
                if (y< -1.48 && Math.abs(x)<.05 && Math.abs(z)<.05) zones[0]|=16;
                if (radius>.3 && radius<.72) zones[0]|=32;
                if (radius>1.75) zones[0]|=64;
            });
            assertEquals(127,zones[0]);
        }
    }
    @Test void stableAcrossRenderPassesAndWorldSwitches() {
        long a=frame(221.7,23,false,false);
        frame(4523,8,true,true);
        assertEquals(a,frame(221.7,23,false,false));
        assertNotEquals(a,frame(221.9,23,false,false));
        assertNotEquals(a,frame(221.7,37,false,false));
    }
}
