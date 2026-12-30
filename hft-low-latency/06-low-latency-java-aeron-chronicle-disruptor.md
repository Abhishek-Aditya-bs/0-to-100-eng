[← HFT & Low-Latency Index](README.md) · Chapter 06 of 06

# 06. Low-Latency Java: Aeron, Chronicle & Disruptor

> **Thesis:** Java achieves competitive microsecond trading not because the Java Virtual Machine (JVM) stopped pausing, but because engineers obey three iron laws — **allocate nothing, block on nothing, share no cache line** — codified into three concentric ring-buffer engines: **LMAX Disruptor** (in-process), **Chronicle Queue** (on-disk), and **Aeron** (cross-machine).

## 1. The Engineering Problem

A competitive software **tick-to-trade** budget (network card ingress to order egress) is roughly **5 microseconds (5 µs = 5,000 ns)**, or ~15,000 clock cycles on a 3 GHz core. Standard enterprise Java blows that budget by orders of magnitude:

| Operation | Typical Cost | Share of 5 µs |
|---|---|---|
| L1 cache hit / DRAM miss | ~1 ns / ~90 ns | 0.02% / 1.8% |
| `ArrayBlockingQueue` (3-stage) | 32.8 µs mean; 2.1 ms p99 | 655%–42,000% |
| LMAX Disruptor (3-stage) | 52 ns mean; 128 ns p99 | 1%–2.6% |
| G1 / ZGC pause target | 1–50 ms / <1 ms | 200×–10,000× |

In trading, averages are marketing and **p99.99 is Profit and Loss (P&L)**: one 2 ms stall fills you at a stale price. Three JVM mechanisms destroy the tail:

1. **Garbage Collection (GC):** Every heap allocation schedules future stop-the-world work, relocates objects (ruining cache locality), and steals memory bandwidth. Even a sub-1 ms ZGC pause equals **~55 Aeron Cluster round trips**.
2. **Blocking & Context Switches:** `synchronized`, `ReentrantLock`, and `BlockingQueue.take()` park threads. Waking a thread costs microseconds and lands on a cold L1 cache with a flushed branch predictor.
3. **Cold Just-In-Time (JIT) Code & Safepoints:** HotSpot starts interpreted and reaches peak C2 machine code only after thousands of calls — right *after* market open. Worse, **Time-to-Safepoint (TTSP)** stalls all threads waiting on one uncooperative loop.

**The LMAX Insight:** Around 2010, London Multi Asset Exchange (LMAX) profiled their thread-pool exchange and found CPUs spent more time managing lock-contended queues than matching orders. They deleted the concurrency: **one thread** ran all business logic over an in-memory order book fed by a lock-free ring buffer, hitting **6 million orders/sec** on a single 3 GHz Nehalem core via the **single-writer principle** (one core owns writes to a cache line, keeping stores in L1 at ~1 ns instead of 40–100 ns coherence ping-pong; see [OS Fundamentals Ch 02](../os-fundamentals/01-hardware-and-memory/02-cpu-caches-coherence-and-data-layout.md)).

## 2. The Mental Model in One Picture

Disruptor, Chronicle Queue, and Aeron are the **same append-only ring buffer at three distance scales**, built over **Agrona** off-heap buffers and primitive collections:

```text
  NIC (kernel bypass / DMA) -> raw UDP, no socket copy
        │
        ▼
  ┌────────────────────────────────────────────────────┐
  │ AERON MEDIA DRIVER (separate C/Java process)       │
  │ receiver/sender/conductor -> /dev/shm log buffer   │
  │ [ term 0: active | term 1: next | term 2: clean ]  │
  └─────────────────────────┬──────────────────────────┘
                            │ shared mmap, 0 syscall
                            ▼
  ┌────────────────────────────────────────────────────┐
  │ YOUR JVM (1 pinned busy-spinning thread per stage) │
  │  poll() -> SBE flyweight decoder (wrap, 0 copy)    │
  │     │                                              │
  │     ▼                                              │
  │  ┌────────── DISRUPTOR RING BUFFER ─────────────┐  │
  │  │ pre-allocated slots, idx = seq & (size - 1)  │  │
  │  │ producer -> [ ][ ][x][x][x][ ][ ] -> readers │  │
  │  └───────────┬───────────────────────┬──────────┘  │
  │              ▼                       ▼             │
  │   risk + matching            Chronicle Queue       │
  │   (Agrona primitive          (mmap .cq4 file,      │
  │    maps, 0 alloc)             0 GC, replayable)    │
  │              │                                     │
  │              ▼                                     │
  │   SBE encoder -> Aeron Publication.offer(buf)      │
  └─────────────────────────┬──────────────────────────┘
                            ▼
              Media Driver -> NIC -> Exchange
```

