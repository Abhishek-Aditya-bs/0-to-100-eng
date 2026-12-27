# String Matching and Text Algorithms

> **Where this sits.** Eighteenth document in **Advanced-Algorithms**, and
> the second of **Part 4 (Strings and Graphs)**.
> [17 Suffix Arrays, Trees and Automata](17-Suffix-Structures.md) indexed
> a text you **already hold** — suffix arrays, the Burrows-Wheeler
> transform, the FM-index — so that any substring query is answered from
> a structure smaller than the text itself. Before that, Part 3 indexed
> corpora by
> [token](../Part-3-Search-and-Indexing/16-Inverted-Indexes-and-BM25.md)
> and by
> [vector](../Part-3-Search-and-Indexing/12-Vector-Search-Foundations.md).
>
> This document is the mirror image. **The text is the thing you do not
> have.** It arrives right now, once, never to be seen again — a packet,
> a request body, a log line — and the artefact you prepared ahead of
> time is the **pattern set**, not the corpus. You cannot build a suffix
> array over a TCP stream. Everything here scans; nothing here indexes.
>
> **This doc owns:** the **safe-shift principle** behind every exact
> matcher; **naive**, **KMP** with the failure function derived from
> borders, **Boyer-Moore** with both heuristics and a measured answer to
> "how sublinear, really", **Rabin-Karp** with a measured spurious-hit
> table; **Aho-Corasick** benchmarked at 5,000 patterns; **bitap**; **edit
> distance** derived, space-optimised, banded, and made bit-parallel by
> Myers; **sequence alignment** including the wavefront algorithm;
> **regular expressions** — Thompson's construction, NFA versus
> backtracking, and **catastrophic backtracking as a live DoS vector**
> with real millisecond tables and the mitigation ladder; and **practical
> fast matching** — SIMD literals, Teddy, Hyperscan.
>
> Every number tagged *(measured here)* was produced on the machine this
> was written on — 4-core Arm Neoverse-N1, OpenJDK 21.0.12, CPython
> 3.10.12, September 2026 — against a 1.17 MB corpus of real technical
> prose (the other docs in this suite).
>
> **Punchline:** a matcher is not a loop comparing characters. It is a
> **theory about how far it is safe to skip**, compiled ahead of time.
> KMP's theory is "the longest border I already read"; Boyer-Moore's is
> "the last place this byte could have come from"; Aho-Corasick's is
> "which other pattern prefixes am I simultaneously inside"; and a
> backtracking regex engine's theory is *there is no theory, I will try
> everything* — which is exactly why one of them took Cloudflare off the
> internet for 27 minutes.

---

## 1. The felt problem: five incidents, one primitive

```
  SYMPTOMS THAT ARE ACTUALLY STRING-MATCHING GAPS
  ═══════════════════════════════════════════════════════
  ├─ A PII/profanity filter runs 4,000 String.contains()
  │   per request. p99 380 ms, flame graph one orange
  │   block.                                      → §7
  ├─ A WAF worker pins one core at 100% and stays there.
  │   One tenant. One rule. One request.          → §12
  ├─ Fuzzy "did you mean" over 2M terms times out at
  │   30 s; the naive Levenshtein loop is 4e12 cells.
  │                                            → §9, §10
  ├─ An IDS drops 30% of packets above 8 Gbps: the
  │   pattern matcher is the bottleneck, not the NIC.
  │                                           → §7, §13
  └─ A log-parsing job went from 6 minutes to 90, and the
      only change was three new regexes in a 200-rule
      chain.                                 → §11, §12
```

Four of these five are the same mistake in different clothes: **matching
cost was assumed proportional to the text, and is actually proportional
to text × patterns, or text², or 2^text.** The discipline here is knowing
which regime you are in *before* you ship, with a number.

> **Key idea.** Exact matching is one of the few problems in this suite
> where the worst case is *already* linear and all the engineering goes
> into the **constant factor and the average case**. Big-O will not
> distinguish KMP from Boyer-Moore from `String.indexOf` — all are O(n).
> Only measurement will.

---

## 2. The idea in one picture: every matcher is a shift rule

```
   THE UNIVERSAL EXACT MATCHER
   ═══════════════════════════════════════════════════════

     i = 0
     while i ≤ n − m:
         compare P against T[i .. i+m−1]   ← inspect step
         i += shift(what I just learned)   ← the ONLY
                                             difference

   ┌──────────────────────────────────────────────────┐
   │  T   ...  a  b  a  b  a  b  c  a  b  a  b  a  ... │
   │           ▲                 ▲                    │
   │           i                 i+m−1                │
   │  P        a  b  a  b  a  c                       │
   │                          ✗ mismatch at offset 5  │
   └──────────────────────────────────────────────────┘

        naive       :  shift = 1     (learn nothing)
        KMP         :  shift = 5 − π[4]   = 5 − 3 = 2
        Boyer-Moore :  shift = max(bad-char, good-suffix)
        Rabin-Karp  :  shift = 1, but the compare is O(1)
        Aho-Corasick:  shift = 1, but m patterns at once
```

**The safe-shift principle.** A shift of `k` is *safe* if no occurrence of
`P` starts at any of `i+1 … i+k−1`. Every algorithm in §3–§7 is a
different **precomputed proof** that some shift is safe.

| Algorithm | Evidence used | Precompute |
|---|---|---|
| Naive | none | 0 |
| KMP | prefix of `P` already matched | O(m) |
| Boyer-Moore | mismatching text byte + suffix | O(m + σ) |
| Rabin-Karp | a hash of the window | O(m) |
| Aho-Corasick | all pattern prefixes at once | O(total) |

- `n` — text length in bytes; `m` — pattern length.
- `σ` (sigma) — alphabet size: 256 for bytes, 4 for DNA.
- `π` (pi) — KMP's failure function, defined in §4.

Everything else is a better proof, the same proof in SIMD, giving up on
exactness (§9–§10), or abandoning the shift rule entirely (§11).

---

## 3. Naive matching: the baseline you must beat

```
   for i in 0 .. n−m:
       j = 0
       while j < m and T[i+j] == P[j]: j += 1
       if j == m: report match at i
```

Worst case `O(n·m)`: text `aaaa…a`, pattern `aaaa…ab`. But the expected
comparisons per window on random text is `1/(1 − 1/σ)` ≈ 1.004 for
σ = 256 — the first byte almost always disagrees. That is why naive
matching feels fine right up until the input is adversarial or the
alphabet is small.

```
  MEASURED: comparisons per text byte, 1.17 MB real prose
  (measured here, September 2026)
  ══════════════════════════════════════════════════════
   pattern                 m    naive   KMP   Horspool  BM
   ──────────────────────────────────────────────────────
   "the"                   3    1.059  1.042   0.381  0.378
   "string"                6    1.045  1.039   0.193  0.193
   "Bloom fil"             9    1.002  1.002   0.144  0.144
   "consistent hashing"   18    1.024  1.019   0.089  0.089
   "zzzzzzzz" (absent)     8    1.001  1.001   0.125  0.125
   "Boyer-Moore skips…"   26    1.002  1.002   0.070  0.070

  MEASURED: adversarial inputs (comparisons per text byte)
  ══════════════════════════════════════════════════════
   a^10 b   in a^200000        11.00  2.00    1.00   1.00
   a^40 b   in a^200000        40.99  2.00    1.00   1.00
   (ab)^20 c in (ab)^100000    21.00  1.50    0.50   0.50
```

Naive averages **1.00–1.06 comparisons per byte on English** — already
essentially optimal. It degrades exactly as `m` on adversarial input;
KMP does not, topping out at **2.00 comparisons per byte**, the amortised
bound derived in §4, confirmed to two decimals.

> **Java dev note.** `String.indexOf` in HotSpot is neither naive nor KMP:
> it is an intrinsic, a hand-written SIMD loop over `StringLatin1`. Since
> JDK-8320448 ("Accelerate IndexOf using AVX2", JDK 24) it gains ~1.3× on
> average and up to ~3.2× on long haystacks on x86-64. Measured here on
> Arm with JDK 21: `String.indexOf` runs at **1,454 MB/s** for an 18-byte
> needle; a careful hand-written byte-array KMP in the same JVM manages
> **393 MB/s**. Hand-writing KMP made it **3.7× slower**. Remember that
> before you "optimise" a `contains()`.

---

## 4. Knuth-Morris-Pratt: never re-read a character

### 4.1 The question, and the border

You matched `P[0..j−1]`, then `T[i+j] ≠ P[j]`. Naive throws it all away.
But you *know* those last `j` text characters — they are `P[0..j−1]`. So
the question is purely about the pattern: if a new occurrence starts
inside the region I just matched, where? An occurrence at `i+k` requires
`P[0..j−k−1] == P[k..j−1]` — a prefix of `P` equal to a suffix of the
matched region. That is a **border**.

```
  BORDER OF A STRING
  ═══════════════════════════════════════════════════
    S = a b a b a
        └─┬─┘
        prefix "aba"
              └─┬─┘
              suffix "aba"      → border length 3

    Borders of "ababa": "aba" (3), "a" (1), "" (0)
    LONGEST PROPER border = 3
```

```
  π[j] = max { k : 0 ≤ k ≤ j,  P[0..k−1] == P[j−k+1..j] }
```

**Read it as:** `π[j]` is the length of the longest string that is both a
prefix of `P` and a suffix of the first `j+1` characters of `P`, without
being the whole thing.

- `π[j]` — failure function at index `j`; also `fail[j]` or `lps[j]`.
- `P[a..b]` — substring from index `a` to `b` inclusive.

**The shift.** On a mismatch at pattern offset `j`, shift by `j − π[j−1]`
and resume at pattern offset `π[j−1]`. The text cursor `i+j` never moves
backwards.

### 4.2 Building π in O(m), and why it is O(m)

```
  k = 0 ; π[0] = 0
  for j = 1 .. m−1:
      while k > 0 and P[j] != P[k]:
          k = π[k−1]          ← fall back along borders
      if P[j] == P[k]: k += 1
      π[j] = k
```

`k` rises by at most 1 per outer iteration, so at most `m` times total;
each `while` iteration strictly decreases it and it never goes below 0,
so it falls at most `m` times. Total ≤ 2m. This is the **potential
argument** you already use for amortised `ArrayList` growth — `k` is the
potential.

