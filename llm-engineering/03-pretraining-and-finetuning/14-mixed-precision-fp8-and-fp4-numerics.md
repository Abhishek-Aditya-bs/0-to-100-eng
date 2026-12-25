[← LLM Engineering Index](../README.md) · Chapter 14 of 44 · Track: Pretraining & Fine-Tuning

# 14. Mixed Precision, FP8 & FP4 Numerics

> **Treat floating-point formats as bandwidth-vs.-dynamic-range compression codecs baked directly into Tensor Core silicon: every halving of bit width doubles raw compute and halves memory traffic, provided you preserve dynamic range with block scaling and keep accumulation lossless in FP32.**

---

## 1. The Engineering Problem

In Chapter 13, we tuned optimizers (`AdamW`, `Muon`), learning-rate schedules, and gradient clipping to keep loss descending smoothly across trillions of tokens. Every weight, activation, and gradient flowing through that loop has to live in concrete IEEE bit patterns inside GPU HBM and SRAM.

Training in standard **32-bit float (`FP32`)** leaves an order of magnitude of hardware on the table. On an NVIDIA H100 SXM, scalar `FP32` CUDA cores top out around **67 TFLOPS**; switching the exact same matrix multiply to `BF16` Tensor Cores hits **989 TFLOPS** (~15×), and `FP8` hits **1,979 TFLOPS** (~30×). On Blackwell **B200**, native `FP4` climbs all the way to **9,000 dense TFLOPS**.

Worse still, modern LLM training is routinely bottlenecked by **HBM memory bandwidth and capacity**, not just arithmetic. Each step down—`32 → 16 → 8 → 4` bits—cuts tensor footprint and memory bus traffic in half, letting you fit larger batches, longer contexts, or fewer pipeline stages per rack.

The catch is pure numerical physics. Shrink a float's bit budget naively and training collapses in three distinct ways:
- **Underflow:** Tiny late-training gradients (`1e-7`) flush silently to exact `0.0`.
- **Overflow:** A single spiky activation or attention logit exceeds the format ceiling, producing `Inf`/`NaN` that poisons optimizer states.
- **Swamping:** Adding a small weight update (`1e-4`) to a `1.0` weight rounds straight back to `1.0`, halting learning even though gradients look healthy.

Modern mixed-precision engineering (from `BF16` to DeepSeek-V3 `FP8` and Blackwell `NVFP4`) is the art of running **99% of GEMM FLOPs** in aggressive 16-, 8-, or 4-bit codecs while fencing off those three failure modes.

---

## 2. The Mental Model in One Picture

Every float splits a fixed bit budget across **Sign (`S`)**, **Exponent (`E` = dynamic range)**, and **Mantissa (`M` = precision)**. Below 8 bits, individual floats have almost no range left, so modern silicon attaches a shared **micro-block scale header** to every 16 or 32 values:

```text
  FORMAT BIT BUDGETS (aligned on Exponent = dynamic range)
  ========================================================
          S  Exponent (Range)  Mantissa (Precision)     Bits
  FP32   [s][eeeeeeee]         [mmmmmmmmmmmmmmmmmmmmmmm]  32
  TF32   [s][eeeeeeee]         [mmmmmmmmmm]           19/32*
  BF16   [s][eeeeeeee]         [mmmmmmm]                  16
  FP16   [s][eeeee]            [mmmmmmmmmm]               16
  FP8-E4 [s][eeee]             [mmm]                       8
  FP8-E5 [s][eeeee]            [mm]                        8
  FP4    [s][ee]               [m]  (only 16 values!)      4
  *TF32 stores 32 bits in HBM, rounds mantissa to 10 in TC.

  BLACKWELL MICRO-BLOCK SCALING FOR FP4 (E2M1)
  ========================================================
  OCP MXFP4 (4.25 bits/val): 32 E2M1 vals + 1x E8M0 (2^k)
  [E8M0 scale] x [v0][v1][v2] ... [v31]

  NVIDIA NVFP4 (4.50 bits/val): 16 E2M1 vals + E4M3 + FP32
  [FP32 tensor] x [E4M3 block] x [v0][v1] ... [v15]
```

If you build storage or network systems, every numeric primitive maps cleanly onto a familiar lossy-codec abstraction:

| Numeric Primitive | Compression Codec Equivalent |
| :--- | :--- |
| **Exponent bits (`E`)** | Dynamic-range window (min/max amplitude) |
| **Mantissa bits (`M`)** | Quantization grid spacing inside each octave |
| **Block scale (`E8M0`/`E4M3`)** | Per-chunk normalization header (gain control) |
| **FP32 accumulator & master** | Lossless scratchpad preventing drift over time |

