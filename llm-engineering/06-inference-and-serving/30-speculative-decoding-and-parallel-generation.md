[← LLM Engineering Index](../README.md) · Chapter 30 of 44 · Track: Inference & Serving

# 30. Speculative Decoding (Medusa, EAGLE-3), MTP & dLLMs

> **Speculative decoding is CPU branch prediction and out-of-order execution for GPU decode: guess 5 tokens cheaply, verify all 5 in one HBM weight sweep, commit the valid prefix, and roll back only on a mispredict. Because single-stream decode leaves 95%+ of Tensor Core FLOPs idle, you convert free spare math into 2×–5× lower latency with a 100% mathematically identical output distribution—before pushing past autoregression altogether with parallel Diffusion LLMs.**

---

## 1. The Engineering Problem

Across [Chapter 27](27-kv-cache-prefill-decode-and-batching.md)–[Chapter 29](29-prefill-decode-disaggregation-and-routing.md), we packed GPUs fuller with PagedAttention, skipped redundant prompt work with RadixAttention, and separated prefill from decode pools. Yet one hard physical ceiling still governs single-request latency (**Inter-Token Latency / ITL**): **autoregressive decoding is strictly serial—one token per full HBM weight sweep.**

Look at the hardware roofline for a **70B FP8** model (`~70 GB` of weights) decoding at batch size `B = 1` on an **NVIDIA H100** (`3.35 TB/s` HBM3 bandwidth, `~1,979 TFLOP/s` FP8 Tensor Core peak):

```text
  WHY SPECULATIVE VERIFICATION IS NEARLY "FREE" (70B FP8 on H100)
  ==================================================================
  HBM weight read (70 GB / 3.35 TB/s)      :  ~20.9 ms  (BOTTLENECK)
  Math for 1 token (140 GFLOP / 1,979 TF/s):  ~0.07 ms  (~0.3% busy)
  Math for 6 tokens (840 GFLOP / 1,979 TF/s): ~0.42 ms  (~2.0% busy)

  1-token decode pass :  ~21.0 ms  ->  1 token   (~21.0 ms/tok)
  6-token verify pass :  ~21.3 ms  ->  4-6 toks  (~3.6-5.3 ms/tok)
```

Scoring `6` candidate tokens in parallel reads the exact same `70 GB` of weights **once** and adds `< 0.4 ms` of compute. As long as `B × (K + 1)` stays below the GPU's arithmetic-intensity ridge point (`~250–600` FLOPs/byte on H100/B200), **verifying `K` tokens costs almost the exact same wall-clock time as generating `1` token.**

You cannot score `K` future tokens unless you already have a candidate sequence to feed in. That is the exact problem CPU architects solved decades ago with **branch prediction + speculative execution**:

| CPU Out-of-Order Core | Speculative LLM Decoding |
| :--- | :--- |
| Cheap branch predictor | Fast draft generator `q` (EAGLE-3 / MTP) |
| Speculate down predicted path | Draft `K` tokens or a candidate tree |
| Retire-time check in parallel | One batched forward pass of target `p` |
| Flush pipeline on mispredict | Reject suffix, keep prefix, resample |
| Exact architectural state | Exact target distribution `p` (lossless) |

---

## 2. The Mental Model in One Picture

Every speculative cycle executes three tightly pipelined stages: **cheap multi-step draft → single-sweep parallel target verification (with a 2D Tree Attention mask when drafting branches) → exact accept/rollback + residual resample**.

