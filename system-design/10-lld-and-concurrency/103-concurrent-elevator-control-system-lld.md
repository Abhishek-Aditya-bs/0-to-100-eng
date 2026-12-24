# Design a Concurrent Elevator Control System

> **Target Context:** State Machine & LLD (Apple, Amazon, Microsoft, Goldman Sachs)

---

## 1. Problem Overview & Core Concurrency Tensions

A Concurrent Elevator Control System coordinates a bank of independent elevator cars across a multi-story building—from a 12-floor office to a 60-floor skyscraper—simultaneously accepting external **hall calls** (floor + direction, or destination floor in modern skyscrapers) and internal **car button presses** while driving physical motors, doors, and safety sensors in real time. Unlike a standard CRUD service, an elevator controller is a **real-time cyber-physical state machine**: every millisecond of lock contention stalls physical responsiveness, and an illegal state transition (like engaging the motor while doors are ajar) is a life-safety violation.

Three core engineering tensions make this problem a favorite LLD & concurrency interview staple:

1. **Global Dispatch Optimality vs. Deadlock-Free Concurrency:** Choosing the best car for a hall call requires inspecting the current floor, direction, pending stops, and weight load of *every* car in the bank. If the Dispatcher locks all cars simultaneously while car threads concurrently report faults or request re-dispatch, you get lock convoys or classic AB-BA deadlocks.
2. **Throughput Optimization vs. Starvation Prevention:** Greedily serving the nearest floor (`SSTF`) minimizes immediate wait time during light traffic, but under heavy lobby rush it traps a passenger on Floor 42 forever. Conversely, strict fairness (`FCFS`) causes cars to ping-pong wildly across the shaft, destroying throughput.
3. **Normal Scheduling Efficiency vs. Real-Time Safety Preemption:** Physical reality constantly invalidates planned routes—doors detect an obstruction mid-close, passengers overload the cabin, a fire alarm triggers lobby recall, or a motor sensor trips a fault mid-flight. Safety overrides must preempt normal motion deterministically without stranding waiting hallway passengers.

---

## 2. Requirements, Constraints & Scope

### Functional Requirements
1. **Multi-Car Bank Control:** Manage $N$ elevator cars across $F$ floors (including basement floors and express zones), accepting concurrent external `HallRequest`s and internal `CarRequest`s.
2. **Pluggable Dispatch & Scheduling:** Route hall calls to the optimal eligible car via a swappable `DispatcherStrategy` (supporting `LOOK` ETA scoring and Skyscraper Destination Dispatch) while each car sequences its own stops efficiently.
3. **Deterministic Car State Machine:** Enforce legal transitions across `IDLE`, `MOVING_UP`, `MOVING_DOWN`, `DOOR_OPENING`, `DOOR_OPEN`, `DOOR_CLOSING`, `MAINTENANCE`, and `EMERGENCY_STOP`.
4. **Hardware Safety Interlocks:** Integrate `Door` obstruction sensors and `WeightSensor` load limits (holding doors on overload; bypassing hall calls when full while still completing internal drop-offs).
5. **Emergency & Access Overrides:** Support Phase I fire-alarm lobby recall, emergency brake stop, VIP/keycard zone restrictions, and automatic re-dispatch of pending hall calls when a car faults.

### Non-Functional Requirements (Concurrency & Safety SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Safety Invariants (P0)** | Motor NEVER moves unless `Door.state == CLOSED` and `weight <= maxWeightKg`. Emergency signals preempt all queued requests immediately. |
| **Deadlock Freedom** | **Zero multi-car lock acquisition.** Each car owns its own state lock; the Dispatcher reads lock-free immutable snapshots. |
| **Starvation Freedom** | Bounded worst-case wait time for any floor via directional sweep (`LOOK`) + wait-time aging in multi-car ETA scoring. |
| **Dispatch Latency** | `< 5ms` to assign an incoming hall call across a 16-car bank without blocking moving cars. |
| **Extensibility** | Adding a new dispatch policy (e.g., morning up-peak zoning, energy-saving night mode) requires zero changes to `ElevatorCar` or `ElevatorController`. |

### Out of Scope
- Low-level PLC motor PWM voltage curves, cable counterweight physics, and jerk-rate kinematics (abstracted behind discrete floor-step ticks).
- Distributed multi-building fleet telemetry or cloud persistence (focus is single-building, in-process concurrent LLD).
- Building fire-panel hardware wiring (modeled via an explicit `triggerFireAlarm()` control interface).

---

## 3. Core Entities, Key Interfaces & ASCII Class Diagram

Clean object-oriented boundaries separate **building-wide coordination** (`ElevatorSystem` + `DispatcherStrategy`) from **single-car execution** (`ElevatorController` + `ElevatorCar` + hardware peripherals). Notice that `HallRequest` and `CarRequest` are distinct types: a `CarRequest` belongs permanently to the cabin where the passenger is standing, whereas an unserved `HallRequest` is transferable to another car if the assigned car faults or hits capacity.

### Core Entities & Ownership
| Entity | Role & Responsibility |
| :--- | :--- |
| `ElevatorSystem` | Top-level facade. Owns the bank of `ElevatorController`s, delegates hall call routing to `DispatcherStrategy`, broadcasts fire alarms, and handles fault re-dispatch. |
| `DispatcherStrategy` | Strategy interface (`selectCar(HallRequest, List<CarSnapshot>)`). Pure, stateless scoring over immutable snapshots—zero locks held during evaluation. |
| `ElevatorController` | Dedicated single-threaded actor per car. Owns the car's `ReentrantLock` + `Condition`, manages dual stop sets (`upStops`, `downStops`), executes the state machine loop, and enforces safety interlocks. |
| `ElevatorCar` | Domain model holding `carId`, `currentFloor`, `direction`, `state`, `allowedFloors` (zone mask), `Door`, `WeightSensor`, and a `volatile CarSnapshot` for lock-free reads. |
| `HallRequest` | External pickup request `(requestId, sourceFloor, direction, destFloorOpt, createdAtMs, requiredAccessLevel)`. Re-dispatchable until served. |
| `CarRequest` | Internal cabin button press `(targetFloor, authTokenOpt)`. Bound strictly to one car; never re-dispatched. |
| `Door` | Encapsulates door physical state (`CLOSED`, `OPENING`, `OPEN`, `CLOSING`), obstruction light-curtain sensor, and retry counter. |
| `WeightSensor` | Reports live `currentWeightKg`, `maxWeightKg`, and `bypassThresholdKg` (e.g., 90% capacity for hall-call bypass). |

