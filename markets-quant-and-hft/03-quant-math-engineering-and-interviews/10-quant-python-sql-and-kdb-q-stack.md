← [09. Quant C++20/26, Templates & Live Drills](09-quant-cpp-modern-idioms-and-live-drills.md) · [Index](../README.md) · Next: [11. Low-Latency System Design & Trading Architecture →](11-low-latency-system-design-and-trading-architecture.md)

# 10. Quant Python, SQL & KDB+/q Data Stack

Execution engines run in C++ or Rust, but the data pipelines, backtests, pricing libraries, and risk platforms that turn raw ticks into desk P&L run on a tightly integrated Python, analytical SQL, and KDB+/q stack.

**Reading time:** ~14 min

---

## 1. The Mental Model: Two-Speed Quant Infrastructure

Trading firms separate **nanosecond hot paths** from **research, risk, and data orchestration**. Exchange gateways and matching engines live in C++ (see [09. Quant C++20/26](09-quant-cpp-modern-idioms-and-live-drills.md) and [HFT & Low-Latency](../../hft-low-latency/README.md)). Everything around them — tick capture, curve bootstrapping, volatility calibration, backtesting, and End-of-Day (EOD) risk — runs on Python, columnar SQL engines, and KDB+/q. At tier-1 banks, dependency-graph platforms like **Athena**, Bank of America's **Quartz**, and Goldman Sachs's **SecDB/`gs-quant`** span tens of millions of lines of Python backed by C++ numerical cores; systematic funds (Citadel, Man Group, QRT) and market-makers (Optiver, Jump) pair Python research with KDB+/q, ClickHouse, and Parquet/DuckDB tick lakes.

```text
  MARKET FEEDS (NASDAQ / CME / NSE / FX ECNs)
        │
        ▼
  ┌────────────────────────┐   ┌────────────────────────┐
  │ KDB+ Tickerplant / RDB │──►│ HDB / Parquet Lake     │
  │ (live ticks in RAM)    │   │ (date-partitioned)     │
  └───────────┬────────────┘   └───────────┬────────────┘
              │ PyKX / Arrow               │ DuckDB / SQL
              ▼                            ▼
  ┌─────────────────────────────────────────────────────┐
  │ Python Research & Pricing (uv + Ruff + mypy)        │
  │  Polars/Pandas → NumPy/SciPy → Numba/pybind11/PyO3  │
  └──────────────────────────┬──────────────────────────┘
                             ▼
           FastAPI / CLI Service · Risk & P&L
```

### Modern Quant Python Tooling (Late 2026)

A pricing library that computes a different delta in CI than on the desk is a P&L incident, not a style nit. By late 2026, Python's legacy tooling (`pip`, `venv`, `pyenv`, `poetry`, `flake8`, `black`, `isort`) has collapsed into two static Rust binaries plus one PEP 621 config file:

| Tool / File | Replaces | Role on a Quant Desk |
| :--- | :--- | :--- |
| **`uv`** | `pip`/`venv`/`pyenv`/`poetry` | Env, resolver, `uv.lock`, wheels |
| **`Ruff`** | `flake8`/`black`/`isort` | Lint (`NPY` rules) + format |
| **`pyproject.toml`** | `setup.py`/`reqs.txt` | Single `[project]`/`[tool.*]` |
| **`mypy` / `pyright`** | Runtime `TypeError` | Strict static type checking |

- **Deterministic builds via `uv.lock`:** `uv` resolves dependencies 10×–100× faster than `pip` via a content-addressed hard-link cache and writes a cross-platform, hash-pinned `uv.lock`. Apps commit `uv.lock` and deploy via `uv sync --frozen --no-dev` inside multi-stage Docker images so `numpy`/`scipy` never drift between runs.
- **`src/` layout + `py.typed`:** Placing importable code under `src/optpricer/` forces tests to import the *installed* wheel (`hatchling` for pure Python, `maturin` for Rust) rather than the working directory. Shipping an empty `py.typed` marker lets downstream `mypy --strict` or `pyright` trust your `NDArray[np.float64]` annotations.
- **Layered architecture & invariants:** Keep math inside a pure, I/O-free core. Inject startup-validated config with **`pydantic-settings`** (`init > env > .env > defaults`), log via `logging.getLogger(__name__)` (libraries never call `basicConfig`; the app edge configures JSON via `structlog`), and expose thin **Typer** Command-Line Interface (CLI) or **FastAPI** `/price` adapters tested with `TestClient`. Gate commits via **`pre-commit`** (`ruff check --fix`, `ruff format`, `mypy`).
- **Testing quant invariants:** Never assert `==` on IEEE-754 floats (`0.1 + 0.2 != 0.3`); use `pytest.approx` and `np.testing.assert_allclose(..., rtol=1e-9)`. Pair `pytest` fixtures/parametrize with **`Hypothesis`** property-based testing to verify **no-arbitrage bounds** and **put-call parity** across extreme inputs:

```python
from math import exp
import pytest
from hypothesis import given, strategies as st

@given(
    S=st.floats(1.0, 1e4), K=st.floats(1.0, 1e4),
    T=st.floats(1e-3, 5.0), sig=st.floats(1e-3, 3.0),
)
def test_parity_and_bounds(S, K, T, sig):
    c = bs_price(S, K, T, 0.03, sig, call=True)
    p = bs_price(S, K, T, 0.03, sig, call=False)
    fwd = S - K * exp(-0.03 * T)
    assert c >= max(fwd, 0.0) - 1e-6
    assert (c - p) == pytest.approx(fwd, rel=1e-9)
```

---

## 2. NumPy 2.0 & The Vectorization Mindset

A Python `for` loop over one million floats executes a bytecode dispatch, a heap pointer chase to a boxed `PyObject`, a type check, and refcount updates on every iteration — running **100×–500× slower** than C. Vectorization pushes uniform math into one call to a compiled C universal function (**ufunc**) running Single Instruction Multiple Data (SIMD) over contiguous memory (see [Concurrency & Parallelism](../../concurrency-and-parallelism/README.md) for SIMD hardware).

### `ndarray` Memory Layout, Strides & Contiguity

An `ndarray` is a lightweight metadata header pointing to one flat, typed C buffer:

```text
  Python list[float]          NumPy ndarray (float64)
  ┌─────┐                     header: data_ptr, dtype=f64
  │ ptr │──► PyFloat(100.0)           shape=(2,3)
  │ ptr │──► PyFloat(101.0)           strides=(24, 8)
  └─────┘                             ▼
   scattered, boxed, slow     ┌─────┬─────┬─────┬─────┐
                              │100.0│101.0│102.0│ ... │
                              └─────┴─────┴─────┴─────┘
                               8 bytes each, SIMD-hot
```

- **Strides & order:** Strides give the byte jump per axis. For a C-order (row-major) `(2, 3)` `float64` matrix, `strides = (24, 8)` — `3 × 8 = 24` bytes down a row, `8` bytes across a column. NumPy defaults to row-major (`C_CONTIGUOUS`); Fortran/LAPACK/Eigen expect column-major (`F_CONTIGUOUS`). Transposing `M.T` moves **zero bytes**, returning a view with swapped strides `(8, 24)`. Enforce layout before C++/LAPACK boundaries with `np.ascontiguousarray` or `np.asfortranarray`.
- **Dtype traps:** Default to `float64` for money, vols, and P&L (`float32` drifts in long covariance sums). Unlike Python `int`, NumPy integers **overflow silently**: `np.int8(127) + np.int8(1) == -128`.

### Views vs Hidden Copies & Broadcasting Rules

| Operation | Result | Example |
| :--- | :--- | :--- |
| Basic slice / `.T` | **View** (shared RAM) | `a[2:5]`, `a[::2]`, `M.T` |
| Integer fancy index | **Copy** (new buffer) | `a[[0, 2, 4]]` |
| Boolean mask filter | **Copy** (new buffer) | `a[a > 0]` |
| `sliding_window_view` | **View** (strided) | Rolling windows, 0-copy |

**Broadcasting** compares shapes **right-to-left**: trailing axes match if equal or `1`, stretching size-1 axes via **stride 0** with zero copy. Remember: **`axis=k` is the axis that disappears**, **`keepdims=True`** preserves broadcasting alignment (`P - P.mean(axis=1, keepdims=True)`), and `np.cov(logret, rowvar=False)` is required because NumPy defaults to rows as variables (opposite the `(days, assets)` desk convention). For memory-bound expressions, `np.add(a, b, out=z)` avoids temporary allocations.

### `np.einsum`, Sliding Windows & Vectorized Monte Carlo