```text
  [Prefix Context: "def binary_search(arr, target):"]
                         |
                         v
  +--------------------------------------------------------------+
  |  STAGE 1: CHEAP DRAFT  (EAGLE-3 / Native MTP / N-Gram)       |
  |  Propose K tokens (or dynamic candidate tree) in ~1-3 ms:    |
  |                [root]                                        |
  |                /    \        Tree Mask (each node sees       |
  |            ["\n"]  [" "]     ONLY its own ancestors):        |
  |             /  \      \      ["\n"]   -> root, "\n"          |
  |         ["lo"] ["l"] ["pass"]["lo"]   -> root, "\n", "lo"    |
  |           |                  ["="]    -> root, "\n", "lo","="|
  |          ["="]               ["pass"] -> root, " ", "pass"   |
  +--------------------------------------------------------------+
                         |  Pack all candidate nodes into ONE
                         |  batched forward pass (1 HBM sweep!)
                         v
  +--------------------------------------------------------------+
  |  STAGE 2: PARALLEL TARGET VERIFICATION (~21 ms, 1 weight rd) |
  |  Target p scores EVERY prefix simultaneously via 2D mask ->  |
  |  emits exact target distributions p(·|ctx), p(·|ctx,x1), ... |
  +--------------------------------------------------------------+
                         |  Walk winning path left -> right
                         v
  +--------------------------------------------------------------+
  |  STAGE 3: LOSSLESS ACCEPT / ROLLBACK + RESAMPLE              |
  |  Draw u ~ Uniform(0,1). Keep x_i if u <= min(1, p(x_i)/q(x_i)|
  |  - First rejection at pos i -> drop x_i..x_K, sample 1 token |
  |    from residual p_res = norm(max(0, p - q)).                |
  |  - All K accepted -> sample 1 FREE bonus token from p(K+1)!  |
  |  - Compact KV cache to committed prefix; repeat!             |
  +--------------------------------------------------------------+
```

Even in the **worst case** (token `1` is rejected immediately), you still emit the resampled token from `p_res`—meaning every single target forward pass is guaranteed to advance generation by **at least `1` token** and up to **`K + 1` tokens**.

---

## 3. How It Actually Works

### 3.1 Lossless Rejection Sampling & 3-Token Numeric Proof

Early engineers assumed speculative decoding only works for greedy decoding (`τ = 0`). **Leviathan et al.** and **Chen et al.** proved a far stronger result: **modified rejection sampling guarantees that the output distribution is 100% mathematically identical to sampling straight from target `p(x)` at ANY temperature `τ ≥ 0` or top-p setting.**

At each drafted position `i`, given draft probability `q(x)` and target probability `p(x)`:

1. **Accept rule:** Draw `u ~ Uniform(0, 1)`. Accept drafted token `x_i` if `u ≤ min(1, p(x_i) / q(x_i))`. When `p(x_i) ≥ q(x_i)`, the ratio is `≥ 1` so `x_i` is **always accepted**. When the draft over-estimated `x_i` (`q > p`), we trim the excess mass by accepting only a `p/q` fraction of the time.
2. **Residual resample on reject:** If rejected, drop `x_i..x_K` and sample one replacement token from the positive probability deficit `p_res(x) = max(0, p(x) - q(x)) / Z`, where `Z = Σ max(0, p(v) - q(v)) = 1 - α`.
3. **Free bonus token:** If all `K` drafts pass, draw token `K + 1` directly from the final target logit vector `p(· | ctx, x_1..x_K)` already computed during verification.

Verify the conservation of probability mass on a **concrete 3-token vocabulary `{A, B, C}`** at `τ > 0`:

```text
  EXACT LOSSLESSNESS PROOF (3-TOKEN NUMERIC MICRO-EXAMPLE)
  ==================================================================
  Vocab = {A, B, C}     Target p = (0.50, 0.20, 0.30)  [sum = 1.00]
                        Draft  q = (0.30, 0.50, 0.20)  [sum = 1.00]

  Step 1 - Acceptance probability P(accept x) = q(x) * min(1, p/q):
    A: 0.30 * min(1, 0.50/0.30) = 0.30 * 1.00 = 0.30
    B: 0.50 * min(1, 0.20/0.50) = 0.50 * 0.40 = 0.20
    C: 0.20 * min(1, 0.30/0.20) = 0.20 * 1.00 = 0.20
    ----------------------------------------------------------------
    Total accept prob alpha = 0.30 + 0.20 + 0.20 = 0.70
    Total reject prob 1 - alpha = 0.30  (only when draft picked B)

  Step 2 - Residual distribution p_res(x) = max(0, p - q) / Z:
    max(0, p - q) = (0.20, 0.00, 0.10)  ->  Z = 0.30 (= 1 - alpha)
    p_res         = (2/3,  0.00, 1/3)

  Step 3 - Final output prob P_out(x) = P(accept x) + (1-a)*p_res:
    P_out(A) = 0.30 + 0.30 * (2/3) = 0.30 + 0.20 = 0.50  == p(A) !
    P_out(B) = 0.20 + 0.30 * 0.00  = 0.20 + 0.00 = 0.20  == p(B) !
    P_out(C) = 0.20 + 0.30 * (1/3) = 0.20 + 0.10 = 0.30  == p(C) !
```

