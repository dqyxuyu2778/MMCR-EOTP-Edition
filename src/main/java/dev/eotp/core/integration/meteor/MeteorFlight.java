package dev.eotp.core.integration.meteor;

import dev.eotp.core.integration.meteor.MeteorPlan.Pos;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Geometry and clocks only. Positions use the open base's centre, never the controller corner. */
final class MeteorFlight {
    static final int LEAD = 140, START = 150, END = 200, TAIL = 20, PERIOD = 4;
    static final int CLEAR = -1;
    static final double RISE = 14;
    static final List<Cell> SURFACE;
    static final int BYTES;
    // Direction.get3DDataValue(), in DOWN, UP, NORTH, SOUTH, WEST, EAST order.
    private static final int[][] STEP = {{0,-1,0},{0,1,0},{0,0,-1},{0,0,1},{-1,0,0},{1,0,0}};
    record Cell(int source, Pos position, int mask) {}

    static {
        Set<Pos> ball = new HashSet<>(MeteorPlan.BALL);
        List<Cell> cells = new ArrayList<>();
        for (int i = 0; i < MeteorPlan.BALL.size(); i++) {
            Pos p = MeteorPlan.BALL.get(i);
            int mask = 0;
            for (int f = 0; f < STEP.length; f++) {
                int[] step = STEP[f];
                if (!ball.contains(new Pos(p.x() + step[0], p.y() + step[1], p.z() + step[2]))) mask |= 1 << f;
            }
            if (mask != 0) cells.add(new Cell(i, p, mask));
        }
        SURFACE = List.copyOf(cells);
        BYTES = (cells.size() + 7) / 8;
    }

    static byte[] shell(MeteorPlan plan) {
        if (plan.site.type() != MeteorPlan.Type.METEOR) throw new IllegalArgumentException("Not a meteor-core order");
        byte[] bits = new byte[BYTES];
        for (int i = 0; i < SURFACE.size(); ++i)
            bits[i >> 3] |= (byte) (plan.kind(SURFACE.get(i).source) << (i & 7));
        return bits;
    }

    static int kind(byte[] shell, int index) {
        return (shell[index >> 3] >>> (index & 7)) & 1;
    }

    static boolean valid(int tick, byte[] shell) {
        if (tick == CLEAR || tick == END) return shell.length == 0;
        if (tick < LEAD || tick >= END || shell.length != BYTES) return false;
        int used = SURFACE.size() & 7;
        return used == 0 || (shell[BYTES - 1] & 255) >>> used == 0;
    }

    static boolean needsFrame(int previous, int tick, boolean watching) {
        return !watching || previous < LEAD || tick != previous + 1 || (tick - LEAD) % PERIOD == 0;
    }

    private static double unit(double x) {
        return Math.min(1, Math.max(0, x));
    }

    static double progress(double tick) {
        return unit((tick - START) / (END - START));
    }

    static double height(double tick) {
        double t = progress(tick);
        return RISE * (1 - t * t);
    }

    /** No prediction of a successful impact. Only a server receipt can enter the afterglow. */
    static final class Clip {
        private long serial, stamp, received;
        private int step = CLEAR;
        private byte[] shell = new byte[0];

        boolean accept(long job, long sequence, int tick, byte[] bits, long localTime) {
            if (job <= 0 || sequence < 0 || !valid(tick, bits) || job < serial) return false;
            if (job == serial) {
                if (sequence <= stamp || step == END) return false;
                if (tick != CLEAR && step != CLEAR && tick < step) return false;
                if (tick >= LEAD && tick < END && step != CLEAR && !Arrays.equals(shell, bits)) return false;
            }
            serial = job;
            stamp = sequence;
            received = localTime;
            step = tick;
            shell = bits.clone();
            return true;
        }

        boolean expired(long time) {
            return time < received || time - received >= (step == END ? TAIL : PERIOD * 2 + 1);
        }

        boolean visible(long time) {
            return step != CLEAR && !expired(time);
        }

        double sample(long time, float partial) {
            double age = Math.max(0, time - received + unit(partial));
            if (step == END) return Math.min(END + TAIL, END + age);
            if (step == CLEAR) return CLEAR;
            return Math.min(END - 0.001, step + Math.min(age, PERIOD));
        }

