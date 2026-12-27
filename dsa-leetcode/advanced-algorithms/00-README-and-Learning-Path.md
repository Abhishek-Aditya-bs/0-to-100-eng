# Advanced Algorithms: README and Learning Path

> **Where this sits.** This is doc 00 of a 27-document suite about the
> algorithms that run in **infrastructure**, not the ones that run in
> **interviews**. It assumes you can already invert a binary tree, write a
> two-pointer sweep in your sleep, and reason about a distributed system at
> 03:00. It assumes nothing about sketches, succinct structures, or why your
> p99 dashboard and your load balancer's p99 dashboard disagree.
>
> Two sibling folders draw its boundaries.
> [Leetcode](../advanced-patterns/README.md) owns **interview
> patterns**: segment trees, HLD, digit DP — structures that exist to solve a
> stated problem in 40 minutes.
> [Mathematics-and-Statistics](../Mathematics-and-Statistics/00-README-and-Learning-Path.md)
> owns the **probability and concentration bounds** this suite spends. That
> suite derives Chernoff once; this one cites it and moves on. Section 6
> draws both seams precisely, with links.
>
> **Punchline:** LeetCode teaches you to find *an* algorithm that is correct.
> This suite teaches you to pick an algorithm that is **wrong on purpose, by
> a bounded amount, in exchange for a resource you actually cannot buy** —
> memory, IOPS, tail latency, or a maintenance window.

---

## 1. The problem this suite exists to solve

You are good at your job. You have done 400 LeetCode problems. You can
recognise a monotonic stack from twelve feet away. Then you get handed a
real system and hit a class of problem that your practice never produced,
because on LeetCode the input is 10^5 elements and it fits in RAM and the
answer is exact and nobody asks what happens when it does not.

Here is the honest list of what that wall looks like:

```
  SYMPTOMS THAT ARE ACTUALLY ALGORITHM GAPS
  ═══════════════════════════════════════════════════════
  ├─ Your dedup service holds 400 GB of Redis SETs and
  │   is the largest line on the infra bill.    → 02, 03
  ├─ The service's p99 dashboard and the proxy's p99
  │   dashboard disagree, and both are correct. → 05
  ├─ You add one node to the cache tier and the hit
  │   rate collapses for 40 minutes.            → 08
  ├─ One shard sits at 90% CPU, nine sit at 30%, and
  │   the hash is "uniform".                    → 09, 04
  ├─ A tenant's regex rule pins a WAF worker at 100%
  │   CPU and keeps it there.                   → 19
  ├─ RAG recall@10 falls from 0.94 to 0.71 the day you
  │   add a metadata filter.                    → 14
  ├─ Compaction eats 60% of your disk IOPS and nobody
  │   can derive why it is 60 and not 6.        → 17
  ├─ Your limiter is "1000 rps"; a client sends 1000
  │   requests in 40 ms and gets all of them.   → 24
  ├─ A job scheduler degrades from O(1) to O(n log n)
  │   somewhere north of 200k live timers.      → 24
  ├─ Your "trending now" list is stable garbage: the
  │   same ten items for six hours.             → 04
  └─ Deduping the training corpus is the longest job in
      the pipeline, by a factor of four.        → 13
```

Eleven symptoms. Not one of them is solved by a faster loop, and not one of
them appears in a coding interview at a company that does not build
infrastructure.

> **Key idea.** Interview algorithms optimise **time given correctness**.
> Infrastructure algorithms optimise **memory, tail latency and churn given
> a bounded, quantified amount of incorrectness**. The second skill is a
> different skill. It has its own vocabulary — error budget, mergeability,
> competitive ratio, write amplification, recall at a QPS — and none of that
> vocabulary shows up in a LeetCode editorial.

**The three trades that define the whole suite.** Every doc here is one of
these three moves, applied to a different problem:

| Trade | You give up | You get back |
|---|---|---|
| Approximate | exactness, by a stated ε | 10–1000× memory, mergeability |
| Randomise | worst-case guarantees | simplicity, no adversary-proof balance |
| Amortise / index | write cost, build time | orders of magnitude on reads |

**Why this matters now, specifically in 2026.** Two forces made this
material go from "nice to know" to "the thing that separates senior from
staff". First, data volumes crossed the line where exact structures stopped
fitting: a web-scale dedup set is not a `HashSet`, it is a filter, and
whoever knows that saves seven figures. Second, retrieval became the core
of AI systems — every RAG stack, every training-data pipeline, every eval
harness is an indexing problem wearing a new hat. The FineWeb corpus is 15
trillion tokens and its most expensive stage is MinHash deduplication, not
model training. That is doc 13, not a GPU problem.

**And the honest third reason.** Infrastructure interviews — databases,
search, storage, CDN, exchange, streaming — have quietly stopped asking
LeetCode-medium. They ask you to size a Bloom filter out loud, explain why
consistent hashing is not enough, or derive why an LSM write-amplifies.
Track I in section 8 exists for exactly that conversation.

---

## 2. The idea in one picture: the error budget

Every algorithm in Parts 1 and 2 is a contract of the same shape. Learn the
shape once and twenty docs become variations.

```
   THE CONTRACT EVERY SKETCH SIGNS
   ═════════════════════════════════════════════════════

     exact answer                approximate answer
     ────────────                ──────────────────
        │                               │
        │  costs O(n) memory            │  costs O(1/ε) or
        │  costs a shuffle to merge     │  O(log 1/δ) memory
        │  costs a full pass to update  │  merges in O(size)
        ▼                               ▼
   ┌──────────┐                  ┌──────────────┐
   │ HashSet  │                  │  sketch      │
   │ 120 GB   │   ──── swap ──►  │  1.2 GB      │
   └──────────┘                  └──────┬───────┘
                                        │
                            ┌───────────┴──────────┐
                            │  and in exchange you │
                            │  now owe the reader  │
                            │  two numbers: ε, δ   │
                            └──────────────────────┘
```

The two numbers are the whole game:

```
   P[ | estimate − truth |  >  ε · scale ]  ≤  δ
```

**Read it as:** the chance that our answer is off by more than an `ε`
fraction of some reference scale is at most `δ`. Everything else — the
register layout, the hash count, the SIMD kernel — is implementation.

- `ε` (epsilon) — the **error parameter**. Sometimes relative to the true
  value (DDSketch, HLL), sometimes relative to the stream length `N`
  (Count-Min). Which one it is relative to is the single most commonly
  misread part of a sketch's paper.
- `δ` (delta) — the **failure probability**: how often the bound itself is
  allowed to be violated. Usually you pay `O(log(1/δ))` for it, which is why
  δ = 10^-6 costs almost nothing more than δ = 10^-3.
- `scale` — the reference quantity. `N` for frequency sketches, the true
  cardinality for HLL, the true quantile value for DDSketch.
- `truth` — what an exact structure with unlimited memory would have said.

> **Key idea.** A sketch is not "roughly right". A sketch is **exactly as
> wrong as you configured it to be, with a proof**. If you cannot state your
> service's ε and δ, you are not using an approximate algorithm, you are
> using a bug that has not fired yet.

**The fourth property nobody teaches: mergeability.** A sketch you can
merge is a distributed system primitive; one you cannot merge is a local
optimisation. Mergeable means the sketch forms a **commutative monoid**:
there is an identity (empty sketch), `merge` is associative and commutative,
and `merge` does not degrade the error bound. That single property is why
sketches work in map-reduce, in a Flink keyed window, in a Prometheus
federation, and in an S3-backed pre-aggregation layer.

```
   MERGEABILITY IS THE WHOLE REASON SKETCHES SCALE

   node A ──► sketch_A ─┐
   node B ──► sketch_B ─┼─► merge ──► one sketch ──► answer
   node C ──► sketch_C ─┘     ▲
                              │
              no shuffle, no re-scan, O(sketch) bytes
              on the wire instead of O(n)
```

