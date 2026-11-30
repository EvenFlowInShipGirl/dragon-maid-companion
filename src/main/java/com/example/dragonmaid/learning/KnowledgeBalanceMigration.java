package com.example.dragonmaid.learning;

import com.electronwill.nightconfig.core.CommentedConfig;

/** Legacy entry point: an old default may be an intentional pack setting, so never replace it.
 * Forge supplies defaults only for missing keys. The old revision key remains in the spec. */
public final class KnowledgeBalanceMigration {

    private KnowledgeBalanceMigration() {}

    public static boolean migrate(CommentedConfig data) {
        // A value equal to an old default may still be an intentional pack setting.
        // Forge adds missing keys from the spec; never rewrite an existing value.
        return false;
    }

}
