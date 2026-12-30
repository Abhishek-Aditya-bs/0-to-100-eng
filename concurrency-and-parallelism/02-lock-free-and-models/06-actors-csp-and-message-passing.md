← [05. Lock-Free & Reclamation](05-lock-free-data-structures-and-reclamation.md) · [Index](../README.md) · Next: [07. Async/Await & Structured Concurrency →](07-async-await-event-loops-and-structured-concurrency.md)

# 06. Actors, CSP & Message Passing

> **Do not share memory and discipline it with locks—give every piece of state a private owner and pass messages.** Actors address a named process with an async (unbounded-by-default) mailbox; Communicating Sequential Processes (CSP) address an anonymous channel with a zero-capacity rendezvous. That single duality decides your backpressure, your ordering, and your 03:00 failure mode.

---

## 1. The Engineering Problem

Shared-memory concurrency fails at team scale because **lock discipline is global and unenumerable**. A lock-ordered `transfer(from, to)` method is correct only if *every* code path touching `Account.balance`—present and future—acquires the same monitors in the same order. With `n` access sites, proof complexity is quadratic in interleavings, and one lockless `getBalance()` added for a dashboard silently reintroduces a data race.

Message passing eliminates data races by grammar: no thread can name another owner's mutable fields. Yet trading shared memory for message passing hands back two concrete engineering bills, measured on a 4-core ARM64 Neoverse-N1 host:

- **The Actor bill (unbounded queues & latency ramps):** An in-process actor round trip costs ~1.0 µs (1.9M–7.5M msg/s depending on dispatcher batching). Under a **1.6× overload** (`λ = 8,000 msg/s`, `μ ≈ 5,000 msg/s`), an unbounded mailbox serves 4,963 msg/s at **3.80 s mean latency (7.61 s max)** with `dropped = 0`, then dies with `OutOfMemoryError` at **309 seconds**. Capping the mailbox at 1,024 serves identical throughput (4,925 msg/s) at **205 ms flat** while visibly dropping 60,495 messages.
- **The CSP bill (blocking sends & leaked goroutines):** A Go unbuffered channel round trip costs **480 ns**—22% channel machinery, **78% scheduler park/unpark**—making a channel guarding a counter **28× slower** than a `sync.Mutex` (331 ns vs 11.8 ns). Because sends block by default, the signature bug flips to silently parked goroutines: in Tu et al.'s ASPLOS 2019 study of Docker, Kubernetes, etcd, CockroachDB, gRPC-Go, and BoltDB, **58% of real blocking bugs** came from message passing (not locks), and Go's deadlock detector caught only **2 of 21** reproduced bugs.

---

## 2. The Mental Model in One Picture

Actors and CSP are formal duals. An actor names its **recipient** and queues implicitly; a CSP process names an **anonymous channel** and synchronizes explicitly. You do not get both defaults at once.

```text
ACTOR MODEL: sender addresses a NAMED PROCESS
  P --tell(Q, m)--> +------------------+
                    | mailbox of Q     | (FIFO/sender,
  R --tell(Q, m)--> | [m3][m2][m1]     |  unbounded def.)
                    +--------+---------+
                             | 1 msg at a time
                             v
                    +------------------+  +-------------+
                    | behavior(m)->b'  |->| private     |
                    +--------+---------+  | state       |
                             |            +-------------+
           +-----------------+-----------------+
           v                 v                 v
       send msgs       spawn children    become(next)

CSP MODEL: sender addresses an ANONYMOUS CHANNEL
  P --send--> +------------------+ <--recv-- Q
              |   chan T         |
  R --send--> | (cap 0 = direct  | <--recv-- S
              |  rendezvous)     |
              +------------------+
  Channel is a first-class value: pass, return, close,
  or multiplex via `select`. Neither end names the other.
```

