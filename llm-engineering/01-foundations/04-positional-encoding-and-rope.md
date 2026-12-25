[← LLM Engineering Index](../README.md) · Chapter 04 of 44 · Track: Foundations

# 04. Positional Encoding & RoPE: How Attention Knows Order

> **Self-attention treats your prompt as an unordered bag of tokens—"dog bites man" and "man bites dog" trigger identical math. Modern LLMs fix this not by adding position vectors at layer 0, but by rotating Query and Key pairs in 2D planes at every layer via RoPE so attention scores depend purely on relative distance.**

---

## 1. The Engineering Problem

In [Chapter 03](03-the-transformer-block-end-to-end.md), we wired up the Transformer block: Pre-RMSNorm, causal attention, and a SwiGLU FFN reading and writing a `[B, T, d]` residual stream. Yet that entire architecture hides a fatal blind spot: **nothing in self-attention knows where a token sits in the sequence.**

Take raw token embeddings `X` (`[T, d]`) and shuffle the rows with any permutation matrix `P` (`Pᵀ · P = I`). Because `W_Q`, `W_K`, `W_V`, and the FFN act identically on every row independently, the shuffle slides right through every projection:

```text
  Q' = (P · X) · W_Q = P · Q     (shuffle slides past projections)
  scores' = Q' · K'ᵀ = P · (Q · Kᵀ) · Pᵀ
  Attn(P · X) = softmax(scores' / √d_k) · (P · V) = P · Attn(X)
```

Self-attention is **permutation-equivariant**: scramble the input tokens, and the output vectors come out identically scrambled with the exact same values. Without explicit position injection, the network cannot tell who bit whom.

*(A causal mask leaks weak ordering—token 5 sees 5 prefixes while token 2 sees 2—which 2025–2026 hybrid models actually exploit in Section 4, but causal masking alone carries no explicit distance metric.)*

Early Transformers tried fixing this by **adding** a position vector `PE[m]` straight into the token embedding `X_0` once at layer 0. Both early designs hit hard engineering walls:

- **Learned Absolute Tables (GPT-2, BERT):** Allocate a trainable `T_max × d` lookup table and compute `X_0[m] = E[token_m] + W_pos[m]`. **Fatal flaw:** the context limit is hard-wired into weight shapes. Pass token `1025` to a model trained at `T_max = 1024`, and there is literally no row to look up—it crashes with zero extrapolation.
- **Sinusoidal Additive Encoding (Vaswani 2017):** Replace the learned table with fixed `sin`/`cos` waves at geometric frequencies. The formula extends past `T_max`, **but the model's skill falls off a cliff** because downstream layers never saw those absolute phase combinations during training.
- **Signal dilution & absolute coupling:** Adding position once at layer 0 lets it get overwritten and muddied across 32–80 residual updates. Worse, language depends on *relative* offsets ("the noun two tokens ago"), forcing the network to re-learn that offset `5 → 6` means the same thing as `5000 → 5001`.

The clean fix is to inject **relative position directly into `Q · Kᵀ` at every attention layer**, with zero learned parameters and no hard `T_max` table. That is **Rotary Position Embedding (RoPE)**.

---

## 2. The Mental Model in One Picture

Do not *add* a position tag to a token's semantic vector. Instead, split each Query and Key into `d_k / 2` independent 2D coordinate pairs and **rotate each pair by an angle proportional to its token index**: `m · θ` for query `q` at position `m`, and `n · θ` for key `k` at position `n`.

Because a dot product only measures vector lengths and the **angle between them**, spinning both hands by their own absolute positions makes absolute indices vanish automatically:

```text
                   k_n  (key at pos n, spun by n*θ)
                    ^
                    |   angle between q_m and k_n
   q_m (pos m,      |   = (n - m) * θ
   spun by m*θ) \   |
                 \  |   Absolute positions m and n CANCEL.
                  \ |   Dot product depends ONLY on (n - m).
                   \|
   -----------------+-----------------> dim 2i
```