### 4.3 Worked micro-example (verified)

```
  P = a b a b a c a          (m = 7)

  j=0  "a"        borders: —              π[0]=0
  j=1  "ab"       borders: —              π[1]=0
  j=2  "aba"      borders: "a"            π[2]=1
  j=3  "abab"     borders: "ab"           π[3]=2
  j=4  "ababa"    borders: "aba","a"      π[4]=3
  j=5  "ababac"   borders: —              π[5]=0
  j=6  "ababaca"  borders: "a"            π[6]=1

  π = [0, 0, 1, 2, 3, 0, 1]
  P = a a b a a a b a a a c
    → π = [0,1,0,1,2,2,3,4,5,6,0]

  TRACE  T = ababaXababaca ,  P = ababaca
   P:  a b a b a c          mismatch j=5 (X≠c)
                            π[4]=3 → shift 2
   P:      a b a b a c      T[5]=X ≠ P[3]=b
                            π[2]=1 → shift 2
   P:          a b a c ...  T[5]=X ≠ P[1] → shift 1
   P:            a ...      T[5]=X ≠ P[0] → shift 1
   P:              a b a b a c a   ✓ match at i=6
```

The text cursor never moved left. That is the invariant.

| Property | KMP |
|---|---|
| Preprocessing | O(m) time, O(m) space |
| Search | O(n), ≤ 2n comparisons |
| Text cursor | never backs up (streaming-safe) |
| Practical speed on prose | ~1.02 cmp/byte — no better than naive |

> **Key idea.** KMP's real value is **not speed**. It is the
> never-backs-up property. If text arrives as a stream — a
> `ReadableByteChannel`, a chain of Netty `ByteBuf`s, a Kafka record
> iterator — KMP needs `O(m)` state and zero retention of consumed bytes.
> Boyer-Moore cannot say that: it reads right-to-left inside a window, so
> the whole window must be resident.

> **Java dev note.** That is exactly the difference between a
> `ByteToMessageDecoder` that needs one `int` of state and one that must
> call `in.markReaderIndex()` and retain buffers. If you are writing a
> Netty frame decoder hunting a delimiter across chunk boundaries, you
> are writing KMP whether you know it or not, and `π` is your `state`
> field.

---

## 5. Boyer-Moore: read from the right, skip from the left

KMP is near-optimal in comparisons per byte, and that is the wrong
metric. The right metric is **bytes never looked at**. Boyer-Moore (CACM
1977) is the algorithm that stopped reading. One idea: align the pattern,
compare **right to left**. A mismatch near the right end informs you
about `m` text positions at once.

### 5.1 The bad-character heuristic

```
   T: ... W R I T E   S O M E   C O D E ...
   P:     A L G O R I T H M
                         ▲
                compare P[8]='M' vs text 'E'
                'E' does not occur in P at all
                ⇒ no overlapping alignment can match
                  ⇒ shift past it entirely
```

```
  bcShift(j, c) = max( 1,  j − last[c] )
```

**Read it as:** on a mismatch at pattern offset `j` against text byte
`c`, slide the pattern so `c` lines up with its rightmost occurrence in
the pattern; if `c` is absent, slide past `c` completely.

- `j` — the pattern offset of the mismatch (0-based).
- `c` — the *text* byte that caused it.
- `last[c]` — rightmost index of `c` in `P`, or −1 if absent.

The `max(1, ·)` clamp matters: if `c` occurs to the right of `j` the raw
formula is negative and you must not shift backwards. Space `O(σ)` — for
bytes, one 256-entry `int[]`.

### 5.2 The good-suffix heuristic

Bad-character ignores what *did* match. Good-suffix uses it. Suppose
suffix `P[j+1..m−1]` matched and `P[j]` did not.

```
  GOOD SUFFIX: TWO CASES
  ═══════════════════════════════════════════════════════

  Case 1 — the matched suffix occurs again inside P,
           preceded by a DIFFERENT character:

     P:  ...  X [ a b c ]  ...  Y [ a b c ]
              └─ shift so the earlier copy lands here
                 (require X ≠ Y, else it mismatches too)

  Case 2 — it does not; but a PREFIX of P is a suffix of
           the matched part:

     P:  [ a b c ]  ...........  x y [ a b ]
         └─ prefix "ab" == suffix of matched "abc"
            shift so that prefix lands at the right end
```

Both computed in `O(m)` by a border-style scan. Verified tables:

```
  P = G C A G A G A G   (m=8)
    last: G→7 C→1 A→6      gs[0..8] = [7,7,7,7,2,7,4,7,1]
  P = A N P A N M A N   (m=8)
    last: A→6 N→7 P→2 M→5  gs[0..8] = [6,6,6,6,6,6,3,8,1]
```

`gs[j+1]` is the shift when the mismatch was at offset `j`; `gs[0]` is
the shift after a full match. The final shift is `max(bcShift, gs[j+1])`.
This is the most commonly mis-implemented table in string matching — test
it against a reference, do not derive it in your head.

### 5.3 How sublinear, really

Yao (1979) proved the tight bound for random text:

```
  E[comparisons] ≈ n · log_σ(m) / m      (random text)
```

**Read it as:** expected comparisons fall roughly linearly in pattern
length — doubling `m` nearly halves the work — with a log correction for
the chance the mismatching byte does appear in the pattern.

- `log_σ(m)` — log of `m` base `σ`; near 1 at realistic sizes, which is
  why the rule of thumb is simply `n/m`.

```
  MEASURED: Boyer-Moore comparisons per text byte
  (measured here, September 2026)
  ═══════════════════════════════════════════════
     m = 3    0.378       n/m predicts 0.33
     m = 6    0.193       predicts 0.167
     m = 9    0.144       predicts 0.111
     m = 18   0.089       predicts 0.056
     m = 26   0.070       predicts 0.038
```

The prediction is optimistic by ~1.5–2× because English is not random —
the mismatching byte is often a space or `e`, which *is* in the pattern.
But the shape holds: **11× fewer inspections than naive at m = 18**, and
the win grows with `m`. "Sublinear" here means sublinear in **bytes
actually read**, not in complexity class.

> **The second measurement that matters.** Horspool (bad-character only)
> and full Boyer-Moore are **identical to three decimals** on real prose
> in the §3 table. The good-suffix rule contributes essentially nothing
> on natural language over a large alphabet; it earns its keep only on
> small alphabets (DNA, σ = 4) and periodic patterns. Shipping a byte
> matcher for logs or HTTP? Ship Horspool and skip 60 lines of
> error-prone code.

### 5.4 The worst case, measured, and Galil's fix

```
  MEASURED: comparisons per byte, all-match input a^100000
  ═══════════════════════════════════════════════
    pattern a^5    BM  5.00/byte    KMP 1.00/byte
    pattern a^20   BM 20.00/byte    KMP 1.00/byte
    pattern a^50   BM 49.98/byte    KMP 1.00/byte
```

**50 comparisons per byte** — Boyer-Moore is 50× worse than naive here,
because after each full match it re-compares all `m` characters of the
next window. Galil's rule (1979) fixes it by remembering that the next
`m − gs[0]` characters are already known, restoring `O(n)`.

> **Key idea.** "Boyer-Moore is sublinear" and "Boyer-Moore is O(n·m)"
> are both true, about different inputs. Which one you experience depends
> on whether an attacker chooses your text. Content filters, IDS and WAFs
> run on attacker-controlled text; log parsers run on yours.

| Variant | Uses | Notes |
|---|---|---|
| Horspool (1980) | bad-char on last window byte | simplest; ships everywhere |
| Sunday / Quick Search | bad-char on byte *after* window | shift up to m+1 |
| Turbo-BM | BM + remembered factor | O(n), 2n bound |
| Two-Way (1991) | critical factorisation | O(n), **O(1) space** — glibc |
| Galil-rule BM | BM + match memory | O(n) with many matches |

**Two-Way** deserves the callout: linear worst case with **constant extra
space** — no 256-entry table, no cache pollution, no allocation. glibc
`strstr`/`memmem` and Rust's `str::find` fallback use it, because for
short needles building a bad-character table costs more than the search
saves.

---

## 6. Rabin-Karp: hash the window, not the characters

```
  H(T, i) = ( T[i]·b^(m−1) + … + T[i+m−1] ) mod q
```

**Read it as:** interpret the window's bytes as digits of a big number in
base `b`, keep only its remainder modulo `q`.

- `b` — base/radix, 256 for bytes; `q` — a prime modulus.

The **roll** is the point:

```
  H(T, i+1) = ( (H(T,i) − T[i]·high)·b + T[i+m] ) mod q
```

**Read it as:** subtract the departing byte's contribution, shift up one
digit, add the arriving byte. Three multiplies, independent of `m`.

- `high` — `b^(m−1) mod q`, precomputed once.

Each window is `O(1)`, so `O(n)` total — but a hash match is not a match,
and verification costs `O(m)`.

```
  E[spurious verifications] = (n − m + 1) / q
```

**Read it as:** expected wasted verifications is the number of windows
divided by the modulus. Choose `q ≫ n` and verification disappears.

```
  MEASURED: Rabin-Karp spurious hits, n = 1,173,111
  pattern "consistent hashing" (m=18, 5 true hits)
  (measured here, September 2026)
  ══════════════════════════════════════════════════════
   modulus q            hits  spurious   predicted n/q
   ──────────────────────────────────────────────────────
   101   (textbook)        5    10,973        11,615
   65521 (2^16−15)         5        20            18
   2^31 − 1                5         0        0.00055
   2^61 − 1                5         0       5.1e−13
```

Two lessons. **The theory is exact**: predicted 11,615 spurious at
`q = 101`, observed 10,973 (5.5% low — real text is not uniform).
**And the textbook modulus is a trap**: CLRS uses `q = 13` or `101`; at
101 you verify **1% of all positions**, which at m = 18 adds ~0.18
byte-comparisons per text byte and makes Rabin-Karp slower than naive.
Use `2^61 − 1`: modular reduction by shifts and adds, no division, and
spurious hits statistically impossible at any realistic `n`.

**Where it actually wins.** It loses to Boyer-Moore for single-pattern
search. It wins whenever the `O(1)` window hash is reused:

- **Multi-pattern, equal lengths.** Hash the window once, probe a hash
  set of `k` pattern hashes: `O(n + total)` for any `k`.