End to end on the hot path: **zero allocations, zero locks, zero system calls**. Every hand-off is a plain memory write followed by a memory read.

## 3. How It Actually Works

### 3.1 Allocation-Free Java, Flyweights, Agrona & FFM

Steady-state hot paths must allocate **zero bytes**. That single rule bans per-message `new`, `String`/formatting, autoboxing (`Map<Long, Order>`), capturing lambdas, iterators/`Optional`/streams, stack-trace exceptions, and **text logging** (the #1 source of accidental regressions — log binary records to Chronicle Queue and render offline).

**Flyweights:** Instead of copying socket bytes into a `String` and deserializing a Data Transfer Object (DTO) (~8 allocations, 1–10 µs), allocate one decoder at startup and re-point it in place (~20–80 ns, 0 allocations). Simple Binary Encoding (SBE), covered in [Ch 02](02-market-data-protocols-itch-ouch-sbe.md), generates Java flyweights over **Agrona** (`DirectBuffer` / `UnsafeBuffer`), reading `long`/`int` fields directly from L1 cache:

```text
  HashMap<Long,Order>        Agrona Long2ObjectHashMap
  table[] -> Node -> Long    keys[]:   [ .. 4711 .. ]
               └---> Order   values[]: [ .. Order .. ]
  3-4 dependent ptr chases   linear probe: 1-2 lines,
  + 1 boxed Long alloc       0 allocations
```

Agrona also supplies `Int2IntHashMap`, `OneToOneRingBuffer`/`ManyToOneRingBuffer`, `BroadcastTransmitter`, `IdleStrategy`, and `AtomicCounter`/`CountersManager`.

**Object Pools & `Unsafe` → FFM Migration:** Pre-allocated rings double as object pools; enforce strict ownership to prevent **resurrection bugs** (never stash a pooled reference past its stage without copying). Historically, off-heap buffers used `sun.misc.Unsafe`, which JDK Enhancement Proposal (JEP) 471/498 deprecated and JDK 26+ **throws on by default** (escape hatch: `--sun-misc-unsafe-memory-access=allow`). Agrona 2.x moved to internal `UnsafeApi` (requiring `--add-opens java.base/jdk.internal.misc=ALL-UNNAMED`) and `VarHandle`. The sanctioned replacement is the **Foreign Function & Memory (FFM)** API (`java.lang.foreign.MemorySegment`, GA since JDK 22), whose bounds/lifetime checks C2 hoists out of hot loops. Project Valhalla value objects (flattening heap layouts natively) still target JDK 28+.

### 3.2 LMAX Disruptor: Padded Cursors, Batching & WaitStrategy

The Disruptor is a bounded power-of-two array of pre-allocated events coordinated by monotonic 64-bit `Sequence` counters (2,900 years before overflow at 100M events/sec). Slot lookup is a 1-cycle bitmask `index = seq & (size - 1)` instead of a ~20-cycle modulo (see [OS Fundamentals Ch 09](../os-fundamentals/02-kernel-and-concurrency/09-lock-free-rcu-and-ring-buffers.md) for basic single-producer ring math).

**Single-Producer Protocol (no Compare-And-Swap (CAS)):**
1. Compute `next = cursor + 1` and `wrapPoint = next - size`.
2. If `wrapPoint > cachedMinConsumerSeq`, re-read consumer sequences; wait if still full (`wrapPoint > min(consumers)`). Caching avoids touching consumers' cache lines in steady state.
3. Mutate `slots[next & mask]` in place, then commit via `cursor.setRelease(next)` (a release store barrier ensuring payload writes are visible before the cursor advances).

Prefer single-producer rings: `MultiProducerSequencer` pays an unfair CAS loop plus a separate `int[] availableBuffer` tracking per-slot wrap counts. Multiple consumers compose into a zero-copy Directed Acyclic Graph (DAG):

```text
  RING BUFFER (1 event copy)
     ├──► journaller  ──┐  parallel reads of SAME slot
     └──► replicator  ──┼─► barrier: min(jSeq, rSeq)
                        ▼
                 businessLogic ─► marshaller
```

**Worked 8-Slot Example & Self-Correcting Batching:** With `size = 8` (`mask = 7`), `cursor = 11`, consumer A = `11`, and slow consumer B = `3`:

```text
  1) Claim 12: wrapPoint = 12 - 8 = 4 > min(11,3) = 3
               FULL! slot[12&7] = slot[4] unread by B
  2) B -> 4:   gate = min(11,4) = 4 >= wrapPoint(4)
  3) Publish:  mutate slots[4]; cursor.setRelease(12)
  4) Burst:    publish 13..16 (16 wraps to slot[0])
  5) A drains: barrier.waitFor(13) returns 16
               loops 13..16, endOfBatch=true on 16,
               ONE A.setRelease(16) for all 4 events
```

With 40 ns work and 20 ns per release barrier, `per-event = work + (barrier ÷ batchSize)`: batch 1 costs **60 ns** (16.7M/s), batch 4 costs **45 ns** (22.2M/s), batch 100 costs **40.2 ns** (24.9M/s). Unlike lock-based queues that collapse under bursts, Disruptor **degrades into throughput** and exposes `endOfBatch` for load-adaptive disk flushes or packet coalescing. (On AMD EPYC, Disruptor 4 hits ~160M ops/s unicast vs ~21M for `ArrayBlockingQueue`.)

**False Sharing & JDK 27 Header Shift:** Two hot counters in one 64-byte cache line trigger coherence invalidations (~40–100 ns per store):

```text
  BAD (1 line):  [ cursor(8B) | cSeq(8B) | unused 48B ]
                 core 0 <-> core 1 ping-pong (40-100ns)
  GOOD (padded): [pad|cursor|pad]   [pad|cSeq|pad]
                 core 0 L1 (~1 ns)  core 1 L1 (~1 ns)
```

Disruptor's `Sequence` pads 7 `long`s left + value + 7 `long`s right (120 bytes), while `@jdk.internal.vm.annotation.Contended` requires `-XX:-RestrictContended`. **Late-2026 gotcha:** **Compact Object Headers (8 B)** became product in JDK 25 (JEP 519) and are **ON BY DEFAULT in JDK 27 (JEP 534, Sep 2026)**, shrinking headers from 12 B to 8 B. Re-verify hand-padded layouts after upgrading to JDK 27 — a 4-byte offset shift can silently re-introduce false sharing.

| `WaitStrategy` | Mechanism | Tail Latency | CPU Cost |
|---|---|---|---|
| `BusySpin` | Tight loop + `onSpinWait()` (`PAUSE`) | Lowest (ns) | 100% isolated core |
| `Yielding` | Spin N×, then `Thread.yield()` | Near-lowest | ~100%, shares core |
| `Sleeping` | Spin → yield → `parkNanos(1)` | Microseconds | Low |
| `Blocking` | Lock + condition variable | Milliseconds | Lowest |

(`PhasedBackoffWaitStrategy` chains spin → yield → fallback.) In production, pin `BusySpin` threads to OS-isolated physical cores with Hyper-Threading (HT) disabled (`net.openhft:affinity` + `isolcpus`).

### 3.3 Chronicle Queue & Chronicle Map: Off-Heap mmap IPC

Disruptor is volatile and in-process. **Chronicle Queue** turns an append-only memory-mapped (`.cq4`) file into a zero-broker, inter-process wire journal:

```text
  JVM A: appender.writingDocument() ──► store bytes
                                             │
  ┌─── OS Page Cache (mmap 20261230.cq4) ────▼─────────┐
  │ [hdr][msg 0][msg 1][msg 2] ... [write pos]         │
  └─────────────────────┬──────────────────────────────┘
                        │ same physical RAM pages
  JVM B: tailer.readingDocument() ◄──── zero-copy read
  (OS flushes dirty pages to NVMe asynchronously)
```

Because mapped pages live **off-heap**, a 200 GB queue inside a 1 GB heap adds zero GC pressure. Files roll hourly/daily, tailers track non-destructive indexes, and replaying from index 0 gives deterministic event-sourced recovery. Published 40-byte same-machine latency is **0.78 µs p99 / 1.2 µs p99.9** at 10–60M events/min (**1.2 µs p99 / 1.5 µs p99.9** at 100M/min), vs Enterprise cross-machine replication jumping to **20–176 µs p99** and **901 µs–5.37 ms p99.9** — proving why hot paths stay in-box or use thin User Datagram Protocol (UDP). Note the durability boundary: a **JVM crash loses nothing** (kernel page cache survives), but a **host crash** can lose unflushed pages; real venues replicate instead of calling `fsync()`.

**Chronicle Map** applies `mmap` to an off-heap `ConcurrentMap` for hot reference data (instrument definitions, risk limits, positions): lookups take hundreds of nanoseconds (vs 30–200 µs over loopback/TCP to Redis) and survive restarts without warm-loading. You must size entry count and average key/value bytes up front — fixed capacity eliminates unpredictable remap stalls.

### 3.4 Aeron & Aeron Cluster: Triple-Buffered Terms & Raft Exchanges

**Aeron** (created by Martin Thompson and Todd Montgomery, operated by Adaptive Financial Consulting) moves messages over Inter-Process Communication (`aeron:ipc`), UDP unicast, or UDP multicast using a separate **Media Driver** process (C driver preferred in production; `DEDICATED` mode pins 3 cores for `conductor`, `sender`, `receiver`; `SHARED_NETWORK` uses 2; `SHARED` uses 1). Clients talk to the driver via `/dev/shm/aeron-*` (`cnc.dat` control/counters + per-stream log buffers).

**Triple-Buffered Log & Zero-Copy NAKs:** Each publication/image log buffer has **3 rotating term buffers** (default 16 MB, legal 64 KB–1 GB; default Maximum Transmission Unit (MTU) 1408 B):

```text
  [term 0: ACTIVE] -> [term 1: NEXT] -> [term 2: CLEAN]
    writing here        pre-zeroed       conductor wipes
                                         in background
```

Because the conductor zeroes the `clean` term off the hot path, term rotation never triggers a `memset` stall. When a receiver detects a gap and sends a **Negative Acknowledgement (NAK)**, the sender retransmits straight from the existing term buffer — zero extra retransmit copies and zero cost in the lossless case. End-to-end copies drop to **2 unavoidable Network Interface Card (NIC) crossings** (reduced to Direct Memory Access (DMA) with Data Plane Development Kit (DPDK) in Aeron Premium; see [OS Fundamentals Ch 15](../os-fundamentals/04-ebpf-and-kernel-bypass/15-kernel-bypass-dpdk-af-xdp-and-spdk.md)).

**Explicit Back-Pressure:** `Publication.offer()` never blocks; it returns the new stream position or an explicit negative code. Flow control runs via receiver Status Messages, congestion control is pluggable (static or CUBIC), and streams multiplex independently without TCP's cross-stream head-of-line blocking:

| `offer()` Return | Cause | Required Action |
|---|---|---|
| `BACK_PRESSURED` | Slow receiver | Drop stale tick or retry fill |
| `ADMIN_ACTION` | Term rotating | Retry immediately (succeeds) |
| `NOT_CONNECTED` | No subscriber | Buffer or fail fast |
| `CLOSED` / `MAX_POSITION_EXCEEDED` | Stream ended | Fatal / recreate publication |

**Aeron Archive & Aeron Cluster:** **Aeron Archive** records streams to disk and supports **live-merge** replay (catch up historically and join live traffic seamlessly without manual deduplication). **Aeron Cluster** turns the single-threaded LMAX engine into a fault-tolerant **Raft** replicated state machine (3 or 5 nodes):

```text
  client -> LEADER (Raft + Archive + 1-thread service)
              │ replicate log         │ replicate log
              ▼                       ▼
         FOLLOWER 2              FOLLOWER 3
         (same 1-thread svc)     (same 1-thread svc)
  Commit: majority (2/3) in Archive -> service sees entry
```

Clustered services must obey **3 determinism rules** or replicas diverge: (1) never read `System.currentTimeMillis()` — use cluster time and replicated timers; (2) no external I/O or randomness — emit side effects as leader-only egress; (3) no nondeterministic `HashMap` iteration after snapshot restores. Periodic snapshots keep restarts sub-minute. Vendor-published round-trip latency: **~18 µs on physical hardware** (<100 µs in cloud; Aeron Premium adds DPDK, Aeron Transport Security (ATS), and Warm Standby).

### 3.5 GC Realities, Safepoints (TTSP) & JIT Warmup

**The GC Menu:** Treat GC as a **backstop**, never a strategy. **Generational ZGC** (sole ZGC mode since JDK 24 JEP 490) targets sub-1 ms pauses independent of heap size; **Generational Shenandoah** became product in JDK 25 (JEP 521; default mode JEP 535 targets JDK 28); **G1** is default everywhere in JDK 27 (JEP 523) but suits non-critical services only; **Azul Platform Prime C4** offers commercial pauseless compaction. Concurrent moving collectors also inject **load barriers** on every reference read:

```text
  Epsilon (no move):  mov  rax, [rbx + 16]
  ZGC load barrier:   mov  rax, [rbx + 16]
                      test rax, [color_mask]
                      jnz  slow_path
```

Primitive arrays (`long[]`/`int[]`) and off-heap buffers contain no object references, so they pay zero barriers and zero GC cache-bandwidth theft.

**Safepoints & Time-to-Safepoint (TTSP):** When your GC log says 0.4 ms but p99.99 is 30 ms, you have a **safepoint** problem:

```text
  request    T1 polls     T2 stuck in int loop   resume
    │           │                 │                 │
  ──┴───────────┴─────────────────┴─────────────────┴──►
    |<────── TTSP (unbounded) ───>|<─ GC / op ────>|
     (hidden from basic GC logs)   (what GC log shows)
```

HotSpot omits safepoint polls inside `int`-counted loops (`for (int i = 0; i < n; i++)`), stalling *every* thread until that loop exits (`long`-counted loops do poll; chunk loops or set `-XX:+UseCountedLoopSafepoints`). Other TTSP triggers: JIT deoptimization storms, legacy biased-lock revocations/monitor inflation, `jstack`/heap dumps/`Thread.getAllStackTraces()`, and `/tmp/hsperfdata` mmap writeback stalls (disable with `-XX:+PerfDisableSharedMem`).

**JIT Warmup, Profile Pollution & Project Leyden:** Tiered compilation promotes methods from Tier 0 (interpreter) → C1 (Tiers 1–3) → C2 (Tier 4). Never warm up with a mock gateway:

```text
  WRONG: warm(MockGw) + live(FixGw)
    -> bimorphic site -> uncommon trap at 09:30 -> DEOPT!
  RIGHT: warm(FixGw -> /dev/null) + live(FixGw)
    -> monomorphic site -> C2 inlines callee outright
```

**Project Leyden** shipped Ahead-of-Time (AOT) class loading/linking (JDK 24 JEP 483), one-step cache ergonomics + **AOT method profiling** (JDK 25 LTS JEP 514/515), and **GC-neutral AOT object caching** so AOT composes with ZGC (JDK 26 JEP 516). Because AOT *machine-code* compilation remains unscheduled, Leyden cuts cold-start profiling lag (42% faster boot on Spring PetClinic) but does **not** deliver peak C2 code at t = 0: replaying recorded market data through real types before the open remains mandatory (Azul ReadyNow closes more of the gap commercially).

## 4. In Production & Live Inspection

**Where the Stack Runs:** LMAX Exchange runs its matching engine on Disruptor (6M orders/sec); Adaptive builds exchange platforms on Aeron Cluster; Chronicle Software ships microsecond Java Financial Information eXchange (FIX) and matching frameworks; buy-side and sell-side desks run smart order routing, pre-trade risk, Order Management Systems (OMS), and P&L on the JVM (often with Azul Prime C4 + Falcon LLVM JIT + ReadyNow) behind FPGA/C++ last-hop handlers.

**Baseline Production JVM & Leyden Flags** (`-XX:+UseLargePages` cuts Translation Lookaside Buffer (TLB) misses; `-XX:+AlwaysPreTouch` avoids mid-session page faults):

```bash
# 1. Build Leyden AOT class + profile cache (JDK 25+)
java -XX:AOTCacheOutput=engine.aot -cp app.jar com.ex.Main

# 2. Production launch (JDK 26/27 + ZGC + safepoint logs)
java -XX:AOTCache=engine.aot \
  -Xms16g -Xmx16g -XX:+AlwaysPreTouch -XX:+UseLargePages \
  -XX:+UseZGC -XX:+PerfDisableSharedMem \
  -XX:+UseCountedLoopSafepoints \
  -Xlog:safepoint,gc*:file=/var/log/jvm.log:time,uptime \
  -XX:+UnlockDiagnosticVMOptions -XX:+PrintCompilation \
  --add-opens java.base/jdk.internal.misc=ALL-UNNAMED \
  -cp app.jar com.ex.Main
```

**CI Zero-Allocation Gate (Epsilon GC):** Replay a full recorded trading day under Epsilon GC; any steady-state leak crashes loudly with a heap dump naming the exact allocator:

```bash
java -XX:+UnlockExperimentalVMOptions -XX:+UseEpsilonGC \
  -Xmx2g -XX:+HeapDumpOnOutOfMemoryError -jar engine.jar
```

**Live Inspection & Benchmarking Tools:**
- **`AeronStat`:** Attaches to `/dev/shm/aeron-*/cnc.dat` from an external process with zero hot-path overhead. Watch `pub-pos - sub-pos` (lag), `errors`, and `nak-messages-sent`.
- **`jHiccup`:** Sleeps 1 ms in a loop and logs wake-up jitter. If `jHiccup` reports 8 ms spikes, stop profiling app code — fix OS/JVM stalls first.
- **Java Flight Recorder (JFR):** Record object-allocation and compiler-deoptimization events alongside `-Xlog:safepoint` (`Reaching safepoint` TTSP vs `At safepoint`).
- **Java Microbenchmark Harness (JMH):** Demand `gc.alloc.rate.norm = 0.0` with `-prof gc`, inspect C2 assembly with `-prof perfasm`, isolate forks (`@Fork(3)`), and prevent constant folding / dead-code elimination:

```java
@BenchmarkMode(Mode.SampleTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Fork(value = 3, jvmArgs = {"-XX:+UseZGC"})
@State(Scope.Thread)
public class DecodeBench {
  private UnsafeBuffer buf;     // non-final: no folding
  private OrderDecoder dec;     // reused flyweight
  @Benchmark public long price() {
    dec.wrap(buf, 0);
    return dec.price();         // returned: not dead code
  }
}
```

**Coordinated Omission Trap:** A synchronous benchmark loop stops issuing requests during a 100 ms stall, recording *one* bad sample while 99 queued requests vanish:

```text
  Intended: 1 req/ms      Naive sync loop records:
  t=0   A (1 ms)          A: 1 ms, B: 100 ms, C: 1 ms
  t=1   B (100 ms STALL)  99 stalled reqs (~50 ms) lost!
  t=101 C (1 ms)          Fake p99: 1ms | True p99: ~50ms
```

Fix with an open-loop fixed-rate generator measuring from *intended* send time into **HdrHistogram** (`recordValueWithExpectedInterval`), and validate true tick-to-trade with **NIC hardware timestamps** ([Ch 04](04-clock-sync-white-rabbit-and-hw-timestamping.md)).

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

**Choosing the Right Layer & Distance Tool:**

```text
  Same thread?   -> plain method call (no library)
  Same process?  -> Disruptor (~52 ns, in-heap, volatile)
  Same machine?  -> Chronicle Queue (~0.78 µs p99, mmap)
  Cross-machine? -> Aeron UDP/IPC (µs, NAK, multicast)
  Replicated HA? -> Aeron Cluster (~18 µs, Raft)
```

| Alternative | Typical p99 | Honest Boundary |
|---|---|---|
| FPGA / C++ | <1 µs / 1–3 µs | Owns last 500 ns & NIC drivers ([Ch 05](05-mechanical-sympathy-and-branchless-cpp.md)) |
| Rust / Go | 1–3 µs / ms | Rust lacks FIX ecosystem; Go runtime less tunable |
| Netty / gRPC | 10s–100s µs | Kernel TCP + epoll / allocating HTTP/2; control plane |
| Kafka / Akka | 1–10 ms / 100s µs | Broker/mailbox hops; post-trade & analytics only |

**High-Frequency Failure Modes & Triage:**
- **Silent logging allocations:** `log.info("px={}", px)` boxes primitives and builds `String`s. Switch to binary Chronicle logging and gate PRs with Epsilon GC.
- **Unpinned busy-spinners:** A descheduled spinning thread stalls the ring for a full Linux scheduler quantum (milliseconds). Pair `BusySpin` with `isolcpus`, `nohz_full`, Interrupt Request (IRQ) affinity, and HT off ([OS Fundamentals Ch 20](../os-fundamentals/06-low-latency-labs-and-drills/20-low-latency-tuning-playbook.md)).
- **Unhandled `Aeron.offer()` codes:** Treating `ADMIN_ACTION` as fatal drops messages during every 16 MB term rotation; ignoring `BACK_PRESSURED` causes silent data loss or spin-lock livelocks.
- **Chronicle Map capacity exhaustion & Cluster clock drift:** Under-sizing Chronicle Map triggers remap stalls; calling `System.currentTimeMillis()` inside an Aeron Cluster service causes silent state divergence on failover.

**When Not to Over-Optimize:** If your Service Level Objective (SLO) is >5 ms (back-office settlement, compliance reporting, REST control planes, analytics), zero-allocation Java is pure complexity tax. Use standard Java, Spring/Netty, gRPC, and Kafka — and reserve pinned cores and off-heap flyweights strictly for the hot path.

## 6. 60-Second Cheat Sheet

- **Three iron laws:** Allocate nothing (flyweights + Agrona + Epsilon CI gate), block on nothing (lock-free rings + busy-spin on isolated cores), share no cache line (padded `Sequence`s; re-verify padding on JDK 27's 8 B compact headers).
- **Five anchor numbers:** Disruptor **52 ns** mean (vs 32.8 µs `ArrayBlockingQueue`), Chronicle Queue **0.78 µs** p99 (40 B, local), Aeron Cluster **18 µs** physical-hardware Raft round trip, ZGC **<1 ms** goal (= 55 cluster trips), LMAX **6M orders/sec** on 1 thread.
- **Disruptor math:** `index = seq & (size - 1)`; `wrapPoint = next - size <= min(consumers)`; batching amortizes release barriers (`work + barrier ÷ batchSize`) so throughput *rises* under bursts.
- **Chronicle vs Aeron:** Chronicle is `mmap` IPC/persistence on one host (JVM crash safe, host crash needs replication); Aeron adds 3 rotating `/dev/shm` term buffers, zero-copy NAK retransmits over UDP, and Raft state machines in Aeron Cluster.
- **TTSP beats GC logs:** Read `-Xlog:safepoint` (`Reaching safepoint`), ban huge `int`-counted loops (`-XX:+UseCountedLoopSafepoints`), and disable `/tmp/hsperfdata` (`-XX:+PerfDisableSharedMem`).
- **Warmup hygiene:** Use JDK 25/26+ Leyden AOT profiles (`-XX:AOTCacheOutput`) *and* replay real market data through real receiver types so C2 stays monomorphic — never mock the hot path.
- **Honest measurement:** Demand JMH `gc.alloc.rate.norm = 0`, defeat coordinated omission with fixed-rate HdrHistogram tests, isolate OS jitter with `jHiccup`, and trust NIC hardware timestamps in production.

---

**Previous:** [05. Mechanical Sympathy & Branchless C++](05-mechanical-sympathy-and-branchless-cpp.md) | **Index:** [HFT & Low-Latency](README.md)
