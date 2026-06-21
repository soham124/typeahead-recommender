package com.typeahead.buffer;

import com.typeahead.store.QueryStore;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

public final class WriteBuffer implements AutoCloseable {

    private final QueryStore store;
    private final int maxDistinct;
    private final ScheduledExecutorService scheduler;
    private final Object lock = new Object();

    private Map<String, Integer> counts = new HashMap<>();

    private final AtomicLong searchesReceived = new AtomicLong();
    private final AtomicLong flushCount = new AtomicLong();
    private final AtomicLong rowsWritten = new AtomicLong();

    public WriteBuffer(QueryStore store, int maxDistinct, long flushIntervalMillis) {
        this.store = store;
        this.maxDistinct = maxDistinct;
        this.scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "write-buffer-flush");
            thread.setDaemon(true);
            return thread;
        });
        this.scheduler.scheduleAtFixedRate(this::flush,
                flushIntervalMillis, flushIntervalMillis, TimeUnit.MILLISECONDS);
    }

    public void add(String query) {
        searchesReceived.incrementAndGet();
        boolean full;
        synchronized (lock) {
            counts.merge(query, 1, Integer::sum);
            full = counts.size() >= maxDistinct;
        }
        if (full) {
            flush();
        }
    }

    public void flush() {
        Map<String, Integer> batch;
        synchronized (lock) {
            if (counts.isEmpty()) {
                return;
            }
            batch = counts;
            counts = new HashMap<>();
        }
        flushCount.incrementAndGet();
        rowsWritten.addAndGet(batch.size());
        try {
            store.upsertCounts(batch);
        } catch (RuntimeException e) {
            System.err.println("buffer flush failed (" + batch.size() + " queries lost): " + e.getMessage());
        }
    }

    public Map<String, Long> stats() {
        Map<String, Long> out = new LinkedHashMap<>();
        out.put("searches_received", searchesReceived.get());
        out.put("db_flushes", flushCount.get());
        out.put("rows_written", rowsWritten.get());
        return out;
    }

    @Override
    public void close() {
        scheduler.shutdown();
        flush();
    }
}
