[← LLM Engineering Index](../README.md) · Chapter 07 of 44 · Track: Modern Architectures

# 07. Normalization, Activations & SwiGLU FFNs

> **Attention moves information between tokens, but two quieter subsystems decide whether a 100-layer Transformer survives training and actually knows anything: normalization acts as voltage regulation on the residual bus, and the SwiGLU FFN—holding 70–82% of your dense weights—acts as a gated key-value memory bank.**

---

## 1. The Engineering Problem

In Chapter 06, we shrank attention's KV cache from MHA to GQA and MLA. Now open the rest of the Transformer block. Two silent numerical failure modes kill deep stacks long before inference ever starts, and a third quietly caps model intelligence:

- **Signal variance explosion across depth.** Stack 80 to 120 linear blocks. If each layer shifts activation scale by a mere `1.08×`, compounding over 80 layers yields `1.08⁸⁰ ≈ 472×`; shift by `0.92×`, and signal collapses to `0.92⁸⁰ ≈ 0.0012×`. Without strict **voltage regulation** on the residual bus, activations either saturate BF16 (only 7 mantissa bits) into NaNs or crush gradients to zero.
- **Attention logit spikes at scale.** Even when residual bus norms look healthy, `W_Q` and `W_K` weights slowly drift upward across trillions of tokens. Because dot products scale with `‖q‖ · ‖k‖`, raw logits blow past `50–100`, slamming softmax into one-hot saturation (**attention entropy collapse**). Gradients spike, loss leaps overnight, and a multi-thousand-GPU run diverges.
- **Naive 2-layer MLPs leave capacity on the table.** Stacked linear layers collapse algebraically (`W_2 · W_1 · x = W' · x`), so depth requires nonlinearity. Yet classic `W_down · ReLU(W_up · x)` blocks suffer dead neurons (`ReLU'(x) = 0` for all `x < 0`) and can only gate each hidden feature by *itself*. Since **~67–82% of a dense LLM's weights sit inside the FFN** (`8d²` to `10.5d²` vs. `2.25d²` for GQA-8 attention), under-engineering the FFN wastes most of your FLOPs and VRAM.

Modern 2025–2026 architectures solve all three with a tight, battle-tested stack: **RMSNorm** (in Pre-LN, Peri-LN, or post-branch placement), **QK-Norm** inside attention, and **SwiGLU / GeGLU** gated FFNs.

---

## 2. The Mental Model in One Picture

Think of the residual stream as a high-speed power bus running straight from token embeddings to the LM head. **Normalization** regulates voltage on every branch tapping that bus, **QK-Norm** clamps attention logits before softmax, and **SwiGLU** turns every FFN unit into a **learned per-feature feature-flag gate**:

```text
  A. Residual Bus Placement (Pre-LN vs. Peri-LN / Sandwich)
  =================================================================
  Pre-LN (Llama, Qwen3, DeepSeek)     Peri-LN (Gemma 2/3, Grok-1)

        x (residual bus)                    x (residual bus)
        +-----------+                       +-----------+
        |        RMSNorm                    |        RMSNorm
        |           |                       |           |
        |        Sublayer                   |        Sublayer
        |           |                       |           |
        |           |                       |        RMSNorm
        +--->(+)<---+                       +--->(+)<---+
              |                                   |
        Clean gradient path;                Clean gradient path AND
        bus norm grows ~sqrt(L)             bounded write per block

  B. Attention Surge Protector: QK-Norm
  =================================================================
  x --> W_Q --> Q --> RMSNorm --> Q' --+
                                       +--> (Q' · K'ᵀ) / √d_k
  x --> W_K --> K --> RMSNorm --> K' --+    (clamps logits early)

  C. FFN Feature-Flag Gate: SwiGLU (3 Matrices)
  =================================================================
      +--> W_gate [d, d_ff] --> SiLU(g) --+
  x --+                                   (⊙) --> W_down --> out
      +--> W_up   [d, d_ff] -----> u -----+      [d_ff, d]
           (learned flag)        (content)
```

