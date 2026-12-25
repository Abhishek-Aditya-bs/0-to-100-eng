[← LLM Engineering Index](../README.md) · Chapter 03 of 44 · Track: Foundations

# 03. The Transformer Block End-to-End: The Residual Stream Machine

> **Self-attention moves information between tokens, but attention alone cannot think, scale deep, or stay numerically stable. A modern LLM is not a pipeline of layers mutating tensors—it is a wide communication bus (the residual stream) read from and written to by `L` identical compute blocks.**

---

## 1. The Engineering Problem

In [Chapter 02](02-from-rnns-to-attention.md), self-attention solved the RNN sequential bottleneck: every token can pull context from any earlier token in `O(1)` path length, fully in parallel. You might expect that stacking 32 or 80 causal attention layers gives you an LLM.

It breaks on step one for three distinct engineering reasons:

- **Attention is linear mixing—nothing thinks.** For a given attention pattern, each head outputs a weighted average of Value vectors (`softmax(Q · Kᵀ / √d_k) · V`). Stacking weighted averages across layers leaves no dedicated per-token nonlinear capacity to transform features or store factual associations.
- **Naive depth revives vanishing gradients.** Replacing state layer by layer (`X ← F(X)`) forces backprop through a product of `L` Jacobians (`∏ ∂F_l / ∂X`). That is the exact RNN vanishing/exploding gradient cliff—now across *depth* instead of *time*. Past ~20 layers, optimization stalls.
- **Unbounded activation drift.** Repeated matrix multiplications let vector magnitudes explode or collapse across layers, overflowing BF16/FP16 range and blowing up attention logits before training ever stabilizes.

The Transformer block fixes all three with three surgical primitives: **residual connections** (trainable depth), **pre-normalization** (bounded input scale), and a **position-wise FFN** (per-token nonlinear compute).

---

## 2. The Mental Model in One Picture

Stop imagining data morphing through a chain of destructive transforms. Instead, picture a **shared communication bus**—the **residual stream**—carrying a `[B, T, d]` tensor straight down the entire depth of the network.

Every sublayer runs the same read–compute–write transaction: **read** a normalized copy of the bus, **compute** a small delta `Δ`, and **add** it back (`X ← X + Δ`). Sublayers never overwrite the bus; if a layer has nothing to add, `Δ ≈ 0` and the signal passes untouched.

```text
  X_in  [B, T, d]   (Residual Stream: Shared Communication Bus)
    |
    +---------------------+
    |                     v
    |             +---------------+
    |             |   RMSNorm_1   |   read normalized snapshot
    |             +-------+-------+
    |                     v
    |             +---------------+
    |             |  Causal Attn  |   route info ACROSS tokens T
    |             |  (GQA + RoPE) |   (only cross-position op)
    |             +-------+-------+
    v                     |
   (+) <------------------+           X <- X + Delta_attn
    |
    +---------------------+
    |                     v
    |             +---------------+
    |             |   RMSNorm_2   |   read normalized snapshot
    |             +-------+-------+
    |                     v
    |             +---------------+
    |             |  SwiGLU FFN   |   compute WITHIN each token
    |             | d -> d_ff -> d|   (per-token KV memory)
    |             +-------+-------+
    v                     |
   (+) <------------------+           X <- X + Delta_ffn
    |
    v
  X_out [B, T, d]   (Exact same shape -> repeat x L blocks)
```

Three architectural consequences fall straight out of this diagram:

- **The residual stream is working memory and a gradient highway.** Differentiating `y = x + F(x)` gives `∂y/∂x = I + ∂F/∂x`. Chained across `L` blocks, backprop always keeps an unobstructed identity path `I` straight from the loss to layer 1—the same additive trick LSTMs used across *time*, relocated to *depth*.
- **Attention = cross-token communication.** Attention is the *only* operator in the entire network that mixes information horizontally across sequence positions `T`.
- **FFN = per-token computation and memory.** The feed-forward network processes every token independently in parallel, mixing across the `d` feature channels without ever looking at neighbor positions.

---

## 3. How It Actually Works

### 3.1 Tracing One Forward Pass (`[B, T]` → `[B, T, V]`)

Follow a batch of `B` prompts, each `T` tokens long, through an `L`-layer decoder-only LLM with model width `d` and vocabulary size `V`:

