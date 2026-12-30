← [03. Brokers, Exchanges, Clearing & HFT](../01-markets-and-microstructure/03-brokers-exchanges-clearing-and-hft-strategies.md) · [Index](../README.md) · Next: [05. The Greeks, Volatility & FX Derivatives →](05-the-greeks-volatility-and-fx-derivatives.md)

# 04. Futures, Options & Black-Scholes Pricing

A derivative is never priced by guessing market direction—it is priced by building an exact replicating portfolio out of spot and financing so no-arbitrage forces a single fair value.

**Reading time:** ~14 min

---

## 1. The Mental Model: No-Arbitrage Replication

Two traders stare at a stock at `100`: one forecasts `130`, the other `70`. Despite polar-opposite views, both must agree on the exact price of a futures contract or call option *today*, or an automated arbitrageur harvests free cash off whoever misquoted.

That invariant is **no-arbitrage replication**: if you can manufacture a derivative's exact future payoff from assets you already price (spot shares + risk-free borrowing/lending), then the derivative *must* cost the exact sum of its ingredients. Your directional view is already priced into today's spot `S₀`; derivatives are priced *relative* to `S₀`.

```text
           NO-ARBITRAGE DERIVATIVES SPINE
  ┌────────────────────────────────────────────────────┐
  │  Spot S + Financing r                              │
  │     ├──▶ Linear Obligation (Payoff: S_T − F)       │
  │     │      └─▶ Cost-of-Carry Futures               │
  │     │          F = S · e^((r − q)·T)               │
  │     └──▶ Asymmetric Choice (max(S_T − K, 0))       │
  │            ├─▶ Static Box: Put-Call Parity         │
  │            └─▶ Dynamic Copy: Δ·S − B               │
  │                  └─▶ CRR Binomial Tree (N → ∞)     │
  │                        └─▶ Black-Scholes PDE       │
  └────────────────────────────────────────────────────┘
```

Futures separate *price agreement* from *settlement date*, creating a straight-line obligation. Options add an `if (favorable) exercise else walk away` branch for an upfront **premium**, bending that line into a hockey stick. Every model below—cost-of-carry, put-call parity, binomial trees, and Black-Scholes-Merton—is the exact same replication argument scaled from one static trade to continuous dynamic re-hedging.

---

## 2. Futures & Forwards: Cost-of-Carry, Margin & Curve Shape

A **forward** is a bespoke Over-the-Counter (OTC) promise between two counterparties to trade an asset at fixed price `F` on future date `T`. A **future** is the industrialized exchange-traded version: standardized lots and expiries, novated through a Central Counterparty (CCP) clearinghouse that acts as buyer to every seller and seller to every buyer, settling P&L *every day*.

| Feature | Forward (OTC) | Future (Exchange) |
| :--- | :--- | :--- |
| Terms | Custom size & date | Standardized lot & expiry |
| Credit risk | Bilateral default risk | Clearinghouse guarantee |
| Cash flows | Lump sum at expiry | Daily Mark-to-Market |
| Liquidity | Hard to unwind early | Deep order book, exit fast |

### Cost-of-Carry & Cash-and-Carry Arbitrage

Postponing spot ownership forces someone else to finance and hold the underlying until expiry `T`. With continuous risk-free rate `r`, dividend/foreign yield `q`, commodity storage/insurance cost `c`, and **convenience yield** `y` (the non-monetary benefit of physically holding a scarce commodity *now*, e.g., keeping a refinery running during a supply crunch):

```text
  Financials:   F = S · e^((r − q)·T)
  Commodities:  F = S · e^((r + c − y)·T)
```

