← [02. Equities, Valuation & Global Venues](02-equities-valuation-and-global-venues.md) · [Index](../README.md) · Next: [04. Futures, Options & Black-Scholes →](../02-derivatives-rates-and-macro/04-futures-options-and-black-scholes.md)

# 03. Brokers, Exchanges, Clearing & HFT Strategies

Every tap of a **Buy** button traverses four coupled distributed systems—a pre-trade risk broker, a deterministic matching exchange, a two-phase-commit clearinghouse, and high-frequency firms racing for microseconds on the opposite side of your fill.

**Reading time:** ~14 min

---

## 1. The Mental Model: Tap to Settlement to Alpha

Exchanges refuse to manage 160 million retail accounts directly, and traders refuse to verify whether an anonymous counterparty is solvent. Modern markets separate these concerns into four specialized layers:

```text
 [1. BROKER]   Regulated membrane: KYC, OMS, RMS checks
      │  FIX / native binary (NNF, OUCH, iLink 3)
      ▼
 [2. EXCHANGE] Deterministic core: gateway → sequencer
      │        → in-memory matcher → multicast feeds
      ▼
 [3. CLEARING] Two-phase commit: novation → netting →
      │        margin + waterfall → T+1 DvP settlement
      ▼
 [4. ALGOS]    Execution (hide size) vs Alpha (market
               making, stat arb, ETF arb, latency arb)
```

Read the stack as a financial systems pipeline. The **broker** is an authenticated API gateway plus real-time credit limiter. The **exchange** is a single-writer, event-sourced state machine wrapped in horizontally scaled I/O. The **Central Counterparty (CCP)** runs a distributed two-phase commit (`match = prepare`, `settlement = commit`). **Algorithmic and High-Frequency Trading (HFT)** firms operate on both sides of the book—slicing institutional parent orders to hide impact or continuously quoting and arbitraging dislocations.

> **Hardware & Wire Cross-Link:** For FPGA tick-to-trade pipelines, wire-level ITCH/OUCH/Simple Binary Encoding (SBE) layouts, lock-free order books, and sub-nanosecond White Rabbit Precision Time Protocol (PTP) sync, see [HFT & Low-Latency Engineering](../../hft-low-latency/README.md). This chapter focuses on end-to-end broker/exchange/clearing business plumbing and HFT trading strategy economics.

---

## 2. Inside a Modern Broker: OMS, RMS & Discount Economics

A broker is not a UI with a Buy button; it is a low-latency distributed system whose real product is **pre-trade solvency**—guaranteeing the exchange that every routed order is funded. Every broker performs five jobs: (1) **Onboarding & Know Your Customer (KYC)**—linking PAN/Aadhaar (India) or SSN (US), bank rails, an exchange **Unique Client Code (UCC)**, and a depository demat locker; (2) **Order Management System (OMS)**; (3) **Risk Management System (RMS)**; (4) **Custody Link** as a Depository Participant (DP); and (5) **Reporting & Tax**—overnight read-model projections producing contract notes, ledgers, Securities Transaction Tax (STT), and capital-gains reports.

```text
  Client (Kite / IBKR TWS / Kite Connect API)
       │
       ▼
  ┌──────────────┐
  │ API GATEWAY  │ TLS, auth, rate limit, algo-ID tag
  └──────┬───────┘
         ▼
  ┌──────────────┐  bad syntax/tick/lot  ┌──────────┐
  │     OMS      │──────────────────────►│ REJECTED │
  │ state machine│                       └──────────┘
  └──────┬───────┘
         ▼
  ┌──────────────┐  req > avail margin   ┌──────────┐
  │     RMS      │──────────────────────►│ REJECTED │
  │ margin check │◄── live tick loop ───┐└──────────┘
  └──────┬───────┘   (MTM + square-off) │
         ▼                              │
  ┌──────────────┐  leased line / FIX   │
  │ EXCH ADAPTER │──► Exchange Engine ──┘ (fills/ticks)
  └──────────────┘
```

### OMS, RMS & the Expiry-Day Scaling Wall

The **OMS** runs an idempotent write-ahead-logged state machine. Before risk touches an order, the OMS verifies tradability, tick/lot multiples, circuit bands, stop-loss triggers, and market phase. Its hardest distributed-systems race is reconciling a user's cancel against a fill already executing at the exchange.

