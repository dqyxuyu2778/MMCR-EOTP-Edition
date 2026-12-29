package dev.eotp.edition.integration.dissolver.client;

import dev.eotp.edition.integration.dissolver.client.DissolverField.Mesh;
import dev.eotp.edition.integration.dissolver.client.DissolverField.V;
import static java.lang.Math.*;

/**
 * Geometry for the ten celestial outputs. Render-thread-only, shared meshes with the normal
 * dissolver; nothing ticks or allocates textures while the chamber is idle. Distances are in blocks.
 */
public final class CelestialField {
    public enum Kind {
        SINGULARITY, SOLAR, NOVA, QUARK, VORTEX, NEUTRON, STARDUST, BLUE_GIANT, COMET, NEBULA;

        public static Kind forElement(String id) {
            return switch (id) {
                case "singularium" -> SINGULARITY;
                case "solarnium" -> SOLAR;
                case "novium" -> NOVA;
                case "quarkium" -> QUARK;
                case "vortexium" -> VORTEX;
                case "neutrium" -> NEUTRON;
                case "stardustium" -> STARDUST;
                case "blue_giantium" -> BLUE_GIANT;
                case "cometium" -> COMET;
                case "nebulium" -> NEBULA;
                default -> null;
            };
        }
    }

    private static final double TAU = 2 * PI;
    private static final V O = new V(0,0,0), X = new V(1,0,0), Y = new V(0,1,0), Z = new V(0,0,1);
    private final DissolverField buffer;
    private final Mesh body, light;
    private V right, up, front;
    private double scale, time, progress, shine, pulse;
    private int rgb, hot, seed;
    private boolean far;

    public CelestialField(DissolverField buffer) {
        this.buffer = buffer;
        body = buffer.solid;
        light = buffer.glow;
    }

    private static double frac(double x) { return x-floor(x); }
    private static double unit(double a) { return max(0,min(1,a)); }
    private static double smooth(double x) { x=unit(x); return x*x*(3-2*x); }
    private static int opaque(int c) { return 0xff000000 | c; }
    private static int tint(int c,double k) { return (c&0xffffff) | ((int)(255*unit(k)+.5)<<24); }
    private static int mix(int a,int b,double w) {
        int m=(int)(unit(w)*256), n=256-m;
        return (((a&0xff00ff)*n+(b&0xff00ff)*m)>>>8&0xff00ff) | (((a&0xff00)*n+(b&0xff00)*m)>>>8&0xff00);
    }
    private double noise(int i) {
        int x=(i*0x9e3779b9)^seed;
        x=(x^(x>>>16))*0x7feb352d;
        x=(x^(x>>>15))*0x846ca68b;
        return ((x^(x>>>16))&0x7fffffff)/2147483648.0;
    }
    private int count(int near,int away){return far?away:near;}

    // Right/up span the observer plane. Real depth keeps the front and rear orbits apart.
    private V at(double x,double y,double z) {
        return new V(scale*(right.x()*x+up.x()*y+front.x()*z),
                     scale*(right.y()*x+up.y()*y+front.y()*z),
                     scale*(right.z()*x+up.z()*y+front.z()*z));
    }
    private V axis(double x,double y,double z,double angle) {
        double c=cos(angle),s=sin(angle);
        return at(x*c-y*s,x*s+y*c,z);
    }

    // Triangle fans also cover the tiny highlights. The opaque layer writes scene depth first.
    private void fan(Mesh m,V p,double w,double h,int center,int rim,int n) {
        V a=p.add(right,w);
        for(int i=1;i<=n;i++){
            double t=TAU*i/n;
            V b=p.add(right,w*cos(t)).add(up,h*sin(t));
            m.quad(a,b,p,p,rim,center);
            a=b;
        }
    }
    private void haze(V p,double w,double h,int color,double power) {
        if(power<.005)return;
        fan(light,p,w*scale,h*scale,tint(color,power*shine),tint(color,0),count(w>.26?20:8,w>.26?10:5));
    }
    private void flash(V p,double r,int color,double power) {
        haze(p,r*3.9,r*3.9,color,power*.46);
        haze(p,r*1.7,r*1.7,color,power);
        haze(p,r,r,mix(color,0xffffff,.81),power);
    }
    private void bead(V p,double radius,int c,double power) {
        if(power<.017)return;
        double r=radius*scale*(far?1.45:1);
        fan(light,p,r,r,tint(0xffffff,power*shine),tint(c,.8*power*shine),4);
        fan(light,p,r*4,r*4,tint(c,.65*power*shine),tint(c,0),count(6,4));
    }

