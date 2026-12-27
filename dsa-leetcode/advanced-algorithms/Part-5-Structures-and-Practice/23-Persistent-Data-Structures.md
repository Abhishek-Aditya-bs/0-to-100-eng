# Persistent and Functional Data Structures

> **Where this sits.** Twenty-third document in **Advanced-Algorithms**, in
> **Part 5 (Structures and Practice)**. Doc 22
> ([Advanced Trees and Succinct Structures](22-Advanced-Trees-and-Succinct-Structures.md))
> built structures that answer richer questions in less space. It, and
> everything before it, treated a data structure as a **thing you
> overwrite**. You insert into
> the Bloom filter and the old filter is gone. You update the HNSW graph and
> the previous graph never existed. That is the *ephemeral* model, and it is
> the only model most engineers ever learn.
>
> **This doc owns** the other model: structures where **every past version
> stays readable**. The three grades of persistence — partial, full, confluent
> — defined precisely and not hand-waved. **Path copying** as the one technique
> that explains 90% of shipped systems, with the cost analysis done honestly
> including the derivation of *why 32* is the branching factor everybody
> picked. The **fat-node** method and the Driscoll–Sarnak–Sleator–Tarjan
> theorem that says any bounded-in-degree pointer structure can be made
> persistent for O(1) amortised overhead. **HAMT** and its 2015 successor
> **CHAMP**, built up from a hash function and a `popcount` instruction, which
> is what actually backs `PersistentHashMap` in Clojure, `immutable.HashMap`
> in Scala, `persistentHashMapOf` in Kotlin and `Map` in immutable.js.
> **Persistent vectors** with the tail optimisation, and **transients** as a
> legal mutable window. Then the memory bill, in bytes, on a real JVM. Then
> who ships this: git, PostgreSQL, LMDB, Iceberg, Datomic, Redux.
>
> Useful neighbours:
> [01 — Hashing Theory](../Part-1-Probabilistic-and-Streaming/01-Hashing-Theory.md)
> (a HAMT is only as good as its hash; section 14.4 here is a hash-flooding
> bug) and
> [DS 14 — Isolation and Distributed MVCC](../../Distributed-Systems-Theory/Part-3-Replication-and-State/14-Isolation-and-Distributed-MVCC.md)
> (snapshot isolation is this document's section 13.2 wearing a transaction
> manager).
>
> **Punchline:** an immutable structure is not a structure that refuses to
> change. It is a structure that changes by **allocating O(log n) new nodes
> and pointing them at the O(n) nodes it did not touch** — and once you see
> that, git, `VACUUM`, Redux DevTools and `CopyOnWriteArrayList` stop being
> four topics and become one.

> **Symbols, flagged once so they never bite you.** `n` is the number of
> **elements** in one version. `m` is the number of **versions**. `B` is the
> **branching factor** (32 nearly everywhere below). `d` is **depth**, `ℓ`
> (ell) is the **level** in a trie with `ℓ = 0` at the root. `λ` (lambda) is a
> **Poisson mean** — the expected number of keys landing in one trie slot —
> and never a lambda expression, even in the Java sections. `e(D)` is the
> **effective depth** of a version DAG, defined in section 3.

---

## 1. The felt problem: four bugs that are the same bug

None of these look related. All four are the same missing idea.

```
  SYMPTOMS THAT ARE ACTUALLY A PERSISTENCE GAP
  ══════════════════════════════════════════════════════

  ├─ A read-mostly config map is copied on every request
  │   "to be safe". Allocation profiler says 38% of young
  │   gen is Map.copyOf.                          → §12
  │
  ├─ The editor's undo stack holds 200 full document
  │   snapshots. 200 × 40 MB = OOM at lunchtime.  → §4, §13.6
  │
  ├─ A reporting query holds a 40-minute transaction.
  │   The write path slows 6× and the table doubles on
  │   disk. Nobody deleted anything.              → §13.2
  │
  └─ "What did the pricing table look like on Tuesday?"
      is answered by restoring a backup to a scratch
      cluster, which takes 90 minutes.            → §13.3–13.4
```

**The common shape.** Each is a system that has exactly one live version of
some state and pays a terrible price whenever a second version is needed —
either by copying everything (bugs 1, 2), by holding locks (bug 3), or by not
supporting the question at all (bug 4).

**The common fix.** Make the *second version* cheap. Not free — cheap, and
provably so: a new version should cost memory proportional to **what changed**,
not to **what exists**.

> **Key idea.** Persistence is not about forbidding mutation. It is about
> making the cost of an update proportional to the **edit**, not to the
> **state**, so that keeping the old state around is affordable rather than
> catastrophic.

**Why now, specifically.** Three forces made this material load-bearing for a
backend engineer in 2026 rather than a functional-programming curiosity:

| Force | What changed | Where it lands |
|---|---|---|
| Lakehouse | Tables became snapshot trees | Iceberg, Delta |
| Immutable UI | Re-render keyed on reference | React, Redux |
| Records + FP Java | Value semantics went mainstream | JDK 16 → 27 |

Java itself moved: `record` (final in JDK 16), sealed types, pattern matching,
and — as of **JEP 401, targeted at JDK 28 preview with integration into
mainline during 2026** — value classes. The language is converging on the
model this document describes. Knowing the data structures is what turns that
from a syntax change into a performance win.

---

## 2. The idea in one picture

Here is a five-node balanced tree, and the same tree after one update to a
single leaf. Nothing is overwritten. Both roots are valid, forever.

```
  BEFORE                       AFTER  (set key F := 9)

     root_v0                   root_v0        root_v1
        │                         │       ┌──────┘
        ▼                         ▼       ▼
     ┌─────┐                   ┌─────┐  ┌─────┐
     │  D  │                   │  D  │  │  D' │
     └──┬──┘                   └──┬──┘  └──┬──┘
     ┌──┴──┐                   ┌──┴──┐   ┌─┴───┐
     ▼     ▼                   ▼     ▼   │     ▼
  ┌────┐ ┌────┐             ┌────┐ ┌────┐│  ┌────┐
  │ B  │ │ F  │             │ B  │ │ F  ││  │ F' │
  └─┬──┘ └─┬──┘             └─┬──┘ └─┬──┘│  └─┬──┘
    │      │                  │  ▲   │   │    │
    ▼      ▼                  ▼  └───┼───┘    ▼
  ┌────┐ ┌────┐             ┌────┐   │      ┌────┐
  │ A  │ │ E  │             │ A  │◄──┘      │ E  │
  └────┘ └────┘             └────┘  shared  └────┘
                                             ▲
                              ┌──────────────┘
                              │  E is one object, reachable
                              │  from BOTH versions
```

Two nodes were allocated: `D'` and `F'`. Three nodes (`A`, `B`, `E`) are
**shared** — the same objects on the heap, reachable from both roots. Neither
version can observe the other, because nobody can write through a shared
pointer.

**The name for the two halves.**

- **Path copying** — you copy every node on the root-to-edit path, because
  each of them must point at a changed child. That is `D` and `F` here.
- **Structural sharing** — everything off that path is reused by reference.
  That is `A`, `B`, `E`.

**Why immutability is load-bearing, not decorative.** Sharing `E` between two
versions is only safe if nobody can mutate `E`. The instant one version can
write through a shared pointer, the other version sees the write. Immutability
is not an aesthetic preference here; it is the **precondition that makes
sharing sound**.

> **Java dev note.** You have written path copying by hand and not called it
> that. Every time a Spring `@ConfigurationProperties` refresh builds a new
> immutable config object that reuses the sub-objects that did not change, you
> did path copying at depth 2 with a branching factor of "however many fields
> this record has". The difference between that and a HAMT is only that a HAMT
> does it at depth 4–7 with a machine-derived path.

---

## 3. Three grades of persistence, defined properly

The vocabulary is from Driscoll, Sarnak, Sleator and Tarjan (1986; the journal
version is *Making Data Structures Persistent*, JCSS 38(1):86–124, 1989). It is
worth learning precisely, because "immutable" in a job interview covers all
three and papers do not.

| Grade | Read old? | Write old? | Merge two? |
|---|---|---|---|
| Ephemeral | no | no | no |
| Partial | yes | no | no |
| Full | yes | yes | no |
| Confluent | yes | yes | yes |
| Functional | yes | yes | yes |

**Ephemeral.** `java.util.HashMap`. One version, the current one.

**Partially persistent.** All versions readable, only the **newest** writable.
The version history is a straight line. This is exactly what a database
snapshot reader needs: readers see old versions, but new writes always extend
the head.

**Fully persistent.** Any version can be read *and* updated, producing a new
version branched off it. The version history is a **tree**.

**Confluently persistent.** Fully persistent plus a **meld/merge** operation
that takes two versions and produces one. The version history is a **DAG**.
This is strictly harder, and section 3.2 explains why.

**Functional (purely functional).** The implementation uses no mutation at all,
so persistence falls out for free. Every functional structure is confluently
persistent; the converse is false — the fat-node method below is fully
persistent and mutates like mad internally.

```
  VERSION TOPOLOGY BY GRADE
  ═════════════════════════════════════════════════

  Partial   v0 ─► v1 ─► v2 ─► v3        (a line)
                            only v3 is writable

  Full      v0 ─► v1 ─► v2 ─► v3        (a tree)
                  └──► v4 ─► v5
                        └──► v6

  Confluent v0 ─► v1 ──────┐             (a DAG)
             └─► v2 ─► v3 ─┴─► v4
                            merge(v1,v3)
```

### 3.1 Where real systems sit

| System | Grade | Why |
|---|---|---|
| `CopyOnWriteArrayList` | partial | old iterators read, head writes |
| PostgreSQL MVCC | partial | snapshots read, one head |
| Clojure `PersistentHashMap` | confluent | `merge` of two maps |
| git | confluent | `git merge` is the meld |
| Iceberg table | partial + branch | snapshots, plus WAP branches |
| LMDB | partial | readers on old roots, 1 writer |

> **Key idea.** If your requirement is "readers must not block writers", you
> need only **partial** persistence, which is the cheap one. If your
> requirement is "two people edited and we must combine", you need
> **confluent** persistence, which is the expensive one. Sizing the requirement
> correctly is most of the design work.

### 3.2 Why confluent persistence is genuinely harder

Take a persistent list and repeat `x = concat(x, x)` `k` times. The version DAG
has `k+1` nodes. The list it denotes has `2^k` elements. The DAG is small; the
thing it means is exponentially large. Any scheme that answers "what is the
element at index `i` of version `k`" must cope with that gap.

Fiat and Kaplan (*Making data structures confluently persistent*, J. Algorithms
48(1), 2003) made this precise with **effective depth**:

```
  e(D) = log2 ( max over versions v of
                (number of distinct paths from the root
                 of the version DAG to v) )
```

**Read it as:** count how many different ways history could have flowed from
the beginning to version `v`; the effective depth is the log of the worst such
count over all versions.

- `D` — the version DAG: one node per version, one edge per "was derived from".
- A version tree (full persistence, no merges) has exactly one path to each
  version, so `e(D) = 0`. Merges are the only thing that raises it.

Their results, worth memorising as the shape of the problem:

| Bound | Statement |
|---|---|
| Lower | Ω( U · e(D) ) bits to store all versions |
| Upper | O( U · e(D) · log U ) bits |
| Time | O( e(D) + log U ) per operation |

