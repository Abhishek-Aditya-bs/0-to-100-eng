# Design a Shopping Cart, Checkout & Inventory Locking Engine (Optimistic vs. Pessimistic)

> **Target Context:** E-Commerce LLD & Concurrency (Microsoft, Walmart, Amazon, Adobe)

---

## 1. Problem Overview & Core Concurrency Tensions

An E-Commerce Shopping Cart, Checkout & Inventory Locking Engine governs the critical boundary between casual browsing and financially binding fulfillment. A shopper adds items anonymously or while signed in, merges carts across devices, applies layered promotions and jurisdiction taxes, reserves scarce stock across multiple SKUs, and pays via an external Payment Gateway—all while thousands of rival threads race for the last unit of a flash-sale item.

Three core concurrency tensions make this LLD problem a classic Staff/Senior interview bar-raiser:

1. **Zero Overselling vs. High-Contention Throughput:** If two buyers race for the last PlayStation (`available = 1`), the engine must guarantee mathematically that at most one succeeds. Yet coarse global locking destroys checkout throughput, while optimistic retries collapse into livelock during flash sales.
2. **All-or-Nothing Multi-SKU Atomicity vs. Deadlocks:** A shopper buying `[SKU_A, SKU_B]` must either reserve *both* items or *neither*. Acquiring per-SKU locks in arbitrary cart order creates classic AB-BA circular deadlocks under concurrent multi-item checkouts.
3. **Short Lock Hold Times vs. Slow External Payment I/O:** Credit card authorization takes 300ms–5,000ms (or times out completely). Holding an in-memory mutex or DB row lock across network I/O starves every other buyer of that SKU, forcing a two-phase **TTL Reservation Lease** architecture—which immediately introduces **hold expiry races** and **late-payment compensation**.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Cart Lifecycle & Guest-to-User Merge:** Create carts, add/update/remove `CartItem`s, apply/remove coupon codes, and deterministically merge an anonymous guest cart into a logged-in user's cart on authentication.
2. **Composable Pricing & Tax Evaluation:** Compute itemized subtotals, per-SKU discounts, cart-level promos, loyalty credits, and jurisdiction taxes in exact integer minor units (`long`), freezing an immutable `PriceSnapshot` at checkout.
3. **Atomic Multi-SKU Inventory Reservation:** Atomically reserve all SKUs in a checkout request with a bounded TTL lease (e.g., 10 minutes), rolling back cleanly if *any* single SKU lacks sufficient stock.
4. **Idempotent Checkout & Payment Orchestration:** Deduplicate double-clicks and client retries via `idempotencyKey`, charge the `PaymentGateway` outside inventory locks, and transition reservations to `COMMITTED` on payment success or `RELEASED` on failure.
5. **Automated Hold Expiry & Late-Payment Compensation:** Reclaim abandoned leases once their TTL expires and safely reconcile (re-reserve or auto-refund) payments that settle *after* a lease has already been reclaimed.

### Non-Functional Requirements (Concurrency & Correctness SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Inventory Invariant** | Strictly `available >= 0` and `available + reserved + committed == totalStock` at all times; **zero overselling**. |
| **Deadlock Freedom** | **Mathematically deadlock-free** across arbitrary multi-SKU carts via strict lock ordering. |
| **Lock Discipline** | Zero mutexes held across external I/O (Payment Gateway, Tax API); critical sections strictly `< 1ms` in memory. |
| **Idempotency** | Duplicate `checkout(idempotencyKey)` calls return the identical `CheckoutOrder` without double-reserving or double-charging. |
| **Monetary Precision** | Zero floating-point (`float`/`double`) math; all amounts in `long` minor currency units with `HALF_EVEN` rounding. |
| **Extensibility** | Adding a new discount, coupon, or tax rule requires zero changes to `CheckoutService` (Open/Closed Principle). |

### Out of Scope
- Distributed consensus across multi-region warehouses (we focus on clean single-node / partitioned shard LLD concurrency; distributed extensions are covered in Curveballs).
- Warehouse pick-pack-ship logistics, carrier tracking, and search catalog indexing.
- PCI-DSS card vault implementation (we interact with an injected `PaymentGateway` interface using opaque payment tokens).

---

## 3. Core Entities, ASCII Class Diagram & Design Patterns

Clean object boundaries prevent concurrency bugs from leaking across layers. Notice how **Cart** (mutable shopping intent), **InventoryItem** (strictly guarded stock state), **ReservationLease** (time-bounded claim), **PricingPipeline** (stateless pure calculation), and **CheckoutOrder** (idempotent state machine) each own a single responsibility.

```text
+-----------------------+ 1      * +-----------------------+
|         Cart          |--------->|       CartItem        |
+-----------------------+          +-----------------------+
| - cartId: String      |          | - skuId: String       |
| - ownerId: String     |          | - qty: int            |
| - items: Map<sku,CI>  |          | - addedUnitPrice: long|
| - appliedCoupons      |          +-----------------------+
| - version: long       |                      | references
+-----------+-----------+                      v
            | input to             +-----------------------+
            v                      |     InventoryItem     |
+-----------------------+          +-----------------------+
|    PricingPipeline    |          | - skuId: String       |
+-----------------------+          | - lock: ReentrantLock |
| - rules: List<Rule>   |          | - state: AtomicRef    |
| + evaluate(Cart,Ctx)  |          |   (avail,resv,ver)    |
+-----------+-----------+          +-----------+-----------+
            | produces                         ^ reserves/releases
            v                                  |
+-----------------------+ 1      * +-----------------------+
|     CheckoutOrder     |--------->|   ReservationLease    |
+-----------------------+          +-----------------------+
| - orderId: String     |          | - leaseId: String     |
| - idempotencyKey      |          | - skuId, qty          |
| - status: OrderStatus |          | - expiresAt: Instant  |
| - totalMinor: long    |          | - status: LeaseStatus |
| - priceSnapshot       |          +-----------------------+
+-----------+-----------+
            | charges via (OUTSIDE all inventory locks!)
            v
+-----------------------+
| <<interface>>         |
|    PaymentGateway     |
+-----------------------+
| + authorize(key, amt) |
| + capture(authId)     |
| + refund(txId, amt)   |
+-----------------------+
```

