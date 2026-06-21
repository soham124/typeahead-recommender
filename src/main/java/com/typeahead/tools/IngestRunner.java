package com.typeahead.tools;

import com.typeahead.store.QueryStore;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class IngestRunner {

    private static final int CHUNK = 5_000;

    public static void run(String[] args) {
        String file = argValue(args, "--file");
        if (file == null) {
            System.err.println("need --file=path/to/aol.txt");
            System.exit(1);
        }

        QueryStore store = QueryStore.fromEnv();
        store.initSchema();

        Map<String, Integer> counts = new HashMap<>();
        long start = System.currentTimeMillis();
        long lineNo = 0;

        try (BufferedReader reader = Files.newBufferedReader(Path.of(file), StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                lineNo++;
                if (lineNo == 1) {
                    continue;
                }
                int firstTab = line.indexOf('\t');
                if (firstTab < 0) {
                    continue;
                }
                int secondTab = line.indexOf('\t', firstTab + 1);
                String raw = secondTab < 0
                        ? line.substring(firstTab + 1)
                        : line.substring(firstTab + 1, secondTab);
                String query = raw.trim().toLowerCase(Locale.ROOT);
                if (query.isEmpty() || query.equals("-")) {
                    continue;
                }
                counts.merge(query, 1, Integer::sum);
            }
        } catch (IOException e) {
            throw new IllegalStateException("read failed: " + e.getMessage(), e);
        }

        System.out.println("read " + (lineNo - 1) + " lines, " + counts.size()
                + " unique queries in " + (System.currentTimeMillis() - start) + "ms");

        Map<String, Integer> chunk = new HashMap<>(CHUNK * 2);
        long written = 0;
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            chunk.put(entry.getKey(), entry.getValue());
            if (chunk.size() >= CHUNK) {
                store.upsertCounts(chunk);
                written += chunk.size();
                chunk = new HashMap<>(CHUNK * 2);
            }
        }
        if (!chunk.isEmpty()) {
            store.upsertCounts(chunk);
            written += chunk.size();
        }

        System.out.println("wrote " + written + " unique queries to postgres in "
                + (System.currentTimeMillis() - start) + "ms");
        store.close();
    }

    private static String argValue(String[] args, String key) {
        String prefix = key + "=";
        for (String arg : args) {
            if (arg.startsWith(prefix)) {
                return arg.substring(prefix.length());
            }
        }
        return null;
    }

    private IngestRunner() {
    }
}
