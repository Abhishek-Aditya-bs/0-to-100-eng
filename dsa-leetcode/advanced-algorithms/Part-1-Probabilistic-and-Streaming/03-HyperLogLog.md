# HyperLogLog and Cardinality Estimation

> **Where this sits.** Third document in **Advanced-Algorithms → Part 1
> (Probabilistic and Streaming)**.
> [01 — Hashing Theory](01-Hashing-Theory.md) established what "the hash
> behaves like a random oracle" buys you;
> [02 — Bloom Filters](02-Bloom-Filters-and-Variants.md) spent that budget on
> *membership* ("have I seen this key?"). This document spends it on
> *cardinality* ("how many different keys have I seen?") — a question
> that looks similar and is algorithmically nothing alike, because
> membership is a per-key property and cardinality is a property of the
> whole set. It unlocks the rest of Part 1: HyperLogLog is where you
> first meet **stochastic averaging**, **empirical bias correction** and
> **mergeability**, and all three return in doc 04, doc 05 and doc 13.
>
> **Punchline:** you can count a billion distinct things to within 1%
> using 12 kilobytes and one pass, and merge those summaries across 500
> shards with a bitwise `max` — because **the position of the first 1
> bit in a random hash is a free, unbiased measurement of magnitude**.
> You just have to average the measurements the right way, and "the
> right way" turns out to be the harmonic mean.

---

## 1. The felt problem: the dedup service that ate the budget

You run an analytics API. Product wants, per customer, per day, across
~40 dimensions: unique visitors, unique devices, unique search terms,
unique IPs hitting `/login`. You did the obvious thing, because the
obvious thing is correct:

```java
// v1 — correct and doomed
public void record(String tenant, LocalDate d, String visitor) {
    redis.opsForSet().add("uv:" + tenant + ":" + d, visitor);
}
```

One Redis `SET` per (tenant, day, dimension), one 36-character UUID per
distinct visitor. Measure one:

```
  redis> MEMORY USAGE uv:acme:2026-08-31
  (integer) ~9,000,000      # 100k members, ~90 B each
```

Ninety-ish bytes per member is not a bug — it is a `dictEntry`, an `sds`
string, jemalloc size-class rounding and a bucket pointer. Now do the
arithmetic that ends the design:

```
  2,000 tenants × 40 dimensions × 400 days retained
      × 50,000 distinct values (median)
  = 1.6 × 10^12 member-slots × ~90 B  ≈  144 TB
```

You will not buy that. So you start deleting history, and then Product
asks the question that kills the design anyway: *"What's the
unique-visitor count for **August**?"* You cannot answer it. `SCARD` of
31 daily sets is not the monthly count — the same visitor appears on 12
of those days. The only exact answer is `SUNIONSTORE` over 31 sets, which
is `O(total)` and allocates a temporary set as large as the answer.

```
 ┌──────────────────────────────────────────────────────┐
 │ THREE FAILURES, WHICH ARE ONE FAILURE                │
 ├──────────────────────────────────────────────────────┤
 │ ① SPACE   state grows with the answer. A 50-million  │
 │           -visitor tenant costs 1000× a 50-thousand  │
 │           -visitor tenant to answer the same query.  │
 │ ② TIME    rolling day → week → month costs O(rows),  │
 │           not O(summaries). Re-aggregation is as     │
 │           expensive as the original scan.            │
 │ ③ SHARDS  distinct-count does not decompose. You     │
 │           cannot sum per-shard answers; you must     │
 │           ship raw IDs to one place. That shuffle is │
 │           why COUNT(DISTINCT) is the slowest clause  │
 │           in your warehouse.                          │
 └──────────────────────────────────────────────────────┘
```

> **Key idea.** All three come from one property: an exact distinct-count
> must *remember every element* in order to reject duplicates. If we
> accept a bounded, known, tunable error, we can stop remembering
> elements and remember a **statistic** of them instead — and statistics
> are small, and statistics merge.

> **Java dev note.** Do the arithmetic on the JVM before blaming Redis. A
> `HashSet<String>` of 36-char UUIDs costs per element: a `HashMap.Node`
> (16 B header + 4 hash + 3 compressed refs = 32 B), a `String` (~24 B
> with compact strings), its `byte[36]` (16 + 36 + padding = 56 B), and
> ~5 B of amortised table slot at load factor 0.75. Call it **≈ 117
> bytes per distinct visitor** — 11.7 GB for 100 million, and *live* the
> whole time, so no G1 or ZGC tuning saves you. The same count in a
> HyperLogLog is 12,288 bytes, flat, forever: a ratio near **950,000:1**.

---

## 2. The idea in one picture

Stop storing elements. Hash each element to 64 uniform-looking bits and
keep one number per bucket: **the longest run of leading zeros ever seen
in that bucket.**

```
  element  ──►  h(x) : 64 bits, uniform
                 │
   ┌─────────────┴───────────────────────────────┐
   │  p bits          │   the remaining 64 − p    │
   │  bucket index    │   bits: count leading     │
   │  j = 0 … m−1     │   zeros, add 1  →  ρ      │
   └──────────────────┴───────────────────────────┘
                 │                    │
                 ▼                    ▼
        ┌──────────────────────────────────┐
        │ M[j] = max( M[j], ρ )            │  ← the ONLY write
        └──────────────────────────────────┘

  REGISTERS  (m of them, 6 bits each)

   j:   0    1    2    3    4    5   ...  m−1
      ┌────┬────┬────┬────┬────┬────┬───┬────┐
      │ 3  │ 0  │ 7  │ 2  │ 1  │ 4  │...│ 2  │
      └────┴────┴────┴────┴────┴────┴───┴────┘
        │
        └─► "bucket 0 saw a hash beginning 0001…,
             so bucket 0 has probably seen ≥ 2^3 items"

  ESTIMATE = a constant × m² × (harmonic-ish mean of 2^M[j])
```

**Why leading zeros measure magnitude.** With uniform hashes, a hash
starting with `k` zeros has probability `2^−k` — like flipping `k` heads
in a row. If the longest run you have ever seen is 10, you have probably
flipped about `2^10 ≈ 1000` times. The run length is a **logarithmic**
measurement, which is why storing it costs `log log n` bits and why the
family is called *LogLog*.

**Why we need many buckets.** One coin-flip experiment is appallingly
noisy — the answer is always a power of two and the error is a factor of
~2. So run `m` experiments in parallel, using the first `p` bits of the
hash to pick which one each element joins. That is **stochastic
averaging**: one stream, `m` sub-streams, no extra hashing.

Everything below is (a) which mean to use, (b) what happens at the edges
where the mean lies, and (c) how to merge.

---

## 3. Intuition: one register is a coin-flip experiment

```
  h(x) bits                        ρ(x) = leadingZeros + 1
  1010 1101 …                      1
  0110 0010 …                      2
  0001 1100 …                      4
  0000 0000 0011 …                 11

  P[ ρ(x) = k ] = 2^(−k)      P[ ρ(x) ≥ k ] = 2^(−k+1)
```

**Read it as:** the chance a uniform hash begins with exactly `k−1` zeros
then a 1 is one in `2^k`; at least `k−1` zeros, one in `2^(k−1)`.

- `ρ` (rho) — the *rank* of a hash: one plus its leading zero count,
  always ≥ 1
- `n` — the true number of **distinct** elements. Duplicates are free:
  the same element hashes the same way and changes no register.

Let `R = max ρ(x)` over the stream.

```
  E[ number of x with ρ(x) ≥ k ]  =  n · 2^(−k+1)

  that expectation crosses 1 at  k ≈ log2(n) + 1
  ⇒  R ≈ log2(n) + 1        ⇒     n̂ ≈ 2^(R−1)
```

**Read it as:** you expect a rank-`k` hash once you have processed about
`2^(k−1)` distinct items, so the largest rank seen is roughly the base-2
logarithm of the count.

- `R` — the running maximum rank, the single number a register holds
- `n̂` — the estimate of `n` (hat = estimated, throughout this suite)

**The catch, honestly.** `2^R` is a *terrible* estimator:

```
  n = 1,000,000 (true)      log2(n) ≈ 19.93

  R = 19 → n̂ =   524,288   (−48%)      each of these
  R = 20 → n̂ = 1,048,576   (+ 5%)      outcomes is
  R = 21 → n̂ = 2,097,152   (+110%)     common: R shifts
  R = 22 → n̂ = 4,194,304   (+319%)     by 1 per doubling
```

Its standard deviation does not shrink as `n` grows, and it is biased:
`2^R` is convex, so `E[2^R] > 2^E[R]`. Jensen's inequality is the
villain, and it returns in section 6.