### Key Interfaces & Design Patterns Applied
| Pattern | Where Applied | Why It Exists Here |
| :--- | :--- | :--- |
| **Strategy** | `InventoryLockStrategy` (`OptimisticCasStrategy` vs. `PessimisticLockStrategy`) | Lets hot flash-sale SKUs use pessimistic queued locks while normal long-tail SKUs use lock-free CAS without changing `CheckoutService`. |
| **Chain of Responsibility / Decorator** | `PricingPipeline` & `PricingRule` | Enforces deterministic order (Item -> Cart Promo -> Loyalty -> Tax) while allowing new rules to be composed and unit-tested independently. |
| **State Machine** | `CheckoutOrder` (`OrderStatus`) & `ReservationLease` (`LeaseStatus`) | Restricts legal state transitions (`RESERVED -> CONFIRMED` vs. `EXPIRED -> LATE_PAID_CHECK -> AUTO_REFUNDED`), blocking illegal races. |
| **Unit of Work / Reservation Lease** | `ReservationLease` + `HoldExpiryReaper` | Decouples short in-memory inventory locks from multi-second external `PaymentGateway` calls so stock is never leaked on crashes. |
| **Clock Injection** | `java.time.Clock` | Eliminates wall-clock flakiness; allows deterministic unit tests of 10-minute TTL expiry and late-payment races in milliseconds. |

---

## 4. Deep Dive 1: Optimistic CAS vs. Pessimistic Locking vs. Two-Phase TTL Leases

### The Concurrency Bottleneck
Suppose `SKU_PS5` has `available = 1`. Two hundred threads call `checkout()` at the exact same millisecond. How should `InventoryItem` arbitrate access?

1. **Optimistic Concurrency Control (CAS `version` / `AtomicReference`):** Represent stock as an immutable record `StockState(int available, int reserved, long version)` held inside an `AtomicReference<StockState>`. A thread reads `curr`, checks `curr.available >= qty`, builds `next` with `version + 1`, and executes `compareAndSet(curr, next)` in a bounded retry loop. Under low contention, CAS executes in ~15 nanoseconds with zero OS thread parking. Under flash-sale contention (1,000 threads hammering one SKU), 999 threads fail CAS, spin, burn CPU, and suffer severe tail-latency jitter (livelock).
2. **Pessimistic Fine-Grained Per-SKU Locking (`ReentrantLock`):** Each `InventoryItem` owns its own `ReentrantLock` (striped per SKU—never a single global lock!). Contending threads park cleanly in the lock's wait queue instead of spinning CPU. Throughput degrades gracefully under extreme contention, and multi-SKU atomic checkouts are simple to coordinate.
3. **Two-Phase TTL Reservation Leases (Decoupling Lock from Payment):** Neither CAS nor `ReentrantLock` may stay active while calling `PaymentGateway.authorize()`. Instead, checkout splits into **Phase 1 (Reserve)**—acquire lock/CAS for microseconds, move `qty` from `available` to `reserved`, mint a `ReservationLease` with `expiresAt = now + 10m`, and **immediately release the lock**—and **Phase 2 (Confirm or Release)**—after payment returns, re-acquire the lock for microseconds to either move `reserved -> committed` or return `reserved -> available`.

```text
             Phase 1: Reserve (Lock < 1ms, TTL=10m)
  [AVAILABLE] --------------------------------------> [RESERVED]
       ^                                                |     |
       |  Phase 2b: Pay Fail / Cancel / Reaper Expiry   |     | Phase 2a:
       +------------------------------------------------+     | Pay OK
                                                              v
                                                         [COMMITTED]
```

### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Optimistic CAS (`AtomicReference` / DB `version`)** | Lock-free; zero thread parking; unbeatable throughput on low-contention SKUs; inherently immune to single-SKU deadlock. | Retry storms & CPU burn on hot flash-sale SKUs; hard to do atomic multi-SKU all-or-nothing without complex compensation. | Long-tail catalog items (99% of SKUs), single-SKU cart mutations, DB-backed low-contention updates. |
| **B. Pessimistic Fine-Grained Per-SKU `ReentrantLock`** | Zero wasted CAS retries under flash-sale load; predictable queuing; straightforward multi-SKU atomic reserve. | Lock acquisition overhead + context switching; deadlocks if multi-SKU locks are acquired unsorted; fatal if held across I/O. | Hot SKUs, flash sales, multi-SKU atomic checkouts. |
| **C. Two-Phase TTL Reservation Leases (over Per-SKU Lock or CAS)** | Never holds locks across Payment I/O; protects buyer's cart during 3DS/OTP payment flow; self-heals abandoned checkouts via Reaper. | Adds state machine complexity (`RESERVED`, `EXPIRED`, `LATE_PAID`), reaper thread, and lease-hoarding DoS vector. | **Chosen Production Architecture** (combines Per-SKU Locks for atomic Phase 1 with TTL Leases for Phase 2). |

