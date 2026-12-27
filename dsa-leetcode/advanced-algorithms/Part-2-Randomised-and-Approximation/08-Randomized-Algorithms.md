# Randomized Algorithms Toolkit

> **Where this sits.** First document of **Part 2** of
> [Advanced-Algorithms](../00-README-and-Learning-Path.md). Part 1 spent
> randomness without ever explaining it: a Bloom filter's false-positive
> rate, a HyperLogLog's relative error and a Count-Min sketch's `ε`
> guarantee are all statements about *coin flips the algorithm made*, not
> about the data. Doc [01](../Part-1-Probabilistic-and-Streaming/01-Hashing-Theory.md)
> gave you hash families; docs
> [02](../Part-1-Probabilistic-and-Streaming/02-Bloom-Filters-and-Variants.md)–[06](../Part-1-Probabilistic-and-Streaming/06-Streaming-Algorithms.md)
> spent them.
>
> This doc is the **toolkit itself**: the two contracts a randomized
> algorithm can sign (Las Vegas, Monte Carlo), the four bounds you use to
> price them, and six canonical algorithms — randomized quicksort, treaps,
> skip lists, Karger's min cut, Rabin–Karp fingerprints and Miller–Rabin —
> each derived far enough that you could re-derive the constant your
> production config actually uses.
>
> The concentration inequalities are **derived** in
> [Mathematics-and-Statistics 17](../../Mathematics-and-Statistics/Part-3-Probability/17-Expectation-Variance-and-Concentration.md).
> They are **spent** here. If a step below says "by Chernoff", that doc is
> where the proof lives.
>
> **Punchline:** a deterministic algorithm's worst case belongs to whoever
> writes the input. A randomized algorithm's worst case belongs to your
> RNG. Randomization is the act of **moving the adversary out of the
> attacker's process and into yours**, where you can bound them.

---

## 1. The felt problem: four incidents that share one root cause

Four pages from a single on-call quarter. They look unrelated. They are
the same bug wearing four hats.

```
  1  "the JSON endpoint that cost 40 CPU-seconds"
     POST /v1/bulk, 60,000 keys, all colliding in one
     HashMap bucket. 8 ms → 40,000 ms, one core.
     Cause: String.hashCode is public and fixed, so the
     collisions were computed offline, by someone else.

  2  "the sort that fell off a cliff"
     Batch job sorted 4 M longs in 380 ms for two years.
     A partner changed its export order: 96 s, then OOM.
     Cause: a deterministic pivot rule. Every fixed rule
     has an input that beats it.

  3  "the tree nobody could make concurrent"
     Red-black memtable, one writer lock, 12 cores, 9 %
     CPU at saturation. Rotations touch O(log n) nodes on
     a path that moves, so the lock is the whole tree.

  4  "are these two 4 GB blobs equal?"
     Cross-region replica check. Byte-for-byte needs 4 GB
     over a 40 ms link. Nightly. Per shard.
     Cause: exact equality has an exact price.
```

**What they share.** The *deterministic* cost is decided by an entity you
do not control — a hostile client, a partner's export format, a lock's
contention profile, a physics-bound link. In each case a randomized
solution moves that decision to a coin you own.

| Incident | Deterministic cost | Randomized fix | New cost |
|---|---|---|---|
| Hash flood | `O(n²)` chosen by attacker | keyed/seeded hash | `O(n)` w.h.p. |
| Quicksort | `O(n²)` chosen by input | random pivot | `O(n log n)` exp. |
| Rebalance | global lock | skip list levels | local CAS |
| Blob equality | 4 GB transfer | 8-byte fingerprint | `2⁻⁶¹` error |

> **Key idea.** "w.h.p." (with high probability) and "expected" are not
> weasel words. They are *stronger* guarantees than a worst case that an
> adversary can trigger on demand, because the probability is over your
> coins, and nobody can make your coins land badly by sending you a
> different request.

### 1.1 The second reason: randomness is a simplifier

Incident 3 hides the other half of the story. A red-black tree needs
five insert cases and eight delete cases; a treap needs one comparison
and a rotation loop. Randomness buys away the **case analysis**, and
case analysis is where bugs live.

```
  CORE STRUCTURAL CODE (typical hand-count)
  ─────────────────────────────────────────────
  red-black insert+delete+fixups   ~250 lines
  AVL insert+delete+rebalance      ~180 lines
  treap insert+delete               ~40 lines
  treap split+merge (whole ADT)     ~30 lines
  skip list insert+delete           ~50 lines
  ─────────────────────────────────────────────
  Same asymptotics. One-fifth the surface area.
```

> **Java dev note.** You have already shipped this trade. `TreeMap` is a
> red-black tree; `ConcurrentSkipListMap` is a randomized skip list. The
> concurrent one exists *because* nobody could write a lock-free
> red-black tree that survived review. Randomization is what made the
> concurrent sorted map tractable, not what made it fast.

---

## 2. The idea in one picture: move the coin

```
   DETERMINISTIC                  RANDOMIZED
   ┌──────────────┐               ┌──────────────┐
   │  adversary   │               │  adversary   │
   │  picks input │               │  picks input │
   └──────┬───────┘               └──────┬───────┘
          │ x (worst case)               │ x (any x)
          ▼                              ▼
   ┌──────────────┐               ┌──────────────┐
   │ A(x)         │               │ A(x, r)      │◄── r
   │ cost = f(x)  │               │ cost=f(x,r)  │   coins
   └──────┬───────┘               └──────┬───────┘   you own
          ▼                              ▼
     max over x                    max over x of
     of f(x)                       E_r[ f(x,r) ]
     = O(n²)                       = O(n log n)
          ▲                              ▲
          │                              │
   adversary chooses           adversary must beat an
   the maximum                 average he cannot see
```

**Read it as:** a deterministic algorithm's guarantee is a maximum over
inputs. A randomized algorithm's guarantee is a maximum over inputs of an
*average over coins*. The adversary still picks the worst input; he just
no longer gets to pick the worst execution.

- `x` — the input, chosen by anyone, including someone hostile
- `r` — the random bits, drawn after `x` is fixed and never revealed
- `E_r[·]` — expectation over the coins only, with `x` held fixed

The order matters and is the whole subject. The guarantee is:

```
  for every x:   E_r[ cost(x, r) ]  ≤  B
```

**Read it as:** for *every* input — not a random input, not a typical
input, every input — the average cost over the algorithm's own coins is
at most `B`.

- `B` — the bound, e.g. `2n ln n` comparisons

> **Key idea.** This is why "average case" and "randomized" are different
> claims. Average-case analysis assumes the *input* is random, which is a
> promise about your users. Randomized analysis assumes the *algorithm* is
> random, which is a promise about your code. Only one of those is under
> your control, and only one survives a hostile client.

### 2.1 Where the guarantee leaks

Three leaks, all of which show up in production:

| Leak | What breaks | Section |
|---|---|---|
| `r` is predictable | adversary re-derives your coins | 12 |
| `r` is reused | correlated failures across a fleet | 12.4 |
| `r` chosen before `x` | adversary adapts to a public seed | 8.3 |

---

## 3. The two contracts: Las Vegas and Monte Carlo

Every randomized algorithm signs one of exactly two contracts. Knowing
which one you are holding tells you what to monitor.

```
  LAS VEGAS                       MONTE CARLO
  ┌──────────────────────┐        ┌──────────────────────┐
  │ answer: ALWAYS right │        │ answer: right with   │
  │ time:   random       │        │         prob ≥ 1-δ   │
  │                      │        │ time:   BOUNDED      │
  │ risk lives in your   │        │ risk lives in your   │
  │ latency budget       │        │ correctness budget   │
  └──────────────────────┘        └──────────────────────┘
  quicksort, treap ops,           Karger, Miller-Rabin,
  skip list ops, hashing          Rabin-Karp, Bloom, HLL,
  with rehash-on-collision        Freivalds, sketches
```

**Read it as:** you can be uncertain about *when* you finish or about
*what* you answer, never neither, and you get to choose which.

- `δ` (delta) — the failure probability you are willing to buy; typical
  production values are `2⁻⁴⁰` to `2⁻⁸⁰`

### 3.1 Converting between the contracts

The conversions are one line each and both are worth memorising.

```
  LV → MC:  run the LV algorithm; abort at time T.
            P(abort) = P(cost > T) ≤ E[cost] / T   (Markov)
            So T = 20·E[cost] gives δ ≤ 0.05.

  MC → LV:  loop { run MC; if verify(answer) return; }
            E[iterations] = 1 / P(success)
            Requires a cheap verifier. This is the catch.
```

**Read it as:** truncating a Las Vegas algorithm makes it Monte Carlo for
free, using only Markov's inequality. Going the other way needs
something that can *check* an answer, which does not always exist.

- `T` — the deadline you impose
- `verify(·)` — a deterministic checker, ideally cheaper than the solver

Karger has no cheap verifier (checking that a cut is minimum is as hard
as finding it), so it stays Monte Carlo. Miller–Rabin has no cheap
verifier either — a primality *certificate* exists (Pratt certificates,
ECPP) but costs far more than the test. Randomized quicksort has a
trivially cheap verifier (the output is sorted, checkable in `O(n)`),
which is why nobody bothers: it is Las Vegas already.

