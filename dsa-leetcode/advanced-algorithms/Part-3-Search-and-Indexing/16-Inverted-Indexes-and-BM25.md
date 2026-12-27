# Inverted Indexes and BM25

> **Where this sits.** Sixteenth document in **Advanced-Algorithms**, and
> the fifth of **Part 3 (Search and Indexing)**. Docs
> [12](12-Vector-Search-Foundations.md), [13](13-HNSW.md),
> [14](14-IVF-and-Quantization.md) and
> [15](15-Billion-Scale-and-DiskANN.md) built the **dense** half of
> retrieval: a query is a vector, a document is a vector, and the whole
> art is not computing distances. This document builds the **other
> half** — the one that has been in production since 1994, still wins on
> the queries your users actually type, and is the reason every serious
> 2026 retrieval stack is hybrid rather than purely neural.
>
> **This doc owns:** the inverted index as a matrix transpose and the
> three files it really is; **construction** by single-pass in-memory
> indexing and merge, and why that is an LSM-tree in a search hat;
> **compression** from the information-theoretic floor upward — d-gaps,
> variable byte, Simple9, PForDelta, frame-of-reference, Elias-Fano,
> Roaring — with bits-per-posting numbers you can budget against;
> **query evaluation** term-at-a-time versus document-at-a-time;
> **dynamic pruning** — MaxScore, WAND, Block-Max WAND and Block-Max
> MaxScore — derived, traced by hand, and mapped onto Lucene's on-disk
> impact blocks; **BM25** built from three separate ideas rather than
> presented as a formula, with `k1` and `b` tuned against real MS MARCO
> numbers; **phrase and proximity** and the two-phase iteration that
> makes them affordable; **filtering and faceting**, including the
> exact way a filter destroys your pruning; **Lucene** — segments,
> merge policy, live-docs, refresh; and the **hybrid** endgame.
>
> For the **product view** — fusion weights, reranker depth, when to
> buy a cross-encoder — read
> [AI-Engineering-in-Production 14: Hybrid Search and Reranking](../../AI-Engineering-in-Production/Part-3-Retrieval/14-Hybrid-Search-and-Reranking.md).
> That doc decides what to fuse. This one explains what is being fused.
>
> **Punchline:** a dense index spends nanoseconds to avoid **distance
> computations**. An inverted index spends nanoseconds to avoid
> **scoring documents at all** — and the entire modern design, from
> block-level max impacts to the shape of BM25's saturation curve,
> exists to answer one question: *can I prove this document cannot
> enter the top-k without looking at it?*

---

## 1. The felt problem: two failures, one system

Your RAG stack has a 0.91 recall@20 on the eval set you built in March.
In production it has a support ticket titled "search is broken". You
pull the failing queries. They look like this:

```
  QUERIES A DENSE INDEX GETS WRONG
  ═══════════════════════════════════════════════════
  "INC0294817"            ← ticket id, never trained
  "ORA-01555"             ← error code, one token
  "kafka.log.retention"   ← config key with dots
  "Nagarajan"             ← a colleague's surname
  "CVE-2026-31449"        ← identifier, high entropy
  "s3:GetObjectAcl"       ← IAM action, exact string
```

Every one of these is a **rare token carrying almost all the
information in the query**. A 1024-dimension embedding has 1024 floats
to describe a document; it structurally cannot reserve capacity for a
ticket id it has never seen. The encoder tokenises `INC0294817` into
four subwords, none of which mean anything, and returns a vector that
sits near "incident report" in general — which retrieves ten thousand
incident reports and not *the* one.

Now the mirror failure, from the lexical side:

```
  QUERIES A LEXICAL INDEX GETS WRONG
  ═══════════════════════════════════════════════════
  "how do I stop the pods restarting"
      → the doc says "CrashLoopBackOff remediation"
  "car won't start in the cold"
      → the doc says "low-temperature battery cranking"
  "who signs off on prod deploys"
      → the doc says "change approval board membership"
```

Zero term overlap, perfect semantic match. This is **vocabulary
mismatch**, measured and named by Furnas et al. in 1987: two people
choose the same term for the same concept less than **20%** of the
time.

> **Key idea.** Dense retrieval fails on **rare tokens**; lexical
> retrieval fails on **paraphrase**. These are not two points on a
> quality axis — they are orthogonal failure modes, which is exactly
> why fusing them works and why replacing one with the other never
> quite does.

**And the naive implementation is unaffordable.** Skip the index and
grep: 100 million documents at 2.5 KB each is 250 GB, so one query
costs 25 seconds even at a generous 10 GB/s of page-cache bandwidth,
and 1000 queries per second would need 25,000 machines. The index is
not an optimisation; it is the difference between a product and a
thought experiment.

---

## 2. The idea in one picture: transpose the matrix

A document store is a **forward index**: given a doc id, get its terms.
Search asks the opposite question. So build the transpose, once, at
write time, and pay for it forever at read time.

```
  FORWARD INDEX  (what a row store gives you)
  ──────────────────────────────────────────────────
  doc 1 → [cache, eviction, lru, cache, policy]
  doc 2 → [cache, coherence, mesi]
  doc 3 → [eviction, policy, sieve]
     ⋮
  doc N

  query "eviction"  ⇒ read all N rows, test each one
                    ⇒ O(N · L) per query


  INVERTED INDEX  (the transpose, built once)
  ──────────────────────────────────────────────────
  cache     → [1, 2]
  coherence → [2]
  eviction  → [1, 3]
  lru       → [1]
  mesi      → [2]
  policy    → [1, 3]
  sieve     → [3]

  query "eviction"  ⇒ read one list of length df
                    ⇒ O(df) per query
```

**Read it as:** the forward index is keyed by document, the inverted
index is keyed by term; searching is a lookup in the second and a scan
of one row, not a scan of the whole table.

- `df` — *document frequency*, the number of documents containing the
  term; the length of its postings list.
- `L` — average document length in tokens.
- `N` — number of documents in the collection.

The asymmetry is the whole game. `df` for a useful query term is
typically 10⁻⁵ to 10⁻² of `N`, so you have replaced a scan of `N` with
a scan of `0.001 N` — and the rest of this document drives that 0.001
down to 0.00002 by proving that most of the postings you *do* read
cannot change the answer.

> **Java dev note.** You have built this before and called it something
> else. A `Map<String, List<Long>>` from tag to entity ids, maintained
> alongside your entity table because `WHERE tags LIKE '%x%'` was
> killing Postgres — that is an inverted index. Lucene differs in three
> ways: the keys live in a succinct automaton instead of a `HashMap`,
> the value lists are delta-compressed instead of boxed `Long`s, and
> the whole structure is immutable so it needs no locks. Every one of
> those three choices is forced by scale, and each is derived below.

---

## 3. Anatomy: the three things an index actually stores

"Inverted index" names one of three structures that ship together. Get
the split clear now; every operational surprise later is one of these
three growing when you expected another to.

```
  ┌────────────────────────────────────────────────┐
  │ 1. TERM DICTIONARY                             │
  │    term → (df, cf, pointer into postings)      │
  │    sorted, prefix-compressed, FST-indexed      │
  │    size ∝ vocabulary V, not corpus size        │
  └───────────────────────┬────────────────────────┘
                          │ pointer
                          ▼
  ┌────────────────────────────────────────────────┐
  │ 2. POSTINGS (the inverted part)                │
  │    .doc  doc ids + term freqs   (always)       │
  │    .pos  positions              (phrases)      │
  │    .pay  offsets + payloads     (highlight)    │
  │    size ∝ total postings P = Σ_d |distinct(d)| │
  └────────────────────────────────────────────────┘

  ┌────────────────────────────────────────────────┐
  │ 3. FORWARD COLUMNS (the un-inverted part)      │
  │    norms       1 byte/doc/field  (BM25 length) │
  │    doc values  columnar, for sort/facet/filter │
  │    stored      the original text, for display  │
  │    size ∝ N × fields                           │
  └────────────────────────────────────────────────┘
```

### 3.1 The dictionary: why it is not a hash map

The dictionary maps roughly 10⁷–10⁸ distinct terms to file offsets.
A `HashMap<String, Long>` costs 90–120 bytes per term once you count
headers, pointers and the string — 5 GB of heap at 50 million terms,
doing nothing but pointing. Two properties buy that back:

1. **Sortedness.** Store terms sorted and share prefixes: `cache`,
   `caches`, `caching` become `cache` + `(5, "s")` + `(4, "hing")`.
   Real vocabularies are heavily prefixed — URLs, identifiers,
   morphology — so this typically removes half the bytes.
2. **Automaton indexing.** Lucene builds a **finite state transducer**
   (FST) over the *first term of each block* of the sorted dictionary.
   An FST is a deterministic automaton whose arcs carry outputs summed
   along the accepted path, so it stores a map, not just a set, and it
   shares suffixes as well as prefixes. It stays resident; the block it
   points at is read from disk.

```
  FST FOR {cache→7, cached→9, caches→11, cat→2}

     c ──a──┬── c ──h──e──┬─► [7]
            │              ├─d──► [9]
            │              └─s──► [11]
            └── t ────────────► [2]

  outputs are pushed toward the root and summed along
  the path, so shared suffixes stay shared
```

**Vocabulary growth is sublinear, which is why this works.** Heaps'
law:

```
  V(n) = k · n^β        k ≈ 30…100,  β ≈ 0.4…0.6
```

**Read it as:** the number of distinct terms grows as a fractional
power of the number of tokens, so doubling the corpus adds far less
than double the vocabulary.