    // Continuous taper across joints. A ribbon uses up to three quads per segment.
    private V last,wing;
    private double lastW;
    private void start(V v,double width) { last=v; wing=null; lastW=scale*width; }
    private void line(V p,double width,int color,double intensity,double bloom) {
        V n=p.add(last,-1).cross(front);
        if(n.lengthSq()<1e-12)return;
        n=n.unit();
        V prev=wing==null?n:wing;
        double w=scale*width;
        V a=last.add(prev,lastW), b=last.add(prev,-lastW), c=p.add(n,-w), d=p.add(n,w);
        int core=tint(color,intensity*shine);
        light.quad(a,b,c,d,core,core);
        if(bloom>0){
            double f=bloom+1;
            int in=tint(mix(color,rgb,.64),intensity*shine*.62), out=tint(rgb,0);
            light.quad(a,d,p.add(n,w*f),last.add(prev,lastW*f),in,out);
            light.quad(b,c,p.add(n,-w*f),last.add(prev,-lastW*f),in,out);
        }
        last=p;wing=n;lastW=w;
    }
    private void ray(V p,V q,double w,double end,int color,double intensity,double bloom) {
        start(p,w);line(q,end,color,intensity,bloom);
    }
    private void star(V p,double r,double angle,int color,double intensity) {
        for(int j=0;j<4;j++){
            double a=angle+PI*.5*j,h=(j%2==0?.77:1)*r;
            ray(p,p.add(right,cos(a)*h*scale).add(up,sin(a)*h*scale),.066*r,0,color,intensity,3.4);
        }
        flash(p,.14*r,color,intensity);
    }

    private void feed(V axis,int index) {
        V socket=axis.times(1.495);
        V bend=axis.cross(front).unit();
        V end=axis.times(.20+.39*scale).add(front,-.46*scale);
        int n=count(15,7);
        double t=time*10+index*1.57;
        double flow=frac(.33*index+time*2.25);
        start(socket,.018);
        for(int j=1;j<=n;j++){
            double u=(double)j/n;
            double h=sin(PI*u)*(.057*sin(t+8*u)+.073*sin(1.63*t+3*u));
            V p=socket.times(1-u).add(end,u).add(bend,h).add(front,.051*cos(t-6*u)*sin(PI*u));
            double k=pow(unit(1-abs(u-flow)*4),2);
            line(p,.008+.009*k,mix(rgb,hot,.22+.76*k),(.58+.36*k)*(1-.26*u),3.5);
            if(!far&&k>.82)bead(p,.027,hot,1);
        }
        fan(body,socket,.041,.041,0xffffffff,opaque(rgb),12);
        fan(light,socket,.25,.25,tint(rgb,.7),tint(rgb,0),count(16,8));
        fan(light,socket,.112,.112,tint(hot,1),tint(rgb,0),count(10,6));
    }
    public void build(Kind kind,double tick,int positionSeed,double fraction,int color,
                      boolean sideAlongZ,V screenRight,V screenUp,boolean distant) {
        buffer.clear();
        right=screenRight;up=screenUp;front=right.cross(up).unit();
        seed=positionSeed;far=distant;
        time=tick/20.;progress=unit(fraction);
        rgb=color&0xffffff;hot=mix(rgb,0xffffff,.76);
        double open=smooth(progress/.17),close=smooth((progress-.845)/.155);
        pulse=pow(unit(1-abs(progress-.954)/.077),2);
        scale=(.30+.70*open)*(1-.80*close);
        shine=.59+.41*open-.29*close;
        V side=sideAlongZ?Z:X;
        feed(side,0);feed(Y,1);feed(side.times(-1),2);feed(Y.times(-1),3);
        switch(kind){
            case SINGULARITY -> singularity();
            case SOLAR -> solar();
            case NOVA -> nova();
            case QUARK -> quark();
            case VORTEX -> vortex();
            case NEUTRON -> neutron();
            case STARDUST -> stardust();
            case BLUE_GIANT -> blueGiant();
            case COMET -> comet();
            case NEBULA -> nebula();
        }
        if(pulse>0) {
            V v=front.times(.85*scale);
            fan(light,v,.85,.85,tint(rgb,pulse*.82),tint(rgb,0),32);
            fan(light,v,.41,.41,tint(hot,pulse),tint(rgb,0),24);
            fan(light,v,1.14,.071,tint(0xffffff,pulse),tint(rgb,0),20);
        }
    }