| Dimension | Actors (Erlang / Pekko) | CSP (Go / Kotlin / jox) |
|---|---|---|
| Addressing | Named `ActorRef` / `Pid` | Anonymous typed `chan T` |
| Default cap | Unbounded mailbox | Zero (sync rendezvous) |
| Backpressure | Opt-in config/protocol | Built-in by default |
| Fan-out / choice | Router / mailbox scan | N readers / uniform `select` |
| Failure model | Supervision trees | Error values + `context` |
| Network span | Location-transparent | Strictly in-process |
| Signature bug | Unbounded queue → OOM | Leaked parked goroutine |

---

## 3. How It Actually Works

### 3.1 Actor Axioms, Dispatcher Loops & Ordering

Carl Hewitt's 1973 model defines an actor system as a configuration `⟨A, M⟩`—actor map `A : Addr → Behavior` plus an unordered multiset `M` of in-flight messages—with exactly three permitted effects per message: **(1) send** finite messages, **(2) create** finite actors, and **(3) become** (designate the behavior for the next message). Designating behavior turns protocols into explicit state-machine functions (`open → reserved → sold`): a `sold` behavior physically omits the `Pay` handler, making illegal transitions unrepresentable and atomic for free.

Because 1 million OS threads at 1 MiB stack each would reserve 1 TiB, production runtimes multiplex `N` passive actors onto `M` carrier threads (`N ≫ M`). The entire dispatcher loop rests on four load-bearing invariants:

```text
DISPATCHER TURN (Akka / Apache Pekko shape)
  tell(m):
    mailbox.add(m)                  // release-store
    if scheduled.CAS(false, true):  // non-blocking mutex
      executor.execute(this)

  run():
    try:
      while n < throughput:
        m = mailbox.poll()          // acquire-load
        if m == null: break
        behavior = behavior.receive(m)
        n++
    finally:
      scheduled.set(false)          // 1. CLEAR FIRST
      if !mailbox.isEmpty():        // 2. THEN RE-ARM
        schedule()
```

1. **Off-path contention:** `scheduled.CAS` ensures one thread runs an actor at a time without blocking senders; a failed CAS simply means another thread is already draining.
2. **Re-arm order prevents lost wakeups:** Clearing `scheduled` *before* checking `mailbox.isEmpty()` is mandatory. Reversing those two lines lets a concurrent `tell()` see `scheduled == true` and strand a message forever.
3. **Free happens-before:** `mailbox.add` (release) synchronizes-with `mailbox.poll` (acquire), and the `scheduled` CAS orders turn `k` before turn `k+1`, so plain non-`volatile` actor fields are visible across carrier threads.
4. **Throughput batch knob:** Bounding messages per turn amortizes pool scheduling. Measured on 4 cores: `throughput = 1` yields **1.92M msg/s** (1,345 ns RTT); Akka/Pekko's default `5` jumps 3.6× to **6.84M msg/s** (1,060 ns RTT); `100` adds only 10% throughput (**7.54M msg/s**) while hurting RTT by 22% (1,294 ns). A trivial seat-reservation actor costs 140 ns/op vs 35 ns for `synchronized` (4× tax); that ~0.5 µs fixed toll vanishes once per-message work reaches ≥ 50 µs.

**Ordering guarantee — per-sender FIFO, nothing else:** Messages from `A` to `B` arrive in send order; interleavings across senders `A` and `C` are unconstrained (measured: **51 distinct global orders** in 200 trials, 0 FIFO violations). Four ways code silently breaks ordering:

- **Non-transitive causality:** `A → B` (`m1`) and `A → C → B` (`m2'`) use distinct lanes; `B` may legally see `m2'` first without sequence numbers or version vectors.
- **`ask` reply races:** `Patterns.ask` spawns a temporary reply actor. Two sequential `ask` calls piped back via `pipeTo(self)` arrive in *completion* order, not issue order.
- **Re-queueing & priority mailboxes:** `stash()`/`unstashAll()` and Erlang/OTP 28's **priority messages** (`alias/1` + `erlang:send(Alias, Msg, [priority])`, EEP-76) insert ahead of older queued messages.
- **Network resets:** Remote TCP drops or Akka Cluster Sharding rebalances drop in-flight messages and reset ordering.

