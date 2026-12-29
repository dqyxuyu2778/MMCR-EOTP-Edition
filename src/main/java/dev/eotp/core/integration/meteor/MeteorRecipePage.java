package dev.eotp.core.integration.meteor;

import cn.howxu.mmcr.compat.jei.MachineRecipeDisplay;
import cn.howxu.mmcr.compat.jei.recipe.RecipeText;
import cn.howxu.mmcr.compat.jei.recipe.layout.FixedRecipeLayout;
import de.dafuqs.revelationary.api.revelations.RevelationAware;
import dev.eotp.edition.client.JeiTemplate;
import dev.eotp.edition.client.JeiTemplate.Rect;
import dev.mmcrextra.api.client.ldlib2.LdPanel;
import java.util.ArrayList;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Client presentation for the two landing recipes. The JEI layout owns only the real bus input.
 * World placements use GUI drawing and ordinary hover text with no clickable ingredient object.
 */
public final class MeteorRecipePage {
    private static final ResourceLocation POOL = ResourceLocation.parse(MeteorPlan.MACHINE);
    static final ResourceLocation SHEET = texture("meteor_overview");
    private static final String PREFIX = "jei.eotp_core.meteor_page.";

    private MeteorRecipePage() {}

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath("eotp_core", "textures/gui/jei/" + name + ".png");
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable(PREFIX + key, args);
    }

    record Row(ResourceLocation block, int weight) {}
    record Ore(int x, int y, Rect hover) {}
    record Layout(Rect core, Rect arrow, Rect model, Rect shaft, Rect info, Rect duration, Rect legend,
                  Rect transfer, List<Ore> skyRows, List<Ore> ironRows, JeiTemplate.Plate sky, JeiTemplate.Plate iron,
                  ResourceLocation sheet, int text, int chance) {
        List<Ore> rows(Page page) { return page == Page.AETHER ? skyRows : ironRows; }
        JeiTemplate.Plate plate(Page page) { return page == Page.AETHER ? sky : iron; }
    }

    static final JeiTemplate<Layout> TEMPLATE = new JeiTemplate<>("meteor_single", 168, 110, f -> {
        var core = f.baked("core", "slot", 10, 12, 16, 16, 3);
        var arrow = f.baked("arrow", "progress", 30, 14, 20, 14, 0);
        var model = f.baked("model", "image", 52, 8, 24, 24, 1);
        var shaft = f.baked("shaft", "image", 137, 7, 26, 26, 0);
        var info = f.part("info", "region", 82, 8, 51, 24);
        var ores = f.baked("ores", "region", 6, 37, 155, 49, 0);
        var duration = f.part("duration", "label", 5, 92, 103, 10);
        var legend = f.part("legend", "label", 110, 92, 36, 10);
        var transfer = f.part("transfer", "transfer", 149, 89, 13, 13);
        var theme = f.theme();
        return new Layout(core, arrow, model, shaft, info, duration, legend, transfer,
                cells(ores, true), cells(ores, false),
                f.plate(theme.texture("meteor_call", texture("meteor_call")), 3),
                f.plate(theme.texture("meteor_core", texture("meteor_core")), 3),
                theme.texture("meteor_overview", SHEET), theme.color("jei_single_text", 0x413f54),
                theme.color("jei_single_chance", 0x373b72));
    });

    private static List<Ore> cells(Rect area, boolean four) {
        var cells = new ArrayList<Ore>();
        int size = (four ? MeteorPlan.Type.AETHER : MeteorPlan.Type.METEOR).blocks.size();
        for (int i = 0; i < size; i++) {
            int x = area.x() + 4 + (four ? 69 * (i & 1) : 0);
            int y = area.y() + 4 + 24 * (four ? (i >> 1) : i);
            cells.add(new Ore(x, y, new Rect(x - 2, y - 2, four ? 66 : 135, 21)));
        }
        return List.copyOf(cells);
    }

    /** Build the display rows directly from the settlement palette and its integer weights. */
    enum Page {
        METEOR(MeteorPlan.Type.METEOR, 32),
        AETHER(MeteorPlan.Type.AETHER, 16);

        final ResourceLocation recipe, core;
        final List<Row> rows;
        final int frames;

        Page(MeteorPlan.Type type, int frames) {
            recipe = ResourceLocation.parse(type.recipe);
            core = ResourceLocation.parse(type.core);
            this.frames = frames;
            List<Row> slots = new ArrayList<>();
            int[] weights = new int[type.blocks.size()];
            for (int n = 0; n < 100; n++) weights[type.kind(n)]++;
            for (int i = 0; i < weights.length; i++) {
                slots.add(new Row(ResourceLocation.parse(type.blocks.get(i)), weights[i]));
            }
            rows = List.copyOf(slots);
        }

        boolean hidden(int i, int mask) {
            return this == AETHER && i > 0 && (mask & (1 << (i - 1))) == 0;
        }

        ResourceLocation visible(int i, int mask) {
            return rows.get(hidden(i, mask) ? 0 : i).block();
        }

        int atlasCell(int frame, int mask) {
            return this == METEOR ? frame : 32 + 16 * (mask & 7) + frame;
        }
    }

    static Page page(MachineRecipeDisplay display) {
        return Page.METEOR.recipe.equals(display.recipeId()) ? Page.METEOR : Page.AETHER;
    }

    /** Unknown IDs, dimensions and modified data fall back to the existing MMCR information page. */
    public static boolean matches(ResourceLocation category, MachineRecipeDisplay display) {
        if (!POOL.equals(category) || display == null || !POOL.equals(display.recipePoolId())) return false;
        Page p = page(display);
        if (!p.recipe.equals(display.recipeId()) || display.recipe() == null || display.durationTicks() <= 0
                || display.recipe().requirements().size() != 1 || display.itemInputs().size() != 1
                || !display.outputs().isEmpty() || !display.itemOutputs().isEmpty()
                || !display.fluidInputs().isEmpty() || !display.fluidOutputs().isEmpty()
                || !display.energyInputs().isEmpty() || !display.energyOutputs().isEmpty()
                || !display.chemicalInputs().isEmpty() || !display.requiredHostIds().isEmpty()) return false;
        var input = display.itemInputs().getFirst();
        if (input.count() != 1 || input.consumeChance() != 0f || input.baseStacks().size() != 1
                || input.hasUnexportedComponentConstraints()) return false;
        ItemStack core = input.baseStacks().getFirst();
        return !core.isEmpty() && core.getCount() == 1
                && p.core.equals(BuiltInRegistries.ITEM.getKey(core.getItem()))
                && FixedRecipeLayout.forPool(category) == FixedRecipeLayout.MEDIUM;
    }

    public static void slots(IRecipeLayoutBuilder builder, MachineRecipeDisplay display) {
        var layout = TEMPLATE.forRecipe(display);
        builder.addInputSlot(layout.core().x(), layout.core().y()).setSlotName("eotp_meteor_core")
                .addItemStack(display.itemInputs().getFirst().baseStacks().getFirst().copy())
                .addRichTooltipCallback((slot, tip) -> tip.add(tr("cost")));
        builder.moveRecipeTransferButton(layout.transfer().x(), layout.transfer().y());
    }

    /** Never persist a player's reveal bits. Use the same Revelationary gate as each actual ore. */
    static int revealed(Page p) {
        if (p != Page.AETHER) return 0;
        var player = Minecraft.getInstance().player;
        if (player == null) return 0;
        int mask = 0;
        for (int i = 1; i < p.rows.size(); i++) {
            var block = BuiltInRegistries.BLOCK.get(p.rows.get(i).block());
            if (block instanceof RevelationAware aware && aware.isVisibleTo(player)) mask |= 1 << (i - 1);
        }
        return mask;
    }

    interface Ink {
        void image(ResourceLocation texture, int x, int y, int w, int h, int u, int v, int sw, int sh, int tw, int th);
        void block(ResourceLocation block, int x, int y);
        void fill(int x, int y, int w, int h, int color);
        void label(Component value, int x, int y, int limit, int color, boolean right);
    }

    record ClientInk(GuiGraphics gui, Font font) implements Ink {
        @Override public void image(ResourceLocation texture, int x, int y, int w, int h,
                                    int u, int v, int sw, int sh, int tw, int th) {
            gui.blit(texture, x, y, w, h, (float)u, (float)v, sw, sh, tw, th);
        }
        @Override public void block(ResourceLocation id, int x, int y) {
            var item = BuiltInRegistries.ITEM.get(id);
            if (item != null) gui.renderFakeItem(item.getDefaultInstance(), x, y);
        }
        @Override public void fill(int x, int y, int w, int h, int color) {
            gui.fill(x, y, x + w, y + h, color);
        }
        @Override public void label(Component text, int x, int y, int limit, int color, boolean right) {
            int width = font.width(text);
            float scale = Math.min(1f, (float)limit / Math.max(1, width));
            var pose = gui.pose();
            pose.pushPose();
            try {
                pose.translate(right ? x - Math.min(width, limit) : x, y + (1 - scale) * 4, 0);
                pose.scale(scale, scale, 1);
                gui.drawString(font, text, 0, 0, color, false);
            } finally {
                pose.popPose();
            }
        }
    }

    public static void draw(MachineRecipeDisplay display, GuiGraphics gui, double mx, double my) {
        var mc = Minecraft.getInstance();
        var p = page(display);
        var layout = TEMPLATE.forRecipe(display);
        layout.plate(p).draw(gui);
        overview(new ClientInk(gui, mc.font), p, layout, display.durationTicks(), revealed(p), Util.getMillis(),
                mc.getLanguageManager().getSelected().startsWith("zh_"), mx, my);
    }

    public static void backing(MachineRecipeDisplay d, GuiGraphics g) {
        TEMPLATE.forRecipe(d).plate(page(d)).draw(g);
    }

    /** The transparent foreground is independent of the optional Ponder scene. */
    public static final class Widgets {
        private Widgets() {}

        public static void build(LdPanel.Region root, MachineRecipeDisplay d) {
            Page p = page(d);
            int ticks = d.durationTicks();
            var layout = TEMPLATE.forRecipe(d);
            root.add("overview", 0, 0, 168, 110, (g, r, x, y) -> {
                var mc = Minecraft.getInstance();
                overview(new ClientInk(g, mc.font), p, layout, ticks, revealed(p), Util.getMillis(),
                        mc.getLanguageManager().getSelected().startsWith("zh_"), x, y);
            });
        }
    }

    /** The rotating preview is a fixed sample. The client never runs an order's random sampler. */
    static void overview(Ink g, Page p, Layout layout, int ticks, int mask, long millis, boolean chinese, double mx, double my) {
        long cycle = Math.max(1L, ticks) * 50L;
        long time = Math.floorMod(millis, cycle);
        int frame = p.atlasCell((int) (time * p.frames / cycle), mask);
        var model = layout.model();
        var flow = layout.arrow();
        int arrow = 1 + (int) (time * flow.w() / cycle);
        g.image(layout.sheet(), model.x(), model.y(), model.w(), model.h(),
                (frame % 16) * 48, (frame / 16) * 48, 48, 48, 768, 496);
        g.image(layout.sheet(), flow.x(), flow.y(), arrow, 13, 0, 480, arrow, 13, 768, 496);
        var info = layout.info();
        g.label(tr("radius", MeteorPlan.RADIUS), info.x(), info.y() + 2, info.w(), layout.text(), false);
        g.label(tr("volume", MeteorPlan.SIZE), info.x(), info.y() + 14, info.w(), layout.text(), false);
        var cells = layout.rows(p);
        for (int i = 0; i < p.rows.size(); ++i) {
            var row = p.rows.get(i);
            var cell = cells.get(i);
            int x = cell.x(), y = cell.y();
            var visible = p.visible(i, mask);
            Component name = tr(p.hidden(i, mask) ? "hidden" : visible.getPath());
            Component chance = Component.literal(row.weight() + "%");
            g.block(visible, x, y);
            if (p == Page.AETHER) {
                g.label(name, x + 21, y - 1, 43, layout.text(), false);
                g.label(chance, x + 21, y + 9, 43, layout.chance(), false);
            } else {
                int start = x + (chinese ? 70 : 81), stride = chinese ? 3 : 2;
                g.label(name, x + 21, y + 4, chinese ? 44 : 59, layout.text(), false);
                for (int j = 0; j < 10; j++) {
                    int color = j * 10 < row.weight() ? (i == 0 ? 0xff605e79 : 0xff3e647b) : 0xffcdd0db;
                    g.fill(start + j * stride, y + 5, stride - 1, 6, color);
                }
                g.label(chance, x + 129, y + 4, 26, layout.chance(), true);
            }
            if (cell.hover().contains(mx, my)) g.fill(x, y, 16, 16, 0x40ffffff);
        }
        var duration = layout.duration();
        var legend = layout.legend();
        g.label(RecipeText.duration(ticks), duration.x() + (chinese ? 2 : 0), duration.y(),
                duration.w() - (chinese ? 4 : 0), layout.text(), false);
        g.label(tr("each"), legend.x() + legend.w() - (chinese ? 2 : 0), legend.y(), legend.w(), layout.text(), true);
    }

    public static void tooltip(ITooltipBuilder tip, MachineRecipeDisplay display, double mx, double my) {
        var page = page(display);
        describe(tip, page, TEMPLATE.forRecipe(display), revealed(page), mx, my);
    }

    static void describe(ITooltipBuilder tip, Page p, Layout layout, int mask, double mx, double my) {
        if (layout.model().contains(mx, my) || layout.info().contains(mx, my)) {
            tip.add(tr("effect", MeteorPlan.RADIUS));
            tip.add(tr("rolls", MeteorPlan.SIZE));
            tip.add(tr("preview"));
        } else if (layout.shaft().contains(mx, my)) {
            int side = MeteorPlan.HALF_SHAFT * 2 + 1;
            tip.add(tr("reserve", side, side, MeteorPlan.RADIUS * 2 + 1));
            tip.add(tr("wait"));
        } else {
            var cells = layout.rows(p);
            for (int i = 0; i < cells.size(); i++) {
                if (!cells.get(i).hover().contains(mx, my)) continue;
                if (p.hidden(i, mask)) {
                    tip.add(tr("hidden"));
                    tip.add(tr("masked"));
                } else {
                    var visible = p.visible(i, mask);
                    tip.add(BuiltInRegistries.ITEM.get(visible).getDefaultInstance().getHoverName());
                }
                tip.add(tr("world", p.rows.get(i).weight() + "%"));
                return;
            }
        }
    }
}
