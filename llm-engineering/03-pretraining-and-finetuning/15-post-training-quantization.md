[← LLM Engineering Index](../README.md) · Chapter 15 of 44 · Track: Pretraining & Fine-Tuning

# 15. Post-Training Quantization (AWQ, GPTQ, FP8/FP4)

> **Treat quantization as lossy compression engineered around the GPU roofline: `W4A16` buys HBM bandwidth for low-batch decode, while `W8A8` (`FP8`) and `W4A4` (`NVFP4`/`MXFP4`) unlock both memory bandwidth and native low-bit Tensor Core throughput.**

---

## 1. The Engineering Problem

In Chapter 14, we kept pretraining gradients alive by pairing low-bit GEMMs with `FP32` master weights and accumulators. Once training ends, gradients vanish—leaving a static checkpoint that is brutally expensive to serve at 16-bit precision.

A 70B dense model in `BF16` consumes **140 GB** of weights before allocating a single byte of KV cache, forcing at least two 80 GB GPUs. A 671B MoE like DeepSeek-R1 in `BF16` requires **1.34 TB** (two full 8×H100 nodes). Worse, autoregressive decode is fiercely **HBM bandwidth-bound**: generating one token streams every active weight out of HBM while Tensor Cores sit mostly idle.

```text
  WEIGHT FOOTPRINT BY PRECISION (weights only, no KV cache)
  ====================================================================
  Model        BF16 (16b)   FP8 (8b)   NVFP4 (4.5b)  AWQ g=128 (4.1b)
  ----------   ----------   --------   ------------  ----------------
  8B Dense         16 GB        8 GB         4.5 GB            4.1 GB
  70B Dense       140 GB       70 GB        39.4 GB           36.1 GB
  671B MoE      1,342 GB      671 GB       377.4 GB          346.0 GB
```

Quantization shrinks each 16-bit weight (and optionally activations and KV cache) down to **8 or 4 bits**, giving production serving teams three compounding levers:

- **2×–4× lower GPU count:** A 70B model drops from 2× H100 (`BF16`) to 1× H100 (`FP8`) or 1× 48 GB card (`INT4`/`FP4`), eliminating cross-GPU tensor-parallel all-reduce latency.
- **2×–3× faster low-batch decode:** Reading 4× fewer weight bytes from HBM per step directly multiplies tokens/sec in memory-bound decode regimes.
- **2×–4× higher peak FLOPS (with quantized activations):** Native `FP8` (Hopper/Blackwell) and `FP4` (Blackwell) Tensor Cores accelerate compute-bound prefill and high-concurrency decode.

The catch is why quantization is a serious systems discipline instead of a one-line cast: **LLM activations contain systematic outlier channels 20×–100× larger than typical features.** Naively snapping tensors onto 16 discrete ticks lobotomizes coding, math, and multi-step reasoning. Modern quantization is the craft of neutralizing those outliers without breaking GPU kernel speed.

---

## 2. The Mental Model in One Picture

Every serving quantization recipe makes two orthogonal choices: **which execution path you take on the GPU** (`W4A16` vs. `W8A8`/`W4A4`) and **how you neutralize outliers**:

```text
  TWO GPU EXECUTION PATHS (HBM -> SRAM/REGS -> TENSOR CORES)
  ====================================================================
  1) Weight-Only (W4A16: AWQ / GPTQ / GGUF via Marlin kernel)
     HBM [W: 4-bit] --(4x less traffic)--> Regs [dequant -> FP16]
     HBM [X: FP16 ] ---------------------> FP16 Tensor Cores -> Out
     Buys: HBM capacity + low-batch decode tok/s. Peak FLOPS = 1x.

  2) Weight + Activation (W8A8 FP8 / W4A4 NVFP4, MXFP4)
     HBM [W: 8/4-bit] -------------------> Native FP8/FP4 Tensor Core
     HBM [X: 8/4-bit] --(online scale)---> (2x-4x FLOPS) -> FP32 Acc
     Buys: Bandwidth + compute-bound prefill & high-batch decode.

  FOUR DEFENSES AGAINST 100x ACTIVATION OUTLIERS
  ====================================================================
  SmoothQuant : shift spike from X into W via diag(s) offline
  AWQ         : inflate ~1% salient W channels before INT4 rounding
  GPTQ        : nudge unquantized weights via inverse Hessian H^(-1)
  QuaRot/Spin : orthogonal Hadamard rotation spreads spikes evenly
```

