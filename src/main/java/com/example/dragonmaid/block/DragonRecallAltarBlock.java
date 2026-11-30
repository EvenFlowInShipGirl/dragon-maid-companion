package com.example.dragonmaid.block;

import com.example.dragonmaid.menu.RecallMenu;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.network.NetworkHooks;

/** The world owns the roster; breaking or replacing an altar never deletes a dragon. */
public final class DragonRecallAltarBlock extends Block implements EntityBlock {
    private static final VoxelShape COLLISION_SHAPE = Block.box(0, 0, 0, 16, 12, 16);
    // The floating gem leaves the selection outline and collision to the fixed base.
    private static final VoxelShape OUTLINE_SHAPE = Shapes.or(COLLISION_SHAPE,
            Block.box(0, 12, 2.5, 4.5, 14, 13.5),
            Block.box(11.5, 12, 2.5, 16, 14, 13.5));
    public DragonRecallAltarBlock() {
        super(Properties.of().mapColor(MapColor.STONE).strength(4.0F, 12.0F)
                .sound(SoundType.STONE).requiresCorrectToolForDrops().noOcclusion());
    }
    @Override public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return OUTLINE_SHAPE;
    }
    @Override public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return COLLISION_SHAPE;
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RecallAltarBlockEntity(pos, state);
    }
    @Nullable
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
            BlockEntityType<T> type) {
        if (!level.isClientSide) return null;
        return (world, pos, block, entity) -> {
            if (entity instanceof RecallAltarBlockEntity altar) altar.animate(world);
        };
    }
    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
            InteractionHand hand, BlockHitResult hit) {
        if (player.isSpectator()) return InteractionResult.PASS;
        if (player instanceof ServerPlayer serverPlayer) {
            NetworkHooks.openScreen(serverPlayer, new SimpleMenuProvider(
                    (id, inventory, ignored) -> new RecallMenu(id, inventory, pos),
                    Component.translatable("screen.dragonmaid.recall.title")), pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
    @Override public void appendHoverText(ItemStack stack, BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.dragonmaid.dragon_recall_altar"));
    }
}
