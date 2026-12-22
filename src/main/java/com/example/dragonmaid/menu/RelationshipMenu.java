package com.example.dragonmaid.menu;

import com.example.dragonmaid.data.CompanionAffinity;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.network.AccessoryMenuAction;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.item.ItemStack;

public final class RelationshipMenu extends AbstractContainerMenu {
    public static final int OPEN = 6;
    private final EntityDragonBase dragon;
    private final Player viewer;
    // Container data uses a signed short on the wire. 200.00 fits as 20000.
    private int hundredths = -1;

    public RelationshipMenu(int id, Inventory inventory, FriendlyByteBuf buffer) {
        this(id, inventory, readDragon(inventory, buffer));
    }

    public RelationshipMenu(int id, Inventory inventory, EntityDragonBase dragon) {
        super(ModMenus.RELATIONSHIP.get(), id);
        this.dragon = dragon;
        viewer = inventory.player;
        addDataSlot(new DataSlot() {
            @Override public int get() {
                return viewer instanceof ServerPlayer && stillValid(viewer)
                        ? (int)Math.round(CompanionAffinity.value(dragon) * 100) : hundredths;
            }

            @Override public void set(int value) {
                hundredths = value;
            }
        });
    }

    private static EntityDragonBase readDragon(Inventory inventory, FriendlyByteBuf buffer) {
        var entity = inventory.player.level().getEntity(buffer.readVarInt());
        var uuid = buffer.readUUID();
        return entity instanceof EntityDragonBase dragon && dragon.getUUID().equals(uuid) ? dragon : null;
    }

    public EntityDragonBase dragon() { return dragon; }
    public int hundredths() { return hundredths; }

    @Override public boolean stillValid(Player player) {
        return player == viewer && DragonForms.canManage(dragon, player);
    }

    @Override public boolean clickMenuButton(Player player, int button) {
        if (!(player instanceof ServerPlayer serverPlayer) || player.containerMenu != this || !stillValid(player))
            return false;
        return switch (button) {
            case 1 -> { dragon.openInventory(player); yield true; }
            case 2 -> AccessoryMenuAction.openKnowledge(serverPlayer, dragon);
            case 3 -> AccessoryMenuAction.open(serverPlayer, dragon);
            case 4 -> AccessoryMenuAction.transform(serverPlayer, dragon);
            default -> false;
        };
    }

    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }
}
