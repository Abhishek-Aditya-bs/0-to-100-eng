# The Streaming Model and Sublinear Algorithms

> **Where this sits.** Sixth document in **Advanced-Algorithms**, Part 1
> (Probabilistic and Streaming), and the one that explains *why the other
> five exist*. Doc [01](01-Hashing-Theory.md) gave you hash families,
> [02](02-Bloom-Filters-and-Variants.md) answered membership,
> [03](03-HyperLogLog.md) cardinality, [04](04-Count-Min-Sketch.md)
> frequency. Those are *point solutions*. This doc gives the **theory that
> predicts which point solutions can exist**, so the next time somebody
> asks for "exact distinct users per minute in 64 MB" you can say *no, and
> here is the proof* instead of *let me try Redis*.
>
> You get: the formal one-pass model; cash register versus turnstile and
> why it silently invalidates half the sketches you know; lower bounds
> derived from one-way communication complexity with the reductions
> written out; the AMS tug-of-war sketch for `F₂` derived from nothing;
> reservoir sampling proved by induction then made 8,000× cheaper with a
> geometric skip; weighted and stratified variants with the estimator
> arithmetic that makes them usable; exponential histograms for sliding
> windows; the linear-algebra view that explains *why* sketches merge; and
> a telemetry pipeline with real 2026 configs and real cost arithmetic.
>
> **Punchline:** the streaming model is a **budget with three axes** —
> passes, space, update time — and almost every exact answer costs `Ω(n)`
> space on one pass. Approximation is not a concession to laziness. It is
> the only thing on the other side of a theorem.

---

## 1. The felt problem: 2.4 GB/s, and exactly one look at it

You own the tracing pipeline. Steady state, measured last quarter:

```
  SPAN FIREHOSE, ONE REGION
  ────────────────────────────────────────────────
  peak span rate        2,000,000 spans / second
  mean serialized span  1.2 KB (OTLP protobuf)
  wire volume           2.4 GB / second → 207 TB/day
  30-day retention      6.2 PB raw → 777 TB at 8:1
  S3 Standard storage   ≈ USD 17,900 / month
  ingest + index compute  3–10× the storage line
```

**Read it as:** storing the raw stream is USD 18k a month; *indexing* it
so somebody can query it is USD 50k–180k a month, before any query runs.

Now the questions on-call actually asks at 03:00:

1. How many **distinct** users hit checkout in the last minute?
2. What is the **p99** of `POST /orders` right now?
3. Which **five routes** are eating the thread pool?
4. Show me **one actual slow trace**, so I can read it.
5. Is the load **skewed** onto one shard, or genuinely spread?

None of those needs 6.2 PB. Four need a few kilobytes of state. One needs
exactly one span tree out of 172 billion, chosen to be interesting.

And the constraint that makes it hard: **the data goes past once.** The
producer is 40,000 JVMs that will not replay. The collector has 4 GB of
container memory and a 30-second decision budget. There is no "second
pass" because there is no *place* to put the first pass.

```
  WHERE THE STREAM CAN LIVE, AND WHAT IT COSTS
  ──────────────────────────────────────────────
  L1 / L2 cache   ~1 MB     ~1 ns    the sketch
  LLC             ~64 MB    ~20 ns   the sketch
  DRAM            ~64 GB    ~80 ns   the buffer
  NVMe            ~4 TB     ~80 µs   the spool
  S3 / object     ∞         ~30 ms   the archive
  ──────────────────────────────────────────────
  A 12 KB HyperLogLog lives in L2 forever.
  A 6.2 PB day lives in S3, 30 ms from every answer.
```

**Read it as:** the discipline exists because the ratio between the top
row and the bottom row is ~10^9 in size and ~10^7 in latency. Structures
in the top two rows answer at line rate; everything else at human rate.

> **Java dev note.** Same reasoning as Caffeine beating a Redis lookup,
> and the same reason Caffeine's TinyLFU admission filter is a *sketch*
> rather than a map: it is a 4-bit Count-Min sized so the admission
> decision stays in L2 while the entries live in heap. The sketch is fast
> *because* it is wrong by a bounded amount.

---

## 2. The idea in one picture: the model itself

```
                THE DATA STREAM MODEL
  ┌────────────────────────────────────────────────┐
  │   σ = ⟨ e₁ , e₂ , e₃ , … , e_m ⟩               │
  │        │    │    │          │                  │
  │        ▼    ▼    ▼          ▼                  │
  │      ┌──────────────────────┐                  │
  │      │  ALGORITHM           │                  │
  │      │  memory: s bits      │  s ≪ m, s ≪ n    │
  │      │  update time: t      │                  │
  │      └──────────────────────┘                  │
  │                 │                              │
  │                 ▼                              │
  │            answer  f̂(σ)                        │
  │       |f̂ − f| ≤ ε·f   w.p. ≥ 1 − δ             │
  └────────────────────────────────────────────────┘
    no rewind · no storing σ · no choosing order
```

Five knobs. Every paper is a point in this space; so is every production
decision.

| Knob | Symbol | Typical production value |
|---|---|---|
| Passes | `p` | 1 (online), 2 (spill-to-disk batch) |
| Space | `s` | 12 KB – 4 GB |
| Update time | `t` | 5 ns – 2 µs per element |
| Rel. error | `ε` | 0.005 – 0.05 |
| Fail prob. | `δ` | 10⁻³ – 10⁻⁶ |

- `σ` (sigma) — the stream, an ordered sequence of `m` updates
- `n` — size of the *universe* of possible keys, not the stream length
- `m` — stream length: how many updates arrived
- `ε` (epsilon) — relative error tolerated; `δ` (delta) — probability the
  algorithm is allowed to blow that budget

> **Key idea.** `n` and `m` are different and confusing them is the most
> common reading error in this literature. `n` = how many distinct keys
> *could* exist (2^128 for a trace ID). `m` = how many events arrived.
> "Sublinear space" almost always means sublinear in `n`.

### 2.1 The frequency-vector reframe

Stop thinking about a sequence of events; think about a vector updated in
place. This reframe pays for itself three times: it makes the lower bounds
statable (§4), AMS derivable in six lines (§6), and "why do sketches
merge" a one-line fact about linear maps (§10).

```
  a ∈ ℝⁿ   the frequency vector, one slot per key, a = 0
  update (i, c)  means   a[i] ← a[i] + c

    F₀ = |{ i : a[i] ≠ 0 }|      distinct keys
    F₁ = Σ_i a[i]                total count
    F₂ = Σ_i a[i]²               the "surprise number"
    F_k = Σ_i a[i]^k             k-th frequency moment
    F∞ = max_i a[i]              heaviest hitter
    ‖a‖₁ = Σ_i |a[i]|            ‖a‖₂ = √F₂

  stream: A A B A C B A D A B     (m = 10)
       a = [ 5 , 3 , 1 , 1 , 0 , 0 , … ]   (n ≈ 10⁶)
       F₀ = 4   F₁ = 10   F₂ = 36   F∞ = 5   ‖a‖₂ = 6
```

**Read it as:** the stream is a sequence of increments to an enormous,
mostly-zero vector you may not materialise, and every query is a function
of that vector.

- `a[i]` — running count (or weight) of key `i`
- `c` — weight of a single update; `1` for "one event", but can be bytes,
  cents, or `−1` for a retraction
- `F_k` — the naming is from Alon, Matias and Szegedy (STOC 1996) and is
  universal in the literature

---

## 3. Cash register, turnstile, and why the model is a contract

The most consequential thing you decide about a stream is what kinds of
update it contains. This decides which structures are *legal*, not merely
which are fast.

| Model | Updates | `a[i]` invariant |
|---|---|---|
| Time series | `a[i] ← c`, `i` increasing | overwrite, ordered |
| Cash register | `a[i] += c`, `c > 0` | monotone up |
| Strict turnstile | `a[i] += c`, any sign | `a[i] ≥ 0` always |
| General turnstile | `a[i] += c`, any sign | may go negative |

**Read it as:** a cash register is a till that only takes money; a
turnstile counts people in *and* out, so the count can fall.

```
  WHAT YOUR REAL STREAMS ACTUALLY ARE
  ────────────────────────────────────────────────
  HTTP access log                 cash register
  Kafka topic, no compaction      cash register
  Kafka compacted topic + tombs.  strict turnstile
  CDC / Debezium, Flink retract   general turnstile
  Session open + session close    strict turnstile
  Bank ledger with reversals      general turnstile
  Sliding window "last 5 minutes" turnstile in disguise
```

The last line is the trap. A sliding window is a turnstile stream whose
deletions are implicit: at time `t` the element from `t − W` is silently
removed. Nobody sends you that delete. Manufacturing it is all of §9.

| Structure | Cash reg. | Strict turnst. | General |
|---|---|---|---|
| Bloom filter | yes | no | no |
| Counting Bloom / cuckoo | yes | yes | no |
| HyperLogLog | yes | **no** | no |
| Count-Min (min est.) | yes | yes, weaker | **no** |
| Count-Sketch (median) | yes | yes | yes |
| AMS `F₂` | yes | yes | yes |
| Misra-Gries / Space-Saving | yes | **no** | no |
| Reservoir sample | yes | no | no |

> **Key idea.** HyperLogLog cannot handle deletions *at all* — a register
> holds a running maximum and you cannot un-maximise. If the ask is
> "distinct active sessions, decreasing when sessions end", HLL is the
> wrong shape of object and no tuning fixes it.

> **Java dev note.** In Kafka a `null` value on a compacted topic is a
> tombstone: `producer.send(new ProducerRecord<>(t, key, null))`. That is
> literally `a[key] ← 0`, a turnstile update. If a Kafka Streams topology
> feeds a compacted changelog into an HLL-backed state store and ever
> emits a tombstone, your cardinality is permanently wrong and
> monotonically increasing. Kafka has been KRaft-only since 4.0 and is at
> 4.3.1 as of June 2026; tombstone semantics have not changed.

---

## 4. What you cannot do: lower bounds from communication complexity

This is the section that changes how you argue in design reviews. "You
cannot count distinct users exactly in small memory" is not a heuristic.
It is a theorem with a whiteboard-sized proof.

### 4.1 The reduction template

