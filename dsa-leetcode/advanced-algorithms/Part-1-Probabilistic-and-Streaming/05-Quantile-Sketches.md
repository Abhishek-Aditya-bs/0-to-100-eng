# Quantile Sketches: t-digest and DDSketch

> **Where this sits.** Fifth document in **Advanced-Algorithms → Part 1
> (Probabilistic and Streaming)**.
> [03 — HyperLogLog](03-HyperLogLog.md) answered *how many distinct*, and
> [04 — Count-Min Sketch](04-Count-Min-Sketch.md) answered *how often*. Both
> got away with a trick that does not work here: their answers are
> **decomposable**, so a shard can compute a partial answer and the coordinator
> combines partials with a `max` or a `+`. A quantile is not decomposable.
> There is no arithmetic on per-shard p99s that produces the fleet p99 — not
> the average, not the weighted average, not the max — and the proof is three
> lines long.
>
> This doc unlocks the two structures that fix it. It also fixes the single
> most common bug in production observability, which is not a race condition
> or an off-by-one but a **`avg()` wrapped around a percentile** in a Grafana
> panel, shipped by someone senior, believed by an entire org for two years.
>
> **Punchline:** you cannot merge percentiles, but you *can* merge the shape
> that percentiles are read off. The two shapes worth knowing are **t-digest**
> (variable-width clusters, superb rank accuracy in the tails, no worst-case
> guarantee) and **DDSketch** (logarithmically spaced fixed buckets,
> guaranteed *relative* error, merges by adding two arrays of counters).
> Latency wants relative error, which is why Prometheus native histograms,
> OpenTelemetry exponential histograms and Datadog distributions all
> independently converged on the DDSketch shape.

---

## 1. The felt problem: p99 is not a number you can add up

Start with the honest version of the system. You run 240 pods behind an
ingress. Each pod handles ~800 requests per second. You want one number on a
wall display: **the p99 latency of the whole service, over the last five
minutes.**

The exact answer requires sorting. Five minutes at 240 × 800 requests per
second is:

```
  240 pods × 800 rps × 300 s = 57,600,000 observations
```

At 8 bytes per `double`, holding one five-minute window is 461 MB of latency
values that exist for no reason other than to be sorted once and thrown away.
Do it per endpoint (say 60 endpoints) and per status class and you are at tens
of gigabytes of pure ceremony, plus a shuffle: the values live on 240 machines
and an exact quantile is a **global order statistic**, so somebody has to see
all of them.

This is not an implementation problem. It is a theorem.

> **Key idea.** Munro and Paterson (1980) proved that any algorithm computing
> an exact quantile in `p` passes over `n` items needs `Ω(n^(1/p))` space. One
> pass means `Ω(n)` — you must remember essentially everything. Exact
> streaming quantiles are impossible, not merely expensive.

```
 ┌────────────────────────────────────────────────────────┐
 │ WHY QUANTILES ARE HARDER THAN EVERY SKETCH BEFORE THIS │
 ├────────────────────────────────────────────────────────┤
 │ count(x)  → a counter.      merge: +                   │
 │ sum(x)    → a counter.      merge: +                   │
 │ max(x)    → one register.   merge: max                 │
 │ var(x)    → 3 counters.     merge: + (Welford)         │
 │ distinct  → HLL registers.  merge: max      (doc 03)   │
 │ freq(x)   → CM counters.    merge: +        (doc 04)   │
 │ ───────────────────────────────────────────────────    │
 │ p99(x)    → ???             merge: NOTHING WORKS       │
 │                                                        │
 │ Everything above is a SUM over elements, or a limit    │
 │ of one. p99 is a POSITION in a sorted order, and a     │
 │ position is a property of the whole set.               │
 └────────────────────────────────────────────────────────┘
```

**Definition, fixed for the rest of the document.** For a multiset `S` of `N`
values and `q ∈ [0,1]`, the `q`-quantile is the smallest value `v ∈ S` such
that at least a fraction `q` of `S` is `≤ v`. Equivalently it is the element at
position `⌈q·N⌉` in sorted order (the *nearest-rank* definition). `p99` means
`q = 0.99`.

- `q` — the quantile level, a fraction in `[0,1]`
- `N` — the number of observations
- `rank(v)` — the number of elements `≤ v`

> **Java dev note.** Do the heap arithmetic before you reach for a library.
> 57.6M latencies is a `long[]` of 461 MB if you are careful, and an
> `ArrayList<Long>` of ~1.15 GB (16-byte `Long` box + 4-byte compressed
> reference each) if you are not. The sort is the cheap part; the expensive
> part is 461 MB of *live* heap for the whole window, which is exactly the
> shape of allocation that stretches a ZGC pause, because the collector now
> has a half-gigabyte live set to trace. You will have made your p99 worse by
> measuring it.

---

## 2. The bug: `avg(p99)` is not p99, and no other arithmetic saves you

This section is the reason the document exists. Everything after it is
engineering; this part is arithmetic, and it is wrong in production right now
in most companies.

### 2.1 The counterexample

Two shards, 1,000 requests each. Latencies in milliseconds.

| Scenario | Shard A | Shard B |
|---|---|---|
| **X** | 1000 × 10 ms | 980 × 10 ms, 20 × 5000 ms |
| **Y** | 1000 × 10 ms | 500 × 10 ms, 500 × 5000 ms |

Compute the per-shard p99 with the definition above (`⌈0.99 × 1000⌉ = 990`,
so p99 is the 990th smallest value in each shard):

```
  SCENARIO X
  Shard A sorted:  [10 ms] × 1000            → 990th = 10 ms
  Shard B sorted:  [10]×980 , [5000]×20      → 990th = 5000 ms

  SCENARIO Y
  Shard A sorted:  [10 ms] × 1000            → 990th = 10 ms
  Shard B sorted:  [10]×500 , [5000]×500     → 990th = 5000 ms
```

**The per-shard summaries are byte-for-byte identical:**
`A = (n=1000, p99=10 ms)`, `B = (n=1000, p99=5000 ms)`.

Now the truth. `⌈0.99 × 2000⌉ = 1980`, so the global p99 is the 1980th
smallest of the 2000 combined values:

```
  SCENARIO X global sorted:
    positions 1 … 1980 : 10 ms   (1000 from A + 980 from B)
    positions 1981…2000: 5000 ms
    → position 1980  =  10 ms          TRUE p99 = 10 ms

  SCENARIO Y global sorted:
    positions 1 … 1500 : 10 ms   (1000 from A + 500 from B)
    positions 1501…2000: 5000 ms
    → position 1980  =  5000 ms        TRUE p99 = 5000 ms
```

> **Key idea.** Two inputs with **identical per-shard `(count, p99)`** have
> true global p99s of **10 ms and 5000 ms** — a factor of 500. Therefore
> **no function whatsoever** of the per-shard percentiles and counts can
> compute the global percentile. This is not "the average is a bad estimator".
> It is an information-theoretic impossibility: the information was destroyed
> at the shard.

### 2.2 It does not help to also ship the mean, or the max

The obvious rescue is "fine, I'll send count, mean, max and p99". Tighten the
construction:

| Scenario | Shard B contents | B: n / mean / max / p99 |
|---|---|---|
| **X′** | 980 × 10 ms, 20 × 5000 ms | 1000 / 109.8 / 5000 / 5000 |
| **Y′** | 979 × 4.9 ms, 21 × 5000 ms | 1000 / 109.8 / 5000 / 5000 |

(Shard A is 1000 × 10 ms in both.) Check Y′: sorted B is 979 small values then
21 at 5000, so the 990th is 5000 ms; the mean is
`(979 × 4.9 + 21 × 5000)/1000 = 109.8` to four significant figures — identical
to X′'s `(980 × 10 + 20 × 5000)/1000 = 109.8`.

Globally, X′ still gives 10 ms at position 1980, and Y′ gives:

```
  positions 1 …  979 : 4.9 ms
  positions 980…1979 : 10 ms       (all of shard A)
  positions 1980…2000: 5000 ms
  → position 1980 = 5000 ms
```

Same 500× gap, now with the count, mean, max **and** p99 matching exactly. The
lesson generalises: quantiles are not determined by any fixed finite set of
moments, which is precisely why moment-based sketches only ever get
*average*-case rank guarantees.

### 2.3 What each wrong fix actually computes

Using scenario X (truth: **10 ms**) and Y (truth: **5000 ms**):

| Method | Scenario X | Scenario Y | Verdict |
|---|---|---|---|
| `avg(p99)` | 2505 ms | 2505 ms | 250× high / 2× low |
| count-weighted `avg` | 2505 ms | 2505 ms | same, no better |
| `max(p99)` | 5000 ms | 5000 ms | 500× high / correct |
| `min(p99)` | 10 ms | 10 ms | correct / 500× low |
| **truth** | **10 ms** | **5000 ms** | — |

Note the direction of the error is not even consistent. `avg(p99)` was 250×
**too high** in X and 2× **too low** in Y. You cannot correct for it with a
fudge factor, and you cannot reason about which way your dashboard lies.

