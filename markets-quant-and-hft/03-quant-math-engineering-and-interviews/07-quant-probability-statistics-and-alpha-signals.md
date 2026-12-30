← [06. Bonds, Yield Curves, Commodities & Macro](../02-derivatives-rates-and-macro/06-bonds-rates-commodities-and-macro.md) · [Index](../README.md) · Next: [08. Numerical Pricing: Monte Carlo, PDEs & AAD →](08-numerical-pricing-monte-carlo-and-pde-methods.md)

# 07. Quant Probability, Statistics & Alpha Signals

Quantitative finance is one unified discipline seen through three lenses—pricing random payoffs without arbitrage, extracting fragile signals from noisy non-stationary series, and quoting under adverse selection.

**Reading time:** ~15 min

---

## 1. The Mental Model: Probability → Stochastic Math → Alpha

Every trading desk solves a different slice of the same uncertainty problem. Options market makers (**Jane Street, Optiver, Citadel Securities, SIG**) live on raw expected value (EV), conditioning, and inventory skew. Derivatives pricing desks live on continuous-time stochastic calculus and risk-neutral replication. Statistical arbitrage and alpha-research pods (**Two Sigma, AQR, D. E. Shaw, WorldQuant, XTX, Hudson River Trading / HRT**) live on low signal-to-noise ratio (SNR) time-series econometrics and ruthless anti-overfitting discipline.

```text
               THE QUANT MATH SPINE
  ┌────────────────────────────────────────────────────┐
  │ 1. PROBABILITY & EV (Market Making & Risk Sizing)  │
  │    Conditioning · Indicators · Markov · OST · Kelly│
  │                         │                          │
  │                         ▼                          │
  │ 2. STOCHASTIC CALCULUS (Derivatives Pricing)       │
  │    Random Walk → Brownian (dW)²=dt → Itô → E^Q[·]  │
  │                         │                          │
  │                         ▼                          │
  │ 3. TIME-SERIES & ALPHA (Signal Research & ML)      │
  │    OLS/Ridge · GARCH · Cointegration · IC · CPCV   │
  └────────────────────────────────────────────────────┘
```

Master the bridge between these three layers and quant interviews stop feeling like trivia: Gambler's Ruin *is* discrete Brownian hitting time; `(dW)² = dt` *is* why volatility drags geometric returns by `½σ²`; and a backtest with a Sharpe ratio of `3.0` is usually just Bayes' base-rate fallacy wearing a Python wrapper.

---

## 2. Core Probability, Markov Chains, Martingales & Kelly

### The Six High-Leverage Probability Moves

Almost every desk and interview probability problem collapses to six structural tools—name the tool out loud before touching algebra:

| Tool | Trigger / Signature | Core Identity |
| :--- | :--- | :--- |
| Conditioning | "Until first X" / staged | `E[X] = E[E[X│Y]]` |
| Bayes Updating | "Given observed E..." | Count natural freqs |
| Linearity + Ind. | "Expected count of..." | `E[ΣIᵢ] = ΣP(Eᵢ)` |
| Symmetry / Order | Uniform gaps / relabel | `E[max Uₙ] = n/(n+1)` |
| Markov States | Pattern wait / ruin | `Eᵢ = 1 + ΣPᵢⱼEⱼ` |
| Martingale + OST | Fair game + stop time | `E[X_T] = E[X₀]` |

