# Billion-Scale and Disk-Based ANN

> **Where this sits.** Fifteenth document in **Advanced-Algorithms**, and the
> fourth of **Part 3 (Search and Indexing)**. Doc
> [12](12-Vector-Search-Foundations.md) established the problem and the
> recall–latency–memory triangle. Doc [13](13-HNSW.md) built the in-memory
> graph that wins the benchmark charts; doc
> [14](14-IVF-and-Quantization.md) built the clustered index and the codecs
> that shrink a vector from 3 KB to 32 bytes. Both of those documents make
> the same silent assumption: **the index is in RAM**. This document is
> what happens the morning that stops being true — when the corpus is
> 10⁹ vectors, the index is terabytes, and the honest options are "rent
> three terabytes of DRAM" or "put the index on an SSD and be clever".
>
> **This doc owns:** the arithmetic of the RAM cliff, priced from list
> rates; why an SSD's *random-read round trip* — not its bandwidth — is the
> latency floor, derived with a queueing argument that explains DiskANN's
> "run the drive at 35% load" folk rule; the **Vamana** graph and the `α`
> pruning rule that turns a line graph into a skip list; the 4 KiB node
> layout that makes one page yield a neighbour list *and* a full-precision
> vector, so rescoring is free; **beam search** and its I/O budget;
> **SPANN** and why a clustered index issues independent reads where a
> graph issues dependent ones; sharding, fan-out, tail amplification and
> merge; index **build cost** at 10⁹ scale and when a full rebuild beats an
> incremental one; **freshness** — running a write stream against a
> structure that was optimised while standing still; and a cost model in
> dollars per million vectors per month that you can defend in a design
> review.
>
> For the **product view** of the same machine — which managed store to
> buy, how to shape namespaces, what the SLA should say — read
> [AI-Engineering-in-Production 13: Vector Databases and ANN](../../AI-Engineering-in-Production/Part-3-Retrieval/13-Vector-Databases-and-ANN.md).
> That doc chooses a vendor. This one explains what the vendor is doing.
>
> **Punchline:** in-memory ANN spends **nanoseconds** to avoid distance
> computations. Disk-based ANN spends **microseconds** to avoid *page
> reads*, and the entire design — degree bound, node layout, beam width,
> compressed navigation copy — is one answer to one question: **how do I
> reach the answer in the fewest dependent round trips to flash?**

---

## 1. The felt problem: the index outgrew the machine

Take a corpus that is unremarkable in 2026: **one billion** chunks, each
embedded at **768 dimensions** in `float32`. This is a mid-size enterprise
document store, or one month of a consumer app's user-generated content.

```
  RAW VECTORS
  N × d × sizeof(float32)
  = 1e9 × 768 × 4 B
  = 3.072e12 B  =  3.07 TB   (2,861 GiB)

  PLUS AN HNSW GRAPH (M = 32)
  level 0 holds up to 2M = 64 neighbours × 4 B  = 256 B/node
  upper levels add ≈ 1/(M−1) of that            ≈   8 B/node
  ────────────────────────────────────────────────────────
  graph ≈ 264 B × 1e9  = 264 GB  (246 GiB)

  TOTAL RESIDENT SET ≈ 3.34 TB  ≈ 3,107 GiB
```

**Read it as:** storing a billion 768-dimensional vectors plus a navigable
graph over them costs about three and a third terabytes of RAM, before you
have served a single query.

- `N` — number of indexed vectors (10⁹ here).
- `d` — embedding dimension (768).
- `M` — HNSW's out-degree parameter; level 0 gets `2M` slots.

Now price it. AWS list, us-east-1, on-demand, **as of September 2026**:

| Instance | RAM | Local NVMe | USD/hour |
|---|---|---|---|
| r8g.4xlarge | 128 GiB | none | 0.9426 |
| x8g.8xlarge | 512 GiB | none | 3.1264 |
| i8g.4xlarge | 128 GiB | 3,750 GiB | 1.3728 |

`r8g` and `i8g` are the *same* Graviton4 platform with the same 16 vCPU and
128 GiB of RAM. The only difference is the local NVMe. So the marginal
price of flash falls out by subtraction:

```
  RAM tier    : 3.1264 USD/h × 730 h / 512 GiB = 4.46 USD/GiB-month
  i8g − r8g   : (1.3728 − 0.9426) × 730        =  314 USD/month
  that buys   : 3,750 GiB of local NVMe
  ⇒ FLASH     : 314 / 3750  = 0.084 USD/GiB-month
  ⇒ RATIO     : 4.46 / 0.084  ≈  53×
```

**Read it as:** on identical hardware, a gigabyte of DRAM costs roughly
**fifty times** what a gigabyte of directly attached NVMe costs, per month.

- `730 h` — hours in an average month, the standard cloud billing month.

> **Key idea.** Disk-based ANN is not a performance technique. It is a
> **balance-sheet technique** that you then have to make fast enough. The
> 3.34 TB index above is roughly **USD 14,000/month per replica** in DRAM
> and roughly **USD 1,000/month per replica** on a machine whose RAM only
> has to hold a compressed copy. Everything in this document exists to
> keep the recall and the latency close enough that the 14× is worth it.

### 1.1 The storage ladder, with the numbers that matter

```
  ┌──────────────────────────────────────────────────────────┐
  │  TIER        CAPACITY   RANDOM READ   USD/GiB-mo   NOTE  │
  ├──────────────────────────────────────────────────────────┤
  │  L1/L2/L3    ≤ 300 MB     1–30 ns       —      you don't │
  │                                                 place it │
  │  DRAM        ≤ 3 TB/skt   80–120 ns     4.5    the cliff │
  │  local NVMe  ≤ 120 TB     70–100 µs     0.08   this doc  │
  │  network SSD ≤ PB         0.5–2 ms      0.10   EBS gp3   │
  │  object store  ∞          20–100 ms     0.023  S3 std    │
  └──────────────────────────────────────────────────────────┘
     latency ratio DRAM → NVMe ≈ 1000×
     price   ratio DRAM → NVMe ≈   53×
     ⇒ the trade is worth making only if you touch
       fewer than ~1000× as many bytes as you would in RAM
```

*(DRAM and NVMe latency figures are vendor-typical; Micron quotes 70 µs
typical read latency for its 7500 TLC datacentre drives, and NVMe generally
sits under 100 µs at low queue depth, as of 2026. Prices are AWS list,
us-east-1, September 2026; S3 Standard is 0.023 USD/GB-month.)*

That last line is the whole design constraint, and it is achievable. An
exact scan reads 3.07 TB. A DiskANN query reads about **128 KB**. The ratio
is 24 million to one. Spending 1000× more per byte-touch is fine when you
touch 24,000,000× fewer bytes.

> **Java dev note.** You have already priced this trade-off once, when you
> chose between a 200 GB Redis cluster and a Postgres table with the right
> index. The ANN version differs in one respect: a B-tree lookup is
> `O(log N)` **dependent** page reads with a fanout of hundreds, so three
> or four reads finish it. A graph walk over a billion vectors is dozens of
> dependent reads with a fanout of sixty-four. The structure you are about
> to build exists to drag that "dozens" down toward "a handful".

---

## 2. The idea in one picture

Two representations of the same billion vectors, in two places, doing two
different jobs.

```
   ╔═══════════════════ RAM (≈ 70 GB) ══════════════════════╗
   ║                                                        ║
   ║   PQ codes, one per vector, 64 B each                  ║
   ║   ┌────┬────┬────┬────┬────┬────┬────┬────┐            ║
   ║   │ v0 │ v1 │ v2 │ v3 │ v4 │ …  │    │vN-1│            ║
   ║   └────┴────┴────┴────┴────┴────┴────┴────┘            ║
   ║   job: rank candidates well enough to decide           ║
   ║        WHICH PAGE TO READ NEXT.  ~2 % error is fine.   ║
   ║                                                        ║
   ║   + cached pages: all nodes ≤ 3 hops from the medoid   ║
   ╚═══════════════════════╤════════════════════════════════╝
                           │  "read node 8,412,933"
                           ▼
   ╔══════════════════ NVMe SSD (≈ 4 TB) ═══════════════════╗
   ║   one 4 KiB page per node:                             ║
   ║   ┌───────────────────────────┬────┬──────────────┐    ║
   ║   │ full-precision vector     │ deg│ neighbour ids│    ║
   ║   │ 3072 B                    │ 4B │ 64 × 4 B     │    ║
   ║   └───────────────────────────┴────┴──────────────┘    ║
   ║   job: (a) tell the walk where it can go next          ║
   ║        (b) hand over the EXACT vector, free, in the    ║
   ║            same page, so the final ranking is exact    ║
   ╚════════════════════════════════════════════════════════╝
```

**The trick is (b).** Every disk-based scheme needs full-precision vectors
to fix up the ranking that lossy codes got wrong. The naive design fetches
the top-100 candidates' vectors at the end — a hundred extra random reads
in one burst, which is exactly the shape of I/O that destroys tail latency.
DiskANN instead **co-locates the vector with the adjacency list**, so every
page the walk reads for navigation *also* delivers a full-precision vector
for rescoring. Reranking costs zero extra I/O. The original paper calls
this *implicit re-ranking*, and its justification is one sentence of
hardware truth: reading 4 KiB costs the same as reading 512 B.

> **Key idea.** The compressed copy in RAM decides **where to go**. The
> full copy on disk decides **what to return**. Neither is asked to do the
> other's job, and the second one is carried for free by the first one's
> page reads.

---

## 3. The budget that rules everything: one SSD read

Everything in this document is downstream of four numbers about flash. Get
these into your bones and the rest of the design is inevitable.

