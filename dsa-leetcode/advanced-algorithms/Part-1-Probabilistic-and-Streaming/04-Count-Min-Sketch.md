# Count-Min Sketch and Frequency Estimation

> **Where this sits.** Fourth document in **Advanced-Algorithms**, Part 1
> (Probabilistic and Streaming). Doc 01 built the hashing toolkit, doc 02
> answered *"have I seen this key?"* in bits instead of bytes, doc 03
> answered *"how many distinct keys?"* in a fixed 12 KB. This one answers
> the third question in the family, and the one that actually shows up in
> incident reviews: **"how many times did I see this key, and which keys
> are the loud ones?"**
>
> You will derive the error bound rather than quote it, size a sketch
> with arithmetic you can redo on a whiteboard, watch it lie in a
> hand-traced 3×3 example, and see measurements of how far the textbook
> bound sits from real error on skewed traffic. Then heavy hitters proper
> — Misra-Gries, Space-Saving, HeavyKeeper — and the sliding-window
> machinery that makes any of it usable on a dashboard.
>
> **Punchline:** an exact counter per key costs ~140 bytes of JVM heap
> and grows forever. A Count-Min sketch costs **a fixed number of
> counters chosen from your error budget, not from your key count** — and
> every answer is an over-estimate by at most `ε·N`, never an
> under-estimate. That asymmetry is the whole design, and also the trap:
> `ε·N` grows all day even when your traffic does not.

---

## 1. The felt problem: a counter per key does not fit

You run an API gateway. Product wants per-client request counts for a
10,000-per-hour quota, the top 100 URL paths for the dashboard, and an
alert when any client IP exceeds 2% of traffic. All three are the same
question — *multiplicity* — and the obvious answer is a map:

```java
ConcurrentHashMap<String, LongAdder> counts =
        new ConcurrentHashMap<>();

void record(String key) {
    counts.computeIfAbsent(key, k -> new LongAdder()).increment();
}
```

Correct, `O(1)` amortised, and it dies the moment the key space is
attacker-controlled — client IDs, IPs, URL paths with query strings, JA4
fingerprints. The JVM arithmetic, compressed oops, 32-char key:

```
One entry in ConcurrentHashMap<String, LongAdder>
──────────────────────────────────────────────────────────
  String object (hdr 12 + ref 4 + hash 4
                 + coder 1 + flag 1 + pad)      24 bytes
  byte[] header 16  +  32 chars LATIN1          48 bytes
  CHM.Node (hdr 12 + hash 4 + 3 refs 12)        32 bytes
  LongAdder base object (uncontended)           32 bytes
  table slot, amortised at 0.75 load factor      5 bytes
  TOTAL per distinct key                      ~141 bytes
```

**Read it as:** each *distinct* key you have ever seen costs roughly 141
bytes of live heap and four separate objects the collector must trace on
every marking cycle.

- `compressed oops` — JVM encoding of references in 4 bytes, the default
  below a 32 GB heap; `LongAdder` is 32 bytes only while uncontended,
  since each contended `Cell` is `@Contended`-padded to a full line

At 50 million distinct keys per hour, which a mid-size gateway reaches
before lunch:

```
  memory      50e6 × 141 B          ≈  7.05 GB live
  objects     50e6 × 4              ≈  200 M live objects
  GC          every G1 mark cycle traces all 200 M of them
  Redis alt.  50e6 HINCRBY fields   ≈  3–5 GB + one RTT per event
```

And you did not want that data. You wanted three numbers. The 49.9
million keys seen once or twice contribute nothing to any of them — and
that is where the 7 GB went.

### 1.1 The three stream models, because they change the answer

| Model | Updates allowed | Consequence |
|---|---|---|
| Cash register | `a_i += c`, `c > 0` | the easy case |
| Turnstile | `a_i += c`, `c` any sign | min stops bounding |
| Strict turnstile | any sign, `a_i ≥ 0` always | min works, weaker |
| Sliding window | last `W` items/seconds | counts must decay |

- `a` — the frequency vector; `a_i` is the true count of item `i`
- `c` — the weight of one update (usually 1, sometimes bytes or cents)

> **Key idea.** Count-Min is a *cash-register* structure. Every guarantee
> in section 5 assumes counts only increase. The most common production
> bug with sketches is feeding a turnstile stream — session closes,
> cancellations, Kafka retractions, CDC deletes — to a cash-register
> structure and being surprised when the estimate drops below the truth.

### 1.2 What we are allowed to give up

Exact-ish answers for the loud keys, *any* bounded answer for the quiet
ones, a memory ceiling fixed in advance. Worth four orders of magnitude:

```
  SPACE for frequency estimation, 50e6 distinct keys/hour
  ────────────────────────────────────────────────────────
  ConcurrentHashMap<String,LongAdder>  7.05 GB  ████████
  Redis hash, one field per key        ~4 GB    ████▌
  Caffeine 4-bit sketch, 1e6 entries   4 MB     ▏
  Space-Saving, 100k counters          ~2 MB    ▏
  Count-Min, ε=1e-4  δ=1e-5            1.24 MB  ▏
```

The bottom three rows come from the error budget, not from the 50
million: double the traffic and they do not move.

---

## 2. The idea in one picture

```
                    key = "GET /v2/orders"
                             │
              ┌──────────────┼──────────────┬───────────────┐
              ▼              ▼              ▼               ▼
           h_0(k)=3       h_1(k)=6       h_2(k)=1        h_3(k)=5
              │              │              │               │
   col:   0 1 2 3 4 5 6 7
        ┌────────────────────┐
  row 0 │ 4 0 9 █ 2 7 1 0 │  █ = +1 here
  row 1 │ 0 3 5 8 0 2 █ 4 │
  row 2 │ 2 █ 0 1 6 3 0 9 │
  row 3 │ 7 1 0 4 2 █ 8 0 │
        └────────────────────┘
             d = 4 rows, w = 8 columns, one counter each

  UPDATE(k, c):  for each row r:  C[r][h_r(k)] += c
  QUERY(k):      return min over rows r of C[r][h_r(k)]
```

**Read it as:** the sketch is `d` independent hash tables of `w` counters
with no keys, no chaining and no collision resolution — collisions happen
and are paid for in accuracy.

- `d` — rows, one independent hash each ("depth"); `w` — columns per row
  ("width"); `C[r][j]` — counter at row `r`, column `j`

Two properties follow before any mathematics. **Every cell is an
over-estimate**, holding `a_k` plus whatever else hashed there; and **the
min is the tightest of `d` valid upper bounds**, so it is still an upper
bound — the structure can never under-report.

> **Java dev note.** It is a `HashMap<K,Long>` that threw away the keys
> and kept the buckets, then made peace with collisions instead of
> chaining them. Doc 01 spent a section on how `HashMap` resolves
> collisions with treeified bins; a sketch resolves them by *not*
> resolving them, and runs `d` maps side by side so no key is unlucky in
> all of them at once.

---

## 3. Intuition before the algebra

### 3.1 One row is a lossy counter array

Take `d = 1`. You hash the key to one of `w` counters and increment. What
you read back is your count plus everybody else's in the same bucket:

```
    read(k)  =  a_k  +  Σ a_j   over all j ≠ k with h(j) = h(k)
                        └──────────── the noise ──────────────┘
```

If the hash spreads uniformly, each other key lands there with
probability `1/w`, so:

```
    E[noise]  =  (N − a_k) / w   ≤   N / w
```

**Read it as:** what you read is the truth plus the counts of the other
keys sharing your bucket, and on average that noise is total stream
volume divided by the number of columns.

- `N` — total stream volume, `N = Σ a_i`, also written `‖a‖₁`

That is the whole idea. `w = 20,000` on a stream of `N = 10^7` gives an
expected over-estimate of 500 — irrelevant when hunting keys near a
million, fatal for keys near a hundred.

### 3.2 Why more rows, why `min`, and not average or median

One row has an unlucky-collision tail: eventually some key shares a
bucket with the whale and reads a wildly inflated value. Independent rows
force that to happen `d` times over:

```
  noise per row, one key, Zipf(1.1), w = 2048, N ≈ 9.9e6
  ──────────────────────────────────────────────────────
  row 0 │ +4,102   ← collided with a mid-size key
  row 1 │   +873      row 2 │ +1,206
  row 3 │   +311   ← this row saw only tail keys
  min   │   +311   ← the estimate you report
```

