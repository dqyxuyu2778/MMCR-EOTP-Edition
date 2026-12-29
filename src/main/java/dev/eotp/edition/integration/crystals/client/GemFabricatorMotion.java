package dev.eotp.edition.integration.crystals.client;

import dev.eotp.core.integration.crystals.client.GemTransmutation;
/**
 * Procedural gem-fabricator choreography. Units are blocks from the source gem centre.
 * Original 11 routes preserved. Index 11 animates the certus quartz dust recipe.
 * The dispatcher owns recipe filtering. No registry, timer, world or camera state here.
 */
public final class GemFabricatorMotion {
    private GemFabricatorMotion() {}
    private static final double TAU = Math.PI * 2;
    private static final int GOLD = 0xffce72, PALE = 0xfff2cd;
    private static final int[] SHADOW = {0x7440ba, 0x770c38, 0x103286, 0x00614a, 0x09628e, 0x16637e, 0x0f5142, 0x52187e, 0x85182c, 0x4c4a61, 0xa64f18, 0x294057};
    private static final int[] HUE = {0xbd8dff, 0xf02452, 0x2268fa, 0x0bc982, 0x24d6ec, 0x17d2cc, 0x32d549, 0xb835f3, 0xfa502e, 0xacb6c4, 0xf4a913, 0x7da9d2};
    private static final int[] FACET = {0xedcbff, 0xff7893, 0x65bdff, 0x6cffa7, 0x8dffff, 0x45f4e6, 0x72f658, 0xe199ff, 0xff784a, 0xe5eff4, 0xffce2c, 0xace9ff};
    private static final int[] LIGHT = {0xffeefe, 0xfff0d3, 0xe0faff, 0xe5ffcf, 0xf7ffff, 0xd9fffc, 0xdeffad, 0xfff7ff, 0xfff6eb, 0xffffff, 0xfff6b1, 0xfeffff};
    private static final double[] TURNS = {1.45, 0.81, -0.78, 0.5, -0.62, 0.3, -0.24, 0.22, 0.34, -0.38, 3.9, 0.83};
    private static final double[] BEATS = {2, 4, 3, 3, 2, 4, 3, 5, 4, 3, 3, 4};

    private static double smooth(double a, double b, double x) {
        double s = Math.clamp((x-a)/(b-a), 0, 1);
        return s*s*(3-2*s);
    }
    private static double phase(double v) { return v-Math.floor(v); }
    private static double wave(double v) { return .5-.5*Math.cos(v*TAU); }
    private static int c(int rgb, double alpha) {
        return ((int)Math.floor(255*Math.clamp(alpha,0,1)) << 24) | rgb;
    }

    // Local upright planes tangent to a cylinder. u is tangential and v is vertical.
    private static void mark(GemTransmutation.Mesh o, double a, double r, double u, double v, int shade) {
        o.vertex(Math.cos(a)*r-Math.sin(a)*u,v,Math.sin(a)*r+Math.cos(a)*u,shade);
    }

    private static void pane(GemTransmutation.Mesh o, double a, double r, double y,
            double x0,double y0,double x1,double y1,double x2,double y2,double x3,double y3,
            int c0,int c1,int c2,int c3) {
        if (((c0|c1|c2|c3)>>>24)==0) return;
        mark(o,a,r,x0,y+y0,c0); mark(o,a,r,x1,y+y1,c1);
        mark(o,a,r,x2,y+y2,c2); mark(o,a,r,x3,y+y3,c3);
    }

    private static void line(GemTransmutation.Mesh o, double a,double r,double y,
            double x0,double y0,double x1,double y1,double w0,double w1,int lo,int hi) {
        double dx=x1-x0, dy=y1-y0, d=Math.sqrt(dx*dx+dy*dy);
        if (d < .00001) return;
        double u=dy/d, v=-dx/d;
        pane(o,a,r,y,x0-u*w0,y0-v*w0,x0+u*w0,y0+v*w0,x1+u*w1,y1+v*w1,x1-u*w1,y1-v*w1,lo,lo,hi,hi);
    }

    // Two ends of a curved ribbon. A small radial width keeps horizontal arcs legible from above.
    private static void arc(GemTransmutation.Mesh o,
            double a,double r,double y,double dr,double dy,int lo,
            double b,double s,double z,double ds,double dz,int hi) {
        if (((lo|hi)>>>24)==0) return;
        mark(o,a,r-dr,0,y-dy,lo); mark(o,a,r+dr,0,y+dy,lo);
        mark(o,b,s+ds,0,z+dz,hi); mark(o,b,s-ds,0,z-dz,hi);
    }