> **Java dev note.** Mergeability is exactly the contract your
> `Collector<T, A, R>` demands when you call `.parallelStream()`. A
> `Collector` must supply an identity and an associative `combiner`, or the
> parallel result is garbage. A sketch is a `Collector` whose accumulator
> happens to be 12 KB instead of the whole dataset. If you have ever written
> a custom `Collector` and reasoned about whether `combiner` is associative,
> you have already done the hard part of understanding why HyperLogLog
> merges and a naive top-K does not.

---

## 3. The suite in one picture

Read left-to-right within a part, bottom-up across parts. Part 1 sets the
vocabulary; Part 5 is where it all becomes code you run.

```
  ╔═══════════════════════════════════════════════════════╗
  ║   ADVANCED ALGORITHMS · 27 DOCS · 5 PARTS             ║
  ╚═══════════════════════════════════════════════════════╝

  PART 5 · STRUCTURES AND PRACTICE      ◄── where it lands
  ├─ 23  Concurrent and cache-conscious structures
  ├─ 24  Timing wheels, rate limiters, schedulers
  ├─ 25  Persistent and versioned structures
  └─ 26  Practice: the lab, the benchmarks, the drills
        ▲        ▲         ▲          ▲
  ══════╪════════╪═════════╪══════════╪═════════════════
        │        │         │          │
  PART 4 · STRINGS AND GRAPHS
  ├─ 18  Suffix arrays, the BWT, the FM-index
  ├─ 19  Multi-pattern matching and regex engines
  ├─ 20  Edit distance, alignment and diff
  ├─ 21  Shortest paths at scale
  └─ 22  Graph analytics: PageRank to community detection
        ▲
  PART 3 · SEARCH AND INDEXING
  ├─ 13  MinHash, SimHash and LSH
  ├─ 14  Vector search: HNSW, IVF-PQ, DiskANN
  ├─ 15  Inverted indexes and top-k evaluation
  ├─ 16  Compressed bitmaps and integer codecs
  └─ 17  LSM-trees, B-trees, write amplification
        ▲
  PART 2 · RANDOMISED AND APPROXIMATION
  ├─ 07  Hash functions at scale
  ├─ 08  Consistent hashing and placement
  ├─ 09  The power of two choices
  ├─ 10  Skip lists, treaps, randomised balance
  ├─ 11  Approximation algorithms and schedulers
  └─ 12  Online algorithms and cache replacement
        ▲
  PART 1 · PROBABILISTIC AND STREAMING  ◄── the vocabulary
  ├─ 01  The error budget: ε, δ, mergeability
  ├─ 02  Bloom filters and the membership family
  ├─ 03  Cardinality: HyperLogLog and successors
  ├─ 04  Frequency and heavy hitters
  ├─ 05  Quantiles: t-digest, DDSketch, KLL
  └─ 06  Streaming sampling
        ▲
  ┌─────┴─────────────────────────────────────────────────┐
  │  00  THIS DOC — map, seams, tracks, the lab           │
  └───────────────────────────────────────────────────────┘
```

Supplement (renders on github.com only; the ASCII above is the source of
truth):

```mermaid
flowchart BT
  P1["Part 1<br/>Probabilistic"] --> P2["Part 2<br/>Randomised"]
  P1 --> P3["Part 3<br/>Indexing"]
  P2 --> P3
  P2 --> P5["Part 5<br/>Structures"]
  P3 --> P4["Part 4<br/>Strings+graphs"]
  P3 --> P5
  P4 --> P5
```

Note the shape: **Parts 2 and 3 are not a stack.** Randomisation feeds
indexing (hashing, LSH) but indexing does not feed randomisation. That
sparseness is what makes the tracks in section 8 legitimate rather than a
polite way of saying "skip stuff".

---

## 4. Why the arc runs in this order

Each part exists because the one below it left a specific hole.

| Part | Hole left below it | What it adds |
|---|---|---|
| 1 Probabilistic | exact structures do not fit | ε/δ contracts, mergeable sketches |
| 2 Randomised | a sketch still has to live somewhere | placement, balance, admission |
| 3 Indexing | you can count, not retrieve | inverted, vector, LSM, bitmap |
| 4 Strings/graphs | not all data is a key-value pair | text, sequences, topology |
| 5 Structures | algorithms assume a machine | concurrency, cache lines, time |

**The one non-obvious ordering choice.** Hash functions (doc 07) sit in
Part 2, *after* the sketches in Part 1 that depend on them. Most curricula
put hashing first. This suite does not, for a deliberate reason: read on its
own, "a good hash spreads keys evenly" is a platitude you will nod at and
forget. Read *after* you have watched a Count-Min sketch produce a
7% overcount because the seed was shared across tenants, "3-independence is
sufficient for Count-Min but not for linear probing" becomes a sentence with
teeth. Doc 01 tells you to treat the hash as an idealised random oracle;
doc 07 tells you exactly when that lie costs you money.

If you cannot stand reading on top of an unexplained primitive, read 07
first. It is self-contained and nothing in Part 1 breaks.

### 4.1 The dependency graph, not just the order

```
   HARD PREREQUISITES  (X ──► Y means "read X before Y")
   ══════════════════════════════════════════════════════

   01 ──► everything in Parts 1–3. It is the vocabulary.

   PROBABILISTIC SPINE
   01 ──► 02 ──┬──► 03
               ├──► 04 ──► 05
               └──► 06

   RANDOMISED SPINE
   07 ──┬──► 08 ──► 09
        ├──► 10
        └──► 13
   11 ──► 12          (both read fine on their own)

   INDEXING SPINE
   15 ──► 16 ──► 17
   13 ──► 14
   16 ──► 18

   STRINGS AND GRAPHS
   18 ──► 19 ──► 20
   21 ──► 22

   STRUCTURES
   10 + 17 ──► 23 ──► 24
   17 ──► 25
   26 tracks whatever you have read. It is a lab, not a read.

   CROSS EDGES (the ones people miss)
   02 ──► 17     04 ──► 12     03 ──► 22
   07 ──► 16     05 ──► 24     16 ──► 15
   09 ──► 24     13 ──► 20     12 ──► 23
```

Six of those cross edges are worth stating outright, because skipping them
produces confident nonsense rather than honest confusion:

| Edge | Why it exists |
|---|---|
| 02 → 17 | An LSM-tree's read path *is* a cascade of Bloom filters. Without doc 02, "why is my point read touching six SSTables" has no answer, and the filter tuning knobs read as noise. |
| 04 → 12 | Caffeine's W-TinyLFU admits an entry by comparing its Count-Min-estimated frequency against the victim's. The best Java cache on the JVM is a frequency sketch with an eviction policy bolted on. |
| 07 → 16 | Roaring's container choice is driven by key density, and key density is whatever your hash function made it. A weak hash turns array containers into bitset containers and quietly triples index size. |
| 05 → 24 | CoDel decides to drop based on a *sojourn-time quantile* over a moving window. If you cannot compute a streaming quantile cheaply, you cannot implement modern queue management. |
| 09 → 24 | Rate limiting in a fleet of N limiters is a balls-in-bins problem. The reason distributed token buckets over-admit by a predictable factor is doc 09's math, not a bug. |
| 13 → 20 | MinHash tells you two documents are *probably* near-duplicates; edit distance tells you *how*. Every production dedup pipeline is LSH for the candidate set and alignment for the verification. |

> **Java dev note.** This "prerequisites are invisible until they are
> load-bearing" shape is the same reason you can ship Spring Boot for years
> without reading the Servlet spec — right up to the afternoon an upstream
> proxy sends `Connection: close` and silently disables your keep-alive
> pool. The graph above is the list of the ones that are load-bearing here.

---

## 5. The full index

### Part 1 · Probabilistic and Streaming

