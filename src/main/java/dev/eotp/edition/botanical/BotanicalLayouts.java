package dev.eotp.edition.botanical;

import dev.eotp.core.botanical.AlfheimTrade;
import dev.eotp.core.botanical.PlatformRecipe;
import cn.howxu.mmcr.api.machine.BlockPredicate;
import cn.howxu.mmcr.api.machine.MachineRegistry;
import cn.howxu.mmcr.api.machine.MachineStructureDefinition;
import cn.howxu.mmcr.api.machine.MachineStructureRegistry;
import cn.howxu.mmcr.api.recipe.MachineRecipe;
import cn.howxu.mmcr.internal.registration.RuntimeContentCoordinator;
import cn.howxu.mmcr.internal.sync.RuntimeContentVersion;
import dev.eotp.core.botanical.PlatformRecipe.Platform;
import dev.eotp.core.botanical.PlatformRecipe.Support;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Loaded recipes, not a list of material names, own the reusable structures. Known names are retained
 * for packs, saved controllers and translations. A reload computes a fresh immutable index. There is
 * no recipe search in the machine's tick loop and no world access in the async recipe planner.
 */
public final class BotanicalLayouts {
    // Compare the public value object, not Core's package-private codec default.
    static final PlatformRecipe.Replacement UNCHANGED =
            new PlatformRecipe.Replacement(Optional.empty(), Optional.empty(), Optional.empty());
    static final String PLATE_PREFIX = "botanical/plate/";
    static final String GATE_PREFIX = "botanical/gate/";
    private static final String NS = "eotp_core";
    private static volatile BotanicalLayouts current = new BotanicalLayouts(List.of());
    private final Map<Platform,ResourceLocation> plates;
    private final Map<AlfheimTrade.Gate,ResourceLocation> gates;
    private final List<ResourceLocation> extraBeds, extraFrames;
    private record Merged(List<ResourceLocation> declared, List<ResourceLocation> ids) {}
    private volatile Merged platePools, gatePools;

    public static BotanicalLayouts current() { return current; }

