# Bloom Filters and Their Variants

> **Where this sits.** Second document in **Advanced-Algorithms**, Part 1
> (Probabilistic and Streaming). The previous doc built the hashing toolkit —
> universal families, fingerprints, and why a good hash lets you trade certainty
> for space. This one spends that toolkit on the most-deployed probabilistic
> structure in production systems: the **approximate membership query** (AMQ)
> filter. You will derive the Bloom false-positive formula rather than quote it,
> size a real filter with real arithmetic, then walk the lineage that has been
> quietly replacing it — counting, scalable, blocked, cuckoo, quotient, xor,
> binary fuse, ribbon.
>
> **Punchline:** an exact set costs `n·log2(u/n)` bits and there is no way
> around it. An *approximate* set that never says "no" when it means "yes" costs
> `n·log2(1/ε)` bits — independent of how big the universe is. That single
> asymmetry is why every LSM-tree, CDN, crawler and browser you use ships one.

---

## 1. The felt problem: membership on a space budget

You are building a crawler. Before you fetch a URL you must answer one question:
**have I seen this URL before?** Wrong in one direction and you re-crawl the
same page forever; wrong in the other and you silently drop content.

The obvious Java answer:

```java
Set<String> seen = ConcurrentHashMap.newKeySet();

if (seen.add(url)) {      // true  → first time, enqueue it
    frontier.offer(url);  // false → already crawled, skip
}
```

Correct, `O(1)`, and it dies at scale. The memory arithmetic, honestly, on a
64-bit JVM with compressed oops (the default up to a 32 GB heap):

```
  One URL entry in a ConcurrentHashMap-backed Set
  ──────────────────────────────────────────────────────
  String header + coder + hash   16 │ byte[] header  16
  reference to byte[]             4 │ padding to 8    6
  URL text, ~70 chars, LATIN1    70 │ Node           32
  table slot amortised (0.75 load) 5 bytes
                                 ─────────────────────
  TOTAL                          ~149 bytes per URL
```

Most of that is JVM bookkeeping (`compressed oops` — references stored in 4
bytes instead of 8), not the URL. At one billion URLs it is **~149 GB of live
objects** — not "a big heap" but a
heap no G1 or ZGC configuration will hold, with a billion objects to trace on
every marking cycle. Store 128-bit digests in a sorted `long[]` instead and you
reach 16 GB off-heap, but you have traded `O(1)` insert for a rebuild, and 16 GB
is still 16 GB. Push harder and you hit a theorem.

### 1.1 The information-theoretic floor

To represent an arbitrary size-`n` subset of a universe of size `u` *exactly*,
you must be able to name every such subset:

```
  bits_exact  ≥  log2( C(u, n) )  ≈  n · log2(u / n) + 1.44·n
```

**Read it as:** an exact membership structure needs at least about `log2(u/n)`
bits per element, and that grows as the universe grows.

- `C(u, n)` — binomial coefficient, the number of distinct `n`-element subsets
- `u`, `n` — universe size and stored-element count

For 100-character URLs the universe is effectively `2^500`, so "exact" means
storing the key. There is no clever encoding.

**Now weaken the requirement.** Let the structure *lie in one direction*: it may
say "present" for an element never inserted, with probability at most `ε`
(epsilon — the false-positive rate), but never "absent" for one that was
inserted. Carter, Floyd, Gill, Markowsky and Wegman proved in 1978 that this
costs:

```
  bits_approx  ≥  n · log2(1 / ε)
```

**Read it as:** approximate membership needs at least `log2(1/ε)` bits per
element — and the universe size has vanished from the formula entirely.

- `ε` — tolerated false-positive probability per query

That disappearance is the trick. At `ε = 1%` the floor is 6.64 bits per element
whether your keys are 8-byte integers or 4 KB URLs.

```
  SPACE LADDER for 1e9 URLs (~70 chars each)
  ──────────────────────────────────────────────────────
  raw strings in a HashSet        149 GB   ████████████
  128-bit digests, sorted array    16 GB   █▎
  Bloom filter, ε = 1%           1.20 GB   ▏
  ribbon filter,  ε = 1%         0.88 GB   ▏
  theoretical floor, ε = 1%      0.83 GB   ▏
```

> **Key idea.** You are not compressing the set. You are *changing the question*
> from "which elements are in S?" to "could this element be in S?" — and the
> second question has a universe-independent answer size.

> **Java dev note.** You already make this trade in `HashMap`: a bucket lookup
> is an approximate filter (the hash) followed by an exact authority
> (`equals()`). A Bloom filter is that pattern with `equals()` moved to another
> disk or another service — exactly when narrowing the candidate set becomes
> worth 6 bits per key.

---

## 2. The idea in one picture

A Bloom filter is a bit array `B` of `m` bits, all zero, plus `k` hash functions
that each map a key to a position. Insert: set all `k` bits. Query: test them.

```
  m = 24 bits, k = 3 hash functions
  insert("alpha") → 2, 9, 17    insert("beta") → 5, 9, 21

  index 0 1 2 3 4 5 6 7 8 9 ...  17 ...  21 ...
       ┌─┬─┬─┬─┬─┬─┬─┬─┬─┬─┬───┬──┬───┬──┬──┬──┐
   B   │0│0│1│0│0│1│0│0│0│1│ 0 │1 │ 0 │0 │1 │0 │
       └─┴─┴▲┴─┴─┴▲┴─┴─┴─┴▲┴───┴▲─┴───┴──┴▲─┴──┘
         alpha  beta    BOTH  alpha     beta
                       (shared bit — this is the point)

  query("alpha") → 2,9,17 all set → probably present ✔
  query("gamma") → 5,9,17 all set → probably present ✘
                   FALSE POSITIVE: never inserted, it
                   borrowed alpha's and beta's bits
  query("delta") → 3 is zero → definitely absent     ✔
```

Three sentences carry the whole structure:

1. **Bits only ever turn on.** Nothing is ever cleared.
2. **A single zero bit is proof of absence** — insertion would have set it.
3. **All ones is only evidence of presence.** Other keys may have set them.

That is the one-sided error. "Definitely no" is a proof; "probably yes" is a
hint. Everything below is a variation on storing that hint more cheaply, or
buying back the ability to delete.

---

## 3. Mechanism: insert, query, and the hashing shortcut

```
  INSERT(x):  for i in 0..k-1:  B[ h_i(x) mod m ] = 1

  QUERY(x):   for i in 0..k-1:
                  if B[ h_i(x) mod m ] == 0:
                      return DEFINITELY_ABSENT   ← early exit
              return PROBABLY_PRESENT
```

Note the early exit. A well-tuned filter has half its bits zero, so a negative
query terminates after **2 probes on average**, not `k`. Negative lookups — the
case you built the filter for — are the fast path.

### 3.1 You do not need k hash functions

Computing seven independent 64-bit hashes per key would dominate cost. Kirsch
and Mitzenmacher (ESA 2006) showed you never have to:

```
  g_i(x) = ( h1(x) + i · h2(x) )  mod m     for i = 0 … k-1
```

**Read it as:** take one strong hash, split it in half, and generate every probe
position as an arithmetic progression of those two halves.

- `h1, h2` — low and high 64 bits of a single 128-bit hash of `x`
- `i` — probe index; the multiplier that decorrelates probes

The asymptotic false-positive rate is unchanged. In practice you make one call
to xxHash3, MurmurHash3_x64_128 or SipHash-1-3 and then do `k` additions.
Guava's `BloomFilter` does exactly this; RocksDB rotates instead of adding, so
the probes stay inside one cache block.

```java
long hash = Hashing.murmur3_128().hashString(url, UTF_8).asLong();
int  h1 = (int) hash, h2 = (int) (hash >>> 32);

for (int i = 0; i < k; i++) {
    int c = h1 + i * h2;
    if (c < 0) c = ~c;                    // fold sign, stay uniform
    if (!bits.get(c % m)) return false;   // DEFINITELY absent
}
return true;                              // probably present
```

> **Java dev note.** `java.util.BitSet` is the wrong backing store: not
> thread-safe, implicitly growing, on-heap. Real implementations use a `long[]`
> (Guava), an `AtomicLongArray`, or `ByteBuffer.allocateDirect`. Off-heap is not
> premature optimisation — a 1.2 GB `long[]` is a **G1 humongous allocation**
> (anything over half a region, so >2 MB at the default 4 MB region size),
> allocated straight into old gen, never moved by young collections, and a
> reliable source of "why did my mixed GC pause spike to 400 ms" tickets.
> Cassandra keeps its Bloom filters off-heap for exactly this reason.

