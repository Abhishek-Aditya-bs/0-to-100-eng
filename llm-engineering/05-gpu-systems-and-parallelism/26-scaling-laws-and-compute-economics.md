[← LLM Engineering Index](../README.md) · Chapter 26 of 44 · Track: GPU Systems & Parallelism

# 26. Scaling Laws & Compute Unit Economics

> **Scaling laws are capacity planning for intelligence: the empirical physics and CapEx-vs-OpEx math that decide whether your next million USD belongs in bigger weights, more tokens, RLVR sandboxes, or test-time reasoning.**

---

## 1. The Engineering Problem

Chapters 23–25 gave you the systems stack: GPU memory hierarchies, fused SRAM kernels, and 5D parallelism across thousands of accelerators. None of that answers the most expensive question an AI engineering leader faces: **how should you spend a fixed compute budget?**

Suppose you have 10M USD of H100/B200 GPU-hours to ship a production model. You face four competing sinks for every FLOP:
- **More parameters (`N`):** Higher knowledge capacity, but linearly slower and pricier to serve on every user request.
- **More pretraining tokens (`D`):** Squeezed into smaller weights for dirt-cheap serving, until data quality or model capacity saturates.
- **RLVR post-training:** Buying verifiable math, code, and tool-use rollouts to unlock reasoning beyond passive next-token prediction.
- **Test-time compute:** Shifting budget out of training CapEx into inference OpEx, spending extra thinking tokens only on hard queries.

Guessing wrong burns tens of millions of USD. Early labs over-indexed on parameters and shipped sluggish, under-trained giants; naive teams today over-train tiny models past capacity saturation or quote raw GPU-hours as if R&D were free.

Scaling laws turn these bets into repeatable unit economics—and bridge Track 05's training clusters directly into Track 06's inference economics.

---

## 2. The Mental Model in One Picture

Modern LLM scaling is no longer a 1D dial ("make pretraining bigger"). It is a **3-Axis Compute Allocation** problem coupled to a **Lifecycle Cost Curve** that balances one-time training CapEx against perpetual serving OpEx.

```text
  THE 3-AXIS SCALING CUBE (2025-2026 COMPUTE ALLOCATION)
  ====================================================================
                    Axis 2: RLVR Post-Training
                    (Math/Code/Agent Sandboxes; >10% of pretrain)
                       ^
                      /
                     /      * Frontier Reasoning (V3.2 / o3 / Grok)
                    /      /  (Sparse MoE + Heavy RLVR + Adaptive CoT)
                   +------+-----------------------> Axis 3: Test-Time
                  /|                                Compute (OpEx)
                 / |                                (Thinking tokens,
  Axis 1:       /  |                                 verifiers, PRMs)
  Pretraining  +   |
  (CapEx:      |   | * Chinchilla Optimum (D ~ 20*N: min train USD)
   6*N*D, MoE) |   |
               v   +--> Over-Trained Serving Tier (D = 1,000-4,500*N)
                        (Pay extra CapEx once -> cut OpEx ~10x)

  CHINCHILLA vs. INFERENCE-OPTIMAL OVER-TRAINING (FIXED TARGET LOSS)
  ====================================================================
  Lifecycle Cost
  (USD, log)
       ^
       |  \      Train CapEx only (Chinchilla min at D/N ~ 20)
       |   \    . . . . . . . . .
       |    \  /                 \   <- Huge N: cheap train,
       |     *                    \     brutal serving OpEx
       |    / \  Train + 100T Tok  \
       |   /   \ Inference OpEx     *  (70B @ 1.4T: D/N = 20)
       |  /     \__________________/
       | /             *
       |/        (8B @ 15T-36T: D/N = 1,875-4,500; min total USD)
       +--------------------------------------------------------->
        Small N, Huge D                            Huge N, Small D
        (Over-trained)                             (Under-trained)
```

Read both halves together:
- **Top:** Pretraining buys a base capability floor; RLVR amplifies reasoning policy; test-time compute rents extra IQ per hard request.
- **Bottom:** Minimizing *training* USD lands at Chinchilla (`D/N ≈ 20`). Minimizing *training + serving* USD pulls you hard to the left—smaller weights trained vastly longer.

---

## 3. How It Actually Works

### 3.1 The Master Compute Constraint (`C ≈ 6 · N · D`)

