[← CS Frontiers Index](README.md) · Chapter 05 of 05

# 05. Deterministic Simulation Testing

> **Distributed-systems bugs live in timing — a late ack, a torn write, a double retry — so unit tests miss them and production cannot replay them. Deterministic Simulation Testing (DST) runs your real code inside a fake world driven by one seeded Pseudorandom Number Generator (PRNG), compressing years of cluster chaos into minutes on one core and reproducing any failure from a single 64-bit seed.**

---

## 1. The Engineering Problem

Consider a classic production nightmare: a payment service double-charges one customer roughly once a month. Logs show a Kafka consumer-group rebalance, a timed-out acknowledgment, and a retry — nothing individually broken. You add debug logging; the bug vanishes. You remove the logging; three weeks later it returns.

This is a **Heisenbug** — a timing-sensitive failure that disappears under observation. It hides in the combinatorial explosion of event schedules. For `n` nodes each running `k` atomic steps, the number of distinct global interleavings is:

`orderings(n, k) = (n × k)! ÷ (k!)ⁿ`

Even tiny systems explode past brute-force testing:
- **2 nodes × 3 steps**: `6! ÷ (3! × 3!) = 720 ÷ 36 = 20` orderings.
- **3 nodes × 5 steps**: `15! ÷ (5!)³ = 756,756` orderings.
- **Real services**: three microservices with dozens of steps each produce astronomical schedules — *before* adding packet drops, duplicates, reorders, network partitions, crashes, disk corruption, or clock skew.

