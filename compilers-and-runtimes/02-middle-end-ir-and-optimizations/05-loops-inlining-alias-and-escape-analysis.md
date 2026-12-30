← [04. Dataflow Analysis & Classic Optimizations](04-dataflow-analysis-and-classic-optimizations.md) · [Index](../README.md) · Next: [06. Instruction Selection & Register Allocation →](../03-backend-and-codegen/06-instruction-selection-and-register-allocation.md)

# 05. Loops, Inlining, Alias & Escape Analysis

> **Straight-line optimizations on Static Single Assignment (SSA) solve scalar registers, not performance.** Real throughput lives inside loops, across call boundaries, and inside heap memory. Three interlocking subsystems unlock it: **inlining** tears down call walls, **alias and escape analysis** disambiguates memory, and **loop optimization** reshapes iteration order and vector lanes.

## 1. The Engineering Problem

Knuth's classic empirical study found that under 4% of statements consume over half of program runtime—overwhelmingly inside inner loops. On modern wide, out-of-order CPUs, the gap is steeper: a well-shaped inner loop retires 4–8 elements per cycle, while a serialized or cache-hostile one retires 0.5.

Yet middle-end scalar passes from [Chapter 04](04-dataflow-analysis-and-classic-optimizations.md) hit three hard walls on real code:

- **Loop walls:** Identical arithmetic on a 4M-float array runs **3.44× faster** (2.89 ms → 0.84 ms on a 2.95 GHz Arm Neoverse-N1) simply by splitting one serial `FADD` dependency chain into four independent accumulators. Transposing a 1024×1024 traversal from row-major to column-major costs **5.2×** (0.72 ms → 3.72 ms).
- **Call walls:** Every `call` invalidates value ranges, clobbers caller-saved registers, and acts as an opaque memory barrier. Adding three statements that push a hot Java method from 316 to 340 bytecodes crosses HotSpot's `FreqInlineSize=325` cliff and costs **25% throughput** (18.7 → 23.3 ns/call).
- **Memory walls:** SSA tracks registers, not heap bytes. In `for (i) a[i] += b[0]`, failing to prove `a` and `b` are disjoint forces a per-iteration reload and kills auto-vectorization—a **2.15× penalty** (0.521 vs 0.242 ns/elem on OpenJDK 21) when both parameters are `long[]` instead of `long[]` and `int[]`.

None of these subsystems works alone. Without inlining, escape analysis sees every passed object escape and loop bodies stay opaque. Without alias analysis, loops cannot hoist loads or vectorize. Without loop restructuring, inlined code still stalls on cache misses and scalar latencies.

## 2. The Mental Model in One Picture

```text
                SOURCE / SSA IR
                       │
                       ▼
  ┌────────────────────────────────────────────┐
  │ 1. INLINING & INTERPROCEDURAL OPT (IPO)    │
  │    CHA / RTA / Guarded ICs / LTO / PGO     │
  │    Tears down call walls; exposes context  │
  └────────────────────┬───────────────────────┘
                       │ merged CFG + known types
                       ▼
  ┌────────────────────────────────────────────┐
  │ 2. ALIAS & ESCAPE ANALYSIS (MEMORY ORACLE) │
  │    Forward:  ref → objects (No/Must/May)   │
  │    Backward: object → exits (No/Arg/Glob)  │
  │    Unlocks:  SRA, lock elision, hoisting   │
  └────────────────────┬───────────────────────┘
                       │ disjointness proofs
                       ▼
  ┌────────────────────────────────────────────┐
  │ 3. LOOP OPTIMIZATIONS & VECTORIZATION      │
  │    Canonicalize → LICM / BCE / Unswitch →  │
  │    Nest Transforms → Unroll → SIMD / SLP   │
  └────────────────────────────────────────────┘
```

Inlining creates the scope, alias and escape analysis supply the legality proofs, and loop passes collect the 3×–20× hardware speedups.

## 3. How It Actually Works

### 3.1 Canonical Loops, LICM, Induction Variables & SCEV

