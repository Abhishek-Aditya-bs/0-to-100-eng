← [07. Quant Probability, Statistics & Alpha Signals](07-quant-probability-statistics-and-alpha-signals.md) · [Index](../README.md) · Next: [09. Quant C++20/26, Templates & Live Drills →](09-quant-cpp-modern-idioms-and-live-drills.md)

# 08. Numerical Pricing: Monte Carlo, PDEs & AAD

Closed-form formulas cover only a thin slice of traded derivatives; real desks price path-dependent, multi-asset, and early-exercise books using Monte Carlo simulation, Finite-Difference (FD) Partial Differential Equation (PDE) grids, and Adjoint Algorithmic Differentiation (AAD) risk engines.

**Reading time:** ~14 min

---

## 1. The Mental Model: One Expectation, Two Engines

The Black-Scholes-Merton (BSM) formula is a lucky special case: a European vanilla payoff `max(S_T − K, 0)` depends only on terminal spot `S_T`, which is log-normal. Once a contract depends on the **path** (arithmetic Asian, barrier, autocallable), **multiple correlated assets** (worst-of equity or FX basket), or **early exercise** (American/Bermudan options), no elementary formula exists.

Every derivatives pricing library — from open-source **QuantLib** to in-house engines at Goldman Sachs, Citadel, and Optiver — rests on one fundamental risk-neutral pricing law:

```text
  V₀ = e^(−rT) · 𝔼^Q[ payoff(path) ]

  ┌──────────────────────────────────────────────────────┐
  │    Same Mathematical Target (Feynman-Kac Bridge)     │
  └──────────────────────────┬───────────────────────────┘
             ┌───────────────┴───────────────┐
             ▼                               ▼
     MONTE CARLO (MC)                PDE / FINITE DIFF
  "Simulate forward,              "March backward on an
   average, discount"              (S, t) pricing grid"
  - Draw N paths under Q          - Set payoff at t = T
  - Eval payoff on each           - Solve tridiagonal
  - Error ≈ O(1/√N)                 system back to t = 0
  - Dimension-independent         - Error O(Δt² + ΔS²)
  - Wins: d > 3, paths,           - Wins: d ≤ 3, early
    baskets, xVA                    exercise, free Greeks
```

**The Feynman-Kac bridge** proves that the discounted risk-neutral expectation `V(S, t)` satisfies a deterministic PDE. Monte Carlo samples that expectation forward in time; finite differences solve the PDE backward from maturity `T` to `t = 0`. Researchers pick the stochastic model; quant developers make both engines convergent, arbitrage-free, reproducible, and fast.

```text
  Decision Ladder on a Live Trading Desk
  ───────────────────────────────────────────────────────
  Closed form exists (vanilla BSM / Garman-Kohlhagen)?
    ├─ YES → Analytic formula (exact, nanoseconds)
    └─ NO  → ≤ 3 state variables or early exercise?
               ├─ YES → Finite-Diff PDE (Crank-Nicolson)
               └─ NO  → Monte Carlo (+ Sobol + Control
                                     Variate + AAD)
```

---

## 2. Monte Carlo Simulation & Variance Reduction

### Exact Log-GBM vs SDE Discretization

Under the risk-neutral measure `Q`, Geometric Brownian Motion (GBM) with domestic rate `r` and dividend yield (or foreign FX rate) `q` has an exact log-normal transition over any step `Δt`:

```text
  S_{t+Δt} = S_t · exp((r − q − ½σ²)·Δt + σ·√Δt·Z)
             Z ~ N(0, 1)
```

Two implementation rules bite junior engineers immediately:
1. **The `−½σ²` Itô drift correction:** Because Brownian variance grows linearly with time, Itô's lemma introduces `−½σ²` in `ln S`. Omitting it silently biases every simulated call price high.
2. **Single-step vs multi-step:** For path-independent European options, jump directly from `0` to `T` in one step (zero discretization error). Only slice `[0, T]` into `Δt` steps when the payoff inspects the path (Asians, barriers) or when the model lacks an exact transition.

