package dev.eotp.edition.integration.dissolver.client;

import static java.lang.Math.*;

/**
 * Four inward-facing terminals feed a single field. Units are blocks relative to the cavity center.
 * Only the tick and the machine's position seed vary. Rendering a second viewport never resamples a bolt.
 * Kept free of game state so the same mesh can be replayed off-line.
 */
public final class DissolverField {
    private static final double TAU = PI * 2;
    private static final int WHITE = 0xffffffff;
    // All light is keyed to the current ChemLib output. No baked-in blue fringe on warm elements.
    private int tint, spark, hotCore;
    private static int brighten(int rgb, int whitePart) {
        int out = 0;
        for (int shift=0; shift<=16; shift+=8) {
            int c=(rgb>>>shift)&255;
            out |= (c + ((255-c)*whitePart + 127)/255)<<shift;
        }
        return 0xff000000 | out;
    }
    private static final V ZERO = new V(0, 0, 0), X = new V(1, 0, 0), Y = new V(0, 1, 0), Z = new V(0, 0, 1);
    private static final int SEGMENTS = 15;
    private static final double[] COS = new double[33], SIN = new double[33];
    static {
        for (int i = 0; i <= 32; i++) {
            COS[i] = cos(i * TAU / 32);
            SIN[i] = sin(i * TAU / 32);
        }
    }

    public record V(double x, double y, double z) {
        V plus(V b) { return new V(x+b.x, y+b.y, z+b.z); }
        V times(double k) { return new V(x*k, y*k, z*k); }
        V add(V b, double k) { return new V(x+b.x*k, y+b.y*k, z+b.z*k); }
        V cross(V b) { return new V(y*b.z-z*b.y, z*b.x-x*b.z, x*b.y-y*b.x); }
        double lengthSq() { return x*x+y*y+z*z; }
        V unit() { return times(1.0 / sqrt(max(1e-16, lengthSq()))); }
    }

    @FunctionalInterface public interface Vertex {
        void put(float x, float y, float z, int argb);
    }

    /** Render-thread scratch space, bounded and reused across controllers. Never hold a VertexConsumer across layers. */
    public static final class Mesh {
        private final float[] pos;
        private final int[] colors;
        private int size;
        private Mesh(int capacity) { pos = new float[3*capacity]; colors = new int[capacity]; }
        private void push(V v, int c) {
            pos[3*size]=(float)v.x; pos[3*size+1]=(float)v.y; pos[3*size+2]=(float)v.z;
            colors[size++]=c;
        }
        void quad(V a,V b,V c,V d,int start,int end) {
            push(a,start); push(b,start); push(c,end); push(d,end);
        }
        public int vertices() { return size; }
        public void emit(Vertex consumer) {
            for (int i=0; i<size; i++) consumer.put(pos[3*i],pos[3*i+1],pos[3*i+2],colors[i]);
        }
    }
    public final Mesh solid = new Mesh(8192), glow = new Mesh(16384);
    void clear() { solid.size = glow.size = 0; }
    private V right, up, forward;
    private boolean distant;
    private static int alpha(int rgb, double a) {
        return (rgb & 0xffffff) | ((int)(min(1,max(0,a))*255+.5) << 24);
    }
    private static double random(int s) {
        s = (s ^ (s >>> 16)) * 0x7feb352d;
        s = (s ^ (s >>> 15)) * 0x846ca68b;
        return ((s ^ (s >>> 16)) & 0x7fffffff) / 2147483648.0;
    }

    // The hard core writes depth. Each softer concentric gradient is additive, with no depth writes.
    private void radial(Mesh dst, V p, double rx, double ry, int center, int edge, int sides) {
        V a=p.add(right,rx);
        int step=32/sides;
        for(int i=step;i<=32;i+=step) {
            V b=p.add(right,rx*COS[i]).add(up,ry*SIN[i]);
            dst.quad(a,b,p,p,edge,center);
            a=b;
        }
    }