```
  1.  ACCESS GRANULARITY   = 4 KiB
      The drive's indirection unit. A 512 B read and a
      4 KiB read cost the same command, the same NAND
      page sense, the same DMA setup.

  2.  SERVICE TIME (QD1)   ≈ 70–100 µs
      One read, nothing else in flight. This is a
      physical constant of TLC NAND + controller.

  3.  PEAK IOPS            ≈ 600k–2.7M random 4 KiB reads/s
      but ONLY with the queues backlogged, which means
      each individual read now takes ~180 µs to >1 ms.

  4.  SEQUENTIAL BANDWIDTH ≈ 12–14 GB/s (PCIe Gen5)
      Irrelevant to you. You will never use 6 % of it.
```

*(600,000 read IOPS is the published figure for an `i8g.4xlarge`'s single
3,750 GiB Nitro SSD, as of September 2026. Gen5 enterprise drives such as
the KIOXIA CM7 reach ~2.7M IOPS at ~189 µs; the Memblaze PBlaze7 7940
reaches ~1.1M at ~183 µs — StorageReview measurements.)*

### 3.1 Why latency, not IOPS, is the floor

A graph walk is a **dependent** chain: you cannot know which page to read
at hop `h+1` until the page from hop `h` has landed and been scored. Beam
search widens each hop to `W` reads *issued together*, but the hops
themselves stay serial.

```
      DEPENDENT (what a graph walk actually does)
      ├─ hop 1 ─┤├─ hop 2 ─┤├─ hop 3 ─┤ … ├─ hop H ─┤
       W reads    W reads    W reads       W reads
       ~100 µs    ~100 µs    ~100 µs       ~100 µs
      └──────────── latency = H × 100 µs ────────────┘

      INDEPENDENT (what a scan or a posting-list read does)
      ┌ all reads issued at once ┐
      └── latency = 1 × 100 µs ──┘   (until you exceed
                                      the drive's queue)
```

So the query latency floor is:

```
  T_query  ≈  H × T_page(ρ)  +  H × W × t_score
```

**Read it as:** query time is the number of dependent hops times how long a
page read takes at the current drive load, plus the CPU time to score
everything those pages contained.

- `H` — number of beam-search hops (rounds of I/O) on the critical path.
- `W` — beam width: pages fetched *in parallel* per hop.
- `T_page(ρ)` — per-read latency at drive utilisation `ρ` (rho).
- `t_score` — CPU cost of one PQ distance, ~10–50 ns with SIMD.

Widening `W` costs you IOPS and CPU but **not** latency. Deepening `H`
costs you latency directly. That single asymmetry is why Vamana exists: it
is a graph engineered to make `H` small, accepting a larger degree in
exchange, because a larger degree is free — it rides in the same page.

### 3.2 Deriving the "run the drive at 35% load" rule

The DiskANN paper says to operate at a 30–40% load factor with `W ∈ {2,4,8}`
and reports that threads spend 40–50% of query time in I/O. That reads like
folklore. It is not; it is a queue.

Model the drive as a single server with service rate `μ` (mu) and treat the
arrival of read commands as Poisson — crude, but the shape is right:

```
                 S
  T_page(ρ) = ───────        where  ρ = λ / μ
               1 − ρ
```

**Read it as:** the time to complete one read is the drive's raw service
time divided by one minus how busy the drive is; as the drive approaches
saturation, latency blows up hyperbolically.

- `S` — unloaded service time, ~100 µs.
- `λ` (lambda) — arrival rate of read commands, in IOPS.
- `μ` (mu) — the drive's maximum service rate, its peak IOPS.
- `ρ` (rho) — utilisation, `λ/μ`, between 0 and 1.

Tabulate it against a 16-hop walk:

| ρ | T_page | 16-hop query | IOPS used of 600k |
|---|---|---|---|
| 0.10 | 111 µs | 1.8 ms | 60,000 |
| 0.35 | 154 µs | 2.5 ms | 210,000 |
| 0.60 | 250 µs | 4.0 ms | 360,000 |
| 0.85 | 667 µs | 10.7 ms | 510,000 |
| 0.95 | 2.0 ms | 32 ms | 570,000 |

Going from ρ = 0.35 to ρ = 0.85 buys you **2.4× the throughput** and costs
you **4.3× the latency**. That is the whole trade, and it is why the
published advice is "35%": it is the knee, the last point where the
queueing multiplier (1.54×) is still smaller than the throughput gain.

> **Key idea.** A disk-based ANN service has a **hard, physical p99 budget**
> and it is set by `H × S / (1 − ρ)`. You cannot buy your way out with
> bandwidth. You buy your way out by reducing `H` (better graph), reducing
> `ρ` (more drives, or caching), or reducing `S` (better drive).

**Little's law closes the loop.** To sustain `Q` queries per second:

```
  IOPS_needed   = Q × H × W × (1 − cache_hit)
  queue_depth   = IOPS_needed × T_page
```

**Read it as:** the read rate you need is queries times reads per query;
the number of commands that must be outstanding at any instant is that rate
times how long each command takes.

- `cache_hit` — fraction of page reads served from RAM (the medoid cache
  and the OS page cache).

At `Q` = 3,000, `H` = 12, `W` = 4, `cache_hit` = 0.25:
`IOPS = 3000 × 48 × 0.75 = 108,000`, so `ρ = 0.18`, `T_page = 122 µs`, and
`queue_depth = 108,000 × 122 µs ≈ 13`. Thirteen commands in flight on a
drive rated for hundreds. **You are latency-bound, not device-bound**, and
the fix is a shallower graph, not a bigger drive.

> **Java dev note.** `queue_depth = throughput × latency` is Little's law,
> the same formula you use to size a HikariCP pool
> (`connections = tps × query_seconds`) and the same one behind Netty's
> write buffer watermarks. NVMe's queue depth *is* a connection pool: too
> shallow and the device idles; too deep and every request waits behind a
> backlog it helped create. And note the JVM's specific weakness here —
> blocking file reads occupy a **carrier** thread, so virtual threads do
> not give you asynchronous NVMe for free; the scheduler compensates by
> adding carriers. Real async storage on Linux means `io_uring` (Netty's
> `IoUring` transport, or JNI/FFM into `liburing`), which is exactly what
> the C++ engines in this document use to keep a beam of reads in flight.

---

## 4. Why HNSW does not survive the trip to disk

The obvious plan — build the HNSW from doc [13](13-HNSW.md), `mmap` it, let
the page cache sort it out — fails for three separate reasons, and it is
worth naming all three because each one kills a different fix.

```
  FAILURE 1 · TOO MANY HOPS
  HNSW's hierarchy exists to shorten the *in-RAM* walk.
  Each level-0 step is short by construction: pruning keeps
  near neighbours. Vamana's α-pruning keeps deliberate
  long-range edges, and the paper measures 2–3× fewer hops
  to the same 98 % 5-recall@5 at equal degree.
  Hops are dependent round trips. 2–3× hops = 2–3× latency.

  FAILURE 2 · THE VECTOR IS NOT IN THE PAGE
  A classic HNSW keeps vectors in one array and adjacency in
  another. Visiting a node needs BOTH → two random reads per
  node instead of one. Read amplification doubles.

  FAILURE 3 · THE UPPER LEVELS ARE A HOT SPOT
  Level 1+ is ~1/M of the nodes but is touched by *every*
  query. Cache it and you have re-introduced a RAM budget
  proportional to N. Don't, and every query pays its hops
  at flash latency for the part of the walk that used to
  be nearly free.
```

The deeper point: **HNSW's hierarchy is an answer to a question flash does
not ask.** The hierarchy provides coarse-to-fine navigation cheaply when a
hop costs 100 ns. When a hop costs 100 µs, you would rather pay for a
*flatter* graph with better long-range edges — spend degree (free, it is in
the page) to buy diameter (expensive, it is round trips).

```
   HNSW ON DISK                 VAMANA ON DISK
   ═════════════                ══════════════
   L2  ○──────○                 (no levels)
        │                        ┌──┐  ┌──┐  ┌──┐
   L1  ○─○──○─○                  │p0│─►│p1│─►│p2│ …
        │  │                     └──┘  └──┘  └──┘
   L0  ○○○○○○○○○                 each box = ONE 4 KiB page
                                 containing vector + 64 ids
   reads: hierarchy pages        reads: H pages, H small
          + base pages,          because α > 1 planted
          + separate vector      long-range edges
          array reads
```

> **Java dev note.** This is the same reasoning that made B+trees beat
> binary search trees for on-disk data, and it arrives here 50 years later
> wearing new clothes. A red-black tree has fanout 2 and depth `log₂ N`; a
> B+tree has fanout 500 and depth `log₅₀₀ N`, because the fanout is free —
> it fits in the page you were going to read anyway. Vamana is the B+tree
> move applied to a proximity graph: **raise the degree until the node
> fills a page, then spend the degree on shortcuts.**

---

## 5. Vamana: a graph built for pages

Vamana is the graph; DiskANN is Vamana plus a disk layout plus a search
procedure. Three pieces: a greedy search, a pruning rule with one tunable
knob, and a two-pass construction loop.

### 5.1 Greedy search, the thing everything else serves

```
  GreedySearch(s, x_q, k, L):
    L_set ← {s};  V ← {}                  # candidates, visited
    while L_set \ V ≠ {}:
      p* ← argmin over p in L_set \ V of  ‖x_p − x_q‖
      L_set ← L_set ∪ N_out(p*)
      V     ← V ∪ {p*}
      if |L_set| > L:  keep the L closest to x_q
    return  (top-k of L_set,  V)
```

- `s` — the start node; Vamana uses the dataset **medoid**.
- `x_q` — the query vector.
- `L` — the search list size (a beam of candidates), `L ≥ k`.
- `V` — every node visited; Vamana keeps this, and that matters below.

### 5.2 RobustPrune: one knob, and it is `α`

```
  RobustPrune(p, V, α, R):
    V ← (V ∪ N_out(p)) \ {p}
    N_out(p) ← {}
    while V ≠ {}:
      p* ← argmin over p' in V of  d(p, p')
      N_out(p) ← N_out(p) ∪ {p*}
      if |N_out(p)| = R: break
      for p' in V:
        if  α · d(p*, p') ≤ d(p, p'):  remove p' from V
```

