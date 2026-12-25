[← LLM Engineering Index](../README.md) · Chapter 06 of 44 · Track: Modern Architectures

# 06. Attention Variants: MHA, MQA, GQA & MLA

> **Modern attention variants are not about making Transformers smarter—they are a hardware systems workaround disguised as an architecture choice. Every token you decode forces the GPU to stream the entire KV cache across HBM, so shrinking that working set is the highest-leverage move in LLM serving.**

---

## 1. The Engineering Problem

In Track 01, we built a working Transformer around standard **Multi-Head Attention (MHA)**. During training and prompt **prefill**, MHA behaves like a textbook GPU workload: you project and score all `T` tokens at once via large matrix multiplies (`GEMMs`), saturating Tensor Cores cleanly.

The moment you switch to autoregressive **decode**—generating one token per forward pass—MHA hits a brick wall. To generate token `t+1`, its query must attend over the keys and values of every past token `1..t`. Recomputing them from scratch on every step would cost `O(T²)` work per generated token, so serving engines memoize them in GPU HBM as the **KV cache**.

That cache breaks production serving in two compounding ways:

- **The VRAM capacity cliff.** Take a standard 70B-class model (`L = 80` layers, `h = 64` heads, `d_k = 128`, BF16 = `2` bytes) running full MHA at a 128K context (`131,072` tokens). Every single token deposits `2 · 80 · 64 · 128 · 2 = 2.50 MiB` into HBM. One lone user at 128K context consumes **320 GiB of KV cache**—more than double the 140 GB BF16 model weights, and 4× the memory of an 80 GB H100. Serve 16 concurrent users at 32K context, and you need **1.28 TiB** just for cache.
- **The HBM bandwidth wall (arithmetic intensity ≈ 1).** Capacity isn't even the dominant limit—memory bandwidth is. On *every* decode step, the GPU must haul the entire KV cache from HBM into on-chip SRAM just to score *one* new query vector against it. For each cached BF16 element (2 bytes), MHA executes one multiply and one add (2 FLOPs):
  - Attention FLOPs per cached token per head: `4 · d_k` FLOPs (dot product `q·k` + weighted sum `w·v`).
  - HBM bytes read per cached token per head: `4 · d_k` bytes (2 bytes/elem for both `K` and `V`).
  - **Arithmetic intensity = `4·d_k / 4·d_k = 1.0 FLOP/byte`.**

Compare `1.0 FLOP/byte` to an NVIDIA H100 SXM5: `989 TFLOP/s` of BF16 Tensor Core compute divided by `3.35 TB/s` of HBM3 bandwidth yields a hardware ridge point of **~295 FLOPs/byte**. Under MHA decode, **99.6% of your GPU sits idle** stalled on memory loads:

```text
  Prefill (T tokens at once)      Decode (1 token over T cached)
  ==========================      ==============================
  Compute-bound GEMMs             HBM-bandwidth-bound GEMVs
  Intensity: ~100-500+ FLOP/B     Intensity: ~1.0 FLOP/B (MHA)
  GPU Tensor Cores: ~70-90%       GPU Tensor Cores: < 0.4%

  70B MHA @ 128K (320 GiB KV):
    Time to stream KV @ 3.35 TB/s  ~ 102 ms / token (< 10 tok/s!)
    (and that is BEFORE reading 140 GB of model weights!)
```

Every attention architecture invented since 2019—**MQA**, **GQA**, and DeepSeek's **MLA**—attacks this exact hardware bottleneck: **shrink the KV bytes stored and streamed per token without lobotomizing attention quality.**

---

## 2. The Mental Model in One Picture

Notice the one invariant every variant refuses to touch: **all `h` query heads stay intact**. Mechanistic interpretability shows that query-head diversity is where attention specialization lives (induction heads, syntax routers, retrieval heads). Queries are computed fresh at step `t+1` and immediately discarded—they cost zero KV cache.

All four variants differ strictly in **what they write to HBM per token per layer**:

