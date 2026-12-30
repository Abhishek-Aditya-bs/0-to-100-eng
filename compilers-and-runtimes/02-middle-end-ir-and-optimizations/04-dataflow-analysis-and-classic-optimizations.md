← [03. IR & SSA Form](03-intermediate-representations-and-ssa.md) · [Index](../README.md) · Next: [05. Loops, Inlining, Alias & Escape Analysis →](05-loops-inlining-alias-and-escape-analysis.md)

# 04. Dataflow Analysis & Classic Optimizations

> **An optimizing compiler is not a bag of clever tricks. It is a fixed-point solver over a partially ordered lattice, paired with rewrites gated by formal proof obligations. Every classic analysis is the same engine with three parameters changed, and every optimization is `analysis + rewrite + side condition`.**

## 1. The Engineering Problem

Every middle-end optimization—deleting a dead store, hoisting an expression, removing a null check, or allocating registers—must first answer one question: *"At this program point, what holds across every execution reaching or leaving it?"*

Answering directly is impossible for two reasons:

- **Exponential paths:** Thirty sequential `if` branches create `2^30 ≈ 1.07 × 10^9` paths. Enumerating them is intractable; sampling them is unsound.
- **Infinite paths:** Any loop with a data-dependent trip count produces unboundedly many paths, so path enumeration never terminates.

Dataflow analysis escapes both traps by collapsing paths into **per-point finite summaries** merged at control-flow joins via a meet operator (`⊓`). Merging is the *only* place precision is lost, buying a guaranteed-terminating polynomial algorithm.

Downstream, every rewrite obeys one contract: **preserve language-defined observable behavior** (I/O, volatiles, atomics, traps/exceptions, and forward progress where mandated), not internal temporaries. Compare four look-alike rewrites:

```text
  (1) t = 2 + 3          -> t = 5         (always legal)
  (2) t = x / 0          -> t = poison    (C/C++ UB only)
  (3) (a + b) + c        -> a + (b + c)   (int only!)
  (4) memset(key, 0, 32) -> (deleted)     (legal & scary)
```

Only `(1)` is unconditionally legal. `(2)` is illegal in Java, which must throw `ArithmeticException`. `(3)` breaks IEEE-754 floating point. `(4)` is legal on a non-escaping stack buffer—which is why compilers delete password wipes unless stopped. When an optimization "does not fire," the analysis failed to prove its side condition.

## 2. The Mental Model in One Picture

A middle-end pass separates **soundness** (legality, a proof) from **heuristics** (profitability, a cost-model guess). Confusing the two turns performance tuning into miscompilation:

```text
         ┌──────────────────────────────────────┐
         │   Intermediate Representation (IR)   │
         │   Control-Flow Graph (CFG) + SSA     │
         └──────────────────┬───────────────────┘
                            ▼
         ┌──────────────────────────────────────┐
         │ 1. DATAFLOW ENGINE                   │
         │    Lattice L + Transfer f_B          │
         │    Worklist in Reverse Post-Order    │
         └──────────────────┬───────────────────┘
                            │ proven facts
                            ▼
         ┌──────────────────────────────────────┐
         │ 2. LEGALITY PROOF (Soundness Gate)   │
         │    Domination · Purity · NoAlias     │
         └─────────┬──────────────────┬─────────┘
               no  │                  │ yes
                   ▼                  ▼
                 skip       ┌───────────────────┐
                            │ 3. PROFITABLE?    │
                            │    cost / profile │
                            └────┬─────────┬────┘
                             no  │         │ yes
                                 ▼         ▼
                               skip   ┌─────────┐
                                      │ REWRITE │
                                      └────┬────┘
                 invalidate & repeat ◄─────┘
```

Every rewrite below repeatedly checks three legality gates:

- **Domination:** Replacing use `U` with value `V` requires `def(V)` to dominate `U` (every path from entry passes `def(V)`).
- **Purity:** Deleting or duplicating instruction `I` requires that `I` cannot write memory, trap (fault/throw), diverge, or synchronize.
- **Memory:** Crossing store `S` requires alias analysis to prove `NoAlias`, never `MayAlias` (see [Ch 05](05-loops-inlining-alias-and-escape-analysis.md)).

## 3. How It Actually Works

### 3.1 The Monotone Dataflow Framework & Convergence

Reaching definitions, liveness, available expressions, constant propagation, nullability, taint, and Rust's borrow checker are all instances of Kildall's (1973) and Kam–Ullman's (1977) monotone framework.