Every bound below has the same three-line shape. Learn it once.

```
  STREAMING  →  ONE-WAY COMMUNICATION
  ────────────────────────────────────────────────
  Alice holds x. Bob holds y. They want f(x, y).
  Alice may send one message. Bob must answer.

  Suppose a 1-pass algorithm A uses s bits and
  computes f on the stream  σ(x) ++ σ(y).

    Alice: run A on σ(x). Send the s-bit memory image.
    Bob:   load it. Run A on σ(y). Read the answer.

  ⇒ they solved f with s bits of communication.
  ⇒ any Ω(L) one-way lower bound for f is an Ω(L)
    lower bound on the space s.
```

**Read it as:** memory in a streaming algorithm *is* a message from the
past to the future. If the future needs `L` bits about the past, the
algorithm must hold `L` bits. This is why "use a smarter data structure"
is not a rebuttal — the bound is on *information*, not cleverness.

- `f(x, y)` — the two-party function reduced from; `σ(x)` — a stream
  encoding of Alice's input; `++` — stream concatenation

### 4.2 INDEX kills exact distinct counting

**INDEX.** Alice has `x ∈ {0,1}^n`, Bob has `i ∈ [n]`, Bob must output
`x_i`, Alice speaks once. Randomized one-way complexity is `Ω(n)` — Alice
does not know which bit Bob wants, so any message shorter than `n` bits
loses information about some bit and an adversary picks that one.

```
  Alice: for each j with x_j = 1, feed key j to the stream.
         also send W = Σ_j x_j   (log n bits)
  Bob:   feed key i. Read F₀.

         F₀ = W      if x_i = 1  (i already present)
         F₀ = W + 1  if x_i = 0  (i is new)

  ⇒ Bob recovers x_i.  ⇒ s + log n = Ω(n) ⇒ s = Ω(n).
```

**Read it as:** a structure reporting distinct-count exactly is a
structure remembering, for every possible key, whether it was in the
stream. That is a bitmap of the universe. There is no way around it.

That is exactly the 400 GB Redis `SET` from doc
[03](03-HyperLogLog.md). The 12 KB HyperLogLog is not a shortcut past
this theorem; it answers a strictly weaker question. The same reduction
kills exact membership (Bloom filters *must* have false positives), exact
heavy hitters, and exact median.

### 4.3 DISJ kills the high moments

**Set disjointness.** Alice has `S ⊆ [n]`, Bob has `T ⊆ [n]`; is
`S ∩ T = ∅`? Randomized complexity is `Ω(n)` — and unlike INDEX this
holds for *any* number of rounds (Kalyanasundaram-Schnitger 1992;
Razborov 1992). That is what also rules out multi-pass algorithms.

```
  Alice streams S. Bob streams T.
  disjoint:      every a[i] ∈ {0,1},  F_k = |S| + |T|
  intersecting:  some a[i] = 2
                 F_k ≥ |S| + |T| + 2^k − 2

  For k ≥ 3 the gap is large enough that a good
  approximation of F_k decides DISJ.
```

**Read it as:** high moments amplify a single collision so loudly that
estimating them is as hard as detecting it, which is as hard as sending
the whole set. The refined bound (Bar-Yossef-Jayram-Kumar-Sivakumar 2004;
Chakrabarti-Khot-Sun 2003) is `Ω(n^(1−2/k))` for `k > 2`, matched up to
logs by Indyk-Woodruff 2005.

Notice `k = 2` sits exactly on the boundary: `n^(1−2/2) = n⁰ = 1`. Not a
coincidence — `F₂` is the largest moment estimable in polylog space, and
§6 shows how.

### 4.4 GAP-HAMMING kills the `1/ε²` you hoped to shave

**GHD.** Alice and Bob hold `x, y ∈ {0,1}^n`; decide whether the Hamming
distance is `≥ n/2 + √n` or `≤ n/2 − √n`. Indyk and Woodruff (FOCS 2003)
introduced it precisely to bound distinct elements; Chakrabarti and Regev
(STOC 2011) proved the tight `Ω(n)` multi-round bound after eight years
of it being open.

```
  GHD with n = 1/ε²  ⇒  Ω(1/ε²) bits for a (1±ε)
                        approximation of F₀ and F₂.
```

**Read it as:** the `1/ε²` in every sketch you have ever sized is a
floor, not slack in the analysis. Halving the error costs 4× the memory,
forever, in every structure, and no future paper will fix it.

This is the most practically useful bound here, because it turns "can we
get 1% instead of 2%?" into arithmetic: **2% → 1% is 4× the sketch.**

### 4.5 The map of what survives

| Query | 1-pass exact | 1-pass (1 ± ε) |
|---|---|---|
| `F₁` (count, sum) | `O(log m)` | trivial |
| `F₀` (distinct) | `Θ(n)` bits | `Θ(ε⁻² + log n)` |
| `F₂` (L2, skew) | `Ω(n)` | `Θ̃(ε⁻² log(nm))` |
| `F_k`, `k > 2` | `Ω(n)` | `Θ̃(n^(1−2/k))` |
| `F∞` (max freq) | `Ω(n)` | no `o(n)` mult. apx |
| exact median | `Ω(n)` | `O(ε⁻¹ log log δ⁻¹)` |
| ε-heavy hitters | — | `O(ε⁻¹)` counters |

- `Θ̃` — asymptotics hiding polylogarithmic factors
- `F₀` upper bound: Kane, Nelson, Woodruff (PODS 2010), first to match
  `Ω(ε⁻² + log n)` exactly; median row: KLL (FOCS 2016), covered in
  [05-Quantile-Sketches](05-Quantile-Sketches.md)

```
                     EXACT
                       │
      Ω(n) ────────────┼──────────── Ω(n)
       │        (empty region)        │
  DETERMINISTIC ───────┼──────── RANDOMIZED
       │   Misra-Gries │  AMS, HLL, CM,│
       │   and little  │  KLL, reservoir
       └──────else─────┼───────────────┘
                   APPROXIMATE
              polylog(n) is possible
```

**Read it as:** you must give up *both* exactness and determinism to
reach the polylog corner. Giving up one buys almost nothing — the
deterministic-approximate quadrant holds Misra-Gries and very little else.

---

## 5. What *is* solvable in small space

```
  EXACT IN O(log m) BITS, ONE PASS, NO RANDOMNESS
  ────────────────────────────────────────────────
  COUNT     c ← c + 1        MIN/MAX  m ← min(m, x)
  SUM       s ← s + x        MEAN     keep (s, c)
  VARIANCE  keep (n, mean, M2) — Welford
  ANY monoid: fold with an associative op
```

These are the *distributive* and *algebraic* aggregates of the data-cube
taxonomy (Gray et al. 1997): functions whose partial results compose with
a fixed-size combiner. Everything hard in streaming is a *holistic*
aggregate — distinct, median, top-k, mode — where no fixed-size
intermediate suffices.

**Misra-Gries is the one deterministic exception**, and worth knowing for
exactly that reason:

```
  MISRA-GRIES, k counters
  ─────────────────────────────────────────────
  on item x:
    if x has a counter:   count[x] += 1
    elif |counters| < k:  count[x] = 1
    else:                 decrement ALL counters by 1
                          drop any that hit 0

  guarantee:  a[i] − m/(k+1)  ≤  ĉ[i]  ≤  a[i]
```

**Read it as:** Misra-Gries *under*-estimates by at most `m/(k+1)`, with
no randomness and no failure probability — the mirror image of Count-Min,
which over-estimates by at most `ε·m` and can fail.

- `ĉ[i]` — reported count for key `i`; `k` — counters allocated

Set `k = 1/ε − 1` for a deterministic `ε·m`-accurate estimator in
`O(1/ε)` counters, mergeable (Agarwal et al., PODS 2012), no hashing. Its
price: the decrement is `O(k)` naively — Space-Saving (Metwally et al.
2005) fixes that with a Stream-Summary, and is what Redis `TOPK` ships.

### 5.1 The uncomfortable theorem: turnstile ⇒ linear sketch

> **Key idea.** Li, Nguyen and Woodruff (STOC 2014) showed that for
> *general turnstile* streams, any one-pass algorithm can — under
> reasonable conditions, notably that it work for arbitrarily long
> adversarial update sequences — be simulated by a **linear sketch** with
> the same space up to log factors.

If your stream has deletions there is essentially nothing to invent
beyond "multiply the frequency vector by a random matrix". Count-Min,
Count-Sketch, AMS and JL are not four ideas; they are four matrices.

The important corollary is negative: this is **false for insertion-only
streams**. HyperLogLog is not a linear sketch and beats every linear
sketch for `F₀` — linear sketching needs `Ω(ε⁻² log n)` bits, while HLL
and the optimal KNW algorithm achieve `O(ε⁻² + log n)`. That `log n`
saving is why a 12 KB HLL exists and a 12 KB linear `F₀` sketch does not.

```
  WHEN TO REACH FOR WHICH FAMILY
  ────────────────────────────────────────────
  deletions present  → linear sketch, no choice
  insert-only, F₀    → HLL family, beats linear
  insert-only, freq  → MG/Space-Saving beats CM
                       on counters-per-ε
  insert-only, quant → KLL, not a linear sketch
```

> **Java dev note.** `java.util.stream.Collector<T,A,R>` has exactly the
> right shape: `supplier` (empty state), `accumulator` (update),
> `combiner` (merge), `finisher` (estimate). A streaming sketch *is* a
> `Collector` whose accumulator is `O(1)` and whose `A` is fixed-size.
> `Collectors.summingLong(...)` is an exact algebraic aggregate; a
> Count-Min collector is an approximate holistic one. The type signature
> does not change. Only the theorem does.

---

## 6. Frequency moments and the AMS sketch

### 6.1 What `F₂` measures, in production terms

| Reading | Meaning | Where you use it |
|---|---|---|
| `‖a‖₂²` | squared L2 norm | sketch error bounds |
| self-join size | `|A ⋈_key A|` | query planner estimates |
| "surprise number" | skew of the load | shard hot-spot alarm |

The skew reading earns its keep. Compare `F₂` against `F₁²/F₀`, which is
what `F₂` would be if the load were flat:

```
  skew ratio = F₂ · F₀ / F₁²

    = 1.0   perfectly uniform load across keys
    ≈ 1.2   healthy
    > 3     one or two keys own the machine
```

**Read it as:** by Cauchy-Schwarz, `F₁² ≤ F₀ · F₂` always, with equality
exactly when every non-zero `a[i]` is identical. So the ratio is `≥ 1`,
and its distance above 1 is a scale-free hot-spotting measure.

- Cauchy-Schwarz — `(Σ x·y)² ≤ (Σx²)(Σy²)`, applied with `x_i = a[i]`,
  `y_i = 1` on the support of `a`

You already have `F₀` from HyperLogLog and `F₁` from a counter. `F₂` is
the missing third of a shard-skew alarm costing a few kilobytes that
never touches the key space.

### 6.2 The tug-of-war estimator

Alon, Matias and Szegedy (STOC 1996, JCSS 1999) — the paper that created
the field — gave an estimator so simple it looks like a joke.

```
  AMS TUG-OF-WAR
  ─────────────────────────────────────────────
  pick a hash  h : [n] → { −1, +1 }
  keep one counter Z, initially 0
  on update (i, c):     Z ← Z + h(i) · c
  estimate of F₂:       Z²
```

**Read it as:** every key gets a random team, plus or minus. Each
occurrence pulls the rope toward its team. At the end, square how far the
rope moved.

- `h(i)` — a random sign, deterministic per key; `Z` — the rope position

```
      Z = Σ_i  h(i) · a[i]

      Z² = Σ_i Σ_j  h(i) h(j) a[i] a[j]
         = Σ_i h(i)² a[i]²         (the i = j terms)
           + Σ_{i≠j} h(i) h(j) a[i] a[j]
         = Σ_i a[i]²  +  cross terms     since h(i)² = 1

      E[h(i)h(j)] = 0  for i ≠ j   (pairwise indep.)
  ⇒   E[ Z² ] = Σ_i a[i]² = F₂
```

**Read it as:** the estimator is exactly unbiased. The cross terms are
not "small"; they are *zero in expectation*, a much stronger statement.

### 6.3 The variance, and why 4-wise independence is not optional

An unbiased estimator with unbounded variance is worthless. Compute the
fourth moment. A term of `E[Z⁴]` survives only if every index appears an
even number of times, since `E[h] = 0` and `h² = 1`:

```
  all four equal (i=j=k=l):     Σ_i a_i⁴
  two equal pairs (3 pairings): 3 · Σ_{i≠j} a_i² a_j²

  E[Z⁴] = Σ a_i⁴ + 3(F₂² − Σ a_i⁴) = 3F₂² − 2Σ a_i⁴
        ≤ 3 F₂²

  Var[Z²] = E[Z⁴] − (E[Z²])²  ≤  3F₂² − F₂²  =  2 F₂²
```

**Read it as:** one tug-of-war counter has variance at most twice the
square of the answer — standard deviation ~1.4× the answer itself. One
counter is useless. But the variance is *bounded*, so averaging works.

> **Key idea.** `E[h_i h_j h_k h_l] = 0` for all-distinct indices needs
> **4-wise independence**. Pairwise gives unbiasedness; 4-wise gives
> bounded variance. This is the canonical "how much independence do I
> actually need", whose ladder doc [01](01-Hashing-Theory.md) builds. In
> practice it comes from a degree-3 polynomial over a Mersenne-prime
> field, or from tabulation hashing (Thorup-Zhang) — four table lookups,
> which is what you want in a hot loop.

### 6.4 Median of means: from `Var ≤ 2F₂²` to `(ε, δ)`

```
  LAYER 1 — AVERAGE, to shrink variance
  s₁ counters Z₁ … Z_{s₁};  Y = (1/s₁) Σ_t Z_t²
     Var[Y] ≤ 2F₂² / s₁

  Chebyshev: P(|Y − F₂| ≥ εF₂) ≤ Var[Y]/(εF₂)²
                               ≤ 2/(s₁ε²)
  choose s₁ = 6/ε²   ⇒  failure prob ≤ 1/3

  LAYER 2 — MEDIAN, to shrink failure probability
  s₂ = 12·ln(1/δ) independent copies; report the median.
  Chernoff: median is bad only if > half the copies are
  bad, each independently w.p. ≤ 1/3   ⇒  P(fail) ≤ δ
```

**Read it as:** averaging turns "usually within a constant factor" into
"usually within `ε`"; the median turns "usually" into "with probability
`1 − δ`". Every sketch in this suite uses this exact two-layer pattern.

- `s₁` controls `ε`; `s₂` controls `δ`; Chebyshev
  (`P(|X − μ| ≥ kσ) ≤ 1/k²`) is derived in the
  [concentration doc](../../Mathematics-and-Statistics/Part-3-Probability/17-Expectation-Variance-and-Concentration.md)

```
  ε = 0.05, δ = 0.01:
    s₁ = 6/0.0025             = 2,400 counters
    s₂ = 12·ln(100) ≈ 12·4.6  =    56 groups
    total 134,400 counters × 8 B  ≈ 1.05 MB
```

Honest, and bigger than people expect. Textbook constants are loose;
production uses `s₁ ≈ 1/ε²`, `s₂ ≈ 2 log(1/δ)` and *measures the real
error curve* — a 16 × 32 = 512-counter AMS at 4 KB routinely delivers 5%.
**Measure your own error curve.** That advice appears in every doc in this
part because it is the only advice that survives contact.

```java
final class AmsF2 {
    private final long[] z;               // s1 * s2
    private final int s1, s2;
    private final Tabulation4Wise[] h;    // 4-wise signs

    void update(long key, long delta) {
        for (int t = 0; t < z.length; t++)
            z[t] += h[t].sign(key) * delta;    // +1 or -1
    }

    double estimate() {
        double[] group = new double[s2];
        for (int g = 0; g < s2; g++) {
            double sum = 0;
            for (int j = 0; j < s1; j++) {
                double v = z[g * s1 + j];
                sum += v * v;                  // square first
            }
            group[g] = sum / s1;               // then average
        }
        Arrays.sort(group);
        return group[s2 / 2];                  // then median
    }
}
```

> **Java dev note.** `update` is `s1*s2` counter touches per event — 512
> sequential `long` writes at 4 KB is two L1 lines of traffic and
> vectorises cleanly, but it is not free at 2 M events/sec (~120 ns/update
> measured, capping one core near 8 M events/sec). The standard trick is
> deriving all signs by slicing one 64-bit hash, trading independence for
> a single hash call.

### 6.5 Worked micro-example with small honest numbers

Take `a = (5, 3, 2, 1)` over keys A, B, C, D, so `F₂ = 25+9+4+1 = 39`.

**Run 1 — four sign vectors that happen to be orthogonal.**

```
  signs                Z             Z²
  ─────────────────────────────────────────
  (+,+,−,−)   5+3−2−1 =  5           25
  (+,−,+,−)   5−3+2−1 =  3            9
  (+,−,−,+)   5−3−2+1 =  1            1
  (+,+,+,+)   5+3+2+1 = 11          121
  ─────────────────────────────────────────
  mean of Z²  = 156 / 4 = 39   ← exactly F₂
```

Why exactly? For pair (A,B) the sign products across the four rows are
`+, −, −, +`, summing to zero — and so for all six pairs. These rows form
a 4×4 Hadamard matrix, so cross terms are zero *in this sample*, not
merely in expectation. The estimator at its theoretical best.

**Run 2 — four sign vectors drawn at random, as actually happens.**

```
  signs                Z             Z²
  ─────────────────────────────────────────
  (+,+,+,−)   5+3+2−1 =  9           81
  (+,+,−,+)   5+3−2+1 =  7           49
  (−,+,+,+)  −5+3+2+1 =  1            1
  (+,+,+,+)   5+3+2+1 = 11          121
  ─────────────────────────────────────────
  mean of Z²  = 252 / 4 = 63   ← 62% over
```

Three lessons theory does not deliver as hard:

1. **A single counter is nearly information-free.** The four `Z²` values
   span 1 to 121 against a true 39 — 39× under, 3.1× over.
2. **The bad draw is bad because signs correlate.** All four rows gave A
   and B the same sign, so their `2·a_A·a_B = 30` cross term never
   cancelled. At `s₁ = 4` you are one unlucky seed from 60% error; at
   `s₁ = 2400` you are not.
3. **Average squares, never square averages.** Here `mean(Z) = 7` and
   `7² = 49 ≠ 63`. The estimator is `mean(Z²)` and the order matters.

> **Java dev note.** That last point is the same bug as averaging p99s
> across pods: `mean(f(x)) ≠ f(mean(x))` for non-linear `f`, and both the
> AMS estimator and a latency percentile are non-linear. If you have seen
> a Micrometer `DistributionSummary` publish `p99` per instance and a
> dashboard average them, you have seen this exact error. The fix is the
> same in both cases: **merge the state, then compute the statistic.**

### 6.6 What you do with `F₂` on a Tuesday

```
  SHARD SKEW ALARM, 16 KB of state per shard
  ────────────────────────────────────────────────
  per shard, per 60 s window keep:
     HLL (12 KB) → F₀    counter (8 B) → F₁
     AMS (4 KB)  → F₂
  skew = F₂ · F₀ / F₁²
  alert when skew > 3.0 for 3 consecutive windows
  ────────────────────────────────────────────────
  1,000 shards = 16 MB total.
```

This catches what top-K misses entirely: a shard with 200 moderately hot
keys rather than 2 very hot ones. Top-K says "nothing is hot". `F₂` says
the load is 4× more concentrated than uniform, which it is.

---

## 7. Distinct elements: the bound and the matching algorithm

```
  F₀, one pass, (1 ± ε), success probability 2/3:

    LOWER  Ω( ε⁻² + log n )   Woodruff 2004 (ε⁻²)
                              Alon-Matias-Szegedy (log n)
    UPPER  O( ε⁻² + log n )   Kane, Nelson, Woodruff
                              PODS 2010
```

**Read it as:** the distinct-elements problem is *closed*. Flajolet-Martin
(FOCS 1983) to KNW (2010) is 27 years and there is no asymptotic
improvement left. Anything new is a constant factor or an engineering
property — mergeability, sparse encoding — which is exactly what
HyperLogLog++ and successors are.

