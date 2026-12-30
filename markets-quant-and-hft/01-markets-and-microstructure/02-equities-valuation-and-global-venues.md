← [01. Market Structure & Microstructure](01-market-structure-order-books-and-microstructure.md) · [Index](../README.md) · Next: [03. Brokers, Exchanges, Clearing & HFT →](03-brokers-exchanges-clearing-and-hft-strategies.md)

# 02. Equities, Valuation & Global Venues (US, India, Global)

A stock ticker is never "what a company is worth"—it is a marginal clearing print shaped by a venue's matching engine, fee schedule, and regulatory plumbing.

**Reading time:** ~14 min

## 1. The Mental Model: Marginal Price Discovery & Sizing

When a screen prints `AAPL $212.40` or `NIFTY 24,150`, separate two different clocks. **Market price** is an observable output of the Limit Order Book (LOB) matching loop; **intrinsic value** is an unobservable estimate of discounted future cash flows.

Price discovery aggregates scattered views via order flow, weighted by capital and conviction. Crucially, markets price at the **margin**: if 1,000 holders value a stock at `100` and stay silent, one eager buyer crossing one eager seller at `131` sets the print to `131`. Market price is a **last-write-wins register**, not a quorum average.

```text
  FAST CLOCK (ms -> days)      SLOW CLOCK (years)
  -----------------------      ------------------
  Order flow & book depth      Free cash flow (FCF)
  News & earnings shocks       Earnings growth rate
  Mechanical flows (index      Discount rate (r_f +
   rebalance, dealer hedge)     equity risk premium)
            |                            |
            v                            v
  +-------------------+        +-------------------+
  |   MARKET PRICE    |  gap   |  INTRINSIC VALUE  |
  | (LOB output, LWW) | <----> | (DCF/DDM estimate)|
  +-------------------+        +-------------------+
   Noise dominates short;       Drift dominates long:
   ΔP ≈ drift + noise           S&P ~10%/yr century avg
```

Benjamin Graham called the fast clock a *voting machine* and the slow clock a *weighing machine*. Volatility gauges like the US **VIX** and **India VIX** (`~12–13` in calm mid-2026 regimes) measure the expected amplitude of fast-clock noise.

This explains the **Efficient Market Hypothesis (EMH)**. Prices reflect past prices/volume (**Weak**), all public data (**Semi-Strong**), or all private data (**Strong**, demonstrably false). Weak-form holds tightly enough that retail chart patterns mostly bleed to the spread.

```text
  STRONG (all info)  ⊃  SEMI-STRONG  ⊃  WEAK (past px)
  ----------------------------------------------------
  Private + insider     Public filings  Charts/volume
  FALSE in practice     Mostly true     Well-supported
```

By the **Grossman-Stiglitz paradox**, markets cannot be *perfectly* efficient—if prices reflected all research for free, nobody would pay to research. Persistent anomalies—**Momentum** (3–12 month behavioral trend continuation) and **Value** (cheap cash-flow multiples outperforming)—survive because arbitrage is risky and capital-constrained. Daily moves look like a random walk, yet retained-earnings **drift** compounds long-term (the S&P 500 averaged `~10%/yr` total return over a century while landing within `10% ± 2%` in only a handful of years).

Per-share price means nothing without share count and capital structure:
- **Market Cap** (`Price × Total Shares`): equity value implied by the marginal print.
- **Free-Float Market Cap** (`Price × Tradable Shares`): excludes locked promoter, founder, and sovereign blocks. Thin float amplifies squeezes—why the Securities and Exchange Board of India (SEBI) mandates a `25%` Minimum Public Shareholding (MPS) for most listed firms.
- **Enterprise Value (EV)** (`Market Cap + Total Debt − Cash`): full takeover cost of the operating business, neutralizing leverage differences.

```text
  Worked Sizing: 1,000 shares (600 promoter locked),
  Price = 50, Debt = 8,000, Cash = 3,000
  --------------------------------------------------
  Market Cap      = 50 × 1,000              = 50,000
  Free-Float Cap  = 50 × 400 (40% float)    = 20,000
  Enterprise Val  = 50,000 + 8,000 − 3,000  = 55,000
```

