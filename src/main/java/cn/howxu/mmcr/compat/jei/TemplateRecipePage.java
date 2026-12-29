package cn.howxu.mmcr.compat.jei;

import cn.howxu.mmcr.api.recipe.MachineOutput;
import cn.howxu.mmcr.api.recipe.requirement.EnergyRequirement;
import cn.howxu.mmcr.api.recipe.requirement.FluidRequirement;
import cn.howxu.mmcr.api.recipe.requirement.ItemRequirement;
import cn.howxu.mmcr.client.ui.UiTemplates;
import cn.howxu.mmcr.client.ui.UiView;
import cn.howxu.mmcr.client.ui.UiView.Widget;
import cn.howxu.mmcr.compat.jei.recipe.RecipeText;
import cn.howxu.mmcr.internal.client.RecipeInformationRegistry;
import dev.mmcrextra.api.client.jei.RecipePage;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.neoforge.NeoForgeTypes;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Closed set of ordinary MMCR bindings inside the existing JEI category. A template only
 * positions existing ingredients. Both the display projection and item-bus transfer stay native.
 */
public final class TemplateRecipePage implements RecipePage {
    private final UiView view;
    private final @Nullable TemplateRecipeLayout layout;

    public TemplateRecipePage(UiView view) {
        this.view = view;
        TemplateRecipeLayout compiled = null;
        try {
            compiled = TemplateRecipeLayout.compile(view);
        } catch (IllegalArgumentException invalid) {
            UiTemplates.warn(view, invalid.getMessage());
        }
        layout = compiled;
    }

    @Override
    public boolean matches(ResourceLocation category, MachineRecipeDisplay display, int width, int height) {
        if (layout == null || view.width() != width || view.height() != height || display == null
                || category == null || !category.equals(display.recipePoolId()) || display.recipe() == null
                || !category.equals(display.recipe().recipePoolId()) || !display.recipe().id().equals(display.recipeId()))
            return false;
        String failure;
        try {
            failure = mismatch(display);
        } catch (IllegalArgumentException | IllegalStateException | UnsupportedOperationException invalid) {
            // A provider may reject an unbound tag while JEI is rebuilding the catalog.
            failure = invalid.getClass().getSimpleName() + " " + invalid.getMessage();
        }
        if (failure == null) return true;
        UiTemplates.warn(view, category + " / " + display.recipeId() + " " + failure);
        return false;
    }

