[← CS Frontiers Index](README.md) · Chapter 03 of 05

# 03. Virtual Actors: Microsoft Orleans & Ray

> **Thesis:** An actor is a partition key that can run code. **Virtual actors** (pioneered by Microsoft Orleans) move entity lifecycle, placement, and crash recovery into the runtime — turning distributed per-entity state into a local variable via virtual-memory-style residency — while **Ray** adapts stateful actors to GPU clusters using decentralized ownership and zero-copy shared memory.

## 1. The Engineering Problem

Standard stateless microservices place entity state in Redis or PostgreSQL. Every request fetches state over the network, mutates a local copy, and writes it back. When two requests for the same entity land on different replicas, concurrent read-modify-writes silently lose updates:

```text
  T1: GET cart:4711 -> {items: 2}
  T2: GET cart:4711 -> {items: 2}
  T1: add item      -> {items: 3}
  T2: remove item   -> {items: 1}
  T1: SET {items: 3}
  T2: SET {items: 1}  <- last write wins!
  Result: {items: 1}  (T1's write silently lost)
```

Every mainstream workaround patches the same missing primitive at a steep operational cost:

| Workaround | Mechanism | Hidden Cost |
|---|---|---|
| Optimistic locking | Version/ETag retry | Retry storms on hot keys |
| Distributed lock | Redis lease (`SETNX`) | Expiry mid-work; fencing needed |
| Serializable DB | Row locks in RDBMS | DB contention + deadlocks |
| Kafka partition | Route key to 1 lane | Fixed shards; no RPC reply |

Adding a cache cannot fix this: a cache separates the *copy* from its *mutator*, creating invalidation bugs and race windows. Co-locating state with a single writer eliminates both — the same **single-writer principle** that lets LMAX Disruptor avoid cache coherence ping-pong ([HFT Ch 06](../hft-low-latency/06-low-latency-java-aeron-chronicle-disruptor.md)).

Carl Hewitt's 1973 **Actor Model** solved concurrency at the entity level: an actor owns private state and processes messages from its mailbox one at a time. In response to a message, it can only send finite async messages, spawn actors, or update its state for the next turn:

```text
   async messages (processed one turn at a time)
  ───────────────►┌─────────────────────────────┐
   mailbox:[m3,m2]│  actor "cart-4711"          │
                  │  state: {items: [...]}      │
                  │  behavior: your code        │
                  └──────────────┬──────────────┘
                                 │ may: send, spawn,
                                 ▼ or mutate own state
                           other actors
```

Because actors interact strictly via asynchronous messages, location is an implementation detail — the same program runs whether two actors share a process or sit across a datacenter. **Erlang** and its Open Telecom Platform (OTP) proved this on the Bogdan's Erlang Abstract Machine (BEAM) virtual machine: tiny ~KB processes with private heaps (no global GC pauses) and **"let it crash"** supervision trees powered WhatsApp (~2M TCP connections/node) and Discord's Elixir sessions.

Yet classic actors (Erlang, classic Akka) still leave four brutal distributed-systems burdens on developers:
1. **Lifecycle:** You must explicitly spawn, track, and shut down every entity.
2. **Placement:** You decide which cluster node hosts which actor.
3. **Discovery:** Callers need a registry or router to find actors.
4. **Cross-node recovery:** Supervision restarts crashed actors on the *same* node; handling full machine death is your job.

## 2. The Mental Model in One Picture

Around 2010, Microsoft Research's **Orleans** team asked: what if actors worked like **virtual memory**? Every entity `(type, key)` *logically always exists*. You never create or destroy it — calling a non-resident entity triggers a compute "page fault" (**activation**), idle entities are evicted (**deactivation**), and node crash recovery runs the exact same code path as cold start:

