# Hashing Theory and Universal Families

> **Where this sits.** First document in **Advanced-Algorithms → Part 1
> (Probabilistic and Streaming)**. Everything downstream — Bloom filters,
> Count-Min sketches, HyperLogLog, MinHash/LSH, consistent hashing rings —
> is a thin layer of arithmetic wrapped around a single assumption: *the
> hash function behaves like a random oracle*. This document makes that
> assumption precise, quantifies exactly how much randomness each
> structure actually needs, and shows what breaks when the assumption
> fails — quietly in a benchmark, loudly at 3 a.m.
>
> **Punchline:** a hash table is `O(1)` *in expectation over the
> randomness of the hash function*, not over the randomness of your data.
> If the attacker picks the keys and you picked the function, the
> expectation belongs to them.

---

## 1. The felt problem: the `O(1)` that wasn't

Here is a class you have written, or reviewed, a hundred times.

```java
public final class OrderKey {
    private final String venue;     // "XLON", "XNYS", ...
    private final String symbol;    // "VOD.L", ...
    private final int    tradeDate; // yyyymmdd

    @Override public boolean equals(Object o) { /* all 3 fields */ }

    @Override public int hashCode() {
        return venue.length() + symbol.length() + tradeDate;
    }
}
```

Someone wrote that `hashCode` in a hurry. It compiles. It satisfies the
contract — equal objects *do* produce equal hash codes. Every unit test
passes. The `HashMap<OrderKey, Position>` behind your position-keeping
service works fine with the 40 keys in the integration fixture.

In production the map holds 200,000 keys. `venue.length()` ∈ {4}.
`symbol.length()` ∈ {3…12}. `tradeDate` is one of ~250 values in a
trading year. So the whole 200,000-key set lands in roughly **2,500
distinct hash codes**, and after the map's power-of-two masking, in far
fewer buckets than that. Median bucket depth is ~80. Your `O(1)` lookup
is an 80-element scan with a pointer chase and a cache miss per step.

The failure has three separate faces, and it matters that you can tell
them apart:

```
 ┌───────────────────────────────────────────────────────┐
 │ FACE 1 — SLOW, NOT WRONG                              │
 │   Every answer is correct. Only the latency histogram │
 │   changed. p50 fine, p999 catastrophic. No exception, │
 │   no error rate, no alert fires.                      │
 ├───────────────────────────────────────────────────────┤
 │ FACE 2 — LOAD-DEPENDENT                               │
 │   Cost per lookup grows with map size, so the         │
 │   regression appears months after the deploy that     │
 │   caused it, on the day the dataset crossed a         │
 │   threshold. Git bisect finds nothing.                │
 ├───────────────────────────────────────────────────────┤
 │ FACE 3 — ATTACKER-CONTROLLABLE                        │
 │   If any of those keys comes from a request body,     │
 │   the same effect is a remote DoS primitive. The      │
 │   attacker does not need a bug; they need your hash   │
 │   function, which is public.                          │
 └───────────────────────────────────────────────────────┘
```

Face 3 is the one that turns a code-review nit into a CVE. It is the
subject of section 12.

> **Key idea.** "Hash function" is not one requirement. It is at least
> five, and different call sites need different subsets. Confusing them
> is how you end up with SHA-256 on a hot path that needed 3 nanoseconds,
> and `String.hashCode()` on a path that needed a keyed PRF.

> **Java dev note.** The JDK's own defence against this — turning a long
> bucket chain into a red-black tree — is real but conditional, and the
> condition is one almost nobody knows about. Section 13 measures it: on
> the same machine, 32,000 keys with a constant `hashCode` cost **20 ns**
> per `get` when the keys are well-hashed, **144 ns** when they all
> collide but implement `Comparable`, and **396,804 ns** when they all
> collide and do not. That last number is not a typo — it is a 20,000×
> penalty for a missing interface.

---

## 2. The idea in one picture

A hash table lookup is three transformations, and each one can fail
independently. Most engineers conflate them, which is why "my hash is
fine, I use `String.hashCode()`" is such a common wrong answer.

```
   KEY (arbitrary bytes / object graph)
        │
        │  ① HASH FUNCTION  h : U → {0 … 2^w − 1}
        │     job: destroy structure, produce w bits that
        │     look uniform and independent
        ▼
   DIGEST (w bits, typically 32 / 64 / 128)
        │
        │  ② REDUCTION      r : digest → {0 … m − 1}
        │     job: land in a table of m slots
        │     mask (m = 2^k) | modulo prime | fastrange
        ▼
   BUCKET INDEX (0 … m−1)
        │
        │  ③ COLLISION RESOLUTION
        │     chaining | linear probe | Robin Hood |
        │     cuckoo | Swiss-table group scan
        ▼
   SLOT holding the entry (or a miss)
```

Three failure modes, three different fixes:

| Stage | Failure looks like | Fix |
|---|---|---|
| ① weak mixing | keys differing in one bit collide | better mixer |
| ② bad reduction | only low bits used; `m` shares factors with key stride | mask after mixing, or `fastrange` |
| ③ wrong strategy | clustering, tombstone rot, unbounded chain | Robin Hood / Swiss / cap |

The classic Java bug is a **stage ② failure caused by nothing at stage
①**: `HashMap` uses `(m − 1) & hash` with `m` a power of two, so *only
the low `log2(m)` bits of your hash code are ever read*. A hash function
with beautiful high bits and structured low bits is, for `HashMap`,
exactly as bad as no hash function. That is why the JDK inserts a
one-instruction repair between ① and ②:

```java
// java.util.HashMap
static final int hash(Object key) {
    int h;
    return (key == null) ? 0 : (h = key.hashCode()) ^ (h >>> 16);
}
```

**Read it as:** XOR the top 16 bits down onto the bottom 16, so that
high-order entropy from `hashCode()` survives the mask at stage ②.

It is a single xor-shift, and it is deliberately cheap rather than good.
Section 3 measures exactly how good it is (answer: barely).

---

## 3. What "good" means: five properties, measured

### 3.1 The five properties

| Property | Question it answers | Who needs it |
|---|---|---|
| Uniformity | are outputs spread evenly over the range? | every table |
| Avalanche | does 1 input bit flip ~half the output bits? | every table |
| Speed | ns per key, GB/s bulk | hot paths |
| Determinism | same bytes → same digest, forever, everywhere | persistence, sharding |
| Keyed / PRF | unpredictable without a secret key | untrusted input |

Notice that **collision resistance in the cryptographic sense is not on
this list.** A hash table does not need it. Content-addressed storage
does. Conflating the two costs you 100× in throughput or, in the other
direction, costs you a security incident.

### 3.2 Uniformity, stated properly

```
  For a fixed key set S and table size m, define
  the bucket loads:

     L_j = |{ x ∈ S : r(h(x)) = j }|,   j = 0 … m−1

  Ideal:  E[L_j] = n/m = α   for all j
  Test:   χ² = Σ_j (L_j − α)² / α       (m−1 dof)
```

**Read it as:** count how many keys land in each bucket; a good hash
gives every bucket the same expected count `α`, and the chi-square
statistic tells you whether the deviation you observed is bigger than
chance would explain.

- `L_j` — number of keys in bucket `j`
- `n` — number of keys, `m` — number of buckets
- `α` (alpha) — the **load factor** `n/m`; the single most important
  tuning number in this document
- `χ²` (chi-square) — sum of squared deviations, normalised by expected
  count; for a good hash it lands near `m − 1`, and a value several
  times larger is evidence of structure surviving the hash

Uniformity alone is *not enough*. A hash that maps key `k` to `k mod m`
is perfectly uniform on a uniformly random key set and catastrophic on
the key set `{0, m, 2m, 3m, …}` — which is exactly what auto-increment
IDs, timestamps and memory addresses look like. Real key sets are never
uniformly random; they are clustered, aligned and correlated. That is
what avalanche fixes.

### 3.3 Avalanche, and how to measure it in twenty lines

**Strict Avalanche Criterion (SAC)**, Webster and Tavares, 1985: for
every input bit `i` and output bit `j`, flipping input bit `i` should
flip output bit `j` with probability exactly `1/2`.

```
  For all i ∈ {0 … w_in−1}, j ∈ {0 … w_out−1}:

      Pr[ bit_j( h(x) ) ≠ bit_j( h(x ⊕ 2^i) ) ] = 1/2
                                   (x uniform)

  bias(i,j) = | Pr[...] − 0.5 |      want: ≤ ~0.005
```

**Read it as:** pick a random key, flip one bit of it, and ask how often
each output bit changes. In a perfect hash it is a coin flip for every
(input bit, output bit) pair. The bias is how far from a coin flip you
actually are.

- `x ⊕ 2^i` — the key `x` with bit `i` flipped (⊕ is XOR)
- `w_in`, `w_out` — input and output width in bits
- `bias(i,j)` — the deviation; a full avalanche matrix is `w_in × w_out`
  numbers and you report the worst one, not the average

This is directly runnable. Here is the measurement harness, cut down to
the load-bearing part:

```java
static void test(String name, LongUnaryOperator f, int trials) {
    int[][] flips = new int[32][32];
    Random r = new Random(12345);
    for (int t = 0; t < trials; t++) {
        long key = r.nextLong();
        long h0  = f.applyAsLong(key);
        for (int i = 0; i < 32; i++) {
            long d = h0 ^ f.applyAsLong(key ^ (1L << i));
            for (int j = 0; j < 32; j++)
                if (((d >>> j) & 1) != 0) flips[i][j]++;
        }
    }
    // report min / mean / max of flips[i][j] / trials
}
```

Run on 200,000 trials, JDK 21.0.12, aarch64 (Neoverse-N1). Every number
below is measured, not quoted:

| Mixer | mean flip p | min | max | worst bias |
|---|---|---|---|---|
| `identity32` | 0.0313 | 0.0000 | 1.0000 | 0.5000 |
| `h ^ (h>>>16)` (JDK) | 0.0469 | 0.0000 | 1.0000 | 0.5000 |
| `h * 0x9E3779B1` | 0.2705 | 0.0000 | 1.0000 | 0.5000 |
| murmur3 `fmix32` | **0.5000** | 0.4964 | 0.5032 | **0.0036** |
| `Long.toString(k).hashCode()` | 0.3648 | 0.0000 | 0.9096 | 0.5000 |

Read the table carefully, because it contains the whole lesson:

- **`identity32` mean is exactly 1/32.** Each input bit flips exactly one
  output bit. Zero diffusion. This is what `Integer.hashCode()` is.
- **The JDK's `h ^ (h>>>16)` gets you to 1.5/32.** It is not a mixer. It
  is a *salvage operation* that moves high entropy into the low bits so
  the mask at stage ② sees something. It was never meant to be avalanche.
- **A single golden-ratio multiply reaches 0.27 mean but worst bias
  0.5** — multiplication propagates carries upward only, so the lowest
  output bit still depends on the lowest input bit alone. This is why
  every real mixer alternates `multiply` with `xor-shift-right`: the
  multiply pushes entropy up, the shift-xor pushes it back down.
- **Only `fmix32` passes.** Worst-case bias 0.0036 across all 1,024
  (i, j) pairs. That is what a random oracle looks like from the outside.

```java
// murmur3 fmix32 — two multiplies, three shifts. This is the shape
// of every modern finalizer (splitmix64, xxHash avalanche,
// wyhash/rapidhash folds all look like this).
h ^= h >>> 16;  h *= 0x85ebca6b;
h ^= h >>> 13;  h *= 0xc2b2ae35;
h ^= h >>> 16;
```

```
  BIT DIFFUSION, one round at a time

  input      ........................X.......
             (one bit set, position 7)

  * odd K    ....XX.X..XXX.X.XXX.XX.XX.......
             carries propagate UP only; bits 0-6 untouched

  ^ h>>>13   ....XX.X..XXX.XXXXXXXXXXXXXXXXX.
             high entropy folded back DOWN

  * odd K    XXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXX
  ^ h>>>16   XXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXX
             every output bit now depends on the input bit
```

> **Java dev note.** `Objects.hash(a, b, c)` builds `31*(31*(31*1 +
> a) + b) + c`. Multiplying by 31 is a shift-and-subtract — one weak
> diffusion step per field, with **no finalizer at all**. It is fine when
> your fields are already high-entropy strings, and it is exactly the
> `h * K` row of the table above (worst bias 0.5) when your fields are
> small integers. It also allocates a varargs `Object[]` on every call,
> which shows up in allocation profiles of hot equality-heavy code. For
> a value type used as a map key at scale, hand-write the combine and
> add a finalizer:
>
> ```java
> @Override public int hashCode() {
>     int h = venue.hashCode();
>     h = h * 31 + symbol.hashCode();
>     h = h * 31 + tradeDate;
>     h ^= h >>> 16; h *= 0x85ebca6b;   // fmix32
>     h ^= h >>> 13; h *= 0xc2b2ae35;
>     return h ^ (h >>> 16);
> }
> ```

### 3.4 Speed: measured, on real silicon

Bulk throughput, 1 MiB buffer, JDK 21.0.12 on an Ampere Neoverse-N1
(aarch64, hardware `sha1`/`sha2`/`crc32` instructions present), single
core, warmed. Measured September 2026:

| Algorithm | GB/s | Notes |
|---|---|---|
| CRC32C (`java.util.zip.CRC32C`) | 22.59 | HW instruction; **not** a hash |
| Java scalar 8B/round mixer | 2.57 | pure Java; C SIMD is ~10× |
| SHA-256 (`MessageDigest`) | 1.70 | HW `sha2` extension |
| SHA-1 | 1.68 | HW `sha1`; broken, do not use |
| MD5 | 0.60 | software only, no HW path |
| FNV-1a, byte at a time | 0.56 | one multiply per **byte** |

Three things fall out of this table:

1. **Byte-at-a-time hashing is a 40× tax.** FNV-1a is 0.56 GB/s because
   it does one multiply per byte and cannot be vectorised. Every modern
   fast hash consumes 8, 16 or 64 bytes per round.
2. **Hardware CRC32C is faster than everything**, and is still the wrong
   choice for a hash table: CRC is linear over GF(2), so
   `crc(a ⊕ b) = crc(a) ⊕ crc(b) ⊕ crc(0)`, and an attacker can
   construct collisions with algebra, no search. Use it for what it is:
   an error-detecting checksum.
3. **On a CPU with SHA extensions, "crypto is 100× slower" is false.**
   It is roughly 4× slower than a good scalar hash here and ~10–20×
   slower than a SIMD non-crypto hash. That is still decisive on a
   per-key hot path (you are hashing 16 bytes, not 1 MiB, and the
   fixed cost dominates) but it is not decisive for a 4 KiB blob.

> **Java dev note.** `MessageDigest.getInstance("SHA-256")` in HotSpot
> routes to an intrinsic that uses `sha2` instructions on aarch64 and
> SHA-NI on x86 when available. Verify with
> `-XX:+PrintIntrinsics | grep sha` or check `-XX:+UseSHA256Intrinsics`
> is on. If you are seeing 0.2 GB/s from SHA-256 on a modern server, you
> are almost certainly running the pure-Java fallback inside a container
> whose CPU feature flags were masked.

---

## 4. Cryptographic versus non-cryptographic: a property lattice

"Cryptographic hash" is not a speed grade. It is a set of *adversarial*
guarantees, and they nest:

```
   ┌──────────────────────────────────────────────────┐
   │ 4. PRF / keyed unpredictability                  │
   │    without key k, h_k(x) is indistinguishable    │
   │    from random even given many (x, h_k(x))       │
   │    → SipHash, HMAC, KMAC, BLAKE3 keyed mode      │
   ├──────────────────────────────────────────────────┤
   │ 3. Collision resistance                          │
   │    infeasible to find ANY x ≠ y with h(x)=h(y)   │
   │    cost ≈ 2^(w/2)  ← birthday, section 6         │
   ├──────────────────────────────────────────────────┤
   │ 2. Second-preimage resistance                    │
   │    given x, infeasible to find y ≠ x, h(y)=h(x)  │
   │    cost ≈ 2^w                                    │
   ├──────────────────────────────────────────────────┤
   │ 1. Preimage resistance                           │
   │    given d, infeasible to find x with h(x)=d     │
   │    cost ≈ 2^w                                    │
   ├──────────────────────────────────────────────────┤
   │ 0. Uniformity + avalanche  ← xxHash, rapidhash   │
   │    NO adversarial guarantee whatsoever           │
   └──────────────────────────────────────────────────┘
```

Level 0 is a *statistical* property against nature. Levels 1–4 are
*computational* properties against an adversary with a budget. xxHash
and rapidhash are level 0 only, and their authors say so plainly.

### 4.1 Which level does each job actually need?

| Job | Level needed | Sensible 2026 choice |
|---|---|---|
| `HashMap` on internal keys | 0 | `hashCode` + fmix |
| `HashMap` on request-derived keys | 4 | SipHash-1-3, or cap+treeify |
| Bloom / Count-Min / HLL, internal | 0 | xxHash XXH3 |
| Bloom / HLL on user input | 4 | keyed XXH3 or SipHash |
| Sharding / consistent hashing | 0 + stable | xxHash64, murmur3_128 |
| Cache key from a big blob | 3 | BLAKE3, SHA-256 |
| Content addressing / dedup | 3 | SHA-256, BLAKE3 |
| Git-style object ID | 3 | SHA-256 |
| Password storage | none of these | Argon2id / scrypt |
| Message authentication | 4 | HMAC-SHA-256, KMAC |
| Wire checksum | error detection | CRC32C |

Two rows deserve elaboration.

**Content addressing needs level 3, and 128 bits is the floor.** If two
distinct blobs share a digest in a content-addressed store, one silently
overwrites the other and you have data loss with no error. Section 6
computes the actual probabilities. The historically important instance:
Git used SHA-1, SHAttered (Stevens, Bursztein, Karpman, Albertini,
Markov, February 2017) produced a real SHA-1 collision at ~2^63.1 work,
and "SHA-1 is a Shambles" (Leurent and Peyrin, January 2020) produced a
*chosen-prefix* collision at ~2^63.4 for about USD 45,000 of rented GPU
time. NIST set 31 December 2030 as the SHA-1 end date (announced
December 2022). Git removed the "experimental" label from its SHA-256
object format in 2.42.0, and Git 3.0 — targeted for late 2026 — is
slated to make SHA-256 the default for new repositories; **as of
September 2026 the blocker is host-side, GitHub still does not serve
SHA-256 repositories.**

**Password storage needs none of the above.** A password hash must be
*deliberately slow and memory-hard*. Using SHA-256 for passwords is a
category error in the opposite direction from using SipHash for
content addressing.

> **Java dev note.** `String.hashCode()` is specified in the `String`
> javadoc — `s[0]·31^(n-1) + s[1]·31^(n-2) + … + s[n-1]` — which means
> it is a *compatibility constant*, frozen forever, and therefore
> trivially invertible. `"Aa"` and `"BB"` both hash to **2112**;
> concatenation preserves it, so `"AaAa"`, `"AaBB"`, `"BBAa"`, `"BBBB"`
> all hash to **2031744**. Two characters of alphabet gives you `2^k`
> colliding strings of length `2k` for free. Verified on JDK 21:
>
> ```
> "Aa".hashCode()   = 2112     "BB".hashCode()   = 2112
> "AaAa".hashCode() = 2031744  "BBBB".hashCode() = 2031744
> ```
>
> This is not a bug; the spec forbids fixing it. It is a constraint you
> design around.

