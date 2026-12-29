package dev.eotp.edition.client;

import cn.howxu.mmcr.compat.jei.MachineRecipeDisplay;
import cn.howxu.mmcr.compat.jei.TemplatePages;
import cn.howxu.mmcr.client.ui.UiTemplates;
import cn.howxu.mmcr.compat.jei.MachineRecipeLayout;
import cn.howxu.mmcr.compat.jei.recipe.layout.FixedRecipeLayout;
import dev.eotp.core.integration.excavator.VeinExcavator;
import dev.eotp.core.integration.meteor.MeteorRecipePage;
import dev.eotp.core.integration.meteor.MeteorPairPage;
import dev.eotp.edition.integration.stone.client.StoneRecipePage;
import dev.eotp.edition.integration.stone.client.StoneLayout;
import java.util.List;
import java.util.Map;
import dev.eotp.edition.integration.mining.client.ExcavatorPageSize;
import dev.eotp.edition.integration.refiner.client.HymnRecipePage;
import dev.eotp.edition.integration.spiritus.SpiritusExtractor;
import dev.eotp.edition.integration.spiritus.client.SpiritusRecipePage;
import dev.mmcrextra.api.client.jei.RecipePage;
import dev.mmcrextra.api.client.jei.RecipePageLayout;
import dev.mmcrextra.api.client.jei.RecipePages;
import dev.mmcrextra.api.client.ldlib2.LdPanel;
import dev.mmcrextra.api.client.ldlib2.LdRecipePage;
import java.util.function.Predicate;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IScalableDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.IFocusGroup;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;

/** Loaded during JEI ingredient registration. Leave optional renderers behind their own gates. */
public final class MmcrRecipePages {
    private static final ResourceLocation OWNER = ResourceLocation.parse("eotp_core:mmcr_pages");

    private MmcrRecipePages() {}

    static void install() {
        install(ModList.get()::isLoaded);
    }

    static void install(Predicate<String> loaded) {
        UiTemplates.beginJei();
        TemplatePages.reset();
        RecipePages.register(OWNER, routes -> {
            var tree = ResourceLocation.parse("kubejs:world_tree");
            // The original Edition set a minimum only. A fitted frame is an explicit template choice.
            routes.layout(tree, UiTemplates.jei(tree, null, "world_tree").empty() ? new RecipePageLayout() {
                @Override public int height(int original) { return Math.max(206, original); }
            } : new WorldTreeLayout());
            if (loaded.test("immersiveengineering")) routes.layout(VeinExcavator.MACHINE, new WheelLayout());
            if (!loaded.test("kubejs")) return;
            if (loaded.test("aether") && loaded.test("ars_nouveau")) HymnRecipePage.register(routes);
            if (!loaded.test("ldlib2")) return;
            if (loaded.test("revelationary")) {
                var pool = ResourceLocation.parse("kubejs:aether_meteor");
                if (loaded.test("ponder")) paired(routes, pool, new MeteorPairPage(), MeteorPairPage.HEIGHT);
                else routes.pool(pool, new MeteorPage());
            }
            if (loaded.test("neovitae")) paired(routes, SpiritusExtractor.MACHINE, new SpiritusPage(), 102);
            var stone = new StoneRecipePage();
            paired(routes, ResourceLocation.parse(StoneLayout.PLAIN), stone, 96);
            paired(routes, ResourceLocation.parse(StoneLayout.OTHER), stone, 96);
        });
    }

    static void uninstall() {
        RecipePages.unregister(OWNER);
        TemplatePages.reset();
        UiTemplates.endJei();
    }

    private static void paired(RecipePages.Registration routes, ResourceLocation pool, RecipePage page, int height) {
        routes.pool(pool, page);
        routes.layout(pool, new PairLayout(height));
    }

    /** JEI uses a category-wide height. Retain MMCR's height if even one recipe needs its native layout. */
    public static void refreshPairLayouts(Map<ResourceLocation, List<MachineRecipeDisplay>> groups) {
        RecipePages.layouts().forEach((pool, layout) -> {
            if (layout instanceof PairLayout pair) pair.refresh(pool, groups.getOrDefault(pool, List.of()));
            if (layout instanceof WorldTreeLayout tree) tree.refresh(groups.getOrDefault(pool, List.of()));
        });
        TemplatePages.refresh(groups);
    }

