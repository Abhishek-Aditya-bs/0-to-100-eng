← [07. Instruction Scheduling, Peephole & ABIs](../03-backend-and-codegen/07-instruction-scheduling-peephole-and-abis.md) · [Index](../README.md) · Next: [09. Garbage Collection & Modern JVM Collectors →](09-garbage-collection-and-modern-jvm-gcs.md)

# 08. Interpreters, Bytecode VMs & JIT Compilers

> **A modern Virtual Machine (VM) is a profiler, a gambler, and an undo log wrapped around your code.** Interpreters trade peak speed for instant startup, portability, and safety; Just-In-Time (JIT) compilers recover — and often beat — native static code by speculating on runtime facts that Ahead-Of-Time (AOT) compilers cannot know, backed by a reversible deoptimization receipt when those bets fail.

## 1. The Engineering Problem

A static AOT compiler (like `gcc` or `rustc`) must emit one binary that is correct for *every* possible execution. In dynamic or heavily abstracted runtimes — Java services full of interfaces and proxies, JavaScript objects shaped at runtime, or Python arithmetic — the facts that unlock optimization do not exist at build time:

- **Call targets:** `strategy.quote(order)` could statically hit ten implementations; in this deployment it hits one 100% of the time.
- **Types and shapes:** JavaScript `a + b` or `obj.x` could mean anything statically, yet at one hot line it almost always sees one layout.
- **Cold regions:** Null checks, `if (log.isDebugEnabled())`, and error paths rarely fire, yet AOT must preserve them and their register pressure.

Pure interpretation avoids build-time target lock-in and starts instantly, but pays a 10–400× dispatch and representation tax. On the same 20M-iteration arithmetic loop (`s += i * 3`), native C runs at **0.70 ns/iter (2.06 cycles)**, while a naive boxed Abstract Syntax Tree (AST) walker hits **280 ns/iter (400×)**.

Eagerly compiling 15,000 classes before `main()` wrecks startup latency and still cannot speculate. Production VMs bridge both extremes with a **tiered runtime**: start interpreting, measure hotness and types, and promote hot code through progressively stronger compilers.

## 2. The Mental Model in One Picture

Every mainstream runtime — OpenJDK HotSpot, Google V8, WebKit JavaScriptCore, .NET RyuJIT, and Android Runtime (ART) — runs a variation of this speculate-guard-recover loop:

```text
  Source (.java / .js / .py)
       │  cheap front-end (javac / parser)
       ▼
  Portable Bytecode (verified, compact, inspectable)
       │
       ▼
  ┌────────────────────────────────────────────────────┐
  │ TIER 0 · Interpreter (Sensor Array)                │
  │  Instant start · 10-100× off peak                  │
  │  Counts calls & loop back-edges; records types     │
  └─────────────────────────┬──────────────────────────┘
                            │ ~10² calls (warm)
                            ▼
  ┌────────────────────────────────────────────────────┐
  │ TIER 1 · Baseline JIT (C1 / Sparkplug / Maglev)    │
  │  Fast compile (~µs-ms) · 2-5× off peak             │
  │  Removes dispatch tax; keeps profiling hot sites   │
  └─────────────────────────┬──────────────────────────┘
                            │ ~10⁴ calls or hot loop
                            ▼
  ┌────────────────────────────────────────────────────┐
  │ TIER 2 · Optimizing JIT (C2 / Graal / Turboshaft)  │
  │  Aggressive inlining + speculation (~native peak)  │
  │  Every assumption protected by a cheap guard       │
  └─────────────────────────┬──────────────────────────┘
                            │ guard trips (world changed)
                            ▼
  ┌────────────────────────────────────────────────────┐
  │ DEOPTIMIZE (Undo Log / OSR Down)                   │
  │  Rebuild interpreter frames from safepoint receipt │
  │  Update profile, mark code not-entrant, recompile  │
  └────────────────────────────────────────────────────┘
```