### 3.2 One-sided versus two-sided error

Monte Carlo splits again, and this distinction decides whether repetition
helps you for free:

| Class | Error shape | Amplify by | Example |
|---|---|---|---|
| One-sided (RP) | "yes" always true | repeat, OR | Miller-Rabin |
| One-sided (co-RP) | "no" always true | repeat, AND | Bloom filter |
| Two-sided (BPP) | both can lie | repeat, majority | sketch estimate |
| Numeric estimate | value has error | repeat, median | Count-Min |

> **Java dev note.** The contract shape maps onto method signatures you
> already write. A Las Vegas algorithm is a blocking call with a p99 you
> must budget: `sortedList = sort(items)` — correct, timing uncertain. A
> one-sided Monte Carlo algorithm is exactly `Optional<T>`: a present
> value is trustworthy, an empty one means "no answer this attempt". A
> two-sided one is a `Confidence<T>` you invented and now have to
> propagate through your API, which is why one-sided is worth designing
> for.

---

## 4. The four bounds, and which one to reach for

All four are derived in
[Mathematics-and-Statistics 17](../../Mathematics-and-Statistics/Part-3-Probability/17-Expectation-Variance-and-Concentration.md).
Here is the practitioner's version: what each costs you in assumptions,
and what it buys.

```
  THE LADDER — more assumptions, exponentially better tails
  ─────────────────────────────────────────────────────────
  MARKOV        needs: X ≥ 0, E[X]
                gives: P(X ≥ a) ≤ E[X]/a          (1/a decay)

  CHEBYSHEV     needs: Var(X)  (pairwise indep. is enough)
                gives: P(|X-μ| ≥ t) ≤ Var(X)/t²   (1/t² decay)

  CHERNOFF      needs: independent bounded X_i, multiplicative
                gives: P(X ≥ (1+δ)μ) ≤ exp(-δ²μ/3)  0<δ≤1
                       P(X ≤ (1-δ)μ) ≤ exp(-δ²μ/2)

  HOEFFDING     needs: independent X_i ∈ [a_i,b_i], additive
                gives: P(|X̄-μ| ≥ ε) ≤ 2exp(-2nε²/(b-a)²)
  ─────────────────────────────────────────────────────────
```

**Read it as:** each rung buys a faster-decaying tail by assuming more
about the random variable. Markov assumes only non-negativity and pays
for it with a tail that decays like `1/a`; Chernoff assumes independent
bounded summands and gets a tail that decays exponentially in the mean.

- `μ` (mu) — the mean, `E[X]`
- `δ` (delta) — relative deviation, as a fraction of `μ`
- `ε` (epsilon) — absolute deviation, in the units of `X̄`
- `X̄` — the sample mean of `n` observations

### 4.1 The decision table

| You know | You want | Use | Typical role |
|---|---|---|---|
| only `E[X]`, `X ≥ 0` | any bound | Markov | LV → MC deadline |
| `Var(X)`, pairwise ind. | `1/t²` tail | Chebyshev | derandomization |
| indep. 0/1 counts | `e^-Θ(μ)` tail | Chernoff | height, load, depth |
| indep. bounded, a mean | sample size | Hoeffding | `n` for an eval |

### 4.2 Amplification: the arithmetic you will actually run

A Monte Carlo algorithm succeeds with probability `p` per run. Run it `t`
independent times and take any success:

```
  P(all t runs fail) = (1 - p)^t  ≤  e^(-p·t)

  t = ln(1/δ) / p     runs   ⇒   failure ≤ δ
```

**Read it as:** repetitions buy you failure probability *exponentially*.
The cost of another factor of two in reliability is one more `ln 2 / p`
runs, forever, and it never gets more expensive.

- `t` — number of independent repetitions
- `p` — per-run success probability

The same question three ways — exact binomial versus what each
inequality gives for `P(zero successes in t runs)`:

| p | t | exact | Chebyshev | Chernoff |
|---|---|---|---|---|
| 0.5 | 10 | 9.8e-04 | 1.0e-01 | 8.2e-02 |
| 0.1 | 50 | 5.2e-03 | 1.8e-01 | 8.2e-02 |
| 0.02 | 100 | 1.3e-01 | 4.9e-01 | 3.7e-01 |
| 2e-04 | 20000 | 1.8e-02 | 2.5e-01 | 1.4e-01 |

The lesson is not "the bounds are bad": **size retry budgets with the
exact binomial** — you have a closed form — and keep Chernoff for sums
you cannot enumerate.

### 4.3 The union bound, the cheapest tool in the box

```
  P( A₁ ∪ A₂ ∪ … ∪ A_k )  ≤  Σ_i P(A_i)
```

**Read it as:** the chance that any one of `k` bad things happens is at
most the sum of their individual chances — no independence needed, ever.

- `A_i` — bad event number `i` (this node is too tall, this bucket is too
  full, this fingerprint collides)

This single line is how every "w.h.p." result in this document is
assembled: prove one object is bad with probability `n⁻³`, union over `n`
objects, conclude nothing is bad with probability `1 - n⁻²`.

### 4.4 The median trick, for estimates rather than answers

When the output is a *number* with two-sided error, repetition plus
majority does not apply. Take the median of `k` independent estimates,
each within tolerance with probability `2/3`:

| k runs | exact P(median bad) | as log2 |
|---|---|---|
| 1 | 3.3e-01 | -1.6 |
| 11 | 1.2e-01 | -3.0 |
| 25 | 4.2e-02 | -4.6 |
| 49 | 7.9e-03 | -7.0 |
| 99 | 3.1e-04 | -11.7 |

**Read it as:** the median of `k` weak estimators fails only if more than
half fail at once — exponential in `k`, but with a small constant, so
budget dozens of repetitions, not five.

This is exactly the `d = ⌈ln(1/δ)⌉` rows of a
[Count-Min sketch](../Part-1-Probabilistic-and-Streaming/04-Count-Min-Sketch.md)
and the harmonic-mean-plus-correction machinery of
[HyperLogLog](../Part-1-Probabilistic-and-Streaming/03-HyperLogLog.md).
You have shipped the median trick already.

---

## 5. Randomized quicksort, derived

The canonical Las Vegas algorithm, and the cleanest use of linearity of
expectation in the subject.

### 5.1 The algorithm and the one thing that changes

```
  quicksort(A, lo, hi):
    if hi - lo < 1: return
    p ← uniform random index in [lo, hi]      ← the coin
    swap A[p], A[hi]
    m ← partition(A, lo, hi)                  ← n-1 comparisons
    quicksort(A, lo, m-1)
    quicksort(A, m+1, hi)
```

One line changed from textbook quicksort. Everything below follows from
that line.

### 5.2 The analysis: indicator variables

Sort the input values and call them `z_1 < z_2 < … < z_n`. Define:

```
  X_ij = 1 if z_i and z_j are ever compared, else 0
  X    = Σ_{i<j} X_ij          (total comparisons)
```

**Read it as:** count the total work by asking, for each *pair* of
values, whether that pair ever meets in a comparison — because in
quicksort a given pair is compared at most once, ever.

- `z_i` — the `i`-th smallest input value (rank, not position)
- `X_ij` — indicator, 1 if the pair is compared

Two values are compared **exactly when one of them is the first pivot
chosen from the set `{z_i, z_i+1, …, z_j}`**. If any middle element is
picked first, it separates them and they never meet. That set has
`j - i + 1` elements, all equally likely to be picked first, and two of
them are `z_i` and `z_j`:

```
  P(X_ij = 1) = 2 / (j - i + 1)
```

**Read it as:** the chance two values are ever compared is the chance
that one of *them*, rather than any value between them, is drawn first
from the range they span.

Now linearity of expectation, which needs no independence at all:

```
  E[X] = Σ_{i<j} 2/(j-i+1)
       = 2 (n+1) H_n − 4n
       ≈ 2 n ln n  ≈  1.386 · n log₂ n

  where H_n = 1 + 1/2 + 1/3 + … + 1/n  ≈  ln n + 0.5772
```

**Read it as:** the expected comparison count is about `1.39 n log₂ n`,
which is 39 percent above the information-theoretic floor of
`n log₂ n` and about 8 percent above mergesort's `n log₂ n − 1.44n`.

- `H_n` — the `n`-th harmonic number

### 5.3 Worked micro-example, n = 8, honest numbers

```
  n = 8 array, all distinct
  ──────────────────────────────────────────────
  worst case (adversarial pivots)   28  comparisons
  best case (perfect pivots)      ≈ 24  comparisons
  E[X] = 2·9·H_8 − 32 = 2369/140  = 16.921
  simulation, 2000 random runs      17.006
  ──────────────────────────────────────────────
```

The exact recurrence `E_n = (n−1) + (1/n)·Σ_{k=0}^{n−1}(E_k + E_{n−1−k})`
evaluates to `2369/140` at `n = 8` — the same number the harmonic formula
gives, with 2000 simulated runs landing at 17.006. `E[X] = 16.9` sits
*below* the `n log₂ n ≈ 24` line because that is an asymptotic floor, not
a bound at `n = 8` (the true minimum for 8 elements is 16,
Ford–Johnson). Small numbers keep you honest.

### 5.4 The tail: expectation is not a latency SLO