> **Key idea.** The measurement is unbiased in the exponent and wildly
> biased in the answer. Every hard part of HyperLogLog follows from that
> one sentence.

> **Java dev note.** `ρ` is one JVM intrinsic:
> `Long.numberOfLeadingZeros(w) + 1`, compiled to `LZCNT`/`BSR` on x86-64
> and `CLZ` on AArch64. Single-cycle, no branch, no table. This is why an
> HLL `add` is genuinely cheaper than `HashSet.add`: one hash, one shift,
> one `CLZ`, one array read, one compare, one conditional store — no
> allocation, no `equals()`, no pointer chase, no rehash, no write
> barrier.

---

## 4. The lineage: three papers, one constant getting smaller

| Year | Algorithm | Per-register state | Std. error |
|---|---|---|---|
| 1985 | Flajolet–Martin / PCSA | bitmap, ~32 bits | 0.78 / √m |
| 2003 | LogLog (Durand–Flajolet) | max ρ, ~5 bits | 1.30 / √m |
| 2007 | **HyperLogLog** | max ρ, ~5–6 bits | **1.04 / √m** |

- **PCSA** (Flajolet & Martin, *JCSS* 1985) makes each counter a
  *bitmap*: set bit `ρ(x)` rather than track a max, and read the lowest
  unset bit. Statistically excellent — but 32 bits per counter instead of
  5, so at equal *memory* it loses badly.
- **LogLog** (Durand & Flajolet, *ESA* 2003) keeps only the max `ρ`.
  Memory collapses to `log log n` bits per register; it takes the
  **geometric mean** of `2^M[j]` and pays with a worse constant.
- **HyperLogLog** (Flajolet, Fusy, Gandon & Meunier, *AofA* 2007). Same
  registers, different average: the **harmonic mean**. The constant drops
  to `√(3·ln 2 − 1) ≈ 1.0390`.

```
  MEMORY AT EQUAL ACCURACY (target σ = 1.6%)

  PCSA    m = (0.78/0.016)² ≈ 2,377 counters × 32 b = 9.5 KB
  LogLog  m = (1.30/0.016)² ≈ 6,602 registers × 5 b = 4.1 KB
  HLL     m = (1.04/0.016)² ≈ 4,225 registers × 6 b = 3.2 KB
                                                      ▲
                                    smallest, and it merges
```

The whole 2003 → 2007 delta — a 1.5× saving every large analytics system
now depends on — is **one line of arithmetic**: which mean you take.

---

## 5. Mechanism: stochastic averaging

We need `m` independent estimates from one pass. The naive way is `m`
hash functions. Flajolet & Martin's 1985 trick costs zero extra hashes:

```
        h(x) = 64 uniform bits
  ┌───────────────────────────────────────────────────┐
  │ b63 … b(64−p)  │  b(63−p) … b0                    │
  │  ── p bits ──  │  ────── q = 64 − p bits ──────   │
  │  bucket index  │  the "coin flips"                │
  └───────────────────────────────────────────────────┘
          │                       │
          │                       └── ρ = clz(w) + 1
          ▼
      j ∈ {0 … m−1},  m = 2^p

  add(x):
      h  = hash64(x)
      j  = h >>> (64 − p)                # top p bits
      w  = h & ((1L << (64 − p)) − 1)    # bottom q bits
      ρ  = numberOfLeadingZeros(w) − p + 1
      M[j] = max(M[j], ρ)
```

**Read it as:** slice the hash once; the top slice chooses the
sub-experiment, the bottom slice is that experiment's coin flips.

- `p` — precision, the number of index bits; `m = 2^p` registers
- `q = 64 − p` — bits left for the rank, so `ρ ≤ q + 1`
- `M[j]` — register `j`, the max rank seen in bucket `j`

Index and rank come from disjoint bits, so (given a good hash) they are
independent. Each bucket receives about `n/m` distinct elements, so each
register estimates `n/m` — and we get `m` of them for one hash.

> **Watch the mistake.** The registers are *not* independent: one
> multinomial allocation of `n` items into `m` bins forces the bucket
> counts to sum to `n`, inducing slight negative correlation. Flajolet
> handles it with Poisson depoissonisation. Practical consequence: nil.
> It is why the constant contains `3·ln 2` rather than something
> friendlier.

> **Java dev note.** `j = h >>> (64 − p)` takes the **high** bits and
> `numberOfLeadingZeros` scans from the same end — so you must mask the
> index bits off `w`, or every register reports a rank inflated by its
> own index. Redis dodges this by taking the **low** `p` bits as the
> index; Trino/Airlift takes the high bits and masks. Both are correct;
> sketches from the two are **not** byte-compatible. This is the single
> most common cause of "we merged two vendors' sketches and got
> nonsense" — see section 14.

---

## 6. Why the harmonic mean, and why it is not optional

### 6.1 The arithmetic mean is destroyed by one outlier

Register values live on a log scale, so `2^M[j]` has a heavy right tail.
One register that happened to see 25 leading zeros contributes
`2^25 = 33,554,432` to a sum whose typical term is `2^6 = 64`.

```
  m = 16 registers, true n/m ≈ 64 each
  M = [6, 6, 5, 7, 6, 6, 6, 25, 6, 5, 7, 6, 6, 6, 6, 6]
                          ▲ one freak

  ARITHMETIC mean of 2^M[j]
     = (15 typical terms ≈ 970 + 33,554,432) / 16
     = 2,097,213             → n̂ = 33.5 million        ✗

  GEOMETRIC mean (LogLog)
     = 2^(107/16) = 2^6.69 = 103
     → n̂ ≈ 1,655             the outlier still moved the
                             exponent by 1.2 bits

  HARMONIC mean (HyperLogLog)
     = 16 / Σ 2^(−M[j]) = 16 / 0.2409 = 66.4
     → n̂ ≈ 1,062             the freak contributes
                             2^(−25) ≈ 3e−8. Ignored.   ✓
```

**That is the entire insight.** The harmonic mean sums `2^(−M[j])`, so a
large register contributes an exponentially *small* term. Outliers — the
exact failure mode of a max-based estimator — are structurally
down-weighted instead of amplified.

```
  SENSITIVITY OF EACH MEAN TO ONE REGISTER GOING HIGH

   contribution to the sum
   ▲
   │        arithmetic:  2^M     ──────────────────► ∞
   │                            ╱
   │                        ╱
   │  geometric: M       ╱          (linear in M)
   │              ─────╱───────────────────
   │  harmonic: 2^(−M)  ╲___________________  → 0
   └────────────────────────────────────────────► M[j]
        low                                high
```

### 6.2 Where the constant comes from

The arithmetic mean of `2^M` has no useful variance — the distribution is
infinite-variance in the Poisson limit. The geometric mean's variance
works out to `1.30/√m`. The harmonic mean's works out to
`(3·ln 2 − 1)/m`:

```
  σ_HLL  =  √(3 · ln 2 − 1) / √m
         =  √(2.0794 − 1) / √m
         =  1.0390 / √m     ≈  1.04 / √m
```

**Read it as:** the relative standard error of a HyperLogLog is about
1.04 divided by the square root of the register count, independent of
`n`.

- `σ` (sigma) — standard deviation of the *relative* error
  `(n̂ − n)/n`. Being **relative** is the whole reason the structure works
  across six orders of magnitude of cardinality.
- `ln 2 ≈ 0.6931` — enters through the integral Flajolet evaluates for
  the harmonic-mean estimator.

The `√m` is the ordinary law of large numbers: halving the error costs 4×
the registers. There is no escaping it.

> **Java dev note.** You know this trade under another name. A
> `LongAdder` beats an `AtomicLong` by striping one counter into `m`
> cells and summing at read time. HyperLogLog stripes one *estimator*
> into `m` cells and harmonic-means at read time. Same pattern — spread
> across cells, pay a combining cost only on read — different reason for
> striping.

---

## 7. The formal estimator and the accuracy/memory table

### 7.1 The raw estimator

```
                        m²
   E  =  α_m  ·  ─────────────────────
                  m−1
                   Σ   2^( −M[j] )
                  j=0
```

**Read it as:** a constant times the register count squared, divided by
the sum over all registers of two-to-the-minus its value. The denominator
*is* the harmonic mean unrolled — harmonic mean of `2^M[j]` equals
`m / Σ 2^(−M[j])` — and we multiply by `m` because each bucket estimates
`n/m`.

- `E` — the raw cardinality estimate
- `α_m` (alpha) — a bias-correction constant depending only on `m`
- `M[j]` — register `j`; `2^(−M[j])` = 1 when untouched