```text
  RECEIVED ──(bad syntax/band)──► REJECTED
     │ (passes OMS + RMS)
     ▼
   OPEN ────(user cancel)───────► CANCELLED
     ├──► PARTIALLY_FILLED ──┐
     ▼                       ▼
  COMPLETE ◄─────────────────┘  (fully filled)
```

The **RMS** protects the broker's balance sheet. Pre-trade, it checks `required_margin ≤ available_margin` in milliseconds—`SPAN + Extreme Loss Margin (ELM)` for Futures & Options (F&O), `Value at Risk (VaR) + ELM` for cash equities. Post-fill, it subscribes to the market-data feed for continuous **Mark-to-Market (MTM)** risk scoring:

```text
  on every price tick for every open client position:
    equity   = cash + collateral + unrealised_pnl
    live_req = recompute(SPAN, ELM, haircuts)
    if equity < maintenance_floor: AUTO SQUARE-OFF
```

**Worked RMS trace:** You buy 1 NIFTY futures lot intraday requiring ₹1,20,000 (`SPAN + ELM`) with ₹1,30,000 cash. NIFTY drops; your unrealised loss hits −₹9,000 (equity = ₹1,21,000) while higher volatility lifts required margin to ₹1,25,000. Because ₹1,21,000 < ₹1,25,000, the RMS force-liquidates the lot—capping your loss at ₹9,000 before an unsecured debit hits the broker. Intraday products (e.g., Zerodha MIS) also auto-square-off near close (~3:25 pm IST) to shed overnight gap risk.

Because RMS work scales as `active_clients × open_positions × ticks/s`, weekly option expiries and macro shocks (such as the June 2024 Indian election-week outages) push compute load 10× right when MTM accuracy is non-negotiable.

### Peak Margin, Custody & Collateral Pledging

Under India's **SEBI Peak Margin** rules, brokers collect **100% upfront margin**—ending broker-funded intraday leverage. Exchanges take **four random intraday snapshots**; shortfalls against peak margin draw **0.5%–5% penalties** on broker and client alike.

Crucially, **brokers do not custody your shares**. Equities live in your demat account at neutral depositories—**CDSL/NSDL** (India) or **DTC** (US)—so broker insolvency is an operational disruption, not custodial wipeout. To unlock F&O margin without selling holdings, clients **pledge** stock:

```text
  Client approves pledge via OTP/eDIS (CDSL / NSDL)
       │  shares stay in YOUR demat (lien marked)
       ▼
  Broker re-pledges collateral to Clearing Corp
       │
       ▼
  Credit = market_value × (1 - haircut)  [50% cash cap]
```

Haircuts run ~10%–15% on liquid large-caps and 30%–50%+ on illiquid small-caps. Under the **50:50 cash-to-non-cash rule**, pledging ₹1,00,000 of large-cap stock at a 15% haircut credits ₹85,000—but to cover an ₹85,000 F&O margin need, at most ₹42,500 can come from non-cash collateral; the other ₹42,500 must be cash or cash-equivalents.

### Discount Broker Revenue: India vs US

| Broker Model | Core Revenue | Secondary Revenue | Structural Nuance |
|---|---|---|---|
| **Zerodha (India)** | Flat ₹20/order F&O, intraday | Float (~25% rev), MTF, ₹300 AMC | ₹0 delivery; PFOF & rebates banned |
| **US Zero-Comm** | **PFOF** from wholesalers | Margin interest, sec lending | Wholesalers fill inside NBBO |
| **Interactive Brokers** | Tiered per-share / F&O | Margin lending, stock borrow | Direct routing, institutional API |

**Zerodha**—bootstrapped in Bengaluru (2010) by Nithin and Nikhil Kamath with zero VC and architected under CTO Kailash Nadh on **Go** and sharded **PostgreSQL** (open-sourcing `DungBeetle` for async SQL reporting, `listmonk`, and `koanf`)—exposes how discount P&L tracks F&O cycles. After SEBI's 2024–25 F&O curbs and "true-to-label" exchange-rebate ban, Zerodha's filings fell from ~₹9,372 cr revenue / ₹5,496 cr profit (FY24) to ~₹8,868 cr / ₹4,237 cr (FY25), prompting wider reliance on **Margin Trading Facility (MTF)** lending and idle-cash float. Conversely, US zero-commission apps monetise retail orders via **Payment for Order Flow (PFOF)**—routing flow to wholesalers (Citadel Securities, Virtu) who capture spread while offering minor price improvement inside the National Best Bid and Offer (NBBO).

