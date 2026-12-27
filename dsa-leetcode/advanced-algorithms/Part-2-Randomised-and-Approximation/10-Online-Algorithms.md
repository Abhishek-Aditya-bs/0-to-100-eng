# Online Algorithms and Competitive Analysis

> **Where this sits.** **Advanced-Algorithms → Part 2 (Randomised and
> Approximation)**, last doc of the part. Part 1 gave up **exactness** to
> save memory. Doc [08](08-Randomized-Algorithms.md) gave up
> **determinism** to move the adversary out of an attacker's process and
> into your RNG. Doc [09](09-Approximation-Algorithms.md) gave up
> **optimality** because the search was NP-hard — you could see the whole
> input, you just could not afford to look at all of it.
>
> This doc removes something else. Here the instance is small, the search
> is trivial, and you would happily compute the exact optimum — except
> that **half the input has not arrived**. You must commit now,
> irrevocably, and the rest of the sequence is chosen afterwards,
> possibly by someone who read your code.
>
> **Punchline:** competitive analysis prices *ignorance of the future* the
> way approximation analysis prices *shortage of CPU*. It yields a number
> — "never worse than 2× a clairvoyant" — that survives an adversarial
> workload. And its single most reusable result fits in a config comment:
> **wait until the thing you are avoiding has cost you as much as the
> thing you are avoiding it with, then switch.**
>
> Next: Part 3 (Search and Indexing) — see the
> [suite index](../00-README-and-Learning-Path.md).

---

## 1. The felt problem: five decisions you made this week

None of these look like algorithms. All five are the same algorithm.

```
  1 THE IDLE NODE.  04:10, traffic drops, a c5.4xlarge sits
    at 4% CPU. Terminate and save money, or keep it because
    a cold node costs 45 s boot + 30 s image pull + 2 min
    JIT warm-up before it can take p99-safe traffic?

  2 THE FULL CACHE.  Redis at maxmemory. A new key arrives.
    Whatever you evict, the next request may be for exactly
    that key. There is no safe choice, only a policy.

  3 THE COMMITMENT.  1-year Savings Plan on this fleet, or
    stay on-demand? It pays off if the workload lives long
    enough. Nobody knows if the service survives the reorg.

  4 THE SPINNING THREAD.  Spin and burn a core hoping the
    monitor releases in 200 ns, or park and pay ~2–10 µs of
    context switch? You cannot see the hold time.

  5 THE AD SLOT.  Three advertisers can serve this query.
    Spend A's budget now and you may have nothing left for
    the 11:04 query that only A could have served.
```

**What they share.** The cost of each decision depends on events that
have not happened. Every one has a trivial **offline** version: knowing
the traffic curve, the request trace, the workload lifetime, the lock
hold time, the query stream, you could compute the optimum with a loop.
The difficulty is *entirely* the missing future.

| Decision | Cheap-now option | Expensive-now option |
|---|---|---|
| Idle node | keep it warm | terminate, re-provision later |
| Full cache | evict page X | evict page Y |
| Commitment | on-demand hourly | 1-year Savings Plan |
| Lock | spin | park |
| Ad slot | serve advertiser A | skip, save A's budget |

> **Key idea.** An **online algorithm** must emit output for prefix
> `σ[1..i]` before it sees `σ[i+1]`, and cannot revise it. `σ` (sigma) is
> the request sequence throughout this doc. The field exists because
> "wait for more data" is not an available move.

The instinct is to reason statistically — *most* idle nodes stay idle,
*most* cache lines get re-used. That works until the distribution moves,
and distributions move for reasons that are not probabilistic: a partner
changes an export format, a bot finds your search endpoint, a batch job
starts a full-table scan at 02:00. Competitive analysis is the
pessimistic complement: **if the sequence were chosen by someone who read
your source, how much worse than a clairvoyant would you be?**

---

## 2. The idea in one picture

```
      YOUR ALGORITHM                  THE BENCHMARK
      (sees a prefix)                 (sees everything)

  σ[1] σ[2] σ[3] ── ? ── ? ──?   σ[1] σ[2] σ[3] σ[4] σ[5] σ[6]
    │    │    │                    └──────── one pass ───────┘
    ▼    ▼    ▼                                │
  d[1] d[2] d[3]  (irrevocable)                ▼
    │                                   OPT(σ) = cheapest
    ▼                                   possible cost, with
  ALG(σ) = Σ cost(d[i])                 full hindsight

  ┌─────────────────────────────────────────────────────┐
  │   ALG(σ)  ≤  c · OPT(σ)  +  b     for every σ       │
  │   c = COMPETITIVE RATIO. The price of not knowing.  │
  └─────────────────────────────────────────────────────┘

        THE ADVERSARY PICKS σ AFTER READING YOUR CODE
                     ▲  the whole difficulty, and the
                     │  whole strength, of the bound
```

**Read it as:** an online algorithm is `c`-competitive if on *every*
input its total cost is at most `c` times what a clairvoyant optimum
would pay on the same input, plus a fixed constant that does not grow.

- `σ` — the request sequence (pages, ski days, jobs, queries).
- `OPT(σ)` — cost of the best *offline* solution; not the best online
  algorithm, but a clairvoyant that reads the whole sequence first.
- `b` — additive constant, typically the cost of filling a cold cache.
  It makes the ratio a statement about long-run behaviour, not start-up.

> **Key idea.** The benchmark is deliberately unfair: you are compared
> against something that cannot exist. That is the point — a ratio
> against an impossible benchmark depends on no assumption about the
> workload, so you can hand it to a stranger. Approximation ratios
> compare you to an *unreachable computation*; competitive ratios to
> *unreachable information*. Same algebra, different scarce resource.

---

## 3. The formal frame, and what a ratio does not say

### 3.1 The definition, both directions

```
  COST problem (page faults, dollars, makespan — minimise):
     c-competitive ⇔ ∃b, ∀σ :  ALG(σ) ≤ c·OPT(σ) + b
     strictly c-competitive ⇔ the same with b = 0

  PROFIT problem (matches, revenue — maximise), c ≤ 1:
     c-competitive ⇔     ∀σ :  ALG(σ) ≥ c·OPT(σ) − b
```

**Read it as:** for costs, `c` bounds your multiplicative overhead
(smaller is better, `c ≥ 1`). For profit, `c` is the fraction of the
clairvoyant's take that you capture (bigger is better, `c ≤ 1`). This is
why matching results read `1 − 1/e ≈ 0.632` and paging results read `k`
— reciprocal conventions, and a reliable source of confusion when
reading two papers in one afternoon.

### 3.2 Randomisation needs an adversary model

The moment you flip a coin, "the adversary picks `σ`" needs qualifying:
picks it *when*, knowing *what*? Three standard answers (Ben-David,
Borodin, Karp, Tardos, Wigderson, 1994); picking wrong invalidates the
analysis.

| Adversary | Knows your coins | Pays |
|---|---|---|
| Oblivious | no — only your code | OPT(σ), offline |
| Adaptive online | yes, as flipped | must serve online too |
| Adaptive offline | yes, all of them | OPT(σ), offline |

**Oblivious** fixes `σ` in advance from your code and the coin
*distribution*, not its outcomes; compare `E[ALG(σ)]` to `OPT(σ)`. Every
randomised result below uses this model. Against an **adaptive offline**
adversary randomisation is worth *nothing*: any `c`-competitive
randomised algorithm implies a deterministic `c`-competitive one.

> **Key idea.** Randomisation helps only when the adversary cannot see
> your coins. That is not a technicality — it is exactly the condition
> that fails when the "adversary" is a feedback loop over your own
> outputs. A retry storm, a client that re-requests whatever you just
> evicted, and an autoscaler reacting to load it created are all adaptive
> adversaries wearing production clothing.

To prove *no* randomised algorithm beats `c`, use **Yao's minimax
principle** (derived in doc [08](08-Randomized-Algorithms.md)): exhibit
one input distribution on which every *deterministic* algorithm has
expected cost ≥ `c · E[OPT]`. Designing one hard input distribution is
far easier than quantifying over all randomised algorithms, and Yao says
the two give the same bound.

### 3.3 Three honest limitations

1. **Worst case over sequences you may never see.** LRU is
   `k`-competitive; on real traces it is nowhere near `k`× optimal. §10.
2. **Constants and additive terms are hidden.** A 1.6-competitive
   algorithm costing 40× more CPU per decision loses to a 2-competitive
   one that is a single comparison.
3. **`σ` is assumed independent of your decisions.** In a closed loop —
   autoscaling, admission control, caching that changes retry behaviour
   — that is false, and the ratio degrades to a heuristic. Say so.

---

## 4. Ski rental: the whole of rent-versus-buy

### 4.1 The problem and its offline optimum

Renting skis costs 1 per day; buying costs `B` once, after which skiing
is free. Each morning you choose. The trip ends without warning.