- **2D matching.** Baker–Bird: hash rows, then 1-D match on row hashes.
- **Content-defined chunking.** rsync's rolling checksum; the
  Rabin/Gear/FastCDC chunkers in restic, borg and ZFS dedup cut a
  boundary where the rolling hash has `k` low zero bits, so boundaries
  survive insertions.
- **Near-duplicate detection.** The shingle hashes feeding MinHash — see
  [MinHash, SimHash and LSH](../Part-1-Probabilistic-and-Streaming/07-MinHash-SimHash-and-LSH.md).

> **Java dev note.** `String.hashCode()` is `h = 31·h + c` — Rabin-Karp
> with `b = 31` and `q = 2^32` (implicit `int` wraparound). That makes it
> rollable, and also adversarially weak: a power-of-two modulus discards
> high bits and makes collisions trivially constructible. That is the
> origin of hash-flooding `HashMap` DoS (CVE-2012-2739 and relatives) and
> why `HashMap` promotes long buckets to red-black trees since Java 8.
> For content addressing, never use a power-of-two modulus. See
> [Hashing Theory](../Part-1-Probabilistic-and-Streaming/01-Hashing-Theory.md).

---

## 7. Aho-Corasick: one pass, ten thousand patterns

You have 32,000 IDS signatures, 4,000 blocked words, or 900
secret-scanning rules. Running Boyer-Moore 32,000 times is `O(k·n)`: at
10 Gbps that is 32,000 × 1.25 GB/s of memory bandwidth. Not a tuning
problem — a physics problem.

Aho-Corasick (CACM 1975) does it in **one pass**, `O(n + z)` where `z` is
the match count, **independent of `k`**.

### 7.1 Trie + failure links + output links

```
   goto(s, c)   → next state, or FAIL
   fail(s)      → state for the longest proper suffix of
                  s's string that is also a prefix of some
                  pattern
   out(s)       → patterns ending at s, unioned along the
                  failure chain
```

`fail` is **exactly KMP's π, generalised from one pattern to a set**. In
KMP the state is *how many characters of P I matched*; here it is *which
trie node am I at*, and the failure link answers the same question.

```
  BFS construction, for node u reached from s by char c:
     fail(u) = goto( fail(s), c )   following fail links
                                    until goto succeeds
     out(u) |= out( fail(u) )       inherit suffix matches
```

`fail(u)` always points to a strictly shallower node, so BFS order
guarantees the value you need is already computed — the same induction as
KMP's `k = π[k−1]` chain, one dimension up.

### 7.2 Worked micro-example (verified)

Patterns `{he, she, his, hers}` — the canonical 1975 example. Ten states.

```
   AHO-CORASICK AUTOMATON for {he, she, his, hers}
   ══════════════════════════════════════════════════

                    ┌─────┐
                    │  0  │ root
                    └──┬──┘
              h ┌──────┴──────┐ s
                ▼             ▼
             ┌─────┐       ┌─────┐
             │  1  │ h     │  3  │ s
             └──┬──┘       └──┬──┘
          e ┌───┴───┐ i       │ h
            ▼       ▼         ▼
        ┌─────┐  ┌─────┐   ┌─────┐
        │  2  │  │  6  │   │  4  │ sh
        │ he* │  │ hi  │   └──┬──┘
        └──┬──┘  └──┬──┘      │ e
       r   │        │ s       ▼
           ▼        ▼      ┌─────┐
        ┌─────┐  ┌─────┐   │  5  │ she*
        │  8  │  │  7  │   │ +he │
        │ her │  │his* │   └─────┘
        └──┬──┘  └─────┘
       s   ▼
        ┌─────┐
        │  9  │ hers*
        └─────┘

   FAILURE LINKS (verified)
   ──────────────────────────────────────────────────
    state  string   fail →  string   output
      0    ""         0     ""       —
      1    "h"        0     ""       —
      2    "he"       0     ""       {he}
      3    "s"        0     ""       —
      4    "sh"       1     "h"      —
      5    "she"      2     "he"     {he, she}  ← inherited
      6    "hi"       0     ""       —
      7    "his"      3     "s"      {his}
      8    "her"      0     ""       —
      9    "hers"     3     "s"      {hers}

   TRACE on "ushers"
    input:  u  s  h  e  r  s
    state:  0  3  4  5  8  9
    output:       -  he,she  -  hers
```

Three details worth staring at:

1. **State 5 (`she`) inherits `he`** via its failure link to state 2. One
   position, two matches. Skip the union along the failure chain and you
   silently miss overlapping patterns — in an IDS, a missed detection.
2. **State 4 (`sh`) fails to 1 (`h`)**, not the root: `h` is a live
   prefix. Without this you re-read `h`.
3. **State 8 (`her`) fails to 0**: neither `er` nor `r` begins any
   pattern. The automaton has learned `her` is a dead end but for `hers`.

### 7.3 The dense/sparse trade, and the cache wall

The **dense** representation precomputes `goto(s,c)` for all 256 bytes —
one array load per text byte, no failure chasing. The **sparse** one
stores only real transitions and chases links at runtime: far smaller,
sometimes several links per mismatch.

```
  MEASURED: Aho-Corasick vs k separate indexOf sweeps
  1.17 MB corpus, JDK 21, dense 256-way goto table
  (measured here, September 2026)
  ═══════════════════════════════════════════════════════
    k      AC 1 pass   k × indexOf   states   speed-up
   ─────────────────────────────────────────────────────
      10     5.63 ms      14.58 ms       64      2.6×
     100     5.81 ms      99.84 ms      542     17.2×
    1000     7.87 ms     855.97 ms    4,007    108.8×
    5000    15.89 ms   3,789.73 ms   17,788    238.6×

  DENSE GOTO TABLE vs CACHE  (states × 256 × 4 bytes)
   ────────────────────────────────────────────────────
    k=10        64 KB      208 MB/s
    k=100      555 KB      202 MB/s
    k=1000     4.1 MB      149 MB/s
    k=5000    18.2 MB       74 MB/s   ← 2.8× degradation
```

**239× at 5,000 patterns**, and the `indexOf` column is perfectly linear
in `k`. But the AC column is not flat: at `k = 5000` the table is 18 MB,
larger than any cache here, so every text byte is a random access.

> **Key idea.** Aho-Corasick's *complexity* is O(n); its *performance* is
> O(cache misses). The algorithm has been solved since 1975. Every
> production improvement since — double-array tries, bit-sliced automata,
> Hyperscan's Teddy (§13) — attacks that table, not the algorithm.

**Fixes, in the order to try them:** (1) dense tables only for shallow hot
nodes, sparse below — the Rust `aho-corasick` crate's "contiguous NFA";
(2) a **double-array trie** (Aoe 1989), two `int` arrays, `O(1)` lookup,
near-zero waste — Darts, MeCab, and Lucene's Kuromoji analyser, which is
readable Java; (3) bit-sliced representations, as in Hyperscan's FDR;
(4) below ~50–100 short literals, **do not use Aho-Corasick at all** —
use SIMD literal matching (§13), which touches no table.

### 7.4 In the real world

| System | Where it runs | Scale |
|---|---|---|
| Suricata 8.0.x | MPM stage, `mpm-algo: ac`/`hs` | ET Open ~33k sigs |
| Snort 3.12.2.0 | `search_method` `ac_full`/`hyperscan` | tens of thousands |
| ClamAV | multi-pattern signature scan | main.cvd ~80 MB |
| Rust `aho-corasick` | `ripgrep`, `regex` literal prefilter | crate v1.x |
| Lucene Kuromoji | double-array trie tokeniser | ~800k entries |

As of September 2026: Suricata 8.0.6 documents `mpm-algo`/`spm-algo`
values `auto`/`ac`/`hs`, with `hs` selecting Hyperscan or Vectorscan and
caching the compiled database across restarts. Snort 3.12.2.0 (23 April
2026) offers `search_method = 'hyperscan'`, which Cisco Talos measures at
**up to 2× `ac_full` and 3× `ac_bnfa`**. ET Open was ~32,806 signatures
in February 2023 and updates several times weekly (v11270, 31 August
2026); ETPro exceeds 60,000. ClamAV halved its databases on 16 December
2025 — `main.cvd` ~163 MB → ~80 MB, `daily.cvd` ~62 MB → ~22 MB — largely
to keep the matcher's working set in cache.

> **Java dev note.** There is no Aho-Corasick in the JDK. Options: write
> it (~80 lines — the version benchmarked above);
> `org.ahocorasick:ahocorasick`, fine to a few thousand short patterns;
> `org.apache.lucene.util.automaton` if you want determinisation and
> minimisation; or Panama bindings to Vectorscan for line-rate work. Do
> **not** loop `contains()` over a `List<String>` — the measured penalty
> at k = 5,000 is 239×. And if you are tempted by
> `String.matches("(a|b|c|…)")` with 5,000 alternatives, read §12 first.

---

## 8. Bitap: matching inside a register

Bitap (Baeza-Yates and Gonnet 1992) represents "which prefixes of `P`
currently match a suffix of the text read so far" as a **bitmask**, and
advances it with one shift and one OR.

```
  R = (R << 1) | mask[ T[i] ]
  match if bit (m−1) of R is 0
```

**Read it as:** shift the "how far into the pattern am I" bitmap up one
position (everything advances one character), then force to 1 — to *not
matching* — every position whose pattern character differs from the byte
just read.

- `R` — state word; bit `j` clear means `P[0..j]` matched.
- `mask[c]` — precomputed per byte: bit `j` is 0 iff `P[j] == c`.
- `<<` — left shift; the incoming 0 seeds a fresh attempt at every
  position, which is why bitap needs no restart logic at all.

**Two operations per text byte, regardless of `m`** — as long as
`m ≤ wordsize`. On 64-bit hardware that covers most real patterns.

**Approximate bitap (Wu–Manber 1992).** Keep `k+1` state words, one per
error budget; the recurrence adds one term per edit operation:

```
  R_d' = ( (R_d << 1) | mask[c] )     ← match / substitute
       & (  R_{d−1} << 1 )            ← deletion in text
       & (  R_{d−1} )                 ← insertion in text
       & (  R_{d−1}' << 1 )           ← substitution
```

**Read it as:** you reach edit distance `d` here either by matching
exactly from a `d`-error state, or by paying one edit from a
`(d−1)`-error state via insertion, deletion or substitution.

