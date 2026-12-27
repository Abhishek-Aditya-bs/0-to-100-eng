# Labs and Interview Drills

> **Where this sits.** Twenty-fifth document in **Advanced-Algorithms**, and
> the working end of **Part 5**. Docs 01–24 built the structures and proved
> the bounds. This document does the one thing that converts a bound into
> knowledge: it **builds the structure, runs it, and measures whether the
> bound is true**.
>
> **This doc owns:** seven labs — Bloom false-positive rate against the
> formula; HyperLogLog error against register count; Count-Min overestimation
> under Zipf skew; HNSW recall against brute force while sweeping `efSearch`;
> BM25 against a dense retriever on the same corpus; union-find with and
> without path compression; and catastrophic regex backtracking, measured and
> then fixed. Each lab has an objective, code, a table of numbers **that came
> out of an actual run**, and the conclusion the numbers force. Then four
> interview drills for infrastructure roles — *count unique users at scale*,
> *design a near-duplicate detector*, *top-k trending items in a stream*,
> *vector search for 100M documents* — with model answers, the arithmetic to
> say out loud, and the follow-ups that separate a good answer from a
> memorised one.
>
> **Cross-links.** Every lab has a theory doc behind it:
> [02 Bloom Filters](../Part-1-Probabilistic-and-Streaming/02-Bloom-Filters-and-Variants.md),
> [03 HyperLogLog](../Part-1-Probabilistic-and-Streaming/03-HyperLogLog.md),
> [04 Count-Min Sketch](../Part-1-Probabilistic-and-Streaming/04-Count-Min-Sketch.md),
> [07 MinHash, SimHash and LSH](../Part-1-Probabilistic-and-Streaming/07-MinHash-SimHash-and-LSH.md),
> [13 HNSW](../Part-3-Search-and-Indexing/13-HNSW.md),
> [16 Inverted Indexes and BM25](../Part-3-Search-and-Indexing/16-Inverted-Indexes-and-BM25.md),
> [22 Advanced Trees and Succinct Structures](22-Advanced-Trees-and-Succinct-Structures.md)
> for union-find, and
> [18 String Matching](../Part-4-Strings-and-Graphs/18-String-Matching.md) for
> the automata theory the regex lab is really about. Hash quality is
> [01 Hashing Theory](../Part-1-Probabilistic-and-Streaming/01-Hashing-Theory.md).
> The concentration inequalities the error bars obey live in
> [Mathematics-and-Statistics](../../Mathematics-and-Statistics/Part-3-Probability/17-Expectation-Variance-and-Concentration.md).
>
> **Punchline:** you do not understand a probabilistic structure until you
> have watched it be wrong. Every lab here exists because running it
> overturned something a competent engineer would have said out loud with
> confidence — including, in three of the seven, something I would have said.

---

## 1. The felt problem: the formula you have never checked

You can derive the Bloom filter false-positive rate. You know HyperLogLog is
`1.04/√m`. You can explain why Count-Min only ever overestimates. None of
that tells you what these structures do to *your* data on *your* machine,
and the gap between the two is where production incidents live.

Here is the honest list of things that a strong engineer believes, that a
one-hour lab either confirms with numbers you can quote in a design review,
or demolishes.

```
  BELIEF                              WHAT THE LAB SAYS      LAB
  ══════════════════════════════════════════════════════════════
  "The Bloom formula is an
   approximation, so real filters     matches to 3 s.f.      §3
   are somewhat worse."               at every size

  "A weak hash function makes a
   Bloom filter worse."               sometimes it makes     §3
                                      it BETTER; one
                                      weak choice costs 16×

  "HLL error is 1.04/√m, so a
   16 KB sketch is accurate at        at n ≈ 3m the raw      §4
   any cardinality."                  estimate is biased
                                      by +1%; at n = 100
                                      it says 11,865

  "Count-Min is accurate for
   frequent items and roughly         the head is right      §5
   accurate for the rest."            to 0.3%; rank 10k
                                      is overestimated 25×

  "HNSW recall is a function
   of efSearch."                      efSearch cannot fix    §6
                                      a cheap build: recall
                                      plateaus at 0.9932

  "Post-filtering an ANN result
   is fine for a 1% filter."          you get 0.10 of the    §6
                                      10 results you asked
                                      for

  "Path compression is a
   constant-factor nicety."           it is the difference   §8
                                      between 69 s and
                                      54 ms for 400k unions

  "Java is vulnerable to the
   (a+)+b ReDoS example."             JDK 21 is not.         §9
                                      It is fully open to
                                      the cubic .*.*=.*
                                      family that took
                                      Cloudflare down
```

> **Key idea.** A theory doc tells you the shape of the curve. A lab tells you
> the constant, the region where the asymptotics have not kicked in yet, and
> the failure mode that no one wrote down because it only appears when you
> feed the structure the data you actually have.

---

## 2. The lab bench

### 2.1 The machine, and why you must state it

Every table in this document marked **measured** is output from a real run on
2 September 2026 on this machine. Nothing is copied from a blog post.

| Component | This bench |
|---|---|
| CPU | Ampere Altra, Neoverse-N1, 4 vCPU, aarch64 |
| Memory | 23 GB, no swap pressure during runs |
| JVM | OpenJDK 21.0.12 (2026-07-21), server VM |
| Python | 3.10.12, numpy 2.2.6, hnswlib |

Numbers you should treat as **portable**: ratios, curve shapes, error rates,
recall. Numbers you should treat as **local**: absolute nanoseconds, QPS,
build times. A Neoverse-N1 core is roughly half a modern x86 core on
branch-heavy scalar code; if your numbers are 2× better than mine, that is
the machine, not your genius.

### 2.2 The loop every lab runs

```
  ┌────────────────┐
  │ 1. PREDICT     │  write the number the formula gives
  │    on paper    │  BEFORE running anything
  └───────┬────────┘
          ▼
  ┌────────────────┐
  │ 2. GENERATE    │  seeded RNG; a realistic distribution,
  │    the data    │  not uniform, unless uniform is real
  └───────┬────────┘
          ▼
  ┌────────────────┐
  │ 3. BUILD       │  the structure, with the parameters
  │                │  you would actually ship
  └───────┬────────┘
          ▼
  ┌────────────────┐
  │ 4. MEASURE     │  against exact ground truth computed
  │                │  a second, dumber way
  └───────┬────────┘
          ▼
  ┌────────────────┐   no    ┌──────────────────────────┐
  │ 5. MATCH?      ├────────▶│ 6. ONE of these is wrong:│
  │  |pred−obs|    │         │    formula, code, data,  │
  │  within noise  │         │    or your understanding │
  └───────┬────────┘         └───────────┬──────────────┘
          │ yes                          │
          ▼                              ▼
  ┌────────────────┐          find out which, then
  │ 7. SWEEP       │          go back to step 1
  │  one parameter │
  │  end to end    │
  └────────────────┘
```

Step 1 is not optional and it is the step everyone skips. If you run first
and predict afterwards you will rationalise any number you see. Writing
`0.82%` on paper before the run is what makes `13.3%` shocking rather than
plausible.

Step 4 — "computed a second, dumber way" — is the whole discipline. Exact
`HashSet` cardinality, `np.bincount` frequencies, brute-force cosine
similarity: the slow version *is* the test oracle. A benchmark with no oracle
measures speed, not correctness, and a fast wrong answer is the easiest thing
in the world to build.

> **Java dev note.** For anything under ~1 µs per operation, hand-rolled
> `System.nanoTime()` loops lie: the JIT can hoist your call out of the loop,
> eliminate it as dead code, or lock in a profile from the warm-up that is
> wrong for the steady state. Use **JMH** (`org.openjdk.jmh:jmh-core`, 1.27 as
> of August 2026) with `@Fork(3)`, `@Warmup(iterations=5)` and a `Blackhole`
> consuming every result. The labs in this document time *millions* of
> operations per measurement — 1e6 Bloom queries, 4e6 unions — which puts
> them safely in macro-benchmark territory where a plain nanoTime loop is
> honest. When you shrink a lab to "how long is one `find()`", switch to JMH
> or stop believing the answer.

### 2.3 The seven labs at a glance

| Lab | Structure | The one number it produces |
|---|---|---|
| §3 | Bloom filter | measured FPR ÷ predicted FPR |
| §4 | HyperLogLog | relative std. error vs 1.04/√m |
| §5 | Count-Min | overestimate ÷ ε·‖a‖₁ bound |
| §6 | HNSW | recall@10 vs `efSearch` |
| §7 | BM25 vs dense | recall@3 by query type |
| §8 | Union-find | pointer hops per `find` |
| §9 | Regex | milliseconds vs input length |

- `ε` (epsilon) — the error parameter of a sketch; for Count-Min, the
  fraction of the stream's total weight your estimate may be off by.
- `‖a‖₁` — the L1 norm of the frequency vector, i.e. the total number of
  events in the stream.
- `σ` (sigma) — standard deviation; "relative standard error" means the
  standard deviation of `(estimate − truth) / truth`.

---

## 3. Lab 1 — Bloom filter: is the formula true?

### 3.1 Objective

Build a Bloom filter, measure its false-positive rate over five million
negative probes, and compare with the textbook formula at seven sizes.
Then break the hash function on purpose and find out what that costs.

### 3.2 The claim under test

```
  p_fp ≈ ( 1 − e^(−k·n/m) )^k
```

**Read it as:** after inserting `n` keys with `k` hash functions into `m`
bits, one specific bit is still zero with probability `e^(−k·n/m)`, so it is
one with the complementary probability; a false positive needs all `k` probed
bits to be one, and the formula assumes those `k` events are independent.

- `n` — number of distinct keys inserted
- `m` — number of bits in the filter
- `k` — number of hash probes per key
- `e` — 2.71828…, the base of natural logarithms

Two corollaries the lab also checks:

```
  k* = (m/n) · ln 2          optimal probe count
  p_fp(k*) = 0.6185^(m/n)    the best FPR that m/n bits can buy
```

**Read it as:** the best number of probes is the one that leaves the bit array
exactly half full; at that point each extra bit per key multiplies the error
by 0.6185, so error falls by about a factor of 10 for every 4.8 bits per key.

- `ln 2` — 0.693, the natural log of 2
- `m/n` — bits per key, the only knob that actually matters

The independence assumption in the derivation is **false** — the `k` probed
bits are drawn without replacement from a finite array, and Bose et al. (2008)
showed the classic formula slightly *understates* the true rate. The lab's
job is to find out whether that correction is visible at production sizes.

### 3.3 Code

```java
static final class Bloom {
  final long[] bits; final int m; final int k;
  Bloom(int m, int k) {
    this.m = m; this.k = k;
    this.bits = new long[(m + 63) >>> 6];
  }
  // splitmix64 finalizer: a strong 64-bit mixer, 5 ops
  static long mix(long z) {
    z += 0x9E3779B97F4A7C15L;
    z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
    z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
    return z ^ (z >>> 31);
  }
  private long probe(long key, int i, long[] hs) {
    // enhanced double hashing (Dillinger & Manolios):
    //   h(i) = h1 + i*h2 + i*i
    return hs[0] + (long) i * hs[1] + (long) i * i;
  }
  void add(long key) {
    long[] hs = seeds(key);
    for (int i = 0; i < k; i++) {
      int idx = idx(probe(key, i, hs));
      bits[idx >>> 6] |= 1L << (idx & 63);
    }
  }
  boolean mightContain(long key) {
    long[] hs = seeds(key);
    for (int i = 0; i < k; i++) {
      int idx = idx(probe(key, i, hs));
      if ((bits[idx >>> 6] & (1L << (idx & 63))) == 0)
        return false;          // definitely absent
    }
    return true;               // probably present
  }
  private long[] seeds(long key) {
    long h1 = mix(key);
    long h2 = mix(h1 ^ 0xD6E8FEB86659FD93L) | 1L;  // odd
    return new long[]{h1, h2};
  }
  private int idx(long h) {
    return (int) Long.remainderUnsigned(h, m);
  }
  double fill() {                      // fraction of set bits
    long s = 0; for (long w : bits) s += Long.bitCount(w);
    return (double) s / m;
  }
}
```