Speculation is a **licensing** mechanism, not a new optimization pass. Converting "receiver *might* be `ArrayList`" into "receiver *is* `ArrayList` (guard: 1 cycle)" unlocks standard middle-end passes — inlining, constant propagation, escape analysis, and loop vectorization (see [05. Loops, Inlining, Alias & Escape Analysis](../02-middle-end-ir-and-optimizations/05-loops-inlining-alias-and-escape-analysis.md)).

## 3. How It Actually Works

### 3.1 Bytecode VMs, Stack vs. Register & Dispatch Loops

Tree-walking interpreters are slow primarily from **instruction count**, not cache misses: scattering AST nodes 4 KiB apart changes hot-loop runtime by ~0% because the small tree stays in L1. What dominates is front-end representation.

On `s += i * 3`, a slot-resolved unboxed AST walker runs at **35.8 ns/iter (51×)**, resolving names dynamically jumps it to **115 ns (165×, +3.2×)**, and boxing every intermediate hits **280 ns (400×, +2.4×)**. CPython proves the same rule: it spends **21.1 cycles/bytecode** against a **~3.5-cycle** dispatch floor because `PyObject*` refcounting and integer allocation dwarf dispatch.

Flattening the AST into linear bytecode eliminates C-stack recursion and gives the VM an explicit frame stack — enabling coroutines, generators, and stack-walking debuggers. Bytecode cost follows one equation:

```text
  T = N_ins × (C_dispatch + C_decode + C_work)

  s = s + i * 3  encoded two ways:
  STACK (6 dispatches)        REGISTER (2 dispatches)
  LOAD 1; LOAD 2; CONST 3     MULI r3, r2, 3
  MUL; ADD; STORE 1           ADD  r1, r1, r3
  ~21 cycles                  ~6.5 cycles
```

Because `C_dispatch` (~3.3–3.5 cycles on modern Out-of-Order (OoO) cores) is paid per VM instruction regardless of payload, **fewer, fatter instructions win**:

| Architecture | Examples | Loop Ins / Bytes | Trade-Off |
| :--- | :--- | :--- | :--- |
| Stack VM | JVM, CPython, Wasm | 15 ins / 26 B | Dense, easy verify |
| Register VM | Lua 5.4, ART, Ignition | 6 ins / 24 B | 46-60% fewer ops |

Shi et al. (VEE 2005 / TACO 2008) measured register VMs executing **>46% fewer instructions** (+26% code size) for a **1.48×** speedup under `switch` dispatch, shrinking to **1.15×** under threaded dispatch — and vanishing once a JIT lowers either format to Static Single Assignment (SSA). Register VMs pass arguments by sliding a frame-base window (`CALL` + `RET` costs ~7.7 cycles in C vs. ~2 cycles native, and frame-relative indexing `R[base + a]` taxes every instruction unless pinned to a hardware register).

The Java Virtual Machine (JVM) chose a typed stack ISA (`0xCAFEBABE` class files, 1-indexed constant pool, 202 emittable opcodes, 5 invoke ops including `invokedynamic`) so single-pass `StackMapTable` verification stays cheap (~18% of class-load time, ~73 µs/class). By design, `javac` performs virtually **no** optimization (no dead-code elimination, common subexpression elimination, loop-invariant hoisting, or inlining) so C2 receives faithful profiles.

**Dispatch Evolution & Branch Prediction:**

```text
  (a) switch(*pc++)          (b) Token Threading (goto)
   One indirect branch        Each handler ends with:
   Bounds check + spills      goto *tbl[*pc++];
   28.9 ns/iter (41×)         17.5 ns/iter (25×, 1.65×)

  (c) Direct Threading       (d) Subroutine Threading
   Pre-decoded void* stream   Array of fn pointers
   8× larger code (L1d tax)   State forced to memory
   18.5 ns/iter (26×)         39.7 ns/iter (57×)
```