A **natural loop** is defined in a Control Flow Graph (CFG) by a **back-edge** `u → h` where header `h` dominates latch `u`. Its body is `{h} ∪ {all blocks reaching u without passing through h}`. Loops with multiple entry points are **irreducible**; compilers either cap exponential node-splitting or bail out completely (HotSpot C2 skips all loop optimizations on irreducible loops).

Before optimizing, passes like LLVM's `LoopSimplify`, `loop-rotate`, and `LCSSA` rewrite loops into a canonical guarded `do-while` shape:

```text
  [if !(i < n) goto EXIT]   ← zero-trip guard
             │
             ▼
       ┌───────────┐
       │ PREHEADER │  ← sole external entry; LICM pad
       └─────┬─────┘
             ▼
     ┌►┌───────────┐
     │ │  HEADER   │  ← dominates all loop blocks
     │ │ i=φ(0,i') │    header φ IS the basic IV
     │ └─────┬─────┘
     │       ▼
     │ ┌───────────┐
     │ │   BODY    │  ← dominates latch after rotation
     │ └─────┬─────┘
     │       ▼
     │ ┌───────────┐
     └─┤   LATCH   │  ← back-edge latch → header
       │ i'=i+1 <n │    single branch per iteration
       └─────┬─────┘
             ▼
       ┌───────────┐
       │   EXIT    │  ← Loop-Closed SSA (LCSSA):
       │  x=φ(..)  │    exit φs isolate loop rewrites
       └───────────┘
```

**Loop-Invariant Code Motion (LICM)** hoists `x = e` to the preheader only if all four conditions hold: (1) every operand is constant, external, or already hoisted; (2) **safety**—`e` cannot trap, or the statement dominates all loop exits; (3) single SSA definition dominating all loop uses; (4) no interfering memory store aliases `e`.

Condition (2) blocks hoisting `x / y` out of `if (b[i] != 0) a[i] = x / y`, because a zero-trip or all-zero loop would newly divide by zero. Condition (4) blocks hoisting heap field loads (`this.scale`) across opaque calls or volatile writes. LICM also applies a cost model: hoisting a cheap op extends its register live range and can trigger spills.

**Induction Variable (IV) Analysis & Scalar Evolution (SCEV)** represent loop-varying expressions symbolically as **Chains of Recurrences** `{init, +, step}_L`. A basic IV `i = φ(0, i+1)` is `{0, +, 1}`; derived expressions compose algebraically (`4·i = {0, +, 4}`, `i² = {0, +, 1, +, 2}`), tagged with `<nuw>` (no unsigned wrap) and `<nsw>` (no signed wrap) so trip counts become closed-form lookups.

Classic **Operator Strength Reduction (OSR)** replaced `a[i * 4]` with pointer increments `p += 16`. On modern ISAs with scaled addressing (`ldr d1, [x0, x2, lsl 3]`), passes like GCC `ivopts` instead minimize live IV register count and apply **Linear Function Test Replacement (LFTR)** to express the exit compare using the surviving IV.

### 3.2 Unrolling, Peeling, Unswitching & Bounds-Check Elimination

**Loop Unrolling** duplicates the loop body `k` times—full unroll for tiny constant bounds, or partial/runtime unroll with a scalar remainder epilogue. Amortizing branch overhead buys almost nothing on out-of-order cores (measured 1.5% on a vectorized dot product); the real wins are enabling Superword-Level Parallelism (SLP) and breaking latency chains.

Breaking a floating-point reduction chain requires **accumulator renaming** (`s0..s3` folded once at exit), which is the canonical SIMD reduction shape:

```text
  VECTOR / SPLIT-ACCUMULATOR REDUCTION SHAPE
  acc = [0, 0, 0, 0]
  for i in steps of 4:
      acc = acc + a[i : i+4]    ← 1 independent op
  s = acc[0]+acc[1]+acc[2]+acc[3]  ← ONE final fold
```

