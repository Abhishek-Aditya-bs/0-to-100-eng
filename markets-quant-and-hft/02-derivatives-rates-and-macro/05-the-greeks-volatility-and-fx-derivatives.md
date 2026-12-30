← [04. Futures, Options & Black-Scholes](04-futures-options-and-black-scholes.md) · [Index](../README.md) · Next: [06. Bonds, Yield Curves, Commodities & Macro →](06-bonds-rates-commodities-and-macro.md)

# 05. The Greeks, Volatility Surfaces & FX Derivatives

An options desk never trades a static price—it trades the local gradient and curvature of a volatility surface, paying or collecting theta rent to carry convexity across equity, commodity, and two-rate Foreign Exchange (FX) books.

**Reading time:** ~14 min

---

## 1. The Mental Model: Trading the Gradient, Not the Price

Black-Scholes outputs a snapshot fair value `V(S, K, T, σ, r)`. The instant a desk fills a trade, spot ticks, implied volatility shifts, and time decays simultaneously. To survive holding optionality, desks decompose risk into **the Greeks**—the first-order gradient and second-order Hessian of `V`—and neutralize unwanted exposures one axis at a time.

```text
          FROM PRICER TO LIVING RISK SURFACE
  ┌──────────────────────────────────────────────────────┐
  │ Market Inputs: S, T, σ(K,T), r_d, (r_f for FX)       │
  │                      │                               │
  │                      ▼                               │
  │   Pricing Engine (Black-Scholes / Garman-Kohlhagen)  │
  │        ├──▶ Fair Value V (Premium)                   │
  │        ├──▶ 1st-Order Gradient:  Δ, Θ, ν, ρ          │
  │        └──▶ 2nd/Cross Hessian:   Γ, Vanna, Volga,    │
  │                                  Charm               │
  │                      │                               │
  │                      ▼                               │
  │   Vol Surface σ(K,T): Skew + Term Structure          │
  │     • Equities: strike skew  • FX: delta-space smile │
  └──────────────────────────────────────────────────────┘
```

In production, volatility—not currency premium—is the quoting unit. A delta-hedged option book trades pure volatility: **realized volatility** (actual price movement) minus **implied volatility** (`IV`, priced-in movement). Foreign Exchange (FX) extends this framework to two interest-rate curves (`r_d`, `r_f`) and quotes the entire volatility surface in **delta space**.

---

## 2. The Greeks, P&L Attribution & Gamma-Theta Rent

Every Greek measures how option value changes when one input nudges while the rest stay frozen. Below, `n(x) = exp(−x²/2) ÷ √(2π)` is the standard normal probability density function (PDF), and `N(x)` is its cumulative distribution function (CDF).

| Greek | Derivative & Closed Form (Call) | Peaks / Sign | Hedged With |
| :--- | :--- | :--- | :--- |
| **Delta (`Δ`)** | `∂V/∂S = N(d₁)` (`N(d₁)−1` put) | `0→1` call; `−1→0` put | Underlying spot |
| **Gamma (`Γ`)** | `∂²V/∂S² = n(d₁)÷(S·σ·√T)` | ATM, `T→0`; `+` long | Other options |
| **Theta (`Θ`)** | `∂V/∂t` (time decay per day) | ATM, `T→0`; `−` long | Realized moves |
| **Vega (`ν`)** | `∂V/∂σ = S·n(d₁)·√T` | ATM, long `T`; `+` long | Long-dated opts |
| **Rho (`ρ`)** | `∂V/∂r = K·T·e^(−rT)·N(d₂)` | Long `T`; `+C / −P` | Rate swaps |
| **Vanna** | `∂Δ/∂σ = ∂ν/∂S = −n(d₁)·d₂/σ` | 25Δ wings | Risk reversals |
| **Volga** | `∂²V/∂σ² = ν·d₁·d₂/σ` (Vomma) | OTM wings | Butterflies |
| **Charm** | `∂Δ/∂t` (overnight delta drift) | OTM near `T→0` | Spot rebalance |