- `R_d` — state for "at most `d` errors", previous position; `R_d'` —
  same word at the current position.
- `k` — error budget; total cost `O(k·n/w)` words, `w` = word size.

This is `agrep -k`, and its descendant `TRE` (the engine behind R's
`agrep()`).

```
  BITAP: WHEN IT WINS
  ══════════════════════════════════════════════
   m ≤ 64, k ≤ 3, one pattern     → excellent
   m ≤ 64, exact, streaming       → excellent
   m > 64                          → falls apart
   many patterns                   → use AC (§7)
   k large / long sequences        → use DP (§9)
```

> **Java dev note.** Java has no unsigned 64-bit type, but bitap does not
> need one: `long` with `>>>` where a logical shift is required is
> exactly right, and `Long.numberOfTrailingZeros` is an intrinsic. The
> Myers variant in §9.4 is measured here at **192 MB/s** on the JVM —
> one of the rare cases where hand-written Java beats calling a library,
> because there is no allocation and no bounds check in the hot loop.

---

## 9. Edit distance: the DP, and how to stop paying for it

### 9.1 The recurrence, derived

Look at the last character of each string. There are exactly four ways an
optimal alignment can end.

```
   D[i][j] = min of:
       D[i−1][j]   + 1              (delete A[i−1])
       D[i][j−1]   + 1              (insert B[j−1])
       D[i−1][j−1] + 0  if A[i−1] == B[j−1]   (match)
       D[i−1][j−1] + 1  if A[i−1] != B[j−1]   (substitute)

   base: D[i][0] = i     D[0][j] = j
```

**Read it as:** the cheapest alignment of `A`'s first `i` characters with
`B`'s first `j` is the cheapest of four moves, each shrinking the problem
by one character on one side or both.

- `D[i][j]` — edit distance between `A[0..i−1]` and `B[0..j−1]`; the
  table is `(n+1) × (m+1)`.

Correctness is an exchange argument: any optimal edit script can be
reordered so its last operation touches the last characters, and those
four cases are exhaustive.

```
   D for "kitten" → "sitting"   (verified)
   ═══════════════════════════════════
          ε  s  i  t  t  i  n  g
      ε   0  1  2  3  4  5  6  7
      k   1  1  2  3  4  5  6  7
      i   2  2  1  2  3  4  5  6
      t   3  3  2  1  2  3  4  5
      t   4  4  3  2  1  2  3  4
      e   5  5  4  3  2  2  3  4
      n   6  6  5  4  3  3  2  3

   D = 3 :  k→s (sub), e→i (sub), +g (insert)
```

Trace the diagonal of 1s from `D[2][2]`: that is `itt` aligning with
`itt` at zero cost, which is why the answer is 3, not 4.

### 9.2 Space: two rows, and Hirschberg

The recurrence reads only row `i−1`, so two rows give the *distance* in
`O(min(n,m))` space. If you need the actual **alignment** (a diff, a
merge), Hirschberg (1975) gets it in the same space at `2×` the time:

```
   HIRSCHBERG
   ══════════════════════════════════════════════
   1. split A at its midpoint  i* = n/2
   2. forward DP  row for A[0..i*)  vs all of B
   3. backward DP row for A[i*..n)  vs reverse B
   4. j* = argmin_j ( fwd[j] + bwd[m−j] )
      ⇒ the optimal alignment crosses (i*, j*)
   5. recurse on the two halves
```

**Read it as:** one forward row plus one backward row are enough to know
where the optimal path crosses the middle row — their sum is minimised
exactly at the crossing column `j*`. Time `2·n·m` (the series
`nm + nm/2 + …`), space `O(m)`.

### 9.3 Banding: pay only for the answer you need

If you only care whether the distance is `≤ k`, restrict the DP to a
diagonal band of width `2k+1`: any path leaving the band has already used
more than `k` edits, since each off-diagonal step costs 1.

```
   BANDED DP,  k = 2
   ══════════════════════════════════════════
        j →
    i   █ █ █ · · · · · ·
    ↓   █ █ █ █ · · · · ·
        █ █ █ █ █ · · · ·
        · █ █ █ █ █ · · ·
        · · █ █ █ █ █ · ·
        · · · █ █ █ █ █ ·
        · · · · █ █ █ █ █

    cells:  O(n · k)  instead of  O(n · m)
```

Ukkonen (1985) doubles `k` until the answer fits, giving `O(n · d)` for
the *true* distance `d` — output-sensitive, and fast exactly when the
strings are similar, which is the case you usually have.

```
  MEASURED: full DP vs banded (k = 64), JDK 21
  random strings over {a,b,c,d}, ~2% mutated
  (measured here, September 2026)
  ═══════════════════════════════════════════════════
    n      full DP     banded k=64   speed-up   dist
   ─────────────────────────────────────────────────
     500    0.533 ms     0.158 ms      3.4×       8
    1000    2.139 ms     0.369 ms      5.8×      18
    2000    8.503 ms     0.754 ms     11.3×      29
    4000   33.911 ms     1.717 ms     19.8×      56
```

Both columns return the same distance — the band is safe because the true
distance stayed under 64. The asymptotics are visible in four rows: full
DP quadruples per doubling, banded merely doubles. At n = 100,000 the gap
would be ~500×.

> **The failure mode.** If the true distance exceeds the band, banded DP
> returns `k+1` — "further than `k`", not a wrong number. Safe *only if*
> your code treats `k+1` as "unknown, ≥ k+1". Comparing
> `banded(a,b,2) <= 2` is correct; **ranking results by the raw banded
> value is not**. This is the most common bug in fuzzy-match code.

### 9.4 Bit-parallel Levenshtein (Myers 1999)

Adjacent cells in a Levenshtein column differ by exactly `−1`, `0` or
`+1`. So a column can be encoded as **two bit-vectors** — `Pv` (where the
delta is +1) and `Mv` (where it is −1) — and the whole column update
becomes a handful of word operations, including one **addition** whose
carry propagation does the job the DP's minima do.

```
  Myers' column update  (m ≤ 64 in one word)
  ═══════════════════════════════════════════════
    Eq = peq[c]                    ← chars equal to c
    Xv = Eq | Mv
    Xh = (((Eq & Pv) + Pv) ^ Pv) | Eq     ← the carry
    Ph = Mv | ~(Xh | Pv)
    Mh = Pv & Xh
    if Ph & mask: score++
    if Mh & mask: score--
    Pv = (Mh<<1) | ~(Xv | (Ph<<1))
    Mv = (Ph<<1) & Xv
```

**Read it as:** the previous column's vertical deltas plus a bitmap of
which pattern positions equal the current text character determine this
column's horizontal deltas, and the single `+` is what makes minima
propagate across the whole column at once.

- `peq[c]` — bitmap of positions `j` where `P[j] == c`, precomputed.
- `Pv`, `Mv` — vertical delta bitmaps (+1, −1); `Ph`, `Mh` — horizontal.
- `mask` — the single bit at position `m−1`, the bottom cell, which
  carries the running edit distance.

Cost `O(⌈m/w⌉)` per text character: for `m ≤ 64`, **approximate matching
at the price of exact matching**.

```
  MEASURED: Myers bit-parallel, m = 31, over 1.17 MB
  (measured here, September 2026)
  ══════════════════════════════════════════════════
    Myers (JDK 21, Arm N1)      6.09 ms   →  192 MB/s
    equivalent full DP cells    36.4 M    →  ~77 ms
    speed-up                                 ~12.6×
```

This is the algorithm inside **edlib** and inside most modern read
aligners' verification stage.

### 9.5 Variants, and the OSA trap

| Variant | Allows | Watch out |
|---|---|---|
| Levenshtein | ins, del, sub | the default |
| LCS / indel | ins, del only | sub = 2 edits; used by diff |
| Damerau-Levenshtein | + adjacent transposition | true form is O(nm) + σ table |
| OSA (restricted) | + transposition, no reuse | **not a metric** |
| Hamming | sub only, equal lengths | O(n); LSH buckets |

**The trap.** Almost every library labelled "Damerau-Levenshtein" is
actually **OSA** (optimal string alignment), which forbids editing a
substring twice — and OSA violates the triangle inequality:
`OSA("CA","ABC") = 3` while `OSA("CA","AC") = 1` and
`OSA("AC","ABC") = 1`. Feed OSA distances into a BK-tree, a metric index
or any clustering algorithm that assumes a metric and you get silently
wrong neighbourhoods. Lucene's `FuzzyQuery` documents this precisely: its
default is "Damerau-Levenshtein (optimal string alignment)".

### 9.6 Levenshtein automata: fuzzy lookup without DP

For "which of my 2M terms are within 2 edits of `recieve`?", DP against
2M terms is 2M × ~50 cells. Schulz and Mihov (2002) instead build a
**deterministic automaton accepting exactly the strings within distance
`k` of the query**, and intersect it with the term dictionary's own
automaton (in Lucene, an FST).

```
   LEVENSHTEIN AUTOMATON,  k = 1,  query "cat"
   ════════════════════════════════════════════
    states track (position in query, errors used)

     (0,0) ──c──► (1,0) ──a──► (2,0) ──t──► (3,0) ✓
       │  ╲         │  ╲         │  ╲
       │   ╲ any    │   ╲        │   ╲
       ▼    ▼       ▼    ▼       ▼    ▼
     (0,1)(1,1) → (1,1)(2,1) → (2,1)(3,1) ✓

    accepted: cat, at, ct, ca, bat, cot, cats, …
```

The automaton depends only on query and `k`, not on dictionary size, and
the intersection walks only FST branches that can still reach an
accepting state. That is why Lucene's `FuzzyQuery` is interactive, and
why it caps `maxEdits` at **2**: at `k = 3` the automaton matches too
much of the term dictionary to be a filter.

> **Java dev note.** Lucene ships this as
> `org.apache.lucene.util.automaton.LevenshteinAutomata` behind
> `FuzzyQuery(term, maxEdits, prefixLength, …)`. The parameter that
> decides your latency is `prefixLength`: it forces the first `p`
> characters to match exactly, pruning the FST walk to one subtree.
> `FuzzyQuery("recieve", 2, 0)` scans an enormous slice of the term
> dictionary; `FuzzyQuery("recieve", 2, 3)` scans the `rec` subtree. Set
> `prefixLength ≥ 1` in every production fuzzy query you own.