Read the three panels as one systems loop:
- **Residual bus (A):** Keep the main `+` highway unobstructed so gradients reach layer 1 intact, while regulating branch inputs (Pre-LN) and optionally branch outputs (Peri-LN).
- **Attention interior (B):** Regulate `Q` and `K` right before their dot product so softmax never saturates.
- **FFN interior (C):** Compute content (`x · W_up`) and a separate learned gate (`SiLU(x · W_gate)`), multiply elementwise (`⊙`), and write the gated result back onto the bus via `W_down`.

---

## 3. How It Actually Works

### 3.1 From BatchNorm to LayerNorm to RMSNorm

Every normalization layer makes one structural choice: *which axis of the `[B, T, d]` activation cube do you reduce over?*

```text
  [B, T, d] Activation Tensor -- Reduction Axis
  =================================================================
  BatchNorm:  pool each feature j across B & T  -> couples prompts
  LayerNorm:  pool each token (b,t) across d    -> self-contained
  RMSNorm:    same fiber across d, scale only   -> 1 pass, no mean
```

- **Why BatchNorm is structurally dead for LLMs.** BatchNorm computes per-feature `μ_j` and `σ_j²` across the batch `B` (and sequence `T`). In an autoregressive LLM, pooling across examples breaks causality (token `t` in prompt A depends on prompt B), corrupts statistics on padded variable-length sequences, explodes with variance at small long-context microbatches (`B = 1..4`), and introduces a train-vs-eval mismatch via running averages.
- **LayerNorm fixes the axis.** LayerNorm (Ba et al., 2016) transposes the reduction to each token's own `d` features—100% batch-independent, length-agnostic, and identical during training and batch-1 decode:

```text
  LayerNorm(x) = γ ⊙ (x - μ) / √(σ² + ε) + β
    Pass 1:  μ  = (1/d) · Σ x_j          (mean over d)
    Pass 2:  σ² = (1/d) · Σ (x_j - μ)²   (variance over d)
```

- **RMSNorm drops the redundant half.** Zhang & Sennrich (2019) showed that re-centering (`x - μ`) and shift (`β`) contribute virtually nothing to Transformer quality—the stabilizing work is purely **re-scaling magnitude**. Deleting mean subtraction collapses two reductions into one:

```text
  RMS(x)     = √( (1/d) · Σ x_j² + ε )   (1 reduction over d)
  RMSNorm(x) = γ ⊙ (x / RMS(x))          (no μ, no β)
```

#### Concrete Micro-Example: LayerNorm vs. RMSNorm (`d = 4`)

Take one token vector `x = [4, -2, 0, 2]` (with `γ = 1`, `β = 0`, `ε = 0`):

- **LayerNorm:** `μ = (4 - 2 + 0 + 2)/4 = 1.0` → centered `x - μ = [3, -3, -1, 1]` → `σ² = (9 + 9 + 1 + 1)/4 = 5.0` → `σ = √5 ≈ 2.236` → output **`[1.342, -1.342, -0.447, 0.447]`** (mean `0`, var `1`).
- **RMSNorm:** Skip centering → mean-square `(16 + 4 + 0 + 4)/4 = 6.0` → `RMS = √6 ≈ 2.449` → output **`[1.633, -0.816, 0.000, 0.816]`** (RMS `1`; notice the zero coordinate stays `0.000` instead of shifting to `-0.447`).

| Property | LayerNorm | RMSNorm |
| :--- | :--- | :--- |
| **Mean-centering (`x - μ`)** | Yes | **No** (re-scale only) |
| **Reductions over `d`** | 2 (mean, then var) | **1** (sum of squares) |
| **Learned params / norm** | `2d` (`γ` and `β`) | **`d`** (`γ` only) |
| **Quality at LLM scale** | Baseline | **Parity** (20–40% faster op) |

