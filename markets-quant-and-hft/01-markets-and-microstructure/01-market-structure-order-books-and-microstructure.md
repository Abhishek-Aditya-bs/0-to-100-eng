← [Markets, Quant & HFT](../README.md) · Next: [02. Equities, Valuation & Global Venues →](02-equities-valuation-and-global-venues.md)

# 01. Market Structure, Order Books & Microstructure

Every trade you place traverses a distributed stack of brokers, competing venues, deterministic matching engines, and clearing houses where bid-ask spreads, queue priority, and market impact are priced dynamically against information asymmetry.

**Reading time:** ~14 min

---

## 1. The Mental Model: Markets as a Layered Distributed System

Treat "the stock market" like a distributed payment stack: **matching ≠ clearing ≠ settlement**. A trade is *matched* on an exchange or private pool, *guaranteed* by a Central Counterparty (CCP), and *finalized* in a depository ledger on the settlement date.

```text
  [ Retail / Buy-Side Fund ]
              │ order (side, qty, price, TIF)
              ▼
  [ Broker-Dealer ]  (account, margin, risk, smart router)
              │
     ┌────────┼─────────────┐
     ▼        ▼             ▼
  [ Lit ]  [ Dark / ATS ] [ OTC / RFQ ]   <-- MATCHING
  Exchange  Private Pool   Dealer Desk
     └────────┬─────────────┘
              │ fill report (trade executed)
              ▼
  [ Clearing Corp / CCP ]  (novation, netting, margin)
              │ settlement instruction
              ▼
  [ Depository + Custodian ]  (cash & share transfer, T+1)

  Regulators (SEC/CFTC/FINRA · SEBI/RBI) ring the stack.
```

**Primary vs. secondary markets.** In the *primary market*, issuers raise fresh capital via Initial Public Offerings (IPOs) or bond issuances; cash flows from investors to the company. In the *secondary market*, investors trade existing claims with each other billions of times daily. All order-book, matching, and microstructure mechanics live in the secondary market.

**Buy side vs. sell side.** The *buy side* deploys capital and owns market risk: asset managers and mutual funds (BlackRock, Vanguard, SBI MF), hedge funds, pension funds, insurers, and retail traders. The *sell side* supplies market infrastructure and services for fees and spreads: investment banks (underwriting, M&A), broker-dealers (account custody, routing — e.g., Zerodha, Interactive Brokers), and liquidity-providing market makers (Citadel Securities, Jane Street, Optiver, Jump Trading).

**Post-trade guarantee & settlement.** Once matched, the CCP steps between buyer and seller via *novation*—becoming buyer to every seller and seller to every buyer—nets intraday obligations, and collects collateral margin against member default. Shares exist as electronic entries ("demat") inside depositories (DTC in the US; NSDL and CDSL in India, holding ~215 million demat accounts across both). Both the US (since May 2024) and India (since Jan 2023) settle equities on **T+1** (trade date plus one business day), with India layering an optional same-day **T+0** cycle for the top ~500 stocks.

| Layer | United States | India |
|---|---|---|
| Lit exchanges | NYSE, Nasdaq, Cboe | NSE, BSE |
| Off-exchange | ~40–50% (ATS, wholesalers) | Minimal (lit-dominated) |
| Regulators | SEC/FINRA (eq), CFTC (fut) | SEBI (eq/F&O), RBI (FX/G-sec) |
| CCP & Depo | NSCC & DTC (DTCC) | NSE Clearing/ICCL · NSDL/CDSL |

---

## 2. Venues, Fragmentation & Fee Economics

Modern equities trade across three venue archetypes with starkly different transparency and credit profiles:

- **Lit exchanges** (NYSE, Nasdaq, NSE, BSE) publish resting Limit Order Books (LOBs) pre-trade, driving public price discovery.
- **Dark pools & Alternative Trading Systems (ATS)** match orders with *no pre-trade quotes* and print fills post-trade, letting institutions cross large blocks without signaling size to lit books. Electronic Communication Networks (ECNs) are their older, typically lit electronic-book cousins.
- **Over-The-Counter (OTC) / Upstairs desks** execute bilaterally via phone, chat, or electronic Request-for-Quote (RFQ)—dominant in bonds, Foreign Exchange (FX), swaps, and block equity crosses. Unlike exchange-traded standardized contracts cleared through a CCP, OTC forwards and swaps carry direct bilateral dealer credit risk.

