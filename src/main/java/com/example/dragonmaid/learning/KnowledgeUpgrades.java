package com.example.dragonmaid.learning;

import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Map;
import java.util.HashSet;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;

/** Knowledge is cumulative; advancement books may be paid in separate learning sessions. */
public final class KnowledgeUpgrades {
    /** Preserve historical save ranks even though this release opens only the first three. */
    public static final int MAX_LEVEL = Knowledge.MAX_LEVEL;
    public static final int CURRENT_MAX_LEVEL = Knowledge.CURRENT_MAX_LEVEL;
    private static final Map<Integer, Requirement> REQUIREMENTS = new ConcurrentHashMap<>();
    private static final Map<Item, Function<ItemStack, ListTag>> BOOK_CARRIERS = new ConcurrentHashMap<>();

    public enum BookKind { REGULAR, CURSE, UNKNOWN, UNSUPPORTED, INVALID }

    /** bookCount is the number of separate primary book slots; cursedBookCount uses its own slot. */
    public record Requirement(int minimumKnowledge, int knowledgeCost, int bookCount, int cursedBookCount,
            Predicate<ItemStack> bookPredicate) {
        public Requirement {
            if (minimumKnowledge < 0 || minimumKnowledge > Knowledge.MAX_KNOWLEDGE
                    || knowledgeCost < 0 || knowledgeCost > minimumKnowledge
                    || bookCount < 0 || bookCount > 2 || cursedBookCount < 0 || cursedBookCount > 1) {
                throw new IllegalArgumentException("Invalid knowledge advancement requirement");
            }
            Objects.requireNonNull(bookPredicate);
        }

        /** Retained for integrations that previously supplied one explicitly selected book. */
        public Requirement(int minimumKnowledge, int knowledgeCost, int bookCount,
                Predicate<ItemStack> bookPredicate) {
            this(minimumKnowledge, knowledgeCost, bookCount, 0, bookPredicate);
        }
    }

    /** Learning reaches the first rank automatically; it never uses the advancement book slots. */
    private static final Requirement FIRST_LEVEL =
            new Requirement(Knowledge.HUMAN_THRESHOLD, 0, 0, 0, stack -> false);

    private KnowledgeUpgrades() {}

    public static void registerDefaults() {
        register(2, new Requirement(Knowledge.SECOND_THRESHOLD, 0, 1, 0, KnowledgeUpgrades::isNonCursedBook));
        register(3, new Requirement(Knowledge.LEARNING_MAX, 0, 2, 1, KnowledgeUpgrades::isNonCursedBook));
    }

    public static void register(int targetLevel, Requirement requirement) {
        if (targetLevel < 2 || targetLevel > MAX_LEVEL) throw new IllegalArgumentException("Invalid knowledge level");
        if (REQUIREMENTS.putIfAbsent(targetLevel, Objects.requireNonNull(requirement)) != null) {
            throw new IllegalArgumentException("Knowledge advancement already registered: " + targetLevel);
        }
    }

    public static void unregister(int targetLevel) { REQUIREMENTS.remove(targetLevel); }

    public static Requirement nextRequirement(EntityDragonBase dragon) {
        if (dragon == null) return null;
        int rank = DragonForms.state(dragon).dragonmaid$getKnowledgeLevel();
        return rank == 0 ? FIRST_LEVEL : REQUIREMENTS.get(rank + 1);
    }

    public static boolean available(EntityDragonBase dragon) { return nextRequirement(dragon) != null; }

    public static int learningLimit(EntityDragonBase dragon) {
        if (dragon == null) return Knowledge.HUMAN_THRESHOLD;
        Requirement next = nextRequirement(dragon);
        if (next != null) return Math.max(Knowledge.HUMAN_THRESHOLD, next.minimumKnowledge());
        var state = DragonForms.state(dragon);
        int limit = Math.max(Knowledge.HUMAN_THRESHOLD, state.dragonmaid$getKnowledge());
        // A completed rank retains its cumulative goal, including saves with unusual low experience.
        for (var entry : REQUIREMENTS.entrySet()) {
            if (entry.getKey() <= state.dragonmaid$getKnowledgeLevel())
                limit = Math.max(limit, entry.getValue().minimumKnowledge());
        }
        return limit;
    }

