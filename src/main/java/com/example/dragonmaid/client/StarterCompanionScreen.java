package com.example.dragonmaid.client;

import com.example.dragonmaid.starter.*;
import com.example.dragonmaid.starter.StarterSettings.Form;
import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.appearance.Appearance;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.*;
import java.util.function.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;

import static com.example.dragonmaid.starter.StarterSettings.COLOR_COUNT;
import static com.example.dragonmaid.starter.StarterSettings.RANDOM;
import static com.example.dragonmaid.starter.StarterSettings.SPECIES_COUNT;

/** World-scoped draft and lightweight non-ticking preview, not a live world or a gameplay entity. */
public final class StarterCompanionScreen extends Screen {
    private final CreateWorldScreen parent;
    public final StarterSettings draft;
    private final StarterConfig.Limits limits;
    private StarterPreviewLevel previewLevel;
    private EntityDragonBase preview;
    private ItemStack previewEgg=ItemStack.EMPTY;
    private CompoundTag previewSettings;
    private int previewSpecies=1,previewColor;
    private boolean previewDirty=true;
    private int category,page;
    private EditBox days,knowledge,name;
    private final List<Component> labels=new ArrayList<>();
    private final List<int[]> labelPositions=new ArrayList<>();
    private final List<Button> accessoryButtons=new ArrayList<>();
    private int left,right,contentWidth,previewWidth,gridY,rowHeight;
    private Button form;
    private final WardrobeControls.Camera wardrobeCamera=new WardrobeControls.Camera();
    public StarterCompanionScreen(CreateWorldScreen parent){
        super(text("title"));this.parent=parent;limits=StarterConfig.limits(true);draft=((StarterWorldOptions)parent).dragonmaid$starter().copy();draft.normalize(limits);
    }
    static Component text(String key,Object... args){return Component.translatable("starter.dragonmaid."+key,args);}
    public static boolean isPreview(net.minecraft.world.entity.Entity entity){return entity.level() instanceof StarterPreviewLevel;}
    @Override protected void init(){
        labels.clear();labelPositions.clear();accessoryButtons.clear();days=knowledge=name=null;form=null;
        int panel=Math.min(width-24,660);left=(width-panel)/2;previewWidth=Math.max(78,(int)(panel*.3));right=left+previewWidth+12;contentWidth=panel-previewWidth-12;
        gridY=91;rowHeight=Math.max(34,Math.min(58,(height-128)/3));int half=(contentWidth-10)/2;
        boolean egg=draft.isEgg();
        if(category==1 && !egg) {
            gridY=height<260?83:90;
            rowHeight=Math.min(46,Math.max(33,(height-176)/2));
        }
        addRenderableWidget(Button.builder(text("attributes"),b->{commitInputs();category=0;page=0;rebuildWidgets();}).bounds(right,32,half,20).build());
        addRenderableWidget(Button.builder(text("appearance"),b->{commitInputs();category=1;page=0;rebuildWidgets();}).bounds(right+half+10,32,half,20).build());
        addRenderableWidget(Button.builder(text(draft.enabled?"enabled":"disabled"),b->{commitInputs();draft.enabled=!draft.enabled;rebuildWidgets();}).bounds(right,61,contentWidth,20).build());
        if(category==0&&page==0){
            days=number("days",0,0,draft.days,limits.minDays(),limits.maxDays(),v->draft.days=v);
            knowledge=number("knowledge",1,0,draft.knowledge,limits.minKnowledge(),limits.maxKnowledge(),v->draft.knowledge=v);
            choice("species",0,1,()->text(draft.species==RANDOM?"random":"species."+draft.species),
                    delta->draft.species=cycleAppearance(draft.species,delta,SPECIES_COUNT));
            choice("horn",1,1,()->text(!egg&&draft.horn?"yes":"no"),delta->draft.horn=!draft.horn,!egg);
            form=choice("form",0,2,()->text(draft.form.key()),this::cycleForm);
            if(!egg)label(text("stage",StarterSettings.stage(draft.days)),1,2);
        }else if(category==0){
            label(text("accessories",draft.slots()),0,0);
            int size=22,gap=5,start=right+(contentWidth-(size+gap)*DragonAccessories.MAX_SLOTS+gap)/2;
            for(int i=0;i<DragonAccessories.MAX_SLOTS;i++){
                final int slot=i;var button=Button.builder(Component.empty(),b->{commitInputs();minecraft.setScreen(new Picker(this,slot));}).bounds(start+i*(size+gap),gridY+32,size,size).build();
                button.active=i<draft.slots();button.setTooltip(Tooltip.create(text(button.active?"choose_accessory":"locked")));accessoryButtons.add(addRenderableWidget(button));
            }
        }else{
            var gender=choice("gender",0,0,()->text(egg?"random":draft.male?"male":"female"),delta->draft.male=!draft.male,!egg);
            if(egg)gender.setTooltip(Tooltip.create(text("egg_gender")));
            choice("color",1,0,this::colorLabel,delta->draft.color=cycleAppearance(draft.color,delta,COLOR_COUNT));
            label(text("name"),0,1);name=new EditBox(font,right,gridY+rowHeight+12,contentWidth,20,text("name"));name.setMaxLength(48);
            name.setValue(egg?"":draft.name);name.setHint(egg?Component.literal("—"):text("default_name"));
            name.active=!egg;name.setEditable(!egg);name.setResponder(v->{draft.name=v;previewDirty=true;});addRenderableWidget(name);
            if(!egg) {
                if(draft.species!=RANDOM) previewSpecies=draft.species;
                if(draft.color!=RANDOM) previewColor=draft.color;
                int y=gridY+rowHeight+36;
                if(height-y>122) {
                    labels.add(WardrobeControls.text("title"));labelPositions.add(new int[]{right,y+3});y+=16;
                }
                String target=Appearance.key(previewSpecies,draft.male,StarterSettings.stage(draft.days),previewColor);
                WardrobeControls.grid(this::addRenderableWidget,right,y,contentWidth,height-31-y,target,draft.appearance,
                        (slot,id)->{
                            commitInputs();draft.appearance=draft.appearance.with(slot,id);
                            if(!wardrobeCamera.manual) wardrobeCamera.aim(slot);
                            rebuildWidgets();
                        },slot->{
                            commitInputs();rebuildPreview();
                            if(preview!=null) minecraft.setScreen(WardrobeScreen.choose(this,preview,slot,wardrobeCamera));
                        });
            }
        }
        int footer=height-28;
        if(category==1 && !egg) {
            int w=Math.min(116,previewWidth);
            addRenderableWidget(new WardrobeControls.PartButton(left+(previewWidth-w)/2,footer,w,20,
                    WardrobeControls.text("thanks"),null,b->{
                        commitInputs();
                        minecraft.setScreen(new WardrobeThanksScreen(this));
                    }));
        }
        var previous=addRenderableWidget(Button.builder(Component.literal("<"),b->{commitInputs();page--;rebuildWidgets();}).bounds(right,footer,24,20).build());previous.active=category==0&&page>0;
        var next=addRenderableWidget(Button.builder(Component.literal(">"),b->{commitInputs();page++;rebuildWidgets();}).bounds(right+76,footer,24,20).build());next.active=!egg&&category==0&&page<1;
        addRenderableWidget(Button.builder(Component.translatable("gui.done"),b->onClose()).bounds(right+contentWidth-76,footer,76,20).build());
        changed();
    }
    private void label(Component text,int column,int row){labels.add(text);labelPositions.add(new int[]{right+column*(contentWidth+10)/2,gridY+row*rowHeight});}
    private EditBox number(String key,int column,int row,int value,int min,int max,IntConsumer setter){
        int x=right+column*(contentWidth+10)/2,y=gridY+row*rowHeight,w=(contentWidth-10)/2;label(text(key),column,row);
        boolean editable=!draft.isEgg();
        EditBox box=new EditBox(font,x+21,y+12,w-42,20,text(key));box.setMaxLength(5);box.setFilter(v->v.isEmpty()||v.chars().allMatch(Character::isDigit));box.setValue(editable?Integer.toString(value):"");
        box.active=editable;box.setEditable(editable);
        if(editable)box.setTooltip(Tooltip.create(text(key.equals("days")?"days_range":"knowledge_range",min,max)));
        else box.setHint(Component.literal("—"));
        addRenderableWidget(box);
        for(int delta:new int[]{-1,1})addRenderableWidget(Button.builder(Component.literal(delta<0?"<":">"),b->{commitInputs();setter.accept(Math.max(min,Math.min(max,Integer.parseInt(box.getValue())+delta)));box.setValue(Integer.toString(key.equals("days")?draft.days:draft.knowledge));changed();}).bounds(delta<0?x:x+w-20,y+12,20,20).build()).active=editable;
        return box;
    }
    private Button choice(String key,int column,int row,Supplier<Component> value,IntConsumer setter){
        return choice(key,column,row,value,setter,true);
    }
    private Button choice(String key,int column,int row,Supplier<Component> value,IntConsumer setter,boolean selectable){
        int x=right+column*(contentWidth+10)/2,y=gridY+row*rowHeight,w=(contentWidth-10)/2;label(text(key),column,row);
        var main=addRenderableWidget(Button.builder(value.get().copy().withStyle(net.minecraft.ChatFormatting.WHITE),b->{}).bounds(x+19,y+12,w-38,20).build());main.active=false;
        for(int delta:new int[]{-1,1})addRenderableWidget(Button.builder(Component.literal(delta<0?"<":">"),b->{commitInputs();setter.accept(delta);rebuildWidgets();}).bounds(delta<0?x:x+w-18,y+12,18,20).build()).active=selectable;
        return main;
    }
    private void cycleForm(int delta){
        var forms=draft.canBeHuman()?List.of(Form.HUMANOID,Form.DRAGON,Form.EGG):List.of(Form.DRAGON,Form.EGG);
        draft.form=forms.get(Math.floorMod(forms.indexOf(draft.form)+delta,forms.size()));
    }
    private static int cycleAppearance(int current,int delta,int count){
        return Math.floorMod(current+1+delta,count+1)-1;
    }
    private Component colorLabel(){
        if(draft.color==RANDOM)return text("random");
        if(draft.species==RANDOM)return text("color_variant",draft.color+1);
        return text("color."+draft.species+"."+draft.color);
    }
    private int number(EditBox box,int fallback){try{return box==null?fallback:Integer.parseInt(box.getValue());}catch(NumberFormatException ignored){return fallback;}}
    private void commitInputs(){
        if(!draft.isEgg()){
            draft.days=limits.days(number(days,draft.days));draft.knowledge=limits.knowledge(number(knowledge,draft.knowledge));
            if(name!=null)draft.name=name.getValue();
            if(days!=null)days.setValue(Integer.toString(draft.days));if(knowledge!=null)knowledge.setValue(Integer.toString(draft.knowledge));
        }
        draft.normalize(limits);previewDirty=true;
    }
    private void changed(){
        draft.normalize(limits);previewDirty=true;
        if(form!=null){form.setMessage(text(draft.form.key()));form.setTooltip(Tooltip.create(text(draft.isEgg()?"egg_settings":draft.canBeHuman()?"human_ready":"human_requirement")));}
        if(previewLevel!=null)rebuildPreview();
    }
    private void rebuildPreview(){
        if(!previewDirty)return;
        previewDirty=false;
        if(draft.species!=RANDOM)previewSpecies=draft.species;
        if(draft.color!=RANDOM)previewColor=draft.color;
        var snapshot=draft.save();
        snapshot.putInt("Species",previewSpecies);
        snapshot.putInt("Color",previewColor);
        if(snapshot.equals(previewSettings))return;
        var appearance=StarterSettings.load(snapshot);
        if(appearance.isEgg()){
            preview=null;
            previewEgg=appearance.createEgg();
        }else{
            previewEgg=ItemStack.EMPTY;
            if(previewLevel==null)previewLevel=new StarterPreviewLevel(parent.getUiState().getSettings().worldgenRegistries().compositeAccess());
            preview=appearance.create(previewLevel,minecraft.getUser().getGameProfile().getId());preview.setNoAi(true);preview.setNoGravity(true);preview.setOnGround(true);preview.setPos(0,0,0);
            if(draft.species!=RANDOM)Collections.copy(draft.accessories,appearance.accessories);
        }
        previewSettings=snapshot;
    }
    @Override public void tick(){
        if(days!=null&&days.active){days.tick();if(!days.isFocused()&&!days.getValue().equals(Integer.toString(draft.days))){draft.days=limits.days(number(days,draft.days));days.setValue(Integer.toString(draft.days));changed();}}
        if(knowledge!=null&&knowledge.active){knowledge.tick();if(!knowledge.isFocused()&&!knowledge.getValue().equals(Integer.toString(draft.knowledge))){draft.knowledge=limits.knowledge(number(knowledge,draft.knowledge));knowledge.setValue(Integer.toString(draft.knowledge));changed();}}
        if(name!=null)name.tick();if(preview!=null)preview.tickCount++;
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers){if((key==257||key==335) && getFocused() instanceof EditBox){commitInputs();changed();setFocused(null);return true;}return super.keyPressed(key,scan,modifiers);}
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy) {
        if(category==1 && !draft.isEgg() && button==0 && wardrobeCamera.contains(x,y)) {wardrobeCamera.drag(dx,dy);return true;}
        return super.mouseDragged(x,y,button,dx,dy);
    }
    @Override public boolean mouseScrolled(double x,double y,double delta) {
        if(category==1 && !draft.isEgg() && wardrobeCamera.contains(x,y)) {wardrobeCamera.wheel(delta);return true;}
        return super.mouseScrolled(x,y,delta);
    }
    private void renderPreview(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        rebuildPreview();
        int top = 61, bottom = height - 34;
        if (bottom <= top) return;
        double centerX = left + previewWidth / 2.0;
        double centerY = (top + bottom) / 2.0;
        if (!previewEgg.isEmpty()) {
            float size = Math.min(5F, Math.min(previewWidth - 10, bottom - top - 10) / 16F);
            if (size <= 0) return;
            var pose = graphics.pose();
            pose.pushPose();
            try {
                pose.translate(centerX, centerY, 0);
                pose.scale(size, size, 1);
                graphics.renderItem(previewEgg, -8, -8);
            } finally {
                pose.popPose();
            }
            return;
        }
        if (preview == null) return;
        if (category==1) {
            wardrobeCamera.render(graphics,preview,draft.appearance,left,top,previewWidth,bottom-top,partial);
            return;
        }
        float turn = (float)Math.atan((centerX - mouseX) / 40.0);
        float pitch = (float)Math.atan((centerY - mouseY) / 40.0) * 20;
        float bodyYaw = 180 + turn * 20;
        float size;
        float pivotHeight;
        if (draft.form == Form.HUMANOID) {
            float modelScale = DragonForms.modelScale(preview);
            size = (float)Math.min((previewWidth - 12) / (2.7 * modelScale),
                    (bottom - top - 16) / (2.8 * modelScale));
            pivotHeight = 1.25F * modelScale;
        } else {
            // Leave room for the wingtips as the dragon turns.
            double bodyWidth = Math.max(preview.getBbWidth() * 2.5, preview.getRenderSize() * 1.6);
            size = (float)Math.min((previewWidth - 10) / Math.max(1, bodyWidth),
                    (bottom - top - 16) / Math.max(1, preview.getBbHeight()));
            pivotHeight = preview.getBbHeight() * 0.5F;
        }
        if (size <= 0) return;

        // Match the vanilla inventory transform. The reflection and pixel scale belong
        // to the vertex matrix only, so the model normals still face the inventory lights.
        var pose = new PoseStack();
        pose.last().pose().set(graphics.pose().last().pose());
        pose.last().normal().set(graphics.pose().last().normal());
        pose.translate(centerX, centerY, 50);
        pose.mulPoseMatrix(new Matrix4f().scaling(size, size, -size));
        pose.mulPose(Axis.ZP.rotationDegrees(180));
        pose.mulPose(Axis.XP.rotationDegrees(pitch));
        pose.translate(0, -pivotHeight, 0);
        graphics.enableScissor(left, top, left + previewWidth, bottom);
        graphics.flush();
        Lighting.setupForEntityInInventory();
        try {
            if (draft.form == Form.HUMANOID) {
                var stages = ClientRegistration.dragonRenderers.get(FemaleDragonAssets.of(preview));
                stages[FemaleDragonAssets.stageIndex(preview.getDragonStage())].renderMenuPreview(
                        preview, bodyYaw, pose, graphics.bufferSource(), LightTexture.FULL_BRIGHT, partial);
            } else {
                preview.yBodyRotO = preview.yBodyRot = bodyYaw;
                preview.yHeadRotO = preview.yHeadRot = 180 + turn * 40;
                preview.setYRot(preview.yHeadRot);
                preview.setXRot(-pitch);
                preview.xRotO = -pitch;
                // Draw the model without the world dispatcher's ground shadow or camera state.
                minecraft.getEntityRenderDispatcher().getRenderer(preview).render(
                        preview, bodyYaw, partial, pose, graphics.bufferSource(), LightTexture.FULL_BRIGHT);
            }
            graphics.flush();
        } finally {
            Lighting.setupFor3DItems();
            graphics.disableScissor();
        }
    }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial){
        renderBackground(g);g.drawCenteredString(font,title,width/2,12,0xffffff);
        renderPreview(g, mouseX, mouseY, partial);
        for(int i=0;i<labels.size();i++){int[] pos=labelPositions.get(i);Component value=labels.get(i);if(category==0&&page==0&&i==5)value=text("stage",StarterSettings.stage(draft.days));g.drawString(font,value,pos[0],pos[1],0xffffff);}
        super.render(g,mouseX,mouseY,partial);
        if(category==0&&page==0&&!draft.isEgg())for(int i=0;i<2;i++){
            int[] p=labelPositions.get(i);
            if(mouseX>=p[0]&&mouseX<p[0]+(contentWidth-10)/2&&mouseY>=p[1]-2&&mouseY<p[1]+10)
                g.renderTooltip(font,text(i==0?"days_range":"knowledge_range",i==0?limits.minDays():limits.minKnowledge(),i==0?limits.maxDays():limits.maxKnowledge()),mouseX,mouseY);
        }
        g.drawCenteredString(font,Component.literal(Integer.toString(page+1)),right+50,height-22,0xffffff);
        for(int i=0;i<accessoryButtons.size();i++){
            Button b=accessoryButtons.get(i);ItemStack stack=draft.accessories.get(i);
            if(i>=draft.slots())DragonPanel.lockedSlot(g,b.getX()+3,b.getY()+3);
            else if(!stack.isEmpty()){g.renderItem(stack,b.getX()+3,b.getY()+3);if(b.isHoveredOrFocused())g.renderTooltip(font,stack,mouseX,mouseY);}
            else g.drawCenteredString(font,Component.literal("+"),b.getX()+11,b.getY()+7,0xffbbbbbb);
        }
    }
    @Override public void onClose(){commitInputs();((StarterWorldOptions)parent).dragonmaid$starter(draft);preview=null;previewLevel=null;ClientRegistration.clearWorldState();minecraft.setScreen(parent);}

    private static final class Picker extends Screen {
        private final StarterCompanionScreen parent;private final int slot;private final List<ItemStack> items;
        private final List<Button> cells=new ArrayList<>();
        Picker(StarterCompanionScreen parent,int slot){super(text("choose_accessory"));this.parent=parent;this.slot=slot;
            items=ForgeRegistries.ITEMS.getValues().stream().filter(i->StarterSettings.isStarterAccessory(i)&&"dragonmaid".equals(ForgeRegistries.ITEMS.getKey(i).getNamespace())).map(ItemStack::new).sorted(Comparator.comparing(i->ForgeRegistries.ITEMS.getKey(i.getItem()).toString())).toList();}
        @Override protected void init(){
            cells.clear();parent.rebuildPreview();int cols=Math.max(4,Math.min(8,(width-48)/30)),start=(width-cols*30)/2;
            for(int i=0;i<items.size();i++){ItemStack stack=items.get(i);var cell=Button.builder(Component.empty(),b->{parent.draft.accessories.set(slot,stack.copy());parent.changed();minecraft.setScreen(parent);}).bounds(start+i%cols*30,48+i/cols*30,24,24).build();
                cell.active=DragonAccessories.accepts(stack,parent.preview,slot);cells.add(addRenderableWidget(cell));}
            addRenderableWidget(Button.builder(text("clear"),b->{parent.draft.accessories.set(slot,ItemStack.EMPTY);parent.changed();minecraft.setScreen(parent);}).bounds(width/2-105,height-30,100,20).build());
            addRenderableWidget(Button.builder(Component.translatable("gui.back"),b->onClose()).bounds(width/2+5,height-30,100,20).build());
        }
        @Override public void onClose(){minecraft.setScreen(parent);}
        @Override public void render(GuiGraphics g,int x,int y,float partial){renderBackground(g);g.drawCenteredString(font,title,width/2,20,0xffffff);super.render(g,x,y,partial);
            for(int i=0;i<cells.size();i++){var b=cells.get(i);g.renderItem(items.get(i),b.getX()+4,b.getY()+4);if(b.isHoveredOrFocused()){if(b.active)g.renderTooltip(font,items.get(i),x,y);else g.renderTooltip(font,items.get(i).getHoverName().copy().append("\n").append(text("accessory_unavailable")),x,y);}}
        }
    }
}