where `U` is the total number of atomic updates performed. Collette, Iacono and
Langerman (*Confluent Persistence Revisited*, SODA 2012) later gave a general
pointer-machine transformation with **O(log n) amortised** per update and
**O(log c · log n)** per pointer dereference, `c` being the in-degree bound.

**The practitioner's takeaway.** There is no free confluent persistence. Every
shipped confluent system dodges the theory by one of two tricks:

1. **Content addressing** (git, Iceberg): the merged object is named by a hash
   of its contents, so two histories that produce identical content produce
   *one* object. The exponential blow-up collapses because the exponentially
   many paths mostly reach the same bytes.
2. **Application-level merge** (Clojure `merge`, CRDTs): the merge is a normal
   O(n) or O(size of diff) operation written by hand, not a magic O(1) meld.

> **Java dev note.** Trick 1 is why `git` scales and why a naive "snapshot
> every version of every branch" design does not. Content addressing is
> `Map<Sha256, Object>` used as a global interning table — the same move as
> `String.intern()` or Guava's `Interner`, applied to whole subtrees.

---

## 4. Path copying and its true cost

### 4.1 The technique

```
  PATH COPYING — one update
  ═══════════════════════════════════════════════
  1. Walk from root to the node that must change,
     remembering the path.
  2. Build the new leaf/entry.
  3. Walking back up, allocate a copy of each node
     on the path, with exactly one child pointer
     swapped to the copy below it.
  4. Return the new root. The old root still works.
```

That is the whole algorithm. Ten lines in any language with garbage collection.
Reference counting works too, and is what Rust's `im` crate and C++ immutable
libraries use, but then a dropped version walks the path decrementing.

### 4.2 Cost, exactly

For a tree of depth `d` and node arity `B`:

```
  nodes allocated per update  =  d
  words copied per update     =  d · B        (dense nodes)
  words copied per update     =  Σ arity(ℓ)   (sparse nodes)
                                 ℓ on the path
  extra memory for m updates  =  m · d nodes
```

**Read it as:** one update allocates one new node per level on the path; the
bytes it costs are the total width of those nodes; and `m` updates cost `m·d`
nodes on top of the original structure.

- `d` — depth, `⌈log_B n⌉` for a balanced structure.
- `arity(ℓ)` — the number of live children in the node at level `ℓ`. For a
  bitmap-compressed node this is `popcount(bitmap)`, typically far below `B`.

**When is this better than copying the whole thing?** Full copy costs `n`
words. Path copying costs `d·B = B·log_B n`. So:

```
  path copying wins when   B · log_B(n)  <  n
```

| n | full copy (words) | B=32 path (words) | ratio |
|---|---|---|---|
| 64 | 64 | 64 (d=2) | 1.0× |
| 1 000 | 1 000 | 64 (d=2) | 16× |
| 10^6 | 10^6 | 128 (d=4) | 7 800× |
| 10^9 | 10^9 | 192 (d=6) | 5 200 000× |

Below roughly 100 elements, a flat `Arrays.copyOf` beats a trie and you should
just do that — this is not an ideological point, it is where the curves cross.
Every serious library special-cases small sizes for exactly this reason
(`List.of` up to 2 elements has dedicated classes; Scala has `Map1`–`Map4`).

### 4.3 Deriving the branching factor — and why the obvious answer is wrong

Everyone uses `B = 32`. Almost nobody can say why. Start by minimising copy
volume alone:

```
  copy_words(B) = d · B = (ln n / ln B) · B
                = ln n · ( B / ln B )
```

**Read it as:** the bytes you copy per update are the depth times the node
width, and only the `B / ln B` factor depends on the branching factor.

Minimise `B / ln B`:

```
   d       B        ln B − 1
  ──── ( ─────── ) = ────────── = 0   ⇒   ln B = 1  ⇒  B = e
   dB     ln B        (ln B)²
```

**Read it as:** setting the derivative to zero gives `B = e ≈ 2.718`, so if
copied words were the only cost, the best trie would be **binary or ternary**.

So why does everyone ship 32? Because copied words are the *cheapest* thing in
the cost model. Add the two costs that actually dominate — a dependent cache
miss per level, and one allocation plus header-initialisation per level:

```
  update_ns(B) ≈ d · (M + A)  +  d · B · c

    d = ln n / ln B
    M ≈ 80 ns   dependent last-level-cache miss
    A ≈ 15 ns   allocation + header init + card mark
    c ≈ 0.3 ns  per word copied, already in L1
```

**Read it as:** the real cost of an update is one pointer-chase and one
allocation per level, plus a nearly-free memcpy of each node.

- `M` — memory latency for a pointer dereference that the prefetcher cannot
  predict. Order 80 ns on a 2026 server class part; measure yours.
- `A` — TLAB bump-pointer allocation plus zeroing plus write barrier.
- `c` — L1-resident copy throughput per 8-byte word.

Evaluate at `n = 10^6`:

| B | depth d | miss+alloc | copy | total ns |
|---|---|---|---|---|
| 2 | 20.0 | 1900 | 12 | 1912 |
| 8 | 6.6 | 630 | 16 | 646 |
| 32 | 4.0 | 380 | 38 | 418 |
| 64 | 3.3 | 316 | 64 | 380 |
| 128 | 2.9 | 272 | 110 | 382 |

The optimum is a **broad flat basin from 16 to 128**. Within that basin,
`B = 32` is chosen for three engineering reasons, not one mathematical one:

1. **5 bits is a clean slice of a 32-bit hash.** `32 / 5 = 6.4`, so six full
   levels plus a 2-bit seventh. Bagwell's original design (*Ideal Hash Trees*,
   EPFL technical report, 2001) is built around exactly this.
2. **`popcount` on a 32-bit word is one instruction.** `Integer.bitCount` is a
   HotSpot intrinsic compiling to `POPCNT`. A 64-bit bitmap works too
   (`Long.bitCount`) and gives `B = 64`; some implementations do this.
3. **A 32-slot array of compressed references is 128 bytes = 2 cache lines**,
   and with bitmap compression the *average* node is far smaller than that.

> **Java dev note.** Check the intrinsic actually fires before you trust the
> cost model: `-XX:+UnlockDiagnosticVMOptions -XX:+PrintIntrinsics` will list
> `_bitCount_i`. On any x86-64 with SSE4.2 or any AArch64, it does. If you ever
> port this logic to a platform without `POPCNT`, `Integer.bitCount` falls back
> to a twelve-instruction SWAR sequence and your lookup gets measurably slower.

---

## 5. Fat nodes, node copying, and the DSST theorem

Path copying is not the only way, and it is not the theoretically best way. Two
older techniques matter because **databases use them**, even though functional
languages do not.

### 5.1 Fat nodes

Do not copy anything. Instead, let each **field** of each node hold a
version-stamped list of values.

```
  FAT NODE
  ═══════════════════════════════════════════════
  node X
   ├─ key   : [ (v0, "A") ]
   ├─ left  : [ (v0, →P) , (v3, →Q) ]
   └─ right : [ (v0, →R) , (v1, →S) , (v7, →T) ]

  read X.right at version v4:
     binary search the list for the largest
     stamp ≤ v4  →  (v1, →S)
```

| Property | Fat nodes |
|---|---|
| Space per update | O(1) — append one entry |
| Access slowdown | O(log m) — search version list |
| Update slowdown | O(log m) |
| Grade reached | partial (full needs more) |

The `O(log m)` is a real cost that grows forever with history length. Nobody
building a general-purpose collection accepts it. Databases accept it happily,
because they garbage-collect old versions on a schedule.

> **Java dev note.** A PostgreSQL heap page is a fat node. Each row version
> carries `xmin` and `xmax` — the transaction that created it and the one that
> killed it — and a reading transaction filters by its snapshot instead of
> following a version pointer. The `O(log m)` search degenerates into a linear
> scan of a version chain, which is precisely why long chains are a known
> Postgres pathology (section 13.2).

### 5.2 Node copying with modification boxes — the DSST result

Driscoll, Sarnak, Sleator and Tarjan's actual contribution was the hybrid. Give
every node a small fixed number `e` of spare **modification boxes**, each
holding `(version, field, new value)`.

```
  NODE COPYING (e = 1 spare box)
  ═══════════════════════════════════════════════
  update field f of node X at version v:

    if X has a free box:
        write (v, f, val) into it        O(1), done
    else:
        allocate X' = X with all boxes applied
        write the new value into X'
        recursively update every PARENT of X
        to point at X'    ← this can cascade
```

The cascade is why the **in-degree bound** matters: if a node can have
unboundedly many parents, one copy can trigger unboundedly many updates. With
in-degree bounded by a constant, an amortisation argument (each copy pays for
the `e` boxes that were filled since the last copy) gives:

> **Key idea (DSST 1986/1989).** Any linked data structure with **bounded
> in-degree** can be made **partially persistent** with **O(1) amortised time
> and space overhead per update** and **O(1) worst-case access slowdown**. With
> a version tree plus an order-maintenance structure (Dietz–Sleator) to compare
> version stamps in O(1), the same bound is achieved for **full** persistence.
> Brodal later strengthened node copying to worst-case constant time.

### 5.3 The three techniques side by side

| Technique | Space/update | Access slowdown | Ships in |
|---|---|---|---|
| Path copying | O(log n) | O(1) | Clojure, git, LMDB |
| Fat nodes | O(1) | O(log m) | Postgres, InnoDB |
| Node copying | O(1) amort. | O(1) | Bw-tree, research |

**Why path copying won in practice despite the worse bound.** Its constant is
tiny, it needs no version stamps, it needs no order-maintenance structure, it
is trivially thread-safe (nothing is ever written twice), and it gives
**confluent** persistence for free. `O(log_32 n) ≤ 7` beats an `O(1)` with a
version-comparison structure in the inner loop.

> **Java dev note.** A Bw-tree delta chain is node copying with modification
> boxes, renamed. A page has a base image plus a linked chain of delta records;
> reads walk the chain; when the chain exceeds a threshold the page is
> *consolidated*, which is exactly "copy the node with all boxes applied". If
> you have read the Bw-tree paper and the DSST paper and thought they were
> unrelated, they are the same algorithm 25 years apart.

---

## 6. Persistent lists, and the amortisation trap

### 6.1 The cons list: the original persistent structure

```
  xs = [1,2,3]        ys = cons(0, xs)

   xs ─────────────┐
                   ▼
   ys ─► ┌───┬───┐ ┌───┬───┐ ┌───┬───┐ ┌───┬──┐
         │ 0 │ ●─┼►│ 1 │ ●─┼►│ 2 │ ●─┼►│ 3 │∅ │
         └───┴───┘ └───┴───┘ └───┴───┘ └───┴──┘
              ▲
              └── one new cell. Three shared.
```

`cons` is O(1) and allocates one cell. `head`/`tail` are O(1). Append is O(n)
and copies the whole spine. That asymmetry is why functional code builds lists
backwards and reverses once at the end.

```java
sealed interface PList<T> permits Cons, Nil {
    static <T> PList<T> nil() { return (PList<T>) Nil.INSTANCE; }
    default PList<T> cons(T x) { return new Cons<>(x, this); }
}
record Cons<T>(T head, PList<T> tail) implements PList<T> {}
enum Nil implements PList<Object> { INSTANCE }
```