**Three simultaneous readings of Delta (`Δ`):** (1) the local slope of option price vs spot, (2) the **hedge ratio** (shares to short per long call to flatten first-order spot risk), and (3) a rough proxy for risk-neutral in-the-money (ITM) probability. Strictly, `N(d₂)` is the risk-neutral exercise probability; `Δ = N(d₁)` is slightly larger for a call because `d₁ = d₂ + σ·√T` also weights *how much* spot exceeds `K` when ITM.

```text
  DELTA vs SPOT          GAMMA vs SPOT       TIME VALUE
  Δ                      Γ                   Val
  1 │       ╭───          │     ╱╲            │●__
    │      ╱              │    ╱  ╲  T→0      │   --__
  .5│    ╱ ← ATM          │   ╱    ╲ tall     │       -_
    │  ╱                  │  ╱      ╲         │         \
  0 │╱────────▶ S        0│╱─────────╲▶ S    0└──────────●
         K                     K              Far     T=0
```

**Gamma (`Γ`)** is convexity—how fast delta shifts as spot moves—and **Theta (`Θ`)** is the rent paid to own it. Notice the structural split across time: **gamma and theta explode at-the-money (ATM) as `T → 0`**, making weekly and zero-days-to-expiry (0DTE) options pure gamma/theta instruments, whereas **vega (`ν`) scales with `√T`**, making long-dated options pure volatility instruments.

### The Gamma-Theta Rent Equation & P&L Attribution

Consider a delta-hedged book (`Π = V − Δ·S`). Expanding `V` to second order in spot and first order in time gives `ΔΠ ≈ ½·Γ·(ΔS)² + Θ·Δt`. Under the Black-Scholes PDE (with `r ≈ 0` over short horizons), theta equals `−½·Γ·S²·σ_imp²`, yielding the fundamental **Gamma-Theta Rent Equation**:

```text
  P&L ≈ ½ · Γ · S² · ( r_real²  −  σ_imp² · Δt )
                       └───┬──┘    └─────┬────┘
                    actual move²    implied variance rent
```

- **Long Gamma (`Γ > 0`):** Profits whenever realized volatility exceeds implied volatility (`|r_real| > σ_imp·√Δt`). Mechanically, this is **gamma scalping**: as spot rises, long-call delta rises so you *sell* stock high to stay flat; as spot falls, delta shrinks so you *buy* stock low. Every oscillation banks cash to pay daily theta rent.
- **Short Gamma (`Γ < 0`):** Collects positive theta daily, but convexity works *against* you—rallies force buying higher and crashes force selling lower. One gap larger than `σ_imp` can erase months of collected premium.

**Worked P&L Attribution ("Explain the Day"):** Suppose you hold 1 ATM call (`×100` shares) on a `$100` stock priced at `$3.00`, with `Δ = +0.50`, `Γ = +0.06`, `Θ = −0.04/day`, `ν = +0.12/vol pt`. Overnight, spot jumps `+$2` to `$102`, `1` day passes, and `IV` rises `+1` vol point (`20% → 21%`):

```text
  Delta P&L :  +0.50 × (+2)        = +1.00
  Gamma P&L :  ½ × 0.06 × (+2)²    = +0.12  (slope grew!)
  Theta P&L :  −0.04 × 1 day       = −0.04
  Vega P&L  :  +0.12 × (+1 pt)     = +0.12
  ────────────────────────────────────────
  Total     :  +1.20 / share  →  +$120 per contract
```

Every options desk reconciles actual mark-to-market P&L against this Greek attribution at close. A large unexplained residual signals a stale vol mark, a curve/data bug, or a jump so violent that second-order Taylor terms broke down.

### Dynamic Hedging, Pin Risk & Numerical Greeks

In production, hedging is discrete and costly. Re-hedging too slowly leaves high **discrete-hedging P&L variance** (unplanned directional exposure); re-hedging every tick bleeds bid-ask spreads, exchange fees, and friction like India's Securities Transaction Tax (STT, raised to `0.15%` on option premiums from Apr 2026). Desks use move-based or gamma-weighted re-hedge bands rather than fixed timers.