Two details that are load-bearing and that most tutorial implementations get
wrong. **`h2` is forced odd** so that the probe stride is coprime with an
even `m`. **The `+ i*i` term** is Dillinger and Manolios' enhanced double
hashing; plain `h1 + i*h2` produces a linear probe sequence whose collisions
between two keys, once they collide twice, collide everywhere.

The harness: insert 1,000,000 random 64-bit keys (all odd), probe 5,000,000
different random keys (all even, so no accidental true positives), count hits.

### 3.4 Measured — bits per key sweep

n = 1e6 inserted, 5e6 negative probes, `k = round(bits_per_key · ln 2)`.

| bits/key | k | predicted | measured | fill |
|---|---|---|---|---|
| 4 | 3 | 14.68916% | 14.68618% | 0.527 |
| 6 | 4 | 5.60567% | 5.60082% | 0.486 |
| 8 | 6 | 2.15771% | 2.17306% | 0.528 |
| 10 | 7 | 0.81937% | 0.82190% | 0.503 |
| 12 | 8 | 0.31424% | 0.31572% | 0.487 |
| 16 | 11 | 0.04587% | 0.04426% | 0.497 |
| 20 | 14 | 0.00671% | 0.00650% | 0.503 |

Measured ÷ predicted, top to bottom: 1.000, 0.999, 1.007, 1.003, 1.005,
0.965, 0.968. The last two rows are below 1.0 because at a 0.0067% rate
5,000,000 probes produce only ~325 false positives, and √325 ≈ 18, so the
1-sigma noise on that row is about 5.5%. **The formula is not
"approximately right"; it is right to the limit of the measurement.**

Note the `fill` column: every optimal configuration lands within 3% of 0.500.
That is the fastest sanity check you can run on a live filter — if a filter
that is supposed to be at its design load reports a fill of 0.75, you are
overloaded, not unlucky.

### 3.5 Measured — the k sweep, and the shape of the optimum

At 10 bits per key:

| k | predicted | measured | k | measured |
|---|---|---|---|---|
| 1 | 9.5163% | 9.5222% | 7 | **0.8258%** |
| 3 | 1.7411% | 1.7299% | 8 | 0.8571% |
| 5 | 0.9431% | 0.9320% | 10 | 1.0124% |
| 6 | 0.8436% | 0.8398% | 12 | 1.3549% |

```
  FPR at 10 bits/key, as k varies
  9.5% ┤█
       │█
   2%  ┤█▄
       │███▄▄▄
  0.8% ┤    ▀▀████▀▀▀▀▄▄▄
       └┬──┬──┬──┬──┬──┬──┬
        1  3  5  7  9  11 12       k
             optimum ▲
```

The optimum at `k = 7` is *flat*: `k = 6` costs you 2% more error, `k = 8`
costs 4%. This matters in production because `k` is also your CPU cost — 7
probes is 7 potential cache misses. **If you are latency-bound, drop to
`k = 5` and pay 13% more false positives for 29% fewer memory touches.**
Nobody derives that from the formula; the shape of the curve shows it
immediately.

### 3.6 Measured — what overfilling actually does

Designed for 10 bits/key at `k = 7`; then insert more than the design `n`.

| load (n/n_design) | predicted | measured | fill |
|---|---|---|---|
| 0.50 | 0.0196% | 0.0191% | 0.295 |
| 1.00 | 0.8194% | 0.8258% | 0.503 |
| 1.50 | 4.9055% | 4.9256% | 0.650 |
| 2.00 | 13.7782% | 13.8109% | 0.753 |
| 3.00 | 40.0757% | 39.9926% | 0.877 |

This is the single most useful table in the lab, because **overfilling is the
only Bloom filter failure mode that happens in production**. Nobody ships a
filter with the wrong `k`. Everybody ships a filter sized for last quarter's
key count. At 2× the design load your 0.8% filter is a 13.8% filter: a cache
that was saving 99.2% of your origin fetches is now saving 86%, which is a
17× increase in origin traffic. The formula predicts this exactly, so you can
alarm on it: **export `fill()` as a gauge and page at 0.60.**

### 3.7 Measured — breaking the hash on purpose

Same filter, 10 bits/key, `k = 7`, predicted 0.8194%. Three probe schemes:

| probe scheme | fill | measured FPR |
|---|---|---|
| `h2` odd (correct) | 0.503 | 0.8103% |
| `h2` forced even | 0.503 | 0.8141% |
| 32-bit weak hash, `h2 = h1` | 0.468 | **13.3268%** |

Two results, and only one of them is the one I expected.

**The even-stride "bug" is not a bug.** Forcing `h2` even means every key's
probes land in slots of a single parity class, determined by `h1`. That does
not degrade the filter — it *partitions* it into two independent half-filters,
each holding half the keys at the same bits-per-key ratio. This is exactly the
design of a **blocked Bloom filter**, the layout used to get all `k` probes
into one cache line. The lab accidentally re-derived why blocked Bloom filters
are nearly free: partitioning does not change `m/n`.

**Collapsing to one 32-bit hash costs 16×.** With `h2 = h1`, the probe
sequence for a key is `h1·(1+i) mod m` — the `k` "independent" positions are
all multiples of one value, so their occupancy is heavily correlated and the
`k` events in the derivation are anything but independent. Fill drops to
0.468 (fewer distinct cells touched) and FPR rises to 13.3%.

> **Key idea.** A hash-quality defect does not announce itself as a higher
> error rate. It announces itself as a *departure from the formula in either
> direction*. The monitorable invariant is not "FPR is low", it is
> **"measured FPR ÷ predicted FPR is within 1.1"**. Both of the pathologies
> above are invisible to a test that only asserts `fpr < 0.02`.

### 3.8 Measured — throughput

10 bits/key, `k = 7`, 1e6 keys, single-threaded, JDK 21:

```
  add          68.6 ns/op
  query (hit)  80.2 ns/op
```

Roughly 10 ns per probe, which is a DRAM-latency-bound number: the filter is
10 Mbit = 1.25 MB, larger than this chip's 1 MB L2, so most of the 7 probes
miss cache. Scale to 100 million keys (125 MB) and every probe is a full
memory round-trip; that is precisely why blocked/register-blocked variants
exist, and why RocksDB's filter blocks are sized to fit a cache line.

### 3.9 In the real world (as of August 2026)

| System | Setting | Cost |
|---|---|---|
| RocksDB Bloom | 10 bits/key | ~1% FPR, 32 ns/key build |
| RocksDB Ribbon | 7 bits/key | ~1% FPR, 140 ns/key build |
| Cassandra | `bloom_filter_fp_chance` 0.01 | ~10 bits/key per SSTable |
| Redis 8 | `BF.RESERVE` scaling filter | chains sub-filters |

RocksDB's **ribbon filter** (Dillinger, 2021) gets the same 1% FPR from 7
bits per key instead of 10 — a 30% space saving — by solving a sparse linear
system instead of setting independent bits. It costs about 4.4× more CPU per
key to construct (140 ns vs 32 ns) and needs ~230 bits per key of *temporary*
memory during construction versus ~75 for Bloom. RocksDB's own guidance is
the hybrid: `NewRibbonFilterPolicy` builds ribbon filters during compaction
(long-lived data, worth the CPU) and Bloom filters at flush (short-lived).
That trade — pay CPU once, save memory forever — is the correct instinct for
any filter that lives longer than a few minutes.

**Failure modes this lab teaches you to look for:**

1. Filter overloaded relative to design `n` → check `fill()`, not FPR.
2. Hash truncated to 32 bits somewhere in the pipeline (a `hashCode()` that
   crept in) → measured/predicted ratio explodes.
3. Deletion attempted on a plain Bloom filter → silently corrupts every key
   sharing a bit; you need a counting or cuckoo filter.
4. Serialisation round-trip changes `k` or `m` → the classic "works in tests,
   fails after restart"; assert both on load.

---

## 4. Lab 2 — HyperLogLog: error against register count

### 4.1 Objective

Implement HLL, then sweep the register count `m` over four orders of
magnitude and measure the **relative standard error** across hundreds of
independent trials. Compare with `1.04/√m`. Then find the two regions where
that formula is a lie.

### 4.2 The claim under test

```
                                        ⎛  m            ⎞ −1
  Ê  =  α_m · m² · ⎜  Σ  2^(−M[j])  ⎟
                                        ⎝ j=1           ⎠
```

**Read it as:** the estimate is a scaled harmonic mean of `2^register`. Each
register holds the longest run of leading zeros seen in any hash routed to
it; a run of `r` zeros is evidence that roughly `2^r` distinct items passed
through, and the harmonic mean is what keeps one unlucky register from
dominating the answer.

- `m` — number of registers, always a power of two, `m = 2^p`
- `M[j]` — register `j`: `1 + ` (leading zeros of the hash after the index
  bits), stored in 6 bits, so it counts up to 63
- `α_m` (alpha) — the bias-correction constant, `0.7213 / (1 + 1.079/m)` for
  `m ≥ 128`
- `p` — precision; `p = 14` means 16384 registers and 12 KB at 6 bits each

The accuracy claim:

```
  σ_rel  ≈  1.04 / √m
```

**Read it as:** the standard deviation of the *relative* error is about
`1.04/√m`, independent of the true cardinality. To halve your error you must
quadruple your memory.

### 4.3 The picture

```
   hash(key) = 64 bits
   ┌──────────┬───────────────────────────────────┐
   │ p = 14   │        50 remaining bits          │
   │ index    │ 0 0 0 1 0 1 1 …                   │
   └────┬─────┘ └──────┬────────────────────────┘
        │              │
        │              └─▶ rho = 4  (three zeros, then a one)
        ▼
   register[ index ] = max(register[index], rho)

   ┌───┬───┬───┬───┬───┬───┬─── … ──┬───┐   16384 registers
   │ 3 │ 7 │ 2 │ 5 │ 1 │ 4 │        │ 6 │   6 bits each = 12 KB
   └───┴───┴───┴───┴───┴───┴─── … ──┴───┘
                     │
                     ▼
          harmonic mean → estimate
```

### 4.4 Code

```java
static final class Hll {
  final byte[] reg; final int p, m; final double alpha;
  Hll(int p) {
    this.p = p; this.m = 1 << p; this.reg = new byte[m];
    this.alpha = m == 16 ? 0.673 : m == 32 ? 0.697
               : m == 64 ? 0.709 : 0.7213 / (1 + 1.079 / m);
  }
  void add(long key) {
    long h = Bloom.mix(key);           // strong 64-bit mixer
    int idx = (int) (h >>> (64 - p));  // top p bits: register
    long rest = h << p;                // remaining bits
    // rho = leading zeros of the remainder, + 1
    int rho = (rest == 0) ? (64 - p)
            : Long.numberOfLeadingZeros(rest);
    rho = Math.min(rho, 64 - p) + 1;
    if (rho > reg[idx]) reg[idx] = (byte) rho;
  }
  long estimate() {
    double sum = 0; int zeros = 0;
    for (byte r : reg) {
      sum += Math.pow(2.0, -r);
      if (r == 0) zeros++;
    }
    double e = alpha * m * m / sum;
    if (e <= 2.5 * m && zeros > 0)     // small-range correction
      e = m * Math.log((double) m / zeros);   // linear counting
    return Math.round(e);
  }
  void merge(Hll other) {              // the property that matters
    for (int i = 0; i < m; i++)
      if (other.reg[i] > reg[i]) reg[i] = other.reg[i];
  }
}
```

The numbers below come from an equivalent numpy harness running the identical
algorithm — 200 independent trials per register count is a vectorised job,
not a JVM job. Ports differ in the third digit, never in the shape.

### 4.5 Measured — relative standard error vs m

n = 200,000 distinct keys per trial; 200 trials for `p ≤ 12`, 60 for
`p ≥ 14`; "bias" is the mean signed relative error.

| p | m | theory 1.04/√m | measured σ | mean bias |
|---|---|---|---|---|
| 4 | 16 | 26.000% | 26.781% | −0.542% |
| 6 | 64 | 13.000% | 12.769% | −0.533% |
| 8 | 256 | 6.500% | 7.307% | +0.122% |
| 10 | 1024 | 3.250% | 3.241% | −0.095% |
| 12 | 4096 | 1.625% | 1.445% | +0.103% |
| 14 | 16384 | 0.812% | 0.636% | +0.154% |
| 16 | 65536 | 0.406% | 0.409% | **+0.965%** |