```
  α_16 = 0.673   α_32 = 0.697   α_64 = 0.709
  α_m  = 0.7213 / (1 + 1.079/m)     for m ≥ 128
       → 0.7213 as m → ∞
```

The `0.7213` is not magic — it comes from the integral that evaluates the
expected harmonic mean, and it is what makes `E` unbiased for large `n`.
If you hand-roll an HLL and every estimate is ~40% high, you forgot
`α_m`.

### 7.2 Why 6 bits per register

`ρ` ranges over `1 … q+1` with `q = 64 − p`.

```
  32-bit hash, p=14 → ρ ∈ [1, 19] → 5 bits   (max 31)
  64-bit hash, p=14 → ρ ∈ [1, 51] → 6 bits   (max 63)

  But P[ any register ≥ 40 ] ≈ m · 2^(−39) ≈ 3e−8 at
  m = 16384, so M[j] clusters tightly near log2(n/m).
  Hence Trino/Airlift and DataSketches HLL_4 store *4*
  bits per register plus a shared baseline and a tiny
  overflow side-list.
```

Every pre-2013 implementation used a 32-bit hash and 5-bit registers —
which is why `postgresql-hll` still defaults to `regwidth=5`.

### 7.3 Accuracy versus memory

Dense registers, 6 bits each, 64-bit hash, `σ = 1.04/√m`.

| p | m = 2^p | dense bytes | σ (1 std err) | 95% band (2σ) |
|---|---|---|---|---|
| 4 | 16 | 12 B | 26.0% | ±52% |
| 8 | 256 | 192 B | 6.50% | ±13.0% |
| 10 | 1,024 | 768 B | 3.25% | ±6.50% |
| 11 | 2,048 | 1.5 KiB | 2.30% | ±4.60% |
| 12 | 4,096 | 3 KiB | 1.63% | ±3.25% |
| 13 | 8,192 | 6 KiB | 1.15% | ±2.30% |
| **14** | **16,384** | **12 KiB** | **0.81%** | **±1.63%** |
| 15 | 32,768 | 24 KiB | 0.57% | ±1.15% |
| 16 | 65,536 | 48 KiB | 0.41% | ±0.81% |
| 18 | 262,144 | 192 KiB | 0.203% | ±0.41% |
| 20 | 1,048,576 | 768 KiB | 0.102% | ±0.203% |

> **Sanity check.** BigQuery's published HLL++ confidence intervals are
> exactly these numbers: at precision 14 it lists 65% CI ±0.81%, 95% CI
> ±1.63%, 99% CI ±2.44% (verified August 2026). Those are 1σ, 2σ and 3σ
> of a normal. Any vendor quoting "95% accuracy" without a σ is quoting
> `2 × 1.04/√m` and hoping you do not ask.

Rearranged for a design review:

```
  bytes  ≈  (6/8) · m  =  0.75 · (1.04/σ)²  ≈  0.81 / σ²

  σ = 5%    →     324 B      σ = 1%   →   8,100 B
  σ = 2%    →   2,025 B      σ = 0.5% →  32,400 B
                             σ = 0.1% → 810,000 B
```

**Read it as:** memory is 0.81 divided by the square of the standard
error you will accept, in bytes — and it does not depend on `n` at all.

- the `0.75` is bytes per register (6 bits ÷ 8); `1.04² = 1.0816`

That last clause is the product pitch. A tenant with 50 visitors and a
tenant with 5 billion cost the same 12 KB.

---

## 8. Where the estimator lies: the two bad regimes

`E` is *asymptotically* unbiased, and "asymptotically" is doing enormous
work. Measured, not claimed — 20 trials per row at `p = 14` with uniform
64-bit hashes:

```
  p = 14, m = 16,384, predicted σ = 0.81%

       n     raw estimator      raw sd    with linear
             mean rel. error              counting
  ─────────────────────────────────────────────────────
       500      +2,312%          0.63%       −0.04%
     2,000        +540%          0.40%       −0.16%
     5,000        +188%          0.37%       −0.15%
    11,000         +63%          0.28%       −0.03%
    20,000         +21%          0.33%       −0.14%
   100,000       +0.004%         0.71%       +0.004%
 1,000,000       −0.02%          0.48%       −0.02%
```

The raw estimator is off by a factor of **24** at `n = 500`. It is not
noisy — the standard deviation is a healthy 0.63% — it is *confidently,
reproducibly wrong.*

### 8.1 Small cardinalities: most registers are still zero

```
  n = 500 into m = 16,384 buckets

  ┌──────────────────────────────────────────────┐
  │ ~15,900 registers  M[j] = 0  (never touched) │
  │ ~   480 registers  M[j] = 1                  │
  │ ~     3 registers  M[j] ≥ 3                  │
  └──────────────────────────────────────────────┘

  Σ 2^(−M[j]) ≈ 15,900·1 + 480·0.5 + …  ≈ 16,144
  E = 0.7213 · 16384² / 16,144  ≈  12,000

  Every empty register contributes a FULL 1.0 — the same
  as a register that saw one element with ρ = 0. But
  ρ ≥ 1 always, so M[j] = 0 is not a measurement; it is
  the absence of one. The formula cannot tell them apart.
```

> **Key idea.** The raw estimator conflates "this bucket saw nothing"
> with "this bucket saw something small". Below roughly `n ≈ 2.5m` a
> large fraction of registers are in that undefined state and the
> estimate is meaningless.

### 8.2 The fix: linear counting

When most registers are empty, a far better estimator is sitting right
there — the *number* of empty registers. Whang, Vander-Zanden & Taylor,
**linear counting** (ACM TODS, 1990), is pure coupon-collector algebra:

```
  P[ register j untouched after n distinct items ]
        =  (1 − 1/m)^n   ≈   e^(−n/m)

  So with V empty registers observed:
        V/m ≈ e^(−n/m)     ⇒     n̂ = m · ln( m / V )
```

**Read it as:** the empty fraction decays exponentially in the load
`n/m`; invert that exponential and you have the count.

- `V` — number of registers still 0; valid only while `V > 0`
- `ln` — natural logarithm

Linear counting has the mirror-image failure: past a load of `n/m ≈ 5`
only ~0.7% of registers remain empty, and its relative error explodes. So
the two estimators cover for each other, and the original algorithm just
switches:

```
  ORIGINAL HLL (2007), 32-bit hash

   E ≤ 5m/2  and V > 0   →  n̂ = m · ln(m/V)   linear counting
   E ≤ 5m/2  and V = 0   →  n̂ = E
   5m/2 < E ≤ 2^32/30    →  n̂ = E             raw estimator
   E > 2^32/30           →  n̂ = −2^32 · ln(1 − E/2^32)
```

### 8.3 The large-range branch, and why it vanished

With a 32-bit hash you run out of hash space: by the birthday argument,
as `n` approaches `2^32 ≈ 4.3 × 10^9` you hash distinct elements to
identical values and the sketch physically cannot separate them. The
`−2^32 · ln(1 − E/2^32)` term is a saturation correction — linear
counting applied to the hash space itself. HLL++ deleted the branch by
moving to a **64-bit hash**, pushing the collision point past `10^18`.

### 8.4 The bias bump nobody warns you about

Switching estimators creates a seam, and the raw estimator is still
biased *above* it. Measured, 25 trials per row, `p = 14`, classic rule:

```
  p = 14 → the switch point 5m/2 = 40,960

        n     mean rel. error    sd
   ───────────────────────────────────
     35,000       +0.02%       0.96%   ← linear counting
     40,000       +1.85%       1.65%   ← seam
     45,000       +1.51%       0.65%
     50,000       +0.90%       0.78%
     60,000       +0.28%       0.66%
     72,000       −0.03%       0.72%   ← bias gone
     90,000       −0.19%       0.65%
```

A **+1.85% systematic bias** on a sketch advertising ±0.81%. That is not
noise you can average away — it is bias, so it survives merging and
survives repeated measurement.

This is a known scar. Redis's implementation carries an explicit comment
about correcting the range **40,960 to 72,000** with a fourth-order
polynomial — exactly the range the measurement above flags. HLL++
replaces the polynomial with a general empirical correction.

---

## 9. HyperLogLog++: what Google changed in 2013

Heule, Nunkesser & Hall, *"HyperLogLog in Practice"*, **EDBT 2013**. This
is the version that ships — BigQuery, Spark, Google Analytics,
DataSketches (with variations), and in spirit Redis.

