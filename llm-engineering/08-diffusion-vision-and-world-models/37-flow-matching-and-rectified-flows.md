[← LLM Engineering Index](../README.md) · Chapter 37 of 44 · Track: Diffusion, Vision & World Models

# 37. Flow Matching & Rectified Flows

> **Flow Matching replaces DDPM's winding mountain road with a straight highway: instead of pushing particles along curved trigonometric noise schedules and learning scores indirectly, you draw a straight line from noise to data and regress its constant velocity in 4 lines of PyTorch. That single geometric upgrade cut inference from 50+ braking steps to 4–20 Euler steps—and quietly replaced classic DDPM in virtually every 2025–2026 frontier image, video, audio, and robotics generator.**

---

## 1. The Engineering Problem

In [Chapter 36](36-diffusion-and-score-matching-intuition.md), we saw that diffusion models transport a Gaussian prior to the data manifold via a roundabout chain: define a forward SDE, derive a reverse SDE governed by the score `∇_x log p_t(x)`, train a denoiser via an ELBO surrogate, and finally integrate a deterministic **probability-flow ODE** at inference time.

That pipeline works, but its trajectory geometry burns serving GPU dollars. Classic DDPM uses variance-preserving trigonometric or cosine schedules (`x_t = √ᾱ_t · x_data + √(1 - ᾱ_t) · ε`), which bend every particle path into a **tight, high-curvature arc** through latent space.

When an ODE solver tries to take big steps along a tight curve, its tangent line overshoots the road and drifts off the data manifold—producing blurry textures and broken anatomy. To stay on-manifold, classic DDPM samplers must brake around `25–50+` tiny hairpin turns. Worse, with Classifier-Free Guidance (CFG), each step requires **two** forward passes (conditional + unconditional):

```text
  SERVING COST: CLASSIC DDPM vs. RECTIFIED FLOW (12B DiT @ 1024²)
  ==================================================================
  Classic DDPM + CFG      : 50 steps x 2 passes  = 100 NFE  (1.0x)
  Base Rectified Flow+CFG : 25 steps x 2 passes  =  50 NFE  (2.0x)
  Guidance-Distilled RF   : 20 steps x 1 pass    =  20 NFE  (5.0x)
  LADD / DMD2 Distilled   :  4 steps x 1 pass    =   4 NFE (25.0x)
```

Beyond inference latency, classic DDPM carries two chronic training headaches:
- **Schedule brittleness:** Tuning `β_t` tables, cumulative `ᾱ_t` products, SNR loss weights, and `ε` vs. `v` targets creates fragile coupling whenever you change latent VAE channels or image resolution.
- **Terminal-SNR leakage:** Standard linear/cosine schedules leave a tiny residual signal at the final step (`ᾱ_T > 0`), leaking mean image brightness into pure noise—the exact bug that prevented early Stable Diffusion checkpoints from rendering pure pitch-black or pure white scenes.

Ask the obvious systems question: **if inference ultimately just integrates a deterministic ODE `dx/dt = v_θ(x, t)`, why route through SDEs, scores, and curved schedules at all?** Why not connect pure noise to real data with a straight highway and train the velocity field `v_θ` directly?

| Pipeline Stage | Classic DDPM | Rectified Flow Matching |
| :--- | :--- | :--- |
| **Forward path** | Curved `√ᾱ_t · x + √(1-ᾱ_t) · ε` | Straight `(1 - t)·x_0 + t·x_1` |
| **Noise endpoint** | Residual signal (`ᾱ_T > 0`) | Exact `100%` pure noise |
| **Training target** | Noise `ε` or score + SNR weights | Constant velocity `x_1 - x_0` |
| **ODE curvature** | High (`25–50+` braking steps) | Near-zero (`4–20` big steps) |

---

## 2. The Mental Model in One Picture

Flow Matching swaps DDPM's curved mountain road for a linear highway—and **Reflow** untangles crossing segments so an ODE solver can hit `100 mph` in `1–4` Euler steps instead of braking around `50` hairpins.