Because IEEE-754 addition is non-associative, compilers cannot legally reassociate float sums without `-ffast-math` (2.89 ms → 0.81 ms on Neoverse-N1). Java has no `-ffast-math`, so C2 leaves float sums serial unless you split accumulators manually or use the Vector API. Over-unrolling overflows the 32–64 KiB L1 instruction cache (L1i) or ~4096-µop decode cache (DSB), collapsing front-end fetch bandwidth.

**Loop Peeling** splits off the first or last `k` iterations to align memory or isolate a special `i == 0` branch. **Loop Unswitching** hoists a loop-invariant branch `if (cond)` outside the loop, emitting two specialized branch-free loops. Because `k` conditions cause `2^k` code blowup, LLVM (`-unswitch-threshold=50`) and GCC (`max-unswitch-level=3`) cap it tightly; unlike if-conversion (`csel`/`cmov`), unswitching remains legal when guarding a call or a possibly-unmapped store.

**Bounds-Check Elimination (BCE) / Range Check Elimination (RCE)** is how HotSpot C2 makes safe array indexing competitive with C:

```text
  [Loop Predication: hoist null/type/bounds checks]
        │ fails → uncommon trap (deoptimize)
        ▼
  [PRE-LOOP]  → aligns / handles initial edge
  [MAIN-LOOP] → zero checks, unrolled (limit 60 IR)
  [POST-LOOP] → scalar remainder tail
```

If `PhaseIdealLoop` cannot recognize a `CountedLoopNode` (`int` counter, constant stride, invariant limit), the loop loses RCE, unrolling, and SuperWord vectorization all at once.

### 3.3 Loop Nests, Dependence Analysis, Auto-Vectorization & Polyhedral

Every loop reordering or SIMD pass reduces to one question: *which pairs of iterations touch the same memory location, and in what order?* Dependences fall into four types: **True** (Read-After-Write, RAW—real data flow, non-removable), **Anti** (WAR—removable by renaming), **Output** (WAW—removable), and **Input** (RAR—not a dependence).

For a nest of depth `d`, a dependence from iteration `I` to `J` has **distance vector** `D = J − I` and **direction vector** entries `<` (`D > 0`), `=` (`D = 0`), or `>` (`D < 0`). Consider a 2D wavefront recurrence:

```text
  for i = 1..N:
    for j = 1..M:
      A[i][j] = A[i-1][j] + A[i][j-1]

  Write A[i][j] → Read A[i-1][j]: D=(1,0), dir=(<,=)
  Write A[i][j] → Read A[i][j-1]: D=(0,1), dir=(=,<)

  • Vectorize inner j? NO  ((=,<) carried by j, dist 1)
  • Parallelize outer i? NO ((<,=) carried by i)
  • Interchange i & j? YES (neither flips to (>,·))
  • Tile the nest?     YES (all directions non-negative)
```

To test affine array subscripts `a·i + b = c·j + d`, compilers climb a precision ladder: O(1) ZIV/SIV tests → **GCD test** (`gcd(a,c)` must divide `d − b`; e.g., `a[2i]` vs `a[2j+1]` gives `gcd(2,2)=2 ∤ 1`, provably independent!) → **Banerjee test** (checks bounds) → exact **Omega test** (Fourier–Motzkin integer programming). Non-affine subscripts like `a[idx[i]]` return "maybe" and halt all transforms.

**Loop Nest Transforms for Cache Locality** exploit 64-byte cache lines (16 floats; ~4 cyc L1, ~11 cyc L2, ~30 cyc L3, ~100+ ns DRAM):

| Transform | Primary Goal | Legality / Practical Caveat |
|---|---|---|
| **Interchange** | Unit stride (`5.2×` row vs col; `6.2×` matmul `i-k-j`) | Illegal if any `(<,>)` flips; off by default in LLVM 22, absent in C2 |
| **Tiling / Blocking** | Fit `3·T²·4 ≤ L1` (`T=64` → 48 KiB) | Wins on transpose (`2.5×`); naive matmul tiling loses without packing + micro-kernel |
| **Fusion** | Kill intermediate DRAM round-trip (`1.62×`) | Illegal if loop 2 reads `a[i+1]` written later; core of XLA/Inductor |
| **Fission** | Isolate carried dependence so clean half vectorizes | On at `-O3` (`loop-distribute`); enables `memset`/`memcpy` idioms |