Slide the entire sentence 4,000 tokens to the right (`m → m + 4000`, `n → n + 4000`). Both vectors spin together by the exact same `4000 · θ`, so the angle between them—and every single attention logit—stays **bit-for-bit identical**.

---

## 3. How It Actually Works

### 3.1 2D Rotation Math & a Concrete Numeric Proof

For a head of dimension `d_k` (typically `128`), pair up coordinates `(0, 1), (2, 3), ..., (d_k - 2, d_k - 1)`. Pair `i` gets its own rotation speed `θ_i` and rotates token `m`'s vector by `α = m · θ_i`:

```text
  [ x'_{2i}   ]   [ cos(m·θ_i)  -sin(m·θ_i) ] [ x_{2i}   ]
  [ x'_{2i+1} ] = [ sin(m·θ_i)   cos(m·θ_i) ] [ x_{2i+1} ]
```

Stacking all `d_k / 2` blocks forms a block-diagonal orthogonal matrix `R(m)`. When attention computes the dot product between rotated query `q_m = R(m) · q` and rotated key `k_n = R(n) · k`, rotation orthogonality (`R(m)ᵀ = R(-m)`) collapses the two rotations into one:

```text
  q_m · k_n = (R(m) · q)ᵀ · (R(n) · k)
            = qᵀ · R(m)ᵀ · R(n) · k
            = qᵀ · R(-m) · R(n) · k
            = qᵀ · R(n - m) · k        <-- depends ONLY on (n - m)
```

Notice also that `R(n - m)` is **directional**: unless `q = k`, `qᵀ · R(+1) · k ≠ qᵀ · R(-1) · k`, so attention cleanly distinguishes "before" from "after".

**Worked numeric micro-example (`d_k = 2`, `θ_0 = 1.0` rad/token):**
Let `q = [1, 0]` and `k = [1, 0]`. Check two pairs separated by the exact same gap `n - m = 1`:

- **Pair A (`m = 1`, `n = 2`, gap = `1`):**
  - `q_1 = [cos(1), sin(1)] ≈ [0.5403, 0.8415]`
  - `k_2 = [cos(2), sin(2)] ≈ [-0.4161, 0.9093]`
  - `q_1 · k_2 = -0.2248 + 0.7651 = 0.5403`
- **Pair B (`m = 2`, `n = 3`, gap still `1`):**
  - `q_2 = [cos(2), sin(2)] ≈ [-0.4161, 0.9093]`
  - `k_3 = [cos(3), sin(3)] ≈ [-0.9900, 0.1411]`
  - `q_2 · k_3 = 0.4120 + 0.1283 = 0.5403`

Completely different rotated vectors—**exact same dot product (`cos(1) ≈ 0.5403`)**. Increase the gap to `n - m = 2` (`m = 1, n = 3`), and the score shifts cleanly to `cos(2) ≈ -0.4161`.

In production kernels, nobody ever allocates `R(m)`. You precompute `cos` and `sin` caches of shape `[T_max, d_k]` and run two fused elementwise ops (the standard `rotate_half` pattern):

```python
def apply_rope(x, cos, sin):          # x: [B, H, T, d_k]
    x1, x2 = x[..., :d_k//2], x[..., d_k//2:]
    rotated = torch.cat((-x2, x1), dim=-1)
    return (x * cos) + (rotated * sin)
```

### 3.2 Multi-Speed Analog Clock Hands & Base Frequency `θ`

Why use `d_k / 2` different frequencies instead of one? Picture a **64-hand analog clock** (`d_k = 128`). Pair `i` spins at geometric angular frequency:

```text
  θ_i = base ^ (-2i / d_k),     for i = 0, 1, ..., d_k/2 - 1
```

Each hand tracks distance at a different scale—the exact way seconds, minutes, and hours track time:

```text
  Pair i   Clock Hand   Wavelength (2π/θ_i)   What Attention Reads
  ------------------------------------------------------------------
  i = 0    Second hand  ~6.3 tokens           Local syntax, bigrams
  i = 32   Minute hand  ~600 - 20k tokens     Clauses, paragraphs
  i = 63   Hour hand    ~54k - 49M tokens     Document / repo scope
```

