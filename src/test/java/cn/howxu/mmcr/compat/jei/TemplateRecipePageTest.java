package cn.howxu.mmcr.compat.jei;

import cn.howxu.mmcr.api.recipe.FluidInput;
import cn.howxu.mmcr.api.recipe.FluidOutput;
import cn.howxu.mmcr.api.recipe.ItemInput;
import cn.howxu.mmcr.api.recipe.ItemOutput;
import cn.howxu.mmcr.api.recipe.MachineRecipe;
import cn.howxu.mmcr.api.recipe.RecipeInformation;
import cn.howxu.mmcr.api.recipe.component.DataComponentPredicateSet;
import cn.howxu.mmcr.api.recipe.modifier.RecipeModifier.IOType;
import cn.howxu.mmcr.api.recipe.requirement.EnergyRequirement;
import cn.howxu.mmcr.api.recipe.requirement.FluidRequirement;
import cn.howxu.mmcr.api.recipe.requirement.ItemRequirement;
import cn.howxu.mmcr.api.recipe.requirement.MachineRequirement;
import cn.howxu.mmcr.api.recipe.requirement.StageRequirement;
import cn.howxu.mmcr.api.recipe.requirement.TimeRequirement;
import cn.howxu.mmcr.client.ui.UiView;
import cn.howxu.mmcr.internal.client.RecipeInformationRegistry;
import cn.howxu.mmcr.test.TestBootstrap;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.mmcrextra.api.client.jei.RecipePages;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotRichTooltipCallback;
import mezz.jei.api.gui.widgets.IDrawableWidget;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.library.gui.recipes.layout.builder.RecipeLayoutBuilder;
import mezz.jei.library.gui.recipes.layout.builder.RecipeSlotBuilder;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TemplateRecipePageTest {
    private static final ResourceLocation POOL = ResourceLocation.parse("fixture:separation");
    private static final ResourceLocation RECIPE = ResourceLocation.parse("fixture:split");
    private static final String MIXED = """
            {"schema":1,"renderer":"generic","target":"jei","size":[168,110],"widgets":[
              {"id":"panel","type":"panel","x":0,"y":0,"width":168,"height":110},
              {"id":"item_out","type":"ingredient","bind":"output.item[0]","x":143,"y":25,"width":16,"height":16},
              {"id":"second","type":"ingredient","bind":"input.item[1]","x":32,"y":25,"width":16,"height":16},
              {"id":"first","type":"ingredient","bind":"input.item[0]","x":8,"y":25,"width":16,"height":16},
              {"id":"liquid","type":"ingredient","bind":"input.fluid[0]","x":56,"y":25,"width":16,"height":16},
              {"id":"waste","type":"ingredient","bind":"output.fluid[0]","x":119,"y":25,"width":16,"height":16},
              {"id":"flow","type":"flow","x":82,"y":25,"width":24,"height":16},
              {"id":"bar","type":"progress","bind":"duration","x":8,"y":50,"width":152,"height":3},
              {"id":"duration","type":"label","bind":"duration","x":8,"y":64,"width":138,"height":10},
              {"id":"power","type":"label","bind":"input.energy[0]","x":8,"y":78,"width":138,"height":10},
              {"id":"move","type":"transfer","x":149,"y":95,"width":13,"height":13}
            ]}
            """;

    @BeforeAll static void bootstrap() throws Exception { TestBootstrap.bootstrap(); }

    @Test void nativeSlotsIndexExactCountsOnceAndPreserveAlternativeIngredientsAndChance() {
        var display = mixed();
        var page = page(MIXED);
        assertThat(accepts(page, display)).isTrue();
        var builder = new Layout(display);
        page.setRecipe(builder, display, null, 168, 110);
        assertThat(builder.transfer).containsExactly(149, 95);
        builder.assertOccupied(168, 110, List.of(new Area(83, 25, 22, 16), new Area(8, 50, 152, 3),
                new Area(8, 64, 138, 10), new Area(8, 78, 138, 10)));
        assertThat(builder.slots).hasSize(10);
        var shown = builder.slots.subList(0, 5);
        var indexed = builder.slots.subList(5, 10);
        assertThat(shown).extracting(s -> s.x).containsExactly(56, 8, 32, 119, 143);
        assertThat(shown).allSatisfy(slot -> {
            assertThat(slot.y).isEqualTo(25);
            assertThat(slot.getRole()).isEqualTo(RecipeIngredientRole.RENDER_ONLY);
            assertThat(slot.frame).isTrue();
            assertThat(slot.hover).isNotNull();
        });
        assertThat(shown.get(1).items).extracting(ItemStack::getCount).containsExactly(1, 1);
        assertThat(shown.get(4).items.getFirst().getCount()).isOne();
        assertThat(shown.get(4).items.getFirst().get(DataComponents.CUSTOM_NAME)).isEqualTo(Component.literal("batch"));
        assertThat(shown.get(1).tooltip()).contains(Component.translatable("jei.mmcr.machine_recipe.keep"));
        assertThat(shown.get(4).tooltip()).contains(Component.translatable("jei.mmcr.machine_recipe.output_chance", "25%"));
        assertThat(shown.get(3).tooltip()).contains(Component.translatable("jei.mmcr.machine_recipe.output_chance", "50%"));
        assertThat(indexed).extracting(Slot::getRole).containsExactly(RecipeIngredientRole.INPUT,
                RecipeIngredientRole.INPUT, RecipeIngredientRole.INPUT, RecipeIngredientRole.OUTPUT, RecipeIngredientRole.OUTPUT);
        assertThat(indexed).allMatch(slot -> slot.x == -1000 && slot.y == -1000);
        assertThat(indexed.getFirst().fluidAmount).isEqualTo(250L);
        assertThat(indexed.get(1).items).extracting(ItemStack::getCount).containsExactly(4, 4);
        assertThat(indexed.get(2).items.getFirst().getCount()).isEqualTo(7);
        assertThat(indexed.get(3).fluidAmount).isEqualTo(750L);
        assertThat(indexed.get(4).items.getFirst().getCount()).isEqualTo(3);
    }

    @Test void projectedDestinationHasOnlyOneVisibleIconAndNeverEntersTheOutputIndex() {
        var owner = ResourceLocation.parse("fixture:destination_test");
        var iconId = ResourceLocation.parse("minecraft:compass");
        var destination = new ItemStack(Items.COMPASS);
        destination.set(DataComponents.CUSTOM_NAME, Component.literal("Destination"));
        var source = mixed().recipe();
        var projection = mixed(ItemRequirement.output(new ItemOutput(destination))).recipe();
        var page = page(MIXED.replace("{\"id\":\"item_out\"", """
                {"id":"illustration","type":"ingredient","bind":"output.item[1]","x":143,"y":6,"width":16,"height":16},
                {"id":"item_out"
                """));
        try {
            RecipePages.register(owner, routes -> routes.illustratedProjection(RECIPE, iconId, recipe -> {
                assertThat(recipe).isSameAs(source);
                return projection;
            }));
            var display = MachineRecipeDisplay.from(source);
            assertThat(display.recipe()).isSameAs(projection);
            assertThat(display.recipeId()).isEqualTo(source.id());
            assertThat(accepts(page, display)).isTrue();
            var builder = new Layout(display);
            page.setRecipe(builder, display, null, 168, 110);
            builder.assertOccupied(168, 110, List.of(new Area(83, 25, 22, 16), new Area(8, 50, 152, 3),
                    new Area(8, 64, 138, 10), new Area(8, 78, 138, 10)));
            assertThat(builder.slots).filteredOn(s -> s.items != null && s.items.getFirst().is(Items.COMPASS))
                    .singleElement().satisfies(slot -> {
                        assertThat(slot.getRole()).isEqualTo(RecipeIngredientRole.RENDER_ONLY);
                        assertThat(slot.x).isEqualTo(143);
                        assertThat(slot.y).isEqualTo(6);
                        assertThat(slot.hover).isNotNull();
                        assertThat(slot.items.getFirst().get(DataComponents.CUSTOM_NAME)).isEqualTo(Component.literal("Destination"));
                    });
            var inputs = builder.slots.stream().filter(s -> s.getRole() == RecipeIngredientRole.INPUT).toList();
            assertThat(inputs).hasSize(3);
            assertThat(inputs.getFirst().fluidAmount).isEqualTo(250);
            assertThat(inputs.get(1).items).extracting(ItemStack::getCount).containsExactly(4, 4);
            assertThat(inputs.getLast().items.getFirst().getCount()).isEqualTo(7);
            var outputs = builder.slots.stream().filter(s -> s.getRole() == RecipeIngredientRole.OUTPUT).toList();
            assertThat(outputs).hasSize(2);
            assertThat(outputs.getFirst().fluidAmount).isEqualTo(750);
            assertThat(outputs.getLast().items.getFirst().getItem()).isEqualTo(Items.GOLD_INGOT);
            assertThat(outputs.getLast().items.getFirst().getCount()).isEqualTo(3);
        } finally {
            RecipePages.unregister(owner);
        }
        assertThat(RecipePages.illustration(RECIPE)).isNull();
        var original = MachineRecipeDisplay.from(source);
        assertThat(original.recipe()).isSameAs(source);
        assertThat(original.itemOutputs()).hasSize(1);
        assertThat(accepts(page, original)).isFalse();
        // A real product with this same recipe and item ID must be indexed again after unregister.
        var real = MachineRecipeDisplay.from(projection);
        assertThat(accepts(page, real)).isTrue();
        var builder = new Layout(real);
        page.setRecipe(builder, real, null, 168, 110);
        assertThat(builder.slots).filteredOn(s -> s.getRole() == RecipeIngredientRole.OUTPUT && s.items != null)
                .extracting(s -> s.items.getFirst().getItem()).containsExactly(Items.GOLD_INGOT, Items.COMPASS);
    }

    @Test void particleSeparationUsesAllThreeOutputsAndTheRealDurationForTheArrow() {
        var display = display(List.of(FluidRequirement.input(new FluidInput(Fluids.WATER, 1000)),
                new EnergyRequirement(10_000), FluidRequirement.output(new FluidOutput(Fluids.LAVA, 100)),
                FluidRequirement.output(new FluidOutput(Fluids.WATER, 300)),
                FluidRequirement.output(new FluidOutput(Fluids.FLOWING_LAVA, 600))), Set.of());
        String json = """
                {"schema":1,"size":[168,110],"widgets":[
                  {"id":"input","type":"ingredient","bind":"input.fluid[0]","x":20,"y":35,"width":16,"height":16},
                  {"id":"flow","type":"flow","x":54,"y":35,"width":24,"height":16},
                  {"id":"a","type":"ingredient","bind":"output.fluid[0]","x":92,"y":35,"width":16,"height":16},
                  {"id":"b","type":"ingredient","bind":"output.fluid[1]","x":113,"y":35,"width":16,"height":16},
                  {"id":"c","type":"ingredient","bind":"output.fluid[2]","x":134,"y":35,"width":16,"height":16},
                  {"id":"time","type":"label","bind":"duration","x":8,"y":69,"width":138,"height":10},
                  {"id":"energy","type":"label","bind":"input.energy[0]","x":8,"y":82,"width":138,"height":10}
                ]}
                """;
        var page = page(json);
        assertThat(accepts(page, display)).isTrue();
        var builder = new Layout(display);
        page.setRecipe(builder, display, null, 168, 110);
        assertThat(builder.transfer).containsExactly(153, 95);
        builder.assertOccupied(168, 110, List.of(new Area(55, 35, 22, 16),
                new Area(8, 69, 138, 10), new Area(8, 82, 138, 10)));
        assertThat(builder.slots).filteredOn(slot -> slot.getRole() == RecipeIngredientRole.OUTPUT)
                .extracting(s -> s.fluidAmount).containsExactly(100L, 300L, 600L);
        var extras = new ArrayList<String>();
        var api = (IRecipeExtrasBuilder) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{IRecipeExtrasBuilder.class}, (object, method, args) -> {
                    extras.add(method.getName());
                    if (method.getName().equals("addAnimatedRecipeArrowWidget")) assertThat(args[0]).isEqualTo(200);
                    return Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{IDrawableWidget.class},
                            (widget, call, values) -> {
                                if (call.getName().equals("setPosition")) extras.add(values[0] + "," + values[1]);
                                return widget;
                            });
                });
        page.createRecipeExtras(api, display, null, 168, 110);
        assertThat(extras).containsExactly("addAnimatedRecipeArrowWidget", "55,35", "addDrawableWidget", "8,69",
                "addDrawableWidget", "8,82");
        assertThat(accepts(page(json.replace("output.fluid[2]", "output.fluid[3]")), display)).isFalse();
    }

    @Test void partialAndMismatchedBindingsCannotSwallowInputsOutputsOrConditions() {
        var page = page(MIXED);
        var original = mixed();
        assertThat(accepts(page, original)).isTrue();
        assertThat(page.matches(POOL, original, 168, 71)).isFalse();
        assertThat(page.matches(RECIPE, original, 168, 110)).isFalse();
        assertThat(accepts(page, mixed(ItemRequirement.input(new ItemInput(Items.CLAY_BALL, 1))))).isFalse();
        assertThat(accepts(page, mixed(ItemRequirement.output(new ItemOutput(Items.DIAMOND, 2))))).isFalse();
        assertThat(accepts(page, mixed(new EnergyRequirement(IOType.OUTPUT, 35)))).isFalse();
        assertThat(accepts(page, mixed(StageRequirement.input(2)))).isFalse();
        assertThat(accepts(page, mixed(new TimeRequirement(List.of("[1,3]"))))).isFalse();
        assertThat(accepts(page, display(original.recipe().requirements(), Set.of(RECIPE)))).isFalse();
        assertThat(accepts(page(MIXED.replace("input.item[1]", "input.item[0]")), original)).isFalse();
        assertThat(accepts(page(MIXED.replace("input.item[1]", "input.item[2]")), original)).isFalse();
        assertThat(accepts(page(MIXED.replace("input.energy[0]", "output.energy[0]")), original)).isFalse();
        assertThat(accepts(page(MIXED.replace("output.fluid[0]", "output.item[1]")), original)).isFalse();
        assertThat(accepts(page(MIXED.replace("input.energy[0]", "input.energy[1]")), original)).isFalse();
        assertThat(accepts(page(MIXED.replace("duration", "unbound")), original)).isFalse();
        assertThat(accepts(page, mixed())).isTrue();
    }

    @Test void newlyRegisteredRecipeInformationAlsoForcesNativeDetails() {
        var page = page(MIXED);
        var original = mixed();
        assertThat(accepts(page, original)).isTrue();
        try {
            RecipeInformationRegistry.replaceKubeJS(List.of(RecipeInformation.pool(POOL, "fixture:additional")));
            assertThat(accepts(page, original)).isFalse();
        } finally {
            RecipeInformationRegistry.replaceKubeJS(List.of());
        }
        assertThat(accepts(page, original)).isTrue();
    }

    @Test void geometryCountsTheEntireSlotFrameAndTheNativeButton() {
        var original = mixed();
        // x=24 touches the preceding 16px icon, but its outer 18px frame collides.
        assertThat(accepts(page(MIXED.replace("\"x\":32", "\"x\":24")), original)).isFalse();
        assertThat(accepts(page(MIXED.replace("\"x\":32", "\"x\":26")), original)).isTrue();
        assertThat(accepts(page(MIXED.replace("\"x\":8,", "\"x\":0,")), original)).isFalse();
        assertThat(accepts(page(MIXED.replace("\"width\":24", "\"width\":21")), original)).isFalse();
        assertThat(accepts(page(MIXED.replace("\"x\":149,\"y\":95", "\"x\":120,\"y\":78")), original)).isFalse();
        assertThat(accepts(page(MIXED.replace("\"y\":95", "\"y\":12")), original)).isFalse();
        // The transfer rectangle remains clear, but JEI's bookmark would hide part of the energy line.
        assertThat(accepts(page(MIXED.replace("\"width\":138", "\"width\":152")), original)).isFalse();
        assertThat(accepts(page(MIXED.replace("\"width\":13", "\"width\":12")), original)).isFalse();
        assertThat(accepts(page(MIXED.replace("\"type\":\"flow\"", "\"type\":\"region\"")), original)).isFalse();
        assertThat(accepts(page(MIXED.replace("\"type\":\"flow\"", "\"type\":\"image\",\"style\":\"missing\"")), original)).isFalse();
        assertThatThrownBy(() -> page(MIXED.replace("\"x\":143", "\"x\":158"))).isInstanceOf(IllegalArgumentException.class);
    }

    private static TemplateRecipePage page(String json) {
        return new TemplateRecipePage(UiView.parse(POOL, JsonParser.parseString(json).getAsJsonObject(), new JsonObject()));
    }

    private static boolean accepts(TemplateRecipePage page, MachineRecipeDisplay display) {
        return page.matches(POOL, display, 168, 110);
    }

    private static MachineRecipeDisplay mixed(MachineRequirement... additional) {
        var output = new ItemStack(Items.GOLD_INGOT, 3);
        output.set(DataComponents.CUSTOM_NAME, Component.literal("batch"));
        var requirements = new ArrayList<MachineRequirement>();
        requirements.add(ItemRequirement.input(new ItemInput(Ingredient.of(Items.COAL, Items.CHARCOAL), 4,
                DataComponentPredicateSet.EMPTY, 0F)));
        requirements.add(ItemRequirement.input(new ItemInput(Items.IRON_INGOT, 7)));
        requirements.add(FluidRequirement.input(new FluidInput(Fluids.WATER, 250)));
        requirements.add(new EnergyRequirement(100));
        requirements.add(ItemRequirement.output(new ItemOutput(output, .25F)));
        requirements.add(FluidRequirement.output(new FluidOutput(new FluidStack(Fluids.LAVA, 750), .5F)));
        requirements.addAll(List.of(additional));
        return display(requirements, Set.of());
    }

    private static MachineRecipeDisplay display(List<MachineRequirement> requirements, Set<ResourceLocation> hosts) {
        return MachineRecipeDisplay.from(MachineRecipe.fromCanonical(RECIPE, POOL, 200,
                requirements, List.of(), List.of(), 0, 1, false, false, false, hosts));
    }

    record Area(int x, int y, int width, int height) {
        boolean overlaps(Area other) {
            return x < other.x + other.width && other.x < x + width
                    && y < other.y + other.height && other.y < y + height;
        }
    }

    /** Exercise JEI's actual builder defaults, substituting the headless ingredient/texture services. */
    static final class Layout extends RecipeLayoutBuilder<MachineRecipeDisplay> {
        final List<Slot> slots = new ArrayList<>();
        List<Integer> transfer;
        Layout(MachineRecipeDisplay display) { super(null, display, null); }

        void assertOccupied(int width, int height, List<Area> extras) {
            var occupied = new ArrayList<>(extras);
            for (var slot : slots) {
                if (slot.getRole() != RecipeIngredientRole.RENDER_ONLY) {
                    assertThat(slot.x).isEqualTo(-1000);
                    assertThat(slot.y).isEqualTo(-1000);
                    continue;
                }
                assertThat(slot.getWidth()).isEqualTo(16);
                assertThat(slot.getHeight()).isEqualTo(16);
                occupied.add(new Area(slot.x - 1, slot.y - 1, 18, 18));
            }
            occupied.add(new Area(transfer.get(0), transfer.get(1), 13, 13));
            occupied.add(new Area(transfer.get(0), transfer.get(1) - 15, 13, 13));
            for (int i = 0; i < occupied.size(); i++) {
                var a = occupied.get(i);
                assertThat(a.x()).isBetween(0, width - a.width());
                assertThat(a.y()).isBetween(0, height - a.height());
                for (int j = 0; j < i; j++) {
                    var b = occupied.get(j);
                    assertThat(a.overlaps(b)).as("JEI occupied areas %s and %s", a, b).isFalse();
                }
            }
        }
        @Override public IRecipeSlotBuilder addSlot(RecipeIngredientRole role) {
            var slot = new Slot(role);
            slots.add(slot);
            return slot;
        }
        @Override public void moveRecipeTransferButton(int x, int y) {
            super.moveRecipeTransferButton(x, y);
            transfer = List.of(x, y);
        }
    }

    static final class Slot extends RecipeSlotBuilder {
        int x, y;
        boolean frame;
        IRecipeSlotRichTooltipCallback hover;
        List<ItemStack> items;
        long fluidAmount;
        Slot(RecipeIngredientRole role) { super(null, 0, role); }
        @Override public IRecipeSlotBuilder setPosition(int x, int y) {
            this.x = x;
            this.y = y;
            return super.setPosition(x, y);
        }
        @Override public IRecipeSlotBuilder setStandardSlotBackground() { frame = true; return this; }
        @Override public IRecipeSlotBuilder addItemStacks(List<ItemStack> stacks) { items = stacks; return this; }
        @Override public IRecipeSlotBuilder addItemStack(ItemStack stack) { items = List.of(stack); return this; }
        @Override public IRecipeSlotBuilder addFluidStack(Fluid fluid, long amount) { fluidAmount = amount; return this; }
        @Override public IRecipeSlotBuilder addFluidStack(Fluid fluid, long amount, DataComponentPatch patch) {
            return addFluidStack(fluid, amount);
        }
        @Override public IRecipeSlotBuilder addRichTooltipCallback(IRecipeSlotRichTooltipCallback callback) {
            hover = callback;
            return this;
        }
        List<Component> tooltip() {
            var lines = new ArrayList<Component>();
            hover.onRichTooltip(null, (ITooltipBuilder) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{ITooltipBuilder.class}, (builder, method, args) -> {
                        if (method.getName().equals("add")) lines.add((Component) args[0]);
                        return null;
                    }));
            return lines;
        }
    }
}