**Worked Cash-and-Carry Arbitrage:** Suppose an equity index sits at `S = 100`, `r = 6%`, `q = 1.5%`, `T = 0.5 yr`. Fair futures value is `F_fair = 100 × e^((0.06 − 0.015) × 0.5) ≈ 102.28`. If exuberant buyers push the 6-month future to `103.50`: borrow `100` at `6%`, buy the spot index basket, and **sell** the future at `103.50`. Collect `1.5%` dividends while paying `6%` interest (net delivery cost `102.28`), deliver at `103.50`, and lock **`1.22` risk-free** regardless of where spot ends. If `F < F_fair`, index-arb desks run **reverse cash-and-carry** (short spot, lend cash at `r`, buy the cheap future), pinning `F` within ticks of fair value.

### Basis, Convergence, Contango vs Backwardation & Roll Yield

Define **basis** as `Basis = S − F` (some desks use `F − S`, so always verify sign). As `T → 0`, the carry term vanishes and `F → S`, forcing `Basis → 0` mechanically at expiry because an expiring future *is* spot.

```text
  CONVERGENCE (Contango)        FORWARD CURVE SHAPES
  Price                         Price
   │ F ●___                      │      ___ Contango (F>S)
   │       ---●___               │   ●--    carry > yield
   │              ---● F=S       │ ●-
   │ S ○─────────────●           │ ●___ Backwardation
   └─────────────────▶ t         │     --●___ (F<S)
   t=0             t=T           └───────────▶ Expiry T
```

- **Contango (`F > S`):** Normal for equity indices (`r > q`) and amply supplied commodities (`r + c > y`). Long futures drift *down* toward spot as `T → 0`.
- **Backwardation (`F < S`):** Occurs when physical scarcity drives `y > r + c` (or high yields exceed `r`). Long futures drift *up* toward spot.
- **Roll Yield & Why USO / VXX Bleed:** Exchange-Traded Funds (ETFs) holding futures—like **USO** (WTI crude oil) or **VXX** (Cboe Volatility Index / VIX futures)—cannot take delivery. Every roll cycle they sell cheaper expiring contracts and buy pricier next-month contracts. In persistent **contango**, each new contract drifts down toward spot, creating relentless **negative roll yield** ("contango bleed"): even if spot finishes flat, a contango ETF can lose 20–50%+ over a year. Backwardation reverses this into positive roll yield.

### Daily Mark-to-Market (MTM), Margin & Real Venues

Opening a future requires no upfront purchase price—only **initial margin** (collateral, typically 5–20% of notional), creating `Leverage ≈ Notional ÷ Margin`. Every evening the clearinghouse settles the day's move in cash (**variation margin**). If equity drops below **maintenance margin**, a **margin call** demands an immediate top-up back to initial margin or forced liquidation follows.

**Worked MTM Trace** (Long 1 future at `F = 100`, Initial = `12`, Maintenance = `9`, `8.3×` leverage):

| Day | Settle (P&L) | Balance | Action |
| :--- | :--- | :--- | :--- |
| 0 | 100 (—) | 12 | Post initial margin |
| 1 | 102 (+2) | 14 | Variation credited |
| 2 | 97 (−5) | 9 | At floor (no call) |
| 3 | 95 (−2) | 7 | Margin call: wire +5 → 12 |
| 4 | 99 (+4) | 16 | Rebound credited |

Daily MTM resets clearinghouse credit risk to near zero every night—turning paper losses into immediate cash demands.

- **US (CME):** **E-mini S&P 500 (ES)** has a `$50 × index` multiplier (`0.25 pt = $12.50` tick; ~`$300k–$375k` notional), **Micro E-mini (MES)** is `$5 × index`. Quarterly Mar/Jun/Sep/Dec 3rd-Friday expiries, **cash-settled**.
- **India (NSE):** SEBI targets ₹15–20 lakh notional per lot (**NIFTY 50** = `65`, **Bank NIFTY** = `30` post-Jan 2026 revision; always re-verify). NSE expires on **Tuesday** (BSE Thursday) since Sep 2025. Index futures are **cash-settled**, while **single-stock futures** (Reliance, HDFC Bank) are **physically settled** since Oct 2019—holding to expiry forces full share delivery. NSE enforces upfront **SPAN (99% 1-day worst-case) + Exposure** peak margin (~12.5–20% of notional) with intraday snapshots, plus `0.02%` sell-side Securities Transaction Tax (STT).

