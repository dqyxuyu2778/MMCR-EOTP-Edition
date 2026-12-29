package dev.eotp.edition.integration.spiritus.client;

import cn.howxu.mmcr.compat.jei.MachineRecipeDisplay;
import cn.howxu.mmcr.publicapi.client.jei.RecipeLayoutSize;
import cn.howxu.mmcr.publicapi.client.jei.RegisterJeiRecipeLayoutsEvent;
import dev.eotp.edition.integration.spiritus.SpiritusExtractor;
import cn.howxu.mmcr.client.ui.UiTemplates;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.eotp.edition.client.JeiTemplate;
import dev.eotp.edition.client.JeiTemplate.Rect;
import dev.mmcrextra.api.client.ldlib2.LdPanel;
import java.util.ArrayList;
import java.lang.ref.WeakReference;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import static dev.eotp.edition.integration.spiritus.client.SpiritusLayout.*;
import static dev.eotp.edition.integration.spiritus.client.SpiritusPaint.*;

/** The registered MMCR category still owns recipe IDs, lookups, bookmarks, paging and the controller icon. */
public final class SpiritusRecipePage {
    private SpiritusRecipePage() {}
    private static final WeakReference<?>[] KNOWN = new WeakReference<?>[32];
    private static final class Ingredients {
        private static final List<ItemStack> VALUES=List.of(SpiritusExtractor.result(1),SpiritusExtractor.result(2),
                SpiritusExtractor.result(4),SpiritusExtractor.result(8),SpiritusExtractor.result(16));
    }
    public static void layouts(RegisterJeiRecipeLayoutsEvent event) {
        if(cn.howxu.mmcr.registry.ModBlocks.hasControllerFor(SpiritusExtractor.MACHINE))
            event.setCategoryForRecipePool(SpiritusExtractor.MACHINE,RecipeLayoutSize.MEDIUM);
    }
    /** Return to native MMCR for external IDs, altered requirements, unexpected stacks or other page sizes. */
    public static boolean matches(ResourceLocation pool, MachineRecipeDisplay d, int w, int h) {
        if(!SpiritusExtractor.MACHINE.equals(pool)||d==null||!pool.equals(d.recipePoolId())||Page.find(w,h)==null)return false;
        int mask=SpiritusExtractor.mask(d.recipeId());
        if(mask==0||d.itemOutputs().size()!=1||d.durationTicks()!=TICKS)return false;
        var cached=KNOWN[mask];
        if(cached!=null&&cached.get()==d)return true;
        var out=d.itemOutputs().getFirst();
        if(out.stack().isEmpty()||out.stack().getCount()!=1||out.chance()!=1f
                ||!SpiritusExtractor.matches(d.recipe(),mask)
                ||!ItemStack.isSameItemSameComponents(out.stack(),SpiritusExtractor.result(mask)))return false;
        KNOWN[mask]=new WeakReference<>(d);
        return true;
    }

    record Layout(boolean compact, Rect title, List<Box> cards, int hub, Rect icon, Rect product,
                  Rect label, Rect time, Rect bar, JeiTemplate.Plate plate,
                  int titleColor, int productColor, int hoverColor, int timeColor) {}

    static final JeiTemplate<Layout> PAIR = template(Page.PAIR, "jei_pair");
    private static final JeiTemplate<Layout> FULL = template(Page.FULL, "jei_full");
    private static final JeiTemplate<Layout> SHORT = template(Page.SHORT, "jei_compact");

    private static JeiTemplate<Layout> template(Page preset, String texture) {
        boolean compact = preset == Page.SHORT;
        var art = ResourceLocation.parse("eotp_core:textures/gui/spiritus_extractor/" + texture + ".png");
        return new JeiTemplate<>("spiritus", 168, preset.height, f -> {
            var title = compact ? null : f.part("title", "label", 37, preset == Page.PAIR ? 5 : 6, 94, 10);
            int end = compact ? 41 : preset == Page.PAIR ? 69 : 74;
            var group = f.part("cards", "flow", 10, preset.top, 148, end - preset.top + 1);
            int hub = group.y() + group.h() - 1;
            int radius = compact ? 2 : 3;
            f.reserve("wire_hub", new Rect(group.x() + 74 - radius, hub + 1, radius * 2 + 1, radius));
            var cards = new ArrayList<Box>(5);
            for (int i = 0; i < 5; i++) {
                cards.add(new Box(group.x() + 30 * i, group.y(), 28, compact ? 32 : 49));
            }
            // The PNG's gem surround is odd-sized. Its center holds the only 16x16 JEI slot.
            int rim = compact ? 3 : 5, diameter = 17 + rim * 2;
            var ring = f.baked("product", "region", preset.icon.x() - rim, preset.icon.y() - rim, diameter, diameter, 0);
            var icon = ring.child(rim, rim, 16, 16);
            var product = icon.child(-3, -2, 23, 21);
            var label = f.part("label", "label", preset.label.x(), preset.label.y(), preset.label.w(), preset.label.h());
            var time = f.baked("duration", "region", preset.time.x(), preset.time.y(), preset.time.w(), preset.time.h(), 0);
            var bar = f.baked("progress", "progress", preset.bar.x(), preset.bar.y(), preset.bar.w(), preset.bar.h(), 0);
            var theme = f.theme();
            return new Layout(compact, title, List.copyOf(cards), hub, icon, product, label, time, bar,
                    f.plate(theme.texture(texture, art), 39), theme.color("jei_title", 0xffe7cb),
                    theme.color("jei_product", 0xffe8d2), theme.color("jei_hover", 0xffffff),
                    theme.color("jei_duration", 0xffdfb4));
        });
    }