A **complete lattice** `(L, ⊑, ⊓, ⊔, ⊤, ⊥)` defines a partial order `⊑` ("at most as informative as"), permitting incomparable facts like `{x=1}` and `{x=2}`. At joins, the **meet** `x ⊓ y` keeps only what both branches agree on; `⊤` (top) is the optimistic starting guess, and `⊥` (bottom) means "know nothing." Because half the literature inverts `⊤` and `⊥` (e.g., for union, `⊤ = ∅` and `⊑` is `⊇`), always say **more/less precise**, never bigger/smaller.

Three lattices cover nearly all analyses:
- **Powerset `P(U)`:** Height `|U| + 1`; meet is `∪` (may) or `∩` (must).
- **Constant lattice:** `⊤ → {…, -1, 0, 1, …} → ⊥`. Infinite width, **height 3** (LLVM's `unknown → constant → overdefined`).
- **Interval lattice `[a, b]`:** **Infinite height** (`[0,0] ⊏ [0,1] ⊏ …`); needs widening (§3.3).

Product environments (`Var → L_val`) merge pointwise and multiply height: `height(L_env) = |Var| × height(L_val)`.

Each block `B` applies a **transfer function** `OUT[B] = f_B(IN[B])` (swapped for backward passes). For the four classics, `f_B(X) = gen[B] ∪ (X − kill[B])`, precomputed once per block. As bit-vectors, `(X & ~kill) | gen` evaluates 64 facts per machine instruction.

**Termination proof (Kleene / Knaster–Tarski):** Initialize non-entry blocks to `⊤`. Because `f_B` is **monotone** (`x ⊑ y ⇒ f(x) ⊑ f(y)`), updates only descend (`OUT_new ⊑ OUT_old`):

```text
  ⊤ ⊒ F(⊤) ⊒ F²(⊤) ⊒ … ⊒ F^k(⊤) = gfp(F) = MFP
  (at most N × h total descents across N blocks)
```

With `N` blocks and height `h`, at most `N × h` changes occur before reaching the **Maximal Fixed Point (MFP)** = `gfp(F)`.

```text
  worklist := all blocks in RPO (set + priority queue)
  while worklist not empty:
      B   := worklist.pop_lowest_rpo()
      new := f_B( ⊓ { OUT[P] : P ∈ preds(B) } )
      if new ≠ OUT[B]:
          OUT[B] := new
          push all S ∈ succs(B) not already in worklist
```

On 5,000 blocks × 800 live values, worst-case bit-vector work is `≈ 1.0 × 10^8` word ops. In practice, **Reverse Post-Order (RPO)**—where every non-back-edge predecessor runs before its successor—converges in at most `d + 2` passes on reducible CFGs (Hecht–Ullman 1975), where `d` is loop connectedness (`d ≤ 3` in real code → ~5 passes, `≈ 3.3 × 10^5` word ops, `<1 ms`). Backward passes must use RPO of the *reverse* CFG, not forward postorder.

**MOP vs. MFP (Kildall's Theorem):** The ideal **Meet-Over-All-Paths (MOP)** composes transfers along each path before merging once at the end. Kam and Ullman proved MOP undecidable in general, with `MFP ⊑ MOP` always, and `MFP = MOP` **iff** `f` is **distributive**: `f(x ⊓ y) = f(x) ⊓ f(y)`.

```text
   B1: x = 2, y = 3        B2: x = 3, y = 2
            \                     /
             ▼                   ▼
                 B3: z = x + y

   MOP: (2+3) ⊓ (3+2) = 5     (exact)
   MFP: x=⊥, y=⊥  ⇒  z = ⊥    (non-distributive loss!)
```

The four bit-vector classics are distributive (`MFP = MOP`); constant propagation, intervals, and points-to are monotone but *not* distributive.

### 3.2 The 2×2 Dataflow Matrix & Sparse SSA Analysis

| Analysis | Dir / Meet | `gen[B]` & Non-Bound Init | Primary Use |
| :--- | :--- | :--- | :--- |
| **Reaching Defs** | Fwd / May (`∪`) | Downward defs; init `∅` | Def-use chains, uninit |
| **Live Vars** | Bwd / May (`∪`) | Upward uses; init `∅` | Regalloc, DSE, GC maps |
| **Avail Exprs** | Fwd / Must (`∩`) | Downward evals; init `U` | Full CSE, PRE (`AVAIL`) |
| **Very Busy** | Bwd / Must (`∩`) | Upward evals; init `U` | Hoisting, PRE (`ANTIC`) |

Rule of thumb: **forward passes use downward-exposed facts** (still valid at block exit); **backward passes use upward-exposed facts** (used before overwritten). Over-approximating *may* wastes registers safely; over-approximating *must* miscompiles. The same forward-must shape powers Java's **Definite Assignment** (JLS Ch. 16), the JVM bytecode verifier (`StackMapTable` serializes `IN[B]` type frames into `.class` files for linear-time checking), **Nullness** (`NullAway`), and **Taint** (forward-may).

Trace all four analyses on one loop CFG (`n` is a read-only parameter):

```text
  B1: d1: i=0; d2: s=0; d3: t=n*4
             │
             ▼
  B2: if i < n ◄───────────────────────┐  (back edge)
      ├── false ─► B6: r = s+t; ret r  │
      ▼ true                           │
  B3: d4: u=n*4; if s > u              │
      ├── true ──► B4: d5: s = s+i ──┐ │
      └── false ───────────────────► ▼ │
                          B5: d6: i=i+1┘
```

Every analysis converges in ≤ 3 passes (`d = 1 ⇒ d + 2 = 3`; Available takes 2):
- **Available Expressions:** `n*4` reaches `IN[B3]`, proving `d4: u = n*4` redundant. In `B4`, `s = s+i` computes `s+i` then clobbers `s`, so `s+i ∉ gen[B4]`—forgetting downward-exposed `gen` causes silent CSE miscompiles.
- **Very Busy Expressions:** `i+1` is in `IN[B3]` (both arms reach `B5` with `i` unchanged), so it hoists to `B3`. `n*4` is *not* very busy at `B2` because zero-trip exit `B6` skips it.
- **Live Variables:** `{i, n, s, t}` stay live around the loop (4 registers); `u` is block-local scratch; `IN[B1] = {n}` (any local live at entry flags a bug).
- **Optimistic `⊤ = U` Trap:** Initializing a must-analysis to `∅` instead of `U` lets a loop's uninitialized output poison its own input permanently:

```text
  E: x = a+b ──► L: c = c+1 (self-loop) ──► X: z = a+b

  init U : IN[L]={a+b} ∩ U = {a+b} -> IN[X]={a+b} (CSE!)
  init ∅ : IN[L]={a+b} ∩ ∅ = ∅     -> stuck forever!
```

**Sparse Static Single Assignment (SSA) Analysis:** Dense bit-vectors store facts per variable per block. For 10,000 blocks × 50,000 SSA values, dense `IN/OUT` takes `2 × 10^4 × 5 × 10^4 bits ≈ 125 MB`. For partitioned-variable problems (constants, ranges, nullability), SSA attaches facts to definitions and propagates only along def-use edges (`≈ 1.25 × 10^5 edges × 16 B ≈ 2 MB`—**60× smaller**). Liveness stays dense on the CFG; heap facts go sparse via LLVM's **MemorySSA** or GCC's `VDEF/VUSE`.

### 3.3 Abstract Interpretation, Widening & Precision Axes

Cousot and Cousot (1977) grounded soundness in **Abstract Interpretation** via a **Galois connection** between concrete states and abstract summaries:

```text
  α : P(States) → Abstract   (best summary)
  γ : Abstract  → P(States)  (admitted concrete states)

  Galois:    α(C) ⊑ a   ⇔   C ⊆ γ(a)
  Soundness: F( γ(a) )  ⊆   γ( F#(a) )
```

For bounds-check elimination, numerical domains trade cost for relational power:
- **Signs** (`-, 0, +`): `O(1)`/var; proves `x ≥ 0`, misses upper bounds.
- **Intervals** (`[a, b]`): `O(n)` space; proves `0 ≤ i ≤ 99` against constants, misses `i < n`.
- **Octagons** (`±x ± y ≤ c`): `O(n^3)` closure; proves `i - n ≤ -1` for dynamic lengths.
- **Polyhedra** (`Σ a_i x_i ≤ c`): exponential; proves affine loop invariants.

Because intervals have infinite height, `i = 0; while (i < 100) i++;` climbs `[0,0] → [0,1] → [0,2] → …`. **Widening (`∇`)** jumps unstable bounds to infinity: `[0,0] ∇ [0,1] = [0, +∞)`. Sound, yet useless—so **narrowing (`Δ`)** descends once using the guard (`[0, +∞) ⊓ [-∞, 99] = [0, 99]` → body `[1, 100]` → `[0, 100]`). Production engines add **delayed widening** (`k` normal steps first) and **thresholds** (jump to array sizes before `∞`). Specializing domains this way, **Astrée** proved 1.6M LOC of Airbus flight-control C error-free with **zero false alarms** (~1 min/10k LOC).

Precision also multiplies along three axes:
- **Flow sensitivity:** Tracks statement order (Andersen points-to is flow-insensitive at `O(n^3)` to scale whole-program).
- **Path sensitivity:** Tracks branch predicates (`2^b`). Tools cap it (Clang Static Analyzer `max-nodes` = 225k deep / 75k shallow) or encode predicates into IR (`e-SSA`, `llvm.assume`, LLVM `LazyValueInfo`, GCC's demand-driven **Ranger**).
- **Context sensitivity:** Separates call sites (`k`-CFA is EXPTIME-complete; Java's `2objH` in Doop beats call-site sensitivity). For finite distributive problems like taint, **IFDS** achieves unbounded context sensitivity in polynomial `O(|E| × |D|^3)` graph reachability.

### 3.4 Classic Optimizations: From SCCP to TCO

**1. Constant Folding & Sparse Conditional Constant Propagation (SCCP):** Folding runs syntactically in the IR builder, guarded by language semantics: `x / 0` and `INT_MIN / -1` (UB in C, defined/trapping in Java), shift masks (JVMS masks `int` by `0x1f`; C makes `≥32` UB), and target floating-point rounding (`APFloat` / MPFR soft-float, never the host FPU).

Wegman–Zadeck **SCCP** (1991) solves constants and CFG reachability simultaneously in `O(|E_ssa| + |E_cfg|)` via two worklists (executable CFG edges + SSA def-use edges). It strictly dominates iterating Constant Propagation and Dead Code Elimination (DCE) separately, because separate passes must be pessimistic at loop headers:

```text
           ⊤ (unreached)        B0: i1 = 1
        ┌──┴──┬──┴──┐           B1: i2 = phi(i1, i3)
      …-1     0     1…              if i2 > 10 goto B3
        └──┬──┴──┬──┘           B2: i3 = i2 ; goto B1
           ⊥ (NAC)              B3: return i2

  CP then DCE (pessimistic): i3=⊥ ⇒ i2 = 1⊓⊥ = ⊥ (stuck)
  SCCP (optimistic):         i3=⊤ ⇒ i2 = 1⊓⊤ = 1
       ⇒ i3=1 ⇒ branch false ⇒ B3 dead, returns 1!
```

On `if (1+2 == 3) c = n*4; else c = n/0;`, SCCP marks `else` unreachable and legally deletes `sdiv %n, 0`—not by folding `n/0`, but by proving the block never runs.

**2. Copy Propagation, CSE & Global Value Numbering (GVN):** In SSA, copy propagation (`y = x`) collapses to one `replaceAllUsesWith`, though copies return after SSA destruction and inlining (watch live-range spikes causing spills). Classical **CSE** is lexical (Available Expressions), missing `a+b ≡ b+a` and copies. **GVN** assigns structural congruence numbers `vn(op, vn(x), vn(y))` with canonical commutative ordering. LLVM's default `GVN` is hash-based and pessimistic (incomplete across loop back edges); Alpern–Wegman–Zadeck's optimistic partition-based `NewGVN` is loop-complete but remains non-default due to compile-time budgets.

**3. DCE, Aggressive DCE (ADCE) & Dead Store Elimination (DSE):** Worklist DCE deletes unused pure instructions, but leaves dead loops whose induction variable feeds their own branch. **ADCE** marks observable roots (returns, escaping stores, volatiles, calls), traces backward over operands *and* **control dependences** (reverse dominance frontier on post-dominators), and deletes the rest. Under C++ `mustprogress`, `clang -O2` reduces a 200M-iteration unused loop to `mov w0, wzr; ret`. Rust omits `mustprogress` so `loop {}` survives, and HotSpot C2 skips full ADCE so non-empty dead loops still run. **DSE** (MemorySSA-backed in LLVM) requires four proofs: post-domination, `MustAlias`, no intervening reader/thread, and non-escaping memory.

**4. Partial Redundancy Elimination (PRE) & Lazy Code Motion (LCM):** When `a+b` runs on only one branch arm before a join, GVN cannot eliminate the join's copy (no domination). **PRE** splits any **critical edge** (multi-successor → multi-predecessor) and inserts `a+b` on the missing arm—growing IR while never adding dynamic work on any path:

```text
   BEFORE (redundant on B2)      AFTER PRE (split edge)
        [entry]                       [entry]
        /     \                       /     \
     [B1]   [B2: t=a+b]         [B1: t=a+b] [B2: t=a+b]
        \     /                       \     /
      [B3: u=a+b]                   [B3: u=phi(t,t)]

  LCM 4 passes: ANTIC (bwd ∀) + AVAIL (fwd ∀) -> EARLIEST
             -> POSTPONABLE (fwd) -> LATEST -> USED (bwd)
```

Knoop–Rüthing–Steffen's **Lazy Code Motion** slides insertions as late as legally possible (`POSTPONABLE`), achieving both computational optimality and minimal register lifetimes; Loop-Invariant Code Motion (LICM) is a special case. GCC runs full GVN-PRE; LLVM runs lighter load/scalar PRE inside `GVN` to protect `-O2` compile time.

**5. Strength Reduction, Algebraic Simplification & Reassociation:**
- *Peephole & Loop Induction-Variable (IV) strength reduction:* `x * 8 → x << 3`; unsigned `x / 8 → x >>u 3`, `x % 16 → x & 15`. Signed `x / 8` rounds toward zero while arithmetic shift rounds toward `-∞` (`-9/8 = -1`, `-9>>3 = -2`), needing a negative bias. Non-power-of-2 `x / 7` lowers to Granlund–Montgomery magic reciprocal multiply (`mulhi(x, M) >> s`), avoiding 12–20 cycle dividers. In loops, LLVM's codegen `LSR` replaces `i * 17 + k` with an additive stride `j += 17` plus linear function test replacement:

```text
  signed x / 8 (AArch64)     loop IV reduction (LSR)
  add  w8, w0, #7            j = k
  cmp  w0, #0                loop: sink(j)
  csel w8, w8, w0, lt              j = j + 17
  asr  w0, w8, #3                  subs w20, w20, #1; b.ne
```
- *Algebraic simplification & reassociation:* `InstCombine` canonicalizes shapes (`(x << 3) - x → x * 7`, letting the back end re-expand cheaply) and balances add trees (`((a+b)+c)+d → (a+b)+(c+d)`) to cut latency depth. Reassociation is **illegal on IEEE-754 floats**: for `a=1.0, b=1e16, c=-1e16`, `(a+b)+c = 0` (ulp at `1e16` is 2, swallowing `1.0`), while `a+(b+c) = 1`. Using `-ffast-math` sped up a 4.2M-double sum **1.62×** (168 ms → 104 ms via two SIMD accumulators) at the cost of differing at digit 13 of 16—and links `crtfastmath.o`, enabling process-wide flush-to-zero. The JVM bans FP reassociation (JEP 306); use explicit accumulators or the Vector API.

**6. Tail-Call Optimization (TCO) & Jump Threading:** A tail-position call pops the caller's frame and executes `jmp` (sibling call), bounding recursion to `O(1)` stack. Blockers: escaping `alloca`, `byval` args, extra stack args, or active landing pads. LLVM offers `tail` (hint), `musttail` (hard error if impossible—CPython 3.14's tail-call interpreter yields 1–5% real geomean speedup), and `notail`. WebAssembly 3.0 includes `return_call`; the JVM lacks TCO because `StackWalker` and exception traces expose frames (Kotlin/Scala `@tailrec` rewrite self-calls to loops). **Jump threading** (`LazyValueInfo`) clones blocks onto edges where a later branch outcome is known, capped by duplication budgets to avoid creating irreducible loops.

### 3.5 Undefined Behavior & The Phase-Ordering Problem

**Undefined Behavior (UB) as an optimizer license:** LLVM encodes deferred UB via **`undef`** (an arbitrary bit pattern per use) and **`poison`** (produced by signed overflow `add nsw` or bad shifts; propagates until branching or storing). UB enables signed loop trip-count proofs and dead-branch pruning—but causes shocking security bugs when source violates the contract:

```text
  int f(struct S *p) {
      int v = p->x;       // deref proves p != NULL (UB!)
      if (!p) return -1;  // DELETED by optimizer!
      return v;
  }
```

Similarly, regrouping `(a +nsw b) +nsw c` without dropping `nsw` is unsound because the new grouping can overflow where the original did not—a classic `InstCombine` bug class caught automatically by **Alive2** SMT translation validation.

**The Phase-Ordering Problem:** Passes mutually enable (`inline → SCCP → simplifycfg → GVN`; `reassoc → GVN`) and disable (`GVN → spills`; `jump-threading → irreducible CFG`). Optimal ordering is uncomputable. Compilers either fuse passes into one lattice/structure (SCCP; **Cranelift's acyclic e-graphs** via ISLE perform GVN, LICM, folding, and rematerialization simultaneously) or repeat cheap canonicalizers:

```text
  LLVM -O2 (New Pass Manager: ~100 entries)
  ┌───────────────────────────────────────────────────┐
  │ EARLY: sroa, early-cse, simplifycfg, ipsccp       │
  │ CGSCC: bottom-up inline + full fn pipeline (×4)   │
  │   (simplifycfg 9×, instcombine 8×, licm 4×,       │
  │    gvn 1×, sccp 1×, adce, dse)                    │
  │ LATE:  loop-vectorize, slp-vectorize, unroll      │
  └───────────────────────────────────────────────────┘
  HotSpot C2 (JIT latency-bounded)
  ┌───────────────────────────────────────────────────┐
  │ Parse+Inline → IGVN → Escape/SRA → IdealLoop (×3) │
  │ → PhaseCCP (1× optimistic) → IGVN → Regalloc      │
  └───────────────────────────────────────────────────┘
```

## 4. In Production & Live Inspection

| System | Dataflow & Optimizer Core | Notable Design Choice |
| :--- | :--- | :--- |
| **LLVM 22/23** | `SCCP`, `DemandedBits`, `LVI`, `MemorySSA` | Sparse-first; New Pass Manager |
| **GCC 16** | Project **Ranger**, `tree-ssa-pre`, `VDEF` | Demand-driven ranges; `-fanalyzer` |
| **MLIR** | `DataFlowSolver` + `DeadCodeAnalysis` | Reusable 4-quadrant sparse/dense |
| **HotSpot C2** | `PhaseIterGVN`, `PhaseCCP`, `PhaseLive` | Sea-of-nodes; oop maps for GC |
| **NullAway** | Checker Framework `dataflow` CFG | Per-method flow + `@Nullable` APIs |

**Inspect LLVM's New Pass Manager, dataflow masks, and pass diffs:**

```bash
# 1. Emit clean pre-opt SSA IR
clang -O1 -S -emit-llvm -Xclang \
  -disable-llvm-passes t.c -o t.ll

# 2. Inspect backward may-analysis & sparse MemorySSA
opt -passes='print<demanded-bits>' -disable-output t.ll
opt -passes='mem2reg,print<memoryssa>' \
  -disable-output t.ll

# 3. Watch every pass transform IR (or bisect a bug)
clang -O2 -mllvm -print-after-all t.c -S 2>&1 | less
opt -passes='default<O2>' -opt-bisect-limit=42 t.ll

# 4. Ask why an optimization fired or missed
clang -O2 -Rpass=.* -Rpass-missed=loop-vectorize t.c
```

**Inspect GCC's classical PRE / Ranger dumps and JVM's serialized fixed point:**

```bash
# GCC: dump AVAIL_OUT/ANTIC_IN (.pre) and Ranger (.evrp)
gcc -O2 -fdump-tree-all-details t.c
ls t.c.*.pre t.c.*.evrp t.c.*.dce

# JVM: inspect javac's serialized verifier fixed point
javap -v MyClass.class | grep -A15 StackMapTable

# JVM: trace C2 compilations & inlining gates
java -XX:+UnlockDiagnosticVMOptions \
  -XX:+PrintCompilation -XX:+PrintInlining App
```

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

- **CWE-14 (DSE wipes password buffers):** Because a local `char key[32]` does not escape, `clang -O2` legally deletes a trailing `memset(key, 0, 32)`. Fix with `explicit_bzero`, C23 `memset_explicit`, `SecureZeroMemory`, or Rust's `zeroize`. In Java, `Arrays.fill` survives escape analysis, but copying GCs leave stale copies in from-space—store secrets in an off-heap FFM `MemorySegment` inside a confined `Arena`.
- **IR size ≠ runtime speed:** On a `2^20`-int loop, `-O0 → -O1` gave a **3.5×** win (626 ms → 177 ms) purely by escaping the abstract machine (`mem2reg`, `instcombine`, `simplifycfg`). `-O2` emitted **2.8× more IR** (59 vs. 21 insts) and ran **4% slower** (184 ms) because SIMD masking cost more than scalar `csneg`. Always validate with `perf stat` and real workloads.
- **Benchmark evaporation:** A loop calling a pure `hot(a, N)` 200 times was inferred `readonly norecurse` by `function-attrs`, CSE'd into **one call × 200**, and reported 0.9 ms instead of 177 ms. Mutate inputs or sink outputs (`DoNotOptimize` / JMH `Blackhole`), and remember stack/code layout shifts can swing `-O2` vs. `-O3` by ±30% (Mytkowicz et al., ASPLOS 2009).
- **When NOT to over-optimize:** Never ship full path-sensitive analysis or bidirectional LCM in a latency-sensitive JIT. Encode branch predicates into SSA (`e-SSA` / `LVI`), use RPO worklists, and invest in alias precision and cost models (like LLVM's MLGO learned heuristics) over exotic pass schedules. Whenever writing a custom analysis, guard it with a 4-line randomized property test:

```text
  for 10_000 random lattice triples (x, y, z):
      assert leq(meet(x, y), x) and leq(meet(x, y), y)
      assert not leq(x, y) or leq(f(x), f(y))   # monotone
      assert meet(x, meet(y, z)) == meet(meet(x, y), z)
      assert meet(x, x) == x
```

| Symptom | Root Cause | Fix |
| :--- | :--- | :--- |
| Analysis hangs / order-dependent | Non-monotone `f` or infinite lattice | Property-test monotonicity; add `∇` |
| Loop CSE never fires | Must-analysis init to `∅` not `U` | Initialize non-entry to `⊤ = U` |
| Silent CSE miscompile | Non-downward-exposed `gen` (`s=s+i`) | Kill before keeping `gen` |
| Branch fact leaks across arms | Fact attached to critical edge | Run `BreakCriticalEdges` first |
| Key wipe or null check gone | DSE on local / prior UB deref | `explicit_bzero`; check before use |

## 6. 60-Second Cheat Sheet

- **One engine, three knobs:** Every dataflow pass is a finite-height lattice `L`, monotone transfer `f_B`, and direction (Fwd/Bwd) + quantifier (May `∪` / Must `∩`). Say *more/less precise*, never *bigger/smaller*.
- **Convergence & exactness:** Monotonicity + height `h` guarantees termination in `≤ N × h` steps; RPO worklists converge in `d + 2` passes (typically ≤ 5). `MFP = MOP` iff `f` is distributive (true for the 4 classics; false for constant prop and ranges).
- **Exposed facts & init:** Forward passes use *downward-exposed* local facts; backward use *upward-exposed*. Always initialize non-boundary blocks to `⊤` (`∅` for may, `U` for must) or loops get stuck in bad fixed points.
- **SSA buys sparsity (60× less RAM):** Partitioned-variable analyses propagate along def-use edges (`O(|E_ssa|)`); liveness stays dense on the CFG; heap facts use `MemorySSA`. Infinite-height domains (intervals/octagons) terminate via widening `∇` + narrowing `Δ`.
- **SCCP beats CP + DCE:** Running constants and edge reachability together on one optimistic lattice proves loop-carried constants and prunes dead trapping branches (`n / 0`) that separate passes never can.
- **Side conditions are the whole game:** Reassociation breaks IEEE-754 floats (`(1+1e16)-1e16 = 0 ≠ 1`) and `nsw` flags; DSE wipes non-escaping `memset`s (CWE-14); UB (`undef`/`poison`) licenses null-check and dead-loop deletion.
- **Phase ordering has no optimal answer:** Production compilers fuse passes (SCCP, Cranelift e-graphs) or repeat cheap canonicalizers (`simplifycfg` 9×, `instcombine` 8× in LLVM `-O2`). Measure with `-Rpass`, `opt-bisect-limit`, and `perf stat`.

← [03. IR & SSA Form](03-intermediate-representations-and-ssa.md) · [Index](../README.md) · Next: [05. Loops, Inlining, Alias & Escape Analysis →](05-loops-inlining-alias-and-escape-analysis.md)
