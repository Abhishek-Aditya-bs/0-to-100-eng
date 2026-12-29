[← OS Fundamentals Index](../README.md) · Chapter 02 of 22 · Track: Hardware & Memory Floor

# 02. CPU Caches, Coherence & Data Layout

> **A modern server core retires several instructions per nanosecond yet waits ~80 ns for main memory. On real backend workloads, "CPU-bound" rarely means arithmetic-bound — it means the core is parked waiting for 64-byte cache lines. Performance is governed by how many distinct lines you touch and in what order.**

---

## 1. The Engineering Problem

A 2026 server core running at 3–4 GHz retires 6–8 instructions per clock cycle — roughly one instruction every ~40 picoseconds when operands are ready. A load that misses every cache and hits Dynamic Random Access Memory (DRAM) costs ~80 ns: **2,000× the cost of an instruction**.

Walk a Java `List<Order>` of 10 million objects to sum one field. The loop body is three instructions, yet it takes ~900 ms while `top` reports 90% CPU usage. The core is not executing math; it is **stalled** waiting for cache lines, and OS profilers count stalled on-CPU cycles as busy.

Hardware cannot simply make main memory as fast as caches due to physics and cell density:

| Property | SRAM (Caches) | DRAM (Main RAM) |
| :--- | :--- | :--- |
| Cell design | 6 transistors (latch) | 1 transistor + 1 cap |
| Access time | Sub-nanosecond | Tens of nanoseconds |
| Density & cost | Low / very expensive | ~100× denser / cheap |
| Refresh needed | No (always readable) | Yes (destructive read) |

Static Random Access Memory (SRAM) holds each bit in a continuously readable latch; DRAM stores charge on a leaking capacitor that requires sensing, amplification, and write-back on every read, plus signal propagation across centimetres of board trace.

Scale a 4 GHz core (0.25 ns/cycle) by 1 billion so 1 cycle = 1 second:

| Event | Real Latency | If 1 Cycle = 1 s |
| :--- | :--- | :--- |
| Execute 1 instruction | ~0.05–0.25 ns | ~1 second |
| L1d / L2 / L3 hit | 1 / 4 / 12 ns | 4 s / 16 s / 50 s |
| Local / remote DRAM | 80 / 130 ns | 5 min / 9 min |
| NVMe SSD / DC RTT | 80 / 250 µs | 3.7 days / 12 days |
| Cross-region RTT | ~70 ms | ~9 years |

No senior engineer puts a cross-region RPC inside a hot loop, yet chasing a pointer to a cold heap object is a five-minute round trip at CPU scale. Two programs executing the exact same instruction count can differ by 30× in wall time purely from memory access order.

---

## 2. The Mental Model in One Picture

Every cache level is a transparent hardware hash table keyed by address. Like Redis in front of PostgreSQL, it is a read-through hierarchy — except you cannot pick the key (it is derived mechanically from the address), granularity is fixed at one **cache line**, and eviction happens silently with no Time-To-Live (TTL) or callback.

```text
  ┌────────────────────────────────────────────────┐
  │ Registers      ~1 KB       0 cy   (per core)   │
  ├────────────────────────────────────────────────┤
  │ L1d / L1i      32-192 KB   4-5 cy (per core)   │
  ├────────────────────────────────────────────────┤
  │ L2             1-3 MB     14-20 cy (private)   │
  └───────────────────────┬────────────────────────┘
                          ▼
  ┌────────────────────────────────────────────────┐
  │ L3 / LLC       32-1024 MB 40-90 cy (shared)    │
  └───────────────────────┬────────────────────────┘
                          ▼ memory controller
  ┌────────────────────────────────────────────────┐
  │ Local DRAM     ~70-110 ns                      │
  │ Remote DRAM    +30% to +80% (cross-socket)     │
  └────────────────────────────────────────────────┘
  Every transfer moves ONE aligned cache line
  (64 B on x86-64/ARM64 servers; 128 B on Apple).
```