**`np.einsum`** computes portfolio variance `wᵀΣw` and batched tensor ops without intermediates; **`sliding_window_view`** builds zero-copy rolling views; **`np.random.default_rng(seed)`** (PCG64) replaces legacy global `np.random.seed` and provides `.spawn(k)` for independent parallel Monte Carlo streams (see [08. Numerical Pricing](08-numerical-pricing-monte-carlo-and-pde-methods.md)):

```python
import numpy as np
from numpy.lib.stride_tricks import sliding_window_view

w = np.array([0.6, 0.4])  # portfolio vol via einsum
cov = np.array([[0.04, 0.01], [0.01, 0.09]])
vol = np.sqrt(np.einsum("i,ij,j->", w, cov, w))  # 18.33%

px = np.array([100.0, 102.0, 101.0, 105.0, 104.0])
sma3 = sliding_window_view(px, 3).mean(axis=-1)  # 0-copy

rng = np.random.default_rng(7)  # 1M-path GBM call
S0, K, r, sig, T = 100.0, 100.0, 0.02, 0.20, 1.0
Z = rng.standard_normal(1_000_000)
ST = S0 * np.exp((r - 0.5*sig**2)*T + sig*np.sqrt(T)*Z)
pay = np.maximum(ST - K, 0.0)
call_px = np.exp(-r*T) * pay.mean()              # ~8.43
se = np.exp(-r*T) * pay.std() / np.sqrt(len(Z))
```

---

## 3. Time-Series DataFrames (Polars, DuckDB, Pandas) & SciPy

Raw `ndarray` buffers know nothing about timestamps, symbols, or holidays. For labeled market data, late-2026 desks combine four engines:

| Engine | Core Architecture | Quant Sweet Spot |
| :--- | :--- | :--- |
| **Polars** | Rust + Arrow, multi-thread | Large backtests, lazy query opt |
| **DuckDB** | Embedded OLAP SQL engine | Direct SQL over Parquet lakes |
| **Pandas** | NumPy / PyArrow, CoW 3.0 | Notebooks, bank platforms |
| **ArcticDB** | C++ engine over S3/LMDB | Versioned, bitemporal research |

**Why Polars and DuckDB have overtaken legacy Pandas at scale:** Classic Pandas is single-threaded, eager, and RAM-heavy (`iterrows`/`apply(axis=1)` run 100×–700× slower than column ops). **Polars** runs on Apache Arrow columnar buffers, parallelizes across all cores, and applies a **lazy query optimizer** (`.scan_parquet()...collect()`) with predicate pushdown, projection pushdown, and expression fusion — routinely **5×–50× faster** than Pandas. **DuckDB** runs vectorized in-process SQL directly over **Parquet** tick lakes (columnar, typed, 5×–50× smaller than CSV, partitioned by `date=/sym=`) with native `ASOF JOIN` and zero server ops.

### Five Non-Negotiable Time-Series Hygiene Rules

1. **UTC timestamps & DST:** Naive timestamps cause silent 5.5-hour (IST) or 1-hour Daylight Saving Time (DST) skews across London, New York, and NSE sessions. Localize feeds to UTC (`tz_localize("UTC")`) and convert (`tz_convert(...)`) only at display edges. Never assume `1 day = 86,400s` across DST, and note FX rollover is **17:00 New York**, not UTC midnight.
2. **Backward `join_asof` / `merge_asof`:** Sort both frames by timestamp and join with `direction="backward"` (Polars `strategy="backward"`) plus a strict `tolerance` (e.g., `2s`) so prevailing bid/ask quotes never leak from the future and stale quotes become `null`/`NaN`.
3. **Forward-fill only (`ffill`):** Carry the last good rate across quiet bars. **`bfill` and `interpolate` leak future prices** across the decision boundary — poison in any backtest.
4. **Corporate actions & returns:** For equities (AAPL, NIFTY constituents), compute returns on **split- and dividend-adjusted** closes so a 4:1 split does not look like a −75% crash. Use **log returns** `ln(P_t/P_{t-1})` for time aggregation (additive over days) and **simple returns** `P_t/P_{t-1} − 1` for cross-asset portfolios. Annualize daily vol by `σ_ann = σ_daily × √252`.
5. **Bar edges & writes:** Verify `closed="left", label="left"` on resampled Open-High-Low-Close-Volume (OHLCV) bars (`09:30` = `[09:30, 09:31)`), cast string symbols to `category`, and mutate Pandas via a single `.loc[mask, col] = val` (never chained `df[m][c] = val`, broken under Pandas 3.0 Copy-on-Write).

