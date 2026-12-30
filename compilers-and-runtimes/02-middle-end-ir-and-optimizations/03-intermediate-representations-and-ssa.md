← [02. Type Systems & Type Inference](../01-frontend-and-types/02-type-systems-and-type-inference.md) · [Index](../README.md) · Next: [04. Dataflow Analysis & Classic Optimizations →](04-dataflow-analysis-and-classic-optimizations.md)

# 03. Intermediate Representations & SSA Form

> **An Intermediate Representation (IR) is a contract with a deliberately small vocabulary that turns global path questions into local pointer dereferences. Static Single Assignment (SSA) form completes that contract: enforcing one static definition per name and requiring every definition to dominate all its uses collapses `O(N²)` def-use tracking to `O(N)`, makes middle-end optimization sparse, and turns register coloring from NP-hard into linear time.**

---

## 1. The Engineering Problem

When the front end finishes parsing and type-checking, you hold a typed Abstract Syntax Tree (AST). That tree faithfully records what the programmer *wrote*, which makes it a hostile substrate for the question every optimizer asks: **where did this value come from, and who else can see it?**

Four structural walls force compilers off the AST and into a middle-end IR:

1. **The `M × N` explosion:** Supporting `N` languages on `M` targets without a shared middle demands `N × M` separate compilers. A shared IR waist cuts this to `N + M`. With 30+ front ends (Clang, Rust, Swift, Julia, Zig, Flang) and ~20 architecture families (40+ LLVM registered targets), the waist replaces 600+ bespoke compilers with ~50 composable parts.
2. **Trees encode nesting, not ordering:** Proving `x = a + b; y = a + b` share a value requires proving nothing wrote `a` or `b` *between* them. Trees have *parent* and *child*, not *between* — forcing any AST optimizer to rebuild a shadow control-flow graph by accident.
3. **Trees hide machine work and cannot hold optimized shapes:** `a[i] = a[i] + 1` is one AST node, yet on arm64 it is five optimizable steps (bounds check, scaled address math, load, add, store). After loop rotation, if-conversion, and tail duplication, no `for` or `if` remains; the IR must express control flow the source language cannot write.
4. **Mutable names force dense `O(N²)` dataflow:** In non-SSA IR, a variable like `m` is a mutable cell. Answering "which definition reaches this use?" needs fixed-point bit-vector reaching-definitions (`O(b · d)` per round across `b` blocks and `d` defs), and constant propagation stores a cell per `(variable, program point)` — 240,000 mostly identical cells for 80 locals across 3,000 instructions.

Empirically, converting real C code to SSA *shrinks* the IR rather than bloating it. Running LLVM's `mem2reg` pass on Linux's `modpost.c` (83 functions, 722 basic blocks) promotes 422 of 452 stack slots (`alloca`) into virtual registers, deletes 1,283 loads and 560 stores, and shrinks total instructions by **39%** (5,575 → 3,398) at a cost of just **92 `φ` (phi) nodes** (0.13 per block, 0.22 per promoted variable).

---

## 2. The Mental Model in One Picture

No real compiler has a single IR. An IR can preserve source semantics *or* expose machine detail, never both — so production pipelines lower through 3–5 tiers, with SSA forming the wide middle waist:

```text
  N Front Ends:  C/C++   Rust    Swift   Java    Triton
                   │       │       │       │        │
  HIGH-LEVEL IR  ClangIR  HIR     raw     AST     MLIR
  (source shape)          MIR     SIL            dialects
                   └───────┴───┬───┴───────┘        │
                               ▼                    ▼
  ┌────────────────────────────────────────────────────┐
  │ MID-LEVEL IR (The Waist: TAC + CFG + SSA)          │
  │   LLVM IR / GIMPLE / Go SSA / V8 Turboshaft / C2   │
  │                                                    │
  │  Non-SSA:  m←0, m←t, m←0 ──▶ ??? ──▶ return m      │
  │  SSA:      m0←0, m2←t, m3←0                        │
  │              └──▶ m4 ← φ(m0, m2, m3)               │
  │                     └──▶ return m4                 │
  └────────────────────────────┬───────────────────────┘
                               ▼
  LOW-LEVEL IR    MachineIR / GCC RTL / C1 LIR
  (near-machine)               │
                               ▼
  M Back Ends:   x86-64   arm64   RISC-V  Wasm32   PTX
```