The **min helps only when the rows disagree**. Measured in §9.4: on a
flat stream `min` over 4 rows improved the per-row noise from 4,883 to
4,380 (10%); on a Zipf(1.1) stream, from 4,836 to 1,033 (4.7×).

*Average* throws away the one thing you know for free — that every cell
is an upper bound. *Median* is the right reduction for a different
estimator, one with symmetric errors: that is Count-Sketch (§9). With
one-sided errors it is strictly worse than min, and it forfeits the
never-under-estimates property.

> **Java dev note.** The `d`-rows trick is `LongAdder`'s striping move:
> replicate a hot structure `d` ways. `LongAdder` replicates to reduce
> *contention* and sums the stripes; Count-Min replicates to reduce
> *collision noise* and takes the min. Same shape, opposite reduction,
> because contention is additive and noise is one-sided.

---

## 4. Mechanism: the code, the layout, the operations

### 4.1 The whole algorithm

```java
public final class CountMinSketch {
    private final int[] table;   // d rows × w cols, row-major
    private final int d, w, mask;
    private long total;          // N, needed to compute eps*N

    public CountMinSketch(int d, int wPow2) {
        this.d = d; this.w = wPow2; this.mask = wPow2 - 1;
        this.table = new int[d * wPow2];
    }

    /** Kirsch-Mitzenmacher: two hashes generate all d rows. */
    private int idx(int row, long h) {
        int h1 = (int) h, h2 = (int) (h >>> 32);
        return row * w + ((h1 + row * h2) & mask);
    }

    public void add(long hash, int count) {
        total += count;
        for (int r = 0; r < d; r++) table[idx(r, hash)] += count;
    }

    public long estimate(long hash) {
        long min = Long.MAX_VALUE;
        for (int r = 0; r < d; r++) {
            min = Math.min(min, table[idx(r, hash)] & 0xFFFFFFFFL);
        }
        return min;
    }

    /** Ignore any answer below this. */
    public long noiseFloor(double eps) { return (long)(eps * total); }
}
```

Three details most implementations get wrong. **`w` is a power of two
and the reduction is a mask** — an integer division on the hot path costs
more than the cache miss it guards. **Two hashes, not `d`**:
Kirsch-Mitzenmacher (ESA 2006) shows `g_r(x) = h1(x) + r·h2(x)` is
asymptotically as good as `d` independent functions here, the same result
doc 02 used for Bloom filters. **`noiseFloor` is part of the API** — a
sketch that does not expose `ε·N` invites callers to believe a returned
`7`; Redis' own docs say results below `error × total_count` "should be
ignored and often even approximated to zero" (September 2026).

### 4.2 What an update actually costs

One flat `int[]`, row-major: one allocation, one object for the GC, and
`d` **independent** random memory accesses per update. Measured here —
ARM Neoverse-N1 (Oracle Ampere A1, 4 vCPU), OpenJDK 21.0.12, 50M updates
over 20M distinct keys, single thread, September 2026:

| Configuration | Footprint | ns/update | updates/s |
|---|---|---|---|
| d=4, w=2^12 | 64 KiB | 6.93 | 144 M |
| d=4, w=2^16 | 1 MiB | 16.43 | 61 M |
| d=4, w=2^20 | 16 MiB | 34.86 | 29 M |
| d=8, w=2^20 | 32 MiB | 119.94 | 8.3 M |
| d=12, w=2^20 | 48 MiB | 184.75 | 5.4 M |

**Read it as:** depth is not free. `d=4` to `d=12` costs 5.3× throughput
while failure probability only improves from `e^-4` to `e^-12`. Most
production sketches sit at `d = 4…8` and buy confidence from a smaller
`ε` instead.

Blocking — all `d` counters for a key inside one 64-byte line, the
blocked-Bloom trick from doc 02 — at equal total footprint:

| Layout | 16 MiB, d=8 | 128 MiB, d=8 | 16 MiB, d=4 |
|---|---|---|---|
| Flat row-major | 79.6 ns | 153.3 ns | 35.3 ns |
| One 64 B block | 59.9 ns | 127.0 ns | 32.1 ns |
| Win | 25% | 17% | 9% |

**Read it as:** blocking removes `d−1` cache misses but buys 9–25%, not
4–8×, because an out-of-order core already overlaps independent misses.
The catch: two of the `d` counters can land in the same slot inside one
block, silently reducing effective depth — Caffeine avoids that by
splitting the line into four disjoint 16-byte segments (§12.1).

### 4.3 The operations beyond point queries

| Operation | How | Cost |
|---|---|---|
| Point query `a_i` | min over rows | `O(d)` |
| Merge two sketches | element-wise add | `O(d·w)` |
| Weighted update | `+= c` instead of `+= 1` | `O(d)` |
| Inner product `a·b` | min over rows of row dot | `O(d·w)` |
| Range `Σ a_i, i∈[l,r]` | `log U` dyadic sketches | `O(d·log U)` |

**Merge is what makes sketches distributed.** Every update is linear in
the counter array, so:

```
    sketch(A ⧺ B)  =  sketch(A)  +  sketch(B)     element-wise
```

**Read it as:** 500 pods can each keep a local sketch and a collector can
add the arrays to get exactly the sketch of all traffic — no
coordination, commutative and associative.

- `⧺` — stream concatenation; interleaving order does not matter

The requirement is identical `d`, `w` **and hash seeds**; Spark enforces
all three and throws otherwise (§13.6).

**Inner product** answers join-size estimation: `Σ_i a_i·b_i` is the size
of an equi-join on that column, estimated one-sidedly by the min over
rows of `Σ_j C_a[r][j]·C_b[r][j]` — how an optimiser guesses whether a
hash join will spill (§12.5). **Dyadic ranges** answer `Σ_{i=l}^{r} a_i`
from `log2(U)` sketches over a binary hierarchy of the key universe `U`,
since any range splits into at most `2·log2(U)` dyadic intervals — also
how quantiles fall out of a Count-Min sketch, the bridge to doc 05.

> **Java dev note.** Mergeability makes a sketch a monoid, which is what
> Spark's `treeAggregate`, Flink's `AggregateFunction` and any
> `Collector.combiner()` require. `df.stat().countMinSketch(col, eps,
> confidence, seed)` is exactly that: a per-partition sketch plus an
> associative merge. It is also why conservative update (§8) is a bigger
> deal than it looks — it breaks the monoid.

---

## 5. Formal treatment: deriving the bound

### 5.1 Setup

- `a ∈ ℝ^n` — true frequency vector, `a_i ≥ 0` in the cash-register model
- `N = ‖a‖₁ = Σ_i a_i`; `‖a‖₂ = √(Σ_i a_i²)`, needed in §9
- `ε` (epsilon) — error budget as a fraction of `N`
- `δ` (delta) — probability the budget is blown
- `h_r : [n] → [w]` — row `r`'s hash from a pairwise-independent
  (2-universal) family; rows drawn independently

### 5.2 Decompose one cell

```
   C[r][h_r(i)]  =  a_i  +  Σ_{k ≠ i} a_k · I[h_r(k) = h_r(i)]
                 =  a_i  +  X_{r,i}
```

**Read it as:** the cell holds the item's true count plus a noise term
summing the counts of every other item colliding with it in that row.

- `I[·]` — indicator, 1 when the condition holds
- `X_{r,i} ≥ 0` — the noise; its non-negativity *is* the one-sidedness

### 5.3 The expectation, which is all we need

Pairwise independence gives `P[h_r(k) = h_r(i)] = 1/w` for `k ≠ i`, and
linearity of expectation needs nothing more:

```
   E[X_{r,i}]  =  Σ_{k ≠ i} a_k · (1/w)  =  (N − a_i)/w  ≤  N/w
```

**Read it as:** the expected over-estimate in any single row is stream
volume spread evenly over the columns.

> **Key idea.** The derivation needs only **2-wise independence** and
> only the **first moment**. That is why a cheap hash suffices — the
> analysis never asks for concentration, so it never asks for a strong
> hash. Doc 01 §5.5 tabulated this: Count-Min needs 2-wise, linear
> probing needs 5-wise.

### 5.4 Markov turns the mean into a tail bound

Choose `w = ⌈e/ε⌉`, where `e = 2.71828…`:

```
   E[X_{r,i}]  ≤  N/w  =  ε·N/e

   P[ X_{r,i} ≥ ε·N ]  ≤  E[X_{r,i}] / (ε·N)  ≤  1/e  ≈  0.368
```