**Liquidity makers vs. takers.** A *maker* posts a resting quote and supplies immediacy; a *taker* crosses the spread to trade now. Exchanges also formalize *Designated Market Makers* (NYSE DMMs, one per stock with continuous quoting and auction duties) and competing *registered market makers* (Nasdaq). In India, mandatory market makers cover SME platforms (NSE Emerge, BSE SME) and illiquid ETFs, while liquid equities and index Futures & Options (F&O) rely on competing proprietary algo firms.

**US fragmentation, Reg NMS & PFOF vs. India's lit book.** Roughly **40–50%** of US equity volume executes off-exchange via dark pools and retail wholesalers. Under US **Regulation National Market System (Reg NMS)**, the **National Best Bid and Offer (NBBO)** stitches the best lit bid and ask across all exchanges; **Rule 611 (Order Protection Rule)** bans executing worse than a protected NBBO quote ("trade-through"), except via **Intermarket Sweep Orders (ISOs)** that simultaneously sweep multiple venues. Retail brokers often route orders to off-exchange wholesalers under **Payment for Order Flow (PFOF)**: wholesalers pay fractions of a cent per share for uninformed retail flow, internalize it, and give retail modest price improvement inside the NBBO—while avoiding toxic institutional flow on lit exchanges.

India takes the opposite path: equities and options concentrate overwhelmingly on lit NSE/BSE books with no retail dark-pool or PFOF ecosystem. That lit concentration still exhibits steep professional-vs-retail asymmetry: a SEBI study found **~91% of individual Indian F&O traders lost money in FY25** (net retail losses ~₹1.05 lakh crore, up ~41% YoY), while proprietary desks and Foreign Portfolio Investors (FPIs) captured the gains.

| Fee Model | Pricing Structure | Venue Examples & Impact |
|---|---|---|
| **Maker-Taker** | Taker pays fee; maker earns rebate | Nasdaq: $0.0030 take cap (Rule 610), ≤$0.00305 rebate |
| **Inverted** | Maker pays fee; taker earns rebate | Cboe EDGA / Nasdaq BX; boosts queue jump & fill speed |
| **Flat Fee** | Identical fee for maker & taker | NSE/BSE: ~₹2.97/₹1L (~0.003%) + STT; no rebate arb |

*(US regulatory note: SEC Reg NMS amendments cutting the access-fee cap from $0.0030 to $0.0010/share and adding a $0.005 half-penny tick for tight-spread names were deferred to Nov 2026. India's flat fee follows SEBI's Oct 2024 "true-to-label" rule, stacked atop Securities Transaction Tax (STT) of 0.1% per delivery side and 0.025% on intraday sells.)*

---

## 3. Orders, Limit Order Books & Walking the Book

An exchange's **Central Limit Order Book (CLOB)** consists of two opposing priority queues: bids sorted high-to-low (max-heap) and asks sorted low-to-high (min-heap). Market data feeds expose three granularity tiers:

- **Level 1 (Top of Book / BBO):** Best bid price/size and best ask price/size.
- **Level 2 (Market-By-Price / MBP):** Aggregated total resting quantity at every price level (the depth ladder).
- **Level 3 (Market-By-Order / MBO):** Every individual resting order ID, size, and timestamp—exposing exact queue position.

```text
  L2 DEPTH LADDER (MBP)         L3 QUEUE AT BEST (MBO)
  ASK  50.40 │ ████ 200
  ASK  50.30 │ ███  150
  ASK  50.25 │ ██   100  <-- BBO  [#1:60][#2:40]  (FIFO)
  -----------+-SPREAD = 0.05 (Mid = 50.225)-------------
  BID  50.20 │ ████ 300  <-- BBO  [#1:120][#2:180] (FIFO)
  BID  50.10 │ ██████ 500
  BID  50.05 │ ███  250
```

