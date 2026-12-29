package dev.eotp.edition.integration.stone.client;

import java.util.List;

/** Client-only view of the two fixed recipe families. Never creates a menu slot. */
public final class StoneLayout {
    public static final int WIDTH = 280, HEIGHT = 214, THRESHOLD = 1000, TICKS = 20;
    public static final String PLAIN = "kubejs:stone_generator";
    public static final String OTHER = "kubejs:otherworld_stone_generator";
    public record Box(int x, int y, int w, int h) {
        public boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }
    public enum Liquid {
        WATER("minecraft:water", 0x70caff),
        LAVA("minecraft:lava", 0xff9b52),
        FIRE("kubejs:blazing_ambrosium_fluid", 0xffc162),
        AURORA("kubejs:forward_aurora", 0x74f2d8);
        public final String id;
        public final int color;
        Liquid(String id, int color) { this.id = id; this.color = color; }
    }
    public record Lane(String key, String item, Liquid extra, boolean water) {
        public String recipe(String pool) { return pool + "/" + item.substring(item.indexOf(':') + 1); }
        public boolean ready(int waterMb, int otherMb) {
            return (!water || waterMb >= THRESHOLD) && otherMb >= THRESHOLD;
        }
    }
    private static final List<Lane> STANDARD = List.of(
        new Lane("base",          "minecraft:cobblestone", Liquid.LAVA, true),
        new Lane("core-granite",  "minecraft:granite", Liquid.LAVA, true),
        new Lane("core-diorite",  "minecraft:diorite", Liquid.LAVA, true),
        new Lane("core-andesite", "minecraft:andesite", Liquid.LAVA, true),
        new Lane("core-obsidian", "minecraft:obsidian", Liquid.LAVA, true),
        new Lane("core-magma_block", "minecraft:magma_block", Liquid.LAVA, false));
    private static final List<Lane> ALTERNATE = List.of(
        new Lane("base", "aether:holystone", Liquid.FIRE, true),
        new Lane("core-aurora", "theaurorian:aurorian_cobblestone", Liquid.AURORA, true));
    public static final Box SWITCH = new Box(225, 7, 44, 19);
    public static final Box RESULT = new Box(239, 43, 26, 26);
    public static final Box STATUS = new Box(115, 100, 154, 14);
    public static final Box PROCESS = new Box(115, 81, 154, 15);
    public static final Box CHECK = new Box(282, 1, 16, 16);
    public static final Box ISOLATE = new Box(282, 19, 16, 16);
    public static List<Lane> lanes(boolean other) { return other ? ALTERNATE : STANDARD; }
    public static Box row(int i) { return new Box(8, 24 + i * 30, 96, 28); }
    public static Box tank(int i) { return new Box(116, 32 + i * 26, 88, 22); }
    public static Box tank(int i, boolean water) {
        return water ? tank(i) : new Box(116, 45, 88, 22);
    }
    public static Box reserve(int i) { return new Box(10, 111 + i * 31, 92, 25); }
    public static Box player(int i) { return new Box(112 + i % 9 * 18, i < 27 ? 130 + i / 9 * 18 : 188, 16, 16); }
    public static Box bus(int i) { return new Box(70 + i % 2 * 18, 18 + i / 2 * 18, 16, 16); }
    public static Box jeiIn(int i) { return new Box(68, 22 + i * 26, 16, 16); }
    public static Box jeiOut() { return new Box(128, 35, 16, 16); }
    public static int bar(int value, int total, int width) {
        return total <= 0 ? 0 : (int) ((long) Math.clamp(value, 0, total) * width / total);
    }
    private StoneLayout() {}
}