### 4.2 The counterintuitive part: a *bad* hash can beat a *good* one

Here is a measurement that surprises most people. One million keys, two
key shapes, `String.hashCode()` for both, counting exact 32-bit
collisions:

| Key set (n = 1,000,000) | collisions | birthday prediction |
|---|---|---|
| `"user-" + i`, i = 0…10^6 | **0** | 116 |
| UUID strings | 122 | 116 |

`String.hashCode()` over `"user-0" … "user-999999"` produces **zero**
collisions — better than a perfect random oracle, which would produce
~116. Why? Because the polynomial `Σ s[i]·31^(n-1-i)` is *injective* on
short decimal suffixes: distinct small integers give distinct
polynomials, and nothing wraps. The structure that makes the function
weak against an adversary makes it perfect on structured input.

> **Key idea.** Hash quality is not a property of the function. It is a
> property of the *(function, key distribution)* pair. There is no such
> thing as a hash that is good on all inputs — for any fixed `h`, some
> key set collides maximally. The only way to get a guarantee that holds
> for *every* key set is to make the function itself random. That is
> what universal hashing is.

---

## 5. Universal and k-wise independent families

### 5.1 The move: randomise the function, not the data

Classical analysis of hash tables assumes "the keys are random." That
assumption is false in every real system and *adversarially* false in
any system exposed to the internet. Carter and Wegman's 1979 paper
(*Universal Classes of Hash Functions*, JCSS 18(2)) makes the opposite
move, and it is one of the great ideas in algorithms:

```
   INSTEAD OF                      DO THIS
   ──────────                      ───────
   fix h, assume S random          fix S (worst case!), pick h at
                                   random from a family H
   E over key distribution         E over the SEED
   attacker wins by choosing S     attacker cannot choose S, because
                                   they do not know the seed
```

**Read it as:** stop hoping your data is nice; instead flip coins to
choose which hash function you use, and prove a bound that holds for
*every possible* input set, averaged over your coin flips.

This is exactly the randomised-quicksort trick (random pivot beats
"assume the array is shuffled"), and exactly what a per-process random
seed does in Python, Rust and Redis.

### 5.2 Universal

```
  H is UNIVERSAL if, for all x ≠ y in the universe U:

      Pr    [ h(x) = h(y) ]  ≤  1/m
     h←H

  H is c-ALMOST-UNIVERSAL if the bound is c/m.
```

**Read it as:** for any two distinct keys you name in advance, the
chance that a randomly chosen member of the family maps them to the same
bucket is no worse than if the bucket were picked by a fair `m`-sided
die.

- `H` — a *family* (set) of functions `U → {0…m−1}`
- `h ← H` — draw `h` uniformly at random from `H`; done once, at
  table construction or process start
- `m` — number of buckets
- `c` — a small slack constant; 2-almost-universal is what most fast
  practical constructions actually achieve, and it costs nothing

Universality alone already gives you the headline result: with chaining,
the expected number of keys colliding with any fixed query key is
`(n−1)/m ≤ α`, so **expected lookup cost is `1 + α` for every input
set**. No distributional assumption anywhere.

### 5.3 k-wise independent (a.k.a. strongly k-universal)

```
  H is k-WISE INDEPENDENT if, for any k distinct keys
  x_1 … x_k and any k values v_1 … v_k in {0…m−1}:

      Pr [ h(x_1)=v_1 ∧ … ∧ h(x_k)=v_k ]  =  1/m^k
     h←H
```

**Read it as:** look at the hash values of any `k` keys at once — they
are jointly uniform and mutually independent, exactly as if `k`
independent dice had been rolled. Nothing you learn from `k−1` of them
tells you anything about the `k`-th.

- `∧` — logical AND
- `k` — the *independence level*; `k = 2` is called **strongly
  universal** or **pairwise independent**, and implies universal

Higher `k` is strictly stronger and strictly more expensive. The whole
practical art is knowing the smallest `k` your algorithm actually needs.

### 5.4 Four constructions worth knowing

**(a) Multiply-shift** (Dietzfelbinger, Hagerup, Katajainen, Penttonen,
1997) — the fastest universal family in existence, two instructions:

```
  h_a(x) = ( a · x  mod 2^w ) >> (w − M)      m = 2^M

  a: odd, drawn uniformly from [1, 2^w)
```

**Read it as:** multiply the key by a random odd number, let it
overflow, and keep the **top** `M` bits.

- `w` — machine word width (64)
- `M` — `log2(m)`; keeping the *top* bits is essential, because
  multiplication mixes upward
- This family is 2-almost-universal: collision probability ≤ 2/m

**(b) Multiply-add-shift** (Dietzfelbinger, 1996) — 2-wise independent:

```
  h_{a,b}(x) = ( (a·x + b) mod 2^(2w) ) >> (2w − M)
```

**Read it as:** same trick with a random additive offset and double-width
arithmetic; the offset is what upgrades "universal" to "pairwise
independent".

**(c) Polynomial mod a prime** — the general k-wise construction:

```
  h(x) = ( ( Σ_{i=0..k-1} a_i · x^i )  mod p )  mod m

  p prime, p > |U|;  a_0 … a_{k-1} uniform in [0, p)
```

**Read it as:** evaluate a random degree-`(k−1)` polynomial at the key,
modulo a big prime, then fold into the table. A degree-`(k−1)`
polynomial is pinned down by exactly `k` points, which is precisely why
this gives `k`-wise independence and not more.

Cost: `k` multiply-mod operations per hash. With Mersenne primes like
`p = 2^61 − 1` the mod is a shift-and-add, and this is genuinely fast —
it is what serious sketch implementations use.

**(d) Tabulation hashing** — the practitioner's favourite, because it is
table lookups instead of multiplies:

```
   key (64 bits) split into 8 bytes
   ┌────┬────┬────┬────┬────┬────┬────┬────┐
   │ c0 │ c1 │ c2 │ c3 │ c4 │ c5 │ c6 │ c7 │
   └─┬──┴─┬──┴─┬──┴─┬──┴─┬──┴─┬──┴─┬──┴─┬──┘
     │    │    │    │    │    │    │    │
     ▼    ▼    ▼    ▼    ▼    ▼    ▼    ▼
   T0[] T1[] T2[] T3[] T4[] T5[] T6[] T7[]
   each: 256 random 64-bit words  (2 KiB each,
                                   16 KiB total → L1)
     │    │    │    │    │    │    │    │
     └────┴────┴─── XOR all eight ──┴────┴──┘
                      │
                      ▼
                 h(x), 64 bits
```

```
  h(x) = T0[c0] ⊕ T1[c1] ⊕ … ⊕ T7[c7]
```

**Read it as:** chop the key into bytes, look each byte up in its own
table of random words, and XOR the results.

- `T_i` — table `i`, 256 uniformly random 64-bit values, filled once
  at startup from a real RNG
- `⊕` — XOR

Simple tabulation is **3-wise independent** and no more. Its importance
is a much deeper result: Pătraşcu and Thorup, *The Power of Simple
Tabulation Hashing* (JACM 59(3), 2012), proved that despite being only
3-independent it delivers the *strong* guarantees of full randomness for
linear probing, cuckoo hashing, min-wise independence and Chernoff-style
concentration. It is the standard counterexample to "independence level
is the whole story."

### 5.5 Exactly how much independence does each structure need?

This is the table to memorise. `n` = number of items.

| Structure | Independence needed | Source |
|---|---|---|
| Chaining, expected `1+α` | universal (2-almost) | Carter–Wegman 1979 |
| Count-Min sketch | 2-wise | Cormode–Muthukrishnan 2005 |
| Count sketch / AMS `F_2` | 4-wise | Alon–Matias–Szegedy 1996 |
| Linear probing, `O(1)` exp. | **5-wise** | Pagh–Pagh–Ružić 2007 |
| Cuckoo hashing | `O(log n)`-wise, or simple tabulation | Pagh–Rodler 2004; P–T 2012 |
| Bloom filter, textbook bound | "fully random" | Bloom 1970 |

Two of these rows carry real engineering weight.

**Linear probing needs exactly 5, and 4 is not enough.** Pagh, Pagh and
Ružić proved 5-wise independence suffices for expected constant time on
*any* input. Pătraşcu and Thorup (*On the k-Independence Required by
Linear Probing and Minwise Independence*, ICALP 2010) then built an
explicit 4-wise independent family under which linear probing takes
**expected Θ(log n)** per operation. The gap between 4 and 5 is the gap
between a hash table and a linked list. This is the sharpest known
example of "the theory constant actually matters."

**Count-Min needs only 2-wise**, which is why sketches are cheap: a
two-instruction multiply-shift is genuinely sufficient for the proof,
and you do not need to hand-wave. When you get to the Count-Min document
in this part, that is the guarantee you are leaning on.

### 5.6 So why does production use xxHash, which is none of these?

Because the two worlds optimise different quantifiers, and both are
right:

```
  THEORY                          PRACTICE
  ──────                          ────────
  "for EVERY key set S,           "for the key sets I actually
   in expectation over the         see, this fixed function
   seed, cost ≤ B"                 empirically behaves like a
                                   random oracle"
  guarantee: worst case           guarantee: none, but SMHasher3
  cost: 2–8 ops + seed state      passes, and the constant is 1
```

The honest reconciliation is four points:

1. **Modern non-crypto hashes are empirically indistinguishable from
   random oracles on non-adversarial input.** SMHasher3 runs avalanche,
   differential, bit-independence, sparse-key and collision tests;
   xxHash's XXH3 and rapidhash pass all of them. Passing is not a proof,
   but the failure mode it excludes is exactly the one k-independence
   was invented to exclude.
