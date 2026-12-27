# Suffix Arrays, Trees and Automata

> **Where this sits.** First document of **Part 4 (Strings and Graphs)**.
> Part 3 ended with
> [Inverted Indexes and BM25](../Part-3-Search-and-Indexing/16-Inverted-Indexes-and-BM25.md),
> which indexes a corpus by **token**. That index is superb right up to
> the moment somebody asks a question whose answer does not respect
> token boundaries: *does this exact 31-character string occur anywhere
> in 300 gigabases of assembled genome, and where?*
>
> **This doc owns:** tries and compressed tries; suffix trees with
> Ukkonen's linear-time online construction; suffix arrays with SA-IS
> and the LCP array, which is what you actually ship; suffix automata
> and the minimal DFA of all substrings; the four canonical
> applications worked end to end on real characters; and the
> **Burrows-Wheeler transform** plus the **FM-index**, the compressed
> self-index that lets a searchable index be *smaller than the text it
> indexes*. It closes with a memory table you can budget against.
> The [Leetcode suffix-automaton note](../../Leetcode/Advanced-Hard-Patterns/04-Aho-Corasick-and-Suffix-Automaton.md)
> owns the 40-minute contest version; this owns the version that has to
> survive a 3-gigabase reference and a memory limit.
>
> **Punchline:** every substring of `T` is a **prefix of a suffix of
> `T`**. That one sentence turns "search for any substring" into
> "binary search a sorted list", and every structure here is a
> different answer to *how do I store that sorted list without paying
> `O(n²)` for it?*

> **A note on the sentinel.** Textbooks append a dollar-sign sentinel.
> This repository bans the bare dollar sign (it trips GitHub's math
> renderer — see `STYLE.md`), so this document writes the sentinel as
> `#`, and the two-string separator as `#` with terminator `%`. The
> only property that matters is that the sentinel sorts **strictly
> below every real character** and occurs exactly once.

---

## 1. The felt problem: queries an inverted index cannot see

Your inverted index is fast, compressed to 3 bits per posting, and
answers 95% of traffic. Then these arrive:

```
  QUERIES THAT DIE AT THE TOKENIZER
  ═══════════════════════════════════════════════════════
  "GATTACAGGGTCCA"    ← DNA. No spaces. Ever.
  "ttp://evil.exa"    ← substring of a URL in a log line
  "分词是个难题"        ← Chinese: no whitespace at all
  "*_handler_impl*"   ← code search, leading wildcard
  "ORA-0155"          ← truncated; the doc says ORA-01555
  "AAAAAAAAAAAAAAAA"  ← poly-A tail; every read has one
```

Each shares one defect: **the query is not a token, and its boundaries
are not where the tokenizer put them.** Every hack around this has a
cliff.

| Hack | Works until | Then what |
|---|---|---|
| Index every 3-gram | alphabet is small | DNA → 64 grams, useless |
| Index all n-grams | `n` small and fixed | index grows as `O(n·L)` |
| Leading-wildcard scan | corpus on one box | `O(N·L)`, no pruning |
| Store text, grep it | corpus a few GB | 300 GB at 10 GB/s = 30 s |

> **Key idea.** An inverted index answers *which documents contain this
> token*. A suffix index answers *where in this string does this exact
> character sequence occur*. Different questions, and the second has no
> whitespace in it.

**The baseline, priced honestly.** GRCh38 is ~**3.1 × 10⁹** bases. A
read is 100–150 bases; a sequencing run makes ~10⁹ reads. Scanning the
reference once per read at a generous 10 GB/s is 0.31 s per read, so
10⁹ reads is **~10 years of CPU time**. An index answering in 20 µs per
read finishes in **5.5 hours**. That ~15,000× is the difference
between a clinical test and a research proposal.

---

## 2. The idea in one picture

```
  T = "banana"

  Every substring of T is a PREFIX of some SUFFIX of T:
    "nan"  is a prefix of  "nana"   (suffix at 2)
    "ana"  is a prefix of  "anana"  (suffix at 1)
    "b"    is a prefix of  "banana" (suffix at 0)

  So: sort the n suffixes once. Then "does P occur in T?"
      becomes "is P a prefix of anything in this sorted
      list?", which is a BINARY SEARCH.
```

**Read it as:** you never index substrings. Indexing the `n` suffixes
covers all `n(n+1)/2` substrings for free, because each substring is a
prefix of at least one suffix.

```
  T = banana#      (# is the sentinel, sorts below a,b,n)

  UNSORTED SUFFIXES        SORTED SUFFIXES         SA
  ───────────────────      ─────────────────       ──
  0  banana#               6  #                     6
  1  anana#                5  a#                    5
  2  nana#        sort     3  ana#                  3
  3  ana#         ────►    1  anana#                1
  4  na#                   0  banana#               0
  5  a#                    4  na#                   4
  6  #                     2  nana#                 2

  SA = [6, 5, 3, 1, 0, 4, 2]
  SA[i] = start position of the i-th smallest suffix
```

Query `P = "ana"`: binary search for the first suffix ≥ `"ana"` and the
first one past it. You land on rows **2..3**, so `"ana"` occurs
**twice**, at text positions `SA[2] = 3` and `SA[3] = 1`. No scan of
the text happened.

```
  THE FAMILY TREE OF SUFFIX STRUCTURES
  ═══════════════════════════════════════════════════════
    trie of all suffixes          O(n²) nodes.  Dead.
            │ path-compress
            ▼
    SUFFIX TREE                   O(n) nodes, 10–20 B/char
            │ write the leaves in order, drop the tree
            ▼
    SUFFIX ARRAY                  4 B/char
            │ + LCP array
            ▼
    ENHANCED SUFFIX ARRAY         6–9 B/char, = suffix tree
            │ minimise the DFA instead of the trie
            ▼
    SUFFIX AUTOMATON (DAWG)       ≤2n states, ≤3n edges
            │ replace the array with BWT + rank
            ▼
    FM-INDEX                      0.5–2 B/char, SELF-INDEXING
            │ collapse equal-letter runs
            ▼
    r-INDEX / MOVE STRUCTURE      O(r), r = BWT runs.
                                  0.04 B/char on a pangenome
```

---

## 3. Tries, and why the obvious thing explodes

A **trie** (from *retrieval*) is a tree whose edges carry one character
each, so a root-to-node path spells a string. Index all substrings by
inserting all `n` suffixes.

```
  TRIE OF THE SUFFIXES OF "banana#"   (partial)

            (root)
          ╱   │    ╲
        #     a      b ─ a ─ n ─ a ─ n ─ a ─ #
        │    ╱ ╲
        ●   #   n ─ a ─ ┬─ #
            │           └─ n ─ a ─ #
            ●
```

**Lookup is beautiful:** `O(m)` comparisons for a pattern of length
`m`, independent of `n`. **Space is a catastrophe:** the suffixes total
`n(n+1)/2` characters. For `n = 3.1 × 10⁹` that is `4.8 × 10¹⁸` nodes.

**Path compression** fixes it: merge any node with exactly one child
into its parent, and let the edge carry a *string* — stored as a
`(start, end)` pair into `T`, so an edge costs two integers regardless
of length.

```
  BEFORE (one char per edge)     AFTER (path-compressed)
    ● ─a─ ● ─n─ ● ─a─ ●            ● ──"ana"──► ●
                                     stored as (1,3)
```

**Why this bounds the size.** After compression every internal node has
**at least two children**, and a tree with `L` leaves and no degree-1
internal nodes has at most `L − 1` internal nodes. The sentinel
guarantees no suffix is a prefix of another, so `L = n`:

```
  nodes ≤ 2n − 1     edges ≤ 2n − 2     space = O(n) ints
```

**Read it as:** path compression drops the structure from quadratic to
linear by refusing to spend a node on a character that had no choice.

- `n` — text length including the sentinel
- `L` — number of leaves; here `L = n`, one per suffix

> **Java dev note.** You ship two compressed tries and probably did not
> name them. **Lucene's term dictionary** is an FST (finite state
> transducer) over sorted term bytes with postings offsets as outputs —
> a compressed trie additionally *minimised on the right*, so shared
> suffixes collapse too. Its block layer,
> `Lucene90BlockTreeTermsWriter`, groups terms into blocks of
> `DEFAULT_MIN_BLOCK_SIZE = 25` to `DEFAULT_MAX_BLOCK_SIZE = 48` and
> keeps only block prefixes in the in-memory FST — which is why a
> billion-term index has a term dictionary of a few hundred megabytes.
> The second is `org.apache.commons.collections4.trie.PatriciaTrie`,
> what you reach for when you need `prefixMap("abc")` and `subMap` is
> too clumsy.

**Why a compressed trie is not enough.** It indexes the *set of strings
you inserted*, so you get those terms and their prefixes.
`PatriciaTrie` will not tell you which terms contain `"and"` in the
middle. Indexing the *suffixes* is exactly what turns prefix search
into infix search.

---

## 4. Suffix trees

### 4.1 What it is

The **suffix tree** of `T` (length `n`, unique sentinel) is the
compressed trie of all `n` suffixes: exactly `n` leaves labelled with
start positions, at most `n − 1` internal nodes each with ≥ 2 children,
edges stored as `(start, end)` index pairs. Every internal node's
path-label is a **branching repeat** — a string occurring twice,
followed by two distinct characters.