```
  DAY   1   2   3   4   5   6   7   8   9  10 ...
  rent  1   1   1   1   1   1   1   1   1   1   → cost t
  buy   ─────────── B once, then free ──────────

        OPT knows t:   t < B → rent throughout, cost t
                       t ≥ B → buy on day 1,    cost B
        so             OPT(t) = min(t, B)
```

**Read it as:** the offline optimum is a one-line function of trip
length; all the difficulty is that `t` is revealed only by the trip
ending, at which point every decision is already made.

- `B` — break-even in rental-days. `B = 10`: buying equals ten days rent.
- `t` — the unknown number of days you actually ski.

### 4.2 BREAK-EVEN is 2-competitive, and 2 is a wall

**Algorithm.** Rent on days `1 … B−1`; buy on day `B` if still skiing.

```
  t ≤ B−1 :  ALG = t          OPT = t   ratio 1
  t ≥ B   :  ALG = (B−1) + B  OPT = B   ratio (2B−1)/B = 2 − 1/B

  LOWER BOUND. A deterministic algorithm is one number: the
  buy-day d. The adversary reads your code and ends the
  season at t = d.
      ALG = d − 1 + B ,  OPT = min(d, B)
      d < B : (d−1+B)/d   decreasing in d
      d ≥ B : (d−1+B)/B   increasing in d
      minimum at d = B  ⇒  2 − 1/B.  Nothing beats it.
```

**Read it as:** buy early and you lose on short seasons; buy late and you
lose on long ones; the crossover is exactly the break-even day, and even
there you pay `2 − 1/B` (1.9 at `B=10`, → 2 as `B → ∞`).

> **Key idea — the formula you will use weekly.** Find the two costs.
> Divide the one-time cost by the per-unit cost to get `B`. Set your
> timeout to `B`. You are now provably within 2× of a clairvoyant on
> every workload, forever. Every idle-timeout, keep-alive, spin-count and
> consolidation-delay knob in your stack is this number, set well or
> badly.

### 4.3 Worked micro-example, `B = 10`

| Season `t` | OPT | BREAK-EVEN (d=10) | "Buy on day 1" |
|---|---|---|---|
| 1 | 1 | 1 (1.0×) | 10 (10.0×) |
| 5 | 5 | 5 (1.0×) | 10 (2.0×) |
| 10 | 10 | 19 (1.9×) | 10 (1.0×) |
| 100 | 10 | 19 (1.9×) | 10 (1.0×) |

The mirror heuristic, "never buy", costs `t`: 10× OPT at `t = 100` and
unbounded as `t → ∞`. **Not competitive at all.** That is the whole
lesson — both extremes have inputs where they are unboundedly bad;
BREAK-EVEN is never worse than 1.9× on any input. It is best nowhere and
bad nowhere.

> **Java dev note.** `Executors.newCachedThreadPool()` hard-codes a
> 60-second `keepAliveTime`. That is a ski-rental assertion: *creating a
> thread costs the same as holding an idle one for 60 seconds.* With
> virtual threads (`newVirtualThreadPerTaskExecutor()`, stable since Java
> 21) the buy cost collapses toward zero, which is exactly why pooling
> virtual threads is an anti-pattern: when `B → 0`, BREAK-EVEN says buy
> immediately and never rent.

---

## 5. Randomised ski rental and the e/(e−1) barrier

The lower-bound argument needed the adversary to know `d`. Hide `d`
behind a coin and it cannot aim. Against an **oblivious** adversary the
ratio drops from 2 to `e/(e−1) ≈ 1.582`, and that is optimal — Karlin,
Manasse, McGeoch and Owicki (Algorithmica 11(6), 1994), extending
*Competitive snoopy caching* (Karlin, Manasse, Rudolph, Sleator, 1988).
Their motivating applications were cache-coherence snooping and the
spin-block problem: items 2 and 4 of §1, in 1988.

### 5.1 The derivation

Normalise so buying costs 1 and renting costs 1 per unit time (`B = 1`).
Draw the buy-time `x ∈ [0,1]` from

```
              e^x
    f(x) = ─────────      for x ∈ [0,1]
            e − 1         (∫(0..1) e^x dx = e − 1, so f is a pdf)
```

**Read it as:** the chance of buying rises exponentially across the
interval — reluctant early, eager late, never fully committed to either.
`e` is Euler's number, 2.71828…; it appears because the optimal
distribution must equalise the ratio across all `t`, and the only
function reproducing itself under integration is the exponential.

For a season of length `t ≤ 1`:

```
  E[cost] = ∫(0..t) (x + 1)·f(x) dx  +  ∫(t..1) t·f(x) dx
            └ bought at x: rent x   ┘  └ never bought:  ┘
            └ then pay 1            ┘  └ rent t         ┘

  ∫(0..t) (x + 1)·e^x dx = [ x·e^x ](0..t) = t·e^t
  ∫(t..1) t·e^x dx       = t·(e − e^t)

              t·e^t + t·e − t·e^t        t·e
  E[cost] = ───────────────────────  =  ───────
                    e − 1                e − 1

  OPT(t) = t     ⇒   ratio = e/(e−1) = 1.5819767…
```

**Read it as:** the two integrals are engineered so the `t·e^t` terms
cancel, leaving exactly `e/(e−1)` times `t` — the *same* ratio for every
season length. That is the signature of an optimal randomised online
algorithm: the adversary is made **indifferent**, so no worst case is
left to aim at.

- `∫(a..b)` — definite integral from `a` to `b`.
- The identity `∫ (x+1)e^x dx = x·e^x` is the whole trick; differentiate
  `x·e^x = e^x + x·e^x` to check.

For `t > 1` you have certainly bought, so
`E[cost] = ∫(0..1)(x+1)f(x)dx = e/(e−1)` against `OPT = 1`: same ratio.
The bound holds on every input, with no exceptions. The discrete version
buys on day `j ∈ {1..B}` with probability proportional to
`((B−1)/B)^(B−j)`, and approaches 1.582 from above as `B` grows.

### 5.2 Nobody randomises a purchase — but everybody ladders

You will not roll dice on a Savings Plan. But with **n identical units**
— 200 nodes, 40 shards, a fleet — you can realise the distribution
deterministically by committing `p_j · n` of them on day `j`.

```
  RANDOMISED (one unit)     LADDERED (n units)
  ─────────────────────     ────────────────────────
  buy day ~ f(x)            commit p_1·n units day 1
  E[ratio] = 1.582          commit p_2·n units day 2 …
  variance: large           actual ratio 1.582, var 0
```

**Read it as:** splitting a divisible resource across the randomised
algorithm's support converts an expectation into a guarantee. This is
exactly what FinOps calls **commitment laddering** — and the reason to do
it is this theorem, not because staggered renewals feel safer.

> **Java dev note.** The same derandomisation applies to load shedding. A
> randomised admission controller dropping with probability `p` has high
> per-client variance; a deterministic one that consistent-hashes the
> client ID and admits a `p`-prefix of the keyspace has the same mean and
> zero variance. Resilience4j's `RateLimiter` versus a probabilistic drop
> is this trade.

---

## 6. Ski rental in production: one knob, five names

Every row is `B = one-time cost / per-unit cost`, and every row has a
real default that is either a derived break-even or an unexamined guess.
Verified as of **August 2026**.

| System | "Rent" | "Buy" | Default `B` |
|---|---|---|---|
| JVM monitor | spin | park | adaptive, ~ctx switch |
| HikariCP | hold idle conn | close it | `idleTimeout` 600 s |
| K8s HPA | keep replicas | scale down | window 300 s |
| Karpenter | keep node | consolidate | `consolidateAfter` |
| AWS commit | on-demand | Savings Plan | you choose |

**Spin versus park is literally the 1988 paper.** Rent = keep spinning,
burning a core; buy = park, paying one context-switch round trip
(~1–10 µs plus a wake-up on release) then sleeping free. `B` is the
context-switch cost measured in spin iterations. HotSpot's
`ObjectMonitor` spins adaptively then parks; OpenJ9 ships an explicit
adaptive spin policy.

> **Java dev note.** `Thread.onSpinWait()` (Java 9+) does not change the
> ski-rental decision — it changes the *rental price*, emitting `PAUSE`
> on x86 to cut the power and memory-order cost of one iteration.
> Lowering the rent raises `B`, so a correctly tuned loop should spin
> *longer* once it uses `onSpinWait()`. A spin count hand-rolled before
> Java 9 and never revisited is now too small.

**Connection pools ship three of these knobs.** HikariCP (7.1.0 for Java
11+, 4.0.3 for Java 8, as of August 2026) defaults `idleTimeout` to
600 000 ms and `maxLifetime` to 1 800 000 ms. `idleTimeout` is pure ski
rental: holding an idle connection consumes one of Postgres's
`max_connections` slots; closing it costs a TCP + TLS + auth handshake
later. `keepaliveTime` (added in 4.0) exists because a *third party* — a
NAT, or an ELB with a 350-second idle timeout — is running its own ski
rental on your connection with a break-even you do not control.