**Software Pipelining (Modulo Scheduling)** overlaps consecutive iterations into a steady-state **kernel** (flanked by prologue and epilogue) starting a new iteration every **Initiation Interval** `II ≥ max(ResMII, RecMII)`:

```text
  ResMII = max_r ⌈uses(r) / units(r)⌉
  RecMII = max_c ⌈latency(c) / distance(c)⌉

  Example: a[i] = a[i-2] * 1.5f + b[i]
  Cycle: load(4) → fmul(4) → store(1) = 9 cyc, dist 2
  RecMII = ⌈9 / 2⌉ = 5 cyc/elem (unrolling cannot fix)
  Change to a[i-8] → RecMII drops to ⌈9 / 8⌉ = 2 cyc
```

Crucial on in-order DSPs, VLIW, and GPUs, software pipelining yields single-digit gains (~5%) on wide out-of-order cores whose 224-entry Reorder Buffer (ROB) pipelines iterations in hardware.

**Auto-Vectorization** uses two engines: a **Loop Vectorizer** (packs `VF` consecutive iterations; requires countable exit, affine stride, no carried true dependence with distance `< VF`—note anti-dependence `a[i] = a[i+1]+1` *does* vectorize because loads precede stores!) and an **SLP Vectorizer** (packs isomorphic straight-line ops, used by HotSpot C2's SuperWord *after* unrolling).

When pointer disjointness is unprovable statically, GCC and LLVM emit **runtime alias checks** and multiversion the loop (capped at 10 pairs in GCC); HotSpot C2 gained speculative aliasing checks in JDK 26 (`JDK-8324751`):

```text
  if (a < b+n && b < a+n) goto SCALAR_FALLBACK
  VECTOR_LOOP:   // 4-8 lanes per instruction
  SCALAR_TAIL:   // remaining n % VF elements
```

Data layout is often the biggest lever—switching **Array of Structs (AoS)** to **Struct of Arrays (SoA)** eliminates strided gathers:

```text
  AoS: [x0 y0 z0 x1 y1 z1 x2 ...]  → stride 3 (gather)
  SoA: [x0 x1 x2 x3 x4 x5 ...]     → stride 1 (1 SIMD op)
```

On the JVM, the incubator **Vector API** (JEP 529 in JDK 26, JEP 537 in JDK 27; awaiting Project Valhalla value classes) gives explicit width-agnostic SIMD (`SPECIES_PREFERRED`) and programmer-authorized float reassociation (shipped in Lucene kNN search).

**The Polyhedral Model** (Pluto, LLVM Polly, GCC Graphite, MLIR `linalg`/Affine) solves interchange, fusion, skewing, and tiling jointly as an integer linear program over affine Static Control Parts (SCoPs). Off by default in general C/C++ compilers due to compile time and pointer aliasing, it dominates declarative tensor compilers (TVM, XLA, Triton).

### 3.4 Inlining, Devirtualization, LTO, PGO & Interprocedural Analysis

Inlining is the **mother of all optimizations**: mechanical call overhead is only 2–5 cycles, but substituting the callee's IR into the caller unlocks constant folding, exact receiver types, escape analysis, cross-boundary CSE, and bounds-check elimination.

Every inliner approximates an NP-hard knapsack greedily: inline site `c` when `f(c)·(C_call + S_enabled) > G(c)·(P_icache + P_regalloc + P_compile)`. Because `S_enabled` depends on downstream passes, production compilers diverge sharply:

| Compiler | Heuristic Mechanism | Key Default Budgets |
|---|---|---|
| **LLVM** | Bottom-up CGSCC; simulates callee folding args | `-O2`: 225, `-O3`: 250, `-Oz`: 5, `Hot`: **3,000** |
| **GCC** | Priority queue by badness + global growth cap | `auto`: 15 insns, `inline-unit-growth`: **40%** |
| **HotSpot C2** | Bytecode-size cliffs + IR node cap (`40,000`) | `MaxInlineSize`: **35**, `FreqInlineSize`: **325**, depth **15** |

LLVM's `HotCallSiteThreshold=3000` vs `Cold=45` is a 66× swing unlocked only by profiling (plus a huge bonus when inlining the last call to a `static` function). HotSpot's `InlineSmallCode=2500` caps *compiled machine-code bytes*—explaining why a small bytecode method can inline during warmup and stop later. For recursion, compilers bound peeling (HotSpot `MaxRecursiveInlineLevel=1`) and prefer **tail-call elimination** and **accumulator recursion elimination** (converting `n * fact(n-1)` into a loop in GCC/LLVM; disallowed on the JVM because stack frames are observable via `StackWalker`).

**Devirtualization** breaks the virtual-call wall before inlining:

```text
  1. STATIC EXACT TYPE   (final, new Foo(), Rust static)
           │ falls back to
           ▼
  2. CHA / RTA           (1 loaded implementor; HotSpot
           │              tracks dependency → deopt if
           ▼              new subclass loads later)
  3. GUARDED INLINING    (if klass==A {inline} else trap)
           │              C2: mono & bimorphic (max 2!)
           ▼
  4. INLINE CACHE (IC)   (Mono → Poly → Megamorphic stub)
                          V8 poly ≤ 4; C2 guards ≤ 2
```

Class Hierarchy Analysis (CHA) inspects all loaded overrides; Rapid Type Analysis (RTA) intersects with instantiated classes (cutting call-graph edges 2–4× in GraalVM Native Image and ProGuard/R8). On HotSpot, measured dispatch and depth cliffs show why devirtualization dominates call overhead:

```text
  Receivers at 1 site (JDK 21)     ns/call  C2 Decision
  ────────────────────────────     ───────  ───────────
  1 class (monomorphic)             1.04    inline (hot)
  2 classes (bimorphic)             1.34    inline ×2
  3+ classes (megamorphic)          6.08    virtual call
  1 class, -XX:-Inline              3.56    call only
  Chain depth ≤15 vs depth 20:  0.37 ns → 2.69 ns cliff
```

Raising `TypeProfileWidth` does *not* lift C2's hard-coded 2-receiver limit (`doCall.cpp` only guards 1 or 2 targets, or one ≥90% major receiver).

**Interprocedural Optimization (IPO), LTO & PGO:** When inlining is impossible, bottom-up SCC summaries preserve mod-ref sets, `nocapture`, return ranges, **Dead Argument Elimination (DAE)**, and **Interprocedural Constant Propagation (IPCP)** via specialized clones (`clampi.constprop.0`). Across translation units, **Monolithic Link-Time Optimization (LTO)** merges all IR serially at high RAM cost, whereas **ThinLTO** runs parallel cross-module imports over a compact summary index:

```text
  a.bc ─┐                 ┌─► import + opt a (parallel)
  b.bc ─┼► Global Summary ┼─► import + opt b (parallel)
  c.bc ─┘  (limit 100,    └─► import + opt c (parallel)
            decay 0.7, hot ×10)
```

LLVM 22 ships incremental ThinLTO caches and static-archive bitcode support; GCC 16 raised default LTO partitions from 128 to 512. **Profile-Guided Optimization (PGO)**—via instrumented builds (2–5× training slowdown) or production-sampled **AutoFDO** (~1% overhead, +10.5% geomean at Google)—unlocks **Indirect Call Promotion** (1.9× measured: 2.75 → 1.44 ns/iter on a 95%-skewed C function pointer).

Post-link binary optimizers like Meta's **BOLT** (and Google's Propeller) re-layout hot blocks and functions to crush L1i and iTLB misses, adding up to **+7.0%** on top of PGO+LTO (+20.4% on Clang/GCC itself). A JIT is closed-loop PGO with deoptimization; Project Leyden's **AOT Method Profiling** (JEP 515, JDK 25) persists profiles across restarts for 15–25% faster startup.

