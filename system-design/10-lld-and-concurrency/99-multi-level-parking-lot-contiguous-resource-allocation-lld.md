# Design a Multi-Level Parking Lot & Contiguous Resource Allocation System

> **Target Context:** OOD & Concurrency LLD (Microsoft, Walmart, Adobe, Amazon, Rubrik)

---

## 1. Problem Overview & Core Design Tensions

On the surface, a Multi-Level Parking Lot looks like a textbook Object-Oriented Design warm-up: cars enter, take a ticket, park, pay, and leave. At Staff level, however, this problem is a disguised **Concurrent Resource Allocator**—structurally identical to a memory allocator (`malloc`/buddy system), a cinema seat-block reservation engine, or a rack-aware GPU/compute cluster scheduler. The moment you introduce **multiple concurrent gates**, **heterogeneous spot types**, and **large vehicles (buses/trucks/RVs) requiring `K` contiguous adjacent spots**, naive object models collapse under race conditions, deadlocks, `O(N)` scans, and external fragmentation.

Three core engineering tensions drive every design decision in this guide:

1. **Point Allocation vs. Contiguous Multi-Spot Allocation (`O(log N)` vs. Fragmentation):** Single-spot vehicles (cars, motorcycles) want the *nearest free spot to their entry gate* (`O(log N)` via a min-heap). Multi-spot vehicles (buses needing `K = 5` adjacent spots on the same row) cannot use a flat min-heap—scanning spots linearly takes `O(N)` under lock, and random single-car placements shatter large contiguous runs into unusable 1- or 2-spot fragments.
2. **Multi-Gate Concurrency vs. Deadlock & Contention:** When Gate A and Gate B admit vehicles simultaneously—racing for the very last EV spot or overlapping spots `[3..7]` and `[5..6]`—a single global lock on `ParkingLot` destroys throughput, while naive per-spot locking invites deadlocks and phantom reads.
3. **Domain Policy Churn vs. Clean Encapsulation:** Real parking facilities constantly layer new rules—nearest-gate vs. best-fit placement, hourly + weekend surge + EV kWh metering + early-bird caps, and live floor LED display boards—without mutating core allocation primitives or stalling gate latency on slow hardware I/O.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Multi-Level Spatial Hierarchy:** Model a `ParkingLot` containing multiple `Floor`s, each divided into physical `Row`s of ordered `ParkingSpot`s typed as `COMPACT`, `REGULAR`, `LARGE`, `EV`, or `HANDICAPPED`.
2. **Single & Contiguous `K`-Spot Allocation:** Assign 1 compatible spot to standard vehicles (`MOTORCYCLE`, `CAR`, `EV_CAR`, `VAN`) and **`K` contiguous adjacent spots within a single row** to oversized vehicles (`BUS` -> `K = 5`, `TRUCK` -> `K = 3`).
3. **Pluggable Placement & Composable Pricing:** Swap allocation policies at runtime (`NearestEntranceStrategy` vs. `BestFitContiguousStrategy`) and compose layered fee rules (`Hourly`, `WeekendSurge`, `EvKwhMetering`, `EarlyBirdCap`, `LostTicketFee`).
4. **Concurrent Multi-Gate Entry & Exit:** Support multiple `EntryGate` and `ExitGate` terminals operating in parallel—issuing `Ticket`s, validating payments with idempotency, releasing/coalescing freed spots, and lifting barriers.
5. **Real-Time Floor & Entrance Display Boards:** Broadcast live available counts per `SpotType` and maximum contiguous free run per floor to lobby LED boards without blocking gate transactions.

### Non-Functional Requirements (LLD & Concurrency SLOs)
| Dimension | Target / Guarantee |
| :--- | :--- |
| **Correctness (Safety)** | **Zero double-booking**: no spot may ever belong to two active tickets simultaneously; contiguous `K`-spot reservations are all-or-nothing atomic. |
| **Liveness** | **Deadlock-free** under arbitrary concurrent gate traffic; **starvation-free** for oversized (`K > 1`) vehicles during sustained single-car inflow. |
| **Algorithmic Complexity** | Single-spot alloc/free: **`O(log N)`**; Contiguous `K`-spot alloc/free + coalescing: **`O(log N)`** (Segment Tree) or **`O(log M)`** (Interval Tree, `M <= N/2`). |
| **Concurrency Scaling** | Lock contention scoped strictly to a single `Row` (or `(Floor, SpotType)` partition), allowing parallel entries across floors and rows. |
| **Extensibility (SOLID)** | Adding a new `VehicleType`, `PricingRule`, `AllocationStrategy`, or `DisplayBoard` requires zero edits to `ParkingLot` core orchestration (Open-Closed). |
| **Physical Fault Tolerance** | Graceful handling of lost tickets, exit payment failures, sensor mismatches, and tailgating without corrupting in-memory availability state. |

### Out of Scope
- Distributed multi-region database sharding or geo-replicated billing clusters (this is an in-process LLD & concurrency design, though we cover local WAL/persistence durability hooks).
- Card-network payment clearing and PCI vault internals (abstracted behind an idempotent `PaymentProcessor` interface).
- Computer-vision License Plate Recognition (LPR) model training (abstracted behind a `GateSensor` / `LprCamera` boundary).

---

## 3. Core Entities & ASCII Class Diagram

A clean spatial hierarchy (`ParkingLot -> Floor -> Row -> ParkingSpot`) is critical because **contiguity is a property of a `Row`**, not an arbitrary set of spots on a floor. Separating `Row` from `Floor` gives us a natural concurrency shard and lets each row own its contiguous free-run index.

