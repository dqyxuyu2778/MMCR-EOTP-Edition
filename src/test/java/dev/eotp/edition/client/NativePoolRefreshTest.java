package dev.eotp.edition.client;

import cn.howxu.mmcr.MMCR;
import cn.howxu.mmcr.api.recipe.FluidInput;
import cn.howxu.mmcr.api.recipe.ItemOutput;
import cn.howxu.mmcr.api.recipe.MachineRecipe;
import cn.howxu.mmcr.api.recipe.RecipeRegistry;
import cn.howxu.mmcr.api.recipe.requirement.FluidRequirement;
import cn.howxu.mmcr.api.recipe.requirement.ItemRequirement;
import cn.howxu.mmcr.api.recipe.requirement.MachineRequirement;
import cn.howxu.mmcr.compat.jei.MachineRecipeCategory;
import cn.howxu.mmcr.compat.jei.MachineRecipeDisplay;
import cn.howxu.mmcr.compat.jei.MachineRecipeDisplays;
import cn.howxu.mmcr.internal.sync.RuntimeContentSnapshot;
import cn.howxu.mmcr.test.TestBootstrap;
import dev.eotp.edition.integration.stone.client.StoneLayout;
import dev.mmcrextra.api.client.jei.RecipePage;
import dev.mmcrextra.api.client.jei.RecipePageLayout;
import dev.mmcrextra.api.client.jei.RecipePages;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.crafting.FluidIngredient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NativePoolRefreshTest {
    private static final ResourceLocation STONE = ResourceLocation.parse(StoneLayout.PLAIN);
    private static final ResourceLocation OWNER = ResourceLocation.parse("mmcr_test:display_refresh");

    @BeforeAll static void bootstrap() throws Exception {
        TestBootstrap.bootstrap();
        TestBootstrap.registerRuntimeBuiltins();
    }

    @AfterEach void clear() {
        RecipePages.unregister(OWNER);
        MmcrRecipePages.uninstall();
    }

    private static MachineRecipe stone(StoneLayout.Lane lane, int amount) {
        var requirements = new ArrayList<MachineRequirement>();
        if (lane.water()) requirements.add(FluidRequirement.input(new FluidInput(FluidIngredient.of(Fluids.WATER), 1000, 0f)));
        requirements.add(FluidRequirement.input(new FluidInput(FluidIngredient.of(Fluids.LAVA), amount, 0f)));
        var product = BuiltInRegistries.ITEM.get(ResourceLocation.parse(lane.item()));
        requirements.add(ItemRequirement.output(new ItemOutput(product, 1)));
        return MachineRecipe.fromCanonical(ResourceLocation.parse(lane.recipe(StoneLayout.PLAIN)), STONE, 20,
                requirements, List.of(), List.of(), lane.water() ? 0 : 1, 1, false, false, false, Set.of());
    }

    private static List<MachineRecipeDisplay> reload(long revision, List<MachineRecipe> recipes) {
        var snapshot = new RuntimeContentSnapshot(Map.of(),
                recipes.stream().collect(Collectors.toMap(MachineRecipe::id, r -> r)),
                Map.of(), Map.of(), Map.of(STONE, List.of(STONE)), revision);
        var pages = MachineRecipeDisplays.byPool(snapshot).get(STONE);
        assertEquals(recipes.size(), pages.size());
        for (var page : pages) {
            assertSame(snapshot.recipes().get(page.recipeId()), page.recipe());
            assertEquals(STONE, page.recipePoolId());
        }
        return pages;
    }

    private static MachineRecipeCategory category() {
        var helper = (IGuiHelper) Proxy.newProxyInstance(NativePoolRefreshTest.class.getClassLoader(),
                new Class<?>[]{IGuiHelper.class}, (proxy, method, args) -> null);
        return new MachineRecipeCategory(helper, STONE, MMCR.id("test_cube"), null);
    }

    @Test void callbacksUseTheSameFrameAndUninstallLeavesNoStaleHandler() {
        var calls = new ArrayList<String>();
        var display = MachineRecipeDisplay.from(stone(StoneLayout.lanes(false).getFirst(), 1000));
        var category = category();
        RecipePages.register(OWNER, routes -> {
            routes.layout(STONE, new RecipePageLayout() {
                @Override public int height(int original) { return 96; }
            });
            routes.recipe(display.recipeId(), new RecipePage() {
                @Override public boolean matches(ResourceLocation pool, MachineRecipeDisplay d, int width, int height) {
                    assertEquals(STONE, pool);
                    assertSame(display, d);
                    assertEquals(168, width);
                    assertEquals(96, height);
                    return true;
                }
                @Override public void setRecipe(IRecipeLayoutBuilder builder, MachineRecipeDisplay recipe,
                        IFocusGroup focuses, int width, int height) { calls.add("slots"); }
                @Override public void createRecipeExtras(IRecipeExtrasBuilder builder, MachineRecipeDisplay recipe,
                        IFocusGroup focuses, int width, int height) { calls.add("extras"); }
                @Override public void draw(MachineRecipeDisplay recipe, IRecipeSlotsView slots,
                        GuiGraphics graphics, double x, double y, int width, int height) { calls.add("draw"); }
                @Override public void getTooltip(ITooltipBuilder tooltip, MachineRecipeDisplay recipe,
                        IRecipeSlotsView slots, double x, double y, int width, int height) { calls.add("tooltip"); }
            });
        });
        category.setRecipe(null, display, null);
        category.createRecipeExtras(null, display, null);
        category.draw(display, null, null, 0, 0);
        category.getTooltip(null, display, null, 0, 0);
        assertEquals(List.of("slots", "extras", "draw", "tooltip"), calls);
        RecipePages.unregister(OWNER);
        assertEquals(110, category.getHeight());
        // A native MEDIUM page hands drawing and hit-testing to the recipe widget.
        category.draw(display, null, null, 0, 0);
        category.getTooltip(null, display, null, 0, 0);
        assertEquals(4, calls.size());
    }

    @Test void mixedPoolFallsBackAndRecoversAfterReplacingTheSnapshot() {
        MmcrRecipePages.install(Set.of("kubejs", "ldlib2")::contains);
        var recipes = StoneLayout.lanes(false).stream().map(lane -> stone(lane, 1000)).toList();
        var pages = reload(1, recipes);
        assertEquals(6, pages.size());
        var order = Comparator.comparingInt(MachineRecipe::priority).reversed().thenComparing(MachineRecipe::id);
        assertEquals(recipes.stream().sorted(order).toList(), pages.stream().map(MachineRecipeDisplay::recipe).toList());

        var category = category();
        assertEquals(168, category.getWidth());
        assertEquals(96, category.getHeight());
        var original = RecipePages.layout(STONE);
        for (int height : new int[]{71, 150, 220, 280, 300}) assertEquals(height, original.height(height));

        var mixed = new ArrayList<>(recipes);
        mixed.add(recipes.getFirst().withId(ResourceLocation.parse("other:stone_recipe")));
        reload(2, mixed);
        assertEquals(110, category.getHeight());
        reload(3, recipes);
        assertEquals(96, category.getHeight());

        var wrongAmount = new ArrayList<>(recipes);
        wrongAmount.set(0, stone(StoneLayout.lanes(false).getFirst(), 999));
        reload(4, wrongAmount);
        assertEquals(110, category.getHeight());
        reload(5, recipes);
        assertEquals(96, category.getHeight());
        MmcrRecipePages.uninstall();
        assertEquals(110, category.getHeight());
    }

    @Test void initialAndRuntimePoolsUseOneProjectionAndLeaveRegistryIntact() {
        var source = RecipeRegistry.recipes().getFirst();
        var count = new AtomicInteger();
        RecipePages.register(OWNER, routes -> routes.projection(source.id(), recipe -> {
            count.incrementAndGet();
            return recipe;
        }));
        var initial = MachineRecipeDisplays.byPool().get(source.recipePoolId());
        assertTrue(initial.stream().anyMatch(view -> view.recipe() == source));
        assertEquals(1, count.get());
        var snapshot = new RuntimeContentSnapshot(Map.of(), Map.of(source.id(), source), Map.of(), Map.of(),
                Map.of(source.recipePoolId(), List.of(source.recipePoolId())), 1);
        assertSame(source, MachineRecipeDisplays.byPool(snapshot).get(source.recipePoolId()).getFirst().recipe());
        assertEquals(2, count.get());
        assertSame(source, RecipeRegistry.getRecipe(source.id()));
    }

    @Test void missingWidgetsKeepNativePagesAndTheWorldTreeMinimum() {
        MmcrRecipePages.install(Set.of("kubejs", "neovitae", "revelationary", "ponder")::contains);
        for (String machine : List.of("stone_generator", "otherworld_stone_generator", "spiritus_extractor", "aether_meteor")) {
            var id = ResourceLocation.fromNamespaceAndPath("kubejs", machine);
            assertNull(RecipePages.page(id, id.withSuffix("/native")));
            assertNull(RecipePages.layout(id));
        }
        assertEquals(206, RecipePages.layout(ResourceLocation.parse("kubejs:world_tree")).height(150));
    }
}