    /**
     * Opt-in adapter for another mod's actual book item. Return every stored enchantment as id/lvl
     * compounds, including unknown entries, so the shared registry and curse checks remain authoritative.
     * The reader receives a copy and must be deterministic. Enchanted equipment is never opted in implicitly.
     */
    public static void registerBookCarrier(Item item, Function<ItemStack, ListTag> reader) {
        Objects.requireNonNull(item);
        Objects.requireNonNull(reader);
        if (item == Items.ENCHANTED_BOOK || BOOK_CARRIERS.putIfAbsent(item, reader) != null)
            throw new IllegalArgumentException("Book carrier already registered");
    }

    public static void unregisterBookCarrier(Item item) { BOOK_CARRIERS.remove(item); }

    public static boolean isBookCandidate(ItemStack stack) {
        return !stack.isEmpty() && (stack.is(Items.ENCHANTED_BOOK) || BOOK_CARRIERS.containsKey(stack.getItem()));
    }

    /** Experience from a whole enchanted book; invalid or inaccessible books return zero.
     * Upgrade-book classification remains separate and retains its existing save compatibility. */
    static int bookLearningExperience(ItemStack stack, int knowledgeLevel) {
        if (knowledgeLevel < 1 || !isBookCandidate(stack)) return 0;
        ListTag entries;
        if (stack.is(Items.ENCHANTED_BOOK)) {
            CompoundTag tag = stack.getTag();
            if (tag == null || !(tag.get("StoredEnchantments") instanceof ListTag list)) return 0;
            entries = list;
        } else {
            Function<ItemStack, ListTag> reader = BOOK_CARRIERS.get(stack.getItem());
            if (reader == null) return 0;
            try {
                entries = reader.apply(stack.copy());
            } catch (RuntimeException invalidData) {
                return 0;
            }
        }
        if (entries == null || entries.isEmpty() || entries.getElementType() != Tag.TAG_COMPOUND) return 0;

        long total = 0;
        var seen = new HashSet<ResourceLocation>();
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i);
            if (!entry.contains("id", Tag.TAG_STRING) || !(entry.get("lvl") instanceof NumericTag levelTag)) return 0;
            ResourceLocation id = ResourceLocation.tryParse(entry.getString("id"));
            if (id == null || !seen.add(id)) return 0;
            var enchantment = ForgeRegistries.ENCHANTMENTS.getValue(id);
            double level = levelTag.getAsDouble();
            if (enchantment == null || !Double.isFinite(level) || level < 1 || level != Math.floor(level)) return 0;
            if (enchantment.isCurse() && knowledgeLevel < 2) return 0;
            int maxLevel = enchantment.getMaxLevel();
            if (maxLevel < 1) return 0;
            int amount;
            if (enchantment.isCurse() || maxLevel == 1) {
                amount = 60;
            } else if (maxLevel == 2) {
                // Knockback and other two-level enchantments have their own lower first tier.
                // Above their normal maximum, retain the existing ten-level limit and growth.
                amount = level == 1 ? 20 : (int) (25 * Math.min(level, 10));
            } else if (maxLevel <= 5) {
                amount = Math.max(15, (int) Math.round(60.0 * Math.min(level, 10) / maxLevel));
            } else {
                // Registered enchantments with other level caps use a predictable fallback.
                amount = 50;
            }
            total += amount;
            // A book worth more than the entire storage capacity cannot be credited in full.
            if (total > Knowledge.MAX_KNOWLEDGE) return 0;
        }
        return (int) total;
    }

    public static BookKind bookKind(ItemStack stack) {
        if (stack.isEmpty()) return BookKind.INVALID;
        ListTag entries;
        if (stack.is(Items.ENCHANTED_BOOK)) {
            CompoundTag tag = stack.getTag();
            if (tag == null || !tag.contains("StoredEnchantments")) return BookKind.INVALID;
            if (!(tag.get("StoredEnchantments") instanceof ListTag list)) return BookKind.UNKNOWN;
            entries = list;
        } else {
            Function<ItemStack, ListTag> reader = BOOK_CARRIERS.get(stack.getItem());
            if (reader == null) return BookKind.UNSUPPORTED;
            try {
                entries = reader.apply(stack.copy());
            } catch (RuntimeException invalidData) {
                return BookKind.UNKNOWN;
            }
            if (entries == null) return BookKind.UNKNOWN;
        }
        if (entries.isEmpty()) return BookKind.INVALID;
        if (entries.getElementType() != Tag.TAG_COMPOUND) return BookKind.UNKNOWN;
        boolean regular = false, curse = false;
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i);
            if (!entry.contains("id", Tag.TAG_STRING) || !entry.contains("lvl", Tag.TAG_ANY_NUMERIC))
                return BookKind.UNKNOWN;
            ResourceLocation id = ResourceLocation.tryParse(entry.getString("id"));
            if (id == null || !ForgeRegistries.ENCHANTMENTS.containsKey(id)) return BookKind.UNKNOWN;
            var enchantment = ForgeRegistries.ENCHANTMENTS.getValue(id);
            if (enchantment == null) return BookKind.UNKNOWN;
            // Inspect every registered id before ignoring non-positive levels: unknown entries cannot hide
            // behind a valid ordinary enchantment or an already encountered curse.
            if (entry.getInt("lvl") <= 0) continue;
            if (enchantment.isCurse()) curse = true;
            else regular = true;
        }
        return curse ? BookKind.CURSE : regular ? BookKind.REGULAR : BookKind.INVALID;
    }

    public static boolean acceptsBook(ItemStack stack) {
        BookKind kind = bookKind(stack);
        return kind == BookKind.REGULAR || kind == BookKind.CURSE;
    }

    public static boolean isNonCursedBook(ItemStack stack) { return bookKind(stack) == BookKind.REGULAR; }

    public static boolean isCursedBook(ItemStack stack) { return bookKind(stack) == BookKind.CURSE; }

    public record Progress(int regular, int curse) {}
    private static final Progress NO_PROGRESS = new Progress(0, 0);
    public record Contribution(int regularA, int regularB, int curse) {
        public int regular() { return regularA + regularB; }
        public boolean empty() { return regular() + curse == 0; }
    }

    public static Progress progress(EntityDragonBase dragon) {
        Requirement requirement = nextRequirement(dragon);
        if (dragon == null || requirement == null) return NO_PROGRESS;
        var state = DragonForms.state(dragon);
        String key = Integer.toString(state.dragonmaid$getKnowledgeLevel() + 1);
        CompoundTag all = state.dragonmaid$getKnowledgeProgress();
        if (!all.contains(key, Tag.TAG_COMPOUND)) return NO_PROGRESS;
        CompoundTag saved = all.getCompound(key);
        return new Progress(Math.max(0, Math.min(requirement.bookCount(), saved.getInt("Regular"))),
                Math.max(0, Math.min(requirement.cursedBookCount(), saved.getInt("Curse"))));
    }

    private static boolean mayAdvance(EntityDragonBase dragon) {
        return dragon != null && !dragon.level().isClientSide && dragon.isAlive() && !dragon.isModelDead()
                && !dragon.isRemoved() && DragonForms.state(dragon).dragonmaid$getKnowledgeLevel() >= 1
                && nextRequirement(dragon) != null;
    }

    /** Take only books still owed for this target rank; never count the same physical stack twice. */
    public static Contribution contribution(EntityDragonBase dragon, ItemStack regularA, ItemStack regularB, ItemStack curse) {
        Requirement requirement = nextRequirement(dragon);
        if (requirement == null || DragonForms.state(dragon).dragonmaid$getKnowledgeLevel() < 1)
            return new Contribution(0, 0, 0);
        Progress paid = progress(dragon);
        int missing = requirement.bookCount() - paid.regular();
        int a = missing > 0 && matchesPrimary(requirement, regularA) ? 1 : 0;
        int b = missing > a && regularB != regularA && matchesPrimary(requirement, regularB) ? 1 : 0;
        int c = requirement.cursedBookCount() > paid.curse() && isCursedBook(curse)
                && (a == 0 || curse != regularA) && (b == 0 || curse != regularB) ? 1 : 0;
        return new Contribution(a, b, c);
    }

    public static boolean canLearnBooks(EntityDragonBase dragon, ItemStack regularA, ItemStack regularB, ItemStack curse) {
        return mayAdvance(dragon) && !contribution(dragon, regularA, regularB, curse).empty();
    }

    public static boolean canUpgradeAt(EntityDragonBase dragon, int knowledge,
            ItemStack regularA, ItemStack regularB, ItemStack curse) {
        if (!mayAdvance(dragon)) return false;
        Requirement requirement = nextRequirement(dragon);
        Progress paid = progress(dragon);
        Contribution incoming = contribution(dragon, regularA, regularB, curse);
        return knowledge >= requirement.minimumKnowledge()
                && paid.regular() + incoming.regular() >= requirement.bookCount()
                && paid.curse() + incoming.curse() >= requirement.cursedBookCount();
    }

    public static boolean canUpgrade(EntityDragonBase dragon, ItemStack regularA, ItemStack regularB, ItemStack curse) {
        return dragon != null && canUpgradeAt(dragon, DragonForms.state(dragon).dragonmaid$getKnowledge(),
                regularA, regularB, curse);
    }

    private static boolean matchesPrimary(Requirement requirement, ItemStack stack) {
        return acceptsBook(stack) && requirement.bookPredicate().test(stack);
    }

    private static void consumeAndRecord(EntityDragonBase dragon, Contribution incoming,
            ItemStack regularA, ItemStack regularB, ItemStack curse) {
        Progress paid = progress(dragon);
        regularA.shrink(incoming.regularA()); regularB.shrink(incoming.regularB()); curse.shrink(incoming.curse());
        CompoundTag saved = new CompoundTag();
        saved.putInt("Regular", paid.regular() + incoming.regular());
        saved.putInt("Curse", paid.curse() + incoming.curse());
        var state = DragonForms.state(dragon);
        state.dragonmaid$getKnowledgeProgress().put(Integer.toString(state.dragonmaid$getKnowledgeLevel() + 1), saved);
        if (com.example.dragonmaid.BuildFeatures.RECALL) com.example.dragonmaid.recall.RecallTracking.changed(dragon);
    }

    /** Material progress is durable entity state even if knowledge is not ready yet. */
    public static boolean learnBooks(EntityDragonBase dragon, ItemStack regularA, ItemStack regularB, ItemStack curse) {
        if (!canLearnBooks(dragon, regularA, regularB, curse)) return false;
        consumeAndRecord(dragon, contribution(dragon, regularA, regularB, curse), regularA, regularB, curse);
        tryUpgrade(dragon, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY);
        return true;
    }

    /** Caller validates ownership and the live menu; all material validation finishes before any shrink. */
    public static boolean tryUpgrade(EntityDragonBase dragon, ItemStack regularA, ItemStack regularB, ItemStack curse) {
        if (!canUpgrade(dragon, regularA, regularB, curse)) return false;
        var state = DragonForms.state(dragon);
        int nextLevel = state.dragonmaid$getKnowledgeLevel() + 1;
        Requirement requirement = REQUIREMENTS.get(nextLevel);
        Contribution incoming = contribution(dragon, regularA, regularB, curse);
        if (!incoming.empty()) consumeAndRecord(dragon, incoming, regularA, regularB, curse);
        if (requirement.knowledgeCost() > 0)
            state.dragonmaid$setKnowledge(state.dragonmaid$getKnowledge() - requirement.knowledgeCost());
        state.dragonmaid$setKnowledgeLevel(nextLevel);
        state.dragonmaid$getKnowledgeProgress().remove(Integer.toString(nextLevel));
        return true;
    }

    public static boolean tryUpgrade(EntityDragonBase dragon, ItemStack book) {
        return tryUpgrade(dragon, book, ItemStack.EMPTY, ItemStack.EMPTY);
    }
}