---

## 3. Inside an Exchange: Sequencer, Colo & Brakes

An exchange is **one single-threaded deterministic core wrapped in a parallel I/O shell**—Command Query Responsibility Segregation (**CQRS**) plus **Event Sourcing** at hardware speed. The order book is only a materialized view; the sequenced input log is the source of truth.

```text
  Colo cross-connects / Leased lines (parallel race)
       │   │   │   │
       ▼   ▼   ▼   ▼
  ┌──────────────────────────────────────────────────┐
  │ ORDER ENTRY GATEWAYS (horizontally scaled)       │
  │ auth, FIX/binary decode, per-port risk+throttle  │
  └────────────────────────┬─────────────────────────┘
                           ▼ (merge streams)
  ┌──────────────────────────────────────────────────┐
  │ DETERMINISTIC SEQUENCER  global monotonic seq#;  │
  │ persists immutable WAL — decides time priority   │
  └────────────────────────┬─────────────────────────┘
                           ▼ (one ordered stream)
  ┌──────────────────────────────────────────────────┐
  │ PARTITIONED MATCHING ENGINE (1 thread / shard)   │
  │ in-memory int book; LMAX Disruptor ring buffer   │
  └──────┬─────────────────┬──────────────┬──────────┘
         ▼                 ▼              ▼
  Multicast Market    Drop-Copy       Hot/Warm Replicas
  Data (L1/L2/L3)     (private risk)  + Surveillance
```

### Core Pipeline, Protocols & Feeds

- **Gateways:** Horizontally scaled front-ends terminating member sessions, decoding text **FIX** (`35=D`) or packed binary protocols (**Nasdaq OUCH**, **CME iLink 3** SBE, **NSE Non-NEAT Front End (NNF)**), and enforcing per-port throttles, size limits, and price collars.
- **Sequencer & Engine:** The sequencer stamps one global monotonic sequence number into a durable Write-Ahead Log (WAL)—physically settling time-priority ties. Downstream, each symbol-shard runs a single-threaded, lock-free in-memory engine using fixed-point integers (never floating point). The canonical **LMAX Disruptor** ring buffer lets the sequencer act as sole writer while the matcher, replicators, and publishers chase lock-free cursors with zero GC churn. Because matching is deterministic, a **hot standby** replaying the same WAL holds a byte-identical book for sub-second failover.
- **Market Data & Drop-Copy:** Public feeds fan out via **UDP multicast** so every subscriber learns simultaneously across **Level 1** (top-of-book), **Level 2** (depth by price), or **Level 3** (full order-by-order queue via Nasdaq **ITCH**, CME **MDP 3.0**, or NSE **Tick-by-Tick (TBT)**). In the US, **Reg NMS** mandates a consolidated **Securities Information Processor (SIP)** publishing the NBBO, which lags proprietary direct feeds (even after SEC Market Data Infrastructure rules redefined round lots in Nov 2025 and added odd-lot quotes in 2026). India has no SIP; NSE and BSE publish separately. Private **Drop-Copy** feeds stream a member's own fills directly to risk/clearing servers off the hot path.

### Colocation Physics, Benchmarks & Circuit Breakers

Light travels in glass fiber at ~67% of `c` (~5 ns/m), putting a server 100 km away ~1 ms behind the hall. Firms therefore rent **colocation (colo)** racks in **NYSE Mahwah (NJ)**, **Nasdaq Carteret (NJ)**, **CME Aurora (IL)**, or **NSE Mumbai**, wired via meet-me rooms and **equal-length coiled fiber cross-connects** so every rack is physically equidistant from the engine. Unfair wiring breaks markets: in the **NSE colocation scandal (2010–2014)**, a sequential unicast TBT feed let early-logging members (notably OPG Securities, ordered to disgorge ~₹85 cr) receive ticks ahead of peers; NSE filed a revised ~₹1,491 cr settlement offer in 2026 and shifted to multicast plus equidistant cabling.

