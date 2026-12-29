package dev.eotp.edition.integration.refiner.client;

import cn.howxu.mmcr.compat.jei.MachineRecipeDisplay;
import cn.howxu.mmcr.compat.jei.recipe.RecipeText;
import com.aetherteam.aether.data.resources.registries.AetherDataMaps;
import dev.eotp.core.integration.refiner.AetherCokeOven;
import dev.eotp.core.integration.refiner.HymnRefiner;
import dev.eotp.edition.client.JeiTemplate;
import dev.eotp.edition.client.JeiTemplate.Rect;
import dev.mmcrextra.api.client.jei.RecipePage;
import dev.mmcrextra.api.client.jei.RecipePages;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.IFocusGroup;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

public final class HymnRecipePage implements RecipePage {
    private static final ResourceLocation FUEL = HymnRefiner.recipe("altar_fuel");
    private static final ResourceLocation FIRE = ResourceLocation.parse("aether:menu/lit_progress_transparent");
    private static final ResourceLocation FIRE_PNG = FIRE.withPath("textures/gui/sprites/" + FIRE.getPath() + ".png");
    private static final String SLOT = "eotp_altar_fuel";
    private static final int WIDTH = 168, BASE_HEIGHT = 71;

    record Layout(Rect fuel, Rect flame, Rect time, Rect transfer, int color, ResourceLocation fire,
                  boolean originalTextPosition) {
        int buttonY(int height) { return transfer.y() + height - BASE_HEIGHT; }
    }

    // Anchor to the shortest native page. The transfer button stays at the lower edge on taller presets.
    static final JeiTemplate<Layout> TEMPLATE = new JeiTemplate<>("hymn", WIDTH, BASE_HEIGHT, f -> new Layout(
            f.part("fuel", "slot", 76, 7, 16, 16, 1),
            f.part("flame", "progress", 77, 26, 14, 14),
            f.part("duration", "label", 8, 44, 150, 10),
            f.part("transfer", "transfer", 154, 57, 13, 13),
            f.theme().color("text", 0x404040), f.theme().texture("fire", FIRE_PNG), f.theme().empty()));

    public static void register(RecipePages.Registration routes) {
        var view = new HymnRecipePage();
        routes.recipe(FUEL, view);
        routes.recipe(AetherCokeOven.FUEL, view);
        RefinerJeiProjections.register(routes, FUEL, AetherCokeOven.FUEL);
    }

    @Override public boolean matches(ResourceLocation category, MachineRecipeDisplay d, int width, int height) {
        // A single fuel slot is a list of alternatives. Never fold additional inputs or hide a product.
        return width == WIDTH && height >= BASE_HEIGHT && d != null && category.equals(d.recipePoolId())
                && (FUEL.equals(d.recipeId()) || AetherCokeOven.FUEL.equals(d.recipeId()))
                && d.itemInputs().size() == 1 && d.itemInputs().getFirst().count() == 1
                && !d.itemInputs().getFirst().baseStacks().isEmpty()
                && d.itemOutputs().isEmpty() && d.outputs().isEmpty() && d.fluidInputs().isEmpty()
                && d.chemicalInputs().isEmpty() && d.fluidOutputs().isEmpty() && d.energyInputs().isEmpty()
                && d.energyOutputs().isEmpty() && d.smartInterfaceInputs().isEmpty() && d.smartInterfaceOutputs().isEmpty();
    }

    @Override public void setRecipe(IRecipeLayoutBuilder builder, MachineRecipeDisplay recipe, IFocusGroup focuses,
                                    int width, int height) {
        var page = TEMPLATE.forRecipe(recipe);
        var slot = builder.addInputSlot(page.fuel().x(), page.fuel().y()).setSlotName(SLOT).setStandardSlotBackground();
        recipe.itemInputs().getFirst().baseStacks().forEach(slot::addItemStack);
        builder.moveRecipeTransferButton(page.transfer().x(), page.buttonY(height));
    }

    @Override public void draw(MachineRecipeDisplay recipe, IRecipeSlotsView slots, GuiGraphics gui,
                               double mx, double my, int width, int height) {
        var page = TEMPLATE.forRecipe(recipe);
        var flame = page.flame();
        int cut = (int) (Util.getMillis() % 1000 * 8 / 1000);
        if (FIRE_PNG.equals(page.fire())) {
            gui.blitSprite(FIRE, flame.w(), flame.h(), 0, cut, flame.x(), flame.y() + cut, flame.w(), flame.h() - cut);
        } else {
            gui.blit(page.fire(), flame.x(), flame.y() + cut, 0F, (float) cut, flame.w(), flame.h() - cut, flame.w(), flame.h());
        }
        // Look up the current JEI alternative each frame. The data map may have changed after a reload.
        slots.findSlotByName(SLOT).flatMap(IRecipeSlotView::getDisplayedItemStack).ifPresent(stack -> {
            var fuel = stack.getItemHolder().getData(AetherDataMaps.ALTAR_FUEL);
            if (fuel == null) return;
            var text = RecipeText.duration(fuel.burnTime());
            var font = Minecraft.getInstance().font;
            var area = page.time();
            float scale = Math.min(RecipeText.SCALE, area.w() / (float) Math.max(1, font.width(text)));
            var pose = gui.pose();
            pose.pushPose();
            try {
                // Edition 1 positions the text in scaled font coordinates. Rounding the anchor
                // to whole GUI units first moves the rendered text by a pixel at scale 3.
                if (page.originalTextPosition()) {
                    pose.scale(RecipeText.SCALE, RecipeText.SCALE, 1F);
                    gui.drawString(font, text, 9, 52, 0xff000000 | page.color(), false);
                } else {
                    pose.translate(area.x(), area.y(), 0);
                    pose.scale(scale, scale, 1F);
                    gui.drawString(font, text, 0, 0, 0xff000000 | page.color(), false);
                }
            } finally {
                pose.popPose();
            }
        });
    }

    private HymnRecipePage() {}
}
