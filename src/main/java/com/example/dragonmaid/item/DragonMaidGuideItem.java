package com.example.dragonmaid.item;

import com.example.dragonmaid.DragonMaid;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import vazkii.patchouli.api.PatchouliAPI;

/** 保留玩家已有的手册物品，通过公开 API 打开对应的帕秋莉书籍。 */
public final class DragonMaidGuideItem extends Item {
    public static final ResourceLocation BOOK_ID = new ResourceLocation(DragonMaid.MODID, "dragon_maid_guide");

    public DragonMaidGuideItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        // 服务端发送打开请求；专用服务器不直接引用任何客户端类。
        if (player instanceof ServerPlayer serverPlayer) {
            PatchouliAPI.get().openBookGUI(serverPlayer, BOOK_ID);
        }
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }
}
