# Load Balancing and the Power of Two Choices

> **Where this sits.** Part 2 of
> [Advanced-Algorithms](../00-README-and-Learning-Path.md), after the
> [randomized-algorithms toolkit](08-Randomized-Algorithms.md) and
> [approximation algorithms](09-Approximation-Algorithms.md). Doc 08 built
> the machinery — Chernoff, the probabilistic method, the difference
> between "random input" and "random coins". This doc spends all of it on
> one question that every backend engineer meets and almost nobody derives:
> **given n servers and a stream of requests, where do you send the next
> one?**
>
> The systems view of this question — L4 versus L7, health checks, real
> proxy configs — lives in
> [Networking 20](../../Networking/Part-4-Routing-and-Internet-Scale/20-Load-Balancing-L4-vs-L7.md).
> That doc tells you *which knob*. This one tells you **why the knob has
> the shape it has**, what its guarantee actually says, and — most
> valuable — the exact conditions under which the guarantee evaporates.
>
> **Punchline:** with one random choice, the busiest server carries
> `Θ(log n / log log n)` when `n` requests hit `n` servers, and the
> imbalance **keeps growing** as the system runs. Sample **two** servers
> and take the emptier, and the imbalance collapses to `log₂ log n` — and,
> the part that matters far more in production, it becomes **independent
> of how long the system has been running**. One extra array index buys
> you an exponential improvement and a bound that does not drift.

---

## 1. The felt problem: the fleet that is 40 % idle and on fire

Three pages, one quarter, one root cause.

```
  INCIDENT 1 — "the fleet is idle and the p99 is 4 seconds"
  ───────────────────────────────────────────────────────
  100 pods behind an L7 proxy doing round robin.
  Fleet average CPU: 41 %.  Dashboard: green.
  Two pods at 94 %, queue depth 40, p99 = 4.1 s.
  Autoscaler sees "41 % average" and scales nothing.

  INCIDENT 2 — "the new pod dies every time it joins"
  ───────────────────────────────────────────────────────
  50 balancer instances, each doing least-connections.
  A pod joins with 0 open connections. All 50 balancers
  independently agree it is the best target. It receives
  ~50× its share for one refresh interval, OOMs, gets
  ejected, restarts empty, and the loop repeats.

  INCIDENT 3 — "the broken pod attracted all the traffic"
  ───────────────────────────────────────────────────────
  One pod loses its DB connection pool and starts failing
  in 2 ms instead of serving in 40 ms. Its connection count
  drops to ~0. Least-connections routes *everything* to it.
  A 1-in-100 failure becomes a 100 % failure.
```

Three symptoms, one shape: **the mean is fine and the maximum is not.**
Your SLO is written on the tail. Load balancing is the discipline of
controlling the *maximum* of a load distribution, and the maximum obeys
a different law than the mean.

Here is the honest arithmetic for incident 1, measured rather than
asserted (simulation code in section 12; `n = 100` backends, 10,000
requests):

| Policy | Busiest backend | Worst run seen |
|---|---|---|
| Uniform random (`d = 1`) | 126 % of average | 141 % |
| Two random, pick emptier | 102 % of average | 103 % |

**Read the second row carefully.** The busiest of a hundred backends is
within **2 %** of the mean. That is not a tuning improvement, it is a
different regime — and the only change is that the balancer looked at
two candidates instead of one.

> **Key idea.** Averages are cheap to balance; you get them for free from
> any unbiased policy. What costs money is the *tail of the load
> distribution*, because your p99, your autoscaler, your OOM killer and
> your error budget are all functions of the busiest machine, not the
> average one.

---

## 2. The model: balls into bins

Strip the problem to its skeleton. `m` balls are thrown into `n` bins.
Each ball picks its bin by some rule. We care about **max load** — the
fullest bin — and about the **gap**, `max load − m/n`.

```
   BALLS INTO BINS — the whole model
   ═══════════════════════════════════════════════════

      ball          ball          ball
        │             │             │
        ▼             ▼             ▼
   ┌────────┐  ┌────────┐  ┌────────┐  ┌────────┐
   │ ██     │  │ ██████ │  │        │  │ ███    │
   │ bin 1  │  │ bin 2  │  │ bin 3  │  │ bin 4  │
   └────────┘  └────────┘  └────────┘  └────────┘
      load 2      load 6      load 0      load 3

   average = 2.75      max = 6      gap = 3.25
                                     ▲
                        this number is your p99
```

The reason this toy is worth an hour of your life is that it is the same
toy fourteen times over:

| Balls | Bins | Max load is |
|---|---|---|
| HTTP requests | backend pods | tail latency, OOM risk |
| Keys | hash buckets | worst-case lookup chain |
| Partitions | brokers / shards | the hot shard on the pager |
| Tasks | worker threads | makespan of the parallel job |
| Flows | ECMP paths | the congested link |
| Objects | cache nodes | the node that evicts first |

**The three modelling assumptions**, each of which we will break on
purpose later:

1. **Unit weight** — every ball costs the same. Broken in section 4.6
   (weighted balls) and section 10 (heterogeneous servers).
2. **No departures** — balls never leave. Broken in section 5, where
   bins become queues that drain.
3. **Perfect information** — the placement rule sees true current loads.
   Broken in section 7, which is where most production incidents live.

> **Java dev note.** You have already shipped this model. A `HashMap`
> with `n` buckets and `m` keys *is* balls into bins, and the longest
> collision chain *is* max load. That is why the JDK treeifies a bucket
> at 8 entries: for a well-hashed map, a chain of 8 is astronomically
> unlikely, so hitting one means the hash is adversarial, not unlucky.
> Same math, different name — see
> [Hashing Theory](../Part-1-Probabilistic-and-Streaming/01-Hashing-Theory.md).

---

## 3. Why uniform random is worse than your intuition says

### 3.1 The lightly loaded case: m = n

Throw `n` balls into `n` bins uniformly. Average load is exactly 1. What
is the maximum?

Start with a single bin and count the ways it can be overloaded.

```
  P[ bin i gets ≥ k balls ]
      ≤ C(m, k) · (1/n)^k          (choose which k balls, each
                                    lands in bin i w.p. 1/n)
      ≤ (e·m / (k·n))^k            (using C(m,k) ≤ (e·m/k)^k)
      = (e/k)^k                    (when m = n)
```

**Read it as:** the chance that one particular bin holds at least `k`
balls falls off faster than exponentially in `k`, because you must pick
`k` specific balls *and* have all of them cooperate.

- `C(m, k)` — binomial coefficient, "m choose k"
- `e` — 2.71828…, entering through the standard bound on `C(m,k)`
- `k` — the load level we are testing

Now the union bound over all `n` bins:

```
  P[ max load ≥ k ]  ≤  n · (e/k)^k
```

**Read it as:** the chance that *some* bin is that full is at most `n`
times the chance for one fixed bin. Crude, but the events are nearly
independent, so it is nearly tight.

Set the right-hand side to `1/n` (we want the bound to fail rarely) and
solve for `k`:

```
  n · (e/k)^k = 1/n
  ⇒  k·(ln k − 1) = 2 ln n
  ⇒  k ln k ≈ 2 ln n          (k ≫ 1)
  ⇒  k ≈ 2 ln n / ln k ≈ Θ( ln n / ln ln n )
```

**Read it as:** the max load is the value of `k` that solves
`k · log k = log n` — a self-referential equation whose answer is
"logarithmic, divided by a log-log correction".

- the `ln ln n` in the denominator is exactly the `ln k` you substituted
  back in; that is the whole trick

The matching lower bound (Gonnet 1981) makes it tight: the max load is
`Γ⁻¹(n) − 3/2 + o(1)`, where `Γ⁻¹` is the inverse gamma function. For
engineering purposes, `ln n / ln ln n` with a constant near 1.

**Measured, not asserted** (mean over repeated trials, `m = n`):

| n | `d = 1` max | `d = 2` max | `ln n / ln ln n` |
|---|---|---|---|
| 100 | 4.39 | 2.58 | 3.02 |
| 1,000 | 5.56 | 3.00 | 3.57 |
| 10,000 | 6.90 | 3.07 | 4.15 |
| 100,000 | 8.00 | 3.50 | 4.71 |

Note the shape, not the constants: column two grows steadily, column
three barely moves. `log n / log log n` is a slow function — it grows —
while `log log n` is, for every fleet size you will ever operate,
**effectively a constant between 3 and 4**.

### 3.2 The heavily loaded case: the part that actually bites

`m = n` is the textbook case. Production is `m ≫ n`: a balancer that has
been running for an hour has dispatched millions of requests to hundreds
of backends. Here the classic result is different and much worse.

```
  max load  ≈  m/n  +  Θ( √( (m/n) · ln n ) )
```

**Read it as:** the gap above average grows like the square root of the
average load — so the longer the system runs, the more absolute
imbalance accumulates. It never "averages out".

- `m/n` — the average load, growing linearly in time
- the second term is just the standard deviation of a Binomial
  `(m, 1/n)` load, times the `√(2 ln n)` factor you pay for taking a
  maximum over `n` of them