| Term | Why it is there | What it looks like |
|---|---|---|
| `ε⁻²` | GAP-HAMMING (§4.4) | the register array |
| `log n` | must be able to name a key | the hash width |

```
  HLL at precision p: m = 2^p registers, 6 bits each
     standard error ≈ 1.04 / √m
  want ε = 0.01 ⇒ √m = 104 ⇒ m ≈ 10,816 ⇒ p = 14
     16,384 × 6 / 8 = 12,288 bytes ≈ 12 KB
```

HLL's memory is `Θ(ε⁻² log log n)` — the extra `log log n` is the 6 bits
per register, since a leading-zero count never exceeds ~64. KNW removes
that factor with a far more intricate construction, and essentially
nobody ships it, because 6 bits is already tiny and HLL merges trivially.
**The optimal algorithm is not the deployed algorithm, and that is a
rational choice.**

**CVM**, the algorithm for the textbook. Chakraborty, Vinodchandran and
Meel (ESA 2022 / arXiv:2301.10191) gave a distinct-count estimator with no
derandomisation machinery at all — Knuth wrote it up, Quanta covered it in
May 2024:

```
  p ← 1  (keep probability);  B ← ∅  (buffer, capacity s)
  for each element x:
      remove x from B if present
      with probability p: insert x into B
      if |B| = s:
          delete each element of B independently w.p. 1/2
          p ← p / 2
  estimate:  |B| / p
```

**Read it as:** keep a sample of the *distinct keys* at a probability you
halve whenever the buffer fills, then scale back up — reservoir logic
applied to the support of `a` rather than to the stream. `|B|/p` is the
Horvitz-Thompson estimator of §8.5, unbiased by construction.

Why it matters: the buffer holds **actual keys**, so you can ask
follow-ups ("give me 50 of those users"). Why it does not displace HLL:
`O(ε⁻² log(1/δ))` full keys at 16–128 bytes each dwarfs 12 KB, and
merging two CVM buffers is awkward next to HLL's register-wise max. A
beautiful pedagogical algorithm and a mediocre production one.

---

## 8. Sampling from a stream

A sketch answers **one pre-declared question** cheaply. A sample answers
**any question you think of later**, less cheaply.

| Property | Sketch | Sample |
|---|---|---|
| Question fixed in advance | yes | no |
| Space for `ε` on one query | `ε⁻²` counters | `ε⁻²` items |
| Novel query after the fact | impossible | yes |
| Returns real records | no | **yes** |
| Error type | approximation | sampling |

Question 4 in §1 — "show me one actual slow trace" — is unanswerable by
any sketch at any budget. That is why every telemetry pipeline runs both.

### 8.1 Algorithm R, and its proof

Keep a uniform random sample of `k` items from a stream of unknown,
unbounded length, in `O(k)` space, one pass.

```java
final Object[] res = new Object[k];
int n = 0;                              // items seen

void offer(Object x) {
    if (n < k) {
        res[n] = x;                     // fill phase
    } else {
        int j = rnd.nextInt(n + 1);     // 0 .. n inclusive
        if (j < k) res[j] = x;          // accept w.p. k/(n+1)
    }
    n++;
}
```

Vitter (ACM TOMS 1985) calls this Algorithm R. Twelve lines. The proof
you should be able to reproduce on demand:

**Claim.** After `n ≥ k` items, each of the `n` items is in the reservoir
with probability exactly `k/n`.

**Base case.** `n = k`: all `k` are in, and `k/k = 1`. ✓

**Inductive step.** Assume the claim after `n`. Item `n+1` arrives.

```
  (a) The NEW item: accepted w.p. k/(n+1).          ✓

  (b) An OLD item i, currently in the reservoir:
      P(survive) = P(reject new)
                   + P(accept new) · P(i not evicted)
                 = (1 − k/(n+1)) + (k/(n+1))·((k−1)/k)
                 = (n+1−k)/(n+1) + (k−1)/(n+1)
                 = n / (n+1)

      P(i in R after n+1) = (k/n) · (n/(n+1))
                          = k/(n+1)                 ✓
```

**Read it as:** the probability of being in the reservoir decays exactly
as fast as the stream grows, and eviction is uniform over the `k` slots,
so the two effects compose to keep every item equally likely.

- `(k−1)/k` — probability the uniformly chosen eviction slot is not
  item `i`'s slot

**The stronger statement.** Every one of the `C(n,k)` size-`k` subsets is
equally likely, not merely every item. Pairwise uniformity would not let
you estimate a variance from the sample; Algorithm R gives full
exchangeability for free.

> **Java dev note.** `rnd.nextInt(n + 1)` — the `+ 1` is the entire
> correctness of the algorithm and is the most-reported reservoir bug in
> code review. `nextInt(n)` over-samples early items. Also use
> `ThreadLocalRandom.current()`, never a shared `java.util.Random`: its
> single `AtomicLong` seed becomes the hottest cache line in the process
> at 2 M events/sec, and the CAS contention surfaces as a mysterious 40%
> throughput cliff.

### 8.2 Algorithm L: stop calling the RNG

Algorithm R calls the RNG **once per element**. At 2 M events/sec that is
2 M RNG calls for a reservoir that changes maybe 100 times an hour.
Kim-Hung Li (ACM TOMS 1994) fixed it.

**The reframe.** Give item `i` a key `u_i ~ Uniform(0,1)`; keep the `k`
smallest keys. Distributionally identical to Algorithm R, but now you can
reason about *when the reservoir next changes*.

```
  Let W = the largest key in the reservoir
          (the k-th smallest key seen so far)

  The next item enters iff its key < W: probability W.
  ⇒ items skipped ~ Geometric(W)
  ⇒ S = ⌊ ln(U) / ln(1 − W) ⌋      U ~ Uniform(0,1)

  After a replacement the new W is the max of k keys
  uniform on (0, W):
  ⇒ W ← W · U'^(1/k)
```

**Read it as:** instead of flipping a coin per element, compute in one
step *how many elements to ignore*, then jump.

- `W` — the shrinking admission threshold; `S` — items to skip
- `U'^(1/k)` — distributed as the maximum of `k` uniforms on `(0,1)`

```java
// fill reservoir with first k items, then:
double w = Math.exp(Math.log(rnd.nextDouble()) / k);
long i = k;
while (true) {
    long skip = (long) Math.floor(
        Math.log(rnd.nextDouble()) / Math.log(1 - w));
    i += skip + 1;
    if (i >= N) break;                    // stream ended
    res[rnd.nextInt(k)] = itemAt(i);
    w *= Math.exp(Math.log(rnd.nextDouble()) / k);
}
```

Expected reservoir updates over a stream of length `N` is
`k · (1 + ln(N/k))`:

```
  N = 1,000,000,000    k = 10,000
  Algorithm R:  1.0 × 10⁹ RNG calls
  Algorithm L:  10⁴ · (1 + ln 10⁵) = 10⁴ · 12.5
             =  125,100 RNG calls        ⇒  ~8,000×
```

Li proves `O(k(1 + log(N/k)))` is optimal up to a constant.

The catch: Algorithm L wants to *skip*, so the consumer must be pull-based
(an iterator, a Kafka consumer you can advance). In a push pipeline you
keep a `skipRemaining` countdown instead: the fast path becomes a
decrement and a branch (~2 ns) rather than an RNG call and a modulo
(~12 ns). At 2 M events/sec that is 20 ms of CPU per second per core
recovered — real money at fleet scale.

> **Java dev note.** In a Netty or Reactor pipeline this is exactly the
> difference between per-message work and amortised work. `skipRemaining`
> is the same trick as Reactor's `request(n)` batching: don't negotiate
> per item, negotiate per batch, and let the fast path be a decrement.

### 8.3 Weighted reservoirs: the exponential race

Uniform sampling is wrong when items carry different importance — bytes,
revenue, error severity. Efraimidis and Spirakis (IPL 2006) gave
**A-Res**:

```
  for each item i with weight w_i > 0:
      u ← Uniform(0, 1)
      key_i ← u^(1 / w_i)
      keep the k items with the LARGEST keys
```

**Read it as:** raising a uniform to the power `1/w` pushes it toward 1 in
proportion to the weight, so heavy items reliably win the contest.

An equivalent formulation is easier to reason about and better behaved
numerically — the **exponential race**:

```
  e_i = − ln(u) / w_i  ~  Exponential(rate = w_i)
  keep the k items with the SMALLEST e_i
  P(item i wins the race) = w_i / Σ_j w_j
```

**Read it as:** give every item an exponential alarm clock whose rate is
its weight; the heaviest ring first. Same identity as the Gumbel-max
trick in ML sampling.

> **Java dev note.** `Math.pow(u, 1.0/w)` underflows to `0.0` for
> `w > ~10³` with small `u`, collapsing all heavy items to the same key
> and destroying the sample. Work in log space: `logKey = Math.log(u)/w`,
> keep the `k` largest. This is the weighted-reservoir log-sum-exp trick,
> and it is a real bug that ships — byte counts routinely exceed 10⁶.

### 8.4 The trap: A-Res is not probability-proportional-to-size

> **Key idea.** A-Res gives *weighted sampling without replacement in the
> successive-draws sense*: the first item drawn has probability
> `w_i / Σw`, the second comes from the remainder, and so on. It does
> **not** give inclusion probabilities `π_i = k · w_i / Σw`. For `k > 1`
> those differ, and not by a little.

With `k = 2` and weights `(10,1,1,1,1)`, the naive formula gives the heavy
item `2 · 10/14 = 1.43` — already impossible. Any item with
`w_i > Σw / k` is in the sample essentially always, and the naive
Horvitz-Thompson divisor is wrong for it. Compute "total bytes" with that
`π` and your estimate is biased; you will chase the discrepancy for days.

### 8.5 Horvitz-Thompson and VarOpt: the estimator that is right

```
  Ŝ(Q)  =  Σ_{ i ∈ sample ∩ Q }   w_i / π_i
```

**Read it as:** each sampled item stands in for `1/π_i` items like
itself. Sum the inflated weights of the sampled members of query set `Q`
for an unbiased estimate of the true total over `Q`.