### 6.1 Autoscaling: derive the number instead of copying it

Kubernetes HPA defaults to a **300-second** scale-down stabilisation
window with immediate scale-up. That asymmetry is a ski-rental judgement:
scaling up has small regret, scaling down has large regret. Do the
arithmetic for your own service, using a c5.4xlarge at roughly USD
0.68/hour on-demand (us-east-1 list, as of August 2026):

```
  rent  c = 0.68 USD/hr ÷ 60 = 0.01133 USD per idle minute

  buy   R = terminate now, re-provision later
          = 45 s launch + 30 s image pull + 120 s warm-up
          ≈ 3.25 minutes of DEGRADED capacity
  Price a degraded minute at k × the node's own cost.

           R      3.25 · k · 0.01133
      B = ───  = ──────────────────── = 3.25 · k  minutes
           c           0.01133
```

**Read it as:** the correct idle timeout is `3.25 × k` minutes, where `k`
is how many node-minutes of money you would spend to avoid one minute of
degraded capacity. Everything else cancels.

```
   k = 1   → B ≈  3 min   "compute is compute"
   k = 3   → B ≈ 10 min   ← matches the common Karpenter
                            consolidateAfter guidance
   k = 20  → B ≈ 65 min   latency-critical tier
```

The community rule "set `consolidateAfter: 10m` and match it to your HPA
scale-down window" is not folklore; it is BREAK-EVEN at `k ≈ 3`. If your
service is a latency-critical API, your `k` is not 3 and neither is your
timeout.

> **Key idea.** Competitive analysis rarely hands you a number. It tells
> you **which single quantity the number depends on**, collapsing a
> config argument into one honest disagreement — here, "what is a
> degraded minute worth?" That is a much better meeting.

### 6.2 The commitment decision, with 2026 numbers

As of August 2026, AWS Compute Savings Plans discount up to **66%** off
on-demand; EC2 Instance Savings Plans and Standard Reserved Instances up
to **72%**, both on 3-year all-upfront terms.

```
  Workload costs 1 unit/month on-demand. A 1-year commitment
  at discount d costs 12·(1 − d) whether you use it or not.

     break-even lifetime  t* = 12·(1 − d) months
       d = 0.30 → t* = 8.4 months
       d = 0.40 → t* = 7.2 months
       d = 0.66 (3-yr) → 36·0.34 = 12.2 of 36 months
```

**Read it as:** commit only if the workload outlives `t*`. BREAK-EVEN
says run on-demand until cumulative on-demand spend equals the
commitment price, then commit — never more than `2 − 1/B` times what a
clairvoyant FinOps team would have paid, and **1.58×** if you ladder the
fleet in slices (§5.2).

The GPU version is sharper because the numbers are larger. AWS raised EC2
Capacity Blocks pricing ~15% in January 2026 and ~20% more on 1 July
2026; a `p5e.48xlarge` (eight H200s) moved from about USD 34.61/hour to
USD 39.80/hour in most regions, against a median on-demand H200 price
near USD 4.50 per GPU-hour in late August 2026. When "buy" is six figures
a month, the gap between a 2× and a 1.58× guarantee is a headcount.

---

## 7. Paging: the model, Belady's MIN, and the k-competitive ladder

A cache holds `k` pages. A request for a cached page costs 0; a **fault**
costs 1 and forces a load, evicting one page if full. Minimise faults.
This abstracts every cache you own: CPU L2, the OS page cache, InnoDB's
buffer pool, Redis under `maxmemory`, a CDN edge, a Caffeine
`LoadingCache`, an LLM KV-cache block pool.

```
   REQUEST:  a  b  c  d  a  b  e  a  b  c  d  e     (k = 3)

   LRU  ┌──┬──┬──┬──┬──┬──┬──┬──┬──┬──┬──┬──┐
        │ M│ M│ M│ M│ M│ M│ M│ H│ H│ M│ M│ M│  10 misses
        └──┴──┴──┴──┴──┴──┴──┴──┴──┴──┴──┴──┘
   FIFO ┌──┬──┬──┬──┬──┬──┬──┬──┬──┬──┬──┬──┐
        │ M│ M│ M│ M│ M│ M│ M│ H│ H│ M│ M│ H│   9 misses
        └──┴──┴──┴──┴──┴──┴──┴──┴──┴──┴──┴──┘
   MIN  ┌──┬──┬──┬──┬──┬──┬──┬──┬──┬──┬──┬──┐
        │ M│ M│ M│ M│ H│ H│ M│ H│ H│ M│ M│ H│   7 misses
        └──┴──┴──┴──┴──┴──┴──┴──┴──┴──┴──┴──┘
```

**Read it as:** on this 12-request trace at `k = 3` the clairvoyant faults
7 times, FIFO 9, LRU 10. Note **FIFO beats LRU here** — their worst-case
ratios are identical, and on any particular trace either can win.

**MIN** (Belady, IBM Systems Journal, 1966) is the offline optimum: on a
fault, evict the page whose *next* use is furthest in the future. At the
`d` fault above, with cache `{a,b,c}`, next uses are `a@5, b@6, c@10`, so
evict `c`.

> **Key idea.** MIN is computable from a trace in one reverse pass. You
> have a request log. You can therefore compute the *exact* optimal hit
> rate for your cache size in minutes of CPU. Almost nobody does, and it
> is the highest-value cache-tuning measurement available. Code in §17.2.

### 7.1 LRU and FIFO are exactly k-competitive

The **phase decomposition** proof is worth knowing: it powers the
randomised bound in §8 and reappears throughout the literature.

```
  Phase 1 starts at σ[1]. A phase is the maximal run holding
  at most k DISTINCT pages; when the (k+1)-th distinct page
  appears, the phase ends just before it.

  k=3:  a b c │ d a b │ c d a │ b c d │ ...
```

**Upper bound (LRU ≤ k per phase).** A phase holds ≤ `k` distinct pages.
Once LRU loads a page inside a phase, evicting it would require `k`
*other* distinct pages to be touched afterwards within the phase —
impossible. So each distinct page faults at most once per phase.

**Lower bound (OPT ≥ 1 per phase).** Take the window from the *second*
request of phase `i` through the *first* request of phase `i+1`; these
windows are disjoint. At its start OPT holds `p`, the first page of phase
`i`. The window contains the other `k−1` distinct pages of phase `i`,
**plus** the first request of phase `i+1`, which by construction is a
`(k+1)`-th distinct page. That is `k` pages, none of them `p`, and OPT has
at most `k−1` free slots. At least one fault.

```
      LRU ≤ k·(#phases) ,  OPT ≥ (#phases) − 1
      ⇒   LRU ≤ k·OPT + k
```

**Read it as:** LRU is `k`-competitive with additive constant `k`. The
same argument covers FIFO and CLOCK.

### 7.2 The matching lower bound: k is the wall

Let the adversary use exactly `k+1` pages, simulate your deterministic
algorithm, and **request whatever you just evicted**. You fault every
time. MIN, restricted to `k+1` pages, faults at most once every `k`
requests: the page it evicts (used furthest in the future) cannot be
requested until at least `k−1` others have been.

```
    ALG = n faults ,  OPT ≤ n/k faults
    ⇒  ratio ≥ k  for EVERY deterministic algorithm
```

**Read it as:** LRU is not merely `k`-competitive, it is *optimally*
`k`-competitive. No deterministic policy — not ARC, not TinyLFU, not
SIEVE, not one you invent — beats it in the worst case. All daylight
between policies is non-worst-case behaviour.

> **Java dev note.** That `k+1` cyclic pattern is `SELECT * FROM orders`
> where `orders` is 1.05× your buffer pool, run nightly; or a Spring Batch
> chunk reader with a chunk size just over your Caffeine `maximumSize`.
> Both produce a 100% miss rate on LRU while a clairvoyant faults `1/k` of
> the time. It is *why* PostgreSQL uses a small ring buffer for large
> sequential scans instead of letting them evict shared buffers, and why
> MySQL 8's `innodb_old_blocks_pct` (default 37) keeps scanned pages in a
> "young only if re-read" sublist.

### 7.3 Some famous policies are not competitive at all

| Policy | Competitive ratio | Killer sequence |
|---|---|---|
| LRU, FIFO, CLOCK | `k` (optimal) | cyclic over `k+1` pages |
| **LFU** | **unbounded** | one hot page, then never again |
| **LIFO** | **unbounded** | alternate two cold pages |
| MIN (offline) | 1 | — |

Pure **LFU** never ships: warm a page with `n` hits and never request it
again, and it occupies a slot forever while the rest thrashes. Every real
LFU-flavoured policy (W-TinyLFU, LFUDA) adds aging or a recency window to
fix precisely this.