    // Black central silhouette. The near side of the accretion disk crosses in front;
    // the curved far image clears the occulter just above and below its limb.
    private void singularity() {
        double r=.43+.013*sin(7*time), bank=.10+.075*sin(1.9*time);
        fan(body,O,r,r,0xff03010b,0xff140414,count(48,28));
        haze(at(0,0,-.05),1.22,1.06,0xe40b27,.47);
        haze(at(0,0,-.04),1.46,.26,0xff153e,.65);
        for(int j=0;j<3;j++) {
            int n=count(68,32);
            for(int i=0;i<=n;i++){
                double a=i*TAU/n, rr=r+.018+j*.027+.008*sin(4*a+5*time);
                V p=at(cos(a)*rr,sin(a)*rr,.016);
                double w=j==0?.018:.009;
                if(i==0)start(p,w);
                else line(p,w,j==0?0xffb18c:0xff1634,(j==0?.95:.62)*(.85+.15*sin(2*a-4*time)),j==0?4:2);
            }
        }
        for(int j=0;j<count(8,4);j++){
            double a0=time*(1.05+.09*j)+noise(j+1)*TAU;
            int n=count(68,32);
            for(int i=0;i<=n;i++){
                double a=a0+i*TAU/n, u=sin(a);
                double x=(1.035+.041*j)*cos(a);
                double wrap=pow(max(0,u),9);
                double y=.045-.052*u-.017*j*u+wrap*(.53+.016*j);
                V p=axis(x,y,-u*.44,bank);
                double w=.008+.010*pow(.5+.5*cos(a*3-time*7+j*2.2),2);
                if(i==0)start(p,w);
                else line(p,w,j==0?0xffc297:(j%3==1?0xff4831:0xd60a28),(.63-.032*j)*(.83-.24*x),j<3?4:0);
            }
        }
        for(int i=0;i<count(64,22);i++){
            double k=frac(.51*time+noise(i+82)), a=i*2.4+time*1.3+k*k*5;
            double rr=.48+(1-k)*.92;
            V p=axis(rr*cos(a),rr*sin(a)*(.12+.58*noise(205+i)),-.31*sin(a),bank);
            bead(p,.008+.013*noise(i+701),i%3==0?0xff9660:rgb,sin(k*PI)*.98);
        }
    }

    // Heated stellar disk. Limb, gas and local hot spots are separate depth layers.
    private void photosphere(double radius,int center,int edge,int limb,int mottles) {
        int n=count(56,32);
        fan(body,O,radius*scale,radius*scale,opaque(center),opaque(edge),n);
        haze(at(0,0,-.02),radius*1.87,radius*1.87,rgb,.62);
        haze(at(0,0,-.01),radius*1.33,radius*1.33,rgb,.84);
        for(int i=0;i<=n;i++){
            double a=TAU*i/n;
            V p=at(radius*cos(a),radius*sin(a),.011);
            if(i==0)start(p,.013);
            else line(p,.012+.006*sin(3*a+time*4),limb,.73,4);
        }
        for(int i=0;i<count(mottles,mottles/3);i++){
            double latitude=(noise(i*3+51)-.5)*2.80;
            double longitude=TAU*noise(i*3+52)+time*(1.24+.16*sin(latitude));
            if(cos(longitude)<0)continue;
            double rad=radius*(.024+.131*noise(i*3+53));
            V p=at(radius*.963*cos(latitude)*sin(longitude),radius*.963*sin(latitude),.016);
            haze(p,rad*(.28+cos(longitude)),rad*.82,i%6==0?limb:rgb,.15+.19*cos(longitude));
        }
    }

