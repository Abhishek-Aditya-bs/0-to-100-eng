# Low-Level Design (LLD) & Concurrency

[← Back to `0-to-100-eng` Hub](../README.md)

Object-oriented design, state machines, design patterns, lock-free / thread-safe concurrency primitives, and production-ready Java code skeletons — with compact ASCII class & state diagrams (`<= 78` chars wide) for clean desktop and mobile reading.

## Published LLD & Concurrency Guides (`10 / 10` ✅)

| # | Problem Statement | Key Patterns & Concurrency Concepts | Target Companies |
| :---: | :--- | :--- | :--- |
| 96 | [Concurrent Dependency-Graph Job Scheduler](../system-design/10-lld-and-concurrency/96-concurrent-dependency-graph-job-scheduler-lld.md) | Kahn's `AtomicInteger` in-degree, 3-Color DFS cycle check, failure policies, `ThreadPoolExecutor` | Rubrik, Adobe, Salesforce, Goldman Sachs |
| 97 | [Thread-Safe In-Memory LRU / LFU Cache with TTL](../system-design/10-lld-and-concurrency/97-thread-safe-in-memory-lru-lfu-cache-ttl-lld.md) | Lock striping, W-TinyLFU / ring-buffer replay, dual TTL expiry, singleflight | Goldman Sachs, Adobe, Salesforce, Walmart, Apple, Databricks |
| 98 | [Bounded Blocking Queue & Custom Reader-Writer Lock](../system-design/10-lld-and-concurrency/98-thread-safe-bounded-blocking-queue-rw-lock-lld.md) | Dual-condition ring buffer, false-sharing padding, phase-fair RWLock, lock downgrading | Rubrik, Goldman Sachs, Salesforce, Adobe |
| 99 | [Multi-Level Parking Lot & Contiguous Resource Allocator](../system-design/10-lld-and-concurrency/99-multi-level-parking-lot-contiguous-resource-allocation-lld.md) | Strategy/Decorator pricing, `O(log N)` contiguous interval/segment-tree allocation, multi-gate locks | Microsoft, Walmart, Adobe, Amazon, Rubrik |
| 100 | [Shopping Cart, Checkout & Inventory Locking Engine](../system-design/10-lld-and-concurrency/100-shopping-cart-checkout-inventory-locking-engine-lld.md) | Optimistic CAS vs pessimistic sorted-SKU deadlock-free locks, TTL leases, pricing pipeline | Microsoft, Walmart, Amazon, Adobe |
| 101 | [Extensible Multi-Provider Notification Framework](../system-design/10-lld-and-concurrency/101-extensible-multi-provider-notification-framework-lld.md) | Strategy/Chain of Responsibility/Decorator, atomic Circuit Breaker, exponential backoff + jitter | Walmart, Salesforce, JPMorgan Chase |
| 102 | [Splitwise / Multi-Tenant Expense Sharing & Settlement](../system-design/10-lld-and-concurrency/102-splitwise-multi-tenant-expense-sharing-settlement-lld.md) | Exact minor-unit penny splitting, Greedy Heap vs Bitmask DP debt simplification, per-group RWLock | Adobe, Amazon, Intuit, JPMorgan Chase |
| 103 | [Concurrent Elevator Control System](../system-design/10-lld-and-concurrency/103-concurrent-elevator-control-system-lld.md) | Explicit state machine, SCAN/LOOK Dual-TreeSet & DCS, per-car actors, overweight/fire-alarm safety | Apple, Amazon, Microsoft, Goldman Sachs |
| 104 | [Sliding-Window Rate Limiter & Log Metrics Aggregator](../system-design/10-lld-and-concurrency/104-sliding-window-rate-limiter-log-metrics-aggregator-lld.md) | Lock-free CAS GCRA, epoch-stamped ring buffer, `LongAdder`, HdrHistogram/DDSketch streaming percentiles | Goldman Sachs, Databricks, Rubrik, Apple |
| 105 | [Delivery Partner Matching & Order State Machine](../system-design/10-lld-and-concurrency/105-delivery-partner-matching-order-state-machine-lld.md) | Table-driven enum state machine, ordered Order+Partner locking, CAS offer leases, audit log | JPMorgan Chase, Salesforce, Amazon, Uber |