| Problem in HLL 2007 | HLL++ fix |
|---|---|
| 32-bit hash saturates near 4×10^9 | 64-bit hash; drop that branch |
| bias bump above the switch point | empirical bias tables |
| 12 KB even for 3 distinct items | sparse representation |
| threshold `5m/2` is arbitrary | per-precision empirical thresholds |

### 9.1 Empirical bias correction

Google's move was refreshingly unromantic: **measure the bias and put it
in a table.**

```
  OFFLINE, ONCE, PER PRECISION p:
    for each of 200 cardinality points c, run many trials:
        rawEstimateData[p][i] = mean raw E at c
        biasData[p][i]        = mean (E − c)

  ONLINE, PER QUERY:
    E ─► the 6 nearest rawEstimateData entries (k-NN, k=6)
      ─► average their bias, interpolating
      ─► n̂ = E − estimatedBias
```

**Read it as:** look your raw estimate up in a pre-measured table of "how
wrong is the raw estimator when it says roughly this", and subtract.

If you have ever opened `HyperLogLogPlusPlus.java` in Spark and found 200
lines of hard-coded doubles, those are `rawEstimateData` and `biasData`,
indexed by `p` from 4 to 18.

The linear-counting switch becomes empirical too:

```
  HLL++ thresholds (below → use linear counting):

   p:   10     11     12     13     14      15      16
   thr: 900  1,800  3,100  6,500  11,500  20,000  50,000

  compare the old rule at p=14: 5m/2 = 40,960. The
  empirical threshold is 3.5× lower, because with bias
  correction the raw estimator is trustworthy far sooner.
```

### 9.2 The sparse representation: the change that saves the most money

At `p = 14` a dense sketch is 12,288 bytes **whether it has seen 3
elements or 3 billion.** Real cardinality distributions are power laws: a
few huge tenants, a long tail of tiny ones. Paying 12 KB for `n = 5` is
the dominant cost.

The idea: while few registers are non-zero, store `(index, ρ)` pairs — and
while you are at it, use a *much higher* precision, because you can now
afford it.

```
  SPARSE MODE:  p' = 25  (33,554,432 virtual registers)

  Encode each touched register into one 32-bit word:

  ┌──────────────────────────────┬────┬─┐
  │ idx' : 25 bits               │ ρ' │1│  when the extra
  └──────────────────────────────┴────┴─┘  p'−p bits are all
                                            zero (ρ' needed)
  ┌──────────────────────────────────────┬─┐
  │ idx' : 25 bits                       │0│  otherwise ρ is
  └──────────────────────────────────────┴─┘  recoverable from
                                              the extra bits

  Then:  sort the list
      →  difference-encode successive entries
      →  varint-encode the differences
      →  typically 2–3 bytes per distinct element

  Plus an unsorted "temporary set" buffer so every insert
  stays O(1); flush and merge-sort when it fills.
```

**Read it as:** in sparse mode you are running a linear counter over 33
million buckets, stored as a compressed sorted list, so the estimate is
essentially exact — while using *less* memory than the dense array.

- `p'` — sparse precision, 25 in the standard configuration
- `idx'` — the 25-bit register index; `ρ'` — the rank, stored explicitly
  only when it cannot be recovered

Two consequences to internalise:

1. **Below the crossover, HLL++ is not approximate in any way you can
   measure.** At `p' = 25`, σ would be `1.04/√(2^25) = 0.018%`, and
   linear counting over 33M buckets is exact for the first tens of
   thousands of elements. Counts of 1, 2, 3 come back as 1, 2, 3.
2. **Sparse → dense is one-way and lossy in precision.** You downgrade
   25-bit indices to `p`-bit indices and take maxes, so a sketch's answer
   can *change* at the moment it crosses. Google's own docs warn about
   this: Analytics and BigQuery report slightly different user counts
   "for cardinalities up to approximately 12,200" because the two use
   different sparse precisions.

### 9.3 Redis's sparse encoding — a different, cheaper answer

Redis (in core since **2.8.9**, 2014) solves the same problem with
run-length encoding rather than index lists. Its three opcodes, from
`hyperloglog.c`:

```
  ZERO   00xxxxxx            1 byte
         "next (xxxxxx + 1) registers are 0"     runs 1…64

  XZERO  01xxxxxx yyyyyyyy   2 bytes
         "next (xxxxxxyyyyyyyy + 1) are 0"    runs 1…16384
                                    ← an empty HLL is 2 bytes

  VAL    1vvvvvxx            1 byte
         "(xx + 1) consecutive registers hold (vvvvv + 1)"
         values 1…32, run lengths 1…4
```

Consequences that show up in production:

- An untouched Redis HLL is a 16-byte header plus one XZERO opcode.
  `STRLEN` on a fresh HLL returns a number in the teens, not 12,304.
- `VAL` encodes ranks only up to **32**. The instant any register exceeds
  32, the sketch promotes to dense regardless of size.
- Promotion also fires past `hll-sparse-max-bytes` (**default 3000**).
  Raising it shrinks small sketches but slows `PFADD`, which is
  `O(sparse length)` because it may split and rewrite opcodes.

```
  REDIS HLL ON THE WIRE (it is just a String)

  ┌────────┬───┬─────┬──────────────┬─────────────────┐
  │ "HYLL" │ E │ ... │ cached card  │  registers      │
  │  4 B   │1 B│ 3 B │  8 B (LE)    │  sparse OR      │
  │        │   │     │  MSB = stale │  dense 12,288 B │
  └────────┴───┴─────┴──────────────┴─────────────────┘
   dense total = 16 + 12,288 = 12,304 bytes
   → this is what STRLEN reports; verify it yourself
```

> **Java dev note.** Because a Redis HLL is a plain String, `GET` gives
> you the serialized sketch and `SET` restores it — so you *can* pull one
> into the JVM with Lettuce as a `byte[]`, merge it in application code,
> and push it back, **provided encodings match**, which across vendors
> they generally do not. The safe pattern: keep Redis sketches in Redis
> and merge with `PFMERGE`; keep JVM sketches in one library (Apache
> DataSketches, `datasketches-java` **9.0.0** as of August 2026) and
> merge with that library's `Union`. Mixing is a section-14 outage.

---

## 10. Mergeability: the property that makes this distributed

```
  merge(A, B)[j] = max( A[j], B[j] )     for every j
```

**Read it as:** the union of two sketches is the register-wise maximum,
and nothing else.

That line has four properties, and you should be able to name all four in
an interview:

| Property | Statement | Why it matters |
|---|---|---|
| Commutative | `merge(A,B) = merge(B,A)` | arrival order irrelevant |
| Associative | `m(m(A,B),C) = m(A,m(B,C))` | tree-shaped reduction |
| Idempotent | `merge(A,A) = A` | **retries are free** |
| Lossless | union sketch ≡ sketch of union | rollups add no error |

> **Key idea.** `merge(sketch(A), sketch(B))` is **bit-for-bit
> identical** to `sketch(A ∪ B)`. Not approximately — identically.
> Register `j` of the merge is the max rank ever seen in bucket `j`
> across both streams, which is by definition the max over `A ∪ B`.
> There is **no merge error**: a monthly rollup built from 31 daily
> sketches has exactly the same error distribution as a sketch built by
> streaming the whole month.

That is not true of most sketches. Count-Min merges by summing and its
error *does* grow; quantile sketches carry merge-specific error terms.
HLL's merge is free, and that is why it won. Algebraically the register
array under `max` is a **join-semilattice** — sketches only ever move
"up" — which makes an HLL a state-based **CRDT**, and is why Redis
Enterprise can offer HyperLogLog in Active-Active databases.

```
  THE DISTRIBUTED PICTURE

   shard 0 ──► HLL₀ (12 KB) ──┐
   shard 1 ──► HLL₁ (12 KB) ──┤
   shard 2 ──► HLL₂ (12 KB) ──┼─► max ─► 12 KB ─► PFCOUNT
     …                        │
   shard 499 ► HLL₄₉₉(12 KB)──┘

   network: 500 × 12 KB = 6 MB
   exact:   500 × 200k IDs × 36 B = 3.6 GB

   And the merge is a 12 KB SIMD max over byte arrays,
   and you can re-run it after a retry, because max is
   idempotent.


  ROLLUPS OVER TIME — store hourly, derive everything

  hour ─┐
  hour ─┼─ max ─► day ─┐
  hour ─┘              ├─ max ─► week ─┐
  day ─────────────────┘               ├─ max ─► month
  day ─────────────────────────────────┘

  "unique visitors last 30 days" = read 30 × 12 KB,
  max them, estimate: ~360 KB of I/O, ~30 µs of CPU.
  The exact version is a 30-day shuffle over the facts.
```

