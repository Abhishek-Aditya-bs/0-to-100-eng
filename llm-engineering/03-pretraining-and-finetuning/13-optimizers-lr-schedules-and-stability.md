[← LLM Engineering Index](../README.md) · Chapter 13 of 44 · Track: Pretraining & Fine-Tuning

# 13. Optimizers (AdamW, Muon), LR Schedules & Stability

> **Think of AdamW as a per-scalar auto-scaling PID controller that stores two float32 shadow copies of your entire model, and Muon as a matrix-aware preconditioner that stops 3 loud singular vectors from drowning out the other 4,093 directions. Together with WSD schedules and stability guardrails, they are how you push 15 trillion tokens through a 100B–1T parameter model without burning 10× extra VRAM or watching loss explode at step 40,000.**

---

## 1. The Engineering Problem

In Chapter 12, we built a 15-trillion-token pretraining curriculum and synthetic mid-training flywheel. Now comes the brutal numerical reality: turning raw minibatch gradients into weight updates across millions of GPU-hours without running out of HBM or nuking a multi-million-USD run mid-flight.

Plain SGD (`θ ← θ - η · g`) dies immediately on deep Transformers for three reasons:

- **Wildly mismatched scales:** A rare-token embedding row gets a nonzero gradient once every 500 steps; an RMSNorm gain gets hammered by every token. One global learning rate `η` either freezes slow weights or explodes fast ones.
- **Minibatch noise and ravines:** Steep across-valley walls flip gradient signs every step while the true downhill direction is shallow—SGD zigzags endlessly.
- **Catastrophic blowups at scale:** One corrupted batch, repetitive n-gram sequence, or runaway attention logit (`Q · Kᵀ`) can fire a 100× gradient spike that pushes weights into `NaN` in a single step.

Fixing SGD created a second crisis: **memory and sample efficiency**. Standard **AdamW** solves per-weight scaling, but its FP32 optimizer states consume **half of all training parameter memory** (`128 GB` for an 8B model before a single activation). Worse, AdamW treats a `4096 × 4096` projection matrix as 16.7 million unrelated scalars, leaving **~1.5×–2× compute efficiency** on the table—the exact gap that 2025–2026's **Muon** and **MuonClip** optimizers unlocked.

---

## 2. The Mental Model in One Picture

Every modern pretraining stack makes two coupled choices: **how to precondition each step** (per-scalar AdamW vs. matrix-orthogonalized Muon) and **how to schedule the step size** (fixed-budget Cosine vs. forkable WSD):

```text
  OPTIMIZER GEOMETRY: Per-Scalar (AdamW) vs. Per-Matrix (Muon)
  ============================================================
  AdamW (1D elementwise):           Muon (2D hidden matrices):
  W_ij -> m_ij, v_ij (2 FP32)       G (n x m) -> M = β*M + G (1 state)
  step ≈ -η * m_hat / √v_hat        5x BF16 Newton-Schulz: M -> U*Vᵀ
  Normalizes each scalar alone;     Equalizes singular values -> 1;
  3 loud directions still hog W     all 4,096 directions learn evenly

  LR SCHEDULE: Cosine (Fixed T) vs. WSD (2025-2026 Standard)
  ============================================================
  Cosine (must pick T upfront):     WSD (fork cooldown anytime):
  η_max  ╭─╮                        η_max  ╭────────────────╮
         │  ╲___                           │  stable plateau│╲
         │      ╲___                       │  (fork decay   │ ╲ sharp
     0 ──╯          ╲─ η_min           0 ──╯   at 5T, 10T)  │  ╲ decay
        └┬┴────────────┘                  └┬┴───────────────┴───┘
        warm  cosine to T                 warm   stable      10-20%
```

If you operate production control systems, every optimizer and stability primitive maps cleanly to systems engineering:

| Pretraining Primitive | Systems Engineering Equivalent |
| :--- | :--- |
| **AdamW (`m_t`, `v_t`)** | Per-scalar auto-scaling PID controller |
| **Muon (`Newton-Schulz`)** | Matrix-level bandwidth equalizer across directions |
| **WSD Schedule** | Long-lived canary branch + on-demand release cut |
| **Grad Clip + `β2=0.95`** | Circuit breaker + short-window p99 smoothing |
| **μP Parameterization** | Scale-invariant config transfer (staging → prod) |

---

## 3. How It Actually Works

### 3.1 From SGD to AdamW — and the 16 Bytes/Param Wall

