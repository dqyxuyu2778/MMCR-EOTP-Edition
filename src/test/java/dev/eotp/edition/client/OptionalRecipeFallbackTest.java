package dev.eotp.edition.client;

import cn.howxu.mmcr.api.recipe.FluidInput;
import cn.howxu.mmcr.api.recipe.ItemInput;
import cn.howxu.mmcr.api.recipe.requirement.FluidRequirement;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.crafting.FluidIngredient;
import cn.howxu.mmcr.api.recipe.ItemOutput;
import cn.howxu.mmcr.api.recipe.MachineRecipe;
import cn.howxu.mmcr.api.recipe.requirement.ItemRequirement;
import cn.howxu.mmcr.api.recipe.requirement.RequirementHandlerRegistry;
import cn.howxu.mmcr.compat.jei.MachineRecipeDisplay;
import cn.howxu.mmcr.compat.jei.MachineRecipeDisplays;
import cn.howxu.mmcr.internal.sync.RuntimeContentSnapshot;
import cn.howxu.mmcr.test.TestBootstrap;
import com.breakinblocks.neovitae.common.datacomponent.SpiritusType;
import dev.eotp.edition.integration.spiritus.SpiritusExtractor;
import dev.mmcrextra.api.client.jei.RecipePages;
import dev.mmcrextra.integration.spiritus.SpiritusRequirement;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Exercise valid displays through the same pool refresh and slot routes JEI uses, without a renderer. */
final class OptionalRecipeFallbackTest {
    private static final ResourceLocation METEOR = ResourceLocation.parse("kubejs:aether_meteor");
    private static final ResourceLocation SPIRITUS = ResourceLocation.parse("kubejs:spiritus_extractor");
    private static final ResourceLocation BLOOM = ResourceLocation.parse("eotp_core:spiritus/bloom");

    private static final RecipeModIndexFixture MOD_INDEX = new RecipeModIndexFixture();
    private static final List<Item> addedItems = new ArrayList<>();

    @BeforeAll static void bootstrap() throws Exception {
        TestBootstrap.bootstrap();
        TestBootstrap.registerRuntimeBuiltins();
        MOD_INDEX.prepare();
        // KubeJS and the pack's item registrars don't run in a unit-test JVM. Only their item IDs matter here.
        var items = (MappedRegistry<Item>) BuiltInRegistries.ITEM;
        items.unfreeze();
        try {
            for (var id : List.of(BLOOM, ResourceLocation.parse("kubejs:meteor_core"), ResourceLocation.parse("kubejs:aether_core"))) {
                if (!items.containsKey(id)) addedItems.add(Registry.register(items, id, new Item(new Item.Properties())));
            }
        } finally {
            items.freeze();
        }
    }

    @AfterAll static void restoreFixtures() throws ReflectiveOperationException {
        MOD_INDEX.close();

        // NeoForge has no single-entry unregister API. Remove only our appended test IDs, in reverse.
        for (var item : addedItems.reversed()) {
            var key = BuiltInRegistries.ITEM.getResourceKey(item).orElseThrow();
            var byId = (List<?>) registryIndex("byId");
            assertEquals(byId.size() - 1, BuiltInRegistries.ITEM.getId(item));
            byId.removeLast();
            ((Map<?, ?>) registryIndex("toId")).remove(item);
            ((Map<?, ?>) registryIndex("byKey")).remove(key);
            ((Map<?, ?>) registryIndex("byValue")).remove(item);
            ((Map<?, ?>) registryIndex("byLocation")).remove(key.location());
            ((Map<?, ?>) registryIndex("registrationInfos")).remove(key);
            assertFalse(BuiltInRegistries.ITEM.containsKey(key.location()));
        }
        addedItems.clear();
    }

    private static Object registryIndex(String name) throws ReflectiveOperationException {
        var field = MappedRegistry.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(BuiltInRegistries.ITEM);
    }

    @AfterEach void removeRoutes() {
        MmcrRecipePages.uninstall();
    }

    private static MachineRecipe meteor(boolean aether) {
        var core = BuiltInRegistries.ITEM.get(ResourceLocation.parse(aether ? "kubejs:aether_core" : "kubejs:meteor_core"));
        var input = ItemRequirement.input(new ItemInput(Ingredient.of(core), 1, null, 0f));
        return MachineRecipe.fromCanonical(METEOR.withSuffix(aether ? "/call" : "/meteor_core"), METEOR,
                200, List.of(input), List.of(), List.of(), 0, 1, false, false, false, Set.of());
    }