> **Java dev note.** `record Cons<T>(T head, PList<T> tail)` is a genuinely
> persistent list in 1 line, and `sealed` + pattern matching for `switch` makes
> the recursion readable. What it is *not* is efficient: 16 bytes of header and
> reference per element (24 with padding), no cache locality, and a stack
> overflow if you recurse over 100 000 elements. Use it for teaching and for
> small ASTs. Use section 10's vector for data.

### 6.2 The trap: amortisation does not survive persistence

This is the part that separates people who have read Okasaki from people who
have not.

Build a queue from two stacks — `front` and `back`. `enqueue` pushes onto
`back`. `dequeue` pops `front`; if `front` is empty, first reverse `back` into
`front`. Ephemerally this is a textbook O(1) amortised queue: each element is
moved exactly once, so `n` operations cost O(n).

Now make it persistent and watch it break:

```
  THE PERSISTENCE ATTACK ON AMORTISATION
  ═══════════════════════════════════════════════════

  q = queue with front = []  back = [n elements]
      (one dequeue away from an O(n) reversal)

  for i in 1..k:
      dequeue(q)      ← note: same q every time!

  Ephemeral reasoning: "the reversal happens once,
                        cost is amortised over n ops"
  Persistent reality:  q is never destroyed, so the
                        expensive dequeue is re-run k
                        times from the SAME state.

  total cost = k · O(n),  not O(n + k)
```

The banker's-method argument assumes each unit of saved credit is spent **at
most once**. Persistence lets a caller replay the same state and spend the same
credit `k` times. The amortised bound is simply false for a persistent
structure unless something prevents the recomputation.

**Okasaki's fix (Chris Okasaki, *Purely Functional Data Structures*, Cambridge
University Press, 1998; thesis 1996): laziness plus memoisation.** Make the
reversal a **suspension**. The first version that forces it pays; the memo cell
is *shared* by every other version that reaches it, so the second, third and
`k`-th replay are all O(1) cache hits. Credit becomes a physical thing — a
thunk — and physically cannot be spent twice.

**Okasaki's stronger fix: scheduling.** Instead of one big suspension, force a
constant number of steps of the pending reversal on every operation, so the
expensive work is spread out and no single operation is ever slow. That
converts amortised bounds into **worst-case** bounds, which is what you want
behind a p99 SLO.

| Queue variant | Bound | Survives persistence? |
|---|---|---|
| Two eager stacks | O(1) amortised | no — replay attack |
| Banker's (lazy + memo) | O(1) amortised | yes |
| Real-time (scheduled) | O(1) worst case | yes |

> **Java dev note.** Java is eagerly evaluated, so Okasaki's queues translate
> badly: you must hand-roll suspensions as a memoising `Supplier<T>`, and every
> element costs an extra object plus a volatile read. This is the honest reason
> the JVM functional-collection libraries (Vavr, kotlinx, Scala's stdlib) ship
> **tries** rather than Okasaki's lazy structures. The tries have worst-case
> bounds by construction and need no laziness at all. Know the trap so you can
> spot it when someone claims an amortised bound for an immutable structure —
> then ask them what happens if you call the operation twice on the same value.

---

## 7. HAMT: a hash map that never overwrites

This is the workhorse. Clojure's `PersistentHashMap`, Scala's
`immutable.HashMap`, Kotlin's `persistentHashMapOf`, immutable.js's `Map`,
Rust's `im::HashMap`, Erlang's `maps` above 32 entries, and Haskell's
`Data.HashMap` are all this structure.

### 7.1 Why the obvious approach fails

A `HashMap` is an array of buckets. To make it persistent by path copying you
would copy... the array. That is O(n) per update — the whole point of a hash
table is that there is no path, just one indirection. And resizing rehashes
everything, so one unlucky insert costs O(n) even ephemerally.

**The move:** stop treating the hash as an *index* and start treating it as a
**path**. Slice the hash into 5-bit chunks; each chunk selects a child at one
level of a 32-way trie. Now there *is* a path, and path copying applies.

```
  A 32-BIT HASH, SLICED
  ═══════════════════════════════════════════════
  hash("carol") = 0x05A0E8B1
     = 0000 0101 1010 0000 1110 1000 1011 0001

  read 5 bits at a time from the LOW end:
    level 0 : bits  0.. 4  = 10001b = 17
    level 1 : bits  5.. 9  = 00101b =  5
    level 2 : bits 10..14  = 11010b = 26
    level 3 : bits 15..19  = 10100b = 20
    level 4 : bits 20..24  = 01011b = 11
    level 5 : bits 25..29  = 00010b =  2
    level 6 : bits 30..31  =    00b =  0   (2 bits left)

  chunk(h, ℓ) = (h >>> (5 * ℓ)) & 0x1F
```

**Read it as:** the level-`ℓ` chunk is five bits of the hash, shifted down and
masked; it is the index of the child to follow at that level.

- `>>>` — logical right shift, so the sign bit does not propagate. Using `>>`
  here is a real bug that only shows up for negative hash codes.
- `0x1F` — 31, i.e. five bits.

### 7.2 The sparse-array problem and the bitmap fix

If each node were a literal `Object[32]`, a trie with `n` keys and average
occupancy 3 would waste 29/32 of its memory on nulls. The fix is the "array
mapped" half of the name:

```
  BITMAP-COMPRESSED NODE
  ═══════════════════════════════════════════════
  logical (32 slots, mostly empty):
    idx: 0 .. 12 .. 17 18 .. 21 ..
         X       X    X  X     X

  bitmap = 0000 0000 0010 0110 0001 0000 0000 0001
                                            = 0x261001

  physical array (5 entries, dense):
    [0]=slot0  [1]=slot12  [2]=slot17
    [3]=slot18 [4]=slot21

  to find the physical index of logical slot k:
      bit = 1 << k
      present  =  (bitmap & bit) != 0
      phys_idx =  popcount( bitmap & (bit - 1) )
```

**Read it as:** the bitmap says which of the 32 logical slots exist; the
physical index of a slot is the number of occupied slots below it, which is one
`popcount` of the bitmap masked to the low bits.

- `popcount` — population count, the number of 1 bits. `Integer.bitCount`.
- `bit - 1` — a mask of all bits strictly below position `k`.

That single trick is the difference between a 32-way trie being a memory
disaster and being **smaller than `java.util.HashMap`** (section 12.4 does the
arithmetic).

### 7.3 Node anatomy

Clojure's `BitmapIndexedNode` stores keys and values interleaved in one array,
which halves the object count relative to a separate entry object:

```
  CLOJURE BitmapIndexedNode
  ═══════════════════════════════════════════════
  class BitmapIndexedNode {
      AtomicReference<Thread> edit;   // §11 transients
      int      bitmap;                // 32 slot flags
      Object[] array;                 // length 2*popcount
  }

  array layout, one pair per occupied slot:
    [2i]   = key    (or null  → this pair is a subnode)
    [2i+1] = value  (or the subnode itself)

  ┌────┬─────┬────┬─────┬──────┬──────┬────┬─────┐
  │ k0 │ v0  │null│ sub │  k1  │  v1  │ k2 │ v2  │
  └────┴─────┴────┴─────┴──────┴──────┴────┴─────┘
     slot a       slot b        slot c     slot d
```

### 7.4 Lookup

```java
Object find(int shift, int hash, Object key) {
    int bit = 1 << ((hash >>> shift) & 0x1F);
    if ((bitmap & bit) == 0) return null;        // absent
    int idx = 2 * Integer.bitCount(bitmap & (bit - 1));
    Object k = array[idx];
    if (k == null)                               // subnode
        return ((Node) array[idx + 1])
                   .find(shift + 5, hash, key);
    return key.equals(k) ? array[idx + 1] : null;
}
```

Four machine operations per level — shift, mask, popcount, index — plus one
dependent load. No hashing after the first, no probe loop, no tombstones, no
resize.

### 7.5 Insert, which is where persistence lives

```
  assoc(node, shift, hash, k, v)
  ═══════════════════════════════════════════════
  bit = 1 << chunk(hash, shift)

  CASE A  slot empty
     → new node = copy of array with (k,v) spliced in
       at popcount position, bitmap |= bit
       cost: one array of length old+2

  CASE B  slot holds a subnode
     → recurse; if the child changed, copy this node
       with one slot repointed
       cost: one array of the same length

  CASE C  slot holds a different key
     → the two keys agree on all bits below `shift`
       but differ somewhere above: build a new subnode
       at shift+5 holding both, put it in the slot
       cost: one node here + one node below

  CASE D  slot holds the same key
     → copy with the value replaced (or return `this`
       if the value is identical — a real optimisation)
```

Case D's identity check matters more than it looks: `assoc(m, k, v)` where `v`
is already the value returns the **same object**, so a reference-equality
comparison upstream correctly reports "nothing changed". React's re-render
skipping depends on exactly this.

### 7.6 Depth, and what "effectively O(1)" means

With 5-bit chunks of a 32-bit hash there are at most **seven** levels, and the
last one has only 2 bits. So:

```
  max depth = ⌈32 / 5⌉ = 7
  capacity before hash exhaustion = 32^6 · 4 ≈ 4.3 · 10^9
  a full 7-level trie addresses 2^32 distinct hashes
```

For any map that fits in the RAM of a 2026 machine, `log32(n) ≤ 7`. That is
what people mean by "effectively constant time": the complexity really is
`O(log n)`, but the log is base 32 and the input is bounded by physics, so the
constant is at most 7 and typically 4.

| n | depth `⌈log32 n⌉` | avg. probed levels |
|---|---|---|
| 10^3 | 2 | 2.0 |
| 10^6 | 4 | 4.0 |
| 10^9 | 6 | 5.1 |
| 10^10 | 7 | 6.0 |

### 7.7 Collisions

Two distinct keys can share a full 32-bit hash. Then no amount of chunking
separates them, and the trie needs an escape hatch: a **collision node**
holding a flat array of all colliding pairs, searched linearly.

How often? Birthday arithmetic on a 32-bit space:

```
  E[colliding pairs] ≈ n² / (2 · 2^32)
```

**Read it as:** with `n` keys drawn uniformly from `2^32` hash values, the
expected number of pairs sharing a hash is roughly `n` squared over twice the
space size.

| n | expected colliding pairs |
|---|---|
| 10^4 | 0.012 |
| 10^5 | 1.2 |
| 10^6 | 116 |
| 10^7 | 11 642 |

So at a million entries you already have around **116 collision nodes**. They
are not exotic; they are routine, they are correct, and they are only a problem
when an attacker manufactures them (section 14.4).

### 7.8 Delete, and why canonical form matters

Deletion is where naive HAMTs rot. Remove a key and the subnode holding it may
drop to a single remaining entry. You now have a choice:

- **Leave the subnode.** Cheap delete, but the trie is now deeper than
  necessary, and — critically — **two maps with identical contents can have
  different shapes**.
- **Inline the survivor back into the parent.** More work on delete, but the
  shape of a map is a function of its contents alone.

The second is the **canonical** representation, and it buys two things that
turn out to matter enormously:

```
  WITH A CANONICAL SHAPE
  ═══════════════════════════════════════════════
  equals(a, b):
     structural walk, and any shared subtree can be
     short-circuited by reference equality.
     Two equal maps have IDENTICAL shape → the walk
     terminates early and often.

  WITHOUT
     you must iterate one map and look up every key
     in the other:  n lookups, each 4 cache misses.
```

Clojure's original HAMT is **not** canonical after deletes. Scala's old one was
not either. Fixing that is most of what CHAMP is.

---

## 8. Worked micro-example: six real keys, by hand

Small honest numbers, with **actual Java `String.hashCode()` values** so you can
verify every step in a REPL.

```
  key      hashCode      lvl0  lvl1
  ───────────────────────────────────
  alice    0x05899680     0     20
  bob      0x00017DB5    21     13
  carol    0x05A0E8B1    17      5
  dave     0x002EEFEC    12     31
  erin     0x002FA292    18     20
  judy     0x0031F320     0     25

  lvl0 = h & 0x1F        lvl1 = (h >>> 5) & 0x1F
```

`alice` and `judy` both land in slot **0** at level 0. That is not contrived —
those are the real hash codes.

```
  THE TRIE AFTER SIX INSERTS
  ═══════════════════════════════════════════════

  ROOT   bitmap = 0x00261001
         = bits {0, 12, 17, 18, 21}
         popcount = 5  →  array length 10

   phys  logical  contents
    0      0      null / →SUB          (alice, judy)
    1     12      "dave"  / 4
    2     17      "carol" / 3
    3     18      "erin"  / 5
    4     21      "bob"   / 2

                        │
                        ▼
  SUB (shift = 5)  bitmap = 0x02100000
         = bits {20, 25}
         popcount = 2  →  array length 4

   phys  logical  contents
    0     20      "alice" / 1
    1     25      "judy"  / 6
```

**Verify a lookup by hand.** Find `"carol"`:

```
  h = 0x05A0E8B1
  chunk = h & 0x1F = 0x11 = 17
  bit   = 1 << 17  = 0x00020000
  bitmap & bit     = 0x00020000  ≠ 0     → present
  bitmap & (bit-1) = 0x00261001 & 0x1FFFF
                   = 0x00001001
  popcount(0x1001) = 2                    → phys slot 2
  array[4] = "carol"  → equals → array[5] = 3   ✓
```

**Now insert `"frank"`** — `hashCode = 0x05D2A992`, level-0 chunk `= 18`. That
slot already holds `"erin"`. This is **Case C**: build a subnode at shift 5.
`erin`'s level-1 chunk is 20; `frank`'s is 12.

```
  BEFORE                    AFTER
  ══════════════            ═══════════════════════

  ROOT                      ROOT'      (new object)
   ├ 0  →SUB                 ├ 0  →SUB        shared
   ├12  dave                 ├12  dave        shared
   ├17  carol                ├17  carol       shared
   ├18  erin                 ├18  →SUB2       NEW
   └21  bob                  └21  bob         shared
                                      │
                                      ▼
                             SUB2  bitmap = bits{12,20}
                              ├12  frank
                              └20  erin
```

**Cost of that insert, in bytes, on a 64-bit JVM with compressed oops:**

```
  ROOT'  object : 12 hdr + 4 edit + 4 bitmap + 4 arr = 24
         array  : 16 hdr + 10 refs × 4               = 56
  SUB2   object :                                      24
         array  : 16 hdr +  4 refs × 4                = 32
                                                     ─────
  total allocated                                      136 bytes
  total shared: SUB, and the 4 untouched pairs in ROOT
```

136 bytes to produce a seven-entry map that coexists with the six-entry map.
Copying the whole structure would have been every node in the diagram. At six
entries the saving is nothing; at a million entries it is section 12.5's
61 000×. The mechanism is identical at both sizes — that is the point of
working it by hand at six.

---

## 9. CHAMP: the redesign everybody shipped

Steindorfer and Vinju, *Optimizing Hash-Array Mapped Tries for Fast and Lean
Immutable JVM Collections*, **OOPSLA 2015**. Three changes to Bagwell's node.

### 9.1 The changes

**1. Two bitmaps instead of one.** Split "slot holds an inline entry" from
"slot holds a subnode":

```
  CHAMP NODE
  ═══════════════════════════════════════════════
  int datamap;   // slots holding inline (k,v)
  int nodemap;   // slots holding subnodes
  Object[] content;

  layout:  [ k0 v0 k1 v1 ... | ... n2 n1 n0 ]
            ↑                          ↑
            data grows from the front  |
            subnodes grow from the BACK, reversed

  index of data pair i  = 2 * popcount(datamap & (bit-1))
  index of subnode j    = content.length - 1
                          - popcount(nodemap & (bit-1))
```

**Read it as:** entries are packed at the start of the array and subnodes at
the end growing backwards, so inserting an entry never has to shift a subnode
and both index calculations stay one `popcount`.

Why it matters: iteration and lookup touch *entries*, which are now contiguous
at the front of the array. That is a cache-locality win on every single
operation, and it costs one extra `int` field — which is free, because the JVM
was padding the object to an 8-byte boundary anyway.

**2. Canonical form.** Deletes always inline a lone survivor back up. Map shape
becomes a pure function of map contents.

**3. Compaction of the "single-entry subnode" case.** Combined with (2), the
trie never contains a subnode that holds exactly one entry.

### 9.2 What that bought, measured

From the paper's own evaluation (these are the published figures, not
estimates):

