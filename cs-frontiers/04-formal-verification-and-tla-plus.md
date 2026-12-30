[← CS Frontiers Index](README.md) · Chapter 04 of 05

# 04. Formal Verification: TLA+, Apalache & Quint

> **Tests sample a biased sliver of trillions of interleavings; a model checker explores every reachable state of your design before you write a line of production code.** Formal methods turn whiteboard protocols into executable math that catches 35-step data-loss races in seconds.

---

## 1. The Engineering Problem

Every backend engineer has shipped some costume of a check-then-act race:

```java
// Two concurrent requests, same account, same instant
if (account.balance() >= amount) { // CHECK
    account.debit(amount);         // ACT
}
```

Inside one Java Virtual Machine (JVM), `synchronized` or an atomic Compare-And-Swap (CAS) closes the window. Across microservices — checking a row then updating it, reading a Kafka offset then committing it, looking up a shard owner then routing to it — there is no cross-process lock, and the race window stretches to milliseconds.

**Why testing cannot save you: count the schedules.** Suppose two threads each take `k` atomic steps. The number of distinct interleavings — ways to shuffle two ordered sequences while keeping each thread's internal order — is `(2k)! ÷ (k! × k!)`:

- `2 threads × 10 steps` → `184,756` schedules
- `2 threads × 20 steps` → `≈ 1.4 × 10¹¹` schedules
- `3 threads × 10 steps` → `30! ÷ (10!)³ ≈ 5.6 × 10¹²` schedules

Three modest 10-step actors already produce five and a half trillion distinct executions. A nightly stress test running one million iterations samples `0.00000002%` of the space — and OS scheduler bias repeatedly resamples the same "thread finishes its time slice" paths.

**Rare × scale = certainty.** At `10⁶ ops/s` — an ordinary rate for a Kafka-fed fleet — a one-in-a-billion timing coincidence stops being rare and becomes hourly:

```text
Expected time to hit = 10⁹ ops ÷ 10⁶ ops/s
                     = 1,000 s ≈ 17 minutes
```

```text
Test Suite View of 5.6 × 10¹² Possible Interleavings
┌────────────────────────────────────────────────────┐
│  ██ ← few thousand schedules exercised by tests    │
│       (biased toward "thread finishes its slice")  │
│                                                    │
│                              · ← 35-step killer    │
│                                  schedule in prod  │
└────────────────────────────────────────────────────┘
```

That 35-step killer schedule is not hypothetical. In the landmark *Communications of the ACM (CACM)* April 2015 paper *How Amazon Web Services Uses Formal Methods*, the Amazon Web Services (AWS) DynamoDB team reported that model checking their replication protocol uncovered a data-loss bug whose *shortest* trigger required a 35-step sequence of crashes, recoveries, and reordered messages. AWS caught similar pre-launch bugs across Simple Storage Service (S3) internal replication, Elastic Block Store (EBS), and an internal lock manager. MongoDB likewise caught Raft reconfiguration and leader-election races no integration suite ever tripped.

| Tool | What It Checks | Why Interleavings Slip |
|---|---|---|
| Unit tests | Fixed path & inputs | You pick the schedule, not the demon |
| Integration | Few live paths | Biased; flaky races get deleted |
| Type systems | Shapes & memory safety | A deadlock type-checks cleanly |
| Code review | Human mental execution | Nobody simulates `10¹²` schedules |
| Chaos tests | Production sampling | Finds bugs late; no minimal trace |

These are **design bugs**, not typos. The check-then-act flaw exists on the whiteboard before any Go, Java, or Rust is written — so the fix is to test the *whiteboard itself*, exhaustively, by machine.

---

## 2. The Mental Model in One Picture