> **Interview Winner:** Point out that **optimistic vs. pessimistic is not an all-or-nothing choice for the entire catalog**. In production (Amazon/Walmart), you guard Phase 1 transitions with **per-SKU `ReentrantLock`** (for clean multi-SKU atomicity and hot-SKU stability) OR use CAS for single-SKU long-tail reserves, while **always** wrapping the checkout lifecycle in **Two-Phase TTL Reservation Leases** so locks never cross network I/O.

---

## 5. Deep Dive 2: Multi-SKU Atomic Checkout & Deadlock Elimination

### The Failure Scenario
A shopper checks out a cart containing `[SKU_A, SKU_B]`. Both items must be reserved atomically: if `SKU_A` succeeds (`qty=1`) and `SKU_B` is out of stock, `SKU_A` must not remain stuck in `reserved`, nor should another concurrent thread see `SKU_A` momentarily missing and falsely fail.

To achieve multi-SKU atomicity, `CheckoutService` acquires the per-SKU `ReentrantLock` for *every* SKU in the cart, validates stock for *all* SKUs first, mutates *all* of them if every check passes, and unlocks all in a `finally` block.

**Here is the classic deadlock trap:**
- **User 1** has cart `[SKU_A, SKU_B]` -> Thread 1 locks `SKU_A`, then tries to lock `SKU_B`.
- **User 2** has cart `[SKU_B, SKU_A]` -> Thread 2 locks `SKU_B`, then tries to lock `SKU_A`.
- Both threads block forever—all four Coffman deadlock conditions (*Mutual Exclusion, Hold and Wait, No Preemption, Circular Wait*) are satisfied!

### Deadlock Elimination via Strict Lock Ordering
We mathematically break **Circular Wait** by imposing a global total order on all locks: before acquiring a single lock, deduplicate and sort all `skuId`s **lexicographically** (`Comparator.naturalOrder()`).

```text
UNSORTED ACQUISITION (DEADLOCK!):
  Thread 1 [SKU_A, SKU_B]: holds SKU_A --> waits on SKU_B --+
  Thread 2 [SKU_B, SKU_A]: holds SKU_B --> waits on SKU_A --+ (Cycle!)

LEXICOGRAPHICALLY SORTED (MATHEMATICALLY DEADLOCK-FREE):
  Thread 1 [SKU_A, SKU_B] -> sorted [SKU_A, SKU_B] -> lock A -> lock B
  Thread 2 [SKU_B, SKU_A] -> sorted [SKU_A, SKU_B] -> waits on A first!
  (Since SKU_A < SKU_B globally, no thread holding B ever requests A.)
```

**Why this proof holds for any N SKUs:** Suppose a cycle existed where Thread $T_1$ holds $S_1$ waiting for $S_2$, ..., and $T_k$ holds $S_k$ waiting for $S_1$. Because every thread acquires locks strictly in ascending lexicographical order, $S_1 < S_2 < \dots < S_k < S_1$—a mathematical contradiction. Deadlock is **impossible**.

### Starvation Prevention, Fairness & Release Order
- **Strict Two-Phase Validation Inside Locks:** Once all sorted locks are held, run a **read-only check pass** across every SKU (`item.available() >= qty`). Only if *all* pass do you run the **mutation pass** (`item.reserve(qty)`). Because validation happens before mutation, a failure on the 5th SKU requires zero rollback of SKUs 1–4.
- **Reverse-Order Unlocking in `finally`:** Track only the locks actually acquired in a `List<ReentrantLock> acquired` and unlock them in reverse order inside `finally`. If `tryLock(timeout)` fails or an unexpected exception fires mid-acquisition, only already-acquired locks are unlocked (preventing `IllegalMonitorStateException`).
- **Fair vs. Unfair `ReentrantLock`:** Default **non-fair** locks (`new ReentrantLock(false)`) give 2–5x higher throughput via barge-in, which is ideal for typical SKUs. However, on extreme flash-sale SKUs where threads queue continuously, non-fair barging can starve long-waiting threads. Use **bounded `tryLock(50, MILLISECONDS)`** (shed load with `503 Retry-After` instead of hanging worker pools) or enable `new ReentrantLock(true)` specifically for hot-flagged SKUs to guarantee FIFO fairness.
- **Golden Rule:** Unlock *all* SKU locks immediately after Phase 1 writes the `ReservationLease`s—**before** calling `PricingPipeline` external tax lookups (if remote) and **strictly before** calling `PaymentGateway.authorize()`.

---

## 6. Deep Dive 3: Composable Pricing, Coupon & Tax Engine

### The Problem & Design Rules
E-commerce pricing looks deceptively simple until real business rules collide: *"Apply 15% off Electronics (item-level), then `$20` off orders over `$100` (cart-level promo), then redeem 500 loyalty points (`$5`), then compute 8.25% sales tax on the discounted taxable subtotal—and never let total drop below `$0`."*

If you hardcode nested `if/else` blocks inside `CheckoutService`, every new marketing campaign risks breaking checkout concurrency. Instead, model pricing as a **stateless, immutable Chain of Responsibility (`PricingPipeline`)** operating on a `PricingContext`.

```text
 [Cart Items + Live Catalog Prices]
      |  (All math in `long` minor units; e.g., $19.99 == 1999L)
      v
 [1. BaseSubtotalRule]   --> Sum(liveUnitPrice * qty) per line
      |
      v
 [2. ItemDiscountRule]   --> Per-SKU % off / BOGO (floor line at 0L)
      |
      v
 [3. CartPromoRule]      --> Coupon validation ($20 off $100+, stacking)
      |
      v
 [4. LoyaltyCreditRule]  --> Redeem points (capped at post-promo total)
      |
      v
 [5. TaxCalculationRule] --> Jurisdiction tax on taxable base (HALF_EVEN)
      |
      v
 [Immutable PriceSnapshot] --> Frozen on CheckoutOrder before Payment
```

