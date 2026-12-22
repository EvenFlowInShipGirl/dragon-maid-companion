package com.example.dragonmaid.client;

import com.example.dragonmaid.appearance.Appearance;
import com.example.dragonmaid.appearance.Appearance.Slot;
import com.example.dragonmaid.network.DragonNetwork;
import com.example.dragonmaid.network.WardrobeMessages;
import com.example.dragonmaid.network.WardrobeMessages.Mode;
import com.example.dragonmaid.network.WardrobeMessages.View;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import static com.example.dragonmaid.client.WardrobeControls.*;

/** The starter opens just the part picker. In-world edits are drafts until acknowledged. */
public final class WardrobeScreen extends Screen {
    private enum Prompt { DISCARD, LAST_USE }
    private final StarterCompanionScreen parent;
    private final EntityDragonBase dragon;
    private final String target;
    private final Camera camera;
    private final ResourceLocation wings,trim,gem;
    private Appearance baseline,draft,beforeDetail;
    private Slot detail;
    private int left,right,area,view,footer,uses;
    private UUID token;
    private Prompt prompt;
    private boolean pending;
    private int waiting,flash,detailTop;

    private WardrobeScreen(StarterCompanionScreen parent,EntityDragonBase dragon,Appearance look,Camera camera) {
        super(text("title"));
        this.parent=parent;
        this.dragon=dragon;
        this.target=Appearance.key(dragon);
        this.camera=camera;
        baseline=draft=look;
        String species=FemaleDragonAssets.of(dragon).species;
        wings=icon(species+"_wings");trim=icon(species+"_trim");gem=icon(species+"_gem");
    }
    static WardrobeScreen choose(StarterCompanionScreen parent,EntityDragonBase dragon,Slot slot,Camera camera) {
        var screen=new WardrobeScreen(parent,dragon,parent.draft.appearance,camera);
        screen.enter(slot);
        return screen;
    }
    public static void receive(View message) {
        var mc=Minecraft.getInstance();
        var current=mc.screen instanceof WardrobeScreen screen?screen:null;
        if(message.mode()==Mode.REJECTED) {
            if(current!=null && message.token().equals(current.token)) current.reject();
            return;
        }
        if(mc.level==null || !(mc.level.getEntity(message.id()) instanceof EntityDragonBase dragon)
                || !dragon.getUUID().equals(message.dragon())) return;
        Appearance.set(dragon,message.look());
        if(message.mode()==Mode.SYNC) return;
        if(message.mode()==Mode.OPEN) {
            if (mc.screen!=null && !(mc.screen instanceof WardrobeScreen)) return;
            var editor=new WardrobeScreen(null,dragon,message.look(),new Camera());
            editor.token=message.token();editor.uses=message.remaining();
            mc.setScreen(editor);
        } else if(current!=null && current.dragon==dragon && current.pending) {
            current.baseline=current.draft=message.look();
            current.pending=false;
            current.token=message.token();current.uses=message.remaining();
            current.flash=10;
            if(current.uses<=0) mc.setScreen(null);
            else current.rebuildWidgets();
        }
    }
    private void reject() {
        if(minecraft.player!=null) minecraft.player.displayClientMessage(text("failed"),true);
        minecraft.setScreen(null);
    }
    private boolean changed() { return draft.permittedChange(baseline,target); }
    private void enter(Slot slot) {
        detail=slot;
        beforeDetail=draft;
        if(!camera.manual) camera.aim(detail);
        if(minecraft!=null) rebuildWidgets();
    }
    private void select(Slot slot,String id) {
        draft=draft.with(slot,id);
        if(!camera.manual) camera.aim(slot);
        rebuildWidgets();
    }
    private void exitDetail(boolean keep) {
        if(!keep) draft=beforeDetail;
        if(!camera.manual) camera.aim(null);
        if(parent!=null) {
            if(keep) parent.draft.appearance=draft;
            minecraft.setScreen(parent);
        } else {
            detail=null;
            rebuildWidgets();
        }
    }
    private void send() {
        if(pending || !changed() || uses<=0) return;
        prompt=null; pending=true;waiting=0;
        rebuildWidgets();
        DragonNetwork.CHANNEL.sendToServer(new WardrobeMessages.Apply(token,draft));
    }
    @Override public void onClose() {
        if(pending) return;
        if(prompt!=null) {prompt=null;rebuildWidgets();return;}
        if(detail!=null ? !draft.equals(beforeDetail) : changed()) {
            prompt=Prompt.DISCARD;
            rebuildWidgets();
        } else if(detail!=null) exitDetail(false);
        else super.onClose();
    }
    @Override public boolean isPauseScreen() { return parent!=null; }
    @Override public void tick() {
        if(flash>0) flash--;
        if(parent!=null) {dragon.tickCount++;return;}
        if(dragon.isRemoved() || !dragon.isAlive() || minecraft.level!=dragon.level() || minecraft.player==null
                || !minecraft.player.isAlive() || (pending && ++waiting>100) || !target.equals(Appearance.key(dragon)))
            reject();
    }
    private Button button(int x,int y,int w,Component label,Runnable action) {
        return addRenderableWidget(new PartButton(x,y,w,20,label,null,b -> action.run()));
    }
    @Override protected void init() {
        int panel=Math.min(width-20,640);
        left=(width-panel)/2;
        view=Math.max(86,panel*35/100);
        right=left+view+12;
        area=panel-view-12;
        footer=height-34;
        if(pending) return;
        if(prompt!=null) {
            int mid=width/2, y=height/2+15;
            setInitialFocus(button(mid-130,y,127,text("continue"),this::onClose));
            button(mid+3,y,127,text(prompt==Prompt.LAST_USE?"confirm":"discard"),() -> {
                if(prompt==Prompt.LAST_USE) send();
                else {
                    prompt=null;
                    if(detail!=null) exitDetail(false);
                    else minecraft.setScreen(null);
                }
            });
            return;
        }
        if(detail!=null) {
            var choices=Appearance.options(detail,target);
            int half=(area-5)/2, columns=choices.size()>3?2:1;
            int cell=columns==2?half:area, rows=(choices.size()+columns-1)/columns;
            detailTop=58+Math.max(0,(footer-20-58-31*rows)/2);
            for(int i=0;i<choices.size();i++) {
                String id=choices.get(i);
                var name=id.isEmpty()?null:Appearance.style(id).author();
                var author=name==null?text("author_default"):text("author",name);
                var label=detail==Slot.WING || detail==Slot.CHEST
                        ? text(id.isEmpty()?"default_"+detail.key():id.substring(id.indexOf(':')+1))
                        : caption(detail,i,id,target,0);
                var btn=addRenderableWidget(new PartButton(right+(i%columns)*(cell+5),detailTop+31*(i/columns),cell,28,label.copy().append(" · ").append(author),
                        null,b -> select(detail,id)) {
                    @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial) {
                        drawFrame(g);
                        int mid=getX()+getWidth()/2;
                        DragonPanel.centered(g,font,label,mid,getY()+5,cell-8,active?0xffffff:0xfff0cf88);
                        g.pose().pushPose();
                        g.pose().translate(mid,getY()+16,0);
                        g.pose().scale(.85f,.85f,1);
                        DragonPanel.centered(g,font,author,0,0,cell-8,0xffe3e3e3);
                        g.pose().popPose();
                    }
                });
                btn.active=i!=index(choices,draft.id(detail));
            }
            button(right,footer,half,text("back"),this::onClose);
            button(right+half+5,footer,half,text("choose"),() -> exitDetail(true));
            button(left,footer,view,text("focus"),() -> camera.aim(detail));
        } else {
            int y=gridTop();
            int bottom=grid(this::addRenderableWidget,right,y,area,footer-y-38,target,draft,this::select,this::enter);
            int creditsWidth=Math.min(area,116);
            button(right+(area-creditsWidth)/2,bottom+5,creditsWidth,text("thanks"),
                    () -> minecraft.setScreen(new WardrobeThanksScreen(this)));
            int third=(area-8)/3;
            button(right,footer,third,text("reset"),() -> {draft=Appearance.DEFAULT;rebuildWidgets();})
                    .active=!draft.resolved(target).parts().isEmpty();
            button(right+third+4,footer,third,text("back"),this::onClose);
            button(right+2*third+8,footer,third,text("apply"),() -> {
                if(uses==1) {prompt=Prompt.LAST_USE;rebuildWidgets();}
                else send();
            }).active=changed();
        }
    }
    private int gridTop() { return Math.max(60,height/2-(area<263?56:42)); }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy) {
        if(prompt==null && button==0 && camera.contains(x,y)) { camera.drag(dx,dy); return true; }
        return super.mouseDragged(x,y,button,dx,dy);
    }
    @Override public boolean mouseScrolled(double x,double y,double delta) {
        if(prompt==null && camera.contains(x,y)) {camera.wheel(delta);return true;}
        return super.mouseScrolled(x,y,delta);
    }
    private void line(GuiGraphics g,int center,int y,int length) {
        g.fill(left,y,center-length,y+1,0xff928061);
        g.fill(center+length,y,width-left,y+1,0xff928061);
    }
    private Component identity() {
        int species=Appearance.species(dragon);
        return StarterCompanionScreen.text("color."+species+"."+dragon.getVariant()).copy().append(" ")
                .append(StarterCompanionScreen.text("species."+species)).append(" · ")
                .append(StarterCompanionScreen.text(dragon.isMale()?"male":"female")).append(" · ")
                .append(StarterCompanionScreen.text("stage",dragon.getDragonStage()));
    }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial) {
        if(parent!=null) renderBackground(g);
        else g.fill(0,0,width,height,0xe519181b);
        int mid=width/2, gap=font.width(title)/2+8, bottom=footer-20;
        line(g,mid,21,gap+33);
        g.drawCenteredString(font,title,mid,17,0xffffff);
        g.blit(wings,mid-gap-28,13,0,0,28,15,28,15);
        g.blit(wings,mid+gap,13,28,15,28,0,-28,15,28,15);
        line(g,mid,footer-10,21);
        g.blit(trim,mid-15,footer-15,0,0,31,11,31,11);
        g.fill(left-1,37,left+view+1,bottom+1,flash>0?0xffffdd88:0xff82776a);
        g.fill(left,38,left+view,bottom,0xff171b20);
        boolean compare=hasShiftDown() && prompt==null;
        camera.render(g,dragon,compare?baseline:draft,left,38,view,bottom-52,partial);
        g.fill(left,bottom-14,left+view,bottom,0xff171b20);
        DragonPanel.centered(g,font,text(compare?"original":"compare"),left+view/2,bottom-10,view-4,0xd4d4d4);
        int labelY=detail==null?gridTop()-19:detailTop-18;
        DragonPanel.centered(g,font,identity(),right+area/2,labelY,area,0xffdfaa);
        if(detail==null) {
            int next=changed()?uses-1:uses;
            DragonPanel.centered(g,font,changed()?text("cost",uses,next):text("uses",uses),
                    left+view/2,footer-1,view,0xffdfaa);
            for(int i=0;i<3;i++) {
                int u=left+view/2-20+14*i;
                if(i>=uses) g.setColor(.32f,.32f,.32f,1);
                g.blit(gem,u,footer+10,0,0,11,11,11,11);
                g.setColor(1,1,1,1);
            }
        }
        if(prompt!=null || pending) {
            g.fill(0,0,width,height,0xc0000000);
            DragonPanel.centered(g,font,text(pending?"waiting":prompt==Prompt.LAST_USE?"last":"question"),mid,height/2-27,width-20,0xffffff);
            var list=Component.empty();
            Appearance original=detail==null?baseline:beforeDetail;
            for(var slot:Slot.values()) if(!draft.id(slot).equals(original.id(slot))) {
                if(!list.getSiblings().isEmpty()) list.append(" · ");
                list.append(text(slot.key()));
            }
            DragonPanel.centered(g,font,list,mid,height/2-6,width-24,0xffdc96);
        }
        super.render(g,mouseX,mouseY,partial);
    }
}