2. **The provable families are not always cheap enough.** Polynomial
   hashing with `k = 5` is five multiply-mods *per key*. In a `GROUP BY`
   over a billion rows that is the whole query budget.
3. **The consequence of a bad draw is usually latency, not
   incorrectness.** A cuckoo table that fails to place an item rebuilds
   with a fresh seed. A linear-probe table that clusters is slow. Both
   are recoverable; a wrong Count-Min estimate is not, which is exactly
   why the sketch side of the ledger is more disciplined about it.
4. **When the input *is* adversarial, practice does not use weaker
   functions.** It switches to a keyed PRF — SipHash — and eats the
   cost. That is section 12.

> **Key idea.** Use provable families where the *output is an answer*
> (sketches, estimators, filters with quoted error bounds). Use fast
> empirical hashes where the output is only an *index* and a bad draw
> costs time you can measure. Use a keyed PRF wherever an attacker
> chooses keys.

> **Java dev note.** `com.google.common.hash.Hashing.goodFastHash(int)`
> is Guava's admission of exactly this. Its javadoc says the function
> "uses a new random seed each time the `Hashing` class is loaded" and
> must not be used if hash codes escape the process. That is a universal
> family in the Carter–Wegman sense — a *family* with a per-JVM draw —
> hiding inside a utility method. Its sibling `murmur3_128(int seed)` is
> the *stable* one you use for sharding, precisely because it does not
> re-seed. Picking the wrong one is how a rolling deploy turns a
> consistent-hash ring into a full cache flush.

---

## 6. Collision probability and the birthday bound

### 6.1 The derivation, in four lines

Throw `n` keys into `m` equally likely slots, independently.

```
  P(all distinct) = Π (1 − i/m)          i = 0 … n−1

  use 1 − t ≤ exp(−t):

  P(all distinct) ≤ exp( − Σ i/m )
                  = exp( − n(n−1) / (2m) )

  P(≥ 1 collision) ≈ 1 − exp( − n² / (2m) )
```

**Read it as:** the `i`-th key avoids all `i` already-placed keys with
probability `1 − i/m`; multiply those, approximate each factor by an
exponential, and the sum in the exponent telescopes into `n²/(2m)`.

- `Π` — product over `i`
- `exp(−t)` — `e` to the power `−t`
- the `n²` is the whole story: collisions scale with *pairs* of keys,
  not keys

The expected **count** of colliding pairs is cleaner still, and it needs
no independence beyond pairwise — which is exactly why 2-wise
independence is enough for so much:

```
  E[ collisions ] = C(n,2) / m = n(n−1) / (2m) ≈ n² / (2m)
```

**Read it as:** there are `n(n−1)/2` pairs of keys, each collides with
probability `1/m`, and expectation is linear so you just add them up.

Solving for the 50% point and the "one expected collision" point:

```
  P = 1/2   at   n ≈ 1.1774 · √m        (≈ √(2 ln 2 · m))
  E[C] = 1  at   n ≈ √(2m)
```

**Read it as:** collisions become likely once the number of keys reaches
roughly the *square root* of the number of possible digests. A 64-bit
hash gives you about 2^32 keys of headroom, not 2^64.

### 6.2 The table you should be able to reconstruct

| Digest bits | m = 2^b | 50% collision at n | E[C]=1 at n |
|---|---|---|---|
| 32 | 4.29 × 10^9 | 77,163 | 92,682 |
| 48 | 2.81 × 10^14 | 1.98 × 10^7 | 2.37 × 10^7 |
| 64 | 1.84 × 10^19 | 5.06 × 10^9 | 6.07 × 10^9 |
| 128 | 3.40 × 10^38 | 2.17 × 10^19 | 2.61 × 10^19 |
| 256 | 1.16 × 10^77 | 4.01 × 10^38 | 4.81 × 10^38 |

Engineering readings, in order of how often they bite:

- **32 bits is dead for identity.** 77 thousand items and it is a coin
  flip. Any system that uses a 32-bit hash as a *key* — dedup, cache
  identity, "have I seen this event" — is broken above ~10^5 items. This
  includes every `Set<Integer>` of `hashCode()` values you have ever
  seen used as a "seen set".
- **64 bits is right for table indices and sketch positions**, where a
  collision costs a comparison, and wrong for identity above ~10^9.
- **128 bits is the practical floor for content addressing.** At 10^12
  objects the collision probability is about 1.5 × 10^-15 — below the
  probability of an undetected disk error, which is the correct
  benchmark for "is this risk real."
- **The `√` is why cryptographic collision resistance costs `2^(w/2)`,
  not `2^w`.** SHA-1's 160 bits give only 80 bits of collision
  resistance in theory, and cryptanalysis dragged the real number down
  to ~2^63, which is a weekend of GPU rental.

### 6.3 Verify it yourself — measured, not quoted

Hash `n` random 64-bit values with a splitmix64 finalizer, truncate to
`b` bits, count duplicates. JDK 21, single run, seed 42:

| n | bits | observed collisions | predicted `n²/2m` |
|---|---|---|---|
| 1,000 | 32 | 0 | 0.00 |
| 10,000 | 32 | 0 | 0.01 |
| 100,000 | 32 | 1 | 1.16 |
| 1,000,000 | 32 | **114** | **116.42** |
| 1,000,000 | 40 | 1 | 0.45 |

114 observed against 116.42 predicted, from a formula with two
approximations in it. This is what "behaves like a random oracle" means
operationally, and it is a five-minute experiment you should run against
*your* hash and *your* keys before trusting either.

### 6.4 Two different collision questions — do not confuse them

```
   DIGEST COLLISION            BUCKET COLLISION
   ────────────────            ────────────────
   h(x) == h(y), full w bits   r(h(x)) == r(h(y)), m slots
   m = 2^64 or 2^128           m = table size, e.g. 2^14
   rare; a real problem when   COMMON BY DESIGN; the whole
   the digest IS the identity  point of load factor α
   fix: more bits              fix: collision resolution
```

A `HashMap` with 16,384 buckets and 12,000 entries has ~4,400 bucket
collisions *by design* and that is healthy. If someone reports "our hash
has collisions" the first question is always: which kind?

### 6.5 Bucket occupancy: the Poisson model

With `n` keys in `m` buckets and a good hash, each bucket's load is
Binomial(n, 1/m) ≈ Poisson(α):

```
  P(bucket holds exactly j keys) = e^(−λ) · λ^j / j!    λ = α

  P(max load ≥ j) ≤ m · e^(−λ) · λ^j / j!
```

**Read it as:** bucket loads follow the Poisson distribution with mean
equal to the load factor; the chance that *some* bucket is deep is the
per-bucket chance multiplied by the number of buckets (a union bound).

- `λ` (lambda) — the Poisson mean, here equal to `α`
- `j!` — factorial
- The tail dies *faster than exponentially* in `j` because of the `j!` —
  this is why long chains are astronomically unlikely under a good hash
  and why observing one is such a strong signal that your hash is bad.

The JDK's `HashMap` source contains this exact calculation as a comment,
with `λ = 0.5` (the average load across a doubling cycle when the
resize threshold is 0.75):

```
  λ = 0.5     P(bucket load = j)
  ───────     ──────────────────
  j = 0       0.60653066
  j = 1       0.30326533
  j = 2       0.07581633
  j = 3       0.01263606
  j = 4       0.00157952
  j = 5       0.00015795
  j = 6       0.00001316
  j = 7       0.00000094
  j = 8       0.00000006   ← TREEIFY_THRESHOLD
  more        less than 1 in ten million
```

**Read it as:** with a good `hashCode`, a bucket reaching 8 entries
happens about 6 times in 100 million. That is why the JDK picked 8 as
the threshold for converting a bucket to a tree: under a good hash it
essentially never fires, so its cost never matters; under a bad or
adversarial hash it fires immediately, which is the point.

> **Key idea.** Treeification is not a performance optimisation. It is a
> **security control** with a performance side effect, and 8 was chosen
> so that honest workloads never pay for it.

---

## 7. Load factor, chaining, and open addressing

### 7.1 The two layouts

```
  SEPARATE CHAINING                OPEN ADDRESSING
  ─────────────────                ───────────────
  table[]      heap nodes          table[] only
  ┌────┐                           ┌──────────────────┐
  │ ●──┼──→ [k1|v1|●]──→[k7|v7|∅]  │ 0 │ k3 │ v3 │    │
  ├────┤                           ├──────────────────┤
  │ ∅  │                           │ 1 │ k8 │ v8 │    │
  ├────┤                           ├──────────────────┤
  │ ●──┼──→ [k4|v4|∅]              │ 2 │    empty     │
  ├────┤                           ├──────────────────┤
  │ ●──┼──→ [k2|v2|●]──→[k9|v9|∅]  │ 3 │ k1 │ v1 │    │
  └────┘                           └──────────────────┘
  α can exceed 1                   α < 1 always
  1 cache miss per link            1 miss, then sequential
  16-32 B/entry overhead           0 B/entry overhead
  delete = unlink                  delete = tombstone or
                                   backward shift
```

The single fact that decides between them on 2026 hardware: **a DRAM
miss is ~80 ns, an L1 hit is ~1 ns, and a 64-byte cache line holds 8
pointers or 4 `(int,long)` pairs.** Chaining pays a likely miss per
link. Linear probing pays one miss and then walks a line the prefetcher
already fetched. A 3-probe linear scan can be *cheaper* than a 2-node
chain walk.

### 7.2 The probe-count formulas (Knuth, TAOCP vol. 3, §6.4)

Under the uniform-hashing idealisation:

```
  CHAINING
    unsuccessful search:  1 + α
    successful search:    1 + α/2

  LINEAR PROBING
    unsuccessful:  (1/2) · ( 1 + 1/(1−α)² )
    successful:    (1/2) · ( 1 + 1/(1−α)  )

  DOUBLE HASHING / uniform probing
    unsuccessful:  1/(1−α)
    successful:    (1/α) · ln( 1/(1−α) )
```

**Read it as:** with chaining the cost grows *linearly* with load. With
open addressing it grows like `1/(1−α)`, which is flat until it isn't,
then goes vertical as `α` approaches 1. Linear probing squares that term
for misses because failed probes cluster.

- `ln` — natural logarithm
- "unsuccessful" is the key you must not skip: **it is the cost of a
  miss**, and in a cache or a Bloom-style guard, misses are the common
  case

Plug in numbers — this is the table that should govern your capacity
planning:

| α | chain miss | linear miss | linear hit | double miss |
|---|---|---|---|---|
| 0.50 | 1.50 | 2.50 | 1.50 | 2.00 |
| 0.75 | 1.75 | **8.50** | 2.50 | 4.00 |
| 0.90 | 1.90 | **50.50** | 5.50 | 10.00 |
| 0.95 | 1.95 | **200.50** | 10.50 | 20.00 |
| 0.99 | 1.99 | 5000.50 | 50.50 | 100.00 |

**Reading the table:** the wall is at `α ≈ 0.85`. Below it, open
addressing is free. Above it, every extra percent of load doubles your
tail latency. This is why every serious implementation resizes somewhere
in 0.65–0.875 and none of them go to 0.95.

Real defaults, as of September 2026:

| Implementation | Strategy | Resize at α |
|---|---|---|
| `java.util.HashMap` | chaining + tree bins | 0.75 |
| Agrona `Int2IntHashMap` | linear probing | 0.65 |
| Abseil `flat_hash_map` | Swiss, SIMD groups | 0.875 |
| Rust `std` / hashbrown | Swiss, SIMD groups | 0.875 |
| Go `map` (swiss, 1.24+) | Swiss, 8-slot groups | 0.875 |

