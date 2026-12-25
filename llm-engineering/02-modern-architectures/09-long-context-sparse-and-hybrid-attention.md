[← LLM Engineering Index](../README.md) · Chapter 09 of 44 · Track: Modern Architectures

# 09. Long Context, Sparse & Hybrid Linear/SSM Attention

> **Treat long-context attention as a database caching and indexing problem: dense attention runs a full table scan on every token, sliding windows act as fixed ring buffers, trainable sparse attention builds an inverted index with top-k block fetches, and linear/SSM hybrids maintain a fixed-size streaming sketch backed by periodic exact lookup layers.**

---

## 1. The Engineering Problem

In Chapter 08, Mixture of Experts decoupled FFN knowledge capacity from per-token FLOPs—making the MLP cheap even at trillion-parameter scale. That immediately exposed the remaining unscaled bottleneck in the Transformer: **dense self-attention**.

When sequence length `T` climbs from `4K` to `128K` or `1M` tokens, dense attention slams into three distinct walls:

- **Wall 1 — Prefill Compute (`O(T² · d)`):** Computing `Q · Kᵀ` and `A · V` scores every token pair. FlashAttention eliminates the `O(T²)` HBM matrix via SRAM tiling, but it does **not** remove a single FLOP. At `T = 4K`, attention is ~7% of a 70B model's prefill FLOPs; at `T = 128K`, it surges past ~70%; at `T = 1M`, it exceeds **95%**, costing ~2.9 × 10¹⁸ FLOPs (~50 minutes of sustained H100 BF16 compute for one prompt).
- **Wall 2 — Decode Memory & Bandwidth (`O(T)` KV Cache):** Generating each new token streams the entire KV cache from HBM. Even after Chapter 06's GQA compression (`8×` smaller than MHA), one `1M`-token sequence on an 80-layer, 70B-class model requires **~344 GB of BF16 KV cache**—forcing ~100 ms per token just to read HBM at 3.3 TB/s before batching a second user.
- **Wall 3 — Effective vs. Advertised Context:** Running `1M` tokens without an OOM error does not mean the model can *reason* across them. Two distinct failure modes kick in as `T` grows:
  - *RoPE angle overflow:* Slow RoPE frequency pairs see rotation angles far beyond their training range (e.g., `8×` OOD when stretching `4K → 32K`), corrupting long-range relative distance geometry.
  - *Softmax attention dilution:* Every key competes for a fixed probability mass of `1.0`. Jumping from `4K` to `128K` forces each head to suppress `32×` more distractors with the same learned logit scale, flattening attention toward a washed-out average.

As a result, passing a verbatim single-string **Needle-in-a-Haystack (NIAH)** test is merely a plumbing check. On multi-needle, aggregation, and multi-hop suites (**RULER**, **MRCR**, **LongBench Pro**), effective context routinely lands below half the advertised window, with recall sagging in the middle (**lost-in-the-middle** U-curve):

```text
  Prefill Attn Share & Effective Context Reality (70B-class Dense)
  ================================================================
  Context T    Attn % Prefill   GQA KV (BF16)   Recall by Depth
  ---------    --------------   -------------   ------------------
      4K          ~7% (FFN)        1.3 GB       Start (0%):   ████
     32K         ~38%             10.7 GB       Middle (50%): ██░░
    128K         ~71%             43.0 GB       End (100%):   ████
      1M         ~95% (Wall!)    344.0 GB       (Lost-in-middle U)
```

You cannot buy your way past all three walls with bigger GPUs alone. Breaking `O(T²)` prefill and `O(T)` decode requires changing *how* layers store, index, and query token history.

---

## 2. The Mental Model in One Picture

Between 2024 and 2026, frontier labs converged on three architectural weapons to replace pure dense attention. Picture how query token `t` reads a `1M`-token history under each design:

```text
  1. DENSE FULL ATTENTION       2. LOCAL / GLOBAL HYBRID
  (Full Table Scan)             (Ring Buffer + Periodic Full Scan)
  [█████████████████████]       L1..L5: [..........█████] w=1024
  O(T^2) prefill, O(T) KV       L6:     [███████████████] full
  Exact, melts at 1M            5:1 cuts KV & FLOPs ~80%

  3. TRAINABLE SPARSE (NSA/DSA) 4. HYBRID LINEAR/SSM + FULL
  (Inverted Index + Top-k)      (Streaming Sketch + Exact Lookup)
  Index: score all K (FP8)      L1..L3: S_t = a*S_{t-1} + err*k^T
  Fetch: [..██...██..███]       L4:     [███████████████] full
  Top-k=2048 -> O(T*k)          O(1) state on 75%+ of layers
```

Map every mechanism directly to familiar backend data-systems primitives:

| Attention Family | Backend Data-Systems Equivalent | Prefill | Decode State |
| :--- | :--- | :--- | :--- |
| **Dense Full** | Full table scan on every query | `O(T²)` | `O(T)` KV |
| **Local / Global** | Ring buffer + periodic full scan | `O(T·w + T²/r)` | `O(w + T/r)` |
| **Native Sparse** | Inverted index + top-k block fetch | `O(T·k)` | `O(T)` KV, `O(k)` read |
| **Linear / SSM** | Lossy streaming sketch + exact join | `O(T·d²)` | `O(1)` state + `O(T/r)` |

Notice the unifying 2025–2026 punchline: **pure approximations lose exact retrieval, so nobody ships them alone.** Every frontier long-context architecture pairs cheap majority layers (or a cheap index scout) with exact softmax lookup paths.

---

## 3. How It Actually Works

### 3.1 Weapon 1: Local / Sliding-Window & Chunked Hybrids

In **Sliding Window Attention (SWA)**, token `t` attends only to the trailing `w` tokens. Its KV cache becomes a fixed-size **ring buffer** of `w` entries per layer—old keys evict once they fall outside the window.

