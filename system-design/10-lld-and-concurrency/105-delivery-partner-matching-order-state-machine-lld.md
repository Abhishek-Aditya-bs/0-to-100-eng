# Design a Delivery Partner Matching & Order State Machine Service

> **Target Context:** Backend OOD & LLD (JPMorgan Chase, Salesforce, Amazon, Uber)

---

## 1. Problem Overview & Core OOD / Concurrency Tensions

A Delivery Partner Matching & Order State Machine Service sits at the operational core of on-demand logistics platforms (Uber Eats, DoorDash, Amazon Same-Day). Once a customer places an order, this service governs two tightly coupled responsibilities inside a concurrent JVM runtime: (1) enforcing a **strict, auditable finite state machine (FSM)** over every order's lifecycle so invalid jumps never corrupt billing or fulfillment, and (2) running a **real-time dispatch loop** that queries nearby couriers, scores them via pluggable business rules, issues expiring offers, and atomically binds a delivery partner to an order.

Three core engineering tensions make this an iconic LLD and concurrency interview problem:

1. **Two-Entity Atomicity vs. Deadlock Freedom:** Assigning an order mutates *two* independent aggregates simultaneously—`Order` (`SEARCHING_PARTNER -> PARTNER_ASSIGNED`) and `DeliveryPartner` (`activeOrders` capacity + availability). If Thread A accepts an offer (`Order` then `Partner`) while Thread B cancels or updates availability (`Partner` then `Order`), naive fine-grained locking causes classic **AB-BA deadlocks**; coarse global locking destroys throughput.
2. **State Machine Rigidity vs. Operational Reality:** Financial integrity demands strict, immutable transitions (a `DELIVERED` order can *never* revert to `CANCELLED`). Yet real-world logistics is messy: drivers drop off mid-pickup, customers cancel in the exact millisecond a driver taps "Accept," and mobile networks retry webhook callbacks repeatedly.
3. **Matching Quality vs. Latency & Starvation:** Always picking the geographically closest driver is fast (`O(k log k)`) but wastes vehicle capacity and ignores multi-order batching or driver ratings. Conversely, multi-factor scoring must stay fast under concurrent location updates without starving low-margin or suburban orders.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Strict Order Lifecycle Management:** Drive orders through `CREATED -> CONFIRMED -> SEARCHING_PARTNER -> PARTNER_ASSIGNED -> PICKED_UP -> DELIVERED`, plus guarded transitions to terminal states `CANCELLED` and `FAILED`, and driver-drop recovery (`PARTNER_ASSIGNED -> SEARCHING_PARTNER`).
2. **Immutable Audit Trail & Guard Enforcement:** Record every state change in an append-only `OrderAuditLog` with actor, reason, and timestamp; reject illegal jumps (e.g., `DELIVERED -> CANCELLED` or `CREATED -> PICKED_UP`) deterministically.
3. **Pluggable Partner Matching & Batching:** Query nearby eligible couriers via `GeoIndex` and rank candidates using swappable `MatchingStrategy` implementations (Nearest Available vs. Multi-Factor Weighted Score with batching eligibility).
4. **Expiring Dispatch Offers & Re-Dispatch:** Emit time-bounded `DispatchOffer` leases (e.g., 15s TTL) to top-ranked partners; automatically expire unanswered offers and re-dispatch to the next candidate without manual intervention.
5. **Idempotent Updates & Async Domain Events:** Safely deduplicate retried client/webhook actions (accept, pickup, cancel) and publish ordered domain events (`OrderStateChanged`, `PartnerAssigned`, `OfferExpired`) to downstream observers.

### Non-Functional Requirements & Concurrency Invariants
| Dimension | Target / Invariant |
| :--- | :--- |
| **Linearizability (Per Entity Pair)** | An order can have **at most one** active assigned partner; a partner's `activeOrderIds.size()` can **never** exceed `maxCapacity`. |
| **Deadlock & Livelock Freedom** | Zero cyclic lock waits across all concurrent API, webhook, and TTL expiry threads via strict canonical lock ordering. |
| **Lock Discipline** | Zero external I/O, network calls, or observer callbacks executed while holding entity locks; sub-millisecond critical sections. |
| **Idempotency** | Replaying any mutating command with the same `idempotencyKey` returns the exact prior `TransitionResult` with zero duplicate side effects. |
| **Extensibility (OCP)** | Adding a new matching heuristic, transition guard, or downstream event listener requires zero edits to core dispatch locking logic. |
| **Testability** | Time-dependent offer TTLs and aging boosts depend on an injected `java.time.Clock` for deterministic unit and concurrency tests. |

### Out of Scope
- Distributed multi-region consensus, Kafka provisioning, or DB sharding (we cover mapping these JVM locks to distributed Postgres/Redis primitives in Section 9).
- Turn-by-turn GPS routing, map rendering, ML ETA training, payment settlement, and push-notification gateways (abstracted behind `GeoIndex` and `DomainEventPublisher`).

---

## 3. Core Entities, Key Interfaces & Class Diagram

To keep concurrency localized and business rules cleanly decoupled, we separate **mutable aggregates** (`Order`, `DeliveryPartner`, `DispatchOffer`), **pure policy engines** (`StateTransitionEngine`, `MatchingStrategy`), and **infrastructure boundaries** (`GeoIndex`, `DomainEventPublisher`, `IdempotencyStore`).

```text
+------------------------------------------------------------------------+
|                            DispatchService                             |
| - transitionEngine : StateTransitionEngine                             |
| - matchingStrategy : MatchingStrategy                                  |
| - geoIndex         : GeoIndex                                          |
| - eventPublisher   : DomainEventPublisher                              |
| - idempotencyStore : IdempotencyStore                                  |
| - scheduler        : ScheduledExecutorService                          |
+------------------------------------------------------------------------+
      |               |                |                  |
      v               v                v                  v
+------------+ +-------------+ +---------------+ +----------------------+
|   Order    | |StateTrans.  | |<<interface>>  | |<<interface>>         |
|------------| |Engine       | |MatchingStrat. | |DomainEventPublisher  |
|-id: String | |-------------| |---------------| |----------------------|
|-state      | |-rules:      | |+rank(order,   | |+publish(DomainEvent) |
|-partnerId  | |  EnumMap    | |  candidates)  | +----------------------+
|-version    | |+transition()| +-------+-------+            |
|-auditLog   | +-------------+         |                    v
|-lock: Lock |        |         +------+------+   +--------------------+
+-----+------+        |         |             |   |<<interface>>       |
      |               v         v             v   |DomainEventListener |
      |     +--------------+ +--------+ +-------+ +--------------------+
      |     |OrderAuditLog | |Nearest | |Multi- |
      |     | (immutable)  | |Avail.  | |Factor | +--------------------+
      |     +--------------+ |Strat.  | |Strat. | |<<interface>>       |
      v                      +--------+ +-------+ |GeoIndex            |
+----------------+                                |--------------------|
| DispatchOffer  |                                |+updateLoc(id, loc) |
|----------------|                                |+findNearby(loc, r) |
|-offerId        |   references    +------------+ +--------------------+
|-orderId        | --------------> | Delivery   |
|-partnerId      |                 | Partner    |
|-status:Atomic  |                 |------------|
|-expiresAt      |                 |-partnerId  |
+----------------+                 |-status     |
                                   |-location   |
                                   |-vehicle    |
                                   |-rating     |
                                   |-activeOrds |
                                   |-maxCap     |
                                   |-lock: Lock |
                                   +------------+
```

