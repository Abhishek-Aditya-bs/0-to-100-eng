← [08. Green Threads & Work-Stealing](../02-lock-free-and-models/08-green-threads-virtual-threads-and-work-stealing.md) · [Index](../README.md) · Next: [10. Testing & Debugging Concurrent Code →](10-testing-and-debugging-concurrent-code.md)

# 09. SIMD, Data Parallelism & Parallel Patterns

> **Multicore scaling adds coordination tax; Single Instruction, Multiple Data (SIMD) multiplies single-core throughput for zero synchronization.** Real parallel engineering pairs data-parallel vector lanes with the right algorithmic pattern and anchors both to the **Roofline Model**, because optimizing compute on a memory-bandwidth-bound kernel changes nothing.

---

## 1. The Engineering Problem

Total Central Processing Unit (CPU) throughput is the product of four independent axes: cores, vector lanes, Instructions Per Cycle (IPC), and clock frequency.

```text
  throughput = cores × lanes × IPC × frequency
                 ▲       ▲
                 │       └─ SIMD: 4×–16×, zero locks
                 └───────── threads: pays coherence tax
```

Most engineers reach straight for more threads—adding locks, atomic contention, and Universal Scalability Law (USL) coherency penalties—while leaving 75–94% of each core idle. Adding a lane costs zero runtime coordination: a data race between vector lanes inside one instruction is physically inexpressible.

Flynn's taxonomy maps the four hardware execution models cleanly:

- **Single Instruction, Single Data (SISD):** Classic scalar loops retiring one element per instruction.
- **SIMD:** Lockstep vector registers executing one opcode across 4–64 lanes inside one CPU thread.
- **Multiple Instruction, Multiple Data (MIMD):** Independent CPU cores running separate instruction streams.
- **Single Instruction, Multiple Threads (SIMT):** Graphics Processing Units (GPUs), where lanes behave as programmer-visible threads with hardware divergence masks and scoped memory models.

Two measured production failures expose why intuition breaks on both axes:

- **The silent SIMD forfeit:** Compiling `for (i=0; i<n; i++) s += a[i]*b[i]` with `gcc -O3` on an ARM Neoverse-N1 core (two 128-bit vector pipes, 16 floating-point operations (FLOPs) per cycle) runs at **2.03 cycles/element**—just 6% of hardware peak—even though the compiler report claims `loop vectorized`. Hand-written NEON hits **0.26 cycles/element** (23.15 GFLOP/s, **7.86× faster** on 4 lanes).
- **The parallel speedup illusion:** Parallelizing Single-Precision `A·X + Y` (SAXPY: `y[i] = a*x[i] + y[i]`) over 16.78M floats across 4 cores yields only **2.50×** (hitting 59.7 GB/s of a 64 GB/s Dynamic Random-Access Memory (DRAM) wall). Meanwhile, a 32-term polynomial map scales **3.82×** across 4 cores yet delivers only **4.8% of peak FLOP/s** because its inner loop never vectorized.

Performance engineering therefore follows three steps: **name the pattern, compute its hardware ceiling, and measure the gap.**

---

## 2. The Mental Model in One Picture

Within one core, SIMD applies a single opcode across contiguous **lanes** simultaneously. Lanes cannot talk to each other mid-instruction—every hard SIMD problem (reductions, branches, filtering, strided loads) follows directly from that constraint.

```text
  WITHIN ONE CORE: SIMD Lanes (Cannot Talk Mid-Op)
    v0: [ a0 | a1 | a2 | a3 ]  1 opcode → 4 results
         +    +    +    +      vertical = cheap
    v1: [ b0 | b1 | b2 | b3 ]  horizontal = costly
         ▼    ▼    ▼    ▼
    v2: [ c0 | c1 | c2 | c3 ]
    Consequences:
     • sums need a tree        • `if` needs lane masks
     • filters need compress   • inputs must be contiguous
```

Across cores, ask what one output element depends on. That single question places any loop into one of seven parallel patterns, fixing its **Work**, **Span**, and **DRAM Bytes** before you write code.

