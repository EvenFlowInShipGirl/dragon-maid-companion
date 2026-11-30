package com.example.dragonmaid.menu;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.example.dragonmaid.data.InjuryRecovery;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import com.github.alexthe666.iceandfire.item.ItemDragonHorn;
import com.github.alexthe666.iceandfire.item.ItemSummoningCrystal;
import java.lang.reflect.Method;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

/** Handles companion controls after normal entity/item interaction has declined the click. */
public final class DragonPanelInteraction {
    public static final TagKey<Item> PRIORITY_ITEMS = ItemTags.create(
            new ResourceLocation(DragonMaid.MODID, "dragon_interaction_priority"));
    private static final Method USE = ObfuscationReflectionHelper.findMethod(Item.class, "m_7203_",
            Level.class, Player.class, InteractionHand.class);
    private static final Method INTERACT = ObfuscationReflectionHelper.findMethod(Item.class, "m_6880_",
            ItemStack.class, Player.class, LivingEntity.class, InteractionHand.class);
    // Check a class once, on interaction only. Never invoke a mod's item just to
    // probe its behaviour: doing so could consume it or apply its effect twice.
    private static final ClassValue<Boolean> CUSTOM_ACTION = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            try {
                return type.getMethod(USE.getName(), USE.getParameterTypes()).getDeclaringClass() != Item.class
                        || type.getMethod(INTERACT.getName(), INTERACT.getParameterTypes()).getDeclaringClass() != Item.class;
            } catch (ReflectiveOperationException | SecurityException error) {
                return true; // An unknown item keeps its interaction rather than losing it to the panel.
            }
        }
    };

    private DragonPanelInteraction() {}

    private static boolean canCycleCommand(EntityDragonBase dragon) {
        return DragonForms.isHumanoid(dragon) && dragon.isAlive() && !dragon.isModelDead()
                && !HumanoidLife.isInjured(dragon);
    }

    private static boolean nativeDragonItem(ItemStack stack) {
        Item item = stack.getItem();
        return item instanceof ItemDragonHorn || item instanceof ItemSummoningCrystal
                || item == IafItemRegistry.DRAGON_STAFF.get() || item == IafItemRegistry.DRAGON_DEBUG_STICK.get()
                || item == IafItemRegistry.DRAGON_MEAL.get() || item == IafItemRegistry.CREATIVE_DRAGON_MEAL.get()
                || item == IafItemRegistry.SICKLY_DRAGON_MEAL.get()
                || item == com.example.dragonmaid.item.ModItems.BUCKTHORN_DRAGON_MEAL.get()
                || stack.is(HumanoidLife.EXECUTION_TOOLS);
    }

    public static boolean hasPriorityAction(ItemStack stack) {
        return !stack.isEmpty() && (stack.is(PRIORITY_ITEMS) || nativeDragonItem(stack)
                || stack.isEdible() || CUSTOM_ACTION.get(stack.getItem().getClass()));
    }

    /** Route empty-handed humanoid commands around IAF riding, and keep panel and injury handling
     * from consuming a click meant for a held item. */
    public static boolean deferToPlayer(EntityDragonBase dragon, Player player, InteractionHand hand) {
        if (!DragonAccessories.canManage(dragon, player)) return false;
        if (!player.isShiftKeyDown()) return canCycleCommand(dragon) && player.getMainHandItem().isEmpty()
                && player.getItemInHand(hand).isEmpty();
        if (hand == InteractionHand.MAIN_HAND && player.getMainHandItem().isEmpty()
                && !player.getOffhandItem().isEmpty()) return true;
        ItemStack held = player.getItemInHand(hand);
        return HumanoidLife.isInjured(dragon) && !held.isEmpty() && !nativeDragonItem(held)
                && !InjuryRecovery.nativeInteraction(dragon, player, hand);
    }

    public static InteractionResult afterPass(EntityDragonBase dragon, Player player, InteractionResult result) {
        if (result != InteractionResult.PASS || !DragonAccessories.canManage(dragon, player)
                || hasPriorityAction(player.getMainHandItem()) || hasPriorityAction(player.getOffhandItem()))
            return result;
        if (player.isShiftKeyDown()) dragon.openInventory(player);
        else if (!canCycleCommand(dragon)) return result;
        else if (!player.level().isClientSide) cycleCommand(dragon, player);
        return InteractionResult.sidedSuccess(player.level().isClientSide);
    }

    private static void cycleCommand(EntityDragonBase dragon, Player player) {
        int previous = DragonForms.state(dragon).dragonmaid$isCombatInterruptedRest() ? 1 : dragon.getCommand();
        int command = Math.floorMod(previous + 1, 3);
        dragon.setCommand(command);
        String mode = switch (command) {
            case 1 -> "rest";
            case 2 -> "escort";
            default -> "wander";
        };
        player.displayClientMessage(Component.translatable("message.dragonmaid.command." + mode), true);
    }
}