---

## 4. Formal treatment: deriving the false-positive rate

Nobody should memorise `(1 - e^(-kn/m))^k`. It falls out in four lines.

**Step 1 — the probability a particular bit is still zero.** One insertion
performs `k` probes, each missing a specific bit with probability `(1 - 1/m)`.
After `n` insertions there have been `kn` probes:

```
  P(bit is 0) = (1 - 1/m)^(k·n)
              = [ (1 - 1/m)^m ]^(k·n/m)
              ≈ e^(-k·n/m)              using (1-1/m)^m → 1/e
```

**Read it as:** a bit survives as zero only if all `k·n` independent probes
landed somewhere else.

- `m`, `n`, `k` — bits in the array, distinct keys inserted, probes per key

**Step 2 — the fill ratio.** The expected fraction of bits set to one is

```
  p  =  1 - e^(-k·n/m)
```

This is the most useful quantity in the subject: you can measure it in
production with one `popcount` pass, and everything else follows from it.

**Step 3 — the false-positive rate.** An absent key probes `k` positions and
must find all of them already set:

```
  ε  ≈  p^k  =  ( 1 - e^(-k·n/m) )^k
```

**Read it as:** the chance all `k` probes land on bits somebody else turned on.

- `ε` — false-positive probability for one query on an absent key

> **Honesty about this formula.** Going from `p` to `p^k` assumes the probes are
> independent; they are not quite, because bits are correlated through the
> shared array. Bose et al. (IPL 2008) showed the classic expression is a strict
> *under*estimate; Christensen, Roginsky and Jimeno (IPL 2010) gave the tight
> analysis. The gap is under 1% relative once `m/n ≥ 8` — but it is why your
> measured rate always sits a hair above the formula, and it matters if you
> build a tiny per-block filter at `m/n ≈ 2`.

### 4.1 The optimal number of hash functions

More probes make each key harder to fake but fill the array faster, so there is
an optimum. Fix the budget `b = m/n` bits per key, take logs, and substitute
`x = e^(-k/b)`, i.e. `k = -b · ln x`:

```
  ln ε  =  k · ln(1 - e^(-k/b))  =  -b · ln(x) · ln(1 - x)
```

**Read it as:** with the budget fixed, minimising error means minimising the
product `ln(x)·ln(1-x)`, a function symmetric about `x = 1/2`.

- `x` — probability a given bit is still zero, i.e. `x = 1 - p`
- `b` — bits per key, `m/n`

`f(x) = ln(x)·ln(1-x)` is symmetric under `x ↔ 1-x` with a single interior
extremum, so the optimum sits at `x = 1/2`:

```
  e^(-k/b) = 1/2   ⇒   k* = b·ln 2 = (m/n)·ln 2
  ε* = (1/2)^k*    =  2^(-(m/n)·ln 2)  =  0.6185^(m/n)
```

**Read it as:** at the optimal probe count exactly half the bits are set, and
every extra bit per key multiplies the error rate by 0.6185.

> **Key idea.** *The optimal Bloom filter is exactly half full.* If a production
> filter's popcount is far from `m/2` it is misconfigured — under half wastes
> memory, over half means you underestimated `n` and the error rate has already
> blown past target. That is a one-line health check for a metrics endpoint.

### 4.2 Sizing for a target error rate

Invert `ε*` for `m`:

```
            n · ln(1/ε)
  m  =  ────────────────      bits/key = 1.4427 · log2(1/ε)
              (ln 2)^2
```

**Read it as:** memory scales with the number of keys times the log of the error
you want; each factor-of-ten reduction in `ε` costs a flat 4.8 bits per key.

- `(ln 2)^2 ≈ 0.4805` — the constant that makes Bloom filters 44% suboptimal

Against the floor of `log2(1/ε)` bits, the ratio is `1/ln 2 = 1.4427`. **A Bloom
filter is permanently 44% larger than the information-theoretic minimum**, at
every error rate. That 44% is the entire commercial opportunity cuckoo, xor,
fuse and ribbon filters exist to capture.

| Target ε | bits/key (Bloom) | optimal k | floor `log2(1/ε)` |
|---|---|---|---|
| 10 % | 4.79 | 3.3 → 3 | 3.32 |
| 5 % | 6.24 | 4.3 → 4 | 4.32 |
| 1 % | 9.59 | 6.6 → 7 | 6.64 |
| 0.1 % | 14.38 | 10.0 → 10 | 9.97 |
| 0.01 % | 19.17 | 13.3 → 13 | 13.29 |

Two things to internalise. First, `k` is small — you never need 30 hash
functions. Second, error is **exponentially** cheap: 10% down to 0.01% only
triples the memory. If someone proposes 5% to "save space", they are saving 3.3
bits per key and multiplying backend load by five.

---

## 5. A worked example with honest numbers

**Scenario.** A Spring Boot service fronting an object store, 10 million keys,
at most 1% of `HEAD` requests wasted.

```
  STEP 1 — size the bit array   (n = 1e7, ε = 0.01)
      m = n · ln(1/ε) / (ln 2)^2
        = 1e7 × 4.60517 / 0.480453
        = 95_850_000 bits = 11.98 MB (1_497_657 longs)

  STEP 2 — choose k
      k* = 9.5850 × 0.693147 = 6.644 → try 6 and 7

  STEP 3 — check both, because k must be an integer
      k = 7:  e^-0.73030 = 0.48181 , p = 0.51819
              ε = 0.51819^7 = 0.01006  → 1.006 %
      k = 6:  e^-0.62598 = 0.53468 , p = 0.46532
              ε = 0.46532^6 = 0.01016  → 1.016 %

  STEP 4 — pick k = 6
      Same error to three decimals, one fewer probe per
      lookup: ~14% less hashing and one less cache miss
      on the positive path. Take it.
```

**The interesting part is being wrong about `n`.** The array is sized and
frozen; traffic is not. Hold `m = 95.85 Mbit`, `k = 7`, and vary insertions:

| Actual n | fill ratio p | actual ε | vs target |
|---|---|---|---|
| 5 M | 0.306 | 0.025 % | 40× better |
| 10 M (design) | 0.518 | 1.01 % | on target |
| 15 M | 0.666 | 5.8 % | 5.7× worse |
| 20 M | 0.768 | 15.7 % | 15× worse |
| 30 M | 0.888 | 43.6 % | useless |

> **Key idea.** Bloom error degrades **super-linearly** past the design point. A
> 2× cardinality miss is a 15× error miss. This is the most common production
> failure: someone sizes for "about 10 million products", the catalogue reaches
> 30 million over a year, and the filter silently stops filtering. Alert on
> measured fill ratio, not on element count.

### 5.1 Recovering the truth from a live filter

You do not need to have counted insertions. Invert the fill-ratio formula
(Swamidass and Baldi, 2007):

```
              m           X
  n̂  =  -  ─────  ·  ln( 1 - ─── )        ε̂ = (X/m)^k
              k           m
```

**Read it as:** count the set bits; the fraction still zero tells you how many
distinct keys were inserted, and the fraction set gives the current error rate.

- `X` — observed set bits (`Long.bitCount` over the array)
- `n̂`, `ε̂` — estimated insertions and live false-positive rate

```java
// Guava exposes both; roll your own for a custom filter.
long   n̂       = filter.approximateElementCount();
double liveFpp = filter.expectedFpp();   // (X/m)^k

if (liveFpp > 2 * configuredFpp)
    meterRegistry.counter("bloom.degraded").increment();
```

One scan of a 12 MB array per scrape turns the cliff above into a graph you can
alert on before the pager goes off.

---

## 6. The asymmetry, and why it is the whole point

```
                     │ filter says      │ filter says
                     │ "absent"         │ "present"
  ───────────────────┼──────────────────┼───────────────
   really absent     │ TRUE NEGATIVE    │ FALSE POSITIVE
                     │ (work skipped)   │ (wasted lookup)
  ───────────────────┼──────────────────┼───────────────
   really present    │ ✖ IMPOSSIBLE     │ TRUE POSITIVE
```

The empty cell makes the structure composable. Because "absent" is a proof, a
filter can sit in front of any authoritative store without changing the system's
correctness — only its cost profile:

```
  request → [ filter ] ──"absent"──→ NOT_FOUND  (authoritative)
                │
                └──"present"──→ [ store ] → answer (authoritative)
```