> **Java dev note.** `java.util.HashMap`'s 0.75 is a *chaining* load
> factor, so it is comparing against the `1 + α` column, not the
> `1/(1−α)²` column. Raising it to 0.9 costs you almost nothing in probe
> count — but it also does not buy you much memory, because the node
> objects dominate: on a 64-bit JVM with compressed oops, a
> `HashMap.Node` is 32 bytes (header 12 + hash 4 + 3 refs 12, padded)
> *plus* the boxed key and value, versus 0 bytes of per-entry overhead
> in Agrona's `Int2IntHashMap`. If you are storing primitives, the
> layout choice is worth 5–10× memory, and no load factor tweak will
> ever recover that. Agrona's default of 0.65 with linear probing is the
> right point for its purpose (Aeron's latency-critical paths); its
> mixer is `lowbias32` applied twice for `int` keys and the splitmix64
> finalizer for `long` keys — because with open addressing you *must*
> avalanche, since a clustered index is a cluster of probes.

### 7.3 Deletion: the part everyone gets wrong

Chaining deletes by unlinking. Open addressing cannot, because removing
a slot mid-probe-sequence breaks the chain for every key behind it.

```
  Insert A, B, C — all hash to slot 3

    3    4    5    6
  ┌────┬────┬────┬────┐
  │ A  │ B  │ C  │    │
  └────┴────┴────┴────┘

  Naive delete of B:

  ┌────┬────┬────┬────┐
  │ A  │    │ C  │    │      lookup(C) probes 3, then 4,
  └────┴────┴────┴────┘      finds empty → reports MISSING.
                             Silent data loss.

  Fix 1 — TOMBSTONE (mark, do not clear):

  ┌────┬────┬────┬────┐
  │ A  │ ✗  │ C  │    │      correct, but ✗ slots count
  └────┴────┴────┴────┘      toward probe length forever;
                             a delete-heavy table degrades
                             even at low live-load factor

  Fix 2 — BACKWARD SHIFT (Robin Hood, section 8):

  ┌────┬────┬────┬────┐
  │ A  │ C  │    │    │      pull later entries back while
  └────┴────┴────┴────┘      their displacement > 0.
                             No tombstones, ever.
```

**Tombstone rot** is a real production failure: a table used as a
sliding-window cache with equal insert and delete rates accumulates
tombstones until probe sequences are long, while the *live* load factor
looks healthy at 0.4 and your monitoring shows nothing wrong. The tell
is that a full rehash-in-place instantly fixes latency. Every mature
open-addressed implementation either uses backward-shift deletion or
counts tombstones against the resize threshold; check which one yours
does before you use it as a cache.

---

## 8. Robin Hood hashing: equalising the misery

### 8.1 The idea

In plain linear probing, insertion order decides fate: the first key to
claim a slot keeps it, and latecomers walk. Probe lengths become wildly
unequal — mean 2.5, worst case `Θ(log n)`. Robin Hood (Celis, Larson,
Munro, 1985) adds one rule:

> **Rule.** On insertion, if the entry you are trying to place has
> travelled *further* from its home slot than the entry currently
> occupying the slot, **swap them** and continue inserting the evicted
> one. Steal from the rich, give to the poor.

Define the **displacement** (or probe sequence length, DIB):

```
  dib(x) = ( slot(x) − home(x) )  mod m
```

**Read it as:** how many slots away from its ideal position an entry
currently sits. Zero means it is exactly where the hash put it.

- `home(x)` — `r(h(x))`, the slot the key wanted
- `slot(x)` — where it actually lives

### 8.2 A trace with tiny honest numbers

Table of 8 slots. Insert D, E, F, G with homes 5, 5, 6, 5.

```
  step 1: insert D (home 5)
    slot:   0   1   2   3   4   5   6   7
    key:    .   .   .   .   .   D   .   .
    dib:                        0

  step 2: insert E (home 5). Slot 5 holds D with dib 0.
          E's dib is 0 too — not greater, so move on.
          Slot 6 empty → place E, dib 1.
    key:    .   .   .   .   .   D   E   .
    dib:                        0   1

  step 3: insert F (home 6). Slot 6 holds E with dib 1.
          F's dib is 0 < 1 → F does NOT steal, moves on.
          Slot 7 empty → F lands, dib 1.
    key:    .   .   .   .   .   D   E   F
    dib:                        0   1   1

  step 4: insert G (home 5). dib 0 vs D's 0 → pass.
          slot 6: dib 1 vs E's 1 → pass.
          slot 7: dib 2 vs F's 1 → 2 > 1, SWAP.
          Now carrying F with dib 2, continue at slot 0.
          Slot 0 empty → F lands, dib 2.
    key:    F   .   .   .   .   D   E   G
    dib:    2                   0   1   1

  Variance of dib: {0,1,1,2}. Under plain linear probing
  the same insert order gives {0,1,1,2} as well here —
  the difference compounds at higher load, where plain
  probing produces a few very deep entries and Robin Hood
  produces many shallow ones.
```

### 8.3 What the swap actually buys

The **mean** probe count is unchanged — Robin Hood moves cost around, it
does not remove it. What changes is the **variance**, and that is where
tail latency lives.

| Metric, α constant < 1 | Linear probing | Robin Hood |
|---|---|---|
| Mean probes | same | same |
| **Max probe length** | `Θ(log n)` | `log₂ log n ± Θ(1)` |
| Deletion | tombstones | backward shift |
| Early exit on miss | no | **yes** |

The `log₂ log n` bound is Devroye, Morin and Viola, *On Worst-Case Robin
Hood Hashing* (SICOMP 2004): the longest probe sequence concentrates at
`log₂ log n ± Θ(1)` with probability tending to 1. Concretely, at
`n = 10^9`, `log₂ log₂ n ≈ log₂ 30 ≈ 4.9`. **Five probes, worst case,
for a billion keys.** That is an exponential improvement over `Θ(log n)`
and it is why Robin Hood is the default in latency-sensitive tables.

The second win is subtler and just as valuable:

```
  ROBIN HOOD INVARIANT: dib values along any probe
  sequence are NON-INCREASING as you move away.

  ⇒ MISS DETECTION IS EARLY. While probing for key q,
    if you reach a slot whose occupant has dib < your
    current dib, q cannot be in the table. Stop.

  Plain linear probing must scan to the next empty slot.
```

**Read it as:** because entries are sorted by displacement, you can
prove a key is absent long before finding an empty slot. Misses get the
same cost as hits.

Backward-shift deletion completes the picture: on delete, walk forward
shifting each entry back by one while its `dib > 0`, then clear. No
tombstones, no rot, and the table's steady state after a billion
insert/delete cycles is identical to a freshly built one.

Shipping examples: `ankerl::unordered_dense` (C++, robin-hood with
backward-shift deletion, the maintained successor to
`martinus/robin-hood-hashing`), Rust's `std::HashMap` from 1.12 to 1.35
(before the switch to hashbrown), and many in-house exchange/matching
engines. As of September 2026 the C++ benchmark picture is that
`ankerl::unordered_dense` sits in the same ballpark as
`absl::flat_hash_map` for insert and lookup while giving you dense
iteration for free.

---

## 9. Cuckoo hashing: worst-case O(1) lookups

### 9.1 The idea

Pagh and Rodler (2001/2004). Two hash functions, two candidate slots per
key, and an absolute rule:

> **Invariant.** Key `x` lives in `T1[h1(x)]` or `T2[h2(x)]`. Nowhere
> else. Ever.

Therefore **lookup is exactly two probes, worst case, always.** Not
expected — worst case. Delete is likewise `O(1)` and trivial: check two
slots, clear one. All the difficulty is pushed into insertion.

```
  INSERT x:
    if T1[h1(x)] empty → place, done.
    else evict the resident y, put x there,
         and re-insert y into ITS other slot.
    Repeat, alternating tables.
    If more than MAXLOOP evictions → rebuild with new
    hash functions (or push to a small stash).
```

```
  insert Z; h1(Z)=2, h2(Z)=5

   T1                      T2
  ┌───┬───┬───┬───┐       ┌───┬───┬───┬───┐
  │   │   │ Y │   │       │   │   │   │ W │
  └───┴───┴─┬─┴───┘       └───┴───┴───┴───┘
            │ Z kicks Y out of T1[2]
            ▼
       Y goes to T2[h2(Y)] = 3, which holds W
            │
            ▼
       W goes to T1[h1(W)] = 0, empty → DONE

   T1                      T2
  ┌───┬───┬───┬───┐       ┌───┬───┬───┬───┐
  │ W │   │ Z │   │       │   │   │   │ Y │
  └───┴───┴───┴───┘       └───┴───┴───┴───┘

  Cost: 3 writes. Expected O(1) amortised, but the
  eviction chain length has a heavy tail — and can
  cycle, which is what MAXLOOP catches.
```

### 9.2 The load-factor cliff, and how the good variants dodge it

Classic 2-function, 1-item-per-bucket cuckoo hashing has a **hard
threshold at α = 0.5**: above it, insertion fails with probability
approaching 1. That is a brutal memory cost and it is why textbook
cuckoo hashing is rarely shipped. The fix is more choices or fatter
buckets:

| Config (hashes, slots/bucket) | Max load α |
|---|---|
| (2, 1) — classic | 0.50 |
| (3, 1) | 0.918 |
| (4, 1) | 0.977 |
| (2, 2) | 0.897 |
| (2, 4) | **0.98** |

**(2, 4) is the sweet spot** and the reason cuckoo *filters* work: two
hash functions, four slots per bucket, 98% load, and each bucket is one
cache line so the four-way scan is free. This is the configuration from
Fan, Andersen, Kaminsky and Mitzenmacher's *Cuckoo Filter: Practically
Better Than Bloom* (CoNEXT 2014) — which is the next-but-one document in
this part.

**Independence requirement.** The original analysis needs
`O(log n)`-wise independence, which is expensive. Pătraşcu and Thorup
showed simple tabulation hashing suffices, with failure probability
`O(n^(−1/3))` rather than the `O(n^(−1))` of full randomness. In
practice you accept that and rebuild on failure.

### 9.3 Where it actually ships

- **MemC3** (Fan, Andersen, Kaminsky, NSDI 2013) — memcached with
  optimistic concurrent cuckoo hashing plus CLOCK eviction: **30% less
  memory** for small key-value pairs and **up to 3× the throughput** of
  stock memcached. The concurrency trick matters: readers use an
  optimistic version-counter scheme rather than locks, which works
  *because* lookups touch exactly two fixed locations.
- **Cuckoo filters** in Redis Open Source (`CF.ADD`, `CF.EXISTS`,
  `CF.DEL`) — the deletable alternative to `BF.*` Bloom filters.
- **Network dataplanes** — DPDK's `rte_hash` and the Cuckoo++ work
  (ANCS 2018) use it for flow tables, where the fixed two-probe bound is
  the entire point: a packet processing budget is measured in tens of
  nanoseconds and a variable-length probe is unacceptable.

### 9.4 Why it is *not* the default

ClickHouse's engineering write-up on its 30-plus hash table variants
puts it bluntly: cuckoo and hopscotch hashing "while good in theory, are
usually either hard to implement or slow due to additional memory
fetches." Two independent probes means **two cache misses** on a miss,
where linear probing has one. For a lookup-heavy analytical workload
that trade is a loss. Cuckoo wins when you need a *hard* bound
(dataplane), a *deletable* filter, or a *very high* load factor.

---

## 10. What actually ships in 2026: Swiss tables

Neither classic chaining nor classic probing is the state of the art.
The winner is Google's SwissTable design (open-sourced in Abseil, 2018),
which is open addressing plus a **separate control byte array** scanned
with SIMD.

```
  CONTROL ARRAY (1 byte per slot, groups of 16)

  ┌────┬────┬────┬────┬────┬────┬────┬────┐
  │0x81│0xFF│0x2A│0x80│0x2A│0xFE│0x13│... │
  └────┴────┴────┴────┴────┴────┴────┴────┘
     │    │              │
     │    │              └─ 0xFF = EMPTY (top bit 1)
     │    └──────────────── 0xFE = DELETED
     └───────────────────── 0x81: top bit 0 → FULL,
                            low 7 bits = h2 fingerprint

  SLOT ARRAY (the actual key/value pairs), parallel index

  LOOKUP(k):
    h  = hash(k);  h1 = h >> 7;  h2 = h & 0x7F
    g  = h1 mod (num_groups)
    load 16 control bytes of group g into one SIMD reg
    _mm_cmpeq_epi8 against broadcast(h2)  → 16-bit mask
    for each set bit: compare the real key (rare)
    if any control byte is EMPTY → key absent, stop
    else advance to next group (quadratic probing)
```

**Why it wins.** One 16-byte SIMD compare filters 16 candidate slots in
~2 instructions. The 7-bit fingerprint `h2` means a false positive on
the control-byte match happens with probability 1/128, so the expensive
full-key comparison runs essentially only on real hits. And because the
control array is 1 byte per slot, a group scan touches one cache line to
resolve 16 slots.

**Load factor 7/8 = 0.875.** Higher than any chaining table, because the
`1/(1−α)` penalty is paid in *SIMD group scans* (each covering 16 slots)
rather than in individual probes.

| System | Adopted Swiss | As of |
|---|---|---|
| Abseil `flat_hash_map` | 2018 | C++ |
| Rust `std::collections::HashMap` | 1.36.0 (2019) | hashbrown |
| Go `map` | Go 1.24 (Feb 2025) | runtime rewrite |
| `java.util.HashMap` | **no** | still chaining + trees |

> **Java dev note.** The JVM cannot easily adopt this, and the reason is
> instructive: a Swiss table wants keys and values stored *inline* in a
> flat array, but a `HashMap<K,V>` on the JVM stores references, so the
> "flat" array is an array of pointers and every key comparison is a
> pointer chase into a random heap location. The SIMD control scan saves
> you probes but you still pay the miss on the one real comparison.
> **Project Valhalla value objects are the unlock** — once `K` can be a
> flattenable value class, an array of `K` is genuinely contiguous and
> the Swiss design pays off on the JVM the same way it does in C++.
> Until then, if you need this today, you use a primitive-specialised
> library (Agrona, fastutil, Eclipse Collections, HPPC) that hand-rolls
> flat arrays of `int`/`long`, or you accept chaining. This is the
> single largest structural gap between `java.util.HashMap` and its
> C++/Rust/Go peers as of September 2026.

---

## 11. The 2026 hash function landscape

Numbers below are the published figures from each project's own
benchmarks (mid-2026), which are run on different machines — treat the
*ordering* as meaningful and the absolute values as indicative.

| Function | Out bits | Speed (large) | Keyed | Where it ships |
|---|---|---|---|---|
| rapidhash | 64/128 | 38 GB/s (5950X), 67 GB/s (M4 Max) | seed | Chromium, Rust `rapidhash` |
| XXH3 / XXH128 | 64/128 | 31.5 / 29.6 GB/s | secret | zstd, ClickHouse, RocksDB |
| wyhash (final4) | 64 | ~ XXH3 | seed | Zig, Go community libs |
| XXH64 | 64 | 19.4 GB/s | seed | LZ4, older formats |
| aHash | 64 | AES-NI bound | seed | Rust ecosystem |
| HighwayHash | 64/128/256 | SIMD, ~1 cpb | **key** | Google, JPEG XL |
| SipHash-1-3 | 64 | ~1 cpb | **key** | Rust `std` default |
| SipHash-2-4 | 64 | ~1.25–3 cpb | **key** | Python, Linux, OpenBSD |
| BLAKE3 | 256+ | ~1–3 GB/s/core | **key** | content addressing |
| SHA-256 | 256 | 1.70 GB/s (measured) | via HMAC | Git 3.0, TUF, signing |

Notes that matter more than the numbers:

- **xxHash v0.8.3 is the current release as of 2026**; XXH3 and XXH128
  have been format-stable since v0.8.0, which is what makes xxHash
  usable in *persisted* formats. Small-key velocity (133.1 for XXH3
  versus 71.0 for XXH64 in the project's own metric) is the number to
  look at for hash tables — you hash 16-byte keys, not megabytes.
- **rapidhash is the official successor to wyhash** (Nicoshev), the
  fastest function passing the full SMHasher and SMHasher3 batteries,
  vendored into Chromium's `third_party` and available as the Rust
  `rapidhash` crate (2.x). It uses the same 128-bit folded-multiply core
  idea as wyhash with better small-input handling.
- **SipHash's speed claim is about short inputs.** It is a *PRF*, not a
  stream hash: ~1.25 cycles/byte asymptotically but the useful figure is
  that hashing a 16-byte key costs tens of cycles, which is why it is
  affordable as a `HashMap` default in Rust. Do not benchmark it on
  1 MiB buffers and conclude it is slow — that is not the workload.
- **The round-count variants are a security/speed dial.** SipHash-2-4 is
  the conservative default; SipHash-1-3 (Rust) and SipHash-1-2 (Redis)
  trade proof margin for speed. Redis chose 1-2 explicitly because 2-4
  would have cost about 4% end-to-end.
- **CRC32C is not on this list.** It is a checksum. Its linearity makes
  it algebraically breakable, and its avalanche is poor for table
  indexing even without an adversary.

```
  CHOOSING, AS A DECISION TREE

  Does an attacker choose the keys?
    ├── YES → is the digest an identity/security claim?
    │          ├── YES → SHA-256 or BLAKE3
    │          └── NO  → SipHash-1-3 / keyed XXH3
    └── NO  → does the digest cross a process or a
              persistence boundary?
               ├── YES → stable, versioned:
               │         XXH3/XXH128 or murmur3_128
               └── NO  → fastest thing that passes
                         SMHasher3: rapidhash / XXH3
```

> **Java dev note.** The JVM has no XXH3 in the JDK. Practical options
> as of September 2026: `net.openhft:zero-allocation-hashing` (XXH3,
> XXH64, wyhash, on `byte[]`, `long[]`, `String`, off-heap addresses,
> genuinely zero-allocation), LZ4-Java's `XXHashFactory`, or Guava's
> `Hashing.murmur3_128()` when you need a stable digest and can accept
> murmur speeds. For hashing off-heap buffers, the
> `java.lang.foreign.MemorySegment` API (final since JDK 22) plus the
> Vector API (still incubating as of JDK 26) lets you write a
> respectable SIMD mixer in pure Java — but check the generated code
> before you believe the microbenchmark.

---

## 12. Hash flooding: turning O(1) into O(n²) from the internet

### 12.1 The attack, and its arithmetic

Every web framework parses untrusted key-value pairs into a hash map:
query parameters, form fields, HTTP headers, JSON object members, cookie
names. If the hash function is public and unkeyed, the attacker computes
a set of keys that all collide, and inserting them costs:

```
  cost = Σ (i)  for i = 0 … n−1  =  n(n−1)/2  ≈  n²/2
                      key comparisons
```

**Read it as:** the `i`-th colliding key must be compared against the
`i` keys already in that one bucket, so total work is quadratic in the
number of parameters — from a single request.

The economics are what make it lethal: `n = 100,000` colliding
parameters is ~2 MB of request body and ~5 × 10^9 comparisons — minutes
of CPU on one core, from one request, with no amplification needed.

This was disclosed for real at 28C3 (Klink and Wälde, December 2011) and
landed as a coordinated cross-ecosystem advisory (oCERT-2011-003) with
CVEs across PHP, Python, Ruby, ASP.NET, Java/Tomcat
(**CVE-2011-4858**), and Jetty. The 2012 follow-up, *Hash-flooding DoS
reloaded* (Aumasson, Bernstein, Boßlet), killed the obvious fix: they
showed **seed randomisation alone is not enough** for MurmurHash-family
functions, because collisions can be found that hold *regardless of the
seed*. This is precisely why SipHash exists.

### 12.2 The defence ladder

```
  ┌─ 4. KEYED PRF ────────────────────────────────────┐
  │    h_k with secret per-process k; attacker cannot │
  │    compute collisions at all. SipHash-1-3/2-4.    │
  │    COST: ~2-3× a fast hash on short keys          │
  ├─ 3. TREEIFY / cap chain length ───────────────────┤
  │    bound worst case at O(log n) per bucket        │
  │    COST: none in the common case                  │
  ├─ 2. DETECT AND REJECT ────────────────────────────┤
  │    count collision-chain length, throw above a    │
  │    threshold. Jackson does exactly this.          │
  ├─ 1. SEED RANDOMISATION ───────────────────────────┤
  │    per-process random seed. Necessary, NOT        │
  │    sufficient (Aumasson/Bernstein/Boßlet 2012)    │
  ├─ 0. LIMIT THE INPUT ──────────────────────────────┤
  │    cap parameter/header/part counts. Cheapest,    │
  │    most effective, and the one everyone shipped.  │
  └───────────────────────────────────────────────────┘
```

Who chose what:

| Runtime | Defence | Detail |
|---|---|---|
| Python 3.4+ | keyed PRF | SipHash-2-4, PEP 456; `PYTHONHASHSEED` |
| Rust `std` | keyed PRF | SipHash-1-3, random per `HashMap` |
| Redis 4.0+ | keyed PRF | SipHash-1-2 (was MurmurHash2) |
| Java 8+ | treeify + caps | no seed randomisation for `String` |
| Tomcat | input caps | `maxParameterCount`, etc. |

Tomcat's current defaults (Tomcat 11 HTTP connector, verified
September 2026):

```
  maxParameterCount  = 1000     (query + form params, incl. files)
  maxPartCount       = 50       (multipart parts)
  maxPartHeaderSize  = 512      bytes
  maxHeaderCount     = 100
  maxHttpHeaderSize  = 8192     bytes
```

Note the shape of the number: 1000 parameters gives at most ~5 × 10^5
comparisons even if all collide — microseconds. The cap converts a
quadratic weapon into a rounding error. That is why level 0 of the
ladder is the one that actually shipped everywhere.

> **Java dev note — the Spring Boot version of this.** Two live gaps
> worth checking on your services:
>
> 1. **Tomcat's cap does not cover your JSON body.** `maxParameterCount`
>    limits form and query parameters. A `@RequestBody Map<String,
>    Object>` goes through Jackson, which builds a `LinkedHashMap` from
>    attacker-chosen keys. Your protection there is Jackson's own
>    `StreamReadConstraints` (`maxNameLength`, `maxNestingDepth`,
>    `maxDocumentLength` — defaults tightened in jackson-core 2.15) plus
>    `spring.codec.max-in-memory-size` on the WebFlux side.
> 2. **Jackson defends its symbol table explicitly.**
>    `ByteQuadsCanonicalizer` (the field-name interner behind every
>    parse) tracks its spill-over chain and throws rather than degrade,
>    with a message that says the quiet part out loud: *"Longest
>    collision chain in symbol table ... exceeds maximum, ... -- suspect
>    a DoS attack based on hash collisions."* That is level 2 of the
>    ladder, in a library you already depend on. If you ever see that
>    exception in a log, it is not a bug report — it is an IDS alert.
>
> Also: `Set<String> allowedRoles = request.getRoles()` built from a JWT
> claim, header names in a Netty `DefaultHttpHeaders`, and any
> `Map<String, String>` populated from a CSV upload are all the same
> attack surface with none of Tomcat's caps in front of them.

### 12.3 Why Java can afford not to randomise

Java 7u6 shipped "alternative hashing" — a randomly seeded murmur-style
hash for `String` keys, activated above `jdk.map.althashing.threshold`.
Java 8 **removed it** and replaced it with treeification, because:

- `String.hashCode()` is specified and cannot change, so randomisation
  had to be a second hash applied on top — pure overhead.
- Alternative hashing broke any code that (wrongly) depended on
  iteration order, and had subtle interactions with serialisation.
- Treeification bounds the damage at `O(log n)` per bucket *without*
  changing any observable behaviour, at zero cost in the common case
  (recall the Poisson table: 6 in 100 million).

It is a defensible trade — with one large caveat, which is the next
section.

---

## 13. Java deep dive: the `hashCode` contract and its cliff

### 13.1 The contract, and the part people forget

From `java.lang.Object`:

1. Consistent within an execution, provided nothing used by `equals`
   changes.
2. `a.equals(b)` ⇒ `a.hashCode() == b.hashCode()`.
3. `!a.equals(b)` does **not** require different hash codes — but
   "producing distinct results for unequal objects may improve the
   performance of hash tables."

Clause 2 is the correctness clause and everyone knows it. Clause 3 is
the *performance and security* clause, it is phrased as a suggestion,
and violating it is what section 1's incident was.

The fourth rule is not in the javadoc at all: **a key's hash must not
change while it is in a map.** Mutate a field used by `hashCode` after
insertion and the entry becomes unreachable — `containsKey` returns
false, `size()` still counts it, and it leaks. This is the single most
common `HashMap` bug in JPA-heavy codebases, where an entity's `id` is
null before flush and populated after.

```
  put(entity)          entity.id = null    → bucket 3
  em.flush()           entity.id = 7742    → hash changes
  map.containsKey(e)   looks in bucket 91  → FALSE
  map.remove(e)        no-op               → LEAK
```

### 13.2 Treeification, exactly

```java
static final int TREEIFY_THRESHOLD    = 8;   // bin → tree
static final int UNTREEIFY_THRESHOLD  = 6;   // tree → bin
static final int MIN_TREEIFY_CAPACITY = 64;  // else resize
static final float DEFAULT_LOAD_FACTOR = 0.75f;
```

```
        bucket length reaches 8
                 │
                 ▼
        table.length >= 64 ?
        ┌────────┴────────┐
       NO                YES
        │                 │
        ▼                 ▼
   resize() instead   treeifyBin():
   (doubling often    linked list → red-black tree
    fixes it)         ordered by (hash, then
                      Comparable, then identity)
```

The hysteresis gap (treeify at 8, untreeify at 6) exists so a bucket
oscillating around the threshold does not thrash between
representations — the same reason a thermostat has a deadband.

### 13.3 The cliff: `O(log n)` requires `Comparable`

Tree bins are ordered by hash code first. When hash codes tie — which is
the entire scenario treeification exists for — the tree needs a
secondary total order. It tries, in this order:

1. `Comparable` on the key class (only if `K implements
   Comparable<K>` exactly, checked reflectively once via
   `comparableClassFor`),
2. otherwise `tieBreakOrder`, which falls back to
   `System.identityHashCode`.

The identity hash code is **not stable across the key's own equal
instances** — a lookup key you construct fresh has a different identity
hash than the stored one. So the search cannot use it to prune, and
`TreeNode.find` must **search both subtrees**. The tree degenerates from
a search structure into a traversal.

Measured, JDK 21.0.12, aarch64, `HashMap.get` nanoseconds per operation,
all keys distinct and `equals`-correct:

| n | good `hashCode` | hash=42, `Comparable` | hash=42, not |
|---|---|---|---|
| 1,000 | 7 ns | 122 ns | 2,632 ns |
| 2,000 | 8 ns | 140 ns | 6,180 ns |
| 4,000 | 12 ns | 148 ns | 13,630 ns |
| 8,000 | 13 ns | 129 ns | 38,854 ns |
| 16,000 | 16 ns | 136 ns | 168,697 ns |
| 32,000 | 20 ns | 144 ns | **396,804 ns** |

```
  SHAPE OF EACH COLUMN

  good        7 → 20 ns     flat; growth is cache, not probes
  cmp/tree  122 → 144 ns    log n; doubling n adds a constant
  no-cmp   2.6k → 397k ns   ~2.2× per doubling: LINEAR or worse
                            (the "worse" is cache misses over a
                             tree that no longer fits in L2)
```

Three readings:

- The `Comparable` column is **~7× slower than a healthy map and
  flat** — that is treeification working exactly as designed. It is a
  survivable degradation.
- The non-`Comparable` column is **20,000× slower at n = 32,000 and
  still growing.** Treeification did not save you; it only changed the
  shape of the linear scan.
- Real `String` keys engineered to collide (the `"Aa"`/`"BB"` family)
  land in the middle: 295 ns/op at n = 5,000 versus 29 ns/op for random
  strings — a 10× hit, because `String` *is* `Comparable`, but
  `compareTo` on a 26-character string is not free.

> **Key idea.** If a class can plausibly end up as a `HashMap` key with
> a colliding or attacker-influenced `hashCode`, **implementing
> `Comparable` is a security control**, not a convenience. It is the
> difference between `O(log n)` and `O(n)` under attack, and it costs
> you four lines.

### 13.4 Related JVM facts worth carrying

- **`ConcurrentHashMap`** uses the same treeification and a nearly
  identical spread: `(h ^ (h >>> 16)) & 0x7fffffff` (the mask keeps the
  sign bit clear so negative hashes can encode special node types).
- **Records** get a generated `hashCode` via an `invokedynamic` to
  `ObjectMethods.bootstrap`. It is a 31-based combination of the
  components' hashes with **no finalizer** — same avalanche profile as
  `Objects.hash`, without the array allocation. Fine for string-ish
  components, weak for small ints.
- **Identity hash codes** live in the object header's mark word — 31
  bits, generated lazily on first `System.identityHashCode` /
  `Object.hashCode` call, and stable for the object's lifetime.
  JEP 519 made compact object headers a product feature in **JDK 25**
  (64-bit header instead of 96), JEP 534 makes them the **default in
  JDK 27** (September 2026); the identity hash keeps its 31 bits in both
  layouts. The practical consequence for this document: taking an
  identity hash inflates the header state of an object, which is exactly
  what `tieBreakOrder` does to every key in a degenerate tree bin.
- **`-XX:+UnlockExperimentalVMOptions -XX:hashCode=2`** makes
  `identityHashCode` return a constant. It is the fastest way to prove
  to a sceptical colleague that identity-hash-keyed maps collapse.

### 13.5 Debugging recipes you can run today

**(a) Bucket histogram from a heap dump.** `HashMap.table` is a private
field; in a heap dump (`jcmd <pid> GC.heap_dump`) open it in Eclipse MAT
and run OQL:

```sql
SELECT t.table.@length AS buckets, t.size AS entries
FROM java.util.HashMap t WHERE t.size > 10000
```

Then compare `size / buckets` against 0.75. A ratio far below it with
bad latency means the keys are collapsing into few buckets.

**(b) Detect treeified bins at runtime.** Tree bins are
`HashMap.TreeNode` instances. A live count is a one-line JFR query or,
crudely:

```
jcmd <pid> GC.class_histogram | grep TreeNode
```

Under a healthy hash this count is **zero or near it**. A large,
growing `TreeNode` count on a `HashMap` fed from request data is the
signature of either a bad `hashCode` or an active flooding attempt.

**(c) Chi-square your real keys before you ship.** Take a production key
sample, bucket it at your real table size, and compute `χ²` from section
3.2. For `m` buckets the statistic should sit near `m − 1`; several
times larger means structure survived your hash.

**(d) Avalanche-test your own `hashCode`.** Reuse the harness in section
3.3 with `f = k -> new MyKey(k).hashCode()`. If the worst bias is not
under ~0.01, add a finalizer.

**(e) Reproduce the cliff.** The scaling table in 13.3 comes from ~60
lines of plain Java (two key classes, one with `Comparable`, one
without, both with `hashCode() == 42`). Writing it takes ten minutes and
it converts an abstract review comment into a number your team will
remember.

---

## 14. Why not the alternatives

Hashing is not always the answer. The honest comparison:

| Structure | Lookup | Ordered? | Beats hashing when |
|---|---|---|---|
| Sorted array + binary search | `O(log n)` | yes | static set, range queries, cache-friendly |
| B-tree / B+tree | `O(log n)` | yes | on disk; node = page; range scans |
| Trie / radix tree | `O(len)` | yes | prefix queries, shared prefixes (IP routes) |
| Minimal perfect hash | `O(1)`, 1 probe | no | **static** set, need ~2–3 bits/key |
| Hash table | `O(1)` exp. | no | dynamic set, point queries only |

Three cases where reaching for a hash table is the wrong reflex:

**Range and ordering queries.** Hashing destroys order by construction —
that is its job. `WHERE ts BETWEEN a AND b` cannot use a hash index. Any
system that needs both point and range access ends up with a B-tree, or
with both structures and the write amplification that implies.

**Static key sets.** If the key set is fixed at build time — opcode
tables, stop-word lists, a compiled dictionary, a static shard map — a
**minimal perfect hash function** gives you exactly one probe, zero
collisions, no load factor and no wasted slots. Modern constructions
(PTHash, BBHash, and the recent line of work on non-minimal `k`-perfect
hashing) build these at millions of keys per second and store ~2–4 bits
per key. The cost is that adding one key means rebuilding.

**Disk and network.** `O(1)` is a statement about *comparisons*, not
about I/O. On disk, a hash index touches one random page per lookup
where a B+tree touches `log_B(n)` sequential-ish pages that are mostly
cached — and the B+tree also supports scans. Hash indexes exist in
PostgreSQL and are rarely the right choice for exactly this reason.

**And within hashing, why not always the "best" scheme?**

| You might reach for | Reality check |
|---|---|
| Cuckoo everywhere | 2 independent cache misses on a miss; insert has a heavy tail; ClickHouse rejected it for this |
| Perfect hashing everywhere | static sets only; rebuild cost is unbounded |
| SipHash everywhere | 2–3× cost on every internal lookup, for zero benefit when keys are internal |
| Crypto hash everywhere | 10–20× cost, and still no protection against the *table* being flooded if the digest is public |
| α = 0.95 to save memory | tail latency goes vertical (section 7.2); you saved 15% of a table and lost your p999 |

---

## 15. Summary: what you should now be able to explain

**The core claims**

- A hash table's `O(1)` is an expectation over the *hash function's*
  randomness, not the data's. Randomising the function (universal
  hashing) is what converts "usually fast" into "provably fast on every
  input."