    private void solar() {
        double r=.595+.015*cos(time*8);
        photosphere(r,0xffd047,0xe94305,0xffaf27,96);
        for(int i=0;i<count(10,6);i++){
            double age=frac(time*(.56+.24*noise(i*31))+i*.618);
            double theta=i*2.4-.23*time;
            double top=(i%3==0?.72:.40)*pow(sin(PI*age),.7);
            double span=.17+.43*noise(293+i);
            int n=count(22,11);
            for(int strand=0;strand<count(2,1);strand++) {
                for(int k=0;k<=n;k++){
                    double u=k/(double)n, h=sin(PI*u);
                    double x=span*(2*u-1)*(.6+.36*h)+.145*top*sin(u*TAU);
                    double y=r*.85+top*pow(h,.72)*(1-.10*strand)+.018*h*sin(12*u+time*9+i);
                    V p=axis(x,y,.1*cos(u*PI)+.08*sin(i),theta);
                    double w=.005+.012*(1-h*.6);
                    if(k==0)start(p,w);
                    else line(p,w,strand==0?0xff6812:0xffba28,(.48+.42*cos(TAU*(u-2.8*time)))*sin(PI*age),strand==0?4:1.9);
                }
            }
        }
        for(int j=0;j<count(72,27);j++){
            double age=frac(noise(j+817)+time*(.7+1.19*noise(j+412)));
            double a=j*2.4-.28*time+.24*age, rr=r+.018+age*(.22+.51*noise(j+937));
            V p=axis(0,rr,.02,a);
            ray(p,axis(.018,rr-.041-.091*(1-age),.016,a),.001,.009,0xff7e0d,.81*(1-age),1.5);
            if(j%2==0)bead(p,.014,0xffba34,.9*sin(PI*age));
        }
        haze(at(-.17,.16,.051),.37,.35,0xffb332,.46);
    }

    private void nova() {
        double f=frac(progress*2+.10);
        haze(O,1.12,1.12,0x75d91b,.40);
        for(int j=0;j<3;j++){
            double age=frac(f+j/3.), r=.08+1.26*pow(age,.60);
            int n=count(72,36);
            for(int i=0;i<=n;i++){
                double a=TAU*i/n, rr=r*(1+.036*sin(7*a+j+time*2)+.023*sin(17*a-j));
                double squash=j==0?.33:.81;
                V p=axis(rr*cos(a),rr*sin(a)*squash,.21*sin(a),.63+.09*j);
                double width=(.021+.013*sin(4*a-3*time))*(1-.56*age);
                if(i==0)start(p,width);
                else line(p,width,j==0?0xf2ff74:rgb,(1-age)*(.76+.28*cos(5*a+j)),4.5);
            }
        }
        for(int i=0;i<count(72,26);i++){
            double k=frac(noise(i+348)*.41+f+i*.5), a=i*2.401+.07*sin(time);
            double h=.11+(.78+.54*noise(731+i))*pow(k,.69);
            V tip=axis(0,h,.08*cos(i),a);
            ray(axis(0,max(.05,h-.26*(1-k)),0,a),tip,.003,.012+.007*noise(2*i),0xcaff44,1.13*(1-k),2.9);
            bead(tip,.011+.016*noise(i+131),0xfffc97,.95*sqrt(1-k));
        }
        double k=1.0+.64*pow(1-f,3);
        flash(O,.168*k,0xbafc3b,.88);
        star(O,.77*k,.68,0xfcffc9,.77);
        haze(O,.153*k,.153*k,0xfffffd,.86);
    }