    private static void spark(GemTransmutation.Mesh o, double a,double r,double y,double x,
            double size,int tint,int tip,double alpha) {
        int mid=c(tip,alpha), edge=c(tint,alpha*.64);
        pane(o,a,r,y,x,size,x+size*.24,0,x,-size,x-size*.24,0,edge,mid,edge,mid);
        pane(o,a,r+.001,y,x+size*.79,0,x,size*.14,x-size*.79,0,x,-size*.14,edge,mid,edge,mid);
    }

    // An octahedron with separately shaded triangular faces, never a screen-facing sprite.
    private static void gem(GemTransmutation.Mesh o, int i, double a,double r,double y,
            double w,double h,double spin,double alpha) {
        if (alpha<.008 || w<.001) return;
        double x=Math.cos(a)*r, z=Math.sin(a)*r;
        for (int j=0;j<4;j++) {
            double p=spin+TAU*j/4, q=p+TAU/4, u=x+Math.cos(p)*w, v=z+Math.sin(p)*w;
            double m=x+Math.cos(q)*w, n=z+Math.sin(q)*w;
            int gloss=c(j==0?LIGHT[i]:j==1?FACET[i]:j==2?HUE[i]:SHADOW[i],alpha);
            int shade=c(j==3?HUE[i]:j==0?FACET[i]:SHADOW[i],alpha);
            o.vertex(x,y+h,z,c(LIGHT[i],alpha)); o.vertex(u,y,v,gloss);
            o.vertex(m,y,n,gloss); o.vertex(x,y+h,z,c(LIGHT[i],alpha));
            o.vertex(x,y-h*1.08,z,c(SHADOW[i],alpha)); o.vertex(m,y,n,shade);
            o.vertex(u,y,v,gloss); o.vertex(x,y-h*1.08,z,c(SHADOW[i],alpha));
        }
    }

    private static void seal(GemTransmutation.Mesh o,int i,double t,double g,double k,double alpha) {
        // Four tiny travelling registration marks, followed by a single face pulse at the end.
        double rise=-.414+.828*(wave(t*1.3)*(1-g)+g), f=(t-.932)/.033;
        double hit=Math.exp(-f*f)*alpha;
        int thin=c(LIGHT[i],alpha*.8), rim=c(HUE[i],.58*alpha);
        for (int j=0;j<4;j++) {
            double a=j*TAU/4;
            for(int s=-1;s<=1;s+=2) {
                double x=s*.496, d=s*(.12+.23*g);
                line(o,a,.505,rise,x,0,x-d,0,.012,.004,thin,rim);
                line(o,a,.505,rise,x,0,x,-.066,.012,.005,thin,rim);
            }
            if(hit>.005) {
                pane(o,a,.504,0,-.5,.5,.5,.5,.5,-.5,-.5,-.5,c(FACET[i],hit*.54),c(LIGHT[i],hit*.4),c(HUE[i],hit*.26),c(FACET[i],hit*.48));
            }
        }
        // Broken gold foot-ring hangs clear of both pedestals. Its knots rotate against the main motif.
        for (int j=0;j<24;j++) {
            if(j%6==0) continue;
            double a=-t*1.16+TAU*j/24, b=a+TAU/24, r=.917-.064*g, y=-.692*k;
            int lo=c(j%6==1?PALE:GOLD,.60*alpha), hi=c(GOLD,(j%6==5?.16:.56)*alpha);
            arc(o,a,r,y,.006,.012,lo,b,r,y,.006,.012,hi);
        }
        for(int j=0;j<4;j++) {
            double a=-t*1.16+TAU*j/4+TAU/48;
            spark(o,a,.92-.064*g,-.692*k,0,.073*k,HUE[i],PALE,alpha);
        }
    }

    private static void crown(GemTransmutation.Mesh o,int i,double t,double b,double rot,double g,double k,double alpha) {
        double r=1.04-.164*g;
        for(int j=0;j<6;j++) {
            double a=rot+j*TAU/6, p=phase(b-j/6.0);
            double lift=.13*Math.pow(wave(p),3)+.086*Math.pow(wave(2*p+.18),5);
            double y=(-.21+.05*Math.sin(b*TAU))*k, h=(.44+lift)*k;
            double w=.445*k;
            int base=c(SHADOW[i],alpha*.82), ruby=c(HUE[i],alpha*.84);
            int rim=c(FACET[i],alpha*.94), hot=c(LIGHT[i],alpha);
            pane(o,a,r,y,-w,0,0,h,0,.115*k,0,.115*k,ruby,rim,base,base);
            pane(o,a,r,y,w,0,0,h,0,.115*k,0,.115*k,base,ruby,rim,rim);
            for(int s=-1;s<=1;s+=2) {
                line(o,a,r+.005,y,s*w,0,0,h,.011,.016,c(GOLD,alpha),hot);
                line(o,a,r+.006,y,s*w,-.05*k,0,.053*k,.008,.012,c(GOLD,alpha*.7),rim);
            }
            arc(o,a-.52,r+.087*k,y-.057*k,.008,.011,rim,a,r+.087*k,y+.038*k,.008,.011,c(GOLD,alpha));
            arc(o,a,r+.087*k,y+.038*k,.008,.011,c(GOLD,alpha),a+.52,r+.087*k,y-.057*k,.008,.011,rim);
            gem(o,i,a,r+.045,y+h+.024*k,.092*k,.17*k,rot*4+j,alpha);
            spark(o,a,r+.061,y+h+.208*k,0,(.048+lift*.5)*k,FACET[i],PALE,alpha);
        }
    }

