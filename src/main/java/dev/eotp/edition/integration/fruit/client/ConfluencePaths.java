package dev.eotp.edition.integration.fruit.client;

import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Controller-local paths in blocks. No scene images or prerecorded particles are loaded. */
final class ConfluencePaths {
    static final int COUNT=53, STEPS=105;
    static final Vec3 HEART=new Vec3(0,11.34,-10.65);
    static final List<Orbit> ALL = load();
    static final double END = ALL.stream().mapToDouble(r -> r.start+.36+r.seconds).max().orElseThrow();
    static final double CYCLE=10;

    record Orbit(int rgb, ResourceLocation fruit, Vec3[] path, double start, double seconds) {
        // Each start is exactly at a hanging fruit. Ease outward before accelerating into the core.
        Vec3 sample(double u) {
            if (u<=0) return path[0];
            if (u>=1) return path[STEPS-1];
            double t=u*u*(1.87-.87*u)*(STEPS-1);
            int i=Math.min(STEPS-2,(int)t);
            return path[i].lerp(path[i+1],t-i);
        }
        double age(double t) { return t-start; }
        double flight(double t) { return (age(t)-.36)/seconds; }
        double scale(double t) {
            return 1-smooth((age(t)-.015)/.415)*(1-smooth((t-9.13)/.73));
        }
        BlockPos anchor(BlockPos origin, Direction front) {
            var offset=rotate(path[0],front);
            return origin.offset((int)offset.x,(int)offset.y,(int)offset.z);
        }
    }
    static double smooth(double t) {
        return t<=0 ? 0 : t>=1 ? 1 : t*t*(3-2*t);
    }
    static Vec3 rotate(Vec3 p, Direction front) {
        return switch(front) {
            case SOUTH -> p;
            case EAST -> new Vec3(p.z,p.y,-p.x);
            case NORTH -> new Vec3(-p.x,p.y,-p.z);
            case WEST -> new Vec3(-p.z,p.y,p.x);
            default -> throw new IllegalArgumentException("horizontal only");
        };
    }

    private static List<Orbit> load() {
        var result = new ArrayList<Orbit>(COUNT);
        try(var in=new DataInputStream(Objects.requireNonNull(
                dev.eotp.core.EOTPCore.class.getResourceAsStream("/eotp/citrus_orbits.bin")))) {
            if(in.readInt()!=0x43495431) throw new IOException("Bad confluence signature");
            for (int i=0;i<COUNT;i++) {
                int rgb=in.readInt();
                String name=switch(rgb) {
                    case 0xff7a0b -> "citrinium";
                    case 0xff1b18 -> "malonium";
                    case 0x9642ff -> "vinium";
                    case 0x8ffa26 -> "actinidium";
                    case 0xff164f -> "myricanium";
                    case 0xff6182 -> "lichinium";
                    case 0xff8036 -> "persinium";
                    case 0xff2612 -> "crataegium";
                    default -> throw new IOException("Unknown fruit in confluence path "+i);
                };
                var path=new Vec3[STEPS];
                double length=0;
                for(int n=0;n<STEPS;n++) {
                    path[n]=new Vec3(in.readShort()*.01,in.readShort()*.01,in.readShort()*.01);
                    if(n>0) length+=path[n].distanceTo(path[n-1]);
                }
                if(path[STEPS-1].distanceToSqr(HEART)>1e-6) throw new IOException("Disconnected path "+i);
                result.add(new Orbit(rgb, ResourceLocation.fromNamespaceAndPath("kubejs",name+"_block"),
                        path,.31+(i*23%COUNT)*.078,2.21+.022*length+.17*(1+Math.cos(i*23.17))));
            }
            if(in.read()!=-1) throw new IOException("Unexpected confluence data");
        } catch(IOException ex) {throw new IllegalStateException(ex);}
        return List.copyOf(result);
    }
    private ConfluencePaths() {}
}
