[← LLM Engineering Index](../README.md) · Chapter 25 of 44 · Track: GPU Systems & Parallelism

# 25. 5D Parallelism (DP, TP, PP, CP, Wide-EP) & Collectives

> **5D parallelism is topology-aware distributed sharding: a 10×–36× bandwidth cliff separates in-rack NVLink (`900–3,600 GB/s`) from cross-node InfiniBand/RoCE (`50–100 GB/s`), and that cliff dictates every single partition boundary. Put the chattiest collective on the fastest wire, hide every remaining transfer behind Tensor Core math, and never add a parallelism axis until memory or latency forces your hand.**

---

## 1. The Engineering Problem

Chapter 24 squeezed every last drop of HBM bandwidth and Tensor Core utilization out of a **single GPU** using fused Triton kernels and FlashAttention-2/3/4. Now zoom out to the cluster: how do you map a **70B–1T parameter model** across **64 to 100,000 GPUs** without letting network stalls crush your Model FLOPs Utilization (MFU)?

In [Chapter 17](../03-pretraining-and-finetuning/17-distributed-training-at-scale.md), we hit the **16 bytes/param** static memory wall (`1.12 TB` for a 70B dense model; `> 10 TB` for a 671B–1T model) and solved basic sharding with **Data Parallelism (DP / ZeRO / FSDP2)**. Pure DP, however, slams into four walls it cannot cross alone:

- **Single-layer compute & memory wall:** Even FSDP2 must All-Gather a full layer's weights onto one GPU before running its GEMM. When layers grow massive—or during low-latency inference—you must split individual matmuls (**TP**).
- **Depth & cross-node scaling wall:** At 16,000+ GPUs, streaming FSDP2 weight gathers over slow inter-node fabric stalls compute. You need cheap point-to-point cuts across layers (**PP**).
- **Ultra-long context wall:** At `128K–1M+` tokens, even `batch = 1` blows past a single GPU's HBM in activations and KV cache. You must shard the sequence dimension itself (**CP**).
- **Sparse MoE capacity wall:** Frontier models pack `128–384` routed experts ([Chapter 08](../02-modern-architectures/08-mixture-of-experts-moe.md)). Replicating experts wastes terabytes of VRAM; sharding them across GPUs demands high-throughput token routing (**Wide-EP**).

Every parallelism axis relieves one wall and introduces a specific collective communication pattern. Your job is matching each pattern to the interconnect tier that can afford it.

---

## 2. The Mental Model in One Picture

Think of an AI cluster as a strict **bandwidth pyramid**. Crossing a tier boundary costs an order of magnitude in bandwidth—so you nest the 5 parallelism dimensions from innermost (highest traffic) to outermost (lowest traffic):

```text
  PART A: INTERCONNECT HIERARCHY -> 5D PARALLELISM MAPPING
  ===================================================================
  Fabric Tier      BW / GPU (Bi-Dir)    Best-Fit Axis (Collective)
  -------------------------------------------------------------------
  In-Node / Rack   900 - 3,600 GB/s     TP + SP  (All-Reduce / RS+AG)
  NVLink / NVL72   (H100->B200->Rubin)  Wide-EP  (All-to-All MoE)
        |                               CP       (Ulysses / Ring KV)
        |  <--- 10x - 36x BANDWIDTH CLIFF --->
        v
  Cross-Node IB /  50 - 100 GB/s        PP       (Tiny P2P Send/Recv)
  RoCE (400-800G)  (CX-7 / CX-8 NIC)    DP/ZeRO1 (1x All-Reduce/step)

  PART B: MEGATRON TP COLUMN -> ROW SPLIT (1 ALL-REDUCE PER FFN)
  ===================================================================
  X [B*T, d] (replicated across TP ranks)
       |
       +-------------------+-------------------+
       v  W1 split by COLS                     v  W1 split by COLS
  GPU0: X @ W1_col0                       GPU1: X @ W1_col1
       |  [B*T, d_ff/2]  (NO COMM!)            |  [B*T, d_ff/2]
       v                                       v
  SwiGLU(Z0) (local elementwise)          SwiGLU(Z1) (local)
       |                                       |
       v  W2 split by ROWS                     v  W2 split by ROWS
  GPU0: Z0 @ W2_row0 -> partial Y0        GPU1: Z1 @ W2_row1 -> Y1
       +-------------------+-------------------+
                           v
           All-Reduce (Sum): Y = Y0 + Y1   (or RS for SP!)
```