Every scaling calculation starts from one hardware identity for a dense Transformer of `N` non-embedding parameters trained on `D` tokens:
- **Forward pass:** Each weight executes one multiply-add (`2` FLOPs) per token → `2 · N · D` FLOPs.
- **Backward pass:** Computing activation gradients (`2 · N · D`) plus weight gradients (`2 · N · D`) → `4 · N · D` FLOPs.
- **Total training FLOPs:** `C ≈ 6 · N · D` (rising to `~7–8 · N · D` when activation checkpointing recomputes forward layers).

Attention's `O(seq²)` term is small relative to linear projections at standard pretraining lengths (`4K–8K`), making `6 · N · D` accurate within ~10% across orders of magnitude.

### 3.2 Kaplan (2020) vs. Chinchilla (2022)

Empirically, validation cross-entropy loss follows a smooth power law toward an irreducible language entropy floor `E`:

```text
  L(N, D) = E  +  A / N^alpha  +  B / D^beta

  Chinchilla fit (Hoffmann et al., 2022):
    E     ~ 1.69 nats/tok  (irreducible entropy of natural text)
    A/N^a : capacity error (A ~ 406, alpha ~ 0.34)
    B/D^b : finite-data    (B ~ 410, beta  ~ 0.28)
```

Because `N` and `D` are coupled by `C ≈ 6 · N · D`, minimizing `L(N, D)` at fixed compute `C` is a constrained optimization problem. Two landmark papers disagreed sharply on the answer:

- **Kaplan et al. (2020):** Found `N_opt ∝ C^0.73` and `D_opt ∝ C^0.27`. That prescription spawned giant, data-starved models like **GPT-3 175B** on `300B` tokens (`D/N ≈ 1.7`) and **Gopher 280B** on `300B` tokens (`D/N ≈ 1.1`).
- **The LR-Schedule Confound:** Kaplan used one long cosine decay schedule and read loss mid-flight. A model stopped at 10% of a cosine schedule still has a high learning rate—making short, data-starved checkpoints look artificially worse than they were, biasing the fit toward larger `N`.
- **Chinchilla (Hoffmann et al., 2022):** Ran fresh cosine decays terminating cleanly at each target `D` (IsoFLOP curves). Result: **scale `N` and `D` equally** (`N_opt ∝ C^0.50`, `D_opt ∝ C^0.50`), yielding the rule of thumb **`D_opt ≈ 20 · N_opt`**.

| Study / Era | LR Schedule | `N_opt`, `D_opt` Split | Flagship Example |
| :--- | :--- | :--- | :--- |
| **Kaplan (2020)** | Single long cosine | `C^0.73`, `C^0.27` | GPT-3 175B (`1.7×`) |
| **Chinchilla (2022)** | Fresh cosine per `D` | `C^0.50`, `C^0.50` | Chinchilla 70B (`20×`) |
| **Modern WSD (2025+)** | Constant + short decay | IsoFLOP + lifecycle | Qwen3 / DeepSeek-V3 |

**How labs actually fit scaling laws before spending 10M+ USD:** Nobody guesses `N` and `D` at full scale. Teams run cheap **IsoFLOP sweeps** (`10¹⁸–10²⁰` FLOPs, costing <1% of the final run), plot U-shaped loss parabolas at each fixed FLOP tier, and extrapolate the minima across 4–5 orders of magnitude. Modern Warmup-Stable-Decay (WSD) schedules make these sweeps 5× cheaper by branching short cooldowns from a single constant-LR trunk.

**Worked Example (Chinchilla 70B):**
- Optimal tokens: `D = 20 × 70B = 1.4T` tokens.
- Training compute: `C = 6 × (70 × 10⁹) × (1.4 × 10¹²) ≈ 5.88 × 10²³` FLOPs (`~5.9 × 10²³`).
- Payoff: Chinchilla 70B matched Gopher 280B's training compute (`~5.0 × 10²³` FLOPs) and **beat it decisively with 4× fewer weights**—cutting serving memory and latency by 4× immediately.

### 3.3 Inference-Optimal Over-Training (Why Everyone Violates Chinchilla)

Chinchilla solves the wrong objective for production engineering. It minimizes *training* compute for a target loss, assuming `D_inf = 0`—as if nobody will ever query the model after checkpointing.

In reality, total lifecycle compute spans training plus lifetime serving (Sardana et al., *"Beyond Chinchilla-Optimal"*, 2024):