Every unit of probability mass trimmed from over-confident draft tokens (`B` lost `0.30`) is redistributed in exact proportion to the under-sampled target tokens (`+0.20` to `A`, `+0.10` to `C`).

How fast does this actually run? Let `α` be the mean per-token acceptance probability and `K` be the linear draft length. Each verification step yields a truncated geometric series of tokens—giving the **expected tokens per target forward pass**:

```text
  EXPECTED TOKENS & WALL-CLOCK SPEEDUP
  ==================================================================
  E[tokens] = (1 - alpha^(K+1)) / (1 - alpha)     (for alpha < 1)

  Examples at K = 5:
    alpha = 0.60  ->  (1 - 0.047) / 0.40  =  2.38 tokens / step
    alpha = 0.80  ->  (1 - 0.262) / 0.20  =  3.69 tokens / step
    alpha = 0.90  ->  (1 - 0.531) / 0.10  =  4.69 tokens / step

  Net Wall-Clock Speedup:
    Speedup = E[tokens] / (1 + K * c)    where c = T_draft / T_tgt
    Example: E[tokens]=4.2, K=5, c=0.04  ->  4.2 / 1.20 = 3.5x
```

Two levers control everything: push **acceptance rate `α`** as close to `1.0` as possible while keeping **draft cost ratio `c`** near zero. Every major draft innovation from 2023 to 2026 optimizes that exact ratio.

### 3.2 Tree Attention: Verifying Branching Candidates in One Pass

Drafting a single linear chain of `K = 5` tokens is fragile: if token `2` guesses wrong, tokens `3..5` are immediately thrown away. **Tree-based speculation** (introduced in SpecInfer/Medusa and made dynamic in EAGLE-2/EAGLE-3) hedges uncertainty by proposing a **tree of candidate continuations**—and verifying all branches simultaneously in **one target forward pass**.

How do sibling branches avoid attending to each other inside the same batched pass? Two kernel-level tricks make it exact:

- **2D Tree-Attention Mask:** Instead of a standard lower-triangular causal mask, node `i` is only allowed to attend to the shared prefix and its direct ancestors in the tree (`0` for ancestor/self, `-inf` for siblings/cousins).
- **Explicit RoPE Position IDs:** Sibling nodes at the same tree depth receive the **exact same RoPE position index** so positional embeddings match what sequential generation would have produced.

```text
  TREE ATTENTION MASK & ROPE POSITIONS (1 TARGET PASS)
  ==================================================================
  Candidate Tree:       Token  PosID   2D Mask (R  A  B  C  D)
        [R] (pos p)       R      p     [ 1  0  0  0  0 ]
       /   \              A     p+1    [ 1  1  0  0  0 ] (sees R)
     [A]   [B] (p+1)      B     p+1    [ 1  0  1  0  0 ] (no A!)
     /       \            C     p+2    [ 1  1  0  1  0 ] (R, A)
   [C]       [D] (p+2)    D     p+2    [ 1  0  1  0  1 ] (R, B)
```

After verification, the engine walks the tree from root to leaf using the exact same rejection-sampling rule, selects the longest accepted path, and compacts only those committed KV-cache entries into the sequence's PagedAttention blocks.

### 3.3 Evolution of Draft Mechanisms (2023 → 2026)