Deep learning exhibits an asymmetric sensitivity: **dynamic range beats precision.** Rounding a weight by `0.5%` acts like harmless minibatch noise; flushing a gradient to `0` or `Inf` kills the run.

---

## 3. How It Actually Works

### 3.1 IEEE Floating-Point Bit Anatomy

A normal binary float encodes scientific notation in base 2:

```text
  value = (-1)^S × (1 + mantissa / 2^M) × 2^(E - bias)
```

Notice two structural properties that govern all LLM numerics:
- **Exponent sets the walls:** The smallest and largest `E` determine where underflow and overflow occur. Below the smallest normal exponent, floats degrade into *subnormals* (dropping the implicit leading `1`) before collapsing to hard zero.
- **Spacing is relative, not uniform:** Every power-of-two interval `[2^k, 2^(k+1))` (a *binade*) holds exactly `2^M` representable values. The gap between adjacent numbers—one **ULP** (unit in the last place)—is roughly `2^(-M)` times the number's magnitude, doubling every time the exponent ticks up:

```text
  FLOATING-POINT BINADES (toy 2-bit mantissa = 4 ticks/octave)
  ============================================================
    dense near 0            sparse far from 0 (gap doubles!)
     xxxx x x x x   x   x   x   x       x       x       x
  ---+----+-------+---------------+--------------------------->
    0.5   1       2               4                       8
```

Walking down the format ladder reveals why each format exists:

- **`FP32` (`1-8-23`):** Range `±3.40e38`, min normal `1.18e-38`, relative step `~1.2e-7`. Gold standard for accumulation and master weights, terrible for bulk GEMM bandwidth.
- **`TF32` (`1-8-10` inside 32-bit storage):** Ampere+'s one-line free lunch (`torch.set_float32_matmul_precision('high')`). Keeps FP32 storage and FP32 range, but trims mantissa to 10 bits inside Tensor Cores for ~7× speed over scalar FP32—with zero memory savings.
- **`FP16` (`1-5-10`):** High precision (`~0.1%` step), fatally cramped range: **underflows below `6.1e-5`** (subnormal floor `~6e-8`) and **overflows above `65,504`**. Training in `FP16` forced every framework to maintain a stateful **Dynamic Loss Scaling** feedback loop:

```text
  FP16 DYNAMIC LOSS SCALING LOOP (deleted by BF16!)
  ============================================================
  FP16 forward -> loss L -> scale L' = S * L (start S = 65536)
       |
       v
  FP16 backward -> grads arrive as S * g (above 6.1e-5 floor)
       |
       +--> Inf/NaN in any grad? -> SKIP step, S <- S / 2
       |
       v (clean)
  FP32 unscale: g = (S * g) / S -> clip -> FP32 optimizer step
  (after 2,000 consecutive clean steps -> grow S <- S * 2)
```

- **`BF16` (`1-8-7`):** Truncates `FP32`'s bottom 16 mantissa bits while keeping its **exact 8-bit exponent** (`±3.39e38` range, `~0.78%` step). Gradients never underflow, logits never overflow, and the entire dynamic loss-scaling state machine evaporates. `BF16` became the default training baseline the day A100 shipped.
- **`FP8` (`E4M3` & `E5M2`):** Eight bits cannot afford both wide range and fine steps, so IEEE/OCP split FP8 into two siblings:
  - **`E4M3` (`1-4-3`):** Range `±448` (sacrifices `Inf` encodings to buy extra max range, keeping only `NaN`). Better precision (`~12.5%` step); used for forward weights/activations—and in DeepSeek-V3, gradients too.
  - **`E5M2` (`1-5-2`):** Range `±57,344` (same 5-bit exponent as `FP16`), coarser `25%` step. Used for backward gradients in classic per-tensor FP8 recipes where gradient spikes need headroom.
- **`FP4` (`E2M1`, `1-2-1`):** Literally **16 representable values total**: `±{0, 0.5, 1, 1.5, 2, 3, 4, 6}`. If a block contains a single `6.0` alongside a `0.02`, the `0.02` collapses straight to `0.0`—making `E2M1` completely unusable per-tensor without tight micro-block scaling.

---

### 3.2 Mixed-Precision Training & Why Swamping Kills Low-Bit Updates

