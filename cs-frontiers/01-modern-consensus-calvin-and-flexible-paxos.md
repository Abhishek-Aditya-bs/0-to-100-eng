[← CS Frontiers Index](README.md) · Chapter 01 of 05

# 01. Modern Consensus: Calvin, Flexible Paxos & Beyond

> **Paxos and Raft taught a generation that consensus requires a single leader and majority quorums. Modern consensus proves it needs neither: safety demands only intersecting quorums (`Q1 ∩ Q2 ≠ ∅`), and deterministic databases eliminate Two-Phase Commit (2PC) entirely by agreeing on transaction inputs *before* execution.**

---

## 1. The Engineering Problem

Every distributed database, message broker, and control plane needs a replicated log that survives machine crashes without split brain. Classic consensus protocols — **Paxos** (Lamport, 1998) and **Raft** (Ongaro & Ousterhout, 2014) — solve this under the **crash-stop** failure model (nodes halt cleanly rather than lying, unlike Byzantine Fault Tolerance (BFT), which needs `3F + 1` replicas to survive `F` malicious nodes).

Replication alone (Postgres streaming, Redis replicas, MySQL semisync) is **not** consensus: the primary acknowledges writes unilaterally and needs an external arbiter like etcd/Patroni for failover. True consensus makes the commit point itself a quorum decision, providing **linearizability** (every read sees the latest completed write) on a single log and enabling **strict serializability** (serializable transactions ordered consistently with real time) across shards.

Two theoretical boundaries frame every protocol in this chapter:
- **FLP impossibility (Fischer, Lynch & Paterson, 1985):** No deterministic protocol guarantees termination in a fully asynchronous network if even one node can crash. Real systems keep *safety* unconditional and buy probabilistic *liveness* via randomized election timeouts.
- **The quorum-intersection invariant:** Split brain is impossible whenever every leader-election quorum shares at least one witness with every write quorum: `Q_election ∩ Q_write ≠ ∅`.

Classic Paxos and Raft satisfy intersection by setting both quorums to a majority (`⌊N/2⌋ + 1`). Every steady-state Raft write pays this exact path:

```text
 client ──write──→ LEADER (append local WAL + fsync)
                     │ AppendEntries RPC → followers
                     ↓
              ┌──────┴──────┐
          FOLLOWER      FOLLOWER  (append + fsync, ack)
              └──────┬──────┘
                     ↓
                  LEADER  (quorum acked → COMMITTED,
                     │     apply to state machine)
                     ↓
                  client  (followers apply on next hb)
```

Because "committed" requires durable disk flushes (`fsync`) across a majority before replying — and followers learn the commit index one heartbeat (`hb`) later — classic consensus charges four steep taxes across a Wide-Area Network (WAN):
1. **Cross-region commit tax:** A majority of 5 nodes across 3 regions always leaves the leader's region; commit latency floors at the median replica's Round-Trip Time (RTT), and adding replicas for read scale makes writes *slower*.
2. **Leader bottleneck:** One node's CPU and Network Interface Card (NIC) serialize all writes, and every remote client pays an extra RTT to reach it.
3. **2PC lock-hold explosion:** Consensus orders writes *per shard*. Cross-shard transactions layer **Two-Phase Commit (2PC)** on top, holding row locks across multi-RTT prepare/commit conversations and risking blocking windows if the coordinator crashes.
4. **Subtle recovery & membership edges:** In Raft's famous *Figure 8* scenario, a new leader may **not** commit an entry from an earlier term merely by counting replicas; it must commit a same-term entry first (production leaders append a no-op upon election). Naive config flips can elect two leaders from disjoint majorities.

Modern consensus attacks this bill along three independent axes.

---

## 2. The Mental Model in One Picture

Consensus is not a single algorithm; it is a design space controlled by three dials: **who must ack a write**, **who coordinates**, and **when agreement happens relative to execution**.