    private static void tide(GemTransmutation.Mesh o,int i,double t,double b,double rot,double g,double k,double alpha) {
        for(int s=-1;s<=1;s+=2) {
            for(int j=0;j<48;j++) {
                double a=rot*s+TAU*j/48, d=a+TAU/48;
                double p=a*2+TAU*b*.66, q=d*2+TAU*b*.66;
                double r=1.063+.092*s*Math.cos(p)*k-.19*g, rr=1.063+.092*s*Math.cos(q)*k-.19*g;
                double y=s*.54*Math.sin(p)*k,z=s*.54*Math.sin(q)*k;
                double w=(.047+.042*wave(j/16.0))*k,v=(.047+.042*wave((j+1)/16.0))*k;
                int deep=c(s==1?HUE[i]:FACET[i],.68*alpha), light=c(s==1?FACET[i]:LIGHT[i],.95*alpha);
                arc(o,a,r,y,.024,w,deep,d,rr,z,.024,v,deep);
                arc(o,a,r+.01,y+w,.012,.012,light,d,rr+.01,z+v,.012,.012,light);
                if(j%16<11) arc(o,a,r-.014,y-w-.048*k,.01,.008,c(PALE,alpha*.74),d,rr-.014,z-v-.048*k,.01,.008,c(FACET[i],alpha*.75));
                if(j%16==0) {
                    gem(o,i,a,r+.046,y,.105*k,.157*k,rot*3+j*.32,alpha);
                    spark(o,a,r+.035,y+.182*k,0,.07*k,FACET[i],PALE,alpha);
                }
            }
        }
    }

    private static void leaf(GemTransmutation.Mesh o,int i,double t,double b,double rot,double g,double k,double alpha) {
        for(int j=0;j<4;j++) {
            double a=rot+TAU*j/4, u=.64+.36*wave(b+j*.5), y=-.50*k, r=1.045-.17*g;
            for(int s=-1;s<=1;s+=2) {
                double lean=s*.305*k, v=a+lean, d=r*Math.cos(lean), x=-r*Math.sin(lean);
                double w=s*.6*u*k, h=(s==1?.79:.63)*u*k;
                int root=c(SHADOW[i],.83*alpha), body=c(HUE[i],.81*alpha), top=c(FACET[i],.94*alpha);
                pane(o,v,d,y,x,0,x+w*.15,h*.66,x+w,h,x+w*.5,h*.32,root,body,top,body);
                pane(o,v,d+.002,y,x,0,x+w*.49,h*.56,x+w,h,x+w*.5,h*.32,body,top,top,root);
                line(o,v,d+.009,y,x,0,x+w*.49,h*.56,.014,.008,c(GOLD,alpha),c(LIGHT[i],alpha));
                line(o,v,d+.007,y,x+w*.49,h*.56,x+w,h,.009,.002,c(LIGHT[i],alpha),top);
                line(o,v,d+.007,y,x+w*.15,h*.66,x+w,h,.009,.006,top,c(LIGHT[i],alpha));
                line(o,v,d+.009,y,x+w*.35,h*.41,x+w*.33,h*.64,.009,.003,top,c(LIGHT[i],alpha));
                double f=phase(b*.77+j*.25+s*.12);
                spark(o,v,d+.022,y+h+.29*f*k,x+w*.85,.099*Math.sin(Math.PI*f)*k,HUE[i],PALE,alpha);
                spark(o,v,d+.011,y+h,x+w,.055*k,HUE[i],PALE,alpha*.9);
            }
            double tip=y+1.14*u*k;
            line(o,a,r+.008,0,0,y,0,tip,.017,.009,c(HUE[i],alpha),c(PALE,alpha));
            gem(o,i,a,r+.016,tip,.105*k,.215*u*k,rot*3+j,alpha);
        }
    }

