# MinHash, SimHash and Locality-Sensitive Hashing

> **Where this sits.** Seventh document in **Advanced-Algorithms**, Part 1
> (Probabilistic and Streaming), and the one where sketches stop *counting*
> and start *retrieving*. Doc [01](01-Hashing-Theory.md) gave you hash
> families and the independence ladder — you need it here, because MinHash
> depends on a property (min-wise independence) that sits *above* pairwise
> independence and that most fast hash functions do not have. Docs
> [02](02-Bloom-Filters-and-Variants.md), [03](03-HyperLogLog.md),
> [04](04-Count-Min-Sketch.md) and [05](05-Quantile-Sketches.md) answered
> *membership*, *cardinality*, *frequency* and *rank* — one set at a time.
> Doc [06](06-Streaming-Algorithms.md) proved which of those answers can
> exist at all. This doc answers a question none of them can touch:
> **which two of my billion objects are nearly the same?**
>
> You will get: shingling as a lossy but principled encoding of text into
> sets; the min-hash collision theorem derived from a single symmetry
> argument, with the variance and the `k` you actually need; the min-wise
> independence fine print that quietly breaks hand-rolled implementations;
> one-permutation hashing and densification, which is what modern pipelines
> really run; SimHash and the random-hyperplane family with the `1 − θ/π`
> derivation; the general LSH framework, AND/OR amplification, banding, and
> the S-curve tuned to a target threshold with a worked example whose
> numbers match a published production config exactly; p-stable LSH for
> Euclidean distance and cross-polytope for angular; a four-stage
> trillion-token dedup pipeline with real byte counts and real cluster
> hours; six failure modes with the arithmetic that predicts each; and a
> straight comparison against the graph-based ANN indexes of Part 3.
>
> **Punchline:** every hash function you have ever written was designed so
> that similar inputs get *dissimilar* outputs. Locality-sensitive hashing
> is the deliberate inversion of that contract — and once collisions
> encode similarity, a quadratic all-pairs problem collapses into a
> **shuffle**, which is a thing your cluster already knows how to do.

---

## 1. The felt problem: the all-pairs wall

You are handed one month of Common Crawl. The **August 2026** snapshot
(`CC-MAIN-2026-34`) holds about **2.14 billion pages**; January 2026 held
**2.3 billion pages / 398 TiB** uncompressed *(Common Crawl monthly
statistics, as of September 2026)*. Your job is one sentence long:

> Remove every document that is a near-duplicate of another document.

Not *identical* — identical is easy, that is one `SHA-256` per document and
a sort. Near-duplicate: the same article re-hosted with a different nav
bar, the same product page with one price changed, the same GPL licence
under 40,000 different project names.

Here is the wall you hit before you write any code:

```
  N = 2.3 × 10⁹ documents

  pairs to consider     N(N−1)/2  = 2.64 × 10¹⁸
  at 1 ns per pair                = 83.9 CPU-years
  at 1 µs per pair (real
    tokenised comparison)         = 83,900 CPU-years
  on 10,000 vCPUs at 1 µs/pair    = 8.4 years wall-clock
```

**Read it as:** the comparison itself is not expensive. Doing it
`2.6 × 10¹⁸` times is. There is no constant-factor engineering — no SIMD,
no Rust rewrite, no bigger cluster you can rent — that converts eight
years into eight hours. The exponent is the problem.

And you cannot dodge it with a sort, because *near*-duplication is not an
equivalence relation you can sort on. Two documents can be 95% identical
and share no prefix, no length, no title, and no exact hash.

```
  WHAT MAKES THIS DIFFERENT FROM EVERY SKETCH IN DOCS 02–06
  ──────────────────────────────────────────────────────────
  Bloom / HLL / CMS   one set → one number
                      (∈ ?  |S| ?  count(x) ?)

  MinHash / SimHash   one set → one *address*
                      such that similar sets land at
                      the same address

  ⇒ the output is not an estimate, it is a JOIN KEY.
```

> **Key idea.** The whole field is one move: replace "compare everything
> to everything" with "hash everything, then compare only within buckets."
> The engineering is all in making the hash *collide on purpose* with a
> probability you can write down and tune.

### 1.1 The same wall, four other times

| Where | The all-pairs question |
|---|---|
| Crawler | is this page a re-host of one I already stored? |
| Plagiarism | which of 900M submissions overlaps this essay? |
| Recsys | which 500 of 40M items should the ranker score? |
| LLM data | which of 15T tokens are near-copies of each other? |
| Security | is this binary a repack of a known malware family? |

Every one of them is `O(N²)` stated naively, and every one of them ships
today on the same trick.

> **Java dev note.** `Object.hashCode()` and `HashMap` are built on the
> opposite contract. `String.hashCode()` deliberately *avalanches*: `"cat"`
> and `"cot"` differ by one character and their hash codes differ by 32
> in a way that scatters them across the table. That is correct for a hash
> map — you want uniform bucket occupancy — and catastrophic here. Every
> algorithm in this document is a hash function engineered to **violate
> avalanche**, so that `hash(x) == hash(y)` becomes evidence about
> `distance(x, y)`. When you read `MinHashLSH` in Spark MLlib or
> `MinHashFilter` in Lucene, read it as "a `hashCode()` with a triangle
> inequality attached."

---

## 2. The idea in one picture

```
   DOCUMENT                     SET                    SKETCH
  ┌──────────────┐         ┌───────────┐         ┌────────────┐
  │ "the quick   │ shingle │ {the quick│  k min- │ [ 17, 4,   │
  │  brown fox   │ ──────► │  brown,   │ hashes  │   88, 2,   │
  │  jumps ..."  │  w = 5  │  quick    │ ──────► │   31, ...] │
  └──────────────┘         │  brown fox│         └────────────┘
                           │  , ... }  │            k integers
                           └───────────┘         (size independent
                             ~n grams             of document size)
                                                        │
                    ┌───────────────────────────────────┘
                    ▼
              BAND THE SKETCH            b bands × r rows = k
        ┌────────┬────────┬─────┬────────┐
        │ band 1 │ band 2 │ ... │ band b │
        │ r ints │ r ints │     │ r ints │
        └───┬────┴───┬────┴─────┴───┬────┘
            │ hash   │ hash         │ hash
            ▼        ▼              ▼
        bucket   bucket          bucket
          #A31     #7F0            #C09
            │        │              │
            └────────┴──────────────┘
                     ▼
        two docs sharing ANY bucket  →  CANDIDATE PAIR
                     ▼
        verify exactly, on the ~10⁻⁶ of pairs that survive
```

Three separate ideas are stacked there, and they are worth naming apart
because they fail apart:

1. **Shingling** turns an ordered document into an unordered set, so that
   *similarity* becomes *set overlap* (§3).
2. **MinHash** compresses a set of any size into `k` integers such that
   the fraction of matching integers estimates set overlap (§4).
3. **Banding** turns "estimate the overlap" into "collide in a hash
   table", which is what makes the whole thing sublinear (§7).

You can swap piece 2 for SimHash and get cosine instead of Jaccard (§6).
You can swap it for a random projection and get Euclidean distance (§8).
Piece 3 never changes. That invariance is the *framework* — locality
sensitive hashing proper — and it is the part worth memorising.

---

## 3. Shingling: turning prose into a set

A document is an ordered sequence of tokens. Jaccard similarity is defined
on sets. The bridge is the **w-shingle** (also called a w-gram): the set of
all contiguous windows of length `w`.

```
  doc:  the quick brown fox jumps over the lazy dog
  w = 3 (word-level shingles)

  S = { "the quick brown",
        "quick brown fox",
        "brown fox jumps",
        "fox jumps over",
        "jumps over the",
        "over the lazy",
        "the lazy dog"  }

  |S| = n − w + 1   for a document of n tokens
```

**Read it as:** slide a window of `w` tokens one position at a time and
collect the distinct windows. Order is discarded; local order is smuggled
back in because each element *contains* `w` tokens in sequence.

- `w` — shingle width, in tokens (words) or characters
- `n` — document length in tokens
- `S` — the shingle set; duplicates collapse, so `|S| ≤ n − w + 1`

### 3.1 Why `w` is the most consequential knob in the pipeline

`w = 1` is a bag of words. Every English document contains "the", "of",
"and" — every pair of documents looks similar, and your candidate set is
everything. `w = 50` and a single inserted word two sentences apart
destroys 50 shingles, so a document and its own draft look unrelated.

The production sweet spot is `w = 5` word-level shingles for prose, or
`w = 8..10` character-level for short strings and code. FineWeb, DCLM,
Nemotron-CC and RefinedWeb all use **5-word shingles**.

Here is the translation that makes `w` concrete — how many scattered
single-word edits it takes to push a 1,000-token document below a given
Jaccard threshold. Each edit at least `w` tokens from its neighbours
destroys `w` shingles in `A` and creates `w` fresh ones in `B`:

```
             |S| − w·e
  J(A, B) = ───────────       |S| = n − w + 1
             |S| + w·e
```

**Read it as:** `e` isolated word edits remove `w·e` shingles from the
intersection and add `w·e` to each side's private part, so the ratio decays
roughly linearly in the edit count.

- `e` — number of scattered single-token edits (each ≥ `w` apart)
- `J(A, B)` — Jaccard similarity, defined properly in §4

| Edits `e` (per 1,000 tokens) | `J` | Caught at `b=14, r=8`? |
|---|---|---|
| 5 (0.5%) | 0.951 | 100.0% |
| 10 (1%) | 0.904 | 99.98% |
| 20 (2%) | 0.818 | 95.6% |
| 28 (2.8%) | 0.754 | 78.5% |
| 40 (4%) | 0.666 | 42.3% |
| 75 (7.5%) | 0.453 | 2.5% |

*(Last column is the S-curve of §7 for the FineWeb configuration.)*

That table is what a "Jaccard threshold of 0.75" actually means to a
product person: **we catch re-hosts that changed under ~3% of the words.**
Nothing more. A paraphrase is not a near-duplicate under shingling, and no
amount of tuning `b` and `r` will make it one — you need embeddings for
that (§12).