On x86-64 servers, the Last Level Cache (LLC) is L3; some ARM and Apple chips add a System Level Cache (SLC) shared with GPUs. Modern server silicon shapes real tuning targets:

| Late-2026 Silicon | L1d / L2 (Private) | L3 / LLC Topology |
| :--- | :--- | :--- |
| AMD EPYC Turin (Zen 5) | 48 KB / 1 MB | 32 MB per 8-core CCD |
| AMD EPYC Venice (Zen 6) | Up to 256 cores | >1 GB w/ 3D V-Cache |
| Intel Xeon 6 Granite | 48 KB / 2 MB | ~3 MB/core (~504 MB) |
| Intel Clearwater Forest | E-core (Intel 18A) | High-density shared |
| Apple Silicon (M4/M5) | 128 KB / shared L2 | 128 B coherence line |

Three hardware realities matter immediately in production:
- **Chiplet boundaries:** On AMD EPYC, L3 is shared *within* an 8-core Core Complex Die (CCD), not across the socket. Two threads on different CCDs share nothing below DRAM, behaving nearly like separate Non-Uniform Memory Access (NUMA) nodes — making CPU pinning critical (see [Chapter 07](../02-kernel-and-concurrency/07-scheduling-eevdf-cgroups-and-isolation.md)).
- **Inclusion policies:** Inclusive L3 duplicates L1/L2, so an L3 sweep triggers back-invalidations of hot L1 lines; exclusive caches keep a line in only one level (higher capacity, more fill traffic). AMD uses a non-inclusive **victim cache** (L3 holds lines evicted from L2, so effective capacity ≈ `L2 + CCD L3 share`); modern Intel servers also use non-inclusive L3, while 2 MB private L2s keep medium working sets off the mesh.
- **Line size portability:** All x86-64 and most ARM64 servers use **64-byte** lines. On Apple Silicon (M4/M5), `sysctl hw.cachelinesize` reports **128 bytes** (L2 and coherence operate at 128 B even though L1d refills 64 B sectors internally), so 64-byte padding still false-shares on macOS.

---

## 3. How It Actually Works

### 3.1 Cache Lines & Wasted Bandwidth Math

Asking for a single `byte` at `0x...045` fetches the entire aligned 64-byte line (`0x...040..0x...07F`). Spatial locality is free (a sequential `long[]` gets 8 values per miss), while a misaligned 64-byte struct straddling a boundary pays two fills — and a split atomic across a line boundary on x86 triggers a catastrophic bus lock.

Suppose you sum one 8-byte field from 1,000,000 objects of 128 bytes each:

```text
  useful bytes  = 1,000,000 × 8 B   =  8 MB
  lines fetched = 1,000,000 × 64 B  = 64 MB
  efficiency    = 8 / 64            = 12.5%
```

Seven-eighths of your DRAM bandwidth moved fields you never read. Moving that field into its own `long[]` cuts memory traffic 8× with zero algorithmic change.

### 3.2 Set-Associativity, VIPT & Power-of-Two Conflict Misses

Searching all 768 lines of a 48 KB L1 in parallel would blow the 4-cycle budget, while direct mapping (1 slot per address) causes constant collisions. Caches compromise with **set-associativity**: `S` sets of `W` ways each, governed by `cache_size = sets × ways × line_size`.

Work the bit split on Zen 5's 48 KB, 12-way, 64-byte L1d for address `0x7F3A_C01D_E4A8`:

```text
  L1 sets = 49,152 ÷ (12 × 64) = 64 sets
  Bits: [63..12 Tag] [11..6 Set: 6b] [5..0 Offset: 6b]

  low 12 bits = 0x4A8 = 1192
  offset = 1192 mod 64 = 40  (byte 40 in line)
  L1 set = 1192 div 64 = 18  (check: 18×64 + 40 = 1192)
  tag    = 0x7F3AC01DE

  Zen 5 L2 (1 MB, 16-way -> 1024 sets, bits 15..6):
  low 16 bits = 0xE4A8 = 58536 -> L2 set = 914
```