In 2003, Ertl & Gregg measured **81–98%** Branch Target Buffer (BTB) mispredictions on `switch` loops and **50–63%** on threaded loops. On modern ITTAGE indirect branch predictors, tight interpreter loops hit **~0.001 misses/iter** across all four strategies.

Today, computed-goto (`&&label`) threading wins by **1.65×** mainly by eliminating single-site join-point register spills and the C `switch` bounds check (forcing GCC to emit a jump table instead of a compare tree was 53% *slower*). Worse, GCC's tail-merging (`crossjumping`) can silently merge dispatch tails and destroy per-site branch history: adding `-fno-crossjumping` cut a register VM's mispredictions from 1.02 to 0.001/iter for a **1.50×** speedup with identical instruction counts.

Four levers push past the ~3.5-cycle dispatch floor:
- **Superinstructions:** Fuse frequent pairs into one opcode (`LOAD_CONST_ADD_STORE` or JVM `iinc` / HotSpot `RewriteFrequentPairs` `_fast_iaccess_0` for `aload_0; getfield`). Cutting dispatches 33% cut wall time 43%, until handler bloat overflows L1i. Top-of-stack register caching now buys only ~2% on OoO cores (removed from Ruby YARV).
- **Quickening:** Rewrite generic bytecodes in place after observing runtime types or resolved offsets, guarded by a fallback — HotSpot `RewriteBytecodes` (`getfield` → `_fast_igetfield`) and CPython 3.11+ PEP 659 (`BINARY_OP` → `BINARY_OP_ADD_INT`).
- **Hand-tuned / Tail-Call Interpreters:** HotSpot's **Template Interpreter** generates 81 KB of CPU-specific assembly (275 codelets, pinned VM registers, **3.47 cycles/bytecode**). LuaJIT ships a hand-tuned assembly interpreter. CPython 3.14+ added a Clang `musttail` tail-call interpreter (~1–5% real gain on clean baselines).
- **Copy-and-Patch JIT (Xu & Kjolstad):** Pre-compile machine-code stencils per bytecode at build time using LLVM, then concatenate and patch holes with runtime constants at `memcpy` speed. CPython 3.13+ (PEP 744) ships this as an opt-in baseline tier (~4–12% geomean on CPython 3.15).

### 3.2 Tiered Compilation Pipelines & Warmup Economics

Compilation is an investment with break-even execution count `n* = C ÷ (c_i − c_c)`. With an interpreter at 100 ns/call, a baseline JIT costing 50 µs to compile and running at 20 ns/call breaks even at **625 calls** (`50,000 ÷ 80`); an optimizing JIT costing 5 ms and running at 2 ns/call breaks even at **~278,000 calls** over baseline (`5,000,000 ÷ 18`). Real thresholds trigger earlier because hotness predicts future volume and compilation runs asynchronously on background threads.

**HotSpot JVM (5 Tiers):** Measured per-element latency on a tight loop shows why profiling is a separate rung — **Tier 3 is 2.8× slower than plain Tier 1** strictly from writing counters and receiver types into the `MethodData` Object (MDO), while C1 compiles **~8× faster** than C2:

| Tier | Engine | Profiling | Speed vs. C2 |
| :--- | :--- | :--- | :--- |
| 0 | Template Interpreter | Full MDO | 30.8× slower |
| 1 | C1 Client (plain) | None (trivial / demoted) | 1.49× slower |
| 2 | C1 Client (light) | Counters (queue relief) | 2.61× slower |
| 3 | C1 Client (profiled) | Full MDO (normal path) | 4.21× slower |
| 4 | C2 Server / Graal | Consumes MDO | 1.00× (peak) |

Promotion follows `0 → 3 → 4` via `i ≥ InvocationThreshold × k` or `(i ≥ MinInvocation × k and i + b ≥ CompileThreshold × k)`, with defaults **200 / 2,000** (back-edge **60,000**) for Tier 3 and **5,000 / 15,000** (back-edge **40,000**) for Tier 4. Crucially, thresholds scale dynamically with compile-queue congestion:

```text
  k = (queue_size ÷ (feedback_k × compiler_count)) + 1
```

With 30 methods queued, 2 C2 threads, and `Tier4LoadFeedback=3`, `k = 6` — silently pushing C2 promotion from 5,000 to **30,000 calls**. `UseCounterDecay` periodically halves stale counters so "hot" means "hot recently." Note that OpenJDK's **Project Galahad** was dissolved in early 2026: **C2** remains mainline OpenJDK's default Tier-4 compiler, while **Graal** (Java-written compiler plugged in via JVM Compiler Interface (JVMCI) and precompiled as `libgraal` with strong partial escape analysis) ships in GraalVM distributions.

**Google V8 (4 Tiers):** Browsers execute millions of short-lived functions where battery and first-paint latency matter, justifying four rungs:

```text
  Ignition (bytecode + Feedback Vectors)
     │  fast 1-pass, no IR (+41-45% Speedometer)
     ▼
  Sparkplug (baseline machine code)
     │  SSA CFG mid-tier (~10× cheaper than peak)
     ▼
  Maglev (fast speculative optimizer)
     │  peak optimizer (moving Sea-of-Nodes → CFG)
     ▼
  TurboFan / Turboshaft (peak machine code)
```

Migrating TurboFan's internal representation off Cliff-Click Sea-of-Nodes onto CFG-based **Turboshaft** reflects a hard engineering lesson: Sea-of-Nodes' scheduling flexibility did not pay for its compile-time and maintainability cost on JavaScript workloads.

**Compilation Granularity Families:**

| JIT Family | Exemplars | Strength | Weakness |
| :--- | :--- | :--- | :--- |
| Method JIT | HotSpot, V8, RyuJIT | Predictable CFG | Per-language cost |
| Tracing JIT | LuaJIT, PyPy | Tight cross-call loops | Branchy trace blowup |
| Meta-Tracing | PyPy (RPython) | Free JIT per interp | C-ext overhead |
| Partial Eval | Truffle / Graal | Multi-lang shared JIT | Memory, warmup |

Tracing JITs record one executed loop path across calls as branchless straight-line code with side-exit guards; Mozilla's TraceMonkey retired tracing for JavaScript due to trace explosion on branchy code. PyPy traces the *interpreter* running user code so dispatch constant-folds away (~3× CPython on pure Python); Truffle applies the first Futamura projection to partially evaluate self-specializing AST interpreters; Ruby's **YJIT** (and emerging **ZJIT**) uses Lazy Basic-Block Versioning.

### 3.3 Hidden Classes, Inline Caches & Speculative Guards

Dynamic languages treat objects as hash maps, yet `obj.x` runs in ~1 ns because VMs reverse-engineer struct layouts using **Hidden Classes** (V8 *Maps*, SpiderMonkey *Shapes*, JSC *Structures*). Adding properties walks a shared transition tree:

```text
  Shape S0 {}  ──add "x" (slot 0)──►  Shape S1 {x}
                                           │
                                  add "y" (slot 1)
                                           ▼
                                      Shape S2 {x, y}
```

Initializing properties in inconsistent orders (`{x, y}` vs `{y, x}`) forks the transition tree into distinct shapes, destroying layout sharing. **Inline Caches (ICs)** memoize `(shape → slot)` per call site and double as the JIT's type feedback:

```text
  UNINITIALIZED
       │  1st shape seen
       ▼
  MONOMORPHIC  (1 shape check, ~1 ns hit)
       │  2nd shape seen
       ▼
  POLYMORPHIC  (2-4 shape checks, PIC)
       │  >4 shapes seen
       ▼
  MEGAMORPHIC  (give up → shared hash lookup)
```