---

## 3. Options Fundamentals, The Chain & Put-Call Parity

An **option** breaks a future's linear symmetry: the **buyer (long)** pays an upfront **premium** for the *right, not obligation* to buy (**Call**) or sell (**Put**) at fixed strike `K`. The **writer (short)** collects the premium and inherits the obligation.

- **Payoff at expiry:** Long Call `max(S_T − K, 0)`; Long Put `max(K − S_T, 0)`.
- **Profit (P&L):** Payoff minus premium (`c` or `p`); short side is the mirror image. Breakevens: Call `K + c`, Put `K − p`.

```text
  LONG CALL (K=100, c=4)       SHORT CALL (K=100, c=4)
  P&L               /          P&L
    0 ───────────┬─/──▶ S       +4 ──────────┬
   -4 ───────────┴/              0 ──────────┴─\──▶ S
                100 104                     100 \ (unlim)

  LONG PUT (K=100, p=4)        SHORT PUT (K=100, p=4)
  P&L  \                       P&L
    0 ──\──┬──────────▶ S       +4        ┌────────
   -4    \─┴──────────           0 ────┬─/────────▶ S
         96 100                       96/ 100 (max -96)
```

Every premium splits cleanly into **Intrinsic Value** (`max(S − K, 0)` call, `max(K − S, 0)` put—immediately exercisable cash) plus **Extrinsic / Time Value** (`Premium − Intrinsic ≥ 0`, peaking At-The-Money and decaying to zero at expiry).

- **In-The-Money (ITM):** Positive intrinsic (`S > K` call; `S < K` put). *Trap:* ITM ≠ profitable until spot clears breakeven (`K + c` or `K − p`).
- **At-The-Money (ATM):** `S ≈ K`. Pure time value, maximum uncertainty.
- **Out-Of-The-Money (OTM):** Zero intrinsic (`S < K` call; `S > K` put); 100% decaying time value.

### American vs European Exercise (Early-Exercise Rules)

**European** options exercise only at `T` (still tradeable anytime): **SPX** (`$100` multiplier, cash-settled, ~60% of 2025 volume in Zero Days to Expiry / **0DTE** dailies) and **NIFTY 50 / SENSEX** (cash-settled; SEBI limits each exchange to one weekly benchmark—NIFTY Tuesday, SENSEX Thursday; sell-side option STT `0.15%` from Apr 2026). **American** options exercise any day: US equity/ETF options (**AAPL**, **SPY**, 100 shares, physically settled, Options Clearing Corporation / OCC cleared). Note: Indian single-stock options are European-style yet **physically settled**—holding ITM contracts to expiry triggers full share delivery.

1. **Almost NEVER early-exercise a non-dividend American Call:** Because `C_Am ≥ S − K·e^(−rT) > S − K`, exercising early throws away both remaining time value *and* interest on `K`. Selling the call in the order book always yields strictly more cash—except the night before a large ex-dividend date when `Dividend > Time Value + Interest Saved` (causing early assignment on short US covered calls).
2. **DO early-exercise a deep-ITM American Put when `r > 0`:** A put's max payoff is capped at `K` (`S ≥ 0`). When deep ITM with near-zero time value, exercising early lets you invest `K` at rate `r` immediately; once interest `r·K` exceeds the tiny remaining upside insurance, early exercise is optimal.

### Reading an Option Chain & Debunking "Max Pain"

An option chain places strikes down the center, Calls left, Puts right (illustrative NIFTY snapshot near `23,000`):

```text
         CALLS            STRIKE           PUTS
  OI   ΔOI  IV  Bid/Ask  │      │ Bid/Ask  IV  ΔOI   OI
  ────────────────────── │      │ ──────────────────────
  1.2k +0.1 15% 258/262  │22,800│  18/20   16% +0.4 2.1k
  3.4k +0.9 14% 140/144  │23,000│ 142/146  14% +0.8 3.1k
  5.6k +1.4 13%  64/ 67  │23,200│ 330/334  15% -0.2 4.8k
```