**Pin Risk & 0DTE Expiry Blow-Ups:** As `T → 0` with `S ≈ K`, `Γ → ∞` and delta snaps from `0` to `1` over pennies. On physically settled single-stock options, short sellers face **pin risk**—uncertainty at the closing bell over assignment, leaving unhedged overnight stock exposure. On cash-settled index options, expiry gamma drives violent dealer hedging: US **S&P 500 (SPX) 0DTE** share jumped from `~30%` (2022) to `~59–63%` by 2025–2026, while India's **NSE Nifty 50** (Tuesday weekly expiry, `65`-unit lot, sole NSE weekly under SEBI's 2024–2026 rules) concentrates massive gamma around round strikes.

When closed forms fail (exotics or Monte Carlo), quants compute central **finite differences**—`Δ ≈ [V(S+h) − V(S−h)] ÷ (2h)` and `Γ ≈ [V(S+h) − 2V(S) + V(S−h)] ÷ h²`. In Monte Carlo, always reuse identical random paths across `S±h` (**Common Random Numbers**) so noise cancels. For large books, banks use **Adjoint Algorithmic Differentiation (AAD)** to get the entire Greek vector in `O(1)` passes instead of `N` bump-and-reprice runs.

---

## 3. Volatility Surfaces, Smile Models & Multi-Leg Strategies

Black-Scholes assumes one constant `σ` across all strikes `K` and expiries `T`. Backing out `σ` from live option prices—root-finding `f(σ) = BS(σ) − P_mkt = 0` via Newton-Raphson (`σ_{n+1} = σ_n − f(σ_n) ÷ ν(σ_n)`), falling back to Brent/Bisection when `ν → 0` deep ITM/OTM—proves constant `σ` is false.

### Realized vs Implied Vol & the Volatility Risk Premium (VRP)