```python
import polars as pl
# Lazy Parquet scan -> backward as-of quote (no leak)
tr = pl.scan_parquet("s3://ticks/2026-06-12/*.pq")
qt = pl.scan_parquet("s3://quotes/2026-06-12/*.pq")
aligned = (
    tr.filter(pl.col("sym") == "EUR").sort("ts")
    .join_asof(
        qt.filter(pl.col("sym") == "EUR").sort("ts"),
        on="ts", strategy="backward", tolerance="2s",
    )
    .with_columns(mid=(pl.col("bid") + pl.col("ask")) / 2)
    .collect()
)
```

### SciPy & `statsmodels`: The Numerical Solver Menu

Quant libraries delegate numerical kernels to SciPy's compiled Fortran/C routines (LAPACK, MINPACK, QUADPACK):

| Quant Problem | SciPy / Stats Call | Critical Production Note |
| :--- | :--- | :--- |
| Implied vol / YTM | `optimize.brentq` | Bracketed; cannot diverge |
| Vol surface fit | `optimize.least_squares` | Trust-region on residuals |
| Constrained opt | `optimize.minimize` | L-BFGS-B / SLSQP scalars |
| Yield curve interp | `PchipInterpolator` | Monotone; no neg forwards |
| VaR & fat tails | `stats.norm.ppf`, `t.fit` | `ppf(0.01)` = 99% VaR cut |
| Correlated MC / PDE | `linalg.cholesky`, `solve` | Never `inv(A) @ b` |
| 1D–2D / Hedge β | `quad` / `statsmodels.OLS` | Always call `add_constant` |

- **`brentq` vs Newton:** Newton-Raphson (`σ_{n+1} = σ_n − f/vega`) diverges on deep Out-of-the-Money (OTM) options where `vega → 0`. Production desks use bracketed `brentq(f, 1e-6, 5.0)` as the guaranteed-convergent solver.
- **Curves, covariance & VaR:** Unconstrained `CubicSpline` can oscillate into negative forward rates (arbitrage); prefer **log-linear Discount Factors** or monotone **PCHIP**. If a ragged empirical correlation matrix fails `cholesky` (`LinAlgError`, non-Positive Semi-Definite), clip negative eigenvalues via `eigh` first; use `solve_banded` for tridiagonal PDE steps and `svd`/`eigh` for yield-curve PCA (level, slope, curvature). For parametric 99% 1-day Value at Risk (VaR) with daily `σ = $50k`, `−50_000 × norm.ppf(0.01) ≈ $116,317`.

```python
from scipy.optimize import brentq
from scipy.linalg import cholesky

# Implied vol: S=100, K=100, r=2%, T=1y, mkt=10.45 -> 25%
iv = brentq(lambda s: bs_price(100,100,1,0.02,s)-10.45,
            1e-6, 5.0, xtol=1e-8)
# Correlated shocks (rho = 0.60) for 2-asset Monte Carlo
L = cholesky([[1.0, 0.6], [0.6, 1.0]], lower=True)
corr_shocks = L @ rng.standard_normal((2, 100_000))
```

---

## 4. Breaking Out of Python & The GIL: Native Acceleration

Vectorization hits a ceiling on **stateful sequential recursion** (path-dependent Monte Carlo, Exponentially Weighted Moving Average (EWMA) variance, order-book replay) and **branchy trees** (American early exercise). Never rewrite blind — climb the ladder only as far as the profiler demands:

```text
  Step 0: PROFILE (timeit · cProfile · py-spy · scalene)
            ▼
  Step 1: VECTORIZE (NumPy / Polars) ──► 50×–500× speedup
            ▼  irreducible sequential loop?
  Step 2: NUMBA @njit (LLVM JIT) ──────► 50×–200× (1 line)
            ▼  branchy / C-lib wrap / no JIT runtime?
  Step 3: CYTHON (cdef + memoryview) ──► precompiled .so
            ▼  prod C++ engine or greenfield Rust kernel?
  Step 4: pybind11/nanobind (C++)  ────► zero-copy, no GIL
          PyO3 + maturin (Rust)          2026 default
```

### Profiling & The Global Interpreter Lock (Late 2026)

