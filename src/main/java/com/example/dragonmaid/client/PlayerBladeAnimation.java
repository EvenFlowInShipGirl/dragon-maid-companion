package com.example.dragonmaid.client;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.combat.KatanaCharge;
import com.example.dragonmaid.combat.LongswordParry;
import com.example.dragonmaid.combat.SpecialWeapons;
import com.example.dragonmaid.item.BladeEnchantments;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static com.example.dragonmaid.client.PlayerBladeMotion.Action.*;

@Mod.EventBusSubscriber(modid = DragonMaid.MODID, value = Dist.CLIENT)
public final class PlayerBladeAnimation {
    private static LocalPlayer player;
    private static ItemStack charging = ItemStack.EMPTY;
    private static int chargeTicks;
    private static Playback playback;

    private PlayerBladeAnimation() {}

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        LocalPlayer local = Minecraft.getInstance().player;
        if (!ready(local)) return;
        ItemStack main = local.getMainHandItem();
        if (isCharging(local)) {
            charging = main;
            chargeTicks = local.getTicksUsingItem();
            playback = null;
        } else if (!charging.isEmpty()) {
            if (main == charging) transition(local, main, chargeTicks, true);
            charging = ItemStack.EMPTY;
        }
        if (playback != null && (main != playback.stack || playback.finished(local.tickCount))) playback = null;
    }

    public static void release(Player releasing, ItemStack stack, int ticks) {
        if (releasing instanceof LocalPlayer local && local == Minecraft.getInstance().player && ready(local))
            transition(local, stack, ticks, false);
    }

    static void startLongswordGuard(LocalPlayer local) {
        if (ready(local) && playback != null && !playback.katana) playback = null;
    }

    public static void riposte(int slot, int itemId, int useSequence, int recoveryTicks) {
        LocalPlayer local = Minecraft.getInstance().player;
        if (!ready(local)) return;
        LongswordParry.beginPlayerRecovery(local, recoveryTicks);
        if (local.getInventory().selected != slot) return;
        ItemStack main = local.getMainHandItem();
        if (!SpecialWeapons.isLongsword(main) || Item.getId(main.getItem()) != itemId
                || !LongswordParryOverlay.playerRiposte(local, useSequence)) return;
        var clip = PlayerBladeMotion.INSTANCE.get(RIPOSTE);
        if (clip != null) playback = new Playback(main, local.tickCount, clip, null, false, -1);
    }

    private static void transition(LocalPlayer local, ItemStack stack, int ticks, boolean cancel) {
        charging = ItemStack.EMPTY;
        var motions = PlayerBladeMotion.INSTANCE;
        var charge = motions.get(CHARGE);
        var action = motions.get(cancel ? CANCEL : RELEASE);
        if (charge == null || action == null) return;
        float seconds = chargeSeconds(ticks, BladeEnchantments.chargeStageTicks(stack));
        float earliest = seconds < .38F ? cancel ? action.seconds() : .135F : 0;
        playback = new Playback(stack, local.tickCount, action.continueFrom(charge.sample(seconds), earliest),
                cancel ? null : motions.get(RECOVER), true, cancel ? -1 : ticks);
    }

    private static boolean ready(LocalPlayer local) {
        if (player != local || local == null || !local.isAlive() || local.isSpectator()) {
            player = local;
            charging = ItemStack.EMPTY;
            playback = null;
        }
        return local != null && local.isAlive() && !local.isSpectator();
    }

    private static boolean isCharging(LocalPlayer local) {
        return local.isUsingItem() && local.getUsedItemHand() == InteractionHand.MAIN_HAND
                && SpecialWeapons.isKatana(local.getUseItem()) && SpecialWeapons.isKatana(local.getMainHandItem());
    }

    static PlayerBladeMotion.Pose katana(LocalPlayer local, float partialTick, int stageTicks) {
        if (!ready(local)) return null;
        if (isCharging(local)) {
            var motion = PlayerBladeMotion.INSTANCE;
            var charge = motion.get(CHARGE);
            if (charge == null) return null;
            float seconds = chargeSeconds(local.getTicksUsingItem() + partialTick, stageTicks);
            var held = motion.get(READY);
            if (seconds >= charge.seconds() && held != null) return held.sample(0);
            return charge.sample(seconds);
        }
        return current(local, partialTick, true);
    }

    static PlayerBladeMotion.Pose longsword(LocalPlayer local, float partialTick) {
        return ready(local) ? current(local, partialTick, false) : null;
    }

    private static float chargeSeconds(float ticks, int stageTicks) {
        return ticks * KatanaCharge.STAGE_TICKS / (20F * stageTicks);
    }

    static float katanaChargeAge(LocalPlayer local, float partialTick, int stageTicks) {
        if (isCharging(local)) return local.getTicksUsingItem() + partialTick;
        // A release on the very first full tick can arrive before the next rendered frame.
        if (playback != null && playback.releaseChargeTicks >= KatanaCharge.fullTicks(stageTicks)
                && playback.stack == local.getMainHandItem()) {
            return playback.releaseChargeTicks + local.tickCount - playback.startTick + partialTick;
        }
        return -1;
    }

    static boolean isKatanaSwinging(LocalPlayer local) {
        return player == local && playback != null && playback.releaseChargeTicks >= 0
                && playback.stack == local.getMainHandItem()
                && local.tickCount - playback.startTick < 20F * playback.clip.seconds();
    }

    private static PlayerBladeMotion.Pose current(LocalPlayer local, float partialTick, boolean katana) {
        if (playback == null || playback.katana != katana || local.getMainHandItem() != playback.stack) return null;
        return playback.sample(local.tickCount, partialTick);
    }

    private record Playback(ItemStack stack, int startTick, PlayerBladeMotion.Clip clip,
                            PlayerBladeMotion.Clip recovery, boolean katana, int releaseChargeTicks) {
        boolean finished(int tick) {
            return tick - startTick >= 20F * (clip.seconds() + (recovery == null ? 0 : recovery.seconds()));
        }

        PlayerBladeMotion.Pose sample(int tick, float partialTick) {
            float seconds = (tick - startTick + partialTick) / 20F;
            if (seconds < clip.seconds()) return clip.sample(seconds);
            float recoveryTime = seconds - clip.seconds();
            return recovery != null && recoveryTime < recovery.seconds() ? recovery.sample(recoveryTime) : null;
        }
    }
}
