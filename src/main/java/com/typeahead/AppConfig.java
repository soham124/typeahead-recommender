package com.typeahead;

import com.typeahead.buffer.WriteBuffer;
import com.typeahead.cache.DistributedCache;
import com.typeahead.index.Trie;
import com.typeahead.store.QueryStore;
import com.typeahead.trending.TrendingScorer;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AppConfig {

    @Bean(destroyMethod = "close")
    public QueryStore queryStore() {
        QueryStore store = QueryStore.fromEnv();
        store.initSchema();
        return store;
    }

    @Bean
    public Trie trie(QueryStore store) {
        Trie trie = new Trie(Settings.TOP_K);
        long start = System.currentTimeMillis();
        long loaded = store.loadAll(qc -> trie.insert(qc.query(), qc.count()));
        trie.build();
        System.out.println("loaded " + loaded + " queries, built trie in "
                + (System.currentTimeMillis() - start) + "ms");
        return trie;
    }

    @Bean
    public DistributedCache distributedCache() {
        return new DistributedCache(Settings.CACHE_NODES, Settings.CACHE_VNODES,
                Settings.CACHE_TTL_MILLIS, Settings.CACHE_CAPACITY);
    }

    @Bean(destroyMethod = "close")
    public WriteBuffer writeBuffer(QueryStore store) {
        return new WriteBuffer(store, Settings.BUFFER_MAX_DISTINCT, Settings.BUFFER_FLUSH_MILLIS);
    }

    @Bean
    public TrendingScorer trendingScorer() {
        return new TrendingScorer(Settings.TRENDING_HALF_LIFE_MILLIS);
    }
}