- **Profile first:** `cProfile -s cumtime` locates hot functions (`tottime` = self, `cumtime` = inclusive); `line_profiler` gives per-line `% Time`; **`py-spy`** captures low-overhead sampling flamegraphs on live services; **`scalene`** separates Python overhead from C time and RAM allocations.
- **The Global Interpreter Lock (GIL):** CPython's GIL serializes pure-Python bytecode across threads — 8 CPU-bound Python threads thrash on one core. Free-threaded ("no-GIL") CPython arrived experimentally in 3.13 and became officially supported (optional build) in 3.14+, though many C extensions remain mid-migration.
- **Production rule:** `threading`/`asyncio` for **I/O-bound** feeds (GIL releases on socket waits); `multiprocessing`/`joblib` for coarse **CPU-bound pure Python**; **release the GIL inside native code** (`Numba nogil=True`, Cython `with nogil:`, C++ `py::gil_scoped_release`, Rust `py.allow_threads`) so threads saturate all cores with zero pickling.

| Tool | Build / Effort | Strengths & 2026 Role |
| :--- | :--- | :--- |
| **Numba `@njit`** | Zero build, 1 line | LLVM JIT for stateful array loops |
| **Cython** | `.pyx` + C compile | `cdef` types, branchy C-lib wrap |
| **`pybind11`/`nanobind`** | CMake / scikit-build | Bind existing C++ desk engines |
| **`PyO3` + `maturin`** | Cargo + `uv` | 2026 gold standard for new Rust |

- **Numba (`@njit`):** Compiles numeric Python loops via LLVM (`~70×` speedup on 100k-path × 252-step MC: `9.1s → 0.13s`). Warm up once before timing, set `cache=True`, use `parallel=True` + `prange`, and disable `fastmath=True` where bit-exact results are audited.
- **`pybind11` / `nanobind` & `PyO3`:** Banks and HFTs write the pricer **once in C++** and expose it via `pybind11` (zero-copy NumPy buffer protocol) or its leaner C++17 successor **`nanobind`** (smaller binaries + auto `.pyi` stubs). For new GIL-free hot-path extensions, **`PyO3 + maturin`** (Rust) is the 2026 gold standard, building native wheels straight from `uv`.

```python
from numba import njit
@njit(cache=True, nogil=True)
def ewma_vol(rets: np.ndarray, lam: float) -> np.ndarray:
    var = np.empty(rets.shape[0], dtype=np.float64)
    v = var[0] = rets[0] * rets[0]
    for i in range(1, rets.shape[0]):
        v = lam * v + (1.0 - lam) * rets[i] * rets[i]
        var[i] = v
    return np.sqrt(var)
```

```cpp
// Zero-copy C++ binding with GIL released (pybind11)
#include <pybind11/numpy.h>
namespace py = pybind11;
double sum_buf(py::array_t<double, py::array::c_style> a){
  auto r = a.unchecked<1>();
  py::gil_scoped_release release; // free other threads
  double s = 0.0;
  for (py::ssize_t i = 0; i < r.shape(0); ++i) s += r(i);
  return s;
}
```

---

## 5. Market-Data SQL, KDB+/q Architecture & PyKX

### Analytical SQL for Market Data

SQL executes in a strict logical pipeline — `1. FROM/JOIN → 2. WHERE → 3. GROUP BY → 4. HAVING → 5. SELECT (Windows) → 6. ORDER BY → 7. LIMIT` — so **you cannot filter a window function inside `WHERE`**. Always wrap window functions in a Common Table Expression (**CTE**, `WITH ... AS`) and filter outside.