```text
  ACROSS CORES: Pattern Cost Signature → Roofline Ceiling
    What does output[i] depend on?
     ├─ input[i] only     → MAP       (W=n,  S=1, B=2n)
     ├─ nearby window     → STENCIL   (W=nk, S=1, B≈2n)
     ├─ all prior inputs  → REDUCE    (W=n,  S=log n)
     │                    → SCAN      (W=2n, S=log n)
     ├─ computed index    → GATHER    (W=n,  B=n×64B!)
     ├─ predicate subset  → PARTITION (count→scan→scatter)
     └─ stateful stages   → PIPELINE  (tput = 1÷max_stage)
```

---

## 3. How It Actually Works

### 3.1 Vector ISAs, Masking & Tail Loops

Your lane speedup budget is `lanes = register_bits ÷ element_bits`. A 256-bit register holds 4 `double`s, 8 `float`s, or 32 `int8`s—which is why `int8` quantization runs 8× wider per instruction than `fp64` on identical silicon.

| ISA | Width (Regs) | Masking | Notes |
|---|---|---|---|
| SSE2 | 128-bit (16) | Blend only | x86-64 baseline |
| AVX2 | 256-bit (16) | Blend+gather | Opt-in (`-mavx2`) |
| AVX-512 / 10.2 | 512-bit (32) | `k0..k7` | Unifies P+E cores |
| ARM NEON | 128-bit (32) | Select (`BSL`) | Mandatory AArch64 |
| ARM SVE/SVE2 | 128–2048 (32) | `P0..P15` | Width-agnostic |
| RISC-V RVV 1.0 | Impl-def (32) | `v0` mask | Width-agnostic |

Two Instruction Set Architecture (ISA) realities override stale folklore:

- **Opt-in vs. mandatory:** Default x86-64 binaries target Streaming SIMD Extensions 2 (SSE2, 128-bit) unless compiled with `-march=x86-64-v3` or runtime dispatch for Advanced Vector Extensions (AVX2 / AVX-512). On AArch64, NEON is mandatory, so plain `gcc -O3` emits SIMD. Scalable Vector Extension (SVE) and RISC-V Vector (RVV) determine width in hardware (`whilelt` loop predicates eliminate tail loops), though wider hardware isn't guaranteed: AWS Graviton3 ran 2×256-bit SVE while Graviton4 moved to 4×128-bit SVE2.
- **AVX-512 downclocking is mostly history:** Intel Skylake-SP and Cascade Lake imposed harsh L2 license-level frequency drops (up to ~40%, lasting ~2 ms—notoriously biting Cloudflare). Ice Lake cut this to ~100–175 MHz; Sapphire/Granite Rapids and AMD Zen 4 (double-pumped 256-bit Floating-Point Unit (FPU)) and Zen 5 (native 512-bit datapath) removed license drops completely. AVX10.2 unifies 128/256/512-bit support across P- and E-cores. Today, throttling is purely package thermal/power budget—measure end-to-end throughput.

**Masking, branches & tail loops.** Select-based ISAs (SSE, AVX2, NEON) cannot skip lanes for an `if`; they evaluate **both arms in every lane** and blend via a mask:

```text
  x    : [ +4.0 | -9.0 | -1.0 | +16.0 ]
  mask : [ TRUE | FALSE| FALSE|  TRUE ]  (x > 0)
  armA : [  2.0 | (3.0)| (1.0)|   4.0 ]  sqrt(x) all lanes
  armB : [(-4.0)|  9.0 |  1.0 |(-16.0)]  -x      all lanes
  out  : [  2.0 |  9.0 |  1.0 |   4.0 ]  blend(mask, A, B)
```

On random 50%-taken data, a branchy ternary suffers ~16 cycles per mispredict (4.48 ns/elem, 0.72 IPC); branchless scalar drops to 1.16 ns/elem, and NEON `vbslq` hits **0.59 ns/elem** (4.4× fewer instructions) with constant-time latency. True predicated ISAs (AVX-512 `k`-masks, SVE, RVV) suppress memory faults and denormals on masked-off lanes (`if (p[i]) y[i] = *p[i]` never segfaults) and fold partial tails directly into the loop.

