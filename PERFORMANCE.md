# Performance Report

All figures come from `scripts/benchmark.sh`, run against the containerized stack
on `localhost:8080`. The script is reproducible: start the stack, run it, get
these numbers.

Setup: 5000 requests per latency test at concurrency 50, using `hey`. Latency is
measured end-to-end from the client, so it includes HTTP, JSON serialization, and
the servlet stack — deliberately the number a real client sees rather than an
internal micro-timing.

## Summary

| Metric | Result |
|---|---|
| p95 latency, cache-hit path | ~9 ms |
| p95 latency, trie path (cache bypassed) | ~6 ms |
| Cache hit rate (repeated-prefix traffic) | 99.9% |
| Write reduction through batching | ~67× (1000 searches → 15 DB rows) |

## 1. Latency

Two paths were measured. The **cache-hit path** hammers one hot prefix, so after
the first request every response is served from the cache. The **trie path** uses
trending mode, which bypasses the cache and computes live from the trie, isolating
the trie walk + rerank.

```
cache-hit path:   p50 4.0ms   p95 9.1ms   p99 43.7ms
trie path:        p50 3.0ms   p95 5.9ms   p99 10.3ms
```

Two things stand out, and they are related.

First, the **trie path is actually faster than the cache path at every
percentile**, which is the opposite of what a cache is "supposed" to do. The
reason is what each path does to shared state. A trie read touches nothing
mutable — the trie is fully built at startup and never written to again, so reads
run completely in parallel with no lock. A cache read, by contrast, mutates the
owning node's map on every hit: it reorders the entry for LRU and may evict an
expired one, so the node guards its map with a monitor. Under 50 concurrent
requests aimed at the *same* hot prefix, they all route to the same node and
serialize on that one lock. That serialization is the whole story of the gap, and
it is sharpest in the tail (p99 43.7ms vs 10.3ms).

Second, this is an honest illustration that **the cache earns its place
architecturally, not as a local speedup**. Over an in-memory trie there is nothing
to accelerate — the trie is already microsecond-class — so adding a synchronized
lookup in front can only cost. The cache's value is the distribution layer
(consistent hashing across nodes) and the buffer it would provide if the backing
store were slow or remote, e.g. a real database over the network. On one machine
with an in-memory index, fronting it with a cache is measurably a small loss, and
saying so is more useful than pretending otherwise.

(These are Spring Boot / Tomcat figures from inside a container, with JIT warm-up
and GC included in the tail. Single-digit-millisecond p95 with the full dataset
loaded is well within "low latency" for a typeahead. A lighter HTTP layer or a
non-reordering recency scheme on the cache node would tighten the tail; the lock,
not the framework, dominates it here.)

## 2. Cache hit rate

Driving repeated popular prefixes (`goog`, `map`, `ebay`, `yaho`, 200 requests
each):

```
node0:  398 hits / 2 misses   (size 2)
node1: 5202 hits / 2 misses   (size 1)
node2:  199 hits / 2 misses   (size 2)
aggregate: 99.9% (5799 / 5805)
```

The rate is very high by construction: a small set of prefixes is repeated, so
after the first miss each is cached and every later request hits. That is
realistic for head queries (a few prefixes carry most traffic) but optimistic for
the long tail, where diverse, rarely-repeated prefixes would miss far more. The
takeaway is that the cache works and serves repeats from memory; the exact
percentage is a function of the access pattern, not a property of the system.

The per-node split also shows the ring routing: `node1` happened to own the
hottest prefix (`goog`) and so did the bulk of the work. With only four distinct
keys the load is lumpy — exactly the small-sample unevenness that virtual nodes
smooth out as the number of distinct keys grows.

## 3. Write reduction through batching

Submitting 1000 searches across only 5 distinct queries, then letting the buffer
flush:

```
searches received: 1000
db flushes:           3
rows written:        15
reduction:          ~67×
```

1000 submissions became 15 database rows. The mechanism is aggregation: repeated
queries are tallied in memory and collapsed into one increment per query per
flush, so the database sees one write per *distinct* query rather than one per
search. The run flushed 3 times (the 5-second timer fired twice during the
sequential submissions), so each of the 5 queries was written 3 times — 15 rows.
Had everything fit in one flush window it would have been 5 rows (200×); had it
spanned more flushes, more rows. Either way the point holds: write volume to the
durable store is decoupled from search volume and scales with *distinct queries
per flush interval*, not with raw traffic.

## Trade-offs reflected in these numbers

- **Cache:** trades a small latency cost (a per-node monitor lock, contended on hot
  prefixes) for a distribution layer that does not pay off locally but is the
  correct shape at scale. Reported honestly — a local loss, a clear architectural
  purpose.
- **Batching:** trades durability for write reduction. The ~67–200× fewer writes
  cost whatever sits unflushed if the process is hard-killed. Acceptable for ranking
  data; clean shutdown flushes to shrink the window.
- **Immutable trie:** trades a one-time build cost for lock-free, fully-parallel
  reads — which is why the trie path is the fastest path in the table. The right
  trade for a workload where reads vastly outnumber writes.
