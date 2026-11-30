package com.example.dragonmaid.client;

/** Optional config editors can keep translated presentation separate from saved keys/comments. */
public interface ConfigEntryLanguage {
    String dragonmaid$entryPath();
    void dragonmaid$languageKey(String key);
}