### 3.5 Alias Analysis & Escape Analysis: Unlocking Memory

Alias analysis and escape analysis are two projections of one **points-to relation** `pts(p) ⊆ Objects`: `mayAlias(p,q) ⇔ pts(p) ∩ pts(q) ≠ ∅`, and `escapes(o) ⇔ ∃ r ∈ EscapeRoots : o ∈ pts(r)`. Every alias query returns **`NoAlias`** (licenses code motion and SIMD), **`MustAlias`** (licenses forwarding and dead-store elimination), or **`MayAlias`** (sound default, blocks everything).

Modeling `ALLOC`, `COPY`, `STORE`, and `LOAD` as directed subset constraints (`pts(q) ⊆ pts(p)`) yields **Andersen's analysis** (`O(N³)` worst case, `~O(N²)` on k-sparse typed programs, `O(N²)` space). Replacing `⊆` with undirected equality (`=`) via union-find yields **Steensgaard's analysis** (almost-linear `O(N·α(N))` time, `O(N)` space), which suffers severe false positives on object-oriented merges:

```text
  p=new A(); q=new B(); r=p; if(c) r=q; s=p;

  ANDERSEN (⊆, directed)       STEENSGAARD (=, merged)
  pts(p)={A}  pts(q)={B}       class(p,q,r,s) = {A,B}
  pts(r)={A,B} pts(s)={A}
  mayAlias(p,q)? NO ✓          mayAlias(p,q)? YES ✗
```