For stochastic volatility models like **Heston** or **Stochastic Alpha Beta Rho (SABR)**, no closed-form transition exists, so you discretize the Stochastic Differential Equation (SDE) `dS = a(S)dt + b(S)dW`:
- **Euler-Maruyama:** `S_{t+Δt} = S_t + a·Δt + b·√Δt·Z`, giving `O(Δt)` **weak** convergence (prices) and `O(√Δt)` **strong** convergence (pathwise accuracy).
- **Milstein:** Adds `+ ½·b·b'·((ΔW)² − Δt)`. For GBM (`b = σS, b' = σ`), this adds `½σ²S·(Z² − 1)·Δt`, lifting **strong** convergence to `O(Δt)` — critical for pathwise exotics and Greeks. (For Heston variance `v_t`, use Full Truncation `max(v_t, 0)` or Quadratic-Exponential stepping to avoid negative variance.)

**Worked 4-path trace (1Y ATM call):** `S₀ = 100, K = 100, r = 0.05, q = 0, σ = 0.20, T = 1` (exact BSM = `10.45`). Drift `r − ½σ² = 0.03`. Draws `[+1.2, −0.4, +0.1, −1.0]` yield `S_T = [130.99, 95.12, 105.13, 84.37]` and call payoffs `[30.99, 0, 5.13, 0]` (mean `9.03`). Discounted `V̂ = e^(−0.05)·9.03 = 8.59` with `SE = e^(−rT)·s / √4 ≈ 7.3` (95% CI contains `10.45`). At `N = 1,000,000` paths, `V̂` lands within pennies of `10.45`.

### PRNGs, Normal Transforms & Correlated Baskets

Never use C `rand()` — its tiny period, weak low bits, and global mutable state corrupt parallel simulations. Modern desks split randomness into a deterministic **Pseudo-Random Number Generator (PRNG)** and a uniform-to-normal transform:
- **Generators:** **Mersenne Twister (`mt19937_64`)** (period `2¹⁹⁹³⁷ − 1`, C++ baseline), **PCG64 / Xoshiro256++** (tiny state, very fast), and counter-based **Philox** (path `i` maps to counter `i` — bit-reproducible across CPU threads and GPU warps).
- **Uniform → Normal:** **Box-Muller** maps 2 uniforms to 2 normals via `sin`/`cos` (breaks dimension alignment); **Ziggurat** is fastest for PRNGs; **Acklam / Moro Inverse-CDF (`N⁻¹(u)`)** preserves 1-to-1 dimension mapping and is mandatory for Quasi-Monte Carlo.

**Multi-Asset Correlation via Cholesky Decomposition:** To price a basket on EUR/USD, GBP/USD, and USD/JPY, factor the correlation matrix `Σ = L · Lᵀ` (`L` lower-triangular) and mix independent standard normals `x`:

```text
  Σ = [ 1.0  0.5 ]   →   L = [ 1.0    0.0   ]
      [ 0.5  1.0 ]           [ 0.5    0.866 ]

  z = L · x   ⇒   z₁ = x₁,   z₂ = 0.5·x₁ + 0.866·x₂
```

**Production gotcha:** Empirical correlation matrices stitched across mismatched timestamps or stale quotes are frequently **non-Positive Semi-Definite (non-PSD)**, causing Cholesky to fail at runtime. Guard every covariance feed with eigenvalue flooring (`λᵢ ← max(λᵢ, ε)`) or Higham's nearest-correlation-matrix projection.

### Breaking the `O(1/√N)` Wall: 5 Variance Reduction Weapons

By the Central Limit Theorem, Monte Carlo standard error shrinks as `SE = σ_payoff / √N`. Cutting error by **10×** demands **100× more paths** (and 100× more compute). Because `SE` is proportional to `σ_payoff`, desks slash variance instead of brute-forcing `N`:

| Weapon | Mechanism | Typical Gain & Caveat |
| :--- | :--- | :--- |
| **Antithetic** | Pair every `Z` with `−Z` | 2–4×; fails on straddles |
| **Control Variate** | Subtract known `𝔼[X]` | **10–100×** (Asian/BSM) |
| **Stratified** | Equal strata on `(0,1)` | Kills macro clumping |
| **Quasi-MC (Sobol)** | Low-discrepancy points | **`O((log N)^d / N)`** |
| **Importance** | Shift drift to tail | Huge for deep-OTM/barriers |