- **Bid/Ask & IV:** Always check live spread (never stale Last Traded Price) and Implied Volatility (IV).
- **Volume vs Open Interest (OI):** Volume is today's *flow*; OI is live *stock* of open contracts. A trade changes OI by `+1` only if *both* sides open, `0` on a transfer, and `−1` if both close. Rising price + rising OI = fresh conviction; rising price + falling OI = short covering.
- **Max Pain Myth vs Dealer Positioning:** Retail folklore calls "Max Pain" (strike minimizing aggregate buyer payout) a manipulated magnet. In reality, market makers (**Jane Street**, **Citadel Securities**, **Optiver**) dynamically delta-hedge rather than hold naked directional bets. Real expiry-day pinning near heavy-OI strikes comes from **dealer gamma hedging**: long-gamma dealers sell rallies and buy dips around a large strike, suppressing movement.

### Put-Call Parity, Synthetics & Box Spread Financing

For European options sharing `K` and `T`, no-arbitrage locks calls and puts model-independently:

```text
  C − P  =  S·e^(−q·T) − K·e^(−r·T)
```

**Proof (`q = 0`):** Box A (`+Call − Put`) pays `S_T − K` whether `S_T > K` or `S_T ≤ K`. Box B (`+Share − Borrow K·e^(−rT)`) also pays `S_T − K`. Identical payoffs force identical cost today. **Worked Check:** `S = K = 100, r = 5%, q = 0, T = 1` → `C − P = 100 − 95.12 = 4.88`. An ATM call at `10.45` forces the put to `5.57` purely from rate carry, not bullishness.

Rearranging parity builds **synthetics**: **Synthetic Long Stock** = `Long Call + Short Put`; **Synthetic Short Stock** = `Short Call + Long Put`; **Synthetic Call** = `Long Stock + Long Put`. Pairing a Synthetic Long at `K₁` (`+C₁ − P₁`) with a Synthetic Short at `K₂` (`−C₂ + P₂`) forms a **Box Spread** with riskless expiry payoff `K₂ − K₁`, locking fair value to `(K₂ − K₁)·e^(−rT)`. Desks use European **SPX box spreads** as OCC-cleared repo financing—or buy mispriced boxes below present value for risk-free arbitrage.

---

## 4. Pricing Intuition: Binomial Trees & Risk-Neutral Valuation

Strip the world to one step (`Δt = 1`), `S₀ = 100`, `K = 100`, continuous `r = 5%` (`e^(0.05) = 1.05127`, `e^(−0.05) = 0.95123`). Spot moves either up to `110` (`u = 1.10`, `C_up = 10`) or down to `90` (`d = 0.90`, `C_dn = 0`).

```text
                        ● S_up = 110  (C_up = 10)
                       ╱
   S₀ = 100 (C₀ = ?) ─●
                       ╲
                        ● S_dn =  90  (C_dn =  0)
```

### 1-Step Replicating Portfolio (Why `μ` Vanishes)

Replicate the call by buying `Δ` shares and borrowing cash `B` at `r`:

```text
  Up state:   Δ·110 − B·e^(0.05) = 10
  Down state: Δ· 90 − B·e^(0.05) =  0
```

1. **Hedge ratio `Δ`:** Subtract down from up so `B` cancels: `Δ = (10 − 0) ÷ (110 − 90) =` **`0.50` shares**.
2. **Loan `B`:** From down state, `0.50 × 90 = B × 1.05127` → **`B = 45 × 0.95123 = 42.805`**.
3. **Fair price = cost of copy:** `C₀ = Δ·S₀ − B = 50 − 42.805 =` **`7.195`** (at `r = 0%`, `C₀ = 5.00`; positive `r` lifts calls because paying `K` is deferred).

If the call quoted `9.00`, you would sell it (`+9.00`), buy `0.50` shares (`−50.00`), and borrow `42.805` (`+42.805`)—pocketing **`1.805` risk-free** while the hedge covers both expiry states exactly.