```text
  DDPM PROBABILITY-FLOW ODE        RECTIFIED FLOW (BASE)
  (Curved mountain road)           (Straight highway)

  x_data ●                        x_1 (data) ●
        ╱__                                 ╱
       ╱   `---_  big Euler step           ╱  tangent == road:
      |         `x (drifts off!)          ╱   big steps stay
      |                                  ╱    right on target!
  x_T ●                           x_0 ● (noise)
  50 tiny braking steps            8-20 steps out of the box

  ==================================================================
  WHY BASE FLOWS STILL SLIGHTLY CURVE -> HOW REFLOW UNTANGLES THEM

  Random pairs (x_0, x_1) CROSS:   After Reflow (x_0, ODE(x_0)):
  x_0 ●───╲       ╱───● x_1        x_0 ●───────────────● x_1_hat
           ╲     ╱                     (no crossings -> zero bend!)
            ╲   ╱
             (X)  <- avg velocity
            ╱   ╲    bends here!
  x_0'●───╱       ╲───● x_1'       x_0'●───────────────● x_1_hat'
```

Because `t = 0` is `100%` Gaussian noise and `t = 1` is `100%` real data, terminal-SNR bugs vanish by construction—and straight lines give numerical ODE solvers the easiest possible trajectory to integrate.

---

## 3. How It Actually Works

### 3.1 Conditional Flow Matching & Rectified Flow (The 4-Line Objective)

A **Continuous Normalizing Flow (CNF)** transports particles from noise `p_0 = N(0, I)` to data `p_1 = p_data` via an ODE `dx/dt = v_θ(x, t)`. Probability mass stays conserved whenever `(p_t, v)` satisfies the continuity equation `∂p_t/∂t = -∇ · (p_t · v)`. Early Neural ODEs stalled at scale because maximum-likelihood training required simulating the full ODE inside every gradient step.

**Lipman et al. (Flow Matching)** eliminated ODE simulation completely. If we already knew a target marginal velocity `u(x, t)` that generates `p_t`, we could just regress `v_θ(x, t)` onto `u(x, t)` with plain MSE.

The catch mirrors Chapter 36's score-matching wall: the marginal velocity `u(x, t)` averages over the entire dataset and has no closed form. **Conditional Flow Matching (CFM)** constructs `p_t` as a mixture of simple per-example paths `p_t(x | x_1)` with known conditional velocity `u(x, t | x_1)`—and proves the tractable conditional loss has the **exact same gradient** as the intractable marginal loss:

```text
  ∇_θ E[ ||v_θ(x, t) - u(x, t)||² ]       (Intractable marginal FM)
                ==
  ∇_θ E[ ||v_θ(x, t) - u(x, t|x_1)||² ]   (Tractable per-pair CFM)
```

**Why the gradient miracle works:** Expand `‖v - u‖² = ‖v‖² - 2⟨v, u⟩ + ‖u‖²`. The `‖u‖²` term does not depend on `θ` and drops out of the gradient. The `‖v‖²` term is identical under both objectives because sampling `x_1 ~ p_data` then `x ~ p_t(· | x_1)` *is* sampling `x ~ p_t`. Substituting the posterior-average identity for `u(x, t)` turns the cross-term `-2⟨v, u⟩` into the exact conditional expectation. **CFM is to Flow Matching what Denoising Score Matching is to Score Matching.**

**Rectified Flow (Liu et al.)** chooses the cleanest possible conditional path: **a straight line** connecting a noise draw `x_0 ~ N(0, I)` and a real sample `x_1 ~ p_data`:

```text
  Linear path       : x_t = (1 - t) · x_0 + t · x_1     t ∈ [0, 1]
  Constant velocity : u_t = d(x_t)/dt = x_1 - x_0
  Training loss     : L(θ) = E[ ||v_θ(x_t, t) - (x_1 - x_0)||² ]
```

Look at that target `u_t = x_1 - x_0`: it is **completely constant** across every timestep `t` along the segment. There are zero `β_t` tables, zero `ᾱ_t` cumulative products, and zero posterior-variance formulas. Both training and Euler inference collapse into **4 lines of PyTorch**:

```python
# === TRAINING STEP (4 lines) ===
x0 = torch.randn_like(x1)                   # 1. Pure noise (t=0)
t  = sample_t(x1.shape[0], x1.device)       # 2. Logit-normal+shift
xt = (1.0 - t) * x0 + t * x1                # 3. Straight blend
loss = ((v_model(xt, t) - (x1 - x0)) ** 2).mean()  # 4. Velocity MSE

# === INFERENCE: N-STEP EULER ODE (4 lines) ===
x, dt = torch.randn(shape), 1.0 / steps     # Start at pure noise
for k in range(steps):                      # Walk t: 0 -> 1
    t = torch.full((B,), k * dt)            # Current timestep
    x = x + dt * v_model(x, t)              # Step along velocity
```

Note the unification with [Chapter 36](36-diffusion-and-score-matching-intuition.md): given `(x_t, t)`, noise `x_0`, clean data `x_1`, score `∇ log p_t`, and velocity `v = x_1 - x_0` are **exact algebraic reparameterizations** of one another. Because `x_t = (1 - t)·x_0 + t·x_1` and `v_hat ≈ x_1 - x_0`, any intermediate step immediately exposes the model's implied clean image and noise estimates:

```text
  ONE-LINE RECOVERIES AT ANY TIMESTEP t (INPAINTING / PREVIEWS)
  ==================================================================
  Implied clean data : x_1_hat = x_t + (1 - t) · v_θ(x_t, t)
  Implied pure noise : x_0_hat = x_t - t · v_θ(x_t, t)
```

That closed-form `x_1_hat` projection is what powers live UI step previews, latent inpainting masks, and `SDEdit`-style image-to-image editing in flow-matching pipelines—with zero extra forward passes.

**Worked 1-D Numeric Micro-Example:** Take a single scalar pair—noise `x_0 = -1.0` and real data `x_1 = 3.0`. Every point along the segment is `x_t = (1 - t)(-1.0) + t(3.0) = -1.0 + 4.0·t`, and the true velocity is constant `u_t = 3.0 - (-1.0) = 4.0`:

```text
  WORKED RECTIFIED FLOW MICRO-EXAMPLE (x_0 = -1.0, x_1 = 3.0)
  ==================================================================
  t      x_t = -1 + 4t    Target u = x_1 - x_0   Note
  0.00   -1.00            4.00                   100% pure noise
  0.25    0.00            4.00                   quarter-way
  0.50    1.00            4.00                   structural midpoint
  1.00    3.00            4.00                   100% clean data

  Training step at t = 0.50 (x_t = 1.00):
    Suppose current model predicts v_θ(1.00, 0.50) = 3.10.
    Loss = (3.10 - 4.00)² = 0.81 -> grad pushes v_θ up toward 4.00.

  Inference (Euler ODE: x <- x + Δt · v_θ), converged v_θ = 4.0:
    1-step (Δt = 1.0): x = -1.0 + 1.0 * 4.0 = 3.00  (EXACT in 1 NFE)
    2-step (Δt = 0.5): x = -1.0 + 0.5 * 4.0 = 1.00
                       x =  1.0 + 0.5 * 4.0 = 3.00  (EXACT!)
```

When velocity is constant along a straight segment, **Euler integration has zero discretization error—even at `N = 1` step.**

### 3.2 Why Learned Flows Still Curve & How Reflow Fixes It

If every training segment is ruler-straight, why do base checkpoints like `FLUX.1 [dev]` or `SD 3.5 Large` still need `20–28` steps instead of `1`?

Because during training we pair `x_0` and `x_1` **independently at random**. In high-dimensional latent space, millions of straight segments from different `(x_0, x_1)` pairs **intersect at shared mid-flight points `(x, t)`**. Under MSE loss, the network's Bayes-optimal prediction at any intersection is the **posterior-weighted average** of all crossing velocities.