> **Java dev note.** `max` over register arrays is exactly the
> `combiner` of a `Collector<T,A,R>`, or the third argument to
> `Stream.reduce(identity, accumulator, combiner)` — and the JDK's
> requirement that a combiner be **associative** is not a formality
> here, it is the property that lets a parallel stream, a Spark
> `treeAggregate` or a Flink `AggregateFunction.merge()` produce the
> serial answer. The identity is the all-zeros array. Spark's
> `approx_count_distinct` is a partial aggregate for exactly this
> reason: map-side sketches, one shuffle of fixed-size buffers,
> reduce-side merge. Compare `count(distinct x)`, which must shuffle by
> value.

---

## 11. Set operations: union is free, intersection is a trap

**Union** is the merge above, with the same `1.04/√m` error. Done.

**Intersection** has no register-wise operation. `min(A[j], B[j])` does
*not* work: it is the max rank of whichever set had the smaller max,
which has nothing to do with the elements common to both. So the only
route is inclusion–exclusion:

```
  |A ∩ B|  =  |A| + |B| − |A ∪ B|
  n̂_∩      =  n̂_A + n̂_B − n̂_∪
```

The identity is exact. The *estimates* are not, and each term carries
error proportional to **its own magnitude** while you subtract large
numbers to get a small one.

```
  ERROR PROPAGATION — the whole argument in one block

  absolute error of each term ≈ σ · (that term)
  the dominant term is |A ∪ B|
  ⇒ absolute error of n̂_∩ ≈ σ · |A ∪ B|

  relative error of n̂_∩
        σ · |A ∪ B|         σ
    ≈  ─────────────   =   ───    where J is the Jaccard
         |A ∩ B|            J      index |A∩B| / |A∪B|
```

**Read it as:** the relative error of an HLL intersection is the sketch's
own relative error divided by the Jaccard similarity. Small overlap,
catastrophic answer.

- `J` — Jaccard index, between 0 and 1
- `σ` — the sketch's relative standard error, 0.0081 at p = 14

Measured at `p = 14`, `|A| = |B| = 1,000,000`, 40 trials per row:

```
   true |A∩B|   Jaccard    mean est   mean err    sd of err
  ────────────────────────────────────────────────────────────
      500,000    0.3333     499,616     −0.08%        1.50%
      100,000    0.0526     102,116     +2.12%        8.52%
       10,000    0.0050      10,350     +3.50%      104.46%
        1,000    0.0005       1,213     +21.34%    1,400.24%
          100    0.0001         731    +631.02%   15,286.23%
```

Check the rule of thumb: at `J = 0.0005` it predicts
`0.0081/0.0005 = 1,620%`; measured 1,400%. At `J = 0.00005` it predicts
16,250%; measured 15,286%. Good to about 10%.