- Universal: `Pr[h(x)=h(y)] ≤ 1/m`. `k`-wise independent: any `k` keys
  hash jointly uniformly. Higher `k` costs more and buys specific
  theorems — Count-Min needs 2, Count sketch 4, linear probing **exactly
  5** (4 provably fails), cuckoo `O(log n)` or simple tabulation.
- Collisions scale with *pairs*: `E[C] ≈ n²/(2m)`, 50% at
  `n ≈ 1.1774·√m`. 32-bit dies at 77k keys; 128-bit is the floor for
  content addressing.
- Load factor is the master dial. Chaining costs `1 + α`; open
  addressing costs `1/(1−α)` and linear probing `(1/2)(1 + 1/(1−α)²)` on
  a miss. The wall is at α ≈ 0.85.
- Robin Hood does not reduce mean probes; it collapses the *variance*,
  giving `log₂ log n ± Θ(1)` worst-case probes and early miss exit.
  Cuckoo gives a hard two-probe worst case at the price of two cache
  misses and a fragile insert. Swiss tables won production by making 16
  slots resolvable in one SIMD compare at α = 0.875.
- Non-cryptographic hashes (XXH3, rapidhash) give uniformity and
  avalanche and *no* adversarial guarantee. When an attacker chooses
  keys you need a keyed PRF (SipHash), and seed randomisation alone is
  not sufficient.

