package com.typeahead;

import com.typeahead.tools.IngestRunner;
import com.typeahead.tools.RingTest;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class TypeaheadApplication {

    public static void main(String[] args) {
        if (args.length > 0 && "ingest".equals(args[0])) {
            IngestRunner.run(args);
            return;
        }
        if (args.length > 0 && "ringtest".equals(args[0])) {
            RingTest.run();
            return;
        }
        SpringApplication.run(TypeaheadApplication.class, args);
    }
}