### 3.2 Normalisation: the invisible half of shingling

Whatever you do *before* shingling has more effect on recall than `b` and
`r` combined, because it decides which surface differences are visible at
all.

```
  RAW  → "The Quick  Brown Fox&nbsp;jumps."
    │  lowercase
    │  NFKC unicode normalise
    │  collapse whitespace runs
    │  strip punctuation
    │  (optionally) strip HTML entities, boilerplate nav
    ▼
  NORM → "the quick brown fox jumps"
    │  whitespace tokenise
    ▼
  TOKENS → [the, quick, brown, fox, jumps]
    │  5-gram
    ▼
  SHINGLES
```

Two rules that cost teams a week each:

- **Normalisation is part of the hash contract.** Change punctuation
  stripping between two runs and yesterday's signature index is garbage —
  identical documents produce different signatures. This is the same class
  of bug as merging two sketches built with different seeds in doc
  [03](03-HyperLogLog.md), and it deserves the same fix: version the
  normaliser and store the version in the sketch header.
- **Strip boilerplate before shingling, not after.** If every page on a
  domain shares a 400-word footer, and your documents average 600 words,
  then two unrelated pages on that domain have `J ≈ 0.66` from the footer
  alone. Your dedup will eat the domain.

### 3.3 Hashing shingles to integers

You never store shingle strings. Hash each shingle to a 64-bit integer
once, and the rest of the pipeline is integer arithmetic:

```
  shingle "the quick brown" ──xxHash3-64──► 0x9F3C...  (u64)
```

Use a fast non-cryptographic 64-bit hash: xxHash3, wyhash, or rapidhash.
Do **not** use 32-bit here; §11.1 shows the exact arithmetic of why.

> **Java dev note.** The natural JVM shape is
> `LongOpenHashSet` (fastutil) or a sorted `long[]`, not
> `HashSet<String>`. For a 1,000-token document you produce ~996 shingles;
> a `HashSet<String>` costs roughly 996 × (String header + char[] + HashMap
> Node) ≈ 150 KB, versus 8 KB for a `long[]`. At 40,000 documents per
> executor that is the difference between a 6 GB heap and a 320 MB one.
> If you are on Java 25 LTS, `Arrays.sort(long[])` on that array is
> already vectorised and the whole per-document pipeline stays in L2.

---

## 4. Jaccard similarity and the MinHash estimator

### 4.1 The metric

```
             |A ∩ B|            |A ∩ B|
  J(A, B) = ───────────  =  ───────────────────
             |A ∪ B|         |A| + |B| − |A ∩ B|
```

**Read it as:** of all the distinct shingles that appear in *either*
document, what fraction appears in *both*. `J = 1` means the sets are
identical; `J = 0` means they share nothing.

- `A, B` — the shingle sets of two documents
- `|A ∩ B|` — number of shingles present in both
- `|A ∪ B|` — number of distinct shingles present in at least one

`1 − J` is a genuine metric (the **Jaccard distance**) — it satisfies the
triangle inequality, which is why an LSH family can exist for it at all.
Not every "similarity" has that property; cosine does not until you turn
it into angular distance (§6.1), and that detail is exactly why SimHash
works on the *angle*, not on the cosine.

Computing `J` exactly for one pair costs `O(|A| + |B|)` with two hash sets.
For 2.6 × 10¹⁸ pairs that is the wall from §1. So: estimate it.

### 4.2 The min-hash collision theorem

Let `π` (pi) be a uniformly random permutation of the whole shingle
universe `U`. Define:

```
  h_π(A) = min over x ∈ A of π(x)
```

**Read it as:** shuffle the entire universe of possible shingles into a
random order, then record which element of `A` came out first. That
element's rank is `A`'s min-hash under `π`.

- `π` (pi) — a uniformly random permutation of `U`, i.e. a random
  bijection `U → {1, …, |U|}`
- `h_π(A)` — the minimum rank achieved by any element of `A`

> **Theorem (Broder, 1997).**
> `P[ h_π(A) = h_π(B) ] = J(A, B)`.

**The proof is one symmetry argument, and it is worth doing slowly.**

Consider only the elements of `A ∪ B` — nothing outside it can be the
minimum of either set, so the rest of `U` is irrelevant. Because `π` is
uniformly random, **every element of `A ∪ B` is equally likely to be the
one with the smallest rank**. Call that winner `x*`. Now:

```
  ELEMENT TYPES IN A ∪ B
  ┌──────────────┬───────────────┬──────────────┐
  │  A only      │   A ∩ B       │   B only     │
  │  (a₁ a₂ …)   │  (c₁ c₂ …)    │  (b₁ b₂ …)   │
  └──────────────┴───────────────┴──────────────┘

  if x* ∈ A ∩ B   →  x* is the min of A AND the min of B
                     ⇒ h_π(A) = h_π(B)          MATCH

  if x* ∈ A only  →  x* is the min of A, but B's min
                     is some later element
                     ⇒ h_π(A) ≠ h_π(B)          MISS

  if x* ∈ B only  →  symmetric                  MISS
```

So the min-hashes agree **exactly when** the global winner lies in the
intersection, and since the winner is uniform over `A ∪ B`:

```
  P[ h_π(A) = h_π(B) ] = |A ∩ B| / |A ∪ B| = J(A, B)
```

**Read it as:** a single min-hash comparison is a **biased coin whose bias
is exactly the quantity you want to measure**. No approximation has been
made yet; this is an identity.

That is the entire idea. Everything after this is variance reduction and
bucketing.

> **Key idea.** The estimator is *unbiased for free* because the argmin of
> a random permutation is uniform on the union. There is no `ε`-analysis,
> no concentration bound, no assumption about set sizes. Compare
> HyperLogLog in doc [03](03-HyperLogLog.md), whose estimator needed a
> bias-correction constant fitted by simulation. MinHash needs none.

### 4.3 From one coin to an estimate: how many hashes?

Take `k` independent permutations `π₁ … π_k`. The **signature** of `A` is:

```
  sig(A) = [ h_π1(A), h_π2(A), …, h_πk(A) ]     k integers
```

**Read it as:** run the min-hash construction `k` times with `k` different
permutations and lay the answers side by side. That fixed-length vector,
not the document, is what the rest of the pipeline ever sees.

- `sig(A)` — the signature of `A`, shape `(k,)`, entries are 64-bit ints
- `sig(A)[i]` — slot `i`, the min-hash of `A` under permutation `π_i`

Estimate by counting agreements:

```
              1
  Ĵ(A, B) = ─── · Σ_i  1[ sig(A)[i] = sig(B)[i] ]     (i = 1 … k)
              k
```

**Read it as:** compare the two signatures slot by slot and take the
fraction of slots that agree. That fraction is the estimate of `J`.

- `Ĵ` — the estimator ("J hat")
- `Σ` (sigma, capital) — sum; here over the `k` signature slots
- `1[·]` — indicator: 1 when the condition holds, 0 otherwise
- `k` — number of hash functions / signature length

Each slot is an independent Bernoulli(`J`) trial, so `k · Ĵ ~ Binomial(k, J)`
and the whole error analysis is one line of first-year statistics:

```
  E[ Ĵ ] = J                      (unbiased)

  Var[ Ĵ ] = J(1 − J) / k

  σ(Ĵ) = √( J(1 − J) / k )  ≤  1 / (2√k)
```

**Read it as:** the standard error shrinks as one over the square root of
the number of hashes, and is worst at `J = 0.5`, where it equals
`1/(2√k)`.

- `σ` (sigma) — standard deviation of the estimator
- `Var` — variance; `E[·]` — expectation (see the
  [expectation and concentration doc](../../Mathematics-and-Statistics/Part-3-Probability/17-Expectation-Variance-and-Concentration.md))

The practical table — worst-case standard error, and the `k` your pipeline
will actually pick:

| `k` | worst σ(Ĵ) | signature bytes (u64) | typical use |
|---|---|---|---|
| 16 | 0.125 | 128 | toy, demos |
| 64 | 0.063 | 512 | recsys candidate gen |
| 112 | 0.047 | 896 | FineWeb / datatrove default |
| 128 | 0.044 | 1,024 | common round number |
| 256 | 0.031 | 2,048 | NeMo Curator default is 260 |
| 1024 | 0.016 | 8,192 | research, rarely shipped |

Two things to notice, because they are the ones people get wrong:

- **`k` does not depend on document size.** A 200-word blog post and a
  200,000-word book both get `k` integers, with the same error bar. This
  is the sketch property: fixed space, size-independent accuracy.
- **`k` is not what controls your recall.** The error bar on `Ĵ` matters
  far less than the S-curve of §7, which is controlled by how you *split*
  `k` into bands. Teams raise `k` from 128 to 512 hoping to fix recall,
  and the S-curve does not move unless `b` and `r` move.

### 4.4 The fine print: min-wise independence

The theorem assumed `π` is a **uniformly random permutation of `U`**. You
cannot store one — `U` has `2⁶⁴` elements. So in practice everyone
substitutes a hash function `h` and uses `min over x ∈ A of h(x)`.

That substitution is *not* automatically valid. The property you need is:

> A family `H` is **min-wise independent** if for every set `X ⊆ U` and
> every `x ∈ X`, `P[ argmin over X of h = x ] = 1/|X|` when `h` is drawn
> uniformly from `H`.

This is a genuinely stronger requirement than the independence ladder of
doc [01](01-Hashing-Theory.md):

```
  INDEPENDENCE LADDER (doc 01) vs WHAT MINHASH NEEDS
  ────────────────────────────────────────────────────────
  universal (2-universal)   collisions bounded    NOT enough
  pairwise independent      any 2 values indep.   NOT enough
  k-wise independent        any k values indep.   ~enough for
                                                  small sets
  min-wise independent      argmin uniform        exactly right
  truly random permutation  everything            unimplementable
```