Every IR sits at a coordinate across six orthogonal axes: **operand model** (stack vs named registers), **naming** (mutable vs SSA), **control** (structured regions vs arbitrary Control-Flow Graph (CFG)), **types** (untyped words vs typed values/ops), **effects** (linear list order vs explicit dependency edges), and **level** (source-shaped vs machine-shaped).

---

## 3. How It Actually Works

### 3.1 IR Taxonomy, Structural Forms & Modern IRs

**IR Levels.** **High-level IRs** (ASTs, Rust High-Level IR (HIR) and Mid-Level IR (MIR) where borrow checking requires a CFG, Swift Intermediate Language (SIL), ClangIR) keep source constructs for diagnostics, borrow/exhaustiveness checks, and high-level rewrites.

**Mid-level IRs** (LLVM IR, GCC GIMPLE, Java Virtual Machine (JVM) bytecode, HotSpot C2/Graal, V8 Turboshaft) host ~90% of optimization. **Low-level IRs** (LLVM MachineIR, GCC Register Transfer Language (RTL), HotSpot C1 Low-Level IR (LIR)) model target opcodes, flags, and register classes before register allocation.

**Three-Address Code (TAC) & Layouts.** Mid-level IRs flatten nested expressions into ~12 primitive TAC shapes (`t := x op y`, `t := M[a]`, `M[a] := x`, `if x relop y L`, `call`, `return`). Physically, **quadruples** `(op, a1, a2, result)` name results so hoisting an instruction breaks nothing.

**Triples** `(op, a1, a2)` address results by array index, so code motion renumbers every consumer and died out. **Indirect triples** (pointer tables) survive in spirit as LLVM's intrusive doubly-linked list of heap `Instruction` objects, making code motion an `O(1)` pointer splice.

**Control-Flow Graphs (CFGs) & Loops.** A **basic block** is a maximal straight-line run with one entry and one exit. Linear streams become blocks via the 3-rule **Leader Algorithm**: an instruction begins a block if it is (1) the first instruction, (2) any branch target, or (3) immediately follows a conditional branch. On JVM `.class` files, the `StackMapTable` attribute ships precomputed frame types for every branch-target leader so bytecode verification runs in one linear pass.

Two CFG structures dictate pass design:
- **Critical edges:** An edge `b → c` where `b` has >1 successor and `c` has >1 predecessor. Code placed in `b` or `c` leaks onto sibling paths, so passes split critical edges by inserting an empty trampoline block.
- **Reducibility & Natural Loops:** A **back edge** `t → h` requires `h` to dominate `t`. Its **natural loop** is `{h}` plus all blocks reaching `t` without crossing `h`, defining a **header** (`h`), **latch** (`t`), and inserted **preheader** (where Loop-Invariant Code Motion (LICM) parks hoisted code). Reducible CFGs form nested **loop nesting forests** (weighted ~`10^depth` without profiles). Above the CFG sits the **Call Graph**, whose Strongly Connected Components (SCCs) condense into a DAG walked bottom-up (callees before callers) using Class Hierarchy Analysis (CHA) or Rapid Type Analysis (RTA) for indirect calls.

**Sea of Nodes vs CFG-Based IR.** HotSpot C2 and GraalVM use Cliff Click's **Sea of Nodes** (IR '95): instruction lists vanish, and every node carries a control edge (`input 0`) plus data/memory edges (`inputs 1..n`), merging control at `Region` and data at `Phi`. Pure nodes *float* freely, turning Global Value Numbering (GVN) into hash-consing at creation and delegating block placement to late Global Code Motion (GCM).