```
  SUFFIX TREE OF "banana#"
  (edge labels shown as text; stored as index pairs)

                        (root)
        ┌────────┬────────────┬──────────────┐
        │        │            │              │
        #        a            banana#        na
       [6]       │            [0]            │
                 │                           │
          ┌──────┴──────┐              ┌─────┴─────┐
          #             na             #           na#
         [5]            │             [4]          [2]
                        ┌┴──────┐
                        #       na#
                       [3]      [1]

  Leaf labels left-to-right:  6, 5, 3, 1, 0, 4, 2
                              ↑ that is the SUFFIX ARRAY
```

> **Key idea.** A depth-first traversal visiting children in
> alphabetical order emits leaf labels in **suffix array order**. The
> suffix array is the suffix tree with the tree deleted. Everything the
> tree does that the array cannot, the LCP array puts back (§6).

### 4.2 Ukkonen's algorithm

Weiner (1973) built suffix trees in linear time right-to-left;
McCreight (1976) simplified it; **Ukkonen (1995)** made it **online and
left-to-right** — feed characters one at a time and after character `i`
you hold a valid suffix tree of `T[0..i]`. That is why Ukkonen is the
one people teach.

The naive online algorithm is `O(n³)`: for each new character, walk
down from the root for each of the `i+1` suffixes. Three tricks kill
each factor of `n`.

```
  UKKONEN'S THREE TRICKS
  ═══════════════════════════════════════════════════════
  1 — edges are (start,end) index pairs, not strings.
      "Copy the edge label" was O(n). Now O(1).

  2 — "once a leaf, always a leaf". A leaf edge always
      runs to the current end of the string, so store its
      end as a POINTER to a global `END`. Incrementing
      `END` extends every leaf edge at once. Rule-1
      extensions become free.

  3 — suffix links + the "show stopper". From the node
      with path-label c·α (alpha — any string; c any
      single character), a SUFFIX LINK points to the
      node with path-label α, so after extending suffix j
      you reach suffix j+1's insertion point in O(1)
      amortised instead of re-walking from the root.
      AND: the moment the character you are adding is
      already present (rule 3), every remaining suffix in
      this phase is also present. STOP the phase.
```

| Rule | Situation | Action |
|---|---|---|
| 1 | path ends at a leaf | extend the leaf edge (free) |
| 2 | `c` not present after path | split edge if needed, add leaf |
| 3 | `c` already present | do nothing, **end the phase** |

Implementations carry an *active point*
`(active_node, active_edge, active_length)` plus `remainder` = how many
suffixes still need inserting this phase. Rule 3 increments it and
stops; rule 2 creates a leaf and decrements it.

**Why it is `O(n)`** — the node-depth argument:

```
  Following a suffix link:  depth(link(v)) ≥ depth(v) − 1

  Each walk-down step increases depth by 1.
  Each suffix-link hop decreases depth by at most 1.
  Depth starts at 0, ends ≤ n, never negative.
  ⇒ total down-steps ≤ total up-steps + n ≤ 2n
  ⇒ O(n) work overall.
```

**Read it as:** the algorithm can only descend as much as it has
climbed, and each character buys exactly one unit of climb, so total
descent is bounded by the number of characters.

- `link(v)` — suffix link of internal node `v`
- `remainder` — pending suffixes not yet explicit in this phase

**The alphabet caveat.** It is really `O(n log σ)` unless the alphabet
`σ` (sigma — alphabet size) is constant, because each node needs a
child lookup. With `σ = 4` you use a 4-slot array and it is genuinely
linear; with `σ = 2¹⁶` (Java `char`) you need a hash map per node and
pay in both time and a brutal memory tax.

### 4.3 What suffix trees answer, and the bill

| Query | Suffix tree | Why |
|---|---|---|
| Does `P` occur? | `O(m)` | walk down `m` characters |
| How many times? | `O(m)` | precomputed subtree leaf count |
| Where (all `occ`)? | `O(m + occ)` | enumerate subtree leaves |
| Longest repeated substring | `O(n)` | deepest **internal** node |
| Longest common substring | `O(n₁+n₂)` | deepest two-coloured node |
| Distinct substrings | `O(n)` | Σ of edge-label lengths |
| Longest common extension | `O(1)` | LCA, after `O(n)` prep |
| Matching statistics | `O(m)` | walk + suffix links |

That table is why suffix trees are the theoretical answer to almost
every string question. It is also the last time they look good here.

A node in a straightforward implementation carries first-child,
next-sibling, parent, suffix link, and an edge `(start, depth)` pair —
six 4-byte fields, up to `2n` nodes, **48 bytes per input character**.
A 3.1 Gbp genome would need **149 GB**. Stefan Kurtz spent a 1999 paper
on this (*Reducing the space requirement of suffix trees*, Software:
Practice and Experience 29(13):1149–1171); his most space-efficient
full-functionality representation needs **20 bytes per character worst
case, 10.1 on average** over a 42-file corpus. Two decades of
engineering bought a factor of 4, and the result is still ten times the
size of the text.

```
  THE REAL PROBLEM IS NOT SIZE. IT IS THAT EVERY POINTER
  HOP IS A CACHE MISS.

   text (3.1 GB, sequential)   tree (31 GB, random)
   ┌──────────────────────┐    ┌───────────────────┐
   │ ████████████████████ │    │ ● → ● → ● → ● → ● │
   │ prefetcher's dream   │    │ 5 × ~80 ns L3/DRAM│
   └──────────────────────┘    └───────────────────┘
   ~10 GB/s effective          ~12 M hops/s
```

---

## 5. Suffix arrays

### 5.1 Definition

The **suffix array** `SA[0..n−1]` is the permutation of `0..n−1` with
`T[SA[0]..] < T[SA[1]..] < …` lexicographically. One `int[]`. Manber
and Myers introduced it (SODA 1990; SIAM J. Comput. 22(5), 1993)
explicitly as the low-memory replacement for suffix trees, and it has
held that role for 35 years.

```
  T  = b a n a n a #
  i  = 0 1 2 3 4 5 6

  rank  SA[i]  suffix        LCP[i]
  ────  ─────  ────────────  ──────
    0     6    #                –
    1     5    a#               0
    2     3    ana#             1
    3     1    anana#           3
    4     0    banana#          0
    5     4    na#              0
    6     2    nana#            2

  LCP[i] = longest common prefix of the suffixes at
           rank i−1 and rank i.
```

### 5.2 Searching one

**Plain binary search: `O(m log n)`.** Two searches give the half-open
rank range `[sp, ep)` of suffixes starting with `P`; each probe
compares up to `m` characters.

```java
// Lower bound: first rank whose suffix is >= P.
static int lowerBound(byte[] t, int[] sa, byte[] p) {
    int lo = 0, hi = sa.length;
    while (lo < hi) {
        int mid = (lo + hi) >>> 1;
        if (compareSuffixToPattern(t, sa[mid], p) < 0) {
            lo = mid + 1;
        } else {
            hi = mid;
        }
    }
    return lo;
}
// occurrences = upperBound - lowerBound, in O(1) after.
```

For `m = 100` and `n = 3.1e9` (`log₂ n ≈ 32`) that is 3,200 character
comparisons — but they are 32 *random* touches into a 12.4 GB array, so
DRAM latency dominates: ~32 × 80 ns ≈ **2.6 µs** before you have read a
pattern character productively.

**Manber-Myers acceleration** caches the pattern's LCP with each
interval's endpoints and reaches `O(m + log n)`. In practice people
skip it and use the LCP-interval structure of §6.

**The `ftab` trick, which is what production does.** Bowtie2
precomputes a direct-address table over the first `k` characters:
`--ftabchars` defaults to **10**, a `4^11 = 4 MiB` table that returns
the initial range for any 10-character prefix in **one lookup**
(bowtie2 manual, checked September 2026). Ten of your `log n` probes
vanish into an array that is permanently in L2/L3 — the same idea as a
skip list's top level or a B-tree's cached root pages.

### 5.3 Construction: the algorithm landscape

| Algorithm | Time | Verdict |
|---|---|---|
| `sort()` the suffixes | `O(n² log n)` | comparisons are `O(n)` |
| Prefix doubling (M-M) | `O(n log n)` | simple; degrades on repeats |
| DC3 / skew (2003) | `O(n)` | first simple linear SACA |
| **SA-IS** (2009/2011) | `O(n)` | the winner; tiny constants |

**Prefix doubling in one paragraph**, because you should be able to
write it from memory. Sort suffixes by first character for rank-1 keys;
then sort by the *pair* `(rank_k[i], rank_k[i+k])` to get rank-`2k`
keys. After `log n` radix-sort rounds every suffix has a unique rank.
Twenty lines of Java, no recursion, and the right choice for `n < 10⁶`
when you value your afternoon.

### 5.4 SA-IS, derived

SA-IS (**S**uffix **A**rray by **I**nduced **S**orting, Nong-Zhang-Chan)
is what every serious library implements. The insight: you do not need
to sort all `n` suffixes. You sort a **sample** of at most `n/2` of
them and *induce* the rest in two linear scans.

**Step 1 — type every position.** A position is **S-type** if its
suffix is lexicographically smaller than the suffix one position later,
**L-type** otherwise. The sentinel is S-type. One right-to-left scan:

```
  type[i] = S            if T[i] < T[i+1]
          = L            if T[i] > T[i+1]
          = type[i+1]    if T[i] == T[i+1]
```

**Read it as:** ties inherit the next position's type, because equal
characters push the decision further right.