```text
           THE MAJORITY + LEADER TAX
     client → leader → ⌊N/2⌋+1 acks → reply
                       │
     ┌─────────────────┼─────────────────┐
     ↓                 ↓                 ↓
 DIAL 1: QUORUM    DIAL 2: LEADER    DIAL 3: TIMING
 Shrink write Q2   Remove leader     Agree BEFORE exec
 (Q1 ∩ Q2 ≠ ∅)     (dep graph / TS)  (batch input log)
     │                 │                 │
     ↓                 ↓                 ↓
 Flexible Paxos    EPaxos / Accord   Calvin / DSQL
 FlexiRaft,        (1-RTT no-conf,   (zero 2PC, replay
 witnesses, grids  2-RTT conflict)   on crash, no ORM)
```

Because the Paxos and Raft literatures describe the same two-phase machinery with different names, pin this translation table before going deeper:

| Paxos Term | Raft Term | Role in Protocol |
|---|---|---|
| Proposer / leader | Candidate / leader | Drives agreement |
| Acceptor | Voter | Acks count toward quorum |
| Ballot number | Term | Monotonic fencing epoch |
| Phase 1 (prepare) | Leader election | Rare authority claim (`Q1`) |
| Phase 2 (accept) | `AppendEntries` | Hot write path (`Q2`) |
| Learner | Follower / learner | Replicates without voting |

Raft and Paxos differ in two practical ways: Raft enforces an *election restriction* (only a node with an up-to-date log can win a vote), whereas Paxos lets any proposer win Phase 1 and *adopt* the highest accepted value; and Raft specifies full log matching, snapshots, and membership change out of the box.

---

## 3. How It Actually Works

### 3.1 Flexible Paxos: Breaking the Majority Myth (`Q1 + Q2 > N`)

Heidi Howard, Dahlia Malkhi, and Alexander Spiegelman (*Flexible Paxos*, 2016) re-read Lamport's safety proof and exposed a 25-year false assumption: **two Phase-2 write quorums never need to intersect each other.** Concurrent writes within a ballot are already serialized by the single ballot leader. Safety requires only that every Phase-1 election quorum intersect every Phase-2 write quorum:

`∀ Q1, Q2 : Q1 ∩ Q2 ≠ ∅`   →   for counting quorums: `|Q1| + |Q2| > N`

**Proof sketch:** Suppose value `v` commits in ballot `n` on write quorum `Q2`. Can a different value commit in ballot `n + 1`? No — before proposing, the `n + 1` leader must complete Phase 1 across some `Q1`. Because `Q1 ∩ Q2 ≠ ∅`, at least one acceptor in `Q1` saw `v` and returns it, forcing the new leader to re-propose `v`. At no point is `Q2 ∩ Q2' ≠ ∅` required.

Because leader elections happen a few times a year while writes happen millions of times per second, Flexible Paxos lets you tax rare elections (`Q1`) to subsidize hot commits (`Q2`).

| `Q1` (Elect) | `Q2` (Commit) | Write Faults (`N−Q2`) | Elect Faults (`N−Q1`) |
|---|---|---|---|
| 3 | 3 | 2 down | 2 down (classic Raft) |
| 4 | 2 | 3 down (leader alive) | 1 down |
| 5 | 1 | 4 down (leader alive) | 0 down (fragile!) |

**Worked geo-distributed example (`N = 5`):** Place 2 nodes in Virginia (`L`, `F1`, ~0.5 ms local RTT), 2 in Ohio (`F2`, `F3`, ~12 ms from `L`), and 1 in Oregon (`F4`, ~65 ms from `L`).

```text
 5 nodes: Virginia(L,F1), Ohio(F2,F3), Oregon(F4)
 Local RTT ≈ 0.5ms │ VA↔OH ≈ 12ms │ VA↔OR ≈ 65ms

 Classic Raft (Q1=3, Q2=3):
   L + F1 (0.5ms) + F2 (12ms) → commit ≈ 12ms

 Flexible Paxos (Q1=4, Q2=2):  4 + 2 = 6 > 5
   L + F1 (0.5ms)             → commit ≈ 0.5ms (24×)

 Crash test: e42 committed on {L, F1}, then L dies.
   Survivors: {F1, F2, F3, F4}. Any Q1 of 4 MUST
   include F1 → new leader adopts e42. Zero data loss.
```

The honest bill: `(4, 2)` slashes commit latency by **24×** and raises write-path tolerance to `f_write = 5 − 2 = 3`, but shrinks election tolerance to `f_election = 5 − 4 = 1`. Losing the entire Virginia region (2 nodes including `L`) stalls elections until a node returns or an operator reconfigures.