1. **Independent Draft Model (2023):** Pair a small sibling model (e.g., Qwen-0.5B drafting for Qwen-72B). Conceptually trivial, but operationally painful: both models must share an **identical tokenizer/vocabulary**, occupy separate VRAM footprints, maintain **two independent KV caches**, and run `K` sequential draft passes that add latency overhead `K · c`.
2. **Prompt Lookup / N-Gram / Suffix Decoding (Zero Extra Weights):** Skip neural drafting entirely! Index the prompt, conversation history, or workspace files in a lightweight CPU n-gram table or suffix tree. Whenever the last `n` generated tokens match a span in the prompt, copy the next `K` tokens verbatim as the draft. With `c ≈ 0` and zero VRAM cost, this delivers blazing **`3×–6×` speedups** on code refactoring, RAG summarization, citation copying, and JSON field rewriting.
3. **Medusa — Multiple Independent Heads (2024):** Attach `K` lightweight 1-hidden-layer FFN heads directly to the target model's final hidden state `h_t` so Head `1..K` predict tokens `t+1..t+K` in parallel, then verify top candidates simultaneously via **Tree Attention** (a custom 2D causal mask where each tree node attends only to its ancestors). Fast (`c` is tiny), **but** because Head `2` predicts `t+2` without seeing what Head `1` chose for `t+1`, conditional dependencies break and `α` drops sharply past `K = 2–3`.
4. **EAGLE → EAGLE-2 → EAGLE-3 (2025–2026 King of Lossless Speculation):**
   - **EAGLE-1 & EAGLE-2:** Replaced Medusa's blind parallel heads with a **single lightweight autoregressive Transformer layer** (`~0.5%` of target parameters) operating in feature space—concatenating the target model's dense hidden feature state with the sampled token's embedding at every step. **EAGLE-2** added confidence-guided **Dynamic Draft Trees**: stretch into a deep narrow chain on low-entropy boilerplate (`"import numpy as np"`), or fan into a wide shallow bush when the draft is uncertain.
   - **EAGLE-3 (2025–2026):** Removed the two ceilings that held EAGLE-2 back. First, it **drops the auxiliary feature-regression loss** in favor of **direct token prediction** trained via **Training-Time Test (TTT)**—unrolling the draft layer on its own predicted states during training so multi-step rollout errors vanish and draft quality scales cleanly with larger datasets. Second, instead of reading only the target's top layer, EAGLE-3 **fuses low-, mid-, and high-level hidden features** from three layers of the target model into one rich representation. The result: average acceptance lengths climb to **`~4–6+` tokens/step** (reaching up to **`~7.5`** on structured code) for **`3×–6×` wall-clock speedups** in SGLang, vLLM, and TensorRT-LLM (with **EAGLE-3.1** adding post-norm stabilization to prevent hidden-state drift in deep trees).
5. **Native Multi-Token Prediction (MTP) Heads (2025–2026 Standard):** As introduced in [Chapter 05](../01-foundations/05-training-loop-loss-and-backprop.md), frontier open-weights checkpoints—**DeepSeek-V3 / V3.2**, **Qwen 3.5**, and **GLM-5**—train **sequential MTP modules directly into the base model** to densify pre-training gradients. At serving time, those exact pre-trained weights double as a zero-training, built-in self-speculative drafter! DeepSeek-V3's native MTP head achieves **`85%–90%` acceptance** on the next speculated token (`~1.5×–1.8×` decode speedup out of the box), while newer multi-step MTP checkpoints in Qwen 3.5 and GLM-5 push structured acceptance above `90%` with zero external draft alignment headaches.

```text
  DRAFT ARCHITECTURE COMPARISON (WHY EAGLE-3 & MTP WIN)
  ==================================================================
  Medusa:   h_t --+-> FFN1 -> x_1   (independent heads: no x_1 -> x_2
                  +-> FFN2 -> x_2    conditioning -> alpha decays)

  EAGLE-3:  [h_low; h_mid; h_high] -> Proj -> f_t
            [f_t; emb(x_1)] -> 1-Lyr Dec -> x_2 -> [f_1; emb(x_2)]..
            (Multi-layer fusion + Training-Time Test -> 4-6+ tok/stp)

  Native MTP: Target h_t + emb(x_1) -> Built-in Checkpoint MTP Block
              -> x_2  (Zero external draft training; ships in weights)
```

Why did **Training-Time Test (TTT)** unlock such a steep jump from EAGLE-2 to EAGLE-3? In EAGLE-1/2, the draft layer was trained with teacher-forced target hidden states (`f_t` from the real model) plus an L1/MSE feature-regression loss. At inference time, however, step `3` only receives the draft layer's *own* noisy predicted features—causing distribution shift and capping data scaling. EAGLE-3 eliminates the feature loss completely, unrolls `3–7` autoregressive draft steps during training on its own outputs, and trains purely with **cross-entropy against the target model's token distribution** (KL distillation). Feeding fused low/mid/high target features gives that single draft layer enough syntactic and semantic context to stay aligned across `5–7` hops.