Broder, Charikar, Frieze and Mitzenmacher (STOC 1998) proved that an
**exactly** min-wise independent family needs at least `lcm(1..n)` members,
which is `e^(n − o(n))` — hopeless. So production uses
**ε-approximately min-wise independent** families, and the good news is
that they are cheap: a strongly universal (2-universal) family of the form

```
  h_{a,b}(x) = ((a·x + b) mod p) mod M     a ≠ 0, p prime > |U|
```

**Read it as:** pick two random coefficients, multiply and add modulo a
prime bigger than the universe, then fold into the output range. Two
random numbers per hash slot is the entire "permutation".

- `a, b` — the per-slot random coefficients; `a ≠ 0` keeps it a bijection
- `p` — a prime larger than `|U|`; `M` — the output range
- `ε` (epsilon) — the tolerated deviation from a perfectly uniform argmin;
  a family is `ε`-min-wise independent when every element's chance of
  winning is within a `(1 ± ε)` factor of `1/|X|`

This family is `ε`-min-wise independent with `ε = O(1/√|X|)` (Indyk, 1999,
for the `O(log(1/ε))`-wise independent construction; the affine family is
the workhorse in practice). For real documents with `|X| ≈ 1,000` shingles the
bias is a fraction of a percent and is swamped by the `1/√k` sampling
error.

**The rule that follows:** use an affine family over a Mersenne prime, or a
strong 64-bit mixer with per-hash seeds. Do **not** use
`hash(shingle) ^ seed_i` or `hash(shingle) + seed_i` to fake `k`
independent hashes — XOR-with-a-constant is a bijection that *preserves
ordering structure* in ways that visibly bias the argmin, and it is the
single most common bug in hand-rolled MinHash.

HuggingFace's `datatrove` — the library that produced FineWeb — uses
exactly the affine construction with the Mersenne prime `(1 << 61) − 1`
*(datatrove `src/datatrove/pipeline/dedup/minhash.py`, as of September
2026)*.

```
  p = 2⁶¹ − 1 = 2,305,843,009,213,693,951   (Mersenne prime M61)

  h_i(x) = ((a_i · x + b_i) mod p)          a_i, b_i drawn from
                                            a seeded RNG, i = 1…k
```

**Read it as:** one affine map per hash slot, taken modulo a prime just
under 2⁶¹ so that the multiply-add fits in 64-bit arithmetic and the
reduction is a shift-and-add rather than a division.

- `M61` — the Mersenne prime `2⁶¹ − 1`; `x mod M61` is computable as
  `(x & M61) + (x >> 61)` plus one conditional subtract, with no `idiv`

> **Java dev note.** That reduction is why M61 and not "some prime near
> 2⁶⁴". On x86-64 a 64-bit `idiv` is 30–90 cycles; the Mersenne trick is
> 3 cycles of `and`/`shift`/`add`. In Java you also need
> `Math.multiplyHigh(a, x)` (intrinsified to `mulx` since JDK 9) to get
> the top 64 bits of the 128-bit product before reducing, or you silently
> overflow. If you write `(a * x + b) % p` with `long` and `a, x ≈ 2⁶¹`,
> the multiply wraps and your "hash family" is not a family at all — every
> signature is subtly correlated and your Jaccard estimates come out high.
> This bug does not throw; it just makes dedup delete 3% too much.

### 4.5 One-permutation hashing: what pipelines actually run

Classical MinHash costs `O(d · k)` per document: `d` shingles times `k`
hash functions. For `d = 1,000` and `k = 128` that is 128,000 hash
evaluations *per document*, and at 2.3 × 10⁹ documents it is the single
most expensive line in the whole pipeline.

**One-permutation hashing (OPH)** (Li, Owen, Zhang, NIPS 2012) fixes it:

```
  CLASSICAL MINHASH               ONE-PERMUTATION HASHING
  ─────────────────               ───────────────────────
  for each of k hashes:           hash each shingle ONCE
    scan all d shingles           bucket it by the high bits
    keep the min                  keep the min within each bucket

  cost O(d · k)                   cost O(d + k)

   d=1000, k=128                   d=1000, k=128
   → 128,000 hashes                → 1,000 hashes
```

```
  hash space [0, 2⁶⁴)  split into k = 8 equal bins
  ┌────┬────┬────┬────┬────┬────┬────┬────┐
  │ b0 │ b1 │ b2 │ b3 │ b4 │ b5 │ b6 │ b7 │
  │ 41 │ 17 │ ∅  │ 93 │ 8  │ ∅  │ 55 │ 12 │  ← min per bin
  └────┴────┴────┴────┴────┴────┴────┴────┘
                 ▲            ▲
                 └─ EMPTY BINS are the problem
```

An empty bin has no minimum. Naively assigning a sentinel makes the
estimator biased — two documents both missing bin 2 would "agree" on a
sentinel that carries no information. **Densification** fixes it by
borrowing a value from a non-empty bin, chosen by a hash of the bin index:

- Shrivastava and Li (UAI 2014) — improved densification, unbiased.
- Shrivastava (ICML 2017) — **optimal densification**, variance-optimal,
  still `O(d + k)`, using tailored 2-universal hashes for the borrow.

Modern implementations pair OPH + optimal densification with **b-bit
minwise hashing** (Li and König, KDD 2010): keep only the low `b` bits of
each min-hash, typically `b = 1..8`. A 1-bit signature of length `k`
is `k` bits total instead of `64k`, at the cost of a correction term,
because two random values agree on 1 bit half the time by chance:

```
  P[ low bit matches ] = J + (1 − J)/2
  ⇒  Ĵ = 2·(observed match rate) − 1
```

**Read it as:** a 1-bit match happens either because the min-hashes truly
agree (probability `J`) or because two different values happened to share
their last bit (probability `1/2`). Invert that to recover `J`.

The trade is real: 1-bit signatures need roughly `3×` more slots to hit
the same variance, but each slot is `64×` smaller, so net memory drops by
about `20×`. That is why b-bit minwise is standard in ad-tech and
recommender candidate generation where the sketch table lives in RAM.

> **Java dev note.** Lucene's
> `org.apache.lucene.analysis.minhash.MinHashFilter` (in
> `lucene-analysis-common`, stable API across 9.x and 10.x) is
> one-permutation hashing in disguise: its defaults are `hashCount=1`,
> `bucketCount=512`, `hashSetSize=1`, `withRotation=true`. One hash
> function, 512 buckets, keep the minimum in each, and `withRotation` is
> the densification step for empty buckets. You can wire it into an
> Elasticsearch/OpenSearch analyzer and get a `min_hash` fingerprint field
> without writing a line of MinHash yourself — then a `terms` query on
> that field *is* the LSH probe.

### 4.6 Merging, containment, and the streaming view

MinHash signatures **merge**, which is what makes them a sketch in the
sense of doc [06](06-Streaming-Algorithms.md):

```
  sig(A ∪ B)[i] = min( sig(A)[i], sig(B)[i] )     for all i
```

**Read it as:** the min-hash of a union is the element-wise minimum of the
two signatures. Union is free; you never re-read the documents.

That gives you a commutative, associative, idempotent merge — a semilattice
— so signatures survive arbitrary re-partitioning, retries and out-of-order
delivery. Exactly the property that lets HLL sketches ride a Kafka topic.

**Intersection does not merge.** You cannot recover `sig(A ∩ B)` from the
two signatures — only *estimate* `J`, and from `J` plus cardinalities:

```
  |A ∩ B| ≈ Ĵ · (|A| + |B|) / (1 + Ĵ)

  containment(A in B) = |A ∩ B| / |A|
```

**Read it as:** Jaccard plus the two set sizes determines the intersection
size algebraically; containment is that intersection divided by the smaller
side, and it is *asymmetric*.

- `containment` — the right metric when a short document is embedded in a
  long one; Jaccard punishes size mismatch, containment does not