### ASCII Class Diagram

```text
+-------------------------------------------------------------------------+
|                           ElevatorSystem                                |
+-------------------------------------------------------------------------+
| - controllers: Map<Integer, ElevatorController>                         |
| - dispatcher: AtomicReference<DispatcherStrategy>                       |
| - fireAlarmActive: AtomicBoolean                                        |
+-------------------------------------------------------------------------+
| + requestElevator(req: HallRequest): Optional<Integer>                  |
| + pressCarButton(carId: int, req: CarRequest): boolean                  |
| + setDispatcherStrategy(strategy: DispatcherStrategy): void             |
| + triggerFireAlarm(lobbyFloor: int): void                               |
| + onCarFaultOrReject(carId: int, orphaned: List<HallRequest>): void     |
+------------------+-----------------------------------+------------------+
                   | 1..* manages                      | 1 uses
                   v                                   v
+--------------------------------------+  +-------------------------------+
|          ElevatorController          |  |     <<interface>>             |
|       (1 Dedicated Thread/Car)       |  |     DispatcherStrategy        |
+--------------------------------------+  +-------------------------------+
| - car: ElevatorCar                   |  | + selectCar(                  |
| - lock: ReentrantLock                |  |     req: HallRequest,         |
| - hasWork: Condition                 |  |     snaps: List<CarSnapshot>  |
| - upStops: TreeSet<Integer>          |  |   ): Optional<Integer>        |
| - downStops: TreeSet<Integer>        |  +---------------+---------------+
| - pendingHalls: Map<Int, List<Hall>> |                  ^
| - faultCallback: FaultHandler        |     +------------+------------+
+--------------------------------------+     |                         |
| + submitHall(req): boolean           |  +--+---------------+  +------+--+
| + submitCar(req): void               |  | SmartEtaDispatch |  | DCS     |
| + triggerEmergency(): void           |  | (LOOK Cost Func) |  | Dispatch|
| + enterMaintenance(): void           |  +------------------+  +---------+
| + getSnapshot(): CarSnapshot         |
| + run(): void                        |  +-------------------------------+
+------------------+-------------------+  |    <<abstract>> Request       |
                   | 1 controls           +-------------------------------+
                   v                      | # requestId: UUID             |
+--------------------------------------+  | # timestampMs: long           |
|             ElevatorCar              |  +---------------+---------------+
+--------------------------------------+                  ^
| - carId: int                         |         +--------+--------+
| - currentFloor: int                  |         |                 |
| - direction: Direction               |  +------+-------+  +------+------+
| - state: CarState                    |  | HallRequest  |  | CarRequest  |
| - allowedFloors: BitSet              |  +--------------+  +-------------+
| - snapshot: volatile CarSnapshot     |  | + floor: int |  | + dest: int |
+---------+-----------------+----------+  | + dir: Dir   |  | + card: Str |
          | 1               | 1           | + dest?: int |  +-------------+
          v                 v             +--------------+
+-------------------+  +------------------+
|       Door        |  |   WeightSensor   |
+-------------------+  +------------------+
| - obstructed: bool|  | - currentKg: int |
| - retryCount: int |  | - maxKg: int     |
+-------------------+  | - bypassKg: int  |
| + open(): void    |  +------------------+
| + close(): bool   |  | + isOverweight() |
| + isObstructed()  |  | + isNearFull()   |
+-------------------+  +------------------+
```

### Design Patterns Applied
| Pattern | Where Applied | Why It Exists Here |
| :--- | :--- | :--- |
| **Strategy** | `DispatcherStrategy` | Hot-swap scheduling policies (e.g., Up-Peak Lobby Rush at 8:30 AM, Balanced LOOK midday, Energy-Saver at night) without touching car control loops. |
| **State Machine** | `CarState` inside `ElevatorController` | Makes illegal physical states (moving with open doors) unrepresentable and centralizes guard checks on every transition. |
| **Active Object / Actor** | One thread per `ElevatorController` | Eliminates shared mutable state across cars; each car processes its own transitions sequentially while the bank runs concurrently. |
| **Immutable Snapshot** | `volatile CarSnapshot` | Lets the Dispatcher score all cars with zero locking and zero torn reads (consistent floor + direction + load + stop set in one atomic reference). |
| **Observer / Callback** | `FaultHandler` & Hardware Listeners | Decouples `ElevatorController` from `ElevatorSystem` for fault re-dispatch, floor displays, and building telemetry alerts. |

---

## 4. Explicit Elevator Car State Machine

Every `ElevatorCar` operates strictly within **8 deterministic states**. Rather than scattering `if (doorOpen && !emergency)` checks across ten methods, all hardware actuation flows through guarded transitions. Any event that violates a state's invariant is either rejected, deferred, or escalates to a safety state.

```text
                       +--------------------+
                       |    MAINTENANCE     |<--[Tech Key / Fault]--+
                       +---------+----------+                       |
                                 |                                  |
                      [Service Restored]                            |
                                 v                                  |
  [Stop Assigned Above]   +------+-------+   [Stop Assigned Below]  |
  +-----------------------+     IDLE     +-----------------------+  |
  |                       +------+-------+                       |  |
  |                              ^                               |  |
  |                   [No Stops Remaining]                       |  |
  v                              |                               v  |
+------------+          +--------+-------+          +-------------+ |
| MOVING_UP  |          |  DOOR_CLOSING  |          | MOVING_DOWN | |
+-----+------+          +---+----+-------+          +------+------+ |
      |                     |    ^                         |        |
      | [Reached Stop]      |    | [Dwell Timer /          |        |
      |                     |    |  Close Btn &            |        |
      v                     |    |  !Overweight]           v        |
+-----+---------------------+----+-------------------------+------+ |
|                        DOOR_OPENING                             | |
+--------------------+---------------------------+----------------+ |
                     |                           ^                  |
        [Fully Open] |                           | [Obstruction /   |
                     v                           |  Open Btn /      |
                +----+--------+                  |  Overweight]     |
                |  DOOR_OPEN  +------------------+ (from CLOSING)   |
                +----+--------+                                     |
                     |                                              |
                     +----[Timer Expired & !Overweight]---> CLOSING |
                                                                    |
  ==================================================================+
  [ANY STATE] ---(E-Stop / Seismic / Cable Fault)---> [EMERGENCY_STOP]
  [EMERGENCY_STOP] ---(Manual Inspection + Reset)---> [MAINTENANCE]
  [DOOR_CLOSING] ---(Closed & Next Stop Up)---------> [MOVING_UP]
  [DOOR_CLOSING] ---(Closed & Next Stop Down)-------> [MOVING_DOWN]
  ==================================================================
```