```text
  Token IDs [B, T]
      |  Row lookup in E [V, d]
      v
  X_0 [B, T, d]         <-- Residual stream initialized
      |  L x Decoder Block (shape invariant)
      v
  X_L [B, T, d]
      |  Final RMSNorm (rescales accumulated stream)
      v
  X_norm [B, T, d]
      |  Unembed: X_norm @ W_U [d, V]
      v
  Logits [B, T, V]
      |  Row-wise Softmax over V
      v
  P(next_token | prefix) [B, T, V]
```

Every stage preserves strict tensor invariants so blocks can be stacked cleanly to arbitrary depth:

| Step | Operation | Output Shape |
| :--- | :--- | :--- |
| **1. Embed** | Index token table `E` (`[V, d]`) | `[B, T, d]` |
| **2. Blocks × L** | Pre-Norm Attn + Pre-Norm FFN | `[B, T, d]` |
| **3. Final Norm** | Single RMSNorm on stream exit | `[B, T, d]` |
| **4. Unembed** | Matmul `X_norm @ W_U` (`[d, V]`) | `[B, T, V]` |
| **5. Softmax** | Normalize each row over vocab `V` | `[B, T, V]` |

Notice three subtle details that trip up engineers implementing a Transformer from scratch:

- **Pre-Norm vs. Post-Norm (why placement decides trainability).** Original 2017 Transformers placed normalization *on* the residual highway (`Norm(X + F(X))`). Every layer inserted a nonlinear rescaling toll booth directly into the backward gradient path, making deep stacks unstable without delicate warmup schedules. Modern LLMs move **RMSNorm** onto the side branch (`X + F(RMSNorm(X))`):

```text
  POST-NORM (2017 Vaswani)     |   PRE-NORM (Modern LLMs)
                               |
     X                         |      X
     +-------+                 |      +----------+
     |       v                 |      |          v
     |     [ F ]               |      |     [ RMSNorm ]
     v       |                 |      |          v
    (+) <----+                 |      |        [ F ]
     |                         |      v          |
     v                         |     (+) <-------+
  [ Norm ]  <- toll booth      |      |
     v         on highway      |      v  clean identity highway
     X'                        |      X' (needs 1 Final Norm)
```

  Because Pre-Norm leaves the highway unscaled, stream magnitudes grow with depth—so a single **Final RMSNorm** sits right before the unembedding matrix.
- **Why per-token RMSNorm beats BatchNorm.** BatchNorm mixes statistics across the minibatch, which leaks across independent prompts and breaks at batch size `B = 1` during serving. **RMSNorm** rescales each token vector independently across its own `d` coordinates (`RMSNorm(x) = γ ⊙ x / √(mean(x²) + ε)`), dropping LayerNorm's mean-centering and bias for identical quality at lower kernel cost ([Chapter 07](../02-modern-architectures/07-normalization-activations-and-ffn.md)).
- **Where positions enter.** Classic GPT-2 added a learned position table `P[:T]` right onto `X_0`. Modern models leave `X_0` untouched and rotate `Q` and `K` inside attention via **RoPE** ([Chapter 04](04-positional-encoding-and-rope.md))—preserving the exact `[B, T, d]` stream shape.

**From logits to next-token probabilities:** Because causal attention masks future positions, row `t` of `Logits [B, T, V]` encodes the unnormalized scores for predicting token `t + 1` given only prefix `1..t`. Applying row-wise `softmax` converts each `[V]` vector into a probability distribution over the vocabulary:

```text
  Input prefix [T=4]:   ["The",  "cat",  "sat",  "on" ]
  Row t predicts:        row 0   row 1   row 2   row 3
  Target next token:     "cat"   "sat"   "on"    "the"
```

- **At training time:** All `T` rows compute cross-entropy loss against ground-truth shifted targets in a single parallel pass—yielding `T` dense supervision signals per sequence ([Chapter 05](05-training-loop-loss-and-backprop.md)).
- **At inference time:** Only the *final* row `T - 1` is projected through `W_U` and sampled (temperature / top-p), appended to the sequence, and fed into the next autoregressive step while reusing cached past Keys and Values.

In code, the entire decoder-only forward pass reduces to 8 lines of shape-preserving operations:

```python
def forward(token_ids):              # [B, T]
    x = embed[token_ids]             # [B, T, d]  <-- stream born
    for block in blocks:             # L identical blocks
        x = x + block.attn(block.norm1(x))   # [B, T, d]
        x = x + block.ffn(block.norm2(x))    # [B, T, d]
    x = final_norm(x)                # [B, T, d]
    logits = x @ W_U                 # [B, T, V]
    return logits                    # softmax -> next-token probs
```