    private static final class PairLayout implements RecipePageLayout {
        private final int pixels;
        private volatile boolean supported;
        private PairLayout(int pixels) { this.pixels = pixels; }

        private void refresh(ResourceLocation pool, List<MachineRecipeDisplay> displays) {
            for (var display : displays) {
                var page = RecipePages.page(pool, display.recipeId());
                if (page == null || !TemplatePages.keepsPage(pool, display) || !page.matches(pool, display, 168, pixels)) {
                    supported = false;
                    return;
                }
            }
            supported = !displays.isEmpty();
        }

        @Override public int height(int original) {
            return original == 110 && supported ? pixels : original;
        }

        @Override public IScalableDrawable background(IScalableDrawable original) {
            // The native medium background is an unscaled 110 px sprite. Each new page owns its complete frame.
            return (g, x, y, w, h) -> {
                if (h != pixels || w != 168) original.draw(g, x, y, w, h);
            };
        }
    }

    private static final class WheelLayout implements RecipePageLayout {
        @Override public int height(int original) {
            int measured = ExcavatorPageSize.height(VeinExcavator.MACHINE, original);
            return measured != original && FixedRecipeLayout.forPool(VeinExcavator.MACHINE) == null ? measured : original;
        }

        @Override public IScalableDrawable background(IScalableDrawable original) {
            return ExcavatorPageSize.background(VeinExcavator.MACHINE, original);
        }

        @Override public boolean metadataTooltip(ITooltipBuilder tooltip, MachineRecipeDisplay display,
                                                 MachineRecipeLayout layout, double x, double y) {
            return ExcavatorPageSize.overTransfer(display, layout, x, y);
        }

        @Override public MachineRecipeLayout layout(MachineRecipeDisplay display, int scale, MachineRecipeLayout original) {
            return ExcavatorPageSize.fit(display, original);
        }
    }

    // Keep the single meteor page when Ponder is absent.
    private static final class MeteorPage implements LdRecipePage {
        @Override public boolean matches(ResourceLocation category, MachineRecipeDisplay display, int width, int height) {
            return width == 168 && height == 110 && MeteorRecipePage.matches(category, display);
        }

        @Override public void setRecipe(IRecipeLayoutBuilder builder, MachineRecipeDisplay display, IFocusGroup focuses,
                                        int width, int height) {
            MeteorRecipePage.slots(builder, display);
        }

        @Override public void draw(MachineRecipeDisplay display, IRecipeSlotsView slots, GuiGraphics graphics,
                                   double x, double y, int width, int height) {
            MeteorRecipePage.backing(display, graphics);
        }

        @Override public void build(LdPanel.Region root, MachineRecipeDisplay display, int width, int height) {
            MeteorRecipePage.Widgets.build(root, display);
        }

        @Override public void getTooltip(ITooltipBuilder tooltip, MachineRecipeDisplay display, IRecipeSlotsView slots,
                                         double x, double y, int width, int height) {
            MeteorRecipePage.tooltip(tooltip, display, x, y);
        }
    }

    // SpiritusRecipePage also subscribes to MMCR's native preset event. Keep its class loadable without Extra.
    private static final class SpiritusPage implements LdRecipePage {
        @Override public boolean matches(ResourceLocation category, MachineRecipeDisplay display, int width, int height) {
            return SpiritusRecipePage.matches(category, display, width, height);
        }

        @Override public void setRecipe(IRecipeLayoutBuilder builder, MachineRecipeDisplay display, IFocusGroup focuses,
                                        int width, int height) {
            SpiritusRecipePage.slots(builder, display, height);
        }

        @Override public void draw(MachineRecipeDisplay display, IRecipeSlotsView slots, GuiGraphics graphics,
                                   double x, double y, int width, int height) {
            SpiritusRecipePage.backing(display, graphics, height);
        }

        @Override public void build(LdPanel.Region root, MachineRecipeDisplay display, int width, int height) {
            SpiritusRecipePage.Widgets.build(root, display, height);
        }

        @Override public void getTooltip(ITooltipBuilder tooltip, MachineRecipeDisplay display, IRecipeSlotsView slots,
                                         double x, double y, int width, int height) {
            SpiritusRecipePage.tooltip(tooltip, display, x, y, height);
        }
    }
}
