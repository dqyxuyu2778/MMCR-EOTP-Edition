package dev.eotp.core.integration.meteor;

import cn.howxu.mmcr.compat.jei.MachineRecipeDisplay;
import dev.eotp.edition.client.JeiTemplate;
import dev.eotp.edition.client.JeiTemplate.Rect;
import dev.mmcrextra.api.client.ldlib2.LdPanel;
import dev.mmcrextra.api.client.ldlib2.LdRecipePage;
import java.util.ArrayList;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.IFocusGroup;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;

/** Client-only overlay for the two known world-placement recipes. Only the core is a real input. */
public final class MeteorPairPage implements LdRecipePage {
    public static final int HEIGHT = 96;
    private static final ResourceLocation SKY = art("meteor_ponder_aether"), IRON = art("meteor_ponder_ae");

    private static ResourceLocation art(String name) {
        return ResourceLocation.parse("eotp_core:textures/gui/jei/" + name + ".png");
    }

    private static Component tr(String key) {
        return Component.translatable("jei.eotp_core.meteor_page." + key);
    }

    record Layout(Rect core, Rect transfer, Rect duration, Rect legend, Rect scene, List<Rect> skyRows,
                  List<Rect> ironRows, JeiTemplate.Plate sky, JeiTemplate.Plate iron,
                  ResourceLocation sheet, int text, int muted, int chance) {
        List<Rect> rows(boolean aether) { return aether ? skyRows : ironRows; }
    }

    static final JeiTemplate<Layout> TEMPLATE = new JeiTemplate<>("meteor", 168, HEIGHT, f -> {
        f.reserve("vertical separator", new Rect(84, 5, 2, 86));
        f.reserve("legend rule", new Rect(92, 15, 70, 2));
        var core = f.baked("core", "slot", 7, 5, 16, 16, 1);
        var transfer = f.part("transfer", "transfer", 67, 6, 13, 13);
        var duration = f.part("duration", "label", 30, 9, 35, 10);
        var legend = f.part("legend", "label", 93, 5, 69, 10);
        // The first four pixels of the 3D vignette are clearance under the core/transfer buttons.
        var scene = f.part("scene", "region", 4, 23, MeteorDiorama.WIDTH, MeteorDiorama.HEIGHT - 4);
        if (scene.y() < 4) throw new IllegalArgumentException("scene requires 4px of headroom");
        var rows = f.baked("ores", "region", 89, 19, 75, 71, 0);
        var theme = f.theme();
        return new Layout(core, transfer, duration, legend, scene, rows(rows, true), rows(rows, false),
                f.plate(theme.texture("meteor_ponder_aether", SKY), 3),
                f.plate(theme.texture("meteor_ponder_ae", IRON), 3),
                theme.texture("meteor_overview", MeteorRecipePage.SHEET),
                theme.color("jei_text", 0x393950), theme.color("jei_muted", 0x50546b), theme.color("jei_chance", 0x363973));
    });

    private static List<Rect> rows(Rect area, boolean sky) {
        var cells = new ArrayList<Rect>();
        int size = (sky ? MeteorPlan.Type.AETHER : MeteorPlan.Type.METEOR).blocks.size();
        for (int i = 0; i < size; i++) {
            cells.add(area.child(0, sky ? i * 18 : 4 + i * 27, area.w(), 17));
        }
        return List.copyOf(cells);
    }

    @Override public boolean matches(ResourceLocation pool, MachineRecipeDisplay d, int width, int height) {
        return width == 168 && height == HEIGHT && MeteorRecipePage.matches(pool, d);
    }

    @Override public void setRecipe(IRecipeLayoutBuilder b, MachineRecipeDisplay d, IFocusGroup focus, int w, int h) {
        var layout = TEMPLATE.forRecipe(d);
        b.addInputSlot(layout.core().x(), layout.core().y()).setSlotName("eotp_meteor_core")
                .addItemStack(d.itemInputs().getFirst().baseStacks().getFirst().copy());
        b.moveRecipeTransferButton(layout.transfer().x(), layout.transfer().y());
    }

    @Override public void draw(MachineRecipeDisplay d, IRecipeSlotsView slots, GuiGraphics g,
                               double mx, double my, int w, int h) {
        var layout = TEMPLATE.forRecipe(d);
        boolean sky = MeteorRecipePage.page(d) == MeteorRecipePage.Page.AETHER;
        (sky ? layout.sky() : layout.iron()).draw(g);
    }

