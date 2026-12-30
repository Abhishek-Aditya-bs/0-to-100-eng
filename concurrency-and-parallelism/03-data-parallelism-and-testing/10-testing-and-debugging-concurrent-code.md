← [09. SIMD & Parallel Patterns](09-simd-data-parallelism-and-parallel-patterns.md) · [Index](../README.md)

# 10. Testing & Debugging Concurrent Code

> **A concurrency test is not a boolean check — it is a sampler, and almost every hand-written one samples the wrong distribution.** Catching data races, weak-memory reorderings, and deadlocks requires matching the right verification rung — dynamic race detectors, memory-model stress harnesses, stateless model checkers, and off-CPU profilers — to the bug class you face.

---

## 1. The Engineering Problem

Ordinary unit tests miss concurrency bugs for three compounding reasons: failures are **rare** (one interleaving in millions), **timing-dependent** (governed by the schedule, not inputs), and subject to the **Probe Effect** — adding a log line, breakpoint, or sleep inserts memory fences or syscalls that close the race window, creating a **Heisenbug** that disappears under observation.

Consider an eight-line plain-field publication bug (missing `volatile` or release-acquire ordering):

```java
static Config  cfg;    // plain payload
static boolean ready;  // plain flag
// Writer: cfg = new Config(42); ready = true;
// Reader: if (ready) use(cfg.timeoutMs); // NPE!
```

On a 4-vCPU ARM64 (Neoverse-N1) virtual machine, a hand-written harness spawning and joining two threads ran **200,000 iterations in 26 s** and saw **0 anomalies** — despite observing `ready == true` in `198,297` runs (99.1%). On the identical machine, OpenJDK's `jcstress` saw **91,830 forbidden outcomes in 1.55 billion samples** (conditional rate `4.10 × 10⁻⁴`):

| Harness (ARM64) | Samples | Forbidden | Wall Time |
| :--- | :--- | :--- | :--- |
| Naive `start`/`join` | 200,000 | **0** | 26 s |
| `jcstress` (`MPTest`) | 1,550,840,454 | **91,830** | 214 s |
| `jcstress` (`volatile`) | ~1.55 × 10⁹ | **0** | 214 s |

Had the naive loop sampled honestly, it would have hit ~81 failures; the probability of observing zero is `5 × 10⁻³⁶`. Why did it fail structurally? `Thread.start()` and `Thread.join()` cost ~30 µs and emit full happens-before edges that drain CPU store buffers, shrinking the ~5 ns reordering window to `p = 0`.

**Why brute-force retries fail:** For per-sample hit probability `p`, hitting a bug with 99% confidence (`α = 0.01`) requires `N ≈ 4.6 ÷ p` independent samples (`p = 10⁻⁷ → 46M` samples; `p = 10⁻⁹ → 4.6B` samples). That formula hides three traps: you never know `p`; `p` shifts wildly by Just-In-Time (JIT) tier and CPU architecture (ARM64 allows StoreStore reordering that x86 Total Store Order (TSO) forbids); and a biased harness has `p = 0`, where a billion retries still prove nothing.

**Combinatorial explosion vs. empirical hope:** For `k` threads with `n_i` atomic steps, distinct interleavings equal `(Σ n_i)! ÷ Π(n_i!)`. Just `4 threads × 2 steps` (`counter++`) yields `2,520` schedules where only `24` (**0.95%**) give the right answer; `4 × 10` hits `4.7 × 10¹⁸`. Yet Lu et al.'s ASPLOS 2008 census of **105 real bugs** (MySQL, Apache, Mozilla, OpenOffice) explains why targeted concurrency tools still work:

| Empirical Finding (Lu et al.) | Share | Testing Implication |
| :--- | :--- | :--- |
| Involves only ≤ 2 threads | 96% | 2-actor harnesses suffice |
| Atomicity or order violation | 97% | Two distinct tool classes |
| Touches only 1 shared variable | 66% | Per-location checks work |
| Needs ≤ 4 ordered accesses | 92% | Small bug depth enables PCT |

