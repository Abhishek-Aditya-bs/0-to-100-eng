# Low-Level Design (LLD) & Concurrency

← [0-to-100-eng](../README.md)

10 OOD and thread-safe concurrency guides with ASCII class/state diagrams and Java skeletons.

| # | Problem | Core Patterns & Concurrency |
| :---: | :--- | :--- |
| 96 | [Concurrent Dependency-Graph Job Scheduler](../system-design/10-lld-and-concurrency/96-concurrent-dependency-graph-job-scheduler-lld.md) | Kahn's `AtomicInteger` in-degree, 3-color DFS, `ThreadPoolExecutor` |
| 97 | [Thread-Safe LRU / LFU Cache with TTL](../system-design/10-lld-and-concurrency/97-thread-safe-in-memory-lru-lfu-cache-ttl-lld.md) | Lock striping, W-TinyLFU, dual TTL expiry, singleflight |
| 98 | [Bounded Blocking Queue & Custom RW Lock](../system-design/10-lld-and-concurrency/98-thread-safe-bounded-blocking-queue-rw-lock-lld.md) | Dual-condition ring buffer, cache-line padding, phase-fair RWLock |
| 99 | [Multi-Level Parking Lot & Contiguous Allocator](../system-design/10-lld-and-concurrency/99-multi-level-parking-lot-contiguous-resource-allocation-lld.md) | Strategy/Decorator pricing, `O(log N)` interval allocation, multi-gate locks |
| 100 | [Shopping Cart, Checkout & Inventory Locking](../system-design/10-lld-and-concurrency/100-shopping-cart-checkout-inventory-locking-engine-lld.md) | Optimistic CAS vs sorted-SKU deadlock-free locks, TTL leases |
| 101 | [Extensible Multi-Provider Notification Framework](../system-design/10-lld-and-concurrency/101-extensible-multi-provider-notification-framework-lld.md) | Strategy/Chain/Decorator, atomic Circuit Breaker, backoff + jitter |
| 102 | [Splitwise Expense Sharing & Settlement](../system-design/10-lld-and-concurrency/102-splitwise-multi-tenant-expense-sharing-settlement-lld.md) | Minor-unit penny splitting, Greedy Heap vs Bitmask DP, per-group RWLock |
| 103 | [Concurrent Elevator Control System](../system-design/10-lld-and-concurrency/103-concurrent-elevator-control-system-lld.md) | State machine, SCAN/LOOK Dual-TreeSet, per-car actors |
| 104 | [Sliding-Window Rate Limiter & Metrics Aggregator](../system-design/10-lld-and-concurrency/104-sliding-window-rate-limiter-log-metrics-aggregator-lld.md) | Lock-free CAS GCRA, ring buffer, `LongAdder`, HdrHistogram/DDSketch |
| 105 | [Delivery Partner Matching & Order State Machine](../system-design/10-lld-and-concurrency/105-delivery-partner-matching-order-state-machine-lld.md) | Table-driven enum state machine, ordered locking, CAS offer leases |