Yet between **2024 and 2026**, V8 replaced Sea-of-Nodes TurboFan with CFG-based **Turboshaft** (plus Maglev on the front end). In JavaScript, nearly every op can allocate, throw, or deoptimize, pinning nodes onto effect/control chains so almost nothing floated — while incurring **~3× more L1 data-cache misses** (up to 7×), mutating nodes only 1 in 20 visits, and crippling debuggability. Turboshaft **roughly halved compile time** and accelerated load elimination up to **190×**.

**Continuation-Passing Style (CPS) & A-Normal Form (ANF).** Functional compilers (ML, Scheme, Haskell) often use CPS (calls pass explicit continuations and never return) or ANF (every subexpression binds a let-variable). Kelsey (1995) and Appel (1998) proved CPS/ANF and SSA are structurally equivalent: SSA is functional programming specialized to a known finite CFG.

**LLVM IR Anatomy (LLVM 22, Feb 2026).** LLVM IR uses typed virtual registers (`%0` local, `@fn` global), ~70 core opcodes plus `@llvm.*` intrinsics, explicit terminators (`br`, `ret`, `switch`, `invoke`), and **opaque `ptr` pointers** (typed `i32*` vanished in LLVM 17; types live on operations like `load i32, ptr %p`). `getelementptr` (GEP) computes typed offsets and is steadily canonicalizing toward byte-offset `ptradd`; LLVM 22 added `ptrtoaddr` (provenance-free address casts) alongside Distributed ThinLTO caches.

```llvm
define i32 @sum3(i32 noundef %n) {
entry:
  %ok = icmp sgt i32 %n, 0
  br i1 %ok, label %loop, label %exit
loop:                                ; preds: entry,loop
  %i = phi i32 [ %inc, %loop ], [ 0, %entry ]
  %s = phi i32 [ %s2,  %loop ], [ 0, %entry ]
  %rem = urem i32 %i, 3
  %hit = icmp eq i32 %rem, 0
  %add = select i1 %hit, i32 %i, i32 0  ; if-converted!
  %s2  = add nuw nsw i32 %add, %s       ; overflow=poison
  %inc = add nuw nsw i32 %i, 1
  %done = icmp eq i32 %inc, %n
  br i1 %done, label %exit, label %loop
exit:
  %res = phi i32 [ 0, %entry ], [ %s2, %loop ] ; LCSSA
  ret i32 %res
}
```

Flags like `nsw`/`nuw` ("no signed/unsigned wrap") and `noundef` are optimization licenses: violating them yields **`poison`** (deferred undefined behavior that propagates and allows branch deletion). Loop-Closed SSA (LCSSA) inserts `%res` at `%exit` so loop passes stay local.

**MLIR (Multi-Level IR).** Lowering tensor or GPU code straight to LLVM IR erases matrix/tile structure before fusion, loop tiling, or shared-memory staging can run. **MLIR** makes the IR parameterizable via extensible **dialects** (`linalg`, `affine`, `vector`, `scf`, `arith`, `gpu`, `llvm`, `spirv`), nested **regions**, and op interfaces. AI and GPU compilers (**Triton**, **IREE**, **Mojo**) progressively lower through domain dialects before emitting LLVM IR or PTX.

| IR | Operand Model | Control | Primary Goal |
| :--- | :--- | :--- | :--- |
| **LLVM IR** | Register, SSA | Arbitrary CFG | Cross-lang opt |
| **JVM Bytecode** | Stack, mutable | Arbitrary jump | Compact verify |
| **WebAssembly** | Stack + locals | Structured CF | Stream & sandbox |
| **C2 Ideal** | Graph, SSA | Edge-driven | Peak JIT opt |

*(WebAssembly 3.0 forbids `goto` for linear-time streaming validation; producers restructure CFGs with Relooper or LLVM Stackifier at 0–14% cost on irreducible fallbacks.)*