This is a Chernoff-plus-union-bound argument identical in shape to §3.1;
the derivation lives in
[Mathematics-and-Statistics 17](../../Mathematics-and-Statistics/Part-3-Probability/17-Expectation-Variance-and-Concentration.md).

**Measured** (`n = 10,000` bins, gap = max − average):

| Balls thrown | `d = 1` gap | `d = 2` gap | `d = 3` gap |
|---|---|---|---|
| `m = n` | 5.3 | 2.00 | 2.00 |
| `m = 10n` | 14.7 | 2.33 | 2.00 |
| `m = 100n` | 38.3 | 3.00 | 2.00 |

```
   THE ONE PICTURE TO REMEMBER
   ══════════════════════════════════════════════════
   gap
    │                                    ● d = 1
  40┤                                   ╱   grows like
    │                              ●   ╱    √(m/n · ln n)
  30┤                          ╱
    │                     ●
  20┤              ╱
    │        ●
  10┤   ╱
    │ ●
   0┤ ────────●────────●────────●─────  d = 2
    └──┬──────┬────────┬────────┬────►  balls thrown
       n     10n     100n     1000n
```

> **Key idea.** The single most important property of the power of two
> choices is **not** that `log log n < log n / log log n`. It is that
> with `d ≥ 2` the gap is **independent of `m`** (Berenbrink, Czumaj,
> Steger and Vöcking, STOC 2000 / SIAM J. Comput. 35(6), 2006: max load
> is `m/n + log₂ log n + Θ(1)` with high probability, for *any* `m`).
> A one-choice fleet drifts apart forever. A two-choice fleet reaches a
> steady imbalance in the first few seconds and stays there for a year.

---

## 4. The power of two choices

### 4.1 The idea in one picture

```
   ONE CHOICE                    TWO CHOICES
   ═══════════                   ═══════════

   pick 1 bin                    pick 2 bins, take the emptier
   ┌───┐                         ┌───┐         ┌───┐
   │ ▓ │ ← ball lands here       │ ▓ │ ◄──?──► │ ▓ │
   │ ▓ │   no matter how         │ ▓ │  compare│   │
   │ ▓ │   full it is            │ ▓ │         │   │
   └───┘                         └───┘         └───┘
   load 3                        load 3        load 1
                                                 ▲
                                        ball goes here

   To overload a bin with d=1 you need ONE unlucky draw.
   To overload it with d=2 you need TWO unlucky draws
   AT THE SAME TIME — and "at the same time" is where
   the exponent comes from.
```

The algorithm is four lines and has no state beyond the loads you
already track:

```
  choose_backend(backends):
      a = backends[ random_index() ]
      b = backends[ random_index() ]
      return  (load(a) ≤ load(b)) ? a : b
```

Azar, Broder, Karlin and Upfal, *Balanced Allocations* (STOC 1994; SIAM
J. Comput. 29(1), 1999), proved the result: with `d ≥ 2` choices and
`m = n`, max load is

```
  log log n / log d  +  Θ(1)
```

**Read it as:** the maximum load is the log-log of the fleet size divided
by the log of how many candidates you sample, plus a constant.

- `d` — the number of independently sampled candidate bins
- both logs are base 2 by convention; the base only moves the constant

### 4.2 Why it works: the layered-induction ladder

This is the derivation worth internalising, because it tells you exactly
what the algorithm is buying and therefore exactly when it stops working.

Define `β_i` (beta) as the **fraction of bins with load at least `i`**.

Now ask: for a ball to land in a bin that already has load `≥ i`, what
must happen? With two choices, *both* samples must be bins of load
`≥ i` — otherwise the ball goes to the emptier one, which has load
`< i`. So:

```
  P[ this ball raises some bin from load i to i+1 ]  ≤  β_i²
```

Over `n` balls, the expected number of bins that ever reach load `i+1`
is therefore at most `n · β_i²`, giving the recurrence:

```
  β_(i+1)  ≤  β_i²         and generally     β_(i+1)  ≤  β_i^d
```

**Read it as:** each additional unit of load requires the *conjunction*
of `d` independent bad samples, so the fraction of bins surviving to the
next level is the previous fraction raised to the power `d`.

- `β_i` — fraction of bins with load ≥ i, so `β_0 = 1` and `β_i` is
  non-increasing
- the inequality is heuristic as written; the real proof (layered
  induction, or the modern exponential-potential-function proof) makes
  it rigorous with concentration at each layer

Now run the ladder. At most `m/i` bins can have load `≥ i` (total load
is `m`), so with `m = n` we get a free starting point: `β_4 ≤ 1/4`.
Then, for `n = 10⁶`:

```
  LEVEL   β_i (fraction ≥ this load)   bins at this load
  ─────   ──────────────────────────   ─────────────────
   i=4    1/4         = 2.5e−1           250,000
   i=5    1/16        = 6.2e−2            62,500
   i=6    1/256       = 3.9e−3             3,906
   i=7    1/65,536    = 1.5e−5                15
   i=8    1/4.3e9     = 2.3e−10        less than 1  ◄── stop
```

Six squarings and the population is empty. That is the whole theorem:
**you need `log₂ log n` squarings to drive `n · β` below 1**, because
squaring doubles the number of zeros after the decimal point, and you
need `log n` of them.

Compare the same ladder with one choice, where `β_(i+1) ≈ β_i · (1/i)`
— a merely geometric decay. Geometric decay needs `log n / log log n`
steps. Doubly exponential decay needs `log log n`.

> **Key idea.** One choice decays the load tail *geometrically*. Two
> choices decay it *doubly exponentially*. Every practical consequence in
> this document — the 2 % spread, the `m`-independence, the tail-latency
> collapse — is that one substitution.

### 4.3 Why nobody uses d = 3

The bound is `log log n / log d`. Going from `d = 2` to `d = 3` divides
by `log 3 / log 2 = 1.58`. Going from 2 to 4 halves it. Meanwhile the
cost is linear in `d`: probes, cache lines touched, latency.

| Fleet `n` | `log₂ log n` | `log₃ log n` | Gain |
|---|---|---|---|
| 100 | 2.20 | 1.39 | 0.8 levels |
| 10,000 | 3.20 | 2.02 | 1.2 levels |
| 1,000,000 | 3.79 | 2.39 | 1.4 levels |

You pay 50 % more probes to remove one unit of queue depth. The
measured table in §3.2 shows the same thing: `d = 2` gap 3.0, `d = 3`
gap 2.0, at `m = 100n`. **The first choice buys an exponent; every
choice after that buys a constant.** Two is the knee, and that is why
every shipped implementation defaults to two.

HAProxy's own documentation makes the same call from the other side: the
`draws` argument of `balance random` defaults to 2, and the manual notes
that 3 or 4 can help only when the server count is large and each server
sees a handful of requests per second — the regime where sampling noise,
not the algorithm, dominates.

### 4.4 Asymmetry beats more probes: always-go-left

Vöcking (*How asymmetry helps load balancing*, FOCS 1999 / JACM 50(4),
2003) found a better use for the same `d` probes. Split the bins into
`d` equal groups, sample one bin from each group, and **break ties to
the left** (lowest-numbered group) rather than at random.

```
  ┌─────────┬─────────┐   sample one bin from each half.
  │ group L │ group R │   on a tie, ALWAYS take the left.
  └─────────┴─────────┘

  max load  =  ln ln n / (d · ln φ_d)  +  Θ(1)
```

**Read it as:** breaking ties deterministically toward a fixed side
turns the recursion from "square each level" into a Fibonacci-flavoured
recursion that decays faster.

- `φ_d` (phi) — the "d-th generalised golden ratio"; for `d = 2`,
  `φ_2 = 1.618…`, the ordinary golden ratio
- `d · ln φ_d = 2 × 0.4812 = 0.962` for `d = 2`, versus `ln 2 = 0.693`
  for symmetric two-choice — a **28 % smaller** leading constant, for
  zero extra probes

Vöcking also proved this is optimal up to additive constants among all
sequential `d`-choice algorithms. Measured at `n = 10,000`,
`m = 100n`: symmetric `d = 2` gap 3.00, always-go-left gap 2.33. Small
in absolute terms, free in cost.

> **Where you have already met this.** Always-go-left is the load-balancing
> theorem behind **d-left hashing**, which is why d-left counting Bloom
> filters and cuckoo-filter bucket layouts are built the way they are —
> see [Bloom Filters and Variants](../Part-1-Probabilistic-and-Streaming/02-Bloom-Filters-and-Variants.md).
> Same theorem, different industry.

### 4.5 Weighted balls: does a heavy-tailed request mix break it?

Real requests do not cost the same. One query can cost 1000× another —
Google's SRE book uses exactly that figure for its own serving fleets.
Does the `log log n` guarantee survive?

Talwar and Wieder (*Balanced allocations: the weighted case*, STOC 2007)
answered: **yes, if the weight distribution has a finite fourth moment**
(more precisely, a condition on its moment generating function). Under
that condition the gap remains `Θ(log log n)` with high probability and
— again the load-bearing part — **independent of `m`**, even for
log-normal or power-law weights where the ball weights keep getting
larger as you throw more of them.