The count-weighted average deserves a specific execution, because it is the
"sophisticated" wrong answer. One broken canary pod serving 200 requests all
at 5000 ms, plus 9,800 healthy requests at 10 ms:

```
  weighted avg = (200×5000 + 9800×10) / 10,000 = 109.8 ms

  truth: ⌈0.99 × 10,000⌉ = 9900th smallest
     positions     1 … 9800 : 10 ms
     positions  9801…10000  : 5000 ms   → 5000 ms
```

**Read it as:** weighting by request count silently converts a percentile
question into a mean question. It is 45× too low, and it is too low precisely
when a pod is on fire — exactly when you needed it to be right.

### 2.4 The one thing that *is* true

There is a valid bound, and it is worth knowing so you can state it and then
discard it.

```
  min_i q_i   ≤   Q   ≤   max_i q_i
```

**Read it as:** the global `q`-quantile lies somewhere between the smallest and
the largest of the per-shard `q`-quantiles.

- `q_i` — the `q`-quantile of shard `i`
- `Q` — the `q`-quantile of the union of all shards

*Why the upper bound holds.* Let `M = max_i q_i`. In shard `i`, at least
`⌈q·n_i⌉` items are `≤ q_i ≤ M`. Summing over shards, at least `q·N` items in
the union are `≤ M`, so the `⌈qN⌉`-th smallest is `≤ M`. The lower bound is the
mirror argument on items strictly below `min_i q_i`.

Both bounds are **tight** — scenarios X and Y each hit one of them. So the
honest statement your dashboard could make from per-shard p99s is *"the fleet
p99 is somewhere in [10 ms, 5000 ms]"*: a true sentence, and a useless one.

```
 ┌────────────────────────────────────────────────────────┐
 │ THE ONLY TWO CORRECT ARCHITECTURES                     │
 ├────────────────────────────────────────────────────────┤
 │ (a) ship every observation to one place and sort       │
 │     ─ exact; costs O(N) network + memory               │
 │ (b) ship a MERGEABLE SUMMARY, merge the summaries,     │
 │     read the quantile off the merged summary           │
 │     ─ wrong by a bounded, stated amount                │
 │     ─ costs O(sketch) network, independent of N        │
 │                                                        │
 │ There is no (c).                                       │
 └────────────────────────────────────────────────────────┘
```

> **Java dev note.** The most common way this bug enters a Spring Boot codebase
> is not Grafana — it is Micrometer's `percentiles` property.
> `management.metrics.distribution.percentiles=0.95,0.99` makes each JVM
> compute its *own* p99 locally and publish it as a gauge tagged
> `quantile="0.99"`. Every dashboard that then does
> `avg(http_server_requests_seconds{quantile="0.99"})` over your pods is
> executing exactly the arithmetic above. The correct property is
> `percentiles-histogram=true`, which publishes **bucket counts**; those are
> counters, counters add, and `histogram_quantile()` then runs on the summed
> buckets. Same one-line config file, opposite mathematical status. See
> [SRE 18 — SLIs, SLOs and Error Budgets](../../Platform-Engineering-and-SRE/Part-4-SRE-Practice/18-SLIs-SLOs-and-Error-Budgets.md),
> which lists `avg()` over per-pod p99s in its anti-pattern table for the same
> reason.

---

## 3. Mergeability, defined properly

Before comparing algorithms we need the property they are being compared on.
Agarwal et al. (*Mergeable Summaries*, PODS 2012) give the definition the
literature uses.

A summary `S(·)` of size `k` is **fully mergeable** if there is an operation
`merge` such that for any two disjoint inputs `D1`, `D2`:

```
  merge( S(D1), S(D2) )   is a valid summary of  D1 ∪ D2
  with the SAME size k and the SAME error bound
```

**Read it as:** merging must not degrade. If you merge 240 pod-level sketches
into one, the result must be as accurate as a single sketch built from all the
data, and no bigger than one sketch.

- `D1, D2` — disjoint multisets of observations
- `k` — the space bound of the summary, independent of `|D|`

Three grades exist, and the distinction decides your architecture:

| Grade | Meaning | Example |
|---|---|---|
| Fully mergeable | arbitrary merge tree, no error growth | DDSketch, HDR, HLL |
| One-way mergeable | merge a summary into a *stream*, not a tree | GK, t-digest (formally) |
| Not mergeable | boundaries depend on data | equi-depth histograms |

Why "one-way" matters operationally: a one-way mergeable summary survives an
ordered `agent → gateway → backend` fan-in, but its error bound is no longer
proven once you build a *tree* — and a metrics pipeline is nothing but trees.

```
   THE MERGE TREE A METRICS PIPELINE ACTUALLY BUILDS

     pod  pod  pod  pod    pod  pod  pod  pod
       \  /      \  /        \  /      \  /
       node      node        node      node
          \       /             \       /
          gateway A             gateway B
                 \                 /
              region rollup (1 min)
                       ▼
              time rollup (1 h, 1 d)

   depth ≈ log2(240) + log2(60) + log2(24) ≈ 8+6+5 = 19
   Any per-merge error growth compounds nineteen times.
```

---

## 4. The idea in one picture: two different currencies of "wrong"

Every quantile sketch is wrong. The whole field is a fight over **which axis
you are wrong on**. There are exactly two, and picking the wrong one is how
teams end up with a technically-correct sketch that is useless for latency.

```
      value axis  ─────────────────────────────────►
                  10ms     100ms      1s       10s

   rank   ┌──────────────────────────────────────┐
   axis   │                          ╱▔▔▔▔▔▔▔▔▔▔ │ 1.0
     │    │                       ╱              │
     ▼    │                 ╱▔▔▔                 │ 0.5
          │        ╱▔▔                           │
          │  ╱                                   │ 0.0
          └──────────────────────────────────────┘

  RANK ERROR (ε)      the value I return has true rank
                      within ±εN of the one you asked
                      for.  Measured VERTICALLY.

  RELATIVE ERROR (α)  the value I return satisfies
                      |x̃ − x_q| ≤ α · x_q.
                      Measured HORIZONTALLY, scaled by
                      the value itself.
```

**Read it as:** rank error says *"I might give you the p98.5 instead of the
p99."* Relative error says *"I will give you the p99, correct to ±1% of its
value."* These are different promises and neither implies the other.

- `ε` (epsilon) — the rank-error parameter, a fraction of `N`
- `α` (alpha) — the relative-error parameter, a fraction of the value
- `x_q` — the true `q`-quantile value; `x̃` its estimate

### Why latency specifically wants relative error

This is the argument that produced DDSketch, and it is worth internalising
because it is *not* obvious. Take the Datadog measurement from the DDSketch
paper: 2 million real web request response times, heavy-tailed.

```
  A sketch with rank accuracy ε = 0.005 asked for p99
  is allowed to return anything between p98.5 and p99.5.

  On that real data:
      p98.5  ≈    2 seconds
      p99.5  ≈   20 seconds

  A "0.5% accurate" sketch legally returns 2s or 20s.
  One is an annoyed user; the other is an abandoned cart.
```

The reason is the shape of the CDF: in the tail it is nearly **flat in rank
and steep in value**, so a small vertical error becomes an enormous horizontal
one. A rank guarantee is a guarantee about the axis you do not care about.

Conversely, rank error is exactly right when you are asking *"what fraction of
requests were slower than 400 ms?"* — a `histogram_fraction` question rather
than a `histogram_quantile` one. Notice this is why SLO practice prefers
threshold ratios over percentile thresholds; see the SRE SLO doc.

| Question you are asking | Guarantee you want |
|---|---|
| "What is p99 latency?" | relative (α) |
| "What fraction was under 400 ms?" | rank (ε) |
| "Is p99.9 regressing week over week?" | relative (α) |
| "Median household income" | rank (ε) |
| "Is this request an outlier?" | relative (α) |

---

## 5. Baseline: reservoir sampling, and why it is not enough

The honest baseline. Keep `k` items uniformly sampled from a stream of unknown
length, then answer quantile queries by sorting the reservoir.

**Algorithm R** (Vitter 1985), the version everyone can write from memory:

```java
// Reservoir sampling, Algorithm R. O(1) memory per item.
final class Reservoir {
    private final double[] buf;
    private long seen = 0;
    private final SplittableRandom rnd = new SplittableRandom();

    Reservoir(int k) { this.buf = new double[k]; }

    void offer(double x) {
        if (seen < buf.length) {
            buf[(int) seen] = x;
        } else {
            long j = rnd.nextLong(seen + 1);   // 0 .. seen
            if (j < buf.length) buf[(int) j] = x;
        }
        seen++;
    }

    double quantile(double q) {   // sort a copy, index it
        int n = (int) Math.min(seen, buf.length);
        double[] c = Arrays.copyOf(buf, n);
        Arrays.sort(c);
        return c[Math.min(n - 1, (int) Math.ceil(q * n) - 1)];
    }
}
```

