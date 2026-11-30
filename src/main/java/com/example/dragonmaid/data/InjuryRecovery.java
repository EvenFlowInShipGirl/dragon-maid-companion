package com.example.dragonmaid.data;

import com.github.alexthe666.iceandfire.api.FoodUtils;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;

/** Both forms share one injury state; health alone cannot release an incomplete recovery. */
public final class InjuryRecovery {
    public static final int DAY_TICKS = 24000;
    public static final float DAILY_HEAL = 10F;
    public static final float MINIMUM_MEAL_HEAL = 32F;
    private InjuryRecovery() {}

    public static boolean fullyHealed(float health, float maximum) {
        return maximum > 0 && health >= maximum;
    }
    public static int nextTick(int elapsed) { return (Math.max(0, elapsed) % DAY_TICKS + 1) % DAY_TICKS; }

    /** Preserve the native meal calculation above the floor; health assignment caps the result. */
    public static float mealHealing(float nativeAmount) { return Math.max(MINIMUM_MEAL_HEAL, nativeAmount); }

    public static void tick(EntityDragonBase dragon) {
        var state = DragonForms.state(dragon);
        if (!HumanoidLife.isInjured(dragon)) { state.dragonmaid$setRecoveryTicks(0); return; }
        if (finish(dragon)) return;
        int elapsed = nextTick(state.dragonmaid$getRecoveryTicks());
        state.dragonmaid$setRecoveryTicks(elapsed);
        if (elapsed == 0) {
            dragon.heal(DAILY_HEAL);
            finish(dragon);
        }
    }

    public static boolean finish(EntityDragonBase dragon) {
        if (dragon.level().isClientSide || dragon.isRemoved() || !HumanoidLife.isInjured(dragon)
                || dragon.getDeathStage() != 0 || !fullyHealed(dragon.getHealth(), dragon.getMaxHealth())) return false;
        // DragonMixin owns the existing seated-recovery transition and persistent rest command.
        dragon.setModelDead(false);
        DragonForms.state(dragon).dragonmaid$setRecoveryTicks(0);
        return true;
    }

    /** Only feeding and compatible summoning crystals may enter the native living interaction branch. */
    public static boolean nativeInteraction(EntityDragonBase dragon, Player player, InteractionHand hand) {
        if (!dragon.isOwnedBy(player) || player.isSpectator()) return false;
        var stack = player.getMainHandItem().isEmpty() ? player.getItemInHand(hand) : player.getMainHandItem();
        var item = stack.getItem();
        if (item == IafItemRegistry.SICKLY_DRAGON_MEAL.get()) return false;
        return item == dragon.getSummoningCrystal()
                || stack.is(com.example.dragonmaid.item.ModItems.TRINITY_DRAGON_GEM.get())
                || item == IafItemRegistry.DRAGON_MEAL.get() || item == IafItemRegistry.CREATIVE_DRAGON_MEAL.get()
                || FoodUtils.getFoodPoints(stack, true, dragon.dragonType.isPiscivore()) > 0;
    }
}