| Metric | vs Clojure | vs Scala |
|---|---|---|
| Map memory footprint | −15% (median) | −64% |
| Set memory footprint | −31% (median) | −52% |
| Iteration speed | 1.3–6.7× | 1.3–6.7× |
| Equality check | 3–25.4× (median) | 3–25.4× |

And on a realistic workload — a program-analysis fixpoint loop over sets and
relations — end-to-end speedups of **9.9× to 28.1×**.

The equality number is the canonical-form payoff. `equals` on two large
immutable maps went from "iterate and probe" to "compare bitmaps, recurse,
short-circuit on reference identity".

### 9.3 Who runs CHAMP as of August 2026

| Runtime | Implementation |
|---|---|
| Scala 2.13 / 3.x | `immutable.HashMap`, `HashSet` — CHAMP |
| Kotlin | `kotlinx-collections-immutable` 0.5.2 |
| Clojure 1.12.5 | original Bagwell HAMT, not CHAMP |
| immutable.js 5.1.9 | Bagwell HAMT with own tuning |
| Rascal / Capsule | reference CHAMP |

Clojure is the interesting hold-out: `PersistentHashMap` is still the 2009
Bagwell design, non-canonical after delete, because changing it would change
the shape of every serialised structure and break the enormous body of code
that depends on current behaviour. The performance gap is real and the
compatibility cost is judged higher. (Clojure 1.12.5, released May 2026;
1.13.0-alpha6 as of July 2026 does not change this.)

> **Java dev note.** If you are on the JVM and want CHAMP without a Scala or
> Kotlin dependency, the options are `kotlinx-collections-immutable` (usable
> from Java, though the Kotlin-idiomatic API is awkward), Capsule (the
> reference implementation from the paper, effectively unmaintained), or
> Vavr's `HashMap` — which is a Bagwell HAMT, not CHAMP. There is no
> CHAMP-quality, actively maintained, Java-first persistent map in 2026. That
> is a genuine gap in the ecosystem, and worth knowing before you promise a
> team "immutable collections, same performance".

---

## 10. Persistent vectors and the tail trick

A map is keyed by hash. A vector is keyed by **index** — and an index is
already a bit pattern, so you do not even need a hash. Same 32-way trie, same
5-bit chunks, read from the **high** end so that order is preserved.

### 10.1 Indexing

```
  nth(v, i):
    node = root
    for (level = shift; level > 0; level -= 5)
        node = node.array[ (i >>> level) & 0x1F ]
    return node.array[ i & 0x1F ]
```

**Read it as:** peel five bits off the index at each level, starting from the
most significant group that the current depth uses, and follow that child.

- `shift` — `5 × (depth − 1)`; stored on the vector, bumped when the root
  overflows.

The trie is **dense**: every internal node except the rightmost spine is a full
`Object[32]`. No bitmap needed, no `popcount`, just shift and mask.

| Size up to | shift | levels | notes |
|---|---|---|---|
| 32 | — | tail only | no trie at all |
| 1 024 | 5 | 2 | |
| 32 768 | 10 | 3 | |
| 1 048 576 | 15 | 4 | |
| 3.4 × 10^10 | 30 | 7 | 32^7, the ceiling |

### 10.2 The tail

Naively, `conj` (append) path-copies the rightmost spine on every single
append: `d` node allocations per element. The **tail** optimisation keeps the
last (up to) 32 elements in a **flat array hanging off the vector object**,
outside the trie:

```
  PersistentVector
  ═══════════════════════════════════════════════
  int      cnt;       // total element count
  int      shift;     // 5 * (levels - 1)
  Node     root;      // the trie, holds cnt - tail
  Object[] tail;      // 1..32 elements, flat

  tailoff = cnt - tail.length

  nth(i):  i >= tailoff  ?  tail[i & 0x1F]
                         :  walk the trie
```

```
  APPEND BEHAVIOUR
  ═══════════════════════════════════════════════
  31 out of 32 appends:
     copy the tail array (≤ 32 refs) and add one.
     ZERO trie nodes allocated.

  1 out of 32 appends:
     push the full 32-element tail into the trie as
     a new leaf — path-copy the right spine (d nodes)
     — and start a fresh 1-element tail.

  amortised nodes per append
      = d / 32                     (≈ 0.13 at n = 10^6)
  amortised words copied per append
      = 16 (avg half-full tail) + 32·d/32
      = 16 + d                     (≈ 20 at n = 10^6)
```

**Read it as:** the tail turns a `d`-node path copy per append into a `d`-node
path copy per **32** appends, and the other 31 appends only copy a short flat
array.

That single trick is why Clojure's vector is usable as a general-purpose
sequence builder and why `immutable.js` copied it.

### 10.3 Update, pop, and the operations that hurt

| Operation | Cost | Notes |
|---|---|---|
| `nth(i)` | O(log32 n), ≤ 7 loads | no allocation |
| `assoc(i, v)` | O(log32 n) nodes | path copy |
| `conj(v)` | O(1) amortised | tail |
| `pop()` | O(1) amortised | tail |
| `concat(a, b)` | **O(n)** | rebuild |
| `slice / insert` | **O(n)** | rebuild |

Concatenation is the sore spot: a radix-balanced trie requires every node to be
exactly full, so gluing two vectors means re-chunking everything.

**RRB-trees** (Bagwell and Rompf, *RRB-Trees: Efficient Immutable Vectors*,
EPFL technical report, 2011) relax "exactly full" to "within a tolerance of
full", and carry a small **size table** on any node that is not perfectly
balanced. Concatenation becomes O(log n); indexing keeps its bound but costs a
short scan of the size table instead of a pure shift-and-mask.

| Runtime | Vector implementation, as of Aug 2026 |
|---|---|
| Clojure 1.12 | radix-balanced + tail; RRB via `core.rrb-vector` |
| Scala 2.13.2+ | radix-balanced **finger tree** — O(1) both ends |
| immutable.js 5.1 | 32-way trie with origin/capacity windowing |
| Kotlin 0.5.2 | `persistentListOf` — 32-way trie + tail |

Scala's post-2.13.2 `Vector` deserves the note: it keeps a *prefix* as well as a
suffix, giving amortised constant `prepend` in addition to `append`, which the
Clojure design does not have. immutable.js gets the same effect differently, by
storing an `origin` offset so the trie can be indexed from a non-zero base.

### 10.4 The memory arithmetic, for real

