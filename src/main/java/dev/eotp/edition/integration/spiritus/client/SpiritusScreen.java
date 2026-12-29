package dev.eotp.edition.integration.spiritus.client;

import cn.howxu.mmcr.client.gui.IsolationToggleButton;
import cn.howxu.mmcr.client.gui.StyledButton;
import cn.howxu.mmcr.client.ui.UiTemplates;
import cn.howxu.mmcr.internal.menu.FactoryControllerMenu;
import cn.howxu.mmcr.internal.network.PktControllerStructureCheckPayload;
import cn.howxu.mmcr.publicapi.client.ui.ControllerUiOpenContext;
import cn.howxu.mmcr.publicapi.client.ui.ControllerUiSession;
import cn.howxu.mmcr.publicapi.event.RegisterControllerUisEvent;
import cn.howxu.mmcr.publicapi.ui.UiResult;
import dev.eotp.edition.integration.spiritus.SpiritusExtractor;
import dev.eotp.edition.integration.spiritus.SpiritusMenu;
import dev.eotp.edition.integration.spiritus.SpiritusMenu.State;
import dev.mmcrextra.api.client.ldlib2.LdPanel;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import static dev.eotp.edition.integration.spiritus.client.SpiritusLayout.*;
import static dev.eotp.edition.integration.spiritus.client.SpiritusPaint.*;

/** The only inventory belongs to the player. Even a finished product is just an icon here. */
public final class SpiritusScreen extends AbstractContainerScreen<FactoryControllerMenu> {
    public static final class Registration {
        private Registration(){}
        public static void register(RegisterControllerUisEvent event){
            if(!SpiritusMenu.available())return;
            event.register(SpiritusExtractor.MACHINE,SpiritusScreen::new);
        }
    }

    private static final ResourceLocation CHECKED=ResourceLocation.parse("mmcr:textures/gui/button/check_success.png");
    private static final ResourceLocation UNCHECKED=ResourceLocation.parse("mmcr:textures/gui/button/check.png");
    private final ControllerUiSession session;
    private final SpiritusPanel layout;
    private final ItemStack[] results=new ItemStack[32];
    private final int[] levels=new int[5];
    private StyledButton check;
    private IsolationToggleButton isolation;
    private final RunIndicator indicator=new RunIndicator();
    private boolean atlasOpen,pending;
    private int errorTicks;
    private Component error;

    private SpiritusScreen(ControllerUiOpenContext context) {
        super((FactoryControllerMenu)context.menu(),context.inventory(),context.title());
        if(!SpiritusMenu.supports(menu))throw new IllegalArgumentException("Expected Spiritus Extractor");
        imageWidth=WIDTH;
        imageHeight=HEIGHT;
        layout = new SpiritusPanel(UiTemplates.gui(menu.machineId(), "spiritus"));
        session=context.session();
        session.slots().setPlayerInventoryVisible(true);
        results[0]=ItemStack.EMPTY;
        for(int mask=1;mask<=31;mask++)results[mask]=SpiritusExtractor.result(mask);
    }