**Correctness in one line.** By induction: after `n` items every item is in the
reservoir with probability exactly `k/n`. Item `n+1` enters with probability
`k/(n+1)`; an incumbent survives with probability
`1 − (k/(n+1))·(1/k) = n/(n+1)`, so its inclusion probability becomes
`(k/n)·(n/(n+1)) = k/(n+1)`. Uniform, forever.

### The error, honestly

The reservoir is an i.i.d. sample, so the Dvoretzky–Kiefer–Wolfowitz (DKW)
inequality bounds the whole empirical CDF at once:

```
  P( sup_x |F̂(x) − F(x)| > ε )  ≤  2 · exp(−2 k ε²)
```

**Read it as:** the chance that the sampled CDF is off by more than `ε` in rank
*anywhere* falls off exponentially in the reservoir size times `ε` squared.

- `F(x)` — the true CDF; `F̂(x)` the reservoir's empirical CDF
- `sup_x` — worst case over all values `x`
- `k` — reservoir size

Solve for the size you need at `ε = 0.01` with 99% confidence:

```
  k  =  ln(2/δ) / (2 ε²)
     =  ln(200)  / (2 × 0.0001)
     =  5.298    / 0.0002
     ≈  26,500 samples   →  212 KB as double[]
```

- `δ` (delta) — the failure probability, here 0.01

That is a **rank** guarantee, and it costs 212 KB. A Greenwald–Khanna summary
gives the same `ε = 0.01` rank guarantee, deterministically, in about 2,300
tuples ≈ 37 KB — roughly 6× less. Sampling is the most expensive way to buy a
rank guarantee.

### The tail problem is worse than the size problem

```
  reservoir k = 1,000
    expected samples above the true p99    =  10
    expected samples above the true p99.9  =   1
    expected samples above the true p99.99 =   0.1

  → your "p99.9" is essentially the reservoir maximum:
    an estimator with unbounded variance on a heavy tail.
```

A reservoir of size `k` can say nothing meaningful about quantiles beyond
about `1 − 10/k`. For p99.9 you need `k ≈ 100,000` before you have 100 samples
in the region of interest, and even then the *relative* error on the value is
whatever the tail's local spread happens to be — unbounded.

> **Java dev note.** This is exactly Dropwizard Metrics' `Timer`. Its default
> `ExponentiallyDecayingReservoir` holds **1028** samples with a decay factor
> `α = 0.015` biasing to the last five minutes. The documentation's own
> justification — "99.9% confidence with a 5% margin of error assuming a normal
> distribution" — contains the two words that make it wrong for latency:
> *normal distribution*. Latency is log-normal-to-Pareto. And because the
> percentile is computed inside the JVM, it is a **client-side percentile**:
> not mergeable, so §2 applies to every one of them. If you still have
> `com.codahale.metrics.Timer` on a hot path in 2026, its p999 is decoration.

Reservoirs do have one genuine virtue: they are **fully mergeable** if you keep
the item counts and do a weighted merge (draw from each reservoir in
proportion to its `seen` count). They are the right answer when you need the
*items themselves* — for example, tail-based trace sampling, which is
[06 — The Streaming Model](06-Streaming-Algorithms.md).

---

## 6. Greenwald–Khanna: the optimal rank-error summary

GK (SIGMOD 2001) is the deterministic gold standard for rank error, and it is
worth understanding because it defines the guarantee that DDSketch was
invented to *reject*.

### The data structure

An ordered list of tuples `(v_i, g_i, Δ_i)` where:

- `v_i` — an actual observed value, kept verbatim
- `g_i` — `r_min(v_i) − r_min(v_{i−1})`, the number of ranks this tuple "owns"
- `Δ_i` — `r_max(v_i) − r_min(v_i)`, the uncertainty in this tuple's rank

so that:

```
  r_min(v_i)  =  Σ_{j ≤ i} g_j
  r_max(v_i)  =  r_min(v_i) + Δ_i
```

**Read it as:** the summary never claims to know a value's exact rank; it
stores a *band* `[r_min, r_max]` for each retained value, and the band width is
what compression buys.

**The invariant** that gives the guarantee:

```
  g_i + Δ_i  ≤  ⌊2 ε N⌋      for every i
```

**Read it as:** no retained value's rank is uncertain by more than `2εN`, so any
rank query answered from the summary is off by at most `εN`.

### Worked micro-example

`N = 20` observations, `ε = 0.1`, so the band budget is `⌊2 × 0.1 × 20⌋ = 4`.
A legal summary after compression:

| `v_i` | `g_i` | `Δ_i` | `r_min` | `r_max` |
|---|---|---|---|---|
| 10 | 1 | 0 | 1 | 1 |
| 23 | 3 | 1 | 4 | 5 |
| 40 | 3 | 1 | 7 | 8 |
| 55 | 3 | 1 | 10 | 11 |
| 78 | 3 | 1 | 13 | 14 |
| 96 | 3 | 1 | 16 | 17 |
| 120 | 4 | 0 | 20 | 20 |

Seven tuples for twenty items, and `Σ g_i = 20` as required. Query the median:

```
  q = 0.5  →  target rank r = ⌈0.5 × 20⌉ = 10
  find i with r_min(v_i) ≤ r ≤ r_max(v_i) + εN
  tuple (55, 3, 1): r_min = 10, r_max = 11
  → return 55, guaranteed true rank ∈ [10 − 2, 10 + 2]
```

**Compression** repeatedly deletes tuple `i` by folding `g_i` into `g_{i+1}`
whenever `g_i + g_{i+1} + Δ_{i+1} ≤ ⌊2εN⌋`. Deleting a tuple costs nothing in
guarantee because the invariant is preserved by construction — that is the
whole algorithm.

### The two facts to remember

```
  space  =  Θ( (1/ε) · log(ε N) )      ← proven OPTIMAL (2020)
  error  =  |r̃(v) − r(v)| ≤ ε N        ← deterministic, no randomness
```

- `r̃(v)` — the rank the summary reports for value `v`

At `ε = 0.01`, `N = 10^9`: `(1/0.01) × log2(10^7) ≈ 100 × 23.3 ≈ 2,330` tuples.
That is genuinely small.

### Why Datadog abandoned it anyway

GK is **one-way mergeable only** — you can absorb a summary into a running
summary, but there is no proven bound for a general merge tree, which §3 showed
is what a metrics pipeline builds.

And even where you can merge it, the guarantee is on the wrong axis. Datadog
shipped GK first (their optimised `GKArray` is still in the DDSketch
repository) and replaced it because, in their words, *"the relative-accuracy
errors for higher quantiles generated by the rank-error sketch proved to be
unacceptable"* — the 2-seconds-or-20-seconds problem from §4. GK promises
"±1% of the **rank**"; operations needs "±1% of the **latency**". On a
flat-tailed CDF those coincide; on a real one they differ by an order of
magnitude, and the gap widens the further out you look.

---

## 7. t-digest: variable-resolution clustering

Ted Dunning's t-digest (2013; the definitive write-up is Dunning & Ertl,
*Computing Extremely Accurate Quantiles Using t-Digests*, and Dunning,
*The t-digest: efficient estimates of distributions*, Software Impacts 7,
2021) attacks the tail problem from the rank side: keep **more resolution
where `q` is near 0 or 1**.

### The structure

A sorted list of **centroids**, each a `(mean, count)` pair. That is the whole
state. A digest with compression `δ` (delta) holds at most `⌈δ⌉` centroids and
at least about `⌊δ/2⌋`.

```
   FIXED-WIDTH BUCKETS (histogram)
   ├────┼────┼────┼────┼────┼────┼────┼────┤
   equal resolution everywhere; wasted in the
   middle, useless in the tail

   t-DIGEST CENTROIDS (δ = 10, n = 1000 points)
   ├─┼───────┼──────────┼───────┼─┤
    96   250      309     250   95   ← weights
    ▲                              ▲
    tail clusters are small        tail clusters
    → fine resolution              are small
```

### The scale function — the actual idea

Instead of bounding cluster size in *count*, t-digest bounds it in a warped
coordinate `k`. Define a non-decreasing **scale function** from quantile `q` to
notional index `k`. The classic one:

```
                 δ
   k1(q)  =  ───────  ·  arcsin(2q − 1)
              2 · π
```

**Read it as:** map the quantile `q ∈ [0,1]` onto an index `k` using an arcsine
warp, so that equal steps in `k` correspond to *small* steps in `q` near the
edges and *large* steps in `q` near the middle.

- `δ` (delta) — the compression parameter; larger means more centroids
- `k1(q)` — the notional index; ranges over `[−δ/4, +δ/4]`
- `arcsin` — inverse sine, in radians

**The size bound.** Every cluster `C` must satisfy:

```
  |C|_k  =  k(q_right) − k(q_left)  ≤  1
```

**Read it as:** a cluster may span at most one unit of the warped index. Adjacent
clusters that could be merged without breaking this are merged.

- `q_left` — the quantile at the cluster's lower edge, `W_left(C)/n`
- `q_right` — `q_left + |C|/n`
- `|C|` — the cluster's weight (number of points it summarises)

