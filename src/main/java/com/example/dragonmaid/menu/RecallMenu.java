package com.example.dragonmaid.menu;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.network.DragonNetwork;
import com.example.dragonmaid.network.RecallRosterMessage;
import com.example.dragonmaid.recall.RecallLedger;
import com.example.dragonmaid.recall.RecallService;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.PacketDistributor;

public final class RecallMenu extends AbstractContainerMenu {
    public static final int PAGE_SIZE = 6;
    public final BlockPos altar;
    private final Player owner;
    private int page;
    private int updateTicks;
    private RecallRosterMessage previous;
    private Component status = Component.empty();
    private boolean pending;
    private long nextRequest;
    public RecallRosterMessage roster;

    public RecallMenu(int id, Inventory inventory, FriendlyByteBuf data) { this(id, inventory, data.readBlockPos()); }
    public RecallMenu(int id, Inventory inventory, BlockPos altar) {
        super(ModMenus.RECALL.get(), id);
        this.altar = altar.immutable();
        this.owner = inventory.player;
    }
    @Override public boolean stillValid(Player player) {
        return player == owner && !player.isSpectator() && player.level().getBlockState(altar).is(DragonMaid.DRAGON_RECALL_ALTAR.get())
                && player.distanceToSqr(altar.getX() + .5, altar.getY() + .5, altar.getZ() + .5) <= 64;
    }
    @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
    @Override public void removed(Player player) {
        if (player instanceof ServerPlayer serverPlayer) RecallService.cancel(serverPlayer);
        super.removed(player);
    }
    @Override public void broadcastChanges() {
        super.broadcastChanges();
        if (owner instanceof ServerPlayer && updateTicks++ % 20 == 0) refresh();
    }
    @Override public boolean clickMenuButton(Player player, int button) {
        if (!(player instanceof ServerPlayer) || !stillValid(player) || button < 0 || button > 2) return false;
        if (button == 0) page = Math.max(0, page - 1);
        if (button == 1) page++;
        refresh(true);
        return true;
    }
    public void recall(ServerPlayer player, UUID dragon, int price) {
        if (player != owner || !stillValid(player)) return;
        if (pending || player.level().getGameTime() < nextRequest) { refresh(true); return; }
        // Only a row actually quoted in this menu can be confirmed.
        if (previous == null || previous.rows().stream().noneMatch(row -> row.id().equals(dragon) && row.cost() == price)) {
            refresh(true); return;
        }
        nextRequest = player.level().getGameTime() + 20;
        RecallService.RequestResult result = RecallService.request(player, altar, dragon, price);
        status = result.message();
        pending = result.status() == RecallService.Status.PENDING;
        refresh(true);
    }
    public void completed(Component result) { pending = false; status = result; refresh(true); }
    public void refresh() { refresh(false); }
    private void refresh(boolean force) {
        if (!(owner instanceof ServerPlayer player) || !stillValid(player)) return;
        List<RecallLedger.Entry> entries = RecallLedger.get(player.serverLevel()).owned(player.getUUID());
        int pages = Math.max(1, (entries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        page = Math.max(0, Math.min(page, pages - 1));
        List<RecallRosterMessage.Row> rows = entries.stream().skip((long) page * PAGE_SIZE).limit(PAGE_SIZE)
                .map(entry -> RecallRosterMessage.Row.from(entry, RecallService.quoteDetails(player, altar, entry.dragon()))).toList();
        RecallRosterMessage next = new RecallRosterMessage(containerId, page, pages, rows, status, pending);
        if (force || !next.equals(previous)) {
            previous = next;
            DragonNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), next);
        }
    }
}
