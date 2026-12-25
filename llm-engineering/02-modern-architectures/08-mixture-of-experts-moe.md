[← LLM Engineering Index](../README.md) · Chapter 08 of 44 · Track: Modern Architectures

# 08. Mixture of Experts (MoE) at Frontier Scale

> **Think of a frontier Mixture-of-Experts model as a sharded microservice fleet behind a learned L7 router: total knowledge scales with cluster RAM, per-token latency scales with top-k fan-out, and hot-partition skew is your #1 enemy. By decoupling stored parameters from executed FLOPs, MoE broke the dense scaling wall and became the default architecture for virtually every frontier LLM in 2025–2026.**

---

## 1. The Engineering Problem

In Chapter 07, we saw that the SwiGLU feed-forward network (FFN) holds roughly **two-thirds of a Transformer's weights** and acts as the model's parametric key-value memory. In a dense Transformer, that FFN is monolithic: every token executes every single weight in every layer.

That welds two independent engineering budgets together:

- **Knowledge capacity (`N_total`):** How many facts, languages, APIs, and reasoning patterns the model can store. Scaling laws show loss drops smoothly as `N_total` grows.
- **Per-token compute (`N_active`):** How many FLOPs you pay to process one token. This directly governs training spend, time-to-first-token (TTFT), inter-token latency (ITL), and serving unit economics.

When `N_total = N_active`, buying **10× more knowledge** forces you to pay **10× more FLOPs** on every forward pass forever. A 671B dense model burns ~1.34 TFLOPs per token—blowing past practical latency and training budgets.

Yet any single token barely needs 5% of that stored knowledge. Predicting the next token inside a Rust borrow-checker error does not need parameters encoding 18th-century French poetry or SQL window functions.

**The MoE unlock:** Replace the single massive SwiGLU FFN with a bank of `N` parallel smaller SwiGLU FFNs (**experts**) fronted by a tiny learned **router**. For each token, the router activates only the **top-k** experts. Storage scales with `N`; compute scales with `k`:

```text
  Dense Transformer FFN        Sparse MoE FFN (DeepSeek-V3 scale)
  =====================        ==================================
  Total params:  671B          Total params:  671B (256 experts)
  Active/token:  671B (100%)   Active/token:   37B (5.5%)
  FLOPs/token:   ~1.34 TFLOP   FLOPs/token:   ~74 GFLOP (~18x cut)
  VRAM (BF16):   ~1.34 TB      VRAM (BF16):   ~1.34 TB (unchanged!)
```

Read that last line twice: **MoE saves compute, not VRAM.** You must still keep all 671B parameters resident in GPU memory so any token can invoke any expert on demand. That trade-off—cheap FLOPs in exchange for massive cluster RAM and dynamic cross-GPU routing—turns MoE into a first-class distributed-systems problem.

---

## 2. The Mental Model in One Picture

Attention remains dense across the layer (compressing KV cache via GQA or MLA from Chapter 06). Only the SwiGLU FFN sublayer is sharded into an always-on **shared expert** (universal syntax and common knowledge) plus `N` specialized **routed experts** behind a learned L7 router:

```text
                     token hidden state x
                              |
             +----------------+----------------+
             |                                 |
             v                                 v
    +------------------+             +-------------------+
    |  Shared Expert   |             |  Learned Router   |
    | always-on SwiGLU |             | s = sigmoid(x*W_r)|
    | universal syntax |             | pick top-k(s + b) |
    +--------+---------+             +---------+---------+
             |                                 |
             |            +--------------------+---------------+
             |            | (active: top-k)    | (idle: 0 FLOP)|
             |            v                    v               v
             |      +----------+         +----------+    +--------+
             |      | Expert 0 |         | Expert 2 |    | E3..EN |
             |      | (SwiGLU) |         | (SwiGLU) |    |[skip]  |
             |      +----+-----+         +----+-----+    +--------+
             |           | * g_0              | * g_2
             |           +----------+---------+
             |                      v
             +-----------------> (  +  )  weighted merge
                                    |
                                    v
                            MoE sublayer output y
```

If you have operated a sharded microservice fleet, every MoE primitive maps straight to production backend infrastructure:

| MoE Primitive | Distributed Backend Equivalent |
| :--- | :--- |
| **Router (`W_r`)** | L7 load balancer scoring requests per shard |
| **Shared expert** | Base runtime executed on every request |
| **Routed experts (`0..N-1`)** | Specialized microservices (fan-out `k`, merge) |
| **Dynamic bias (`b_i`)** | Out-of-band LB weight controller cooling hot shards |
| **All-to-All Dispatch/Combine** | Cross-rack shuffle barrier before/after RPCs |
| **Capacity factor / Drop** | Static per-service queue cap + load shedding |

---

## 3. How It Actually Works

### 3.1 Router Scoring, Top-k Gating & Concrete Micro-Example

The router is a single linear projection `W_r` of shape `[d_model, N]`—tiny next to the experts (for `d = 7168, N = 256`, `W_r` is just `1.8M` params, under `0.0003%` of a 671B model).

Early MoEs (Switch, Mixtral) ran `softmax(x · W_r)` across all `N` experts. At `N = 256+`, softmax forces zero-sum competition across hundreds of logits—raising one expert suppresses all 255 others and makes gradients noisy. Frontier architectures like **DeepSeek-V3** switch to independent **sigmoid** affinities `s_i = sigmoid(x · W_r[:, i])`, add a load-balancing bias `b_i` *strictly during top-k selection*, and renormalize the **unbiased** affinities `s_i` to form the final merge weights:

```text
  1. Affinity:   s_i = sigmoid(x · W_r[:, i])      (in FP32)
  2. Selection:  T(x) = TopK_i(s_i + b_i)          (bias steers)
  3. Gate norm:  g_i = s_i / Σ_{j in T(x)} s_j     (clean s only)
  4. Merge out:  y = FFN_shared(x) + Σ_{i in T(x)} g_i * FFN_i(x)
```

Two subtle details make this trainable at scale:

- **Why multiply by `g_i` instead of a plain average?** Top-k is a hard argmax with zero derivative. Multiplying each chosen expert by `g_i` creates the *only* differentiable gradient path back into `W_r` (`∂y/∂g_i = FFN_i(x)`). When expert `i` reduces loss, backprop increases `g_i`, rotating column `i` of `W_r` toward `x`.
- **Keep router math in FP32:** Even under BF16/FP8 training, production stacks cast router logits and gating scores to FP32 (often adding a tiny **router z-loss** on squared logits) so low-precision rounding never flips top-k assignments erratically.

Here is the exact DeepSeek-V3 routing step in 9 lines of PyTorch-style code:

```python
# x: [M, d_model], W_r: [d_model, N], bias: [N] (no grad!)
logits = (x.float() @ W_r.float())          # FP32 prevents jitter
scores = torch.sigmoid(logits)              # independent affinities
_, idx = torch.topk(scores + bias, k=8, dim=-1)  # bias steers only
gates = scores.gather(-1, idx)              # unbiased affinities
gates = gates / (gates.sum(dim=-1, keepdim=True) + 1e-20)

# out = shared_expert(x) + sum_over_k(gates * routed_expert_k(x))
```

Trace a concrete 4-expert, top-2 micro-example (`d = 2`, `x = [1.0, 2.0]`):

```text
  Router logits z = x · W_r:
    e0: 2.5 -> s0 = sigmoid(2.5) = 0.924
    e1: 0.5 -> s1 = sigmoid(0.5) = 0.622
    e2: 1.6 -> s2 = sigmoid(1.6) = 0.832
    e3: 0.0 -> s3 = sigmoid(0.0) = 0.500

  Case A — Balanced (all b_i = 0):
    Top-2(s) = {e0, e2}. Experts e1, e3 skipped (0 FLOPs).
    Renorm:  g0 = 0.924 / (0.924 + 0.832) = 0.526
             g2 = 0.832 / (0.924 + 0.832) = 0.474
    FFN_shared=[0.5, 0.5], FFN_0=[2.0, 1.0], FFN_2=[0.0, 3.0]:
    y = [0.5, 0.5] + 0.526*[2.0, 1.0] + 0.474*[0.0, 3.0]
      = [1.552, 2.448]

  Case B — Hot-expert throttle (b2 = -0.25, b1 = +0.10):
    Scores (s + b): e0=0.924, e1=0.722, e2=0.582, e3=0.500
    Top-2 flips to {e0, e1}!
    Gates STILL use clean s: g0 = 0.924/1.546 = 0.598, g1 = 0.402
```