Measured on 50M property lookups: a hitting monomorphic IC takes **2.03 ns** vs **5.88 ns** generic (**2.9×** faster), but a monomorphic IC seeing 2 shapes takes **6.38 ns** — **8% slower than no cache** because every access fails the guard, searches, and rewrites. A 4-way Polymorphic Inline Cache (PIC) degrades smoothly (2.17 → 2.24 → 3.29 ns for 1–4 shapes) then falls off a cliff at 8 shapes (**7.28 ns**). In HotSpot, `TypeProfileWidth = 2` creates an identical megamorphic cliff on interface dispatch:

| Distinct Receivers | ns / call | × Monomorphic | Dispatch Mechanism |
| :--- | :--- | :--- | :--- |
| 1 (monomorphic) | 0.664 | 1.0× | 1 klass compare + inline |
| 2 (bimorphic) | 1.028 | 1.5× | 2 klass compares + inline |
| 3 (megamorphic) | 5.993 | 9.0× | `itable` stub (no inline) |
| 4 (megamorphic) | 11.523 | 17.4× | `itable` + BTB misses |

HotSpot C2 places four primary speculative bets — notice that the fastest guards emit **zero instructions**:

1. **Guarded Devirtualization (`class_check`):** Load object klass word, compare against profiled class, branch to uncommon trap on mismatch; inline the callee body.
2. **Class Hierarchy Analysis (CHA):** If only one loaded class implements a method, inline it with **no runtime guard** and register a dependency. Loading a second unused class via `Class.forName` triggers `Dependencies::check_dependency`, invalidates the nmethod, and slows the hot loop **1.6×** even if the new class is never instantiated.
3. **Implicit Null Checks (`null_check`):** Emit the dereference directly with zero branch; register the PC in `nul_chk_table`. A null pointer triggers hardware `SIGSEGV`, which HotSpot's signal handler turns into a deopt or `NullPointerException`.
4. **Untaken Branches (`unstable_if`) & Hoisted Bounds (`range_check`):** Delete cold branches completely (logging, error arms, dead phis) and hoist array bounds checks out of loops.

Speculating pays off when `c_spec + (F ÷ N) × (D + R) < c_general`. With measured monomorphic savings of `5.33 ns`, deopt cost `D ≈ 13.8 µs`, and C2 recompile cost `R ≈ 1.3 ms` (**100×** larger than `D`), break-even is **1 guard failure per ~246,000 calls**.

### 3.4 Deoptimization, Uncommon Traps & On-Stack Replacement

Deoptimization is **decompiling live machine state back into interpreter frames** at a safepoint. Because C2 inlines multiple methods into one physical frame, keeps locals in registers, and uses escape analysis to scalar-replace heap objects (eliminating allocations and locks), every compiled `nmethod` carries a hefty undo receipt. Measured via `LogCompilation`, **less than half (40–53%) of a C2 nmethod is executable instructions**; ~20% is deopt metadata:

```text
  HotSpot nmethod Layout (C2: ~40% code, ~20% receipt)
  ┌───────────────────────────────────────────────────┐
  │ Header + Relocations                              │
  ├───────────────────────────────────────────────────┤
  │ INSTRUCTIONS (machine code)  +  Call/Trap Stubs   │
  ├───────────────────────────────────────────────────┤
  │ scopes_data / scopes_pcs (PC → virtual frames)    │
  ├───────────────────────────────────────────────────┤
  │ dependencies (CHA)  +  nul_chk_table (SIGSEGV)    │
  └───────────────────────────────────────────────────┘

  Unpacking on Uncommon Trap (1 frame → 3 frames):
  ┌───────────────────────────────────────────────────┐
  │ Compiled Frame: price() ⊃ quote() ⊃ round()       │
  │  regs x21, x22 + spills + scalar-replaced fields  │
  └────────────────────────┬──────────────────────────┘
                           │ alloc scalar objs, re-lock
                           ▼
  ┌───────────────────────────────────────────────────┐
  │ Interpreter Frame 2: round()  bci=3   + locals    │
  ├───────────────────────────────────────────────────┤
  │ Interpreter Frame 1: quote()  bci=12  + locals    │
  ├───────────────────────────────────────────────────┤
  │ Interpreter Frame 0: price()  bci=41  + locals    │
  └───────────────────────────────────────────────────┘
```