```text
  Q Heads (h = 8)   -->   What gets cached in HBM per token/layer
  ==================================================================

  1. MHA (2017)          q1  q2  q3  q4  q5  q6  q7  q8
                         |   |   |   |   |   |   |   |
     1 KV per Q head    kv1 kv2 kv3 kv4 kv5 kv6 kv7 kv8   [2*h*d_k]

  2. MQA (2019)          q1  q2  q3  q4  q5  q6  q7  q8
                         +---+---+---+---|---+---+---+
     1 KV for ALL Qs                    kv1               [2*1*d_k]

  3. GQA (2023)          q1  q2  q3  q4  q5  q6  q7  q8
                         +--|--+ +--|--+ +--|--+ +--|--+
     g KV groups (g=4)     kv1     kv2     kv3     kv4    [2*g*d_k]

  4. MLA (2024-26)       q1  q2  q3  q4  q5  q6  q7  q8
                          \   \   \  |  |  /   /   /
     Joint latent +     [  c_KV (512)  |  k_R (64)  ]     [d_c+d_R]
     RoPE carrier       (each Q absorbs W_UK/W_UV at decode)
```

Read that diagram from top to bottom as an engineering timeline:
- **MHA → MQA:** Brute-force sharing. Cuts KV bytes `h×`, but collapses every K/V subspace into one and degrades quality and training stability.
- **MQA → GQA:** Pragmatic equilibrium. Groups of `h/g` queries share one K/V head, recovering ~99% of MHA quality while keeping most of MQA's memory win.
- **GQA → MLA:** Information-theoretic leap. Rather than dropping K/V heads, **compress** them into a single low-rank latent `c_KV` and let linear algebra reconstruct per-head interactions at decode time.

---

## 3. How It Actually Works

### 3.1 The Exact KV-Cache Bytes Formula (Worked BF16 Math)

For MHA, MQA, and GQA, the exact KV cache footprint across batch size `B`, sequence length `T`, `L` layers, `g` distinct KV heads, head dimension `d_k`, and `b` bytes per element (`2` for BF16, `1` for FP8) is:

```text
  KV_bytes (MHA/GQA/MQA) = 2 * B * T * L * g * d_k * b
                           |               |
                           K and V         MHA: g = h
                                           GQA: 1 < g < h
                                           MQA: g = 1

  KV_bytes (MLA)         = B * T * L * (d_c + d_R) * b
                           (NO factor of 2: c_KV feeds BOTH K and V)
```

Plug in a **70B-class model** (`L = 80`, `h = 64`, `d_k = 128`, BF16 `b = 2`) for **one sequence at 128K context (`T = 131,072`)**:

| Variant | Elems / tok / layer | Bytes / tok (80L) | 128K Cache (B=1) |
| :--- | :--- | :--- | :--- |
| **MHA (`g=64`)** | `2 · 64 · 128 = 16,384` | `2.50 MiB` | **320.0 GiB** (`1×`) |
| **GQA-8 (`g=8`)** | `2 · 8 · 128 = 2,048` | `320 KiB` | **40.0 GiB** (`8×` cut) |
| **MLA (`512+64`)** | `512 + 64 = 576` | `90 KiB` | **11.25 GiB** (`28.4×` cut) |
| **MQA (`g=1`)** | `2 · 1 · 128 = 256` | `40 KiB` | **5.0 GiB** (`64×` cut) |

Now run the same calculation on **DeepSeek-V3's actual 671B-parameter config** (`L = 61`, `h = 128`, `d_c = 512`, `d_R = 64`):
- **BF16 MLA bytes per token:** `61 · 576 · 2 = 70,272 bytes ≈ 68.6 KiB/token`.
- **128K context (`B = 1`):** **8.58 GiB** in BF16—or **4.29 GiB** with an FP8 KV cache.
- **Batch concurrency impact (`B = 32` users @ 32K context, BF16):** A 70B MHA model needs **2.50 TiB** of KV cache; 70B GQA-8 needs **320 GiB**; 671B DeepSeek-V3 MLA needs just **68.6 GiB**. A model with nearly **10× more parameters** uses **4.7× less KV memory** than a 70B dense GQA model.

### 3.2 MQA vs. GQA: Why `g = 8` Won Dense Models

In **MQA** (Shazeer, 2019), `W_Q` stays `[d, h · d_k]` while `W_K` and `W_V` collapse to `[d, d_k]`. During attention, the lone K and V tensors broadcast across all `h` query heads inside SRAM. You slash HBM traffic `h×` and raise decode arithmetic intensity from `1` to `h` FLOPs/byte—*but* forcing 64 or 128 diverse query heads to pull from a single key/value subspace introduces a hard representational ceiling and causes training loss spikes at scale.

