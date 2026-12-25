[← LLM Engineering Index](../README.md) · Chapter 02 of 44 · Track: Foundations

# 02. From RNNs to Self-Attention: Why Parallel Routing Won

> **Chapter 01 turned raw text into a `T × d_model` matrix of isolated token embeddings.** Self-attention is how those tokens exchange information in one parallel GPU step—replacing the serial, lossy ring buffer of RNNs with a differentiable hash-table join across the entire context.

---

## 1. The Engineering Problem

After tokenization and embedding lookup, your prompt is a sequence of `T` independent vectors `[x_1, ..., x_T]`. Each row knows its own identity, nothing else. To predict the next token in *"The server that the load balancer drained was finally..."*, the model must route signal from *"server"* across every intervening word to *"was"*.

For two decades, sequence models solved this with **Recurrent Neural Networks (RNNs)**—a weight-shared `for` loop maintaining a single hidden state `h_t` of fixed width `d_h`:

```text
h_t = tanh(W_h · h_{t-1} + W_x · x_t + b_h)
```

Think of `h_t` as a **fixed-size ring buffer** (or a single lossy checkpoint). Every new token gets folded into the exact same `d_h` floats, and every prediction reads solely from that compressed state.

Unrolled over a sequence of length `T`, an RNN is a `T`-layer deep network applying the same matrix `W_h` at every step. During **Backpropagation Through Time (BPTT)**, gradients flow backward by multiplying `(t − k)` copies of `diag(tanh') · W_h`—a geometric chain:

```text
Step decay ~0.9:  0.9^100 ≈ 0.00003   (vanishing -> stops learning)
Step gain  ~1.1:  1.1^100 ≈ 13,780    (exploding -> NaN)
```

Gradient clipping caps explosion, but you cannot rescale a zero back to life. Even in practice, teams ran *truncated BPTT*—chopping sequences into 35–256 token windows and detaching gradients at chunk boundaries, a tacit admission that long-range credit assignment was broken.

**LSTMs** (1997) and **GRUs** (2014) rescued gradients by adding a gated additive cell state—`c_t = f_t ⊙ c_{t-1} + i_t ⊙ c̃_t` (learned forget/write valves)—effectively inventing residual gradient highways 18 years before ResNets. Yet even the best gated RNNs slammed into three hardware and information walls that gating cannot fix:

- **Serial compute starves GPUs:** Computing `h_t` blocks on `h_{t-1}`. A 4,096-token training sequence forces 4,096 dependent sequential steps, leaving thousands of GPU tensor cores idle because you cannot parallelize across time.
- **Fixed-width state bottleneck:** Whether an input is 8 tokens or 8,000 tokens, the entire past gets crushed into one `d_h`-float vector. In seq2seq translation, accuracy fell off a cliff past ~30 words simply because the state ran out of bits.
- **`O(T)` information path length:** For token 1 to reach token 1,000, signal must survive 999 recurrent updates without being overwritten or decayed.

**Bahdanau attention** (2014) broke the state wall first: instead of handing an RNN decoder only the final encoder state, keep *all* encoder states and compute a dynamic softmax-weighted average at every step. Three years later, *Attention Is All You Need* (2017) took the logical leap: **if content-addressed weighted lookup is doing the real routing, delete the serial `for` loop completely.**

---

## 2. The Mental Model in One Picture

Dropping recurrence trades a serial, lossy chain for a parallel, all-to-all routing graph:

```text
RNN / LSTM (Serial Ring Buffer, Path = O(T))
------------------------------------------------------------
  x_1       x_2       x_3                 x_T
   |         |         |                   |
   v         v         v                   v
 [Cell] -h1->[Cell] -h2->[Cell] -...-> [Cell] --> h_T
  (Step t blocks on h_{t-1}. One fixed vector holds ALL past.)

Self-Attention (Parallel Soft Hash Join, Path = O(1))
------------------------------------------------------------
  x_1       x_2       x_3                 x_T
   |         |         |                   |
   +----+----+----+----+-------+-----------+
        |    |    |            |
   [ All-to-All Q · Kᵀ Matrix Multiply (1 GPU Kernel) ]
        |    |    |            |
   v         v         v                   v
  o_1       o_2       o_3                 o_T
  (Every token queries every prior token directly in parallel.)
```

