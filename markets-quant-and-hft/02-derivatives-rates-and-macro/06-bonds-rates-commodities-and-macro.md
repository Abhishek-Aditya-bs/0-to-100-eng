← [05. The Greeks, Volatility & FX Derivatives](05-the-greeks-volatility-and-fx-derivatives.md) · [Index](../README.md) · Next: [07. Quant Probability, Statistics & Alpha Signals →](../03-quant-math-engineering-and-interviews/07-quant-probability-statistics-and-alpha-signals.md)

# 06. Bonds, Yield Curves, Commodities & Macro

One overnight policy rate set by a central bank anchors the discount curve `DF(t)`, which reprices every bond, swap, commodity carry curve, and cross-asset macro regime on Earth.

**Reading time:** ~14 min

---

## 1. The Mental Model: One Rate, Every Asset

Strip away the finance jargon and every pricing library in production — from open-source **QuantLib** (`YieldTermStructure`) to Tier-1 bank C++/Python engines — starts from a single immutable service dependency: a **Discount Curve** mapping time `t` to a **Discount Factor** `DF(t) ∈ (0, 1]`, the price today of receiving 1 unit of currency at time `t`. Every future cash flow `CFᵢ` collapses to Present Value via `PV = ∑ CFᵢ · DF(tᵢ)`.

Where does the front of that curve come from? A central bank sets *one* overnight interest rate — the **Fed Funds** target in the US or the **Repo Rate** at the Reserve Bank of India (RBI). That single rate propagates outward like a clock signal across a chip:

```text
 ┌──────────────────────────────────────────────────────┐
 │  CENTRAL BANK POLICY RATE (Fed Funds / RBI Repo)     │
 └──────────────────────────┬───────────────────────────┘
                            ▼
 ┌──────────────────────────────────────────────────────┐
 │  Money Markets (OIS / SOFR / T-Bills)                │
 │  → Bootstrapped Discount Curve:  t ──▶ DF(t)         │
 └──────┬───────────────────┬───────────────────┬───────┘
        ▼                   ▼                   ▼
  Bonds & Swaps       Commodities & FX      Equities
  P = Σ CFᵢ·DF(tᵢ)    F = S·e^((r+u-y)T)    PV = Σ CF/r
  Duration & DV01     Gold vs TIPS Real     Long-Dur Tech
```

Three engineering truths anchor this entire chapter:
1. **Conventions are correctness, not pedantry.** Mixing simple vs continuous compounding or `ACT/360` vs `ACT/365` day counts silently corrupts every downstream mark — the finance equivalent of a timezone bug in a timestamp pipeline.
2. **Curves encode expectations and physical physics.** Bond yield curves encode rate-cut expectations plus term premium; commodity curves encode physical storage tanks vs shortage urgency (**convenience yield**).
3. **Macro regimes rotate asset leadership.** Growth and inflation shocks simultaneously move discount rates, credit spreads, and real yields — deciding whether equities, Treasuries, crude oil, or gold win.

---

## 2. Rates, Discounting, Day Counts & Bond Risk Math

### Compounding & Day-Count Conventions

"5% interest" is underspecified until you name both the **compounding frequency** and the **day-count convention** (`DayCounter`). Quant engines standardize on continuous compounding `DF(t) = e^(−r·t)` because exponentials multiply cleanly and differentiate smoothly inside Black-Scholes, but market quotes arrive in instrument-specific conventions:

| Convention | Discount Factor `DF(t)` | `DF(1y)` at 5% | Primary Market |
| :--- | :--- | :--- | :--- |
| Simple | `1 / (1 + r·t)` | `0.95238` | Money-market, deposits |
| Annual | `1 / (1 + r)ᵗ` | `0.95238` | Eurobonds, annual yields |
| Semi-annual | `1 / (1 + r/2)^(2t)` | `0.95181` | US Treasuries, Indian G-Secs |
| Continuous | `e^(−r·t)` | `0.95123` | Quant models, options |

A difference in the third decimal is pennies on $100 — and **$11.5M** on a $10B notional swap book. Worse, the year fraction `τ` between two calendar dates changes with the **Day-Count Convention**:

| Day Count | Year Fraction `τ` | Typical Instruments |
| :--- | :--- | :--- |
| `ACT/360` | Actual days ÷ 360 | USD money markets, FX, SOFR |
| `ACT/365F` | Actual days ÷ 365 | GBP/INR money markets, deposits |
| `30/360` | `(30·ΔM + ΔD) ÷ 360` | US corporate & agency bonds |
| `ACT/ACT` | Actual ÷ actual in period | US Treasuries, vanilla swaps |

**Worked production bug:** Take 90 actual days at 5% simple interest on $1,000,000 notional. Under `ACT/360`, `τ = 90/360 = 0.2500` → accrual is **$12,500**. Under `ACT/365F`, `τ = 90/365 = 0.24658` → accrual is **$12,329**. Using the wrong `DayCounter` creates a **$171 per million** silent mismatch before any rate even moves.

### Clean vs Dirty Price & Yield to Maturity (YTM)

A plain bond pays fixed coupons `C` (% of par: $1,000 for US Treasuries, ₹100 for Indian Government Securities (G-Secs)) and repays par `F` at maturity. Buying mid-period requires paying the seller **Accrued Interest** earned since the prior coupon:

```text
Accrued = Coupon × (Days_Since_Last / Period_Days)
Dirty   = Clean + Accrued
```

Dealers quote the **Clean Price** so market charts do not saw-tooth downward every coupon payment date; settlement wire transfers exchange the **Dirty Price**. The bond's **Yield to Maturity (YTM)** is the single flat discount rate `y` that equates the discounted cash flows to the observed Dirty Price:

```text
P = Σᵢ Cᵢ / (1 + y)^tᵢ  +  F / (1 + y)ⁿ
```

YTM is an *output*, not an input — pricers solve for `y` via Newton-Raphson root-finding (identical to solving for implied volatility in Chapter 05). Because coupons are frozen at issuance, **price and yield move strictly inversely**. Take a 3-year, 6% annual-coupon ₹100 bond (`C = ₹6, ₹6, ₹106`):
- At `y = 6%`: `6/1.06 + 6/1.06² + 106/1.06³ = ₹100.00` (**par**).
- At `y = 8%`: `6/1.08 + 6/1.08² + 106/1.08³ = ₹94.85` (**discount**, `−5.15%`).
- At `y = 4%`: `6/1.04 + 6/1.04² + 106/1.04³ = ₹105.55` (**premium**, `+5.55%`).

### Duration, DV01 & Convexity (Positive vs Negative)

Duration measures first-order interest-rate sensitivity (the bond-world analogue of option Delta). **Macaulay Duration (`D_mac`)** is the present-value-weighted average time until you receive cash flows: `D_mac = (∑ tᵢ · PV(CFᵢ)) / P`. Dividing by `(1 + y/m)` yields **Modified Duration (`D_mod`)**, which directly gives percentage price change per unit yield shift. Rates desks express this in money as **Dollar Value of an 01 (DV01)** (or **PV01** for swaps) — the dollar move for a 1 basis point (`1 bp = 0.01%`) rate rise:

```text
ΔP / P  ≈  −D_mod · Δy  +  ½ · C · (Δy)²
DV01    =  D_mod × Dirty_Price × 0.0001
```

Because `P(y)` is curved rather than linear, **Convexity (`C`)** — the second derivative scaled by price (analogue of option Gamma) — adjusts the straight-line duration tangent:

```text
 Price
  ▲   ●                 ● = True convex bond curve
  │    ●                    (always sits ABOVE tangent)
  │   ─ ●               ─ = Duration linear tangent
  │     ──●●
  │       ───●●●●       Positive convexity:
  │          ────●●●●●  • loses LESS when yields spike
  │              ─────  • gains MORE when yields fall
  └─────────────────────▶ Yield (y)
```

Plain non-callable Treasuries have **positive convexity**: the curve bends upward, handing the holder a free second-order tailwind on big rate swings. **Callable bonds** and US agency **Mortgage-Backed Securities (MBS)** suffer **negative convexity**: when yields drop, issuers call bonds at par and homeowners refinance mortgages (*prepayment risk*), capping upside gains. When yields spike, prepayments dry up and *extension risk* lengthens duration right as prices fall. For non-parallel curve twists, desks bucket exposure into **Key-Rate DV01s** across 2y, 5y, 10y, and 30y nodes.

### Worked DV01 + Convexity P&L & the 2023 SVB Blow-Up