### Why this gives tail accuracy — the derivation nobody writes down

Differentiate `k1` to find how wide a unit-`k` cluster is in quantile space:

```
   dk        δ            1
   ──  =  ──────  ·  ───────────────
   dq      2 · π      √( q (1 − q) )
```

Invert to get the cluster width in `q`:

```
                  2 · π
   Δq(q)  ≈   ─────────  ·  √( q (1 − q) )
                  δ
```

**Read it as:** the quantile-space width of a cluster — which *is* the rank
error at that point — shrinks like the square root of `q(1−q)`. At the median
it is widest; at the tails it collapses.

- `Δq(q)` — the fraction of all data inside the cluster covering quantile `q`

Put real numbers on it, `δ = 100`:

| `q` | `√(q(1−q))` | cluster width `Δq` | rank error |
|---|---|---|---|
| 0.5 | 0.500 | 3.14% | ±1.57% |
| 0.9 | 0.300 | 1.88% | ±0.94% |
| 0.99 | 0.0995 | 0.63% | ±0.31% |
| 0.999 | 0.0316 | 0.20% | ±0.10% |
| 0.9999 | 0.0100 | 0.063% | ±0.03% |

That table is the entire value proposition: **rank error at p99.9 is 15× better
than at the median, from the same 100-centroid structure.** A GK summary or a
uniform histogram gives you the same error everywhere, and "everywhere" is
dominated by the boring middle.

The other scale functions trade differently:

| Scale fn | Form | Cluster width `Δq` | Character |
|---|---|---|---|
| `k0` | `δq/2` | constant | uniform rank error |
| `k1` | `arcsin` warp | `∝ √(q(1−q))` | the classic default |
| `k2` | log-odds `log(q/(1−q))` | `∝ q(1−q)` | relative rank error |
| `k3` | one-sided log | `∝ min(q, 1−q)` | strongest tail focus |

`k2` and `k3` give *relative* rank error — the error in `(1 − q)` is a constant
fraction — which is the guarantee style of Apache DataSketches' ReqSketch. As
of the current reference implementation, `k2` is the default for the merging
digest.

### Merging

Merging two digests is: concatenate the centroid lists, sort by mean, and sweep
once, absorbing consecutive centroids while the combined `k`-size stays `≤ 1`.
Cost is `O(m log m)` in the number of centroids, and the result is a valid
digest of the union.

```
   MERGE OF TWO DIGESTS

   A:  (10,40) (12,300) (48,300) (91,40)
   B:  (11,50) (13,280) (52,280) (99,50)
        │  concatenate, sort by mean,
        │  sweep absorbing while k-size ≤ 1
        ▼
   (10.6,90) (12.5,580) (49.9,580) (94.6,90)
       ▲                              ▲
       tails stay narrow: they hit the k-size
       bound after absorbing few points
```

### Worked micro-example: where the centroid boundaries fall

`δ = 10`, so `k` runs from `−2.5` to `+2.5`, giving 5 unit steps. Invert `k1`
to find the quantile boundaries — `q = (1 + sin(2πk/δ))/2`:

| `k` | `sin(2πk/δ)` | boundary `q` | cluster span |
|---|---|---|---|
| −2.5 | −1.000 | 0.0000 | — |
| −1.5 | −0.809 | 0.0955 | 0.0955 |
| −0.5 | −0.309 | 0.3455 | 0.2500 |
| +0.5 | +0.309 | 0.6545 | 0.3090 |
| +1.5 | +0.809 | 0.9045 | 0.2500 |
| +2.5 | +1.000 | 1.0000 | 0.0955 |

With `n = 1000` points that is centroid weights of roughly
`96, 250, 309, 250, 95` — matching the picture at the top of this section. The
outer clusters hold 9.5% of the data each; the middle one holds 31%. Crank `δ`
to 100 and the outermost cluster covers `q ∈ [0, 0.000247]` — 247 points out of
a million, so p99.99 is resolved to about 0.025% in rank.

### The honest caveat: t-digest has no worst-case guarantee

This is the part vendor documentation omits. Cormode, Mishra, Ross and Veselý
(*Theory meets Practice at the Median*, KDD 2021, arXiv 2102.09299) proved
t-digest's error can be made **arbitrarily bad**:

```
  scale fn   worst-case additive rank error, δ → ∞
  ─────────────────────────────────────────────────
  k0         (δ−2)/(δ−1)   →  approaches 1.0
  k2         approaches 0.5
  k3         approaches 1.0
```

Worse, they show it is not only adversarial input. On **i.i.d. samples** from a
signed log-uniform-squared distribution (values spread over many orders of
magnitude, both signs), with `δ = 500` and `N = 2^20`, the merging t-digest
showed **−30% absolute rank error at q = 0.8** — a sketch occupying 2,752 bytes
that would have been *more accurate at q = 0.8 by simply reporting the maximum
input value* (+20% error). ReqSketch, at comparable size (2,624 bytes), stayed
near zero error.

> **Key idea.** t-digest is an *empirically excellent, formally unguaranteed*
> structure. The failure mode is data spanning many orders of magnitude with
> both signs — which is common in finance and in raw sensor data, and rare in
> latency (positive, and usually within 5–6 decades). Use it knowing which
> side of that line your data is on.

> **Java dev note.** The reference implementation is `com.tdunning:t-digest`.
> Two variants ship: `MergingDigest` (buffer, sort, sweep — allocation-light,
> the one you want in a hot loop) and `AVLTreeDigest` (clustering, slightly
> smaller, more per-insert overhead). At `δ = 100` a `MergingDigest` is a few
> kilobytes and `add()` amortises to a buffer write plus an occasional sort —
> tens of nanoseconds. It is not thread-safe; the standard pattern is one
> digest per `ThreadLocal` or per shard, merged on scrape, which works only
> *because* the structure is mergeable in practice.

---

## 8. DDSketch: deriving the only shape that gives relative error

Masson, Rim and Lee (Datadog), *DDSketch: A Fast and Fully-Mergeable Quantile
Sketch with Relative-Error Guarantees*, PVLDB 12(12), 2019. This is the
algorithm that, once you see the derivation, you cannot un-see: the answer is
forced.

### 8.1 Start from the requirement, not from a data structure

**Requirement.** For every value `x` in the stream, the sketch's answer `x̃`
must satisfy `|x̃ − x| ≤ α·x`.

**Design constraint.** The sketch is a set of buckets partitioning `(0, ∞)` into
intervals `(a_{i−1}, a_i]`, and every value falling in bucket `i` gets the same
answer `x̃_i`. (This is what makes it mergeable: boundaries are fixed in
advance, not derived from data.)

Now just ask when that is *possible*. The answer must lie in
`[x(1−α), x(1+α)]` for **every** `x` in the bucket. The intersection of those
intervals over the whole bucket is non-empty if and only if:

```
   a_i · (1 − α)   ≤   a_{i−1} · (1 + α)

           a_i        1 + α
   ⟺     ───────  ≤  ───────   :=  γ
          a_{i−1}      1 − α
```

**Read it as:** the constraint at the top of the bucket (must not overshoot
downward) and at the bottom of the bucket (must not overshoot upward) can only
be satisfied together if consecutive boundaries differ by at most the factor
`γ`.

- `α` (alpha) — the target relative accuracy, e.g. 0.01 for 1%
- `γ` (gamma) — the forced bucket growth ratio, `(1+α)/(1−α)`
- `a_i` — the upper boundary of bucket `i`

> **Key idea.** **Geometric buckets are not a design choice — they are the
> unique solution.** Any bucketing scheme with a relative-error guarantee must
> have boundaries in geometric progression, and `γ = (1+α)/(1−α)` is the
> largest legal ratio, hence the fewest possible buckets. DDSketch is optimal
> by construction.

Take the largest legal ratio, `a_i = γ^i`. Then insertion is:

```
   i  =  ⌈ log_γ (x) ⌉ ,    B[i] += 1
```

**Read it as:** the bucket index is the ceiling of the log of the value in base
`γ`. Nothing else is stored.

- `B[i]` — a counter, one per occupied bucket index `i ∈ ℤ`

And the estimator that sits exactly at the guarantee boundary on both sides:

```
             2 · γ^i
   x̃_i  =  ─────────   =   γ^i · (1 − α)
              γ + 1
```

**Read it as:** report the top of the bucket, shaded down by exactly `α`.

*Check both ends.* At `x = γ^i` (top of bucket): error is
`αγ^i = αx` — exactly at the bound. At `x → γ^{i−1}` (bottom):
`x̃/x = γ(1−α) = 1 + α` — exactly at the bound. The estimator is tight; there is
no slack being wasted.

### 8.2 Merge, in one line

```java
// The entire merge operation.
void merge(DDSketch other) {
    other.buckets.forEach((idx, count) ->
        this.buckets.merge(idx, count, Long::sum));
    this.zeroCount += other.zeroCount;
    this.count     += other.count;
    this.min = Math.min(this.min, other.min);
    this.max = Math.max(this.max, other.max);
}
```

