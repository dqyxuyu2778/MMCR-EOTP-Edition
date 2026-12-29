package dev.eotp.edition.integration.stone.client;

import cn.howxu.mmcr.client.gui.IsolationToggleButton;
import cn.howxu.mmcr.client.gui.StyledButton;
import cn.howxu.mmcr.client.ui.UiTemplates;
import cn.howxu.mmcr.internal.menu.FactoryControllerMenu;
import cn.howxu.mmcr.internal.network.PktControllerStructureCheckPayload;
import cn.howxu.mmcr.publicapi.client.ui.ControllerUiOpenContext;
import cn.howxu.mmcr.publicapi.client.ui.ControllerUiSession;
import cn.howxu.mmcr.publicapi.event.RegisterControllerUisEvent;
import cn.howxu.mmcr.publicapi.ui.ControllerUiSnapshot;
import cn.howxu.mmcr.publicapi.ui.UiResult;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.eotp.edition.integration.stone.StoneMenu;
import dev.mmcrextra.api.client.ldlib2.LdPanel;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;
import static dev.eotp.edition.integration.stone.client.StoneLayout.*;

/** The MMCR factory owns player slots, the session and both native side actions. */
public final class StoneScreen extends AbstractContainerScreen<FactoryControllerMenu> {
    public static final class Registration {
        private Registration() {}
        public static void register(RegisterControllerUisEvent event) {
            var plain = ResourceLocation.parse(PLAIN);
            var other = ResourceLocation.parse(OTHER);
            if (StoneMenu.available(plain)) event.register(plain, StoneScreen::new);
            if (StoneMenu.available(other)) event.register(other, StoneScreen::new);
        }
    }

    private final StonePanel layout;
    private final int ink, muted, ok, warning, errorColor;
    private static final ResourceLocation CHECKED = ResourceLocation.parse("mmcr:textures/gui/button/check_success.png");
    private static final ResourceLocation UNCHECKED = ResourceLocation.parse("mmcr:textures/gui/button/check.png");
    private static final Liquid[] LEVELS = {Liquid.WATER, Liquid.FIRE, Liquid.AURORA};
    private final ControllerUiSession session;
    private final boolean other;
    private final List<Lane> lanes;
    private final List<ItemStack> outputs;
    private final ResourceLocation panel, atlas, flow;
    private final int accent;
    private final EnumMap<Liquid, FluidStack> fluids = new EnumMap<>(Liquid.class);
    private StyledButton check;
    private IsolationToggleButton isolate;
    private boolean pending;
    private int errorTicks;
    private Component error;

    private static ResourceLocation skin(boolean other, String kind) {
        return ResourceLocation.parse("eotp_core:textures/gui/stone/" + (other ? "other_" : "stone_") + kind + ".png");
    }

