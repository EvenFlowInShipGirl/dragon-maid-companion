package com.example.dragonmaid.starter;

import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.GrowthRules;
import com.example.dragonmaid.appearance.Appearance;
import com.example.dragonmaid.item.DragonAccessoryItem;
import com.example.dragonmaid.item.OldWorldEnderSealItem;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** One world's draft, serialized only when that world is actually created. */
public final class StarterSettings {
    public static final int RANDOM = -1;
    public static final int SPECIES_COUNT = 3;
    public static final int COLOR_COUNT = 4;

    public enum Form {
        HUMANOID("human"), DRAGON("dragon"), EGG("egg");

        private final String key;
        Form(String key){this.key=key;}
        public String key(){return key;}
    }

    public boolean enabled, horn, male;
    public Form form=Form.HUMANOID;
    public int days=75,knowledge=1,species=1,color;
    public String name="";
    public Appearance appearance = Appearance.DEFAULT;
    public final List<ItemStack> accessories=new ArrayList<>(Collections.nCopies(DragonAccessories.MAX_SLOTS,ItemStack.EMPTY));
    public static int stage(int days){return GrowthRules.stage(days);}
    public boolean canBeHuman(){return GrowthRules.canStartHumanoid(days, knowledge);}
    public boolean isEgg(){return form==Form.EGG;}
    public int slots(){return isEgg()?0:DragonAccessories.unlockedSlots(stage(days),knowledge);}
    public static boolean isStarterAccessory(Item item) {
        return item instanceof DragonAccessoryItem && !(item instanceof OldWorldEnderSealItem);
    }
    public void normalize(StarterConfig.Limits limits){
        days=limits.days(days);knowledge=limits.knowledge(knowledge);
        if(species!=RANDOM)species=Math.floorMod(species,SPECIES_COUNT);
        if(color!=RANDOM)color=Math.floorMod(color,COLOR_COUNT);
        if(form==Form.HUMANOID&&!canBeHuman())form=Form.DRAGON;
        name=name==null?"":name.strip();if(name.length()>48)name=name.substring(0,48);
        int unlocked=DragonAccessories.unlockedSlots(stage(days),knowledge);
        for(int i=unlocked;i<accessories.size();i++)accessories.set(i,ItemStack.EMPTY);
    }
    void resolveRandomAppearance(UUID companionId){
        if(species!=RANDOM&&color!=RANDOM)return;
        // A pending delivery must give the same result on the next login.
        var random=RandomSource.create(companionId.getMostSignificantBits()^companionId.getLeastSignificantBits());
        if(species==RANDOM)species=random.nextInt(SPECIES_COUNT);
        if(color==RANDOM)color=random.nextInt(COLOR_COUNT);
    }
    public StarterSettings copy(){return load(save());}
    public CompoundTag save(){
        var n=new CompoundTag();n.putBoolean("Enabled",enabled);n.putBoolean("Horn",horn);n.putBoolean("Male",male);n.putString("Form",form.key());
        n.putInt("Days",days);n.putInt("Knowledge",knowledge);n.putInt("Species",species);n.putInt("Color",color);n.putString("Name",name);
        appearance.save(n);
        var list=new ListTag();for(int i=0;i<accessories.size();i++)if(!accessories.get(i).isEmpty()){var item=accessories.get(i).save(new CompoundTag());item.putInt("Slot",i);list.add(item);}n.put("Accessories",list);return n;
    }
    public static StarterSettings load(CompoundTag n){
        var s=new StarterSettings();s.enabled=n.getBoolean("Enabled");s.horn=n.getBoolean("Horn");s.male=n.getBoolean("Male");
        s.appearance = Appearance.load(n);
        s.form=switch(n.getString("Form")){
            case "human" -> Form.HUMANOID;
            case "egg" -> Form.EGG;
            case "dragon" -> Form.DRAGON;
            default -> n.getBoolean("Humanoid")?Form.HUMANOID:Form.DRAGON;
        };
        s.days=n.getInt("Days");s.knowledge=n.getInt("Knowledge");s.species=n.getInt("Species");s.color=n.getInt("Color");s.name=n.getString("Name");
        for(var tag:n.getList("Accessories",Tag.TAG_COMPOUND)){var item=(CompoundTag)tag;int slot=item.getInt("Slot");if(slot>=0&&slot<s.accessories.size())s.accessories.set(slot,ItemStack.of(item));}return s;
    }
    public ItemStack createEgg(){
        return new ItemStack(switch(species*4+color){
            case 0 -> IafItemRegistry.DRAGONEGG_RED.get();
            case 1 -> IafItemRegistry.DRAGONEGG_GREEN.get();
            case 2 -> IafItemRegistry.DRAGONEGG_BRONZE.get();
            case 3 -> IafItemRegistry.DRAGONEGG_GRAY.get();
            case 4 -> IafItemRegistry.DRAGONEGG_BLUE.get();
            case 5 -> IafItemRegistry.DRAGONEGG_WHITE.get();
            case 6 -> IafItemRegistry.DRAGONEGG_SAPPHIRE.get();
            case 7 -> IafItemRegistry.DRAGONEGG_SILVER.get();
            case 8 -> IafItemRegistry.DRAGONEGG_ELECTRIC.get();
            case 9 -> IafItemRegistry.DRAGONEGG_AMYTHEST.get();
            case 10 -> IafItemRegistry.DRAGONEGG_COPPER.get();
            case 11 -> IafItemRegistry.DRAGONEGG_BLACK.get();
            default -> throw new IllegalStateException("Invalid starting dragon egg variant");
        });
    }
    /** Configure a real IAF entity, also used by the non-ticking menu preview. */
    public EntityDragonBase create(Level level,UUID owner){
        if(isEgg())throw new IllegalStateException("A starting dragon egg must be delivered as an item");
        EntityDragonBase d=switch(species){case 0->IafEntityRegistry.FIRE_DRAGON.get().create(level);case 1->IafEntityRegistry.ICE_DRAGON.get().create(level);default->IafEntityRegistry.LIGHTNING_DRAGON.get().create(level);};
        if(d==null)throw new IllegalStateException("Starting dragon type unavailable");
        d.setTame(true);d.setOwnerUUID(owner);d.setCustomName(name.isBlank()?Component.translatable("starter.dragonmaid.default_name"):Component.literal(name));
        d.setGender(male);d.setVariant(color);d.setAgeInDays(days);d.growDragon(0);d.setHunger(100);
        Appearance.set(d, appearance);
        var state=DragonForms.state(d);state.dragonmaid$setKnowledge(switch(knowledge){case 1->300;case 2->1000;case 3->2500;default->0;});state.dragonmaid$setKnowledgeLevel(knowledge);
        state.dragonmaid$setHumanoid(form==Form.HUMANOID&&canBeHuman());d.setCommand(2);d.setOrderedToSit(false);d.setInSittingPose(false);
        var inventory=state.dragonmaid$getAccessories();
        for(int i=0;i<accessories.size();i++){
            ItemStack item=accessories.get(i);boolean valid=i<slots()&&isStarterAccessory(item.getItem())&&DragonAccessories.accepts(item,d,i);
            if(valid){var one=item.copy();one.setCount(1);inventory.setItem(i,one);}else accessories.set(i,ItemStack.EMPTY);
        }
        DragonAccessories.refresh(d);d.setHealth(d.getMaxHealth());d.refreshDimensions();return d;
    }
}