**Read it as:** Markov says a non-negative variable exceeds `t` with
probability at most its mean over `t`; the mean is `e` times below the
threshold, so any one row blows the budget at most 37% of the time.

Why Markov and not Chernoff: `X` sums indicators with wildly unequal
*weights*, and one whale of mass `N/2` makes it bimodal, so every
inequality assuming bounded increments degrades to nothing. Markov needs
only the mean — the weakest tool is the correct one here.

### 5.5 Independent rows turn 0.368 into δ

The estimate exceeds `a_i + ε·N` only if *every* row does, and rows use
independently drawn hashes:

```
   P[ â_i > a_i + ε·N ]  ≤  (1/e)^d  =  e^(−d)  =  δ
                                  ⇒  d = ⌈ ln(1/δ) ⌉
```

**Read it as:** each extra row multiplies failure probability by 0.368,
so you need `ln(1/δ)` rows. The theorem (Cormode and Muthukrishnan,
*J. Algorithms* 55(1), 2005):

```
   with w = ⌈e/ε⌉ and d = ⌈ln(1/δ)⌉, for every item i:

        a_i  ≤  â_i  ≤  a_i + ε·‖a‖₁      w.p. ≥ 1 − δ

   space = d · w counters      time = O(d) per update and query
```

**Read it as:** the answer is never too small, and is too large by more
than `ε` times total stream volume with probability at most `δ`.

- `â_i` — the sketch's estimate for item `i`

### 5.6 Sizing, with real numbers

| ε | δ | w = ⌈e/ε⌉ | d = ⌈ln 1/δ⌉ | 32-bit memory |
|---|---|---|---|---|
| 1e-2 | 1e-2 | 272 | 5 | 5.3 KiB |
| 1e-3 | 1e-3 | 2,719 | 7 | 74 KiB |
| 1e-4 | 1e-5 | 27,183 | 12 | 1.24 MiB |
| 1e-5 | 1e-6 | 271,829 | 14 | 14.5 MiB |
| 1e-6 | 1e-9 | 2,718,282 | 21 | 218 MiB |

Width is `1/ε`, expensive; depth is `log(1/δ)`, nearly free in space and
expensive in time (§4.2). Note what is *absent*: `n`. A sketch at
`ε = 1e-4` costs 1.24 MiB whether you feed it a thousand keys or a
hundred billion.

### 5.7 The recipe that actually gets used

```
  1. Estimate N over the sketch's lifetime (say, one hour)
  2. Pick T = smallest count you must tell apart from noise
  3. ε = T / (2·N)     ← factor 2 keeps noise ≤ half of T
  4. w = ceil(e / ε)
  5. δ = target_failures / Q, Q = keys you will query
     d = ceil(ln(1/δ))  ← union bound over queries
  6. Sanity-check d against the CPU budget in §4.2
```

**Read it as:** width comes from the resolution you need relative to
total volume; depth from how many questions you ask, not how many items
you insert.

Worked: an edge PoP sees `N = 1.8e9` requests/day and must catch any
client contributing `T = 180,000` (0.01%), so `ε = 5e-5` → `w = 54,366`.
Querying 20,000 client IDs per refresh with under one bad answer per
million refreshes gives `δ = 5e-11` → `d = 24` — absurd on the hot path.
Cap `d = 8`, accept `δ = 3.4e-4` per query, and note in the runbook that
a few dozen of those 20,000 dashboard rows per day are over-stated.
**Depth is a CPU decision, not a space decision.**

### 5.8 What the bound does not say

1. **Per-query, not simultaneous.** Query a million items and expect
   `δ·10^6` failures. Measured: Zipf(1.1), `d=4` (`δ = 1.83%`), 200,000
   keys — exactly **1 key** exceeded the bound, though the guarantee
   permitted 3,600.
2. **`ε·N` is absolute, not relative.** A key with true count 12 in a
   stream of `10^9` at `ε = 1e-4` is reported as "somewhere in
   `[12, 100,012]`". Sketches do not do tail keys. Ever.
3. **`N` grows.** The floor at 09:00 is not the floor at 17:00 (§13.2).
4. **Nothing about ranking.** Two keys differing by less than `ε·N` come
   back in either order; "top-10 by sketch" is a set claim.

### 5.9 The skew refinement

`ε·N` is worst-case over all frequency vectors, and the worst case is a
flat one. Cormode and Muthukrishnan's follow-up ("Summarizing and Mining
Skewed Data Streams", SDM 2005) redoes it for Zipfian data with skew `z`
(zeta — the power-law exponent, `a_i ∝ i^(−z)`):

```
   w  =  3 · ε^(−1/z)          instead of   w = e/ε
```

**Read it as:** on skewed data width scales as `ε^(-1/z)`, not `ε^(-1)`
— for `z = 1.1`, `ε = 1e-4`, about 15,000 columns instead of 27,183, and
the gap widens fast as skew rises. Real web traffic sits at
`z = 0.9–1.4`, network flows at `1.0–1.5`.

A sharper version replaces `‖a‖₁` with the **residual norm**
`‖a^res(k)‖₁`, the mass excluding the top `k` items: pull the heavy
hitters into exact counters (§13.3) and the bound tightens by exactly
that fraction.

---

## 6. A worked micro-example with honest numbers

Five keys, twenty updates, a deliberately cramped `d = 3`, `w = 3` — nine
counters. Small enough to check by hand, cramped enough to lie.

```
  STREAM (N = 20)            HASHES (column per row)
  ──────────────────         ─────────────────────────
  /login        9                        row0 row1 row2
  /api/orders   5            /login        0    1    2
  /health       3            /api/orders   1    2    0
  /img/logo     2            /health       2    0    1
  /robots       1            /img/logo     1    0    2
                             /robots       2    1    1
  COUNTERS      col0 col1 col2   row0 col1 = 5+2   =  7
          r0  │   9    7    4    row1 col1 = 9+1   = 10
          r1  │   5   10    5    every row sums to
          r2  │   5    4   11        N = 20 ← check it
```

| Key | cells read | min | true | error |
|---|---|---|---|---|
| /login | 9, 10, 11 | 9 | 9 | +0 |
| /api/orders | 7, 5, 5 | 5 | 5 | +0 |
| /health | 4, 5, 4 | 4 | 3 | **+1** |
| /img/logo | 7, 5, 11 | 5 | 2 | **+3** |
| /robots | 4, 10, 4 | 4 | 1 | **+3** |

Now the query nobody expects to matter — a key **never in the stream**.
`/admin` hashes to columns (0, 0, 0):

```
   estimate(/admin) = min(9, 5, 5) = 5      true = 0
```

**Read it as:** a sketch will report a count for a key it has never seen.
There is no "not present" answer, only "the smallest upper bound I can
construct". If you need presence, that is doc 02's job, and pairing a
Bloom filter with a Count-Min sketch to suppress phantom counts is a real
production pattern.

Four lessons. **Heavy hitters are exact** — `/login` and `/api/orders`
got true counts, their own mass dominating every cell they touch; that is
why sketches are a *heavy hitter* tool. **The tail is garbage** —
`/robots` (true 1) reads 4, a 300% relative error, still comfortably
inside the bound. **The bound is loose** — theory permitted
`e/3 × 20 = +18`, the worst observed was +3. **Errors are one-sided** —
every entry in the error column is `≥ 0`.

---

## 7. One-sided error, and what it licenses

### 7.1 The proof is one line

Every cell item `i` touches contains `a_i` plus non-negative counts, so
every cell is `≥ a_i`, so their minimum is:

```
   â_i  ≥  a_i        always, deterministically, no probability
```

**Read it as:** the never-under-estimates half is not probabilistic at
all — it survives adversarial hashes, bad luck and terrible skew. Only
the upper half involves `δ`.

### 7.2 What you may and may not build on it

| Use | Direction of the lie | Verdict |
|---|---|---|
| Rate limiter "over quota?" | over-blocks, never under | safe-ish |
| Abuse/DDoS "is this a whale?" | false alarm, never a miss | safe |
| Cache admission (TinyLFU) | may admit a cold key | harmless |
| Trending top-k candidates | superset of the truth | safe |
| Billing, quota ledgers, SLA | over-charges the customer | **no** |

> **Key idea.** One-sided error makes a sketch a **filter, not a
> ledger**. Use it to decide which keys deserve exact treatment, then
> count those exactly. Sketch to nominate, exact map to confirm — that is
> what every system in §12 actually does.