        boolean landed() { return step == END; }
        byte[] copyShell() { return shell.clone(); }
    }

    interface Ink {
        void line(double x, double y, double z, double a, double b, double c, double width, int rgb, double alpha);
        void spark(double x, double y, double z, double size, double alpha, boolean warm);
    }

    private static void ring(Ink ink, double r, double y, double alpha, double width, int pieces, double spin) {
        for (int i = 0; i < 132; ++i) {
            if (pieces > 1 && (i * pieces * 2 / 132) % 2 != 0) continue;
            double a = spin + i * Math.PI / 66;
            double b = a + Math.PI / 66;
            ink.line(r * Math.cos(a), y, r * Math.sin(a), r * Math.cos(b), y, r * Math.sin(b),
                    width, 0x72EFF0, alpha);
        }
    }

    /** Same world-space equations as view/motion.js. Ink alone chooses camera-facing pixel widths. */
    static void draw(double tick, Ink ink) {
        if (!(tick >= LEAD && tick < END + TAIL)) return;
        if (tick < END) {
            double u = progress(tick), shift = height(tick);
            ring(ink, 5.88, .06, .47 + .28 * u, 1.2, 12, u * .31);
            ring(ink, 5.60, .04, .25 + .32 * u, 1.1, 1, 0);
            ring(ink, 2.7 + .6 * Math.cos(u * 5), .045, .6, 1.25, 8, -u * .4);
            for (int i = 0; i < 56; ++i) {
                double h = (i * .61803398875 + (tick - LEAD) * .017) % 1;
                double a = i * 2.399963, w = .64 + .36 * Math.sin(i * 7.41);
                double r = 4.35 + 1.03 * Math.cos(i * 3.5) + h * .45, co = Math.cos(a), si = Math.sin(a);
                double y = shift + 5.65 + Math.sqrt(Math.max(0, 30.25 - r * r)) + h * (1 + 5 * u);
                ink.line(r * co, y, r * si, (r + .07) * co, y + (1.3 + 2 * u) * (.2 + w), (r + .07) * si,
                        (1.5 + u) * w, 0x50BAFF, (.08 + .44 * u) * (1 - h));
                ink.spark(r * co, y, r * si, .045 + w * .08, (1 - h) * (.3 + .6 * u), i % 7 == 1);
            }
            for (int i = 0; i < 28; ++i) {
                double h = (i * .754877 + (tick - LEAD) * .026) % 1, a = 2.399963 * i;
                double r = 5.62 + .25 * Math.sin(i), co = Math.cos(a), si = Math.sin(a);
                double y = shift + 2.35 + h * 6.66;
                ink.line(r * co, y, r * si, (r + .1) * co, shift + 2.45 + h * 6.66 + u * 2.15, (r + .1) * si,
                        1.5, 0x72E0F8, .65 * u * (1 - h));
                ink.spark(r * co, y, r * si, .09, Math.sin(Math.PI * h), i % 5 == 0);
            }
        } else {
            double u = (tick - END) / TAIL, f = (1 - u) * (1 - u), radius = 3.05 + 3.14 * (1 - Math.pow(1 - u, 3));
            ring(ink, radius, .1, f, 1.6 + 2.2 * f, 1, 0);
            ring(ink, radius - .36, .06, f * .65, 1.1, 9, u * .4);
            for (int i = 0; i < 88; ++i) {
                double a = i * 2.399963, v = i * .754877666 % 1;
                double b = unit(u / (.46 + .54 * v));
                if (b >= 1) continue;
                double r = 3.4 + v * 1.7 + b * 1.32, h = .25 + (1.3 + 2.7 * v) * 4 * b * (1 - b);
                double co = Math.cos(a), si = Math.sin(a);
                ink.line((r - .11) * co, Math.max(.1, h - .26 * (1 - 2 * b)), (r - .11) * si,
                        r * co, h, r * si, 1.5, 0x95E8FB, (1 - b) * .6);
                ink.spark(r * co, h, r * si, .06 + .10 * v, 1 - b * b, i % 4 == 1);
            }
        }
    }
}