| Mechanism | Extra Weights | Draft Conditioning | Typical Gain |
| :--- | :--- | :--- | :--- |
| **Small Draft Model** | `0.5B–8B` + 2nd KV | Full AR token history | `1.8×–2.5×` |
| **Prompt / Suffix** | `0` (CPU index) | Exact prefix/code match | `3×–6×` (edits) |
| **Medusa Heads** | `K` tiny FFNs | Independent (no `t+1` ctx) | `1.8×–2.5×` |
| **EAGLE-3** | `1` Transformer lyr | Multi-layer feat + TTT tree | `3×–6×` |
| **Native MTP** | Built into weights | Checkpoint-native MTP block | `1.5×–2.2×` |

### 3.4 Beyond Autoregression — Diffusion LLMs (dLLMs, 2025–2026 Frontier)

Speculative decoding accelerates an autoregressive backbone while keeping its left-to-right contract intact. **Diffusion Large Language Models (dLLMs)** break the serial wall directly by replacing left-to-right token generation with **iterative parallel masked denoising**:

1. Initialize an output canvas of `L` `[MASK]` tokens alongside the prompt.
2. In each forward pass (`T ≪ L` steps, e.g., `16–32` steps to produce `256` tokens), a **bidirectional Transformer** predicts token distributions for **every masked slot simultaneously**.
3. Unmask the highest-confidence positions (or re-mask low-confidence ones to self-correct), and repeat until the canvas is clean.

```text
  PARALLEL MASKED DENOISING (4 PASSES vs. 10 SERIAL AR PASSES)
  ==================================================================
  Step 0: [M]   [M]   [M]  [M]  [M]   [M]  [M]    [M]   [M]  [M]
  Step 1: def   [M]   (    [M]  ):    [M]  return [M]   [M]  [M]
  Step 2: def   add   (    a,   ):    \n   return a     +    [M]
  Step 3: def   add   (    a,   b):   \n   return a     +    b
          (Syntax scaffold lands first; details fill in parallel!)
```

Because a single HBM weight sweep refines dozens of tokens at once, dLLMs smash past the `~100–250 tok/s` ceiling of standard AR serving: **Inception Labs' Mercury** family (*Mercury Coder*, *Mercury 2*, *Mercury 3*) sustains **`1,000+ tok/s`** on standard H100/B200 GPUs, **Google's Gemini Diffusion** demonstrated **`~1,479 tok/s`** in research previews, and open-weight models like **LLaDA** and **Dream 7B** proved discrete masked diffusion scales competitively into the multi-billion-parameter regime.

**The catch—why pure full-sequence dLLMs break KV caching:** In full-sequence diffusion, every token attends bidirectionally to every other token. If step `5` updates token `400`, the Keys and Values of token `12` change—**invalidating the entire KV cache on every single denoising pass** and forcing fixed-length output windows.

**The fix—Block Diffusion / Semi-Autoregressive dLLMs (`BD3-LM`, Fast-dLLM):** Split generation into sequential blocks of `B_blk` tokens (typically `32–64` tokens):

```text
  BLOCK DIFFUSION (SEMI-AUTOREGRESSIVE dLLM)
  ==================================================================
  [ Prompt ]  [ Block 1 (Done) ]  [ Block 2 (Done) ]  [ Block 3 ]
  <========= CAUSAL PREFIX (KV CACHED!) ===========>  <-- BIDIR -->
                                                      Denoise 32-64
                                                      tokens in ~4-8
                                                      parallel steps
```

Attention is **strictly causal across finalized blocks** (restoring standard PagedAttention / RadixAttention prefix KV caching and arbitrary streaming output length!), while remaining **bidirectional inside the active block** so `32–64` tokens denoise in parallel.

**Where dLLMs shine vs. where AR + EAGLE-3/MTP still lead:** dLLMs dominate **latency-critical IDE autocomplete, whole-file code diffs, structured rewrites, and real-time voice/agentic loops** where parallel edits and `1,000+ tok/s` feel instantaneous. Frontier autoregressive models paired with EAGLE-3 or MTP still lead on **deep multi-step reasoning accuracy, complex long-horizon math/coding quality, and exact lossless serving**.

| Property | AR + EAGLE-3 / MTP | Full-Seq dLLM | Block dLLM |
| :--- | :--- | :--- | :--- |
| **Prefix KV Cache** | Full (Paged / Radix) | Broken (recomputed) | Preserved per block |
| **Output Length** | Arbitrary streaming | Fixed canvas upfront | Arbitrary streaming |
| **Distribution** | 100% lossless target | Approximate (`T` stp) | Approximate (`T` stp) |
| **Raw Peak Speed** | `200–500 tok/s` | `1,000–1,480 tok/s` | `600–1,100+ tok/s` |