Notice `64 sets × 64 B = 4,096 B` — one 4 KiB page. L1 is **Virtually Indexed, Physically Tagged (VIPT)**: the core indexes L1 with virtual bits *in parallel* with the Translation Lookaside Buffer (TLB, [Chapter 03](03-virtual-memory-tlb-and-paging.md)). That is alias-free only while `index_bits + offset_bits ≤ 12`. To grow L1 past 32 KB (8-way) without breaking VIPT, vendors bumped associativity to 12-way (48 KB) or split L1 into tiers (e.g., 48 KB + 192 KB L1.5) instead of adding sets. Eviction within a full set uses tree pseudo-Least-Recently-Used (PLRU) at L1/L2 and scan-resistant insertion at LLC.

The **set span** (`sets × 64 B`) is 4 KiB for 64-set L1d, 64 KiB for 1 MB L2, and 128 KiB for 2 MB L2. Any two addresses separated by a multiple of the set span collide in the exact same set.

Beyond compulsory (first touch) and capacity (working set > cache) misses, **conflict misses** ambush power-of-two layouts. Walk a column of `double[1024][512]` (row stride = `512 × 8 = 4,096 B`):

```text
  a[i][j] stride = 4096 B = L1 set span (64 × 64 B)
  (i × 4096 >> 6) & 63 = 0  -> ALL 1024 rows hit 1 set!
  12 ways usable -> 768 B effective L1 out of 48 KB!
  L2 (1024 sets): (i × 64) mod 1024 hits only 16 sets.

  Fix: pad row to 520 doubles (4160 B = 65 lines)
  gcd(65, 1024) = 1 -> visits ALL L1 and L2 sets.

  524,288 column elements:
    Thrashing: 524,288 × ~40 ns           ≈ 21.0 ms
    Padded:    65,536 fills × 80 ns ÷ 10  ≈  0.5 ms
```

Paying 1.5% extra memory yields ~40× speedup. In real backends this hits power-of-two `HashMap` tables, 256 B/4096 B record arrays, `state[tid * 4096]` arrays, and x86 **4K aliasing** (loads 4,096 B from an in-flight store share the low 12 bits, forcing load replay during `memcpy`).

### 3.3 MESI Coherence, RFO, HITM & False Sharing

Hardware cache coherence is a single-leader replication protocol per 64-byte line: either **one writer** or **many readers**. Every line sits in one of four Modified-Exclusive-Shared-Invalid (MESI) states:

```text
  [I: Invalid] --read miss (alone)--> [E: Exclusive]
       │                                    │ local write
       │ read miss (shared)                 ▼
       ▼                             [M: Modified]
  [S: Shared]  <--other core reads-----(writeback)
       │         (or another writes -> I)
       └──local write = RFO (invalidate peers)──► [M]
```

To write a Shared line, a core issues a **Read-For-Ownership (RFO)** to invalidate every peer. If another core holds that line in **M**, the snoop returns **Hit-Modified (HITM)**, forcing a cross-core transfer. Intel extends MESI with **F**orward (MESIF, one sharer replies); AMD uses **O**wned (MOESI, share dirty lines without DRAM writeback). On 128–256 core sockets, broadcast snoops saturate the mesh, so hardware maintains a **directory / snoop filter** tracking sharers.

Approximate write cost ladder:
1. Already in **M** or **E** in local L1: **~1 ns**
2. In **S** (RFO, no peer writer): **~20–40 ns**
3. **HITM** on sibling core (same die): **~40–90 ns**
4. **HITM** across AMD CCD: **~100+ ns**
5. **HITM** across sockets: **~130–250 ns**

`volatile`, `AtomicLong`, and C++ `memory_order` do **not** implement coherence — MESI is always active. They control local store-buffer draining and compiler/CPU ordering ([Chapter 08](../02-kernel-and-concurrency/08-memory-models-barriers-and-futexes.md)).

**False sharing** occurs when two cores write *different* variables sharing one 64-byte line:

```text
  ONE 64-byte cache line
  ┌─────────────┬─────────────┬────────────────────┐
  │ hits (8 B)  │ misses (8 B)│   48 unused bytes  │
  └──────┬──────┴──────┬──────┴────────────────────┘
     core 0 writes   core 1 writes -> RFO/HITM ping-pong

  10 ns work + 1 ns private L1 write  = 11 ns/iter
  10 ns work + 40 ns HITM ping-pong   = 50 ns/iter (~4.5×)
```

Store buffers and out-of-order execution can soften the measured ratio (while wrecked prefetch streams can worsen it), yet adding more threads causes negative scaling. If two threads genuinely write the *same* counter (**true sharing**), padding does nothing — shard per thread (`LongAdder`), batch locally, or move to a single-writer ring buffer ([Chapter 09](../02-kernel-and-concurrency/09-lock-free-rcu-and-ring-buffers.md)).

### 3.4 Prefetchers, MLP & Non-Temporal Stores

Even with ideal layout, every cold line is a compulsory miss. Hardware prefetchers convert latency into bandwidth using **Memory-Level Parallelism (MLP)** — keeping 10–16 misses concurrently in flight inside **Miss Status Holding Registers (MSHRs)** / line-fill buffers. By Little's Law:

```text
  bandwidth = (MSHRs × 64 B) ÷ latency
  MLP = 12 (array scan):  (12 × 64 B) ÷ 80 ns = 9.6 GB/s
  MLP = 1  (LinkedList):  ( 1 × 64 B) ÷ 80 ns = 0.8 GB/s
```

One core cannot saturate a 400+ GB/s DDR5/MRDIMM socket alone; pointer chasing collapses MLP to 1 because `node->next` cannot be requested until `node` arrives — 12× slower than an array scan.

Cores combine five hardware prefetchers: **adjacent-line** (pulls buddy line in a 128 B pair — why HotSpot defaults padding to 128 B), **L1 Instruction-Pointer (IP) stride** (tracks constant stride per load instruction), **L2 streamer** (ascending/descending runs), **spatial/region**, and **next-page**. Hardware help degrades cleanly by pattern: sequential forward/backward (full streaming) > constant stride & 8–32 interleaved streams > indirect gathers (`values[index[i]]`) > pointer chases & random map lookups (hopeless). Classic prefetchers also stop at every **4 KiB page boundary** because they operate on physical addresses and cannot trigger TLB walks:

```text
  4 KiB pages (64 lines each):
  [▓▓▓▓▓▓▓▓▓] [▓▓▓▓▓▓▓▓▓] [▓▓▓▓▓▓▓▓▓]
   ^train      ^RE-train   ^RE-train   (~2 misses/page)
  2 MiB huge page = 32,768 lines -> train once!
```

Huge pages ([Chapter 03](03-virtual-memory-tlb-and-paging.md)) accelerate sequential scans both by cutting TLB misses and by eliminating 4 KiB prefetcher stalls. Note that Apple Silicon's Data-Memory-Dependent Prefetcher (DMP) speculates through pointer-like loaded values — a speculative side-channel surface (GoFetch, [Chapter 16](../05-isolation-time-and-tracing/16-boot-ipc-and-linux-security-primitives.md)).

Reach for **software prefetch** only when addresses are known `DIST` iterations ahead (e.g., hash-join probes or `values[index[i]]` gathers):

```c
// DIST = latency / iter_time = 80 ns / 5 ns = 16
// Exceeds ~12 MSHRs -> benchmark DIST = 8, 12, 16!
for (int i = 0; i < n; i++) {
    __builtin_prefetch(&values[index[i + DIST]], 0, 1);
    sum += values[index[i]];
}
```