**Fairness & timeouts:** Clinger's 1981 actor semantics guarantee eventual delivery with *unbounded* delay (unbounded nondeterminism). An actor cannot distinguish "slow" from "dead", so every request-reply needs an explicit timeout (`gen_server:call` defaults to 5 s; Akka `ask` requires a `Timeout`)—a *liveness* decision, not proof the work failed.

**Copy vs zero-copy transfer:** Copying messages guarantees isolation but costs bandwidth. Erlang's BEAM copies small terms across per-process heaps, but binaries **> 64 bytes** live in a shared off-heap ref-counted arena (zero-copy pointer pass—watch for sub-binary slices pinning huge buffers). Rust channels transfer ownership at zero copy cost via compile-time `Send` + move semantics. JVM actors pass object references locally (zero-copy, *must* be deeply immutable) and serialize over the wire (Jackson/Protobuf; Akka/Pekko disabled Java serialization by default).

### 3.2 Supervision, BEAM Isolation, Backpressure & Reentrancy

Erlang's **"let it crash"** rests on Jim Gray's split between deterministic **Bohrbugs** and timing-dependent **Heisenbugs** (Tandem TR 85.7). A crashed actor's state is suspect; moving recovery out to a supervisor discards corrupted state and rebuilds cleanly from a known-good initial value.

```text
SUPERVISION TREE (fault-containment hierarchy)
              [ Root Supervisor ]   one_for_one (1 in 5s)
                /             \
     [ DB Pool Sup ]       [ Session Sup ]
      (one_for_all)         (one_for_one)
        /       \            /     |     \
    [conn1]  [conn2]     [sA]    [sB]    [sC]  <- error
                                                  kernel
```

- **Strategies:** `one_for_one` restarts only the failed child (independent sessions); `one_for_all` restarts all siblings (shared handshake/pool state); `rest_for_one` restarts the failed child plus those started after it (ordered startup dependencies); dynamic pools spawn per-request workers.
- **Restart storms & cost:** OTP enforces a restart intensity/period (default: >1 restart in 5 s escalates to the parent). Akka/Pekko Typed default to **`stop`** (not restart) and provide `restartWithBackoff(min, max, randomFactor)` where jitter prevents lockstep herds. Never re-queue a poison message—drop it to **dead letters** after failure. Measured in-process restart cost (including rebuilding an 8 KiB state array): **20,000 restarts in 175 ms (~3–4 µs/restart)**, seven orders of magnitude faster than a 20-second Kubernetes pod restart.
- **BEAM VM isolation:** Each Erlang/Elixir process starts with a private **233-word heap** (~2.7 KiB total; default limit `+P` = 262,144, scales to millions), runs **per-process Garbage Collection (GC)** with no global stop-the-world pause, and uses **reductions-based preemptive scheduling** (~4,000 function-call/BIF reductions per slice) so CPU-heavy loops cannot starve latency-sensitive peers.

**Backpressure math (why unbounded mailboxes are a fuse):** When arrival rate `λ` exceeds service rate `μ`, queue depth `L`, wait time `W`, and heap exhaustion `t_oom` grow linearly:

```text
  L(t)  = (λ - μ) · t
  W(t)  = L(t) / μ = ((λ / μ) - 1) · t
  t_oom = H / ((λ - μ) · b)    [b = retained bytes/msg]

  Worked check (H=128 MiB, λ=8000, μ=4963, b=136 B):
    slope = 8000 - 4963 = 3037/s    (measured: 3046/s)
    W_max at t=20s      = 7.60 s    (measured: 7.605 s)
    t_oom = 134.2 MB / (3050 × 136)
          = 324 s                   (measured: 309 s)
```

Four real flow-control mechanisms exist: **(1) Block** (preserves messages, but deadlocks on any `A ↔ B` cycle—why BEAM refuses bounded mailboxes), **(2) Drop** (load shedding with an instrumented counter), **(3) Credit/Demand** (consumer-driven `request(n)`, Reactive Streams, Akka Streams `mapAsync(parallelism)`), and **(4) Edge rate limiting** (token bucket). On BEAM, defend mailboxes with `process_flag(max_heap_size, ...)` (kill bloated process instead of node OOM), `message_queue_data = off_heap` (keep GC off long queues), OTP 27's `long_message_queue` system monitor, and `pobox`/`sbroker`.

