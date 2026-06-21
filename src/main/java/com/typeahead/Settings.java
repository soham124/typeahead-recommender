package com.typeahead;

public final class Settings {

    public static final int TOP_K = 10;
    public static final int CACHE_NODES = 3;
    public static final int CACHE_VNODES = 100;
    public static final long CACHE_TTL_MILLIS = 60_000L;
    public static final int CACHE_CAPACITY = 1_000;
    public static final int BUFFER_MAX_DISTINCT = 1_000;
    public static final long BUFFER_FLUSH_MILLIS = 5_000L;
    public static final long TRENDING_HALF_LIFE_MILLIS = 30_000L;
    public static final double TRENDING_WEIGHT = 5_000.0;

    private Settings() {
    }
}