**Core definitions.** `Spread = Ask − Bid` (the immediate round-trip cost); `Mid = (Bid + Ask) ÷ 2` (reference fair value); `Last` is merely the most recent historical trade print—never a guaranteed execution price.

### 3.1 Order Types & Time-in-Force Matrix

Every order specifies a **price condition** (how aggressive) and a **time/visibility condition** (how long it lives and what it reveals):

| Order Type | Price / Trigger | Time / Visibility | Use Case & Primary Trap |
|---|---|---|---|
| **Market** | No cap; crosses book | Immediate fill | Guarantees fill; thin-book slippage |
| **Limit** | Cap (buy ≤ P, sell ≥ P) | DAY / GTC | Guarantees price; risks zero fill |
| **Marketable Limit** | Priced at/through BBO | Immediate + cap | Pro default: speed with guardrail |
| **IOC / FOK** | Usually limit | Fill now, kill rest | IOC allows partial; FOK all-or-none |
| **Post-Only** | Limit (maker-only) | Rejects if crosses | Captures maker rebate; zero take fee |
| **Iceberg / Reserve** | Limit / SL-Limit | Shows tip only | NSE ≥10% tip, ≤50 legs; loses queue |
| **Hidden / Pegged** | Non-displayed / Mid | Tracks NBBO mid | Hides intent; loses priority to lit |
| **Stop / Stop-Limit** | Fires at trigger px | Dormant until hit | Gap slippage (Mkt) vs no fill (Lmt) |
| **MOC / LOC** | Closing cross px | Cutoff 3:50–58 ET | Benchmark fill; wide imbalance risk |

*(India nuance: NSE/BSE natively support only `DAY` and `IOC`; "Good-Til-Cancelled (GTC)" / "Good-Till-Triggered (GTT)" are simulated on broker servers. Stop orders also carry a classic **direction trap**: a stop-loss on a long is a sell stop below market, while protecting a short requires a buy stop above market.)*

### 3.2 Walking the Book & Liquidity Dimensions

An aggressive order sweeps the opposite book level by level until filled or stopped by its limit. Using the ladder above (`Mid = 50.225`, `BBO = 50.20 / 50.25`):

```text
  Order A: BUY 250 @ MARKET
    Step 1: Take 100 @ 50.25  (best ask emptied)
    Step 2: Take 150 @ 50.30  (level cleared)
    Avg Fill = (100×50.25 + 150×50.30) ÷ 250 = 50.28
    Slippage vs Mid = (50.28 − 50.225) × 250 = $13.75

  Order B: BUY 250 LIMIT @ 50.25  (Marketable Limit)
    Step 1: Take 100 @ 50.25
    Step 2: 50.30 > 50.25 → STOP; 150 rests as new BID!
```

Viewed sideways as a **depth chart** (cumulative resting size as you walk away from mid), the shape *is* the book's liquidity profile:

```text
  Cum.Qty
   1500 │                         ╭── Asks (steep = thin,
   1000 │                     ╭───╯   price jumps fast)
    500 │  Bids ──╮       ╭───╯
      0 └─────────┴───────┴──────────────────► Price
         flat/deep  spread   (shallow = high slippage)
```

True liquidity is never just the screen spread; microstructure measures three distinct dimensions: **Tightness** (narrow bid-ask spread for small size), **Depth** (size resting at each level before price moves), and **Resiliency** (how fast makers refill the book after a sweep). Tightness without depth is a retail trap—a 1-cent spread with 100 shares at touch collapses on a 5,000-share market order.

---

## 4. Matching Engine Semantics & Call Auctions

A matching engine is a **single-threaded, deterministic event loop** sharded by symbol. Rather than locking a shared book across threads, exchanges funnel every incoming packet through a hardware/software sequencer into one strictly ordered log:

