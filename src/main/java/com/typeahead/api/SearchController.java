package com.typeahead.api;

import com.typeahead.buffer.WriteBuffer;
import com.typeahead.trending.TrendingScorer;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class SearchController {

    public record SearchRequest(String query) {
    }

    private final WriteBuffer buffer;
    private final TrendingScorer trending;

    public SearchController(WriteBuffer buffer, TrendingScorer trending) {
        this.buffer = buffer;
        this.trending = trending;
    }

    @PostMapping("/search")
    public ResponseEntity<Map<String, String>> search(
            @RequestBody(required = false) SearchRequest request) {

        String query = Inputs.normalize(request == null ? null : request.query());
        if (query.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "empty query"));
        }

        buffer.add(query);
        trending.record(query);
        return ResponseEntity.ok(Map.of("message", "Searched"));
    }
}