When bulk-writing data you will not immediately read (zeroing buffers, Direct Memory Access / DMA frames), normal stores issue an RFO first — moving **128 B** (64 B read + 64 B writeback) per 64 B written while evicting hot data. **Non-temporal stores** (`movnt*` / `_mm_stream_*` on x86, `stnp` on ARM64) bypass cache via write-combining buffers (64 B traffic = 2× savings) and require an `sfence` before readers observe them. Companion cache instructions include `prefetchnta`, `clflush`/`clflushopt` (evict), and `clwb` (writeback cleanly for persistent memory).

---

## 4. In Production & Live Inspection

### 4.1 Measuring Before Optimizing

Never guess a cache problem. Query hardware geometry first, then follow the five-step `perf` triage:

```bash
# 1. Inspect cache topology & line size
lscpu -C
getconf LEVEL1_DCACHE_LINESIZE
# Or /sys/devices/system/cpu/cpu0/cache/index0/*
sysctl hw.cachelinesize hw.l1dcachesize   # macOS

# 2. Top-down Microarchitecture Analysis (TMA)
perf stat --topdown -a sleep 5
# Buckets: Retiring | Bad Spec | Frontend | Backend
# Only tune caches if Backend -> Memory Bound dominates!

# 3. Cache miss ratios & IPC
perf stat -e cycles,instructions,\
L1-dcache-loads,L1-dcache-load-misses,\
LLC-loads,LLC-load-misses ./svc

# 4. Pinpoint exact source lines (PEBS/IBS precise :pp)
perf record -e LLC-load-misses:pp -c 10000 -g -- ./svc
perf report --sort=symbol,srcline

# 5. Catch false sharing (HITM) & data source (NUMA)
perf c2c record -- -a sleep 10 && perf c2c report --stdio
perf mem record -t load -- ./svc && perf mem report
```

Use these rules of thumb to read `perf stat` output:

| Counter Metric | Healthy | Suspicious |
| :--- | :--- | :--- |
| Instructions/Cycle (IPC) | > 1.5 | < 0.7 (stalling) |
| L1d miss rate | < 3% | > 10% (bad stride) |
| LLC miss rate | < 10% | > 50% (hitting DRAM) |
| LLC misses / instruction | < 0.001 | > 0.01 (memory-bound) |

In `perf c2c`, two *different* symbols at different offsets of the same cacheline with high `Rmt/Lcl Hitm` is textbook false sharing; the *same* symbol across cores is true sharing. (`perf c2c` uses Precise Event-Based Sampling (PEBS) on Intel, Instruction-Based Sampling (IBS) on AMD — unsupported on Zen 3 — and Statistical Profiling Extension (SPE) on ARM64.) For diagnostic ablation on Intel, Model-Specific Register (MSR) `0x1A4` bits 0–3 disable L2 streamer, L2 adjacent, L1 next-line, and L1 IP-stride prefetchers (`wrmsr -a 0x1a4 0xf`, restore with `0x0`). For continuous <1% production sampling, attach eBPF to Performance Monitoring Unit (PMU) events ([Chapter 14](../04-ebpf-and-kernel-bypass/14-ebpf-xdp-and-kernel-observability.md)).

To stop noisy-neighbor pods evicting a hot service's L3 on 128–256 core hosts, partition LLC ways via Linux `resctrl` using Intel Resource Director Technology (RDT) / AMD Quality of Service (QoS) — Cache Allocation Technology (CAT), Code and Data Prioritization (CDP), Memory Bandwidth Monitoring (MBM), and Memory Bandwidth Allocation (MBA):

```bash
mount -t resctrl resctrl /sys/fs/resctrl
R=/sys/fs/resctrl/payments && mkdir "$R"
# Reserve upper 8 L3 ways (contiguous bitmask)
echo "L3:0=ff00;1=ff00" >  "$R/schemata"
echo "MB:0=100"         >> "$R/schemata"
echo <pid>              >  "$R/tasks"
```

### 4.2 Cache-Friendly Java & C++ Data Layout

