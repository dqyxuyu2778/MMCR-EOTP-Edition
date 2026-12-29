package dev.eotp.edition.integration.spiritus.client;

import dev.eotp.edition.integration.spiritus.SpiritusMenu;

/** Coordinates in unscaled GUI pixels. Both renderers and all hit tests use these rectangles. */
public final class SpiritusLayout {
    private SpiritusLayout() {}

    public static final int WIDTH = 176, HEIGHT = 200;
    public static final int PLAYER_X = SpiritusMenu.PLAYER_X, PLAYER_Y = SpiritusMenu.PLAYER_Y;
    static final int COST = dev.eotp.edition.integration.spiritus.SpiritusExtractor.COST;
    static final int TICKS = dev.eotp.edition.integration.spiritus.SpiritusExtractor.DURATION;
    static final int[] ORDER = {3,5,9,17,6,10,18,12,20,24,7,11,19,13,21,25,14,22,26,28,30,29,27,23,15,31};
    static final int[] TINT = {0x84f4fa,0x91f489,0xffb879,0xffeded,0xea92ff};
    static final Box SWITCH = new Box(114,81,55,20), RESULT = new Box(14,83,16,16),
        NAME = new Box(40,81,68,10), PROGRESS = new Box(40,94,68,6),
        STATUS = new Box(46,106,122,10), INVENTORY = new Box(7,118,162,76),
        BOOK = new Box(8,19,160,84), CLOSE = new Box(152,21,13,11),
        CHECK = new Box(-18,1,16,16), ISOLATE = new Box(-18,19,16,16),
        ATLAS = new Box(-18,37,16,16);

    record Box(int x, int y, int w, int h) {
        boolean has(double mx, double my) {return mx >= x && my >= y && mx < x+w && my < y+h;}
    }

    static Box card(int i) {return new Box(8+33*i,20,28,49);}
    static Box atlas(int i) {return new Box(12+17*(i%9),36+20*(i/9),16,16);}
    static int choice(int mask,int i) {return i>=0 && i<5 ? (mask ^ (1<<i)) : mask;}
    static boolean uses(int mask,int i) {return (mask & (1<<i))!=0;}
    static int progress(int ticks) {return Math.clamp(ticks,0,TICKS)*66/TICKS;}
    static int meter(int amount) {return Math.clamp(amount,0,100)*18/100;}
    static int percent(int ticks) {return Math.clamp(ticks,0,TICKS)*100/TICKS;}
    static boolean mayStart(boolean formed,int mask) {return formed && mask>0 && mask<=31;}
    static int inputAt(double x, double y) {
        for(int i=0;i<5;i++) if(card(i).has(x,y)) return i;
        return -1;
    }
    static int choiceAt(double x, double y) {
        for(int i=0;i<ORDER.length;i++) if(atlas(i).has(x,y)) return ORDER[i];
        return 0;
    }
    static int firstMissing(int mask, int[] levels) {
        for(int i=0;i<5;i++) if(uses(mask,i) && levels[i]<COST) return i;
        return -1;
    }
    static boolean inSidebar(double x,double y) {
        return CHECK.has(x,y)||ISOLATE.has(x,y)||ATLAS.has(x,y);
    }
    /** Remember completion within the current screen only. Never guess a stop before the server confirms it. */
    static final class RunIndicator {
        private boolean running,halted;
        private int lastMask=-1;
        void observe(int mask,boolean locked) {
            if(locked||lastMask!=mask)halted=false;
            else if(running)halted=true;
            running=locked;
            lastMask=mask;
        }
        boolean halted() {return halted;}
    }
    enum Page {
        FULL(110,19,91), PAIR(102,16,83), SHORT(71,6,54);
        final int height, top, cy;
        final Box icon, product, label, time, bar;
        final Box[] cards=new Box[5];
        Page(int h,int y,int cy) {
            height=h;top=y;this.cy=cy;
            icon=new Box(16,cy-8,16,16);
            product=new Box(13,cy-10,23,21);
            label=new Box(40,cy-10,69,11);
            time=new Box(115,cy-9,44,18);
            bar=new Box(40,cy+2,69,8);
            for(int i=0;i<5;i++) cards[i]=new Box(10+30*i,y,28,h==71?32:49);
        }
        static Page find(int width,int height) {
            return width!=168 ? null : height==110 ? FULL : height==102 ? PAIR : height==71 ? SHORT : null;
        }
    }
}
