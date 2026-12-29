package dev.eotp.edition.integration.stone.client;

import cn.howxu.mmcr.compat.jei.MachineRecipeDisplay;
import dev.eotp.edition.client.JeiTemplate;
import dev.eotp.edition.client.JeiTemplate.Rect;
import dev.mmcrextra.api.client.ldlib2.LdPanel;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.Fluids;

import static dev.eotp.edition.integration.stone.client.StoneLayout.*;

final class StoneJeiPaint {
    private StoneJeiPaint() {}

    private static final ResourceLocation PANEL = ResourceLocation.parse("eotp_core:textures/gui/stone/jei.png");
    private static final ResourceLocation FLOW = ResourceLocation.parse("eotp_core:textures/gui/stone/flow.png");

    /** flow.png has a single baked silhouette. Slots and animation are local to its visible bounds. */
    record Page(Rect flow, Rect liquids, Rect thread, Rect duration, Rect resident, Rect power, Rect transfer,
                ResourceLocation panel, ResourceLocation art, int ink, int muted) {
        Rect fluid(boolean dual, boolean water) {
            return flow.child(3, !dual ? 17 : water ? 4 : 30, 16, 16);
        }

        Rect product() { return flow.child(63, 17, 16, 16); }
        Rect arrow() { return flow.child(31, 19, 26, 13); }
    }

    static final JeiTemplate<Page> TEMPLATE = new JeiTemplate<>("stone", 168, 96, f -> new Page(
            f.part("flow", "flow", 65, 18, 84, 50),
            f.part("liquids", "region", 9, 21, 53, 47),
            f.part("thread", "label", 8, 5, 111, 10),
            f.part("duration", "label", 120, 5, 40, 10),
            f.part("resident", "label", 8, 80, 98, 10),
            f.part("power", "label", 107, 80, 34, 10),
            f.part("transfer", "transfer", 149, 77, 13, 13),
            f.theme().texture("jei_panel", PANEL), f.theme().texture("flow", FLOW),
            f.theme().color("text", 0x393950), f.theme().color("muted", 0x50546b)));

    private static void label(GuiGraphics g, Component name, int x, int y, int width, int tint, boolean right) {
        var font = Minecraft.getInstance().font;
        int pixels = font.width(name);
        float scale = Math.min(1f, width / (float) Math.max(1, pixels));
        var pose = g.pose();
        pose.pushPose();
        try {
            pose.translate(right ? x + Math.max(0, width - pixels) : x, y + 4 * (1 - scale), 0);
            pose.scale(scale, scale, 1);
            g.drawString(font, name, 0, 0, tint, false);
        } finally {
            pose.popPose();
        }
    }

    static void backing(MachineRecipeDisplay d, GuiGraphics g, int w, int h) {
        var page = TEMPLATE.forRecipe(d);
        g.blit(page.panel(), 0, 0, 0F, 0F, w, h, w, h);
        StoneFlow.draw(g, page.art(), page.flow().x() - 65, page.flow().y() - 18, d.fluidInputs().size() == 2, false, 0);
    }

    private static void line(LdPanel.Region root, String id, Rect box, Component text, int color, boolean right) {
        root.add(id, box.x(), box.y(), box.w(), box.h(),
                (g, r, x, y) -> label(g, text, r.x(), r.y(), r.width(), color, right));
    }

    static void build(LdPanel.Region root, MachineRecipeDisplay d) {
        var page = TEMPLATE.forRecipe(d);
        boolean other = OTHER.equals(d.recipePoolId().toString()), dual = d.fluidInputs().size() == 2;
        long ms = d.durationTicks() * 50L;
        var arrow = page.arrow();
        root.add("arrow", arrow.x(), arrow.y(), arrow.w(), arrow.h(), (g, r, x, y) ->
                StoneFlow.arrow(g, page.art(), r.x(), r.y(), other, (int) (Util.getMillis() % ms * 100 / ms)));
        var choices = lanes(other);
        var stack = d.itemOutputs().getFirst().stack().copy();
        String product = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        for (int i = 0; i < choices.size(); i++) {
            if (!choices.get(i).item().equals(product)) continue;
            var title = Component.translatable("gui.eotp_core.stone.thread", i + 1, stack.getHoverName());
            line(root, "thread", page.thread(), title, page.ink(), false);
            break;
        }
        var duration = Component.translatable("jei.eotp_core.pair.time", d.durationTicks() / 20);
        line(root, "duration", page.duration(), duration, page.muted(), true);
        for (var input : d.fluidInputs()) {
            var fluid = input.ingredient().getStacks()[0];
            int offset = !dual ? 13 : fluid.getFluid() == Fluids.WATER ? 0 : 26;
            var name = fluid.getHoverName();
            var amount = Component.literal(input.amount() + " mB");
            var labels = page.liquids();
            root.add("fluid_" + offset, labels.x(), labels.y() + offset, labels.w(), 21, (g, r, x, y) -> {
                label(g, name, r.x(), r.y(), r.width(), page.ink(), false);
                label(g, amount, r.x(), r.y() + 11, r.width(), page.muted(), false);
            });
        }
        var resident = Component.translatable("jei.eotp_core.pair.resident");
        line(root, "resident", page.resident(), resident, page.muted(), false);
        line(root, "power", page.power(), Component.literal("0 FE"), page.muted(), true);
    }
}