    private static void cut(GemTransmutation.Mesh o,int i,double t,double b,double rot,double g,double k,double alpha) {
        for(int j=0;j<4;j++) {
            double a=rot+j*TAU/4, r=1.015-.138*g, pulse=wave(b+.5*j);
            double h=(.51+.25*pulse)*k,w=(.56-.135*pulse)*k;
            for(int s=-1;s<=1;s+=2) {
                double p=a+s*(.036+.19*(1-pulse))*k, d=r+s*.057*k;
                for(int m=-1;m<=1;m+=2) {
                    int top=c(s==1?LIGHT[i]:FACET[i],alpha), side=c(s==1?FACET[i]:HUE[i],alpha);
                    line(o,p,d,0,m*w,0,0,h,.018,.012,side,top);
                    line(o,p,d,0,m*w,0,0,-h,.009,.018,top,side);
                    pane(o,p,d,0,m*w,0,0,h,0,h*.71,m*w*.71,0,c(HUE[i],alpha*.10),c(LIGHT[i],alpha*.46),c(FACET[i],alpha*.18),c(HUE[i],alpha*.26));
                }
            }
            gem(o,i,a,r,0,.169*k,.328*k,TAU*(t*3.7+j*.12),alpha);
            spark(o,a,r+.055,h,0,.102*k,FACET[i],PALE,alpha);
            spark(o,a,r+.055,-h,0,.081*k,HUE[i],LIGHT[i],alpha);
        }
    }

    private static void wings(GemTransmutation.Mesh o,int i,double t,double b,double rot,double g,double k,double alpha) {
        // Pairs of four overlapping quills. The tips follow the roots by a fraction of a beat.
        for(int j=0;j<2;j++) {
            double a=rot+TAU*(.113+.5*j), r=.938-.067*g, y=(-.13+.14*Math.sin(TAU*b))*k;
            for(int s=-1;s<=1;s+=2) {
                for(int m=3;m>=0;m--) {
                    double lift=wave(b-.035*m), w=s*(.99-.125*m-.11*lift)*k;
                    double h=(.195-.18*m+.57*lift)*k, u=s*(.16-.02*m)*k;
                    double lean=s*(.41-.052*m)*k, v=a+lean, x=-r*Math.sin(lean);
                    double y0=(.126-.082*m)*k, d=r*Math.cos(lean)+m*.012;
                    int base=c(SHADOW[i],alpha), blue=c(HUE[i],alpha*.9), bright=c(FACET[i],alpha), tip=c(LIGHT[i],alpha);
                    pane(o,v,d,y,x+u,y0,x+w*.58,h*.65+.089*k,x+w,h,x+w*.63,h*.53-.026*k,base,blue,tip,bright);
                    line(o,v,d+.004,y,x+u,y0,x+w*.58,h*.65+.089*k,.01,.013,blue,tip);
                    line(o,v,d+.004,y,x+w*.58,h*.65+.089*k,x+w,h,.012,.002,tip,bright);
                    line(o,v,d+.006,y,x+u,y0,x+w*.75,h*.81,.018,.003,bright,tip);
                    if(m%2==0) spark(o,v,d,y+h-.055*k,x+w+s*.065*k,.075*k,FACET[i],PALE,alpha);
                }
                line(o,a,r+.06,y,s*.10*k,0,s*.29*k,.245*k,.024,.011,c(GOLD,alpha),c(PALE,alpha));
                line(o,a,r+.06,y,s*.10*k,0,s*.24*k,-.225*k,.015,.006,c(GOLD,alpha),c(FACET[i],alpha));
            }
            gem(o,i,a,r+.064,y,.122*k,.258*k,rot*2.7,alpha);
            for (int m=0;m<3;m++) {
                double p=phase(b*.78+m/3.0);
                spark(o,a,r+.022,y-(.29+.48*p)*k,.12*Math.sin(p*TAU)*k,.075*k*Math.sin(Math.PI*p),HUE[i],PALE,alpha);
            }
        }
    }

    private static void watch(GemTransmutation.Mesh o,int i,double t,double b,double rot,double g,double k,double alpha) {
        for(int j=0;j<3;j++) {
            double a=rot+TAU*(.328+j/3.0), r=1.038-.155*g, y=.112*Math.sin((b+j/3.0)*TAU)*k;
            double blink=1-.955*Math.pow(wave(b+j*.18),14), h=.296*k*blink;
            double eye=.137*Math.sin(TAU*(b*.71+j*.33))*k;
            for(int m=0;m<12;m++) {
                double f=m/12.0,d=(m+1)/12.0;
                double x0=(f-.5)*1.33*k,x1=(d-.5)*1.33*k;
                double y0=h*Math.sin(Math.PI*f), y1=h*Math.sin(Math.PI*d);
                int edge=c(HUE[i],.81*alpha), mid=c(SHADOW[i],.91*alpha), rim=c(FACET[i],alpha);
                pane(o,a,r,y,x0,y0,x1,y1,x1,-y1,x0,-y0,edge,edge,mid,mid);
                line(o,a,r+.004,y,x0,y0,x1,y1,.016*k,.016*k,rim,rim);
                line(o,a,r+.004,y,x0,-y0,x1,-y1,.010*k,.010*k,edge,rim);
                if (m>0 && m<11) line(o,a,r+.005,y,x0,y0+.056*k,x1,y1+.056*k,.008,.008,c(GOLD,alpha*.84),c(PALE,alpha*.86));
            }
            int iris=c(LIGHT[i],alpha), green=c(FACET[i],alpha), dark=c(0x08162a,alpha);
            pane(o,a,r+.012,y,eye,.94*h,eye+.16*blink*k,0,eye,-.94*h,eye-.16*blink*k,0,iris,green,iris,green);
            pane(o,a,r+.016,y,eye,.87*h,eye+.047*blink*k,0,eye,-.87*h,eye-.047*blink*k,0,dark,dark,dark,dark);
            spark(o,a,r+.019,y+.25*h,eye+.048*blink*k,.04*k*blink,HUE[i],PALE,alpha);
            for(int s=-1;s<=1;s+=2) {
                line(o,a,r+.006,y,s*.51*k,.156*k,s*.657*k,.37*k,.027,.001,green,c(GOLD,alpha));
            }
            line(o,a,r+.009,y,0,h+.026*k,0,h+.185*k,.034*k,.002,iris,c(GOLD,alpha));
            double drop=phase(b+j*.18-.47), z=y-h-(.088+.49*drop*drop)*k;
            gem(o,i,a,r,z,.061*k,.136*k,rot*5,alpha*(1-smooth(.6,.99,drop))*smooth(0,.17,drop));
        }
    }