- `Q` — the query subset, e.g. "spans from service `checkout`"
- `π_i` — probability item `i` is in the sample, which you must **store
  alongside the item**; this is the non-negotiable part
- unbiased: `E[Ŝ(Q)] = Σ_{i∈Q} w_i` for *every* `Q`

> **Key idea.** A sample without stored inclusion probabilities is not a
> sample; it is a pile of anecdotes. The most common defect in sampled
> telemetry is dropping the sampling rate at the point of sampling, then
> counting survivors as if they were the population. Every count is then
> off by exactly the factor you threw away.

**VarOpt** (Cohen, Duffield, Kaplan, Lund, Thorup, SODA 2009) makes this
rigorous for streams: a size-`k` sample plus adjusted weights such that
subset-sum estimates are unbiased for **every** subset, with **provably
minimal variance** over all designs of size `k`, degenerating to plain
reservoir sampling when all weights are 1. Apache DataSketches ships
`VarOptItemsSketch<T>` and `ReservoirItemsSketch<T>` in
`datasketches-java`, both mergeable across shards with *different* sample
sizes — the property that makes them usable in a distributed pipeline.

```java
VarOptItemsSketch<Span> s = VarOptItemsSketch.newInstance(1024);
s.update(span, span.durationNanos());   // weight = latency

double total = 0;                       // unbiased subset sum
for (var ws : s.getSketchSamples()) {
    if (ws.getItem().service().equals("checkout"))
        total += ws.getWeight();        // already HT-adjusted
}
```

> **Java dev note.** `getWeight()` returns the *adjusted* weight — VarOpt
> already divided by the inclusion probability. Divide again and you
> double-correct. A serialized `ReservoirItemsSketch` adds 32 bytes of
> header on top of the serialized items, so 1,024 spans at ~1.2 KB each is
> ~1.2 MB on the wire; that, not CPU, caps how many you ship per scrape.

### 8.6 Stratified sampling: where the real wins are

Uniform sampling of a heavy-tailed stream spends its budget on the head.
Errors are 0.1% of spans; a 1% uniform sample of 2 M spans/sec keeps
20,000 spans/sec of which ~20 are errors — enough to count, not enough to
debug any particular endpoint.

```
  ┌──────────────────────────────────────────────┐
  │  STRATIFIED RESERVOIR                        │
  │   span ──► classify ──┬─► [ errors    k=500] │
  │                       ├─► [ slow p99  k=500] │
  │                       ├─► [ rare route k=200]│
  │                       └─► [ normal    k=800] │
  │   each stratum stores (item, π_stratum)      │
  │   estimates recombine by Horvitz-Thompson    │
  └──────────────────────────────────────────────┘
```

| Allocation | Rule | Use when |
|---|---|---|
| Proportional | `k_h ∝ N_h` | sample should mirror the stream |
| Neyman | `k_h ∝ N_h · σ_h` | minimising variance of a total |
| Equal | `k_h = k/H` | every stratum must be debuggable |
| Sqrt | `k_h ∝ √N_h` | compromise; common in telemetry |

```
                    N_h · σ_h
   k_h  =  k · ─────────────────        (Neyman)
                 Σ_j N_j · σ_j
```

**Read it as:** budget a stratum in proportion to *how big it is times how
variable it is*. A huge but uniform stratum needs almost no sample; a
small wildly-varying one needs a lot.

- `N_h` — items in stratum `h`; `σ_h` (sigma) — standard deviation of the
  measured quantity within stratum `h`; `k_h` — its budget

Telemetry almost never uses Neyman, because you are not minimising the
variance of one total — you are guaranteeing a human can find an example
of *any* behaviour. That is the **equal** or **sqrt** row, and it is why
the OpenTelemetry Collector's `tail_sampling` processor is a list of
independent policies with independent rate limits: each policy is a
stratum and `rate_limiting` is its `k_h`.

---

## 9. Sliding windows and exponential histograms

```
  WINDOW TAXONOMY
  ─────────────────────────────────────────────
  Landmark   [ start ─────────────────► now ]
  Tumbling   [ 0-60 ][ 60-120 ][ 120-180 ]
  Hopping    [ 0-60 ]
                [ 30-90 ]
                   [ 60-120 ]
  Sliding    ........[ now-60 ─── now ]
  Session    [ a a a ]  gap  [ b b ]
```

Only the last two are hard. Tumbling and hopping are landmark windows in
a ring, which is why they are what almost everybody ships (§9.4).

### 9.1 Why you cannot just subtract

The obvious idea — sketch `[0, now]`, sketch `[0, now−W]`, subtract —
works for exactly one family.

| Structure | Subtract? | Why |
|---|---|---|
| Counter | yes | it is a group |
| Count-Min | yes, with care | linear, but error is `ε·m` |
| Count-Sketch | yes | linear, unbiased both ways |
| AMS `F₂` | yes | linear |
| HyperLogLog | **no** | `max` is idempotent, no inverse |
| Bloom filter | **no** | `OR` is idempotent, no inverse |
| Misra-Gries, KLL | **no** | not linear |

**Read it as:** subtraction requires an *inverse*, which requires the
merge operation to form a group, not just a monoid. §10.2 makes this
precise; it is the deepest structural fact in the document.

Even where legal it degrades. Count-Min's error is `ε·‖a‖₁` over the
**cumulative** stream, not the window. Subtract a day-long sketch from a
day-and-a-minute sketch to get a one-minute count and the error term is
the whole day's traffic — exact-looking and meaningless.

### 9.2 Exponential histograms (DGIM)

Datar, Gionis, Indyk and Motwani (SODA 2002; SIAM J. Comput. 31(6),
1794–1813) asked the sharpest version: count the 1s in the last `N` bits,
one pass, sublinear in `N`.

```
  Exact sliding-window counting needs Ω(N) bits.
  Sketch: with s < N bits, two distinct window contents
  x ≠ y share a state. Feed both the same suffix of 0s
  until the differing position leaves the window; counts
  differ, states are identical, so one answer is wrong.
```

Approximation is once again the only door. Group the 1s into *buckets*,
each tagged with the timestamp of its most recent 1 and a power-of-2 size.

```
  BUCKET LIST, newest on the left
  ─────────────────────────────────────────────────
  [1@t=10] [1@t=9] [2@t=8] [2@t=6] [4@t=4] [8@t=1]
   size 1   size 1  size 2  size 2  size 4  size 8

  INVARIANTS
  ① sizes non-decreasing left to right
  ② every size is a power of 2
  ③ for each size: at most k+1 buckets and at least k
     (except the largest size)
  ④ a bucket's timestamp = time of its newest 1

  UPDATE, on bit b at time t
    drop the oldest bucket if timestamp ≤ t − N
    if b == 0: done
    create a new bucket (size 1, timestamp t)
    while some size has k+2 buckets:
        merge the two OLDEST of that size → double size,
        timestamp = the newer of the two

  QUERY
    estimate = Σ(all bucket sizes except the oldest)
               + (size of oldest) / 2
```

**Read it as:** you know exactly how many 1s are in every bucket except
the oldest, which straddles the window boundary; for that one you guess
half.

### 9.3 A worked trace, `k = 2`, and the error bound

At most `k+1 = 3` buckets of any size. 1s arrive at `t = 1 … 10`.

```
  t=1   [1@1]
  t=2   [1@2][1@1]
  t=3   [1@3][1@2][1@1]        3 of size 1 — legal
  t=4   4 of size 1 — MERGE (1@2,1@1) → 2@2
        [1@4][1@3][2@2]
  t=5   [1@5][1@4][1@3][2@2]
  t=6   4 of size 1 — MERGE (1@4,1@3) → 2@4
        [1@6][1@5][2@4][2@2]
  t=7   [1@7][1@6][1@5][2@4][2@2]
  t=8   4 of size 1 — MERGE (1@6,1@5) → 2@6
        [1@8][1@7][2@6][2@4][2@2]   3 of size 2 — legal
  t=9   [1@9][1@8][1@7][2@6][2@4][2@2]
  t=10  4 of size 1 — MERGE (1@8,1@7) → 2@8
        [1@10][1@9][2@8][2@6][2@4][2@2]
        now 4 of size 2 — MERGE (2@4,2@2) → 4@4
        [1@10][1@9][2@8][2@6][4@4]
```

Five buckets of state instead of ten bits. Now query:

```
  N = 8 → window [3,10].  All 5 buckets in window.
    estimate = 1+1+2+2 + (4/2) = 8
    truth    = 1s at t=3..10   = 8      error 0

  N = 6 → window [5,10].  Buckets with ts ≥ 5:
    1@10, 1@9, 2@8, 2@6.  Oldest in-window is 2@6.
    estimate = 1+1+2 + (2/2)   = 5
    truth    = 1s at t=5..10   = 6      error 16.7%
    bound    = 1/(2k)          = 25%        ✓
```

**Read it as:** all the error lives in the oldest bucket and nowhere
else. The estimate is exact for every 1 unambiguously inside the window
and splits the difference on the one bucket straddling the edge.

```
  Let C = size of the oldest (straddling) bucket.
    true count ∈ [Sum − C, Sum],  estimate = Sum − C/2
    ⇒ absolute error ≤ C/2

  By invariant ③ there are ≥ k buckets of each smaller
  power-of-2 size ahead of it:
    true count ≥ k·(C/2 + C/4 + … + 1) ≥ k·(C − 1)

                C/2          1
    rel. err ≤ ───────  ≈  ─────    ⇒  k = ⌈1/(2ε)⌉
               k(C−1)        2k

  SPACE
    distinct sizes 1,2,4,…,N → log N;  ≤ k+1 each
    bits per bucket = log N + log log N
    TOTAL  O( (1/ε) · log² N )  bits
```

**Read it as:** the guarantee comes from the invariant forcing many small
buckets to exist near the present, making the total large relative to the
one uncertain bucket at the back.

Concretely: `N = 10⁹` events, `ε = 0.02` ⇒ `k = 25`, `log₂N ≈ 30` ⇒ ~750
buckets at 8 bytes = **6 KB** to count a billion-event sliding window to
2%, against 125 MB for the exact answer. A 20,000× saving.