Production LLVM chains `BasicAA` → `TBAA` → `ScopedNoAliasAA` → `GlobalsAA` (leaving CFL-Steens/Andersen off by default); offline tools (Doop, WALA, SVF) run field-sensitive, `2-object-sensitive+heap` Andersen.

**Type-Based Alias Analysis (TBAA)** asserts incompatible types never overlap. In Java this is a verified *theorem*: HotSpot C2 partitions Sea-of-Nodes memory by `alias_idx` (raw `Unsafe` falls into the `BOTTOM` poison slice and blocks hoisting; `java.lang.foreign.MemorySegment` restores types via `ValueLayout`). In C/C++, strict aliasing (C17 §6.5p7) is an unchecked *rule*: pointer-cast type punning is Undefined Behavior—use `memcpy` or C++20 `std::bit_cast` (or `-fno-strict-aliasing`, as the Linux kernel does). C's `restrict` promises `NoAlias` (unchecked UB if wrong; 23% faster and 46% smaller than runtime versioning); **Rust's `&mut T`** emits LLVM `noalias` soundly because the borrow checker proves exclusivity.

**Escape Analysis (EA)** runs **Choi's Connection Graph** over one post-inlining compilation unit on the lattice `NoEscape (⊥) ⊑ ArgEscape ⊑ GlobalEscape (⊤)`. Escape propagates transitively through object fields:

```text
  GLOBAL(⊤) ──► Pair(O3) ──● .first ──► Vec(O1)  [Global]
  un-inlined sink(b) ─────────────────► Vec(O2)  [Arg]
  local tmp c ────────────────────────► Vec(O4)  [NoEsc]
```

Storing wrapper `O3` into a static field drags `O1` onto the heap with it, while untouched `O4` stays `NoEscape` and `O2` is `ArgEscape` (allocated, but locks can still be elided).