| # | Doc | The question it answers | Ships in |
|---|---|---|---|
| 01 | [The Error Budget](Part-1-Probabilistic-and-Streaming/01-The-Error-Budget.md) | What is ε, δ, mergeability, and how do I put a sketch in a design review without lying? | every sketch below |
| 02 | [Bloom Filters and Membership](Part-1-Probabilistic-and-Streaming/02-Bloom-Filters-and-Membership.md) | "Have I seen this key?" in 9.6 bits instead of 120 bytes — and when to use cuckoo, ribbon, or binary fuse instead | RocksDB, Cassandra, Chrome, Redis 8 |
| 03 | [Cardinality: HyperLogLog and Successors](Part-1-Probabilistic-and-Streaming/03-Cardinality-HyperLogLog-and-Successors.md) | "How many distinct?" in 12 KB, mergeable across 500 shards | Redis, ClickHouse, BigQuery, Druid |
| 04 | [Frequency and Heavy Hitters](Part-1-Probabilistic-and-Streaming/04-Frequency-and-Heavy-Hitters.md) | "How often, and who are the top 100?" without a hash map of every key | Caffeine, Redis TOPK, ad fraud |
| 05 | [Quantile Sketches](Part-1-Probabilistic-and-Streaming/05-Quantile-Sketches.md) | Why averaging p99 is nonsense, and what to store instead | Datadog, Prometheus, OpenTelemetry |
| 06 | [Streaming Sampling](Part-1-Probabilistic-and-Streaming/06-Streaming-Sampling.md) | A uniform sample of an unbounded stream in bounded memory; tail-based trace sampling | OTel Collector, Kafka, log pipelines |

### Part 2 · Randomised and Approximation

| # | Doc | The question it answers | Ships in |
|---|---|---|---|
| 07 | [Hash Functions at Scale](Part-2-Randomised-and-Approximation/07-Hash-Functions-at-Scale.md) | Which hash, how independent, and how a stranger DoSes your `HashMap` | xxHash3, SipHash, rapidhash, JDK |
| 08 | [Consistent Hashing](Part-2-Randomised-and-Approximation/08-Consistent-Hashing.md) | Ring vs rendezvous vs jump vs Maglev, and why your cache hit rate collapsed on scale-out | Envoy, HAProxy, Cassandra, Dynamo |
| 09 | [The Power of Two Choices](Part-2-Randomised-and-Approximation/09-Power-of-Two-Choices.md) | Why sampling two backends beats sampling one by an exponential margin | NGINX, Envoy, gRPC, Finagle |
| 10 | [Skip Lists and Treaps](Part-2-Randomised-and-Approximation/10-Skip-Lists-and-Treaps.md) | Balance without rotations, and why every LSM memtable is a skip list | Redis ZSET, RocksDB, `ConcurrentSkipListMap` |
| 11 | [Approximation Algorithms](Part-2-Randomised-and-Approximation/11-Approximation-Algorithms.md) | Bin packing, set cover, and the guarantees hiding inside your scheduler | Kubernetes, Borg, Nomad, VM placement |
| 12 | [Online Algorithms and Cache Replacement](Part-2-Randomised-and-Approximation/12-Online-Algorithms-and-Cache-Replacement.md) | Competitive ratio; LRU → ARC → TinyLFU → S3-FIFO → SIEVE | Caffeine, memcached, CDN edges |

### Part 3 · Search and Indexing

| # | Doc | The question it answers | Ships in |
|---|---|---|---|
| 13 | [MinHash, SimHash and LSH](Part-3-Search-and-Indexing/13-MinHash-SimHash-and-LSH.md) | Near-duplicate detection over trillions of documents | FineWeb, Common Crawl, plagiarism, CDNs |
| 14 | [Vector Search](Part-3-Search-and-Indexing/14-Vector-Search-HNSW-IVFPQ-DiskANN.md) | HNSW vs IVF-PQ vs DiskANN, recall/QPS/RAM as one budget | pgvector, Lucene, Milvus, Qdrant |
| 15 | [Inverted Indexes and Top-k](Part-3-Search-and-Indexing/15-Inverted-Indexes-and-Top-k.md) | How a search engine skips 99% of the posting list: WAND, MAXSCORE | Lucene, Elasticsearch, OpenSearch, PISA |
| 16 | [Compressed Bitmaps and Integer Codecs](Part-3-Search-and-Indexing/16-Compressed-Bitmaps-and-Integer-Codecs.md) | Roaring, Elias-Fano, PFor: how to store a billion sorted ints and AND them fast | ClickHouse, Druid, Pinot, Spark, Lucene |
| 17 | [LSM-Trees and B-Trees](Part-3-Search-and-Indexing/17-LSM-Trees-and-B-Trees.md) | Read/write/space amplification as one three-way trade you must choose | RocksDB, Cassandra, InnoDB, Postgres |

### Part 4 · Strings and Graphs

| # | Doc | The question it answers | Ships in |
|---|---|---|---|
| 18 | [Suffix Arrays, BWT, FM-Index](Part-4-Strings-and-Graphs/18-Suffix-Arrays-BWT-and-FM-Index.md) | Substring search in a compressed index smaller than the text | genomics aligners, zstd, grep-likes |
| 19 | [Multi-Pattern Matching](Part-4-Strings-and-Graphs/19-Multi-Pattern-Matching.md) | Ten thousand patterns in one pass; why one regex melted a CDN | Suricata, Snort, Cloudflare WAF, RE2 |
| 20 | [Edit Distance and Diff](Part-4-Strings-and-Graphs/20-Edit-Distance-and-Diff.md) | Myers diff, bit-parallel Levenshtein, fuzzy search automata | git, Lucene fuzzy, spell check, CRDT merge |
| 21 | [Shortest Paths at Scale](Part-4-Strings-and-Graphs/21-Shortest-Paths-at-Scale.md) | Dijkstra → A* → landmarks → contraction hierarchies, and live traffic | OSRM, Valhalla, routing APIs, network TE |
| 22 | [Graph Analytics](Part-4-Strings-and-Graphs/22-Graph-Analytics.md) | PageRank, components, Louvain/Leiden, and BSP-style execution | Spark GraphX, Pregel, fraud rings, PYMK |

### Part 5 · Structures and Practice

| # | Doc | The question it answers | Ships in |
|---|---|---|---|
| 23 | [Concurrent and Cache-Conscious Structures](Part-5-Structures-and-Practice/23-Concurrent-and-Cache-Conscious.md) | Lock-free queues, memory reclamation, ART, false sharing, why the cache line is the real unit | JCTools, Disruptor, DuckDB, Bw-tree |
| 24 | [Timing Wheels and Rate Limiters](Part-5-Structures-and-Practice/24-Timing-Wheels-and-Rate-Limiters.md) | O(1) timers at a million deadlines; token bucket vs GCRA vs CoDel | Netty, Kafka purgatory, Envoy, Linux |
| 25 | [Persistent and Versioned Structures](Part-5-Structures-and-Practice/25-Persistent-and-Versioned-Structures.md) | HAMT, copy-on-write B-trees, MVCC, Merkle trees: structural sharing as a systems tool | git, LMDB, Postgres, Cassandra repair |
| 26 | [Practice: Lab and Drills](Part-5-Structures-and-Practice/26-Practice-Lab-and-Drills.md) | Build ten of these in Java, benchmark them honestly with JMH, and answer the interview version out loud | your own repo |

---

## 6. The seams

This suite is deliberately bounded. Three neighbours own material that
would otherwise be duplicated here, and duplication is how a knowledge base
rots — two copies drift, and then you do not know which one is true.

