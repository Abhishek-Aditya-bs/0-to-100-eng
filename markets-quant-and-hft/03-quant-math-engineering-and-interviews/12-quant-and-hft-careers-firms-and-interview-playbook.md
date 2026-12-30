← [11. Low-Latency System Design & Trading Architecture](11-low-latency-system-design-and-trading-architecture.md) · [Index](../README.md)

# 12. Quant & HFT Firms, Careers & Interview Playbook

Landing a high-leverage seat in quantitative finance requires decoding firm business models, pricing non-compete garden leave accurately, surviving specialized assessments, and proving systems depth with benchmarked artifacts.

**Reading time:** ~14 min

## 1. The Mental Model: Role Taxonomy & P&L Proximity

The word "quant" is dangerously overloaded. A single firm careers page typically runs five completely distinct hiring funnels, while sell-side job boards routinely stamp "Quant Analytics" onto Business Intelligence (BI) reporting roles built around Structured Query Language (SQL), Tableau, and operations reconciliation. Always evaluate a seat by its **reporting line** (front-office trading desk versus IT, operations, or control) and **tech stack**, never by its title.

Every seat sits along two axes: **Math versus Engineering** and **Profit and Loss (P&L) Proximity**. The closer your code or decisions sit to live trading P&L, the higher the compensation ceiling and bonus variance — and the tighter the feedback loop.

```text
  MATH / ALPHA ◄─────────────────────► SYSTEMS / HARDWARE

  [Quant Researcher]   [Quant Developer]   [Core LL SWE]
   Alpha & signals      Desk / Core / Exec  NIC-to-order
   Stats & ML hygiene   Pricing, backtest   C++20, Linux
   PhD-skewed (Tier 1)  Python + C++ seam   Kernel bypass
          │                    │                  │
          ▼                    ▼                  ▼
   Owns: WHAT to trade  Owns: PRICING &     Owns: HOT
   & signal validation  EXECUTION RAILS     PATH (< 5µs)

  [Quant Trader (QT)]  [FPGA / Net / ARE]  [Bank Strats]
   Book & Greeks risk   Verilog/HLS, PTP,   Desk pricing
   Mental math + EV     Prod reliability    Python DAGs
   (Separate funnel)    (Scarcity / door)   (Sell-side)
```

### Quant Developer Sub-Flavors & Specialist Doors

Within **Quant Developer (QD)** roles, three distinct archetypes define the work:

| QD Sub-Flavor | Core Ownership | Stack & Rhythm |
| :--- | :--- | :--- |
| **Desk / Pod QD** | Research tooling, fast analytics, Order Management System (OMS) hooks | Python-heavy, high velocity, embedded with Portfolio Managers (PMs) |
| **Core / Platform QD** | Reusable pricing, risk, and simulation libraries; distributed compute | C++/Python APIs, clean abstractions, multi-team leverage |
| **Execution QD** | Smart order routing, exchange gateways, Transaction Cost Analysis (TCA) | Low-latency C++ or Java/C#, protocol & venue microstructure |

Three specialist lanes warrant explicit attention. **Field-Programmable Gate Array (FPGA)** engineers (Verilog, High-Level Synthesis (HLS), timing closure) earn a 20–40% pay premium over equivalent software engineers due to scarcity. **Ultra-Low-Latency Network Engineers** own multicast fabrics, Precision Time Protocol (PTP), and kernel bypass. **Application Reliability Engineers (AREs)** run live trading systems; ARE is the most underrated lateral door into High-Frequency Trading (HFT), pairing a lower entry bar with real desk exposure and internal-transfer paths into core development.

### Day-in-the-Life, Reviews & Hourly Economics

Strip away finance jargon and 50–70% of a QD's week is high-stakes production engineering — onboarding feeds, fixing overnight batch jobs broken by undocumented vendor schema changes, shipping End-of-Day (EOD) spike alerts, and guarding deterministic replay pipelines. Bank **Desk Strats** split time closer to 30–50% coding, 20–40% modeling, and 10–30% desk requests (distinct from middle-office Model Risk Management (MRM), which independently validates models with lower pay ceilings and humane hours).

