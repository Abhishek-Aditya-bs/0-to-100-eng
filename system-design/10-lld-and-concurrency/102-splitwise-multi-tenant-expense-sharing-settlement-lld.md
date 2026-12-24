# Design a Splitwise / Multi-Tenant Expense Sharing & Settlement Service

> **Target Context:** FinTech OOD & LLD (Adobe, Amazon, Intuit, JPMorgan Chase)

---

## 1. Problem Overview & Core OOD/Concurrency Tensions

A Multi-Tenant Expense Sharing & Settlement Service (like Splitwise for consumers, or shared team-expense workspaces embedded in Intuit/corporate cards) tracks shared expenses across groups of users, splits costs via pluggable rules, maintains real-time net balances per currency, and computes minimal settlement transfers so everyone squares up with the fewest possible payments. Unlike a naive CRUD app, this is an **in-memory & transactional FinTech ledger problem** wrapped inside strict object-oriented design and concurrency boundaries.

Three core engineering tensions define this LLD interview:

1. **Exact Integer Arithmetic vs. Indivisible Splits:** Splitting `$100.00` equally across 3 friends or `33.33% / 33.33% / 33.34%` using `double` silently leaks or creates pennies (`$99.99` or `$100.01`), breaking the fundamental **zero-sum accounting invariant** (`SUM(net_balances) == 0`).
2. **Minimum Cash-Flow Optimality vs. Computational Tractability:** Minimizing total settlement transactions in a group is **NP-Complete** (equivalent to partitioning balances into the maximum number of disjoint zero-sum subsets). A fast `O(N log N)` greedy heap guarantees `<= N - 1` transfers, while exact Bitmask DP (`O(N * 2^N)`) achieves the theoretical minimum `N - K` for small groups (`N <= 16`) before blowing up exponentially.
3. **Concurrent Mutations vs. Audit-Grade Immutability & Tenant Isolation:** Multiple users in the same group concurrently add expenses, edit old receipts, record partial settlements, and query simplified debts across thousands of isolated tenants. Overwriting balances in place destroys audit trails; locking per user invites deadlocks; locking globally destroys throughput.

---

## 2. Requirements, Invariants & Scope

### Functional Requirements
1. **Multi-Tenant Group Management:** Isolate organizations/workspaces (`Tenant`), manage `User` memberships inside `Group`s, and strictly forbid cross-tenant expense or settlement visibility.
2. **Pluggable Expense Splits:** Record expenses paid by one or multiple payers using extensible split rules: `EQUAL`, `EXACT`, `PERCENTAGE` (basis points), and `SHARE` (weighted ratios), guaranteeing exact minor-unit conservation.
3. **Multi-Currency Balance Tracking:** Track per-group and per-user net balances independently per ISO-4217 currency (`USD`, `EUR`, `JPY`, `KWD`) without silent FX distortion.
4. **Immutable Expense Edits & Deletes:** Support editing or deleting historical expenses via append-only compensating reversals so `BalanceSheet` and `AuditLedger` remain mathematically reconciled.
5. **Debt Simplification & Settlement Execution:** Generate minimum-transfer settlement plans for a group/currency and record explicit `SettlementTransaction`s (partial or full) to reduce debt.

### Non-Functional Requirements & Correctness Invariants
| Dimension | Strict Guarantee / Constraint |
| :--- | :--- |
| **Zero-Sum Invariant** | For every `(tenantId, groupId, currency)`, `SUM(balanceSheet.values()) == 0` before and after every atomic operation. |
| **Exact Money Math** | Zero `float`/`double` in financial state. All amounts stored as `long` minor units + ISO-4217 `Currency` scale. |
| **Idempotency** | Retrying `addExpense(expenseId)` or `settle(settlementId)` never double-applies balances; returns the original committed result. |
| **Concurrency & Liveness** | Linearizable per-group balance updates with **zero deadlocks** and **zero writer starvation** under high concurrent read/write load. |
| **Extensibility (OCP)** | Adding a new split rule (e.g., itemized receipt tax/tip split) requires adding one `SplitStrategy` implementation with zero edits to `ExpenseService`. |
| **Multi-Tenant Isolation** | Hard tenant boundary enforced on every command, lock key, repository lookup, and idempotency namespace. |

### Out of Scope
- External bank/UPI/ACH payout rail execution (we model the `SettlementTransaction` ledger record and status lifecycle, not PSP card acquiring).
- Distributed consensus across multi-region databases (focus is single-node/service OOD, data structures, algorithms, and JVM concurrency, with clean repository seams for DB persistence).
- OCR receipt scanning and push notification delivery.

---

## 3. Core Entities & ASCII Class Diagram

Every domain class has a single responsibility and clear mutability boundary: **Value Objects** (`Money`, `Split`, `Expense`, `AuditEntry`) are strictly **immutable**, while `BalanceSheet` is mutated **exclusively** inside the group's write-lock critical section.

| Entity | Role & Mutability | Key Fields |
| :--- | :--- | :--- |
| `Tenant` | Hard isolation boundary (SaaS org / app) | `tenantId`, `name`, `defaultCurrency`, `active` |
| `User` | Participant scoped to a `Tenant` | `tenantId`, `userId`, `displayName` |
| `Group` | Expense & locking scope within a `Tenant` | `tenantId`, `groupId`, `memberIds`, `version` |
| `Money` | Immutable exact currency value object | `minorUnits (long)`, `currency (ISO-4217)` |
| `Expense` | Immutable versioned financial event | `expenseId`, `tenantId`, `groupId`, `paidBy`, `total`, `splits`, `status`, `supersedesId` |
| `Split` | Immutable share owed by one participant | `userId`, `amountMinor (long)` |
| `BalanceSheet` | Per-group, per-currency net map (`+` owed, `-` owes) | `Map<Currency, Map<UserId, Long>>` |
| `SettlementTransaction` | Immutable payment reducing debt | `settlementId`, `tenantId`, `groupId`, `fromUser`, `toUser`, `money`, `fxSnapshot` |
| `AuditLedger` | Append-only double-entry / delta journal | `entryId`, `tenantId`, `groupId`, `refId`, `type (EXPENSE|REVERSAL|SETTLE)`, `deltas`, `ts` |

### ASCII Class Diagram

