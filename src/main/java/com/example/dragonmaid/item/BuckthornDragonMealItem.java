package com.example.dragonmaid.item;

import com.example.dragonmaid.combat.WildDragonCombat;
import com.example.dragonmaid.entity.BuckthornBait;
import com.example.dragonmaid.entity.ModEntities;
import com.example.dragonmaid.mixin.DragonCommandAccessor;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.Foods;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.joml.Vector3f;

public final class BuckthornDragonMealItem extends Item {
    private static final int GROWTH_DAYS = 25;
    private static final String TOOLTIP = "tooltip.dragonmaid.wild_dragon_trial_bait.";
    private static final DustParticleOptions GOLD = new DustParticleOptions(new Vector3f(1F, .68F, .18F), 1.5F);

    public BuckthornDragonMealItem() {
        super(new Properties());
    }

    public static boolean isBeingUsed(Player player, InteractionHand hand) {
        ItemStack main = player.getMainHandItem();
        return (main == ItemStack.EMPTY ? player.getItemInHand(hand) : main).is(ModItems.BUCKTHORN_DRAGON_MEAL.get());
    }

    public static boolean canFeed(Player player, EntityDragonBase dragon) {
        return !player.isSpectator() && player.level() == dragon.level()
                && WildDragonCombat.isLivingWildDragon(dragon) && dragon.getDragonStage() < 5;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null || player.isSpectator() || !player.isShiftKeyDown()
                || context.getClickedFace() != Direction.UP) return InteractionResult.PASS;
        Level level = context.getLevel();
        BlockPos support = context.getClickedPos();
        BlockPos pos = support.above();
        AABB bounds = ModEntities.BUCKTHORN_BAIT.get().getDimensions()
                .makeBoundingBox(pos.getX() + .5, pos.getY(), pos.getZ() + .5);
        if (!player.mayUseItemAt(pos, Direction.UP, context.getItemInHand())
                || !level.mayInteract(player, pos) || !level.getFluidState(pos).isEmpty()
                || !level.getBlockState(support).isFaceSturdy(level, support, Direction.UP)
                || !level.getEntitiesOfClass(BuckthornBait.class, bounds).isEmpty()) return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            BuckthornBait bait = ModEntities.BUCKTHORN_BAIT.get().create(server);
            if (bait == null) return InteractionResult.FAIL;
            bait.place(pos, player);
            if (!server.noCollision(bait) || !server.addFreshEntity(bait)) return InteractionResult.FAIL;
            if (!player.getAbilities().instabuild) context.getItemInHand().shrink(1);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Replaces only the growth operation in IAF's regular dragon meal branch. */
    public static void grow(EntityDragonBase dragon, Player player) {
        dragon.setAgeInTicks(dragon.getAgeInTicks() + GROWTH_DAYS * 24_000);
        ((DragonCommandAccessor) dragon).dragonmaid$refreshCommandAttributes();
        dragon.refreshDimensions();
        if (dragon.isSleeping()) dragon.setInSittingPose(false);
        if (!(dragon.level() instanceof ServerLevel level)) return;
        for (var entry : Foods.ENCHANTED_GOLDEN_APPLE.getEffects()) {
            if (entry.getFirst() != null && dragon.getRandom().nextFloat() < entry.getSecond()) {
                dragon.addEffect(new MobEffectInstance(entry.getFirst()), player);
            }
        }
        celebrateGrowth(level, dragon);
    }

    private static void celebrateGrowth(ServerLevel level, EntityDragonBase dragon) {
        double x = dragon.getX(), y = dragon.getY(), z = dragon.getZ();
        double radius = Math.max(1, dragon.getBbWidth() * .65);
        double height = dragon.getBbHeight();
        level.playSound(null, x, y, z, SoundEvents.TOTEM_USE, SoundSource.HOSTILE, 1.15F, 1.2F);
        level.playSound(null, x, y, z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.HOSTILE, 1.4F, .85F);
        level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, x, y + height * .65, z,
                42, radius * .45, height * .3, radius * .45, .28);
        level.sendParticles(ParticleTypes.END_ROD, x, y + height * .55, z,
                24, radius * .4, height * .2, radius * .4, .15);
        for (int i = 0; i < 16; i++) {
            double angle = i * Math.PI / 4;
            level.sendParticles(GOLD, x + radius * Math.cos(angle), y + height * i / 16, z + radius * Math.sin(angle),
                    3, .18, .15, .18, 0);
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable(TOOLTIP + "quote").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        tooltip.add(Component.translatable(TOOLTIP + "speaker").withStyle(ChatFormatting.DARK_GRAY));
        if (!FMLEnvironment.dist.isClient() || !ClientTooltip.shiftDown()) {
            tooltip.add(Component.translatable(TOOLTIP + "details").withStyle(ChatFormatting.DARK_GRAY));
            return;
        }
        tooltip.add(Component.translatable(TOOLTIP + "growth", GROWTH_DAYS).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable(TOOLTIP + "effects").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable(TOOLTIP + "wild").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable(TOOLTIP + "place", BuckthornBait.RANGE).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable(TOOLTIP + "retrieve").withStyle(ChatFormatting.GRAY));
    }

    private static final class ClientTooltip {
        private static boolean shiftDown() {
            return net.minecraft.client.gui.screens.Screen.hasShiftDown();
        }
    }
}