Prop shops run flat ladders — often just three engineering levels firm-wide. Seniority is judged by **debugging war stories and architectural judgment**, not headcount managed. Crucially, Work-Life Balance (WLB) is **segment- and firm-specific, not role-specific**: bank strats average 45–50 hours/week, multi-strategy pods swing 40–70 hours in deploy cycles, and HFT runs 50–60+ hours with production fire drills (with elite exceptions like Jane Street and Citadel Securities' low-latency group). Always compare offers in **dollars per hour**: a +40% raise paired with 60 hours versus 48 (`140 ÷ 60 ≈ 2.33` vs `100 ÷ 48 ≈ 2.08`) is only a **12% hourly raise** before pricing burnout risk.

## 2. Global & India Firm Landscape, Desks & Tech Stacks

A firm's business model fingerprints its interview. Latency-arbitrage shops test cache lines, lock-free queues, and hardware jitter; options market makers gate on mental arithmetic, Expected Value (EV), and volatility intuition; statistical-arbitrage (stat-arb) funds emphasize time-series statistics and research hygiene; multi-strategy funds test breadth across distributed systems and research infrastructure.

| Employer World | Representative Firms | Dev Seat & Culture |
| :--- | :--- | :--- |
| **Global Prop HFT & Market Makers** | Jane Street, Citadel Securities, Jump, Tower, Hudson River Trading (HRT), Optiver, IMC, DRW, Flow Traders, Da Vinci, Virtu, XTX, SIG | C++ hot path **is** front office; devs paid as revenue generators; collaborative vs ultra-competitive |
| **India-Origin Prop & HFT Shops** | Graviton, Quadeye, NK Securities, AlphaGrep, Quantbox, Plutus, iRage, Estee Advisors | Co-located NSE/BSE & offshore desks; non-PhD-friendly quant strategist & strong C++ systems tracks |
| **Multi-Strat & Quant Hedge Funds** | Citadel, Millennium, Point72, Balyasny, Two Sigma, D. E. Shaw, Renaissance, Man Group, WorldQuant, Squarepoint | Pod shops enforce "research ≠ infra" & tight P&L cutoffs; centralized funds prize research breadth |
| **Sell-Side Banks & Asset Mgrs** | Goldman Sachs, Morgan Stanley, Barclays, Bank of America (BofA), major dealer eFX desks | Base-heavy, stable; front-office strats feed buy-side exits (+50–100% step-up) |

Never conflate **Citadel Securities** (electronic market maker) with **Citadel** (multi-strategy hedge fund) — they are separate entities with separate recruiting funnels.

```text
  MULTI-STRAT POD SHOP           PROP HFT / MARKET MAKER
  ───────────────────────        ───────────────────────
  Firm Capital → Pods            Single Balance Sheet
   ├─ PM (drawdown cutoff)        ├─ Devs ON the hot path
   ├─ QR (alpha signals)          ├─ Shaving 200ns = P&L
   └─ QD (shared platform)        └─ Paid as front office
  "Research ≠ Infra"             Flat, collaborative org
```

### The India Ecosystem & Regulatory Reality

In India, **city encodes the seat**, while **D. E. Shaw** (flagship Hyderabad office plus Bengaluru and Gurugram) operates the largest buy-side engineering footprint and serves as a proven 18–24 month bridge into top-tier quant and HFT seats:

```text
  CITY       DOMINANT SEAT TYPE       KEY DESKS / HUBS
  ───────────────────────────────────────────────────────
  Bengaluru  Multi-strat GCC/platform DE Shaw, Millennium,
             & bank engineering       Point72, Balyasny,
             (rarely risk-taking)     Squarepoint, Alpha
  ───────────────────────────────────────────────────────
  Mumbai     Front-office market      Optiver, IMC, HRT,
             making & bank QR         XTX, Qube, bank QR
  ───────────────────────────────────────────────────────
  Gurugram   Co-located HFT engine    Tower, Citadel Sec,
             room & domestic prop     Jump, Graviton,
                                      Quadeye, NK Sec
  ───────────────────────────────────────────────────────
  GIFT City  Offshore IFSC prop desks Tower, Jump, Qube,
  (Gujarat)  (tax-advantaged, new)    Graviton, Quadeye
```

Be ready to discuss recent Indian market structure neutrally: Securities and Exchange Board of India (SEBI) measures in 2024–2026 tightened weekly index-expiry volumes and position limits, and the July 2025 interim order / ₹4,844 crore escrow dispute involving Jane Street accelerated algorithmic surveillance. As domestic expiry volumes compressed, prop shops diversified into commodities, offshore venues, and Gujarat International Finance Tec-City (GIFT City) International Financial Services Centre (IFSC) entities — opening less-contested roles for engineers willing to relocate.

### Tech Stacks: Polyglot by Layer, Not by Firm

The myth that "all quant dev is C++" misleads candidates targeting bank strats or pod research infrastructure. Major dealer banks run proprietary object-graph pricing engines — reactive dependency Directed Acyclic Graphs (DAGs) tracing back to Goldman Sachs' **SecDB/Slang** (proprietary Slang skills do not transfer outside Goldman, whereas BofA's **Quartz**, commercial **Beacon**, and other tier-1 bank platforms run large Python codebases). Only the HFT hot path is obsessively C++17/20/23.