A one-million-element persistent vector, compressed oops, 12-byte headers:

```
  leaves        : ⌈10^6 / 32⌉ = 31 250 leaf arrays
    each        : 16 hdr + 32 refs × 4 = 144 B
    node object : 12 hdr + 4 edit + 4 array ref = 24 B (pad 24)
                                   31 250 × 168  = 5.25 MB
  level 1       :   977 nodes × 168             = 0.16 MB
  level 2       :    31 nodes × 168             = 5 KB
  root          :     1 node                    = 168 B
                                                 ─────────
  total                                        ≈ 5.42 MB

  ArrayList<Object> with exact capacity:
    Object[10^6] = 16 + 4·10^6                 = 4.00 MB
                                                 ─────────
  persistent vector overhead                    ≈ 1.36×
```

36% more memory than an `ArrayList`, in exchange for O(log32 n) updates that
share everything. Compare that with the alternative — a defensive
`new ArrayList<>(old)` on every write, which costs **4 MB per version**.

`assoc` at index 500 000 on that vector copies four nodes:
`4 × 168 = 672 bytes`. Against a 4 MB full copy, that is **6 000×** less
allocation per update.

---

## 11. Transients: a legal mutable window

### 11.1 The problem

Building a million-entry map with a million `assoc` calls path-copies a million
times. From section 12.5's numbers that is about 5 million node allocations and
roughly 350 MB of garbage — to produce a 21 MB result. The garbage collector
handles it (these are all young-generation deaths), but you burned 16× your
result size in allocation bandwidth.

Yet every intermediate version is **provably unreachable**: nothing kept a
reference to map #457 923. If we could prove that, we could mutate in place.

### 11.2 The mechanism: an ownership token

Clojure's answer, shipped in 1.1 (2009) and copied by everyone since:

```
  EVERY NODE CARRIES AN OWNER
  ═══════════════════════════════════════════════
  class Node {
      AtomicReference<Thread> edit;   // owner token
      ...
  }

  transient(map):
      make a mutable handle with a FRESH edit token
      (a new AtomicReference holding the current Thread)

  assoc!(node, ...):
      if node.edit == myEdit  and  node.edit.get() != null
          → MUTATE THE ARRAY IN PLACE, return `this`
      else
          → path-copy this node, stamping the copy
            with myEdit, then mutate the copy

  persistent!(handle):
      edit.set(null)
      → every node in the structure now fails the
        ownership test forever. Nothing can mutate it.
      → the handle is marked dead; using it throws.
```

Three invariants make this sound, and all three are enforced at runtime:

1. **Ownership.** A node is mutable only by the transient that created it.
   Nodes inherited from the persistent parent fail the check and get copied
   once — after which the copy is owned.
2. **Thread confinement.** `edit` holds the owning `Thread`; touching a
   transient from another thread throws
   `IllegalAccessError: Transient used by non-owner thread`. This is not
   thread-safety, it is thread-safety *checking*.
3. **Single-use handoff.** `persistent!` nulls the token, which retroactively
   freezes every owned node in one field write. Continuing to use the transient
   throws `IllegalAccessError: Transient used after persistent! call`.

### 11.3 What it actually saves — derived, not guessed

For a map:

```
  persistent build of n entries
     ≈ n × (depth) node+array allocations
     ≈ n × 5     at n = 10^6

  transient build of n entries
     first touch of each node copies it once
     thereafter: mutate in place, EXCEPT the array
     must still grow when a node gains a child
     ≈ n array reallocations + ~n/3 node allocations

  ratio ≈ 4–5× fewer allocations
```

For a **vector** the win is much larger, because the tail array is mutated
in place:

```
  persistent conj of n elements
     n tail copies (avg 16 refs) + n/32 × d node copies
     ≈ n × 80 bytes  +  small
     ≈ 80 MB at n = 10^6

  transient conj! of n elements
     31 of 32 appends allocate NOTHING
     n/32 new leaf arrays + n/1024 level-1 + ...
     ≈ 5.4 MB at n = 10^6

  ratio ≈ 15×  in allocated bytes
```

Reported wall-clock speedups land in the 2–6× range for maps and higher for
vectors, because allocation is not the only cost — but the allocation
arithmetic above is what drives it, and it is arithmetic you can check with an
allocation profiler rather than a benchmark you have to trust.

### 11.4 The same idea in four ecosystems

| Ecosystem | Batch-build API |
|---|---|
| Clojure | `(transient m)` … `(persistent! m)` |
| Scala | `Map.newBuilder`, `VectorBuilder` |
| Kotlin | `map.mutate { ... }`, `builder()` |
| immutable.js | `map.withMutations(m => ...)` |
| Java | `Stream.collect` with a mutable container |

> **Java dev note.** You already own this idea: it is `StringBuilder`. `String`
> is persistent; `StringBuilder` is its transient; `toString()` is
> `persistent!`. The one asymmetry is that `StringBuilder.toString()` copies
> the char array (so the builder stays usable), whereas `persistent!` does
> **not** copy — it flips a token and hands you the very same nodes. That is
> why the transient must be discarded and why the API is rude about it.
>
> The other Java analogue is `Collectors.toList()`: a mutable `ArrayList`
> accumulator wrapped in a contract that says "the caller never sees it
> mutating". Java's version enforces that by convention. Clojure's enforces it
> with a thread check and a null pointer. Convention loses.

### 11.5 The failure mode

```java
// BROKEN — transient leaked across threads
var t = PersistentHashMap.EMPTY.asTransient();
executor.submit(() -> t.assoc("a", 1));   // throws
executor.submit(() -> t.assoc("b", 2));   // throws

// BROKEN — return value ignored
t.assoc("a", 1);          // may return a DIFFERENT object
var m = t.persistent();   // "a" may be missing

// CORRECT
var t2 = t.assoc("a", 1); // always rebind
```

Transient operations return the transient *usually* but not *always* — when a
node must be replaced wholesale, the handle changes. Ignoring the return value
is the single most common transient bug and it fails silently on small inputs
and loudly on large ones.

---

## 12. Copy-on-write, structural sharing, and the memory bill

### 12.1 These are two different things and the words get abused

```
  COPY-ON-WRITE                 STRUCTURAL SHARING
  ═══════════════════           ═══════════════════════
  write → copy the WHOLE        write → copy the PATH
          container                     (log n nodes)

  ┌──────────────┐              ┌───┐
  │ 10^6 entries │  copy        │ ● │  copy
  │              │  ────►       └─┬─┘  ────►  4 nodes
  │              │  10^6         ╱ ╲
  └──────────────┘  words       …   …

  O(n) write, O(1) read         O(log n) write, O(log n)
  perfect read locality         read, pointer-chasing
  1 allocation                  log n allocations
```

| Property | COW container | Structural sharing |
|---|---|---|
| Write cost | O(n) | O(log n) |
| Read cost | O(1), contiguous | O(log32 n) loads |
| Memory per version | O(n) | O(log n) |
| Best when | writes ≪ reads, n small | writes common, n large |

Both are "immutable" and both give you snapshots. They have opposite cost
profiles. `CopyOnWriteArrayList` is the first column; a HAMT is the second.

> **Java dev note.** `CopyOnWriteArrayList` is genuinely the right answer for a
> listener list: a few dozen elements, written at startup, iterated on every
> event. It is catastrophically wrong for anything written at request rate —
> every `add` is an `Arrays.copyOf` of the entire backing array, so `n` adds
> cost `O(n²)` words. The JDK ships no structurally-shared collection at all,
> which is why sections 9.3 and 13.7 matter.

### 12.2 The JVM object model, because bytes are the argument

Everything below assumes 64-bit HotSpot with compressed oops (heaps under
32 GB), the default in every deployment that is not a data-lake node.

| Thing | Bytes | Notes |
|---|---|---|
| Object header | 12 | 8 with compact headers |
| Array header | 16 | 12 header + 4 length |
| Reference (oop) | 4 | compressed |
| `int` field | 4 | |
| Alignment | 8 | round every object up |

**Compact object headers (JEP 519)** shrink the header from 12 to 8 bytes by
packing the mark word and compressed class word into 64 bits. It shipped as a
production feature in **JDK 25 (September 2025)** behind
`-XX:+UseCompactObjectHeaders`, and **JEP 534 flips it on by default in
JDK 27 (15 September 2026)**. For trie-based structures — which are made almost
entirely of small objects and short arrays — this is a direct 10–15% cut in
retained size, which is the largest single free win available to this document.

> **Java dev note.** Turn it on and measure, do not assume:
> `java -XX:+UseCompactObjectHeaders -jar app.jar` on JDK 25/26, nothing on
> JDK 27. Reported heap reductions across general workloads run 15–25% (as of
> August 2026); a workload dominated by persistent collections sits at the top
> of that range because its object-to-payload ratio is the worst in the
> business. Also note JDK 27 makes **G1 the default collector everywhere**
> including containers (JEP 523), which matters here because the allocation
> pattern of path copying — many short-lived small objects, a few long-lived
> roots — is exactly G1's happy case.

### 12.3 Cost of one HAMT node

```
  Clojure BitmapIndexedNode holding k entries/subnodes
  ════════════════════════════════════════════════════
  node object
    header               12
    AtomicReference edit  4
    int bitmap            4
    Object[] array ref    4
                        ────
                         24  bytes

  the array (length 2k, since keys and values interleave)
    header               16
    2k references      × 4
                        ────
                    16 + 8k  bytes, rounded up to 8

  node total  =  40 + 8k  bytes
```

With compact headers this becomes `32 + 8k`.

### 12.4 How many nodes does a HAMT actually have?

This is the question nobody derives and everybody guesses. Do it with Poisson.

At level `ℓ` there are `32^ℓ` possible prefixes. With `n` uniformly hashed keys,
the count landing under one prefix is Poisson with mean:

```
  λ_ℓ  =  n / 32^ℓ
```

A node exists at level `ℓ` exactly when **two or more** keys share that prefix
(one key gets stored inline in the parent, no node needed):

```
  E[ nodes at level ℓ ]  =  32^ℓ · ( 1 − e^(−λ) − λ·e^(−λ) )
```

**Read it as:** the expected number of level-`ℓ` nodes is the number of possible
prefixes times the probability that a given prefix catches at least two keys —
one minus P(zero keys) minus P(exactly one key).

- `λ` (lambda) — the Poisson mean, i.e. the average number of keys per prefix
  at that level.
- `e^(−λ)` — P(no key lands here); `λ·e^(−λ)` — P(exactly one does.)

Evaluate at `n = 10^6`:

| ℓ | λ = n/32^ℓ | expected nodes |
|---|---|---|
| 0 | 10^6 | 1 |
| 1 | 31 250 | 32 |
| 2 | 976.6 | 1 024 |
| 3 | 30.5 | 32 768 |
| 4 | 0.954 | 259 200 |
| 5 | 0.0298 | 14 530 |
| 6 | 0.00093 | 466 |

```
  total nodes ≈ 308 000        for n = 10^6
  entries per node ≈ 3.2
  average node arity k ≈ 3.2 entries + 1 child ≈ 3.75
```

Now the footprint:

```
  slots for entries      : 2 × 10^6 refs      = 8.00 MB
  slots for child links  : 308 000 refs       = 1.23 MB
  array headers          : 308 000 × 16       = 4.93 MB
  node objects           : 308 000 × 24       = 7.39 MB
                                              ──────────
  HAMT total (excl. keys and values)         ≈ 21.5 MB
                                              = 21.5 B/entry

  java.util.HashMap, same 10^6 entries:
    Node object: 12 hdr + hash 4 + k 4 + v 4 + next 4
               = 28 → 32 bytes aligned
    table: capacity 2^21 (load factor 0.75) × 4 refs
                                              ──────────
    10^6 × 32  +  8.39 MB                    ≈ 40.4 MB
                                              = 40.4 B/entry
```

> **Key idea.** A persistent HAMT with a million entries uses **about half the
> memory of `java.util.HashMap`** — 21.5 versus 40.4 bytes per entry — while
> also being immutable, shareable and snapshot-able. The "immutable collections
> cost memory" folk belief is false for maps at scale. It is true for *lists*
> (36% overhead, section 10.4) and true for tiny collections, and those two
> cases are where people form the belief.

### 12.5 Cost of a version

```
  one assoc on the 10^6-entry map:
    path length ≈ 4.3 levels, call it 5 nodes
    average node = 40 + 8·3.75 = 70 B → 72 aligned
    allocated per update  ≈ 5 × 72   = 360 bytes

  full copy of the map                = 21 500 000 bytes
  ratio                               ≈ 60 000 ×
```

```
  RETAINED MEMORY AS VERSIONS ACCUMULATE
  ═══════════════════════════════════════════════
  versions   retained (MB)   if full-copied (MB)
  ────────────────────────────────────────────────
       1          21.5              21.5
      10          21.5 + 0.004      215
     100          21.5 + 0.04     2 150
  10 000          21.5 + 3.6    215 000
  10^6            21.5 + 360    2.15 × 10^7
```

A million retained versions of a million-entry map costs 380 MB. A million
full copies costs 21 TB. That is the entire argument for this document, in one
table.

### 12.6 The trap: the retained set is not what you think

Structural sharing means old versions are cheap **only if the new versions
share with them**. Two situations break that:

```
  TRAP 1 — the pinned root
  ═══════════════════════════════════════════════
  A cache, a metrics gauge, a debug endpoint, or a
  Spring singleton holds version 0. Every node ever
  in version 0 is now unreclaimable. As the live map
  diverges, the SHARED fraction shrinks toward zero
  and you are paying for two full maps.

     retained = |v0| + |v_now| − |shared(v0, v_now)|

  After the map has fully turned over, shared → 0 and
  you hold 2 × 21.5 MB. After ten pinned versions with
  full turnover between them, 11 × 21.5 MB.
```

```
  TRAP 2 — sharing you cannot see
  ═══════════════════════════════════════════════
  A "small" 1000-entry submap taken from a 10^6-entry
  map by filtering does NOT share — filter builds a
  new trie. But a map produced by `assoc` DOES share,
  so a 5-entry map derived from a 10^6-entry map by
  four `dissoc` calls retains... 5 entries, because
  dissoc rebuilds the path and drops the subtrees.

  Rule: sharing flows FORWARD from a version to its
  descendants. It never makes a small derived value
  hold a big ancestor — UNLESS the small value is a
  lazy view (Scala `view`, Java `subList`) rather
  than a materialised structure.
```

> **Java dev note.** Trap 2's exception is a classic JVM leak with a
> pre-persistent pedigree: `String.substring` retained the parent `char[]` until
> Java 7u6, and `List.subList` still returns a **view** that holds the whole
> backing list. When you hand a "small slice" of a big immutable structure to a
> long-lived cache, check whether it is a copy or a view. `List.copyOf(sub)`
> makes it a copy.

---

## 13. In the real world

### 13.1 git — path copying with content-addressed nodes

Git's object model is a persistent trie where the pointer *is* the hash.

```
  GIT OBJECT GRAPH
  ═══════════════════════════════════════════════
   commit c2 ──parent──► commit c1
      │                     │
      │ tree                │ tree
      ▼                     ▼
   tree T2'              tree T1
    ├ src/  ──► T_src'    ├ src/  ──► T_src
    ├ docs/ ──► T_docs ◄──┼ docs/       │
    └ README ─► blob R  ◄─┴ README      │
                                        │
   T_src' ├ Main.java ─► blob M'        │
          └ Util.java ─► blob U   ◄─────┘  shared
```

**One file changed in a repository of 10 000 files.** Git writes:

- 1 new blob (the file content),
- 1 new tree per directory on the path from the repo root to that file,
- 1 new commit.

For a path `src/main/java/com/acme/Foo.java`, that is 1 blob + 6 trees +
1 commit = **8 new objects**, regardless of repository size. Every other tree
and blob is referenced by its existing hash. That is path copying with a
branching factor of "however many entries this directory has".

**What content addressing adds beyond path copying.** The node's name is
`sha1(type + length + content)`, so two identical subtrees produced by
completely unrelated histories are *the same object*. This is what makes git
**confluently** persistent without paying Fiat–Kaplan's `e(D)` blow-up: a merge
whose result matches an existing tree writes zero new tree objects.

```
  RECIPES YOU CAN RUN NOW
  ═══════════════════════════════════════════════
  git cat-file -p HEAD^{tree}      # the root node
  git cat-file -p HEAD^{tree}:src  # one child
  git count-objects -vH            # loose vs packed
  git rev-list --objects --all | wc -l
  git verify-pack -v .git/objects/pack/*.idx \
      | sort -k3 -n | tail -20     # 20 biggest blobs
```

**Packfiles are a second, orthogonal compression.** Path copying gives
structural sharing between versions; **delta compression inside packfiles**
gives byte-level sharing between *similar but distinct* blobs, which structural
sharing at object granularity cannot capture. `git gc` is what converts the
first into the second.

**Hash function status, as of August 2026.** SHA-1 remains git's default. The
SHA-256 repository format lost its "experimental" label in **Git 2.42**, and
the 2.48–2.5x series (2.53 current; Git for Windows shipped 2.55 in August 2026)
laid the groundwork for **Git 3.0, targeted for late 2026**, which flips the
default to SHA-256. The blocker is not git: **GitHub still does not host
SHA-256 repositories**, so the transition cannot complete on the forge side.
GitLab's Gitaly does support SHA-256.

The theory behind this exact structure is Demaine, Langerman and Price,
*Confluently Persistent Tries for Efficient Version Control* (Algorithmica,
2008) — worth reading precisely because it treats git-shaped problems formally.

### 13.2 PostgreSQL — MVCC as fat nodes

Postgres does **not** path-copy. It keeps every row version in the heap and
filters on read.

```
  A HEAP TUPLE'S VERSION FIELDS
  ═══════════════════════════════════════════════
   xmin  : txid that INSERTED this version
   xmax  : txid that DELETED/UPDATED it (0 = live)
   ctid  : (page, offset) — points to the successor

   visible to a snapshot S  ⟺
       xmin committed AND xmin < S.xmax AND
       xmin ∉ S.in_progress
     AND
       (xmax = 0 OR xmax aborted OR
        xmax ≥ S.xmax OR xmax ∈ S.in_progress)
```

**Read it as:** a row version is visible if the transaction that created it had
committed before your snapshot was taken, and the transaction that removed it
had not.

An `UPDATE` writes a **new tuple** and stamps `xmax` on the old one. Index
entries normally must be written for the new tuple too — unless the update is a
**HOT (heap-only tuple) update**, where the new version fits on the same page
and no indexed column changed, in which case the old line pointer becomes a
redirect and indexes are untouched.

```
  WHY YOUR TABLE DOUBLED
  ═══════════════════════════════════════════════
  A long-running transaction holds a snapshot.
  VACUUM cannot remove any row version that snapshot
  might still need. Dead tuples accumulate at the
  write rate for the duration of that transaction.

  40-minute report + 2000 updates/sec
    = 4.8 million dead tuples that cannot be reclaimed
    ≈ several GB, and every seq scan reads all of it.
```

```sql
-- who is pinning the horizon?
SELECT pid, age(backend_xmin) AS xmin_age,
       state, left(query, 60) AS q
FROM pg_stat_activity
WHERE backend_xmin IS NOT NULL
ORDER BY age(backend_xmin) DESC
LIMIT 10;

-- how bad is the bloat?
SELECT relname, n_live_tup, n_dead_tup,
       last_autovacuum
FROM pg_stat_user_tables
ORDER BY n_dead_tup DESC
LIMIT 10;

-- see the version fields yourself
SELECT ctid, xmin, xmax, * FROM accounts LIMIT 5;
```

Current versions as of August 2026: **PostgreSQL 18.6** (18.0 shipped September
2025); **19 Beta 3** is out, with general availability expected around
September–October 2026 and parallel autovacuum among its headline items —
directly aimed at the reclamation cost this design incurs.

> **Java dev note.** `backend_xmin` is the database's version of a leaked
> iterator. A Spring `@Transactional(readOnly = true)` method that pages through
> a large result set with a default fetch size, over a slow network, holds a
> snapshot for the entire loop. The fix is the same as for the JVM version:
> shorten the window (`REPEATABLE READ` only where you need it), or take the
> data out in one shot and close the transaction.

### 13.3 LMDB, Btrfs, ZFS — path copying to disk (shadow paging)

LMDB is the purest production example of section 4 written to a file.

```
  LMDB WRITE TRANSACTION
  ═══════════════════════════════════════════════
  1. Copy every B+tree page on the root-to-leaf path
     into FREE pages (never overwrite a live page).
  2. Write the modified data into the copies.
  3. Atomically update one of two META pages to point
     at the new root, with the new txnid.

  ┌────────┐  ┌────────┐
  │ meta 0 │  │ meta 1 │   two meta pages, alternating
  └───┬────┘  └───┬────┘   the newer valid one wins
      │ txn 41    │ txn 42
      ▼           ▼
   root_41 ──┐  root_42
     │       │    │
     ▼       └────┼──► shared interior pages
   old leaf       ▼
                new leaf
```

Consequences, all of which fall directly out of the technique:

- **Readers never block writers and writers never block readers.** A reader
  pins a `txnid`; its root and everything below it is immutable by construction.
- **No write-ahead log.** Durability comes from the atomic meta-page flip, not
  from replaying a journal. Crash mid-write and the old meta page is still the
  valid one.
- **Serializable isolation for free**, because there is exactly **one writer**.
- **Freed pages go on a free list** — itself a second B+tree — and are only
  reusable once no live reader could still see them. A reader held open forever
  makes the file grow forever. Same failure mode as Postgres bloat, same cause,
  different mechanism.

Btrfs and ZFS are the same design at filesystem scale: copy-on-write blocks,
path copy to the superblock/uberblock, atomic root swap, snapshots as retained
old roots. CouchDB does it with an append-only B+tree file.

### 13.4 Iceberg and Delta — path copying at file granularity

The lakehouse rediscovered shadow paging with S3 objects as pages.

```
  ICEBERG METADATA TREE
  ═══════════════════════════════════════════════
  catalog pointer
        ▼
  metadata.json   (table state, snapshot list)
        ▼
  snapshot S2 ──► manifest-list-2.avro
                    ├─► manifest-a.avro  (unchanged) ◄┐
                    └─► manifest-c.avro  (new)        │
  snapshot S1 ──► manifest-list-1.avro                │
                    ├─► manifest-a.avro ──────────────┘
                    └─► manifest-b.avro
                          │
                          └─► data files (Parquet)
```