```text
         caller: cart-4711.AddItem("sku-42", 2)
                           │
         location-transparent RPC (caller never
         picks a host or creates the entity)
                           ▼
  ┌────────────────────────────────────────────────────┐
  │                 CLUSTER OF SILOS                   │
  │                                                    │
  │  ┌─ Silo A ──────────┐   ┌─ Silo B ─────────────┐  │
  │  │ cart-107      [ ] │   │ cart-4711  [*] <─────┼──┤
  │  │ user-9        [ ] │   │ device-77  [ ]       │  │
  │  │ agent-52      [ ] │   │ session-3a [ ]       │  │
  │  └───────────────────┘   └──────────────────────┘  │
  │                                                    │
  │  Grain Directory (DHT): cart-4711 -> Silo B        │
  └────────────────────────────────────────────────────┘
    [*] Active turn   [ ] Idle resident activations
    cart-9999 is NOT in RAM — calling it faults it in
    on demand, loads state, and evicts it when idle.
```

Each actor turn is a short, I/O-punctuated unit of work multiplexed over green threads or async runtimes ([Concurrency Ch 08](../concurrency-and-parallelism/02-lock-free-and-models/08-green-threads-virtual-threads-and-work-stealing.md)), letting one node host hundreds of thousands of isolated state machines without dedicating OS threads.

## 3. How It Actually Works

### 3.1 Virtual Actors (Microsoft Orleans): Grains, Silos & Turns

In Orleans, a virtual actor is a **grain**, a host node is a **silo**, and silos form a **cluster**. Calling `GetGrain<ICartGrain>("cart-4711")` returns a local proxy with zero network I/O; routing happens on the first Remote Procedure Call (RPC):

```text
  caller -> GetGrain("cart-4711").AddItem(...)
                     │
                     ▼
          Local Silo Directory Cache
           ├── HIT  -> forward RPC to target silo
           └── MISS -> Placement (ResourceOptimized)
                        │
                        ▼
             Target Silo: Activate Grain
             construct -> OnActivateAsync()
             -> load state -> register in DHT
                     │
                     ▼
          Single-Threaded Turn Queue (FIFO)
          [m3] [m2] -> run m1 -> await -> reply
                     │
         idle > ~15 min collection age
                     ▼
          OnDeactivateAsync() -> evict from RAM
          (identity + durable state survive)
```

Five core mechanisms power this lifecycle:

- **Cluster Membership:** Instead of embedding Raft/Paxos ([Ch 01](01-modern-consensus-calvin-and-flexible-paxos.md)), Orleans outsources membership truth to an external store supporting Compare-And-Swap (CAS) — Azure Table, SQL, ZooKeeper, or Redis — paired with peer-to-peer failure probing (modern Orleans detects dead silos in ~90 s worst case, down from ~10 min).
- **Distributed Grain Directory:** A consistent-hash Distributed Hash Table (DHT) partitioned across silos maps grain IDs to active addresses, heavily cached on every silo. Stronger consistency is available via an in-memory strong directory or a Redis-backed directory.
- **Pluggable Placement & Rebalancing:** Placement policy is configured per grain type, supplemented by background **activation rebalancing** (fixing skew) and **memory-based shedding** (evicting idle grains under RAM pressure):

| Placement Policy | Target Silo | Best Used When |
|---|---|---|
| `ResourceOptimized` | Least CPU+RAM load | General default |
| `PreferLocal` | Calling silo | Chatty caller/grain |
| `HashBased` | Deterministic hash | Skip directory lookup |
| `ActivationCount` | Fewest activations | Uniform small grains |
| `StatelessWorker` | Many local copies | Stateless fan-out |

- **Turn-Based Execution & Reentrancy:** Turns run cooperatively on the .NET thread pool; `await` frees the OS thread while holding the grain's logical lock so zero mutexes are needed inside user code. Because grains are **non-reentrant** by default, cyclic calls (`A → B → A`) deadlock until timeout. Developers explicitly opt into `[Reentrant]`, `[AlwaysInterleave]`, or `[MayInterleave]` only when state invariants remain valid across `await` suspension points.
- **Persistence, Reminders, Streams & Transactions:** Grains declare `IPersistentState<T>` facets (backed by Cosmos DB, SQL, DynamoDB, Redis, SQLite, or Firestore). Volatile **Timers** die on deactivation; persistent **Reminders** (minimum ~1-minute period) survive eviction and re-activate the grain to fire (e.g., 24-hour cart nudges). **Virtual Streams** multiplex pub/sub over Event Hubs or Kinesis, **Distributed ACID Transactions** coordinate serializable multi-grain updates without a central coordinator, and **Durable Jobs** journal long-running workflow steps in JSON Lines (JSONL).