```text
  C_total = C_train      +  C_inf
          = 6 * N * D_tr +  2 * N * D_inf

  Total USD = USD_train(N, D_tr) + USD_inf(N, D_inf)
  (Note: decode MFU is ~10-25% vs train MFU ~40-50%, so
   every inference FLOP costs ~2-4x more USD than a train FLOP!)
```

Once a model serves tens of trillions of tokens across an API or open-weights ecosystem, `C_inf` dwarfs `C_train` by `10×–100×`. Paying extra training CapEx once to shrink `N` pays compounding OpEx dividends forever.

**Worked Lifecycle Trade-Off (Serving `D_inf = 100T` Tokens):**
- **Chinchilla 70B (`D = 1.4T`):** `C_train = 5.9 × 10²³` FLOPs; `C_inf = 2 × 70B × 100T = 1.40 × 10²⁵` FLOPs (`24×` training!). Needs 2–4 GPUs with Tensor Parallelism.
- **Over-Trained 8B (`D = 15T`, `D/N = 1,875`):** `C_train = 6 × 8B × 15T = 7.2 × 10²³` FLOPs (`1.2×` the 70B run); `C_inf = 2 × 8B × 100T = 1.60 × 10²⁴` FLOPs—**8.75× cheaper inference forever** and fits on one GPU.
- **Breakeven math:** Comparing an over-trained 8B (`15T`) vs. a Chinchilla-sized 32B (`640B`, `1.2 × 10²³` FLOPs), the extra `6.0 × 10²³` training FLOPs pay back once `2 × (32B - 8B) × D_inf = 6.0 × 10²³` → **`D_inf = 12.5T` tokens** (and far sooner in USD due to lower decode MFU).

| Strategy (100T Served) | Train Compute | Inf Compute (100T) | Lifecycle Verdict |
| :--- | :--- | :--- | :--- |
| **Chinchilla 70B (`1.4T`)** | `5.9 × 10²³` FLOPs | `1.40 × 10²⁵` FLOPs | Cheap train, 9× OpEx |
| **Over-Train 8B (`15T`)** | `7.2 × 10²³` FLOPs | `1.60 × 10²⁴` FLOPs | ~8.8× cheaper OpEx |
| **Over-Train 8B (`36T`)** | `1.7 × 10²⁴` FLOPs | `1.60 × 10²⁴` FLOPs | Wins at `>50T` served |

That math explains why modern teams intentionally train **`100×–225×` past Chinchilla** (`D/N = 1,800–4,500`).

### 3.4 The 2025–2026 Multi-Axis Scaling Laws

Three structural shifts broke the 2022 single-curve world:

1. **Fine-Grained MoE Scaling Laws (Krajewski & Ludziejewski et al., 2024):**
   Sparse MoEs decouple FLOPs per token (`C ≈ 6 · N_active · D`) from total parameter capacity (`N_total`). Increasing expert **granularity** (many smaller experts + shared experts, e.g., 128–256 routed experts with top-8 active) shifts the compute Pareto frontier outward by **~3×–5× over dense models**, and the gap *widens* as training budgets grow.
2. **Data Wall → RLVR Post-Training Scaling:**
   Public high-quality web text is finite. Muennighoff et al. showed you can repeat unique data up to **~4 epochs** with minimal loss penalty; beyond that, marginal returns collapse. Frontier labs pivoted marginal CapEx into **RL with Verifiable Rewards (RLVR)**—executing millions of math, code, and agentic tool rollouts. Post-training compute jumped from `<0.5%` of pretraining in 2024 to **>10% of pretraining compute** in 2025–2026 frontier releases (e.g., DeepSeek-V3.2, OpenAI o3, Grok-3+).
3. **Test-Time Compute Scaling Laws (Snell et al., 2024):**
   Allocating extra inference tokens (long chain-of-thought, process verifiers, search) trades OpEx for higher `pass@1`. Snell et al. showed **adaptive compute-optimal scaling** (matching search/thinking budget to prompt difficulty) beats naive Best-of-N by **>4×** and lets a smaller model beat a **14× larger** dense model at matched FLOPs on hard tasks.

### 3.5 Emergent Abilities vs. Metric Mirages (`p^k` Amplification)

Cross-entropy loss drops smoothly as a power law, yet benchmark plots (multi-digit math, multi-step code) often sit flat at `0%` before spiking vertically. Wei et al. (2022) framed these as sudden "phase transitions."