    private StoneScreen(ControllerUiOpenContext context) {
        super((FactoryControllerMenu)context.menu(), context.inventory(), context.title());
        if (!StoneMenu.supports(menu)) throw new IllegalArgumentException("Not a stone factory");
        this.imageWidth = WIDTH;
        this.imageHeight = HEIGHT;
        this.session = context.session();
        this.session.slots().setPlayerInventoryVisible(true);
        this.other = StoneMenu.otherworld(menu);
        this.lanes = lanes(other);
        this.layout = new StonePanel(UiTemplates.gui(menu.machineId(), "stone"), other);
        var style = layout.style;
        this.panel = style.texture(other ? "other_panel" : "stone_panel", skin(other, "panel"));
        this.atlas = style.texture(other ? "other_controls" : "stone_controls", skin(other, "controls"));
        this.flow = style.texture("flow", ResourceLocation.parse("eotp_core:textures/gui/stone/flow.png"));
        this.accent = other ? style.color("other_accent", 0x67458f) : style.color("accent", 0x486ca1);
        this.ink = style.color("text", 0x393950);
        this.muted = style.color("muted", 0x50546b);
        this.ok = style.color("ok", 0x216453);
        this.warning = style.color("warning", 0x924e2a);
        this.errorColor = style.color("error", 0x962f32);
        this.outputs = lanes.stream().map(l -> new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(l.item())))).toList();
        for (Liquid liquid : Liquid.values()) {
            var fluid = BuiltInRegistries.FLUID.get(ResourceLocation.parse(liquid.id));
            fluids.put(liquid, new FluidStack(fluid, THRESHOLD));
        }
    }

    private static Component t(String key, Object... values) {
        return Component.translatable("gui.eotp_core.stone." + key, values);
    }

    @Override protected void init() {
        super.init();
        mountPanel();
        check = addRenderableWidget(new StyledButton(leftPos + layout.check.x(), topPos + layout.check.y(), 16, 16,
            Component.translatable("gui.mmcr.controller.check_structure.button"), button -> {
                if (session.isOpen()) PacketDistributor.sendToServer(new PktControllerStructureCheckPayload(menu.controllerPos()));
                button.setFocused(false);
            }));
        check.setTooltip(Tooltip.create(Component.translatable("gui.mmcr.controller.check_structure")));
        isolate = addRenderableWidget(new IsolationToggleButton(leftPos + layout.isolate.x(), topPos + layout.isolate.y(),
            Component.translatable("mmcr.input_isolation.button"), menu.inputIsolation()::enabled, button -> {
                if (minecraft.gameMode != null && session.isOpen())
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId, menu.inputIsolation().enabled() ? 9001 : 9002);
                button.setFocused(false);
            }));
        refreshSideButtons();
    }

    private void refreshSideButtons() {
        check.setIcon(session.snapshot().formed() ? CHECKED : UNCHECKED);
        isolate.updateState(menu.inputIsolation(), true);
    }
    @Override protected void containerTick() {
        super.containerTick();
        widgets.tick();
        if (errorTicks > 0) --errorTicks;
        refreshSideButtons();
    }
    private boolean ready() {
        return session.isOpen() && session.snapshot().ready() && StoneMenu.ready(session);
    }
    private int selected() { return Math.clamp(StoneMenu.selected(session), 0, lanes.size() - 1); }
    private int amount(Liquid liquid) {
        return switch (liquid) {
            case WATER -> StoneMenu.water(session);
            case LAVA -> StoneMenu.lava(session);
            case FIRE -> StoneMenu.blazing(session);
            case AURORA -> StoneMenu.aurora(session);
        };
    }
    private int progress(int index) {
        String key = lanes.get(index).key();
        for (ControllerUiSnapshot.Lane lane : session.snapshot().lanes())
            if (index == 0 ? lane.base() : key.equals(lane.id())) return bar(lane.tick(), lane.totalTick(), 100);
        return 0;
    }

    private void send(int request) {
        if (pending || !ready()) return;
        pending = true;
        errorTicks = 0;
        session.request(StoneMenu.COMMAND, request).whenCompleteAsync((answer, ex) -> {
            pending = false;
            if (!session.isOpen()) return;
            if (ex != null || answer == null || answer.status() != UiResult.Status.SUCCESS) {
                error = answer == null ? t("failed") : answer.message().orElse(t("failed"));
                errorTicks = 60;
            }
        }, minecraft);
    }

    public List<Rect2i> sideButtons() {
        if (check == null || isolate == null) return List.of();
        var areas = new ArrayList<Rect2i>(2);
        if (check.visible) areas.add(new Rect2i(check.getX(), check.getY(), check.getWidth(), check.getHeight()));
        if (isolate.visible) areas.add(new Rect2i(isolate.getX(), isolate.getY(), isolate.getWidth(), isolate.getHeight()));
        return areas;
    }

    private boolean overSideButton(double x, double y) {
        return check != null && check.isMouseOver(x,y) || isolate != null && isolate.isMouseOver(x,y);
    }

    @Override protected boolean hasClickedOutside(double x,double y,int left,int top,int button) {
        return !overSideButton(x,y) && super.hasClickedOutside(x,y,left,top,button);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (overSideButton(x,y) && !menu.getCarried().isEmpty()) return widgets.shieldPress(button);
        return widgets.press(x, y, button, leftPos, topPos) || super.mouseClicked(x, y, button);
    }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return widgets.dragging(button) || super.mouseDragged(x, y, button, dx, dy);
    }
    @Override public boolean mouseReleased(double x, double y, int button) {
        return widgets.release(x, y, button, leftPos, topPos) || super.mouseReleased(x, y, button);
    }
    @Override public void removed() {
        if (widgets != null) widgets.close();
        super.removed();
    }

    private void write(GuiGraphics g, Component text, int x, int y, int maxWidth, int color) {
        int width = font.width(text);
        float scale = width > maxWidth ? Math.max(0.75F, (float)maxWidth / width) : 1F;
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        if (width * scale <= maxWidth + 0.01f) g.drawString(font, text, 0, 0, color, false);
        else g.drawString(font, font.substrByWidth(text, (int)(maxWidth / scale)).getString(), 0, 0, color, false);
        g.pose().popPose();
    }
    private void right(GuiGraphics g, String text, int x, int y, int color) {
        g.drawString(font, text, x - font.width(text), y, color, false);
    }

    private void overlay(GuiGraphics g, Box b, int u, int v) {
        g.blit(atlas, b.x(), b.y(), (float)u, (float)v, b.w(), b.h(), 128, 156);
    }

    private void liquid(GuiGraphics g, Liquid kind, int x, int y, int size, int level) {
        FluidStack stack = fluids.get(kind);
        if (stack.isEmpty()) return;
        var ext = IClientFluidTypeExtensions.of(stack.getFluid());
        var location = ext.getStillTexture(stack);
        if (location == null) return;
        var sprite = minecraft.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(location);
        int tint = ext.getTintColor(stack);
        RenderSystem.enableBlend();
        g.blit(x, y, 0, size, size, sprite, ((tint>>16)&255)/255f, ((tint>>8)&255)/255f, (tint&255)/255f, 1f);
        RenderSystem.disableBlend();
        if (level < THRESHOLD) g.fill(x, y, x+size, y+size-bar(level, THRESHOLD, size), 0xb5162031);
    }

    private void gauge(GuiGraphics g, LdPanel.Region r, Liquid liquid) {
        int y = r.y()+3, n = amount(liquid);
        liquid(g,liquid,r.x()+68,y,16,n);
        write(g,fluids.get(liquid).getHoverName(),r.x()+1,y-1,61,ink);
        write(g,Component.literal(n+" mB"),r.x()+1,y+10,61,n<THRESHOLD?errorColor:muted);
    }

    private record Status(Component text, int color) {}
    private Status status(Lane lane) {
        if (!ready()) return new Status(t("sync"), muted);
        if (errorTicks > 0) return new Status(error, errorColor);
        if (pending) return new Status(t("switching"), accent);
        var s = session.snapshot();
        if (!s.formed()) return new Status(t("unformed"), errorColor);
        if (!StoneMenu.enabled(session)) return new Status(t("paused"), warning);
        if (s.redstonePaused()) return new Status(t("redstone"), warning);
        if (lane.water() && amount(Liquid.WATER) < THRESHOLD) return new Status(t("missing", fluids.get(Liquid.WATER).getHoverName()), warning);
        if (amount(lane.extra()) < THRESHOLD) return new Status(t("missing", fluids.get(lane.extra()).getHoverName()), warning);
        if (StoneMenu.blocked(session)) return new Status(t("blocked"), errorColor);
        return s.active() || s.activeThreadCount() > 0 ? new Status(t("working"), ok) : new Status(t("waiting"), muted);
    }

    @Override protected void renderBg(GuiGraphics g, float partialTicks, int mouseX, int mouseY) {
        g.blit(panel, leftPos, topPos, 0f, 0f, WIDTH, HEIGHT, WIDTH, HEIGHT);
    }
    private LdPanel widgets;
    private LdPanel.Region paired, single;
    private int shown, completion;

    private static LdPanel.Region part(LdPanel.Region parent, String id, Box b, LdPanel.Paint paint) {
        return parent.add(id, b.x(), b.y(), b.w(), b.h(), paint);
    }

    private void mountPanel() {
        if (widgets != null) widgets.close();
        widgets = new LdPanel(WIDTH, HEIGHT);
        var root = widgets.root();
        int selectedInk = layout.style.color("selected", 0x212844);
        int track = 0xff000000 | layout.style.color("track", 0x9c9fb8);
        part(root, "index", layout.index, (g,r,x,y) -> {
            write(g,t("lanes"),r.x(),r.y(),60,ink);
            right(g,(shown+1)+"/"+lanes.size(),r.x()+r.width(),r.y(),accent);
        });
        for (int i=0; i<lanes.size(); i++) {
            int index = i;
            Box b = layout.rows.get(i);
            Lane option = lanes.get(i);
            var item = outputs.get(i);
            part(root, "lane_"+i, b, (g,r,x,y) -> {
                boolean chosen = index == shown;
                overlay(g,b,0,(chosen?56:0)+(r.contains(x,y)?28:0));
                g.renderItem(item,r.x()+6,r.y()+6);
                write(g,item.getHoverName(),r.x()+27,r.y()+10,54,chosen?selectedInk:muted);
                if(!chosen&&ready()&&!option.ready(amount(Liquid.WATER),amount(option.extra())))
                    g.drawString(font,"!",r.x()+86,r.y()+10,errorColor,false);
                if(chosen&&completion>0)
                    g.fill(r.x()+5,r.y()+25,r.x()+5+bar(completion,100,86),r.y()+26,0xff000000|accent);
            }).onPress(button -> {
                if (button == 0 && ready() && index != selected()) send(StoneMenu.selectButton(index));
            });
        }
        if (other) {
            part(root,"reserves",layout.reserveLabel,(g,r,x,y) -> write(g,t("reserve"),r.x(),r.y(),r.width(),muted));
            for (int i=0;i<LEVELS.length;i++) {
                var kind = LEVELS[i];
                int color = 0xff000000 | switch(kind) {
                    case WATER -> layout.style.color("water", 0x4974bd);
                    case FIRE -> layout.style.color("fire", 0xc48239);
                    case AURORA -> layout.style.color("aurora", 0x30877e);
                    case LAVA -> kind.color;
                };
                part(root,"reserve_"+i,layout.reserves.get(i),(g,r,x,y) -> {
                    int n=amount(kind);
                    liquid(g,kind,r.x()+1,r.y()+1,16,n);
                    write(g,fluids.get(kind).getHoverName(),r.x()+22,r.y()+5,44,ink);
                    right(g,""+n,r.x()+91,r.y()+5,n<THRESHOLD?errorColor:muted);
                    if(n>0)g.fill(r.x(),r.y()+21,r.x()+bar(n,THRESHOLD,90),r.y()+24,color);
                });
            }
        }
        Component title=Component.translatable(other?"machine.kubejs.otherworld_stone_generator":"machine.kubejs.stone_generator");
        part(root,"title",layout.title,(g,r,x,y) -> write(g,title,r.x(),r.y(),r.width(),ink));
        part(root,"switch",layout.toggle,(g,r,x,y) -> {
            boolean enabled=StoneMenu.enabled(session);
            overlay(g,layout.toggle,r.contains(x,y)?44:0,enabled?112:131);
            write(g,enabled?t("pause"):t("run"),r.x()+17,r.y()+6,24,ink);
        }).onPress(button -> {
            if (button == 0 && ready()) send(StoneMenu.enableButton(!StoneMenu.enabled(session)));
        });
        part(root,"flow",layout.flow,(g,r,x,y) ->
            StoneFlow.draw(g,flow,r.x()-61,r.y()-18,lanes.get(shown).water(),other,completion));
        paired = root.add("two_tanks",0,0,WIDTH,HEIGHT,null);
        part(paired,"water",layout.water,(g,r,x,y) -> gauge(g,r,Liquid.WATER)).shield();
        part(paired,"second",layout.second,(g,r,x,y) -> gauge(g,r,lanes.get(shown).extra())).shield();
        single = part(root,"one_tank",layout.single,(g,r,x,y) -> gauge(g,r,lanes.get(shown).extra())).shield();
        part(root,"product",layout.product,(g,r,x,y) -> g.renderItem(outputs.get(shown),r.x()+5,r.y()+5)).shield();
        part(root,"progress",layout.progress,(g,r,x,y) -> {
            write(g,t("output",outputs.get(shown).getHoverName()),r.x()+2,r.y()+4,61,ink);
            right(g,completion+"%",r.x()+153,r.y()+4,accent);
            g.fill(r.x()+65,r.y()+7,r.x()+122,r.y()+9,track);
            if(completion>0)g.fill(r.x()+65,r.y()+7,r.x()+65+bar(completion,100,57),r.y()+9,0xff000000|accent);
        }).shield();
        part(root,"status",layout.status,(g,r,x,y) -> {
            Status current=status(lanes.get(shown));
            write(g,current.text(),r.x()+1,r.y()+3,92,current.color());
            right(g,"20 t   0 FE",r.x()+153,r.y()+3,muted);
        });
        part(root,"inventory",layout.inventory,(g,r,x,y) ->
            write(g,Component.translatable("container.inventory"),r.x(),r.y(),r.width(),ink));
        syncPanel();
        widgets.mount(this);
    }

    private void syncPanel() {
        shown = selected();
        completion = progress(shown);
        boolean water = lanes.get(shown).water();
        paired.setVisible(water);
        single.setVisible(!water);
    }

    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        syncPanel();
        widgets.draw(g,mouseX,mouseY,minecraft.getTimer().getGameTimeDeltaPartialTick(false));
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
        super.render(g, mouseX, mouseY, partialTicks);
        renderTooltip(g,mouseX,mouseY);
        int x = mouseX-leftPos, y = mouseY-topPos;
        int index=selected();
        Lane lane=lanes.get(index);
        if(layout.product.contains(x,y)||layout.progress.contains(x,y)){
            g.renderTooltip(font,outputs.get(index),mouseX,mouseY);
            return;
        }
        if(layout.toggle.contains(x,y)){
            g.renderTooltip(font,StoneMenu.enabled(session)?t("pause_detail"):t("run"),mouseX,mouseY);
            return;
        }
        for(int i=0;i<lanes.size();i++)if(layout.rows.get(i).contains(x,y)){
            if(ready()&&i!=index&&progress(index)>0)
                g.renderComponentTooltip(font,List.of(outputs.get(i).getHoverName(),
                        t("switch_detail").copy().withStyle(ChatFormatting.GOLD)),mouseX,mouseY);
            else g.renderTooltip(font,outputs.get(i),mouseX,mouseY);
            return;
        }
        if(lane.water()&&layout.water.contains(x,y))level(g,Liquid.WATER,mouseX,mouseY);
        else if((lane.water() ? layout.second : layout.single).contains(x,y))level(g,lane.extra(),mouseX,mouseY);
        else if(other)for(int i=0;i<layout.reserves.size();i++)if(layout.reserves.get(i).contains(x,y)){
            level(g,LEVELS[i],mouseX,mouseY);
            return;
        }
    }
    private void level(GuiGraphics g,Liquid k,int x,int y){
        g.renderTooltip(font,t("level",fluids.get(k).getHoverName(),amount(k)),x,y);
    }
}