An integration test exercises one lucky interleaving out of trillions. Chaos engineering (such as Netflix's Chaos Monkey) provokes real faults, yet inherits production's curse: once a fault kills a node at a rare microsecond, that exact state is gone forever.

| Approach | Finds timing bugs? | Reproduces them? |
|---|---|---|
| Unit / integration | Almost never (1 path) | N/A |
| Load tests | Rarely, by luck | No |
| Chaos engineering | Yes, eventually | Rarely (timing lost) |
| **DST** | **Systematically** | **Perfectly, by seed** |

DST's radical move is to **confiscate every source of non-determinism** — clocks, scheduling, networking, disk, and entropy — so the entire cluster's execution collapses into a pure function: `run = f(code, seed)`.

---

## 2. The Mental Model in One Picture

Instead of running three processes across three hosts with preemptive threads and real sockets, DST runs the **real production protocol code** inside **one process on one thread**, swapping every external effect for a simulated fault-injecting counterpart fed by one seeded PRNG.

```text
  REAL CLUSTER (unrepeatable)
  3 procs · N threads · wall clock · TCP · NVMe
  Every run differs; bugs vanish under a debugger.
                         │
                         ▼  confiscate all I/O & timing
  SIMULATED CLUSTER (run = f(code, seed))
  ┌─────────────────────────────────────────────────────┐
  │ 1 OS process · 1 thread · real protocol state code  │
  │                                                     │
  │  ┌───────────────────────────────────────────────┐  │
  │  │ Event Priority Queue (ordered by logical ms)  │  │
  │  │  t=5  deliver C→P   t=7  deliver P→B          │  │
  │  │  t=50 client retry timer                      │  │
  │  └──────────────────────┬────────────────────────┘  │
  │                         ▼ pop earliest              │
  │  ┌───────────────────────────────────────────────┐  │
  │  │ Clock JUMPS 5 → 7 → 50 (zero idle wait)       │  │
  │  │ Run handler to completion; push new events    │  │
  │  │ Draw delays, drops & disk faults from 1 PRNG  │  │
  │  └──────────────────────┬────────────────────────┘  │
  │                         ▼ after every event         │
  │        Assert safety, liveness & crash invariants   │
  └─────────────────────────────────────────────────────┘
```

Two superpowers fall out immediately:
- **Perfect replay**: a failing 64-bit seed (`0x7A3F`) is a permanent, portable bug report. Check it into the repository as a regression test and step through event #8 in a debugger forever.
- **Time compression**: simulated time is just an integer the loop jumps to the next event timestamp. Skipping idle timeout waits runs clusters at **100–1,000× real-time**, packing years of chaos into minutes on one core.

---

## 3. How It Actually Works

### 3.1 Seizing Every Source of Non-Determinism

Determinism is binary: **99% deterministic is 0% deterministic**. One stray `System.currentTimeMillis()` or randomized hash-map iteration desynchronizes replay and destroys your bug report. Every external input must be intercepted:

| Source | Real World | Under DST |
|---|---|---|
| Wall clock | `now()`, NTP drift | Logical integer clock |
| Timers / sleeps | OS timer wheel | Priority-queue events |
| Threading | Preemptive OS threads | 1 cooperative event loop |
| Network | TCP delay, drop, dup | In-mem bus + seeded PRNG |
| Disk & `fsync` | Reorder, torn, bitrot | Fault-modeling NVMe mock |
| Randomness | OS entropy, `random()` | Single seeded PRNG |
| Map iteration | Hash-seed randomized | Sorted / insertion order |
| Memory layout | ASLR addresses | Never branch on pointers |

Key failure modes the mocks must simulate explicitly:
- **Network faults**: Transmission Control Protocol (TCP) delays, drops, duplicates, packet reordering, asymmetric partitions (`A` reaches `B`, `B` cannot reach `A`), and gray failures (slow/flapping links).
- **Disk faults**: Non-Volatile Memory Express (NVMe) and Solid-State Drive (SSD) write reordering, **torn writes** (crash mid-sector leaving half-old, half-new bytes), silent bitrot, and lying `fsync` acknowledgments where a drive's volatile cache drops "flushed" data on power loss.
- **Runtime leaks**: Network Time Protocol (NTP) clock jumps, Address Space Layout Randomization (ASLR) leaking through identity hash codes, and — on the Java Virtual Machine (JVM) — unpredictable Garbage Collector (GC) pauses and Just-In-Time (JIT) recompilations (see [Compilers Ch 08](../compilers-and-runtimes/04-runtimes-jit-and-gc/08-interpreters-bytecode-vms-and-jit-compilers.md) and [Concurrency Ch 08](../concurrency-and-parallelism/02-lock-free-and-models/08-green-threads-virtual-threads-and-work-stealing.md)).

### 3.2 Worked Micro-Example: One Seed, One Bug, Perfect Replay

Take three actors: Client `C`, Primary `P`, and Backup `B`. `C` sends write `w1` to `P`; `P` applies and replicates to `B`; `B` applies and acks `P`; `P` acks `C`. `C` retries after 50 ms of silence. Planted bug: `P` lacks deduplication, so a retried `w1` applies twice. Invariant checked after every event: `applies(P, w1) ≤ 1`.

Drive the network with one tiny Linear Congruential Generator (LCG): `next = (21 × prev + 7) mod 100`. Rule: `draw < 30` drops the packet (30% loss); otherwise delay is `1 + (draw mod 5)` ms.

**Seed `42`** produces draws `89 → 76 → 3 → 70`:
- `21 × 42 + 7 = 889 → 89` (deliver, delay `1 + 4 = 5 ms`)
- `21 × 89 + 7 = 1876 → 76` (deliver, delay `1 + 1 = 2 ms`)
- `21 × 76 + 7 = 1603 → 3` (`< 30` → **dropped**)
- `21 × 3 + 7 = 70 → 70` (deliver, delay `1 + 0 = 1 ms`)

```text
 t(ms) draw event                              state
 --------------------------------------------------------
   0    -   C sends w1->P, retry timer @50     -
   0   89   89>=30: deliver C->P (+5ms)        -
   5    -   P applies w1                       P:1
   5   76   76>=30: deliver P->B (+2ms)        -
   7    -   B applies w1                       B:1
   7    3   3<30: B->P ack DROPPED             -
  50    -   retry fires; C resends w1          -
  50   70   70>=30: deliver C->P (+1ms)        -
  51    -   P applies w1 AGAIN                 P:2  FAIL
 --------------------------------------------------------
 INVARIANT VIOLATED at t=51, event #9, seed=42
```

**Seed `43`** produces `10 → 17 → 64 → 51 → 78`: the first send (`10`) and first retry (`17`) both drop, the second retry at `t=100` succeeds (`64`), replicates (`51`), and acks (`78`). Result: `P:1`, invariant passes. Same code, same bug, friendlier schedule. Sweeping thousands of seeds per second finds the exact losing ticket (`42`) and hands you a film strip of the bug.

### 3.3 Swarm Testing & Cooperative Fault Injection (`BUGGIFY`)

Randomly dropping packets alone rarely hits deep protocol corners where three edge cases collide simultaneously. Two techniques multiply bug-finding power by orders of magnitude:

- **Swarm testing**: instead of enabling every fault and tuning knob equally on every run, each seed randomly picks a *subset* of configuration profiles (e.g., tiny page sizes + high packet loss + disabled batching on one seed; huge clock skew + slow disk on another). Avoiding "always-on average chaos" prevents frequent faults from masking rare ones.
- **`BUGGIFY` (FoundationDB's secret weapon)**: developers embed cooperative chaos hooks directly inside production source code. In production builds, `BUGGIFY` compiles to `false`. In simulation, each `BUGGIFY` call site is randomly enabled per seed and fires on a small fraction of evaluations — forcing tiny buffers, premature timeouts, forced compactions, early connection closes, or slow `fsync`s. This amplifies 1-in-1,000,000 edge paths by **~1,000×**.
- **Swizzle-clogging**: FoundationDB's signature network torture pattern that progressively strangles a node's connections and restores them in random order, disproportionately flushing out split-brain and gray-failure bugs.

### 3.4 Invariants, Linearizability & Liveness Oracles

A simulator that never crashes is useless unless an oracle catches silent corruption. Production DST harnesses assert four layers of invariants continuously:

1. **Linearizability & history checking**: record every client invocation and response timestamp, then verify the history against a linearizability checker such as **Porcupine** (Go) or **Jepsen's Knossos/Elle** — confirming every operation appears to execute atomically between call and return.
2. **Domain & conservation invariants**: financial systems like TigerBeetle assert strict **conservation of money** (sum of debits equals sum of credits across every account on every tick) and zero lost acknowledged writes.
3. **Crash-recovery & physical invariants**: kill replicas mid-write, tear un-`fsync`ed sectors, reboot from simulated disk, and verify Write-Ahead Log (WAL) checksums, B-tree / Log-Structured Merge-tree (LSM) structural integrity, and replica convergence.
4. **Liveness & reachability**: a deadlocked cluster passes pure safety checks. TigerBeetle's simulator asserts *progress* (operations eventually complete after faults subside). Antithesis splits properties into **`always` assertions** (safety invariants across all branches) and **`sometimes` assertions** (reachability — confirming recovery paths actually execute). You can also run **trace validation**, feeding simulated state transitions into a TLA+ or Quint specification ([Chapter 04](04-formal-verification-and-tla-plus.md)) to verify code matches the formal design.

```text
  [Simulated Cluster] ──► history log (invoke / return)
          │                         │
          ▼                         ▼
   Physical & Domain Checks   Porcupine / Knossos Check
   · WAL / B-tree checksums   · Linearizable order?
   · debits == credits        · Matches TLA+/Quint spec?
   · Liveness: progress made  · Zero lost committed writes
```

### 3.5 Three Architectures: White-Box Sim vs Hypervisor

Teams choose where to draw the determinism boundary — inside the language runtime (white-box) or below the Operating System (OS) kernel (black-box):

```text
  IN-PROCESS (White-Box)       HYPERVISOR (Black-Box)
  FDB Flow, VOPR, MadSim       Antithesis Deterministic VM
  ┌────────────────────────┐   ┌────────────────────────┐
  │ App logic (1 thread)   │   │ Unmodified containers  │
  ├────────────────────────┤   │ (JVM, Go, C++, Rust)   │
  │ Mock Net / Disk / Time │   │ Real OS kernel & TCP   │
  └────────────────────────┘   ├────────────────────────┤
  Surgical, 1000x fast,        │ Deterministic Hyperv.  │
  requires DST-shaped code     └────────────────────────┘
                               Zero rewrite, full stack
```

| System | Layer & Tech | Signature Superpower | Verified Scale |
|---|---|---|---|
| **FoundationDB** | `Flow` C++ actors + `sim2` | `BUGGIFY` + swizzle-clogging | ~1T sim CPU-hrs; CloudKit |
| **TigerBeetle VOPR** | Zig static-alloc + VSR | 8-9% disk corrupt; liveness | 1024-core 24/7; 700-1000× |
| **Antithesis** | Deterministic hypervisor | Snapshot-branch multiverse | Unmodified Docker/K8s |
| **MadSim / Turmoil** | Async Rust executor swap | Zero-code crate patching | RisingWave, Turso core |

- **FoundationDB (the pioneer)**: built `sim2` *before* writing the database in 2009. Its `Flow` preprocessor compiles `ACTOR`/`await` functions into single-threaded cooperative C++ state machines so an entire multi-datacenter cluster runs in one OS thread. Jepsen's Kyle Kingsbury famously skipped auditing FDB because its simulator was more brutal than Jepsen; FDB shipped with a single user-reported bug before Apple's 2015 acquisition and now underpins Apple CloudKit and Snowflake metadata.

```text
           one OS process, one thread (FDB sim2)
  ┌───────────────────────────────────────────────────┐
  │ Simulated cluster: many "machines", multiple DCs  │
  │                                                   │
  │   ┌─────────┐    ┌─────────┐    ┌─────────┐       │
  │   │fdbserver│    │fdbserver│    │fdbserver│       │
  │   └────┬────┘    └────┬────┘    └────┬────┘       │
  │        └──────────────┼──────────────┘            │
  │                 ┌─────┴──────┐                    │
  │                 │    sim2    │ net + disk mocks,  │
  │                 │ event loop │ 1 PRNG, BUGGIFY    │
  │                 └────────────┘                    │
  └───────────────────────────────────────────────────┘
```

- **TigerBeetle VOPR**: named after *WarGames*'s WOPR, the Viewstamped Replication Operations Simulator tests a Zig financial database built on Viewstamped Replication (VSR — [Chapter 01](01-modern-consensus-calvin-and-flexible-paxos.md)) with zero dynamic allocation. VOPR checks logical and physical invariants on every tick, injects **~8% storage read corruption and ~9% write corruption per replica**, runs at **~700–1,000×** time compression, and burns a 1,024-core fleet 24/7. TigerBeetle also compiled VOPR to WebAssembly (WASM) at `sim.tigerbeetle.com` and commissioned an independent Jepsen audit.

| VOPR Metric | Observed Scale |
|---|---|
| Time compression | ~700–1,000× (`3.3 s` ≈ `39 min` real) |
| 1 hour / 1 day of VOPR | ≈ 1 month / ≈ 2 years of cluster life |
| Continuous fleet | 1,024 cores, 24/7 on latest build |
| Failing bug artifact | One 64-bit seed, replayable anywhere |
- **Antithesis (below the OS)**: founded by FDB alumni Will Wilson and Dave Scherer, Antithesis built a **deterministic hypervisor** that makes CPU execution, thread scheduling, clocks, and I/O replayable for unmodified containers. Its **multiverse** engine snapshots full VM state at interesting moments and forks hundreds of timelines with different faults, steered by Reinforcement Learning (RL) novelty search:

```text
  t=0 ───────────► Snapshot S at t=1000 (leader elected)
                         │
       ┌─────────────────┼─────────────────┐
       ▼                 ▼                 ▼
   kill node B     partition A|BC     torn write on C
       │                 │                 │
       ▼                 ▼                 ▼
   more branches    more branches     BUG FOUND
                                      replay = S + choices
```

Backed by a $47M seed and $105M Series A led by Jane Street, Antithesis is used by the Ethereum Foundation (verifying the Merge), Confluent (Kafka), `etcd`, Turso, Sui, Synadia (NATS), and Filecoin — and ships a Command-Line Interface (CLI) so coding agents can autonomously iterate against deterministic multiverse failures.

---

## 4. In Production & Live Inspection

### Rust: `madsim` and `turmoil`

Async Rust naturally separates state machines (`Future`s) from I/O executors, making in-process DST ergonomic without a custom compiler. **MadSim** impersonates Tokio and swaps real network/service clients via Cargo's `[patch]` table — zero application changes required (used across RisingWave's entire integration suite and MadRaft):

```toml
# Cargo.toml — swap real infra for deterministic sims
[patch.crates-io]
tokio       = { package = "madsim-tokio", ... }
tonic       = { package = "madsim-tonic", ... }
rdkafka     = { package = "madsim-rdkafka", ... }
etcd-client = { package = "madsim-etcd-client", ... }
aws-sdk-s3  = { package = "madsim-aws-sdk-s3", ... }
```

Run deterministically with:

```bash
RUSTFLAGS="--cfg madsim" cargo test --test sim_cluster
MADSIM_TEST_SEED=42 RUSTFLAGS="--cfg madsim" cargo test
```

The Tokio team's **`turmoil`** family offers `turmoil-net` (simulated sockets), `turmoil-fs` (torn-write filesystem), and `turmoil-io-uring`, while AWS **`shuttle`** explores deterministic thread interleavings in-process (similar to Dropbox's deterministic Rust sync-engine tests).