### 7.3 Deletions break the min

In a turnstile stream `cell = a_i + noise` still holds, but `noise` can
go negative: another key's deletion subtracts from your cell, the min
stops being an upper bound, and the guarantee collapses in both
directions.

So: cash register → Count-Min and its `min`; strict turnstile →
Count-Min with the median of the `d` cells; general turnstile →
Count-Sketch. The strict-turnstile middle ground (deletions allowed, true counts stay
non-negative) is common: a cell can dip below `a_i` transiently, so
Cormode and Muthukrishnan's guarantee there uses the median of the `d`
cells, with a worse constant.

> **Java dev note.** This is the bug class of mutating a key after
> putting it in a `HashMap`: an invariant (counters never decrease) that
> nothing in the type system enforces. If your service can emit a
> negative delta, reject `count < 0` at the API boundary rather than
> discover it on a dashboard six weeks later.

---

## 8. Conservative update: the cheapest accuracy you will ever buy

### 8.1 The rule

Standard update increments all `d` cells. **Conservative update** (also
"minimal increment") raises only the cells that need it:

```
  UPDATE_CU(k, c):
      m ← min over r of C[r][h_r(k)]     # current estimate
      target ← m + c
      for each row r: C[r][h_r(k)] ← max(C[r][h_r(k)], target)
```

**Read it as:** compute what the answer should become, then raise each
cell to that value and no further; a cell already inflated by someone
else's traffic is left alone. The insight (Estan and Varghese, SIGCOMM
2002 / *ACM TOCS* 21(3), 2003): raising a cell above `target` can only
inflate *other* keys' estimates and never improves `k`'s own, because
`k`'s estimate is a min — so the extra increment is pure waste.

**The guarantee survives.** By induction, the update sets `k`'s cells to
at least `a_k + c` and only ever increases cells, so `â ≥ a` holds for
everyone. The `ε·N` upper bound holds too, since CU counters are
pointwise `≤` plain Count-Min counters — a strictly tighter structure.

Run §6's example again under CU and the counter array holds 54 units of
mass instead of 60 — the 6-unit difference is exactly the inflation plain
Count-Min wastes — while `/img/logo` improves from +3 to +2 and the
phantom count for the never-seen `/admin` drops from 5 to 4.

### 8.2 Measured on a real stream

Zipf(1.1), 50,000 keys, 2,000,000 updates fed **one at a time in shuffled
arrival order** (not bulk per key — the distinction matters), `d = 4`,
`w = 1024`, so `e·N/w = 5,309`:

| Estimator | mean err | p99 | max | top-50 mean err |
|---|---|---|---|---|
| Count-Min | 427 | 979 | 5,775 | 411 |
| Conservative update | 246 | 379 | 4,290 | **0.0** |

**Read it as:** CU halves the mean error and cuts p99 by 2.6× — and on
the fifty heaviest keys it was *exactly right*, zero error, on every one.

That last column is the headline. A key that arrives early and often has
its cells raised in lockstep with its own count, and other keys mostly
fail to lift them further because they are themselves capped by their own
minima. **If you only care about heavy hitters, conservative update
frequently makes them exact.**

Larger run, 200,000 keys, `N = 9.9e6`:

| Config | CM mean | CU mean | CM p99 | CU p99 |
|---|---|---|---|---|
| d=4, w=2048 (32 KiB) | 1,033 | 572 | 2,262 | 1,164 |
| d=5, w=4096 (80 KiB) | 389 | 203 | 823 | 395 |

Relative error on the top 100 keys in the same runs: 5.96% → 1.61% at
32 KiB, 2.32% → 0.58% at 80 KiB. A consistent 2–4× error reduction for
zero extra memory.

### 8.3 The three prices

**1. It is no longer a blind write.** Same machine as §4.2, `d=4`, 16 MiB
table: plain 34.9 ns, conservative **109.6 ns** — 3.1× slower, because
the writes now depend on the reads and cannot issue in parallel.

**2. It does not merge.** Element-wise addition of two CU sketches is an
over-estimate of the combined stream's CU sketch and breaks the "min
equals target" invariant. If your architecture is "per-shard sketch,
merge at the collector", CU is off the table unless shards own disjoint
key spaces. **3. It does not delete**, and halving (§11) still works
directionally but no longer preserves the invariant exactly.

> **Java dev note.** Plain Count-Min tolerates racy `int[]` increments —
> a lost update just under-counts slightly, which is why Caffeine's
> `FrequencySketch` is not synchronised at all. CU is a read-modify-write
> across `d` locations where a lost update breaks the invariant, so it
> wants a `VarHandle` CAS loop per cell, or a per-thread sketch you then
> cannot merge. Pick one: cheap concurrency or conservative accuracy.

The dependence CU creates between counters is why the classic proof does
not extend and why analysing it is still active: the phase-transition
result (arXiv 2203.15496, 2022), the worst-case analysis (arXiv
2405.12034, 2024). Engineering summary, unchanged since 2003: **turn it
on unless you need merge.**

---

## 9. Count-Sketch: unbiased estimates from signed hashes

### 9.1 The construction

Count-Sketch (Charikar, Chen, Farach-Colton, ICALP 2002) keeps the same
`d × w` array and adds a **sign** hash per row:

```
  s_r(k) ∈ {−1, +1}
  UPDATE(k, c):  for each row r: C[r][h_r(k)] += s_r(k) · c
  QUERY(k):      median over r of  s_r(k) · C[r][h_r(k)]
```

**Read it as:** each row adds the count with a random sign and reading
multiplies by the same sign to recover it; colliding items contribute
with uncorrelated signs, so their noise cancels in expectation instead of
accumulating.

- `s_r` — a 2-wise independent sign hash, `[n] → {−1, +1}`

### 9.2 Unbiasedness and variance

For one row, with `Y = s_r(i)·C[r][h_r(i)]`:

```
   E[Y]    =  a_i                because E[ s_r(i)·s_r(k) ] = 0
   Var[Y]  ≈  ( ‖a‖₂² − a_i² ) / w
```

**Read it as:** the estimate is right on average — noise has mean zero
rather than mean `N/w` — and its spread is governed by the *Euclidean*
norm divided by the width.

Chebyshev then gives error `≤ ε·‖a‖₂` with `w = O(1/ε²)` per row, and the
median over `d = O(log(1/δ))` rows drives failure probability down.

Measured rather than asserted: Zipf(1.1), `n = 200,000`, `N = 9,904,324`,
`d=4`, `w=2048`. Count-Sketch signed mean error **−2.2**; Count-Min's
mean error on the identical run **+1,033**.

### 9.3 The norm that decides which one wins

```
   Count-Min    per-row noise scale  ≈  ‖a‖₁ / w
   Count-Sketch per-row noise scale  ≈  ‖a‖₂ / √w

   Count-Min is the better estimator when   √w  >  ‖a‖₁ / ‖a‖₂
```

**Read it as:** compare the width you can afford against the square of
the norm ratio; the flatter the data, the larger that ratio, and the more
decisively Count-Sketch wins.

- `‖a‖₁ / ‖a‖₂` — a skew measure: `√n` for a perfectly flat stream over
  `n` keys, approaching 1 when one item dominates

For the two measured streams below: Zipf(1.1) over 200k keys has ratio
6.2, so Count-Min is favoured for any `w > 38`; the uniform stream has
ratio 447, so Count-Sketch is favoured until `w > 200,000`.

### 9.4 What actually happened when I ran it

`d=4`, `w=2048` (32 KiB), 200,000 keys, September 2026:

| Stream, estimator | mean err | median | p99 | max |
|---|---|---|---|---|
| Zipf(1.1), CM | 1,033 | 963 | 2,262 | 13,330 |
| Zipf(1.1), CS abs | 493 | 262 | 3,812 | **143,304** |
| Uniform, CM | 4,380 | 4,400 | 5,100 | 5,750 |
| Uniform, CS abs | 218 | 175 | 700 | 1,225 |

Three findings worth more than the theory:

**1. On flat streams Count-Sketch wins by 20×** — 218 versus 4,380, and
its measured spread matches the `‖a‖₂/√w = 494` prediction almost
exactly, because flat data meets the variance formula's assumptions.

**2. On skewed streams Count-Sketch has a worse tail.** Median 262 versus
963 — CS is better in the middle; max 143,304 versus 13,330 — CS is 10×
worse at the extreme. `‖a‖₂` on a skewed stream is dominated by the
whale, so a whale collision is catastrophic and a median over 4 rows
cannot repair it, while Count-Min's `min` discards that row outright.