You **never** store master weights or accumulate dot products in low precision. The culprit is **swamping** (absorption): adding a small update `Δw` to a weight `w` yields `w` unchanged whenever `|Δw| < ULP(w) / 2`.

Watch what happens during routine late-stage training when `w = 1.0`, `lr = 1e-4`, and gradient `g = 1.0` (`Δw = -0.0001`):

```text
  BF16 SWAMPING TRACE: w = 1.0, update = -0.0001
  ======================================================
  BF16 ULP at 1.0 = 2^(-7) = 0.0078125  (half-ULP ~0.0039)

    w  =  1.0000000                   × 2^0   (7 mant bits)
   -Δw = -0.0000000 000000110100...   × 2^0   (shifted >>14)
          |_______| |_____________|
          kept bits  truncated before add!
  ------------------------------------------------------
    Result in BF16 = 1.0000000 × 2^0 = EXACTLY 1.0!
    (Even in FP16, half-ULP ~0.00049 > 0.0001 -> 1.0!)
```

Every single bit of `-0.0001` falls off the right edge of BF16's 7-bit mantissa. In `FP32`, `ULP(1.0) ≈ 1.19e-7`, so `0.9999` lands cleanly and accumulates across thousands of steps until the cast `BF16` working copy finally crosses a binade boundary.

That single failure mode dictates the **universal mixed-precision training loop**—unchanged whether your GEMMs run in `BF16`, `FP8`, or `FP4`:

```text
  [FP32 Master Weights] --cast--> [Low-Bit Working Weights]
           ^                                  |
           |                           Forward + Backward
    FP32 Optimizer Step                GEMMs on Tensor Cores
    (AdamW / Muon updates              (Low-bit inputs ->
     FP32 master, no swamping)          FP32 Accumulation!)
           |                                  |
           +-------- FP32 Gradients <---------+
```

Two engineering invariants hold across every frontier recipe:
1. **FP32 Tensor Core Accumulation:** Dot products sum thousands of products (`K = 4,096–16,384`). Tensor Cores multiply in low precision (`BF16`/`FP8`/`FP4`) and accumulate running sums in `FP32` registers so partial sums don't swamp.
2. **FP32 Master Weights (or Stochastic Rounding):** Why does mixed-precision training *not* magically halve total model-state VRAM? Count the bytes per parameter:

| Model-State Buffer | Typical Format | Bytes / Param |
| :--- | :--- | :---: |
| **FP32 Master Weights** | `FP32` | `4` |
| **Working Weights** | `BF16` / `FP8` | `2` (or `1`) |
| **AdamW Moments (`m`, `v`)** | `FP32` (or `BF16`) | `8` (or `4`) |
| **Gradients** | `BF16` / `FP32` | `2–4` |
| **Total Model State** | Mixed | **`16–18`** (baseline) |

The immediate VRAM win of mixed precision is **activation memory** (which scales with `batch × seq_len × layers` and dominates at long contexts), while ZeRO/FSDP shards the 16–18 bytes/param model state across GPUs (Chapter 17). Memory-starved runs can occasionally drop `FP32` master weights *only* by applying **stochastic rounding** during weight updates so small nudges survive in expectation.

---

### 3.3 The FP8 Revolution: DeepSeek-V3 Fine-Grained Blockwise Scaling