```
  weight distribution              gap behaviour
  ─────────────────────            ─────────────
  bounded (all costs ≤ C)          Θ(log log n)      safe
  log-normal, finite 4th moment    Θ(log log n)      safe
  power law with α ≤ 2 (infinite
  variance: one request can cost
  more than all the others)        unbounded         NOT safe
```

- `α` (alpha) — the tail index of a power law: smaller `α` means a
  heavier tail, and `α ≤ 2` means the variance does not exist

**The operational reading.** P2C is robust to a spiky request mix, but
not to a request mix where a single request can outweigh the entire rest
of the batch. If your workload has that shape — a tenant submitting a
100× batch job through the same endpoint as point reads — no
load-balancing algorithm saves you. Split the endpoint, or admit the
class-of-service problem and use two pools. That is a bin-packing /
scheduling problem, and it lives in
[Approximation Algorithms](09-Approximation-Algorithms.md).

---

## 5. From bins to queues: the supermarket model

Balls-into-bins has no departures — nothing ever drains. Real backends
finish requests. The queueing version, due to Vvedenskaya, Dobrushin and
Karpelevich (1996) and independently Mitzenmacher (PhD thesis, 1996;
IEEE TPDS 12(10), 2001), is the model that actually describes a load
balancer.

**The setup.** `n` servers, each an M/M/1 queue with service rate 1.
Arrivals are Poisson at rate `λn` (lambda — offered load per server,
`0 < λ < 1`). Each arriving job samples `d` servers and joins the
shortest queue among them.

```
   SUPERMARKET MODEL
   ═════════════════════════════════════════════

   arrivals (rate λn)
        │
        ▼
   ┌──────────┐  samples d queues, joins the shortest
   │ customer │───────┬────────────┐
   └──────────┘       │            │
                      ▼            ▼
                  ┌───────┐    ┌───────┐   ┌───────┐
                  │ ▓▓▓   │    │ ▓     │   │ ▓▓    │
                  └───┬───┘    └───┬───┘   └───┬───┘
                      ▼            ▼           ▼
                   rate 1       rate 1      rate 1
```

Let `s_i(t)` be the fraction of servers with **at least** `i` jobs. In
the `n → ∞` limit the system is described by one differential equation
per level:

```
  ds_i/dt  =  λ · ( s_(i−1)^d − s_i^d )  −  ( s_i − s_(i+1) )
```

**Read it as:** the fraction of servers with at least `i` jobs grows when
an arrival finds all `d` of its samples at level `i−1` or above but not
all at level `i` (first term), and shrinks when a server at exactly
level `i` completes a job (second term).

- `s_i` — fraction of servers with queue length ≥ i, so `s_0 = 1`
- `λ` — arrival rate per server
- `d` — number of queues sampled per arrival

Set the derivative to zero and the fixed point falls out:

```
             (d^i − 1)/(d − 1)
  s_i  =  λ
```

**Read it as:** the probability that a server has at least `i` jobs
waiting is `λ` raised to a power that itself grows like `d^i` — doubly
exponential decay in queue depth.

- for `d = 1` the exponent degenerates to `i`, giving the familiar
  `s_i = λ^i` of an M/M/1 queue: **geometric** decay
- for `d = 2` the exponent is `2^i − 1`: 1, 3, 7, 15, 31, …

**The numbers** (computed from the fixed point, `λ = 0.9`):

| Queue depth k | `d = 1`: λ^k | `d = 2`: λ^(2^k−1) | `d = 3` |
|---|---|---|---|
| 3 | 0.729 | 0.478 | 0.254 |
| 4 | 0.656 | 0.206 | 1.5e−2 |
| 5 | 0.590 | 0.038 | 2.9e−6 |
| 6 | 0.531 | 1.3e−3 | 2.2e−17 |
| 7 | 0.478 | 1.5e−6 | 9.7e−51 |

And the number your SLO cares about — **mean time in system**, in units
of one service time, by Little's law from the same fixed point:

| Offered load λ | `d = 1` | `d = 2` | `d = 3` |
|---|---|---|---|
| 0.50 | 2.00 | 1.27 | 1.13 |
| 0.80 | 5.00 | 1.95 | 1.58 |
| 0.90 | 9.98 | 2.61 | 2.03 |
| 0.95 | 19.08 | 3.38 | 2.53 |
| 0.99 | 45.28 | 5.43 | 3.86 |

**Read the last row.** At 99 % utilisation, random dispatch makes a
request wait 45 service times; two-choice dispatch makes it wait 5.4.
The `1/(1−λ)` blow-up that every capacity-planning spreadsheet is built
around **is an artefact of `d = 1`**. With `d = 2` the mean response
time grows like `log log (1/(1−λ))` instead — you can run a
two-choice fleet at a utilisation that would be suicidal under random
dispatch.

> **Java dev note.** The `d = 1` column is what you get from a
> `ThreadPoolExecutor` per shard with requests hashed to shards. The
> `d = 2` column is what you get from checking two shards' queue depths
> first. And the ideal — a *single* shared `LinkedBlockingQueue` drained
> by all workers — is better than both (it is M/M/n, mean wait far below
> the `d = 2` column). The whole reason P2C exists is that a single
> shared queue is unavailable once your workers are on different
> machines. **Do not use P2C inside one JVM where one queue would do.**

**The fine print, which section 7 will collect on.** This fixed point
assumes: `n → ∞`, exponential service times, Poisson arrivals, and — the
killer — that the sampled queue lengths are **true at the instant of the
decision**. Break the last one and the whole thing inverts.

---

## 6. Request routing: why "least of two random" beats both neighbours

P2C sits between two policies that each look better on paper. Knowing
*why* it beats each of them — for different reasons — is the interview
answer and the design-review answer.

```
   THE THREE REGIMES
   ═══════════════════════════════════════════════════

   ONE balancer, sees every request
   ┌────────────┐
   │  balancer  │──► counts are TRUE
   └────────────┘    least-connections is optimal-ish
                     P2C is a slightly worse approximation

   FIFTY balancers, each sees 1/50 of requests
   ┌────┐┌────┐┌────┐ ... ┌────┐
   │ LB ││ LB ││ LB │     │ LB │  each has a PARTIAL view
   └────┘└────┘└────┘     └────┘  least-connections HERDS
                                  P2C degrades gracefully

   FIFTY balancers + shared "global" load feed
   ┌────┐┌────┐┌────┐ ... ┌────┐
   │ LB ││ LB ││ LB │     │ LB │  all read the SAME stale
   └──┬─┘└──┬─┘└──┬─┘     └──┬─┘  numbers → SYNCHRONISED
      └─────┴─────┴──────────┘    herd, the worst of all
              ▲
        shared load table (age T)
```

### 6.1 Against pure random: the exponent, already derived

Sections 3–5. Random is `d = 1`; every result above is the comparison.

### 6.2 Against global least-connections: three separate failures

**Failure 1 — cost.** Least-connections is `argmin` over `n` backends:
`O(n)` per request. At `n = 10,000` backends and 100 k rps that is a
billion comparisons per second per balancer, plus the cache traffic of
reading 10,000 counters that other threads are mutating. P2C is `O(1)`
and touches two cache lines. Envoy exposes both — `selection_method:
N_CHOICES` (the default, `choice_count: 2`) versus `FULL_SCAN` — which
makes the trade a config line rather than a rewrite.

**Failure 2 — the herd.** Covered in depth in section 7. In one line:
`argmin` is a *deterministic* function of shared state, so every
balancer computes the same answer at the same time.

**Failure 3 — sinkholing.** A backend that fails fast has *low* load, so
`argmin` seeks it out. Google's SRE book documents exactly this: an
unhealthy backend returning errors immediately looks "available" to
least-loaded round robin and attracts a disproportionate share of
traffic. Their fix is worth stealing verbatim: **count recent errors as
if they were active requests**, so failure raises the score instead of
lowering it. Envoy's outlier detection and AWS ALB's Automatic Target
Weights (which re-evaluates anomalous targets on a five-second period,
as of the November 2023 launch) are the productised versions.

> **Key idea.** Least-connections is correct if and only if the count you
> read equals the count that exists. That is a single-writer invariant,
> and a fleet of load balancers violates it by construction.

### 6.3 The honest counter-example: when least-connections wins

HAProxy ran this experiment on their own stack and published it: round
robin, `leastconn`, `random`, and `random(2)` under three contention
levels, plus a centralised external balancer as the baseline.

| Setting | Result |
|---|---|
| No contention | all equal; plain `random` slightly worse |
| Moderate | `random(2)` peak conns ~30 % below RR |
| Moderate/high | `leastconn` ~4 % better than `random(2)` |
| Baseline | external LB ~3 % better than distributed `leastconn` |

Their conclusion, which contradicts the internet's: prefer `leastconn`
whenever you actually have it, and treat power-of-two as "a poor man's
least-connections" for when you do not. That is not an argument against
P2C — it is a precise statement of its domain. **P2C is a decentralised
approximation to least-connections. If your state is already central,
use the exact algorithm.**