```
  ┌─────────────────────────────────────────────────────┐
  │  Mathematics-and-Statistics                         │
  │  DERIVES:  probability, expectation, variance,      │
  │            Markov / Chebyshev / Chernoff /          │
  │            Hoeffding, Zipf, entropy, SVD            │
  └───────────────────────┬─────────────────────────────┘
                          │  imported, never re-derived
                          ▼
  ┌─────────────────────────────────────────────────────┐
  │  ADVANCED ALGORITHMS   (this suite, 27 docs)        │
  │  SPENDS IT ON:  sketches, hashing, placement,       │
  │                 indexes, strings, graphs, structs   │
  └──────┬────────────────────────────────┬─────────────┘
         │ supplies primitives to         │ supplies to
         ▼                                ▼
  ┌──────────────────┐          ┌──────────────────────┐
  │ System-Design    │          │ LLM-Engineering      │
  │ Distributed-     │          │ retrieval, RAG,      │
  │ Systems-Theory   │          │ corpus dedup, eval   │
  └──────────────────┘          └──────────────────────┘
         ▲
         │  NOT the same axis:
  ┌──────┴──────────────────────────────────────────────┐
  │  Leetcode/  — interview patterns, 40-minute solves  │
  │  Overlaps in *name* (Aho-Corasick, segment trees)   │
  │  but not in *purpose*. Section 6.1.                 │
  └─────────────────────────────────────────────────────┘
```

### 6.1 Seam with `Leetcode/` — interview patterns

The [Leetcode folder](../advanced-patterns/README.md) is not
a weaker version of this one. It is a different axis, and the difference is
worth stating precisely because three topics genuinely appear in both.

| Axis | `Leetcode/` | `Advanced-Algorithms/` |
|---|---|---|
| Input | ≤ 10^6, in RAM, given | unbounded, streaming, adversarial |
| Answer | exact, or it is wrong | approximate with a proven bound |
| Constraint | 40 minutes and a whiteboard | 6 GB of RAM and a p99 SLO |
| Success | accepted | the pager stays quiet at 3× traffic |
| Failure mode | TLE | silent drift, then a bad decision |

**The three genuine overlaps, and who owns what:**

| Topic | `Leetcode/` owns | This suite owns |
|---|---|---|
| Aho-Corasick | building the automaton, failure links, counting matches — see [04-Aho-Corasick-and-Suffix-Automaton](../advanced-patterns/04-Aho-Corasick-and-Suffix-Automaton.md) | why Hyperscan beats it 8× on real traffic, cache behaviour of the goto table, and what an IDS actually deploys (doc 19) |
| Segment trees | lazy propagation, range assign, the whole query zoo — see [01-Segment-Trees](../advanced-patterns/01-Segment-Trees-and-Lazy-Propagation.md) | why production time-series systems use LSM plus pre-aggregation instead, and where segment trees really do ship (doc 16, 25) |
| Suffix automaton | distinct substrings, LCS, the O(n) construction | the compressed-index version — BWT plus FM-index — that fits a genome in less space than the genome (doc 18) |

> **The rule.** If the question is "how do I construct it in 40 minutes",
> the Leetcode folder owns it. If the question is "what does it cost at
> 10^11 items and who ships it", this suite owns it. When both apply, this
> suite links there for construction and spends its pages on cost.

**A note on style.** The Leetcode folder predates the current
[STYLE.md](../STYLE.md) and still contains LaTeX and absolute `file://`
links. That is legacy, not a second standard; it gets converted when those
files are next touched. Everything in this suite follows the current
contract: no LaTeX, ASCII diagrams, 70-character fences.

### 6.2 Seam with `Mathematics-and-Statistics/` — bounds are derived there

This is the hardest seam to hold and the most valuable. **Every
concentration bound used in this suite is derived once, in the math suite,
and cited here.** Not restated. Not "briefly recapped". Cited.

| Tool | Derived in | Spent here on |
|---|---|---|
| Expectation, variance, linearity | [17-Expectation-Variance-and-Concentration](../Mathematics-and-Statistics/Part-3-Probability/17-Expectation-Variance-and-Concentration.md) | every sketch's error term (01–06) |
| Markov, Chebyshev | same | Count-Min's one-sided bound (04) |
| Chernoff / Hoeffding | same | why `d = ⌈ln(1/δ)⌉` rows suffice (04), balls-in-bins (09) |
| Balls in bins, max load | [16-Random-Variables-and-Distributions](../Mathematics-and-Statistics/Part-3-Probability/16-Random-Variables-and-Distributions.md) | consistent hashing variance (08), power of two choices (09) |
| Zipf / power laws | same | why heavy hitters exist at all (04), cache hit-rate curves (12) |
| Markov chains, stationary distributions | [19-Markov-Chains](../Mathematics-and-Statistics/Part-3-Probability/19-Markov-Chains-and-Stochastic-Processes.md) | PageRank as a stationary distribution (22) |
| Entropy, information bounds | [26-Information-Theory](../Mathematics-and-Statistics/Part-5-Information-and-Learning-Theory/26-Information-Theory.md) | the `n·log2(1/ε)` filter lower bound (02), integer codec limits (16) |
| Inner products, norms, cosine | [06-Norms-and-Projections](../Mathematics-and-Statistics/Part-1-Linear-Algebra/06-Norms-Inner-Products-and-Projections.md) | LSH families (13), vector search metrics (14) |
| SVD, low-rank structure | [05-SVD-and-PCA](../Mathematics-and-Statistics/Part-1-Linear-Algebra/05-SVD-and-PCA.md) | product quantisation codebooks (14) |
| Combinatorics, pigeonhole | [31-Discrete-Math-for-Engineers](../Mathematics-and-Statistics/Part-6-Applied/31-Discrete-Math-for-Engineers.md) | universal hashing (07), collision counting |

**What this means when you read a doc here.** When doc 04 says "by
Chernoff, `d = ⌈ln(1/δ)⌉` independent rows drive the failure probability
below δ", it links to math doc 17 and does not reprove it. If the step feels
like a leap, that is a signal to go read math doc 17, not a gap in this
document. Two-thirds of the "I do not really understand sketches" feeling
is actually "I have never seen a concentration bound derived".

**The reverse direction is also live.** If you are working through the math
suite and want to see where a bound earns its keep, this suite is the
worked-example folder for Part 3 of it. Chernoff is abstract until it is
the reason your sketch needs 7 rows and not 70.

### 6.3 The other neighbours

| Suite | Owns | This suite supplies |
|---|---|---|
| [Distributed-Systems-Theory](../Distributed-Systems-Theory/00-README-and-Learning-Path.md) | consensus, consistency models, failure detectors | the local structures underneath: placement (08), Merkle anti-entropy (25) |
| [System-Design](../System-Design/Design-Distributed-Cache.md) | end-to-end designs, capacity, trade-off narratives | the algorithm that makes a component possible, with its real cost |
| [LLM-Engineering](../LLM-Engineering/08-Agents-RAG/01-rag-and-retrieval.md) | RAG, agents, evaluation | the retrieval layer: LSH (13), ANN (14), hybrid ranking (15) |
| [Networking](../Networking/00-README-and-Learning-Path.md) | protocols, congestion control, transport | queue management and timers (24), routing algorithms (21) |
| [Platform-Engineering-and-SRE](../Platform-Engineering-and-SRE/00-README-and-Learning-Path.md) | observability practice, SLOs | why your histogram is lying (05), sampling (06) |

Deliberately **not** in this suite: cryptography (see
[Security-Engineering](../Security-Engineering/00-README-and-Learning-Path.md)),
numerical linear algebra kernels (math suite), and query planning /
optimiser internals (see
[Database-Internals](../System-Design/Database-Internals/01-Storage-Engine-Internals.md)).
Doc 17 stops at the storage engine's edge.

---

## 7. How to read a doc in this suite

Every doc follows the same six-beat arc, and knowing the arc lets you skim
correctly rather than randomly.

```
  ┌──────────────────────────────────────────────────┐
  │ 1. the felt problem   what breaks without this   │
  │ 2. one picture        ASCII, before formalism    │
  │ 3. mechanism          how it actually works      │
  │ 4. the bound          ε, δ, and where they come  │
  │                       from (linked, not proved)  │
  │ 5. real deployment    who ships it, what config, │
  │                       what numbers, what date    │
  │ 6. why not the        the three alternatives and │
  │    alternatives       when each one wins         │
  └──────────────────────────────────────────────────┘
```