**GQA** (Ainslie et al., 2023) turns head sharing into a tunable knob: keep `g` KV heads (`W_K, W_V` of shape `[d, g · d_k]`) and assign a group of `r = h / g` query heads to each KV head. Watch what happens on one decode step in SRAM:

```text
  GQA-8 decode step (1 KV head loaded from HBM -> reused 8x in SRAM)

  HBM read: 1 x (k_g, v_g)  [4*d_k bytes]
                 |
                 +---> scored by q_1, q_2, ..., q_8  [8 * 4*d_k FLOPs]
                 |
  Result: 8x less HBM traffic, 8x higher intensity (8 FLOP/B)
```

Notice the hardware magic: **GQA does the exact same attention FLOPs as MHA, yet runs up to `r×` faster during decode** because decode latency is governed by HBM bytes moved, not FLOPs executed.

Empirically, the quality-vs-`g` curve flattens early: going from `g = 64 → 8` loses virtually zero quality while capturing **87.5% of MQA's maximum possible memory reduction**. Pushing further from `g = 8 → 1` chases the final 12.5% of savings while absorbing almost the entire quality and stability penalty. That is why dense model families pin `g = 8` (occasionally `4`) even as query head counts scale from 32 to 128.

### 3.3 DeepSeek's MLA: The Three-Part Engine

GQA shrinks the cache by **storing fewer heads** (a coarse structural cut). **Multi-Head Latent Attention (MLA)**—pioneered in DeepSeek-V2 (2024) and scaled across DeepSeek-V3, R1, and V3.2—shrinks the cache by **low-rank compression**, storing a compact latent vector from which every head retains its *own* distinct K and V projection.

MLA works because three mathematical pieces interlock cleanly. Remove any one of them and the speedup evaporates.

#### Part 1: Low-Rank Joint KV Compression (`c_KV`)

Instead of projecting token hidden state `h_t` (`R^d`, with `d = 7168` in DeepSeek-V3) straight into `128` keys and `128` values, MLA compresses `h_t` through a shared down-projection `W_DKV` (`[7168, 512]`):

```text
  c_KV,t = h_t · W_DKV           [1, 512]   <-- CACHED IN HBM
  k_C,i  = c_KV,t · W_UK,i       [1, 128]   (per head i, content K)
  v_C,i  = c_KV,t · W_UV,i       [1, 128]   (per head i, content V)
```

Notice there is **no factor of 2**: the same `512`-dim latent `c_KV,t` generates *both* keys and values for all 128 heads. (DeepSeek-V3 also down-projects queries via `c_Q = h_t · W_DQ` with `d_q = 1536` to cut training activation memory, though queries are never KV-cached.)

#### Part 2: Matrix Absorption at Decode (`W_Q · W_UKᵀ` and `W_UV · W_O`)

An obvious objection arises immediately: if you expand `c_KV` back into `128` full keys and `128` full values for all `T` past tokens during decode, you blow up memory traffic back to 128-head MHA!

MLA **never materializes per-head `K` or `V` during decode**. Instead, it uses matrix multiplication associativity to move the up-projection matrices *off* the `T`-token KV cache and *onto* the single incoming query token. Look at the content logit for head `i` between decode query `q_C,i` (`[1, 128]`) and past latent `c_KV,j` (`[1, 512]`):

```text
  Naive (materializes K for all T tokens -- BAD at decode):
    score_C(t, j) = q_C,i · (c_KV,j · W_UK,i)ᵀ

  Absorbed (re-associate -- NEVER materializes K!):
    score_C(t, j) = (q_C,i · W_UK,iᵀ) · c_KV,jᵀ
                    \_______________/
                     q_abs,i in R^512   (computed ONCE per step!)
```

You project the single decode query `q_C,i` once through `W_UK,iᵀ` (`128 → 512`), or fuse `W_UQ,i · W_UK,iᵀ` ahead of time into a single weight tensor. Then all 128 absorbed query heads dot *directly* against the cached `C_KV` matrix (`[T, 512]`).

The exact same absorption eliminates materializing `V`:

```text
  Naive:     out_i = (attn_w_i · (C_KV · W_UV,i)) · W_O,i
  Absorbed:  out_i = (attn_w_i · C_KV) · (W_UV,i · W_O,i)
                     \_______________/
                      1 vector in R^512 (weighted sum of latents)
```

