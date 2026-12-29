package dev.eotp.edition.integration.mining.client;

import cn.howxu.mmcr.client.ui.UiTemplates;
import cn.howxu.mmcr.client.ui.UiView;
import cn.howxu.mmcr.compat.jei.JeiRecipeBackground;
import cn.howxu.mmcr.compat.jei.MachineRecipeDisplay;
import cn.howxu.mmcr.compat.jei.MachineRecipeLayout;
import cn.howxu.mmcr.compat.jei.TemplatePages;
import dev.eotp.core.integration.excavator.VeinExcavator;
import java.util.List;
import mezz.jei.api.gui.drawable.IScalableDrawable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** One JEI tab has one height. Re-measure only its expanded mineral views on a new MMCR snapshot. */
public final class ExcavatorPageSize {
    private static final int BUTTON_SIZE = 13;
    private static final Spacing DEFAULT = new Spacing(8, 152, 5);
    private static final Frame NATIVE = new Frame(0, DEFAULT);
    private static final int EDGE = 6;
    private static final int[] TEXTURE_HEIGHT = {300, 280, 220, 150};
    private static final ResourceLocation[] TEXTURES = java.util.stream.IntStream.rangeClosed(1, 4)
            .mapToObj(n -> ResourceLocation.fromNamespaceAndPath("mmcr", "textures/gui/jei/recipe/" + n + "x.png"))
            .toArray(ResourceLocation[]::new);
    private static volatile Frame measured = NATIVE;
    record Spacing(int bottom, int buttonX, int buttonBottom) {}
    private record Frame(int height, Spacing spacing) {}
    private ExcavatorPageSize() {}

    static void refresh(List<MachineRecipeDisplay> pages) {
        if (pages == null || pages.isEmpty()) {
            measured = NATIVE;
            return;
        }
        refresh(pages, UiTemplates.jei(VeinExcavator.MACHINE, null, "wheel"));
    }

    /** Template height is a reference for the two bottom anchors, never a replacement for pagination. */
    static Spacing spacing(UiView view) {
        if (view.empty()) return DEFAULT;
        var margin = view.widget("bottom_padding");
        var button = view.widget("transfer");
        if (view.width() == 168 && view.widgets().size() == 2 && margin != null && button != null
                && margin.type().equals("region") && button.type().equals("transfer")
                && margin.x() == 0 && margin.width() == 148 && margin.y() + margin.height() == view.height()
                && margin.height() >= EDGE && margin.height() <= 32
                && button.x() >= 150 && button.x() <= 153
                && button.width() == BUTTON_SIZE && button.height() == BUTTON_SIZE) {
            int inset = view.height() - button.y() - BUTTON_SIZE;
            // Keep JEI's stacked buttons in the right gutter, anchored below the last slot row.
            if (inset >= 3 && inset <= margin.height() - 3)
                return new Spacing(margin.height(), button.x(), inset);
        }
        UiTemplates.warn(view, "invalid wheel bottom padding or transfer anchor; using native spacing");
        return DEFAULT;
    }

    static void refresh(List<MachineRecipeDisplay> pages, UiView view) {
        var spacing = spacing(view);
        int tallest = 0;
        for (var page : pages) {
            if (!VeinExcavator.MACHINE.equals(page.recipePoolId()) || !MiningJei.ore(page.recipeId())
                    || !TemplatePages.keepsPage(VeinExcavator.MACHINE, page)
                    || !page.requiredHostIds().isEmpty() || !page.recipe().environmentRequirements().isEmpty()) {
                measured = NATIVE;
                return;
            }
            // Ask MMCR for the final slot grid (including the virtual sample) and whole-row metadata plan.
            var layout = MachineRecipeLayout.forDisplay(page, 4);
            if (!layout.metadataPages().isEmpty() || layout.informationTextY(page) > layout.hostRequirementTextY()) {
                measured = NATIVE;
                return;
            }
            tallest = Math.max(tallest, layout.hostRequirementTextY() + spacing.bottom());
        }
        measured = tallest == 0 ? NATIVE : new Frame(tallest, spacing);
    }

    public static int height(ResourceLocation pool, int fallback) {
        int h = measured.height();
        return h > 0 && VeinExcavator.MACHINE.equals(pool) ? h : fallback;
    }

    public static MachineRecipeLayout fit(MachineRecipeDisplay page, MachineRecipeLayout original) {
        var frame = measured;
        int h = frame.height();
        var style = frame.spacing();
        if (h == 0 || !VeinExcavator.MACHINE.equals(page.recipePoolId()) || !MiningJei.ore(page.recipeId())
                || !original.metadataPages().isEmpty() || h < original.hostRequirementTextY() + style.bottom()) return original;
        // MMCR applies the final -3 px when binding the JEI transfer button.
        int buttonY = h - style.buttonBottom() - BUTTON_SIZE + 3;
        if (h == original.height() && style.buttonX() == original.transferButtonX()
                && buttonY == original.transferButtonY()) return original;
        return new MachineRecipeLayout(original.width(), h, original.inputs(), original.outputs(),
                original.arrow(), original.sourceTextLines(), original.manaRows(), original.metadataPages(),
                original.metadataViewportY(), h - original.metadataViewportY() - 2, original.durationTextX(),
                original.hostRequirementTextY(), original.durationTextY(), style.buttonX(), buttonY, original.detailRows());
    }

    /** The native detail tooltip extends through x=159. Keep it out of the actual button. */
    public static boolean overTransfer(MachineRecipeDisplay page, MachineRecipeLayout layout, double x, double y) {
        if (height(page.recipePoolId(), 0) != layout.height() || !MiningJei.ore(page.recipeId())) return false;
        int left = layout.transferButtonX();
        int top = layout.transferButtonY() - 3;
        return x >= left && x < left + BUTTON_SIZE && y >= top && y < top + BUTTON_SIZE;
    }

    public static IScalableDrawable background(ResourceLocation pool, IScalableDrawable original) {
        if (original != JeiRecipeBackground.INSTANCE || height(pool, 0) == 0) return original;
        return ExcavatorPageSize::draw;
    }

    private static void draw(GuiGraphics gui, int x, int y, int width, int height) {
        int i = Math.clamp(Math.round(Minecraft.getInstance().getWindow().getGuiScale()), 1, 4) - 1;
        int source = TEXTURE_HEIGHT[i];
        if (height >= source || height < 2 * EDGE) {
            JeiRecipeBackground.INSTANCE.draw(gui, x, y, width, height);
            return;
        }
        // Every full-width row between the six-pixel borders of the original MMCR art
        // is identical. Trim that area only, retaining both borders without resampling.
        gui.blit(TEXTURES[i], x, y, 0F, 0F, width, height - EDGE, width, source);
        gui.blit(TEXTURES[i], x, y + height - EDGE, 0F, source - EDGE, width, EDGE, width, source);
    }
}
