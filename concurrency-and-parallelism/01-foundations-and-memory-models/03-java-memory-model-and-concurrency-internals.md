← [02. Coordination Primitives](02-coordination-primitives-and-concurrent-patterns.md) · [Index](../README.md) · Next: [04. C++26, Go & Rust Memory Models →](04-cpp-go-and-rust-memory-models.md)

# 03. Java Memory Model & Concurrency Internals

> **The Java Memory Model (JMM) is a formal contract governing which compiler and CPU reorderings another thread may observe, built on one transitive partial order (`happens-before`). Everything in `java.util.concurrent`—from `VarHandle` and `LongAdder` to `AbstractQueuedSynchronizer` and `ConcurrentHashMap`—is mechanical engineering on top of those rules and 64-byte cache lines.**

## 1. The Engineering Problem

Take the smallest concurrency bug in Java—a background thread spinning on a plain `boolean`:

```java
static boolean stop;           // plain field
// Thread R:
while (!stop) { i++; }         // never terminates!
// Thread M (300 ms later):
stop = true;
```

Measured on OpenJDK 21 on an ARM64 Neoverse N1, the plain loop runs forever; adding `volatile` makes Thread R exit right at 300 ms. The culprit is neither a "stale L1 cache" nor a stuck store buffer—hardware caches stay coherent in nanoseconds. The Just-In-Time (JIT) C2 compiler hoisted the loop-invariant load into `if (!stop) while (true) i++;`, which is completely legal because nothing declared `stop` shared.

Even when you block compiler hoisting, the hardware itself breaks naive handoffs. Run classic producer-consumer message passing (`data = 42; flag = 1;` vs `if (flag == 1) read(data);`) across two pinned cores with relaxed atomics on ARM64 Neoverse N1: **14.5%–16.6% of delivered handoffs read stale `data == 0`**. Flipping the flag to release/acquire drops stale reads to **0.000%**.

Two decades of x86-64 monoculture hid these bugs because x86 hardware forbids store-store and load-load reordering. With modern ARM64 fleets (AWS Graviton5 at 192 Neoverse V3 cores, Ampere, Apple Silicon) and RISC-V, missing synchronization edges fail in production within milliseconds. Never conflate **coherence** (per-cache-line agreement, always on via Modified-Exclusive-Shared-Invalid (MESI)—see [OS Fundamentals Ch 08](../../os-fundamentals/02-kernel-and-concurrency/08-memory-models-barriers-and-futexes.md)) with **consistency** (ordering across *different* addresses, which you must explicitly buy).

## 2. The Mental Model in One Picture

Four independent layers sit between your Java source and another core's view of memory. Each preserves single-thread semantics locally while relaxing cross-thread visibility:

```text
  SOURCE: data = 42; flag = 1;
         │
         ▼
  ┌───────────────────────────────────────────────────┐
  │ 1. COMPILER / JIT (C1/C2)                         │
  │    Hoists, sinks, folds, deletes plain accesses.  │
  │    Measured plain read: 0.032 ns (hoisted away!). │
  └────────────────────────┬──────────────────────────┘
                           ▼
  ┌───────────────────────────────────────────────────┐
  │ 2. OUT-OF-ORDER (OoO) CORE                        │
  │    Issues loads early; speculates past branches.  │
  └────────────────────────┬──────────────────────────┘
                           ▼
  ┌───────────────────────────────────────────────────┐
  │ 3. STORE BUFFER (Core 0 private)                  │
  │    Stores retire here before L1d ownership (RFO). │
  │    Local loads snoop it -> Store->Load reorder.   │
  └────────────────────────┬──────────────────────────┘
                           ▼
  ┌───────────────────────────────────────────────────┐
  │ 4. COHERENCE FABRIC + INVALIDATE QUEUE (Core 1)   │
  │    MESI agrees per LINE, not across lines.        │
  │    Deferred invalidates -> Load->Load reorder.    │
  └────────────────────────┬──────────────────────────┘
                           ▼
  OTHER CORE SEES: flag == 1, data == 0 (stale!)
```

| Dimension | Coherence (MESI) | Consistency (Memory Model) |
|---|---|---|
| Scope | One 64 B cache line | Multiple addresses |
| Activation | Always on in silicon | Opt-in via barriers/ops |
| Guarantees | Single-Writer Multi-Reader | Cross-line ordering rules |
| Cost driver | Read For Ownership (RFO) | Store-buffer/queue drains |