Think of the roofline split like optimizing a database engine: when queries are **I/O-bound** (low-batch decode), compress rows on disk and decompress on the fly in CPU registers (`W4A16`). Once concurrency spikes and queries turn **CPU-bound** (prefill or large-batch serving), decompression overhead hurts—you want vector instructions operating directly on the compressed wire format (`FP8`/`FP4`).

---

## 3. How It Actually Works

### 3.1 Affine Quantization Math & 4-Element Micro-Example

Uniform **affine quantization** maps a real tensor slice `x` onto `n`-bit integers using two constants: **scale `s`** (step width) and **zero-point `z`** (the integer code representing real `0.0`):

```text
  Asymmetric (UINTn: codes [0, 2^n - 1]):
    s     = (x_max - x_min) / (2^n - 1)
    z     = round(-x_min / s)
    x_q   = clamp(round(x / s) + z, 0, 2^n - 1)
    x_hat = s * (x_q - z)

  Symmetric (INTn: codes [-(2^(n-1)-1), +(2^(n-1)-1)], z = 0):
    s     = max(|x|) / (2^(n-1) - 1)
    x_q   = clamp(round(x / s), -(2^(n-1)-1), +(2^(n-1)-1))
    x_hat = s * x_q
```

Why does `z = 0` matter inside GPU kernels? Multiply two asymmetric quantized tensors and you expand `s_x s_w (x_q - z_x)(w_q - z_w)` into **four terms** (`x_q w_q`, `-z_w x_q`, `-z_x w_q`, `+z_x z_w`), adding register pressure and correction passes. Because trained weights are roughly zero-centered and bell-shaped, **symmetric quantization** fits weights cleanly with a single multiply (`s_x s_w · x_q w_q`), while skewed post-activation distributions (like post-SiLU/GELU) benefit from asymmetric grids.

Walk through a concrete **4-element vector** `x = [-0.30, 0.16, 0.43, 1.20]` at `n = 4` bits:

- **Asymmetric `UINT4` (`0..15`):** `s = (1.20 - (-0.30)) / 15 = 0.10`, `z = round(0.30 / 0.10) = 3`.
- **Symmetric `INT4` (`-7..+7`, `z = 0`):** `s = 1.20 / 7 ≈ 0.1714` (71% wider step because negative codes `-7..-3` sit unused).

| Real `x` | Asym `x_q` | Asym `x_hat` (Err) | Sym `x_hat` (Err) |
| :--- | :--- | :--- | :--- |
| `-0.30` | `0` | `-0.30` (`0.000`) | `-0.343` (`-0.043`) |
| `+0.16` | `5` | `+0.20` (`+0.040`) | `+0.171` (`+0.011`) |
| `+0.43` | `7` | `+0.40` (`-0.030`) | `+0.514` (`+0.084`) |
| `+1.20` | `15` | `+1.20` (`0.000`) | `+1.200` (`0.000`) |

Every asymmetric error obeys `|x - x_hat| ≤ s/2 = 0.05`. Now **inject a single outlier**: replace `1.20` with `12.0`. Under symmetric `INT4`, `s = 12.0 / 7 = 1.714`. Suddenly `-0.30`, `0.16`, and `0.43` **all round to `0`**—one spike annihilated 75% of the vector.

That failure explains **quantization granularity**—how many consecutive elements share one scale `s`:

```text
  GRANULARITY = OUTLIER BLAST RADIUS VS. EFFECTIVE BITS (b_eff)
  ====================================================================
  Per-tensor  : 1 scale / matrix   -> 1 spike ruins millions of wts
  Per-channel : 1 scale / out row  -> isolates bad output channels
  Group g=128 : 1 FP16 scale / 128 -> b_eff = 4 + 16/128 = 4.125 b/wt
  MXFP4 g=32  : 1 E8M0 scale / 32  -> b_eff = 4 +  8/32  = 4.250 b/wt
  NVFP4 g=16  : 1 E4M3 scale / 16  -> b_eff = 4 +  8/16  = 4.500 b/wt
```