Averaging conflicting arrows forces particles to veer smoothly around intersections instead of crossing—introducing gentle curvature near `t ≈ 0.5`.

**Reflow (Iterative Rectification)** untangles those intersections in three steps:
1. Train base velocity model `v_1` on independent random pairs `(x_0, x_1)`.
2. Freeze `v_1`, draw fresh noise `x_0`, and integrate the ODE to create deterministic **coupled pairs** `(x_0, x_1_hat = ODE(x_0))`. Because trajectories of a smooth ODE **cannot cross** (Picard–Lindelöf uniqueness), the new pairing is automatically untangled!
3. Retrain `v_2` using the exact same 4-line loss on the coupled `(x_0, x_1_hat)` dataset.

Each reflow iteration provably reduces transport cost and straightens the vector field further—collapsing Euler step counts from `~25` down to **`1–4` steps**.

**Can you reduce crossings during Stage-1 training?** Yes—**Minibatch Optimal Transport (OT-CFM)** runs a lightweight Sinkhorn or Hungarian assignment inside each training batch to pair every `x_0` with its closest `x_1` before computing the loss. OT-CFM straightens trajectories noticeably in low-to-medium dimensions (like audio and robotics), though in high-dimensional `1024²` image space a minibatch of `64–256` samples only approximates true optimal transport—so frontier visual labs still rely on distillation or Reflow to hit `1–4` steps.

### 3.3 The Two Training Tricks That Made Flow Matching Win (SD3 / FLUX)

Vanilla uniform `t ~ U[0, 1]` underperforms tuned diffusion baselines at scale. **Esser et al. (Stable Diffusion 3)** ablated schedules head-to-head and surfaced two tricks that are now universal across FLUX, SD 3.5, Qwen-Image, and Wan:

- **Logit-Normal Timestep Sampling:** Don't waste FLOPs uniformly across `[0, 1]`! Near `t ≈ 0` (pure noise), the optimal prediction is nearly the dataset mean; near `t ≈ 1` (almost clean), high-frequency cleanup is trivial. The hardest semantic and structural decisions occur mid-flight (`t ≈ 0.5`). Sampling `z ~ N(m, s²)` and setting `t = sigmoid(z)` focuses training compute squarely on that ambiguous decision zone:

```text
  LOGIT-NORMAL vs. UNIFORM TIMESTEP WEIGHTING
  ==================================================================
  Density  Uniform:  ────────────────────────────  (wastes edges!)
           Logit-N:        ___---""""---___        (focuses mid!)
                     0.0          0.5          1.0   t
                   (noise)   (hard layout)   (clean)
```

- **Resolution-Dependent Timestep Shifting:** A `1024×1024` image has `4×` more redundant pixels than `512×512` (`16×` more than `256×256`). At the exact same `t`, Gaussian noise averages out across `4×` more spatially correlated latents—leaving **far more global signal intact**! Without shifting, high-res training starves global composition steps and produces blurry or structurally broken `1024px–2048px` renders.

To match effective SNR across resolutions, you warp the timestep schedule toward **noisier** `t` as latent token count grows:

```text
  RESOLUTION TIMESTEP SHIFT (equalizing effective SNR)
  ==================================================================
  In t=0 noise, t=1 data convention:
    t_shift = t / (t + s · (1 - t))       (s=1 @ 256², ~3 @ 1024²)
    Check t=0.5, s=3  ->  t_shift = 0.25  (noise weight = 0.75!)

  In SD3 / FLUX convention (σ = 1 - t; σ=1 noise, σ=0 data):
    σ_shift = (s · σ) / (1 + (s - 1) · σ)
    Check σ=0.5, s=3  ->  σ_shift = 0.75  (exact same noise level!)
```

| Resolution | Latent Grid (`8×` VAE) | Typical Shift `s` | Midpoint Noise `σ_shift` |
| :--- | :--- | :---: | :---: |
| `256 × 256` | `32 × 32` (`1K` px) | `1.0` | `0.50` |
| `512 × 512` | `64 × 64` (`4K` px) | `1.5–2.0` | `0.60–0.67` |
| `1024 × 1024` | `128 × 128` (`16K` px) | `3.0` | `0.75` |
| `2048 × 2048` | `256 × 256` (`64K` px) | `4.0–6.0` | `0.80–0.86` |

