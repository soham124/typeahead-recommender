# Design Document — Search Typeahead

## Premise

A typeahead is overwhelmingly a *read* system. The user fires a read on every
keystroke; a submitted search — the only write — is comparatively rare, and the
ranking it feeds tolerates being a little behind. That imbalance is the premise
the rest of this document keeps returning to: spend effort making reads cheap,
and let writes be lazy, aggregated, and slightly approximate. Wherever a choice
below looks elaborate, it is almost always buying cheaper reads or laxer writes.

## Dataset

The data is the AOL query log (Kaggle's "AOL User Session Collection"):
https://www.kaggle.com/datasets/dineshydv/aol-user-session-collection-500k —
about 20 million genuine search events logged over three months in 2006. It is
the most realistic large corpus of human-typed queries that is freely available.

Each log row is a search *event* (anonymous id, query, timestamp, clicked
result). The assignment wants `(query, count)`, and a log has events rather than
counts, so the count is produced by aggregation: normalize, group, tally.
Normalization lowercases, trims, and discards the `-` placeholder the log uses
for a blank query (otherwise it tops the chart as noise). One file of ~3.6M
events reduces to ~1.24M distinct queries, well over the 100k floor.

A word on the log's reputation: it was retracted in 2006 because *user-level*
sessions could be re-identified. That risk lives in the user/session columns,
all of which are dropped at ingest time — only the bare query string is kept, so
nothing identifying is ever stored.

## Stores, and why there are four

| Store | Where | Durable | Responsibility |
|---|---|---|---|
| PostgreSQL | disk | yes | authoritative `(query, count)` |
| Trie | heap | no | fast prefix lookup, rebuilt at startup |
| Distributed cache | heap | no | finished answers for hot prefixes |
| Write buffer | heap | no | aggregate submissions, flush in bulk |

They are not duplicates of one another; each has a single responsibility.
PostgreSQL is the only thing that survives a restart, so it is the truth. The
trie is a *derived* read structure — fast but disposable, rebuilt from the truth
on boot. The cache is a thin shortcut over the trie for prefixes that repeat. The
buffer exists only to keep the write path off PostgreSQL's back. The relationship
to defend in one line: **the trie is a volatile index of the durable table** —
read speed and durability are separate concerns and get separate structures. The
admitted cost is that between a write and the next flush, the trie lags the table
slightly; for ranking suggestions that staleness is invisible.

## Read path

This executes on every keystroke, so it is the part that has to be fast.

### Trie, and per-prefix top-K

The requirement is "all completions of a prefix, ranked, top ten, instantly."
Scanning a flat list per keystroke does not scale; a sorted array is awkward to
maintain and does nothing for ranking. A trie reaches the subtree for `ip` in two
character steps irrespective of corpus size, and it absorbs new queries by adding
a few nodes rather than reshuffling anything.

The ranking shortcut is the important half. Rather than gathering and sorting all
descendants of a prefix on every read, **each trie node carries its own already
-sorted top ten**, computed once after the bulk load. A read is then "descend to
the node, return the stored list" — no per-request sorting, no matter how broad
the prefix. The work shifts to build time, which is exactly where a read-heavy
system wants it. I keep the list materialized at every node because read latency,
not memory, is the constraint here; if memory ever mattered more, the move would
be to materialize only shallow, high-traffic nodes and recompute deep, rare ones
on demand.

(Two build-time economies keep a 1.24M-query trie inside a sane heap without
altering the design: a query owns a single immutable `Suggestion` that every
ancestor list references rather than copies, and a non-branching run of nodes
shares one top-K list by reference.)

### Cache ahead of the trie

A cache fronts the trie so most reads never walk it. The flow is: route the
prefix to its owning cache node; on a hit, return the stored list; on a miss,
walk the trie, store the result under a TTL, and return it. Entries expire two
ways — a **TTL** marks an entry stale and the next read recomputes it (lazy, no
sweeper thread), and an **LRU bound** per node evicts the least-recently-used
prefix when the node is full. TTL is the primary freshness mechanism rather than
explicit invalidation: ranking suggestions can be a few seconds stale unnoticed,
and a TTL needs no cross-component bookkeeping.

## Write path

Persisting every submission individually would drown PostgreSQL in tiny writes —
the precise pressure this design avoids. Submissions instead accumulate in an
in-memory buffer that *aggregates*: a thousand searches for `iphone` in one window
become a single `+1000`, so PostgreSQL sees one row per distinct query per flush
rather than one row per search. The buffer flushes on whichever fires first — a
periodic timer (nothing waits forever) or a cap on distinct queries (a spike can
not grow it unbounded) — and it swaps in a fresh tally before persisting so
concurrent submissions are never dropped.

The price is durability: a hard kill loses the unflushed tally, since it lived
only in memory. For ranking counts that is an acceptable loss — a few dropped
increments do not move any suggestion. For money or orders the decision would
invert (a write-ahead log, or synchronous commits), and that dependence on
context is the actual lesson. The graceful-shutdown path flushes first to shrink
the loss window; a WAL or a shorter interval would shrink it further at the cost
of some aggregation.

## Distributing the cache

The brief requires the cache split across nodes with consistent hashing picking
owners. Candidly, one in-process map would suffice at this size — distribution
earns its keep in production for capacity, throughput, and fault isolation, none
of which bite a local demo. It is built distributed to make the pattern concrete
on something observable. The nodes are *logical*: each is an object owning its own
map, and the ring simply names which object owns a prefix; in production each
would be a separate process or a Redis instance and the routing would be
unchanged.

Plain modulo (`hash % N`) breaks the instant N changes: the divisor shifts and
nearly every key relocates, cold-starting the whole cache and stampeding the
trie. Consistent hashing places nodes and keys on a hash ring and gives each key
to the next node clockwise, so adding or removing a node relocates only that
node's arc — roughly 1/N of keys. To stop arcs from coming out lopsided, each
physical node is scattered across many **virtual** positions, which evens the
load and, on node loss, spreads the orphaned keys across all survivors instead of
one neighbour. The implementation hashes with CRC32 into a `TreeMap`, and an
owner lookup is the map's ceiling entry (wrapping to the first when past the end)
— a clean O(log V) on the ring. `GET /cache/debug` surfaces the owner and hit/miss
for any prefix, and the `ringtest` tool shows the ~1/N relocation directly.

## Trending

All-time count is the baseline ranking. Recency is the enhancement: a query
surging *now* should be able to overtake an all-time leader even with a smaller
lifetime total. The hazard the brief highlights is that a short burst must not
rank highly *forever*, which rules out `count + recentCount` — that bonus never
fades. The recency signal must decay.

The mechanism is **exponential time decay**. Each query stores one decaying score
and the instant it was last seen. A new search decays the stored score up to now,
then adds a fixed boost:

```
dt    = now - lastSeen
score = score * exp(-lambda * dt) + boost
```

Ranking decays the score to now (no boost) and blends:

```
final = count + weight * recencyScore
```

Exponential decay is chosen for a concrete reason: it is *memoryless / composable*
— decaying once over a long gap equals decaying in small steps — which is the
only thing that lets one number per query stand in for the entire history of
searches. Any other curve would force keeping that history. The boost is fixed at
1 because `weight` rescales the whole recency term, so tuning lives in two knobs:
the half-life (how fast a trend fades) and `weight` (how far it can climb).

Because the trending order shifts with the clock rather than only with new
searches, caching it would serve stale rankings immediately. So the trending path
**skips the cache** and reranks live from the trie, while the default path stays
cached and count-ranked. The two ranking modes thus run side by side, and the
recompute cost is confined to requests that actually ask for recency.

The five points the brief asks to address: recent searches are tracked as a
single decaying score per query; recent activity enters ranking through the
weighted recency term; a brief spike cannot over-rank permanently because the term
decays to zero once activity stops; the cache stays correct because trending
bypasses it entirely; and the trade-offs are freshness against latency (live
recompute vs. a stale cache) and freshness against complexity (a flat count is
trivial, decay has more moving parts).

## Concurrency model

Because this runs on the JVM with a servlet thread pool, several requests touch
shared state at once, and the design picks a different tactic per structure
rather than one blanket lock:

- **Trie** — fully populated at startup and never mutated afterward, so reads
  need no synchronization at all. Effective immutability buys lock-free,
  fully-parallel reads on the hottest path.
- **Cache node** — its map mutates on reads (LRU reordering, TTL eviction) and
  writes, so each node guards its own map with a monitor. Confining a lock to one
  node keeps contention local; under heavy traffic to a single hot prefix the
  owning node's lock is the natural serialization point (see PERFORMANCE.md).
- **Write buffer** — a short critical section swaps the tally map, and the
  counters are atomics; the actual database write happens outside the lock.
- **Trending** — a concurrent map with an atomic compute-update per query.

## Packaging

Everything is containerized so a marker runs it with one command. The application
and PostgreSQL are separate Compose services on a shared network; the app takes
its database coordinates (`JDBC_URL`, `DB_USER`, `DB_PASSWORD`) from the
environment, which is what lets the identical artifact talk to `localhost:5433`
on a laptop and `postgres:5432` inside the network. A single jar carries three
entrypoints chosen by the first argument — the server, the `ingest` loader, and
the `ringtest` demo — and Compose's one-off `ingest` service (behind a profile)
mounts the dataset, loads it, and exits. The app creates its table on boot, so the
stack starts cleanly even before any data is loaded.

## At real scale

Most of the distribution here is illustrative, and it is more honest to say so
than to dress a single-box demo as a cluster. At scale the cache nodes become
separate processes or Redis, the trie is sharded or replaced by a dedicated
suggestion service, and the buffer becomes a durable queue. The structures above
are the right shapes for that world; the demo just runs them in one JVM so the
mechanics can be watched and explained.
