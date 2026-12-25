[← LLM Engineering Index](../README.md) · Chapter 05 of 44 · Track: Foundations

# 05. The Training Loop, Loss & Backprop: How Weights Learn

> **Next-token prediction turns raw internet text into a self-labeled, parallel supervision factory—every sequence of `T` tokens yields `T` training examples in one GPU forward pass. Everything else in the training loop is systems plumbing to compute one absurdly clean error vector (`p - y`), route it backward down a residual gradient superhighway, and survive the HBM memory wall.**

---

## 1. The Engineering Problem

By [Chapter 04](04-positional-encoding-and-rope.md), we have the complete forward machine: token IDs enter an embedding table, flow through `L` Pre-Norm Transformer blocks with RoPE attention and SwiGLU FFNs, and exit as vocabulary logits `[B, T, V]`. At initialization, those weights are random Gaussian noise emitting uniform gibberish.

Turning `10¹⁰–10¹²` random parameters into a frontier reasoning engine requires solving three coupled systems problems at once:

- **Zero-annotation supervision at 10T+ token scale.** Human labeling collapses past millions of examples. We need a loss function that extracts dense, automatic grading signals from raw text alone.
- **GPU-saturating parallelism.** Autoregressive generation is sequential (one token per step). If training ran sequentially, a 10,000-GPU cluster would starve at `<2%` compute utilization.
- **Exact credit assignment across 100+ layers.** Perturbing one weight at a time takes `O(N)` forward passes per step. We need exact partial derivatives `∂L/∂W` for *every* weight in a single backward traversal—without vanishing gradients or OOMing HBM.

Teacher-forced **cross-entropy loss** solves the first two; **reverse-mode autodiff** over residual highways solves the third.

---

## 2. The Mental Model in One Picture

Treat a training step like a two-phase transaction over a computation DAG. The **forward pass** evaluates all `T` token positions in parallel while materializing an activation cache in HBM. The **backward pass** walks that exact DAG in reverse, seeding blame at the logits (`p - y`), riding the residual `+I` superhighway straight to layer 1, and peeling off weight gradients `∇W` at every node.

```text
  Tokens [B, T] (Teacher-Forced: all T positions in parallel)
    |
    v  FORWARD (build DAG + cache activations X_l in HBM)
  +------------------+      +------------------------------+
  | Embed E [V, d]   | <--- | E.grad += summed row blame   |
  +--------+---------+      +--------------+---------------+
           |                               ^
           v  Residual Stream              ^  Gradient Superhighway
    +------+------+                        |  (dX_in = dX_out + ...)
    |  Block 1..L |  cache X_l ---> [DAG]  |  identity "+I" path
    | (Attn + FFN)|                 tape   |  never vanishes!
    +------+------+                        |
           |                               ^  peel off dW_l = X^T.dY
           v                               |  route dX_l = dY.W^T
  +--------+---------+      +--------------+---------------+
  | LM Head W_U      | ---> | SEED: dL/dz = (p - y) / N_tok|
  | Logits [B, T, V] |      +--------------+---------------+
  +--------+---------+                     ^
           |                               |  BACKWARD (reverse DAG)
           v  Shifted Targets y = seq[1:]  |
  +--------+-------------------------------+---------------+
  | Fused Cross-Entropy Loss L -> scalar (avg over B * T)  |
  +--------------------------------------------------------+
```

Every optimization in modern pretraining—from Multi-Token Prediction to Cut Cross-Entropy and Activation Checkpointing—targets a specific arrow in this diagram.

---

## 3. How It Actually Works

### 3.1 Teacher Forcing: All `T` Tokens Trained in Parallel

The joint probability of a document `x₁, x₂, …, x_T` factors *exactly* via the chain rule of probability into a product of conditional next-token distributions:

```text
P(x₁, x₂, …, x_T) = ∏ P(x_t | x₁, …, x_{t-1}; θ)
```