Between cities, physics favours air over glass: **microwave and millimeter-wave/laser links** travel straight-line at ~99.7% `c`:

```text
  Chicago (CME Aurora) ↔ New Jersey (Equities, ~1,000 km)
    Fastest fiber (Spread Networks, ~$300M)  ≈ 13.0 ms RT
    Microwave tower network (~$8M)           ≈  8.0 ms RT
    → Microwave shaves 4–5 ms (an eternity for cross-arb)
```

| Venue | Match / RT Latency | Peak Throughput | Protocol Stack |
|---|---|---|---|
| **Nasdaq (INET)** | ~tens µs (99% < ~78 µs) | 0.5M–1M+ msgs/s/eng | ITCH / OUCH / FIX |
| **CME (Globex)** | ~tens µs (MDP < 2 µs) | ~60k iLink/CPU | MDP 3.0 / iLink 3 |
| **NSE (Apr 2026)** | ns-class target (vs ~100 µs) | ~100M tps target | TBT / NNF / FIX |

*Tail caveat:* Traders optimize 99.9th-percentile jitter, not medians—and 90%+ of venue messages are quote adds and cancels, not fills.

Because deterministic engines execute bugs at line rate, exchanges enforce layered brakes under **US Reg SCI** and **SEC Rule 15c3-5** (banning naked market access):
1. **Throttles & Order-to-Trade Ratios (OTR):** Per-port rate limits and cancel-flood surcharges.
2. **Pre-Trade Filters & Kill Switches:** Emergency cancel-all triggers. On **1 Aug 2012**, **Knight Capital** deployed code to only 7 of 8 servers; a reused flag reactivated dormant 2003 "Power Peg" logic on server 8, firing **4 million fills across 397 million shares in 45 minutes** for a firm-ending **−$440 million** loss without a working kill switch.
3. **Circuit Breakers & LULD:** US market-wide halts trigger on S&P 500 drops of **7% / 13% (15-min halt) / 20% (day halt)**; single stocks enforce **Limit Up-Limit Down (LULD)** bands (±5%/10%/20% around a 5-min trailing average; 15 seconds at the edge halts trading 5 minutes). India halts equity/F&O markets on Nifty/Sensex moves of **10% / 15% / 20%** in either direction and caps single stocks with hard daily **2% / 5% / 10% / 20%** price bands.

---

## 4. Clearing, Settlement & the CCP Default Waterfall

At trade time `T`, the engine only records a promise. **Clearing** guarantees obligations against overnight default; **Settlement** executes the final atomic swap. Major markets ring-fence the **Central Counterparty (CCP)** as an independent legal entity—**NSE Clearing (NCL)** and **ICCL** (India); **NSCC** (equities, under DTCC), **OCC** (options), and **CME Clearing** (futures) in the US; **LCH** (swaps) in Europe.

### Novation & Multilateral Netting

Via **novation**, the CCP splits every matched trade into two contracts—becoming **buyer to every seller and seller to every buyer**. Neither trader faces a stranger (NSCC moved its trade guaranty forward from midnight T+1 to trade validation). Novation enables **multilateral netting**, collapsing `N²` bilateral legs into one net cash and stock figure per member—compressing gross volume by **90%–98%** (e.g., ~$2 trillion daily gross netted to ~$35 billion actual cash).

```text
  BEFORE NOVATION:  Buyer ◄── bilateral risk ──► Seller
  AFTER NOVATION:   Buyer ◄──► [  CCP  ] ◄──► Seller

  Broker X daily RELIANCE net-down (gross = ₹23,87,000):
    Buy  1,000 sh @ ₹1,400 avg  = -₹14,00,000
    Sell   700 sh @ ₹1,410 avg  = +₹ 9,87,000
    ─────────────────────────────────────────
    NET SETTLE: Receive 300 sh, Pay ₹4,13,000
```

### Margin Architecture: SPAN, VaR & Nightly MTM