The domain where P2C wins is enormous anyway, because it includes: many
proxy instances, client-side balancing in every service mesh sidecar,
gRPC/Finagle-style in-process balancers, and any balancer whose counter
updates are asynchronous.

### 6.4 The implementation detail that decides whether it works

Increment the in-flight counter **at dispatch**, not at completion.

```
  WRONG                          RIGHT
  ─────                          ─────
  pick(a, b) by inflight         pick(a, b) by inflight
  send(chosen)                   inflight[chosen]++     ◄── first
  ...                            send(chosen)
  on response:                   ...
      inflight[chosen]++         on response:
                                     inflight[chosen]--
```

With completion-time accounting, a backend that has received 500
requests but answered none still reads as idle, and a single balancer
herds onto it all by itself. With dispatch-time accounting, each
balancer's own view is self-consistent and its internal batch size drops
to 1 — which, as section 7 shows, is exactly the parameter that governs
whether the `log log n` guarantee survives.

> **Java dev note.** Use one `LongAdder` per backend, not `AtomicLong`:
> the counter is written on every dispatch from every request thread, so
> it is a contended-increment workload, which is precisely `LongAdder`'s
> case. And note the recursion — `LongAdder`'s internal `Cell` striping
> is *itself* balls-into-bins, indexed by a per-thread probe hash. Read
> path: `sum()` is `O(cells)`, so poll it, do not call it per request.
> Details in [Concurrency Internals](../../Language-Courses/Java/07-Concurrency-Internals-AQS-and-JUC.md).

---

## 7. Stale load information: the failure mode of naive least-loaded

This is the section to reread before your next design review.

### 7.1 The result that should be famous

Mitzenmacher, *How Useful Is Old Information?* (PODC 1997; IEEE TPDS
11(1), 2000) asked what happens when the load information used for the
decision is `T` seconds old. The answer:

```
  With information of age T:

    "join the globally shortest queue"  →  can be MUCH WORSE
                                            than pure random

    "shortest of two random queues"     →  still good over a
                                            wide range of T
```

The mechanism is **herd behaviour**: everyone reads the same snapshot,
everyone agrees on the same "best" server, and that server is buried
before the next snapshot arrives. Then the snapshot updates, the herd
stampedes to the next victim, and the system oscillates.

**Measured, from a discrete-event simulation** (100 servers, `λ = 0.9`,
exponential service with mean 1.0; mean sojourn time in service-time
units; code in section 12):

| Info age | Random | P2C | Global JSQ |
|---|---|---|---|
| 0 (fresh) | 10.25 | 2.63 | **1.12** |
| 0.1 | 9.32 | 2.69 | 1.50 |
| 0.5 | 9.60 | 2.75 | 2.76 |
| 2.0 | 9.60 | 3.15 | 5.87 |
| 10.0 | 9.22 | **4.92** | **22.40** |

Three things to take from this table.

1. **Sanity check.** The fresh-information column reproduces theory: 10.25
   ≈ `1/(1−λ)` for random, 2.63 versus the fluid-limit prediction of
   2.61 for P2C. The simulation is measuring what it claims to measure.
2. **The crossover.** At information age 0.5 service times, global JSQ
   has already lost its advantage over P2C. At age 10, it is **twice as
   bad as pure random** — the "smartest" policy is worse than the dumbest.
3. **P2C degrades gracefully.** From 2.63 to 4.92 across a 100× increase
   in staleness. It never becomes *harmful*.

> **Key idea.** Sophistication in a load balancer is only worth what its
> information is worth. Every increase in how strongly you optimise on
> load data multiplies your sensitivity to how stale that data is. P2C is
> popular not because it is the best policy but because it is the best
> *ratio of quality to information dependence*.

### 7.2 The modern formalisation: batches

The clean way to model staleness is **batching**: `b` balls are allocated
in parallel, all using the loads as they were at the start of the batch.
`b = 1` is fresh information; `b` large is stale information.

- Berenbrink, Czumaj, Englert, Friedetzky and Nagel (2012): for `b = n`,
  Two-Choice has gap `O(log n)` — not `log₂ log n`. **One batch of
  staleness costs you the entire exponential improvement**, dropping you
  back to a one-choice-like bound.
- Los and Sauerwald (SPAA 2022, *Simplified and Generalized*; SPAA 2023,
  *The Tower of Two Choices*): for `b ∈ [n, n³]` the gap is
  `Θ(b/n + log n)`, and the `(1+β)` process — use Two-Choice with
  probability `β`, pure random otherwise — achieves `O(√((b/n)·log n))`,
  which **matches a lower bound holding for any allocation process.**

**Read the last one as:** once your information is stale by more than
about `n` decisions, deliberately adding randomness beats sampling
harder — and no cleverer algorithm exists.

**Measured** (`n = 10,000` bins, `m = 100n` balls, gap = max − average;
`β = 1.0` is plain Two-Choice, `β = 0` is pure random):

| batch b/n | β = 1.0 | β = 0.5 | β = 0.3 | β = 0.0 |
|---|---|---|---|---|
| 0.1 | **3.0** | 8.0 | 14.0 | 41.2 |
| 1 | **5.8** | 10.0 | 15.8 | 43.8 |
| 3 | **9.0** | 11.0 | 15.6 | 43.0 |
| 10 | 20.0 | **15.6** | 17.8 | 37.4 |
| 30 | 23.0 | 24.0 | **23.4** | 45.6 |

The crossover is visible at `b ≈ 10n`: past that point, the mixed
process wins. This is the theory telling you something operational and
non-obvious:

> **When your load data is old, turn the load-awareness DOWN, not up.**

That is not a metaphor — it is a config change you can make today:

| Symptom | Knob | Direction |
|---|---|---|
| Herding on stale data | Envoy `active_request_bias` | toward 0 |
| Herding on stale data | HAProxy `balance random` | drop draws to 1 |
| Herding on new pods | Envoy/nginx slow start | ramp on |
| Cross-LB synchronisation | jitter the refresh period | add ±20 % |

### 7.3 Sizing the herd before it happens

You can compute the blast radius of a herd on the back of an envelope.

```
  herd_size  ≈  L · r · T

  L = number of balancer instances
  r = request rate per balancer to this service (rps)
  T = age of the load information (seconds)
```

**Read it as:** every balancer sends its full request rate at the
apparently-idle backend for as long as its information stays stale, so
the overload is the product of the three.

Worked example, an ordinary Kubernetes deployment:

```
  L = 50 sidecars        r = 200 rps each      T = 1 s refresh
  ⇒ herd_size ≈ 10,000 requests in one second

  the pod is sized for 200 rps.  It receives 50× that.
  Its p99 explodes → health check times out (3 s) → ejected
  → restarts empty → the herd re-forms.  Sawtooth forever.
```

```
   THE HERD, DRAWN
   ═══════════════════════════════════════════════════
   rps to
   new pod
     │      ╱▌         ╱▌         ╱▌
  10k┤     ╱ ▌        ╱ ▌        ╱ ▌   ◄ each spike is
     │    ╱  ▌       ╱  ▌       ╱  ▌     one refresh
     │   ╱   ▌      ╱   ▌      ╱   ▌     interval
   2k┤  ╱    ▌     ╱    ▌     ╱    ▌
     │ ╱     ▌    ╱     ▌    ╱     ▌
    0┤╱      ▙▄▄▄╱      ▙▄▄▄╱      ▙▄▄▄►  time
     └───────┬───────────┬───────────┬──
          ejected     ejected     ejected

   Period = the load-info refresh interval.
   That period IS the diagnosis.
```

**The diagnostic.** If per-backend RPS oscillates with a period equal to
your load-refresh or health-check interval, and the oscillations of
different backends are **anti-correlated**, you have a herd — not a
capacity problem, not a GC problem. Look for correlation across
balancers: if all balancers' choices move together, the state they share
is the bug.

This is one of the canonical routes into a **metastable failure** —
a system that stays broken after the trigger is removed, because the
retry and re-herd loop is self-sustaining. See
[Metastable Failures](../../Distributed-Systems-Theory/Part-4-Coordination-and-Practice/20-Metastable-Failures.md).

### 7.4 The four defences, in order of cost

1. **Shrink `b`.** Per-balancer local counters incremented at dispatch
   (§6.4) drive the effective batch size to 1 *within* a balancer. Free.
2. **Add noise.** `(1+β)`: use load data only a fraction of the time.
   One config line, and it is provably optimal in the stale regime.
3. **Cap the target.** Refuse to send a backend more than `c ×` its
   share, regardless of how attractive it looks — section 8.
4. **Invert the direction.** Let idle servers announce themselves
   instead of being discovered; then there is nothing to be stale —
   section 9.

---

## 8. Consistent hashing with bounded loads

Sometimes you cannot pick freely: the request has an affinity — a cache
key, a session, a video chunk, a tenant's shard. Consistent hashing
gives you affinity and near-minimal churn on scale-out, but its balance
is *exactly* the `d = 1` balls-into-bins result: `Θ(log n / log log n)`
overload, plus whatever skew the key popularity adds on top.