In a causal Transformer, position `t` can only attend to positions `≤ t`. That single structural guarantee unlocks **teacher forcing**: instead of feeding the model its own noisy predictions one token at a time, we feed the ground-truth prefix `seq[:, :-1]` as inputs and use the 1-token left-shifted sequence `seq[:, 1:]` as targets:

```text
  Position t:    0       1       2       3
  Input  x_t:  "The"   "cat"   "sat"   "on"
  Target y_t:  "cat"   "sat"   "on"    "mat"
  Prefix seen: [0]    [0..1]  [0..2]  [0..3]  (via causal mask)
```

One `[B, T]` forward pass computes `B × T` parallel next-token predictions in dense GEMMs that saturate GPU Tensor Cores.

### 3.2 Cross-Entropy Loss, Perplexity & Bits-Per-Byte

Multiplying thousands of probabilities `< 1` underflows FP32 instantly. Taking the negative natural log turns that product into an underflow-proof sum—the **negative log-likelihood (NLL)**, which equals **cross-entropy** against a one-hot target `y`:

```text
p_k = exp(z_k - m) / Σ_j exp(z_j - m)     where m = max(z)
L   = -ln(p[y]) = -z[y] + ln(Σ_j exp(z_j))
```

Subtracting `m = max(z)` before `exp` is an exact algebraic identity (the factor `exp(-m)` cancels top and bottom) that prevents FP32 overflow once any logit exceeds `~88`.

Watch the numbers on a concrete **4-token sequence** (`"The cat sat on"` predicting `"cat", "sat", "on", "mat"`):

| Pos `t` | Target `y_t` | Model `p[y_t]` | Loss `-ln(p)` |
| :---: | :--- | :---: | :---: |
| `0` | `"cat"` | `0.10` | `2.303` nats |
| `1` | `"sat"` | `0.25` | `1.386` nats |
| `2` | `"on"` | `0.60` | `0.511` nats |
| `3` | `"mat"` | `0.40` | `0.916` nats |

- **Average Cross-Entropy Loss:** `L = (2.303 + 1.386 + 0.511 + 0.916) / 4 = 1.279 nats`. Note the asymmetric penalty: being unsure costs gently, while assigning near-zero mass to a true token spikes toward `∞`.
- **Perplexity (`PPL = exp(L)`):** `exp(1.279) ≈ 3.59`. Read perplexity as the effective branching factor—the model is as uncertain as rolling a fair `3.6`-sided die per token. Uniform guessing over `V = 128k` gives `L = ln(128,000) ≈ 11.76` (`PPL = 128,000`); strong frontier LLMs score `L ≈ 1.2–1.8` (`PPL ≈ 3.3–6.0`) on held-out web text.
- **Bits-Per-Byte (`BPB`) for tokenizer-agnostic eval:** Perplexity breaks the moment you compare two models with different tokenizers—a coarser BPE vocabulary packs more characters per token, distorting per-token averages. Frontier benchmarks normalize total loss back to raw UTF-8 bytes:

```text
BPB = Total_Loss_nats / (ln(2) × Total_UTF8_Bytes)
```

For our 4-token target text (`" cat sat on mat"`, `15` UTF-8 bytes), `BPB = 5.116 / (0.6931 × 15) ≈ 0.492 bits/byte`—comparable apples-to-apples across BPE, Unigram, and byte-level architectures.

### 3.3 The Seed Gradient: Why `∂L/∂z = p - y` Is Astonishingly Clean

Every backward pass begins at the logits `z ∈ ℝ^V`. Differentiating `L = -z[y] + ln(Σ_j exp(z_j))` with respect to logit `z_k` takes two lines:

1. `∂(-z[y]) / ∂z_k = -1[k = y]` (`-1` for the true class, `0` elsewhere).
2. `∂(ln Σ_j exp(z_j)) / ∂z_k = exp(z_k) / Σ_j exp(z_j) = p_k`.