1. **Antithetic Variates:** Average `½(payoff(Z) + payoff(−Z))`. Negative correlation cancels noise for monotone payoffs (calls, puts), but can *increase* variance on symmetric payoffs like straddles.
2. **Control Variates:** `V̂_cv = mean(Y) − c·(mean(X) − 𝔼[X])`, with optimal `c = Cov(Y, X) / Var(X)`. The classic desk win: price an **arithmetic Asian** (`Y`, no formula) using a **geometric Asian** (`X`, exact closed form). With correlation `ρ ≈ 0.99`, variance drops **50–100×** (`1 − ρ²`). Similarly, using closed-form BSM as a control for local-vol or barrier options cuts variance 10–50×.
3. **Stratified Sampling:** Divide `(0, 1)` into `K` equal probability buckets and draw uniformly within each bucket, removing random cluster variance.
4. **Quasi-Monte Carlo (QMC) — Sobol & Halton:** Pseudo-random draws clump and leave voids; low-discrepancy sequences fill `[0, 1]^d` evenly, lifting convergence from `O(N⁻¹/²)` toward `O((log N)^d / N)` (`≈ 1/N` for smooth payoffs). Because Sobol quality degrades in high dimension indices, production libraries pair Sobol + `N⁻¹(u)` with **Brownian-Bridge** or **Principal Component Analysis (PCA)** path construction so the earliest, cleanest Sobol dimensions drive the largest-variance time steps.

```text
  Pseudo-Random (clumps)        Sobol QMC (uniform fill)
  ┌─────────────────────┐       ┌─────────────────────┐
  │ ··  ·      ··   ·   │       │ ·   ·   ·   ·   ·   │
  │ ·    ···  ·   ·     │       │   ·   ·   ·   ·   · │
  │  ··   ·    ··   ··  │       │ ·   ·   ·   ·   ·   │
  └─────────────────────┘       └─────────────────────┘
```

5. **Importance Sampling:** On a deep out-of-the-money (OTM) 5-sigma call or rare barrier, 99.9% of plain MC paths pay zero. Shift the normal mean by `θ` (`Z' = Z + θ`) into the payoff region, then multiply each payoff by the Radon-Nikodym likelihood ratio `exp(−θ·Z' + ½θ²)` to keep the estimator unbiased while slashing variance.

### American & Bermudan Options: Longstaff-Schwartz (LSM)

Forward simulation does not know the optimal early-exercise boundary. The **Longstaff-Schwartz Method (LSM)** solves this via backward dynamic programming across simulated paths:
1. Simulate `N` forward price paths over exercise dates `t₁, …, t_M`.
2. At maturity `t_M`, set cashflow `CF_i = payoff(S_{i,M})`.
3. Stepping backward at `t_k`, select **in-the-money (ITM)** paths and fit a least-squares regression of discounted future cashflows `e^(−rΔt)·CF_i` onto polynomial basis functions of spot (e.g., Laguerre or `1, S, S²`) to estimate continuation value `Ĉ(S_{i,k})`.
4. Exercise path `i` at `t_k` if `payoff(S_{i,k}) > Ĉ(S_{i,k})`, updating `CF_i`.

Always evaluate the resulting exercise policy on a **fresh out-of-sample path set** to eliminate upward foresight bias from regressing and pricing on the same paths.

---

## 3. Finite-Difference PDE Solvers

### Log-Spot Coordinates & Grid Stencils

The Black-Scholes PDE for `V(S, t)` is:

```text
  ∂V/∂t + ½σ²S²·∂²V/∂S² + (r − q)S·∂V/∂S − rV = 0
```

Production PDE pricers immediately change variables to **`x = ln S`**. This eliminates the `S` and `S²` state-dependent coefficients, yielding a constant-coefficient convection-diffusion equation with naturally dense grid spacing around the strike `K`:

```text
  ∂V/∂t + ½σ²·∂²V/∂x² + (r − q − ½σ²)·∂V/∂x − rV = 0
```