**Grid quorums (intersection without counting):** Counting `|Q1| + |Q2| > N` is sufficient, not necessary. Geometry achieves intersection with *both* quorums smaller than a majority:

```text
   3×3 Grid (N = 9):  3 + 3 = 6 ≤ 9, yet Q1 ∩ Q2 ≠ ∅
         c1  c2  c3
    r1 │ A   B   C │   Q1 = any full ROW    (3 nodes)
    r2 │ D   E   F │   Q2 = any full COLUMN (3 nodes)
    r3 │ G   H   I │   Every row meets every column!
```

Grid quorums buy smaller quorums with *shaped* fault tolerance: killing one node per column (3 nodes) halts commits even with 6 healthy nodes. Align columns with failure domains (e.g., racks or Availability Zones (AZs)) so a rack loss hits at most one node per row rather than wiping a full quorum.

**Critical distinction — not Dynamo `R + W > N`:** Cassandra/DynamoDB tunable quorums lack ballots and leader serialization. Concurrent writes still conflict and rely on Last-Write-Wins (LWW) timestamps or vector clocks plus background anti-entropy repair. Consensus systems never diverge in the first place. (Similarly, Kafka's `acks=all` + `min.insync.replicas=2` on 3 replicas exposes the same write-quorum dial via its In-Sync Replica (ISR) set, without Paxos ballots.)

### 3.2 Calvin & Deterministic Databases: Delete 2PC

Alexander Thomson and Daniel Abadi (*Calvin*, SIGMOD 2012) reframed distributed Online Transaction Processing (OLTP): replicas diverge *only* because of nondeterminism — thread scheduling, lock-manager arrival races, deadlock victim selection, wall clocks / random UUIDs / map iteration order, and mid-transaction crashes.

Remove all five: agree once, in batches, on the **input sequence** of transactions, then execute deterministically everywhere. Because every replica runs the same inputs in the same lock order, cross-shard transactions need **zero 2PC prepare/commit votes**.

```text
 clients → [ SEQUENCER ]  10ms epoch batch + Paxos/Raft
                 │        (ONLY consensus; empty epochs
                 │         replicated as watermarks)
       deterministic merge → GLOBAL INPUT LOG
                 │
        ┌────────┴────────┐
        ↓                 ↓
  [ SCHEDULER P1 ]  [ SCHEDULER P2 ]  1-thread lock mgr
  lock in log order lock in log order (zero race/deadlk)
        ↓                 ↓
  [ STORAGE P1 ] ──read──→ [ STORAGE P2 ]  no 2PC vote!
```

1. **Sequencing layer:** Sequencers batch client transactions into ~10 ms epochs, replicate each batch via Paxos/Raft (amortizing one consensus round across thousands of transactions), and deterministically round-robin merge all sequencers' batches. Even empty epochs must be replicated so executors distinguish "empty" from "delayed" — the exact **watermark** problem from stream processing.
2. **Deterministic scheduler:** A single-threaded lock manager per partition grants locks strictly in log order (eliminating lock races and nondeterministic deadlocks), while worker threads still execute non-conflicting transactions in parallel.
3. **Coordination-free execution & replay recovery:** Once logged, a transaction is already committed. Participants broadcast needed read values directly (one-way, no vote) and apply writes. If a node crashes mid-transaction, it loads its latest checkpoint and deterministically replays the log — no "in-doubt" 2PC coordinator state exists.

```text
 Epoch 47 log: [T1(A→C:30), T2(read A), T3(C−10)]
 Init: P1 has A=100, P2 has C=50.
  1. P1 locks A: T1 then T2.  P2 locks C: T1 then T3.
  2. T1 on P1 sends "A=100" → P2 (1-way msg, NO 2PC).
  3. P1 writes A=70; P2 writes C=80; release locks.
  4. T2 reads A=70; T3 writes C=70.
  5. Replicas replay identical log → A=70, C=70 always.
```

Calvin demonstrated **~500,000 TPC-C New Order txns/s** (the standard OLTP benchmark) on 100 EC2 nodes, reshuffling latency: it pays a fixed ~5 ms epoch wait + ~1 ms batch replication up front, then **0 ms** at commit, whereas Spanner-style 2PC starts immediately but holds locks across multi-RTT commit rounds.

**The two strict caveats:**
- **Pre-declared read/write sets:** Lock-in-log-order requires knowing touched keys before sequencing. Data-dependent predicates (`WHERE balance < 50`) use **Optimistic Lock Location Prediction (OLLP)**: run a non-transactional reconnaissance read, submit the predicted keys, re-check at execution, and deterministically abort/retry if reality changed.
- **No interactive transactions:** Java Database Connectivity (JDBC) / Object-Relational Mapper (ORM) sessions (`BEGIN`, query, application logic, write, `COMMIT`) cannot be sequenced as one upfront unit.

**Calvin vs Spanner & modern descendants:** Google Spanner buys unrestricted interactive SQL using TrueTime (GPS + atomic clocks) plus 2PC over per-shard Paxos (CockroachDB and YugabyteDB substitute Hybrid Logical Clocks (HLCs)). Modern deterministic systems relax Calvin's strictness in three ways:
- **FaunaDB (2016–2025):** Reads skipped the log entirely (served from local snapshots); read-write transactions executed speculatively and submitted *(effects + read set)* to the global log, deterministically aborting at apply if stale. Fauna wound down its hosted service in mid-2025 due to proprietary-query-language friction and cloud-incumbent gravity — proving strict serializability without clocks worked in production, even though wire protocol beats consensus as a moat.
- **Aria & SLOG/Detock:** **Aria** removes pre-declared read/write sets by executing a batch optimistically against a snapshot, then deterministically validating and committing in batch order. **SLOG** and **Detock** assign data a home region so single-home transactions order locally and only multi-home transactions pay global sequencing.
- **Amazon Aurora DSQL (Generally Available (GA) May 2025):** Executes PostgreSQL transactions optimistically against a Multi-Version Concurrency Control (MVCC) snapshot; at `COMMIT`, an adjudicator validates conflicts, appends accepted writes to a durable distributed journal, and storage nodes apply deterministically — "pay the WAN once, at commit."

### 3.3 Leaderless & Multi-Leader Consensus: EPaxos, Mencius & Accord

To eliminate the single-leader WAN hop and hotspot, **Egalitarian Paxos (EPaxos)** (Moraru et al., SOSP 2013) lets *any* replica act as command leader for a command and agrees only on **dependencies** among conflicting keys instead of a global total order.

```text
 client → any replica R (command leader for THIS cmd)
   R: PreAccept(cmd, local deps) → fast quorum
   ├─ all replies match deps → COMMIT in 1 RTT (fast)
   └─ replies disagree       → merge union, run Paxos
                               Accept → 2 RTTs (slow)

 Trace (N=3: A,B,C; fast Q=2; hot key x):
  t1 A PreAccepts γ1(x=1, deps={}) → B replies {}
     → γ1 COMMITTED (1 RTT)
  t2 C PreAccepts γ2(x=2, deps={}) → B replies {γ1}
     → mismatch! C runs Accept(γ2, {γ1}) → 2 RTTs
  Exec graph: γ1 ← γ2 → all replicas run γ1 then γ2.
```

**Why the fast quorum is oversized:** For `N = 2F + 1`, EPaxos requires a fast quorum of `F + ⌊(F + 1)/2⌋` (2 for `N = 3`, 3 for `N = 5`, **5** for `N = 7`). If a command leader dies right after a 1-RTT fast commit, recovery must deduce that decision from *any* survivor majority. For `N = 7, F = 3`, a bare majority of 4 fails: losing the leader leaves 3 witnesses, which a recovery majority of the *other* 4 nodes misses completely. Size 5 guarantees ≥ 2 surviving witnesses in every recovery majority — the same quorum-intersection tax paid to skip one RTT (generalized in *Fast Flexible Paxos*, Howard & Charapko 2021).

**Why EPaxos never shipped** (*EPaxos Revisited*, NSDI 2021):
- **Commit ≠ execute:** Clients wait for execution, which waits for the entire dependency closure; under contention, tail latency exceeds Multi-Paxos.
- **SCC livelock:** Cyclic conflicting dependencies collapse into **Strongly Connected Components (SCCs)** executed in deterministic tie-break order. On a hot key, the SCC grows endlessly and starves execution.
- **Recovery bugs & complexity:** Reconstructing partial `PreAccept` state smeared across peers is far harder than reading a leader's log — the 2021 audit uncovered a real safety bug in the original recovery algorithm (a textbook case for [Chapter 04: Formal Verification](04-formal-verification-and-tla-plus.md)).

**Mencius** tried a multi-leader middle ground — rotating log slots across all replicas for WAN fairness — but a single slow replica stalls slot progression until skipped.

**Cassandra's rebirth — TCM & Accord:** Apache Cassandra 5.0 (GA Sept 2024) shipped **Transactional Cluster Metadata (TCM)** to put ring/schema metadata on a linearizable log, while **Accord** (Cassandra Enhancement Proposal 15 (CEP-15), succeeding EPaxos → Caesar) targets strict-serializable cross-key transactions in 1 WAN RTT. Accord replaces fragile exact-dependency agreement with loosely synchronized clocks, a brief reorder buffer, FPaxos-style fast-path electorates, and tolerance for dependency supersets — still maturing beyond Cassandra 5.0, underscoring how steep the road from leaderless paper to GA database remains.

### 3.4 Viewstamped Replication Revisited & Production Raft

**Viewstamped Replication (VR, 1988)** and **Viewstamped Replication Revisited (VRR, 2012)** predate both Paxos and Raft as the original leader-based replicated-state-machine protocol. A `primary` leads each monotonically numbered `view`, replicating via `PREPARE` / `PREPARE-OK` / `COMMIT` and recovering via a `view-change` subprotocol. Today VRR powers **TigerBeetle**, paired with a strictly deterministic state machine and storage-fault checks that unlock full [Deterministic Simulation Testing](05-deterministic-simulation-testing.md).

Meanwhile, production **Raft** systems solved the 2014 paper's bottlenecks with six battle-tested optimizations:

- **Multi-Raft (sharding over leaderlessness):** CockroachDB (~512 MB ranges), TiKV (~96 MB regions), and Redpanda (per partition) run tens of thousands of small Raft groups per node, coalescing heartbeats per node-pair, quiescing idle groups, sharing one Write-Ahead Log (WAL) per store (e.g., TiKV's Raft Engine), and pipelining `AppendEntries`.
- **PreVote & CheckQuorum:** A partitioned node running **PreVote** asks *"would you vote for me?"* without bumping its term, stopping flapping nodes from causing leader churn. **CheckQuorum** forces an isolated leader that loses heartbeat acks to step down proactively.
- **Leadership Transfer:** For rolling restarts or locality balancing, the leader catches a target follower up and sends a `TimeoutNow` Remote Procedure Call (RPC) so it starts an immediate election without waiting out an election timeout.
- **Linearizable Read Ladder (ReadIndex → Leases → Fortified Leases):** Reading from leader memory blindly risks stale data if deposed. **ReadIndex** confirms leadership via one quorum heartbeat round (zero clock assumptions; also enables TiKV **Follower Reads**, where followers fetch just the commit index and read locally). **Leader Leases** serve 0-RTT local reads while the quorum promises not to elect anyone, assuming bounded clock *drift rate* (a *temporal quorum* in FPaxos terms). **CockroachDB v25.2+ Fortified Leader Leases** tie leases to store-liveness heartbeats, unifying leaseholder = Raft leader by construction.
- **Joint Consensus (`C_old,new`) + Learners:** Adding an empty node directly as a voter silently degrades availability (e.g., 3 → 4 voters while one catches up). Production rebalances compose non-voting **learners** with **joint consensus**, avoiding the 2015 single-server membership-change bug (which could split-brain unless a new leader committed a same-term no-op first):

```text
 Safe voter swap: {A,B,D} → {A,B,E} (zero 2/4-voter gap)
  1. Add E as LEARNER     → stream snapshot, tail log
  2. Enter C_old,new      → voters {A,B,D} ∧ {A,B,E}
     (atomic promote E + demote D; BOTH majorities req)
  3. Transition to C_new  → {A,B,E}; drop D

 Leader Lease (temporal quorum, 0-RTT reads):
  leader  ├─ hb acked ─┼── lease valid (local read) ──┤
  quorum  ├── promise: no election before lease end ──┤
```

- **Witness Replicas:** Nodes that carry `Q1` voting mass without storing full data — Google Cloud Spanner witness replicas and TiKV log-only witnesses cut storage and write amplification by a third in 3-replica groups.

---

## 4. In Production & Live Inspection

A quiet architectural shift ties these threads together: modern systems treat **consensus as a shared-log service** rather than embedding it everywhere. **Meta's Delos** (OSDI 2020) wraps pluggable `Loglets` behind a `VirtualLog`, allowing hot-swapping consensus engines (ZooKeeper → native) with zero downtime; **Neon** isolates serverless Postgres WAL replication into Paxos-backed safekeepers; and **AWS** amortizes one hardened distributed journal across MemoryDB and Aurora DSQL.

| Production System | Consensus Engine | Key Modern Mechanism |
|---|---|---|
| Meta MySQL | FlexiRaft (CIDR 2023) | Small local `Q2`, dynamic `Q1` |
| TigerBeetle | VRR (1988/2012) | Deterministic SM + simulation |
| CockroachDB / TiKV | Multi-Raft | Joint consensus, leases, witnesses |
| Apache Kafka 4.0+ | Kafka Raft (KRaft) | ZooKeeper removed; pull-based + observers |
| Amazon Aurora DSQL | Ordered journal | MVCC optimistic + deterministic apply |
| etcd / ClickHouse | `etcd-io/raft` / NuRaft | ReadIndex, PreVote, learners |
| Aeron Cluster | Raft-style state machine | Low-latency in-memory trading logs |

### Live Inspection Commands

Inspect quorum health, leader identity, learners, and `fsync` latency directly on live clusters:

```bash
# 1. etcd: inspect leader, Raft term, DB size, learners
etcdctl endpoint status --write-out=table
etcdctl member list --write-out=table
# Measure actual quorum fsync + commit throughput:
etcdctl check perf

# 2. Kafka 4.0+ KRaft: inspect voters, observers & lag
kafka-metadata-quorum.sh \
  --bootstrap-server localhost:9092 \
  describe --status
kafka-metadata-quorum.sh \
  --bootstrap-server localhost:9092 \
  describe --replication

# 3. CockroachDB: check Multi-Raft ranges & leaseholders
cockroach sql --execute \
  "SELECT range_id, lease_holder, replicas,
          voting_replicas, non_voting_replicas
   FROM crdb_internal.ranges LIMIT 10;"
```

Watch **leader-change rate** and **WAL `fsync` p99** before debugging RPC timeouts: healthy clusters elect almost never, and a rising election rate usually signals GC pauses or throttled storage volumes.

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

### Architecture Comparison Matrix

| Dimension | Multi-Raft | Flexible Paxos | Calvin / DSQL |
|---|---|---|---|
| Commit RTT | Median replica | Local `Q2` | Batch + 1 log |
| Cross-shard tx | 2PC over Raft | 2PC over FPaxos | Zero 2PC |
| SQL / ORMs | Full interactive | Full interactive | Upfront / opt. |
| Clock trouble | Leases only | Leases only | Batching only |

*(Leaderless Accord sits in its own narrow band: 1-RTT WAN commits for globally spread, conflict-rare writers; 2-RTT slow path on conflicts; least battle-tested operationally.)*

### Failure-Mode & Availability Matrix

| Failure Event | Majority Raft | Flexible Paxos | Calvin / Journal |
|---|---|---|---|
| Leader dies | 1–10 s stall | Same if `Q1` up | Replay; no doubt |
| Minority cut | Majority runs | Leader + `Q2` up | Log quorum runs |
| Region lost | Halts (by design) | Elect may stall | Halts if log cut |
| Clock drift | Leases exposed | Leases exposed | Batching only |

Notice two invariants across every protocol here: **clock drift never breaks safety** (clocks only bound lease validity or latency), and **Calvin's failure story is the calmest** — node crashes turn from distributed coordinator recovery into deterministic log replay.

### High-Severity Production Gotchas

- **The MongoDB PSA Arbiter Trap:** Votes make you *electable*; only data-bearing acks make you *durable*. A Primary-Secondary-Arbiter (PSA) replica set decouples them dangerously during a secondary outage:

```text
 Healthy PSA (Primary + Secondary + Arbiter):
   election Q = 2/3 OK │ w:majority = 2 data nodes OK
 Secondary dies:
   Primary + Arbiter = 2/3 votes → stays "primary"
   w:majority = STALLS (only 1 data-bearing voter!)
   w:1 writes = silently commit to ONE disk only!
```

- **Never run 2 voters (except mid-transition):** A 2-voter quorum requires 2 of 2 nodes, tolerating **zero** failures — strictly worse availability than a single machine, with distributed-systems failure modes attached. Use 3 or 5 voters; scale reads via learners or Follower Reads.
- **`fsync` is the protocol:** Commit latency floors at the slowest quorum disk flush. A throttled cloud block volume (e.g., AWS Elastic Block Store (EBS) burst exhaustion) or a stop-the-world Garbage Collection (GC) pause masquerades as "consensus is slow" and triggers false elections or lease expiration.
- **Snapshots are part of liveness:** An etcd or Raft cluster that cannot compact and snapshot its WAL is a ticking outage — learner catch-up and restart times grow unboundedly.

### When NOT to Over-Optimize

- **Skip leaderless unless WAN write tail latency is your primary metric:** 90% of teams solve "leader bottleneck" far more cheaply with Multi-Raft sharding, leader placement near writers, and ReadIndex/lease reads.
- **Skip consensus entirely when you need no total order:** Counters, presence, and collaborative state converge faster via coordination-free Conflict-Free Replicated Data Types (CRDTs).
- **Quick paper-name decoder:** **Zab** (ZooKeeper atomic broadcast), **Vertical Paxos** (external control plane reconfigures data-plane quorums), **CASPaxos** (logless single-register compare-and-swap), **Matchmaker Paxos** (online quorum reconfiguration), **ParallelRaft** (out-of-order storage apply in PolarFS), **Ratis / OmniPaxos** (embeddable Java/Rust libraries).

---

## 6. 60-Second Cheat Sheet

- **The theorem:** Majorities are optional. Consensus safety needs only `Q1 ∩ Q2 ≠ ∅` (`|Q1| + |Q2| > N` for counting, or rows-vs-columns grids). Tax rare elections (`Q1`) to make hot commits (`Q2`) local — e.g., `(4, 2)` across 3 regions cuts commit latency from ~12 ms to ~0.5 ms while lowering election fault tolerance to 1.
- **Calvin's inversion:** Sequence inputs in batches first, then execute deterministically with single-threaded log-order locking. Result: **zero 2PC**, replay-based crash recovery, and strict serializability without atomic clocks — at the cost of no interactive SQL/ORM sessions (relaxed via optimistic MVCC + journal commit in Aurora DSQL).
- **Leaderless reality check:** EPaxos's 1-RTT fast path requires an oversized quorum `F + ⌊(F + 1)/2⌋` for crash recovery, and sank on commit-vs-execute latency, hot-key SCC livelock, and recovery complexity. Its successor is Cassandra's Accord (clocks + reorder buffer + superset deps).
- **Raft Figure 8 & safe membership:** Never commit an old-term entry by replica count alone (append a same-term no-op on election). Always replace nodes as **add learner → snapshot catch-up → atomic joint consensus (`C_old,new`) → leave joint → drop old**.
- **Read acceleration ladder:** Log read → **ReadIndex** (1 heartbeat, no clock assumption, enables Follower Reads) → **Leader Lease** (0 RTT, bounded drift rate) → **Fortified Leader Leases** (store-liveness heartbeats, CockroachDB v25.2+).
- **Witness hygiene:** Witnesses buy `Q1` mass without full storage (Spanner, TiKV), but never conflate voting quorum with durability quorum (the MongoDB PSA trap).
- **Senior interview framing:** *"Majority Raft is just the symmetric point in a 3-dial space. I move off it only with a concrete pain: Flexible Paxos or witnesses for cross-region commit latency, a deterministic journal when I own transaction logic and want to kill 2PC, or Multi-Raft + leases before ever reaching for leaderless consensus."*

---

**Index:** [CS Frontiers](README.md) | **Next:** [02. Vectorized Query Engines & Morsel-Driven Execution](02-vectorized-query-engines-and-morsel-execution.md)