Watch what Case B just accomplished: `b_i` diverted traffic off hot shard `e2` onto underutilized `e1`, while keeping `g_i`—and every backprop gradient into `W_r`—completely free of balancing distortion.

### 3.2 Evolution: Coarse MoE → Fine-Grained + Shared Experts

First-generation open MoEs like **Mixtral 8×7B** (Dec 2023) used **coarse** routing: 8 large experts, top-2. Here is the classic parameter-counting interview gotcha—why is Mixtral "8×7B" actually **47B total / 13B active**, not 56B / 7B?

```text
  N_total  = N_common + N * N_expert   (all N experts live in VRAM)
  N_active = N_common + k * N_expert   (only k experts run per token)
```

Attention, embeddings, and RMSNorm (`N_common`) exist *once*—only the SwiGLU FFNs replicate `8×` (`47B` total). Top-2 runs *two* expert FFNs plus `N_common` per token (`13B` active).

Starting with **DeepSeekMoE** (2024) and adopted across 2025–2026 frontier models, two design shifts obsoleted coarse MoE:

- **Fine-grained expert segmentation:** Split each coarse expert into `m` narrower SwiGLU FFNs (`d_ff / m` width) and multiply `k` by `m`. Per-token FLOPs stay **unchanged**, yet combinatorial specialization explodes:
  - Coarse `8` choose `2` (Mixtral): **`28`** combinations.
  - Fine-grained `128` choose `8` (Qwen3): **`1.4 × 10¹²`** combinations.
  - Fine-grained `256` choose `8` (DeepSeek-V3): **`4.1 × 10¹⁴`** combinations.
  - Ultra-fine `384` choose `8` (Kimi K2): **`1.1 × 10¹⁶`** combinations.
  Instead of 8 blurry generalists, the router composes bespoke 8-way mixtures per token—yielding dramatically lower perplexity at identical active compute.
- **Shared expert isolation:** Without a shared expert, every routed specialist wastes weights re-learning universal boilerplate (punctuation, common syntax, basic logic). Factoring universal knowledge into 1 always-on shared expert frees routed experts to hyper-specialize and drains generic hot-spot traffic off popular shards. (**Qwen3** notably omits shared experts and relies purely on 128-choose-8 routing, proving the shared-expert choice remains an active design axis.)

### 3.3 Routing Collapse & Auxiliary-Loss-Free Load Balancing

Left alone, every MoE router collapses into a **rich-get-richer hot-shard loop** within a few thousand steps:

```text
  Expert 7 gets slightly more tokens -> gets more gradient updates
       ^                                            |
       |                                            v
  Router sends even more traffic <- Expert 7 lowers loss faster
```

Soon 2 experts absorb 90% of tokens while 254 sit dead in VRAM—wasting both knowledge capacity and cluster throughput. Three eras of solutions tackled this:

| Strategy | Mechanism | Production Trade-Off |
| :--- | :--- | :--- |
| **Auxiliary Loss** (GShard / Switch) | Add `L_aux = α · N · Σ(f_i · P_i)` to LM loss | Gradient tug-of-war degrades quality if `α` is too high |
| **Expert-Choice** (Zhou et al.) | Each expert picks its top-`C` tokens | Perfect balance, but leaks future tokens & breaks decode |
| **Aux-Loss-Free Bias** (DeepSeek-V3) | Add non-diff bias `b_i` to selection only | Zero LM gradient interference; 2025–2026 frontier default |

In the classical **Auxiliary Loss**, `f_i` is the actual fraction of tokens dispatched to expert `i` (hard count, non-differentiable) and `P_i` is the mean router probability for expert `i` (soft, differentiable). Multiplying frozen `f_i` by differentiable `P_i` pushes down the router probability of overloaded experts—*but* injects synthetic gradients directly against next-token prediction.