### Entity Ownership Boundaries
- **`ParkingLot` (Facade / Coordinator):** Owns `Floor`s, `EntryGate`s, `ExitGate`s, active ticket registry (`ConcurrentHashMap<String, Ticket>`), and plate index (`ConcurrentHashMap<String, Ticket>`). Delegates placement, pricing, and event broadcast to injected interfaces.
- **`Floor` & `Row`:** Each `Row` holds an ordered array of `ParkingSpot`s (`0..rowSize-1`), a per-row `ReentrantLock`, and a **`ContiguousRowAllocator`** index supporting `O(log N)` contiguous allocation and coalescing.
- **`ParkingSpot`:** Holds immutable identity (`spotId`, `floorId`, `rowId`, `index`), `SpotType`, optional `EvChargerMeter`, and an `AtomicReference<SpotState>` (`AVAILABLE`, `RESERVED`, `OCCUPIED`, `OUT_OF_SERVICE`).
- **`Vehicle`:** Immutable value object created via `VehicleFactory` carrying `licensePlate`, `VehicleType`, `requiredContiguousSpots` (`1` for car, `5` for bus), and ordered compatible `SpotType` preferences.
- **`Ticket`:** Tracks `ticketId`, `licensePlate`, assigned `List<ParkingSpot>`, `entryTime`, `exitTime`, `TicketStatus` (`ACTIVE`, `PAYMENT_PENDING`, `PAID`, `EXITED`, `LOST_SETTLED`), and optional EV `kWhConsumed`.
- **`EntryGate` / `ExitGate`:** Thin physical terminal controllers with coordinates `(floorId, x, y)` (used for distance ranking), interacting with `ParkingLot`, `PaymentProcessor`, and physical barrier/LPR sensors.

### ASCII Class Diagram

```text
+------------------------------------------------------------------------+
|                         ParkingLot (Facade)                            |
| - floors: List<Floor>                - activeTickets: Map<ID, Ticket>  |
| - allocStrategy: SpotAllocStrategy   - pricing: PricingStrategy        |
| - observers: CopyOnWriteArrayList<AvailabilityObserver>                |
+-----------------------------------+------------------------------------+
        | 1..*                      | uses                       | notifies
        v                           v                            v
+-------+-----------+   +-----------+------------+   +-----------+-------+
|      Floor        |   | <<interface>>          |   | <<interface>>     |
| - floorId: int    |   | SpotAllocationStrategy |   | AvailabilityObs.  |
| - rows: List<Row> |   | + allocate(lot,gate,v) |   | + onChange(snap)  |
+-------+-----------+   +-----------+------------+   +-----------+-------+
        | 1..*                      ^                            ^
        v                   +-------+--------+                   |
+-------+-----------+       |                |         +---------+-------+
|        Row        |  +----+-----+   +------+------+  | DisplayBoard    |
| - rowId: int      |  | Nearest  |   | BestFit     |  | (Entrance/Floor)|
| - lock: ReentLock |  | GateHeap |   | Contiguous  |  +-----------------+
| - index: BlockIdx |  +----------+   +-------------+
+-------+-----------+
        | 1..* (ordered 0..N-1)
        v
+-------+-----------+      assignedTo (1..K)       +---------------------+
|   ParkingSpot     |<-----------------------------+       Ticket        |
| - spotId: String  |                              | - ticketId: String  |
| - type: SpotType  |      +----------------+      | - vehicle: Vehicle  |
| - state: Atomic   |      | <<interface>>  |      | - spots: List<Spot> |
+-------------------+      | PricingStrategy|      | - status: Status    |
                           +-------+--------+      +----------+----------+
+-------------------+              ^                          | paidBy
|   EntryGate /     |      +-------+--------+                 v
|   ExitGate        |      |                |      +---------------------+
| - gateId, coords  |  +---+----+   +-------+----+ |      Payment        |
| - lpr, barrier    |  | Base   |   | Decorator  | | - idempotencyKey    |
+-------------------+  | Hourly |   | (Wknd/EV)  | | - amountMinor, stat |
                       +--------+   +------------+ +---------------------+
```

---

## 4. Key Interfaces & Design Patterns Applied

Design patterns in an LLD interview should never feel bolted on—each pattern must eliminate a concrete maintenance or concurrency pain point.

| Pattern | Component | Concrete Problem It Solves (What Breaks Without It) |
| :--- | :--- | :--- |
| **Strategy** | `SpotAllocationStrategy` | Swaps `NearestEntranceStrategy` (min-heap per gate) and `BestFitContiguousStrategy` (interval/segment tree) without `if/else` sprawl inside `ParkingLot`. |
| **Strategy + Decorator** | `PricingStrategy` + `PricingDecorator` | Composes arbitrary fee modifiers (`BaseHourly` + `WeekendSurge` + `EvKwhMetering` + `EarlyBirdCap`) dynamically, avoiding `2^N` subclass explosion. |
| **Observer (Async)** | `AvailabilityObserver` -> `DisplayBoard` | Decouples floor/entrance LED boards and mobile occupancy APIs from core allocation; notifications fire *after* releasing row locks so slow display hardware never stalls gates. |
| **Factory** | `VehicleFactory` & `SpotFactory` | Encapsulates vehicle-to-spot compatibility rules (`BUS -> K=5, LARGE`, `EV_CAR -> K=1, EV`) and charger initialization in one place. |
| **State Guards** | `SpotState` & `TicketStatus` | Enforces legal monotonic transitions (`AVAILABLE -> RESERVED -> OCCUPIED -> AVAILABLE`) via CAS/lock guards, stopping double-frees and double-exits. |

### Core Contracts

```java
public interface SpotAllocationStrategy {
    /** Atomically reserves K contiguous compatible spots (K=1 for standard cars). */
    Optional<List<ParkingSpot>> allocate(ParkingLot lot, EntryGate gate, Vehicle vehicle);
}

public interface PricingStrategy {
    /** Returns fee in integer minor units (cents) — never floating-point! */
    long calculateFeeMinor(Ticket ticket, Instant exitTime);
}

public interface AvailabilityObserver {
    /** Called asynchronously OUTSIDE allocation locks with a versioned snapshot. */
    void onAvailabilityChanged(FloorAvailabilitySnapshot snapshot);
}

public interface PaymentProcessor {
    PaymentResult charge(String idempotencyKey, long amountMinor, PaymentMethod method);
}
```