```text
  LAYER              PRIMARY STACK          TARGET SEAT
  ───────────────────────────────────────────────────────
  Research & Models  Python (NumPy, SciPy,  QR, Desk QD
                     Polars, Pandas, uv)
  Pricing & Risk     Python API + pybind11  Bank Strats,
                     → C++ (QuantLib, Eigen) Core Lib QD
  Strategy / Exec    Low-latency Java / C#  Bank eFX/OMS
                     C++17/20 (HFT)         Execution QD
  Hot Path (< 5µs)   C++20, DPDK/Onload,    Core LL SWE,
                     NUMA, FPGA (Rust new)  HFT Core
  Tick Analytics     KDB+/q (PyKX), DuckDB  All Desks
```

Jane Street is a deliberate outlier running OCaml end-to-end (interviews remain language-agnostic). Rust is growing in greenfield feed and network layers, while C++20/26 remains unchallenged on deterministic microsecond paths. See [Chapter 09](09-quant-cpp-modern-idioms-and-live-drills.md), [Chapter 10](10-quant-python-sql-and-kdb-q-stack.md), [Chapter 11](11-low-latency-system-design-and-trading-architecture.md), and [HFT & Low-Latency Engineering](../../hft-low-latency/README.md) for implementation depth.

## 3. Compensation Architecture, Garden Leave & Offer Math

Quant compensation is **bimodal and option-shaped**. Sell-side banks pay base-heavy, low-variance packages (70–80% base, 20–30% bonus). Prop HFT firms and pod shops flip the ratio: **35–50% fixed base**, **10–25% Year-1 sign-on** (one-time, typically clawback-bound for 12–24 months), and **30–50%+ discretionary or formulaic bonus** that swings ±40% with desk P&L.

```text
  YEAR-1 OFFER ANATOMY        YEAR-2 CLIFF CHECK
  ┌───────────────────────┐   Yr-1 Headline: ₹1.00 Cr
  │ Base (35-50%)  Fixed  │    = ₹40L base + ₹20L sign-on
  │ Sign (10-25%)  Yr 1!  │      + ₹40L target bonus
  │ Bonus (30-50%) Swing  │   Yr-2 Reality (no sign-on):
  └───────────────────────┘    ₹65L (bad) – ₹90L (good)
```