```text
  Members ──► [ Sequencer ]  (assigns monotonic seq #)
                   │ single ordered stream per symbol
                   ▼
  [ Receive ] → [ Validate ] → [ Match ] → [ Publish ]
    decode       tick/lot/      update       private fills
    binary       band/risk      LOB state    + public feed
```

**Determinism as fairness.** Replaying the append-only sequenced message log reproduces byte-identical books and trades across primary engines, hot-standby disaster-recovery replicas, and regulatory audits. Real engines ban wall-clock reads and floating-point drift inside matching, using fixed-point integer prices. For the C++ zero-allocation intrusive-list LOB, cache-line layout, and matching-engine implementation details, see [HFT & Low-Latency Ch 03](../../hft-low-latency/03-limit-order-book-and-matching-engine.md).

### 4.1 Priority Rules, Queue Value & Self-Trade Prevention

- **Price-Time Priority (FIFO):** Dominant across equities (NYSE, Nasdaq, NSE, BSE). Better price wins first; ties at the same price fill earliest-sequence-first. Trades always print at the **resting maker's price**, granting price improvement to an aggressive taker:

```text
  while O.qty > 0 and best_ask <= O.limit:
      maker = front(ask_queue[best_ask])
      fill  = min(O.qty, maker.qty)
      emit_trade(px=maker.price, qty=fill)
      O.qty -= fill;  maker.qty -= fill
      if maker.qty == 0: pop_front(ask_queue[best_ask])
  if O.qty > 0 and O.tif not in (IOC, FOK): rest(O)
```
- **Modify semantics & cancel traffic:** Partial fills keep your front-of-queue spot. **Reducing quantity** preserves priority, whereas **changing price or increasing quantity** pushes you to the back of the queue (identical to cancel-and-replace). Because front-of-queue fills early before adverse price moves, HFT firms constantly cancel stale quotes and race for new levels—making **cancels ~90% of exchange message traffic**.
- **Pro-Rata Matching:** Common on short-term interest-rate futures (e.g., CME SOFR) and several US equity-options venues. Fills allocate *proportionally to resting order size* (`Fillᵢ = OrderQtyᵢ ÷ TotalLevelQty × IncomingQty`), ignoring arrival time. Pro-rata replaces the latency arms race with a **size-posting race**, often encouraging oversizing.
- **Self-Trade Prevention (STP):** Prevents a firm's own aggressive order from crossing its resting quote (illegal wash trading + wasted fees). Exchanges enforce configurable STP modes: cancel-newest (aggressor), cancel-oldest (resting), cancel-both, or decrement-and-cancel.

### 4.2 Opening, Closing & Volatility Call Auctions

When order flow is lumpy—at the open, the official close, or after a circuit-breaker halt—continuous matching would print erratic prices. Exchanges pause continuous matching and run a **call auction**: collect orders over a window, compute cumulative buy demand (`≥ P`) and cumulative sell supply (`≤ P`), and uncross every eligible order at the single price maximizing `Executable = min(Cum.Buy, Cum.Sell)`:

```text
  Price │ Bid  │ Ask  │ Cum.Buy(≥P) │ Cum.Sell(≤P) │ Match
  ──────┼──────┼──────┼─────────────┼──────────────┼──────
   101  │ 100  │ 500  │     100     │      900     │  100
   100  │ 300  │ 250  │     400     │      400     │  400*
    99  │ 400  │ 150  │     800     │      150     │  150
  *Uncrossing price = 100 (max volume 400; 0 imbalance)
```

If two prices tie on maximum volume, exchanges break ties by **minimum unmatched imbalance**, then **closest to previous close or pre-open midpoint**.

- **Real-world auctions:** NSE/BSE run an equity pre-open call auction (`9:00–9:15 IST`, random buffer after `9:08`) and launched an F&O pre-open call auction in Dec 2025. US closing crosses (NYSE/Nasdaq) are the day's highest-volume liquidity events, publishing Net Order Imbalance Indicators (NOII) from `3:50 pm ET`.
- **Volatility halts:** US **Limit Up-Limit Down (LULD)** wraps stocks in ±5% (Tier 1) or ±10% (Tier 2) bands around a 5-minute reference price (doubled near open/close); 15 seconds in a limit state triggers a 5-minute trading pause followed by a reopening auction. India uses static daily circuit bands (2/5/10/20%) for cash stocks and dynamic ±10% flexing bands for F&O names.

