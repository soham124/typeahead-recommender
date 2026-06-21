package com.typeahead.cache;

public record CacheNodeStats(String name, int size, long hits, long misses) {
}