    private V quarkAt(int j,double t) {
        double a=t*3.57+TAU*j/3, r=.65+.13*sin(5*t+2*j);
        return axis(r*cos(a),r*sin(a)*(.78+.15*sin(1.7*t)),.49*sin(a+.15*t),.46);
    }
    private void quark() {
        for(int j=0;j<3;j++){
            int hue=j==0?0x3bff65:j==1?0x0dfbc2:0xcaff35;
            V p=quarkAt(j,time),q=quarkAt((j+1)%3,time);
            V normal=q.add(p,-1).cross(front).unit();
            int steps=count(40,18);
            for(int i=0;i<=steps;i++) {
                double k=(double)i/steps, t=k*TAU*4-12*time;
                V bridge=p.times(1-k).add(q,k).add(normal,scale*(.056*cos(t)+.047)*sin(PI*k))
                        .add(front,.056*scale*sin(t)*sin(PI*k));
                if(i==0)start(bridge,.014);else line(bridge,.011,hue,.63,2.2);
            }
            for(int strand=0;strand<count(3,1);strand++){
                for(int i=0;i<=steps;i++){
                    double k=(double)i/steps;
                    V v=quarkAt(j,time-.49*k).times(1+k*(.69+.12*strand)).add(front,k*(strand-1)*.07*scale);
                    double w=(.031-.006*strand)*(1-k);
                    if(i==0)start(v,w);else line(v,w,hue,.77*sqrt(1-k),3);
                }
            }
            double r=.14+.03*sin(6*time+j*TAU/3);
            fan(body,p,r*scale,r*scale,0xffffffff,opaque(hue),count(24,12));
            flash(p.add(front,.002),r*1.11,hue,1);
            double travel = frac(time * 1.8 + j / 3.);
            bead(p.times(1-travel).add(q,travel),.025,hot,1);
        }
        for(int i=0;i<count(42,16);i++){
            double k=frac(time*.59+noise(i+17)),a=2.6*time+i*2.4;
            bead(at((1.40-k*.69)*cos(a),(1.23-k*.65)*sin(a),.67*sin(3*a)),.014,rgb,sin(PI*k));
        }
        flash(O,.071,hot,.77);
    }

    private V spiral(double k,double a) {
        double r=.055+.985*pow(k,1.38);
        return axis(r*cos(a),-1.08+1.72*k+.34*r*sin(a),-.68*r*sin(a),-.29);
    }
    private void vortex() {
        // A funnel with a broad rotating mouth and a narrow drain above the bottom coil.
        haze(at(0,.2,-.05),1.15,1.12,0x059b7c,.36);
        for(int j=0;j<count(8,4);j++){
            double phase=time*(3.49+.16*j)+j*TAU/8;
            int n=count(74,34);
            for(int i=0;i<=n;i++){
                double k=(double)i/n, a=phase-k*TAU*(1.8+.09*j)-2.2*sin(k*PI);
                V p=spiral(k,a);
                double w=(j%2==0?.019:.011)*(.5+.51*k)*(.78+.22*cos(5*a+j));
                if(i==0)start(p,w);
                else line(p,w,j%3==0?0x91ffed:rgb,(.20+.28*(1-sin(a)))*(.56+.44*k),3.6);
            }
        }
        for(int j=0;j<2;j++){
            int n=count(55,28);
            for(int i=0;i<=n;i++){
                double a=TAU*i/n+time*3+j*PI;
                V p=spiral(.97-.06*j+.023*sin(4*a-time*4),a);
                if(i==0)start(p,.029);
                else line(p,.022+.008*sin(3*a-time*4),0x61ffda,.58+.31*cos(2*a-7*time+j),3);
            }
        }
        for(int i=0;i<count(76,24);i++){
            double k=1-frac(noise(i+755)+.66*time);
            V p=spiral(k,i+time*4.2-TAU*k*2).times(1.04+.22*noise(i+41));
            bead(p,.009+.014*noise(i+83),rgb,sin(PI*k)*.91);
        }
        flash(spiral(0,0),.081,0x3effef,1);
    }