Containment is what data-lake table-discovery systems need ("is this
column a subset of that column?"), and it needs its own indexing scheme —
**LSH Ensemble** (Zhu, Nargesian, Pu, Miller, VLDB 2016) partitions by set
size so that the S-curve can be corrected per partition.

> **Contrast with Theta sketches.** Apache DataSketches ships a Theta
> sketch with `Union`, `Intersection`, `AnotB` and a `JaccardSimilarity`
> helper *(datasketches-java v9.0.0 targets JDK 25+, as of September
> 2026)*. Theta gives you a **better** Jaccard estimate than MinHash for
> the same memory, because it is a KMV sketch that adapts its sampling
> rate. But it gives you **no bucketing** — you still have to nominate the
> pair. Use Theta when you have two named sets and want their overlap; use
> MinHash when you have a billion unnamed sets and want to *find* the
> overlapping ones. Different jobs, and the difference is §7.

---

## 5. Worked micro-example: ten hashes, two sentences

Small, honest numbers. Two documents differing in one word:

```
  A: the quick brown fox jumps over the lazy dog
  B: the quick brown fox leaps over the lazy dog
                         ^^^^^
```

3-word shingles, and we number every shingle in the union `0…9`:

| id | shingle | in A | in B |
|---|---|---|---|
| 0 | the quick brown | yes | yes |
| 1 | quick brown fox | yes | yes |
| 2 | brown fox jumps | yes | — |
| 3 | fox jumps over | yes | — |
| 4 | jumps over the | yes | — |
| 5 | over the lazy | yes | yes |
| 6 | the lazy dog | yes | yes |
| 7 | brown fox leaps | — | yes |
| 8 | fox leaps over | — | yes |
| 9 | leaps over the | — | yes |

```
  A = {0,1,2,3,4,5,6}      |A| = 7
  B = {0,1,5,6,7,8,9}      |B| = 7
  A ∩ B = {0,1,5,6}        |A ∩ B| = 4
  A ∪ B = {0,…,9}          |A ∪ B| = 10

  J(A, B) = 4 / 10 = 0.40
```

**Read it as:** one changed word out of nine destroyed three of the seven
3-shingles on each side, so the true Jaccard similarity is 0.40. Note how
brutal that is — 89% of the words are identical and `J` is 0.40. Shingle
similarity is *much* harsher than word overlap, which is precisely why
thresholds of 0.7–0.9 mean "nearly identical document", not "similar".

Now ten hash functions `h(x) = (a·x + b) mod 11` (11 is prime and larger
than the universe size 10):

| # | `h(x)` | min over A | min over B | match? |
|---|---|---|---|---|
| 1 | (2x+1)%11 | 0 (at id 5) | 0 (at id 5) | **yes** |
| 2 | (3x+2)%11 | 0 (at id 3) | 1 (at id 7) | no |
| 3 | (5x+3)%11 | 0 (at id 6) | 0 (at id 6) | **yes** |
| 4 | (7x+4)%11 | 0 (at id 1) | 0 (at id 1) | **yes** |
| 5 | (4x+6)%11 | 0 (at id 4) | 1 (at id 7) | no |
| 6 | (6x+5)%11 | 0 (at id 1) | 0 (at id 1) | **yes** |
| 7 | (8x+7)%11 | 0 (at id 6) | 0 (at id 6) | **yes** |
| 8 | (9x+8)%11 | 0 (at id 4) | 1 (at id 9) | no |
| 9 | (10x+9)%11 | 3 (at id 6) | 0 (at id 9) | no |
| 10 | (x+1)%11 | 1 (at id 0) | 1 (at id 0) | **yes** |

```
  matches = 6 of 10
  Ĵ = 0.60          true J = 0.40
```

**Read it as:** six of the ten signature slots agreed, so the estimator
reports 0.60 where the truth is 0.40.

**This is the honest part.** The estimate is off by 0.20. Is that a bug?
Check the theory before you debug the code:

```
  σ(Ĵ) at k = 10, J = 0.40
    = √( 0.40 × 0.60 / 10 ) = √0.024 = 0.155

  observed error 0.20 = 1.29 σ
```

**Read it as:** with only ten hashes, a one-and-a-third-sigma deviation is
completely ordinary — it happens about 20% of the time. The estimator is
fine; `k = 10` is useless. At `k = 112` the same standard error drops to
0.046, and at `k = 260` to 0.030.

Look at the argmin column too — every match happened because the winning
shingle was in `{0, 1, 5, 6}`, the intersection, exactly as the §4.2 proof
says. Row 9 is instructive: `h9` is `(−x + 9) mod 11`, a *reversal*, and
its argmin over `A` is id 6 while over `B` it is id 9. A monotone-ish or
degenerate map like that is where approximate min-wise independence
degrades. Ten affine maps over a universe of size 10 is nowhere near a
random permutation — that is the second reason the estimate ran high, and
it is the small-scale version of §11.1.

---

## 6. SimHash: the same trick for cosine similarity

MinHash answers "how much do these two *sets* overlap". A lot of the time
your objects are not sets but **weighted vectors** — tf-idf, click counts,
embeddings — and the metric you care about is **cosine similarity**.
SimHash (Charikar, STOC 2002) is the LSH family for that, and it produces
something even nicer: a single fixed-width **fingerprint** whose Hamming
distance approximates angular distance.

### 6.1 Random hyperplanes, and the `1 − θ/π` derivation

Take a random unit vector `r ∈ ℝ^d` (each coordinate drawn from a standard
normal, so the direction is uniform on the sphere). Define one bit:

```
  h_r(v) = 1  if r · v ≥ 0
           0  otherwise
```

**Read it as:** the hyperplane through the origin with normal `r` cuts
space in two; the bit records which side `v` fell on.

- `r` — random normal vector, `r ∈ ℝ^d`, components `~ N(0, 1)`
- `r · v` — dot product; its sign is all we keep
- `d` — dimension of the vector space

> **Theorem (Goemans–Williamson geometry, used by Charikar).**
> `P[ h_r(u) = h_r(v) ] = 1 − θ(u, v)/π`, where `θ` is the angle between
> `u` and `v`.

**Proof in one picture.** The bits differ exactly when the hyperplane
separates `u` from `v`. Project everything onto the 2-D plane spanned by
`u` and `v`; a uniformly random hyperplane in `ℝ^d` intersects that plane
in a uniformly random line through the origin.

```
      2-D plane spanned by u and v

              u
              │╲   θ
              │ ╲
              │  ╲
     ─────────┼───╲───────── random line, uniform angle
              │    ╲
              │     v

  The line separates u from v  ⇔  it falls inside the
  wedge of angle θ (or the antipodal wedge of angle θ).

  total angle available = π   (a line is its own opposite)
  separating angle      = θ

  ⇒ P[ separated ] = θ / π
  ⇒ P[ same bit  ] = 1 − θ / π
```

**Read it as:** the chance the coin comes up "match" falls linearly in the
angle, from 1 at `θ = 0` to 0 at `θ = π`. This is a locality-sensitive
family for **angular distance** — and note that it is `θ`, not `cos θ`,
that is linear in the collision probability.

- `θ` (theta) — angle between `u` and `v`, in radians, `θ ∈ [0, π]`
- `π` (pi) — 3.14159…, the half-turn; here it is a normaliser, not the
  permutation of §4.2 (unfortunate collision of notation, universal in the
  literature)

Concatenate `f` such bits and you have an `f`-bit fingerprint whose
Hamming distance is an unbiased scaled estimate of the angle:

```
  E[ Hamming(fp(u), fp(v)) ] = f · θ / π
```

**Read it as:** expected bit disagreements equals fingerprint width times
the fraction of a half-turn between the two vectors.

Here is the table that stops people misusing SimHash. `f = 64`:

| cos θ | θ (rad) | E[Hamming] / 64 | P[Hamming ≤ 3] |
|---|---|---|---|
| 0.999 | 0.045 | 0.91 | 98.7% |
| 0.99 | 0.141 | 2.88 | 67.4% |
| 0.98 | 0.200 | 4.08 | 41.1% |
| 0.95 | 0.318 | 6.47 | 10.1% |
| 0.90 | 0.451 | 9.19 | 1.3% |
| 0.80 | 0.644 | 13.11 | ~0% |

**The lesson:** Google's production setting of `f = 64, k = 3` — from
Manku, Jain and Das Sarma, *Detecting Near-Duplicates for Web Crawling*,
WWW 2007, validated on a repository of **8 billion pages** — catches
documents at cosine ≈ 0.999 and essentially nothing else. That is
deliberate. A crawler wants to detect **mirrors and re-crawls**, not
"related articles". If you copy `f = 64, k = 3` into a plagiarism detector
you will find nothing, and you will blame the algorithm.

### 6.2 Building the fingerprint

SimHash is usually described procedurally, and the procedure hides the
hyperplanes. Here is both views at once:

```
  FOR EACH FEATURE (token, shingle, embedding dim):
    hash it to f bits          ← these bits ARE the signs of
                                 the f random hyperplanes,
                                 pseudo-randomly generated
    for bit position j in 0..f-1:
       if bit j of hash == 1:  V[j] += weight
       else:                   V[j] -= weight

  FINALLY:
    fingerprint bit j = 1 if V[j] > 0 else 0
```

```
  worked, f = 8, three weighted features
  ─────────────────────────────────────────────────────
  feature      w    hash bits        contribution
  "jaguar"     3    1 0 1 1 0 0 1 0  +3 −3 +3 +3 −3 −3 +3 −3
  "car"        2    0 1 1 0 1 0 1 1  −2 +2 +2 −2 +2 −2 +2 +2
  "engine"     1    1 1 0 0 1 1 0 1  +1 +1 −1 −1 +1 +1 −1 +1
  ─────────────────────────────────────────────────────
  V                                  +2  0 +4  0  0 −4 +4  0
  fingerprint                         1  0  1  0  0  0  1  0
```

**Read it as:** each feature votes on each bit, weighted by its
importance; the fingerprint records the sign of the vote total. `V[j] = 0`
is a genuine tie — pick a deterministic tiebreak (0) and keep it stable
across versions.

Why this is the hyperplane construction: the `f` hash bits of a feature
are its `f` coordinates' signs against `f` fixed pseudo-random hyperplanes,
and summing the signed weights is computing `sign(r_j · v)` for each `j`
with `v` the sparse weight vector. The `±1` entries make each `r_j` a
random Rademacher vector rather than Gaussian, which is fine — the sign
distribution is close enough for `d` large.

The cost profile is what makes SimHash attractive at crawl scale:

| | MinHash (k=112) | SimHash (f=64) |
|---|---|---|
| Signature size | 896 bytes | **8 bytes** |
| Build cost/doc | `O(d + k)` with OPH | `O(d · f / 64)` |
| Compare cost | 112 int compares | **1 XOR + POPCNT** |
| Metric | Jaccard (sets) | cosine / angular |
| Weights? | no (sets only) | **yes, natively** |

> **Java dev note.** A 64-bit SimHash fingerprint is a `long`, and the
> distance is literally `Long.bitCount(a ^ b)` — HotSpot intrinsifies
> `bitCount` to a single `POPCNT` instruction on any x86-64 since Nehalem
> and to `CNT`+`ADDV` on AArch64. That is ~1 cycle. With the Vector API
> (`jdk.incubator.vector`, still incubating as of Java 25 LTS) you can
> XOR-and-popcount eight fingerprints per `LongVector` op and scan a
> million-entry table in under a millisecond per core. This is the one
> place in this whole document where brute force is genuinely viable up to
> a few million objects — measure before you build an index.

### 6.3 The Hamming-distance problem, solved by pigeonhole

Fingerprints are only useful if you can *find* the near ones. Manku et al.
state it cleanly:

> Given a collection of `f`-bit fingerprints and a query fingerprint `q`,
> find all fingerprints within Hamming distance `k`.

Naive scan is `O(N)` per query — 8 billion popcounts. The trick is pure
pigeonhole, and it is **banding again, one level down**:

```
  f = 64 bits, split into 4 blocks of 16
  ┌────────┬────────┬────────┬────────┐
  │ B0(16) │ B1(16) │ B2(16) │ B3(16) │
  └────────┴────────┴────────┴────────┘

  If two fingerprints differ in at most k = 3 bits, then at
  most 3 of the 4 blocks can contain a differing bit.
  ⇒ AT LEAST ONE BLOCK IS IDENTICAL.

  So: build 4 sorted tables, table i sorted by block i.
      For a query, binary-search each table on its block,
      then popcount-verify the candidates.

  RECALL IS 100% — this is exact, not probabilistic.
```

**Read it as:** with `b` blocks and a tolerance of `k < b` differing bits,
some block must survive untouched; indexing on each block in turn cannot
miss a true neighbour.

The cost is in the candidate volume. With 16-bit blocks there are only
65,536 distinct block values, so at `N = 8 × 10⁹` the average bucket holds
**122,000** fingerprints — four probes returning half a million candidates
per query. Manku's fix is to use *more* tables with *longer* prefixes: pick
`d′ > f/(k+1)` bits as the sorted prefix and enumerate the
`C(blocks, ·)` permutations that keep those bits fixed. His deployed
configuration uses **20 tables** for `f = 64, k = 3`, trading 20× the index
memory for prefix buckets small enough to scan.

```
  TRADE CURVE (f = 64, k = 3)
  ─────────────────────────────────────────────────────
  4 tables,  16-bit prefix  → 122,000 cands/probe, 1× RAM
  10 tables, 24-bit prefix  → ~477 cands/probe,   2.5× RAM
  20 tables, 32-bit prefix  → ~1.9 cands/probe,   5× RAM

  (prefix bucket ≈ N / 2^prefix, N = 8×10⁹)
```

That is a pure memory-for-latency dial, and it is exactly the same dial as
`b` in §7 — more tables, more probes, higher recall per unit of scanning.

---

## 7. The LSH framework: what makes any of this legal

MinHash and SimHash are two instances of one definition. Once you see the
definition, you can recognise (or reject) an LSH scheme in thirty seconds.

### 7.1 The definition

> A family `H` of hash functions is **`(d₁, d₂, p₁, p₂)`-sensitive** for a
> distance `D` if, for `h` drawn uniformly from `H`:
>
> - `D(x, y) ≤ d₁` ⇒ `P[ h(x) = h(y) ] ≥ p₁`
> - `D(x, y) ≥ d₂` ⇒ `P[ h(x) = h(y) ] ≤ p₂`
>
> with `d₁ < d₂` and `p₁ > p₂`.

**Read it as:** close things collide often, far things collide rarely, and
the family says nothing at all about the gap in between.

- `d₁, d₂` — the "close" and "far" distance thresholds you care about
- `p₁, p₂` — the guaranteed collision floor for close pairs and ceiling
  for far pairs

```
  p ▲
  1 ┤ ●───────●
    │          ╲            p₁ = floor for close pairs
  p₁┤ · · · · · ●
    │            ╲
    │             ╲    ← NOTHING IS PROMISED IN HERE
  p₂┤ · · · · · · ·●
    │               ╲──────●
  0 ┼────┬──────────┬──────────► distance D
       d₁          d₂
```

Filling in our two families:

| Family | Distance | `P[collision]` |
|---|---|---|
| MinHash | Jaccard `1 − J` | `J` |
| SimHash | angular `θ/π` | `1 − θ/π` |
| p-stable (§8) | Euclidean `‖u−v‖` | decreasing in `‖u−v‖` |
| Bit sampling | Hamming `H/f` | `1 − H/f` |

All four have the same shape: **collision probability is a decreasing
function of distance.** That is the whole requirement. The gap between
`p₁` and `p₂` is usually small — for MinHash at `d₁ = 0.2, d₂ = 0.4` it is
0.8 versus 0.6 — and useless on its own. Amplification is what makes it
useful.

### 7.2 Amplification: AND and OR

```
  AND-construction (r rows)      OR-construction (b bands)
  ─────────────────────          ─────────────────────────
  g(x) = [h₁(x), …, h_r(x)]      collide if ANY g_j matches
  collide iff ALL r match

  P → p^r                        P → 1 − (1 − P)^b

  pushes ALL probabilities       pushes ALL probabilities
  DOWN, but the small ones       UP, but the large ones
  much faster                    much faster
```

Compose them — AND first, then OR — and you get a sigmoid that is steep
wherever you put it. That composition is the **banding technique**.

### 7.3 Banding and the S-curve

Split the `k`-slot signature into `b` bands of `r` rows each, `k = b · r`.
Hash each band to a bucket. Two documents are a **candidate pair** if they
share a bucket in at least one band.

```
  sig(A), k = 12, b = 4, r = 3

  ┌────┬────┬────┬────┐
  │ 17 │ 88 │  2 │ 45 │
  │  4 │  9 │ 31 │  7 │   ← each column is one band
  │ 63 │ 12 │ 55 │ 21 │
  └────┴────┴────┴────┘
    │    │    │    │
    ▼    ▼    ▼    ▼
   H()  H()  H()  H()       H = any ordinary hash, e.g. xxHash3
    │    │    │    │
  0x3A 0x91 0x0C 0xF7       ← 4 bucket keys emitted per document

  emit ("band0:0x3A", docId), ("band1:0x91", docId), …
  group by key → every group is a candidate cluster
```

Derivation, four lines, each an independent-events step:

```
  P[ one row matches ]            = s          (§4.2 theorem)
  P[ all r rows in a band match ] = s^r        (AND)
  P[ band does not match ]        = 1 − s^r
  P[ no band matches ]            = (1 − s^r)^b
  ─────────────────────────────────────────────
  P[ candidate pair ]  =  1 − (1 − s^r)^b
```

**Read it as:** a pair escapes detection only if every single band fails,
and each band fails unless all `r` of its rows agree; multiply the failure
probabilities and subtract from one.

- `s` — the true Jaccard similarity of the pair (`s = J`)
- `b` — number of bands; `r` — rows per band; `k = b · r`
- The independence across rows comes from the `k` hash functions being
  independent; across bands it follows because bands are disjoint row sets

The **approximate threshold** — the steepest point, where the curve crosses
roughly one half — is:

```
  t ≈ (1/b)^(1/r)
```

**Read it as:** the similarity at which the S-curve turns on. Raise `r` and
the threshold rises (harder to match a whole band); raise `b` and the
threshold falls (more chances to match).

### 7.4 Worked tuning: reproducing the FineWeb configuration

The task: dedup a Common Crawl snapshot at a Jaccard threshold around
0.75, with `k = 112` hashes. Enumerate the factorisations of 112:

| `b` | `r` | `t = (1/b)^(1/r)` | `P` at s=0.75 | `P` at s=0.50 |
|---|---|---|---|---|
| 56 | 2 | 0.134 | 100% | 100% |
| 28 | 4 | 0.435 | 100% | 83.6% |
| 16 | 7 | 0.673 | 89.9% | 11.8% |
| **14** | **8** | **0.719** | **77.2%** | **5.3%** |
| 8 | 14 | 0.862 | 13.4% | 0.05% |
| 7 | 16 | 0.885 | 6.8% | 0.01% |
| 4 | 28 | 0.952 | 0.1% | ~0% |

`b = 14, r = 8` puts the knee at 0.719 and is what `datatrove`'s
`MinhashConfig` ships as its default (`n_grams=5, num_buckets=14,
hashes_per_bucket=8`, as of September 2026). The full curve:

```
  P[candidate] for b = 14, r = 8   (k = 112)

1.00 |                                               ##########
     |                                             ###
     |                                            ##
     |                                           ##
0.80 |                                           #
     |                                          ##
     |                                         ##
     |                                        ##
0.60 |                                        #
     |                                       ##
     |                                       #
     |                                      ##
0.40 |                                     ##
     |                                    ##
     |                                   ##
     |                                  ##
0.20 |                                 ##
     |                                ##
     |                              ###
     |                          #####
0.00 |###########################
     +---------------------------------------------------------
      0         0.2        0.4         0.6    t   0.8        1.0
      ^          ^          ^           ^     ^    ^          ^
```

Point-by-point, and this table is worth checking against the published
FineWeb numbers because it validates the whole derivation:

| similarity `s` | `1 − (1 − s⁸)¹⁴` | FineWeb paper states |
|---|---|---|
| 0.70 | 0.5645 | 56% |
| 0.75 | 0.7716 | 77% |
| 0.80 | 0.9235 | 92% |
| 0.85 | 0.9884 | 98.8% |

Exact agreement. *(FineWeb: Penedo et al., NeurIPS 2024 Datasets and
Benchmarks, arXiv:2406.17557; the released corpus is ~15T tokens.)*

**The tuning recipe, as a procedure:**

```
  1. Pick the threshold t from PRODUCT requirements, not
     from the algorithm. Translate it with the §3.1 edit
     table: "t = 0.75 means we catch ≤3% word changes".

  2. Pick k from your error budget and your memory budget:
     σ = 1/(2√k); k = 112..256 covers almost everything.

  3. Enumerate factorisations k = b·r. Reject any whose
     (1/b)^(1/r) is far from t.

  4. For the survivors, tabulate P(s) at four points:
       s = t − 0.15   (false positives you will pay to verify)
       s = t − 0.05   (the grey zone)
       s = t          (should be ~0.5–0.8)
       s = t + 0.10   (recall on the pairs you care about)

  5. Multiply the false-positive column by N²/2 to get the
     candidate volume. If that number does not fit in your
     shuffle budget, raise r. If recall is short, raise b —
     which means raising k.
```

Step 5 is the one people skip. Run it for a snapshot:

```
  N = 2.3 × 10⁹ documents
  suppose the corpus has ~10⁻⁹ of pairs above s = 0.4
    (dissimilar pairs dominate: assume s ≈ 0.1 typical)

  P(candidate | s = 0.1) = 1 − (1 − 0.1⁸)¹⁴ = 1.4 × 10⁻⁷
  spurious candidate pairs ≈ 2.64×10¹⁸ × 1.4×10⁻⁷
                           ≈ 3.7 × 10¹¹

  ⇒ 370 BILLION false candidate pairs to verify.
```

**Read it as:** even a collision probability of one in seven million is
catastrophic when multiplied by 2.6 quintillion pairs. This is why real
pipelines never materialise candidate *pairs* — they group by bucket key
and run union-find on the groups (§9.4), and why `r = 8` rather than
`r = 4` is not a nicety. At `r = 4, b = 28`, `P(cand | s = 0.1)` is
`2.8 × 10⁻³` and you would emit `7 × 10¹⁵` pairs. The pipeline would never
finish.

> **Key idea.** `r` controls survival of the *background*, `b` controls
> recall of the *signal*. Because the background is `N²` and the signal is
> `O(N)`, `r` is a load-bearing capacity decision, not a quality knob.
> Get `r` wrong and you do not get worse results, you get no results.

### 7.5 The ρ exponent: why LSH is sublinear at all

The theoretical statement behind all of this (Indyk and Motwani, STOC
1998) is:

```
        log(1/p₁)
  ρ = ─────────────         query time  O(n^ρ · log n)
        log(1/p₂)           space       O(n^(1+ρ))
```

**Read it as:** `ρ` (rho) is the exchange rate between how much better
close pairs collide than far pairs. Smaller `ρ` means a sharper family and
a faster query; `ρ = 1` means no better than a linear scan.

- `p₁` — collision probability at the "close" distance `d₁`
- `p₂` — collision probability at the "far" distance `d₂`
- `n` — number of indexed points

| Family | `ρ` for `c`-approximate NN | Source |
|---|---|---|
| Bit sampling / Hamming | `1/c` | Indyk–Motwani 1998 |
| MinHash (Jaccard) | `1/c` | Broder 1997 |
| SimHash (angular) | `≈ 1/c` | Charikar 2002 |
| p-stable Euclidean | `1/c` | Datar et al. 2004 |
| **Ball-carving Euclidean** | **`1/c²`** | Andoni–Indyk 2006 |
| **Cross-polytope angular** | **`1/(2c²−1)`** | Andoni et al. 2015 |

At `c = 2`, `ρ = 1/c²` gives `n^0.25` — for `n = 10⁹` that is about 178
probes instead of a billion. That is the entire theoretical payoff, and
`1/c²` is known to be optimal for Euclidean LSH (O'Donnell, Wu, Zhou,
2014). Note the honest part: these are *worst-case, data-oblivious*
guarantees. The graph indexes of Part 3 have **no** such guarantee and
beat LSH badly on real data — §12 is where that fight happens.

---

## 8. LSH for Euclidean and angular distance

Sets and documents were the historical motivation. Vectors are the modern
one, and the framework carries over unchanged — only the family swaps.

### 8.1 p-stable LSH for Euclidean distance

Datar, Immorlica, Indyk and Mirrokni (SoCG 2004) built the family that
every "LSH for vectors" implementation descends from:

```
              ⌊  a · v + β  ⌋
  h_{a,β}(v) = │ ───────────── │
              ⌊      w        ⌋
```

**Read it as:** project the vector onto a random Gaussian direction, shift
it by a random offset, and report which fixed-width slot along that line it
landed in. Nearby vectors project to nearby positions and usually share a
slot.

- `a ∈ ℝ^d` — random vector, each component `~ N(0, 1)` (a *2-stable*
  distribution: any linear combination of Gaussians is Gaussian)
- `β` (beta) — random offset, uniform on `[0, w)`; it removes the
  arbitrary alignment of the grid
- `w` — bucket width, the one tuning knob; larger `w` = more collisions
- `⌊·⌋` — floor

**Why "stable" matters.** Because the normal distribution is 2-stable,
`a · u − a · v` is distributed exactly as `‖u − v‖ · N(0, 1)`. The
projected gap is the true distance times one standard normal — so the
collision probability depends on `u` and `v` *only through `‖u − v‖`*,
which is precisely the LSH requirement:

```
             w
  p(c) = ∫  (1/c)·f(t/c)·(1 − t/w) dt     c = ‖u − v‖
            0
```

**Read it as:** integrate over all possible projected gaps `t`, weighting
by the density of that gap and by the probability that a randomly offset
grid does not cut between two points `t` apart.

- `f` — density of the absolute value of a standard normal
- `(1 − t/w)` — probability the random offset `β` does not place a
  boundary inside a gap of length `t` (zero when `t ≥ w`)

`p(c)` is monotonically decreasing in `c`, which is all §7.1 asked for.
Then band it exactly as before: `r` concatenated `h` values form a bucket
key, `b` tables give the OR.

### 8.2 Angular: SimHash, and the cross-polytope upgrade

For cosine/angular the base family is §6's random hyperplane. The
state-of-the-art refinement is **cross-polytope LSH** (Andoni, Indyk,
Laarhoven, Razenshteyn, Schmidt, NIPS 2015): rotate the normalised vector
by a random rotation and hash to the **nearest of the `2d` signed
coordinate axes** `±e₁ … ±e_d` instead of to a single sign bit.

```
  hyperplane LSH:   1 bit per hash   → 2 buckets
  cross-polytope:   log₂(2d) bits    → 2d buckets

  one hash carries more information ⇒ fewer hashes needed
  ⇒ ρ improves from ~1/c to 1/(2c² − 1)
```

The random rotation is the expensive part; in practice it is approximated
by three rounds of **pseudo-random rotation** (Hadamard transform + random
sign flips), which is `O(d log d)` instead of `O(d²)`. This is the same
Fast Johnson–Lindenstrauss machinery used in random-projection
dimensionality reduction.

### 8.3 Two practical amplifiers

- **Multi-probe LSH** (Lv, Josephson, Wang, Charikar, Li, VLDB 2007).
  Instead of `b` tables each probed once, probe *neighbouring buckets* in
  a few tables, ordered by a success-probability score. Reaches the same
  recall with roughly `10–20×` fewer tables, which converts an index that
  did not fit in RAM into one that does. This is the single most important
  practical LSH improvement and it is why "LSH needs hundreds of tables"
  is a 2004 fact, not a 2026 one.
- **LSH Forest** (Bawa, Condie, Ganesan, WWW 2005). Replace fixed `r` with
  a prefix tree over hash values, so the effective `r` adapts per query.
  Removes the need to know the threshold in advance — useful when your
  data's similarity distribution shifts, which for a crawler it does every
  month.

| Metric | Family | Where you meet it |
|---|---|---|
| Jaccard | MinHash | Spark `MinHashLSH`, datatrove |
| Angular | SimHash / cross-polytope | crawlers, FALCONN |
| Euclidean | p-stable + multi-probe | Spark `BucketedRandomProjectionLSH`, FAISS `IndexLSH` |
| Hamming | bit sampling | fingerprint tables (§6.3) |

> **Java dev note.** Spark MLlib ships both families —
> `org.apache.spark.ml.feature.MinHashLSH` (Jaccard) and
> `BucketedRandomProjectionLSH` (Euclidean), both present through Spark
> 4.1 *(as of September 2026)*. They expose `numHashTables` (that is `b`)
> and, for the Euclidean one, `bucketLength` (that is `w`). Crucially they
> expose `approxSimilarityJoin(dfA, dfB, threshold)` — a **self-join** —
> which is the operation this whole document exists to make possible.
> There is no `r` parameter: Spark's implementation uses `r = 1` per table
> and relies on `b` alone, which means the S-curve is `1 − (1 − s)^b`, a
> much gentler curve than §7.4's. For dedup at web scale that is the wrong
> shape and you will drown in candidates; for a few million rows it is
> fine. Know which regime you are in before you reach for it.

---

## 9. MinHash at scale: the four-stage pipeline

Here is what the FineWeb/datatrove pipeline actually does, and why it has
four stages instead of one. The shape generalises to any MinHash+LSH job.

```
  STAGE 1  SIGNATURE
    read docs → normalise → 5-shingle → OPH minhash
    emit, per bucket j ∈ 0..13:
        (band_hash_j, doc_id)
    write to  sig/band=j/part-NNNNN
                                              │
  STAGE 2  BUCKETS                            ▼
    for each band j (14 independent jobs):
      sort/group by band_hash
      within each group, emit duplicate PAIRS
        (or edges into a union-find)
                                              │
  STAGE 3  CLUSTER                            ▼
    union-find over all edges from all bands
    → connected components
                                              │
  STAGE 4  FILTER                             ▼
    keep one representative per component,
    drop the rest; rewrite the corpus
```

**Why four stages and not one map-reduce?** Because stage 2 is `14`
*independent* shuffles that can run on different machines at different
times, and stage 3 is a global operation that must see all of them. If you
fuse them you need all 14 bands' worth of shuffle resident at once.
Splitting them means the peak disk requirement is one band, not fourteen.

### 9.1 Sizing arithmetic you should do before writing code

```
  N = 2.3 × 10⁹ documents, k = 112, b = 14, u64 hashes

  signature, in memory      112 × 8 B          =    896 B/doc
  stage-1 output per band   8 hashes × 8 B
                            + 8 B doc id       =     72 B
  stage-1 output, all bands 14 × 72 B          =  1,008 B/doc
  ────────────────────────────────────────────────────────
  TOTAL SHUFFLE VOLUME      2.3×10⁹ × 1,008 B  =  2.32 TB

  raw corpus text (≈4 KB/doc)                  =  9.2 TB
  ⇒ signatures are 25% of the corpus
```

**Read it as:** MinHash signatures are *not* small compared to the data.
The win here is never space — it is that 2.3 TB can be **sorted**, and
9.2 TB cannot be **self-joined**. You are trading a quadratic compute for
a linear-ish shuffle.

Real cluster numbers to calibrate against, all *as of September 2026*:

| Pipeline | Config | Cost |
|---|---|---|
| FineWeb (datatrove) | 112 hashes, per-snapshot, ~96 snapshots | the dominant stage of the whole 15T-token build |
| NVIDIA NeMo Curator | 260 hashes, J ≥ 0.8, GPU (cuDF/RAPIDS) | 2.1 h on 256 A100s; removed 22% of remaining docs |
| NeMo Curator, general | MinHash+LSH on GPU vs CPU | weeks → hours; 10–20× end-to-end |

### 9.2 Skew is the failure that actually pages you

Bucket sizes are power-law distributed, because the web is. One bucket per
band will contain every "404 Not Found" page, every empty template, every
GPL licence.

```
  BUCKET SIZE HISTOGRAM (typical crawl band)
  size    1  ████████████████████████████  86%
  size    2  ██████                         9%
  3..10      ███                            4%
  10..10³    █                             <1%
  10³..10⁶   ▏                          ~200 buckets
  > 10⁶      ▏                            2 buckets  ← these
                                                       kill you

  work inside a bucket of size m = m(m−1)/2 pairs
  m = 10⁷  ⇒  5 × 10¹³ pairs in ONE reducer task
```

**Read it as:** 99.9% of your buckets are trivial and two of them contain
the entire runtime. This is a textbook skewed join, and it has textbook
fixes.

Three fixes, in order of preference:

1. **Exact-dedup first.** Hash the normalised document with SHA-256 and
   collapse exact duplicates before MinHash. This alone removes most of
   the mega-buckets, because they are usually *identical*, not merely
   similar. Every serious pipeline does exact dedup as a separate,
   cheaper, earlier stage.
2. **Emit edges to a union-find, not pairs.** Inside a bucket of size `m`,
   emit `m − 1` edges to a single representative rather than `m(m−1)/2`
   pairs. Linear instead of quadratic, and the connected components come
   out the same.
3. **Cap bucket size.** Drop or sample buckets above a cap (10⁴ is
   typical). You lose a little recall on genuinely huge duplicate families,
   where losing recall costs you nothing because you were going to keep
   one representative anyway.

> **Java dev note.** This is the same skewed-join pathology you already
> know from Spark, and the same instrumentation applies: look at the task
> duration distribution in the stage view, find the two tasks at 40× the
> median, and check `spark.sql.adaptive.skewJoin.enabled`. Adaptive Query
> Execution will split a skewed *partition*, but it cannot split a skewed
> *key* — and a MinHash mega-bucket is one key. Salting does not help
> either, because the whole point of the key is that everything under it
> must meet. Fix 2 above is the only structural answer.

### 9.3 The transitivity trap

Near-duplication is **not transitive**. `J(A,B) = 0.8` and `J(B,C) = 0.8`
permits `J(A,C) = 0.6`.

```
  A ──0.8── B ──0.8── C ──0.8── D ──0.8── E
  │                                        │
  └────────────── 0.35 ────────────────────┘

  connected components → {A,B,C,D,E} → keep 1, drop 4
  but A and E are NOT near-duplicates.
```

Union-find over LSH edges computes **connected components**, not cliques,
so a chain of gradual variants collapses into one cluster and you delete
documents you never intended to. Clique-finding is NP-hard and nobody does
it. The practical mitigations are: raise the threshold (shortens chains),
cap component size, or accept the loss — for pretraining data, over-deleting
a variant chain is usually harmless, whereas for a plagiarism system it is
a false accusation. **Know which of those two you are building.**

### 9.4 Sharded dedup is not global dedup

The sharpest published result in this area *(as of September 2026)*:
FineWeb deduplicated **within each Common Crawl snapshot** and found that
global dedup removed up to 90% of older snapshots yet made downstream
models *worse* — the surviving data was disproportionately low quality.
NVIDIA's Nemotron-CC then ran **global** exact and fuzzy dedup across
**99 snapshots**, plus exact-substring dedup within chunks, and produced
4.4T globally unique tokens out of a 6.3T-token corpus.

```
  DEDUP SCOPE IS A DESIGN DECISION, NOT AN IMPLEMENTATION
  DETAIL
  ──────────────────────────────────────────────────────
  per-shard    cheap, embarrassingly parallel,
               leaves cross-shard duplicates
               (FineWeb: chose this deliberately)

  global       one giant shuffle, needs all signatures
               co-resident, catches everything
               (Nemotron-CC: 99 snapshots at once)

  The distributed-systems failure mode: your invariant
  ("no near-duplicates") holds per partition and not
  globally, and nothing in the pipeline tells you.
```

---

## 10. In the real world

| Use | Family, config | The number that matters |
|---|---|---|
| Web crawler dedup | SimHash `f=64, k=3`, 20 tables | 8B-page repository (Google, WWW 2007) |
| LLM pretraining dedup | MinHash 5-gram, `b=14, r=8` | FineWeb 15T tokens; Nemotron-CC 4.4T unique of 6.3T |
| GPU dedup | MinHash 260 hashes, `J ≥ 0.8` | 2.1 h / 256 A100s; 22% removed |
| Recsys candidate gen | b-bit MinHash or SimHash | 40M items → ~500 scored |
| Plagiarism / code clone | winnowing or MinHash | MOSS; GitHub-scale clone search |
| Malware similarity | TLSH / ssdeep fuzzy hash | family clustering, not exact match |

**Crawlers.** The crawler case is the one where SimHash beats MinHash
outright, and the reason is operational, not mathematical: the fingerprint
is 8 bytes, so the *entire* index for 8 billion pages is 64 GB and fits on
one machine. A 112-hash MinHash index for the same corpus is 7 TB. When
the question is "have I seen this page before" and the answer must come
back in under a millisecond during a fetch, 8 bytes wins.

**LLM training-data dedup.** This is the highest-stakes deployment of LSH
in 2026 and it connects straight to
[pretraining and data](../../LLM-Engineering/02-Training/01-pretraining-and-data.md)
in the LLM-Engineering suite. Three reasons dedup is load-bearing there:

1. **Memorisation.** A passage repeated 1,000× is memorised and
   regurgitated verbatim. That is a generalisation failure and a
   copyright/PII liability at once.
2. **Wasted FLOPs.** Under a fixed compute budget `C`, every duplicate
   token is a gradient step that taught nothing.
3. **Mix distortion.** Undeduplicated web data is dominated by whatever
   was copied most, which silently reweights your training mixture toward
   SEO spam and boilerplate.

The FineWeb finding in §9.4 — that *more* dedup made models *worse* — is
the counterintuitive one worth carrying: LSH dedup is a lever with a
non-monotone effect on downstream quality, so it belongs in your ablation
matrix, not in your "obviously correct preprocessing" bucket.

**Recommendation candidate generation.** Ranking 40M items per request is
impossible; ranking 500 is trivial. MinHash over the set of users who
interacted with an item (item-item collaborative filtering as a set
similarity problem) gives you the 500 for a few hundred bytes per item and
one bucket probe. The modern alternative is an ANN index over learned
embeddings, which is better when you *have* good embeddings — but MinHash
over raw interaction sets needs no model, no training, no retraining
cadence, and no embedding drift monitoring. For a cold-start tier or a
fallback path it is still the right answer.

**Plagiarism.** Note that plagiarism detection usually does *not* use
MinHash. It uses **winnowing** (Schleimer, Wilkerson, Aiken, SIGMOD 2003 —
the algorithm behind MOSS): slide a window over the hash sequence and
select the minimum hash in each window as a fingerprint. Winnowing gives a
guarantee MinHash cannot: **any shared substring longer than a threshold
is guaranteed to be detected**, and the matched region's *position* is
recoverable so you can highlight it. MinHash gives you a similarity score
with no localisation. When a human has to be shown the evidence,
localisation is the requirement.

---

## 11. Failure modes and how to debug them

### 11.1 The 32-bit hash trap

```
  U distinct shingles hashed into a 32-bit space

  P[ the minimum value is a TIE ] ≈ U / 2³²

  U = 10⁶   →  0.02%      fine
  U = 10⁸   →  2.3%       every 43rd hash slot is a tie
  U = 10⁹   →  23%        the estimator is destroyed
```

**Read it as:** MinHash assumes the argmin is unique. Once your shingle
universe approaches the hash range, distinct shingles collide onto the same
minimum value, two unrelated documents "agree" on a slot, and `Ĵ` is biased
**upward** — you delete documents that are not duplicates.

**Symptom:** dedup removal rate creeps up as the corpus grows, with no
config change. **Fix:** 64-bit hashes. datatrove defaults to 64-bit over
`M61`; its 32-bit mode exists only for small corpora.

### 11.2 The five other ones

| Failure | Symptom | Fix |
|---|---|---|
| Fake hash family (`h(x) ^ seed_i`) | `Ĵ` biased, S-curve left-shifted | affine family over M61 |
| 64-bit multiply overflow | silently correlated slots | `Math.multiplyHigh`, test against a reference |
| Documents shorter than `w` | empty signature, everything collides | length filter before shingling |
| Normaliser version drift | yesterday's index misses everything | version the normaliser in the header |
| Boilerplate not stripped | whole domains collapse into one cluster | boilerplate removal *before* shingling |

### 11.3 Four debugging recipes you can actually run

**Recipe 1 — plot your empirical S-curve.** Take 10,000 document pairs
with *exact* Jaccard computed by brute force. Bucket them by true `s` in
0.05 bins. For each bin, measure the fraction that became LSH candidates.
Overlay `1 − (1 − s^r)^b`.

```
  empirical ABOVE theory, everywhere    → hash collisions
                                          (§11.1) or a fake
                                          hash family
  empirical BELOW theory at high s      → normalisation
                                          differs between
                                          the two corpora
  empirical matches theory but recall
    is still bad                        → your threshold is
                                          wrong, not your
                                          implementation
```

This one test distinguishes "the math is wrong" from "the config is
wrong", and those have completely different fixes.

**Recipe 2 — bucket-size histogram before the join.** Emit
`(band, bucket_hash) → count` and take the top 100. Compute
`Σ m(m−1)/2` over your top buckets: that number *is* your worst
reducer's work. If it exceeds your per-task budget, you will OOM in
stage 2, and you will find out four hours in.

**Recipe 3 — the false-positive audit.** Sample 200 surviving candidate
pairs uniformly, compute exact Jaccard on each, and report the fraction
below threshold. Anything above ~5% means `r` is too small. Do this every
time you change shingling, not every time you change `b`.

**Recipe 4 — the canary set.** Keep 1,000 hand-built duplicate pairs
(re-hosts, template variants, one-word edits) with known true `J`, and
assert on recall in CI. This is the only test that catches normaliser
drift, and normaliser drift is the bug that will actually happen to you.

---

## 12. Why not the alternatives

| Alternative | When it wins | Why LSH still exists |
|---|---|---|
| Exact all-pairs | `N < 10⁵` | `N²` is not negotiable above that |
| Sort by SHA-256 | exact duplicates only | catches 0 of the near-duplicates |
| Inverted index on rare terms | small corpus, good IDF | posting-list intersection is `O(N)` per query, no self-join |
| Suffix array / exact substring | you need *where* the overlap is | `O(N)` memory over the concatenated corpus; complements, not replaces |
| Embeddings + ANN (SemDeDup) | you need *semantic* duplicates | needs a model, a GPU pass, and drifts; misses nothing lexical because there is nothing lexical left |
| HNSW / IVF-PQ / DiskANN | top-`k` for a **query** | LSH answers all-pairs above a **threshold** |

Two of those deserve real argument.

### 12.1 Versus the ANN indexes of Part 3

The [vector search doc](../Part-3-Search-and-Indexing/14-Vector-Search-HNSW-IVFPQ-DiskANN.md)
covers HNSW, IVF-PQ and DiskANN. On every public ANN benchmark those beat
LSH on recall-at-QPS, often by an order of magnitude, and the honest
summary is: **for `k`-NN query serving, LSH lost.** Do not build an LSH
index to serve vector search in 2026.

But they answer a different question, and this is the distinction to keep:

```
  HNSW / IVF-PQ / DiskANN
    input:  ONE query vector
    output: its top-k neighbours
    shape:  a graph or a partitioned index, RAM-resident,
            built by a sequential insertion process

  LSH BANDING
    input:  ALL N objects
    output: ALL pairs above a threshold
    shape:  a SHUFFLE — group-by on a hash key
```

Consequences that keep LSH alive:

- **Self-join, not query.** Running an HNSW query for each of 2.3 × 10⁹
  documents means 2.3 × 10⁹ graph traversals with random memory access.
  LSH banding is one sort. Distributed sorting is a solved problem;
  distributed graph traversal is not.
- **No index build.** HNSW insertion is inherently sequential and its
  build cost at billions of vectors is measured in machine-days. LSH has
  no build phase at all — signature computation is a pure map.
- **Disk and network friendly.** Signatures stream; a graph does not.
- **Provable guarantees.** LSH's `ρ` bound is worst-case and
  data-independent. HNSW's recall is empirical, and it degrades in ways
  nobody can bound — badly under filtered search, and badly on adversarial
  or clustered distributions.
- **Sets have no embedding.** Jaccard over shingle sets is not a metric any
  vector index handles natively.

### 12.2 Versus semantic dedup

SemDeDup (Abbas et al., 2023) embeds every document, `k`-means clusters,
and prunes within-cluster neighbours below a distance threshold; it removed
50% of a web corpus with minimal performance loss. The D4 pipeline and
NVIDIA's NeMo Curator both run **MinHash first, SemDeDup second** — and
that ordering is the point:

```
  MinHash/LSH   cheap, lexical, no model,
                removes the 20–40% that are literal re-hosts
        │
        ▼
  SemDeDup      expensive (embed every doc on GPU),
                semantic, removes paraphrases and
                near-topic-duplicates
```

They are not competitors. Running SemDeDup first means paying GPU
embedding cost on the 30% of your corpus that MinHash would have deleted
for free.

---

## 13. Summary

**What you should now be able to explain at a whiteboard:**

- [ ] Why `P[min-hash collision] = J` follows from one symmetry argument
      about the argmin of a random permutation, with no approximation.
- [ ] Why `σ(Ĵ) = √(J(1−J)/k)` and why raising `k` does not fix recall.
- [ ] Why min-wise independence sits above pairwise independence, and why
      `hash(x) ^ seed_i` is not a hash family.
- [ ] Why one-permutation hashing turns `O(d·k)` into `O(d+k)`, and what
      densification repairs.
- [ ] The `1 − θ/π` derivation for random hyperplanes, and why `f=64, k=3`
      only finds documents at cosine ≈ 0.999.
- [ ] The banding S-curve `1 − (1 − s^r)^b` derived in four lines, and how
      to pick `b` and `r` from a product threshold.
- [ ] Why `r` is a capacity decision: false-candidate volume is
      `P(s_background) × N²/2`, and `N²` is 2.6 quintillion.
- [ ] Why bucket skew, not the math, is what pages you at 03:00 — and why
      union-find edges beat pair emission.
- [ ] Why near-duplicate is not transitive, and what connected components
      therefore over-delete.
- [ ] Why LSH lost `k`-NN serving to HNSW but still owns the all-pairs
      self-join.

**The one-line version:** `1 − (1 − s^r)^b`. Everything else is plumbing.

**Next:** [Hash Functions at Scale](../Part-2-Randomised-and-Approximation/07-Hash-Functions-at-Scale.md)
opens Part 2 and gives you the concrete hash functions — xxHash3, SipHash,
rapidhash — whose independence properties this document just spent §4.4
depending on. Then
[Vector Search](../Part-3-Search-and-Indexing/14-Vector-Search-HNSW-IVFPQ-DiskANN.md)
in Part 3 takes the "find the near ones" problem into embedding space,
where the graph indexes win and the reasons why are the interesting part.

---

## References

**Foundational papers**

- Broder. *On the resemblance and containment of documents.* SEQUENCES
  1997. The min-hash collision theorem.
- Broder, Charikar, Frieze, Mitzenmacher. *Min-wise independent
  permutations.* STOC 1998. The `lcm(1..n)` lower bound.
- Indyk, Motwani. *Approximate nearest neighbors: towards removing the
  curse of dimensionality.* STOC 1998. The LSH framework and `ρ`.
- Charikar. *Similarity estimation techniques from rounding algorithms.*
  STOC 2002. SimHash / random hyperplanes.
- Datar, Immorlica, Indyk, Mirrokni. *Locality-sensitive hashing scheme
  based on p-stable distributions.* SoCG 2004.
- Bawa, Condie, Ganesan. *LSH Forest.* WWW 2005.
- Andoni, Indyk. *Near-optimal hashing algorithms for approximate nearest
  neighbor in high dimensions.* FOCS 2006. `ρ = 1/c²`.
- Manku, Jain, Das Sarma. *Detecting near-duplicates for web crawling.*
  WWW 2007. `f=64, k=3`, 8B pages, the Hamming-distance tables.
- Lv, Josephson, Wang, Charikar, Li. *Multi-probe LSH.* VLDB 2007.
- Li, König. *b-bit minwise hashing.* KDD 2010.
- Li, Owen, Zhang. *One permutation hashing.* NIPS 2012.
- Shrivastava, Li. *Improved densification of one permutation hashing.*
  UAI 2014.
- Andoni, Indyk, Laarhoven, Razenshteyn, Schmidt. *Practical and optimal
  LSH for angular distance.* NIPS 2015. Cross-polytope.
- O'Donnell, Wu, Zhou. *Optimal lower bounds for LSH (except when q is
  tiny).* ACM TOCT 2014.