    private static void compass(GemTransmutation.Mesh o,int i,double t,double b,double rot,double g,double k,double alpha) {
        double r=1.105-.211*g, step=Math.floor(b)+smooth(.16,.72,phase(b)), lock=wave(.99*phase(b));
        double az=rot+step*TAU/4, y=-.043*k;
        for(int j=0;j<48;j++) {
            double a=rot+TAU*j/48, d=a+TAU/48, h=(j%12==0?.138:j%3==0?.08:.033)*k;
            int low=c(HUE[i],alpha*.80), bright=c(j%12==0?PALE:FACET[i],alpha);
            arc(o,a,r,y,.013,.009,low,d,r,y,.013,.009,bright);
            arc(o,a,r,y,.004,h,bright,a+.018,r,y,.004,h,bright);
            if(j%3!=2) arc(o,a,r+.077*k,y-.16*k,.01,.008,bright,d,r+.077*k,y-.16*k,.01,.008,c(GOLD,alpha*.67));
        }
        for(int j=0;j<4;j++) {
            double a=az+j*TAU/4, d=r+.058, h=(j==0?.74:j==2?.61:.48)*k, w=.176*k;
            int hot=c(j==0?GOLD:LIGHT[i],alpha), mid=c(FACET[i],alpha), low=c(SHADOW[i],alpha);
            pane(o,a,d,y,-w,0,0,h,0,-h*.56,0,-h*.56,mid,hot,low,low);
            pane(o,a,d,y,w,0,0,h,0,-h*.56,0,-h*.56,low,mid,mid,mid);
            line(o,a,d+.003,y,-w,0,0,h,.009,.008,mid,hot);
            line(o,a,d+.003,y,w,0,0,-h*.56,.008,.01,hot,mid);
            for(int s=-1;s<=1;s+=2) {
                line(o,a,d+.015,y,s*w*.6,.40*h,s*w*1.65,.11*h,.027,.004,hot,mid);
                line(o,a,d+.015,y,s*w*1.65,.11*h,s*w*.88,-.052*h,.008,.014,mid,hot);
            }
            gem(o,i,a,d+.032,y,.075*k,.117*k,rot*4,alpha);
            spark(o,a,d,y+h+.068*k,0,(.095-.055*lock)*k,HUE[i],PALE,alpha);
        }
    }