```text
+--------------------+         1..* +--------------------+
|       Tenant       |<>----------->|       Group        |
+--------------------+              +--------------------+
| - tenantId: String |              | - groupId: String  |
| - name: String     |              | - tenantId: String |
+---------+----------+              | - members: Set<Id> |
          | 1..*                    +----+----------+----+
          v                              | 1        | 1
+--------------------+                   |          v
|        User        |                   |  +--------------------------+
+--------------------+                   |  |      BalanceSheet        |
| - userId: String   |                   |  +--------------------------+
| - tenantId: String |                   |  | - net: Map<Curr,         |
+--------------------+                   |  |        Map<UserId, Long>>|
                                         |  +--------------------------+
+--------------------+ 1   1..* +--------+------+  | + applyDeltas()   |
|  Expense (Immut)   |<-------->|     Split     |  | + snapshot(curr)  |
+--------------------+          +---------------+  +-------------------+
| - expenseId: Str   |          | - userId: Str |
| - paidBy: Map<U,L> |          | - owed: long  |  +-------------------+
| - total: Money     |          +---------------+  | SettlementTxn     |
| - status: Enum     |                             +-------------------+
| - supersedesId:Str |                             | - settlementId    |
+---------+----------+                             | - fromUser/toUser |
          | logs to                                | - money: Money    |
          v                                        | - fxRateSnapshot  |
+--------------------+                             +-------------------+
|    AuditLedger     |
+--------------------+       +---------------------------------------+
| - entries: List    |       |       <<interface>> SplitStrategy     |
| + append(entry)    |       +---------------------------------------+
+--------------------+       | + computeSplits(total, inputs): List  |
                             +-------------------+-------------------+
+----------------------------+                   ^
|    <<interface>>           |       +-----------+-----------+-------+
|    DebtSimplifier          |       |           |           |       |
+----------------------------+   EqualSplit  ExactSplit  PctSplit ShareSplit
| + simplify(netMap): List   |
+-------------+--------------+
              ^
     +--------+--------+
     |                 |
GreedyHeapSimplifier  ExactBitmaskDpSimplifier  (Hybrid: N<=16 -> Exact)
```

---

## 4. Key Interfaces & Design Patterns Applied

Rather than forcing patterns where they don't belong, each pattern directly resolves one of our core FinTech or concurrency tensions:

| Pattern | Where Applied | Concrete Engineering Benefit |
| :--- | :--- | :--- |
| **Strategy Pattern** | `SplitStrategy` (`Equal`, `Exact`, `Percentage`, `Share`) & `DebtSimplifier` (`GreedyHeap`, `ExactBitmaskDP`) | Decouples split math and graph optimization from `ExpenseService`; honors Open/Closed Principle and makes edge-case unit testing trivial. |
| **Factory / Registry** | `SplitStrategyRegistry` (`EnumMap<SplitType, SplitStrategy>`) | Eliminates `if/else` or `switch` cascades in the service layer; allows tenant-specific custom split plugins. |
| **Immutable Value Object** | `Money`, `Split`, `Expense`, `SettlementTransaction`, `AuditEntry` | Thread-safe by construction (safe to share across threads without defensive copying) and guarantees historical financial records are never mutated. |
| **Compensating Reversal (Ledger)** | `ExpenseService.editExpense()` / `deleteExpense()` | Preserves immutable audit trails by posting `-1 * oldDeltas` before applying `+1 * newDeltas` inside a single atomic write lock. |
| **Per-Entity Lock Striping (RWLock)** | `GroupLockManager` (`TenantGroupKey -> Fair ReentrantReadWriteLock`) | Serializes concurrent mutations within one group while allowing parallel writes across distinct groups/tenants and concurrent reads within the same group. |

---

## 5. Deep Dives & Engineering Trade-Offs

With the core domain structure established, four engineering challenges determine whether this design survives a senior FinTech LLD bar.

### Deep Dive 1: Pluggable Split Strategy & Exact Penny-Remainder Distribution

#### The Bottleneck & Failure Scenario
Floating-point arithmetic (`double` / `float`) is fatal in expense splitting: `100.00 / 3 = 33.333333...`, which rounds to `33.33 * 3 = 99.99` — silently destroying `$0.01` on every 3-way dinner. Worse, percentage splits like `33.33% + 33.33% + 33.34%` on `$10.01` produce fractional cents for *every* participant. If two servers or retries assign the extra penny differently (e.g., iterating over an unordered `HashSet`), idempotent replays diverge and balance sheets drift out of reconciliation.

#### Trade-Off Matrix (Remainder Distribution Policy)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Floating-Point Rounding (`Math.round`)** | 1 line of code. | Violates zero-sum invariant (`SUM != total`); accumulates silent cent drift. | Never in FinTech. |
| **B. Assign Remainder to Payer Always** | Simple; exact sum. | Unfair if the same person always pays; breaks with multi-payer expenses or when payer isn't a split participant. | Toy prototypes only. |
| **C. Truncate + Largest-Remainder (Hamilton Method) + Deterministic Tie-Breaker** | Mathematically exact (`SUM == total`); handles `EQUAL`, `PERCENTAGE`, and `SHARE` under one unified math model; 100% deterministic across retries. | Slightly more code (integer division + sort by remainder). | **Chosen Approach** (FinTech standard). |