### Critical Transition Guards & Safety Invariants
| Transition | Mandatory Guard Condition | Failure Action |
| :--- | :--- | :--- |
| `DOOR_OPEN -> DOOR_CLOSING` | `!weightSensor.isOverweight()` AND `!door.isObstructed()` | Stay in `DOOR_OPEN`, sound overload buzzer, reset dwell timer. |
| `DOOR_CLOSING -> MOVING_*` | `door.isFullyClosed()` AND `!fireAlarm` (or moving to lobby) | Never energize drive motor if door lock interlock switch is open. |
| `DOOR_CLOSING -> DOOR_OPENING` | Triggered immediately on light-curtain beam break or `DOOR_OPEN` press | Increment `retryCount`; if `retryCount > MAX_RETRIES`, enter nudging mode or alert maintenance. |
| `ANY -> EMERGENCY_STOP` | Hardware E-stop, overspeed governor, or seismic trip | Cut drive power immediately, engage mechanical brakes, drain & re-dispatch unserved `HallRequest`s, lock out until technician resets into `MAINTENANCE`. |
| `MOVING_* -> MAINTENANCE` | Technician key or non-critical sensor fault | If safe, decelerate to nearest floor, open doors to evacuate riders, drain & re-dispatch pending `HallRequest`s, then lock in `MAINTENANCE`. |

---

## 5. Deep Dive 1: Scheduling & Dispatch Algorithms

An elevator bank has **two distinct scheduling layers**:
1. **Intra-Car Scheduling (Single Car):** Given a car's assigned stops, in what order does it visit them?
2. **Inter-Car Dispatching (Multi-Car Bank):** Given a new `HallRequest` on Floor $k$, which car in the bank should own it?

Conflating these two layers is a common interview mistake. Let's analyze the trade-offs across both layers.

### Scheduling & Dispatch Trade-Off Matrix
| Algorithm | Mechanics | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- | :--- |
| **FCFS** (First-Come, First-Served) | Single FIFO queue; serve requests strictly in arrival order. | Trivial to implement; mathematically zero starvation. | Catastrophic shaft thrashing (Floor 2 -> 40 -> 3 -> 39); terrible avg wait time & motor wear. | Toy models only; never in buildings. |
| **SSTF** (Shortest Seek Time First) | Always move to the pending floor with smallest `abs(target - current)`. | Low average seek time under light, uniform traffic. | **Severe starvation:** busy floors 1–5 trap the car forever while Floor 45 starves. | Never in production elevators. |
| **SCAN** (Classic Elevator) | Sweep UP all the way to `MAX_FLOOR`, reverse, sweep DOWN to `MIN_FLOOR`. | Zero starvation; predictable bounded wait time ($2 \times F$). | Wastes time & energy traveling to empty top/bottom floors when no requests exist there. | Disk head scheduling, legacy relay elevators. |
| **LOOK (Dual-TreeSet)** | Sweep in current direction **only to the furthest pending stop**, then reverse. | Zero starvation, zero wasted end-of-shaft trips, $O(\log F)$ stop ops, automatic dedup. | Slightly suboptimal in ultra-tall skyscrapers during massive lobby up-peak without destination grouping. | **Chosen Baseline** for single-car stop ordering (95% of buildings). |
| **Destination Dispatch (DCS)** | Hall kiosks capture *destination floor* before boarding; Dispatcher groups passengers going to nearby floors into the same car. | Cuts up-peak trip time by **25–35%** (fewer intermediate stops per car); ideal for 30+ floor towers. | Requires lobby turnstile/kiosk hardware; cannot change destination inside cabin; higher UX complexity. | **Chosen Extension** for skyscrapers (Otis Compass / Schindler PORT). |

### Intra-Car LOOK Mechanics: Dual-TreeSet (`upStops` + `downStops`)

Many candidates try to implement `LOOK` using two `PriorityQueue`s (a min-heap and a max-heap). **Avoid `PriorityQueue` in interviews!** Why? First, pressing Floor 10 five times inserts 5 duplicates unless you scan $O(N)$ with `.contains()`. Second, when a car is at Floor 5 moving `UP` and a new `UP` request arrives for Floor 3, a raw min-heap puts `3` at the top—forcing the car to either reverse backward or use a messy third "next-sweep" heap.

Instead, use **two balanced BSTs (`TreeSet<Integer>`)**:
- `upStops`: Natural **min-ordered** `TreeSet<Integer>` (ascending: `3, 7, 12, 18`).
- `downStops`: Reverse **max-ordered** `TreeSet<Integer>` (descending: `15, 9, 2`).

Look how clean `LOOK` becomes with `TreeSet.ceiling()` and `TreeSet.floor()`:

```text
Car at Floor 5, Direction = UP

  upStops   (Min-Ordered):  [ 3,   7,  12,  18 ]
                                   ^
                        upStops.ceiling(5) == 7  (Next stop in O(log F)!)
                        (Note: Floor 3 is safely skipped until next UP sweep)

  downStops (Max-Ordered):  [ 15,  9,   2 ]

  Step 1: Car serves 7 -> 12 -> 18 (using upStops.ceiling(currentFloor)).
  Step 2: upStops.ceiling(18) == null! No more UP stops ahead.
  Step 3: Check downStops.first() (15). Since 15 < 18, reverse DOWN!
            - Serve 15 -> 9 -> 2 via downStops.ceiling(currentFloor)
              (in reverse order, ceiling(f) returns largest stop <= f!).
  Step 4: After Floor 2, downStops exhausted -> check upStops.first() (3) ->
          reverse UP and serve Floor 3!
```