    private static void bevel(GemTransmutation.Mesh o,double a,double r,double thickness,
            double u0,double y0,double u1,double y1,int lit,int shadow) {
        mark(o,a,r,u0,y0,lit); mark(o,a,r,u1,y1,lit);
        mark(o,a,r-thickness,u1,y1,shadow); mark(o,a,r-thickness,u0,y0,shadow);
    }
    private static void strike(GemTransmutation.Mesh o,int i,double t,double b,double rot,double g,double k,double alpha) {
        for(int j=0;j<4;j++) {
            double a=rot+j*TAU/4,r=1.125-.189*g,p=phase(b+j*.5);
            double lift=smooth(.09,.69,p)*(1-smooth(.73,.971,p));
            double y=(-.428+.836*lift)*k, w=.288*k,h=.193*k,d=.215*k;
            int shade=c(SHADOW[i],alpha), red=c(HUE[i],alpha), glint=c(FACET[i],alpha), hot=c(LIGHT[i],alpha);
            bevel(o,a,r,d,-w,y+h,w,y+h,hot,red);
            bevel(o,a,r,d,-w*.53,y-h,w*.53,y-h,glint,shade);
            for (int s=-1;s<=1;s+=2) {
                bevel(o,a,r,d,s*w,y+h,s*w,y-h*.63,red,shade);
                bevel(o,a,r,d,s*w,y-h*.63,s*w*.53,y-h,hot,red);
            }
            pane(o,a,r-d,y,-w,h,w,h,w,-.63*h,-w,-.63*h,red,glint,shade,red);
            pane(o,a,r,y,-w,h,w,h,w,-.63*h,-w,-.63*h,glint,red,shade,red);
            pane(o,a,r,y,-w,-.63*h,w,-.63*h,.53*w,-h,-.53*w,-h,glint,hot,red,glint);
            line(o,a,r+.006,y,-w,h,w,h,.014,.014,c(GOLD,alpha),hot);
            for(int s=-1;s<=1;s+=2) {
                line(o,a,r+.009,y,s*w,-.63*h,s*w,h,.014,.009,glint,hot);
                line(o,a,r+.01,y,s*.74*w,.51*h,0,-.44*h,.024,.016,hot,c(GOLD,alpha));
                double len=(.21+.20*smooth(.73,.95,p))*k;
                line(o,a,r,y,s*w*.72,h,s*w*.72,h+len,.032,.002,red,c(FACET[i],.18*alpha));
            }
            line(o,a,r-d*.5,y,0,h,0,h+.271*k,.051*k,.043*k,hot,red);
            gem(o,i,a,r-d*.5,y+h+.231*k,.097*k,.163*k,rot*4,alpha);
            double q=Math.min(1,phase(p+.03)*2.67), blast=(1-q)*alpha;
            if(blast>.005) {
                for(int m=0;m<8;m++) {
                    double x=a+(m-4)*.14*q, z=x+.14*q;
                    arc(o,x,r+.148*q*k,-.64*k,.041*(1-q),.026*(1-q),c(LIGHT[i],blast),z,r+.148*q*k,-.64*k,.041*(1-q),.026*(1-q),c(FACET[i],blast));
                }
                for(int m=-2;m<=2;m++) {
                    spark(o,a,r+.139*k,(-.62+.58*Math.sin(Math.PI*q)*(.75+.25*Math.cos(m*3)))*k,m*.252*q*k,.147*k*(1-q),HUE[i],LIGHT[i],blast);
                }
            }
        }
    }

    private static void guard(GemTransmutation.Mesh o,int i,double t,double b,double rot,double g,double k,double alpha) {
        for(int j=0;j<6;j++) {
            double p=wave(b-j/6.0),a=rot+TAU*j/6,r=1.081-.183*g;
            double y=.12*(1-2*p)*k, w=(.436+.093*p)*k,h=(.50+.08*p)*k;
            int dark=c(SHADOW[i],.74*alpha), steel=c(HUE[i],.71*alpha), pale=c(FACET[i],alpha), top=c(LIGHT[i],alpha);
            for(int s=-1;s<=1;s+=2) {
                int edge=c(GOLD,(.63+.37*p)*alpha);
                pane(o,a,r,y,0,h,s*w,h*.69,s*w,-.19*h,0,-h,s==1?steel:pale,steel,dark,s==1?dark:steel);
                line(o,a,r+.004,y,0,h,s*w,h*.69,.016,.01,top,edge);
                line(o,a,r+.004,y,s*w,h*.69,s*w,-.19*h,.011,.011,edge,pale);
                line(o,a,r+.004,y,s*w,-.19*h,0,-h,.011,.017,pale,top);
                line(o,a,r+.008,y,s*w*.62,.43*h,s*w*.62,-.08*h,.013,.009,top,edge);
                line(o,a,r+.008,y,s*w*.62,-.08*h,0,-.635*h,.011,.012,edge,pale);
            }
            line(o,a,r+.01,y,0,h,0,-h,.016,.008,top,dark);
            gem(o,i,a,r+.052,y+.105*k,.094*k,.161*k,rot*3+j,alpha);
            spark(o,a,r+.1,y+.208*k,0,.106*k*p,GOLD,PALE,alpha);
        }
    }