Expected time is a statement about the mean. Your p99 dashboard is not.

**Depth.** Call a level "good" if the pivot falls in the middle half of
its subarray — probability `1/2`. A good level shrinks the subarray by a
factor of at least `3/4`, so an element needs at most
`log_{4/3} n` good levels before it is alone. For `n = 10⁶` that is 48
good levels. By the Chernoff lower tail over `d` levels:

| depth budget d | = k·log2 n | P(one element deeper) | union over n |
|---|---|---|---|
| 192 | 9.6 | 6.1e-06 | 6.1 (useless) |
| 240 | 12.0 | 4.1e-10 | 4.1e-04 |
| 288 | 14.5 | 1.3e-14 | 1.3e-08 |

**Read it as:** with `n = 10⁶`, the recursion depth exceeds 288 levels
with probability under `1.3 × 10⁻⁸` — so a stack sized for ~300 frames
never overflows in practice, and you can say so with a number.

That bound is loose by about 5×: the true expected maximum depth is
`4.311 · ln n ≈ 2.99 log₂ n`, i.e. 60 levels at `n = 10⁶` (Devroye's
constant — the same one that governs random BST height in §6.1, and that
is not a coincidence).

**Comparisons.** `Var(X) = Θ(n²)` with `σ ≈ 0.6482 n`. At `n = 10⁶`,
`E[X] ≈ 24.79 M` and `σ ≈ 0.65 M`, so `σ/μ ≈ 2.6 %` and Chebyshev gives
`P(X ≥ 1.1·E[X]) ≤ 0.068`. **The comparison count is tightly
concentrated; the recursion depth is not** — which is why production
sorts guard depth, not comparisons.

### 5.5 What the JDK actually does — and why it is not randomized

`Arrays.sort(int[])` calls `DualPivotQuicksort`, and it does **not** flip
a coin. Verified against OpenJDK 21 (jdk-21-ga, `DualPivotQuicksort.java`):

```
  private static final int DELTA = 3 << 1;              // 6
  private static final int MAX_RECURSION_DEPTH = 64*DELTA;  // 384
  private static final int MAX_INSERTION_SORT_SIZE = 44;
  private static final int MIN_PARALLEL_SORT_SIZE = 4 << 10; // 4096

  int step = (size >> 3) * 3 + 3;    // five FIXED sample points
  int e1 = low + step; int e5 = end - step;
  int e3 = (e1 + e5) >>> 1;          // sorted by a sorting network
  ...
  if ((bits += DELTA) > MAX_RECURSION_DEPTH) {
      heapSort(a, low, high); return;             // the seatbelt
  }
```