### 3.2 SSA Invariants, Phi Semantics & Block Arguments

Strict SSA enforces exactly **two invariants**:

```text
  (S1) Single Static Definition
       Every SSA name has ONE defining site in the
       function. Def-use chains shrink O(N²) → O(N).

  (S2) Dominance Property
       For every normal use of v at point p:
           def(v) strictly dominates p.
       For the k-th operand of a φ in block B:
           def(v) dominates pred_k(B).
```

**(S2) is the load-bearing invariant.** (S1) gives unique names; (S2) proves that on every path reaching a use, the definition has already executed. Hoisting, GVN, and rematerialization reduce to `O(1)` dominator-tree checks; breaking (S2) triggers LLVM's `Instruction does not dominate all uses!`.

**Phi (`φ`) Semantics.** A `φ` node is neither a sequential top-of-block instruction nor a CPU opcode. All `φ` nodes at block `B`'s head execute **simultaneously as one atomic parallel copy on incoming edge `P → B`** — all right-hand sides are read *before* any left-hand side is written:

```text
  Block B:   x1 ← φ(x0:P, y1:L)
             y1 ← φ(y0:P, x1:L)

  On edge L → B (ATOMIC parallel copy = swap):
      (x1, y1) ← (y1, x1)   ← NOT x1←y1 then y1←x1!
```

**Basic Block Arguments.** **MLIR**, **Swift SIL**, **Cranelift**, and **V8 Turboshaft** replace `φ` nodes with parameterized blocks embodying Appel's functional view:

```text
  Phi form:                  Block-argument form:
  L: x ← φ(a:P, b:Q)         L(x, y): ...
     y ← φ(c:P, d:Q)         P: jump L(a, c)
                             Q: jump L(b, d)
```

Parallel-copy semantics become syntactic, copies live visibly on branch edges, and predecessor-index bookkeeping vanishes — trading off variable-length jump argument lists and predecessor scans.

### 3.3 Dominators, Dominance Frontiers & SSA Construction

Block `d` **dominates** `n` (`d dom n`) if every path from `entry` to `n` passes through `d` (`d sdom n` when `d ≠ n`). The closest strict dominator is the **immediate dominator (`idom(n)`)**, forming the **Dominator Tree**. DFS `(in[v], out[v])` timestamps turn `a dom b` into two integer comparisons: `in[a] ≤ in[b] ∧ out[b] ≤ out[a]`.

The dataflow equation `Dom(entry) = {entry}`, `Dom(n) = {n} ∪ ⋂ Dom(p)` (`p ∈ pred(n)`) converges in `d + 2` (usually 2–3) Reverse Post-Order (RPO) sweeps on reducible CFGs:
- **Cooper–Harvey–Kennedy (CHK, 2001):** Stores one `idom[]` integer per block (40 KB vs 12.5 MB on 10k blocks) and intersects predecessors by climbing RPO numbers.
- **Lengauer–Tarjan (1979):** Near-linear `O(m log n)` / `O(m·α)` via semidominators and link-eval forests (used in GCC).
- **Semi-NCA (LLVM):** Computes semidominators like LT, then walks up the partial dominator tree — faster in cache, paired with Georgiadis incremental updates (`insertEdge`/`deleteEdge`). Reversing the CFG computes **Post-Dominators**, defining **control dependence** (which licenses if-conversion into `select`).

**Dominance Frontiers (`DF`) & Iterated DF (`IDF`).** If block `X` defines `m`, that definition is unchallenged inside `X`'s dominator subtree. The exact first blocks where a competing definition can merge in form `X`'s **Dominance Frontier**:

```text
  DF(X) = { Y : X dominates some pred(Y)
                AND X does NOT strictly dominate Y }

  IDF(S) = least fixed point F such that F = DF(S ∪ F)
```

Cytron et al. (TOPLAS 1991) proved **minimal SSA** inserts `φ`s for variable `v` at *exactly* `IDF(defs(v))`. Trace an 8-block loop with a nested diamond (`m` defined in `B0, B3, B5`; `i` in `B0, B6`; `t` in `B2`):