---

## 4. What Ships in Production (2025–2026)

Production inference stacks rarely bet on one mechanism—they match the accelerator to the model checkpoint and traffic profile:

| Method | Draft Mechanism | Typical Gain | Production Stack (2025–2026) |
| :--- | :--- | :--- | :--- |
| **EAGLE-3** | Multi-layer fusion + 1-layer TTT tree | `3×–6×` latency (`4–6+` tok/step) | **SGLang**, **vLLM**, **TensorRT-LLM** |
| **Native MTP** | Pre-trained checkpoint MTP blocks | `1.5×–2.2×` (`85%–95%` acc.) | **DeepSeek-V3/V3.2**, **Qwen 3.5**, **GLM-5** |
| **Prompt / Suffix** | Zero-weight n-gram / suffix tree | `3×–6×` on edits / RAG / JSON | **vLLM** (`ngram`), **SGLang**, **TRT-LLM** |
| **Block dLLMs** | Parallel block masked denoising | `~1,000–1,480 tok/s` raw speed | **Mercury**, **Gemini Diffusion**, **LLaDA / Dream** |

How the major 2025–2026 engines wire this into production:

- **vLLM:** Unified `--speculative-config` API supporting `eagle3` (via the `speculators` ecosystem), native checkpoint `mtp` (e.g., DeepSeek-V3 and `qwen3_next_mtp`), and zero-weight `ngram` / suffix drafting integrated directly with PagedAttention and chunked prefill.
- **SGLang:** Pairs **RadixAttention** prefix reuse with deeply fused **EAGLE-3** dynamic tree verification and native DeepSeek/Qwen MTP pipelines—achieving `~3×–5×` low-batch latency wins and still delivering `~38%` higher throughput even at heavy batch sizes (`B = 64`) on H100 clusters.
- **TensorRT-LLM:** Ships compiled, fused **Tree-Attention** and block-verification CUDA kernels tuned for Hopper and Blackwell (`B200`/`GB200`), supporting both EAGLE-3 and native MTP architectures (`DeepSeek-V3`, `GLM-5`) at hardware roofline limits.
- **Hybrid Drafting (2026 Pattern):** Coding-agent platforms increasingly run **Suffix / Prompt Lookup first** when the model is editing existing files (zero draft compute, `5×` speedup), automatically falling back to **EAGLE-3 or Native MTP** when synthesizing brand-new logic.

```text
  PRODUCTION SERVING FLAGS (vLLM & SGLang, 2025-2026)
  ==================================================================
  # vLLM with EAGLE-3 dynamic draft tree:
  vllm serve meta-llama/Llama-3.3-70B-Instruct \
    --speculative-config \
    '{"method":"eagle3","num_speculative_tokens":5}'

  # vLLM with checkpoint-native MTP (DeepSeek-V3 / Qwen 3.5):
  vllm serve deepseek-ai/DeepSeek-V3 \
    --speculative-config \
    '{"method":"mtp","num_speculative_tokens":2}'

  # SGLang with EAGLE-3 + RadixAttention tree verification:
  python -m sglang.launch_server --model-path <target> \
    --speculative-algorithm EAGLE3 --speculative-num-steps 5 \
    --speculative-eagle-topk 8 --speculative-num-draft-tokens 64
```

---

## 5. Trade-Offs & Production Gotchas

Speculative decoding is mathematically lossless—not operationally free. Five gotchas routinely turn an expected `3×` speedup into a `20%` regression in production:

1. **The Batch-Size Crossover (Roofline Flip):** Speculative decoding wins ONLY while decode is **memory-bandwidth-bound** (`B = 1–32`). Once continuous batching pushes active concurrency to `B = 128–256`, verifying `B × (K + 1)` tokens crosses the GPU's compute ridge point—Tensor Cores saturate, verification latency jumps `3×`, and wasted FLOPs on rejected drafts **reduce** net throughput! Production schedulers dynamically **shrink draft depth `K` (or disable speculation entirely)** when live batch size crosses the hardware threshold.

```text
  THE BATCH-SIZE CROSSOVER (H100 / B200 DECODE REGIMES)
  ==================================================================
  Batch B = 1-32    (Memory-bound)  : Verify FLOPs FREE -> 2x-5x WIN
  Batch B = 32-96   (Transition)    : Shrink K (5->2)   -> 1.3x-2x
  Batch B = 128+    (Compute-bound) : Verify stalls GPU -> TURN OFF!
```