**Read it as:** repeatedly take the closest surviving candidate as a
neighbour, then discard every other candidate that the just-chosen
neighbour already covers — where "covers" means *going to `p*` first gets
you at least `α` times closer to `p'` than you are now*.

- `α` (alpha) — the **pruning slack**, `α ≥ 1`. At `α = 1` this is the
  classical relative-neighbourhood / sparse-neighbourhood rule, and it is
  exactly what HNSW and NSG use implicitly.
- `R` — the hard out-degree bound. This is the parameter that keeps a node
  inside one 4 KiB page.
- `d(·,·)` — the distance function of doc [12](12-Vector-Search-Foundations.md).

### 5.3 The micro-example: `α` turns a line into a skip list

Take six points on a line. `p` sits at 0; candidates sit at 1, 2, 4, 8, 16.
Run `RobustPrune(p, V, α, R)` by hand.

```
  points:   p       a    b       c              d
  position: 0   1   2    4       8              16
            ●───●───●────●───────●──────────────●
                a   b    c       d              e
            (rename: a=1, b=2, c=4, d=8, e=16)

  ─── α = 1, R = 3 ────────────────────────────────────
  pick a (d=1). prune test  1·d(a,x) ≤ d(p,x) ?
     x=b: 1·1 ≤ 2  ✓ drop     x=c: 1·3 ≤ 4  ✓ drop
     x=d: 1·7 ≤ 8  ✓ drop     x=e: 1·15 ≤ 16 ✓ drop
  V is empty.   N_out(p) = {a}
  ⇒ THE LINE GRAPH.  p → a → b → c → d → e = 5 hops.

  ─── α = 2, R = 3 ────────────────────────────────────
  pick a (d=1). prune test  2·d(a,x) ≤ d(p,x) ?
     x=b: 2·1 = 2 ≤ 2  ✓ drop
     x=c: 2·3 = 6 > 4  ✗ keep
     x=d: 2·7 = 14 > 8 ✗ keep
     x=e: 2·15 = 30 > 16 ✗ keep
  pick c (d=4). prune test  2·d(c,x) ≤ d(p,x) ?
     x=d: 2·4 = 8 ≤ 8  ✓ drop
     x=e: 2·12 = 24 > 16 ✗ keep
  pick e (d=16). |N_out| = 3 = R, stop.
  N_out(p) = {a, c, e} = distances {1, 4, 16}
  ⇒ POWERS OF FOUR.  p → e = 1 hop.
```

The kept neighbours are at distance 1, 4, 16 — a geometric ladder with
ratio `α²`. That is not a coincidence and it is the entire idea:

> **Key idea.** `α` guarantees that **every hop multiplies your remaining
> distance-to-target down by at least `α`**. So the hop count is
> `log_α(D/d_min)` rather than `O(N)` or `O(N^(1/d))`. `α = 1` gives you a
> graph that is *correct* (greedy search converges) but possibly
> long-diametered; `α > 1` gives you a graph that is correct *and shallow*.
> A skip list buys `O(log n)` search on a linked list by adding
> exponentially spaced forward pointers. `α` does the same thing to a
> proximity graph, in `d` dimensions, without needing an ordering.

> **Java dev note.** You met the same trick in doc
> [08](../Part-2-Randomised-and-Approximation/08-Randomized-Algorithms.md) —
> `ConcurrentSkipListMap` is fast for exactly this reason, and `α` is its
> promotion probability with the randomness removed and the geometry put
> in. When you tune `α` from 1.0 to 1.2 you are choosing how many express
> lanes to build.

### 5.4 The construction loop

```
  Vamana(P, α, L, R):
    G ← random R-regular directed graph over P
    s ← medoid(P)
    for pass in (α = 1.0, then α = α_user):
      for i in random_permutation(1..N):
        (_, V) ← GreedySearch(s, x_i, 1, L)      # on current G
        RobustPrune(i, V, α, R)                  # set N_out(i)
        for j in N_out(i):                       # add back-edges
          if |N_out(j) ∪ {i}| > R:
            RobustPrune(j, N_out(j) ∪ {i}, α, R)
          else:
            N_out(j) ← N_out(j) ∪ {i}
```

Four design decisions, each of which the paper defends with a measurement:

| Decision | Vamana | HNSW / NSG |
|---|---|---|
| Pruning slack | `α` tunable, > 1 | implicitly `α = 1` |
| Prune candidates | **all visited** `V` | HNSW: final `L` only |
| Initialisation | random `R`-regular | empty / kNN graph |
| Passes | two (α=1, then α) | one |

The second row is the sleeper. Pruning against the *entire visited set*
rather than the final candidate list means far-away nodes that the search
passed through are eligible to become neighbours — which is where the
long-range edges come from. HNSW cannot see them, so it compensates with a
hierarchy. NSG sees them but has no `α`, so it cannot deliberately keep
them.

**Measured, from the original paper (NeurIPS 2019):** at equal degree,
Vamana needs 2–3× fewer hops than HNSW or NSG to hit 98% 5-recall@5 on
SIFT1M with beam width 4, and its hop count keeps *falling* as `R` rises,
while HNSW's and NSG's plateau. Build time on DEEP1M (z840 workstation) was
149 s for Vamana vs 219 s for HNSW and 480 s for NSG (including the kNN
graph NSG needs).

### 5.5 Choosing `R`: the degree that fits a page

`R` is not a quality knob you sweep freely. It is set by arithmetic:

```
  node_bytes = d × sizeof(elem)  +  4  +  R × 4
                    vector        deg   neighbour ids
  nodes_per_sector = floor(4096 / node_bytes)     (if ≥ 1)
  sectors_per_node = ceil(node_bytes / 4096)      (otherwise)
```

**Read it as:** a node is its vector, a degree count, and `R` 4-byte
neighbour ids; how many fit in a 4 KiB page decides your read
amplification.

| Vector | node B (R=64) | per 4 KiB | verdict |
|---|---|---|---|
| 128-d uint8 | 388 | 10 | co-locate! |
| 768-d int8 | 1,028 | 3 | good |
| 768-d fp32 | 3,332 | 1 | fits, 81% used |
| 1536-d fp32 | 6,404 | 0.6 (2 sectors) | 2 reads/hop |
| 3072-d fp32 | 12,548 | 0.3 (4 sectors) | quantize first |

The rule follows immediately:

> **Key idea.** Pick `R` so that `d × sizeof(elem) + 4 + 4R` lands just
> under a multiple of 4096. If your vectors are so wide that a node spans
> multiple sectors, **you have doubled or quadrupled every hop's cost** and
> should reduce the on-disk precision (int8, or Matryoshka-truncate the
> dimension) before touching anything else. Microsoft's reference
> implementation exposes this directly as `--PQ_disk_bytes`: leave it 0 to
> store full precision on SSD and asymptote to 100% recall, or set it to
> compress the on-disk copy when the vectors are too fat.

---

## 6. The DiskANN layout and beam search

### 6.1 The layout

```
  SSD FILE (one 4 KiB sector per node, id → offset by
  multiplication; NO offset table in RAM)

   sector 0      sector 1      sector 2       sector n
  ┌──────────┐  ┌──────────┐  ┌──────────┐   ┌──────────┐
  │ vec[0]   │  │ vec[1]   │  │ vec[2]   │ … │ vec[n]   │
  │ deg      │  │ deg      │  │ deg      │   │ deg      │
  │ nbrs[64] │  │ nbrs[64] │  │ nbrs[64] │   │ nbrs[64] │
  │ zero-pad │  │ zero-pad │  │ zero-pad │   │ zero-pad │
  └──────────┘  └──────────┘  └──────────┘   └──────────┘
   offset(i) = header + i × 4096      ← pure arithmetic

  RAM
  ┌───────────────────────────────────────────────────┐
  │ PQ codes  [N × 64 B]   → approximate distances    │
  │ PQ codebook [256 × m × (d/m) floats]              │
  │ cache: every node within C = 3–4 BFS hops of s    │
  └───────────────────────────────────────────────────┘
```

Padding to a fixed stride wastes up to 19% of the file and buys something
worth far more: **no offset table**. An offset table for 10⁹ nodes at 8
bytes each is 8 GB of RAM you would rather spend on PQ codes.

### 6.2 Beam search

```
  BeamSearch(x_q, k, L, W):
    L_set ← {s};  V ← {}
    while L_set \ V ≠ {}:
      F ← the W closest unvisited nodes in L_set \ V
      issue W parallel 4 KiB reads for F        ◄── the I/O
      for each page returned:
        keep full-precision vector in a side buffer
        L_set ← L_set ∪ neighbours(page)
      V ← V ∪ F
      rank L_set by PQ distance; truncate to L
    # rescore: exact distances from the buffered
    # full-precision vectors we already paid for
    return top-k by exact distance
```

Three things are happening at once and it is worth separating them:

| Step | Uses | Costs |
|---|---|---|
| Choose the frontier | PQ codes in RAM | ~30 ns each |
| Fetch the frontier | `W` random 4 KiB reads | `T_page` |
| Expand candidates | ids from the page | free |
| Rescore final `k` | vectors from those pages | **0 extra I/O** |

**Beam width `W` is a throughput/latency dial, not a recall dial.** Raising
`W` from 1 to 4 cuts the number of *rounds* (because more of the frontier is
explored per round) without changing what the search would eventually
find. Raising it past ~8 wastes both bandwidth and CPU: you fetch pages the
walk would have skipped. Microsoft's own guidance and Milvus's defaults
agree — Milvus computes `beam width = CPU cores × BeamWidthRatio` with a
default ratio of 4.0 and a recommended range of 1.0–4.0, *as of 2026*.

### 6.3 The caching layer

