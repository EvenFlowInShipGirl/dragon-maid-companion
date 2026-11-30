package com.example.dragonmaid.mixin;

import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.example.dragonmaid.item.BuckthornDragonMealItem;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityDragonPart;
import com.github.alexthe666.iceandfire.entity.EntityMutlipartPart;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import net.minecraftforge.network.simple.SimpleChannel;

@Mixin(EntityMutlipartPart.class)
public abstract class DragonPartInjuryMixin extends Entity {
    protected DragonPartInjuryMixin(EntityType<?> type, Level level) { super(type, level); }
    @Override public boolean canBeHitByProjectile() {
        Entity parent = DragonForms.multipartParent((EntityMutlipartPart)(Object)this);
        if (parent instanceof EntityDragonBase dragon && HumanoidLife.isInjured(dragon) && dragon.getHealth() <= 0) return false;
        return super.canBeHitByProjectile();
    }

    @Redirect(method = "interact", at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraftforge/network/simple/SimpleChannel;sendToServer(Ljava/lang/Object;)V"))
    private void dragonmaid$avoidDuplicateBaitPacket(SimpleChannel channel, Object packet, Player player, InteractionHand hand) {
        // Vanilla's packet already reaches the tracked part and IAF forwards it to the parent.
        if (!((Object) this instanceof EntityDragonPart) || !BuckthornDragonMealItem.isBeingUsed(player, hand)) {
            channel.sendToServer(packet);
        }
    }
}