**The checklist for your own code**

- [ ] Does any `hashCode` in this repo combine fields without a
      finalizer, over small-integer fields? Avalanche-test it.
- [ ] Does every class used as a map key with a weak `hashCode`
      implement `Comparable`? (20,000× at n = 32,000.)
- [ ] Can any map key in a request path be attacker-chosen? If yes:
      what caps it — Tomcat's `maxParameterCount`, Jackson's
      `StreamReadConstraints`, or nothing?
- [ ] Is any 32-bit hash used as an *identity* over more than ~10^4
      items? Move to 64 or 128 bits.
- [ ] Does any digest cross a process, a persistence boundary or a
      consistent-hash ring while being produced by a *seeded* function
      (`goodFastHash`, Rust's default hasher, Python's `hash()`)? That
      is a cache-flush or a data-loss bug waiting for a restart.
- [ ] Any open-addressed table used as a delete-heavy cache — does it
      use backward-shift deletion or count tombstones toward resize?
- [ ] Is any key object mutated after insertion in a way that changes
      its hash? (The JPA `id`-after-flush pattern.)

**Next:** [02-Bloom-Filters.md](02-Bloom-Filters.md) — the first
structure that spends the guarantees built here. A Bloom filter is `k`
hash functions, one bit array, and a one-sided error; its false-positive
formula is derived directly from the Poisson occupancy model of section
6.5, and its "use `k` independent hashes" requirement is satisfied in
practice by Kirsch–Mitzenmacher double hashing — two hashes standing in
for `k`, justified by exactly the universal-family reasoning of
section 5.