In systems terms: an RNN streams your context through a fixed-size accumulator; self-attention keeps the entire context materialized in memory and runs a **differentiable soft hash-table join** across every pair of tokens simultaneously.

---

## 3. How It Actually Works

### 3.1 Query, Key, Value: The Differentiable Hash-Table Join

A standard hash table runs a *hard* lookup: match a query against keys and return the single matching value. Hard lookups (`argmax`) have zero gradient almost everywhere, so gradient descent cannot train them.

Self-attention relaxes this into a **soft, differentiable lookup**. Each token vector `x_i` is pushed through three separate learned linear projections (`W_Q`, `W_K`, `W_V`) so every token plays three decoupled roles at once:

- **Query (`q_i = x_i · W_Q`):** *"What am I looking for right now?"* (e.g., a verb checking for its singular subject).
- **Key (`k_j = x_j · W_K`):** *"What index label do I advertise?"* (e.g., *"I am a singular noun in subject position"*).
- **Value (`v_j = x_j · W_V`):** *"What payload do I return if matched?"* (the semantic features copied into the querying token).

Separating `W_K` and `W_V` mirrors separating a database index column from the row payload: token `i` can match token `j` on *syntactic role* (`q_i · k_j`) while pulling in token `j`'s *meaning* (`v_j`).

Scoring every `(query, key)` pair is one matrix multiply (`GEMM`), followed by scaling, optional masking, row-wise `softmax`, and a value blend:

```text
Attention(Q, K, V) = softmax( (Q · Kᵀ) / √d_k + M ) · V
```

### 3.2 Why Divide by `√d_k`? (Variance Intuition + Micro-Example)

That `1 / √d_k` divisor is not a magic tuning constant—it is derived from variance math to prevent gradient death at initialization.

Suppose the entries of query `q` and key `k` (each of width `d_k`) are independent random variables with mean `0` and variance `1`. Their dot product sums `d_k` independent products:

```text
s = q · k = q_1·k_1 + q_2·k_2 + ... + q_{d_k}·k_{d_k}
Var(q_m · k_m) = 1   →   Var(s) = d_k   →   StdDev(s) = √d_k
```

At a standard head dimension `d_k = 64`, raw scores fluctuate with standard deviation `√64 = 8` (2σ swings hit `±16`). Feed large logits into `softmax` and the distribution collapses into a near one-hot spike. Because the softmax Jacobian is `diag(p) − p·pᵀ` (diagonal `p_i · (1 − p_i)`), any saturated weight near `1` or `0` kills the backward gradient to `W_Q` and `W_K`:

```text
Saturation Check (d_k = 64, √d_k = 8, raw scores = [16, 10, 0]):

  Unscaled: softmax([16, 10, 0])
    -> weights ≈ [0.9975, 0.0025, 0.0000]  (saturated one-hot!)
    -> max grad p(1-p) ≈ 0.0025            (routing freezes)

  Scaled (/ 8): softmax([2.00, 1.25, 0.00])
    -> weights ≈ [0.622,  0.294,  0.084 ]  (soft, trainable)
    -> max grad p(1-p) ≈ 0.235             (~94× stronger grad!)
```

Dividing by `√d_k` restores unit variance (`Var(s / √d_k) = d_k / d_k = 1`) for any head width, keeping `softmax` in its responsive regime. Notice *which* weights suffer when `softmax` saturates:

```text
Backward Gradient Gate:
  dL/dO --+--> Aᵀ · (dL/dO) ------> trains W_V (bypasses softmax)
          +--> (dL/dO) · Vᵀ
                 --> Softmax Jacobian J = diag(p) - p·pᵀ  <-- GATE
                 --> / √d_k  --> trains W_Q and W_K (routing!)
```

Value projections (`W_V`) bypass `softmax`, but every gradient that teaches the model *who should attend to whom* (`W_Q`, `W_K`) must squeeze through `J`. Keep `softmax` unsaturated, or routing freezes.

### 3.3 Causal Masking: One Parallel Pass for Autoregressive Training

Unmasked self-attention lets every token inspect future positions—fine for bidirectional encoders, catastrophic for next-token prediction (token `i` would just read token `i + 1` and cheat).

To enforce causality without bringing back a serial loop, we add a **causal mask `M`** before `softmax`: `0` on and below the diagonal (`j ≤ i`), and `-∞` strictly above it (`j > i`). Because `exp(-∞) = 0`, future tokens get zero weight and drop cleanly out of the normalization denominator:

```text
Causal Mask M (added to Q·Kᵀ / √d_k before softmax, T = 4):

             Keys j (tokens being read)
             k_1    k_2    k_3    k_4
           +---------------------------+
  q_1 (t1) |  0    -inf   -inf   -inf  | -> attends to [t1]
  q_2 (t2) |  0      0    -inf   -inf  | -> attends to [t1..t2]
  q_3 (t3) |  0      0      0    -inf  | -> attends to [t1..t3]
  q_4 (t4) |  0      0      0      0   | -> attends to [t1..t4]
           +---------------------------+
```

This single trick is the engine behind Transformer training speed: **one forward pass produces `T` legal next-token predictions in parallel**, scored against `T` shifted targets simultaneously.

### 3.4 End-to-End 3-Token Trace (By Hand)

Trace the full pipeline on `T = 3` tokens with `d_k = 2` (`√d_k = √2 ≈ 1.414`) after projection into `Q, K, V`:

```text
Q = [[2, 0],   K = [[2, 0],   V = [[8, 0],
     [1, 1],        [0, 2],        [0, 8],
     [0, 2]]        [1, 1]]        [4, 4]]

1. Scores S = Q·Kᵀ          2. Scaled + Causal Mask (S/√2 + M)
   [[4, 0, 2],                 [[2.828, -inf,  -inf ],
    [2, 2, 2],                  [1.414, 1.414, -inf ],
    [0, 4, 2]]                  [0.000, 2.828, 1.414]]

3. Softmax rows -> A        4. Output O = A·V
   [[1.000, 0.000, 0.000],     [[8.00, 0.00],  <- t1: self only
    [0.500, 0.500, 0.000],      [4.00, 4.00],  <- t2: 50/50 mix
    [0.045, 0.768, 0.187]]      [1.11, 6.89]]  <- t3: pulls v_2
```

Notice token 3: its query `[0, 2]` aligns strongly with token 2's key `[0, 2]`, so `76.8%` of its attention weight snaps onto token 2 and pulls `v_2 = [0, 8]` into `o_3`. Production attention is this exact calculation—just with `T` in the tens of thousands and `d_k = 64–128`.

### 3.5 Multi-Head Attention: Parallel Specialized Indexes

A single attention map forces every token to cram every relationship—local grammar, long-range coreference, code bracket matching, factual lookup—into one probability distribution summing to 1.

**Multi-Head Attention (MHA)** solves this like adding **multiple specialized indexes to the same database table**. Instead of one wide projection of size `d_model`, we split `d_model` across `h` parallel heads, each operating in a narrower subspace of width `d_k = d_model / h`:

- Each head `l ∈ 1..h` owns independent `W_Q, W_K, W_V` slices and learns its own routing pattern (previous-token heads, induction heads, syntactic heads) in parallel.
- Because `h × d_k = d_model`, total projection FLOPs equal a single full-width head—parallel specialization costs zero extra compute.
- All `h` head outputs (`[B, h, T, d_k]`) are concatenated back to `[B, T, d_model]` and fused across heads by a final learned matrix `W_O` (`d_model × d_model`). Without `W_O`, head 1's features would stay trapped in coordinates `0..63` and head 2's in `64..127` with no cross-head mixing inside the attention block.

```text
Multi-Head Split & Re-Mix (h parallel indexes, d_k = d_model / h):

              X  [B, T, d_model]
        +-----------+-----------+
        v           v           v
   [ Head 1 ]  [ Head 2 ] ... [ Head h ]   each: [B, T, d_k]
        +-----------+-----------+
                    v
         Concat  [B, T, d_model]
                    v
         Linear W_O (d_model × d_model)    cross-head fusion
                    v
         Output  [B, T, d_model]
```

*(Note on Cross-Attention: Decoder-only LLMs use **self-attention**, where `Q, K, V` all come from the same sequence `X`. In multimodal or encoder-decoder models, **cross-attention** runs the exact same formula with `Q` from the text stream and `K, V` from image patches or an encoder—yielding a rectangular `T_dec × T_enc` score matrix with no causal mask.)*

### 3.6 End-to-End Tensor Shapes & The `O(T²)` Wall

Tracking every tensor shape (batch `B`, sequence length `T`, heads `h`, head dim `d_k = d_model / h`) pinpoints where attention's scaling cliff lives:

```text
Input X:                 [B, T, d_model]
  |-- Proj W_Q,W_K,W_V   -> [B, T, d_model] (×3)
  |-- Reshape h heads    -> [B, h, T, d_k]  (d_k = d_model / h)
  |-- Scores Q·Kᵀ / √d_k -> [B, h, T, T]    <-- O(T²) wall!
  |-- Mask M + Softmax   -> [B, h, T, T]    (lower-triangular)
  |-- Blend Values A·V   -> [B, h, T, d_k]
  |-- Concat h heads     -> [B, T, d_model]
  +-- Output Proj W_O    -> [B, T, d_model] (residual-ready)
```

Linear projections scale as `O(T · d_model²)`—strictly linear in context length. The quadratic wall is `Q · Kᵀ`, producing `T × T` scores per head: **`O(T² · d_model)` compute and `O(h · T²)` naive memory**. Do the back-of-the-envelope math at `128K` (`131,072`) tokens in `bf16` (2 bytes/float):

| Model | `d_model` / `h` / `d_k` | 1-Head `T×T` @ 128K | All-Head `T×T` (1 Layer) |
| :--- | :--- | :--- | :--- |
| **GPT-2 Small** | `768` / `12` / `64` | `32 GiB` | `384 GiB` |
| **Llama-3 8B** | `4096` / `32` / `128` | `32 GiB` | `1.0 TiB` |
| **Llama-3 70B** | `8192` / `64` / `128` | `32 GiB` | `2.0 TiB` |

Notice two industrial realities immediately: first, models scale by growing `h`, keeping `d_k` pinned at `64–128`; second, materializing the raw `T × T` score matrix at 128K context requires **2 TiB for a single layer**—which is why FlashAttention (Chapter 24) never writes `T × T` to HBM, and why inference caches `K, V` in a **KV cache** (Chapter 27) that grows linearly with `T` and becomes the dominant serving VRAM bottleneck.

---

## 4. What Ships in Production (2025–2026)

Dense causal self-attention remains the **gold standard for sharp associative recall**—needle-in-a-haystack lookup, exact copying, and multi-hop reasoning across long prompts—because no history is compressed away before the query arrives. Production models keep softmax attention as their recall backbone, typically upgraded with Grouped-Query Attention (GQA) or Multi-Head Latent Attention (MLA) to slash KV-cache size ([Chapter 06](../02-modern-architectures/06-attention-variants-mha-gqa-mla.md)).

