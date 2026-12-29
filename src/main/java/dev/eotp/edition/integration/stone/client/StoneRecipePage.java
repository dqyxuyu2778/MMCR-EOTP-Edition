package dev.eotp.edition.integration.stone.client;

import cn.howxu.mmcr.compat.jei.MachineRecipeDisplay;
import dev.mmcrextra.api.client.ldlib2.LdPanel;
import dev.mmcrextra.api.client.ldlib2.LdRecipePage;
import java.util.HashMap;
import java.util.Map;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.IFocusGroup;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.Fluids;

import static dev.eotp.edition.integration.stone.client.StoneLayout.*;

/** Real JEI ingredients on the two stone generators' custom pages. No inventory or payment logic. */
public final class StoneRecipePage implements LdRecipePage {
    private record Shape(ResourceLocation pool, ResourceLocation product, ResourceLocation extra, boolean water) {}

    // Only immutable lane IDs are retained. Always resolve the ingredients from the current JEI display.
    private static final Map<ResourceLocation, Shape> SHAPES = shapes();

    private static Map<ResourceLocation, Shape> shapes() {
        var shapes = new HashMap<ResourceLocation, Shape>();
        for (String pool : new String[] {PLAIN, OTHER}) {
            ResourceLocation id = ResourceLocation.parse(pool);
            for (var lane : lanes(OTHER.equals(pool))) {
                shapes.put(ResourceLocation.parse(lane.recipe(pool)), new Shape(id, ResourceLocation.parse(lane.item()),
                        ResourceLocation.parse(lane.extra().id), lane.water()));
            }
        }
        return Map.copyOf(shapes);
    }

    @Override
    public boolean matches(ResourceLocation category, MachineRecipeDisplay display, int width, int height) {
        if (width != 168 || height != 96 || display == null || display.recipeId() == null) return false;
        Shape shape = SHAPES.get(display.recipeId());
        if (shape == null || !shape.pool().equals(category) || !category.equals(display.recipePoolId())
                || display.durationTicks() != TICKS || display.recipe() == null
                || !display.recipeId().equals(display.recipe().id()) || !category.equals(display.recipe().recipePoolId())
                || !display.requiredHostIds().isEmpty() || !display.recipe().modifiers().isEmpty()
                || display.fluidInputs().size() != (shape.water() ? 2 : 1)
                || display.recipe().requirements().size() != display.fluidInputs().size() + 1
                || display.outputs().size() != 1 || display.itemOutputs().size() != 1) return false;

        var output = display.itemOutputs().getFirst();
        if (output.chance() != 1f || output.stack().isEmpty() || output.stack().getCount() != 1
                || !shape.product().equals(BuiltInRegistries.ITEM.getKey(output.stack().getItem()))) return false;

        // A changed recipe must not lose extra conditions or an alternate fluid behind a fixed label.
        boolean hasWater = false, hasExtra = false;
        for (int i = 0; i < display.fluidInputs().size(); i++) {
            var input = display.fluidInputs().get(i);
            if (input.amount() != THRESHOLD || input.consumeChance() != 0f || input.ingredient() == null) return false;
            try {
                var variants = input.ingredient().getStacks();
                if (variants.length == 0) return false;
                boolean water = variants[0].getFluid() == Fluids.WATER;
                for (var variant : variants) {
                    if (variant.isEmpty() || (water ? variant.getFluid() != Fluids.WATER
                            : !shape.extra().equals(BuiltInRegistries.FLUID.getKey(variant.getFluid())))) return false;
                }
                if (water) hasWater = true;
                else hasExtra = true;
            } catch (UnsupportedOperationException unsupported) {
                // MMCR's own safeFluids also permits non-enumerable third-party ingredients.
                return false;
            }
        }
        return hasWater == shape.water() && hasExtra;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, MachineRecipeDisplay display, IFocusGroup focuses,
                          int width, int height) {
        var page = StoneJeiPaint.TEMPLATE.forRecipe(display);
        // Keep the original slot order for JEI transfers. Only their screen positions depend on the fluid.
        for (var input : display.fluidInputs()) {
            var variants = input.ingredient().getStacks();
            boolean water = variants[0].getFluid() == Fluids.WATER;
            var tank = page.fluid(display.fluidInputs().size() == 2, water);
            var slot = builder.addInputSlot(tank.x(), tank.y()).setFluidRenderer(input.amount(), false, tank.w(), tank.h());
            for (var variant : variants) {
                slot.addFluidStack(variant.getFluid(), input.amount(), variant.getComponentsPatch());
            }
        }
        builder.addOutputSlot(page.product().x(), page.product().y()).addItemStack(display.itemOutputs().getFirst().stack().copy());
        builder.moveRecipeTransferButton(page.transfer().x(), page.transfer().y());
    }

    @Override
    public void draw(MachineRecipeDisplay display, IRecipeSlotsView slots, GuiGraphics graphics,
                     double mouseX, double mouseY, int width, int height) {
        StoneJeiPaint.backing(display, graphics, width, height);
    }

    @Override public void build(LdPanel.Region root, MachineRecipeDisplay display, int width, int height) {
        StoneJeiPaint.build(root, display);
    }
}