- `V(n)` — distinct terms after `n` token occurrences.
- `β` (beta) — the growth exponent; empirically near 0.5 for English
  prose, closer to 0.7 for corpora full of identifiers, hashes and
  base64, which is why log search dictionaries explode.

> **Debugging hook.** If your term dictionary is a large fraction of
> your index, you are indexing high-entropy garbage: UUIDs, base64
> blobs, stack-trace hex addresses. The fix is an analyzer change (a
> token-length filter, a pattern-replace), not a bigger machine.

### 3.2 Postings: what one entry carries

The minimum posting is a doc id. Everything else is optional and
priced:

| Level | Stores | Enables | Rel. cost |
|---|---|---|---|
| `DOCS` | doc id | boolean, filters | 1.0 |
| `DOCS_AND_FREQS` | + tf | BM25, TF-IDF | ~1.3 |
| `..._AND_POSITIONS` | + positions | phrase, proximity | ~2.5–3 |
| `..._AND_OFFSETS` | + char offsets | fast highlighting | ~3.5–4 |

Costs are index-size multiples relative to docs-only on English prose;
measure your own, because the ratio tracks average term frequency.

The highest-leverage setting most teams never touch is turning
positions **off** for fields that never take a phrase query. A `tags`,
`status` or `owner_id` field gets positions by default in
Elasticsearch merely for being mapped `text`, and none of them will
ever be quoted.

> **Java dev note.** A postings list is exposed as a
> `DocIdSetIterator`: `nextDoc()`, `advance(target)`, and the sentinel
> `NO_MORE_DOCS = Integer.MAX_VALUE`. It is `Iterator<int>` with one
> extra method — `advance` is `NavigableSet.ceiling` — and *that* extra
> method is where every optimisation in section 8 lives. When you read
> Lucene source, treat `advance(target)` as "seek forward, using skip
> data, without decoding what you jumped over".

### 3.3 The forward columns nobody budgets for

BM25 needs each document's length at scoring time — a *forward* lookup
in the middle of an inverted scan — so Lucene keeps a **norms** column:
one byte per document per field, memory-mapped, addressed by doc id.

One byte, for a length that can be 100,000. `SmallFloat.intToByte4`
keeps small lengths exact and buckets larger ones geometrically.
Kamphuis et al. (ECIR 2020) tested whether this "often maligned
approximation of document length" costs effectiveness, across eight
BM25 variants on three newswire collections, and found **no
significant differences**. The lossy byte saves 3 bytes per doc per
field on a structure that must be random-accessed during scoring.

Doc values are the columnar store used for sorting, faceting and
numeric range filters. Stored fields are the raw text, block
compressed, read only for the top-k you return — and in a typical
deployment they are the **largest** component of the index, larger
than the postings, which surprises everyone the first time they look.

---

## 4. Construction: sort, spill, merge

You cannot build the transpose in memory when the corpus does not fit
in memory. The canonical algorithm is **SPIMI** — single-pass in-memory
indexing (Heinz and Zobel, 2003; Manning, Raghavan and Schütze, ch. 4).

```
  SPIMI
  ═════════════════════════════════════════════════
  buffer = new HashMap<term, growable postings list>
  for each document d:
      for each (term, position) in analyze(d):
          buffer[term].append(d, position)
      if memory(buffer) > BUDGET:
          sort buffer keys
          write one immutable segment to disk
          buffer = new HashMap<>()
  merge all segments
```

Two properties matter, both subtle:

1. **No global sort.** Classic blocked sort-based indexing materialises
   `(term, docid)` pairs and sorts them externally. SPIMI never
   materialises the pairs — the hash map *is* the grouping, and only
   the keys are sorted, at flush time.
2. **The flush is a complete, queryable index over a subset of
   documents.** Everything else hangs on this.

That second property is what Lucene calls a **segment**: an immutable,
self-contained inverted index over some documents. An index is a list
of segments; a search is a search of every segment, merged.

```
  SEGMENT LIFECYCLE
  ═════════════════════════════════════════════════

  IndexWriter RAM buffer (default 16 MB in Lucene;
  Elasticsearch uses 10% of heap across shards)
        │
        │ flush (refresh_interval, default 1s in ES)
        ▼
  ┌─────┐ ┌─────┐ ┌─────┐ ┌─────┐ ┌─────┐  small,
  │ s1  │ │ s2  │ │ s3  │ │ s4  │ │ s5  │  numerous
  └──┬──┘ └──┬──┘ └──┬──┘ └──┬──┘ └──┬──┘
     └───────┴───┬───┴───────┴───────┘
                 │ background merge
                 ▼
             ┌───────┐
             │  S12  │   fewer, larger, sorted-merge
             └───────┘   of postings lists
                 │
                 ▼ (repeat, tiered)
             ┌───────────┐
             │    S99    │  capped at 5 GB by default
             └───────────┘
```

**Merging two postings lists is a linear merge of two sorted int
streams**, with the second segment's doc ids shifted by the first
segment's document count; term dictionaries merge the same way. That
is why segments are immutable and why doc ids are *local*, dense and
reassigned on merge.

**Deletes cannot be applied in place** because postings are packed and
immutable. Each segment carries a `.liv` file — a bitset of live
documents — and deleted documents are filtered at read time, removed
physically only on merge. Updates are delete-plus-insert.
Consequences:

- A deleted document still occupies disk and still counts in `df`
  until its segment is merged, so **scores drift** in a
  heavily-updated index.
- An index with 30% deletes does about 30% wasted iterator work.
- The "fix" — force-merging — rewrites everything and produces one
  enormous segment that then never gets merged again, which is why it
  is the single most-regretted operation in Elasticsearch. Use
  `only_expunge_deletes`, or leave the merge policy alone.

> **Java dev note.** This is generational garbage collection with
> different nouns. The RAM buffer is eden. A flush is a young
> collection producing an immutable object. Tiered merging is
> promotion, with the same quadratic-work risk if you tune it wrong.
> `.liv` bitsets are tombstones. `forceMerge(1)` is
> `System.gc()` — it does exactly what it says, at a cost you did not
> intend, and it permanently changes the shape of the heap.

**And it is an LSM-tree.** Buffer in memory, flush immutable sorted
runs, merge in the background, tombstone deletes, amplify writes to
make reads cheap. Doc [17](17-LSM-Trees-and-B-Trees.md) derives the
read/write/space amplification triangle formally; everything it says
about compaction applies here verbatim, with "segment" for "SSTable"
and "merge policy" for "compaction strategy".

---

## 5. Compressing postings: the floor, then the codecs

### 5.1 Why compression is a latency optimisation

The reflex is that compression trades CPU for space. In an inverted
index it usually trades CPU for *less* CPU, because posting lists are
read sequentially and the bottleneck is memory or disk bandwidth. A
codec that decodes at 1.5 GB/s but halves the bytes beats a codec that
decodes at 4 GB/s if you are fetching from anything slower than L3.
The rule of thumb the field converged on: **prefer the codec with the
best compression among those that decode faster than your storage can
feed them.** That is why SIMD-friendly block codecs won and bit-level
arithmetic coding never shipped.

### 5.2 D-gaps and the information-theoretic floor

Doc ids in a postings list are sorted and unique. Store differences:

```
  docids  : 4, 9, 21, 42, 43, 44, 90
  d-gaps  : 4, 5, 12, 21,  1,  1, 46
```

**Read it as:** replace each id with its distance from the previous
one, so the magnitudes shrink from "as large as N" to "as large as the
local sparsity", and small numbers cost fewer bits.

How few bits are we *allowed* to use? A postings list of length `df`
over `N` documents is a choice of `df` items from `N`, so:

```
  bits_min = log2( C(N, df) )

  bits per posting
      = (1/df) · log2( C(N, df) )
      ≈ log2( N / df ) + log2(e)
      = log2( N / df ) + 1.4427
```

**Read it as:** the cheapest possible encoding of a random `df`-subset
of `N` documents costs a little over `log2(N/df)` bits per posting —
the log of the average gap, plus about one and a half bits.

- `C(N, df)` — binomial coefficient, "N choose df".
- `log2(e)` = 1.4427 — the constant that falls out of Stirling's
  approximation of the binomial.

Two worked cases at `N` = 100,000,000:

```
  df = 1,000,000   (a normal content word)
     N/df = 100  →  6.64 + 1.44 =  8.08 bits ≈ 1.01 B
  df = 50,000,000  (a stopword, in half the corpus)
     N/df = 2    →  1.00 + 1.44 =  2.44 bits ≈ 0.31 B
  df = 12         (a ticket id)
     N/df = 8.3e6 → 23.0 + 1.44 = 24.4 bits ≈ 3.05 B
```

This is the yardstick. Every codec below is judged by how close it gets
to those numbers and how fast it decodes.

> **Key idea.** Real postings beat the bound. The formula assumes doc
> ids are *random*; they are not. Documents from the same site, the
> same customer, the same day cluster, so gaps are bursty and a codec
> that adapts per block does better than `log2(N/df) + 1.44`.
> Deliberately **reordering doc ids** to increase that clustering —
> recursive graph bisection (Dhulipala et al., KDD 2016) — buys 10–30%
> index size and a query speedup for free at merge time. Lucene has a
> binary-partitioning merge policy on the Lucene 11 feature list
> (as of September 2026) doing exactly this.

### 5.3 Variable byte, and its two children

**VByte.** Seven data bits per byte, top bit is a continuation flag.

```
  value 5      → 0000 0101                    (1 byte)
  value 130    → 1000 0010  0000 0001         (2 bytes)
                 ^cont       ^stop
  decode: while (b & 0x80) accumulate 7 bits
```