**The 60-line rule.** For each of the ten structures marked "implement" in
doc 26, the honest core is under 60 lines of Java. A Bloom filter is 40. A
Count-Min sketch is 45. Reservoir sampling is 12. HyperLogLog without the
bias correction is 50. If your implementation is 400 lines, you are writing
a library, not learning the algorithm. Write the 60 lines, write a test that
measures the *observed* error rate against the *predicted* one, and stop.

**What you should already have:**

| Prerequisite | Level needed | If you are short |
|---|---|---|
| Big-O, amortised analysis | fluent | any DS&A course |
| Hash tables, trees, heaps | fluent | [Leetcode/core-ds](../advanced-patterns/README.md) |
| Basic probability | expectation and variance | [math doc 17](../Mathematics-and-Statistics/Part-3-Probability/17-Expectation-Variance-and-Concentration.md) |
| A JVM you can profile | JMH, async-profiler, JFR | doc 26 sets this up |
| Comfort with "wrong on purpose" | this is a mindset shift | doc 01 |

---

## 8. The three tracks

Twenty-seven docs is a real commitment. Nobody needs all of it at once.

**Budget, honestly measured.** A doc in this suite is 700–1400 lines of
dense material. Reading one properly — following the derivation, not
skimming — takes 2 to 3.5 hours. Implementing the marked ones adds 2 to 4
hours each.

| Effort level | Multiplier | Full suite |
|---|---|---|
| Skim for vocabulary | 0.4× | ~30 h |
| Read properly | 1.0× | ~75 h |
| Read plus doc 26's labs | 1.8× | ~135 h |
| Plus rebuilding from memory | 2.5× | ~190 h |

At **6 hours a week**, Track S is about 9 weeks, Track R about 8, Track I
about 5, and the whole suite with labs is roughly 5 months. Those are the
real numbers.

### 8.1 Track S — systems engineer

**For:** you build and operate backend services and infrastructure. You want
to stop being surprised by memory, tail latency, and rebalancing.

```
  01 ─► 02 ─► 03 ─► 04 ─► 05
                     │
                     ▼
  07 ─► 08 ─► 09 ─► 12
                     │
                     ▼
  16 ─► 17 ─► 23 ─► 24
                     │
                     ▼
                    26  (lab, in parallel from doc 02)
```

**Fourteen docs, ~45 h.** Deferred: 06, 10, 11, 13, 14, 15, 18–22, 25.

Why these and not others:

1. **01–05** — the sketch vocabulary. Doc 05 is the one that changes your
   week: it is the reason your p99 dashboards disagree, and the fix is
   architectural, not a config flag.
2. **07–09** — placement and balance. Doc 08 is the single most-asked
   infrastructure design question in existence and the single most
   commonly half-understood: almost everyone can draw the ring, almost
   nobody can say what bounded loads buys or why Maglev moves twice as many
   keys as ketama on a host change.
3. **12** — caching. You already run four caches. This tells you which of
   them is leaving 20 points of hit rate on the table, with 2023–2024
   research (S3-FIFO, SIEVE) that is genuinely newer than most of the
   caching code in your repo.
4. **16, 17** — the storage layer. Doc 17 makes compaction, write stalls
   and space amplification predictable instead of mysterious.
5. **23, 24** — the machine underneath. False sharing and timer wheels are
   the two things that most often make a "correct" service slow.

**Exit test.** Size a Bloom filter for 1e9 keys at 0.1% false positive rate
in your head; explain why merging p99s is invalid and what to ship instead;
draw why adding one node to a ring moves `1/n` of keys but adding one node
to a Maglev table moves roughly twice that; state the write amplification of
a leveled LSM with fanout 10 and derive it; and name the eviction policy
your production cache actually uses.

### 8.2 Track R — search and retrieval

**For:** you build search, RAG, recommendation, or data pipelines. Retrieval
quality is your product.

```
  01 ─► 02 ─► 03 ─► 07
                     │
                     ▼
  13 ─► 14 ─► 15 ─► 16 ─► 17
                     │
                     ▼
  18 ─► 19 ─► 20 ─► 06
                     │
                     ▼
                    26
```

**Thirteen docs, ~42 h.** Deferred: 04, 05, 08–12, 21–25.

Why these:

1. **13** — MinHash and LSH. If you train or fine-tune on scraped data,
   this is the most expensive stage in your pipeline and the one where a
   config mistake silently changes your dataset's composition.
2. **14** — ANN search. The important content is not "HNSW is a graph", it
   is the three-way budget between recall, QPS and RAM, and the way filters
   destroy graph traversal.
3. **15, 16** — lexical retrieval. Every serious 2026 retrieval stack is
   hybrid; the BM25 half is not a legacy component you can hand-wave.
   Skipping this is why so many RAG systems lose to `grep`.
4. **17** — you will store the index somewhere, and that somewhere has a
   compaction policy that will eventually be your latency problem.
5. **18–20** — strings. Fuzzy matching, highlighting, dedup verification,
   and the compressed-index trick that keeps a whole corpus resident.
6. **06** — sampling, because your eval set is a sample and it is probably
   a biased one.

**Exit test.** Choose bands and rows for a MinHash pipeline given a target
Jaccard threshold and justify the S-curve; explain why HNSW recall collapses
under a 1%-selectivity filter and name two fixes; describe what block-max
MAXSCORE skips and why long LLM-generated queries make skipping matter more;
and state the memory-versus-recall trade for product quantisation at 8 bytes
per vector.

### 8.3 Track I — interview prep for infrastructure roles

**For:** you are interviewing at a database, storage, search, CDN, streaming
or exchange company — the places where the algorithm round is not LeetCode.

```
  01 ─► 02 ─► 03 ─► 04 ─► 05
                     │
                     ▼
  08 ─► 09 ─► 12 ─► 17
                     │
                     ▼
              24 ─► 26 (drills section)
```

**Eleven docs, ~30 h.** This is the shortest track and the highest density
of "I have literally been asked this" material.

What the round actually looks like, and which doc covers it:

| Prompt you will hear | Doc |
|---|---|
| "Design a system to tell whether a URL has been crawled. It has to fit in RAM." | 02 |
| "Count unique users per hour across 500 servers. No shuffle." | 03 |
| "Find the top 100 hot keys in a 2 Mrps stream." | 04 |
| "Your p99 is computed per-pod. Give me the fleet p99." | 05 |
| "We are adding 20 cache nodes. What happens?" | 08 |
| "Two load balancers, no shared state. Balance them." | 09 |
| "Design the eviction policy. Now defend it against LRU." | 12 |
| "Why is this database write-amplifying 25×?" | 17 |
| "A million scheduled jobs. What is the data structure?" | 24 |

**How this track differs from the Leetcode folder.** There you are asked to
*produce a correct program*. Here you are asked to *choose and defend a
trade-off out loud*. The failure mode is not a wrong answer — it is a right
answer with no numbers attached. "Use a Bloom filter" is a junior answer.
"A Bloom filter at 9.6 bits per key gives 1% false positives, so at a
billion keys that is 1.2 GB and ten million false crawls per pass, which is
cheaper than the 120 GB the exact set would cost — and if the 44% overhead
over the information-theoretic bound matters, a binary fuse filter gets us
to 7.5 bits at the cost of an immutable build" is the answer that ends the
round early. That sentence is doc 02, and section 9 below derives every
number in it.

**Exit test.** Do the section 9 derivation on a whiteboard, from memory, in
under six minutes, including the arithmetic.

---

## 9. Worked micro-example: the whole suite in one pipeline

Small honest numbers, because a suite index that never computes anything is
a table of contents with ambitions.