**Compile-time actors & the reentrancy hazard:** Swift's `actor` types enforce compile-time data-race isolation (Swift 6), but are **reentrant at `await` by default** (SE-0306) to avoid cycles. Treat every `await` inside a reentrant actor as a **lock release**—a Time-Of-Check to Time-Of-Use (TOCTOU) window where another caller can mutate actor state:

```swift
actor Account {
  var balance = 100
  func transfer(_ x: Int) async -> Bool {
    guard balance >= x else { return false } // CHECK
    await ledger.write(x) // <-- SUSPENSION (LOCK DROP!)
    balance -= x          // ACT: balance may be < x now!
    return true           // FIX: re-check after await
  }
}
```

Microsoft Orleans picks the opposite default (non-reentrant, opt-in `[Reentrant]` / `[AlwaysInterleave]`). Either way, know which default your runtime uses.

**Location transparency vs network reality:** Waldo et al. (1994) showed four irreducible remote differences: **latency** (`0.5 µs` local vs `20–50 µs` loopback vs `0.2–0.5 ms` same-AZ vs `70–80 ms` cross-region), **memory access** (serialization), **partial failure** (at-most-once default; at-least-once requires idempotency + dedupe), and **true concurrency**. Erlang distribution multiplexes all traffic between a node pair over **one TCP connection** (preserves order, suffers head-of-line blocking; 1,024 KiB `+zdbbl` buffer suspends senders on `busy_dist_port`; 60 s `net_ticktime`; full mesh caps practical size at ~50–100 nodes). Akka/Pekko Cluster uses a **phi-accrual failure detector** (`threshold = 8.0`), mandatory Split-Brain Resolver (`keep-majority`), and Cluster Sharding (~10× max nodes, fixed shard count). For distributed **Virtual Actors** (Microsoft Orleans & Ray—automatic activation, placement directories, and partition caveats), see [Advanced CS Frontiers Ch 03](../../cs-frontiers/03-virtual-actors-orleans-and-ray.md).

### 3.3 CSP & Go `hchan` Runtime Internals

Hoare's CSP (1978) treats communication as a **rendezvous**: an unbuffered channel (`cap = 0`) stores nothing and commits sender and receiver jointly. In Go's `runtime/chan.go`, `make(chan T, n)` allocates one `hchan` struct (112 B for `cap 0`, eagerly allocating the ring buffer for `cap > 0`):

```text
Go hchan (runtime/chan.go)
+----------------------------------------------+
| qcount   uint    | items currently buffered  |
| dataqsiz uint    | ring capacity (0 = sync)  |
| buf      ptr ----+--> [ 0 | 1 | 2 | 3 | 4 ]  |
| closed   uint32  |     ^recvx     ^sendx     |
| recvq    waitq --+--> sudog list (receivers) |
| sendq    waitq --+--> sudog list (senders)   |
| lock     mutex   | serializes send & recv    |
+----------------------------------------------+

chansend(c, v):
  lock(c.lock)
  1. c.closed != 0       -> panic("send on closed chan")
  2. recvq non-empty     -> DIRECT STACK-TO-STACK COPY
                            bypass buf! ready(rx), return
  3. qcount < dataqsiz   -> copy v to buf[sendx++], return
  4. else                -> enqueue sudog(&v) on sendq,
                            unlock, gopark()
```

Step 2 is critical: when a receiver is already parked in `recvq`, the runtime copies `v` **directly from the sender's stack to the receiver's stack** (one copy, never touching `buf`). Wait-queue `sudog` descriptors come from a per-`P` cache to avoid heap allocations.

