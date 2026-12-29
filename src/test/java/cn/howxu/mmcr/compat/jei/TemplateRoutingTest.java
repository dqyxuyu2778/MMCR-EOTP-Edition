package cn.howxu.mmcr.compat.jei;

import cn.howxu.mmcr.MMCR;
import cn.howxu.mmcr.api.recipe.ItemInput;
import cn.howxu.mmcr.api.recipe.ItemOutput;
import cn.howxu.mmcr.api.recipe.MachineRecipe;
import cn.howxu.mmcr.api.recipe.requirement.EnergyRequirement;
import cn.howxu.mmcr.api.recipe.requirement.ItemRequirement;
import cn.howxu.mmcr.api.recipe.requirement.MachineRequirement;
import cn.howxu.mmcr.api.recipe.requirement.StageRequirement;
import cn.howxu.mmcr.client.ui.UiBindings;
import cn.howxu.mmcr.client.ui.UiTemplates;
import cn.howxu.mmcr.compat.jei.TemplateRecipePageTest.Area;
import cn.howxu.mmcr.compat.jei.TemplateRecipePageTest.Layout;
import cn.howxu.mmcr.compat.jei.recipe.layout.FixedRecipeLayout;
import cn.howxu.mmcr.internal.sync.RuntimeContentSnapshot;
import cn.howxu.mmcr.test.TestBootstrap;
import dev.mmcrextra.api.client.jei.RecipePage;
import dev.mmcrextra.api.client.jei.RecipePages;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.widgets.IDrawableWidget;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.fail;

/** Exercises resource loading, final catalog grouping, category geometry, JEI callbacks and cache invalidation together. */
class TemplateRoutingTest {
    private static final ResourceLocation POOL = ResourceLocation.parse("fixture:route");
    private static final ResourceLocation A = ResourceLocation.parse("fixture:a");
    private static final ResourceLocation B = ResourceLocation.parse("fixture:b");
    private static final ResourceLocation OWNER = ResourceLocation.parse("fixture:owner");
    private MachineRecipeCategory category;
    private long revision;

    @BeforeAll static void bootstrap() throws Exception {
        TestBootstrap.bootstrap();
        TestBootstrap.registerRuntimeBuiltins();
    }