Every answer is still correct; a false positive costs one unnecessary trip. A
cache, by contrast, has *two*-sided error — stale data is a wrong answer — so it
needs invalidation, TTLs and a consistency story. **A Bloom filter is the only
"cache" you can add without a coherence protocol.**

### 6.1 Monotonicity buys three more things

- **Union is bitwise OR.** `filter(A ∪ B) = filter(A) | filter(B)` exactly, when
  both share `m`, `k` and seeds. Build filters across 200 Spark partitions and
  OR the results. See
  [CRDTs](../../Distributed-Systems-Theory/Part-3-Replication-and-State/12-CRDTs.md):
  a Bloom filter is a **grow-only set** with lossy compression, and a legitimate
  state-based CRDT — merge is idempotent, commutative, associative.
- **Intersection is not AND.** `filter(A) & filter(B)` has no false negatives
  but a *worse* error rate than a filter built from `A ∩ B`, degrading with each
  successive AND. People ship this bug regularly.
- **Concurrent readers need no locks.** A reader racing a writer sees the old or
  the new bit; both are safe, since the stale read is equivalent to reading a
  moment earlier.

### 6.2 The concurrency trap that does bite

> **Java dev note — the lost-update false negative.** The safe-races argument
> holds only if each bit-set is atomic, and `words[i] |= mask` is not: two
> threads setting different bits *in the same 64-bit word* can lose an update. A
> lost set-bit is a **false negative**, which destroys the guarantee the design
> rests on. It is invisible in tests and surfaces as "the crawler occasionally
> re-fetches a URL" or, worse, "the LSM read path occasionally misses a key that
> exists".
>
> ```java
> // 1. VarHandle atomic OR (Java 9+), no CAS loop needed
> static final VarHandle W =
>     MethodHandles.arrayElementVarHandle(long[].class);
> W.getAndBitwiseOr(words, idx >>> 6, 1L << idx);
> // 2. AtomicLongArray + CAS loop — what Guava's
> //    LockFreeBitArray does.
> // 3. Thread-confined filters, OR-merged at the end.
> ```
>
> Option 3 is the one for a Spark or batch job: per-partition filters with plain
> writes, then OR. Contention disappears because monotonic merge is exact.

---

## 7. Counting Bloom filters: buying deletion

Clearing bits is the obvious wrong way to delete: bit 9 in the section-2 diagram
belongs to both `alpha` and `beta`, so deleting `alpha` would erase `beta`.

**The fix** (Fan, Cao, Almeida and Broder, "Summary Cache", SIGCOMM 1998):
replace each bit with a small counter. Insert increments, delete decrements,
query tests for non-zero.

```
  BLOOM (1 bit/slot)        COUNTING BLOOM (4 bits/slot)
  ┌─┬─┬─┬─┬─┬─┬─┬─┐         ┌───┬───┬───┬───┬───┬───┬───┐
  │0│1│1│0│1│0│0│1│         │ 0 │ 1 │ 3 │ 0 │ 2 │ 0 │ 1 │
  └─┴─┴─┴─┴─┴─┴─┴─┘         └───┴───┴───┴───┴───┴───┴───┘
   delete impossible         delete = decrement k slots
   1 bit/slot                4 bits/slot → 4× the memory
```

**Why 4 bits.** Counter load is Poisson with mean `k·n/m = ln 2 ≈ 0.69` at the
optimum, so the probability any counter exceeds 15 is about `1.37e-15 · m` — for
`m = 2^32` slots, a one-in-a-million event over the filter's whole life.

```
  OVERFLOW  counter saturates at 15, can never be
            decremented correctly again → later deletes
            corrupt it → false negatives.
  PHANTOM   delete(y) where y was never inserted
  DELETE    decrements k counters belonging to other
            keys → false negatives for them, forever.
```

The phantom-delete hazard is fundamental: a counting Bloom filter cannot tell
"delete a real member" from "delete a false positive", so every deletion carries
an `ε` chance of corruption — `d·ε` expected corruptions over `d` deletions,
i.e. 100,000 poisoned keys at `ε = 1%` and 10 million deletes.

Cheaper counting exists — d-left counting Bloom filters (Bonomi et al., ESA
2006) roughly halve the space; spectral Bloom filters (Cohen and Matias, SIGMOD
2003) add frequency queries — but the honest modern answer is: if you need
deletion, use a cuckoo or quotient filter (sections 10 and 13) and get it at
Bloom-like space instead of 4×.

---

## 8. Unknown cardinality: partitioned and scalable filters

### 8.1 Partitioned Bloom filters

Split the `m` bits into `k` disjoint slices of `m/k` bits, and let hash `i`
address **only slice `i`**.

```
  STANDARD                     PARTITIONED (k = 3)
  ┌───────────────────────┐    ┌───────┬───────┬───────┐
  │ all k probes anywhere │    │ slice0│ slice1│ slice2│
  └───────────────────────┘    └───────┴───────┴───────┘
                                  h0      h1      h2
                               exactly one bit set per
                               slice per insertion
```

The error rate is very slightly worse (each slice fills at exactly the average
rate instead of benefiting from variance). What you gain: every insertion sets
one bit per slice, so any slice's fill is an unbiased estimator of the whole
filter's state — and "slice fill reached 50%" is precisely the optimality
condition from section 4.1, which is the stopping rule the next construction
needs. Slices also sit on separate cache lines, NUMA nodes or shards.

### 8.2 Scalable Bloom filters (Almeida et al., IPL 2007)

A **list of filters** with geometrically growing capacity and geometrically
tightening error. When the active filter hits its fill target, freeze it and add
a bigger, stricter one.

```
  ┌──────────┐  full at 50% fill
  │ filter 0 │  n0 = 10k   ε0 = 0.001
  └────┬─────┘
  ┌────▼─────────────┐
  │     filter 1     │  n1 = s·n0 = 20k  ε1 = r·ε0
  └────┬─────────────┘
  ┌────▼─────────────────────────┐
  │           filter 2           │  n2 = 40k  ε2 = r²·ε0
  └──────────────────────────────┘

  QUERY: probe 0, then 1, then 2 … any hit → present,
         all miss → definitely absent
  INSERT: only ever into the newest filter
```

The compound error is a geometric series, and that is the whole trick:

```
  ε_total  ≤  Σ ε0 · r^i   (i = 0 … ∞)   =   ε0 / (1 - r)
```

**Read it as:** because each layer is stricter than the last by a constant
factor, total error over unboundedly many layers still converges to a bound you
choose up front.

- `r` — tightening ratio, typically 0.8–0.9 (`ε_(i+1) = r · ε_i`)
- `s` — capacity growth factor, typically 2 (slow) or 4 (fast)
- `ε0` — first layer's error; pick `ε_target · (1 - r)`

With `r = 0.9` and a 1% target, `ε0 = 0.001` keeps the sum under 1% however many
layers appear. **The cost:** a negative lookup must probe *every* layer, and the
sum of tightened filters runs 1.5–2× a correctly-sized single filter. So: `n`
known within 2× → plain Bloom sized for the maximum; `n` unknown, latency budget
generous → scalable Bloom; `n` unknown, budget tight → size pessimistically or
rebuild offline on a schedule.

**The windowing alternative.** For streams the better answer is usually a
**rotating pair**: insert into the active filter, query both, and every `T`
minutes drop the retiring one and promote. Memory bounded, staleness bounded by
`T`, no layer accumulation. This is what Apache Commons Collections'
`LayeredBloomFilter` exists for, and what most CDN admission filters do.

---

## 9. Cache behaviour: the cost nobody puts in the formula

The formula counts bits; your CPU counts **cache misses**. A standard Bloom
filter is near worst case: `k` probes into a 12 MB array are `k` independent TLB
and cache misses, each ~80 ns to DRAM and only partly overlapped by out-of-order
execution — roughly 200–400 ns of stall for a positive lookup, ~100 ns for a
negative one that early-exits after two probes.

**Blocked Bloom filters** (Putze, Sanders and Singler, WEA 2007) hash the key
once to select a cache-line-sized block and put all `k` probes inside it.

```
  STANDARD BLOOM            BLOCKED BLOOM
  ┌───────────────────┐     ┌────┬────┬────┬────┬────┐
  │ ▲    ▲   ▲    ▲   │     │    │    │████│    │    │
  │  ▲ ▲   ▲          │     │    │    │████│    │    │
  └───────────────────┘     └────┴────┴────┴────┴────┘
   k random cache lines      1 cache line, k bits in it
```

