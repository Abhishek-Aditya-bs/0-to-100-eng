← [08. Interpreters, Bytecode VMs & JIT Compilers](08-interpreters-bytecode-vms-and-jit-compilers.md) · [Index](../README.md) · Next: [10. Object Models, WebAssembly & Compiler Practice →](10-object-models-webassembly-and-compiler-practice.md)

# 09. Garbage Collection & Modern JVM Collectors

> **A Garbage Collector (GC) is a space-for-time exchange machine whose bill is `cost/byte ≈ c · L ÷ (H − L)`.** Every production collector — from Serial and Parallel to G1, Generational ZGC, Generational Shenandoah, and Go's Green Tea — trades along the Throughput, Pause Latency, and Footprint triangle by shrinking the live set `L`, buying headroom `H − L`, or moving work off the critical path via compiler-emitted barriers.

## 1. The Engineering Problem

Manual `malloc`/`free` fails at scale for a structural reason: **ownership is a whole-program property, while `free(p)` is a local decision.** Free too early and you create a use-after-free vulnerability (~70% of high-severity CVEs per Microsoft, Chromium, and CISA guidance); free too late and Resident Set Size (RSS) climbs until the kernel's Out-Of-Memory (OOM) killer strikes; free twice and you corrupt allocator metadata.

No runtime can compute true *liveness* ("will this object ever be read again?"), which reduces to the halting problem. Tracing GCs instead compute a sound over-approximation: **reachability**. An object is reachable if a root points to it or a reachable object points to it; everything unreachable is provably safe to reclaim.

- **Precise root set:** Thread stacks and CPU registers (decoded via compiler-emitted stack maps at safepoints from [Ch 08](08-interpreters-bytecode-vms-and-jit-compilers.md)), static fields, Java Native Interface (JNI) handles, held monitors, interned strings, and remembered sets. Moving collectors require *precise* roots; conservative C collectors (Boehm) cannot relocate objects whose pointers might be integers.
- **Logical leaks remain:** Reachable ≠ live. An un-evicted `static Map` or unremoved `ThreadLocal` on a pooled thread stays reachable forever, so no collector can free it.

### The Fundamental Cost Law & Reference Counting Duality

Let `H` be total heap bytes, `L` be live bytes, and `c_t` be tracing cost per live byte (~1–3 ns/byte marking, ~2–5 ns/byte copying). One collection costs `c_t × L` and buys `H − L` bytes of allocation runway:

```text
  cost / allocated byte  =  (c_t × L) ÷ (H − L)

  With L = 1 GB, c_t = 2 ns/B (GC sec per GB allocated):
  Heap H    Headroom (H−L)   GC sec / GB
  1.5 GB       0.5 GB        4.00  ████████████████
  2.0 GB       1.0 GB        2.00  ████████
  4.0 GB       3.0 GB        0.67  ███
  8.0 GB       7.0 GB        0.29  █
```