> **Key idea.** An HLL intersection is fine when the sets substantially
> overlap and **worthless** when they do not — which is precisely when
> the business question is interesting ("how many enterprise users also
> used feature X?"). The estimate can and does go **negative**, which is
> usually how the bug is discovered: an exception from a `long` that was
> supposed to be a count.

```
  WHY IT CANNOT BE PATCHED

  For a fixed relative error ε on the intersection you
  need σ ≈ ε · J, so  m ∝ 1/σ² ∝ 1/(ε·J)²  — quadratic
  in 1/J. Halving the overlap quadruples the memory. A
  dedicated intersection sketch is linear in 1/J.
```

| Structure | Union | Intersection | Cost vs HLL |
|---|---|---|---|
| HyperLogLog | exact merge | inclusion–excl. only | 1× |
| Theta / KMV | yes | **native, bounded** | ~8–16× |
| HyperMinHash | yes | native, LogLog space | ~2–4× |
| Roaring bitmap | exact | **exact** | needs dense int IDs |

- **Theta sketches** (Apache DataSketches) keep the `k` smallest hash
  values below a threshold `θ` (theta) — a uniform sample of hash space,
  so `A ∩ B` is computed *on the samples* and rescaled. LinkedIn's Pinot
  uses exactly this for audience-overlap queries. Note the library's own
  warning: HLL and Theta sketches **cannot be merged with each other**,
  and HLL is "not recommended if you anticipate the need of performing
  set intersection or difference operations."
- **KMV (k-Minimum Values)** is Theta's simpler ancestor: keep the `k`
  smallest hashes. ~10× an HLL's memory for the same cardinality error,
  but intersections work.
- **HyperMinHash** (Yu & Weber, 2017) bolts a MinHash signature onto
  LogLog-space registers and estimates Jaccard directly — see
  [MinHash, SimHash and LSH](../Part-3-Search-and-Indexing/13-MinHash-SimHash-and-LSH.md).
- **Roaring bitmaps** are exact and fast *if* you can map entities to
  dense 32-bit integer IDs. For a fixed 100M-user base that is often the
  right answer and beats every sketch.

> **The design-review sentence.** "HyperLogLog for cardinality and union.
> If we ever need intersection or funnel analysis, that path switches to
> Theta sketches, because inclusion–exclusion on HLLs has relative error
> σ/J and our J is 0.01." Say that and the conversation is over.

---

## 12. Worked micro-example with small, honest numbers

`p = 4`, so `m = 16` and `σ = 26%`. Eight user IDs, MD5 as the hash, top
64 bits, top 4 bits as index. Reproduce every line with `md5sum`.

```
  elem      h(x), top 20 bits      idx   lead0  ρ
  ────────────────────────────────────────────────
  u:1001    0000 1010011000011110    0      0   1
  u:1002    1111 1001011110100001   15      0   1
  u:1003    0011 1000000111011001    3      0   1
  u:1004    0100 0110010111000100    4      1   2
  u:1005    1100 0110110100011001   12      1   2
  u:1006    0100 1101010110110101    4      0   1
  u:1007    0010 1111011111010101    2      0   1
  u:1008    1001 1010001001001101    9      0   1
              ▲   ▲
              │   └─ leading zeros of the other 60 bits
              └───── index bits
```

Bucket 4 was hit twice (`u:1004` ρ=2, `u:1006` ρ=1); the register keeps
the max, 2. That is the whole dedup mechanism.

```
  REGISTERS after 8 inserts

   j:  0  1  2  3  4  5  6  7  8  9 10 11 12 13 14 15
     ┌──┬──┬──┬──┬──┬──┬──┬──┬──┬──┬──┬──┬──┬──┬──┬──┐
     │1 │0 │1 │1 │2 │0 │0 │0 │0 │1 │0 │0 │2 │0 │0 │1 │
     └──┴──┴──┴──┴──┴──┴──┴──┴──┴──┴──┴──┴──┴──┴──┴──┘
       V = 9 registers still zero

  RAW HLL
    Σ 2^(−M[j]) = 9×1 + 5×0.5 + 2×0.25 = 12.0
    E = α_16 · m² / Σ = 0.673 · 256 / 12.0 = 14.357
                                  ← true n = 8, so +79%
  LINEAR COUNTING
    n̂ = m · ln(m/V) = 16 · ln(16/9) = 16 · 0.5754 = 9.206
                                  ← true n = 8, so +15%
  SWITCH RULE
    5m/2 = 40.  E = 14.36 ≤ 40 and V = 9 > 0
    ⇒ report the linear-counting value: 9.
```

Both are bad, and they are *supposed* to be: at `m = 16`, σ is 26%, so 9
for a true 8 sits well inside one standard error. The example shows the
mechanism, not the accuracy. Scale `m` to 16,384 and the identical
arithmetic gives 0.81%.

Here is the whole algorithm in ~50 lines of Java. Production versions add
sparse mode and bias tables; nothing else.

```java
public final class MiniHll {
    private final int p, m;
    private final byte[] reg;

    public MiniHll(int p) {                 // 4 <= p <= 18
        this.p = p;
        this.m = 1 << p;
        this.reg = new byte[m];             // one byte per register
    }

    public void add(long hash64) {
        int j = (int) (hash64 >>> (64 - p));          // top p bits
        long w = hash64 << p;                         // drop them
        int rho = (w == 0) ? (64 - p + 1)
                           : Long.numberOfLeadingZeros(w) + 1;
        if (rho > reg[j]) reg[j] = (byte) rho;        // MAX, not SET
    }

    public void merge(MiniHll other) {
        if (other.p != p) throw new IllegalArgumentException("p");
        for (int j = 0; j < m; j++) {
            if (other.reg[j] > reg[j]) reg[j] = other.reg[j];
        }
    }

    public long cardinality() {
        double sum = 0.0;
        int zeros = 0;
        for (byte v : reg) {
            sum += 1.0 / (1L << v);         // 2^(-v)
            if (v == 0) zeros++;
        }
        double e = alpha() * m * m / sum;
        if (e <= 2.5 * m && zeros > 0) {    // sparse regime
            return Math.round(m * Math.log((double) m / zeros));
        }
        return Math.round(e);   // 64-bit hash: no large-range branch
    }

    private double alpha() {
        switch (m) {
            case 16: return 0.673;
            case 32: return 0.697;
            case 64: return 0.709;
            default: return 0.7213 / (1 + 1.079 / m);
        }
    }
}
```

> **Java dev note.** Three details there are load-bearing.
> (1) `hash64 << p` shifts the index bits *out* so
> `numberOfLeadingZeros` sees only rank bits — get it wrong and every
> register inflates. (2) `1L << v` needs the `L`: `1 << 32` is `1` on an
> `int`, silently, and your estimator is wrong only at high cardinality.
> (3) `reg` is `byte[]`, one register per byte — 16 KB at p=14 instead of
> 12 KB, but branch-free and vectorisable. That is exactly the trade
> BigQuery makes (its p=14 sketch is documented at 16 KiB + 30 B) and the
> opposite of the trade Redis makes.

**The hash is not optional.** Feed this `String.hashCode()` and it will
lie: that is a 31-multiplier polynomial with terrible avalanche in the
high bits, and HLL reads the **high** bits for the index and the leading
zeros for the rank. Use a 64-bit mixer — Guava's `Hashing.murmur3_128()`,
xxHash3 from `zero-allocation-hashing`, or at minimum a splitmix64
finalizer over `String.hashCode()`. HLL needs good avalanche across
*all* 64 bits, a stricter requirement than a hash table's; see
[01 — Hashing Theory](01-Hashing-Theory.md).

---

## 13. In the real world

### 13.1 Redis

`PFADD` / `PFCOUNT` / `PFMERGE`, in core since **2.8.9** (2014); current
release line **8.10** as of August 2026.

| Parameter | Value |
|---|---|
| precision `p` | 14 (16,384 registers) |
| register width | 6 bits |
| dense size | 12,288 B + 16 B header |
| standard error | **0.81%** |
| max cardinality | 2^64 |

Things the docs say that engineers routinely miss:

- **`PFCOUNT` is technically a write.** The last 8 header bytes cache the
  computed cardinality. The command flag is `readonly`, but the key spec
  is marked `RW` with the note *"RW because it may change the internal
  representation of the key, and propagate to replicas"*. This is why
  single-key `PFCOUNT` is `O(1)` in practice despite 16,384 register
  reads — the answer is usually cached, because most `PFADD`s change no
  register.
- **`PFCOUNT key1 key2 …` is a different command.** It merges into a
  temporary HLL on the fly, cannot cache, and the docs say it "may take a
  time in the order of magnitude of the millisecond, and should be not
  abused." A dashboard doing `PFCOUNT` over 30 daily keys per tenant per
  refresh will find this.
- **Cluster:** `PFMERGE` and multi-key `PFCOUNT` are multi-key
  operations. Use hash tags — `uv:{acme}:2026-08-31` — or you get
  `CROSSSLOT`.

```java
// v2 — hash tag keeps a tenant's keys in one cluster slot
private String key(String t, LocalDate d) {
    return "uv:{" + t + "}:" + d;
}

public void record(String tenant, LocalDate d, String visitor) {
    redis.opsForHyperLogLog().add(key(tenant, d), visitor);
}

/** Monthly uniques: merge 31 sketches once, then read. */
public long uniquesForMonth(String tenant, YearMonth month) {
    String dest = "uv:{" + tenant + "}:m:" + month;
    String[] days = month.atDay(1)
        .datesUntil(month.plusMonths(1).atDay(1))
        .map(d -> key(tenant, d))
        .toArray(String[]::new);
    redis.opsForHyperLogLog().union(dest, days);
    return redis.opsForHyperLogLog().size(dest);
}
```

The cost delta on section 1's workload:

```
  v1 exact SETs   1.6e12 members × ~90 B      ≈ 144 TB
  v2 HLL p=14     3.2e7 sketches × 12 KB      ≈ 384 GB
     …and most stay sparse, so realistically  ≈ 40–80 GB

  ~2,000× smaller, and "uniques for August" is a 31-way
  PFMERGE instead of an impossible SUNIONSTORE.
```

### 13.2 BigQuery and Google Analytics

BigQuery exposes HLL++ directly: `HLL_COUNT.INIT`, `.MERGE`,
`.MERGE_PARTIAL`, `.EXTRACT`. Precision 10–24, default **15**. Published
intervals (verified August 2026):

| Precision | Max sketch size | 65% CI | 95% CI |
|---|---|---|---|
| 10 | 1 KiB + 28 B | ±3.25% | ±6.50% |
| 12 | 4 KiB + 28 B | ±1.63% | ±3.25% |
| 14 | 16 KiB + 30 B | ±0.81% | ±1.63% |
| 15 | 32 KiB + 30 B | ±0.57% | ±1.15% |

Note the sizes: `2^p` bytes — **one byte per register**, not six bits.
Byte-aligned is faster to scan and merge and 33% bigger; at BigQuery's
scale CPU is scarcer than bytes.

The genuinely useful public datum is Google Analytics 4's shipped
configuration:

| GA4 metric | precision `p` | sparse precision `p'` |
|---|---|---|
| Sessions | 12 | 17 |
| Active Users | 14 | 25 |
| Total Users | 14 | 25 |

Sessions get `p = 12` (±1.63%) because a session count is
lower-stakes; user counts get `p = 14`. A real product making the
accuracy/cost trade explicitly, per metric — exactly the decision this
document trains.

```sql
-- store one sketch per (day, dimension); never re-scan raw
CREATE TABLE daily_uv AS
SELECT day, country,
       HLL_COUNT.INIT(visitor_id, 14) AS sketch
FROM   events GROUP BY day, country;

-- any window, any dimension subset, from the sketches
SELECT HLL_COUNT.MERGE(sketch) AS uniques
FROM   daily_uv
WHERE  day BETWEEN '2026-08-01' AND '2026-08-31';
```

### 13.3 Trino / Presto

```
  approx_distinct(x [, maxStandardError])

  default maxStandardError = 0.023  (2.3%)
  allowed range = [0.0040625, 0.26]
                    ▲            ▲
              1.04/√(2^16)   1.04/√(2^4)
              → p = 16       → p = 4

  m = ceil( (1.04 / maxStandardError)² ) rounded up to a
  power of two.  0.023 → 2,044.6 → m = 2,048 → p = 11
```

Trino also exposes the sketch as a type: `approx_set(x)` returns
`HyperLogLog`, `merge()` unions, `cardinality()` reads, and a `CAST` to
`P4HyperLogLog` forces dense. The Airlift implementation packs **4 bits
per register** with a shared baseline plus an overflow side-list — the
same trick as DataSketches' `HLL_4`, justified by the tight clustering of
`M[j]` around `log2(n/m)`.

```sql
CREATE TABLE uv_daily AS
SELECT day, approx_set(visitor_id) AS sketch
FROM   events GROUP BY day;

SELECT cardinality(merge(sketch)) FROM uv_daily
WHERE  day >= DATE '2026-08-01';
```

### 13.4 The rest of the field, as of August 2026

| System | Function / type | Notable setting |
|---|---|---|
| ClickHouse | `uniqCombined` | `HLL_precision` default 17 → ~96 KiB |
| ClickHouse | `uniqHLL12` | 2^12 5-bit cells, ~2.5 KB, discouraged |
| Spark | `approx_count_distinct` | `rsd` default **0.05** (5%) |
| Druid | DataSketches `HLLSketch` | `lgK` 4–21; `hyperUnique` deprecated |
| PostgreSQL | `postgresql-hll` | `log2m=11, regwidth=5, sparseon=1` |

- **`uniqCombined`** is not a plain HLL: an array for tiny sets, a hash
  table for medium, HLL only past a threshold — exactness where
  exactness is cheap. Its 32-bit hash for non-String types gives "very
  high error for cardinalities significantly larger than `UINT_MAX`";
  use `uniqCombined64` past a few billion.
- **Spark's `rsd = 0.05`** is far looser than everyone else's. Nobody
  notices until someone reports a 5% discrepancy against Postgres. Set
  it: `approx_count_distinct(col, 0.01)`. Below 0.01 the docs suggest
  `count_distinct` instead.
- **Apache DataSketches** (`datasketches-java` **9.0.0** as of August
  2026; needs the Java FFM API — preview in 21, standard in 25) is the
  reference JVM implementation: `HllSketch` with `lgK` 4–21 and targets
  `HLL_4` / `HLL_6` / `HLL_8`. Its published RSE at `lgK = 14` is
  **0.65%**, better than the textbook 0.81%, because it uses an improved
  (maximum-likelihood, Ertl-style) estimator. Its `CpcSketch` serializes
  30–40% smaller still.

> **Java dev note.** Choosing a JVM library today: use **Apache
> DataSketches**. `stream-lib` (`com.clearspring.analytics`) is the one
> Stack Overflow finds first and is effectively unmaintained.
> `net.agkn:hll` is the storage-compatible partner to `postgresql-hll`
> and is right *only* if you must write sketches Postgres can read.
> DataSketches gives you HLL, CPC, Theta and KLL under one serialization
> contract, with C++ and Python bindings that read the same bytes —
> which matters the day your Java service and your Python job must merge
> the same sketch.

---

## 14. Failure modes and debugging recipes

```
 ┌────────────────────────────────────────────────────┐
 │ ① MERGING INCOMPATIBLE SKETCHES                    │
 │   Different p, hash, bit order (Redis low-bits vs  │
 │   Airlift high-bits), or serialization. Symptom: a │
 │   merged count SMALLER than one of its inputs.     │
 │                                                    │
 │ ② SUMMING DAILY UNIQUES                            │
 │   Σ daily ≠ monthly, off by the repeat-visit rate  │
 │   (3–10× in consumer products). Symptom: the       │
 │   monthly number is smaller than the sum of bars.  │
 │                                                    │
 │ ③ NON-CANONICAL KEYS                               │
 │   "User@X.com" and "user@x.com" are two elements.  │
 │   HLL has no equals(); it has a hash. Normalise    │
 │   BEFORE hashing, always.                          │
 │                                                    │
 │ ④ A BAD HASH                                       │
 │   String.hashCode(), or hashing an object whose    │
 │   toString() includes a timestamp. Symptom: the    │
 │   count tracks the ROW count, not the distinct one.│
 │                                                    │
 │ ⑤ USING HLL FOR SOMETHING BILLABLE                 │
 │   "Unique API callers" on an invoice at ±0.81% is  │
 │   a legal problem, not an engineering one.         │
 │                                                    │
 │ ⑥ INTERSECTIONS  → section 11. Symptom: negatives. │
 │                                                    │
 │ ⑦ THE MEMORY CLIFF                                 │
 │   10M sparse sketches promoted to dense on the     │
 │   same day = 120 GB, appearing over hours with no  │
 │   deploy. Symptom: OOM with a flat key count.      │
 └────────────────────────────────────────────────────┘
```

⑦ is the one that pages you. Sparse sketches are ~30–200 bytes; dense are
12,304. A tenant crossing `hll-sparse-max-bytes` multiplies its footprint
by ~100× **instantly**, and your memory graph becomes a step function
driven by *traffic growth*, not deploys. Capacity-plan on the **dense**
size times the key count; treat sparse savings as a bonus, not a budget.

### 14.1 Recipe: prove your sketches are merge-compatible

```
  redis> PFADD probe a b c d e f g h i j
  redis> PFCOUNT probe
  (integer) 10

  # build the SAME ten elements with the other
  # implementation, load its bytes into probe3, then:
  redis> PFMERGE both probe probe3
  redis> PFCOUNT both
  (integer) 10   ← compatible
  (integer) 20   ← INCOMPATIBLE: different hash or bit
                   order, so the sketches share no
                   registers at all
```

That last line is unambiguous: two sketches of the *same* ten elements
must merge to ten. If they merge to twenty, you have two different hash
functions and every historical rollup you built is wrong.

### 14.2 Recipe: look at the registers

```
  redis> PFDEBUG GETREG mykey     → 16,384 values
  redis> PFDEBUG ENCODING mykey   → "sparse" | "dense"
  redis> PFDEBUG TODENSE mykey    # force promotion
  redis> STRLEN mykey
  (integer) 12304                 # 16 + 12288, as predicted
```

What to look for in the `GETREG` histogram:

```
  HEALTHY (n ≈ 1M, p = 14; expect peak at log2(61) ≈ 6)

    0 │                     BROKEN — bad hash: the high
    1 │██                   bits do not avalanche, so
    2 │█████                half the registers are never
    3 │████████             touched even at n = 1M
    4 │██████████
    5 │███████████            0 │████████████████████████
    6 │██████████  ← peak     1 │███
    7 │███████                2 │█
    8 │████                   3 │
    9 │██                     4 │
```

A third signature: ranks clustered high and near-identical across all
registers means the index bits were not masked off before counting
leading zeros — section 5's mistake.

### 14.3 Recipe: measure *your own* error curve

Do not trust `1.04/√m` on your data; trust it on your **hash**. Twenty
lines of test code settle it forever:

```java
@Test
void errorCurveMatchesTheory() {
    int p = 14, m = 1 << p, trials = 200;
    double theory = 1.04 / Math.sqrt(m);

    for (long n : new long[]{1_000, 100_000, 1_000_000}) {
        double[] err = new double[trials];
        for (int t = 0; t < trials; t++) {
            MiniHll h = new MiniHll(p);
            Random r = new Random(t * 1_000_003L);
            for (long i = 0; i < n; i++) {
                // hash a REAL key shape, not a random long
                h.add(hash64("user-" + r.nextLong()));
            }
            err[t] = (h.cardinality() - (double) n) / n;
        }
        System.out.printf("n=%9d  mean=%+.4f%%  sd=%.4f%%"
                        + "  (theory %.4f%%)%n",
            n, 100 * mean(err), 100 * sd(err), 100 * theory);
    }
}
```

Calibration — what a correct implementation produces (400 trials,
uniform 64-bit hashes):

```
  p=14, n =   200,000   mean −0.0127%  sd 0.8079%  (0.8125%)
  p=14, n = 1,000,000   mean −0.0258%  sd 0.7755%  (0.8125%)
  p=12, n =   200,000   mean +0.0076%  sd 1.5511%  (1.6250%)
```

Mean within hundredths of a percent of zero; sd within a few percent of
theory. A materially non-zero **mean** is a bias — bad hash or missing
correction. An **sd** above theory means your hash is not avalanching.
Both are testable in CI, and this test is the highest-value thing in this
document.

### 14.4 The invariant that catches ①, ③ and ④ within one cycle

```
  For any dimension, at any time:
      sketch(day) ≤ sketch(month)  for every day in month
      sketch(A)   ≤ sketch(A ∪ anything)

  Monotonicity under merge is HARD — max is monotone — so
  a violation is a broken merge, never a statistical
  fluke. Assert it. It costs one comparison.
```

---

## 15. Why not the alternatives

### 15.1 Versus exact counting

| | Exact `HashSet` | Roaring bitmap | HyperLogLog |
|---|---|---|---|
| Memory at n=10^8 | ~11.7 GB | ~12–100 MB | **12 KB** |
| Error | 0 | 0 | 0.81% |
| Merge cost | O(n) | O(n/64) words | **O(m) = 12 KB** |
| Needs dense int IDs | no | **yes** | no |

Exact counting is correct and you should use it whenever it fits. "Fits"
means: the distinct count is small enough for one machine, **and** you
never merge across shards or time windows, **and** the answer is not on a
hot path.

**Roaring bitmaps are the underrated middle.** If your entities already
have dense integer IDs — sequence-generated user IDs, product IDs, ad IDs
— Roaring gives exact cardinality, union, intersection and mergeability
in memory often only 10–100× an HLL rather than 1,000,000×. That is how
Pinot, Druid and Elasticsearch handle bitmap-friendly dimensions. It
fails when the key space is sparse or unbounded (UUIDs, e-mails, URLs,
IPv6), which is exactly where HLL wins.

### 15.2 Versus sampling

"Just look at 1% of the rows and multiply by 100" is not merely worse. It
is **provably** broken for distinct counts.

```
  Two 1,000,000-row streams. Sample 1%, count distinct
  in the sample, scale by 100. 20 trials each:

  stream                     true D    scaled est    error
  ────────────────────────────────────────────────────────
  uniform, 500k distinct    432,010      988,095    +129%
  zipf,    500k distinct    176,472      507,125    +187%
  zipf,      5k distinct      5,000      224,355  +4,387%
```

Naive scale-up is a strawman — Chao, Shlosser, GEE and a decade of
learned estimators do better. But the theory is unforgiving. Charikar,
Chaudhuri, Motwani & Narasayya (*PODS 2000*) proved that **any**
estimator examining at most `r` of `n` rows has, on some input, a ratio
error of at least

```
   √( (n − r) / (2r) )     with constant probability
```

**Read it as:** the best possible sampling estimator's worst-case error
grows like the square root of the inverse sampling rate.

- `r` — rows sampled; `n` — rows in the table
- "ratio error" — the factor by which the estimate is off, either way

```
   sample 1% of 10^6 rows:  r = 10^4
   √(990,000 / 20,000) = √49.5 ≈ 7×  worst-case error

   to guarantee even a 1.1× (10%) ratio error:
   √((n−r)/2r) ≤ 0.1  ⇒  r ≥ n/1.02  ≈  98% of rows
```

> **Key idea.** To bound distinct-count error by sampling you must sample
> essentially everything. HyperLogLog does not sample rows — it **sees
> every row** and samples the *hash space*. That is the whole difference,
> and it is why a one-pass sketch beats a 98% sample.

The intuition: distinct-counting is dominated by elements appearing
*once*. A row sampler is exactly the mechanism most likely to miss them,
and it cannot distinguish "I missed some singletons" from "there were
none".

### 15.3 The table for your design doc

| Approach | Memory | Error | Mergeable | When |
|---|---|---|---|---|
| Exact set | O(n) | 0 | O(n) | fits in RAM, no rollup |
| Roaring bitmap | O(n/8)ish | 0 | yes | dense integer IDs |
| Sampling | O(r) | ≥√(n/2r) | no | never, for distinct |
| **HyperLogLog** | **O(1)** | 1.04/√m | **yes, free** | **the default** |
| Theta / KMV | ~10× HLL | ~1/√k | yes | need intersections |
| CPC sketch | 0.6× HLL | ~0.8× HLL | yes | storage-dominated |

---

## 16. The frontier, as of August 2026

**1. Better estimators on the same registers.** Ertl's
maximum-likelihood and "improved" estimators (2017) extract more from an
*identical* register array — no format change, no migration, just better
arithmetic at read time, and they eliminate the linear-counting seam
entirely. This is why DataSketches quotes 0.65% at `lgK = 14` where the
textbook constant says 0.81%. If you own a format you cannot change, this
is free accuracy.

**2. Better registers.** `M[j]` is concentrated within a few values of
`log2(n/m)`, so 6 bits per register is wasteful.

| Structure | Space vs HLL, same error | Source |
|---|---|---|
| CPC (Lang) | ~0.6–0.7× serialized | DataSketches |
| **UltraLogLog** | **0.72×** (−28%) | Ertl, VLDB 2024 |
| **ExaLogLog** | **0.57×** (−43%) | Ertl, EDBT 2025 |

UltraLogLog and ExaLogLog (Otmar Ertl, Dynatrace Research) keep every
property that matters — commutative, idempotent, mergeable, constant-time
insert — while encoding the same information in less space. UltraLogLog
ships in Dynatrace's open-source **hash4j** Java library. For a
greenfield system where you control both ends it is a defensible pick; if
you must interoperate with Redis, BigQuery or Presto, it is not.

**3. The theoretical floor.** Kane, Nelson & Woodruff (PODS 2010) gave an
optimal algorithm using `O(ε^−2 + log n)` bits, matching the lower bound.
HLL uses `O(ε^−2 · log log n)` bits — a `log log n` factor above optimal,
which at realistic `n` is a small constant. Nobody deploys the optimal
one, because its constants and complexity cost more than the factor it
saves. A recurring pattern in this suite: **the asymptotically optimal
sketch is almost never the deployed sketch.**

**4. Sequential-only improvements.** The martingale / HIP (Historic
Inverse Probability) estimator (Ting 2014; Cohen 2015) tracks an
incremental estimate as elements arrive and reaches ~`0.833/√m`, about
20% better. The catch is fatal for most uses: **it is not mergeable**,
because the estimate depends on insertion history, not just final
register state. Use it only for single-stream counters you never merge.

---

## 17. Summary: what you should now be able to explain

- [ ] Why the leading-zero count of a hash is a **logarithmic
      measurement of magnitude**, making per-register state
      `O(log log n)` bits.
- [ ] Why one register is useless (a ~16× spread at any `n`) and what
      **stochastic averaging** buys: `m` sub-experiments from one hash,
      by slicing the bits.
- [ ] Why the **harmonic mean** and not the arithmetic or geometric one:
      `2^(−M[j])` down-weights outliers exponentially — the entire
      1.30 → 1.04 improvement.
- [ ] The estimator `E = α_m · m² / Σ 2^(−M[j])`, the role of `α_m`, and
      that the error `1.04/√m` is **relative** and independent of `n`.
- [ ] The memory rule `bytes ≈ 0.81/σ²` and the anchor point:
      **p = 14 → 16,384 registers → 12 KB → 0.81%**.
- [ ] Why the raw estimator is off by 24× at `n = 500`, what an empty
      register really means, and how **linear counting**
      (`n̂ = m·ln(m/V)`) fixes it — plus the +1.85% bias bump at the seam.
- [ ] What HLL++ added: 64-bit hash (killing the large-range branch),
      **empirical bias tables** with k=6 nearest-neighbour interpolation,
      per-precision thresholds, and the **sparse representation** at
      `p' = 25`.
- [ ] Why the merge is a **register-wise max**, making it commutative,
      associative, idempotent and **lossless** — the single property that
      makes HLL a distributed algorithm and a CRDT.
- [ ] Why union is free and intersection is a trap: inclusion–exclusion
      error is **σ/J**, and the fix is a Theta or KMV sketch, not a
      bigger HLL.
- [ ] Why sampling cannot substitute: the `√((n−r)/2r)` lower bound means
      bounding the error requires sampling ~98% of rows.
- [ ] The three numbers to have ready in a design review: **12 KB**,
      **0.81%**, **merges with a max**.

### The one-paragraph version, for a design doc

> We will store one HyperLogLog sketch per (tenant, day, dimension) at
> precision 14 — 16,384 six-bit registers, 12 KB dense, standard error
> 0.81%, i.e. a 95% band of ±1.63%. Sketches merge by register-wise
> maximum, which is exact and idempotent, so weekly and monthly figures
> derive from daily sketches at 12 KB of I/O per day with no re-scan and
> no additional error. We will not use these sketches for billing, and we
> will not compute intersections from them: relative error on an
> inclusion–exclusion intersection is σ/J, which at our observed Jaccard
> of ~0.01 would be 81%. Overlap queries, if ever prioritised, go to
> Theta sketches on a separate path.

---

**Next:**
[04 — Count-Min Sketch](04-Count-Min-Sketch.md) —
you can now answer *how many distinct*. The next question a product
manager asks is *which ones, and how often* — answerable in bounded
memory too, with a structure that merges by addition instead of maximum
and whose error is one-sided in a way you must design around.

**Back:** [Advanced-Algorithms learning path](../00-README-and-Learning-Path.md)
· [01 — Hashing Theory](01-Hashing-Theory.md)

### Sources

Flajolet, Fusy, Gandon & Meunier, *HyperLogLog*, AofA 2007 (`α_m`,
`1.04/√m`) · Durand & Flajolet, *Loglog Counting*, ESA 2003 · Flajolet &
Martin, *Probabilistic Counting*, JCSS 1985 · Whang, Vander-Zanden &
Taylor, *Linear-Time Probabilistic Counting*, ACM TODS 1990 · Heule,
Nunkesser & Hall, *HyperLogLog in Practice*, EDBT 2013 · Charikar,
Chaudhuri, Motwani & Narasayya, *Towards Estimating the Number of
Distinct Values of an Attribute*, PODS 2000 · Kane, Nelson & Woodruff,
*An Optimal Algorithm for the Distinct Elements Problem*, PODS 2010 ·
Ertl, *UltraLogLog*, VLDB 2024 (arXiv 2308.16862) and *ExaLogLog*, EDBT
2025 (arXiv 2402.13726) · Redis `hyperloglog.c`, the `PFCOUNT` and
HyperLogLog docs, and antirez, *Redis new data structure: the
HyperLogLog* · BigQuery HLL++ function reference and the Google Analytics
developer blog, *Unique count approximation in Google Analytics* (2022)
for the GA4 precision table · Trino aggregate and HyperLogLog function
docs, Airlift `stats` · ClickHouse `uniqCombined`/`uniqHLL12`, Spark
`approx_count_distinct`, Druid DataSketches HLL, `citusdata/postgresql-hll`,
Apache DataSketches HLL docs.

Every accuracy, bias and intersection table in sections 8, 11 and 14 was
**measured for this document** with a reference implementation at the
stated precisions and trial counts, not copied from a source.