Blocks get a Poisson-distributed share of keys, so some are overfull and
dominate the error — empirically **+8% to +15% bits** for the same error rate,
in exchange for 3–5× better latency. Every serious modern implementation takes
that trade. The canonical deployment is Parquet's **Split Block Bloom Filter**,
also written by Iceberg and Delta Lake:

```
  PARQUET SBBF — from the parquet-format spec
  ──────────────────────────────────────────────────────
  block size   256 bits = 32 bytes = 8 × uint32 words
  k            8 (exactly one bit per word — SIMD)
  hash         XXH64, seed 0; upper 32 bits pick the
               block, lower 32 give 8 × 5-bit slices
  per lookup   ONE cache line, 8 bit tests in registers
  Iceberg cap  1 MB per column per row group (default)
```

One bit per 32-bit word is what makes it vectorise: "is it present" becomes an
AND against a computed mask plus a compare — no branch, no loop.

| Structure | cache lines / lookup | notes |
|---|---|---|
| Standard Bloom | `k` (7–10) | early exit helps negatives |
| Blocked / SBBF | 1 | +8–15% space, SIMD-friendly |
| Cuckoo filter | 2 (1 with prefetch) | both buckets known up front |
| Quotient filter | 1–2, sequential | runs stay local |
| Xor / binary fuse | 3 (fuse more local) | no early exit possible |
| Ribbon filter | 1–2 | band of `w` consecutive bits |

> **Java dev note.** The JVM exposes no prefetch intrinsic, so the cuckoo
> "prefetch the second bucket" trick is not directly available — you get only
> what the hardware prefetcher and the out-of-order window overlap. That is a
> real argument for choosing a **blocked** design in Java specifically. On the
> other hand `Long.bitCount` and `Long.numberOfTrailingZeros` *are* intrinsics
> (POPCNT/TZCNT), so bit manipulation inside a loaded word is free.

---

## 10. Cuckoo filters: fingerprints, deletion, and honest space numbers

Fan, Andersen, Kaminsky and Mitzenmacher (CoNEXT 2014) asked: instead of setting
bits, **store a short fingerprint** of each key in a cuckoo hash table — then
deletion is just "find the fingerprint and erase it". The obstacle is that
cuckoo hashing relocates items, and relocation normally needs the original key.

```
  f  = fingerprint(x)                   (f bits, 8–16)
  i1 = hash(x)              mod numBuckets
  i2 = i1 XOR hash(f)       mod numBuckets    ← the trick
```

**Read it as:** the second bucket is the first XOR a hash of the fingerprint
alone — so from a stored fingerprint and its current bucket you can compute its
alternate bucket without ever knowing the key.

- `f` — the fingerprint; `i1, i2` — the two candidate buckets

XOR is an involution, so `i1 = i2 XOR hash(f)` too: the relation is symmetric,
which is exactly what relocation needs. (It also forces `numBuckets` to be a
power of two, and correlates the two buckets for small tables.)

```
  BUCKETS, b = 4 slots each
     bucket i1                 bucket i2 = i1 ^ h(f)
   ┌────┬────┬────┬────┐     ┌────┬────┬────┬────┐
   │ a3 │ 7f │ c1 │ 2e │     │ 91 │ ─  │ ─  │ 44 │
   └────┴────┴────┴────┘     └────┴────┴────┴────┘
           full                    has room

  insert f=b8: i1 full → i2 has a slot → done.
  both full  → evict a random victim from i1, put f
               there, relocate the victim to ITS
               alternate bucket, up to maxKicks
               (typically 500) → else INSERT FAILURE.
```

### 10.1 The space arithmetic, done honestly

A lookup probes `2b` slots, so an absent key matches with probability ~`2b/2^f`:

```
  ε ≈ 2b / 2^f    ⇒    f ≈ log2(1/ε) + log2(2b)

                    log2(1/ε) + 3
  bits per key  =  ───────────────      (b = 4, α ≈ 0.95)
                         α
```

**Read it as:** each key costs one fingerprint, inflated because the table
cannot be filled completely.

- `b` — slots per bucket (4 is the sweet spot); `α` — achievable load factor

Setting Bloom's `1.4427·log2(1/ε)` equal to `(log2(1/ε)+3)/0.95` gives
`log2(1/ε) ≈ 5.1`, i.e. **ε ≈ 3%**. Above that error Bloom is smaller; below it
cuckoo wins, and fingerprints are integer-sized:

| ε target | Bloom bits/key | Cuckoo b=4 | Cuckoo semi-sorted |
|---|---|---|---|
| 3 % | 7.1 | f=8 → 8.4 | 7.4 |
| 1 % | 9.6 | f=10 → 10.5 | 9.5 |
| 0.1 % | 14.4 | f=13 → 13.7 | 12.6 |
| 0.01 % | 19.2 | f=17 → 17.9 | 16.8 |

At exactly 1% — the most common target in the wild — **a cuckoo filter is not
smaller than a Bloom filter** unless you enable semi-sorting (sort the four
fingerprints in a bucket and encode the sorted multiset, saving one bit per item
at a decode cost per lookup). This is the most frequently repeated piece of
misinformation on the subject.

### 10.2 What actually recommends it, and what disqualifies it

- **Deletion works**, with the same "only delete what you inserted" caveat as
  counting Bloom, but without the 4× memory tax.
- **Two cache lines, both computable before either load.**
- **Limited counting**: the same key can be inserted up to `2b` times.
- ✘ **Insertion can fail.** Past ~95% load, kick chains run away and the insert
  is rejected; you need a real answer (grow-and-rehash, or a small victim
  cache). A Bloom filter never fails an insert, it just gets worse — a
  difference that matters enormously to an operator at 3 a.m.
- ✘ **Unbounded worst-case insert latency**: up to `maxKicks` cache misses.
- ✘ **Duplicates bounded** at `2b`, which is surprising for a "set".

Recent work continues: *Smaller and More Flexible Cuckoo Filters* (arXiv
2505.05847, 2025) drops the power-of-two-buckets constraint; Morton filters
(VLDB 2018) add compression and a block overflow bit; Cuckoo-GPU (arXiv, 2026)
targets GPUs. Available today without writing code: Redis Open Source 8 (2025)
ships cuckoo filters as a native type — `CF.RESERVE`, `CF.ADD`, `CF.EXISTS`,
`CF.DEL` — alongside `BF.*`, count-min, top-k and t-digest, folded into the core
distribution rather than the old RedisBloom module. Tune `BUCKETSIZE` (default
2 — raise to 4), `MAXITERATIONS`, `EXPANSION`. See
[Redis internals](../../System-Design/Database-Internals/04-Redis-Internals.md).

---

## 11. Xor and binary fuse filters: the static, space-optimal answer

Everything so far is **incremental**. Give that up — build once from a known key
set, then only query — and you get much closer to the floor. Not a niche: it is
the *dominant* case in storage, where an SSTable's key set is fixed at flush
time, Parquet row groups are immutable, and revocation lists are rebuilt on a
schedule.

An xor filter (Graf and Lemire, JEA 2020) stores an array `T` of `f`-bit slots,
sized `1.23·n`, with the invariant:

```
  T[h0(x)] XOR T[h1(x)] XOR T[h2(x)] = fingerprint(x)
                                              for all x ∈ S
```

**Read it as:** every stored key is a three-way XOR of table entries equal to
its fingerprint; a key not in the set produces a uniformly random XOR that
matches only with probability `2^-f`.

- `h0, h1, h2` — three hashes into disjoint thirds of the table
- `f` — fingerprint width (libraries ship 8 and 16)
- `1.23` — expansion factor that makes construction succeed w.h.p.

Query is three loads, two XORs, one compare — with no early exit, so positives
and negatives cost the same. Construction is where the work is:

```
  PEELING (build phase)
  1. Each key is a 3-edge in a hypergraph over slots.
     Find a slot touched by EXACTLY ONE key.
  2. Remove that key, push (key, slot) on a stack;
     removal may expose new degree-1 slots.
  3. Repeat (succeeds w.h.p. at |T| ≥ 1.23n; below
     ~1.22n it fails and you reseed).
  4. Pop in reverse; set each key's slot so the XOR
     equation holds — legal because the other two are
     already final, so each key ends up owning one slot.

      stack        table
    ┌────────┐   ┌──┬──┬──┬──┬──┬──┐
    │ k3 → 4 │   │  │  │  │  │  │  │  last in,
    │ k1 → 2 │   └──┴──┴──┴──┴──┴──┘  first assigned
    │ k7 → 0 │
    └────────┘
```