Braverman-Ostrovsky **smooth histograms** (FOCS 2007) generalise this to
any "smooth" function — `F₂`, `Lp` norms, distinct counts — by keeping
`O((1/ε) log N)` sketch instances at exponentially spaced start times
rather than buckets of counts. That is the right mental model for
"sliding-window HyperLogLog": a ladder of HLLs with staggered starts, and
you read the one whose start is closest to the window edge.

### 9.4 What people actually ship: the tumbling ring

Honest engineering note: almost nobody implements DGIM.

```
  want:  a 60-second sliding window
  ship:  60 one-second tumbling buckets in a ring

    ┌────┬────┬────┬─────────────┬────┬────┐
    │ s0 │ s1 │ s2 │     ...     │s58 │s59 │
    └────┴────┴────┴─────────────┴────┴────┘
       ▲                                 ▲
     oldest (about to be zeroed)      current

  query   = merge all 60 buckets
  advance = zero the oldest, move the pointer
```

| Property | DGIM | Tumbling ring |
|---|---|---|
| Space | `O(ε⁻¹ log² N)` | `O(W/g)` sub-windows |
| Boundary error | `≤ ε`, proven | `≤ g` seconds of jitter |
| Works for | counts, sums | anything mergeable |
| Implementation | 200 lines, subtle | 20 lines, obvious |
| Debuggable at 3am | no | yes |

- `W` — window length; `g` — sub-window granularity

The ring's error is *temporal* (the window is really `60 ± 1` seconds)
rather than *numerical* (the count is exact for whatever window you got).
For a p99 dashboard that trade is strictly better: engineers can reason
about a fuzzy window and cannot reason about "2% wrong in an unknown
direction". And the ring works for HLL, KLL and Misra-Gries — anything
with a merge — where DGIM works only for counts and sums.

**Reach for DGIM when** the window is enormous relative to affordable
granularity (30 days at 1-second resolution is 2.6 M sub-windows and the
ring loses), or when the structure must fit an embedded/eBPF budget.

> **Java dev note.** Caffeine's TinyLFU does a third thing: instead of
> windowing it **halves every counter** in its Count-Min sketch when the
> total hits a threshold. That is exponential decay, not a sliding window
> — old evidence fades smoothly rather than dropping off a cliff. One
> pass over the sketch every `10·capacity` accesses, `O(1)` amortised. If
> the requirement is "recent traffic matters more" rather than "exactly
> the last 60 seconds", periodic halving beats both DGIM and a ring.

### 9.5 A name collision worth defusing

| Name | What it is | Where |
|---|---|---|
| DGIM exponential histogram | sliding-window **count** | SODA 2002 |
| OTel exponential histogram | **latency distribution** | OTel metrics |
| Prometheus native histogram | same idea, Prom format | Prom 3.x |

The OTel/Prometheus object is a bucketed *distribution* with base-2
exponential boundaries:

```
  bucket i covers ( base^i , base^(i+1) ]
  where  base = 2^(2^−scale)
```

**Read it as:** `scale` is a resolution knob; each increment halves the
bucket width in log space, doubling precision.

- Default 160 buckets covers 1 ms to 100 s with under 5% relative error
- Prometheus native histograms are stable since v3.8.0, carried through
  the v3.13.0 LTS (July 2026); Prometheus is at v3.14.0 as of August 2026

It shares "exponentially spaced" with DGIM and nothing else: DGIM buckets
hold *counts over time*, OTel buckets hold *counts over value*. When
somebody says "we use exponential histograms", ask which.

---

## 10. Sketching as linear algebra

```
  sketch(a)  =  S · a
    S ∈ ℝ^(r × n)   the sketch matrix, r ≪ n
    a ∈ ℝ^n         the frequency vector
    S·a ∈ ℝ^r       what you actually store
```

**Read it as:** you never build `a`; you build its image under a fixed
random linear map. `S` is defined by hash seeds, so it costs `O(r)` bits
to describe rather than `O(r·n)`.

| Sketch | What `S` looks like |
|---|---|
| AMS `F₂` | rows of `±1`, 4-wise independent |
| Count-Sketch | `d` blocks; one `±1` per column per block |
| Count-Min | `d` blocks; one `+1` per column per block |
| JL / Gaussian | i.i.d. `N(0, 1/r)` entries |
| Sparse JL | `s` non-zeros per column |

Count-Min and Count-Sketch differ in exactly one entry type; AMS is
Count-Sketch with width 1. That is the whole family.

### 10.1 What linearity buys, mechanically

```
  ┌───────────────────────────────────────────────┐
  │ S(a+b) = Sa + Sb                              │
  │   → 500 shards sketch their own slice; the    │
  │     coordinator adds arrays. No shuffle, no   │
  │     key exchange, no ordering constraint.     │
  ├───────────────────────────────────────────────┤
  │ S(a−b) = Sa − Sb                              │
  │   → "this hour minus last hour" is one array  │
  │     subtraction; deletions are just negative  │
  │     updates.                                  │
  ├───────────────────────────────────────────────┤
  │ S(c·a) = c·Sa                                 │
  │   → reweight a sampled stream by 1/π after    │
  │     the fact, without re-reading it.          │
  └───────────────────────────────────────────────┘
```

Two less obvious consequences:

**Order independence.** `S·a` depends only on `a`, not on arrival order.
Your sketch is identical whether Kafka delivered partition 3 before 7 or
after. Nothing else in your pipeline has that property, which is why
sketches survive re-partitioning, retries and out-of-order delivery with
no coordination.

**Idempotence is *not* free.** Linear ≠ idempotent. Replaying a Kafka
batch adds it twice. A Bloom filter is idempotent and not linear; a
Count-Min sketch is linear and not idempotent. You need exactly-once
semantics for the second and not the first, and knowing which you have
tells you how much Kafka transaction machinery to pay for.

### 10.2 Group vs monoid vs semilattice

```
  ALGEBRAIC LADDER OF MERGE OPERATIONS
  ───────────────────────────────────────────────
  SEMILATTICE  (assoc, comm, idempotent)
       merge OK, replay OK, subtract NO
       → Bloom (OR), HLL (max), sets (union)

  COMMUTATIVE MONOID  (assoc, comm, identity)
       merge OK, replay NO, subtract NO
       → Misra-Gries, KLL, t-digest, reservoir

  ABELIAN GROUP  (monoid + inverse)
       merge OK, replay NO, subtract YES
       → counters, Count-Min, Count-Sketch, AMS,
         any linear sketch
```

**Read it as:** the three things you might want — combine, replay safely,
subtract — come from three different algebraic properties, and no
structure has all three. Pick two.

| Requirement | Needs | Rules out |
|---|---|---|
| Merge across shards | associativity | nothing useful |
| At-least-once delivery | idempotence | all linear sketches |
| Window by subtraction | inverse | HLL, Bloom, MG, KLL |
| Retract a record | inverse | HLL, Bloom, MG, KLL |

> **Java dev note.** `Collector`'s `combiner` is required to be
> **associative** and nothing more — exactly a semigroup. Twitter's
> Algebird made the ladder explicit with `Semigroup`, `Monoid`, `Group`
> and `CommutativeMonoid` as separate type classes precisely so the
> compiler could tell you whether `minus` exists. Flink's
> `AggregateFunction<IN,ACC,OUT>` has `merge(ACC,ACC)` for session windows
> but deliberately no `subtract` — which is why Flink implements sliding
> windows by *assigning each element to every overlapping pane* rather
> than by subtraction. Flink is at 2.2.1 as of May 2026 and this has not
> changed since 1.x, because it is forced by the algebra.

| Structure | Merge op | Linear | Subtract |
|---|---|---|---|
| Counter | `+` | yes | yes |
| Count-Min | `+` elementwise | yes | yes* |
| Count-Sketch, AMS | `+` elementwise | yes | yes |
| HyperLogLog | `max` per register | no | **no** |
| Bloom filter | bitwise `OR` | no | **no** |
| Misra-Gries | merge + prune | no | **no** |
| KLL / t-digest | level merge | no | **no** |
| Reservoir / VarOpt | weighted merge | no | **no** |

`*` legal in the *strict* turnstile model only — if intermediate counts
go negative, the `min` estimator stops being an upper bound and the
guarantee evaporates — see [04-Count-Min-Sketch](04-Count-Min-Sketch.md).

---

## 11. Putting it together: a telemetry pipeline that fits the budget

```
  IN                      TARGET
  ─────────────────────────────────────────────
  2,000,000 spans/s       store ≤ 2%
  207 TB/day raw          ≤ 5 TB/day
  30-day retention        ≤ 150 TB
  answer 5 questions      all of them
  p99 query latency       < 3 s
  collector RAM           4 GB per pod
```

```
  ┌──────────────────────────────────────────────────┐
  │ TIER 0 — in-process (40,000 JVMs)                │
  │  consistent head sampling, ratio 1:10            │
  │  writes ot=th:… into tracestate                  │
  │  per-route exponential histogram (latency)       │
  │  cost: ~40 KB heap per JVM                       │
  └───────────────────────┬──────────────────────────┘
                          │ OTLP/gRPC
  ┌───────────────────────▼──────────────────────────┐
  │ TIER 1 — collector, per AZ, sharded by trace ID  │
  │  tail_sampling: errors, slow, rare routes, 1%    │
  │  stratified reservoirs for exemplars             │
  │  HLL per (service, route); AMS F₂ per shard      │
  │  cost: decision_wait × span_rate × span_size     │
  └───────────────────────┬──────────────────────────┘
                          │ sampled spans + sketches
  ┌───────────────────────▼──────────────────────────┐
  │ TIER 2 — regional aggregation                    │
  │  HLL union; CM/AMS elementwise add; VarOpt merge │
  │  no raw spans cross this boundary                │
  └───────────────────────┬──────────────────────────┘
  ┌───────────────────────▼──────────────────────────┐
  │ TIER 3 — storage                                 │
  │  traces → object store, 30 d, SAMPLE BY trace    │
  │  metrics → Prometheus native histograms          │
  │  sketches → columnar, one row per (key, window)  │
  └──────────────────────────────────────────────────┘
```

