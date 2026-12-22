package com.example.dragonmaid.client;

import com.example.dragonmaid.appearance.Appearance;
import com.example.dragonmaid.appearance.Appearance.Slot;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

final class WardrobeControls {
    private WardrobeControls() {}
    static Component text(String key,Object... args) { return Component.translatable("wardrobe.dragonmaid."+key,args); }
    static ResourceLocation icon(String key) { return new ResourceLocation("dragonmaid","textures/gui/wardrobe/"+key+".png"); }
    static Component caption(Slot slot,int index) { return text(slot.key()).copy().append(" "+(index+1)); }
    static Component caption(Slot slot,int index,String id,String target,int gridWidth) {
        var style=Appearance.style(id);
        if(style!=null && style.label()!=null) return text(style.label());
        var part=Appearance.variant(id,target);
        if(part==null || part.sheetLabel()==null) return caption(slot,index);
        var label=text(part.sheetLabel());
        if(gridWidth==0) return label;
        var title=text(slot.key()).copy().append(" · ").append(label);
        // The compact starter grid already shows the part icon.
        return Minecraft.getInstance().font.width(title)>gridWidth-20 ? label : title;
    }
    static int index(List<String> options,String id) { return Math.max(0,options.indexOf(id)); }

    static int grid(Consumer<Button> add,int x,int y,int width,int available,String target,Appearance look,
                     BiConsumer<Slot,String> change,Consumer<Slot> detail) {
        int cols=width>=398?4:width>=263 || available<76?3:2;
        int rows=(8+cols-1)/cols;
        int stepY=Math.min(28,available/rows);
        int gap=width<270?3:8;
        int stepX=(width+gap)/cols;
        int w=stepX-gap, h=Math.min(20,stepY-2);
        int arrow=Mth.clamp(w/6,10,17);
        for(Slot slot:Slot.values()) {
            int i=slot.ordinal(), left=x+(i%cols)*stepX, top=y+(i/cols)*stepY;
            var choices=Appearance.options(slot,target);
            int current=index(choices,look.id(slot));
            for(int delta:new int[]{-1,1}) {
                var btn=new PartButton(left+(delta<0?0:w-arrow),top,arrow,h,Component.literal(delta<0?"‹":"›"),null,
                        b -> change.accept(slot,choices.get(Math.floorMod(current+delta,choices.size()))));
                btn.active=choices.size()>1;
                add.accept(btn);
            }
            int centerWidth=w-2*arrow-2;
            var title=caption(slot,current,choices.get(current),target,centerWidth);
            add.accept(new PartButton(left+arrow+1,top,centerWidth,h,title,slot,
                    b -> detail.accept(slot)) {
                @Override public boolean keyPressed(int key,int scan,int mods) {
                    if((key==262 || key==263) && choices.size()>1) {
                        change.accept(slot,choices.get(Math.floorMod(current+(key==262?1:-1),choices.size())));
                        return true;
                    }
                    return super.keyPressed(key,scan,mods);
                }
            });
        }
        int start=(7%cols)*stepX;
        var workshop=new PartButton(x+start,y+7/cols*stepY,width-start,h,
                text(width-start<120?"workshop_short":"workshop"),null,b -> {});
        workshop.active=false;
        add.accept(workshop);
        return y+(rows-1)*stepY+h;
    }
    static class PartButton extends Button {
        final ResourceLocation image;
        PartButton(int x,int y,int w,int h,Component title,Slot slot,OnPress press) {
            super(x,y,w,h,title,press,DEFAULT_NARRATION);
            image=slot==null?null:icon(slot.key());
        }
        protected void drawFrame(GuiGraphics g) {
            int x=getX(),y=getY(),w=getWidth(),h=getHeight();
            boolean hot=active && isHoveredOrFocused();
            g.fill(x,y,x+w,y+h,hot?0xffeeeeff:0xff101010);
            g.fill(x+1,y+1,x+w-1,y+h-1,active?0xff898989:0xff545454);
            g.fill(x+2,y+2,x+w-1,y+h-1,hot?0xff747998:active?0xff626262:0xff3a3836);
        }
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial) {
            drawFrame(g);
            var font=Minecraft.getInstance().font;
            int x=getX(),y=getY(),w=getWidth(),h=getHeight();
            int icon=image==null || w<46?0:Math.min(h-3,14);
            int offset=icon==0?0:icon+2;
            int total=Math.min(w-4,font.width(getMessage())+offset);
            if(icon>0) g.blit(image,x+(w-total)/2,y+(h-icon)/2,icon,icon,0,0,16,16,16,16);
            DragonPanel.centered(g,font,getMessage(),x+(w+offset)/2,y+(h-8)/2,w-offset-4,active?0xffffff:0xaaaaaa);
        }
    }

    static final class Camera {
        float yaw=180, pitch=0, zoom=1, focus=1.25f;
        boolean manual;
        private int x,y,w,h;
        boolean contains(double mx,double my) { return mx>=x && mx<x+w && my>=y && my<y+h; }
        void aim(Slot slot) {
            manual=false;
            yaw=slot==Slot.WING?0:slot==Slot.TAIL?38:slot==Slot.CHEST?125:180;
            pitch=0;
            zoom=slot==Slot.FACE || slot==Slot.HAIR?1.8f:slot==Slot.CHEST?1.45f:1;
            focus=slot==Slot.CHEST?1.38f:zoom>1?1.78f:1.25f;
        }
        void drag(double dx,double dy) {
            manual=true; yaw+=dx*1.5f; pitch=Mth.clamp(pitch+(float)dy,-45,45);
        }
        void wheel(double step) { manual=true; zoom=Mth.clamp(zoom+(float)step*.13f,.55f,2.6f); }
        void render(GuiGraphics g,EntityDragonBase dragon,Appearance look,int x,int y,int width,int height,float partial) {
            this.x=x;this.y=y;w=width;h=height;
            if(w<12 || h<20 || dragon==null) return;
            var renderers=ClientRegistration.dragonRenderers.get(FemaleDragonAssets.of(dragon));
            if(renderers==null) return;
            float scale=DragonForms.modelScale(dragon);
            float size=zoom*Math.min((w-10)/(2.7F*scale),(h-12)/(2.8F*scale));
            var pose=new PoseStack();
            pose.last().pose().set(g.pose().last().pose());
            pose.last().normal().set(g.pose().last().normal());
            pose.translate(x+w/2.0,y+h/2.0,50);
            pose.mulPoseMatrix(new Matrix4f().scaling(size,size,-size));
            pose.mulPose(Axis.ZP.rotationDegrees(180));
            pose.mulPose(Axis.XP.rotationDegrees(pitch));
            pose.translate(0,-focus*scale,0);
            g.enableScissor(x,y,x+w,y+h);
            g.flush();
            Lighting.setupForEntityInInventory();
            try {
                renderers[FemaleDragonAssets.stageIndex(dragon.getDragonStage())].renderFitting(
                        dragon,look,yaw,pose,g.bufferSource(),LightTexture.FULL_BRIGHT,partial);
                g.flush();
            } finally { Lighting.setupFor3DItems(); g.disableScissor(); }
        }
    }
}