**Binary fuse filters** (Graf and Lemire, arXiv 2201.01174, 2022) change the
hash geometry: probes land in a narrow *window* of consecutive segments instead
of anywhere. Better locality, peeling succeeds at a much lower expansion factor,
and construction is **more than 2× faster** than xor.

| Filter | space at ε≈0.39% | overhead vs floor | build speed |
|---|---|---|---|
| Bloom (k=8) | 11.5 bits/key | +44% | fastest |
| Xor8 | 9.84 bits/key | +23% | slow (peeling) |
| Binary fuse 8 | ~9.0 bits/key | +13% | 2× faster than xor |
| Binary fuse, 4-wise | ~8.6 bits/key | +8% | +30% query time |

(16-bit variants scale the same way: ~18 bits/key at `ε ≈ 2^-16`.)

Constraints, all strict: **immutable** (rebuild or nothing); **needs the whole
key set in memory** at build time plus the peeling stack, a real cost at a
billion keys, which the 2025 *ε-cost sharding* work (arXiv 2503.18397) fixes by
sharding construction to trillions of keys; and **duplicate keys break the
build** — the hypergraph stops being peelable and reseeds forever, the
number-one support question on these libraries.

> **Java dev note.** `FastFilter/fastfilter_java` implements xor and binary fuse
> in pure Java; `FastFilter/jfusebin` binds the C library through the **Foreign
> Function & Memory API** (final in Java 22, JEP 454) rather than JNI — no
> native stubs to build, and the filter lives in a `MemorySegment` off-heap, so
> a 1 GB filter costs your GC nothing.

---

## 12. Ribbon filters: solving a linear system instead of peeling

Ribbon filters (Dillinger and Walzer, arXiv 2103.02515, 2021) target the same
static case, get closer to the floor, and build faster. The framing is a
retrieval structure as a solution to a linear system over GF(2) — arithmetic
mod 2, where XOR is addition:

```
  For each key x:   a(x) · Z  =  fingerprint(x)    (mod 2)
```

**Read it as:** each key contributes one equation whose unknowns are the bits of
the stored table; solving the system stores every fingerprint at once.

- `a(x)` — a row vector of coefficients derived by hashing `x`
- `Z` — the solution vector: the filter's bits
- GF(2) — the two-element field; addition is XOR, multiplication is AND

An xor filter is this system with three 1s per row placed anywhere. A **ribbon**
filter confines each row's 1s to a contiguous window of `w` bits (typically 32
or 64) at a hashed offset, making the matrix a **band**:

```
  XOR FILTER matrix        RIBBON matrix (w = 8)
  (3 ones, anywhere)       (ones inside a width-w band)

  1 0 0 1 0 0 1 0 0 0      ▓▓▓▓▓▓▓▓ 0 0 0 0 0 0 0 0
  0 1 0 0 0 1 0 0 1 0      0 ▓▓▓▓▓▓▓▓ 0 0 0 0 0 0 0
  0 0 1 0 1 0 0 1 0 0      0 0 ▓▓▓▓▓▓▓▓ 0 0 0 0 0 0
  1 0 0 0 0 1 0 0 0 1      0 0 0 0 ▓▓▓▓▓▓▓▓ 0 0 0 0
  ↑ random access,         ↑ sort rows by offset; then
    poor locality            elimination touches only w
                             bits per row — ONE machine
                             word, sequential access
```

That is the entire performance argument: banded Gaussian elimination over GF(2)
with `w = 64` is a loop of `long` XORs at word parallelism with sequential
access. Construction is `O(n·w/64)` word operations, and space overhead drops to
a few percent (a "smash" adjustment handles the ragged ends of the band).

**BuRR** — Bumped Ribbon Retrieval (Dillinger, Hübschle-Schneider, Sanders and
Walzer, SEA 2022) — adds *bumping*: rows that fail insertion are demoted to a
small overflow layer instead of forcing a reseed, pushing space overhead **below
1%** while staying faster than a classical Bloom filter.

```
  BITS PER KEY at ε = 1 %  (floor = 6.64)
  ─────────────────────────────────────────────────
  BuRR   ~6.7 (+1%)   ribbon ~7.0 (+5%)
  fuse   ~7.5 (+13%)  xor    ~8.2 (+23%)
  Bloom  ~9.6 (+44%)  cuckoo ~10.5 (+58%)
```

### 12.1 Ribbon filters in production

**RocksDB** shipped `NewRibbonFilterPolicy` in 6.15; it is a first-class option
in the 10.x line (as of September 2026):

```
  RocksDB ribbon, from the Dec 2021 engineering blog
  ──────────────────────────────────────────────────────
  NewRibbonFilterPolicy(9.9)  ≈ Bloom(9.9)'s 1% FP, but
                              only ~7 bits/key stored
  memory saved                ~27% (measured, 100M keys)
  construction CPU            ~3–4× Bloom
  construction peak memory    ~231 bits/key transient
                              (vs ~74 Bloom); ~50 filters
                              in flight recoups it
  default policy              Bloom on flush, ribbon on
                              compaction
```

That last line is the design lesson worth stealing: **match filter construction
cost to expected filter lifetime.** An L0 file may live for seconds; a
bottom-level file lives for weeks. Paying 4× CPU to save 30% memory is obviously
wrong for the first and obviously right for the second.

**Firefox CRLite** is the other flagship deployment. Revocation used to require
an OCSP round trip per connection — slow, privacy-leaking, and increasingly
unsupported as CAs wind down OCSP. CRLite instead pushes *every* WebPKI
revocation to every browser as a filter cascade:

```
  FILTER CASCADE — exact answers from inexact filters
  ──────────────────────────────────────────────────────
  Universe KNOWN and CLOSED: every certificate in
  Certificate Transparency is revoked (R) or not (N).

  level 0: filter over R;  N-certs that false-positive
           here → set F0
  level 1: filter over F0; R-certs that false-positive
           here → set F1
  level 2: filter over F1 … levels shrink geometrically

  QUERY(cert): not in filter0 → NOT revoked (certain)
               not in filter1 → REVOKED     (certain)
               not in filter2 → NOT revoked (certain) …
  3–5 levels suffice; a few MB covers the public web,
  versus gigabytes of raw CRLs.
```

Because the universe is closed and known at build time, **the cascade converts a
probabilistic filter into an exact membership oracle** — zero false positives at
query time, because the error was spent during construction. Mozilla's current
implementation ("clubcard") uses a *partitioned two-level cascade of ribbon
filters* rather than the original Bloom cascade, and CRLite has been on by
default for Firefox desktop since **Firefox 137 (2025)**. See
[TLS 1.3 handshake internals](../../Networking/Part-2-Naming-Security-Modern-Transport/11-TLS-1.3-Handshake-Internals.md)
for where revocation sits in the handshake.

---

## 13. Quotient filters: locality, resizing, and merging

Quotient filters (Bender et al., VLDB 2012) store fingerprints in an
open-addressed table with linear probing, and use metadata to reconstruct which
slot each fingerprint belongs to. Hash to `p` bits and split:

```
  h(x) = ┌──── q bits ────┬──── r bits ────┐
         │   quotient     │   remainder    │
         └────────────────┴────────────────┘
             slot index      stored value

  Only the remainder is stored; the quotient is implicit
  in WHERE it sits. This is Knuth's quotienting, and it
  is why the filter is smaller than its fingerprints.
```