**Adam** combines two streaming exponential moving averages (EMAs) per parameter, where an EMA `ema ← β · ema + (1 - β) · x` tracks a sliding window of roughly `1 / (1 - β)` steps in `O(1)` memory:

- **First moment `m_t` (velocity):** EMA of raw gradients (`β1 = 0.9`, ~10-step window). Cancels oscillating ravine walls and smooths minibatch noise.
- **Second moment `v_t` (terrain slope):** EMA of squared gradients (`β2 = 0.95`, ~20-step window). Measures each coordinate's recent gradient magnitude.
- **Bias correction (`1 - β^t`):** Since `m_0 = v_0 = 0`, early EMAs under-report true scale. Dividing by `1 - β^t` restores unbiased scale in the opening steps; by step 100, `0.9^100 ≈ 0` and correction vanishes.

The ratio `m_hat / (√v_hat + ε)` acts as a per-coordinate signal-to-noise ratio. Consistent gradients yield `|m_hat| ≈ √v_hat`, capping every coordinate's step at `≈ η` whether its raw gradient was `0.001` or `100.0`.

**Why L2 regularization breaks inside Adam:** In plain SGD, adding `(λ/2) · ||θ||²` to the loss adds `λ · θ` to the gradient and shrinks weights uniformly. Inside Adam, however, `λ · θ` enters `m_t` and `v_t` and gets **divided by `√v_hat`**. Weights with large gradient history have their regularization divided away to near zero, while quiet weights get over-shrunk.

**AdamW (Decoupled Weight Decay)** fixes this by keeping `g_t` clean and applying weight shrink directly to `θ_t` outside adaptive normalization:

```text
  m_t   = β1 · m_{t-1} + (1 - β1) · g_t          # velocity EMA
  v_t   = β2 · v_{t-1} + (1 - β2) · g_t²         # slope EMA
  m_hat = m_t / (1 - β1^t)                       # unbias m
  v_hat = v_t / (1 - β2^t)                       # unbias v
  θ_t   = θ_{t-1} - η · (m_hat/(√v_hat + ε) + λ · θ_{t-1})
```

Trace one scalar step at `t = 1` (`θ_0 = 1.0`, `g_1 = 0.2`, `η = 0.1`, `β1 = 0.9`, `β2 = 0.95`, `λ = 0.1`):

```text
  m_1   = 0.9·0 + 0.1·0.2    = 0.02  -> m_hat = 0.02 / 0.1  = 0.2
  v_1   = 0.95·0 + 0.05·0.04 = 0.002 -> v_hat = 0.002 / 0.05 = 0.04
  step  = η·m_hat / √v_hat   = 0.1·(0.2 / 0.2) = 0.10 (always ≈ η!)
  decay = η·λ·θ_0            = 0.1·0.1·1.0     = 0.01 (decoupled)
  θ_1   = 1.0 - 0.10 - 0.01  = 0.89
```

Look closely at line 3: whether `g_1` had been `0.2` or `200.0`, `m_hat / √v_hat = 1.0` and the adaptive step stays pinned at `0.10`. Without bias correction, `m_1` would have been `10×` too small on step 1.

Notice the brutal memory price. Even when forward/backward passes run in `BF16`, tiny weight updates (`η ≈ 1e-4`) underflow `BF16`'s 7-bit mantissa, so standard mixed-precision AdamW keeps **FP32 master weights** plus **FP32 `m_t` and `v_t`**:

| Tensor (per parameter) | Precision | Bytes | Share |
| :--- | :--- | :---: | :---: |
| Compute weight (`W_bf16`) | BF16 | 2 | 12.5% |
| Gradient (`G_bf16`) | BF16 | 2 | 12.5% |
| Master weight (`W_fp32`) | FP32 | 4 | 25.0% |
| First moment (`m_t`) | FP32 | 4 | 25.0% |
| Second moment (`v_t`) | FP32 | 4 | 25.0% |
| **Total Static Memory** | **Mixed** | **16** | **100%** |

**Worked 8B Dense Model Calculation:**

```text
  8B params x 16 bytes/param = 128 GB static training state
    - BF16 weights + grads:   32 GB
    - FP32 master weights:    32 GB
    - AdamW states (m + v):   64 GB  <-- 50% of all static VRAM!
  Result: Already exceeds a single 80 GB H100 before 1 activation!
```

For a 70B dense model, static state hits **1.12 TB**; for a 671B MoE, **10.7 TB**. That single `16 bytes/param` arithmetic is why **ZeRO/FSDP sharding** (Chapter 17) and **low-precision optimizer states** (`BF16` moments in DeepSeek-V3, block-wise **8-bit AdamW** cutting states from `8 B` to `2 B`, or factored **Adafactor**) exist.

