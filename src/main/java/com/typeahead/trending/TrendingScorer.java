package com.typeahead.trending;

import com.typeahead.index.Suggestion;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class TrendingScorer {

    private static final double BOOST = 1.0;
    private static final int SCORE = 0;
    private static final int LAST_SEEN = 1;

    private final Map<String, double[]> scores = new ConcurrentHashMap<>();
    private final double lambda;

    public TrendingScorer(long halfLifeMillis) {
        this.lambda = Math.log(2) / (halfLifeMillis / 1000.0);
    }

    public void record(String query) {
        long now = System.currentTimeMillis();
        scores.compute(query, (key, current) -> {
            if (current == null) {
                return new double[] { BOOST, now };
            }
            double decayed = current[SCORE] * decay(now - (long) current[LAST_SEEN]);
            return new double[] { decayed + BOOST, now };
        });
    }

    public double scoreAt(String query, long now) {
        double[] current = scores.get(query);
        if (current == null) {
            return 0.0;
        }
        return current[SCORE] * decay(now - (long) current[LAST_SEEN]);
    }

    public List<Suggestion> rerank(List<Suggestion> items, double weight) {
        long now = System.currentTimeMillis();
        Map<String, Double> finals = new HashMap<>(items.size() * 2);
        for (Suggestion item : items) {
            finals.put(item.query(), item.count() + weight * scoreAt(item.query(), now));
        }
        List<Suggestion> ranked = new ArrayList<>(items);
        ranked.sort(Comparator
                .comparingDouble((Suggestion s) -> finals.get(s.query())).reversed()
                .thenComparing(Suggestion::query));
        return ranked;
    }

    private double decay(long dtMillis) {
        return Math.exp(-lambda * (dtMillis / 1000.0));
    }
}
