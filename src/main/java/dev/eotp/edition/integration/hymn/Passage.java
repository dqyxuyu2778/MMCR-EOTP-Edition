package dev.eotp.edition.integration.hymn;

import dev.eotp.core.client.fx.InkMesh;
import dev.eotp.core.client.fx.Sight;
import dev.eotp.core.client.fx.TrinityBand;
import java.io.DataInput;
import java.io.IOException;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import static java.lang.Math.*;
import static dev.eotp.core.client.fx.InkMesh.*;

/** Geometry for the twelve-block nucleus, nine independently phased traces and
 * the edge field. The only stored orbit data are local Blockbench transforms. */
public final class Passage {
    private static final int[] CUTS={0,58,108,158,208,258,320};
    private static final double[] RADII={17.29,15.89,14.64},HEIGHTS={1.0695,.976,.914};
    private static final double[] TRAIL={1.,.89,.72},STRENGTH={1.,.32,.13};
    public static final int[] FOREST={0xff7fffd4,0xffadff56,0xffd696ff,0xffff8546,0xff7d93ff,0xffd1f4ff};
    public static final int[] AURORA={0xff38e0c7,0xff99bfef,0xffa874fa,0xff42e0eb,0xff9e73eb,0xff99e3ff};
    private record Key(Vector3f center, Quaternionf spin){}
    private final Key[][] tracks;
    private final int frames;