```text
  CFG:                        Dominator Tree (level):
    B0 (m←0, i←0)               [1] B0
     │                           └─[2] B1 (header)
     ▼                             ├─[3] B2 (body)
  ┌─▶B1 (if i<n) ──▶ B7 (ret m)    │   ├─[4] B3 (then)
  │  │                             │   ├─[4] B4 (elif)
  │  ▼                             │   │   └─[5] B5
  │  B2 (t←a[i]; t>m?)             │   └─[4] B6 (latch)
  │  ├─▶ B3 (m←t) ────────┐        └─[3] B7 (exit)
  │  └─▶ B4 (t<0?) ───────┤
  │       └─▶ B5 (m←0) ───┤   Note: idom(B6) = B2
  │                       ▼   (3 preds, none doms B6)
  └─────── B6 (i←i+1) ◀───┘
```

Computing `DF` bottom-up (`DF-local`: CFG successors not immediately dominated by `X`; `DF-up`: children's `DF`s not owned by `X`):

| Block | `DF-local` | `DF-up` | `DF(X)` |
| :--- | :--- | :--- | :--- |
| `B3, B5` | `{B6}` | `∅` | `{B6}` |
| `B4` | `{B6}` | `{B6}` | `{B6}` |
| `B6, B2, B1` | `B6→{B1}` | `B2,B1→{B1}` | `{B1}` |
| `B0, B7` | `∅` | `∅` | `∅` |

Notice **`DF(B1) = {B1}`** (loop headers sit in their own frontier, automatically gaining `φ`s with zero loop analysis) and **`DF(B0) = ∅`**. Iterating `IDF`:
- `m` (`{B0,B3,B5}`): `DF={B6}` → `DF({...,B6})={B6,B1}` → **`{B1, B6}`**.
- `i` (`{B0,B6}`): **`{B1}`**; `t` (`{B2}`): **`{B1}`** (dead at `B1` since `B2` redefines `t` first).

**Pruning & Renaming.** **Semi-Pruned SSA** (Briggs et al. 1998) skips block-local variables in one linear scan; **Pruned SSA** intersects `IDF` with liveness (LLVM's `mem2reg` drops `t`'s dead phi, emitting 3 `φ`s). Production compilers skip `O(n²)` `DF` materialization using DJ-graphs or LLVM's level-keyed priority queue (`IDFCalculator`).

Next, a single **preorder Dominator-Tree walk** renames every def and use via a per-variable stack (push on `φ`/def, rewrite uses and successor `φ` operands with `top(stack)`, pop on unwind). Crucially, when `B4` does *not* define `m`, its contribution to `B6`'s `φ` is `top(stack[m])` = `m1` (the header `φ`) — never `m0`. Walking the Dominator Tree (never the CFG) prevents sibling defs from leaking across branches.

**Braun et al. (2013): Single-Pass AST-to-SSA Without Dominators.** JITs avoid running four batch passes before getting SSA. Braun et al. build minimal, pruned SSA directly during AST lowering:

```text
  readVar(v, B):
    if curDef[v][B] exists: return it       # local hit
    if B not sealed:                        # loop header
      φ ← empty Phi(B); incomplete[B][v] ← φ
    else if |preds(B)| == 1:
      return readVar(v, pred(B))            # no phi!
    else:
      φ ← empty Phi(B); curDef[v][B] ← φ    # break cycle
      for p in preds(B): φ.add(readVar(v, p))
      φ ← tryRemoveTrivialPhi(φ)            # collapse!
    curDef[v][B] ← φ; return φ
```

Blocks **seal** once all predecessors are known (loop headers seal after their back edge). `tryRemoveTrivialPhi` recursively replaces any `φ` whose operands are all itself or one value `v` with `v`. Cranelift, libFirm, and many bytecode/Wasm JITs use this directly; LLVM keeps Cytron-style IDF because later passes already require the Dominator Tree.

### 3.4 SSA Destruction (Out-of-SSA): Critical Edges, Lost-Copy & Swap

Hardware lacks `φ` and parallel copies. The naive rule — *"append `d ← sₖ` to the end of `Pₖ` and delete the `φ`"* — breaks in **three classic ways** (Briggs et al. 1998):

```text
  1. LOST-COPY PROBLEM
     loop: x ← φ(0:entry, x1:loop)
           x1 ← x + 1
           if x1 < n goto loop
     out:  return x           # wants OLD x, not x1!
     Naive x←x1 at latch makes out return n (not n-1).

  2. SWAP PROBLEM
     loop: x ← φ(a:entry, y:loop)
           y ← φ(b:entry, x:loop)
     Naive: x←y; y←x clobbers x before y reads it!
     No sequential order works without a temp register.

  3. CRITICAL-EDGE PROBLEM
     entry ──┬──▶ mid ──┐
             └──(crit)─▶▼ join (p ← φ(a:entry, z:mid))
     Copy in entry leaks to mid; in join clobbers z.
```

**Production Fixes & Sequentialization.** Two legal fixes handle critical edges: (1) **split the edge** with an empty trampoline block, or (2) LLVM's default **two-copy shadow scheme** (`phi-node-elimination`), writing a fresh shadow vreg `%9 = COPY %3` at predecessor bottom and reading `%1 = COPY %9` at target top. Separating top reads from bottom writes solves **lost-copy, swap, and critical edges** structurally — *until* coalescing merges a shadow across an unsplit critical edge, which requires an interference check or edge split (LLVM deleted `StrongPHIElimination` over this bug class).

To sequentialize a parallel copy `{d₁ ← s₁, …, dₙ ← sₙ}` (Boissinot et al., CGO 2009), model copies as a graph `s → d`. Every destination is distinct (in-degree ≤ 1), forming trees hanging off simple cycles:

```text
  Chain (n moves):    a ← b ← c   ⇒  emit a←b, b←c
  Cycle (n+1 moves):  a ← b       ⇒  break with tmp:
                      ▲   │          tmp←a, a←b, b←tmp
                      └───┘
```

Total cost is exactly **`n + c` moves** for `n` copies and `c` cycles (3 `mov`s for a 2-swap on arm64, which has no `xchg`). Boissinot's modern out-of-SSA computes SSA interference directly to form **phi congruence classes**, materializing copies only on genuine conflicts.

**The Chordal Graph Theorem.** Hack & Goos (2006) proved that strict SSA interference graphs are **chordal** (every cycle ≥ 4 has a chord), so chromatic number equals clique number: `χ(G) = ω(G) = MaxLive`. Optimal register assignment is `O(V + E)` greedy coloring in dominator-tree preorder; NP-hardness retreats into spilling and coalescing. HotSpot C1, Cranelift (`regalloc2`), and Go allocate directly on SSA, whereas LLVM and GCC destroy SSA beforehand and run four downstream copy-cleanup passes.

### 3.5 Memory Promotion (`mem2reg`), SROA & MemorySSA

Front ends stay simple by emitting stack `alloca`s + `load`/`store`. LLVM's **`mem2reg`** pass lifts promotable `alloca`s into SSA virtual registers via pruned IDF + renaming. A slot is promotable *only* if its address never escapes and it is loaded/stored whole; structs require **Scalar Replacement of Aggregates (SROA)** first (mirroring JVM C2's escape analysis + scalar replacement).