Early Hopper `FP8` training (Transformer Engine's **per-tensor delayed scaling**) assigned one scale factor per tensor, updated from a rolling history of prior steps' max absolute values (`amax`). On frontier LLMs, it broke repeatedly: persistent **activation outliers**—isolated channels `50×–100×` larger than typical values—stretched the entire tensor's scale, squashing 99% of normal activations into zero or two quantization buckets.

**DeepSeek-V3** (671B MoE, trained on 14.8T tokens) solved native FP8 training with **under `0.25%` relative loss error** versus a `BF16` baseline using three surgical changes:

```text
  DEEPSEEK-V3 FINE-GRAINED FP8 SCALING + FP32 PROMOTION
  ======================================================
  Activations / Grads:  1 x 128 tile  -> 1 FP32 scale
  Weights:            128 x 128 block -> 1 FP32 scale
  Format:             E4M3 EVERYWHERE (even backward!)

  Hopper WGMMA inner loop (K = 4096+):
  [WGMMA FP8 TC (~14b acc)] --every N_C=128--> [CUDA FP32]
                            (promote + apply tile scales)
```

1. **Online Fine-Grained Tile/Block Scaling:** Instead of delayed per-tensor histories, DeepSeek computes exact scales *online* as tensors are produced: **`1×128` tiles** for activations and gradients (per token, per 128 channels) and **`128×128` blocks** for weights. An outlier only stretches its tiny 128-element neighborhood, creating enough headroom to run **`E4M3` everywhere**—capturing the extra mantissa bit even on backward gradients instead of falling back to `E5M2`.
2. **Periodic FP32 Promotion (Fixing Hopper's WGMMA Bug):** DeepSeek's kernel engineers discovered that Hopper's FP8 `WGMMA` Tensor Core instructions internally accumulate at only **~14 bits of mantissa precision**, not full 23-bit `FP32`. Over large inner dimensions (`K ≥ 4,096`), truncation error reached up to **~2% max relative error**. Their fix: every `N_C = 128` inner elements (4 MMA instructions), copy partial sums out of Tensor Core accumulators into **CUDA-core `FP32` registers**, apply the block dequantization scales, and accumulate in true `FP32`.
3. **Selective High-Precision Ops:** Embeddings, the LM head, MoE gating/router, normalization layers, attention operators/softmax, and master weights stay in **BF16/FP32** (while `AdamW` moments were compressed to `BF16` to cut cluster RAM).

Compare the full tensor-by-tensor precision blueprint of standard `BF16` vs. DeepSeek-V3's production `FP8` stack:

| Tensor / Operation | `BF16` Default | DeepSeek-V3 `FP8` |
| :--- | :--- | :--- |
| **Linear weights** | `BF16` | `E4M3` (`128×128` block) |
| **Activations & grads** | `BF16` | `E4M3` (`1×128` tile) |
| **GEMM accumulation** | `FP32` (TC) | `FP32` (promote / 128) |
| **Master weights** | `FP32` | `FP32` |
| **AdamW moments (`m`,`v`)** | `FP32` | `BF16` (saves 4 B/param) |
| **Embed/Head/Norm/Router** | `BF16`/`FP32` | `BF16`/`FP32` |

Notice the unbreakable invariant across both columns: **master weights and final dot-product accumulation never leave `FP32`.** Everything else is an engineering trade-off.

---

### 3.4 OCP Microscaling (`MXFP8` / `MXFP4`) & NVIDIA `NVFP4` on Blackwell

DeepSeek proved block scaling works in software; **Blackwell (2025–2026)** baked it straight into 5th-gen Tensor Core silicon—eliminating the CUDA-core dequantization overhead. Two competing microscaling formats now define the 4-bit era:

| Dimension | OCP `MXFP4` | NVIDIA `NVFP4` |
| :--- | :--- | :--- |
| **Element format** | `E2M1` (16 values) | `E2M1` (16 values) |
| **Block size** | **32 elements** | **16 elements** (2× tighter) |
| **Scale factor** | `E8M0` (pure `2^k` shift) | `E4M3` local + `FP32` global |
| **Effective bits/elem** | `4.25` bits | `4.50` bits |
| **Hardware ecosystem** | Open OCP (Blackwell, AMD MI355X) | Native NVIDIA Blackwell |

Why does `NVFP4` crush `MXFP4`'s quantization error for just `+0.25` bits/element? Two concrete reasons:
- **Half the block size (`16` vs. `32`):** Cuts the blast radius of any local outlier in half.
- **Mantissa-bearing `E4M3` scales vs. `E8M0`:** An `E8M0` scale only jumps in powers of two (`1, 2, 4, 8`). Suppose a block's max value is `6.1` (just above `E2M1`'s max of `6.0`). `MXFP4`'s `E8M0` scale must jump to `2^1 = 2`, stretching the representable ceiling to `12.0`—wasting **~49%** of `E2M1`'s precious 16-level grid! `NVFP4`'s `E4M3` scale has 3 mantissa bits (8 fine steps per octave), picking `1.125` to cap the block at `6.75` with minimal wasted range—while the global `FP32` tensor scale prevents `E4M3` itself from overflowing.

Still, shrinking a pretraining loop to **16 discrete numbers per element** fails immediately without four algorithmic stabilizers proven in **NVIDIA's 2025/2026 NVFP4 pretraining recipe** (12B hybrid Mamba-Transformer trained on **10 trillion tokens** matching FP8/BF16 quality) and the **Quartet** native FP4 scaling-law work:

```text
  NVFP4 LINEAR LAYER PIPELINE ON BLACKWELL (B200)
  ============================================================
  Input X (BF16) --[RHT rotate]--> [1x16 E4M3 quant] -> FP4 X
  Weight W (FP32) -----------------> [16x16 2D quant] -> FP4 W
                                                          |
  Output Y (BF16) <--[FP32 Accumulate]-- Blackwell FP4 TC-+
  Backward dX/dW: apply Hardware Stochastic Rounding to FP4!
```

1. **Random Hadamard Transforms (RHT):** Before quantizing activations/gradients to `E2M1`, multiply by a fast orthogonal randomized Hadamard matrix (`H · x`, typically `16×16` tiles). Because `H` is orthogonal (`H^T H = I`), the GEMM math is unchanged—yet any massive channel outlier gets evenly smeared across all 16 elements in the block, turning a heavy-tailed spike into a clean Gaussian-like distribution.
2. **2D Block Scaling (`16×16`) for Weights:** During forward (`X · W^T`) and backward (`dY · W`), the weight matrix `W` is contracted along orthogonal axes. Using `1×16` 1D blocks makes the quantized weight matrix subtly different between forward and backward passes (breaking exact chain-rule consistency). Scaling weights in **`16×16` 2D blocks** guarantees identical forward/backward quantized weights.
3. **Stochastic Rounding (SR) on Gradients:** With only 16 values in `E2M1`, standard round-to-nearest systematically clips small gradients toward zero, injecting persistent directional bias into SGD/AdamW. Blackwell includes **hardware stochastic rounding**: a value sitting 30% of the way between `1.0` and `1.5` rounds to `1.5` with probability `0.3` and `1.0` with probability `0.7`. The expected error is **zero** (`E[SR(x)] = x`), letting tiny updates survive across trillions of steps.
4. **High-Precision Anchors:** Embeddings, norms, attention, LM head, and sensitive layers (roughly the final ~15% of layers in NVIDIA's 12B NVFP4 recipe) stay in `BF16`/`FP8`.

---

## 4. What Ships in Production (2025–2026)

Hardware throughput doubles cleanly at every halving of precision on dense Tensor Cores (note: NVIDIA marketing often quotes *2:4 structured sparsity* numbers, which double every figure below; dense LLM pretraining almost always runs **dense**):

| Precision | H100 SXM (Dense) | B200 (Dense) | B200 Gain |
| :--- | :--- | :--- | :--- |
| **`BF16`** | `989 TFLOPS` | `2,250 TFLOPS` | `2.27×` |
| **`FP8`** | `1,979 TFLOPS` | `4,500 TFLOPS` | `2.27×` |
| **`FP4`** | Not supported | `9,000 TFLOPS` | Native 5th-Gen |

Here is how those formats map onto real 2025–2026 production stacks:

- **`BF16` Mixed Precision (The Boring Baseline):** Still the default for SFT, RLVR post-training, and mid-scale pretraining (`torch.amp`, Megatron-LM, FSDP2) whenever engineering simplicity beats squeezing the last 30–40% cluster utilization.
- **Fine-Grained `FP8` & `MXFP8` (2025–2026 Frontier Production Workhorse):** DeepSeek-V3/V3.2 proved `1×128` / `128×128` `E4M3` + FP32 promotion at 671B scale on Hopper (open-sourced via **DeepGEMM**). On Blackwell, **PyTorch TorchTitan** and **NVIDIA Transformer Engine** push that recipe into hardware `MXFP8` (`32`-element `E8M0` blocks), delivering ~40%+ faster DeepSeek-V3 pretraining over `BF16` without manual CUDA-core promotion overhead.
- **`NVFP4` & `MXFP4` Pretraining (Frontier Breakout):** NVIDIA's **Transformer Engine** (for Megatron-LM and JAX MaxText) and **TorchAO** ship turnkey `NVFP4` recipes combining `16`-element `E4M3`+`FP32` scaling, `16×16` 2D weight blocks, RHT, and Blackwell hardware stochastic rounding—validated to 10T tokens at 12B scale. Meanwhile, **Quartet** demonstrated compute-optimal native `MXFP4` linear-layer pretraining on Blackwell (~`2×` linear speedup over `FP8`). For ultra-large (>100B) frontier pretraining runs, `FP8`/`MXFP8` remains the conservative production choice today, while `NVFP4`/`MXFP4` is already mainstream for **inference serving** (covered next in Chapter 15).

---

## 5. Trade-Offs & Production Gotchas

| Format | Bits (`S-E-M`) | Range / Scale | Primary Role |
| :--- | :--- | :--- | :--- |
| **`FP32`** | `1-8-23` | `±3.4e38` | Master weights, accumulation |
| **`TF32`** | `1-8-10` (32b) | `±3.4e38` | Drop-in FP32 GEMM speedup |
| **`FP16`** | `1-5-10` | `6.1e-5..6.5e4` | Legacy; needs loss scaling |
| **`BF16`** | `1-8-7` | `±3.4e38` | Default training baseline |
| **`FP8 E4M3`** | `1-4-3` | `±448` + block | Frontier FP8 matmuls (all) |
| **`FP8 E5M2`** | `1-5-2` | `±5.7e4` + scale | Per-tensor FP8 gradients |
| **`MXFP4`** | `1-2-1` (`4.25b`) | `±6` × `E8M0`/32 | Open 4-bit inference / Quartet |
| **`NVFP4`** | `1-2-1` (`4.50b`) | `±6` × `E4M3`/16 | Blackwell FP4 train & serve |

**Five production gotchas that quietly wreck runs:**

1. **Hopper's 14-Bit FP8 Accumulator Drift:** Calling raw Hopper `WGMMA` FP8 kernels across wide hidden dimensions (`K ≥ 4,096`) silently truncates low accumulation bits and degrades perplexity over long runs. Always use periodic FP32 promotion (DeepGEMM / DeepSeek recipe) on Hopper, or hardware microscaling on Blackwell.
2. **Massive Outliers Destroy Delayed Per-Tensor FP8:** Residual-stream outlier channels spike `100×` above typical activations. Never use naive per-tensor delayed scaling on long-horizon LLM runs; use online `1×128` blockwise FP8, hardware `MXFP8`, or `NVFP4` + RHT.
3. **Never Low-Bit Quantize Sensitivity Bottlenecks:** Keep **RMSNorm/LayerNorm**, **attention softmax**, **MoE router logits**, **embeddings**, and the **LM head** in `BF16`/`FP32`. Rounding errors in an MoE router flip discrete top-k expert assignments; rounding errors inside softmax blow up exponentials.
4. **FP4 Without Stochastic Rounding Biases Descent:** Deterministic round-to-nearest on 16-level `E2M1` gradients systematically clips small updates to zero and stalls convergence late in training. Enable hardware stochastic rounding on backward gradients.
5. **Unaligned Shapes Silently Evict You from Tensor Cores:** Dimensions like `vocab = 50,257` or stray `FP32` tensors trigger slow padded or scalar CUDA-core fallbacks. Pad `vocab`, `d_model`, `d_ff`, and batch sizes to multiples of **64**—and **128** for FP8 blockwise or FP4 microscaling kernels.

---

## 6. 60-Second Cheat Sheet

- **Bits are a compression budget:** Exponent = dynamic range; Mantissa = precision. Training demands range far more than precision.
- **Why `BF16` killed `FP16`:** `FP16` underflows at `6.1e-5` and overflows at `65,504`, forcing dynamic loss scaling. `BF16` keeps `FP32`'s 8-bit exponent (`±3.4e38`)—zero loss scaling, half the memory, ~15× faster Tensor Cores.
- **Why `FP32` master weights & accumulators are non-negotiable:** Swamping (`BF16(1.0 - 1e-4) == 1.0`) erases late-training updates. Multiply low-bit, accumulate `FP32`, update `FP32` master weights.
- **How DeepSeek-V3 cracked `FP8`:** Online `1×128` tile activation scaling + `128×128` block weight scaling (enabling `E4M3` everywhere) + periodic CUDA-core `FP32` promotion every `128` inner elements to bypass Hopper's ~14-bit `WGMMA` accumulator limit.
- **How Blackwell cracked `FP4`:** Hardware micro-block scaling (`NVFP4`: `16` `E2M1` vals + `E4M3` local scale + `FP32` global scale, beating OCP `MXFP4`'s coarser `32`-element `E8M0` blocks) + **RHT** (outlier smoothing) + **`16×16` 2D weight scaling** + **hardware stochastic rounding**.
- **Senior SWE one-liner:** *Shrink GEMM operands down to BF16/FP8/FP4 with tight micro-block scales and RHT/stochastic rounding to feed Tensor Cores, but never compromise FP32 accumulation, FP32 master weights, or high-precision norms/routers/heads.*

---

**Previous:** [13. Optimizers (AdamW, Muon), LR Schedules & Stability](13-optimizers-lr-schedules-and-stability.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [15. Post-Training Quantization (AWQ, GPTQ, FP8/FP4)](15-post-training-quantization.md)