**Why this beats heaps cleanly:**
- **Automatic deduplication:** `upStops.add(12)` is idempotent in $O(\log F)$—ten panicked riders mashing "12" produce one stop.
- **Exact directional lookup:** `upStops.ceiling(currentFloor)` finds the next stop at or ahead of the car in $O(\log F)$, naturally deferring behind-the-car UP stops (`3`) to the next sweep without needing a third queue!
- **Edge case handled:** What if the car is at Floor 5 moving `UP`, `upStops` becomes empty, and the only pending call is a `DOWN` hall call at Floor 15? The car must first travel `UP` to Floor 15 (the max element of `downStops`) to pick up the passenger, *then* flip to `DOWN`. We handle this cleanly: when `upStops.ceiling(curr)` is null, if `downStops` has an element `> curr`, our target is `downStops.first()` (highest floor) before reversing!

### Multi-Car ETA Cost Function & Skyscraper Destination Dispatch (DCS)

When a `HallRequest(floor = f, dir = d)` arrives, `SmartEtaDispatcher` filters out ineligible cars (`MAINTENANCE`, `EMERGENCY_STOP`, `isNearFull()`, or `!allowedFloors.get(f)`) and scores every eligible `CarSnapshot` using an **Estimated Time of Arrival (ETA) cost function**:

$$\text{Cost}(c, r) = \underbrace{T_{\text{travel}} \cdot \text{distance}(c, r)}_{\text{shaft travel time}} + \underbrace{T_{\text{stop}} \cdot \text{stopsBefore}(c, r)}_{\text{intermediate door dwell}} + \underbrace{W_{\text{load}} \cdot \text{loadRatio}(c)}_{\text{crowd penalty}} - \underbrace{B_{\text{coincide}}}_{\text{DCS bonus}}$$

Where:
- **`distance(c, r)`** accounts for direction alignment:
  - *Same direction & ahead* (e.g., car at 4 going UP, request at 10 UP): `|10 - 4| = 6` floors.
  - *Idle car* at 8: `|10 - 8| = 2` floors.
  - *Opposite direction or already passed* (e.g., car at 6 going UP, request at 4 UP): car must finish its current sweep to `maxStop` (say 18), sweep down to `minStop` (say 2), then climb to 4: `(18 - 6) + (18 - 2) + (4 - 2) = 30` floors!
- **`stopsBefore(c, r)`** counts intermediate stops in the snapshot's `upStops`/`downStops` along that path (`T_stop` ≈ 8–10 sec per stop vs. `T_travel` ≈ 1.5–2 sec per floor). Ignoring intermediate stops is a classic bug—a car 2 floors away with 2 stops is *slower* than an express car 6 floors away with 0 stops!
- **Destination Dispatch (`B_coincide` bonus):** In a skyscraper with lobby kiosks, `HallRequest` carries `destFloor`. If Car A is *already* scheduled to stop at Floor 32 (or adjacent Floors 31–33), giving Car A a strong **coincidence bonus** (`-15s`) clusters passengers bound for Floors 30–35 into Car A and Floors 36–40 into Car B. Instead of every car making 8 stops per trip, each car makes 2–3 stops—boosting lobby handling capacity by ~30%.
- **Starvation Aging:** If a hall call waits longer than `AGE_THRESHOLD_MS` (e.g., 45 seconds) during a fault/re-dispatch or heavy load, promote its priority weight so the next free car locks onto it before serving fresh lobby calls.

---

## 6. Deep Dive 2: Concurrency Model, Snapshot Dispatch & Zero Deadlocks

### The Concurrency Trap
Suppose we have 12 elevator cars, 40 hall call panels firing concurrently from external I/O threads, and 12 cabin panels inside moving cars. How do we coordinate threads without deadlocking or stalling car movement?

#### Concurrency Architecture Trade-Off Matrix
| Approach | Mechanics | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- | :--- |
| **A. Single Global Lock** | One `ReentrantLock` guards `ElevatorSystem` and all 12 cars. | Simple mental model; zero deadlocks. | **Severe lock contention:** while Car 1 updates door sensors or sleeps/ticks, Cars 2–12 and all hall calls stall. | Never in concurrent LLD. |
| **B. Multi-Car Ordered Locking** | Dispatcher acquires locks of Cars `1..N` in ascending `carId` order to inspect & assign. | Consistent point-in-time view across all cars; deadlock-free if strictly ordered. | **Lock convoy:** Dispatcher blocks on the slowest car; if Car 7 is handling an event, Dispatcher stalls all hall calls and freezes Cars 1–6 while waiting. | Low-concurrency systems only. |
| **C. Actor-per-Car (`ReentrantLock` + `Condition`) + Lock-Free `volatile CarSnapshot`** | Each car runs its own worker thread owning its private lock; every state change publishes an immutable `CarSnapshot`. Dispatcher reads snapshots lock-free, then acquires **only the 1 chosen car's lock** to enqueue. | **Mathematically deadlock-free** (max 1 car lock held per thread), sub-millisecond dispatch, zero cross-car contention. | Tiny TOCTOU window between snapshot read and enqueue (easily solved via car-side admission check + bounce-back). | **Chosen Approach** (Production & Interview Gold Standard). |

### Concurrency & Thread-Ownership Architecture

```text
 [Hall Panel Threads]       [Cabin Panel Threads]      [Building Safety Bus]
          |                           |                          |
          v                           v                          v
+---------+---------------------------+--------------------------+--------+
|                            ElevatorSystem                               |
|  1. Reads volatile CarSnapshot from Cars 1..N  (ZERO LOCKS ACQUIRED!)   |
|  2. Runs DispatcherStrategy.selectCar(req, snapshots)                   |
|  3. Calls targetController.submitHall(req)     (1 Car Lock, ~us hold)   |
+-------------------+---------------------------------+-------------------+
                    |                                 ^
                    | enqueue + signal()              | onCarFaultOrReject()
                    v                                 | (async re-dispatch)
+-------------------+---------------------------------+-------------------+
| ElevatorController (Car #i)  [Dedicated Car Worker Thread]              |
|  - lock: ReentrantLock  |  hasWork: Condition                           |
|  - Mutates: upStops, downStops, pendingHalls, CarState, Door            |
|  - After EVERY state change: car.publishSnapshot(new CarSnapshot(...))  |
|    (atomic volatile write -> immediately visible to Dispatcher!)        |
+-------------------------------------------------------------------------+
```

