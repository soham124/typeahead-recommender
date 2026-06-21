package com.typeahead.tools;

import com.typeahead.cache.HashRing;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class RingTest {

    public static void run() {
        HashRing ring = new HashRing(100);
        ring.addNode("node0");
        ring.addNode("node1");
        ring.addNode("node2");

        List<String> prefixes = List.of(
                "goog", "ip", "java", "map", "ebay", "yahoo",
                "amaz", "face", "twit", "red", "net", "you");

        System.out.println("--- with 3 nodes ---");
        Map<String, String> before = new HashMap<>();
        for (String prefix : prefixes) {
            String owner = ring.getNode(prefix);
            before.put(prefix, owner);
            System.out.printf("%-6s -> %s%n", prefix, owner);
        }

        ring.addNode("node3");
        System.out.println();
        System.out.println("--- after adding node3 ---");
        int moved = 0;
        for (String prefix : prefixes) {
            String owner = ring.getNode(prefix);
            String previous = before.get(prefix);
            if (owner.equals(previous)) {
                System.out.printf("%-6s -> %s (same)%n", prefix, owner);
            } else {
                moved++;
                System.out.printf("%-6s -> %s (MOVED from %s)%n", prefix, owner, previous);
            }
        }

        System.out.println();
        System.out.printf("%d of %d prefixes moved when adding a node (~1/N expected)%n",
                moved, prefixes.size());
    }

    private RingTest() {
    }
}