## 2. Valuation Models: DCF, WACC, Multiples & DDM

Every valuation model rests on **Time Value of Money**: future cash is worth less today due to opportunity cost, risk, and inflation. Compounding grows cash forward by `(1 + r)ᵗ`; **discounting** shrinks future cash flow `CFₜ` to Present Value (`PV = CFₜ ÷ (1 + r)ᵗ`). At `r = 10%`, `1.00` arriving in year 10 is worth just `0.386` today—explaining why long-duration growth stocks drop sharply when interest rates climb.

### 2.1 Discount Rates: CAPM & WACC

The discount rate `r` equals `risk-free rate r_f + risk premium`. Anchor `r_f` to 10-year sovereign yields: `~4.5%` in the US (10Y Treasury, typical equity `r ≈ 8–10%`) versus `~6.8%` in India (10Y Government Security / G-Sec, typical equity `r ≈ 12–14%`). Higher local risk-free rates mechanically lower rupee DCF valuations.

To discount equity cash flows, compute the **Capital Asset Pricing Model (CAPM)** cost of equity: `r_e = r_f + β × (E[R_m] − r_f)`. To discount whole-firm cash flows, blend equity and after-tax debt via the **Weighted Average Cost of Capital (WACC)**:

```text
  WACC = w_e × r_e + w_d × r_d × (1 − Tax_Rate)
         ^^^^^^^^^   ^^^^^^^^^^^^^^^^^^^^^^^^^^
         equity wt   debt wt × after-tax interest
                     (interest is tax-deductible)
```

### 2.2 Discounted Cash Flow (DCF) & Terminal Value Sensitivity

**Discounted Cash Flow (DCF)** projects spendable cash—either **Free Cash Flow to Firm (FCFF)** (`Operating Cash Flow − CapEx`, pre-debt, discounted at WACC → EV, then subtract Net Debt) or **Free Cash Flow to Equity (FCFE)** (post-debt, discounted at `r_e` → equity directly)—over an explicit 3–10 year horizon, plus a Gordon Growth **Terminal Value (TV)** for all cash beyond year `N` (requiring `g < r`, usually pinned to `2–5%` GDP growth):

```text
  Intrinsic Val = Σ [FCFₜ ÷ (1+r)ᵗ] + TV ÷ (1+r)ᴺ
  where      TV = FCF_(N+1) ÷ (r − g)
```

**Worked DCF:** `FCF₀ = ₹100 cr`, `10%/yr` growth for `N = 3` years, perpetual `g = 4%`, `r = 12%`, `50 cr` shares:

```text
  Yr   FCF (₹ cr)   Factor (1.12ᵗ)   PV (₹ cr)
  --   ----------   --------------   ---------
   1      110.0         1.120           98.2
   2      121.0         1.254           96.5
   3      133.1         1.405           94.7
  Explicit Window PV sum              = 289.4

  FCF₄ = 133.1 × 1.04 = 138.4
  TV₃  = 138.4 ÷ (0.12 − 0.04)        = 1,730.5
  PV(TV) = 1,730.5 ÷ 1.405            = 1,231.7

  Total Value = 289.4 + 1,231.7       = 1,521.1 cr
  Fair Value / Share = 1,521.1 ÷ 50   = ₹30.4
```

**The Terminal Value Trap:** **`81%`** (`1,231.7 ÷ 1,521.1`) of fair value sits in the distant tail. Moving `r` and `g` by `±1%` swings fair value by `1.6×` (`₹24.7` to `₹40.0`):

```text
  DCF Sensitivity (₹/share)    g = 3%   g = 4%   g = 5%
  -------------------------    ------   ------   ------
  r = 11%                      ₹31.0    ₹34.8    ₹40.0
  r = 12% (Base)               ₹27.5    ₹30.4    ₹34.2
  r = 13%                      ₹24.7    ₹27.0    ₹29.9
```