    private void segment(V p,V q,double width,int color,double light,boolean fork) {
        V axis=q.add(p,-1);
        V normal=axis.cross(forward);
        if(normal.lengthSq()<1e-9)normal=axis.cross(up);
        V n=normal.unit().times(width);
        V a=p.plus(n), b=q.plus(n), c=q.add(n,-1), d=p.add(n,-1);
        if(!fork) {
            solid.quad(a,b,c,d,spark,WHITE);
            // A second cross section keeps the core visible along shallow view angles.
            V m=axis.cross(n).unit().times(width*.84);
            solid.quad(p.plus(m),q.plus(m),q.add(m,-1),p.add(m,-1),WHITE,spark);
        } else glow.quad(a,b,c,d,alpha(spark,light),alpha(color,light*.7));
        double extent=fork?5.3:9.0;
        int hot=alpha(color,light*(fork?.56:.86)), cool=alpha(color,0);
        glow.quad(p,q,q.add(n,extent),p.add(n,extent),hot,cool);
        glow.quad(p,q,q.add(n,-extent),p.add(n,-extent),hot,cool);
    }

    private void bolt(V start, V end, int key, double width, double light, boolean wall) {
        V axis=end.add(start,-1);
        V u=axis.cross(abs(axis.y)<1.2?Y:X).unit(), v=axis.cross(u).unit();
        V prev=start;
        double noiseU=0,noiseV=0;
        int n=distant?9:SEGMENTS;
        for(int i=1;i<=n;i++){
            double k=i/(double)n;
            int t=key+i*8011;
            noiseU=noiseU*.53+random(t)-.5;
            noiseV=noiseV*.53+random(t+1)-.5;
            double spread=(wall?.41:.27)*sin(PI*k);
            V cur=start.add(axis,k).add(u,noiseU*spread).add(v,noiseV*spread);
            segment(prev,cur,width*(.75+.45*random(t+56)),tint,light,wall);
            if(!distant&&!wall&&i>1&&i<n-3&&random(t+17)<.14){
                V tip=cur;
                double side=random(t+443)>.5?1:-1;
                for(int j=0;j<3;j++){
                    V next=tip.add(axis,.027).add(u,side*(.045+.075*random(t+j+333)))
                            .add(v,.17*(random(t+j+29)-.5));
                    segment(tip,next,width*(.86-.2*j),tint,light*(1-.27*j),true);
                    tip=next;
                }
            }
            prev=cur;
        }
    }

    private void terminal(V direction, double time, int seed, double drive) {
        V start=direction.times(1.495);
        double phase=(time+random(seed+1)*13)/6.0;
        long generation=(long)floor(phase);
        double age=phase-generation;
        double power=drive*(.78+.22*cos(age*PI));
        bolt(start,ZERO,seed+(int)generation*12547,.014*power, power,false);
        if(!distant&&age<.32) {
            bolt(start,ZERO,seed+(int)(generation-1)*12547,.009,power*(1-age/.32),true);
        }
        radial(solid,start,.066,.066,hotCore,alpha(tint,1),16);
        radial(glow,start,.38,.38,alpha(tint,power),0,16);
        radial(glow,start,.195,.195,alpha(tint,power),0,16);
        radial(glow,start,.095,.095,alpha(spark,power),0,8);
    }

    // Staggered strays jump to a different point on the inner window every few ticks.
    private void stray(double t,int seed,double power) {
        int cycle=(int)floor(t/11);
        double age=t-cycle*11;
        if(age>=8)return;
        int k=seed+cycle*33331;
        V face=switch((int)(random(k)*3)) { case 0 -> X; case 1 -> Y; default -> Z; };
        V u=face==X?Z:X, v=face.cross(u);
        V target=face.times(random(k+51)<.5?2.44:-2.44)
              .add(u,(random(k+33)<.5?-1:1)*(.72+random(k+101)*.91)).add(v,random(k+74)*2.6-1.3);
        double light=power*(1-age/8);
        bolt(ZERO,target,k,.013,light,true);
        // Orient the contact flare parallel to the window. A screen-aligned flash leaks through the pane.
        for (int i=0; i<32; i+=4) {
            V a=target.add(u,.14*COS[i]).add(v,.14*SIN[i]);
            V b=target.add(u,.14*COS[i+4]).add(v,.14*SIN[i+4]);
            glow.quad(a,b,target,target,0,alpha(spark,.85*light));
        }
    }