    /** Called before any JEI builder is mutated. The caller caches the decision by display identity. */
    private @Nullable String mismatch(MachineRecipeDisplay display) {
        var recipe = display.recipe();
        if (display.durationTicks() <= 0 || display.durationTicks() != recipe.tickTime()) return "invalid duration";
        if (!display.requiredHostIds().isEmpty() || !recipe.requiredHostIds().isEmpty()
                || !display.smartInterfaceInputs().isEmpty() || !display.smartInterfaceOutputs().isEmpty()
                || !display.smartInterfaceModifiers().isEmpty() || !display.chemicalInputs().isEmpty()
                || !RecipeInformationRegistry.componentsFor(display.recipePoolId(), display.recipeId()).isEmpty())
            return "requires native detail rows";
        for (var requirement : recipe.runtimeRequirements()) {
            if (!(requirement instanceof ItemRequirement || requirement instanceof FluidRequirement
                    || requirement instanceof EnergyRequirement)) return "unsupported requirement " + requirement.type().id();
        }
        // Some extension outputs have no requirement adapter, so checking entries alone loses data.
        for (var output : recipe.machineOutputs()) {
            if (!(output instanceof MachineOutput.ItemOutput || output instanceof MachineOutput.FluidOutput))
                return "unsupported output " + output.type();
        }
        if (!RecipeDetails.rows(display).isEmpty()) return "custom recipe metadata";
        int itemIn = display.itemInputs().size(), itemOut = display.itemOutputs().size();
        int fluidIn = display.fluidInputs().size(), fluidOut = display.fluidOutputs().size();
        int energyIn = display.energyInputs().size(), energyOut = display.energyOutputs().size();
        int count = itemIn + itemOut + fluidIn + fluidOut;
        var slots = layout.ingredients();
        if (count + energyIn + energyOut == 0 || count != slots.size()
                || !covers(slots, "input.item", itemIn) || !covers(slots, "output.item", itemOut)
                || !covers(slots, "input.fluid", fluidIn) || !covers(slots, "output.fluid", fluidOut))
            return "ingredient bindings do not cover all item/fluid slots exactly once";
        if (layout.labels().size() != 1 + energyIn + energyOut
                || !covers(layout.labels(), "input.energy", energyIn) || !covers(layout.labels(), "output.energy", energyOut))
            return "energy labels do not cover all FE rates exactly once";
        if (display.outputs().size() != itemOut + fluidOut) return "unrepresented output";
        var entries = display.entries();
        if (entries.size() != count) return "extra or missing JEI entries";
        for (var entry : entries) {
            if (entry.count() <= 0) return "empty ingredient";
            boolean input = entry.role() == RecipeIngredientRole.INPUT;
            if (!input && entry.role() != RecipeIngredientRole.OUTPUT) return "unexpected ingredient role";
            if (entry.typeId().equals(ItemRequirement.TYPE.id()) && entry.ingredientType() == VanillaTypes.ITEM_STACK) {
                if (input) {
                    itemIn--;
                    if (!(entry.ingredient() instanceof List<?> options) || options.isEmpty()) return "unresolved item input";
                } else {
                    itemOut--;
                    if (!(entry.ingredient() instanceof ItemStack stack) || stack.isEmpty()) return "unresolved item output";
                }
            } else if (entry.typeId().equals(FluidRequirement.TYPE.id()) && entry.ingredientType() == NeoForgeTypes.FLUID_STACK) {
                if (input) fluidIn--;
                else fluidOut--;
                if (!(entry.ingredient() instanceof FluidStack stack) || stack.isEmpty()) return "unresolved fluid";
            } else return "unsupported JEI entry " + entry.typeId();
        }
        if (itemIn != 0 || itemOut != 0 || fluidIn != 0 || fluidOut != 0) return "inconsistent JEI slot roles";
        for (var label : labels(display)) {
            if (label.scale() < 0.70F) return "label too small for translation " + label.box().id();
        }
        return null;
    }

    private static boolean covers(Map<String, Widget> bindings, String name, int count) {
        for (int i = 0; i < count; i++) if (!bindings.containsKey(name + "[" + i + "]")) return false;
        return true;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, MachineRecipeDisplay display, IFocusGroup focuses,
                          int width, int height) {
        var entries = display.entries();
        addSlots(builder, display, entries, RecipeIngredientRole.INPUT);
        addSlots(builder, display, entries, RecipeIngredientRole.OUTPUT);
        MachineRecipeCategory.indexRecipe(builder, display);
        builder.moveRecipeTransferButton(layout.transfer().x(), layout.transfer().y());
    }

    private void addSlots(IRecipeLayoutBuilder builder, MachineRecipeDisplay display, List<JeiDisplayEntry> entries,
                          RecipeIngredientRole role) {
        boolean input = role == RecipeIngredientRole.INPUT;
        // Keep JEI's original insertion order even if a pack lists its widgets in another order.
        for (var plan : MachineRecipeLayout.entries(entries, role)) {
            var key = (input ? "input." : "output.") + (plan.kind() == MachineRecipeLayout.Kind.ITEM ? "item" : "fluid");
            var box = layout.ingredients().get(key + "[" + plan.index() + "]");
            // Native MMCR indexes the exact stacks separately. The visible copies have count 1
            // with a quantity/chance overlay and must never become a second set of transfer inputs.
            var slot = builder.addSlot(RecipeIngredientRole.RENDER_ONLY, box.x(), box.y());
            if (box.style().isEmpty()) slot.setStandardSlotBackground();
            else slot.setBackground(new Frame(view.texture(box.style(), null)), -1, -1);
            MachineRecipeCategory.fillEntry(slot, display, plan, plan.displayEntry(), input);
        }
    }

