package cn.howxu.mmcr.client.ui;

import com.google.gson.JsonObject;
import java.io.StringReader;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Synthetic selector workload, not a rendering benchmark. Never requires a Level or real machines. */
class UiRoutingScaleTest {
    private static final int MACHINES = 1_000;
    private static final int RECIPES = 20_000;

    @AfterEach void clear() {
        UiTemplates.endJei();
        UiTemplates.replaceScriptBindings(UiBindings.EMPTY);
        UiTemplates.publish(UiResources.EMPTY);
    }

    @Test void manyMachinesAndRecipesShareOneParsedTemplateAndDiscardStaleOwners() throws Exception {
        var source = new HashMap<ResourceLocation, JsonObject>();
        var pools = new ResourceLocation[MACHINES];
        var recipeIds = new ResourceLocation[RECIPES];
        var owners = new HashMap<ResourceLocation, List<ResourceLocation>>();
        var selectors = new JsonObject();
        var routes = new JsonObject();
        routes.addProperty("schema", 1);
        routes.add("machine", selectors);
        source.put(ResourceLocation.parse("test:mmcr_ui/bindings/routes.json"), routes);
        var layout = UiResources.readJson(new StringReader("""
                {"schema":1,"size":[168,110],"widgets":[{"id":"time","type":"label","x":3,"y":3,
                "width":144,"height":10,"bind":"duration"}]}
                """));
        source.put(ResourceLocation.parse("test:mmcr_ui/layouts/jei/one.json"), layout);
        for (int i = 0; i < MACHINES; i++) {
            var machine = ResourceLocation.parse("test:machine_" + i);
            pools[i] = ResourceLocation.parse("test:pool_" + i);
            owners.put(machine, List.of(pools[i]));
            var route = new JsonObject();
            route.addProperty("jei_layout", "test:one");
            selectors.add(machine.toString(), route);
        }
        for (int i = 0; i < RECIPES; i++) recipeIds[i] = ResourceLocation.parse("test:recipe_" + i);
        var t0 = System.nanoTime();
        var files = UiResources.compile(source, id -> true, id -> false, message -> fail(message));
        UiTemplates.publish(files);
        UiTemplates.beginJei();
        UiTemplates.machinePools(owners);
        var t1 = System.nanoTime();
        var expected = UiTemplates.select(pools[0], pools[0], recipeIds[0]).view();
        assertFalse(expected.empty());
        var hits = 0;
        for (int i = 0; i < RECIPES; i++) {
            var id = pools[i % MACHINES];
            if (UiTemplates.select(id, id, recipeIds[i]).view() == expected) hits++;
        }
        var t2 = System.nanoTime();
        assertEquals(RECIPES, hits);
        int repeat = 0;
        var start = System.nanoTime();
        for (int pass = 0; pass < 5; pass++) {
            for (int i = 0; i < RECIPES; i++) {
                var id = pools[i % MACHINES];
                if (UiTemplates.select(id, id, recipeIds[i]).view() == expected) repeat++;
            }
        }
        var t3 = System.nanoTime();
        assertEquals(5 * RECIPES, repeat);
        UiTemplates.machinePools(Map.of());
        for (int i = 0; i < MACHINES; i++) assertTrue(UiTemplates.select(pools[i], pools[i], recipeIds[i]).view().empty());
        System.out.println("UI-C3 selectors synthetic, 1000 machines and 20000 recipe IDs, compile/index ns="
                + (t1 - t0) + ", first 20000 ns=" + (t2 - t1) + ", cached 100000 ns=" + (t3 - start));
    }
}