### Java, Go & Backend Services: The 5 Rules of Sim-Shaped Code

Full in-process DST on the JVM is impractical because GC pauses, JIT compilation, and preemptive threads leak non-determinism. Practical JVM paths are: (1) **Antithesis** for unmodified services, (2) JetBrains **Lincheck** for deterministic interleaving checks on concurrent data structures (which has found real JDK collection bugs), and (3) the **LMAX Disruptor / Aeron Cluster** pattern — a single-threaded deterministic core with journal replay ([HFT Ch 06](../hft-low-latency/06-low-latency-java-aeron-chronicle-disruptor.md)).

In Java, Go, or Rust, structure critical state-machine code around five rules:
1. **Put every effect behind an interface**: inject `Clock` (e.g., `java.time.Clock`), `Net`, `Storage`, and `Entropy` — never call `System.nanoTime()` or `Math.random()` inside protocol logic.
2. **Keep the core single-threaded ("sans-I/O")**: one state machine handles one event at a time; push threads to thin I/O adapters at the edges.
3. **One PRNG to rule them all**: backoff jitter, Universally Unique Identifiers (UUIDs), and sampling all draw from the single seeded `Entropy`.
4. **Deterministic collections**: iterate `LinkedHashMap` or sorted maps, never bare `HashMap` or Go's intentionally randomized `map` iteration.
5. **Treat simulation as a first-class Continuous Integration (CI) target**: wire `buggify` hooks and sweep seeds continuously.