**DeepSeek-V3's Auxiliary-Loss-Free Load Balancing** removes batch-level `L_aux` entirely and runs an out-of-band proportional controller after each step:

```text
  After each training step (outside backprop), for every expert i:
    if load[i] > mean_load:  b[i] -= gamma   # cool down hot shard
    if load[i] < mean_load:  b[i] += gamma   # warm up cold shard
```

DeepSeek-V3 sets `gamma = 0.001` for the first 14.3T tokens and `0.0` for the final 500B annealing tokens, paired with a featherweight sequence-wise auxiliary loss (`α = 0.0001`) purely as a guardrail against single-prompt skew. The result: tight load balance with zero quality tax.

### 3.4 Systems Reality: Expert Parallelism, All-to-All & Dropless GEMM

Holding 256–384 experts requires sharding experts across GPUs via **Expert Parallelism (EP)** while tokens arrive sharded across GPUs via Data/Context Parallelism. Every MoE layer therefore executes **two synchronous All-to-All collectives**:

```text
  GPU 0 (owns e0..e3)   GPU 1 (owns e4..e7)   GPU 2 (owns e8..e11)
  holds tokens [A, B]   holds tokens [C, D]   holds tokens [E, F]
           \                    |                    /
            +========== All-to-All #1: DISPATCH ====+
           /                    |                    \
  e0..e3 execute        e4..e7 execute        e8..e11 execute
  routed subset         routed subset         routed subset
           \                    |                    /
            +========== All-to-All #2: COMBINE =====+
           /                    |                    \
  [A, B] restored       [C, D] restored       [E, F] restored
```

Because All-to-All #2 is a global barrier, one hot expert stalls every GPU. Four systems techniques keep frontier MoE fast:

- **Node-Limited Routing:** Cross-node InfiniBand is ~7–10× slower than intra-node NVLink. DeepSeek-V3 shards 256 experts across 8 nodes (64 GPUs) and constrains each token's top-8 experts to span **at most `M = 4` nodes**—capping cross-node traffic so **DualPipe** can overlap All-to-All behind attention and MLP math.
- **Token Dropping vs. Dropless Grouped GEMM (`MegaBlocks`):** Early frameworks (GShard, Switch) pre-allocated static `[N, C, d]` buffers using a **capacity factor** (`C = cf · k · M / N`). Overflow tokens were **dropped** (riding the residual skip connection unchanged), hurting quality, while large `cf` wasted FLOPs on zero-padding. Modern stacks (`MegaBlocks`, Megatron-Core, vLLM, SGLang, DeepGEMM) pack ragged assignments into variable-sized blocks and launch one fused **Grouped GEMM** kernel—zero dropped tokens, zero padding waste:

```text
  Static Capacity Buffer (C=4)     Dropless Grouped GEMM (MegaBlocks)
  ============================     ==================================
  e0: [t1][t4][t7][t9] t12 DROP    e0: [t1][t4][t7][t9][t12] (0 drop)
  e1: [t2][ 0][ 0][ 0] (75% pad)   e1: [t2]                  (0 pad)
  e2: [t3][t5][t8][ 0] (25% pad)   e2: [t3][t5][t8]          (0 pad)
```

- **Dynamic Hot-Expert Replication (EPLB):** In production serving, real user traffic skews sharply (e.g., bursts of Python or JSON tool calls). Serving engines run **Expert Parallelism Load Balancing (EPLB)**, replicating hot logical experts onto spare physical slots across GPUs and rotating placement periodically from live histograms.
- **The Prefill / Decode Economics Flip (The Batch-Size Cliff):** Suppose you serve a DeepSeek-V3-class model (`N = 256`, `k = 8`) across batch size `B`. By coupon-collector math, the expected number of distinct routed experts loaded from HBM on a single decode step is `E[unique] ≈ N · (1 - (1 - k/N)^B)`:

```text
  Batch B   Unique Experts Hit   Avg Tokens/Exp   Hardware Regime
  =======   ==================   ==============   =================
  B = 1       8 / 256  (  3%)      1.0 tok/exp    Memory-bound GEMV
  B = 16    102 / 256  ( 40%)      1.3 tok/exp    Worst HBM thrash!
  B = 256   256 / 256  (100%)      8.0 tok/exp    Still HBM-bound
  B = 2048  256 / 256  (100%)     64.0 tok/exp    Compute-bound GEMM
```

Look at **`B = 16`**—the MoE decode "valley of death." Just 16 concurrent users force the cluster to stream **~40% of the entire 671B model** from HBM every decode step while executing barely `1.3` tokens per loaded expert! Only once continuous batching (or prefill) pushes token count into the hundreds-to-thousands per step do Grouped GEMMs amortize those weight reads and saturate Tensor Cores.

- **Precision asymmetry (FP8/FP4 experts, FP32 router):** Because routed experts account for >90% of stored weights, production stacks aggressively quantize expert GEMMs to **FP8** (Hopper) or **NVFP4/MXFP4** (Blackwell)—halving or quartering both the VRAM cluster bill and HBM decode traffic—while holding router projections, biases, and norms in FP32/BF16 so routing boundaries never drift.
- **Disaggregated serving synergy:** Because prefill is compute-bound (large `T`, small EP group) while decode needs massive batch concurrency (large `B`, Wide-EP across 32–72 GPUs), modern frontier deployments split prefill and decode onto separate GPU pools with different EP topologies (Chapter 29).

---

## 4. What Ships in Production (2025–2026)

Every major open-weight frontier model since late 2024 is a sparse MoE—even Meta's Llama family switched from dense to MoE in Llama 4. Dense architectures now live mostly below ~32B parameters for single-GPU and edge deployments.

| Model (Year) | Total / Active | Experts (Routed + Shared) | Routing & Layer Design |
| :--- | :--- | :--- | :--- |
| **Mixtral 8×7B** (2023) | `47B` / `13B` (`28%`) | `8` top-2, `0` shared | Coarse softmax, aux loss |
| **DeepSeek-V3 / V3.2** (24–25) | `671B` / `37B` (`5.5%`) | `256` top-8 + `1` shared | Sigmoid, aux-loss-free, `M=4` |
| **Llama 4 Scout** (2025) | `109B` / `17B` (`16%`) | `16` top-1 + `1` shared | Alternating dense & MoE |
| **Llama 4 Maverick** (2025) | `~400B` / `17B` (`4.3%`) | `128` top-1 + `1` shared | Alternating dense & MoE |
| **Qwen3-235B-A22B** (2025) | `235B` / `22B` (`9.4%`) | `128` top-8, `0` shared | Pure fine-grained, global bal. |
| **Qwen3-30B-A3B** (2025) | `30.5B` / `3.3B` (`11%`) | `128` top-8, `0` shared | Local/edge fine-grained MoE |
| **GLM-4.5 / GLM-5** (25–26) | `355B/32B` → `~744B/40B` | Fine-grained + shared | MoE + MLA / Sparse Attn |
| **Kimi K2** (2025) | `~1.0T` / `32B` (`3.2%`) | `384` top-8 + `1` shared | Ultra-fine + MLA + MuonClip |

**Four architectural takeaways from the 2025–2026 frontier:**

- **Active ratios keep shrinking:** Active fractions fell from `28%` (Mixtral) down to `3–6%` at the frontier (DeepSeek-V3/V3.2 at `5.5%`, GLM-5 at `~5.4%`, Llama 4 Maverick at `4.3%`, Kimi K2 at `3.2%`).
- **Fine-grained won decisively:** Every frontier release converged on `128–384` narrow experts rather than `8–16` wide ones.
- **Systems-aware layer hybrids:** DeepSeek-V3 keeps its first 3 of 61 layers dense to stabilize early feature extraction before routing begins; Llama 4 alternates dense and MoE layers throughout depth to halve All-to-All communication count.
- **Why MoE + MLA are architectural soulmates:** Notice how DeepSeek-V3, Kimi K2, and GLM-5 all pair fine-grained MoE with **MLA** (Chapter 06). That is not coincidence: MoE needs **massive decode batch sizes** (`B = 256–2048`) to escape the HBM valley of death above, and MLA's ~93% KV-cache compression is what frees enough VRAM to actually fit those huge batches on the cluster.