> **Why integer minor units (`long` cents)?** Just like financial ledgers, parking fees with EV kWh rates, surge multipliers, and local sales tax suffer rounding drift under `double`. Computing in integer cents with banker's rounding keeps receipts and settlement reports exact.

---

## 5. Deep Dive 1: Contiguous Multi-Spot Allocation in `O(log N)`

### The Bottleneck & Failure Scenario
For single-spot cars (`K = 1`), giving each `EntryGate` a min-heap (`PriorityQueue`) ordered by walking distance from that gate finds the closest free spot in `O(log N)`. Now introduce a **tour bus needing `K = 5` contiguous `LARGE` spots** (or a distributed training job needing `K = 8` contiguous GPUs on one NVLink switch).

A min-heap is blind to adjacency: popping spots `[0, 2, 4, 6, 8]` gives you 5 free spots that a bus physically cannot park in. A naive fallback—scanning every row's `boolean[]` array linearly—runs in **`O(N)` per request** while holding locks, and first-fit placement without gap awareness causes severe **external fragmentation** (e.g., 50 free spots scattered as 1- and 2-spot gaps, forcing you to reject a 5-spot bus even when the lot is half empty).

### Trade-Off Matrix: Contiguous Allocation Data Structures

| Approach | Alloc Time | Free + Coalesce | Fragmentation | Best Fit |
| :--- | :--- | :--- | :--- | :--- |
| **A. Linear Scan (`boolean[]` / `BitSet`)** | `O(N)` (`O(N/64)` w/ bitmask) | `O(1)` | Poor (First-Fit) | Tiny rows (`<= 64` spots where 1 `long` word fits in CPU register). |
| **B. Buddy Allocator (Power-of-2 Splits)** | `O(log N)` | `O(log N)` | **High internal** (`K=5` wastes 3 spots in an 8-block!) | OS page allocators; unacceptable for parking bays (`K=3` or `5`). |
| **C. Segment Tree (Max-Contiguous-Run)** | **`O(log N)`** | **`O(log N)`** (auto-merged) | Moderate (Leftmost First-Fit) | Guaranteed worst-case `O(log N)` first-fit & instant max-run query per row. |
| **D. Dual-Indexed Interval Free-List (`TreeMap` + `TreeSet`)** | **`O(log M)`** (`M` = free runs) | **`O(log M)`** (exact neighbor merge) | **Minimal (Best-Fit)** — fills tightest fitting gap! | **Chosen Primary** for rows; pair with Segment Tree if leftmost-fit is preferred. |

### Concrete Mechanics: How Both `O(log N)` Designs Work

#### Option 1 (Chosen for Anti-Fragmentation): Dual-Indexed Interval Free-List (`O(log M)`)
Each `Row` tracks maximal contiguous free intervals `[start, len]` in **two synchronized balanced BSTs** under the row's lock:
1. **`byStart`: `TreeMap<Integer, Integer>`** (`startIdx -> length`): Enables `O(log M)` neighbor lookup (`floorEntry` and `ceilingEntry`) on exit so freed blocks coalesce immediately with adjacent left and right free intervals.
2. **`bySize`: `TreeSet<FreeBlock>`** ordered by `(length ASC, startIdx ASC)`: Enables `O(log M)` **Best-Fit** lookup via `bySize.ceiling(new FreeBlock(K, 0))`—finding the *smallest* contiguous run of length `>= K` so large runs stay intact for future buses!

```text
Row (10 spots: 0..9). Spots [0..1] free, [2..4] BUS, [5..6] free, [7..9] CARs
  byStart: { 0 -> len 2,  5 -> len 2 }
  bySize : [ (len=2, start=0), (len=2, start=5) ]

1) BUS exits -> releases [2..4] (start=2, len=3):
   - Check left neighbor  floorEntry(2)   -> (0, len=2). 0 + 2 == 2! MERGE!
   - Check right neighbor ceilingEntry(2) -> (5, len=2). 2 + 3 == 5! MERGE!
   - Remove (0,2) and (5,2) from both trees; insert coalesced (0, len=7):

   Before: [ F ][ F ][ X  X  X ][ F ][ F ][ X ][ X ][ X ]
             0    1    2  3  4    5    6    7    8    9
   After : [ F    F    F    F    F    F    F ][ X ][ X ][ X ]
             0.............................6    7    8    9

   byStart: { 0 -> len 7 }     bySize: [ (len=7, start=0) ]   (O(log M)!)

2) Next TRUCK arrives (K=3):
   - bySize.ceiling(len=3, start=0) -> finds (len=7, start=0) in O(log M)
   - Allocates [0..2], splits remainder (start=3, len=4) back into both trees.
```