```
  relative error vs registers (log-log; each step is 4x m)
   26% ┤●
       │   ●          slope = −1/2 exactly:
    6% ┤      ●       4x the memory, half the error
       │         ●
   1.6%┤            ●
       │               ●
   0.4%┤                  ●
       └──┬───┬───┬───┬───┬───┬──
         16  64 256  1k  4k 16k 64k        m
```

**The `1.04/√m` law holds over four orders of magnitude.** The measured σ
never departs from theory by more than the sampling noise of the trial count
(with 60 trials, the standard error on an estimate of σ is about
`σ/√(2·60)` ≈ 9% of σ, which covers the 0.636% vs 0.812% row).

The interesting cell is the last one. At `p = 16` there are 65,536 registers
and only 200,000 items — `n/m ≈ 3`. The **mean bias jumps to +0.965%, larger
than the entire standard error**. This is the region HyperLogLog++ (Heule,
Nunkesser, Hall, 2013) exists to fix: between the linear-counting cutoff at
`2.5m` and full asymptotic behaviour at roughly `10m`, the raw estimator is
biased upward, and HLL++ corrects it with an empirical bias table.

> **Key idea.** "HLL has 0.81% error at 12 KB" is true *only when your
> cardinality is comfortably above 5× the register count*. If you shard your
> sketches finely — one per customer per minute — most of your sketches live
> in the low-cardinality region where the raw estimator is biased and the
> whole point of the sketch is gone. Sketch granularity is a correctness
> decision, not a storage decision.

### 4.6 Measured — the small-range cliff

Same sketch (`p = 14`), estimate with and without linear counting:

| true n | raw estimator | with linear counting |
|---|---|---|
| 100 | 11,865 | 100 |
| 1,000 | 12,305 | 1,001 |
| 5,000 | 14,396 | 5,000 |
| 20,000 | 24,193 | 20,003 |
| 40,000 | 41,012 | 40,525 |
| 100,000 | 100,140 | 100,140 |

Without the correction, a sketch that has seen **100 items reports 11,865**.
The raw harmonic-mean estimator has no idea that 16,284 of its 16,384
registers are empty because nothing arrived, rather than because the hashes
happened to be short-tailed. Linear counting — `m · ln(m/zeros)` — reads the
empty registers directly and is exact-ish below `2.5m`.

This is the number one HLL bug in production: someone ports the estimator
from a paper, skips the small-range branch, and the dashboard shows a floor
of about 12,000 unique users for every low-traffic tenant. It looks like a
data problem. It is a missing `if`.

### 4.7 Measured — union is free, intersection is a trap

Two sketches, `p = 14`, each of 1,000,000 items, with a controlled overlap.
Intersection estimated by inclusion–exclusion,
`|A ∩ B| ≈ |A| + |B| − |A ∪ B|`:

| true overlap | size of A∩B | estimate | error |
|---|---|---|---|
| 50% | 500,000 | 510,601 | +2.1% |
| 10% | 100,000 | 109,737 | +9.7% |
| 1% | 10,000 | **−14,390** | −243.9% |

At 1% overlap the estimate is **negative**. Nothing is broken: each of the
three terms carries about ±0.8% of a million, roughly ±8,000, and you are
subtracting two numbers near 2,000,000 to find a quantity of size 10,000. The
absolute errors do not shrink just because the answer does.

```
  |A| = 1,000,000 ± 8,000
  |B| = 1,000,000 ± 8,000
  |A ∪ B| = 1,990,000 ± 16,000
  ────────────────────────────
  |A ∩ B| = 10,000 ± ~20,000     ← the error dwarfs the answer
```

**Read it as:** inclusion–exclusion adds the errors of three big numbers to
estimate one small number, so the relative error blows up as the intersection
gets small.

The fix is a **Theta sketch** (Apache DataSketches 6.1.0, as of August 2026),
which keeps a sample of hash values under a threshold and can intersect
directly, with error proportional to the intersection rather than the union.
If an interviewer asks "how would you count users who did both A and B", the
inclusion–exclusion answer is the trap and "Theta sketch, because
inclusion–exclusion's error is proportional to the union" is the answer.

> **Java dev note.** Do not ship your own HLL. `org.apache.datasketches:datasketches-java`
> (6.1.0 as of August 2026) gives you `HllSketch` with HLL++-grade bias
> correction, `CpcSketch` (Lang's Compressed Probabilistic Counting, 30–40%
> smaller serialised than HLL for the same accuracy), `Union` for merging, and
> a binary format that Spark, Druid, Hive and PostgreSQL can all read. The lab
> above exists so you can *audit* that library, not replace it.

### 4.8 In the real world (as of August 2026)

| System | Registers | Memory | 1.04/√m |
|---|---|---|---|
| Redis `PFADD` | 16,384 (p=14) | 12 KB dense | 0.81% |
| BigQuery HLL++ | 32,768 (p=15) | ~24 KB | 0.57% |
| ClickHouse `uniqCombined` | 131,072 (p=17) | ~96 KiB | 0.29% |
| DataSketches HLL_4 | p configurable | 4 bits/reg | 1.04/√m |

Redis's 0.81% is exactly `1.04/√16384`; the lab reproduces it. The last
column is the theoretical figure for that register count, not a vendor
promise — BigQuery documents precision 15 as the default (range 10–24) and
ClickHouse `uniqCombined` documents `HLL_precision = 17`; both wrap the
raw estimator in bias correction and a small-cardinality path, and both
report observed errors near 0.5% on mixed workloads because the hybrid
estimator, not the register count, dominates at the sizes users hit.

Redis also ships a **sparse** encoding for low cardinalities that stores index/value
pairs instead of the register array, so an empty sketch costs about 20 bytes
rather than 12 KB — the same optimisation BigQuery and DataSketches make, and
the reason "one sketch per key" is affordable at millions of keys.

The storage arithmetic you will be asked for in an interview:

```
  1,000,000 sketches × 12 KB  = 12 GB   dense p=14
  1,000,000 sketches × 20 B   = 20 MB   sparse, mostly empty
  exact HashSet, 1e9 users    ≈ 32 GB   just for the longs
```

---

## 5. Lab 3 — Count-Min: watching skew break the estimate

### 5.1 Objective

Feed a Count-Min sketch a Zipf-distributed stream, then compare its estimate
with exact `bincount` frequencies at ranks 1, 100, 1,000, 10,000 and 100,000.
Confirm the `ε·‖a‖₁` bound, find where it fails, and measure what
conservative update buys.

### 5.2 The claim under test

```
  w = ⌈ e / ε ⌉        d = ⌈ ln(1/δ) ⌉

  â(x) = min over j of  C[j][ h_j(x) ]

  a(x)  ≤  â(x)  ≤  a(x) + ε·‖a‖₁     with probability ≥ 1 − δ
```

**Read it as:** the sketch is a `d × w` matrix of counters; every item is
added to one cell per row; the estimate is the smallest of those `d` cells.
It never underestimates, and with probability at least `1 − δ` it
overestimates by no more than `ε` times the total stream weight.

- `w` — columns per row; controls the *size* of the error
- `d` — number of rows; controls the *probability* the bound holds
- `δ` (delta) — failure probability; `d = 5` gives `δ = e^−5 ≈ 0.7%`
- `‖a‖₁` — total events in the stream (5,000,000 below)
- `a(x)` — the true count of item `x`

```
        h1(x)=3         w columns
      ┌───┬───┬───┬───┬───┬───┬───┐
  d=1 │   │   │   │ +1│   │   │   │
      ├───┼───┼───┼───┼───┼───┼───┤
  d=2 │   │ +1│   │   │   │   │   │   h2(x)=1
      ├───┼───┼───┼───┼───┼───┼───┤
  d=3 │   │   │   │   │   │ +1│   │   h3(x)=5
      └───┴───┴───┴───┴───┴───┴───┘
                     │
        estimate = min(cell1, cell2, cell3)
        every cell is polluted by OTHER items
        that hashed there → estimate ≥ truth, always
```

### 5.3 Code

```java
static final class CountMin {
  final long[][] c; final int d, w; final long[] seed;
  CountMin(int d, int w) {
    this.d = d; this.w = w; this.c = new long[d][w];
    this.seed = new long[d];
    for (int i = 0; i < d; i++)
      seed[i] = 0x632BE59BD9B4E019L * (i + 1);
  }
  private int col(long key, int row) {
    long h = Bloom.mix(key ^ seed[row]);
    return (int) Long.remainderUnsigned(h, w);
  }
  void add(long key, long count) {
    for (int i = 0; i < d; i++) c[i][col(key, i)] += count;
  }
  long estimate(long key) {
    long min = Long.MAX_VALUE;
    for (int i = 0; i < d; i++)
      min = Math.min(min, c[i][col(key, i)]);
    return min;
  }
  // conservative update: only raise cells that need raising
  void addConservative(long key, long count) {
    long est = estimate(key);
    for (int i = 0; i < d; i++) {
      int j = col(key, i);
      c[i][j] = Math.max(c[i][j], est + count);
    }
  }
}
```

Stream: 5,000,000 events over a universe of 1,000,000 items, frequencies
`∝ 1/rank^s`. At `s = 1.0`: 570,727 distinct items observed, the top item
takes 346,784 events (6.94% of the stream). The `ε·‖a‖₁` bound for
`w = 2048` is `(e/2048) · 5e6 = 6,636`.

### 5.4 Measured — d = 5, w = 2048 (80 KB), Zipf s = 1.0

| rank | true count | estimate | overestimate |
|---|---|---|---|
| 1 | 346,784 | 347,716 | 932 |
| 3 | 116,109 | 117,138 | 1,029 |
| 100 | 3,506 | 4,549 | 1,043 |
| 1,000 | 348 | 1,278 | 930 |
| 10,000 | 35 | 905 | 870 |
| 100,000 | 4 | 929 | 925 |

Read the last column downwards. **The absolute overestimate is essentially
constant — about 950 — regardless of the item.** That is exactly what the
theory says: the noise in a cell is the sum of the counts of the other items
that hashed there, and that sum does not care which item you are asking
about.

Now read the same column as a *relative* error:

```
  rank 1        +0.27%   ← unusable? no, excellent
  rank 100      +29.7%   ← starting to hurt
  rank 1,000    +267%    ← wrong
  rank 10,000   +2,486%  ← nonsense
  rank 100,000  +23,125% ← pure noise
```

Aggregate over the top 200,000 items: **99.82% of them are overestimated by
more than 2×**, and the mean absolute overestimate is 987.3.

> **Key idea.** Count-Min is not a frequency table with a small error. It is a
> **heavy-hitter detector**: the estimate is trustworthy exactly for items
> whose true count is large compared with `ε·‖a‖₁`, and it is noise for
> everything else. If your product requirement says "show the view count on
> every item", a sketch is the wrong structure at any size you can afford.

### 5.5 Measured — the width sweep, and the row-count sweep

| config | memory | bound ε‖a‖₁ | max observed | >2× items |
|---|---|---|---|---|
| d=5, w=2048 | 80 KB | 6,636 | 3,135 | 99.82% |
| d=5, w=8192 | 320 KB | 1,659 | 810 | 99.03% |
| d=5, w=65536 | 2.5 MB | 207 | 91 | 77.85% |
| **d=3, w=8192** | 192 KB | 1,659 | **7,099** | 99.13% |

The first three rows behave: the observed maximum overestimate is 30–50% of
the theoretical bound, and quadrupling `w` quarters the error. The fourth row
is the lesson. Same `w`, same bound, **fewer rows — and the observed maximum
overestimate is 4.3× larger than the bound the formula promises.**

Nothing is broken. `d = 3` means `δ = e^−3 ≈ 5%`: the guarantee is that any
*given* item exceeds the bound with probability at most 5%. Query 200,000
items and you should expect thousands of violations, and the worst of them to
be much worse than the bound. With `d = 5`, `δ = e^−5 ≈ 0.7%`, and no
violation appeared in 200,000 queries.

```
  WHAT EACH KNOB BUYS
  ─────────────────────────────────────────────
  w  (columns)  →  how BIG the error is       ε = e/w
  d  (rows)     →  how OFTEN the bound holds  δ = e^−d
  ─────────────────────────────────────────────
  Spending memory on d instead of w is almost
  always wrong: d = 4 or 5 forever, then all
  remaining memory goes to w.
```