In HotSpot, `Order[]` is an array of 4-byte references (under compressed ordinary object pointers for heaps <32 GB), so iterating `Order[]` streams references sequentially then chases random heap pointers. JDK 25 Long-Term Support (LTS) introduced 8-byte Compact Object Headers (JEP 519), and **JDK 27 (Sep 2026) enabled them by default (JEP 534)**, cutting heap footprint 10–20% automatically. The Vector API is in its 12th incubator (JDK 27, JEP 537), while Project Valhalla value-object flattening targets JDK 28+.

Until flattened arrays ship, Java's biggest levers are pure layout:
- **Struct-of-Arrays (SoA) over Array-of-Structs (AoS):** Replace `Order[]` with parallel `long[] ids; double[] pxs; int[] qtys;` so hot loops touch `n/8` prefetched lines instead of `n` chases.
- **Primitive & flat collections:** Replace `HashMap` node chains with open-addressed maps (Agrona `Int2ObjectHashMap`, fastutil, Eclipse Collections).
- **Thread-Local Allocation Buffer (TLAB) locality:** HotSpot bump-pointer allocates consecutively inside a thread's TLAB — allocate objects that are traversed together *in traversal order*, and benchmark Java Microbenchmark Harness (JMH) `perfnorm` misses across compacting Garbage Collectors (G1, Shenandoah, ZGC), verifying field offsets with Java Object Layout (JOL). Keep hot call sites monomorphic so inlining does not bloat L1i.
- **Contended padding:** Manual field padding breaks under HotSpot field reordering and misses trailing objects. Use `LongAdder` or `@Contended` (128 B default padding on both sides), or Foreign Function and Memory (FFM) `MemorySegment` flyweights for wire frames:

```java
import jdk.internal.vm.annotation.Contended;
final class Counters {
    @Contended volatile long hits;
    @Contended volatile long misses;
}
// Run with:
// --add-exports java.base/jdk.internal.vm.annotation=\
// ALL-UNNAMED -XX:-RestrictContended
// Inspect layout & misses per op:
// java -jar bench.jar -prof perfnorm -prof perfasm
// java -cp jol-cli.jar org.openjdk.jol.Main internals Cls
```

In C++, choose `std::vector<T>` over `std::list`/`std::map`, `absl::flat_hash_map` or `boost::unordered_flat_map` over `std::unordered_map`, hot/cold field splitting, `__restrict__`, and portable padding with `alignas(std::hardware_destructive_interference_size)` (plus `hardware_constructive_interference_size` to pack co-accessed fields together). For capacity-bound matrix loops (`C = A × B` of `double`s), **tile** so 3 blocks fit in 48 KB L1d: `3 × B² × 8 ≤ 49,152` → `B ≤ 45.2` → pick `B = 32`.

### 4.3 Production Systems & Real-World Payoff

| Production System | Cache Layout Technique |
| :--- | :--- |
| **ClickHouse** | Columnar SoA on disk & RAM; ~65k-row L2 blocks |
| **LMAX Disruptor** | Pre-allocated ring, padded cursors, 1 writer |
| **Aeron / Agrona** | Off-heap flyweights, 128 B both-side padding |
| **ScyllaDB / Seastar** | Shard-per-core; zero cross-core coherence |
| **Redis** | Single-threaded core, compact listpack/intset |
| **DPDK & Linux** | Aligned `mbuf`, `____cacheline_aligned`, RCU |

Consider a payment-authorization service enriching 100,000 transactions/sec from an issuer risk table:
- `HashMap<Long, RiskProfile>`: bucket + node + object = 3+ dependent misses (~240 ns).
- Open-addressed flat map (inline keys/values): 1–2 adjacent lines (~80–160 ns).
- Perfect-hash index into parallel primitive arrays + batched "group probe" (prefetch 32 keys before reading): 1 line per hot field (~80 ns), restoring full MLP and cutting core count up to 3×.