```java
// Inject every door to the outside world
interface Clock {
  long nowMs();
  void after(long ms, Runnable task);
}
interface Net {
  void send(int nodeId, byte[] msg);
}
interface Storage {
  void write(long off, byte[] b);
  void fsync();
}
interface Entropy {
  long nextLong();
  boolean buggify(String pointId);
}

// Sans-I/O core: pure state machine + BUGGIFY hooks
final class Replica {
  void onMessage(int from, byte[] msg) {
    int batch = entropy.buggify("tiny-batch") ? 1 : 64;
    if (entropy.buggify("slow-fsync")) {
      storage.delayNextFsync(30_000);
    }
    process(from, msg, batch);
  }
}
```

In Go, pair sans-I/O state machines with injected clocks, `testing/synctest` for virtualized goroutine time, and **Porcupine** to assert linearizability over recorded call histories. Wire the CI loop the way FDB and TigerBeetle do — including a determinism canary that verifies identical traces across back-to-back runs of the same seed:

```text
  every commit
       │
       ▼
  CI: 100 fresh seeds + replay all saved bug seeds
       │
       ▼
  Nightly fleet: sweep millions of seeds in parallel
       │
       ▼  bug + 64-bit seed found
  Check failing seed into repo as permanent regression
```

```bash
# CI determinism canary: same seed must yield exact trace
./sim --seed 0x7A3F --trace /tmp/run1.log
./sim --seed 0x7A3F --trace /tmp/run2.log
diff -q <(sha256sum /tmp/run1.log | awk '{print $1}') \
        <(sha256sum /tmp/run2.log | awk '{print $1}')
```

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