FLUX.1, FLUX.2, and Qwen-Image compute `s` (via log-shift `mu`) dynamically from the image patch sequence length, ensuring `512px`, `1024px`, and `4MP` renders all allocate equal solver budget to coarse layout before sharpening details.

### 3.4 Step Distillation for Real-Time Generation (1–4 Steps)

Straight paths bring base inference down to `15–28` steps, but interactive apps demand **`1–4` steps (NFE)** without `2×` CFG overhead. Four distillation paradigms dominate 2025–2026:

1. **Guidance Distillation (`2×` Instant Speedup):** Standard CFG runs the model **twice per step** (conditional + unconditional) and extrapolates. Guidance distillation injects a scalar `guidance_scale` embedding `w` into the student and trains it to match the teacher's CFG-combined velocity in a **single forward pass**—halving inference FLOPs (`FLUX.1 [dev]`).
2. **Latent Adversarial Diffusion Distillation (LADD / ADD):** Powers **`FLUX.1 [schnell]`** and **`SD 3.5 Large Turbo`**. Pairs flow distillation with an adversarial discriminator running directly on frozen latent features (skipping costly pixel-space VAE decodes), delivering crisp `1–4` step photorealism.
3. **Distribution Matching Distillation (DMD / DMD2):** Trains a `1–4` step generator by minimizing KL divergence between fake generated outputs and real data via dual score/velocity critics (frozen teacher + online fake critic). **DMD2** drops the expensive regression-pair dataset and adds a GAN loss—powering fast `4-step` video LoRAs for Wan 2.1/2.2 and CausVid.
4. **sCM & MeanFlow (Native 1-Step Without Multi-Stage Distillation):**
   - **sCM (Continuous-Time Consistency Models, Lu & Song):** Stabilizes continuous-time consistency training (via TrigFlow parameterization and tangent warmup) so any point along an ODE path maps straight to clean data in `1–2` steps.
   - **MeanFlow (Geng, Kolter, He et al., 2025):** Replaces *instantaneous* velocity `v(x_t, t)` with **average velocity `u_bar(x_t, r, t)`** over an entire interval `[r, t]`. Using an exact differential identity evaluated via Jacobian-vector products (JVPs), MeanFlow trains **from scratch** (zero teacher, zero reflow) and achieves `FID ≈ 3.43` on ImageNet-256 in **1-NFE**:

```text
  MEANFLOW ONE-STEP JUMP (NO TEACHER, NO MULTI-STAGE REFLOW)
  ==================================================================
  Standard Flow : integrate instantaneous v(x_t, t) over 20 steps
  MeanFlow      : learn average velocity u_bar(x_t, r, t) via JVP
  1-Step Sample : x_1 = x_0 + u_bar(x_0, 0, 1)   (1 single NFE!)
```

| Method | Teacher Needed? | Target NFE | 2025–2026 Adoption |
| :--- | :---: | :---: | :--- |
| **Guidance Distill** | Yes (base CFG) | `15–28` (`1×`) | `FLUX.1 [dev]` |
| **LADD / ADD** | Yes + Latent GAN | `1–4` | `FLUX.1 [schnell]`, `SD 3.5 Turbo` |
| **DMD2** | Yes + Critic | `1–4` | `Wan 2.1/2.2` fast video LoRAs |
| **sCM / MeanFlow** | Optional / **No** | `1–2` | Frontier native 1-step research |

---

## 4. What Ships in Production (2025–2026)

By 2025–2026, classic DDPM is legacy infrastructure. Virtually every frontier visual generator—closed and open-weights alike—pairs a **Rectified Flow / Flow Matching** objective with a latent DiT or MMDiT backbone (covered in [Chapter 38](38-vision-architectures-vae-clip-dit-and-guidance.md)):