Mirrokni, Thorup and Zadimoghaddam (*Consistent Hashing with Bounded
Loads*, arXiv 1608.01350; SODA 2018) add one rule: a hard per-server
capacity, with forward walking on overflow.

```
  capacity  =  ⌈ c · m / n ⌉ ,      c = 1 + ε

  place(key):
      b ← ring_successor( hash(key) )
      while load(b) ≥ capacity:
          b ← ring_successor(b)
      return b
```

**Read it as:** hash as usual, but if the natural owner is already
carrying more than `c` times the fleet average, walk clockwise around the
ring until you find a server that is not.

- `m` — balls currently in the system (in-flight requests, or keys)
- `n` — servers; `m/n` is therefore the fleet average
- `c = 1 + ε` (epsilon) — the overload factor you are willing to tolerate

The paper's guarantees:

| Quantity | Bound |
|---|---|
| Max load | `⌈c·m/n⌉`, by construction — never violated |
| Extra movement, `ε ≤ 1` | factor `O(1/ε²)` over plain consistent hashing |
| Extra movement, `ε ≥ 1` | factor `1 + O(log c / c)` — negligible |
| `n` clients, `n` servers | max load 2 with `O(1)` expected moves/update |

**Read the movement rows as:** tightening balance is *quadratically*
expensive in churn. Halving your tolerated overload quadruples how many
keys move when a server joins or leaves — and every moved key is a cache
miss.

```
   THE TRADE, DRAWN
   ═══════════════════════════════════════════════════

   c = 1.05  ├████████████████████ movement cost
             ├███ cache hit rate
   c = 1.25  ├████ movement cost
             ├████████████████ cache hit rate
   c = 2.00  ├█ movement cost
             ├███████████████████ cache hit rate
   c = ∞     ├ (plain CH: zero extra movement)
             ├███████████████████ cache hit rate
              └── until one hot key melts one server
```

**The subtlety nobody mentions.** The capacity is computed from `m` and
`n` — *your view* of them. With 50 balancers each holding 1/50 of the
traffic, each computes its own `m`, so each enforces a cap 50× tighter
than the fleet-wide cap it thinks it is enforcing. Either compute the
cap from a fleet-wide estimate (`m_total ≈ m_local × L`), or accept and
document that your effective `c` is per-balancer.

The forward walk is **linear probing** wearing a different hat; its
clustering behaviour, and why that makes cache-line locality good and
worst-case walks bad, is in
[Hashing Theory](../Part-1-Probabilistic-and-Streaming/01-Hashing-Theory.md).

For the shipped configuration — HAProxy's `hash-balance-factor`, Envoy's
`hash_balance_factor` on ring-hash and Maglev, and Vimeo's deployment
numbers — see
[Networking 20](../../Networking/Part-4-Routing-and-Internet-Scale/20-Load-Balancing-L4-vs-L7.md);
there is no point repeating a config that is already written down two
folders away.

---

## 9. Modern schemes: invert the arrow

Every algorithm so far **pushes**: the dispatcher discovers state at
request time. The modern designs all do one of two things — move the
discovery **off the critical path**, or make the servers **pull**.

```
   PUSH (P2C)                    PULL (JIQ / work stealing)
   ══════════                    ═════════════════════════

   request arrives               server goes idle
       │                              │
       ▼                              ▼
   sample 2 servers              server reports "I am idle"
       │  ← costs latency             │  ← costs nothing at
       ▼    on every request          ▼    request time
   compare, dispatch             dispatcher pops an idle
                                 server from a local list

   information is fetched        information is pushed when
   when it is needed and         it CHANGES, so it is never
   is already slightly stale     stale in the direction that
                                 matters (idle → busy is safe)
```

### 9.1 Join-Idle-Queue

Lu, Xie, Kliot, Geller, Larus and Greenberg (*Join-Idle-Queue*,
Performance Evaluation 68(11), 2011, pp. 1056–1071; best-paper award at
the same conference) invert the arrow completely.

```
  server side:   when a server becomes idle, it appends its
                 id to the I-queue of ONE dispatcher, chosen
                 at random (or by two-choice among dispatchers)

  dispatcher:    on arrival, pop an id from the local I-queue
                 and send there.  If the I-queue is empty,
                 send to a random server.
```

Two properties make this strong:

- **Zero probe cost at arrival.** The dispatcher does no remote work on
  the request path. Compare P2C, which spends two load reads (in-process,
  cheap) or two probes (remote, not cheap) per request.
- **The staleness that remains is safe.** A stale "idle" report can only
  mean the server got work in the meantime; a stale "busy" report — the
  dangerous direction, the one that causes herds — never occurs, because
  servers announce only idleness and each announcement is consumed once.

The paper reports roughly a **30-fold reduction in queueing overhead
versus power-of-two at medium-to-high load** in the large-system limit.

**Where it stops working.** JIQ's advantage comes from there being idle
servers to report. As `λ → 1` the I-queues empty and JIQ degrades to
pure random dispatch — exactly the regime where you needed help most.
Practical systems therefore run JIQ with a P2C fallback rather than a
random fallback, or use a threshold variant (report when queue length is
below `k`, not only when zero).

### 9.2 Sparrow: batch sampling and late binding

Ousterhout, Wendell, Zaharia and Stoica (*Sparrow*, SOSP 2013) attack
the same staleness from the other end. Two ideas:

- **Batch sampling.** For a job of `m` tasks, probe `d·m` workers
  (default `d = 2`) *once* and place the `m` tasks on the `m` least
  loaded. Sampling per-job rather than per-task is strictly better than
  `m` independent two-choice draws, because the samples are pooled.
- **Late binding.** Do not send the task with the probe. Enqueue a
  *reservation*; when a worker reaches the reservation, it asks the
  scheduler for the actual task. The scheduling decision is made at the
  instant of service, so **the information age is zero by construction.**

Late binding is the single most transferable idea here. Any time you can
defer the commitment until the resource is genuinely free, you have
deleted the staleness variable from the problem rather than tuning it.

### 9.3 Prequal: don't balance load, balance latency

Wydrowski, Kleinberg et al. (*Load is not what you should balance:
Introducing Prequal*, NSDI 2024, Google) is the current state of the
art in a large deployment. It had been running on **YouTube for more
than two years** as of the paper.

```
  Prequal, as published:

  probes            asynchronous, REUSABLE; a pool of at most
                    16 probe results per client, refreshed at
                    ~1 probe per request (so d is amortised,
                    not paid per request)

  signals           RIF  = requests in flight at the backend
                    lat  = recent latency (median) at the
                           backend, reported with the probe

  selection         classify each pooled replica hot/cold by
                    whether its RIF exceeds the Q_RIF quantile
                    of the observed RIF distribution
                    (default 0.75; good range 0.6–0.9)

                    if ALL are hot  → pick lowest RIF
                    otherwise       → pick the COLDEST-latency
                                      replica among the cold
```

**Read the selection rule as:** while nothing is congested, latency is
the better discriminator (it captures machine speed, antagonist
neighbours, cache warmth, distance). Once everything is congested,
latency is a lagging indicator and queue depth is the truth.

The paper's headline is deliberately contrarian and worth arguing with:
**do not balance CPU load.** CPU utilisation is a poor proxy for the
thing you care about — it is noisy at short timescales, it lags, and a
server can be at 60 % CPU and 400 ms deep because of memory pressure or
a lock. Prequal reports that the switch dramatically decreased tail
latency, error rates and resource usage, and allowed higher utilisation
on YouTube and other Google systems.

Note also the *engineering* move that makes it affordable: **probes are
asynchronous, pooled and reused.** That converts "sample `d` servers per
request" from a latency cost into a background cost, which is the same
trick JIQ plays and the reason both scale to large fanouts.

### 9.4 gRPC's weighted round robin: the client-side ORCA loop

For completeness, the scheme most likely to appear in a Java service you
own. gRFC A58 (`weighted_round_robin`) plus gRFC A51 (ORCA custom
backend metrics) makes backends report their own utilisation and clients
compute weights:

```
  weight = qps / ( utilization
                   + (eps / qps) · error_utilization_penalty )
```

**Read it as:** a backend's weight is how many queries per second it is
sustaining per unit of utilisation — its measured efficiency — with
errors charged as if they were utilisation.

- `qps` — queries per second the client observed to that backend
- `utilization` — `application_utilization` if the backend reports it,
  else `cpu_utilization`
- `eps` — errors per second; `error_utilization_penalty` defaults to 1.0

Defaults worth knowing (as of gRFC A58): out-of-band reporting period 10
seconds, **blackout period 10 seconds** (a new backend's weight is not
trusted until it has been observed that long — an anti-herd measure),
weight expiration 3 minutes, weight update period 1 second. Picks are
generated by an **earliest-deadline-first scheduler** rather than a
counter, which smooths the emission order the way nginx's smooth
weighted round robin does.

Notice what the blackout period is: an admission that a fresh backend's
reported load is a lie, and that the fix is to *ignore data* for a while.
Same lesson as §7.2.

