package com.typeahead.api;

import com.typeahead.cache.CacheNodeStats;
import com.typeahead.cache.DistributedCache;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
public class CacheController {

    private final DistributedCache cache;

    public CacheController(DistributedCache cache) {
        this.cache = cache;
    }

    @GetMapping("/cache/debug")
    public Map<String, Object> debug(
            @RequestParam(name = "prefix", required = false, defaultValue = "") String prefix) {
        return cache.debug(Inputs.normalize(prefix));
    }

    @GetMapping("/cache/stats")
    public List<CacheNodeStats> stats() {
        return cache.allStats();
    }
}