---

## 10. Sequence alignment: the same DP, with a scoring model

Edit distance says *how far apart*. Alignment says *how they line up, and
which correspondence is most plausible*. Same table, three changes:
maximise a score, allow arbitrary per-pair scores, change the boundaries.

```
   THE THREE ALIGNMENT MODES
   ═══════════════════════════════════════════════════

   GLOBAL  (Needleman-Wunsch, 1970)
     init:  D[i][0] = i·gap,  D[0][j] = j·gap
     answer at D[n][m]      "align the whole of both"

   LOCAL   (Smith-Waterman, 1981)
     init:  D[i][0] = D[0][j] = 0
     cell:  max(0, …)       ← a zero floor
     answer = max over ALL cells
                            "best substring pair"

   SEMI-GLOBAL / overlap
     free gaps at one or both ends
                            "does A end where B begins?"
```

**Read it as:** where the alignment may start and stop for free is the
*only* structural difference. Global pays for every leading and trailing
gap; local pays for none and resets to zero rather than going negative;
semi-global picks one end.

- `gap` — penalty per gap character (negative in a scoring model).
- `D[i][j]` — best *score*, not best cost.

### 10.1 Affine gaps (Gotoh 1982)

A 12-character insertion is one event, not 12. Linear gap penalties
over-charge it. Affine gaps charge `open + extend·(len−1)`, which needs
**three** matrices:

```
   M[i][j] — best score ending with A[i] aligned to B[j]
   X[i][j] — best score ending with a gap in B (deletion)
   Y[i][j] — best score ending with a gap in A (insertion)

   M[i][j] = s(A[i],B[j]) + max( M[i−1][j−1],
                                 X[i−1][j−1],
                                 Y[i−1][j−1] )
   X[i][j] = max( M[i−1][j] − open,  X[i−1][j] − extend )
   Y[i][j] = max( M[i][j−1] − open,  Y[i][j−1] − extend )
```

**Read it as:** track separately whether you are currently *inside* a
gap, because continuing one is cheaper than starting one, and a single
matrix cannot remember that.

- `s(a,b)` — substitution score (BLOSUM62 for proteins, `+1/−1` for text).
- `open`, `extend` — gap-open and gap-extend; typical protein values 11
  and 1. Still `O(n·m)` time, `3×` memory; Gotoh's contribution was
  avoiding `O(n·m·L)` for gap length `L`.

### 10.2 The wavefront algorithm — the real 2020s change

Classic alignment costs `O(n·m)` regardless of similarity: two nearly
identical 100 kb sequences cost the same as two random ones. **WFA**
(Marco-Sola et al., *Bioinformatics* 2021) turns the DP on its side: it
iterates over **scores**, recording for each score `s` and diagonal `d`
the furthest point reachable.

```
   CLASSIC DP            WAVEFRONT
   ═════════════         ══════════════════════════
   fill n×m cells        for s = 0, 1, 2, …:
   read D[n][m]            extend along each diagonal
                           (free, exact matches)
   O(n·m) always           expand by one edit
                         stop when a diagonal reaches
                         the corner
                           O(n·s) time, O(s²) space
```

**Read it as:** if the sequences are similar the optimal score `s` is
small, so you touch only `s` wavefronts of `O(s)` diagonals — cost
depends on how *different* they are, not how *long*.

- `s` — the optimal alignment score (edit distance, or gap-affine cost).
- `d` — diagonal index `i − j`; a wavefront is one array over `d` holding
  the furthest-reaching `i` at score `s`.

WFA2-lib (the maintained reference as of September 2026) supports indel,
edit, gap-linear, gap-affine and dual-affine costs and implements
minimap2's Z-drop heuristic to abort runaway alignments; GPU ports
(eWFA-GPU) report 3–9× over a 20-core CPU WFA baseline.

**The honest caveat**, from practitioners: WFA is `O(n·s)`; edlib's
banded Myers is `O(n·s/w)` with `w = 64`. When `s` approaches `n` —
genuinely dissimilar sequences — **edlib wins**, because bit-parallelism
gives it a 64× constant that WFA's asymptotics cannot overcome. Use WFA
when you expect similarity; bit-parallel banded DP when you do not know.

### 10.3 SIMD alignment, and the diff connection

Farrar's **striped Smith-Waterman** (2007) lays the query out so the
dependency between adjacent cells falls outside the SIMD lane, doing 8–16
cells per instruction with a fix-up loop for the rare cross-lane carry
(`parasail`, `SSW`). Every read aligner uses one for final verification.

> **`git diff` is an alignment problem.** Myers' `O(ND)` diff (1986) is
> exactly the wavefront idea applied to LCS: search increasing `D` and
> track furthest-reaching paths per diagonal. Git's default is Myers;
> `--histogram` prefers unique lines as anchors; `--patience` builds on
> the longest increasing subsequence of unique common lines. When a diff
> looks "wrong" — a moved function shown as two unrelated hunks — you are
> seeing an alignment optimal by edit count but not by meaning.
> `--histogram` usually fixes it.

> **Java dev note.** `java-diff-utils` implements Myers; JGit implements
> both, with `org.eclipse.jgit.diff.HistogramDiff` the default since
> JGit 2.x because it is faster and produces better hunks. Building a
> code-review tool or a CRDT merge on the JVM? Read `HistogramDiff` — it
> is ~300 lines and teaches more about practical alignment than any paper.

---

## 11. Regular expressions: two engines, two universes

### 11.1 Thompson's construction (1968)

Thompson's CACM 11(6) paper gives a mechanical regex → NFA translation
with two properties that matter: **at most 2 states per regex character**,
and **exactly one start and one accept state per fragment**, which is
what makes the rules compose.

```
   THOMPSON FRAGMENTS
   ═══════════════════════════════════════════════════

   literal  a          ┌───┐  a   ┌───┐
                       │ s │─────►│ f │
                       └───┘      └───┘

   concat   AB         [ A ]──ε──►[ B ]

   alternate A|B            ┌─ε─►[ A ]─ε─┐
                       ┌───┐            ┌───┐
                       │ s │            │ f │
                       └───┘            └───┘
                            └─ε─►[ B ]─ε─┘

   star     A*              ┌────ε────┐
                            │         ▼
                       ┌───┐ ε  ┌───┐ ┌───┐
                       │ s │───►[ A ]─►│ f │
                       └───┘     │     └───┘
                            ▲    │
                            └─ε──┘

   plus     A+  =  A A*        opt  A?  =  A | ε
```

- `ε` (epsilon) — the empty transition: change state without consuming a
  character. Fragments are glued with these.

An `r`-character regex compiles to `O(r)` states. That bound makes
everything downstream possible.

### 11.2 Simulating it: the set-of-states trick

```
   clist = ε-closure({ start })
   for each character c in text:
       nlist = ∅
       for each state s in clist:
           nlist |= ε-closure( δ(s, c) )
       clist = nlist
   accept if accept-state ∈ clist
```

**Read it as:** instead of trying one path and backing up, carry every
live path forward at once; the live set is bounded by the NFA's state
count, so each character costs `O(states)` at worst.

- `δ` (delta) — the transition function; `δ(s, c)` is the set of states
  reachable from `s` on character `c`.
- `ε-closure(S)` — all states reachable from `S` by ε-transitions alone.

**Complexity `O(n · r)`.** No exponent; no input makes it worse. Memoise
the state sets — cache `set × byte → set` — and you have a **lazy DFA**:
`O(n)` amortised with a bounded, flushable cache. That is exactly what
RE2, Go's `regexp` and Rust's `regex` do.

### 11.3 The other universe: backtracking

Perl, PCRE, Python `re`, `java.util.regex`, JavaScript, .NET by default,
and Ruby use a **backtracking** engine: a recursive-descent walk of the
regex tree that tries alternatives in order and undoes on failure.

| Feature | NFA/DFA engines | Backtracking |
|---|---|---|
| Linear-time guarantee | yes | **no** |
| Backreferences `\1` | no (not regular) | yes |
| Lookahead / lookbehind | limited or none | yes |
| Atomic / recursive groups | no | yes |
| Memory | bounded DFA cache | O(depth) stack |

Backreferences are the honest reason: `(a+)\1` is not a regular language,
so no finite automaton recognises it. The moment a dialect promises
backreferences it has promised search — and search can be exponential.

> **Key idea.** "Regular expression" in a textbook and "regular
> expression" in your `pom.xml` are different objects. The first is a
> notation for regular languages, recognisable in `O(n)` and constant
> space. The second is a small backtracking programming language whose
> worst case is exponential. Every ReDoS incident is someone assuming the
> first while running the second.

---

## 12. Catastrophic backtracking: a real DoS vector, measured

### 12.1 The condition

Exponential blow-up needs **ambiguity**: two or more distinct ways to
consume the same substring, nested under a quantifier, followed by
something that fails.

```
   WHY  (x+x+)+y  EXPLODES ON  x^n
   ═══════════════════════════════════════════════════
   The inner (x+x+) can split a run of k x's as
     (1,k−1), (2,k−2), … (k−1,1)      → k−1 ways
   The outer + partitions the whole run of n x's into
   any number of such groups.
     ⇒ ≈ 2^n distinct paths
   Every path ends at the same place: no 'y'. FAIL.
   A backtracking engine tries EVERY ONE.

   THREE SHAPES TO GREP FOR
   ───────────────────────────────────────────────────
   1. NESTED QUANTIFIER      (a+)+  (a*)*  (a{1,9})+
   2. QUANTIFIED ALTERNATION with overlapping branches
                             (a|ab)+   (\w|\d)+
   3. ADJACENT QUANTIFIERS on overlapping classes
                             a*a*   \d+\d+   .*.*
```

Cloudflare's was shape 3.

### 12.2 The reference incident: Cloudflare, 2 July 2019

```
  (?:(?:\"|'|\]|\}|\\|\d|(?:nan|infinity|true|false|null|
  undefined|symbol|math)|\`|\-|\+)+[)]*;?((?:\s|-|~|!|{}|
  \|\||\+)*.*(?:.*=.*)))
```

The lethal fragment is the tail `.*.*=.*`. Cloudflare's postmortem gives
the step counts: matching `.*.*=.*` against `x=xxxxxxxxxxxxxxxxxxxx` takes
**555 steps**; the non-matching variant `.*.*=.*;` takes **5,353** — and
the growth is quadratic in input length, evaluated on every HTTP request
on the network.