Schaeffer et al. (2023) exposed the mathematical trap: **a smooth underlying capability passed through an all-or-nothing scorer creates a cliff.** If per-step token correctness is `p`, then exact-match accuracy across a `k`-token or `k`-step chain scales roughly as `p^k`:

```text
  Smooth per-step skill (p)  ->  All-or-nothing exact match (p^k)
  -----------------------------------------------------------------
  p = 0.70  |  p^5 = 16.8%  |  p^10 =  2.8%  |  p^20 =  0.08% (~0%)
  p = 0.85  |  p^5 = 44.4%  |  p^10 = 19.7%  |  p^20 =  3.9%
  p = 0.95  |  p^5 = 77.4%  |  p^10 = 59.9%  |  p^20 = 35.8%  (9x!)

  SAME MODELS, TWO SCORERS (SCHAEFFER ET AL., 2023)
  -----------------------------------------------------------------
  Token Log-Prob / Edit Dist         Exact Match (All k Tokens)
  high |           .---          100%|                .---
       |        .-'                  |               |
       |     .-'                     |               | <- "Mirage"
       |  .-'                        |              .'
  low  +-'---------------->        0%+-------------'--------->
         Compute C (log)               Compute C (log)
```

Moving `p` smoothly by `+0.10` (`0.85 → 0.95`) produces a **9× jump** on `p^20` (`3.9% → 35.8%`). Switch the metric to continuous token log-prob or edit distance and the "cliff" dissolves into a predictable straight line. **Systems takeaway:** fit scaling laws on smooth loss/Brier proxies to forecast training runs, but remember `p^k` cliffs are *economically real* for product users—an agent that passes 19 of 20 CI steps still breaks the build.

### 3.6 Real Compute Unit Economics (Back-of-the-Envelope USD Math)

Every Senior SWE should be able to price a training run or API endpoint on a whiteboard in 60 seconds.

**Formula 1 — Final-Run Training Cost (USD):**

```text
  GPU_secs  = (6 * N_active * D) / (Peak_FLOPs_GPU * MFU)
  GPU_hrs   = GPU_secs / 3,600
  Train_USD = GPU_hrs * USD_per_GPU_hr
```

- **Worked Example A — Dense 70B on 15T Tokens (H100 BF16):**
  - `C = 6 × 70B × 15T = 6.3 × 10²⁴` FLOPs.
  - H100 BF16 peak = `989 TFLOP/s`; at `MFU = 40%` → `395.6 TFLOP/s` effective.
  - `GPU_hrs = (6.3 × 10²⁴ ÷ 3.956 × 10¹⁴) ÷ 3,600 ≈ 4.42M` H100-hrs (rising to `~6M` hrs with activation checkpointing and evals).
  - At `2.50 USD/H100-hr`: **`~11.1M–15.0M USD`** for the single final run.
- **Worked Example B — DeepSeek-V3 MoE (671B total / 37B active, 14.8T tokens, H800 FP8):**
  - Sparse activation (`37B` active) + FP8 Tensor Cores (`~2×` BF16 peak) slashed final-run compute to **`2.788M` H800-hours** (`2.664M` pretrain + `0.119M` context extension + `0.005M` post-train).
  - Priced at `2.00 USD/H800-hr` rental: **`5.576M USD`** (`~5.6M USD`)—demonstrating how MoE + FP8 bends the training cost curve by an order of magnitude.

**Formula 2 — Inference Serving Cost per 1M Tokens (USD):**

```text
  USD_per_1M_tok = (Node_USD_hr * 277.8) / (Peak_tok_s * Avg_Util)

  (Since 1,000,000 / 3,600 sec/hr = 277.78; Avg_Util ~ 0.40-0.60
   accounts for diurnal traffic valleys and tail-latency headroom.)
```

- **Worked Example C — 8×H100 Node (`24 USD/hr`) Serving FP8 70B/MoE:**
  - At `12,000 tok/s` node throughput and `50%` average utilization (`6,000 tok/s` billed): `(24 × 277.8) ÷ 6,000 ≈ 1.11 USD/1M` output tokens.
- **Worked Example D — 8×B200 Blackwell Node (`40 USD/hr`) with FP4 MoE + P/D Disaggregation:**
  - At `60,000 tok/s` peak (`30,000 tok/s` at `50%` util): `(40 × 277.8) ÷ 30,000 ≈ 0.37 USD/1M` output tokens—and `< 0.15 USD/1M` for high-batch small models or cached prefill.