Yet 2025–2026 delivered a full-circle architectural twist: **recurrence came back—redesigned for GPU tensor cores.**

Modern linear-attention and state-space models (**Mamba-2**, **Gated DeltaNet**, **Kimi Delta Attention**) fix every flaw of 1990s RNNs with three breakthroughs:

- **Linear state transitions → parallel chunkwise training:** Removing `tanh` from the recurrent loop lets training reformulate recurrence as chunked matrix multiplications that saturate GPU tensor cores in `O(T)` time.
- **Matrix-valued state instead of a single vector:** Each head maintains a `d_k × d_k` associative memory matrix `S_t` rather than a `d_k` vector—multiplying memory capacity by `d_k`× while staying `O(1)` in context length during decoding.
- **Data-dependent decay + delta-rule updates:** Instead of blindly adding keys until memory overflows, gated delta rules explicitly erase stale associations before writing new ones.

Because pure linear recurrences still trail full attention on exact long-range copying, 2025–2026 frontier architectures ship **hybrid stacks** interleaving linear-recurrent layers with sparse islands of full attention:

```text
Typical 2025-2026 3:1 Hybrid Block (e.g., Qwen3.5 / Kimi Linear)
------------------------------------------------------------
  [ Layer 1: Linear Recurrence (GDN / KDA)   ] -> O(1) state
  [ Layer 2: Linear Recurrence (GDN / KDA)   ] -> O(1) state
  [ Layer 3: Linear Recurrence (GDN / KDA)   ] -> O(1) state
  [ Layer 4: Full Softmax Attn (GQA / MLA)   ] -> Exact recall
        (Repeat across depth -> 75% smaller KV cache!)
```

- **Qwen3-Next & Qwen3.5 (Alibaba, 2025–2026):** Interleave **Gated DeltaNet** layers with full gated attention in a **3:1 ratio**, cutting long-context prefill and KV-cache costs by over half while keeping 256K+ recall sharp.
- **Kimi Linear (Moonshot AI, late 2025):** Pairs **Kimi Delta Attention (KDA)** (fine-grained channel-wise gated delta recurrence using hardware-efficient DPLR kernels) with **MLA** full-attention layers, reducing KV cache by up to **75%** and accelerating 1M-context decoding up to **6×** while matching or beating full-attention baselines.
- **Nemotron-H (NVIDIA, 2025–2026):** Replaces ~92% of self-attention layers with **Mamba-2** SSM blocks, keeping ~8% GQA self-attention layers for global retrieval—delivering **3×–6× higher throughput** on long chain-of-thought reasoning traces where pure Transformer KV caches choke.

We dive deep into these hybrid linear/SSM and sparse-attention architectures in **Chapter 09 (Long Context, Sparse & Hybrid Linear/SSM Attention)**.

---

## 5. Trade-Offs & Production Gotchas

| Mechanism | Train Parallelism | Prefill / Decode Cost | Memory & Recall Profile |
| :--- | :--- | :--- | :--- |
| **RNN / LSTM** | Poor (`O(T)` serial) | `O(T)` / `O(1)` step | `O(1)` state; lossy recall |
| **Dense Self-Attention** | Full (1 GEMM) | `O(T²)` / `O(T)` step | `O(T)` KV cache; exact recall |
| **Hybrid Linear + Attn** | Full (chunked GEMM) | `O(T)` dom. / near-`O(1)` | 70–90% less KV; strong recall |

### Production Gotchas Engineers Hit in the Wild