You take the softmax-weighted sum directly over the cached `C_KV` vectors (`[1, T] · [T, 512] → [1, 512]`), and only multiply that **one** resulting vector by `W_UV,i` and `W_O,i`.

**The hardware payoff:** at decode time, absorbed MLA executes mathematically as **MQA with `g = 1` wide KV head (`512` dims)** shared across all `128` query heads. Every cached latent fetched from HBM is reused `128×` in SRAM—pushing decode arithmetic intensity toward `~128 FLOPs/byte` while preserving 128 distinct per-head K/V subspaces!

#### Part 3: Decoupled RoPE (Why Standard RoPE Breaks Absorption)

Now try applying standard RoPE (Chapter 04) to `q_C,i` and `k_C,i` and watch absorption shatter:

```text
  With standard RoPE (R_t at pos t, R_j at pos j):

    score(t, j) = (q_C,i · R_t) · (c_KV,j · W_UK,i · R_j)ᵀ
                =  q_C,i · [ R_t · R_jᵀ ] · W_UK,iᵀ · c_KV,jᵀ
                           \____________/
                   Position matrix R_{t-j} sits in the middle!
```

Because `R_{t-j}` depends on each cached token's position `j` and **does not commute** with the dense learned matrix `W_UK,iᵀ`, you cannot slide `W_UK,iᵀ` across `R_{t-j}` to fold it into `q_C,i`. Standard RoPE forces you to decompress and rotate every past key at every decode step—completely destroying MLA.

DeepSeek's surgical fix is **Decoupled RoPE**—partition every query and key into an unrotated content slice (`NoPE`) and a tiny rotated positional slice (`RoPE`):

```text
  Token h_t [7168]
     |
     +--> W_DKV -> c_KV [512]           (NoPE: feeds K_C & V_C)
     |
     +--> W_KR  -> RoPE -> k_R [64]     (1 shared RoPE key, MQA)
                             |
  Cached per tok/layer = [ c_KV (512) | k_R (64) ] = 576 floats
```

Each query head `i` computes its absorbed content query `q_abs,i` (`512` dims) and its own rotated positional query `q_R,i,t` (`64` dims). Because dot products distribute cleanly over concatenated vectors:

```text
  score(t, j) = (q_abs,i · c_KV,jᵀ) + (q_R,i,t · k_R,jᵀ)
                \_________________/   \________________/
                content (absorbed)    position (RoPE 64d)
```

Content absorption stays 100% intact, relative position tracking stays sharp, and total cache cost is just `512 + 64 = 576` floats per token per layer.

### 3.4 MLA's Dual-Mode Execution Path (Prefill vs. Decode)

Because weight absorption changes tensor shapes, production inference engines run MLA in **two distinct modes** depending on phase:

```text
  PREFILL (Compute-bound, large T)   DECODE (HBM-bound, 1 token)
  ================================   ===========================
  c_KV [T, 512]                      c_KV [T, 512] (stays in HBM)
    |                                  |
    v  expand W_UK, W_UV               |  NO expansion of K or V!
  K [h, T, 192], V [h, T, 128]         |  Absorb W_UK into q_C -> 512d
    |                                  v
    v  Standard FlashAttention       FlashMLA MQA over [T, 576]
  Discard K, V; cache [c_KV | k_R]   Project single out [512] via W_UV
```

Why switch? During prefill, dotting `[T, 512]` against `[T, 512]` costs **4× more FLOPs** than dotting standard `128`-dim heads. Unabsorbing during prefill keeps Tensor Cores flying, while discarding the materialized `K, V` immediately ensures only `576` floats per token ever land in HBM. During decode, flipping to absorbed MQA mode eliminates HBM bottlenecks completely.

One bonus systems trick: you do not always have to train these variants from scratch. **GQA uptraining** initializes `g` KV heads by mean-pooling groups of MHA heads and continuing training for ~5% of the compute budget. Similarly, **TransMLA** (2025) uses low-rank SVD decomposition to convert existing pretrained GQA checkpoints into MLA with minimal fine-tuning—bridging legacy dense models onto MLA serving stacks.

---

## 4. What Ships in Production (2025–2026)