A commit that adds one data file writes: one new manifest, one new manifest
list, one new `metadata.json`, and swaps the catalog pointer. Every unchanged
manifest — and therefore every unchanged data file — is referenced, not
rewritten. **Three small objects to version a petabyte.**

```sql
-- time travel, Spark syntax
SELECT * FROM db.events
  VERSION AS OF 7896432180945;
SELECT * FROM db.events
  TIMESTAMP AS OF '2026-08-01 09:00:00';

-- the "vacuum": drop the retained old roots
CALL cat.system.expire_snapshots(
  table       => 'db.events',
  older_than  => TIMESTAMP '2026-08-01 00:00:00',
  retain_last => 10);
```

Iceberg **spec v3** additionally requires row lineage — every new row carries a
`_row_id` and the table tracks `next-row-id` — which turns the snapshot chain
from a sequence of table states into something you can diff at row granularity.
That is the version DAG getting finer-grained, and it is exactly the tradeoff
of section 3: more merge power, more metadata per version.

`expire_snapshots` is `VACUUM` is the LMDB free list. Every persistent system
eventually needs the operation that says "these old roots are now unreachable,
reclaim what only they held". If you take one operational lesson from this
document, take that one.

### 13.5 Datomic — the database as a persistent value

Datomic makes the whole database a persistent value: `(d/db conn)` returns an
immutable database *value* you can query, and `(d/as-of db t)` returns the value
as of a past time — no snapshot restore, no scratch cluster, just a different
root of the same shared trie of indexes.

Licensing note, because it changed: Nubank (which acquired Cognitect in 2020)
made **all editions of Datomic free of licensing fees in April 2023**, with
binaries published to Maven Central under **Apache 2.0**. The binaries are free;
the **source is not open**. Worth knowing before you propose it.

### 13.6 Front-end: undo/redo and time-travel debugging

The React/Redux stack is the largest deployment of these ideas by user count.

```
  WHY REFERENCE EQUALITY IS THE WHOLE GAME
  ═══════════════════════════════════════════════
  React re-renders a component when its props change.
  "Changed" is decided by ===, a pointer comparison.

  With structural sharing:
     state.users.byId[42].name = "x"   ← forbidden
     newState = update(state, ...)     ← path copy

     newState        !== state          re-render root
     newState.orders === state.orders   SKIP that subtree
     newState.users  !== state.users    descend

  Cost of deciding what to re-render:
     O(depth of the change), not O(size of the tree).
```

**Undo/redo** is then two arrays of roots:

```
  undoStack: [v0, v1, v2, v3]   redoStack: []
  user hits undo:
     redoStack.push(undoStack.pop())   // v3
     current = undoStack.top()         // v2
  Cost of 200 undo levels on a 40 MB document:
     40 MB + 200 × (path copy)  ≈ 40 MB + a few hundred KB
  Cost with naive snapshots:      8 GB
```

**Time-travel debugging** — the Redux DevTools "scrub the action timeline"
feature — is the same array with a UI. It only works because every state is
retained and retention is affordable.

Current tooling as of August 2026: **Redux Toolkit 2.11** bundles **Immer 11**,
which implements structural sharing with JavaScript `Proxy` objects — you write
`state.users[42].name = "x"` in a reducer and Immer records the writes and
produces a path-copied new state, returning the **original object** for any
subtree you did not touch. **immutable.js 5.1.9** is the explicit-API
alternative — real HAMTs and 32-way vector tries — still actively maintained
with roughly 27 million weekly npm downloads (as of August 2026), though most
new Redux code uses Immer instead because it needs no new collection types.

> **Java dev note.** The Immer trick has a JVM shape: a builder that tracks
> which fields were touched and rebuilds only those. If you are hand-writing
> `withX()` methods on a deeply nested record tree, you are doing Immer's job
> manually. Record pattern matching (final since JDK 21) plus a `with`-style
> builder generator gets most of the ergonomics; the `record` deconstruction
> patterns make the "copy everything except one field" code readable rather
> than a 30-argument constructor call.

### 13.7 Time-travel debugging at the process level

Distinguish two things that share a name:

| Kind | Retains | Tools |
|---|---|---|
| Structural | data-structure versions | Redux DevTools, Datomic |
| Process | full execution trace | rr, Undo, WinDbg TTD |

**rr** (rr-project.org) records a Linux process deterministically and replays it
under GDB with reverse-step and reverse-continue; it is the standard tool in
Chromium and Firefox development. **Undo LiveRecorder** does the same for
**Java on Linux**, including a JetBrains plugin, and is the only mature
time-travel debugger for the JVM. **WinDbg TTD** covers Windows.

These record *events and non-determinism*, then re-execute — the recording is a
log, not a set of versions. The cost model is completely different (recording
overhead on every syscall and shared-memory read, versus memory per retained
version), but the debugging superpower is the same, and the reason to mention
them here is that engineers reach for "time-travel debugging" and get one when
they wanted the other.

---

## 14. Failure modes and debugging recipes

### 14.1 Retained heap explosion from a pinned version

**Symptom.** Old gen grows monotonically; `Full GC` frees nothing; heap dump
shows one enormous dominator.

**Cause.** Something long-lived holds an old root (section 12.6, trap 1).

```
  jcmd <pid> GC.heap_info
  jcmd <pid> GC.class_histogram | head -30
  jcmd <pid> GC.heap_dump /tmp/h.hprof
  # then in Eclipse MAT:
  #   Dominator Tree → sort by retained heap
  #   right-click the trie root → Path to GC Roots
  #     → "exclude weak/soft references"
```

The GC-root path names the field that is pinning the version. That field is
your bug. Ninety percent of the time it is a cache with no eviction, a metrics
`Gauge` closure, or a `ThreadLocal` on a pooled request thread.

### 14.2 Measuring what a structure really costs

Never estimate; JOL walks the object graph.

```java
// org.openjdk.jol:jol-core (0.17 or later), test scope
import org.openjdk.jol.info.GraphLayout;

var m = someImmutableMap;
System.out.println(GraphLayout.parseInstance(m).toFootprint());
System.out.println(GraphLayout.parseInstance(m).totalSize());

// how much do TWO versions cost together?
var m2 = m.assoc("k", "v");
long together = GraphLayout
    .parseInstance(new Object[]{ m, m2 }).totalSize();
long apart = GraphLayout.parseInstance(m).totalSize()
           + GraphLayout.parseInstance(m2).totalSize();
System.out.println("shared bytes = " + (apart - together));
```

That last figure — `apart − together` — **is** structural sharing, measured. If
it is near zero, your "persistent" structure is copying, and you have a bug or
the wrong library.

Run it with and without `-XX:+UseCompactObjectHeaders` on JDK 25/26 to see
section 12.2's win on your actual data.

### 14.3 Allocation storms

**Symptom.** Young GC every 200 ms; throughput fine but p99 ragged.

```
  async-profiler, allocation mode:
    ./asprof -e alloc -d 30 -f alloc.html <pid>

  Look for:
    Object[]  copies inside  *Node.assoc
      → you forgot transients on a batch build (§11)
    Arrays.copyOf inside CopyOnWriteArrayList.add
      → wrong structure entirely (§12.1)
```

### 14.4 Hash flooding a HAMT

**Symptom.** One tenant's requests are 100× slower; CPU pinned in `equals`.

**Cause.** An attacker submits keys that collide in the full 32-bit hash. Each
collision node degenerates to a linear scan, so `k` colliding keys make lookup
O(k) and insertion O(k²) overall.

A HAMT is **not** protected by randomised bucket counts the way an open-address
table sometimes is — the trie path is a pure function of the hash, so a
collision is a collision forever.

```
  DIAGNOSIS
  ═══════════════════════════════════════════════
  Sample the map's hash distribution:
    keys.stream()
        .collect(groupingBy(Object::hashCode, counting()))
        .values().stream().max(...)
  A max bucket above ~4 on n < 10^5 keys is an attack,
  not bad luck (§7.7: expect ~1 colliding PAIR at 10^5).

  FIX
  ─────────────────────────────────────────────
  Never key a persistent map on attacker-controlled
  strings using String.hashCode — it is a published,
  trivially invertible 31-multiplier hash.
  Wrap the key:  record HKey(String s) {
                     public int hashCode() {
                         return siphash(secret, s);
                     } }
  with a per-process random `secret`.
```

See [01 — Hashing Theory](../Part-1-Probabilistic-and-Streaming/01-Hashing-Theory.md)
for why SipHash-class keyed hashing is the standard answer and what "universal"
buys you here.

### 14.5 Non-canonical shape making `equals` quadratic

**Symptom.** Comparing two large immutable maps is far slower than expected;
`equals` shows up hot in profiles.

