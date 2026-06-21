package com.typeahead.index;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class Trie {

    private static final Comparator<Suggestion> RANK =
            Comparator.comparingLong(Suggestion::count).reversed()
                    .thenComparing(Suggestion::query);

    private final Node root = new Node();
    private final int topK;

    public Trie(int topK) {
        this.topK = topK;
    }

    public void insert(String query, long count) {
        Node node = root;
        for (int i = 0; i < query.length(); i++) {
            char c = query.charAt(i);
            Node next = node.children.get(c);
            if (next == null) {
                next = new Node();
                node.children.put(c, next);
            }
            node = next;
        }
        node.self = new Suggestion(query, count);
    }

    public void build() {
        compute(root);
    }

    private List<Suggestion> compute(Node node) {
        if (node.self == null && node.children.size() == 1) {
            Node only = node.children.values().iterator().next();
            node.top = compute(only);
            return node.top;
        }

        List<Suggestion> pool = new ArrayList<>();
        for (Node child : node.children.values()) {
            pool.addAll(compute(child));
        }
        if (node.self != null) {
            pool.add(node.self);
        }

        pool.sort(RANK);
        node.top = pool.size() > topK
                ? List.copyOf(pool.subList(0, topK))
                : List.copyOf(pool);
        return node.top;
    }

    public List<Suggestion> search(String prefix) {
        Node node = root;
        for (int i = 0; i < prefix.length(); i++) {
            Node next = node.children.get(prefix.charAt(i));
            if (next == null) {
                return List.of();
            }
            node = next;
        }
        return node.top;
    }

    private static final class Node {
        final Map<Character, Node> children = new HashMap<>(2);
        Suggestion self;
        List<Suggestion> top = List.of();
    }
}