Notice the elegance of Part B: the fat intermediate `d_ff` activation (`~2.7×–4×` wider than `d`) **never touches the wire**. Only the narrow residual stream `[B·T, d]` synchronizes.

---

## 3. How It Actually Works

### 3.1 Collective Primitives (The Networking Alphabet)

Every distributed training and inference framework compiles down to five NCCL / NVSHMEM primitives. Let `S` (or `Ψ` for full model gradients) be the tensor size in bytes across `P` ranks:

| Primitive | What Moves Per Rank | Ring Bytes / GPU | Primary Use |
| :--- | :--- | :--- | :--- |
| **All-Gather** | `1/P` shard → full `S` | `((P-1)/P) · S` | FSDP2 weights, SP, CP |
| **Reduce-Scatter** | Full `S` → `1/P` sum | `((P-1)/P) · S` | FSDP2/ZeRO grads, SP |
| **All-Reduce** | Full `S` → full sum | `2·((P-1)/P) · S` | DDP grads, TP outputs |
| **All-to-All** | Distinct `1/P` to each | `((P-1)/P) · S` | MoE EP, Ulysses CP |
| **P2P Send/Recv** | Boundary activation | `1 · S_act` | PP stages, Ring CP |

```text
  THE 4 COLLECTIVES AT A GLANCE (3 RANKS)
  ===================================================================
  All-Gather:       [A . .]     [A B C]
                    [. B .] --> [A B C]   (gather 1/P shards -> full)
                    [. . C]     [A B C]

  Reduce-Scatter:   [a0 b0 c0] --> [Sa .  . ]
                    [a1 b1 c1] --> [.  Sb . ]  (sum, keep 1/P shard)
                    [a2 b2 c2] --> [.  .  Sc]

  All-Reduce:       [a0 b0 c0] --> [Sa Sb Sc]  (= RS + AG, full sum)

  All-to-All:       [x00 x01 x02] --> [x00 x10 x20]  (transpose:
                    [x10 x11 x12] --> [x01 x11 x21]   rank i sends
                    [x20 x21 x22] --> [x02 x12 x22]   chunk j -> j)
```

Three systems laws govern every collective you will ever debug:

- **All-Reduce is literally Reduce-Scatter + All-Gather:** In a bandwidth-optimal Ring All-Reduce, each GPU transmits `2 · ((P - 1) / P) · Ψ ≈ 2·Ψ` bytes regardless of `P`. That `P`-independence is why DP scales to `10,000+` GPUs without bandwidth exploding.
- **All-to-All is the hardest collective to scale:** Every GPU sends a *unique* shard to every other GPU (a distributed matrix transpose). Unlike All-Reduce, there is no in-network reduction; cross-bisection fabric traffic scales linearly with `P`, saturating network switches fast.
- **Bandwidth-bound vs. latency-bound:** Large gradient syncs (`> 64 MB`) are bandwidth-bound (`time ≈ bytes / BW`)—fix them with overlap or FP8 quantization. Tiny per-layer syncs (`< 1 MB`, e.g., decode-time TP or small-batch PP) are latency-bound (`time ≈ hops × µs`)—fix them with NVLink SHARP, tree topologies, or kernel fusion.

### 3.2 DP/FSDP2 + Tensor & Sequence Parallelism (TP + SP)

**Dimension 1 — DP / FSDP2 / ZeRO:** Replicates or shards weights/optimizer states across batches, syncing gradients once per step (covered in full in [Chapter 17](../03-pretraining-and-finetuning/17-distributed-training-at-scale.md)). Because gradient All-Reduce (`2·Ψ`) overlaps cleanly behind backward pass compute, DP sits outermost across InfiniBand/RoCE.

**Dimension 2 — Megatron-LM TP + SP:** Splits each Transformer block's GEMMs across `TP` GPUs:

- **FFN block:** Shard up/gate projections (`W_gate, W_up`) **column-parallel** and the down projection (`W_down`) **row-parallel**. Because SwiGLU is elementwise, you pay **1 All-Reduce** per FFN instead of 2.
- **Attention block:** Attention heads are natively independent. Shard `W_Q, W_K, W_V` **column-parallel** by head (`h / TP` heads per GPU), run FlashAttention locally with zero communication, and shard `W_O` **row-parallel**—**1 All-Reduce** per attention layer.
- **Total TP cost:** Only **2 All-Reduces per Transformer block** in forward (+ 2 in backward), NOT 4! Each moves `[B·T, d]` on the critical path—which is why **TP must stay strictly inside fast NVLink** (`TP ≤ 8` on H100/B200 HGX nodes; wider only inside a 72-GPU NVL72 rack).

Do the back-of-the-envelope math for a **70B model** (`L = 80, d = 8,192`) at `B = 1, T = 4,096` in BF16 (`TP = 8`):

```text
  70B TP=8 CRITICAL-PATH COMM BUDGET (1 STEP = 320 ALL-REDUCES)
  ===================================================================
  Residual tensor S = 4,096 * 8,192 * 2 B        =  67.1 MB
  Ring All-Reduce   = 2 * (7/8) * 67.1 MB        = 117.4 MB / GPU
  Per-step total    = 320 collectives * 117.4 MB =  37.6 GB / GPU

  On H100 NVLink (900 GB/s):   ~42 ms   (overlappable / affordable)
  On 400G IB     ( 50 GB/s):  ~752 ms   (catastrophic MFU collapse)
```

**Sequence Parallelism (SP) — The Free Activation Win:** Vanilla TP still duplicates RMSNorm, residual adds, and dropout activations (`[B·T, d]`) on every TP rank. Megatron SP shards those non-GEMM regions along sequence length `T` (`[B·T/TP, d]`) and replaces each TP **All-Reduce** (`2·((P-1)/P)·S`) with a **Reduce-Scatter** entering RMSNorm and an **All-Gather** exiting RMSNorm (`1 + 1 = 2·((P-1)/P)·S`):

```text
  TP only: [Row GEMM] -> All-Reduce -> [RMSNorm: full T] -> [Col GEMM]
  TP + SP: [Row GEMM] -> RS -> [RMSNorm: T/TP] -> AG -> [Col GEMM]
           (Exact same wire bytes, TPx smaller norm/residual VRAM!)
```

### 3.3 Pipeline Parallelism (PP), 1F1B & DeepSeek DualPipe

**Dimension 3 — PP:** Slices the `L` Transformer layers sequentially across `p` pipeline stages. Only the thin boundary activation `[B_micro, T, d]` crosses between adjacent stages via **P2P Send/Recv**, making PP ideal across slow inter-node InfiniBand links.

PP's enemy is the **pipeline bubble**—idle silicon waiting for the pipe to fill and drain. Streaming `m` micro-batches gives the classic bubble fraction:

```text
  GPipe / 1F1B Bubble Fraction  =  (p - 1) / (m + p - 1)
  Interleaved 1F1B (v chunks)   =  (p - 1) / (v * m + p - 1)

  Example (p = 8 stages, m = 32 micro-batches):
    Standard 1F1B (v = 1):  7 / (32 + 7)     = 17.9% idle
    Interleaved   (v = 4):  7 / (128 + 7)    =  5.2% idle
```

- **GPipe vs. 1F1B:** GPipe runs all `m` forwards before any backward, holding `m` micro-batches of activations in VRAM. **1F1B (One-Forward-One-Backward)** starts backward passes as soon as the pipe fills, keeping the exact same bubble while capping peak in-flight activations at `p` instead of `m`:

```text
  GPIPE vs. 1F1B TIMELINE (p = 4 STAGES, m = 4 MICRO-BATCHES)
  ===================================================================
  GPipe (holds all m=4 activations in flight at peak):
  S0: F1 F2 F3 F4  .  .  .  .  .  . B4 B3 B2 B1
  S1:  . F1 F2 F3 F4  .  .  .  . B4 B3 B2 B1  .
  S2:  .  . F1 F2 F3 F4  .  . B4 B3 B2 B1  .  .
  S3:  .  .  . F1 F2 F3 F4 B4 B3 B2 B1  .  .  .

  1F1B (frees F1 as soon as B1 runs -> <= p in flight, same bubble):
  S0: F1 F2 F3 F4  .  .  . B1  . B2  . B3  . B4
  S1:  . F1 F2 F3  .  . B1 F4 B2  . B3  . B4  .
  S2:  .  . F1 F2  . B1 F3 B2 F4 B3  . B4  .  .
  S3:  .  .  . F1 B1 F2 B2 F3 B3 F4 B4  .  .  .
```

- **Interleaved 1F1B:** Assigns each GPU `v` non-contiguous virtual stages (e.g., layers `0–1` and `16–17`), shrinking the bubble by `v×` at the cost of `v×` more P2P transfers.
- **Zero-Bubble & DeepSeek-V3 DualPipe:** Backward math splits into two independent GEMMs: activation gradient (`B`, needed immediately by the upstream stage) and weight gradient (`W`, deferrable into empty bubble slots). **DualPipe** goes further with a **bidirectional pipeline**: micro-batches enter from *both* ends of the stage chain simultaneously (every GPU holds one forward-direction chunk and one reverse-direction chunk). Crucially, DualPipe pairs one micro-batch's forward/backward compute directly against another micro-batch's **MoE All-to-All communication**, cutting bubbles near zero and hiding cross-node MoE traffic completely:

```text
  DUALPIPE OVERLAP PAIR (1 GPU STEADY-STATE EXECUTION STEP)
  ===================================================================
  Compute Stream: [ Attn Fwd (A) ][ MLP Bwd (B) ][ Attn Bwd (B) ]
  Comm Stream:    [ MoE Dispatch(A)  ][ MoE Combine(A) / A2A(B) ]
  -> Compute & All-to-All run simultaneously across opposite streams!
```

### 3.4 Context Parallelism (CP): Ring vs. Ulysses vs. USP

**Dimension 4 — CP:** When sequences hit `128K–1M+` tokens, activations and KV caches explode even at `B = 1`. CP shards the sequence dimension `T` across `P` GPUs (`T/P` tokens per rank). MLPs and RMSNorm run locally; only cross-token attention needs coordination. Three designs dominate:

- **Ring Attention (P2P KV Ring):** Each GPU pins its `Q` shard `[T/P, h]` and circulates `K, V` blocks clockwise around a `P`-GPU ring, accumulating exact attention via FlashAttention's online softmax (Chapter 24). P2P transfers overlap with FlashAttention compute—memory stays `O(T/P)` and scales to arbitrary `P`, independent of head count.
- **DeepSpeed Ulysses (All-to-All Head Transpose):** Runs an **All-to-All** before attention to transpose `[T/P, h]` ↔ `[T, h/P]`, runs standard FlashAttention locally over the *full* sequence on `h/P` heads, then runs a second All-to-All back to `[T/P, h]`. Lower latency and simpler causal masking than Ring, **but hard-capped at `P ≤ n_kv_heads`** (e.g., `P ≤ 8` on GQA-8 models unless you duplicate KV heads!).
- **All-Gather CP (GQA Special Case):** With GQA ([Chapter 06](../02-modern-architectures/06-attention-variants-mha-gqa-mla.md)), `K, V` are `8×–16×` smaller than `Q`. Llama 3 simply All-Gathers `K, V` across the CP group—trivial to pair with packed document attention masks.
- **Hybrid USP (Unified Sequence Parallelism):** Factors `CP = U × R`: run **Ulysses All-to-All** inside the fast NVLink domain (`U ≤ n_kv_heads`) and **Ring P2P** across nodes (`R`), combining Ulysses's low intra-node latency with Ring's unlimited context scaling.