### 9.5 The scheme comparison

| Scheme | Arrow | Probe cost | Dies when |
|---|---|---|---|
| Random | push | none | always mediocre |
| Global least-conn | push | `O(n)` + state | info is stale |
| P2C | push | 2 reads/request | info is very stale |
| CH + bounded load | push | `O(1)` amortised | `m`,`n` view differs |
| JIQ | pull | none at arrival | no idle servers |
| Sparrow late-binding | pull | `d·m` probes/job | probe RTT ≫ task |
| Prequal | pooled push | ~1 async probe | needs backend agent |
| Work stealing | pull | random victim scan | tasks are pinned |

---

## 10. Weighted and heterogeneous fleets

Everything so far assumed identical servers. Production never is:

```
  WHY YOUR "IDENTICAL" PODS ARE NOT
  ═══════════════════════════════════════════════════
  ├─ mixed instance types after a capacity event
  ├─ CPU generation skew in one node pool
  ├─ noisy neighbours (Google measured up to 20 %
  │   performance difference from antagonist processes)
  ├─ query cost spread — up to 1000× between the
  │   cheapest and most expensive request
  └─ a JIT-cold JVM for the first 30–60 s after deploy
```

### 10.1 Three ways to make P2C weight-aware, one of them right

| Approach | Rule | Verdict |
|---|---|---|
| A | sample 2 by weight, compare raw load | biased twice |
| B | sample 2 uniformly, compare `load/weight` | correct |
| C | sample 2 by weight, compare `load/weight` | best |

**Why A is wrong.** Weighted sampling already sends more traffic to the
big server; comparing raw loads then penalises it for having accepted
that traffic. The two mechanisms fight, and the fixed point sits
somewhere neither of you designed.

**B is the minimal correct fix**: define the score as normalised
occupancy and compare that.

```
  score(s)  =  inflight(s) / weight(s)
  choose    =  argmin over the 2 samples of score(s)
```

**Read it as:** compare how full each candidate is *relative to its own
capacity*, not how many requests it holds.

Envoy's least-request implements the equivalent as a dynamic weight when
host weights differ:

```
  weight_i  =  lb_weight_i / (active_requests_i + 1)^bias
```

**Read it as:** a host's chance of being picked is its configured weight
divided by how busy it is, with `bias` deciding how hard busyness is
punished.

- `lb_weight_i` — the static weight you configured for host `i`
- `active_requests_i` — outstanding requests the balancer has sent it
- `bias` — `active_request_bias`; 0 ignores load, 1.0 is the default

Set `active_request_bias` to 0 and the balancer ignores load entirely,
degenerating to pure weighted random — which, per §7.2, is exactly the
right move when your load data is stale.

**Sampling two distinct servers by weight in O(1).** If you go with C,
you need weighted sampling *without replacement*. Two production-grade
options:

- **Walker's alias method** — `O(n)` build, `O(1)` draw. Rebuild on
  membership change. Ideal when weights change slowly.
- **Efraimidis–Spirakis A-Res** — give each candidate the key
  `u^(1/w)` for `u` uniform in (0,1), take the top 2 keys. `O(n)` per
  draw naively, but with a heap over a subset it is cheap and it
  handles continuously changing weights with no rebuild.

```
  key(s)  =  u_s ^ (1 / w_s) ,     u_s ~ Uniform(0,1)
  pick the two servers with the largest keys
```

**Read it as:** each server draws a random number and stretches it
toward 1 in proportion to its weight; taking the largest keys is exactly
weighted sampling without replacement.

### 10.2 The Java-specific failure: the cold JVM

> **Java dev note.** This is the heterogeneity that will actually page
> you. A freshly started Spring Boot pod runs interpreted, then C1, then
> C2; class loading, CDS mapping and the first pass through every hot
> path make its first 30–60 seconds several times slower than steady
> state. Least-connections and least-latency **actively seek this pod
> out** — it has no connections, so it looks idle. Then it accumulates
> queue, tips over, and gets ejected by a health check. Three fixes,
> in increasing order of effort: (1) turn on slow start at the balancer
> — Envoy `slow_start_config`, nginx `slow_start` — so the pod's weight
> ramps over a window longer than its warmup; (2) make the readiness
> probe fail until warmup completes, not until the port opens; (3) cut
> the warmup itself with the AOT cache from Project Leyden (JEP 483 in
> JDK 24, extended in JDK 25) or with CRaC checkpoints. As of September
> 2026 JDK 26 is the current GA release and JDK 27 is scheduled for 15
> September 2026, so the AOT path is available on any modern base image.

### 10.3 Subsetting: you cannot P2C over ten thousand backends

With `C` clients and `N` backends, a client that balances over all `N`
holds `N` connections and `N` health-check streams. At `C = N = 10,000`
that is 100 million connections. Every large fleet therefore subsets:
each client balances over `k` backends.

Google's SRE book gives the **deterministic subsetting** algorithm and
the operating range:

```
  subset_count = C / k
  round        = client_id / subset_count
  seed the RNG with `round`, shuffle the backend list
  subset_id    = client_id mod subset_count
  take the subset_id-th block of k backends
```

**Read it as:** all clients in a round agree on the same shuffled
backend list, then carve it into disjoint blocks — so within a round,
every backend serves exactly one client, and load differs by at most 1.

Reported operating range: **subset sizes of 20 to 100 backends**, larger
when clients outnumber backends heavily or when clients burst.

**Subsetting interacts with P2C in a way people get wrong.** With subset
size `k`, the balancer's effective fleet is `k`, not `N`, so the
guarantee is `log₂ log k` — good. But the *tail across clients* now
depends on how evenly the subsets themselves are drawn, which is another
balls-into-bins problem one level up. Random subsetting gives a
`log k / log log k` imbalance in how many clients each backend serves;
deterministic subsetting gives at most 1. **Subset deterministically,
then P2C inside the subset.** And do not go below `k ≈ 20`: at `k = 2`,
P2C degenerates into round robin.

---

## 11. Work stealing: the same theorem, one process wide

Work stealing is P2C with the arrow reversed and the fleet shrunk to a
thread pool. An idle worker picks a **random victim** and takes work
from it. That is the only load-balancing decision in the system, and it
is a sampling decision.

```
   WORK STEALING
   ═══════════════════════════════════════════════════
   worker 1        worker 2        worker 3 (idle)
   ┌────────┐      ┌────────┐      ┌────────┐
   │ ██████ │      │ ██     │      │        │
   │  deque │      │  deque │      │  deque │
   └────────┘      └────────┘      └────────┘
    ▲      ▲                            │
    │      └──── steal from THIS end ───┘
    │            (FIFO: oldest task,
   push/pop       biggest subtree)
   own end
   (LIFO: hot in cache)
```

**Why two ends.** The owner works LIFO because the task it just created
is hot in L1 and its data is in registers. The thief takes FIFO because
in a divide-and-conquer tree the *oldest* pending task is the *largest*
remaining subtree — one steal buys a lot of work, so steals are rare.

### 11.1 The guarantee

Blumofe and Leiserson (*Scheduling multithreaded computations by work
stealing*, JACM 46(5), 1999, pp. 720–748) proved the bound that makes
this more than a heuristic. For a fully-strict computation:

```
  E[ T_P ]   ≤   T_1 / P   +   O( T_∞ )

  E[ steal attempts ]  =  O( P · T_∞ )

  S_P  ≤  S_1 · P
```

**Read it as:** the expected running time on `P` processors is the ideal
parallel time plus a term proportional to the critical path — so work
stealing is within a constant factor of optimal, the number of steals is
small, and the memory blowup is at most linear in `P`.

- `T_1` — total work (running time on one processor)
- `T_P` — running time on `P` processors
- `T_∞` — the **span** or critical path: the running time with infinite
  processors, i.e. the longest chain of dependent tasks
- `S_1` — stack space used by the serial execution

**Why random victims are the right choice** — the potential-function
argument in one paragraph: at any moment, the task at the head of the
critical path sits in exactly one worker's deque. A steal attempt picks
that worker with probability `1/P`. So `Θ(P)` steal attempts advance the
critical path by one node in expectation, giving `O(P · T_∞ )` total
steal attempts. No global state is consulted; **randomness is doing the
job that a scheduler queue would otherwise do, and it is doing it with
zero coordination.** That is the same trade as P2C: give up the exact
argmin, and in exchange delete all the shared state.

### 11.2 What ships

> **Java dev note.** `ForkJoinPool` is this algorithm: one deque per
> worker, LIFO at the owner's end, FIFO at the thief's, victims chosen
> by a `ThreadLocalRandom` probe over a power-of-two-sized queue array
> (the array is padded with empty slots purely so the index can be
> `probe & (len − 1)`). Virtual threads run on a *different* FJP in
> FIFO mode. Two currency notes as of September 2026: JDK 25 made
> `ForkJoinPool` implement `ScheduledExecutorService` — which quietly
> changed Spring's `TaskScheduler` autowiring for people migrating —
> and Doug Lea's JDK-8336707 reworked the stealing path to cut
> contention that grew with worker count. Full mechanics in
> [Concurrency Internals](../../Language-Courses/Java/07-Concurrency-Internals-AQS-and-JUC.md)
> and
> [Virtual Threads](../../Language-Courses/Java/08-Virtual-Threads-and-Structured-Concurrency.md).