A database schema constrains which *rows* may exist; a formal specification constrains which *execution histories* may exist. You write your design — not your code, your *design* — as a state machine in Temporal Logic of Actions (TLA+), declare the properties it must obey, and let TLC (Leslie Lamport's explicit-state model checker for TLA+) play the adversarial scheduler across every crash, message order, and interleaving.

```text
       WHITEBOARD DESIGN (English + diagrams)
                         │
                         ▼ ~100-500 lines of math
  ┌──────────────────────────────────────────────┐
  │ SPEC = State Machine + Temporal Properties   │
  │   Init      : all legal starting states      │
  │   Next      : every allowed atomic step      │
  │   Invariant : "balance never negative"       │
  │   Liveness  : "every transfer finishes"      │
  └──────────────────────┬───────────────────────┘
                         ▼
  ┌──────────────────────────────────────────────┐
  │ MODEL CHECKER (TLC / Apalache)               │
  │ Explores EVERY reachable state & schedule    │
  └───────────┬──────────────────────┬───────────┘
              ▼                      ▼
     "No error found"         COUNTEREXAMPLE
     (exhaustive for          Shortest replayable
      bounded model)          trace to the bug
```

Rigor is not binary — you buy correctness by the pound along a clear adoption spectrum, from unit checks to Deterministic Simulation Testing (DST) and formal proofs:

```text
Adoption effort ───────────────────────────────────►
┌─────────┬──────────┬─────────┬──────────┬────────┐
│ Example │ Property │ P Lang  │ TLA+ /   │ Apal.  │
│ Tests   │ & DST    │ Actors  │ Quint    │ TLAPS  │
└─────────┴──────────┴─────────┴──────────┴────────┘
 Few paths  Many runs  Guided    Exhausts   Proves
                       search    small mdl  all N
```

---

## 3. How It Actually Works

### 3.1 State Machines, Priming & Temporal Logic

A **state** is a snapshot of every variable (`alice`, `bob`, program counters). A **behavior** is an infinite sequence of states. Every TLA+ specification has one canonical structure:

```text
Spec == Init ∧ □[Next]_vars ∧ Fairness
```

- **`Init`**: a predicate describing every legal starting state.
- **`Next`**: a nondeterministic relation between the current state (`x`) and the next state using **primed variables** (`x'`). Variables that stay constant must be listed in `UNCHANGED <<...>>`. Nondeterminism *is* your adversarial scheduler, network reordering, and crash fault model in one mechanism.
- **`[Next]_vars`**: wraps `Next` to allow **stuttering steps** where none of your variables change ("something happened elsewhere in the universe"). Stuttering is essential so high-level specs can refine cleanly into multi-step implementations.

Every correctness claim splits into **Safety** ("nothing bad ever happens") versus **Liveness** ("something good eventually happens"):

| Property | Syntax | Meaning & Witness |
|---|---|---|
| Safety | `[]Inv` (`□P`) | Holds in *every* state; finite bad-state trace |
| Liveness | `<>P` (`◇P`) | Holds now or later; infinite lasso-loop trace |
| Leads-To | `P ~> Q` | Whenever `P` holds, `Q` eventually follows |
| Weak Fair | `WF_vars(A)` | Continuously enabled `A` eventually runs |
| Strong Fair | `SF_vars(A)` | Repeatedly enabled `A` eventually runs |

Safety behaves like a database `CHECK` constraint enforced at every intermediate state (`NoOverdraft == alice >= 0`), catching double-leaders and overdraft races. Liveness behaves like a Service-Level Objective (SLO): every request eventually finishes (`Termination == ◇(∀ w ∈ Wires : pc[w] = "Done")`), catching stuck consumer groups and non-converging retries.

**Why fairness is mandatory for liveness.** Without fairness, an adversarial scheduler defeats any liveness property trivially by simply never scheduling your process again. **Weak Fairness** (`WF`) rules out starvation of an action that stays *continuously* enabled; **Strong Fairness** (`SF`) goes further, ensuring an action enabled *infinitely often* (even when contenders intermittently disable it, like mutex acquisition) eventually runs. Conversely, omitting fairness on a specific process models **permanent crash** — the scheduler may stop running that node forever.

Because raw TLA+ reads like pure math, **PlusCal** offers an algorithmic front-end with processes, `if` statements, and assignments that compiles directly into TLA+ inside the same file. Its deepest concept is the **label**: everything between two labels is one indivisible atomic step. Moving a label asks *"what breaks if this is NOT atomic?"*

### 3.2 Worked Mini-Spec & Counterexample Trace

Consider a 20-line PlusCal spec modeling two concurrent wire transfers (`amount ∈ 2..4`) moving funds from Alice (`5`) to Bob (`5`) across three non-atomic labels (`Check`, `Debit`, `Credit`):

```text
(* --algorithm transfer
variables alice = 5, bob = 5;
define
  NoOverdraft    == alice >= 0
  MoneyConserved == alice + bob = 10
end define;
fair process Wire \in {1, 2}
variable amount \in 2..4;
begin
Check:  if alice >= amount then
Debit:    alice := alice - amount;
Credit:   bob   := bob + amount;
        end if;
end process;
end algorithm *)
```

PlusCal translates `Debit` and `Next` into ordinary TLA+ predicates using primed variables (`alice'`) and existential nondeterminism (`\E`):

```text
Debit(self) ==
  /\ pc[self] = "Debit"
  /\ alice' = alice - amount[self]
  /\ pc' = [pc EXCEPT ![self] = "Credit"]
  /\ UNCHANGED << bob, amount >>

Next == (\E self \in {1, 2} : Wire(self)) \/ Done
```

Each of the two wires independently chooses an amount from `{2, 3, 4}`, yielding `3 × 3 = 9` initial states. Running TLC delivers three concrete lessons in under a second:

**Run 1 — False mental invariant caught (`MoneyConserved` fails in 28 states):**

```text
State 1: alice=5, bob=5, pc=<<"Check","Check">>
State 2: alice=5, bob=5, pc=<<"Debit","Check">>
State 3: alice=3, bob=5, pc=<<"Credit","Check">>
Error: Invariant MoneyConserved violated (3+5 != 10)
```

The bug is in the *invariant*, not the protocol: 2 units are in flight between `Debit` and `Credit`. Model checking exposes broken beliefs about your design just as ruthlessly as broken designs.

**Run 2 — Check-then-act race caught (133 generated / 111 distinct states, depth 5):**

```text
State 1: alice=5, amt=<<2,4>>, pc=<<"Check","Check">>
State 2: pc=<<"Debit","Check">>  \* W1: 5 >= 2 pass
State 3: pc=<<"Debit","Debit">>  \* W2: 5 >= 4 pass!
State 4: alice=3, pc=<<"Credit","Debit">>
State 5: alice=-1, pc=<<"Credit","Credit">> \* BUG!
```

Breadth-First Search (BFS) returns the *shortest possible* 5-state post-mortem — no flaky repro, no log archaeology. Merging `Check` and `Debit` under one atomic label `CheckAndDebit` (which maps directly in production to `AtomicLong.compareAndSet`, a conditional `UPDATE ... WHERE balance >= ?`, a DynamoDB conditional write, or a Redis `WATCH`/`MULTI` transaction) yields **118 generated / 79 distinct states, 0 errors**, exhaustively proving both `NoOverdraft` and `Termination` (`fair` processes).

### 3.3 Explicit-State Model Checking (TLC) & State Explosion

TLC runs an explicit-state BFS over the reachable state graph. It computes all initial states, pops states from a frontier queue, fires every enabled action, checks invariants on each successor, and deduplicates visited states using 64-bit **fingerprints** stored in a disk-backed table. On the clean `Transfer` run, TLC reported a fingerprint collision probability of `1.7 × 10⁻¹⁶` — far rarer than cosmic-ray bit flips. Because BFS expands strictly by distance from `Init`, the first safety violation found is guaranteed minimal. Checking liveness is significantly heavier because TLC must inspect the entire state graph for reachable **lasso cycles** that loop forever without satisfying `<>P`.

```text
depth 0  [ 9 initial states ]   ◄── queue = BFS frontier
   │
depth 1  [ 1-step successors ]  ◄── seen  = 64-bit hashes
   │                                (disk-backed table)
depth 2  [ 2-step successors ]
   │
   ▼  first bad state ⇒ GUARANTEED MINIMAL TRACE
```

**State-space explosion is the core tax:** total states grow roughly as `(states per process)^(processes) × (data values)`. Our toy has `79` states; MongoDB replication specs span `10⁶–10⁹` states; AWS production models reach billions of states running for hours on large cloud instances. Engineers tame explosion with six levers:

- **Small-Scope Hypothesis:** Check 2–3 nodes, 2 keys, and 1–2 faults. Almost every real protocol bug manifests in small instances; the 100-node failure is the same bug class.
- **Symmetry Sets:** Mark node identities interchangeable so permuted states collapse into a single canonical fingerprint.
- **State Constraints:** Cap unbounded counters or queues (e.g., at most 4 in-flight messages).
- **Views:** Fingerprint only semantically relevant variables, ignoring auxiliary instrumentation.
- **Parallel Workers (`-workers auto`):** Run multi-core BFS across all CPU threads.
- **Simulation Mode:** Fall back to deep randomized walks when full exhaustion exceeds memory or time budgets.

Under the Linux Foundation's **TLA+ Foundation** (backed by AWS, Oracle, and NVIDIA), the modern workflow uses the VS Code TLA+ extension instead of the deprecated Eclipse-based Toolbox, running TLC on standard Java runtimes.

### 3.4 Symbolic SMT (Apalache), Quint, P, Alloy & Code-Level Proof

Explicit BFS struggles when data domains explode (64-bit timestamps, monotonic ballot numbers) and only verifies a finite cluster size. The active late-2026 formal-methods stack addresses every rung:

| Tool | Engine | Guarantee | Sweet Spot |
|---|---|---|---|
| **TLC** | Explicit BFS | Exhaustive finite model | Protocol races, minimal traces |
| **Apalache** | Symbolic SMT | Bounded `k` / induction | Large integers, inductive proof |
| **Quint** | Sim + Apalache | Typed TLA+ semantics | Dev ergonomics, REPL, CI |
| **P** | Guided search | Schedule coverage + live | Executable actors, PObserve |
| **Alloy 6** | SAT solver | Exhaustive small scope | Schemas, configs, ACLs |
| **TLAPS** | Proof backends | Unbounded all `N` | Mission-critical consensus |
| **Lean 4 / Kani** | Proof / BMC | Code-level verification | Rust kernels, Dafny, crypto |

**Apalache** (governed under the TLA+ Foundation) translates typed TLA+ into constraints for Satisfiability Modulo Theories (SMT) solvers such as Z3 and CVC5. Instead of enumerating states one by one, it asks *"does ANY execution of length ≤ k violate Inv?"* — shrugging off massive integer domains. Its stronger mode proves **inductive invariants**: if `Init ⇒ Inv` and `Inv ∧ Next ⇒ Inv′` both hold, then `Inv` holds at **unbounded depth** (finding an inductive invariant remains the creative human step).

**Quint** preserves TLA+'s exact mathematical semantics behind a typed, brace-and-keyword syntax with a Read-Eval-Print Loop (REPL), fast simulator, and Apalache verification backend — fixing the main reason teams bounce off TLA+ in code reviews:

```text
action checkAndDebit(amt: int): bool = all {
  alice >= amt,
  alice' = alice - amt,
  bob' = bob + amt,
}
```

Alongside TLA+/Quint sit specialized allies: **P** (born at Microsoft for Windows 8 USB device drivers, now used across AWS S3, EBS, DynamoDB, Elastic Compute Cloud (EC2), Aurora, MemoryDB, and IoT services) lets engineers write executable actor state machines whose specs later monitor production logs via **PObserve**; **Alloy 6** uses Boolean Satisfiability (SAT) solvers over relational sets (database tables + temporal logic) to verify schemas, configs, and Access-Control Lists (ACLs); **TLA+ Proof System (TLAPS)** checks deductive Isabelle/Zenon/SMT proofs for unbounded cluster sizes at 10–100× human effort; and code-level verifiers — **Lean 4**, **Dafny**, and **Kani** (Rust Bounded Model Checking, BMC) — verify critical implementation functions directly.

### 3.5 The Spec-to-Code Gap & Trace Validation

Proving a 400-line TLA+ spec does **not** prove a 40,000-line C++, Java, or Rust binary obeys it. Implementations drift from models — the candid lesson of MongoDB's *Very Large Data Bases (VLDB)* 2020 paper *eXtreme Modelling in Practice*. Mature engineering teams narrow the spec-to-code gap with four complementary mechanisms:

1. **Trace Validation:** Instrument real services or tests to emit structured state-transition events, replay those traces as constrained steps against the TLA+ spec, and fail Continuous Integration (CI) if the binary ever makes a transition the spec forbids.
2. **Runtime Spec Monitoring:** AWS's **PObserve** continuously checks live production logs against executable P specifications.
3. **LLM-Assisted Spec & Repair Loops:** Large Language Models (LLMs) invert the two-engineer-week spec-writing bottleneck because the model checker is a mechanical trust anchor — an LLM may hallucinate a spec, but TLC and Apalache never hallucinate a check. Winners of the TLA+ Foundation / NVIDIA GenAI challenge map three live patterns: **Specula** (extracting TLA+ from Go etcd Raft and a Rust spinlock via control-flow analysis + trace validation), Grammar-Based Backus-Naur Form (**GBNF**) token constraints preventing syntax errors by construction, and spec-to-Rust refinement; **PeasyAI** similarly embeds P loops via Model Context Protocol (MCP). Humans still own the properties, atomicity boundaries, and "is this modeling reality?" judgment.
4. **Whole-System Simulation:** Once the design is verified, test the real binary under seeded deterministic schedules and faults — the subject of [Chapter 05: Deterministic Simulation Testing](05-deterministic-simulation-testing.md).

```text
  Design Doc / Source Code / Incident Report
                      │
                      ▼
  ┌───────────────────┐  draft spec   ┌────────────────┐
  │ LLM / Engineer    ├──────────────►│ TLC / Apalache │
  └─────────┬─────────┘◄──────────────┴───────┬────────┘
            │           counterexample        │ passes
            ▼                                 ▼
  Human verifies PROPERTIES       Trace-validate real
  (are we modeling reality?)      code logs + run DST
```

---

## 4. In Production & Live Inspection

| Org | System | Tooling | Verified Outcome |
|---|---|---|---|
| **AWS** | DynamoDB, S3, EBS, EC2, Aurora | TLA+, P, PObserve | 35-step DynamoDB bug; S3 strong consistency; ShardStore 16 bugs pre-deploy |
| **MongoDB** | Replication, Sharding, Locks | TLA+ in-tree, TLAPS | Specs in `src/mongo/tla_plus/`; `MongoRaftReconfig` proved safe |
| **CockroachDB** | Parallel Commits | TLA+/TLC | Verified `AckImpliesCommit` & recovery under **unfair** crashed coordinator |
| **Microsoft** | Cosmos DB, Xbox 360 | TLA+/TLC | 5 consistency levels specified; console memory hang caught pre-ship |
| **Confluent** | Kafka / KRaft & Elastic | TLA+/TLC | Probed In-Sync Replica (ISR) leader-election & unclean recovery races |

- **AWS (from paper to institution):** Engineers — not PhDs — learned TLA+ in 2–3 weeks, making *"have you written the TLA+ spec?"* standard design-review hygiene. Formal modeling of metadata cache coherence enabled S3's zero-overhead strong-consistency launch (2020); S3's ~40k-line Rust **ShardStore** (*Symposium on Operating Systems Principles, SOSP* 2021) ships an executable reference model in CI that caught 16 bugs pre-deploy; and Brooker & Desai's *CACM* 2025 retrospective documents AWS's layered portfolio across TLA+, P, PObserve, and simulation.
- **MongoDB:** Keeps TLA+ specs (`RaftMongoWithRaftReconfig`, sharding, ordered ticket semaphores) versioned directly in `mongo/src/mongo/tla_plus/`. Engineer William Schultz went beyond finite TLC checking to machine-verify `MongoRaftReconfig` safety for arbitrary cluster sizes in TLAPS (2022).
- **CockroachDB's unfair-coordinator pattern:** For one-round-trip **Parallel Commits** (`ParallelCommits.tla`), engineers checked Safety (`AckImpliesCommit`: acknowledged transactions are truly committed) and Liveness (`ImplicitCommitLeadsToExplicitCommit`: staged writes eventually commit explicitly) while marking the coordinator process **unfair** — allowing TLC to kill the coordinator permanently at any step and verifying peer recovery finishes the commit.
- **Microsoft & Confluent:** Microsoft published `azure-cosmos-tla` so customers can inspect bounded staleness mathematically, and earlier caught an Xbox 360 hardware memory-coherence deadlock before launch. Confluent engineers (notably Jack Vanlightly) maintain public TLA+ models of Kafka's replication protocol and Kafka's Raft-based controller (KRaft) to probe ISR edge cases; Elastic similarly models Elasticsearch replication.

**Live Inspection Commands (TLC, Apalache & Quint):**

```bash
# 1. Translate PlusCal block inside Transfer.tla to TLA+
java -cp tla2tools.jar pcal.trans Transfer.tla

# 2. Exhaustive parallel BFS check with TLC
java -XX:+UseParallelGC -cp tla2tools.jar tlc2.TLC \
  -workers auto -deadlock Transfer.tla

# 3. Symbolic bounded check (10 steps) via Apalache SMT
apalache-mc check --length=10 --inv=NoOverdraft \
  TransferTyped.tla

# 4. Inductive invariant proof via Apalache
apalache-mc check --init=IndInv --inv=IndInv \
  --length=1 TransferTyped.tla

# 5. Quint: randomized simulator + Apalache verifier
quint run --invariant=noOverdraft transfer.qnt
quint verify --invariant=noOverdraft transfer.qnt
```

---

## 5. Trade-Offs, Gotchas & When Not to Over-Optimize

**Honest limits and sharp edges:**

- **Spec ≠ implementation:** Code can still betray a verified protocol through serialization bugs, lock-ordering mistakes, or off-by-one errors. Always bridge specs to code with trace validation and DST.
- **Vacuous passes:** An accidentally disabled `Next` action or an overly tight `StateConstraint` collapses the state graph so TLC prints "No error" while silently skipping the buggy region. Always inspect distinct state counts and sanity-test a deliberately broken invariant.
- **Common modeling mistakes:** Forgetting variables in `UNCHANGED` leaves them unconstrained (spinning up bogus states); checking liveness without `WF`/`SF` triggers instant trivial starvation traces; passing `-deadlock` blindly hides genuine protocol deadlocks.
- **Performance is out of scope:** TLA+ proves correctness, never tail latency — a formally verified `O(N²)` gossip storm still melts production.
- **Spec rot:** An unmaintained design spec turns into documentation rot with misleading authority. Version specs in-repo next to the code and gate changes with trace validation.

**When to write a formal spec:** Consensus, leader election, atomic commit protocols, shard rebalancing, ISR/replication recovery, distributed lock/lease managers, and financial ledgers — anywhere coordination bugs mean silent data loss or corruption.

**When NOT to write one:** Routine CRUD endpoints, UI workflows, ETL glue, or concurrency problems you can **design away** cleanly — for instance, commutative Conflict-Free Replicated Data Types (CRDTs) that eliminate coordination, or single-writer LMAX Disruptor pipelines that collapse the interleaving space by construction.

**The mature correctness stack:** TLA+ / Quint / P to verify the **design** → DST + property-based testing (+ Kani / Dafny / Lean 4 for critical kernels) to verify the **implementation** → trace validation, PObserve, and chaos engineering to verify **production assumptions**.

---

## 6. 60-Second Cheat Sheet

- **Combinatorics beat testing:** 3 actors × 10 steps = `5.6 × 10¹²` schedules; at `10⁶ ops/s`, a `10⁻⁹` race fires every ~17 minutes.
- **Spec anatomy:** `Spec == Init ∧ □[Next]_vars ∧ Fairness`; nondeterministic `Next` plays adversarial scheduler, network, and crash model simultaneously.
- **Safety vs Liveness:** `[]Inv` ("never bad", finite minimal trace) vs `<>P` / `P ~> Q` ("eventually good", lasso cycle, requires `WF`/`SF`). Omit fairness on a node to model permanent crash.
- **TLC internals:** Fingerprinted explicit-state BFS (64-bit hashes); first safety error is minimal. Beat state explosion with 2–3 node models (small-scope hypothesis), symmetry sets, state constraints, and `-workers auto`.
- **Active 2026 stack:** **TLC** for small exhaustive models, **Apalache** (SMT) for large integer domains and inductive proofs, **Quint** for typed dev ergonomics, **P** for executable actors + PObserve, **Alloy 6** for relational schemas/ACLs, **TLAPS** for unbounded proofs, and **Lean 4 / Dafny / Kani** for code-level verification.
- **Close the spec-to-code gap:** Pair verified designs with **trace validation**, runtime log monitors (**PObserve**), LLM-drafted check loops, and implementation-level **DST**.
- **Design triage:** Formally verify the coordination you cannot eliminate; design away the rest.

---

**Previous:** [03. Virtual Actors: Microsoft Orleans & Ray](03-virtual-actors-orleans-and-ray.md) | **Index:** [CS Frontiers](README.md) | **Next:** [05. Deterministic Simulation Testing](05-deterministic-simulation-testing.md)