### Critical Financial Invariants
1. **Integer Minor Units Only (`long`):** Store `$19.99` as `1999L` alongside ISO-4217 `currencyCode`. Floating-point `0.1 + 0.2 == 0.30000000000000004` causes penny drift and payment gateway mismatches.
2. **Deterministic Rounding (`RoundingMode.HALF_EVEN`):** Percentage discounts and sales tax use `BigDecimal` *only* for the rate multiplication (`minorAmount * rate`), immediately rounding back to `long` minor units via banker's rounding (`HALF_EVEN`) to eliminate systematic upward/downward bias across millions of orders.
3. **Live Catalog Re-Pricing & Snapshot Freeze:** `CartItem.addedUnitPrice` is stored solely to detect **price drift** since add-to-cart (e.g., alerting the user *"Item price changed from $49 to $55"*). `PricingPipeline` always prices from the **live Catalog**, and `CheckoutOrder` stores the resulting **immutable `PriceSnapshot`** so a catalog edit 2 seconds later cannot alter the captured payment amount or customer receipt.
4. **Proportional Discount Allocation for Partial Refunds:** Cart-level coupons (e.g., `$20` off a `$100` cart of two `$50` items) are allocated proportionally (`$10` per line, assigning any 1-cent remainder deterministically to the highest-value line) so refunding one item later refunds `$40`, not `$50`.

---

## 7. Deep Dive 4: Cart Merge, Idempotent Checkout, Hold Expiry Reaper & Late-Payment Compensation

Once inventory locking and pricing are rock-solid, four real-world lifecycle races separate a toy solution from production-grade Amazon/Walmart LLD.

### 1. Guest-to-Logged-In Cart Merge
A user browses anonymously (`guestCart`), adds 2× `SKU_A` and 1× `SKU_C`, then logs in to an account that already holds 3× `SKU_A` and 1× `SKU_B` (`userCart`).
- **Concurrency Safety:** Acquire locks on *both* carts in sorted `cartId` order (the same deadlock-free ordering rule!) so concurrent tab edits cannot corrupt the merge.
- **Deterministic Conflict Policy:**
  - **Same SKU:** Sum quantities capped by `MAX_PER_USER_QTY` (e.g., `min(2 + 3, maxLimit)`)—never overwrite silently unless product policy specifies "latest wins."
  - **Coupons:** Union valid coupons, keeping the highest-savings non-stackable promo if two conflict.
  - **Lifecycle:** Mark `guestCart` as `MERGED` (tombstone pointer to `userCartId`) so stale browser tabs retry cleanly against the merged cart without duplicating items twice.

### 2. Idempotent Checkout (`idempotencyKey`)
Users double-click "Place Order," mobile apps retry over flaky LTE, and load balancers replay timed-out requests.
- Every `checkout(CheckoutRequest req)` carries a client-generated `idempotencyKey` (e.g., UUID bound to a specific cart version + checkout attempt).
- Maintain a thread-safe `IdempotencyStore` (`ConcurrentHashMap<String, IdempotencyEntry>`). Use `computeIfAbsent` (or an atomic `IN_PROGRESS` `CompletableFuture<CheckoutOrder>`):
  - **Concurrent Duplicate (In-Flight):** Thread 2 sees an existing `IN_PROGRESS` future for the same key and awaits/returns the *same* `CheckoutOrder`—zero duplicate reservations, zero double charges!
  - **Completed Duplicate:** Returns the cached `CheckoutOrder` immediately.
  - **Payload Mismatch:** Store a hash of `(cartId, cartVersion, addressHash)`. If the client reuses the same key with a *different* cart, throw `IdempotencyConflictException` (`409 Conflict`).
- Pass a deterministic derivative (`"pay:" + order.getOrderId()`) to `PaymentGateway.authorize(...)` so even downstream PSP retries cannot double-charge.

### 3. Hold Expiry Reaper (Reclaiming Abandoned Leases)
If a shopper enters checkout, reserves the last GPU for 10 minutes, and closes their laptop, that unit must return to `available` automatically.
- **Mechanism:** Push every `ReservationLease` into a `DelayQueue<ReservationLease>` (or a min-heap prioritized by `expiresAt` polled by a `ScheduledExecutorService` every 1s).
- **Zero-Race Reclamation (Atomic Compare-and-Swap on Lease Status):** What if the Reaper wakes up at `T=10:00.000` at the exact microsecond `PaymentGateway` returns `SUCCESS`?
  - Guard every lease's `status` with an `AtomicReference<LeaseStatus>` (or mutate inside the SKU's `ReentrantLock`).
  - Only **one** transition from `ACTIVE` can ever succeed:
    - Confirm thread tries `lease.compareAndSet(ACTIVE, COMMITTED)`.
    - Reaper thread tries `lease.compareAndSet(ACTIVE, EXPIRED)`.
  - If Confirm wins, Reaper sees `COMMITTED` and becomes a safe no-op. If Reaper wins, it acquires the SKU lock, decrements `reserved`, increments `available`, and marks the order `EXPIRED`—triggering the Late-Payment Compensation flow below!

### 4. Late-Payment Compensation State Machine
What happens when Reaper wins at `T=10:00.000`, releases the last GPU, User B buys it at `T=10:00.500`, and User A's slow 3DS payment webhook finally arrives with `PAYMENT_SUCCEEDED` at `T=10:01.000`?