2. **High Temperature `τ` Crushes Acceptance Rate `α`:** At `τ = 0` (greedy) or `τ ≤ 0.2` (code, SQL, structured tool calls), target distributions are sharp and `α` routinely hits `0.85–0.95`. At `τ = 0.8–1.0` (creative prose, brainstorming), target probability mass spreads across dozens of tokens, `α` drops toward `0.45–0.60`, and verifying long chains burns compute for barely `1.5` tokens/step.
3. **Tree-Attention Masks & KV-Cache Compaction Bugs:** Verifying a 60-node dynamic EAGLE-3 tree requires custom 2D causal masks, non-monotonic RoPE position IDs, and fast KV-cache slot compaction after verification so rejected sibling branches do not leak or fragment PagedAttention blocks. Always benchmark end-to-end ITL—naive Python tree-mask construction easily wastes `2–4 ms` per step and wipes out half the gain.
4. **Domain Mismatch Starves External Drafters:** An EAGLE-3 head trained purely on general English chat can see `α` collapse from `0.85` to `0.45` on proprietary internal DSLs, minified JSON logs, or Rust/C++ templates. Fine-tune the lightweight 1-layer EAGLE-3 head on your own production traces (often `< 12` GPU-hours) or rely on checkpoint-native MTP + Suffix Lookup.
5. **dLLM Step-Count vs. Quality & KV Trade-Offs:** Pure full-sequence dLLMs sacrifice prefix KV caching and variable-length streaming; even **Block dLLMs** trade denoising step count `T` directly against reasoning coherence. Cutting `T` too aggressively produces subtle syntax or logic glitches that a lossless EAGLE-3 verifier would never allow.

---

## 6. 60-Second Cheat Sheet

- **Why speculative decoding is "free":** At low/medium batch sizes, reading 70B FP8 weights from HBM takes `~21 ms` while Tensor Cores compute for `< 0.1 ms`. Verifying `K` drafted tokens in **one forward pass** reads weights once and uses idle FLOPs for `2×–5×` lower ITL.
- **Exact losslessness (`τ ≥ 0`):** Accept drafted token `x` with probability `min(1, p(x) / q(x))`; on rejection, discard the suffix and sample once from `norm(max(0, p - q))`. On full acceptance, emit a free `(K + 1)`-th bonus token. Output distribution equals `p(x)` **exactly**.
- **Core math:** Expected tokens per step is `(1 - α^(K+1)) / (1 - α)` and net speedup is `E[tokens] / (1 + K · c)`. Maximize `α` while keeping draft cost ratio `c` tiny.
- **2025–2026 draft winners:** **EAGLE-3** (multi-layer feature fusion + direct token prediction via Training-Time Test + dynamic trees → `4–6+` tok/step, `3×–6×` speedup), **Native MTP** (built directly into DeepSeek-V3, Qwen 3.5, GLM-5 → `1.5×–2.2×` zero-training win), and **Prompt/Suffix Lookup** (`3×–6×` zero-weight speedup on code edits and RAG).
- **Diffusion LLMs (dLLMs):** **Mercury**, **Gemini Diffusion**, **LLaDA**, and **Dream 7B** denoise blocks in parallel at **`1,000+ tok/s`**. **Block Diffusion** keeps causal KV caching across blocks while parallelizing inside each `32–64` token block—ideal for IDE diffs and real-time voice/agent loops.
- **#1 production rule:** Watch the **Batch-Size Crossover**—speculative decoding crushes latency at `B = 1–32`, but dynamically shrink `K` or turn it off once `B ≥ 128` flips decode compute-bound.

Track 06 solved **how fast and cheaply** we generate tokens from silicon to cluster routing; **Track 07** moves up the stack to what matters next—**what knowledge, retrieval, and tool context we feed into that context window.**

---

**Previous:** [29. Prefill/Decode Disaggregation (Dynamo, Mooncake) & Routing](29-prefill-decode-disaggregation-and-routing.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [31. Modern RAG, Hybrid Search, ColBERT & GraphRAG](../07-rag-agents-and-context-engineering/31-modern-rag-hybrid-search-and-late-interaction.md)