Realized volatility is the annualized standard deviation of actual log returns (`σ_daily × √252`). Over decades on the S&P 500, implied vol (VIX averaging `~19.3%`) has exceeded subsequent realized vol (`~15.1%`) roughly **85% of the time** by `2–4` vol points. This persistent gap—the **Volatility Risk Premium (VRP)**—exists because institutions structurally overpay for crash insurance, short-vol returns are violently negatively skewed (collecting pennies daily until crashes like Feb 2018's "Volmageddon" wipe out leveraged short-VIX funds), and market makers charge for discrete-hedging friction.

### Skew Shapes, Term Structure & Sticky Dynamics

Plotting implied volatility against strike reveals three asset-class signatures:

```text
  EQUITY SKEW         COMMODITY SKEW      FX SMILE
  IV                  IV                  IV
  │\                  │         /         │\        /
  │ \__               │      __/          │ \      /
  │    ---___         │__---              │  \_  _/
  └──────────▶ K      └─────────▶ K       └──────▶ K
   Puts ATM Calls      Puts ATM Calls      Put ATM Call
  (Crash-o-phobia)    (Supply Squeeze)    (Two-way tail)
```

- **Equity Left Skew (Smirk):** OTM puts carry richer IV than calls due to fat left tails, leverage rising when equities drop, and correlations jumping toward `1` in panics.
- **Commodity Right Skew:** Physical supply squeezes (oil, gas, power) trigger sharp upside spikes, bidding up OTM calls.
- **FX Smile:** Either currency in a pair can shock, lifting both wings above ATM with tilt set by risk sentiment.

Across maturities (`T`), the **term structure** slopes upward in calm markets (**contango**), inverts during panics (**backwardation**), and develops sharp **event kinks** ahead of earnings, Federal Open Market Committee (FOMC), or Reserve Bank of India (RBI) meetings—before collapsing via **IV crush** once news prints.

```text
  TERM STRUCTURE & EVENT KINKS
  IV │ \___  Backwardation (panic)     * Event Kink
     │     --___                      / \ (FOMC/Earnings)
     │          --___    ___---------/   \___ Contango
     └───────────────┴───────────────────────▶ Expiry T
          1W        1M        3M        6M
```

**Sticky-Strike vs Sticky-Delta:** Under **Sticky-Strike**, fixed strikes keep their IV as spot moves (calm, range-bound markets). Under **Sticky-Delta**, IV stays pinned to delta (`K/S`), sliding the strike-indexed skew horizontally with spot. In negatively skewed equities (`∂σ/∂S < 0`), a spot drop lifts fixed-strike IV, shifting effective delta to `Δ_eff = Δ_BS + ν · (∂σ/∂S)` (**skew-adjusted delta**).

### Smile Models, Variance Swaps & Model-Free VIX

| Model | Mechanism | Strength | Limitation |
| :--- | :--- | :--- | :--- |
| **Dupire Local Vol** | Deterministic `σ(S, t)` | Exact fit to today's surface | Forward smiles flatten poorly |
| **Heston / SABR** | Stochastic `σ_t` + corr `ρ` | Realistic smile dynamics | Calibration & multi-factor cost |
| **Merton Jump** | GBM + Poisson jumps | Captures short-dated tails | Poor long-dated smile control |
| **SVI** | Parametric slice fit | Fast, arbitrage-free slice | Static slice, not dynamic |

To package an entire smile into one tradable benchmark, desks use a **Variance Swap**—a contract paying `(σ_real² − K_var²) × Notional`. Crucially, a log-payoff variance swap is replicated *model-free* by holding a static strip of OTM puts and calls across all strikes weighted by **`1/K²`** (giving heavy weight to low-strike crash puts). Cboe's **VIX** (30-day S&P 500 expected vol) and NSE's **India VIX** (Nifty 50) are exact square roots of this `1/K²`-weighted variance strip—not single-strike ATM IV. Read VIX via the `√252` rule: `VIX = 16` implies `16% ÷ 15.9 ≈ 1.0%` expected daily move.

### Multi-Leg Strategy Zoo & the Earnings IV Crush Trap

Multi-leg structures engineer targeted `Δ`, `Γ`, `Θ`, and `ν` profiles from four atoms (long/short calls and puts):

```text
  LONG STRADDLE        IRON CONDOR         CALENDAR (T1)
  P&L                  P&L                 P&L
  │\        /          │   _____           │    _.-._
  │ \      /           │  /     \          │   /     \
──┼──\────/──▶ S     ──┼─/───────\─▶ S   ──┼──/───────\─▶S
  │   \__/             │/         \        │
       K                Kp       Kc              K
```

| Strategy | Legs | Net `Δ / ν / Θ` | Core Thesis |
| :--- | :--- | :--- | :--- |
| **Covered Call** | Long stock + short OTM C | `+ / − / +` | Harvest VRP; cap upside |
| **Protective Put** | Long stock + long OTM P | `+ / + / −` | Portfolio crash floor |
| **Vertical Spread** | Long `K₁`, short `K₂` (same) | `± / ~0 / ~0` | Cheap, capped direction |
| **Long Straddle** | Long ATM C + Long ATM P | `0 / + / −` | Big move either way |
| **Long Strangle** | Long OTM C + Long OTM P | `0 / + / −` | Cheaper vol; wider wings |
| **Iron Condor** | Short OTM put & call spreads | `0 / − / +` | Defined-risk range VRP |
| **Butterfly** | Long `K₁, K₃`, short `2×K₂` | `0 / − / +` | Pin near `K₂`; cheap tail |
| **Calendar / Diag.** | Short near `T₁`, long far `T₂` | `0 / + / +` | Steep decay + term slope |
| **Risk Reversal** | Long OTM C + short OTM P | `+ / skew / 0` | Direction + skew trade |
| **Dispersion** | Short index vol, long stock vol | `0 / corr / +` | Short implied correlation |

**Worked IV Crush:** Before earnings on a `$100` stock, an ATM straddle costs `$8` (`$4` call + `$4` put; breakevens `$92`/`$108`). The stock jumps `+6%` to `$106`, but post-event IV crushes: call reprices to `$6.00`, put to `$0.50` (`$6.50` total), handing the buyer a **`−$1.50` loss despite calling a 6% rally**. Buying short-dated options into rich IV drives retail losses structurally: SEBI's FY24–FY25 F&O studies across ~96 lakh Indian retail traders found `~91%` lost money (`₹1,05,603 crore` in FY25), bleeding to lottery OTM weeklies, theta decay, IV crush, and STT/spread drag.

---

## 4. Foreign Exchange (FX) Structure & Interest Rate Parity

Foreign Exchange is the world's largest financial market at **`~$9.6 trillion/day`** (Bank for International Settlements / BIS, April 2025). Unlike equities, FX has **no central exchange or matching engine**—it is a decentralized, 24×5 Over-the-Counter (OTC) pub/sub network following the sun from Sydney → Tokyo → London → New York.

```text
           GLOBAL OTC FX LIQUIDITY TIERS
  ┌──────────────────────────────────────────────────────┐
  │ Tier-1 Bank LPs & Non-Bank MMs (Citadel Sec., Jump)  │
  └──────────────────────────┬───────────────────────────┘
                             │ ECNs (EBS, Refinitiv)
                             │ & Direct LP API Streams
  ┌──────────────────────────▼───────────────────────────┐
  │ Regional Banks, Hedge Funds, Multinational Corporates│
  └──────────────────────────┬───────────────────────────┘
                             │ Aggregators / Brokers
  ┌──────────────────────────▼───────────────────────────┐
  │ SMEs & Retail (widest bid/ask spread)                │
  └──────────────────────────────────────────────────────┘
```

- **Settlement & CLS:** Standard spot settles **T+2**, except **USD/CAD** (and onshore USD/INR, USD/TRY, USD/PHP) at **T+1**. To eliminate Herstatt cross-timezone default risk, major banks settle via **Continuous Linked Settlement (CLS)** on a Payment-versus-Payment (PvP) basis.
- **Quoting Conventions:** Written `BASE/QUOTE` (`EUR/USD = 1.1500`; `USD/INR = 95.20`); higher means a stronger base. One **pip** is `0.0001` (`0.01` for JPY pairs; 5th decimal = pipette). USD sits on **`89.2%`** of FX legs; the ICE **DXY** tracks USD against six currencies (`57.6%` EUR, `13.6%` JPY, `11.9%` GBP, `9.1%` CAD, `4.2%` SEK, `3.6%` CHF).
- **Triangular Arbitrage:** Crosses obey `EUR/JPY = EUR/USD × USD/JPY`. If `EUR/USD = 1.1500` and `USD/JPY = 158.00` (implied `181.70`) while direct quotes `180.00`, looping `JPY → EUR → USD → JPY` locks `~0.94%`. Automated HFT engines close such gaps in microseconds (see [HFT Low-Latency Engineering](../../hft-low-latency/README.md)).

### Covered Interest Rate Parity (CIP), FX Swaps & NDFs

FX forward rates are pinned strictly by no-arbitrage between the domestic/quote rate (`r_d`) and foreign/base rate (`r_f`)—**Covered Interest Rate Parity (CIP)**:

```text
  Money-market:   F = S · (1 + r_d · T) ÷ (1 + r_f · T)
  Continuous:     F = S · e^((r_d − r_f) · T)
  Forward Points: Points = F − S   (quoted in pips)
```

**Worked CIP Check:** `EUR/USD` spot `S = 1.1000`, `r_d (USD) = 5%`, `r_f (EUR) = 3%`, `T = 0.25 yr` → `F = 1.1000 × e^(0.02 × 0.25) ≈ 1.10551` (`+55.1` forward points). Because `r_d > r_f`, USD trades at a forward discount (you need *more* USD per EUR forward). Crucially, **forward points are pure interest arithmetic, not a currency forecast**. In stressed funding regimes, balance-sheet constraints add a small **cross-currency basis** spread onto CIP.

Whereas CIP is an iron arbitrage law, **Uncovered Interest Parity (UIP)**—the theory that high-yield currencies will depreciate by their rate advantage—frequently fails. **Carry traders** exploit this by borrowing low-yield funding currencies (historically JPY) and investing in high-yield currencies or equities. Carry behaves like a short-volatility trade: smooth daily income until a risk-off shock triggers a synchronized unwind, such as **August 2024**, when a modest Bank of Japan hike (`0.1% → 0.25%`) plus weak US jobs data sparked a `~6%` weekly JPY surge and a `~12%` single-day Nikkei crash.

Three cash products dominate turnover (BIS April 2025): **Spot** (`~$2.6T/day`), **Outright Forwards** (`~$1.8T/day`—e.g., an Indian IT exporter selling 90-day USD/INR forward at `96.0` on `$1M` to lock `₹9.6 crore`), and **FX Swaps** (`~$4.0T/day`, the largest slice). An FX swap pairs a spot leg one way with a forward leg back for pure two-currency funding:

```text
  FX SWAP (Borrow INR Using USD Collateral, Zero FX Risk)
  Leg 1 (Spot, T+2):   Give USD  ───────▶  Receive INR
  Leg 2 (Fwd, 1M):     Get USD   ◀───────  Return INR
```

**Non-Deliverable Forwards (NDFs):** For capital-controlled currencies (**INR, CNY, KRW, BRL, TWD**), offshore desks trade NDFs under **ISDA/EMTA** definitions, cash-settling only the USD difference against an official fixing (e.g., RBI reference rate). Onshore India runs a **managed float** (`~$700B` reserves smoothing volatility, not a hard peg), alongside `$1,000`-lot NSE USD/INR futures.

```text
  Worked USD/INR NDF P&L (Long INR / Short USD/INR):
  Agreed NDF = 83.00 | Fixing = 83.50 | Notional = $1M
  P&L = (83.00 − 83.50) ÷ 83.50 × $1,000,000 ≈ −$5,988
```

---

## 5. FX Options, Delta-Space Vol Surfaces & FX Exotics

An FX option has **two risk-free rates**: holding the foreign (base) currency earns `r_f`, acting exactly like a continuous dividend yield `q` in Black-Scholes. **Garman-Kohlhagen (GK, 1983)** prices a European FX call (in quote currency per unit of base) as:

```text
  C = S·e^(−r_f·T)·N(d₁) − K·e^(−r_d·T)·N(d₂)
    = e^(−r_d·T) · [ F·N(d₁) − K·N(d₂) ]   (Black-76 form)

  d₁ = [ ln(F/K) + ½·σ²·T ] ÷ (σ·√T) ,   d₂ = d₁ − σ·√T
```

```python
from math import log, sqrt, exp, erf, pi

def _N(x): return 0.5 * (1.0 + erf(x / sqrt(2.0)))
def _n(x): return exp(-0.5 * x * x) / sqrt(2.0 * pi)

def gk_call(S, K, r_d, r_f, sigma, T):
    F = S * exp((r_d - r_f) * T)        # CIP forward
    v = sigma * sqrt(T)
    d1 = (log(F / K) + 0.5 * v * v) / v
    d2 = d1 - v
    df_d, df_f = exp(-r_d * T), exp(-r_f * T)
    price = df_d * (F * _N(d1) - K * _N(d2))
    return price, {
        "delta_spot": df_f * _N(d1),
        "delta_fwd":  _N(d1),
        "gamma":      df_f * _n(d1) / (S * v),
        "vega":       S * df_f * _n(d1) * sqrt(T),
    }
```

**Golden Test Vector:** `S = K = 1.10`, `r_d = 5%`, `r_f = 3%`, `σ = 10%`, `T = 0.25` → `F ≈ 1.10551`, `d₁ = 0.1250`, `d₂ = 0.0750`, **`C ≈ 0.02450 USD/EUR`** (`$24,500` premium on `€1,000,000` notional).

### FX Delta Conventions & Quoting the Vol Surface in Delta Space

Unlike equities (quoted by strike), FX desks quote implied volatility per tenor in **delta space** using three liquid benchmarks: **ATM Straddle (`σ_ATM`)**, **25-Delta Risk Reversal (`RR_25Δ`)**, and **25-Delta Butterfly (`BF_25Δ`)**.

```text
   σ  │  25Δ Put                      25Δ Call
      │     *                             *
      │       ╲                         ╱
      │         ╲         ATM         ╱
      │           *────────*────────*
      └────────────────────┴──────────────────▶ Delta
          RR = σ_25C − σ_25P    (skew / tilt)
          BF = ½(σ_25C + σ_25P) − σ_ATM (curvature)
```

Recovering wing volatilities for surface interpolation:
- `σ_25C = σ_ATM + BF_25Δ + ½·RR_25Δ`
- `σ_25P = σ_ATM + BF_25Δ − ½·RR_25Δ`

**Worked Example:** `σ_ATM = 10.0%`, `RR_25Δ = +0.5%`, `BF_25Δ = 0.3%` → `σ_25C = 10.55%`, `σ_25P = 10.05%` (positive RR indicates market paying up for base-currency upside).

**The Delta-Convention Trap:** "25-delta" depends on per-pair conventions. Short-dated majors (`≤ 1Y`, e.g., EUR/USD) use **Spot Delta** (`e^(−r_f·T)·N(d₁)`), while longer tenors or EM pairs use **Forward Delta** (`N(d₁)`). When premium is paid in the **base (foreign) currency**, that premium creates FX exposure, requiring **Premium-Adjusted Delta**: `Δ_pa = Δ_spot − C ÷ S`. Even ATM varies (Delta-Neutral Straddle vs ATM Forward); picking the wrong convention maps valid quotes to wrong strikes and silently corrupts risk.

**Vanna-Volga (VV) Pricing:** To price arbitrary strikes and exotics fast while matching ATM, RR, and BF quotes *exactly*, desks add the market cost of hedging **Vanna** (via RR) and **Volga** (via BF) onto flat-vol GK: `V_VV ≈ V_GK + w_RR·Cost(Vanna) + w_BF·Cost(Volga)`. VV is fast but not arbitrage-free in far wings, where **SABR** or **SVI** is used.

### FX Exotics & Barrier Hedging Realities

- **Barrier Options (Knock-Out `KO` / Knock-In `KI`):** Touching barrier `B` extinguishes (`KO`) or activates (`KI`) a vanilla payoff (`KO + KI = Vanilla`), cutting upfront premium.
- **Digital & One-Touch Options:** Pay fixed cash if spot finishes beyond `K` (digital) or touches `B` before expiry (One-Touch); replicated via tight call spreads (`[C(K−ε) − C(K)] ÷ ε`).
- **Target Redemption Forwards (TARFs):** Zero-cost corporate forwards giving an enhanced rate up to a profit cap (knock-out), funded by leveraged (`2×`) uncapped downside—notorious for inflicting severe corporate treasury losses during currency devaluations.
- **Discrete Barrier Monitoring & Over-Hedging:** Analytic barriers assume continuous monitoring; daily-fixing barriers require the **Broadie-Glasserman-Kou** shift (`B_adj = B · e^(±0.5826·σ·√Δt)`). Near an ITM **Reverse Knock-Out (RKO)** barrier, value drops vertically to `0` on touch—creating an unhedgeable **delta cliff** and infinite negative gamma. Desks **over-hedge** by pricing and hedging a tighter shifted barrier (`B_shift`) to fund jump-through slippage:

```text
  REVERSE KNOCK-OUT (RKO) CALL & OVER-HEDGE SHIFT
  Value
    │            ╱│  ← Discontinuous cliff at B (Γ → −∞)
    │          ╱  │
    │        ╱   .│  . . Over-hedged smoothed profile
    │      ╱   .' │      (price/hedge shifted barrier)
    └─────╱──.'───┴───────▶ Spot S
          K       B (KO)
```

---

## 6. Interview Drills, Failure Modes & 60-Second Cheat Sheet

### High-Signal Options & Greeks Interview Drills

1. **ATM Straddle Mental Math (`≈ 0.8·S·σ·√T`):** Near ATM (`S = F`), `N(σ√T/2) ≈ 0.5 + (σ√T/2) ÷ √(2π)`, giving `C_ATM ≈ 0.4·S·σ·√T` (`1/√(2π) ≈ 0.3989`), so an ATM straddle costs **`≈ 0.8·S·σ·√T`** (`S = 100, σ = 20%, T = 1` → Call `≈ $8`, Straddle `≈ $16`).
2. **Same-Strike Calls & Puts Share Identical `Γ` and `ν`:** Differentiate Put-Call Parity (`C − P = S − K·e^(−rT)`) once in `S` (`Δ_C − Δ_P = 1`), twice in `S` (`Γ_C − Γ_P = 0`), and once in `σ` (`ν_C − ν_P = 0`).
3. **Short-Gamma Crash Squeeze:** Dealers net short puts (`Γ < 0`) see delta turn more negative as markets fall, forcing mechanical futures selling into weakness and amplifying realized volatility.
4. **Vanna & Charm Dealer Flows:** After a benign CPI/FOMC print drops IV (`Δσ < 0`), dealers short OTM puts (negative Vanna) see put deltas shrink toward `0` and **buy back** short hedges ("vanna rallies"). Overnight, **Charm (`∂Δ/∂t`)** decays OTM deltas toward `0`, driving mechanical dealer rebalance flows even on flat days.

### Failure Modes & Production Traps

| Failure Mode | Root Cause | Production Impact | Desk Fix / Defense |
| :--- | :--- | :--- | :--- |
| **Earnings IV Crush** | Bought rich event IV | Lose money despite right move | Spreads / sell defined-risk vol |
| **0DTE / Pin Blow-Up** | Short ATM `Γ → ∞` at `T→0` | Assignment gap / huge slippage | Close early; cap short gamma |
| **FX Delta Mismatch** | Wrong spot/fwd/PA delta | Corrupted strike-vol surface | Per-pair config & golden tests |
| **RKO Barrier Cliff** | Discontinuous `Δ` at `B` | Unhedgeable jump-through loss | Barrier shift / over-hedge |
| **Carry / Short-Vol Ruin** | Sized to mean, not tail | Multi-year P&L erased in days | Tail sizing; long cheap wings |
| **Noisy MC Greeks** | Fresh RNG per bump | Wildly inaccurate hedge ratios | Common Random Numbers / AAD |

### 60-Second Cheat Sheet

- **Gamma-Theta Rent:** `P&L ≈ ½·Γ·S²·(r_real² − σ_imp²·Δt)`. Long gamma scalps realized vol vs implied vol; short gamma collects theta rent until a jump collects the bill.
- **Time-Horizon Split:** `Γ` and `Θ` explode ATM as `T → 0` (0DTE/weeklies); `ν` scales with `√T` (long-dated options own volatility risk).
- **Smile & VIX:** Equities show crash-o-phobia left skew; commodities show supply-squeeze right skew; FX shows a delta-space smile. VIX & India VIX are model-free `1/K²`-weighted variance-swap strips (`VIX ÷ √252 ≈` daily move).
- **FX Parity & GK:** `F = S·e^((r_d−r_f)T)` is pure interest arithmetic (never a forecast); **Garman-Kohlhagen** is Black-Scholes with `r_f` acting as dividend yield `q`.
- **FX Surface & Exotics:** Quote per tenor via `σ_ATM`, `RR_25Δ = σ_25C − σ_25P`, `BF_25Δ = ½(σ_25C + σ_25P) − σ_ATM`; verify Spot/Forward/Premium-Adjusted delta conventions; price fast with Vanna-Volga (or SABR/SVI for arbitrage-free wings); over-hedge near RKO barriers.

---

← [04. Futures, Options & Black-Scholes](04-futures-options-and-black-scholes.md) · [Index](../README.md) · Next: [06. Bonds, Yield Curves, Commodities & Macro →](06-bonds-rates-commodities-and-macro.md)