**Cause.** A non-canonical HAMT (Clojure's, section 7.8) after many deletes.
Two structurally identical maps have different trees, so no subtree can be
short-circuited by reference identity.

**Fix.** Do not use large maps as `HashMap` keys or in `distinct()` pipelines.
If you must, cache a content hash on the wrapper. Or move to a CHAMP
implementation, where canonical form makes this 3–25× faster (section 9.2).

### 14.6 The transient bugs

Covered in section 11.5. To restate as diagnostics:

| Exception / symptom | Cause |
|---|---|
| `Transient used by non-owner thread` | leaked across threads |
| `Transient used after persistent! call` | reused handle |
| Silently missing entries | return value not rebound |

### 14.7 Storage-side bloat, all three flavours

| System | Diagnostic | Reclaim |
|---|---|---|
| Postgres | `n_dead_tup`, `backend_xmin` | `VACUUM` |
| LMDB | file size vs `mdb_stat` entries | close readers |
| git | `git count-objects -vH` | `git gc` |
| Iceberg | snapshot count in metadata | `expire_snapshots` |

The recurring lesson: **every persistent system needs a reclamation policy, and
the thing that breaks it is always a long-lived reader.** Postgres calls it a
long transaction, LMDB calls it a stale read txn, git calls it a dangling ref,
Iceberg calls it a retained snapshot, the JVM calls it a GC root. One bug, five
names.

---

## 15. Why not the alternatives

| Alternative | Beats persistence when | Loses because |
|---|---|---|
| Mutable + lock | single writer, no snapshots | readers block |
| Full snapshot copy | n < ~100, rare writes | O(n) per version |
| COW container | reads ≫ writes, small n | O(n²) on n writes |
| Undo log / journal | you only need rollback | no random old ver. |
| Event sourcing | audit is the product | replay to read old |
| CRDT | writers are partitioned | merge semantics fixed |

**Mutable plus a lock** is the default and it is often right. Persistence buys
you snapshot reads without coordination; if nobody needs a snapshot, you are
paying allocation for nothing.

**Full snapshot copy** is genuinely the right answer below about 100 elements.
`Map.copyOf` on a 20-entry config map is one allocation and perfect locality. Do
not build a trie for that. Section 4.2's table is where the curves cross.

**Undo logs** (InnoDB's approach, versus Postgres's in-heap versions) keep the
current version compact and reconstruct old versions by applying undo records
backwards. That is the right trade when the *current* version is what 99.9% of
queries want and old versions are only needed for in-flight snapshots — which
is exactly OLTP. It is the wrong trade when old versions are a product feature
(time travel), because reconstruction cost grows with distance.

**Event sourcing** stores the operations, not the states. It gives you
arbitrary history at O(1) write cost, but reading version `k` costs `k`
operations unless you also keep snapshots — at which point you have rebuilt
this document's problem one layer up.

**CRDTs** solve confluent persistence by restricting merge to operations that
are commutative, associative and idempotent, which sidesteps Fiat–Kaplan
entirely. The price is that you no longer choose the merge semantics; the
lattice does. See
[DS 12 — CRDTs](../../Distributed-Systems-Theory/Part-3-Replication-and-State/12-CRDTs.md).

```
  CHOOSING, AS A FLOWCHART
  ═══════════════════════════════════════════════
  Do you need to READ an old version?
    no  ──► mutable + lock. Stop.
    yes ─┐
         ▼
  Do you need to WRITE to an old version?
    no  ──► partial persistence:
            snapshots / COW / MVCC
    yes ─┐
         ▼
  Do you need to MERGE two versions?
    no  ──► full persistence: a trie is fine
    yes ─┐
         ▼
  Can merge be commutative + idempotent?
    yes ──► CRDT
    no  ──► content-addressed confluent store
            (the git design), and read
            Fiat–Kaplan before promising bounds
```

---

## 16. Java dev note, consolidated: what to actually do on the JVM

Because this is the section the reader will come back to.

### 16.1 What the JDK gives you, and what it does not

| Construct | Immutability | Sharing |
|---|---|---|
| `record` | shallow, fields final | none |
| `List.of` / `Map.of` | shallow, truly immutable | none |
| `List.copyOf` | shallow copy | none, O(n) |
| `Collections.unmodifiableX` | **view**, not immutable | wraps |
| `CopyOnWriteArrayList` | snapshot per write | none, O(n) |

**Nothing in the JDK does structural sharing.** Every "immutable collection" in
`java.util` is either a defensive copy or an unmodifiable wrapper. That is the
single most important sentence in this section.

**`Collections.unmodifiableList` is a trap.** It is a view over a mutable list.
The holder of the original can still mutate it, and your "immutable" reference
observes the change. `List.copyOf` is the real thing.

### 16.2 Records are shallowly immutable, and that bites

```java
// BROKEN: the caller keeps a reference to the list
record Order(String id, List<Item> items) {}

var items = new ArrayList<Item>();
var o = new Order("A1", items);
items.add(new Item("surprise"));   // o.items() changed

// FIXED: defensive copy in the compact constructor
record Order(String id, List<Item> items) {
    Order {
        items = List.copyOf(items);   // O(n), once
    }
}
```

`List.copyOf` on an already-immutable `List.of` result returns the same
instance, so the copy is free on the happy path. That is a small,
underappreciated piece of JDK design and it is worth relying on.

### 16.3 The crossover: when defensive copying is wrong

```
  DEFENSIVE COPY vs STRUCTURAL SHARING
  ═══════════════════════════════════════════════
  copy cost      = O(n) per write
  sharing cost   = O(log32 n) per write, +36% memory
                   (list) or −47% memory (map, §12.4)

  copies per second × n  =  words/sec you are burning

  Example: a 50 000-entry routing table, rebuilt
  on every config event, 20 events/sec:
     20 × 50 000 × 4 B = 4 MB/s of pure copy garbage
     with a HAMT: 20 × 5 nodes × 72 B = 7.2 KB/s
     → 550× less allocation
```

**The honest rule of thumb:**

| n | writes/sec | Use |
|---|---|---|
| < 100 | any | `List.copyOf` / `Map.copyOf` |
| < 10 000 | < 10 | copy; simpler, and it is fine |
| any | > 100 | structural sharing |
| > 100 000 | any | structural sharing |

Measure the crossover on your own data with JMH before believing any of these
numbers, including mine:

```java
@State(Scope.Benchmark)
public class CopyVsShare {
    @Param({"100", "10000", "1000000"}) int n;
    Map<Integer,Integer> jdk;    // HashMap baseline
    Object hamt;                 // persistent map

    @Benchmark public Object copyThenPut() {
        var m = new HashMap<>(jdk);   // the defensive copy
        m.put(n, n);
        return Map.copyOf(m);
    }
    @Benchmark public Object shareThenAssoc() {
        return assoc(hamt, n, n);     // path copy
    }
}
// run with: -prof gc   ← the allocation column is
// the number that decides this, not the ns/op column
```

`-prof gc` reports `gc.alloc.rate.norm`, bytes allocated per operation. For this
comparison that column, not throughput, is the decision variable — because the
copy version's cost lands on the GC and on other threads' cache, not on the
benchmark thread.

### 16.4 Library choices on the JVM, August 2026

| Library | Structure | Verdict |
|---|---|---|
| Vavr `HashMap` | Bagwell HAMT | maintained in spare time |
| kotlinx 0.5.2 | CHAMP | best algorithm, Kotlin API |
| Clojure `PersistentHashMap` | Bagwell HAMT | usable from Java, ugly |
| Guava `Immutable*` | array copy | not persistent |
| Eclipse Collections | array-based | immutable ≠ persistent |

Two things worth being blunt about. **Guava's `ImmutableMap` and Eclipse
Collections' immutable types are not persistent structures** — they are frozen
arrays, so `newWithKeyValue` is O(n). They are excellent at what they do (dense,
fast, small) and they are the wrong tool if you are versioning. **Vavr is
maintained by volunteers in their spare time**, by its own README; that is fine
for a library this stable, but budget for it in a dependency review.

---

## 17. Summary: what you should now be able to explain

- [ ] The difference between ephemeral, **partial**, **full** and **confluent**
      persistence, and which one a given requirement actually needs
- [ ] Why confluent persistence is strictly harder — the `concat(x,x)` blow-up,
      Fiat–Kaplan's `e(D)` and the Ω(U·e(D))-bit lower bound
- [ ] Path copying in ten lines, and its exact cost: `d` nodes, `Σ arity` words,
      `m·d` nodes for `m` versions
- [ ] Why minimising copied words alone gives `B = e ≈ 2.718`, and why cache
      misses and allocation push the real optimum into a flat 16–128 basin
- [ ] Why 32 specifically: 5 bits of a 32-bit hash, one `POPCNT`, two cache
      lines
- [ ] The fat-node method, its O(1) space and O(log m) access, and why
      PostgreSQL is a fat-node structure
- [ ] The DSST node-copying theorem — O(1) amortised for bounded in-degree —
      and why a Bw-tree delta chain is the same algorithm
- [ ] Why amortised bounds are **false** under persistence, the replay attack
      that breaks the two-stack queue, and how laziness and scheduling fix it
- [ ] HAMT from scratch: hash → 5-bit path, bitmap + `popcount` compaction,
      the four insert cases, collision nodes, and why 10^6 keys means ~116
      genuine 32-bit collisions
- [ ] Why depth ≤ 7 is what "effectively O(1)" means, honestly stated
- [ ] CHAMP's three changes, and the published numbers: −15% / −64% memory,
      1.3–6.7× iteration, 3–25.4× equality, 9.9–28.1× end to end
- [ ] Which runtimes ship CHAMP and which still ship Bagwell (Clojure), and why
- [ ] Persistent vectors: shift-and-mask indexing, the depth table, and why the
      **tail** turns a `d`-node path copy per append into one per 32
- [ ] What RRB-trees buy (O(log n) concat) and what they cost (size tables)
- [ ] Transients as an ownership token, the three invariants, the derived 4–5×
      (maps) and ~15× (vectors) allocation saving, and the three ways to
      misuse one
- [ ] The bytes: a HAMT node is `40 + 8k`, a million-entry HAMT is ~21.5 MB
      versus `HashMap`'s ~40.4 MB, one `assoc` is ~360 bytes, and the ratio is
      ~60 000×
- [ ] The Poisson derivation of node count — `32^ℓ·(1 − e^(−λ) − λe^(−λ))` —
      and why it gives ~3.2 entries per node
- [ ] Compact object headers (JEP 519 in JDK 25, default via JEP 534 in JDK 27)
      and why trie structures benefit most
- [ ] The two retention traps: the pinned root, and the view-versus-copy slice
- [ ] git as content-addressed path copying: 8 objects per commit regardless of
      repo size, and where the SHA-256 transition stands (GitHub is the blocker,
      as of August 2026)
- [ ] Postgres MVCC as fat nodes, HOT updates, and how to find the transaction
      that is pinning your `xmin` horizon
- [ ] LMDB shadow paging: two meta pages, one writer, no WAL, a free-list B+tree
- [ ] Iceberg's metadata tree as the same trick over object storage, and
      `expire_snapshots` as `VACUUM` as `git gc`
- [ ] Why reference equality is the whole point for React, and what Immer 11
      inside Redux Toolkit 2.11 is doing with Proxies
- [ ] That the JDK ships **no** structurally-shared collection, that
      `Collections.unmodifiableList` is a view and not immutable, and where the
      copy-versus-share crossover sits on your data
- [ ] How to measure all of it: JOL for sharing, `-prof gc` for allocation,
      async-profiler for storms, MAT dominator trees for pinned versions

**Next up in this part** — the cost model this document kept using informally,
made formal. Section 4.3 justified `B = 32` by counting cache misses at 80 ns
each and waving at allocation cost; section 12 counted bytes against cache
lines. That reasoning has a real theory behind it, and
[24 — External Memory and Cache-Oblivious Algorithms](24-External-Memory-and-Cache-Oblivious.md)
owns it: the DAM model, the Aggarwal–Vitter sorting bound, the `Ω(log_B N)`
search bound, and the cache-oblivious layouts that hit those bounds *without
knowing `B` at all*. Read section 4.3 again afterwards — the flat optimum
between 16 and 128 is the van Emde Boas argument in disguise. The suite index
is at
[00-README-and-Learning-Path](../00-README-and-Learning-Path.md).

### Primary sources worth reading in the original

- Driscoll, Sarnak, Sleator, Tarjan (1986 STOC / *JCSS* 38(1):86–124, 1989),
  *Making Data Structures Persistent* — the source of the vocabulary, the
  fat-node method, node copying with modification boxes, and the O(1)-amortised
  bounded-in-degree theorem.
- Fiat, Kaplan (2003), *Making data structures confluently persistent*,
  *J. Algorithms* 48(1) — effective depth `e(D)`, the Ω(U·e(D)) lower bound.
- Collette, Iacono, Langerman (2012), *Confluent Persistence Revisited*, SODA —
  O(log n) amortised updates, O(log c · log n) pointer dereference.
- Demaine, Langerman, Price (2008), *Confluently Persistent Tries for Efficient
  Version Control*, *Algorithmica* — the theory behind git-shaped systems.
- Bagwell (2001), *Ideal Hash Trees*, EPFL technical report — the HAMT, built
  on his earlier *Fast and Space Efficient Trie Searches* (2000).
- Bagwell, Rompf (2011), *RRB-Trees: Efficient Immutable Vectors*, EPFL
  technical report.
- Steindorfer, Vinju (2015), *Optimizing Hash-Array Mapped Tries for Fast and
  Lean Immutable JVM Collections*, OOPSLA — CHAMP, and the numbers in §9.2.
  Steindorfer's 2017 CWI thesis *Efficient Immutable Collections* is the long
  version.
- Okasaki (1998), *Purely Functional Data Structures*, Cambridge University
  Press — the amortisation-under-persistence problem, lazy rebuilding,
  scheduling, and every queue and heap you will ever need.
- Chu (2011 onward), the LMDB design papers and talks — shadow paging done for
  real, with the free-list problem stated honestly.