Shrinking group size from per-tensor to `g = 128` (AWQ/GPTQ), `g = 32` (`MXFP4`), or `g = 16` (`NVFP4`) strictly confines an outlier's damage to its tiny local tile for just `0.125–0.50` bits/param of metadata.

---

### 3.2 The GPU Roofline: `W4A16` vs. `W8A8` vs. `W4A4`

On a GPU, a linear layer `Y = X · W^T` is **memory-bound** whenever its arithmetic intensity (`FLOPs / bytes loaded`) sits below the chip's roofline ridge point (~300 FLOPs/byte on H100 `BF16`; ~600 in `FP8`), and **compute-bound** above it. Batch size (concurrent active tokens `c`) is literally your arithmetic intensity dial:

```text
  THROUGHPUT VS. CONCURRENCY CROSSOVER (70B on H100 vs. B200)
  ====================================================================
  tok/s ^
        |                                       ..--- NVFP4 (B200)
        |                               ..------      W4A4: wins all!
        |                       ..------   ..-- FP8 (W8A8, H100)
        |               ..------     ..----     crosses W4A16 @ c~48
        |         ..----       ..----
        |    ..---      ..-----======== W4A16 Marlin (FP16 TC cap!)
        |..--    ..-----
        +-------+---------+------------+-----------------> Concurrency
       c=1     c=16     c=32..64      c=128+
       [Memory-Bound]   [Crossover]   [Compute-Bound / Prefill]
```

- **`W4A16` (`Marlin` kernel in vLLM/SGLang):** Packed 4-bit weights stream out of HBM at 4× lower bandwidth. Marlin overlaps asynchronous HBM→SRAM copies (`cp.async`), warp-level bitwise `INT4 → FP16` register unpacking, and `FP16` Tensor Core `mma` instructions—sustaining near-ideal ~3.8× bandwidth speedup up to `c ≈ 16–32`. Past `c ≈ 32–64`, arithmetic intensity crosses the ridge point: `W4A16` stalls on the 1× `FP16` Tensor Core ceiling *plus* dequantization ALU instructions.
- **`W8A8` (`FP8` E4M3):** Both weights and activations feed native `FP8` Tensor Cores at **2× `BF16` TFLOPS** (1,979 TFLOPS on H100; 4,500 on B200). At `c ≥ 32–64`, `FP8` overtakes `W4A16` Marlin—posting **15%–30% higher throughput** at `c = 64–128` while delivering massive prefill speedups and near-zero accuracy loss.
- **`W4A4` (`NVFP4` / `MXFP4` on Blackwell):** Native 5th-Gen Tensor Cores (9,000 dense TFLOPS on B200) fuse hardware micro-block scaling right inside 4-bit floating-point GEMMs. You capture **both** 4× HBM bandwidth savings for low-batch decode *and* 4× peak FLOPS over `BF16` for prefill and large-batch serving—dissolving the `W4A16`-vs.-`W8A8` trade-off on Blackwell silicon.

---

### 3.3 The Outlier Problem & Classic PTQ Algorithms

Dettmers et al. (`LLM.int8()`, 2022) uncovered why naive `INT8` breaks once transformers cross ~6.7B parameters: across nearly every token, **~0.1%–1% of fixed activation channels spike 20×–100× larger** than the rest:

```text
  ACTIVATION MAGNITUDE |x| ACROSS CHANNELS (d = 4096)
  ====================================================================
  ch 0     | ## 0.6
  ch 1     | #  0.4           (99.9% of channels live under |x| <= 2)
  ch 1337  | ############################################## 82.0  <--!
  ch 1338  | ## 0.8
  Shared INT8 scale s = 82/127 = 0.65 -> typical channels lose signal!
```

Zeroing those outlier channels collapses perplexity; keeping them forces a giant scale `s` that crushes 99% of normal channels into rounding noise. `LLM.int8()` routed outlier columns into an `FP16` side-lane—proving lossless 8-bit was possible, at the cost of slow dynamic-splitting kernels. Four cleaner PTQ algorithms solved it without mixed-precision branching:

1. **SmoothQuant (Difficulty Migration for `W8A8`):** Activations are spiky; weights are smooth. Insert a mathematically neutral per-channel diagonal rescale `diag(s)` so activations shrink and weights absorb the excess range:
   ```text
   Y = X · W = (X · diag(s)^(-1)) · (diag(s) · W) = X' · W'
   where s_j = max(|X_j|)^α / max(|W_j|)^(1 - α)   (typically α = 0.5)
   ```
   Crucially, `diag(s)^(-1)` fuses offline into the preceding RMSNorm/LayerNorm scale weights—**zero runtime overhead**, unlocking uniform `INT8`/`FP8` GEMMs.

2. **AWQ (Activation-Aware Weight Quantization, `W4A16`):** Only **~1% of weight channels** dictate output fidelity—and they are identified by **large activation magnitudes**, *not* large weight magnitudes. Instead of keeping them in `FP16` (hardware-hostile), AWQ grid-searches per-channel scales `s > 1` that inflate salient weight channels prior to `INT4` rounding (cutting their relative quantization error by `~1/s`), folding `1/s` into the preceding layer. No backprop, no Hessian inversion, strong generalization across chat/code/multimodal models, and seamless Marlin kernel execution.

3. **GPTQ (Second-Order Hessian Compensation, `W4A16`):** Rather than rounding weights independently, minimize each layer's **output error** `|| X W^T - X W_hat^T ||^2` on calibration activations `X`. Its second-order curvature is the Hessian `H = 2 · X^T X`. Quantizing weights column-by-column in lazy blocks, GPTQ measures rounding error `δ_i = w_i - w_hat_i` and updates remaining unquantized columns via `H^(-1)` to cancel `Δ(WX)`:
   ```text
   Δ_remaining = -(δ_i / [H^(-1)]_ii) · (column i of H^(-1))
   ```
   Correlated weights absorb the rounding damage, making 4-bit and 3-bit PTQ vastly sharper than round-to-nearest.

4. **Rotation / Incoherence Methods (`QuaRot` & `SpinQuant`, `W4A4` & KV):** Multiply representations by an **orthogonal matrix `Q`** (`Q^T Q = I`), preserving exact full-precision matmuls (`(X Q)(Q^T W) = X W`) while spreading isolated channel spikes evenly across *every* coordinate so tensors look Gaussian:
   - **`QuaRot`:** Uses fast `O(n log n)` randomized **Walsh-Hadamard transforms** (entries strictly `±1/√n`). Global residual rotations fold offline into weights via RMSNorm invariance; lightweight online Hadamard transforms run right before 4-bit down-projection activations and KV-cache quantization. Completely training-free.
   - **`SpinQuant`:** Observes that random Hadamard seeds swing zero-shot accuracy by double-digit points on tough models (like Llama 3). It replaces random rotations with **learned orthonormal matrices** optimized on calibration data via Cayley parameterization—closing most of the remaining `W4A4` gap.

| Algorithm | Target | Core Mechanism | Runtime Cost |
| :--- | :--- | :--- | :--- |
| **`SmoothQuant`** | `W8A8` | Offline `diag(s)` migration `X → W` | Zero (fused) |
| **`AWQ`** | `W4A16` | Scale ~1% activation-salient `W` chs | Zero (fused) |
| **`GPTQ`** | `W4A16` | Inverse Hessian `H^(-1)` error cancel | Zero (offline) |
| **`QuaRot`/`Spin`** | `W4A4`+KV | Orthogonal Hadamard spike spreading | Tiny online FWHT |

---

### 3.4 PTQ vs. Cheap QAT & QAD (The 2025–2026 Shift)

One-shot PTQ needs only ~128–512 calibration sequences and zero gradients—ideal for `FP8` or `70B+` dense models. However, **small dense models (`≤ 8B`)** and **heavy RLVR reasoning models** have far less redundant capacity: naive `INT4` PTQ causes visible drops on math and coding pass@1.

In 2025–2026, two cheap gradient-based recovery loops replaced multi-week full QAT retrains:

```text
  CHEAP QAT / QAD RECOVERY LOOP (~1K-5K STEPS, NO FULL RETRAIN)
  ====================================================================
  Prompt -> [Frozen BF16 Teacher] ----------> Soft Logits P_teacher
         \                                           |
          +-> [Fake-Quant NVFP4/INT4 Student] -> P_student
                     ^                               |
                     +--- STE grads <--- KL(P_teacher || P_student)
```

- **Targeted QAT (Fake-Quant Polish):** Insert fake-quantize ops (quantize→dequantize with a Straight-Through Estimator treating `d(round(u))/du ≈ 1`) and fine-tune for a few thousand steps against the unquantized checkpoint's outputs. **Google's Gemma 3 QAT** checkpoints (`1B–27B`, ~5,000 steps) and **Meta's Llama 4 FP8/INT4 QAT** recipes cut VRAM ~3× while recovering near-100% of `BF16` accuracy.
- **QAD (Quantization-Aware Distillation):** Championed in **NVIDIA ModelOpt** for `NVFP4`, QAD freezes the `BF16` model as a teacher and trains the `NVFP4` student solely via **KL-divergence** against teacher logits. Unlike task-loss QAT, QAD requires no fragile SFT/RL dataset curation—preserving complex RLVR reasoning behaviors cleanly at 4 bits.
- **Bridge to QLoRA (Chapter 16):** Instead of updating the quantized weights themselves, **QLoRA** freezes the base model in 4-bit Gaussian-quantile **NF4** (with double-quantized scales) and trains lightweight `BF16` LoRA adapters on top—so the adapters learn around quantization rounding error on a single GPU.

---

## 4. What Ships in Production (2025–2026)

Select your format by **hardware generation, concurrency regime, and deployment surface**:

| Format / Stack | Eff. Bits | Target Hardware | Production Sweet Spot |
| :--- | :--- | :--- | :--- |
| **`FP8` (`W8A8` E4M3)** | `8.0` | H100/H200/B200, MI300+ | Data-center default; lossless |
| **`NVFP4` (`W4A4`)** | `4.50` | NVIDIA Blackwell | Max B200 throughput (ModelOpt) |
| **`MXFP4` (`W4A4`/`W4A16`)** | `4.25` | Blackwell, MI355X, GPU | Open MoE (`gpt-oss-120b` native) |
| **`AWQ`/`GPTQ` (Marlin)** | `~4.13` | Ampere/Ada/Hopper | Low-batch GPU (`c ≤ 32`) / VRAM |
| **`Gemma 3` QAT `INT4`** | `~4.0` | Consumer GPU / edge | Small dense models (`≤ 27B`) |
| **`GGUF` (`Q4_K_M`/`IQ4`)** | `~4.5` | CPU, CUDA, Metal | Local `llama.cpp` / Ollama |
| **Apple `MLX` 4-bit** | `~4.25` | Apple Silicon M-series | Unified-memory Mac/iOS local |
| **`FP8` KV Cache** | `8.0` | Ada/Hopper/Blackwell | Free ~2× concurrency boost |

How production teams wire these stacks end-to-end:

- **Data-Center Serving (`FP8` Default & Blackwell `NVFP4`/`MXFP4`):** On Hopper and MI300X+, **`FP8` (`W8A8`)** is the lossless baseline—models like DeepSeek-V3/R1 (671B) and Llama 4 serve natively in `FP8` across **vLLM**, **SGLang**, and **TensorRT-LLM**. On Blackwell, **`NVFP4`** (`g = 16`, `E4M3` block + `FP32` global scale via **NVIDIA ModelOpt** or Red Hat's **`llm-compressor`** `compressed-tensors`) is the new 4-bit king. Meanwhile, OpenAI's **`gpt-oss-120b`** ships MoE experts natively in open **`MXFP4`** (`g = 32`, `E8M0`), fitting a 120B model onto a single 80 GB GPU (falling back to Marlin `W4A16` on pre-Blackwell cards).
- **KV-Cache Quantization (`FP8`):** Turning on `kv_cache_dtype="fp8"` in vLLM, SGLang, or TensorRT-LLM halves KV-cache HBM usage with virtually zero perplexity regression—immediately doubling batch concurrency or max reasoning trace length. For Llama 3.3 70B (`80` layers × `8` GQA KV heads × `128` dim × K/V), a 32K-token request drops from **10.0 GiB (`BF16`)** down to **5.0 GiB (`FP8`)**, freeing room for twice as many concurrent long-CoT streams per GPU:
  ```text
  # vLLM Hopper/Blackwell production launch (FP8 weights + FP8 KV)
  vllm serve meta-llama/Llama-3.3-70B-Instruct \
    --quantization fp8 --kv-cache-dtype fp8 \
    --tensor-parallel-size 1

  # vLLM Blackwell NVFP4 launch (ModelOpt / compressed-tensors)
  vllm serve nvidia/Llama-3.3-70B-Instruct-NVFP4 \
    --quantization modelopt --kv-cache-dtype fp8
  ```
  Pairing `FP8` weights with an `FP8` KV cache is the single highest-ROI serving flag combo on Hopper and Blackwell—especially for reasoning models whose `<think>` traces routinely exceed 16K–32K tokens.
- **Local & Edge Serving (`GGUF` & Apple `MLX`):** `llama.cpp`'s **GGUF K-quants** (`Q4_K_M` default, `Q8_0` near-lossless) compress scale overhead with a **two-level super-block** and selectively promote sensitive tensors (`attn_v`, `ffn_down`) to 6-bit:
  ```text
  GGUF Q4_K_M SUPER-BLOCK (256 weights, ~4.5 bits/wt effective)
  ====================================================================
  [FP16 d, dmin] -> 8 sub-blocks x [6-bit sub-scale + 32 x 4-bit wts]
  Sensitive tensors (attn_v, ffn_down) auto-promoted to Q6_K!
  ```
  **I-quants** (`IQ4_XS`, `IQ3_M`) layer on a calibration **importance matrix (`imatrix`)**—porting AWQ's activation-weighted protection to local CPU/GPU inference. On Apple Silicon, **`mlx-lm`** uses native Metal group-quantized (`g = 32` or `64`) 4-bit/8-bit kernels (`mx.quantize`) built directly around M-series unified memory bandwidth.

- **The Accuracy Cliff (How Low Can You Go?):** Quantization error is non-linear—there is a sharp quality cliff below 4 bits:
  ```text
  QUALITY VS. BF16 BASELINE (coding & reasoning evals)
  ====================================================================
  100% | *=========*==========*        8-bit (FP8): effectively free
       |                       \       4-bit (NVFP4/AWQ/QAT): ~98-99%
   95% |                        *      3-bit (GPTQ/IQ3): noticeable
       |                         \     2-bit: requires QAT/imatrix,
   85% |                          *           sharp reasoning drop
       +---------+----------+-----+---> Bits per weight
        16        8          4    2
  ```
  Rule of thumb: **8-bit is free**, **4-bit is nearly free with modern outlier handling or QAT/QAD**, and **sub-4-bit belongs strictly to QAT or extreme edge memory constraints**.

---

## 5. Trade-Offs & Production Gotchas

1. **`W4A16` Can Be *Slower* Than `FP8` Under Heavy Load:** Teams often ship `AWQ`/`GPTQ` `INT4` after seeing 2.5× batch-1 wins, then watch throughput stall in production. Because Marlin runs `FP16` Tensor Core math plus dequant instructions, `FP8` (`W8A8`) crosses over around **concurrency 32–64** and beats `W4A16` by **15%–30%** at `c ≥ 64`. Always benchmark at your real traffic concurrency.
2. **Calibration-Set Overfitting Silently Breaks Code & Multilingual:** `GPTQ` and `AWQ` calibrate Hessians and scales on ~128–512 samples. Calibrating purely on English prose (`WikiText-2`/`C4`) quietly degrades Python/SQL syntax, strict JSON tool-call schemas, and CJK tokens. Always assemble a **domain-matched calibration mix** covering chat, code, reasoning traces, and target languages.
3. **Reasoning & Coding Models Suffer Cascading CoT Failures at `INT4`:** One tiny rounding perturbation in a 50-token chat answer swaps a synonym; inside a 10,000-token `<think>` chain, one flipped sign or dropped variable derails the proof or triggers infinite repetition loops. Small reasoning distills (`≤ 8B`) degrade sharpest under naive `INT4` PTQ. Mitigation: serve **`FP8`**, apply **`NVFP4` + QAD/QAT**, or keep attention projections at 8/16-bit while quantizing only MLP/expert layers.
4. **MoE Routers, Norms, Embeddings & LM Head MUST Stay `BF16`/`FP16`:** Quantizing an **MoE gating router** flips discrete top-k expert selection—wrecking output quality even when every expert matrix is pristine. Always exclude routers, norms, embeddings, and `lm_head` in your `llm-compressor` / ModelOpt recipe:
   ```text
   # llm-compressor / ModelOpt mandatory high-precision ignore list
   ignore = [
       "lm_head", "model.embed_tokens",
       "re:.*mlp\\.gate\\b", "re:.*shared_expert_gate\\b"
   ]
   ```
5. **Sliding-Window KV Caches & Attention Sinks Hate Sub-8-Bit KV Quant:** Global KV caches tolerate `FP8` effortlessly, whereas `INT4` KV quantization—or quantizing short Sliding-Window Attention (SWA) caches—hurts needle-in-a-haystack recall and local code coherence. Never trust short WikiText perplexity alone: gate every quantized checkpoint on **exact-match coding, math, JSON schema, and long-context retrieval evals**.
6. **Hardware Fallback Traps on Non-Native Formats:** Loading an `NVFP4` or `MXFP4` checkpoint onto an Ampere or Hopper GPU still works in vLLM/SGLang—but silently falls back to `W4A16` Marlin dequantization kernels rather than native `W4A4` Tensor Cores. You still get the 4× VRAM savings and low-batch speedup, yet high-batch throughput will trail native Hopper `FP8` (`W8A8`). Always verify active kernel dispatch in server startup logs.

---

## 6. 60-Second Cheat Sheet

- **Roofline rule:** `W4A16` (Marlin AWQ/GPTQ) wins **memory-bound low-batch decode** (`c ≤ 32`) and cuts VRAM 4×; `W8A8` (`FP8`) and `W4A4` (`NVFP4`/`MXFP4`) win **compute-bound prefill and high-batch decode** (`c ≥ 64`) via native Tensor Cores.
- **Affine quantization & groups:** `x_q = clamp(round(x/s) + z, 0, 2^n - 1)`. Use **symmetric** (`z = 0`) for bell-shaped weights and tight **group scaling** (`g = 128` for `INT4`, `32` for `MXFP4`, `16` for `NVFP4`) to quarantine outlier blast radius.
- **Four outlier defenses:** `SmoothQuant` migrates activation spikes into weights; `AWQ` protects ~1% activation-salient weight channels via scaling; `GPTQ` cancels rounding error with inverse Hessian `H^(-1)`; `QuaRot`/`SpinQuant` apply orthogonal Hadamard rotations to spread spikes evenly.
- **2025–2026 production defaults:** Hopper/MI300+ serving → **`FP8` (`W8A8`)** + **`FP8` KV cache**; Blackwell max-throughput serving → **`NVFP4`/`MXFP4`** (ModelOpt / `llm-compressor`); local → **GGUF `Q4_K_M`/`IQ4_XS`** or **Apple `MLX` 4-bit**.
- **When PTQ hits a wall:** For `≤ 8B` models or heavy RLVR reasoning models at 4 bits, run cheap **QAT** (Gemma 3 ~5K-step recipe) or **QAD** (ModelOpt KL-distillation from frozen `BF16` teacher).
- **Non-negotiable guardrails:** Keep **MoE routers, norms, embeddings, and `lm_head`** in `BF16`/`FP16`, calibrate on code+reasoning data, and validate on task-level evals rather than perplexity.

---

**Previous:** [14. Mixed Precision, FP8 & FP4 Numerics](14-mixed-precision-fp8-and-fp4-numerics.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [16. SFT, On-Policy Distillation & PEFT (LoRA / QLoRA)](16-sft-distillation-and-peft-lora.md)