Beyond the JVM, the same design: Tokio's multi-threaded runtime picks a
random victim worker (randomised precisely so thieves do not herd on one
queue) and keeps a LIFO slot for the most recently woken task, disabled
after three consecutive uses so that one hot chain cannot starve the
rest; Go's scheduler steals from randomly ordered victims with a
`runnext` slot playing the same role. Cross-suite:
[Green Threads, Goroutines, Tokio and Virtual Threads](../../System-Design/Advanced-Computer-Science-Frontiers/04-Green-Threads-Goroutines-Tokio-and-Virtual-Threads.md).

### 11.3 When stealing fails

| Failure | Cause | Fix |
|---|---|---|
| Thief herding | victims not randomised | random victim order |
| No parallelism found | `T_∞` too large | expose more forks |
| Workers blocked | pinned/blocking tasks | `ManagedBlocker`, own pool |
| Cache thrash | steals too frequent | bigger leaf granularity |

The deepest one is the third. The Blumofe–Leiserson bound assumes a
worker that has no work *can* steal. A worker blocked inside a
`synchronized` block or a native call is not idle and not working: it is
a bin that has been removed from the sampling pool without telling
anyone. That is the same class of bug as a backend that is up but not
serving — and it has the same fix: make the unavailability visible to
whoever is doing the sampling.

---

## 12. Worked micro-example, and code you can run

### 12.1 Ten balls, ten bins, by hand

One fixed random sequence, replayed under both policies. `d = 1` uses
only the first sample; `d = 2` uses both and takes the emptier bin (ties
go to the first sample).

| Ball | Sample A | Sample B | `d=1` lands | `d=2` lands |
|---|---|---|---|---|
| 1 | 3 | 7 | 3 | 3 |
| 2 | 1 | 3 | 1 | 1 |
| 3 | 4 | 4 | 4 | 4 |
| 4 | 10 | 8 | 10 | 10 |
| 5 | 10 | 10 | 10 | 10 |
| 6 | 1 | 2 | 1 | **2** |
| 7 | 9 | 1 | 9 | 9 |
| 8 | 2 | 2 | 2 | 2 |
| 9 | 10 | 4 | 10 | **4** |
| 10 | 3 | 2 | 3 | **3** |

```
   FINAL LOADS
   ═══════════════════════════════════════════════════
   bin:    1  2  3  4  5  6  7  8  9 10

   d = 1:  2  1  2  1  .  .  .  .  1  3   max = 3
                                       ▲
                             three balls stacked here

   d = 2:  1  2  2  2  .  .  .  .  1  2   max = 2
                                       ▲
                        ball 9 was diverted away from
                        bin 10 because bin 4 was emptier
```

Only **two** of the ten balls moved (6 and 9), and the max load dropped
from 3 to 2. That is the mechanism at its smallest: two choices does not
touch the common case, it only deflects the balls that would have
deepened an already-deep bin.

Note honestly what did **not** improve: bins 5–8 are empty under both
policies, because with 20 samples over 10 bins some bins are never
sampled at all. **Two choices does not fill empty bins; it prevents deep
ones.** The empty bins are the `d = 1` variance you cannot remove
without coordination — and they are exactly why "least connections with
a global view" still wins when you can afford it (§6.3).

### 12.2 The simulation behind the tables in §7.1

Every number in this document came from code of this shape. Run it and
watch global-JSQ cross from best to worst as staleness grows.

```python
import numpy as np
rng = np.random.default_rng(5)

def sim(n=100, lam=0.9, policy="p2c", stale=0.0,
        horizon=4000.0, dt=0.02):
    q = np.zeros(n, dtype=np.int64)
    snap = q.copy(); nxt = 0.0
    t = 0.0; area = 0.0
    while t < horizon:
        if t >= nxt:                      # refresh the view
            snap = q.copy()
            nxt = t + (stale if stale > 0 else dt)
        k = rng.poisson(lam * n * dt)     # arrivals this tick
        if k:
            if policy == "random":
                tgt = rng.integers(0, n, k)
            elif policy == "p2c":
                ch = rng.integers(0, n, (k, 2))
                j = np.argmin(snap[ch], axis=1)
                tgt = ch[np.arange(k), j]
            else:                          # global JSQ
                cand = np.flatnonzero(snap == snap.min())
                tgt = cand[rng.integers(0, len(cand), k)]
            np.add.at(q, tgt, 1)
        busy = q > 0                       # service completions
        q[busy & (rng.random(n) < dt)] -= 1
        if stale == 0:
            snap = q
        area += q.sum() * dt; t += dt
    return area / horizon / (lam * n)      # mean sojourn time
```

Two things to try after you run it as written: set `lam = 0.99` and
watch the P2C column stay flat while random explodes; then set
`policy="jsq"` with `stale=10.0` and confirm it is worse than random.

### 12.3 P2C in twenty lines of Java

```java
public final class P2CBalancer<T> {
    private final List<T> hosts;
    private final Map<T, LongAdder> inflight;

    public T pick() {
        int n = hosts.size();
        if (n == 1) return hosts.get(0);
        ThreadLocalRandom r = ThreadLocalRandom.current();
        int i = r.nextInt(n);
        int j = r.nextInt(n - 1);
        if (j >= i) j++;                 // distinct, no retry loop
        T a = hosts.get(i), b = hosts.get(j);
        return load(a) <= load(b) ? a : b;
    }

    private long load(T h) {
        return inflight.get(h).sum();
    }

    public void dispatch(T h, Runnable send) {
        inflight.get(h).increment();     // BEFORE the send (§6.4)
        try { send.run(); }
        finally { inflight.get(h).decrement(); }
    }
}
```

Three details that matter more than the algorithm:

- `j = r.nextInt(n - 1); if (j >= i) j++;` — sampling two *distinct*
  hosts without a rejection loop. The naive `while (j == i) j = ...`
  version is a live-lock waiting for a small `n`.
- `ThreadLocalRandom`, never a shared `Random`: a shared `Random` is a
  CAS on one 48-bit seed and collapses under thread count. This is
  measured in [Randomized Algorithms](08-Randomized-Algorithms.md).
- The `finally` decrement. A leaked increment is a host that slowly
  becomes invisible to the balancer — a silent capacity loss that shows
  up weeks later as an unexplained imbalance.

> **Java dev note.** Spring Cloud LoadBalancer ships `RoundRobinLoadBalancer`
> (the default) and `RandomLoadBalancer` for its `ReactiveLoadBalancer`
> abstraction — no P2C. Implementing `ReactorServiceInstanceLoadBalancer`
> with the class above, backed by a `ServiceInstanceListSupplier`, is
> about an hour of work and is the highest-return hour available in a
> client-side-balanced Spring stack. If you are on gRPC instead, prefer
> the shipped `weighted_round_robin` policy (§9.4) over writing your own.

---

## 13. In the real world (verified September 2026)

| Stack | Version | What it gives you |
|---|---|---|
| nginx | 1.30.0 stable (Apr 2026) | `random two least_conn` |
| HAProxy | 3.4 LTS (Jun 2026) | `balance random(2)`, hash factor |
| Envoy | 1.39.0 (Jul 2026) | `LEAST_REQUEST`, `N_CHOICES` |
| Istio | default since 1.14 | `LEAST_REQUEST` mesh-wide |
| Linkerd 2 | current | P2C + peak-EWMA, no config |

| Stack | Mechanism | Notes |
|---|---|---|
| Finagle | P2C + peak EWMA | the original of this design |
| gRPC | `weighted_round_robin` | gRFC A58 + ORCA (A51) |
| AWS ALB | `least_outstanding_requests` | since Nov 2019 |
| AWS ALB | `weighted_random` + ATW | anomaly check every 5 s |
| YouTube | Prequal | NSDI '24; 2+ yrs in prod |
| JVM | `ForkJoinPool` | work stealing, JDK 25 rework |

**The one-line summary of the industry's position:** the default
everywhere has moved from round robin to *some* two-choice variant, and
the interesting disagreements are now about **what to compare** — open
connections (nginx, HAProxy, ALB), active requests (Envoy, Istio),
smoothed latency (Finagle, Linkerd), reported utilisation (gRPC WRR),
or latency-under-a-RIF-cap (Prequal).

### Why not the alternatives

| Alternative | Why it loses |
|---|---|
| Round robin | ignores cost skew; up to 2× CPU spread |
| Static weighted RR | weights are stale the day after you set them |
| Global least-conn | herds across balancers; `O(n)`; sinkholes |
| `FULL_SCAN` / `d = n` | it *is* JSQ, so it herds; costs `O(n)` |
| Pure consistent hash | hot keys melt one server |
| `d = 3, 4, …` | linear cost, constant-factor return |
| DNS round robin | caching makes the "balance" fictional |