### 3.2 Attention vs. FFN: Communication vs. Key-Value Memory

Inside each block, Attention and FFN split the labor cleanly. Attention gathers relevant context from earlier tokens onto the current token's residual vector. Then the position-wise FFN expands that single `d`-dimensional vector into a much wider hidden space `d_ff` (typically `3d` to `4d`), applies a gated nonlinearity, and projects back to `d`:

```text
Classic 2-matrix FFN:  W_down · GELU(W_up · x)
Modern SwiGLU FFN:     W_down · (SiLU(W_gate · x) ⊙ (W_up · x))
```

Interpretability research (Geva et al.) gives a sharp systems intuition for what this MLP is actually doing: **the FFN behaves like a bank of `d_ff` learned key-value memory slots**. Each row of `W_gate` / `W_up` acts as a pattern detector ("key") dot-producted against the residual stream; when a token's context matches that trigger, the gate opens and writes the corresponding column of `W_down` ("value") back onto the bus.

This is why factual knowledge ("Paris is the capital of France") predominantly resides in FFN weights, while in-context copying and syntactic routing reside in Attention heads.

### 3.3 Where Parameters Actually Live (`~12 · L · d²` & an 8B Audit)

Ignore normalization gains (`O(d)`, negligible) and count the weight matrices in one classic block (`MHA` + 2-matrix `4d` FFN):

- **Attention (`W_Q, W_K, W_V, W_O`):** `4` matrices of size `d × d` → `4 · d²`
- **FFN (`W_up, W_down` at `d_ff = 4d`):** `2` matrices of size `4d × d` → `8 · d²`
- **Total non-embedding parameters:** `N_body ≈ 12 · L · d²`

Two-thirds of a classic block's parameters live in the FFN—not Attention. Modern 2025–2026 blocks replace MHA with **GQA** (shrinking `W_K` and `W_V`) and use 3-matrix **SwiGLU** (`3 · d · d_ff`), which pushes the FFN share even higher!

Let's audit a real production 8B dense model—**Llama 3 8B** (`L = 32`, `d = 4096`, `d_ff = 14336`, `32 Q / 8 KV` heads at `head_dim = 128`, `V = 128,256`, untied embeddings, no biases):

| Component | Formula | Exact Params | Share |
| :--- | :--- | :---: | :---: |
| **Attention (GQA)** | `32 × 2.5 · d²` | `1.34B` | `16.7%` |
| **FFN (SwiGLU)** | `32 × 3 · d · d_ff` | `5.64B` | `70.2%` |
| **Embed + LM Head** | `2 × V · d` (untied) | `1.05B` | `13.1%` |
| **RMSNorms** | `(2·L + 1) · d` | `0.27M` | `<0.01%` |
| **Total** | **Exact sum** | **`8.03B`** | **`100%`** |

Two numbers every LLM engineer should carry in working memory:

1. **70%+ of a dense LLM's weights live in the FFN.** On Llama 3 8B, Attention is just `16.7%`; on **Llama 3 70B** (`L = 80`, `d = 8192`, `64 Q / 8 KV`), FFN hits **79.9%** of all weights while Attention is `17.1%`. That is why Mixture of Experts ([Chapter 08](../02-modern-architectures/08-mixture-of-experts-moe.md)) sparsifies the *FFN*, not Attention.
2. **`12 · L · d²` still holds as a fast ballpark.** On Llama 3 8B, `12 · 32 · 4096² = 6.44B` vs. `6.98B` actual non-embedding weights (`13 · L · d²`). On **Qwen3-8B** (`L = 36`, `d = 4096`, `d_ff = 12288`), `12 · L · d² = 7.25B` vs. `6.95B` actual (`11.5 · L · d²`). GQA savings roughly cancel SwiGLU's third matrix.

### 3.4 Compute Preview: The `6 · N · D` Training FLOPs Rule

Every matrix multiply `(m × k) · (k × n)` costs `2 · m · k · n` FLOPs (one multiply + one add per inner product element). Apply that to every weight matrix in a dense model with `N` non-embedding parameters over `D` training tokens:

- **Forward pass:** Each parameter performs 1 multiply-add per token → `C_fwd ≈ 2 · N · D`
- **Backward pass:** Each weight needs two matmuls—gradient w.r.t. inputs (to keep propagating) and gradient w.r.t. weights (to update) → `C_bwd ≈ 4 · N · D`
- **Total training compute:** `C_train ≈ 6 · N · D`

*(At very long sequence lengths `T ≫ d`, quadratic attention `Q·Kᵀ` adds an extra `O(L · T² · d)` term, but for standard pretraining budgets `6 · N · D` is accurate within ~10%.)*

Sanity check across three landmark dense pretraining runs (with `6 · N · D`):

| Model | Params `N` | Tokens `D` | Approx. Train FLOPs |
| :--- | :---: | :---: | :---: |
| **GPT-3 175B** | `175B` | `300B` | `3.15 × 10²³` |
| **Llama 3 8B** | `8B` | `15T` | `7.20 × 10²³` |
| **Llama 3 70B** | `70.6B` | `15T` | `6.35 × 10²⁴` |

Notice the modern trend: Llama 3 8B burned more than **2×** GPT-3 175B's training compute despite having 22× fewer parameters. Teams intentionally over-train compact dense models far past the Chinchilla `D ≈ 20 · N` training optimum to slash downstream serving costs (unpacked in Chapter 26: Scaling Laws & Compute Unit Economics).

---

## 4. What Ships in Production (2025–2026)

### Why Decoder-Only Converged to Rule General AI

The original 2017 Transformer was an **encoder-decoder** built for translation. By 2026, virtually every frontier general-purpose LLM (GPT, Claude, Gemini, Llama, Qwen, DeepSeek) is **decoder-only** for four concrete systems reasons:

1. **Universal text-to-text interface.** Concatenating instructions, context, and output into a single causal sequence lets one stack handle chat, code, translation, extraction, and reasoning without cross-attention plumbing.
2. **Maximum supervision density.** Next-token prediction extracts `T` loss terms per sequence; masked language modeling (BERT) masks only ~15% of tokens per pass.
3. **Inference KV-cache compatibility.** Causal masking ensures prefix keys and values never change when new tokens are generated, making autoregressive decoding practical at scale.
4. **Cleanest scaling laws.** One uniform block repeated `L` times simplifies sharding across thousands of GPUs and exhibits predictable loss-vs-compute curves.

### Where Encoder-Only Still Lives (and the 2025–2026 Shift)

Encoder-only models did not vanish—they specialized into **high-throughput retrieval, reranking, and guardrails** where bidirectional context and sub-millisecond latency beat generative flexibility:

- **Modern encoder workhorses:** **ModernBERT** (native `8,192`-token context, RoPE, alternating local/global attention) and **BGE** models remain go-to choices for cheap, billion-document indexing and classification.
- **Decoder-only invading retrieval:** In 2025–2026, instruction-tuned decoder models like **Qwen3-Embedding** and **Qwen3-Reranker** (`0.6B`, `4B`, `8B`, `32k` context) climbed to the top of MTEB leaderboards by pooling the final EOS token (which causally aggregates the full prompt) or reading relevance logits—trading latency for multilingual and reasoning accuracy.

### 2017 Vaswani Block vs. 2026 Production Block

The residual skeleton is unchanged since GPT-2, but every internal component has been upgraded:

| Component | 2017 Vaswani | 2026 Production Standard |
| :--- | :--- | :--- |
| **Normalization** | Post-LN LayerNorm | Pre-Norm RMSNorm (+ QK-Norm) |
| **Positions** | Sinusoidal on `X_0` | RoPE on `Q, K` inside Attn |
| **Attention** | Full MHA (`Q = KV`) | GQA / MLA (+ Local/Global mix) |
| **FFN & Bias** | 2-mat ReLU + biases | 3-mat SwiGLU, bias-free |

Concrete verified configurations of widely deployed 2025–2026 dense models show how one blueprint spans 8B to 70B+:

| Model | `d / d_ff / L` | `Q / KV` | Vocab & Block Notes |
| :--- | :---: | :---: | :--- |
| **Llama 3 8B** | `4096 / 14336 / 32` | `32 / 8` | `128k`, untied, Pre-RMSNorm |
| **Qwen3-8B** | `4096 / 12288 / 36` | `32 / 8` | `152k`, untied, **QK-Norm** |
| **Gemma 3 12B** | `3840 / 15360 / 48` | `16 / 8` | `262k`, tied, Pre+Post, QK-Norm |
| **Llama 3 70B** | `8192 / 28672 / 80` | `64 / 8` | `128k`, untied, ~80% FFN params |