```text
[INITIATED] --(Multi-SKU Reserve OK)--> [RESERVED (TTL Active)]
     |                                     |               |
     | (Any SKU OOS)         (Pay OK <TTL) |               | (TTL Exp)
     v                                     v               v
[REJECTED_OOS]                        [CONFIRMED]      [EXPIRED]
                                    (Stock Committed)      |
                                                           | (Late Pay!)
                                                           v
                                                   [LATE_PAID_CHECK]
                                                    /             \
                                 (Re-reserve OK)   /               \ (OOS)
                                                  v                 v
                                            [CONFIRMED]     [AUTO_REFUNDED]
```

**Concrete Late-Payment Resolution:**
1. Payment handler tries to transition `CheckoutOrder` from `RESERVED -> CONFIRMED`. It fails because Reaper already moved the order to `EXPIRED`.
2. Order transitions to `LATE_PAID_CHECK`.
3. Engine attempts a **fresh deadlock-free multi-SKU atomic re-reservation** for the order's items:
   - **If stock is still available:** Immediately commit the re-reserved stock, transition order to `CONFIRMED`, and fulfill normally (zero customer friction!).
   - **If another buyer already took the stock (OOS):** Invoke `paymentGateway.refund(paymentTxId, totalMinor, "refund:" + orderId)` idempotently, transition order to `AUTO_REFUNDED`, and notify the customer *"Your checkout session expired and the item sold out; your payment has been automatically refunded."*

---

## 8. Edge Cases & Concurrency Landmines

