package com.example.dragonmaid.accessory;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.example.dragonmaid.data.InjuryRecovery;
import com.example.dragonmaid.item.AncestralBoneSealItem;
import com.example.dragonmaid.item.DragonAccessoryItem;
import com.example.dragonmaid.item.LivingMemorySealItem;
import com.example.dragonmaid.item.OldWorldEnderSealItem;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Objects;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

public final class DragonAccessories {
    private record AdapterEntry(ResourceLocation id, DragonAccessoryAdapter adapter) {}
    private static final CopyOnWriteArrayList<AdapterEntry> ADAPTERS = new CopyOnWriteArrayList<>();
    private static final UUID ARMOR_ID = UUID.fromString("ad50241b-983f-4b85-9134-e89459abe1e0");
    private static final UUID ARMOR_TOUGHNESS_ID = UUID.fromString("ecdd60cc-e743-4b1e-8eac-33cddf1d58f3");
    public static final int REGENERATION_INTERVAL = 50;
    public static final int MAX_SLOTS = 5;

    private DragonAccessories() {}

    /** Register once during mod setup. No third-party adapters are enabled by this mod itself. */
    public static synchronized void registerAdapter(ResourceLocation id, DragonAccessoryAdapter adapter) {
        Objects.requireNonNull(id);
        Objects.requireNonNull(adapter);
        if (ADAPTERS.stream().anyMatch(entry -> entry.id().equals(id))) {
            throw new IllegalArgumentException("Duplicate dragon accessory adapter: " + id);
        }
        ADAPTERS.add(new AdapterEntry(id, adapter));
    }