| Model (2025–2026) | Lab / Scale | Flow Recipe | Default NFE |
| :--- | :--- | :--- | :--- |
| **FLUX.1 / FLUX.2** | BFL (`12B` / `32B`) | RF + dyn shift; G-Distill / LADD | `20–28` (`1–4` schnell) |
| **SD 3.5** | Stability (`2.5B` / `8.1B`) | RF + Logit-Normal `t` + ADD Turbo | `28–40` (`4` Turbo) |
| **Qwen-Image** | Alibaba (`20B` MMDiT) | Flow Matching + dyn shift + Qwen-VL | `20–50` (`4–8` dist.) |
| **Wan 2.1 / 2.2** | Alibaba (`14B` / MoE `A14B`) | RF 3D DiT; v2.2 timestep-routed MoE | `25–50` (`4–8` DMD) |
| **HunyuanVideo** | Tencent (`~13B`) | Flow Matching dual→single DiT | `30–50` |
| **Veo / Movie Gen** | DeepMind / Meta (`30B`) | Latent spacetime Flow Matching DiT | Proprietary |

Watch two architectural trends shaping 2025–2026 deployments:
- **Timestep-Routed MoE (`Wan 2.2`):** Because early high-noise flow steps synthesize coarse motion and layout while late low-noise steps paint fine surface texture, Wan 2.2 routes **separate MoE experts by timestep** (a high-noise expert and a low-noise expert)—doubling total model capacity at identical per-step active FLOPs.
- **VLM-Coupled Rectified Flow (`FLUX.2`, `Qwen-Image`):** Replacing legacy CLIP/T5 encoders with frozen Vision-Language Models (Mistral-derived VLMs in `FLUX.2 [dev]` `32B`; Qwen-VL in `Qwen-Image` `20B`) unlocks crisp dense multilingual typography, up to `4MP` renders, and multi-reference image editing inside one unified flow-matching checkpoint.

**Flow Matching Escapes Vision (Robotics & Speech):**
The straight-line velocity objective works on **any** continuous high-dimensional signal where naive MSE regression fails on multi-modal targets:
- **Robotics VLAs (`π₀` & `π₀.₅`, Physical Intelligence):** When a robot arm can reach around an obstacle either left or right, naive MSE regression averages the two paths and crashes straight into the obstacle—while 256-bin discrete action tokens are jittery and slow. `π₀` bolts a continuous **flow-matching action expert** onto a PaliGemma VLM backbone, integrating `~10` fast Euler steps to generate smooth **50 Hz action chunks** (50 future continuous joint commands at once) for dexterous manipulation.
- **Zero-Shot Speech (`F5-TTS`, Meta `Voicebox`):** Trains flow matching directly over continuous mel-spectrogram frames inside a DiT, replacing brittle phoneme-duration predictors and slow autoregressive audio codecs with fast, parallel voice synthesis.

---

## 5. Trade-Offs & Production Gotchas

| Dimension | Classic DDPM | Base Rectified Flow | Distilled / 1–4 Step Flow |
| :--- | :--- | :--- | :--- |
| **Typical NFE** | `25–100` steps | `15–28` steps | `1–4` steps |
| **CFG Cost** | `2×` passes/step | `2×` (or `1×` if G-dist.) | `1×` pass/step |
| **Seed Diversity** | High | High | Lower (mode narrowing) |
| **Fine-Tuning / LoRA** | Mature | Excellent | Fragile (distill drift) |

Five production traps that repeatedly bite teams migrating from DDPM to Flow Matching:

- **The Sign & Endpoint Convention Trap (`t=0` vs. `t=1`):** Academic papers (Lipman et al., Liu et al.) put **noise at `t = 0`** and **data at `t = 1`**, whereas production stacks (`SD3`, `FLUX`, Hugging Face `FlowMatchEulerDiscreteScheduler`) flip it to **noise at `σ = 1`** and **data at `σ = 0`**. Copy-pasting a velocity sign or shift formula across conventions either explodes renders into static or shifts high-res images toward *cleaner* steps instead of noisier ones:

```text
  CONVENTION CHEAT TABLE (CHECK THIS BEFORE WRITING CUSTOM LOOPS)
  ==================================================================
  Field             Academic (Lipman/Liu)    Prod (SD3/FLUX/HF)
  Pure noise        t = 0                    σ = 1
  Clean data        t = 1                    σ = 0
  Blend x_t         (1 - t)·x_0 + t·x_1      σ·ε + (1 - σ)·x_data
  Target velocity   u = x_1 - x_0            u = ε - x_data
  Inference update  x += +dt · v  (0 -> 1)   x += -dσ · v  (1 -> 0)
```
- **Forgetting Resolution Timestep Shift at `1024px–2048px` (or Long Video):** Leaving `s = 1.0` when scaling up to `1024²`, `4MP`, or long video sequences starves high-noise layout steps. Symptoms: plastic textures, flat lighting, and warped global composition. Always tie dynamic `mu` / `shift` scaling to latent token count.
- **Guidance-Distilled Models Silently Ignoring Negative Prompts:** Models like `FLUX.1 [dev]` bake CFG into weights via a scalar `guidance_scale` input (single forward pass, no unconditional branch). Passing a `negative_prompt` is a silent no-op unless your serving stack explicitly re-enables `2×` CFG (`true_cfg_scale > 1.0`), doubling GPU cost.
- **Diversity Collapse & LoRA Drift in Aggressive 1–4 Step Distillation:** LADD/ADD/DMD checkpoints trade distribution coverage for sharp single-shot aesthetics—producing repetitive faces and lighting across seeds. Always train custom LoRAs on the **undistilled base model** (or de-distilled weights), then merge or stack step-distillation LoRAs at serving time.
- **Dropping Stochastic DDPM Samplers onto Straight ODEs:** Injecting unnecessary SDE noise into a straight-line flow fights its geometry and adds flicker. Default to deterministic **Euler** (with dynamic timestep shift) at `4–28` steps, reserving **Heun** or **UniPC** only when squeezing extra detail out of `10–20` step base models.

---

## 6. 60-Second Cheat Sheet

- **Core upgrade:** DDPM learns curved score/SDE trajectories (`25–50+` steps); **Flow Matching** trains the probability-flow ODE velocity `v_θ(x_t, t)` directly with plain MSE.
- **Rectified Flow math:** Straight path `x_t = (1 - t)·x_0 + t·x_1`, constant target velocity `u_t = x_1 - x_0`, loss `‖v_θ(x_t, t) - (x_1 - x_0)‖²`. Zero `β_t` schedules, zero terminal-SNR bugs.
- **CFM theorem:** Regressing on per-pair conditional velocities yields the **exact same gradient** as the intractable marginal velocity objective (`∇ L_CFM == ∇ L_FM`).
- **Reflow:** Random pairs `(x_0, x_1)` cross, bending the averaged field. Re-pairing `(x_0, ODE(x_0))` eliminates crossings so paths straighten for `1–4` step Euler sampling.
- **Two non-negotiable training tricks:** **Logit-Normal `t` sampling** (focus compute near `t ≈ 0.5`) and **Resolution Timestep Shifting** (spend more budget at high noise as pixel/token count scales).
- **2025–2026 fast generation stack:** **Guidance Distillation** (`2×` faster, no CFG branch), **LADD/ADD** (`FLUX.1 [schnell]`, `SD 3.5 Turbo`), **DMD2** (`4-step` video LoRAs), and **sCM / MeanFlow** (native `1-NFE` without a teacher).
- **Universal continuous generator:** Powers `FLUX.1/2`, `SD 3.5`, `Qwen-Image`, `Wan 2.1/2.2`, `HunyuanVideo`, `π₀` robotics action chunks, and `F5-TTS` speech.

---

**Previous:** [36. Diffusion & Score Matching Intuition](36-diffusion-and-score-matching-intuition.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [38. Vision Backbones: VAE, CLIP/SigLIP, DiT & MMDiT](38-vision-architectures-vae-clip-dit-and-guidance.md)