```text
  RING ATTENTION vs. DEEPSPEED ULYSSES (P = 4 CP RANKS)
  ===================================================================
  Ring Attention (Q stays pinned; KV hops clockwise around ring):
    [G0: Q0] --KV--> [G1: Q1] --KV--> [G2: Q2] --KV--> [G3: Q3]
       ^                                                   |
       +--------------------- KV ring ---------------------+
    * Scales past n_kv_heads; pair chunks (i, 2P-1-i) for causal bal.

  DeepSpeed Ulysses (All-to-All transposes sequence <-> head axis):
    Before Attn:  GPU i holds [T/P, h]   (partial seq, all heads)
        |  All-to-All #1 (split heads, gather full seq)
        v
    FlashAttn:    GPU i holds [T, h/P]   (FULL seq, local heads)
        |  All-to-All #2 (restore sequence sharding)
        v
    After Attn:   GPU i holds [T/P, h]   (capped at P <= n_kv_heads!)
```

### 3.5 Wide-EP (Expert Parallelism) & The 5D Mapping Formula

**Dimension 5 — Wide-EP:** Modern frontier MoEs route each token to top-`k` of `128–384` experts ([Chapter 08](../02-modern-architectures/08-mixture-of-experts-moe.md)). Expert Parallelism shards those experts across `EP` GPUs (`N_exp / EP` experts per rank). Every MoE layer executes a two-hop shuffle:

```text
  Tokens on DP/CP ranks -> Router picks top-k experts
    1. All-to-All DISPATCH: mail each token to its expert's GPU
    2. Local Grouped GEMM:  run local experts on arrived tokens
    3. All-to-All COMBINE:  mail weighted outputs back home
```

**Why Wide-EP (`EP = 64–72`) became the 2025–2026 star:**
- **Training (DeepSeek-V3 + DeepEP):** Spreading 256 routed experts across `EP = 64` (8 nodes × 8 GPUs) puts only 4 experts per GPU. Custom **DeepEP** kernels fuse NVLink intra-node forwarding with GPUDirect RDMA over InfiniBand, while node-limited routing caps each token to at most `M = 4` nodes so RDMA never bottlenecks.
- **Inference (Attention-DP + MoE-EP on NVL72):** During MoE decode, standard `TP=8` duplicates KV cache if `TP > n_kv_heads` and forces every GPU to stream `256/8 = 32` experts out of HBM every token step (pure HBM-bandwidth starvation). Switching to **Attention-DP + Wide-EP (`EP = 36–72`)** gives every GPU distinct user requests during attention (zero KV duplication!) and only `4–7` experts per GPU during MoE, running the Dispatch/Combine All-to-All natively across the **Blackwell GB200 NVL72** `1.8 TB/s` NVLink 5 fabric:

```text
  WIDE-EP SERVING ON GB200 NVL72 (ATTENTION-DP + MOE-EP)
  ===================================================================
  Attention (DP=72):  Each GPU decodes DISTINCT user batches & KV!
                      (Zero KV duplication across the 72 GPUs)
         |
         v  NVLink 5 All-to-All DISPATCH (1.8 TB/s per GPU!)
  MoE FFN (EP=72):    Each GPU holds only ~4 experts (not 32+!)
                      -> 8x less HBM weight traffic per decode step!
         |
         v  NVLink 5 All-to-All COMBINE -> back to each user's GPU
```

**The 5D Cluster Formula (And How EP Folds Into DP):**
Dense models multiply 4 orthogonal axes: `N_gpus = TP × CP × PP × DP`. In MoE models, **EP does not add a separate outer multiplier—it borrows ranks from the DP axis** (`DP_attn = EP × DP_exp`):

```text
  5D MoE Formula:   N_gpus = TP * CP * PP * EP * DP_exp
                    (where Attention/Dense DP = EP * DP_exp)

  Worked Example 1 — Llama 3 405B (Dense, 16,384 H100s):
    8K Pretrain:    TP=8 * CP=1  * PP=16 * DP=128 = 16,384 GPUs
    131K Extension: TP=8 * CP=16 * PP=16 * DP=8   = 16,384 GPUs

  Worked Example 2 — DeepSeek-V3 671B (MoE, 2,048 H800s):
    4K Pretrain:    TP=1 * CP=1  * PP=16 * EP=64 * DP_exp=2 = 2,048
                    -> Dense/MLA params see DP_attn = 64 * 2 = 128
                       (sharded via ZeRO-1 across 128 ranks!)
```