### 3.2 Split-Brain Duplicate Activation & Fencing

Orleans guarantees **at-most-once activation in the steady state**, not absolute global exclusivity. During membership churn or a network partition, two silos can briefly host duplicate activations of `cart-4711`:

```text
       ======== NETWORK PARTITION ========
   Silo A (stale)             Silo B (new owner)
   holds cart-4711 (ETag v1)  activates cart-4711 (v1)
         │                          │
         │                    WriteState(v1 -> v2) OK!
   WriteState(v1 -> v2')            │
         │                          ▼
         ▼                    Storage now at ETag v2
   InconsistentStateException!
   (v1 != v2 -> abort & deactivate Silo A copy)
```

Orleans resolves this with two layers rather than paying consensus latency on every turn:
1. **Eventual directory convergence:** Once membership heals, the grain directory detects duplicate registrations and orders the stale activation to deactivate.
2. **Entity Tag (ETag) / fencing protection:** Every `WriteStateAsync()` sends the version ETag loaded at activation. Silo B advances storage `v1 → v2`; Silo A's stale write fails CAS with `InconsistentStateException`, aborting the turn so durable state is never corrupted. (Protocols like this are prime targets for TLA+ model checking; see [Ch 04](04-formal-verification-and-tla-plus.md).)

### 3.3 Worked Sizing Math: Per-User Actor Tier

Assume an e-commerce platform with `20,000,000` users where `3%` are active in any 20-minute window, `2 KB` cart state, and `3 KB` runtime activation overhead (`5 KB` total/grain):

```text
Active set:  N_active = 20,000,000 × 0.03 = 600,000
Total heap:  M = 600,000 × 5 KB = 3 GB (500 MB × 6)
Turn cap:    X_max = 1 ÷ 0.002 s = 500 calls/s/grain
Queueing:    L = λ × W = 100 × 0.002 s = 0.2 queued
Aggregate:   600,000 × 0.1 calls/s ≈ 60,000 calls/s
```