    @Override public void build(LdPanel.Region root, MachineRecipeDisplay d, int w, int h) {
        var layout = TEMPLATE.forRecipe(d);
        var page = MeteorRecipePage.page(d);
        boolean sky = page == MeteorRecipePage.Page.AETHER;
        var type = sky ? MeteorPlan.Type.AETHER : MeteorPlan.Type.METEOR;
        var duration = Component.translatable("jei.eotp_core.pair.time", d.durationTicks() / 20);
        var each = tr("each");
        var time = layout.duration();
        root.add("duration", time.x(), time.y(), time.w(), time.h(), (g, r, x, y) ->
                new MeteorRecipePage.ClientInk(g, Minecraft.getInstance().font)
                        .label(duration, r.x(), r.y(), r.width(), layout.text(), false));
        var legend = layout.legend();
        root.add("legend", legend.x(), legend.y(), legend.w(), legend.h(), (g, r, x, y) -> {
            var font = Minecraft.getInstance().font;
            int left = r.x() + r.width() / 2 - Math.min(r.width(), font.width(each)) / 2;
            new MeteorRecipePage.ClientInk(g, font).label(each, left, r.y(), r.width(), layout.text(), false);
        });
        // Resolve the player's reveal state once per frame, including while a recipe stays open.
        class Frame { int mask; }
        var frame = new Frame();
        var scene = layout.scene();
        root.add("ponder", scene.x(), scene.y() - 4, scene.w(), scene.h() + 4, (g, r, x, y) -> {
            frame.mask = MeteorRecipePage.revealed(page);
            long now = Util.getMillis();
            if (!ModList.get().isLoaded("ponder") || !MeteorPonderScene.draw(g, r.x(), r.y(), type, frame.mask, now)) {
                int cell = page.atlasCell((int) ((now % 4000L) * page.frames / 4000L), frame.mask);
                new MeteorRecipePage.ClientInk(g, Minecraft.getInstance().font)
                        .image(layout.sheet(), r.x() + 16, r.y() + 14, 48, 48, cell % 16 * 48, cell / 16 * 48, 48, 48, 768, 496);
            }
        });
        for (int i = 0; i < page.rows.size(); i++) {
            int index = i, weight = page.rows.get(i).weight();
            var chance = Component.literal(weight + "%");
            var row = layout.rows(sky).get(i);
            root.add("ore_" + i, row.x(), row.y(), row.w(), sky ? row.h() : row.h() + 4, (g, r, x, y) -> {
                var ink = new MeteorRecipePage.ClientInk(g, Minecraft.getInstance().font);
                var id = page.visible(index, frame.mask);
                ink.block(id, r.x() + 1, r.y());
                boolean hidden = page.hidden(index, frame.mask);
                ink.label(tr(hidden ? "hidden" : id.getPath()), r.x() + 19, r.y() + 5, 36,
                        hidden ? layout.muted() : layout.text(), false);
                ink.label(chance, r.x() + r.width(), r.y() + 5, 18, layout.chance(), true);
                if (!sky) {
                    for (int j = 0; j < 10; j++) {
                        ink.fill(r.x() + 2 + j * 7, r.y() + 18, 6, 3,
                                j * 10 < weight ? (index == 0 ? 0xff605e79 : 0xff3e647b) : 0xffadafc3);
                    }
                }
            });
        }
    }

    @Override public void getTooltip(ITooltipBuilder tip, MachineRecipeDisplay d, IRecipeSlotsView slots,
                                     double x, double y, int width, int height) {
        var layout = TEMPLATE.forRecipe(d);
        if (layout.scene().contains(x, y)) {
            tip.add(Component.translatable("jei.eotp_core.pair.size", MeteorPlan.RADIUS, MeteorPlan.SIZE));
            int side = MeteorPlan.HALF_SHAFT * 2 + 1;
            tip.add(Component.translatable("jei.eotp_core.pair.clearance", side, side, 2 * MeteorPlan.RADIUS + 1));
            return;
        }
        var p = MeteorRecipePage.page(d);
        var rows = layout.rows(p == MeteorRecipePage.Page.AETHER);
        for (int i = 0; i < rows.size(); i++) {
            if (!rows.get(i).contains(x, y)) continue;
            int mask = MeteorRecipePage.revealed(p);
            if (p.hidden(i, mask)) tip.add(tr("hidden"));
            else tip.add(BuiltInRegistries.ITEM.get(p.visible(i, mask)).getDefaultInstance().getHoverName());
            return;
        }
    }
}
