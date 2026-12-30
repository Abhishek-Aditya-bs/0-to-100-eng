← [05. Loops, Inlining, Alias & Escape Analysis](../02-middle-end-ir-and-optimizations/05-loops-inlining-alias-and-escape-analysis.md) · [Index](../README.md) · Next: [07. Instruction Scheduling, Peephole & ABIs →](07-instruction-scheduling-peephole-and-abis.md)

# 06. Instruction Selection and Register Allocation

> **Every middle-end pass gets to pretend the CPU has infinite registers, uniform three-address operations, and no encoding limits. In the back end, the pretending stops: instruction selection covers the graph with real target tiles, and register allocation packs the resulting live values into K physical registers — or rewrites your program with stack spills until they fit.**

## 1. The Engineering Problem

Middle-end optimizations (Chapters 04–05) deliberately create work for the back end: Static Single Assignment (SSA) multiplies value names, while Global Value Numbering (GVN), Loop-Invariant Code Motion (LICM), and inlining stretch live ranges to avoid recomputation. The back end must turn that abstract Intermediate Representation (IR) into legal, fast machine code under hardware limits that vary wildly by Instruction Set Architecture (ISA).

Two concrete measurements show what is at stake:

- **Instruction selection:** Compiling `void inc(int *a, long i) { a[i] += 1; }` at `-O2` produces **1** instruction on x86-64 (`add dword ptr [rdi + 4*rsi], 1`), **3** with GCC on AArch64 (`ldr`/`add`/`str` using scaled `[x0, x1, lsl 2]`), and **4** with Clang on AArch64 (materializing `lsl x8, x1, #2` separately because the address node has two uses and fails Clang's `hasOneUse()` fold heuristic).
- **Register allocation:** Handing the *exact same* LLVM IR for a ChaCha20 block (16 live 32-bit state words) to `llc` across three targets yields **0** spill memory operations on AArch64 (~29 allocatable General-Purpose Registers (GPRs), 156 instructions), **17** spills on x86-64 (~15 GPRs, 178 instructions), and **71** spills on i386 (~6 GPRs, 229 instructions).

These two phases cannot be done earlier (the middle end must stay portable and cannot know ISA legality or register pressure), and they couple tightly. Fusing a multiply and add into AArch64 `madd` saves an instruction but demands three live inputs instead of two; selecting x86 two-address `imul edi, esi` clobbers `edi` and forces register copies. Worse, register allocation is rarely free at compile time — in HotSpot, it consumes **27% of C1** and **24% of C2** total compilation time, the single largest phase in the back end.

## 2. The Mental Model in One Picture

```text
  SSA IR (infinite virtual regs, generic ops)
     |
     v
  +----------------------------------------------------+
  | 1. INSTRUCTION SELECTION  (Tree / DAG Tiling)      |
  |    Legalize types/ops -> Match target tiles        |
  |    Emit Machine IR (target opcodes, virtual regs)  |
  +-------------------------+--------------------------+
                            |
                            v
  +----------------------------------------------------+
  | 2. LIVENESS & INTERFERENCE / LIVE INTERVALS        |
  |    Backward dataflow -> live ranges (with holes)   |
  |    Simultaneous liveness -> conflict edges         |
  +-------------------------+--------------------------+
                            |
                            v
  +----------------------------------------------------+
  | 3. REGISTER ALLOCATION  (K physical regs + ABI)    |
  |    Color graph / Sweep intervals / Greedy split    |
  |    Coalesce MOVs | Rematerialize | Spill to stack  |
  +-------------------------+--------------------------+
                            |
                            v
  Physical-register Machine IR -> Scheduling (Ch. 07)
```

Instruction selection asks *"which machine shapes cover this IR graph at minimum cost?"* Register allocation asks *"how do we pack the resulting live values into K physical registers while obeying Application Binary Interface (ABI) walls?"* Together they form the bridge from abstract semantics to silicon.

## 3. How It Actually Works

### 3.1 Tree Tiling: Maximal Munch vs. BURS Dynamic Programming

An expression tree can be covered by a grammar of target **tiles** (machine instruction patterns) whose typed holes are **nonterminals** such as `reg` (register), `imm` (legal immediate), `shf` (shifted register), `adr` (addressing mode), and `stm` (statement). Zero-cost **chain rules** (like `adr → ADD(reg, shf)`) model free hardware addressing modes, while non-zero chain rules (`reg → imm` via `MOV`, cost 1) price materializing an operand into a register.

**Maximal munch** walks the tree top-down, greedily choosing the largest matching tile at each node and recursing into its holes (`O(n · |T|)` time). It is simple and fast, but only *locally* optimal. On x86-64, consider `4*x + 5` (or indexed load `*(base + 4*i + 8)`):

```text
  x86-64 Tree: LOAD(ADD(ADD(base, MUL(i, 4)), 8))

          LOAD             Two covers for 4*x + 5:
           |
          ADD  <- disp 8   Cover A (Maximal Munch):
         /   \               lea eax, [4*rdi + 5]
       ADD    C8             1 insn | 7 B | 3 cyc (p1)
      /   \
   base   MUL  <- scale 4  Cover B (Split Tiles):
         /   \               shl edi, 2 ; add edi, 5
        i     C4             2 insns | 6 B | 2 cyc (4p)

  1 x86 tile covers all 7 LOAD nodes (adr = cost 0):
    mov eax, [rdi + 4*rsi + 8]
```

For memory loads, absorbing base + scaled index + displacement into one zero-cost `adr` nonterminal is an unambiguous win. For `4*x + 5`, however, a 3-component x86 `lea` has **3-cycle latency** and dispatches only to port 1 on Skylake-class cores, whereas `shl` + `add` takes 2 cycles across 4+ ports. Maximal munch cannot see that — **the cost model matters more than the search**.

**Optimal Tree Dynamic Programming (Aho–Johnson, 1976)** fixes greedy missteps in linear time `O(n · |T|)` by computing the minimum cost of producing every node `n` as every nonterminal `N` bottom-up, closing over chain rules at each node, then emitting tiles top-down:

```text
  cost[n][N] = min over rules r (lhs = N) matching n of:
                 cost(r) + sum( cost[hole_i][NT_i(r)] )
```

Filling the DP table for the duplicated tree of AArch64 `a[i] += 1` produces the exact 3-instruction cover GCC emits (`ldr`, `add`, `str`):

| Tree Node | `reg` | `shf` | `adr` |
|---|---|---|---|
| `SHL(i, 2)` | 1 (`lsl`) | **0 (free)** | — |
| `ADD(a, shf)` | 1 (`add`) | — | **0 (free)** |
| `LOAD(adr)` | **1 (`ldr`)** | — | 1 |
| `ADD(load, 1)` | **2 (`add #1`)** | — | — |
| `STORE(adr', add)` | — | — | `stm`: 1+0+2 = **3** |

**Bottom-Up Rewrite Systems (BURS)** (Pelegrí-Llopart & Graham; **BURG** and table-free **IBURG**) move the DP offline to *compile-compile time*. By normalizing relative cost vectors so states stay finite, a generator precomputes transition tables `table[op][stateL][stateR] → state`, reducing runtime labeling to one array lookup per node. HotSpot C2's Architecture Description Language Compiler (ADLC) does exactly this: it compiles `aarch64.ad` (~600 scalar + 450 vector `instruct` rules carrying `match(...)`, `ins_cost(...)`, and `ins_pipe(...)`) and `x86.ad` (~1,240 rules, including 5-node read-modify-write `incI_mem`) into a deterministic finite automaton (`ad_aarch64_dfa.cpp`).

### 3.2 DAG Tiling, SelectionDAG vs. GlobalISel, ISLE & ISA Trade-offs

Real basic blocks are **Directed Acyclic Graphs (DAGs)** because CSE/GVN shares common subexpressions. A shared node `s` forces a global choice: **duplicate** `s` into each consumer's zero-cost tile, or **materialize** `s` once into a register. Because `k` shared nodes create `2^k` interacting choices, **optimal DAG tiling is NP-complete** (Aho–Johnson–Ullman, 1977). Production compilers use heuristics: split the DAG into trees at shared nodes (HotSpot C2's `Matcher::find_shared`), duplicate only under a local predicate (Clang's `isWorthFoldingAddr` checks `V.hasOneUse()` or `-Os`), or use linear-time relaxation like NOLTIS (99.7% optimal vs. Integer Linear Programming (ILP), ~5.1% smaller code, rarely shipped due to complexity).

Modern compilers implement selection through four distinct architectures:

```text
  LLVM SelectionDAG (per-BB)    LLVM GlobalISel (fn-wide)
  --------------------------    -------------------------
  LLVM IR -> Build SDNodes      LLVM IR -> IRTranslator
          -> DAGCombine #1              -> generic MIR
          -> Legalize Types             -> Legalizer
          -> Combine #2                 -> RegBankSelect
          -> Legalize Ops               -> InstructionSel
          -> Combine #3                 -> target MIR
          -> TableGen Select
          -> Schedule -> MIR
```

- **LLVM `SelectionDAG`:** Runs per basic block and destroys the DAG at block boundaries. TableGen compiles `.td` `Pat<` rules sorted by complexity into an interpreted matcher bytecode with C++ `OPC_CheckPredicate` escapes — effectively maximal munch. At `-O0`, **FastISel** macro-expands simple instructions and bails out to SelectionDAG on hard ones.
- **LLVM `GlobalISel`:** Operates function-wide on Generic Machine IR (`G_ADD`, `G_LOAD`, low-level types `s32`/`p0`). Eliminating per-block `SDNode` construction yields ~19% faster `-O2` compile times and enables cross-basic-block selection. Explicit `RegBankSelect` prices cross-bank moves (e.g., AArch64 `__builtin_popcountl` crossing GPR→FPR→GPR via `fmov`/`cnt`/`uaddlv`/`fmov` on CPUs lacking `FEAT_CSSC`). It defaults only at AArch64 `-O0` while achieving code-quality parity with SelectionDAG.
- **Cranelift ISLE:** A statically-typed declarative term-rewriting Domain-Specific Language (DSL) used for both mid-end e-graph rewrites and target lowering. Unlike LLVM TableGen or Go's ordered `.rules` files, ISLE detects rule overlap at build time and enables Satisfiability Modulo Theories (SMT) functional verification (Crocus).
- **GCC RTL `combine` & single-pass TPDE:** GCC keeps Register Transfer Language (RTL) matched to `define_insn` templates at all times; `combine` merges 2–4 instructions and queries `recog()`. At the speed extreme, single-pass frameworks like TPDE fuse selection, allocation, and encoding to compile 8–24× faster than LLVM `-O0`.

| Selector Concern | x86-64 (CISC) | AArch64 (RISC) |
|---|---|---|
| Operand form | 2-addr (clobbers dst) | 3-addr non-destructive |
| ALU memory ops | Yes (`add [m], 1`) | Load/store only |
| Constants / Imms | `movabs` (1 insn) | 12-bit imm; 4× `movk` or 1 bitmask |
| Special tiles | `lea`, `cmov`, APX 32r | `madd`, `ubfx`, `csel`, `ldp` |

Two subtle encoding facts dominate real code: AArch64's 32-bit fixed word caps `ADD` immediates at 12 bits (optionally shifted by 12), turning `x + 100000` into two adds, yet its 13-bit rotated-bitmask encoding materializes repeating masks like `0x5555555555555555` in a single `orr` instruction. For Single Instruction Multiple Data (SIMD), arithmetic tiles are trivial — **shuffles** are the hard part (LLVM precomputes optimal permutation tables via `llvm-PerfectShuffle`), and vector widths keep shifting across Graviton/AVX10 generations.

### 3.3 Liveness, Interference Graphs & Chaitin–Briggs / IRC Coloring

Register allocation begins with backward **liveness analysis** (Chapter 04):

```text
  OUT[B] = union { IN[S] : S in succs(B) }
  IN[B]  = use[B] union ( OUT[B] - def[B] )
```

A **live range** is the exact set of Control-Flow Graph (CFG) program points where a value is live — including **holes** (e.g., inside a loop or across an untaken branch arm where the value is dead). Two live ranges `d` and `u` **interfere** iff `d` is live-*out* of the instruction defining `u` (`d ≠ u`). Checking at instruction *exit* rather than entry lets a dying input share a physical register with the newly defined output (unless the target marks the output **early-clobber**, meaning it writes before reading all inputs).

Assigning `K` registers without spilling is equivalent to **graph K-coloring** of the interference graph — which Chaitin et al. (1981) proved **NP-complete** for `K ≥ 3` because *every* undirected graph is the interference graph of some program. Production graph-coloring allocators keep both a triangular bit matrix (`O(1)` edge queries, `n²/16` bytes — ~1 MB for 4,000 virtuals) and adjacency vectors (`O(deg)` traversal). In HotSpot C2, computing liveness (30%) and building the interference graph (22%) dwarf simplify (3%) and select (4%).

**Chaitin–Briggs** with **George–Appel Iterated Register Coalescing (IRC)** solves coloring and copy elimination (`MOV`s left by SSA destruction, two-address ops, and ABI glue) in an iterative loop:

```text
  +--------------------------------------------------+
  | BUILD: liveness -> interference graph + moves    |
  +------------------------+-------------------------+
                           v
  +--------------------------------------------------+
  | SIMPLIFY: push non-move node with deg < K        |<-+
  +------------------------+-------------------------+  |
                           v (none left)                |
  +--------------------------------------------------+  |
  | COALESCE: merge (a,b) if Briggs OR George passes |--+
  +------------------------+-------------------------+  |
                           v (no safe merge)            |
  +--------------------------------------------------+  |
  | FREEZE: drop moves on low-deg node -> retry      |--+
  +------------------------+-------------------------+  |
                           v (none to freeze)           |
  +--------------------------------------------------+  |
  | POTENTIAL SPILL: push min(cost/deg) optimistically|-+
  +------------------------+-------------------------+
                           v (graph empty)
  +--------------------------------------------------+
  | SELECT: pop & color (else mark ACTUAL SPILL)     |
  +------------------------+-------------------------+
                           v (if any actual spill)
  +--------------------------------------------------+
  | REWRITE: insert spill load/store -> back to BUILD|
  +--------------------------------------------------+
```

Three mechanisms make IRC work in practice:

- **Optimistic coloring (Briggs):** Chaitin spilled immediately whenever all remaining nodes had `deg ≥ K` — spilling a 4-cycle `C4` at `K = 2` even though `C4` is 2-colorable. Briggs pushes the best spill victim onto the stack anyway; because neighbors can share colors, it often colors cleanly at `SELECT` (cutting spills 10–20%):

```text
  C4 graph (K = 2, all deg = 2):   a --- b
                                   |     |
                                   d --- c
  Chaitin: stuck -> spills immediately!
  Briggs:  optimistic push a -> pop c(R0), d(R1), b(R1)
           -> pop a: neighbors={R1,R1} -> a gets R0!
```
- **Conservative coalescing:** Aggressive merging raises node degrees and triggers spills. **Briggs' test** merges `(a, b)` only if the merged node has `< K` significant neighbors (`deg ≥ K`). **George's test** merges `(a, b)` if every neighbor `t` of `a` either already interferes with `b` or has `deg(t) < K` — essential when `b` is a high-degree precolored ABI register. Disabling coalescing on a 6-instruction rotating loop added 4 `mov`s and slowed runtime by **47%**.
- **Freeze:** When `SIMPLIFY` and `COALESCE` both stall solely because low-degree nodes are move-related, `FREEZE` abandons one node's copies so simplification resumes without premature spilling.

### 3.4 SSA-Based Register Allocation & Linear Scan

Chaitin's NP-completeness relies on non-SSA programs where different paths define different variables flowing to the same use. Under **strict SSA form** (every definition dominates all its uses), Hack, Grund, and Goos (2006) proved that the interference graph is **chordal** (every cycle of length ≥ 4 has a chord). For chordal graphs:

```text
  chromatic num  chi(G) = clique num  omega(G) = MaxLive
  elim order     = rev. post-order of Dominator Tree
  coloring time  = O(|V| + |E|), zero backtracking
```

This cleanly **decouples spilling from coloring**: (1) spill until peak simultaneous liveness `MaxLive ≤ K` everywhere — using Belady's MIN generalized to CFGs via furthest-next-use distance (Braun & Hack, cutting executed spill loads by 54–58% and stores by 42–61%); (2) color in dominance order (guaranteed to succeed with zero restarts); (3) coalesce phi copies best-effort. Spilling and coalescing remain NP-hard, which is why most compilers adopt the practical takeaway: **keep SSA intact into allocation** instead of destructing first.

**Linear Scan** (Poletto & Sarkar, 1999) avoids building an interference graph altogether — critical for Just-In-Time (JIT) compilers with strict compile-latency budgets. Number instructions linearly, represent each value by its span `[first def, last use]`, sort by start point (`O(N log N)`), and sweep once maintaining an `active` list sorted by end point (`O(N log K)` sweep, `O(N)` memory):

```text
  for interval i in increasing start order:
    expire active intervals with end < i.start  (free reg)
    if |active| == K:
      evict interval in active U {i} with FURTHEST end
    else:
      assign free reg to i; insert into active
```

Flattening a CFG diamond (`B0 -> B1 | B2 -> B3`) into one contiguous interval over-approximates liveness across untaken branches:

```text
  pt:   1   2   3   4   5   6   7   8   9
        |--B0---------| |-B1-| |B2| |-B3--|
  v1    *-----------------------|
  v2        *---------------------------|
  v3            *-------|
  v4                    *:::::::*---|
                        ^  hole ^
   True live range: v4 is dead on the untaken arm.
   Naive interval [5..8] blocks a reg across the hole!
```

Modern JIT allocators close this gap with **lifetime holes** (intervals as lists of disjoint ranges, Traub et al.), **interval splitting** at loop/call boundaries (Wimmer & Mössenböck, VEE 2005 — HotSpot C1), and **SSA-based linear scan** (Wimmer & Franz, CGO 2010 — GraalVM, Ruby ZJIT). On HotSpot compiling `javac`, C1's linear scan compiles **5.9× faster per bytecode** than C2's graph coloring, trading ~19% runtime speed on register-hungry loops — ideal for tier-1/tier-3 code with short half-lives.

### 3.5 LLVM Greedy Allocator, Rematerialization, Aliasing & ABI Constraints

LLVM's default **`RegAllocGreedy`** skips graph coloring in favor of a priority queue over live ranges ordered by length-normalized, frequency-weighted spill weight:

```text
  weight(v) = sum( freq(B) * op_weight ) / size(v)
```

Production allocators replace the textbook `10^depth` loop guess with `BlockFrequencyInfo` (branch probabilities or Profile-Guided Optimization (PGO)). Each live range progresses through `assign → evict (lower-weight tenant) → split (at cold block/loop edges) → spill`, backed by `tryLastChanceRecoloring` and CFG-wide `SpillPlacement` (using Hopfield-network relaxation to hoist stores/reloads outside hot loops):

```text
  Live-range splitting around a hot loop:
  BEFORE:  v  |---------------- LOOP ----------------|
  AFTER:   v1 |--| (reg)   store before loop
           v2    |------ LOOP ------| (stack slot)
           v3                       |--| (reg, reload)
```

Three hardware and ABI realities shape every real allocator:

- **Rematerialization:** Recomputing an integer constant (`mov`), PC-relative address (`adrp`+`add`), or frame address (`add xN, sp, #off`) costs less than a spill store+reload. LLVM multiplies rematerializable ranges' spill weight by **0.5×** so they are "spilled" (recomputed) first, saving physical registers for non-rematerializable loads and call results.
- **Register classes & sub-register aliasing:** Physical registers overlap as **register units** rather than independent slots:

```text
  x86-64 RAX (64-bit) register-unit aliasing:
  |<-------------------- RAX (64b) -------------------->|
  |          32 bits          |<------ EAX (32b) ------>|
  |                           |  16b  |<--- AX (16b) -->|
  |                           |       | AH(8b) | AL(8b) |
```

Assigning `EAX` aliases `RAX`, `AX`, `AH`, and `AL` (and on AArch64, `W0` aliases low 32 bits of `X0`, while `V8`–`V15` are callee-saved in their **low 64 bits only** — storing a 128-bit vector there silently clobbers the upper half!). Allocators track conflicts at register-unit granularity.
- **Calling convention & preference hints:** Arguments (`x0`–`x7` on AArch64; `rdi`..`r9` on x86-64 System V) and return values arrive precolored. Every function call clobbers all **caller-saved** registers, adding interference edges from every value live across the call to every caller-saved register. Values surviving calls prefer **callee-saved** registers (10 GPRs on AArch64; 6 GPRs and **0** vector regs on x86-64). Saving the *first* callee-saved register costs ~1.2 ns (creating a stack frame); the next 8 cost only ~0.19 ns combined — which is why **shrink wrapping** (`-fshrink-wrap`) pushes prologue saves off early-exit paths. Conversely, HotSpot's compiled Java ABI has **zero callee-saved registers** so Garbage Collection (GC) `OopMap`s and deoptimization `ScopeDesc`s can find every live reference at fixed stack offsets during safepoints.

## 4. In Production & Live Inspection

| System | Instruction Selector | Register Allocator | Key Design Choice |
|---|---|---|---|
| LLVM 23 | `SelectionDAG` / `GlobalISel` | `RegAllocGreedy` | Priority queue, split, MLGO eviction |
| GCC 16 | RTL `combine` (`recog`) | IRA + LRA | Regional Chaitin-Briggs + constraint fixup |
| HotSpot C2 | ADLC BURS DFA (`.ad`) | `PhaseChaitin` | Optimistic coloring, 0 callee-saved |
| HotSpot C1 | LIR matcher | Wimmer Linear Scan | SSA intervals + holes, 5.9× faster |
| Cranelift | ISLE + Crocus SMT | `regalloc2` | Backtracking on SSA intervals (IonMonkey) |
| V8 / Go | TurboFan / `.rules` | Linear Scan / Greedy | Fast 1-pass (Maglev) / 4 desired-reg hints |

LLVM's four built-in allocators on the same 120-function AArch64 suite and ChaCha20 kernel illustrate the compile-time vs. quality curve cleanly:

| Allocator | RA Time (% `llc`) | Suite Spills | ChaCha20 (ns/blk) |
|---|---|---|---|
| `fast` | 9.2 ms (1.5%) | 7,174 | 150.8 (47 spills) |
| `basic` | 21.1 ms (3.6%) | 2,138 | 120.3 (12 spills) |
| `greedy` | 47.1 ms (7.7%) | 1,328 | 119.0 (0 spills) |
| `pbqp` | 269.7 ms (32.0%) | 1,546 | 123.1 (6 spills) |

Notice two surprises: Partitioned Boolean Quadratic Programming (`pbqp`) spends **5.7×** more time than `greedy` yet emits worse code because its solver heuristic trails 15 years of greedy tuning; and `fast`'s 5,846 extra spill instructions slow downstream passes enough that total `llc` wall time barely improves. Google's **MLGO** improves `RegAllocGreedy` by replacing only the *eviction heuristic* with a learned policy (+0.3–1.5% datacenter QPS) while keeping all correctness logic hand-written.

**Live Inspection Commands:**

```bash
# 1. Inspect IR shape & MIR right after ISel
clang -O2 -S -emit-llvm -o fn.ll fn.c
opt -O2 -S fn.ll -o opt.ll   # inspect IR shape pre-ISel
llc -O2 -stop-after=finalize-isel fn.ll -o -

# 2. Report spills/reloads & debug regalloc (assertions)
clang -O2 -Rpass-analysis=regalloc -c fn.c
llc -O2 -debug-only=regalloc fn.ll -o /dev/null

# 3. Watch GCC RTL combine fail to match a CISC tile
gcc -O2 -S -fdump-rtl-combine-details -o /dev/null fn.c
grep -n "Trying\|Failed to match" fn.c.*.combine

# 4. Separate middle-end pressure from allocator issues
llc -O2 -mtriple=aarch64-linux-gnu fn.ll -o a64.s
llc -O2 -mtriple=x86_64-linux-gnu  fn.ll -o x64.s
objdump -d ./app | grep -cE '(str|ldr|stp|ldp).*\[sp'

# 5. Hardware ground truth & HotSpot JIT inspection
perf stat -e cycles,instructions,ld_spec,st_spec ./app
java -XX:+CITime -XX:+UnlockDiagnosticVMOptions \
     -XX:+PrintIntrinsics -jar app.jar
```

Step 4 is the decisive diagnostic: re-target identical `.ll` IR to AArch64 (29 GPRs) and x86-64 (15 GPRs). If spills vanish on AArch64, the culprit is middle-end `MaxLive` pressure (shorten live ranges or shrink the loop body); if it spills on both, check precolored constraints or inline assembly clobbers.

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

**Spilling is not automatically slow — measure cycles, not `str` instructions.** On an Out-of-Order (OoO) core, a latency-bound multiply-chain loop absorbed **+79 spill operations per iteration** with only **+0.6% cycle overhead** (IPC jumped from 1.58 to 2.12 as spills executed in the shadow of multiplies and hit ~4–5 cycle store-to-load forwarding). By contrast, a throughput-bound addition loop slowed **2.45× (+145%)** under +106 spill ops because load/store ports saturated. Similarly, a 3× instruction-count win from hardware `cnt` over hand-written SWAR popcount produced **0% wall-time gain** once DRAM-bound.

Common back-end failure modes and fixes:

- **Wrong-code at `-O2` only:** Interference computed at instruction start rather than exit, or a missing early-clobber constraint on an instruction that writes output before reading all inputs.
- **Allocator infinite spill loop:** Naive spill rewrites create tiny new live ranges that get re-spilled endlessly; allocators must mark freshly split spill temps as unspillable.
- **"Ran out of registers" compile error:** Too many fixed precolored constraints on one instruction (e.g., x86 `div` pinning `rax`/`rdx` alongside wide inline-`asm` clobber lists).
- **Performance cliff after inlining or LICM:** Raising `MaxLive` past available callee-saved registers (e.g., >10 cross-call live values on AArch64) triggers a sudden spill cliff; fix with pressure-aware brakes or by inlining the callee to delete the call wall.
- **Silent intrinsic or addressing-mode loss:** Missing `-march=x86-64-v3` turns `popcnt` into 19 SWAR instructions; a boxed/escaping Java `IntVector` falls back 20–100× to interpreted code; JVM heaps above 32 GB lose zero-shift compressed-oop addressing modes on every field access.
- **Stale debugger or JIT deopt values:** Spilling or splitting a value without updating DWARF location lists or HotSpot `ScopeDesc` records corrupts stack inspection and uncommon traps.

**When not to over-optimize:** Skip ILP/Unison-style exact joint solvers (minutes per function for ~3% gains) outside DSP/safety-critical niches. Do not manually reuse source variables "to help the allocator" (SSA webs made that obsolete decades ago), and never chase assembly spill counts before `perf stat` proves port or critical-path pressure.

## 6. 60-Second Cheat Sheet

- **Instruction selection is graph covering:** Optimal **tree** tiling is linear-time DP (`O(n)`, precompiled offline via BURS/ADLC); optimal **DAG** tiling is NP-complete because shared nodes force `2^k` duplicate-vs-materialize choices (`hasOneUse()`).
- **Selector evolution:** LLVM `SelectionDAG` is per-block maximal munch; `GlobalISel` uses function-scoped generic MIR with explicit `RegBankSelect` (~19% faster `-O2`); Cranelift **ISLE** adds build-time overlap checks and SMT proofs.
- **CISC vs. RISC in selectors:** x86-64 folds memory operands into ALU tiles (`add [m], 1`) and `lea`, while paying 2-address copy costs; AArch64 gives 3-address non-destructive ops and `madd`, but fixed 32-bit encodings cap immediates at 12 bits.
- **Graph coloring (Chaitin–Briggs + IRC):** Interference is checked at instruction *exit*. Briggs' optimistic stack avoids unnecessary spills (like `C4` at `K=2`); conservative Briggs/George coalescing deletes `MOV`s without raising spill pressure; `FREEZE` breaks move deadlocks.
- **SSA chordality:** Strict SSA interference graphs are chordal, so `χ(G) = ω(G) = MaxLive` and dominance-order coloring is linear — cleanly separating Belady/furthest-next-use spilling from guaranteed-success coloring.
- **Linear scan & LLVM Greedy:** JITs (HotSpot C1, V8, Go) use `O(N log N)` linear scan with lifetime holes and splitting for bounded latency; LLVM `RegAllocGreedy` prioritizes frequency/length weights, splits ranges, and **rematerializes** cheap constants/addresses (`0.5×` weight).
- **ABI walls & reality checks:** Calls kill all caller-saved regs (HotSpot has 0 callee-saved regs for GC/deopt); verify spills are actually bottlenecking with `perf stat` and cross-target `llc` retargeting before touching code.

---
← [05. Loops, Inlining, Alias & Escape Analysis](../02-middle-end-ir-and-optimizations/05-loops-inlining-alias-and-escape-analysis.md) · [Index](../README.md) · Next: [07. Instruction Scheduling, Peephole & ABIs →](07-instruction-scheduling-peephole-and-abis.md)