- Zhu, Nargesian, Pu, Miller. *LSH Ensemble: internet-scale domain
  search.* VLDB 2016. Containment.
- Shrivastava. *Optimal densification for fast and accurate minwise
  hashing.* ICML 2017. `O(d + k)`, variance-optimal.
- Schleimer, Wilkerson, Aiken. *Winnowing: local algorithms for document
  fingerprinting.* SIGMOD 2003. MOSS.
- Ertl. *SetSketch: filling the gap between MinHash and HyperLogLog.*
  arXiv:2101.00314, 2021.

**Datasets, tools and deployments (verified September 2026)**

- Common Crawl monthly statistics — `CC-MAIN-2026-34` (August 2026),
  2.14B pages; January 2026, 2.3B pages / 398 TiB; corpus > 10 PB and
  > 300B pages since 2008.
- Penedo et al. *The FineWeb Datasets.* NeurIPS 2024 D&B,
  arXiv:2406.17557. 5-grams, 112 hashes, 14 buckets × 8 hashes,
  per-snapshot dedup; published S-curve 56 / 77 / 92 / 98.8% at
  `s = 0.70 / 0.75 / 0.80 / 0.85`.
- HuggingFace `datatrove` — `MinhashConfig(n_grams=5, num_buckets=14,
  hashes_per_bucket=8)`, `M61 = (1 << 61) − 1`, four stages
  (`MinhashDedupSignature`, `…Buckets`, `…Cluster`, `…Filter`).