To cover price moves between `T` and `T+1`, the CCP holds two layers of returnable collateral:
- **Initial Margin (tomorrow's potential loss):**
  - *Derivatives (**SPAN + ELM**):* **Standard Portfolio Analysis of Risk (SPAN)** prices the entire portfolio across a deterministic **16-scenario grid**—price shifts in thirds (`−3/3` to `+3/3` of the 1-day scan range) crossed with implied-vol up/down, plus 2 partial-weight extreme crash scenarios—and charges the worst portfolio loss. It awards **inter-commodity spread credits** (e.g., Nifty vs Bank Nifty) and enforces a **short option minimum**, with **ELM** stacked for gap risk.
  - *Cash Equities (**VaR + ELM**):* Sized to **99% one-day Value at Risk** (`≈ 3·σ · position_value`, or 3-day horizon for illiquid names), plus ELM (`max(5%, 1.5 × 6-month σ)` in India) for the 1-in-100 tail that 99% VaR omits.
- **Variation Margin (today's realised loss):** Every evening, the CCP marks open positions to settlement price, debiting losers and crediting winners in real cash. Nightly MTM keeps CCP exposure bounded to ~1 day of initial margin instead of letting losses compound unchecked.

```text
  SPAN 16-Scenario Stress Grid (derivatives initial mgn)
  Price shifts: -3/3  -2/3  -1/3   0  +1/3  +2/3  +3/3
               × (Implied Vol UP / DOWN)  [14 worlds]
               + 2 extreme deep-crash worlds (partial wt)
  → Charge WORST portfolio loss across all 16 worlds + ELM
```

### Settlement Plumbing, T+1 vs T+0 & Delivery Fails

Settlement runs **Delivery versus Payment (DvP)**—binding the cash leg (payment banks) and book-entry share leg (**NSDL/CDSL** or **DTC**) atomically to eliminate *principal risk* (paying cash without receiving shares). Both India (NCL/ICCL) and US NSCC's **Continuous Net Settlement (CNS)** run BIS **Model 3** (netted batch securities + netted batch cash), contrasted with Model 1 (gross/gross) and Model 2 (gross stock/net cash).

**Settlement Clock:** India reached **T+1** in January 2023 and added **optional T+0** (same-day) across the top 500 stocks in 2024–25. The US shifted to **T+1 on 28 May 2024**, reducing NSCC's clearing-fund requirement by ~$3.1 billion (~25%). Markets stop short of mandatory instant gross settlement because atomic trade-by-trade settlement destroys 90%–98% multilateral netting, exploding pre-funding liquidity needs.

When a seller causes a **short delivery**, the CCP protects the buyer via a **buy-in auction** (±20% band on NSE Clearing) billed to the defaulter plus penalty. If shares cannot be bought, the obligation faces punitive **cash close-out** (higher of peak price since trade date or **+20% over auction close** in India; Reg SHO buy-ins in the US, where post-T+1 CNS fail rates stayed near ~2%).

### The CCP Default Waterfall

Stress-tested to survive the failure of the largest one or two members (**Cover-1 / Cover-2**), a CCP absorbs defaults strictly top-down:

```text
  ┌──────────────────────────────────────────────────┐
1 │ DEFAULTER'S MARGIN (initial + variation margin)  │
  ├──────────────────────────────────────────────────┤
2 │ DEFAULTER'S DEFAULT-FUND CONTRIBUTION            │
  ├──────────────────────────────────────────────────┤
3 │ CCP "SKIN IN THE GAME" (CCP's own equity capital)│
  ├──────────────────────────────────────────────────┤
4 │ MUTUALISED DEFAULT FUND (surviving members' pool)│
  ├──────────────────────────────────────────────────┤
5 │ UNFUNDED ASSESSMENTS (cash calls) + recovery     │
  └──────────────────────────────────────────────────┘
```

Placing **CCP skin-in-the-game** ahead of surviving members enforces honest margining. India's SEBI **Core Settlement Guarantee Fund (Core SGF)** is funded ~50% by the CCP, 25% by the exchange, and up to 25% by clearing members.

**Real-World Waterfall Breach (2018):** Trader **Einar Aas** defaulted at **Nasdaq Clearing** after a Nordic-vs-German power spread (granted a 50% SPAN correlation offset) blew out 17× normal. Losses exceeded his collateral by **€114 million**: Layers 1–2 evaporated, Nasdaq burned **€7 million** of skin-in-the-game (Layer 3), and surviving members absorbed **€107 million** from the mutualised fund (Layer 4).

---

## 5. HFT, Algo Trading & Market-Making Economics

"Algo trading" splits into two opposite crafts: **Execution algos** minimise the transaction cost of a buy-side decision; **Alpha / HFT algos** harvest structural microsecond-to-minute edges for profit.

### Execution Algos & Smart Order Routing

Dropping a 2,000,000-share parent order into a 10,000,000 Average Daily Volume (ADV) stock walks the book and triggers square-root impact `I ≈ Y · σ · √(Q / V)`. **Worked trace:** Buying `Q = 100,000` shares at `$50.00` mid (spread `$0.02`, `ADV = 5M`, `Q/V = 0.02`, daily `σ = 2%`, `Y = 0.5`) as one market order costs `0.5 × 0.02 × √0.02 ≈ 14.1 bps ≈ $7,070` of permanent impact plus spread. Slicing via **Volume-Weighted Average Price (VWAP)** across ~50 child orders following the intraday U-shaped volume curve trims total cost to ~$2,000–$3,000, at the price of intraday **timing risk**:

```text
  Cost
   │ ╲ Timing risk          Market impact ╱
   │  ╲ (slow = drift)     (fast = walk) ╱
   │   ╲_____    TOTAL COST    _____╱
   │         ‾‾‾‾─ TROUGH ─‾‾‾‾
   └───────────────────────► Trade Speed (Almgren-Chriss)
```

- **TWAP** slices equally across clock buckets (simple for thin stocks, predictable). **VWAP** mirrors the U-shaped open/close volume curve. **Implementation Shortfall (IS)** front-loads against arrival price at the Almgren-Chriss cost trough. **POV** tracks a fixed % of live tape.
- **Smart Order Routing (SOR):** Essential in fragmented US equities (~16 lit venues + dark pools under Reg NMS) to balance price, maker-taker rebates, fill probability, and queue priority; minimal in India, where NSE dominates without a cross-venue NBBO.

### HFT Strategy Taxonomy

| Strategy | Edge Mechanism | Primary Risk | Key Players / Venues |
|---|---|---|---|
| **Market Making** | Bid-ask spread + rebates | Adverse selection, inventory | Citadel Sec, Virtu, Optiver, Jane St |
| **Stat Arb** | Mean reversion `P_A − β·P_B` | Regime break, crowded unwind | HRT, Jump, Tower, quant funds |
| **Latency Arb** | Cross-venue speed lead-lag | Arms-race capex, speed bumps | Microwave/FPGA desks (CME–NJ) |
| **ETF / Index Arb** | AP creation/redemption vs NAV | Basket leg / tracking drift | Jane Street, Optiver, SIG |

### Passive Market Making & Avellaneda-Stoikov Skew

Electronic market makers continuously post bids and asks across thousands of names, aiming to close **flat** (`q = 0`). To survive **adverse selection** (informed traders picking off stale quotes), makers rely on sub-microsecond cancels triggered by correlated index futures, thinning size when Volume-Synchronized Probability of Informed Trading (**VPIN**) toxicity spikes, and **inventory skew**.

The **Avellaneda-Stoikov** model anchors quoting around a **reservation (indifference) price `r`** and optimal total spread `δ_bid + δ_ask`:

```text
  r  =  s - q · γ · σ² · (T - t)
  δ_bid + δ_ask  =  γ · σ² · (T - t) + (2/γ) · ln(1 + γ/k)

  s = mid-price   q = inventory (+long/-short)   γ = risk
  σ² = variance   T-t = time left   k = arrival decay
```

**Worked numeric trace:** Take mid `s = 100.00`, risk aversion `γ = 0.1`, variance `σ² = 0.04`, remaining time `T − t = 0.5`, and base half-spread `0.02`:
- **Flat (`q = 0`):** `r = 100.00` → symmetric `BID 99.98 / ASK 100.02`.
- **Long (`q = +5`):** `r = 100.00 − 5 × 0.1 × 0.04 × 0.5 = 99.99` → quotes skew down by `$0.01` to `BID 99.97 / ASK 100.01`, deterring more buys while pricing the ask aggressively to offload inventory back to zero.

```text
  Flat (q = 0):  BID 99.98 ◄── [s=100.00] ──► ASK 100.02
  Long (q = +5): BID 99.97 ◄── [r= 99.99] ──► ASK 100.01
                 (shy to buy)                 (eager sell)
```

### Arbitrage, Predation, Speed Bumps & Regulation

- **ETF & Index Arbitrage:** If an ETF prints `100.10` versus a `100.00` basket Net Asset Value (**NAV**), an **Authorized Participant (AP)** buys the underlying stocks, shorts the ETF, and swaps the basket in-kind for new ETF **creation units** (25,000+ shares), locking `+0.10` and gluing ETFs to NAV.
- **Latency Arbitrage vs IEX Speed Bump:** When CME E-mini futures jump in Aurora, microwave links beat fiber to New Jersey by 4–5 ms to pick off stale equity asks. The Investors Exchange (**IEX**) countered with physics: routing every order through a **350-microsecond speed bump** (a 38-mile fiber coil in Weehawken, NJ) so IEX can re-price resting pegged orders before latency-arb messages arrive.

```text
  Order ──► [ 38-mile fiber coil = 350 µs ] ──► IEX Engine
            (IEX re-prices resting pegs before arb lands)
```
- **Quote Fading vs Illegal Predation:** Pulling quotes when correlated futures tick is legal risk defence. **Spoofing** and **layering**—placing large fake orders intended for cancellation to move prices (as Navinder Sarao pleaded guilty to doing around the **6 May 2010 Flash Crash**, when the Dow dropped ~9% in minutes as conditional HFT liquidity evaporated)—are illegal and provable via deterministic exchange log replay.
- **SEBI 2025 Retail Algo Framework & HFT Verdict:** SEBI's 2025–26 rules require unique **algo IDs** on all API orders, make brokers risk principals, mandate exchange empanelment for strategy vendors, and exempt only personal scripts under **10 orders/second**. Socially, HFT shrank liquid spreads from eighths of a dollar to **1–2 bps** (benefiting retail), yet created fragile conditional depth and a diminishing-returns latency arms race.

---

## 6. Failure Modes, Traps & 60-Second Cheat Sheet

| Failure Mode / Trap | Root Mechanism | Real-World Precedent / Fix |
|---|---|---|
| **Expiry-Day RMS Lag** | `clients × positions × ticks` spike | June 2024 outages; keep backup broker |
| **Runaway Algo Deploy** | Partial deploy + no kill switch | Knight Capital (−$440M / 45m); 15c3-5 |
| **Passive Limit Pick-Off** | Slow limit hit by informed flow | Don't race FPGAs from home; use patience |
| **Correlation Blow-Up** | Broken spread offset / crowding | Einar Aas (€114M CCP); 2007 quant quake |
| **Short-Delivery Fail** | Uncovered sale into T+1 pay-in | Buy-in ±20% or punitive +20% close-out |
| **Illusory Book Depth** | Conditional quotes pull on shock | 2010 Flash Crash; LULD & circuit halts |

### 60-Second Quick Recall

```text
  BROKER:   OMS (legal?) → RMS (SPAN+ELM, VaR+ELM, MTM)
            Custody = NSDL/CDSL/DTC; 50:50 cash pledge
  EXCHANGE: Gateways → Sequencer (WAL) → 1-thread Engine
            Fairness = multicast + equidistant fiber
  CLEARING: Novation → Multilateral Netting (90-98%)
            DvP (T+1) + Waterfall (1→2→CCP→pool→calls)
  HFT/ALGO: Exec = min(impact+timing); MM = A-S skew r
            r = s - q·γ·σ²·(T-t) | IEX = 350µs coil
```

- **Broker economics:** India bans PFOF (revenue = ₹20/order F&O + float + MTF); US zero-comm relies on PFOF wholesalers.
- **Exchange brakes:** Throttle/OTR → Pre-trade filters → Kill switch → LULD / daily bands → Index halts (US 7/13/20%, India 10/15/20%).
- **Clearing core:** Initial margin (SPAN 16-grid / 99% VaR + ELM) covers tomorrow; nightly Variation Margin zeroes today; CCP skin-in-the-game burns before survivors.
- **Strategy edge:** Market makers capture spread on uninformed flow while defending against adverse selection via cancel speed, VPIN thinning, and Avellaneda-Stoikov skew.

← [02. Equities, Valuation & Global Venues](02-equities-valuation-and-global-venues.md) · [Index](../README.md) · Next: [04. Futures, Options & Black-Scholes →](../02-derivatives-rates-and-macro/04-futures-options-and-black-scholes.md)