The honest ordering: **one balancer with true state → least-connections.
Many balancers, or asynchronous state → P2C. Affinity required → CH with
bounded loads. Backends you control and can instrument → JIQ, WRR or
Prequal-style probing.**

---

## 14. Field guide: five failures and how to prove each one

```
   THE ONE METRIC TO EXPORT
   ═══════════════════════════════════════════════════
                max_over_backends( inflight )
   imbalance = ───────────────────────────────
                mean_over_backends( inflight )

   healthy P2C fleet   : 1.02 – 1.20
   round-robin fleet   : 1.5 – 2.0   (Google's "2× spread")
   herding fleet       : spikes to 5 – 50, periodically
   sinkholing fleet    : ~1.0 and lying to you
```

**Read it as:** the ratio of the busiest backend's load to the average
is the load balancer's actual SLI. Track it as a gauge; it is one PromQL
line and it makes four of the five failures below self-evident.

```
  max(envoy_cluster_upstream_rq_active) by (cluster)
  /
  avg(envoy_cluster_upstream_rq_active) by (cluster)
```

| # | Failure | Signature | Fix |
|---|---|---|---|
| 1 | Herd | imbalance sawtooth at refresh period | §7.4 |
| 2 | Sinkhole | one backend, high rps, low latency, 5xx | count errors as load |
| 3 | Cold-start kill | new pods die minutes after deploy | slow start |
| 4 | Oscillation | EWMA choice flips at ~2τ | raise τ (tau) |
| 5 | Connection pin | imbalance high, HTTP/2 in use | per-request LB |

Row 4's `τ` (tau) is the EWMA decay time constant of a latency-scored
balancer — Finagle's and Linkerd's default is about 10 seconds. Too
small and the balancer rings; too large and it stops adapting.

**Recipe 1 — prove a herd.** Plot per-backend rps at 1 s resolution and
autocorrelate. A peak at exactly your load-refresh or health-check
interval, with different backends **anti-correlated**, is a herd and
nothing else. Confirm by checking whether independent balancers made the
same choice at the same time: if the choices of two randomly picked
balancer pods correlate above ~0.7, they are reading shared stale state.

**Recipe 2 — prove a sinkhole.** Sort backends by rps descending and
join with p50 latency and error rate. A backend at the top of the rps
list with the *lowest* latency and a nonzero 5xx rate is failing fast
and being rewarded for it. Fix by adding recent errors to the load
score, or by enabling outlier detection with consecutive-5xx ejection.

**Recipe 3 — prove connection pinning.** If you balance HTTP/2 or gRPC
at L4, one TCP connection carries every request from a client, so your
"balancer" balanced connections once and never again. Check the ratio of
distinct backends seen per client per minute; if it is 1, you have a
naming problem, not an algorithm problem. Details in
[Networking 20](../../Networking/Part-4-Routing-and-Internet-Scale/20-Load-Balancing-L4-vs-L7.md).

**The interaction to keep in mind: retries.** A retry after a timeout is
a second ball for the same request, and under P2C it lands on a fresh
pair of samples — which is exactly right, and one of the underrated
reasons P2C composes well with retries. But retries also *raise λ*
precisely when the fleet is least able to absorb it. Retry budgets and
deadline propagation are the required companion controls; they live in
[Tail Latency, Timeouts and Retries](../../Networking/Part-7-Practice/28-Tail-Latency-Timeouts-and-Retries.md).

**The interaction people miss: autoscaling.** P2C makes per-backend load
uniform, which means average CPU becomes an *accurate* scaling signal —
under round robin it was an underestimate of the hot backend. Expect
your HPA to behave differently after switching, usually by scaling later
and to a smaller replica count. That is correct, not a regression, but
it will look like one on a dashboard for a week.

---

## 15. Summary: what you should now be able to explain

- [ ] Why `n` balls into `n` bins gives max load `ln n / ln ln n`, from
      the union bound `n·(e/k)^k` and the `k·ln k = ln n` step (§3.1)
- [ ] Why the one-choice gap **grows** like `√((m/n)·ln n)` while the
      two-choice gap does not grow at all with `m` (§3.2, §4.5)
- [ ] The layered-induction ladder `β_(i+1) ≤ β_i^d`, and why doubly
      exponential decay needs exactly `log₂ log n` levels (§4.2)
- [ ] Why `d = 3` is not worth it: the first choice buys an exponent,
      later ones buy a constant `1/log d` (§4.3)
- [ ] Vöcking's always-go-left constant `ln ln n / (d·ln φ_d)`, and that
      it is the theorem behind d-left hashing (§4.4)
- [ ] The supermarket fixed point `s_i = λ^((d^i−1)/(d−1))`, and that
      mean sojourn at `λ = 0.99` falls from 45 to 5.4 service times (§5)
- [ ] Why least-connections is right for one balancer and wrong for
      fifty — and HAProxy's measured 4 % the other way (§6.3)
- [ ] Why in-flight counters must be incremented at **dispatch** (§6.4)
- [ ] Mitzenmacher's inversion: with stale data, global JSQ is worse
      than random, and P2C is not (§7.1, measured 22.4 vs 9.2)
- [ ] The batched bound `Θ(b/n + log n)` and the counter-intuitive
      operational rule: stale data ⇒ turn load-awareness **down** (§7.2)
- [ ] The herd envelope `L·r·T`, and the sawtooth it draws (§7.3)
- [ ] CHWBL's `⌈c·m/n⌉` cap and its `O(1/ε²)` movement price (§8)
- [ ] Why JIQ has zero probe cost and why it dies as `λ → 1` (§9.1)
- [ ] Late binding as the way to make information age **zero** (§9.2)
- [ ] Prequal's hot/cold rule and why latency beats CPU as a signal (§9.3)
- [ ] The correct weighted comparison `inflight/weight`, and why
      weighting the sample *and* the comparison double-counts (§10.1)
- [ ] Why a cold JVM is the backend that least-connections hunts, and
      the three fixes (§10.2)
- [ ] Deterministic subsetting, `k` in 20–100, and why `k = 2` is round
      robin (§10.3)
- [ ] `E[T_P] ≤ T_1/P + O(T_∞)` and why random victim selection is the
      dual of power-of-two choices (§11.1)
- [ ] The imbalance SLI `max/mean`, and its four diagnostic signatures
      (§14)

**Next:** [12 · Online Algorithms and Cache Replacement](12-Online-Algorithms-and-Cache-Replacement.md)
— this doc could not see the *future* but could see all the servers;
that one can see the whole past but not the next request, and prices
that ignorance with a competitive ratio.

**Sideways:**
[Networking 20](../../Networking/Part-4-Routing-and-Internet-Scale/20-Load-Balancing-L4-vs-L7.md)
for the systems view and the proxy configs;
[Randomized Algorithms](08-Randomized-Algorithms.md) for the toolkit
this doc spent;
[Concurrency Internals](../../Language-Courses/Java/07-Concurrency-Internals-AQS-and-JUC.md)
for `ForkJoinPool` mechanics;
[Metastable Failures](../../Distributed-Systems-Theory/Part-4-Coordination-and-Practice/20-Metastable-Failures.md)
for what a herd becomes if you let it run.

---

### References worth keeping

| Work | Year | What it gives you |
|---|---|---|
| Azar, Broder, Karlin, Upfal, *Balanced Allocations* | 1994/99 | `log log n / log d` |
| Vöcking, *How asymmetry helps load balancing* (JACM) | 2003 | always-go-left, optimality |
| Berenbrink, Czumaj, Steger, Vöcking (SICOMP 35(6)) | 2000/06 | heavily loaded: gap ⊥ `m` |
| Talwar, Wieder, *Balanced allocations: weighted* | 2007 | weighted balls, 4th moment |
| Mitzenmacher, PhD thesis / IEEE TPDS 12(10) | 1996/01 | the supermarket model |
| Mitzenmacher, *How Useful Is Old Information?* | 1997/00 | staleness inverts JSQ |
| Mitzenmacher, Richa, Sitaraman, survey | 2001 | the readable overview |
| Berenbrink, Czumaj, Englert, Friedetzky, Nagel | 2012 | batches: `b = n` ⇒ `O(log n)` |
| Los, Sauerwald (SPAA 2022 / SPAA 2023) | 2022/23 | `Θ(b/n + log n)`, `(1+β)` optimal |
| Mirrokni, Thorup, Zadimoghaddam (SODA) | 2018 | consistent hashing, bounded loads |
| Lu, Xie, Kliot, Geller, Larus, Greenberg (PEVA) | 2011 | Join-Idle-Queue |
| Ousterhout, Wendell, Zaharia, Stoica (SOSP) | 2013 | Sparrow: batch + late binding |
| Wydrowski, Kleinberg et al. (NSDI) | 2024 | Prequal, on YouTube |
| Blumofe, Leiserson (JACM 46(5)) | 1999 | work stealing bound |
| Arora, Blumofe, Plaxton (SPAA) | 1998 | the non-blocking steal deque |
| Google SRE book, ch. 20 | 2016 | subsetting, the 2× RR spread |
| gRFC A58 + A51 | current | client-side WRR with ORCA |