Consider a **$100M** portfolio of 10-year Treasuries priced at par (`100.00`) with `D_mod = 8.0`, `C = 75`, and `DV01 = 8.0 × $100M × 0.0001 = $80,000/bp`. Now shock yields up `+200 bps` (`Δy = +0.02`):
- **First-order Duration P&L:** `−8.0 × 0.02 = −16.0%` → **`−$16.0M`**.
- **Second-order Convexity P&L:** `+0.5 × 75 × (0.02)² = +1.5%` → **`+$1.5M`**.
- **Net P&L:** `−14.5%` (**`−$14.5M`**). Without convexity you overstated the loss by $1.5M; on a `−200 bp` rally you would gain `+17.5%` (`+$17.5M`).

**Real-world failure — Silicon Valley Bank (March 2023):** SVB parked ~$91B of uninsured deposits into long-duration agency MBS classified as Held-to-Maturity (**HTM**), running `D_mod ≈ 5.5–6.5` with *negative* convexity and minimal swap hedges. When the Federal Reserve hiked +450 bps in 2022–2023, mortgage prepayments froze (extension risk lengthened duration) and unrealized HTM losses exceeded **~$15B** — wiping out tangible equity once a 48-hour bank run forced liquidation. "Default-free" is never duration-free.

---

## 3. Yield Curves, Bootstrapping, Swaps & Credit

### Zero (Spot), Par & Forward Curves

The market rarely quotes zero-coupon yields directly; it quotes liquid **par instruments** (deposits, futures, swaps). Three mathematically equivalent views describe the same term structure:
- **Zero (Spot) Rate `z(t)`:** yield on a single payment at time `t`, linked to discount factors via `DF(t) = e^(−z(t)·t)` → `z(t) = −ln(DF(t)) / t`.
- **Par Rate:** coupon rate that prices a multi-period bond or swap exactly at 100.
- **Forward Rate `f(t₁, t₂)`:** rate locked in today for borrowing between future dates `t₁` and `t₂`. No-arbitrage forces investing to `t₂` directly to equal investing to `t₁` and rolling at `f(t₁, t₂)`:

```text
Discrete:   (1 + z₂)² = (1 + z₁) · (1 + f₁,₂)
Simple DF:  f(t₁,t₂)  = (DF(t₁)/DF(t₂) − 1) / (t₂ − t₁)
```

**Numeric check:** If 1-year spot `z₁ = 4.0%` and 2-year spot `z₂ = 4.5%`, the implied 1y1y forward rate is `f₁,₂ = (1.045² / 1.04) − 1 = 5.002%`. An upward-sloping spot curve always implies the forward curve lies *above* the spot curve.

### Curve Bootstrapping & Multi-Curve OIS Discounting

**Bootstrapping** peels zero discount factors sequentially from liquid par quotes — Overnight Index Swaps (**OIS**), **Secured Overnight Financing Rate (SOFR)** futures, **Forward Rate Agreements (FRAs)**, and par swaps — resolving cash-flow dates topologically:

```text
 Short (1d-3m)     Belly (3m-2y)      Long (2y-30y)
 Deposits/OIS ──▶ SOFR Fut / FRAs ──▶ Par Swaps (IRS)
      │                  │                   │
      ▼                  ▼                   ▼
  DF(0.25)   ──▶  plugs into 1y  ──▶  solves DF(2..30)
```

```python
def bootstrap_dfs(par_swaps):
    # par_swaps: sorted list of (tenor_yr, par_rate)
    dfs = {}
    annuity = 0.0  # assumes annual accrual tau = 1.0
    for t, k in par_swaps:
        # 1 = k * sum(DF_i for i<t) + (1 + k) * DF(t)
        df_t = (1.0 - k * annuity) / (1.0 + k)
        dfs[t] = df_t
        annuity += df_t
    return dfs
```

Between bootstrapped nodes, desks interpolate smoothly (log-linear on `DF` or monotone convex splines); naive cubic splines on zero rates create oscillatory forward-rate spikes that traders immediately arbitrage.

**Post-LIBOR & Dual-Curve Reality:** After the 2008 crisis and London Interbank Offered Rate (**LIBOR**) rigging scandals, global markets migrated to overnight **Risk-Free Rates (RFRs)**: **SOFR** (USD Treasury repo), Euro Short-Term Rate (**ESTR**, EUR), Sterling Overnight Index Average (**SONIA**, GBP), and Tokyo Overnight Average Rate (**TONAR**, JPY). Banks also abandoned single-curve pricing. Under **Multi-Curve OIS Discounting**, collateralized trades *discount* on the **OIS/SOFR** collateral curve while *projecting* floating legs (e.g., 3M EURIBOR) off a separate forward curve. Ignoring that basis misprices long-dated swaps by tens of basis points.