Combine them into one vector equation:

```text
∂L / ∂z = p - onehot(y) = p - y
```

This identity is a systems miracle. Going through softmax naively requires the `V × V` softmax Jacobian (`128k × 128k = 16.4B` entries *per token*). Composing `-ln` with `softmax` cancels that entire matrix into a single vector subtraction: *predicted minus truth*.

Check it on 3 logits `z = [2.0, 1.0, 0.0]` where the true token is class `1`:

| Class | Softmax `p` | Truth `y` | Grad `p - y` |
| :---: | :---: | :---: | :---: |
| `0` | `0.665` | `0` | `+0.665` (push DOWN) |
| `1` | `0.245` | `1` | `-0.755` (push UP) |
| `2` | `0.090` | `0` | `+0.090` (nudge down) |

Notice three built-in properties: the true logit gets pulled up by exactly `1 - p[y]`, wrong logits get pushed down in exact proportion to their false confidence, and the gradient coordinates sum to `0.000` (probability mass is shuffled, never invented).

### 3.4 Reverse-Mode Autodiff & Why Backward Costs `~2×` Forward

Reverse-mode autodiff (backpropagation) records forward operations onto a dynamic DAG (tape). Walking the graph in reverse topological order applies the chain rule once per edge:

- **Fan-out sums (`+=`).** Whenever a tensor feeds multiple consumers (residual branches, Q/K/V projections, or tied input/output embeddings), upstream gradients *add* together. That is why every autograd engine accumulates into `.grad` by default—and why forgetting `optimizer.zero_grad()` silently corrupts updates across steps.
- **Two matmuls per linear layer.** Every Transformer block is dominated by linear projections `Y = X · W`. Backward needs **two** GEMMs of equal cost to the forward pass:

```text
  Forward:   X --------> [ Y = X · W ] --------> Y
             |                 |                 |
             | (cache X in HBM)|                 v
             v                 |            downstream
          dW = Xᵀ · dY  <------+--- dY <---------+
                               |
  Backward: dX <------- [ dX = dY · Wᵀ ] <------ dY
```

Count the GEMMs across every projection in the network:

- **Forward pass:** `1` matmul (`Y = X · W`) → `~2 · N · D` FLOPs.
- **Backward pass:** `2` matmuls (`dX = dY · Wᵀ` to propagate blame, `dW = Xᵀ · dY` to compute the parameter update) → `~4 · N · D` FLOPs.
- **Total training compute:** `1 + 2 = 3` matmuls → `~6 · N · D` FLOPs (the exact rule previewed in [Chapter 03](03-the-transformer-block-end-to-end.md)).

Whenever engineers write a custom fused Triton or CUDA backward kernel, they verify it against numerical **finite differences**: `(L(w + ε) - L(w - ε)) / (2ε)` with `ε ≈ 1e-4` in FP64 (`torch.autograd.gradcheck`). If the analytic kernel disagrees beyond floating-point tolerance, there is a backward bug.

### 3.5 The Residual Gradient Highway vs. Vanishing/Exploding Gradients

In a plain deep stack `x_{l+1} = F_l(x_l)`, the gradient reaching layer `0` is a chain product of `L` Jacobians: `∂L/∂x_0 = ∂L/∂x_L · ∏ ∂F_l/∂x_l`. If average singular values sit at `0.9`, `0.9⁸⁰ ≈ 0.0002` (**vanishing gradients**—early layers freeze); if at `1.1`, `1.1⁸⁰ ≈ 2,048` (**exploding gradients**—weights hit `NaN`).

Pre-Norm residual connections (`x_{l+1} = x_l + F_l(RMSNorm(x_l))`) change the Jacobian from a pure product to a sum with the identity matrix:

```text
∂x_{l+1} / ∂x_l = I + ∂F_l / ∂x_l
```