---

### 3.2 Muon & MuonClip — Matrix-Aware Optimization (2025–2026)

Element-wise AdamW ignores the most important structural fact of a Transformer: its hidden layers (`W_Q, W_K, W_V, W_O, W_up, W_gate, W_down`) are **2D linear operators**, not bags of independent scalars.

Take the SVD of a momentum matrix `M = U · S · Vᵀ`. In real Transformer training, the singular values in `S` are sharply top-heavy: a handful of dominant directions carry almost all the update energy, while thousands of rarer feature directions get starved. AdamW cannot see `U` and `V`—it only normalizes individual matrix entries.

**Muon (MomentUm Orthogonalized by Newton-Schulz)**, introduced by Keller Jordan and scaled to frontier LLMs by Moonshot AI and Essential AI, replaces per-scalar normalization with **per-direction orthogonalization**. It tracks a single momentum matrix `M_t` (cutting 2D optimizer state by **~50%** vs. AdamW) and maps `M_t` to its nearest semi-orthogonal matrix `O_t ≈ U · Vᵀ`, pushing every singular value toward `1`.

Computing an exact SVD per layer per step would crush GPU throughput. Instead, Muon normalizes `M_t` by its Frobenius norm and runs **5 fast BF16 Newton-Schulz iterations**—pure Tensor-Core matmuls costing `< 1–2%` of step FLOPs:

```python
def newton_schulz_5(G, eps=1e-7):
    # G: 2D momentum matrix [n, m]; runs in BF16 on Tensor Cores
    a, b, c = 3.4445, -4.7750, 2.0315
    X = G.bfloat16()
    X = X / (X.norm() + eps)              # spectral norm <= 1
    transposed = X.size(0) > X.size(1)
    if transposed:
        X = X.T
    for _ in range(5):
        A = X @ X.T                       # cheap [min, min] matmul
        B = b * A + c * (A @ A)           # odd degree-5 polynomial
        X = a * X + B @ X                 # pushes singular vals -> 1
    return X.T if transposed else X
```

Three production details turn Muon from a small-scale speedrun trick into a 1T-parameter workhorse:

- **Hybrid assignment (non-negotiable):** Muon applies **only** to 2D hidden matrices (attention and FFN projections). Token embeddings, LM head, RMSNorm gains, and biases stay on **AdamW**—an embedding table is a row lookup dictionary, not a linear map, so orthogonalizing its rows degrades rare-token learning.
- **Update-RMS matching (Moonlight):** Raw orthogonal matrices `O_t` have entry RMS `≈ 1 / √max(n, m)`, which varies across rectangular layers. Scaling the update by `0.2 · √max(n, m)` aligns Muon's update RMS with AdamW (`≈ 0.2`) so you can reuse existing AdamW learning rates and weight decay (`λ = 0.1`) directly.
- **MuonClip & QK-Clip (Kimi K2):** At 100B–1T scale, pure Muon triggers **exploding attention logits** (`S_max = max(Q · Kᵀ / √d_head)`). Standard **QK-Norm** breaks cleanly on **Multi-head Latent Attention (MLA)** because compressed keys/values live in low-rank shared latents. Moonshot AI's **QK-Clip** fixes it directly at the weights: whenever a head's max logit `S_max` breaches threshold `τ = 100`, rescale `W_Q` and `W_K` immediately after the Muon step:

```text
  If S_max(l, h) > τ (τ = 100):
    γ = min(1.0, τ / S_max(l, h))
    W_Q(l, h) <- √γ · W_Q(l, h)    # (or latent W_uq/W_uk/W_qr in MLA)
    W_K(l, h) <- √γ · W_K(l, h)    # caps Q·Kᵀ by γ without QK-Norm
```

Early in training, QK-Clip fires frequently to keep logits pinned at `100`; after tens of thousands of steps, weight decay pulls natural logits safely below `τ`, and QK-Clip quietly goes dormant—zero inference overhead.

**Memory & Distributed Execution (ZeRO-1 Muon):** On an 8B model, >90% of weights live in 2D hidden matrices. Dropping `v_t` saves **~30 GB** of FP32 optimizer state right away. Across a multi-node cluster, **Moonlight's Distributed Muon** avoids duplicating optimizer states by combining ZeRO-1 sharding with a lightweight `BF16` all-gather:

```text
  Step 1: Reduce-Scatter grads across DP ranks (same as ZeRO-1 AdamW)
  Step 2: Each rank updates its sharded momentum M_t locally in FP32
  Step 3: BF16 All-Gather full 2D M_t matrices (comm <= 1.25x ZeRO-1)
  Step 4: Run 5x BF16 Newton-Schulz -> update owned slice -> free
```

In production code, enforcing the hybrid Muon/AdamW split and weight-decay exclusions is just a clean parameter-group partition:

```python
muon_params, adam_decay, adam_no_decay = [], [], []
for name, p in model.named_parameters():
    if not p.requires_grad:
        continue
    if p.ndim == 2 and "embed" not in name and "lm_head" not in name:
        muon_params.append(p)            # hidden 2D matrices (wd=0.1)
    elif p.ndim >= 2 and "embed" not in name:
        adam_decay.append(p)             # LM head (AdamW, wd=0.1)
    else:
        adam_no_decay.append(p)          # norms, biases, embeddings
```

---

### 3.3 Learning Rate Schedules: Cosine vs. WSD & Critical Batch Size

Never launch a Transformer at peak `η_max`. In the first 500–2,000 steps, `v_t` is estimated from tiny samples and random weights sit on jagged cliffs. A **linear warmup** (`0 → η_max`) keeps steps small until moment estimates stabilize.

After warmup, the industry split into two regimes:

- **Cosine Decay (Classic):** Smoothly anneals `η_max → 0.1 · η_max` over a pre-committed step count `T`. **Fatal flaw:** `T` is hardcoded into the curve on day 1. If your budget doubles mid-run, you cannot extend the curve cleanly; if you stop at 60%, the model is under-annealed.
- **WSD — Warmup, Stable, Decay (2025–2026 Default):** Hold `η = η_max` flat across 80–90% of training, then apply a short, sharp decay (linear, `1 - √t`, or cosine down to `0` or `0.1 · η_max`) over the final 10–20% of tokens. **Why labs love it:** Every checkpoint on the flat plateau is an anytime fork point. You can keep pretraining continuously while forking short cooldown branches paired with high-quality mid-training/synthetic data (Chapter 12) to ship models at 5T, 10T, and 15T tokens without ever restarting:

```text
  Main trunk (constant η_max):
  0 ──/======[ckpt 5T]=========[ckpt 10T]=========[ckpt 15T]===> ...
                 │                  │                  │
                 ╲ (1T cool)        ╲ (2T cool)        ╲ (2T cool)
                  v                  v                  v
               Release v1         Release v2         Release v3
```

**Critical Batch Size (`B_crit`) & Batch-Size Warmup:** Minibatch gradient variance scales as `1 / B`. The **gradient noise scale** defines `B_crit`, the crossover where gradient signal equals minibatch noise:

| Batch Regime | Doubling `B` Buys | Engineering Verdict |
| :--- | :--- | :--- |
| **`B << B_crit`** | ~2× cleaner step; scale `η` up | Near-linear wall-clock speedup |
| **`B ≈ B_crit`** | Pareto knee (signal ≈ noise) | Optimal throughput/FLOP sweet spot |
| **`B >> B_crit`** | Marginal noise reduction | Burns 2× FLOPs for ~1× progress |

Because `B_crit` grows as loss drops, frontier runs use **batch-size warmup**—starting small (e.g., `3,072` sequences) when gradients are noisy and ramping up to massive batches (`15,360+` sequences) once the loss basin smooths out. Notably, **Essential AI (2025)** demonstrated that Muon sustains data efficiency at significantly larger batch sizes than AdamW, directly boosting cluster Model FLOPs Utilization (MFU).

---

### 3.4 The Training Stability Playbook & μP Transfer

At 100B+ scale, a single unaddressed loss spike can cascade into **irrecoverable divergence** (weights permanently trapped in saturated regions where loss never recovers even after the bad batch passes). Production runs layer six defenses:

1. **Global gradient norm clipping (`max_norm = 1.0`):** Compute `||g||_2` across all parameters flattened into one vector. If `||g|| > 1.0`, scale the entire gradient by `1.0 / ||g||`. Crucially, this preserves exact downhill *direction* and executes **before** `m_t, v_t` update. Watch the clip rate in telemetry: clipping on `> 5%` of steps signals excessive LR or bad data.
2. **Short second-moment window (`β2 = 0.95`, never `0.999`):** At `β2 = 0.999` (~1,000-step window), a sudden gradient spike hits `m_t` (`10`-step window) 100× faster than `v_t` can absorb it, firing a massive un-damped update—and then the polluted `v_t` lingers for 1,000 steps. Dropping `β2` to `0.95` (~20-step window) lets the denominator react fast and recover cleanly.
3. **Logit capping (QK-Norm, QK-Clip, and Z-loss):** Apply **QK-Norm** (RMSNorm on `Q` and `K`) in standard GQA Transformers or **QK-Clip** in MLA/Muon models to cap attention logits, plus **Z-loss** (`1e-5 · (log Σ exp(z_k))²`) on the LM head so output softmax denominators never drift into FP16/BF16 overflow.
4. **μP (Maximal Update Parameterization):** In standard parameterization, optimal `η_max` shifts unpredictably as you widen `d_model`, making hyperparameter search on a 100B model unaffordable. **μP** rescales initialization variance and per-layer AdamW learning rates explicitly by width `d` so feature updates stay `O(1)` across scales—letting you sweep `η` on a cheap **100M proxy** and transfer it zero-shot (**μTransfer**) to a **100B+ run**:

| Parameter Group | Init Variance (`σ²`) | AdamW LR Scaling |
| :--- | :---: | :---: |
| **Input / Embeddings** | `O(1)` | `O(1)` (fixed) |
| **Hidden 2D Matrices** | `O(1 / d)` | `O(1 / d)` |
| **Output LM Head** | `O(1 / d²)` (or `0`) | `O(1 / d)` |

5. **Poisoned-batch skipping & checkpoint rollback:** When a sharp spike still slips through, run a fast triage instead of hoping it heals:

```text
  Loss jumps (e.g. 1.8 -> 4.5) at step 40,000
    ├── Recovers in <50 steps & grad norm drops? -> Keep running
    └── Stays elevated / NaN / attention logits > 100?
          1. Roll back to last clean checkpoint (t - 200 steps)
          2. Skip deterministic batch slice (bad n-gram / corrupt doc)
          3. Resume (0.5x LR dip for 200 steps) & audit max logits
```

---

## 4. What Ships in Production (2025–2026)

By 2026, AdamW (`β1=0.9, β2=0.95, wd=0.1, ε=1e-8`) remains the battle-tested baseline, while **Muon/MuonClip** is the first optimizer in a decade to clear the trillion-parameter production bar:

| Frontier Model (2025–2026) | Optimizer Recipe | LR Schedule & Batch | Stability Guardrails |
| :--- | :--- | :--- | :--- |
| **Kimi K2** (1T / 32B MoE, 15.5T tok) | **MuonClip** on 2D + AdamW on edges | Cosine/WSD cooldown; high-efficiency tokens | **QK-Clip (`τ=100`)** on MLA; **0 loss spikes** |
| **Moonlight** (16B MoE, 5.7T tok) | **Distributed Muon** + RMS align (`0.2`) | ~2× compute efficiency vs. tuned AdamW | ZeRO-1 `BF16` all-gather (`≤1.25×` comm) |
| **GLM-4.5** (355B / 32B MoE) | **Muon-based** large-batch hybrid | Massive batch pretrain + staged anneal | High-MFU large-batch scaling |
| **DeepSeek-V3** (671B / 37B MoE, 14.8T) | **AdamW** (`0.9, 0.95, wd=0.1`), BF16 `m,v` | **WSD**: `2k` warm → `2.2e-4` (`10T`) → cosine (`4.3T`) | Batch ramp `3,072→15,360` (`469B` tok) |
| **OLMo 2** (7B–32B dense) | **AdamW** (`0.9, 0.95, ε=1e-8, wd=0.1`) | WSD / staged annealing on curated mix | **QK-Norm**, Z-loss (`1e-5`), no emb `wd` |

Two major industry shifts define 2025–2026 recipes:
- **WSD won pretraining operations:** MiniCPM proved WSD theoretically; DeepSeek-V3, OLMo 2, and Qwen-class pipelines operationalized it so mid-training annealing and long-context extensions can fork cleanly off a single trunk.
- **Muon graduated from benchmark curiosity to frontier infrastructure:** Backed by Moonshot's Moonlight & Kimi K2, Z.ai's GLM-4.5, and Essential AI's large-batch scaling studies, MuonClip proved that 2D matrix preconditioning delivers **~1.5×–2× sample efficiency** without sacrificing trillion-scale stability.

---

## 5. Trade-Offs & Production Gotchas

Choose your optimizer based on whether you are **VRAM-bound**, **compute/token-bound**, or **risk-averse**:

| Optimizer | State Memory / Param | Compute Overhead | Best Production Fit |
| :--- | :---: | :---: | :--- |
| **AdamW (FP32 states)** | `8 B` (`m`, `v`) | Baseline (~0%) | Default safe baseline; full ZeRO/FSDP support |
| **8-bit AdamW** | `2 B` (quantized) | Low (~2–5%) | Drop-in 75% state VRAM cut for SFT / mid-scale |
| **Adafactor** | `~2 B` (factored `v`) | Low | Extreme VRAM crunch; touchier to tune from scratch |
| **SOAP** | `>16 B` (Kronecker) | High (eigendecomp) | Compute-bound runs; ~40% fewer steps, heavy RAM |
| **Muon / MuonClip** | `4 B` (`M` on 2D) | `<2%` (5× BF16 NS) | Frontier pretraining; **~1.5–2× efficiency**, 50% less 2D state |

**Five production gotchas that burn real GPU budgets:**

- **Applying weight decay to 1D norms, biases, or embeddings:** Decaying RMSNorm gains toward `0` fights activation scaling; decaying token embeddings over 10T+ tokens shrinks embedding norms and destabilizes early layers (OLMo 2 explicitly exempts embeddings). Always split parameter groups into `decay` (2D linear matrices) and `no_decay` (1D norms, biases, embeddings).
- **Leaving PyTorch's default `β2 = 0.999`:** PyTorch ships `AdamW(betas=(0.9, 0.999))`. On LLM pretraining, that 1,000-step variance window hides sudden spikes until they diverge and slows recovery afterward. Always set `β2 = 0.95` (or `0.98` for very large batches).
- **Running raw Muon past ~10B without logit control:** Muon's equalized spectral steps aggressively grow `W_Q` and `W_K` alignment. Without **QK-Clip** (for MLA) or **QK-Norm** (for GQA), expect sudden attention-logit explosions well before 1T tokens.
- **Distributed Muon breaks naive 1D sharding:** Standard ZeRO-1/FSDP slices parameters into flat 1D shards across data-parallel ranks, which works for element-wise AdamW but breaks Muon's 2D Newton-Schulz matmuls. Moonlight's distributed Muon solves this by reduce-scattering gradients, updating sharded `M_t`, then running a **`BF16` all-gather** of full 2D matrices per step—keeping communication within `≤ 1.25×` of ZeRO-1 AdamW.
- **Assuming μP transfers every knob blindly:** Width-based μTransfer nails peak `η_max` from a 100M proxy to a 100B model, but weight decay (`λ`), depth scaling, and global gradient-clip thresholds still drift slightly—always run a short 1B–7B validation canary before committing the full cluster.

---

## 6. 60-Second Cheat Sheet

- **AdamW memory math:** `BF16` weight (`2B`) + grad (`2B`) + `FP32` master (`4B`) + `FP32` `m, v` (`8B`) = **`16 bytes/param`** (`128 GB` for 8B; `1.12 TB` for 70B before activations). Optimizer states are 50% of static VRAM.
- **Battle-tested AdamW recipe:** `β1 = 0.9`, **`β2 = 0.95`** (fast spike recovery), `ε = 1e-8`, `wd = 0.1` on 2D matrices only (exempt norms, biases, embeddings), global grad clip `= 1.0`.
- **Muon / MuonClip breakthrough:** Orthogonalizes 2D hidden momentum matrices via **5 BF16 Newton-Schulz steps** (singular values `→ 1`), cutting 2D state memory by **~50%** and gaining **~1.5×–2× compute efficiency**. Keep AdamW on embeddings, LM head, norms, and biases. Pair with **QK-Clip (`τ = 100`)** at scale (proven on 1T Kimi K2 across 15.5T tokens with zero spikes).
- **WSD beats Cosine for frontier ops:** Linear warmup → flat plateau (`η_max`) → short 10–20% sharp cooldown. Lets you fork mid-training/annealed checkpoints at any token milestone without pre-committing total `T`.
- **Batch size & stability:** Ramp batch size early as `B_crit` rises; use **μP** to transfer `η_max` from a 100M proxy; pair **QK-Norm / QK-Clip + Z-loss (`1e-5`)** to stop logit explosions; when spikes hit, roll back and skip the poisoned batch.

---

**Previous:** [12. Pretraining Data, Mid-Training & Synthetic Flywheels](12-pretraining-data-midtraining-and-synthetic-data.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [14. Mixed Precision, FP8 & FP4 Numerics](14-mixed-precision-fp8-and-fp4-numerics.md)
