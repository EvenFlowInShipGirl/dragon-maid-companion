package com.example.dragonmaid.inventory;

import com.example.dragonmaid.accessory.DragonStorage;
import com.example.dragonmaid.accessory.DragonStorageInventory;
import com.example.dragonmaid.data.CompanionAffinity;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.InjuryRecovery;
import com.github.alexthe666.iceandfire.api.FoodUtils;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Map;
import java.util.WeakHashMap;

public final class DragonBagFeeding {
    private static final int HUNGER_THRESHOLD = 80;
    private static final int LOW_HEALTH_INTERVAL = 20;
    private static final String LAST_BITE = "DragonMaidPackLastBite";
    private static final String CALM_DELAY = "DragonMaidPackCalmDelay";
    private DragonBagFeeding() {}
    private record Checked(int revision, int slots, boolean canGainHunger) {}
    // A hungry dragon with no edible food doesn't rescan its backpack until something changes.
    // Access is confined to the server thread, and unloaded inventories aren't retained.
    private static final Map<DragonStorageInventory, Checked> NO_FOOD = new WeakHashMap<>();

    public static void tick(EntityDragonBase dragon) {
        if (dragon.level().isClientSide || !dragon.isTame() || dragon.getOwnerUUID() == null
                || !dragon.isAlive() || dragon.isModelDead() || dragon.getHealth() <= 0 || !needsFood(dragon)) return;
        int slots = DragonStorage.unlockedSlots(dragon);
        if (slots == 0) return;
        DragonStorageInventory bag = DragonForms.state(dragon).dragonmaid$getStorage();
        Checked checked = NO_FOOD.get(bag);
        boolean canGainHunger = dragon.getHunger() < 100;
        if (checked != null && checked.slots() == slots && checked.revision() == bag.revision()
                && checked.canGainHunger() == canGainHunger) return;
        long now = dragon.level().getGameTime();
        if (coolingDown(dragon, now)) return;
        for (int i = 0; i < slots; i++) {
            ItemStack stack = bag.getItem(i);
            if (stack.isEmpty() || stack.is(IafItemRegistry.CREATIVE_DRAGON_MEAL.get())
                    || stack.is(IafItemRegistry.SICKLY_DRAGON_MEAL.get())) continue;
            boolean dragonMeal = stack.is(IafItemRegistry.DRAGON_MEAL.get());
            int food = dragonMeal ? 20 : FoodUtils.getFoodPoints(stack, true, dragon.dragonType.isPiscivore());
            if (food <= 0 || (!canGainHunger && !dragonMeal && food < 10)) continue;
            // Consume exactly one item from the first suitable slot. Growth may fill that slot with scales.
            ItemStack bite = bag.removeItem(i, 1);
            var data = dragon.getPersistentData();
            data.putLong(LAST_BITE, now);
            data.putInt(CALM_DELAY, 80 + dragon.getRandom().nextInt(41));
            CompanionAffinity.Meal meal = dragonMeal ? CompanionAffinity.Meal.grow(dragon, 1)
                    : CompanionAffinity.Meal.meat(dragon);
            dragon.setHunger(dragon.getHunger() + food);
            if (dragonMeal) {
                float normal = Math.min(dragon.getHealth(), (int) (dragon.getMaxHealth() / 2F));
                dragon.heal(InjuryRecovery.mealHealing(normal));
            } else if (food >= 10) {
                dragon.setHealth(Math.min(dragon.getMaxHealth(), (int) (dragon.getHealth() + food / 10)));
            }
            feedback(dragon, bite, dragonMeal);
            dragon.eatFoodBonus(bite);
            meal.finish(dragon);
            return;
        }
        NO_FOOD.put(bag, new Checked(bag.revision(), slots, canGainHunger));
    }

    private static boolean coolingDown(EntityDragonBase dragon, long now) {
        var data = dragon.getPersistentData();
        if (!data.contains(LAST_BITE)) return false;
        long elapsed = now - data.getLong(LAST_BITE);
        int interval = dragon.getHealth() < dragon.getMaxHealth() * 0.5F
                ? LOW_HEALTH_INTERVAL : data.getInt(CALM_DELAY);
        return elapsed >= 0 && elapsed < interval;
    }

    private static void feedback(EntityDragonBase dragon, ItemStack bite, boolean dragonMeal) {
        // The IAF sound override uses a multipart head that is removed in humanoid form.
        if (!dragon.isSilent()) {
            var mouth = dragon.getHeadPosition();
            dragon.level().playSound(null, mouth.x, mouth.y, mouth.z, SoundEvents.GENERIC_EAT,
                    dragon.getSoundSource(), 1.0F, dragon.getVoicePitch());
        }
        dragon.spawnItemCrackParticles(bite.getItem());
        if (dragonMeal) {
            dragon.spawnItemCrackParticles(Items.BONE);
            dragon.spawnItemCrackParticles(Items.BONE_MEAL);
        }
    }

    private static boolean needsFood(EntityDragonBase dragon) {
        return dragon.getHunger() < HUNGER_THRESHOLD || dragon.getHealth() < dragon.getMaxHealth();
    }
}
