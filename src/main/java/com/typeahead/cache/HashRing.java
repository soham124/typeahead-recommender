package com.typeahead.cache;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.CRC32;

public final class HashRing {

    private final int virtualNodes;
    private final TreeMap<Long, String> ring = new TreeMap<>();

    public HashRing(int virtualNodes) {
        this.virtualNodes = virtualNodes;
    }

    public void addNode(String name) {
        for (int i = 0; i < virtualNodes; i++) {
            ring.put(hash(name + "#" + i), name);
        }
    }

    public void removeNode(String name) {
        ring.values().removeIf(name::equals);
    }

    public String getNode(String key) {
        if (ring.isEmpty()) {
            return "";
        }
        Map.Entry<Long, String> entry = ring.ceilingEntry(hash(key));
        if (entry == null) {
            entry = ring.firstEntry();
        }
        return entry.getValue();
    }

    private static long hash(String value) {
        CRC32 crc = new CRC32();
        crc.update(value.getBytes(StandardCharsets.UTF_8));
        return crc.getValue();
    }
}