    @Override protected void init() {
        super.init();
        mountPanel();
        check=addRenderableWidget(new StyledButton(leftPos+layout.check.x(),topPos+layout.check.y(),16,16,
            Component.translatable("gui.mmcr.controller.check_structure.button"), b->{
                if(session.isOpen()) PacketDistributor.sendToServer(new PktControllerStructureCheckPayload(menu.controllerPos()));
                b.setFocused(false);
            }));
        check.setTooltip(Tooltip.create(Component.translatable("gui.mmcr.controller.check_structure")));
        isolation=addRenderableWidget(new IsolationToggleButton(leftPos+layout.isolate.x(),topPos+layout.isolate.y(),
            Component.translatable("mmcr.input_isolation.button"),menu.inputIsolation()::enabled,b->{
                if(minecraft.gameMode!=null&&session.isOpen())
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId,menu.inputIsolation().enabled()?9001:9002);
                b.setFocused(false);
            }));
        var book=addRenderableWidget(new StyledButton(leftPos+layout.atlasButton.x(),topPos+layout.atlasButton.y(),16,16,text("book_symbol"),b->{
            if(menu.getCarried().isEmpty()) atlasOpen=!atlasOpen;
            b.setFocused(false);
        }));
        book.setTooltip(Tooltip.create(text("book")));
        refresh();
    }
    Rect2i sidebar() {
        Box area = layout.sidebar;
        return new Rect2i(leftPos + area.x(), topPos + area.y(), area.w(), area.h());
    }
    private void refresh(){
        check.setIcon(session.snapshot().formed()?CHECKED:UNCHECKED);
        isolation.updateState(menu.inputIsolation(),true);
        if(ready()){
            State state=SpiritusMenu.state(session);
            indicator.observe(state.mask(),state.locked());
        }
    }
    @Override protected void containerTick(){
        super.containerTick();
        widgets.tick();
        if(errorTicks>0)errorTicks--;
        refresh();
    }
    private boolean ready(){return session.isOpen()&&session.snapshot().ready()&&SpiritusMenu.ready(session);}
    private boolean formed(){return ready()&&session.snapshot().formed();}
    private boolean canChange(State s){return formed()&&!s.locked()&&!pending&&menu.getCarried().isEmpty();}
    private boolean canToggle(State s){
        return formed()&&!pending&&!s.stopping()&&menu.getCarried().isEmpty()
            &&(s.enabled()||mayStart(session.snapshot().formed(),s.mask()));
    }
    private void send(int command) {
        if(pending || !ready())return;
        pending=true;errorTicks=0;
        session.request(SpiritusMenu.COMMAND,command).whenCompleteAsync((result,ex)->{
            pending=false;
            if(!session.isOpen())return;
            if(ex!=null||result==null||result.status()!=UiResult.Status.SUCCESS) {
                error=result==null?text("failed"):result.message().orElse(text("failed"));
                errorTicks=60;
            }
        },minecraft);
    }
    private void choose(State s,int mask) {
        if(!canChange(s)||mask<0||mask>31)return;
        atlasOpen=false;
        if(s.mask()!=mask)send(SpiritusMenu.selectButton(mask));
    }
    private void toggle(State s){
        if(canToggle(s))send(SpiritusMenu.enableButton(!s.enabled()));
    }
    @Override protected boolean hasClickedOutside(double x,double y,int left,int top,int button) {
        return !layout.sidebarHit(x-left,y-top)&&super.hasClickedOutside(x,y,left,top,button);
    }
    @Override public boolean mouseClicked(double x,double y,int button) {
        if(layout.sidebarHit(x-leftPos,y-topPos)&&!menu.getCarried().isEmpty())return widgets.shieldPress(button);
        syncBook();
        return widgets.press(x,y,button,leftPos,topPos)||super.mouseClicked(x,y,button);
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

    @Override public boolean keyPressed(int key,int scan,int mods) {
        if(atlasOpen&&key==GLFW.GLFW_KEY_ESCAPE){atlasOpen=false;return true;}
        if(!atlasOpen&&mods==0&&menu.getCarried().isEmpty()) {
            State s=SpiritusMenu.state(session);
            if(key==GLFW.GLFW_KEY_SPACE){toggle(s);return true;}
            if(hoveredSlot==null&&key>=GLFW.GLFW_KEY_1&&key<=GLFW.GLFW_KEY_5){
                choose(s,choice(s.mask(),key-GLFW.GLFW_KEY_1));return true;
            }
        }
        return super.keyPressed(key,scan,mods);
    }

    private void skin(GuiGraphics g, String name, int x, int y, int w, int h) {
        ResourceLocation texture = layout.style.texture(name, null);
        if (texture == null) sprite(g, name, x, y, w, h);
        else sprite(g, texture, x, y, w, h);
    }

    @Override protected void renderBg(GuiGraphics g,float partial,int x,int y) {
        skin(g,"panel",leftPos,topPos,WIDTH,HEIGHT);
    }
    private LdPanel widgets;
    private LdPanel.Region selectors, book;
    private State shown;
    private long frameTime;
    private boolean moving;

    private static LdPanel.Region part(LdPanel.Region parent,String id,Box b,LdPanel.Paint paint) {
        return parent.add(id,b.x(),b.y(),b.w(),b.h(),paint);
    }

    private void mountPanel() {
        if(widgets!=null)widgets.close();
        widgets=new LdPanel(WIDTH,HEIGHT);
        var root=widgets.root();
        // Protect the entire presentation area, including the icon of a completed product.
        root.add("presentation",0,0,WIDTH,INVENTORY.y(),null).shield();
        part(root,"title",layout.title,(g,r,x,y) ->
            write(g,Component.translatable("machine.kubejs.spiritus_extractor"),
                    r.x()+r.width()/2,r.y(),r.width(),layout.titleColor,0));
        selectors=root.add("selectors",0,0,WIDTH,INVENTORY.y(),null);
        for(int i=0;i<5;i++) {
            final int slot=i;
            Box b=layout.cards.get(i);
            part(selectors,"card_"+i,b,(g,r,x,y) -> {
                boolean selected=uses(shown.mask(),slot);
                cardArt(g,b,slot,selected,r.contains(x,y)&&canChange(shown),false,false,levels[slot],results[1<<slot]);
            }).onPress(button -> {
                if(button!=0)return;
                State s=SpiritusMenu.state(session);
                choose(s,choice(s.mask(),slot));
            });
        }
        // Keep the shared artwork in its own coordinate system. Move the complete set
        // of five wires and the hub with the group, independent of the result location.
        selectors.add("wires",0,0,WIDTH,INVENTORY.y(),(g,r,x,y) -> {
            if (shown.mask() == 0) return;
            g.pose().pushPose();
            g.pose().translate(layout.wireX, layout.wireY, 0);
            for (int i = 0; i < 5; i++) if (uses(shown.mask(), i))
                controllerWire(g, i, !shown.active() && levels[i] < COST, moving, frameTime);
            hub(g);
            g.pose().popPose();
        });
        part(selectors,"result",layout.result,(g,r,x,y) -> {
            int mask=shown.mask();
            if(!results[mask].isEmpty())g.renderItem(results[mask],r.x(),r.y());
            else {
                fill(g,r.x()+5,r.y()+8,7,1,0x70515c);fill(g,r.x()+8,r.y()+5,1,7,0x70515c);
                fill(g,r.x()+7,r.y()+7,3,3,0xa57379);fill(g,r.x()+8,r.y()+8,1,1,0xefd7be);
            }
        });
        part(selectors,"product",layout.product,(g,r,x,y) -> {
            int mask=shown.mask();
            int color = mask == 0 ? layout.unselected : Integer.bitCount(mask) == 1
                    ? TINT[Integer.numberOfTrailingZeros(mask)] : layout.productColor;
            write(g,product(mask,results[mask]),r.x()+1,r.y()+1,67,color,-1);
        });
        part(selectors,"progress",layout.progress,(g,r,x,y) ->
            bar(g,r.x()+1,r.y()+1,shown.mask(),progress(shown.ticks()),false));
        part(selectors,"switch",layout.toggle,(g,r,x,y) -> {
            State s=shown;
            boolean use=canToggle(s);
            String label=use?(s.enabled()?"stop":"start"):"disabled";
            skin(g,label+(use&&r.contains(x,y)?"_hover":""),r.x(),r.y(),r.width(),r.height());
            if(s.stopping()){
                fill(g,r.x()+9,r.y()+5,8,10,0x3c353c);fill(g,r.x()+10,r.y()+7,6,6,0xf0bd89);
            }
            write(g,text(s.stopping()?"finish_short":s.enabled()?"stop":"start"),r.x()+23,r.y()+6,29,
                s.stopping()?0xffd39e:!use?0xa09499:s.enabled()?0xffe3d3:0xddffe9,-1);
        }).onPress(button -> {
            if(button==0)toggle(SpiritusMenu.state(session));
        });
        book=part(root,"book",layout.book,(g,r,x,y) -> {
            fill(g,r.x(),r.y(),r.width(),r.height(),layout.bookColor);
            write(g,text("book"),r.x()+5,r.y()+4,130,layout.bookTitle,-1);
        }).onPress(button -> {
            if(button==1)atlasOpen=false;
        });
        book.add("close",layout.close.x()-layout.book.x(),layout.close.y()-layout.book.y(),layout.close.w(),layout.close.h(),(g,r,x,y) ->
            write(g,Component.literal("×"),r.x()+6,r.y()+2,10,r.contains(x,y)?0xffffff:layout.bookClose,0)
        ).onPress(button -> atlasOpen=false);
        for(int i=0;i<ORDER.length;i++){
            int mask=ORDER[i];
            Box b=layout.combinations.get(i);
            book.add("combination_"+mask,b.x()-layout.book.x(),b.y()-layout.book.y(),b.w(),b.h(),(g,r,x,y) -> {
                int c = shown.mask() == mask ? layout.selected
                        : r.contains(x,y) && canChange(shown) ? layout.hover : layout.border;
                fill(g,r.x()-1,r.y()-1,17,18,c);
                fill(g,r.x(),r.y(),16,16,layout.cell);
                g.renderItem(results[mask],r.x(),r.y());
            }).onPress(button -> {
                if(button==1)atlasOpen=false;
                else if(button==0)choose(SpiritusMenu.state(session),mask);
            });
        }
        part(root,"inventory",layout.inventory,(g,r,x,y) ->
            write(g,Component.translatable("container.inventory"),r.x(),r.y(),r.width(),layout.textColor,-1));
        part(root,"status",layout.status,(g,r,x,y) -> {
            Status current=status(shown);
            write(g,current.line,r.x()+r.width(),r.y()+1,r.width()-1,current.color,1);
        });
        syncBook();
        widgets.mount(this);
    }

    private void syncBook() {
        selectors.setVisible(!atlasOpen);
        book.setVisible(atlasOpen);
    }

    @Override protected void renderLabels(GuiGraphics g,int mouseX,int mouseY) {
        syncBook();
        shown=SpiritusMenu.state(session);
        for(int i=0;i<5;i++)levels[i]=shown.amount(i);
        frameTime=Util.getMillis();
        moving=shown.active()&&(!shown.blocked()||shown.ticks()<TICKS)&&!session.snapshot().redstonePaused()&&formed();
        widgets.draw(g,mouseX,mouseY,minecraft.getTimer().getGameTimeDeltaPartialTick(false));
    }

    private record Status(Component line,int color){}
    private Status status(State s){
        if(!ready()||pending)return new Status(text("sync"),layout.textColor);
        if(errorTicks>0)return new Status(error,layout.errorColor);
        if(!formed())return new Status(text("unformed"),layout.unformed);
        if(!s.locked())return new Status(text(s.mask()==0?"choose":indicator.halted()?"halted":"idle"),
                s.mask()==0||indicator.halted()?layout.textColor:layout.idleColor);
        if(s.blocked()&&(!s.active()||s.ticks()>=TICKS))return new Status(text(s.active()?"delivery":"full"),layout.warningColor);
        if(session.snapshot().redstonePaused())return new Status(text("redstone"),layout.warningColor);
        if(!s.active()&&s.missing()) {
            int i=firstMissing(s.mask(),levels);
            return new Status(i<0?text("waiting"):text("missing",type(i)),layout.errorColor);
        }
        if(!s.active())return new Status(text("waiting"),layout.textColor);
        return new Status(text(s.stopping()?"finishing":"active",percent(s.ticks())+"%"),s.stopping()?layout.finishing:layout.activeColor);
    }
    @Override public void render(GuiGraphics g,int x,int y,float partial) {
        super.render(g,x,y,partial);
        renderTooltip(g,x,y);
        State state=SpiritusMenu.state(session);
        if(!atlasOpen && state.mask()!=0 && (layout.result.has(x-leftPos,y-topPos)||layout.product.has(x-leftPos,y-topPos))){
            g.renderTooltip(font,results[state.mask()],x,y);
            return;
        }
        var lines=tooltip(x-leftPos,y-topPos,state);
        if(!lines.isEmpty())g.renderComponentTooltip(font,lines,x,y);
    }
    private List<Component> details(int mask,State s){
        if(mask==0)return List.of(text("choose"));
        List<Component> out=new ArrayList<>();
        out.add(product(mask,results[mask]));
        if(!canChange(s))out.add(text("locked").withStyle(ChatFormatting.GOLD));
        for(int i=0;i<5;i++)if(uses(mask,i))out.add(text("amount",type(i),COST).withColor(TINT[i]));
        return out;
    }
    private List<Component> tooltip(int x,int y,State s) {
        if (atlasOpen && !layout.status.has(x,y)) {
            int choice = layout.book.has(x,y) ? layout.combinationAt(x,y) : 0;
            return choice == 0 ? List.of() : details(choice,s);
        }
        int i=layout.cardAt(x,y);
        if(i>=0)return List.of(text("single",type(i)).withColor(TINT[i]),text("balance",s.amount(i)),text("use",COST));
        if(layout.result.has(x,y)||layout.product.has(x,y))return List.of(text("choose"));
        if(layout.toggle.has(x,y)){
            if(s.stopping())return List.of(text("finish_tip"));
            if(s.enabled())return List.of(text("stop_tip"),text(s.active()?"finish_tip":"instant"));
            if(!formed()||s.mask()==0)return List.of(text(formed()?"choose":"unformed"));
            return List.of(text("start_tip"));
        }
        if(layout.status.has(x,y)||layout.progress.has(x,y)){
            List<Component> lines=new ArrayList<>();
            lines.add(status(s).line);
            lines.add(text("elapsed",Math.clamp(s.ticks(),0,TICKS),TICKS));
            if(s.blocked())lines.add(text("free_bus").withStyle(ChatFormatting.GOLD));
            if(!s.active())for(int n=0;n<5;n++)if(uses(s.mask(),n)&&s.amount(n)<COST)
                lines.add(text("need_more",type(n),COST-s.amount(n)).withColor(TINT[n]));
            return lines;
        }
        return List.of();
    }
}