#### Option 2 (Alternative): Max-Contiguous-Run Segment Tree (`O(log N)`)
When you prefer **Leftmost-Fit** (closest to the row's entrance aisle) or need constant-time `maxContiguousFree()` queries across arbitrary sub-ranges, store a Segment Tree over `0..N-1`. Every internal node `u` maintains `(pref, suff, best, len)` merged from children `(L, R)`:
- `u.pref = (L.pref == L.len) ? L.len + R.pref : L.pref`
- `u.suff = (R.suff == R.len) ? R.len + L.suff : R.suff`
- `u.best = max(L.best, R.best, L.suff + R.pref)`

```text
Segment Tree (Row of 8 spots: [F F X F F F F X], querying K=4)
                      [0..7]: pref=2, suff=0, best=4
                     /                              \
       [0..3]: pref=2,suff=1,best=2     [4..7]: pref=3,suff=0,best=3
       /                \               /                \
  [0..1]:FF(2,2,2)  [2..3]:XF(0,1,1)  [4..5]:FF(2,2,2)  [6..7]:FX(1,0,1)

Query findLeftmost(K=4) at root [0..7]:
  1. L.best (2) < 4  -> cannot fit entirely inside left child [0..3].
  2. L.suff (1) + R.pref (3) == 4 >= 4!
     -> Crosses midpoint! Start index = mid - L.suff + 1 = 3 - 1 + 1 = 3.
  3. Returns [3..6] in O(log N)! Range-update [3..6] = OCCUPIED in O(log N).
```

> **Preventing Single Cars from Fragmenting Bus Rows:** Even with Best-Fit inside a row, letting standard `CAR`s freely park inside `LARGE` rows will shred contiguous capacity. We enforce a **Zone-Tiered Allocation Policy**:
> 1. Standard vehicles (`K = 1`) allocate from their native `COMPACT`/`REGULAR` rows using per-gate `NearestEntrance` min-heaps first.
> 2. Only when native rows are 100% full may a car spill over into a `LARGE` row—and when spilling over, it MUST use **Best-Fit** (`bySize.ceiling(1)`) so it fills isolated 1-spot gaps rather than splitting a pristine 10-spot bus run in half!

---

## 6. Deep Dive 2: Multi-Gate Concurrency, Deadlock & Starvation Freedom

### The Bottleneck & Failure Scenario
Imagine a stadium garage at 6:55 PM with **8 Entry Gates** running concurrently:
- **Race 1 (Last-Spot Double-Booking):** Car A hits Gate 1 and Car B hits Gate 2 at the exact same millisecond when only **1 `EV` spot** remains on Floor 2. Without atomic reservation, both gates read `spot.isFree() == true`, print two tickets for `F2-R1-S04`, and lift both barriers.
- **Race 2 (Contiguous Overlap & Deadlock):** Bus A (`K = 5`) scans Row 3 left-to-right trying to lock spots `0 -> 1 -> 2 -> 3 -> 4`, while Truck B (`K = 3`) scans right-to-left locking `4 -> 3 -> 2`. Both hold partial locks and **deadlock permanently**.
- **Race 3 (Display Board I/O Stall & Stale Overwrite):** If `enter()` synchronously pushes HTTP/RS-485 updates to physical floor LED signs *while holding the row lock*, a 500ms display glitch stalls every car behind that row. Conversely, firing async events without version numbers lets an older count (`free=5`) overwrite a newer count (`free=4`) on the board.

### Trade-Off Matrix: Concurrency Control

| Approach | Throughput | Deadlock Risk | Multi-Spot Atomicity | Best Fit |
| :--- | :--- | :--- | :--- | :--- |
| **A. Global `ParkingLot` Lock** | Poor (1 gate at a time across entire garage) | None | Trivial | Toy single-gate demos only. |
| **B. Per-Spot Fine-Grained Locks** | High for `K=1` | **High** unless strictly sorted + phantom reads on range scan | Awkward (must re-verify gaps after locking) | Single-spot systems without contiguous runs. |
| **C. Lock-Free CAS per Spot (`AtomicReference`)** | Very high for `K=1` | None (livelock risk for `K > 1`) | **Hard** (requires rollback loops or multi-word CAS) | Point allocation (`K=1`) on flat pools. |
| **D. Per-Row `ReentrantLock` + Canonical Lock Ordering + Spot CAS State** | **High** (parallel across all floors & rows) | **Zero** (single row lock per contiguous run; sorted ID if multi-row) | **Exact & atomic** (row index + spots reserved under 1 lock) | **Chosen Approach** (Staff-level balance of speed & safety). |

### Concrete Mechanics

1. **Per-Row Locking Eliminates Multi-Spot Deadlocks by Construction:** Because every contiguous `K`-spot block must lie within a single `Row`, reserving all `K` spots only requires acquiring **one lock** (`row.lock`). Inside that lock, we run pure in-memory `O(log M)` BST operations (`~500 nanoseconds`—zero I/O, zero network calls!), transition each spot `AVAILABLE -> RESERVED` via CAS, and release the lock immediately.
2. **Total Lock Ordering for Any Multi-Row Operation:** If a maintenance tool, global compaction audit, or oversized convoy ever needs to lock multiple rows simultaneously, it MUST acquire locks in strictly ascending canonical order `(floorId, rowId)`. Since a cycle in the wait-for graph is mathematically impossible under a total order, deadlock is eliminated.
3. **Gate A vs. Gate B Racing for the Last Spot (`NearestEntrance` Fast Path):**
   - Each `EntryGate` maintains a pre-sorted list of `(Floor, Row)` candidates ordered by walking distance from that gate (partitioned by `SpotType`).
   - On `enter()`, Gate A and Gate B walk their candidate rows, checking an atomic lock-free hint (`row.maxContiguousFree.get() >= K`) *before* acquiring `row.lock` (avoiding futile lock contention on full rows!).
   - Both see `maxContiguousFree == 1` on `F2-R1` and race for `F2-R1.lock`. Gate A acquires it first, reserves the last EV spot, updates `maxContiguousFree` to `0`, and releases. Gate B acquires the lock 500ns later, re-checks `bySize.ceiling(1) == null` (double-checked locking!), releases cleanly, and falls through to its next nearest candidate row.
4. **Starvation Prevention for Large Vehicles (`K > 1`):**
   - If continuous single-car arrivals spill over into `LARGE` rows, a `BUS` waiting for `K = 5` could starve.
   - We prevent starvation via two layers: (a) **Fair `ReentrantLock(true)`** on `LARGE` rows so waiting buses aren't endlessly barged by new car threads, and (b) **Reserved Contiguous Watermark**—cars may only spill into a `LARGE` row if `row.maxContiguousFree() - 1 >= BUS_RESERVE_MIN (5)` or if a high-water `pendingLargeWaiters` counter is `0`.
5. **Lock-Free, Monotonic Display Board Broadcast:**
   - Each `Floor` maintains an `AtomicLong snapshotVersion` and per-type `AtomicInteger` counters updated when a row allocation commits.
   - *After* releasing `row.lock`, the coordinator dispatches a `FloorAvailabilitySnapshot(floorId, version, freeByType, maxRun)` to a bounded single-threaded executor per `DisplayBoard`. Each board ignores any event with `event.version <= lastAppliedVersion`, guaranteeing eventual consistency with zero lock holding and zero out-of-order flicker.

```text
  Gate A (EV Car)        Row F2-R1 (1 EV free)        Gate B (EV Car)
        |                         |                          |
        |-- peek hint (free=1) -->|                          |
        |                         |<-- peek hint (free=1) ---|
        |-- lock() [WINS] ------->|                          |
        |   bySize.ceiling(1)->S4 |<-- lock() [BLOCKS] ------|
        |   S4: AVAIL -> RESERVED |                          |
        |   maxFree: 1 -> 0       |                          |
        |-- unlock() ------------>|                          |
        |                         |--- [ACQUIRES lock] ----->|
        |-- async notify(v=42)    |    re-check ceiling(1)   |
        |   (OUTSIDE lock!)       |    -> NULL! (no double!) |
        v                         |<-- unlock() -------------|
  [Print Ticket S4]               |                          |-- try next row
```

---

## 7. Deep Dive 3: Real-World Physical Edge Cases & Recovery

In real garages (and Staff interviews), the physical world constantly disagrees with in-memory state. Handling these boundaries cleanly separates a production design from a whiteboard toy.

### Spot & Ticket State Machine

```text
Spot:   [AVAILABLE] --(Gate Alloc)--> [RESERVED (TTL 10m)]
             ^                             |         |
             |      (TTL Expired / Ghost)  |         | (Bay Sensor Trips)
             +<----------------------------+         v
             |                                   [OCCUPIED]
             +<---------(Exit Paid + Bay Empty)------+

Ticket: [ACTIVE] --(Scan at Exit)--> [PAYMENT_PENDING (15m Grace)]
           |                               |               |
           | (Lost Ticket)                 | (Retry OK)    | (Tailgate)
           v                               v               v
     [LOST_SETTLED]                     [PAID]      [TAILGATED_DEBT]
           |                               |
           +---------> [EXITED] <----------+
```

### Handling the Top 5 Physical Failure Modes

| Edge Case | What Goes Wrong Naively | Production-Grade Mitigation |
| :--- | :--- | :--- |
| **1. Lost Ticket at Exit** | Attendant can't look up `ticketId`, can't compute duration, and the spot leaks forever in memory! | Maintain a secondary index `activeByPlate: ConcurrentHashMap<String, Ticket>` populated by entry LPR cameras. Look up by license plate -> compute normal fee + optional lost-ticket admin fee. If LPR failed (muddy plate), apply `LostTicketMaxDailyFee` policy, log supervisor override, and trigger a bay-sensor sweep to clear any unmatched spot. |
| **2. Payment Failure at Exit Gate** | Card declines or POS reader times out; barrier stays shut while cars honk behind; retrying double-charges or rolls over into a new billing hour. | Transition ticket to `PAYMENT_PENDING`, freezing the fee calculation for a **15-minute grace window**. Pass a deterministic `idempotencyKey = "pay:" + ticketId + ":" + attemptNo` to `PaymentProcessor`. **Never release the spot until `PAID` succeeds**; if all payment methods fail, issue a `DEFERRED_INVOICE` (tied to LPR/driver ID) via attendant override to clear the exit lane safely. |
| **3. Ghost Reservation (Took Ticket, Left/Never Parked)** | Car enters, reserves Spot `S4`, immediately u-turns or exits via emergency lane; `S4` stays stuck `RESERVED` forever. | `RESERVED` is a **lease with a TTL (e.g., 10 min)**. A background `ReservationReaper` checks bay occupancy sensors; if a spot remains `RESERVED` past TTL with sensor `EMPTY`, it logs an alert and transitions `RESERVED -> AVAILABLE` (coalescing its interval). |
| **4. Spot Jumper (Parked in Wrong Bay)** | Ticket assigned `S10`, driver parks in `S12` (or parks a gas car in an `EV` bay!). | Bay sensors emit `BayOccupiedEvent(spotId)`. If `spotId` was `AVAILABLE`, mark it `OCCUPIED_UNASSIGNED` (removing it from the row's free interval tree immediately so no other car gets routed there!). Reconcile via LPR/time correlation: if `S10` stays empty past TTL, re-bind ticket to `S12` (if type-compatible) and free `S10`; if parked illegally in `HANDICAPPED`/`EV`, dispatch violation alert. |
| **5. Power Outage / Crash Mid-`enter()`** | In-memory `Row` state is lost on reboot, or gate crashed after reserving spots but before lifting barrier. | Append every `ALLOCATE` and `RELEASE` mutation to a local **Write-Ahead Log (WAL)** / embedded SQLite transaction *before* signaling the barrier arm. On restart, replay active tickets from WAL to rebuild each row's `ContiguousRowAllocator`, then reconcile against live bay sensor states. |

---

## 8. Clean Thread-Safe Java Code Skeleton

The Java 17+ skeleton below implements the core concurrency, `O(log M)` contiguous allocation with left/right coalescing, Decorator pricing, and lock-free Observer broadcast.

```java
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.concurrent.locks.ReentrantLock;

// ==================== 1. DOMAIN ENUMS & ENTITIES ====================

enum SpotType { COMPACT, REGULAR, LARGE, EV, HANDICAPPED }
enum SpotState { AVAILABLE, RESERVED, OCCUPIED, OUT_OF_SERVICE }
enum TicketStatus { ACTIVE, PAYMENT_PENDING, PAID, EXITED, LOST_SETTLED }

enum VehicleType {
    MOTORCYCLE(1, List.of(SpotType.COMPACT, SpotType.REGULAR)),
    CAR(1, List.of(SpotType.REGULAR, SpotType.LARGE)),
    EV_CAR(1, List.of(SpotType.EV, SpotType.REGULAR)),
    VAN(1, List.of(SpotType.LARGE, SpotType.REGULAR)),
    TRUCK(3, List.of(SpotType.LARGE)),
    BUS(5, List.of(SpotType.LARGE));

    final int requiredSpots;
    final List<SpotType> compatibleTypes;
    VehicleType(int k, List<SpotType> types) {
        this.requiredSpots = k;
        this.compatibleTypes = types;
    }
}

record Vehicle(String licensePlate, VehicleType type) {}

final class ParkingSpot {
    final String spotId;
    final int floorId, rowId, index;
    final SpotType type;
    private final AtomicReference<SpotState> state = new AtomicReference<>(SpotState.AVAILABLE);

    ParkingSpot(String spotId, int floorId, int rowId, int index, SpotType type) {
        this.spotId = spotId; this.floorId = floorId;
        this.rowId = rowId;   this.index = index; this.type = type;
    }
    boolean tryReserve() { return state.compareAndSet(SpotState.AVAILABLE, SpotState.RESERVED); }
    void markOccupied()  { state.set(SpotState.OCCUPIED); }
    void release()       { state.set(SpotState.AVAILABLE); }
    SpotState getState() { return state.get(); }
}

final class Ticket {
    final String ticketId;
    final Vehicle vehicle;
    final List<ParkingSpot> spots;
    final Instant entryTime;
    final AtomicReference<TicketStatus> status = new AtomicReference<>(TicketStatus.ACTIVE);
    final AtomicInteger paymentAttempt = new AtomicInteger(0);
    volatile double evKwhConsumed = 0.0;

    Ticket(String id, Vehicle v, List<ParkingSpot> spots, Instant entryTime) {
        this.ticketId = id; this.vehicle = v;
        this.spots = List.copyOf(spots); this.entryTime = entryTime;
    }
}

// ==================== 2. O(log M) CONTIGUOUS ROW ALLOCATOR ====================

/**
 * Thread-safe per-row allocator using Dual-Indexed Interval Free-Lists:
 * - byStart: O(log M) left/right neighbor coalescing on release()
 * - bySize : O(log M) Best-Fit lookup on allocate(k) to minimize fragmentation
 */
final class Row {
    record FreeBlock(int length, int start) implements Comparable<FreeBlock> {
        @Override public int compareTo(FreeBlock o) {
            int cmp = Integer.compare(this.length, o.length);
            return cmp != 0 ? cmp : Integer.compare(this.start, o.start);
        }
    }

    final int floorId, rowId;
    final SpotType rowType;
    private final ParkingSpot[] spots;
    private final ReentrantLock lock;
    private final TreeMap<Integer, Integer> byStart = new TreeMap<>();
    private final TreeSet<FreeBlock> bySize = new TreeSet<>();
    private final AtomicInteger maxFreeHint = new AtomicInteger(); // Lock-free fast reject

    Row(int floorId, int rowId, SpotType rowType, int capacity, boolean fairLock) {
        this.floorId = floorId; this.rowId = rowId; this.rowType = rowType;
        this.lock = new ReentrantLock(fairLock); // fair=true on LARGE rows prevents bus starvation
        this.spots = new ParkingSpot[capacity];
        for (int i = 0; i < capacity; i++) {
            spots[i] = new ParkingSpot("F" + floorId + "-R" + rowId + "-S" + i,
                                       floorId, rowId, i, rowType);
        }
        byStart.put(0, capacity);
        bySize.add(new FreeBlock(capacity, 0));
        maxFreeHint.set(capacity);
    }

    int maxFreeHint() { return maxFreeHint.get(); }

    /** Atomically reserves k contiguous spots using Best-Fit in O(log M). */
    Optional<List<ParkingSpot>> tryAllocateContiguous(int k, boolean preserveBusReserve) {
        if (maxFreeHint.get() < k) return Optional.empty(); // Lock-free fast reject
        lock.lock();
        try {
            FreeBlock best = bySize.ceiling(new FreeBlock(k, 0));
            if (best == null) return Optional.empty();
            // Starvation guard: don't let a 1-spot spillover destroy the last 5-spot bus block
            if (preserveBusReserve && k == 1 && best.length() >= 5 && bySize.size() == 1) {
                return Optional.empty();
            }

            // Remove chosen free block and split remainder (if any)
            bySize.remove(best);
            byStart.remove(best.start());
            int remLen = best.length() - k;
            if (remLen > 0) {
                int remStart = best.start() + k;
                byStart.put(remStart, remLen);
                bySize.add(new FreeBlock(remLen, remStart));
            }

            List<ParkingSpot> allocated = new ArrayList<>(k);
            for (int i = best.start(); i < best.start() + k; i++) {
                if (!spots[i].tryReserve()) {
                    throw new IllegalStateException("Invariant violated on " + spots[i].spotId);
                }
                allocated.add(spots[i]);
            }
            maxFreeHint.set(bySize.isEmpty() ? 0 : bySize.last().length());
            return Optional.of(allocated);
        } finally {
            lock.unlock();
        }
    }

    /** Releases spots [start..start+k-1] and coalesces adjacent free blocks in O(log M). */
    void releaseContiguous(int start, int k) {
        lock.lock();
        try {
            for (int i = start; i < start + k; i++) {
                spots[i].release();
            }
            int mergedStart = start;
            int mergedLen = k;

            // 1. Coalesce with immediate left neighbor if adjacent
            Map.Entry<Integer, Integer> left = byStart.floorEntry(mergedStart);
            if (left != null && left.getKey() + left.getValue() == mergedStart) {
                byStart.remove(left.getKey());
                bySize.remove(new FreeBlock(left.getValue(), left.getKey()));
                mergedStart = left.getKey();
                mergedLen += left.getValue();
            }

            // 2. Coalesce with immediate right neighbor if adjacent
            Map.Entry<Integer, Integer> right = byStart.ceilingEntry(mergedStart);
            if (right != null && mergedStart + mergedLen == right.getKey()) {
                byStart.remove(right.getKey());
                bySize.remove(new FreeBlock(right.getValue(), right.getKey()));
                mergedLen += right.getValue();
            }

            byStart.put(mergedStart, mergedLen);
            bySize.add(new FreeBlock(mergedLen, mergedStart));
            maxFreeHint.set(bySize.last().length());
        } finally {
            lock.unlock();
        }
    }
}

// ==================== 3. STRATEGY & DECORATOR PATTERNS ====================

interface PricingStrategy { long calculateFeeMinor(Ticket ticket, Instant exitTime); }

final class HourlyPricing implements PricingStrategy {
    private final long centsPerHour;
    HourlyPricing(long centsPerHour) { this.centsPerHour = centsPerHour; }
    @Override public long calculateFeeMinor(Ticket t, Instant exit) {
        long minutes = Math.max(1, Duration.between(t.entryTime, exit).toMinutes());
        long hours = (minutes + 59) / 60; // Ceil to nearest hour
        return hours * centsPerHour;
    }
}

abstract class PricingDecorator implements PricingStrategy {
    protected final PricingStrategy wrapped;
    protected PricingDecorator(PricingStrategy wrapped) { this.wrapped = wrapped; }
}

final class WeekendSurgeDecorator extends PricingDecorator {
    private final int multiplierPct; // e.g., 125 for +25%
    WeekendSurgeDecorator(PricingStrategy wrapped, int multiplierPct) {
        super(wrapped); this.multiplierPct = multiplierPct;
    }
    @Override public long calculateFeeMinor(Ticket t, Instant exit) {
        long base = wrapped.calculateFeeMinor(t, exit);
        DayOfWeek day = exit.atZone(ZoneOffset.UTC).getDayOfWeek();
        boolean isWeekend = (day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY);
        return isWeekend ? (base * multiplierPct + 50) / 100 : base;
    }
}

final class EvKwhDecorator extends PricingDecorator {
    private final long centsPerKwh;
    EvKwhDecorator(PricingStrategy wrapped, long centsPerKwh) {
        super(wrapped); this.centsPerKwh = centsPerKwh;
    }
    @Override public long calculateFeeMinor(Ticket t, Instant exit) {
        long energyCents = Math.round(t.evKwhConsumed * centsPerKwh);
        return wrapped.calculateFeeMinor(t, exit) + energyCents;
    }
}

// ==================== 4. LOT COORDINATOR & ASYNC OBSERVER ====================

record FloorSnapshot(int floorId, long version, Map<SpotType, Integer> freeCounts) {}
interface AvailabilityObserver { void onUpdate(FloorSnapshot snapshot); }
interface PaymentProcessor { boolean charge(String idempotencyKey, long amountMinor); }

final class ParkingLot {
    private final Map<Integer, List<Row>> rowsByFloor;
    private final Map<String, List<Row>> gateNearestOrder; // Pre-sorted rows per EntryGate
    private final ConcurrentHashMap<String, Ticket> activeById = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Ticket> activeByPlate = new ConcurrentHashMap<>();
    private final CopyOnWriteArrayList<AvailabilityObserver> observers = new CopyOnWriteArrayList<>();
    private final ExecutorService displayExecutor = Executors.newSingleThreadExecutor();
    private final AtomicLong snapshotSeq = new AtomicLong(0);
    private final PricingStrategy pricing;
    private final PaymentProcessor paymentProcessor;
    private final Clock clock;

    ParkingLot(Map<Integer, List<Row>> rowsByFloor, Map<String, List<Row>> gateNearestOrder,
               PricingStrategy pricing, PaymentProcessor paymentProcessor, Clock clock) {
        this.rowsByFloor = rowsByFloor; this.gateNearestOrder = gateNearestOrder;
        this.pricing = pricing; this.paymentProcessor = paymentProcessor; this.clock = clock;
    }

    /** Multi-gate safe entry: scans nearest candidate rows using lock-free hints + row locks. */
    public Optional<Ticket> enter(String gateId, Vehicle vehicle) {
        int k = vehicle.type().requiredSpots;
        List<Row> candidates = gateNearestOrder.getOrDefault(gateId, List.of());

        for (SpotType preferredType : vehicle.type().compatibleTypes) {
            boolean isSpillover = (preferredType != vehicle.type().compatibleTypes.get(0));
            for (Row row : candidates) {
                if (row.rowType != preferredType) continue;
                Optional<List<ParkingSpot>> reserved = row.tryAllocateContiguous(k, isSpillover);
                if (reserved.isPresent()) {
                    Ticket ticket = new Ticket(UUID.randomUUID().toString(), vehicle,
                                               reserved.get(), clock.instant());
                    activeById.put(ticket.ticketId, ticket);
                    activeByPlate.put(vehicle.licensePlate(), ticket);
                    notifyBoardsAsync(row.floorId); // Strictly OUTSIDE row lock!
                    return Optional.of(ticket);
                }
            }
        }
        return Optional.empty(); // Lot full for this vehicle type / contiguous K
    }

    /** Idempotent exit: charges before releasing spots, coalesces freed contiguous run. */
    public boolean exit(String ticketId) {
        Ticket ticket = activeById.get(ticketId);
        if (ticket == null) return false;
        if (!ticket.status.compareAndSet(TicketStatus.ACTIVE, TicketStatus.PAYMENT_PENDING)) {
            return false; // Already exiting or paid concurrently
        }

        long feeMinor = pricing.calculateFeeMinor(ticket, clock.instant());
        String idempKey = "pay:" + ticket.ticketId + ":" + ticket.paymentAttempt.incrementAndGet();
        if (!paymentProcessor.charge(idempKey, feeMinor)) {
            ticket.status.set(TicketStatus.ACTIVE); // Allow retry within grace period
            return false;
        }

        ticket.status.set(TicketStatus.PAID);
        activeById.remove(ticket.ticketId);
        activeByPlate.remove(ticket.vehicle.licensePlate());

        ParkingSpot first = ticket.spots.get(0);
        Row row = rowsByFloor.get(first.floorId).get(first.rowId);
        row.releaseContiguous(first.index, ticket.spots.size());
        ticket.status.set(TicketStatus.EXITED);
        notifyBoardsAsync(first.floorId);
        return true;
    }

    private void notifyBoardsAsync(int floorId) {
        long ver = snapshotSeq.incrementAndGet();
        displayExecutor.submit(() -> {
            FloorSnapshot snap = new FloorSnapshot(floorId, ver, Map.of()); // Populate counts
            for (AvailabilityObserver obs : observers) obs.onUpdate(snap);
        });
    }
}
```

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: Why use a per-row `ReentrantLock` instead of making contiguous `K`-spot allocation completely lock-free with CAS?**
> Single-spot (`K = 1`) allocation works nicely with lock-free CAS, but atomically claiming `K = 5` adjacent spots with single-word CAS requires reserving spots one by one and rolling back if spot #4 is stolen mid-flight—causing livelock under burst traffic and failing to maintain a consistent `TreeMap`/`SegmentTree` index. A per-row `ReentrantLock` holds the lock for `< 1 microsecond` of pure in-memory BST ops with zero deadlock risk and full parallelism across rows.

**Q2: How do you support 10 Entry Gates at opposite corners of a huge garage so every car gets the spot closest to *its* specific gate?**
> Precompute a static distance table per `EntryGate` at startup (since spots and gates don't move!). For single-spot allocation, either maintain one `TreeSet<ParkingSpot>` / min-heap per gate (lazy-validated via `spot.tryReserve()` on pop, or updated on alloc/release) or pre-sort each gate's candidate `Row` list by walking distance (`gateNearestOrder` in our code above) and use a Segment Tree inside each row that supports `findLeftmost()` vs. `findRightmost()` depending on which end of the row the gate enters!

**Q3: How does this Parking Lot design generalize to a Cloud GPU Scheduler (Slurm/Kubernetes) or OS Memory Allocator?**
> The mapping is 1-to-1: `ParkingLot -> Cluster`, `Floor -> Rack / Availability Zone`, `Row -> NVLink Domain / Memory Arena`, `Spot -> GPU / 4KB Page`, and `Bus (K=5) -> Gang-Scheduled Tensor-Parallel Job`. In OS memory allocators (`jemalloc`/buddy), power-of-2 buddy trees trade internal fragmentation for `O(1)` bit-math coalescing; in GPU/parking systems where `K = 3` or `5` is common and wasting 3 GPUs/bays is unacceptable, our Dual-Indexed Interval Free-List or Segment Tree gives `O(log N)` exact-size allocation with zero internal fragmentation.

**Q4: How would you add online pre-booked reservations (e.g., airport parking booked 3 days in advance) alongside walk-in cars?**
> Split each floor's capacity into a **Walk-In Pool** and a **Reserved Pool** (or dynamically shift capacity watermarks as reservation start times approach). Pre-bookings are indexed by time intervals `[arrivalTime, departureTime]` rather than permanent physical bays until `T - 30 min`, when a background job materializes a concrete `RESERVED` spot (or reserves a guaranteed count quota) so early/late flights don't cause cascading bay collisions.

**Q5: What if an EV driver finishes charging to 100% in 1 hour, then leaves the car plugged in for 6 hours blocking other EVs?**
> Because our pricing uses the **Decorator pattern**, we simply add an `EvIdleFeeDecorator` without touching `ParkingLot` or `HourlyPricing`. When the `EvChargerMeter` emits a `CHARGING_COMPLETE` event at timestamp `t_done`, we store `chargingCompletedAt` on `Ticket` and charge an escalating idle rate (e.g., `$1/min`) after a 15-minute grace period, pushing an instant SMS/app warning at `t_done`.

**Q6: What if a single row has 10,000 slots (e.g., a massive automated warehouse or memory slab) and becomes a concurrency bottleneck?**
> Partition the logical row into fixed-size **segments/shards** (e.g., 256 slots per lock-striped segment) for `K = 1` requests, using a top-level lock-free summary bitmask to route directly to non-full segments. Only when a contiguous request `K` crosses a segment boundary do we acquire the two adjacent segment locks in canonical order `(segId, segId + 1)`—preserving deadlock freedom while multiplying concurrency by 40x.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Hierarchy** | `ParkingLot -> Floor -> Row -> ParkingSpot` (`Row` owns contiguity & lock). |
| **Patterns Applied** | **Strategy** (Placement), **Strategy + Decorator** (Hourly/Weekend/EV/Cap Pricing), **Observer** (Async Versioned Display Boards), **Factory** (Vehicle/Spot rules). |
| **Single-Spot Alloc** | Per-gate pre-sorted rows or distance min-heap -> **`O(log N)`** with zone-tiered spillover. |
| **Contiguous `K`-Spot** | **Dual-Indexed Interval Tree** (`TreeMap` by start for `O(log M)` left/right coalescing + `TreeSet` by `(len, start)` for Best-Fit) OR **Segment Tree** (`O(log N)` leftmost-fit). |
| **Concurrency Model** | **Per-Row `ReentrantLock`** + lock-free `maxFreeHint` fast-reject + `AtomicReference<SpotState>` CAS; canonical `(floorId, rowId)` ordering eliminates deadlocks. |
| **Starvation Guard** | Fair locks (`ReentrantLock(true)`) on `LARGE` rows + Best-Fit spillover + reserved bus block watermark. |
| **Display Boards** | Asynchronous dispatch **outside** row locks with monotonic `version` numbers (no I/O stalls, no stale overwrites). |
| **Physical Edge Cases** | LPR secondary index for lost tickets; idempotent exit payments (`pay:{ticket}:{n}`) + 15m grace; `RESERVED` TTL reaper for ghost cars; local WAL for crash recovery. |