Traps carry an **action**: `reinterpret` (one-off, keep code), `maybe_recompile` (count at bytecode index), or `make_not_entrant` (retire entry point immediately so new callers skip it while active threads drain safely). Since JDK 20, the Garbage Collector (GC) reclaims dead nmethods directly and the old sweeper/zombie state is gone.

To prevent infinite recompile loops, HotSpot enforces an escalation ladder: `PerBytecodeTrapLimit = 4` stops speculating at that bytecode index; `PerMethodRecompilationCutoff = 400` marks the method **`made not compilable on level 4`**, permanently demoting it to Tier 1 until process restart.

**On-Stack Replacement (OSR)** switches tiers *mid-execution*. A `main()` loop called once never hits the invocation threshold; its back-edge counter triggers an OSR compile entered at the loop head (`%` and `@ bci` in logs). `SharedRuntime::OSR_migration_begin` copies interpreter locals and monitors into a migration buffer, swaps in the compiled frame, and resumes **23.7× faster** than `-XX:-UseOnStackReplacement`.

OSR code is systematically slower than normal C2 code (no loop pre-header for invariant hoisting, younger profile), so HotSpot compiles a normal entry on the next call. Deoptimization is simply OSR in reverse.

### 3.5 AOT Convergence, W^X & Code Cache Mechanics

Modern runtimes have converged from "JIT vs. AOT" onto a spectrum trading startup speed against dynamic speculation:

| Approach | Startup | Peak | Speculation / Dynamism |
| :--- | :--- | :--- | :--- |
| Plain HotSpot JIT | Slowest | Best | Full runtime adaptation |
| Project Leyden AOT | 40-50% less | Best | Full JIT + saved MDOs |
| CRaC / SnapStart | ~100-200 ms | Best | Pre-warmed snapshot |
| GraalVM Native Img | 30-150 ms | -5 to -20% | Closed-world (PGO helps) |

- **Project Leyden (OpenJDK):** Shifts startup work into a training-run AOT cache while preserving open-world JIT speculation: **JEP 483 (JDK 24)** AOT class loading & linking (~42% faster start), **JEP 514 (JDK 25)** one-command `-XX:AOTCacheOutput`, **JEP 515 (JDK 25)** AOT method profiles (pre-populating MDOs so Tier 4 compiles immediately), and **JEP 516 (JDK 26)** streamable AOT object caching compatible with any GC including ZGC and >32 GB heaps, followed by JDK 27 hardening and AOT code caching on the Leyden runway. Offline/shipped Profile-Guided Optimization (PGO) follows the same pattern across the stack (LLVM BOLT, Azul ReadyNow, Android ART cloud profiles).
- **GraalVM Native Image:** Closed-world points-to AOT (30–60× faster start, ~4× lower idle Resident Set Size (RSS)). Loses runtime speculation; offline PGO recovers ~30–50% of the peak gap, at the cost of declaring reflection/proxies up front.
- **CRaC (Coordinated Restore at Checkpoint) & AWS Lambda SnapStart:** Checkpoint a warm JVM/Firecracker microVM with its compiled code cache and MDOs intact, restoring in ~100–200 ms (~94% p99 cold-start drop). Requires `beforeCheckpoint`/`afterRestore` hooks to close/reopen sockets, reseed RNGs, refresh tokens, and match CPU instruction sets (e.g., AVX-512).

**W^X Security & Code Cache Exhaustion:** JITs cannot leave memory simultaneously writable and executable without inviting code-injection exploits. Enforcing **Write XOR Execute (W^X)** requires allocating pages via `mmap(PROT_READ|PROT_WRITE)`, emitting machine code, and flipping permissions with `mprotect(PROT_READ|PROT_EXEC)` (or using `MAP_JIT` + per-thread `pthread_jit_write_protect_np` on Apple Silicon, or dual-mapped RW/RX virtual aliases to avoid TLB shootdowns).