Expanding the product across `L` layers always preserves a bare `+I` path straight from `∂L/∂x_L` down to `x_0`. Gradients arrive at layer 1 undiminished on step 1, while each block's sublayer only adds a local refinement—making 80-to-128-layer Transformers trainable out of the box.

### 3.6 Accumulation, Clipping & the Activation Memory Wall

Three mechanics bridge raw backprop to a stable production step:

- **Gradient Accumulation:** Frontier runs train at huge global batch sizes (`4M–16M` tokens/step) for low-variance updates. When `B_global` exceeds GPU HBM, we run `K` micro-batches sequentially, accumulating gradients in `.grad` before calling `optimizer.step()` once. Calling `optimizer.zero_grad(set_to_none=True)` at the start of the window frees gradient buffers instead of running a memset-to-zero kernel, saving both memory bandwidth and HBM peak.
- **Global Gradient Norm Clipping:** Compute the single global L2 norm `g_norm = √(Σ ‖∇W_i‖²)` across all parameters. If `g_norm > max_norm` (standard: `1.0`), multiply every gradient by `max_norm / g_norm`. Clipping keeps the exact update *direction* while capping step length when a toxic data shard triggers a loss spike.
- **Activation Memory vs. Compute (Setup to Track 03):** Look back at `dW = Xᵀ · dY`. Computing a layer's weight gradient requires its forward input `X` to remain resident in HBM until the backward pass returns. Across `L` layers, cached activations scale as `O(B · T · L · d)`—rapidly eclipsing model weights at long context lengths. Compare the four VRAM buckets for a mixed-precision 8B dense model (`BF16` compute + `FP32` AdamW states):

| VRAM Bucket | Scales With | 8B Rule of Thumb | Track 03 Lever |
| :--- | :--- | :--- | :--- |
| **Weights** | `2 · N` bytes | `~16 GB` | FP8 / FSDP2 sharding |
| **Gradients** | `2 · N` bytes | `~16 GB` | Reduce-scatter sharding |
| **AdamW States** | `12 · N` bytes | `~96 GB` | ZeRO / FSDP2 / 8-bit opt |
| **Activations** | `B · T · L · d` | `10s–100s+ GB` | Checkpointing + CCE |

That activation wall directly motivates **Mixed Precision / FP8 / FP4** (halving activation bytes → Chapter 14) and **Activation Checkpointing** (dropping intermediate activations and recomputing them during backward for `~33%` extra FLOPs → Chapter 17).

```python
optimizer.zero_grad(set_to_none=True)
for x_mb, y_mb in micro_batches:                  # K micro-batches
    with torch.autocast("cuda", dtype=torch.bfloat16):
        hidden = model.trunk(x_mb)                # caches activations
        # Sum CE loss over valid tokens; scale by global active tokens
        loss = fused_linear_ce(hidden, model.lm_head.weight, y_mb,
                               reduction="sum") / total_valid_tokens
    loss.backward()                           # accumulates into .grad
torch.nn.utils.clip_grad_norm_(model.parameters(), max_norm=1.0)
optimizer.step()                               # AdamW / Muon update
```

---

## 4. What Ships in Production (2025–2026)

Classic GPT-2 training loops hit two major bottlenecks at 2025–2026 frontier scale: sparse single-token supervision and `150k–262k` vocabulary memory walls. Modern stacks upgrade four pieces of the loop:

### Multi-Token Prediction (MTP): The 2025–2026 Objective Upgrade

Standard Next-Token Prediction (NTP) only grades token `t + 1`, letting the trunk take myopic shortcuts. **Multi-Token Prediction (MTP)** adds auxiliary losses predicting tokens `t + 1, t + 2, …, t + D` at every position:

- **Meta MTP (2024, Parallel Heads):** Attaches `D` independent output heads directly to the shared trunk hidden state. Simple, but deeper heads (`t + 2`, `t + 3`) predict blindly without conditioning on intermediate tokens.
- **DeepSeek-V3 / V3.2 Sequential MTP (2025–2026 Standard):** Chains lightweight MTP modules *sequentially* along the causal chain. Each MTP module combines the previous depth's hidden state with the ground-truth next-token embedding via a linear projection and a single Transformer block, sharing the main embedding and LM head. DeepSeek-V3 weights the MTP auxiliary loss at `λ = 0.3` for the first `10T` tokens, annealing to `λ = 0.1` for the final `4.8T` tokens (with `0.1` now the Megatron-Core default).
- **Double Payoff Across Frontier Models:** Adopted across **DeepSeek-V3/V3.2**, **Qwen 3.5**, **GLM-4.5 / GLM-5** (MoE and parameter-shared draft layers), and **MiMo-V2-Flash**. MTP both strengthens pretraining representations for planning/coding *and* ships built-in **self-speculative decoding** heads natively supported in vLLM, SGLang, and llama.cpp (Chapter 30).

```text
  Main Trunk h_t  --> [LM Head] --> Predict t+1  (Main Loss)
        |
        v  concat(RMSNorm(h_t), RMSNorm(Embed(y_{t+1})))
  [Proj + 1 Block] -> [Shared Head] -> Predict t+2 (λ * MTP Loss)
```

| Variant | Head Topology | Loss Weight `λ` | Serving Reuse |
| :--- | :--- | :--- | :--- |
| **Meta MTP (2024)** | Parallel from trunk | `0.3 → 0.1` | Basic draft heads |
| **DeepSeek-V3 MTP** | Sequential causal | `0.3` (10T) → `0.1` | High-accept self-draft |

### Fused & Chunked Cross-Entropy (Killing the `[B, T, V]` VRAM Wall)

At `V = 151,936` (Qwen3) or `V = 262,208` (Gemma 3), materializing FP32 logits `[1, 32768, V]` for a *single* 32k-token sequence consumes **`18.5 GiB` to `32.0 GiB`** of HBM—just for one tensor! Production trainers eliminate this spike completely:

- **Apple Cut Cross-Entropy (CCE):** Never writes `[B, T, V]` to HBM. Custom kernels compute only the indexed target logit `z[y]` directly while evaluating the vocabulary `log-sum-exp` via tiled online reductions in on-chip SRAM—cutting Gemma 2 2B's loss VRAM from **`24 GB` down to `1 MB`** with zero accuracy drop.
- **Liger-Kernel (Fused Linear Cross-Entropy):** Fuses `X @ W_U`, cross-entropy, and backward gradients into a chunked Triton kernel that processes slices of tokens in-place, slashing peak training memory by up to ~80% as a drop-in PyTorch/Hugging Face module.

### Document Packing & Z-Loss Stability

- **Packing + Block-Diagonal Attention Masks:** Padding short documents to `T` wastes 30–60% of cluster FLOPs. Production data loaders pack multiple documents back-to-back into `[B, T]` separated by EOS tokens, paired with **varlen / block-diagonal FlashAttention masks** and per-document RoPE position resets so zero attention crosses document boundaries:

```text
  Packed row:  [ Doc A tokens ... <eos> | Doc B tokens ... <eos> ]
  RoPE pos:      0  1  2  ...      k    |  0  1  2  ...      m
  Attn mask:   [=== Causal A only ===]  | [=== Causal B only ===]
```

- **Z-Loss Regularization:** Because softmax is shift-invariant, logits can drift upward over trillions of tokens, breaking low-precision arithmetic. Adding `λ_z · (ln Σ_j exp(z_j))²` (`λ_z ≈ 1e-4`, PaLM lineage, standard in **OLMo 2** and large-scale pretraining recipes) anchors the log-partition function near `0` and suppresses late-run loss spikes.

---

## 5. Trade-Offs & Production Gotchas

### Training Objective Comparison