You discretize `x` into `M+1` spatial nodes (`Δx`) and time into `N` steps (`Δt`), seed the right edge `t = T` with `payoff(e^x)`, enforce boundary values at `x_min` and `x_max` (for a call: `0` at the bottom, `S_max·e^(−qτ) − K·e^(−rτ)` at the top), and march **backward** column by column to `t = 0`.

```text
  Grid & Three Time-Stepping Stencils (o=known, x=unknown)

   Smax ┌──┬──┬──┬──┐   EXPLICIT     IMPLICIT   CRANK-NIC.
        ├──┼──┼──┼──┤    o  o  o     x  x  x     x   o
    K ► │? │? │? │▓ │     \ | /       \ | /      |\ /|
        ├──┼──┼──┼──┤       x           o        x-+-o
     0  └──┴──┴──┴──┘   (read 3,    (solve       |/ \|
       t=0 ◄──march T    write 1)    tridiag)    x   o
       ▓ = payoff(T)    CFL-bound   uncond.     2nd-order
```

| Scheme | Accuracy | Stability | Cost / Step |
| :--- | :--- | :--- | :--- |
| **Explicit** | `O(Δt + Δx²)` | Conditional (CFL) | `O(M)` direct |
| **Implicit** | `O(Δt + Δx²)` | Unconditional | `O(M)` Thomas |
| **Crank-Nicolson** | **`O(Δt² + Δx²)`** | Unconditional | `O(M)` Thomas |
| **Binomial Tree** | `O(Δt)` | Conditional | `O(N)` lattice |

- **Explicit Euler & CFL Instability:** Each node is a direct weighted sum of 3 known neighbors at `t + Δt`. If `Δt > Δx² / σ²` (or `ΔS² / (σ²S_max²)` in spot space), the Courant-Friedrichs-Lewy (CFL) condition breaks, weights turn negative, and rounding errors explode into oscillating garbage. Note that a **Cox-Ross-Rubinstein binomial tree** (`u = e^(σ√Δt)`, `d = 1/u`, `p = (e^(rΔt) − d)/(u − d)`) is mathematically an explicit FD scheme in disguise — handy for interviews and sanity checks, rarely used for production exotics.
- **Implicit Euler:** Relates 3 unknown nodes at `t` to 1 known node at `t + Δt`, forming a tridiagonal system `A · V^n = V^{n+1}`. Unconditionally stable for any `Δt`, though only first-order in time.
- **Crank-Nicolson (CN) & Rannacher Smoothing:** Averages explicit and implicit (`θ = 0.5`) to achieve **second-order accuracy in both time and space** (`O(Δt² + Δx²)`). One subtle trap: a non-smooth payoff kink (at strike `K`, a digital jump, or a barrier cliff) induces spurious CN oscillations in Delta and Gamma. **Rannacher smoothing** kills them completely by taking the first 2–4 half-steps with fully Implicit Euler before switching to Crank-Nicolson.

### The Thomas Algorithm (`O(M)` Tridiagonal Solver)

General Gaussian elimination takes `O(M³)`. Because Implicit and Crank-Nicolson matrices populate only the main diagonal `b` and its two neighbors `a, c`, the **Thomas algorithm** solves `A·x = d` in **`O(M)`** via one forward sweep and one back-substitution (stable without pivoting whenever `|bᵢ| ≥ |aᵢ| + |cᵢ|`):

```cpp
// Solves a[i]*x[i-1] + b[i]*x[i] + c[i]*x[i+1] = d[i]
void thomas_solve(const double* a, const double* b,
                  const double* c, double* d,
                  double* x, int m) {
    std::vector<double> cp(m);
    cp[0] = c[0] / b[0];
    d[0] /= b[0];
    for (int i = 1; i < m; ++i) {
        double inv = 1.0 / (b[i] - a[i] * cp[i - 1]);
        cp[i] = c[i] * inv;
        d[i]  = (d[i] - a[i] * d[i - 1]) * inv;
    }
    x[m - 1] = d[m - 1];
    for (int i = m - 2; i >= 0; --i)
        x[i] = d[i] - cp[i] * x[i + 1];
}
```