    @BeforeEach void setup() {
        clear();
        var helper = (IGuiHelper) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{IGuiHelper.class}, (proxy, method, args) -> null);
        category = new MachineRecipeCategory(helper, POOL, MMCR.id("test_cube"), null);
    }

    @AfterEach void clear() {
        RecipePages.unregister(OWNER);
        TemplatePages.reset();
        UiTemplates.endJei();
        UiTemplates.replaceScriptBindings(UiBindings.EMPTY);
        UiTemplates.reload(ResourceManager.Empty.INSTANCE);
    }

    @Test void anyUnsupportedRecipeRestoresNativeGeometryAndEveryRealOutput() {
        install(layout(164, 88, 16), layout(164, 88, 42));
        var a = recipe(A);
        var b = recipe(B);
        var displays = reload(a, b);
        var first = displays.getFirst();
        assertTemplate(first, 164, 88, 16);
        assertTemplate(displays.getLast(), 164, 88, 42);
        for (var extra : List.<MachineRequirement>of(StageRequirement.input(2),
                ItemRequirement.output(new ItemOutput(Items.DIAMOND, 5)),
                ItemRequirement.input(new ItemInput(Items.CLAY_BALL, 9)))) {
            var mixed = reload(a, recipe(B, extra));
            assertNative(first); // The identical display object had already been cached as a template.
            assertNative(mixed.getFirst());
            assertNative(mixed.getLast());
            reload(a, b);
            assertTemplate(first, 164, 88, 16);
        }
        TemplatePages.refresh(Map.of(POOL, List.of()));
        assertNative(first);
        reload(a);
        assertTemplate(first, 164, 88, 16);
        assertThat(reload()).isEmpty(); // No map key at all when the last recipe disappears.
        assertNative(first);
    }

    @Test void differentWidthsOrHeightsNeverUseTheLastDisplayAsTheFrame() {
        for (var size : List.of(List.of(164, 96), List.of(158, 88))) {
            int width = size.getFirst(), height = size.getLast();
            install(layout(164, 88, 16), layout(width, height, 42));
            var a = recipe(A);
            var b = recipe(B);
            assertTemplate(reload(b).getFirst(), width, height, 42);
            var mixed = reload(b, a);
            assertNative(mixed.getFirst());
            assertNative(mixed.getLast());
            assertTemplate(reload(a).getFirst(), 164, 88, 16);
        }
    }

    @Test void javaIsProtectedUntilOptInAndNativeBypassesBothRoutes() {
        install(layout(164, 88, 16), layout(164, 88, 42));
        var calls = new ArrayList<String>();
        RecipePages.register(OWNER, routes -> routes.pool(POOL, marker(calls, "first")));
        var display = reload(recipe(A)).getFirst();
        assertThat(TemplatePages.frame(POOL)).isNull();
        assertThat(TemplatePages.keepsPage(POOL, display)).isTrue();
        build(display);
        // Replacing an owner invalidates a hit even without a catalog refresh.
        RecipePages.register(OWNER, routes -> routes.pool(POOL, marker(calls, "second")));
        build(display);
        assertThat(calls).containsExactly("first", "second");

        var replace = new UiBindings.Builder();
        replace.add(UiBindings.Scope.POOL, POOL.toString()).replacePage();
        UiTemplates.replaceScriptBindings(replace.build());
        build(display); // Script reload must not detach a slot belonging to the current JEI session.
        assertThat(calls).containsExactly("first", "second", "second");
        nextSession();
        assertTemplate(reload(recipe(A)).getFirst(), 164, 88, 16);
        assertThat(TemplatePages.keepsPage(POOL, display)).isFalse();

        var nativeOnly = new UiBindings.Builder();
        nativeOnly.add(UiBindings.Scope.RECIPE, A.toString()).nativePage();
        UiTemplates.replaceScriptBindings(nativeOnly.build());
        nextSession();
        assertNative(reload(recipe(A)).getFirst());
        assertThat(TemplatePages.keepsPage(POOL, display)).isFalse();
        assertThat(calls).hasSize(3);
    }

    @Test void rejectedExactJavaPageDoesNotRetryThePoolOrUseItsTemplate() {
        install(layout(168, 110, 16), layout(168, 110, 42));
        var calls = new ArrayList<String>();
        RecipePages.register(OWNER, routes -> {
            routes.pool(POOL, marker(calls, "pool"));
            routes.recipe(B, new RecipePage() {
                @Override public boolean matches(ResourceLocation pool, MachineRecipeDisplay d, int w, int h) {
                    calls.add("declined");
                    return false;
                }
                @Override public void setRecipe(IRecipeLayoutBuilder builder, MachineRecipeDisplay display,
                                                IFocusGroup focuses, int w, int h) {
                    fail("The exact page declined this display");
                }
            });
        });
        var displays = reload(recipe(A), recipe(B));
        build(displays.getFirst());
        assertNative(displays.getLast());
        assertThat(calls).containsExactly("pool", "declined");
    }

    @Test void rejectedExactReplacementFallsThroughToNativeWithoutTouchingThePool() {
        var working = layout(168, 110, 16);
        install(working, layout(168, 110, 42).replace("output.item[0]", "output.item[1]"));
        var calls = new ArrayList<String>();
        RecipePages.register(OWNER, routes -> routes.pool(POOL, marker(calls, "pool")));
        var builder = new UiBindings.Builder();
        builder.add(UiBindings.Scope.POOL, POOL.toString()).replacePage();
        UiTemplates.replaceScriptBindings(builder.build());
        nextSession();
        var displays = reload(recipe(A), recipe(B));
        // A matches the unchanged native frame. B must not inherit A's otherwise compatible template.
        assertThat(TemplatePages.frame(POOL)).isNull();
        assertThat(build(displays.getFirst()).slots.getFirst().x).isEqualTo(16);
        assertNative(displays.getLast());
        assertThat(calls).isEmpty();
    }

    @Test void resourceReloadWaitsForTheNextJeiSessionEvenAtTheSameSizeAndRecipeId() {
        install(layout(164, 88, 16), layout(164, 88, 42));
        var display = reload(recipe(A)).getFirst();
        assertTemplate(display, 164, 88, 16);
        UiTemplates.reload(resources(layout(164, 88, 31), layout(164, 88, 42)));
        TemplatePages.refresh(Map.of(POOL, List.of(display)));
        assertTemplate(display, 164, 88, 16);
        nextSession();
        TemplatePages.refresh(Map.of(POOL, List.of(display)));
        assertTemplate(display, 164, 88, 31);
        UiTemplates.reload(ResourceManager.Empty.INSTANCE);
        nextSession();
        TemplatePages.refresh(Map.of(POOL, List.of(display)));
        assertNative(display);
    }

    @Test void javaRegisteredTemplateIsStillGuardedAgainstAnExtraOutput() {
        install(layout(168, 110, 16), layout(168, 110, 42));
        var page = new TemplateRecipePage(UiTemplates.select(POOL, POOL, A).view());
        RecipePages.register(OWNER, routes -> routes.recipe(A, page));
        var valid = reload(recipe(A)).getFirst();
        assertThat(build(valid).slots.getFirst().x).isEqualTo(16);
        var invalid = reload(recipe(A, ItemRequirement.output(new ItemOutput(Items.DIAMOND, 5)))).getFirst();
        assertNative(invalid);
        assertThat(build(valid).slots.getFirst().x).isEqualTo(16);
    }

    private static RecipePage marker(List<String> calls, String name) {
        return (builder, display, focuses, width, height) -> calls.add(name);
    }

    private Layout build(MachineRecipeDisplay display) {
        assertThat(category.getRegistryName(display)).isEqualTo(display.recipe().id());
        var builder = new Layout(display);
        category.setRecipe(builder, display, null);
        return builder;
    }

    private void assertNative(MachineRecipeDisplay display) {
        assertThat(TemplatePages.frame(POOL)).isNull();
        assertThat(category.getWidth()).isEqualTo(168);
        assertThat(category.getHeight()).isEqualTo(110);
        assertThat(category.pageBackground()).isSameAs(FixedRecipeLayout.MEDIUM.background());
        var builder = build(display);
        assertThat(builder.transfer).containsExactly(149, 89);
        assertThat(builder.slots.getFirst().x).isEqualTo(26);
        assertThat(builder.slots.getFirst().y).isEqualTo(9);
        builder.assertOccupied(168, 110, List.of(new Area(8, 8, 13, 54), new Area(82, 27, 22, 16)));
        assertIndex(display, builder);
    }

    private void assertTemplate(MachineRecipeDisplay display, int width, int height, int inputX) {
        assertThat(TemplatePages.frame(POOL)).isNotNull();
        assertThat(category.getWidth()).isEqualTo(width);
        assertThat(category.getHeight()).isEqualTo(height);
        assertThat(category.pageBackground()).isSameAs(JeiRecipeBackground.INSTANCE);
        var builder = build(display);
        assertThat(builder.transfer).containsExactly(width - 18, height - 17);
        assertThat(builder.slots.getFirst().x).isEqualTo(inputX);
        assertThat(builder.slots.get(1).x).isEqualTo(130);
        var extras = new ArrayList<Area>();
        category.createRecipeExtras(extras(extras), display, null);
        assertThat(extras).containsExactly(new Area(71, 24, 22, 16), new Area(8, 49, 125, 10), new Area(8, 63, 125, 10));
        builder.assertOccupied(width, height, extras);
        assertIndex(display, builder);
    }

    private static void assertIndex(MachineRecipeDisplay display, Layout builder) {
        var inputs = display.itemInputs();
        var outputs = display.itemOutputs();
        assertThat(builder.slots).filteredOn(slot -> slot.getRole() == RecipeIngredientRole.RENDER_ONLY)
                .hasSize(inputs.size() + outputs.size()).allMatch(slot -> slot.frame && slot.hover != null);
        assertThat(builder.slots).filteredOn(slot -> slot.getRole() == RecipeIngredientRole.INPUT)
                .extracting(slot -> slot.items.getFirst().getCount())
                .containsExactlyElementsOf(inputs.stream().map(MachineRecipeDisplay.ItemInputDisplay::count).toList());
        var indexed = builder.slots.stream().filter(slot -> slot.getRole() == RecipeIngredientRole.OUTPUT).toList();
        assertThat(indexed).hasSize(outputs.size());
        for (int i = 0; i < outputs.size(); i++) {
            var expected = outputs.get(i).stack();
            var actual = indexed.get(i).items.getFirst();
            assertThat(actual.getItem()).isEqualTo(expected.getItem());
            assertThat(actual.getCount()).isEqualTo(expected.getCount());
        }
    }

    private static IRecipeExtrasBuilder extras(List<Area> occupied) {
        var loader = TemplateRoutingTest.class.getClassLoader();
        return (IRecipeExtrasBuilder) Proxy.newProxyInstance(loader, new Class<?>[]{IRecipeExtrasBuilder.class},
                (object, method, args) -> {
                    IDrawable drawable = args[0] instanceof IDrawable d ? d : null;
                    if (drawable == null) {
                        assertThat(method.getName()).isEqualTo("addAnimatedRecipeArrowWidget");
                        assertThat(args[0]).isEqualTo(200);
                    }
                    return Proxy.newProxyInstance(loader, new Class<?>[]{IDrawableWidget.class},
                            (widget, call, values) -> {
                                if (call.getName().equals("setPosition"))
                                    occupied.add(new Area((int) values[0], (int) values[1],
                                            drawable == null ? 22 : drawable.getWidth(),
                                            drawable == null ? 16 : drawable.getHeight()));
                                return widget;
                            });
                });
    }

    private static MachineRecipe recipe(ResourceLocation id, MachineRequirement... extra) {
        var requirements = new ArrayList<MachineRequirement>();
        requirements.add(ItemRequirement.input(new ItemInput(Items.COAL, 4)));
        requirements.add(new EnergyRequirement(100));
        requirements.add(ItemRequirement.output(new ItemOutput(Items.GOLD_INGOT, 3)));
        requirements.addAll(List.of(extra));
        return MachineRecipe.fromCanonical(id, POOL, 200, requirements, List.of(), List.of(),
                0, 1, false, false, false, Set.of());
    }

    private List<MachineRecipeDisplay> reload(MachineRecipe... recipes) {
        var items = new LinkedHashMap<ResourceLocation, MachineRecipe>();
        for (var recipe : recipes) items.put(recipe.id(), recipe);
        var snapshot = new RuntimeContentSnapshot(Map.of(), items, Map.of(), Map.of(), Map.of(POOL, List.of(POOL)), ++revision);
        var displays = MachineRecipeDisplays.byPool(snapshot).getOrDefault(POOL, List.of());
        assertThat(displays).hasSize(items.size());
        for (var display : displays) assertThat(display.recipe()).isSameAs(items.get(display.recipeId()));
        return displays;
    }

    private static void install(String first, String second) {
        UiTemplates.reload(resources(first, second));
        nextSession();
    }

    private static void nextSession() {
        UiTemplates.endJei();
        UiTemplates.beginJei();
        TemplatePages.reset();
    }

    private static String layout(int width, int height, int x) {
        return """
                {"schema":1,"target":"jei","renderer":"generic","size":[%d,%d],"widgets":[
                    {"id":"feed","type":"ingredient","bind":"input.item[0]","x":%d,"y":24,"width":16,"height":16},
                    {"id":"flow","type":"flow","x":70,"y":24,"width":24,"height":16},
                    {"id":"result","type":"ingredient","bind":"output.item[0]","x":130,"y":24,"width":16,"height":16},
                    {"id":"duration","type":"label","bind":"duration","x":8,"y":49,"width":125,"height":10},
                    {"id":"energy","type":"label","bind":"input.energy[0]","x":8,"y":63,"width":125,"height":10},
                    {"id":"transfer","type":"transfer","x":%d,"y":%d,"width":13,"height":13}
                ]}
                """.formatted(width, height, x, width - 18, height - 17);
    }

    private static ResourceManager resources(String primary, String exact) {
        var files = Map.of(
                ResourceLocation.parse("fixture:mmcr_ui/layouts/jei/primary.json"), resource(primary),
                ResourceLocation.parse("fixture:mmcr_ui/layouts/jei/exact.json"), resource(exact),
                ResourceLocation.parse("fixture:mmcr_ui/bindings/routes.json"), resource("""
                        {"schema":1,"pool":{"fixture:route":{"jei_layout":"fixture:primary"}},
                         "recipe":{"fixture:b":{"jei_layout":"fixture:exact"}}}
                        """));
        return (ResourceManager) Proxy.newProxyInstance(TemplateRoutingTest.class.getClassLoader(),
                new Class<?>[]{ResourceManager.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "listResources" -> files;
                    case "getResource" -> Optional.ofNullable(files.get(args[0]));
                    default -> throw new AssertionError(method);
                });
    }

    private static Resource resource(String json) {
        var pack = (PackResources) Proxy.newProxyInstance(TemplateRoutingTest.class.getClassLoader(),
                new Class<?>[]{PackResources.class}, (proxy, method, args) -> "fixture");
        return new Resource(pack, () -> new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
    }
}