Caching all nodes within `C = 3` or `4` BFS hops of the medoid is a
surprisingly large win for a surprisingly small budget, because **every
query starts at the medoid**. The node count grows like `R^C`, so:

```
  C = 1 :        64 nodes
  C = 2 :     4,096 nodes
  C = 3 :   262,144 nodes  ×4 KiB =  1.0 GiB
  C = 4 : 16,777,216 nodes ×4 KiB = 64.0 GiB   ← too far
```

**Read it as:** the cached set is the ball of radius `C` in the graph, so
its size is `R^C`; three hops is a gigabyte and four hops is your whole RAM
budget.

At `C = 3` you have eliminated the first three hops of every query — often
20–30% of `H` — for one gigabyte. Milvus exposes the same idea as
`SearchCacheBudgetGBRatio` (default 0.10, range [0, 0.3)), and production
systems additionally cache by observed query frequency, which is strictly
better when the query distribution is skewed.

> **Java dev note.** The frequency-based version of this cache is exactly
> Caffeine's W-TinyLFU admission problem from doc
> [10](../Part-2-Randomised-and-Approximation/10-Online-Algorithms.md): a
> small admission sketch decides whether a page deserves to displace a
> resident one. Do **not** simply rely on the OS page cache and a large
> `mmap`. The page cache has no idea that the medoid's 3-hop ball is worth
> a hundred times more than a random leaf, and if you run a big JVM heap
> beside the mapping, the kernel will happily evict your hot graph pages to
> make room for a heap that is mostly garbage. Lucene has told people this
> for a decade; it is the same lesson.

---

## 7. The I/O cost model, formally

Everything so far collapses into four ceilings. A deployment is sized by
whichever one binds first.

```
  ── CEILING 1 · RAM ─────────────────────────────────
  RAM_bytes = N × pq_bytes
            + N_cached × 4096
            + codebook + runtime

  ── CEILING 2 · DISK CAPACITY ───────────────────────
  DISK_bytes = N × sectors_per_node × 4096

  ── CEILING 3 · IOPS ────────────────────────────────
  IOPS_need = Q × H × W × (1 − cache_hit)
  drives    = IOPS_need / (ρ_target × IOPS_drive)

  ── CEILING 4 · CPU ─────────────────────────────────
  cores = Q × (H × W × R_avg) × t_pq / 1e9
        + Q × k_rescore × t_exact / 1e9
```

**Read it as:** RAM holds the compressed copy plus the hot cache; disk
holds one padded page per vector; the drive count is set by the read rate
you need divided by the read rate you are willing to extract from one
drive; and CPU is set by how many PQ distances the walk computes.

- `Q` — target queries per second per replica.
- `pq_bytes` — bytes per PQ code (32, 64 or 96 in practice).
- `R_avg` — average out-degree actually stored (below `R`; the paper
  measured 92.1 for a merged billion-point index built with `R = 64`).
- `t_pq`, `t_exact` — nanoseconds for one compressed / one exact distance.
- `k_rescore` — how many full-precision vectors you rerank (free in I/O,
  not free in CPU).

### 7.1 The recall knobs, and which ceiling each one pushes

| Knob | Raises recall by | Pays in |
|---|---|---|
| `L` (search list) | exploring more candidates | CPU, `H` |
| `R` (degree) | shorter paths, better graph | disk, build |
| `α` | long-range edges → fewer hops | build time |
| `pq_bytes` | better navigation decisions | RAM |
| `k_rescore` | fixing PQ's ranking errors | CPU only |

The last row is the free lunch and the reason DiskANN beats pure
compression schemes. In the original comparison on SIFT1B, IVFOADC+G+P with
32-byte OPQ codes **plateaus at 62.74% 1-recall@1** — no amount of extra
search fixes it, because the information was destroyed at encode time.
DiskANN with the same memory footprint saturates at **100%**, and is above
95% in under 3.5 ms, because the exact vectors are still on disk and arrive
free with the pages the walk was reading anyway.

> **Key idea.** Quantization error is only fatal if it is **terminal**. A
> design that can rescore against full precision converts a lossy code
> from an *answer* into a *routing hint*, and routing hints are allowed to
> be wrong.

---

## 8. Worked micro-example: 10 million vectors, honest numbers

Small enough to check by hand, large enough to be real. Corpus: **10M
chunks × 768 dims**, `float32` on disk, PQ-64 in RAM, `R = 64`, `α = 1.2`,
`L = 100`, `W = 4`, target 500 QPS at recall@10 ≥ 0.95.

```
  STEP 1 · NODE AND FILE
  node_bytes = 768×4 + 4 + 64×4 = 3,332 B  → 1 sector
  file       = 1e7 × 4096       = 40.96 GB

  STEP 2 · RAM
  PQ codes   = 1e7 × 64 B       =  0.64 GB
  codebook   = 64 × 256 × 12 × 4 B ≈ 0.8 MB
  cache C=3  = 262,144 × 4096   =  1.07 GB
  ───────────────────────────────────────────
  RAM total  ≈ 1.8 GB   (vs 33.4 GB for in-RAM HNSW)

  STEP 3 · HOPS  (measure, don't guess; typical range)
  H ≈ 10–14 at L = 100 for 1e7 nodes, α = 1.2
  take H = 12, cache saves the first 3 → 9 paid hops

  STEP 4 · I/O PER QUERY
  reads = H_paid × W = 9 × 4 = 36 pages = 147 KB
  (dedup of repeat frontier nodes typically removes
   10–20 % → call it 30 reads, 123 KB)

  STEP 5 · LATENCY at ρ = 0.2
  T_page = 100/(1−0.2) = 125 µs
  I/O     = 9 × 125 µs         = 1.13 ms
  PQ CPU  = 36×64 dists × 30 ns = 0.07 ms
  rescore = 100 exact × 400 ns  = 0.04 ms
  ───────────────────────────────────────────
  p50 ≈ 1.3 ms      p99 ≈ 4–6 ms (queueing + GC + drive)

  STEP 6 · CAPACITY
  IOPS = 500 × 30 = 15,000  → ρ = 15,000/600,000 = 2.5 %
  ⇒ ONE i8g.4xlarge is 40× oversized on IOPS.
    It is bound by nothing. Consolidate tenants onto it.
```

Read the last line twice. At 10M vectors the disk-based design is *absurdly*
over-provisioned, and the interesting question flips from "can it keep up"
to "how many more tenants fit". The same drive at ρ = 0.35 would serve
**7,000 QPS**, or 140 tenants like this one.

Now scale the same arithmetic to 10⁹:

| Quantity | 10M | 1B | Notes |
|---|---|---|---|
| Disk (fp32 node) | 41 GB | 4.10 TB | needs i8g.8xl |
| Disk (int8 node) | 14 GB | 1.37 TB | 3 nodes/sector |
| RAM, PQ-64 | 0.64 GB | 64 GB | the real ceiling |
| RAM, in-memory HNSW | 33.4 GB | 3.34 TB | the alternative |
| Hops `H` (typical) | 10–14 | 14–20 | grows ~log N |

**The RAM line is the one that binds at scale.** At 10⁹ with PQ-64 you need
64 GB of codes plus cache plus runtime, which is precisely why the DiskANN
paper's headline is "a billion points on a **64 GB** workstation" and why
the reference configuration for 128-dimensional SIFT1B uses 32-byte codes,
not 64. If you need 10⁹ × 768-d on one box today, you are choosing between
PQ-32 (32 GB, worse routing, more hops) and a bigger machine.

*(Reference point: the 2019 paper achieved >5,000 QPS at <3 ms mean latency
and 95%+ 1-recall@1 on SIFT1B using two **consumer** Samsung 960 EVO 1 TB
drives in RAID-0. A single 2026 Nitro SSD has roughly 3× the IOPS of that
pair.)*

---

## 9. SPANN: the cluster-based alternative