- **Attention Sinks (Softmax's Sum-to-1 Tax):** Because every `softmax` row must sum to `1.0`, a head with *nothing* relevant to read still has to park its probability mass somewhere. Autoregressive models spontaneously hijack the earliest tokens (especially `<BOS>`) as garbage-collector **attention sinks**. Evicting token 0 in a naive sliding-window KV cache makes generation collapse into gibberish (the *StreamingLLM* discovery). Modern 2025–2026 models increasingly add a **learnable per-head sink logit** inside the `softmax` denominator so heads can abstain without polluting real tokens.
- **The Quadratic Prefill Cliff:** **FlashAttention** (Chapter 24) fuses `Q·Kᵀ`, masking, `softmax`, and `A·V` into on-chip SRAM tiles—dropping HBM memory from `O(T²)` to `O(T)`. Crucially, it **does not reduce `O(T²)` FLOPs**. Jumping from 4K to 128K tokens still multiplies raw prefill attention compute by **1,024×**, driving chunked prefill, prefix caching, and hybrid linear backbones.
- **Softmax Overflow & Logit Blow-Up:** Raw `exp(x)` overflows `fp16` at `x ≈ 11` and `bf16` at `x ≈ 89`. Every production kernel runs **safe softmax** (`exp(x − max(x))` accumulated in `fp32`). Even then, `Q·Kᵀ` logits can drift upward mid-training and trigger loss spikes—so modern models (Qwen3, Gemma 3, GLM-4.5) apply **QK-Norm** (RMSNorm on `Q` and `K` before the dot product).
- **Training Parallelism ≠ Inference Parallelism:** Causal masking makes training compute-bound and parallel across `T`. Autoregressive decoding, however, emits one token at a time—flipping attention into an **HBM memory-bandwidth-bound** loop dominated by streaming the KV cache (Chapter 27).
- **Zero Native Sense of Token Order:** Pure `Q·Kᵀ` is a permutation-equivariant set operation—shuffle the rows of `X` and unmasked attention just shuffles the outputs identically. Models require explicit positional injection like **RoPE** ([Chapter 04](04-positional-encoding-and-rope.md))—though hybrid stacks like Kimi Linear and Nemotron-H can drop positional embeddings (`NoPE`) on their attention layers because their interleaved recurrent layers already encode order!

---

## 6. 60-Second Cheat Sheet

- **Why RNNs lost:** Serial `h_t = f(h_{t-1}, x_t)` starves GPUs, crushes unbounded history into a fixed-width ring buffer, and imposes an `O(T)` path length. LSTMs fixed vanishing gradients with additive gated highways, not serial compute or fixed state.
- **Core Self-Attention equation:** `softmax((Q · Kᵀ) / √d_k + M) · V`—a differentiable soft hash-table join where `Q` queries, `K` indexes, and `V` delivers payload in `O(1)` path length.
- **Why `1 / √d_k`:** Unit-variance `q` and `k` yield dot products with variance `d_k`. Dividing by `√d_k` prevents `softmax` from saturating to one-hot spikes where gradients (`p(1 − p)`) die.
- **Causal mask (`M`):** `-∞` above the diagonal (`j > i`) blocks future peeking and turns autoregressive training into one parallel pass producing `T` next-token predictions at once.
- **Multi-Head Attention:** Splits `d_model` across `h` heads (`d_k = d_model / h`, typically `64–128`) for parallel specialized routing at the same FLOPs as one wide head, then merges via `W_O`.
- **The `O(T²)` bill & 2026 synthesis:** `Q·Kᵀ` scales quadratically in prefill compute (`32 GiB/head` naive memory at 128K) and grows an `O(T)` KV cache at decode—bringing GPU-parallel *linear recurrences* (Mamba-2, Gated DeltaNet, KDA) back inside **hybrid stacks** (Qwen3.5, Kimi Linear, Nemotron-H).
- **Next step:** Self-attention alone is just a linear blend of values—without residual streams, normalization, and non-linear FFNs wrapped around it, stacking attention collapses. That complete unit is **Chapter 03: The Transformer Block End-to-End**.

---

**Previous:** [01. Tokenization & Embeddings](01-tokenization-and-embeddings.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [03. The Transformer Block End-to-End](03-the-transformer-block-end-to-end.md)