```
   TIMELINE (UTC, 2 July 2019)
   ══════════════════════════════════════════════
   13:31  PR merged
   13:37  tests green, TeamCity builds
   13:42  deploy begins  ──────────┐
   13:45  first PagerDuty alerts   │  CPU → ~100%
   14:00  WAF identified           │  globally
   14:07  WAF killed globally   ◄──┘
   14:09  traffic and CPU normal
   14:52  WAF re-enabled

   duration 27 minutes · ~80% of traffic lost
```

The engine was **PCRE** in a Lua WAF, "with no mechanism to protect
against a runaway expression". A CPU-budget guard that would have caught
it had been removed during an unrelated refactor weeks earlier.

**The fix and its measured payoff.** Cloudflare moved the WAF to an
**RE2-inspired DFA engine**, linear by construction. Their July 2020
write-up reports **40% lower average WAF request-processing time and 4.3%
lower edge CPU** — with the p95 and p99 outliers collapsing, exactly what
happens when you delete the exponential tail of a latency distribution.

### 12.3 Measured: Python versus Java, September 2026

Here the received wisdom is out of date, and measuring pays.

```
  MEASURED: /(x+x+)+y/ full-match against x^n + "!"
  CPython 3.10 re, Arm Neoverse-N1
  (measured here, September 2026)
  ══════════════════════════════════════════
       n = 14        0.52 ms
       n = 18        7.99 ms
       n = 22      126.19 ms
       n = 26    2,018.67 ms
       n = 30   32,479.67 ms   ← 31 bytes, 32 seconds

  MEASURED: same regex, Pattern.matches(), OpenJDK 21.0.12
  ══════════════════════════════════════════
       n = 10        0.29 ms
       n = 20        0.31 ms
       n = 30        0.28 ms
       n = 44        0.53 ms   ← no blow-up at all
```

Python is exactly 4× per two extra characters — textbook `2^n`. A
**31-byte string** burns half a minute of one core.

**Java did not explode.** Since **OpenJDK 9** (2016), `java.util.regex`
memoises the cursor positions at which a greedy repetition has already
failed, refusing to re-explore a `(node, position)` pair it already
refuted. That kills the classic exponential examples. Now read the two
caveats in the OpenJDK issue, and then the two tables below.

**Caveat 1 — memoisation is disabled when the pattern contains a
backreference.** Add one and 2016 evaporates:

```
  MEASURED: /(x+x+)+y(z)\2/ matches() on x^n + "!"
  OpenJDK 21.0.12  (measured here, September 2026)
  ══════════════════════════════════════════
       n = 10        0.17 ms
       n = 16        2.62 ms
       n = 20       22.79 ms
       n = 24      308.58 ms
       n = 28    4,838.84 ms
       n = 30   19,441.18 ms   ← 31 bytes, 19 seconds
```

The `(z)\2` is *dead code* — it can never match — but its presence turns
off the protection for the whole pattern.

**Caveat 2 — memoisation converts exponential into polynomial, not
linear.**

```
  MEASURED: polynomial ReDoS, OpenJDK 21.0.12
  (measured here, September 2026)
  ══════════════════════════════════════════════════
   /a*a*b/ .matches() on a^n + "c"
       n =  2,000        21.35 ms
       n = 10,000       523.94 ms
       n = 22,000     2,534.79 ms
       n = 38,000     7,565.53 ms   ← 38 KB → 7.6 s

   /(a+)+/ .matches() on a^n + "!"
       n =  2,000        66.98 ms
       n = 10,000     1,260.57 ms
       n = 26,000     8,586.62 ms   ← 26 KB → 8.6 s
```

Check the exponent: 38,000/2,000 = 19×, and 7,565/21.35 = 354 ≈ 19².
Clean `O(n²)`. A 38 KB request body — well under any default POST limit —
is 7.6 seconds of one core. Thirty concurrent requests and a 4-core pod
is gone.

> **Key idea.** "Java fixed ReDoS in 2016" is half true and dangerously
> so. Java **raised the exponent from 2^n to n²** for backreference-free
> patterns, converting a 30-byte kill into a 30-kilobyte kill. Against an
> attacker who can send 30 KB — anyone with a POST endpoint — nothing has
> been fixed. Against a pattern with a backreference, nothing changed.

### 12.4 It is not theoretical: CVE-2026-41848

**Spring Framework `AntPathMatcher`** — behind
`PathMatchingResourcePatternResolver`, older `HandlerMapping`
configurations, and a great deal of application code — translates
Ant-style wildcards into `java.util.regex` patterns and runs the
backtracking engine.

| Field | Value |
|---|---|
| CVE | CVE-2026-41848 |
| Component | `AntPathMatcher.match` / `matchStart` / `extractUriTemplateVariables` |
| Affected | 7.0.0–7.0.7, 6.2.0–6.2.18, 6.1.0–6.1.27, ≤ 5.3.48 |
| Fixed | 7.0.8, 6.2.19 (OSS); 6.1.28, 5.3.49 (enterprise) |
| Severity | Low — AV:N/AC:H/PR:N/UI:N/S:U/C:N/I:N/A:L |

The subtlety worth internalising: Spring never documented the **pattern**
argument as untrusted. Applications routing a user-supplied string into
the `pattern` position — a tenant-configured routing rule, a dynamic ACL,
a search filter — inherit the ReDoS. Nobody thought they were compiling
attacker input into a regex. They were.

> **Java dev note.** Grep your codebase now for `Pattern.compile(` with a
> non-constant argument, and for `AntPathMatcher`, `PathMatcher`,
> `String.matches(`, `String.split(` and `String.replaceAll(` with a
> non-constant first argument. Every hit is a place a user can hand you a
> regex. Companion doc:
> [Security for Java and Spring](../../Security-Engineering/Part-4-Practice/26-Security-for-Java-and-Spring.md).

### 12.5 The mitigation ladder

```
   RUNG 5   Different engine: RE2/J, or a DFA
            → linear time, guaranteed, no backrefs
   RUNG 4   Hard timeout: interruptible CharSequence
            → bounded work per match, engine-agnostic
   RUNG 3   Bound the input: length cap before matching
            → turns O(n²) into a constant
   RUNG 2   Possessive / atomic:  a++   (?>a+)
            → removes the backtracking choice point
   RUNG 1   Rewrite the regex to be unambiguous
            → free, but you have to be right
```

**Rung 1 — rewrite.** `a*a*b` → `a*b`. `(a+)+` → `a+`. `(\w|\d)+` → `\w+`
(since `\d ⊂ \w`). `.*.*=.*` → `[^=]*=.*`. The principle: at every
position, exactly one branch should be able to consume the next
character.

**Rung 2 — possessive quantifiers and atomic groups.** `a++` matches
greedily and **never gives back**; `(?>a+)` does the same for a group.
`(a++)+b` cannot blow up: the inner group refuses to hand characters
back, so there is one partition to try. The cost is semantic — a
possessive quantifier can turn a matching pattern into a non-matching
one. Test both ways.

**Rung 3 — bound the input.** `if (input.length() > 4096) return false;`
is the highest-value line of code you will write today. Quadratic on
4 KB is ~16M operations, tens of milliseconds; quadratic on 4 MB is
hours. It does **not** save you from exponential patterns — 2^30 at 31
bytes ignores any sane length cap.

**Rung 4 — a hard timeout.** `java.util.regex` has no timeout parameter
(the request is JDK-8260688, still a draft JEP as of September 2026). The
standard workaround exploits the fact that `Matcher` calls `charAt`
inside the backtracking loop, so any pattern — including a 2^n one — can
be bounded from outside the engine:

```java
/** Delegating CharSequence; throws past a deadline. */
final class DeadlineCharSequence implements CharSequence {
    private final CharSequence inner;
    private final long deadlineNanos;
    private int ticks;

    DeadlineCharSequence(CharSequence s, Duration budget) {
        this.inner = s;
        this.deadlineNanos = System.nanoTime()
                           + budget.toNanos();
    }
    @Override public char charAt(int i) {
        if ((++ticks & 0x3FF) == 0            // every 1024
            && System.nanoTime() > deadlineNanos) {
            throw new RegexTimeoutException();
        }
        return inner.charAt(i);
    }
    // length(), subSequence(), toString() delegate to inner
}
```

Used as `pattern.matcher(new DeadlineCharSequence(input, ofMillis(50)))`.
The `& 0x3FF` mask keeps `System.nanoTime()` (~25 ns) off the hot path.
A hack; it works; ship it today and do rung 5 next quarter.

> **Do not** reach for a watchdog thread with `Thread.stop()` — removed
> in JDK 20 — and know that `Thread.interrupt()` does **not** interrupt a
> running `Matcher`; the engine never checks the flag. Virtual threads do
> not help either: a backtracking match is CPU-bound and never yields, so
> it pins its carrier. On Loom-era services, one ReDoS request can starve
> a whole `ForkJoinPool` carrier.

**Rung 5 — a linear-time engine.** `com.google.re2j:re2j` (1.8, current
as of September 2026) is a pure-Java RE2 port with a near drop-in
`Pattern`/`Matcher` API:

```java
// import com.google.re2j.Pattern;  NOT java.util.regex
Pattern p = Pattern.compile("(x+x+)+y");
boolean ok = p.matcher(hostile).matches();   // O(n), always
```

You give up backreferences, lookaround, possessive quantifiers and atomic
groups. You gain an unconditional linear bound. For any regex that comes
from configuration, a tenant or a rules file, that is the right trade.
**OWASP's Core Rule Set made exactly this decision**: CRS 4 is authored
to be RE2-compatible, so identical rules run under ModSecurity/PCRE and
under Coraza (Go, RE2 semantics) — Coraza passes 100% of the CRS v4 test
suite. CRS 4.28.0 shipped 2 July 2026; 4.25.0 is the v4 line's first LTS.

Other engines with the same guarantee, as of September 2026: **Go**
`regexp` (RE2, always linear), **Rust** `regex` 1.13.1 (15 July 2026,
>1.1e9 downloads), and **.NET** `RegexOptions.NonBacktracking` (since
.NET 7 — a DFA, `O(n)`, rejects patterns whose estimated NFA exceeds
10,000 nodes by default via `REGEX_NONBACKTRACKING_MAX_AUTOMATA_SIZE`,
and silently ignores `RegexOptions.Compiled`).