Naive eviction triggers a subtle failure: softmax requires weights to sum to `1.0`, so models dump unused attention mass onto the first few tokens (**attention sinks**). Evicting token 0 spikes perplexity immediately. Production stacks either pin initial sink tokens (**StreamingLLM**) or train a dedicated learnable per-head **sink logit** (an explicit "attend to nothing" denominator slot, as in OpenAI's GPT-OSS):

```text
  Rolling SWA KV Ring Buffer (Fixed O(w) Memory):
  [ s0 s1 s2 s3 | ... evicted ... | t_{t-w+1} ... t_{t-1} t_t ]
   |-- pinned --|                   |---- rolling window w ---|
```

Pure SWA stacks (like Mistral 7B's `w = 4096`) theoretically expand receptive fields across depth (`L × w`), but verbatim detail blurs across hops. The shipped production pattern **interleaves** cheap local layers with periodic global layers:

```text
  Gemma 3 (5:1 Local:Global)        Llama 4 iRoPE (3:1 Chunk:Global)
  ==========================        ================================
  L6: GLOBAL full (RoPE 1M)         L4: GLOBAL full (NoPE + temp)
  L5: Local SWA w=1024 (RoPE 10K)   L3: Chunked 8192 (RoPE)
  L4: Local SWA w=1024 (RoPE 10K)   L2: Chunked 8192 (RoPE)
  L3: Local SWA w=1024 (RoPE 10K)   L1: Chunked 8192 (RoPE)
  L2: Local SWA w=1024 (RoPE 10K)   (NoPE removes RoPE angle OOD ->
  L1: Local SWA w=1024 (RoPE 10K)    1M Maverick / 10M Scout)
```

- **Gemma 3 (`5:1` Local : Global):** Five SWA layers (`w = 1024`, RoPE base `10K`) per global layer (RoPE base `1M`). Only 1 in 6 layers pays growing KV cache and quadratic prefill, supporting `128K` context with ~80% less KV memory.
- **Llama 4 (`3:1` iRoPE):** Three **chunked attention** layers restricted to non-overlapping `8,192`-token blocks with RoPE, followed by one global **NoPE** (No Positional Encoding) layer. To fight attention dilution at `1M–10M` tokens, Llama 4 scales global query logits at inference time (`s_t ≈ 1 + β · log(t / c)`), re-sharpening softmax without retraining.

### 3.2 Weapon 2: Trainable Native Sparse Attention (2025–2026 Breakthrough)

Fixed masks decide *where* to look before reading the prompt. If a critical schema definition sits 90K tokens back, a local window misses it entirely. Post-hoc sparse masks applied to dense checkpoints also degrade reasoning because the weights never learned to route sparsely.

In 2025, frontier labs cracked **natively trainable, hardware-aligned sparse attention**:

- **DeepSeek Native Sparse Attention (NSA, Feb 2025):** Combines **three parallel branches** via learned per-head gates, trained end-to-end on blockwise Triton kernels:
  1. *Compressed branch:* Packs contiguous token blocks (`l = 32`, stride `d = 16`) through a learnable MLP into coarse global summaries.
  2. *Selected branch:* Dynamically scores blocks and fetches the **top-`n = 16` fine blocks** of size `l' = 64` tokens (`1,024` tokens of sharp detail). All query heads inside a GQA group share the same selected blocks so one coalesced HBM read feeds the entire group.
  3. *Sliding-window branch:* Exact local attention over the latest `w = 512` tokens.

```text
  DeepSeek NSA: 3 Hardware-Aligned Branches -> Learned Gate Merge
  ===============================================================
  q_t --+--> [Compressed: blk 32, str 16] --(* g_cmp)--+
        +--> [Selected:   top-16 x 64tok] --(* g_slc)--+--> (+) -> o_t
        +--> [Local SWA:  last w = 512  ] --(* g_win)--+
```

- **DeepSeek-V3.2 DeepSeek Sparse Attention (DSA):** Simplifies NSA's three branches directly on top of **MLA** (Chapter 06). Before main attention runs, an ultra-cheap **Lightning Indexer** (low-head-count FP8 dot products with ReLU activation) scores past tokens and nominates only the **top-2,048 KV entries** (`1.6%` of a `128K` window). Full exact FlashMLA attention then runs solely over those `2,048` winners:

```python
# Conceptual DeepSeek-V3.2 DSA (Lightning Indexer + Top-k MLA)
# q_idx: [T, H_i, d_i], k_idx: [T, d_i] (quantized to FP8)
scores = torch.relu(q_idx @ k_idx.T)           # fast FP8 scout
index_score = (w_idx * scores).sum(dim=1)      # [T, T] causal mask
_, topk_idx = torch.topk(index_score, k=2048)  # 1.6% of 128K ctx

# Gather compressed MLA latents only for top-2048 winners
kv_sparse = kv_latent_cache[topk_idx]          # [T, 2048, d_c]
out = flash_mla_sparse(q_mla, kv_sparse)       # O(T * 2048) exact
```

DeepSeek trains DSA in two stages from a dense checkpoint: first freeze the backbone and train the Lightning Indexer via **KL-divergence loss** to mimic dense attention distributions; then unfreeze and continue sparse training end-to-end. The result matches dense V3.1 reasoning quality while cutting long-context serving cost by **~50%+**.

- **Moonshot MoBA (Mixture of Block Attention):** Applies MoE routing directly to KV blocks under a "less structure" principle—partitioning context into fixed blocks, summarizing each block with a parameter-free mean-pooled key vector, and letting each query route to its **top-k blocks** plus the current block. Because routing adds zero new parameters, MoBA transitions smoothly between full and sparse layers inside existing Transformer stacks.

### 3.3 Weapon 3: Hybrid Linear / SSM + Full Attention Stacks

Sparse attention still stores an `O(T)` KV cache and computes a sparse score matrix. **Linear attention** and **State-Space Models (SSMs)** remove the `T × T` matrix entirely via matrix-multiplication associativity.

Drop softmax for a moment: `(Q · Kᵀ) · V` builds a `T × T` matrix (`O(T² · d)`), whereas `Q · (Kᵀ · V)` collapses all history into a fixed `d × d` matrix (`O(T · d²)`):

```text
  Softmax Attention: (Q · K^T) · V      Linear / SSM: Q · (K^T · V)
  ================================      ===========================
  Score matrix:  T x T (128K x 128K)    State S_t:  d x d (128 x 128)
  Prefill cost:  O(T^2 * d)             Prefill:    O(T * d^2)
  Decode step:   O(T) HBM KV read       Decode:     O(1) state update
```

You can feel the associative payoff in 4 lines of arithmetic. Suppose a head has `d = 2` and `T = 100,000` tokens: `(Q · Kᵀ)` builds a `100,000 × 100,000` matrix (`10¹⁰` entries), whereas `(Kᵀ · V)` accumulates rank-1 outer products `k_t · v_tᵀ` into a single `2 × 2` matrix—independent of `T`. The catch: standard `exp(q · k)` in softmax cannot factor into `φ(q) · φ(k)`, so you drop softmax and replace it with a factorizable kernel or state-space recurrence.

Early 2020 linear transformers failed because additive updates (`S_t = S_{t-1} + k_t · v_tᵀ`) are **append-only**—the fixed state saturates with noise and cannot overwrite stale facts. The 2024–2026 linear/SSM lineage evolved in three clear steps:

- **Selective decay (Mamba-2, RWKV, GLA):** Add input-dependent forget gates (`S_t = α_t · S_{t-1} + k_t · v_tᵀ`) so the model can flush irrelevant history on topic shifts. **Mamba-2** formalizes this as **State-Space Duality (SSD)**, proving selective SSMs and structured linear attention are two views of the exact same matrix recurrence.
- **Error-correcting writes (DeltaNet → Gated DeltaNet / KDA):** Decay alone evicts uniformly; it cannot surgically *update* one key's value. Gated DeltaNet combines Mamba-style decay `α_t` with the **delta rule**: query what the state currently predicts for `k_t`, then write only the residual error:

```python
# Gated DeltaNet / KDA recurrent step (decode mode: O(1) memory!)
# S: [H, d_k, d_v] fixed state; alpha: forget gate; beta: write rate
pred_v = torch.einsum("hkv,hk->hv", S, k_t)     # what S recalls
err_v  = v_t - pred_v                           # residual to fix
S = alpha_t * S + beta_t * torch.einsum("hk,hv->hkv", k_t, err_v)
y_t = torch.einsum("hkv,hk->hv", S, q_t)        # readout from S
```

Trace what happens when key `k` previously mapped to `"port=8080"` and a later token updates it to `"port=9090"` (assuming unit-norm `k`, `α = 1`, `β = 1`):

```text
  Append-only Linear: S_new · k = 8080 + 9090 = corrupted blend!
  DeltaNet rule:      err = 9090 - 8080
                      S_new = S + k · (9090 - 8080)^T
                      S_new · k = 8080 + (9090 - 8080) = 9090 (clean!)
```

During **prefill and training**, running that loop sequentially over `T = 128K` tokens would starve GPU Tensor Cores. Both **Mamba-2** (via State-Space Duality, SSD) and **Gated DeltaNet / KDA** split the sequence into chunks (e.g., `64` tokens): intra-chunk interactions run as dense Tensor Core matmuls, while inter-chunk state transitions run as a short parallel scan—delivering `O(T)` FLOPs at near-FlashAttention hardware utilization.

**Why hybrids beat pure SSMs:** By the pigeonhole principle, compressing `1,000,000` arbitrary tokens into a fixed `d × d` state is **lossy**. Pure SSMs and linear RNNs degrade on exact associative recall ("repeat the 32-character UUID from page 4"). Interleaving **1 full-attention layer for every 3–7 linear/SSM layers** (or ~8% GQA layers) restores exact retrieval while slashing KV cache and decode HBM traffic by **75–90%**:

- **Qwen3-Next / Qwen3.5:** `3:1` ratio of **Gated DeltaNet** to gated full attention (`256K` native, `1M` via YaRN), delivering `>10×` decode speedups on long contexts.
- **Kimi Linear:** `3:1` ratio of **KDA** (Kimi Delta Attention, upgrading decay gates from per-head scalars to fine-grained per-channel vectors) to **NoPE MLA**, cutting KV cache by `75%` and boosting 1M-context decode throughput up to `6×`.
- **NVIDIA Nemotron-H / Nano v2:** Blends **Mamba-2** and FFN layers with only **~7–8% GQA** self-attention layers (`128K` context on a single GPU in Nano v2).
- **Jamba & MiniMax-01:** Pioneered large-scale hybrids—**Jamba** interleaved Mamba, Transformer, and MoE layers, while **MiniMax-01** (`456B / 45.9B` MoE, 80 layers) used **`7:1` Lightning Attention : Softmax** trained at `1M` and extrapolated to `4M`.

### 3.4 Concrete Math: 128K vs. 1M Cost Comparison

Take one sequence on an 80-layer, 70B-class model (`d = 8192`, `g = 8` GQA heads, `d_k = 128`, dense BF16 KV = `320 KiB/token`):

```text
  Config (80 layers, BF16)     KV @ 128K   KV @ 1M    Attn Prefill
  ========================     =========   =======    ============
  Dense GQA (all 80 full)       43.0 GB    344.0 GB   1.00x (T^2)
  5:1 Local/Global (w=1024)      7.5 GB     57.6 GB   ~0.17x
  3:1 Linear + Full GQA         10.8 GB*    86.0 GB*  ~0.25x
  3:1 Linear + NoPE MLA         ~1.6 GB*   ~12.5 GB*  ~0.25x
  DSA (MLA + top-2048)          ~6.4 GB    ~50.0 GB   ~0.03x @128K
  (*Linear adds ~MB fixed state; DSA reads only 2,048 KV/tok)
```

Notice the multiplicative compounding: **3:1 Linear + MLA** collapses a `1M`-token KV cache from **344 GB down to ~12.5 GB**—fitting on one 80 GB GPU with room for concurrent batching. Look at what that does to decode wall-clock latency on an H100 (`3.3 TB/s` HBM bandwidth) at `T = 1M`:

- **Dense GQA (`344 GB` KV):** `~104 ms/token` (~9.6 tok/s) just reading KV cache for `B = 1`—and requires 5+ GPUs before storing weights.
- **3:1 Linear + NoPE MLA (`~12.5 GB` KV):** `~3.8 ms/token` KV read (`~27×` less HBM traffic), freeing VRAM to run large continuous-batching queues.
- **DSA (`top-2048` on MLA):** Even though compressed KV latents stay resident in memory (`~50 GB`), decode only reads `2,048` selected entries per token (`~0.1 GB` read, `<0.1 ms` attention HBM time) plus the cheap FP8 Lightning Indexer scan.

### 3.5 Systems Side: Context Parallelism & Staged Mid-Training

Training at `128K–1M` tokens exceeds single-GPU activation memory even with hybrid layers. Two **Context Parallelism (CP)** algorithms shard the sequence across GPUs:

```text
  RING ATTENTION (P2P Ring)        ULYSSES (Seq <-> Head All2All)
  =========================        ==============================
  GPU0[T0] --K0,V0--> GPU1         GPU0[T0, all H] -> [all T, H0]
  GPU1[T1] --K1,V1--> GPU2         GPU1[T1, all H] -> [all T, H1]
  Overlap KV ring behind local FA  Local FA over full T, reverse
```

- **Ring Attention:** Shards sequence chunks across GPUs and rotates K/V blocks around a logical ring, overlapping P2P transfers behind local FlashAttention compute. Scales to arbitrary `CP` regardless of head count.
- **DeepSpeed Ulysses:** Runs an `All-to-All` transpose swapping sequence-sharding (`[T/CP, h]`) for head-sharding (`[T, h/CP]`), then executes standard FlashAttention locally across the full `T`. Lower communication overhead when `h ≥ CP`; frontier clusters combine both as **Unified Sequence Parallelism (USP)**.

Finally, labs never pretrain at `1M` from step 0—paying long-context overhead while the model is still learning grammar wastes massive compute. Production runs use **staged long-context mid-training**:

```text
  Staged Long-Context Mid-Training Pipeline
  =========================================
  Stage 1 (90% tok):  4K–8K   | Base RoPE 10K  | General web/code
  Stage 2 (Mid-PT):  32K–64K  | Bump base/YaRN | Long docs + repos
  Stage 3 (Extend): 128K–256K | CP (Ring/Uly.) | Multi-doc + books
  Stage 4 (Ultra):   1M–10M   | YaRN/NoPE temp | Synthetic needle/QA
```

Crucially, data quality decides effective context: concatenating unrelated short web pages teaches the model to ignore distant tokens, baking in attention dilution. Only training on genuinely long-range dependencies (repository-wide code, full books, multi-document synthesis) makes the extended window usable.

---

## 4. What Ships in Production (2025–2026)

| Model (Year) | Architecture Pattern | Context Window | Key Design Choice |
| :--- | :--- | :--- | :--- |
| **Gemma 3** (2025) | `5:1` SWA + Global | `128K` | `w=1024` (RoPE 10K) + Global (1M) |
| **Llama 4 Scout / Mav** (2025) | `3:1` Chunked + Global | `10M` / `1M` | `8K` RoPE chunks + Global NoPE |
| **DeepSeek-V3.2** (2025) | Native Sparse (DSA) | `128K` | FP8 Lightning Indexer, top-2048 MLA |
| **Moonshot MoBA** (2025) | Block-Sparse (MoBA) | `1M+` | MoE-style dynamic top-k KV blocks |
| **Qwen3-Next / 3.5** (25–26) | `3:1` Linear + Full | `256K` (`1M` YaRN) | Gated DeltaNet + gated full attn |
| **Kimi Linear** (2025) | `3:1` Linear + MLA | `1M` | Channel-wise KDA + NoPE MLA |
| **Nemotron-H / Nano v2** (25) | Mamba-2 + `~8%` GQA | `8K` → `128K` | Mamba-2 + FFN + minimal GQA |
| **MiniMax-01** (2025) | `7:1` Linear + Full | `1M` (`4M` inf) | Lightning Attn + Softmax, 456B MoE |

**Three clear takeaways from 2025–2026 deployments:**

- **3:1 is the empirical sweet spot for linear hybrids:** Qwen3-Next/3.5, Kimi Linear, and Llama 4 all converge on `~25%` global full-attention layers—enough to preserve multi-hop reasoning and needle recall while cutting KV cache by `75%`.
- **Sparse attention crossed into open frontier weights:** DeepSeek-V3.2 proved learned top-k selection on top of MLA matches dense reasoning quality at half the long-context serving cost, sparking cross-lab adoption (such as GLM-5 adopting DSA).
- **NoPE + local/linear positional bias is rising:** Both Llama 4 and Kimi Linear strip RoPE completely from global attention layers, delegating recency and order to chunked RoPE or recurrent decay gates so global layers extrapolate cleanly.

---

## 5. Trade-Offs & Production Gotchas

| Dimension | Local/Global Hybrid | Native Sparse (DSA/MoBA) | Linear/SSM Hybrid |
| :--- | :--- | :--- | :--- |
| **KV-Cache savings** | High (`75–83%`) | Low (stores KV, skips read) | Highest (`75–92%`) |
| **Exact recall @ 1M** | Strong (via global) | Strongest (adaptive top-k) | Good (gated by % full) |
| **Kernel complexity** | Lowest (std FA3/4) | High (custom sparse MLA) | High (chunkwise scan) |
| **Prefix caching** | Standard KV pages | Standard KV pages | Hard (opaque state!) |

**Five production gotchas that catch Senior SWEs off guard:**

- **Advertised context ≠ effective context:** A `10M` or `1M` badge only certifies the forward pass finishes without OOM. On hard multi-needle and aggregation suites (RULER, MRCR, Fiction.LiveBench), accuracy drops sharply well before the nominal limit, and **lost-in-the-middle** persists across every frontier family. Always evaluate at your actual payload depth, and place load-bearing instructions at the prompt edges.
- **Unstructured sparsity destroys GPU throughput:** Skipping random individual tokens kills HBM coalescing and starves Hopper/Blackwell Tensor Cores. Real wall-clock speedups require **block-level alignment** matching FlashAttention tile sizes (`64–128` tokens) and GQA head groups—which is why NSA shares block selection across GQA groups and DSA relies on custom FlashMLA kernels.
- **The SSM / linear state-capacity wall:** Fixed `d × d` states act like lossy sketches. On exact verbatim copy, large JSON diffing, or multi-UUID lookup across hundreds of thousands of tokens, pure SSMs collapse and overly aggressive hybrids (`<10%` full attention) lose recall fidelity compared to `3:1` or sparse full-attention stacks.
- **Prefix caching works completely differently on recurrent state vs. KV pages:** Standard KV caches (PagedAttention / RadixAttention) store append-only per-token pages that can be shared, branched, or rolled back at any token offset. A linear/SSM layer's recurrent state `S_t` is an **opaque folded accumulator**—you cannot roll `S_t` backward by 10 tokens or splice mid-block without checkpointing state snapshots at fixed boundaries:

```text
  KV Pages (RadixAttention)     Recurrent State (Mamba / DeltaNet)
  =========================     ==================================
  [P0]->[P1]->[P2]->[P3]        t0..63->[S_64]->t64..127->[S_128]
           \->[P2b] (free fork) Must snapshot S at block borders;
  Slice/evict any token cleanly cannot un-fold S_128 back to t=100!
```

  Serving engines (vLLM, SGLang) therefore need **hybrid KV + state-checkpoint allocators** to support prompt caching on models like Qwen3.5, Kimi Linear, and Nemotron-H.
- **Index overhead at short contexts:** Learned sparse indexers (DSA) and chunked SSM kernels carry fixed launch overhead. Below `~8K–16K` tokens, dense FlashAttention is often faster; production engines dynamically bypass sparse selection on short sequences and trigger it only past the crossover threshold.
- **Serving-stack fragmentation:** Every hybrid architecture introduces custom layer layouts (SWA ring buffers, NoPE global layers, FP8 sparse MLA indexers, Mamba-2/DeltaNet state pools). Before standardizing on a model, verify first-class fused kernels and hybrid KV/state memory managers exist in your inference engine (vLLM, SGLang, TensorRT-LLM)—a missing fused chunked-scan kernel can easily wipe out theoretical `O(T)` gains.

---

## 6. 60-Second Cheat Sheet

- **Three walls of long context:** `O(T²)` prefill FLOPs, `O(T)` decode KV-cache HBM bandwidth, and **competence degradation** (RoPE overflow + softmax attention dilution causing lost-in-the-middle).
- **Weapon 1 (Local/Global Hybrids):** Ring-buffer SWA or chunked RoPE on `75–83%` of layers paired with periodic global attention (Gemma 3 `5:1` `w=1024`; Llama 4 `3:1` `8K` chunked RoPE + global NoPE). Simplest kernel story.
- **Weapon 2 (Trainable Sparse Attention):** Content-dependent top-k routing trained end-to-end on GPU-aligned tiles—**DeepSeek NSA** (compressed + selected + sliding branches), **DeepSeek-V3.2 DSA** (FP8 Lightning Indexer picking top-2,048 MLA tokens), and **Moonshot MoBA** (MoE-style KV block routing).
- **Weapon 3 (Hybrid Linear/SSM + Full):** Rewrite `(Q·Kᵀ)·V` into fixed-size `d × d` gated delta-rule or Mamba-2 states (`O(1)` decode state) for `75–92%` of layers, interleaved with full attention for exact recall (**Qwen3-Next/3.5** `3:1` Gated DeltaNet, **Kimi Linear** `3:1` KDA + NoPE MLA, **Nemotron-H** Mamba-2 + `~8%` GQA, **MiniMax-01** `7:1` Lightning).
- **Systems & ops rule:** Train long context in stages (`4K → 32K → 128K → 1M+`) via **Ring Attention / Ulysses** Context Parallelism; in serving, budget for **hybrid state-checkpoint prefix caching** and benchmark **effective** context, never the marketing badge.

---

**Previous:** [08. Mixture of Experts (MoE) at Frontier Scale](08-mixture-of-experts-moe.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [10. Decoding, Sampling & Structured Outputs](10-decoding-sampling-and-structured-outputs.md)