### Early Exercise, Free Greeks & 2D ADI (Heston)

- **American Free Boundary:** Enforcing `V(S, t) ≥ payoff(S)` is trivial on a backward grid. In explicit schemes, take `max(continuation, payoff)`. In Implicit/CN, use **Projected Successive Over-Relaxation (PSOR)** (iteratively clamp `Vᵢ = max(Vᵢ^SOR, payoffᵢ)` during the linear solve) or **operator splitting / penalty methods** (which preserve fast `O(M)` Thomas solves).
- **Free Greeks:** Once `t = 0` is computed, Delta `(V_{i+1} − V_{i−1}) / (2ΔS)` and Gamma `(V_{i+1} − 2V_i + V_{i−1}) / ΔS²` drop straight off the grid with zero extra solves.
- **2D PDEs (Heston `(S, v)`):** A naive 2D implicit matrix loses tridiagonal structure (`O(M_S³ M_v³)`). **Alternating Direction Implicit (ADI)** schemes — notably **Craig-Sneyd** and **Hundsdorfer-Verwer**, designed to handle the correlation cross-derivative `ρ·σ_v·S·v·∂²V/∂S∂v` cleanly — split each timestep into 1D tridiagonal sweeps along `S` and `v`, restoring `O(M_S · M_v)` cost. Beyond 3 state dimensions (`M^d` grid explosion), abandon PDEs for Monte Carlo.

---

## 4. Numerical Methods Toolkit & Greeks at Scale (AAD)

### Root-Finding: Implied Volatility Without `NaN` Blowups

Markets quote option premiums; desks trade **Implied Volatility (IV)** — the root `σ` solving `BS(σ) − P_mkt = 0`, computed millions of times daily across NIFTY, SPX, and G10 FX chains.

| Method | Convergence | Needs `f'`? | Can Diverge? |
| :--- | :--- | :--- | :--- |
| **Bisection** | Linear (`2⁻ⁿ`) | No | Never |
| **Newton-Raphson** | **Quadratic** | Yes (Vega) | **Yes** |
| **Secant** | Superlinear | No | Yes |
| **Brent's Method** | Superlinear | No | **Never** |

Newton updates `σ_{n+1} = σ_n − (BS(σ_n) − P_mkt) / Vega(σ_n)` using closed-form Vega (`S·e^(−qT)·φ(d₁)·√T`). On a 1Y ATM call (`S=100, K=100, r=0, P_mkt=4.78`), starting from `σ₀ = 0.20` (`BS = 7.97`, `Vega = 39.7`), a single Newton step lands at `0.20 − 3.19 / 39.7 = 0.120` (exact root: `0.12`), finishing in 3–4 iterations where bisection takes ~27.