| Question (from §1) | Structure | Tier |
|---|---|---|
| distinct checkout users | HyperLogLog | 1 → 2 |
| p99 of `POST /orders` | exp. histogram / KLL | 0 → 3 |
| top 5 hot routes | Count-Min + Space-Saving | 1 → 2 |
| one actual slow trace | stratified reservoir | 1 |
| is the load skewed | AMS `F₂` + HLL + counter | 1 |

Nothing on that list requires the raw stream. That is the entire point of
the design, and the sentence that goes at the top of the design doc.

### 11.1 The collector config, with the sizing arithmetic

`tail_sampling` is stratified sampling wearing a YAML hat. As of
`opentelemetry-collector-contrib` v0.159.0 (17 August 2026):

```yaml
processors:
  tail_sampling:
    decision_wait: 10s
    num_traces: 200000
    expected_new_traces_per_sec: 20000
    policies:
      - name: errors-always
        type: status_code
        status_code: {status_codes: [ERROR]}
      - name: slow-always
        type: latency
        latency: {threshold_ms: 1000}
      - name: rare-routes
        type: string_attribute
        string_attribute:
          key: http.route
          values: ["/checkout/.*", "/admin/.*"]
          enabled_regex_matching: true
      - name: baseline
        type: probabilistic
        probabilistic: {sampling_percentage: 1}
```

```
  num_traces ≥ decision_wait × traces_per_second
     10 s × 20,000 traces/s = 200,000            ✓

  MEMORY ≈ decision_wait × spans_per_second
           × bytes_per_span × gc_headroom
     10 s × 200,000 × 1.2 KB × 2.0 = 4.8 GB      ✗
     (exceeds the 4 GB pod limit)
```

**Read it as:** the buffer is a *time × rate* product and the pod limit
binds. Either drop `decision_wait` to 8 s, or add replicas and shard by
trace ID so each collector sees a smaller `spans_per_second`.

- `decision_wait` — how long after a trace's first span before deciding;
  must exceed your p99 trace duration
- `num_traces` — circular buffer capacity; on wrap the oldest trace is
  evicted **undecided**, which is silent data loss
- `gc_headroom` — Go needs ~2× live heap; set `GOGC` and `GOMEMLIMIT`
  explicitly rather than hoping

> **Key idea.** `decision_wait` must exceed your p99 trace duration or you
> decide on incomplete traces, and `errors-always` silently misses errors
> that occur late in a trace. It fails *closed* — you see fewer errors and
> conclude things are fine.

**Sharding is mandatory.** Tail sampling only works if every span of a
trace reaches the same instance: a stateless `loadbalancing` exporter
layer with `routing_key: traceID` feeding a stateful tail-sampling layer.
Skip it and you get policy decisions made on fragments.

### 11.2 Restoring the estimates: consistent probability sampling

Head sampling at Tier 0 plus tail sampling at Tier 1 means every span
survived two independent filters. Count survivors as the population and
every number is wrong by an unknown factor.

OpenTelemetry solved this with **consistent probability sampling**
(OTEP 235, now in the tracing spec; last revised February 2026), which
puts a rejection threshold in the OTel `tracestate`:

```
  tracestate:  ot=th:<hex>;rv:<hex>

  th = rejection threshold T, 1–14 hex digits,
       trailing zeros stripped
  rv = explicit randomness, else the trailing 7 bytes
       of the trace ID
  sampled  ⇔  R ≥ T

                        2^56
  adjusted count  =  ──────────
                     2^56 − T
```

**Read it as:** every sampled span carries the exact probability with
which it was kept, so a downstream consumer can inflate it back to
population scale without knowing anything about upstream samplers.

- `T` — rejection threshold; larger `T` = more aggressive sampling
- `R` — a 56-bit randomness value shared by every span in the trace
- adjusted count — the Horvitz-Thompson `1/π_i` of §8.5, in hex

A span sampled at 1% carries `ot=th:fd70a4`; its adjusted count is 100.
**Sum adjusted counts, not spans.** The `probabilistic_sampler` processor
implements the same scheme:

```yaml
processors:
  probabilistic_sampler:
    sampling_percentage: 10
    mode: proportional     # default
    sampling_precision: 4  # hex digits kept in th
```

| Mode | Behaviour | Use when |
|---|---|---|
| `proportional` | cuts by the ratio, whatever arrives | default |
| `equalizing` | already-sampled pass 1:1 | mixed sources |
| `hash_seed` | legacy, hashes an attribute | pre-OTEP-235 |

> **Key idea.** `proportional` composes: 10% then 10% gives 1%, and the
> `th` values compose so the adjusted count is 100. Mixing a `hash_seed`
> sampler with a threshold-aware one does **not** compose, and the
> adjusted counts silently disagree with reality. Pick one scheme fleetwide.

### 11.3 What it costs and saves

```
  BEFORE                       AFTER
  ─────────────────────────────────────────────
  207 TB/day raw traces   →   4.1 TB/day (2%)
  6.2 PB / 30 days        →   124 TB
  storage ≈ USD 17,900/mo →   ≈ USD 2,900/mo
  ─────────────────────────────────────────────
  ADDED: sketch tier
  50,000 (service, route, status) series
  × 12 KB HLL × 288 five-min buckets/day
  = 172 GB/day = 5.2 TB/month
```

**That last line is the trap nobody warns you about.** 5.2 TB/month of
*sketches* is a third of what the sampled traces cost. Two fixes, both
from doc [03](03-HyperLogLog.md): use the **sparse representation**
(a few hundred bytes instead of 12,288 below ~2,000 distinct values,
which most of your 50,000 series are — a 50–100× cut), and **do not store
a sketch where you only need the scalar**. Keep sketches only for series
somebody will later union across dimensions.

External reference point: Grafana Cloud reports Adaptive Traces (tail
sampling driven by observed span value) reducing trace volume by an
average of **82%** across their fleet, and 30–50% total telemetry cost
reduction for customers on the full adaptive suite (Grafana Labs, August
2026); their 2026 Observability Survey puts cost as the top selection
criterion for 65% of respondents. The 2% target here is more aggressive
because it stacks head sampling underneath tail sampling.

---

## 12. Failure modes and debugging recipes

```
  ① Reservoir not uniform (off-by-one in nextInt)
  ② Sample weights dropped → all counts scaled wrong
  ③ Head + tail samplers with incompatible schemes
  ④ decision_wait < p99 trace duration
  ⑤ Turnstile stream into a cash-register structure
  ⑥ HLLs merged across different precisions
  ⑦ AMS with 2-wise instead of 4-wise hashing
```

**Recipe for ①.** The only test that catches it; four minutes to write.

```java
@Test void reservoirIsUniform() {
    final int N = 20, K = 5, TRIALS = 1_000_000;
    int[] hits = new int[N];
    for (int t = 0; t < TRIALS; t++) {
        Reservoir<Integer> r = new Reservoir<>(K);
        for (int i = 0; i < N; i++) r.offer(i);
        for (int v : r.contents()) hits[v]++;
    }
    double expected = TRIALS * (double) K / N;   // 250,000
    double chi2 = 0;
    for (int h : hits) {
        double d = h - expected;
        chi2 += d * d / expected;
    }
    // 19 dof, p=0.001 critical value ≈ 43.8
    assertTrue(chi2 < 43.8, "chi2 = " + chi2);
}
```

With `nextInt(n)` instead of `nextInt(n + 1)`, item 0 is over-represented
by roughly 8% at these parameters. A visual check on 1,000 trials will
not see it; chi-squared on a million will scream. Run it on every
reservoir you write, including the ones you copied from a blog.

**Recipe for ②**, which is invisible because the numbers look plausible —
they are just uniformly too small.

```
  Pick one low-volume, exactly-countable signal — e.g.
  successful logins — that you ALSO count exactly with
  a plain counter at the edge.

  Every 5 minutes compute both:
     exact = the counter
     est   = Σ over sampled spans of adjusted_count
  Assert  |est − exact| / exact  <  0.10

  A suspiciously round ratio — 10.0, 100.0, 0.01 —
  means you dropped a weight, and the number tells you
  which sampler.
```

**Read it as:** build one exact counter you cannot afford to build for
everything and use it as a calibration channel for the estimates you can
afford. The highest-value observability test in a sampled pipeline, and
almost nobody has it.

**Recipe for ④.** The processor exports its own telemetry:

```
  otelcol_processor_tail_sampling_
      sampling_trace_dropped_too_early   > 0
    ⇒ num_traces too small OR decision_wait too long
      (a trace was evicted before being decided)

  ..._sampling_decision_latency p99 → decision_wait
    ⇒ CPU-bound policy evaluation; simplify regex
      policies or add replicas
```

Alert on the first being non-zero *at all*. It is not a "degraded
quality" signal, it is a "your errors-always policy is not running"
signal.

**Recipe for ⑤ and ⑥.** For turnstile leakage, assert at the update site
rather than inside the sketch — `if (delta < 0) negativeUpdates.inc();` —
and alert if it is ever non-zero for a stream feeding an HLL, Bloom
filter or Misra-Gries. One predictable branch, and it catches the class
of bug that produces monotonically-increasing "active sessions" graphs.

For merge compatibility, in CI (not staging): serialize a sketch from
shard A and one from B, assert the headers match on family id,
precision/width/depth, hash seed and serialization version, merge, and
compare against an exact answer on a 10,000-key corpus with a `< 3ε`
threshold — not `< ε`, because the bound is one-sided and probabilistic.
Version-skewed deploys are how this reaches production: shard A on
`p = 14`, shard B on `p = 16`, and an unexplainable step change.

---

## 13. Why not the alternatives

| | Store everything | Streaming toolkit |
|---|---|---|
| 30-day cost | USD 18k + 3–10× compute | ~USD 3k + sketches |
| Novel query later | yes, fully | only if sampled |
| Answer latency | seconds to minutes | milliseconds |
| Scales with traffic | linearly, forever | fixed size |
| Failure mode | budget review | bounded error |

Storing everything is sometimes correct — regulated audit trails leave no
choice. But note the asymmetry: it still does not give sub-second answers,
so you build the sketch tier anyway, on top of the storage bill.

**"Just sample uniformly at 1%."**

```
  P(catching a bug affecting 1 in 10,000 requests,
   at 1% sampling, over 5 min at 100 req/s)

  requests in window = 30,000    affected = 3
  P(at least one sampled) = 1 − 0.99³ = 2.97%
```