On fixed-width ISAs, unrolled tails penalize small `n`: moving from `N=16` to `N=17` on a 4×-unrolled NEON dot product adds **+19.6% cost/element**; pad arrays to `lanes × unroll` or keep a single-vector fallback loop. For rare expensive branches, run a vectorized fast path collecting exceptional indices, then run a scalar pass over just those.

### 3.2 Memory Layouts & Auto-Vectorization Blockers

Layout precedes instruction selection. Contiguous unit-stride memory feeds full vector loads; strided or pointer-chased objects burn cache-line bandwidth on unused fields.

```text
  AoS (Array of Structures): 1 vec load = 1 useful x
  [x0 y0 z0 w0 | x1 y1 z1 w1 | x2 y2 z2 w2 | x3 y3 z3 w3]
   ▲ 75% waste   ▲             ▲             ▲ (4 groups)

  SoA (Structure of Arrays): 1 vec load = 4 useful x's
  X: [x0 x1 x2 x3 | x4 x5 x6 x7 ...]  ← 100% unit stride
  Y: [y0 y1 y2 y3 | y4 y5 y6 y7 ...]

  AoSoA (Hybrid SIMD-Tiled): vector loads + entity loc.
  Blk0 (128B, 2 lines): [x0..x7][y0..y7][z0..z7][w0..w7]
  Blk1 (128B, 2 lines): [x8..15][y8..15][z8..15][w8..15]
```

Summing one field across 1M `{x,y,z,w}` particles with Structure of Arrays (SoA) + NEON runs **6.82× faster** than Array of Structures (AoS) scalar because AoS wastes 75% of cache-line traffic. When all fields are needed, ARM's `LD4` structured load deinterleaves 4×4 lanes in hardware (rescuing AoS by 1.94×), whereas x86 needs shuffles or slow gathers.

Production engines choose **Array of Structures of Arrays (AoSoA)** (tile width = SIMD lanes, e.g., Unreal Chaos Entity Component System (ECS)) or columnar batches (see [Advanced CS Frontiers Ch 02](../../cs-frontiers/02-vectorized-query-engines-and-morsel-execution.md) for DuckDB and ClickHouse vectorized execution). Misaligned loads crossing a 64-byte cache line cost **~21–27%** in L1—fix with `alignas(64)` / `aligned_alloc(64, n)`. True random gathers gain ~nothing from SIMD (**1.03×**, 24× slower than contiguous copy) because each lane fetches a separate 64-byte cache line; random scatters cost **26×** and introduce lane-conflict races.

**Five auto-vectorization blockers (and fixes):**

1. **Pointer aliasing:** Without `restrict` (C) or disjoint slices (Rust), the compiler cannot prove `out[i]` does not overlap `a[i]` and falls back to scalar or runtime alias checks.
2. **Loop-carried dependencies:** A single accumulator `acc = fma(acc, a, b)` stalls on Fused Multiply-Add (FMA) latency. You need `chains = latency × issue_rate` independent accumulators (4 accumulators beat 1 by **1.55×** on an L1 dot product; 8 regresses due to load-pipe saturation and register pressure).
3. **Branches & non-unit stride:** Data-dependent branches or indirect `table[idx[i]]` prevent contiguous loads; convert to branchless masks or pack/sort inputs first.
4. **Floating-Point (FP) non-associativity:** IEEE 754 rounding (`fl(x+y) = (x+y)(1+δ), |δ| ≤ u`) means `(a+b)+c ≠ a+(b+c)`. That is why `gcc -O3` vectorized the dot-product `fmul` then unpacked 4 scalar `fadd`s (`0.99×`!). Never pass global `-ffast-math` in production—it implies `-ffinite-math-only`, which **deletes `isnan()` checks**. Scope reassociation narrowly with `-fassociative-math -fno-signed-zeros -fno-trapping-math`, or locally with OpenMP:

```c
#pragma omp simd reduction(+:s)
for (size_t i = 0; i < n; i++) s += a[i] * b[i];
```

   Paradoxically, vector/tree sums are usually *more* accurate (`error ≤ (n÷k)·u·Σ|a|` vs `n·u`; pairwise achieves `O(log n · u)`, Kahan `O(u)`). On `1e8 + (2²⁰−1)×1.0` in `float32`, scalar lost all 1M additions (1% error), while 16-lane SIMD was **16× more accurate** and pairwise beat scalar by 10⁵×.
5. **Horizontal ops inside hot loops:** Cross-lane ops (`vaddvq`, `movemask`, Java `reduceLanes`) cross pipeline boundaries (1.36–5× penalty). Keep work vertical inside loops and pay one horizontal step outside.

### 3.3 The Roofline Model & Scaling Diagnostics

A kernel performing `W` operations while moving `Q` bytes across a cache or DRAM boundary has **Arithmetic Intensity** `I = W ÷ Q` (FLOPs/Byte). Machine peak compute `P_peak` and measured bandwidth `B_peak` bound runtime simultaneously:

```text
  T ≥ max( W ÷ P_peak , Q ÷ B_peak )
  attainable = min( P_peak , I × B_peak )
  ridge point: I_ridge = P_peak ÷ B_peak
```

Measured on a 4-core Neoverse-N1 (`P_peak` = 185.2 GFLOP/s, DRAM `B_peak` = 64.1 GB/s, `I_ridge` = 2.89 FLOP/B):

```text
  GFLOP/s (4 cores, measured Roofline)
  185 ┤            ┌──── P_peak = 185 GF/s ──────────
      │           ╱  (compute-bound right of ridge)
   64 ┤        ● ╱   slope = B_peak = 64 GB/s
   45 ┤ - - - ╱-+- - - - no-ILP ceiling (1 chain)
   26 ┤     ●╱  │ ← Jacobi (I=0.5, 81% of roof)
   10 ┤   ●╱    │ ← SAXPY  (I=0.167, 93% of roof)
    9 ┤  ╱      │        ● ← 32-poly (I=8, 4.8% peak)
    5 ┤●╱       │ ← Triad  (I=0.083, 101% of roof)
      └┬──┬──┬──┼──┬──┬──┬──→ I (FLOPs / Byte)
      0.1 0.5 1 │  4  8 16
              ridge=2.89
```

Left of `I_ridge`, **optimizing compute or widening SIMD registers changes nothing**—only raising `I` (loop fusion, cache blocking, SoA layout) helps. Our dot product (`I = 0.25`) capped at the L1 load ceiling (`2 × 16B/cyc × 0.25 = 8 FLOP/cyc = 23.7 GFLOP/s`, measured 23.15 = **96%**); once arrays spill to 32 MiB DRAM, NEON's speedup shrinks from 7.86× to **1.75×**. Right of `I_ridge`, falling below `P_peak` diagnoses missing SIMD, missing Instruction-Level Parallelism (ILP), or destructive register moves.

**Strong vs. weak scaling diagnostic:** **Strong scaling** fixes total problem size (`S(P) = T(1) ÷ T(P)` → Amdahl). **Weak scaling** fixes work *per core* (`E(P) = T(1) ÷ T(P)` → Gustafson). Memory-bound kernels fail weak scaling harder because total bandwidth demand scales linearly against fixed DRAM supply. Rather than curve-fitting Amdahl (which invents fake serial fractions on zero-serial STREAM triad), read 4-core speedup to name the binding resource:

- **3.7–3.9× (private resource):** FP pipes, per-core branch predictors (Merge Path: 3.86×), or per-core outstanding-miss slots (random gather: 3.71×).
- **2.5–3.1× (shared resource):** DRAM bandwidth or Last-Level Cache (LLC) saturation (SAXPY: 2.50×, triad: 3.04×).
- **< 1.0× / falling curve (coherency):** Contended cache line or lock (`βN(N−1)` in USL—atomic reduce hit **0.08×**, 12.6× slower at 400% CPU!).