**3. `‖a‖₂/√w` is a root-mean-square, not a typical error.** Predicted
35,339 for the Zipf run, measured mean absolute error 493 — the RMS is
carried entirely by the whale-collision tail. Size from it and you
over-provision 70×; mistake it for your p99 and the max will shock you.

### 9.5 Choosing between them

| Property | Count-Min | Count-Sketch |
|---|---|---|
| Error bound | `ε‖a‖₁`, one-sided | `ε‖a‖₂`, two-sided |
| Bias | over-estimates | unbiased |
| Deletions / turnstile | breaks | fine |
| Width for ε | `e/ε` | `O(1/ε²)` |
| Negative estimates | impossible | possible |

Count-Sketch is also the estimator under `F₂` estimation (Alon, Matias,
Szegedy, STOC 1996): `Σ_j C[r][j]²` estimates `‖a‖₂²`, which measures
self-join size — and skew itself, useful for the diagnostic in §13.1.

> **Java dev note.** Count-Sketch estimates can be negative. Any Java API
> returning a `long` frequency must choose: clamp at zero (biasing the
> estimator you just paid for) or return the negative and document it.
> Clamp at the *call site*, not in the estimator.

---

## 10. Heavy hitters and top-k

### 10.1 Say what you actually want

| Problem | Statement | Sublinear? |
|---|---|---|
| Exact top-k | the true `k` largest, exactly | no, `Ω(n)` |
| φ-heavy hitters | all `i` with `a_i > φ·N` | yes |
| ε-approx HH | all above `φN`, none below `(φ−ε)N` | yes |
| Top-k, approx | `k` items, each within `ε·N` | yes |

**Read it as:** you cannot get exact top-k in small space — an adversary
makes two items differ by one and forces you to remember everything. You
get: every genuinely heavy item reported, nothing far below threshold
reported, the grey zone between them unresolved.

- `φ` (phi) — heaviness threshold as a fraction of total volume

That lower bound dictates every API you will meet: `TOPK.LIST`,
`APPROX_TOP_K` and ClickHouse's `topK` are all right about the loud items
and vague about the borderline ones, and all say so in their docs.

### 10.2 Misra-Gries: the oldest and still the best-behaved

Misra and Gries (*Sci. Comput. Program.* 2(2), 1982) generalised the
Boyer-Moore majority vote to `k` counters:

```java
Map<K, Long> c = new HashMap<>();       // at most k entries
void offer(K x) {
    if (c.containsKey(x))      c.merge(x, 1L, Long::sum);
    else if (c.size() < k)     c.put(x, 1L);
    else {                              // decrement EVERY counter
        c.replaceAll((key, v) -> v - 1);
        c.values().removeIf(v -> v == 0);
    }
}
```

**Why the bound works.** Each decrement round destroys `k+1` units of
mass — one per counter plus the arriving item never counted — so there
are at most `N/(k+1)` rounds, each costing any item at most 1:

```
   a_i − N/(k+1)   ≤   MG_count(i)   ≤   a_i
```

**Read it as:** Misra-Gries **under**-estimates by at most stream volume
over counters-plus-one — the exact mirror of Count-Min.