- **Scalar Replacement of Aggregates (SRA):** For `NoEscape` objects with constant field paths, C2 deletes the allocation and promotes fields to SSA registers, recording a `SafePointScalarObjectNode` recipe for deoptimization. Measured wins: **9×** on nested `Pair(Vec2, Vec2)` (88 → 0 B/iter), **19×** on `Optional.of(i).map(f).orElse(0)` (64 → 0 B/iter).
- **Stack Allocation vs. SRA:** SRA destroys object shape and fails at control-flow merges (`c ? new Vec2(a) : new Vec2(b)` allocates 32 B/iter in C2 unless you hoist one `new` below the branch). Stack allocation preserves shape across merges; Go stack-allocates directly, whereas HotSpot C2 only has SRA (stack allocation remains an unshipped proposal).
- **Lock Elision & Second-Order Wins:** Thread-local `synchronized` monitors vanish (`EliminateLocks`, a **50× win**: 0.35 vs 17.73 ns/iter since Biased Locking was removed in JDK 18), and repeated locks merge (`EliminateNestedLocks`). Even when allocation survives, EA triggers `ReduceFieldZeroing`, `ReduceBulkZeroing`, and `ReduceInitialCardMarks` (skipping GC write barriers—worth 2.3× on escaping merges).

**Flow-Insensitive C2 EA vs. GraalVM Partial Escape Analysis (PEA):** C2 computes one escape state per object across the whole method—so a branch taken **1 in 1,048,576** iterations forces heap allocation on *every* iteration (5.78 vs 2.36 ns, 32 B/iter), limiting C2 to ~13% of candidate methods. GraalVM's PEA tracks virtual state per path and sinks materialization into the cold branch only (up to −58.5% allocated bytes and +33% throughput on ScalaDaCapo):

```text
  C2 (FLOW-INSENSITIVE)        GRAALVM (PARTIAL EA)
     v = new Vec()                v stays VIRTUAL
          │                              │
       ┌──┴──┐                        ┌──┴──┐
    rare     hot                   rare     hot
  GLOBAL=v  use v.x            MATERIALIZE  use x,y
       └──┬──┘                 GLOBAL=v     scalars
          ▼                          └──┬───┘
  allocates on BOTH paths       allocates ONLY on rare
```

## 4. In Production & Live Inspection

Never guess whether a loop vectorized, a callee inlined, or an allocation vanished—inspect the compiler directly:

```bash
# 1. C/C++ vectorization & inlining remarks
gcc   -O3 -fopt-info-vec-all -fopt-info-inline app.c
clang -O3 -Rpass=loop-vectorize \
      -Rpass-missed=loop-vectorize \
      -Rpass-missed=inline app.c

# 2. C/C++ ThinLTO + PGO + BOLT pipeline
clang -O3 -flto=thin -fprofile-generate app.c -o app
./app && llvm-profdata merge -o p.prof default.profraw
clang -O3 -flto=thin -fprofile-use=p.prof \
      -Wl,--emit-relocs app.c -o app.opt
llvm-bolt app.opt -o app.bolt -data=perf.fdata \
      -reorder-blocks=ext-tsp -reorder-functions=hfsort

# 3. Go compile-time escape diagnostics (per line!)
go build -gcflags='-m -m' ./...

# 4. HotSpot C2 scoped inlining & EA verification
java -XX:+UnlockDiagnosticVMOptions \
     -XX:CompileCommand=option,MyCls::hot,bool,\
PrintInlining,true -XX:+LogCompilation \
     -XX:LogFile=hs.log MyCls
grep -E 'eliminate_allocation|eliminate_lock' hs.log

# 5. HotSpot A/B matrix (no hsdis needed!) & prod JFR
java -XX:-UseSuperWord MyBench         # test SIMD
java -XX:-DoEscapeAnalysis MyBench     # test EA stake
jfr view allocation-by-class rec.jfr   # prod EA check
```

**Loop & Inlining Triage:** For vectorization failures, classify the remark first: *"dependence / control flow / not countable"* is **legality** (fix with `restrict`, SoA, or removing carried true dependence), while *"costings / not beneficial"* is **cost** (test with `-fvect-cost-model=unlimited`). On HotSpot, grep `PrintInlining` for `hot method too big` (`> 325 B`), `inlining too deep` (`> 15`), or `virtual call` (megamorphic `≥ 3` receivers).