- **Windows, dedup & streaks:** `LAG(close) OVER (PARTITION BY sym ORDER BY ts)` computes returns (row 1 is `NULL`). Distinguish **`ROWS`** (physical rows) from **`RANGE`** (`RANGE BETWEEN INTERVAL '20 min' PRECEDING` — true time span for ragged ticks). Deduplicate late exchange prints with `ROW_NUMBER() OVER (PARTITION BY sym, trade_id ORDER BY recv_ts DESC) = 1`; detect consecutive limit-breach runs via **gaps-and-islands** (`rn_all − rn_flag`).
- **OHLCV & `ASOF JOIN`:** Bucket ticks with `date_trunc('minute', ts)` (Postgres) or `time_bucket` (TimescaleDB), joining a `generate_series` spine so quiet minutes are not silently dropped. Attach prevailing quotes via native `ASOF LEFT JOIN` (DuckDB/ClickHouse/QuestDB) or Postgres `LEFT JOIN LATERAL (... WHERE q.ts <= t.ts ORDER BY q.ts DESC LIMIT 1)`.
- **Indexing & sargability:** Order composite **B-tree** indexes `(equality, range)` — i.e., **`(sym, ts)`**, adding `INCLUDE (bid, ask)` for index-only scans. On massive append-only tables sorted by `ts`, a **BRIN** (Block Range Index) tracks min/max `ts` per disk block at ~1% B-tree RAM cost. Keep `WHERE` predicates **sargable**: write `ts >= '2026-06-12' AND ts < '2026-06-13'`, never `date_trunc('day', ts) = ...` (forces a `Seq Scan`). Verify plans with `EXPLAIN ANALYZE`.

```sql
WITH clean AS ( -- Dedup late ticks + sargable date range
  SELECT sym, ts, px, sz, ROW_NUMBER() OVER (
    PARTITION BY sym, trade_id ORDER BY recv_ts DESC
  ) AS rn FROM raw_trades
  WHERE ts >= '2026-06-12' AND ts < '2026-06-13'
)
SELECT t.sym, t.ts, t.px, q.bid, q.ask,
  SUM(t.px * t.sz) OVER w / SUM(t.sz) OVER w AS vwap20
FROM clean t ASOF LEFT JOIN quotes q
  ON t.sym = q.sym AND t.ts >= q.ts
WHERE t.rn = 1 WINDOW w AS (
  PARTITION BY t.sym ORDER BY t.ts
  ROWS BETWEEN 19 PRECEDING AND CURRENT ROW);
```

### KDB+/q Architecture, Vector Essentials & `PyKX`

Row-stores interleave all columns per row, wasting disk bandwidth when scanning `px` over billions of ticks. **KDB+** stores contiguous column arrays, runs vectorized SIMD scans, and unifies real-time capture with historical archives via the canonical **Tick Architecture**:

```text
  Feed Handler (NSE / NASDAQ / Bloomberg / Reuters)
        │  async publish
        ▼
  ┌───────────────────┐   durable write
  │  Tickerplant (TP) │──────────────────► TP Log (replay)
  └─────────┬─────────┘
            │ fan-out pub/sub
            ▼
  ┌───────────────────┐   EOD flush      ┌───────────────┐
  │ RDB (in-RAM today)│─────────────────►│ HDB (on-disk) │
  └─────────┬─────────┘                  │ /2026.06.12/  │
            │                            │  sym (`p#)    │
            ▼                            └───────┬───────┘
  ┌──────────────────────────────────────────────┴───────┐
  │  Gateway (unified live RDB + historical HDB router)  │
  └──────────────────────────┬───────────────────────────┘
                             │ PyKX (zero-copy Arrow/IPC)
                             ▼
                  Polars / NumPy / Python
```

The **Tickerplant (TP)** writes every tick to an append-only **TP log** (event-sourced recovery) and fans it out to the in-memory **Real-Time Database (RDB)**. At EOD, the RDB flushes to the **Historical Database (HDB)** as date-partitioned splayed directories tagged with lightweight column attributes: `` `s# `` (sorted binary search), `` `p# `` (parted — contiguous `sym` blocks per date partition), `` `g# `` (grouped hash), and `` `u# `` (unique). A **Gateway** unifies live RDB and historical HDB queries.

In **q**, evaluation is **strictly right-to-left** with zero precedence (`2*3+4` = `14`!), `:` assigns while `=` tests equality, and symbols start with a backtick (`` `AAPL ``). Its core Transaction Cost Analysis (TCA) primitives are **`xbar`** (bar bucketing), **`aj`/`aj0`** (as-of join; `aj0` keeps the quote's timestamp to measure staleness), and **`wj`/`wj1`** (**window join** for slippage and **markout analysis**, aggregating quotes across `[t − 1s, t + 5s]`; `wj` includes the entry prevailing value, `wj1` strictly inside the window). **`PyKX`** bridges KDB+ directly to **Apache Arrow / Polars / Python** zero-copy:

```q
/ 1) 1-min OHLCV + VWAP bars via xbar
select open:first px, high:max px, low:min px,
       close:last px, vwap:sz wavg px
  by sym, 0D00:01:00 xbar time from trades

