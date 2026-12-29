package dev.eotp.edition.integration.hymn;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import java.io.Reader;
import dev.eotp.core.client.fx.InkMesh;

public class VoidRiftArcs {
    private record Fork(float[] xy,float delay,float weight){}
    private record Burst(int start,int side,float height,Fork[] forks){}
    private static Burst[] bursts={};
    private static final float[] STRENGTH={.70f,.98f,1,.73f,.42f,.21f,.56f,.23f,.09f};
    public static void load(Reader reader){
            JsonArray events=JsonParser.parseReader(reader).getAsJsonArray();var all=new Burst[events.size()];
            for(int i=0;i<all.length;i++){
                var e=events.get(i).getAsJsonArray();var ff=e.get(3).getAsJsonArray();Fork[] forks=new Fork[ff.size()];
                for(int k=0;k<forks.length;k++){
                    var f=ff.get(k).getAsJsonArray();var pts=f.get(0).getAsJsonArray();float[] xy=new float[pts.size()*2];
                    for(int n=0;n<pts.size();n++){var pt=pts.get(n).getAsJsonArray();xy[n*2]=pt.get(0).getAsFloat()/(275*.225f);xy[n*2+1]=-pt.get(1).getAsFloat()*1.24f/(310*.485f);}
                    forks[k]=new Fork(xy,f.get(1).getAsFloat(),f.get(2).getAsFloat());
                }
                all[i]=new Burst(e.get(0).getAsInt(),e.get(1).getAsInt(),e.get(2).getAsFloat(),forks);
            }
            bursts=all;
    }
    public static void draw(InkMesh v,float[][] rows,float tick,int side){
        v.select(5,0,tick/20.);
        for(var b:bursts){
            float age=Math.floorMod((int)tick-b.start,96)+(tick-(int)tick);if(age>=STRENGTH.length)continue;
            float root=0;
            for(int i=1;i<rows.length;i++)if(rows[i][0]>=b.height){
                float[] a=rows[i-1],c=rows[i];float f=(b.height-a[0])/(c[0]-a[0]);
                root=Passage.edgeX(a,b.side,tick%320)*(1-f)+Passage.edgeX(c,b.side,tick%320)*f;break;
            }
            for(var fork:b.forks){float reach=Math.clamp((Math.min(1,(age+1)*.39f)-fork.delay)/(1-fork.delay),0,1)*(fork.xy.length/2-1);
                int index=(int)age;
                float base=STRENGTH[index],next=index+1<STRENGTH.length?STRENGTH[index+1]:0;
                float power=(base+(next-base)*(age-index))*(.6f+.4f*fork.weight);
                for(int n=0;n<reach;n++){int k=n*2;float f=Math.min(1,reach-n);
                    float x=root+fork.xy[k], y=1.24f*b.height+fork.xy[k+1], dx=(fork.xy[k+2]-fork.xy[k])*f,dy=(fork.xy[k+3]-fork.xy[k+1])*f;
                    float len=(float)Math.hypot(dx,dy);if(len<.0001f)continue;
                    double w=.046*fork.weight+.004;
                    int color=InkMesh.alpha(-1,power);
                    v.strip(x,y,.008*side,x+dx,y+dy,.008*side,-dy/len,dx/len,0,w,w,color,color);
                }
            }
        }
    }
}