Because bucket boundaries are `γ^i` for a `γ` fixed at configuration time, two
sketches from two pods have *the same* bucket grid. Merging is adding two
sparse integer vectors. It is commutative, associative and **lossless** — the
merged sketch is bit-identical to a sketch built from the concatenated stream.
That is full mergeability in the PODS-2012 sense, with zero error growth over
the 19-level merge tree of §3.

### 8.3 Sizing: the numbers you quote in a design review

Buckets per decade:

```
   ln γ  =  ln( (1+α)/(1−α) )  =  2 · artanh(α)  ≈  2α

                        ln 10       1.151
   buckets/decade  =  ─────────  ≈  ──────
                        ln γ           α
```

**Read it as:** the number of buckets needed to cover one factor of ten in
value is about 1.151 divided by your target relative accuracy.

- `artanh` — inverse hyperbolic tangent; `artanh(α) ≈ α + α³/3`

| `α` | `γ` | buckets / decade | buckets / octave |
|---|---|---|---|
| 5% | 1.1053 | 23.0 | 6.9 |
| 2% | 1.0408 | 57.6 | 17.3 |
| 1% | 1.0202 | 115.1 | 34.7 |
| 0.1% | 1.0020 | 1151 | 346.6 |

Worked sizing for a latency sketch at `α = 1%`, covering 80 µs to 1 year — the
paper's own example:

```
   dynamic range  =  1 year / 80 µs
                  =  3.156e7 s / 8e−5 s
                  =  3.94e11
                  =  11.6 decades

   buckets needed =  11.6 × 115.1  ≈  1,336

   Datadog ships m = 2048 → 700 buckets of headroom.
   Dense storage: 1336 × 8 B ≈ 10.7 KB
   Sparse storage (real traffic): far less
```

Measured on real data in the paper: for a Pareto stream the sketch holds around
**900 bins at n = 10^10** — less than half the 2048 limit. Insert throughput was
**100 million values in under 5 seconds** (roughly 50 ns per insert, 3.1 GHz
laptop, 2019).

### 8.4 Bounding the size: collapsing the lowest buckets

Worst-case, the number of *occupied* buckets grows with the data range, so
DDSketch caps it at `m` and, on overflow, **folds the lowest occupied bucket
into its neighbour**:

```
   before, m = 6:
     idx:  -3   -2   -1    0    1    2    3
     cnt:   4    9   17   30   22   11    1   ← 7 occupied

   collapse lowest:
     idx:       -2   -1    0    1    2    3
     cnt:       13   17   30   22   11    1   ← 6 occupied
                 ▲
                 4 + 9, boundary now wrong for these

   The collapsed region loses its α guarantee.
   Everything above it keeps it, exactly.
```

The paper's Proposition 4 states the sufficient condition for a query to be
unaffected:

```
   x_1  ≤  x_q · γ^(m−1)
```

**Read it as:** the quantile you asked for is still `α`-accurate as long as the
stream's maximum is within the sketch's dynamic range of that quantile's value.

- `x_1` — the maximum value in the stream
- `x_q` — the true `q`-quantile value
- `m` — the bucket cap

At `α = 1%, m = 2048` that dynamic range is 17.8 decades. Your p50 stops being
guaranteed only when a single request is 10^17 times slower than the median.
This is why the trade is safe for latency and worth checking for anything else.

The paper also derives a probabilistic size bound for heavy-tailed input: for
Pareto data (`a = 1`) a sketch of size **3,380** maintains 1%-accurate upper-half
order statistics for over a million samples with probability > 0.99991, and
size **10,000** does it for `exp(46)` samples.

### 8.5 Zero, negatives, and the log call

Three implementation facts that matter:

```
 ┌──────────────────────────────────────────────────────┐
 │ x > 0   →  positive bucket store, idx = ⌈log_γ x⌉    │
 │ x = 0   →  a dedicated zeroCount counter             │
 │           (plus everything within float epsilon)     │
 │ x < 0   →  a MIRRORED store on |x|, and collapses    │
 │           run from the HIGHEST index, not lowest     │
 └──────────────────────────────────────────────────────┘
```

And the hot-path optimisation: `⌈log_γ x⌉` needs a logarithm per insert. The
"fast" mappings in the reference implementations avoid it by reading the IEEE-754
exponent bits directly and interpolating `log2` across the mantissa with a
quadratic or cubic polynomial. The cost is bucket-count inflation — the paper
measures **DDSketch (fast) at up to 2× the memory of DDSketch (log)** for the
same `α` — in exchange for a materially cheaper insert.

> **Java dev note.** The exponent extraction is exactly what you would write:
> `int e = (int)((Double.doubleToRawLongBits(x) >> 52) & 0x7FF) - 1023;` gives
> `⌊log2 x⌋` in two instructions, and the mantissa
> `(bits & 0x000F_FFFF_FFFF_FFFFL)` scaled to `[1,2)` feeds the polynomial.
> `Math.log` *is* a HotSpot intrinsic and is not slow in absolute terms, but at
> 800k inserts per second per pod on a shared metrics thread it is a real line
> item. Also note the insert is `index + array increment` — no allocation, no
> branch on data — so a per-core striped `long[]` (the `LongAdder` pattern)
> gives you a lock-free concurrent sketch that merges by summing the stripes.

### 8.6 End-to-end worked example: the merge that §2 said was impossible

Same two shards from §2, scenario Y, now with `α = 5%` so the arithmetic is
readable. `γ = 1.05/0.95 = 1.10526`, `ln γ = 0.10009`.

```
   Index for 10 ms   =  ⌈ ln(10)  / 0.10009 ⌉ = ⌈23.00⌉ = 23
   Index for 5000 ms =  ⌈ ln(5000)/ 0.10009 ⌉ = ⌈85.07⌉ = 86

   Shard A sketch:  { 23: 1000 }
   Shard B sketch:  { 23:  500 , 86: 500 }

   merged = { 23: 1500 , 86: 500 }   n = 2000
```

Read p99 off the merged sketch. Target rank `⌈0.99 × 2000⌉ = 1980`. Walk the
buckets in index order accumulating counts:

```
   idx 23: cum = 1500     1500 < 1980, keep going
   idx 86: cum = 2000     2000 ≥ 1980, stop here

   x̃  =  γ^86 · (1 − α)
      =  e^(86 × 0.10009) × 0.95
      =  e^8.6077 × 0.95
      =  5464.8 × 0.95
      =  5191.6 ms
```

True answer: 5000 ms. Error: `191.6 / 5000 = 3.83%`, inside the promised 5%.
Repeat with scenario X (`B = {23: 980, 86: 20}`, merged `{23: 1980, 86: 20}`):
cum at idx 23 is 1980 ≥ 1980, so it stops there and returns
`γ^23 × 0.95 = 10.02 × 0.95 = 9.52 ms` against a truth of 10 ms — 4.8% error.

**Two identical per-shard p99s, two correct global answers, from 2–3 integers
per shard.** That is the entire point of the document.

---

## 9. HDR histogram: the same idea, built out of floating-point

Gil Tene's HdrHistogram predates DDSketch by years and reaches a similar place
from a different direction: it stores values the way an IEEE-754 float does —
an exponent picking an octave, and a linear mantissa inside it.

```
   VALUE  →  ┌──────────────┬────────────────────────┐
             │  exponent    │   sub-bucket (linear)  │
             │  (octave)    │   S slots per octave   │
             └──────────────┴────────────────────────┘

   octave [2^e, 2^(e+1))  is cut into S/2 equal slots
   of width 2^(e+1)/S

   relative resolution at bottom of octave : 2/S
   relative resolution at top of octave    : 1/S
```

Configuration is two knobs: `highestTrackableValue` (dynamic range) and
`numberOfSignificantValueDigits` `d ∈ [1,5]` (precision). The sub-bucket count
is `S = nextPowerOf2(2 × 10^d)`.

| `d` | `S` | worst relative error | "significant digits" |
|---|---|---|---|
| 1 | 32 | 3.1% | 1 |
| 2 | 256 | 0.39% | 2 |
| 3 | 2048 | 0.049% | 3 |
| 4 | 32768 | 0.0031% | 4 |

### Memory, and why it is bigger than DDSketch

The documented conservative footprint:

```
   bytes ≈ 512 + (T/2) · S · ( log2⌈ highest / S ⌉ + 2 )
```

**Read it as:** a fixed header plus a preallocated counts array covering every
octave from 1 up to the highest trackable value, whether or not you ever record
into them.

- `T` — the counter primitive size in bytes (8 for `long`)
- `S` — sub-buckets per octave
- `highest` — `highestTrackableValue`

For `d = 3` over 1 ns → 1 hour (`3.6e12` ns):

```
   log2(3.6e12 / 2048) = 30.7 → 31 ,  +2 = 33
   512 + (8/2) × 2048 × 33  =  512 + 270,336  ≈  265 KB
```