    private void neutron() {
        double spin=sin(4.9*time),angle=-.785+.17*spin;
        double beat=pow(.5+.5*cos(time*13),3);
        for(int side=-1;side<=1;side+=2){
            for(int k=0;k<5;k++){
                double distance=.39+.18*k;
                int n=count(36,16);
                for(int i=0;i<=n;i++){
                    double f=i/(double)n,a=PI*f;
                    double h=pow(sin(a),.76)*distance, x=h*(1.0-.23*sin(k*2+time*4));
                    V p=axis(x*side,distance*.72*cos(a),h*.49*sin(k*2+time*4),angle);
                    if(i==0)start(p,.009);
                    else line(p,.008+.002*cos(a*6-time*8),rgb,(.21+.24*beat)*(.60+.39*cos(a*2)),2.2);
                }
            }
            V tip=axis(0,(1.34+.23*beat)*side,0,angle);
            ray(O,tip,.112+.036*beat,.002,0x0c8aff,.88,2.3);
            ray(O,tip,.035,.001,0xdfffff,1,2.7);
            for(int j=0;j<count(25,9);j++){
                double k=frac(noise(j+30)+time*(.97+.36*noise(j+772)));
                double y=(.23+k*1.19)*side, x=(.04+.17*noise(j+4))*(1-k)*cos(j*5+time*8);
                V p=axis(x,y,.13*sin(j+time),angle);
                ray(p,axis(x*1.15,y-side*.14,.03,angle),.009,0,0x4acaff,.92*(1-k),2.1);
            }
        }
        int n=count(52,24);
        for(int i=0;i<=n;i++){
            double a=i*TAU/n;
            V p=axis(.67*cos(a),.15*sin(a),-.49*sin(a),angle);
            if(i==0)start(p,.014);
            else line(p,.018,0x268eff,.87,3.5);
        }
        fan(body,O,.181*scale,.181*scale,0xffffffff,0xff68faff,32);
        flash(at(0,0,.03),.23+.045*beat,0x21a8ff,1.0);
    }

    private V starOrbit(int i) {
        double a=time*(i%2==0?.84:-.68)+i*2.4;
        double r=.65+.57*noise(i+555);
        return at(r*cos(a),r*sin(a),.33*sin(i+time*1.43));
    }
    private void stardust() {
        int n=9;
        for(int i=0;i<n;i++){
            V p=starOrbit(i);
            double blink=pow(.5+.5*sin(i*3.33+time*4.1),2);
            V next=starOrbit((i+2)%n);
            ray(p,next,.004,.005,0x68dbff,.39+.17*sin(time*3+i),1.5);
            if(i%2==0)ray(p,O,.003,.003,rgb,.35,0);
            star(p,.105+.18*blink,.15*sin(i+time),i%3==1?0xffef9f:0x88eaff,.90);
        }
        for(int i=0;i<count(158,52);i++) {
            double r=.23+noise(181+i)*1.16, a=time*(.51+.14/r)+i*2.4;
            double b=a*3+noise(i+541)*1.84;
            V p=axis(r*cos(a),r*sin(a)*.82,.42*sin(b),.54);
            double h=.5+.5*sin(time*(3+noise(i)*4)+i*3);
            bead(p,.005+.014*h,i%7==0?0xffe286:rgb,.26+.69*h);
        }
        double r=.48+.057*sin(time*4.2);
        star(O,r,.02,0x66e3ff,1);
        star(O,r*.62,PI/4,0x2589ff,.97);
        flash(O,.118,0xfff5cd,1);
    }

    private void blueGiant() {
        double beat=.5+.5*cos(time*5.4);
        double size=.71+.11*beat;
        photosphere(size,0xaddbff,0x1a22a6,0x92b1ff,121);
        for(int j=0;j<4;j++){
            double a=TAU*j/4+.047*sin(time*2.);
            double d=(j%2==0?1.43:1.30)+.06*beat;
            V z=at(0,0,.08),tip=axis(0,d,.08,a);
            ray(z,tip,.228+.053*beat,0,0x657bff,.66,1.12);
            ray(z,tip,.057+.020*beat,0,0x9bddff,.89,2.3);
            ray(z,tip,.016,0,0xf8ffff,1,1.6);
        }
        for(int i=0;i<count(38,17);i++){
            double a=TAU*noise(i+605)+.25*time;
            double d=size+.05+noise(i+621)*.38;
            double w=.48+.45*sin(time*3+i*3.11);
            bead(at(d*cos(a),d*sin(a),.29*sin(i)),.009+.013*w,rgb,w);
        }
        haze(at(0,0,.09),size*1.6,size*1.6,0x2332fc,.51);
        haze(at(0,0,.10),.47,.47,0x90d9ff,.70);
        haze(at(0,0,.11),1.30,.056,0x80b4ff,.68);
    }