HotSpot stores native code in a segmented **Code Cache** (`ReservedCodeCacheSize = 240 MB` default): `non-profiled nmethods` (Tier 1/4), `profiled nmethods` (Tier 2/3, transient), and `non-nmethods` (interpreter, adapters, stubs). If `profiled`/`non-profiled` fills and `UseCodeCacheFlushing` cannot keep up, HotSpot logs `CodeCache is full. Compiler has been disabled.` and silently degrades toward 30× slower execution. If `non-nmethods` fills, the JVM crashes with `VirtualMachineError`.

## 4. In Production & Live Inspection

Real systems apply these exact primitives beyond language VMs: ClickHouse JIT-compiles hot SQL expressions via LLVM to eliminate row-by-row operator dispatch, Azul Platform Prime replaces C2 with LLVM-based **Falcon** + **ReadyNow** shipped profiles (and offloads compiles to a remote Optimizer Hub for trading desks), and V8/HotSpot expose surgical observability in production.

```bash
# 1. HotSpot: watch tiers, OSR (%), inlining, and deopts
java -XX:+PrintCompilation \
     -XX:+UnlockDiagnosticVMOptions \
     -XX:+PrintInlining \
     -XX:+LogCompilation -XX:LogFile=hs.log -jar app.jar
# Load hs.log in JITWatch for bytecode/IR/asm trees

# 2. Surgical control (keep frame visible in profiler)
java -XX:CompileCommand=dontinline,com.acme.Foo::bar \
     -XX:CompileCommand=exclude,com.acme.Foo::coldPath \
     -jar app.jar

# 3. Live JVM without restart (JFR + code cache check)
jcmd <pid> Compiler.codecache   # alert if full_count > 0
jcmd <pid> Compiler.queue       # check C1/C2 backlog
jcmd <pid> JFR.start name=jit settings=profile \
     duration=60s filename=/tmp/jit.jfr
jfr summary /tmp/jit.jfr | grep -i deopt

# 4. Project Leyden AOT cache (JDK 25+)
java -XX:AOTCacheOutput=app.aot -jar app.jar
java -XX:AOTCache=app.aot -jar app.jar

# 5. V8 / Node.js: inspect tiers, deopts, and IC states
node --trace-opt --trace-deopt --trace-ic app.js

# 6. Linux perf + JIT symbol attribution (jitdump)
perf record -k 1 java -XX:+PreserveFramePointer \
     -agentpath:/path/libperfjvmti.so -jar app.jar
perf inject --jit -i perf.data -o perf.jit.data
perf report -i perf.jit.data

# 7. Inspect bytecode & interpreter branch prediction
javap -c -v -p Foo.class
perf stat -e cycles,instructions,branches,branch-misses \
     ./myvm workload
```

**Reading `PrintCompilation` & `PrintInlining` fast:**

```text
  ms   id  attrs tier  method            note
  60  116  %     4     App::work @ 4     (OSR at bci 4)
  69    5        3     App::work         made not entrant
  # attrs: %=OSR, s=sync, !=exn handler, b=blocking
  # notes: "not compilable" = permanent Tier-1 demotion
  # PrintInlining red flags:
  #   "no static binding"  -> megamorphic site (3+ types)
  #   "hot method too big" -> over FreqInlineSize (325 B)
  #   "too big"            -> over MaxInlineSize (35 B)
```

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

