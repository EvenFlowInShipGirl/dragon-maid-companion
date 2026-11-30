package com.example.dragonmaid.compat;

import com.aizistral.enigmaticlegacy.handlers.SuperpositionHandler;
import com.example.dragonmaid.item.ModItems;
import java.util.function.BooleanSupplier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurioItem;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;

public final class OldWorldEnderCompat {
    private static final ThreadLocal<ItemStack> RESTORING_SEAL = new ThreadLocal<>();

    private OldWorldEnderCompat() {}

    public static boolean available() {
        return ModList.get().isLoaded("enigmaticlegacy") && ModList.get().isLoaded("curios");
    }

    public static void register(IEventBus modBus) {
        if (available()) Loaded.register(modBus);
    }

    public static boolean wearsCursedRing(Player player) {
        return available() && Loaded.wearsCursedRing(player);
    }

    public static double sufferingFraction(Player player) {
        return available() ? Loaded.sufferingFraction(player) : 0;
    }

    public static ItemStack equippedSeal(Player player) {
        return available() ? Loaded.equippedSeal(player) : ItemStack.EMPTY;
    }

    public static boolean validateRestoredSeal(ItemStack stack, BooleanSupplier validate) {
        ItemStack previous = RESTORING_SEAL.get();
        RESTORING_SEAL.set(stack);
        try {
            return validate.getAsBoolean();
        } finally {
            if (previous == null) RESTORING_SEAL.remove();
            else RESTORING_SEAL.set(previous);
        }
    }

    // None of the optional API types escape this class.
    private static final class Loaded {
        private static void register(IEventBus modBus) {
            modBus.addListener(Loaded::setup);
        }

        private static void setup(FMLCommonSetupEvent event) {
            event.enqueueWork(() -> CuriosApi.registerCurio(ModItems.OLD_WORLD_ENDER_SEAL.get(), new ICurioItem() {
                @Override
                public boolean canEquip(SlotContext slot, ItemStack stack) {
                    return !slot.cosmetic() && slot.identifier().equals("charm")
                            && slot.entity() instanceof Player player
                            && (RESTORING_SEAL.get() == stack || wearsCursedRing(player));
                }
            }));
        }

        private static boolean wearsCursedRing(Player player) {
            return SuperpositionHandler.isTheCursedOne(player);
        }

        private static double sufferingFraction(Player player) {
            return SuperpositionHandler.getSufferingFraction(player);
        }

        private static ItemStack equippedSeal(Player player) {
            var charms = CuriosApi.getCuriosInventory(player).resolve()
                    .flatMap(inventory -> inventory.getStacksHandler("charm"))
                    .map(ICurioStacksHandler::getStacks).orElse(null);
            if (charms == null) return ItemStack.EMPTY;
            for (int slot = 0; slot < charms.getSlots(); slot++) {
                ItemStack stack = charms.getStackInSlot(slot);
                if (stack.is(ModItems.OLD_WORLD_ENDER_SEAL.get())) {
                    return wearsCursedRing(player) ? stack : ItemStack.EMPTY;
                }
            }
            return ItemStack.EMPTY;
        }
    }
}