Set `k = ⌈1/φ⌉ − 1` and every φ-heavy hitter survives. MG is also
**mergeable** (Agarwal, Cormode, Huang, Phillips, Wei, Yi, "Mergeable
Summaries", PODS 2012 / *TODS* 38(4), 2013): add the tables, keep the top
`k`, subtract the `(k+1)`-th value from everything — which is why MG, not
Space-Saving, is the algorithm inside Apache DataSketches.

### 10.3 Space-Saving: the same algorithm wearing the other sign

Metwally, Agrawal and El Abbadi (ICDT 2005) keep `k` counters but on
overflow *replace the minimum* instead of decrementing everything:

```
  ┌─────────── Stream-Summary ────────────┐
  │  bucket 41 → [ /login ]               │
  │  bucket 12 → [ /orders, /cart ]       │
  │  bucket  3 → [ /health, /px.gif ]  ←──┼── min bucket
  └───────────────────────────────────────┘
  /admin arrives, table full: evict a victim from the min
  bucket (/px.gif, 3), insert /admin with 3 + 1 = 4 → err ≤ 3
```

**Read it as:** the newcomer inherits the evicted item's count, so its
estimate is too high by at most the smallest counter in the table, itself
at most `N/k`.

The doubly-linked Stream-Summary — items bucketed by count, buckets in a
sorted list — gives `O(1)` increments and `O(1)` access to the minimum,
which is why Space-Saving is what data warehouses ship.

### 10.4 They are the same structure

Agarwal et al. proved MG and Space-Saving **isomorphic**: a Space-Saving
counter equals the MG counter plus the number of decrement rounds.
Measured, `k = 200`, `N = 400,000`, 30,517 distinct keys, Zipf(1.1):

| Property | Misra-Gries | Space-Saving |
|---|---|---|
| Error direction | −1,207 … 0 | 0 … +1,214 |
| Bound `N/(k+1)` | 1,990 | 1,990 |
| Recall of true top-50 | 0.92 | 0.92 |
| Entries retained | 155 | 200 (always `k`) |
| Mean abs err, top 50 | 1,126 | 84 |

The measured offset `SS(i) − MG(i)` over the 155 shared keys took five
distinct values, all in `[1207, 1215]`, and Space-Saving's smallest
counter was 1,214: the isomorphism visible in a measurement.

Why recall is 0.92, not 1.0: the guarantee covers items above
`N/(k+1) = 1,990`, and this stream's 50th-heaviest key has count 739 —
inside the grey zone. The ask was outside the contract. **Size `k` so
that `N/k` sits below the count of the `k`-th item you want**, which
means `k` ten to a hundred times larger than the `k` you asked for.
Snowflake's `APPROX_TOP_K` puts it in product language: "counters should
be considerably bigger than k" (September 2026).

### 10.5 The sketch route: Count-Min plus a heap

```
        update(k)                      ┌──────────────┐
            │                          │  min-heap    │
            ▼                          │  of size K   │
     ┌──────────────┐   est ≥ heap.min │  (key, est)  │
     │  Count-Min   │ ────────────────►│  evict min   │
     └──────────────┘                  └──────────────┘
       O(d) per event                    O(log K), rare
```

Choose this over Space-Saving when you need **merge** across shards,
**weighted** updates (bytes, cents), a sketch you already keep for point
queries, or **turnstile** support (Count-Sketch plus heap). Choose
Space-Saving when the question is purely top-k: it spends nothing on the
tail, so its error per byte is tighter.

### 10.6 HeavyKeeper: decay instead of eviction

HeavyKeeper (Gong et al., USENIX ATC 2018; *IEEE/ACM ToN* 27(5), 2019),
what Redis ships behind `TOPK.*`, does not count everything — it
**decays** counters belonging to other keys:

```
  bucket holds (fingerprint, count); key k hashes to one:
    fingerprint matches  →  count += 1
    bucket empty         →  claim it, count = 1
    fingerprint differs  →  with probability b^(−count),
                            count -= 1; if it hits 0, take over
```

**Read it as:** a mouse trying to displace an elephant must win a coin
flip whose odds get exponentially worse as the incumbent's count grows.

- `b` — decay base slightly above 1; Redis exposes it as
  `decay_constant`, default 0.9

The paper reports 99.99% precision at small memory, ~3 orders of
magnitude less error than the prior state of the art. The trade-off:
`TOPK.COUNT` can **under**-estimate, because decay removes real counts.
Redis documents it as a top-k structure, not a frequency structure — for
frequencies, use `CMS.*`.

---

## 11. Sliding windows and decay

An unbounded sketch answers "since process start", which is almost never
the question.

### 11.1 The ring of sketches — what most teams ship

```
   now = 14:07:31        one sketch per minute, ring of 60
   ┌────┬────┬────┬────┬── … ──┬────┬────┐
   │14:07│14:06│14:05│14:04│      │13:09│13:08│  ← evicted
   └────┴────┴────┴────┴── … ──┴────┴────┘
      ▲ writes go here only               └── zeroed, reused
   query(k) over last 60 min = Σ over ring of estimate_r(k)
```

Everything below falls out of linearity. The error bound becomes
`ε · N_window`, not `ε · N_alltime` — **the fix for the growing-floor
failure mode (§13.2)**. Memory is `W ×` one sketch: a 60-slot ring of
1.24 MiB sketches is 74 MiB. Query cost is `O(W·d)`, 240 random reads at
`W=60, d=4` — fine at dashboard rates, not at admission-control rates.
Hopping windows (sum the last 60 slots every 10 s) are free; true
per-event sliding is not.

### 11.2 The rigorous option, and its price

Datar, Gionis, Indyk and Motwani (*SICOMP* 31(6), 2002) solved windowed
counting with **exponential histograms**: buckets of exponentially
growing size, so old detail is coarsened rather than dropped, giving
`1 ± ε` per counter in `O((1/ε)·log²(εN))` bits. Papapetrou, Garofalakis
and Deligiannakis bolted that onto Count-Min as the **ECM-sketch**
(*PVLDB* 5(11), 2012; *VLDBJ* 24(3), 2015): every counter becomes an
exponential histogram, supporting time- and count-based windows, point,
inner-product and heavy-hitter queries, mergeable across sites. The
price: 326,196 counters become 326,196 small objects with lists, so a
1.24 MiB array becomes tens of megabytes and loses its flat-array cache
behaviour. Ship ECM when the boundary must be exact, the ring when it
must be cheap.

### 11.3 Decay: forget without windows

| Technique | Mechanism | Ships in |
|---|---|---|
| Periodic halving | every `S` events, `c ← c/2` | Caffeine |
| Exponential decay | `c ← c·λ^Δt` on touch | HeavyKeeper |
| Forward decay | scale by `g(t)/g(L)`, no rewrite | stream DBs |
| Tumbling reset | zero the sketch every period | Redis-per-day |

- `λ` (lambda) — decay factor per unit time; `Δt` — time since the
  counter was last touched

Halving is a full pass over the array, keeps counters small and integral,
and has a property worth stealing: a saturated 4-bit counter becomes 7,
so the structure re-acquires resolution on keys that are still hot.

> **Java dev note.** A ring is an `AtomicReferenceArray<int[]>` plus a
> `ScheduledExecutorService` that swaps and zeroes one slot per tick.
> Zeroing a 1.24 MiB `int[]` is `Arrays.fill`, about 100 µs — do it off
> the request path, and reuse the array rather than allocating a new one
> each tick unless you enjoy explaining humongous allocations to G1.

---

## 12. In the real world

### 12.1 Caffeine's `FrequencySketch` — the one in your classpath

Caffeine (3.2.4 as of September 2026) implements Window-TinyLFU: a
candidate is admitted only if its **estimated frequency** beats the
victim's, and that estimator is a 4-bit Count-Min sketch.

```
  one long = 16 counters of 4 bits
  ┌────┬────┬────┬────┬────┬ … ┬────┐
  │ c0 │ c1 │ c2 │ c3 │ c4 │   │c15 │   64 bits
  └────┴────┴────┴────┴────┴ … ┴────┘
  table = long[ceilingPowerOfTwo(maximumSize)], min 256 slots
  block = 8 longs = 64 bytes = one cache line; the 4 rows read
     4 disjoint 16-byte segments of that block
  counters saturate at 15, never incremented past it
  every sampleSize = 10 × maximumSize events, halve everything:
      table[i] = (table[i] >>> 1) & 0x7777777777777777L
```

Worth stealing: **4 bits is enough** because the decision is a
*comparison*, not an absolute count; **halving is the decay**, and is why
a once-hot key stops blocking admission; **the block layout** is §4.2's
fix, with disjoint segments so rows cannot collide. Cost: about **8 bytes
per cache entry** — a 1,000,000-entry cache spends 8 MB knowing what is
hot.

> **Java dev note.** `FrequencySketch` is not synchronised and does not
> need to be: a lost racy increment slightly lowers one estimate, costing
> at most one suboptimal admission. This is the canonical structure whose
> *approximation budget absorbs its concurrency bugs*. The same reasoning
> is available to you — for plain Count-Min, never for CU (§8.3).

### 12.2 Redis: `CMS.*` and `TOPK.*` in the core binary

Since Redis Open Source 8.0 (GA May 2025) the five probabilistic types —
Bloom, cuckoo, Count-Min, Top-K, t-digest — are compiled into every
binary rather than shipped as the RedisBloom module. Verified against
that source and the Redis docs, September 2026:

```
  CMS.INITBYPROB key error probability
      width = ceil(2 / error)
      depth = ceil(log10(probability) / log10(0.5))  = log2(1/prob)
      counters are uint32_t, saturating at UINT32_MAX

  > CMS.INITBYPROB bikes:profit 0.001 0.002
  > CMS.INFO bikes:profit      →  width 2000  depth 9  count 450
```

Redis uses the base-2 parameterisation, not §5.6's `e`-form: check
`2/0.001 = 2000` ✓ and `log2(1/0.002) = 8.97 → 9` ✓, for
`2000 × 9 × 4 B = 72 KB`. Both are correct; they differ in constant:

```
   e-form:  (e/ε) · ln(1/δ)     = 2.718 · ln(1/δ) / ε
   2-form:  (2/ε) · log2(1/δ)   = 2.885 · ln(1/δ) / ε
```

**Read it as:** the base-2 form costs about 6% more counters for the same
guarantee, because `2/ln 2 = 2.885` exceeds `e = 2.718`. It is chosen for
the cleaner mental model — each row halves the failure probability.

Redis' sizing guidance makes the point everyone misses: with 1,000
uniform items of count ~500, `threshold = 0.001 × 500,000 = 500` — equal
to every item's count, so the sketch tells you nothing. Their conclusion:
"a CMS is maybe not the best data structure to count frequency of a
uniformly distributed stream." `TOPK.*` is HeavyKeeper, sized by
`width = k·log(k)`, `depth = log(k)` floored at 5, `decay = 0.9`;
`TOPK.ADD` returns the key displaced from the min-heap, giving free
"entered/left the top-k" events.

### 12.3 Spark, and what merge-compatibility means in code

`org.apache.spark.util.sketch.CountMinSketch` (Spark 4.x, September
2026), reached via `df.stat().countMinSketch(col, eps, confidence,
seed)`: `width = ceil(2/eps)`, `depth = ceil(-log1p(-confidence)/log 2)`,
`long[][]` counters, and `mergeInPlace` throws if depth, width **or the
seed array** differ. That last check matters: two sketches built with
different seeds are individually valid and their element-wise sum is the
sketch of nothing at all. Spark throws rather than return garbage — copy
that. (Its `depth`/`width` naming is swapped relative to its own Javadoc
prose in some versions; confirm against `CountMinSketchImpl`.)

### 12.4 Apache DataSketches: heavy hitters with honest bounds

`datasketches-java` 9.0.0 (September 2026) ships
`org.apache.datasketches.frequencies.ItemsSketch` / `LongsSketch` — a
Misra-Gries variant with a hash-map store, used inside Apache Druid and
Apache Pinot:

```
   memory  ≤  18 × maxMapSize bytes  (+ small constant)
   epsilon =  3.5 / maxMapSize
   (UB − LB) ≤ epsilon × W        W = sum of all counts
   getEstimate / getLowerBound / getUpperBound (item)
   getFrequentItems(NO_FALSE_POSITIVES | NO_FALSE_NEGATIVES)
```

**Read it as:** the sketch hands you a *bracket*, not a number, and lets
the caller pick which mistake to make — only items whose lower bound
clears the threshold, or every item whose upper bound does.

That API is the best idea here to copy. `long estimate(K key)` invites
misuse; `Bounds estimate(K key)` with `lower`, `upper` and `threshold`
makes the approximation impossible to ignore at the call site. At
`maxMapSize = 4096`: 74 KB, `ε = 8.5e-4`, live items capped at
`0.75 × 4096` by an internal load factor.

### 12.5 Databases: approximate top-k is a shipped SQL feature

| System | Function | Algorithm |
|---|---|---|
| ClickHouse | `topK(N)(col)` | Filtered Space-Saving |
| Snowflake | `APPROX_TOP_K(col, k, c)` | Space-Saving |
| BigQuery | `APPROX_TOP_COUNT(col, n)` | Space-Saving family |
| Oracle 18c+ | `APPROX_RANK`/`APPROX_COUNT` | approximate top-n |
| PostgreSQL | `most_common_vals` | sampled MCV list |

ClickHouse's `topK` takes `N` (default 10, max 65,536) and a
`load_factor`; beyond `N × load_factor` distinct values the answer is
approximate, and partial results merge by the Parallel Space-Saving
reduce-and-combine step. The docs state the caveat plainly: it "might
return frequent values that aren't the most frequent values".

**Why an optimiser wants this.** Join selectivity needs the frequency of
the *frequent* values specifically: if `customer_id = 42` covers 30% of
the fact table, a plan tuned for the average value is catastrophic for
that one. PostgreSQL builds `most_common_vals` by sampling during
`ANALYZE`, and `eqjoinsel` compares the two MCV lists directly. Sampling
and sketching differ in failure mode: a sample can miss a bursty heavy
hitter, a sketch never misses it but cannot describe the tail.

### 12.6 Network measurement: where all of this came from

Count-Min's ancestors are traffic-measurement structures, and heavy
hitters there are **elephant flows**. Cloudflare's DDoS pipeline is the
clearest public description at scale: packets enter an XDP chain
(`l4drop`) in eBPF; `dosd` samples traffic, **builds a table of the
heaviest hitters and broadcasts it to every other instance in the colo**,
so all servers converge on one mitigation, and rules propagate globally
through Quicksilver in seconds — sample → heavy hitters → shared summary
→ rule, §10 in production form (Cloudflare blog, 2024–2025).

The research line vendors cite: **UnivMon** (SIGCOMM 2016), one sketch
answering many queries; **ElasticSketch** (SIGCOMM 2018), split heavy and
light parts, implemented on P4, FPGA, GPU, CPU and OVS; **NitroSketch**
(SIGCOMM 2019), which samples the *sketch updates* so software switches
hold 10G/40G line rate; **FCM-Sketch** (CoNEXT 2020), hierarchical
counters. All of them are, at bottom, about reducing §4.2's cost table —
on a switch you cannot afford `d` dependent accesses per packet.

---

## 13. Failure modes and debugging recipes

### 13.1 The symptom table

| Symptom | Cause | Fix |
|---|---|---|
| Every key reads ~the same | flat stream, `ε·N` swamps signal | exact counts, or Count-Sketch |
| Estimates rise all day | `ε·N` grows with `N` | windowed ring, §11.1 |
| One key inflates everything | whale in every row | heavy part, §13.3 |
| Counts stuck at a ceiling | counter saturation | wider counters or decay |
| Estimate < truth | deletions, or decay | Count-Sketch, or accept it |
| Merged sketch is nonsense | seed/dim mismatch, or CU | validate; drop CU |

### 13.2 The moving threshold, in numbers

A sketch sized at `ε = 1e-4` on a service doing 5,000 req/s:

```
   after 1 minute    N = 3.0e5     noise floor ε·N =     30
   after 1 hour      N = 1.8e7     noise floor       =  1,800
   after 8 hours     N = 1.4e8     noise floor       = 14,400
   after 1 week      N = 3.0e9     noise floor       = 302,400
```

**Read it as:** the sketch that resolved a 50-request client at 09:01
cannot resolve a 10,000-request client by week's end. Nothing degraded —
the guarantee was always relative to `N`. **Store `N` with the sketch and
compute the floor at query time.**

### 13.3 One whale in every row

When one key holds 15% of traffic, its mass lands in one cell of every
row, and any key sharing *any* of those cells inherits a huge
over-estimate — §9.4's Count-Min max of 13,330 against a mean of 1,033.
The fix, formalised by the Augmented Sketch (SIGMOD 2017) and
ElasticSketch, is two-part:

```
   ┌──────────────────────┐   promoted when est > T
   │  heavy part          │◄───────────────┐
   │  exact map, ~1k keys │                │
   └──────────────────────┘                │
   ┌──────────────────────┐                │
   │  light part: CM d×w  │────────────────┘
   └──────────────────────┘
   query: heavy map first, fall back to the sketch
```

Keeping a few hundred keys exactly also removes their mass from the
sketch's effective `‖a‖₁`, tightening the bound for every remaining
key — §5.9's residual-norm argument, in code.

### 13.4 Saturation, overflow, and the merge traps

Redis' `uint32_t` counters saturate at `UINT32_MAX` rather than wrap,
deliberately — wrapping would violate never-under-estimates. Caffeine's
4-bit counters saturate at 15. Building your own, choose explicitly:
saturate (keeps the invariant, loses resolution), wrap (destroys the only
guarantee you had), or widen (doubles the cache footprint). For 32-bit
counters, saturation needs `N > 4.3e9` into a *single cell* — at
`w = 27,183`, a stream around `10^14`, at which point it is a decay
problem, not a width problem.

The merge traps, in the order they bite: **different seeds** (both
valid, sum meaningless — store the seed in the serialised header and
refuse mismatches, as Spark does); **different dimensions** (same, and
obvious); **conservative update** (element-wise addition silently loses
the accuracy you paid 3× throughput for, §8.3); and **mixing decayed with
non-decayed sketches** (summing ring slots is fine, summing a halved
sketch with a fresh one is not).

### 13.5 Adversarial streams

The analysis assumes the stream is independent of the hash functions. An
attacker who knows your hashes breaks that. **Inflation**: find keys
colliding with a victim in all `d` rows, send them, and the victim's
estimate explodes — against a rate limiter keyed by client ID that is a
targeted denial of service, the victim throttled by traffic they never
sent. **Concealment** is harder (the min never drops in a cash-register
stream) but under decay, or in an eviction-based top-k, an attacker can
engineer evictions that hide a flow.

Not theoretical: "Probabilistic Data Structures in the Wild: A Security
Analysis of Redis" (eprint 2024/1312; CODASPY 2025) shows Redis'
probabilistic types use **hard-coded seeds** and MurmurHash2, whose
invertibility lets an attacker *compute* colliding keys rather than
search for them, producing "massive overestimates" in Count-Min plus
three separate attacks on Top-K.

```
  DEFENCE LADDER (mirrors doc 01's hash-flooding ladder)
  1. Keyed hash: SipHash-2-4 or a keyed 64-bit mixer, secret
     per process, never logged, never in config
  2. Rotate the key on a schedule; a sketch is cheap to rebuild
  3. Never return raw estimates to untrusted callers — they are
     an oracle for reverse-engineering your hash
  4. Sanity-cap: an estimate above ~20% of N for one client
     raises an alert instead of triggering an action
  5. Strong guarantees: sketch switching / DP-based robustness
```

**Read it as:** for internal telemetry a per-process secret seed is
enough. Where a user-controlled key drives an enforcement decision,
assume the adversary reads your source and design so a wrong estimate
costs an alert, not a block.

### 13.6 A debugging protocol you can run

Sketch bugs are invisible without ground truth. Get it cheaply with
**canary keys** — full fidelity on a deterministic slice:

```java
/** Exact counts for a sampled subset, to audit the sketch. */
final class SketchAudit {
    private final CountMinSketch cms;
    private final Map<String, Long> exact = new ConcurrentHashMap<>();
    private final int sampleMask;      // 1023 → ~0.1% of keys

    void record(String key, long h) {
        cms.add(h, 1);
        if ((h & sampleMask) == 0) {   // deterministic sample →
            exact.merge(key, 1L, Long::sum);   // same keys each run
        }
    }

    long[] errorDistribution() {       // (estimate − truth), sorted
        return exact.entrySet().stream()
            .mapToLong(e -> cms.estimate(hash(e.getKey()))
                            - e.getValue())
            .sorted().toArray();
    }
}
```

Four checks, in order:

1. **Error CDF over canaries** — median, p99, max. p99 above `ε·N` means
   the hash is not spreading; look for a low-entropy key prefix (doc 01).
2. **Row disagreement** — log all `d` cells for sampled keys. Nearly
   equal means the min buys nothing and the stream is too flat for
   Count-Min (§3.2); one row wildly high means a whale (§13.3).
3. **Fill ratio** — non-zero counters. Above ~90%, every estimate is
   noise: widen or window.
4. **Replay determinism** — same stream and seed twice, diff the arrays.
   Any difference is a concurrency bug, not approximation.

> **Java dev note.** Keep the canary map permanently enabled behind a
> flag and export p99 error as a Micrometer gauge. A sketch whose error
> is not on a dashboard is a sketch nobody will trust during an incident.

---

## 14. Why not the alternatives

| Approach | Space | Error | Use when |
|---|---|---|---|
| Exact map | `O(n)` | none | `n` bounded and small |
| Sampling 1-in-`s` | `O(n/s)` | unbounded on tail | tail does not matter |
| Misra-Gries | `O(k)` | `−N/k`, mergeable | pure top-k, exact merge |
| Space-Saving | `O(k)` | `+N/k` | pure top-k, SQL-shaped |
| Count-Min | `d·w` | `+ε‖a‖₁` | point queries + merge |
| Count-Min + CU | `d·w` | `~+0.4ε‖a‖₁` | above, no merge needed |
| Count-Sketch | `d·w` | `±ε‖a‖₂` | deletions or flat data |
| HeavyKeeper | `O(k)` | biased to elephants | top-k, tight memory |

```
  Do you need per-key counts, or just the loud keys?
     └─ just the loud keys ────────────► Space-Saving / Misra-Gries
     └─ per-key point queries
          ├─ stream has deletions? ────► Count-Sketch
          ├─ stream nearly uniform? ───► Count-Sketch, or exact
          ├─ need cross-shard merge? ──► Count-Min, plain
          └─ single process? ──────────► Count-Min + CU

  In every branch: keep a small exact map for the top few hundred
  keys. It costs kilobytes and removes the worst error case.
```

**Why not just sample?** Sampling 1-in-1000 and scaling estimates heavy
hitters fine and destroys everything else: a key with true count 500 is
seen 0 or 1 times, so its estimate is 0 or 1000 — 100% relative error
either way, unbounded. Count-Min's error is additive and bounded.
Sampling does compose with sketching, which is NitroSketch's whole
contribution. **Why not exact, in Redis?** The cost is per event, not per
key: 50 million `HINCRBY` per hour is 14,000 round trips per second on
top of your real work, at roughly 100 µs each, against a 35 ns local
write of `d` counters.

---

## 15. Summary: what you should now be able to explain

- [ ] Why a per-key counter map costs ~141 bytes and 4 objects per key,
      and why that dies at 50M keys; the three stream models, and which
      one breaks the `min`.
- [ ] Update and query in five lines, and why `min` rather than mean or
      median.
- [ ] The derivation: cell = truth + noise → `E[noise] ≤ N/w` from 2-wise
      independence → Markov with `w = e/ε` gives `1/e` per row → `d`
      independent rows give `e^-d = δ`. And why Chernoff would not help.
- [ ] Sizing from a threshold: `ε = T/(2N)`, `w = e/ε`, `d = ln(1/δ)`
      union-bounded over query count, then capped by the CPU budget.
- [ ] Why the bound is per-query, absolute rather than relative, and
      grows with `N` all day — and what one-sidedness licenses (filters,
      alarms, admission) and forbids (billing, presence).
- [ ] Conservative update: the rule, why it stays an upper bound, that it
      halves error for free, and the three things it costs.
- [ ] Count-Sketch: signed hashes, unbiasedness, `‖a‖₂` versus `‖a‖₁`,
      and why it wins on flat streams but loses in the skewed tail.
- [ ] Misra-Gries and Space-Saving: opposite error signs, the `N/(k+1)`
      bound, that they are the same algorithm, and why `k` must be much
      larger than the `k` you want.
- [ ] A ring of sketches; Caffeine's 4-bit sketch (block layout,
      saturation at 15, halving every `10 × maximumSize` events); and
      what an attacker does with a known hash seed.

