package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.github.alexthe666.iceandfire.entity.EntityHydra;
import com.github.alexthe666.iceandfire.entity.EntityHydraHead;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class KatanaHydraGameTests {
    @GameTest(template = "empty", batch = "katana_hydra")
    public static void ordinaryBladeSwingsRespectHydraProtection(GameTestHelper helper) {
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "HydraMelee")) {
            @Override public float getAttackStrengthScale(float adjustTicks) { return 1.0F; }
        };
        player.setPos(helper.absoluteVec(new Vec3(2, 2, 2)));
        player.setOnGround(true);
        boolean protectedAgainstKatanas = true;
        for (boolean head : new boolean[]{false, true}) {
            for (String blade : new String[]{"wooden_katana", "netherite_katana", "dragonbone_katana_ice", "netherite_jian"}) {
                float remaining = swing(helper, player, blade, head, 3, false, 22);
                if (blade.endsWith("_jian")) {
                    helper.assertTrue(remaining > 0 && remaining < 22, "Longsword control gave unexpected health " + remaining);
                } else {
                    protectedAgainstKatanas &= remaining == 22;
                }
            }
        }
        helper.assertTrue(protectedAgainstKatanas, "A katana bypassed protection on the body or head");
        helper.assertTrue(swing(helper, player, "netherite_katana", false, 3, false, 40) < 24,
                "The light-armor bonus was lost on a healthy hydra");
        helper.assertTrue(swing(helper, player, "netherite_katana", false, 1, true, 22) == 0,
                "The last head could no longer be killed after cauterization");
        helper.succeed();
    }

    private static float swing(GameTestHelper helper, FakePlayer player, String blade,
                               boolean head, int headCount, boolean burning, float initialHealth) {
        var level = helper.getLevel();
        var hydra = IafEntityRegistry.HYDRA.get().create(level);
        hydra.setPos(player.position().add(0, 0, 2));
        hydra.setNoAi(true);
        hydra.setHeadCount(headCount);
        hydra.setHealth(initialHealth);
        if (burning) hydra.setSecondsOnFire(10);
        helper.assertTrue(level.addFreshEntity(hydra), "Could not spawn hydra");
        var part = head ? new EntityHydraHead(hydra, 3.2F, 0, 1, .75F, 1.75F, 1, 0, false) : null;
        if (part != null) part.setParent(hydra);
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(new ResourceLocation(DragonMaid.MODID, blade)));
        if (blade.equals("wooden_katana")) stack.enchant(Enchantments.SHARPNESS, 10);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        // Hold the pre-bonus damage constant so every weapon exercises the same protection boundary.
        float enchantment = EnchantmentHelper.getDamageBonus(stack, hydra.getMobType());
        player.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(16 - enchantment);
        float remaining;
        try {
            player.attack(part == null ? hydra : part);
            remaining = hydra.getHealth();
            System.out.printf("HYDRA %s %s heads=%d burning=%s health=%.2f->%.2f%n",
                    blade, head ? "head" : "body", headCount, burning, initialHealth, remaining);
        } finally {
            if (part != null) part.discard();
            hydra.discard();
        }
        return remaining;
    }
}