**Production anchors:** Chrome, Firefox, Android, and Rust release builds ship **ThinLTO** + **PGO/AutoFDO**; Meta runs **BOLT** across datacenter fleets. **Lucene** uses the Java Vector API for kNN dot-product scoring; **LMAX Disruptor** and **Chronicle** use manual SoA and flat arrays because C2 does no interchange or tiling. **Project Valhalla** (JEP 401 value classes, targeting JDK 28 preview) removes object identity structurally, bypassing EA for small wrappers.

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

| Gotcha / Failure Mode | Root Cause | Concrete Triage / Fix |
|---|---|---|
| **Silent LTO killers** | ELF symbol interposition, exported visibility, weak symbols | Build with `-fno-semantic-interposition` and `-fvisibility=hidden` |
| **C2 megamorphic cliff (4.5×)** | ≥3 receiver classes at one site (Spring/Netty/Streams) | Split helper (`private static`), hoist dispatch out of loop, batch by type |
| **C2 EA silent failures** | Un-inlined call, phi merge, array `> 64` (`EliminateAllocationArraySizeLimit`), variable index, rare-branch escape, `MaxBCEAEstimateSize=150` | Verify with `LogCompilation` + JFR; hoist `new` past `if`; split huge methods; shrink callees |
| **False zero-alloc proof** | Dead-code elimination deleted an unused array even with EA off | Confirm `<eliminate_allocation>` in `hs.log` or run `-XX:-DoEscapeAnalysis` A/B |
| **Profiling kills EA** | Bytecode-instrumenting alloc profilers pass `new` to a tracker | Use TLAB-sampling profilers only (`JFR`, `async-profiler -e alloc`) |
| **Over-tuning flags** | Raising `FreqInlineSize` / `MaxInlineLevel` bloats code cache | Use flags only to diagnose; if CodeCache fills, JIT disables itself (`jcmd Compiler.codecache`) |
| **Unsafe `#pragma omp simd`** | Asserts independence; wrong assertion silently miscompiles | Prove zero carried true dependence first; prefer `restrict` or SoA |

**When not to over-optimize:** Never hand-unroll already-vectorized loops, never manually inline into huge methods (crossing `HugeMethodLimit=8000` disables HotSpot JIT entirely), and never build manual object pools for short-lived objects—pooled objects promote to old-gen, trading cheap TLAB bumps for card marks and cache misses.

## 6. 60-Second Cheat Sheet

- **Inlining first, always:** Calls block every downstream pass; check `-XX:+PrintInlining` (`too big` = 35/325 B, `too deep` = 15, `virtual call` = megamorphic ≥3) before blaming SIMD or EA.
- **Dependence gates loops:** Anti-dependence (`a[i]=a[i+1]+1`) vectorizes; loop-carried true dependence with distance `< VF` (`a[i]=a[i-1]+1`) does not; `gcd(a,c) ∤ (d−b)` proves independence.
- **Fix layout & chains before flags:** Unit stride (`i-k-j`, SoA, flat `float[]`) beats naive tiling; splitting FP accumulators breaks serial `FADD` chains where IEEE-754 forbids compiler reassociation.
- **Alias & Escape are duals:** Forward points-to answers `NoAlias`/`MustAlias`/`MayAlias` (Andersen `O(N³)` vs Steensgaard `O(N·α(N))`); Rust `&mut` gives sound `noalias`, while C strict-aliasing casts are UB (`memcpy`/`std::bit_cast`).
- **C2 EA is all-or-nothing:** Scalar replacement deletes objects (9×–19×) and locks (50×), but dies on phi merges, arrays `> 64`, un-inlined calls, and 1-in-1M escaping branches (where GraalVM PEA sinks materialization).
- **Close the profile loop:** Static heuristics guess hotness; PGO/AutoFDO unlocks 13× wider LLVM inline budgets (`225 → 3000`) and indirect call promotion, while BOLT recovers L1i/iTLB locality post-link.

← [04. Dataflow Analysis & Classic Optimizations](04-dataflow-analysis-and-classic-optimizations.md) · [Index](../README.md) · Next: [06. Instruction Selection & Register Allocation →](../03-backend-and-codegen/06-instruction-selection-and-register-allocation.md)