    @Override
    public void createRecipeExtras(IRecipeExtrasBuilder builder, MachineRecipeDisplay display, IFocusGroup focuses,
                                   int width, int height) {
        for (var arrow : layout.arrows()) {
            builder.addAnimatedRecipeArrowWidget(display.durationTicks())
                    .setPosition(arrow.x() + (arrow.width() - 22) / 2, arrow.y() + (arrow.height() - 16) / 2);
        }
        for (var label : labels(display)) builder.addDrawableWidget(label).setPosition(label.box().x(), label.box().y());
    }

    private List<Label> labels(MachineRecipeDisplay display) {
        var result = new ArrayList<Label>(layout.labels().size() + layout.captions().size());
        for (var caption : layout.captions()) result.add(label(caption, Component.translatable(caption.text())));
        result.add(label(layout.labels().get("duration"), RecipeText.duration(display.durationTicks())));
        addEnergy(result, "input.energy", display.energyInputs(), display.durationTicks());
        addEnergy(result, "output.energy", display.energyOutputs(), display.durationTicks());
        return result;
    }

    private void addEnergy(List<Label> result, String key, List<EnergyIngredient> rates, int ticks) {
        for (int i = 0; i < rates.size(); i++)
            result.add(label(layout.labels().get(key + "[" + i + "]"), RecipeText.energy(rates.get(i), ticks)));
    }

    private Label label(Widget box, Component text) {
        float scale = RecipeText.SCALE;
        var mc = Minecraft.getInstance();
        if (mc != null && mc.font != null) {
            scale = Math.min(scale, (float) box.width() / Math.max(1, mc.font.width(text)));
            scale = Math.min(scale, (float) box.height() / mc.font.lineHeight);
        }
        return new Label(box, text, color(box, 0x404040), scale);
    }

    private int color(Widget widget, int fallback) {
        return 0xFF000000 | view.color(widget.style().isEmpty() ? widget.type() : widget.style(), fallback);
    }

    @Override
    public void draw(MachineRecipeDisplay display, IRecipeSlotsView slots, GuiGraphics graphics,
                     double mouseX, double mouseY, int width, int height) {
        var art = layout.decorations();
        for (int i = 0; i < art.size(); i++) {
            var paint = art.get(i);
            var box = paint.box();
            int x = box.x(), y = box.y(), w = box.width(), h = box.height();
            if (paint.texture() != null) {
                graphics.blit(paint.texture(), x, y, 0F, 0F, w, h, w, h);
            } else {
                if ("progress".equals(box.type())) {
                    long period = 50L * display.durationTicks();
                    w = (int) (Math.floorMod(Util.getMillis(), period) * (w + 1) / period);
                }
                if (w > 0) graphics.fill(x, y, x + w, y + h, paint.color());
            }
        }
    }

    private record Frame(ResourceLocation texture) implements IDrawable {
        @Override public int getWidth() { return 18; }
        @Override public int getHeight() { return 18; }
        @Override public void draw(GuiGraphics graphics, int x, int y) {
            graphics.blit(texture, x, y, 0F, 0F, 18, 18, 18, 18);
        }
    }

    private record Label(Widget box, Component text, int color, float scale) implements IDrawable {
        @Override public int getWidth() { return box.width(); }
        @Override public int getHeight() { return box.height(); }
        @Override public void draw(GuiGraphics graphics, int x, int y) {
            var font = Minecraft.getInstance().font;
            graphics.pose().pushPose();
            try {
                graphics.pose().translate(x, y + (box.height() - font.lineHeight * scale) / 2F, 0F);
                graphics.pose().scale(scale, scale, 1F);
                graphics.drawString(font, text, 0, 0, color, false);
            } finally {
                graphics.pose().popPose();
            }
        }
    }
}