At `d = 2` (`S = 256`) the same range is about **36.5 KB**. Compare a DDSketch
at `α = 0.39%` (matching `d=2` precision) over the same 12.6 decades:
`12.6 × 1.151/0.0039 ≈ 3,720` buckets ≈ 30 KB dense, and a few kilobytes sparse
on real traffic. This is the paper's finding that "HDR Histogram is
significantly larger", quantified.

**The structural reason** is worth a line, because it is a pretty result. Match
worst-case relative error `α = 1/S`. Then:

```
   HDR slots per octave       =  S / 2        =  0.500 · S
   DDSketch buckets/octave    =  ln2 / ln γ   ≈  0.347 · S

   ratio  =  0.500 / 0.347  =  1 / ln 2  ≈  1.443
```

**Read it as:** linear-inside-the-octave spacing over-resolves the top of each
octave by up to 2×, costing exactly a factor `1/ln 2 ≈ 1.44` in slots versus
pure geometric spacing. The rest of the gap is HDR's dense preallocation of
octaves you never use.

### What HDR buys for that memory

- **Insert with zero transcendental math**: `Long.numberOfLeadingZeros` for the
  octave, a shift and mask for the sub-bucket. Two or three instructions.
- **Fully mergeable** — `add()` on aligned histograms is array addition, though
  the paper measures those merges as slow, the arrays being large and dense.
- **No allocation on the recording path**, the counts array being preallocated
  — which is why it is the default in latency benchmarking harnesses.
- **Bounded range**: you must declare `highestTrackableValue` up front, and
  values above it are clipped or throw. DDSketch has no such limit.

> **Java dev note.** HdrHistogram is a JVM-native library and it is *inside*
> your Spring Boot app already. Micrometer's client-side percentiles
> (`management.metrics.distribution.percentiles`) are implemented by
> `TimeWindowPercentileHistogram`, which extends
> `AbstractTimeWindowHistogram<DoubleRecorder, DoubleHistogram>` — those two
> types are HdrHistogram's. If you set `percentiles` without HdrHistogram on
> the classpath you get a `NoClassDefFoundError` at runtime, which is the usual
> way people discover this. Defaults as of Micrometer in Spring Boot 3.x:
> timers clamp to `minimumExpectedValue = 1 ms`,
> `maximumExpectedValue = 30 s`, yielding **66 buckets** when
> `percentiles-histogram=true`.
>
> The other HdrHistogram idea worth stealing is **coordinated omission**. If
> your load generator waits for a response before sending the next request,
> a 10-second stall produces *one* 10-second sample instead of the thousand
> requests that should have been issued during it — the tail vanishes. HDR's
> `recordValueWithExpectedInterval(value, expectedInterval)` back-fills the
> synthetic samples. Every latency number produced by a closed-loop harness
> without this correction is optimistic, often by an order of magnitude at
> p99.9.

---

## 10. The comparison table you came for

**Error and merge behaviour:**

| Sketch | Error type | Range | Mergeable |
|---|---|---|---|
| Reservoir (k items) | rank, probabilistic | unbounded | full (weighted) |
| GK | rank, deterministic | unbounded | one-way |
| KLL | rank, probabilistic | unbounded | full |
| t-digest | rank, no worst case | unbounded | in practice |
| ReqSketch (REQ) | relative rank | unbounded | full |
| HDR histogram | relative value | **bounded** | full |
| DDSketch | relative value | unbounded | full |

**Size and cost, at the parameters people actually ship:**

| Sketch | Typical config | Size | Insert cost |
|---|---|---|---|
| Reservoir | k = 1028 | 8 KB | RNG + store |
| GK | ε = 0.01 | ~37 KB @ 10^9 | list ops |
| KLL | k = 200 | ~5 KB | compactor |
| t-digest | δ = 100 | 1–4 KB | buffer + sort |
| HDR | d = 2, 1 h | 36 KB | 2–3 instrs |
| DDSketch | α = 1%, m = 2048 | 3–11 KB | log + incr |

**When to reach for which:**

| Use case | Pick | Why |
|---|---|---|
| Latency p99/p99.9, distributed | DDSketch | relative error, full merge |
| Latency inside one JVM, benchmarks | HDR | no allocation, no log |
| Prometheus/OTel pipeline | native/exp hist | DDSketch shape, standardised |
| Warehouse `approx_percentile` | t-digest / KLL | already in the engine |
| SLO "fraction under 400 ms" | fixed buckets | rank error is the right axis |
| You need the raw items | reservoir | sketches discard items |

---

## 11. In the real world

### 11.1 Prometheus native histograms

The headline change of the Prometheus 3.x line. **Stable since v3.8.0**;
v3.13.0 is the LTS (1 July 2026) and **v3.14.0 shipped 17 August 2026** — as of
September 2026 that is the current release.

A native histogram is a DDSketch, with one deliberate restriction:

```
   bucket upper bound  =  ( 2 ^ (2 ^ −schema) ) ^ i
   bucket lower bound  =  ( 2 ^ (2 ^ −schema) ) ^ (i−1)
```

**Read it as:** the growth ratio is not a free parameter `γ`; it is forced to be
`2` raised to a negative power of two, indexed by an integer `schema`.

- `schema` — an integer in `[−4, 8]`; schema `n+1` has twice the resolution
- `i` — the bucket index, any integer

> **Key idea.** Why constrain `γ` to `2^(2^−n)`? Because then **schema `n` → `n−1`
> is exactly "merge adjacent bucket pairs"**. Resolution reduction is lossless
> in structure and free in computation, so a server ingesting histograms at
> mixed resolutions can always downsample to the coarsest one and merge. A
> DDSketch with an arbitrary `γ` cannot do this — two sketches with different
> `γ` are simply incompatible.

| Schema | Growth factor | Buckets/octave | Worst α (midpoint) |
|---|---|---|---|
| 0 | 2.0 | 1 | 33% |
| 3 | 1.0905 | 8 | 4.33% |
| 5 | 1.0219 | 32 | 1.08% |
| 8 | 1.0027 | 256 | 0.135% |

Practical settings as of September 2026:

- `NativeHistogramBucketFactor`, **default 1.1**, resolves to **schema 3**
  (8 buckets per doubling, ~9% bucket width).
- `NativeHistogramMaxBucketNumber` caps buckets, typically **160**; on
  overflow the library halves the schema, or resets after
  `NativeHistogramMinResetDuration` (recommended 1 hour).
- A **zero bucket** with a configurable threshold absorbs near-zero
  observations, so sub-microsecond values do not spray buckets to `2^−1074`.
- **Schema −53** means *custom bucket boundaries* (NHCB): classic explicit
  buckets carried in the native wire format, and **not** generally mergeable
  across differing boundary sets — the price of the flexibility.
- Scraping still requires `scrape_native_histograms: true`; from v3.9 the old
  feature flag is a no-op, and v4 flips the default on.

The cost model changes shape completely, and this is the actual reason to
migrate:

```
   CLASSIC        one series PER BUCKET, per label set
                  10 buckets × 5,000 endpoints × 3 codes
                    = 150,000 series, scraped, indexed
                      and billed forever
                  p99 above the top bucket = flat line,
                    unfixable retroactively

   NATIVE         ONE series per label set, sparse bucket
                  list carried in the sample
                    = 15,000 series (10× fewer)
                  resolution chosen at runtime; no bucket
                    design meeting; tail always covered
```

### 11.2 OpenTelemetry exponential histograms

The same structure, standardised in OTLP as
`ExponentialHistogramDataPoint`. Base is `2^(2^−scale)`; the SDK starts at
`maxScale` (**default 20**, i.e. `γ ≈ 1.00000066`) and **halves the scale,
merging adjacent bucket pairs, whenever the observed range would exceed
`maxSize` (default 160 buckets)**. Zero configuration, and it converges on the
right resolution for whatever the instrument actually sees.

The design note behind those defaults is worth quoting because it is the same
arithmetic as §8.3: *160 buckets covers 1 ms to 100 s with under 5% relative
error.* Check it — 5 decades is 16.6 octaves, at schema 3 that is
`16.6 × 8 = 133` buckets, and schema 3's midpoint error is 4.33%. The default
was derived, not guessed.

### 11.3 Datadog

Distribution metrics are DDSketch end to end. The Agent builds a sketch per
metric per interval; the backend merges sketches server-side, so p50/p75/p90/
p95/p99 (and any percentile to two decimal places) are computed over the
**global** merged distribution rather than averaged per host. The scale claim
from the paper: customer endpoints handling **over 10M points per second**.

The billing wrinkle is worth knowing before you turn it on: each percentile
aggregation on a distribution counts as its own custom metric, so enabling
p50/p90/p95/p99 on a high-cardinality distribution multiplies your custom
metric count by four.

### 11.4 Redis

Redis 8 (GA May 2025) folded the former RedisBloom probabilistic types into the
core binary, so `TDIGEST.*` ships in every Redis 8 install with no module.

