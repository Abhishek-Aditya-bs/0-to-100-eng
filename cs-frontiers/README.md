# Advanced CS Frontiers (Late 2026)

← [0-to-100-eng](../README.md)

5 deep, diagram-first chapters on the modern systems paradigms reshaping distributed databases, analytical engines, stateful compute, and correctness engineering — deterministic consensus, vectorized morsel-driven execution, virtual actors, TLA+/Quint formal verification, and deterministic simulation testing.

> **Zero duplication across tracks:** JIT compilers & VM internals live in [Compilers & Runtimes Ch 08](../compilers-and-runtimes/04-runtimes-jit-and-gc/08-interpreters-bytecode-vms-and-jit-compilers.md); Green Threads, Goroutines, Tokio & Java Virtual Threads live in [Concurrency & Parallelism Ch 08](../concurrency-and-parallelism/02-lock-free-and-models/08-green-threads-virtual-threads-and-work-stealing.md).

```text
  ┌───────────────────────────────────────────────────┐
  │ 05. Deterministic Simulation Testing (FDB/VOPR)   │
  ├───────────────────────────────────────────────────┤
  │ 04. Formal Verification: TLA+, Apalache & Quint   │
  ├───────────────────────────────────────────────────┤
  │ 03. Virtual Actors: Microsoft Orleans & Ray       │
  ├───────────────────────────────────────────────────┤
  │ 02. Vectorized Query Engines & Morsel Execution   │
  ├───────────────────────────────────────────────────┤
  │ 01. Modern Consensus: Calvin & Flexible Paxos     │
  └───────────────────────────────────────────────────┘
```

### Chapters
- [01. Modern Consensus: Calvin, Flexible Paxos & Beyond](01-modern-consensus-calvin-and-flexible-paxos.md)
- [02. Vectorized Query Engines & Morsel-Driven Execution](02-vectorized-query-engines-and-morsel-execution.md)
- [03. Virtual Actors: Microsoft Orleans & Ray](03-virtual-actors-orleans-and-ray.md)
- [04. Formal Verification: TLA+, Apalache & Quint](04-formal-verification-and-tla-plus.md)
- [05. Deterministic Simulation Testing](05-deterministic-simulation-testing.md)