FIFO also suffers **Belady's anomaly** — more cache, more misses. On
`1 2 3 4 1 2 5 1 2 3 4 5`, FIFO takes 9 faults at `k=3` and **10** at
`k=4`. LRU is a *stack algorithm* (its size-`k` cache is always a subset
of its size-`k+1` cache), so it is anomaly-free — an operational
property, because it makes "give the cache more memory" monotone.

---

## 8. Randomised marking: from k down to 2·H_k

```
  MARKING (cache size k)
    on request for p:
        if p in cache:              mark p; return HIT
        if all k pages are marked:  unmark all  (new phase)
        evict a page chosen UNIFORMLY AT RANDOM from the
              UNMARKED pages
        load p; mark p;             return MISS

   ┌──────────────────────────────────────────────────┐
   │ marked: [a✓] [b✓]   unmarked: [c] [d] [e]        │
   └──────────────────────────────────────────────────┘
                                     ▲ evict uniformly here
```

This is CLOCK with the reference bit read as a mark and the eviction hand
replaced by a coin — a two-line diff from a policy you already run.

```
    E[faults in phase i]  ≤  m_i · H_k
    OPT  ≥  (1/2) · Σ_i m_i
    ⇒  MARKING is 2·H_k -competitive

    H_k = 1 + 1/2 + … + 1/k  ≈  ln k + 0.5772
```

**Read it as:** you pay a harmonic factor instead of a linear one. `H_k`
is the `k`-th harmonic number; `0.5772…` is the Euler–Mascheroni constant
`γ` (gamma). `m_i` counts pages requested in phase `i` but not in phase
`i−1` — the "new" pages, which the adversary must also pay for, giving
the second inequality.

| `k` | Deterministic ratio | `2·H_k` |
|---|---|---|
| 8 | 8 | 5.44 |
| 64 | 64 | 9.51 |
| 1 024 | 1 024 | 15.4 |
| 1 048 576 | 1 048 576 | 28.7 |

**Exponential improvement.** A million-entry cache drops from a
worst-case factor of a million to a factor of 29. MARKING's exact ratio
is `2·H_{k−1}`; the true optimum is `H_k`, attained by PARTITION
(McGeoch and Sleator, 1991) and EQUITABLE (Achlioptas, Chrobak, Noga,
2000). The `H_k` lower bound is from the original marking paper (Fiat,
Karp, Luby, McGeoch, Sleator, Young, J. Algorithms 12(4), 1991).

### 8.1 Worked micro-example: marking versus LRU on a scan

Cyclic access `a b c d a b c d …` with `k = 3` — the sequence that makes
LRU fault 100% of the time. Phases are `[a b c] [d a b] [c d a] …`. Take
phase `[d a b]` starting from cache `{a,b,c}`, all unmarked:

```
  d arrives → fault. Evict uniformly from {a,b,c}. Mark d.

  evict a (1/3): a faults; evict from unmarked {b,c};
                 b goes w.p. 1/2 → faults = 1 + 1 + 0.5 = 2.5
  evict b (1/3): a hits, b faults      = 1 + 0 + 1   = 2.0
  evict c (1/3): a hits, b hits        = 1 + 0 + 0   = 1.0

  E[faults per phase] = (2.5 + 2.0 + 1.0)/3 = 1.8333
```

Check against theory: `m_i = 1` (only `d` is new), so the bound gives
`1 · H_3 = 1 + 1/2 + 1/3 = 1.8333`. **Tight to the digit.**

| Policy on `abcd abcd…`, k=3 | Faults per 3 requests |
|---|---|
| LRU (deterministic) | 3.000 |
| MARKING (randomised) | 1.833 |
| MIN (offline) | 1.000 |

**Read it as:** one line of randomness turns a policy that faults on
every scan request into one that faults on 61% of them, against an
optimum of 33%. Random eviction among unreferenced pages is not a
compromise; it is the provably right response to scans.

> **Java dev note.** Redis already ships a coarse version. `allkeys-lru`
> keeps no global LRU list; it samples `maxmemory-samples` keys (default
> **5**, 5–10 recommended) and evicts the oldest of the sample. The
> motive was O(1) memory, but it inherits the anti-thrash benefit free.
> Redis **8.6** adds an `LRM` (least-recently-*modified*) policy that
> updates the clock only on writes. A pure, exact LRU would be *worse*
> under scan.

---

## 9. Resource augmentation: the bound engineers actually use

`k`-competitive is a depressing number. Sleator and Tarjan's 1985 paper
contains a second, far more useful theorem: compare online LRU at size
`k` against an offline optimum with a **smaller** cache of size `h ≤ k`.

```
                                k
    LRU_k(σ)  ≤  ────────────────────── · OPT_h(σ)  +  k
                       k − h + 1

    h = k     → ratio k        (the useless bound)
    h = 0.9k  → ratio ≈ 10
    h = k/2   → ratio ≈ 2      (k=1000 → 1000/501 = 1.996)
```

**Read it as:** giving your online cache more memory than the clairvoyant
you are measured against collapses the ratio from `k` to a small
constant. `h` is the offline optimum's cache size.

> **Key idea — the practical translation.** *Doubling your cache makes
> LRU 2-competitive against a clairvoyant running at the original size.*
> This is the most actionable theorem in the paging literature and the
> most common real fix. When hit rate is bad and the policy debate
> starts, the theory says the policy argument is worth a constant factor
> while the memory argument is worth the whole `k`-to-2 collapse. Buy
> RAM first, argue about eviction second.

---

## 10. Why LRU works anyway

The `k`-competitive bound predicts catastrophe. Measured on real traces,
LRU lands within roughly 5–30% of MIN. Something in the model is wrong,
and it is worth knowing exactly what.

```
  WORST CASE              REAL TRACE
  ┌──────────────────┐    ┌───────────────────────────┐
  │ every request is │    │ 80% of requests hit a few │
  │ the page you     │    │ % of keys; working set    │
  │ just evicted     │    │ drifts slowly; scans rare │
  └──────────────────┘    └───────────────────────────┘
   ratio = k               ratio ≈ 1.1 – 1.4
      ▲                          ▲
   an input a hostile      an input generated by humans
   client can send         and business logic
```

Four rigorous ways the gap has been closed — all better than "LRU is fine
in practice, trust me":

| Model | Restriction on σ | Result for LRU |
|---|---|---|
| Access graph (BIRS 1991) | walks on a transition graph | near-optimal |
| Locality / working set | window of `n` has ≤ `f(n)` distinct | **optimal** |
| Loose competitiveness | almost all cache sizes | constant |
| Resource augmentation | OPT gets a smaller cache | `k/(k−h+1)` |

The locality model (Denning 1968; Albers, Favrholdt, Giel, JCSS 2005)
with concave `f` is the one to cite when someone claims LRU is
theoretically weak: in it, LRU is provably optimal among online
algorithms. Young's *loose competitiveness* (1994) explains why bumping
cache size often fixes things discontinuously — the bad cases are
isolated values of `k`.

> **Key idea.** "The worst case does not happen" is a claim about your
> *threat model*, not your algorithm. It holds for a recommendation
> cache. It fails for any cache keyed on something a client controls:
> `?cachebust=<random>` turns an LRU-flavoured CDN cache into the `k+1`
> cyclic adversary, deliberately. That is a real DoS class, and the
> mitigation is admission control — cache only on the *second* miss —
> which is exactly what W-TinyLFU and S3-FIFO do structurally.

---

## 11. What actually ships in 2026

Verified as of **August 2026**.

| Policy | Idea | Where it ships |
|---|---|---|
| CLOCK / approx-LRU | reference bit, O(1) | Linux, InnoDB, Redis |
| SLRU / 2Q | probation + protected | memcached 1.6.45 |
| ARC | adaptive recency/frequency | ZFS |
| W-TinyLFU | frequency **admission** | Caffeine 3.2.x (Java) |
| S3-FIFO / SIEVE | small + main FIFO queues | Google, VMware, Redpanda |

**The idea that beat LRU is admission, not eviction.** LRU asks "what
should I remove?"; the better question is "should this come in at all?" A
one-hit-wonder that enters displaces something useful, and a scan is a
stream of one-hit-wonders.

- **W-TinyLFU** (Einziger, Friedman, Manes, 2015) keeps a Count-Min
  sketch (doc [04](../Part-1-Probabilistic-and-Streaming/04-Count-Min-Sketch.md))
  of frequencies with periodic halving plus a small LRU window; a
  candidate is admitted only if its estimated frequency beats the
  victim's. Caffeine (**3.2.2**, July 2026, Java 11+) is the reference
  implementation and sits behind most modern `@Cacheable` setups.
- **S3-FIFO** (Yang, Zhang, Qiu, Yue, Rashmi, SOSP 2023) replaces the
  linked-list machinery with three FIFO queues — small 10%, main 90%, and
  a ghost queue of evicted keys. Across 6,594 traces from 14 datasets it
  beat 12 state-of-the-art policies, cutting LRU's miss ratio by up to
  **72%** and matching LRU's hit ratio with about **46% less memory**.