- **Fast hands (`i ≈ 0`, `θ ≈ 1.0`)** complete a full `360°` revolution every `6.28` tokens. They give razor-sharp resolution for adjacent word order, then decorrelate at long distances.
- **Slow hands (`i ≈ d_k/2 - 1`, `θ ≈ 1 / base`)** barely tick per token. They stay smoothly aligned across tens of thousands of tokens so distant heads can still retrieve facts from page 1.

**Base frequency `θ` scaling (Adjusted Base Frequency — ABF):** Early RoPE models (RoFormer, Llama 1/2) inherited `base = 10,000` from the 2017 Transformer paper. Modern pretraining cranks `base` up natively before long-context stages—stretching the hour hand while leaving the fast second hand (`i = 0`) locked at `6.28` tokens:

| RoPE `base` (`θ`) | Fast (`i=0`) | Mid (`i=32`) | Slow (`i=63`, `d_k=128`) |
| :--- | :---: | :---: | :---: |
| **`10,000`** (Llama 2) | `6.3` tok | `628` tok | `54.4k` tok |
| **`500,000`** (Llama 3/4) | `6.3` tok | `4.4k` tok | `2.56M` tok |
| **`1,000,000`** (Qwen3) | `6.3` tok | `6.3k` tok | `5.06M` tok |
| **`10,000,000`** (Qwen3.5) | `6.3` tok | `19.9k` tok | `48.8M` tok |

### 3.3 Long-Context Extension: PI, NTK-Aware, and YaRN

Suppose a model was pretrained at context length `L` (say `8k`) and you need to stretch it by factor `s = L' / L` (say `4×` to `32k`) without retraining from scratch. Every RoPE extension method remaps out-of-distribution rotation angles back into the trained range—they differ only in **which clock hands they slow down**:

```text
  Target: stretch 8k -> 32k (scale s = 4)

  PI (Position Interpolation): slow ALL hands by /4
    Fast hands   [##########] /4   <-- BLURS local word order!
    Mid hands    [##########] /4
    Slow hands   [##########] /4

  NTK-Aware / YaRN / Llama-3: slow ONLY hands that overflow
    Fast hands   [----------] x1   <-- cycled 1000x; keep sharp
    Mid hands    [#####.....] ramp <-- smooth wavelength blend
    Slow hands   [##########] /4   <-- only bands that overflow
```

- **Position Interpolation (PI):** Divide every position `m` by `s` (`m' = m / s`). Simple, but cramming adjacent tokens 4× closer on the fast second-hand blurs fine-grained syntax and requires fine-tuning to recover.
- **NTK-Aware Scaling:** Instead of scaling `m`, raise `base` by `s ^ (d_k / (d_k - 2))`. Because `θ_i` depends exponentially on `base`, fast pairs stay almost untouched while slow pairs stretch proportionally—often working even with zero fine-tuning.
- **YaRN (Yet another RoPE extensioN):** The production gold standard. YaRN measures how many full rotations pair `i` completes inside the original window `L` (`r_i = L / λ_i`, where `λ_i = 2π / θ_i`). Pairs with `r_i > beta_fast` (default `32`, fast hands) stay untouched; pairs with `r_i < beta_slow` (default `1`, slow hands that never finished one cycle) are scaled by `1/s`; everything in between ramps linearly. Crucially, YaRN adds an **attention temperature scaling factor** `√(1/t) ≈ 0.1 · ln(s) + 1` to counter softmax entropy flattening over long sequences:

```text
  YaRN wavelength partition (r_i = L / wavelength_i):
    r_i > 32  (beta_fast)  ->  keep 1x   (local syntax stays crisp)
    1 <= r_i <= 32         ->  linear ramp between 1x and 1/s
    r_i < 1   (beta_slow)  ->  scale 1/s (slow hands fit new window)
```
- **Llama-3 Scaling:** Meta's piecewise wavelength variant used in Llama 3.1/3.3/4—keeps high-frequency pairs untouched, divides low-frequency pairs by `factor`, and smoothly blends between `low_freq_factor` and `high_freq_factor` during continued pretraining.

