# Concurrency & Parallelism (Late 2026)

← [0-to-100-eng](../README.md)

10 crisp, diagram-first chapters taking you from race conditions, locks, and language memory models (Java, C++26, Go, Rust) through lock-free reclamation, Actors, Communicating Sequential Processes (CSP), async runtimes, structured concurrency, green/virtual threads, work-stealing, Single Instruction, Multiple Data (SIMD), and concurrency testing.

> **Zero duplication across tracks:** Hardware cache coherence & kernel futex/Read-Copy Update (RCU) mechanics live in [OS Fundamentals Ch 08–09](../os-fundamentals/02-kernel-and-concurrency/08-memory-models-barriers-and-futexes.md); distributed virtual actors (Orleans/Ray) and TLA+/Deterministic Simulation Testing live in [Advanced CS Frontiers](../cs-frontiers/README.md). This track focuses on language semantics, user-space runtimes, lock-free algorithms, and modern concurrency engineering (**JDK 25–27**, **C++26**, **Go 1.25–1.26**, **Rust/Tokio**).

```text
  ┌───────────────────────────────────────────────────┐
  │ 03. Data Parallelism & Testing     (Ch 09-10)     │
  ├───────────────────────────────────────────────────┤
  │ 02. Lock-Free & Concurrency Models (Ch 05-08)     │
  ├───────────────────────────────────────────────────┤
  │ 01. Foundations & Memory Models    (Ch 01-04)     │
  └───────────────────────────────────────────────────┘
```

| Goal | Reading Path |
| :--- | :--- |
| Full Mastery | `01` → `10` |
| JVM / Backend Concurrency | `01` → `02` → `03` → `07` → `08` → `10` |
| Systems / Lock-Free Track | `01` → `04` → `05` → `08` → `09` → `10` |
| Distributed / Async Models | `02` → `06` → `07` → `08` |

---

### 01. Foundations & Memory Models
- [01. Concurrency, Parallelism, Races & Locks](01-foundations-and-memory-models/01-concurrency-parallelism-races-and-locks.md)
- [02. Coordination Primitives & Concurrent Patterns](01-foundations-and-memory-models/02-coordination-primitives-and-concurrent-patterns.md)
- [03. The Java Memory Model & Concurrency Internals](01-foundations-and-memory-models/03-java-memory-model-and-concurrency-internals.md)
- [04. C++26, Go & Rust Memory Models](01-foundations-and-memory-models/04-cpp-go-and-rust-memory-models.md)

### 02. Lock-Free & Concurrency Models
- [05. Lock-Free Data Structures & Memory Reclamation](02-lock-free-and-models/05-lock-free-data-structures-and-reclamation.md)
- [06. Actors, CSP & Message Passing](02-lock-free-and-models/06-actors-csp-and-message-passing.md)
- [07. Async/Await, Event Loops & Structured Concurrency](02-lock-free-and-models/07-async-await-event-loops-and-structured-concurrency.md)
- [08. Green Threads, Virtual Threads & Work-Stealing](02-lock-free-and-models/08-green-threads-virtual-threads-and-work-stealing.md)

### 03. Data Parallelism & Testing
- [09. SIMD, Data Parallelism & Parallel Patterns](03-data-parallelism-and-testing/09-simd-data-parallelism-and-parallel-patterns.md)
- [10. Testing & Debugging Concurrent Code](03-data-parallelism-and-testing/10-testing-and-debugging-concurrent-code.md)