### 12.6 Debugging recipe: is this request a ReDoS?

```
   FIELD DIAGNOSIS
   ═══════════════════════════════════════════════════
   SYMPTOM   one core at 100%, others idle; bimodal
             latency (fast p50, absurd p99); no I/O wait;
             no GC pressure; heap flat.

   STEP 1    jstack <pid>  ×3, ten seconds apart.
             Look for the same thread parked in
               java.util.regex.Pattern$Curly.match0
               java.util.regex.Pattern$GroupCurly.match0
               java.util.regex.Pattern$Loop.match
             Same frame, three dumps → backtracking.
             Fastest signal in production, no new tools.

   STEP 2    async-profiler -e cpu -d 30
             One tall Pattern tower is conclusive.

   STEP 3    Which regex? There is no JVM flag. Log a
             pattern id at compile time and correlate it
             with the request in flight on that thread.

   STEP 4    Reproduce offline: feed the pattern x^n for
             n = 10..40 with matches(), and time it.
             4× per +2 chars   → exponential
             4× per 2× n       → quadratic

   STEP 5    Static scan the repo, including fixtures and
             config files:
               semgrep --config p/redos
               CodeQL  java/redos
```

---

## 13. Practical fast matching: SIMD, Teddy, Hyperscan

At 10–100 Gbps the algorithm stopped being the bottleneck around 2005.
What matters is instructions per byte and cache behaviour.

### 13.1 The SIMD literal primitive

```
   SIMD SUBSTRING SEARCH ("generic SIMD" / memchr style)
   ═══════════════════════════════════════════════════════
   pattern "algorithm" (m=9), 1 MB haystack

   1. broadcast first byte 'a' into a vector      (1 insn)
      broadcast last  byte 'm' into a vector      (1 insn)

   2. load 32 haystack bytes at offset i          (1 insn)
      load 32 haystack bytes at offset i+8        (1 insn)

   3. cmpeq both, AND, movemask                   (3 insn)
      → a 32-bit mask; each set bit is a candidate
        where BOTH first and last byte agree

   4. per set bit: memcmp the middle 7 bytes
      (rare: ~1/65536 of positions on random data)

   ~7 instructions per 32 bytes ≈ 0.22 insn/byte
```

The first-byte/last-byte trick (Muła) is why `memchr`-family code beats
Boyer-Moore in practice despite doing strictly more comparisons:
**Boyer-Moore skips bytes but processes them one at a time; SIMD
processes 32 at a time and skips none.** 32 bytes per iteration beats a
shift of 18. This is `memchr::memmem` in Rust, the guts of `ripgrep`, and
why `grep` runs at GB/s on modern hardware.

### 13.2 Teddy: SIMD multi-literal matching

Aho-Corasick's problem was the 18 MB table (§7.3). Teddy's answer for
*small* literal sets: build no table at all.

```
   TEDDY, in one picture
   ═══════════════════════════════════════════════════
   Split each byte into two nibbles (4 bits each).
   Build two 16-entry lookup tables, one per nibble
   position. Entry k is a bitmask of which of the ≤8
   "buckets" of literals could start with a byte whose
   nibble is k.

     lo_table[16]   hi_table[16]     8 bits per entry

   Per 16 bytes of haystack:
     1. PSHUFB lo_table by (bytes & 0x0F)   ← 1 insn
     2. PSHUFB hi_table by (bytes >> 4)     ← 2 insn
     3. AND the two results                 ← 1 insn
        → nonzero lane = a bucket might start here

   Repeat for byte positions 2 and 3 with a shift, AND
   together → candidates where 3 consecutive bytes are
   consistent with some literal. Verify by memcmp. Rare.
```

**Read it as:** `PSHUFB` is a 16-way parallel table lookup in one
instruction; Teddy abuses it as sixteen simultaneous Aho-Corasick
transitions, at the cost of distinguishing only 16 values per nibble and
8 buckets of literals.

- *bucket* — a group of literals sharing one mask bit; collisions cause
  spurious candidates, resolved by verification.
- `PSHUFB` — x86 SSSE3 byte shuffle; `TBL`/`TBX` on Arm NEON.

Teddy handles roughly **2–300 literals** (Geoff Langdale, Hyperscan's
author, gives that range). Above it, Hyperscan uses **FDR**, which
matches a character against many literals in about 3 SIMD operations via
a bit-sliced bucketed shift-or; the 2021 ICPP Teddy paper reports Teddy
covering up to 64 characters against small literal sets in ~16 SIMD
operations against FDR's per-byte model. Single literals get **Noodle**,
the plain SIMD memmem of §13.1.

Rust's `aho-corasick` implements Teddy as a **prefilter**: find candidate
positions with Teddy, run the real automaton only there. `ripgrep` and
the `regex` crate get this free — which is why `rg` often beats `grep` by
5–10× on multi-pattern searches.

### 13.3 Hyperscan: decompose, then match

```
   HYPERSCAN PIPELINE
   ═══════════════════════════════════════════════════
   compile time
   ────────────
     10,000 regexes
        │
        ├─ decompose each into
        │    (literal factors) + (residual NFA graph)
        │    e.g.  /GET\s+\/[a-z]{3,10}\.php/
        │       →  literal ".php"  +  small NFA
        │
        ├─ literals → Teddy / FDR / Noodle
        └─ residual graphs → bit-sliced NFA / DFA engines

   run time
   ────────
     bytes ──► literal engine (SIMD, all patterns)
                    │ candidate
                    ▼
               residual NFA for just that pattern
                    │ confirmed
                    ▼
               callback( id, from, to )
```

Two consequences to carry away:

1. **A regex with no literal factor is a performance bug.** `/[a-z]+/`
   has nothing to anchor on, so the NFA runs over every byte. That is why
   IDS rules are required to carry a `content:` string and why Suricata
   warns when a rule's fast-pattern is too short or generic.
2. **Streaming mode.** `hs_scan_stream` matches patterns spanning packet
   boundaries while holding only `O(states)` bytes of stream state, never
   the packets — the KMP never-backs-up property of §4, generalised to
   thousands of regexes. It is the single feature that makes Hyperscan
   usable in a NIDS.

**The licensing reality, as of September 2026.** Intel moved Hyperscan to
a proprietary licence at 5.5; the last BSD release is **5.4**.
**Vectorscan** (VectorCamp) is the maintained BSD fork of 5.4 — Arm
NEON/SVE/SVE2 and PowerVSX, a SIMDe backend since 5.4.12, Arm fat-runtime
dispatch — and explicitly declines to chase the 5.5+ API. Suricata's docs
state that Hyperscan is x86-only and "for ARM processors, vectorscan is a
drop-in replacement". On Graviton or Ampere — which, on this document's
own Arm host, is the realistic case — **Vectorscan is the only option**,
and a good one.

> **Java dev note.** There is no Hyperscan on the JVM and there will not
> be. In order of how much you should want them: **(1)** keep patterns
> literal and let `String.indexOf` do the work — 1,454 MB/s here, 20× the
> throughput of the 5,000-pattern Aho-Corasick in §7.3. **(2)**
> Aho-Corasick with a double-array trie for a few thousand literals.
> **(3)** RE2/J for untrusted regexes — roughly 2–5× slower than
> `java.util.regex` on benign input, in exchange for never being 10^6×
> slower on hostile input. **(4)** Panama (`java.lang.foreign`, final
> since JDK 22) to call Vectorscan: a real option now that `Linker` and
> `MemorySegment` are stable, far less painful than JNI, but you own the
> native dependency, the fat-runtime dispatch and the crash surface.
> Do not reach for (4) below ~10 Gbps.

---

## 14. Choosing: the decision table

```
   PICK YOUR MATCHER
   ═══════════════════════════════════════════════════
   1 literal, trusted text   → indexOf/memmem  §3,§13.1
   1 literal, streaming      → KMP             §4
   1 literal, long, big σ    → Horspool        §5.4
   1 literal, hostile, small σ → KMP / Two-Way §4,§5.4
   k ≤ ~100, latency critical → Teddy prefilter §13.2
   k in the thousands        → Aho-Corasick+DAT §7
   k literals, same length   → Rabin-Karp+set  §6
   fuzzy, m ≤ 64, k ≤ 3      → Myers / bitap   §8,§9.4
   fuzzy dictionary, k ≤ 2   → Lev. automaton  §9.6
   fuzzy, long SIMILAR       → WFA             §10.2
   fuzzy, long DISSIMILAR    → banded edlib    §9.3
   regex YOU wrote, trusted  → j.u.regex + cap §12.5
   regex from config/tenant  → RE2/J, Go, Rust §12.5
   thousands of regexes      → Vectorscan      §13.3
```

| Algorithm | Time | Space | Wins when |
|---|---|---|---|
| Naive | O(nm) | O(1) | m tiny, σ large, n small |
| KMP | O(n+m) | O(m) | streaming, no backup |
| Boyer-Moore | O(n/m)…O(nm) | O(m+σ) | long pattern, prose |
| Rabin-Karp | O(n+m) exp. | O(1) | hash reused elsewhere |
| Aho-Corasick | O(n+z) | O(states·σ) | k in the thousands |
| Bitap / Myers | O(n·⌈m/w⌉) | O(σ) | fuzzy, m ≤ 64 |
| Thompson NFA | O(n·r) | O(r) | untrusted regex |
| Backtracking | O(2^n) | O(r) | backrefs required |

## 15. Production checklist

- [ ] Do you know `k` (patterns) and `n` (bytes/sec)? Write both down.
- [ ] Is the **text** attacker-controlled? Then worst case is the only
      case — Boyer-Moore's O(nm) and every backtracking regex are out.
- [ ] Is the **pattern** attacker-controlled? Then RE2/J or equivalent,
      not `java.util.regex`, no exceptions.
- [ ] Have you measured against `String.indexOf`? A hand-written KMP was
      **3.7× slower** in §3.
- [ ] Multi-pattern: does the automaton fit in L2? `states × σ × 4`
      bytes. Past ~4 MB expect the 2.8× cliff measured in §7.3.
- [ ] Fuzzy: is your "Damerau-Levenshtein" actually OSA? If it feeds a
      metric structure that is a correctness bug (§9.5).