Five deterministic sample positions become two pivots. That is fast — no
RNG call in the inner loop, perfect branch prediction — and it is
**breakable**: because the pivot rule is a published pure function, an
adversary can construct an input (McIlroy's "antiquicksort" technique)
that drives it quadratic. The JDK's answer is not randomization but a
**depth seatbelt**: after 64 levels of recursion it switches to heapsort,
capping the worst case at `O(n log n)` with a bad constant.

| Runtime | Pivot rule | Worst-case guard |
|---|---|---|
| JDK `int[]` | 5 fixed samples | heapsort at depth 64 |
| C++ `std::sort` | median-of-3 | introsort → heapsort |
| Go `sort.Sort` | median-of-3/9 + `xorshift` | pdqsort patterns |
| Rust `sort_unstable` | pdqsort, deterministic | heapsort fallback |

Go's `pdqsort` is the interesting middle: deterministic *until* it
detects a pattern it dislikes, then it injects `xorshift`-based random
swaps — randomization as a **fire extinguisher**, not a policy.

> **Java dev note.** `Arrays.sort(Object[])` is TimSort, not quicksort,
> and TimSort is `O(n log n)` worst case — so object sorts were never
> exposed to this. Primitive sorts were, and the fix that shipped is the
> depth counter above. If you are writing your own partition-based code
> on untrusted input, either shuffle first (`Collections.shuffle` costs
> one `nextInt` per element, roughly 3–5 ns each on modern hardware) or
> copy the JDK's seatbelt. Do not ship a bare fixed-pivot quicksort.

---

## 6. Randomized balance: treaps and skip lists

Balanced search trees are the second great use of randomness: instead of
*enforcing* balance with rotations and case analysis, you *sample* a
structure that is balanced with overwhelming probability.

### 6.1 Treaps: a BST and a heap at the same time

Each node gets a key (from the data) and a **priority** (from your RNG).
The structure is a binary search tree by key and a max-heap by priority.

```
        key: F  prio: 92
              ┌──────────┐
              │  F / 92  │
              └────┬─────┘
          ┌────────┴────────┐
     ┌────▼────┐       ┌────▼────┐
     │  C / 71 │       │  M / 40 │
     └────┬────┘       └────┬────┘
     ┌────┴──┐          ┌───┴────┐
 ┌───▼──┐ ┌──▼───┐   ┌──▼───┐ ┌──▼───┐
 │A / 12│ │D / 30│   │H / 22│ │R / 9 │
 └──────┘ └──────┘   └──────┘ └──────┘

  in-order by key : A C D F H M R    (BST invariant)
  every parent's priority > child's  (heap invariant)
```

> **Key theorem.** Given a set of keys and *distinct* priorities, the
> treap is **unique**. So a treap built with random priorities is exactly
> the BST you would get by inserting the keys in decreasing priority
> order — i.e. in a uniformly random order. Treap analysis and
> randomized-quicksort analysis are the *same theorem*: the pivot of
> quicksort is the root of the treap.

That correspondence hands you the height for free:

```
  E[depth of a given node]  = 2 ln n  ≈ 1.386 log₂ n
  E[height of the treap]    → 4.311 ln n ≈ 2.99 log₂ n
  P(height > 4.311 ln n · (1+ε))  → 0  polynomially fast
```

**Read it as:** an average node sits 39 percent deeper than in a perfect
tree, and the deepest node sits about three times deeper than the
perfect `log₂ n` — but never `n`, and the probability of even 1.5× that
height vanishes polynomially.

- `4.311…` — Devroye's constant, the root of `c · ln(2e/c) = 1`

| n | E[node depth] | E[height] | perfect log2 n |
|---|---|---|---|
| 10³ | 13.8 | 29.8 | 10.0 |
| 10⁶ | 27.6 | 59.6 | 19.9 |
| 10⁹ | 41.4 | 89.3 | 29.9 |

A billion-key treap is about 89 pointer hops deep in the worst node
versus 30 for a perfect tree. That is three times the cache misses on the
unluckiest lookup, and it is the price of deleting 200 lines of
rebalancing code.

**Split and merge.** The reason to reach for a treap over a skip list is
that treaps support `split(key)` and `merge(L, R)` in `O(log n)` with
about fifteen lines each, which gives you order-statistics, rope-style
sequence editing, and persistent (immutable) variants nearly free.
Red-black trees can do this too — `TreeMap` cannot expose it, because
the operation is not in its API and implementing it is a project.

**Zip trees** (Tarjan, Levy, Timmel; *ACM TALG* 2021) are the modern
refinement: draw each node's rank from a **geometric** distribution
instead of a uniform one, allow rank ties, and replace rotations with
"unzip/zip" path splitting. Same bounds, fewer random bits per node
(about `log log n` instead of `log n`), less pointer churn. **Zip-zip
trees** (Gila, Goodrich, Tarjan, 2023) tighten the balance further. If
you are writing a randomized BST from scratch in 2026, write a zip tree.

### 6.2 Skip lists: the same idea, laid out flat

```
  A SKIP LIST, p = 1/2, showing the express lanes
  ────────────────────────────────────────────────────
  L3  HEAD ───────────────────────────────► 21 ──► NIL
  L2  HEAD ─────────────► 9 ──────────────► 21 ──► NIL
  L1  HEAD ────► 6 ─────► 9 ──────► 17 ───► 21 ──► NIL
  L0  HEAD ► 3 ► 6 ► 7 ► 9 ► 12 ► 17 ► 19 ► 21 ► NIL

  search(17):  L3: 21 too big, drop
               L2: 9 ok, 21 too big, drop
               L1: 17 found            (4 hops, not 6)
```

Each inserted node flips coins: it is present at level 0 always, and
promoted to the next level with probability `p`, independently.

```
  P(node reaches level ≥ h) = p^(h-1)
  E[levels per node]        = 1 / (1 - p)   forward pointers
  E[max level over n nodes] ≈ log_{1/p}(n)
```

**Read it as:** node heights are geometric, so the number of nodes at
each level shrinks by a factor `p`; the tallest of `n` nodes is about
`log_{1/p} n` tall, and each node costs `1/(1-p)` pointers on average.

- `p` — the promotion probability, the single tuning knob
- `h` — a level index, counting from 1

**The height bound, in one union-bound line:**

```
  P(any node reaches level ≥ h) ≤ n · p^(h-1)

  n = 10⁶, p = 1/4, h = 21:   10⁶ · 4⁻²⁰ = 9.1 × 10⁻⁷
```

**Read it as:** with a million entries and quarter-probability
promotion, the chance that *any* node is taller than 21 levels is under
one in a million — which is why a fixed-size level array of 32 is not a
hack, it is a proof.

### 6.3 Why production picks p = 1/4, derived

Pugh's expected search cost is `log_{1/p}(n)/p + 1/(1-p)`. The leading
coefficient is `(1/p)/ln(1/p)` per `ln n`:

| p | search cost | vs log2 n | pointers/node | levels @1e6 |
|---|---|---|---|---|
| 1/2 | 2.885 ln n | 2.000 | 2.000 | 19.9 |
| 1/e | 2.718 ln n | 1.884 | 1.582 | 13.8 |
| 1/4 | 2.885 ln n | 2.000 | 1.333 | 10.0 |
| 1/8 | 3.847 ln n | 2.667 | 1.143 | 6.6 |

**Read it as:** `p = 1/2` and `p = 1/4` have *identical* expected search
cost — the `(1/p)/ln(1/p)` curve is symmetric around its minimum at
`1/e` — but `p = 1/4` uses 1.33 pointers per node instead of 2.0. Same
speed, 33 percent less memory. That is the whole reason every shipped
skip list uses a quarter.

Now go read the source and see it:

```
  REDIS  src/server.h            (unstable, checked Sep 2026)
    #define ZSKIPLIST_MAXLEVEL 32  /* enough for 2^64 elements */
    #define ZSKIPLIST_P 0.25       /* Skiplist P = 1/4 */
    zslRandomLevel():
      while ((random() & 0xFFFF) < (ZSKIPLIST_P * 0xFFFF))
          level += 1;

  ROCKSDB memtable/inlineskiplist.h
    kMaxHeight_ = 12, kBranching_ = 4   (p = 1/4)
    → 4^12 = 16.7 M entries before the top level saturates,
      and the default 64 MB memtable flushes long before.

  LEVELDB db/skiplist.h
    kMaxHeight = 12, kBranching = 4     (identical)

  JDK    java.util.concurrent.ConcurrentSkipListMap, doPut():
    int rnd = ThreadLocalRandom.nextSecondarySeed();
    if ((rnd & 0x80000001) == 0) {      // top and bottom bit 0
        int level = 1;
        while (((rnd >>>= 1) & 1) != 0) ++level;
        ...
    }
```

The JDK line is the subtle one. `(rnd & 0x80000001) == 0` passes with
probability `1/4` — that is the gate deciding whether this node gets
*any* index level at all — and only then is the height read off as
`1 +` (count of trailing one-bits), a geometric draw with `p = 1/2`. Net
effect: three quarters of entries are pure base-level nodes, so the
index is one quarter the size of the map, and the whole level decision
costs one `nextSecondarySeed()` call and two bit tests. No `Math.random`,
no lock, no allocation.

> **Java dev note.** `nextSecondarySeed()` exists precisely so that
> `ConcurrentSkipListMap` and `ForkJoinPool` can draw randomness without
> disturbing (or contending on) the user-visible `ThreadLocalRandom`
> stream. That is a real design constraint you will hit yourself: a
> library that consumes the application's RNG stream destroys the
> application's reproducibility. **Libraries should own their own
> generator.**

### 6.4 Why skip lists won the concurrency argument

```
  BALANCED TREE INSERT          SKIP LIST INSERT
  ────────────────────          ────────────────────
  find leaf position            find position per level
  insert                        insert at L0 (one CAS)
  recolour / rotate up          link L1 (one CAS)
  → touches O(log n) nodes      link L2 (one CAS)
    on a path that MOVES        → each link is a local,
  → needs a global lock or        independent CAS; a torn
    lock coupling                 state is still a valid
                                  (if slower) list
```

**The structural fact.** A skip list's levels are redundant: if a node is
linked at level 0 it is *findable*, and higher-level links are pure
accelerators. So a concurrent insert can publish links bottom-up and any
observer that sees a partial state still gets a correct answer, just a
slower search. A rotation has no such property — a half-applied rotation
is a corrupt tree.

That is why `ConcurrentSkipListMap` exists and `ConcurrentTreeMap` does
not, why RocksDB's memtable takes concurrent writers, and why Redis
(single-threaded for data ops) still chose a skip list: rank queries
(`ZRANGEBYSCORE`, `ZRANK`) need the span counters that skip-list levels
carry naturally.

**The 2026 counter-trend.** Apache Cassandra 5.0 (GA September 2024)
replaced its `ConcurrentSkipListMap`-based memtable with a **sharded
single-writer trie** (CEP-19), reporting close to doubled sustained write
throughput and drastically reduced tail latency, largely by killing the
per-node object overhead and the GC pressure that a pointer-rich skip
list creates on the JVM. The lesson is not "skip lists lost" — it is that
on a *managed runtime* the object header and pointer-chasing costs can
dominate the elegant asymptotics.

---

## 7. Karger's min cut: the algorithm that should not work

A global minimum cut is the smallest set of edges whose removal
disconnects the graph. Deterministic approaches go through max-flow, `n`
times. Karger's 1993 algorithm does something that looks like vandalism.

### 7.1 The algorithm

```
  KARGER CONTRACTION
  ──────────────────────────────────────────────
  while |V| > 2:
      pick an edge (u,v) uniformly at random
      merge u and v into one supernode
      keep parallel edges, delete self-loops
  return the edges between the last two supernodes
```

```
   a───b        contract (b,c)      a═══bc
   │╲  │                             ║  ║
   │ ╲ │        ───────────►         ║  ║
   d───c                            d══╝

   4 vertices, 5 edges  →  3 vertices, 4 edges
   (the a–b and a–c edges become parallel a–bc edges)
```

Every contraction keeps multiplicity, which is the trick: an edge that
survives many contractions represents many original edges, and cuts stay
cuts.

### 7.2 Why it succeeds often enough

Fix one specific minimum cut `C` with `k` edges. The algorithm returns
`C` exactly when it never contracts an edge of `C`.

```
  Every vertex has degree ≥ k        (else it is a smaller cut)
  ⇒ m ≥ n·k / 2
  ⇒ P(first pick is in C) = k/m ≤ 2/n

  P(survive all n-2 contractions)
     ≥ Π_{i=0}^{n-3} (1 − 2/(n−i))
     = 2 / (n(n−1))
```

**Read it as:** at each step the cut you want occupies at most a `2/n`
fraction of the edges, so it survives one step with probability
`1 − 2/n`; telescoping the product over all contractions leaves
`2/(n(n−1))`, which is `1/C(n,2)`.

- `k` — the size of the minimum cut
- `m`, `n` — edge and vertex counts of the *current* graph

> **Corollary worth knowing.** Because each of the distinct minimum cuts
> is returned with probability at least `1/C(n,2)` and the probabilities
> sum to at most 1, a graph has **at most `n(n−1)/2` distinct minimum
> cuts**. This is a purely combinatorial fact, proved by a randomized
> algorithm, and it is tight — the cycle `C_n` has exactly `C(n,2)` of
> them. That is the probabilistic method (§10) in miniature.

### 7.3 Amplification, with real arithmetic

```
  P(fail after t runs) ≤ (1 − 2/(n(n−1)))^t ≤ e^(−2t/n²)
  t = (n²/2)·ln(1/δ)  runs  ⇒  failure ≤ δ
```

| n | p per run | t for δ=2⁻⁴⁰ | total work ≈ n²·t |
|---|---|---|---|
| 50 | 8.2e-04 | 33,965 | 8.5e+07 |
| 100 | 2.0e-04 | 137,244 | 1.4e+09 |
| 500 | 8.0e-06 | 3,458,805 | 8.6e+11 |

**Read it as:** basic Karger costs `O(n⁴ log n)` to be confident, which
is unusable past a few hundred vertices — the algorithm is famous for its
*idea*, not its speed.

**Karger–Stein** fixes it. The observation: the failure probability is
concentrated in the *last* contractions, when few vertices remain. So
contract down to `n/√2` vertices (still succeeding with probability
about `1/2`), then **recurse twice** on that graph:

```
  T(n) = 2·T(n/√2 + 1) + O(n²)  =  O(n² log n) per run
  P(success per run) = Ω(1 / log n)
  ⇒ O(n² log³ n) total for high probability
```

| n | Karger n⁴ log n | Karger–Stein n² log³ n |
|---|---|---|
| 100 | 4.6e+08 | 9.8e+05 |
| 1000 | 6.9e+12 | 3.3e+08 |

### 7.4 A worked micro-example with exact probabilities

Take a "dumbbell": two triangles joined by one bridge. `n = 6`, `m = 7`,
minimum cut = the bridge, size 1.

```
      a           e
     ╱ ╲         ╱ ╲
    b───c═══════d───f      ← c–d is the bridge

   edges: ab, ac, bc, de, df, ef, cd      (7 edges)
   min cut = {cd}, size 1
```

Exhaustive enumeration over every contraction sequence (computed
exactly, not sampled) gives:

```
  P(Karger returns the bridge)  = 13/35 = 0.3714
  Guaranteed lower bound        = 2/(6·5) = 0.0667

  Runs needed for 99 % confidence:
     using the true 0.3714 :  10 runs
     using the bound 0.0667 :  67 runs
```

**Read it as:** the `2/(n(n−1))` bound is a *worst-case* guarantee across
all graphs; on any particular graph the real success rate is usually far
better. Size your retry budget from the bound (it is safe) but do not be
surprised when the observed success rate is 5× higher.

### 7.5 State of the art, as of September 2026

| Result | Bound | Note |
|---|---|---|
| Karger 1993 | `O(n⁴ log n)` | contraction, the idea |
| Karger–Stein 1996 | `O(n² log³ n)` | recursive contraction |
| Karger 1996 | `O(m log³ n)` | randomized near-linear |
| Kawarabayashi–Thorup 2015 | `Õ(m)` | deterministic, simple graphs |
| Henzinger–Li–Rao–Wang, SODA 2024 | `Õ(m)` | **deterministic, weighted** |

The 2024 result (arXiv:2401.05627) is the interesting one for this
document's thesis: it removes randomness from weighted global min cut at
near-linear time, using a clustering procedure that preserves minimum
cuts exactly. Randomization got there thirty years earlier and stayed
simpler. That gap — *randomized first, deterministic decades later, and
still more complicated* — is the recurring shape of this field.

---

## 8. Fingerprinting: making equality cheap

Incident 4 from §1. You want to know whether two long strings are equal
without moving them. The randomized answer: project both into a small
random algebraic structure and compare the projections.

### 8.1 Polynomial hashing over a prime field

Treat the string `s[0..m-1]` as coefficients of a polynomial and evaluate
it at a random point:

```
  h_a(s) = ( Σ_{i=0}^{m-1} s[i] · a^(m-1-i) )  mod  p
```

**Read it as:** the fingerprint is the string, read as a polynomial's
coefficients, evaluated at a secret point `a` inside the field of
integers modulo `p`.

- `p` — a fixed large prime; `2⁶¹ − 1` is the standard choice
- `a` — the evaluation point, drawn uniformly at random from `[1, p−1]`
- `m` — the string length in symbols

**The error bound, in one line.** If `s ≠ t` and `h_a(s) = h_a(t)`, then
`a` is a root of the non-zero polynomial `(s − t)` of degree `< m`. A
non-zero polynomial of degree `d` over a field has at most `d` roots, so:

```
  P_a( h_a(s) = h_a(t) | s ≠ t )  ≤  (m − 1) / p
```

**Read it as:** the fingerprint lies only if your secret evaluation point
happens to be one of at most `m − 1` bad points out of `p`.

This is the **Schwartz–Zippel lemma** in its one-variable case, and it is
the same lemma that powers polynomial identity testing and probabilistic
proof systems.

| Modulus | m = 64 B | per-pair | over 1e9 positions |
|---|---|---|---|
| random prime < 2³¹ | 64 | 5.1e-06 | 5,123 false hits |
| fixed `2³¹−1`, random a | 64 | 3.0e-08 | 29.8 false hits |
| fixed `2⁶¹−1`, random a | 64 | 2.8e-17 | 2.8e-08 |

**Read it as:** scanning a one-gigabyte file for a 64-byte pattern with a
31-bit modulus produces about 30 spurious matches you must verify; with
`2⁶¹ − 1` you produce essentially none, ever, on any file you will meet.
Use a 61-bit prime. The multiplication fits in 128-bit arithmetic and
the reduction is three shifts and an add.

### 8.2 Rabin–Karp: the fingerprint made rolling

The reason fingerprints beat naive comparison in substring search is that
the window's hash updates in `O(1)`:

```
  window s[i..i+m-1] with hash H
  slide right by one:
     H ← ( (H − s[i]·a^(m-1)) · a + s[i+m] )  mod p

  cost: one subtract, one multiply-add, one reduction
        (a^(m-1) mod p is precomputed once)
```

```
  RABIN-KARP SEARCH, 1 GB text, 64 B pattern
  ─────────────────────────────────────────────────
  naive:      up to 64 × 10⁹ byte comparisons
  Rabin-Karp: 10⁹ rolling updates
              + expected 2.8e-08 verifications
              + 1 verification for the real match
  ─────────────────────────────────────────────────
  Las Vegas variant: verify every hash hit byte-wise
                     → always correct, expected O(n+m)
  Monte Carlo variant: trust the hash
                     → O(n+m) always, wrong w.p. 2.8e-08
```

Both contracts from §3, in one algorithm, differing by a single `if`.

> **Java dev note.** `String.hashCode()` is Rabin–Karp's polynomial hash
> with `a = 31` and `p = 2³²` (implicit `int` overflow), and it is
> **specified in the Javadoc**, which means it is not random, is stable
> across JVMs forever, and can be inverted. That is exactly Incident 1:
> `"Aa"` and `"BB"` collide, and from there you can generate an unbounded
> family of colliding keys with a meet-in-the-middle search. The JDK's
> mitigation is not a random seed — it is `TREEIFY_THRESHOLD = 8` in
> `HashMap`: a bucket that grows past 8 entries with `Comparable` keys
> converts to a red-black tree, turning the attack from `O(n²)` into
> `O(n log n)`. Java 7u6 shipped a random alternative hash
> (`-Djdk.map.althashing.threshold`) after CVE-2012-2739 and **removed it
> in Java 8** in favour of treeification. Contrast Python (SipHash-1-3
> since 3.4 / PEP 456, seeded per process via `PYTHONHASHSEED`), Rust
> (SipHash-1-3, random per `HashMap`) and Perl — those runtimes chose to
> randomize the hash; Java chose to bound the damage. Know which world
> your service lives in: **in Java, a `HashMap` keyed by attacker-supplied
> non-`Comparable` objects is still quadratic.**

### 8.3 The adversarial seed problem, and how restic solves it

A fingerprint scheme's guarantee holds only if `a` is secret from
whoever picks the strings. Competitive programmers exploit this routinely
("anti-hash tests" that break any published fixed base). The production
version of the same mistake: a deduplicating backup system whose chunk
boundaries depend on a *published* polynomial lets an attacker craft
files that all hash to one giant chunk, destroying dedup ratios and
turning your storage layer quadratic.

**restic's answer** (`restic/chunker`) is exactly right and worth
copying:

```
  Per repository, once, at init:
    draw 64 random bits
    mask to degree 53, force bit 53 and bit 0 to 1
    test irreducibility over GF(2); retry if reducible
      (about 7.5 % of candidates are irreducible)
    store the polynomial in the repo config
  ⇒ every repository chunks the world differently
  ⇒ an attacker cannot precompute boundaries for YOUR repo
```

Degree 53 is chosen because it is the largest prime below `64 − 8 = 56`,
leaving the top 8 bits of a `uint64` free for the chunker's arithmetic.

| System | Rolling function | Boundary secret? |
|---|---|---|
| restic | Rabin fingerprint, deg 53 | yes, per repo |
| BorgBackup | Buzhash | yes, keyed seed |
| FastCDC users | Gear hash | usually no |
| rsync | Adler-32 + MD5 | no (not a threat model) |

FastCDC (USENIX ATC 2016) is roughly 10× faster than Rabin-based
chunking and about 3× faster than plain Gear, which is why most new
systems use it — Riot Games moved game patching to FastCDC-based
chunking. Note the trade: FastCDC's speed comes from a *fixed* gear
table, so if your threat model includes hostile uploads (multi-tenant
backup, CDN dedup) you want restic's per-tenant secret instead. A 2025
paper on "chunking attacks on file backup services" makes exactly this
argument.

### 8.4 Freivalds: fingerprinting a computation, not a string

The same trick verifies matrix multiplication in `O(n²)`:

```
  Given A, B, C (n×n): is A·B = C ?
  pick r ∈ {0,1}^n uniformly
  check   A·(B·r) == C·r     (3 matrix-vector products)

  A·B = C  → always passes
  A·B ≠ C  → fails with probability ≥ 1/2
  k rounds → error ≤ 2^-k,  cost k·n²
```

**Read it as:** you can check an `O(n³)` computation with `O(n²)` work by
testing it against one random vector instead of every basis vector.

- `r` — a random 0/1 vector, `n` bits of randomness total

This is the ancestor of every "verify an untrusted accelerator" scheme,
including the checksums GPU-cluster operators run to catch silent data
corruption on matrix units.

---

## 9. Miller–Rabin, and what "error probability" actually means

Every TLS handshake in the world rests on a probabilistic answer to
"is this 2048-bit number prime?" Here is the machine.

### 9.1 The structure being exploited

For an odd `n > 2`, write `n − 1 = 2^r · d` with `d` odd. If `n` is prime
then `Z/nZ` is a field, so `x² = 1` has exactly two solutions, `±1`.
Fermat gives `a^(n−1) ≡ 1`, and repeatedly taking square roots down the
chain must therefore pass through `1` or `−1`:

```
  a^d,  a^(2d),  a^(4d),  … ,  a^(2^(r-1)·d)   (mod n)

  n prime ⇒  either a^d ≡ 1
             or some a^(2^i·d) ≡ −1  (i < r)
```

**Read it as:** in a field, the only square roots of 1 are `+1` and `−1`,
so a prime's power chain either starts at 1 or hits `−1` on the way. A
composite that shows any *other* square root of 1 has just handed you a
factor.

- `a` — the base, drawn uniformly at random from `[2, n−2]`
- `r`, `d` — from the factorisation `n − 1 = 2^r · d`, with `d` odd

If neither condition holds, `a` is a **witness** and `n` is definitely
composite. If one holds, `a` is either telling the truth or is a **strong
liar**.

> **The theorem (Rabin, 1980).** For odd composite `n > 9`, at most
> `(n−1)/4` of the bases in `[1, n−1]` are strong liars. So a *uniformly
> random* base catches a composite with probability `≥ 3/4`, and `k`
> independent bases fail with probability `≤ 4⁻ᵏ`.

### 9.2 Worked micro-example: n = 221

```
  n = 221 = 13 × 17
  n − 1 = 220 = 2² · 55        ⇒  r = 2, d = 55

  a = 174:  174^55 mod 221 = 47
            47²    mod 221 = 220 = n−1   ← hits −1
            ⇒ 174 says "probably prime"  (STRONG LIAR)

  a = 137:  137^55 mod 221 = 188
            188²   mod 221 = 205 ≠ 220, ≠ 1
            ⇒ 137 is a WITNESS: 221 is composite

  Strong liars in [1, 220]:  {1, 21, 47, 174, 200, 220}
  6 out of 220 = 2.7 %   (worst case allows 25 %)
```

**Read it as:** the theoretical liar density is 25 percent; the actual
density for a typical composite is a couple of percent. The bound is
worst case, and the worst case is rare — which is exactly the fact that
standards bodies exploit in §9.4.

### 9.3 The asymmetry that matters in production

There are two completely different error probabilities and confusing
them is a security bug:

```
  QUESTION A: "I picked n adversarially. What is the chance
               k random bases say prime?"
    answer: ≤ 4^-k.    Bases are random; n is fixed.
    k=40 ⇒ 8.3e-25.    This is the safe reading.

  QUESTION B: "I picked n at random from b-bit odd numbers
               and k FIXED bases said prime. Chance it is
               composite?"
    answer: MUCH smaller than 4^-k for large b — composites
    that fool even one random base are vanishingly rare.
    This is what FIPS 186-5 Appendix C tabulates, and it is
    why 4 rounds suffice for a 1024-bit random candidate.

  THE TRAP: using Question B's round count while an ATTACKER
  supplies n. Then you are in Question A with fixed bases,
  and fixed bases have NO guarantee at all.
```

That trap is real: *Prime and Prejudice* (Albrecht, Massimo, Paterson,
Somorovsky; ACM CCS 2018) constructed composites that pass the
fixed-base primality tests shipped in several crypto libraries —
attacker-supplied "primes" in DH parameters, certificates and key files.
The mitigation is stated in one sentence: **if `n` might be
attacker-chosen, your bases must be random.**

### 9.4 What ships

```
  FIPS 186-5 (NIST, Feb 2023), Appendix C
    Miller-Rabin rounds for a RANDOM candidate,
    targeting error < 2^-100:
      1024-bit primes   →  4 rounds  (+ optional Lucas)
      shorter primes    →  more rounds
    with a Lucas test appended, fewer MR rounds suffice
```

```
  OPENJDK  java.math.BigInteger  (jdk-21-ga, verified)
    private static final int DEFAULT_PRIME_CERTAINTY = 100;

    boolean primeToCertainty(int certainty, Random random) {
      int n = (Math.min(certainty, Integer.MAX_VALUE-1)+1)/2;
      int sizeInBits = this.bitLength();
      if (sizeInBits < 100) {
          rounds = Math.min(n, 50);
          return passesMillerRabin(rounds, random);
      }
      if      (sizeInBits < 256)  rounds = 27;
      else if (sizeInBits < 512)  rounds = 15;
      else if (sizeInBits < 768)  rounds = 8;
      else if (sizeInBits < 1024) rounds = 4;
      else                        rounds = 2;
      rounds = Math.min(n, rounds);
      return passesMillerRabin(rounds, random)
          && passesLucasLehmer();      ← the BPSW half
    }
```

Two rounds of Miller–Rabin for a 2048-bit number looks alarming until
you read §9.3: those rounds use **random** bases (`passesMillerRabin`
draws them), the candidate is your own random number, and the
`passesLucasLehmer` conjunction makes it a **Baillie–PSW** test — for
which *no counterexample is known at any size*, and none exists below
`2⁶⁴` by exhaustive verification.

**For 64-bit integers, stop being probabilistic.** Deterministic witness
sets are known:

| Range | Bases that decide it | Source |
|---|---|---|
| n < 3.2e9 | 2, 3, 5, 7 | Jaeschke |
| n < 3.3e24 (> 2⁶⁴) | first 12 primes, 2…37 | Sorenson–Webster 2017 |
| n < 2⁶⁴ | BPSW (1 MR + 1 Lucas) | no counterexample known |

**Read it as:** every `long` you will ever test can be decided *exactly*
with at most 12 Miller–Rabin rounds against fixed bases — no error
probability at all. This is derandomization (§11) that already shipped.

---

## 10. The probabilistic method: proving existence by flipping coins

Randomness is not only an algorithm technique; it is a **proof**
technique. The shape is always the same:

```
  1. define a random object
  2. compute E[quality]
  3. conclude: some object has quality ≥ E[quality]
     (because a random variable cannot be strictly
      below its own mean with probability 1)
```

No construction. No algorithm. Just existence — and often, later, an
algorithm falls out.

### 10.1 MAX-CUT, worked end to end on six edges

Put each vertex on side 0 or side 1 by a fair coin. Each edge is cut with
probability `1/2`, so by linearity `E[cut] = m/2`, hence **every graph
has a cut of at least `m/2` edges** — a 2-approximation, proved in two
lines with no algorithm in sight.

Take `C₅` (a 5-cycle `0-1-2-3-4-0`) plus the chord `(0,2)`: `m = 6`.

```
  ENUMERATION OVER ALL 32 ASSIGNMENTS
  ────────────────────────────────────────
  average cut over all 2⁵ assignments = 3.0 = m/2 ✓
  true maximum cut                    = 5  (S = {0,3})
```

### 10.2 Derandomizing it: the method of conditional expectations

You do not have to stay random. Walk the vertices in order and, at each
step, fix the value that keeps the *conditional* expectation highest.
Since the conditional expectation never decreases and starts at `m/2`,
the final (fully determined) value is `≥ m/2`. Full trace:

```
  E[cut] with nothing fixed                       = 3.0
  fix v0:  E|v0=0 → 3.0   E|v0=1 → 3.0   pick 0   = 3.0
  fix v1:  E|v1=0 → 2.5   E|v1=1 → 3.5   pick 1   = 3.5
  fix v2:  E|v2=0 → 3.5   E|v2=1 → 3.5   pick 0   = 3.5
  fix v3:  E|v3=0 → 3.0   E|v3=1 → 4.0   pick 1   = 4.0
  fix v4:  E|v4=0 → 4.0   E|v4=1 → 4.0   pick 0   = 4.0
  ────────────────────────────────────────────────────
  deterministic result: S = {1,3}, cut = 4  ≥ m/2 ✓
  (optimum is 5; the guarantee was 3)
```

**Read it as:** the coin flips were never needed — they were scaffolding
for a proof, and the greedy rule "maximise the conditional expectation"
reconstructs a solution at least as good, deterministically, in one pass.

Each conditional expectation here is trivial to evaluate: edges with both
endpoints fixed contribute 0 or 1; edges with a free endpoint contribute
exactly `1/2`. That is the entire derandomization.

### 10.3 Ramsey numbers: existence with no construction in sight

Colour every edge of `K_n` red or blue at random. The expected number of
monochromatic `K_k` subgraphs is `C(n,k) · 2^(1−C(k,2))`. If that is
below 1, some colouring has **zero** of them, so `R(k,k) > n`:

| k | crude bound 2^(k/2) | exact largest n | comment |
|---|---|---|---|
| 10 | 32 | 100 | same proof, computed |
| 20 | 1,024 | 5,817 | still non-constructive |
| 40 | 1.05e6 | 1.1e7 | still non-constructive |

Erdős proved `R(k,k) > 2^(k/2)` this way in 1947. Eighty years later
nobody can *exhibit* a colouring of even 1,024 vertices avoiding a
monochromatic `K₂₀`; the best explicit constructions (Chattopadhyay–
Zuckerman's two-source extractors, 2015) avoid cliques of size
`(log N)^O(1)`, still polynomially worse than what a coin flip gives for
free. On the upper-bound side the field is very much alive: Campos,
Griffiths, Morris and Sahasrabudhe broke the 1935 exponential base in
2023 with `R(k,k) ≤ 3.99^k`.

> **Key idea.** Random objects are the best objects we know how to
> *describe* for a startling number of problems — error-correcting codes,
> expander graphs, Ramsey graphs, compressed sensing matrices. Explicit
> construction is a separate, usually harder, research programme. When
> your design calls for "a matrix with no bad structure", **a random one
> is not a shortcut; it is state of the art.**

---

## 11. Derandomization, briefly

Three techniques, one theorem, one practical stance.

| Technique | Mechanism | Cost |
|---|---|---|
| Conditional expectations | greedily fix one coin at a time | needs a computable `E` |
| Limited independence | shrink the sample space, enumerate | `O(n²)` seeds, weaker bounds |
| PRG / hardness | replace coins with a stretched seed | conjectural |

**Conditional expectations** is §10.2 and is the one you will actually
use — it turns a randomized approximation guarantee into a deterministic
greedy algorithm mechanically.

**Limited independence.** Many analyses need only *pairwise*
independence, because they only ever use Chebyshev (variance of a sum of
pairwise-independent terms is the sum of variances). A pairwise
independent family over `n` items needs only `O(log n)` random bits, so
the whole sample space has `O(n²)` points — and you can simply **try all
of them** and take the best, deterministically. This is why doc
[01](../Part-1-Probabilistic-and-Streaming/01-Hashing-Theory.md)'s
independence ladder matters: the rung you need decides whether
derandomization is even affordable.

```
  RANDOMNESS BUDGET, MAX-CUT ON n VERTICES
  ────────────────────────────────────────────
  full independence   : n random bits, 2^n space
  pairwise indep.     : 2·log₂ n bits, n² space
  ⇒ enumerate all n² seeds, evaluate m edges each
  ⇒ deterministic O(n² m), still cuts ≥ m/2
```

**Hardness versus randomness.** Impagliazzo and Wigderson (1997) proved
that if any problem in `E` requires circuits of size `2^Ω(n)` — widely
believed — then `P = BPP`: every polynomial-time randomized algorithm has
a polynomial-time deterministic twin. The consensus is that randomness
does not buy asymptotic power; it buys **simplicity and constants**.

**AKS** is the cautionary tale. Agrawal, Kayal and Saxena proved
`PRIMES ∈ P` in 2002, a landmark, and it changed **zero** production
code: OpenSSL, the JDK, Go and GMP all still ship Miller–Rabin plus
Lucas, because `Õ(n⁶)` deterministic loses to `4⁻ᵏ` randomized by many
orders of magnitude at real key sizes.

> **The practical stance.** Derandomize for **reproducibility**, not for
> asymptotics. A fixed seed in a test suite, a deterministic witness set
> for 64-bit primality, a stable hash for a partition map that must not
> reshuffle on redeploy — those are the derandomizations that pay rent.

---

## 12. Random number generation: quality, and what breaks

Every guarantee above is conditional on the coins. This section is what
happens when the coins are bad, and it is where randomized algorithms go
wrong in production far more often than the mathematics does.

### 12.1 The generator families

```
  ┌──────────────────────────────────────────────────┐
  │ TRUE ENTROPY   hardware, jitter, RDSEED          │
  │      │  slow, finite, needs an OS interface      │
  │      ▼                                           │
  │ CSPRNG         ChaCha20 / AES-CTR-DRBG           │
  │      │  unpredictable even given prior output    │
  │      ▼                                           │
  │ STATISTICAL PRNG  LXM, xoshiro, PCG, MT          │
  │      │  fast, deterministic, INVERTIBLE          │
  │      ▼                                           │
  │ TOY            LCG (java.util.Random, rand())    │
  │         low bits correlated, tiny state          │
  └──────────────────────────────────────────────────┘
```

| Generator | State | Period | Predictable from output? |
|---|---|---|---|
| `java.util.Random` | 48 bits | 2⁴⁸ | yes, 2 outputs |
| xoshiro256++ | 256 bits | 2²⁵⁶−1 | yes, ~4 outputs |
| L64X128MixRandom | 192 bits | 2⁶⁴(2¹²⁸−1) | yes, with work |
| ChaCha8Rand (Go) | 256-bit key | rekeyed | no (8-round ChaCha) |
| `SecureRandom` | DRBG state | reseeded | no |

### 12.2 Measured on this box, so the numbers are honest

OpenJDK 21.0.12, 4 vCPU arm64 VM, 20 M `nextInt()` calls per thread,
warmed up. Aggregate throughput in millions of ops per second:

| Generator | 1 thread | 4 threads | scaling |
|---|---|---|---|
| shared `java.util.Random` | 81.1 | **10.3** | 0.13× |
| `new Random()` per thread | 94.2 | 386.2 | 4.1× |
| `ThreadLocalRandom` | 140.2 | 533.3 | 3.8× |
| `SplittableRandom` | 158.9 | 590.8 | 3.7× |
| `L64X128MixRandom` | 123.9 | 468.0 | 3.8× |
| `SecureRandom` (shared) | 3.7 | 2.9 | 0.78× |

**Read it as:** a *shared* `java.util.Random` gets eight times **slower
in aggregate** when you add threads, because `nextSeed()` is a CAS loop
on one `AtomicLong` and four cores fight over one cache line. Everything
thread-confined scales nearly linearly. `SecureRandom` costs roughly 40×
a fast PRNG per call and also does not scale when shared.

> **Java dev note.** This is the single most common randomness bug in
> Spring services: a `private static final Random RANDOM = new Random()`
> field in a utility class, called on every request. It is not a
> correctness bug, so it never trips a test; it shows up as unexplained
> CPU and a p99 that degrades with load. Fix: `ThreadLocalRandom.current()`
> for anything non-security-sensitive, `SecureRandom` for tokens,
> `SplittableRandom` when you need reproducible parallel streams
> (`split()` gives each task its own statistically independent stream —
> the same idea as a `Spliterator`).

### 12.3 State size is a hard limit on how many outcomes exist

```
  java.util.Random: 48-bit state
    distinct streams reachable        = 2⁴⁸ ≈ 2.8e14
    52! (shuffles of a card deck)     ≈ 8.1e67  (2²²⁶)
    fraction of shuffles it can emit  ≈ 3.5e-54
    smallest n where n! > 2⁴⁸         = 17
```

**Read it as:** `Collections.shuffle(deck, new Random())` cannot produce
the overwhelming majority of possible orderings — it cannot even reach
all permutations of **seventeen** elements. If you are sampling, running
a lottery, or assigning experiment buckets, that ceiling is your bias.

And the birthday problem applies to *seeds*:

| Random instances seeded | P(two share a 48-bit seed) |
|---|---|
| 10³ | ~0 |
| 10⁵ | 1.8e-05 |
| 1.68e7 (= 2²⁴) | 0.365 |
| 3e7 | 0.798 |

**Read it as:** spawn 16.7 million independently seeded 48-bit
generators across a fleet and you are more likely than not to have two
producing identical streams. At `2⁶⁴` this is a non-issue; at `2⁴⁸` it
is a fleet-scale reality. `java.util.Random`'s no-arg constructor uses a
`seedUniquifier` CAS chain plus `nanoTime` specifically to avoid the
worse version of this — but the *state* is still 48 bits.

### 12.4 The failure catalogue

| Incident | Year | Root cause |
|---|---|---|
| Debian OpenSSL (CVE-2008-0166) | 2008 | entropy removed; 32,768 keys |
| Sony PS3 ECDSA | 2010 | constant signature nonce |
| Android `SecureRandom` | 2013 | unseeded PRNG; BTC theft |
| Randstorm (BitcoinJS) | 2023 | `Math.random()` as entropy |

**Randstorm** is the most instructive because it is recent and the
mechanism is pure §2: the JSBN `SecureRandom()` used by BitcoinJS until
March 2014 leaned on browser `Math.random()`, a *statistical* PRNG with
small, sometimes time-seeded state. Unciphered's 2023 disclosure
estimated several million wallets, on the order of 1.4 M BTC, in the
blast radius. The algorithm (ECDSA key generation) was flawless. The
coins were not.

```
  THE RULE, WITH NO EXCEPTIONS
  ─────────────────────────────────────────────────
  Would an adversary gain anything by predicting
  this value?
     YES → SecureRandom / getrandom(2) / crypto.rand
     NO  → ThreadLocalRandom / SplittableRandom
  ─────────────────────────────────────────────────
  YES includes: session IDs, tokens, nonces, salts,
  password reset links, jitter that gates a retry
  storm, and any hash seed defending a HashMap.
```

**The cost objection is gone.** Linux 6.11 (August 2024) moved
`getrandom(2)` into the vDSO — no syscall, per-thread state in
`MAP_DROPPABLE` pages — with reported speedups up to ~15×. Go 1.22
(February 2024) went further and made the *entire* `math/rand` global
source a ChaCha8-based generator, so even "insecure" Go randomness is
now unpredictable, and the runtime's map hash seeds come from it. As of
September 2026, "CSPRNGs are too slow" is a 2015 argument.

### 12.5 Bounded values: the bias you will write by hand

```
  BAD:  int shard = Math.abs(rnd.nextInt()) % numShards;

  Two bugs in eleven characters:
   1. Math.abs(Integer.MIN_VALUE) == Integer.MIN_VALUE
      (negative!) → ArrayIndexOutOfBounds once per 2³²
   2. modulo bias when numShards does not divide 2³²

  Tiny illustration, r ∈ 0..15, bound 10:
    outcome:  0 1 2 3 4 5 6 7 8 9
    counts:   2 2 2 2 2 2 1 1 1 1   ← 2× bias
```

**Read it as:** taking a modulus of a uniform value squeezes an uneven
number of source values into each bucket unless the bound divides the
range exactly; for bounds near the range size the bias approaches 2×.

`rnd.nextInt(bound)` does rejection sampling correctly — use it. In C,
Go, Rust and .NET the modern implementation is Lemire's
nearly-divisionless bounded generation (one multiply, a rejection branch
almost never taken). Never hand-roll it.

### 12.6 Testing your randomness

```
  CHEAP CHECKS THAT CATCH REAL BUGS
  ────────────────────────────────────────────────
  1. Chi-square on your shard/bucket histogram.
     16 buckets → df = 15; χ² > 37.7 means p < 0.001.
     Run it in a canary; alert on it.

  2. Birthday check on generated IDs: with k IDs from
     a b-bit space, expect ~k²/2^(b+1) collisions.
     Any collision at k ≪ 2^(b/2) means a seed bug.

  3. Distinct-seed count across the fleet. If 400
     pods report 12 distinct seeds, you seeded from
     a container image or a coarse clock.

  4. PractRand / TestU01 BigCrush on the raw stream
     if you implemented a generator yourself.
     (You should not have implemented a generator.)
```

---

## 13. In the real world

### 13.1 Who ships what, with configuration

| System | Randomized component | Config, as of Sep 2026 |
|---|---|---|
| Redis ZSET | skip list | `MAXLEVEL 32`, `P 0.25` |
| RocksDB / LevelDB | memtable skip list | `kMaxHeight 12`, branch 4 |
| JDK | `ConcurrentSkipListMap` | 1/4 index gate, `p=1/2` |
| Cassandra 5.0 | trie memtable (CEP-19) | replaced the skip list |
| restic | Rabin CDC | random deg-53 poly per repo |
| OpenJDK `BigInteger` | Miller–Rabin + Lucas | 2 rounds @ ≥1024 bits |
| Go 1.22+ runtime | ChaCha8Rand | seeds map hashes too |
| Envoy / NGINX | power of two choices | `LEAST_REQUEST`, choice=2 |

### 13.2 The debugging recipes

**Recipe 1 — make every randomized run reproducible.**

```
  At startup:
    long seed = Long.getLong("app.seed",
                  SecureRandom.getInstanceStrong().nextLong());
    log.info("random seed = {}", seed);
    RandomGenerator rng =
        RandomGeneratorFactory.of("L64X128MixRandom").create(seed);
  Inject rng everywhere. Never call a static RNG.
  ⇒ any incident is replayable with -Dapp.seed=<value>
```

This one habit converts "cannot reproduce, closing" into a unit test. It
is the single highest-leverage practice in this document.

**Recipe 2 — find the hash flood.** Export a histogram of bucket
lengths (or, for a `HashMap`, count treeified bins via a heap dump and
`TreeNode` instances). A healthy map with `n` entries and `m` buckets has
max bucket length about `ln m / ln ln m`; an attacked one has one bucket
holding thousands. Alarm on max-bucket-length, not on average.

**Recipe 3 — separate expected from tail.** A skip list's *expected*
lookup is `2 log₂ n` hops; its p99.9 lookup is meaningfully worse, and
your SLO lives in the tail. Feed operation latencies to a
[quantile sketch](../Part-1-Probabilistic-and-Streaming/05-Quantile-Sketches.md)
and alert on p99.9, because averaging a randomized structure's cost hides
exactly the events that page you.

**Recipe 4 — check the seed diversity before blaming the algorithm.**
Three quarters of "our randomized load balancer is not balancing"
incidents are one of: every pod seeded from the same image-baked
constant, seeds derived from a coarse timestamp at simultaneous rollout,
or a shared `Random` whose contention serialised the callers.

### 13.3 Failure modes ranked by how often they bite

| Failure | Symptom | Fix |
|---|---|---|
| Shared `Random` contention | CPU up, p99 up with load | `ThreadLocalRandom` |
| Correlated fleet seeds | identical "random" choices | seed from CSPRNG |
| Fixed hash/base with hostile input | quadratic blowup | per-process secret seed |
| Expectation used as an SLO | tail alarms fire | measure p99.9 |
| Fixed MR bases on foreign input | accepts fake primes | random bases |

---

## 14. Why not the alternatives

| Instead of | You could | Why randomized wins |
|---|---|---|
| Random pivot | median-of-medians | `O(n)` exact but ~3–5× constant |
| Treap / skip list | red-black tree | 5× the code; no lock-free version |
| Skip list | B-tree / trie | wins on cache; loses on concurrency |
| Karger | max-flow `n` times | `O(n⁴)` naive vs `O(n²m)` — idea wins |
| Rabin–Karp | KMP / suffix automaton | exact, but not `O(1)`-rolling |
| Miller–Rabin | AKS | `Õ(n⁶)` deterministic loses badly |
| Random hash seed | treeify (JDK) | bounds damage without breaking spec |

Four honest cases where randomization is the **wrong** answer:

1. **Reproducibility is the product.** Billing, ledgers, deterministic
   simulation replay, consensus state machines. A randomized decision
   inside a Raft state machine is a correctness bug — every replica must
   take the same branch.
2. **The input is genuinely trusted and structured.** A deterministic
   pivot on your own pre-partitioned data is faster: no RNG in the loop,
   no branch misprediction.
3. **The tail is the SLO and `n` is small.** For `n = 20`, `log n`
   guarantees are noise and the variance is what you feel.
4. **A deterministic algorithm exists at the same cost.** Global min cut
   in weighted graphs, since SODA 2024, is one of these — near-linear and
   deterministic. Check before you assume randomization is required.

---

## 15. Summary: what you should now be able to explain

- [ ] Why "expected over my coins" beats "worst case over your inputs",
      and the exact quantifier order that makes it true (§2)
- [ ] Las Vegas versus Monte Carlo, the Markov conversion one way and the
      verifier requirement the other (§3.1)
- [ ] Which of Markov / Chebyshev / Chernoff / Hoeffding to reach for,
      and why exact binomial beats all four for retry budgets (§4)
- [ ] Randomized quicksort's `2/(j−i+1)` pair argument and the resulting
      `2(n+1)H_n − 4n`, checked against `2369/140` at `n = 8` (§5.2)
- [ ] Why the JDK's quicksort is *not* randomized, and what
      `MAX_RECURSION_DEPTH = 384` buys instead (§5.5)
- [ ] The treap ≡ random-BST ≡ randomized-quicksort identity, and
      Devroye's `4.311 ln n` height (§6.1)
- [ ] Why every shipped skip list uses `p = 1/4`: identical expected
      search cost to `1/2`, 33 percent fewer pointers (§6.3)
- [ ] Why skip lists, not trees, carry concurrent memtables — and why
      Cassandra 5.0 still moved to tries (§6.4)
- [ ] Karger's `2/(n(n−1))`, the `≤ C(n,2)` min-cut corollary it proves,
      and the amplification arithmetic (§7)
- [ ] Fingerprint error `≤ (m−1)/p` from Schwartz–Zippel, and why
      `p = 2⁶¹ − 1` and a *secret* base are the production choice (§8)
- [ ] The two different Miller–Rabin error probabilities and the attack
      that lives in confusing them (§9.3)
- [ ] The probabilistic method, and its mechanical derandomization by
      conditional expectations (§10)
- [ ] Why a shared `java.util.Random` loses 87 percent of its throughput
      at four threads, and what 48 bits of state costs you (§12)

**Next:** [09 · The Power of Two Choices](09-Power-of-Two-Choices.md) —
the sharpest single result in this suite: sampling *two* backends instead
of one drops maximum load from `Θ(log n / log log n)` to
`Θ(log log n)`, an exponential improvement bought with one extra probe.
It is the randomized-algorithms toolkit applied to the load balancer in
front of your service, and every Chernoff bound in §4 gets spent again.

**Sideways:**
[Mathematics-and-Statistics 17](../../Mathematics-and-Statistics/Part-3-Probability/17-Expectation-Variance-and-Concentration.md)
for the derivations behind §4;
[Hashing Theory](../Part-1-Probabilistic-and-Streaming/01-Hashing-Theory.md)
for the independence ladder that decides which bound you are allowed to
use; [Security-Engineering 02](../../Security-Engineering/Part-0-Foundations/02-Cryptography-Engineering-Primitives.md)
for the CSPRNG side of §12; and
[Discrete Math for Engineers](../../Mathematics-and-Statistics/Part-6-Applied/31-Discrete-Math-for-Engineers.md)
for the counting arguments behind §10.

---

### References worth keeping

| Work | Year | What it gives you |
|---|---|---|
| Motwani & Raghavan, *Randomized Algorithms* | 1995 | the canonical text |
| Mitzenmacher & Upfal, *Probability and Computing* | 2017 (2e) | the practitioner's version |
| Pugh, "Skip Lists" (CACM) | 1990 | the `p` tradeoff, from source |
| Seidel & Aragon, "Randomized Search Trees" | 1996 | treaps |
| Tarjan, Levy, Timmel, "Zip Trees" (TALG) | 2021 | the modern treap |
| Karger & Stein, "A New Approach to the Minimum Cut" | 1996 | `O(n² log³ n)` |
| Henzinger, Li, Rao, Wang (SODA), arXiv:2401.05627 | 2024 | deterministic near-linear min cut |
| Albrecht et al., "Prime and Prejudice" (CCS) | 2018 | primality under attack |
| NIST FIPS 186-5, Appendix C | 2023 | the MR round tables |
| Xia et al., "FastCDC" (USENIX ATC) | 2016 | production chunking |
| Impagliazzo & Wigderson | 1997 | hardness ⇒ `P = BPP` |