**Step 2 — LMS positions.** Position `i` is **LMS** (*leftmost S*) if
`type[i] == S` and `type[i−1] == L`. Two LMS positions are never
adjacent, so there are ≤ `n/2` of them. That one-half is where the
linear time comes from.

**Step 3 — induced sorting.**

```
  INDUCED SORTING, THE WHOLE TRICK
  ═══════════════════════════════════════════════════════
  a) Put the LMS suffixes at the TAILS of their buckets,
     in whatever order you have.
  b) Scan SA LEFT TO RIGHT. For each filled slot j = SA[i],
     if type[j−1] == L, append j−1 to the HEAD of bucket
     T[j−1].         → all L-type suffixes now sorted.
  c) Clear the S slots. Scan RIGHT TO LEFT. For each
     filled j = SA[i], if type[j−1] == S, prepend j−1 to
     the TAIL of bucket T[j−1].
                     → all S-type suffixes now sorted.
```

**Why (b) is correct.** An L-type suffix `j−1` equals
`T[j−1] · suffix(j)` with `suffix(j) < suffix(j−1)`. Every L-type
suffix in bucket `c` is therefore ordered by the already-placed suffix
following it, and scanning left to right guarantees that when you reach
`SA[i] = j`, `suffix(j)` is already final — because it is smaller than
`suffix(j−1)`, which you are about to place to its right. Mirror the
argument for (c).

**Step 4 — recurse.** After one induce pass the **LMS substrings** (the
text between consecutive LMS positions, inclusive) come out sorted.
Name each distinct one, concatenate the names in text order to get a
reduced string `T1` of length `≤ n/2`. If all names are distinct, `SA1`
is immediate; otherwise **recurse on `T1`**. Then place the correctly
ordered LMS suffixes at bucket tails and re-run both induce passes.

```
  T(n) = T(n/2) + O(n)  ⇒  T(n) = O(n)
```

**Read it as:** each level halves the problem and does linear work, so
the total is a geometric series summing to linear.

### 5.5 SA-IS traced on "banana#"

```
  T     =  b  a  n  a  n  a  #
  i     =  0  1  2  3  4  5  6
  type  =  L  S  L  S  L  L  S
  LMS   =     ↑     ↑        ↑      → {1, 3, 6}

  buckets:  #:[0,0]  a:[1,3]  b:[4,4]  n:[5,6]

  (a) LMS at bucket tails:
      SA = [ 6, _, 3, 1, _, _, _ ]

  (b) induce L left-to-right (heads a→1, b→4, n→5):
      i=0: SA[0]=6, T[5]='a' is L  → SA[1]=5
      i=1: SA[1]=5, T[4]='n' is L  → SA[5]=4
      i=2: SA[2]=3, T[2]='n' is L  → SA[6]=2
      i=3: SA[3]=1, T[0]='b' is L  → SA[4]=0
      SA = [ 6, 5, 3, 1, 0, 4, 2 ]

  (c) clear S slots, induce S right-to-left (a tail → 3):
      i=6: SA[6]=2, T[1]='a' is S  → SA[3]=1
      i=5: SA[5]=4, T[3]='a' is S  → SA[2]=3
      SA = [ 6, 5, 3, 1, 0, 4, 2 ]      ← final, correct

  LMS substrings: 1→"ana"  3→"ana#"  6→"#"
  all names distinct ⇒ NO RECURSION for this input.
```

Cross-check against §2's hand-sorted list: identical.

### 5.6 What construction costs in the real world

**libsais** (Ilya Grebnov) is the reference implementation as of
September 2026 — `master` reports version **2.10.4**. It builds SA,
generalised SA, LCP, PLCP, BWT and inverse BWT, with optional OpenMP
parallelism, switching between four induced-sort variants at
alphabet-size breakpoints (`6k`, `4k`, `2k`, `1k`). From its published
`Benchmarks.md` on an AMD Ryzen 9 9950X3D with 96 GB DDR5 (checked
September 2026):

| Input | libsais ST | divsufsort ST | Speedup |
|---|---|---|---|
| enwik9 (1 GB) | 13.63 s, 73.4 MB/s | 42.79 s, 23.4 MB/s | 3.14× |
| english.1024MB | 66.7 MB/s | 20.7 MB/s | 3.23× |
| proteins (1.18 GB) | 18.37 s, 64.5 MB/s | 66.70 s, 17.8 MB/s | 3.63× |

Multi-threaded, enwik9 drops to **9.41 s (106 MB/s)**; on a repetitive
input (`tm29`, 268 MB) the MT gap widens to **8.3×**.

> **Budget it like this.** SACA runs at roughly **60–110 MB/s** on a
> modern core. A 3.1 GB genome is 30–50 seconds of pure construction —
> a **build-time** cost paid once, like a Lucene force-merge, not a
> serving cost.