/ 2) As-of join (aj) & window join (wj) for +5s markout
aj[`sym`time; trades; quotes]
w: (-0D00:00:01; 0D00:00:05) +\: trades`time
wj[w; `sym`time; trades;
   (quotes; (min; `bid); (max; `ask); (last; `mid))]
```

```python
import pykx as kx, polars as pl
# Execute q aj/wj in-process or IPC -> zero-copy Polars
tbl = kx.q("aj[`sym`time; trades; quotes]").pa()
df = pl.from_arrow(tbl)
```

---

## 6. Failure Modes, Traps & 60-Second Cheat Sheet

Quant interviews and live desks test **numeric and systems failure modes** more than syntax trivia:

| Failure Mode / Trap | Root Cause | Production Impact | Fix |
| :--- | :--- | :--- | :--- |
| **Look-ahead bias** | `join_asof` forward/nearest, `bfill` | Fake Sharpe; live losses | `backward` + `tolerance` + `ffill` |
| **Silent view mutation** | Basic slice `v = a[2:5]; v[0] = 9` | Corrupts parent array | Call `.copy()` before mutating |
| **Mutable default arg** | `def add(x, buf=[])` at def time | Leaks state across calls | `buf=None` sentinel idiom |
| **`float64` cash drift** | IEEE-754 binary (`0.1+0.2 != 0.3`) | Settlement / audit break | `Decimal` for cash; `f64` math |
| **GIL thread stall** | 8 Python threads on CPU loop | 1-core lock contention | `multiprocessing` / `nogil` C++ |
| **Non-sargable SQL** | `WHERE date_trunc('day', ts)=...` | Billion-row `Seq Scan` | Range `ts >= d AND ts < d+1` |
| **Pandas row loops** | `iterrows()` / `apply(axis=1)` | 100×–700× slower EOD | Vectorize / `transform` / Polars |
| **Object RAM bloat** | Millions of Python tick objects | OOM kills replay job | `__slots__` (~50% cut) / `yield` |

- **`float64` vs `decimal.Decimal` & `NaN`:** Use `float64` for pricing/Greeks/MC (SIMD speed, verified via `pytest.approx`/`assert_allclose`) and `decimal.Decimal` (exact base-10, ~20×–50× slower) for cash ledgers, fees, and tick-size rounding. Remember `nan != nan` breaks naive dedup — always guard with `np.isnan` / `.isna()`.
- **Memory & streaming primitives:** **`__slots__`** drops per-instance `__dict__`, cutting memory ~40%–55% across millions of order objects. **Generators (`yield`)** stream Volume-Weighted Average Price (VWAP) in `O(1)` RAM. Maintain a streaming **running median** via two `heapq` heaps (negated lower max-heap + upper min-heap: `O(log n)` push, `O(1)` median). Always attach `@functools.wraps(fn)` in decorators (`@lru_cache`) and wrap sockets with `@contextmanager` + `try/finally` (Python RAII).

```text
  60-SECOND QUANT PYTHON / SQL / KDB+ CHEAT SHEET
  ───────────────────────────────────────────────────────
  Tooling:  uv + uv.lock + Ruff + mypy + pytest/Hypothesis
  NumPy:    buffer + strides; slice=view, fancy/mask=copy;
            einsum (w^T Sigma w); default_rng().spawn()
  TS Stack: Polars (lazy Arrow) + DuckDB (SQL on Parquet)
            UTC · backward join_asof + tolerance · ffill
            split/div adjusted · log(time)/simple(port)
  SciPy:    brentq (IV) · least_squares · PCHIP · cholesky
            solve_banded (never inv!) · OLS + add_constant
  Speed:    profile → vectorize → Numba @njit → Cython →
            pybind11/nanobind (C++) or PyO3+maturin (Rust)
  SQL:      WHERE < SELECT (CTE for windows) · ROWS≠RANGE
            composite (sym, ts) B-tree / BRIN · sargable
  KDB+/q:   Feed→TP(+log)→RDB→EOD→HDB(`p# sym) + Gateway
            right-to-left eval · xbar · aj/aj0 · wj · PyKX
```

← [09. Quant C++20/26, Templates & Live Drills](09-quant-cpp-modern-idioms-and-live-drills.md) · [Index](../README.md) · Next: [11. Low-Latency System Design & Trading Architecture →](11-low-latency-system-design-and-trading-architecture.md)