### Core Entity & Boundary Responsibilities
| Component | Responsibility & Ownership | Concurrency Primitives |
| :--- | :--- | :--- |
| **`Order`** | Aggregate root holding `OrderState`, pickup/dropoff `Location`, `assignedPartnerId`, `excludedPartnerIds`, `reassignmentCount`, and immutable `List<OrderAuditLog>`. | Dedicated `ReentrantLock` (`lock`) + monotonic `long version`. |
| **`DeliveryPartner`** | Aggregate root holding `PartnerStatus` (`AVAILABLE`, `BUSY`, `OFFLINE`), live `Location`, `VehicleType`, `rating`, `maxCapacity`, and `Set<String> activeOrderIds`. | Dedicated `ReentrantLock` (`lock`); `volatile Location` for lock-free geo reads. |
| **`DispatchOffer`** | Short-lived lease binding `(orderId, partnerId)` until `expiresAt`. Prevents double-acceptance and cleanly arbitrates accept-vs-timeout races. | Lock-free `AtomicReference<OfferStatus>` (`PENDING -> ACCEPTED | DECLINED | EXPIRED | REVOKED`). |
| **`StateTransitionEngine`** | Stateless, table-driven FSM validator. Holds allowed `(from -> to)` edges, `Predicate` guards, and pre/post hooks; appends immutable `OrderAuditLog`. | Immutable `EnumMap` built at startup (zero lock contention on lookup). |
| **`MatchingStrategy`** | Pure stateless scorer ranking candidate partners returned by `GeoIndex`. Easily hot-swapped per city, peak hour, or A/B experiment. | Stateless & thread-safe (reads immutable snapshots of partner attributes). |
| **`GeoIndex`** | Spatial index mapping grid cells (Geohash / H3 cells or QuadTree) to partner IDs for fast radius queries without scanning all couriers. | `ConcurrentHashMap<String, Set<String>>` (cell -> partners) + `ConcurrentHashMap<String, Location>`. |
| **`DomainEventPublisher`** | Decouples core state transitions from side effects (push notifications, billing, analytics). Executes listeners strictly **outside** entity locks. | Per-`orderId` striped `ExecutorService` preserving event order per order. |

### Design Patterns Applied (and Why Each Exists)
- **Table-Driven State Machine (EnumMap + Rule Registry):** Replaces fragile `if/else` spaghetti with a declarative transition matrix. Every legal edge explicitly declares its **guard** and **hooks**, making illegal transitions structurally impossible to sneak in.
- **Strategy Pattern (`MatchingStrategy`):** Isolates ranking heuristics (nearest vs. weighted multi-factor vs. batching) from dispatch orchestration so product teams can tune scoring weights without touching lock-ordering code.
- **Observer / Pub-Sub (`DomainEventPublisher`):** Keeps `DispatchService` free of direct dependencies on notifications, billing, or telemetry—and ensures slow downstream consumers never stall dispatch locks.
- **Value Object / Immutability (`OrderAuditLog`, `Location`, `DomainEvent`):** Java `record` types eliminate defensive copying and guarantee audit entries can never be tampered with after creation.
- **Dependency Inversion (`Clock`, `GeoIndex`, `IdempotencyStore`):** Allows swapping in-memory maps for Redis/PostGIS in production while injecting a mutable `Clock` for deterministic, zero-sleep concurrency tests.

---

## 4. Deep Dive 1: Strict Table-Driven Order State Machine

With our entities in place, the first wall a naive delivery service hits is **state corruption**: a late webhook marks a `CANCELLED` order as `PICKED_UP`, or a frantic customer taps "Cancel" three seconds after the driver clicks "Delivered." To make illegal jumps impossible, `Order.setState()` is package-private and **only** callable through `StateTransitionEngine.transition(...)` while the caller holds `Order`'s lock.

```text
                       +-----------+
                       |  CREATED  |-------------------+
                       +-----+-----+                   |
                             | confirm()               | cancel()
                             v                         | [guard: pre-prep]
                       +-----------+                   |
                       | CONFIRMED |-------------------+
                       +-----+-----+                   |
                             | startSearch()           | cancel()
                             v                         v
              +------> +-------------------+     +-----------+
              |        | SEARCHING_PARTNER |---->| CANCELLED | (Terminal)
  driverDrop()|        +-----+-------+-----+     +-----------+
  [guard:     |              |       |                 ^
   before     | assign()     |       | maxAttempts     | cancel()
   pickup]    |              |       | exhausted       | [hook: release
              |              v       v                 |  partner cap]
              |    +------------------+  +--------+    |
              +----| PARTNER_ASSIGNED |  | FAILED |    |
                   +---------+--------+  +--------+    |
                             |            ^   (Term.)  |
                             | pickup()   |            |
                             v            |            |
                       +-----------+      |            |
                       | PICKED_UP |------+            |
                       +-----+-----+  deliveryFail()   |
                             |        (damaged/no-show)|
                             | deliver()               |
                             v                         |
                       +-----------+                   |
                       | DELIVERED |--- X (BLOCKED!) --+
                       +-----------+    (Terminal: zero outgoing edges)
```

### Declarative Transition Matrix (Guards & Hooks)
Every valid `(fromState, toState)` pair is registered in an immutable `Map<OrderState, Map<OrderState, TransitionRule>>`. Any pair absent from the table immediately throws `IllegalStateTransitionException`.