- **Deopt Storms & Self-Amplifying Outages:** Flipping a feature flag, loading a new plugin class, or hitting a downstream timeout makes previously cold branches (`unstable_if`) hot simultaneously. While request threads fall back to interpreter speed, C2 threads burn cores recompiling — causing latency spikes *with zero GC pauses* that linger minutes after dependency recovery. **Triage:** check `jdk.Deoptimization` in JFR and grep `PrintCompilation` for repeated `made not entrant` or terminal `made not compilable`.
- **Profile Pollution & Property-Order Traps:** Shared utility helpers and Spring AOP/CGLIB proxies aggregate receiver types from every caller into one MDO slot, pushing it past `TypeProfileWidth = 2` into 9–17× slower megamorphic dispatch. In V8, assigning object properties in different orders or using `delete` forks hidden classes and blows up ICs. **Fix:** keep hot call sites monomorphic/inlinable; initialize JS object fields in fixed constructor order.
- **Cargo-Culted Code Cache Shrinking:** Cutting `-XX:ReservedCodeCacheSize` to 64 MB to "save container RAM" on a proxy-heavy Spring Boot service triggers `CodeCache is full` or aggressive flushing thrash. Code cache is off-heap native memory invisible to heap dashboards — always alert on `jdk.CodeCacheFull` and `full_count > 0`.
- **Warmup Data Mismatch:** Replaying synthetic warmup traffic before market open whose branch or receiver mix differs from live orders trains C2 *wrong*, guaranteeing a deopt storm on the first real trade. Treat warmup traffic as a versioned, fidelity-tested artifact.
- **OSR Microbenchmark Distortion:** Benchmarking inside a single `main()` loop measures inferior OSR code (no pre-header hoisting, young profile) rather than steady-state C2. Always use JMH or multi-call harnesses.
- **When NOT to Optimize Dispatch:** Profile first. If your interpreter loop is <30% of CPU cycles (dominated by I/O, JSON parsing, or boxed object allocation like CPython), computed goto and superinstructions will not move end-to-end latency. Similarly, choose GraalVM Native Image or Go over tuning a JIT when scale-to-zero cold starts and tiny RSS dominate peak throughput.

## 6. 60-Second Cheat Sheet

- **Interpreter cost model:** `T = N_ins × (C_dispatch + C_decode + C_work)`; modern dispatch bottoms out at ~3.3–3.5 cycles/op, so reducing instruction count (register VMs, superinstructions, quickening) and fixing boxing/name lookup beat dispatch micro-tweaks.
- **Threading in 2026:** Computed goto (`&&label`) wins ~1.65× mainly from register pinning and removing `switch` bounds checks, not BTB misses (ITTAGE predicts tight loops at ~0.001 misses/iter) — watch out for `-fno-crossjumping` tail-merging regressions.
- **Tiered JIT economics:** HotSpot runs `0 (interp) → 3 (C1+MDO, 2.8× slower than C1 plain) → 4 (C2)`; V8 runs `Ignition → Sparkplug → Maglev → TurboFan/Turboshaft` to match short-lived browser workloads.
- **IC & MDO cliffs:** Hidden classes turn dictionaries into struct offsets; crossing `TypeProfileWidth = 2` in HotSpot or >4 shapes in V8 drops call sites off a 9–17× megamorphic cliff and kills inlining.
- **Speculation & undo log:** Zero-instruction guards (CHA dependencies, `SIGSEGV` null checks, deleted `unstable_if` arms) power peak speed; nmethods spend ~20% of space on safepoint receipts to unpack 1 compiled frame into N interpreter frames (and rematerialize scalar-replaced objects).
- **OSR & escalation:** OSR promotes hot single-call loops mid-flight (`% @ bci`); deopt is OSR down. Exceeding `PerMethodRecompilationCutoff = 400` permanently demotes a method to Tier 1 until restart.
- **Late-2026 startup toolkit:** Project Leyden (`-XX:AOTCacheOutput`, JEPs 483/514/515/516) pre-populates classes, MDO profiles, and GC-agnostic heap objects while keeping full JIT speculation; CRaC/SnapStart snapshots warm code caches; Native Image trades speculation for 30–150 ms starts.

---

← [07. Instruction Scheduling, Peephole & ABIs](../03-backend-and-codegen/07-instruction-scheduling-peephole-and-abis.md) · [Index](../README.md) · Next: [09. Garbage Collection & Modern JVM Collectors →](09-garbage-collection-and-modern-jvm-gcs.md)