### 4.3 Discrete Grids, Tick Economics & Rate Throttles

Validation rejects orders violating four exchange constraints: **Tick size** (NSE: ₹0.01 below ₹250, ₹0.05 at/above ₹250; US: $0.01, with $0.005 pending Nov 2026), **Lot size** (1 share in equities; fixed contract multipliers in F&O), **Price bands**, and **Freeze quantity** (NSE single-order fat-finger caps: e.g., 1,800 Nifty or 900 Bank Nifty contracts).

**Why tick size sets the game:** A *coarse* tick packs large queues onto few price levels, making FIFO queue position enormously valuable and fueling latency races. A *fine* tick lets traders penny-jump ahead by one tick cheaply, favoring price aggression over queue tenure.

To stop "quote stuffing" from saturating single-threaded engines, exchanges enforce **Order-to-Trade Ratios (`OTR = Total Orders ÷ Trades`)** and throttles. NSE levies per-slab OTR penalties (exempting quotes within ±0.75% of Last Traded Price (LTP) in cash/futures and ±40% or ±₹20 in options) and imposes a 15-minute next-open cooling-off ban for chronic offenders (`OTR ≥ 2,000` on 3 days in 30). In the US, **SEC Rule 15c3-5 (Market Access Rule)** mandates pre-trade broker risk collars and exchange port message throttles.

---

## 5. Microstructure Economics, Toxicity & Execution Science

The bid-ask spread is not an exchange fee—it is the **price of immediacy** quoted by a market maker managing three distinct risks:

```text
  ASK ──┬─────────────────────────────────────────────
        │ ▓ Adverse Selection  (taker knows more)
        │ ▒ Inventory Holding  (unwanted directional risk)
  MID ──┤ ░ Order Processing   (fees, tech, fixed floor)
  BID ──┴─────────────────────────────────────────────
```

### 5.1 Adverse Selection, Glosten-Milgrom & Kyle's Lambda

Order processing is tiny in electronic markets, and inventory risk is manageable via skewing. **Adverse selection** is the core economic engine:

- **Glosten & Milgrom (1985):** Market makers cannot distinguish uninformed *noise* traders from *informed* traders in advance. The spread must be wide enough that profits from noise flow subsidize losses to informed flow. Every buy shifts the maker's Bayesian fair-value estimate upward; every sell shifts it downward.
- **Copeland & Galai's free-option framing:** A resting bid is a **put option** you wrote for free; a resting ask is a **call option**, with the half-spread as the option premium. Market making therefore has a **short-gamma** payoff (many small wins, rare large left-tail losses when picked off), whereas **latency arbitrage** taking stale quotes has a **long-gamma** payoff (many small misses, occasional large wins).
- **Kyle (1985) & Kyle's Lambda (`λ`):** An informed trader with private alpha hides it by slicing orders over time against noise flow (`σ_u`), making price discovery gradual. Price moves linearly with net signed order flow: `ΔP = λ · Q_net`, where `λ` (Kyle's Lambda) measures **illiquidity / adverse-selection intensity**—higher `λ` means every signed share moves price further.

**The five defenses against adverse selection:** (1) **Speed** (cancel stale options before exercise), (2) **Wider spreads**, (3) **Smaller displayed size**, (4) **Leading-instrument fair value** (reprice options/ETFs immediately when index futures move—eliminating stale-quote losses), and (5) **Flow selection** (quoting or internalizing uninformed retail flow via PFOF).

| Strategy Archetype | Role & Revenue Source | P&L Shape & Core Fear |
|---|---|---|
| **Passive Market Making** | Provides liquidity; earns spread | **Short gamma** (small wins, tail hits); fears informed flow |
| **Latency Arbitrage** | Takes liquidity; snipes stale quotes | **Long gamma** (small misses, big hits); fears being #2 |