### Handling the TOCTOU Race & Re-Dispatch Safety
Because `DispatcherStrategy` scores **slightly stale** `CarSnapshot`s (microseconds old), a race can happen:
1. Dispatcher reads Car 3's snapshot: `floor = 5, dir = UP, load = 60%, state = MOVING_UP`.
2. Dispatcher picks Car 3 for `HallRequest(floor = 6, UP)`.
3. In the 50 microseconds before `submitHall()` acquires Car 3's lock, Car 3 passes Floor 6, or hits `MAINTENANCE`, or boards heavy luggage pushing `load = 95%` (`isNearFull()`).

**The Clean Fix (Car-Side Admission Control + Bounce-Back):**
Inside `controller.submitHall(req)` (under Car 3's lock), the car validates admissibility against its *live* state:
- If `state == MAINTENANCE || state == EMERGENCY_STOP || fireAlarm || weightSensor.isNearFull()`, `submitHall(req)` immediately returns **`false`**!
- `ElevatorSystem.requestElevator()` catches `false`, excludes Car 3 from the candidate list, and re-runs `DispatcherStrategy` across the remaining cars (up to `N` attempts; if all cars are currently busy/full/offline, it places `req` in a bounded `unassignedQueue` that drains the instant any car frees up or finishes a drop-off).
- Notice the **lock discipline invariant**: Car 3 NEVER calls back into `ElevatorSystem` *while holding its own lock*! Any fault re-dispatch drains `pendingHalls` into a local list, releases `lock.unlock()`, and *then* invokes `faultCallback.onCarFaultOrReject(carId, orphaned)` (or submits to a dedicated `dispatchExecutor`). **Never call external listeners while holding an internal lock**—that single rule guarantees zero AB-BA deadlocks.

---

## 7. Deep Dive 3: Safety Systems, Hardware Faults & Real-World Edge Cases

This is where senior candidates separate themselves from textbook answers. Real elevators live in a messy physical world; every edge case below must have a crisp mechanical answer.

### 1. Overweight Door-Hold vs. Near-Capacity Hall-Call Bypass
Weight affects the car at **two distinct thresholds**:
- **Hard Overload (`currentKg > maxWeightKg`, e.g., > 1,000 kg):** Occurs while passengers board in `DOOR_OPEN`. The guard on `DOOR_OPEN -> DOOR_CLOSING` fails; doors remain open, an audible buzzer sounds, and the motor stays de-energized until weight drops below `maxWeightKg`.
- **Full-Load Bypass (`currentKg >= bypassThresholdKg`, e.g., >= 900 kg):** Cabin is safe to move, but physically full. Stopping at Floor 8 for a hallway rider only to stare awkwardly through packed doors wastes 15 seconds. When `isNearFull()` is true:
  1. The published `CarSnapshot` flags `bypassHallCalls = true`, so the Dispatcher stops routing *new* hall calls to this car.
  2. Any *already-assigned* `HallRequest`s on this car (that do not share a floor with an internal `CarRequest`) are proactively **handed back to `ElevatorSystem`** for re-dispatch to another car!
  3. The car continues serving all internal `CarRequest` drop-offs until passengers exit and `currentKg < bypassThresholdKg`.

### 2. Fire-Alarm Recall (Phase I) vs. Hard `EMERGENCY_STOP`
Interviewers frequently test whether you distinguish these two emergencies:
- **Hard `EMERGENCY_STOP` (Seismic / Cable / E-Stop Button):** Motion itself is unsafe. Immediately engage mechanical brakes (`state = EMERGENCY_STOP`), stop wherever the car is, sound alarm, and require manual technician recovery via `MAINTENANCE`.
- **Fire-Alarm Phase I Recall (`triggerFireAlarm(lobbyFloor)`):** Motion is safe, *stopping at burning floors is fatal*. On recall:
  1. Immediately clear all `upStops`, `downStops`, and `pendingHalls` (ignore all hall & cabin buttons).
  2. If the car is already moving away from `lobbyFloor`, decelerate cleanly at the next floor without opening doors, reverse direction, and travel express directly to `lobbyFloor`.
  3. Open doors at `lobbyFloor`, evacuate all riders, and latch in `MAINTENANCE` (doors open) until fire fighters insert a Phase II override key.

### 3. VIP & Express Zone Restrictions
High-rise buildings partition shafts (e.g., Cars 1–4 serve Floors `1–20`; Cars 5–8 serve Lobby `1` + Express `21–50`; Floor `50` requires executive keycard).
- Each `ElevatorCar` holds an immutable `BitSet allowedFloors` (or zone bitmap) included in `CarSnapshot`. The Dispatcher performs an $O(1)$ bit check `snap.servesFloor(req.floor())` before scoring.
- For **VIP / Keycard floors**, `CarRequest` carries an `authToken` validated against an `AccessControlService` before inserting the floor into `upStops`/`downStops`. For **VIP Dedicated Mode**, an admin marks a car `exclusiveMode = true` in its snapshot, draining its pending hall calls to the bank and routing only the VIP's direct trip.

### 4. Door Obstruction Retry & Nudging
During `DOOR_CLOSING`, the infrared light curtain triggers `onDoorObstruction()`:
1. Immediately abort closing and transition back to `DOOR_OPENING -> DOOR_OPEN`.
2. Increment `door.retryCount`.
3. If `retryCount >= MAX_RETRIES` (e.g., 5 consecutive holds—someone propping a couch in the door):
   - Emit an acoustic warning chime and switch to slow low-torque **nudging close** (if safety code permits), OR fault the door into `MAINTENANCE`, alert building security, and **re-dispatch all pending `HallRequest`s** so the rest of the building isn't paralyzed.

### 5. Car Fault & Re-Dispatching Pending Hall Requests
If Car 2 breaks down at Floor 14 while holding both internal riders (going to Floors 18, 22) and assigned hall pickups (waiting on Floors 16, 20):
- Because `ElevatorController` tracks `pendingHalls` (`Map<Integer, List<HallRequest>>`) **separately** from internal `carStops`, transitioning into `MAINTENANCE` or `EMERGENCY_STOP` extracts *only* the unserved `HallRequest`s, clears `pendingHalls`, releases the car lock, and notifies `ElevatorSystem.onCarFaultOrReject(carId, orphanedHalls)`.
- `ElevatorSystem` re-submits each orphaned `HallRequest` (preserving its original `createdAtMs` timestamp so aging boosts its priority!) to healthy cars. Waiting passengers on Floors 16 and 20 never realize Car 2 died.

---

## 8. Clean Thread-Safe Java Code Skeleton

Below is an interview-ready, thread-safe Java 17+ skeleton demonstrating immutable snapshots, lock-free dispatch, per-car actor locking with `ReentrantLock` + `Condition`, Dual-`TreeSet` `LOOK`, overweight bypass, fire recall, and fault re-dispatch.

```java
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.*;

enum Direction { UP, DOWN, IDLE }
enum CarState {
    IDLE, MOVING_UP, MOVING_DOWN, DOOR_OPENING,
    DOOR_OPEN, DOOR_CLOSING, MAINTENANCE, EMERGENCY_STOP
}
record HallRequest(UUID id, int floor, Direction dir,
                   OptionalInt destFloor, long createdAtMs) {}
record CarRequest(int targetFloor, String accessToken) {}

// Published via volatile ref: lock-free, consistent read for Dispatcher
record CarSnapshot(
    int carId, int floor, Direction dir, CarState state,
    boolean bypassHallCalls, double loadRatio, BitSet allowedFloors,
    NavigableSet<Integer> upStops, NavigableSet<Integer> downStops
) {
    boolean isEligibleFor(HallRequest req) {
        return state != CarState.MAINTENANCE && state != CarState.EMERGENCY_STOP
            && !bypassHallCalls && allowedFloors.get(req.floor())
            && (req.destFloor().isEmpty() || allowedFloors.get(req.destFloor().getAsInt()));
    }
}

interface DispatcherStrategy {
    OptionalInt selectCar(HallRequest req, List<CarSnapshot> snaps, Set<Integer> excluded);
}

// Multi-car ETA cost function: LOOK alignment + stops + load + DCS bonus
class SmartEtaDispatcher implements DispatcherStrategy {
    private static final double SEC_PER_FLOOR = 2.0, SEC_PER_STOP = 9.0, DCS_BONUS = 14.0;

    @Override
    public OptionalInt selectCar(HallRequest req, List<CarSnapshot> snaps, Set<Integer> excl) {
        int bestCar = -1; double bestCost = Double.MAX_VALUE;
        for (CarSnapshot s : snaps) {
            if (excl.contains(s.carId()) || !s.isEligibleFor(req)) continue;
            double cost = etaCost(s, req);
            if (cost < bestCost) { bestCost = cost; bestCar = s.carId(); }
        }
        return bestCar == -1 ? OptionalInt.empty() : OptionalInt.of(bestCar);
    }

    private double etaCost(CarSnapshot s, HallRequest req) {
        int f = req.floor(), dist, stops;
        if (s.state() == CarState.IDLE) { dist = Math.abs(s.floor() - f); stops = 0; }
        else if (s.dir() == Direction.UP && req.dir() == Direction.UP && f >= s.floor()) {
            dist = f - s.floor(); stops = s.upStops().subSet(s.floor(), false, f, false).size();
        } else if (s.dir() == Direction.DOWN && req.dir() == Direction.DOWN && f <= s.floor()) {
            dist = s.floor() - f; stops = s.downStops().subSet(s.floor(), false, f, false).size();
        } else {
            int turn = (s.dir() == Direction.UP)
                ? (s.upStops().isEmpty() ? s.floor() : s.upStops().last())
                : (s.downStops().isEmpty() ? s.floor() : s.downStops().last());
            dist = Math.abs(turn - s.floor()) + Math.abs(turn - f);
            stops = s.upStops().size() + s.downStops().size();
        }
        double cost = (dist * SEC_PER_FLOOR) + (stops * SEC_PER_STOP) + (s.loadRatio() * 6.0);
        if (req.destFloor().isPresent() && (s.upStops().contains(req.destFloor().getAsInt())
                || s.downStops().contains(req.destFloor().getAsInt()))) cost -= DCS_BONUS;
        return cost;
    }
}

interface FaultReassignCallback {
    void onOrphanedHallRequests(int carId, List<HallRequest> orphaned);
}

// Actor-per-Car: owns mutable state under one private ReentrantLock + Condition
class ElevatorController implements Runnable {
    private final int carId, maxWeightKg, bypassWeightKg;
    private final BitSet allowedFloors;
    private final FaultReassignCallback reassignCb;
    private final ReentrantLock lock = new ReentrantLock();
    private final Condition hasWork = lock.newCondition();
    private final TreeSet<Integer> upStops = new TreeSet<>();
    private final TreeSet<Integer> downStops = new TreeSet<>(Comparator.reverseOrder());
    private final Set<Integer> internalStops = new HashSet<>();
    private final Map<Integer, List<HallRequest>> pendingHalls = new HashMap<>();
    private int currentFloor = 0, currentWeightKg = 0, fireLobbyFloor = 0;
    private Direction direction = Direction.IDLE;
    private CarState state = CarState.IDLE;
    private boolean doorObstructed = false, fireRecall = false;
    private volatile CarSnapshot snapshot;
    private volatile boolean running = true;

    ElevatorController(int carId, BitSet allowedFloors, int maxWeightKg,
                       FaultReassignCallback reassignCb) {
        this.carId = carId; this.allowedFloors = (BitSet) allowedFloors.clone();
        this.maxWeightKg = maxWeightKg; this.bypassWeightKg = (int) (maxWeightKg * 0.90);
        this.reassignCb = reassignCb; publishSnapshotLocked();
    }

    // Actor-per-Car: owns mutable state under one private ReentrantLock + Condition
    public CarSnapshot getSnapshot() { return snapshot; }
    // Admission check closes TOCTOU window between snapshot read & enqueue
    public boolean submitHallRequest(HallRequest req) {
        lock.lock();
        try {
            if (!isOperationalLocked() || currentWeightKg >= bypassWeightKg
                || !allowedFloors.get(req.floor())) return false;
            pendingHalls.computeIfAbsent(req.floor(), k -> new ArrayList<>()).add(req);
            addStopLocked(req.floor(), req.dir());
            publishSnapshotLocked(); hasWork.signal(); return true;
        } finally { lock.unlock(); }
    }
    public boolean submitCarRequest(CarRequest req) {
        lock.lock();
        try {
            if (!isOperationalLocked() || !allowedFloors.get(req.targetFloor())) return false;
            internalStops.add(req.targetFloor());
            addStopLocked(req.targetFloor(),
                req.targetFloor() >= currentFloor ? Direction.UP : Direction.DOWN);
            publishSnapshotLocked(); hasWork.signal(); return true;
        } finally { lock.unlock(); }
    }
    public void updateWeight(int newWeightKg) {
        List<HallRequest> toReassign = Collections.emptyList();
        lock.lock();
        try {
            currentWeightKg = newWeightKg;
            if (currentWeightKg >= bypassWeightKg && !pendingHalls.isEmpty())
                toReassign = drainBypassableHallsLocked();
            if (state == CarState.DOOR_OPEN && currentWeightKg <= maxWeightKg && !doorObstructed)
                state = CarState.DOOR_CLOSING;
            publishSnapshotLocked(); hasWork.signal();
        } finally { lock.unlock(); }
        // Invoke callback OUTSIDE car lock -> guarantees zero AB-BA deadlocks
        if (!toReassign.isEmpty()) reassignCb.onOrphanedHallRequests(carId, toReassign);
    }
    public void triggerFireRecall(int lobbyFloor) {
        lock.lock();
        try {
            fireRecall = true; fireLobbyFloor = lobbyFloor;
            upStops.clear(); downStops.clear(); internalStops.clear(); pendingHalls.clear();
            publishSnapshotLocked(); hasWork.signal();
        } finally { lock.unlock(); }
    }
    public void triggerEmergencyStop() {
        List<HallRequest> orphaned = new ArrayList<>();
        lock.lock();
        try {
            state = CarState.EMERGENCY_STOP; direction = Direction.IDLE;
            pendingHalls.values().forEach(orphaned::addAll); pendingHalls.clear();
            publishSnapshotLocked(); hasWork.signal();
        } finally { lock.unlock(); }
        if (!orphaned.isEmpty()) reassignCb.onOrphanedHallRequests(carId, orphaned);
    }
    @Override
    public void run() {
        while (running) {
            lock.lock();
            try {
                while (running && shouldWaitLocked()) hasWork.await();
                if (!running) break;
                Integer target = nextLookTargetLocked();
                if (target == null) { direction = Direction.IDLE; state = CarState.IDLE; }
                else stepTowardLocked(target);
                publishSnapshotLocked();
            } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
            finally { lock.unlock(); }
            try { Thread.sleep(50); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
        }
    }
    private boolean isOperationalLocked() {
        return state != CarState.MAINTENANCE && state != CarState.EMERGENCY_STOP && !fireRecall;
    }
    private boolean shouldWaitLocked() {
        if (state == CarState.MAINTENANCE || state == CarState.EMERGENCY_STOP) return true;
        if (state == CarState.DOOR_OPEN && (currentWeightKg > maxWeightKg || doorObstructed))
            return true; // Safety interlock: never energize motor while overloaded/obstructed
        return fireRecall ? currentFloor == fireLobbyFloor
                          : (upStops.isEmpty() && downStops.isEmpty());
    }
    private Integer nextLookTargetLocked() {
        if (fireRecall) return fireLobbyFloor;
        boolean goingUp = (direction == Direction.UP || direction == Direction.IDLE);
        TreeSet<Integer> primary = goingUp ? upStops : downStops;
        TreeSet<Integer> opposite = goingUp ? downStops : upStops;
        Integer ahead = primary.ceiling(currentFloor); // reverse-ordered for downStops!
        if (ahead != null) { direction = goingUp ? Direction.UP : Direction.DOWN; return ahead; }
        if (!opposite.isEmpty()) {
            int extreme = opposite.first(); // max floor in downStops, min floor in upStops
            direction = extreme > currentFloor ? Direction.UP : Direction.DOWN;
            return extreme;
        }
        if (!primary.isEmpty()) { direction = goingUp ? Direction.DOWN : Direction.UP; return primary.first(); }
        return null;
    }
    private void stepTowardLocked(int target) {
        if (currentFloor < target) { state = CarState.MOVING_UP; currentFloor++; }
        else if (currentFloor > target) { state = CarState.MOVING_DOWN; currentFloor--; }
        if (currentFloor != target) return;
        state = CarState.DOOR_OPENING; publishSnapshotLocked();
        state = CarState.DOOR_OPEN;
        upStops.remove(currentFloor); downStops.remove(currentFloor);
        internalStops.remove(currentFloor);
        List<HallRequest> served = pendingHalls.remove(currentFloor);
        if (served != null && !fireRecall) {
            served.forEach(hr -> hr.destFloor().ifPresent(d -> {
                internalStops.add(d);
                addStopLocked(d, d >= currentFloor ? Direction.UP : Direction.DOWN);
            }));
        }
        if (fireRecall && currentFloor == fireLobbyFloor) {
            state = CarState.MAINTENANCE; direction = Direction.IDLE;
        } else if (currentWeightKg <= maxWeightKg && !doorObstructed) {
            state = CarState.DOOR_CLOSING;
        }
    }
    private void addStopLocked(int f, Direction d) {
        if (d == Direction.UP) upStops.add(f); else downStops.add(f);
    }
    private List<HallRequest> drainBypassableHallsLocked() {
        List<HallRequest> out = new ArrayList<>();
        pendingHalls.entrySet().removeIf(e -> {
            out.addAll(e.getValue());
            if (!internalStops.contains(e.getKey())) {
                upStops.remove(e.getKey()); downStops.remove(e.getKey());
            }
            return true;
        });
        return out;
    }
    private void publishSnapshotLocked() {
        this.snapshot = new CarSnapshot(
            carId, currentFloor, direction, state, currentWeightKg >= bypassWeightKg,
            (double) currentWeightKg / maxWeightKg, allowedFloors,
            Collections.unmodifiableNavigableSet(new TreeSet<>(upStops)),
            Collections.unmodifiableNavigableSet(new TreeSet<>(downStops))
        );
    }
}

class ElevatorSystem implements FaultReassignCallback {
    private final Map<Integer, ElevatorController> cars = new ConcurrentHashMap<>();
    private final AtomicReference<DispatcherStrategy> dispatcher;
    private final Queue<HallRequest> unassignedQueue = new ConcurrentLinkedQueue<>();
    private final ExecutorService dispatchExec = Executors.newSingleThreadExecutor();

    ElevatorSystem(DispatcherStrategy s) { this.dispatcher = new AtomicReference<>(s); }

    public OptionalInt requestElevator(HallRequest req) {
        Set<Integer> excluded = new HashSet<>();
        while (true) {
            List<CarSnapshot> snaps = cars.values().stream()
                .map(ElevatorController::getSnapshot).toList();
            OptionalInt chosen = dispatcher.get().selectCar(req, snaps, excluded);
            if (chosen.isEmpty()) { unassignedQueue.offer(req); return OptionalInt.empty(); }
            if (cars.get(chosen.getAsInt()).submitHallRequest(req)) return chosen;
            excluded.add(chosen.getAsInt()); // TOCTOU reject -> retry remaining cars
        }
    }

    @Override
    public void onOrphanedHallRequests(int carId, List<HallRequest> orphaned) {
        dispatchExec.submit(() -> orphaned.forEach(this::requestElevator));
    }
}
```

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: Why not use Java's `ConcurrentSkipListSet` for `upStops`/`downStops` instead of `TreeSet` protected by a `ReentrantLock`?**
> Individual stop additions are never atomic on their own—adding a floor must atomically stay consistent with `pendingHalls`, `CarState`, `fireRecallActive`, and `currentWeightKg`, *and* wake a sleeping car thread via `Condition.signal()`. A lock-free set alone cannot prevent a TOCTOU race where a hall call inserts into `upStops` on the exact microsecond the car trips `EMERGENCY_STOP`. One per-car `ReentrantLock` keeps the entire car state machine atomic while still giving full multi-car parallelism across the bank.

**Q2: What happens during a "Morning Up-Peak" rush (8:45 AM) when 95% of traffic is Lobby -> Floors 2..50?**
> Standard `LOOK` lets empty cars sit idle on upper floors until someone presses a button. Swap in an **Up-Peak Dispatcher Strategy** (via `setDispatcherStrategy()`): whenever a car finishes its upward drop-offs and goes `IDLE`, proactively **home** it back to the Lobby (`Floor 0`) and partition the building into **dynamic floor sectors** (e.g., Car 1 handles Floors 2–15, Car 2 handles 16–30, Car 3 handles 31–50) so each car makes fewer stops per round trip and returns to the lobby faster.

**Q3: Suppose the Dispatcher assigns Car 1 to `HallRequest(Floor 10, UP)`, and 3 seconds later Car 2 becomes completely idle at Floor 9. Should you reassign?**
> In traditional Up/Down button buildings, **yes—dynamic re-optimization (periodic re-evaluation)** is huge! Because waiting riders don't know *which* car is coming until the lantern chimes right before arrival, the Dispatcher can silently re-assign unserved `HallRequest`s whenever a significantly faster car opens up (with a hysteresis margin like `>= 5s` better to avoid flapping). In **Destination Dispatch (DCS)**, however, **no**—the kiosk already told the rider "Go to Car A," so reassigning confuses the human unless Car A physically faults!

**Q4: How do you handle double-deck elevators (two stacked cabins moving on one shaft) or split-shaft sky-lobbies?**
> Model a double-deck shaft as a single `ElevatorController` owning **two `Door`/`WeightSensor` pairs** (`upperCab` at `floor + 1`, `lowerCab` at `floor`) with a coupled motion constraint: stopping `lowerCab` at an odd floor forces `upperCab` to an even floor. The `DispatcherStrategy` pairs odd-floor and even-floor requests into coincident stops (`lower = 15, upper = 16`) to halve shaft stops per trip.

**Q5: How do you unit-test a multi-threaded `ElevatorController` deterministically without flaky `Thread.sleep()` calls?**
> Inject a **`TickClock` / `HardwareDriver` interface** instead of calling `Thread.sleep()` directly, and separate the pure state-transition method (`stepOnce()`) from the `run()` loop. Unit tests drive `stepOnce()` synchronously to verify 100% of state transitions, Dual-`TreeSet` reversals, overweight holds, and fire recalls in `< 5ms`; separate concurrency stress tests spin up 8 cars + 32 producer threads with `CountDownLatch` / `CyclicBarrier` to assert zero deadlocks and zero lost `HallRequest`s.

**Q6: What if someone presses the same hall button 50 times or floods internal buttons with prank presses ("Christmas tree" attack)?**
> For hall calls, deduplicate at the `ElevatorSystem` edge by `(floor, direction)` (or `(floor, destFloor)` in DCS) while an active unassigned/assigned request already exists—turning 50 mashing presses into 1 idempotent request. For cabin prank presses, modern controllers run an **anti-nuisance filter**: cross-check `WeightSensor` (e.g., `< 90 kg` = ~1 passenger) against the number of lit `internalCarStops` (e.g., `> 5`); if exceeded, cancel all cabin stops once the car reaches the next stop and force the rider to re-select their actual floor.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Entities** | `ElevatorSystem` (facade), `DispatcherStrategy` (scoring), `ElevatorController` (actor/car), `ElevatorCar`, `Door`, `WeightSensor`, `HallRequest` (reassignable), `CarRequest` (car-bound). |
| **8-State Machine** | `IDLE`, `MOVING_UP`, `MOVING_DOWN`, `DOOR_OPENING`, `DOOR_OPEN`, `DOOR_CLOSING`, `MAINTENANCE`, `EMERGENCY_STOP`. Motor interlock strictly requires `Door == CLOSED` & `!overweight`. |
| **Single-Car Ordering** | **LOOK with Dual-`TreeSet`** (`upStops` min-ordered + `downStops` max-ordered): $O(\log F)$ dedup + `ceiling()` directional lookup; zero starvation, zero wasted end-of-shaft trips. |
| **Multi-Car Dispatch** | **ETA Cost Function** (`travel + intermediateStops * dwell + loadPenalty - dcsBonus`) + starvation aging; **Destination Dispatch (DCS)** clusters co-located destinations in skyscrapers. |
| **Concurrency Model** | **Actor-per-Car** (`ReentrantLock` + `Condition`) + lock-free **`volatile CarSnapshot`** for Dispatcher reads -> **max 1 car lock held per thread = zero deadlocks**. |
| **TOCTOU & Faults** | Car-side admission check rejects stale assignments (Dispatcher retries); faults/full-load bypass drain `pendingHalls` and invoke re-dispatch **outside** the car lock. |
| **Safety Edge Cases** | Overload (`> maxKg`) holds doors open; Near-full (`>= 90%`) bypasses new hall calls & serves drop-offs; Fire Phase I recalls express to lobby; Door obstruction reverses & retries. |