    private static MachineRecipe bloom(int cost) {
        return MachineRecipe.fromCanonical(SpiritusExtractor.recipe(3), SPIRITUS, 40, List.of(
                new SpiritusRequirement(SpiritusType.RAW, cost, List.of()),
                new SpiritusRequirement(SpiritusType.RUINA, 5, List.of()),
                ItemRequirement.output(new ItemOutput(BuiltInRegistries.ITEM.get(BLOOM), 1))),
                List.of(), List.of(), 0, 1, false, false, false, Set.of());
    }

    private static Map<ResourceLocation, List<MachineRecipeDisplay>> reload(long revision, MachineRecipe... recipes) {
        var sources = new LinkedHashMap<ResourceLocation, MachineRecipe>();
        var pools = new LinkedHashMap<ResourceLocation, List<ResourceLocation>>();
        for (var recipe : recipes) {
            sources.put(recipe.id(), recipe);
            pools.put(recipe.recipePoolId(), List.of(recipe.recipePoolId()));
        }
        return MachineRecipeDisplays.byPool(new RuntimeContentSnapshot(Map.of(), sources, Map.of(), Map.of(), pools, revision));
    }

    private static List<String> slots(MachineRecipeDisplay display, int height) {
        var calls = new ArrayList<String>();
        var loader = OptionalRecipeFallbackTest.class.getClassLoader();
        var slot = (IRecipeSlotBuilder) Proxy.newProxyInstance(loader, new Class<?>[]{IRecipeSlotBuilder.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("setSlotName")) calls.add((String) args[0]);
                    return method.getReturnType().isInstance(proxy) ? proxy : null;
                });
        var builder = (IRecipeLayoutBuilder) Proxy.newProxyInstance(loader, new Class<?>[]{IRecipeLayoutBuilder.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("addInputSlot") || method.getName().equals("addOutputSlot")) {
                        calls.add(method.getName() + ":" + args[0] + "," + args[1]);
                        return slot;
                    }
                    if (method.getName().equals("moveRecipeTransferButton")) calls.add("transfer:" + args[0] + "," + args[1]);
                    return method.getReturnType().isInstance(proxy) ? proxy : null;
                });
        var page = RecipePages.page(display.recipePoolId(), display.recipeId());
        assertNotNull(page);
        assertTrue(page.matches(display.recipePoolId(), display, 168, height));
        page.setRecipe(builder, display, null, 168, height);
        return calls;
    }

    @Test void validMeteorKeepsOneRealSlotWithOrWithoutPonder() {
        var recipes = List.of(meteor(true), meteor(false));
        MmcrRecipePages.install(Set.of("kubejs", "ldlib2", "revelationary")::contains);
        var regular = reload(1, recipes.getFirst(), recipes.getLast()).get(METEOR);
        assertEquals(2, regular.size());
        assertNull(RecipePages.layout(METEOR));
        for (var display : regular) {
            assertEquals(List.of("addInputSlot:10,12", "eotp_meteor_core", "transfer:149,89"), slots(display, 110));
            assertFalse(RecipePages.page(METEOR, display.recipeId()).matches(METEOR, display, 168, 96));
        }

        MmcrRecipePages.install(Set.of("kubejs", "ldlib2", "revelationary", "ponder")::contains);
        var paired = reload(2, recipes.getFirst(), recipes.getLast()).get(METEOR);
        assertEquals(96, RecipePages.layout(METEOR).height(110));
        for (var display : paired) {
            assertEquals(List.of("addInputSlot:7,5", "eotp_meteor_core", "transfer:67,6"), slots(display, 96));
            assertFalse(RecipePages.page(METEOR, display.recipeId()).matches(METEOR, display, 168, 110));
        }
        MmcrRecipePages.install(Set.of("kubejs", "revelationary", "ponder")::contains);
        assertNull(RecipePages.layout(METEOR));
        assertNull(RecipePages.page(METEOR, regular.getFirst().recipeId()));
        assertEquals(2, reload(3, recipes.getFirst(), recipes.getLast()).get(METEOR).size());
    }

    @Test void spiritusKeepsItsOutputAndVanillaHoverInAllThreeFrames() {
        try (var ignored = RequirementHandlerRegistry.openTestScope()) {
            RequirementHandlerRegistry.register(SpiritusRequirement.TYPE);
            MmcrRecipePages.install(Set.of("kubejs", "ldlib2", "neovitae")::contains);
            var d = reload(1, bloom(5)).get(SPIRITUS).getFirst();
            var page = RecipePages.page(SPIRITUS, d.recipeId());
            assertEquals(102, RecipePages.layout(SPIRITUS).height(110));
            assertEquals(71, RecipePages.layout(SPIRITUS).height(71));
            for (int height : List.of(71, 102, 110)) {
                int y = switch (height) { case 71 -> 46; case 102 -> 75; default -> 83; };
                assertEquals(List.of("addOutputSlot:16," + y, "spiritus_product"), slots(d, height));
                var tips = new ArrayList<Object>();
                var tip = (ITooltipBuilder) Proxy.newProxyInstance(getClass().getClassLoader(),
                        new Class<?>[]{ITooltipBuilder.class}, (p, method, args) -> {
                            if (method.getName().equals("add")) tips.add(args[0]);
                            return method.getReturnType().isInstance(p) ? p : null;
                        });
                page.getTooltip(tip, d, null, 17, y + 1, 168, height);
                assertTrue(tips.isEmpty(), "The product slot belongs to JEI");
                page.getTooltip(tip, d, null, 120, y + 8, 168, height);
                assertEquals(1, tips.size(), "Duration hover must move with the product row");
                assertFalse(page.matches(SPIRITUS, d, 167, height));
            }
            assertFalse(page.matches(SPIRITUS, d, 168, 96));
        }
    }

    @Test void mixedCategoriesRecoverIndependentlyOnSameIdChangesAndReinstall() {
        try (var ignored = RequirementHandlerRegistry.openTestScope()) {
            RequirementHandlerRegistry.register(SpiritusRequirement.TYPE);
            var mods = Set.of("kubejs", "ldlib2", "revelationary", "ponder", "neovitae");
            MmcrRecipePages.install(mods::contains);
            var aether = meteor(true);
            var foreign = aether.withId(ResourceLocation.parse("test:other_fall"));
            var valid = bloom(5);
            var mixed = reload(1, aether, foreign, valid);
            assertEquals(110, RecipePages.layout(METEOR).height(110));
            assertEquals(102, RecipePages.layout(SPIRITUS).height(110));
            assertEquals(2, mixed.get(METEOR).size());
            var original = mixed.get(SPIRITUS).getFirst();
            var changed = reload(2, aether, bloom(4)).get(SPIRITUS).getFirst();
            assertEquals(original.recipeId(), changed.recipeId());
            assertEquals(96, RecipePages.layout(METEOR).height(110));
            assertEquals(110, RecipePages.layout(SPIRITUS).height(110));
            assertFalse(RecipePages.page(SPIRITUS, changed.recipeId()).matches(SPIRITUS, changed, 168, 110));
            var other = valid.withId(ResourceLocation.parse("test:other_spiritus"));
            reload(3, valid, other);
            assertEquals(110, RecipePages.layout(SPIRITUS).height(110));
            assertEquals(List.of("addOutputSlot:16,83", "spiritus_product"), slots(original, 110));
            reload(4, valid);
            assertEquals(102, RecipePages.layout(SPIRITUS).height(110));
            MmcrRecipePages.uninstall();
            assertNull(RecipePages.layout(SPIRITUS));
            assertNull(RecipePages.page(METEOR, aether.id()));
            MmcrRecipePages.install(mods::contains);
            reload(1, valid, aether);
            assertEquals(102, RecipePages.layout(SPIRITUS).height(110));
            assertEquals(96, RecipePages.layout(METEOR).height(110));
        }
    }

    @Test void compactStoneHeightRequiresRealResidentFluidsAndResetsWhenThePoolDisappears() {
        var pool = ResourceLocation.parse("kubejs:stone_generator");
        var water = FluidRequirement.input(new FluidInput(FluidIngredient.of(Fluids.WATER), 1000, 0f));
        var lava = FluidRequirement.input(new FluidInput(FluidIngredient.of(Fluids.LAVA), 1000, 0f));
        var product = ItemRequirement.output(new ItemOutput(Items.COBBLESTONE, 1));
        var stone = MachineRecipe.fromCanonical(pool.withSuffix("/cobblestone"), pool, 20,
                List.of(lava, water, product), List.of(), List.of(), 0, 1, false, false, false, Set.of());
        MmcrRecipePages.install(Set.of("kubejs", "ldlib2")::contains);
        var layout = RecipePages.layout(pool);
        assertEquals(110, layout.height(110));
        var display = reload(1, stone).get(pool).getFirst();
        assertEquals(96, layout.height(110));
        assertEquals(List.of("addInputSlot:68,48", "addInputSlot:68,22", "addOutputSlot:128,35", "transfer:149,77"),
                slots(display, 96));
        reload(2, stone, stone.withId(pool.withSuffix("/unknown")));
        assertEquals(110, layout.height(110));
        reload(3, stone);
        assertEquals(96, layout.height(110));
        reload(4);
        assertEquals(110, layout.height(110));
    }
}