    private static Layout layout(MachineRecipeDisplay d, int height) {
        if (height == Page.PAIR.height) return PAIR.forRecipe(d);
        // A category-wide resize may restore a native preset. Do not stretch the 102px art or its hit boxes.
        var theme = UiTemplates.jei(d.recipePoolId(), d.recipeId(), "spiritus").themeOnly();
        return (height == Page.SHORT.height ? SHORT : FULL).resolve(theme);
    }

    public static void slots(IRecipeLayoutBuilder builder, MachineRecipeDisplay d, int height) {
        var icon = layout(d, height).icon();
        // Spiritus is deducted from the port's chunk, never from an ingredient stack.
        builder.addOutputSlot(icon.x(), icon.y()).setSlotName("spiritus_product")
                .addItemStack(d.itemOutputs().getFirst().stack().copy());
    }

    public static void backing(MachineRecipeDisplay d, GuiGraphics g, int height) {
        RenderSystem.enableBlend();
        try {
            layout(d, height).plate().draw(g);
        } finally {
            RenderSystem.disableBlend();
        }
    }

    /** Keep references to the optional LDLib2 bridge out of the preset subscriber's method descriptors. */
    public static final class Widgets {
        private Widgets() {}

        public static void build(LdPanel.Region root, MachineRecipeDisplay d, int height) {
            var p = layout(d, height);
            int mask = SpiritusExtractor.mask(d.recipeId());
            int ticks = d.durationTicks(), duration = ticks * 50;
            var stack = d.itemOutputs().getFirst().stack().copy();
            var title = p.title();
            if (title != null) {
                var name = text("title." + Integer.bitCount(mask));
                root.add("title", title.x(), title.y(), title.w(), title.h(), (g, r, x, y) ->
                        write(g, name, r.x() + r.width() / 2, r.y(), r.width(), p.titleColor(), 0));
            }
            class Frame { long millis; }
            var frame = new Frame();
            var first = p.cards().getFirst();
            root.add("connections", first.x(), first.y(), 148, p.hub() - first.y() + 1, (g, r, x, y) -> {
                frame.millis = Util.getMillis();
                recipeWire(g, mask, p.compact(), r.x() + 74, r.y() + first.h() - 1, p.hub(), frame.millis);
            });
            for (int i = 0; i < p.cards().size(); i++) {
                int index = i;
                Box b = p.cards().get(i);
                root.add("requirement_" + index, b.x(), b.y(), b.w(), b.h(), (g, r, x, y) ->
                        cardArt(g, b, index, uses(mask, index), b.has(x, y), p.compact(), true, COST, Ingredients.VALUES.get(index)));
            }
            var label = p.label();
            var product = product(mask, stack);
            root.add("product", label.x(), label.y(), label.w(), label.h(), (g, r, x, y) -> {
                boolean hot = p.product().contains(x, y) || label.contains(x, y);
                write(g, product, r.x() + 1, r.y() + 1, r.width() - 2, hot ? p.hoverColor() : p.productColor(), -1);
            });
            var progress = p.bar();
            root.add("progress", progress.x(), progress.y(), progress.w(), progress.h(), (g, r, x, y) ->
                    bar(g, r.x() + 2, r.y() + 2, mask, Math.round(66f * (frame.millis % duration) / duration), true));
            var time = p.time();
            var seconds = text("seconds", ticks / 20);
            root.add("duration", time.x(), time.y(), time.w(), time.h(), (g, r, x, y) -> {
                boolean timing = time.contains(x, y) || progress.contains(x, y);
                if (timing) g.fill(r.x() + 2, r.y() + 2, r.x() + r.width() - 2, r.y() + r.height() - 2, 0x13ffd8b9);
                write(g, seconds, r.x() + 28, r.y() + 5, 28, timing ? p.hoverColor() : p.timeColor(), 0);
            });
        }
    }

    public static void tooltip(ITooltipBuilder tip, MachineRecipeDisplay d, double mx, double my, int height) {
        var p = layout(d, height);
        int mask = SpiritusExtractor.mask(d.recipeId());
        for (int i = 0; i < p.cards().size(); i++) {
            if (!p.cards().get(i).has(mx, my)) continue;
            tip.add(text("single", type(i)).withColor(TINT[i]));
            if (uses(mask, i)) tip.add(text("use", COST));
            return;
        }
        if (p.icon().contains(mx, my)) return; // JEI supplies the native item tooltip and mod name.
        if (p.product().contains(mx, my) || p.label().contains(mx, my)) {
            ItemStack stack = d.itemOutputs().getFirst().stack();
            tip.add(product(mask, stack));
            var source = stack.getItem().getCreatorModId(stack);
            if (source != null) net.neoforged.fml.ModList.get().getModContainerById(source).ifPresent(mod ->
                    tip.add(Component.literal(mod.getModInfo().getDisplayName()).withStyle(ChatFormatting.BLUE, ChatFormatting.ITALIC)));
        } else if (p.time().contains(mx, my) || p.bar().contains(mx, my)) {
            tip.add(text("duration", d.durationTicks() / 20, d.durationTicks()));
        }
    }
}
