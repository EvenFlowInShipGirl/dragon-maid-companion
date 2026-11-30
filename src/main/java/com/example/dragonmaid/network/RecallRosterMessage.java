package com.example.dragonmaid.network;

import com.example.dragonmaid.menu.RecallMenu;
import com.example.dragonmaid.recall.RecallLedger;
import com.example.dragonmaid.recall.RecallQuote;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/** Only compact display fields cross the network, never custody NBT or tokens. */
public record RecallRosterMessage(int menuId, int page, int pages, List<Row> rows, Component status, boolean pending) {
    public record Row(UUID id, String name, String type, boolean male, int ageTicks, int knowledge,
            int knowledgeLevel, boolean humanoid, boolean injured, RecallLedger.State state, int cost,
            int distance, boolean lastKnown) {
        public static Row from(RecallLedger.Entry e, int cost) {
            return from(e, RecallQuote.unknown(cost));
        }
        public static Row from(RecallLedger.Entry e, RecallQuote quote) {
            String name = e.name().length() > 128 ? e.name().substring(0, 128) : e.name();
            return new Row(e.dragon(), name, e.type(), e.male(), e.ageTicks(), e.knowledge(),
                    e.knowledgeLevel(), e.humanoid(), e.injured(), e.state(), quote.cost(),
                    quote.blocks(), quote.lastKnown());
        }
    }
    public static void encode(RecallRosterMessage message, FriendlyByteBuf out) {
        out.writeVarInt(message.menuId); out.writeVarInt(message.page); out.writeVarInt(message.pages);
        out.writeVarInt(message.rows.size());
        for (Row r : message.rows) {
            out.writeUUID(r.id); out.writeUtf(r.name, 128); out.writeUtf(r.type, 256); out.writeBoolean(r.male);
            out.writeVarInt(r.ageTicks); out.writeVarInt(r.knowledge); out.writeVarInt(r.knowledgeLevel);
            out.writeBoolean(r.humanoid); out.writeBoolean(r.injured); out.writeEnum(r.state); out.writeVarInt(r.cost);
            out.writeVarInt(r.distance); out.writeBoolean(r.lastKnown);
        }
        out.writeComponent(message.status); out.writeBoolean(message.pending);
    }
    public static RecallRosterMessage decode(FriendlyByteBuf in) {
        int id = in.readVarInt(), page = in.readVarInt(), pages = in.readVarInt(), count = in.readVarInt();
        if (count < 0 || count > RecallMenu.PAGE_SIZE) throw new IllegalArgumentException("Recall page too large");
        List<Row> rows = new ArrayList<>(count);
        for (int i = 0; i < count; i++) rows.add(new Row(in.readUUID(), in.readUtf(128), in.readUtf(256),
                in.readBoolean(), in.readVarInt(), in.readVarInt(), in.readVarInt(), in.readBoolean(),
                in.readBoolean(), in.readEnum(RecallLedger.State.class), in.readVarInt(), in.readVarInt(), in.readBoolean()));
        return new RecallRosterMessage(id, page, pages, List.copyOf(rows), in.readComponent(), in.readBoolean());
    }
    public static void handle(RecallRosterMessage message, Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.example.dragonmaid.client.RecallScreen.receive(message)));
        context.setPacketHandled(true);
    }
}