Collisions drift right from the home slot; three metadata bits per slot
reconstruct the structure — `is_occupied` (this slot is some key's home),
`is_continuation` (this remainder continues a run), `is_shifted` (not in its
home slot):

```
  ┌────┬────┬────┬────┬────┬────┬────┐
  │ r0 │ r1 │ r2 │ ── │ r3 │ r4 │ ── │  remainders
  ├────┼────┼────┼────┼────┼────┼────┤
  │ 1  │ 1  │ 0  │ 0  │ 1  │ 0  │ 0  │  is_occupied
  │ 0  │ 0  │ 1  │ 0  │ 0  │ 1  │ 0  │  is_continuation
  │ 0  │ 0  │ 1  │ 0  │ 0  │ 1  │ 0  │  is_shifted
  └────┴────┴────┴────┴────┴────┴────┘
        └─ run ─┘         └─ run ─┘
```

A lookup finds the home slot and scans forward through one *run* — a handful of
**sequential** slots, i.e. the same cache line or the next. Space is roughly
`2.125 + r` bits per slot, competitive with Bloom while supporting deletion.
Three properties make it interesting:

1. **Resizable without rehashing.** Move one bit from remainder to quotient and
   the table has doubled — using the *same* hash values. Nothing else here can.
2. **Mergeable without the original keys.** Slot order is hash order, so two
   filters merge by a sorted scan. For an LSM tree that means a compaction can
   merge input SSTables' *filters* rather than rebuilding from keys.
3. **Ordered iteration** of hash values.

**Counting Quotient Filter** (Pandey et al., SIGMOD 2017) restructures metadata
into rank-and-select form (RSQF: 2.125 bits/slot) and encodes *counts* in the
table, so a skewed multiset costs barely more than a set — a hot key's count
occupies a slot instead of a thousand copies. **Vector Quotient Filters**
(SIGMOD 2021) replace linear probing with power-of-two-choices over mini-filters
plus AVX-512, giving `O(1)` inserts whose cost does not degrade as load rises —
the classic weak point of every open-addressed design, cuckoo very much included.

---

## 14. In the real world

### 14.1 LSM-tree read paths — the canonical deployment

This is where most Bloom filter cycles on Earth are spent. A key lives in one
place but *could* be in any of dozens of immutable files:

```
  get("user:42")  on an LSM tree
  ──────────────────────────────────────────────────────
  memtable  in RAM, skiplist ─────────────────── miss
       ▼
  L0  ┌─────┐┌─────┐┌─────┐  overlapping files, so ALL
      │ SST ││ SST ││ SST │  of them must be checked
      └──┬──┘└──┬──┘└──┬──┘
      [filter][filter][filter]  3 probes, RAM only, miss
       ▼
  L1  ┌────────────┐  non-overlapping: binary search
      │    SST     │  picks ONE candidate file/level
      └─────┬──────┘  [filter] miss
       ▼
  L2 … L5   one filter probe per level, all miss
       ▼
  L6  [filter] HIT → index block → data block
                   → 1–2 disk I/Os, or a false positive
                     and those I/Os were wasted

  WITHOUT filters: ~1 disk I/O per level. WITH them, the
  levels that do not hold the key cost ~100 ns of RAM
  instead of ~100 µs of NVMe.
```

[Storage engine internals](../../System-Design/Database-Internals/01-Storage-Engine-Internals.md)
covers the surrounding machinery — memtables, compaction, block cache, write
amplification. The filter decides whether this path costs microseconds or
milliseconds.

| RocksDB option | Default / typical | What it buys |
|---|---|---|
| `bits_per_key` | 10 → 0.84% FP | the main space/error dial |
| `NewRibbonFilterPolicy(9.9)` | ~7 bits/key | ~27% filter memory saved |
| partitioned filters | off | load filter *pieces* on demand |
| `optimize_filters_for_hits` | off | drops the last level's filter |
| `whole_key_filtering` | on | turn off if you only Seek by prefix |

Note that 10 bits per key yields **0.84%**, not the 1.0% the formula predicts:
`format_version=5` full filters use a cache-local blocked layout whose constants
differ slightly from the textbook. Measure, do not assume.

`optimize_filters_for_hits` deserves a note. The last level of a levelled tree
holds roughly `T/(T+1)` of all keys — about 90% at size ratio 10 — so its filter
is about 90% of filter memory. If your workload almost never queries absent
keys, that memory buys nothing and dropping it frees 90% of the budget. If it
*does* query absent keys, dropping it costs a disk I/O per miss.

**Monkey: the filter budget is not one number.** Dayan, Athanassoulis and Idreos
(SIGMOD 2017) observed that everyone assigns the same bits-per-key to every
level, and that this is provably wrong. Worst-case lookup cost is the *sum* of
the levels' false-positive rates, so:

```
  minimise   Σ ε_i
  subject to Σ n_i · 1.4427 · log2(1/ε_i) = M   (fixed M)

  Lagrange  ⇒  ε_i  ∝  n_i
```

**Read it as:** at the optimum each level's false-positive rate is proportional
to the keys that level holds — big levels get *higher* error and fewer bits per
key, small levels get more.

- `n_i`, `ε_i` — keys and false-positive rate at level `i`; `M` — total budget

Counter-intuitive until you see why: bits spent on a small level buy error
reduction cheaply, while the same bits over the huge bottom level barely move
its rate. The sum converges to `ε_last · T/(T-1)` versus `L·ε` for uniform
allocation, so the gain grows with level count — Monkey reports **50–80% lookup
latency reduction** at the sizes tested. Note the consistency with
`optimize_filters_for_hits`: both say the bottom level deserves the *least*
filter memory per key; the RocksDB flag is the degenerate case, taking it to 0.

**Cassandra (5.0.6, latest stable as of September 2026)** exposes this per table:

```sql
ALTER TABLE ks.orders WITH bloom_filter_fp_chance = 0.01;
-- then: nodetool upgradesstables
```

```
  Cassandra defaults and costs
  ──────────────────────────────────────────────────────
  0.01  default for most compaction strategies
        → ~9.6 bits/partition, ~1.2 GB off-heap for 1e9
  0.1   default for LeveledCompactionStrategy — LCS
        already bounds the files searched, so its filter
        can afford to be cheaper
        → ~4.8 bits/partition: a third less memory for
          10× the false positives
  Stored OFF-HEAP — exclude from -Xmx, INCLUDE in the
  container memory limit (a common OOMKilled root cause)
```

**Debugging recipe — is the filter actually working?**

```bash
nodetool tablestats ks.orders | grep -i bloom
#   Bloom filter false positives: 12894
#   Bloom filter false ratio:     0.02341  ← vs 0.01
#   Bloom filter off heap memory used: 118.2 MiB
```

```
  RocksDB: three statistics tell the whole story
  ──────────────────────────────────────────────────────
  bloom.filter.useful              said NO → I/O avoided
  bloom.filter.full.positive       said YES
  bloom.filter.full.true.positive  … and was right

  measured FP =
     (full.positive - full.true.positive) / full.positive

  useful ≈ 0            → no misses in the workload; the
                          filter is pure overhead (see
                          optimize_filters_for_hits)
  measured ≫ configured → files hold more keys than
                          assumed; raise bits_per_key
```

### 14.2 CDN and SSD cache admission

The insight that made Bloom filters famous outside databases: **most cached
objects are never requested twice.** Akamai reported about **75%** of cached
objects were "one-hit wonders" — fetched once, cached, evicted, never touched
again. Each one evicted something useful and burned write bandwidth.

```
  request → cache MISS
              │
              ▼
     seen-once filter contains(url)?
        │                    │
       NO                   YES
        │                    │
   add to filter,      fetch AND cache
   fetch, serve,       (it proved itself)
   DO NOT cache
```

Roughly one bit per URL protects the whole cache from three quarters of its
churn. Frequency-based admission generalises it — admit after `N` requests — and
published evaluations put the best `N` in the **4 to 16** range for CDN
workloads, which needs a counting structure: a counting Bloom filter, or more
usually a count-min sketch.

```
  Meta CacheLib (Navy / BigHash, SSD tier)
    Bloom filter in front of each SSD bucket, so a lookup
    for an absent key costs zero flash reads. ~2 GB RAM
    per 1 TB of BigHash, tunable. Plus RejectFirstAP /
    RejectRandomAP to cap SSD write burn.
  nginx      proxy_cache_min_uses 2;  ← same idea, exact
             per-key counter instead of a filter
  Apache TS  cache_promote plugin (LRU or chance policy)
  Varnish    hit-for-pass / custom VCL admission
```

> **Java dev note.** Caffeine's `Window-TinyLFU` is the JVM answer to the same
> problem, and the difference is worth being precise about: it uses a **4-bit
> count-min sketch with periodic halving**, not a Bloom filter, because
> admission compares *frequencies* of candidate and victim rather than testing
> membership. The lesson generalises — "seen before?" wants a Bloom filter,
> "seen more often than that?" wants a counting sketch.

**The failure mode: filters fill up.** An admission filter over an unbounded
stream saturates and admits everything, silently reverting the cache to no
policy at all. Rotate generations:

```
  ┌────────────┐  ┌────────────┐
  │  ACTIVE    │  │  RETIRING  │  query BOTH
  │  (inserts) │  │ (read-only)│  insert into ACTIVE
  └────────────┘  └────────────┘
   every T minutes, or at 50% fill: drop RETIRING,
   promote ACTIVE, allocate a new ACTIVE.
   Memory bounded at 2 filters; history between T and 2T.
```

### 14.3 Crawler URL deduplication

Back to the opening problem, with the tools to solve it:

```
  10e9 URLs, ε = 1 %
  ──────────────────────────────────────────────────────
  m = 10e9 × 9.585 bits = 11.98 GB , k = 7 (or 6)
  sharded by host-hash across 16 nodes → 750 MB each,
  which fits comfortably off-heap per node
  ε = 0.1 % → 17.97 GB: +50% memory buys 10× fewer
  silently-dropped pages
```

**Think hard about the direction of the error here.** A false positive means *a
page never crawled, and you will never know* — silent recall loss, not a wasted
lookup. That argues for a much smaller `ε` than the reflexive 1%, or for a
second-chance design:

```
  URL → Bloom filter
       "absent" → CRAWL IT
       "present" → check the durable seen-set (RocksDB /
                   Cassandra) — cheap, it is ~1% of traffic
```

That two-stage pattern gives exact deduplication at 1% of the datastore load,
and it is the shape of every good filter deployment: **the filter is not the
answer, it is the traffic shaper in front of the answer.** Shard it by host (see
[consistent hashing and partitioning](../../Distributed-Systems-Theory/Part-3-Replication-and-State/15-Consistent-Hashing-and-Partitioning.md))
and you get politeness locality for free. Apache StormCrawler 3.x and Apache
Nutch both sit a filter at exactly this point in the pipeline.

> **Java dev note.** Guava (33.7.1, August 2026) is the pragmatic choice:
>
> ```java
> var seen = BloomFilter.create(
>     Funnels.stringFunnel(StandardCharsets.UTF_8),
>     10_000_000L,   // expectedInsertions — size for MAX
>     0.01);         // fpp
>
> seen.put(url);
> seen.mightContain(url);
> shardFilter.putAll(otherShardFilter);      // exact union
> seen.writeTo(out);                         // survive restart
> ```
>
> Two traps. **`expectedInsertions` is a hard design point**, not a hint: Guava
> accepts more and its `fpp` then follows the cliff in section 5. And **the
> serialized format is tied to the funnel and hash strategy** — a `Funnel` that
> changes makes previously written filters silently wrong rather than failing
> loudly, so version your funnel and write a magic header with it.
>
> For deletion or windowing without leaving the JDK ecosystem, Apache Commons
> Collections **4.6.0** (August 2026) has a well-designed `bloomfilter` package:
> `Shape` (the `m`/`k` pair, constructible from `n` and `fpp`),
> `SimpleBloomFilter`, `SparseBloomFilter`, `CountingBloomFilter`, and
> `LayeredBloomFilter` for exactly the rotating-window design in 14.2.

### 14.4 Safe browsing and revocation — and why Google left

The textbook example is "Chrome's malicious URL Bloom filter". As of 2026 that
is **out of date**, and the reason is instructive.

```
  THE EVOLUTION
  ──────────────────────────────────────────────────────
  ~2008  Local Bloom filter of bad URLs in the browser.
         Hit → confirm with the server. Simple.
  v4     Local list of 32-bit SHA-256 hash PREFIXES,
         Rice-delta compressed, incrementally updated.
         A prefix list is a fingerprint filter too — but
         SORTED and EXACT, so it supports diffs and
         removals, which a Bloom filter cannot. Update
         size, not query size, was the constraint.
  v5     (2024 onward) Real-time by default in Chrome:
         a local Global Cache of likely-benign hashes
         plus real-time lookups of 4-byte prefixes
         through an Oblivious HTTP relay run by Fastly,
         so Google sees the query but not the client.
```

**Why the Bloom filter lost here, precisely:** the workload is
*update-dominated*, not query-dominated. The threat list churns constantly, and
a Bloom filter has no delta encoding — you cannot remove a URL, and "these 400
entries changed" cannot be expressed as anything smaller than a new filter. A
sorted prefix list ships a diff. Bloom filters are for *static or grow-only*
sets; threat lists are neither. Firefox's CRLite is the counter-example that
proves the rule: its set is rebuilt wholesale on a schedule, so a cascade fits.

### 14.5 A cautionary tale: Ethereum's log bloom

Every Ethereum block header carries a 2048-bit bloom over that block's log
addresses and topics, 3 bits per entry, sized in 2015 for a few dozen entries.

```
  2048 bits, k = 3, n entries per block
  ──────────────────────────────────────────────────────
  n = 50    → fill 7%   → ε ≈ 0.03 %      works fine
  n = 1000  → fill 77%  → ε ≈ 46 %        useless
```

Mainnet blocks now average well over 1000 addresses plus topics, so the filter
says "maybe" almost always and light clients scan the receipts anyway.
**EIP-7668 ("Remove bloom filters", March 2024)** proposed mandating an empty
logs-bloom; it is *stagnant*, and the direction of travel is **EIP-7745**, a
trustless log and transaction index replacing the filter outright.

> **Key idea.** A Bloom filter has a **design capacity baked into a consensus
> rule or wire format**. The mistake was not 2048 bits — it was 2048 bits
> *somewhere unchangeable* while the input rate grew 20×. Put a version and a
> size field next to any filter you persist or put on the wire.

---

## 15. Failure modes and debugging recipes

```
  SYMPTOM                    LIKELY CAUSE / CHECK
  ──────────────────────────────────────────────────────
  FP rate 5–20× target       n exceeded design point.
                             popcount: X/m ≫ 0.5, and
                             n̂ = -(m/k)·ln(1 - X/m)

  Occasional FALSE NEGATIVE  (a) non-atomic bit set under
                                 concurrency (§6.2)
                             (b) "deleting" from a plain
                                 Bloom filter
                             (c) counting filter overflow
                                 or phantom delete
                             (d) seeds mismatched between
                                 writer and reader

  Useless after many deletes counting filter counters
                             saturated at 15

  Deserialized filter        funnel / hash-strategy drift
  returns nonsense           across versions. Magic +
                             version header; reject
                             mismatches.

  p99 insert latency spike   cuckoo kick chains near the
                             load ceiling; add headroom
                             or a victim cache

  Sudden GC pause growth     on-heap long[] > 2 MB is a
                             G1 humongous allocation;
                             move the filter off-heap

  OOMKilled in Kubernetes,   filters are OFF-heap; the
  heap looks fine            container limit must cover
                             -Xmx + filters + block cache
```

### 15.1 Adversarial inputs

`ε` is an average over *random* keys. If an attacker chooses the keys they can
mine inputs that all collide onto set bits, turning your filter into a
100%-false-positive amplifier that drives full load onto the store it was
protecting. Naor and Yogev (CRYPTO 2015) formalised this.

```
  Rule: if untrusted input reaches the filter, the hash
  must be KEYED with a per-process secret.

  SipHash-1-3, random 128-bit key  ✔ (why the JDK, Rust
      and Python use SipHash for hash maps)
  xxHash3 with a secret            ✔ fast and keyed
  MurmurHash3, fixed seed          ✘ collisions can be
      mined offline
  truncated SHA-256                ✔ but ~20× slower
```

The famous casualty is Bitcoin **BIP-37**, which let SPV wallets send a Bloom
filter of their addresses to full nodes. Researchers showed it leaked enough to
identify a wallet's addresses with high probability. BIP-37 is effectively dead;
**BIP-157/158** inverts the direction — the *server* builds a compact filter per
block from Golomb-Rice coded sets, and the client downloads and matches locally,
so nothing about the client's interests goes over the wire.

### 15.2 The reproducible measurement

Never trust the formula alone. Measure the filter you actually built:

```java
// Ship this as a test, not a one-off script.
int n = 10_000_000, trials = 1_000_000;
var f = BloomFilter.create(
        Funnels.stringFunnel(UTF_8), n, 0.01);

for (int i = 0; i < n; i++) f.put("key-" + i);

int fp = 0;
for (int i = 0; i < trials; i++)
    if (f.mightContain("absent-" + i)) fp++;

// Should land within ~10% of f.expectedFpp().
assertThat((double) fp / trials).isLessThan(0.015);
```

The most common cause of a measured rate far above target is not the filter but
the **funnel**: hashing a `toString()` with low entropy, or funnelling only part
of a composite key.

---

## 16. Choosing among them

```
  DECISION FLOW
  ──────────────────────────────────────────────────────
  Key set FIXED at build time?
   ├─ YES → smallest possible bytes?
   │          ├─ YES → ribbon / BuRR (1–5% overhead)
   │          └─ NO  → binary fuse (simplest fast static)
   │        universe CLOSED, answers must be EXACT?
   │          → filter CASCADE (CRLite style)
   └─ NO  → need DELETE?
              ├─ YES → cuckoo (bounded dups, insert can
              │         fail) or quotient (resize, merge,
              │         no insert failure)
              └─ NO  → cardinality known within 2×?
                        ├─ YES → blocked Bloom
                        └─ NO  → scalable Bloom, or a
                                 rotating window pair
```

| Filter | bits/key at 1% | delete | insert | best for |
|---|---|---|---|---|
| Bloom | 9.6 | no | dynamic | default, mergeable |
| Blocked Bloom | ~10.5 | no | dynamic | latency-critical |
| Counting Bloom | ~38 | yes | dynamic | legacy; use cuckoo |
| Scalable Bloom | 1.5–2× | no | dynamic | unknown cardinality |
| Cuckoo (semi-sort) | 9.5 | yes | may fail | delete + low ε |
| Quotient / CQF | ~9.6 | yes | dynamic | resize, merge, count |
| Xor / binary fuse | 7.5–8.2 | no | static | immutable, fast build |
| Ribbon / BuRR | 6.7–7.0 | no | static | minimum bytes, LSM |

The three questions that decide it: **Can you rebuild?** (if yes, you are in the
static family and should use ribbon or binary fuse, not Bloom). **What does a
false positive cost?** (wasted RAM lookup → make `ε` big; wasted disk I/O → 1%;
permanently lost document → 0.01%). **Do you know `n`?** (if not: size
pessimistically or rotate windows — not "hope").

---

## 17. Summary: what you should now be able to explain

- [ ] Why exact membership costs `n·log2(u/n)` bits, approximate membership
      costs `n·log2(1/ε)`, and why the universe size disappears.
- [ ] Derive `P(bit is 0) = e^(-kn/m)` and `ε = (1 - e^(-kn/m))^k`; show the
      optimum is `k = (m/n)·ln 2`, that it leaves the array **half full**, and
      that it implies `1.4427·log2(1/ε)` bits per key — a permanent 44%
      overhead over the floor.
- [ ] Size a filter for 10M keys at 1% (11.98 MB, `k = 6`), say what happens at
      20M keys (15.7%, not 2%), and recover `n` and live `ε` from a popcount.
- [ ] Explain why one-sided error makes a filter composable with any
      authoritative store, why union is exact but intersection degrades, and how
      a non-atomic bit set produces a false negative on the JVM.
- [ ] Explain counting Bloom's 4-bit counters, overflow and phantom deletes, the
      scalable bound `ε0/(1-r)`, and why cuckoo and quotient filters won.
- [ ] Explain the partial-key cuckoo XOR trick and say honestly where cuckoo
      beats Bloom on space (below ~3% error) and where it does not.
- [ ] Sketch xor-filter peeling; say why binary fuse builds 2× faster, lands
      within 8–13% of the floor, and breaks on duplicate keys.
- [ ] Explain a ribbon filter as banded Gaussian elimination over GF(2), why the
      band is one machine word wide, why RocksDB uses Bloom on flush and ribbon
      on compaction, and why a *cascade* answers exactly over a closed universe.
- [ ] Explain the quotient filter's three metadata bits and what they unlock:
      resize without rehash, merge without keys.
- [ ] Count cache misses per lookup per variant; reproduce Monkey's `ε_i ∝ n_i`
      and connect it to `optimize_filters_for_hits`.
- [ ] Say why Safe Browsing abandoned Bloom filters (update encoding), why
      Ethereum's 2048-bit log bloom saturated, and why untrusted input demands a
      keyed hash (BIP-37 → BIP-158).

**Next:**
[03 — Cardinality Estimation and HyperLogLog](03-Cardinality-Estimation-and-HyperLogLog.md)
takes the same "spend bits to buy an approximate answer" trade in a different
direction: not *is this element present* but *how many distinct elements have I
seen*, in 12 KB, at a 2% standard error, with the same mergeability that makes
Bloom filters map-reduce cleanly.

---

### Sources

**Papers.** Bloom, CACM 13(7), 1970 · Carter, Floyd, Gill, Markowsky, Wegman,
"Exact and Approximate Membership Testers," STOC 1978 · Fan, Cao, Almeida,
Broder, "Summary Cache," SIGCOMM 1998 / ToN 8(3), 2000 · Cohen, Matias,
"Spectral Bloom Filters," SIGMOD 2003 · Kirsch, Mitzenmacher, "Less Hashing,
Same Performance," ESA 2006 / RSA 33(2), 2008 · Bonomi et al., "An Improved
Construction for Counting Bloom Filters," ESA 2006 · Putze, Sanders, Singler,
"Cache-, Hash- and Space-Efficient Bloom Filters," WEA 2007 / JEA 14, 2009 ·
Almeida, Baquero, Preguiça, Hutchison, "Scalable Bloom Filters," IPL 101(6),
2007 · Swamidass, Baldi, JCIM 47(3), 2007 (cardinality from popcount) · Bose et
al., IPL 108(4), 2008 and Christensen, Roginsky, Jimeno, IPL 110(21), 2010 (the
exact FP analysis) · Bender et al., "Don't Thrash: How to Cache Your Hash on
Flash," VLDB 5(11), 2012 · Fan, Andersen, Kaminsky, Mitzenmacher, "Cuckoo
Filter," CoNEXT 2014 · Maggs, Sitaraman, ACM CCR 45(3), 2015 (Akamai one-hit
wonders) · Naor, Yogev, "Bloom Filters in Adversarial Environments," CRYPTO 2015
· Pandey, Bender, Johnson, Patro, "A General-Purpose Counting Filter," SIGMOD
2017 · Dayan, Athanassoulis, Idreos, "Monkey," SIGMOD 2017 · Breslow, Jayasena,
"Morton Filters," VLDB 11(9), 2018 · Graf, Lemire, "Xor Filters," JEA 25, 2020 ·
Pandey et al., "Vector Quotient Filters," SIGMOD 2021 · Dillinger, Walzer,
"Ribbon Filter," arXiv 2103.02515, 2021 · Dillinger, Hübschle-Schneider,
Sanders, Walzer, "Fast Succinct Retrieval and Approximate Membership Using
Ribbon" (BuRR), SEA 2022 · Graf, Lemire, "Binary Fuse Filters," arXiv
2201.01174 / JEA, 2022 · "ε-Cost Sharding," arXiv 2503.18397, 2025 · "Smaller
and More Flexible Cuckoo Filters," arXiv 2505.05847, 2025.