---

## 2. The Mental Model in One Picture

Stop treating a green test run as proof of absence. Every verification technique occupies a rung on the **Evidence Ladder** with distinct guarantees and blind spots:

```text
  THE CONCURRENCY EVIDENCE LADDER
  ══════════════════════════════════════════════════════
  Rung 5: FORMAL / MEMORY-MODEL PROOF
    herd7, GenMC, CDSChecker (and TLA+ for protocols)
    "No execution under THIS model violates the spec."
    Proves absence? YES (in-model)          Cost: High
  ──────────────────────────────────────────────────────
  Rung 4: BOUNDED SYSTEMATIC EXPLORATION
    Loom, Shuttle, Lincheck, Fray, Coyote
    "No schedule up to bound k violates the invariant."
    Proves absence? YES (up to k)           Cost: Med
  ──────────────────────────────────────────────────────
  Rung 3: DYNAMIC ANALYSIS OF ONE RUN
    TSan, Go -race, Helgrind/DRD, Lockdep, Miri
    "THIS run had an unguarded race / lock-order cycle."
    Proves absence? NO (schedule-bound)     Cost: Low
  ──────────────────────────────────────────────────────
  Rung 2: DIRECTED STRESS & DELAY INJECTION
    jcstress, Byteman, failpoints
    "In N unbiased samples, forbidden outcome hit M×."
    Proves absence? NO (falsifies only)     Cost: Low
  ──────────────────────────────────────────────────────
  Rung 1: ORDINARY UNIT / CI TESTS
    "On the 1 path CI picked, nothing crashed."
    Proves absence? NO (biased sampler)     Cost: Tiny
```

For protocol-level formal specs (TLA+, Apalache, Quint), see [Advanced CS Frontiers Ch 04](../../cs-frontiers/04-formal-verification-and-tla-plus.md). For whole-cluster single-threaded simulation (FoundationDB, TigerBeetle VOPR, Antithesis), see [Advanced CS Frontiers Ch 05](../../cs-frontiers/05-deterministic-simulation-testing.md). This chapter focuses on code-level concurrency testing and production diagnostics.

---

## 3. How It Actually Works

### 3.1 Dynamic Race & Deadlock Detectors

Dynamic detectors observe a single execution and flag missing synchronization *even when no wrong value manifests*. Two algorithm families underpin them:

1. **Happens-Before (HB) with FastTrack:** Each thread and lock maintains a vector clock. On every memory access, the detector compares the location's stored clock against the thread's vector clock; if neither dominates, the accesses are concurrent (race). **FastTrack** (Flanagan & Freund, PLDI 2009) replaces full vectors with a single-word **epoch** (`tid @ clock`) for the common single-writer/exclusive-reader case, expanding to full vectors only on concurrent shared reads. HB yields **zero false positives** on the observed run, but suffers **schedule-dependent false negatives**.
2. **Lockset (Eraser):** Tracks the candidate lock set `C(v) = ∩ locks_held(access)` for each variable `v`; if `C(v)` empties, no single lock guards `v`. Lockset is schedule-independent, but cries wolf on initialization, ownership handoff, read-shared data, and lock-free atomics (Eraser's Virgin → Exclusive → Shared → Shared-Modified state machine fixes only the first and third).

```text
  TSan v3 SHADOW MEMORY + HB FALSE NEGATIVE
  App 8-byte word ──► 4 shadow slots (32-bit each):
    [ tid | epoch | offset | size | W/R | atomic ]
    On access: check epochs vs thread vector clock;
    conflict with non-ordered write ──► DATA RACE!

  HB False Negative (same binary, same racy bug):
    T1: x=1; lock(m); unlock(m);
    T2:      lock(m); unlock(m); x=2;
    Sched A (T1 first): T1.unlock ─HB─► T2.lock
      x=1 < x=2 accidentally ordered ──► 0/10 hits
    Sched B (T2 first): T2.unlock ─HB─► T1.lock
      x=2 & x=1 unordered            ──► 10/10 hits
```

**ThreadSanitizer (TSan v3)** powers Clang/GCC, Go, and Rust with an HB backbone, compact shadow slots, and lockset heuristics:

```bash
clang -O2 -g -fsanitize=thread app.c -o app
go test -race -count=1 ./...
RUSTFLAGS="-Z sanitizer=thread" cargo +nightly test
```

Typical overhead is **2–5× CPU and 2–4× RAM** (reaching **6.4×–11.8×** CPU and **5–10×** RAM on tight lock loops). Its superpower: on the Go version of Section 1's bug, `go build -race` reported **2 data races in 20,000 iterations** despite **0 observed anomalies**. If a TSan trace prints `"As if synchronized via sleep"`, your test's sleeps are masking additional races. Note that the **JVM has no TSan equivalent** (JIT-instrumenting every heap access is prohibitively slow); JVM teams combine `jcstress`, `Lincheck`, `Fray`, and static `@GuardedBy` checks, reserving `-fsanitize=thread` for Java Native Interface (JNI) or Panama native code.

| Detector | Mechanism | Overhead | Blind Spot |
| :--- | :--- | :--- | :--- |
| **TSan / Go `-race`** | HB + FastTrack shadow | 2–12× CPU | Unexecuted racy schedules |
| **Helgrind / DRD** | Valgrind binary HB | 10–30× CPU | Slow; limited C11 atomics |
| **Linux `Lockdep`** | Lock-class order graph | Kernel-dbg | Needs lock classes exercised |

**Linux Kernel `Lockdep`** catches deadlocks *before they ever hang*: it builds a runtime directed graph of lock-class acquisition orders (`Class A → Class B`). The first time any path acquires `B` then `A` — even hours apart with zero contention — `Lockdep` flags the cycle and dumps both call stacks.

### 3.2 Memory-Model Stress, Linearizability & Virtual Clocks

**OpenJDK `jcstress`** validates Java Memory Model (JMM) assumptions across interpreter, C1, and C2 tiers (see [Ch 03](../01-foundations-and-memory-models/03-java-memory-model-and-concurrency-internals.md)). You write `@Actor` methods and mark allowed vs. `FORBIDDEN` `@Outcome` values:

```java
@JCStressTest @State
@Outcome(id = "0", expect = ACCEPTABLE)
@Outcome(id = "2", expect = ACCEPTABLE)
@Outcome(id = "1", expect = FORBIDDEN) // flag, NULL
public class MPTest {
    Config cfg; boolean ready; // plain fields
    @Actor public void writer() {
        cfg = new Config(42); ready = true;
    }
    @Actor public void reader(I_Result r) {
        r.r1 = !ready ? 0 : (cfg == null ? 1 : 2);
    }
}
```

Six design choices eliminate naive-harness bias: long-lived pinned actor threads, a spinning epoch barrier (no `join()` draining store buffers), a fresh `@Contended`-padded `@State` per iteration, per-sample result objects, split-tier actor compilation (e.g., C2 writer vs. interpreted reader), and C2 JIT-scheduler fuzzing (`-XX:+StressLCM/GCM/IGVN/CCP`).

**The `-Xint` diagnostic:** Re-running `MPTest` in pure interpreter mode (zero JIT code motion) isolates compiler vs. hardware reordering:

```bash
java -jar jcstress.jar -t MPTest -m quick \
     -jvmArgs '-Xint'
```

On ARM64, this still produced **9 forbidden outcomes** in 39M interpreted samples — proving the **hardware store buffer** performed StoreStore reordering, not the compiler.

**JetBrains `Lincheck` (JVM)** verifies **linearizability** (see [Ch 05](../02-lock-free-and-models/05-lock-free-data-structures-and-reclamation.md)) using `@Operation` annotations in both stress and bounded model-checking modes. Its Wing-Gong backtracking search tries to place one linearization point inside each overlapping interval:

```text
  T1  ├── inc() ──────┤        ├── inc() → 3 ──┤
                → 1
  T2       ├── inc() ─────────┤
                          → 1  ◄── non-linearizable!
```

Refuting a racy `++counter` takes **8 search calls**; verifying `AtomicInteger` takes `N + 1` calls (unique returns fingerprint the order). However, linearizability checking is **NP-complete** (Gibbons & Korach 1997) in **concurrent width `w`**, not history length: `w = 4` concurrent void `push()` ops took `58` calls, `w = 7` took `13,255`, and `w = 9` (18 ops) exploded to **961,970 calls** (×8 per added concurrent op). Keep width small and return informative values — the same insight behind Jepsen replacing Knossos with Elle's polynomial cycle detection.

**Go 1.25+ `testing/synctest` (stable)** eliminates flaky `time.Sleep` tests by executing goroutines inside an isolated **bubble** with a virtual clock. When every goroutine in the bubble is *durably blocked* (channel send/recv, `select`, `sync.Cond`, `time.Sleep`, `Timer`, `WaitGroup`), the runtime instantaneously advances the virtual clock to the next timer event; `synctest.Wait()` pauses until all bubble goroutines settle:

```go
synctest.Test(t, func(t *testing.T) {
    ctx, cancel := context.WithTimeout(
        t.Context(), 5*time.Second)
    defer cancel()
    time.Sleep(5 * time.Second) // instant in bubble!
    synctest.Wait()
    if ctx.Err() != context.DeadlineExceeded {
        t.Fatal("expected deadline exceeded")
    }
})
```

### 3.3 Stateless Model Checking, DPOR & Controlled Scheduling

**Stateless Model Checkers (SMCs)** intercept synchronization points and explore schedules systematically. Three pruning strategies make exploration practical:

- **Dynamic Partial Order Reduction (DPOR):** Independent steps commute (`A;B ≡ B;A`). Persistent sets and sleep sets explore one representative per equivalence class — shrinking 3 threads × 4 steps from **34,650 interleavings to 90 (385×)** with the exact same reachable states `{1:48, 2:36, 3:6}`.
- **Context Bounding (CHESS):** Exploring all schedules with at most `c` preemptions (typically `c ≤ 2`) cuts exponential search to polynomial while catching most real bugs.
- **Probabilistic Concurrency Testing (PCT):** Assigns random priorities to `k` threads and inserts `d - 1` random priority-drop points across `n` steps, guaranteeing `P(hit depth-d bug) ≥ 1 ÷ (k · n^(d-1))`. Since 92% of bugs have `d ≤ 4`, a unit scenario (`k=2, n=100, d=2`) hits `99.3%` detection in 1,000 runs.

| Tool (Lang) | Search Engine | Memory Model | Sweet Spot |
| :--- | :--- | :--- | :--- |
| **`Loom`** (Rust) | Exhaustive DPOR | C11 (`Relaxed`..`SeqCst`) | Small lock-free primitives |
| **`Shuttle`** (Rust) | Randomized PCT | **Seq. Consistent (SC)** | Larger multi-task systems |
| **`Miri`** (Rust) | Mid-level IR (MIR) | Stacked/Tree Borrows | `unsafe` Undefined Behavior |
| **`Fray`** (JVM) | PCT / Partial Order | JMM bytecode steps | Whole-app replayable files |
| **`Coyote`** (.NET) | PCT/systematic | SC task scheduling | C# `async`/actor services |

```rust
// Rust Loom: exhaustive C11 interleavings
loom::model(|| {
    let v = Arc::new(AtomicUsize::new(0));
    let v2 = v.clone();
    thread::spawn(move || v2.store(1, Ordering::Relaxed));
    assert!(v.load(Ordering::Relaxed) <= 1);
});
```

```bash
# Resume failing Loom branch & check Rust unsafe UB
LOOM_CHECKPOINT_FILE=fail.json cargo test --release
cargo +nightly miri test
```

**Watch two critical traps:** First, Rust's **`loom`** crate (`tokio-rs/loom`, CDSChecker lineage) is a C11 model checker — completely unrelated to OpenJDK's **Project Loom** (virtual threads). Second, **every model checker enforces its own memory model**: AWS `Shuttle` assumes Sequential Consistency (SC), so `shuttle`-clean is **not** `loom`-clean and misses store-buffer reorderings. For C/C++ LLVM bitcode under Repaired C11 (RC11), Intermediate Memory Model (IMM), or Linux Kernel Memory Model (LKMM), use **`GenMC`**.

### 3.4 Delay Injection & Deterministic Record-and-Replay

**Delay injection flips polarity across bug classes.** Measured on ARM64 across 300,000 rounds:

| Injected Delay | Ordering Bug (Msg Pass) | Atomicity Bug (Lazy Init) |
| :--- | :--- | :--- |
| None | **78** anomalies | 31.10% double-init |
| 200 × `onSpinWait()` | 8 | 40.71% |
| `Thread.yield()` | 1 | 3.61% (serializes!) |
| `Thread.sleep(0, 1000)` | **0** | **96.77%** |

```text
  ATOMICITY BUG (software)     ORDERING BUG (hardware)
  T1: check ─┐                 T1: store A ─┐ store buf
      [sleep]│ widens window       [sleep]  │ drains!
      act   ─┘ → 96.8% hits        store B ─┘ → 0 hits
```

Never inject sleeps to hunt ordering bugs — sleeps emit fences and drain store buffers, erasing the bug. Inject delays without touching production code via **Byteman** (`-javaagent` rules on JVM), Go failpoints, or `strace -e inject=...:delay_enter=1000`.

**Deterministic Record-and-Replay (`rr`):** Mozilla **`rr`** logs syscalls, signals, and hardware Performance Monitoring Unit (PMU) retired-branch counts (< 2× overhead) so `gdb` can **reverse-execute** (`reverse-continue` / `reverse-watch`) directly to the write that corrupted memory. Caveats: `rr` serializes threads onto one core during recording (rarely reproducing true store-buffer races), and ARM64 requires Large System Extensions (LSE) atomics (no `LDREX`/`STREX`) plus virtualized PMU counters (or `rr`'s software-counters mode). For both *exploration* and *replay*, use Level-2 schedule artifacts (`Fray`, `loom`, `Lincheck`) or Level-3 whole-system simulation ([Advanced CS Frontiers Ch 05](../../cs-frontiers/05-deterministic-simulation-testing.md)).

---

## 4. In Production & Live Inspection

Real engineering teams stack rungs because tools have disjoint blind spots: OpenJDK gates HotSpot on `jcstress`, Go runs `-race` CI builders, Chromium/Firefox run continuous TSan bots, Tokio/crossbeam verify primitives with `loom`, AWS `s2n-quic` pairs `loom` + `shuttle`, and Kotlin coroutines test channels/mutexes with `Lincheck`.

When a live service stalls at 03:00 (3% CPU, zero throughput) or p99 latency spikes with low CPU, run this triage playbook:

```text
  LIVE INCIDENT TRIAGE DECISION TREE
  ══════════════════════════════════════════════════════
  Is the service making progress?
   ├─ NO (deadlock / starvation)
   │   ├─ Java: 3× jcmd Thread.print (10s apart)
   │   │        + jcmd Thread.dump_to_file (JDK 21+)
   │   ├─ Go:   curl /debug/pprof/goroutine?debug=2
   │   └─ C++/Rust: gdb / lldb thread apply all bt
   └─ YES, but slow with LOW CPU (contention / off-CPU)
       ├─ Java: async-profiler -e lock, then -e wall
       ├─ Go:   pprof /mutex + /block + FlightRecorder
       └─ Linux: perf lock · perf c2c · eBPF offcputime
```

### Java / JVM Production Triage

1. **The four deadlock classes & three-dump rule:** `jstack <pid>` / `jcmd <pid> Thread.print` detects crossed `synchronized` monitors and `ReentrantLock` (`AbstractOwnableSynchronizer`) cycles automatically (look for crossed identity hashes). It **never names** pool exhaustion or coordination starvation:

| Deadlock Class | Example | In `jstack`? |
| :--- | :--- | :--- |
| Monitor cycle | Crossed `synchronized` | **Yes** (named) |
| `j.u.c` lock cycle | Crossed `ReentrantLock` | **Yes** (named) |
| Pool exhaustion | HikariCP pool waiting on self | **No** (`WAITING`) |
| Coord. starvation | Uncounted `CountDownLatch` | **No** (no owner) |

Take **three dumps 10 seconds apart**: identical stacks (`diff` empty modulo timestamps) mean *stuck*; rotating stacks mean *slow*:

```bash
for i in 1 2 3; do
  jcmd <pid> Thread.print > "dump-$i.txt"; sleep 10
done
diff dump-1.txt dump-3.txt
```
2. **Virtual-thread blind spot:** `jstack` reports **0** virtual threads because they live on the heap (see [Ch 08](../02-lock-free-and-models/08-green-threads-virtual-threads-and-work-stealing.md)). Always capture `Thread.dump_to_file`, which groups virtual threads by `StructuredTaskScope` container:

```bash
jcmd <pid> Thread.dump_to_file -format=json /tmp/vt.json
```

**JEP 491** (JDK 24 / JDK 25 LTS) eliminated carrier pinning inside `synchronized`; `jdk.VirtualThreadPinned` JFR events now fire mainly on JNI/Panama native frames (JDK 21 LTS still needs `-Djdk.tracePinnedThreads=full`).
3. **Lock contention (JFR vs. `async-profiler`):** Java Flight Recorder (JFR) `jdk.JavaMonitorEnter` exposes **lock convoys** — a monotonic staircase of waits (`57.5 ms → 858 ms → 1.66 s → ... → 5.60 s`, total `≈ 22.78 s`, matching `async-profiler`'s `22.48 s` within 1.4%) caused by HotSpot unfair monitor barging. **Critical blind spot:** JFR's `default.jfc` sets `threshold = 20 ms` (`profile.jfc` 10 ms), reporting **0 events** for **1.64 s** of aggregate ~1 µs waits! Lowering to `0ms` burns ~1.9 MB/s. Use **`async-profiler` lock mode** (covers monitors + `Unsafe.park` / `AbstractQueuedSynchronizer` (AQS)), then **`-e wall`** on the **owner** (lock mode blames the *waiter*, not the lock holder doing I/O inside `synchronized`):

```bash
asprof -d 30 -e lock -f lock.html <pid>
asprof -d 30 -e wall -f wall.html <pid>
```

### Go & Linux / C++ / Rust Production Triage

- **Go:** Enable `net/http/pprof`, `runtime.SetMutexProfileFraction(5)`, and `runtime.SetBlockProfileRate(1000)`. Inspect `/debug/pprof/goroutine?debug=2` for deadlocks, `/mutex` for lock contention, `/block` for channel/select waits, and Go 1.25+'s `runtime/trace` **`FlightRecorder`** to snapshot scheduler events around a latency spike:

```bash
go tool pprof http://host:6060/debug/pprof/mutex
go tool pprof http://host:6060/debug/pprof/block
```

- **Linux / C++ / Rust:** Aggregate futex/kernel waits, pinpoint **false sharing** via cache-to-cache **HITM** (Hit Modified) lines, capture off-CPU flamegraphs, or dump all threads live (`gdb` or `lldb`):

```bash
perf lock contention -a -b -E 20 -- sleep 10
perf c2c record -F 60000 -p <pid> -- sleep 10
perf c2c report --stdio
offcputime-bpfcc -p <pid> 10 > offcpu.stacks
gdb -batch -ex "thread apply all bt" -p <pid>
lldb -b -o "bt all" -p <pid>
```

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

For a typical backend service, **~60% of concurrency reliability comes from not sharing mutable state** (immutability, confinement, single-writer pipelines). Invest ~15% putting `jcstress`, `Lincheck`, or `loom` on the 3 classes that genuinely share state, ~20% on production runbooks (`async-profiler`, `Thread.dump_to_file`, `pprof`, `perf`), ~5% on targeted delay injection, and ~0% model-checking a full web framework.

**Seven expensive gotchas:**

1. **Extract before model-checking:** Never point `Fray`, `Lincheck`, or `synctest` at a Spring Boot / Tomcat container. Extract the 20 lines of concurrent state into a plain class so the tool owns the scheduler.
2. **Never trust a clean TSan / `-race` run as proof:** HB detectors only inspect executed interleavings (`0/10` vs. `10/10` on the same binary).
3. **Never confuse `Shuttle` with `Loom`:** `Shuttle` is sequentially consistent; it will pass missing `Acquire`/`Release` fences that break on ARM64.
4. **Never run TSan in production:** 2–12× CPU and 5–10× memory overhead distorts schedules and risks Out-Of-Memory (OOM) kills; reserve it for CI and canary replay.
5. **Safe Rust is not concurrency-bug-free:** `Send`/`Sync` eliminates safe data races, not deadlocks, multi-lock atomicity violations, or `unsafe` aliasing Undefined Behavior (UB) — use `Miri` + `loom`.
6. **Blanket `synchronized` trades races for outages:** Coarse locks turn data races into lock convoys and connection-pool deadlocks.
7. **A bug that vanishes under `sleep` is evidence, not noise:** If logging or sleeping makes a failure disappear, suspect a weak-memory ordering bug immediately and reach for `jcstress` or `loom`.

---

## 6. 60-Second Cheat Sheet

- **Naive stress tests have `p = 0`:** `Thread.start()`/`join()` drain store buffers; use `jcstress` (long-lived actors, spinning epochs, split JIT tiers) and re-run with `-Xint` to prove hardware vs. JIT reordering.
- **Small bug depth makes testing tractable:** 96% of real bugs involve ≤ 2 threads and 92% need ≤ 4 ordered accesses (Lu et al.), enabling DPOR (`385×` pruning), CHESS context bounding, and PCT (`P ≥ 1 ÷ (k·n^(d-1))`).
- **Dynamic detectors catch unmanifested races:** Enable `-fsanitize=thread` / `go test -race` in CI (FastTrack HB + shadow memory) and kernel `Lockdep` for lock-order cycles, while remembering HB has schedule-dependent false negatives.
- **Match the tool to the memory model:** `Loom` / `GenMC` verify C11 weak memory; `Shuttle` / `Coyote` scale under SC; `Miri` catches Rust `unsafe` UB; `Lincheck` verifies JVM linearizability (keep concurrent width `w` small); Go 1.25+ `testing/synctest` replaces flaky sleeps with instant virtual-clock bubbles.
- **Delay injection flips polarity:** `sleep(1µs)` boosted an atomicity bug to `96.8%` but dropped an ordering bug from `78` hits to `0` by draining store buffers.
- **Reverse-debug rare crashes with `rr`:** Hardware PMU counters + syscall logs give `reverse-continue` in `gdb` (< 2× overhead), though single-core serialization hides store-buffer races.
- **Production triage rules:** Take **3 dumps 10 s apart**; use `jcmd Thread.dump_to_file` for virtual threads; pair **`async-profiler -e lock`** (JFR's 20 ms default misses short waits) with `-e wall` on the lock owner; use Go `pprof`/FlightRecorder and Linux `perf lock` / `perf c2c` / `offcputime`.

← [09. SIMD & Parallel Patterns](09-simd-data-parallelism-and-parallel-patterns.md) · [Index](../README.md)
