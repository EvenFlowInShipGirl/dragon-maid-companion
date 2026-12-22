package com.example.dragonmaid.network;

import com.example.dragonmaid.client.CombatSettingsScreen;
import com.example.dragonmaid.combat.CombatLists;
import com.example.dragonmaid.combat.CombatLists.Rule;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.menu.*;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.ForgeRegistries;

public final class CombatListMessages {
    private CombatListMessages() {}

    public static void register() {
        DragonNetwork.CHANNEL.registerMessage(20, Edit.class, Edit::encode, Edit::decode, Edit::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        DragonNetwork.CHANNEL.registerMessage(21, View.class, View::encode, View::decode, View::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    // A read requests a snapshot. Writes change just one entry or the independent patrol flag.
    public enum Action { READ, RESTRICT, UNRESTRICT, SET }
    public record Edit(int menuId, UUID uuid, Action action, ResourceLocation id, Rule rule) {
        void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(menuId).writeUUID(uuid).writeEnum(action);
            if (action == Action.SET) buf.writeResourceLocation(id).writeEnum(rule);
        }
        static Edit decode(FriendlyByteBuf buf) {
            int menu = buf.readVarInt();
            UUID uuid = buf.readUUID();
            Action action = buf.readEnum(Action.class);
            return action == Action.SET ? new Edit(menu, uuid, action, buf.readResourceLocation(), buf.readEnum(Rule.class))
                    : new Edit(menu, uuid, action, null, null);
        }

        public CombatLists applyFor(ServerPlayer player) {
            if (player == null || player.containerMenu.containerId != menuId) return null;
            var menu = player.containerMenu;
            EntityDragonBase dragon;
            if (menu instanceof DragonDetailsMenu details) dragon = details.dragonmaid$viewDragon();
            else if (menu instanceof KnowledgeMenu knowledge) dragon = knowledge.dragon();
            else if (menu instanceof AccessoryMenu equipment) dragon = equipment.dragon();
            else if (menu instanceof RelationshipMenu relationship) dragon = relationship.dragon();
            else return null;
            if (!DragonForms.canManage(dragon, player) || !dragon.getUUID().equals(uuid) || !menu.stillValid(player))
                return null;
            CombatLists lists = CombatLists.of(dragon);
            switch (action) {
                case READ -> { return lists; }
                case RESTRICT, UNRESTRICT -> lists.exclusive(action == Action.RESTRICT);
                case SET -> {
                    var registry = ForgeRegistries.ENTITY_TYPES;
                    if (rule != Rule.DEFAULT && (!registry.containsKey(id) || !CombatLists.selectable(registry.getValue(id))))
                        return null;
                    lists.set(id, rule);
                }
            }
            var target = dragon.getTarget();
            if (target != null && !com.example.dragonmaid.combat.HumanoidTargetGoal.isEnemy(dragon, target)) {
                dragon.setTarget(null);
                dragon.getNavigation().stop();
                dragon.setBreathingFire(false);
            }
            return lists;
        }

        void handle(Supplier<NetworkEvent.Context> context) {
            var ctx = context.get();
            ctx.enqueueWork(() -> {
                var player = ctx.getSender();
                if (player == null) return;
                var lists = applyFor(player);
                if (lists != null && action != Action.READ) return;
                CompoundTag data = new CompoundTag();
                if (lists != null) lists.save(data);
                DragonNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                        new View(menuId, uuid, lists != null, data));
            });
            ctx.setPacketHandled(true);
        }
    }

    public record View(int menuId, UUID uuid, boolean valid, CompoundTag data) {
        void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(menuId).writeUUID(uuid).writeBoolean(valid);
            buf.writeNbt(data);
        }
        static View decode(FriendlyByteBuf buf) {
            return new View(buf.readVarInt(), buf.readUUID(), buf.readBoolean(), buf.readNbt());
        }
        void handle(Supplier<NetworkEvent.Context> context) {
            var ctx = context.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> CombatSettingsScreen.receive(this)));
            ctx.setPacketHandled(true);
        }
    }
}
