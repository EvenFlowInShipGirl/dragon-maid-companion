package com.example.dragonmaid.command;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.accessory.DragonHands;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.github.alexthe666.iceandfire.entity.*;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=DragonMaid.MODID)
public final class CompanionCommands {
    public record Archived(UUID uuid,String species,String name,String dimension,Vec3 position,Map<String,String> fields) {}
    public record View(UUID uuid,String species,String name,String dimension,Vec3 position,Map<String,String> fields,EntityDragonBase live) {}
    private static Function<ServerPlayer,List<Archived>> archive=player->List.of();
    private static Consumer<EntityDragonBase> changed=dragon->{};
    private static final int LIMIT=64, MAX_DAYS=Integer.MAX_VALUE/24000;
    private static final List<String> FIELDS=List.of("name","species","age","owner","hunger","health","position","uuid",
            "equipment","inventory","accessories","knowledge","state","teleport");
    private CompanionCommands() {}
    public static void archives(Function<ServerPlayer,List<Archived>> provider,Consumer<EntityDragonBase> update) {
        archive=provider;changed=update;
    }
    @SubscribeEvent public static void register(RegisterCommandsEvent event) { register(event.getDispatcher()); }
    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        var root=Commands.literal("dragonmaid").executes(c->help(c.getSource()));
        root.then(Commands.literal("help").executes(c->help(c.getSource())));
        var teleport=Commands.literal("teleport").requires(s->s.hasPermission(2));
        for(String mode:List.of("on","off","status"))teleport.then(Commands.literal(mode).executes(c->{
            var player=c.getSource().getPlayerOrException();
            if(!mode.equals("status"))CompanionTeleport.set(player,mode.equals("on"));
            c.getSource().sendSuccess(()->Component.translatable("debug.dragonmaid.teleport",CompanionTeleport.enabled(player)),false);return 1;
        }));
        root.then(teleport);
        for(String kind:List.of("age","hunger")) {
            var branch=Commands.literal(kind).requires(s->s.hasPermission(2));
            for(String action:List.of("set","add","remove")) {
                var amount=Commands.argument("amount",IntegerArgumentType.integer(0,kind.equals("age")?MAX_DAYS:100));
                amount.then(filters(kind+":"+action));branch.then(Commands.literal(action).then(amount));
            }
            root.then(branch);
        }
        root.then(Commands.literal("get").then(Commands.argument("field",StringArgumentType.string())
                .suggests((c,b)->SharedSuggestionProvider.suggest(concatFields(),b))
                .executes(c->query(c.getSource(),StringArgumentType.getString(c,"field"),"all","*","all"))
                .then(filters("get"))));
        root.then(Commands.literal("egg").requires(s->s.hasPermission(2)).then(Commands.literal("remaining")
                .then(Commands.argument("seconds",IntegerArgumentType.integer(0,86400))
                        .executes(c->EggIncubation.setNearest(c.getSource(),IntegerArgumentType.getInteger(c,"seconds"))))));
        dispatcher.register(root);
    }
    private static List<String> concatFields(){var list=new ArrayList<>(FIELDS);list.add("all");return list;}
    private static ArgumentBuilder<CommandSourceStack,?> filters(String operation) {
        return Commands.argument("species",StringArgumentType.word()).suggests((c,b)->SharedSuggestionProvider.suggest(List.of("all","fire","ice","lightning"),b))
                .then(Commands.argument("name",StringArgumentType.string()).suggests((c,b)->{
                    var p=c.getSource().getPlayer();if(p==null)return b.buildFuture();
                    var names=new ArrayList<String>();names.add("*");
                    for(var v:views(p))names.add(StringArgumentType.escapeIfRequired(v.name()));
                    return SharedSuggestionProvider.suggest(names,b);
                }).then(count(operation,false)))
                .then(Commands.literal("*").then(count(operation,true)));
    }
    private static ArgumentBuilder<CommandSourceStack,?> count(String operation,boolean wildcard) {
        return Commands.argument("count",StringArgumentType.word()).suggests((c,b)->SharedSuggestionProvider.suggest(List.of("1","2","3","all"),b))
                .executes(c->{
                    String type=StringArgumentType.getString(c,"species"),name=wildcard?"*":StringArgumentType.getString(c,"name"),count=StringArgumentType.getString(c,"count");
                    return operation.equals("get")?query(c.getSource(),StringArgumentType.getString(c,"field"),type,name,count)
                            :modify(c.getSource(),operation,IntegerArgumentType.getInteger(c,"amount"),type,name,count);
                });
    }
    private static int help(CommandSourceStack source) {
        source.sendSuccess(()->Component.translatable("debug.dragonmaid.help"),false);return 1;
    }
    public static String species(EntityDragonBase d) {
        return d instanceof EntityFireDragon?"fire":d instanceof EntityIceDragon?"ice":d instanceof EntityLightningDragon?"lightning":"other";
    }
    /** On demand only. Iterates already-loaded entities and the recall owner's existing index. */
    public static List<View> views(ServerPlayer player) {
        var result=new LinkedHashMap<UUID,View>();
        for(var a:archive.apply(player))result.put(a.uuid(),new View(a.uuid(),a.species(),a.name(),a.dimension(),a.position(),a.fields(),null));
        for(var level:player.server.getAllLevels())for(Entity entity:level.getAllEntities()) {
            if(entity instanceof EntityDragonBase d&&player.getUUID().equals(d.getOwnerUUID())&&d.isTame()
                    &&!DragonForms.state(d).dragonmaid$isExecuted()&&(d.isAlive()||HumanoidLife.isInjured(d)))
                result.put(d.getUUID(),new View(d.getUUID(),species(d),d.getName().getString(),level.dimension().location().toString(),d.position(),Map.of(),d));
        }
        return new ArrayList<>(result.values());
    }
    public static List<View> select(ServerPlayer player,String species,String name,String count,boolean editing) throws CommandSyntaxException {
        if(!List.of("all","fire","ice","lightning").contains(species))throw error("selector");
        int limit;
        try {limit=count.equals("all")?LIMIT:Integer.parseInt(count);if(limit<1||limit>LIMIT)throw new NumberFormatException();}
        catch(NumberFormatException e){throw error("count");}
        UUID identity=null;
        if(name.startsWith("uuid:")||name.matches("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}"))
            try{identity=UUID.fromString(name.startsWith("uuid:")?name.substring(5):name);}catch(IllegalArgumentException e){throw error("selector");}
        final UUID wanted=identity;
        String dimension=player.level().dimension().location().toString();
        return views(player).stream().filter(v->(!editing||v.live()!=null&&v.live().level()==player.level())
                &&(species.equals("all")||species.equals(v.species()))
                &&(wanted!=null?wanted.equals(v.uuid()):name.equals("*")||name.equals(v.name())))
                .sorted(Comparator.<View>comparingDouble(v->v.dimension().equals(dimension)?v.position().distanceToSqr(player.position()):Double.POSITIVE_INFINITY)
                        .thenComparing(v->v.uuid().toString())).limit(limit).toList();
    }
    public static int modify(CommandSourceStack source,String operation,int amount,String species,String name,String count) throws CommandSyntaxException {
        if(!source.hasPermission(2))throw error("permission");
        var player=source.getPlayerOrException();var selected=select(player,species,name,count,true);
        if(selected.isEmpty())throw error("missing");
        int done=0;
        for(var v:selected) {
            var d=v.live();String[] parts=operation.split(":");boolean age=parts[0].equals("age");
            long before=age?d.getAgeInDays():d.getHunger();
            long requested=switch(parts[1]){case "set"->amount;case "add"->before+amount;case "remove"->before-amount;default->throw error("selector");};
            int next=(int)Math.max(0,Math.min(age?MAX_DAYS:100,requested));
            if(age) {
                if(HumanoidLife.isInjured(d)&&next>before){source.sendFailure(Component.translatable("debug.dragonmaid.injured",v.name()));continue;}
                int fraction=d.getAgeInTicks()%24000;
                d.setAgeInTicks((int)Math.min(Integer.MAX_VALUE,(long)next*24000+fraction));
                ((com.example.dragonmaid.mixin.DragonCommandAccessor)d).dragonmaid$refreshCommandAttributes();
                d.refreshDimensions();d.setHealth(Math.min(d.getHealth(),d.getMaxHealth()));
            } else d.setHunger(next);
            changed.accept(d);done++;
            source.sendSuccess(()->copy(Component.literal(v.name()+" ["+v.uuid()+"] "+parts[0]+": "+before+" → "+next),v.uuid().toString()),false);
        }
        return done;
    }
    public static int query(CommandSourceStack source,String field,String species,String name,String count) throws CommandSyntaxException {
        var selected=select(source.getPlayerOrException(),species,name,count,false);
        var fields=field.equals("all")?FIELDS:List.of(field.split(","));
        if(fields.stream().anyMatch(f->!FIELDS.contains(f)))throw error("field");
        if(selected.isEmpty())throw error("missing");
        for(var v:selected) {
            var data=v.live()==null?v.fields():liveFields(v.live());
            String command="/dragonmaid get all all "+v.uuid()+" 1";
            source.sendSuccess(()->Component.literal(v.name()+" ["+v.uuid()+"]").withStyle(s->s.withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND,command))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,Component.translatable("debug.dragonmaid.uuid_hint")))),false);
            for(String key:fields){String value=data.getOrDefault(key,"? (unloaded)");
                source.sendSuccess(()->copy(Component.translatable("debug.dragonmaid.field."+key).append(": "+value),value),false);
            }
        }
        return selected.size();
    }
    public static Component copy(Component label,String value) {
        return label.copy().withStyle(s->s.withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD,value))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,Component.translatable("debug.dragonmaid.copy"))));
    }
    public static Map<String,String> liveFields(EntityDragonBase d) {
        var fields=new LinkedHashMap<String,String>();var state=DragonForms.state(d);
        fields.put("name",d.getName().getString());fields.put("species",species(d));fields.put("age",d.getAgeInDays()+" d ("+d.getAgeInTicks()+" ticks)");
        fields.put("owner",d.getOwnerUUID()+ (d.getOwner()!=null?" ("+d.getOwner().getName().getString()+")":""));
        fields.put("hunger",Integer.toString(d.getHunger()));fields.put("health",d.getHealth()+" / "+d.getMaxHealth());
        fields.put("position",d.level().dimension().location()+" "+d.getX()+" "+d.getY()+" "+d.getZ());fields.put("uuid",d.getUUID().toString());
        fields.put("equipment",contents(d.dragonInventory)+"; hands="+contents(DragonHands.inventory(d)));
        fields.put("inventory",contents(state.dragonmaid$getStorage()));fields.put("accessories",contents(state.dragonmaid$getAccessories()));
        fields.put("knowledge",state.dragonmaid$getKnowledgeLevel()+" (XP "+state.dragonmaid$getKnowledge()+")");
        fields.put("state",(DragonForms.isHumanoid(d)?"humanoid":"dragon")+", "+(HumanoidLife.isInjured(d)?"injured":"healthy")
                +", command="+d.getCommand()+", agingDisabled="+d.isAgingDisabled());
        fields.put("teleport",Boolean.toString(CompanionTeleport.allowed(d)));return fields;
    }
    private static String contents(Container container) {
        var result=new ArrayList<String>();for(int i=0;i<container.getContainerSize();i++)if(!container.getItem(i).isEmpty())
            result.add(i+"="+container.getItem(i).save(new CompoundTag()));
        return container.getContainerSize()+" slots: "+result;
    }
    public static Map<String,String> snapshotFields(CompoundTag snapshot) {
        var result=new LinkedHashMap<String,String>();if(snapshot.isEmpty())return result;
        result.put("hunger",Integer.toString(snapshot.getInt("Hunger")));result.put("health",Float.toString(snapshot.getFloat("Health")));
        var maid=snapshot.getCompound("DragonMaid");
        result.put("inventory",maid.getList("Storage",Tag.TAG_COMPOUND).toString());
        result.put("accessories",maid.getList("Accessories",Tag.TAG_COMPOUND).toString());
        result.put("equipment",snapshot.getList("Items",Tag.TAG_COMPOUND)+"; hands="+snapshot.getCompound("DragonMaidHands"));return result;
    }
    static CommandSyntaxException error(String key){return new SimpleCommandExceptionType(Component.translatable("debug.dragonmaid.error."+key)).create();}
}