    // Three co-moving nuclei. Ballistic dust fans out while the narrower ion tails remain straight.
    private void comet() {
        double path=smooth((progress-.06)/.88);
        double base=.64-1.49*path;
        double angle=.84+.19*sin(PI*path);
        for(int j=-1;j<=1;j++){
            double size=j==0?1:.49;
            double x=base+(j==0?-.20:.21+.18*j), y=.52*j-.12+.10*sin(PI*path+j);
            V head=axis(x,y,.19-.12*abs(j),angle);
            double len=(j==0?1.49:.87)*(.64+.30*path+.15*sin(PI*path));
            len=min(len,1.49-x);
            for(int r=0;r<count(8,5);r++) {
                double k=(r-4)*.25;
                int n=count(19,9);
                for(int i=0;i<=n;i++){
                    double a=i/(double)n;
                    double offset=(r==0?-.18*a:(.36*k*a+.35*a*a))*size;
                    double wave=.032*sin(8*a+time*10-r)*a;
                    V p=axis(x+a*len*(1-.18*abs(k)),y+offset+wave,.155-.12*abs(j)-a*.16*k,angle);
                    double w=(.013+.026*size)*(1-.82*a);
                    if(i==0)start(p,w);
                    else line(p,w,r==0?0x6a9bff:(r<5?0xae7aff:0x762ada),(r==0?.92:.28+.25*(1-a))*sqrt(size)*(1-a*a),r==0?3.4:1.28);
                }
            }
            for(int i=0;i<count(36,13);i++){
                double k=frac(noise(i+3*j)+time*(1.01+.25*noise(123+i)));
                double dust=(noise(372+i)-.5)*.61*(.08+k)*size;
                bead(axis(x+len*k,y+dust+.22*k*k*size,.32*cos(i),angle),.015*size,0xe1b1ff,.8*(1-k));
            }
            double r=.157*size;
            fan(body,head,r*scale,r*scale,0xffffffff,0xff8f50ff,count(24,12));
            flash(head.add(front,.024),r*1.36,0xa66aff,.84);
            star(head.add(front,.045),.30*size,angle,0xffe8ff,.97);
        }
    }

    private void nebula() {
        // Thin illuminated walls around two irregular gas cavities, with a dust lane in between.
        double bank=.44+.18*sin(time*1.9);
        for(int s=-1;s<=1;s+=2){
            V center=axis(.41*s,.08*s,0,bank);
            haze(center,.93,.71,s<0?0x952ad7:0xf51d6f,.55);
            for(int i=0;i<count(55,21);i++){
                double a=TAU*noise(i+8)+.42*time;
                double r=(.40+.13*sin(3*a+time)+.063*cos(5*a-time*1.6))*(.49+noise(i+766));
                double x=(.48+r*cos(a))*s,y=(.16+r*sin(a)*.84)*s;
                V v=axis(x,y,.14*sin(a*3),bank);
                double w=.116+.185*noise(921+i);
                int c=s>0?(i%3==0?0xffac7f:0xc40050):(i%4==2?0x7540ff:0xaa0b98);
                haze(v,w,w*.72,c,(.238+.156*sin(a*2+4*time))*(far?2.13:1));
            }
            for(int j=0;j<count(3,1);j++){
                int count=count(36,17);
                for(int i=0;i<=count;i++){
                    double k=i/(double)count, a=3.32*k+1.81;
                    double x=(.46+.58*cos(a))*s,y=(.23+.48*sin(a)+.08*j+.061*cos(9*a+time*2))*s;
                    V p=axis(x,y,.10,bank);
                    if(i==0)start(p,.011);
                    else line(p,.011+.009*sin(18*a+time*4),s>0?0xfa5279:0xd152ff,.46*sin(PI*k),5);
                }
            }
        }
        for(int i=0;i<count(77,29);i++){
            double u=noise(i+45)*2.56-1.28,v=(noise(i+796)-.5)*1.30;
            V p=axis(u,.041*cos(time*2+i)+.21*u+v,.28*sin(i),bank);
            double k=.45+.44*sin(time*5.1+7*i);
            bead(p,.005+.015*k,i%3==0?0xffd8d6:rgb,k);
        }
        star(axis(.61,.12,.25,bank),.197+.045*sin(3*time),.03,0xffc6e6,.91);
        star(axis(-.66,-.27,.25,bank),.18,.24,0xafafff,1);
        star(O,.34,.04,0xff91d0,.95);flash(O,.111,0xff6cb0,.9);
    }
}