(See [Chapter 10](../03-storage-and-networking/10-storage-page-cache-nvme-and-filesystems.md) for Kafka's sequential page-cache locality and [Chapter 15](../04-ebpf-and-kernel-bypass/15-kernel-bypass-dpdk-af-xdp-and-spdk.md) for DPDK `mbuf` pools.)

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

| Tempting Fix | Why It Fails or Backfires |
| :--- | :--- |
| "Just buy faster DRAM / HBM / CXL" | Little's Law caps 1 core at ~10 GB/s on pointer chases; High Bandwidth Memory (HBM) adds bandwidth, Compute Express Link (CXL) adds higher-latency capacity. |
| "Why isn't L1 bigger / fully assoc?" | VIPT caps L1 sets at 4 KiB/64 B; Content-Addressable Memory (CAM) burns massive area and power. |
| "Use scratchpads / cache-oblivious" | Scratchpads (GPUs/Cell) push placement onto code; cache-oblivious algorithms lose to tuned tiling on known servers. |
| "Compiler / JIT will fix my layout" | Compilers vectorize loops; they never convert AoS to SoA or flatten a `HashMap` chain. |
| "Pad everything to 64 bytes" | Bloats working set (causing capacity misses) and still false-shares on 128 B Apple Silicon or adjacent prefetch. |
| "Sprinkle `__builtin_prefetch`" | Consumes MSHRs and evicts hot lines; slows sequential code where hardware prefetchers already win. |

**When NOT to optimize:** If `perf stat --topdown` shows Retiring, Frontend Bound, or Bad Speculation dominating — or your service is I/O-bound behind Postgres or network calls — converting clean domain classes to SoA or off-heap `MemorySegment` buys zero p99 improvement while destroying maintainability. Apply these techniques strictly to measured hot loops and contended shared counters.

**Common production gotchas to triage first:**
- Bulk `Remote RAM` in `perf mem` means NUMA placement ([Chapter 04](04-allocators-fragmentation-and-numa.md)), not L1/L2 tuning.
- Padding per-thread state at `state[tid * 4096]` trades false sharing for L1 set conflict misses — stride by 128 B (or 192 B), never 4 KiB.
- On macOS dev boxes, `perf` is unavailable (use `xctrace --template 'CPU Counters'`), and 128 B lines hide or exaggerate x86-64 behavior — always validate on target Linux silicon.

---

## 6. 60-Second Cheat Sheet

- **Memory wall:** ~40 ps/instruction vs ~80 ns DRAM (2,000×). High CPU% with IPC < 0.7 and LLC misses/inst > 0.01 means memory stalls, not math.
- **Line unit:** 64 B on x86-64/ARM64 servers; **128 B** on Apple Silicon (`hw.cachelinesize`). Pad contended fields to **128 B** on both sides (`@Contended` / `LongAdder`).
- **VIPT & conflict stride:** 48 KB 12-way L1d has 64 sets (4 KiB span). Power-of-two strides (`double[N][512]`, `tid * 4096`) collapse L1 to one set; odd-line padding recovers ~40×.
- **MESI & HITM:** Writes to Shared lines require RFO; writes to peer-Modified lines trigger 40–250 ns HITM transfers. Find false sharing with `perf c2c`; fix true sharing by sharding.
- **MLP & Little's Law:** One core's ~12 MSHRs cap sequential scans at ~9.6 GB/s and pointer chases (MLP = 1) at ~0.8 GB/s — why `ArrayList`/SoA crushes `LinkedList`/AoS.
- **Prefetch & bypass:** Hardware prefetchers stall at 4 KiB page boundaries (use 2 MiB huge pages). Software prefetch helps only gathers (`DIST = latency ÷ iter_time`); `movnt*` + `sfence` cuts bulk write traffic 2×.
- **Measure & isolate:** Triage with `perf stat --topdown`, `perf c2c`, JMH `perfnorm`, and JOL; defend L3 from noisy neighbors with `resctrl`/CAT and CCD/NUMA pinning.

---

**Previous:** [01. OS Mental Model & Cost Ladder](01-os-mental-model-and-cost-ladder.md) | **Index:** [OS Fundamentals](../README.md) | **Next:** [03. Virtual Memory, TLB & Paging](03-virtual-memory-tlb-and-paging.md)