Notice the stock's expected return `μ` (real-world up probability) **never appeared**. Because the hedged bundle is riskless, it must earn `r`. Rearranging `C₀ = Δ·S₀ − B` gives **risk-neutral valuation**:

```text
  C₀ = e^(−r·Δt) · [ p*·C_up + (1 − p*)·C_dn ]
  p* = (e^(r·Δt) − d) ÷ (u − d)
```

Check: `p* = (1.05127 − 0.90) ÷ (1.10 − 0.90) = 0.75636` → `C₀ = 0.95123 × (0.75636 × 10) =` **`7.195`** ✓. `p*` is **not** a directional forecast—it is the unique pricing weight making expected stock growth equal `r` (`p*·u + (1 − p*)·d = e^(rΔt)`).

### Multi-Step Cox-Ross-Rubinstein (CRR) Binomial Tree

Split maturity `T` into `N` steps (`Δt = T ÷ N`) and calibrate jumps to annualized volatility `σ`: `u = e^(+σ·√Δt)`, `d = 1 ÷ u = e^(−σ·√Δt)`. Because `u × d = 1`, paths recombine into `N + 1` leaves instead of `2^N`, enabling fast backward-induction Dynamic Programming—and trivial **American early exercise** (`max(continuation, intrinsic)`) at every node:

```text
                       ● S·u²  (leaf payoff)
                      ╱
             ● S·u ──●
            ╱         ╲
   S₀ ─────●           ● S·u·d = S₀  (recombines!)
            ╲         ╱
             ● S·d ──●
                      ╲
                       ● S·d²  (leaf payoff)
```

```python
from math import exp, sqrt

def crr_price(S, K, r, sig, T, N, call=True, am=False):
    dt = T / N
    u = exp(sig * sqrt(dt))
    d = 1.0 / u
    disc = exp(-r * dt)
    p = (exp(r * dt) - d) / (u - d)

    vals = []
    for i in range(N + 1):
        st = S * (u ** i) * (d ** (N - i))
        vals.append(max(st - K, 0.0) if call
                    else max(K - st, 0.0))

    for step in range(N - 1, -1, -1):
        for i in range(step + 1):
            ev = p * vals[i + 1] + (1.0 - p) * vals[i]
            cont = disc * ev
            if am:
                st = S * (u ** i) * (d ** (step - i))
                intr = (max(st - K, 0.0) if call
                        else max(K - st, 0.0))
                vals[i] = max(cont, intr)
            else:
                vals[i] = cont
    return vals[0]
```

As `N → ∞`, the discrete binomial tree converges to a continuous **lognormal** distribution → Black-Scholes-Merton.

---

## 5. Black-Scholes-Merton (BSM): PDE, Closed Form & Reality

In continuous time, stock price `S` follows **Geometric Brownian Motion (GBM)**: `dS = μ·S·dt + σ·S·dW`, where `dW` is a standard Brownian shock (`E[dW] = 0`, `Var(dW) = dt`). Because standard deviation scales with **`√t`**, desks convert annualized vol to daily vol via `σ ÷ √252` (`16%` annual ≈ `1%` daily move).

### Dynamic Delta-Hedging → The BSM PDE

Hold one option `V(S, t)` and short `Δ = ∂V/∂S` shares (`Π = V − Δ·S`). By Itô's Lemma, `dV` picks up a second-order curvature term `½·σ²·S²·(∂²V/∂S²)·dt` from `(dW)² = dt` (see [07. Quant Probability](../03-quant-math-engineering-and-interviews/07-quant-probability-statistics-and-alpha-signals.md)). Subtracting `(∂V/∂S)·dS` **eliminates both `dW` (randomness) and `μ` (drift)**. Setting the riskless portfolio return `dΠ = r·Π·dt` yields the **BSM Partial Differential Equation (PDE)** (for `q = 0`):