Representative crowdsourced Total Compensation (TC) bands (treat as ±20% distributions, not fixed quotes):

| Hub | Entry / Early (0–3 YoE) | Mid / Senior (4–10+ YoE) | Pay Shape |
| :--- | :--- | :--- | :--- |
| **US (NYC / Chi)** | $250K – $450K (bank ~$135K) | $400K – $800K+ (top pod >$1.5M) | ~50/50 base:bonus |
| **London / AMS** | £125K – £400K / €200K+ | £250K – £600K+ / €300K+ | AMS caps base ~€75K |
| **SG / Hong Kong** | SGD 150–300K / $170–300K | SGD 300–600K / $430–850K+ | ~70–85% of US TC |
| **India (BLR/MUM/GGN)** | Bank 12–40L; HFT 60L–1.2 Cr | Bank 60–90L; HFT 1.0–2.5 Cr+ | 2026 interns ₹50–60L |

### Non-Competes & Garden Leave — The Hidden Switching Tax

Before comparing lateral offers, price **garden leave** (paid non-compete periods of 6–24 months common at prop shops and multi-strat funds) and **accrued bonus forfeiture**. During garden leave, the outgoing firm pays **base salary only** — zero bonus and zero deferral vesting — while barring work at rivals. Resigning mid-cycle also forfeits accrued current-year bonus.

```text
  WORKED GARDEN-LEAVE SWITCHING COST
  Current seat : $250K base + $250K bonus = $500K TC
  Non-compete  : 12 months paid garden leave (base only)
  Resign date  : Month 6 of cycle (forfeits 50% bonus)

  Cost 1: Forfeited accrued bonus  =  $125,000
  Cost 2: Lost bonus during leave  =  $250,000
  ───────────────────────────────────────────────────────
  Total Switching Cost             =  $375,000 (75% TC)
```

If a rival offers $600K TC (+$100K/yr headline raise) with no buyout, break-even does not arrive until **Year 4** (`$375K ÷ $100K = 3.75` years) — ignoring lost skill compounding on the sidelines. Any offer crossing a non-compete must include a **sign-on buyout or guaranteed Year-1 floor** covering lost bonus and deferrals.

### Negotiation & Funnel Sequencing

Prop shops usually lock base salary by level (HRT fixes comp firm-wide; candidates negotiate team choice), making **sign-on bonus** the main lever. Multi-strat hedge funds negotiate base, level, and buyouts more flexibly. The only real leverage is a **competing offer with a deadline**.

```text
  Wk 1-2  Apply broadly: Tier 3/4 (35%) + Tier 2 (45%)
          + Tier 1 (20%) — run processes in parallel
            │
  Wk 3-6  Tier 3 & Tier 4 loops → burn rust, bank offer
            │
  Wk 5-9  Tier 2 loops (center of mass) WITH leverage
            │
  Wk 7-12 Tier 1 loops at peak form; compare Base+Guar.
```

Ask three truth questions on every offer: (1) last year's *actual* bonus range at level, (2) sign-on clawback period, and (3) bonus deferral/vesting terms. Always request 1–2 weeks on exploding offers.

## 4. Interview Funnels, OA Survival & the 8 HFT DSA Archetypes

Trading firms run fast, high-signal loops (2–6 weeks end-to-end, 24–72 hour decisions), rewarding parallel pipelines.

```text
  [0] Resume Screen (20-sec keyword + metric + repo scan)
   │
  [1] Online Assessment (60-120m: DSA ± MCQ ± SQL ± Math)
   │
  [2] Recruiter Call (confirm track, language, math gate)
   │
  [3] Tech Screen × 1-2 (live coding + C++/OS internals)
   │
  [4] Onsite / Superday (4-6 hrs: coding, design, prob,
   │   project deep dive, trading game, behavioral)
  [5] Team Match / Offer
```