For escaped or heap memory, compilers build **MemorySSA**: a parallel SSA graph (`MemoryDef`, `MemoryUse`, `MemoryPhi`) placed by the exact same IDF engine over the same Dominator Tree (GCC `VDEF`/`VUSE`, C2 alias-sliced memory edges, Go `<mem>`). A loop load tagged `MemoryUse(liveOnEntry)` proves in `O(1)` that nothing inside the loop clobbers it.

With values and memory in SSA, classic passes become sparse worklists (detailed in [04. Dataflow Analysis & Classic Optimizations](04-dataflow-analysis-and-classic-optimizations.md)):
- **Sparse Conditional Constant Propagation (SCCP):** Optimistic lattice (`⊤ ⊐ const ⊐ ⊥`) with one cell per SSA value, meeting `φ` operands only across *executable* edges to fold unreachable branches.
- **Dead Code Elimination (DCE):** `O(V + E)` mark-and-sweep backwards from side-effecting roots along def-use edges.
- **Global Value Numbering (GVN):** Hash lookup on `(opcode, vn(op1), vn(op2))` — effective after canonicalization (`instcombine` rewriting `x * 4` → `x << 2`). Cranelift goes further with an **acyclic e-graph (`ægraph`)**, tracking equivalent forms simultaneously to dissolve pass-ordering conflicts.