Why does dropping one reduction matter so much on GPUs? Normalization executes **zero matrix multiplies**—it is **100% memory-bandwidth-bound** (`O(d)` ops per token) and runs `2L + 1` to `4L + 1` times per forward pass (over 250 calls/token in a deep Peri-LN stack). Naive PyTorch reads `x` from HBM multiple times across separate mean/sub/pow/div kernels. RMSNorm maps straight into a **single fused SRAM kernel**: load `x` once, accumulate `Σ x_j²` in FP32 registers, multiply by `rsqrt · γ`, store once—cutting memory traffic and wall-clock norm latency by ~20–40% at zero quality loss.

*(Note on theory: Santurkar et al., 2018 falsified the textbook "internal covariate shift" explanation for normalization. The real mechanism is a **smoother loss landscape** whose gradients stay reliable over larger step sizes, letting you train at much higher learning rates.)*

### 3.2 Norm Placement: Post-LN, Pre-LN, Peri-LN & OLMo 2

Where you wire RMSNorm relative to the residual `+` decides whether a 100-layer stack trains smoothly or blows up at step 200:

```text
  Post-LN  (2017):    x ← Norm( x + F(x) )          [norm on bus]
  Pre-LN   (GPT-2+):  x ← x + F( Norm(x) )          [clean bus]
  Peri-LN  (Gemma 3): x ← x + Norm( F( Norm(x) ) )  [clean+clamped]
  OLMo 2   (2024-25): x ← x + Norm( F(x) )          [post-branch]
```

- **Post-LN chokes deep stacks.** Putting a norm *on* the residual bus forces backprop gradients through a norm Jacobian `J_Norm` at every layer (`∂x_L/∂x_0 ∝ ∏ J_Norm · (I + ∂F/∂x)`). Expected gradient norms near the output scale as `O(√L)`, causing early divergence unless nursed by long warmups. Past ~24 layers, plain Post-LN fails without extra rescaling tricks like Microsoft's DeepNorm (`Norm(α·x + F(x))`).
- **Pre-LN builds a gradient superhighway—with one catch.** The output is a pure sum `x_L = x_0 + Σ F_l(Norm(x_l))`, so backprop carries an exact identity term all the way to layer 1:

```text
  Pre-LN Backprop:  ∂L/∂x_0 = ∂L/∂x_L · ( I + Σ ∂F_l/∂x_0 )
                                          |
                              unblocked identity express lane
```

  That bounds gradient norms independent of depth (Xiong et al., 2020). The catch: nothing clamps the bus itself, so residual variance compounds with depth (`Var(x_l) ≈ Var(x_0) + l · σ_F²`, norm `∝ √l`). Deep Pre-LN models therefore require two mandatory safeguards: a **final RMSNorm** before the LM head, plus **scaled init (`1 / √(2L)`)** on residual output projections (`W_O` and `W_down`) so the initial stream variance stays `O(1)` at step 0.
- **Peri-LN (Sandwich) and OLMo 2 bound branch writes.** Gemma 2/3 and Grok-1 wrap each sublayer on *both* sides (`Pre + Post RMSNorm` inside the branch). That keeps the residual highway untouched while capping each block's write so bus variance grows linearly rather than exponentially. **OLMo 2** takes this further: it drops the input norm and applies RMSNorm *only* to the sublayer output inside the residual (`x + Norm(F(x))`), beating Pre-LN in validation loss once paired with QK-Norm.

### 3.3 QK-Norm, Logit Soft-Capping & Dynamic Tanh (DyT)

Residual norms regulate block inputs, but they cannot stop `W_Q` and `W_K` from drifting upward inside attention:

- **Gemma 2's logit soft-capping (2024):** Clamped attention scores post-hoc via `c · tanh(logits / c)` (`c = 50`). It stopped runaway logits, but acted *after* norms already exploded and forced custom math inside FlashAttention kernels.
- **QK-Norm (2025–2026 default):** Apply per-head RMSNorm (or weightless L2-norm) directly to `Q` and `K` before the dot product (`score = Norm(Q) · Norm(K)ᵀ / √d_k`). Because `‖q‖` and `‖k‖` stay tightly bounded, attention logits cannot spike and softmax never collapses—with zero custom attention-kernel edits. That is why **Gemma 3 replaced soft-capping with QK-Norm**, and **Qwen3**, **OLMo 2**, and **Llama 4** (on RoPE layers) ship it too. *(Implementation note: RoPE is an orthogonal 2D rotation that preserves L2/RMS norms, so per-head QK-Norm typically runs just before RoPE, with learned `γ` in Qwen3/Gemma 3 or weightless L2-norm in Llama 4.)*
- **Dynamic Tanh / DyT (Meta FAIR, CVPR 2025):** Zhu et al. observed that trained LayerNorm/RMSNorm layers behave like S-shaped tanh curves on activations and proposed dropping runtime reductions altogether via `DyT(x) = γ ⊙ tanh(α · x) + β` (learnable scalar `α`). DyT matches normalized Transformers across vision and mid-scale LLMs with faster pure-elementwise kernels—a major research signal to watch, though frontier 100B+ pretraining in 2026 still relies on RMSNorm + QK-Norm for proven spike resistance.

### 3.4 Activations & SwiGLU: The Learned Feature-Flag Gate

The activation arc follows one principle: **kill gradient death, then make gating data-dependent**.

- **ReLU (`max(0, x)`):** Fixed sigmoid/tanh saturation (`0.25^L` vanishing gradients), but its flat negative half creates permanently dead neurons (`ReLU'(x) = 0` for all `x < 0`). *(Niche revival: `ReLU² = max(0, x)²` in Nemotron-4 buys extreme activation sparsity for faster inference at a small quality trade-off.)*
- **GELU (`x · Φ(x)`) & SiLU/Swish (`x · σ(x)`):** Smooth probabilistic self-gates. Both dip slightly negative near zero (`min ≈ -0.17` for GELU, `-0.28` for SiLU), keeping gradients alive near threshold without a hard kink.
- **SwiGLU (`SiLU`-gated GLU):** Instead of gating a feature by *itself*, project `x` through two independent weight matrices and let one act as a **learned feature-flag gate** on the other (Shazeer, 2020):

```text
  SwiGLU(x) = ( SiLU(x · W_gate) ⊙ (x · W_up) ) · W_down
  GeGLU(x)  = ( GELU(x · W_gate) ⊙ (x · W_up) ) · W_down   [Gemma]
```

Because SwiGLU adds a **third** weight matrix (`W_gate`, `W_up`, `W_down`, all bias-free), keeping `d_ff = 4d` would inflate FFN parameters by `50%`. To hold parameters constant against a classic 2-matrix FFN, shrink `d_ff` by `2/3`:

```text
  Classic 2-matrix FFN:   2 · (4d) · d     = 8d²  params
  SwiGLU  3-matrix FFN:   3 · d_ff · d     = 8d²  params
                          => d_ff = (8/3)·d ≈ 2.67·d

  Tensor Core alignment (round up to multiple of 128 or 256):
    Llama 2 7B (d = 4096): (8/3)·4096 = 10,922.7 --> d_ff = 11,008
```

Notice where your parameter budget actually lands inside a dense Transformer block once GQA trims `W_K` and `W_V`:

| Block Config | Attention Params | FFN Params | FFN Share |
| :--- | :--- | :--- | :--- |
| **MHA + Classic `4d`** | `4.00 d²` | `8.00 d²` | **66.7%** |
| **GQA-8 + `8/3·d` SwiGLU** | `2.25 d²` | `8.00 d²` | **78.0%** |
| **Llama 3 70B (`3.5d`)** | `2.25 d²` | `10.50 d²` | **82.4%** |
| **Qwen3-32B (`5.0d`)** | `3.60 d²` | `15.00 d²` | **80.6%** |

