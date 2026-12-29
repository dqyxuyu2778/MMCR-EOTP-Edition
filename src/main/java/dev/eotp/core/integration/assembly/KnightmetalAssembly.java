package dev.eotp.core.integration.assembly;

import cn.howxu.mmcr.api.machine.BlockArray;
import cn.howxu.mmcr.api.machine.definition.RecipeStartContext;
import cn.howxu.mmcr.api.recipe.requirement.ItemRequirement;
import cn.howxu.mmcr.compat.kubejs.MachineStructureBuilderJS;
import cn.howxu.mmcr.compat.kubejs.MachineStructureStageBuilderJS;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;

/** Assign each physical bus an MMCR routing tag in controller-local order.
 * The native structure cache rotates the tags together with the pattern. */
public final class KnightmetalAssembly {
    private KnightmetalAssembly() {}
    public static final String POOL = "kubejs:knightmetal_assembly_line";
    public static final int MIN = 4, MAX = 16;
    public static String station(int index) {
        if (index < 1 || index > MAX) throw new IllegalArgumentException("Assembly station " + index);
        return "eotp_station_" + index;
    }

    public static BlockArray route(BlockArray pattern) {
        var buses = new ArrayList<BlockPos>();
        pattern.forSymbols(c -> c == 'I', (pos, c) -> buses.add(pos.immutable()));
        if (buses.size() < MIN || buses.size() > MAX)
            throw new IllegalArgumentException("Expected 4 to 16 individual assembly inputs");
        buses.sort(Comparator.comparingInt(BlockPos::getX));
        for (int i = 0; i < buses.size(); i++) {
            if (i > 0 && buses.get(i).getX() != buses.get(i-1).getX() + 1)
                throw new IllegalArgumentException("Input stations must form a row");
            pattern = pattern.tagged(buses.get(i), station(i + 1));
        }
        return pattern;
    }

    public static void addStage(MachineStructureBuilderJS machine, Consumer<MachineStructureStageBuilderJS> layout) {
        var stage = new MachineStructureStageBuilderJS(POOL);
        layout.accept(stage);
        var spec = stage.build();
        machine.fullStructure(route(spec.pattern()), spec.portRequirements(), spec.portTierRequirements(),
                spec.dynamicPatterns(), spec.requirements());
    }

    /** Keep hand-written mmcr:machine_recipe data ordered as well. MMCR performs every debit. */
    public static void beforeStart(RecipeStartContext ctx) {
        int used = 0;
        var changed = false;
        var reqs = new ArrayList<>(ctx.requirements());
        for (int i = 0; i < reqs.size(); ++i) {
            if (!(reqs.get(i) instanceof ItemRequirement r) || !r.io().isInput()) continue;
            if (++used > MAX) { ctx.cancel(); return; }
            var route = List.of(station(used));
            if (route.equals(r.tags())) continue;
            reqs.set(i, new ItemRequirement(r.io(), r.item(), r.count(), r.stack(), r.chance(),
                    route, r.components(), r.consumeChance()));
            changed = true;
        }
        if (used == 0 || ctx.machineContext().controller().currentStructureSnapshot().matchedStage() + MIN - 1 < used) {
            ctx.cancel();
            return;
        }
        if (changed) ctx.setRequirements(reqs);
    }

    /** Preserve native JEI, fluid inputs, chance, energy and validation. Only route item inputs. */
    public static JsonObject recipe(JsonObject original) {
        var json = original.deepCopy();
        json.addProperty("type", "mmcr:machine_recipe");
        json.addProperty("recipe_pool", POOL);
        var reqs = json.getAsJsonArray("requirements");
        if (reqs == null) throw new IllegalArgumentException("Missing assembly line requirements");
        int used = 0;
        boolean stage = false;
        for (var element : reqs) {
            var r = element.getAsJsonObject();
            String type = r.get("type").getAsString();
            if ("mmcr:stage".equals(type)) stage = true;
            if (!"minecraft:item".equals(type) || (r.has("io") && !"input".equals(r.get("io").getAsString()))) continue;
            var tags = new JsonArray();
            tags.add(station(++used));
            r.add("tags", tags);
        }
        if (used < 1) throw new IllegalArgumentException("At least one assembly input is required");
        if (used > MIN && !stage) {
            var length = new JsonObject();
            length.addProperty("type", "mmcr:stage");
            length.addProperty("min_stage", used - MIN + 1);
            reqs.add(length);
        }
        return json;
    }
}