---

## 4. In Production & Live Inspection

| System | IR / SSA Form | Merge Form | Destruction Point |
| :--- | :--- | :--- | :--- |
| **LLVM 22** | Pruned CFG SSA | Explicit `phi` | `phi-node-elim` (pre-RA) |
| **HotSpot C2** | Sea of Nodes | Typed `Phi` | Post-GCM (`PhaseCFG`) |
| **V8 Turboshaft** | CFG SSA | Block params | Back-end lowering |
| **MLIR / Cranelift** | Multi-level / CFG | Block params | Dialect / `regalloc2` |

*(Go 1.26 uses CFG SSA with explicit `Phi` destroyed in `regalloc`; GCC uses GIMPLE SSA + virtual ops destroyed at `out_of_ssa`.)*

**Measured Costs.** In LLVM `-O2` on a 40k-line C file, `DominatorTreeAnalysis` takes **2.9%** of optimizer wall time and `PostDominatorTreeAnalysis` **1.1%** — low because passes maintain the tree incrementally. On HotSpot (`-XX:+CITime`), C2 compiles 5.5× slower per bytecode byte than C1 (emitting 4.4× bytecode size vs C1's 16.1× due to C1's tier-3 profiling counters), with `IdealLoop` consuming >50% of C2 optimization time and Sea-of-Nodes' `Scheduler` adding a dedicated 6–7% bill.

**Live Inspection Commands.** Watch SSA construction, dominance, destruction, and bytecode CFGs firsthand:

```bash
# 1. Emit unoptimized LLVM IR (alloca-based, no phis)
clang -O0 -Xclang -disable-O0-optnone -S -emit-llvm \
  -fno-discard-value-names f.c -o f.ll

# 2. Construct SSA via mem2reg & inspect DomTree/DF/MemSSA
opt -passes=mem2reg -S f.ll -o f.ssa.ll
opt -passes='print<domtree>'     -disable-output f.ll
opt -passes='print<domfrontier>' -disable-output f.ll
opt -passes='print<memoryssa>'   -disable-output f.ssa.ll

# 3. Inspect optimized IR & per-pass diffs
clang -O1 -S -emit-llvm -fno-discard-value-names f.c
opt -passes='default<O2>' -print-changed=diff f.ll

# 4. Watch SSA die into shadow COPYs in MachineIR
llc -O0 -stop-after=phi-node-elimination f.ssa.ll -o -

# 5. Visual SSA browser (Go) & JVM CFG StackMapTable
GOSSAFUNC=Sum3 go build ./...  # writes ./ssa.html
javap -c -v -p Sum3.class      # bytecode + StackMapTable
```

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