Quote every DCF as a **range**, never to the paisa, and enforce a **Margin of Safety** (e.g., buying at `₹22` vs `₹30.4`) as an error budget.

### 2.3 Gordon Growth (DDM) & Relative Multiples

For mature dividend payers (utilities, regulated banks), a zero-window DCF simplifies to the **Gordon Growth / Dividend Discount Model (DDM)**: `P₀ = D₁ ÷ (r − g)`. A utility paying `D₀ = ₹2.00` growing `g = 5%` at `r = 9%` yields `D₁ = ₹2.10` and `P₀ = 2.10 ÷ 0.04 = ₹52.50`. DDM underprices buyback-heavy markets: the S&P 500 yields `~1.07%` (trailing P/E `~25×`, forward `~20.8×`) versus Nifty 50 (`~20.8×` P/E, `~3.07×` P/B, `~1.2%` yield).

Desks sanity-check DCFs against **relative multiples** (plus **P/S** for pre-profit firms):

| Multiple | Formula | Best Use | Primary Trap |
| :--- | :--- | :--- | :--- |
| **P/E** | `Price ÷ EPS` | Profitable peers | Leverage skew; value traps |
| **EV/EBITDA** | `EV ÷ EBITDA` | Cross-leverage M&A | Ignores heavy CapEx burn |
| **P/B** | `Price ÷ Book/sh` | Banks & insurers | Useless on asset-light SaaS |
| **PEG** | `P/E ÷ Growth %` | High-growth tech | Fragile on 1-yr spikes |

**Why EV beats Market Cap:** Two identical factories earning `₹80 cr` EBITDA show different P/Es if one carries heavy debt (interest cuts net income). Applying peer median `11× EV/EBITDA` gives `EV = 11 × ₹80 cr = ₹880 cr`; subtracting `₹80 cr` net debt leaves `₹800 cr` equity (`₹20/sh` across `40 cr` shares)—cleanly separating operations from financing. Treat P/E as an **expectations hurdle**: a `6×` P/E can be a collapsing **value trap**, while `35×` is cheap if growth beats expectations.

## 3. Corporate Actions, Indices & Rebalance Arbitrage

**Corporate actions** re-package ownership or distribute cash while obeying value conservation at `t = 0`: `Wealth = Price × Shares` stays flat unless cash leaves or holders miss an action. Management's *signal* moves the stock, not the bookkeeping.

### 3.1 Dividends, Splits, Rights, Buybacks & Spin-Offs

Cash **dividends** follow four dates. Under T+1 settlement (US and India), **ex-date and record date generally coincide**, so buyers must own shares *before* the ex-date (`cum-dividend`).

```text
  Declaration    Ex-Date (= Record)       Payment Date
       |                 |                      |
       v                 v                      v
  Board sets      Price drops ~div        Cash credited
  amt & date      Cum 200 -> Ex 195       (+5 in pocket)
```

Naive **dividend capture** (buying cum, selling ex) loses to spreads and taxes: US qualified dividends face Long-Term Capital Gains (LTCG) rates, while Indian dividends are taxed at slab rates with `10%` Tax Deducted at Source (TDS) above `₹10,000/yr` per firm. Check **dividend yield** (`Annual Div ÷ Price`) alongside **payout ratio** (`Div ÷ Profit`) to avoid **yield traps** (falling prices inflating yield before a cut).

- **Splits & Indian Bonuses:** A 2-for-1 US split or 1:1 Indian bonus doubles shares and halves price (`100 × 200 = 200 × 100`), zero cash—an optimism signal. **Reverse splits** (1-for-10) lift shares above `$1` delisting rules and typically signal distress.
- **Rights Issues & TERP:** Existing owners get discounted rights to buy new shares, resetting fair value to the **Theoretical Ex-Rights Price (TERP)**. Subscribe or sell the renounceable right—never let it lapse silently:

```text
  1:5 Rights @ 60 on 100 Stock (hold 5 shares = 500)
  --------------------------------------------------
  TERP = (5 × 100 + 1 × 60) ÷ (5 + 1) = 93.33
  Subscribe: 6 × 93.33 − 60 cash      = 500.00 (flat)
  Lapse    : 5 × 93.33                = 466.67 (−33.3)
```
- **Buybacks ("Opt-Out Dividends"):** Open-market US repurchases carry a `1%` corporate excise tax; Indian tender buybacks shifted under Finance Act 2026 from Oct 2024 deemed-dividend taxation back to capital-gains treatment from FY 2026–27. Repurchases boost Earnings Per Share (EPS) but destroy value if done above intrinsic value.
- **Spin-Offs & M&A:** Spin-offs conserve value (`Parent_pre = Parent_post + Spinoff`). Cash buyouts trade slightly below offer price (the **merger-arbitrage spread** pricing regulatory risk); stock deals track `ratio × acquirer price`.

### 3.2 Index Weighting, Divisor Resets & MOC Rebalance Arb

Benchmarks weight constituents three ways, producing opposite index moves on identical stock returns:

```text
  3-Stock Universe: A(P=300, Cap=3k), B(P=100, Cap=20k),
                    C(P=50,  Cap=20k)  [Total Cap = 43k]
  ------------------------------------------------------
  Move           Price-Weighted         Free-Float Cap
  ----           --------------         --------------
  A +10% (tiny)  +6.7% (A = 67% wt!)    +0.7% (A = 7%)
  B +10% (huge)  +2.2% (B = 22% wt)     +4.7% (B = 47%)
```

- **Free-Float Cap-Weighted** (S&P 500, Nifty 50, Sensex 30, TOPIX): weights track tradable cap (`P × float`), self-rebalancing smoothly.
- **Price-Weighted** (Dow 30, Nikkei 225): sums share prices divided by a **divisor**. The Dow divisor sits near `0.162`, so every `$1` move in *any* constituent swings the Dow `~6.2` points. On splits or swaps, providers reset `div_new = div_old × (sum_new ÷ sum_old)`: e.g., `90+60+30 = 180, div = 3 → 60`; after a 3-for-1 split on `90`, `sum_new = 120`, so `div_new = 3 × (120 ÷ 180) = 2.0`, keeping level `60`.
- **Equal-Weight** (`1/N`): trims winners and tops up losers periodically, driving high turnover.

**Rebalance Arbitrage & Closing Imbalances:** Trillions in index funds face strict tracking-error mandates. When S&P 500 (quarterly review; `$22.7B` cap floor) or Nifty 50 / Sensex (semi-annual) announces additions—e.g., Datadog (`~10%` pop) or Workday (`~9%`)—passive funds route massive price-insensitive **Market-on-Close (MOC)** orders into the effective-date closing auction. Arb desks buy announcements, supply liquidity into published MOC imbalances at the close, and fade post-inclusion mean reversion. Exchange-Traded Funds (ETFs) like `SPY` and `NIFTYBEES` stay glued to basket value via Authorized Participant (AP) creation/redemption (covered in Ch 03).

## 4. US & Global Venues: Fragmentation, Reg NMS & Relay

Every market solves three jobs—matching orders, agreeing on a reference price, and settling ownership—using distinct network topologies.

```text
  US (Frag+SIP)       EUROPE (New CTP)    INDIA (Vertical)
  -------------       ----------------    ----------------
  ~16 lit + 50+ dark  LSE/Euronext/Xetra  NSE (dominant)
  + wholesalers/PFOF  + Cboe/MTFs + SIs   + BSE (no PFOF)
          |                   |                   |
          v                   v                   v
    SIP -> NBBO        2026-27 EU/UK       One deep book
    DTCC (T+1)         CTP; ~7% dark cap   NSCCL + T+1/T+0
```

### 4.1 US Fragmentation, SIP Latency & Late-2026 Reg NMS