**Why APIs charge 3×–5× more for output tokens than input tokens:** Prefill processes all prompt tokens in parallel as large, compute-bound GEMMs (`>50%` Tensor Core utilization). Decode generates one token at a time while streaming the entire weight matrix and KV cache across HBM on every step (`<15%` Tensor Core utilization at small batch). That hardware asymmetry—the Roofline cliff from Chapter 23—is the direct reason Track 06 splits inference into dedicated Prefill and Decode systems.

**The Self-Hosting vs. Serverless API Breakeven:** Notice `Avg_Util` sitting in the denominator of Formula 2. That single term governs whether self-hosting saves or incinerates cash:

| Traffic Profile | Sustained Util (`U`) | 8×H100 Self-Host Cost | Smart Call |
| :--- | :--- | :--- | :--- |
| **Spiky / low QPS** | `~5%` (`600 tok/s`) | `~11.11 USD/1M` tok | Use serverless API |
| **Steady production** | `~50%` (`6,000 tok/s`) | `~1.11 USD/1M` tok | Self-host or hybrid |
| **Offline batch jobs** | `~85%` (`10,200 tok/s`) | `~0.65 USD/1M` tok | Self-host (spot/B200) |

Serverless providers multiplex thousands of tenants onto shared GPUs to keep `U > 50%` around the clock. Unless your own traffic sustains high utilization—or strict data-residency/latency SLAs mandate dedicated iron—paying per-token API rates beats renting idle GPUs by `5×–15×`.

---

## 4. What Ships in Production (2025–2026)

Production models tell the story of Chinchilla's deliberate abandonment and the collapse of serving costs.

### Over-Training Ratios Across Generations

| Model | Params (`N_tot` / `N_act`) | Tokens (`D`) | `D / N_act` (vs. 20×) |
| :--- | :--- | :--- | :--- |
| **GPT-3 (2020)** | 175B dense | 0.3T | `1.7×` (under-trained) |
| **Chinchilla (2022)** | 70B dense | 1.4T | `20×` (train-optimal) |
| **Llama 3 8B (2024)** | 8B dense | 15T | `1,875×` (~94× over) |
| **Gemma 3 27B (2025)** | 27B dense | 14T | `519×` (~26× over) |
| **Qwen3 8B / 32B (2025)** | 8B / 32B dense | 36T | `4,500×` / `1,125×` |
| **DeepSeek-V3 (2024–25)** | 671B / 37B MoE | 14.8T | `400×` active (`22×` tot) |
| **Qwen3-235B-A22B (2025)** | 235B / 22B MoE | 36T | `1,636×` active |

Notice the dual convergence in 2025–2026: **dense edge/mid-tier models** push `D/N` to `500×–4,500×` for cheap single-GPU serving, while **frontier flagships** combine sparse MoE (`22B–37B` active) with massive token counts (`15T–36T`) and heavy RLVR post-training (`>10%` of pretraining compute in DeepSeek-V3.2).

### The 2023 → 2026 Inference Price Collapse ("LLMflation")

Tracked by a16z ("LLMflation": **~10×/year** cost drop for fixed capability) and Epoch AI (**5×–50×/year** across major benchmarks), the cost of **GPT-4-equivalent intelligence** collapsed by **100×–300×** in three years:

| Era & Reference Tier | Input (USD/1M) | Output (USD/1M) | Primary Drivers |
| :--- | :--- | :--- | :--- |
| **Mar 2023 (GPT-4 launch)** | `30.00` | `60.00` | Giant early serving, FP16 |
| **Mid 2024 (GPT-4o / 3.5 tier)** | `2.50–5.00` | `10.00–15.00` | Over-training, GQA, FP8 |
| **2025–2026 (GPT-4 equiv.)** | `0.10–0.30` | `0.30–1.50` | Sparse MoE, FP4, B200, P/D |

Four compounding multipliers drove this 100×+ drop: **over-trained smaller/MoE weights** (~5×), **FP16 → FP8/FP4 quantization** (~2×–4×), **Hopper → Blackwell hardware FLOPs/HBM** (~3×–4×), and **serving-engine software**—PagedAttention, prefix caching, speculative decoding, and Prefill/Decode disaggregation (~2×–3×), which we dissect next in Track 06.