| Production Symptom | Root Cause & Fix |
| :--- | :--- |
| `Instruction does not dominate all uses!` | Pass broke SSA invariant (S2) by moving a def past a use; verify dominance before splicing. |
| Loop right on iter 1, wrong on iter 2+ | Renaming used wrong stack top on non-defining pred, or lost-copy overwrote exit's `φ` value. |
| Two vars become equal after loop | Swap problem: parallel `φ` copies sequentialized without breaking cycle via temp. |
| Miscompile at `-O2` only | Coalesced a shadow register across an unsplit critical edge; split edge or check interference. |
| Sudden stack spills after GVN/LICM | SSA passes extended live ranges across calls (callee-saved `str`/`ldr`); check pressure. |
| Hot Java method runs interpreted | Exceeded `HugeMethodLimit` (8,000 bytecodes) or C2 `MaxNodeLimit` (80,000); split method. |

**Gotchas & Boundaries:**
- **Stale debug & deopt maps:** Renaming erases source variable names, so compilers track mappings separately (`llvm.dbg.value`/debug records, Go's `name` maps, HotSpot `ScopeDesc`). Forgetting to update them on coalescing makes debuggers lie — and on a JIT, corrupts deoptimization state.
- **Bitcode is not an interchange format:** LLVM `.bc` shrinks large `.ll` files 6–7.7×, yet is *larger* than `.ll` on tiny 6-line functions (abbreviation table overhead) and breaks across major IR semantic shifts (typed pointers, lifetime intrinsics). Treat `.bc` strictly as a build artifact.
- **When NOT to build an optimizing SSA IR:** Baseline and template JITs (V8 Liftoff, HotSpot's template interpreter, copy-and-patch compilers) skip mid-level IR entirely, trading 2–5× peak throughput for 10–100× faster startup. Tiered engines buy both at different heat levels (see [08. Interpreters, Bytecode VMs & JIT Compilers](../04-runtimes-jit-and-gc/08-interpreters-bytecode-vms-and-jit-compilers.md)).
- **Dynamic proxies blind static call graphs:** Framework proxies (Spring `@Transactional`/`@Async`) route through reflection, blinding static analyzers and turning JIT call sites megamorphic; Ahead-of-Time (AOT) caches (JDK 24–26) and GraalVM `RuntimeHints` exist to restore those missing edges.

---

## 6. 60-Second Cheat Sheet

- **IR Waist (`M × N → M + N`):** Compilers run 3–5 IR tiers (High → Mid → Low) because no single IR preserves source semantics and exposes machine detail simultaneously.
- **Structural Choice:** Quadruples/intrusive lists beat triples for code motion; CFG-based SSA (LLVM IR, V8 Turboshaft) beats Sea of Nodes (HotSpot C2) when side effects pin most operations and cache locality/compile speed matter.
- **MLIR Progressive Lowering:** Dialects + regions let ML/GPU compilers (Triton, IREE, Mojo) tile and fuse tensors *before* lowering to LLVM IR's scalar/pointer model.
- **SSA's Two Rules:** Single static definition (`O(N)` def-use) + **dominance** (`def(v)` dominates all uses / `pred_k` for `φ`) — dominance is what makes hoisting and GVN sound.
- **Phi = Edge Parallel Copy:** All `φ`s at block head execute simultaneously on the incoming edge (block arguments make this syntactic).
- **Construction:** Cytron places minimal `φ`s at `IDF(defs(v))` (where `DF(header) = {header}`) and renames in a single **dominator-tree** preorder walk; Braun et al. (2013) builds pruned SSA in one pass with zero dominators.
- **Destruction & Allocation:** Naive out-of-SSA fails on lost-copy, swap, and critical edges; fix with edge splitting or two-copy shadows + `n + c` cycle sequentialization. Strict SSA interference graphs are chordal (`χ = ω = MaxLive`), making coloring linear.
- **Memory Bridge:** `mem2reg` + SROA promote non-escaping stack `alloca`s into SSA registers; MemorySSA tracks remaining heap/escaped effects with the same IDF engine.

---

← [02. Type Systems & Type Inference](../01-frontend-and-types/02-type-systems-and-type-inference.md) · [Index](../README.md) · Next: [04. Dataflow Analysis & Classic Optimizations →](04-dataflow-analysis-and-classic-optimizations.md)
