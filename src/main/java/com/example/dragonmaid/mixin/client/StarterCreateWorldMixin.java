package com.example.dragonmaid.mixin.client;

import com.example.dragonmaid.client.*;
import com.example.dragonmaid.starter.*;
import java.util.Optional;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.tabs.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(CreateWorldScreen.class)
public abstract class StarterCreateWorldMixin extends Screen implements StarterWorldOptions {
    @Shadow @Final private TabManager tabManager;
    @Shadow public abstract void repositionElements();
    @Unique private StarterSettings dragonmaid$starterSettings;
    @Unique private Button dragonmaid$entry;
    @Unique private int dragonmaid$entryX=Integer.MIN_VALUE,dragonmaid$entryY,dragonmaid$entryWidth;
    protected StarterCreateWorldMixin(Component title){super(title);}
    @Override public StarterSettings dragonmaid$starter(){
        if(dragonmaid$starterSettings==null){dragonmaid$starterSettings=new StarterSettings();dragonmaid$starterSettings.normalize(StarterConfig.limits(true));}
        return dragonmaid$starterSettings;
    }
    @Override public void dragonmaid$starter(StarterSettings settings){dragonmaid$starterSettings=settings.copy();}
    @Override public Button dragonmaid$starterEntry(){return dragonmaid$entry;}
    @Inject(method="init",at=@At("TAIL"))
    private void dragonmaid$appendEntry(CallbackInfo ci){
        dragonmaid$entry=null;
        if(!StarterConfig.showEntry())return;
        if(!(tabManager.getCurrentTab() instanceof GridLayoutTab tab))return;
        var grid=((StarterTabAccessor)tab).dragonmaid$layout();int row=0;
        for(Object cell:((StarterGridAccessor)grid).dragonmaid$occupiedCells())row=Math.max(row,((StarterGridCellInvoker)cell).dragonmaid$lastRow()+1);
        var entry=Button.builder(Component.translatable("starter.dragonmaid.entry"),b->minecraft.setScreen(new StarterCompanionScreen((CreateWorldScreen)(Object)this)))
                .width(210).build();dragonmaid$entry=entry;dragonmaid$entryX=Integer.MIN_VALUE;grid.addChild(entry,row,0);addRenderableWidget(entry);repositionElements();
    }
    @Unique private boolean dragonmaid$free(int x,int y,int w){
        if(x<4||x+w>width-4||y<34||y+20>height-40)return false;
        for(var child:children())if(child instanceof AbstractWidget widget&&widget!=dragonmaid$entry&&widget.visible
                &&x<widget.getX()+widget.getWidth()&&x+w>widget.getX()&&y<widget.getY()+widget.getHeight()&&y+20>widget.getY())return false;
        return true;
    }
    /** Check once after all Init events, and again only if tab layout or window size moved this entry. */
    @Inject(method="render",at=@At("HEAD"))
    private void dragonmaid$avoidExternalButtons(net.minecraft.client.gui.GuiGraphics graphics,int mouseX,int mouseY,float partial,CallbackInfo ci){
        var entry=dragonmaid$entry;if(entry==null||!children().contains(entry))return;
        if(entry.getX()==dragonmaid$entryX&&entry.getY()==dragonmaid$entryY&&entry.getWidth()==dragonmaid$entryWidth)return;
        if(!dragonmaid$free(entry.getX(),entry.getY(),entry.getWidth())){
            boolean placed=false;
            for(int w:new int[]{210,24}){
                for(int y=34;y<=height-60&&!placed;y+=2)for(int x:new int[]{(width-w)/2,4,width-w-4})if(dragonmaid$free(x,y,w)){
                    entry.setWidth(w);entry.setX(x);entry.setY(y);entry.setMessage(w==24?Component.literal("DM"):Component.translatable("starter.dragonmaid.entry"));
                    entry.setTooltip(Tooltip.create(Component.translatable("starter.dragonmaid.entry")));placed=true;break;
                }
                if(placed)break;
            }
        }
        dragonmaid$entryX=entry.getX();dragonmaid$entryY=entry.getY();dragonmaid$entryWidth=entry.getWidth();
    }
    @Inject(method="createNewWorldDirectory",at=@At("RETURN"),cancellable=true)
    private void dragonmaid$saveStarter(CallbackInfoReturnable<Optional<LevelStorageSource.LevelStorageAccess>> cir){
        var access=cir.getReturnValue();if(access.isEmpty()||!StarterConfig.showEntry())return;
        try{var settings=dragonmaid$starter().copy();settings.normalize(StarterConfig.limits(true));StarterWorldData.writeNewWorld(access.get().getLevelPath(LevelResource.ROOT),settings,minecraft.getUser().getGameProfile().getId());}
        catch(java.io.IOException failure){throw new IllegalStateException("Could not save starting companion options",failure);}
    }
}
