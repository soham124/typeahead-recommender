package com.typeahead.api;

import com.typeahead.Settings;
import com.typeahead.cache.DistributedCache;
import com.typeahead.index.Suggestion;
import com.typeahead.index.Trie;
import com.typeahead.trending.TrendingScorer;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class SuggestController {

    private final Trie trie;
    private final DistributedCache cache;
    private final TrendingScorer trending;

    public SuggestController(Trie trie, DistributedCache cache, TrendingScorer trending) {
        this.trie = trie;
        this.cache = cache;
        this.trending = trending;
    }

    @GetMapping("/suggest")
    public List<Suggestion> suggest(
            @RequestParam(name = "q", required = false, defaultValue = "") String q,
            @RequestParam(name = "mode", required = false, defaultValue = "") String mode) {

        String prefix = Inputs.normalize(q);
        if (prefix.isEmpty()) {
            return List.of();
        }

        if ("trending".equals(mode)) {
            return trending.rerank(trie.search(prefix), Settings.TRENDING_WEIGHT);
        }

        List<Suggestion> cached = cache.get(prefix);
        if (cached != null) {
            return cached;
        }
        List<Suggestion> suggestions = trie.search(prefix);
        cache.put(prefix, suggestions);
        return suggestions;
    }
}