Next: [05 — Quantile Sketches](05-Quantile-Sketches.md) takes the same
"small summary, bounded error, mergeable" contract to the question your
latency dashboard has been answering wrongly for years, because averaging
p99 across shards approximates nothing. §4.3's dyadic-range construction
is the bridge: a Count-Min sketch over dyadic intervals already answers
rank queries, just badly enough to motivate t-digest, DDSketch and KLL.
Back-references: [01 — Hashing Theory](01-Hashing-Theory.md) for
independence requirements and the hash-flooding ladder;
[02 — Bloom Filters and Variants](02-Bloom-Filters-and-Variants.md) for
the membership half of this family and §4.2's blocked layout.

---

### Sources

**Papers.** Misra, Gries, "Finding Repeated Elements," *Sci. Comput.
Program.* 2(2), 1982 · Alon, Matias, Szegedy, STOC 1996 · Charikar, Chen,
Farach-Colton, "Finding Frequent Items in Data Streams," ICALP 2002 /
*TCS* 312(1), 2004 · Estan, Varghese, "New Directions in Traffic
Measurement and Accounting," SIGCOMM 2002 / *ACM TOCS* 21(3), 2003 ·
Manku, Motwani, "Approximate Frequency Counts over Data Streams," VLDB
2002 · Datar, Gionis, Indyk, Motwani, "Maintaining Stream Statistics over
Sliding Windows," *SICOMP* 31(6), 2002 · Cormode, Muthukrishnan, "An
Improved Data Stream Summary: The Count-Min Sketch and its
Applications," *J. Algorithms* 55(1), 2005 · Cormode, Muthukrishnan,
"Summarizing and Mining Skewed Data Streams," SDM 2005 · Metwally,
Agrawal, El Abbadi, "Efficient Computation of Frequent and Top-k Elements
in Data Streams," ICDT 2005 · Kirsch, Mitzenmacher, "Less Hashing, Same
Performance," ESA 2006 · Cormode, Shkapenyuk, Srivastava, Xu, "Forward
Decay," ICDE 2009 · Agarwal, Cormode, Huang, Phillips, Wei, Yi,
"Mergeable Summaries," PODS 2012 / *ACM TODS* 38(4), 2013 · Goyal, Daumé,
Cormode, "Sketch Algorithms for Estimating Point Queries in NLP,"
EMNLP-CoNLL 2012 · Papapetrou, Garofalakis, Deligiannakis, ECM-sketch,
*PVLDB* 5(11), 2012 / *VLDBJ* 24(3), 2015 · Roy, Khan, Alonso,
"Augmented Sketch," SIGMOD 2017 · Yang et al., "Elastic Sketch," SIGCOMM
2018 · Gong, Yang, Zhang, Li, Uhlig, Chen, Uden, Li, "HeavyKeeper,"
USENIX ATC 2018 / *IEEE-ACM ToN* 27(5), 2019 · Liu, Ben-Basat et al.,
"NitroSketch," SIGCOMM 2019 · Clayton, Patton, Shrimpton, "Probabilistic
Data Structures in Adversarial Environments," CCS 2019 · Ben-Eliezer,
Jayaram, Woodruff, Yogev, "A Framework for Adversarially Robust Streaming
Algorithms," PODS 2020 / *JACM* 69(2), 2022 · "Phase Transition in Count
Approximation by Count-Min Sketch with Conservative Updates," arXiv
2203.15496, 2022 · "Count-Min Sketch with Conservative Updates:
Worst-Case Analysis," arXiv 2405.12034, 2024 · "Probabilistic Data
Structures in the Wild: A Security Analysis of Redis," eprint 2024/1312,
CODASPY 2025.

