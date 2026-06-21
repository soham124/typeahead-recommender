package com.typeahead.cache;

import com.typeahead.index.Suggestion;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class DistributedCache {

    private final HashRing ring;
    private final Map<String, CacheNode> nodes = new LinkedHashMap<>();

    public DistributedCache(int nodeCount, int virtualNodes, long ttlMillis, int capacity) {
        this.ring = new HashRing(virtualNodes);
        for (int i = 0; i < nodeCount; i++) {
            String name = "node" + i;
            ring.addNode(name);
            nodes.put(name, new CacheNode(name, ttlMillis, capacity));
        }
    }

    public List<Suggestion> get(String prefix) {
        return nodeFor(prefix).get(prefix);
    }

    public void put(String prefix, List<Suggestion> suggestions) {
        nodeFor(prefix).put(prefix, suggestions);
    }

    public Map<String, Object> debug(String prefix) {
        CacheNode node = nodeFor(prefix);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("prefix", prefix);
        out.put("node", node.name());
        out.put("hit", node.peek(prefix));
        return out;
    }

    public List<CacheNodeStats> allStats() {
        List<CacheNodeStats> out = new ArrayList<>(nodes.size());
        for (CacheNode node : nodes.values()) {
            out.add(node.stats());
        }
        return out;
    }

    private CacheNode nodeFor(String prefix) {
        return nodes.get(ring.getNode(prefix));
    }
}
