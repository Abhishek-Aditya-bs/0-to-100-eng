← [03. The Java Memory Model](03-java-memory-model-and-concurrency-internals.md) · [Index](../README.md) · Next: [05. Lock-Free & Reclamation →](../02-lock-free-and-models/05-lock-free-data-structures-and-reclamation.md)

# 04. C++, Go, and Rust Memory Models

> **C++, Go, and Rust all build on the happens-before partial order, yet place their bets at opposite ends of the design space:** C++ exposes six memory orderings and makes data races Undefined Behavior (UB); Go collapses atomics to sequential consistency and invests in dynamic race detection; Rust keeps C++20's ordering ladder while turning data races into compile-time errors in safe code via ownership and `Send`/`Sync`.

## 1. The Engineering Problem

A language memory model is the contract between source code, compiler optimizations, and CPU store buffers and cache coherence. Without it, three failure modes hit production immediately.

First, **compilers optimize single-threaded assumptions into infinite hangs**. Compare a worker polling a plain `bool` against `std::atomic<bool>` with the weakest ordering (`memory_order_relaxed`):

```cpp
// Version A: plain bool -> hoisted to infinite loop
while (!plain_stop) ++n;

// Version B: atomic relaxed -> reloaded each iteration
while (!at_stop.load(std::memory_order_relaxed)) ++n;
```

Under `g++ -O2` on ARM64, Version A reads `plain_stop` once and emits `b .L35` (hangs forever). Version B emits the exact same `ldrb` inside the loop—zero hardware barriers—and exits cleanly. `relaxed` emits no CPU fence; it only revokes the compiler's license to assume no other thread mutates the variable.

Second, **atomicity is not ordering**. Publish `data = 42` before `flag = 1` using `std::atomic<int>` with `relaxed` on both sides. No data race exists, yet across 5.12 million trials on a 4-core ARM64 (Neoverse-N1) machine, **44.18% of handoffs deliver stale `data == 0`**, whereas `release`/`acquire` and `seq_cst` deliver 0.00%.

Third, **languages draw the safety boundary differently**. Spawning workers to append to a shared slice/vector compiles and silently corrupts data in Go (Go 1.22 fixed per-iteration loop-variable capture, not concurrent slice writes), whereas Rust's borrow checker rejects it at compile time (`E0373`/`E0499`).

## 2. The Mental Model in One Picture

A data race requires two accesses to the same location, at least one write, and no happens-before edge. Each language intervenes differently:

```text
  TWO ACCESSES  +  >=1 WRITE  +  NO HAPPENS-BEFORE EDGE
        |                                  |
        v                                  v
  +--------------+                 +-----------------+
  | RUST         |                 | GO              |
  | Aliasing XOR |                 | Seq-cst atomics |
  | Mutability   |                 | + channels      |
  | (compile)    |                 | + TSan (-race)  |
  | Cost: 0 ns   |                 | Cost: ~6.6x CPU |
  +--------------+                 +-----------------+
        |
        +---> C++26: 6-rung ordering ladder, zero-cost
              abstractions, whole-program UB on races.
```

In C++ and Rust, every `memory_order` buys a specific edge in the happens-before partial order—the transitive closure of within-thread `sequenced-before` and cross-thread `synchronizes-with`:

```text
  +----------------------------------------------------+
  | seq_cst : one global total order S over all        |
  |           seq_cst ops agreed by every thread       |
  +----------------------------------------------------+
  | acq_rel : acquire + release (RMW operations only)  |
  +----------------------------------------------------+
  | acquire : no later op moves before; imports writes |
  | release : no prior op moves after; publishes state |
  +----------------------------------------------------+
  | consume : data-dependency order (DEPRECATED in     |
  |           C++26 -> specified as acquire)           |
  +----------------------------------------------------+
  | relaxed : atomicity + per-object modification      |
  |           order ONLY (zero cross-object ordering)  |
  +----------------------------------------------------+
```

## 3. How It Actually Works

### 3.1 C++11–C++26: DRF-SC, Six Orderings, and Release Sequences

C++ defines its memory model axiomatically via five primitives:

1. **Modification Order:** Every atomic object `M` has a single per-object total order of writes (cache coherence). Its four axioms—write-write, read-read, read-write, write-read—hold even for `relaxed`, so a monotone `relaxed` counter never goes backward for any reader.
2. **Sequenced-Before:** Intra-thread program order.
3. **Synchronizes-With:** A `release` op `A` on `M` synchronizes-with an `acquire` op `B` on `M` if `B` reads the value written by `A` or by any op in `A`'s **release sequence**.
4. **Happens-Before:** Transitive closure of sequenced-before and synchronizes-with.
5. **Data Race:** Conflicting accesses (at least one write, at least one non-atomic) unordered by happens-before. Any data race makes the **entire program Undefined Behavior (UB)**.

Unlike the Java Memory Model (JMM), which bounds racy reads to protect VM type safety, C++ makes races UB so the optimizer can assume race-freedom—licensing load hoisting, load duplication (breaking `if (p) p->f()`), store invention (reverting another thread's write), and dead-branch deletion. Consequently, C++ `volatile` is **not** Java `volatile`: it targets Memory-Mapped I/O (MMIO) and signal handlers, guarantees no atomicity or visibility, and does not eliminate data-race UB.

The usability theorem is **Data-Race-Free implies Sequential Consistency (DRF-SC)** (Adve & Hill 1990; Boehm & Adve 2008): if every sequentially consistent execution is data-race-free, every execution permitted by C++ is sequentially consistent.

**How the six `std::memory_order` modes work in practice:**

- **`relaxed`:** Valid for metrics counters, monotone IDs, polled stop flags, and `std::shared_ptr` refcount increments (the caller already holds a reference). Beware compiler cost: GCC drops register promotion of nearby globals in `relaxed` loops (~1.41 ns/iter penalty). The canonical reference-counting idiom pairs `relaxed` increment with `release` decrement and an `acquire` fence before `delete`:

```cpp
void add_ref() {
  count.fetch_add(1, std::memory_order_relaxed);
}
void release() {
  using mo = std::memory_order;
  if (count.fetch_sub(1, mo::release) == 1) {
    std::atomic_thread_fence(mo::acquire);
    delete payload;  // sees all prior threads' writes
  }
}
```

- **`consume` (defanged & deprecated in C++26):** Intended to expose free hardware address-dependency ordering for Read-Copy-Update (RCU). ARM64 hardware honors it (0.00% stale over 603k handoffs with `release` + dependent plain load vs 0.20% without dependency), but compilers optimize away dependencies. Every compiler promoted `consume` to `acquire`; C++26 (P3475R2) formally specifies `consume` as `acquire` and deprecates it.
- **`acquire` & `release`:** Always a **matched pair** on the same atomic. Dropping either half fails on ARM64: `relaxed`/`acquire` yields 0.46% stale reads; `release`/`relaxed` yields 6.06%. Synchronization fires only on the branch observing the published value and composes transitively (`T1 → T2 → T3`).
- **Release Sequences (weakened in C++20):** Headed by release store `A`, a release sequence extends through any Read-Modify-Write (RMW) operations by any thread (`fetch_add`, `exchange`, Compare-And-Swap [CAS]). Since C++20 (P0982R1), a plain `relaxed` store—even by `T1` itself—**breaks** the sequence:

```text
  T1: data = 42; flag.store(1, release)   <- head
  T2: flag.fetch_add(1, relaxed)          <- RMW: EXTENDS
  T3: flag.store(9, relaxed)              <- store: BREAKS
  T4: flag.load(acquire)
      sees T2 (2) -> sync-with T1 -> reads data == 42
      sees T3 (9) -> sync-with NONE -> may read 0
```

- **`acq_rel` & `compare_exchange`:** Valid only on RMWs. `compare_exchange_weak` may fail spuriously on Load-Linked/Store-Conditional (LL/SC) CPUs (~3.7 spurious failures per million single-threaded ops on ARMv8-A LL/SC; 0 on ARMv8.1+ Large System Extensions [LSE] `casal`). Use `weak` inside loops and `strong` for single-shot checks:

```cpp
T old = a.load(std::memory_order_relaxed);
T next;
do {
  next = compute(old);
} while (!a.compare_exchange_weak(
    old, next,
    std::memory_order_acq_rel,   // success: pub + obs
    std::memory_order_relaxed)); // failure: just reload
```

Never write a CAS loop when `fetch_add`/`exchange` works: at 4 threads on one cache line, a CAS loop runs **7.6× slower** than `fetch_add` (86.2 vs 11.3 ns/op) due to unbounded retries vs near-memory LSE far atomics.

- **`seq_cst`:** Adds one global total order `S` over all `seq_cst` ops (repaired in C++20 P0668R5 after Lahav et al., PLDI 2017 exposed C++11 SC-fence bugs on POWER). Required for Store Buffering (`x=1; r0=y` vs `y=1; r1=x`), Dekker/Peterson locks, and Chase-Lev deques. On ARM64, `relaxed` produces `(0,0)` in **71.3%** of trials; C++ also permits `(0,0)` under `acq_rel`, even though ARMv8 `STLR`/`LDAR` currently masks it.

**Fences, C++20, and C++26:** `std::atomic_thread_fence` orders all surrounding relaxed accesses rather than one variable (needed for seqlocks, where C++20's `std::atomic_ref<T>` avoids plain-payload UB). C++20 also added futex-backed `atomic::wait`/`notify_one`/`notify_all`. C++26 adds standardized safe reclamation via `<hazard_pointer>` (P2530) and `<rcu>` (P2545), atomic `fetch_max`/`fetch_min`, and `std::execution` (P2300) senders/receivers for structured async execution.

### 3.2 Hardware Codegen & Costs: x86-64 vs ARM64

Ordering cost depends sharply on Instruction Set Architecture (ISA) and contention:

| Operation | ARM64 (LSE) | x86-64 | Cost Driver |
|---|---|---|---|
| `load(relaxed)` | `ldr` | `mov` | Compiler barrier only |
| `load(acquire)` | `ldar` / `ldapr` | `mov` | Free on x86 TSO |
| `store(release)` | `stlr` | `mov` | Free on x86 TSO |
| `store(seq_cst)` | `stlr` | `xchg` | Locked store on x86 |
| `fetch_add` (RMW) | `ldadd`/`ldaddal` | `lock xadd` | Full barrier on x86 |
| `fence(seq_cst)` | `dmb ish` | `mfence` | Drains store buffer |

On x86-64 Total Store Order (TSO), `acquire` and `release` compile to plain `mov`, and every `lock`-prefixed RMW is already a full barrier—`seq_cst` adds extra cost **only on stores** (`xchg`, faster than `mov; mfence` since Haswell).

On ARM64 (Neoverse-N1, GCC `-O2`), measured uncontended latencies highlight two surprises:

```text
  ARM64 Neoverse-N1 uncontended pair / lone-store cost
  relaxed store + relaxed load          1.79 ns
  rel store + acq load (STLR + LDAR)    7.16 ns  (4.0x)
  seq_cst store + load (STLR + LDAR)    7.16 ns  (same!)
  relaxed + seq_cst FENCE + relaxed     4.69 ns  (-34%)
  lone release store (STLR)             0.34 ns
  release FENCE + relaxed (DMB; STR)    4.02 ns  (12x!)
```

One `DMB ISH` beats an `STLR`+`LDAR` store-load pair by 34%, yet for a lone store `DMB ISH; STR` is **12× slower** than pipelined `STLR`. Under contention, `seq_cst` hurts via coherence traffic: on a 4-thread spinlock, `seq_cst` is **43% slower** than `acq`/`rel` (183.4 vs 128.1 ns/cs) because spinning on `ldar` serializes coherence polls. Finally, Ubuntu/Debian GCC defaults to `-moutline-atomics` (runtime branch to `__aarch64_ldadd4_relax`); compiling inline LSE for ARMv8.1+ (Graviton, Ampere, Apple Silicon) beats LL/SC by **4.3×** at 4 threads (11.3 vs 49.1 ns/op).

### 3.3 Go Memory Model (2022 Revision & Go 1.24–1.27)

Go's normative specification (June 2022 revision) defines three relations: `sequenced-before`, `synchronized-before` (created only when a synchronizing read observes a synchronizing write), and `happens-before` (`(sb ∪ sw)⁺`).

| Construct | Guaranteed Happens-Before Edge |
|---|---|
| `go f()` | `go` stmt → start of `f` (exit gives NO edge) |
| Unbuffered `chan` | Send → recv completion; recv → send completion |
| Buffered `chan(C)` | Send → recv; **`k`-th recv → `(k+C)`-th send** |
| `close(ch)` | `close` → receive returning zero value |
| `Mutex` / `RWMutex` | `Unlock` call `n` → `Lock` call `m` (`n < m`) |
| `sync.Once` | `f()` completion → return of any `once.Do(f)` |
| `sync.WaitGroup` | `Done()` → return of unblocked `Wait()` |
| `sync/atomic` | Single global SC order (all ops `seq_cst`) |

Two subtleties drive real-world Go designs: the buffered-channel rule (`k`-th receive before `(k+C)`-th send) makes a buffered channel a counting semaphore of capacity `C`, and **goroutine exit guarantees no edge**—synchronization requires a channel or `WaitGroup`.

Go intentionally refuses to expose `relaxed`, `acquire`, `release`, or fences: every `sync/atomic` operation is `seq_cst` (`LDAR`/`STLR`/`LDADDALD` on ARM64, plus a runtime `arm64HasATOMICS` branch costing 6.9 ns/op vs Rust's inline 4.5 ns/op). You forfeit cheap relaxed counters to eliminate weak-ordering bugs entirely.

**"Share memory by communicating" vs cache-line physics:** A Go channel is a mutex + ring buffer + two wait queues. Measured at 4 goroutines × 200k increments on ARM64: plain `++` loses **74.8%** of updates (1.7 ns/op), `atomic.Add` takes **34.7 ns/op**, buffered channel (`cap 128`) takes **83.5 ns/op**, and `sync.Mutex` takes **106.3 ns/op**. Channels clarify ownership; they do not eliminate cache-line ping-pong.

**Bounded single-word races vs multi-word tearing:** Go permits the runtime to halt on races (e.g., unrecoverable `fatal error: concurrent map writes`) and bounds single-word racy reads to *some* written value. However, multi-word values—`string {ptr, len}`, slices `{ptr, len, cap}`, interfaces `{itab, data}`—**tear** into corrupt hybrids because Go's concurrent Garbage Collector (GC) write barrier splits the length and pointer stores:

```text
  Go string write disassembly (ARM64)
  MOVD  R1, s+8(SB)            ; 1. store NEW len
  CBZW  gcWriteBarrier, skip   ; 2. GC barrier window!
  CALL  runtime.gcWriteBarrier2
  MOVD  R0, s(SB)              ; 3. store NEW ptr
  --> concurrent reader LDP lands in window -> TORN HEADER
```

Measured over ~35M reads, two racing writers produce **63 to 1,874 torn headers** within 6–170 ms—causing out-of-bounds memory reads or wild pointer crashes.

**Go 1.24–1.27 runtime upgrades:** Go 1.24 replaced map internals with Swiss Tables (`internal/runtime/maps`—faster, lower memory, still fatal on concurrent writes). Go 1.25 added container-aware `GOMAXPROCS` (automatically honoring Linux cgroup CPU quotas) and stabilized `testing/synctest` (deterministic virtual-clock bubbles replacing flaky `time.Sleep`). Go 1.26–1.27 introduced `goroutineleak` pprof profiling to flag permanently blocked goroutines.

**How `go test -race` (ThreadSanitizer v3) works:** TSan checks `¬(a → b) ∧ ¬(b → a)` dynamically via FastTrack epoch compression. Instead of an `O(T)` vector clock per word, each access stores an epoch `E = ⟨t, k⟩` and checks `k_a ≤ VC_b[t_a]` in O(1). TSan v3 maps each 8-byte granule to **4 × 32-bit shadow cells** (2× memory overhead):

```text
  8-byte app word -> 4 x 32-bit shadow cells (16 bytes)
  +----+----+------------+--------+----------+
  |atom|read| epoch(14b) | sid(8b)| mask(8b) |
  +----+----+------------+--------+----------+
  Access: 16B vector load -> check overlapping conflicting
  cell's epoch <= VC_cur[sid] -> else REPORT RACE.
  Insert into free slot or evict one cell pseudo-randomly.
```

Because TSan checks happens-before rather than physical overlap, it catches races even across `time.Sleep(50ms)` and `GOMAXPROCS=1` with **zero false positives** (missing only unexecuted branches or rare 4-slot evictions). Measured cost: **~6.6× CPU, ~5.8× RSS, 1.2× binary size**.

### 3.4 Rust Memory Model: Ownership, `Send`/`Sync`, and `UnsafeCell`

Safe Rust eliminates data races at compile time via one rule—**aliasing XOR mutability**: at any moment, a value has either many shared immutable references (`&T`) or one exclusive mutable reference (`&mut T`), never both. Writing through `&mut T` proves no other reference exists anywhere, making the second access of a data race unnameable at **0 ns** runtime cost.

Cross-thread safety is encoded structurally via two `unsafe auto` marker traits:
- **`Send`:** Safe to move ownership across threads.
- **`Sync`:** Safe to share `&T` across threads, defined as **`T: Sync ⇔ &T: Send`**.

| Type | `Send` | `Sync` | Mechanism |
|---|---|---|---|
| `i32`, `String`, `Vec` | Yes | Yes | Plain data, no interior mutability |
| `Rc<T>` | No | No | Non-atomic refcount (race → UAF) |
| `RefCell<T>` | **Yes** | **No** | Unsynchronized borrow counter |
| `*const T` / `*mut T` | No | No | Raw pointers opt out of auto traits |
| `Arc<T>` | `T: Send+Sync` | `T: Send+Sync` | Atomic refcount + shared `&T` |
| `Mutex<T>` | `T: Send` | **`T: Send`** | Lock serializes access (no `T: Sync`) |
| `MutexGuard<'_, T>` | **No** | `T: Sync` | Must unlock on locking OS thread |

To borrow stack data across threads without `'static`, `std::thread::scope` joins all child threads before returning from its closure—designed as a closure rather than an RAII guard after the 2015 "leakpocalypse" showed safe `std::mem::forget` could skip a guard destructor and dangle stack references:

```rust
let mut v = vec![1, 2, 3];
std::thread::scope(|s| {
    s.spawn(|| println!("{:?}", &v)); // shared &v OK
    s.spawn(|| println!("{:?}", &v)); // shared &v OK
}); // guaranteed join before borrow ends
v.push(4);
```

All safe interior mutability funnels through **`UnsafeCell<T>`**, the sole legal primitive turning `&T` into `*mut T`:

```text
  UnsafeCell<T>  (Neoverse-N1 uncontended ns/op)
   |-- Cell<T>      0.18 ns  (!Sync, whole-value copy)
   |-- RefCell<T>   0.43 ns  (!Sync, runtime panic check)
   |-- Atomic*      0.35 ns  (Relaxed)
   |                0.86 ns  (Acq/Rel: ldapr + stlr)
   |                5.57 ns  (SeqCst:  ldar  + stlr, 6.5x)
   |                4.70 ns  (fetch_add Relaxed, LSE)
   +-- Mutex<T>    14.11 ns  (Sync, blocking OS lock)
```

Rust's **6.5× cliff** (`0.86` vs `5.57 ns`) appears on ARMv8.3+ because LLVM emits RCpc `ldapr` for `Acquire` and RCsc `ldar` for `SeqCst`, forcing a store-buffer drain after `stlr`.

For atomics, **`std::sync::atomic` inherits C++20's memory model verbatim minus `consume`** (`Relaxed`, `Acquire`, `Release`, `AcqRel`, `SeqCst`), adapted to Rust's access-based rules (no mixed-size non-synchronized atomics). Inside `unsafe`, data races carry full C++-grade UB.

### 3.5 Cross-Language Comparison: Java vs C++26 vs Go vs Rust

| Language | Data Race Semantics | Ordering Rungs | Default Atomic |
|---|---|---|---|
| **Java** | Defined, bounded | 4 (`VarHandle`) | `seq_cst` (`volatile`) |
| **C++26** | Whole-program UB | 6 (`consume` dep.) | `seq_cst` |
| **Go** | UB, word-bounded | 1 (`seq_cst` only) | `seq_cst` |
| **Rust** | UB (safe: 0 races) | 5 (C++20 - `consume`) | Explicit required |

| Language | Memory Safety | Safe Publication | Primary Verification |
|---|---|---|---|
| **Java** | GC + type-safe | `final` field freeze | `jcstress` |
| **C++26** | Manual (`hazptr`/RCU) | Explicit `release` | TSan, GenMC, `herd7` |
| **Go** | GC (multi-word tears) | Channel / `atomic` | `go test -race`, `synctest` |
| **Rust** | Compile-time borrow | Ownership `move` | Borrowck, Miri, Loom |

## 4. In Production & Live Inspection

Production ecosystems validate where each memory model shines:
- **Meta Folly → C++26 & Graviton:** Meta's `folly::hazptr` and RCU became C++26 `<hazard_pointer>` and `<rcu>`. On AWS Graviton (`m6gd.metal`), inline LSE atomics boosted PostgreSQL `pgbench` from 132k to 845k TPS (**6.39×**) via buffer-manager spinlocks alone. Meanwhile, the Linux kernel keeps its own Linux Kernel Memory Model (LKMM) because zero-cost RCU readers require address/control dependencies that C++ abandoned.
- **Uber's 46 MLoC Go monorepo (PLDI '22):** Go code showed **3.7× denser point-to-point sync** per million lines than Java. Because `-race` pushed p95 test suites from 25 min to ~100 min, Uber ran it post-facto on snapshots, finding ~2,000 races and fixing 1,011 across 210 engineers in 6 months.
- **Android & AWS S3 ShardStore (Rust):** New Android components in Rust drove memory-safety vulnerabilities from 76% (2019) to **<20%** (~1000× lower vulnerability density than C/C++). Rust moved from experimental to permanent policy in the Linux kernel in late 2025. AWS S3's ShardStore (~40k LoC Rust) verifies concurrent state machines with **Shuttle** (randomized interleaving testing scaling past 1M atomic steps per test).

**Live inspection commands for production engineering:**

```bash
# C++: check ARM64 LSE codegen & run TSan
g++ -O2 -S -march=armv8.2-a+lse -mno-outline-atomics a.cpp
g++ -fsanitize=thread -O1 -g a.cpp -o a_tsan && ./a_tsan

# C++: enforce lock-freedom at compile time
# static_assert(std::atomic<T>::is_always_lock_free);

# Go: race detector, disassembly, goroutine leak profile
GORACE="halt_on_error=1" go test -race ./...
go tool objdump -s main.write ./app
curl -s localhost:6060/debug/pprof/goroutineleak

# Rust: Miri (Tree Borrows) for unsafe & native LSE build
MIRIFLAGS="-Zmiri-tree-borrows" cargo +nightly miri test
RUSTFLAGS="-C target-cpu=native" cargo build --release
```

Remember TSan's hard limit in C++: it proves non-atomic races against the happens-before graph, but is **silent on atomic-only ordering bugs** (like the 44% stale `relaxed` handoff). Verify lock-free atomics with Loom (exhaustive, small Rust tests), Shuttle (randomized, large Rust tests), GenMC/Nidhugg (C/C++), or an ARM64 litmus harness.

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

**C++ traps:**
- **The 16-byte lock-free cliff:** On ARM64 with GCC, `std::atomic<struct { void* p; long tag; }>` (and 3- or 12-byte structs) is **not lock-free** (`is_always_lock_free == false`). It silently acquires a per-process `libatomic` mutex (~32× slower), breaking async-signal safety and corrupting cross-process shared memory.
- **Padding bits in CAS:** Despite C++20 P0528R3, GCC and libc++ bugs remain open; uninitialized padding inside an atomic struct causes infinite CAS spins. Use fixed-width fields with zero padding.
- **Hardware masking:** Testing only on x86-64 (TSO) or ARMv8 (`STLR`/`LDAR`) hides missing `release`/`acquire` and `seq_cst` bugs until a compiler emits `LDAPR` or targets weaker silicon.

**Go traps:**
- **Mixing channels with shared memory:** In Uber's study, `select` over a result channel and `ctx.Done()` writing a shared `err` skipped the channel happens-before edge on timeouts.
- **Betting on the `gc` compiler:** Go's compiler does not hoist plain `for !done {}` loops today, making racy loops appear to work—yet it already folds infinite uninlined writer loops to `JMP 0`, silently invalidating naive race benchmarks. Always mark race-test helpers `//go:noinline` (or Rust's `std::hint::black_box`).

**Rust traps—what "Fearless Concurrency" does NOT prevent:**
- **Deadlocks (including self-deadlock):** Rust's `Mutex` is non-reentrant (reentrancy would alias `&mut T`). Two `m.lock()` calls in one statement (`println!("{} {}", *m.lock()?, *m.lock()?)`) deadlock silently because temporaries live until the semicolon; `RefCell` panics loudly on the same pattern.
- **Memory leaks:** `Rc`/`Arc` cycles and `mem::forget` are safe by design; Rust has no tracing GC to break cycles (use `Weak<T>`).
- **Logic races (lost updates & TOCTOU):** Splitting read and write across two valid lock acquisitions compiles cleanly and is data-race-free, yet loses **47.6% of increments** at 4 threads:

```rust
// 100% safe Rust, 0 data races, 47.6% lost updates!
let v = *counter.lock().unwrap(); // lock, read, unlock
*counter.lock().unwrap() = v + 1; // lock, write, unlock
```

- **`unsafe` & async pitfalls:** One bad `unsafe impl Send` restores C++-grade UB; holding a `MutexGuard` across `.await` violates thread ownership; dropping a future cancels it mid-invariant.

**When NOT to over-optimize:** Never weaken `seq_cst` to `acq_rel`/`relaxed` (or replace locks/channels with lock-free atomics) unless profiling proves coherence contention at production thread counts **and** you can write a one-sentence happens-before proof. Under heavy single-line contention, cache-line bouncing dominates ordering costs—shard the state first.

## 6. 60-Second Cheat Sheet

- **DRF-SC is the universal baseline:** No data races ⇒ sequential consistency. C++ makes races whole-program UB; Go bounds single-word races (but tears multi-word strings/slices/interfaces); Rust turns safe-code races into compile errors.
- **C++26 ordering rule:** Default to `seq_cst`. `acquire`/`release` require a matched pair on the same object; in C++20+, a plain `relaxed` store breaks a release sequence; `consume` is deprecated (`= acquire`).
- **ISA bill:** On x86-64, `acquire`/`release` are free (`mov`) and only `seq_cst` stores pay (`xchg`). On ARM64, `STLR`+`LDAR` drains the store buffer (4–6.5× over `relaxed`/`ldapr`), and missing inline LSE (`-mno-outline-atomics`) costs up to 4.3× under contention.
- **C++ lock-freedom hygiene:** Always `static_assert(std::atomic<T>::is_always_lock_free)`, eliminate struct padding in atomics, prefer `fetch_add` over CAS loops (7.6× faster at 4 threads), and use C++26 `<hazard_pointer>`/`<rcu>` for ABA reclamation.
- **Go concurrency reality:** All `sync/atomic` ops are `seq_cst`; buffered channels enforce `k`-th recv before `(k+C)`-th send; goroutine exit gives no edge. Run `go test -race` (TSan v3: ~6.6× CPU, 0 false positives) and Go 1.25+'s `testing/synctest`.
- **Rust's exact boundary:** Aliasing XOR mutability + `Send`/`Sync` (`T: Sync ⇔ &T: Send`) eliminate mechanical data races at 0 ns runtime cost, with `UnsafeCell<T>` as the sole interior-mutability root. Use Miri, Loom, and Shuttle for `unsafe` and lock-free logic.
- **No language prevents semantic races:** Deadlocks, reference cycles, and split-critical-section lost updates (47.6% measured in safe Rust) require locking discipline, invariant design, and interleaving tests.

← [03. The Java Memory Model](03-java-memory-model-and-concurrency-internals.md) · [Index](../README.md) · Next: [05. Lock-Free & Reclamation →](../02-lock-free-and-models/05-lock-free-data-structures-and-reclamation.md)