---

## 5. Trade-Offs & Production Gotchas

### Where Should Your Next Compute Dollar Go?

| Bottleneck / Workload | Best Allocation | Avoid |
| :--- | :--- | :--- |
| **High-volume low-latency API** | Over-train 8B–32B or sparse MoE | Chinchilla-sized dense 70B+ |
| **Hard math / coding / agents** | RLVR (`>10%` budget) + adaptive CoT | Purely bigger web pretrain |
| **Niche domain / proprietary data** | Mid-training + SFT/RL on domain | 10-epoch raw pretrain repeat |
| **One-off research / distillation** | Chinchilla teacher → distill small | Over-training teacher to 36T |

### Five Production Gotchas That Burn Real Budgets

- **Confusing final-run GPU-hours with total R&D spend:** DeepSeek-V3's `5.6M USD` figure reflects *only* the final successful run at `2 USD/H800-hr` rental. It excludes cluster CapEx, networking, failed runs, architecture ablations, synthetic data generation, and engineering payroll—typically **5×–20×** the headline number. Never pitch a CFO using final-run `6ND` alone.
- **Extrapolating power laws past the data wall:** Power laws assume fresh, IID, high-quality tokens. Repeating low-entropy web scrapes past ~4 epochs causes loss to flatten while memorization spikes; synthetic data loops without verifier filtering degrade tail diversity ("model collapse").
- **Over-training tiny models past capacity saturation:** Scaling `D` from `15T` to `36T` helps an `8B` model meaningfully, yet a `1B` model runs out of parametric capacity to store long-tail world facts long before `36T`. Past saturation, buy RAG/tool use or distillation instead of burning training GPUs.
- **Ignoring KV-cache and prefill economics in `USD/1M` spreadsheets:** `2 · N` FLOPs/token ignores attention's KV-cache footprint at `128K` context. Long-context agents blow past HBM capacity, collapse batch size, and drive real serving `USD/1M` up by `5×–10×` unless you deploy MLA/GQA, prefix caching, and P/D disaggregation.
- **Falling for the Jevons Paradox of LLM spend:** Per-token prices fell `100×`, yet total enterprise AI bills *rose*. Cheap tokens unlock multi-turn agentic loops, long reasoning chains (`10K–50K` thinking tokens), and repo-wide context—multiplying token volume faster than unit prices fall.

---

## 6. 60-Second Cheat Sheet

- **Master training equation:** `C ≈ 6 · N · D` (`2ND` forward + `4ND` backward; `6 · N_active · D` for MoE).
- **Kaplan vs. Chinchilla:** Kaplan over-scaled `N` (`C^0.73`) due to an LR-decay confound; Chinchilla fixed it to equal scaling (`D ≈ 20 · N`) for *training-compute* optimality.
- **Inference-optimal over-training:** Lifecycle cost is `6·N·D_train + 2·N·D_inf`. At trillions of served tokens, training `100×–225×` past Chinchilla (`8B` on `15T–36T` tokens) slashes total USD by ~10×.
- **2025–2026 3-Axis Scaling:** Fine-grained MoEs (`~3×–5×` efficiency), RLVR post-training (`>10%` of pretrain compute), and adaptive test-time compute (up to `14×` effective size boost on hard prompts).
- **Emergent abilities mirage:** Smooth per-token gains `p` amplified by all-or-nothing `p^k` scoring look like sudden cliffs; forecast training on smooth loss, evaluate products on end-to-end `p^k`.
- **Whiteboard USD math:** `Train_USD = (6ND ÷ (Peak × MFU × 3600)) × GPU_hr_USD`; `Serve_USD/1M = (Node_USD_hr × 277.8) ÷ (Peak_tok_s × Util)`.
- **LLMflation reality:** Equivalent intelligence dropped **100×–300×** (`30–60 USD/1M` → `<0.50 USD/1M`) from 2023 to 2026 via MoE + FP8/FP4 + Blackwell + serving engines—setting the stage for Track 06.

---

**Previous:** [25. 5D Parallelism (DP, TP, PP, CP, Wide-EP) & Collectives](25-parallelism-5d-dp-tp-pp-cp-ep.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [27. KV Cache, Prefill vs. Decode & PagedAttention](../06-inference-and-serving/27-kv-cache-prefill-decode-and-batching.md)
