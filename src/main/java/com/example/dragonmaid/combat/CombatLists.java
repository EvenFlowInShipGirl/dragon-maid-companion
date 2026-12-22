package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.compat.CompanionRelations;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** One override per registry name. Keep unknown IDs on disk across modpack changes. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class CombatLists {
    public enum Rule { DEFAULT, ATTACK, COUNTER, NEVER }
    public interface Holder { CombatLists dragonmaid$combatLists(); }
    private final Map<ResourceLocation, Rule> entries = new HashMap<>();
    private boolean exclusive;

    public static CombatLists of(EntityDragonBase dragon) {
        return ((Holder) dragon).dragonmaid$combatLists();
    }

    public static boolean selectable(EntityType<?> type) {
        return type != null && type != EntityType.PLAYER && type != EntityType.ARMOR_STAND
                && type != com.example.dragonmaid.entity.ModEntities.BUCKTHORN_BAIT.get()
                && DefaultAttributes.hasSupplier(type);
    }

    public Map<ResourceLocation, Rule> entries() { return Collections.unmodifiableMap(entries); }
    public boolean exclusive() { return exclusive; }
    public void exclusive(boolean value) { exclusive = value; }
    public void set(ResourceLocation id, Rule rule) {
        if (rule == Rule.DEFAULT) entries.remove(id);
        else entries.put(id, rule);
    }
    public Rule rule(LivingEntity target) {
        if (entries.isEmpty()) return Rule.DEFAULT;
        return entries.getOrDefault(ForgeRegistries.ENTITY_TYPES.getKey(target.getType()), Rule.DEFAULT);
    }

    public void save(CompoundTag state) {
        if (exclusive) state.putBoolean("OnlyListed", true);
        if (!entries.isEmpty()) {
            CompoundTag data = new CompoundTag();
            entries.forEach((id, rule) -> data.putString(id.toString(), rule.name()));
            state.put("CombatLists", data);
        }
    }
    public void load(CompoundTag state) {
        entries.clear();
        exclusive = state.getBoolean("OnlyListed");
        CompoundTag data = state.getCompound("CombatLists");
        for (String key : data.getAllKeys()) {
            ResourceLocation id = ResourceLocation.tryParse(key);
            if (id == null) continue;
            for (Rule rule : Rule.values()) if (rule.name().equals(data.getString(key))) set(id, rule);
        }
    }

    /** IAF has its own goal selector, including wild prey and owner retaliation goals. */
    public static boolean rejects(EntityDragonBase dragon, LivingEntity target) {
        if (target == null || !dragon.isTame() || dragon.level().isClientSide) return false;
        CombatLists list = of(dragon);
        return (list.exclusive || list.rule(target) != Rule.DEFAULT) && !HumanoidTargetGoal.isEnemy(dragon, target);
    }

    /** A forbidden bystander also stays safe from rider-directed fire and in-flight hits. */
    public static boolean protectedFrom(EntityDragonBase dragon, LivingEntity target) {
        return dragon.isTame() && (of(dragon).rule(target) == Rule.NEVER || CompanionRelations.isAlly(dragon, target));
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void protect(LivingAttackEvent event) {
        if (event.getEntity().level().isClientSide) return;
        EntityDragonBase dragon = CompanionDamage.creditedDragon(event.getSource());
        if (dragon != null && event.getEntity() != dragon && protectedFrom(dragon, event.getEntity()))
            event.setCanceled(true);
    }
}