**Specifications.** Apache Parquet `BloomFilter.md` (SBBF: 256-bit blocks, k=8,
XXH64) · Bitcoin BIP-37 (deprecated), BIP-157/158 (Golomb-Rice compact block
filters) · EIP-7668 (stagnant), EIP-7745 · Google Safe Browsing v4 Update API
and v5 (Real-Time / Local Lists / No-Storage modes) · RFC 9458 (Oblivious HTTP).

**Implementations and deployments** (versions as of September 2026). RocksDB
10.x — `NewBloomFilterPolicy`, `NewRibbonFilterPolicy`, partitioned filters,
`optimize_filters_for_hits`; RocksDB blog, "Ribbon Filter," Dec 2021 · Cassandra
5.0.6 — `bloom_filter_fp_chance`, `nodetool tablestats` · Meta CacheLib
Navy/BigHash — ~2 GB RAM per 1 TB, RejectFirst/RejectRandom · Mozilla CRLite /
"clubcard" — partitioned two-level ribbon cascade, default from Firefox 137
(2025); Mozilla Hacks, Aug 2025 · Redis Open Source 8.0 — `BF.*`, `CF.*`,
`CMS.*`, `TOPK.*`, `TDIGEST.*` · Guava 33.7.1 (`BloomFilter`,
`LockFreeBitArray`) · Apache Commons Collections 4.6.0 (`Shape`,
`CountingBloomFilter`, `LayeredBloomFilter`) · FastFilter `fastfilter_java`,
`jfusebin` (Java FFM) · Apache StormCrawler 3.x, Apache Nutch · Caffeine —
Window-TinyLFU over a 4-bit count-min sketch.