    private static void sprint(GemTransmutation.Mesh o,int i,double t,double b,double rot,double g,double k,double alpha) {
        for(int j=0;j<3;j++) {
            double a=rot+TAU*j/3+.67*g,r=1.129-.235*g, y=.465*Math.sin(TAU*(b+j/3.0))*k;
            for(int m=0;m<17;m++) {
                double f=m/17.0, q=(m+1)/17.0, u=a-f*1.43-.235,v=a-q*1.43-.235;
                double z=.465*Math.sin(TAU*(b+j/3.0)-f*.97)*k,zz=.465*Math.sin(TAU*(b+j/3.0)-q*.97)*k;
                double w=(1-f)*k, h=(1-q)*k;
                arc(o,u,r,z,.036*w,.083*w,c(HUE[i],.80*w*alpha),v,r,zz,.036*h,.083*h,c(FACET[i],.66*h*alpha));
                arc(o,u,r+.018,z,.014*w,.017*w,c(LIGHT[i],w*alpha),v,r+.018,zz,.014*h,.017*h,c(FACET[i],h*alpha));
                if(m%6<4) arc(o,u,r-.038,z-.109*k,.006*w,.014*w,c(GOLD,w*alpha),v,r-.038,zz-.109*k,.006*h,.014*h,c(LIGHT[i],h*alpha));
            }
            for(int m=0;m<2;m++) {
                double u=(.204-.198*m)*k;
                for(int s=-1;s<=1;s+=2) {
                    line(o,a,r,y,u-.246*k,s*.199*k,u,0,.027*k,.057*k,c(HUE[i],alpha),c(m==0?LIGHT[i]:FACET[i],alpha));
                    line(o,a,r+.006,y,u-.219*k,s*.208*k,u+.027*k,0,.005,.009,c(FACET[i],alpha),c(LIGHT[i],alpha));
                }
            }
            gem(o,i,a+.284*k,r,y,.078*k,.115*k,rot*1.7,alpha);
        }
    }

    // A quartz prism grows from its root. All six vertical faces and the cap have physical depth.
    // The offset of the tip uses the same tangent basis as its root, even during the final turn.
    private static void quartz(GemTransmutation.Mesh o,int i,double a,double r,double y,double u,
            double width,double height,double lean,double twist,double gleam,double alpha) {
        if (width<.0008 || height<.002 || alpha<.006) return;
        double shoulder=height*.72;
        for(int face=0;face<6;face++) {
            double p=twist+face*TAU/6, q=p+TAU/6;
            double s=width*Math.cos(p), t=width*Math.cos(q);
            double v=width*Math.sin(p), w=width*Math.sin(q);
            int foot=c(face%3==0?SHADOW[i]:0x3c5f80,alpha);
            int edge=c(face%3==0?0x6c90b3:face%3==1?FACET[i]:0x8abbef,alpha*.97);
            int cap=c(face%3==0?HUE[i]:face%3==1?0xdaffff:FACET[i],alpha);
            int tip=c(LIGHT[i],alpha);
            mark(o,a,r+.60*s,u+.60*v,y,foot);
            mark(o,a,r+.60*t,u+.60*w,y,foot);
            mark(o,a,r+t,u+w+lean*.72,y+shoulder,edge);
            mark(o,a,r+s,u+v+lean*.72,y+shoulder,edge);
            mark(o,a,r+s,u+v+lean*.72,y+shoulder,cap);
            mark(o,a,r+t,u+w+lean*.72,y+shoulder,cap);
            mark(o,a,r,u+lean,y+height,tip);
            mark(o,a,r,u+lean,y+height,tip);
        }
        // A sliding specular strip follows the outward face of the prism.
        double faceRadius=r+width*.92, x=u+lean*.72;
        line(o,a,faceRadius,y,u,.12*height,x,.72*height,width*.026,width*.06,
            c(FACET[i],alpha*.29),c(LIGHT[i],alpha*(.55+.45*gleam)));
        spark(o,a,r+.004,y+height,u+lean,width*(.19+.64*gleam),FACET[i],LIGHT[i],alpha*gleam);
    }