### Interest Rate Swaps (IRS) & Credit Spreads

A vanilla fixed-for-floating **Interest Rate Swap (IRS)** exchanges fixed rate `K` against compounded floating SOFR on notional `N`. At inception `NPV = 0`, pinning the par swap rate `K = (1 − DF(T)) / ∑ τᵢ·DF(tᵢ)`. A desk hedges swap rate exposure via **PV01** (`≈ N × ∑ τᵢ·DF(tᵢ) × 0.0001`).

Corporate borrowers pay the sovereign risk-free benchmark plus a **Credit Spread** compensating for default risk. Rating agencies (S&P, Moody's, Fitch) split credit at a sharp institutional cliff: **Investment Grade (IG)** runs `AAA` down to `BBB− / Baa3`; one notch lower (`BB+ / Ba1` to `D`) is **High Yield (HY)** ("junk"). Pension and index mandates often bar HY holdings, so a downgrade across the `BBB− → BB+` cliff ("fallen angel") triggers forced liquidation and spread blowout. A **Credit Default Swap (CDS)** strips pure default risk from rate risk: the protection buyer pays an annual spread `s` (in bps) and receives `(1 − Recovery)` upon default, obeying the credit triangle approximation `s ≈ λ × (1 − R)` where `λ` is the annualized default hazard rate.

### Yield Curve Regimes & Sovereign Venues

The sovereign curve's slope reflects the **Expectations Hypothesis** (long yield ≈ average expected future short rates) plus a **Term Premium** (extra yield demanded for locking cash up against inflation and duration risk). When the **2s10s spread** (`10Y − 2Y`) or the Fed's preferred **3m10y** turns negative (**inverted**), rate-cut expectations have overwhelmed the positive term premium:

```text
 NORMAL (2s10s > 0)   FLAT (≈ 0)       INVERTED (< 0)
 yld       ___        yld              yld ●___
  │     __/            │ ────────       │      ──●__
  │  __/               │                │           ──●
  │_/                  │                │
  └──────────▶ mat     └──────────▶     └──────────▶ mat
```

Desks classify daily curve shifts into four directional regimes:

| Curve Move | Short End | Long End | Typical Macro Driver |
| :--- | :--- | :--- | :--- |
| Bull Steepener | Falls fast | Falls slow | Recession hit; aggressive cuts |
| Bear Steepener | Rises slow | Rises fast | Inflation scare / fiscal supply |
| Bull Flattener | Falls slow | Falls fast | Growth cooling; flight to safety |
| Bear Flattener | Rises fast | Rises slow | Hawkish central bank hiking |

**Real-world venues:** US Treasuries span **T-Bills** (4–52w, zero-coupon), **T-Notes** (2–10y), and **T-Bonds** (20–30y), settling `T+1`; the newest ("on-the-run") 10-year note anchors global rates. Indian G-Secs (91/182/364d T-Bills, dated G-Secs up to 40y, and **State Development Loans (SDLs)**) clear via Clearing Corporation of India Limited (**CCIL**) after RBI electronic auctions, with retail access via **RBI Retail Direct**.

---

## 4. Commodities: Storage, Convenience Yield & Negative Oil

Unlike equities where shares are primary and futures are add-ons, commodities are **futures-first**. Almost no speculator wants 1,000 barrels of crude oil delivered to their driveway; roughly 99% of contracts are closed or rolled before expiry, while physical delivery anchors futures to spot at expiry.

| Family | Benchmarks & Venues | Primary Price Drivers |
| :--- | :--- | :--- |
| Energy | WTI (CME NYMEX), Brent (ICE), NatGas | OPEC+, inventory, weather |
| Precious | Gold (COMEX GC), Silver (SI), MCX | TIPS real yields, central banks |
| Base Metals | Copper (COMEX HG, MCX), Aluminium | Global industrial capex ("Dr. Copper") |
| Agriculture | Corn/Wheat (CBOT), Coffee/Cocoa | Harvests, rainfall, geopolitics |

**Contract mechanics & market tribes:** CME's WTI crude (`CL`) controls **1,000 barrels** (`$0.01` tick = `$10`, physical Cushing delivery); Micro WTI (`MCL`) is 100 barrels (cash-settled). **Natural Gas** (Henry Hub, NG) is the "widow-maker" because scarce storage drives violent seasonality. India's **Multi Commodity Exchange (MCX)** trades 100-barrel Crude, 1 kg Gold, and 2,500 kg Copper under upfront portfolio margins regulated by the Securities and Exchange Board of India (SEBI). Across venues, **hedgers** shed price risk (producers *sell* futures; airlines/refiners *buy* futures) while **speculators** supply instant liquidity by warehousing that risk.

### Theory of Storage, Contango & Roll Yield

For physical goods, cost of carry adds real warehouses and real shortages:

```text
F  =  S · e^((r + u − y)·T)
```

Here `r` is the risk-free financing rate, `u` is the **storage & insurance cost rate**, and `y` is the **Convenience Yield** — the implicit option value of holding physical inventory *today* so a refinery or factory stays running during a supply disruption.

```text
 CONTANGO (r+u > y)        BACKWARDATION (y > r+u)
 P       ●─ M4             P  ●─ Spot/M1 (shortage)
 │    ●──                  │    ──●
 │ ●──  Roll: SELL low,    │       ──● Roll: SELL high,
 │●─    BUY high (BLEED)   │          ──● BUY low (WIN)
 └───────────▶ Maturity    └───────────────▶ Maturity
```

**Worked 6-month crude pricing:** Spot `S = $80/bbl`, `r = 5%`, `u = 4%`, `T = 0.5 yr`:
- **Normal glut (`y = 2%`):** net carry `= 5% + 4% − 2% = +7%` → `F = 80 · e^(0.07×0.5) = $82.85` (**contango**).
- **Pipeline outage (`y = 12%`):** net carry `= 5% + 4% − 12% = −3%` → `F = 80 · e^(−0.03×0.5) = $78.81` (**backwardation**).

**The Roll Yield Trap:** A long-only futures ETF (such as **USO**) cannot hold expiring contracts; each month it sells the front month and buys the next. In steady 5% annual contango, even if spot oil stays *flat* at $80 all year, mechanical monthly rolling bleeds **~5%–8% per year**. Retail buyers who hold front-month oil ETFs for years "waiting for oil to recover" are silently taxed by curve shape.

### April 20, 2020 Autopsy: WTI Prints `−$37.63/bbl`

On April 20, 2020, the expiring May NYMEX WTI contract settled at **`−$37.63/bbl`** — sellers paid buyers $37.63 per barrel to take oil off their hands. Why did WTI go negative while Brent stayed positive?
1. **Landlocked vs Waterborne:** WTI settles *physically* into pipeline tanks at landlocked Cushing, Oklahoma; Brent is waterborne North Sea crude and settles *cash*.
2. **Storage wall:** COVID lockdowns obliterated fuel demand while wells kept pumping. Cushing storage tanks hit capacity, driving the curve into extreme **super-contango**.
3. **Liability at expiry:** Financial longs (including retail funds and structured notes) trapped in the expiring contract faced mandatory delivery of 1,000 barrels per lot with *zero* tank space. Convenience yield turned deeply negative; barrels became a toxic storage liability.

### Spreads & Gold vs Real Yields

Institutional desks isolate relative value via **Calendar Spreads** (Long M1 / Short M2, trading storage tightness with minimal directional beta) and **Crack Spreads** (e.g., the **3-2-1 crack**: buy 3 crude contracts, sell 2 gasoline + 1 heating oil — replicating a refinery's gross margin).

**Gold** is a monetary asset in a metal wrapper. Almost all gold ever mined sits in vaults or jewellery (~25,000+ tonnes in Indian households alone), so industrial convenience yield `y ≈ 0` and gold lives in gentle, stable contango (while physical-bar ETFs avoid roll bleed altogether). Because gold pays zero coupon, its primary driver is the **real interest rate**, observed live via 10-year US **Treasury Inflation-Protected Securities (TIPS)** yields: when TIPS real yields fall or go negative, holding non-yielding gold costs nothing and prices surge — reinforced in recent years by structural central-bank reserve buying (~860–1,000+ tonnes/yr).

---

## 5. Macroeconomics, Central Banks & Cross-Asset Regimes

### Mandates, Taylor Rule & Policy Transmission

Central banks minimize a statutory loss function:
- **US Federal Reserve (FOMC, 12 voting members, 8 meetings/yr):** **Dual mandate** — maximum employment and **2% core Personal Consumption Expenditures (PCE)** inflation.
- **Inflation Targeters:** **RBI Monetary Policy Committee (MPC)** (6 members, ~6 meetings/yr) targets **4% Consumer Price Index (CPI) ±2%**; the **European Central Bank (ECB)** targets **2% Harmonised Index of Consumer Prices (HICP)**; the **Bank of Japan (BoJ)** targets **2% CPI**.

The **Taylor Rule** benchmarks the equilibrium nominal policy rate `i`:

```text
i  =  r* + π + 0.5·(π − π*) + 0.5·(y − y*)
```

With neutral real rate `r* = 1.0%`, inflation `π = 3.5%`, target `π* = 2.0%`, and output gap `(y − y*) = +1.0%`, Taylor prescribes `i = 5.75%`. Policy hikes transmit through three simultaneous doors:

```text
 Rate Hike ↑
  ├─▶ Discount Channel  (instant)  → PVs ↓ (tech hit hard)
  ├─▶ Credit Channel    (12-18 mo) → loans & demand cool
  └─▶ Currency Channel  (instant)  → carry inflows → FX ↑
```

In the discount channel, a ₹100/yr perpetuity drops **−16.7%** (`₹2,000 → ₹1,667`) when `r` rises `5% → 6%` with unchanged profits — crushing long-duration growth equities far harder than cash-rich value stocks.

### QE/QT, Forward Guidance & Inflation Mechanics

When policy rates hit the zero lower bound, central banks expand their balance sheets via **Quantitative Easing (QE)** — creating bank reserves to buy long-dated Treasuries and MBS, compressing long yields and term premia. Letting bonds roll off at maturity is **Quantitative Tightening (QT)** (the Fed peaked near **$8.9T** in 2022 before shrinking toward **$6.5–6.6T** by late 2025). Even stronger than balance-sheet trades is **Forward Guidance** (FOMC "dot plots", RBI policy stances): because asset prices discount the *expected* rate path, hawkish words during a rate hold can sell off bonds harder than an actual hike.

Inflation links nominal and real yields through the **Fisher Equation**:

```text
Exact:       (1 + i) = (1 + r_real) · (1 + π_e)
Approx:      r_real  ≈  i − π_e
Breakeven:   π_e(10y) = Nominal_10Y − TIPS_10Y_Real
```

Central banks monitor **Core** inflation (stripping noisy food/energy from headline **CPI** and **PCE**, alongside India's producer-side **Wholesale Price Index (WPI)**) to watch for **wage-price spirals** where inflation expectations un-anchor. On release mornings (8:30 AM ET CPI), markets never trade the absolute print — they violently reprice the **surprise** (actual minus consensus).

### Business & Credit Cycles, Recession Dashboard & Matrix

Business cycles ride atop the **Credit Cycle**: cheap money fuels loose lending and corporate leverage (tight credit spreads) until inflation forces central banks to hike; refinancing walls then trigger tightening credit standards, widening HY spreads, defaults, and deleveraging. Because recessions are non-linear coordination collapses dated retroactively by the National Bureau of Economic Research (**NBER**), desks track a probability dashboard rather than a single trigger:
- **2s10s / 3m10y Inversion:** Preceded 9 of 9 US recessions since 1955 (8–20 month lag), *but* stayed inverted 500+ days in 2022–2024 without an immediate recession — reminding desks that QE-compressed term premia can distort the signal.
- **Sahm Rule:** Fires when the 3-month average US unemployment rate rises `≥ 0.50%` above its prior 12-month low. Triggered in July 2024 (~4.3%), yet its creator cautioned that labor-supply growth (immigration) rather than mass layoffs drove the jump.
- **Real-Time Pulse:** **Purchasing Managers' Index (PMI)** (`>50` expansion, `<50` contraction), weekly initial jobless claims, housing starts, **Conference Board Leading Economic Index (LEI)**, widening High-Yield spreads, and **Dr. Copper**.

Markets toggle rapidly between **Risk-On** (stocks, HY credit, copper up; Treasuries, USD, JPY down) and **Risk-Off** (flight into sovereign bonds, USD, gold). The perceived **"Fed Put"** — belief that the central bank will cut to rescue falling markets — gets struck much lower whenever inflation sits above target. Across multi-quarter macro cycles, asset performance maps cleanly onto the **Growth × Inflation 4-Quadrant Matrix**:

```text
        INFLATION FALLING ▼        INFLATION RISING ▲
    ┌─────────────────────────┬─────────────────────────┐
 G▲ │ 1. GOLDILOCKS / BOOM    │ 2. REFLATION / OVERHEAT │
    │ + Growth Tech, IG/HY    │ + Commodities, Energy   │
    │ + Bonds  | − Cash, USD  │ + TIPS, Value | − Bonds │
    ├─────────────────────────┼─────────────────────────┤
 G▼ │ 4. RECESSION / BUST     │ 3. STAGFLATION          │
    │ + Long Treasuries, USD  │ + Gold, T-Bills, Energy │
    │ + Gold   | − Stocks/Oil │ − Equities & Long Bonds │
    └─────────────────────────┴─────────────────────────┘
```

| Macro Regime | Best Performers | Worst Performers | Policy Bias |
| :--- | :--- | :--- | :--- |
| Goldilocks (G↑, I↓) | Growth equities, credit | Cash, volatility | Hold / gradual cuts |
| Reflation (G↑, I↑) | Commodities, TIPS, value | Long nominal bonds | Hike / Bear Flatten |
| Stagflation (G↓, I↑) | Gold, T-Bills, energy | 60/40 (stocks+bonds) | Trapped / hawkish |
| Recession (G↓, I↓) | Long sovereigns, USD | HY credit, cyclicals | Cut / Bull Steepen |

---

## 6. Failure Modes, Traps & 60-Second Cheat Sheet

| Failure Mode / Trap | Root Cause | Production Defense |
| :--- | :--- | :--- |
| Silent accrual / mark drift | Wrong `DayCounter` or compounding | Currency-keyed `DayCounter` config |
| Duration model blows up | Ignored negative convexity (MBS) | Use Option-Adjusted Spread & key-rate DV01 |
| Long-term oil ETF bleed | Front-month roll in contango | Trade spreads or physical-backed ETFs |
| Negative-price expiry hit | Held physical future to delivery | Auto-roll days before First Notice Day |
| Mispriced collateral swap | Single-curve pre-2008 discounting | Dual-curve OIS/SOFR + forward curve |
| Premature recession short | Blindly trading 2s10s or Sahm | Use full dashboard as odds, not dates |

### 60-Second Cheat Sheet

- **Pricing Spine:** Every pricer is `PV = ∑ CFᵢ · DF(tᵢ)` with `DF(t) = e^(−z(t)·t)` and strict currency day counts (`ACT/360` USD/FX, `ACT/365F` GBP/INR, `ACT/ACT` govies).
- **Bond Risk:** `ΔP/P ≈ −D_mod·Δy + ½·C·(Δy)²`; `DV01 = D_mod × Dirty_P × 10⁻⁴`. Positive convexity helps on big swings; callable bonds/MBS carry negative convexity (SVB lesson).
- **Curves & Credit:** Bootstrapping topo-sorts `DF(t)` from deposits → futures → swaps. Post-LIBOR desks discount on OIS/SOFR and project on separate index curves. `BBB− → BB+` is the forced-selling HY cliff.
- **Commodities:** `F = S·e^((r + u − y)·T)`. Storage `u` drives contango (negative roll yield); convenience yield `y` drives backwardation (positive roll yield). WTI went `−$37.63` on Cushing tank limits + physical delivery. Gold tracks **TIPS real yields** and central-bank buying.
- **Macro Engine:** Central banks steer `r` via Taylor-like reactions, QE/QT, and forward guidance. `r_real ≈ i − π_e`. Stagflation (Growth ↓, Inflation ↑) breaks classic 60/40 stock-bond portfolios; Goldilocks rewards long duration.

← [05. The Greeks, Volatility & FX Derivatives](05-the-greeks-volatility-and-fx-derivatives.md) · [Index](../README.md) · Next: [07. Quant Probability, Statistics & Alpha Signals →](../03-quant-math-engineering-and-interviews/07-quant-probability-statistics-and-alpha-signals.md)