    private static DragonAccessoryBehavior behavior(ItemStack stack) {
        if (stack.isEmpty()) return null;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id != null && DragonMaid.MODID.equals(id.getNamespace())
                && stack.getItem() instanceof DragonAccessoryItem accessory) return accessory;
        for (AdapterEntry entry : ADAPTERS) {
            DragonAccessoryBehavior behavior = entry.adapter().resolve(stack);
            if (behavior != null) return behavior;
        }
        return null;
    }

    public static boolean accepts(ItemStack stack) { return behavior(stack) != null; }

    public static boolean accepts(ItemStack stack, EntityDragonBase dragon) {
        return accepts(stack, dragon, -1);
    }

    public static boolean accepts(ItemStack stack, EntityDragonBase dragon, int replacingSlot) {
        return dragon != null && accepts(stack, dragon, DragonForms.state(dragon).dragonmaid$getAccessories(),
                unlockedSlots(dragon), replacingSlot);
    }

    /** Menus pass their synchronized container so client prediction uses the same worn items. */
    public static boolean accepts(ItemStack stack, EntityDragonBase dragon, Container equipped,
            int activeSlots, int replacingSlot) {
        DragonAccessoryBehavior behavior = behavior(stack);
        if (dragon == null || equipped == null || behavior == null || !behavior.canEquip(stack, dragon)) return false;
        int count = Math.max(0, Math.min(activeSlots, equipped.getContainerSize()));
        if (replacingSlot < -1 || replacingSlot >= count) return false;
        var effects = behavior.exclusiveEffects(stack, dragon);
        if (effects.isEmpty()) return true;
        for (int slot = 0; slot < count; slot++) {
            if (slot == replacingSlot) continue;
            ItemStack worn = equipped.getItem(slot);
            DragonAccessoryBehavior other = behavior(worn);
            if (other == null || !other.canEquip(worn, dragon)) continue;
            // Both defensive attributes are additive even when an adapter lists the armor key.
            if (other.exclusiveEffects(worn, dragon).stream()
                    .anyMatch(effect -> !DragonAccessoryBehavior.ARMOR.equals(effect) && effects.contains(effect))) return false;
        }
        return true;
    }

    public static int knowledgeLevel(EntityDragonBase dragon) {
        return DragonForms.state(dragon).dragonmaid$getKnowledgeLevel();
    }

    public static int unlockedSlots(EntityDragonBase dragon) {
        return unlockedSlots(dragon.getDragonStage(), knowledgeLevel(dragon));
    }

    /** Real growth, rather than the miniature charm's appearance, grants the two base slots. */
    public static int unlockedSlots(int growthStage, int knowledgeLevel) {
        int growthSlots = growthStage >= 3 ? 2 : 1;
        return growthSlots + Math.max(0, Math.min(3, knowledgeLevel));
    }

    static int bonusStorageSlots(EntityDragonBase dragon) {
        var effects = DragonForms.state(dragon).dragonmaid$getAccessories().effects;
        if (!dragon.level().isClientSide && (effects.dirty || effects.adapters != ADAPTERS.size()
                || effects.slots != unlockedSlots(dragon) || effects.stage != dragon.getDragonStage()
                || effects.eligible != effectsAllowed(dragon))) refresh(dragon);
        return effects.storageSlots;
    }

    public static boolean canManage(EntityDragonBase dragon, Player player) {
        return dragon != null && player != null && player.isAlive() && !player.isSpectator() && !dragon.isRemoved()
                && dragon.level() == player.level() && dragon.isTame() && dragon.isOwnedBy(player)
                && DragonForms.withinManagementReach(dragon, player)
                && ((dragon.isAlive() && !dragon.isModelDead())
                    || HumanoidLife.isInjured(dragon) && dragon.getDeathStage() == 0);
    }

    private static boolean effectsAllowed(EntityDragonBase dragon) {
        return !dragon.isRemoved() && dragon.getDeathStage() == 0
                && !DragonForms.state(dragon).dragonmaid$isExecuted()
                && (dragon.isAlive() && !dragon.isModelDead() || HumanoidLife.isInjured(dragon));
    }

    /** Equipment callbacks and native attribute rebuilds enter here; unchanged stacks are not scanned. */
    public static void refresh(EntityDragonBase dragon) {
        if (dragon.level().isClientSide) return;
        DragonAccessoryInventory inventory = DragonForms.state(dragon).dragonmaid$getAccessories();
        if (inventory == null) return; // Native constructor can rebuild armor before mixin fields exist.
        var effects = inventory.effects;
        int stage = dragon.getDragonStage();
        int slots = unlockedSlots(dragon);
        boolean eligible = effectsAllowed(dragon);
        if (effects.dirty || effects.stage != stage || effects.slots != slots
                || effects.adapters != ADAPTERS.size() || effects.eligible != eligible) {
            double armor = 0;
            double armorToughness = 0;
            boolean regenerates = false;
            boolean enhancesBreath = false;
            double breathDamageBonus = 0;
            BoneSealBonuses boneSeal = BoneSealBonuses.EMPTY;
            int livingSeal = 0;
            boolean foundBoneSeal = false;
            int storageSlots = 0;
            Set<ResourceLocation> activeEffects = new HashSet<>();
            if (eligible) {
                for (int slot = 0; slot < slots; slot++) {
                    ItemStack stack = inventory.getItem(slot);
                    DragonAccessoryBehavior behavior = behavior(stack);
                    if (behavior == null || !behavior.canEquip(stack, dragon)) continue;
                    activeEffects.addAll(behavior.activeEffects(stack, dragon));
                    if (!foundBoneSeal && behavior instanceof AncestralBoneSealItem) {
                        boneSeal = BoneSealBonuses.read(stack);
                        if (behavior instanceof LivingMemorySealItem || behavior instanceof OldWorldEnderSealItem)
                            livingSeal = LivingSealImprint.unlockedMask(stack);
                        foundBoneSeal = true;
                    }
                    double bonus = behavior.armorBonus(stack, dragon);
                    if (Double.isFinite(bonus) && bonus > 0) armor = Math.min(Double.MAX_VALUE, armor + bonus);
                    double toughness = behavior.armorToughnessBonus(stack, dragon);
                    if (Double.isFinite(toughness) && toughness > 0)
                        armorToughness = Math.min(Double.MAX_VALUE, armorToughness + toughness);
                    regenerates |= behavior.regeneratesHealth(stack, dragon);
                    enhancesBreath |= behavior.enhancesBreath(stack, dragon);
                    double damageBonus = behavior.breathDamageBonus(stack, dragon);
                    if (Double.isFinite(damageBonus)) breathDamageBonus = Math.max(breathDamageBonus, damageBonus);
                    storageSlots = Math.max(storageSlots, Math.min(DragonStorage.CAPACITY, behavior.storageSlots(stack, dragon)));
                }
            }
            // Regeneration still does not stack or grant an instant heal when swapping.
            if (!regenerates || !effects.regenerates) effects.healingTicks = 0;
            effects.armor = armor;
            effects.armorToughness = armorToughness;
            effects.regenerates = regenerates;
            effects.enhancesBreath = enhancesBreath;
            effects.breathDamageBonus = breathDamageBonus;
            effects.boneSeal = boneSeal;
            effects.livingSeal = livingSeal;
            effects.storageSlots = storageSlots;
            effects.activeEffects = Set.copyOf(activeEffects);
            // A newly equipped heart also clears poison already affecting its wearer.
            if (dragon instanceof com.github.alexthe666.iceandfire.entity.EntityFireDragon
                    && activeEffects.contains(DragonAccessoryBehavior.FIRE_FANG)
                    && dragon.hasEffect(net.minecraft.world.effect.MobEffects.POISON))
                dragon.removeEffect(net.minecraft.world.effect.MobEffects.POISON);
            DragonForms.state(dragon).dragonmaid$setFrostyTail(activeEffects.contains(DragonAccessoryBehavior.ICE_TAIL));
            DragonForms.state(dragon).dragonmaid$setSealSwiftness(LivingSealImprint.AMPHITHERE.in(livingSeal));
            effects.stage = stage;
            effects.slots = slots;
            effects.adapters = ADAPTERS.size();
            effects.eligible = eligible;
            effects.dirty = false;
            MiniatureForm.equipmentChanged(dragon, activeEffects.contains(DragonAccessoryBehavior.MINIATURE));
        }
        applyDefenseBonus(dragon.getAttribute(Attributes.ARMOR), ARMOR_ID, "Dragon Maid accessory armor", effects.armor);
        applyDefenseBonus(dragon.getAttribute(Attributes.ARMOR_TOUGHNESS), ARMOR_TOUGHNESS_ID,
                "Dragon Maid accessory armor toughness", effects.armorToughness);
    }

    private static void applyDefenseBonus(AttributeInstance attribute, UUID id, String name, double amount) {
        if (attribute == null) return;
        var previous = attribute.getModifier(id);
        if (previous != null && (amount <= 0 || previous.getAmount() != amount)) {
            attribute.removeModifier(id);
            previous = null;
        }
        if (amount > 0 && previous == null)
            attribute.addTransientModifier(new AttributeModifier(id, name, amount, AttributeModifier.Operation.ADDITION));
    }

    /** Cached active effects for event-driven combat/AI paths. Server-side only. */
    public static boolean hasEffect(EntityDragonBase dragon, ResourceLocation effect) {
        if (dragon == null || effect == null || dragon.level().isClientSide) return false;
        var inventory = DragonForms.state(dragon).dragonmaid$getAccessories();
        if (inventory == null) return false;
        var effects = inventory.effects;
        if (effects.dirty || effects.stage != dragon.getDragonStage() || effects.slots != unlockedSlots(dragon)
                || effects.adapters != ADAPTERS.size() || effects.eligible != effectsAllowed(dragon)) refresh(dragon);
        return effects.activeEffects.contains(effect);
    }

    public static boolean enhancesBreath(EntityDragonBase dragon) {
        if (dragon.level().isClientSide || !dragon.isTame()) return false;
        var effects = DragonForms.state(dragon).dragonmaid$getAccessories().effects;
        if (effects.dirty || effects.stage != dragon.getDragonStage() || effects.slots != unlockedSlots(dragon)
                || effects.adapters != ADAPTERS.size() || effects.eligible != effectsAllowed(dragon)) refresh(dragon);
        return effects.enhancesBreath;
    }

    public static float breathDamageMultiplier(EntityDragonBase dragon) {
        if (dragon.level().isClientSide || !dragon.isTame()
                || !dragon.isAlive() || dragon.isModelDead()) return 1F;
        var effects = DragonForms.state(dragon).dragonmaid$getAccessories().effects;
        if (effects.dirty || effects.stage != dragon.getDragonStage() || effects.slots != unlockedSlots(dragon)
                || effects.adapters != ADAPTERS.size() || effects.eligible != effectsAllowed(dragon)) refresh(dragon);
        return (float) (1 + effects.breathDamageBonus);
    }

    public static BoneSealBonuses boneSeal(EntityDragonBase dragon) {
        var inventory = DragonForms.state(dragon).dragonmaid$getAccessories();
        if (inventory == null || dragon.level().isClientSide) return BoneSealBonuses.EMPTY;
        var effects = inventory.effects;
        if (effects.dirty || effects.stage != dragon.getDragonStage() || effects.slots != unlockedSlots(dragon)
                || effects.adapters != ADAPTERS.size() || effects.eligible != effectsAllowed(dragon)) refresh(dragon);
        return effects.boneSeal;
    }

    public static int livingSeal(EntityDragonBase dragon) {
        if (dragon.level().isClientSide || !dragon.isTame()) return 0;
        var inventory = DragonForms.state(dragon).dragonmaid$getAccessories();
        if (inventory == null) return 0;
        var effects = inventory.effects;
        if (effects.dirty || effects.stage != dragon.getDragonStage() || effects.slots != unlockedSlots(dragon)
                || effects.adapters != ADAPTERS.size() || effects.eligible != effectsAllowed(dragon)) refresh(dragon);
        return effects.livingSeal;
    }

    /** Whole-tick recovery rounds upward so the benefit never exceeds the requested 15%. */
    public static int breathRecoveryTicks(EntityDragonBase dragon, int baseTicks) {
        if (dragon instanceof com.github.alexthe666.iceandfire.entity.EntityLightningDragon
                || !enhancesBreath(dragon)) return baseTicks;
        return (int) ((baseTicks * 85L + 99) / 100);
    }

    /** Constant-time cached checks per dragon; only worn regenerating accessories advance a timer. */
    public static void serverTick(EntityDragonBase dragon) {
        if (dragon.level().isClientSide) return;
        var inventory = DragonForms.state(dragon).dragonmaid$getAccessories();
        var effects = inventory.effects;
        if (effects.dirty || effects.stage != dragon.getDragonStage() || effects.slots != unlockedSlots(dragon)
                || effects.adapters != ADAPTERS.size() || effects.eligible != effectsAllowed(dragon)) refresh(dragon);
        if (!effects.regenerates || !effects.eligible || dragon.getHealth() >= dragon.getMaxHealth()) {
            effects.healingTicks = 0;
            return;
        }
        if (++effects.healingTicks < REGENERATION_INTERVAL) return;
        effects.healingTicks = 0;
        // The injury-aware heal override also handles zero health and Forge healing hooks.
        dragon.heal(HumanoidLife.isInjured(dragon) ? 0.1F : 1F);
        InjuryRecovery.finish(dragon);
    }

    public static boolean blocksOwnerDamage(EntityDragonBase dragon, DamageSource source) {
        Entity attacker = source.getEntity();
        if (!dragon.isTame() || attacker == null || dragon.getOwnerUUID() == null
                || !dragon.getOwnerUUID().equals(attacker.getUUID())) return false;
        DragonAccessoryInventory inventory = DragonForms.state(dragon).dragonmaid$getAccessories();
        for (int slot = 0; slot < unlockedSlots(dragon); slot++) {
            ItemStack stack = inventory.getItem(slot);
            DragonAccessoryBehavior behavior = behavior(stack);
            if (behavior != null && behavior.canEquip(stack, dragon) && behavior.preventsOwnerDamage(stack, dragon)) return true;
        }
        return false;
    }

    /** Drain before spawning so repeated execution/removal paths cannot duplicate the items. */
    public static void dropAll(EntityDragonBase dragon) {
        if (dragon.level().isClientSide) return;
        DragonHands.dropAll(dragon);
        DragonAccessoryInventory inventory = DragonForms.state(dragon).dragonmaid$getAccessories();
        for (int slot = 0; slot < DragonAccessoryInventory.CAPACITY; slot++) {
            ItemStack stack = inventory.removeItemNoUpdate(slot);
            if (!stack.isEmpty()) dragon.spawnAtLocation(stack);
        }
        inventory.setChanged();
        var storage = DragonForms.state(dragon).dragonmaid$getStorage();
        for (int slot = 0; slot < storage.getContainerSize(); slot++) {
            ItemStack stack = storage.removeItemNoUpdate(slot);
            if (!stack.isEmpty()) dragon.spawnAtLocation(stack);
        }
        storage.setChanged();
    }
}
