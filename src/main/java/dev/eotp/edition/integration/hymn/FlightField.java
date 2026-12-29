package dev.eotp.edition.integration.hymn;
import dev.eotp.core.client.fx.InkMesh;
import java.io.DataInput;
import java.io.IOException;
import static java.lang.Math.*;
import static dev.eotp.core.client.fx.InkMesh.alpha;

/** Preserves the artist's three speed ramps. Heads and streaks share one
 * premultiplied batch. All positions are evaluated at sub-tick time. */
public final class FlightField {
    private record Grain(int hue,float x,float y,float z,float radius,float tail){}
    private record Layer(Grain[] grains,float[] positions){}
    private final Layer[] layers=new Layer[3];
    private static final int[] HUE={0x36beff,0x9983ff,0x74ffdf,0xffce89};

    public FlightField(DataInput b)throws IOException{
        for(int i=0;i<3;i++){
            Grain[] grains=new Grain[b.readUnsignedShort()];
            for(int j=0;j<grains.length;j++)grains[j]=new Grain(b.readUnsignedByte(),b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat());
            float[] positions=new float[121];for(int j=0;j<121;j++)positions[j]=b.readFloat();
            layers[i]=new Layer(grains,positions);
        }
    }
    public void draw(InkMesh o,float t,float w,float h){
        float opacity=clamp(t/.45f,0,1),asp=w/h;
        int c=alpha(-1,opacity);
        o.select(10,0,t);
        o.vertex(0,0,0,-.5*asp,.5,c);o.vertex(0,h,0,-.5*asp,-.5,c);
        o.vertex(w,h,0,.5*asp,-.5,c);o.vertex(w,0,0,.5*asp,.5,c);
        int frame=min(119,(int)(24*t));float fraction=24*t-frame;
        for(Layer l:layers){
            float travel=l.positions[frame]+(l.positions[frame+1]-l.positions[frame])*fraction;
            for(Grain g:l.grains){
                float d=82-g.z-travel;
                if(d<=1||d>650)continue;
                float k=h*1.01f/d,x=w*.5f+g.x*k,y=h*.5f-g.y*k,r=g.radius*k;
                if(x< -r*5 || x>w+r*5 || y< -r*5 || y>h+r*5)continue;
                int tint=alpha(HUE[g.hue%4],opacity*clamp((650-d)/340,.14f,1f));
                double k2=h*1.01/(d+g.tail),x2=w*.5+g.x*k2,y2=h*.5-g.y*k2;
                double rad=max(.0001,hypot(g.x,g.y)),sx=g.y/rad*r*.42,sy=g.x/rad*r*.42;
                o.select(11,g.hue,t);
                o.vertex(x2-sx*.42,y2-sy*.42,0,0,0,tint);o.vertex(x2+sx*.42,y2+sy*.42,0,1,0,tint);
                o.vertex(x+sx,y+sy,0,1,1,tint);o.vertex(x-sx,y-sy,0,0,1,tint);
                o.select(3,g.hue+2,t);
                o.card(x,y,0,r,r,0,tint);
            }
        }
    }
}
