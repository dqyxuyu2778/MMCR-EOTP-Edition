package dev.eotp.edition.botanical;

import dev.eotp.core.botanical.GatewayStyle;
import cn.howxu.mmcr.compat.jei.recipe.RecipeText;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** A client view only. Recipes keep the actual pool, ID and handler for transfers, bookmarks and execution. */
public final class BotanicalJeiGroups {
    private static final Map<ResourceLocation, ResourceLocation> ALIASES = routes();

    private BotanicalJeiGroups() {}

    private static Map<ResourceLocation, ResourceLocation> routes() {
        Map<ResourceLocation, ResourceLocation> result = new LinkedHashMap<>();
        for (var bed : BotanicalRoutes.BEDS) result.put(bed.pool(), BotanicalRoutes.PLATE);
        result.put(BotanicalRoutes.WOOD,BotanicalRoutes.GATE);
        for (var style : GatewayStyle.STYLES) result.put(style.pool(), BotanicalRoutes.GATE);
        return Map.copyOf(result);
    }

    public static ResourceLocation category(ResourceLocation pool) {
        if (BotanicalLayouts.generated(pool,true)) return BotanicalRoutes.PLATE;
        if (BotanicalLayouts.generated(pool,false)) return BotanicalRoutes.GATE;
        return ALIASES.getOrDefault(pool, pool);
    }

    public static boolean dynamic(ResourceLocation pool) {
        return BotanicalLayouts.generated(pool,true) || BotanicalLayouts.generated(pool,false);
    }

    public static boolean routed(ResourceLocation pool) {
        return pool != null && (ALIASES.containsKey(pool) || dynamic(pool));
    }

    /** Workstations recur once per physical route. Recipe displays must never be deduplicated. */
    public static <T> Map<ResourceLocation, List<T>> group(Map<ResourceLocation, List<T>> byPool, boolean controllers) {
        if (byPool.keySet().stream().noneMatch(BotanicalJeiGroups::routed)) return byPool;
        var merged = new LinkedHashMap<ResourceLocation, List<T>>();
        byPool.forEach((pool, entries) -> {
            var key = category(pool);
            if (!BotanicalRoutes.owns(key)) {
                merged.put(pool,entries);
                return;
            }
            var values = merged.computeIfAbsent(key, ignored -> new ArrayList<>());
            for (var value : entries) if (!controllers || !values.contains(value)) values.add(value);
        });
        merged.replaceAll((key, entries) -> BotanicalRoutes.owns(key) ? List.copyOf(entries) : entries);
        return merged;
    }

    public static String labelKey(ResourceLocation pool) {
        return pool.toLanguageKey("jei.eotp_core.botanical_type");
    }

    /** The dark shades are sampled or shade-matched to the frame or the centre block of the bed. */
    public static int tint(ResourceLocation pool) {
        if (BotanicalLayouts.generated(pool,true)) return 0x485139;
        if (BotanicalLayouts.generated(pool,false)) return 0x374C59;
        for (var style : GatewayStyle.STYLES) if (style.pool().equals(pool)) return style.ink();
        return switch (pool.getPath()) {
            case "elven_gateway_livingwood" -> 0x421909;
            case "terra_plate_livingrock" -> 0x504633;
            case "terra_plate_vinium" -> 0x4D1E85;
            case "terra_plate_tri_realm" -> 0x1B5025;
            case "terra_plate_gravitite" -> 0x741366;
            default -> 0x404040;
        };
    }

    public static net.minecraft.network.chat.MutableComponent typeLabel(ResourceLocation pool) {
        if (ALIASES.containsKey(pool)) return Component.translatable(labelKey(pool));
        boolean plate = BotanicalLayouts.generated(pool,true);
        var id = BotanicalLayouts.primary(pool,plate);
        Component name;
        if (id != null) name = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(id)
                .map(block -> (Component) block.getName()).orElseGet(() -> Component.translatable(id.toLanguageKey("block")));
        else {
            String path = pool.getPath();
            String key = path.substring((plate ? BotanicalLayouts.PLATE_PREFIX : BotanicalLayouts.GATE_PREFIX).length());
            int end = key.lastIndexOf('/');
            String tag = key.startsWith("tag/") && end > 4 ? key.substring(4,end).replaceFirst("/",":") : "";
            name = tag.isBlank() ? Component.translatable(plate ? "block.botania.terra_plate" : "block.botania.alfheim_portal")
                    : Component.translatableWithFallback("tag.block." + tag.replace(':','.').replace('/','.'),"#" + tag);
        }
        return Component.translatable("jei.eotp_core.botanical_type.auto",name);
    }

    // Keep native slots, timers, mana rows, overflow and transfer buttons. SMALL has just two text
    // rows; on that preset append the label to duration. MEDIUM has a free third line.
    public static List<RecipeText> typed(List<RecipeText> nativeLines, ResourceLocation pool, int ticks, int limit) {
        if (!routed(pool) || nativeLines.isEmpty()) return nativeLines;
        var lines = new ArrayList<>(nativeLines);
        var type = typeLabel(pool).withColor(tint(pool));
        if (lines.size() < limit) lines.add(new RecipeText(type));
        else lines.set(0,new RecipeText(RecipeText.duration(ticks).copy().append("  ").append(type)));
        return List.copyOf(lines);
    }
}