---

## 5. Trade-Offs & Production Gotchas

| Dimension | Dense LLM | Coarse MoE (8–16) | Fine-Grained MoE (128–384) |
| :--- | :--- | :--- | :--- |
| **VRAM footprint** | Lowest per active FLOP | High (`3–6×` active) | Extreme (`10–30×` active) |
| **Per-token FLOPs** | Highest (`100%`) | Low (`15–30%`) | Ultra-low (`3–10%`) |
| **Network traffic** | TP All-Reduce only | Moderate All-to-All | Heavy All-to-All (Wide-EP) |
| **Quality / FLOP** | Baseline | Strong leap | Frontier Pareto-optimal |

**Five production gotchas that bite Senior SWEs running MoE:**

- **Total VRAM wall vs. active FLOPs:** A `671B / 37B` model runs FLOPs like a 37B dense model, but in BF16 it still requires **~1.34 TB of VRAM** (~17× 80 GB H100s, or 8× H200/B200 in FP8) *before* KV cache. Size clusters from `N_total`, never `N_active`.
- **Low-batch decode arithmetic intensity penalty:** MoE is a **high-concurrency serving weapon** (`B = 128–512+`), not a single-user edge miracle. At `B = 1` local inference (or small-batch serving), sparse weight reads thrash HBM bandwidth with poor Tensor Core reuse—often losing wall-clock latency to a smaller dense model unless quantized aggressively to FP4/INT4.
- **All-to-All tail latency & hot-expert stragglers:** Production traffic is never IID like pretraining batches. A sudden wave of code completion or tool-calling traffic concentrates on a handful of specialists, spiking P99 latency at the All-to-All barrier unless you deploy Wide-EP inside NVLink domains (e.g., GB200 NVL72) with dynamic EPLB replication.
- **SFT / RL fine-tuning router instability:** Narrow SFT datasets or RLVR/GRPO rollouts hammer a tiny subset of experts, triggering router drift, expert collapse, or catastrophic forgetting of general capabilities. Production post-training playbooks either **freeze router weights and biases** during narrow SFT, keep a low learning rate on `W_r` with FP32 logits, or blend general replay data to preserve balanced routing.
- **Checkpoint weight & autoscaling drag:** Scaling out a `1T`-parameter FP8 model requires staging ~1 TB of weights per replica—making RDMA weight streaming, fast NVMe caching, and prefill/decode disaggregation (Chapter 29) essential for elastic autoscaling.

---

## 6. 60-Second Cheat Sheet

- **Core equation:** `N_total = N_common + N · N_expert` (stored in VRAM); `N_active = N_common + k · N_expert` (executed per token). MoE decouples knowledge from compute—saving FLOPs, **not** memory.
- **Why gating weights matter:** Top-k selection is non-differentiable; multiplying chosen expert outputs by renormalized gate scores `g_i` is the sole gradient bridge training `W_r`.
- **2025–2026 frontier recipe:** **Fine-grained experts** (`128–384`, multiplying routing combinatorics by `10¹²×` at constant FLOPs) + **optional shared expert** + **FP32 sigmoid routing** + **Auxiliary-Loss-Free dynamic bias** (`b_i` adjusted outside backprop, zero LM gradient interference).
- **Systems reality:** Dense scaling is compute-bound; MoE scaling is **All-to-All communication-bound** and **straggler-bound**. Solve with **Node-Limited Routing** (`M ≤ 4`), **MegaBlocks / Grouped GEMM** (dropless, zero padding), and **EPLB** hot-expert replication.
- **Serving rule of thumb:** MoE crushes dense economics at **high batch concurrency** (amortizing expert HBM reads across hundreds of tokens); at **low batch sizes**, sparse weight streaming kills decode arithmetic intensity and exposes the full VRAM bill.

---

**Previous:** [07. Normalization, Activations & SwiGLU FFNs](07-normalization-activations-and-ffn.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [09. Long Context, Sparse & Hybrid Linear/SSM Attention](09-long-context-sparse-and-hybrid-attention.md)