Always ask your recruiter seven free questions before prepping: (1) exact track, (2) language restrictions, (3) mental-math or probability gate, (4) single-box versus distributed design round, (5) round count, (6) level and base/bonus split, and (7) which desk or asset class the team supports.

| Firm | Signature Assessment / Round | Primary Elimination Cause |
| :--- | :--- | :--- |
| **HRT** | 90m escalating sub-task OA (5–10% pass); 6-round marathon | Endurance; race conditions & atomics |
| **Citadel Sec** | 2-hard HackerRank; 1 problem across 4 onsite stages | Generic cloud design; trading game |
| **Jane Street** | Long collaborative extended coding (any language) | Going silent; not narrating |
| **Tower** | 3-part OA (MCQs + debug + 2 coding/SQL); 15m rapid CS | Weak OS, page tables, networking |
| **Optiver** | 80-in-8 mental math (+1/−1/0), Beat the Odds, Zap-N | Skipping arithmetic; no C++ |
| **IMC** | Low-level C++ (`alignas(64)` false sharing) + LOB | Cache-hierarchy & move fluency |
| **Graviton** | QR: pure probability/pigeonhole; SWE: DSA + Python/bash | Coding when a proof is needed |
| **Quadeye** | 3 timed OA blocks: probability, systems, coding | Passing DSA, failing systems |
| **AlphaGrep** | 3 coding Qs; multi-interviewer C++ pointers/vtables | Shallow OOP & CPU cache depth |
| **Squarepoint** | Dedicated process-internals round (`mmap`, syscalls) | Treating memory as a black box |
| **D. E. Shaw** | 5 diverse interviewers (QR, SWE, PM, trader, HR) | Narrow technical one-dimensionality |

### Online Assessment (OA) Survival Tactics

HackerRank and CodeSignal run full proctoring (webcam, tab-switch logs, plagiarism checks); zero Artificial Intelligence (AI) assistance is allowed, and violations trigger permanent blacklists across a small industry. Execute five survival rules:

1. **Five-Minute Full Read:** Inspect every section first and map constraints to complexity (`n ≤ 20` → bitmask; `n ≤ 5,000` → `O(n²)`; `n ≤ 10⁶` → `O(n log n)`; `n ≤ 10⁹` → `O(log n)` binary search or closed-form math).
2. **Bank Partial Credit Early:** Escalating sub-task problems (HRT, Citadel) award partial credit — a compiling, tested `O(n²)` beats an unfinished `O(n log n)` every time.
3. **Fast I/O & Numerical Precision:** Open C++ with `ios::sync_with_stdio(false); cin.tie(nullptr);`. Use integer ticks (`int64_t`) for prices, `lo + (hi - lo) / 2` to prevent overflow, and Welford's online algorithm for rolling variance.
4. **Debug-Section Bug Families (Tower):** Scan for eight bugs: `size_t` unsigned underflow (`i >= 0`), off-by-one bounds, integer overflow, wrong min/max init, iterator invalidation on erase, uninitialized struct members, shallow copy constructors, and missing negative recursion base cases.
5. **Five Trading SQL Patterns:** Master `LEFT JOIN` + `COALESCE` (unfilled orders), `ROW_NUMBER() OVER (PARTITION BY ...)` (per-symbol top-N), rolling windows (`ROWS BETWEEN n PRECEDING AND CURRENT ROW`), `LAG`/`LEAD` tick deltas, and `NOT EXISTS` anti-joins.

### The 8 HFT & Quant DSA Archetypes

Trading assessments skew away from classic tree recursion and toward stateful, streaming, and numerical archetypes:

1. **Order-Book Heaps, Maps & Intrusive Lists:** Price-time priority matching, `O(1)` cancel via `order_id → node*` hash map + intrusive FIFO, and flat tick-indexed arrays replacing pointer-chasing `std::map`.
2. **Sliding Windows & Monotone Deque/Stack:** Online Stock Span, Sliding Window Maximum, incremental Volume-Weighted Average Price (VWAP) without history rescans, and fixed-window rolling volatility.
3. **Prefix Sums, Difference Arrays & Interval Sweeps:** Feed sequence-gap merging, overlapping trading windows (Meeting Rooms II), and pigeonhole prefix-sum divisibility proofs (Graviton classic).
4. **Dynamic Programming (DP) & Expectation Chains:** The *Best Time to Buy & Sell Stock* ladder (variants I–IV plus cooldown/fee state machines), 0/1 versus unbounded knapsack loop order, and Markov expected-time recurrences.
5. **Streaming Medians & Order Statistics:** Dual-heap streaming median with sub-linear `median()` (asked verbatim at HRT) and Top-K heavy hitters over tick streams.
6. **Stateful Graphs & FX Triangular Arbitrage:** Dijkstra with extra state (Cheapest Flights Within K Stops) and negative-cycle detection via Bellman-Ford on log-transformed foreign exchange (FX) rates:

```cpp
// Profitable FX cycle: product(r_i) > 1
// ⇔ sum(ln(r_i)) > 0 ⇔ sum(-ln(r_i)) < 0 (negative cycle)
bool has_fx_arb(int n, const vector<Edge>& edges) {
  vector<double> dist(n, 0.0);
  for (int i = 0; i < n; ++i) {
    bool updated = false;
    for (const auto& e : edges) {
      double w = -std::log(e.rate);
      if (dist[e.u] + w < dist[e.v] - 1e-12) {
        dist[e.v] = dist[e.u] + w;
        updated = true;
        if (i == n - 1) return true; // negative cycle!
      }
    }
    if (!updated) break;
  }
  return false;
}
```

7. **Bit Manipulation & Modular Arithmetic:** Bitmask DP (`n ≤ 20`), Fermat modular inverses, and power-of-two ring-buffer masking (`idx & (cap - 1)`).
8. **Deterministic State Machines & Exact Simulation:** LRU/LFU caches, order lifecycle Finite State Machines (FSMs), and FIFO versus weighted-average fill P&L ledgers (confirm accounting convention before coding).

In live rounds, **state hardware constants alongside Big-O** (*"`O(n log n)`, but `std::map` chases pointers across cache lines; on a hot path I'd use a flat tick array"*). Silence is the #1 live-round killer at Jane Street and Optiver.

## 5. Resume Translation, Portfolio Proof & the 12-Week Roadmap

A quant resume must survive three sequential filters: an **Applicant Tracking System (ATS)** keyword parser, a **6-second recruiter scan**, and a **hiring-desk technical probe**. Keep it strictly **one page, single-column PDF** (LaTeX is the industry norm; never `.docx`). Include the literal target title, order languages to the desk (`C++ → Python` for HFT; `Python → C++` for banks/pods), and list zero tools you cannot defend under five minutes of deep probing.

```text
  RESUME ──► [1] ATS Parser    (exact JD nouns + title)
               │ pass
             [2] Recruiter 6s  (quant metrics + repos)
               │ pass
             [3] Desk Probe    (defend every claim live)
               ▼
             INTERVIEW LOOP
```

Enforce one bullet formula: **`Action Verb + Method/Tech + Systems/Finance Artifact + Measured Number (p99, msgs/s, bps)`**. Translate backend nouns into desk nouns without fabricating:

| Generic SWE Phrasing | Desk-Ready Quant/HFT Translation |
| :--- | :--- |
| "Built pricing microservices" | "Owned pricing service handling 40k msg/s at 4ms p99; eliminated two tail bottlenecks" |
| "Aggregated vendor APIs" | "Built multi-feed price aggregator with staleness checks & deterministic tie-breaking" |
| "Migrated message queues" | "Re-platformed trade transport, tripling throughput with explicit backpressure & replay" |
| "Optimized performance" | *(Delete unless backed by before/after p99, throughput, or bps numbers)* |

### 3 High-Signal Portfolio Projects