**Read it as:** uniform sampling makes rare-but-important events
invisible, and rare-but-important is the definition of what you are
debugging at 03:00. Stratification (§8.6) is not an optimisation; it is
the difference between a usable and unusable pipeline.

**"Use a database with approximate functions."** Reasonable for the
*query* side. ClickHouse (docs current as of July 2026):

```sql
-- deterministic hash sampling; needs SAMPLE BY in DDL
SELECT count() * 10 FROM spans SAMPLE 0.1 WHERE …;
-- quantile() uses reservoir sampling, reservoir ≤ 8192
SELECT quantile(0.99)(duration_ns) FROM spans;
-- uniqCombined: HLL-family, mergeable
SELECT uniqCombined(user_id) FROM spans;
```

It does not solve the expensive half: the data still had to be
**written**. `SAMPLE` accelerates queries over data you already paid to
store, and its expression must sit in the primary key, so retrofitting
means rewriting the table. Use both — different points in the pipeline.

**"Two passes, in a batch job overnight."** Two passes make almost
everything easy and exactly correct, so if your question tolerates a
12-hour answer, **do this**. Streaming exists for the questions that do
not: rate limiting, admission control, alerting, the load balancer's next
routing decision. The framing in a design review is a latency question,
not a sophistication question: *how stale is an acceptable answer?*
Twelve hours → batch. Twelve seconds → stream.

| Approach | Space | Latency | Exact | Novel queries |
|---|---|---|---|---|
| Store all | `O(m)` | minutes | yes | yes |
| 2-pass batch | `O(m)` disk | hours | yes | yes |
| Uniform sample | `O(k)` | ms | no | yes, poorly |
| Stratified sample | `O(k)` | ms | no | yes |
| Linear sketch | `O(ε⁻²)` | ns | no | **no** |
| Exact counter | `O(1)` | ns | yes | no |

---

## 14. Summary: what you should now be able to explain

- [ ] The five knobs — passes, space, update time, `ε`, `δ` — and why `n`
      (universe) and `m` (stream length) are different things.
- [ ] The frequency-vector reframe, and `F₀`, `F₁`, `F₂`, `F∞` computed
      on a concrete tiny vector.
- [ ] Cash register vs strict vs general turnstile, and which of HLL,
      Bloom, Count-Min, Count-Sketch and Misra-Gries each one breaks.
- [ ] The streaming-to-communication reduction in three lines, and the
      INDEX argument proving exact `F₀` needs `Ω(n)` bits — from memory.
- [ ] Why `1/ε²` is a floor (GAP-HAMMING), so halving error always costs
      4× memory.
- [ ] AMS: why `E[Z²] = F₂` needs only pairwise independence, why
      `Var[Z²] ≤ 2F₂²` needs 4-wise, and how average-then-median gives
      `(ε, δ)` — plus why `mean(Z²) ≠ mean(Z)²`, the same bug as
      averaging p99s across pods.
- [ ] The `F₂·F₀/F₁²` skew ratio and why it catches hot-spotting that
      top-K misses.
- [ ] Algorithm R proved by induction, including the `(k−1)/k` survival
      term; Algorithm L's geometric skip and the 8,000× RNG reduction.
- [ ] Weighted reservoirs as an exponential race, the trap that A-Res
      inclusion probabilities are not `k·w_i/Σw`, and why a sample
      without stored `π_i` is a pile of anecdotes.
- [ ] Stratified allocation rules, and why telemetry uses equal/sqrt
      rather than Neyman.
- [ ] DGIM: the bucket invariants, the half-the-oldest-bucket estimate,
      `ε ≈ 1/(2k)`, `O(ε⁻¹ log² N)` space — and why almost everyone
      ships a tumbling ring instead.
- [ ] The three-way name collision on "exponential histogram".
- [ ] Sketch as `S·a`, the three identities it buys, and the
      semilattice / monoid / group ladder that says why HLL merges but
      cannot subtract while Count-Min does both.
- [ ] How to size `decision_wait` and `num_traces` from first principles,
      why it fails closed, and what `ot=th:fd70a4` means.

### The one-paragraph version, for a design doc

> We cannot answer these questions exactly. Exact distinct-count on one
> pass requires memory linear in the key space (reduction from INDEX),
> and any `(1 ± ε)` approximation requires `Ω(1/ε²)` bits (reduction from
> GAP-HAMMING), so 1% error costs four times what 2% costs and no future
> library will change that. We therefore run three families in parallel:
> **linear sketches** (Count-Min, AMS) where the question is known in
> advance and we need cross-shard merge and window subtraction;
> **HyperLogLog** for cardinality, accepting that it merges but cannot
> subtract; and **stratified reservoirs** where a human must look at an
> actual record. Sampled records carry their inclusion probability in the
> OTel `tracestate` `th` field so downstream counts are unbiased. Sliding
> windows are a ring of 1-second tumbling panes rather than a DGIM
> exponential histogram, because the ring works for every mergeable
> structure and is debuggable at 3am. Expected retention: 2% of raw span
> volume, 124 TB over 30 days, with a calibration counter on one
> low-volume signal to prove the estimates have not silently lost a
> factor of ten.

### Where to go next

Part 1 is now a complete toolkit: hashing
([01](01-Hashing-Theory.md)), membership
([02](02-Bloom-Filters-and-Variants.md)), cardinality
([03](03-HyperLogLog.md)), frequency
([04](04-Count-Min-Sketch.md)), quantiles
([05](05-Quantile-Sketches.md)), and the model governing them all
(this doc).

Part 2 turns from *approximating a summary* to *randomising a decision*:
doc 07, Hash Functions at Scale, picks up the independence ladder from
doc 01 and asks which concrete hash to compile into the hot loop — and
how a stranger DoSes your `HashMap`. See the
[suite learning path](../00-README-and-Learning-Path.md) for the map.

Two adjacent suites read well against this one:
[OpenTelemetry Deep Dive](../../Platform-Engineering-and-SRE/Part-3-Observability/13-OpenTelemetry-Deep-Dive.md)
and
[Distributed Tracing](../../Platform-Engineering-and-SRE/Part-3-Observability/16-Distributed-Tracing.md)
own the pipeline mechanics sketched in §11, and
[Expectation, Variance and Concentration](../../Mathematics-and-Statistics/Part-3-Probability/17-Expectation-Variance-and-Concentration.md)
derives the Chebyshev and Chernoff bounds §6.4 spends without proving.

---

## 15. Sources

**Foundational.** Alon, Matias, Szegedy, *The space complexity of
approximating the frequency moments*, STOC 1996 / JCSS 58(1) 1999 —
tug-of-war and the `F_k` framework. Flajolet, Martin, FOCS 1983 / JCSS
31(2) 1985. Vitter, *Random sampling with a reservoir*, ACM TOMS 11(1)
1985 (Algorithms R, Z). Li, *Reservoir-sampling algorithms of time
complexity O(n(1+log(N/n)))*, ACM TOMS 20(4) 1994 (Algorithm L).
Efraimidis, Spirakis, *Weighted random sampling with a reservoir*, IPL
97(5) 2006 (A-Res, A-ExpJ). Datar, Gionis, Indyk, Motwani, *Maintaining
stream statistics over sliding windows*, SODA 2002 / SIAM J. Comput.
31(6) 2002. Braverman, Ostrovsky, *Smooth histograms for sliding
windows*, FOCS 2007. Misra, Gries, *Finding repeated elements*, 1982.
Cohen, Duffield, Kaplan, Lund, Thorup, *Stream sampling for
variance-optimal estimation of subset sums*, SODA 2009 (VarOpt).

**Lower bounds.** Indyk, Woodruff, *Tight lower bounds for the distinct
elements problem*, FOCS 2003 (introduced GAP-HAMMING for this purpose).
Chakrabarti, Regev, STOC 2011 (optimal GHD bound, closing an eight-year
conjecture). Kalyanasundaram-Schnitger 1992 and Razborov 1992 (`Ω(n)` for
DISJ). Bar-Yossef-Jayram-Kumar-Sivakumar 2004 and Chakrabarti-Khot-Sun
2003 (`F_k`). Kane, Nelson, Woodruff, *An optimal algorithm for the
distinct elements problem*, PODS 2010. Li, Nguyen, Woodruff, *Turnstile
streaming algorithms might as well be linear sketches*, STOC 2014.

**Modern.** Chakraborty, Vinodchandran, Meel, *Distinct elements in
streams: an algorithm for the (text) book*, ESA 2022 /
arXiv:2301.10191 — plus Knuth's note and Quanta's May 2024 coverage.
Karnin, Lang, Liberty, *Optimal quantile approximation in streams*,
FOCS 2016 (KLL).

**Specs, tools, deployments (verified August/September 2026).**
OpenTelemetry *TraceState: Probability Sampling* (OTEP 235; last revised
February 2026) — the `ot=th:…;rv:…` scheme.
`opentelemetry-collector-contrib` v0.159.0 (17 August 2026) —
`tailsamplingprocessor`, `probabilisticsamplerprocessor`.
OpenTelemetry *Metrics Data Model* — base-2 exponential histogram,
`base = 2^(2^−scale)`, 160-bucket default. Prometheus v3.14.0 (17 August
2026); native histograms stable since v3.8.0, carried through the
v3.13.0 LTS (1 July 2026). Apache DataSketches `ReservoirItemsSketch`,
`VarOptItemsSketch` (`datasketches-java`); Go VarOpt port landed January
2026. Apache Flink 2.2.1 (11 May 2026). Apache Kafka 4.3.1 (25 June
2026), KRaft-only since 4.0. ClickHouse docs (July 2026) — `SAMPLE`
requires `SAMPLE BY` in DDL; `quantile()` uses a reservoir of up to
8,192. Grafana Labs (August 2026) — Adaptive Traces GA October 2025,
average 82% trace volume reduction, 30–50% total telemetry cost
reduction across the Adaptive Telemetry suite; 2026 Observability
Survey, 65% cite cost as top selection criterion. Java 25 LTS
(September 2025) is the production target; Java 26 (17 March 2026) is
the current non-LTS.
