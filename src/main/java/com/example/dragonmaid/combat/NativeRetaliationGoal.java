package com.example.dragonmaid.combat;

import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;

/** Gates Ice and Fire's native retaliation without changing its wild-dragon behavior. */
public final class NativeRetaliationGoal extends HurtByTargetGoal {
    private final EntityDragonBase dragon;

    public NativeRetaliationGoal(EntityDragonBase dragon) {
        super(dragon);
        this.dragon = dragon;
    }

    @Override
    public boolean canUse() {
        if (dragon.isTame() && (!available() || !DragonRetaliation.isAttacker(dragon, dragon.getLastHurtByMob()))) {
            return false;
        }
        return super.canUse();
    }

    @Override
    public boolean canContinueToUse() {
        if (dragon.isTame() && (!available() || !DragonRetaliation.isAttacker(dragon, dragon.getTarget()))) {
            return false;
        }
        return super.canContinueToUse();
    }

    @Override
    protected double getFollowDistance() {
        return dragon.isTame() ? DragonRetaliation.RANGE : super.getFollowDistance();
    }

    private boolean available() {
        return !DragonForms.isHumanoid(dragon) && DragonRetaliation.canRespond(dragon)
                && dragon.getCommand() != 1 && !dragon.isOrderedToSit() && !dragon.isSleeping()
                && !DragonForms.state(dragon).dragonmaid$isReturningToRest();
    }
}