Generic tutorials and "profitable trading bots" (almost always broken by look-ahead bias) get dismissed immediately. Two or three deep, tested, Continuous Integration (CI)-backed repositories whose READMEs document reproducible `perf` benchmarks short-circuit resume screens:

```text
  PROJECT 1: C++20 Lock-Free LOB + ITCH Replay Engine
   • Synthetic binary ITCH feed + busy-poll UDP receiver
   • Zero-alloc bit_cast decode + sequence-gap handler
   • Flat tick-array LOB + O(1) cancel + intrusive FIFO
   • SPSC ring buffer + HdrHistogram (2,100ns → 40ns log)

  PROJECT 2: C++/Python Options & Vol-Surface Pricer
   • Black-Scholes & Garman-Kohlhagen closed-form oracle
   • Threaded Monte Carlo (antithetic, 1/√N error check)
   • Crank-Nicolson PDE solver (American put) + SVI fit
   • pybind11 / PyO3 bindings + CMake + gtest + pytest

  PROJECT 3: Microstructure & Purged-CV Backtester
   • Polars / DuckDB / KDB+ tick & L2 order-book store
   • Queue-position fill & realistic slippage simulator
   • Purged K-Fold Cross-Validation (CV) + embargo logic
   • README highlights biases caught & fixed (not PnL!)
```

### Channels, Behavioral Positioning & "Why HFT?"

Work all **four channels** in parallel: (1) direct applications the day a role posts, (2) specialist quant headhunters (never let two agencies submit you to the same firm — fee disputes cause instant withdrawal), (3) second-degree referrals asking for 15 minutes of perspective rather than a cold favor, and (4) the adjacent-firm hop (D. E. Shaw, Squarepoint, or an ARE seat → Tier-1 HFT 18 months later). Expect a realistic funnel of roughly **40 applications → 8–12 OAs → 4–6 loops → 1–3 offers**.

Behavioral rounds reward **direct, unhedged, metric-backed answers**. Ground "Why HFT?" in three engineering truths: (1) **performance is the product**, (2) **small-team end-to-end ownership**, and (3) a **one-day market feedback loop** — paired with a **firm-specific reason** (e.g., pricing math at Optiver versus hardware determinism at Tower/Jump). Frame leaving your current role as **pull, not push**. Prepare **three 3-minute war stories** with before/after metrics: a root-caused production incident, a profiled tail-latency fix, and a technical disagreement under genuine uncertainty (ideally where you were partly wrong). For weaknesses, name a real gap plus verifiable repo trajectory, and close with sharp questions (*"What metric defines a great quarter?"*, *"What happened after the last bad deploy?"*).

### The Unified 12-Week Execution Roadmap

Lock in two daily habits from Day 1 — **15 minutes of mental math** (Zetamac / 80-in-8 drills, which take 6–8 weeks to build and decay fast) and **45 minutes of coding** (2 DSA problems or 1 cold from-memory drill). Budget 12–15 hours/week across four phases mapped directly to Chapters 01–11:

| Weeks | Handbook Chapters & Sibling Tracks | Build & Pipeline Milestones |
| :--- | :--- | :--- |
| **1–3** | [Ch 01](../01-markets-and-microstructure/01-market-structure-order-books-and-microstructure.md)–[03](../01-markets-and-microstructure/03-brokers-exchanges-clearing-and-hft-strategies.md), [Ch 09](09-quant-cpp-modern-idioms-and-live-drills.md), [Concurrency](../../concurrency-and-parallelism/README.md) | Rewrite 1-page resume; send 20–30 Tier 3/4 apps + headhunters; code SPSC ring cold |
| **4–6** | [Ch 04](../02-derivatives-rates-and-macro/04-futures-options-and-black-scholes.md)–[06](../02-derivatives-rates-and-macro/06-bonds-rates-commodities-and-macro.md), [Ch 07](07-quant-probability-statistics-and-alpha-signals.md) | Ship Project #2 (BS/MC/PDE + `pybind11`); weekly 90m mock OAs; 50+ prob drills |
| **7–9** | [Ch 08](08-numerical-pricing-monte-carlo-and-pde-methods.md), [Ch 10](10-quant-python-sql-and-kdb-q-stack.md)–[11](11-low-latency-system-design-and-trading-architecture.md), [OS](../../os-fundamentals/README.md), [HFT](../../hft-low-latency/README.md) | Ship Project #1 (LOB + `perf`) & Project #3 (Purged-CV); run Tier 3/4 loops (bank 1st offer) |
| **10–12** | Full review of 8 DSA archetypes + trading games | Rehearse 3 war stories; 4-round mock superdays; run Tier 2 & Tier 1 loops in parallel |