The JMM abstracts all four layers behind a single contract: a partial order called **happens-before** (`hb`). Synchronization keywords do not "flush caches"—they forbid specific compiler transformations and emit the target CPU's minimal drain instructions.

## 3. How It Actually Works

### 3.1 Hardware Bridge: TSO, Weak Ordering & Litmus Tests

**Sequential Consistency (SC)** (Lamport, 1979) imagines a single switch interleaving every core's operations in program order. Nobody ships strict SC because stalling every store for a cross-core RFO (~90–155 ns on Neoverse N1) costs 20–40% performance.

Instead, CPUs hide coherence latency behind two queues—a **store buffer** on the writer and an **invalidate queue** on the reader—and a barrier is simply a **drain instruction** for one or both:

```text
  CORE 0 (Writer)                 CORE 1 (Reader)
  ┌──────────────┐                ┌──────────────┐
  │  ROB / LSU   │                │  ROB / LSU   │
  └──────┬───────┘                └──────▲───────┘
         │ retire                        │ load (stale!)
         ▼                               │
  ┌──────────────┐                ┌──────┴───────┐
  │ STORE BUFFER │ invisible!     │  L1d (MESI)  │
  └──────┬───────┘                └──────▲───────┘
         │ drain (StoreLoad)             │ apply late
         ▼                               │ (LoadLoad)
  ┌──────────────┐                ┌──────┴───────┐
  │  L1d (MESI)  │                │ INVALIDATE Q │
  └──────┬───────┘                └──────▲───────┘
         └───────► MESI FABRIC ──────────┘
```

**Total Store Order (TSO)** on x86-64 keeps the store buffer strictly FIFO and snoops speculative loads, relaxing *only* `Store→Load` (except non-temporal stores like `movnt`, which are weakly ordered and require `sfence`). **ARM64 (ARMv8+, revised 2018)** and **RISC-V RVWMO** relax all four pairs while remaining **Multi-Copy Atomic (MCA)**—once a store leaves the writer's buffer, all other cores observe it simultaneously. (RISC-V also defines optional `Ztso` for x86 emulation, plus `Zacas` native Compare-and-Swap (CAS) and `Zabha` byte/halfword atomics.) Older **POWER** is weak and *non-MCA*.

| Reordering / Litmus | SC | x86-TSO | ARM64 / RVWMO |
|---|---|---|---|
| `Store→Load` (`SB`: 0,0) | No | **Yes** | **Yes** |
| `Store→Store` / `Load→Load` | No | No | **Yes** |
| `MP` stale (1,0) | No | No | **Yes** |
| `IRIW+dmbs` (non-MCA) | No | No | No (POWER: Yes) |

Three litmus tests define the entire hardware landscape (all variables start at `0`):

```text
  1. SB (Dekker core)         2. MP (Message Passing)
  T0         T1               T0            T1
  x = 1      y = 1            data = 42     r1 = flag
  r1 = y     r2 = x           flag = 1      r2 = data
  (0,0)? Allowed x86 & ARM    (1,0)? Allowed ARM, not x86

  3. IRIW (Multi-Copy Atomicity, 4 threads)
  T0: x = 1     T1: y = 1
  T2: r1 = x; r2 = y          T3: r3 = y; r4 = x
  (1,0,1,0) with barriers? Forbidden x86/ARMv8+, OK POWER
```

- **`SB` (Store Buffering):** Measured `r1=0, r2=0` at **10.3%** in C (2M trials, Neoverse N1) and **99%** in plain Java; adding `dmb ish` or `volatile` drops it to **0.000%**. This is why Dekker's and Peterson's algorithms fail without a full fence.
- **`MP` (Message Passing):** Fails via *either* writer store reordering or reader load reordering. One-sided barriers fail: `relaxed`/`acquire` still measured 0.014% stale; `release`/`relaxed` saw 0% on one chip yet remains architecturally illegal. Address dependencies (`p = ptr; r = *p`) are hardware-ordered, whereas control dependencies (`if (flag) r = data`) still failed at **1.58%–7.92%** due to branch speculation.
- **`IRIW`:** Plain `IRIW` tests local load reordering; `IRIW+dmbs` or `IRIW+addrs` isolates non-MCA (forbidden on x86 and ARMv8+, allowed on POWER with `lwsync`).

