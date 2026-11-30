package com.example.dragonmaid.learning;

import com.example.dragonmaid.DragonMaidConfig;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** One material whitelist for insertion, shift-click transfer and server-side learning. */
public final class KnowledgeMaterials {
    private KnowledgeMaterials() {}

    public static boolean accepts(ItemStack stack) {
        return !stack.isEmpty() && (stack.is(Items.BOOK) || stack.is(Items.EXPERIENCE_BOTTLE)
                || stack.is(IafItemRegistry.MANUSCRIPT.get()));
    }

    public static int experience(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        if (stack.is(Items.BOOK)) return DragonMaidConfig.BOOK_EXPERIENCE.get();
        if (stack.is(Items.EXPERIENCE_BOTTLE)) return DragonMaidConfig.EXPERIENCE_BOTTLE_EXPERIENCE.get();
        if (stack.is(IafItemRegistry.MANUSCRIPT.get())) return DragonMaidConfig.MANUSCRIPT_EXPERIENCE.get();
        return 0;
    }

    /** Learning enchanted books requires a sufficiently knowledgeable dragon. */
    public static boolean accepts(ItemStack stack, int knowledgeLevel) {
        return accepts(stack) || KnowledgeUpgrades.bookLearningExperience(stack, knowledgeLevel) > 0;
    }

    /** Per-item experience. A return of zero also means this dragon cannot learn the item. */
    public static int experience(ItemStack stack, int knowledgeLevel) {
        if (accepts(stack)) return experience(stack);
        return KnowledgeUpgrades.bookLearningExperience(stack, knowledgeLevel);
    }
}