A single US stock like `AAPL` trades across **`~16` lit exchanges**—NYSE (hybrid floor with Designated Market Makers running opening/closing auctions), Nasdaq (fully electronic), Cboe (`BZX`, `BYX`, `EDGX`, `EDGA`), MEMX, MIAX, LTSE, and **IEX** (a 38-mile fiber coil adding a `350 µs` speed bump against latency arbitrage)—plus **`50+` Alternative Trading Systems (ATS / dark pools)** and off-exchange **wholesalers** (`Citadel Securities`, `Virtu`, `G1` handling `~80%+` of retail flow). Roughly **`40–50%+` of US equity volume** prints off-exchange.

```text
  Exchange Match -> Direct Feed (ITCH) ──(~10 µs)──> HFT
                 -> SIP Consolidator   ──(~200 µs)─> Slow
                                                     Desk
  SIP Latency Arb: HFT sees new NBBO first & picks off
  dark-pool midpoint pegs still referencing stale SIP.
```

**Regulation National Market System (Reg NMS)** unifies these shards via the **Securities Information Processor (SIP)**, which publishes the **National Best Bid and Offer (NBBO)**. Because direct exchange feeds (`ITCH`, `Pillar`, `PITCH`—see [Market Data Protocols](../../hft-low-latency/02-market-data-protocols-itch-ouch-sbe.md)) arrive tens to hundreds of microseconds before the SIP, High-Frequency Trading (HFT) firms exploit **SIP latency arbitrage** against stale quotes.

Zero-commission retail brokers route uninformed orders to wholesalers via **Payment for Order Flow (PFOF)**, receiving fractions of a cent per share while wholesalers typically fill slightly inside the NBBO (reported under SEC Rules 605/606). The SEC withdrew its mandatory retail-auction rule in 2025, keeping PFOF legal.

Settlement moved to **T+1** on May 28, 2024 via the Depository Trust & Clearing Corporation (DTCC: NSCC netting + DTC custody), roughly halving the unsettled collateral exposure behind Robinhood's `$3.7B` NSCC margin call during the Jan 2021 GameStop (GME) T+2 squeeze.

**Late-2026 Reg NMS Overhaul (Live Rollout & Policy Review):**
- **Rule 612 (Half-Penny Ticks):** Adds a **`$0.005`** tick size for tick-constrained stocks (operational rollout pushed to **November 2027**).
- **Rule 610 (Access Fee Cap Cut):** Slashes exchange taker fee caps from **`$0.003`** (30 mils) to **`$0.001`** (10 mils) per share on the same timeline, compressing maker-taker rebate tiers.
- **Market Data Infrastructure (MDI):** Introduces tiered smaller **round lots** for high-priced names (`$250+`) and exposes **odd-lot** best quotes on consolidated data feeds.
- **Rule 611 (Order Protection / No Trade-Throughs):** Currently blocks executing worse than a protected NBBO quote, but sits under active SEC review—in June 2026 the SEC formally proposed rescinding mandatory Rule 611 and 610(e).

**Oversight, Halts & Tax Boundaries:**
- **SEC vs. FINRA:** The SEC writes market rules and polices exchanges; FINRA is the broker-dealer Self-Regulatory Organization (SRO) running off-exchange trade-reporting facilities.
- **MWCB & LULD Halts:** Downside-only **Market-Wide Circuit Breakers (MWCB)** pause trading if the S&P 500 drops `7%` (15m), `13%` (15m), or `20%` (day); single-stock **Limit Up–Limit Down (LULD)** bands (`5%/10%/20%`, doubled in the final 25 min) brake abrupt spikes.
- **Sessions & Tax:** Regular trading runs `09:30–16:00 ET` (extended sessions are thin and wide). Federal capital-gains tax pivots at day 366 (`≤ 1 yr` ordinary `10–37%` vs `> 1 yr` `0/15/20%` + `3.8%` NIIT, plus 30-day wash-sale limits).

### 4.2 Europe (MiFID II), Japan (TSE/BoJ), China & Global Relay

| Region | Core Venues / Engine | Flagship Indices | Signature Quirk |
| :--- | :--- | :--- | :--- |
| **Europe** | LSE `SETS`, Euronext `Optiq`, Xetra | FTSE 100, EURO STOXX | `~7%` dark cap; 2026–27 CTP |
| **Japan** | TSE `Arrowhead` (JPX) | Nikkei 225 vs TOPIX | Lunch break; BoJ carry exit |
| **China** | SSE, SZSE, HKEX | CSI 300, Hang Seng | A/H gap; Stock Connect cap |