#### Concrete Micro-Example: Plain ReLU vs. SwiGLU (`d = 2`, `d_ff = 3`)

Pass one token `x = [2, -1]` through both FFNs using identical `W_up` and `W_down`:

```text
  W_up   = [[ -1,  1,  1 ],     W_gate = [[  1, -1,  1 ],
            [  0,  1, -1 ]]               [  0,  2, -1 ]]

  W_down = [[  1,  0 ],         Content: u = x · W_up   = [-2,  1, 3]
            [  0,  1 ],         Gate:    g = x · W_gate = [ 2, -4, 3]
            [  1,  1 ]]
```

1. **Plain ReLU FFN:** `ReLU(u) = [0, 1, 3]` → `[0, 1, 3] · W_down = [3.00, 4.00]`. Slot 0 is clipped dead; Slot 1 fires unconditionally.
2. **SwiGLU FFN:** Compute `SiLU(g) = g / (1 + e^(-g))` → `[1.76, -0.07, 2.86]`, then multiply elementwise `h = SiLU(g) ⊙ u`:
   - **Slot 0 (`1.76 × -2 = -3.52`):** Gate is *open*, so negative content survives and amplifies—impossible under ReLU.
   - **Slot 1 (`-0.07 × 1 = -0.07`):** Content was `+1`, yet the feature-flag gate is *shut* (`g = -4`), silencing it near zero.
   - **Slot 2 (`2.86 × 3 = 8.58`):** Both linear views agree → strong conjunction write.
   - **Output:** `h · W_down = [-3.52 + 8.58, -0.07 + 8.58] = [5.06, 8.51]`.

### 3.5 What the FFN Actually Does: A Key-Value Memory Bank

Mechanistic interpretability (Geva et al., 2021) reveals the FFN as a **differentiable key-value memory bank with `d_ff` slots**:

```text
                d_ff Key-Value Memory Slots
  =================================================================
  x --> [ slot 1: gate_1 ⊙ key_1 -> h_1 ] -> h_1 · val_1 --+
    --> [ slot 2: gate_2 ⊙ key_2 -> h_2 ] -> h_2 · val_2 --+-> (+)
    --> [  ...                     ...  ]       ...        |   out
    --> [ slot m: gate_m ⊙ key_m -> h_m ] -> h_m · val_m --+

  keys/gates = cols of W_up, W_gate  |  values = rows of W_down
```

- **Pattern detectors (`W_up` / `W_gate` columns):** Score the incoming residual vector against `d_ff` learned semantic keys (entity concepts, syntax triggers, code idioms). In SwiGLU, a slot fires on a *conjunction* of two learned views (`gate` AND `up`), giving far sharper addressing than a single dot product.
- **Value writers (`W_down` rows):** When slot `i` fires with strength `h_i`, it injects `h_i · v_i` straight onto the residual bus. Knowledge-editing methods (ROME, MEMIT) rewrite stored facts ("Eiffel Tower → Paris") by surgically editing `W_down` in middle layers.

Attention routes context across token positions; the FFN stores static world knowledge and emits it per token. That intuition leads straight into **Chapter 08 (MoE)**: if an FFN is a giant key-value memory bank where most slots stay quiet on any given token, why burn FLOPs evaluating every slot on every token?

---

## 4. What Ships in Production (2025–2026)

By 2026, **RMSNorm + gated FFNs** are universal across frontier open models, while labs differentiate on **norm placement** and **QK-Norm**:

| Model (2025–2026) | Norm & Placement | QK-Norm / Guard | FFN (`d → d_ff`) |
| :--- | :--- | :--- | :--- |
| **Qwen3-32B / 235B** | Pre-RMSNorm | **Per-head QK-Norm** | SwiGLU (`5120 → 25600`) |
| **Llama 4 Scout** | Pre-RMSNorm | **L2 QK-Norm (RoPE)** | SwiGLU (`5120 → 16384 / 8192`) |
| **Gemma 3 27B** | **Peri-LN** (Pre+Post) | **QK-Norm** (no cap) | **GeGLU** (`5376 → 21504`) |
| **DeepSeek-V3 / V3.2** | Pre-RMSNorm | **MLA latent RMSNorm** | SwiGLU (MoE, 256+1 exp) |
| **OLMo 2 32B** | **Post-branch RMSNorm** | **QK-Norm** + z-loss | SwiGLU |