By 2026, standard MHA is effectively gone from frontier LLMs. Production architectures split cleanly between **GQA** (the default for dense models and mid-size MoEs) and **MLA** (the standard for ultra-scale MoEs optimizing 128K+ concurrency):

| Model (2025–2026) | Attention | Config (`Q / KV` or Latent) | KV Elems/Tok/L |
| :--- | :--- | :--- | :--- |
| **Llama 3.1 70B / 405B** | GQA | `64/8` (`8:1`) · `128/8` (`16:1`) | `2,048` |
| **Llama 4 Scout / Maverick** | GQA + iRoPE | `40 Q / 8 KV` (`5:1`, `d_k=128`) | `2,048` |
| **Qwen3-32B / 235B-A22B** | GQA + QK-Norm | `64/8` (`8:1`) · `64/4` (`16:1`) | `2,048` / `1,024` |
| **Mistral Small 3.1 / Large 2** | GQA | `32/8` (`4:1`) · `96/8` (`12:1`) | `2,048` |
| **Gemma 3 27B** | GQA + 5:1 SWA | `32 Q / 16 KV` (`2:1`, `d_k=128`) | `4,096` (global) |
| **GLM-4.5 (355B MoE)** | GQA | `96 Q / 8 KV` (`12:1`, `L=92`) | `2,048` |
| **DeepSeek-V3 / R1 / V3.2** | **MLA** (+ DSA) | `128 Q`, `d_c=512`, `d_R=64` | **`576`** |
| **Kimi K2 / GLM-5** | **MLA** | `64 Q`, `d_c=512`, `d_R=64` | **`576`** |

Four architectural patterns dominate 2025–2026 deployments:

- **MLA jumped from a DeepSeek signature to an industry standard.** Moonshot's **Kimi K2** (1T MoE, `64 Q`, `L = 61`) and Zhipu's **GLM-5** (`64 Q`, `L = 78`, migrating off GLM-4.5's GQA) both ship the exact `d_c = 512, d_R = 64` MLA recipe. Dedicated **FlashMLA** kernels are first-class citizens in vLLM, SGLang, and FlashInfer, and **TransMLA** lets teams post-convert pretrained GQA weights into MLA.
- **MLA + DeepSeek Sparse Attention (DSA) in DeepSeek-V3.2.** MLA shrinks *bytes per token*; **DSA** shrinks *tokens read per step*. Instantiated directly inside MLA's MQA decode mode, DeepSeek-V3.2 runs a lightweight **Lightning Indexer** to score all past tokens and restricts heavy MLA attention to only the **top-2,048** tokens—dropping attention complexity from `O(T²)` to `O(T · k)`.
- **MLA + FP8 KV cache stacking.** Production DeepSeek-V3/V3.2 inference engines quantize the `576`-dim MLA cache to FP8, cutting a 128K single-user cache from `8.58 GiB` down to `4.29 GiB` and roughly doubling max decode batch size on H100/H200/B200 clusters.
- **GQA + hybrid sliding windows / linear layers.** Gemma 3 affords a generous `2:1` GQA ratio (`16 KV` heads) because **5 of every 6 layers** use 1,024-token sliding-window attention with constant-size KV cache—an orthogonal lever covered in Chapter 09.

---

## 5. Trade-Offs & Production Gotchas

| Variant | Cache / Tok / L | Decode Intensity | Quality & Serving Notes |
| :--- | :--- | :--- | :--- |
| **MHA** | `2 · h · d_k` | `1` FLOP/B | Baseline quality; dead at long context |
| **MQA** | `2 · d_k` | `h` FLOP/B | Tiny cache; quality & stability drop |
| **GQA** | `2 · g · d_k` | `h/g` FLOP/B | ≈ MHA (`g≥4`); simple, universal default |
| **MLA** | `d_c + d_R` | `~h` FLOP/B | ≥ MHA quality; dual-mode kernels needed |

Knowing the formulas is table stakes; these four production gotchas actually break serving clusters:

1. **The Tensor Parallelism (TP) sharding wall (`TP > n_kv_heads`).** Under Tensor Parallelism, attention heads are split across `TP` GPUs. If you deploy **Qwen3-235B** (`g = 4` KV heads) at `TP = 8`—or **Llama 3 70B** (`g = 8`) at `TP = 16`—there are fewer KV heads than GPUs. Serving engines must **duplicate KV heads across ranks**, wasting `2×` HBM capacity and bandwidth for zero throughput gain! MLA hits an even sharper version of this wall: its single shared `576`-dim latent must be duplicated across *every* TP rank. That is why DeepSeek avoids wide TP on attention altogether, running **Data Parallelism (DP) for attention** paired with Wide Expert Parallelism (EP) for MoE.
2. **MLA's mandatory Prefill vs. Decode mode switch.** Weight absorption is a massive win during memory-bound decode, *but a performance trap during compute-bound prefill*. Absorbed attention computes `Q · C_KVᵀ` in `d_c = 512` dims instead of `d_nope = 128` dims—**4× more attention FLOPs**! Production engines (SGLang, vLLM, FlashMLA) therefore maintain **two separate kernels**:
   - **Prefill (unabsorbed MHA mode):** Decompress `K, V` (`128`-dim) on the fly inside FlashAttention for fast compute, then discard `K, V` and write only `c_KV + k_R` (`576` dims) to the KV cache.
   - **Decode (absorbed MQA mode):** Fold `W_UKᵀ` into `Q` and read `c_KV + k_R` directly. Note that for tiny batches and very short prompts (`T < 512`), projecting `Q` into `512` dims adds slight extra decode FLOPs before HBM bandwidth wins take over.
3. **KV-cache quantization bites MLA harder than GQA.** Quantizing GQA KV caches from BF16 → FP8 is nearly lossless (`2×` smaller), and INT4 works cleanly because GQA's `2,048+` dimensions carry redundancy. MLA's `512`-dim `c_KV` is *already* an information-dense bottleneck serving 128 heads. FP8 works well with per-token or block-wise scaling, but naive INT4 degrades MLA faster—and **never aggressively quantize `k_R` (the 64-dim RoPE slice)**, since small phase-angle rounding errors corrupt long-range attention scores.
4. **Contiguous prefix caching wins.** Because MLA stores each token's full layer state as one contiguous `576`-element slot (no separate K and V buffers across heads), PagedAttention block tables and RadixAttention prefix caches fit far more history per GiB of HBM—dramatically boosting cache hit rates on multi-turn agentic workloads.

---

## 6. 60-Second Cheat Sheet

- **Root cause:** Decode streams the entire KV cache from HBM on every token (`1.0 FLOP/byte` in MHA vs. H100's `~295 FLOPs/byte` ridge point). Cutting KV bytes directly unlocks both longer contexts and faster token generation.
- **Formulas to memorize:**
  - MHA / GQA / MQA: `2 · B · T · L · g · d_k · b` bytes (`70B @ 128K BF16`: `320 GiB` MHA → `40 GiB` GQA-8 → `5 GiB` MQA).
  - MLA: `B · T · L · (d_c + d_R) · b` bytes (no `2×` factor! `DeepSeek-V3 671B @ 128K`: `8.58 GiB` BF16, `4.29 GiB` FP8).
- **MHA → MQA → GQA:** Never share query heads. MQA (`g = 1`) loses quality/stability; **GQA (`g = 8` or `4`)** captures ~88% of the memory win at near-zero quality cost (Llama 3/4, Qwen3, Mistral, Gemma 3).
- **MLA's 3-part engine:**
  1. **Compress:** Cache one joint latent `c_KV` (`d_c = 512`) instead of per-head K/V.
  2. **Absorb:** Re-associate `W_UKᵀ` into `Q` and `W_UV` into `W_O` at decode so full K/V is never materialized—executing as `128×`-reused MQA over `c_KV`.
  3. **Decouple RoPE:** Standard RoPE traps position-dependent `R_{t-j}` between `Q` and `W_UKᵀ`, breaking absorption. Cache a separate shared `64`-dim RoPE key `k_R` alongside `c_KV`.
- **Production checklist:** Avoid `TP > g` KV duplication in GQA, run MLA unabsorbed in prefill / absorbed in decode, and stack orthogonal levers (MLA + DSA top-2048 sparsity + FP8 KV cache) for 2026 long-context serving.

---

**Previous:** [05. The Training Loop, Loss & Backprop](../01-foundations/05-training-loop-loss-and-backprop.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [07. Normalization, Activations & SwiGLU FFNs](07-normalization-activations-and-ffn.md)