**Go Memory Model — the 4 channel rules (R1–R4):**
- **R1:** A send is synchronized-before the completion of the corresponding receive (publishes sender's prior writes).
- **R2:** Closing a channel is synchronized-before any receive returning the zero value (`ok == false`). Because `close()` wakes every parked receiver and every future reader immediately, `close(done)` is Go's 1-to-N broadcast.
- **R3:** A receive from an **unbuffered** channel is synchronized-before the send completes. The sender *knows* a partner took the value; a buffered send proves nothing about whether a receiver is even alive.
- **R4:** The `k`-th receive on a channel of capacity `C` is synchronized-before the `(k + C)`-th send completes. This is formal backpressure: `in_flight(t) ≤ C`, and by Little's Law (`L = λ · W`), queueing latency is hard-bounded by **`W ≤ C / λ`**.

**Channel Axioms:**

| Operation | `nil` channel | Open channel | Closed channel |
|---|---|---|---|
| `ch <- v` (send) | Blocks forever | Sends / blocks | **Panics** |
| `<-ch` (recv) | Blocks forever | Recvs / blocks | Zero value, `ok=false` |
| `close(ch)` | **Panics** | Closes (bcast) | **Panics** |

**Goroutine arithmetic & the buffer U-curve:** A goroutine starts with a 2 KiB contiguous stack (`_StackMin`), spawns in ~433 ns, and 1,000,000 parked goroutines consume **2.1 GiB RAM and 1.72 s**. Contrary to intuition, **bigger channel buffers are slower**. Measured 1P→1C throughput per item:

```text
  ns/item
   240 |* (cap 0: 238 ns)
   180 | * (cap 1: 176 ns)
   120 |   * (cap 4: 117)                 * (cap 64K: 149)
    60 |      * * *** (cap 128: 59.5 ns) * (cap 1K: 95)
       +--+----+----+------+--------+-------+------> cap
          0    4   32     128      1024    65536
```

Going from `C = 128` (1 KiB ring, L1-resident) to `C = 65,536` (512 KiB, misses L1/L2) degrades throughput **2.5×** due to cache eviction, losing the `recvq` direct-handoff path, and larger GC root scans. Even `GOMAXPROCS=1` beats `GOMAXPROCS=4` on a single-channel 1P→1C pipe (62.0 vs 66.9 ns) because keeping both ends on one core avoids cross-core cache-line coherence transfers. Only **four legitimate reasons to buffer** exist: (1) absorb a measured burst, (2) decouple jittery stages with an L1-fitting ring (`64–256`), (3) **capacity `1`** so an abandoned timeout result never leaks its sender goroutine, and (4) a counting semaphore (`make(chan struct{}, N)`).

```go
// Cap-1 fix: prevents sender leak if ctx times out
func query(ctx context.Context) (string, error) {
  out := make(chan string, 1) // <-- cap 1 is the fix
  go func() { out <- slowBackend() }()
  select {
  case v := <-out:   return v, nil
  case <-ctx.Done(): return "", ctx.Err()
  }
}
```

### 3.4 `selectgo` Internals & Idiomatic Channel Patterns

`select` atomically waits on multiple channel ops without lock-order deadlocks via a two-pass runtime algorithm (`runtime/select.go`):

```text
selectgo(cases[0..N-1]):
  1. Sort involved hchan pointers by MEMORY ADDRESS
     and acquire all locks in that global total order
     (eliminates A/B vs B/A lock-order deadlocks!).
  2. PASS 1: Poll cases in a UNIFORM RANDOM order.
     - Ready case found? Execute, unlock all, return.
     - `default:` present? Unlock all, run it (4.7 ns).
  3. PASS 2: Enqueue one sudog per case on each channel's
     waitq, unlock all, gopark().
     - Any partner wakes us -> winning case executes;
       lock all again, dequeue the other N-1 sudogs.
```

Measurements confirm the design: two permanently ready cases split **49.985% vs 50.015%** over 1M trials (preventing starvation, unlike Erlang's sequential mailbox scan). Cost scales linearly with case count: 1 case = **51.6 ns** (rewritten to bare op), 2 cases = **102 ns**, 4 cases = **186 ns**; non-blocking load shedding via `default:` takes **4.72 ns**. Setting a closed channel variable to `nil` dynamically disables its `select` case because receiving from `nil` blocks forever.

**Ownership & core Go patterns:** Always enforce the **ownership rule**—the goroutine that creates a channel is the only one that writes to it and runs `defer close(out)`, returning a receive-only `<-chan T`. That makes "send on closed channel" unrepresentable.

- **Pipeline:** `stage(ctx, in <-chan T) <-chan U` composes like functions; wrap every stage in an `or-done` `select` with `case <-ctx.Done(): return` (~17 ns/iter) so early exit never strands upstream producers.

```go
// Ownership + or-done pipeline stage
func square(
  ctx context.Context, in <-chan int,
) <-chan int {
  out := make(chan int)
  go func() {
    defer close(out) // creator writes & closes
    for v := range in {
      select {
      case out <- v * v:
      case <-ctx.Done(): return
      }
    }
  }()
  return out
}
```
- **Fan-out / Worker Pool:** `N` workers ranging over one channel act as a work-stealing pool, *but* `hchan.lock` serializes access (4 consumers = **97.7 ns/item** vs 61 ns for 1; sharding per worker recovers half). By Amdahl's law, break-even work per item is `W = H · P / (P − 1)` (≈ **131 ns** on 4 cores; target ≥ **650 ns**). A 390 ns task ran **slower** in a 4-worker pool (440 ns, 0.89×) until **batched 64 items/send** (145 ns, 2.70×).
- **Fan-in & `or-done`:** Spawn `N` forwarders selecting on `ctx.Done()` into a shared `out`, with a single closer goroutine running `wg.Wait(); close(out)`.
- **Semaphore & `errgroup`:** `sem := make(chan struct{}, N)` caps concurrency; `errgroup.WithContext(ctx)` + `g.SetLimit(N)` cancels sibling work on the first error and waits for all goroutines. Always `defer cancel()` on `context.WithCancel`/`WithTimeout`, and keep context trees wide rather than deep (a 16-level chain takes ~2.8 µs to cancel).

### 3.5 Cross-Language Channels: Rust, Kotlin & JVM

- **Rust channels:** `std::sync::mpsc` enforces zero-copy ownership transfer via `Send` + move semantics (touching a sent value is a compile error). For Multi-Producer Multi-Consumer (MPMC) or `select!`, **`crossbeam-channel`** uses lock-free bounded arrays and segmented lists. For async runtimes, **Tokio** splits semantics into four specialized types: `mpsc` (bounded backpressure), `oneshot` (single reply, auto-cancels on drop), `broadcast` (MPMC ring; slow readers get `RecvError::Lagged`), and `watch` (latest-value snapshot for config/shutdown). Async futures hold only live locals (~100–300 B vs Go's 2 KiB stack: ~300 MiB vs 2.1 GiB at 1M idle sockets), trading stackless RAM savings for function coloring.
- **Kotlin `Channel` & `Flow`:** `kotlinx.coroutines` implements Koval–Alistarh–Elizarov's lock-free segmented channel (`RENDEZVOUS`, `BUFFERED`, `CONFLATED`, `UNLIMITED`) plus `select`; cold `Flow` handles backpressured pipelines (the legacy `actor` builder is obsolete).
- **JVM Virtual Threads & `jox`:** On JDK 21+, `LinkedBlockingQueue` (two locks: `putLock`, `takeLock`) beats single-lock `ArrayBlockingQueue` 2× in 1P→1C throughput (**155 ns** vs 313 ns). **`jox`** brings Kotlin's channel algorithm and a real `Select.select(...)` to virtual threads (**844 ns** rendezvous vs Go's 480 ns). **Critical trap:** `SynchronousQueue` on virtual threads regresses **4.4×** (**12,736 ns** vs 2,922 ns on platform threads) because its `TransferStack` spins before parking, pinning the carrier and starving the partner virtual thread. Spin-then-park queues are hostile to virtual threads.

---

## 4. In Production & Live Inspection

**Real-world deployments:**
- **WhatsApp (Erlang/BEAM):** ~2 million concurrent TCP connections per FreeBSD server using one process per connection; the actor model shrank the blast radius to a single socket.
- **Discord (Elixir):** ~5 million concurrent users (`GenServer` per WebSocket session and guild). Their real bottlenecks match Section 5: hot guild processes (celebrity keys) and million-session fan-outs, mitigated via manifold fan-out and dynamic-sampled `Transport` trace envelopes (since stack traces break across mailboxes). *(Note: Ericsson AXD301's famous "nine nines" availability figure was an unverified customer slide per Joe Armstrong's own thesis—cite WhatsApp and Discord for measured scale.)*
- **Kubernetes & Uber (Go CSP):** `client-go`'s `NewDelayingQueue` spawns a `waitingLoop` goroutine that leaks whenever `Shutdown()` is missed. At Uber (~75M LoC Go monorepo, CGO 2024), **`goleak`** caught **857 pre-existing leaks** in unit tests, and 21 production LeakProf fixes cut up to **34% CPU and 9.2× memory**. Always size worker pools with `runtime.GOMAXPROCS(0)` (cgroup-aware since Go 1.25), never `runtime.NumCPU()`.
- **JVM Licensing:** Lightbend moved Akka 2.7+ to the **Business Source License (BSL 1.1)** (commercial license required above $25M revenue). **Apache Pekko** is the Apache 2.0 fork of Akka 2.6.20 with a mechanical `akka.` → `pekko.` migration.

**Live inspection & testing commands:**

```bash
# 1. Go 1.27+ GC-reachability goroutine leak profile
#    Works in live servers (unlike quiescence deadlock!)
go tool pprof \
  http://localhost:6060/debug/pprof/goroutineleak

# 2. Go 2-second stack dump: grep [chan send] / [select]
kill -QUIT <pid>

# 3. Go unit tests: 8ms synctest bubble + goleak
#    synctest.Test fails if any goroutine stays blocked
#    TestMain: goleak.VerifyTestMain(m)
go test -race ./...
# 4. Go 1.26+ runtime metrics & block profiling:
#    /sched/goroutines:goroutines (live vs -created)
#    runtime.SetBlockProfileRate(10000) -> /pprof/block
```

```erlang
%% 4. Erlang/Elixir: top fat mailboxes & OTP 27+ monitor
recon:proc_count(message_queue_len, 10).
erlang:system_monitor(self(),
  [{long_message_queue, {1000, 5000}}]).
recon:scheduler_usage(1000).
msacc:start(1000), msacc:print().
```

```bash
# 5. JVM/Pekko: mailbox bloat & dispatcher starvation
jcmd <pid> GC.class_histogram | head -20
jcmd <pid> Thread.print | grep -A3 "default-dispatcher" \
  | grep -c "Thread.sleep\|socketRead\|park"
# Always set -XX:+ExitOnOutOfMemoryError in prod, and
# pekko.actor.serialize-messages = on in CI tests!
```

For actor tests, climb the five-layer pyramid: (1) synchronous `BehaviorTestKit` (no threads), (2) `TestProbe` with deadlines (never `Thread.sleep`), (3) stateful property tests (`proper_statem`), (4) partial-order model checking (`Concuerror`)—because catching a 1-in-`1/p` race by random retries needs `n ≈ 3/p` runs (30,000 runs at `p = 10⁻⁴`)—and (5) multi-node chaos/netsplit tests.

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

### Choosing the Right Concurrency Model

| Workload | Best Model | Key Mechanism | Why Not Others |
|---|---|---|---|
| Counter / hot field | Shared mem | `Mutex` / atomic | Channels 4–40× cost |
| Partitioned batch | Data parallel | SIMD / fork-join | Msg overhead dominates |
| In-proc pipeline | **CSP** | Bounded `chan` | Backpressure built-in |
| Stateful entities | **Actors** | Mailbox + sup | Failover + isolation |
| Cross-entity ACID | Database | SQL txns / Raft | Actors need sagas/2PC |
| Sub-µs matching | Ring buffer | Disruptor + pin | Mailbox jitter too high |

### Six Production Failure Modes & Triage

1. **Dispatcher starvation (the 276,000× p50 cliff):** Mixing 8 blocking (`sleep(50ms)` / JDBC) actors with 8 fast actors on one 4-thread dispatcher exploded the *unrelated* fast actors' p50 latency from **19 µs to 5,242 ms** (p99: 10.2 s). **Fix:** Bulkhead blocking I/O onto a dedicated fixed `thread-pool-executor` dispatcher (`throughput = 1`), or use JDK 24+ virtual threads (JEP 491 removed `synchronized` pinning).
2. **Silent OOM on unbounded mailboxes:** `dropped = 0` hides a linear ramp to death. **Fix:** Alert on mailbox-depth *derivative*, cap mailboxes or bridge via demand-driven streams (`mapAsync(parallelism)`), and set `-XX:+ExitOnOutOfMemoryError` so Kubernetes/systemd restarts wedged JVMs.
3. **The 6 goroutine leak patterns:** (a) unbuffered send after reader timed out → **buffer cap 1** or `select` + `ctx.Done()`; (b) `for range ch` never closed → creator closes; (c) `N` racers, 1 winner → **buffer cap `N`** (1,000 calls with 4 racers leaked 3,000 goroutines / 6.3 MiB); (d) `time.NewTicker` without `defer t.Stop()`; (e) `wg.Add(1)` inside `go func()`; (f) long-lived `select` missing `case <-ctx.Done()`.
4. **Go's blind deadlock detector:** `all goroutines are asleep` is a *global quiescence* check—any single `net.Listener` or `time.Sleep` disarms it permanently (catching only 2/21 real bugs). Rely on `testing/synctest`, `goleak`, and Go 1.27's GC-reachability `/debug/pprof/goroutineleak` instead.
5. **Hot celebrity keys & over-buffering:** One actor caps at one core (~7.5M trivial msg/s); shard the key, split read replicas, or use Conflict-Free Replicated Data Types (CRDTs). On channels, keep buffers L1-sized (`64–256`) and scale consumers instead of inflating `C` to 65,536.
6. **Stack traces vanish across mailboxes:** Thread-local tracing breaks at `tell()`. Carry trace/span context explicitly in the message envelope and make sampling decisions *before* fan-out.

---

## 6. 60-Second Cheat Sheet

- **Exact duality:** Actors name a **process** (async unbounded mailbox by default, supervision, location transparency); CSP names a **channel** (sync cap-0 rendezvous by default, backpressure, `select`, strictly in-process).
- **Actor ordering & math:** Strictly **per-sender FIFO** (zero global order, non-transitive causality). Under overload `λ > μ`, an unbounded queue grows at `(λ − μ)·t` and latency ramps at `((λ/μ) − 1)·t` until OOM; bounding the queue yields identical throughput at flat, observable latency.
- **Dispatcher & supervision rules:** Clear `scheduled` *before* checking `!mailbox.isEmpty()` to prevent lost wakeups; keep Akka/Pekko `throughput` near `5`; bulkhead blocking I/O off the default pool; drop poison messages to dead letters and jitter restart backoff.
- **Reentrancy across `await`:** Swift actors (default) and `[Reentrant]` Orleans grains release actor exclusivity at every `await`—re-check every state invariant after suspension.
- **Go `hchan` & R4:** Unbuffered sends do a direct stack-to-stack copy; Rule R4 (`k`-th recv happens-before `(k+C)`-th send) mathematically enforces `W ≤ C / λ`. Optimal throughput buffer is **64–256** (L1-resident), not 65,536.
- **`selectgo` & leak prevention:** Locks channels in sorted address order (deadlock-free) and polls in uniform random order; `default:` load shedding costs ~4.7 ns. Give every goroutine an exit condition, let the creator `defer close(ch)`, and use **cap `1`** (or `N` for racers) for abandoned results.
- **Live debugging & right-sizing:** Use Go 1.27 `/debug/pprof/goroutineleak` (GC reachability) + `testing/synctest`, Erlang `recon`/`system_monitor`, and `jcmd` thread/histogram dumps. Never use a channel or actor to guard a nanosecond counter—mutexes/atomics are 4–40× faster.

---

← [05. Lock-Free & Reclamation](05-lock-free-data-structures-and-reclamation.md) · [Index](../README.md) · Next: [07. Async/Await & Structured Concurrency →](07-async-await-event-loops-and-structured-concurrency.md)