- **SIEVE** (Zhang, Yang, Yue, Vigfusson, Rashmi, NSDI 2024) is smaller
  still: one FIFO queue, one moving hand, one bit per object. Survivors
  stay **in place** rather than being promoted to the head — the entire
  difference from CLOCK, and the reason it works. It cuts ARC's miss
  ratio by up to 63.2% (mean 1.5%).
- **LRB** (Song, Berger, Li, Lloyd, NSDI 2020) goes the other way and
  learns to imitate a relaxed Belady, cutting CDN WAN traffic 4–25% on
  six production traces.

```
  THE ARC OF THE FIELD
  1966  MIN — the offline ruler
  1985  LRU/FIFO are k-competitive, and that is optimal
  1991  randomised marking: 2·H_k
  2003  ARC: adaptive recency/frequency balance
  2015  W-TinyLFU: admission via a frequency sketch
  2023  S3-FIFO: FIFO queues + ghosts beat everything
  2024  SIEVE: one queue, one hand, one bit
  ──────────────────────────────────────────────────────
  Worst-case ratio across ALL of these: still exactly k.
  Every gain since 1985 is a NON-worst-case gain.
```

> **Java dev note.** `new LinkedHashMap<>(16, 0.75f, true)` with an
> overridden `removeEldestEntry` gives exact LRU in eight lines, and is
> the wrong thing to ship: access-order relinking mutates the map on
> **read**, so every `get` needs the write lock. Caffeine buffers reads in
> per-thread ring buffers and replays them asynchronously into the
> policy, making the policy eventually consistent with access order.
> *That* design decision, not W-TinyLFU itself, is why Caffeine's read
> throughput is an order of magnitude above a synchronised
> `LinkedHashMap`. S3-FIFO and SIEVE remove promotion entirely, which is
> why they scale across many cores.

