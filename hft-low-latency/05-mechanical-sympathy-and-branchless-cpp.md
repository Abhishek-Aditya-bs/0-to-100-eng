[← HFT & Low-Latency Index](README.md) · Chapter 05 of 06

# 05. Mechanical Sympathy & Branchless C++

> **On a modern server core, arithmetic is nearly free — unpredictability is what burns your latency budget. Every nanosecond lost in hot-path C++ is a cache line the prefetcher missed, a branch the predictor flushed, or a line two cores fought over. Mechanical sympathy arranges data and control flow so the CPU's guessing machinery wins by default.**

---

## 1. The Engineering Problem

**Mechanical sympathy** — a phrase Martin Thompson borrowed from racing driver Jackie Stewart — means writing software that cooperates with the physical machine underneath. A server CPU is not a sequential interpreter; it is a speculative, pipelined, cache-fed machine executing *guesses* about your code.

Consider a C++ tick-to-trade strategy on kernel bypass: market data hits the Network Interface Card (NIC), the strategy decides, and an order leaves the wire. On a quiet afternoon median latency is **1.9 μs**, yet p99.9 spikes to **45 μs** — identical code, identical message sizes, zero locks, zero syscalls, zero disk I/O. Four hardware stalls manufacture that entire tail:

| Hardware Event | Typical Cost | Root Cause |
| :--- | :--- | :--- |
| LLC miss to DRAM | ~100–130 ns | Evicted / scattered data |
| Branch mispredict | ~15–20 cyc (~5 ns) | Input pattern shifted |
| False-shared line | 10–100+ ns/op | 2+ cores write same line |
| TLB miss / fault | Tens of ns–μs | 4 KiB pages / cold arena |

Here, Last-Level Cache (LLC) misses trigger Dynamic Random Access Memory (DRAM) round trips, and Translation Lookaside Buffer (TLB) misses force multi-step hardware page-table walks. Measuring a dependent pointer chase across a randomly shuffled cycle of cache lines exposes the hardware latency cliff directly:

```text
Dependent pointer-chase latency ladder (random order):
  16 KB :   1.55 ns/load  ┐ L1 plateau (~1 ns)
  64 KB :   1.15 ns/load  ┘
 256 KB :  10.23 ns/load  ┐ L2 plateau (~10 ns)
   4 MB :  12.52 ns/load  ┘
  16 MB :  29.47 ns/load  ─ L3 / SLC transition
  64 MB : 123.49 ns/load  ┐ DRAM plateau (~125 ns)
 256 MB : 131.42 ns/load  ┘  → ~100× cliff vs L1
```

Because that cliff is ~100×, even a tiny miss rate dominates average load latency:

```text
t_avg = t_L1 + miss_rate × (t_DRAM − t_L1)

At t_L1 ≈ 1.2 ns, t_DRAM ≈ 125 ns:
  1% miss rate → 1.2 + 0.01 × 123.8 ≈  2.4 ns (2× cost)
 10% miss rate → 1.2 + 0.10 × 123.8 ≈ 13.6 ns (11× cost)
```

In a web backend, p99 lives at millisecond scale (GC pauses, connection pools, N+1 queries). Here the entire latency budget is smaller than one young-generation GC pause, leaving room for only a few dozen 100 ns stalls. Pure Field-Programmable Gate Array (FPGA) paths hit tens to low hundreds of nanoseconds ([Ch 01](01-fpga-trading-pipelines.md)); kernel-bypass C++ targets low single-digit microseconds. You do not optimize instructions here — you optimize **predictions**.

---

## 2. The Mental Model in One Picture

A modern core retires 4–8 instructions per cycle across three coupled guessing loops. Get them right and execution runs at full width; break any contract and the core falls back to a 20–100× slower path.