#### Concrete Mechanics
1. **Unified Integer Math:** Represent `Money` as `long minorUnits` (`$100.00` USD -> `10000`, `¥1500` JPY -> `1500`, `10.500` KWD -> `10500`). Represent percentages in integer **basis points** (`100.00% = 10_000 bps`), validated strictly to `SUM(bps) == 10_000`.
2. **Largest-Remainder (Hamilton) Algorithm:** Notice that `EQUAL` (all weights `= 1`), `PERCENTAGE` (weights `= bps`), and `SHARE` (weights `= ratio`) are all special cases of **weighted integer apportionment**:
   - Let `W = SUM(weight_i)` and `T = totalMinor`.
   - Using `BigInteger` (or overflow-checked `long`) for `num_i = T * weight_i`:
     - `base_i = num_i / W` (exact integer floor)
     - `rem_i  = num_i % W` (exact fractional numerator `rem_i / W`)
   - Compute `leftover = T - SUM(base_i)` (strictly `0 <= leftover < N`).
   - Sort participants by **`rem_i DESC`**, breaking ties deterministically (e.g., `userId ASC`, or rotating fairly per expense via `SHA-256(expenseId + ":" + userId)` so the same user doesn't eat the extra cent on every dinner while remaining 100% deterministic on retries!).
   - Add `+1` minor unit to the first `leftover` participants.

```text
Example A (EqualSplit): $100.00 (10000 cents) / 3 [alice, bob, carol]
  weights = [1, 1, 1], W = 3
  base_i  = 10000 / 3 = 3333  (sum = 9999, leftover = 1 cent)
  rem_i   = [1, 1, 1] -> tie broken deterministically (alice first)
  Result  = [alice: 3334 ($33.34), bob: 3333 ($33.33), carol: 3333 ($33.33)]
  Verify  : 3334 + 3333 + 3333 == 10000 cents (EXACT!)

Example B (ShareSplit): $10.00 (1000 cents) by shares [1, 2, 4] (W = 7)
  num_i   = [1000, 2000, 4000]
  base_i  = [ 142,  285,  571]  -> sum = 998, leftover = 2 cents
  rem_i   = [   6,    5,    3]  -> top 2 remainders: user0(6), user1(5)
  Result  = [ 143,  286,  571]  -> 143 + 286 + 571 == 1000 cents (EXACT!)
```

3. **Multi-Payer Support (`paidBy: Map<UserId, Long>`):** Validate `SUM(paidBy.values()) == totalMinor`. Each user's net delta is `delta[u] = paidBy.getOrDefault(u, 0) - owed[u]`; because `SUM(paidBy) == totalMinor == SUM(owed)`, `SUM(delta) == 0` holds unconditionally.

### Deep Dive 2: Debt Simplification — Greedy Dual-Heap vs. Exact Bitmask DP

#### The Bottleneck & Failure Scenario
After 50 expenses in a 6-person trip, raw pairwise tracking yields up to `N(N-1)/2 = 15` bidirectional debts (`A owes B`, `B owes C`, `C owes A`). Users hate making 15 Venmo/UPI transfers when 4 transfers clear every single balance. First, we collapse the pairwise graph into a **1D net-balance vector** `net[u]` per `(groupId, currency)` where `net[u] > 0` is a creditor (owed money) and `net[u] < 0` is a debtor (owes money), dropping `net[u] == 0`. Now the hard question: *How do we settle `N` non-zero balances in the absolute minimum number of transfers?*

#### Trade-Off Matrix (Minimum Cash-Flow Algorithms)
| Approach | Complexity | Max Transfers | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **A. Pairwise Edge Netting Only** | `O(E)` | `N(N-1)/2` | Preserves original who-owed-whom edges. | Terrible UX; cycles (`A->B->C->A`) never cancel. | Only if users explicitly disable simplification. |
| **B. Greedy Max-Creditor / Max-Debtor Dual-Heap** | `O(N log N)` | `<= N - 1` | Blazing fast even for 10,000-member groups; trivial to implement. | **Suboptimal** when disjoint zero-sum subsets exist (misses `N - K` optimum). | Large groups (`N > 16`). |
| **C. Exact Subset-Sum Backtracking** | `O((N-1)!)` | `N - K` (Exact) | Finds true minimum transfers. | Exponential blowup; hangs at `N >= 13` without heavy pruning. | Tiny groups (`N <= 10`). |
| **D. Exact Prefix-Sum Bitmask DP + Hybrid Fallback** | `O(N * 2^N)` (`N<=16`) / `O(N log N)` (`N>16`) | `N - K` (Exact for `N<=16`) | Optimal `N - K` in `~2ms` for `N=16` (99.9% of Splitwise groups); gracefully degrades to Greedy Heap for huge groups. | Uses `O(2^N)` (~512 KB at `N=16`) temporary array. | **Chosen Approach**. |

#### Concrete Mechanics & Proof Counterexample
**Key Graph Theorem:** Any settlement plan is a directed forest over `N` non-zero nodes where every connected component has zero net sum. A component of `m` nodes requires `m - 1` edges (a spanning tree). Therefore, partitioning `N` balances into **`K` disjoint non-empty zero-sum subsets** requires exactly **`SUM(m_i - 1) = N - K`** transfers! Minimizing transfers is strictly equivalent to **maximizing `K`**.

Look at a concrete 6-person group with **zero** trivial 2-way matches (`a + b == 0`):
`Balances: A(+8), B(+7), C(-6), D(-5), E(-3), F(-1)`

```text
GREEDY MAX-HEAP (Pairs largest + with largest -):        -> 5 TRANSFERS (N-1)
  1. C(-6) -> A(+8) : $6   | rem: A(+2), B(+7), D(-5), E(-3), F(-1)
  2. D(-5) -> B(+7) : $5   | rem: A(+2), B(+2), E(-3), F(-1)
  3. E(-3) -> A(+2) : $2   | rem: B(+2), E(-1), F(-1)
  4. E(-1) -> B(+2) : $1   | rem: B(+1), F(-1)
  5. F(-1) -> B(+1) : $1   | rem: ALL ZERO

EXACT BITMASK DP (Finds K=2 disjoint zero-sum subsets):  -> 4 TRANSFERS (N-K)
  Subset 1: { A(+8), D(-5), E(-3) } (sum=0) -> D->A: $5, E->A: $3  (2 txns)
  Subset 2: { B(+7), C(-6), F(-1) } (sum=0) -> C->B: $6, F->B: $1  (2 txns)
```

**How the `O(N * 2^N)` Bitmask DP works (40x faster than `O(3^N)` submask DP):**
1. **Step 1 (Pre-Pruning):** First greedily eliminate all exact 2-way complements (`bal[i] + bal[j] == 0`), because a pair of size 2 can never be split further and always contributes `+1` to `K` (optimal by exchange argument!). This shrinks `N` before DP even starts.
2. **Step 2 (Hybrid Dispatch):** If remaining `N <= 16`, run **Bitmask DP**:
   - Precompute `sum[mask]` for all `2^N` masks in `O(2^N)`.
   - `dp[mask]` = maximum number of zero-sum prefix boundaries reachable when adding elements of `mask` one at a time:
     `dp[mask] = max_{i in mask} ( dp[mask ^ (1 << i)] ) + (sum[mask] == 0 ? 1 : 0)`
   - Record `parentBit[mask]` to reconstruct the exact `K` disjoint zero-sum subsets in `O(N)` by walking backwards from `(1 << N) - 1` and slicing whenever `sum[cur] == 0`.
   - Inside each minimal zero-sum subset, run the greedy matcher to emit `|S| - 1` concrete transfers (total = `N - K`).
3. **Step 3 (Fallback):** If remaining `N > 16`, run the **`O(N log N)` Dual Max-Heap** (`PriorityQueue` of creditors + `PriorityQueue` of debtors), matching top-of-heap against top-of-heap until empty (`<= N - 1` transfers).

### Deep Dive 3: Multi-Currency Isolation & Immutable Expense Edits/Deletes

#### The Bottleneck & Failure Scenario
Two real-world FinTech bugs destroy user trust immediately:
1. **Silent FX Drift:** A group travels to Tokyo and logs expenses in `USD` (flights) and `JPY` (ramen). If the service converts `JPY -> USD` on the fly using today's live spot rate, Alice's historical debt fluctuates every morning and never matches her credit card statement.
2. **Mutable Expense Corruption:** Bob logs a `$90` dinner, later realizes he misread the receipt, and edits it to `$120` (or deletes it). If the service overwrites `Expense` fields in place or applies ad-hoc diffs without an audit log, a crash mid-edit or a dispute 30 days later leaves zero proof of why Carol's balance jumped by `$10`.

#### Trade-Off Matrix (Expense Mutation Strategy)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. In-Place `UPDATE` / `DELETE` + Recompute Group Balances** | Simple schema; no reversal rows. | Destroys audit history; `O(E)` full replay on every edit is slow for long-lived groups. | Never in FinTech. |
| **B. Pure Event Sourcing (No Materialized `BalanceSheet`)** | Perfect audit trail. | Every balance query scans full expense history unless snapshots are maintained. | Cold analytics pipelines. |
| **C. Immutable Versioned Expense + Reversal Ledger + Incremental `BalanceSheet`** | `O(K)` incremental balance updates (where `K` = participants in expense); 100% immutable SOX/audit trail; zero-sum invariant preserved at every step. | Slightly more storage (old version + reversal entry retained). | **Chosen Approach** (Double-entry gold standard). |

#### Concrete Mechanics
1. **Strict Currency Bucketing:** `BalanceSheet` stores `Map<Currency, Map<UserId, Long>>`. `USD` debts only net against `USD`; `JPY` debts only net against `JPY`. Cross-currency settlement is allowed **only** when a user explicitly initiates a `SettlementTransaction` with a user-approved, frozen **`FxRateSnapshot`** (`fromCurrency`, `toCurrency`, `rateScaled`, `capturedAt`), which records explicit debit/credit entries in each respective currency bucket plus an FX reference.
2. **Immutable Edit & Delete via Compensating Reversals:**
   - **Delete (`expenseId`):** Acquire group write lock -> verify expense is `ACTIVE` -> mark status `VOIDED` (never physically deleted!) -> compute `reversalDeltas = negate(originalDeltas)` -> apply `reversalDeltas` to `BalanceSheet` -> append `AuditEntry(REVERSAL, refId=expenseId, reversalDeltas)` to `AuditLedger`.
   - **Edit (`oldExpenseId` -> `newExpenseId`):** Inside **one single group write-lock critical section**, atomically execute **Reversal(old)** + **Apply(new)** linked via `newExpense.supersedesExpenseId = oldExpenseId`. No concurrent reader can *ever* observe an intermediate state where the old expense vanished before the new one appeared!

```text
[Edit exp_101: $90 -> $120] (Inside Single Group Write Lock)
   |
   +--> 1. Verify exp_101.status == ACTIVE; transition -> SUPERSEDED
   +--> 2. Apply REVERSAL deltas of exp_101 (-$90) to BalanceSheet
   +--> 3. Apply ACTIVE   deltas of exp_102 (+$120, supersedes=exp_101)
   +--> 4. Append AuditLedger [REVERSAL(exp_101), EXPENSE(exp_102)]
   +--> 5. Release Write Lock  --> BalanceSheet net change: +$30 (Atomic!)
```

### Deep Dive 4: Thread-Safe Group Locking, Idempotency & Multi-Tenant Isolation

#### The Bottleneck & Failure Scenario
Imagine a 20-person company offsite (Tenant A) where 5 people upload receipts simultaneously while 2 people click "Settle Up" and 10 people refresh the "Who Owes Whom" screen—all while Tenant B runs its own concurrent trips on the same JVM:
- **Lost Updates & Torn Reads:** Unsynchronized `HashMap` updates lose deltas; reading a `BalanceSheet` mid-expense shows `SUM(net) != 0` (corrupting Debt Simplification!).
- **Deadlock Trap:** Locking individual `User` objects (`synchronized(userA) { synchronized(userB) }`) deadlocks immediately if Thread 1 processes `(Alice -> Bob)` while Thread 2 processes `(Bob -> Alice)`. Even canonical user-ID lock ordering breaks down on multi-user group edits (locking 10 users across overlapping groups causes severe lock contention and convoying).
- **Duplicate Retries:** Mobile clients on spotty Wi-Fi retry `POST /expenses` after a timeout, accidentally applying `$120` twice.
- **Cross-Tenant Leakage & Lock OOM:** Unscoped IDs allow Tenant B to query `group_1` of Tenant A; storing a permanent `ReentrantReadWriteLock` per group in an unbounded `ConcurrentHashMap` leaks memory across millions of short-lived tenant groups.

#### Trade-Off Matrix (Concurrency Control)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Coarse Global Lock (`synchronized(service)`)** | Zero deadlocks; trivial. | Serializes all tenants and groups on 1 CPU core. | Never in multi-tenant prod. |
| **B. Per-User Ordered Locks (`lock(u1)..lock(uk)`)** | Fine-grained for 2-user transfers. | Acquiring `K` locks per group expense creates lock-convoy overhead and cannot give an atomic group snapshot without locking all members. | Point-to-point P2P wallets without groups. |
| **C. Per-Group Fair `ReentrantReadWriteLock` + Lock Striping/Bounded Cache + Idempotency Key** | Zero deadlocks (single lock per op); parallel writes across different groups/tenants; concurrent readers within a group; fair mode prevents writer starvation. | Writes within the *exact same* group serialize (acceptable: a single group rarely exceeds a few writes/sec). | **Chosen Approach**. |

#### Concrete Mechanics
1. **Single-Lock Hierarchy (Deadlock-Free by Construction):** Every operation mutates or reads **one** `(tenantId, groupId)`. Acquiring at most one lock per operation makes circular wait (`Coffman condition #4`) mathematically impossible!
2. **Minimize Critical Section Duration:** Perform tenant auth checks, input validation, `SplitStrategy.computeSplits()` math, and immutable `Expense` construction **outside** the lock. Acquire `writeLock()` **only** for: (a) idempotency check (`expenseId` already committed?), (b) `BalanceSheet.applyDeltas()`, (c) `AuditLedger.append()`, and (d) recording the idempotency token.
3. **Read-Heavy Concurrency & Snapshot Isolation:** `getSimplifiedDebts()` acquires `readLock()` **only** long enough to copy the currency's net-balance map (`O(N)` snapshot), releases `readLock()` immediately, and runs the `O(N * 2^N)` Bitmask DP **completely lock-free** on the local snapshot! Thus heavy simplification math never blocks incoming expenses.
4. **Preventing Writer Starvation & Lock Map OOM:**
   - Instantiate `new ReentrantReadWriteLock(true)` (**fair mode**) so a steady stream of `getBalances()` readers cannot starve a waiting `addExpense()` writer.
   - To prevent unbounded lock-object memory growth across millions of idle tenants, use either **Fixed-Size Striped Locks** (e.g., `Striped.readWriteLock(4096)` keyed by `TenantGroupKey` — bounded O(1) RAM, tiny hash-collision probability) or a **weak-referenced / LRU lock cache** (evicting only unlocked entries). In our Java skeleton below, we use a clean `StripedGroupLockManager` (`ReentrantReadWriteLock[]` power-of-two stripes) — zero GC churn, zero OOM risk, zero eviction race bugs!
5. **Multi-Tenant Defense-in-Depth:**
   - Every service method takes an explicit `TenantContext(tenantId, actorUserId)`.
   - All storage maps and idempotency keys are composite-keyed by `TenantScopedKey(tenantId, id)`.
   - Before any write, verify `group.tenantId().equals(ctx.tenantId())` and that every user in `paidBy` and `splitInputs` is a verified member of that tenant's group.

```text
Thread 1: addExpense(T1, G1, exp_9)    Thread 2: simplifyDebts(T1, G1, USD)
  |                                      |
  |--[Lock-Free] Auth + Split Math       |
  |-- Acquire WRITE lock (T1, G1)        |-- Wait on Fair READ lock (T1, G1)
  |   1. Dedup check (exp_9 seen?)       |   (No writer starvation!)
  |   2. BalanceSheet.applyDeltas()      |
  |   3. AuditLedger.append()            |
  |-- Release WRITE lock                 |
                                         |-- Acquire READ lock (T1, G1)
                                         |   Copy net map snapshot (O(N))
                                         |-- Release READ lock (microseconds!)
                                         |--[Lock-Free] Bitmask DP / Max-Heap
```

---

## 6. Clean, Thread-Safe Java Code Skeleton

The following production-style Java 21 skeleton demonstrates exact minor-unit money, Hamilton remainder distribution, hybrid Exact Bitmask DP + Greedy Heap simplification, multi-tenant isolation, idempotency, immutable reversals, and fair striped `ReentrantReadWriteLock` concurrency.

```java
import java.math.BigInteger;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;

// ===================== 1. IMMUTABLE VALUE OBJECTS =====================
public record TenantContext(String tenantId, String actorUserId) {}
public record TenantGroupKey(String tenantId, String groupId) {}
public record TenantEntityKey(String tenantId, String entityId) {}
public record Split(String userId, long amountMinor) {}
public record SplitInput(String userId, long value) {} // weight, bps, or exact cents
public record SettlementTransfer(String fromUser, String toUser, long amountMinor, Currency curr) {}
public enum SplitType { EQUAL, EXACT, PERCENTAGE, SHARE }
public enum ExpenseStatus { ACTIVE, SUPERSEDED, VOIDED }

public record Money(long minorUnits, Currency currency) {
    public Money {
        Objects.requireNonNull(currency, "currency");
        if (minorUnits <= 0) throw new IllegalArgumentException("Amount must be > 0");
    }
}

public record Expense(
    String expenseId, String tenantId, String groupId, Map<String, Long> paidByMinor,
    Money total, List<Split> splits, ExpenseStatus status, String supersedesId, Instant ts
) {
    public Map<String, Long> toNetDeltas() {
        Map<String, Long> d = new HashMap<>();
        paidByMinor.forEach((u, amt) -> d.merge(u, amt, Long::sum));
        for (Split s : splits) d.merge(s.userId(), -s.amountMinor(), Long::sum);
        return Collections.unmodifiableMap(d);
    }
}

// ===================== 2. PLUGGABLE SPLIT STRATEGIES =====================
public interface SplitStrategy {
    List<Split> computeSplits(Money total, List<SplitInput> inputs);

    /** Unified Hamilton Largest-Remainder apportionment: guarantees SUM == totalMinor */
    static List<Split> apportionByWeights(long totalMinor, List<SplitInput> inputs) {
        if (inputs.isEmpty()) throw new IllegalArgumentException("No participants");
        long totalW = 0;
        for (SplitInput in : inputs) {
            if (in.value() <= 0) throw new IllegalArgumentException("Weight must be > 0");
            totalW = Math.addExact(totalW, in.value());
        }
        record Alloc(String userId, long base, BigInteger rem) {}
        List<Alloc> allocs = new ArrayList<>(inputs.size());
        BigInteger totBig = BigInteger.valueOf(totalMinor), wBig = BigInteger.valueOf(totalW);
        long assigned = 0;
        for (SplitInput in : inputs) {
            BigInteger[] qr = totBig.multiply(BigInteger.valueOf(in.value())).divideAndRemainder(wBig);
            long base = qr[0].longValueExact();
            assigned += base;
            allocs.add(new Alloc(in.userId(), base, qr[1]));
        }
        long leftover = totalMinor - assigned; // Guaranteed 0 <= leftover < N
        allocs.sort(Comparator.comparing(Alloc::rem).reversed().thenComparing(Alloc::userId));
        List<Split> out = new ArrayList<>(allocs.size());
        for (int i = 0; i < allocs.size(); i++)
            out.add(new Split(allocs.get(i).userId(), allocs.get(i).base() + (i < leftover ? 1L : 0L)));
        return List.copyOf(out);
    }
}

public final class EqualSplitStrategy implements SplitStrategy {
    public List<Split> computeSplits(Money t, List<SplitInput> in) {
        return SplitStrategy.apportionByWeights(t.minorUnits(),
            in.stream().map(x -> new SplitInput(x.userId(), 1L)).toList());
    }
}
public final class ExactSplitStrategy implements SplitStrategy {
    public List<Split> computeSplits(Money t, List<SplitInput> in) {
        long sum = 0;
        List<Split> out = new ArrayList<>(in.size());
        for (SplitInput x : in) {
            if (x.value() < 0) throw new IllegalArgumentException("Negative exact split");
            sum = Math.addExact(sum, x.value());
            out.add(new Split(x.userId(), x.value()));
        }
        if (sum != t.minorUnits()) throw new IllegalArgumentException("Exact != total");
        return List.copyOf(out);
    }
}
public final class PercentageSplitStrategy implements SplitStrategy {
    public List<Split> computeSplits(Money t, List<SplitInput> in) {
        if (in.stream().mapToLong(SplitInput::value).sum() != 10_000L)
            throw new IllegalArgumentException("Basis points must sum to 10000");
        return SplitStrategy.apportionByWeights(t.minorUnits(), in);
    }
}
public final class ShareSplitStrategy implements SplitStrategy {
    public List<Split> computeSplits(Money t, List<SplitInput> in) {
        return SplitStrategy.apportionByWeights(t.minorUnits(), in);
    }
}

// ===================== 3. HYBRID DEBT SIMPLIFIER =====================
public final class HybridDebtSimplifier {
    private static final int EXACT_DP_LIMIT = 16;

    public List<SettlementTransfer> simplify(Map<String, Long> net, Currency curr) {
        List<Map.Entry<String, Long>> active = net.entrySet().stream()
            .filter(e -> e.getValue() != 0L).toList();
        if (active.size() <= 1) return List.of();
        // Step 1: Pre-cancel exact 2-way complements (a + b == 0) in O(N)
        List<SettlementTransfer> txns = new ArrayList<>();
        Map<Long, Deque<String>> buckets = new HashMap<>();
        for (var e : active) {
            long v = e.getValue();
            Deque<String> m = buckets.get(-v);
            if (m != null && !m.isEmpty()) {
                String peer = m.pollFirst();
                txns.add(new SettlementTransfer(v < 0 ? e.getKey() : peer,
                    v < 0 ? peer : e.getKey(), Math.abs(v), curr));
            } else { buckets.computeIfAbsent(v, k -> new ArrayDeque<>()).addLast(e.getKey()); }
        }
        List<String> users = new ArrayList<>(); List<Long> bals = new ArrayList<>();
        buckets.forEach((b, q) -> { for (String u : q) { users.add(u); bals.add(b); } });
        if (users.isEmpty()) return txns;
        txns.addAll(users.size() <= EXACT_DP_LIMIT
            ? solveExactBitmaskDp(users, bals, curr)
            : solveGreedyMaxHeap(users, bals, curr));
        return txns;
    }

    /** O(N * 2^N) Exact DP: maximizes K disjoint zero-sum subsets -> N - K transfers */
    private List<SettlementTransfer> solveExactBitmaskDp(
            List<String> users, List<Long> bals, Currency curr) {
        int n = users.size(), full = (1 << n) - 1;
        long[] sum = new long[1 << n]; int[] dp = new int[1 << n], parentBit = new int[1 << n];
        for (int mask = 1; mask <= full; mask++) {
            int lsb = Integer.numberOfTrailingZeros(mask);
            sum[mask] = sum[mask ^ (1 << lsb)] + bals.get(lsb);
            int bonus = (sum[mask] == 0L) ? 1 : 0, best = -1, bestBit = lsb;
            for (int i = 0; i < n; i++) {
                if ((mask & (1 << i)) != 0) {
                    int cand = dp[mask ^ (1 << i)] + bonus;
                    if (cand > best) { best = cand; bestBit = i; }
                }
            }
            dp[mask] = best; parentBit[mask] = bestBit;
        }
        List<SettlementTransfer> out = new ArrayList<>();
        List<String> subU = new ArrayList<>(); List<Long> subB = new ArrayList<>();
        for (int cur = full; cur != 0; ) {
            int b = parentBit[cur]; subU.add(users.get(b)); subB.add(bals.get(b));
            cur ^= (1 << b);
            if (sum[cur] == 0L) {
                out.addAll(solveGreedyMaxHeap(subU, subB, curr));
                subU.clear(); subB.clear();
            }
        }
        return out;
    }

    /** O(N log N) Dual Max-Heap: matches largest creditor & debtor (<= N - 1 txns) */
    private List<SettlementTransfer> solveGreedyMaxHeap(
            List<String> users, List<Long> bals, Currency curr) {
        record Node(String u, long amt) {}
        Comparator<Node> cmp = Comparator.comparingLong(Node::amt).reversed().thenComparing(Node::u);
        PriorityQueue<Node> cred = new PriorityQueue<>(cmp), debt = new PriorityQueue<>(cmp);
        for (int i = 0; i < users.size(); i++) {
            long v = bals.get(i);
            if (v > 0) cred.add(new Node(users.get(i), v));
            else if (v < 0) debt.add(new Node(users.get(i), -v));
        }
        List<SettlementTransfer> txns = new ArrayList<>();
        while (!cred.isEmpty() && !debt.isEmpty()) {
            Node c = cred.poll(), d = debt.poll();
            long pay = Math.min(c.amt(), d.amt());
            txns.add(new SettlementTransfer(d.u(), c.u(), pay, curr));
            if (c.amt() > pay) cred.add(new Node(c.u(), c.amt() - pay));
            if (d.amt() > pay) debt.add(new Node(d.u(), d.amt() - pay));
        }
        return txns;
    }
}

// ===================== 4. THREAD-SAFE MULTI-TENANT SERVICE =====================
public final class StripedGroupLockManager {
    private static final int STRIPES = 4096; // Bounded O(1) RAM, zero lock-map leaks
    private final ReentrantReadWriteLock[] locks = new ReentrantReadWriteLock[STRIPES];
    public StripedGroupLockManager() {
        for (int i = 0; i < STRIPES; i++) locks[i] = new ReentrantReadWriteLock(true);
    }
    public ReentrantReadWriteLock lockFor(TenantGroupKey k) { return locks[k.hashCode() & (STRIPES - 1)]; }
}

public final class BalanceSheet {
    private final Map<Currency, Map<String, Long>> byCurr = new HashMap<>();
    public void applyDeltas(Currency c, Map<String, Long> deltas) {
        Map<String, Long> net = byCurr.computeIfAbsent(c, k -> new HashMap<>());
        deltas.forEach((u, d) -> {
            long v = Math.addExact(net.getOrDefault(u, 0L), d);
            if (v == 0L) net.remove(u); else net.put(u, v);
        });
    }
    public Map<String, Long> snapshot(Currency c) { return Map.copyOf(byCurr.getOrDefault(c, Map.of())); }
}

public final class ExpenseService {
    private final Map<SplitType, SplitStrategy> strategies;
    private final HybridDebtSimplifier simplifier = new HybridDebtSimplifier();
    private final StripedGroupLockManager lockMgr = new StripedGroupLockManager();
    private final Map<TenantGroupKey, Set<String>> groupMembers = new ConcurrentHashMap<>();
    private final Map<TenantGroupKey, BalanceSheet> sheets = new ConcurrentHashMap<>();
    private final Map<TenantEntityKey, Expense> expenses = new ConcurrentHashMap<>();
    private final Set<TenantEntityKey> settledIds = ConcurrentHashMap.newKeySet();
    private final List<String> auditLog = Collections.synchronizedList(new ArrayList<>());

    public ExpenseService(Map<SplitType, SplitStrategy> s) { this.strategies = Map.copyOf(s); }

    public Expense addExpense(TenantContext ctx, String groupId, String expenseId,
            Map<String, Long> paidBy, Money total, SplitType type, List<SplitInput> in) {
        TenantGroupKey gk = new TenantGroupKey(ctx.tenantId(), groupId);
        validateMembershipAndPayers(gk, paidBy, total, in); // Lock-free validation & math
        Expense cand = new Expense(expenseId, ctx.tenantId(), groupId, Map.copyOf(paidBy),
            total, strategies.get(type).computeSplits(total, in),
            ExpenseStatus.ACTIVE, null, Instant.now());
        var wLock = lockMgr.lockFor(gk).writeLock();
        wLock.lock();
        try {
            TenantEntityKey ek = new TenantEntityKey(ctx.tenantId(), expenseId);
            if (expenses.containsKey(ek)) return expenses.get(ek); // Idempotent retry!
            sheets.computeIfAbsent(gk, k -> new BalanceSheet())
                  .applyDeltas(total.currency(), cand.toNetDeltas());
            expenses.put(ek, cand);
            auditLog.add("EXPENSE:" + ctx.tenantId() + ":" + groupId + ":" + expenseId);
            return cand;
        } finally { wLock.unlock(); }
    }

    public Expense editExpense(TenantContext ctx, String groupId, String oldId, String newId,
            Map<String, Long> paidBy, Money total, SplitType type, List<SplitInput> in) {
        TenantGroupKey gk = new TenantGroupKey(ctx.tenantId(), groupId);
        validateMembershipAndPayers(gk, paidBy, total, in);
        List<Split> newSplits = strategies.get(type).computeSplits(total, in);
        var wLock = lockMgr.lockFor(gk).writeLock();
        wLock.lock();
        try {
            TenantEntityKey nk = new TenantEntityKey(ctx.tenantId(), newId);
            if (expenses.containsKey(nk)) return expenses.get(nk);
            TenantEntityKey ok = new TenantEntityKey(ctx.tenantId(), oldId);
            Expense old = expenses.get(ok);
            if (old == null || !old.groupId().equals(groupId) || old.status() != ExpenseStatus.ACTIVE)
                throw new IllegalStateException("Expense not active in group");
            BalanceSheet sheet = sheets.get(gk);
            Map<String, Long> rev = new HashMap<>();
            old.toNetDeltas().forEach((u, d) -> rev.put(u, -d));
            sheet.applyDeltas(old.total().currency(), rev); // Atomic Reversal(old)
            Expense rep = new Expense(newId, ctx.tenantId(), groupId, Map.copyOf(paidBy),
                total, newSplits, ExpenseStatus.ACTIVE, oldId, Instant.now());
            sheet.applyDeltas(total.currency(), rep.toNetDeltas()); // Atomic Apply(new)
            expenses.put(ok, new Expense(old.expenseId(), old.tenantId(), old.groupId(),
                old.paidByMinor(), old.total(), old.splits(), ExpenseStatus.SUPERSEDED,
                old.supersedesId(), old.ts()));
            expenses.put(nk, rep);
            auditLog.add("REVERSAL:" + oldId + "->SUPERSEDED_BY:" + newId);
            return rep;
        } finally { wLock.unlock(); }
    }

    public void recordSettlement(TenantContext ctx, String groupId, String settlementId,
            String fromUser, String toUser, Money money) {
        TenantGroupKey gk = new TenantGroupKey(ctx.tenantId(), groupId);
        Set<String> m = groupMembers.get(gk);
        if (m == null || !m.contains(fromUser) || !m.contains(toUser) || fromUser.equals(toUser))
            throw new IllegalArgumentException("Invalid settlement participants");
        var wLock = lockMgr.lockFor(gk).writeLock();
        wLock.lock();
        try {
            if (!settledIds.add(new TenantEntityKey(ctx.tenantId(), settlementId))) return;
            sheets.computeIfAbsent(gk, k -> new BalanceSheet()).applyDeltas(
                money.currency(), Map.of(fromUser, money.minorUnits(), toUser, -money.minorUnits()));
            auditLog.add("SETTLE:" + ctx.tenantId() + ":" + groupId + ":" + settlementId);
        } finally { wLock.unlock(); }
    }

    public List<SettlementTransfer> getSimplifiedDebts(TenantContext ctx, String groupId, Currency c) {
        TenantGroupKey gk = new TenantGroupKey(ctx.tenantId(), groupId);
        if (!groupMembers.containsKey(gk)) throw new SecurityException("Unauthorized group");
        Map<String, Long> snap;
        var rLock = lockMgr.lockFor(gk).readLock();
        rLock.lock();
        try {
            BalanceSheet s = sheets.get(gk);
            snap = (s == null) ? Map.of() : s.snapshot(c);
        } finally { rLock.unlock(); }
        return simplifier.simplify(snap, c); // Heavy DP runs lock-free on snapshot!
    }

    private void validateMembershipAndPayers(TenantGroupKey gk, Map<String, Long> paidBy,
            Money total, List<SplitInput> in) {
        Set<String> members = groupMembers.get(gk);
        if (members == null) throw new SecurityException("Unauthorized tenant/group");
        long paidSum = 0;
        for (var e : paidBy.entrySet()) {
            if (!members.contains(e.getKey()) || e.getValue() <= 0)
                throw new IllegalArgumentException("Invalid payer: " + e.getKey());
            paidSum = Math.addExact(paidSum, e.getValue());
        }
        if (paidSum != total.minorUnits()) throw new IllegalArgumentException("paidBy != total");
        Set<String> seen = new HashSet<>();
        for (SplitInput x : in)
            if (!members.contains(x.userId()) || !seen.add(x.userId()))
                throw new IllegalArgumentException("Invalid/duplicate participant: " + x.userId());
    }
}
```

---

## 7. Edge Cases, Failure Modes & Testing Invariants

| Edge Case / Failure Mode | Concrete Safeguard |
| :--- | :--- |
| **Zero-Decimal (`JPY`) & 3-Decimal (`KWD`) Currencies** | `Money` relies on `Currency.getDefaultFractionDigits()` only at UI formatting/parsing edges; internal domain math operates strictly on raw `long minorUnits`. |
| **Duplicate Participants in One Expense Input** | Deduplicate or reject duplicate `userId` entries in `SplitInput` before strategy execution; otherwise one user can receive two remainder pennies. |
| **Overpayment During Settlement** | If Bob owes Alice `$40` and accidentally records a `$50` settlement, allow it *only* as an explicit net reversal (Alice now owes Bob `$10`, zero-sum still holds!) or reject with `409 Conflict` if `strictNoOverpay` flag is set. |
| **User Leaving a Group With Non-Zero Balance** | Block `removeMember(userId)` inside the group's write lock unless `balanceSheet.get(curr, userId) == 0` across **all** currencies. |
| **64-Bit Overflow on Large Share Weights** | Use `BigInteger` inside `apportionByWeights` (`totalMinor * weight`) and `Math.addExact()` on all balance accumulations so corrupted inputs fail fast instead of wrapping negative. |
| **Property-Based Invariant Testing** | Run randomized concurrent stress tests (e.g., `jqwik` + 32 threads firing `add`, `edit`, `delete`, `settle`, `simplify`) asserting after every run: `SUM(balances) == 0` AND `apply(simplifiedTransfers)` brings every balance to `0`. |

---

## 8. Interviewer Curveballs & Follow-Up Drills

**Q1: How do you make the penny-remainder tie-breaker fair over time without breaking idempotency?**
> Never use `ThreadLocalRandom` (breaks retry determinism). Instead, break ties by `SHA-256(expenseId + ":" + userId)` (deterministic hash permutation per expense). Across 100 equal 3-way dinners, each friend absorbs the extra `$0.01` ~33% of the time, yet replaying the same `expenseId` always yields the exact same split.

**Q2: What if a user wants global simplification *across multiple groups* ("Friend-to-Friend net balance")?**
> Never hold multiple group locks simultaneously (deadlock risk unless globally sorted by `groupId`). Instead, take a fast per-group read snapshot for each group the user belongs to, aggregate net balances across groups into a read-only view, and when executing a cross-group settlement, either acquire group locks in strict lexicographical `(tenantId, groupId)` order or model cross-group settlements via a dedicated `DirectBalance` scope.

**Q3: How does this in-memory LLD transition cleanly to a horizontally scaled multi-node service backed by PostgreSQL?**
> Replace `StripedGroupLockManager` with a row-level lock on the `groups` row (`SELECT version FROM groups WHERE tenant_id = $1 AND group_id = $2 FOR UPDATE`) inside a single ACID transaction, enforce `UNIQUE (tenant_id, expense_id)` for idempotency at the DB level, and partition the `expenses`, `balance_sheets`, and `audit_ledger` tables by `(tenant_id, group_id)`.

**Q4: Why didn't we just use `BigDecimal` everywhere instead of `long minorUnits`?**
> `BigDecimal` is safe for decimal representation, *not* for preventing unallocated fractional cents (`100 / 3` throws `ArithmeticException: Non-terminating decimal expansion` unless you pick a `RoundingMode`, which still breaks `SUM == total`!). Storing `long minorUnits` is faster (zero heap allocation in hot loops like Bitmask DP), enforces integer-cent discipline, and pairs cleanly with `BigInteger` only during intermediate ratio multiplication.

**Q5: What happens if a group has 18 non-zero users—does `EXACT_DP_LIMIT = 16` fall off a cliff?**
> First, our `O(N)` 2-way complement pre-pruner often collapses an 18-person group down to `<= 14` active nodes, letting Exact DP still run. Second, for `17..24` nodes, we can optionally run **meet-in-the-middle** or bounded branch-and-bound with a 10ms time budget before falling back to the `O(N log N)` Greedy Dual-Heap—guaranteeing strict p99 latency SLOs.

**Q6: How do you prevent a noisy-neighbor tenant with 500 concurrent requests from degrading other tenants on the same JVM?**
> Combine three guardrails: (1) **Per-tenant token-bucket rate limiter** at the service ingress, (2) **High-stripe-count lock array (`4096` stripes)** using mixed hashing (`Murmur3/HMAC(tenantId, groupId)`) to eliminate cross-tenant hash collisions, and (3) **Dedicated bounded executor bulkheads** for heavy `simplifyDebts` compute tasks if group sizes are large.

---

## 9. 30-Second Quick-Recall Cheat Sheet

| Dimension | Headline Design Choice |
| :--- | :--- |
| **Core Entities** | `Tenant`, `Group`, `User`, immutable `Money`/`Expense`/`Split`/`SettlementTransaction`, mutable `BalanceSheet`, append-only `AuditLedger`. |
| **Exact Money & Splits** | `long minorUnits` + ISO-4217 `Currency`; Strategy Pattern (`Equal`, `Exact`, `Percentage` in `10_000` bps, `Share`) unified via **Hamilton Largest-Remainder** (`$100/3 -> [33.34, 33.33, 33.33]`). |
| **Debt Simplification** | Pre-cancel `a + b == 0` pairs -> **Hybrid**: Exact **`O(N * 2^N)` Prefix-Sum Bitmask DP** for `N <= 16` (`N - K` transfers) + **`O(N log N)` Greedy Dual Max-Heap** for `N > 16` (`<= N - 1` transfers). |
| **Multi-Currency & Edits** | Separate `BalanceSheet` map per `Currency` (no silent live FX); immutable edits/deletes via atomic **Reversal Entry + New Version** (`supersedesExpenseId`). |
| **Concurrency & Locking** | **Striped Fair `ReentrantReadWriteLock`** keyed by `(tenantId, groupId)` — deadlock-free (single lock), no writer starvation, lock-free split math & lock-free DP on read snapshot. |
| **Idempotency & Tenancy** | Composite `TenantEntityKey(tenantId, expenseId)` checked inside write lock; strict tenant membership guard on every payer and split participant. |