If an interview lands in two weeks, run an **emergency compression**: Days 1–3 C++ memory model + cold SPSC ring; Days 4–5 CPU caches, false sharing & latency table; Days 6–7 LOB with `O(1)` cancel; Days 8–9 latency-budget design + Linux IPC; Days 10–12 top-20 probability drills + microstructure; Day 13 war stories & firm thesis; Day 14 sleep.

## 6. Failure Modes, Traps & 60-Second Cheat Sheet

| Trap / Failure Mode | Warning Signal | Root Cause | Concrete Fix |
| :--- | :--- | :--- | :--- |
| **"Quant Analytics" BI Trap** | JD lists SQL, Tableau, Alteryx, reports to ops/IT | Overloaded title masking non-front-office reporting | Ask recruiter: *"Does this build pricing/exec systems or reports?"* |
| **Unpriced Garden Leave** | High Year-1 TC, 12–24m non-compete, no buyout | Base-only leave + forfeited accrued bonus erodes EV | Quantify switching cost; negotiate guaranteed buyout/sign-on |
| **Cloud-Style HFT Design** | Suggesting Kafka/REST/DB on tick-to-trade path | Applying distributed-web habits to `< 5µs` hot path | Start with latency budget; pin 1 thread, zero alloc, bypass |
| **Silent Live Coding** | Correct code written after 3 minutes of silence | Treating live collaborative rounds like a timed OA | Narrate assumptions, Big-O, cache constants, and trade-offs |
| **Tier-1-Only Funnel** | Applying to 5 elite shops sequentially | Sub-1% pass rates + zero competing-offer leverage | Pipeline 40+ apps: Tier 3/4 first → Tier 2 → Tier 1 parallel |
| **Fake-Profit Trading Bot** | Repo advertises Sharpe 4.5 on daily bars | Uncaught look-ahead and survivorship bias | Build verifiable infra/pricer repos or Purged-CV audit logs |

```text
  60-SECOND NIGHT-BEFORE CHEAT SHEET
  ───────────────────────────────────────────────────────
  HARDWARE LATENCY ANCHORS
   L1 1ns · L2 4ns · L3 15ns · DRAM 80ns · line 64B
   branch miss ~15cy · atomic RMW ~20cy · syscall ~50ns
   ctx switch 1-3µs · kernel net 5-20µs · bypass 1-5µs

  FIVE GOLDEN DESIGN SENTENCES
   1. "Let me set a partitioned latency budget first."
   2. "Single writer per state; shard symbols by core."
   3. "Cancels are ~90% of flow, so cancel is O(1)."
   4. "No hot-path alloc — for tail latency, not mean."
   5. "Show me p99.9 and the histogram, not the mean."

  OFFER & FUNNEL DISCIPLINE
   • Compare Base + Guaranteed; price garden leave loss.
   • Re-derive cold twice: SPSC ring, LOB, Bellman-Ford.
   • Market making: fair value → spread ∝ uncertainty →
     update on flow → skew inventory → narrate always.
   • Never bluff: "I don't know; here's how I'd measure."
```

← [11. Low-Latency System Design & Trading Architecture](11-low-latency-system-design-and-trading-architecture.md) · [Index](../README.md)