```
   redis> TDIGEST.CREATE lat COMPRESSION 100
   redis> TDIGEST.ADD lat 12.4 19.1 8.7 240.0
   redis> TDIGEST.QUANTILE lat 0.99
   1) "240"
   redis> TDIGEST.MERGE all 2 lat-eu lat-us
   redis> TDIGEST.INFO lat
    1) "Compression"  2) (integer) 100
    3) "Capacity"     4) (integer) 610
```

Default compression **100** allocates capacity for **610 centroids**. Redis's
own guidance: 200–500 for tail-percentile SLA tracking, 50–100 when memory is
tight and you mostly want the median.

### 11.5 Elasticsearch and OpenSearch

The `percentiles` aggregation offers both engines. **TDigest** is the default
with `compression` **100** — roughly 32 bytes per node, about **64 KB** for a
worst-case in-order stream, ~1% relative error; the
`execution_hint: high_accuracy` mode reaches ~0.01% at 2–10× the query cost
but is slower. **HDR histogram** is
selectable, faster for latency and larger in memory — the same trade as §9.

### 11.6 The Java/Spring path, end to end

This is the configuration that is correct, and it is three lines:

```yaml
management:
  metrics:
    distribution:
      # publish BUCKETS (mergeable), not percentiles
      percentiles-histogram:
        http.server.requests: true
      # put the SLO threshold on an exact boundary
      slo:
        http.server.requests: 100ms,200ms,400ms,1s,2s
      minimum-expected-value:
        http.server.requests: 1ms
      maximum-expected-value:
        http.server.requests: 10s
```

`percentiles-histogram` emits `*_bucket{le=...}` counters, and counters merge.
`slo` inserts explicit boundaries: an SLI of "fraction under 400 ms" needs
`le="0.4"` to *exist*, and if it does not the query silently returns empty.
The min/max clamp controls how many buckets Micrometer's HdrHistogram emits —
leave it wide and you ship dozens of useless buckets per series.

Then the query rule, which is the whole document in one line:

```promql
# WRONG — averages percentiles. §2 applies.
avg by (service) (
  histogram_quantile(0.99,
    rate(http_server_requests_seconds_bucket[5m]))
)

# RIGHT — merge the distributions first, then read p99 off.
histogram_quantile(0.99,
  sum by (service, le) (
    rate(http_server_requests_seconds_bucket[5m])
  )
)
```

> **Java dev note.** The ordering rule generalises: **`sum by (le)` always goes
> inside `histogram_quantile`, never outside.** If you ever see an aggregation
> function wrapped *around* `histogram_quantile`, `quantile_over_time`, or a
> `quantile="0.99"` series, it is the §2 bug. Grep your dashboards for
> `avg(histogram_quantile`, `max(histogram_quantile` and
> `quantile="0.9` — that grep has found a real bug in every organisation I
> have run it in.

---

## 12. Why not the alternatives

| Alternative | Why not |
|---|---|
| Sort everything | `Ω(n)` space (Munro–Paterson); 461 MB per 5-min window |
| Ship mean + stddev | quantiles are not determined by moments (§2.2) |
| Reservoir sample | 6× the memory of GK for the same rank error; blind past p99 |
| GK summary | optimal rank error, but rank is the wrong axis for latency; one-way merge only |
| Moments sketch | tiny and fully mergeable, but guarantees *average* rank error, and moments overflow on wide ranges |
| Fixed linear buckets | either miss the tail or waste 10,000 buckets; boundaries chosen a year ago by someone who left |
| Equi-depth histogram | boundaries derived from data → not mergeable at all |
| t-digest | superb in practice, but no worst-case bound; documented 30% rank error on wide-range i.i.d. input |
| KLL sketch | full merge, provable rank error, `k=200` gives ~1.65% two-sided — but uniform error, so the tail is as coarse as the median |
| ReqSketch (REQ) | relative *rank* error with real guarantees, and beats t-digest on hard inputs; size grows with `log N`, and it is not in most engines |

The short version: **KLL if you want a provable rank guarantee, DDSketch if you
want a provable value guarantee, t-digest if your engine already has it and
your data is well behaved, HDR if you are inside one JVM and cannot allocate.**

---

## 13. Failure modes, and how to debug each one

### 13.1 The p99 that is a flat line at exactly your top bucket

**Symptom.** `histogram_quantile(0.99, ...)` returns precisely `10` for days.

**Cause.** More than 1% of requests are in the `+Inf` bucket. Prometheus cannot
interpolate inside `+Inf`, so it returns the largest *finite* boundary. Your
p99 is "at least 10 s" and unknowable.

**Detect it:**

```promql
# Fraction of traffic that landed above the top finite bucket.
(
  sum(rate(http_server_requests_seconds_count[5m]))
  -
  sum(rate(http_server_requests_seconds_bucket{le="10.0"}[5m]))
)
/ sum(rate(http_server_requests_seconds_count[5m]))
```

If that is above `0.01`, every p99 on your dashboard is a floor, not a value.
**Fix:** add buckets, or move to native histograms, which have no top bucket.

### 13.2 p99 lower than p95 after a merge

**Symptom.** Non-monotonic percentiles in a rollup panel.

**Cause.** Almost always `avg()` over per-pod percentiles with different pod
populations in the two queries, or a `quantile_over_time` applied to a series
that is itself a percentile. Occasionally it is a genuine sketch bug in a
hand-rolled merge that failed to keep bucket indices aligned.

**Detect it:** `histogram_quantile(0.95, X) > histogram_quantile(0.99, X)`
should be empty for all `X`. Make that a unit test on your dashboard queries.

### 13.3 "Our p99 improved when we added capacity"

**Symptom.** Scale out from 20 to 40 pods; the p99 panel drops 40%. Nobody
touched the code.

**Cause.** The panel averages per-pod p99s. Adding pods dilutes the slow ones
into a larger average. Nothing improved. This one is insidious because it
*rewards* the wrong action and shows up in a capacity review as evidence.

**Detect it:** compute the fleet p99 correctly for one hour and compare. If the
two curves move differently as pod count changes, you have found it.

### 13.4 Quantile of quantiles over time

**Symptom.** A "p99 of daily p99s" panel, or `max_over_time` on a p99 series
described as "the worst p99 today".

**Cause.** Same theorem, time axis instead of shard axis. A per-minute p99
series is 1,440 numbers whose distribution has no defined relationship to the
day's p99.

**Fix:** merge the *sketches* across the time range, then take the quantile —
which is what `histogram_quantile(0.99, sum(rate(...[1d])))` does, and what
`quantile_over_time(0.99, p99_series[1d])` emphatically does not.

### 13.5 DDSketch silently degraded by bucket collapse

**Symptom.** Low quantiles drift; p50 is off by more than `α`.

**Cause.** The bucket cap `m` was hit and the lowest buckets were folded. This
is by design (§8.4) and only affects quantiles below the collapsed region — but
if your stream has a genuine 18-decade spread it will bite.

**Detect it:** most implementations expose the occupied bucket count. Alert on
`occupied_buckets / m > 0.9`. In Redis, `TDIGEST.INFO` reports
`Merged nodes` / `Unmerged nodes` for the analogous t-digest question.

### 13.6 Coordinated omission

**Symptom.** Load test says p99.9 = 40 ms; production says 4 s at the same rps.

**Cause.** Closed-loop harness. See the Java dev note in §9. Also applies to any
in-process timer that only records completed operations: the requests that
never got scheduled are exactly the ones in the tail.

**Fix:** `recordValueWithExpectedInterval`, or an open-loop generator (`wrk2`,
Gatling's constant-rate injectors, k6's `constant-arrival-rate`).

### 13.7 The verification recipe you can actually run

Whatever sketch you ship, hold it to this test. It takes a minute to write and
it has caught real regressions.

```java
@Test
void sketchIsWithinItsAdvertisedRelativeError() {
    double alpha = 0.01;
    DDSketch sketch = DDSketches.unboundedDense(alpha);
    double[] exact = new double[2_000_000];

    // log-normal is the honest model for service latency
    SplittableRandom rnd = new SplittableRandom(42);
    for (int i = 0; i < exact.length; i++) {
        double ms = Math.exp(3.0 + 1.4 * gaussian(rnd));
        exact[i] = ms;
        sketch.accept(ms);
    }
    Arrays.sort(exact);

    for (double q : new double[]{0.5, 0.9, 0.99, 0.999}) {
        double truth = exact[(int) Math.ceil(q * exact.length) - 1];
        double got   = sketch.getValueAtQuantile(q);
        assertThat(Math.abs(got - truth) / truth)
            .as("q=%s truth=%.3f got=%.3f", q, truth, got)
            .isLessThanOrEqualTo(alpha);
    }
}

@Test
void mergingShardsEqualsSketchingTheUnion() {
    // Feed the same stream into `whole`, and round-robin
    // into eight per-shard sketches, then merge those.
    DDSketch merged = shards[0];
    for (int i = 1; i < shards.length; i++)
        merged.mergeWith(shards[i]);

    for (double q : new double[]{0.5, 0.99, 0.999}) {
        // EXACTLY equal — the merge is lossless.
        assertThat(merged.getValueAtQuantile(q))
            .isEqualTo(whole.getValueAtQuantile(q));
    }
}
```