Three laws follow immediately: (1) GC cost tracks **live data `L`, not garbage**; (2) doubling `H` halves GC CPU until past the `2.5–3× L` knee; (3) as `L → H`, cost → ∞ (HotSpot's `-XX:+UseGCOverheadLimit` bails out at >98% GC CPU recovering <2% heap — extended to G1 in JDK 26).

**Tracing vs. Reference Counting (RC) Duality.** Bacon, Cheng & Rajan (2004) proved tracing and RC are mathematical duals: tracing starts from roots and adds live objects; RC starts from everything and subtracts dead ones. RC reclaims immediately with low RSS, yet struggles in multithreaded runtimes for three reasons:
1. **Cycles leak forever:** Mutually referencing objects hold count ≥ 1 after all external roots vanish. Fixes push ownership back to humans (`weak` in Swift Automatic Reference Counting (ARC)) or add trial-deletion cycle tracing (CPython's `gc`).
2. **Atomic cache-line bouncing:** Shared `rc++`/`rc--` needs atomic Read-Modify-Write (RMW) instructions (`lock xadd`, ~20–70 cycles uncontended, hundreds across sockets) — why CPython PEP 703 needed biased, deferred, and immortal refcounts to drop the Global Interpreter Lock (GIL).
3. **Cascading frees:** Dropping a 2M-node list head stalls the mutator synchronously unless deferred into a free list. **Deferred RC** (skipping stack counts via a zero-count table) and **Coalesced RC** (logging only first old and last new values per epoch) recover near-tracing throughput (as in RC Immix).

## 2. The Mental Model in One Picture

Every collector trades across **Pause Latency**, **Throughput**, and **Footprint**. Moving toward low pauses forces concurrent work, which requires compiler barriers on mutator threads (throughput tax) and simultaneous from-space/to-space copies (footprint headroom).

```text
                    PAUSE LATENCY
                          ▲
                    ZGC ● │ ● Shenandoah
                          │         ● G1
          ────────────────┼───────────────► THROUGHPUT
                          │             ● Parallel
                          │   ● Serial
                          ▼
                      FOOTPRINT

  Forced chain:
  low pause → concurrent work → mutator barriers (CPU)
            → concurrent copy → headroom + metadata (RAM)
```

For any generational, evacuating collector with allocation rate `A` (B/s), eden size `E`, survival ratio `s(E)`, live set `L`, old-gen headroom `G`, GC threads `P`, and cores `N`:

```text
  Copy work/s:  W_copy  = A × s(E) × c_cp   (E cancels!)
  Mark work/s:  W_mark  = (A × s(E) × L × c_mk) ÷ G
  GC CPU share: f_gc    = (W_copy + W_mark) ÷ N
  Young pause:  T_pause ≈ (s(E)×E×c_cp)÷P + T_roots+T_rset
```

Notice the critical cancellation: **larger eden `E` does not cut copy work directly** — it reduces `W_copy` *only* by giving short-lived objects more wall-clock time to die so `s(E)` drops. Compare the six OpenJDK collectors across Stop-The-World (STW) versus concurrent work:

| Collector | Young / Old | Barrier Bill | Core Trade |
| :--- | :--- | :--- | :--- |
| **Serial** | STW copy / compact | 3-instr card | Min RAM, 1 thread |
| **Parallel** | Par copy / compact | 3-instr card | Max batch CPU |
| **G1** | Region copy / conc | ~12-instr (JDK26) | Balanced default |
| **ZGC (Gen)** | Conc copy / copy | Load+store color | <1ms, no comp oops |
| **Shenandoah** | Conc copy / copy | Write + load bar | <10ms, comp oops |
| **Epsilon** | None (no-op) | None | Allocation meter |

## 3. How It Actually Works

### 3.1 Classic Tracing Algorithms & Lock-Free TLAB Allocation

Consider a 16-cell heap with live objects `A,C,E,F,G` and garbage `B,D,H` (`B⇄D` is a cycle, ignored effortlessly by tracing):

```text
  BEFORE:   [A|B|C|D|E|F|G|H| | | | | | | | ]

  MARK-SWEEP   O(L)+O(H)  free list: 1→3→7→[8..15]
            [A|░|C|░|E|F|G|░| | | | | | | | ]  ← fragments

  MARK-COMPACT O(L)×3-4 passes, preserves alloc order
            [A|C|E|F|G|                     ]  ← bump = 5

  SEMI-SPACE   O(L) only, Cheney BFS, 2× RAM tax
  from(0..7)[   free       ]│to(8..15)[A|C|E|F|G| | |]
```

- **Mark-Sweep:** Marks live graph `O(L)` and linearly scans heap `O(H)` (usually *lazy-swept* on demand). Zero object movement means no relocation barriers, but fragmentation is unbounded (Robson bound: `O(M log n)` worst-case space). `new byte[9]` fails above despite 11 free cells. Concurrent Mark Sweep (CMS) was removed in JDK 14 because its fragmentation fallback was a single-threaded full compaction lasting tens of seconds.
- **Mark-Compact:** Classic sliding compaction (Lisp 2) adds three passes after marking: (1) compute forwarding addresses, (2) rewrite every reference (stacks, fields, remembered sets, JIT-embedded oops), (3) slide objects in address order. Eliminates fragmentation and preserves allocation locality; used by Serial, Parallel (`PSParallelCompact`), and G1's parallel Full GC fallback.
- **Semi-Space Copying (Cheney's BFS):** Splits space into `from-space` and `to-space`. Uses `to-space` itself as a Breadth-First Search (BFS) queue via `scan` and `free` pointers — zero auxiliary mark stack. Copies only live objects (`O(L)`), overwrites the old header with a **forwarding pointer**, and swaps spaces. Wins when survival `L/H` is tiny (nurseries), loses when `L` is large due to its 2× RAM tax. Modern **Immix** mark-region collectors blend mark-sweep density with opportunistic 32 KB block / 128 B line evacuation.

**Lock-Free Allocation via Thread-Local Allocation Buffers (TLABs).** A global bump pointer would serialize every thread on an atomic increment. HotSpot instead carves Eden into per-thread TLAB slices:

```text
  EDEN: [ TLAB(t1)  | TLAB(t2)  | TLAB(t3) | unused ]
          ▲     ▲
         top   end   (bump with zero locks or atomics)

  allocate(size):                    // ~10 instructions
      p = tlab.top;  next = p + size
      if (next > tlab.end) goto slow_path // refill / GC
      tlab.top = next
      init_header(p, klass)          // bulk-zeroed slab
      return p
```

When an allocation misses the remaining tail, HotSpot retires the TLAB if wasted tail ≤ `TLABWasteTargetPercent` (1%), else allocates directly into shared Eden. Better still, Escape Analysis ([Ch 05](../02-middle-end-ir-and-optimizations/05-loops-inlining-alias-and-escape-analysis.md)) scalar-replaces non-escaping objects, eliminating the allocation from `A` completely.

### 3.2 Generational Collection, Card Tables & Remembered Sets

The **Weak Generational Hypothesis** (Ungar, 1984) observes that most objects die young — typical server survival ratio `s(E)` is **1–10%**. Splitting the heap into a copying **Young Generation** (`Eden + Survivor S0/S1`) collected frequently (~1–50 ms) and a compacted/regional **Old (Tenured) Generation** collected rarely shrinks young GC cost to `c_c × (S ÷ N)`. At 3% survival and 3 ns/B copy cost, young GC costs just **0.09 ns/allocated byte** (~4.5% of one core at 500 MB/s).

Workload shapes that break the hypothesis: object pools, giant caches (high `L`), per-connection streaming buffers, and medium-lived Large Language Model (LLM) `float[]` buffers that survive just past Young into Old (**premature promotion**).

**Old-to-Young Intergenerational Pointers.** Collecting Young alone requires knowing every Old object pointing into Young without scanning all of Old. Compilers inject a **write barrier** on every reference store (primitive `int`/`long` writes pay zero barrier):

```text
  OLD GEN (512 B cards)        CARD TABLE (1 B / 512 B)
  [0x1000..0x11FF card0] ──►  [clean|dirty|clean|dirty]
  [0x1200..0x13FF card1] ──►          ▲ (old→young store)

  // a.f = b  (Serial / Parallel C2 x86-64 output)
  mov  [rax + 16], rbx       ; store reference
  shr  rax, 9                ; card_idx = addr >> 9
  mov  byte [r12 + rax], 0   ; mark 512-byte card DIRTY
```

A **Card Table** costs `1/512` of heap (`0.195%` = **2 MB per GB**; configurable via `-XX:GCCardSizeInBytes`). Minor GC scans only dirty cards. Two classic hazards:
- **Card-table false sharing:** Two cores mutating objects 512 B apart ping-pong adjacent bytes on the same card-table cache line. `-XX:+UseCondCardMark` checks before storing dirty, saving multi-socket coherence traffic.
- **Dirty-card storms:** Heavy mutation of a huge Old cache dirties most cards, making minor pauses scale with cache size.

Region-based G1 needs region-to-region **Remembered Sets (RSets)**, implemented since JDK 18 as tiered `G1CardSet` containers (inline word → sorted array → subdivided `howl` → bitmap → `full` coarsening) trading scan precision for bounded footprint.

### 3.3 Concurrent Marking: Tri-Color Invariants, Barriers & Safepoints

To mark while mutator threads rewrite pointers, collectors model reachability with Dijkstra's **Tri-Color Abstraction**: **White** (unseen, garbage at end), **Gray** (reached, fields unscanned — the mark worklist), and **Black** (reached and scanned — collector will not revisit).

```text
  LOST-OBJECT BUG (both steps required):
  0) [A:BLACK] ──► [B:GRAY] ──► [C:WHITE]
  1) Mutator writes Black→White:  A.f = C
  2) Mutator breaks Gray→White:   B.g = null
  3) GC scans B → B turns BLACK, gray set empty.
     C stays WHITE and is FREED while A still points to C!
```

Breaking either condition restores soundness, yielding two write-barrier families:

| Property | Incremental Update | SATB (Snapshot) |
| :--- | :--- | :--- |
| Origin | Dijkstra / Steele | Yuasa (1990) |
| Invariant | Strong (no B→W) | Weak (keep G→W path) |
| Barrier hook | Post-write (new val) | Pre-write (old val) |
| Trade-off | Less float; rescan | Floating garbage |
| Used in | CMS, V8, Go hybrid | G1, Shenandoah, ZGC |

- **Snapshot-At-The-Beginning (SATB)** logs the *overwritten* old reference before `a.f = b` executes, preserving the graph snapshot from mark start — exact semantic twin of Postgres Multi-Version Concurrency Control (MVCC). Its price is **floating garbage**: objects dying mid-cycle survive until the next cycle (~200 MB at 500 MB/s over a 400 ms mark).
- **Incremental Update** shades the newly stored white target gray (Dijkstra) or re-grays the black owner (Steele), incurring less floating garbage at the cost of a STW root/stack rescan.

**Safepoints & Time-To-Safepoint (TTSP).** Even concurrent collectors pause at *Init Mark* (roots) and *Final Mark / Remark* (draining SATB queues, weak/soft/phantom reference processing, class unloading). Reaching a global safepoint waits for the slowest thread to hit a safepoint poll — a long counted `int` loop without loop strip-mining or a JNI critical section can turn a 2 ms pause into a 50 ms TTSP spike. **Thread-Local Handshakes (JEP 312)** let HotSpot pause individual threads for stack scanning or G1 card-table swaps without stalling the entire JVM.

### 3.4 Modern JVM Collectors: G1, Generational ZGC & Generational Shenandoah

**Serial & Parallel GC.** The throughput control group: contiguous Eden/Survivor/Old, 3-instruction write barrier, zero concurrent CPU overhead. Parallel's STW `PSParallelCompact` still wins offline batch/ETL/Spark jobs where wall clock is the sole Service Level Indicator (SLI), though full GCs scale linearly with `L` (~1–2 s per 4 GB live).

**G1GC (Garbage-First — Default Everywhere).** Splits the heap into ~2,048 equal power-of-2 regions (1–32 MB ergonomic; up to 512 MB manual). Generation is a *region label*, not a fixed address range.
- **Humongous Hazard:** Any object **≥ 50% of region size** (e.g., `byte[2 MB]` on 4 MB regions) skips Eden straight into contiguous Old regions, causing tail waste, region fragmentation, frequent concurrent cycles, and Full GC fallbacks. JDK 26 extended eager humongous reclamation during young GCs to all object types (including reference arrays), but contiguity fragmentation remains.
- **5-Phase SATB Cycle & Mixed GCs:** Triggered when Old occupancy crosses adaptive Initiating Heap Occupancy Percent (IHOP, default 45%):

```text
  Old > IHOP (45%)
    ├─ 1. Init Mark       (STW on Young pause; roots)
    ├─ 2. Root Region Scan(concurrent; survivor refs)
    ├─ 3. Concurrent Mark (SATB tri-color trace)
    ├─ 4. Remark          (STW; drain SATB, weak refs)
    └─ 5. Cleanup         (STW; free 100%-empty regions)
          ▼
  Mixed GCs: pack Young + emptiest Old regions until
             predicted pause ≤ -XX:MaxGCPauseMillis (200)
```

Mixed reclamation is governed by `G1MixedGCLiveThresholdPercent=85`, `G1HeapWastePercent=5`, `G1MixedGCCountTarget=8`, and `G1ReservePercent=10` insurance against *To-Space Exhausted* evacuation failures.
- **JDK 24–27 Throughput Transformation:** **JEP 475 (JDK 24)** moved G1 barrier expansion late in C2 codegen, cutting C2 compile overhead 10–20% (previously >100 Intermediate Representation (IR) nodes). **JEP 522 (JDK 26)** introduced **dual card tables** swapped atomically via thread-local handshakes — mutators dirty only the primary table, refinement threads read only the secondary — eliminating the `StoreLoad` fence and dirty-card queues, slashing G1's post-barrier from ~50 to **~12 x86-64 instructions** (+5–15% throughput on reference-heavy code for +2 MB/GB native RAM):

```text
  // JEP 522 G1 post-write barrier (~12 x86-64 instr)
  if (region(a.f) == region(b)) goto done
  if (b == nullptr)             goto done
  if (card(a.f) != Clean)       goto done
  *card(a.f) = Dirty            // no StoreLoad fence!
```

JDK 26 also halved G1's default GC CPU target (`GCTimeRatio`) from ~8% to ~4%. Consequently, **JEP 523 (JDK 27)** makes G1 the default in *all* environments, retiring the tiny-machine Serial ergonomic rule.

**Worked Micro-Example — Why Over-Tight `MaxGCPauseMillis` Backfires:**
Take a 16-core service: `A = 800 MB/s`, `E = 2 GB`, `s = 3%`, `P = 8` GC threads, copy bandwidth `1 GB/s/thread`, `L = 3 GB`, Old headroom `G = 4 GB`:

```text
  BASELINE (E = 2 GB, s = 3%):
    interval  = 2 GB ÷ 800 MB/s = 2.5 s
    copied    = 0.03 × 2 GB     = 60 MB
    pause     = 60MB÷8GB/s + 3.5ms roots/RSet ≈ 11 ms
    promotion = 60 MB ÷ 2.5 s   = 24 MB/s (f_gc ≈ 0.23%)

  TIGHT GOAL (-XX:MaxGCPauseMillis=20 → E shrinks 512MB):
    interval  = 512 MB ÷ 800 MB/s = 0.64 s (less die time)
    survival jumps 3% → 12%; copied = 0.12×512MB = 61 MB
    pause     ≈ 11 ms (SAME!), promotion = 95 MB/s (4×!)
```

Shrinking Eden starved short-lived objects of time to die, quadrupling promotion and concurrent marking cycles without shortening the pause by a millisecond.

**Generational ZGC (`-XX:+UseZGC`).** Guarantees **sub-millisecond STW pauses** independent of heap size (8 MB to 16 TB) and live set by relocating objects *concurrently* while mutators run. **JEP 490 (JDK 24) removed non-generational mode**, making Generational ZGC the sole ZGC mode (`-XX:+ZGenerational` is obsolete).

```text
  ZGC COLORED POINTER (64-bit, zAddress.hpp)
  63..16               15..12 11..10 9..8 7..6 5..4 3..0
  [ base + obj addr   | RRRR |  MM  | mm | FF | rr |0000]
                        remap  oldM  yngM fin  rem  fuse

  Load barrier fast path (3 instr + untag shift):
    mov  rax, [rsi + 16]      ; load colored ref
    test rax, [r15 + bad_off] ; thread-local phase mask
    jnz  slow_path            ; lookup off-heap fwd table
                              ; + SELF-HEAL [rsi+16] once
    shr  rax, 16              ; untag → bare address
```

Generational ZGC dropped legacy virtual multi-mapping in favor of untagging shifts, added a store barrier with double-buffered per-page remembered-set bitmaps (swapped cleanly per cycle), and never relocates large single-object pages. Going generational lifted sustained load before stalls from **75 → 275 clients (~3.7×)**.
- **Honest costs:** 5–15% throughput tax vs. G1, extra concurrent headroom + off-heap forwarding tables, and **no Compressed Oops** — every reference is 8 B instead of 4 B, inflating pointer-dense <32 GB heaps by **15–30%** (partially offset by 64-bit Compact Object Headers in JEP 519 / JDK 27 JEP 534):

```text
  class Node { Node next, prev; Object val; }
  G1  (comp oops, 8B hdr): 8 + 3×4 = 20 → 24 B aligned
  ZGC (64-bit ptr, 8B hdr):8 + 3×8 = 32 B  (+33% RAM!)
```

**Generational Shenandoah.** Replaced its original 8-byte-per-object Brooks forwarding word in JDK 13 with **self-healing Load Reference Barriers (LRBs)** storing forwarding addresses inside the mark word of evacuated objects, followed by a concurrent reference-updating pass. **JEP 521 (JDK 25)** graduated Generational Shenandoah to a full product feature (`-XX:+UseShenandoahGC -XX:ShenandoahGCMode=generational`; default in JDK 27 via JEP 535). **Decisive advantage over ZGC on 4–32 GB heaps:** Shenandoah **keeps Compressed Oops** and avoids off-heap forwarding tables.

### 3.5 Cross-Runtime Contrast: Go GC (Green Tea), Epsilon & Finalizers

- **Go GC & Green Tea (Go 1.25–1.26):** Go runs a **non-moving, non-generational** concurrent tri-color mark-sweep collector with a hybrid (Yuasa + Dijkstra) write barrier and just two knobs: `GOGC` (default 100 = trigger at 2× live heap) and `GOMEMLIMIT` (soft memory ceiling). Non-moving fits Go's flat value structs and low pointer density. **Go 1.26's Green Tea GC** (default) queues **8 KiB memory spans** instead of individual objects and scans marked objects sequentially via per-object bitmaps (accelerated by AVX-512 `VGF2P8AFFINEQB` on supporting CPUs), turning random pointer-chasing cache misses into sequential scans for **~10% modal GC CPU savings (up to 40%** on graph-heavy workloads).
- **Epsilon GC (`-XX:+UnlockExperimentalVMOptions -XX:+UseEpsilonGC`, JEP 318):** Allocates without reclaiming until OOM. Ideal for zero-GC Java Microbenchmark Harness (JMH) baselines and measuring exact allocation rate (`A = heap ÷ time_to_OOM`).
- **Finalizers & Weak References:** `finalize()` (deprecated for removal, JEP 421) forces ≥2 GC cycles, promotes objects to Old, risks resurrection, and stalls behind one `Finalizer` thread. Use `AutoCloseable`, or `java.lang.ref.Cleaner` whose static `Runnable` handle **never captures `this`** (otherwise the cleaner pins its owner permanently). Replace `SoftReference` caches (late thundering-herd eviction) with bounded Caffeine caches.

## 4. In Production & Live Inspection

Real-world deployments confirm how strictly the triangle holds:
- **Netflix (Generational ZGC):** Migrated >50% of critical streaming services onto Generational ZGC with sub-millisecond pauses, rare allocation stalls shorter than prior average G1 pauses, lower request-timeout errors, zero per-service GC tuning, and ~1 pod per 50 freed. Note JDK 26's JEP 516 (`-XX:+AOTStreamableObjects`) also brings Project Leyden Ahead-Of-Time (AOT) caches to ZGC.
- **CPython 3.14 Incremental GC Revert:** CPython 3.14 shipped incremental cycle collection to cut pauses, then reverted it in 3.14.5 after Django migrations grew cyclic graphs faster than increments ran (a 512 MB dyno spiked to 1,033 MB / 201.7% and OOMKilled) — textbook floating-garbage overload.
- **.NET 10 DATAS:** Dynamic Adaptation To Application Sizes resizes Server GC heaps to observed container demand (~2% CPU cost for large RSS drops), mirroring OpenJDK's automatic heap-sizing direction.

### Collector Selection Decision Matrix

| Workload | Collector | Heap | Why |
| :--- | :--- | :--- | :--- |
| Batch / ETL / Spark | Parallel | Any | 3-instr barrier, max CPU |
| Default web / API | G1 | 2–32 GB | JEP 522 speed, comp oops |
| p99.9 < 10 ms, tight RAM | Gen Shenandoah | 4–32 GB | Low pause + comp oops |
| p99.9 < 1 ms or >32 GB | Gen ZGC | 16 GB–TB | Heap-independent <1 ms |

### Live Logging, Metrics & Container Sizing

Run asynchronous unified logging permanently (<1% overhead; `-Xlog:async` prevents slow disk I/O from stalling safepoints):

```bash
-Xlog:async \
-Xlog:gc*,gc+age=trace,gc+ref=debug,safepoint,cpu=info:\
file=/var/log/gc.log:time,uptime,level,tags:\
filecount=10,filesize=100M
```

Inspect G1 pauses and ZGC cycles directly from the log:

```text
  G1:  GC(14) Pause Young (Normal) 2048M->1830M 11.2ms
       → check before-after (A), post-GC floor, and cause
  ZGC: GC(3) Garbage Collection (Allocation Rate)
             y: Pause Mark Start 0.04ms / Conc Mark 38ms
       → watch Allocation Stall + frequent old (o:) cycles
```

- **Allocation rate `A`:** From `GC(12) ...->1830M` at `10.2s` and `GC(13) 3878M->...` at `12.7s`, `A = (3878 − 1830) ÷ 2.5 = 819 MB/s` (<300 MB/s/core healthy; >1 GB/s/core fix code).
- **JDK 26 `-Xlog:cpu=info`:** Directly prints total GC thread CPU % (`f_gc`) including concurrent cycles.
- **Live CLI & Java Flight Recorder (JFR) inspection:**

```bash
jcmd <pid> GC.heap_info             # live set L & regions
jcmd <pid> GC.class_histogram       # top retained classes
jcmd <pid> VM.native_memory summary # off-heap GC structs
jcmd <pid> JFR.start settings=profile duration=60s \
     +jdk.OldObjectSample#enabled=true filename=gc.jfr
```

**Container Memory Sizing Equation (Avoiding Exit 137 OOMKill).** `-Xmx` is only one term of container RSS:

```text
  limit ≥ -Xmx + Metaspace(100-300M) + CodeCache(50-250M)
        + Threads×Xss + DirectBufs + GC_Native + 15% pad
```

Off-heap `GC_Native` is substantial: on a 32 GB heap, JDK 26 G1 spends ~128 MB on dual card tables (`4 MB/GB`) plus ~500 MB on mark bitmaps (`~heap/64`) plus RSets. Set `-XX:MaxRAMPercentage=70 -XX:InitialRAMPercentage=70` (default is 25%, and JDK 26 defaulted `InitialRAMPercentage` to 0) so the heap does not resize via full GCs under load, and point `-XX:HeapDumpPath` to persistent storage.

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

| Failure Mode | Log / Metric Signal | Root Cause & Fix |
| :--- | :--- | :--- |
| **ZGC Alloc Stall / Shen Degenerated** | `Allocation Stall 140ms` (not in pause chart) | `A` outruns concurrent GC → add heap, lower `SoftMaxHeapSize`, add `ConcGCThreads`, cut `A` |
| **G1 Humongous Churn / Full GC** | `G1 Humongous Allocation`, `To-space exhausted` | Arrays ≥ 50% region → chunk/pool buffers, move off-heap, or raise `G1HeapRegionSize` |
| **Premature Promotion** | `gc+age`: `new threshold 1`, S0/S1 at 100% | Eden too small (often tight `MaxGCPauseMillis`) → raise pause target or heap |
| **TTSP / Remark Spike** | `safepoint` TTSP high; `gc+ref` >50 ms | Counted loop / JNI critical section; huge `WeakHashMap` or blocked `Finalizer` |

**Distinguishing a Logical Leak from Heap Pressure.** Ignore sawtooth peaks — plot **post-full/concurrent-GC heap occupancy** over 2+ hours:

```text
  heap │    ╭╮ ╭╮ ╭╮        heap │        ╭╮
       │  ╭─╯╰─╯╰─╯╰─            │     ╭╮╭╯╰
       │ ─●──●──●──●─ FLAT       │  ╭╮╭╯╰●   RISING
       └──────────────► t        │ ─●─●──────► t
       PRESSURE (add heap/cut A)  LEAK (heap dump → MAT)
```

Never "fix" a rising post-GC floor by raising `-Xmx`; you only delay the inevitable OOM. Dump the heap into Eclipse Memory Analyzer Tool (MAT) or inspect JFR `jdk.OldObjectSample` to find the retaining dominator.

**When Not to Over-Optimize:**
1. **Default first:** Start on G1 + `-XX:MaxRAMPercentage=70` + `-Xlog:async`. Measure `L`, `A`, and `f_gc` before touching a single collector flag.
2. **Respect container CPU quotas:** Setting `ParallelGCThreads` above cgroup vCPU quota causes Completely Fair Scheduler (CFS) throttling mid-pause, stretching a 10 ms pause to 110 ms.
3. **Price ZGC honestly:** Deploying ZGC fleet-wide buys <1 ms p99.9 at a real 5–15% CPU and 15–30% RAM bill on <32 GB heaps. Pay it where tail Service Level Objectives (SLOs) actually demand it.

## 6. 60-Second Cheat Sheet

- **One equation rules all:** `cost/byte = c_t · L ÷ (H − L)`. GC CPU scales with live set `L`, not garbage; `2.5–3× L` sits at the hyperbolic knee.
- **Tracing vs. RC:** Duals (Bacon 2004). RC fails on cycles, atomic RMW cache bouncing, and cascading frees; deferred + coalesced RC closes most of the gap.
- **Generational win:** Weak Generational Hypothesis (`s(E)` ≈ 1–10%) pairs lock-free TLAB bump allocation (~10 instr) with copying nurseries; card tables (1 B / 512 B) + write barriers track Old→Young pointers.
- **Tri-color concurrency:** Lost objects need both `Black→White` write AND broken `Gray→White` path. SATB pre-barriers (G1/ZGC/Shenandoah) keep weak invariant (+floating garbage); incremental-update post-barriers keep strong invariant (+rescan).
- **2026 JVM menu:** Parallel for max batch CPU; **G1** default everywhere (JDK 27 JEP 523) with 12-instr dual-card-table barrier (JDK 26 JEP 522); **Gen ZGC** sole ZGC mode (JEP 490) for <1 ms up to 16 TB (no compressed oops); **Gen Shenandoah** product (JEP 521) for low pauses *with* compressed oops.
- **Go contrast:** Non-moving concurrent mark-sweep (`GOGC` / `GOMEMLIMIT`), accelerated in Go 1.26 by **Green Tea** 8 KiB span-level cache-local marking.
- **Triage rule:** Compute `A` from GC logs, check `Allocation Stall` and `safepoint` TTSP separately from pauses, size containers for `Xmx + off-heap + GC native`, and use the post-GC floor plot to separate leaks from pressure.

← [08. Interpreters, Bytecode VMs & JIT Compilers](08-interpreters-bytecode-vms-and-jit-compilers.md) · [Index](../README.md) · Next: [10. Object Models, WebAssembly & Compiler Practice →](10-object-models-webassembly-and-compiler-practice.md)