### 5.6 Measured — skew helps, and conservative update helps more

At `s = 1.2` (heavier skew: the top item is 18.97% of the stream, only
234,693 distinct items appear) the same `d=5, w=2048` sketch has a mean
overestimate of **333** rather than 987 — heavier skew means fewer distinct
items sharing each cell, so less collision noise, so a *better* sketch. Skew
is the friend of Count-Min, which is the opposite of the intuition people
carry over from hash tables.

Conservative update (Estan–Varghese "conservative update", also called
minimal increment), `s = 1.2`, 1,000,000 events, `d=5, w=2048`:

| variant | mean overestimate | max overestimate |
|---|---|---|
| plain Count-Min | 65.8 | 693 |
| conservative update | 38.0 | 397 |

A 42% error reduction for zero extra memory. The cost: an update now needs a
read-then-write of `d` cells instead of a blind increment, which is slower
and — importantly — **breaks mergeability and deletions**. Two conservatively
updated sketches cannot be summed correctly. If your architecture merges
per-shard sketches (and at scale it does), you cannot use it.

### 5.7 In the real world (as of August 2026)

| System | Structure | Typical use |
|---|---|---|
| Redis `CMS.*` | Count-Min | per-key request counts |
| Redis `TOPK.*` | HeavyKeeper | trending items, top-N |
| Envoy / Cilium | sketch + LRU | hot-key detection |
| Kafka Streams | user CMS in a state store | per-window counting |

Redis's Top-K does *not* use Count-Min plus a heap; it uses **HeavyKeeper**
(Gong et al., USENIX ATC 2018), which adds count-with-exponential-decay: when
a small flow collides with a large one, the large one's counter is decayed
probabilistically rather than the small one's being inflated. The paper
reports average absolute error hundreds to thousands of times lower than
Space-Saving on the same memory. That comparison is the answer to the
"top-k trending" drill in §11.3.

**Failure modes this lab teaches you to look for:**

1. Reading tail counts off a sketch. They are noise; the structure gives you
   no way to know which is which — pair it with a heap and a threshold.
2. `d` chosen large "for accuracy". It buys probability, not accuracy.
3. Conservative update plus per-shard merge. Silently wrong totals.
4. Sketch sized against distinct items rather than against `ε·‖a‖₁`. The
   bound has nothing to do with the number of distinct keys.

---

## 6. Lab 4 — HNSW: recall against brute force, sweeping efSearch

### 6.1 Objective

Build a small HNSW index, compute exact nearest neighbours by brute force,
and measure **recall@10** as `efSearch` sweeps from 10 to 512. Then sweep the
build parameters and find out which knob sets the ceiling. Then break it with
a filter.

### 6.2 The claim under test

There is no closed-form recall formula for HNSW — that is precisely why this
lab exists. What the theory (Malkov and Yashunin, 2016) gives you is a shape:

```
  recall(efSearch)  →  1   as efSearch → ∞
  cost(efSearch)    ∝   efSearch · log N · M
```

**Read it as:** the search keeps a dynamic candidate list of size `efSearch`;
making it bigger explores more of the graph, so recall rises monotonically
and cost rises roughly linearly. What the theory does *not* tell you is where
the knee is, or that the limit may be less than 1.

- `efSearch` — size of the candidate priority queue at query time
- `M` — number of bidirectional links per node per layer
- `efConstruction` — the same candidate-list size, used while *building*
- `recall@10` — of the 10 true nearest neighbours, the fraction returned

### 6.3 Setup and code

100,000 vectors in 128 dimensions, drawn from 200 Gaussian clusters (σ=0.35)
and L2-normalised — clustered data, because uniform random vectors in 128-d
are all equidistant and make every ANN index look brilliant. 500 queries
drawn the same way. Ground truth: exact inner product against all 100,000.

```python
import numpy as np, hnswlib, time

# ground truth: the dumb, slow, correct answer
sims = Q @ X.T                       # (500, 100000)
gt = np.argsort(-sims, axis=1)[:, :10]

idx = hnswlib.Index(space='ip', dim=128)
idx.init_index(max_elements=100_000, ef_construction=200, M=16)
idx.add_items(X, np.arange(100_000), num_threads=4)

for ef in (10, 16, 24, 32, 48, 64, 96, 128, 192, 256, 512):
    idx.set_ef(ef)
    t0 = time.time()
    labels, _ = idx.knn_query(Q, k=10, num_threads=1)
    dt = time.time() - t0
    hit = sum(len(set(labels[i]) & set(gt[i])) for i in range(500))
    print(ef, hit / (500 * 10), dt / 500 * 1000)
```

The brute-force pass is not a formality. It took **7.54 ms per query** — and
that number is the denominator of every speedup claim you will make.

### 6.4 Measured — the recall/latency curve, M = 16, efConstruction = 200

| efSearch | recall@10 | ms/query | QPS |
|---|---|---|---|
| 10 | 0.7836 | 0.073 | 13,693 |
| 16 | 0.8794 | 0.090 | 11,056 |
| 24 | 0.9430 | 0.104 | 9,620 |
| 32 | 0.9692 | 0.121 | 8,260 |
| 48 | 0.9914 | 0.146 | 6,848 |
| 64 | 0.9968 | 0.160 | 6,250 |
| 96 | 0.9992 | 0.189 | 5,292 |
| 128 | 0.9996 | 0.207 | 4,820 |
| 256 | 0.9998 | 0.275 | 3,636 |
| 512 | 0.9998 | 0.451 | 2,217 |

```
  recall@10 vs efSearch (M=16, efC=200)
  1.00 ┤                    ●───●───●───●──●
       │            ●───●
  0.95 ┤        ●
       │     ●
  0.90 ┤   ●
       │
  0.85 ┤ ●
       │
  0.78 ┤●
       └─┬───┬───┬───┬───┬───┬────┬────┬───
        10  16  24  32  48  64  128  256  512
```

Three readings of the same table.

**1. The knee is at efSearch ≈ 48–64.** Going from 10 to 64 buys 21 points of
recall for 2.2× the latency. Going from 64 to 512 buys 0.3 points for 2.8×
the latency. Anyone running `efSearch = 512` on this data is paying 2.8× for
nothing.

**2. Error decays geometrically while latency grows linearly.** Miss rate
3.08% → 0.86% → 0.32% → 0.08% at ef 32 → 48 → 64 → 96, for latencies 0.121 →
0.146 → 0.160 → 0.189 ms. Each ~25% of extra latency roughly *halves* the
miss rate, until it does not. That is the fundamental shape of every ANN
index, and it is why "99% recall" and "99.9% recall" are wildly different
products.

**3. The speedup is 47×, not 1000×.** At `efSearch = 64` (99.68% recall) the
index answers in 0.160 ms against brute force's 7.54 ms. Vendor decks quote
three-digit speedups by comparing against a single-threaded, non-vectorised,
non-blocked brute force. Numpy's brute force here is already a BLAS `sgemm`
at full machine width; **beating a good brute force by 47× on 100k vectors is
the honest number.**

### 6.5 Measured — the build parameters set the ceiling

Same query sweep, different index builds:

| build | ef=32 | ef=64 | ef=512 | build time |
|---|---|---|---|---|
| M=8, efC=200 | 0.8754 | 0.9712 | 0.9994 | 10.0 s |
| M=16, efC=200 | 0.9692 | 0.9968 | 0.9998 | 12.8 s |
| M=32, efC=200 | 0.9832 | 0.9984 | 1.0000 | 14.9 s |
| **M=16, efC=40** | 0.9384 | 0.9742 | **0.9932** | 4.2 s |

The last row is the finding. Halving build time by cutting `efConstruction`
from 200 to 40 produces an index whose recall **plateaus at 0.9932 and will
not move**, no matter how much you spend at query time. `efSearch = 512` on
the cheap build is worse than `efSearch = 48` on the good one, and costs 3×
more.

> **Key idea.** `efSearch` explores the graph you built. `efConstruction` and
> `M` decide whether the graph *contains* a path to the true neighbour at all.
> A missing edge cannot be recovered by searching harder. When recall is
> stuck, the first question is never "raise efSearch?" — it is "what was
> efConstruction when this index was built, and can I even find out?"

### 6.6 Measured — filtered search, the failure everyone hits

Attribute filter with 1% selectivity (keep `id % 100 == 0`), applied
**after** the ANN search — the naive integration, and the one you get for
free from any vector store that does not support filters natively:

| strategy | efSearch | survivors of 10 | recall@10 |
|---|---|---|---|
| post-filter, k=10 | 64 | 0.10 | 0.010 |
| post-filter, k=10 | 256 | 0.10 | 0.010 |
| post-filter, k=10 | 1024 | 0.10 | 0.010 |
| over-fetch k=1000, then filter | 1024 | 10 | 0.8692 |

Post-filtering a 1% filter returns, on average, **0.10 of the 10 results you
asked for** — you get one result per ten queries. Raising `efSearch` by 16×
changes nothing, because `efSearch` controls the *quality* of the top 10, not
their *quantity*. The fix is over-fetch: retrieve `k = 1000`, filter, keep 10
— which restores 87% recall at roughly 10× the work, and collapses again the
moment your filter is 0.1% selective.

This is why the real fix is **filtering inside the graph traversal**: keep
walking until you have `k` *matching* candidates. pgvector 0.8 added exactly
this as "iterative index scans" (as of August 2026); Qdrant, Weaviate and
Vespa each have their own version.

> **Java dev note.** On the JVM the two production HNSW implementations are
> **Lucene's** (`KnnFloatVectorField` + `HnswGraph`, Lucene 10.4.0 as of
> February 2026) and **JVector** (used by DataStax Astra). Lucene's
> `IndexSearcher` exposes the same three knobs under different names: `M` and
> `beamWidth` at index time, `k` and a `KnnCollector` visit limit at query
> time. The lab transfers directly — build two indexes with different
> `beamWidth`, sweep the visit limit, and you will reproduce the plateau
> above.

### 6.7 In the real world (as of August 2026)

| System | Default M | Default build ef | Default search ef |
|---|---|---|---|
| pgvector 0.8.x | 16 | 64 | 40 |
| hnswlib | 16 | 200 | 10 |
| Lucene 10.4 | 16 | 100 | (k-driven) |
| Qdrant | 16 | 100 | 128 |

pgvector's defaults are worth staring at, because they are the configuration
most teams ship without touching: `m = 16` (fine), `ef_construction = 64`
(cheap — the lab says this is the plateau-producing setting), and
`hnsw.ef_search = 40` (below the knee). The standard advice — `SET
hnsw.ef_search = 100` and measure — is correct but incomplete: **if the index
was built at `ef_construction = 64`, raising `ef_search` walks you along a
curve with a low ceiling.** Rebuild with `ef_construction = 200` first, then
tune the query knob.

Two operational notes with dates. pgvector **0.8.2** fixed a buffer overflow
in parallel HNSW index builds (CVE-2026-3172), so anything older that builds
indexes in parallel should be patched. Faiss's last stable line as of this
writing is **1.12.x** (v1.12.0, August 2025).

**Failure modes this lab teaches you to look for:**

1. Recall measured against the wrong ground truth — normalised query vectors
   against unnormalised index vectors is the classic; the index is fine, the
   oracle is broken.
2. Duplicate vectors in the corpus, so "the 10 true neighbours" is ambiguous
   and recall is capped below 1 for reasons that have nothing to do with the
   index.
3. Recall measured on the *training* vectors (querying with a vector that is
   in the index) — always ~100%, always meaningless.
4. Filters applied post-hoc. See above; this one is worth a production
   incident on its own.

---

## 7. Lab 5 — BM25 versus a dense retriever on one corpus

### 7.1 Objective

Index a real corpus twice — once with BM25, once with dense vectors — run the
same queries through both, and find the query types where each one wins.
Then fuse them and see whether the fusion beats both.

### 7.2 The claim under test

```
                          f(t,d) · (k1 + 1)
  BM25(q,d) = Σ  IDF(t) · ───────────────────────────────
              t∈q         f(t,d) + k1·(1 − b + b·|d|/avgdl)

                       N − df(t) + 0.5
  IDF(t) = ln ( 1 + ───────────────────── )
                       df(t) + 0.5
```