| Method | What It Scales | Temp Scale? | Shipped In |
| :--- | :--- | :---: | :--- |
| **PI** | All pairs uniformly (`÷ s`) | No | Early Llama-2 forks |
| **NTK-Aware** | Raises `base` (implicit ramp) | No | Code Llama, zero-shot |
| **YaRN** | Wavelength ramp (`beta` cutoffs) | Yes (`mscale`) | DeepSeek-V3, Qwen3 |
| **Llama-3** | Piecewise wavelength (`÷ factor`) | No | Llama 3.1/3.3, Llama 4 |

### 3.4 Systems View: RoPE vs. the KV Cache

Where RoPE executes inside the attention block has massive inference consequences:

```text
  x -> W_Q -> Q --> [ RoPE(m) ] --+
                                  |-> Q_m · K_cacheᵀ -> Softmax
  x -> W_K -> K --> [ RoPE(m) ] --+-> [ Append to K Cache ]
                                        (Position-Coupled!)
  x -> W_V -> V ---------------------> [ Append to V Cache ]
                                        (Never Rotated!)
```

Two systems rules every serving engineer must internalize:

1. **Rotate `Q` and `K` only—never `V`.** Position governs *routing* (who attends to whom), not the *payload* retrieved. Rotating `V` would scramble semantic features before they hit the residual stream.
2. **Engines apply RoPE to `K` *before* writing to the KV cache.** Caching post-RoPE keys avoids re-rotating `T` cached keys on every decode step—saving memory bandwidth. The hidden cost: **every cached key vector is permanently stamped with its absolute position `n`**. You cannot freely slide or splice cached KV chunks to a new offset without undoing and re-applying the rotation delta (see Gotcha #2).

---

## 4. What Ships in Production (2025–2026)

Pure vanilla RoPE at `base = 10,000` is history. By 2025–2026, frontier open-weight models evolved RoPE along four distinct production axes:

| Model (2025–2026) | Positional Scheme | Base `θ` & Scaling | Max Context |
| :--- | :--- | :--- | :---: |
| **Llama 3.1 / 3.3** | Full RoPE (GQA) | `500k` + `llama3` (`×8`) | `128k` |
| **Gemma 3 (4B–27B)** | Dual-`θ` RoPE (`5:1` SWA) | `10k` local / `1M` global | `128k` |
| **DeepSeek-V3 / R1** | Decoupled RoPE in MLA | `10k` + YaRN (`×40`) | `128k–163k` |
| **Qwen3 / Qwen3-VL** | RoPE / Interleaved M-RoPE | `1M–10M` ABF + YaRN | `131k–1M` |
| **Llama 4 (Scout)** | **iRoPE** (`3:1` RoPE:NoPE) | `500k` + `llama3` + temp | `1M–10M` |
| **SmolLM3 / Kimi Lin** | Hybrid RoPE/Recurrent+NoPE | `NoPE` on global layers | `128k–1M` |

Let's unpack the four frontier architectural patterns behind that table:

- **Decoupled RoPE in MLA (DeepSeek-V3 / R1):** Multi-Head Latent Attention shrinks KV cache by storing a compressed latent `c_KV` and absorbing the up-projection matrix into `W_Q`. Standard RoPE breaks this because per-position rotations do not commute with matrix multiplication (`W_Q · R(n) · W_UK ≠ W_Q · W_UK · R(n)`). DeepSeek splits every `192`-dim key head into **`128` dims of NoPE content** (absorbed into the latent) + **`64` dims of shared RoPE** (`qk_rope_head_dim = 64`), scaled with `rope_theta = 10,000` and YaRN (`factor = 40`, `beta_fast = 32`, `beta_slow = 1` → `163,840` tokens):

```text
  DeepSeek-V3 Key Head (192 dims):
  +--------------------------------------+---------------------+
  | 128 dims: NoPE content (absorbed     | 64 dims: RoPE pos   |
  | into low-rank latent c_KV)           | (shared across H)   |
  +--------------------------------------+---------------------+
```

- **Dual-Theta Local/Global RoPE (Gemma 3):** Interleaves **5 local sliding-window layers** (`1024`-token span, `rope_local_base_freq = 10,000` for sharp local syntax) with **1 global full-attention layer** (`rope_theta = 1,000,000` for 128k range). Matching frequency base to each layer's receptive field slashes KV cache memory without degrading long-range recall.
- **NoPE & iRoPE Hybrids (Llama 4, SmolLM3, Kimi Linear):** Removing RoPE from global layers eliminates rotational distance decay entirely—letting causal masking or local/recurrent layers carry token ordering:

```text
  Llama 4 iRoPE Block (repeats x N):
    Layer 1: Chunked Attn (8,192 tok) + RoPE (base 500k)
    Layer 2: Chunked Attn (8,192 tok) + RoPE (base 500k)
    Layer 3: Chunked Attn (8,192 tok) + RoPE (base 500k)
    Layer 4: Full Global Attn + NoPE + Dynamic Temp Scaling
```

  - **Llama 4 iRoPE ("Interleaved / Infinite RoPE"):** Pairs every 4th global **NoPE** layer with inference-time **attention temperature tuning** (`floor_scale = 8192`) to keep softmax sharp up to `1M` (Maverick) and `10M` (Scout) tokens.
  - **SmolLM3** adopts the same `3:1` RoPE-to-NoPE layer cadence (`128k` via YaRN). **Kimi Linear** pushes further: 3 recurrent Kimi Delta Attention (KDA) layers track order implicitly, allowing all `1:3` full-attention MLA layers to run **100% NoPE** with zero RoPE hyperparameters.
- **Interleaved M-RoPE for Multimodal (Qwen2.5-VL / Qwen3-VL / Qwen3.5):** Images and videos live in 3D space `(Temporal, Height, Width)`, not 1D text lines. **M-RoPE** partitions the `64` rotary pairs of a `128`-dim head into three axes (e.g., `mrope_section = [24, 20, 20]` for `T, H, W`). Qwen2-VL grouped axes into contiguous chunks—starving spatial dims of high frequencies and temporal dims of low frequencies—so **Qwen3-VL and Qwen3.5** switched to **Interleaved M-RoPE**:

```text
  Legacy M-RoPE (Qwen2-VL):       [T T T ... | H H H ... | W W W ...]
  Interleaved M-RoPE (Qwen3-VL):  [T H W T H W T H W ... T T T]
                                   <-- all 3 axes get fast + slow -->
```

  Every axis spans the full frequency spectrum for long-video reasoning, and on pure text (`T = H = W = m`) M-RoPE gracefully collapses to standard 1D RoPE.

---

## 5. Trade-Offs & Production Gotchas

### Positional Encoding Comparison

| Scheme | Relative? | Extrapolation | 2026 Status |
| :--- | :---: | :--- | :--- |
| **Learned / Sinusoidal** | No | Fails at `T_max` | Legacy (GPT-2 / BERT) |
| **ALiBi** | Yes (bias) | Zero-shot, monotone | Retired (hurts retrieval) |
| **RoPE + ABF / YaRN** | Yes (exact) | Strong w/ scaling | **Universal workhorse** |
| **iRoPE / NoPE Hybrid** | Layer-split | Ultra-long (`1M–10M`) | **2025–2026 frontier** |

*(ALiBi subtracted a fixed distance penalty `-λ · |m - n|` from logits. It extrapolated easily in 2022, but a hard monotone recency bias actively fights long-range needle retrieval—so frontier labs retired it.)*

### Four Production Gotchas That Silently Break Systems

1. **FP16/BF16 rotation precision collapse at long contexts.** BF16 carries only **7 mantissa bits**. At `m = 32,768`, BF16's minimum representable step (ULP) jumps to **`256`**—meaning 256 consecutive tokens collapse onto the exact same position value (at `m = 131,072`, BF16 jumps by `1,024`, while **FP16 overflows `65,504` to `Inf`/`NaN`**). **Rule:** always compute inverse frequencies, `m · θ_i`, and `cos/sin` tables in **FP32**, casting back only after applying the rotation:

```python
# Always compute RoPE angles and trig tables in FP32
with torch.autocast(device_type="cuda", enabled=False):
    freqs = torch.outer(pos.float(), inv_freq.float())
    cos, sin = freqs.cos(), freqs.sin()
q_rot = apply_rope(q.float(), cos, sin).to(q.dtype)
```
2. **Post-RoPE KV caching breaks non-prefix cache reuse.** Prefix caching (vLLM Automatic Prefix Caching, SGLang RadixAttention) hits 100% cache reuse when two requests share identical leading tokens `0..p`. But if you splice a cached RAG document into position `2,400` that was originally cached at position `500`, its stored post-RoPE keys carry stale `R(500 + k)` phases. Fixing this requires either caching **pre-RoPE keys** (re-rotating on read), applying a relative shift `R(Δ)` on load, or position-independent caching schemes.
3. **Attention sinks & sliding-window RoPE eviction.** In streaming inference (StreamingLLM), evicting middle tokens from a fixed-size KV cache while pinning the first ~4 "attention sink" tokens creates a massive position jump if raw indices are kept. Streaming engines must assign **contiguous cache-relative positions** (re-rotating keys smoothly or caching pre-RoPE `K`) so RoPE never sees an artificial gap across evicted tokens.
4. **Forgetting YaRN's attention temperature (`mscale`).** Extending context via YaRN without applying its logit scaling (`1 / t`, implemented by scaling `Q` and `K` by `√(1/t) ≈ 0.1 · ln(s) + 1`) flattens attention distributions at long lengths. Custom FlashAttention / Triton serving wrappers frequently drop `mscale` from `rope_scaling` configs—silently tanking long-context needle recall while passing every short-context unit test.

---

## 6. 60-Second Cheat Sheet

- **Root problem:** Self-attention is permutation-equivariant (`Attn(P · X) = P · Attn(X)`). Learned absolute tables crash past `T_max`; additive layer-0 encodings fade across depth.
- **RoPE core trick:** Rotate `Q` and `K` 2D coordinate pairs by `m · θ_i` and `n · θ_i` inside every attention layer (never `V`). Orthogonality (`R(m)ᵀ · R(n) = R(n - m)`) cancels absolute positions so scores depend strictly on relative offset `n - m`.
- **Clock-hands spectrum:** `θ_i = base ^ (-2i / d_k)` gives fast hands (local syntax, locked at `6.3` tokens) and slow hands (global structure). Modern models raise `base` natively (`500k–10M` ABF) before stacking **YaRN** or **Llama-3** wavelength scaling.
- **KV-cache coupling:** Post-RoPE `K` caching saves decode FLOPs/bandwidth but permanently binds cached keys to their absolute position indices—breaking arbitrary mid-prompt chunk splicing unless keys are un-rotated or cached pre-RoPE.
- **2025–2026 frontier:** DeepSeek-V3 decouples `64`-dim RoPE from `128`-dim NoPE MLA latents; Gemma 3 uses dual-`θ` (`10k` local / `1M` global); Llama 4 (`iRoPE`), SmolLM3, and Kimi Linear drop RoPE on global layers (**NoPE**) for `1M–10M` scale; Qwen3-VL / Qwen3.5 interleave 3D `(T, H, W)` axes via **Interleaved M-RoPE**.
- **Non-negotiable kernel rule:** Always compute RoPE angles and `cos/sin` tables in **FP32** (BF16 ULP hits `256` at `32k`; FP16 overflows at `65.5k`), and verify `mscale` when serving YaRN-extended checkpoints.

---

**Previous:** [03. The Transformer Block End-to-End](03-the-transformer-block-end-to-end.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [05. The Training Loop, Loss & Backprop](05-training-loop-loss-and-backprop.md)