| Objective | Signal Density | Inference Fit | 2026 Role |
| :--- | :--- | :--- | :--- |
| **Next-Token (NTP)** | `100%` tokens | Exact KV cache | Baseline pretraining & SFT |
| **Sequential MTP** | `>100%` (multi-step) | Self-speculative | Frontier LLMs (DeepSeek, Qwen) |
| **Masked / MLM** | `~15%` tokens | Bidirectional | Encoders (ModernBERT, BGE) |
| **Discrete Diffusion** | Iterative denoise | Parallel blocks | Emerging fast-draft dLLMs |

### Four Production Gotchas That Silently Break Runs

1. **The Gradient Accumulation Mean-Reduction Bug (Unsloth / HF 2024):** Dividing each micro-batch's *mean* loss by `K` only matches a true large batch when every micro-batch has the *exact same* number of unmasked tokens. With variable padding or SFT assistant-only masking (`ignore_index = -100`), a short micro-batch gets the same weight as a long one—biasing gradients and visibly degrading convergence. **Fix:** sum token losses across all `K` micro-batches and divide by the *global* active token count before `backward()`.
2. **Loss-Masking Bugs in SFT & Packing:** In SFT, set prompt labels to `-100` so you only grade assistant responses—never mask the final `<eos>` token, or the model learns never to stop. In packed pretraining, mask the cross-document transition token so the model is never penalized for failing to predict Document B's opening token from Document A's ending.
3. **Cross-Document Attention Leakage:** Concatenating packed documents without passing `cu_seqlens` (block-diagonal masks) to FlashAttention lets Document B attend to Document A's unrelated KV states—degrading long-context retrieval and injecting noisy gradients.
4. **Unfused `softmax` Numerical Bugs & Logits OOM:** Writing `-(y * torch.log(torch.softmax(z, -1))).sum()` both underflows to `NaN` when `p → 0` and materializes multiple `[B, T, V]` FP32 tensors. Always use fused linear cross-entropy (CCE / Liger-Kernel) or at minimum `F.cross_entropy`.

---

## 6. 60-Second Cheat Sheet

- **Teacher forcing:** Feeding `seq[:, :-1]` against shifted targets `seq[:, 1:]` with a causal mask turns 1 sequence of length `T` into `T` parallel training tasks, fully saturating GPU Tensor Cores.
- **Loss & metrics:** Cross-entropy `L = -ln(p[y]) = -z[y] + ln(Σ exp(z_j))` (stabilized by subtracting `max(z)`). Perplexity `PPL = exp(L)` is effective branching factor; **Bits-Per-Byte (`BPB`)** enables fair cross-tokenizer comparison.
- **The seed gradient:** `∂L/∂z = p - y` (predicted minus one-hot truth). Composing `-ln` and `softmax` cancels the `V × V` Jacobian into one zero-sum subtraction.
- **Backprop compute & stability:** Every linear layer needs `1` forward GEMM + `2` backward GEMMs (`dX` and `dW`), yielding `~6 · N · D` total FLOPs. Pre-Norm residuals (`I + ∂F/∂x`) create an unobstructed gradient superhighway to layer 1.
- **2026 training loop:** **Sequential MTP** (DeepSeek-V3, Qwen 3.5, GLM-4.5/5, MiMo-V2) enriches planning and unlocks native self-speculative decoding; **CCE / Liger-Kernel** kills the `20–34 GB` `[B, T, V]` logits OOM; **document packing + block-diagonal masks + z-loss + exact token-normalized accumulation** keep trillion-token runs fast and stable.
- **Handoff to Track 02:** You now own the complete Foundations loop (tokens → attention → blocks → RoPE → backprop). Next, we dissect how modern frontier architectures re-engineer Attention, Norms, FFNs, and MoE to smash memory and compute walls.

---

**Previous:** [04. Positional Encoding & RoPE](04-positional-encoding-and-rope.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [06. Attention Variants: MHA, MQA, GQA & MLA](../02-modern-architectures/06-attention-variants-mha-gqa-mla.md)