```text
  ∂V/∂t + ½·σ²·S²·(∂²V/∂S²) + r·S·(∂V/∂S) − r·V = 0
  └─┬─┘   └───────┬───────┘   └────┬────┘   └┬─┘
  Theta      Gamma gain       Spot carry   Funding
```

This is a conservation law: the **theta** (time decay rent) a long-option holder bleeds is funded by the **gamma** convexity earned as `S` moves with volatility `σ`.

### Closed-Form Formulas & Meaning of `N(d₁)` vs `N(d₂)`

Solving the PDE with continuous dividend yield `q` gives European Call and Put prices, where `N(x) = 0.5 × (1 + erf(x ÷ √2))` is the standard normal Cumulative Distribution Function (CDF):

```text
  C = S·e^(−q·T)·N(d₁) − K·e^(−r·T)·N(d₂)
  P = K·e^(−r·T)·N(−d₂) − S·e^(−q·T)·N(−d₁)

  d₁ = [ ln(S ÷ K) + (r − q + ½·σ²)·T ] ÷ (σ·√T)
  d₂ = d₁ − σ·√T
```

- **`N(d₂)`:** **Risk-neutral probability of expiring ITM** (`S_T > K`), weighting the discounted strike payment `K·e^(−rT)`.
- **`N(d₁)`:** **Hedge ratio `Δ`** (for `q = 0`; `e^(−qT)·N(d₁)` with dividends) *and* the exercise probability under the stock-numéraire measure. `d₁ > d₂` by `+σ·√T` because exercise occurs precisely when `S_T` is high (`+½·σ²` log-return convexity shift).

| Input Rising (↑) | Call Value | Put Value | Economic Reason |
| :--- | :--- | :--- | :--- |
| Spot `S` ↑ | **↑ Up** | ↓ Down | Moves call ITM, put OTM |
| Strike `K` ↑ | ↓ Down | **↑ Up** | Raises buy/sell threshold |
| Rate `r` ↑ | ↑ Up | ↓ Down | Cheaper PV of deferred `K` |
| Time `T` ↑ / Vol `σ` ↑ | **↑ Up** | **↑ Up** | Wider cloud; capped loss* |

*\*Deep-ITM European puts with high `r` can lose slight value as `T` increases because receiving `K` is delayed.*

### Golden Test Vector, Python Pricer & Implied Vol

Benchmark any pricer against `S = 100, K = 100, r = 0.05, q = 0, σ = 0.20, T = 1.0`: `σ·√T = 0.20`, `d₁ = (0 + 0.07) ÷ 0.20 = 0.35`, `d₂ = 0.15`, `N(0.35) = 0.6368`, `N(0.15) = 0.5596`, `e^(−0.05) = 0.9512`. **Call:** `100(0.6368) − 95.12(0.5596) =` **`10.45`** (ATM sanity rule at `r ≈ 0`: `0.4·S·σ·√T = 8.00`; `Δ = 0.637`). **Put (parity):** `10.45 − 100 + 95.12 =` **`5.57`**.

```python
from math import erf, exp, log, sqrt

def norm_cdf(x: float) -> float:
    return 0.5 * (1.0 + erf(x / sqrt(2.0)))

def bsm_price(S, K, r, q, sig, T, call=True):
    vt = sig * sqrt(T)
    drift = (r - q + 0.5 * sig * sig) * T
    d1 = (log(S / K) + drift) / vt
    d2 = d1 - vt
    sq, kr = S * exp(-q * T), K * exp(-r * T)
    if call:
        return sq * norm_cdf(d1) - kr * norm_cdf(d2)
    return kr * norm_cdf(-d2) - sq * norm_cdf(-d1)
```

In production, desks run BSM **backwards**: feed live market prices into a Newton-Raphson / Brent root-finder to quote **Implied Volatility (IV)**. Note that **Cboe VIX** (~16 normal, >30 in shocks) and **India VIX** (~14 normal) are *not* single ATM BSM inversions—they aggregate a model-free variance-swap strip weighting OTM strikes by `1 ÷ K²` across the entire smile.