- [ ] Is there a length cap before every regex evaluation?
- [ ] Is there a per-match time budget (`DeadlineCharSequence` or an
      engine-native timeout)?
- [ ] Does CI run `semgrep p/redos` or CodeQL `java/redos` over the
      repo, including test fixtures and config files?
- [ ] Is there a runbook entry for "one core at 100%, jstack shows a
      `java.util.regex.Pattern` inner-class frame"?

```
   NUMBERS TO KEEP IN YOUR HEAD
   (Arm N1, JDK 21, September 2026 — your constants
    differ, the ratios do not)
   ═══════════════════════════════════════════════
   String.indexOf, 18-byte needle       1,454 MB/s
   hand-written KMP (JVM, byte[])         393 MB/s
   Aho-Corasick, 10 patterns              208 MB/s
   Aho-Corasick, 5,000 patterns            74 MB/s
   Myers bit-parallel fuzzy, m=31         192 MB/s
   Boyer-Moore inspections, m=18       0.089 per byte
   KMP comparisons, worst case          2.00 per byte
```

---

## 16. Summary: what you should now be able to explain

| Question | The answer in one line |
|---|---|
| Why is KMP not faster than naive on English? | Naive already averages ~1.02 cmp/byte; KMP's win is the guarantee, not the speed |
| What does π[j] mean? | Longest proper border of P[0..j] — the only place a new match can start inside what you matched |
| Why is Boyer-Moore sublinear, and when is it terrible? | Right-to-left reading licenses shifts up to m (measured 0.089 cmp/byte at m=18); many matches on a small alphabet undo it (measured 50 cmp/byte) |
| What modulus for Rabin-Karp? | 2^61−1. At q=101 you verify 1% of positions (measured: 10,973 spurious in 1.17 MB) |
| What is an Aho-Corasick failure link, and why does "she" also report "he"? | It is KMP's π lifted to a trie; outputs are unioned along the failure chain, and skipping that means missing overlapping signatures |
| Why does Aho-Corasick slow at 5,000 patterns? | The dense goto table hits 18 MB and leaves cache — measured 208 → 74 MB/s |
| Why is banded DP safe? | Leaving a band of width 2k+1 already costs more than k edits, so the optimum never leaves it |
| Why cap Lucene's maxEdits at 2? | The Levenshtein automaton for k=3 matches too much of the term dictionary to be a filter |
| Why is WFA fast? | It iterates over scores, not cells: O(n·s), so similar sequences are cheap |
| Why can't RE2 do backreferences? | (a+)\1 is not a regular language; no finite automaton recognises it |
| Why did Cloudflare fall over? | PCRE backtracking on `.*.*=.*` with no CPU guard; 27 minutes, ~80% of traffic |
| Did Java fix ReDoS? | It memoised failed positions in JDK 9: 2^n became n². Add a backreference and it is 2^n again (measured: 19 s at 31 bytes) |
| What is the one-line ReDoS mitigation? | A length cap. The real one is a linear-time engine |
| Why is Teddy faster than Aho-Corasick, and why does Hyperscan decompose regexes? | Teddy touches no table (two shuffles per 16 bytes, not a random access per byte); decomposition lets that literal engine filter 99.9% of bytes before any NFA runs |

**Where this goes next.**
[19 Advanced Graph Algorithms](19-Advanced-Graph-Algorithms.md) closes
Part 4's other half. It is a bigger jump than it looks, and the seam is
worth naming: an Aho-Corasick automaton **is** a graph, and its failure
links are a spanning forest over the trie — the BFS in §7.1 is the same
BFS you will run over a dependency graph. Strings were the special case
where the graph happened to be a line.

Backwards, [17 Suffix Arrays, Trees and Automata](17-Suffix-Structures.md)
is the complement to this whole document: when you *can* preprocess the
text instead of the pattern, an FM-index answers the same substring
question from a structure smaller than the text. The rule of thumb is
one line — **preprocess whichever side you will reuse.** Many patterns
over streaming text: this doc. Many queries over a fixed corpus: doc 17.

Two sideways links worth taking now:
[Hashing Theory](../Part-1-Probabilistic-and-Streaming/01-Hashing-Theory.md)
for why `2^61 − 1` and not `101`, and
[MinHash, SimHash and LSH](../Part-1-Probabilistic-and-Streaming/07-MinHash-SimHash-and-LSH.md)
for what happens when "approximately matching" moves from characters to
whole documents. The canonical ordering for the suite lives in
[the learning path](../00-README-and-Learning-Path.md).

---

## 17. References

**Exact matching.** Knuth-Morris-Pratt, SIAM J. Comput. 6(2), 1977 ·
Boyer-Moore, CACM 20(10), 1977, with Galil's O(n) fix, CACM 22(9), 1979 ·
Yao, SIAM J. Comput. 8(3), 1979 (the n·log_σ(m)/m bound) · Horspool,
SP&E 10(6), 1980 · Karp-Rabin, IBM J. Res. Dev. 31(2), 1987 ·
Aho-Corasick, CACM 18(6), 1975 · Crochemore-Perrin *Two-way
string-matching*, JACM 38(3), 1991 (behind glibc `memmem`) · Aoe,
double-array trie, IEEE TSE 15(9), 1989 · Charras and Lecroq, *Handbook
of Exact String-Matching Algorithms*, 2004 — reference implementations,
including the good-suffix tables verified in §5.2.

**Approximate matching and alignment.** Baeza-Yates and Gonnet (shift-or)
and Wu-Manber (agrep), both CACM 35(10), 1992 · Myers bit-vector, JACM
46(3), 1999 · Ukkonen, Information and Control 64, 1985 · Hirschberg,
CACM 18(6), 1975 · Needleman-Wunsch, JMB 48, 1970 · Smith-Waterman, JMB
147, 1981 · Gotoh (affine gaps), JMB 162, 1982 · Farrar (striped SIMD
Smith-Waterman), Bioinformatics 23(2), 2007 · Myers *An O(ND) difference
algorithm*, Algorithmica 1(2), 1986 — the algorithm in `git diff` ·
Schulz and Mihov (Levenshtein automata), IJDAR 5(1), 2002 · Marco-Sola et
al. (WFA), Bioinformatics 37(4), 2021, reference implementation
`smarco/WFA2-lib` · Šošić and Šikić (edlib), Bioinformatics 33(9), 2017.

**Regular expressions.** Thompson, CACM 11(6), 1968 · Cox, *Regular
Expression Matching Can Be Simple And Fast* (2007) and the follow-ups at
swtch.com/~rsc/regexp/ — the clearest treatment of NFA simulation versus
backtracking in existence · Davis, Coghlan, Servant and Lee, *The impact
of ReDoS in practice*, ESEC/FSE 2018 · OWASP, *Regular expression Denial
of Service — ReDoS*.

**Fast matching systems.** Wang, Hong, Chang, Park, Langdale, Hu, Zhu,
*Hyperscan: A Fast Multi-pattern Regex Matcher for Modern CPUs*, NSDI
2019 · Zhu et al., *Teddy*, ICPP 2021, DOI 10.1145/3472456.3473512 ·
Langdale, *Hyperscan papers: Harry and Teddy*, branchfree.org, 29 June
2024 · Muła, *SIMD-friendly algorithms for substring searching*, 0x80.pl
· Gallant (BurntSushi), `aho-corasick` DESIGN.md and *Regex engine
internals as a library*, burntsushi.net/regex-internals.

**Systems, incidents and versions** *(verified September 2026)*

- Cloudflare, *Details of the Cloudflare outage on July 2, 2019* — the
  regex, the 555/5,353 step counts, the 27-minute timeline, ~80% traffic
  loss, the commitment to RE2 or Rust regex. de Moura, *Making the
  Cloudflare WAF 40% faster*, 1 July 2020 — 40% lower average processing
  time, 4.3% lower edge CPU after the PCRE → RE2-inspired migration.
- Spring advisory **CVE-2026-41848** — ReDoS in `AntPathMatcher`;
  affected 7.0.0–7.0.7, 6.2.0–6.2.18, 6.1.0–6.1.27, ≤ 5.3.48; fixed in
  7.0.8 / 6.2.19 (OSS).
- OpenJDK **JDK-8260688** *Predictable regex performance* (draft JEP) and
  **JDK-8268854** *Simple ReDoS prevention* — the JDK 9 memoisation, its
  exclusion under backreferences, the surviving O(n²).
  **JDK-8320448** *Accelerate IndexOf using AVX2* — ~1.3× average, up to
  ~3.2× on long haystacks (x86-64).
- **RE2/J 1.8** (`com.google.re2j:re2j`) · **Rust regex 1.13.1**
  (15 July 2026, >1.1e9 downloads) · **.NET**
  `RegexOptions.NonBacktracking` (since .NET 7, 10,000-node default cap).
- Suricata **8.0.6** user guide §11.4 *Hyperscan* · Snort **3.12.2.0**
  (23 April 2026) and Cisco Talos, *Improve Snort 3 performance with
  Hyperscan* — up to 2× `ac_full`, 3× `ac_bnfa`.
- Intel Hyperscan licence change at 5.5 (last BSD release 5.4);
  **Vectorscan** BSD fork — Arm NEON/SVE/SVE2, PowerVSX, SIMDe backend
  from 5.4.12.
- OWASP **CRS 4.28.0** (2 July 2026), **CRS 4.25.0** first v4 LTS; CRS 4
  authored for RE2 compatibility; **Coraza** passes 100% of the CRS v4
  test suite.
- Emerging Threats Open — ~32,806 signatures (February 2023), updated
  several times weekly (v11270, 31 August 2026); ETPro > 60,000.
- ClamAV signature retirement, 16 December 2025 — `main.cvd` ~163 MB →
  ~80 MB, `daily.cvd` ~62 MB → ~22 MB.
- Apache Lucene `FuzzyQuery` / `LevenshteinAutomata` javadoc —
  `maxEdits` capped at 2, default similarity is Damerau-Levenshtein
  **optimal string alignment**, `prefixLength` as the latency control.

**Measurements in this document** were produced in September 2026 on a
4-core Arm Neoverse-N1 host, OpenJDK 21.0.12 and CPython 3.10.12, over a
1,173,111-byte corpus of technical prose (the other documents in this
suite). Comparison counts are exact; timings are the mean of 5–200 warmed
iterations. They are meant to be re-run, not trusted.