### 3.4 Core Parallel Algorithmic Patterns

- **Map (`W=n, S=1`):** Independent per-element transforms. "Embarrassingly parallel" describes dependencies, not speedup—low-`I` maps hit DRAM immediately.
- **Reduce (`W=n−1, S=⌈log₂ n⌉`):** Associativity turns a serial fold into a binary tree. Never build `log₂ n` global barriers on CPUs (~1.4 µs/barrier). Use a **two-level reduction**: each thread reduces `n ÷ P` elements into a private register, followed by one `log₂ P` merge across `P` partials (1 barrier).
- **Parallel Prefix Sum / Scan (`[a0, a0+a1, ...]`):** The building block of lock-free stream compaction, parallel filter/partition (`Count matches → Exclusive scan of P counts → Lock-free scatter`), and radix sort.
  - *Hillis-Steele* adds stride `d = 1, 2, 4...` in `log₂ n` steps, doing `n log₂ n` work—**9.6× slower** than sequential on 4 cores at 1M elements.
  - *Blelloch* is work-efficient (`W = 2(n−1)`, `S = 2 log₂ n`) via an in-place Up-Sweep (reduction tree) and Down-Sweep (pushing left-subtree offsets):

```text
  BLELLOCH WORK-EFFICIENT SCAN (exclusive)
  1. Up-Sweep (store subtree sums):
     3   1   7   0   4   1   6   3
     └─┬─┘   └─┬─┘   └─┬─┘   └─┬─┘
       4       7       5       9
       └───┬───┘       └───┬───┘
          11              14
           └───────┬───────┘
                  25  (replace root with 0)

  2. Down-Sweep (left=parent; right=parent+left_sum):
                   0
           ┌───────┴───────┐
           0              11
       ┌───┴───┐       ┌───┴───┐
       0       4      11      16
      ┌┴┐     ┌┴┐     ┌┴┐     ┌┴┐
      0 3     4 11   11 15   16 22  ← exclusive prefix
```

  - Blelloch shines in GPU shared memory, but on CPUs its doubling strides thrash caches and Translation Lookaside Buffers (TLBs) (**0.19×** on 4 cores). CPUs run the **3-phase blocked scan**:

```text
  CPU 3-PHASE BLOCKED SCAN (2 barriers, contiguous)
  P1 Local scan : blk0→[3,4,11,11] | blk1→[4,5,11,14]
  P2 Scan totals: totals [11, 14]  → offsets [0, 11]
  P3 Add offset : blk0+[0]         | blk1+[11]
  Result        : [3, 4, 11, 11, 15, 16, 22, 25]
```

  - This hits **3.12×** cache-resident and **2.52×** DRAM (two passes double memory traffic; NVIDIA's *decoupled look-back* fuses passes into single-pass copy speed on GPUs).
- **Pipeline / Staged Parallelism:** Run stateful stages (`parse → validate → enrich`) on dedicated threads joined by bounded queues.

```text
  time →   t0    t1    t2    t3    t4
  Stage A  [1]   [2]   [3]   [4]   [5]   tput = 1 ÷ max_s
  Stage B        [1]   [2]   [3]   [4]   lat  = sum + q's
  Stage C              [1]   [2]   [3]   speedup ≤ stages
```

  Bounded queues enforce backpressure (Little's Law `L = λ·W`). Replacing `ArrayBlockingQueue` with a pre-allocated ring buffer (LMAX Disruptor) deletes handoff allocations and cache-line ping-pong (~8–9× throughput). Best when stages overlap distinct resources (I/O vs. compute).
- **Divide-and-Conquer & Map-Reduce:** Parallel merge sort stalls if the top merge is serial. **Merge Path** splits two sorted arrays into `P` exact slices by binary-searching anti-diagonal `i + j = d` for the largest `i` with `A[i−1] ≤ B[d−i]` (`O(log n)` per split → **3.86×** on 4 cores):

```text
  MERGE PATH (diagonal d = i + j = 5 crosses at (3, 2))
       A: 1  4  7  9
     ┌──────────────   Binary search diagonal d=5:
  B 2│ ●──●            largest i where A[i-1] ≤ B[d-i]
    3│    │            ⇒ out[5..] = merge(A[3..], B[2..])
    5│    ●──●──●      Each thread merges n/P elements
    8│          │      with zero overlap or locks.
```

  Modern in-place parallel sorts use **IPS⁴o** samplesort (one-pass bucketing + branchless decision trees). Map-Reduce extends this pattern to distributed shuffle + parallel reduce.
- **Stencil & Cache Blocking/Tiling:** A 5-point Jacobi update reads 5 neighbors (`24 B` naive vs `8 B` ideal if 3 rows stay in cache). **Measure working set before blocking:** on a 2048×2048 float grid, 3 rows fit in 24 KiB, so blocking *hurt* (0.70 vs 0.65 ms) by breaking hardware prefetching. Blocking wins once rows/tiles exceed L1/L2—classic **matrix multiply** (`C += A × B`) tiles submatrices into L1/L2 so `I ∝ tile_size`, turning a DRAM-bound loop into a compute-bound SIMD powerhouse. For bandwidth-bound stencils, **temporal blocking** (time skewing) fuses `t` timesteps to multiply `I` by `t`.
- **Speculative Execution:** Run multiple candidate paths concurrently (branchless dual-path evaluation, hedged Remote Procedure Calls (RPCs), or speculative parsing/decoding) and commit the winner while discarding losers—trading spare compute for tail latency when rollback is cheap.

### 3.5 Load Balancing, NUMA First-Touch & False Sharing

Parallel runtime equals the **slowest** worker (`imbalance = max_busy ÷ mean_busy`).

- **Schedules:** `static` assigns contiguous blocks (zero overhead, best locality, but loses **1.75×** on triangular `j > i` loops and **1.36×** even on uniform loops on noisy cloud VMs). `static,1` round-robin fixes smooth skew but aliases catastrophically with periodic spikes divisible by `P` (**2.5× slower**). `dynamic,c` balances irregular work and noisy neighbors with optimal chunk `c* ≈ √(n × t_dispatch ÷ t_iter)`. `guided` shrinks chunks geometrically; **work-stealing** deques eliminate the central atomic counter altogether.
- **Non-Uniform Memory Access (NUMA) First-Touch:** On multi-socket servers (or AMD EPYC Turin NPS4 nodes), remote DRAM costs **1.3–2×** latency and lower bandwidth (+30–90 ns). Linux allocates physical pages on the node of the thread that **first writes** them—not at `malloc()`:

```c
// BUG: main thread pins all pages to Node 0
double *a = malloc(n * sizeof(double));
memset(a, 0, n * sizeof(double));

// FIX: parallel first-touch matches compute schedule
#pragma omp parallel for schedule(static)
for (size_t i = 0; i < n; i++) a[i] = 0.0;
```

  Pin processes per node with `numactl --cpunodebind=0 --membind=0`. On the Java Virtual Machine (JVM), enable `-XX:+UseNUMA` (Garbage-First (G1) node-local regions via JDK Enhancement Proposal (JEP) 345; Z Garbage Collector (ZGC) gained NUMA-aware relocation in JDK 26).
- **False Sharing & Padding:** Two threads writing distinct variables on the same **64-byte cache line** trigger continuous coherency invalidations (**3.49× slower** plain stores; **9.89× slower** relaxed atomics at 4 threads). Pad per-thread state to 64 bytes (`alignas(64)` in C/C++, `#[repr(align(64))]` in Rust, `@Contended` or `LongAdder` striping in Java).

---

## 4. In Production & Live Inspection

### Intrinsics vs. Portable SIMD

Hand-written intrinsics lock you to one ISA; auto-vectorization silently regresses. Pick the right portable abstraction:

| Tool | Lang | Dispatch / Width | Ecosystem Status |
|---|---|---|---|
| Google Highway | C++ | Scalable + runtime | Mature; V8, Chromium |
| `std::simd` | C++26 | Compile-time width | Standard; no dispatch |
| `core::simd`/`wide` | Rust | Fixed `Simd<T,N>` | `core` nightly; `wide` GA |
| Vector API | Java | Runtime `Species` | 12th Incubator (JDK 27) |
| ISPC | SPMD | Compiler-mapped | Graphics & rendering |

- **Java Vector API (JEP 537, 12th Incubator in JDK 27):** Still requires `--add-modules jdk.incubator.vector`, gated on Project Valhalla value classes so `FloatVector` no longer depends on C2 escape analysis to avoid heap boxing. Delivers **3.5–4.0×** on float reductions (within 9% of hand NEON when memory-bound; 1.6× behind in L1). Isolate behind an interface with a scalar fallback.
- **Intel Implicit Single Program, Multiple Data (SPMD) Program Compiler (ISPC):** Compiles scalar-looking per-lane code directly to wide vectors with automatic divergence masking.
- **Real-world SIMD production wins:**
  - **`simdjson`** parses JSON at **3+ GB/s** via a two-stage SIMD structural index, retiring ≤25% of RapidJSON's instructions (powers Velox, Node.js, ClickHouse).
  - **Swiss Tables & `memchr`:** Abseil and **Go 1.24+ built-in maps** pack 16 1-byte metadata control tags per group and probe all 16 in one 128-bit SIMD compare. Rust's `memchr` and Hyperscan anchor SIMD substring prefilters on the **two rarest bytes** of the needle (fixing a 70%-'a' worst case by 1.95×).
  - **Apache Lucene / Elasticsearch:** Uses the Java Vector API for `float32`/`int8` dot products and cosine similarity in vector search (up to 8× query speedups).
  - **Vectorized Online Analytical Processing (OLAP):** See [Advanced CS Frontiers Ch 02](../../cs-frontiers/02-vectorized-query-engines-and-morsel-execution.md) for DuckDB/ClickHouse morsel-driven columnar execution.

### Live Inspection & Profiling Commands

Never trust compiler reports alone—verify disassembly, Performance Monitoring Unit (PMU) counters, cache-to-cache Hit in Modified cache line (HITM) contention, and JVM intrinsics:

```bash
# 1. Why did auto-vectorization refuse?
clang -O3 -Rpass=loop-vectorize \
  -Rpass-missed=loop-vectorize kernel.c
gcc -O3 -fopt-info-vec-missed kernel.c

# 2. Verify vector ops (target ASE/elem ≈ 1/lanes)
perf stat -e instructions,cycles,cache-misses,ase_spec \
  ./kernel                     # ARM NEON
perf stat -e instructions,cycles,cache-misses,\
fp_arith_inst_retired.256b_packed_single ./kernel  # x86

# 3. Catch false sharing (HITM contended cache lines)
perf c2c record -F 60000 -- ./kernel
perf c2c report --stdio

# 4. Inspect NUMA topology & process page placement
numactl --hardware
cat /proc/$(pidof myapp)/numa_maps | head -n 20

# 5. JVM: catch silent Vector API intrinsic fallbacks
java --add-modules jdk.incubator.vector \
  -XX:+UnlockDiagnosticVMOptions \
  -XX:+PrintIntrinsics MyApp | grep "failed to inline"
```

When a compute-bound kernel falls below its Roofline, read `gcc -S` / `objdump -d` before theorizing: a single misordered destructive NEON FMA (`vfmaq_f32(p, v, m)` vs `(v, c1, c2)`) inserted two `mov` instructions and cut throughput **3.8×** (47.7 vs 181.5 GFLOP/s).

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

- **Hard granularity floor:** An empty 4-thread OpenMP fork/join costs ~1.3 µs. Parallel SAXPY loses to serial below **~8,000 elements** (~6 µs; 100× slower at `n=64`). Do not parallelize work under ~50 µs (`Arrays.parallelSort` cuts off at 8,192). Never use `parallelStream()` inside saturated web servers—it shares the global `ForkJoinPool.commonPool()` (size `cores−1`) and spikes p99 latency.
- **Algorithm & layout beat cores:** Single-core wins routinely dwarf 4-core parallelism—contiguous layout vs. gather (**24.3×**), sequential scan vs. Hillis-Steele (**9.6×**), plain loop vs. `DoubleStream.sum()` Kahan overhead (**5.0×**), and FMA operand order (**3.8×**). Even SIMD loses to sub-linear skipping: glibc's two-way `memmem` hit 242 GB/s vs. NEON's 166 GB/s on long needles over small alphabets.
- **Cross-ISA performance cliffs:** Benchmarks do not transfer across x86 and ARM. AVX-512 `VCOMPRESSPS` filters in 1 instruction (4–8×), whereas NEON needs `vaddvq` + 16-entry Look-Up Table (LUT) + `TBL` and **ties branchless scalar**. Worse, Java's `FloatVector.compress(mask)` ran **12.8× slower than scalar** on AArch64 when `compressExpandOp` lacked an intrinsic. Pair every SIMD kernel with a scalar twin and fuzz tail lengths `0, 1, L−1, L, L+1`.
- **Benchmarking fiction:** Warm up first (cold JVM calls run ~2.5× slower; cold C passes pay 1.1 µs/page faults), consume outputs (`Blackhole` in Java Microbenchmark Harness (JMH)—dropped sums created a **713,000×** dead-code illusion), and report **min + p90** for throughput on shared VMs (mean swung 48% across runs while min varied 1.5%). Use open-loop load generators for latency to avoid coordinated omission.

| Symptom | Root Cause | Fix |
|---|---|---|
| `-O3` "vectorized" = 1× | Unpacked FP reduction | `omp simd reduction` |
| Speedup drops as `P` rises | False sharing / lock | `perf c2c`; pad 64B |
| Scales 3.8×, low FLOP/s | No SIMD / 1 ILP chain | Roofline + `gcc -S` |
| Fast x86, slow ARM | Missing compress/gather | `PrintIntrinsics`; retune |

---

## 6. 60-Second Cheat Sheet

- **SIMD before threads:** Vector lanes multiply every core by 4–16× with zero locks, zero memory-model hazards, and deterministic testing.
- **Compute Arithmetic Intensity first:** `I = FLOPs ÷ Bytes`. If `I < I_ridge` (`P_peak ÷ B_peak`), you are memory-bound—fix layout (SoA/AoSoA), blocking, or loop fusion before touching SIMD intrinsics.
- **Protect FP reductions locally:** Never ship global `-ffast-math` (breaks `isnan()`); use `#pragma omp simd reduction` or explicit vector accumulators—tree/vector sums are usually *more* accurate than serial loops.
- **Keep loops vertical, break chains:** Move horizontal ops (`reduceLanes`, `movemask`) outside loops, and use `latency × issue_rate` (usually 2–4) independent accumulators.
- **Pick CPU-honest patterns:** Two-level reduce (1 barrier), 3-phase blocked scan (not Blelloch) on CPUs, Merge Path for parallel merges, and `dynamic`/work-stealing to survive skew and noisy cloud VMs.
- **Respect the memory hierarchy:** Parallelize first-touch initialization on NUMA boxes, pad per-thread state to 64 bytes (`alignas(64)` / `LongAdder`), and avoid random gathers/scatters.
- **Verify on deploy hardware:** Confirm `ASE/elem ≈ 1/lanes` in `perf stat`, inspect `perf c2c` for HITM lines, check `-XX:+PrintIntrinsics` on the target ISA, and never parallelize tasks under ~50 µs.

← [08. Green Threads & Work-Stealing](../02-lock-free-and-models/08-green-threads-virtual-threads-and-work-stealing.md) · [Index](../README.md) · Next: [10. Testing & Debugging Concurrent Code →](10-testing-and-debugging-concurrent-code.md)