Virtual residency delivers the entire economic payoff: memory scales with the **active working set** (`3 GB` total across 6 modest silos), not the 20M total user population. With a `2 ms` async storage write, one cart sustains `500 writes/s` (500× a human shopper's peak), and by **Little's Law** (`L = λ × W`), even a pathological `100 calls/s` cart averages `0.2` queued requests while `Get()` reads serve from RAM with zero database I/O. However, `X_max` exposes the hard limit: a global counter needing `50,000 writes/s` cannot live in one actor.

### 3.4 Ray: Tasks, Actors, Ownership & Plasma

**Ray** (UC Berkeley RISELab, OSDI 2018; commercialized by Anyscale) approaches actors from distributed Python and Artificial Intelligence (AI) compute. It provides stateless **Tasks** (`@ray.remote` functions) and stateful **Actors** (`@ray.remote` classes running in dedicated OS worker processes with first-class fractional/whole GPU scheduling like `num_gpus=0.25`). Both return **ObjectRefs** (futures into a distributed object store).

Crucially, **Ray actors are deliberately NOT virtual**: each actor is a heavyweight OS process pinning expensive GPU weights, so lazy activation and idle eviction would destroy model-loading latency:

| Property | Orleans Grain | Ray Actor |
|---|---|---|
| Existence | Virtual (always) | Explicit create/kill |
| Footprint | Object (~KB) | OS process (~MB+) |
| Scale | Millions / cluster | Thousands / cluster |
| Crash state | Reloaded from DB | Lost unless saved |
| Restart | Auto on next call | Opt-in (`max_restarts`) |

Ray provides explicit durability levers (`max_restarts`, `max_task_retries`, `lifetime="detached"` so actors outlive their driver, and `get_if_exists=True` for idempotent lookup), but state checkpointing remains your responsibility. Rule of thumb: **Orleans virtualizes because its entities are cheap and numerous; Ray does not because its entities are expensive and few.**

```text
  Driver / Owner Worker (owns ObjectRef metadata + DAG)
    │ tracks location, refcounts, lineage recovery
    │
    ├──── gRPC (off critical path) ────┐
    ▼                                  ▼
  ┌─ Head: GCS ────────────┐  ┌─ Worker Node ──────────┐
  │ Cluster membership     │  │ Raylet:                │
  │ Actor registry         │  │  • Local scheduler     │
  │ Autoscaler             │  │  • Plasma Store (mmap) │
  │ Embedded RocksDB       │  │    Arrow 0-copy / spill│
  └────────────────────────┘  │ Workers: Tasks/Actors  │
                              │  (pinned CPU / GPUs)   │
                              └────────────────────────┘
```

Three architectural choices let Ray scale to hundreds of thousands of cores without a central bottleneck:
- **Global Control Service (GCS):** Runs on the head node for cluster metadata, actor registry, and autoscaling (persisted to embedded RocksDB, removing the legacy external-Redis dependency). Importantly, GCS stays *off* the critical task-scheduling path.
- **Ownership-Based Decentralized Scheduling:** Whichever worker creates an `ObjectRef` becomes its **owner**. The owner negotiates leases directly with Raylets, tracks object locations and distributed reference counts, and stores the task Directed Acyclic Graph (DAG) **lineage**. If a worker node dies and loses an intermediate object, the owner automatically re-executes the minimal lineage tasks to reconstruct it — with zero central scheduler contention.
- **Plasma Zero-Copy Shared-Memory Store:** Each **Raylet** runs a local **Plasma** object store backed by memory-mapped (`mmap` over `/dev/shm`) immutable buffers in **Apache Arrow** columnar layout. Calling `ray.put()` writes tensors once into Plasma; workers on the same host attach via POSIX shared-memory file descriptors (`O(1)` pointer mapping) with **zero serialization copies**. Cross-node transfers stream peer-to-peer between Raylets; under RAM pressure, Raylet transparently **spills objects to local SSD** and faults them back on read.

### 3.5 Sibling Runtimes, Workflows & The Kafka Mirror

The virtual actor pattern now spans every major runtime ecosystem:

| Runtime | Model & Scale | Language | State Story |
|---|---|---|---|
| **Orleans** | Virtual (M, ~KB) | .NET | Managed + ETag CAS |
| **Ray** | Explicit (K, ~MB) | Python | DIY checkpoints |
| **Akka / Pekko** | Sharded (M, ~KB) | JVM | Event sourcing WAL |
| **Dapr Actors** | Virtual sidecar | Polyglot | Txn state store |

- **Akka & Apache Pekko:** Akka brought Erlang actors to the Java Virtual Machine (JVM) (~2.5M actors/GB heap) and added virtual-actor semantics via **Cluster Sharding**, idle **passivation**, and **event sourcing** (journal + snapshots = write-ahead log). After Lightbend's 2022 Business Source License (BSL) relicense, the community forked Akka 2.6 into **Apache Pekko** (`org.apache.pekko`), while Akka pivoted into an agentic platform with Model Context Protocol (MCP) tool integration.
- **Dapr Actors & Cloudflare Durable Objects:** **Dapr** (Cloud Native Computing Foundation graduated) packages Orleans semantics in a `daprd` sidecar so any JVM, Go, or Python pod gets virtual actors via HTTP/gRPC without framework lock-in:

```text
  ┌─ Pod A ───────────────┐   ┌─ Pod B ───────────────┐
  │ App (Java) <-> daprd  │   │ App (Go)  <-> daprd   │
  └───────────┬───────────┘   └───────────┬───────────┘
              │ consistent-hash table     │
              ▼   disseminated via gRPC   ▼
  ┌───────────────────────────────────────────────────┐
  │ Placement Service + Transactional Actor State DB  │
  └───────────────────────────────────────────────────┘
```

  Production Dapr clusters expose the real operational edge cases of sidecar virtual actors: placement-service mass-disconnect storms, stalled-workflow recovery, and orphaned reminders. At the edge, **Cloudflare Durable Objects** implement the same model inside V8 isolates, pairing each single-threaded object with embedded SQLite storage.
- **Temporal Workflows vs Virtual Actors:** **Temporal** excels at deterministic, event-sourced long-running **workflows** (retries, timers, multi-service sagas replayed from history), whereas virtual actors optimize for **hot in-memory entity state** serving low-latency RPC turns. Modern stacks increasingly blend them (Dapr Workflows on actors; Orleans Durable Jobs).
- **The Kafka Mirror:** Key-partitioned Kafka is a coarse-grained actor — one consumer lane per partition — but leaves two structural gaps:

```text
  Kafka Partition-by-Key      Virtual Actors
  key -> hash -> 1 of N       key -> own actor
  ┌─────────────────────┐     ┌───────────────────────┐
  │ p17: many keys share│     │ cart-4711 (isolated)  │
  │ one lane (HOL block)│     │ cart-9313 (isolated)  │
  └─────────────────────┘     └───────────────────────┘
  • Fixed partitions          • Dynamic placement
  • Async log replay          • Sync/async RPC replies
```

Kafka shines for durable replay, audit, and multi-consumer fan-out; actors shine for isolated per-entity state and synchronous replies. Mature systems use Kafka as the durable event spine and actors as the stateful compute tier.

## 4. In Production & Live Inspection

**Where these run at scale:**
- **Microsoft Orleans:** Shipped Halo 4's presence and stats at launch (2012) and now powers Azure **PlayFab** (billions of player accounts), Xbox, Skype, Gears of War, and Microsoft AutoGen's distributed .NET agent runtime.
- **Ray:** Underpins OpenAI's large-scale model training, Ant Group's massive CPU clusters (hundreds of thousands of cores), and ML platforms at Uber, Spotify, Pinterest, and Shopify. In modern AI infrastructure, Ray actors orchestrate Reinforcement Learning from Human Feedback (RLHF) post-training loops (**verl**, **OpenRLHF** — placing rollout, reward, and trainer actor groups across GPUs), multi-node **vLLM** serving via **Ray Serve** (with KV-cache prefix-aware routing), distributed analytical preprocessing (**Ray Data** and **DuckDB-on-Ray**), and **gVisor**-sandboxed execution for untrusted AI-agent tools.
- **The AI-Agent Convergence:** Every LLM agent session requires stable identity, serialized memory turns, cheap idle persistence, and crash supervision — why Cloudflare Agents SDK (Durable Objects), Dapr Agents, Akka, AutoGen (Orleans), and Ray all converged on actors.

**Minimal Orleans Grain (C#):**
```csharp
public sealed class CartGrain(
  [PersistentState("cart", "store")]
  IPersistentState<CartState> cart)
  : Grain, ICartGrain {
  public async Task AddItem(string sku, int qty) {
    cart.State.Items[sku] =
      cart.State.Items.GetValueOrDefault(sku) + qty;
    await cart.WriteStateAsync(); // ETag CAS check
  }
}
// Caller anywhere:
var g = grains.GetGrain<ICartGrain>("cart-4711");
await g.AddItem("sku-42", 2);
```

**Minimal Ray Task + Stateful GPU Actor (Python):**
```python
import ray

@ray.remote
def clean(shard): return shard.dropna()

@ray.remote(num_gpus=0.25, max_restarts=3)
class AgentSession:
  def __init__(self, uid): self.hist = []
  def chat(self, msg):
    self.hist.append(msg)
    return run_llm(self.hist)

s = AgentSession.options(
  name="u-4711", lifetime="detached",
  get_if_exists=True).remote("u-4711")
reply = ray.get(s.chat.remote("hello"))
```

**Live Production Inspection Commands:**
```bash
# Ray: cluster GPUs, actors, Plasma RAM & spill stats
ray status
ray list actors --detail
ray memory --stats-only
ray summary tasks

# Orleans: live grain activations, queues & ETag errors
dotnet-counters monitor --name MySilo \
  --counters Microsoft.Orleans
# Watch: orleans-activations, directory cache hits,
# turn queue depth, storage ETag conflicts, plus the
# built-in Orleans 10 real-time web dashboard
```

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

Choose actors when the **entity** is the natural unit of consistency; avoid them when queries span millions of records:

| Workload Shape | Best Fit | Why |
|---|---|---|
| Cart, wallet, digital twin | Virtual actors | Serialized state + RPC |
| Per-entity nudges/expiries | Actor reminders | No external cron DB |
| LLM RLHF / GPU serving | Ray actors | Fractional GPU + Plasma |
| Cross-entity analytics | OLAP ([Ch 02](02-vectorized-query-engines-and-morsel-execution.md)) | Scanning 1M grains fails |
| Stateless CRUD / audit log | Services / Kafka | Avoid cluster coupling |
| Offline concurrent edits | Conflict-Free Replicated Data Types (CRDTs) | Merge without single lock |

**Five Production Failure Modes & Triage:**

1. **Hot Single-Actor Bottleneck:** Serialized turns cap throughput at `1 ÷ W_turn` (e.g., 500/s). A celebrity feed or global counter melts its mailbox. *Triage:* Shard into striped sub-actors (`counter-0..63`) and aggregate asynchronously, or move to stateless workers + atomic store.
2. **Distributed Reentrancy Deadlocks:** Non-reentrant `Grain A → Grain B → Grain A` hangs until call timeout (default 30 s). *Triage:* Enforce acyclic call hierarchies, break loops with async streams/events, or carefully opt into `[MayInterleave]` only for read-only/safe methods.
3. **Split-Brain & Stale Writes:** Membership churn briefly creates duplicate activations. *Triage:* Always guard durable mutations with ETags or monotonic fencing tokens; never trust un-fenced in-memory state for financial transfers.
4. **Fat Entities & Serialization Overhead:** Storing 500 MB inside a grain wrecks activation latency and eviction economics; passing giant Python objects by value between Ray actors burns CPU pickling. *Triage:* Keep grains small (KB–low MB), call `ray.put()` so workers share `ObjectRef`s via zero-copy Plasma `mmap`, and project read views to a query DB.
5. **Ray Owner Crashes & Disk Spilling:** If an `ObjectRef` owner dies, dependent tasks fail with `OwnerDiedError`; undersized `/dev/shm` triggers aggressive Plasma spill-to-SSD thrashing. *Triage:* Keep orchestrator owners thin, checkpoint long lineages, and watch `ray memory --stats-only` for spill rates.

## 6. 60-Second Cheat Sheet

- **Core primitive:** An actor pairs private entity state with a serialized mailbox — turning distributed read-modify-write races into lock-free single-threaded code.
- **Virtual actor leap (Orleans):** Entities logically always exist; the runtime activates on first call, evicts on idle, and recovers crashes via the same cold-start path.
- **Orleans internals:** CAS-backed membership table, DHT grain directory, `ResourceOptimized` placement, cooperative non-reentrant turns, volatile timers vs persistent reminders.
- **Split-brain safety:** Single-activation is steady-state only; directory convergence kills duplicates while ETag/fencing CAS blocks stale storage overwrites.
- **Ray's different trade:** Explicit OS-process actors for heavyweight GPU/ML workloads, decentralized **ownership** (local lineage recovery, GCS off the critical path), and **Plasma** zero-copy Apache Arrow shared memory (`mmap`) with SSD spilling.
- **Ecosystem convergence:** Akka/Pekko (JVM sharding + event sourcing), Dapr (polyglot sidecar), Cloudflare Durable Objects (edge V8 + SQLite), and Ray now all anchor stateful AI-agent runtimes.
- **Know the limits:** Never use one actor for hot global counters or cross-entity scans; pair Kafka (durable log) + Actors (entity state) + OLAP (analytics).

**Previous:** [02. Vectorized Query Engines & Morsel-Driven Execution](02-vectorized-query-engines-and-morsel-execution.md) | **Index:** [CS Frontiers](README.md) | **Next:** [04. Formal Verification: TLA+, Apalache & Quint](04-formal-verification-and-tla-plus.md)