    /** Sixteen distinct plasma envelopes. Interpolate between ticks, keeping the glints crisp. */
    private void nucleus(double tick, double drive, double finish, int material) {
        int frame=(int)floor(tick)&15;
        double f=tick-floor(tick);
        f=f*f*(3-2*f);
        int next=(frame+1)&15;
        double swell=(frame==9 ? 1-f : next==9 ? f : 0);
        double scale=drive*(1+.16*finish+.05*sin(tick*1.4)+.17*swell);
        int detail=distant?16:32;
        double r=.112*scale;
        radial(solid,ZERO,r,r,WHITE,spark,detail);
        radial(glow,ZERO,.255*scale,.255*scale,alpha(hotCore,.86),0,detail);
        radial(glow,ZERO,.44*scale,.44*scale,alpha(tint,.98),0,detail);
        radial(glow,ZERO,.76*scale,.76*scale,alpha(tint,.71),0,detail);
        radial(glow,ZERO,.91*scale,.91*scale,alpha(material,.38+.22*finish),0,detail);
        if(!distant) {
            for(int i=0; i<32; i++) {
                // Wind-swept, asymmetrical edges around a turbulent plasma envelope.
                double spread=(1-f)*random(frame*8953+i*57)+f*random(next*8953+i*57);
                double tip=scale*(.33+.25*spread+.26*pow(spread,5));
                double angle=i*TAU/32+.09*sin(tick*.4+i*17);
                V ray=right.times(cos(angle)).add(up,sin(angle));
                V side=up.times(cos(angle)).add(right,-sin(angle));
                V a=ray.times(.085*scale);
                V b=ray.times(tip);
                double skew=.048*sin(tick*.46+i);
                double width=(.026+.033*spread)*scale;
                glow.quad(a.add(side,width),a.add(side,-width),b.add(side,skew),b.add(side,skew),
                        alpha(i%5==1?spark:material,.28+.28*spread),0);
            }
        }
        double flare=scale*(.64+.34*swell+.13*sin(tick*.87));
        radial(glow,ZERO,flare,.024*scale,alpha(spark,.84),0,16);
        radial(glow,ZERO,.05*scale,.44*scale,alpha(tint,.64),0,16);
    }

    public void build(double tick, int seed, double fraction, int element, boolean sideAlongZ,
                      V screenRight, V screenUp, boolean far) {
        clear();
        tint = element & 0xffffff;
        spark = brighten(tint, 90);
        hotCore = brighten(tint, 185);
        right=screenRight; up=screenUp; forward=right.cross(up); distant=far;
        double load=.8+.2*min(1,max(0,fraction)*6);
        double finish=pow(min(1,max(0,(fraction-.82)/.18)),2);
        V side=sideAlongZ?Z:X;
        terminal(side,tick,seed+37,load);
        terminal(side.times(-1),tick,seed+787,load);
        terminal(Y,tick,seed+127,load);
        terminal(Y.times(-1),tick,seed+6719,load);
        if(!far){
            stray(tick,seed+611,load);
            stray(tick+5.5,seed+31415,load*.9);
        }
        nucleus(tick,load,finish,element);

        // Fixed orbital planes, varying inclinations. No random sampling tied to FPS.
        int particles=far?16:58;
        for(int i=0;i<particles;i++) {
            int key=seed+i*25867;
            double inc=TAU*random(key+3), az=TAU*random(key+13);
            double theta=random(key+87)*TAU+tick*(.042+.059*random(key+23))*(i%2==0?1:-1);
            double distance=.77+1.19*random(key+95);
            double a=cos(theta)*distance,b=sin(theta)*distance;
            V p=new V(a*cos(az)-b*sin(az)*cos(inc), b*sin(inc), a*sin(az)+b*cos(az)*cos(inc));
            if(abs(p.y)>1.44&&max(abs(p.x),abs(p.z))<.47)continue;
            if(abs(sideAlongZ?p.z:p.x)>1.44&&max(abs(sideAlongZ?p.x:p.z),abs(p.y))<.47)continue;
            double s=(.011+.022*random(key+717))*(far?1.5:1)*(.87+.13*sin(theta*7));
            int color=i%5==0?spark:tint;
            radial(solid,p,s,s,hotCore,alpha(color,1),4);
            radial(glow,p,s*4.1,s*4.1,alpha(tint,.8),0,8);
        }
    }
}