    public Passage(DataInput in)throws IOException {
        if(in.readInt()!=0x484d5231)throw new IOException("Hymn orbit format");
        frames=in.readUnsignedShort();
        if(frames!=180)throw new IOException("Hymn orbit length");
        tracks=new Key[9][frames];
        for(var track:tracks)for(int j=0;j<frames;j++) {
            Vector3f right=vector(in,32766).normalize(),up=vector(in,32766).normalize();
            Vector3f front=right.cross(up,new Vector3f()).normalize();
            front.cross(right,up);
            Matrix3f rot=new Matrix3f(right,up,front);
            track[j]=new Key(vector(in,8192),new Quaternionf().setFromNormalized(rot).normalize());
        }
    }
    private static Vector3f vector(DataInput in, float k)throws IOException {
        return new Vector3f(in.readShort()/k,in.readShort()/k,in.readShort()/k);
    }
    public void rings(InkMesh o,double seconds) {
        double ft=seconds*frames/12.;
        int f=floorMod((int)floor(ft),frames);
        float u=(float)(ft-floor(ft));
        Vector3f c=new Vector3f();
        Quaternionf orientation=new Quaternionf();
        for(int i=8;i>=0;i--){
            int k=i/3,echo=i%3;
            Key a=tracks[i][f],b=tracks[i][(f+1)%frames];
            a.center.lerp(b.center,u,c).mul(.81f);
            a.spin.slerp(b.spin,u,orientation);
            TrinityBand.band(o,c.x,c.y,c.z,orientation,k,RADII[k]*.81,
                    HEIGHTS[k]*.81*TRAIL[echo],(seconds%12)*4./4.08,STRENGTH[echo]);
        }
    }
    /** Front hemisphere with true depth and a tangent silhouette at close range. */
    public static void core(InkMesh o,Sight s,double distance,double t){
        double r=6.;
        if(distance<=r)return;
        o.select(1,0,t);
        double horizon=acos(r/distance),k=TAU/80;
        for(int i=0;i<80;i++){
            double a=cos(i*k),b=sin(i*k),u=cos((i+1)*k),v=sin((i+1)*k);
            double x=a*s.ax+b*s.bx,y=a*s.ay+b*s.by,z=a*s.az+b*s.bz;
            double x2=u*s.ax+v*s.bx,y2=u*s.ay+v*s.by,z2=u*s.az+v*s.bz;
            double radius=0,dep=r;
            for(int j=1;j<=16;j++){
                double th=horizon*j/16,d=r*cos(th),rr=r*sin(th);
                double old=radius/sin(horizon)/r,next=rr/sin(horizon)/r;
                o.vertex(x*radius+s.nx*dep,y*radius+s.ny*dep,z*radius+s.nz*dep,a*old,b*old,-1);
                o.vertex(x*rr+s.nx*d,y*rr+s.ny*d,z*rr+s.nz*d,a*next,b*next,-1);
                o.vertex(x2*rr+s.nx*d,y2*rr+s.ny*d,z2*rr+s.nz*d,u*next,v*next,-1);
                o.vertex(x2*radius+s.nx*dep,y2*radius+s.ny*dep,z2*radius+s.nz*dep,u*old,v*old,-1);
                dep=d;radius=rr;
            }
        }
    }
    public static void glints(InkMesh o,Sight s,double distance,double t){
        if(distance>6.001){
            double k=distance/sqrt(max(distance*distance-36.,1.));
            o.select(2,0,t);
            s.tile(o,0,0,0,16.*k,16.*k,0,-1);
        }
        o.select(3,0,t);
        for(int i=0;i<93;i++){
            double theta=TAU*(seed(i+31)+(i%2==0?1:-1)*t/12.);
            double tilt=(seed(i*31+739)-.5)*1.85;
            double r=7.5+seed(i*9+31)*10.9;
            double size=.125+.25*seed(i*47-24);
            double twinkle=.5+.5*cos(3.*theta+i+sin(2*theta));
            double a=.07+.87*twinkle*twinkle*twinkle;
            s.tile(o,r*cos(theta)*cos(tilt),r*sin(tilt)+.42*sin(4*theta+i),r*sin(theta)*cos(tilt),
                    size,size*1.14,.06*cos(theta),alpha(i%2==0?0xffe2ae:0xfff8dd,a));
        }
    }
    private static float pulse(float s){return (float)exp(s>=0?-17*s:42*s);}
    public static int shot(float tick){
        int i=0;while(i<5 && tick>=CUTS[i+1])i++;
        return i;
    }
    public static float progress(float tick,int i){return (tick-CUTS[i])/(CUTS[i+1]-CUTS[i]);}
    public static float flash(float tick,int i){
        float s=(tick-CUTS[i])/20f;
        return min(1,pulse(s)+.33f*pulse(s-.16f)+.38f*pulse((tick-CUTS[i+1])/20f));
    }
    public static float edgeX(float[] row,int sign,float tick){
        return 2.15f*(row[1]+sign*row[2]*(1+.034f*(float)sin(row[0]*17+tick*.13)));
    }
    public static int tint(boolean soul,boolean spirit,int shot,float flash){
        if(spirit)return 0xffffa8e9;
        int c=(soul?AURORA:FOREST)[shot];
        int rr=(c>>16)&255,gg=(c>>8)&255,bb=c&255;
        return 0xff000000|(round(rr+(255-rr)*flash)<<16)|(round(gg+(255-gg)*flash)<<8)|round(bb+(255-bb)*flash);
    }
    /** Same polylines as the physical crossing test, interpolated in the local Y coordinate. */
    public static void rim(InkMesh o,float[][] rows,float tick,int tint,int side){
        final float t=tick%320;
        double z=.005*side;
        for(int sign=-1;sign<=1;sign+=2){
            o.select(4,sign+1,t/20.);
            for(int i=1;i<rows.length;i++){
                float[] a=rows[i-1],b=rows[i];
                float x=edgeX(a,sign,t),xx=edgeX(b,sign,t);
                double w=.147*(.73+.27*cos(a[0]*PI)),v=.147*(.73+.27*cos(b[0]*PI));
                o.vertex(x-w,a[0]*1.24,z,0,a[0],tint);
                o.vertex(x+w,a[0]*1.24,z,1,a[0],tint);
                o.vertex(xx+v,b[0]*1.24,z,1,b[0],tint);
                o.vertex(xx-v,b[0]*1.24,z,0,b[0],tint);
            }
        }
        o.select(3,1,t/20.);
        for(int i=0;i<58 && rows.length>1;i++){
            int sign=i%2==0?1:-1;
            double dt=seed(i+139)+t/320.*(4+i%5),f=dt-floor(dt);
            double d=(.02+.96*f)*(rows.length-1);
            float[] a=rows[(int)d],b=rows[(int)d+1];
            double x=edgeX(a,sign,t)*(1-d+(int)d)+edgeX(b,sign,t)*(d-(int)d);
            double y=a[0]*(1-d+(int)d)+b[0]*(d-(int)d);
            double size=.014+.03*seed(i*97+1);
            o.card(x+sign*(.022+seed(i*17+9)*.32*(.85+.19*sin(11*f+i))),1.24*y,z,size,size*1.54,
                   f*TAU,alpha(tint, (.38+.55*seed(i*91))*sin(PI*f)));
        }
    }
}