- **Law of Total Expectation & Total Variance:** Conditioning splits uncertainty cleanly: `E[X] = E[E[X│Y]]` and `Var(X) = E[Var(X│Y)] + Var(E[X│Y])` (average conditional variance plus variance of the conditional mean).
- **Bayes Updating & Base Rates:** Suppose a rare regime occurs in `1` of `1,000` cases and a detector is `99%` accurate both ways. Convert to natural counts over `100,000` trials: `100` true cases give `99` true positives, while `99,900` false cases give `999` false positives → `P(true │ +) = 99 ÷ (99 + 999) ≈ 9%`. Signal accuracy without base-rate priors misleads. Similarly, in the **two-children trap**, `{BB, BG, GB, GG}` conditioned on "at least one boy" drops `GG` → `P(BB) = 1/3`, whereas "elder is a boy" drops `GB, GG` → `1/2` (same information-revelation logic behind Monty Hall's `2/3` switch edge).
- **Linearity of Expectation & Indicators (No Independence Needed!):** `E[aX + bY] = a·E[X] + b·E[Y]` holds *even when variables are strongly dependent*. Set indicator `Iᵢ = 1` if event `i` occurs else `0`, so `E[Iᵢ] = P(event i)`:
  - **Hat-check / Matching:** `n` hats returned randomly → each person matches with `P = 1/n`, so `E[matches] = n × (1/n) = 1` for *every* `n` (probability of zero matches converges to `1/e ≈ 0.368`).
  - **Coupon Collector:** Waiting for the `k`-th new coupon out of `n` is geometric with `p = (n − k + 1)/n`, so total expected draws is `n·Hₙ = n·(1 + ½ + ... + 1/n) ≈ n·(ln n + 0.577)`. Rolling all 6 die faces takes `6 × 2.45 = 14.7` rolls.
- **Symmetry & Order Statistics:** For `n` i.i.d. `Uniform(0,1)` draws, `P(max ≤ x) = xⁿ`, giving density `n·xⁿ⁻¹` and `E[max] = n/(n + 1)` (by symmetry `E[min] = 1/(n + 1)`, expected gap between `k`-th and `(k+1)`-th order statistics is `1/(n + 1)`). In a shuffled 52-card deck, 4 aces split the 48 other cards into 5 equal expected gaps of `48/5 = 9.6`, placing the first ace at position `(52 + 1)/(4 + 1) = 10.6`. In an alternating first-to-roll-a-six race, conditioning on roll 1 gives `p = 1/6 + (5/6)(1 − p) → p = 6/11 ≈ 0.545`. To extract a fair bit from an unknown biased coin (`p`), flip pairs: `HT → 1`, `TH → 0`, retry `HH/TT` (von Neumann extractor; both kept pairs have probability `p(1 − p)`).

### Markov Chains, Absorbing States & The `HH` vs `HT` Trap

For any absorbing Markov chain, set `E_target = 0` and solve `Eᵢ = 1 + Σⱼ P(i → j)·Eⱼ`. Collapse symmetric states first—an ant walking randomly on a cube's edges has 8 vertices but only 4 distance classes (`0, 1, 2, 3`), collapsing the system to 3 equations yielding **10 steps** to the opposite corner (and `2` steps on a triangle).

**Consecutive Heads (`HH`) vs `HT` Symmetry Trap:** Waiting for `HH` takes **6** fair flips on average (`2^(n+1) − 2` for `n` heads), while `HT` takes only **4**! Why? Failing after `H` on `HH` throws away all progress, whereas getting another `H` while waiting for `HT` leaves you *still* one flip from winning:

```text
  WAIT FOR HH (E₀ = 6)
  T(½)  ┌──┐  H(½) ┌──┐  H(½)
  └───▶ │S₀│ ────▶ │S₁│ ────▶ WIN
        └──┘ ◀──── └──┘
             T(½) (RESET!)
  E₀ = 1 + ½E₁ + ½E₀,  E₁ = 1 + ½E₀  →  E₀ = 6

  WAIT FOR HT (E₀ = 4)
  T(½)  ┌──┐  H(½) ┌──┐  T(½)
  └───▶ │S₀│ ────▶ │S₁│ ────▶ WIN
        └──┘       └──┘ ◀─┐
                    H(½)──┘ (KEEPS H!)
  E₀ = 1 + ½E₁ + ½E₀,  E₁ = 1 + ½E₁  →  E₁ = 2, E₀ = 4
```

In head-to-head races of length `≥ 3` (**Penney's Game**), this overlap asymmetry makes the game **non-transitive**: for any pattern your opponent picks, a counter-pattern beats it strictly more than `50%` of the time.

**Gambler's Ruin, Martingales & Optional Stopping Theorem (OST):** Start at wealth `k`, bet `±1` per step, absorbing barriers at `0` (ruin) and `N` (target)—the exact discrete model of margin calls and stop-outs:
- **Fair (`p = ½`):** Wealth `Xₙ` is a **martingale** (`E[X_{n+1}│Fₙ] = Xₙ`), and `Xₙ² − n` is also a martingale. By OST, `E[X_T] = k = N·P(hit N) → P(hit N) = k/N`, and expected duration `E[T] = k(N − k)`. Hitting symmetric barriers `±N` from `0` takes `E[T] = N²` steps—the discrete origin of `√t` diffusion scaling!
- **Biased (`p ≠ ½`, `r = q/p`):** `P(hit N) = (1 − rᵏ) ÷ (1 − rᴺ)`. Even a tiny house edge (`r > 1`) crushes survival exponentially as `N` grows.
- **OST Regularity Catch:** `E[X_T] = E[X₀]` holds *only* if `T` is bounded, `X` is bounded, or `E[T] < ∞` with bounded increments. Drop the condition and OST breaks: stopping a fair walk the first time it hits `+1` yields `E[X_T] = 1 ≠ 0` because `E[T] = ∞` (same illusion behind doubling-down Martingale betting systems).

### Kelly Criterion & Essential Desk Distributions

Given win probability `p`, loss probability `q = 1 − p`, and net win odds `b` to `1`, the **Kelly Criterion** maximizes long-run geometric wealth growth `E[ln(1 + f·R)]`:

```text
  Discrete bet:    f* = (p·b − q) ÷ b     (edge ÷ odds)
  Continuous bet:  f* = μ ÷ σ²            (mean ÷ var)
  Worked check:    p = 0.6, b = 1  →  f* = 0.20 (20%)
```

**Why Desks Trade Half- or Quarter-Kelly:** Full Kelly produces stomach-churning drawdowns (`33%` chance of halving your bankroll before doubling it), and **over-betting beyond `2·f*` flips expected log-growth negative (eventual ruin!)**. Because estimated `p` and `μ` are noisy in live markets, Half-Kelly captures `75%` of optimal geometric growth with only `25%` of the variance.

| Distribution | Mean | Variance | Quant Desk Role |
| :--- | :--- | :--- | :--- |
| Binomial(n, p) | `np` | `np(1 − p)` | Wins in `n` trades; trees |
| Poisson(λ) | `λ` | `λ` | Order arrivals; price jumps |
| Exponential(λ) | `1/λ` | `1/λ²` | Inter-arrival (memoryless) |
| Normal(μ, σ²) | `μ` | `σ²` | Log-returns; CLT shocks |
| Lognormal | `e^(μ+σ²/2)` | `(e^(σ²)−1)e^(2μ+σ²)` | Positive spot / FX prices |

> **Variance trap:** `Var(aX + bY) = a²Var(X) + b²Var(Y) + 2ab·Cov(X,Y)`. For `n` equal-weight assets with variance `σ²` and pairwise correlation `ρ`, portfolio variance is `σ²·(1/n + ρ(n−1)/n) → ρ·σ²` as `n → ∞`. Diversification kills idiosyncratic risk, never correlated risk—and **uncorrelated (`ρ = 0`) does not imply independent** (e.g., `X ~ Uniform(−1, 1)` and `Y = X²`).

---

## 3. Stochastic Calculus: Brownian Motion, Itô's Lemma & Risk-Neutral Pricing

### Log-Returns, Brownian Motion & `(dW)² = dt`

Simple returns fail to add cleanly (`+10%` then `−10%` lands at `0.99`, a `−1%` loss). **Log-returns** `r_k = ln(S_k ÷ S_{k−1})` telescope additively: `S_t = S₀·exp(r₁ + r₂ + ... + r_t)`. Prices multiply; log-returns add.

Shrinking an i.i.d. random walk's time step `dt → 0` while preserving variance scaling yields **Brownian Motion (`W_t`)**: `W₀ = 0`, independent normal increments `W_t − W_s ~ N(0, t − s)`, continuous everywhere, differentiable *nowhere*. Because `dW` has magnitude `~√dt`, its square does not vanish like ordinary calculus:

```text
  ORDINARY CALCULUS          STOCHASTIC (ITÔ) CALCULUS
  (dt)² = 0  (drop)          (dt)² = 0  (drop)
  (dx)² = 0  (drop)          dW·dt = 0  (drop)
                             (dW)² = dt (KEEP! Quad var)
```

### Geometric Brownian Motion (GBM) & Itô's Lemma

Modeling percentage price changes as `dS = μ·S·dt + σ·S·dW` keeps `S > 0`. For any twice-differentiable function `f(S, t)` (like an option value or `ln S`), Taylor-expanding to second order and substituting `(dW)² = dt` gives **Itô's Lemma**:

```text
  df = ( ∂f/∂t + μ·S·∂f/∂S + ½·σ²·S²·∂²f/∂S² )·dt
       + σ·S·∂f/∂S·dW
```

**Why Convexity Drag Creates `−½σ²t`:** Plug `f(S) = ln(S)` (`∂f/∂S = 1/S`, `∂²f/∂S² = −1/S²`, `∂f/∂t = 0`) into Itô's Lemma:

```text
  d(ln S) = (μ − ½σ²)·dt + σ·dW
  S_t     = S₀ · exp( (μ − ½σ²)·t + σ·W_t )
```

Because `ln(S)` is **concave** (`f'' < 0`), Jensen's inequality / volatility drag pulls the median (geometric compounding) rate below the arithmetic drift `μ` by exactly **`½σ²`** per year. Concrete check: a stock with `μ = 10%` and `σ = 40%` has `½σ² = 8%`, so its median compounded growth is only `2%/yr`! Conversely, a long option has positive convexity (`Gamma = ∂²V/∂S² > 0`), so the `+½σ²S²Γ` term *helps* the option holder—and forces negative time decay (`Theta`) to pay for it (see [Ch 05](../02-derivatives-rates-and-macro/05-the-greeks-volatility-and-fx-derivatives.md)).

### Risk-Neutral Measure (`Q`) & Cholesky Correlation

Under the physical measure `P`, assets drift at real-world expected return `μ` (used for Value-at-Risk and portfolio P&L). Under the **risk-neutral measure `Q`**, dynamic delta-hedging strips out directional risk so every discounted tradable asset becomes a martingale drifting at risk-free rate `r` (with the *exact same* `σ`):

```text
  Price₀ = e^(−rT) · E^Q[ payoff(S_T) ]

  1-STEP BINOMIAL (S₀=100, K=100 call, r=1%):
        110 (payoff 10)  q·110 + (1−q)·90 = 101 → q=0.55
       / q = 0.55        (risk-neutral q, NOT real p!)
  100 <                  E^Q = 0.55×10 + 0.45×0 = 5.50
       \ 1−q = 0.45      Price₀ = 5.50 ÷ 1.01 = 5.45
        90  (payoff 0)
```

For multi-asset Monte Carlo baskets (e.g., EUR/USD + GBP/USD with `ρ = 0.8`), factor the symmetric covariance matrix `Σ = L·Lᵀ` via **Cholesky decomposition** (`L` lower-triangular) and multiply independent standard normals `z` by `L` (`x = L·z`). A valid covariance matrix must be **Positive Semi-Definite (PSD)** (`vᵀΣv ≥ 0` for all `v`, i.e., no portfolio has negative variance). When `n` assets exceed `T` observations, sample `Σ` turns singular and breaks mean-variance inversion—fix via **Ledoit-Wolf shrinkage**, low-rank factor models, or eigenvalue clipping (Random Matrix Theory).

---

## 4. Quant Statistics, Time Series & Alpha Signal Research

### OLS Geometry, Financial Violations & Regularization

Ordinary Least Squares (OLS) minimizes `‖y − Xβ‖²`, projecting `y` orthogonally onto the column space of `X`:

```text
  OLS projection:  β̂ = (Xᵀ X)⁻¹ Xᵀ y
  Omitted-Var OVB: E[β̂₁] = β₁ + β₂·Cov(x₁,x₂)/Var(x₁)
  Min-Var weight:  w₁* = (σ₂² − ρσ₁σ₂)/(σ₁²+σ₂²−2ρσ₁σ₂)
```

Know the crucial distinction between **broken estimates** and **broken inference** across Gauss-Markov violations:

| Violation | Impact on `β̂` | Impact on SE / t-stat | Production Fix |
| :--- | :--- | :--- | :--- |
| Endogeneity / OVB | **Biased (Fatal)** | Invalid | Add factor controls / IV |
| Heteroskedasticity | Unbiased | **Wrong (lies)** | White / clustered SEs |
| Autocorrelation | Unbiased | **Inflated t-stat** | Newey-West (HAC) SEs |
| Near-collinearity | Huge variance | Unstable sign flips | Ridge (L2) / Elastic Net |

In factor models, predictors are heavily collinear (6m vs 12m momentum) and out-of-sample `R²` is tiny (`0.3%–1%`). Unshrunk OLS fits noise:
- **Ridge (L2, `λΣβⱼ²`):** Shrinks all coefficients smoothly toward zero (mathematically identical to Maximum A Posteriori / MAP with a Gaussian prior); excels under multicollinearity.
- **Lasso (L1, `λΣ|βⱼ|`):** Drives weak weights strictly to zero for sparse feature selection.
- **Elastic Net (`λ₁Σ|βⱼ| + λ₂Σβⱼ²`):** Retains correlated predictor groups while pruning junk.

### Stationarity, GARCH(1,1) & Cointegration vs Correlation

Weak (covariance) stationarity requires constant mean, constant variance, and autocovariance depending only on lag. **Asset prices are `I(1)` non-stationary random walks; log-returns are roughly `I(0)` stationary.** Regressing prices on prices produces **spurious regression**—two independent random walks easily produce `R² > 0.8` and `|t| > 10` purely by shared drift/wandering. Always test with **Augmented Dickey-Fuller (ADF)** (null: unit root / non-stationary) alongside **KPSS** (null: stationary).

- **ARIMA vs GARCH(1,1):** Daily equity returns show near-zero autocorrelation (weak-form efficiency), whereas *tick-level* returns exhibit spurious **negative autocorrelation** from **bid-ask bounce** (alternating fills at bid and ask—use mid-prices or micro-price!). Meanwhile, squared returns and order flow show powerful **positive long-memory autocorrelation** (**volatility clustering**), modeled by **GARCH(1,1)**:

```text
  σ²_t = ω + α·ε²_{t-1} + β·σ²_{t-1}   (need α + β < 1)
  Daily equity: α ≈ 0.05–0.10, β ≈ 0.85–0.93 (sum≈0.97)
```

Asymmetric variants (**GJR-GARCH, EGARCH**) capture the **leverage effect**: negative return shocks spike volatility more than positive shocks.

- **Cointegration vs Correlation & Ornstein-Uhlenbeck Half-Life:** Two stocks with `0.95` level correlation can drift apart forever—never pairs-trade correlation alone. **Cointegration** means two `I(1)` series `X_t, Y_t` share a stationary `I(0)` spread `Z_t = Y_t − β·X_t` (test via **Engle-Granger** two-step ADF on residuals, or **Johansen** for `> 2` assets; trade via a **Vector Error Correction Model / VECM** or **Kalman filter** dynamic hedge ratio). Modeling `Z_t` as a continuous **Ornstein-Uhlenbeck (OU)** process `dZ_t = θ(μ − Z_t)dt + σ·dW_t` gives the exact mean-reversion **half-life**:

```text
  OU half-life:  t_½ = ln(2) ÷ θ
  Discrete fit:  ΔZ_t = a + b·Z_{t-1} + ε_t
                 t_½ ≈ −ln(2) ÷ ln(1 + b)
  Worked check:  b = −0.05/day → t_½ ≈ 13.5 trading days
```

If `t_½` is 200 days, capital sits trapped; if `t_½` is 2 seconds, crossing the bid-ask spread eats the edge.

### Alpha Evaluation, Grinold-Kahn & ML Backtest Hygiene

Standard ML metrics (`accuracy`, `AUC`) mislead in trading because payoffs are asymmetric and costs depend on turnover. Research desks judge alpha on **Information Coefficient (IC)**—cross-sectional Spearman rank correlation `corr(signal_t, r_{t+1})` (`0.02–0.05` daily is genuinely strong)—and **Grinold-Kahn's Fundamental Law of Active Management**:

```text
  IR ≈ IC · √BR           SR_ann = SR_daily × √252
  t-stat ≈ SR_ann · √T    (SR=1.0, T=4 yrs → t = 2.0)
```

Here `IR` is Information Ratio (`active return ÷ tracking error`) and `BR` is **Breadth** (independent bets per year). Annualizing daily Sharpe by `√252` assumes i.i.d. returns—positive serial correlation inflates it. Because testing `1,000` noise signals at `p = 0.05` spawns `50` false positives, desks require **`t ≥ 3.0`** (Harvey-Liu-Zhu hurdle), **Deflated Sharpe Ratio (DSR)** (adjusts Sharpe for trial count, skew, and kurtosis), **Benjamini-Hochberg** False Discovery Rate control, an upfront economic hypothesis, and low correlation with the existing live book.

**Why Standard Random K-Fold Fails & How Purged CV Fixes It:** Financial labels span multi-day windows and overlap in time. Random K-Fold leaks future returns directly into training rows! Use **Walk-Forward** or **Purged & Embargoed K-Fold / Combinatorial Purged CV (CPCV)** (López de Prado): **purge** training samples whose label horizon overlaps the test fold, and insert an **embargo** gap immediately after test so serial correlation cannot bleed back:

```text
  ✗ RANDOM K-FOLD (LEAKS!)   ✓ PURGED + EMBARGOED CV
  ┌──┬──┬──┬──┬──┐           ┌───────┬─┬────┬─┬────────┐
  │Tr│Te│Tr│Te│Tr│           │ Train │P│Test│E│ Train  │
  └──┴──┴──┴──┴──┘           └───────┴─┴────┴─┴────────┘
  Future overlaps past       P = Purge    E = Embargo
```

```python
import numpy as np
from scipy.stats import spearmanr

def eval_purged_signal(sig, fwd_ret, h=5, emb=2):
    # Strictly lag features before calling (no leak)
    n, k, ics = len(sig), 5, []
    fold = n // k
    for i in range(k):
        te_s, te_e = i * fold, (i + 1) * fold
        # Purge [te_s-h, te_s), embargo [te_e, te_e+emb)
        tr = np.r_[0:max(0, te_s - h),
                   min(n, te_e + emb):n]
        if len(tr) == 0: continue
        # Fit scale on train only, score on test
        mu, sd = sig[tr].mean(), sig[tr].std()
        z_te = (sig[te_s:te_e] - mu) / (sd + 1e-12)
        ic = spearmanr(z_te, fwd_ret[te_s:te_e])[0]
        ics.append(ic)
    return float(np.nanmean(ics))  # Mean Rank IC
```

- **Five Silent Backtest Killers:** (1) **Look-ahead bias** (using close `t` to trade at `t`—enforce explicit `.shift(1)`), (2) **Survivorship bias** (omitting delisted bankruptcies), (3) **Point-in-time restatements** (using revised earnings instead of arrival timestamps), (4) **Selection / data-mining bias** (testing 500 parameter sets without DSR), and (5) **Backfill bias** (index/vendor retroactive inclusion).
- **Alpha Decay & Production Discipline:** Alpha decay is the base case. When a `2.0` backtest Sharpe drops to `0.5` live, separate **crowding** (gradual raw IC decay), **structural/regulatory breaks** (step change, e.g., NSE weekly-expiry rule shifts), and **rising costs** (raw IC intact, net P&L eroded). Survive decay by running a diversified signal portfolio and pre-committing to a rolling live-IC retirement rule *before* launch.
- **Labels, Bars & Model Choice:** Prefer **dollar/volume bars** over fixed-time bars and **triple-barrier labeling** (first hit of profit-take, stop-loss, or time-limit). Winsorize at `1%/99%`, cross-sectionally rank, **factor-neutralize** (residualize against market/size/value/momentum), and check for a **parameter plateau** (broad 18–22d band, never a sharp 20d spike). On low-SNR tabular daily equity data, **Ridge/Elastic Net and shallow Gradient-Boosted Decision Trees (LightGBM/XGBoost)** beat deep nets; deep nets win only on massive tick/Limit Order Book (LOB) streams or NLP/alt-data.

---

## 5. Market-Making Games, Brainteasers & Speed Math

### Playing Desk Market-Making Games

In Optiver, SIG, IMC, and Jane Street trading games, the interviewer holds a hidden quantity (cards, dice, Fermi estimate) and trades against your two-sided bid/ask. You are graded on **four behaviors**: (1) defensible fair value, (2) spread proportional to uncertainty, (3) Bayesian updating on order flow without anchoring, and (4) tracking inventory and **skewing** to get flat—all **narrated out loud**.

```text
  CARD-SUM GAME (3 hidden cards from 1..10)
  Prior: E[sum] = 3 × 5.5 = 16.5, σ ≈ 4.9 (uncertain)
  ──────────────────────────────────────────────────────
  You:  "13 bid at 20 offered, 1-up."    (wide prior)
  Desk: "Lift 20 — I buy 1."             (Pos: SHORT 1)
  You:  "Short 1; could be a probe.      (shift mid +1.5
         Skewing up: 15 at 22."           to invite sell)
  Desk: "Buy 1 more at 22."              (Pos: SHORT 2!)
  You:  "Two lifts = informed! Short 2   (shift hard &
         — widening to 19 at 28."         widen defense)
  Desk: "Clue: first card is a 9."       (New E = 9+11)
  You:  "Lower uncertainty, still short  (tighten width,
         2 → skewing above 20: 19 at 24." keep up-skew!)
```

**Rules that win the round:** Always quote (quote Fermi estimates as a market too—e.g., `~1,000` Mumbai petrol pumps → `"700 bid, 1,300 offered"`, calibrated to ~80% confidence intervals); never anchor after two same-side fills; state inventory every few trades; **widen** on informed sweeps and **tighten** only when uncertainty drops; take mispriced quotes offered to you; never tilt.

### Top 6 Canonical Quant Brainteasers (2-Line Solutions)

1. **Dice Re-Roll Optimal Stopping:** Roll a fair 6-sided die, keep value or re-roll up to `N` tries. Backward induction: `E₁ = 3.5`; with 2 rolls, re-roll on `{1,2,3}` → `E₂ = ½(5) + ½(3.5) = 4.25`; with 3 rolls, re-roll on `{1..4}` → `E₃ = (2/6)(5.5) + (4/6)(4.25) = 14/3 ≈ 4.67`.
2. **Broken Stick Triangle:** Cut a unit stick at two independent `Uniform(0,1)` points `X, Y`. Three pieces form a triangle iff every piece `< ½`, which shades two symmetric right triangles of area `1/8` each in the unit square → **`P = 1/4`**.
3. **100 Prisoners (Boxes) & 5 Pirates (Gold):** In 100 boxes, each prisoner follows the permutation cycle starting at their own number—all 100 succeed iff no cycle exceeds 50, lifting odds from `2⁻¹⁰⁰` to `1 − (1/51 + ... + 1/100) ≈ 1 − ln(2) ≈ 31%`. For 5 rational pirates splitting 100 coins by seniority (`≥ 50%` vote to survive), backward induction from 2 pirates (`100,0`) gives **`(98, 0, 1, 0, 1)`**.
4. **Secretary Problem (`1/e`):** Interview `n` candidates in random order with irrevocable hire/reject. Reject the first `n/e ≈ 37%` to calibrate a benchmark, then pick the first candidate beating all prior ones → **`P(best) = 1/e ≈ 36.8%`** (canonical "execute now vs wait for a better fill" stopping rule).
5. **St. Petersburg Paradox & Coin-Flip Stops:** Paying `2ⁿ` on first Head at flip `n` yields `E = Σ (½)ⁿ·2ⁿ = ∞`, yet finite bankroll, concave log utility (Kelly), and counterparty solvency cap any rational bid around `$20–$40`. Pair with `HH` (`6`) vs `HT` (`4`) waiting-time asymmetry.
6. **Pigeonhole Prefix Sums (Quant OA Classic):** Prove any `200` integers contain a non-empty subset summing to a multiple of `200`. Take prefix sums `S₁..S₂₀₀ mod 200`: either some `Sᵢ ≡ 0`, or 200 values squeeze into 199 non-zero residues `{1..199}` → two collide (`Sⱼ ≡ Sᵢ`) → contiguous block `Sⱼ − Sᵢ ≡ 0 (mod 200)`.

### High-ROI Mental Math & Quant Desk Shortcuts

Speed screens (like **Optiver's 80-in-8**: 80 arithmetic items in 8 minutes, `+1` right, `−1` wrong, `0` skip) are motor skills that punish guessing (`−1` makes blind guesses negative EV—skip fast after 2 seconds and never tilt). Memorize these desk-ready conversions cold:

```text
  QUANT DESK SHORTCUTS & ARITHMETIC TRICKS
  ──────────────────────────────────────────────────────
  Doubling time (Rule of 72):   T ≈ 72 ÷ (rate in %)
  Daily ↔ Annual Vol / Sharpe:  √252 ≈ 15.87 (1/√252≈6.3%)
    → 16% annual vol ≈ 1.0% daily move! (16 ÷ 15.87)
  ATM Option Mental Pricer:     C ≈ 0.4 · S · σ · √T
    → S=100, σ=20%, T=0.25yr:   0.4 × 100 × 0.20 × 0.5 = 4
  Basis Points (bps):           1% = 100 bps, 1 bps = 1e-4
    → $10M notional × 3 bps   = $10M × 0.0003 = $3,000
  Commutative %:                18% of 50 = 50% of 18 = 9
  Diff of Squares:              47×53 = 50²−3² = 2491
  Squares ending in 5:          85² = (8×9)|25 = 7225
  Key Reciprocals:              1/7=.1429  1/8=.125
                                1/11=.0909 1/16=.0625
  Powers & Logs:                2¹⁰≈10³, ln(2)≈0.693
```

---

## 6. Failure Modes, Traps & 60-Second Cheat Sheet

| Trap / Failure Mode | Root Math Flaw | Production / Interview Fix |
| :--- | :--- | :--- |
| Backtest `SR = 3.0` dies live | Look-ahead, selection bias | `.shift(1)`, Purged CV, DSR |
| Pairs trade `ρ = 0.95` blows up | Spurious `I(1)` levels | Engle-Granger / OU `t_½` |
| Full Kelly hits `-70%` drawdown | Edge `p` estimation error | Half/Quarter-Kelly sizing |
| Swept 3× in MM game, static mid | Anchoring to initial fair | Shift mid hard, widen, skew |
| OLS t-stat = `4.5` is fake | Autocorrelated residuals | Newey-West SEs + Ridge |
| OST applied to `+1` walk stop | `E[T] = ∞` breaks OST | Verify bounded `T` or `X` |
| Deep net loses to Ridge daily | Low SNR (`R² ≈ 0.5%`) | Regularized linear / GBDT |

```text
               60-SECOND QUICK-RECALL CARD
  ┌────────────────────────────────────────────────────┐
  │ • Linearity: E[ΣIᵢ]=ΣP(Eᵢ) even when dependent!    │
  │ • HH=6 vs HT=4 · Gambler's Ruin: k/N, E[T]=k(N-k)  │
  │ • Kelly: f*=(pb-q)/b (trade ½-Kelly; >2f* = ruin!) │
  │ • Itô: (dW)²=dt → d(ln S) = (μ - ½σ²)dt + σdW      │
  │ • Risk-Neutral: Price=e^(-rT)·E^Q[payoff], drift=r │
  │ • OLS: β=(XᵀX)⁻¹Xᵀy; OVB biases β, HAC fixes SE    │
  │ • GARCH(1,1): σ²_t = ω + αε²_{t-1} + βσ²_{t-1}     │
  │ • OU Half-Life: t_½=ln(2)/θ (cointegration ≠ corr) │
  │ • Grinold-Kahn: IR=IC·√BR · t≈SR·√T (want t ≥ 3)   │
  │ • CV: Purge overlapping labels + Embargo gap       │
  │ • Mental Desk: √252≈15.87 · ATM ≈ 0.4·S·σ·√T       │
  └────────────────────────────────────────────────────┘
```

← [06. Bonds, Yield Curves, Commodities & Macro](../02-derivatives-rates-and-macro/06-bonds-rates-commodities-and-macro.md) · [Index](../README.md) · Next: [08. Numerical Pricing: Monte Carlo, PDEs & AAD →](08-numerical-pricing-monte-carlo-and-pde-methods.md)
