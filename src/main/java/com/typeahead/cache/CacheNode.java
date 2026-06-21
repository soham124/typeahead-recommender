package com.typeahead.cache;

import com.typeahead.index.Suggestion;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class CacheNode {

    private record Slot(List<Suggestion> suggestions, long expiresAt) {
    }

    private final String name;
    private final long ttlMillis;
    private final LinkedHashMap<String, Slot> store;

    private long hits;
    private long misses;

    public CacheNode(String name, long ttlMillis, int capacity) {
        this.name = name;
        this.ttlMillis = ttlMillis;
        this.store = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Slot> eldest) {
                return size() > capacity;
            }
        };
    }

    public synchronized List<Suggestion> get(String prefix) {
        Slot slot = store.get(prefix);
        if (slot == null) {
            misses++;
            return null;
        }
        if (System.currentTimeMillis() > slot.expiresAt()) {
            store.remove(prefix);
            misses++;
            return null;
        }
        hits++;
        return slot.suggestions();
    }

    public synchronized void put(String prefix, List<Suggestion> suggestions) {
        store.put(prefix, new Slot(suggestions, System.currentTimeMillis() + ttlMillis));
    }

    public synchronized boolean peek(String prefix) {
        Slot slot = store.get(prefix);
        return slot != null && System.currentTimeMillis() <= slot.expiresAt();
    }

    public synchronized CacheNodeStats stats() {
        return new CacheNodeStats(name, store.size(), hits, misses);
    }

    public String name() {
        return name;
    }
}