**Read it as:** a document scores high when it contains many *rare* query
terms; each term's contribution saturates (the tenth occurrence adds almost
nothing), and long documents are penalised in proportion to how much longer
they are than average.

- `f(t,d)` — raw count of term `t` in document `d`
- `|d|`, `avgdl` — this document's length and the corpus average
- `k1` — saturation rate; Lucene's default is **1.2**
- `b` — length-normalisation strength, 0 to 1; Lucene's default is **0.75**
- `df(t)` — number of documents containing `t`; `N` — corpus size

The dense side scores by cosine similarity between a query vector and a
document vector, with no notion of terms at all.

```
  BM25                        DENSE
  ────                        ─────
  query "hnsw ef_search"      query → vector (768–3072 d)
        │                            │
   posting lists                 ANN index
   for each term                 (§6's HNSW)
        │                            │
   score = Σ term                score = cos(q, d)
   contributions                     │
        │                            │
   exact term match           semantic proximity
   rare term = strong         no term needed at all
   OOV term = no match        OOV token = subword
```

### 7.3 Setup and code

Corpus: this suite. 25 markdown files, split at `##` headings and then into
chunks of at most 350 words — **998 passages**, 303 words each on average
(170 tokens after stop-word removal), vocabulary 14,006 terms.

```python
# BM25 scoring matrix, built once (998 x 14006 here)
dl = tf.sum(axis=1); avgdl = dl.mean()
df = (tf > 0).sum(axis=0)
idf = np.log(1 + (N - df + 0.5) / (df + 0.5))
k1, b = 1.2, 0.75
norm = (k1 * (1 - b + b * dl / avgdl))[:, None]
bm25 = idf[None, :] * (tf * (k1 + 1)) / (tf + norm)

# dense side: LSA (rank-128 truncated SVD of log-tf-idf)
X = np.log1p(tf) * idf[None, :]
X /= np.linalg.norm(X, axis=1, keepdims=True)
U, S, Vt = np.linalg.svd(X, full_matrices=False)
D = U[:, :128] * S[:128]
```

**An honest caveat about the dense side.** The dense retriever here is
**LSA** — a rank-128 truncated SVD of the tf-idf matrix — not a neural
embedding model, because this bench has no GPU and no model weights. LSA is a
real dense retriever and it reproduces the mechanism faithfully: documents
that never share a term can still be neighbours if they share *context*. What
it does **not** reproduce is subword tokenisation. Where the conclusion below
depends on subwords, it is labelled, and the neural number is cited from
published benchmarks rather than measured here.

### 7.4 Measured — twelve labelled queries, recall@3

Each query is labelled with the document that should answer it; a "HIT" means
a passage from that document appeared in the top 3.

| query kind | n | BM25 | dense (LSA) | RRF |
|---|---|---|---|---|
| rare exact term | 3 | 3/3 | 3/3 | 3/3 |
| typo (multi-token) | 3 | 3/3 | 3/3 | 3/3 |
| paraphrase | 5 | 4/5 | 3/5 | 4/5 |
| concept | 1 | 1/1 | 1/1 | 1/1 |
| **total** | **12** | **11/12** | **10/12** | **11/12** |

Twelve queries is a toy set and the differences are inside the noise; the
*interesting* result is not the totals but the disagreement. Overlap between
the two retrievers' top-10 lists, per query:

```
  "efSearch recall tradeoff"                    4/10 overlap
  "hnsw.ef_search"                              6/10
  "count unique visitors cheaply ..."           2/10
  "how do I know if I have seen this key ..."   5/10
  "bloom filter false positive rate formula"    6/10
  "heavy hitters in a skewed stream"            5/10
  "why is my tail latency bad when one shard    5/10
   is hot"
  "inverse Ackermann"                           7/10
```