DiskANN's dependent-read chain is its one structural weakness. SPANN
(Chen et al., NeurIPS 2021, shipped in Microsoft's SPTAG) attacks exactly
that: keep the **centroids in RAM**, keep the **posting lists on disk**, and
turn one query into a *small number of independent, sequential* reads.

```
   ╔════════════ RAM ════════════╗
   ║  SPTAG index over centroids ║   ~10 % of the vectors,
   ║  c₁ c₂ c₃ … c_N             ║   because posting lists
   ║  (a representative REAL     ║   are kept short
   ║   vector, not a mean)       ║
   ╚══════════════╤══════════════╝
                  │ pick the few centroids within
                  │ (1+ε₂) of the closest one
        ┌─────────┼─────────┬──────────┐
        ▼         ▼         ▼          ▼
   ┌────────┐┌────────┐┌────────┐ ┌────────┐   ALL FOUR
   │posting ││posting ││posting │ │posting │   READS ISSUED
   │list 17 ││list 92 ││list 41 │ │list 88 │   AT ONCE
   └────────┘└────────┘└────────┘ └────────┘   ⇒ 1 round trip
   each ≈ a few contiguous 4 KiB pages, read sequentially
```

### 9.1 The three problems it had to solve

A naive IVF-on-disk fails three ways, and SPANN's three techniques map
one-to-one onto them.

**(a) Posting lists must be short and equal.** A long list is many pages; an
uneven list distribution turns p99 into a lottery. SPANN uses *hierarchical
multi-constraint balanced clustering*: recursively split into `k` clusters
until every leaf holds at most `limit` vectors. This drops clustering cost
from `O(|X|·m·N)` to `O(|X|·m·k·log_k N)` — a real complexity win, because
`N` here is the number of posting lists and it is in the millions.

**(b) Boundary vectors get missed.** A true neighbour that sits just across
a cluster border is invisible unless you read its list. The fix is
**closure assignment** — replicate boundary vectors into several nearby
lists:

```
  x ∈ X_ij   ⇔   Dist(x, c_ij) ≤ (1 + ε₁) × Dist(x, c_i1)
  where      Dist(x, c_i1) ≤ Dist(x, c_i2) ≤ … ≤ Dist(x, c_iK)
```

**Read it as:** a vector joins every cluster whose centroid is within a
`(1+ε₁)` factor of its closest centroid's distance — so vectors deep inside
a cluster are stored once, and only genuinely ambiguous boundary vectors are
duplicated.

- `ε₁` (epsilon-one) — the replication slack at build time.
- `c_ij` — the `j`-th closest centroid to `x`.
- `K` — how many candidate centroids are considered.

SPANN then applies the **RNG rule** to the replicas: skip cluster `i_j` for
`x` if `Dist(c_ij, x) > Dist(c_i(j−1), c_ij)`. Read plainly: do not store
`x` in two posting lists that are *themselves* close together, because those
two lists tend to be retrieved together and you would be paying two page
reads to see the same vector twice. Replicas should point in **different
directions**. The paper caps replication at 8 and measures the resulting
capacity increase at about **20%**.

**(c) Queries differ in difficulty.** Measured on a real query log, some
queries need 6 posting lists and 99% of queries need up to 114. Searching a
fixed `K` for all of them is either slow or inaccurate. The fix is
**query-aware dynamic pruning**, the same inequality moved to query time:

```
  search X_ij   ⇔   Dist(q, c_ij) ≤ (1 + ε₂) × Dist(q, c_i1)
```

**Read it as:** only read a posting list if its centroid is nearly as close
to the query as the best centroid is — spend I/O on hard queries, skip it on
easy ones.

- `ε₂` (epsilon-two) — the search-time slack; the single most useful
  latency dial in a clustered disk index.

### 9.2 What it buys, measured

On SIFT1B, SPACEV1B and DEEP1B, on a 128 GB / 2.6 TB RAID-0 workstation:

| Claim | SPANN | DiskANN |
|---|---|---|
| 90% recall@1 and @10 | ≈ 1 ms | 2× slower to same point |
| RAM for SIFT1B/SPACEV1B | ≈ 32 GB | comparable |
| RAM for DEEP1B | ≈ 60 GB | comparable |
| SPACEV1B at 90% in <4 ms | yes | did not reach |

*(SPANN paper, NeurIPS 2021. Both systems have moved since; treat the
ratio, not the absolute, as the durable lesson.)*

### 9.3 Graph versus cluster: the honest comparison

> **Key idea.** A graph index converts a query into **`H` dependent reads
> of 1 page**. A cluster index converts it into **1 dependent round of `K`
> reads of several pages each**. The graph reads fewer bytes; the cluster
> spends fewer round trips. Which wins is decided by your drive's
> latency-to-bandwidth ratio and by how much your workload updates.

| Dimension | Vamana / DiskANN | SPANN / IVF-on-disk |
|---|---|---|
| I/O shape | H × W small random | K medium sequential |
| Round trips | 10–20 dependent | 1–2 |
| Bytes read | ~100–150 KB | ~0.5–2 MB |
| Update story | graph surgery, hard | append to a list, easy |
| Tail latency | hop-count variance | list-length variance |

The update row is why the cluster family has quietly gained ground for
mutable corpora. Appending a vector to a posting list is a file append.
Inserting a vector into a Vamana graph means running a search, pruning, and
patching the back-edges of up to `R` other nodes — each of which is a
read-modify-write of a 4 KiB page somewhere else on the drive. **SPFresh**
(SOSP 2023) is the system built on that observation: its LIRE protocol
splits oversized partitions, merges undersized ones and reassigns only the
*boundary* vectors, and reports keeping a billion-scale index fresh at a 1%
daily update rate using **1% of the DRAM and under 10% of the cores** of a
global-rebuild approach.

---

## 10. Sharding and distributed ANN

One machine holds a billion vectors. Ten billion, or 10⁹ vectors at 50,000
QPS, does not fit on one machine and the problem changes character.

### 10.1 The two partitioning strategies, and why one of them is a trap

```
  RANDOM / HASH PARTITION            SEMANTIC PARTITION
  (shard by id % S)                  (shard by cluster)
  ┌───┐┌───┐┌───┐┌───┐               ┌───┐┌───┐┌───┐┌───┐
  │ A ││ B ││ C ││ D │               │cat││dog││car││sky│
  └─┬─┘└─┬─┘└─┬─┘└─┬─┘               └─┬─┘└───┘└───┘└───┘
    │    │    │    │                   │  (others idle)
    └────┴─┬──┴────┘                   ▼
           ▼                        query touches 1–2 shards
   EVERY query hits ALL S shards    ⇒ cost ∝ 1, not S
   ⇒ cost ∝ S,  tail ∝ S           ⇒ but load is skewed
                                      and rebalancing is real
```

Random partitioning is trivially correct and quietly ruinous: the cluster's
total work is `S ×` a single machine's work per query, so **adding shards
adds capacity for data but none for QPS**. Semantic partitioning is what
you actually want, and SPANN's distributed ablation quantifies the win
exactly. On SPACEV1B split 32 ways, with a real production query log:

```
  random partition                 → 32.0 machines per query
  + balanced clustering            →  9.0
  + closure (boundary replication) →  8.0
  + query-aware pruning (ε₂)       →  6.3
  ───────────────────────────────────────────────────
  ≈ 80.3 % of the compute and I/O per query, saved
```

The cost of that: closure assignment inflates stored vectors by ~20%, and
you must maintain a routing layer (the centroid index) that every query
consults first. SPANN additionally bin-packs small partitions onto machines
using the **historical query access distribution**, so it balances *load*,
not just bytes — the distinction that separates a design that survives a
viral query from one that does not.

> **Java dev note.** "Balance bytes" versus "balance load" is the same
> mistake as hashing Kafka partitions by key and discovering one key is 40%
> of traffic. See doc
> [11](../Part-2-Randomised-and-Approximation/11-Load-Balancing-Algorithms.md)
> — the fix there (power of two choices, weighted placement) and the fix
> here (bin-pack by observed access, replicate boundaries) are the same
> idea.

### 10.2 Fan-out, partial results and merge

```
  ┌────────┐   q, k=10, deadline=40ms
  │ router │─────┬──────┬──────┬──────┐
  └────────┘     ▼      ▼      ▼      ▼
              shard1  shard2 shard3 shard4
              (k'=10)(k'=10)(k'=10)(k'=10)
                 │      │      │      ╳ slow
                 ▼      ▼      ▼      │
         ┌─────────────────────────┐  │ 40 ms
         │ merge: k-way heap on    │◄─┘ deadline
         │ (distance, global_id)   │    fires
         │ dedup replicated ids    │
         │ take global top-10      │
         └─────────────────────────┘
              recall = 0.94, coverage = 3/4  ← RETURN BOTH
```

Four rules that separate a correct scatter/gather from a plausible one:

**1. Ask each shard for `k`, not for `k/S`.** The naive split assumes the
true top-`k` is spread evenly across shards. It is not — with semantic
partitioning it is deliberately *concentrated*, which was the whole point.
Asking each shard for the full `k` costs almost nothing (the shard was
going to walk its graph anyway) and removes an entire class of silent
recall loss.

**2. Merge on exact distance, and make the shards agree on it.** Every
shard must return distances computed the same way. A shard that reranks
against `float32` and another that returns PQ estimates will produce a
merged list that is stably, invisibly wrong. This is the single most common
distributed-ANN bug.

**3. Deduplicate by global id.** Closure/boundary replication means the same
vector genuinely lives on two shards. Without dedup, your top-10 contains
the same document twice and your recall metric silently lies.

**4. Return coverage with the result.** A partial merge over 3 of 4 shards
is a legitimate answer with a legitimately lower recall. If the caller
cannot see `coverage = 3/4`, it cannot decide whether to retry, degrade or
alert — and your recall dashboard will average a healthy day with a
brown-out and show you neither.

### 10.3 Tail amplification: the arithmetic that ruins fan-out

If a single shard exceeds latency `T` with probability `p`, then a fan-out
of `F` shards exceeds `T` with probability:

```
  P(slow query)  =  1 − (1 − p)^F
```

**Read it as:** a scatter/gather query is as slow as its slowest shard, so
the chance of a slow query is one minus the chance that *every* shard was
fast.

- `F` — fan-out: number of shards a query touches.
- `p` — per-shard probability of exceeding the deadline.

| p (per shard) | F = 4 | F = 16 | F = 64 |
|---|---|---|---|
| 0.001 | 0.4% | 1.6% | 6.2% |
| 0.010 | 3.9% | 14.9% | 47.5% |
| 0.050 | 18.5% | 56.0% | 96.2% |

A per-shard p99 of 1% becomes a **cluster p99 of 15% at F = 16**. This is
Dean and Barroso's *The Tail at Scale* (CACM, 2013) and it is the reason
section 10.1's "6.3 machines instead of 32" matters far more than the
compute saving suggests: **cutting fan-out cuts tail probability
exponentially**. The mitigations, in the order you should apply them:

```
  1. REDUCE F         semantic routing (biggest win, free)
  2. HEDGE            after p95, send a duplicate to a
                      replica; cancel the loser. Costs ~5 %
                      extra load, removes most of the tail.
  3. DEADLINE + PARTIAL  return what you have, report
                      coverage (never block on a sick shard)
  4. LOWER ρ          the queueing term from §3.2 is the
                      dominant source of per-shard p
```

> **Java dev note.** In Spring terms this is
> `CompletableFuture.allOf(...).orTimeout(40, MILLISECONDS)` over a
> `WebClient` fan-out — except that `allOf` gives you *all or exception*,
> and what you actually want is *whatever completed by the deadline, plus a
> coverage count*. Write the combinator: collect futures, let each one
> complete into an `Optional<ShardResult>`, join on the deadline, merge the
> present ones with a `PriorityQueue`. Lucene has been doing exactly this
> for years in `TopDocs.merge`, and its shard-index tiebreak exists for the
> same reason as rule 3 above.

---

## 11. Build cost at billion scale

Search is the part everyone benchmarks. **Build is the part that decides
whether you can operate the thing.**

### 11.1 The two ways to build a graph you cannot fit in RAM

Vamana construction needs random access to full-precision vectors and to
the evolving graph. At 10⁹ points that is terabytes of working set. The
paper gives both options and the numbers are still instructive:

```
  OPTION A · ONE-SHOT, ON A HUGE MACHINE
  SIFT1B, L=125, R=128, α=2, on a 1,792 GB VM
  ├─ time         : ~2 days
  ├─ peak RAM     : ≈ 1,100 GB
  ├─ avg degree   : 113.9
  └─ result       : best quality; 98.68 % 1-recall@1 at <5 ms

  OPTION B · SHARD, BUILD, MERGE (on a 64 GB box)
  ├─ 1. k-means into k = 40 clusters
  ├─ 2. send each point to its ℓ = 2 closest clusters
  │      (ℓ = the replication factor: how many shards
  │       each vector is copied into, so shards overlap)
  ├─ 3. build Vamana per shard, L=125, R=64, α=2
  │      (each shard ≈ N·ℓ/k = 5 % of the data → fits RAM)
  ├─ 4. merge by UNION OF EDGE SETS
  ├─ time         : ~5 days,  RAM stayed under 64 GB
  ├─ index        : 348 GB, avg degree 92.1
  └─ result       : ≤ 20 % extra query latency vs Option A
```

The mechanism in step 2 is the clever part and it is worth stating on its
own: **overlapping shards** (`ℓ = 2`) mean the shard graphs share vertices,
so a plain union of edge sets is already well connected — no cross-shard
edge repair pass is needed. The paper's own explanation for the 20% latency
penalty is that each node's edges are drawn from only about `ℓ/k = 5%` of
the dataset, so the graph has fewer genuinely global shortcuts.

> **Key idea.** Sharded build is the standard move and it generalises:
> **partition with overlap, build independently in parallel, union the
> edges.** It converts an `O(N)`-memory build into an embarrassingly
> parallel one, at a bounded, measurable quality cost. Every production
> billion-scale builder does some version of this.

### 11.2 Build cost in dollars and days, 2026

Build is nearly perfectly parallel — DiskANN's own docs note that indexing
time improves almost linearly with `--num_threads`, subject to cores and
DRAM bandwidth. So build cost is roughly invariant to instance size and you
should pick the *largest* machine to shorten wall-clock:

| Path | Wall clock, 1B × 768 | Rough cost |
|---|---|---|
| One-shot, 1.5 TB RAM VM | 2–4 days | USD 500–1,500 |
| Sharded, 40 × 64 GB nodes | 4–8 h parallel | USD 200–600 |
| GPU-assisted graph build | 1–4 h | USD 150–500 |

*(Order-of-magnitude, September 2026 on-demand list prices; your embedding
dimension and `L` move these by 2–3×.)*

The GPU row is the genuinely new one. As of 2026 the state of practice has
moved: **NVIDIA cuVS/CAGRA** builds graph indices on-GPU and is integrated
into FAISS, Milvus, OpenSearch and Elasticsearch, with the caveat that the
dataset (or a shard of it) must fit in GPU memory — an 80 GB H100 holds on
the order of 10–15M `float32` 1536-d vectors plus graph overhead, so
billion-scale means sharding across GPUs and merging exactly as in Option B.
KIOXIA reported a 4.8-billion-vector, 1024-dimensional build dropping from
**28.4 days on CPU to 1.4 days on four Hopper GPUs** — about 20×. AWS ships
GPU-accelerated k-NN index builds for OpenSearch on the same premise.

> **Key idea.** In 2026 the build is a **GPU batch job** and the serve is a
> **CPU + NVMe job**. They want different hardware, different lifetimes and
> different budgets — so stop provisioning one cluster for both. Build on
> spot GPUs, ship an immutable index artefact to object storage, and have
> the serving fleet pull it.

### 11.3 Incremental versus full rebuild: the decision rule

```
   ┌──────────────────────────────────────────────┐
   │ churn = (inserts + deletes) / N   per period │
   └────────────────────┬─────────────────────────┘
                        ▼
     churn < 1 %/day    │    1–10 %/day   │  > 10 %/day
     ───────────────    │   ────────────  │  ───────────
     in-place updates   │  two-tier delta │  full rebuild
     (SPFresh, IP-      │  + periodic     │  on a schedule;
      DiskANN) or a     │  merge (Fresh-  │  the index is
      small delta       │  DiskANN)       │  a cache, not
                        │                 │  a database
                        ▼
     ALWAYS rebuild, regardless of churn, when:
       • the embedding model changed  (vectors moved)
       • d changed, or the metric changed
       • the graph's measured recall dropped and
         consolidation did not bring it back
       • average degree has decayed > 20 % from build
```

The economics: FreshDiskANN's measured claim is that a **10% change
(5% inserts + 5% deletes) merges in about 10% of the time a full rebuild
takes**. That is the crossover. Below roughly 10% churn per merge window,
incremental wins; above it, you are paying merge overhead to arrive at
something a rebuild would have given you cleaner. Note the shape of that
rule — it is exactly LSM-tree compaction economics, and for the same
reason: merge cost is proportional to the change set, rebuild cost is
proportional to `N`.

---

## 12. Freshness: a stream against a static-optimised index

Every structure so far was built by an algorithm that got to see all the
data, in a random order, twice. Production does not work that way.

### 12.1 Why naive updates rot a graph

```
  DELETE p, THE WRONG WAY
  before:      u ──► p ──► w        (u reaches w via p)
  after:       u ──► ✗             u's edge dangles or is
                     p             dropped; u loses its
               w  (orphaned)       route to w entirely

  INSERT q, THE WRONG WAY
  search for q, link q ↔ its k nearest.
  Every insert raises some node's in-degree; nothing ever
  prunes. After 10⁷ inserts the degree distribution is
  a power law, the pages overflow, and the α property —
  the thing that made the graph shallow — is gone.
```

FreshDiskANN's first contribution is the *negative* result: applying the
obvious insert and delete rules to HNSW or NSG **degrades index quality
over a long stream**, measurably and irreversibly. The graph does not fail
loudly. Recall drifts down over weeks while every dashboard stays green.

**The correct delete** (FreshVamana's consolidation) is graph surgery:

```
  Consolidate(D):                  # D = deleted set
    for each node u with an edge into some p ∈ D:
      C ← (N_out(u) \ D) ∪ ( ∪_{p ∈ N_out(u) ∩ D} N_out(p) \ D )
      N_out(u) ← RobustPrune(u, C, α, R)
```

**Read it as:** for every node that pointed at a deleted node, inherit the
deleted node's out-edges, then re-prune back down to `R` — so the routes
that used to pass *through* the deleted node still exist, and the degree
bound and the `α` property are both restored.

- `D` — the tombstoned set; deletes are marked instantly, repaired lazily.

Cost is proportional to the number of in-edges touched, not to `N`. That is
what makes lazy deletion viable at all.

### 12.2 The two-tier architecture, which you already know

```
  ┌──────────────────────────────────────────────────────┐
  │  WRITES                                              │
  │   insert ──► RW index (in RAM, FreshVamana)          │
  │   delete ──► tombstone set (a bitmap or roaring set) │
  └───────────────┬──────────────────────────────────────┘
                  │
  ┌───────────────▼──────────────────────────────────────┐
  │  READS: search BOTH, filter tombstones, merge        │
  │    ┌────────────┐        ┌──────────────────────┐    │
  │    │ RW  ~1–5 % │   +    │ RO  SSD DiskANN 95 % │    │
  │    │ of N, RAM  │        │ immutable, α-pruned  │    │
  │    └────────────┘        └──────────────────────┘    │
  └───────────────┬──────────────────────────────────────┘
                  │  background, invisible to the user
  ┌───────────────▼──────────────────────────────────────┐
  │  StreamingMerge: 2 passes, cost ∝ |change set|       │
  │  delete-consolidate → insert → re-lay-out → swap     │
  └──────────────────────────────────────────────────────┘
```

Measured behaviour of that design (FreshDiskANN, arXiv:2105.09613, on a
~10⁹-point SIFT1B subset, 48 cores, 3.2 TB SSD, week-long runs):

| Property | Measured |
|---|---|
| DRAM ceiling, steady state | < 128 GB |
| Merge of a 10% change | ≈ 10% of rebuild time |
| Sustained insert + delete rate | 1,800 + 1,800 per second |
| Burst insert rate | up to 40,000 per second |
| Insert/delete user latency | < 1 ms, even mid-merge |
| Search, during all of that | 1,000 QPS, 95%+ 5-recall@5, <20 ms mean |

> **Java dev note.** This is an **LSM-tree**, and recognising that gives you
> the whole operational playbook for free. The RW index is the memtable
> (Cassandra's is a `ConcurrentSkipListMap`; here it is a small in-memory
> graph). The SSD index is the SSTable. Tombstones are tombstones — same
> word, same problem: they inflate read cost and consume space until
> compaction runs. `StreamingMerge` is compaction, and it has the same
> pathology, which is that if the merge cannot keep up with the write rate,
> the RW tier grows without bound and you fall over on memory rather than
> on latency. Alert on **RW tier size** and **merge lag**, exactly as you
> alert on RocksDB's pending compaction bytes. The write/read/space
> amplification triangle is developed properly in the LSM-tree document
> later in this part — see the
> [suite map](../00-README-and-Learning-Path.md).

### 12.3 What changed since FreshDiskANN

Two directions matter as of 2026:

- **In-place, no batch merge.** *IP-DiskANN* (arXiv:2502.13826, 2025)
  processes each insert and delete in place, avoiding batch consolidation
  entirely — removing the merge-lag failure mode above at the cost of more
  work on the write path. **SPFresh** (SOSP 2023) does the equivalent for
  the clustered family: LIRE splits, merges and reassigns only boundary
  vectors, and its Block Controller talks to the raw SSD interface rather
  than through a filesystem.
- **Productisation.** *StreamingDiskANN* in **pgvectorscale** brings the
  two-tier idea to Postgres, so `INSERT` and `DELETE` on a table just work.
  Azure Cosmos DB runs DiskANN inside a distributed database with
  per-partition indices maintained on the write path.

### 12.4 The freshness failure mode nobody instruments

```
  A vector deleted from your index is NOT deleted from
  your ANSWERS until:
    (1) the tombstone is visible to the searcher, AND
    (2) the merge has consolidated its in-edges, AND
    (3) every replica has the new segment, AND
    (4) every cache in front of it has expired.

  For a "delete my data" request, (1) is the compliance
  boundary and it must be SYNCHRONOUS and READ-PATH
  ENFORCED. Do not let it be (2), (3) or (4).
```

Make the tombstone filter part of the read path, not an optimisation the
merge eventually performs. A tombstone check is a bitmap probe: nanoseconds.
An unfiltered deleted document surfacing in a RAG answer is an incident.

---

## 13. In the real world (as of September 2026)

| System | What it runs | Notable number |
|---|---|---|
| Azure Cosmos DB NoSQL | DiskANN, GA | <20 ms over 10M vectors |
| SQL Server 2025 | `CREATE VECTOR INDEX`, DiskANN | preview; build speed-ups |
| pgvectorscale | StreamingDiskANN + SBQ | 28× lower p95 vs one rival tier |
| Milvus | DISKANN index type | `MaxDegree` 56 default |
| Qdrant 1.19 (Aug 2026) | memory tiers + TurboQuant | pinned / cached / cold |
| Amazon S3 Vectors | object-storage ANN | 2B vectors per index |
| turbopuffer | object store + NVMe cache | three-tier DRAM/SSD/S3 |
| KIOXIA AiSAQ | DiskANN fork, DRAM-free | ~10 MB RAM at 10⁹ scale |

Details worth carrying:

- **Microsoft** is the reference deployment. The Cosmos DB paper (VLDB
  2025, arXiv:2505.05885) reports sub-20 ms queries over a 10M-vector
  index, scale-out to **10⁹ vectors under 100 ms at >90% recall**, stable
  recall under updates, and roughly **43× and 12× lower query cost** than
  two named managed competitors. At Ignite 2025 they reported **300% lower
  p99** and, with *Sharded DiskANN*, **32% higher recall on filtered
  searches**. DiskANN itself has been rewritten in Rust with a Provider API
  so a host database owns the storage.
- **Filters** get their own algorithm. *Filtered-DiskANN* (WWW 2023) builds
  filter-aware graphs: `FilteredVamana` links only points sharing a label
  (so it supports incremental growth) and `StitchedVamana` builds per-label
  graphs and stitches them (roughly 2× the QPS at recall 90%). Both
  struggle on datasets with many rare labels — on YFCC the paper reports
  ceilings around 50% and 70% recall respectively. Filtering is where
  billion-scale recall actually dies; doc
  [13 in AI-Engineering-in-Production](../../AI-Engineering-in-Production/Part-3-Retrieval/13-Vector-Databases-and-ANN.md)
  covers the product-side consequences.
- **Layout research is alive.** *Starling* (SIGMOD 2024) keeps a navigation
  graph in memory and **reorders the on-disk graph for block locality**, so
  one 4 KiB block holds several vertices the walk actually wants; on a
  small data segment it reports up to 43.9× higher throughput than the
  baseline at equal accuracy. This is the read-amplification fix for the
  `128-d uint8` row of §5.5's table, generalised.
- **The DRAM-free extreme.** KIOXIA's **AiSAQ** (arXiv:2404.06004, open
  sourced January 2025) moves even the PQ codes to SSD, reading them on
  demand, landing at ~10 MB of RAM for a billion-scale index. It also makes
  index *load* time near-zero, which matters if you host thousands of
  per-tenant indices and switch between them.
- **The object-storage tier.** Amazon **S3 Vectors** (GA at re:Invent 2025)
  stores up to 2 billion vectors per index and 10,000 indices per bucket,
  with no infrastructure to provision; in June 2026 AWS cut query
  data-processed charges for indices over 10M vectors by up to 80%.
  Published latency is **sub-second, as low as ~100 ms for frequent
  queries** — an entire order of magnitude above local NVMe, and the honest
  reason it is cheap. **turbopuffer** takes the same base and puts a
  DRAM → NVMe → object-store cache hierarchy in front of it.

---

## 14. Cost modelling per million vectors

The model that survives a design review has five inputs and one output.

```
  per 1M vectors, per month:

  RAM_GiB   = 1e6 × pq_bytes / 2^30
  DISK_GiB  = 1e6 × sectors_per_node × 4096 / 2^30
  IOPS      = QPS_per_1M × H × W × (1 − cache_hit)

  USD = RAM_GiB × p_ram
      + DISK_GiB × p_disk
      + (IOPS / (ρ × IOPS_drive)) × p_drive
      + build_amortised
      + replicas × (all of the above)
```

**Read it as:** you pay for the compressed copy in RAM, the padded index on
flash, enough drives to serve the read rate at a safe utilisation, the
amortised build, and then you multiply the whole thing by your replica
count — which is the term people forget.

- `p_ram` ≈ 4.5 USD/GiB-month, `p_disk` ≈ 0.084 USD/GiB-month (§1.1).
- `build_amortised` — build cost divided by the rebuild interval.

Worked, for 768-d vectors, int8 on disk, PQ-64 in RAM, one replica:

| Design | RAM/1M | Disk/1M | USD/1M/mo |
|---|---|---|---|
| HNSW, fp32, in RAM | 3.07 GB | — | ≈ 15.0 |
| HNSW, int8 + graph | 1.02 GB | — | ≈ 5.0 |
| **DiskANN, PQ-64** | **0.064 GB** | **1.37 GB** | **≈ 0.4** |
| DiskANN, PQ-32 | 0.032 GB | 1.37 GB | ≈ 0.26 |
| S3 Vectors (storage) | — | 3.1 GB | ≈ 0.20 + queries |

*(Compute and IOPS excluded from the last column except through the
instance price; add roughly USD 0.10–0.30 per 1M for the CPU share at
moderate QPS. AWS list prices, us-east-1, September 2026; S3 Vectors
storage quoted at 0.066 USD/GB-month from the ap-northeast-1 rate card.)*

Sanity-check it against §1: a full billion-vector DiskANN deployment at
USD 0.4/M/month is **USD 400/month plus the instance floor** — call it
USD 1,000/month for an `i8g.4xlarge` that is IOPS-idle — versus roughly
**USD 14,000–17,000/month** for the same corpus resident in DRAM. The
managed comparison, for calibration: Pinecone serverless list is around
0.33 USD/GB-month storage plus read and write units *(as of 2026)*, which
puts pure storage for 1M × 768-d fp32 at about USD 1.0/month before a
single query.

**The four honest caveats.**

```
  1. REPLICAS. Everything above is ×2 or ×3 for HA. A
     disk-based index replicates cheaply (flash is cheap);
     a RAM index does not. The gap WIDENS with replication.
  2. THE INSTANCE FLOOR. You cannot rent 0.064 GiB of RAM.
     Below ~50M vectors the disk design is dominated by the
     minimum instance, and simple in-RAM HNSW may be cheaper.
  3. BUILD. A monthly full rebuild of 1B vectors adds
     roughly USD 200–1,500/month amortised (§11.2).
  4. THE TAIL TAX. Sizing for ρ = 0.35 rather than 0.85
     costs ~2.4× the drives. That is not waste; it is the
     p99 you promised. Put it in the model explicitly.
```

---

## 15. Why not the alternatives

```
              N (vectors)
    10⁶        10⁷        10⁸        10⁹        10¹⁰
     │          │          │          │           │
  ┌──┴──────────┴───┐      │          │           │
  │ in-RAM HNSW     │      │          │           │
  │ (+ SQ/BQ)       │      │          │           │
  └─────────────────┘      │          │           │
        ┌─────────────────-┴──────────┴┐          │
        │ in-RAM IVF-PQ / RaBitQ       │          │
        └──────────────────────────────┘          │
                  ┌───────────────────────────────┴──┐
                  │ DiskANN / SPANN on local NVMe    │
                  └──────────────────────────────────┘
                        ┌─────────────────────────────┴──┐
                        │ sharded DiskANN, semantic route│
                        └────────────────────────────────┘
     ┌────────────────────────────────────────────────────┐
     │ object-storage ANN — any N, if p50 ≥ 100 ms is OK   │
     └────────────────────────────────────────────────────┘
```

| Alternative | Wins when | Loses because |
|---|---|---|
| In-RAM HNSW + BQ | N ≤ 10⁸, QPS high | RAM cost is linear and brutal |
| In-RAM IVF-PQ | N ≤ 10⁸, recall ~0.9 ok | no rescore → recall ceiling |
| GPU-resident (CAGRA) | N small, QPS enormous | HBM is 20× DRAM per byte |
| Object-storage ANN | cold, huge, cheap | ~100 ms–1 s floor |
| Shard in-RAM over 30 hosts | you already own them | pays RAM price 30 times |

Three specific rebuttals worth having ready:

**"Just use binary quantization, then it fits in RAM."** Sometimes right —
1-bit or 4-bit codes plus rescoring is genuinely strong, and Qdrant's
TurboQuant 4-bit datatype (1.18/1.19, 2026) exists precisely to make the
RAM path stretch further. But **rescoring needs the full vectors**, and if
those live on disk you have rebuilt DiskANN's read path with a worse graph.
If they live in RAM you have not saved the money you claimed to save.

**"Persistent memory / CXL removes the whole problem."** Intel Optane is
discontinued; CXL-attached memory pools are real in 2026 but priced far
closer to DRAM than to flash, and the latency (200–400 ns) buys you a
*different* index design, not this one. Watch it; do not plan on it.

**"Object storage is cheaper still."** It is — and if your workload is
analytical, batch, or tolerant of 100 ms–1 s, take it. S3 Vectors and
turbopuffer are the right answer for large cold corpora. They are the wrong
answer behind an interactive RAG endpoint with a 300 ms end-to-end budget,
because retrieval is one of five sequential stages in that budget.

---

## 16. Debugging recipes

### 16.1 Establish the floor before you blame the index

```bash
# 1. What can this drive actually do? (baseline, no index)
fio --name=randread --filename=/mnt/idx/probe --rw=randread \
    --bs=4k --iodepth=1  --numjobs=1 --time_based --runtime=30 \
    --ioengine=io_uring --direct=1 --group_reporting
#    → your S (unloaded service time). Expect 70–120 µs.
#    Re-run with --iodepth=64 → your µ (peak IOPS) and the
#    latency you pay for it. These two numbers are §3.2.

# 2. What is the index actually doing, per query?
iostat -x 1                 # r/s, rareq-sz, r_await, %util
biolatency-bpfcc -D 10 1    # per-device latency histogram
nvme smart-log /dev/nvme0n1 # media errors, throttling, wear
```

Then compute `IOs_per_query = (r/s) / QPS`. If that number is much larger
than `H × W`, you have found your bug before reading any code.

### 16.2 Symptom table

| Symptom | Most likely cause | Check |
|---|---|---|
| p50 fine, p99 10× | ρ too high; queueing | `%util`, `r_await` |
| Latency 2× expected | node spans 2 sectors | `rareq-sz` ≈ 8 KiB |
| Recall fell over weeks | deletes unconsolidated | avg degree, merge lag |
| Great in bench, bad live | bench ran warm-cache | drop caches, re-run |
| Throughput plateaus low | beam too wide, CPU-bound | perf, `%usr` vs `%iowait` |

Expanded, for the three that cost the most time:

**"p99 exploded, p50 is fine."** Nine times out of ten this is §3.2 and the
fix is fewer queries per drive, not a faster drive. Confirm with `r_await`
climbing while `r/s` is flat — that is the `S/(1−ρ)` curve, live. The
other one time it is the drive: SSD garbage collection, thermal throttling,
or a noisy co-tenant on shared network storage. `nvme smart-log` and
`%util` separate the two in thirty seconds.

**"Recall dropped and nothing changed."** Something changed. In order of
likelihood: (a) deletes accumulated and consolidation is behind — compare
current average out-degree against build-time average, and a drop over ~20%
is diagnostic; (b) the write stream shifted the data distribution and the
medoid is no longer central, so every query starts in the wrong place;
(c) somebody re-embedded a subset with a new model and you now have two
incompatible geometries in one index. Test (c) by measuring recall
separately on old and new ids — if they differ sharply, stop and rebuild.

**"The benchmark said 3 ms; production says 30 ms."** Almost always cache
state. A benchmark loop over 10,000 queries warms the page cache, the
medoid ball and the CPU's branch predictors. Production sees a cold, wide,
skewed query distribution. Re-run the benchmark with
`echo 3 > /proc/sys/vm/drop_caches` between rounds and with queries sampled
from a real log, not from the dataset's canned query file. Doc
[12](12-Vector-Search-Foundations.md) lists the other ways published ANN
numbers mislead; this is the one that specifically ambushes disk indices.

### 16.3 The four counters to export from day one

```
  1. ios_per_query        (r/s ÷ QPS)   → is the graph deep?
  2. drive_utilisation ρ                → is the tail explained?
  3. cache_hit_rate                     → is C = 3 paying off?
  4. avg_out_degree vs build            → is the graph rotting?
```

None of these is in a default dashboard. All four are one-line derivations
from counters you already have, and together they diagnose most of the
failure modes above without attaching a profiler.

---

## 17. What you should now be able to explain

- [ ] Why a gigabyte of DRAM costs ~50× a gigabyte of local NVMe, derived
      by subtracting two instance prices rather than quoted.
- [ ] Why the latency floor is `H × S/(1−ρ)`, and why "run the drive at
      35%" is a queueing consequence rather than folklore.
- [ ] Why beam width is a throughput dial and hop count is a latency dial.
- [ ] What `α` does to `RobustPrune`, and why `α = 2` on a line gives you
      neighbours at 1, 4 and 16 — a skip list without an ordering.
- [ ] How to pick `R` from `d`, `sizeof(elem)` and 4096, and what to do
      when a node no longer fits in one sector.
- [ ] Why co-locating the full-precision vector with the adjacency list
      makes reranking free, and why that beats a pure-PQ index that
      plateaus around 60% 1-recall@1.
- [ ] The trade between a graph index (few bytes, many dependent reads) and
      a clustered index (more bytes, one round trip), and why the clustered
      family updates more gracefully.
- [ ] Why `1 − (1−p)^F` means cutting fan-out from 32 to 6.3 matters more
      than the compute it saves.
- [ ] Why sharded build with `ℓ = 2` overlap and an edge-set union works,
      and what its ~20% latency penalty buys.
- [ ] Why a fresh index is an LSM-tree, what its merge lag alert is, and
      why a delete must be enforced on the **read** path.
- [ ] Roughly what a million vectors costs per month in each design, and
      which of the four ceilings binds first in yours.

**Next:** doc [16, Inverted Indexes and Top-k](16-Inverted-Indexes-and-Top-k.md)
— the lexical half of retrieval, where the same "skip work you can prove is
useless" instinct becomes WAND and MAXSCORE over posting lists. Hybrid
search is these two documents fused, and it inherits the tail-latency
arithmetic of §10.3 from both sides at once.

Sideways: doc
[07](../Part-1-Probabilistic-and-Streaming/07-MinHash-SimHash-and-LSH.md)
for the sketch-based route to the same problem, and doc
[11](../Part-2-Randomised-and-Approximation/11-Load-Balancing-Algorithms.md)
for the placement algorithms behind §10.1.

---

## References

**Core papers**

- Subramanya, Devvrit, Kadekodi, Krishnaswamy, Simhadri. *DiskANN: Fast
  Accurate Billion-point Nearest Neighbor Search on a Single Node.*
  NeurIPS 2019. Vamana, `RobustPrune`, `BeamSearch`, the 4 KiB layout, and
  every measured number in §5–§8 and §11.1.
- Chen, Zhang, Wang, et al. *SPANN: Highly-efficient Billion-scale
  Approximate Nearest Neighbor Search.* NeurIPS 2021. arXiv:2111.08566.
  Code in `microsoft/SPTAG`.
- Singh, Subramanya, Krishnaswamy, Simhadri. *FreshDiskANN.*
  arXiv:2105.09613, 2021.
- Xu et al. *SPFresh: Incremental In-Place Update for Billion-Scale Vector
  Search.* SOSP 2023.
- Gollapudi et al. *Filtered-DiskANN.* WWW 2023.
- Wang et al. *Starling: An I/O-Efficient Disk-Resident Graph Index
  Framework.* SIGMOD / PACMMOD 2024. arXiv:2401.02116.
- Tatsuno et al. *AiSAQ: All-in-Storage ANNS with Product Quantization for
  DRAM-free Information Retrieval.* arXiv:2404.06004.
- *In-Place Updates of a Graph Index for Streaming ANN Search*
  (IP-DiskANN). arXiv:2502.13826, 2025.
- Malkov, Yashunin. *HNSW.* TPAMI 2018. Fu et al. *NSG.* PVLDB 2019.
- Jégou, Douze, Schmid. *Product quantization for nearest neighbor
  search.* TPAMI 2011.
- Dean, Barroso. *The Tail at Scale.* CACM 56(2), 2013. §10.3.
- Simhadri et al. *Results of the Big ANN: NeurIPS'23 competition.*
  arXiv:2409.17424 — filtered, OOD, sparse and streaming tracks.

**Systems and numbers** *(verified September 2026)*

- Microsoft. *Cost-Effective, Low Latency Vector Search with Azure Cosmos
  DB.* VLDB 2025, arXiv:2505.05885; Ignite 2025 Cosmos DB search blog
  (300% lower p99; Sharded DiskANN +32% filtered recall).
- `microsoft/DiskANN` repository and workflow docs — `--PQ_disk_bytes`,
  `--build_PQ_bytes`, `--use_opq`, `--num_threads`; Rust rewrite with the
  Provider API.
- Milvus DISKANN documentation — `MaxDegree` 56, `SearchListSize` 100,
  `PQCodeBudgetGBRatio` 0.125, `SearchCacheBudgetGBRatio` 0.10,
  `BeamWidthRatio` 4.0.
- Timescale / TigerData, *Understanding DiskANN* and the pgvectorscale
  benchmarks (50M Cohere 768-d; StreamingDiskANN + Statistical Binary
  Quantization).
- Qdrant 1.18 / 1.19 release notes (TurboQuant; unified `memory` parameter
  with pinned / cached / cold tiers), August 2026.
- AWS: EC2 `i8g.4xlarge` (16 vCPU, 128 GiB, 3,750 GiB NVMe, 600k read
  IOPS, USD 1.3728/h), `r8g.4xlarge`, `x8g.8xlarge` list prices,
  us-east-1; S3 Vectors GA and the June 2026 query-charge reduction;
  GPU-accelerated k-NN index builds for OpenSearch.
- StorageReview enterprise SSD measurements (KIOXIA CM7 ~2.7M IOPS at
  ~189 µs; Memblaze PBlaze7 7940 ~1.1M at ~183 µs); Micron 7500 TLC
  datasheet (70 µs typical read latency).
- NVIDIA cuVS / CAGRA documentation; KIOXIA GPU-accelerated build report
  (4.8B × 1024-d: 28.4 days CPU → 1.4 days on four Hopper GPUs).
- turbopuffer architecture notes (DRAM → NVMe → object storage).