VByte's virtue is that it is byte-aligned, trivial and universal
(Protobuf varints, UTF-8's spiritual cousin). Its two vices:

1. **A floor of 8 bits per value.** For the stopword above, entropy
   says 2.44 bits and VByte spends 8 — a 3.3× waste on exactly the
   longest lists, which is where you spend your time.
2. **A data-dependent branch per byte.** Modern cores hate it; a
   mispredicted branch every ~1.5 bytes costs more than the shifts.

**Group varint** (Google's web-index papers) fixes the branching: four
values behind a control byte holding four 2-bit lengths, so there is
one unpredictable branch per *four* values and the control byte can
drive a shuffle-table lookup. **StreamVByte** (Lemire, Kurz, Rupp,
2017) goes further by splitting control bytes and data into separate
streams, making decode a `_mm_shuffle_epi8` per group with no
byte-level branching — published rates around 4 billion integers per
second per core, roughly double group varint.

### 5.4 Word-aligned packing: Simple9 and friends

Give up byte alignment; keep word alignment. **Simple9** packs as many
values as possible into one 32-bit word: 4 selector bits pick one of
nine layouts for the remaining 28 bits.

| Selector | Values | Bits each | Wasted bits |
|---|---|---|---|
| 0 | 28 | 1 | 0 |
| 1 | 14 | 2 | 0 |
| 2 | 9 | 3 | 1 |
| 3 | 7 | 4 | 0 |
| 4 | 5 | 5 | 3 |
| 5 | 4 | 7 | 0 |
| 6 | 3 | 9 | 1 |
| 7 | 2 | 14 | 0 |
| 8 | 1 | 28 | 0 |

Decoding is a switch on 4 bits into nine unrolled loops — no
data-dependent branches inside a word. Simple16 adds seven mixed
layouts for a few percent more. On a stopword list with gaps of 1 and
2, Simple9 reaches 1–2 bits per posting, hitting the entropy floor
VByte missed by 3×.

### 5.5 Frame of reference, and patching

**FOR** (frame of reference): take a block of 128 values, compute
`b = ceil(log2(max+1))`, and bit-pack all 128 at exactly `b` bits.
Decoding is branch-free SIMD — shift, mask, store. Its weakness is one
outlier: 127 gaps of 3 plus a single gap of 40,000 forces `b = 16` and
wastes 14 bits × 127.

**PForDelta** (Zukowski et al., ICDE 2006) patches that: choose `b` so
about 90% of values fit and store the rest as **exceptions** in a side
list, threading a linked list of exception positions through the
packed slots. NewPFD/OptPFD (Yan, Ding, Suel, WWW 2009) improve the
exception encoding and pick `b` to minimise actual bits rather than by
a fixed percentile. **SIMD-BP128** (Lemire and Boytsov, 2015) takes
FOR to its end — 16 blocks of 128 integers, 128-bit aligned, decoded
entirely in vector registers, roughly twice the speed of varint-G8IU
and PFOR while saving up to 2 bits per integer.

**This is what Lucene actually does.** In `Lucene101PostingsFormat` and
its successors (Lucene 10.x, current release 10.5.1 as of September
2026):

- `BLOCK_SIZE` = **128** documents, fixed. Doc-id deltas are FOR-packed
  at a per-block bit width; frequencies use PFOR; positions use
  variable-length bytes; the tail beyond the last full block is VInt.
- **Level-0 skip data** is interleaved *before every block*: the last
  doc id of the block, the file pointer, the packed block length, and
  the block's impacts.
- **Level-1 skip data** every `SKIP_FACTOR = 32` blocks, i.e. every
  **4,096 documents**.

```
  ONE TERM'S POSTINGS ON DISK (.doc), LUCENE 10.x
  ═══════════════════════════════════════════════════
  term "eviction", df = 9,000
     │
     ▼
  ┌─────────────────────────────────────────────┐
  │ L1 skip  (covers 32 blocks = 4096 docs)     │
  ├─────────────────────────────────────────────┤
  │ L0 skip: lastDoc, fp, len, IMPACTS          │
  │ block 0: 128 d-gaps  FOR-packed @ b bits    │
  │          128 freqs   PFOR-packed            │
  ├─────────────────────────────────────────────┤
  │ L0 skip: lastDoc, fp, len, IMPACTS          │
  │ block 1: ...                                │
  ├─────────────────────────────────────────────┤
  │                    ⋮                        │
  ├─────────────────────────────────────────────┤
  │ L1 skip  (next 4096 docs)                   │
  │                    ⋮                        │
  ├─────────────────────────────────────────────┤
  │ VInt tail: the last (df mod 128) postings   │
  └─────────────────────────────────────────────┘

  IMPACTS = a pruned list of (freq, norm) pairs that
  dominate the block. Section 8 is entirely about
  what you can prove with them.
```

Two levels are enough because `advance(target)` costs
`O(32 + 128)` decoded values in the worst case: one L1 hop to within
4,096 documents, one linear walk over L0 entries, one block decode.

### 5.6 Elias-Fano: the one with a bound

Elias-Fano is the one codec with a proof attached, and the only one
with random access:

```
  ℓ = floor(log2(N / df))       low bits per value
  low  : df · ℓ bits, packed contiguously
  high : unary bucket occupancy, df 1s and ≤ df 0s
                                →  ≤ 2·df bits
  total: df·(ℓ + 2) bits, within 2 bits of optimal
```

**Read it as:** keep the noisy low-order bits raw and packed, and store
the well-behaved high-order bits as a bucket-count bitmap costing at
most two bits per element; a constant-time **select** over that bitmap
("position of the i-th set bit") gives O(1) random access, so the
structure *is* its own skip list.

- `ℓ` — low bits kept per value; `df` and `N` as before.

**Partitioned Elias-Fano** (Ottaviano and Venturini, SIGIR 2014) cuts
the list into variable-length partitions and picks the encoding per
partition by dynamic programming, recovering the clustering plain
Elias-Fano ignores. It is the best published space/speed point and
**PISA**'s default.

Approximate published figures on Gov2 (25.2M documents, ~5.5 billion
postings) — a ranking, not a guarantee; they move with collection,
doc-id ordering and implementation:

| Codec | bits/posting | Decode speed | Random access |
|---|---|---|---|
| VByte | 8–11 | medium | no |
| StreamVByte | 8–11 | very fast | no |
| Simple9/16 | 6–8 | fast | no |
| PForDelta / OptPFD | 5–7 | fast | block only |
| SIMD-BP128 | 6–8 | fastest | block only |
| Partitioned EF | 4–5 | fast | yes, O(1) |

Sources: Pibiri and Venturini, *Techniques for Inverted Index
Compression*, ACM Computing Surveys (arXiv:1908.10598); Lemire and
Boytsov (2015); Ottaviano and Venturini (2014).

### 5.7 Roaring: the codec for the filter half

Postings are for **scoring**. A filter is different — an unordered
membership test, reused across queries, intersected with other
filters, never scored — and for that you want a bitmap. But a plain
bitmap over 100M documents costs 12.5 MB regardless of cardinality:
great for `status:active` (40% of docs), catastrophic for
`customer_id:8841` (30 docs). **Roaring bitmaps** (Lemire et al., SPE
2016) chunk the id space into 2¹⁶-document windows and choose a
container per chunk:

```
  PER-CHUNK CONTAINER CHOICE  (chunk = 65,536 docs)
  ═══════════════════════════════════════════════════
    cardinality ≤ 4096   → ARRAY  : sorted uint16[]
                            cost = 16 bits / value
    cardinality > 4096   → BITMAP : 65,536 bits
                            cost = 65536/card bits
    few long runs        → RUN    : (start,len) pairs
                            cost = 32 bits / run

  Crossover: 16 bits/value = 65536/card bits/value
             ⇒ card = 4096.  The rule is not a
             heuristic; it is where the two costs
             cross exactly.
```

**Read it as:** each 64k-document window independently picks the
cheapest of three representations, so one structure is simultaneously
efficient for sparse, dense and run-heavy filters without you tuning
anything.

Intersections exploit the type pair: bitmap-and-bitmap is a word-wise
AND at 64 documents per instruction, array-and-bitmap is a probe per
element, array-and-array is a galloping merge. Published results put
Roaring from several times to two orders of magnitude ahead of the
older RLE families (WAH, Concise, EWAH) while also compressing better.
You meet it in Lucene's `RoaringDocIdSet` for cached filters, and in
ClickHouse, Doris, StarRocks, Pinot, Redpanda and Spark via CRoaring
or the Java `RoaringBitmap` library.

> **Java dev note.** Roaring's container choice is the same decision
> the JDK makes for you in miniature: `EnumSet` compiles to a `long`
> bitmask when the universe is small, `HashSet<Integer>` stores boxed
> objects when it is sparse, `BitSet` when it is dense. Roaring just
> makes the choice **per 64k window at runtime, and re-makes it after
> every mutation**. If you have ever written
> `card < threshold ? new HashSet<>() : new BitSet()`, you have written
> a one-container Roaring.

Which container you get is decided by your **hash function and doc-id
assignment**, which is the thread back to doc
[01](../Part-1-Probabilistic-and-Streaming/01-Hashing-Theory.md): a
weak id assignment scatters what should be clustered, turns array
containers into bitmap containers, and silently triples filter size.

---

## 6. Scoring: from counting to BM25

### 6.1 The three failures of raw term frequency

Start from the dumbest possible score: count the query terms.

```
  score(q, D) = Σ_(t ∈ q)  f(t, D)
```

- `f(t, D)` — the raw count of term `t` in document `D`.

It fails three ways, and BM25 is exactly the three fixes, applied in
order.

| Failure | Example | The fix |
|---|---|---|
| All terms count equally | "the" outweighs "MESI" | IDF |
| Counts grow without limit | 100 hits ≠ 100× as relevant | saturation (`k1`) |
| Long docs win by default | a book contains everything | length norm (`b`) |

### 6.2 Fix one: IDF, derived rather than asserted

Ask the probabilistic question directly. Let `R` be the event "this
document is relevant". Rank by the odds ratio, and assume terms are
conditionally independent given relevance (wrong, useful). The
Robertson–Spärck Jones weight for a term with no relevance feedback
reduces to:

```
                    N − df(t) + 0.5
  IDF(t) = ln( 1 + ───────────────── )
                      df(t) + 0.5
```

**Read it as:** a term is worth the log-odds that seeing it means you
are looking at a relevant document rather than a random one; terms in
almost every document carry almost no information and score near zero.

- `df(t)` — document frequency of `t`.
- `N` — number of documents.
- the `0.5`s — the Robertson–Spärck Jones smoothing constants, which
  keep the ratio finite when `df` is 0 or `N`.
- the `1 +` — Lucene's addition, which guarantees `IDF ≥ 0` even for a
  term in more than half the collection. The textbook form
  `log((N − df + 0.5)/(df + 0.5))` goes **negative** there, which lets
  a document be penalised for containing a query term. That is a real
  bug in naive implementations, and it is why the Lucene form is now
  the de facto standard.

Sanity-check the weights at `N` = 10,000,000:

```
  df = 10          → IDF = ln(1 + 9999990/10.5)   = 13.77
  df = 10,000      → IDF = ln(1 + 9990000/10000)  =  6.91
  df = 1,000,000   → IDF = ln(1 + 9000000/1000000)=  2.30
  df = 5,000,000   → IDF = ln(1 + 5000000/5000000)=  0.69
  df = 9,900,000   → IDF = ln(1 + 100000/9900000) =  0.01
```

Three orders of magnitude of `df` buy a factor of 20 in weight. That
smooth decay is why modern engines mostly do **not** need a stopword
list — "the" scores 0.01 and is outvoted. What it does not fix is the
*cost* of reading a 9.9-million-entry postings list, which is section
8's problem and why stopwords still hurt latency long after they
stopped hurting quality.

### 6.3 Fix two: saturation, and where `k1` comes from

A document mentioning "cache" twelve times is not twelve times more
about caching than one mentioning it once. The 2-Poisson / **eliteness**
model gives the shape: a term is either *elite* for a document (the doc
is about it) or not, and observed frequency is evidence for eliteness
with rapidly diminishing returns. The saturating function that fits:

```
              f
  sat(f) = ───────           (k1 > 0)
            f + k1
```

**Read it as:** the contribution of a term climbs steeply for the first
few occurrences and then flattens toward a ceiling, so the tenth
occurrence adds far less than the second.

- `k1` — the saturation parameter; it is the frequency at which the
  term reaches **half** its maximum contribution.

BM25 uses `f(k1+1)/(f+k1)` rather than `f/(f+k1)`: the same curve
scaled so `f = 1` gives exactly 1.0. It multiplies all scores by a
constant and cannot change a ranking.

```
   term contribution vs raw frequency, k1 = 1.2
   ──────────────────────────────────────────────
   2.2 ┤                         ╭──────────────
       │                 ╭───────╯
   1.5 ┤          ╭──────╯
       │      ╭───╯
   1.0 ┤   ╭──╯
       │  ╭╯
   0.5 ┤ ╭╯
       │╭╯
   0.0 ┼┴────┬────┬────┬────┬────┬────┬────┬───
       0     2    4    6    8   10   12   14  f

   f=1 → 1.00   f=3 → 1.57   f=12 → 2.00
   ceiling = k1 + 1 = 2.2, approached but never met
```

Memorise the two limits; they are how you reason about `k1` without
experiments. At `k1 → 0` the curve becomes a step and every document
with `f ≥ 1` scores identically — **BM25 degenerates to a binary,
IDF-only model**. At `k1 → ∞` it becomes linear — **BM25 degenerates
to TF-IDF**, keyword-stuffing vulnerability included. So `k1`
interpolates between "does the term appear" and "how often", and the
usual 1.2–2.0 sits much closer to the binary end than people expect.

### 6.4 Fix three: length normalisation, and where `b` comes from

Long documents have higher term frequencies for two different
reasons: they are **verbose** (same content, more words) or
**multi-topic** (more content). You want to penalise the first, not
the second, and you cannot tell them apart — so interpolate:

```
  norm(D) = 1 − b + b · (len_D / L_avg)      0 ≤ b ≤ 1
```

**Read it as:** scale `k1` by a factor that is 1 for an
average-length document, larger for long ones and smaller for short
ones, with `b` choosing how much of that scaling to apply.

- `len_D` — length of document `D` in tokens (Lucene: the byte-encoded
  norm).
- `L_avg` — mean document length across the collection.
- `b` — length-normalisation strength: `b = 0` disables it entirely,
  `b = 1` normalises fully by relative length.

The scaled saturation constant `k1 · norm(D)` makes a long document
need proportionally more occurrences to reach the same point on the
curve. That is the entire mechanism.

### 6.5 BM25, assembled

```
  BM25(q, D) = Σ_(t ∈ q)  IDF(t) · S(t, D)

                       f(t,D) · (k1 + 1)
  S(t,D) = ────────────────────────────────────────
           f(t,D) + k1·(1 − b + b·(len_D / L_avg))
```

**Read it as:** score a document by summing, over query terms, the
term's information content times a saturating function of how often it
occurs, where the saturation point is stretched in proportion to how
long the document is.

- everything is defined above; there are exactly two free parameters,
  `k1` and `b`, and BM25 has no others.

Lucene's defaults are `k1 = 1.2`, `b = 0.75`, and they have been since
`BM25Similarity` became the default scoring in Lucene 6 (2016).

### 6.6 A worked micro-example you can check by hand

Five documents, one query term, `k1 = 1.2`, `b = 0.75`.

| Doc | len | f("cache") | contains |
|---|---|---|---|
| D1 | 8 | 3 | short, on-topic |
| D2 | 40 | 3 | medium |
| D3 | 8 | 1 | short, mentions it once |
| D4 | 100 | 12 | long, mentions it a lot |
| D5 | 8 | 0 | no match |

```
  L_avg = (8 + 40 + 8 + 100 + 8) / 5 = 164/5 = 32.8
  df("cache") = 4,  N = 5
  IDF = ln(1 + (5 − 4 + 0.5)/(4 + 0.5))
      = ln(1 + 0.3333) = 0.2877
```

Now the per-document saturation denominator
`K = k1·(1 − b + b·len/L_avg)`:

```
  D1: len/L = 0.244 → K = 1.2·(0.25+0.183) = 0.5195
  D2: len/L = 1.220 → K = 1.2·(0.25+0.915) = 1.3976
  D3: len/L = 0.244 → K = 0.5195
  D4: len/L = 3.049 → K = 1.2·(0.25+2.287) = 3.0439
```

And the scores, `IDF · f·2.2/(f + K)`:

```
  D1: 0.2877 · (3·2.2)/(3 + 0.5195)  = 0.2877·1.875 = 0.540
  D4: 0.2877 · (12·2.2)/(12 + 3.044) = 0.2877·1.755 = 0.505
  D2: 0.2877 · (3·2.2)/(3 + 1.398)   = 0.2877·1.501 = 0.432
  D3: 0.2877 · (1·2.2)/(1 + 0.5195)  = 0.2877·1.448 = 0.417
  D5: 0

  RANKING:  D1 > D4 > D2 > D3
```

Read what just happened, because it is the whole point of the formula:

- **D4 has four times D1's term count and loses.** Saturation shrank
  the 4× gap in `f` to a 1.27× gap in `sat(f)` (2.00 vs 1.57), and
  length normalisation then more than ate that, because D4 is 12.5×
  longer than D1.
- **D1 and D2 have identical `f` and rank apart** on length alone.
- **Raw TF-IDF would rank D4 first**, at `12 × 0.2877 = 3.45` against
  D1's 0.86. The fix is not cosmetic; it changes the answer.

Now turn the knobs on the same corpus:

```
  b = 0  (length normalisation OFF, K = 1.2 for all)
    D4: 0.2877 · 26.4/13.2 = 0.575   ← now first
    D1: 0.2877 ·  6.6/4.2  = 0.452
    RANKING: D4 > D1 > D2 = D3       (ranking flips)

  k1 → 0  (pure binary, saturation immediate)
    every doc with f ≥ 1 scores exactly IDF = 0.2877
    RANKING: D1 = D2 = D3 = D4       (all tied)

  k1 = 5, b = 0.75  (nearly linear TF)
    D4: 0.2877 · (12·6)/(12 + 12.68) = 0.839  ← first
    D1: 0.2877 · ( 3·6)/(3 + 2.165)  = 1.003  ← still first
    RANKING: D1 > D4, but the gap narrows from
    0.035 to 0.164 in D1's favour — with b applied,
    raising k1 punishes long docs *more*, not less,
    because K scales with k1 too.
```

That last one is the non-obvious interaction and the reason grid search
beats intuition: **`k1` and `b` are not independent knobs**, because
`b`'s effect enters the formula multiplied by `k1`.

### 6.7 Tuning `k1` and `b` with numbers, not vibes

Real anchors on MS MARCO passage (8.84M passages, dev-small, Anserini,
figures as of September 2026):

| Setting | k1 | b | MRR@10 | R@1000 |
|---|---|---|---|---|
| Anserini default | 0.9 | 0.4 | 0.1840 | 0.8526 |
| Tuned (grid) | 0.82 | 0.68 | 0.1874 | 0.8573 |
| Lucene default | 1.2 | 0.75 | ~0.18 | ~0.85 |

Three lessons live in that table. **The prize is small** — a full grid
search bought 1.8% relative MRR@10, so if your quality gap is 20%, the
parameters are not it; your analyzer, fields or chunking are. **`b`
moves more than `k1`** — MS MARCO passages are short and uniform, so
tuned `b` rose 0.4 → 0.68, and on a corpus mixing 200-word stubs with
20,000-word references it matters far more. **Defaults differ between
systems** for collection-dependent, not principled, reasons: Anserini
ships 0.9/0.4 because that worked on MS MARCO, Lucene ships 1.2/0.75
because that is what Robertson found on TREC newswire.

Trotman, Puurula and Burgess (ADCS 2014, best paper) searched
`b ∈ [0,1]` and `k1 ∈ [0,3]` across many ranking functions and found
that once each is properly trained the differences largely vanish. Add
Kamphuis et al. (ECIR 2020) finding no significant differences among
**eight** BM25 variants, and the guidance is blunt:

> **Key idea.** Do not pick a BM25 *variant*. Pick your **analyzer**,
> your **field weights**, and then grid-search `k1 ∈ [0.5, 2.0]` and
> `b ∈ [0.3, 0.9]` on your own labelled set. The variant literature is
> a solved, low-stakes question; the analyzer is where the wins are.

**Practical starting points by corpus shape:**

| Corpus | k1 | b | Why |
|---|---|---|---|
| Short passages, uniform | 0.9 | 0.4–0.6 | length signal is weak |
| Web pages, mixed | 1.2 | 0.75 | the classic default |
| Long technical docs | 1.2 | 0.3–0.5 | long ≠ verbose here |
| Titles, product names | 1.2 | 0.9 | length is pure noise |
| Code / logs | 0.9 | 0.2 | repetition is structural |

**BM25F** is the one variant that genuinely matters, because it fixes
a structural bug. Scoring `title` and `body` separately and adding
gives you two saturation curves, so a term appearing 3 times in each
field saturates twice. BM25F **combines the frequencies first**, each
weighted and length-normalised per field, then saturates once:

```
  f̃(t, D) = Σ_(fields s)  w_s · f(t, D_s)
                          ───────────────────────────
                          1 − b_s + b_s·(len_s / L_s)

  then score with the single-field BM25 using f̃
```

**Read it as:** normalise and weight each field's count, add them into
one pseudo-frequency, and saturate that once — so a term cannot buy two
independent trips up the saturation curve by appearing in two fields.

- `w_s` — weight of field `s` (title might be 3–10× body).
- `b_s`, `L_s` — per-field length normalisation and mean length.

Elasticsearch's `multi_match` with `type: most_fields` is the naive
double-saturation version; `type: cross_fields` is the BM25F-shaped
one. That distinction is worth more than any `k1` tuning you will ever
do on a multi-field index.

---

## 7. Query evaluation: term-at-a-time vs document-at-a-time

You have `|q|` postings lists and want the top `k` by BM25. There are
two orders in which to consume them, and the choice is a memory
argument, not a taste argument.

```
  TERM-AT-A-TIME (TAAT)
  ═══════════════════════════════════════════════════
  acc = new float[N]                 ← accumulators
  for each term t in q:              ← outer loop: terms
      for each (d, f) in postings(t):
          acc[d] += IDF(t)·S(t,d)
  heap = top-k of acc

  + one perfectly sequential pass per list
  + trivially parallel over terms
  − O(N) accumulator memory, or a hash map with
    unpredictable growth
  − cannot terminate early: no document's score is
    final until the last list is consumed

  DOCUMENT-AT-A-TIME (DAAT)
  ═══════════════════════════════════════════════════
  cursors = one iterator per term, all sorted by doc
  heap = bounded min-heap of size k
  while some cursor is alive:
      d = min(cursor.doc for all cursors)
      s = Σ over cursors positioned at d
      heap.offer(d, s)               ← score is FINAL
      advance every cursor at d

  + O(k) memory, independent of N
  + score is complete the moment it is computed
    ⇒ a threshold exists ⇒ pruning is possible
  − |q|-way merge: a heap or linear min over cursors
    on every document
```

**Read it as:** TAAT finishes one term before starting the next and so
must remember partial scores for every document; DAAT finishes one
document before starting the next and so needs only the top-k heap.

- `acc` — accumulator array, one float per document.
- `θ` (theta) — the *threshold*: the k-th best score seen so far. It
  exists only in DAAT, and it is the single most valuable number in the
  whole query.

At `N` = 100M, TAAT's accumulator array is 400 MB **per concurrent
query**. That alone ended the argument; every modern engine —
Lucene, PISA, Tantivy, Vespa — is DAAT. TAAT survives in one niche:
**impact-ordered** indexes, where postings are sorted by score rather
than doc id and the scan is stopped after a budget (score-at-a-time,
used by JASS and revived for learned sparse retrieval in section 12).

> **Java dev note.** DAAT is a k-way merge of sorted iterators, exactly
> what you would write with a `PriorityQueue<Cursor>` keyed on current
> doc id — and Lucene's `DisiPriorityQueue` is literally that, with the
> boxing removed and the sift-down specialised. The top-k heap is a
> bounded min-heap: offer, and if `size > k`, poll the minimum. Its
> current minimum **is** `θ`. Lucene pushes that value back down into
> the iterators via `setMinCompetitiveScore(float)` — a bounded queue
> that talks *back* to its producer, which is precisely backpressure.

---

## 8. Dynamic pruning: proving a document cannot win

Everything so far still touches every matching document. The last
factor of 10–50 comes from not doing that.

### 8.1 The upper bound that makes it legal

For each term, precompute `ub(t)` — the maximum score any document can
receive from `t` alone. Because BM25 is a **sum of non-negative
per-term contributions**, this is immediate:

```
  ub(t)     = max over d ∈ postings(t) of IDF(t)·S(t,d)
  ub(q, D)  ≤ Σ_(t ∈ q, t matches D) ub(t)

  If Σ ub(t) over the terms D can still match ≤ θ,
  then D cannot enter the top-k. Skip it, unscored.
```

**Read it as:** if the best conceivable score for a document is no
better than the worst score already in your top-k, you never have to
compute its actual score.

- `ub(t)` — the term's maximum impact over the whole postings list.
- `θ` — the current k-th best score; starts at 0 and only rises.

This is **safe** pruning: the returned top-k is bit-identical to the
exhaustive result. That property is worth guarding, because every
*unsafe* variant below buys speed by giving it up.

### 8.2 MaxScore: partition the query

Sort terms ascending by `ub`. Find the longest prefix whose bounds sum
to `≤ θ`; those terms are **non-essential** — a document matching only
them cannot reach `θ`. Iterate only the **essential** terms; look up
non-essential terms by `advance()` only to complete a score.

```
  q = {distributed(3.0), cache(4.0), eviction(8.0)}
  Σ ub = 15.0

  θ = 0.0 → prefix sums 3.0 > 0 → all essential
  θ = 6.0 → 3.0 ≤ 6.0 → "distributed" non-essential
  θ = 12.5→ 3.0, 7.0 ≤ 12.5 → both non-essential;
            only "eviction" drives iteration

  the query silently rewrites itself:
    the OR      →   +eviction (cache distributed)
```

As `θ` climbs, the disjunction turns into a conjunction, one term at a
time. Lucene added block-level versions of this progression in 9.9,
reporting an 11% speedup on `OrHighHigh` and 6% on `OrHighMed`.

### 8.3 WAND: the pivot rule

WAND (Broder et al., CIKM 2003 — "Weak AND") keeps cursors sorted by
**current doc id** and picks a **pivot**: walk the sorted cursors
accumulating `ub`, and stop at the first term where the running sum
exceeds `θ`. That term's current doc id is the smallest doc that could
possibly be competitive. Everything before it is skipped by
`advance()`, not by scanning.

```
  WAND MAIN LOOP
  ═══════════════════════════════════════════════════
  loop:
    sort cursors by current doc id
    find pivot p: smallest index with
        Σ_(i ≤ p) ub(term_i) > θ
    if no such p: return          (nothing can beat θ)
    if cursors[0].doc == cursors[p].doc:
        score the document fully, offer to heap,
        advance all cursors at that doc
    else:
        advance some cursor before p to
        ≥ cursors[p].doc          (a real skip)
```

### 8.4 A full trace, by hand

Corpus of 15 matching documents, `k = 2`, three terms.

```
  A = "eviction"    ub 8.0
      4→6.0  9→8.0  21→5.0  42→7.0
  B = "cache"       ub 4.0
      2→3.0  4→4.0  7→2.0  9→3.5  15→2.0
      21→4.0  33→1.5  42→3.0  55→2.0
  C = "distributed" ub 3.0
      1→2.0  2→3.0  3→1.0  5→2.0  7→2.5  9→3.0
      11→1.0 15→2.0 21→2.0 42→2.5 55→1.0
      60→2.0 77→1.5

  full scores: 1:2.0  2:6.0  3:1.0  4:10.0  5:2.0
               7:4.5  9:14.5 11:1.0 15:4.0  21:11.0
               33:1.5 42:12.5 55:3.0 60:2.0 77:1.5
  true top-2 = {9: 14.5, 42: 12.5}
```

| # | Cursors A/B/C | θ | Pivot | Action |
|---|---|---|---|---|
| 1 | 4 / 2 / 1 | 0 | C@1 | score 1 → 2.0 |
| 2 | 4 / 2 / 2 | 0 | B@2 | score 2 → 6.0, heap full |
| 3 | 4 / 4 / 3 | 2.0 | C@3 | score 3 → 1.0, drop |
| 4 | 4 / 4 / 5 | 2.0 | A@4 | score 4 → 10.0 |
| 5 | 9 / 7 / 5 | 6.0 | B@7 | **advance C to 7** |
| 6 | 9 / 7 / 7 | 6.0 | C@7 | score 7 → 4.5, drop |
| 7 | 9 / 9 / 9 | 6.0 | A@9 | score 9 → 14.5 |
| 8 | 21 / 15 / 11 | 10.0 | A@21 | **skip 11, 15** |
| 9 | 21 / 21 / 21 | 10.0 | B@21 | score 21 → 11.0 |
| 10 | 42 / 33 / 42 | 11.0 | A@42 | **skip 33** |
| 11 | 42 / 42 / 42 | 11.0 | B@42 | score 42 → 12.5 |
| 12 | ∅ / 55 / 55 | 12.5 | none | B+C = 7 ≤ θ, **stop** |

Eight documents scored out of fifteen. Documents 5, 11, 15 and 33 were
skipped by `advance()`; documents 55, 60 and 77 were never touched
because the surviving terms' bounds could not reach `θ`. On a real
corpus with a 40-million-entry stopword list, the same mechanism skips
99%+ of the postings and the ratio improves as `k` shrinks and as term
bounds spread apart.

### 8.5 Block-Max: the bound that is not global

WAND's weakness: `ub(t)` is a **single number for a list of ten million
postings**, dominated by one outlier document. Block-Max WAND (Ding and
Suel, SIGIR 2011) stores a max impact **per block** and uses those
tighter local bounds for the pivot test, falling back to the global
bound only for cross-block reasoning.

Take the trace above with `k = 1`. After document 9, `θ = 14.5`. WAND
sees `Σ ub = 15.0 > 14.5` and dutifully evaluates document 21. BMW
looks at the *blocks* containing 21:

```
  block max for A around doc 21 : 5.0
  block max for B around doc 21 : 4.0
  block max for C around doc 21 : 2.0
                                 ─────
                                 11.0  <  θ = 14.5

  ⇒ no document in the intersection of these three
    blocks can win. Advance past the shallowest
    block end, unscored.
```

That is the entire idea, and it is worth 2–4× over plain WAND on long
queries. **Block-Max MaxScore** applies the same local bounds to the
essential/non-essential split, and Lucene switched top-level
disjunctions from block-max WAND to block-max MAXSCORE in July 2022
after measuring a **40–75% speedup** on its benchmarks: WAND evaluates
fewer documents but pays more per document, so MAXSCORE wins for larger
`k` and longer queries.

**Where the bounds live.** Section 5.5's diagram already showed them:
Lucene's level-0 skip entry carries `Impacts` — a pruned set of
`(competitiveFreq, competitiveNorm)` pairs from which the block's
maximum BM25 contribution is derived at query time (so the bound
adapts if you change `k1`, `b` or the similarity). `ImpactsDISI` is the
iterator that consumes them; `TopScoreDocCollector` sets
`setMinCompetitiveScore(θ)`; `MaxScoreBulkScorer` runs the
essential/non-essential loop.

**Vectorised MAXSCORE, 2026.** turbopuffer's full-text search v2
processes posting iterators in *batches* rather than alternating, for
cache locality, branch prediction and SIMD. On 5M Wikipedia documents
at `k = 100` it reports 2.7–4.4× on 2-term queries and 13.1–18.7× on
50-term stopword-heavy ones, with long-query latency falling from
143–575 ms to 20–43 ms. Long queries are no longer a corner case —
they are what an LLM emits when handed a "search the docs" tool.

| Algorithm | Safe? | Best when | Cost |
|---|---|---|---|
| Exhaustive DAAT | yes | k ≈ N, all matches needed | baseline |
| MaxScore | yes | many terms, large k | cheap per doc |
| WAND | yes | few terms, small k | pivot per doc |
| Block-Max WAND | yes | long lists, skewed impacts | + block seeks |
| Top-k with `TERMINATE_AFTER` | **no** | latency SLO > recall | unbounded error |

> **The trap.** Dynamic pruning only works if the collector actually
> needs a top-k. Ask for a **total hit count**, a facet over all
> matches, or `size: 10000`, and `θ` stays useless — Elasticsearch's
> `track_total_hits: true` is the classic accidental way to disable
> block-max WAND across an entire cluster. The default of
> `track_total_hits: 10000` exists precisely so pruning can engage.

---

## 9. Phrase and proximity queries

A phrase query is a conjunction plus a positional verification.

```
  "distributed cache", positions per doc:
     distributed → doc 7: [4, 19, 88]
     cache       → doc 7: [5, 40]

  intersect: for each p in distributed,
             is (p + 1) in cache?
     4 → 5 ✓   MATCH
  cost = O(tf₁ + tf₂) per candidate doc,
  after the O(min df) conjunction found it
```

The two-stage shape is the important part. Lucene models it as a
`TwoPhaseIterator`: a cheap **approximation** (the conjunction of the
term postings) plus an expensive **confirmation** (`matches()`, walking
positions), with a declared `matchCost()` in notional operations so the
query planner can order confirmations cheapest-first.

> **Java dev note.** `TwoPhaseIterator` is `Stream.filter` with the
> predicate's cost declared up front. You have written the same
> optimisation by hand every time you reordered `if (cheapCheck(x) &&
> expensiveCheck(x))`. Lucene just does the reordering for you, across
> clauses, using the declared costs.

**Proximity** generalises it: `"distributed cache"~3` accepts a match
if the terms occur within an edit distance of 3 in position space, and
Lucene's `sloppyFreq = 1/(1 + distance)` folds the looseness into the
term frequency so BM25 scores near-matches lower without a second
scoring model.

**The cost problem, and the classic fix.** A phrase containing a
stopword — `"to be or not to be"`, `"the who"` — forces you to read
enormous positional lists. Shingling every bigram doubles the index;
removing stopwords or dropping positions breaks phrases outright. The
right default is **common-grams** (Lucene's `CommonGramsFilter`),
which adds bigram tokens *only* for a small stopword list, so
`"the who"` becomes a single-term lookup with a tiny `df` instead of a
positional intersection over 40 million postings.

---

## 10. Filtering and faceting

### 10.1 Filters are not queries

A filter contributes no score, so it needs no `tf`, no norms, no
impacts — only membership. That makes it cacheable, and Lucene caches
it as a `RoaringDocIdSet` or a fixed bitset per segment.

Lucene's `LRUQueryCache` is deliberately conservative (as of Lucene
10.x): it caches only on segments holding at least **10,000 documents**
and at least **3%** of the index, and only after a query has been seen
a few times — five for cheap queries, two for expensive ones. Both
rules exist because building a bitset over a 200-document segment costs
more than the scan it saves.

> **Java dev note.** That admission policy is a frequency-based
> admission filter in front of an LRU — the same idea as Caffeine's
> W-TinyLFU, which admits an entry only if its Count-Min-estimated
> frequency beats the eviction victim's. See doc
> [04](../Part-1-Probabilistic-and-Streaming/04-Count-Min-Sketch.md)
> and doc
> [10](../Part-2-Randomised-and-Approximation/10-Online-Algorithms.md).
> Filter caching is a cache-admission problem wearing a search hat.

### 10.2 How a filter destroys your pruning

This is the failure mode that produces "search got slow after we added
tenant isolation", and it is worth a diagram:

```
  UNFILTERED                    FILTERED (tenant = 42)
  ══════════════════            ══════════════════════
  θ rises fast: the top-k       the top-k fills with
  fills from the first          tenant-42 docs only,
  few high-impact docs          which are 0.1% of the
        │                       corpus and scattered
        ▼                             │
  θ ≈ 12 after 200 docs               ▼
        │                       θ ≈ 3 after 200 docs
        ▼                             │
  block-max bounds (11.0)             ▼
  fall below θ → skip           bounds (11.0) exceed
                                θ → skip nothing
  reads 0.4% of postings        reads ~all postings
```

**Read it as:** a selective filter starves the threshold, and a low
threshold makes every upper bound look competitive, so the pruning that
was doing all the work silently switches off.

The mitigations, in the order you should try them:

1. **Route, do not filter.** Put the tenant in the shard routing key or
   in a separate index. A filter that selects 0.1% of an index is an
   index that should have been 1000 indices.
2. **Lead with the filter as an iterator**, not a bitset: if the filter
   is more selective than the terms, iterate the filter and look up
   term scores, which is the conjunction-first plan.
3. **Index-sort by the filter field** so matching documents are
   contiguous, turning the filter into a doc-id range and letting whole
   blocks be skipped structurally.
4. **Accept unsafe pruning** with an explicit budget, and measure the
   recall you lost against an exhaustive run.

### 10.3 Faceting is a forward-index problem

Counting how many matching documents have `status: open` cannot use
postings — you would need a postings list per value and an
intersection per facet value. Instead, walk the *result* doc ids and
read a columnar doc-values field:

```
  counts = new int[cardinality]
  for d in matching docs:            ← forward walk
      for ord in sortedSetDocValues(d):
          counts[ord]++
  top facet values = top-m of counts
```

Cost is `O(matches × values-per-doc)` plus an array the size of the
field's **global cardinality** — and that second term is the
operational cliff: faceting on `user_id` with 40 million distinct
values allocates a 160 MB counting array per query. Elasticsearch
calls this the global-ordinals build; its `execution_hint: map` trades
the array for a hash map, right for high cardinality with few matches
and wrong for the reverse.

---

## 11. Lucene as the reference implementation

Every claim above is implemented, benchmarked and in production in one
Java library. Lucene is the reference not because it is the fastest —
PISA beats it on academic benchmarks, Tantivy matches it in Rust — but
because it is the only implementation that has had to be *all* of these
at once: correct, incremental, concurrent, upgradable across a decade,
and readable.

**Versions as of September 2026:** Lucene **10.5.1** is current;
Lucene 11 is targeted for late 2026 with Java 25, a rewritten
`IOContext`, a FAISS vector format in the sandbox, and a
binary-partitioning merge policy (the doc-id reordering of §5.2).
Elasticsearch **9.4.2** (July 2026) and OpenSearch **3.5** (February
2026) both ride Lucene 10.x.

### 11.1 The file layout you will meet in an outage

| File | Holds | Grows with |
|---|---|---|
| `.tim` / `.tip` | term dictionary + FST index | vocabulary |
| `.doc` | doc ids, freqs, skips, impacts | postings |
| `.pos` / `.pay` | positions, offsets, payloads | tokens |
| `.nvd` / `.nvm` | norms (1 byte/doc/field) | docs × fields |
| `.dvd` / `.dvm` | doc values (columnar) | docs × fields |
| `.fdt` / `.fdx` | stored fields, block-compressed | raw text |
| `.liv` | live-docs bitset | deletes |

### 11.2 Sizing an index, honestly

100 million documents, 400 tokens each, ~230 distinct terms per
document, one analysed `body` field:

```
  postings P = 100e6 × 230        = 23.0e9 entries
  .doc  @ ~2.0 B/posting (ids+freq) ≈  46 GB
  .pos  @ ~1.0 B per occurrence
        (100e6 × 400 = 40e9 tokens)  ≈  40 GB
  .nvd  1 B × 100e6                  ≈ 0.1 GB
  .tim/.tip  ~60e6 terms, prefix-comp ≈ 1.5 GB
  ──────────────────────────────────────────────
  SEARCHABLE INDEX                   ≈  88 GB

  .fdt  stored body, 2.5 KB → ~0.9 KB
        compressed × 100e6           ≈  90 GB
  ──────────────────────────────────────────────
  TOTAL ON DISK                      ≈ 178 GB
```

**Read it as:** the inverted structure that answers queries is about
88 GB; the copy of the text you keep only to render results is about
the same again, and it is usually the line item people forget.

Two levers, in order of payoff: drop positions on fields that never
take a phrase query (−40 GB here), and stop storing `body` if you can
fetch it from the system of record for the ten documents you display
(−90 GB). Together that is a 4× smaller index for zero quality loss on
most workloads.

### 11.3 Merge policy: the four numbers to know

`TieredMergePolicy` defaults, as of Lucene 10.x (September 2026):

| Setting | Default | Effect if wrong |
|---|---|---|
| `segmentsPerTier` | 8 | high → many segments, slow search |
| `floorSegmentMB` | 16 | low → merge churn on tiny segments |
| `maxMergedSegmentMB` | 5120 | high → huge unmergeable segments |
| `deletesPctAllowed` | 33 | high → wasted work on dead docs |

Lucene recently raised `floorSegmentMB` from 2 to 16 and lowered
`segmentsPerTier` from 10 to 8, expecting roughly **20% fewer
segments** between 16 MB and 5 GB; Elasticsearch aligned its defaults.
Elasticsearch clamps `index.merge.policy.deletes_pct_allowed` to
20–50, with the floor there specifically to stop merge storms from
eating the node's CPU and IOPS.

Search cost is roughly linear in segment count for the fixed
per-segment overhead (term dictionary seek, iterator setup) and
sublinear for the postings work. Sixty segments per shard is fine;
six hundred is a latency incident.

### 11.4 Concurrency, refresh and the near-real-time contract

```
  WRITE PATH                    READ PATH
  ══════════════════            ═══════════════════════
  IndexWriter                   IndexSearcher holds an
    │ add/update                immutable SegmentReader
    ▼                           set — no locks, ever
  RAM buffer  ──refresh──►  new segment visible
    │  (ES: 1s default)          │
    │                            ├─ per-segment search,
    ▼                            │  optionally on an
  translog / commit ──fsync──►   │  Executor (slices)
  durable                        └─ merge top-k across
                                    segments
```

Refresh makes documents *visible*; commit makes them *durable*.
Conflating the two is the root of half the "Elasticsearch lost my
write" tickets. During a bulk load, `refresh_interval: 30s` (or `-1`)
with `number_of_replicas: 0` routinely doubles indexing throughput,
because every refresh is a segment that must later be merged.

> **Java dev note.** `IndexSearcher` over immutable segments is
> copy-on-write with structural sharing — the same contract as
> `CopyOnWriteArrayList`, or an immutable persistent collection. In-
> flight queries keep their old reader alive; the reference count drops
> when the last one closes; only then are the files deleted. If you
> have ever leaked a `DirectoryReader` by not closing a searcher, you
> have watched disk usage grow with no documents added, and now you
> know exactly why.

---

## 12. Sparse and dense: the fusion, and the middle ground

### 12.1 The comparison that actually matters

| Property | BM25 index | HNSW / IVF-PQ |
|---|---|---|
| Exact rare token | perfect | structurally weak |
| Paraphrase | fails | strong |
| Cost to index | CPU only, ~ms/doc | GPU embed, ~10ms/doc |
| Incremental update | segment append | graph repair or rebuild |
| Explainability | per-term, auditable | a number |
| Cold start | works day one | needs an embedding model |
| Multilingual | needs analyzers | often free |

The last three rows are why lexical retrieval never left production
even at organisations with unlimited GPU. You can hand a compliance
auditor a BM25 explanation. You cannot hand them a cosine.

**On effectiveness, as of September 2026:** BM25 remains a competitive
zero-shot baseline on BEIR. Modern instruction-tuned embedding models
beat it on the BEIR *average*, but not on every dataset, and the ones
where BM25 still wins are the entity-heavy, jargon-heavy collections
that look most like enterprise search. Hybrid keeps a consistent edge
over either alone, largest out-of-domain. For orientation, MS MARCO
dev MRR@10: BM25 0.184 (Anserini, verified), SPLADE++ around 0.38,
late interaction around 0.40, cross-encoder rerank of BM25's top-1000
in the same range — remembering that in-domain MS MARCO systematically
overstates the neural advantage.

### 12.2 Fusion in one paragraph, then a pointer

You cannot add a BM25 score to a cosine: BM25 is unbounded, corpus-
dependent and non-stationary across shards; cosine is bounded. The
standard answer is **reciprocal rank fusion**, which throws the scores
away and keeps only ranks:

```
  RRF(d) = Σ_(systems s)  1 / (k_rrf + rank_s(d))
```

**Read it as:** each retriever votes with a weight that decays with the
rank it assigned, so a document ranked 1 by either system beats a
document ranked 20 by both.

- `k_rrf` — a smoothing constant, conventionally 60; larger values
  flatten the vote and make deep ranks matter more.

The full treatment — weighted score fusion, the four normalisation
traps, reranker depth curves, cost per stage — is
[AI-Engineering-in-Production 14: Hybrid Search and Reranking](../../AI-Engineering-in-Production/Part-3-Retrieval/14-Hybrid-Search-and-Reranking.md).
Elasticsearch ships `rrf` as a retriever; OpenSearch ships a hybrid
query with a normalisation processor.

### 12.3 Learned sparse: the inverted index keeps the trophy

The most interesting 2020s development is that neural retrieval came
*back* to the inverted index. **SPLADE** and Elastic's **ELSER** expand
a query or document into a weighted bag over the model's vocabulary —
term "cache" produces weight on "caching", "memoization", "LRU" — and
those weights are indexed as term impacts in an ordinary postings
structure. Vocabulary mismatch is solved at index time; the retrieval
machinery is unchanged.

It changes the *statistics*, and that broke the classic pruning
algorithms: learned sparse indexes have short vocabularies, long
queries (20–100 terms after expansion) and impact distributions unlike
natural language. Two SIGIR 2024 papers respond — **Seismic** (best
paper), which adds per-block summaries and reports sub-millisecond
latency at high recall on MS MARCO, and **Block-Max Pruning**, which
retunes block-max pruning for learned-sparse statistics; follow-ups
continued into 2026 with superblock pruning. The practitioner's lesson
is structural: **the index format is not the legacy part — the scoring
function is.** Swap BM25 for a learned impact and every mechanism in
sections 5, 7, 8 and 11 still applies.

---

## 13. Failure modes and a debugging recipe

| Symptom | Likely cause | First check |
|---|---|---|
| Same doc scores differently per shard | per-shard `df` | `dfs_query_then_fetch` |
| Scores drift after bulk deletes | deleted docs still in `df` | segment stats |
| Query matches nothing, term "obviously" there | analyzer mismatch | `_analyze` both sides |
| `b` has no effect | `norms: false` on the field | mapping |
| Latency spiked after adding a filter | pruning starved (§10.2) | `profile: true` |
| Latency spiked after a dashboard shipped | `track_total_hits: true` | request body |
| p99 fine, p999 terrible | merge storms / GC | segment count over time |

**The per-shard IDF trap deserves its own paragraph.** Each shard
computes `df` over *its own* documents. With 5 balanced shards nobody
notices. With a small index, an uneven routing key, or a term that
clusters by tenant, two identical documents on different shards score
visibly differently and your relevance suite goes red after a
rebalance you did not know happened. `dfs_query_then_fetch` fixes it
with an extra round trip for global stats; the production answer is
usually "use fewer, larger shards".

**The recipe, in order.** Every step is one command and rules out one
layer:

```
  1. Is it a token problem?
     GET /idx/_analyze
       {"analyzer":"english","text":"CrashLoopBackOff"}
     → compare to the same call with your query text

  2. Is the term in the index at all?
     GET /idx/_termvectors/<id>?fields=body
       &term_statistics=true
     → gives tf, df, ttf for that doc's terms

  3. Why did THIS doc score THAT?
     GET /idx/_explain/<id>   {"query": {...}}
     → prints idf, tf, norm and the BM25 arithmetic
       term by term; check it against §6.6 by hand

  4. Where did the time go?
     GET /idx/_search  {"profile": true, "query": ...}
     → per-query breakdown: build_scorer, advance,
       score, next_doc. A large `advance` share means
       pruning is working; a large `score` share
       means it is not.

  5. Is the index shaped wrong?
     GET /idx/_stats/segments
     GET /_cat/segments/idx?v
     → segment count, size, docs.deleted
```

Locally, `luke` (the Lucene index browser, shipped in the binary
release) shows the term dictionary, postings and norms directly, and
`CheckIndex` verifies structural integrity — both are the right tools
when the question is "what is actually in there" rather than "why is it
slow".

---

## 14. Why not the alternatives

| Alternative | Why it loses |
|---|---|
| `LIKE '%x%'` in the RDBMS | full scan; no ranking; no analyzer |
| Postgres `tsvector` + GIN | real inverted index, but no block-max pruning and weaker ranking (`ts_rank` is not BM25); excellent up to ~10M rows and one machine |
| Trigram index | good for fuzzy/substring, terrible for ranking; explodes on long text |
| Pure dense retrieval | rare-token failure (§1); rebuild cost on model change; no auditability |
| Suffix array / FM-index | answers substring, not *ranked relevance*; see doc [18](../Part-4-Strings-and-Graphs/18-Suffix-Arrays-BWT-and-FM-Index.md) |
| Grep the corpus | 25 s/query at 100M docs (§1) |
| Language models / query likelihood | competitive quality, but Dirichlet smoothing has the same tuning burden and none of the pruning tooling |

The honest summary of thirty years of IR evaluation: **once trained,
the ranking functions are within noise of each other**, and the
engineering — pruning, compression, analyzers, freshness — is what
separates systems. That is the finding of Trotman et al. (2014) and
Kamphuis et al. (2020), and it is why this document spends more space
on `advance()` than on the scoring formula.

---

## 15. Summary: what you should now be able to explain

- [ ] Why the inverted index is a **transpose**, and why `df ≪ N` is
      the only reason search is affordable.
- [ ] The three structures — dictionary, postings, forward columns —
      and which one grows when you change which setting.
- [ ] Why segments are immutable, why deletes are tombstones, and why
      that makes an inverted index an **LSM-tree**.
- [ ] The information-theoretic floor `log2(N/df) + 1.44` bits per
      posting, and which codec gets closest at what decode speed.
- [ ] Why Lucene packs **128 doc-id deltas** per block with FOR, and
      what the level-0 and level-1 skip entries are for.
- [ ] Roaring's array/bitmap/run rule and the exact 4096 crossover.
- [ ] BM25 as **three fixes** to term counting, with `k1 → 0` giving a
      binary model and `k1 → ∞` giving TF-IDF.
- [ ] Why `b` and `k1` interact, and why grid search beats intuition.
- [ ] Why DAAT beat TAAT on **memory**, and why that made `θ` — and
      therefore all dynamic pruning — possible.
- [ ] The WAND pivot rule, and why block-max bounds beat global ones.
- [ ] Exactly how a selective filter turns pruning off (§10.2).
- [ ] Why BM25F combines frequencies *before* saturating, and why
      `most_fields` is usually the wrong `multi_match` type.
- [ ] Why learned sparse retrieval reuses this entire machine.

**Next:** doc [17, LSM-Trees and B-Trees](17-LSM-Trees-and-B-Trees.md)
— the storage engine under everything here, where "flush a buffer,
merge immutable runs, tombstone deletes" gets its read/write/space
amplification arithmetic done properly.

**Sideways:**
[14: IVF and Quantization](14-IVF-and-Quantization.md) for the dense
half you fuse with;
[07: MinHash, SimHash and LSH](../Part-1-Probabilistic-and-Streaming/07-MinHash-SimHash-and-LSH.md)
for deduplicating the corpus before you index it; and
[AI-Engineering-in-Production 14](../../AI-Engineering-in-Production/Part-3-Retrieval/14-Hybrid-Search-and-Reranking.md)
for the product-level fusion and reranking decisions.

---

## References

**Ranking**

- Robertson, Walker, Jones, Hancock-Beaulieu, Gatford. *Okapi at
  TREC-3.* TREC 1994 — the origin of BM25.
- Robertson, Zaragoza. *The Probabilistic Relevance Framework: BM25
  and Beyond.* FnTIR 3(4), 2009 — the derivation, eliteness, BM25F.
- Trotman, Puurula, Burgess. *Improvements to BM25 and Language Models
  Examined.* ADCS 2014 (best paper).
- Kamphuis, de Vries, Boytsov, Lin. *Which BM25 Do You Mean? A
  Large-Scale Reproducibility Study of Scoring Variants.* ECIR 2020.
- Furnas, Landauer, Gomez, Dumais. *The vocabulary problem in
  human-system communication.* CACM 30(11), 1987.

**Query evaluation**

- Broder, Carmel, Herscovici, Soffer, Zien. *Efficient query evaluation
  using a two-level retrieval process.* CIKM 2003 (WAND).
- Turtle, Flood. *Query evaluation: strategies and optimizations.*
  IP&M 31(6), 1995 (MaxScore).
- Ding, Suel. *Faster top-k document retrieval using block-max
  indexes.* SIGIR 2011.
- Grand, Muir, Ferenczi, Lin. *From MaxScore to Block-Max WAND: The
  Story of How Lucene Significantly Improved Query Evaluation
  Performance.* ECIR 2020.
- Mallia, Siedlaczek, Suel. *Faster Learned Sparse Retrieval with
  Block-Max Pruning.* SIGIR 2024, arXiv:2405.01117.
- Bruch, Nardini, Ingber, Liberty. *Efficient Inverted Indexes for
  Approximate Retrieval over Learned Sparse Representations.* SIGIR
  2024 best paper (Seismic), arXiv:2404.18812.

**Compression**

- Pibiri, Venturini. *Techniques for Inverted Index Compression.* ACM
  Computing Surveys, arXiv:1908.10598 — the survey to read first.
- Zukowski, Heman, Nes, Boncz. ICDE 2006 (PFOR); Yan, Ding, Suel,
  WWW 2009 (NewPFD/OptPFD).
- Lemire, Boytsov. *Decoding billions of integers per second through
  vectorization.* SPE 2015 (SIMD-BP128); Lemire, Kurz, Rupp, *Stream
  VByte*, IPL 2018.
- Ottaviano, Venturini. *Partitioned Elias-Fano Indexes.* SIGIR 2014.
- Lemire, Ssi-Yan-Kai, Kaser. *Consistently faster and smaller
  compressed bitmaps with Roaring.* SPE 2016, arXiv:1603.06549.
- Dhulipala, Kabiljo, Karrer, Ottaviano, Pupyrev, Shalita. *Compressing
  Graphs and Indexes with Recursive Graph Bisection.* KDD 2016.

**Systems and numbers** *(verified September 2026)*

- Apache Lucene 10.5.1; `Lucene101PostingsFormat` javadoc —
  `BLOCK_SIZE` 128, `SKIP_FACTOR` 32 (level-1 every 4,096 docs),
  impacts as `(CompetitiveFreqDelta, CompetitiveNormDelta)` pairs;
  `SmallFloat.intToByte4` for the one-byte length norm.
- Lucene dev-list thread *New features and release of Lucene 11 at end
  of year* — Java 25, `IOContext` rewrite, FAISS format, binary
  partitioning merge policy. Elasticsearch 9.4.2 (July 2026) and
  OpenSearch 3.5 (February 2026) both on Lucene 10.x.
- Elastic Search Labs: *Faster Retrieval of Top Hits with Block-Max
  WAND*; *MAXSCORE and block-max MAXSCORE* (Lucene 9.9; 11% / 6% on
  OrHighHigh / OrHighMed); *Apache Lucene 10 release highlights*
  (doc-value skippers at 4k/32k/256k/2M docs).
- turbopuffer, *Vectorized MAXSCORE over WAND* (2025) — 5M-doc
  Wikipedia, k=100, 2.7–18.7× speedups.
- Anserini / Pyserini MS MARCO passage regressions — 8.84M passages;
  default (0.9, 0.4) MRR@10 0.1840 / R@1000 0.8526; tuned (0.82, 0.68)
  0.1874 / 0.8573.
- `TieredMergePolicy` defaults: `segmentsPerTier` 8, `floorSegmentMB`
  16, `maxMergedSegmentMB` 5120, `deletesPctAllowed` 33 (Elasticsearch
  clamps the last to 20–50).
- PISA, Tantivy, Quickwit and Vespa as non-Lucene reference points for
  the same algorithms.