1. **Holding Locks Across Payment I/O (The #1 LLD Failure):** Never call `PaymentGateway` inside a `synchronized` block or `ReentrantLock`. A 3-second bank timeout stalls every buyer of that SKU and exhausts the thread pool. Always use Phase 1 (lock -> reserve -> unlock) -> Payment I/O -> Phase 2 (lock -> commit/release -> unlock).
2. **Inventory Hoarding / Bot DoS:** Bots open 10,000 checkouts to hold all stock in `RESERVED` leases without paying. Mitigate with per-user active-lease caps (e.g., max 2 active holds per SKU per account), shorter dynamic TTLs during flash sales (e.g., 3 min vs. 15 min), and soft pre-auth checks before granting leases.
3. **Price Change Between Add-to-Cart and Checkout:** Compare `CartItem.addedUnitPrice` against live catalog price during `PricingPipeline`. If price increased, abort with `PriceChangedException` (returning old vs. new price for user confirmation); if price dropped, honor the lower price automatically.
4. **Single-Use Coupon Race Condition:** Two devices logged into the same account click checkout simultaneously with a one-time promo code `WELCOME50`. Guard coupon redemption with an atomic `CouponLedger.tryReserveCoupon(couponId, userId, orderId)` (using `ConcurrentHashMap.putIfAbsent` or DB `UNIQUE(coupon_id, user_id)`) inside Phase 1, releasing it on payment failure or lease expiry.
5. **ABA Problem in Lock-Free CAS:** If `StockState` only tracked `available` (an `AtomicInteger`), stock going `1 -> 0 -> 1` looks unchanged to a stalled thread. Always bundle `(available, reserved, committed, monotonicVersion)` into an immutable `StockState` record inside `AtomicReference` so `version` strictly increases on every mutation.
6. **Wall-Clock Jump (NTP Skew) Breaking Lease Expiry:** `Instant.now()` can jump backward on NTP adjustment. For in-memory `DelayQueue` scheduling, track lease remaining duration using monotonic `System.nanoTime()` alongside `Clock`-derived `Instant` timestamps for logging and persistence.

---

## 9. Clean Thread-Safe Java Code Skeleton

The following self-contained Java 17+ skeleton demonstrates the core concurrency invariants: sorted-SKU deadlock elimination, strict lock release before payment I/O, composable `long`-minor-unit pricing, idempotent checkout deduplication, atomic lease reclamation, and late-payment compensation.

```java
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;

// --- 1. Core Domain Models & Money Value Types ---
enum OrderStatus {
    INITIATED, RESERVED, CONFIRMED, REJECTED_OOS,
    PAYMENT_FAILED, EXPIRED, LATE_PAID_CHECK, AUTO_REFUNDED
}

enum LeaseStatus { ACTIVE, COMMITTED, RELEASED, EXPIRED }

record CartItem(String skuId, int qty, long addedUnitPriceMinor) {}

record StockSnapshot(int available, int reserved, int committed, long version) {}

final class InventoryItem {
    private final String skuId;
    private final ReentrantLock lock;
    // Immutable state + monotonic version prevents ABA & enables CAS reads
    private final AtomicReference<StockSnapshot> state;

    InventoryItem(String skuId, int initialStock, boolean fairLock) {
        this.skuId = skuId;
        this.lock = new ReentrantLock(fairLock);
        this.state = new AtomicReference<>(new StockSnapshot(initialStock, 0, 0, 0L));
    }

    String skuId() { return skuId; }
    ReentrantLock lock() { return lock; }
    StockSnapshot snapshot() { return state.get(); }

    // Called ONLY while holding this.lock (for atomic multi-SKU Phase 1)
    boolean canReserve(int qty) { return qty > 0 && state.get().available() >= qty; }

    void reserveLocked(int qty) {
        StockSnapshot s = state.get();
        if (s.available() < qty) throw new IllegalStateException("Insufficient stock");
        state.set(new StockSnapshot(s.available() - qty, s.reserved() + qty, s.committed(), s.version() + 1));
    }

    void commitLocked(int qty) {
        StockSnapshot s = state.get();
        state.set(new StockSnapshot(s.available(), s.reserved() - qty, s.committed() + qty, s.version() + 1));
    }

    void releaseLocked(int qty) {
        StockSnapshot s = state.get();
        state.set(new StockSnapshot(s.available() + qty, s.reserved() - qty, s.committed(), s.version() + 1));
    }

    // Lock-free Optimistic CAS alternative for single-SKU long-tail reserves
    boolean tryReserveOptimisticCas(int qty, int maxRetries) {
        for (int i = 0; i < maxRetries; i++) {
            StockSnapshot curr = state.get();
            if (curr.available() < qty) return false;
            StockSnapshot next = new StockSnapshot(
                curr.available() - qty, curr.reserved() + qty, curr.committed(), curr.version() + 1);
            if (state.compareAndSet(curr, next)) return true;
        }
        return false; // Caller falls back to pessimistic lock or 503 retry
    }
}

final class ReservationLease implements Delayed {
    final String leaseId, orderId, skuId;
    final int qty;
    final long expireNanos; // Monotonic clock avoids NTP skew
    final AtomicReference<LeaseStatus> status = new AtomicReference<>(LeaseStatus.ACTIVE);

    ReservationLease(String leaseId, String orderId, String skuId, int qty, Duration ttl) {
        this.leaseId = leaseId; this.orderId = orderId;
        this.skuId = skuId; this.qty = qty;
        this.expireNanos = System.nanoTime() + ttl.toNanos();
    }

    @Override public long getDelay(TimeUnit unit) {
        return unit.convert(expireNanos - System.nanoTime(), TimeUnit.NANOSECONDS);
    }
    @Override public int compareTo(Delayed o) {
        return Long.compare(this.expireNanos, ((ReservationLease) o).expireNanos);
    }
}

// --- 2. Composable Pricing Pipeline (Chain of Responsibility, long minor units) ---
record PriceBreakdown(long subtotalMinor, long discountMinor, long taxMinor, long totalMinor) {}

final class PricingContext {
    final Map<String, Integer> skuQty;
    final Map<String, Long> livePricesMinor;
    long subtotalMinor, discountMinor, taxMinor;

    PricingContext(Map<String, Integer> skuQty, Map<String, Long> livePricesMinor) {
        this.skuQty = skuQty; this.livePricesMinor = livePricesMinor;
    }
    long taxableBase() { return Math.max(0L, subtotalMinor - discountMinor); }
    PriceBreakdown freeze() {
        long total = Math.max(0L, taxableBase() + taxMinor);
        return new PriceBreakdown(subtotalMinor, discountMinor, taxMinor, total);
    }
}

interface PricingRule { void apply(PricingContext ctx); }

final class PricingPipeline {
    private final List<PricingRule> rules; // Base -> ItemDisc -> CartPromo -> Loyalty -> Tax
    PricingPipeline(List<PricingRule> rules) { this.rules = List.copyOf(rules); }

    PriceBreakdown evaluate(PricingContext ctx) {
        for (PricingRule rule : rules) rule.apply(ctx);
        return ctx.freeze();
    }

    static long pctOf(long minorAmount, BigDecimal rate) {
        return BigDecimal.valueOf(minorAmount)
            .multiply(rate).setScale(0, RoundingMode.HALF_EVEN).longValueExact();
    }
}

// --- 3. Payment Gateway & CheckoutOrder ---
record PaymentResult(boolean success, String txId, String errorCode) {}

interface PaymentGateway {
    PaymentResult charge(String idempotencyKey, String paymentToken, long amountMinor);
    void refund(String idempotencyKey, String txId, long amountMinor);
}

final class CheckoutOrder {
    final String orderId, idempotencyKey;
    final PriceBreakdown priceSnapshot;
    final List<ReservationLease> leases;
    final AtomicReference<OrderStatus> status;

    CheckoutOrder(String id, String idemKey, PriceBreakdown snap, List<ReservationLease> leases, OrderStatus st) {
        this.orderId = id; this.idempotencyKey = idemKey;
        this.priceSnapshot = snap; this.leases = List.copyOf(leases);
        this.status = new AtomicReference<>(st);
    }
}

// --- 4. Deadlock-Free Checkout Service + Hold Expiry Reaper ---
final class CheckoutService {
    private final Map<String, InventoryItem> inventory;
    private final PricingPipeline pricingPipeline;
    private final PaymentGateway paymentGateway;
    private final DelayQueue<ReservationLease> expiryQueue = new DelayQueue<>();
    private final ConcurrentHashMap<String, CompletableFuture<CheckoutOrder>> idempotency = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, CheckoutOrder> orders = new ConcurrentHashMap<>();
    private final Duration leaseTtl;
    private final Clock clock;

    CheckoutService(Map<String, InventoryItem> inv, PricingPipeline pricing,
                    PaymentGateway gateway, Duration leaseTtl, Clock clock) {
        this.inventory = inv; this.pricingPipeline = pricing;
        this.paymentGateway = gateway; this.leaseTtl = leaseTtl; this.clock = clock;
    }

    // Idempotent entry point: concurrent duplicate keys share the SAME in-flight Future
    CheckoutOrder checkout(String idemKey, Map<String, Integer> requestedSkus,
                           Map<String, Long> livePrices, String paymentToken) {
        CompletableFuture<CheckoutOrder> promise = new CompletableFuture<>();
        CompletableFuture<CheckoutOrder> existing = idempotency.putIfAbsent(idemKey, promise);
        if (existing != null) return existing.join();
        try {
            CheckoutOrder result = executeCheckout(idemKey, requestedSkus, livePrices, paymentToken);
            promise.complete(result);
            return result;
        } catch (RuntimeException ex) {
            idempotency.remove(idemKey, promise); // Allow retry on transient system failure
            promise.completeExceptionally(ex);
            throw ex;
        }
    }

    private CheckoutOrder executeCheckout(String idemKey, Map<String, Integer> reqSkus,
                                          Map<String, Long> livePrices, String paymentToken) {
        String orderId = "ord_" + UUID.randomUUID();
        PriceBreakdown snap = pricingPipeline.evaluate(new PricingContext(reqSkus, livePrices));

        // PHASE 1: Atomic Multi-SKU Reserve (Deadlock-Free via Sorted SKU Lock Order)
        List<ReservationLease> leases = reserveAtomicallySorted(orderId, reqSkus);
        if (leases == null) {
            return new CheckoutOrder(orderId, idemKey, snap, List.of(), OrderStatus.REJECTED_OOS);
        }
        CheckoutOrder order = new CheckoutOrder(orderId, idemKey, snap, leases, OrderStatus.RESERVED);
        orders.put(orderId, order);
        leases.forEach(expiryQueue::offer);

        // PHASE 2: External Payment I/O (ZERO inventory locks held here!)
        PaymentResult pay = paymentGateway.charge("pay:" + orderId, paymentToken, snap.totalMinor());

        if (!pay.success()) {
            order.status.compareAndSet(OrderStatus.RESERVED, OrderStatus.PAYMENT_FAILED);
            releaseActiveLeases(leases, LeaseStatus.RELEASED);
            return order;
        }

        // PHASE 3: Commit Leases OR Run Late-Payment Compensation if Reaper already expired order
        if (order.status.compareAndSet(OrderStatus.RESERVED, OrderStatus.CONFIRMED)) {
            if (commitAllLeases(leases)) return order;
            // Rare edge: Reaper expired a lease just before status CAS; fall through to compensate
            order.status.set(OrderStatus.EXPIRED);
        }
        return compensateLatePayment(order, reqSkus, pay.txId());
    }

    // DEADLOCK ELIMINATION: TreeMap sorts skuIds lexicographically before acquiring any lock
    private List<ReservationLease> reserveAtomicallySorted(String orderId, Map<String, Integer> reqSkus) {
        TreeMap<String, Integer> sorted = new TreeMap<>(reqSkus);
        List<ReentrantLock> acquired = new ArrayList<>(sorted.size());
        try {
            for (String sku : sorted.keySet()) {
                InventoryItem item = Objects.requireNonNull(inventory.get(sku), "Unknown SKU: " + sku);
                if (!item.lock().tryLock(50, TimeUnit.MILLISECONDS)) {
                    throw new IllegalStateException("Contention timeout on SKU " + sku);
                }
                acquired.add(item.lock());
            }
            // Pass 1 (Validate ALL before mutating ANY -> zero partial rollback needed)
            for (var e : sorted.entrySet()) {
                if (!inventory.get(e.getKey()).canReserve(e.getValue())) return null;
            }
            // Pass 2 (Mutate ALL atomically)
            List<ReservationLease> leases = new ArrayList<>(sorted.size());
            for (var e : sorted.entrySet()) {
                inventory.get(e.getKey()).reserveLocked(e.getValue());
                leases.add(new ReservationLease(UUID.randomUUID().toString(), orderId, e.getKey(), e.getValue(), leaseTtl));
            }
            return leases;
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Interrupted acquiring inventory locks", ie);
        } finally {
            for (int i = acquired.size() - 1; i >= 0; i--) acquired.get(i).unlock();
        }
    }

    private boolean commitAllLeases(List<ReservationLease> leases) {
        // Leases are already sorted by skuId (created from TreeMap)
        for (ReservationLease lease : leases) {
            InventoryItem item = inventory.get(lease.skuId);
            item.lock().lock();
            try {
                if (!lease.status.compareAndSet(LeaseStatus.ACTIVE, LeaseStatus.COMMITTED)) {
                    return false;
                }
                item.commitLocked(lease.qty);
            } finally { item.lock().unlock(); }
        }
        return true;
    }

    private void releaseActiveLeases(List<ReservationLease> leases, LeaseStatus targetStatus) {
        for (ReservationLease lease : leases) {
            InventoryItem item = inventory.get(lease.skuId);
            item.lock().lock();
            try {
                if (lease.status.compareAndSet(LeaseStatus.ACTIVE, targetStatus)) {
                    item.releaseLocked(lease.qty);
                }
            } finally { item.lock().unlock(); }
        }
    }

    // Late-payment compensation: try fresh atomic re-reserve; if OOS -> auto-refund
    private CheckoutOrder compensateLatePayment(CheckoutOrder order, Map<String, Integer> reqSkus, String txId) {
        order.status.set(OrderStatus.LATE_PAID_CHECK);
        List<ReservationLease> fresh = reserveAtomicallySorted(order.orderId, reqSkus);
        if (fresh != null && commitAllLeases(fresh)) {
            order.status.set(OrderStatus.CONFIRMED);
            return order;
        }
        paymentGateway.refund("refund:" + order.orderId, txId, order.priceSnapshot.totalMinor());
        order.status.set(OrderStatus.AUTO_REFUNDED);
        return order;
    }

    // Background Hold Expiry Reaper loop (run on dedicated daemon thread)
    void runReaperLoop() {
        while (!Thread.currentThread().isInterrupted()) {
            try {
                ReservationLease expired = expiryQueue.take(); // Blocks until earliest TTL hits 0
                CheckoutOrder order = orders.get(expired.orderId);
                if (order != null && order.status.compareAndSet(OrderStatus.RESERVED, OrderStatus.EXPIRED)) {
                    releaseActiveLeases(order.leases, LeaseStatus.EXPIRED);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
```

---

## 10. Interviewer Curveballs & Follow-Up Drills

**Q1: Your `ReentrantLock` works in one JVM, but what happens when Walmart/Amazon scales `CheckoutService` horizontally across 50 stateless pods?**
> In-memory `ReentrantLock` only serializes threads inside a single JVM. Across multiple pods, move Phase 1 atomicity either to **sharded PostgreSQL** (`SELECT ... FROM inventory WHERE sku_id IN (...) ORDER BY sku_id FOR UPDATE`—still sorted to prevent DB deadlocks!) or to **Redis Lua scripts** (atomic per hash-slot) paired with a durable outbox. Even better, route requests by SKU partition or shard hot SKUs into **inventory buckets** (`SKU_PS5#0..15`, each holding 1/16th of stock) to eliminate single-row hot-spot contention during flash sales.

**Q2: What if a flash-sale item has 100,000 units and 500,000 users click Buy at once—won't a single `ReentrantLock` on `SKU_PS5` still become a serial bottleneck?**
> Yes! For mega-hot SKUs, **split the SKU's stock across $K$ virtual sub-buckets** (e.g., `SKU_PS5_B0` through `SKU_PS5_B31`, each with its own `ReentrantLock` and `100,000 / 32 = 3,125` units). Threads hash `userId % 32` to pick a bucket, increasing lock parallelism 32x. Only when a bucket drops to `0` does a thread probe sibling buckets (in sorted bucket order to stay deadlock-free) or trigger background rebalancing.

**Q3: Why not lock inventory at "Add to Cart" time instead of "Checkout" time?**
> Locking at Add-to-Cart lets millions of casual window-shoppers (where cart abandonment is ~70%) wipe out sellable inventory in seconds and makes bot hoarding trivial. Standard e-commerce (Amazon/Walmart) uses **optimistic unreserved carts** during browsing and acquires a short **TTL Reservation Lease** only when the user clicks "Proceed to Checkout" (or on "Place Order" for ultra-high-demand drops). Only timed-seat domains (Ticketmaster, airlines) reserve on selection with aggressive 5-minute countdowns.

**Q4: Look closely at `commitAllLeases()` in your code—what if a 3-SKU order commits SKU 1, then Reaper somehow expires SKU 2 before SKU 2 commits?**
> Great catch! Because `Reaper` first runs `order.status.compareAndSet(RESERVED, EXPIRED)` before calling `releaseActiveLeases()`, and `executeCheckout` first runs `order.status.compareAndSet(RESERVED, CONFIRMED)` before calling `commitAllLeases()`, the **order-level atomic CAS acts as a single fencing gate**: strictly *one* of Reaper or Checkout can win the `OrderStatus` transition! Thus a partial commit/expire split cannot happen unless Reaper bypasses the order gate; for belt-and-suspenders safety, if `commitAllLeases` ever rolled back partially, we would only compensate the un-committed leases.

**Q5: What if the process crashes right after `PaymentGateway.charge()` succeeds, before Phase 3 (`commitAllLeases`) persists `CONFIRMED`?**
> In-memory leases vanish on crash, so in production every Phase 1 reservation and `CheckoutOrder` state is persisted durably (e.g., SQL transaction) before calling the PSP, and a **Write-Ahead `PAYMENT_PENDING` record** is written with deterministic key `"pay:" + orderId`. On restart, a **Recovery Sweeper** queries the PSP using `"pay:" + orderId`: if the PSP settled the charge, the sweeper runs Phase 3 (or `compensateLatePayment` if the DB lease expired while down).

**Q6: How do you handle `tryLock` timeout livelock when two large 20-SKU carts keep contending and retrying simultaneously?**
> Pair **sorted lock acquisition** (which guarantees zero deadlock) with **exponential backoff + randomized jitter** on `tryLock` failure, plus a **bounded retry budget** (e.g., max 3 retries before failing fast with `429/503 Retry-After`). Randomized jitter breaks lockstep retry synchronization between colliding threads.

---

## 11. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key LLD & Concurrency Decision |
| :--- | :--- |
| **Core Invariant** | `available >= 0` and `available + reserved + committed == total`; zero overselling. |
| **Locking Strategy** | **Two-Phase TTL Reservation Leases** over **Fine-Grained Per-SKU `ReentrantLock`** (CAS `AtomicReference` for single-SKU long-tail; stock bucketing for flash-sale hot SKUs). |
| **Deadlock Elimination** | Sort all cart `skuId`s **lexicographically** (`TreeMap`) before acquiring any lock -> breaks circular wait mathematically. Unlock in reverse order in `finally`. |
| **I/O Lock Hygiene** | **Never** hold SKU locks across `PaymentGateway` calls. Hold locks `< 1ms` in Phase 1 (Reserve) and Phase 3 (Commit/Release) only. |
| **Pricing & Money** | Stateless **Chain of Responsibility** (`Base -> ItemDisc -> Promo -> Loyalty -> Tax`) using `long` minor units + `HALF_EVEN` rounding -> freeze immutable `PriceSnapshot`. |
| **Idempotency** | `ConcurrentHashMap<idemKey, CompletableFuture<CheckoutOrder>>` deduplicates in-flight double-clicks; deterministic `"pay:" + orderId` prevents PSP double-charges. |
| **Expiry & Late Pay** | `DelayQueue` **Hold Expiry Reaper** races against Checkout via a single `OrderStatus` CAS gate; late payments trigger `LATE_PAID_CHECK` -> atomic re-reserve OR idempotent `AUTO_REFUNDED`. |
| **Cart Merge** | Lock both `guestCart` and `userCart` in sorted `cartId` order; sum quantities up to `maxLimit`; tombstone guest cart. |