The second test is the one that matters, and note the assertion: **exactly**
equal, not "within tolerance". DDSketch's merge is lossless. If you swap in
t-digest, that assertion has to be relaxed to a tolerance — which tells you
everything about the difference between "mergeable" and "mergeable in
practice".

---

## 14. Summary: what you should now be able to explain

- [ ] Why exact streaming quantiles are impossible, not merely expensive —
      **Munro–Paterson, `Ω(n^(1/p))` in `p` passes**.
- [ ] The counterexample: two shards with an **identical**
      `(count, mean, max, p99)` summary whose true global p99s differ by
      **500×**. Therefore no function of per-shard percentiles can be
      correct, and `avg`, count-weighted `avg` and `max` are each wrong in a
      *different direction* on the same data. The only true statement is
      `min_i q_i ≤ Q ≤ max_i q_i` — tight, and useless.
- [ ] The difference between **rank error `ε`** ("I might give you p98.5") and
      **relative error `α`** ("I will give you p99 to ±1% of its value"), and
      why latency wants the second: 0.5% rank error at p99 on real Datadog
      data spans **2 s to 20 s**.
- [ ] Why reservoir sampling needs **~26,500 samples** for `ε = 0.01` (DKW)
      while GK needs ~2,300 tuples, and why a `k`-item reservoir is blind past
      `q ≈ 1 − 10/k`.
- [ ] GK's tuple `(v, g, Δ)`, the invariant `g + Δ ≤ ⌊2εN⌋`, the optimal space
      `Θ((1/ε)·log(εN))`, and why **one-way mergeability** disqualifies it from
      a 19-level metrics merge tree.
- [ ] t-digest's scale function `k1(q) = (δ/2π)·arcsin(2q−1)`, the `k`-size
      bound `≤ 1`, and the derivation that cluster width in quantile space is
      `≈ (2π/δ)·√(q(1−q))` — *why* tail accuracy is 15× better than median
      accuracy at `δ = 100` — alongside the fact that it has **no worst-case
      guarantee** (error → 1.0 for `k3`, 0.5 for `k2`, −30% measured at
      `q = 0.8` on wide-range i.i.d. input).
- [ ] The DDSketch derivation: relative error **forces** `a_i/a_{i−1} ≤ γ` with
      `γ = (1+α)/(1−α)`, so geometric buckets are the unique answer;
      `i = ⌈log_γ x⌉`; `x̃ = γ^i(1−α)`, tight at both ends; buckets per decade
      `≈ 1.151/α`, so **1% accuracy costs 115 buckets per decade and 1,336
      buckets to cover 80 µs → 1 year**; and the merge is **lossless** integer
      addition.
- [ ] HDR's exponent + linear-mantissa layout, the footprint formula, and the
      clean result that linear-in-octave costs exactly `1/ln 2 ≈ 1.44×` more
      slots than geometric.
- [ ] Why Prometheus fixes `γ = 2^(2^−schema)`: **schema reduction becomes
      adjacent-bucket-pair merging**, so mixed-resolution ingestion is free.
- [ ] The Micrometer distinction — `percentiles` (client-side, unmergeable,
      wrong) versus `percentiles-histogram` (buckets, mergeable, right).

### The one-paragraph version, for a design doc

> Service latency will be recorded as a DDSketch-shaped histogram with 1%
> relative accuracy: Prometheus native histograms at schema 5 (bucket ratio
> 1.0219, worst-case ±1.08%) for exploratory percentiles, with a classic
> histogram carrying explicit boundaries at the SLO thresholds for the SLI of
> record. Sketches are merged, never averaged: every dashboard query places
> `sum by (le)` *inside* `histogram_quantile`, and `avg()` around a percentile
> is a review-blocking defect. Relative-error bucketing is chosen over
> rank-error sketches because a 0.5% rank guarantee at p99 admits answers
> spanning an order of magnitude on heavy-tailed latency, and over t-digest
> because DDSketch's merge is exactly lossless across our 240-pod, 19-level
> merge tree while t-digest's has no worst-case bound. Expected cost: about 3
> KB per active series in sketch state, 15,000 series instead of 150,000, and
> one bucket-design meeting we never have to hold.

---

**Next:**
[06 — The Streaming Model and Sublinear Algorithms](06-Streaming-Algorithms.md)
— you have now met four sketches that each solve one question in bounded
memory. The next doc steps back and asks what the *model* permits: which
questions are answerable in sublinear space at all, where the impossibility
proofs come from (communication complexity), and why linear sketches are the
ones that compose.

**Back:** [Advanced-Algorithms learning path](../00-README-and-Learning-Path.md)
· [04 — Count-Min Sketch](04-Count-Min-Sketch.md)
· [03 — HyperLogLog](03-HyperLogLog.md)

**Sideways:**
[SRE 18 — SLIs, SLOs and Error Budgets](../../Platform-Engineering-and-SRE/Part-4-SRE-Practice/18-SLIs-SLOs-and-Error-Budgets.md)
for what to do with a correctly-merged percentile once you have one, and
[SRE 14 — Metrics, Prometheus and PromQL](../../Platform-Engineering-and-SRE/Part-3-Observability/14-Metrics-Prometheus-and-PromQL.md)
for the query semantics.

### Sources for the numbers in this document

- Munro & Paterson, *Selection and Sorting with Limited Storage*, TCS 1980 —
  the `Ω(n^(1/p))` lower bound.
- Greenwald & Khanna, SIGMOD 2001; optimality of `Θ(ε⁻¹ log(εN))` established
  2020 (Cormode & Veselý); *Simple & Optimal Quantile Sketch* (2024).
- Agarwal, Cormode, Huang, Phillips, Wei, Yi, *Mergeable Summaries*, PODS 2012
  — the definition of full mergeability used in §3.
- Vitter, *Random Sampling with a Reservoir*, ACM TOMS 1985 — Algorithm R.
  DKW bound: Dvoretzky–Kiefer–Wolfowitz (1956), constant by Massart (1990).
- Dunning & Ertl, *Computing Extremely Accurate Quantiles Using t-Digests*,
  arXiv 1902.04023; Dunning, Software Impacts 7 (2021); *Asymmetric scale
  functions for t-digests*, arXiv 2005.09599.
- Cormode, Mishra, Ross, Veselý, *Theory meets Practice at the Median*, KDD
  2021, arXiv 2102.09299 — the t-digest attack, the `k2`/`k3` error limits,
  and the −30% measurement at `q = 0.8`.
- Masson, Rim, Lee, *DDSketch*, PVLDB 12(12):2195–2205, 2019 (arXiv
  1908.10693) — Definition 1, Lemma 2, Algorithms 1–4, Proposition 4,
  Table 1, the 80 µs–1 year / m = 2048 sizing, the 900-bin measurement at
  `n = 10^10`, the 3,380-bucket Pareto bound, and the "2 s or 20 s" example.
- Karnin, Lang, Liberty, FOCS 2016 — KLL. Apache DataSketches documents
  `k = 200` → ~1.33% one-sided / ~1.65% two-sided rank error, plus ReqSketch.
- Tene, HdrHistogram — bucket/sub-bucket layout,
  `numberOfSignificantValueDigits ∈ [1,5]`, the footprint formula, and
  `recordValueWithExpectedInterval` for coordinated omission.
- Prometheus, *Native Histograms* specification, at
  `prometheus.io/docs/specs/native_histograms/` — schema range `[−4, 8]`,
  boundary formula, schema −53 for custom buckets, the zero bucket,
  `NativeHistogramBucketFactor` default 1.1, `NativeHistogramMaxBucketNumber`
  ≈ 160, stability from v3.8.0, `scrape_native_histograms`. Release v3.14.0
  dated 17 August 2026; v3.13.0 is the LTS from 1 July 2026.
- OpenTelemetry metrics SDK specification, `ExponentialHistogram` — base
  `2^(2^−scale)`, default `maxSize = 160`, default `maxScale = 20`, and the
  "1 ms to 100 s under 5% error" design note.
- Datadog, *Distributions* and *Computing accurate percentiles with DDSketch*
  — Agent-side sketching, server-side merge, per-percentile custom-metric
  billing, 10M points per second.
- Redis 8 t-digest docs (`COMPRESSION 100`, capacity 610 centroids);
  Elasticsearch `percentiles` reference (TDigest `compression` 100, ~32 bytes
  per node, ~64 KB worst case, `execution_hint: high_accuracy`, HDR mode).
- Micrometer reference, *Histograms and Percentiles* — client-side percentiles
  versus percentile histograms, `TimeWindowPercentileHistogram` over
  HdrHistogram's `DoubleRecorder` / `DoubleHistogram`, and the 1 ms–30 s
  default clamp yielding 66 buckets. Dropwizard Metrics
  `ExponentiallyDecayingReservoir` — 1028 samples, `α = 0.015`.
- All worked examples in §2, §6, §7 and §8 were computed for this document
  from the stated inputs; §8.6 uses `γ = 1.10526`, `ln γ = 0.10009`.
