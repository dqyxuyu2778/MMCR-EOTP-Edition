package dev.eotp.core.integration.meteor;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.IntUnaryOperator;
import java.util.zip.CRC32;

/** Local frame shared by the two recipes. +Z is the unrotated controller's front. */
final class MeteorPlan {
    static final String MACHINE = "kubejs:aether_meteor";
    static final int RADIUS = 5;
    static final int HALF_SHAFT = RADIUS + 1;
    static final int FRONT = 13;
    static final int SIZE = 739;
    static final List<Pos> CLEARANCE;
    static final List<Pos> BALL;

    static {
        List<Pos> area = new ArrayList<>(), ball = new ArrayList<>();
        int diameter = 2 * RADIUS + 1;
        for (int y = 0; y < diameter; y++) {
            for (int z = -HALF_SHAFT; z <= HALF_SHAFT; z++) {
                for (int x = -HALF_SHAFT; x <= HALF_SHAFT; x++) {
                    Pos pos = new Pos(x, y, z);
                    area.add(pos);
                    int dy = y - RADIUS;
                    if (4 * (x * x + dy * dy + z * z) <= diameter * diameter) ball.add(pos);
                }
            }
        }
        CLEARANCE = List.copyOf(area);
        BALL = List.copyOf(ball);
        if (BALL.size() != SIZE || CLEARANCE.size() != 1859) throw new IllegalStateException("Invalid meteor geometry");
    }

    enum Type {
        METEOR("meteor_core", "kubejs:meteor_core",
                List.of("ae2:sky_stone_block", "eotp_core:taiga_obsidiorite_block"), 40, 60),
        AETHER("call", "kubejs:aether_core",
                List.of("aether:holystone", "kubejs:valkyrie_ore", "kubejs:neptune_ore", "kubejs:phoenix_ore"),
                10, 30, 30, 30);

        final String recipe;
        final String core;
        final List<String> blocks;
        private final byte[] index = new byte[100];

        Type(String suffix, String core, List<String> blocks, int... weights) {
            this.recipe = MACHINE + "/" + suffix;
            this.core = core;
            this.blocks = List.copyOf(blocks);
            int end = 0;
            if (weights.length != blocks.size()) throw new IllegalArgumentException("Bad palette");
            for (int i = 0; i < weights.length; ++i) {
                if (weights[i] < 1) throw new IllegalArgumentException("Nonpositive weight");
                Arrays.fill(index, end, end + weights[i], (byte) i);
                end += weights[i];
            }
            if (end != index.length) throw new IllegalArgumentException("Weights must total 100");
        }

        int kind(int roll) {
            if (roll < 0 || roll >= 100) throw new IllegalArgumentException("Expected roll in [0,100)");
            return index[roll];
        }

        static Type recipe(String id) {
            for (Type type : values()) if (type.recipe.equals(id)) return type;
            return null;
        }
    }

    record Pos(int x, int y, int z) {}
    record Site(String dimension, Pos controller, int dx, int dz, Type type) {
        Site {
            Objects.requireNonNull(controller);
            Objects.requireNonNull(type);
            if (dimension.isBlank() || Math.abs((long) dx) + Math.abs((long) dz) != 1)
                throw new IllegalArgumentException("Unknown world or vertical controller");
        }

        Pos world(Pos local) {
            int z = local.z - FRONT;
            return new Pos(controller.x + local.x * dz + z * dx, controller.y + local.y,
                    controller.z + z * dz - local.x * dx);
        }

        Pos bus() {
            return world(new Pos(-1, 0, FRONT));
        }
    }

    final Site site;
    private final byte[] rolls;

    private MeteorPlan(Site site, byte[] rolls) {
        this.site = Objects.requireNonNull(site);
        if (rolls.length != SIZE) throw new IllegalArgumentException("Incomplete meteor");
        this.rolls = rolls.clone();
        for (byte r : this.rolls) site.type.kind(r);
    }

    static MeteorPlan draw(Site site, IntUnaryOperator boundedRandom) {
        byte[] rolls = new byte[SIZE];
        for (int i = 0; i < SIZE; ++i) {
            int roll = boundedRandom.applyAsInt(100);
            site.type.kind(roll);
            rolls[i] = (byte) roll;
        }
        return new MeteorPlan(site, rolls);
    }

    int kind(int index) {
        return site.type.kind(rolls[index]);
    }

    Pos target(int index) {
        return site.world(BALL.get(index));
    }

    // The enclosing ActiveMachineRecipe is the job identity. One canonical record also binds
    // this roll vector to the original dimension, facing, coordinates and resolved palette.
    byte[] encode(boolean paid) {
        var bytes = new ByteArrayOutputStream(11000);
        try (var data = new DataOutputStream(bytes)) {
            data.write(rolls);
            data.writeBoolean(paid);
            data.writeInt(1);
            data.writeUTF(MACHINE);
            data.writeUTF(site.type.recipe);
            data.writeUTF(site.type.core);
            data.writeUTF(site.dimension);
            writePos(data, site.controller);
            data.writeByte(site.dx);
            data.writeByte(site.dz);
            data.writeByte(site.type.blocks.size());
            for (String id : site.type.blocks) data.writeUTF(id);
            for (int i = 0; i < SIZE; ++i) {
                writePos(data, target(i));
                data.writeByte(kind(i));
            }
            CRC32 crc = new CRC32();
            crc.update(bytes.toByteArray());
            data.writeInt((int) crc.getValue());
            return bytes.toByteArray();
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static void writePos(DataOutputStream data, Pos pos) throws IOException {
        data.writeInt(pos.x);
        data.writeInt(pos.y);
        data.writeInt(pos.z);
    }

    record Saved(MeteorPlan plan, boolean paid) {}

    static Saved restore(Site expected, byte[] bytes) {
        if (bytes.length <= SIZE) return null;
        for (int i = 0; i < SIZE; i++) if (bytes[i] < 0 || bytes[i] >= 100) return null;
        MeteorPlan plan = new MeteorPlan(expected, Arrays.copyOf(bytes, SIZE));
        boolean paid = bytes[SIZE] == 1;
        return Arrays.equals(plan.encode(paid), bytes) ? new Saved(plan, paid) : null;
    }

    interface Landing {
        boolean ready();
        boolean clear(Pos local);
        boolean stage(int index);
        boolean approve();
        boolean pay();
        void receipt(byte[] completed);
        void rollback();
        void publish();
    }

    static boolean vacant(Landing landing) {
        if (!landing.ready()) return false;
        for (Pos pos : CLEARANCE) if (!landing.clear(pos)) return false;
        return true;
    }

    /** One server-thread transaction. No callbacks may take ownership of another job's writes. */
    static boolean commit(Saved saved, Landing landing) {
        if (saved == null) return false;
        if (saved.paid) return true;
        if (!vacant(landing)) return false;
        byte[] completed = saved.plan.encode(true);
        boolean paid = false;
        try {
            for (int i = 0; i < SIZE; ++i) if (!landing.stage(i)) return false;
            if (!landing.approve() || !landing.pay()) return false;
            landing.receipt(completed);
            paid = true;
        } finally {
            if (!paid) landing.rollback();
        }
        // Inventory, world and receipt already agree. A notification failure must never reroll or repay.
        landing.publish();
        return true;
    }
}