```text
      C++ source → Compiler (LTO/PGO/BOLT) → Machine code
                            │
  ┌─────────────────────────┴──────────────────────────┐
  │                   ONE CPU CORE                     │
  │                                                    │
  │  ┌──────────────────────────────────────────────┐  │
  │  │ 1. BRANCH PREDICTOR (BTB + TAGE/Perceptron)  │  │
  │  │ Guesses target & direction before compare.   │  │
  │  │ Wrong → pipeline flush (~15–20 cyc / ~5 ns)  │  │
  │  └──────────────────────┬───────────────────────┘  │
  │                         ▼                          │
  │  ┌──────────────────────────────────────────────┐  │
  │  │ 2. OUT-OF-ORDER (OoO) EXECUTION ENGINE       │  │
  │  │ Decode → Rename → ~400+ ops in flight.       │  │
  │  │ Stalls only on data chains or cache misses.  │  │
  │  └──────────────────────┬───────────────────────┘  │
  │                         ▼                          │
  │  ┌──────────────────────────────────────────────┐  │
  │  │ 3. HARDWARE PREFETCHER + L1/L2 CACHES        │  │
  │  │ Next-line, stride & region prefetchers.      │  │
  │  │ Pointer chase → invisible → full DRAM stall  │  │
  │  └──────────────────────┬───────────────────────┘  │
  └─────────────────────────┼──────────────────────────┘
                            ▼
  ┌────────────────────────────────────────────────────┐
  │ L3 / DRAM + OTHER CORES (MESI Cache Coherence)     │
  │ Writer must take line Exclusive → false-sharing    │
  └────────────────────────────────────────────────────┘
```

Read this as a three-part contract: promise the branch predictor that control flow repeats, promise the prefetcher that addresses march linearly, and promise the coherence protocol that two cores never write the same cache line. Think of a cache line like a database heap page at 1/128th the size — touching one `int64_t` moves the whole 64-byte line. For the full L1/L2/L3 cache geometry and Modified-Exclusive-Shared-Invalid (MESI) state machine, see [OS Fundamentals Ch 02](../os-fundamentals/01-hardware-and-memory/02-cpu-caches-coherence-and-data-layout.md).

---

## 3. How It Actually Works

### 3.1 Superscalar OoO Pipelines & TAGE Branch Prediction

To keep an Out-of-Order (OoO) execution window of ~400+ in-flight instructions fed, the frontend must fetch the next instructions dozens of cycles before the deciding comparison executes. Two hardware predictors collaborate:

- **Branch Target Buffer (BTB):** a cache mapping branch address `X` to its last jump target (*where* to jump). AMD Zen 5 resolves **two** branch predictions per cycle with 16K-entry L1 and 8K-entry L2 BTBs.
- **History predictor:** modern CPUs use **TAgged GEometric history length (TAGE)** tables (indexing multiple tagged tables by geometrically increasing global branch histories and trusting the longest match) paired with perceptron-style predictors to guess *taken* vs *not-taken*.

When a guess is wrong, the core flushes all speculative work — costing **15–20 cycles (~5 ns)** on modern x86-64 server cores, and up to ~30 cycles on deeper, wider pipelines. Yet the folklore that "branches are slow" is backwards.

Consider 4 million synthetic messages with `type ∈ {0, 1, 2}` accumulated into three counters (verified with `-fno-vectorize -fno-slp-vectorize` so auto-vectorization cannot confound the measurement):

```cpp
// Branchy: 2 conditional branches per message
for (size_t i = 0; i < n; ++i) {
  if      (m[i].type == 0) acc[0] += m[i].qty;
  else if (m[i].type == 1) acc[1] += m[i].qty;
  else                     acc[2] += m[i].qty;
}

// Branchless table: type IS the array index
for (size_t i = 0; i < n; ++i) acc[m[i].type] += m[i].qty;
```

| Variant | Input Order | ns / msg | Takeaway |
| :--- | :--- | :--- | :--- |
| Branchy | Sorted | **0.790** | Predictable = free |
| Branchy | Shuffled | **5.392** | **6.8× slower** |
| Branchless table | Sorted | 2.168 | Data-chain stall! |
| Branchless table | Shuffled | **1.678** | Order-insensitive |

**Worked mispredict math:** on uniformly shuffled `{0, 1, 2}` data, Branch A (`type == 0`) is taken 1/3 of the time; a predictor settles on not-taken and misses `1/3` of messages. Branch B (`type == 1`) runs on the remaining `2/3` as a 50/50 coin flip, missing `2/3 × 1/2 = 1/3`:

```text
E[mispredicts / msg] = 1/3 + (2/3 × 1/2) = 0.667
penalty ≈ (5.392 − 0.790) ÷ 0.667 ≈ 6.9 ns (upper bound)

Mental cost model:
  t_branchy = t_work + p_mispredict × penalty
```

Look closely at row 3: the branchless version is **slower on sorted data** (2.168 vs 1.678 ns). On sorted data, every iteration updates the *same* `acc[k]`, creating a single loop-carried data-dependency chain gated by store-to-load forwarding latency. Shuffled input interleaves all three accumulators so the OoO engine overlaps three independent chains. **Branchless code is not universally faster — it is order-insensitive, trading control dependencies for data dependencies.**

In a real trading feed ([Ch 02](02-market-data-protocols-itch-ouch-sbe.md)), `if (msg == ADD)` (dominant on Nasdaq ITCH), loop bounds `i < n`, and `if (unlikely(err))` are nearly 100% predictable — leave them as branches. Only genuinely market-dependent checks (`px > best_bid`, `side == BUY`, hash-bucket collisions) are branchless candidates.

### 3.2 Branchless C++ Idioms & the Honest Break-Even Curve

Branchless programming replaces "jump on condition" with "compute both, select one" using three mechanisms:

1. **Conditional Move (`CMOV` on x86-64; `CSEL`/`CSINC` on AArch64):** reads two registers and a flag, writes one — no jump, no predictor state, no pipeline flush.
2. **Arithmetic bitmasking:** turns a boolean `{0, 1}` into `0` or `-1` (all-ones in two's complement) to blend values without branches — and vectorizes cleanly.
3. **Lookup tables / index arithmetic:** eliminates the condition by making the predicate an array index.

| Idiom | Branchy Form | Branchless Form |
| :--- | :--- | :--- |
| Min / max | `if (a<b) r=a; else r=b;` | `r = (a<b) ? a : b;` (`CMOV`) |
| Clamp | Two `if` statements | `min(max(x, lo), hi)` |
| Cond add | `if (c) s += v;` | `s += v & -(int64_t)c;` |
| Cond index | `if (c) i++;` | `i += (size_t)c;` |
| 2-way sum | `if (side) a+=q; else b+=q;` | `totals[side] += q;` |
| Branchless abs | `if (x < 0) x = -x;` | `m = x>>63; x = (x^m)-m;` |
| Count match | `if (p(x)) n++;` | `n += (size_t)p(x);` |

For `abs`, the arithmetic right shift `x >> 63` yields all-ones for negative 64-bit signed values and zero otherwise; XOR-then-subtract applies two's-complement negation only when negative. Branchless idioms are also constant-time, preventing timing side channels in security-sensitive code.

**The honest break-even curve:** going branchless pays a fixed cost every iteration (evaluating both arms plus extending the data-dependency chain through `CMOV`). It wins *only* when expected mispredict tax exceeds that fixed overhead:

```text
Go branchless iff:
  p_mispredict × penalty > t_branchless − t_branchy_work

Measured break-even: (1.678 − 0.790) ÷ 6.9 ≈ 0.13 (13%)

ns/msg
 5.4 │                                     / Branchy
     │                                   /
 2.0 │- - - - - - - - - - - - - - - - -/- - Branchless
     │           ← break-even (~13%)  /     (flat cost)
 0.8 │_________/____________________/
     └─────────────────────────────────────────→ p_mispred
     0%       13%                  50%
```

Below ~10–15% mispredict rate — or whenever `CMOV` lengthens a loop-carried dependency chain — **predictable branches beat `CMOV`**. For skewed paths, keep the branch and annotate with C++20 `[[likely]]` / `[[unlikely]]` (or `__builtin_expect`). Modern x86 ignores static hardware branch hints, but the *compiler* places the hot arm on the fall-through path and pushes cold code out of the L1 instruction cache (L1i).

**Always read the assembly before rewriting.** Benchmarking a textbook branchy binary search vs a hand-rolled branchless one over 64, 1,024, and 65,536 price levels shows zero win (5.03 vs 5.11 ns at 64 entries; 36.13 vs 35.75 ns at 65,536) because Clang already if-converted the branchy source:

```asm
LBB0_1:                 ; "branchy" binary search body
  ldr   w10, [x0, x9, lsl #2]
  cmp   w10, w2
  csel  x1, x1, x9, lt  ; compiler emitted branchless sel
  csinc x8, x8, x9, ge  ; compiler emitted select+inc
  cmp   x8, x1
  b.lo  LBB0_1          ; only the loop branch remains
```

**Correctness trap:** `CMOV` and bitmasks execute *both* sides, including memory loads. Hand-masking `(p != nullptr) ? *p : 0` hoists `*p` out of the null check and segfaults (Intel Advanced Performance Extensions (APX) adds conditional-faulting loads, but do not assume target silicon ships it enabled without verifying).

### 3.3 Eliminating Virtual Dispatch, Compile-Time Codegen & Exceptions

Folklore says "virtual calls are slow." Measuring 2 million events across three handler types exposes the real bottleneck:

| Dispatch Mechanism | Input Order | ns / event |
| :--- | :--- | :--- |
| Virtual call (`vtable`) | Shuffled | **7.409** |
| Virtual call (`vtable`) | Sorted | **1.150** |
| Table index | Shuffled | **1.667** |

The same virtual call runs **6.4× slower** when shuffled. The vtable load is cheap; the **unpredictable indirect branch** thrashing the BTB causes the stall. Four ways to eliminate it:

1. **Batch by type:** bucket events by kind and execute a monomorphic loop per bucket (standard in vectorized engines like DuckDB and ClickHouse; best for feed handlers and backtests where batching latency is acceptable).
2. **Closed-world `switch` / `std::variant` + `std::visit`:** wire protocols like ITCH have a fixed message set; closing the set lets the compiler inline every handler with zero indirect jumps.
3. **Curiously Recurring Template Pattern (CRTP) & `final`:** resolves polymorphism at compile time via a base class templated on its derived type, or enables compiler devirtualization. Never pass `std::function` on a hot path — it type-erases via opaque indirect calls and can heap-allocate; template the callable instead.
4. **Compile-time `constexpr` & C++26 static reflection (`^^`):** precompute lookup tables at compile time and generate zero-copy ITCH / Simple Binary Encoding (SBE) codecs straight from schemas with zero runtime dispatch.

**Zero-overhead error handling (`-fno-exceptions` vs `std::expected`).** C++ exceptions are called "zero cost" on the happy path, yet they degrade hot paths in three ways: unwind metadata (`.eh_frame`) and landing pads inflate code size in L1i, exception edges constrain instruction reordering and inlining, and a single `throw` walks DWARF unwind tables for microseconds (1,000× a nanosecond budget). Latency-critical builds compile with `-fno-exceptions` and return integer error codes or C++23 `std::expected<T, E>` (value-returned in registers behind a predictable `[[unlikely]]` check).

### 3.4 Data-Oriented Design: Layout, Hot/Cold Splitting & Alignment

Object-Oriented Programming (OOP) organizes code around entities; **Data-Oriented Design (DOD)** organizes memory around the exact bytes each hot transformation streams.

**Eliminating struct padding:** C++ aligns each field to its natural boundary. Ordering members widest-to-narrowest eliminates interior holes, and `static_assert(sizeof(T) == N)` prevents silent layout regressions in CI:

```cpp
struct Bad {           // 32 B: 14 B wasted on padding
  uint8_t side;        // 1 + 7 pad
  int64_t price;       // 8
  uint8_t type;        // 1 + 3 pad
  uint32_t qty;        // 4
  uint8_t flags;       // 1 + 7 pad
};
struct Good {          // 16 B: 1 trailing pad byte only
  int64_t price;       // 8 (widest first)
  uint32_t qty;        // 4
  uint8_t side, type, flags;
};
static_assert(sizeof(Good) == 16);
```

**Hot/cold splitting & Structure of Arrays (SoA) vs Array of Structs (AoS):** scanning 1 million price levels to compute `sum += price × qty` over a 96-byte fat AoS struct streams 101 MB at **1.382 ns/level**. Splitting into two flat `int64_t` SoA arrays streams 17 MB at **0.237 ns/level** — **5.9× faster** for identical arithmetic, purely by moving 6× fewer bytes. (AoS still wins when a single pass mutates *most* fields of one record; lay out along the axis you traverse.)

```text
AoS (96 B/level): [px qty ...80 B cold...][px qty ...80 B]
  → 83% of DRAM bandwidth wasted on cold fields

SoA (16 B/level): [px px px px px...] + [qty qty qty...]
  → 100% useful bytes; both streams hardware-prefetchable
```

Hardware prefetchers (next-line, stride, and 4 KiB region streamers) vanish on pointer-chasing containers (`std::list`, `std::map`, chained hash buckets). In a Limit Order Book (LOB; [Ch 03](03-limit-order-book-and-matching-engine.md)), DOD replaces them with a flat tick-indexed price array, an intrusive index-linked order slab, an open-addressed ID table, and **`uint32_t` 4-byte indices** instead of 8-byte pointers (doubling nodes per line and surviving arena relocation). Back large arenas with **2 MiB huge pages** (`TLB_reach = TLB_entries × page_size`, multiplying reach 512×), pre-fault every page at startup, and lock RAM with `mlockall(MCL_CURRENT | MCL_FUTURE)` ([OS Fundamentals Ch 03](../os-fundamentals/01-hardware-and-memory/03-virtual-memory-tlb-and-paging.md)).

**False sharing & `alignas(128)`:** when multiple threads run `fetch_add(1, memory_order_relaxed)` on *independent* counters sharing one cache line, MESI ownership ping-pongs and performance collapses as core count rises:

| Configuration | ns / op | Scaling vs 1T |
| :--- | :--- | :--- |
| 1 thread, own line | 2.71–2.88 | 1.0× baseline |
| 2 threads, **same line** | 10.28–10.80 | **~4× worse** |
| 4 threads, **same line** | 40.95–45.46 | **~16× worse** |
| 4 threads, **padded** | **2.69** | **1.0× perfect** |

False sharing strikes Single-Producer Single-Consumer (SPSC) ring head/tail cursors (why LMAX Disruptor, Aeron, and Chronicle pad cursors — [Ch 06](06-low-latency-java-aeron-chronicle-disruptor.md)), per-thread `stats[tid]` arrays, and adjacent sequence/flag fields. On x86-64 servers, pad independently written hot atomics to **`alignas(128)`** — not 64 — because Intel's adjacent-line prefetcher pulls in the sibling 64-byte line of a 128-byte pair. Beware `std::hardware_destructive_interference_size`: its ABI value varies (e.g., 256 on Apple/ARM64) and triggers GCC `-Winterference-size` warnings across translation units.

### 3.5 Compiler Pipeline: Inlining, PGO, BOLT & SIMD Intrinsics

You ship machine code, not C++. **Inlining** is the master optimization: constant propagation, dead-code elimination, `CMOV` if-conversion, and vectorization all stop at a call boundary the optimizer cannot see through.

| Flag / Tool | What It Enables | Production Practice |
| :--- | :--- | :--- |
| `-O2` / `-O3` + `-flto` | Cross-TU inlining | Measure O2 vs O3 |
| `-march=native` | Target CPU's Instruction Set Architecture (ISA) | Pin to deployed SKU |
| PGO / AutoFDO | Profile-guided layout | Replay market data |
| LLVM **BOLT** | Post-link ELF reorder | Needs LBR + relocs |

- **Profile-Guided Optimization (PGO):** `-fprofile-generate` / `-fprofile-use` (or sampled Automatic Feedback-Directed Optimization (AutoFDO)) tells the compiler which branches are hot so it packs hot blocks contiguously in L1i. Always train on **replayed market-data sessions**, never unit tests.
- **LLVM BOLT (Binary Optimization and Layout Tool):** rewrites the already-linked ELF binary (`--emit-relocs`) using `perf` Last Branch Record (LBR) hardware branch samples (`-reorder-blocks`, `-reorder-functions`, `-split-functions`), extracting extra L1i and iTLB wins after Link-Time Optimization (LTO) and PGO.
- **Single Instruction, Multiple Data (SIMD) & `__restrict`:** AVX2/AVX-512 intrinsics and C++26 `std::simd` are **throughput** tools — strong for scanning book levels, batch risk checks, and fixed-width parsing — whereas single-message tick-to-trade is a **latency** problem where register-packing overhead or downclocking can hurt. Mark non-aliasing pointers `__restrict` to kill defensive reloads, and **never** pass `-ffast-math` or `-Ofast` on pricing code (use integer ticks instead).

---

## 4. In Production & Live Inspection

**Modern server hardware & toolchain (late 2026):** trading desks deploy AMD EPYC 9006 "Venice" (Zen 6, up to 96 cores, PCIe 6.0, 16 DDR5 channels), EPYC 9005 "Turin" (Zen 5, 48 KiB L1d, 1 MiB private L2, 32 MiB L3 per Core Complex Die (CCD)), and Intel Xeon 6 "Granite Rapids" (2 MiB L2/core, DDR5-8800). With 1–2 MiB of private L2 per core, an entire hot order book lives inside private cache. Firms buy highest sustained clock over core count, disable Simultaneous Multithreading (SMT) and C-states, pin hot threads to one CCD on the NIC's Non-Uniform Memory Access (NUMA) node, and run kernel bypass ([OS Fundamentals Ch 15](../os-fundamentals/04-ebpf-and-kernel-bypass/15-kernel-bypass-dpdk-af-xdp-and-spdk.md), [Ch 20](../os-fundamentals/06-low-latency-labs-and-drills/20-low-latency-tuning-playbook.md)).

On the software side, GCC 16.x / Clang and Linux 6.12/6.18 LTS (and 7.1.x) bring C++26 primitives tailored to low-latency engines: `std::inplace_vector` (zero-heap fixed vector), `std::simd`, `<hazard_pointer>` and Read-Copy-Update (`<rcu>`) for lock-free reclamation, Contracts (`pre`/`post`), and `^^` static reflection.

**Cache warming:** because a strategy may sit quiet for seconds between market opportunities, its instructions and order book get evicted. Production systems continuously replay synthetic ticks through the entire decision path and drop the order right before NIC transmit, keeping L1i, L1d, TLB, and TAGE/BTB predictors hot nonstop.

**Live inspection & static analysis commands:**

```bash
# 1. Hardware counters & Top-Down bottleneck triage
perf stat -e cycles,instructions,branch-misses,\
L1-dcache-load-misses,LLC-load-misses,dTLB-load-misses \
  ./matching_engine

perf stat --topdown -a -- ./matching_engine

# 2. Static port & CMOV dependency chains (llvm-mca)
clang++ -O3 -march=znver5 -S -o - hot.cpp \
  | llvm-mca -mcpu=znver5 -timeline

# 3. Inspect auto-vectorization decisions
clang++ -O3 -Rpass=loop-vectorize \
  -Rpass-missed=loop-vectorize -c scan.cpp
```

Use Top-Down slots (*Retiring*, *Bad Speculation*, *Frontend Bound*, *Backend Bound*) before touching code so you never micro-optimize arithmetic in a loop that is 80% backend-bound on DRAM. On **Compiler Explorer (Godbolt)**, check five items in order: (1) did `cmov`/`csel` replace the branch? (2) any stray `call` inside a hot loop? (3) `xmm`/`ymm`/`zmm` vector registers used? (4) redundant loads from pointer aliasing? (5) stack spills from register pressure?

**Honest nanosecond timing & Coordinated Omission:**

| Timer | Cost | Caveat |
| :--- | :--- | :--- |
| `rdtsc` / `rdtscp` (x86) | ~10–30 cyc | Reordered unless fenced |
| `cntvct_el0` (ARM64) | ~10–20 cyc | Lower-frequency counter |
| `clock_gettime` (vDSO) | ~20–30 ns | Virtual Dynamic Shared Object |
| NIC HW timestamp | ~0 to CPU | Ground truth ([Ch 04](04-clock-sync-white-rabbit-and-hw-timestamping.md)) |

On x86, fence invariant Time Stamp Counter reads (`lfence; rdtsc` before, `rdtscp; lfence` after) on a pinned core and calibrate `tsc_hz` against `clock_gettime` (`ns = Δtsc × 1e9 ÷ tsc_hz`). Never trust a closed-loop load generator — it suffers **Gil Tene's Coordinated Omission**:

```text
Open loop (truth):  send: | | | | | | | | | |
                    svc:  ###[=== STALL ===]###
  latency_i = t_complete_i − t_intended_i (catches tail)

Closed loop (lie):  send: | | |             | |
                    svc:  ###[=== STALL ===]###
  → only 1 slow sample recorded; p99.9 looks falsely clean
```

Drive traffic open-loop at a fixed schedule from a separate core or machine, measure `t_complete_i − t_intended_i`, and aggregate percentiles in a zero-allocation **HdrHistogram** (High Dynamic Range histogram). Never report a mean.

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

| Failure Mode | Symptom / Trap | Triage / Fix |
| :--- | :--- | :--- |
| Blind `CMOV` rewrite | Slower on skewed data | Keep branch below ~13% |
| Masked null load | Segfault on `p == null` | Keep branch; never hoist |
| Expensive cold arm | 15× slower common case | Branch + `[[unlikely]]` |
| Unfenced `rdtsc` | Impossibly low timings | `lfence; rdtsc` / `rdtscp` |
| Bad SW prefetch | Evicts live L1 data | `__builtin_prefetch` 1 ahead |
| Dead-code elision | Benchmark measures 0 | `asm volatile("" :: "r"(x))` |

- **Benchmark hygiene:** discard warm-up iterations (cold TLB and untrained BTB), pin to a known performance core (avoiding P-core to E-core migration), control thermals, verify `-fno-vectorize` when isolating branch effects, and ensure the timing call does not dwarf the measured region.
- **When NOT to optimize in C++:**
  - **Sub-microsecond deterministic reflexes:** put risk checks and simple triggers in an FPGA ([Ch 01](01-fpga-trading-pipelines.md)); keep C++ for strategy logic that changes weekly.
  - **Single-digit microsecond budgets + team velocity:** zero-GC Java with Aeron, Chronicle, and Disruptor ships faster ([Ch 06](06-low-latency-java-aeron-chronicle-disruptor.md)); Rust shares C++'s exact machine model with stronger safety, while Go's GC and scheduler add tail jitter.
  - **Hand-written assembly:** almost always loses to modern C++ + LTO + PGO + BOLT across chip generations.
  - **Cold control-plane code:** never sacrifice readability outside measured hot loops.

---

## 6. 60-Second Cheat Sheet

- **Predictability is latency:** L1 (~1 ns) → L2 (~10 ns) → DRAM (~125 ns); just a **1%** LLC miss rate doubles average load cost (`t_avg = t_L1 + miss_rate × (t_DRAM − t_L1)`).
- **Predictable branches are free; unpredictable ones cost ~7×:** TAGE/BTB pipeline flushes cost ~15–20 cycles (~5 ns on x86); 0.790 ns sorted vs 5.392 ns shuffled.
- **Branchless is order-insensitive, not universally faster:** break-even is ~13% mispredicts; `CMOV` on predictable data loses to branches via loop-carried data-dependency chains.
- **Read assembly before rewriting:** compilers already if-convert simple `if`s to `cmov`/`csel`; use `[[likely]]`/`[[unlikely]]` to pack hot code in L1i.
- **Virtual isn't slow — unpredictable indirect calls are:** shuffled virtual dispatch cost 6.4× sorted; eliminate via batching, `switch`/`std::variant`, CRTP, or `final` (never `std::function`).
- **DOD beats OOP by moving fewer bytes:** SoA ran 5.9× faster than fat AoS; order fields widest-first, split hot/cold, use `uint32_t` indices, and pad cross-core atomics to `alignas(128)` (avoiding 16× false sharing at 4 cores).
- **Let the compiler & OS work:** `-fno-exceptions` + `std::expected`, `-flto`, market-replay PGO, LLVM BOLT with LBR, 2 MiB huge pages (`mlockall`), and nonstop cache warming.
- **Measure open-loop truth:** Top-Down `perf stat`, `llvm-mca`, fenced `rdtsc`, and `t_complete − t_intended` in `HdrHistogram` to defeat coordinated omission.

---

**Previous:** [04. Clock Sync: White Rabbit & Hardware Timestamping](04-clock-sync-white-rabbit-and-hw-timestamping.md) | **Index:** [HFT & Low-Latency](README.md) | **Next:** [06. Low-Latency Java: Aeron, Chronicle & Disruptor](06-low-latency-java-aeron-chronicle-disruptor.md)