Each verification layer attacks a different failure class; strong teams layer them rather than picking one:

| Method | What Runs | Replay? | Best Catches |
|---|---|---|---|
| **TLA+ / Quint** | Abstract spec | Proof | Design & protocol flaws |
| **DST** | Real code, fake OS | 1 seed | Impl × fault timing bugs |
| **Fuzzing** | 1 component | Input | Parsers, memory safety |
| **Chaos / Jepsen** | Real prod/staging | Rarely | Infra, DNS, kernel, ops |

### Honest Limitations & Failure Modes

- **The fidelity gap below the mock line (Turso's `io_uring` lesson)**: everything an in-process simulator mocks is vouched for, not tested. Turso (rewriting SQLite in Rust) built an internal DST harness that replaced the I/O loop — so it could never see bugs in its real Linux `io_uring` integration. Running unmodified Turso inside Antithesis's deterministic hypervisor caught real **`io_uring` partial-write bugs** that the internal simulator was structurally blind to.
- **Hardware, kernel & deployment blind spots**: no in-process simulator catches Network Interface Card (NIC) firmware bugs, cloud load-balancer timeouts, Identity and Access Management (IAM) misconfigs, or Domain Name System (DNS) stalls. Keep Jepsen and staging chaos tests for operational reality.
- **Performance is invisible**: logical clock ticks prove safety and liveness (progress), not real-world p99 latency or lock contention. You still need production-like load benchmarks — contrast ClickHouse's massive non-deterministic query-fuzzer and stress-test armory, which catches performance and concurrency regressions without seed replay.
- **Probabilistic coverage & determinism erosion**: random walks over astronomical state spaces never *prove* bug absence (pair with [Chapter 04](04-formal-verification-and-tla-plus.md)). Worse, a single library upgrade calling an internal clock silently breaks determinism. **Triage guard**: add a CI determinism canary that runs the same seed twice and asserts an identical SHA-256 hash of the entire state-transition log.

### When Not to Over-Optimize

Do **not** rewrite a stateless Create-Read-Update-Delete (CRUD) microservice or brownfield multi-threaded Spring monolith into a single-threaded sans-I/O simulator. Invest in custom in-process DST for stateful, replicated, or money-moving cores (databases, consensus, queues, ledgers, sync engines). For everything else, start with injected `Clock`s, Lincheck/property tests, and — if you need whole-cluster fault replay without a rewrite — a deterministic hypervisor.

---

## 6. 60-Second Cheat Sheet

- **Core equation**: `run = f(code, seed)`. Confiscate clocks, scheduling, networking, disk, randomness, and map ordering so any distributed bug replays instruction-for-instruction from one 64-bit seed.
- **Why unit tests fail**: `3 nodes × 5 steps` already yields `756,756` interleavings before faults; DST jumps logical time to run at **100–1,000× real-time**, packing years of chaos into minutes.
- **Determinism is binary**: 99% deterministic is 0% deterministic; guard replay in CI by running one seed twice and comparing state-trace hashes.
- **Amplify rare paths**: pair **swarm testing** (random fault subsets per seed) with **`BUGGIFY`** hooks (code-invited tiny buffers, slow `fsync`s, premature timeouts) and **swizzle-clogging**.
- **Check more than crashes**: assert **linearizability** (Porcupine/Jepsen), **domain invariants** (conservation of money), **crash-recovery** (torn writes + lying `fsync`), and **liveness** (progress, not just deadlock-free safety).
- **Know the three tiers**: **FoundationDB (`Flow`/`sim2`)** & **TigerBeetle (`VOPR`, 8–9% disk corruption)** for greenfield white-box DST; **MadSim / Turmoil** for async Rust; **Antithesis** deterministic hypervisor (multiverse snapshot-branch) for unmodified JVM/Go/C++ containers.
- **Remember the Turso lesson**: in-process simulators are blind below their mock line (e.g., real `io_uring` partial writes) — layer **TLA+/Quint** (design) + **in-process DST** (protocol code) + **hypervisor / Jepsen / chaos** (kernel & ops).

---

**Previous:** [04. Formal Verification: TLA+, Apalache & Quint](04-formal-verification-and-tla-plus.md) | **Index:** [CS Frontiers](README.md)