- **Europe (Fragmentation & Closing Auctions):** MiFID (2007) abolished national monopolies, splitting volume across Regulated Markets (LSE `SETS`, Euronext's 8-country shared `Optiq` engine, Deutsche Börse Xetra + Eurex, SIX Swiss), Multilateral Trading Facilities (**Cboe Europe**, **Turquoise**, **Aquis**), and bilateral **Systematic Internalisers (SIs)**. Without a historic SIP, Europe relied on vendor feeds until the 2026–2027 EU/UK consolidated tape rollouts (EU equities via EuroCTP; UK bond tape live mid-2026, equities 2027). The MiFIR Review simplified MiFID II's **Double Volume Cap** (`4%` venue / `8%` EU) into a single **`~7%`** market-wide dark cap, while closing auctions now absorb a massive share of daily European volume.
- **Japan (TSE, Nikkei vs. TOPIX & BoJ Carry):** The **Tokyo Stock Exchange (TSE)** runs the ultra-low-latency **Arrowhead** engine with tiered **tick-size tables**, a midday lunch break, and a `15:30 JST` close (extended Nov 2024). Its 2022 **Prime / Standard / Growth** overhaul pressured sub-`1×` P/B firms on capital returns. Watch **Nikkei 225 vs. TOPIX**: price-weighted Nikkei (divisor `~29.8` + Price Adjustment Factors) weights Fast Retailing (`~¥80,000/sh`, `~¥25T` cap) at `~6.5%` versus bigger Toyota (`~¥2,800/sh`, `~¥36T` cap) at `~1.2%`, while cap-weighted TOPIX reflects firm size. After exiting negative rates (`-0.1%`), Yield Curve Control (YCC), and ETF buying (`~7%` of equities) in March 2024, the **Bank of Japan (BoJ)** hiked toward `~1.0%` by 2026—triggering violent **Yen carry trade** unwinds (seen in the Aug 2024 `-12%` Nikkei plunge).
- **China & Depositary Receipts:** Mainland **A-shares** (Shanghai/Shenzhen, RMB) and Hong Kong **H-shares** (HKEX, HKD) trade the same issuer at divergent prices behind capital controls; **Stock Connect** bridges them via Hong Kong (`~RMB 52B` daily quota). Cross-border **American/Global Depositary Receipts (ADRs/GDRs)** wrap foreign stocks in USD/EUR—always decompose `ADR move = local stock + FX + time-zone gap` and check the **share ratio** (e.g., `1 GDR = 10 shares`).

Global equity liquidity hands off continuously across time zones like an on-call rotation:

```text
  GMT:   00   03   06   09   12   15   18   21   24
  TOKYO  [====|====]            (00-06 GMT, lunch gap)
  LONDON               [===========]    (08-16:30 GMT)
  NY                          [===========] (14:30-21)
                              ^^^^^
                     LDN-NY Overlap = Peak Liquidity
```

## 5. Indian Markets: Vertical Stack & Late-2026 SEBI Overhaul

India avoided horizontal fragmentation by concentrating liquidity into a vertical stack under one regulator (**SEBI**). Regular sessions run `09:15–15:30 IST` (pre-open `09:00–09:15`); **GIFT City IFSC** (`NSE IX` / `India INX`, under IFSCA) lists USD contracts with near-24-hour sessions.

```text
  CLIENT -> BROKER (No PFOF; Groww / Zerodha / Angel One)
                 |
                 v  Direct exchange routing
  +----------------------------------------------------+
  | NSE (dominant; Nifty Tue) | BSE (Sensex Thu)       |
  +----------------------------------------------------+
                 |  Novation & margining
                 v
  +----------------------------------------------------+
  | NSE Clearing (NSCCL) / ICCL  ->  NSDL / CDSL demat |
  | Cash: T+1 default + optional T+0 (top 500 stocks)  |
  +----------------------------------------------------+
```

Shares sit in investor **demat** accounts at **NSDL** or **CDSL**, never on the broker's balance sheet.

### 5.1 NSE/BSE Architecture, Colocation & Algo Compliance

India accounts for over two-thirds of global equity index-option contract volume, pitting huge short-dated retail flow against domestic and global market makers (`Graviton`, `Quadeye`, `AlphaGrep`, `Jump`, `Optiver`, `Citadel Securities`, `HRT`). Four infrastructure realities govern trading systems:

- **TBT Feeds & Colo Fairness:** Colocated servers beside NSE/BSE matching engines subscribe to raw **Tick-by-Tick (TBT)** UDP multicast (`MTBT`) order feeds rather than coarser **snapshot** feeds (see [Clock Sync & HW Timestamping](../../hft-low-latency/04-clock-sync-white-rabbit-and-hw-timestamping.md)). NSE enforces strict cable-length equalization, audited rack access, and regulated TBT entitlements.
- **Coarse Tick & Order-to-Trade Ratio (OTR):** A **`₹0.05`** tick across most equities and index options makes **FIFO queue position** hugely valuable. Because NSE/BSE levy **OTR penalties** on excess order messages per fill, HFT desks optimize quote freshness against message fees rather than cancelling recklessly.
- **Settlement Leadership:** India completed **T+1** cash-equity settlement in Jan 2023 and operates an **optional T+0** (same-day) cycle across the **top 500 stocks** on NSE and BSE. Index derivatives cash-settle; stock F&O physically settles.
- **Retail Algo Compliance (2025–2026):** SEBI mandates exchange registration, unique **Algo IDs**, static-IP controls, and broker order-rate throttles for retail API algos, separating white-box from black-box execution logic.

### 5.2 Late-2026 SEBI F&O Overhaul & Statutory Cost Stack

Following SEBI studies showing **`~91–93%` of individual F&O traders lose money** (`₹1.05 lakh crore` net retail loss in FY25, `~₹1.1 lakh` per trader) and heightened expiry surveillance—highlighted by SEBI's July 2025 interim order against **Jane Street** (`~₹4,844 cr` escrowed over alleged Bank Nifty expiry manipulation prior to conditional access restoration and an expanded probe)—SEBI enacted a landmark 2025–2026 overhaul:

| SEBI 2025–26 Reform | Exact Late-2026 Rule | Market Impact |
| :--- | :--- | :--- |
| **Contract Floor** | `₹15–20 lakh` notional; Nifty lot **`65`** | Raises ticket size per lot |
| **Weekly Expiries** | 1/exch: **NSE Nifty Tue**, **BSE Sensex Thu** | BankNifty/Fin/MidCP monthly only |
| **Expiry Settlement** | **30-min VWAP** (`15:00–15:30 IST`) | Blunts close-print pinning |
| **Margin & Premium** | Upfront buyer prem; no exp cal-spread | Plus `+2%` ELM on short expiry |
| **Position Limits** | Delta-equivalent (**`FutEq`**) intraday OI | Deep OTM lots stop skewing OI |
| **STT Hike (2026)** | **`0.05%`** futures sale; **`0.15%`** opt sale | Taxes high-turnover F&O churn |

```text
  SEBI EXPIRY RATIONALIZATION (Late 2026)
  ----------------------------------------------------
  Weekly  : NSE Nifty 50 (Tue) | BSE Sensex (Thu)
  Monthly : Bank Nifty, FinNifty, MidCPNifty only
  Settle  : 30-min VWAP (15:00-15:30 IST) + +2% ELM
```

**Delta-equivalent (`FutEq`) Open Interest** replaces naive gross contract limits so millions of `0.02`-delta far out-of-the-money (OTM) lottery options cannot distort directional risk limits. Meanwhile, **explicit statutory levies** dominate Indian P&L: above a flat `₹20` discount broker (`Groww`, `Zerodha`, `Angel One`), traders pay **Securities Transaction Tax (STT)** (`0.1%` delivery both sides; `0.025%` intraday sell; **`0.05%`** futures sell; **`0.15%`** options sell premium and exercise), **stamp duty** (buy side: `0.002%` futures, `0.003%` options), exchange turnover fees, SEBI fee (`₹10/cr`), and **`18%` GST** on `(brokerage + exchange + SEBI)`.

```text
  1-Lot Nifty Opt Trade (Qty 65, Buy ₹100 -> Sell ₹120)
  Gross P&L: (120 − 100) × 65            = +₹1,300.0
  Brokerage (₹20 × 2)                    =  −₹40.0
  STT (0.15% × ₹7,800 sell turnover)     =  −₹11.7
  Exch + Stamp + SEBI + 18% GST on svcs  =  −₹13.3
  --------------------------------------------------
  Net P&L = +₹1,235.0  (~₹65 friction EVERY round trip)
```

Surveillance is equally prescriptive: **symmetric** index circuit breakers (`10% / 15% / 20%` up or down on Nifty/Sensex), per-stock bands (`2/5/10/20%`, flexed dynamically for F&O stocks), and graded **Additional/Graded Surveillance Measures (ASM/GSM)** imposing `100%` margins or periodic call auctions on suspicious stocks.

## 6. Failure Modes, Traps & 60-Second Cheat Sheet

| Failure Mode | Root Mechanism | P&L Impact | Engineering / Trading Fix |
| :--- | :--- | :--- | :--- |
| **DCF False Precision** | `~80%` value in `TV ÷ (r−g)` | `±1%` `r`/`g` = `1.6×` error | Quote `r×g` grid; enforce Margin of Safety |
| **Dividend / Rights Leak** | Ex-date drop; lapsed rights | Tax drag or `~6–10%` dilution | Never chase cum-div; sell/subscribe rights |
| **Index Misread** | Price-wt Dow/Nikkei skew | False broad-market read | Track S&P 500, Nifty 50, TOPIX breadth |
| **Stale SIP / Thin Book** | SIP lag; extended hours | Picked off by direct feeds | Quote off direct ITCH/TBT; widen after-hrs |
| **India Friction Blindness** | `0.15%` opt STT + OTR fees | Strategy alpha turns negative | Model STT/GST + OTR penalty in backtester |
| **ADR / Carry Blowup** | Unhedged FX + leverage | Stock up, USD/JPY PnL red | Decompose `ADR = local + FX + gap`; cap lev |

### 60-Second Cheat Sheet

```text
  VALUATION   PV = CF/(1+r)^t | TV = FCF_(N+1)/(r−g) (g<r)
              EV = Cap + Debt − Cash (neutral to leverage)
              r_f(2026): US ~4.5% | IN ~6.8% -> higher r
  ACTIONS     Wealth = P×N conserved; ex-date drops ~div
              TERP = (N_old×P + N_new×P_iss)/(N_old+N_new)
              Divisor reset: div_new = div_old×(sum2/sum1)
  US (2026)   ~16 lit + 50+ dark; 40-50%+ off-exch; PFOF
              T+1 live; Reg NMS: $0.005 tick & $0.001 cap
              (Nov 2027), MDI odd-lots, R611 under review
  INDIA (26)  NSE/BSE vertical; no PFOF; T+1 (+opt T+0)
              SEBI F&O: ₹15-20L (Nifty 65), 1 wkly/exch
              (Nifty Tue / Sensex Thu), 30m VWAP settle,
              upfront prem, FutEq OI, STT 0.05%/0.15%
  GLOBAL      EU: MiFID II ~7% dark cap, 2026-27 CTP tape
              JP: Arrowhead, TOPIX>Nikkei, BoJ ~1% carry
              Relay: Tokyo -> London ==overlap== NY
```

← [01. Market Structure & Microstructure](01-market-structure-order-books-and-microstructure.md) · [Index](../README.md) · Next: [03. Brokers, Exchanges, Clearing & HFT →](03-brokers-exchanges-clearing-and-hft-strategies.md)