### The 7 BSM Assumptions vs Real-Market Violations

| BSM Assumption | Real-Market Violation | Production Fix |
| :--- | :--- | :--- |
| 1. Lognormal GBM | Fat tails, 1987 ~20σ crash | Jump-diffusion (Merton) |
| 2. Constant `σ` | Vol smile, skew, regimes | Vol surface, SABR, Heston |
| 3. Continuous hedge | Discrete fills, bid/ask | Slippage & gamma bands |
| 4. Zero frictions | STT, fees, short limits | Impact & HTB borrow cost |
| 5. Constant `r` | Stochastic yield curve | Rate curves, GK for FX |
| 6. No/flat div `q` | Discrete ex-date drops | PV-div adjust, trees |
| 7. European only | US equity early exercise | CRR lattice, FDM PDEs |

Fat left tails drive institutional demand for crash puts, bending flat `σ` into a steep **volatility skew**. That surface—and the Greeks that hedge it—dominates [Chapter 05](05-the-greeks-volatility-and-fx-derivatives.md); numerical PDEs and Monte Carlo live in [Chapter 08](../03-quant-math-engineering-and-interviews/08-numerical-pricing-monte-carlo-and-pde-methods.md).

---

## 6. Failure Modes, Traps & 60-Second Cheat Sheet

| Failure Mode / Trap | Why It Hurts | Production Defense |
| :--- | :--- | :--- |
| Sizing by margin | 8–15× leverage wipes cash | Size strictly by notional |
| Ignoring delivery | ITM stock F&O forces shares | Roll or close before expiry |
| Buying OTM 0DTEs | Pure theta + spread bleed* | Compare IV vs realized vol |
| Holding USO / VXX | Contango roll-yield decay | Never hold as spot proxy |
| Reading `p*` as odds | `p*` / `N(d₂)` ≠ real prob | Separate drift from hedge |
| Flat `σ` on wings | Underprices crash puts | Price off strike-wise IV |

*\*SEBI studies found ~91% of individual Indian F&O traders lost money (₹1.05 lakh crore net loss in FY25; ~₹1.8 lakh crore over FY22–FY24), driven largely by short-dated option decay, spreads, and taxes.*

```text
  60-SECOND CHEAT SHEET (DERIVATIVES & BSM)
  ──────────────────────────────────────────────────────
  Futures carry:  F = S · e^((r + c − y)·T); Basis = S−F
  Contango (F>S): negative roll yield; Back. (F<S): pos.
  Put-Call Par.:  C − P = S·e^(−qT) − K·e^(−rT)
  Synthetics:     Long Stock = +C − P; Box = riskless r
  Early Exercise: Non-div Call = NO; Deep-ITM Put = YES
  1-Step Hedge:   Δ = (C_u−C_d)/(S_u−S_d); C = Δ·S − B
  Risk-Neutral:   p* = (e^(rΔt) − d) ÷ (u − d)  (no μ!)
  CRR Lattice:    u = e^(σ√Δt), d = 1/u (recombining)
  BSM Call:       S·e^(−qT)·N(d₁) − K·e^(−rT)·N(d₂)
  Vol Scaling:    Daily vol = Annual σ ÷ √252 (√T law)
  Golden Vector:  S=K=100, r=5%, σ=20%, T=1 → C=10.45
```

- **Next:** Differentiate BSM across every input to master **Delta, Gamma, Vega, Theta, Rho**, dynamic hedging P&L, **Volatility Surfaces**, and **FX Garman-Kohlhagen** in [Chapter 05](05-the-greeks-volatility-and-fx-derivatives.md).

---

← [03. Brokers, Exchanges, Clearing & HFT](../01-markets-and-microstructure/03-brokers-exchanges-clearing-and-hft-strategies.md) · [Index](../README.md) · Next: [05. The Greeks, Volatility & FX Derivatives →](05-the-greeks-volatility-and-fx-derivatives.md)
