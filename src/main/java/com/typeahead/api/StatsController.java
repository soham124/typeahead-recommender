package com.typeahead.api;

import com.typeahead.buffer.WriteBuffer;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class StatsController {

    private final WriteBuffer buffer;

    public StatsController(WriteBuffer buffer) {
        this.buffer = buffer;
    }

    @GetMapping("/stats")
    public Map<String, Long> stats() {
        return buffer.stats();
    }
}