**The production trap:** Deep OTM/ITM or tiny-expiry options have **Vega → 0**, causing naive Newton (`f / Vega`) to overshoot into negative `σ` or `NaN`. Ship **safeguarded Newton** (maintain a bracket `[σ_lo, σ_hi]` and fall back to **Brent's method** — the `scipy.optimize.brentq` / QuantLib default — on any out-of-bracket jump) and assert no-arbitrage price bounds (`intrinsic < P_mkt < S·e^(−qT)`) upfront.

### Interpolation, Calibration & PCA

- **Curves & Surfaces:** Linear Discount Factor (DF) interpolation creates kinks (`C⁰`) and **sawtooth forward rates** (`f(t) = −d(ln DF)/dt`). Standard **Natural or Clamped Cubic Splines** give `C²` smoothness but can **overshoot** into negative forward rates (arbitrage). Desks use **Monotone Cubic (Hyman / PCHIP)** or log-linear `DF` interpolation. On 2D vol surfaces, raw bilinear/bicubic splines risk negative implied density (butterfly arbitrage), so desks calibrate **SABR** or **SVI** via **Levenberg-Marquardt** (damped Gauss-Newton + gradient descent) with warm starts to avoid local minima.
- **Linear Algebra & PCA:** Use **LU** for general `Ax = b`, **Cholesky** for correlated MC, and **QR / Singular Value Decomposition (SVD)** for ill-conditioned least-squares (avoiding squaring the condition number in normal equations `AᵀA`). Running **Principal Component Analysis (PCA)** (`eigh`/SVD on covariance) on daily yield-curve changes reveals that 3 orthogonal factors explain ~95% of variance: **PC1 Level (~80%)**, **PC2 Slope (~12%)**, and **PC3 Curvature (~3%)**, letting risk engines compress a 10-tenor curve into 3 hedge factors.

### Numerical Differentiation Pitfalls vs AAD

When closed-form Greeks do not exist, **bump-and-revalue** uses central differences `(V(x+h) − V(x−h)) / (2h)` (`O(h²)` error vs forward `O(h)`). Choosing `h` faces a precision vise: large `h` introduces truncation error; tiny `h` triggers **catastrophic cancellation** (`h ≈ ε¹/³·|x|` is optimal for central differences, `ε¹/²·|x|` for forward). Inside MC, you **must** reuse **Common Random Numbers (CRN)** across `V(x+h)` and `V(x−h)` or sampling noise swamps the derivative.

For discontinuous payoffs (digital `1_{S_T > K}`, barriers), bump-and-revalue spikes and **Pathwise differentiation** fails because the derivative is zero almost everywhere and infinite at `K`. Production desks switch to the **Likelihood Ratio Method (LRM)** — differentiating the smooth transition density `p(S_T | S₀)` instead of the payoff (`∂V/∂θ = e^(−rT)·𝔼^Q[payoff · ∂(ln p)/∂θ]`) — or replace the digital cliff with a tight call spread.

**The `O(M)` Wall & Adjoint Algorithmic Differentiation (AAD):** A real rates, FX, or Credit Valuation Adjustment (xVA) book has `M = 100–1,000+` risk factors (curve buckets, vol pillars, credit spreads). Bump-and-revalue requires **`M+1` (or `2M`) full MC re-pricings**. **AAD** (reverse-mode automatic differentiation — the exact chain-rule principle behind neural-network backprop) computes **all `M` exact machine-precision Greeks in `O(1)` time (~3–4× a single pricer run)**:

```text
  BUMP-AND-REVALUE:  O(M) cost (100 factors = 100+ runs)
  x₁+h ─► [Pricer] ─► Δ₁  ...  x_M+h ─► [Pricer] ─► Δ_M

  AAD (REVERSE MODE): O(1) cost (~3–4× single run!)
  Inputs x₁..x_M ──► [Forward Pass + Record Tape] ──► V
  Greeks ∂V/∂xᵢ  ◄── [Single Reverse Adjoint Sweep] ◄─ 1.0
```

Each elementary operation (`+, ×, exp, log`) records its local partial onto a **tape** during the forward pass; one backward sweep propagates adjoints `v̄ = ∂V/∂v` from `V̄ = 1` back to every input simultaneously. Because full multi-million-path tapes blow RAM/L3 cache, production AAD engines (XAD, AADC, bank libraries) **checkpoint** per path — resetting the tape after each path and accumulating input adjoints across paths.

---

## 5. Numerical C++ Pricing Architecture & Method Matrix

### IEEE-754 Traps & Compensated Summation

A 64-bit IEEE-754 `double` stores 1 sign bit, 11 exponent bits, and 52 mantissa bits (~15–16 decimal digits; machine epsilon `ε ≈ 2.22 × 10⁻¹⁶`). Four habits separate production quant C++ from flaky prototypes:
- **Never compare floats with `==`:** Use combined absolute and relative tolerances: `|a − b| ≤ eps_abs + eps_rel · max(|a|, |b|)`. Guard divisors with `std::isfinite` and check `std::isnan`.
- **Catastrophic Cancellation:** Naive variance `mean(x²) − mean(x)²` on `[1e8, 1e8+1, 1e8+2]` wipes out 16 digits and returns `0.7` instead of `0.6667`. Use **Welford's online algorithm** (subtract running mean *before* squaring), `std::expm1` / `std::log1p` near zero, and `d₂ = d₁ − σ√T` directly.
- **Kahan Compensated Summation:** Naive summation over millions of paths drifts; Kahan tracks lost rounding bits (`y = val − c; t = sum + y; c = (t − sum) − y; sum = t`) for near-quad precision in `O(1)` registers.
- **Subnormals & Flags:** Subnormals (`< 2.2e-308`) stall x86 pipelines 10–100× unless Flush-to-Zero (`FTZ`/`DAZ`) is set. Keep `-ffast-math` **off** in audited valuation engines; reserve relaxed math for latency-critical alpha signals.

### Pricing Engine Design: Eigen, SoA SIMD & Hybrid Dispatch

Do not hand-roll dense linear algebra or `N(·)`: use **Eigen** (header-only **expression templates** fuse `a + b + c` into one loop with zero temporary allocations) and **Boost.Math** for battle-tested `cdf`/`pdf`. For peak throughput, store MC path states in **Structure-of-Arrays (SoA)** batches (`double S[B]`) so AVX2/AVX-512 SIMD lanes advance 4–8 paths per instruction with zero heap allocation in the inner loop (see [Concurrency & Parallelism](../../concurrency-and-parallelism/README.md) for SIMD/memory models and [HFT & Low-Latency Engineering](../../hft-low-latency/README.md) for cache-line & branchless design).

Follow the **QuantLib / Mark Joshi** architecture: decouple **Payoff/Instrument** (WHAT), **Model** (dynamics), **PricingEngine** (HOW), and **immutable `MarketData` snapshots** (lock-free across parallel risk threads). Use **virtual dispatch at the trade boundary** (swap Analytic/PDE/MC from config at runtime) and **templates / C++20 concepts inside the hot loop** (full inlining of `payoff(S_T)`). Cross the Python `pybind11` / `nanobind` Foreign Function Interface (FFI) **once per trade**, never once per path.

```text
  Python Research (notebooks / risk harness)
        │  pybind11 / nanobind (1 FFI call per trade)
        ▼
  ┌────────────┐   ┌────────────┐   ┌────────────────┐
  │ Instrument │   │   Model    │   │ PricingEngine  │
  │ (Payoff +  │   │ (GBM, SABR │   │ (Analytic, FD, │
  │  schedule) │   │  Heston)   │   │  Templated MC) │
  └─────┬──────┘   └─────┬──────┘   └───────┬────────┘
        └────────────────┼──────────────────┘
                         ▼
             Immutable MarketData Snapshot
          (Spot, OIS Curves, Vol Surface, Corr)
```

```cpp
struct MarketData { double spot, r_dom, r_for, vol; };
struct PriceRes   { double price, se; };

template <class Payoff>
PriceRes mc_antithetic(const MarketData& m, double T,
                       const Payoff& pay, std::size_t n,
                       std::uint64_t seed) {
    const double s0 = m.spot;
    const double drift =
        (m.r_dom - m.r_for - 0.5 * m.vol * m.vol) * T;
    const double diff = m.vol * std::sqrt(T);
    const double disc = std::exp(-m.r_dom * T);
    std::mt19937_64 rng(seed);
    std::normal_distribution<double> nd(0.0, 1.0);

    double mean = 0.0, m2 = 0.0;      // Welford online
    for (std::size_t i = 1; i <= n; ++i) {
        double z  = nd(rng);
        double p1 = pay(s0 * std::exp(drift + diff * z));
        double p2 = pay(s0 * std::exp(drift - diff * z));
        double x  = 0.5 * (p1 + p2);  // antithetic pair
        double d  = x - mean;
        mean += d / i;
        m2   += d * (x - mean);
    }
    double var = (n > 1) ? m2 / (n - 1) : 0.0;
    return { disc * mean, disc * std::sqrt(var / n) };
}
```

### Method Selection Matrix: MC vs PDE vs Binomial Tree

| Axis | Monte Carlo | FD PDE | Binomial Tree |
| :--- | :--- | :--- | :--- |
| **Sweet Spot** | `d > 3`, Asians | `d ≤ 3`, barriers | Teaching / sanity |
| **Early Exercise** | Hard (LSM) | **Native (PSOR)** | Native (`max`) |
| **Convergence** | `O(1/√N)` / QMC | **`O(Δt² + Δx²)`** | `O(Δt)` |
| **Greeks** | CRN / LRM / **AAD** | **Free on grid** | Re-walk lattice |

---

## 6. Failure Modes, Traps & 60-Second Cheat Sheet

### Production & Interview Debugging Triage

| Symptom | Root Cause | Production Fix |
| :--- | :--- | :--- |
| **MC > BSM by ~0.3%** | Missing `−½σ²` drift | Check SE first; fix Itô drift |
| **CN Delta oscillates** | Payoff kink at `K` | 2–4 Implicit Rannacher steps |
| **Newton IV → `NaN`** | Deep OTM `Vega ≈ 0` | Bracketed Newton + Brent |
| **Cholesky throws** | Non-PSD `Σ` matrix | Eigenvalue floor / nearest-PSD |
| **MC Greeks noisy** | Independent bumps | Reuse CRN; use LRM or AAD |
| **ITM call < intrinsic**| Flipped `r_for`/sign | Assert arbitrage bounds in CI |

### Top 5 Quant Pricing Interview Drills (Dev-First Answers)

1. **Put-Call Parity & Arbitrage:** Equity `C − P = S − K·e^(−rT)`; FX (Garman-Kohlhagen) `C − P = S·e^(−r_f·T) − K·e^(−r_d·T)`. If `C − P` is rich, sell call, buy put, buy `e^(−r_f·T)` spot, and borrow `K·e^(−r_d·T)`, locking riskless cash today.
2. **"How would you price an arithmetic Asian call?"** Path-dependent → **Monte Carlo**. Step exact log-GBM, discount `max(avg − K, 0)`, quote `price ± 1.96·SE`. Slash variance 50–100× with closed-form **geometric Asian** as a control variate + Sobol + Brownian bridge; parallelize with Philox counters and assert `C_asian ≤ C_euro` in CI.
3. **"Why does Sobol beat Mersenne Twister?"** Pseudo-random points clump (`O(N⁻¹/²)`); Sobol fills `[0,1]^d` evenly (`O((log N)^d / N)`). Pair with `N⁻¹(u)` (not Box-Muller) and Brownian-Bridge/PCA ordering.
4. **"Why use AAD over bump-and-revalue?"** Bumping costs `O(M)` runs for `M` risk factors and suffers cancellation bias. AAD sweeps a forward tape backward once for all `M` exact Greeks in `O(1)` (~3–4× one run).
5. **"MC and BSM disagree by 0.3% — debug it."** Check if `0.3%` lies inside `1.96·SE` (noise). If outside, audit the `−½σ²` Itô drift, discount sign, Act/360 vs Act/365 day-count, and RNG seed; halve `Δt` and 4× `N` to separate discretization from sampling error.

### 60-Second Cheat Sheet

```text
  ┌──────────────────────────────────────────────────────┐
  │ 1. Risk-Neutral Law: V₀ = e^(−rT)·𝔼^Q[payoff(path)]  │
  │ 2. Log-GBM Drift:    (r − q − ½σ²)·Δt  (never drop!) │
  │ 3. MC Convergence:   O(1/√N) → 100× paths for 10×    │
  │    Beat it: Antithetic, Control Var, Sobol+BB, IS    │
  │ 4. Correlated MC:    Σ = L·Lᵀ (Cholesky); guard PSD  │
  │ 5. American MC/PDE:  LSM (MC) vs PSOR / Splitting    │
  │ 6. PDE Default:      x = ln S + Crank-Nicolson +     │
  │                      Rannacher + O(M) Thomas solve   │
  │ 7. IV Root-Finder:   Safeguarded Newton(Vega)+Brent  │
  │ 8. Greeks at Scale:  CRN / LRM (digitals) / AAD O(1) │
  │ 9. Quant C++ Rules:  Welford, Kahan, Eigen, SoA,     │
  │                      virtual outer / template inner  │
  └──────────────────────────────────────────────────────┘
```

---

← [07. Quant Probability, Statistics & Alpha Signals](07-quant-probability-statistics-and-alpha-signals.md) · [Index](../README.md) · Next: [09. Quant C++20/26, Templates & Live Drills →](09-quant-cpp-modern-idioms-and-live-drills.md)