    BotanicalLayouts(Iterable<RecipeHolder<?>> recipes) {
        var beds = new LinkedHashMap<Platform,ResourceLocation>();
        var frames = new LinkedHashMap<AlfheimTrade.Gate,ResourceLocation>();
        var named = new LinkedHashSet<ResourceLocation>();
        beds.put(Platform.DEFAULT, BotanicalRoutes.forPlate(Platform.DEFAULT));
        for (var holder : recipes) {
            if (holder.value() instanceof PlatformRecipe plate && plate.rules().replace().equals(UNCHANGED)) {
                beds.computeIfAbsent(plate.rules().platform(), rule -> {
                    var known = BotanicalRoutes.forPlate(rule);
                    if (known != null) return known;
                    return id(PLATE_PREFIX,rule.center(),key(rule.center())+"|"+key(rule.edge())+"|"+key(rule.corner()));
                });
            } else if (holder.value() instanceof AlfheimTrade trade && trade.change().isEmpty() && !trade.isReturnRecipe()) {
                frames.computeIfAbsent(trade.gate(), gate -> {
                    // The native portal groups trades by the entire Gate, including pylon requirements and cost.
                    var known = BotanicalRoutes.customPool(gate.frame());
                    return known != null && named.add(known) ? known : gateId(gate);
                });
            }
        }
        plates = java.util.Collections.unmodifiableMap(beds);
        gates = java.util.Collections.unmodifiableMap(frames);
        extraBeds = extras(plates,PLATE_PREFIX);
        extraFrames = extras(gates,GATE_PREFIX);
    }
    private static List<ResourceLocation> extras(Map<?,ResourceLocation> pools, String prefix) {
        return pools.values().stream().filter(id -> id.getPath().startsWith(prefix)).distinct().sorted().toList();
    }
    private static String key(Support part) {
        if (part.tag() != null) return "#" + part.tag().location();
        if (part.exact() != null) return part.exact().toString();
        return BuiltInRegistries.BLOCK.getKey(part.block()).toString();
    }
    private static ResourceLocation id(String prefix, Support first, String identity) {
        var representative = first.tag() == null
                ? BuiltInRegistries.BLOCK.getKey(first.exact() != null ? first.exact().getBlock() : first.block())
                : first.tag().location();
        var guid = UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8));
        return ResourceLocation.fromNamespaceAndPath(NS, prefix + (first.tag() != null ? "tag/" : "block/")
                + representative.getNamespace() + "/" + representative.getPath() + "/" + guid);
    }
    private static ResourceLocation gateId(AlfheimTrade.Gate gate) {
        var frame = gate.frame();
        return id(GATE_PREFIX,frame.plain(),key(frame.plain())+"|"+key(frame.glimmering())+"|"
                + gate.opening()+"|"+gate.count()+"|"+gate.positions()+"|"+gate.swirl()+"|"+gate.color());
    }
    static boolean generated(ResourceLocation pool, boolean plate) {
        return pool != null && NS.equals(pool.getNamespace()) && pool.getPath().startsWith(plate ? PLATE_PREFIX : GATE_PREFIX);
    }
    // Decode only the presentation hint. Clients receive the complete pool ID in MMCR's native snapshot.
    static ResourceLocation primary(ResourceLocation pool, boolean plate) {
        if (!generated(pool,plate)) return null;
        String tail = pool.getPath().substring((plate ? PLATE_PREFIX : GATE_PREFIX).length());
        int end = tail.lastIndexOf('/');
        if (end < 0 || !tail.startsWith("block/")) return null;
        int split = tail.indexOf('/',6);
        if (split <= 6 || split >= end-1) return null;
        return ResourceLocation.tryBuild(tail.substring(6,split),tail.substring(split+1,end));
    }
    static boolean isFrameMaterial(ResourceLocation block) {
        for (var pool : MachineRegistry.recipePoolsForMachine(BotanicalRoutes.GATE))
            if (block.equals(primary(pool,false))) return true;
        return false;
    }
    ResourceLocation pool(Platform bed) { return plates.get(bed); }
    ResourceLocation pool(AlfheimTrade.Gate gate) { return gates.get(gate); }

    private static int specificity(Support support) {
        return support.exact() != null ? 2 : support.block() != null ? 1 : 0;
    }
    // Resolve shared centres using every cell. Ambiguous, equally-specific beds cannot select a wrong pool.
    ResourceLocation matchBed(Function<BlockPos, BlockState> read, BlockPos center) {
        BlockState[] actual = new BlockState[9];
        for (int i=0;i<9;i++) {
            actual[i] = read.apply(center.offset(i%3-1,0,i/3-1));
            if (actual[i] == null) return null;
        }
        int best = -1;
        ResourceLocation result = null;
        next: for (var pair : plates.entrySet()) {
            var rule = pair.getKey();
            int score = 0;
            for (int i=0;i<9;i++) {
                var expected = rule.at(i%3-1,i/3-1);
                if (!expected.test(actual[i])) continue next;
                score += specificity(expected);
            }
            if (score > best) { best = score; result = pair.getValue(); }
            else if (score == best && !pair.getValue().equals(result)) result = null;
        }
        return result;
    }

    // Keep the registered default first. MachineRegistry and the server -> client snapshot both read this list.
    public List<ResourceLocation> append(ResourceLocation machine, List<ResourceLocation> defaults) {
        boolean plate = BotanicalRoutes.PLATE.equals(machine);
        if (!plate && !BotanicalRoutes.GATE.equals(machine)) return defaults;
        var auto = plate ? extraBeds : extraFrames;
        if (auto.isEmpty()) return defaults;
        var cached = plate ? platePools : gatePools;
        if (cached != null && cached.declared().equals(defaults)) return cached.ids();
        var all = new LinkedHashSet<>(defaults);
        all.addAll(auto);
        var merged = new Merged(List.copyOf(defaults),List.copyOf(all));
        if (plate) platePools = merged; else gatePools = merged;
        return merged.ids();
    }

    private static BlockPredicate predicate(Support part) {
        if (part.tag() != null) return new BlockPredicate.OfTag(part.tag());
        if (part.exact() != null) return new BlockPredicate.OfBlockState(part.exact());
        return new BlockPredicate.OfBlock(part.block());
    }
    private Map<Character,BlockPredicate> candidates(boolean plate) {
        var groups = new LinkedHashMap<Character,LinkedHashSet<BlockPredicate>>();
        if (plate) {
            for (var rule : plates.keySet()) {
                groups.computeIfAbsent('B',c -> new LinkedHashSet<>()).add(predicate(rule.center()));
                groups.computeIfAbsent('X',c -> new LinkedHashSet<>()).add(predicate(rule.corner()));
                groups.computeIfAbsent('E',c -> new LinkedHashSet<>()).add(predicate(rule.edge()));
            }
        } else {
            groups.computeIfAbsent('W',c -> new LinkedHashSet<>()).add(new BlockPredicate.OfTag(
                    net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK,ResourceLocation.parse("botania:livingwood_logs"))));
            groups.computeIfAbsent('G',c -> new LinkedHashSet<>()).add(new BlockPredicate.OfTag(
                    net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK,ResourceLocation.parse("botania:glimmering_livingwood_logs"))));
            for (var gate : gates.keySet()) {
                groups.get('W').add(predicate(gate.frame().plain()));
                groups.get('G').add(predicate(gate.frame().glimmering()));
            }
        }
        Map<Character,BlockPredicate> result = new LinkedHashMap<>();
        groups.forEach((c,parts) -> result.put(c,parts.size()==1 ? parts.getFirst() : new BlockPredicate.AnyOf(List.copyOf(parts))));
        return result;
    }

    // Only the material symbols change. Native ports, upgrades, air, dimensions and all unrelated machines survive intact.
    MachineStructureDefinition expand(MachineStructureDefinition base) {
        boolean plate = BotanicalRoutes.PLATE.equals(base.machineId());
        if (!plate && !BotanicalRoutes.GATE.equals(base.machineId())) return base;
        var choices = candidates(plate);
        boolean exact = plate ? plates.keySet().stream().anyMatch(r ->
                r.center().exact()!=null || r.corner().exact()!=null || r.edge().exact()!=null) :
                gates.keySet().stream().anyMatch(g -> g.frame().plain().exact()!=null || g.frame().glimmering().exact()!=null);
        var parts = new ArrayList<MachineStructureDefinition.Declaration>();
        for (var d : base.declarations()) {
            var raw = d.pattern();
            var changed = new LinkedHashMap<>(raw.pattern());
            raw.symbolsByPosition().forEach((pos,symbol) -> {
                var choice = choices.get(symbol);
                if (choice != null) changed.put(pos,choice);
            });
            var pattern = raw.withPattern(changed);
            parts.add(new MachineStructureDefinition.Declaration(d.kind(),pattern,d.portRequirements(),
                    d.portTierRequirements(),d.dynamicPatterns(),d.requirements(),exact || d.stateSensitive()));
        }
        return new MachineStructureDefinition(base.machineId(),parts);
    }

    void install(Map<ResourceLocation,MachineRecipe> recipes) {
        synchronized (RuntimeContentVersion.lock()) {
            var previous = current;
            var before = MachineStructureRegistry.dynamicSnapshot();
            var structures = new LinkedHashMap<>(before);
            for (var machine : List.of(BotanicalRoutes.PLATE,BotanicalRoutes.GATE)) {
                var active = BotanicalRoutes.PLATE.equals(machine) ? extraBeds : extraFrames;
                var old = BotanicalRoutes.PLATE.equals(machine) ? previous.extraBeds : previous.extraFrames;
                if (active.isEmpty() && old.isEmpty()) continue;
                var base = before.getOrDefault(machine,MachineStructureRegistry.startupSnapshot().get(machine));
                if (base != null) structures.put(machine,expand(base));
            }
            boolean update = !structures.equals(before);
            current = this;
            try {
                if (update) MachineStructureRegistry.replaceDynamic(structures);
                RuntimeContentCoordinator.replaceKubeJSRecipesAndSnapshot(recipes);
            } catch (RuntimeException | Error failure) {
                current = previous;
                if (update) MachineStructureRegistry.replaceDynamic(before);
                throw failure;
            }
        }
    }
}