### 5.2 Inventory Skewing, OBI & Microprice

When three sellers hit a maker's bid, the maker holds unwanted long inventory `q > 0`. **Avellaneda & Stoikov (2008)** formalize the optimal **reservation price** `r` (indifference center around which the maker quotes):

```text
  r = mid − q · γ · σ² · (T − t)
```

where `γ` is risk aversion, `σ` is volatility, and `(T − t)` is remaining horizon. If you are **long 5,000 shares** (`q > 0`) and mid has not moved, `r < mid`: you **skew both bid and ask down** to attract buyers to take your shares and deter more sellers.

**Order Book Imbalance (OBI) & Microprice.** The unweighted mid ignores lopsided top-of-book depth. When bid size towers over ask size (`Q_bid ≫ Q_ask`), upward pressure is imminent. Quant desks weight the opposite price by each side's depth:

```text
  OBI     = (Q_bid − Q_ask) ÷ (Q_bid + Q_ask)   ∈ [-1, +1]
  P_micro = (Q_bid·P_ask + Q_ask·P_bid) ÷ (Q_bid + Q_ask)

  Example: Bid 100.00 × 900, Ask 100.02 × 100 (Mid 100.01)
    OBI     = (900 − 100) ÷ 1000 = +0.80  (heavy buy wall)
    P_micro = (900×100.02 + 100×100.00) ÷ 1000 = 100.018
```

Notice `P_micro = 100.018` leans sharply toward the thin `100.02` ask—a far cleaner short-horizon fair-value predictor than the static `100.01` mid.

### 5.3 Spread Diagnostics, Markouts & Toxic Flow (VPIN)

To measure whether a strategy is earning spread or getting picked off, desks compute direction-signed (`d = +1` buy, `−1` sell) spread metrics and **markouts** (post-trade mid drift over horizon `τ`, e.g., 100 ms to 5 min):

```text
  Effective Spread = 2 · d · (P_fill − Mid₀)
  Realized Spread  = 2 · d · (P_fill − Mid_τ)
  Adverse Sel.     = Effective − Realized
                   = 2 · d · (Mid_τ − Mid₀)

  Worked trace (Quoted 0.04, Mid₀ = 100.00):
    Buy @ 100.01 (improved); 5m later Mid = 100.03
    Effective = 2×(100.01 − 100.00) = +0.02 (< 0.04)
    Realized  = 2×(100.01 − 100.03) = −0.04 (loss)
    Maker 5m markout = −0.02/sh → picked off!
```

A market maker showing positive gross spread capture alongside **consistently negative markouts** is trading against **toxic flow**—order streams heavily skewed toward informed traders. Quants monitor stream toxicity using metrics like **VPIN (Volume-Synchronized Probability of Informed Trading)**, which buckets trades by equal volume rather than clock time to measure buy/sell volume imbalance. When VPIN spikes, makers simultaneously widen spreads, shrink size, skew away, or pull quotes entirely—creating **liquidity holes** and flash-crash air pockets (as seen in the May 2010 US Flash Crash).

### 5.4 Market Impact & The Square-Root Law

Large institutional parent orders ("metaorders") move prices via two distinct components:

```text
  Price
   │          ╭──── Permanent Impact (info leaked; stays)
   │    ╭────╯
   │   ╱ ╲___
   │  ╱      ╲_____ Temporary Impact (depth drained;
   │ ╱              reverts partially as book refills)
  ─┼──────────────────────────────► Time
     ▲ Metaorder execution window
```

Across equities, futures, and FX, realized metaorder impact obeys the empirical **Square-Root Law of Market Impact**:

```text
  Impact (fraction of price)  ≈  Y · σ · √(Q ÷ V)
```

where `Y ∈ [0.5, 1.0]` is a market constant, `σ` is daily volatility, `Q` is parent order shares, and `V` is Average Daily Volume (ADV). Because `√Q` is concave, doubling size raises price impact by only `√2 ≈ 1.41×`, not `2×`—yet total dollar impact still dominates the spread on size:

```text
  Worked $4M Buy: Mid $100, Spread $0.04, ADV = 2,000,000
  Order Q = 40,000 (2% ADV), σ = 2% (0.02), Y = 0.5

  1. Half-spread cost = 0.02 ÷ 100 = 2 bps  →  $800
  2. Impact = 0.5 × 0.02 × √(0.02) = 14.1 bps → $5,657
  3. Total expected execution drag ≈ $6,457 (7× spread!)
```

### 5.5 Execution Algorithms & Almgren-Chriss

To minimize that `$5,657` bill, buy-side desks slice metaorders using algorithmic execution schedules benchmarked to specific price targets:

| Algo / Benchmark | Slicing Rule | Reference Price | Key Strength & Flaw |
|---|---|---|---|
| **TWAP** | Equal slices per time | Time-weighted avg | Simple; ignores U-shaped vol, gameable |
| **VWAP** | Matches intraday vol | `∑(Pᵢ·Vᵢ)÷∑Vᵢ` | Blends into crowd; self-impact flatters |
| **POV** | Fixed % of live vol | Participation rate | Adapts to bursts; uncertain end time |
| **IS / Almgren-Chriss** | Front-loaded optimal | Arrival mid `P₀` | True P&L cost; balances impact vs risk |

**Why Implementation Shortfall (IS) is the honest benchmark.** `IS = (AvgFill − ArrivalMid) × FilledQty + OpportunityCost(Unfilled)`. You can easily "beat VWAP" on a rallying day while losing 50 bps against the price at which your portfolio manager made the decision—and your own buying pushes VWAP upward toward your fills. **Almgren & Chriss (2000)** solved optimal IS scheduling as a mean-variance optimization minimizing `E[Impact Cost] + λ_risk · Var[Timing Risk]`: trading slowly cuts temporary impact but exposes you to drift volatility (`σ²·T`), while trading fast locks in impact. Higher volatility or higher risk aversion (`λ_risk`) shifts the optimal trajectory toward faster, front-loaded execution.

---

## 6. Failure Modes, Traps & 60-Second Cheat Sheet

| Failure Mode / Trap | Root Microstructure Cause | Operational Fix |
|---|---|---|
| Market order blows out fill | Tight BBO hid shallow L2 depth | Check L2/ADV; use marketable limit |
| Stop-loss misses or gaps | Stop-limit skips gaps; Mkt slips | Size for volatility; avoid round stops |
| Passive fills always lose | Adverse selection at queue back | Measure markouts; cancel stale quotes |
| Chasing queue via reprice | Price/qty-up modify loses FIFO | Only qty-down keeps spot; avoid churn |
| "Beat VWAP" yet lost money | Market drifted; self-impact bias | Benchmark to Arrival Price (IS) |
| Rebate farming blows up | Short-gamma tail hits toxic flow | Price VPIN/toxicity; hedge via leader |
| Algo banned mid-session | High cancel churn tripped OTR | Budget OTR; enforce Rule 15c3-5 caps |

### 60-Second Cheat Sheet

```text
  Stack:   Match(Venue) ≠ Clear(CCP) ≠ Settle(Depo T+1)
  Spread:  Order Proc + Inventory + Adverse Selection
  LOB:     L1=BBO | L2=MBP depth | L3=MBO FIFO queue
  Modify:  Qty-down keeps spot; price/qty-up → back
  Auction: Max min(Cum.Buy, Cum.Sell); min imbalance
  Skew:    r = mid − q·γ·σ²·(T − t) (long → skew DOWN)
  Micropx: (Q_bid·P_ask + Q_ask·P_bid) ÷ (Q_bid + Q_ask)
  Impact:  I ≈ Y·σ·√(Q ÷ V) (Temp reverts; Perm stays)
  Markout: Effective = Realized + Adverse Selection
  Algos:   IS (Almgren-Chriss) = Impact vs Risk frontier
```

---

← [Markets, Quant & HFT](../README.md) · Next: [02. Equities, Valuation & Global Venues →](02-equities-valuation-and-global-venues.md)