**Barriers & Acquire/Release.** Four elementary fences drain these queues: `LoadLoad` (ARM `dmb ishld`), `StoreStore` (`dmb ishst`), `LoadStore`, and `StoreLoad` (the expensive full store-buffer drain: ARM `dmb ish`, x86 `mfence` or HotSpot's cheaper `lock addl 0, (%rsp)`). Locks and handoffs need only one-way membranes—the "roach motel":

```text
  ACQUIRE (LoadLoad + LoadStore)
    ...earlier ops...
    ══════ ops may move DOWN ══════
        acquire load
    ───── cannot escape UP ───────
    ...critical section...

  RELEASE (StoreStore + LoadStore)
    ...critical section...
    ───── cannot escape DOWN ─────
        release store
    ══════ ops may move UP ════════
    ...later ops...
```

| ISA | Full Fence | Acquire | Release |
|---|---|---|---|
| x86-64 | `lock addl` / `mfence` | free (`mov`) | free (`mov`) |
| ARM64 | `dmb ish` | `ldar` / `ldapr` | `stlr` |
| RISC-V | `fence rw,rw` | `fence r,rw` | `fence rw,w` |

On ARM64, `ldar`/`stlr` cost ~0.34 ns uncontended vs ~2.36 ns for `dmb ish`, and `ldapr` (ARMv8.3 RCpc) is a cheaper non-SC acquire. Acquire/release is strictly weaker than SC: two threads doing `release store; acquire load` on different addresses still allow `SB` `(0,0)`.

### 3.2 JSR-133 Happens-Before, Safe Publication & OOTA

The JMM (JSR-133, Java Language Specification (JLS) §17.4) replaces hardware reasoning with one transitive closure: `hb = (po ∪ sw)⁺`, where `po` is per-thread program order and `sw` (synchronizes-with) comes from **exact cross-thread rules**. A **Synchronization Order (SO)** totally orders all synchronization actions, defining "subsequent" without wall clocks and making `volatile` sequentially consistent—not merely acquire/release.

**Read Rule:** A read `r` of `v` may observe write `w` iff `¬hb(r, w)` and no intervening write `w'` satisfies `hb(w, w') ∧ hb(w', r)`. If conflicting accesses lack an `hb` edge, there is a **data race**, and `r` may return *any* racing write—including the initial default (`0`, `false`, `null`).

| `sw` Rule | Synchronizes-With Edge |
|---|---|
| Program Order | Action `a` before `b` in one thread → `hb(a, b)` |
| Monitor Lock | `unlock(m)` `sw` every subsequent `lock(m)` |
| `volatile` | `write(v)` `sw` every subsequent `read(v)` |
| Thread Start/Join | `t.start()` `sw` first op; last op `sw` `t.join()` |
| Interrupt / Init | `interrupt()` `sw` check; `<clinit>` `sw` first use |
| Defaults / `final` | Zero-init `sw` thread start; `final` freeze `sw` read |

Because `hb` is transitive, one `volatile boolean ready` **piggybacks** every prior plain write by the publisher:

```text
  Thread A (Publisher)          Thread B (Consumer)
  w(data = 42)                  r(ready) -> true
       │ po                          │ po
       ▼                             ▼
  w(ready = true) ── sw ──────► r(data)  -> must be 42
```

**Safe Publication & `final` Freeze.** Assigning `shared = new Obj(1, 2)` via a plain field is *unsafe publication*: another core can see non-null `shared` and read default `0` for its fields. The five safe idioms are: (1) static initializer (class-init lock), (2) `volatile` or `AtomicReference`, (3) shared lock/monitor, (4) `java.util.concurrent` handoff, or (5) all-`final` fields (JLS §17.5). A constructor's **freeze** guarantees that readers dereferencing a `final` field (and anything reachable from it at freeze time) see initialized values *even across a racy reference read*—unless `this` escapes the constructor before freeze, reachable objects mutate later, or reflection mutates the field.

Trusting `final` instance fields unlocks JIT constant folding (measured **3.7× faster** division via `-XX:+TrustFinalNonStaticFields`: 3.45 ns → 0.93 ns), but historical reflective mutation forced HotSpot to disable it by default. **Records** already reject reflective mutation (`IllegalAccessException`); **JEP 500** (*Prepare to Make Final Mean Final*, JDK 26+) warns by default (`--illegal-final-field-mutation=warn`, heading to `deny`). For lazy constants with `@Stable` constant folding, JDK 27 previews `LazyConstant<T>` (**JEP 531**, evolved from JEP 502/526).

**Double-Checked Locking (DCL).** Without `volatile`, DCL fails two ways: (A) publisher reorders constructor writes past the `instance` store, and (B) the fast-path reader has *no* `hb` edge and may read default `null` or stale fields. Fixing DCL takes one `volatile` plus a local variable to avoid two volatile reads on the fast path:

```java
private static volatile Helper instance;
static Helper get() {
  Helper h = instance;            // 1 volatile read
  if (h == null) {
    synchronized (Cfg.class) {
      if ((h = instance) == null)
        instance = h = new Helper();
    }
  }
  return h;
}
```

Better default for static singletons: the **Initialization-on-Demand Holder** (`private static class Holder { static final Helper H = new Helper(); }`), which relies on class-init locking and constant-folds at ~0.93 ns.

**Word Tearing, 64-bit Atomicity & OOTA.** Never confuse JLS §17.6 and §17.7:
- **JLS §17.6 (Word Tearing):** *Forbids* writing one field or `byte[]` element from corrupting adjacent fields/bytes.
- **JLS §17.7 (64-bit `long`/`double`):** *Permits* splitting a non-volatile 64-bit write into two 32-bit halves (yielding a torn value nobody wrote on 32-bit JVMs). `volatile` makes `long`/`double` atomic.

Unlike C++11, Java data races are **bounded, not Undefined Behavior (UB)**—untrusted bytecode must never break type safety. Only rare races are benign (e.g., `String.hashCode`: idempotent, ≤32-bit, recomputes on `0`). Most "benign" races break via hoisting, load duplication (`if (x != null) x.f()` throwing `NullPointerException` (NPE) on the second load), or 64-bit tearing. Guaranteeing type safety without UB creates the **Out-of-Thin-Air (OOTA)** causality problem (`r1=x; y=r1` ‖ `r2=y; x=r2` returning `42` from nowhere): JLS §17.4.8 uses complex justification sequences to forbid OOTA, an open formalization challenge even after two decades.

### 3.3 `VarHandle` Access Modes, Fences & `Unsafe` Removal

Java 9 (JEP 193) replaced the binary plain/`volatile` cliff with a four-step `VarHandle` ladder plus five standalone fences (`fullFence()`, `acquireFence()`, `releaseFence()`, `loadLoadFence()`, `storeStoreFence()`):

| Mode | Guarantees | C++ Equivalent | ARM64 ns |
|---|---|---|---|
| `Plain` | No word tear; may hoist/elide | non-atomic | 0.03–0.05 |
| `Opaque` | Atomic, coherent, progress | `relaxed`+prog | 0.24–0.67 |
| `Acq/Rel` | Cross-thread `sw` prefix | `acquire`/`rel` | 0.67 / **4.03** |
| `Volatile` | Total SO (seq-cst) | `seq_cst` | 0.67 / 0.30 |

*Measured on OpenJDK 21, ARM64 Neoverse N1, uncontended 50M-op loop.*

**The Codegen Surprise:** `setRelease` (4.03 ns) measured **15× slower** than `setVolatile` (0.30 ns) on ARM64! HotSpot's backend collapses the volatile store graph into one pipelined `stlr`, whereas a standalone `setRelease` fell back to `dmb ish` + `str`. Strength order is *semantic*, not a cost guarantee—always measure.

**`sun.misc.Unsafe` Removal:** Memory-access methods were terminally deprecated in JDK 23 (JEP 471), defaulted to `warn` in JDK 24 (JEP 498), and flip to **`deny`** in JDK 26 (`--sun-misc-unsafe-memory-access`). Migrate on-heap atomics to `VarHandle` and off-heap memory to the Foreign Function & Memory (FFM) API (JEP 454).

### 3.4 Atomics, False Sharing & `Striped64` / `LongAdder`

`AtomicLong.getAndIncrement()` compiles to `lock xadd` on x86-64 (a cache lock on L1d—*unless* misaligned across a 64 B line, triggering a **split lock** global bus freeze of 1,000+ cycles; detected on Linux via `split_lock_detect=warn|fatal`). On ARMv8.1+, **Large System Extensions (LSE)** (`ldaddal`, `cas`) execute at the point of coherence and avoid the livelock collapse of legacy Load-Link/Store-Conditional (LL/SC, `ldxr`/`stxr`) retry loops.

Still, one hot line caps all cores at one cross-core RFO (~45–176 ns contended vs ~4.7–8 ns uncontended). Worse, **false sharing** triggers identical RFO ping-pong when *unrelated* variables share one 64-byte line:

```text
  ONE 64-BYTE CACHE LINE (4 threads, 4 counters)
  ┌────────┬────────┬────────┬────────┬───────────────┐
  │ ctr[0] │ ctr[1] │ ctr[2] │ ctr[3] │ 32 B unused   │
  └───▲────┴───▲────┴───▲────┴───▲────┴───────────────┘
      C0       C1       C2       C3   (RFO ping-pong!)
```

Measured on 4 pinned Neoverse N1 cores:
- **C plain increments:** 8 B stride = 528 Mops/s (slower than 1 thread's 538 Mops/s!) → **64 B stride = 1,962 Mops/s (3.7×)**.
- **C `fetch_add`:** same line 44.9 ns → 64 B apart 5.37 ns (**8.4×**).
- **Java `long[]` opaque:** 8 B stride 6.88 ns → 64 B stride 2.19 ns (**3.1×**).

**`LongAdder` & `Striped64`:** Rather than fighting over one `AtomicLong`, `Striped64` tries a CAS on `base`; on contention, it hashes each thread's probe onto a dynamically resized `Cell[]` array where every `Cell` is annotated `@jdk.internal.vm.annotation.Contended` (128-byte padding via `-XX:ContendedPaddingWidth`, defeating Intel's adjacent-line prefetcher). `sum()` totals `base + ∑cells`. On 4 threads, `LongAdder` hits 13.2 ns/op (302 Mops/s) vs `AtomicLong` at 48.6 ns/op (82 Mops/s)—a **3.7× throughput win**.

### 3.5 AQS CLH Queues, `ConcurrentHashMap` & Modern Monitors

**`AbstractQueuedSynchronizer` (AQS)** powers `ReentrantLock`, `Semaphore`, `CountDownLatch`, `ReentrantReadWriteLock` (packing 16-bit reader + 16-bit writer counts in one `int`), and `ThreadPoolExecutor.Worker`. Every subclass defines policy on one `volatile int state`; AQS handles queuing via a **Craig-Landin-Hagersten (CLH)** variant FIFO doubly-linked queue (`ExclusiveNode`, `SharedNode`, `ConditionNode`) with `status` flags (`WAITING = 1`, `CANCELLED = 0x80000000 < 0`, `COND = 2`):

```text
  head (owner)       successor           tail
   ┌───────┐      ┌─────────────┐     ┌─────────────┐
   │ dummy │◄────►│ T2 WAITING  │◄───►│ T3 status=0 │
   └───────┘      └─────────────┘     └─────────────┘
  Acquire: tryAcquire -> enqueue -> adaptive postSpins
           + Thread.onSpinWait() -> LockSupport.park()
```

`LockSupport.park()` uses a binary permit (preventing lost wakeups unlike `Object.wait()`/`notify()`), mapping to Linux `futex(FUTEX_WAIT)` (~1–5 μs) on platform threads or a heap continuation yield (~200–800 ns) on virtual threads. Nonfair `ReentrantLock` allows arriving warm-cache threads to **barge** ahead of woken waiters; fair mode checks `hasQueuedPredecessors()` and can run up to **100× slower** under heavy 32-thread contention. `Condition.signal()` transfers one node from the condition list onto the AQS sync queue.

**`ConcurrentHashMap` (Java 8+)** abandoned 16 segments for a flat `Node<K,V>[]` table:

```text
  table: Node<K,V>[] (power of two; reads lock-free)
  [0] -> null                       (put: pure CAS)
  [1] -> [k1|v1] -> [k9|v9]         (put: sync(binHead))
  [2] -> TreeBin (RB-tree, >= 8)    (if table >= 64)
  [3] -> ForwardingNode (MOVED) --> nextTable (help!)
```

- **Reads:** Completely lock-free (`tabAt` acquire load; `volatile val`/`next`).
- **Writes:** CAS into an empty bin; `synchronized (binHead)` on non-empty bins (`setTabAt` uses a *release* store since the bin lock already provides mutual exclusion).
- **Collisions:** Chains ≥ 8 nodes treeify into red-black `TreeBin`s (only if table ≥ 64, else resize; untreeify at 6).
- **Cooperative Resizing:** A `ForwardingNode` (`hash = MOVED < 0`) points readers to `nextTable` and drafts writers via `helpTransfer()` in chunks (`MIN_TRANSFER_STRIDE = 16`), splitting each bin by one hash bit (`i` vs `i + n`).
- **Sizing:** Uses `baseCount` + `@Contended` `CounterCell[]` (same striping as `LongAdder`); `size()`/`mappingCount()` is an estimate.

**Modern HotSpot Monitors (JDK 24–27):** Biased locking was removed in JDK 15/18 (JEP 374) because safepoint revocation stalled latency and uncontended CAS got cheap. HotSpot's lock ladder climbs only as far as contention forces:

```text
  Rung 0: JIT Lock Elision   (non-escaping obj -> 0 ns)
     ▼
  Rung 1: Lightweight Lock   (LM_LIGHTWEIGHT, tag 00,
     │                        8-slot thread lock stack)
     ▼  contention / wait()
  Rung 2: ObjectMonitor      (tag 10: cxq + EntryList)
     ▼  loser waits
  Rung 3: Adaptive Spin -> LockSupport.park()
```

Two landmark JDK 24–27 upgrades changed JVM lock engineering:
- **JEP 491 (JDK 24+):** Monitors are owned by the *virtual thread*, not the carrier. Blocking on `monitorenter`, `Object.wait()`, or I/O inside `synchronized` **no longer pins carriers** (only native JNI/FFM frames still pin). Mechanically rewriting `synchronized` to `ReentrantLock` for Loom is obsolete.
- **Compact Object Headers (JEP 519 product in JDK 25; JEP 534 default in JDK 27):** Made possible by lightweight locking keeping lock state off the header. Shrinks headers from 96 → 64 bits (**~22% less heap, ~8% less CPU** on SPECjbb2015).

## 4. In Production & Live Inspection

**Real-World Patterns:**
- **Netty (`ChannelOutboundBuffer`):** Uses a `volatile long totalPendingSize` plus a `static final` field updater / `VarHandle` rather than an `AtomicLong` field—avoiding 1M extra wrapper objects and pointer chases at 1M connections.
- **LMAX Disruptor / Aeron / JCTools:** Pad ring-buffer producer/consumer cursors to separate cache lines and publish with `setRelease`/`getAcquire`, sustaining tens of millions of messages/sec without locks.
- **Spring (`DefaultSingletonBeanRegistry`):** Production DCL backed by `ConcurrentHashMap`'s internal acquire/release edges; Spring 6.2 introduced lenient locking to cut global singleton contention.

**Diagnostic Workflow (Reproduce → Isolate → Prove):**

Use `perf c2c` to catch Hit Modified (HITM) false sharing on x86-64 (or ARM Statistical Profiling Extension (SPE) on bare metal), Java Flight Recorder (JFR) for virtual-thread pinning events, and Java Object Layout (JOL) to inspect field offsets and compact headers:

```bash
# 1. Isolate JIT reordering vs hardware reordering
java -Xint MyApp                      # interpreter only
java -XX:TieredStopAtLevel=1 MyApp    # C1 only (no C2)

# 2. Formal verification (JMM litmus tests via jcstress)
java -jar target/jcstress.jar -t UnsafePublication -v

# 3. Hardware model proof (herd7) vs silicon (litmus7)
herd7 aarch64.cat SB.litmus
litmus7 -a 4 SB.litmus

# 4. Detect false sharing (x86 HITM; arm64 needs SPE)
perf c2c record -a -- sleep 10
perf c2c report -NN -c pid,iaddr

# 5. Inspect pinning & object layout (JDK 25/27)
jfr print --events jdk.VirtualThreadPinned app.jfr
java -XX:+UseCompactObjectHeaders -jar jol-cli.jar \
  internals java.lang.Object
```

To inspect HotSpot's exact barriers (`ldar`, `stlr`, `lock addl`), install `hsdis` and run `-XX:+UnlockDiagnosticVMOptions -XX:+PrintAssembly -XX:CompileCommand=print,Pkg.Cls::method`.

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

- **One-Sided Acquire or Release Is Zero Synchronization:** A `setRelease` without a matching `getAcquire` creates no `sw` edge. Passing 3M test rounds proves nothing; the JMM is a permission system, and a future JDK or core can exploit it.
- **`volatile` Does Not Make `count++` Atomic:** `count++` is read + add + write. Use `AtomicLong` (low contention) or `LongAdder` (high write contention).
- **`System.out.println` Heisenbug Trap:** `PrintStream.println` is `synchronized`, injecting a monitor `sw` edge and full fence. Removing logging (or switching to async logging) resurrects the race.
- **`ConcurrentHashMap.computeIfAbsent` Traps:** The mapping lambda runs *holding the bin lock*. Never do blocking DB/HTTP I/O inside it (store a `CompletableFuture` instead), and never recursively update the same map (causes livelock/100% CPU hang).
- **Do Not Hand-Tune `VarHandle` Modes Prematurely:** Default to `volatile`, `synchronized`, or the Holder idiom. Reach for `getAcquire`/`setRelease` or `Opaque` only after profiling proves a bottleneck—and benchmark on ARM64, where `setRelease` can underperform `setVolatile`.
- **Padding & Striping Backfire When Read-Heavy:** `@Contended` bloats arrays by 128 B/slot, hurting scan locality. `LongAdder.sum()` scans all cells and loses to `AtomicLong` when reads dominate writes.
- **Fair Locks Destroy Throughput:** `new ReentrantLock(true)` forces a park/unpark context switch on every handoff. Pay that tax only when strict starvation bounds are mandatory.

## 6. 60-Second Cheat Sheet

- **Coherence ≠ Consistency:** MESI orders *one* cache line automatically; memory models order *different* lines via barriers draining store buffers (`StoreLoad`) and invalidate queues (`LoadLoad`).
- **x86-TSO vs ARM64:** x86 relaxes only `Store→Load` (plus `movnt` without `sfence`); ARM64/RVWMO relax all four pairs but are multi-copy atomic and honor address dependencies (not control dependencies).
- **One Partial Order:** `hb = (po ∪ sw)⁺`. Memorize the cross-thread edges: monitor unlock→lock, `volatile` write→read, thread start/join, interrupt, `<clinit>`, default zero-writes, and `final` freeze.
- **Safe Publication:** Use static init (Holder), `volatile`, a shared lock, `j.u.c.`, or all-`final` fields without `this` escaping. Plain fields permit observing default `0`/`null`.
- **JLS 17.6 vs 17.7:** Word tearing across adjacent fields/bytes is *forbidden*; non-volatile 64-bit `long`/`double` tearing is *permitted*. Java races are bounded (never C++ UB), raising the OOTA causality challenge.
- **`VarHandle` & `Unsafe`:** Ladder is `Plain < Opaque < Acq/Rel < Volatile`; strength ≠ speed (`setRelease` can beat or lose to `setVolatile`). `Unsafe` memory access is denied by default in JDK 26+.
- **Contention Engineering:** Separate hot per-thread writes by ≥64 B (128 B via `@Contended`), swap hot `AtomicLong` for `LongAdder`/`Striped64`, and know AQS CLH + `ConcurrentHashMap` bin-locking internals.
- **JDK 25/27 Reality:** `synchronized` no longer pins virtual threads (JEP 491), biased locking is gone, `LM_LIGHTWEIGHT` is default, and Compact Object Headers (JEP 519/534) shrink headers to 64 bits.

← [02. Coordination Primitives](02-coordination-primitives-and-concurrent-patterns.md) · [Index](../README.md) · Next: [04. C++26, Go & Rust Memory Models →](04-cpp-go-and-rust-memory-models.md)