| From State | To State | Guard Condition (`Predicate`) | Transition Hook (Side Effect / Domain Event) |
| :--- | :--- | :--- | :--- |
| `CREATED` | `CONFIRMED` | Payment authorized & merchant accepted | Emit `OrderConfirmedEvent` |
| `CONFIRMED` | `SEARCHING_PARTNER` | Valid pickup/dropoff coords | Trigger `DispatchService.dispatch(orderId)` |
| `SEARCHING_PARTNER` | `PARTNER_ASSIGNED` | `partner != null && partner.canAccept(order)` | Bind `partnerId`, revoke competing offers, emit `PartnerAssignedEvent` |
| `SEARCHING_PARTNER` | `FAILED` | `dispatchAttempts >= maxAttempts` | Trigger refund workflow, emit `OrderFailedEvent` |
| `PARTNER_ASSIGNED` | `SEARCHING_PARTNER` | `actor == ASSIGNED_PARTNER` (pre-pickup drop) | Release partner load, add to `excludedPartnerIds`, increment `reassignmentCount`, re-dispatch |
| `PARTNER_ASSIGNED` | `PICKED_UP` | `actor == ASSIGNED_PARTNER` & OTP/scan verified | Freeze cancellation (no self-serve cancel past here), emit `OrderPickedUpEvent` |
| `PICKED_UP` | `DELIVERED` | `actor == ASSIGNED_PARTNER` & proof-of-delivery | Release partner load, emit `OrderDeliveredEvent` |
| `PICKED_UP` | `FAILED` | Unrecoverable incident (damaged / unreachable) | Release partner load, emit `OrderFailedEvent` |
| `CREATED / CONFIRMED / SEARCHING_PARTNER` | `CANCELLED` | Customer or Merchant initiated | Revoke any `PENDING` dispatch offers, emit `OrderCancelledEvent` |
| `PARTNER_ASSIGNED` | `CANCELLED` | Customer/Admin cancel (cancellation fee policy) | Release partner load, notify driver immediately, emit `OrderCancelledEvent` |
| `DELIVERED / CANCELLED / FAILED` | *Any State* | **Always Rejected** (empty outgoing map) | Throw `IllegalStateTransitionException` (e.g., blocks `DELIVERED -> CANCELLED`) |

### Immutable Audit Trail (`OrderAuditLog`)
Every successful transition atomically appends an immutable `OrderAuditLog` record inside the same `Order` lock before returning:
`(auditId, orderId, fromState, toState, actorId, actorRole, reason, idempotencyKey, occurredAt)`.
Because the list is exposed externally only via `Collections.unmodifiableList(...)`, customer support, fraud investigations, and partner payout disputes can replay the exact timeline of any order with zero ambiguity.

---

## 5. Deep Dive 2: Pluggable Matching Strategy & Spatial Indexing

Once an order enters `SEARCHING_PARTNER`, `DispatchService` queries `GeoIndex.findNearby(order.pickupLocation, radiusKm)` to pull a bounded candidate set (typically expanding rings: `2 km -> 5 km -> 10 km`) rather than scanning all online drivers. Next, it delegates ranking to `MatchingStrategy`.

### Trade-Off Matrix: Matching Algorithms
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Nearest Available (`NearestAvailableStrategy`)** | Trivial `O(k log k)` sort by Haversine distance; minimal CPU; ultra-low dispatch latency. | Ignores vehicle fit (sends bicycle for 20kg grocery order), ignores low-rated couriers, misses profitable multi-order batching. | Low-density launches, fallback during peak CPU degradation. |
| **B. Multi-Factor Weighted Score (`MultiFactorWeightedStrategy`)** | Balances proximity, rating, vehicle capacity fit, batching synergy, and order wait-age starvation boost; tunable weights via config. | Greedy per-order assignment (can miss global optimum when 50 orders arrive in the same second). | **Chosen Default** (Best latency-vs-quality trade-off for real-time LLD). |
| **C. Global Batch Matching (Hungarian / Min-Cost Flow every 5s)** | Minimizes fleet-wide deadhead distance during dinner rush. | Adds 3–5s artificial wait latency; `O(N^3)` complexity; harder to couple with instant per-order interactive offers. | Mega-scale peak-hour batching engine (Uber Eats / DoorDash dispatch optimizer). |

### Concrete Multi-Factor Scoring & Batching Eligibility
Before scoring, candidates pass a fast **hard eligibility filter**:
1. `partner.status != OFFLINE` and `!order.excludedPartnerIds.contains(partner.id)`.
2. `partner.vehicleType.canCarry(order.weightKg, order.volumeClass)` (e.g., `BIKE` cannot carry `XL_GROCERY`).
3. **Capacity & Batching Eligibility Check:**
   - If `activeOrderIds.isEmpty()` -> eligible as fresh pickup.
   - If `0 < activeOrderIds.size() < maxCapacity` -> eligible for **batching** *only if* `order.batchingAllowed == true`, the partner's active orders are compatible (e.g., same merchant or pickup detour `<= 0.8 km`, dropoff bearing aligned within `45 deg`), and SLA slack permits the extra stop.

For every eligible candidate, `MultiFactorWeightedStrategy` computes a normalized score in `[0.0, 1.0]`:

```text
score(order, partner) =
    0.45 * distanceScore(distKm, maxRadiusKm)  // 1.0 - (dist / maxRadius)
  + 0.20 * ratingScore(partner.rating)         // (rating - 1.0) / 4.0
  + 0.15 * capacityFitScore(partner, order)    // prefers exact vehicle fit
  + 0.20 * batchSynergyScore(partner, order)   // bonus if co-located pickup
```

> **Why `capacityFitScore` matters:** Assigning a cargo van to a single coffee order wastes scarce high-capacity supply when a nearby scooter is 100m further away. Scoring exact-fit vehicles higher preserves vans for large orders.

---

## 6. Deep Dive 3: Race-Condition-Free Two-Entity Atomic Assignment

Scoring candidates is the easy part; **committing the match under concurrency** is where systems break. Consider three real-world race conditions firing in the same millisecond:

1. **Accept vs. Cancel Race:** Driver A taps "Accept" on Offer 1 at the exact millisecond the Customer taps "Cancel" on Order 1. If `acceptOffer` updates `Partner A` to `BUSY` before noticing `Order 1` was cancelled, Driver A becomes a **zombie courier** stuck on a dead order.
2. **Double-Claim Race:** Order 1 and Order 2 both see Driver A (`maxCapacity = 1`) as `AVAILABLE` in `GeoIndex` and simultaneously attempt to assign Driver A. Without synchronized capacity verification, Driver A ends up assigned to **two** orders simultaneously.
3. **AB-BA Deadlock:** Thread 1 (`acceptOffer`) locks `Order 1` then tries to lock `Partner A`, while Thread 2 (`partnerGoOffline` or `acceptOffer` coded inconsistently) locks `Partner A` then tries to lock `Order 1`. Both threads freeze permanently.