Four production shifts stand out from verified 2025–2026 releases:

- **QK-Norm became the new frontier baseline.** **Qwen3** deleted Qwen2.5's QKV biases and added per-head RMSNorm on `Q` and `K`. **Gemma 3** ripped out Gemma 2's tanh logit soft-capping in favor of QK-Norm. **Llama 4** applies weightless L2 QK-Norm (`use_qk_norm=True`) selectively on its RoPE layers while leaving NoPE layers unnormalized.
- **DeepSeek-V3/V3.2 normalizes MLA bottlenecks instead.** Rather than per-head QK-Norm, DeepSeek-V3 inserts extra RMSNorm layers directly after its compressed query (`c_Q`) and KV (`c_KV`) latents inside MLA, keeping FP8 mixed-precision training rock-solid across 671B parameters.
- **Peri-LN and post-branch norms won stability ablations.** Both **Gemma 3** (Pre + Post RMSNorm, 4 norms/block) and **OLMo 2** (`x + RMSNorm(F(x))` + QK-Norm + output z-loss) demonstrated 6T+ token runs with dramatically fewer gradient spikes by clamping sublayer writes before they hit the residual bus.
- **Dense models now widen `d_ff` well past `8/3·d`.** Look at the ratios: **Qwen3-32B** runs `d_ff = 25,600 = 5.0·d` (~81% of block weights in FFN), **Gemma 3 27B** runs `21,504 = 4.0·d` with GeGLU, and **Llama 4 Scout** runs `16,384 = 3.2·d` on dense layers (`8,192` per MoE expert). Once GQA freed up attention parameters, labs poured that budget straight into wider FFN memory banks.

---

## 5. Trade-Offs & Production Gotchas

### Normalization Comparison

| Method | Formula / Placement | Overhead | Production Trade-Off |
| :--- | :--- | :--- | :--- |
| **LayerNorm** | `(x-μ)/σ · γ + β` | 2 reductions | Legacy (GPT-2/3); redundant centering |
| **Pre-RMSNorm** | `x + F(RMS(x))` | 1 reduction | Fast, universal; bus norm grows `√L` |
| **Peri-LN** | `x + RMS(F(RMS(x)))` | 2× norms | Linear bus growth; Gemma 2/3 default |
| **QK-Norm** | `RMS(Q)·RMS(K)ᵀ` | Negligible | Kills logit spikes & entropy collapse |

### FFN Activation Comparison

| FFN Type | Matrices | Smooth / Dead? | Production Trade-Off |
| :--- | :--- | :--- | :--- |
| **ReLU / ReLU²** | 2 (`4d`) | Kink / dead left | High sparsity (`ReLU²` niche); lower quality |
| **GELU** | 2 (`4d`) | Smooth / alive | Solid baseline; beaten by gated FFNs |
| **SwiGLU** | 3 (`~2.67–5d`) | Smooth / alive | Industry default; best quality per param |
| **GeGLU** | 3 (`~2.67–4d`) | Smooth / alive | Tied with SwiGLU; Gemma family standard |

### Five Production Gotchas That Break Real Systems