---

## 5. Trade-Offs & Production Gotchas

### Architecture Family Trade-Offs

| Family | Attention | Canonical | Production Sweet Spot |
| :--- | :--- | :--- | :--- |
| **Encoder-Only** | Bidirectional | ModernBERT, BGE | Fast embeddings, classifiers |
| **Enc-Dec** | Bi + Cross-Attn | T5, Whisper | Audio/vision-to-text, legacy MT |
| **Decoder-Only** | Causal | Llama 3, Qwen3 | General chat, code, agents, RAG |

### Four Systems Gotchas That Bite in Production

1. **Width (`d`) vs. Depth (`L`) under Decode Latency.** Parameters scale as `L · d²`, so a deeper, narrower model (e.g., Qwen3-8B at `L = 36` vs. Llama 3 8B at `L = 32`) often yields stronger multi-step reasoning per parameter. The serving cost: every layer `L` is strictly sequential and introduces **two AllReduce synchronization barriers** under Tensor Parallelism. Wider, shallower models decode significantly faster at the same parameter budget.
2. **Residual Stream Norm Growth & Attention Spike.** Because Pre-Norm never rescales the residual highway, stream activation norms grow monotonically with depth—creating massive outlier channels and unstable `Q · Kᵀ` dot products at long contexts. Modern frontier models counter this by adding **QK-Norm** inside every head (Qwen3, Gemma 3) or sandwiching **both Pre-Norm and Post-Norm** around sublayers (Gemma 3).
3. **The Unembedding Bottleneck at 200k+ Vocab.** Large multilingual/code tokenizers (`V = 151,936` in Qwen3, `V = 262,208` in Gemma 3) turn the final `X_norm @ W_U` matmul into a memory bomb. Materializing FP32 logits `[1, 32768, 262208]` for just *one* 32k-token training sequence requires **`34.4 GB` of HBM**—before activations or optimizer states! Production trainers avoid OOM via fused/chunked cross-entropy kernels (e.g., Cut Cross-Entropy, Liger Kernel) that never materialize the full `[B, T, V]` tensor.
4. **Tied vs. Untied Embeddings.** Tying `W_U = Eᵀ` saves `V · d` parameters—huge for small models or mega-vocab models (on Gemma 3 12B, one `262k × 3840` table is `1.01B` params, so Gemma 3 ties embeddings). At 8B–70B with 128k–152k vocab (Llama 3, Qwen3-8B), untying costs `<15%` (shrinking to `<3%` at 70B) and slightly improves perplexity by decoupling input representations from output prediction directions.

---

## 6. 60-Second Cheat Sheet

- **Mental model:** The residual stream `[B, T, d]` is a shared communication bus. Attention moves data *between* tokens; the FFN computes and recalls facts *within* each token; both read a normalized copy and write additive deltas (`X ← X + Δ`).
- **Why depth trains:** Pre-Norm (`X + F(RMSNorm(X))`) preserves an unobstructed identity gradient highway (`∂y/∂x = I + ∂F/∂x`) from loss to layer 1, needing only one Final RMSNorm at the exit.
- **Exact shape trace:** `[B, T]` IDs → `[B, T, d]` Embed → `L × [B, T, d]` Blocks → Final Norm → `[B, T, V]` Logits → Row-wise Softmax. Training supervises all `T` rows in parallel; inference samples only row `T - 1`.
- **Parameter rule of thumb:** `N_body ≈ 12 · L · d²` (plus `V · d` once if tied, twice if untied). In real 2025–2026 GQA+SwiGLU models, **66–80% of weights live in the FFN**, not Attention.
- **Training compute rule:** `C_train ≈ 6 · N · D` FLOPs (`2·N·D` forward + `4·N·D` backward).
- **2026 production block:** Pre-RMSNorm + RoPE + GQA (often with QK-Norm) + bias-free SwiGLU FFN—decoder-only for generation and reasoning, while ModernBERT/BGE and Qwen3-Embedding split the retrieval tier.

---

**Previous:** [02. From RNNs to Self-Attention](02-from-rnns-to-attention.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [04. Positional Encoding & RoPE](04-positional-encoding-and-rope.md)