For calibration: Twitter's OSDI 2020 study covered 153 in-memory cache
clusters and 80 TB of trace, and research configurations on those traces
commonly target ~2% miss ratios (~7% for Meta's MetaKV traces). If your
cache misses 30% of the time, no eviction policy will save you — you have
a sizing or key-design problem.

---

## 12. List update and move-to-front

Maintain a linked list under accesses. Accessing position `i` costs `i`.
After an access you may move that item forward for free; any other
adjacent swap costs 1.

```
  LIST:  [ d ][ a ][ f ][ b ][ c ]
                       ▲ access b, cost 4
  MOVE-TO-FRONT:
         [ b ][ d ][ a ][ f ][ c ]
           ▲ free
```

Sleator and Tarjan proved MTF 2-competitive in the *same* 1985 CACM paper
as the paging bounds — which is where potential-function amortised
analysis entered the mainstream.

```
  Φ = number of INVERSIONS between MTF's list and OPT's list
      (pairs ordered one way in MTF, the other in OPT)

  amortised cost of one MTF access = actual cost + ΔΦ
                                   ≤ 2·(OPT's cost) − 1

  summing over m accesses with Φ_0 = 0:
        C_MTF(σ)  ≤  2·C_OPT(σ)  −  m
```

**Read it as:** `Φ` (Phi) is a bank account measuring how far MTF's order
disagrees with OPT's. Moving an item to the front destroys many
inversions — paying for itself — and creates at most as many as OPT's own
position for that item implies. `m` is the number of accesses.

| Algorithm | Ratio | Class |
|---|---|---|
| MTF | 2 | deterministic, optimal |
| Transpose | unbounded | deterministic |
| BIT | 1.75 | randomised (oblivious) |
| COMB | 1.6 | randomised (oblivious) |
| lower bound | 1.5 | randomised |

COMB (Albers, von Stengel, Werchner, IPL 1995) mixes BIT and TIMESTAMP;
the 1.5-to-1.6 gap is still open as of 2026. **Transpose** — swap with the
predecessor — is the intuitive policy and is *not* competitive: alternate
accesses to the last two items and it never makes progress.

Where it lands: the MTF transform is the middle stage of bzip2
(Burrows–Wheeler → MTF → Huffman), converting local repetition into small
integers — the competitive property restated in entropy terms. Promoting
a found entry to the head of its hash-bucket chain is MTF, and it is why
a collision-heavy but skewed workload stays fast. Firewall chains,
`RewriteRule` lists, Envoy route tables and Spring Security filter
matchers are all linear scans that *could* self-organise, but rule order
carries semantics — a real case where the algorithmically correct answer
is blocked by a correctness constraint, and the right move is offline
reordering with an equivalence check.

> **Java dev note.** A `CopyOnWriteArrayList` used as a listener registry
> is a list-update instance where every exchange costs `O(n)` (a full
> array copy), so MTF's free-exchange model does not apply and the right
> answer is a static frequency-sorted order computed at startup. The
> general lesson: check that your cost model matches the paper's before
> importing its policy.

---

## 13. Online matching and ad allocation

Offline vertices (advertisers, drivers, servers) are known up front.
Online vertices (queries, riders, requests) arrive one at a time, reveal
their edges, and must be matched or dropped **immediately and
irrevocably**. Maximise matches.

```
   OFFLINE (known)        ONLINE (arriving)

     u1 ●───────────────● v1   ← sees {u1,u2}, decides NOW
        │ ╲
        │  ╲
     u2 ●   ╲──────────● v2    ← sees {u1} only; if v1 took
                                 u1, v2 is lost
```

Greedy matches `v1→u1` (why not?), then `v2` is stranded: ALG = 1,
OPT = 2. **Greedy is 1/2-competitive**, and this two-vertex graph shows
the bound is tight.

### 13.1 RANKING: 1 − 1/e, and it is optimal

```
  RANKING  (Karp, Vazirani, Vazirani, STOC 1990)
    1. Before anything arrives, draw a uniformly random
       permutation π of the OFFLINE vertices.
    2. Match each arrival to its available neighbour with
       the best π-rank; if none, drop it.

    E[ALG] ≥ (1 − 1/e)·OPT ≈ 0.6321·OPT     and this is
    the best any online algorithm can do.
```

**Read it as:** one random permutation, fixed once, lifts 1/2 to 0.632.
`π` (pi) here is a random priority order, not the constant.

```
  On the graph above:
    π = (u1 ≻ u2), p=1/2:  v1→u1, v2 blocked   ALG = 1
    π = (u2 ≻ u1), p=1/2:  v1→u2, v2→u1        ALG = 2
    E[ALG] = 1.5, OPT = 2 → ratio 0.75 ≥ 0.632 ✓
```

**Where `1 − 1/e` comes from.** In the modern economics/dual-fitting
proof, a matched pair splits its unit of value as `g(t)` to the offline
vertex of rank `t` and `1 − g(t)` to the arrival. Forcing that split to
dominate the LP dual constraint on *every* edge pins `g(t) = e^(t−1)`,
and integrating gives `1 − 1/e`. The exponential is not chosen, it is
forced — the same phenomenon as the `e^x/(e−1)` density in §5. Whenever an
online problem's optimal ratio involves `e`, a differential equation of
the form `g' = g` fell out of an indifference condition.

### 13.2 AdWords: matching with budgets and bids

Advertiser `i` has budget `B_i`; query `j` carries bid `b_ij`; allocating
spends `b_ij`. Maximise revenue (Mehta, Saberi, Vazirani, Vazirani, JACM
54(5), 2007).

```
  MSVV rule: give query j to the advertiser maximising

        b_ij · ψ(x_i)      where  ψ(x) = 1 − e^(x−1)

  x_i = fraction of advertiser i's budget already spent
```

**Read it as:** do not simply take the highest bid — discount each bid by
how depleted that advertiser's budget is, with a *specific* exponential
trade-off. `ψ` (psi) is that function: full weight `ψ(0) = 1 − 1/e ≈
0.632` at 0% spent, `ψ(1) = 0` at exhaustion.

This gives **1 − 1/e**, optimal, under the **small-bid assumption**
(`max_j b_ij / B_i → 0`) — true for search ads, where a click costs a few
USD against a five-figure daily budget, false for programmatic display
with reserve pricing. Without small bids the problem sat at greedy's 0.5
for fifteen years until **AdWords in a Panorama** (Huang, Zhang, Zhang,
FOCS 2020) reached 0.5016 — a 0.16% gain that matters because it proved
the 0.5 barrier was not real.

### 13.3 Reading this as an infrastructure engineer

Strip the advertising and the structure is **irrevocable assignment of
arriving work to capacity-limited resources**. You have shipped this.

| Your system | Offline vertices | Online vertices |
|---|---|---|
| Rate-limited API | per-tenant quota | requests |
| GPU scheduler | node capacity | training jobs |
| Sharded consumer | partition owners | new partitions |
| LLM gateway | per-provider TPM quota | completions |

The transferable lesson is **the discount, not the ratio**: a router that
ignores remaining capacity is 0.5-competitive; weighting by
`ψ(x) = 1 − e^(x−1)` — preferring the backend with exponentially more
budget left — is 0.632-competitive and costs one `Math.exp` per decision.

> **Java dev note.** Envoy's `LEAST_REQUEST` with `choice_count: 2` is the
> power-of-two-choices balancer from doc
> [08](08-Randomized-Algorithms.md); it optimises *instantaneous load*. If
> your backends have a **budget** instead — a per-tenant token bucket, a
> per-model TPM quota — least-request is the wrong objective and the MSVV
> discount is the right one. This is a common real bug in LLM gateway
> routing: sending traffic to the least-busy provider burns the quota you
> will need for requests only that provider can serve.

---

## 14. Online load balancing

`m` identical machines; jobs arrive one at a time with processing time
`p_j` and must be assigned immediately; minimise makespan. **Greedy:**
assign to the least-loaded machine.

```
  Let the makespan be on machine M and let job j be the LAST
  job placed there, at load L.

    greedy chose the least-loaded machine, so
      L ≤ (Σp − p_j)/m ≤ OPT − p_j/m
    makespan = L + p_j
             ≤ OPT − p_j/m + p_j
             = OPT + p_j·(1 − 1/m)
             ≤ OPT + OPT·(1 − 1/m)     (since p_j ≤ OPT)
             = (2 − 1/m)·OPT
```

**Read it as:** two facts do all the work — average load lower-bounds
OPT, and the largest single job lower-bounds OPT. Every list-scheduling
bound in the literature refines these two. `p_j` is job `j`'s processing
time, `m` the machine count.

```
  m = 3, jobs arriving 3, 3, 2, 2, 2, 4:
     M1=3 │ M2=3 │ M3=2 │ M3=4 │ M1=5 │ M2=7  → makespan 7
     OPT: {4,2}=6 {3,3}=6 {2,2}=4            → makespan 6
     ratio 7/6 = 1.167 ,  bound 2 − 1/3 = 1.667
```

| Setting | Best known online | Lower bound |
|---|---|---|
| Identical machines | 1.9201 (Fleischer–Wahl) | 1.88 (Rudin) |
| Greedy, identical | 2 − 1/m | 2 − 1/m, tight |
| Restricted assignment | Θ(log m) | ⌈log₂(m+1)⌉ |

Two things to take from that table. First, thirty years of work moved the
identical-machines bound from 2 to 1.9201 against a 1.88 lower bound:
**greedy is within 4% of the best possible online algorithm**, which is
why every production scheduler is greedy. Second, **restricted
assignment** — each job runnable only on a subset of machines (GPU type,
AZ, node selector, taint toleration, data locality) — is fundamentally
harder at `Θ(log m)` (Azar, Naor, Rom). Adding a node selector does not
merely narrow choice; it moves you into a strictly worse competitive
class.

> **Java dev note.** `ForkJoinPool` work-stealing is a *decentralised*
> greedy list schedule: nothing computes an assignment, each idle worker
> steals from a random victim's deque tail. It inherits Graham's
> `2 − 1/m` shape while avoiding the central queue that would bottleneck
> it. Its failure mode is Graham's tight example — one enormous task
> submitted last — which is why splitting thresholds matter more than
> pool size, and why a blocking call inside a `parallelStream()` destroys
> the bound by making `p_j` unbounded relative to OPT. `ManagedBlocker`
> exists to restore it.

---

## 15. Secretary, prophets, and optimal stopping

Everything so far assumed adversarial order. The **random-order model**
lets the adversary pick the *set* while nature shuffles the *order* — a
much better fit for "candidates apply over a quarter" or "spot prices
arrive over a week".

```
  SECRETARY: n candidates, random order, relative ranks
  only, hire/reject irrevocably. Maximise P(hire the best).

    Strategy: reject the first r − 1, then take the first
    candidate better than everything seen so far.

    P(success) = Σ (i = r … n) (1/n)·(r−1)/(i−1)
               ≈ −x·ln x      where x = (r−1)/n

    d/dx[−x ln x] = −ln x − 1 = 0  ⇒  x = 1/e
    P(success) at the optimum = 1/e ≈ 0.3679
```

**Read it as:** observe about **37%** of the candidates hiring nobody,
then take the first that beats them all. You land the very best candidate
about 37% of the time — and that fraction is independent of `n`. `x` is
the observing fraction; the two `1/e`s coincide by calculus, not by any
deeper identity.

### 15.1 The prophet inequality is the one you will use

Secretary gives you no numbers, only ranks, and optimises `P(best)` — an
odd objective, since losing by a hair is not a failure in real life. The
**prophet inequality** fixes both. Values `X_1 … X_n` are drawn from
**known, independent** distributions and revealed one at a time; accept
one, irrevocably.

```
  THRESHOLD RULE: choose τ with E[max X_i] = 2τ, then
  accept the first X_i ≥ τ.

      E[ your value ]  ≥  (1/2)·E[ max X_i ]
  and 1/2 is TIGHT: no online rule beats it.
```

**Read it as:** with known distributions, one fixed threshold at half the
expected maximum guarantees half the prophet's value. `τ` (tau) is that
threshold — computed offline, no adaptivity, and provable.

| Model | Knows | Guarantee | Fits |
|---|---|---|---|
| Adversarial | nothing | often weak | hostile input |
| Secretary (ROM) | ranks, random order | 1/e best | hiring |
| Prophet | distributions | 1/2 of E[max] | priced markets |

> **Key idea.** Choosing the model *is* the engineering decision.
> Adversarial for anything a client controls; random-order for internally
> generated arrivals; prophet for anything you have history for. A
> 1/2-competitive prophet rule on the right model beats a
> 0.632-competitive rule on the wrong one.

**Where it lands.** Spot-price bidding and interruption handling: you see
prices sequentially and hold a year of history, so it is a prophet
setting and the threshold rule is a two-line policy. GPU capacity
purchase timing at USD 39.80/hour for eight H200s (post-July-2026
pricing) with fluctuating availability: accept the first offer above a
precomputed threshold. **Not** A/B test stopping — peeking at a running
experiment and stopping on a good result inflates the false-positive
rate; the correct tools are sequential testing and always-valid p-values.
Do not let the analogy write your stats. Finally, **matroid secretary**
(selecting a *set* under independence constraints) is still open as of
2026: no `O(1)`-competitive algorithm is known, only `O(log log rank)`.

---

## 16. Learning-augmented online algorithms

This is where the field went after 2018, and it matters directly if your
work is heading AI-adjacent. The premise: you have a **prediction** — from
a model, yesterday's traffic, a forecast — with no guarantee it is any
good. Two definitions carry the area (Lykouris and Vassilvitskii, ICML
2018 / JACM 2021; Purohit, Svitkina, Kumar, NeurIPS 2018):

```
  CONSISTENCY = competitive ratio when the prediction is
                PERFECT.               (want ≈ 1)
  ROBUSTNESS  = competitive ratio when the prediction is
                ADVERSARIALLY WRONG.   (want ≤ the classical
                                        bound, never worse)

  SKI RENTAL WITH A PREDICTION y OF THE SEASON LENGTH,
  trust parameter λ ∈ (0,1):
      if y ≥ B :  buy on day ⌈ λ·B ⌉     (predicted long → early)
      else     :  buy on day ⌈ B/λ ⌉     (predicted short → late)

      consistency (1 + λ) ,  robustness (1 + 1/λ)

      λ = 0.1 → consistent 1.10, robust 11.0  (trust the model)
      λ = 0.5 → consistent 1.50, robust  3.0
      λ = 1.0 → consistent 2.00, robust  2.0  (classical
                                               BREAK-EVEN)
```

**Read it as:** `λ` (lambda) is a single dial between "trust the model"
and "trust the proof". It never breaks the guarantee; it only chooses
where on the curve you sit. Wei and Zhang (NeurIPS 2020) established the
*optimal* robustness–consistency trade-offs for ski rental, so this curve
is known to be the right shape rather than an artefact. The area is live:
2026 work covers distributional predictions of unknown quality
(arXiv:2602.21104), Bayesian discrete-distribution variants
(arXiv:2512.07313) and learning-augmented online vertex cover
(arXiv:2606.22831).

**Caching with predictions.** Give the cache a predicted next-arrival time
per object — an approximate Belady oracle. Predictive Marking is
`O(1)`-competitive when predictions are good, degrades smoothly with
total prediction error `η` (eta), and **never** exceeds `O(log k)`,
inheriting the marking guarantee as a floor. That safety property is
exactly what made LRB (§11) deployable: a learned cache that can be
arbitrarily bad under distribution shift is not shippable in a CDN; one
that provably degrades to randomised marking is.

> **Key idea — the design pattern, independent of caching.** Wrap the
> model's output in a classical algorithm that treats it as *advice*, not
> truth, so the worst case is bounded by the algorithm and the average
> case by the model. Same shape as a circuit breaker around an ML
> service. Ship every predictive control loop this way: predictive
> scale-up with a reactive floor, learned query planner with a
> rule-based fallback, LLM router with a static default.

> **Java dev note.** Concretely: a Spring service pre-warming instances
> from a traffic forecast should keep the reactive HPA as a *floor*, not
> replace it. Consistency = the forecast is right and you never
> cold-start; robustness = the forecast is garbage and you are no worse
> than plain HPA. If your predictive autoscaler can *remove* capacity the
> reactive rule would have kept, you have built an unbounded-robustness
> system.

---

## 17. Applying competitive analysis, and debugging it

```
  THE FOUR-STEP RECIPE
  1. IDENTIFY THE TWO COSTS — recurring (per unit time or
     request) versus one-time (switch, provision, commit).
  2. COMPUTE B = one-time / recurring, in the recurring
     cost's own units.
  3. SET YOUR THRESHOLD TO B → 2-competitive on every
     workload, forever.
  4. IF THE RESOURCE IS DIVISIBLE, LADDER IT → 1.58-
     competitive, deterministically (§5.2).
```

| Use competitive analysis when | Use something else when |
|---|---|
| Input is client-controlled | Input is your own batch job |
| Decisions are irrevocable | You can undo cheaply |
| You have no distribution | You have a year of history |

If you *can* revise — a rebalancer, a descheduler, a compaction pass —
you are in the dynamic regime of doc
[09](09-Approximation-Algorithms.md), not the online one. Adding a
second, slower correcting loop is often the highest-value change
available: it converts an online problem into an offline one.

**The design-doc paragraph that survives review:**

> We set `consolidateAfter` to the ratio of node re-provisioning cost to
> idle-node cost per minute (≈3.25 minutes of degraded capacity over one
> minute of idle node, at our internal SLO exchange rate `k = 3`), giving
> ~10 minutes. This is the ski-rental break-even, so idle spend is
> provably within 2× of a perfectly clairvoyant policy on any traffic
> pattern, adversarial ones included. The only assumption is `k`; if the
> SLO team revises it, the timeout follows linearly.

### 17.1 The five ways this goes wrong

```
  1 RATIO CITED, CONSTANTS IGNORED. COMB is 1.6-competitive
    and MTF is 2 — but on a hash chain of length 4, MTF wins
    3× on wall clock.
  2 WRONG ADVERSARY MODEL. You proved an oblivious bound and
    deployed where clients observe your behaviour (cache
    timing, retry-on-miss). Randomisation buys nothing there.
  3 COST MODEL MISMATCH. Paging assumes uniform page cost; a
    CDN's objects differ 10^4 in size and 10^2 in fetch cost.
    That is weighted caching, with different bounds.
  4 CLOSED LOOP. OPT(σ) assumes σ is independent of your
    decisions. An autoscaler that sheds load changes the load.
  5 BREAK-EVEN IN THE WRONG UNITS. Comparing a money cost to
    a latency cost with no exchange rate. If you cannot state
    k, you cannot set the timeout.
```

### 17.2 Recipe: compute Belady MIN on your own trace

Stop arguing about policies and measure the ceiling.

```java
// Belady MIN fault count. trace = interned key ids.
static int minFaults(int[] trace, int k) {
    int n = trace.length;
    int[] next = new int[n];               // next use, or n
    Map<Integer,Integer> seen = new HashMap<>();
    for (int i = n - 1; i >= 0; i--) {
        Integer nx = seen.get(trace[i]);
        next[i] = (nx == null) ? n : nx;
        seen.put(trace[i], i);
    }
    Set<Integer> cache = new HashSet<>();
    Map<Integer,Integer> nextUse = new HashMap<>();
    int faults = 0;
    for (int i = 0; i < n; i++) {
        int key = trace[i];
        if (!cache.contains(key)) {
            faults++;
            if (cache.size() == k) {       // evict farthest
                int victim = -1, far = -1;
                for (int c : cache) {
                    int u = nextUse.get(c);
                    if (u > far) { far = u; victim = c; }
                }
                cache.remove(victim);
                nextUse.remove(victim);
            }
            cache.add(key);
        }
        nextUse.put(key, next[i]);
    }
    return faults;
}
```

The scan over `cache` is `O(k)` per fault, which is fine for `k` in the
thousands; swap in a lazy-deletion max-heap keyed on next-use for large
`k` and it becomes `O(n log n)`. A 100 M-request trace then runs in a
couple of minutes. **Then** build this table:

```
   your policy's miss ratio       8.1%
   Belady MIN, same size          6.4%  ← the ceiling
   ──────────────────────────────────────────────
   headroom from a policy change  1.7 pp

   Belady MIN at 2× size          3.0%
   ──────────────────────────────────────────────
   headroom from more memory      5.1 pp  ← buy RAM
```

It ends most cache-tuning debates in ten minutes.

### 17.3 Recipe: measure the break-even, and test the invariant

For any timeout knob, instrument both legs for a week, then divide.

```java
meterRegistry.counter("idle.node.minutes").increment(idleMin);
meterRegistry.timer("node.reprovision.duration")
             .record(bootMs + pullMs + warmupMs,
                     TimeUnit.MILLISECONDS);
// Weekly: B = reprovisionCost / idleCostPerMinute, both
// priced in the SAME unit (money, or SLO-minutes at rate k).
// Then assert configuredTimeoutMinutes ≈ B.

@Property
void neverWorseThanTwiceOptimal(
        @ForAll @IntRange(min=2, max=50)  int B,
        @ForAll @IntRange(min=1, max=500) int seasonLen) {
    long alg = SkiRental.breakEven(B, seasonLen);
    long opt = Math.min(seasonLen, B);
    assertThat(alg).isLessThanOrEqualTo(2L * opt);
}
```

If `B` and the configured value disagree by more than 2×, you are paying
for it, and the direction tells you which failure you bought: too small
means constant re-provisioning, too large means idle capacity. Wiring the
property test to the real config value makes the competitive ratio a
**unit-testable invariant** — which is precisely what makes it worth more
than a heuristic.

### 17.4 Recipe: a scan-resistant marking cache in 25 lines

```java
final class MarkingCache<K> {
    private final int k;
    private final LinkedHashMap<K,Boolean> marks =
        new LinkedHashMap<>();           // value = marked?
    private final Random rng = new Random();
    MarkingCache(int k) { this.k = k; }

    boolean access(K key) {              // true = hit
        Boolean m = marks.get(key);
        if (m != null) { marks.put(key, true); return true; }
        if (marks.size() == k) {
            List<K> free = marks.entrySet().stream()
                .filter(e -> !e.getValue())
                .map(Map.Entry::getKey).toList();
            if (free.isEmpty()) {        // phase boundary
                marks.replaceAll((a, b) -> false);
                free = new ArrayList<>(marks.keySet());
            }
            marks.remove(free.get(rng.nextInt(free.size())));
        }
        marks.put(key, true);
        return false;
    }
}
```

Run it beside LRU and MIN on your trace. On scan-heavy traces you will
see the 3.0 → 1.83 improvement from §8.1 directly.

---

## 18. Why not the alternatives

| Approach | Gives you | Costs |
|---|---|---|
| Competitive analysis | worst-case ratio, no model | pessimism |
| Average-case | tight numbers | a distribution to defend |
| Random-order (ROM) | better ratios | assumes benign ordering |
| Stochastic / MDP | true optimum for the model | model risk, no bound |
| RL | adapts, needs no model | no guarantee under drift |

- **Average-case analysis** is what you should *also* do: it gives the
  p50, competitive analysis gives the p100, and the interesting
  engineering is usually the gap between them (§10).
- **Stochastic control** is strictly better when the distribution is
  genuinely known and stationary. It offers nothing when the distribution
  moves, which in infrastructure is Tuesday.
- **Reinforcement learning** for cache admission and autoscaling genuinely
  ships — LRB is the documented example — and belongs inside the §16
  wrapper so its worst case stays bounded.
- **The k-server problem** generalises all of paging: `k` mobile servers
  on a metric space, serve each request by moving one, minimise distance.
  Paging is `k`-server on a uniform metric. The Work Function Algorithm
  is `(2k−1)`-competitive (Koutsoupias and Papadimitriou, JACM 1995), and
  the `k`-server conjecture remains **open** as of 2026 for `k ≥ 3` in
  general metrics. The randomised analogue — that `O(log k)` is
  achievable — was settled **negatively** by Bubeck, Coester and Rabani at
  STOC 2023 (*The randomized k-server conjecture is false!*). Cite it when
  someone claims theory has run out of open problems.

---

## 19. Summary: what you should now be able to explain

| Problem | Deterministic | Randomised |
|---|---|---|
| Ski rental | 2 − 1/B, optimal | e/(e−1) ≈ 1.582, optimal |
| Paging, k pages | k, optimal | H_k optimal; marking 2H_k |
| List update | 2 (MTF), optimal | 1.6 (COMB); ≥ 1.5 |
| Online matching | 1/2 (greedy) | 1 − 1/e (RANKING), optimal |
| Makespan, m mach. | 2 − 1/m greedy; 1.9201 | — |
| Secretary / prophet | 1/2 (threshold), tight | 1/e (secretary) |

- [ ] State the competitive-ratio definition in both directions, and why
      the additive `b` exists.
- [ ] Name the three adversary models, and say why randomisation is
      worthless against an adaptive **offline** one.
- [ ] Derive `2 − 1/B` for ski rental *and* the matching lower bound
      ("the adversary ends the season on your buy day").
- [ ] Derive `e/(e−1)` from the density `e^x/(e−1)`, and explain why the
      distribution makes the adversary indifferent.
- [ ] Explain why laddering a commitment across a fleet turns the 1.58
      expectation into a 1.58 guarantee.
- [ ] Prove LRU is `k`-competitive by phase decomposition, and prove `k`
      is a lower bound by requesting whatever was just evicted.
- [ ] Say why LFU and LIFO are not competitive at all, and why FIFO has
      Belady's anomaly while LRU does not.
- [ ] State `k/(k−h+1)` and translate it: double the cache and LRU is
      2-competitive against a clairvoyant at the old size.
- [ ] Give three rigorous reasons LRU beats its worst case, and one
      production case where it does not (cache-busting).
- [ ] Explain admission control as the idea that beat eviction, naming
      W-TinyLFU, S3-FIFO and SIEVE with one distinguishing sentence each.
- [ ] Explain MSVV's `ψ(x) = 1 − e^(x−1)`, and why least-request routing
      is wrong when backends hold budgets rather than loads.
- [ ] Derive `1/e` for the secretary problem, state the prophet
      inequality, and say which fits which production situation.
- [ ] Define consistency and robustness, and pick `λ` for a
      learning-augmented ski rental at a stated trust level.
- [ ] Compute Belady MIN on a real trace and use it to choose between
      "change the policy" and "buy RAM".

**The one-paragraph version.** Online algorithms are what you run whenever
a decision cannot wait for the rest of the input — every cache, scheduler,
autoscaler and router you own. Competitive analysis prices that ignorance
against a clairvoyant benchmark, and the numbers are small and memorable:
2 for rent-versus-buy, `k` for deterministic paging, `H_k` once you
randomise, `1 − 1/e` for online matching, `1/e` for optimal stopping. The
reusable move is the break-even: divide the one-time cost by the recurring
cost, set your timeout there, and you are within 2× of perfect foresight
on every workload forever. The second move is to notice that worst case
and real case diverge sharply in caching, and that the honest response is
to measure Belady MIN on your own trace instead of arguing about
policies. The third — the one that will matter most over the next five
years — is to wrap every model-driven decision in a classical online
algorithm, so the model buys you consistency without costing you
robustness.

**Where to go next.** The [suite index](../00-README-and-Learning-Path.md)
for Part 3 (Search and Indexing).
[09 — Approximation Algorithms](09-Approximation-Algorithms.md) is this
doc's offline sibling: you can see everything, you just cannot search it.
[08 — Randomized Algorithms](08-Randomized-Algorithms.md) holds Yao's
principle and the concentration bounds spent here.
[04 — Count-Min Sketch](../Part-1-Probabilistic-and-Streaming/04-Count-Min-Sketch.md)
is the frequency estimator that makes W-TinyLFU's admission filter fit in
a cache line.

---

## 20. Sources

**Foundations.** Sleator and Tarjan, *Amortized efficiency of list update
and paging rules*, CACM 28(2), 202–208, 1985 — origin of competitive
analysis, LRU/FIFO `k`-competitiveness, resource augmentation, MTF.
Belady, IBM Systems Journal 5(2), 1966 (MIN). Karlin, Manasse, Rudolph,
Sleator, *Competitive snoopy caching*, Algorithmica 3, 1988. Karlin,
Manasse, McGeoch, Owicki, *Competitive randomized algorithms for
nonuniform problems*, Algorithmica 11(6), 542–571, 1994 (`e/(e−1)`).
Ben-David, Borodin, Karp, Tardos, Wigderson, Algorithmica 11(1), 1994
(adversary models). Borodin and El-Yaniv, *Online Computation and
Competitive Analysis*, CUP 1998 — the standard reference.

**Paging.** Fiat, Karp, Luby, McGeoch, Sleator, Young, *Competitive
paging algorithms*, J. Algorithms 12(4), 1991 (marking, `2H_k`, `H_k`
lower bound). McGeoch and Sleator, Algorithmica 6, 1991 (PARTITION).
Achlioptas, Chrobak, Noga, TCS 234, 2000 (EQUITABLE; MARKING is exactly
`2H_{k−1}`). Borodin, Irani, Raghavan, Schieber, JCSS 50(2), 1995 (access
graphs). Denning, CACM 11(5), 1968; Albers, Favrholdt, Giel, JCSS 70(2),
2005 (locality). Young, Algorithmica 11(6), 1994 (loose competitiveness).

**List update, matching, scheduling.** Reingold, Westbrook, Sleator,
Algorithmica 11, 1994 (BIT). Albers, von Stengel, Werchner, IPL 56, 1995
(COMB, 1.6). Karp, Vazirani, Vazirani, STOC 1990 (RANKING); Birnbaum and
Mathieu, SIGACT News 39(1), 2008 and Goel and Mehta, SODA 2008
(simplified proofs). Mehta, Saberi, Vazirani, Vazirani, JACM 54(5), 2007
(AdWords); Huang, Zhang, Zhang, FOCS 2020, arXiv:2009.04114 (0.5016);
Mehta, *Online matching and ad allocation*, FnT-TCS, 2013. Graham, Bell
System Technical Journal 45, 1966. Fleischer and Wahl, ESA 2000 (1.9201).
Azar, Naor, Rom, J. Algorithms 18(2), 1995 (`Θ(log m)`).

**Stopping and k-server.** Lindley 1961 / Dynkin 1963 (secretary).
Krengel–Sucheston–Garling 1977–78 (prophet inequality). Koutsoupias and
Papadimitriou, JACM 42(5), 1995 (WFA, `2k−1`). Bubeck, Cohen, Lee, Lee,
Mądry, STOC 2018 (`O(log²k)` on HSTs). Bubeck, Coester, Rabani, *The
randomized k-server conjecture is false!*, STOC 2023. Active as of 2026:
*Randomized k-server in polynomial time* (arXiv:2605.01497).

**Learning-augmented (verified August/September 2026).** Lykouris and
Vassilvitskii, ICML 2018 / JACM 68(4), 2021 (competitive caching with ML
advice). Purohit, Svitkina, Kumar, NeurIPS 2018 (ski rental
consistency/robustness). Wei and Zhang, NeurIPS 2020, arXiv:2010.11443
(optimal trade-offs). Mitzenmacher and Vassilvitskii, CACM 65(7), 2022.
2026: arXiv:2602.21104, arXiv:2603.29233, arXiv:2512.07313 (ski rental
with distributional advice), arXiv:2606.22831 (online vertex cover).
Living index: `algorithms-with-predictions.github.io`.

**Systems (verified August/September 2026).** Einziger, Friedman, Manes,
ACM TOS 13(4), 2017 (TinyLFU); Caffeine **3.2.2**, July 2026, Java 11+.
Yang, Zhang, Qiu, Yue, Rashmi, SOSP 2023 (S3-FIFO: 6,594 traces / 14
datasets, up to 72% miss-ratio cut vs LRU, LRU hit ratio at ~46% less
memory; in production at Google, VMware, Redpanda). Zhang, Yang, Yue,
Vigfusson, Rashmi, NSDI 2024 (SIEVE: ARC miss ratio cut up to 63.2%, mean
1.5%). Song, Berger, Li, Lloyd, NSDI 2020 (LRB: WAN traffic −4% to −25%).
Yang, Yue, Rashmi, OSDI 2020 (153 Twitter cache clusters, 80 TB;
`github.com/twitter/cache-trace`); Meta CacheLib open traces. Megiddo and
Modha, FAST 2003 (ARC). memcached **1.6.45** (9 July 2026; segmented LRU,
extstore). Redis eviction docs: `allkeys-lru` approximated LRU,
`maxmemory-samples` default **5**; `LRM` policy added in Redis **8.6**.
HikariCP **7.1.0** (Java 11+) / **4.0.3** (Java 8): `idleTimeout`
600 000 ms, `maxLifetime` 1 800 000 ms, `keepaliveTime` since 4.0.
Kubernetes HPA scale-down stabilisation window **300 s**; Karpenter
`consolidateAfter` commonly matched to it. AWS as of August 2026: Compute
Savings Plans up to **66%**, EC2 Instance Savings Plans and Standard RIs
up to **72%** (3-year all-upfront); EC2 Capacity Blocks up ~15% in
January 2026 and ~20% on 1 July 2026, `p5e.48xlarge` USD 34.61 → 39.80
per hour; median on-demand H200 ≈ USD 4.50 per GPU-hour, late August 2026.