1. **Always accumulate RMSNorm variance in FP32, never BF16.** Squaring activations (`x_j²`) and summing across `d = 5,120–8,192` coordinates in BF16 (only 7 mantissa bits) causes severe rounding drift and variance underflow/overflow. Production fused Triton/CUDA kernels (and DeepSeek-V3's FP8 stack) upcast `x` to **FP32** inside registers for the sum-of-squares and `rsqrt`, then cast the result back to BF16/FP8.
2. **Fuse `W_gate` and `W_up` into one GEMM at inference.** Naive PyTorch executes `x @ W_gate` and `x @ W_up` as two separate matmuls that stream `x` from HBM twice. Production engines (vLLM, SGLang, TensorRT-LLM) concatenate them offline into one `[d, 2·d_ff]` matrix (`W_gate_up`), run **one wide GEMM**, and pass the output through a single fused `SiLU_and_mul` kernel:

```text
  Naive (2 GEMMs + 2 reads of x):   Fused Serving Path (1 GEMM):
    g = x @ W_gate                    gu = x @ [W_gate | W_up]
    u = x @ W_up                      h  = fused_silu_mul(gu)
    h = SiLU(g) ⊙ u                   out = h @ W_down
```

3. **Align `d_ff` to multiples of 128 or 256—non-negotiable.** Tensor Cores operate on fixed tile sizes (16/64/128), and Tensor Parallelism (`TP = 8`) shards `d_ff` evenly across GPUs. An unaligned `d_ff = 10,923` forces tail-tile padding and drops GEMM throughput by 10–25%. Always round `d_ff` to a multiple of `256` (and divisible by `128 · TP`).
4. **Watch Pre-LN residual norm growth ("massive activations").** In 64–128 layer Pre-LN stacks, late layers develop extreme outlier coordinates (`100×–1,000×` typical magnitude) on sink tokens, degrading INT8/FP8 quantization and causing representation collapse in the final blocks. For any new deep pretraining run past 48 layers, strongly consider **Peri-LN** (or OLMo 2's post-branch norm) plus **QK-Norm** from step 0.
5. **Never apply AdamW weight decay to RMSNorm gains (`γ`).** Weight decay shrinks parameters toward `0.0`, whereas RMSNorm gains are initialized at `1.0` (or `1.0 + γ` in Gemma's zero-centered parameterization). Decaying 1D norm gains silently crushes branch voltage across layers; every production trainer excludes 1D norm weights from weight decay (`weight_decay = 0.0`).

---

## 6. 60-Second Cheat Sheet

- **Mental model:** Normalization is **voltage regulation on the residual bus**; QK-Norm is a **surge protector on attention logits**; SwiGLU is a **learned feature-flag gate** controlling a **key-value memory bank** holding 70–82% of dense weights.
- **Normalization evolution:** BatchNorm fails on causal variable-length batches → LayerNorm fixes the axis (per-token over `d`) → **RMSNorm** drops mean-centering & `β` for half the reductions and equal quality → **Peri-LN** (Gemma 3) and **post-branch RMSNorm** (OLMo 2) bound bus growth → **QK-Norm** (Qwen3, Gemma 3, Llama 4, OLMo 2) kills logit spikes at the source.
- **SwiGLU formula & parity math:** `FFN(x) = (SiLU(x · W_gate) ⊙ (x · W_up)) · W_down`. Three matrices instead of two means shrinking `d_ff` from `4d` to `(8/3)·d ≈ 2.67d` keeps parameter count equal (`8d²`), rounded to `128/256` for Tensor Cores (2025–2026 GQA models often push `d_ff` back up to `3.2d–5d` for bigger FFN memory).
- **FFN as Key-Value memory:** `W_up`/`W_gate` match conjunctive semantic patterns; `W_down` writes factual vectors onto the residual bus.
- **5 engineering rules:** Accumulate RMSNorm stats in **FP32**, disable AdamW weight decay on 1D norm gains (`γ`), fuse `W_gate` + `W_up` into one `[d, 2·d_ff]` GEMM, align `d_ff` to `256` (divisible by `TP`), and pair Pre/Peri-RMSNorm with QK-Norm on deep runs.

---

**Previous:** [06. Attention Variants: MHA, MQA, GQA & MLA](06-attention-variants-mha-gqa-mla.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [08. Mixture of Experts (MoE) at Frontier Scale](08-mixture-of-experts-moe.md)
