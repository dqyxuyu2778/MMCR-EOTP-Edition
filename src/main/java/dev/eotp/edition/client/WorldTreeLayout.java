package dev.eotp.edition.client;

import cn.howxu.mmcr.client.ui.UiTemplates;
import cn.howxu.mmcr.client.ui.UiView;
import cn.howxu.mmcr.compat.jei.MachineRecipeDisplay;
import cn.howxu.mmcr.compat.jei.MachineRecipeLayout;
import cn.howxu.mmcr.compat.jei.TemplatePages;
import dev.mmcrextra.api.client.jei.RecipePageLayout;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

/** Preserve MMCR's seven fruit rows, vertical arrow, product and the two metadata lines. */
public final class WorldTreeLayout implements RecipePageLayout {
    private static final ResourceLocation POOL = ResourceLocation.parse("kubejs:world_tree");
    private static final int MINIMUM = 206;
    // JEI 19.64.0.455: RecipesGui starts at y=45. Its two navigation rows take 32 px,
    // then a 2 px gap and 4 px on each side of the recipe. A single oversized page
    // gets no additional vertical centering in RecipeGuiGrid.getRecipeArea().
    private static final int HEADER_AND_BORDER = 45 + 32 + 2 + 2 * 4;
    private static final int BOTTOM_GAP = 7;
    private static final int TRANSFER_SIZE = 13;

    private boolean compactable;
    private UiView.Widget transfer;

    public WorldTreeLayout() {}

    void refresh(List<MachineRecipeDisplay> pages) {
        compactable = false;
        transfer = null;
        if (pages.isEmpty()) return;
        for (var page : pages) {
            if (!POOL.equals(page.recipePoolId()) || !TemplatePages.keepsPage(POOL, page)
                    || page.itemInputs().size() != 53
                    || page.itemOutputs().size() != 1 || page.energyInputs().size() != 1
                    || !page.energyOutputs().isEmpty() || !page.requiredHostIds().isEmpty()
                    || !page.recipe().environmentRequirements().isEmpty()) return;
            // Use the final adapter output, not just the vanilla item counts. While measuring,
            // layout() is a no-op, so a mixed or expanded page cannot inherit a stale compact frame.
            var plan = MachineRecipeLayout.forDisplay(page, 3);
            if (plan.inputs().slots().size() != 53 || plan.outputs().slots().size() != 1
                    || !plan.metadataPages().isEmpty() || plan.informationTextY(page) > MINIMUM - 4) return;
        }
        var view = UiTemplates.jei(POOL, null, "world_tree");
        if (!view.empty()) {
            transfer = safeTransfer(view);
            if (transfer == null) UiTemplates.warn(view, "world_tree transfer outside the output gutter; using defaults");
        }
        compactable = true;
    }

    static UiView.Widget safeTransfer(UiView view) {
        var button = view.widget("transfer");
        // Leave the whole right of the output row clear for JEI's transfer and bookmark controls.
        return view.width() == 168 && view.height() == MINIMUM && view.widgets().size() == 1
                && button != null && button.type().equals("transfer")
                && button.width() == TRANSFER_SIZE && button.height() == TRANSFER_SIZE
                && button.x() >= 132 && button.x() <= 152 && button.y() >= 151 && button.y() <= 166
                ? button : null;
    }

    static int fit(int original, int scaledHeight) {
        int nativeHeight = Math.max(MINIMUM, original);
        int available = scaledHeight - HEADER_AND_BORDER;
        if (scaledHeight <= 0 || nativeHeight <= available) return nativeHeight;
        return Math.max(MINIMUM, available - BOTTOM_GAP);
    }

    int forViewport(int original, int scaledHeight) {
        return fit(original, compactable ? scaledHeight : 0);
    }

    @Override public int height(int original) {
        if (!compactable) return Math.max(MINIMUM, original);
        var mc = Minecraft.getInstance();
        return forViewport(original, mc == null || mc.getWindow() == null ? 0 : mc.getWindow().getGuiScaledHeight());
    }

    @Override public MachineRecipeLayout layout(MachineRecipeDisplay display, int scale, MachineRecipeLayout original) {
        if (!compactable || !POOL.equals(display.recipePoolId())) return original;
        int height = height(original.height());
        return resize(original, height, transfer);
    }

    static MachineRecipeLayout resize(MachineRecipeLayout original, int height, UiView.Widget transfer) {
        if (height == original.height() || !original.metadataPages().isEmpty()) return original;
        // Keep controls beside the centered product, off the right edge of translated energy text.
        boolean tight = height < original.height();
        int x = tight ? (transfer == null ? 152 : transfer.x()) : original.transferButtonX();
        int y = tight ? (transfer == null ? 163 : transfer.y()) : original.transferButtonY() - 3;
        return new MachineRecipeLayout(original.width(), height, original.inputs(), original.outputs(),
                original.arrow(), original.sourceTextLines(), original.manaRows(), original.metadataPages(),
                original.metadataViewportY(), height - original.metadataViewportY() - 2, original.durationTextX(),
                original.hostRequirementTextY(), original.durationTextY(), x, y + 3, original.detailRows());
    }
}