- NVIDIA. *Nemotron-CC.* arXiv:2412.02595. Global exact + fuzzy dedup
  across 99 snapshots; 4.4T globally unique of 6.3T tokens.
- NVIDIA NeMo Curator docs (v26.02) — GPU fuzzy dedup on cuDF/RAPIDS;
  benchmark 260 hashes, `J ≥ 0.8`, 22% removed, 2.1 h on 256 A100s;
  10–20× end-to-end versus CPU.
- Abbas, Tirumala, Simig, Ganguli, Morcos. *SemDeDup.* arXiv:2303.09540.
- Apache Spark 4.1 MLlib — `MinHashLSH`, `BucketedRandomProjectionLSH`,
  `approxSimilarityJoin`.
- Apache Lucene `analysis-common` —
  `org.apache.lucene.analysis.minhash.MinHashFilter`, defaults
  `hashCount=1, bucketCount=512, hashSetSize=1, withRotation=true`.
- Apache DataSketches — Theta sketch `Union`/`Intersection`/`AnotB` and
  Jaccard helper; `datasketches-java` v9.0.0 targets JDK 25+.
- Java 25 LTS is the production target; `Long.bitCount` intrinsifies to
  `POPCNT`/`CNT`, `Math.multiplyHigh` to `mulx`.