**The task.** A crawler processes 1 billion URLs per day. You need three
things: skip URLs already crawled, report distinct hosts seen, and report
the top domains by volume. Budget: one machine, 8 GB of heap.

**The exact baseline, priced honestly.**

```
  HashSet<String> holding 1e9 URLs on a JVM
  ─────────────────────────────────────────
  String header + char[]/byte[] ≈  56 B (avg 60-char URL)
  HashMap.Node  (hdr+hash+key+val+next) ≈ 32 B
  table slot (load factor 0.75)         ≈ 10 B
  ─────────────────────────────────────────
  ≈ 98–120 B per entry × 1e9  ≈  100–120 GB
```

Not 8 GB. Not one machine. The exact answer is not expensive, it is
*unavailable*.

**Step 1 — membership, doc 02.** Pick a false positive rate of 1%. The
optimal Bloom filter satisfies:

```
   bits per key  =  −log2(ε) / ln 2
   optimal k     =  (m/n) · ln 2
```

**Read it as:** the bits you need per key depend only on the false positive
rate you accept, and the best number of hash functions is whatever makes
half the bits set.

- `m` — total filter bits; `n` — number of keys inserted
- `k` — number of hash functions per key
- `ln 2 ≈ 0.6931`; `−log2(0.01) = 6.644`

So `bits/key = 6.644 / 0.6931 = 9.59`, and `k = 9.59 × 0.6931 = 6.64 → 7`.

Sanity-check the rate at the rounded `k`:

```
   FPR = (1 − e^(−k·n/m))^k
       = (1 − e^(−7/9.59))^7
       = (1 − 0.4818)^7
       = 0.5182^7
       = 0.0100   →  1.00%   ✓
```

**Memory:** `9.59 × 1e9 bits = 1.20 GB`. Versus 110 GB exact. **92× less.**

**What the 1% costs you:** ten million URLs per day skipped that were never
actually crawled. Whether that is acceptable is a product decision, and it
is the *right* conversation to have — it is a number, not a risk.

**Step 1b — the information-theoretic floor, doc 02 + math doc 26.** Any
structure answering approximate-membership at rate ε needs at least
`n·log2(1/ε)` bits:

```
   floor      = 6.644 bits/key  →  0.83 GB
   Bloom      = 9.59  bits/key  →  1.20 GB   (+44%)
   xor filter ≈ 8.2   bits/key  →  1.02 GB   (+23%)
   binary fuse≈ 7.5   bits/key  →  0.94 GB   (+13%)
   ribbon(9.9)≈ 7.0   bits/key  →  0.88 GB   (RocksDB)
```

**Read it as:** Bloom filters are 44% larger than information theory
requires, and three modern alternatives close most of that gap — at the
price of being immutable after construction (xor, fuse) or costing more CPU
to build (ribbon). Figures from the binary fuse filter paper (Graf and
Lemire, ACM JEA, 2022) and the RocksDB ribbon filter post (2021); RocksDB
reported **27% memory saved at 100M keys** in production configurations.

That is 260 MB per billion URLs, per replica. At ten replicas it is a
machine.

**Step 2 — cardinality, doc 03.** Distinct hosts, using HyperLogLog with
`m = 2^14 = 16384` registers of 6 bits:

```
   standard error  σ  ≈  1.04 / √m
                      =  1.04 / 128
                      =  0.81%

   memory = 16384 × 6 bits = 12 KB   (Redis dense encoding)
```

**Read it as:** with 16384 registers you get roughly 0.8% relative error on
the distinct count, in twelve kilobytes, for any cardinality from thousands
to billions.

- `σ` (sigma) — the standard deviation of the relative error
- `m` — number of registers; the constant 1.04 comes from the HLL analysis
  (Flajolet et al., 2007)

**And it merges.** Two HLLs merge by taking the register-wise maximum. That
is why 500 shards can each keep 12 KB and a coordinator can produce the
global distinct count from 6 MB of network traffic instead of a shuffle.

ClickHouse's `uniqCombined` uses precision 17 by default — `2^17` cells at
6 bits, about **96 KiB**, roughly 0.5% error, against ~8 MB for `uniqExact`
at one million distinct values (ClickHouse docs, checked August 2026).

**Step 3 — heavy hitters, doc 04.** Top domains, with a Count-Min sketch at
`ε = 0.001` (error at most 0.1% of the stream length) and `δ = 0.001`:

```
   width  w = ⌈e / ε⌉    = ⌈2.71828 / 0.001⌉ = 2719
   depth  d = ⌈ln(1/δ)⌉  = ⌈6.908⌉           = 7

   counters = 2719 × 7 = 19,033
   memory   = 19,033 × 4 B ≈ 74 KiB
```

**Read it as:** seven independent hash rows of about 2700 counters each
bound the overcount to one-tenth of one percent of the stream, and the
bound holds all but one time in a thousand.

- `e` — Euler's number, 2.71828; it falls out of the Markov-inequality step
- `w`, `d` — width and depth of the counter matrix
- the estimate is the **minimum** across rows, so Count-Min never
  undercounts — every error is an overcount

Pair it with a Space-Saving top-K structure of 1000 slots (a few tens of
KB) and you have the actual top domains, not just their frequencies.

**The bill:**

```
  ┌────────────────────────┬───────────┬────────────┐
  │ Question               │ Exact     │ Sketched   │
  ├────────────────────────┼───────────┼────────────┤
  │ seen this URL?         │  ~110 GB  │   1.20 GB  │
  │ how many hosts?        │  ~4 GB    │     12 KB  │
  │ top domains?           │  ~9 GB    │     74 KB  │
  ├────────────────────────┼───────────┼────────────┤
  │ TOTAL                  │  ~123 GB  │   1.20 GB  │
  │ fits in 8 GB heap?     │  no       │   yes      │
  │ merges across shards?  │  no       │   yes      │
  └────────────────────────┴───────────┴────────────┘
```

**~100× smaller, and mergeable.** That second property is the one that
turns a single-machine trick into an architecture. Everything else in
Parts 1 and 2 is this same argument applied to a different question.

> **Java dev note.** All three structures exist as maintained Java
> libraries: Guava's `BloomFilter` (with `expectedInsertions` and `fpp`
> arguments that are literally the two numbers above), Apache DataSketches
> (`HllSketch`, `CpcSketch`, `KllDoublesSketch`, `Theta` for set
> operations), and Dynatrace's Hash4j for UltraLogLog. The point of doc 26
> is not that you should ship your own — it is that you cannot size, debug
> or defend theirs until you have written one.

---

## 10. In the real world

Where these algorithms actually run, with the numbers and the dates. Every
row here is something you can go look at today.