    // Two groups of sixteen grains. Four grains from each group land at each of four roots.
    // Motion is sampled from recipe progress. There are no independently ticking particles.
    private static void certus(GemTransmutation.Mesh o,int i,double t,double b,double rot,double g,double k,double alpha) {
        double radius=1.074-.197*g;
        for(int j=0;j<4;j++) {
            double a=rot+j*TAU/4, beat=wave(b-j*.25);
            double rise=smooth(.088+.018*j,.35+.018*j,t), scale=k*rise;
            double floor=(-.367+.041*beat)*k;
            double w=.384*scale,h=.176*scale,d=.127*scale;
            double rootAlpha=alpha*rise;
            int sky=c(0x212222,rootAlpha), slate=c(0x3a423a,rootAlpha), blue=c(SHADOW[i],rootAlpha);
            int rim=c(0x708cba,rootAlpha), dot=c(0xa1ff9c,rootAlpha);
            if(scale>.002) {
                // Dark skystone has a bevelled base and a narrow blue-green seam.
                bevel(o,a,radius+d,2*d,-w,floor,w,floor,rim,blue);
                bevel(o,a,radius+d,2*d,-.53*w,floor-h,.53*w,floor-h,sky,slate);
                for(int s=-1;s<=1;s+=2) {
                    bevel(o,a,radius+d,2*d,s*w,floor,s*.53*w,floor-h,slate,blue);
                    pane(o,a,radius+s*d,floor,-w,0,w,0,.53*w,-h,-.53*w,-h,blue,slate,sky,sky);
                    line(o,a,radius+s*(d+.002),floor,-w,0,-.31*w,-.32*h,.012*scale,.009*scale,rim,dot);
                    line(o,a,radius+s*(d+.002),floor,-.31*w,-.32*h,.14*w,-.21*h,.009*scale,.004*scale,dot,rim);
                }
            }
            for(int s=-1;s<=1;s+=2) {
                double bright=s>0?1:.83;
                int head=s>0?LIGHT[i]:0xa1ff9c, tail=s>0?HUE[i]:0x708cba;
                for(int m=0;m<4;m++) {
                    double delay=.033*m+.012*j;
                    double p=smooth(.015+delay,.425+delay,t);
                    double fade=alpha*(1-smooth(.88,1,p));
                    if(fade<.005) continue;
                    double angle=a+s*(1-p)*(1.92+m*.393+.22*j);
                    double r=radius+(.195+.052*wave(.32*m+b))*(1-p);
                    double y=floor*p+(s==1?.76+.07*m:-.70-.077*m)*(1-p)*k;
                    double size=(.049+.009*wave(.42*m+b))*k;
                    int hot=c(head,fade*bright),dark=c(tail,fade);
                    double trail=s*(.091+.061*(1-p));
                    arc(o,angle+trail,r+.019,y+s*.029,.003,.006,c(tail,.03*fade),
                        angle,r,y,.010,.019,hot);
                    pane(o,angle,r,y,0,size,size,0,0,-size,-size,0,hot,dark,hot,dark);
                    mark(o,angle,r,0,y+size,hot); mark(o,angle,r+size,0,y,dark);
                    mark(o,angle,r,0,y-size,hot); mark(o,angle,r-size,0,y,dark);
                }
            }
            // The middle prism appears first. Two smaller tips emerge on alternating beats.
            for(int m=-1;m<=1;m++) {
                double start=(m==0?.195:m==1?.317:.39)+.014*j;
                double grow=smooth(start,start+.244,t);
                double shine=Math.pow(wave(b-.15*m-.25*j),5);
                double width=(m==0?.143:.092)*k*grow;
                double height=(m==0?.902+.054*beat:m==1?.577:.468)*k*grow;
                quartz(o,i,a,radius+.019*m,floor,m*.212*scale,width,height,
                    m*.175*k*grow,.56*Math.sin(TAU*(t+.165*m)),shine,alpha*grow);
            }
            double scan=smooth(.415,.665,t)*(1-smooth(.81,.935,t));
            if(scan>.003) {
                // Curved tracks run between the four clusters. Only the tips of the tracks are gold.
                for(int m=0;m<8;m++) {
                    double f=m/8.0,q=(m+1)/8.0,u=a+.36+.846*f,v=a+.36+.846*q;
                    double y=floor+(.087+.164*Math.sin(Math.PI*f))*k;
                    double z=floor+(.087+.164*Math.sin(Math.PI*q))*k;
                    double light=.35+.65*wave(f-2*b);
                    arc(o,u,radius,y,.011*k,.010*k,c(FACET[i],alpha*scan*light),
                        v,radius,z,.011*k,.010*k,c(m==7?PALE:LIGHT[i],alpha*scan*light));
                }
            }
        }
    }

    public static void draw(GemTransmutation.Mesh out, int index, double tick, double duration) {
        if(index<0 || index>11 || !(duration>0) || !Double.isFinite(tick) || !Double.isFinite(duration)) return;
        if(index==0) { GemTransmutation.draw(out,tick,duration); return; }
        double t=Math.clamp(tick/duration,0,1);
        double alpha=smooth(0,.082,t)*(1-smooth(.937,1,t));
        if(alpha<.001) return;
        double g=smooth(.805,.975,t);
        double k=(.34+.66*smooth(0,.125,t))*(1-.58*g);
        double rot=TAU*TURNS[index]*(t+.089*g);
        double b=t*BEATS[index];
        seal(out,index,t,g,k,alpha);
        switch(index) {
            case 1: crown(out,index,t,b,rot,g,k,alpha); break;
            case 2: tide(out,index,t,b,rot,g,k,alpha); break;
            case 3: leaf(out,index,t,b,rot,g,k,alpha); break;
            case 4: cut(out,index,t,b,rot,g,k,alpha); break;
            case 5: wings(out,index,t,b,rot,g,k,alpha); break;
            case 6: watch(out,index,t,b,rot,g,k,alpha); break;
            case 7: compass(out,index,t,b,rot,g,k,alpha); break;
            case 8: strike(out,index,t,b,rot,g,k,alpha); break;
            case 9: guard(out,index,t,b,rot,g,k,alpha); break;
            case 10: sprint(out,index,t,b,rot,g,k,alpha); break;
            case 11: certus(out,index,t,b,rot,g,k,alpha); break;
            default: break;
        }
    }
}
