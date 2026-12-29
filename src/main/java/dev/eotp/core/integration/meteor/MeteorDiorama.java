package dev.eotp.core.integration.meteor;

import java.util.Random;

/** Client preview geometry. No recipe, live order RNG, inventory, entity or world writes. */
final class MeteorDiorama {
    private MeteorDiorama() {}

    // One quarter of the installed KubeJS structure. Negative Z includes the X=0 axis.
    // Quarter turns (not reflections) also preserve the handed A/M detail at y=3.
    private static final String[][] QUARTER = {
            {"............DD", "........DDDDDD", "......DDDDDSSS", ".....DDDSSSSAA", "....DSSSSSAAAG",
             "...DSAGAAAADDD", "..DDSGADD", "..DDSAD", ".DDSSAD", ".DDSSA", ".DDSAA", ".DSSAD", "DDSAAD"},
            {".............D", "...........AAS", ".........DASSS", ".......DMDSS", "......MD.....M",
             ".....AD......B", "....MD", "...DD", "...M", "..DD", "..AS", ".ASS", ".AS"},
            {".............D", "...........DAS", "..........DSS", "..........DD", "", ".....SB......A",
             ".....BM......B", "", "", "", "..DD", ".DSD", ".AS"},
            {".............D", "............AS", "...........DS", "", ".........BMBBA", ".......BAB...B",
             "......GB....MG", ".....BB", ".....A", "....BB", "....M", "..D.B", ".AS.B.A"},
            {"", "............DD", "...........DSS", "", "", "", "", "", "", "", "", "..D", ".DS"},
            {"", ".............D", "............DS", "", "", "", "", "", "", "", "", "", "..D"},
            {"", "", ".............D", ".............S"},
            {"", "", "", ".............D"}
    };

    interface Cells {
        void add(int x, int y, int z, String id);
    }

    static void ring(Cells sink) {
        for (int y = 0; y < QUARTER.length; ++y) {
            for (int row = 0; row < QUARTER[y].length; ++row) {
                String line = QUARTER[y][row];
                for (int i = 0; i < line.length(); ++i) {
                    // The input and controller on the south lip take the machine appearance.
                    String id = switch (line.charAt(i)) {
                        case 'D' -> "ars_nouveau:sourcestone_large_bricks";
                        case 'B' -> "ars_nouveau:sourcestone";
                        case 'S' -> "ars_nouveau:smooth_sourcestone";
                        case 'A' -> "ars_nouveau:gilded_sourcestone_alternating";
                        case 'M' -> "ars_nouveau:gilded_sourcestone_mosaic";
                        case 'G' -> "ars_nouveau:source_gem_block";
                        default -> null;
                    };
                    if (id == null) continue;
                    int x = i - MeteorPlan.FRONT, z = row - MeteorPlan.FRONT;
                    sink.add(x, y, z, id);
                    sink.add(-z, y, x, id);
                    sink.add(-x, y, -z, id);
                    sink.add(z, y, -x, id);
                }
            }
        }
    }

    static void sphere(MeteorPlan.Type type, int revealed, Cells sink) {
        var sample = new Random(0x2412E07EL);
        for (var pos : MeteorPlan.BALL) {
            int k = type.kind(sample.nextInt(100));
            if (type == MeteorPlan.Type.AETHER && k > 0 && (revealed & (1 << (k - 1))) == 0) k = 0;
            sink.add(pos.x(), pos.y(), pos.z(), type.blocks.get(k));
        }
    }

    // The original 10-tick lead, 50-tick accelerated fall and 20-tick afterglow.
    // The vignette settles into a closer view, then clears before looping.
    static final int WIDTH = 80, HEIGHT = 76;
    static final double YAW = Math.toRadians(31), PITCH = Math.toRadians(32);
    static final double CY = Math.cos(YAW), SY = Math.sin(YAW), CP = Math.cos(PITCH), SP = Math.sin(PITCH);
    static final double PIVOT = MeteorPlan.RADIUS + .5;
    static double ease(double x) {
        double t = Math.clamp(x, 0, 1);
        return t * t * (3 - 2 * t);
    }

    record Frame(double tick, double lift, double size, double scale, double ground) {
        static Frame at(long millis) {
            double t = Math.floorMod(millis + 350L, 4000L) / 50.;
            double tick = MeteorFlight.LEAD + t;
            double lift = MeteorFlight.height(tick);
            double size = ease(t / 6.) * ease((80 - t) / 7.);
            double follow = ease(1 - lift / MeteorFlight.RISE) * ease((80 - t) / 14.);
            return new Frame(tick, lift, size, 2.32 + .37 * follow, 56.8 - 10.4 * follow);
        }
        double x(double x, double z) { return WIDTH / 2. + scale * (CY * x - SY * z); }
        double y(double x, double y, double z) { return ground + scale * (SP * (SY * x + CY * z) - CP * y); }
        double z(double x, double y, double z) { return 68 + CP * (SY * x + CY * z) + SP * y; }
    }

    /** Project the installed flight's rings, motes and afterglow into the same depth buffer as the blocks. */
    static abstract class Lights implements MeteorFlight.Ink {
        private final Frame f;
        Lights(Frame frame) { f = frame; }

        abstract void point(double x, double y, double z, int argb);

        @Override public void line(double x, double y, double z, double a, double b, double c,
                                   double width, int rgb, double alpha) {
            double x0 = f.x(x,z), y0 = f.y(x,y,z), x1 = f.x(a,c), y1 = f.y(a,b,c);
            double dx = x1 - x0, dy = y1 - y0, len = Math.hypot(dx,dy);
            double opacity = alpha * f.size * ease((Math.min(y0, y1) - 1.) / 3.);
            if (len < .002 || opacity < .03) return;
            double k = Math.clamp(width * .17, .14, .43) / len, i = -dy * k, j = dx * k;
            double z0 = f.z(x,y,z), z1 = f.z(a,b,c);
            int argb = rgb | ((int)(opacity * 255) << 24);
            point(x0-i,y0-j,z0,argb);
            point(x0+i,y0+j,z0,argb);
            point(x1+i,y1+j,z1,argb);
            point(x1-i,y1-j,z1,argb);
        }

        @Override public void spark(double x, double y, double z, double size, double alpha, boolean warm) {
            double u = f.x(x,z), v = f.y(x,y,z), depth = f.z(x,y,z) + .01;
            double opacity = alpha * f.size * ease((v - 1.) / 3.);
            if (opacity < .03) return;
            double r = Math.max(.21, f.scale * size);
            int argb = (warm ? 0xffde9e : 0x9eefff) | ((int)(opacity * 255) << 24);
            point(u-r,v-r,depth,argb);
            point(u-r,v+r,depth,argb);
            point(u+r,v+r,depth,argb);
            point(u+r,v-r,depth,argb);
        }
    }
}