**The Golden Mapping Heuristic:** Map innermost-to-outermost down the link hierarchy:
`TP/SP & Wide-EP (NVLink / NVL72) → CP (Node / Pod) → PP (Cross-Node IB) → DP/ZeRO-1 (Full Cluster)`.

---

## 4. What Ships in Production (2025–2026)

- **Llama 3 405B (Meta — 4D Dense Reference):** Trained on **16,384 H100s** with `TP=8` inside each 8-GPU NVLink node, `PP=16` across 126 layers (with interleaved stages and adjusted first/last stage layer counts for embedding/LM-head balance), and `FSDP` DP. Meta dynamically re-laid out the exact same cluster mid-run—trading `DP=128, CP=1` during 8K pretraining for `DP=8, CP=16` (All-Gather CP) during 131K context extension—sustaining `380–430 TFLOPs/GPU` (`~38–43%` MFU).
- **DeepSeek-V3 671B (DeepSeek — 5D MoE Co-Design):** Trained on **2,048 H800s** (with export-capped `400 GB/s` NVLink) using **`TP=1, PP=16` (DualPipe), `EP=64`, and ZeRO-1 `DP=128`**. By combining FP8 GEMMs, MLA's tiny KV footprint, selective recomputation, and DualPipe + **DeepEP** open-source NVLink/RDMA kernels, DeepSeek eliminated TP entirely—avoiding critical-path All-Reduces on bandwidth-constrained links.
- **Blackwell GB200 NVL72 Wide-EP Serving (NVIDIA / SGLang / vLLM / TRT-LLM):** NVL72 unifies **72 Blackwell GPUs** into one **130 TB/s** (`1.8 TB/s` bidirectional per GPU) NVLink 5 domain. Serving DeepSeek-R1/V3 and Kimi-class MoEs with **Wide-EP (`EP = 32–72`)**, **Attention-DP** (`enable-dp-attention` + `enable-ep-moe` in SGLang/vLLM orchestrated by NVIDIA Dynamo), and NVFP4 DeepGEMM delivers **1.8×–2.3× higher per-GPU output throughput** than narrow `EP=8` setups by crushing HBM weight-load bottlenecks and keeping All-to-All strictly inside NVLink.
- **PyTorch `DeviceMesh` (`torchtitan`) & Megatron-Core:** Both flagship training stacks now express 4D/5D grids declaratively over a multi-dimensional `DeviceMesh` + `DTensor` rather than brittle hand-rolled process groups:

```python
from torch.distributed.device_mesh import init_device_mesh

# 1,024-GPU dense 4D grid: outermost (IB) -> innermost (NVLink)
mesh = init_device_mesh(
    "cuda",
    mesh_shape=(8, 8, 2, 8),           # 8*8*2*8 = 1,024 GPUs
    mesh_dim_names=("dp", "pp", "cp", "tp"),
)
# TP=8 strictly inside 1 NVLink node; PP & DP ride IB/RoCE
```

---

## 5. Trade-Offs & Production Gotchas

| Axis | Shards | Collective | Fabric Rule |
| :--- | :--- | :--- | :--- |
| **DP / FSDP2** | Batch (+ state) | `All-Reduce` / `RS+AG` | Cross-node IB/RoCE |
| **TP + SP** | Matmuls + norms | `RS + AG` (`2×`/layer) | Strictly NVLink |
| **PP** | Layer depth | `P2P Send/Recv` | Cross-node IB/RoCE |
| **CP** | Sequence `T` | Ring `P2P` / `A2A` | NVLink / nearby pod |
| **Wide-EP** | MoE experts | `All-to-All` (`2×`/MoE) | NVLink / NVL72 / RDMA |

Five production failure modes that burn real cluster budgets:

- **Pushing TP across InfiniBand destroys MFU:** Setting `TP=16` across two 8-GPU H100 nodes puts `4·L` critical-path All-Reduces onto `50 GB/s` IB instead of `900 GB/s` NVLink—an `18×` fabric cliff that routinely slices MFU in half. Keep `TP ≤ GPUs per NVLink domain` (`8` on HGX; wider only on NVL72).
- **`TP > n_kv_heads` forces silent KV duplication:** Llama-3-70B/405B use GQA with `8` KV heads. Running `TP=16` cannot shard 8 KV heads 16 ways, forcing engines to replicate KV heads across ranks—wasting KV cache VRAM and memory bandwidth. The exact same cap (`U ≤ n_kv_heads`) applies to DeepSpeed Ulysses CP.
- **Naive Ring Attention suffers 2× causal load imbalance:** Under a causal mask, token block `0` attends only to itself (`1×` work) while block `P-1` attends to the entire sequence (`P×` work). Always enable **zigzag / striped sharding**: slice `T` into `2·P` chunks and pair chunk `i` with chunk `2·P - 1 - i` on rank `i` so every GPU computes identical triangle area.
- **Wide-EP All-to-All stragglers & microbatch starvation:** If a few hot experts attract `3×` average tokens, every GPU stalls at the synchronous Combine barrier waiting on one overloaded rank. Production stacks counter this with **auxiliary-loss-free bias balancing** (training) and dynamic **EPLB (Expert Parallel Load Balancer)**—replicating hot experts across spare slots during serving—plus two-microbatch ping-pong overlap so All-to-All hides behind attention math.
- **NCCL hangs, watchdog timeouts & silent stragglers:** One mismatched tensor shape, uneven conditional branch (e.g., an empty EP token bucket), or flapping optical transceiver stalls an entire `16,000`-GPU collective until `TORCH_NCCL_HEARTBEAT_TIMEOUT_SEC` fires. Always enable PyTorch's **NCCL Flight Recorder** (`TORCH_NCCL_TRACE_BUFFER_SIZE`) so post-mortem dumps pinpoint the exact stalled rank and collective sequence number in seconds.

---

## 6. 60-Second Cheat Sheet

- **The Core Physics:** `NVLink (900–3,600 GB/s)` vs. `IB/RoCE (50–100 GB/s)` is a `10×–36×` cliff. Match the chattiest collective to the fastest wire.
- **Collective Math:** `All-Reduce = Reduce-Scatter + All-Gather = 2·((P-1)/P)·Ψ ≈ 2·Ψ` (scales to `10K+` GPUs). `All-to-All` has no reduction—cross-bisection traffic grows with `P`.
- **TP + SP:** Column-parallel (`W1`, `QKV`) → Row-parallel (`W2`, `W_O`) = **2 All-Reduces per Transformer block** (not 4). Add **SP** to convert All-Reduce into `RS + AG`, sharding norm activations for zero extra wire bytes. Keep `TP ≤ NVLink domain`.
- **PP & DualPipe:** Naive bubble is `(p - 1) / (m + p - 1)`. Use **1F1B** (`p` in-flight activations), **Interleaved 1F1B** (`v×` smaller bubble), or **DualPipe** (bidirectional + split `dX`/`dW` backward overlapping MoE All-to-All).
- **CP:** Use **DeepSpeed Ulysses** (`All-to-All` transpose `[T/P, h] ↔ [T, h/P]`) inside NVLink up to `n_kv_heads`, **Ring Attention** (with zigzag causal balance) across nodes, or **Hybrid USP** (`U × R`).
- **Wide-EP:** Shard `128–384` MoE experts via `All-to-All` Dispatch/Combine (`EP = 64–72` with **DeepEP** / **GB200 NVL72**). Pair **Attention-DP + MoE-EP** in serving to avoid KV duplication and crush HBM weight-load bottlenecks.
- **Golden Order (Fastest → Slowest Link):** `TP/SP & Wide-EP → CP → PP → DP/ZeRO-1`. Add the *minimum* axes required to fit memory and hit latency/throughput targets.

---

**Previous:** [24. Custom Kernels, Triton & FlashAttention-2/3/4](24-custom-kernels-triton-and-flashattention.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [26. Scaling Laws & Compute Unit Economics](26-scaling-laws-and-compute-economics.md)
