package com.example.dragonmaid.compat;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import org.slf4j.Logger;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Ownership and direct-family relationships shared by targeting, damage and rescue. */
public final class CompanionRelations {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final UUID NIL_UUID = new UUID(0, 0);

    private CompanionRelations() {}

    /** The players whose dragons should defend this companion; this does not include the victim itself. */
    public static Set<UUID> protectedOwners(LivingEntity entity) {
        // NFF Girls implements this vanilla interface even when its mob still implements Enemy.
        // No NFF classes, optional dependencies or registry-wide exclusions are needed.
        if (entity instanceof OwnableEntity ownable) {
            UUID owner = ownable.getOwnerUUID();
            if (valid(owner)) return Set.of(owner);
        }
        if (!(entity.level() instanceof ServerLevel level)) return Set.of();
        McaApi mca = McaHolder.API;
        return mca == null ? Set.of() : mca.protectedOwners(entity, level);
    }

    public static boolean isAlly(EntityDragonBase dragon, LivingEntity candidate) {
        if (candidate == dragon || dragon.isAlliedTo(candidate)) return true;
        UUID ownerId = dragon.getOwnerUUID();
        if (valid(ownerId) && ownerId.equals(candidate.getUUID())) return true;
        LivingEntity owner = dragon.getOwner();
        if (owner != null && owner.isAlliedTo(candidate)) return true;
        Set<UUID> companionOwners = protectedOwners(candidate);
        if (valid(ownerId) && companionOwners.contains(ownerId)) return true;
        if (owner != null) {
            for (UUID companionOwnerId : companionOwners) {
                LivingEntity companionOwner = candidate.level().getPlayerByUUID(companionOwnerId);
                if (companionOwner != null && owner.isAlliedTo(companionOwner)) return true;
            }
        }
        return false;
    }

    private static boolean valid(UUID uuid) {
        return uuid != null && !NIL_UUID.equals(uuid);
    }

    private static final class McaHolder {
        // Parsed once and only when a server-side non-ownable entity needs classification.
        private static final McaApi API = McaApi.find();
    }

    /** Optional MCA 1.20.1 API. Only existing direct family entries are read. */
    private static final class McaApi {
        private final Class<?> villagerType;
        private final Method getTree;
        private final Method getOrEmpty;
        private final Method isPlayer;
        private final Method father;
        private final Method mother;
        private final Method children;
        private final Method partner;
        private final Method relationshipState;
        private final Method isMarried;
        private boolean reportedFailure;

        private McaApi(Class<?> villagerType, Class<?> treeType, Class<?> nodeType,
                       Class<?> relationshipType) throws NoSuchMethodException {
            this.villagerType = villagerType;
            getTree = treeType.getMethod("get", ServerLevel.class);
            getOrEmpty = treeType.getMethod("getOrEmpty", UUID.class);
            isPlayer = nodeType.getMethod("isPlayer");
            father = nodeType.getMethod("father");
            mother = nodeType.getMethod("mother");
            children = nodeType.getMethod("children");
            partner = nodeType.getMethod("partner");
            relationshipState = nodeType.getMethod("getRelationshipState");
            isMarried = relationshipType.getMethod("isMarried");
        }

        private static McaApi find() {
            ClassLoader loader = CompanionRelations.class.getClassLoader();
            try {
                return new McaApi(
                        Class.forName("net.mca.entity.VillagerEntityMCA", false, loader),
                        Class.forName("net.mca.server.world.data.FamilyTree", false, loader),
                        Class.forName("net.mca.server.world.data.FamilyTreeNode", false, loader),
                        Class.forName("net.mca.entity.ai.relationship.RelationshipState", false, loader));
            } catch (ClassNotFoundException absent) {
                return null;
            } catch (ReflectiveOperationException | LinkageError | RuntimeException incompatible) {
                LOGGER.debug("MCA direct-family integration is unavailable for this API", incompatible);
                return null;
            }
        }

        private Set<UUID> protectedOwners(LivingEntity entity, ServerLevel level) {
            // Do not grant a family exemption to hostile zombie villagers or other MCA creatures.
            if (!villagerType.isInstance(entity)) return Set.of();
            try {
                Object tree = getTree.invoke(null, level);
                Object node = node(tree, entity.getUUID());
                if (node == null) return Set.of();
                Set<UUID> related = new HashSet<>();
                addUuid(related, father.invoke(node));
                addUuid(related, mother.invoke(node));
                Object childIds = children.invoke(node);
                if (childIds instanceof Iterable<?> ids) {
                    for (Object childId : ids) addUuid(related, childId);
                }
                Object state = relationshipState.invoke(node);
                if (state != null && Boolean.TRUE.equals(isMarried.invoke(state))) {
                    addUuid(related, partner.invoke(node));
                }
                Set<UUID> playerIds = new HashSet<>();
                for (UUID relative : related) {
                    Object relativeNode = node(tree, relative);
                    if (relativeNode != null && Boolean.TRUE.equals(isPlayer.invoke(relativeNode))) {
                        playerIds.add(relative);
                    }
                }
                return Set.copyOf(playerIds);
            } catch (ReflectiveOperationException | LinkageError | RuntimeException unavailable) {
                // Unsupported versions or incomplete external data must not break combat.
                if (!reportedFailure) {
                    reportedFailure = true;
                    LOGGER.debug("Could not read an MCA direct-family relationship", unavailable);
                }
                return Set.of();
            }
        }

        private Object node(Object tree, UUID uuid) throws ReflectiveOperationException {
            Object result = getOrEmpty.invoke(tree, uuid);
            return result instanceof Optional<?> optional ? optional.orElse(null) : null;
        }

        private static void addUuid(Set<UUID> ids, Object value) {
            if (value instanceof UUID uuid && valid(uuid)) ids.add(uuid);
        }
    }
}