### Trade-Off Matrix: Concurrency Control Models
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Coarse Global Lock (`synchronized` on `DispatchService`)** | Impossible to deadlock; trivial reasoning. | Serializes all orders city-wide; throughput collapses under high concurrency. | Toy prototypes only. |
| **B. Optimistic CAS Only (No Locks)** | Non-blocking for single-entity mutations. | Cannot atomically mutate *two* independent objects (`Order` + `Partner`) without complex multi-word CAS or compensation rollbacks. | Single-aggregate counters/offers. |
| **C. Deterministic Ordered Locking (`Order -> Partner`) + CAS Offer Lease** | Deadlock-free by construction; parallelizes across disjoint `(Order, Partner)` pairs; clean atomic multi-entity invariant checks; fast offer TTL arbitration. | Requires strict team discipline to never acquire an `Order` lock while holding a `Partner` lock. | **Chosen Approach** (Production JVM LLD gold standard). |
| **D. Single-Threaded Partitioned Actor (Sharded by Geo-Zone)** | Lock-free inside a zone partition. | Cross-zone orders (pickup in Zone A, driver in Zone B) still require distributed saga/locking. | Geo-sharded distributed dispatch services. |

### Concrete Mechanics: The 3-Layer Safety Protocol

**Layer 1 — Strict Canonical Lock Hierarchy (Zero Deadlocks):**
Define a global partial order over lock classes:
**`Lock(Order)` ALWAYS precedes `Lock(Partner)`.**
- Any operation touching both entities (`acceptOffer`, `cancelOrder`, `driverDropOff`, `markDelivered`) **must** acquire `order.lock` first, inspect `order.assignedPartnerId` (or the offer's `partnerId`), and only then acquire `partner.lock`.
- Any operation touching *only* `DeliveryPartner` (`updateLocation`, `goOffline`, `goOnline`) acquires **only** `partner.lock` and is strictly forbidden from ever acquiring any `order.lock`.
- Because no edge in the wait-for graph can ever point from `Partner -> Order`, **cyclic deadlocks are mathematically impossible**. (If an operation ever needed two orders—e.g., merging a batch—we sort by `orderId.compareTo()` first.)

**Layer 2 — Lock-Free CAS Offer Lease (`DispatchOffer`) + Re-Verification:**
Before touching locks during an offer response or timeout, `DispatchOffer.status` (`AtomicReference<OfferStatus>`) acts as a fast single-winner gate (`PENDING -> ACCEPTED` vs `PENDING -> EXPIRED`).
However, CAS on the offer alone is *not* enough—the order could have been cancelled right before the driver tapped Accept! So `acceptOffer` executes:
1. Acquire `Order` lock -> acquire `Partner` lock (strict hierarchy).
2. Re-check **all three invariants** inside the critical section:
   - `order.getState() == OrderState.SEARCHING_PARTNER`
   - `partner.canAccept(order)` (still `ONLINE` and `activeOrders.size() < maxCapacity`)
   - `offer.tryTransition(PENDING, ACCEPTED)` (CAS succeeds and `clock.instant().isBefore(offer.expiresAt)`)
3. If all three hold: invoke `StateTransitionEngine` (`SEARCHING_PARTNER -> PARTNER_ASSIGNED`), add `orderId` to `partner.activeOrderIds`, revoke any sibling pending offers for `orderId`, and collect domain events.
4. Release `Partner` lock -> release `Order` lock -> **publish events outside locks**.

```text
Thread 1: Driver A accepts Offer 1        Thread 2: Customer cancels Order 1
----------------------------------        ----------------------------------
1. lock(Order 1)  [ACQUIRED]              1. lock(Order 1)  [BLOCKS waiting]
2. lock(Partner A)[ACQUIRED]                             |
3. Verify Order == SEARCHING_PARTNER (OK)                |
4. Verify Partner.canAccept(O1) (OK)                     |
5. CAS Offer1: PENDING->ACCEPTED (WIN!)                  |
6. Transition O1 -> PARTNER_ASSIGNED                     |
7. Partner A.addActiveOrder(O1)                          |
8. unlock(Partner A), unlock(Order 1)                    |
9. Publish PartnerAssignedEvent (async)                  v
                                          2. lock(Order 1)  [ACQUIRED]
                                          3. Sees state == PARTNER_ASSIGNED!
                                          4. lock(Partner A)[ACQUIRED]
                                          5. Transition O1 -> CANCELLED
                                          6. Partner A.removeActiveOrder(O1)
                                          7. unlock(Partner A), unlock(O1)
                                          8. Publish OrderCancelledEvent
```
Notice how clean the reverse interleaving is too: if Thread 2 acquires `Order 1` first, it transitions `O1 -> CANCELLED` and marks `Offer 1` `REVOKED`. When Thread 1 enters `Order 1`, it immediately sees `state == CANCELLED` and fails fast with `OrderAlreadyCancelledException`—Partner A is never touched!

**Layer 3 — Offer TTL Timeout, Re-Dispatch & Starvation Prevention:**
- When `dispatch(orderId)` sends `Offer 1` to Driver A (`TTL = 15s`), it schedules `onOfferTimeout(offerId)` on a `ScheduledExecutorService`.
- When 15s elapses, `onOfferTimeout` runs `offer.tryTransition(PENDING, EXPIRED)`. If Driver A already accepted at 14.9s, the CAS returns `false` and the timeout exits immediately as a safe no-op.
- If expiry wins, `onOfferTimeout` locks `Order`, verifies it is still `SEARCHING_PARTNER`, adds `partnerId` to `order.excludedPartnerIds`, increments `dispatchAttempts`, and either dispatches to the next ranked candidate or transitions `SEARCHING_PARTNER -> FAILED` once `maxAttempts` is reached.
- **Preventing Starvation:** (1) Critical sections do zero I/O so locks are held for microseconds (`ReentrantLock(false)` avoids fairness throughput penalties while keeping wait queues tiny). (2) Every re-dispatch widens the `GeoIndex` search radius (`2km -> 5km -> 10km`) and adds an **aging priority boost** (`min(0.25, waitSeconds / 240.0)`) so orders waiting longer outrank freshly arrived orders when competing for scarce couriers.

---

## 7. Deep Dive 4: Idempotent Webhooks, Lock-Free Events & Edge Cases

### Idempotent Command & Webhook Handling
Mobile driver apps on flaky cellular networks and merchant POS webhooks routinely retry the exact same HTTP request 2–3 times. Without idempotency, the second `POST /orders/123/pickup` fails with `IllegalStateTransitionException (PICKED_UP -> PICKED_UP)`, causing confusing errors on the driver's screen or duplicate payouts.
- Every state-mutating call carries a caller-supplied `idempotencyKey` (e.g., `"pickup:ord_123:drv_42"`).
- Inside `Order`'s lock, we check `idempotencyStore.get(key)`. If present, we immediately return the cached `TransitionResult` **without** re-running guards, hooks, audit inserts, or event publishing.
- Because the check and store happen inside the `Order` lock, two simultaneous retries of the exact same webhook are cleanly serialized: the first executes and caches, the second returns the cached result.

### Lock-Free Ordered Observer Emission
A subtle deadlock and latency bug in LLD interviews is calling `eventPublisher.publish(event)` *inside* `order.lock`. If a slow listener (e.g., billing webhook or analytics flush) blocks—or worse, calls back into `DispatchService.getOrder()`—you stall the entire dispatch loop or self-deadlock.
- **Rule:** Accumulate `List<DomainEvent>` in a local variable during the locked critical section; publish them in a `finally`/post-unlock block strictly **after** releasing `partner.lock` and `order.lock`.
- **Preserving Per-Order Event Order:** Publishing onto a naive multi-threaded `ExecutorService` can deliver `OrderDeliveredEvent` before `OrderPickedUpEvent` to downstream consumers! Solve this with a **Striped Executor**: hash `Math.abs(orderId.hashCode()) % numStripes` to a fixed array of single-threaded executors so events for the *same* order execute strictly FIFO, while different orders scale across all CPU cores.

### Critical Edge Cases & How Our Design Handles Them
| Edge Case | What Breaks Naively | Clean LLD Resolution |
| :--- | :--- | :--- |
| **Driver Drops Off Mid-Pickup** | Order stays stuck in `PARTNER_ASSIGNED` forever, or re-assigns right back to the same driver who just dropped it. | Guarded transition `PARTNER_ASSIGNED -> SEARCHING_PARTNER` (strictly blocked once `PICKED_UP`!). Under `Lock(Order) -> Lock(Partner)`, detach partner, decrement `activeOrderIds`, add driver to `order.excludedPartnerIds`, bump `reassignmentCount`, and trigger immediate high-priority re-dispatch. |
| **Partial Batching Cancellation** | Driver holds Order 1 + Order 2 (`activeOrders = 2`). Customer 1 cancels -> naive code resets driver to `AVAILABLE` and wipes Order 2! | `DeliveryPartner` tracks a `Set<String> activeOrderIds` (not a single `currentOrderId` field!). Cancelling Order 1 removes *only* `O1`; `activeOrderIds` drops from 2 -> 1, leaving Order 2 intact and partner `BUSY` (still eligible for new batching if `< maxCapacity`). |
| **Driver Goes Offline While Offer Is Pending** | Driver taps "Go Offline" while an unanswered offer sits on their screen; then accidental stale tap sends "Accept." | `goOffline()` acquires `Lock(Partner)` and flips `status = OFFLINE`. When `acceptOffer()` acquires `Lock(Order) -> Lock(Partner)`, `partner.canAccept(order)` sees `OFFLINE`, revokes the offer, and triggers re-dispatch. |
| **Late TTL Timer Firing After Acceptance** | GC pause delays the 15s timeout task until second 18, after the driver accepted at second 14. | `offer.tryTransition(PENDING, EXPIRED)` fails CAS because status is already `ACCEPTED`; timer exits immediately with zero lock acquisition. |

---

## 8. Clean Thread-Safe Java Code Skeleton

The skeleton below captures the complete, production-ready core: enum-driven FSM with guards/hooks/audit log, pluggable multi-factor matching, canonical `Order -> Partner` lock ordering, CAS offer leases with TTL re-dispatch, idempotency, and striped post-lock event publishing.

```java
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.*;

// === 1. Domain Enums & Immutable Value Objects ===
enum OrderState { CREATED, CONFIRMED, SEARCHING_PARTNER, PARTNER_ASSIGNED, PICKED_UP, DELIVERED, CANCELLED, FAILED }
enum PartnerStatus { AVAILABLE, BUSY, OFFLINE }
enum OfferStatus   { PENDING, ACCEPTED, DECLINED, EXPIRED, REVOKED }
enum VehicleType   {
    BIKE(10.0), SCOOTER(20.0), CAR(60.0);
    final double maxWeightKg;
    VehicleType(double w) { this.maxWeightKg = w; }
    boolean canCarry(double kg) { return kg <= maxWeightKg; }
}
record Location(double lat, double lng) {
    double distanceKm(Location o) {
        double dLat = Math.toRadians(o.lat - lat), dLng = Math.toRadians(o.lng - lng);
        double a = Math.pow(Math.sin(dLat / 2), 2) + Math.cos(Math.toRadians(lat))
                 * Math.cos(Math.toRadians(o.lat)) * Math.pow(Math.sin(dLng / 2), 2);
        return 6371.0 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
record OrderAuditLog(String id, String orderId, OrderState from, OrderState to, String actorId, String reason, Instant at) {}
record DomainEvent(String id, String orderId, String type, Map<String, Object> payload, Instant at) {}
record TransitionContext(Order order, DeliveryPartner partner, String actorId, String reason, Instant now) {}
record TransitionResult(String orderId, OrderState state, long version) {}

// === 2. Core Aggregates (Per-Entity Fine-Grained Locks) ===
final class Order {
    final String orderId;
    final Location pickup, dropoff;
    final double weightKg;
    final boolean batchingAllowed;
    final Instant createdAt;
    final ReentrantLock lock = new ReentrantLock();
    private OrderState state = OrderState.CREATED;
    private String assignedPartnerId;
    private long version = 0;
    private int dispatchAttempts = 0;
    private final Set<String> excludedPartnerIds = new HashSet<>();
    private final List<OrderAuditLog> auditLogs = new ArrayList<>();

    Order(String id, Location pickup, Location dropoff, double kg, boolean batch, Instant at) {
        this.orderId = id; this.pickup = pickup; this.dropoff = dropoff;
        this.weightKg = kg; this.batchingAllowed = batch; this.createdAt = at;
    }
    OrderState getState() { return state; }
    String getAssignedPartnerId() { return assignedPartnerId; }
    long getVersion() { return version; }
    int incrementDispatchAttempts() { return ++dispatchAttempts; }
    Set<String> getExcludedPartnerIds() { return excludedPartnerIds; }
    List<OrderAuditLog> getAuditLogs() { return Collections.unmodifiableList(auditLogs); }
    // Package-private: ONLY mutated by StateTransitionEngine while Order.lock is held
    void applyTransition(OrderState next, String partnerId, OrderAuditLog log) {
        this.state = next; this.assignedPartnerId = partnerId; this.version++; this.auditLogs.add(log);
    }
}

final class DeliveryPartner {
    final String partnerId;
    final VehicleType vehicleType;
    final int maxCapacity;
    final double rating;
    final ReentrantLock lock = new ReentrantLock();
    private volatile Location location;
    private PartnerStatus status = PartnerStatus.AVAILABLE;
    private final Set<String> activeOrderIds = new HashSet<>();

    DeliveryPartner(String id, VehicleType vt, int maxCap, double rating, Location loc) {
        this.partnerId = id; this.vehicleType = vt;
        this.maxCapacity = maxCap; this.rating = rating; this.location = loc;
    }
    Location getLocation() { return location; }
    void updateLocation(Location loc) { this.location = loc; } // Lock-free volatile write
    int activeLoad() { return activeOrderIds.size(); }
    boolean canAccept(Order o) { // Caller MUST hold Partner.lock
        return status != PartnerStatus.OFFLINE && vehicleType.canCarry(o.weightKg)
            && activeOrderIds.size() < maxCapacity && (activeOrderIds.isEmpty() || o.batchingAllowed);
    }
    void assignOrder(String id) {
        activeOrderIds.add(id);
        status = activeOrderIds.size() >= maxCapacity ? PartnerStatus.BUSY : PartnerStatus.AVAILABLE;
    }
    void releaseOrder(String id) {
        activeOrderIds.remove(id); // Preserves co-batched sibling orders!
        if (status != PartnerStatus.OFFLINE && activeOrderIds.size() < maxCapacity) status = PartnerStatus.AVAILABLE;
    }
    void goOffline() { // Never acquires Order.lock -> deadlock-free
        lock.lock(); try { status = PartnerStatus.OFFLINE; } finally { lock.unlock(); }
    }
}

final class DispatchOffer {
    final String offerId, orderId, partnerId;
    final Instant expiresAt;
    private final AtomicReference<OfferStatus> status = new AtomicReference<>(OfferStatus.PENDING);
    DispatchOffer(String offerId, String orderId, String partnerId, Instant expiresAt) {
        this.offerId = offerId; this.orderId = orderId; this.partnerId = partnerId; this.expiresAt = expiresAt;
    }
    boolean tryTransition(OfferStatus expected, OfferStatus target) { return status.compareAndSet(expected, target); }
}

// === 3. Strict Table-Driven Order State Machine ===
final class StateTransitionEngine {
    record Rule(Predicate<TransitionContext> guard, Consumer<TransitionContext> hook) {}
    private final Map<OrderState, Map<OrderState, Rule>> table = new EnumMap<>(OrderState.class);

    StateTransitionEngine() {
        for (OrderState s : OrderState.values()) table.put(s, new EnumMap<>(OrderState.class));
        reg(OrderState.CREATED, OrderState.CONFIRMED, c -> true, c -> {});
        reg(OrderState.CONFIRMED, OrderState.SEARCHING_PARTNER, c -> true, c -> {});
        reg(OrderState.SEARCHING_PARTNER, OrderState.PARTNER_ASSIGNED,
            c -> c.partner() != null && c.partner().canAccept(c.order()),
            c -> c.partner().assignOrder(c.order().orderId));
        reg(OrderState.PARTNER_ASSIGNED, OrderState.SEARCHING_PARTNER, // Mid-pickup drop-off
            c -> c.actorId().equals(c.order().getAssignedPartnerId()),
            c -> { c.partner().releaseOrder(c.order().orderId); c.order().getExcludedPartnerIds().add(c.partner().partnerId); });
        reg(OrderState.PARTNER_ASSIGNED, OrderState.PICKED_UP, c -> c.actorId().equals(c.order().getAssignedPartnerId()), c -> {});
        reg(OrderState.PICKED_UP, OrderState.DELIVERED,
            c -> c.actorId().equals(c.order().getAssignedPartnerId()), c -> c.partner().releaseOrder(c.order().orderId));
        reg(OrderState.SEARCHING_PARTNER, OrderState.FAILED, c -> true, c -> {});
        reg(OrderState.PICKED_UP, OrderState.FAILED, c -> true, c -> { if (c.partner() != null) c.partner().releaseOrder(c.order().orderId); });
        for (OrderState s : List.of(OrderState.CREATED, OrderState.CONFIRMED, OrderState.SEARCHING_PARTNER, OrderState.PARTNER_ASSIGNED))
            reg(s, OrderState.CANCELLED, c -> true, c -> { if (c.partner() != null) c.partner().releaseOrder(c.order().orderId); });
        // DELIVERED, CANCELLED, FAILED have ZERO outgoing rules (blocks DELIVERED -> CANCELLED)
    }

    private void reg(OrderState f, OrderState t, Predicate<TransitionContext> g, Consumer<TransitionContext> h) {
        table.get(f).put(t, new Rule(g, h));
    }
    // Precondition: caller holds Order.lock (and Partner.lock when partner != null)
    DomainEvent transition(TransitionContext ctx, OrderState target) {
        Order o = ctx.order();
        OrderState from = o.getState();
        Rule rule = table.get(from).get(target);
        if (rule == null) throw new IllegalStateException("Illegal jump: " + from + " -> " + target);
        if (!rule.guard().test(ctx)) throw new IllegalStateException("Guard rejected: " + from + " -> " + target);
        rule.hook().accept(ctx);
        String nextPid = (target == OrderState.PARTNER_ASSIGNED || target == OrderState.PICKED_UP)
            ? (ctx.partner() != null ? ctx.partner().partnerId : o.getAssignedPartnerId()) : null;
        o.applyTransition(target, nextPid, new OrderAuditLog(
            UUID.randomUUID().toString(), o.orderId, from, target, ctx.actorId(), ctx.reason(), ctx.now()));
        return new DomainEvent(UUID.randomUUID().toString(), o.orderId,
            "ORDER_" + target.name(), Map.of("from", from.name(), "to", target.name()), ctx.now());
    }
}

// === 4. Pluggable Matching Strategy, GeoIndex & Striped Event Publisher ===
interface GeoIndex { List<DeliveryPartner> findNearby(Location center, double radiusKm); }
interface MatchingStrategy { List<DeliveryPartner> rank(Order o, List<DeliveryPartner> cands, Instant now); }
interface DomainEventPublisher { void subscribe(Consumer<DomainEvent> l); void publish(DomainEvent e); }

final class NearestAvailableStrategy implements MatchingStrategy {
    public List<DeliveryPartner> rank(Order o, List<DeliveryPartner> cands, Instant now) {
        return cands.stream()
            .filter(p -> !o.getExcludedPartnerIds().contains(p.partnerId) && p.vehicleType.canCarry(o.weightKg))
            .sorted(Comparator.comparingDouble(p -> p.getLocation().distanceKm(o.pickup))).toList();
    }
}

final class MultiFactorWeightedStrategy implements MatchingStrategy {
    private final double maxRadiusKm;
    MultiFactorWeightedStrategy(double maxRadiusKm) { this.maxRadiusKm = maxRadiusKm; }
    public List<DeliveryPartner> rank(Order o, List<DeliveryPartner> cands, Instant now) {
        double aging = Math.min(0.25, Duration.between(o.createdAt, now).toSeconds() / 240.0);
        return cands.stream()
            .filter(p -> !o.getExcludedPartnerIds().contains(p.partnerId) && p.vehicleType.canCarry(o.weightKg))
            .sorted(Comparator.comparingDouble((DeliveryPartner p) -> -score(o, p, aging))).toList();
    }
    private double score(Order o, DeliveryPartner p, double aging) {
        double dist  = 1.0 - Math.min(maxRadiusKm, p.getLocation().distanceKm(o.pickup)) / maxRadiusKm;
        double batch = (o.batchingAllowed && p.activeLoad() > 0) ? 0.85 : 0.40;
        return 0.45 * dist + 0.20 * ((p.rating - 1.0) / 4.0)
             + 0.15 * (o.weightKg / p.vehicleType.maxWeightKg) + 0.20 * batch + aging;
    }
}

final class StripedEventPublisher implements DomainEventPublisher {
    private final ExecutorService[] stripes;
    private final CopyOnWriteArrayList<Consumer<DomainEvent>> listeners = new CopyOnWriteArrayList<>();
    StripedEventPublisher(int n) {
        this.stripes = new ExecutorService[n];
        for (int i = 0; i < n; i++) stripes[i] = Executors.newSingleThreadExecutor();
    }
    public void subscribe(Consumer<DomainEvent> l) { listeners.add(l); }
    public void publish(DomainEvent e) { // FIFO per orderId, strictly post-unlock
        stripes[Math.floorMod(e.orderId().hashCode(), stripes.length)]
            .execute(() -> listeners.forEach(l -> l.accept(e)));
    }
}

// === 5. Race-Condition-Free DispatchService (Ordered Locks + CAS Offer + TTL) ===
final class DispatchService {
    private static final int MAX_ATTEMPTS = 5;
    private static final Duration OFFER_TTL = Duration.ofSeconds(15);
    private final Map<String, Order> orders = new ConcurrentHashMap<>();
    private final Map<String, DeliveryPartner> partners = new ConcurrentHashMap<>();
    private final Map<String, DispatchOffer> offers = new ConcurrentHashMap<>();
    private final Map<String, TransitionResult> idempotency = new ConcurrentHashMap<>();
    private final StateTransitionEngine fsm;
    private final MatchingStrategy strategy;
    private final GeoIndex geoIndex;
    private final DomainEventPublisher publisher;
    private final ScheduledExecutorService scheduler;
    private final Clock clock;

    DispatchService(StateTransitionEngine fsm, MatchingStrategy strategy, GeoIndex geo,
                    DomainEventPublisher pub, ScheduledExecutorService sched, Clock clock) {
        this.fsm = fsm; this.strategy = strategy; this.geoIndex = geo;
        this.publisher = pub; this.scheduler = sched; this.clock = clock;
    }

    public TransitionResult acceptOffer(String offerId, String partnerId, String idemKey) {
        DispatchOffer offer = Objects.requireNonNull(offers.get(offerId));
        return withCanonicalLocks(offer.orderId, partnerId, idemKey, (order, partner, now) -> {
            // Verify Order + Partner invariants BEFORE claiming CAS lease on offer!
            if (order.getState() != OrderState.SEARCHING_PARTNER || !partner.canAccept(order))
                throw new IllegalStateException("Order unassignable or partner unavailable");
            if (now.isAfter(offer.expiresAt) || !offer.tryTransition(OfferStatus.PENDING, OfferStatus.ACCEPTED))
                throw new IllegalStateException("Offer expired or already claimed");
            return fsm.transition(new TransitionContext(order, partner, partnerId, "ACCEPTED", now), OrderState.PARTNER_ASSIGNED);
        });
    }

    public TransitionResult cancelOrder(String orderId, String actorId, String reason, String idemKey) {
        return withCanonicalLocks(orderId, null, idemKey, (order, partner, now) -> {
            DomainEvent ev = fsm.transition(new TransitionContext(order, partner, actorId, reason, now), OrderState.CANCELLED);
            offers.values().stream().filter(o -> o.orderId.equals(orderId))
                  .forEach(o -> o.tryTransition(OfferStatus.PENDING, OfferStatus.REVOKED));
            return ev;
        });
    }

    public TransitionResult driverDropOff(String orderId, String partnerId, String reason, String idemKey) {
        TransitionResult res = withCanonicalLocks(orderId, null, idemKey, (order, partner, now) ->
            fsm.transition(new TransitionContext(order, partner, partnerId, reason, now), OrderState.SEARCHING_PARTNER));
        dispatchNext(orderId); // Immediate re-dispatch outside lock
        return res;
    }

    @FunctionalInterface interface LockedAction { DomainEvent run(Order o, DeliveryPartner p, Instant now); }
    // Enforces CANONICAL LOCK ORDER (Order FIRST -> Partner SECOND), idempotency, & post-lock emit
    private TransitionResult withCanonicalLocks(String orderId, String explicitPartnerId, String idemKey, LockedAction action) {
        Order order = Objects.requireNonNull(orders.get(orderId));
        DomainEvent event = null;
        order.lock.lock();
        try {
            TransitionResult cached = idempotency.get(idemKey);
            if (cached != null) return cached;
            String pid = explicitPartnerId != null ? explicitPartnerId : order.getAssignedPartnerId();
            DeliveryPartner partner = pid != null ? partners.get(pid) : null;
            if (partner != null) partner.lock.lock();
            try {
                event = action.run(order, partner, clock.instant());
                TransitionResult res = new TransitionResult(order.orderId, order.getState(), order.getVersion());
                idempotency.put(idemKey, res);
                return res;
            } finally { if (partner != null) partner.lock.unlock(); }
        } finally {
            order.lock.unlock();
            if (event != null) publisher.publish(event);
        }
    }

    public void dispatchNext(String orderId) {
        Order order = Objects.requireNonNull(orders.get(orderId));
        List<DeliveryPartner> nearby = geoIndex.findNearby(order.pickup, 5.0); // Outside lock
        DomainEvent failEvent = null;
        order.lock.lock();
        try {
            if (order.getState() != OrderState.SEARCHING_PARTNER) return;
            if (order.incrementDispatchAttempts() > MAX_ATTEMPTS) {
                failEvent = fsm.transition(new TransitionContext(order, null, "SYSTEM", "MAX_ATTEMPTS", clock.instant()), OrderState.FAILED);
                return;
            }
            List<DeliveryPartner> ranked = strategy.rank(order, nearby, clock.instant());
            if (ranked.isEmpty()) return;
            DispatchOffer offer = new DispatchOffer(UUID.randomUUID().toString(), orderId, ranked.get(0).partnerId, clock.instant().plus(OFFER_TTL));
            offers.put(offer.offerId, offer);
            scheduler.schedule(() -> onOfferTimeout(offer.offerId), OFFER_TTL.toMillis(), TimeUnit.MILLISECONDS);
        } finally {
            order.lock.unlock();
            if (failEvent != null) publisher.publish(failEvent);
        }
    }

    private void onOfferTimeout(String offerId) {
        DispatchOffer offer = offers.get(offerId);
        if (offer == null || !offer.tryTransition(OfferStatus.PENDING, OfferStatus.EXPIRED)) return;
        Order order = orders.get(offer.orderId);
        boolean redispatch = false;
        order.lock.lock();
        try {
            if (order.getState() == OrderState.SEARCHING_PARTNER) {
                order.getExcludedPartnerIds().add(offer.partnerId);
                redispatch = true;
            }
        } finally { order.lock.unlock(); }
        if (redispatch) dispatchNext(offer.orderId);
    }
}
```

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: Your `orders` and `idempotencyCache` maps grow forever in memory—how do you prevent OOM and lock leaks in production?**
> Evict terminal orders (`DELIVERED`, `CANCELLED`, `FAILED`) and expired `DispatchOffer`s from the hot in-memory `ConcurrentHashMap` via a bounded TTL cache (e.g., Caffeine with `expireAfterWrite` after flushing the immutable `OrderAuditLog` to persistent storage). Because `ReentrantLock` lives on the `Order` object itself, once the terminal order is evicted and no thread holds a reference, GC reclaims the lock cleanly without manual lock-pool bookkeeping.

**Q2: How does this single-JVM design translate to a multi-node distributed service behind a load balancer?**
> The exact same concurrency invariants map 1:1 to storage primitives: replace `Order.lock -> Partner.lock` with a single-shard DB transaction using `SELECT ... FOR UPDATE` in canonical row order (or Redis Lua/Redlock leases ordered by `orderId` then `partnerId`), replace `DispatchOffer` CAS with `UPDATE dispatch_offers SET status='ACCEPTED' WHERE offer_id=? AND status='PENDING' AND expires_at > NOW()`, and replace `StripedEventPublisher` with a **Transactional Outbox** publishing to Kafka partitioned by `order_id`.

**Q3: `GeoIndex` receives 50,000 GPS pings/second while dispatch threads read nearby drivers—how do you keep it lock-free and fast?**
> Partition space into fixed H3 hexagons (resolution 8, ~0.7 km edge) backed by `ConcurrentHashMap<Long, Set<String>>` (`cell -> partnerIds`) and `ConcurrentHashMap<String, PartnerCell>` (`partnerId -> currentCell`). When a driver pings inside the same cell (95% of updates), only their `volatile Location` updates—zero structural map mutation! Only cell-boundary crossings remove from the old cell set and add to the new cell set, making radius queries lock-free set unions across the center cell and its 6–18 neighbor rings.

**Q4: What if 20 simultaneous orders all rank Driver A as `#1` and flood Driver A with 20 concurrent offers?**
> Add a **soft-hold / inflight offer cap** (`AtomicInteger pendingOfferCount`) on `DeliveryPartner` (e.g., max 1 concurrent pending offer per driver). `dispatchNext` atomically increments `pendingOfferCount` (via CAS loop capped at `1`) before issuing the offer, and decrements it on accept, decline, expire, or revoke. Other concurrent orders immediately skip Driver A and offer to `#2`, eliminating offer storms and driver UI thrashing.

**Q5: How do you deterministically unit-test the Accept-vs-Cancel race and Offer TTL expiry without flaky `Thread.sleep()` calls?**
> Inject a controllable `MutableClock` and a synchronous `ScheduledExecutorService` stub so TTL expiry tests advance time by 15s and trigger `onOfferTimeout` deterministically in `< 1ms`. For the Accept-vs-Cancel concurrency test, spawn two threads synchronized on a `CountDownLatch` / `CyclicBarrier` across 1,000 iterations and assert the global post-condition invariant on every run: either `(order == CANCELLED && partner.activeLoad() == 0)` OR `(order == PARTNER_ASSIGNED && partner.activeLoad() == 1)`—never a zombie partner or thrown deadlock.

**Q6: How do you guarantee a downstream observer (like Billing) never misses an event if the JVM crashes right after `order.lock.unlock()`?**
> In a pure in-memory JVM service, post-lock emission has a tiny crash window between state mutation and event delivery. To close it in production, write the `DomainEvent` into an **Outbox table** inside the same DB transaction as the state transition and `OrderAuditLog` insert; a background relay (or Debezium CDC) tails the outbox with at-least-once delivery, while consumers deduplicate via `event.eventId()`.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key LLD & Concurrency Decision |
| :--- | :--- |
| **Core Aggregates** | `Order` (per-order `ReentrantLock`, immutable `OrderAuditLog`), `DeliveryPartner` (per-partner `ReentrantLock`, `Set<String> activeOrderIds`, `maxCapacity`), `DispatchOffer` (`AtomicReference<OfferStatus>` + `expiresAt`). |
| **State Machine** | Table-driven `EnumMap` (`StateTransitionEngine`) with explicit `Predicate` guards & transition hooks; terminal states (`DELIVERED`, `CANCELLED`, `FAILED`) have **zero outgoing edges**, blocking illegal jumps like `DELIVERED -> CANCELLED`. |
| **Matching Engine** | Pluggable `MatchingStrategy` over `GeoIndex` (H3 / Geohash cells): swap `NearestAvailableStrategy` vs. `MultiFactorWeightedStrategy` (distance + rating + vehicle capacity fit + batching synergy + starvation aging boost). |
| **Deadlock-Free Locking** | **Strict Canonical Lock Order:** ALWAYS `Lock(Order)` -> `Lock(Partner)`. Partner-only ops (`goOffline`, `updateLocation`) never acquire `Order` locks -> acyclic wait-for graph. |
| **Race Arbitration** | Combine ordered locks with **CAS on `DispatchOffer`** (`PENDING -> ACCEPTED | EXPIRED | REVOKED`) + re-verify `Order.state` & `Partner.canAccept()` inside the critical section. |
| **TTL & Re-Dispatch** | Scheduled timeout runs lock-free CAS `PENDING -> EXPIRED` (safe no-op if already accepted), adds driver to `excludedPartnerIds`, and re-dispatches up to `MAX_ATTEMPTS` before transitioning to `FAILED`. |
| **Idempotency & Events** | Check/store `idempotencyKey` inside `Order.lock`; emit `DomainEvent`s **strictly after lock release** via a **Striped Executor** (`hash(orderId) % N`) for FIFO ordering per order. |
| **Key Edge Cases** | **Mid-pickup drop-off:** guarded `PARTNER_ASSIGNED -> SEARCHING_PARTNER` (blocked after `PICKED_UP`), excludes dropping driver. **Partial batching:** remove only cancelled `orderId` from `activeOrderIds` without disrupting co-batched orders. |