**Implementations and docs** (versions as of September 2026). Caffeine
3.2.4 `FrequencySketch` (4-bit counters, 16 per `long`, 64-byte blocks,
`sampleSize = 10 × maximum`, reset mask `0x7777777777777777L`) · Redis
Open Source 8.x `CMS.*`/`TOPK.*` and RedisBloom `src/cms.c` (`uint32_t`,
`width = ceil(2/error)`, `depth = ceil(log10(delta)/log10(0.5))`,
saturating at `UINT32_MAX`) · Apache Spark 4.x
`org.apache.spark.util.sketch.CountMinSketch` · Apache DataSketches Java
9.0.0 `org.apache.datasketches.frequencies` (`ε = 3.5/maxMapSize`,
`18 × maxMapSize` bytes) · ClickHouse `topK`/`topKWeighted` · Snowflake
`APPROX_TOP_K` · BigQuery `APPROX_TOP_COUNT` · Oracle 18c+ `APPROX_RANK`
· PostgreSQL 18 `most_common_vals`, `eqjoinsel` · Cloudflare
`dosd`/`l4drop`/Quicksilver DDoS pipeline.

**Measurements in this document** were run in September 2026 on an ARM
Neoverse-N1 (Oracle Ampere A1, 4 vCPU, 24 GB), OpenJDK 21.0.12 and
Python 3.10 / NumPy 2.2, over synthetic Zipf(1.1) and uniform streams.
They are reproducible from the parameters in each table — reproduce them
before you trust them, and re-run them on your own key distribution
before you size anything.