| System | Algorithm | Number worth remembering |
|---|---|---|
| RocksDB | Bloom + ribbon filters | ribbon at 9.9 bits-per-key config uses ~7 bits/key at 1% FPR; ~27% memory saved at 100M keys |
| Redis 8 (GA May 2025) | Bloom, cuckoo, Count-Min, TOP-K, t-digest **in core** | the former RedisBloom module is now built in; five probabilistic types ship in every binary |
| ClickHouse | HLL (`uniqCombined`) | precision 17 → 96 KiB, ~0.5% error, vs ~8 MB exact at 1M distinct (as of August 2026) |
| Caffeine (Java) | W-TinyLFU over a 4-bit Count-Min | frequency sketch decides admission; version 3.2.x current as of late 2025 |
| SIEVE (NSDI '24) | FIFO + one hand | integrated into five production cache libraries with **under 20 lines** of change each; ~2× the throughput of optimised 16-thread LRU |
| S3-FIFO (SOSP '23) | three FIFO queues | lowest mean miss ratio on 10 of 14 trace datasets; 6× throughput of optimised LRU at 16 threads |
| HAProxy 1.7+ / Vimeo | consistent hashing with bounded loads | `hash-balance-factor 125`; cache bandwidth fell by almost **8×** |
| Envoy | Maglev, table size 65537 | ~10× faster table build and ~5× faster host selection than a 256K-entry ring; ~2× the key movement on host change |
| NGINX OSS 1.15.1 / Plus R16 | `random two least_conn` | power of two choices, added specifically for fleets of independent load balancers |
| Lucene 10.4.0 (Feb 2026) | block-max MAXSCORE, HNSW | switched from block-max WAND to MAXSCORE in 2022 and vectorised it; ACORN-1 filtered kNN up to 5× faster in 10.2 |
| pgvectorscale | StreamingDiskANN + binary quantisation | 471 QPS at 99% recall (Timescale benchmark, April 2026) |
| FineWeb (15T tokens) | MinHash LSH | 5-gram shingles, 14 bands × 8 rows = 112 permutations, Jaccard threshold 0.85, per-snapshot |
| Prometheus 3.8+ | native (exponential) histograms | stable since v3.8.0; v3.13.0 LTS on 1 July 2026; landed in Kubernetes 1.37 |
| Datadog | DDSketch | *relative*-error guarantee: 1% accuracy means a true p99 of 100 returns in [99, 101] |
| Suricata / Snort | Hyperscan (Vectorscan on ARM) | Hyperscan-enabled Snort measured at 986 Mbps on web traffic, an 8.73× improvement over the Aho-Corasick default |
| Netty / Kafka | hashed and hierarchical timing wheels | Netty's `HashedWheelTimer` defaults to 512 ticks per wheel; Kafka's purgatory uses a multi-level wheel |
| Roaring bitmaps | array / bitset / run containers | shipped in Lucene, Spark, Druid, ClickHouse, Pinot, Doris, Netflix Atlas; up to two orders of magnitude faster than WAH/Concise |
| OSRM | contraction hierarchies (+ MLD) | continental queries in milliseconds after a preprocessing pass measured in minutes to hours |

Two entries deserve a note because they are the newest things here.

**Cardinality is still moving, in 2026.** HyperLogLog was 2007. Dynatrace's
**UltraLogLog** (2023–2024) stores the same cardinality information in
**28% less space** with a maximum-likelihood estimator, or 24% less with a
faster simple estimator, and ships in the open-source Hash4j Java library.
**ExaLogLog** (EDBT 2025) pushes that to **43% less space** for the same
estimation error. Work in this line was still appearing on arXiv in August
2026. If you assumed distinct counting was a solved 2007 problem, it is
not — and the successors keep HLL's practical properties (commutative,
idempotent, mergeable, constant-time insert), which is why they are drop-in
rather than academic.

**Cache eviction was overturned by two papers, recently.** For twenty years
the answer was "LRU, or ARC if you are fancy". S3-FIFO (SOSP 2023) and
SIEVE (NSDI 2024) showed that plain FIFO queues plus a small amount of
cleverness beat LRU on both miss ratio and — decisively — on multi-core
throughput, because FIFO needs no per-hit list surgery and therefore no
lock. If your caching intuition was formed before 2023, doc 12 is the
highest-value doc in this suite for you.

---

## 11. Why not the alternatives

Four objections that a sharp reader raises, answered before they cost you a
week.

| Objection | Where it is right | Where it fails |
|---|---|---|
| "Just use exact structures and more RAM." | Below ~10^7 keys, always. Exact is simpler, debuggable, and RAM is cheap. | The cost is not linear in your comfort. At 10^9 keys, exact is 100× the memory *and* unmergeable, so it forces a shuffle you cannot afford. |
| "Redis / ClickHouse / Datadog already does this." | Yes, and you should use them. Nobody should ship a hand-rolled HLL. | You still choose the precision, the merge topology, and the error budget. `PFCOUNT` on unmergeable-by-accident sketches is a real outage. You cannot debug a black box whose contract you cannot state. |
| "This is premature optimisation." | For a service with 10k users, entirely correct. | These are not optimisations, they are *feasibility* decisions. You cannot bolt a sketch onto a design that already assumed exactness — the API shape, the merge path, and the SLO all change. |
| "An LLM can write a Bloom filter." | It can, and correctly. Code is not the scarce thing. | It cannot tell you whether 1% false positives is acceptable *for your product*, whether your sketches are merge-compatible across two service versions, or why recall fell 20 points after a filter change. The scarce skill is the trade-off argument, which is what this suite trains. |

**The honest limit of the whole approach.** Approximate algorithms are the
wrong choice when the answer is a legal or financial fact. You do not
Count-Min a ledger, you do not HyperLogLog a billing quantity, and you do
not Bloom-filter an authorisation check where a false positive grants
access. Doc 01 states the rule as: **approximate the observation, never the
obligation.** Every doc in Part 1 repeats it in its own terms.

---

## 12. Failure modes and a debugging recipe

The reason to learn this material properly rather than by blog post is that
approximate systems fail *quietly*. An exact structure throws. A sketch
returns a plausible number that is wrong.

```
   HOW SKETCHES ACTUALLY FAIL IN PRODUCTION
   ═══════════════════════════════════════════════════

   1. SEED / PRECISION MISMATCH
      two services, two library versions, one merge
      → silent garbage, no exception
      symptom: counts that move backwards after deploy

   2. ADVERSARIAL INPUT
      unkeyed hash + attacker-chosen keys
      → chosen collisions inflate a rival's count,
        or push a HashMap to O(n) per op
      symptom: one tenant, 100% CPU

   3. DELETION THAT WAS NEVER SUPPORTED
      someone "removes" from a Bloom filter
      → false negatives, which the structure
        promised could never happen
      symptom: data that exists reported missing

   4. FEEDBACK LOOP
      sketch drives admission, admission changes
      the stream, stream changes the sketch
      symptom: top-K frozen for hours; cache
      hit rate stuck at a wrong plateau

   5. AVERAGING AN ESTIMATE
      mean of per-pod p99 is not the fleet p99
      symptom: dashboard disagrees with the proxy,
      both "correct", nobody can reconcile them

   6. SMALL-RANGE BIAS
      HLL below ~5m is biased without correction
      symptom: distinct counts wrong precisely on
      the low-traffic tenants who notice
```

**The runbook.** When a number looks wrong, work this list in order. It
takes about twenty minutes and resolves most cases.

```
  STEP 1 — Can you reproduce the exact answer at small
           scale? Run the same input through an exact
           structure at 1/1000 volume. If exact and
           sketched disagree beyond ε there, the bug is
           in your code, not in the algorithm.

  STEP 2 — Print the sketch's own metadata, not its
           answer:
             Redis   : BF.INFO / CMS.INFO / TDIGEST.INFO
                       PFDEBUG GETREG <key>
             RocksDB : rocksdb.bloom.filter.useful and
                       rocksdb.bloom.filter.full.positive
             Caffeine: recordStats() then hitRate(),
                       evictionCount(), then
                       policy().eviction()
           Compare configured precision/width/depth on
           BOTH sides of every merge. Mismatch here is
           the single most common real cause.

  STEP 3 — Compute the predicted error and check whether
           the observation is inside it. Half of all
           "the sketch is broken" reports are a sketch
           behaving exactly as configured, in a system
           that never wrote the configuration down.

  STEP 4 — Check the hash. Same seed everywhere? Keyed
           against untrusted input? Same byte encoding
           of the key on every producer? A UTF-8 vs
           UTF-16 mismatch is a silent partition.

  STEP 5 — Check for a loop. Does the sketch's output
           influence what enters the sketch? If yes,
           you need decay (Count-Min halving, HLL
           rotation) or a windowed variant, not a
           bigger sketch.

  STEP 6 — Only now consider raising precision. It is
           the most expensive fix and the least often
           the right one.
```

> **Java dev note.** Steps 1 and 3 are the same discipline as a JMH
> benchmark that fails to reject the null hypothesis: the tooling gives you
> a number and it is *your* job to have a prior about what the number should
> be. Doc 26 builds a small harness that runs a sketch against an exact
> reference over a synthetic Zipf stream and asserts the observed error
> stays inside the predicted band — roughly 25 lines and it will catch
> every failure mode above except number 4.

---

## 13. The lab

Doc 26 is a lab, not a read. Ten implementations, in Java, each under about
60 lines of core logic, each with a JMH benchmark and an error-versus-
prediction test.

| Build | Core lines | The test that matters |
|---|---|---|
| Bloom filter | ~40 | observed FPR within 10% of predicted at k=7 |
| Count-Min + Space-Saving | ~45 + 60 | overcount ≤ ε·N on a Zipf(1.1) stream |
| HyperLogLog | ~50 | relative error inside 1.04/√m over 10 seeds |
| Reservoir sampling (Algorithm L) | ~15 | each element's inclusion probability is k/n |
| Consistent hash ring + bounded loads | ~70 | keys moved on node add ≈ 1/n, load ratio ≤ 1.25 |
| Skip list | ~80 | height distribution matches p=1/4 |
| MinHash + LSH banding | ~55 | S-curve matches 1 − (1 − s^r)^b |
| Roaring-style container switch | ~90 | container type flips at 4096 cardinality |
| Hashed timing wheel | ~70 | O(1) insert at 1e6 live timers, JMH-verified |
| HNSW (search only, fixed graph) | ~90 | recall@10 versus brute force at varying ef |

**How to benchmark without lying to yourself.** JMH with at least 3 forks
and 5 warmup iterations, `-prof gc` on every run so you see allocation rate
rather than guessing, and a fixed random seed so runs are comparable. Any
microbenchmark that reports a number without a variance is a story, not a
measurement. Doc 26 supplies the harness.

> **Java dev note.** Three JVM-specific traps that will corrupt these
> benchmarks: (1) dead-code elimination will delete your entire sketch if
> you do not consume the result via a JMH `Blackhole`; (2) a `long[]`
> bitset of 1.2 GB does not exist — you need multiple arrays or an off-heap
> `MemorySegment`, since Java arrays are indexed by `int`; (3) escape
> analysis makes small-object allocation nearly free in a microbenchmark
> and not free at all under real allocation pressure. The Foreign Function
> and Memory API is standard since JDK 22, which makes off-heap sketches
> pleasant for the first time. The Vector API, useful for SIMD-accelerated
> filter probes and distance kernels, is **still incubating** — an eleventh
> incubation in JDK 26 and a twelfth proposed for JDK 27, blocked on
> Project Valhalla (as of August 2026). Plan around that, do not wait
> for it.

---

## 14. Summary

**What you should be able to explain after this suite:**

- [ ] State the ε/δ contract for any sketch you deploy, and where the
      failure probability is spent.
- [ ] Size a Bloom filter, an HLL and a Count-Min sketch from memory, and
      say what each one costs in false answers.
- [ ] Explain why mergeability is an architectural property, not an
      implementation detail, and name three things that break without it.
- [ ] Choose between ring, rendezvous, jump and Maglev hashing given a
      churn rate and a lookup budget — and say what bounded loads adds.
- [ ] Derive why sampling two backends beats sampling one exponentially.
- [ ] Name the eviction policy in your production cache and defend it
      against SIEVE.
- [ ] Predict the write amplification of an LSM given fanout and level
      count, and say which knob trades it for space amplification.
- [ ] Pick bands and rows for an LSH pipeline from a Jaccard threshold.
- [ ] Explain the recall/QPS/RAM triangle for ANN search and why filters
      break graph indexes.
- [ ] Say why one regex can pin a CPU, and what a DFA-based engine does
      differently.
- [ ] Implement an O(1) timer at a million deadlines.
- [ ] Debug a wrong sketch in six steps without raising precision.

**What this suite deliberately does not teach:** how to derive Chernoff
(that is
[math doc 17](../Mathematics-and-Statistics/Part-3-Probability/17-Expectation-Variance-and-Concentration.md)),
how to solve a segment-tree problem in 40 minutes (that is
[Leetcode](../advanced-patterns/README.md)), and how to design
a whole system around these parts (that is
[System-Design](../System-Design/Design-Ad-Click-Aggregator.md)).

**Start here:**
[01 — The Error Budget: Approximation, Randomness and Mergeability](Part-1-Probabilistic-and-Streaming/01-The-Error-Budget.md).
It is the shortest doc in the suite and the one every other doc assumes.

---

### Sources and further reading

Primary papers, in the order the suite uses them. Every one of these is
worth the afternoon.

| Topic | Source |
|---|---|
| Bloom filters | Bloom, "Space/Time Trade-offs in Hash Coding with Allowable Errors", CACM 1970 |
| Xor / binary fuse | Graf and Lemire, "Binary Fuse Filters: Fast and Smaller Than Xor Filters", ACM JEA 2022 (arXiv 2201.01174) |
| Ribbon filters | Dillinger and Walzer, arXiv 2103.02515; RocksDB blog, December 2021 |
| HyperLogLog | Flajolet, Fusy, Gandouet, Meunier, AofA 2007; Heule et al., "HyperLogLog in Practice", EDBT 2013 |
| UltraLogLog / ExaLogLog | Ertl, arXiv 2308.16862 and arXiv 2402.13726 (EDBT 2025) |
| Count-Min | Cormode and Muthukrishnan, J. Algorithms 2005 |
| Space-Saving | Metwally, Agrawal, El Abbadi, ICDT 2005 |
| DDSketch | Masson, Rim, Lee, VLDB 2019 (arXiv 1908.10693) |
| KLL quantiles | Karnin, Lang, Liberty, FOCS 2016 |
| Consistent hashing | Karger et al., STOC 1997; Lamping and Veach (jump), arXiv 1406.2294 |
| Maglev | Eisenbud et al., NSDI 2016 |
| Bounded loads | Mirrokni, Thorup, Zadimoghaddam, arXiv 1608.01350 |
| Power of two choices | Mitzenmacher, "The Power of Two Choices in Randomized Load Balancing", 2001 |
| Skip lists | Pugh, CACM 1990 |
| ARC | Megiddo and Modha, FAST 2003 |
| TinyLFU | Einziger, Friedman, Manes, ACM TOS 2017 |
| S3-FIFO | Yang et al., "FIFO Queues Are All You Need for Cache Eviction", SOSP 2023 |
| SIEVE | Zhang et al., NSDI 2024 |
| MinHash | Broder, SEQUENCES 1997 |
| SimHash | Charikar, STOC 2002 |
| HNSW | Malkov and Yashunin, TPAMI 2018 (arXiv 1603.09320) |
| DiskANN | Subramanya et al., NeurIPS 2019 |
| WAND / block-max WAND | Broder et al., CIKM 2003; Ding and Suel, SIGIR 2011 |
| Roaring | Lemire et al., "Consistently faster and smaller compressed bitmaps with Roaring", SPE 2016 |
| FM-index | Ferragina and Manzini, FOCS 2000 |
| Hyperscan | Wang et al., NSDI 2019 |
| Myers diff | Myers, "An O(ND) Difference Algorithm and Its Variations", Algorithmica 1986 |
| Contraction hierarchies | Geisberger, Sanders, Schultes, Delling, WEA 2008 |
| Timing wheels | Varghese and Lauck, SOSP 1987 |
| CoDel | Nichols, Jacobson, McGregor, Iyengar — RFC 8289 (fq_codel: RFC 8290) |
| Merkle trees in the wild | RFC 9162 (Certificate Transparency 2.0); RFC 8391 (XMSS) |
| HAMT | Bagwell, "Ideal Hash Trees", EPFL 2001 |
| RUM conjecture | Athanassoulis et al., EDBT 2016 |

Deployment figures and version numbers in section 10 were checked in
**August 2026** and are tagged where they will date.