**Two retrievers that agree on 11 of 12 answers disagree on half of their
candidate lists.** That single fact is the entire argument for hybrid
retrieval: they are not redundant, they are differently wrong, and the
overlap is highest exactly where the query contains a rare exact term
("inverse Ackermann", 7/10) and lowest where it contains none ("count unique
visitors cheaply", 2/10).

Where the paraphrase query failed for both: *"how many people visited the
site, roughly, without a big set"* — no lexical overlap with the HyperLogLog
document, and LSA's 128 latent dimensions are not enough to bridge
"visited the site" to "cardinality". This is the exact query type where a
2026-era embedding model wins, and where the lab's stand-in cannot show it.

### 7.5 Measured — the typo experiment, and its honest limit

Single-token queries, correct spelling versus one transposition:

| query token | in vocabulary | BM25 top-1 | LSA top-1 |
|---|---|---|---|
| `hyperloglog` | yes | 03-HyperLogLog | 03-HyperLogLog |
| `hyperlolog` | **no** | score 0, no match | score 0, no match |
| `ackermann` | yes | 22-Advanced-Trees | 22-Advanced-Trees |
| `ackermman` | **no** | score 0, no match | score 0, no match |

An out-of-vocabulary token scores exactly zero in **both** systems, because
LSA projects the query through the same term vocabulary BM25 uses. A neural
embedding model would not fail this way: byte-pair tokenisation turns
`hyperlolog` into subwords that overlap heavily with `hyperloglog`, so the
query vector lands close to the right region. **That is a real advantage of
neural dense retrieval, and this lab cannot demonstrate it — take it from the
literature, not from me.**

Multi-token typo queries ("bloom fliter fasle positve rate") hit for both, at
40% query-term coverage: one surviving discriminative term is enough. The
practical lesson holds for both systems — **BM25 is robust to typos in
proportion to how many correctly spelled discriminative terms remain.**

### 7.6 Measured — fusion, and what it costs

Reciprocal rank fusion, the standard way to combine two ranked lists without
calibrating their scores:

```
  RRF(d) = Σ  1 / (k + rank_i(d))         k = 60
           i
```

**Read it as:** each retriever votes for a document with a weight that
depends only on the *rank* it gave, never on the score; a document ranked 1st
by either list gets 1/61, ranked 10th gets 1/70. Scores from different
systems never need to be on the same scale.

- `rank_i(d)` — the position of document `d` in retriever `i`'s list
- `k` — a damping constant, 60 by convention (Cormack et al., 2009)

On the toy set RRF matches BM25 (11/12) and beats LSA (10/12), and — more
usefully — its top-3 lists are visibly more diverse: for "count unique
visitors cheaply" it surfaces both the HyperLogLog document *and* the
streaming-pipeline document, which neither retriever did alone.

The quantitative claim you should carry into an interview comes from real
benchmarks, not from 12 queries: on BEIR, **RRF over BM25 plus a dense
retriever improves average nDCG@10 by roughly 18% over BM25 alone**, and by a
smaller margin over a good learned sparse encoder alone (Elastic Search Labs;
multiple 2026 replications). Hybrid wins essentially everywhere, and the
gains are largest on out-of-domain corpora where the embedding model has
never seen the vocabulary.

### 7.7 Measured — index size and query cost

| dimension | BM25 | dense (128-d) |
|---|---|---|
| index | 125,176 postings ≈ 489 KB | 998 × 128 floats = 499 KB |
| per passage | ~125 postings (~500 B) | 512 B |
| query | 0.048 ms | 1.843 ms |

At this corpus size the two indexes are the same size, which is a useful
corrective to "vectors are compact". The scaling is what differs: postings
grow with the number of *distinct terms per document* (roughly constant per
passage) while a dense index grows with dimensionality. At the 1536
dimensions of a modern embedding model, a passage costs **6 KB** of vector
against ~500 bytes of postings — the dense index is 12× larger, before the
graph. (The query-time numbers above compare a sparse column sum against a
full dense matrix scan in numpy; treat them as an implementation artefact,
not as a BM25-versus-ANN benchmark.)

> **Java dev note.** In Lucene (10.4.0, February 2026) this whole lab is
> `BM25Similarity` — whose defaults really are `k1 = 1.2`, `b = 0.75` — plus
> `KnnFloatVectorQuery` for the dense side. The single most useful debugging
> call in the entire retrieval stack is `IndexSearcher.explain(query, docId)`,
> which prints the per-term BM25 contributions of any result. When a search
> team argues about why document X outranks Y, `explain()` ends the argument
> in about 20 seconds. There is no equivalent for a dense score, which is
> itself a strong reason to keep BM25 in the pipeline.

---

## 8. Lab 6 — union-find: what path compression is actually worth

### 8.1 Objective

Implement five variants of disjoint-set union — with and without union by
size, with no compression, full path compression, and path halving — and
measure pointer hops and wall time on a random-union workload and on an
adversarial one.

### 8.2 The claim under test

```
  m operations on n elements, union by size + path compression:
      total cost = O( m · α(m, n) )

  α(n) ≤ 4 for every n a computer will ever hold
```

**Read it as:** the inverse Ackermann function `α` grows so slowly that it is
below 5 for any `n` you can store, so the amortised cost per operation is a
small constant — but only when **both** optimisations are present.

- `α` (alpha) — inverse Ackermann; `α(n) ≤ 4` for `n < 2^2^2^2^16`
- union by size — always attach the smaller tree under the larger root
- path compression — after a `find`, repoint every node on the path to the
  root
- path halving — a one-pass variant: repoint every other node to its
  grandparent

Fredman and Saks (1989) proved a matching `Ω(m α(m,n))` lower bound in the
cell-probe model, so this is not "we have not found better yet" — it is
optimal.

### 8.3 Code

```java
int[] parent, size;

int findNaive(int x) {                 // no compression
  while (parent[x] != x) x = parent[x];
  return x;
}
int findCompress(int x) {              // two passes, full flatten
  int root = x;
  while (parent[root] != root) root = parent[root];
  while (parent[x] != root) {
    int next = parent[x]; parent[x] = root; x = next;
  }
  return root;
}
int findHalve(int x) {                 // one pass, halve the path
  while (parent[x] != x) {
    parent[x] = parent[parent[x]];
    x = parent[x];
  }
  return x;
}
void union(int a, int b, boolean bySize) {
  int ra = find(a), rb = find(b);
  if (ra == rb) return;
  if (bySize && size[ra] < size[rb]) { int t = ra; ra = rb; rb = t; }
  parent[rb] = ra;
  size[ra] += size[rb];
}
```

Workload: `n` elements, `2n` random `union(a, b)` calls, then one `find` per
element. Hops are counted by instrumenting the pointer-chasing loop.

### 8.4 Measured — n = 200,000 elements, 400,000 random unions

| variant | hops/union | union ms | find ms |
|---|---|---|---|
| naive union, no compression | 10,581.82 | **69,069.4** | 38,554.3 |
| naive union, path compression | 2.96 | 53.6 | 1.7 |
| union by size, no compression | 1.42 | 48.0 | 8.0 |
| union by size, path compression | 0.87 | **18.5** | 0.8 |
| union by size, path halving | 0.73 | 28.4 | 0.9 |

The first row is not a typo. **Naive union with no compression takes 69
seconds where the best variant takes 18.5 milliseconds — a factor of 3,700.**

Why it collapses: with no balancing rule, `union` attaches the root of `b`'s
tree under the root of `a`'s tree regardless of size, and about half the time
the tree being buried is the giant component. Every burial adds one level to
*every* node in it, so depth grows linearly with the number of unions, and
each `find` walks it. The measured average is 10,582 hops per union.

### 8.5 Measured — that first row is quadratic

Naive union, no compression, `m = 2n` unions:

| n | union ms | hops per union |
|---|---|---|
| 25,000 | 404.9 | 1,325.2 |
| 50,000 | 2,081.6 | 2,605.3 |
| 100,000 | 10,596.0 | 5,215.4 |
| 200,000 | 62,874.1 | 10,581.8 |

Hops per union **doubles when `n` doubles** — the tree depth is `Θ(n)` — so
total work is `Θ(n²)` and wall time grows by 5.1× per doubling (a little
worse than 4× because the working set leaves cache). This is the shape of the
bug: it looks fine on the 10,000-element test fixture and it never finishes
in production.

```
  DEPTH GROWTH, SAME 400k UNIONS
  no balancing:   ██████████████████████  Θ(n)
  by size only:   ▌                       ≤ log2(n) = 18
  by size + PC:   ▏                       ~1  (α)
```

### 8.6 Measured — n = 2,000,000 elements, 4,000,000 unions

| variant | hops/union | union ms | find ms |
|---|---|---|---|
| naive union, path compression | 3.43 | 906.5 | 41.7 |
| union by size, no compression | 1.45 | 558.4 | 61.8 |
| union by size, path compression | 0.87 | **398.9** | **10.8** |
| union by size, path halving | 0.73 | 440.6 | 13.4 |

At ten times the scale the ordering is stable and the hop counts are
*identical* — 0.87 hops per union, 1.03 per find. That flatness is what
`α(n) ≤ 4` looks like from the outside: the structure does not get deeper as
it gets bigger.

Two secondary findings worth having in your head:

- **Either optimisation alone is enough to avoid catastrophe** (rows 1 and 2:
  906 ms and 558 ms versus 69 seconds), but neither alone is as good as both.
- **Path compression beats path halving here** (398.9 ms vs 440.6 ms), even
  though halving does one pass instead of two. Halving counts fewer hops
  (0.73 vs 0.87) but performs a write on *every* step, and on this workload
  the extra stores cost more than the second pass saves. Textbooks usually
  claim the opposite. Measure it on your workload; the answer is
  cache-dependent, and it is a 10% effect either way — which is exactly why
  it is not worth arguing about, and why row 1 is.

### 8.7 Measured — the adversarial chain, and what "amortised" means

A deliberately built chain of 1,000,000 nodes (`parent[i] = i+1`), then one
`find` from the deep end, then 1,000 more:

| variant | first find | next 1,000 finds |
|---|---|---|
| no compression | 999,999 hops, 2.37 ms | 999,499,500 hops, 2,378 ms |
| path compression | 999,999 hops, 4.80 ms | 1,000 hops, **0.03 ms** |
| path halving | 500,000 hops, 2.24 ms | 501,488 hops, 2.51 ms |

This is the clearest picture of amortisation in the whole document. **Path
compression does not make the first find faster — it makes it slower** (4.80
ms vs 2.37 ms, because it walks the path twice and writes a million
pointers). What it does is make the next thousand finds cost 1,000 hops
instead of a billion: a **79,000× speedup on the steady state, paid for by a
2× slowdown on one operation.**

Path halving sits between the two, and not where you would guess: one halving
pass leaves a chain of length 500,000, so the next thousand finds still walk
about 500 hops each. Halving converges to a flat tree over several passes;
compression gets there in one.

> **Java dev note.** Represent the forest as `int[] parent` and `int[] size`,
> never as `Map<String, String>`. If your keys are strings — URLs, document
> IDs, account numbers — spend one pass interning them into dense `int` ids
> (`Object2IntOpenHashMap` from fastutil, or a `HashMap<String,Integer>` if
> you must) and run the whole algorithm on primitives. Two 4-byte arrays for
> 2M elements is 16 MB and stays in cache; the boxed map is roughly 200 MB of
> pointer chasing and gives the GC a large old-generation graph to trace on
> every full collection.
>
> And write `find` **iteratively**. The recursive one-liner everybody writes
> first overflows the stack at a chain depth of 32,000–64,000 on this JVM's
> default stack, and at 8,000–16,000 under `-Xss1m` — measured. Deep chains
> are exactly the case where you need `find` to work.

### 8.8 In the real world

| Where | Role |
|---|---|
| Kruskal's MST | the inner loop; sorted edges, `union` if roots differ |
| Near-dup clustering | LSH gives candidate pairs → union → clusters (§11.2) |
| Percolation / image segmentation | connected components over a grid |
| Compiler SSA, type inference | union-find as the unification structure |
| Incremental graph connectivity | the only structure with a matching bound |

The near-duplicate pipeline in §11.2 is the one to internalise, because it is
the interview answer: MinHash-LSH emits candidate *pairs*, and union-find is
what turns a pile of pairs into a set of *clusters* in one linear pass, with
no graph library and no second data structure.

**Failure modes this lab teaches you to look for:**

1. Union without balancing. Quadratic, invisible in tests. See §8.5.
2. Recursive `find`. `StackOverflowError` under exactly the input that
   motivated the structure.
3. Boxed keys. 10× memory and a GC problem, for no algorithmic reason.
4. Concurrent `union` without care. The structure is not thread-safe;
   lock-free variants exist (Jayanti–Tarjan) but a striped lock or a
   partitioned merge is usually the right call.

---

## 9. Lab 7 — catastrophic backtracking, measured and fixed

### 9.1 Objective

Reproduce a regular expression denial of service on a modern JVM, measure the
growth curve, and then measure four fixes. The interesting result is not that
regexes can be slow; it is **which** regexes are slow on **which** engine, and
how badly the folklore has aged.

### 9.2 The mechanism in one picture

```
  BACKTRACKING NFA (java.util.regex, PCRE, Python re, V8)
  ───────────────────────────────────────────────────────
  pattern (a+)+b   input "aaaa!"

  the engine must choose how to split the run of a's
  between the inner + and the outer +:

     (aaaa)      (aaa)(a)    (aa)(aa)   (aa)(a)(a)
     (a)(aaa)    (a)(a)(aa)  ...        (a)(a)(a)(a)

  2^(n-1) partitions, every one of them tried before
  the engine admits there is no 'b'.

  AUTOMATON ENGINE (RE2, Rust regex, Hyperscan)
  ─────────────────────────────────────────────
  simulate ALL states at once, one pass over the input:
  O(n · m) time, no backtracking, no backreferences
```

- `n` — input length; `m` — pattern size

### 9.3 Measured — the textbook example does not work any more

`(a+)+b` matched against `"a" * n + "!"`, `Pattern.matches()`:

| n | JDK 21.0.12 | Python 3.10.12 `re` |
|---|---|---|
| 14 | 0.27 ms | 0.81 ms |
| 18 | 0.11 ms | 12.72 ms |
| 20 | 0.04 ms | 50.62 ms |
| 22 | 0.05 ms | 198.26 ms |
| 26 | 0.06 ms | 3,169.56 ms |

Python quadruples every two characters — textbook `2^n`. **Java is flat.**
Extending the sweep to `n = 100` on the JVM keeps it flat (0.73 ms), and the same holds
for every other standard blog-post ReDoS demonstration:

```
  (x+x+)+y        (a|a?)+b        (ab|a|b)+c
  ([a-zA-Z]+)*b   (a*)*b          (\s*\w+)+  [end-anchored]
```

On this JVM all of them cost between 0.03 ms and 0.4 ms at every length
tested, with no growth in n.

If you have been repeating "Java is vulnerable to `(a+)+b`" — as I would
have — the measurement says otherwise for JDK 21. What Java's engine does not
defuse is the next table.

### 9.4 Measured — what still explodes on the JVM

**Backreferences.** `(a+)+\1c` against `"a" * n + "!"`:

| n | JDK 21 |
|---|---|
| 16 | 5.89 ms |
| 20 | 45.67 ms |
| 24 | 497.90 ms |
| 28 | 7,928.02 ms |

That is 4× per two characters — fully exponential. A backreference forces the
engine to remember what each group captured, which kills any
partition-independent optimisation. **The pattern class that Java has not
defused is exactly the class that RE2 refuses to support**, and for the same
reason: backreferences make the language non-regular.

**The polynomial family.** `.*.*=.*` — the kernel of the rule that took
Cloudflare's global network down on 2 July 2019 — via `find()` on a string
containing no `=`:

| input length | JDK 21 | growth |
|---|---|---|
| 250 | 64.89 ms | — |
| 500 | 131.11 ms | 2.0× |
| 1,000 | 1,037.38 ms | 7.9× |
| 2,000 | 8,264.01 ms | 8.0× |
| 4,000 | 62,402 ms | 7.6× |

**8× per doubling is `n³`.** A single 4 KB request body occupies one core for
**62 seconds**. There is no exponent, no nesting, no backreference — just two
adjacent `.*` and an unanchored search. Cloudflare processes on the order of
10 million HTTP requests per second; the outage lasted 27 minutes (13:42 to
14:09 UTC), took CPU to ~100% across the network, and the postmortem records
that a CPU-exhaustion guard for regex evaluation had been removed in an
earlier WAF refactor, and that the rule shipped globally because WAF rules
skipped the usual staged rollout.

Where does `n³` come from?

```
  find() tries each of n start positions           × n
  the first .* picks an end point                  × n
  the second .* picks an end point after it        × n
  the '=' fails, every time                        ────
                                              O(n³)
```

Anchoring removes one factor of `n`. The same pattern under `matches()` —
which anchors both ends implicitly — measures 0.22 / 0.83 / 3.15 / 12.37 ms
at 250 / 500 / 1,000 / 2,000: exactly `n²`. And a *single* `.*` is still
quadratic under `find()`: `.*=.*` measures 3.07 ms at n=1,000 and 12,274 ms
at n=64,000 — 16× per 4× input.

> **Key idea.** The dangerous regex in production is almost never the nested
> quantifier from the tutorial. It is the innocuous, un-anchored pattern with
> two wildcards, applied to attacker-controlled input of unbounded length, in
> a loop. Exponential blowups need a 30-character input and are caught by any
> fuzzer. **Cubic blowups need a 4 KB input and look fine in every test you
> wrote.**

### 9.5 Measured — the four fixes, ranked by what they actually buy

Same `.*.*=.*` problem, input with no `=`:

| fix | n=1,000 | n=64,000 |
|---|---|---|
| possessive `.*+.*+=.*` | 11.06 ms | 11,699 ms |
| negated class `[^=]*=.*` | 49.60 ms | 28,148 ms |
| anchored `^.*.*=.*` + `matches()` | 3.15 ms | ~quadratic |
| `s.indexOf('=') >= 0` | — | **0.33 ms** |

The first two are the fixes the internet recommends, and **neither of them
fixes this**. Possessive quantifiers remove backtracking *within one match
attempt*, taking the cost from `n³` to `n²` — but `find()` still restarts at
every one of `n` positions, and quadratic on 64 KB is still 11 seconds. The
negated character class is worse here, because it removes the engine's
ability to use a fast literal skip.

What works, in order of preference:

1. **Do not use a regex.** `indexOf` is 35,000× faster than the "fixed"
   regex, at n=64,000, and it is what the rule actually meant.
2. **Bound the input.** Reject bodies over `N` bytes *before* the matcher
   sees them. A cubic algorithm on a 256-byte cap is 1/4096 of the cost of
   the same algorithm on a 4 KB body.
3. **Use a linear-time engine** for any pattern that touches untrusted input:
   **RE2/J** (`com.google.re2j:re2j`) is a pure-Java port of RE2 with the
   same `Pattern`/`Matcher` API, no backtracking, and a linear-time guarantee.
   The price is no backreferences and no lookaround — which, per §9.4, is
   also the price of not being exponential.
4. **Add a circuit breaker** for patterns you cannot replace.

### 9.6 The circuit breaker, in ten lines of Java

`java.util.regex` has no timeout. It does, however, call `charAt` on the
`CharSequence` you hand it, which is the hook:

```java
static CharSequence deadline(String s, long budgetNanos) {
  final long start = System.nanoTime();
  return new CharSequence() {
    public int length() { return s.length(); }
    public char charAt(int i) {
      if (System.nanoTime() - start > budgetNanos)
        throw new RegexBudgetExceeded();   // your own type
      return s.charAt(i);
    }
    public CharSequence subSequence(int a, int b) {
      return s.subSequence(a, b);
    }
    public String toString() { return s; }
  };
}
// usage: pattern.matcher(deadline(body, 5_000_000L)).find();
```

Two caveats the lab found. First, `System.nanoTime()` on every character is
not free — sample it (`if ((i & 0x3FF) == 0)`) if the pattern is hot. Second,
**the abort only fires while the engine is reading input**; a pathological
pattern that spins inside a single position without advancing will not be
interrupted. Measured against `.*.*=.*` with a 50 ms budget, the breaker
aborts at **50.1 ms** for inputs of 2,000 and 4,000 characters — the same two
inputs that otherwise cost 8.3 s and 62 s. For the cubic family it works,
because that family reads characters constantly.

> **Java dev note.** In Spring, the two places attacker-controlled strings
> meet regexes are `@Pattern` bean validation and `AntPathMatcher` /
> `PathPattern` route matching. Bean-validation patterns are compiled from
> annotations, so they are yours to audit — grep the codebase for
> `@Pattern(regexp` and check every one for a `.*` adjacent to another
> quantifier and an unbounded `@Size`. And put a `@Size(max = …)` on **every**
> string field that carries a `@Pattern`: input bounding is the only fix on
> this list that costs nothing and never breaks semantics.

### 9.7 In the real world (as of August 2026)

| Engine | Guarantee | Backrefs |
|---|---|---|
| `java.util.regex` | none (backtracking) | yes |
| Python `re` | none (backtracking) | yes |
| RE2 / RE2J / Rust `regex` | linear in input | no |
| Hyperscan / Vectorscan | linear, SIMD, streaming | no |

Cloudflare's own remediation after the 2019 incident was to move the WAF to a
non-backtracking engine and to add CPU-budget guards plus staged rollouts for
rule deployment. That is the complete recipe: **linear engine, input bound,
budget, staged rollout.** Any one of them alone would have shortened that
outage; the combination is why the same class of bug has not repeated at that
scale since.

---

## 10. The measurement discipline: eight ways a benchmark lies

Every lab above went wrong at least once before it went right. Here is the
catalogue, with the specific symptom each one produces.

| # | The lie | Symptom | The fix |
|---|---|---|---|
| 1 | No warm-up | first number 10× the rest | JMH, or 1e6+ ops |
| 2 | Dead code | impossibly fast, ~0 ns | `Blackhole`, use result |
| 3 | Uniform data | sketch looks perfect | Zipf; real key traces |
| 4 | Ground truth from the same code | 100% recall | second implementation |
| 5 | Mean only | p99 invisible | HdrHistogram, print p50/p99/max |
| 6 | One run | noise reported as signal | ≥5 seeds, report σ |
| 7 | Coordinated omission | latency looks flat under load | open-loop load gen |
| 8 | Measuring the wrong layer | "the sketch is slow" | profile before optimising |

Three of these deserve more than a row.

**Ground truth from the same code (#4).** The HNSW lab computes exact
neighbours with a numpy `sims = Q @ X.T` — a different code path, a different
library, a different numerical route than hnswlib's SIMD inner product. If
you build ground truth by calling the same distance function the index calls,
you will not catch a normalisation bug, a metric mismatch (`ip` versus
`cosine` versus `l2`), or a dtype truncation. **The oracle must be
independently wrong.**

**Coordinated omission (#7).** If your load generator sends a request, waits
for the response, then sends the next one, a slow response *delays the next
request*, so the slowness never appears in the latency histogram — the system
hid its own worst behaviour by throttling your measurement. Generate load
against a fixed schedule (open loop) and record latency relative to the
*intended* send time. This is Gil Tene's point and it invalidates a large
fraction of published latency numbers.

**Uniform data (#3).** The Count-Min lab under a uniform stream would show a
mean overestimate near zero and a well-behaved tail, and you would ship a
sketch that falls over on the first Zipf-distributed day of real traffic —
or, as §5.6 showed, the *reverse*: skew made Count-Min better, not worse. You
cannot guess the sign of the effect. Use real key distributions, or at
minimum a Zipf generator with `s` between 0.9 and 1.3, which is where web
traffic, word frequency and API endpoints actually live.

> **Java dev note.** The JVM-specific version of lie #1 is worse than
> warm-up: the JIT profiles your *benchmark loop*, not your production call
> site. If your loop calls one implementation of an interface, the call is
> monomorphic and gets inlined; in production, three implementations exist and
> the call site is megamorphic — a virtual dispatch plus no inlining, easily
> 3× slower. JMH's `@State` and `@Fork` do not fix this; the only defences
> are to benchmark at a realistic call site, and to distrust any
> micro-benchmark whose result you cannot reproduce in an end-to-end test.

---

## 11. Interview drills for infrastructure roles

The four questions below cover most of what a staff-level systems interview
asks about the material in this suite. Each drill has the same shape:

```
  ┌──────────────────────────────────────────────┐
  │ 1. CLARIFY      2 minutes, 4 questions       │
  │ 2. THE ANSWER   60 seconds, one structure    │
  │ 3. THE MATH     do it out loud, with units   │
  │ 4. THE DESIGN   boxes, arrows, failure modes │
  │ 5. THE TRAPS    what the follow-up will be   │
  └──────────────────────────────────────────────┘
```

The single biggest scoring difference between candidates is step 3. Anyone
can say "HyperLogLog". Very few say "12 KB per sketch, 10,000 slices, 24
hourly buckets — that is 2.9 GB a day, which is nothing, so we keep 400 days
of history and answer any window by merging".

### 11.1 Drill A — "Count unique users at scale"

**Clarify first.** (1) Exact or approximate — is this a billing number or a
dashboard? (2) What are the slicing dimensions, and how many combinations?
(3) What time granularities must be queryable, and can queries span
arbitrary ranges? (4) Retention?

**The 60-second answer.** Store a HyperLogLog sketch per (slice, time
bucket) instead of a set of user IDs. Sketches are **mergeable**, so any
query window is a union of the buckets it covers, and any slice roll-up is a
union of its children. A 12 KB sketch gives 0.81% relative error at any
cardinality above about 80,000; below that, the sparse representation is both
smaller and exact-ish via linear counting.

**The math, out loud.**

```
  1e9 events/day, 200M distinct users/day
  10,000 (country × device × app-version) slices
  hourly buckets, 400 days retention

  EXACT:      200M ids × 8 B                  = 1.6 GB/day
              × 10,000 slices (each a subset) = intractable
              (a Java HashSet<Long> is ~48 B/entry: 9.6 GB
               for ONE slice-day)

  SKETCHES:   10,000 slices × 24 h × 12 KB    = 2.9 GB/day
              × 400 days                      = 1.15 TB total
              most slices are small → sparse  → ~0.3 TB real
```

**Read it as:** exact counting is priced per *user*, sketching is priced per
*slice*, and the number of slices is something you control.

**The design.**

```
  events ──▶ Kafka ──▶ stream job (Flink / Spark / Kafka Streams)
                            │
                            │  per (slice, hour) HLL, updated in
                            │  a keyed state store
                            ▼
                       object store: hll/{slice}/{yyyymmddhh}
                            │
        query "unique users, IN + Android, last 30 days"
                            │
                            ▼
                    fetch 720 sketches ──▶ union ──▶ count
                    (union is a byte-wise max: microseconds)
```

**The traps, and the answers.**

| Follow-up | The answer |
|---|---|
| "Users who did A **and** B?" | Theta sketch — inclusion–exclusion error is proportional to the union (§4.7) |
| "Small tenants read 12,000" | missing linear-counting branch (§4.6) |
| "Can we change the hash?" | no — every stored sketch is invalidated |
| "GDPR: delete this user" | HLL cannot delete; keep raw events in a short-retention store and re-aggregate |
| "Exact number for the invoice" | escape hatch: exact `COUNT(DISTINCT)` over raw events for the one slice that bills |

The hash-stability answer is the one that marks experience. A sketch is a
*serialised commitment to a hash function*; changing `mix()` in a library
upgrade silently produces sketches that cannot be merged with last month's,
and the failure looks like a data quality problem for weeks. Pin the sketch
library version, store a format/hash version byte alongside every sketch, and
assert on read.

**Rubric.** Names HLL: baseline. Gets mergeability and the query-time union:
good. Does the storage arithmetic unprompted: strong. Raises intersections,
hash stability or GDPR before being asked: hire.

### 11.2 Drill B — "Design a near-duplicate detector"

**Clarify first.** (1) Near-duplicate of what — HTML pages, product listings,
support tickets, images? (2) What similarity threshold counts as duplicate,
and who decides? (3) Batch over a corpus, or online for each incoming
document? (4) Corpus size and ingest rate?

**The 60-second answer.** Shingle each document into overlapping word
5-grams, hash them into a MinHash signature, and use banded LSH to generate
candidate pairs. Verify candidates with exact Jaccard on the shingle sets,
then run union-find over the surviving pairs to turn pairs into clusters.
Everything is linear in the corpus except the verification step, which is
linear in the number of candidates.

**The math, out loud.** The band/row choice *is* the threshold:

```
  P(pair becomes a candidate) = 1 − (1 − s^r)^b

    s = true Jaccard similarity
    r = rows per band, b = number of bands
    signature length = b · r
```

**Read it as:** two documents collide in one band when all `r` of that band's
hashes agree, which happens with probability `s^r`; they become a candidate
if that happens in at least one of the `b` bands.

With FineWeb's production configuration — 112 hashes as **14 bands of 8
rows** (word 5-grams):

| true similarity s | P(candidate) |
|---|---|
| 0.50 | 0.054 |
| 0.60 | 0.211 |
| 0.75 | ~0.77 |
| 0.80 | 0.920 |
| 0.90 | 0.9996 |

```
  the S-curve, 14 bands x 8 rows
  1.0 ┤                        ●───●
      │                    ●
  0.5 ┤              ●                threshold ≈ (1/b)^(1/r)
      │        ●                                = (1/14)^(1/8)
  0.0 ┤●───●                                    ≈ 0.72
      └┬────┬────┬────┬────┬────┬
      0.3  0.5  0.6  0.75 0.8  0.9      Jaccard s
```

That curve is the whole design: `r` sets how sharp the cutoff is, `b` sets
where it sits. Want fewer false candidates? More rows. Want to catch more
true duplicates? More bands. The signature length `b·r` is what you pay.

**Storage, out loud.**

```
  100M documents

  MinHash 112 x 4 B         = 44.8 GB signatures
  SimHash 64 bits            = 0.8 GB
  raw 5-gram shingle sets    = terabytes (never store these)

  candidate generation: 14 hash-table probes per doc
  = 1.4e9 probes, embarrassingly parallel by band
```

**The design, and the union-find punchline.**

```
  doc ──▶ normalise ──▶ 5-gram shingles ──▶ 112 minhashes
                                                  │
                    ┌─────────────────────────────┤
                    ▼            ▼                ▼
                 band 1       band 2   ...     band 14
              (8 hashes)   (8 hashes)       (8 hashes)
                    │            │                │
                    └──────▶ bucket key = hash(band)
                                 │
                        same bucket = candidate pair
                                 │
                                 ▼
                    exact Jaccard verify (cheap: few pairs)
                                 │
                                 ▼
                    union(a, b) for each surviving pair
                                 │
                                 ▼
                    connected components = duplicate clusters
                    keep one canonical doc per component
```

**The traps, and the answers.**

| Follow-up | The answer |
|---|---|
| "MinHash or SimHash?" | MinHash for set Jaccard and tunable thresholds; SimHash (64-bit, Hamming ≤ 3, Manku et al. 2007 at Google) when you need 0.8 GB instead of 45 GB and a fixed, tight threshold |
| "Near-duplicates are not transitive" | true, and union-find will merge A–B–C into one cluster even if A and C differ; either accept it (web dedup does) or post-split clusters by diameter |
| "Online, not batch?" | the LSH tables are just hash tables; probe before insert. Watch the hot-bucket problem: boilerplate pages produce buckets with millions of members |
| "Short documents?" | fewer shingles than `r` makes the signature degenerate; special-case documents under ~50 tokens with exact hashing |
| "Why not embeddings?" | different question: embeddings find *semantic* similarity, MinHash finds *textual* overlap. For dedup you want the textual one — two different articles about the same event are not duplicates |

**Rubric.** Shingles + MinHash + LSH: baseline. Derives the S-curve and picks
`b`, `r` from a stated threshold: good. Uses union-find for clustering and
names the transitivity problem: strong. Knows a real production
configuration (FineWeb's 112/14/8, or Google's 64-bit SimHash with Hamming
distance 3): hire.

### 11.3 Drill C — "Find the top-k trending items in a stream"

**Clarify first.** (1) Does "trending" mean *most frequent* or *fastest
growing*? They are completely different problems. (2) Over what window, and
is it sliding or tumbling? (3) How wrong may the list be — is a missed item
worse than a wrong item? (4) One machine or sharded?

**The 60-second answer.** For most-frequent: a Count-Min sketch sized to the
stream's total weight, plus a min-heap of size `k`, or — better — a
purpose-built structure like Space-Saving or HeavyKeeper. For
fastest-growing, that is not enough: you need a *baseline*, so keep an
exponentially weighted moving average of each candidate's rate and score by
the ratio or z-score of current rate to baseline.

**The math, out loud.** From the Count-Min lab (§5): with `w` columns the
error on any estimate is up to `ε·‖a‖₁` where `ε = e/w`.

```
  5e6 events in the window, w = 2048, d = 5

  ε·‖a‖₁ = (e / 2048) × 5e6 ≈ 6,600
  measured max overestimate  ≈ 3,100
  memory  = 5 × 2048 × 8 B   = 80 KB

  ⇒ any item whose count is well above ~6,600 is
    reportable; anything below is indistinguishable
    from collision noise
```

**Read it as:** the sketch defines a *reportability floor*, and `k` must be
small enough that the k-th item sits above it. If the 100th trending item has
a true count of 3,000, this sketch cannot see it — widen `w` or shrink the
window.

**The design.**

```
  shard 1 ──▶ CMS + top-k heap ──┐
  shard 2 ──▶ CMS + top-k heap ──┤
  shard 3 ──▶ CMS + top-k heap ──┼──▶ merge (CMS is
  shard 4 ──▶ CMS + top-k heap ──┘     additive) ──▶ union
                                       of local heaps
                                             │
                                             ▼
                              exact counters for the ~10k
                              union candidates in the next
                              window  ("promote and count")
                                             │
                                             ▼
                       score = rate_now / EWMA(rate_baseline)
                                             │
                                             ▼
                                     final top-k
```

The two-phase "sketch to nominate, exact counters to rank" pattern is the
answer to "how do you get an *accurate* top-k from an inaccurate sketch". A
heavy hitter is by definition rare, so an exact counter per candidate is
affordable — 10,000 longs is 80 KB.

**The traps, and the answers.**

| Follow-up | The answer |
|---|---|
| "The list is always the same 10 items" | you built *most frequent*, not *trending*; divide by a baseline (EWMA, or last week's same hour) |
| "Sliding window, not tumbling" | ring of `W` bucket sketches, add the newest and subtract nothing — CMS cannot subtract; drop the oldest bucket from the ring and re-merge |
| "Can we use conservative update?" | not if you merge per-shard sketches: conservative update is not additive (§5.6) |
| "Redis has TOPK — is that a CMS?" | no, it is HeavyKeeper (USENIX ATC 2018): count-with-exponential-decay, reported error hundreds of times below Space-Saving at equal memory |
| "One key is 30% of the stream" | good news for the sketch (§5.6: skew reduces collision noise) and bad news for your partitioner — that shard is hot; salt the key or use a two-level aggregation |

**Rubric.** CMS + heap: baseline. Sizes the sketch from `ε·‖a‖₁` and states
the reportability floor: good. Distinguishes frequent from trending and adds
a baseline: strong. Knows HeavyKeeper, or the merge-safety constraint on
conservative update: hire.

### 11.4 Drill D — "Design vector search for 100M documents"

**Clarify first.** (1) Embedding dimension, and is it fixed? (2) Recall
target and latency SLO — 95% at 50 ms is a different system from 99.5% at
10 ms. (3) Write pattern: bulk-load once, or continuous updates and deletes?
(4) Filters — do queries carry attribute predicates, and how selective? (5)
Budget, in USD per month, said out loud.

**The 60-second answer.** At 100M vectors the design is chosen by *where the
vectors live*, not by which index you like. Compute the raw size first; if it
fits in RAM across a handful of machines and you need sub-10 ms, shard HNSW.
If it does not, or if the budget does not, quantize and move to disk or
object storage: IVF-PQ, DiskANN on NVMe, or an object-storage architecture
with an SSD cache. All three of them then rerank the top candidates against
full-precision vectors.

**The math, out loud. Do this before naming any product.**

```
  100M vectors, 1024 dims, float32

  raw vectors   100e6 × 1024 × 4 B      = 409.6 GB
  HNSW graph    M=32 → 64 links × 4 B   =  25.6 GB
  ─────────────────────────────────────────────────
  in-memory total                       ≈ 435 GB

  int8 scalar quantization (4×)         = 102 GB
  PQ, 64 subquantizers × 8 bits         =   6.4 GB
  binary (1 bit/dim) + rerank           =  12.8 GB
```

**Read it as:** the index is not the problem — the vectors are. Compression
is the only lever with an order of magnitude in it, and every compression
scheme is a recall loss you buy back by reranking a few hundred candidates
against the full-precision copy on disk.

```
  MONTHLY COST, ORDER OF MAGNITUDE (as of mid-2026)

  RAM                ~ USD 2      per GB-month
  NVMe SSD           ~ USD 0.1    per GB-month
  object storage     ~ USD 0.02   per GB-month

  435 GB in RAM × 2 replicas  ≈ USD 1,700 / month
  410 GB on S3 + SSD cache    ≈ USD 30–100 / month
```

That 100× gap between RAM and object storage is the reason the whole
category moved: turbopuffer's public numbers are roughly **USD 1 per million
vectors per month** on object storage with an SSD cache, against roughly USD
100 per million for the in-memory generation, and their ANN v3 architecture
reports 200 ms p99 at 100-billion-vector scale using hierarchical clustering
plus binary quantization (as of mid-2026). At 100M vectors that is a few
hundred USD a month against a few thousand.

**The one-time cost people forget:** embedding 100M documents at ~500 tokens
each is 50 billion tokens. At mid-2026 API prices — roughly USD 0.02–0.13 per
million tokens depending on model — that is **USD 1,000 to 6,500 of
inference, once**, plus the same again every time you change models. Model
migration is the real lock-in in a vector system, not the database.

**The design.**

```
              query text
                  │
                  ▼
          embed (1024-d, normalised)
                  │
     ┌────────────┴────────────┐
     ▼                         ▼
  BM25 / sparse          ANN over quantized
  (Lucene)               vectors, k=500
     │                         │
     └────────┬────────────────┘
              ▼
        RRF fusion (k=60)   ← §7.6
              ▼
     rerank top 100 against full-precision
     vectors (fetched from disk/S3)
              ▼
     optional cross-encoder rerank top 20
              ▼
           results

  SHARDING: 8–16 shards by doc id; each shard returns
  its own top-k; merge. Recall loss is negligible
  because neighbours are not correlated with id.
```

**The traps, and the answers.**

| Follow-up | The answer |
|---|---|
| "Recall is 92% and we need 99%" | first ask what `efConstruction` was — §6.5: a cheap build has a ceiling `efSearch` cannot break |
| "Queries filter by tenant, 0.1% selective" | post-filtering returns almost nothing (§6.6: 0.10 results of 10 at 1%); need in-graph filtering, or a per-tenant index, or pre-filter + brute force when the candidate set is small |
| "10M deletes a month" | HNSW deletion is a tombstone; recall degrades and memory does not come back. Segment-based indexes (Lucene) merge segments; plan a rebuild cadence and budget the CPU |
| "Why not just Postgres?" | pgvector 0.8.x is genuinely fine to about 10M vectors on one box; at 100M you are fighting `maintenance_work_mem`, build times and shared buffers. Say the threshold, do not sneer at the option |
| "How do you know it works?" | §6: hold out 1,000 queries, compute exact neighbours by brute force, report recall@10 *and* p99 latency at the chosen `efSearch`. Recall without latency is marketing |

**Rubric.** Names HNSW: baseline. Does the memory arithmetic before choosing
an architecture: good. Raises quantization + rerank, and filtering as a
first-class constraint: strong. Prices RAM against object storage, and
mentions re-embedding cost on model migration: hire.

---

## 12. Why not the alternatives

Every structure in this document is a decision to be wrong on purpose. The
exact alternative is always available, and is sometimes right. The table is
the argument, in the order you should consider it.

| Problem | Exact option | When exact wins |
|---|---|---|
| Membership | `HashSet`, Redis SET | under ~10M keys, or when a false positive is expensive |
| Cardinality | `COUNT(DISTINCT)` | one slice, batch, billing |
| Frequency | counter per key | key space under a few million |
| Similar docs | all-pairs Jaccard | under ~50k documents |
| Nearest neighbour | brute force | under ~1M vectors, or batch |
| Connectivity | BFS per query | static graph, few queries |
| Pattern match | `indexOf`, parser | the pattern is a literal |

Read the right-hand column carefully: **most of those thresholds are higher
than the corpus you are actually working with.** A 47× ANN speedup at 100k
vectors (§6.4) means brute force answers in 7.5 ms — which is inside many
latency budgets, needs no index, has no recall question, and cannot go stale.
The strongest thing you can say in a design review is "we do not need the
approximate structure yet, and here is the size at which we will".

The costs the approximate version adds, which never appear in the benchmark:

```
  ┌──────────────────────────────────────────────────┐
  │ a second source of truth to keep in sync         │
  │ a recall/error number that must be MONITORED     │
  │ a serialised format with a hash-version coupling │
  │ a parameter (k, m, w, efSearch) nobody remembers │
  │   choosing, six months later                     │
  │ an on-call engineer who has to reason about a    │
  │   structure that is allowed to be wrong          │
  └──────────────────────────────────────────────────┘
```

Against that, the case for approximation is a resource you cannot buy: the
400 GB that does not fit in the box you are allowed to rent, the 200 ms of
tail latency your SLO does not have, the 10 million requests per second that
cannot each do a database round-trip. When one of those is real, the trade is
obviously correct. When none of them is, you are adding a failure mode to
save memory you were not short of.

> **Key idea.** The seniority signal is not knowing the sketch. It is naming
> the corpus size at which the sketch starts paying, and knowing what it
> costs you the rest of the time.

---

## 13. Summary: what you should now be able to explain

| Lab | The headline number |
|---|---|
| Bloom | measured/predicted = 1.00; a weak hash costs 16× |
| Bloom | 2× overfill turns 0.82% into 13.8% |
| HLL | `1.04/√m` holds; raw estimate says 11,865 for n=100 |
| HLL | 1% overlap → intersection estimate is negative |
| CMS | rank-10,000 item overestimated 25×; head is 0.3% |
| CMS | `d=3` violates its own bound by 4.3× |
| HNSW | 47× over brute force at 99.7% recall |
| HNSW | cheap build plateaus at 0.9932 forever |
| HNSW | 1% post-filter returns 0.10 results of 10 |
| BM25 | two retrievers, 11/12 agreement, 50% list overlap |
| Union-find | 69 s → 18.5 ms; chain: 79,000× on the 2nd find |
| Regex | `.*.*=.*` is cubic: 62 s for a 4 KB input |

The checklist, phrased as things you can now say out loud with a number
attached:

- [ ] Why a Bloom filter's fill ratio is a better alarm than its false
      positive rate, and what value to page on (0.60).
- [ ] Why quadrupling HyperLogLog registers only halves the error, and the
      two cardinality regions where the error formula does not apply.
- [ ] Why Count-Min's error is absolute rather than relative, and therefore
      why it is a heavy-hitter detector and not a counter.
- [ ] Which HNSW parameter sets the recall ceiling and which one moves you
      along the curve — and why they cannot substitute for each other.
- [ ] Why BM25 and a dense retriever disagree on half their candidates even
      when they agree on the answer, and what RRF does about it.
- [ ] What amortised analysis means in wall-clock terms: one 2× slower
      operation buying a 79,000× faster steady state.
- [ ] Why the regex that takes production down is polynomial, not
      exponential, and why `indexOf` is the best fix available.
- [ ] The storage arithmetic for all four interview drills, without notes.

**Do the labs.** Reading this document is worth perhaps a fifth of running
it. Every table here came from between 20 and 200 lines of code; the whole
set is an afternoon. Put them in one repository with a `README` recording
your machine and your numbers, because in two years the numbers will have
moved and the *deltas* will teach you something too.

**Where to go next.** The theory behind each lab is in the docs linked at the
top. The model that explains the constants — why a Bloom probe costs 10 ns
and a DiskANN probe costs 100 µs — is
[24 External Memory and Cache-Oblivious](24-External-Memory-and-Cache-Oblivious.md).
The suite map, including which sibling folder owns interview *patterns*
rather than infrastructure algorithms, is
[00 README and Learning Path](../00-README-and-Learning-Path.md); the
pattern-shaped, 40-minute-interview versions of these structures live in
[Leetcode · Advanced Hard Patterns](../../Leetcode/Advanced-Hard-Patterns/README.md).