> **Java dev note — the 2 GB wall.** A Java `int[]` is capped at
> `Integer.MAX_VALUE` elements, so an on-heap `int[]` suffix array tops
> out at a 2.1 GB text and cannot index the human genome. Options:
> (1) a 32-bit SA over 2-bit-packed DNA, losing byte addressing;
> (2) `MemorySegment` from the Foreign Function and Memory API,
> finalised in **Java 22 (JEP 454)** and stable through **Java 25
> LTS** — `long`-indexed and off-heap, so a 24.8 GB 64-bit SA lives
> outside the GC's field of view; (3) call libsais through FFM downcall
> handles and skip writing a SACA in Java. Under 2 GB,
> [`com.carrotsearch:jsuffixarrays`](https://github.com/carrotsearch/jsuffixarrays)
> ships Yuta Mori's DivSufSort and SA-IS ports and is the pragmatic
> answer.

---

## 6. The LCP array: putting the tree back

A suffix array alone answers "does `P` occur" and "how many times". It
cannot answer "longest repeated substring" — that is a statement about
*adjacent* suffixes, and the array threw away how much they share.

```
  LCP[i] = length of the longest common prefix of
           T[SA[i−1]..] and T[SA[i]..]       (LCP[0] = 0)
```

**Read it as:** how much of the previous row you can reuse walking down
the sorted list.

- `SA[i]` — text position of the rank-`i` suffix
- `LCP[i]` — an integer in `[0, n)`, one per row

### 6.1 Kasai's algorithm: LCP in `O(n)`

The naive computation is `O(n²)`. Kasai, Lee, Arimura, Arikawa and Park
(CPM 2001) found the invariant that collapses it: process positions in
**text order**, and the LCP value `h` decreases by at most 1 per step.

```
  If suffix i shares h characters with its predecessor P
  in sorted order, then suffix i+1 shares at least h−1
  with suffix(P+1), and suffix(P+1) sits at or before
  i+1's predecessor.
  ⇒ h drops by ≤ 1 per step and rises by ≤ n in total
  ⇒ O(n) character comparisons overall.
```

```java
static int[] kasai(byte[] t, int[] sa) {
    int n = sa.length;
    int[] rank = new int[n];
    for (int i = 0; i < n; i++) rank[sa[i]] = i;
    int[] lcp = new int[n];
    int h = 0;
    for (int i = 0; i < n; i++) {
        if (rank[i] > 0) {
            int j = sa[rank[i] - 1];
            while (i + h < n && j + h < n
                   && t[i + h] == t[j + h]) h++;
            lcp[rank[i]] = h;
            if (h > 0) h--;          // the invariant
        } else {
            h = 0;
        }
    }
    return lcp;
}
```

> **Cost you must budget.** Kasai needs the **inverse** suffix array
> (`rank`), another `4n` bytes. Peak memory during LCP construction is
> `text + SA + LCP + rank = 13n`, not `9n`. This is the most common OOM
> in a suffix pipeline, and it strikes *after* the expensive SA build
> already succeeded. Use libsais's `plcp` (permuted LCP) path to avoid
> the rank array.

### 6.2 LCP-intervals are suffix tree nodes

```
  An ℓ-INTERVAL [i..j] is a range of SA rows with:
      LCP[i]   < ℓ
      LCP[k]   ≥ ℓ   for all i < k ≤ j
      LCP[k]   = ℓ   for at least one such k
      LCP[j+1] < ℓ

  ⇔  an INTERNAL NODE of the suffix tree with
     string-depth ℓ and that subtree's leaves.
```

One stack-based sweep of the LCP array enumerates every internal node
of the suffix tree, bottom-up, in `O(n)`, having allocated no nodes.

```
  "banana#" LCP INTERVALS

  rank  SA  suffix     LCP
   0     6  #            –
   1     5  a#           0  ┐
   2     3  ana#         1  │ 1-interval [1..3] = node "a"
   3     1  anana#       3  │   ┐ 3-interval [2..3] = "ana"
   4     0  banana#      0  ┘   ┘
   5     4  na#          0  ┐
   6     2  nana#        2  ┘ 2-interval [5..6] = node "na"

  Nodes recovered: "a"(3 leaves), "ana"(2), "na"(2), root.
  Compare the drawing in §4.1 — identical.
```

Abouelhoda, Kurtz and Ohlebusch made this precise in *Replacing suffix
trees with enhanced suffix arrays* (J. Discrete Algorithms 2(1):53–86,
2004). Add a **child table** (the up/down/next encoding, 4 bytes per
position, compressible to 1) for `O(1)` child navigation, and a
**suffix link table** to match Weiner links.

> **Key idea.** *Every* algorithm expressed on a suffix tree has an
> enhanced-suffix-array counterpart with the **same time complexity**,
> a third to a fifth of the memory, and sequential rather than
> pointer-chasing access. That is why nobody has shipped a production
> suffix tree in twenty years.

### 6.3 LCE queries in `O(1)`

**Longest common extension**: how long is the common prefix of
`T[i..]` and `T[j..]`? On a tree it is the string-depth of the LCA of
two leaves. On the array:

```
  LCE(i, j) = min( LCP[ rank[i]+1 .. rank[j] ] )
              assuming rank[i] < rank[j]
  ⇒ a RANGE MINIMUM QUERY over the LCP array.
```

**Read it as:** the shared prefix of two suffixes is the smallest step
you must take walking from one to the other in sorted order.

- `rank[i]` — inverse suffix array; the row where suffix `i` lives
- RMQ — range minimum query; `O(n)` prep, `O(1)` per query

LCE is the primitive underneath approximate matching, tandem-repeat
finding, and the seed-extension phase of every aligner.

---

## 7. Suffix automata: the minimal DFA of all substrings

### 7.1 The object and its bounds

A **suffix automaton** (DAWG — Directed Acyclic Word Graph) of `S` is
the **minimal DFA** accepting exactly the **substrings** of `S`. Blumer,
Blumer, Haussler, Ehrenfeucht, Chen and Seiferas proved the size bound
in *The smallest automaton recognizing the subwords of a text* (TCS
40:31–55, 1985):

```
  states ≤ 2n − 1        transitions ≤ 3n − 4       (n ≥ 3)
```

Both are tight (`abb…b` and `abb…bc`). Linear size, deterministic, one
array lookup per character, **no backtracking ever**.

### 7.2 The endpos equivalence, which is the whole idea

For substring `w`, `endpos(w)` = the set of end positions of its
occurrences.

```
  S = "banana"     (1-indexed end positions)
  endpos("a")   = {2, 4, 6}
  endpos("na")  = {4, 6}
  endpos("ana") = {4, 6}     ← same set as "na"!
  endpos("nan") = {5}
```

> **Key idea.** Two substrings with the same endpos set are
> indistinguishable by any future character, so a minimal DFA must put
> them in the same state. The states **are** the endpos equivalence
> classes, and there are at most `2n − 1` because endpos sets form a
> **laminar family** (any two disjoint or nested), which over `n`
> elements has at most `2n − 1` members.

Each state `v` stores `len[v]` (length of the longest string in its
class) and `link[v]` (the **suffix link**: the state of the longest
proper suffix in a *different* class). The strings in class `v` are
exactly the suffixes of `v`'s longest string with lengths in
`[len[link[v]] + 1, len[v]]` — which is why the automaton counts
distinct substrings for free (§8.2). The suffix links form a tree, and
that tree is precisely the **suffix tree of the reversed string**.

### 7.3 Online construction with the clone step

Amortised `O(n)` for constant alphabet, `O(n log σ)` with a map per
state.

```
  ADD CHARACTER c
  ═══════════════════════════════════════════════════════
  1. cur ← new state; len[cur] = len[last] + 1
  2. p ← last; while p ≠ −1 and p has no c-transition:
         trans[p][c] ← cur;  p ← link[p]
  3. if p == −1:            link[cur] ← root
  4. else q ← trans[p][c]
     4a. if len[p] + 1 == len[q]:   link[cur] ← q
     4b. else CLONE:
            clone ← copy of q (transitions and link),
                    but len[clone] = len[p] + 1
            while p ≠ −1 and trans[p][c] == q:
                trans[p][c] ← clone;  p ← link[p]
            link[q] ← clone;  link[cur] ← clone
  5. last ← cur
```

**Why the clone exists.** Case 4b says `q` currently mixes two classes
— the strings that *are* suffixes of the new prefix and the ones that
are not — because adding `c` split their endpos sets. Cloning creates
the shorter class, rewires the transitions that should land there, and
leaves `q` holding only the long strings. It is the one subtle line,
and the reason the state count is `2n − 1` rather than `n`.

### 7.4 Traced on "banana"

```
  FINAL AUTOMATON FOR S = "banana"   (10 states)

  state  len  link   transitions
  ─────  ───  ────   ─────────────────
    0     0    −     b→1   a→5   n→7
    1     1    0     a→2
    2     2    5     n→3
    3     3    7     a→4
    4     4    9     n→6
    5     1    0     n→7
    6     5    7     a→8
    7     2    0     a→9
    8     6    9     (none)
    9     3    5     n→6

  states = 10 ≤ 2n−1 = 11      ✓
  trans  = 11 ≤ 3n−4 = 14      ✓

  "ana":  0 --a--> 5 --n--> 7 --a--> 9    accepted
  "nan":  0 --n--> 7 --a--> 9 --n--> 6    accepted
  "bn":   0 --b--> 1, state 1 has no 'n'  rejected

  State 9 holds { "na", "ana" } — lengths 2..3, since
  len[link[9]] = len[5] = 1 and len[9] = 3. Both have
  endpos {4, 6}. Exactly as §7.2 predicted.
```

### 7.5 Automaton or array?

| Want | Automaton | Array |
|---|---|---|
| Online / streaming build | **yes**, `O(1)`/char | no, batch |
| Count distinct substrings | one DAG sum | needs LCP |
| Multi-pattern membership | one DFA walk | `O(m log n)` each |
| Occurrence *positions* | needs endpos work | free, it is `SA` |
| Large alphabet | hurts (map per state) | indifferent |
| Compressibility | none | BWT-based, huge |

> **Java dev note.** The naive JVM automaton uses
> `HashMap<Character,Integer>` per state. Price it: a `HashMap.Node` is
> ~32 bytes, a boxed `Character` 16, a boxed `Integer` 16, plus table
> slots — call it **~100 bytes per transition** against 8 bytes for an
> `int` in a flat array. A 1 MB text becomes 300 MB instead of 24 MB,
> and every transition is a pointer chase. Use `int[]` of size
> `states × σ` for small σ, or one open-addressed `long → int` map
> keyed by `(state << 21) | ch` (the trick Lucene's automaton package
> uses) for large σ. Same lesson as `HashMap<Integer,Integer>` versus
> `Int2IntOpenHashMap`, with a 10× multiplier because there are `3n`.

---

## 8. The four applications, worked

All four run on `T = "banana"` (`n = 6`) with the `SA`/`LCP` of §5.1.

### 8.1 Longest repeated substring

A substring repeats iff it is a common prefix of two **adjacent** rows,
so `answer length = max(LCP)`.

```
  rank  SA  suffix     LCP
   0     6  #            0
   1     5  a#           0
   2     3  ana#         1
   3     1  anana#       3   ← max
   4     0  banana#      0
   5     4  na#          0
   6     2  nana#        2

  max LCP = 3 at rank 3.  SA[3] = 1.
  answer = T[1..4) = "ana", at positions 1 and 3.
```

Verify: `b|ana|na` and `ban|ana|`. Overlapping, which is correct; for
non-overlapping repeats add `|SA[i] − SA[i−1]| ≥ LCP[i]` and binary
search on the answer length. Tree version: deepest internal node.
Automaton version: largest `len[v]` whose suffix-link subtree contains
≥ 2 terminal positions. Cost `O(n)` after SA and LCP exist.

### 8.2 Number of distinct substrings

**Via SA + LCP.** Row `i` contributes every prefix longer than `LCP[i]`:

```
  distinct = n(n+1)/2  −  Σ LCP[i]
```

**Read it as:** there are `n(n+1)/2` substrings counting copies; each
`LCP[i]` counts exactly the prefixes at row `i` that already appeared
at row `i−1`, so subtract them.

- `n` — text length, here 6, sentinel excluded
- `Σ LCP` — over the `n−1` adjacent pairs of real suffixes

```
  SA without sentinel = [5, 3, 1, 0, 4, 2]
        a, ana, anana, banana, na, nana

  LCP pairs:  a|ana        = 1
              ana|anana    = 3
              anana|banana = 0
              banana|na    = 0
              na|nana      = 2
                             ──
                     Σ LCP = 6

  distinct = 6·7/2 − 6 = 21 − 6 = 15
```

**Via the automaton.** Each class holds `len[v] − len[link[v]]` strings
and the classes partition the substrings:

```
  distinct = Σ_{v ≠ root} ( len[v] − len[link[v]] )
  v:  1  2  3  4  5  6  7  8  9
      1  1  1  1  1  3  2  3  2      → 15   ✓

  BRUTE FORCE CROSS-CHECK
  len 1: a, b, n                 → 3
  len 2: ba, an, na              → 3
  len 3: ban, ana, nan           → 3
  len 4: bana, anan, nana        → 3
  len 5: banan, anana            → 2
  len 6: banana                  → 1
                                   ──
                                   15   ✓
```

Three structures, three derivations, one answer. This is the sanity
check to run when you implement any of them (see §14.9).

### 8.3 Pattern counting and locating

```
  P = "ana" in T = "banana#"
  lowerBound("ana") → rank 2      upperBound → rank 4
  count = 4 − 2 = 2
  positions = SA[2], SA[3] = 3, 1
```

`count` is `O(m log n)`; `locate` is `O(m log n + occ)` — and `occ` can
be enormous. Counting `"AAAA"` in a genome is instant; listing its 40
million positions is a 40-million-element result set. Production
aligners cap this: bowtie2 abandons a seed whose BW range exceeds a
threshold, because a seed with 10⁶ hits carries no information.

> **Debugging recipe.** If search jumps from 20 µs to 20 ms on a subset
> of queries, print the **BW range width** per query. It will be four
> orders of magnitude larger on the slow ones. The fix is never
> "optimise locate"; it is "reject low-complexity seeds", or mask them
> at index time (`dustmasker`, `RepeatMasker`, or an entropy filter).

### 8.4 Longest common substring of two strings

Build the **generalised suffix array** of `S₁ # S₂ %`, with two
distinct separators sorting below every real character and `#` < `%`.
The answer is the maximum `LCP[i]` whose two adjacent suffixes come
from **different** strings.

```
  S1 = "banana"   S2 = "cabana"
  T  = b a n a n a # c a b a n a %
  i  = 0 1 2 3 4 5 6 7 8 9 ...  13
  order:  # < % < a < b < c < n
  owner:  i < 6 → S1,  i > 6 → S2,  i = 6 → separator

 rank  SA  suffix           own  LCP  cross?
 ────  ──  ───────────────  ───  ───  ──────
   0    6  #cabana%         sep   –
   1   13  %                S2    0
   2    5  a#cabana%        S1    0    yes
   3   12  a%               S2    1    yes
   4    8  abana%           S2    1    no
   5    3  ana#cabana%      S1    1    yes
   6   10  ana%             S2    3    yes
   7    1  anana#cabana%    S1    3    yes
   8    9  bana%            S2    0    yes
   9    0  banana#cabana%   S1    4    yes  ◄── MAX
  10    7  cabana%          S2    0    yes
  11    4  na#cabana%       S1    0    yes
  12   11  na%              S2    2    yes
  13    2  nana#cabana%     S1    2    yes

  best cross-owner LCP = 4 at rank 9
  answer = T[ SA[9] .. SA[9]+4 ) = T[0..4) = "bana"

  check:  banana[0..4) = "bana"   ✓
          cabana[2..6) = "bana"   ✓
```

Length 4, at position 0 in `S₁` and position `9 − 7 = 2` in `S₂`.

**Generalising to `k` strings** ("longest substring common to at least
`k` of `d` documents") is the *document retrieval* problem: a sliding
window over ranks maintaining "how many distinct owners are in this
window" solves it in `O(n)` after construction — the classic
minimum-window-substring two-pointer sweep, over SA rows instead of
characters.

**Why not the automaton?** You can, in `O(n₁)` memory instead of
`O(n₁+n₂)`: build the automaton of `S₁`, stream `S₂` through it,
tracking the current match length and following suffix links whenever a
transition is missing. Better when `S₂` is a stream you cannot store.
The array wins when `k > 2` or you need positions.

---

## 9. The Burrows-Wheeler transform

Burrows and Wheeler published it as DEC SRC Research Report 124 in May
1994, as a **compression preprocessor**. It is a reversible permutation
that clusters equal characters.

```
  BWT[i] = T[ SA[i] − 1 ]      (indices mod n)
```

**Read it as:** sort all suffixes, then write down the character
*immediately before* each one.

- `SA[i] − 1` wraps to `n − 1` when `SA[i] = 0`
- BWT is a permutation of `T`: same length, same character multiset

```
  T = b a n a n a #        SA = [6, 5, 3, 1, 0, 4, 2]

  rank  SA  T[SA−1]   sorted rotation
  ────  ──  ───────   ─────────────────
    0    6     a       # b a n a n a
    1    5     n       a # b a n a n
    2    3     n       a n a # b a n
    3    1     b       a n a n a # b
    4    0     #       b a n a n a #
    5    4     a       n a # b a n a
    6    2     a       n a n a # b a
                ↑                    ↑
              BWT = "annb#aa"    F = "#aaabnn"
```

### 9.1 Why it compresses

In English, the characters preceding all occurrences of `"he "` are
overwhelmingly `t` and `T`. Sorting by what *follows* groups those
predecessors into a run. The BWT converts **contextual** redundancy
into **positional** redundancy, which move-to-front plus an entropy
coder eats alive.

```
  BEFORE:  "the theory of the thermal ..."
           t's scattered, order-0 entropy high
  AFTER:   "...tttttttTTttt tt..."
           a run. RLE + arithmetic coding → tiny.
```

`bzip2` (BWT + MTF + Huffman) is the classic. Its successor **bzip3**
(BWT + LZP + order-0 context-mixing arithmetic coder) uses **libsais**
for the transform, defaults to a **16 MiB** block (max 511 MiB), and
beats bzip2, zstd, LZMA and RAR on text and source. BWT compressors
work in blocks because the transform is `O(block)` memory and not
streamable.

> **Correction to a common claim.** `zstd` does **not** use the BWT —
> it is LZ77 plus FSE/Huffman. But its **dictionary trainer** does use
> a suffix array: `lib/dictBuilder/` bundles Yuta Mori's
> `divsufsort.c`, and COVER builds a suffix array over the sample
> buffer to find high-value d-mers. The default `--train` is
> `--train-fastcover=d=8,steps=4`, which swaps the suffix array for
> hashing. Suffix arrays in zstd, yes; BWT in zstd, no.

### 9.2 The LF mapping and inversion

```
  LAST-TO-FIRST (LF) MAPPING
  ═══════════════════════════════════════════════════════
  The i-th occurrence of character c in column L is the
  same text character as the i-th occurrence of c in
  column F.

  LF(i) = C[ L[i] ] + rank( L[i], i )

  C[c]       = number of characters in T strictly < c
  rank(c, i) = occurrences of c in L[0 .. i−1]
```

**Read it as:** to walk one character *backwards* in the text, count
how many copies of your character you have seen in the last column, and
jump to that copy's home in the first column.

- `C[c]` — cumulative character counts, an array of size σ
- `rank(c, i)` — the only nontrivial operation; §10.2 makes it `O(1)`

```
  L = a n n b # a a       C[#]=0 C[a]=1 C[b]=4 C[n]=5
  i = 0 1 2 3 4 5 6

  LF(0) = C[a]+rank(a,0) = 1+0 = 1
  LF(1) = C[n]+rank(n,1) = 5+0 = 5
  LF(2) = C[n]+rank(n,2) = 5+1 = 6
  LF(3) = C[b]+rank(b,3) = 4+0 = 4
  LF(4) = C[#]+rank(#,4) = 0+0 = 0
  LF(5) = C[a]+rank(a,5) = 1+1 = 2
  LF(6) = C[a]+rank(a,6) = 1+2 = 3

  INVERT: i = 0; repeat { emit L[i]; i ← LF(i) }
  i=0→'a', 1→'n', 5→'a', 2→'n', 6→'a', 3→'b', 4→'#'
  emitted:   a n a n a b #
  reversed:  # b a n a n a  ⇒  T = "banana#"    ✓
```

Seven steps, no suffix array, no text — just `L`, `C` and `rank`.

> **Java dev note.** `LF` is a pure random-access walk of exactly `n`
> steps with zero locality: a `LinkedList` traversal where the list is
> your entire dataset. That is why BWT inversion is memory-latency
> bound, why `bzip2 -d` is slower than you expect on large blocks, and
> why the move structure of §11.3 — which makes the jumps *local* — is
> worth a research programme.

---

## 10. The FM-index: search inside the compressed text

Ferragina and Manzini, *Opportunistic Data Structures with
Applications* (FOCS 2000), asked the founding question of compressed
self-indexing: **can the index be smaller than the text and still
answer queries without decompressing?**

### 10.1 Backward search

You never materialise a suffix; you narrow a range, one pattern
character at a time, **right to left**.

```
  BACKWARD SEARCH
  ═══════════════════════════════════════════════════════
  Input: pattern P[0..m−1]
  sp ← 0,  ep ← n            (half-open range of SA rows)
  for k = m−1 down to 0:
      c  ← P[k]
      sp ← C[c] + rank(c, sp)
      ep ← C[c] + rank(c, ep)
      if sp ≥ ep: return NOT FOUND
  count = ep − sp
```

**Read it as:** the rows whose suffix starts with `c · P[k+1..]` are
exactly the LF-images of the rows starting with `P[k+1..]` whose
preceding character is `c`.

- `sp, ep` — the current suffix-array interval, half-open
- exactly **2m rank queries** — the entire cost of `count`

### 10.2 Traced: counting "ana" in "banana#"

```
  L = a n n b # a a       C[#]=0 C[a]=1 C[b]=4 C[n]=5
      0 1 2 3 4 5 6       (n = 7 rows)

  STEP 1 — c = 'a'  (last character of P)
    sp = C[a] + rank(a, 0) = 1 + 0 = 1
    ep = C[a] + rank(a, 7) = 1 + 3 = 4
    [1,4)  → a#, ana#, anana#          (3 rows)

  STEP 2 — c = 'n'
    rank(n,1) = |n in L[0..0]| = 0
    rank(n,4) = |n in L[0..3]| = 2
    sp = 5 + 0 = 5      ep = 5 + 2 = 7
    [5,7)  → na#, nana#                (2 rows)

  STEP 3 — c = 'a'
    rank(a,5) = |a in L[0..4]| = 1
    rank(a,7) = |a in L[0..6]| = 3
    sp = 1 + 1 = 2      ep = 1 + 3 = 4
    [2,4)  → ana#, anana#              (2 rows)

  count("ana") = 4 − 2 = 2                        ✓
```

Compare §8.3: binary search on the explicit suffix array found rows 2
and 3, count 2. The FM-index found the identical interval **without
touching `T` or `SA`** — only `L`, `C` and `rank`. That is the
self-index property.

### 10.3 Making `rank` fast, and turning `count` into `locate`

```
  DESIGN A — BUCKETED OCCURRENCE COUNTS (small σ)
  ───────────────────────────────────────────────────────
  Pack L 2 bits/base. Every B bases store a cumulative
  count per character (σ · 4 bytes). rank = checkpoint +
  popcount over the partial bucket.
    B = 128 → 16 B per 128 bases = 1 bit/base overhead,
    plus 2 bits/base for L = 3 bits/base total.
    3.1 Gbp → ~1.16 GB.  This is bowtie / BWA.

  DESIGN B — WAVELET TREE (general σ)
  ───────────────────────────────────────────────────────
  Recursive bit-vector decomposition of the alphabet.
  rank = ⌈log₂ σ⌉ bit-vector ranks.
  Space: n·log₂σ (1 + o(1)) bits ≈ the entropy of L,
  small because L has runs. sdsl-lite's `wt_huff`; what
  you use for natural language with σ ≈ 200.
```

Backward search gives a *range of rows*. To turn row `i` into a text
position you need `SA[i]`, which you deleted. Keep a **sample** and
walk `LF` until you hit one:

```
  Store SA[i] only when SA[i] ≡ 0 (mod s).
  locate(i): j ← 0
             while row i is not sampled: i ← LF(i); j++
             return SA[i] + j

  time  : ≤ s LF steps per occurrence
  space : (n/s) · ⌈log₂ n⌉ bits
```

**Read it as:** walking `LF` moves you one character leftward in the
text; keep walking until you land on a position you wrote down, then
add back the number of steps.

- `s` — the sample rate; the single most important FM-index knob

Bowtie2's `--offrate` defaults to **5**, so one row in `2⁵ = 32` is
marked, and the manual states the annotations occupy **about 340 MB for
the human genome** (checked September 2026). Lower it for faster
`locate` at more memory; raise it if you are memory-bound and mostly
counting.

```
  THE FM-INDEX AS A WHOLE, FOR A 3.1 Gbp GENOME
  ═══════════════════════════════════════════════════════
   ┌────────────────────────────────────────────┐
   │ L (BWT), 2 bits/base packed        775 MB  │
   │ occ checkpoints, every 128 bases   388 MB  │
   │ SA samples, offrate 5              340 MB  │
   │ ftab, first 10 chars, 4^11 B         4 MB  │
   └────────────────────────────────────────────┘
     TOTAL ≈ 1.5 GB   vs   3.1 GB as ASCII text
                      vs  12.4 GB for a 32-bit SA

   Bowtie2 builds two (forward + mirror) and ships a
   GRCh38 index of ~3.5–4.5 GB across six .bt2 files;
   runtime footprint ~3.2 GB.
```

> **Key idea — self-indexing.** The FM-index does not store `T`. It
> stores a permutation of `T` that is *more compressible than `T`*,
> plus `O(n/s)` samples, and regenerates any substring on demand by
> walking `LF`. The index **replaces** the text. That is the most
> important structural idea in this document, and why genomic and
> full-text search converged on it.

| Operation | FM-index | Suffix array | Suffix tree |
|---|---|---|---|
| `count(P)` | `O(m)` rank ops | `O(m log n)` | `O(m)` |
| `locate(P)` | `O(m + occ·s)` | `O(m log n + occ)` | `O(m + occ)` |
| `extract(i,j)` | `O((j−i) + s)` | needs `T` | needs `T` |
| Space | `nH_k + o(n log σ)` | `4n`–`8n` bytes | `10–20n` bytes |

`H_k` (H sub k) — order-`k` empirical entropy in bits per character.
English `H_4 ≈ 2.0`; DNA `H_4 ≈ 1.9` on non-repetitive sequence, far
lower on a pangenome.

---

## 11. When the text is repetitive: r-index and move structures

### 11.1 The failure that motivates everything after 2018

Index **100 human genomes** for a pangenome aligner. They are 99.9%
identical.

```
  100 human genomes ≈ 310 Gbp

  gzip of the FASTA            ≈  90 GB
  a good repetitive compressor ≈  11 GB   (ropebwt3)
  ─────────────────────────────────────────────────────
  32-bit suffix array          =  1.24 TB ← does not
  64-bit suffix array          =  2.48 TB   care at all
  classical FM-index           ≈  100 GB  ← barely cares
```

> **The problem in one line.** `SA` is `4n` bytes **whether or not the
> text is compressible**. The suffix array of a highly repetitive
> collection is as large as the suffix array of random noise, and
> `nH_k` does not capture long-range repetition either.

### 11.2 The r-index and the move structure

Let `r` = the number of maximal equal-character runs in the BWT. For
100 human genomes `r/n` is on the order of `10⁻³`.

```
  BWT:  a a a a a n n n n b b b b b b # a a a
        └── run ──┘└─run─┘└─── run ──┘  └run┘
  store: (char, length) per run → r entries
         + SA values at run boundaries
```

Gagie, Navarro and Prezza (*Fully-functional suffix trees and optimal
text searching in BWT-runs bounded space*, JACM 67(1), 2020) support
`count` and `locate` in **`O(r)` space**, not `O(n)`. Kempa and
Kociumaka later proved (*Resolution of the Burrows-Wheeler Transform
Conjecture*, FOCS 2020) that `r = O(z log² n)` where `z` is the LZ77
parse size — so BWT runs are within a polylog factor of the best-known
compressibility measure. Not a heuristic; asymptotically tight.

The r-index's weakness is that its `LF` step needs a predecessor query
over run boundaries: `O(log log n)` and, worse, several cache misses.
Nishimoto and Tabei (*Optimal-time queries on BWT-runs compressed
indexes*, ICALP 2021) introduced the **move structure**, representing
`LF` as intervals with an offset so each step is `O(1)` **and** the
access is almost always local.

```
  r-INDEX LF STEP          MOVE STRUCTURE LF STEP
  ─────────────────        ──────────────────────
  predecessor search       one array read + a short
  over r boundaries        local scan
  3–6 cache misses         1–2 cache misses
  O(log log n)             O(1) amortised
```

**Movi** implements this for pangenomes. As of the Movi 2 paper
(bioRxiv October 2025; *Bioinformatics* 42(7), 2026): Movi 1 used
**16 bytes per BWT-run row**, Movi 2 uses **8** by default, its most
compressed variant is **>5× smaller** than Movi 1, and it dominates
both the r-index and Movi 1 on speed *and* memory simultaneously —
benchmarked on 7,692 bacterial genomes and on 94 and 466 human
haplotypes from HPRC Releases 1 and 2.

### 11.3 Construction at terabase scale

You cannot build a 310 Gbp BWT by building a 310 Gbp suffix array
first. Two escapes: **prefix-free parsing / Big-BWT** (Boucher et al.)
— parse the text into overlapping phrases at rolling-hash boundaries,
build the BWT of the much smaller dictionary and parse, then stitch,
with memory proportional to the *compressed* size; or **merging**
(`ropebwt3`, Heng Li, *BWT construction and search at the terabase
scale*, Bioinformatics 40(12), 2024), incrementally merging BWTs of
batches via a B-tree-of-ropes.

```
  ropebwt3, published numbers (checked September 2026)

  100 assembled human genomes
    build:  21 hours, 82 GB peak RAM, no scratch disk
    index:  11 GB ← searchable: MEMs and affine-gap
                    local alignment
  7.3 terabases of bacterial assemblies
    build:  26 days

  Compare: 310 Gbp as 2-bit packed text = 77.5 GB
           ⇒ the SEARCHABLE INDEX is 7× SMALLER than
             the raw 2-bit text it indexes.
```

That last line is the whole promise of self-indexing in one measured
number: the index is not a tax on the data, it *is* the data in a form
you can query.

> **Java dev note.** "Prefix-free parse, then merge" is a **map-reduce
> over an LSM tree** in disguise: split at content-defined chunk
> boundaries (the rolling-hash trick behind `rsync` and behind
> content-defined chunking in restic/borg), build small immutable
> indexes, merge them. If you have tuned `TieredMergePolicy` in Lucene
> you have already reasoned about this exact trade — merge width versus
> write amplification versus peak memory. The strings community calls
> it Big-BWT; you call it compaction.

---

## 12. The memory table you came for

Bytes per input character, for `n` characters over alphabet size σ,
32-bit indices unless noted. "Real" uses `n = 3.1 × 10⁹` (GRCh38, σ=4).

| Structure | Bytes/char | For 3.1 Gbp | Note |
|---|---|---|---|
| Raw text (ASCII) | 1 | 3.1 GB | baseline |
| Raw text (2-bit) | 0.25 | 775 MB | DNA only |
| Trie of all suffixes | quadratic | ∞ | dead |
| Suffix tree, naive | 40–60 | 124–186 GB | 6 pointers/node |
| Suffix tree, Kurtz | 10–20 | 31–62 GB | SP&E 1999 |
| Suffix array, 32-bit | 4 | 12.4 GB | needs `n < 2³¹` |
| Suffix array, 64-bit | 8 | 24.8 GB | required above 2 GB |
| SA + LCP (int) | 8 | 24.8 GB | +4n transient (rank) |
| SA + LCP (byte+spill) | 5 | 15.5 GB | 1 B LCP, rare spills |
| Enhanced SA (+childtab) | 6–9 | 19–28 GB | = suffix tree |
| Suffix automaton, `int[σ]` | 8σ + 8 | ~100 GB | σ=4 flat arrays |
| Suffix automaton, hashed | 40–100 | 124–310 GB | JVM boxing |
| FM-index (bowtie-style) | 0.4–0.5 | 1.2–1.5 GB | L + occ + samples |
| FM-index (wavelet tree) | 0.3–1.0 | 1–3 GB | text, σ ≈ 200 |
| r-index | `O(r)` not `O(n)` | — | scales with runs |
| Move structure (Movi 2) | 8 B **per run** | — | not per character |

```
  THE THREE LINES THAT MATTER (3.1 Gbp)

  SUFFIX TREE       ~31 GB   answers everything, optimally
  SUFFIX ARRAY+LCP  ~25 GB   answers everything, same O()
  FM-INDEX          ~1.5 GB  count / locate / extract

  ⇒ 20× smaller than the array, 40× smaller than the
    tree, and HALF the size of the text it replaces.

  AND THE REPETITIVE CASE (310 Gbp = 100 genomes)

  suffix array (64-bit)   2,480 GB   ∝ n
  classical FM-index        ~100 GB  ∝ n·H_k
  2-bit text, no index        77 GB
  ropebwt3 BWT index          11 GB  ∝ r
```

---

## 13. In the real world

### 13.1 Genomics: the FM-index is the default, but not everywhere

| Tool | Structure | Note (as of Sept 2026) |
|---|---|---|
| Bowtie 2 | FM-index ×2 | offrate 5, ftab 10, ~3.2 GB |
| BWA | FMD-index | ~4.3 GB for human |
| bwa-mem2 | FM-index, wider occ | ~10 GB index, ~10 GB RAM |
| minimap2 | **minimizer hash** | long noisy reads, not FM |
| ropebwt3 | BWT + merge | 100 genomes → 11 GB |
| Movi 2 | move structure | 8 B/run, pangenome |

The split in that table is the lesson. **Short accurate reads
(Illumina, 100–150 bp, 0.1% error) → FM-index**, because exact matching
is nearly free and you want every position. **Long noisy reads
(PacBio/ONT, 10–100 kbp, 1–10% error) → minimizer hashing**, because an
exact 100-character match essentially never occurs, so an index tuned
for exact matching buys nothing. minimap2 does not use an FM-index and
is not worse for it. Illumina's DRAGEN goes further with an
FPGA-resident hash table, because a hash probe pipelines on an FPGA and
`LF`'s serial dependency chain does not. **The algorithm you pick is
downstream of the memory system you are picking it for.**

### 13.2 Language-model data: suffix arrays went mainstream

**Training-data deduplication.** Lee, Ippolito et al., *Deduplicating
Training Data Makes Language Models Better* (arXiv:2107.06499, ACL
2022), removed every substring of ≥ 50 tokens occurring more than once.
The tool (`google-research/deduplicate-text-datasets`, Rust) builds a
suffix array with a parallelised divide-and-conquer wrapper around
SA-IS. Their own numbers:

```
  C4 corpus       ~ 350 GB of text
  suffix array    ~ 2.7 TB  (8 bytes per byte)
  machine used    96 cores, > 600 GB RAM
  key trick       the SA is never randomly accessed —
                  stream it off disk and discard; only
                  the TEXT must be resident
```

"8 bytes per byte, 2.7 TB, and it still worked" is the most honest
advertisement for suffix arrays here: the structure is enormous and it
is *still* the cheapest correct answer, because nothing else finds all
duplicated 50-token spans in a 350 GB corpus.

**Infini-gram** (Liu et al., COLM 2024, arXiv:2401.17377) made the
suffix array a **serving** structure: an unbounded-order n-gram
language model over 5 trillion tokens, answered by SA range queries.

```
  index                7 bytes per token
                       (5-byte SA pointer + 2-byte token)
  corpus               5 trillion tokens (combined shards)
  build (1.4T tokens)  ~2 days, one 128-core node, 10 TB
  latency              ~20 ms for an n-gram count
                       <200 ms for a full next-token
                       distribution
```

Note the 5-byte pointer: `2^40` tokens is enough addressing, so they
refused to pay for 8-byte offsets — the same instinct as choosing
`VInt` over `int` in a postings list. It is used for membership testing
("was this exact 40-token span in the training data?"), contamination
auditing, memorisation studies, and n-gram/neural interpolation. If you
work near LLM data pipelines, the suffix array is now a tool you are
expected to know, not a 1990s curiosity.

### 13.3 Text and code search, and the libraries

Lucene deliberately does **not** use suffix structures — its term
dictionary is an FST, and leading wildcards go through term-level
automaton intersection, not substring indexing. That is right for
tokenised natural language. Where token boundaries fail, the industry
mostly uses **trigram indexes** (Russ Cox's `codesearch`, Sourcegraph's
`zoekt`) rather than suffix arrays, because trigram indexes are
incrementally updatable and suffix arrays are not.

| Property | Suffix array | Trigram index |
|---|---|---|
| Arbitrary substring | exact, `O(m log n)` | candidates + verify |
| Incremental update | rebuild the segment | append postings |
| Space | 4–8 bytes/char | ~1–2 bytes/char |
| Small alphabet (DNA) | works | useless (64 trigrams) |

| Library | Language | What it gives you |
|---|---|---|
| libsais 2.10.4 | C | SA, GSA, LCP, PLCP, BWT, unBWT |
| sdsl-lite | C++ | wavelet trees, CSA, FM-index, RMQ |
| Movi | C++ | move-structure pangenome index |
| ropebwt3 | C | terabase BWT build and search |
| jsuffixarrays | Java | DivSufSort, SA-IS, skew, qsufsort |
| Go stdlib | Go | `index/suffixarray` |

---

## 14. Failure modes, and how to debug them

**1. The 2 GB integer wall.** A 32-bit SA silently breaks above
`2³¹ − 1` positions: negative indices, or an index that "works" but
returns nonsense for the tail. libsais splits this into `libsais` and
`libsais64`; picking wrong compiles fine. *Check:* assert
`n < Integer.MAX_VALUE` at build time and round-trip a >2 GiB text in
CI if you claim to support one.

**2. Missing or non-unique sentinel.** Without a unique smallest
terminator, one suffix can be a prefix of another, the tree has
internal nodes that should be leaves, and SA-IS's LMS classification is
wrong at the boundary. *Symptom:* off-by-one in the last few rows only.
*Check:* `assert sa[0] == n − 1`.

**3. OOM during LCP, after SA succeeded.** Kasai needs the inverse SA;
peak is `13n`, not `9n` (§6.1). *Fix:* the PLCP path, which needs `Φ`
(phi — the array mapping each suffix to its predecessor in SA order)
instead of the rank array, and can run in-place over `SA` in libsais.

**4. Wide BW ranges destroy `locate` latency.** Low-complexity patterns
(`AAAA…`, a run of null bytes) match millions of positions. *Symptom:*
bimodal latency, p50 fine and p99.9 catastrophic. *Check:* histogram
`ep − sp` per query. *Fix:* reject or mask low-complexity seeds.

**5. Every `LF` step is a cache miss.** A 1.5 GB FM-index at 4 KiB
pages needs ~380,000 TLB entries; your CPU has ~1,500 L2 TLB entries.
Backward search over a 100-character read is 200 rank queries, each a
near-guaranteed TLB plus LLC miss.

```
  DEBUGGING RECIPE — is it memory, or is it me?

  perf stat -e cycles,instructions,cache-misses,\
      dTLB-load-misses,LLC-load-misses ./aligner ...

  Healthy FM-index workload:
    IPC          0.3 – 0.6      (yes, that low)
    LLC-miss/op  ~2 per pattern character

  If IPC is 0.05 and dTLB-load-misses dominate,
  enable huge pages:
    Linux: echo always > \
      /sys/kernel/mm/transparent_hugepage/enabled
    JVM:   -XX:+UseTransparentHugePages
  Typical win on FM-index search: 15–30%.
```

**6. Automaton memory explosion on large alphabets.** `3n` transitions
× a `HashMap` entry each — a 50 MB text needing 5 GB of heap. *Fix:*
flat `int[]` for σ ≤ 64, open-addressed `long → int` otherwise (§7.5).

**7. Building an index you then have to update.** None of these are
dynamic; there is no "insert a character into a suffix array" that is
not a rebuild. *Fix:* the Lucene answer — immutable segments plus a
merge policy. Index in batches, search the union, merge in the
background, accept a refresh interval. Anyone claiming a dynamic suffix
array is describing a rebuild or a rope of small ones.

**8. Trusting your SA without a checker.** SACAs are subtle and a
90%-correct one passes most tests. *Fix:* run the
Burkhardt-Kärkkäinen linear-time checker (verify `SA` is a permutation,
that adjacent first characters are non-decreasing, and that the induced
rank ordering is consistent), and separately verify that BWT → inverse
BWT round-trips byte for byte.

**9. The distinct-substring cross-check.** Compute distinct substrings
**three ways** — brute force on a 200-character string,
`n(n+1)/2 − ΣLCP`, and `Σ(len[v] − len[link[v]])`. If all three agree
on 1,000 random strings over a 3-letter alphabet, your SA, LCP and
automaton are all correct. This one test has more bug-finding power per
line than anything else in the string toolbox.

---

## 15. Why not the alternatives

**Not grep / `String.indexOf`?** It is `O(n)` per query, but modern
`indexOf` is *very* fast — Java 21+ uses a SIMD intrinsic scanning
gigabytes per second. Below roughly 10 MB of text and a few hundred
queries, an index wastes your build time. Measure before you index.

**Not the inverted index (doc 16)?** Token boundaries. It wins on every
query that respects them and is incrementally updatable, which no
suffix structure is.

**Not Aho-Corasick ([doc 18](18-String-Matching.md))?** Different
problem shape: it indexes the **patterns** and streams text past them;
suffix structures index the **text** and stream patterns past it. Fixed
pattern set (a WAF ruleset) plus a firehose of text → index the
patterns. Fixed text plus ad-hoc patterns → index the text.

**Not a suffix tree?** The enhanced suffix array matches every
complexity bound at a third of the memory with sequential access. Keep
the tree as an *explanatory* model — "this lcp-interval is that node" —
and ship the array.

**Not the automaton instead of the array?** Use it for online
construction, for matching many patterns against one fixed text with no
backtracking, or when the question is about the *set* of substrings.
Use the array when you need positions, when σ is large, or when you
want compression — there is no compressed suffix automaton worth
shipping, and there is a superb compressed suffix array.

**Not skip straight to the FM-index?** The direct route to the BWT is a
suffix array, so you pay `8n` transient bytes anyway unless you use
prefix-free parsing; and `locate` is `s` times slower than an explicit
SA lookup. For a 200 MB text that fits comfortably, the plain array is
simpler and faster. The FM-index earns its keep at scale or on
repetitive collections.

```
  DECISION FLOW
  ═══════════════════════════════════════════════════════
   Is the query a token?  ──yes──► inverted index (doc 16)
            │ no
            ▼
   Fixed pattern set, streaming text?
            │           └──yes──► Aho-Corasick (doc 18)
            │ no
            ▼
   Text under ~10 MB, few queries? ──yes──► indexOf
            │ no
            ▼
   Need incremental updates? ──yes──► trigram index
            │ no                       + segment merges
            ▼
   Highly repetitive (r/n < 0.01)?
            │           └──yes──► r-index / move structure
            │ no
            ▼
   Memory-bound, or text > a few GB?
            │           └──yes──► FM-index
            │ no
            ▼
   Need tree-shaped queries (repeats, LCE, matching
   statistics)?          ──yes──► SA + LCP + child table
            │ no
            ▼
   Plain suffix array (libsais / jsuffixarrays).
```

---

## 16. Summary: what you should now be able to explain

- [ ] Why indexing `n` suffixes indexes all `n(n+1)/2` substrings, and
      why the uncompressed trie of them is `O(n²)` — the "no degree-1
      internal node" argument behind path compression.
- [ ] Ukkonen's three tricks and the node-depth argument for `O(n)`;
      why nobody ships a suffix tree anyway (10–20 bytes/char, Kurtz
      1999, and a cache miss per pointer).
- [ ] SA-IS: S/L typing, LMS positions, the two induce passes, and
      `T(n) = T(n/2) + O(n)`.
- [ ] Kasai's `h` drops by at most 1, hence `O(n)` — and it costs `4n`
      extra bytes for the rank array (peak `13n`, not `9n`).
- [ ] The lcp-interval ⇔ suffix-tree-node correspondence, and why the
      enhanced suffix array replaces the tree at the same complexity.
- [ ] Automaton states = endpos classes; the `2n−1` / `3n−4` bounds;
      what the clone step repairs.
- [ ] All four applications by hand: `max LCP`; `n(n+1)/2 − ΣLCP` and
      `Σ(len − len∘link)`; `ep − sp`; max cross-owner LCP.
- [ ] `BWT[i] = T[SA[i]−1]`, the LF mapping, inversion as an `n`-step
      pointer walk, and backward search as `2m` rank queries that never
      touch the text — the self-index property.
- [ ] The SA-sampling trade (`--offrate`) and the `ftab` shortcut.
- [ ] Why `r`-bounded indexes exist: `SA` is `4n` regardless of
      compressibility, and `r = O(z log² n)`.
- [ ] The memory table in §12, at least to an order of magnitude, plus
      three real numbers: libsais ~73 MB/s on enwik9; infini-gram at
      7 bytes/token over 5T tokens; ropebwt3 at 11 GB for 100 genomes.

**Next:** [18 · String Matching and Text Algorithms](18-String-Matching.md)
— the safe-shift principle, KMP, Boyer-Moore, Aho-Corasick, bit-parallel
edit distance, and catastrophic regex backtracking as a live DoS vector.
The mirror image of this document: there the *patterns* get compiled
ahead of time and the text streams past, with no index and no build step.

---

## References

**Foundational**

- Weiner. *Linear pattern matching algorithms.* SWAT 1973. McCreight,
  JACM 23(2), 1976. Ukkonen, *On-line construction of suffix trees*,
  Algorithmica 14(3):249–260, 1995.
- Blumer et al. *The smallest automaton recognizing the subwords of a
  text.* TCS 40:31–55, 1985. Crochemore, *Transducers and
  repetitions*, TCS 45:63–86, 1986 (CDAWG).
- Manber, Myers. *Suffix arrays.* SODA 1990; SIAM J. Comput.
  22(5):935–948, 1993.
- Burrows, Wheeler. *A block-sorting lossless data compression
  algorithm.* DEC SRC Research Report 124, May 1994.

**Construction and enhancement**

- Kurtz. *Reducing the space requirement of suffix trees.* Software:
  Practice and Experience 29(13):1149–1171, 1999. (20 bytes/char worst
  case, 10.1 average over 42 files — still the standard citation.)
- Kasai, Lee, Arimura, Arikawa, Park. *Linear-time
  longest-common-prefix computation in suffix arrays.* CPM 2001.
- Kärkkäinen, Sanders. *Simple linear work suffix array construction.*
  ICALP 2003 (DC3 / skew). Nong, Zhang, Chan, DCC 2009 and IEEE Trans.
  Computers 60(10), 2011 (SA-IS).
- Abouelhoda, Kurtz, Ohlebusch. *Replacing suffix trees with enhanced
  suffix arrays.* J. Discrete Algorithms 2(1):53–86, 2004.

**Compressed self-indexes**

- Grossi, Vitter. *Compressed suffix arrays and suffix trees.* STOC
  2000. Ferragina, Manzini, *Opportunistic data structures with
  applications*, FOCS 2000, and *Indexing compressed text*, JACM
  52(4), 2005. Navarro, Mäkinen, *Compressed full-text indexes*, ACM
  Computing Surveys 39(1), 2007.
- Gagie, Navarro, Prezza. *Fully-functional suffix trees and optimal
  text searching in BWT-runs bounded space.* JACM 67(1), 2020.
- Kempa, Kociumaka. *Resolution of the Burrows-Wheeler Transform
  Conjecture.* FOCS 2020. (`r = O(z log² n)`)
- Nishimoto, Tabei. *Optimal-time queries on BWT-runs compressed
  indexes.* ICALP 2021 (move structure). Boucher et al., *Prefix-free
  parsing for building big BWTs*, Algorithms for Molecular Biology 14,
  2019.

**Systems and numbers** *(verified September 2026)*

- `IlyaGrebnov/libsais` `VERSION` 2.10.4; `Benchmarks.md` on a Ryzen 9
  9950X3D / 96 GB DDR5 — enwik9 13.63 s (73.4 MB/s) ST, 9.41 s
  (106 MB/s) MT, versus divsufsort 42.79 s (23.4 MB/s).
- Bowtie 2 manual, `bowtie2-build`: `--offrate` 5 (every 32nd row;
  ~340 MB of annotations for human), `--ftabchars` 10 (4 MiB table).
- Li. *BWT construction and search at the terabase scale.*
  Bioinformatics 40(12):btae717, 2024. `ropebwt3`: 100 human genomes
  in 21 h at 82 GB peak RAM → an 11 GB searchable index; 7.3 Tb of
  bacterial assemblies in 26 days.
- Zakeri et al. *Movi*, iScience 2024; *Movi 2*, bioRxiv October 2025
  / Bioinformatics 42(7), 2026 — 8 bytes per BWT-run row (16 in Movi
  1), >5× smaller in the most compressed variant; 7,692 bacterial
  genomes and 94 / 466 human haplotypes (HPRC R1 / R2).
- Lee, Ippolito et al. *Deduplicating Training Data Makes Language
  Models Better.* arXiv:2107.06499, ACL 2022, plus
  `google-research/deduplicate-text-datasets`: C4 (~350 GB) → a 2.7 TB
  suffix array on 96 cores with >600 GB RAM.
- Liu, Min, Zettlemoyer, Choi, Hajishirzi. *Infini-gram.* COLM 2024,
  arXiv:2401.17377 — 7 bytes/token, 5 T tokens, ~20 ms counts, <200 ms
  next-token distributions; 1.4 T tokens in ~2 days on 128 cores.
- `facebook/zstd` `lib/dictBuilder/` bundles `divsufsort.c` (COVER);
  default `--train` is `--train-fastcover=d=8,steps=4`.
  `iczelia/bzip3`: BWT via libsais, 16 MiB default block (max 511).
- Apache Lucene `Lucene90BlockTreeTermsWriter`: block sizes 25–48, FST
  term index over block prefixes. `carrotsearch/jsuffixarrays` and
  Go's `index/suffixarray` as JVM/Go reference implementations.
