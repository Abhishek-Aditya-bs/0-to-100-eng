[← LLM Engineering Index](../README.md) · Chapter 24 of 44 · Track: GPU Systems & Parallelism

# 24. Custom Kernels, Triton & FlashAttention-2/3/4

> **FlashAttention is a cache-blocked streaming join: it keeps the active working set in L1/SRAM and never spills the `T × T` intermediate table to disk (HBM). Kernel fusion is the exact same principle applied across the entire Transformer.**

---

## 1. The Engineering Problem

Chapter 23 established the physical reality of modern AI silicon: H100 and Blackwell Tensor Cores outpace HBM bandwidth by `280–1,125` FLOPs per byte. Big prefill GEMMs clear that ridge point, while nearly everything else in a Transformer—`RMSNorm`, RoPE, `SwiGLU`, residual adds, softmax, and attention—sits far to the left on the memory-bound slope.

Run eager PyTorch and you pay three compounding taxes on every layer:
- **HBM Round-Trip Tax (The GPU N+1 Problem):** Registers and on-chip SRAM evaporate when a kernel exits. Every separate PyTorch op must drag tensors out of HBM, perform a handful of FLOPs, and spill the intermediate right back to HBM for the next op to re-read.
- **CPU Launch Latency Tax:** Enqueuing a CUDA kernel from Python costs `~5–10 μs` of host/driver overhead. During `batch=1` decode, a pointwise norm or activation finishes on-chip in `< 1 μs`, meaning the GPU spends more time waiting on Python than doing math.
- **Quadratic Attention Spills:** Naive attention materializes `S = QKᵀ` and `P = softmax(S)` in HBM. At `T = 128K` context in BF16, one `[128K, 128K]` matrix is **32 GB per head**—OOMing long before the Tensor Cores even warm up.

Bridging Chapter 23's memory wall comes down to three escalating software weapons: **compiler-driven fusion + CUDA Graphs** (`torch.compile`), **tile-level kernel DSLs** (Triton, TileLang, CuTe DSL), and **IO-aware algorithmic reformulations** (FlashAttention-2/3/4).

---

## 2. The Mental Model in One Picture

Standard attention bounces `O(T²)` intermediates across HBM; FlashAttention streams tiles through on-chip SRAM; FA-3 and FA-4 hide even SRAM and softmax stalls behind asynchronous warp specialization.

```text
  1. STANDARD ATTENTION (HBM-BOUND, O(T^2) MEMORY)
  ===================================================================
  HBM (3.35-8 TB/s)                          SM Compute
  [Q, K (Txd)]  ---read--->  S = QK^T    ---write---> [S (TxT) SPILL]
  [S (TxT)]     ---read--->  P = smax(S) ---write---> [P (TxT) SPILL]
  [P (TxT), V]  ---read--->  O = P * V   ---write---> [O (Txd)]
  -> At T=128K BF16: S alone is 32 GB/head. Tensor Cores sit idle.

  2. FLASHATTENTION (SRAM-TILED, O(T) MEMORY, EXACT)
  ===================================================================
  HBM                         On-Chip SRAM / TMEM (~19-33 TB/s)
  [Q_i (Br x d)] --load-->  +-----------------------------------+
  [K_j (Bc x d)] --load-->  | S_ij = Q_i K_j^T  (never leaves!) |
  [V_j (Bc x d)] --load-->  | Online Softmax: rescale m_i, l_i  |
                            | O_i <- alpha*O_i + P_ij V_j       |
  [O_i, L_i]     <--write-- +-----------------------------------+
  -> S_ij & P_ij die in SRAM/TMEM. Zero TxT tables ever hit HBM.

  3. FA-3 (HOPPER) & FA-4 (BLACKWELL) ASYNC WARP PIPELINE
  ===================================================================
  Producer Warps (TMA)  : [Load K/V j][Load K/V j+1][Load K/V j+2]
  Consumer MMA (TC/TMEM):      [QK^T j][PV j-1][QK^T j+1][PV j]
  Softmax Warps (FMA)   :             [smax/poly-exp2 j][smax j+1]
                          ^-- HBM loads, MMA, and exp2 run in parallel
```

---

## 3. How It Actually Works

### 3.1 Kernel Fusion, `torch.compile` & CUDA Graphs

Consider one eager PyTorch `RMSNorm` on a Llama-70B-scale BF16 activation (`4,096` tokens × `8,192` hidden dim = `67.1 MB` per tensor):

```text
  EAGER RMSNorm(x) — 4 kernels, ~7-8 HBM trips (~470-537 MB):
   1. sq  = x * x              (read x 67MB, write sq 67MB)
   2. ms  = sq.mean(-1)        (read sq 67MB, write ms ~8KB)
   3. n   = x * rsqrt(ms+eps)  (read x 67MB, write n 67MB)
   4. y   = n * gamma          (read n 67MB, write y 67MB)

  FUSED RMSNorm(x) — 1 kernel, 2 HBM trips (~134 MB):
   1. Read x once (67MB) -> compute sq, mean, rsqrt, scale in
      registers/SRAM -> write y once (67MB).
   => 3.5x-4x less HBM traffic, ~3.5x-4x faster, ZERO FLOPs changed.
```

Generalize that to any vertical chain of `k` pointwise ops: eager PyTorch pays `~2k` full-tensor HBM trips, while vertical fusion keeps every intermediate in registers/SRAM and pays the physical floor—1 read in, 1 write out (`2` trips). On memory-bound ops (`AI ≈ 1–5`), cutting HBM bytes `3–5×` cuts wall-clock latency `3–5×`:

| Transformer Sub-Block | Eager HBM Trips | Fused HBM Trips | Speedup Driver |
| :--- | :--- | :--- | :--- |
| **`RMSNorm(x)`** | 4 reads + 3–4 writes | 1 read + 1 write | ~3.5–4× less HBM IO |
| **`RMSNorm(x + res)`** | 6 reads + 4–5 writes | 2 reads + 2 writes | Residual + norm in 1 pass |
| **`SiLU(g) * u` (SwiGLU)** | 3–4 reads + 2–3 writes | 2 reads + 1 write | Fused epilogue / elementwise |
| **AdamW optimizer step** | ~10–14 trips / param | 1 fused multi-tensor | ~3–5× faster step time |

You rarely need to hand-write these fusions. **`torch.compile`** automates them in three compiler stages:
1. **TorchDynamo** traces Python bytecode into an FX operator graph (falling back on untraceable dynamic code via a *graph break*).
2. **AOTAutograd** captures the joint forward + backward graph ahead of time so fusion works identically on training gradients.
3. **TorchInductor** partitions adjacent pointwise/reduction clusters and emits fused **Triton** kernels plus autotuned GEMM epilogues—handling **~80% of non-matmul LLM ops** with one line (`model = torch.compile(model)`).

Fusion eliminates HBM round-trips, while **CUDA Graphs** eliminate the `5–10 μs` Python CPU launch tax. Across an 80-layer model (~15 kernels/layer = `1,200` launches/token), raw Python dispatch burns `6–12 ms` of pure CPU overhead—often longer than the GPU compute itself during `batch=1` decode:

```text
  EAGER BATCH=1 DECODE (CPU launch-bound):
  CPU: [launch1][launch2][launch3][launch4]  (~5-10 us each)
  GPU:    [k1]     [k2]     [k3]     [k4]    (white gaps = idle!)

  CUDA GRAPH REPLAY (1 host submit -> packed GPU stream):
  CPU: [replay_graph]                        (~1-2 us total)
  GPU:   [k1][k2][k3][k4][k5][k6]...         (zero launch bubbles)
```

In PyTorch, `torch.compile(model, mode="reduce-overhead")` pairs TorchInductor fusion with automatic CUDA Graph capture.

### 3.2 Writing Kernels in 2025–2026: CUDA vs. Triton vs. Next-Gen DSLs

When a fusion crosses an algorithmic boundary or targets custom quantized math, you drop below `torch.compile`. Historically that meant raw **CUDA C++**: manually computing thread/block coordinates, inserting `__syncthreads()` barriers, padding shared memory to dodge 32-way bank conflicts, and hand-crafting inline PTX (`wgmma` / `tcgen05`)—hundreds of brittle lines per kernel.

**OpenAI Triton** changed the abstraction by programming at the **block (tile) level** instead of the thread level. You describe what one program block does to a tile via array ops; the Triton compiler handles thread mapping, coalesced loads, and shared-memory swizzling. Here is a complete, production-grade fused `RMSNorm` in 19 lines of Triton:

```python
@triton.jit
def rmsnorm_kernel(x_ptr, w_ptr, y_ptr, stride, N, eps,
                   BLOCK: tl.constexpr):
    row = tl.program_id(0)
    cols = tl.arange(0, BLOCK)
    mask = cols < N
    off = row * stride + cols

    # 1 coalesced HBM read (upcast to FP32 for stable reduction)
    x = tl.load(x_ptr + off, mask=mask, other=0.0).to(tl.float32)
    w = tl.load(w_ptr + cols, mask=mask, other=0.0).to(tl.float32)

    # All 4 logical ops fused in registers/SRAM (0 HBM traffic)
    var = tl.sum(x * x, axis=0) / N
    inv_rms = tl.rsqrt(var + eps)
    y = x * inv_rms * w

    # 1 coalesced HBM write
    tl.store(y_ptr + off, y.to(x_ptr.dtype.element_ty), mask=mask)
```

Launching it maps one program block to each token row (`grid = (M,)`, `BLOCK = triton.next_power_of_2(N)`), with `@triton.autotune` sweeping `num_warps` and `num_stages` to balance tile reuse against occupancy. Even in Triton, three hardware laws still decide throughput:
- **Coalesced HBM Access:** Keep `tl.arange(0, BLOCK)` aligned with the contiguous last dimension so a warp's 32 lanes merge into one 128-byte HBM burst (strided loads tank bandwidth 10–30×).
- **SRAM Bank Conflicts:** On-chip SRAM has 32 interleaved banks; unpadded power-of-two column transposes serialize warps up to 32× (Triton/CuTe swizzle these automatically when layouts are clean).
- **Register Budget vs. Occupancy:** Bigger tiles reuse more bytes, but exceeding 255 registers/thread cuts resident warps and exposes HBM latency.

However, Hopper's TMA/WGMMA and Blackwell's **TMEM/UMMA** exposed Triton's ceiling: high-level tile compilers obscure the explicit warp-specialization and accumulator layouts needed for the last 20–40% of peak Tensor Core throughput. That gap sparked the **2025–2026 kernel DSL wave**:
- **NVIDIA CUTLASS CuTe DSL:** Python-native frontend over CUTLASS 4 exposing exact tile layouts, TMA descriptors, and Blackwell `tcgen05` / TMEM control—compiling **20–30× faster** than C++ template metaprogramming while matching hand-tuned PTX.
- **TileLang:** Python tile DSL with compiler-visible memory hierarchy and scheduling primitives. Engineers use it to author DeepSeek-class **MLA / NSA / FlashMLA** kernels in ~80 lines of Python while matching hand-tuned CUDA across NVIDIA and AMD GPUs.
- **Helion (PyTorch):** High-level, PyTorch-idiomatic tile DSL that lowers to Triton with automated search-space autotuning—built for hardware-portable custom ops like PagedAttention across NVIDIA, AMD, and Intel.
- **DeepGEMM (DeepSeek):** A minimalist (~300 LOC core) runtime-JIT FP8 GEMM library bypassing heavy C++ templates to hit **1,350–1,550+ TFLOP/s** for dense and MoE workloads on Hopper.

### 3.3 FlashAttention: Tiling, Online Softmax & Recomputation

Naive attention computes `S = QKᵀ / √d`, `P = softmax(S)`, `O = P · V`, requiring `O(T²)` HBM reads/writes and `O(T²)` scratch memory. You cannot trivially tile softmax because normalizing row `i` requires two global statistics across all `T` keys: the row maximum `m_i` (for overflow-safe `exp(x - m_i)`) and the denominator `l_i = sum(exp(x - m_i))`.

**Online Softmax (Milakov & Gimelshein; Dao et al.)** turns that two-pass global reduction into a single streaming pass. For each query block `Q_i` pinned in SRAM, you stream key/value blocks `(K_j, V_j)` from HBM and maintain three per-row register accumulators: running max `m`, running sum `l`, and running unnormalized output `o`. When a new block reveals a larger max `m_new`, you retroactively rescale the old accumulators by `alpha = exp(m_old - m_new)`:

```text
  Init per query row:   m = -inf,   l = 0,   o = 0 (vector in R^d)

  For each K_j, V_j tile streamed into SRAM:
    S_blk = Q_i @ K_j^T / sqrt(d)         # Br x Bc tile in SRAM
    m_new = max(m, rowmax(S_blk))         # update running max
    alpha = exp(m - m_new)                # <= 1.0 rescale factor
    P_blk = exp(S_blk - m_new)            # local weights vs m_new
    l     = alpha * l + rowsum(P_blk)     # rebase old sum + add new
    o     = alpha * o + P_blk @ V_blk     # rebase old out + add new
    m     = m_new

  After final KV tile:  O_i = o / l,   L_i = m + log(l)
```

Because `exp(x - m_old) · exp(m_old - m_new) = exp(x - m_new)`, the running state is an **exact algebraic re-association**, not an approximation. Verify it on a 2-block numeric micro-example (`T = 4` keys, `d = 1`, scores `s = [2, 0 | 1, 4]`, values `v = [10, 20 | 30, 50]`):

```text
  GROUND TRUTH (full row, global max m = 4):
   exp(s - 4) = [0.135335, 0.018316, 0.049787, 1.000000]
   sum l_true = 1.203438
   o_true     = 0.135335*10 + 0.018316*20 + 0.049787*30 + 1.0*50
              = 53.213278  ->  o_true / l_true = 44.21771

  ONLINE SOFTMAX (2 blocks of 2, never seeing all 4 keys at once):
   Block 1: s=[2, 0], v=[10, 20] -> m_new = 2, alpha = exp(-inf) = 0
    P1 = [exp(0), exp(-2)] = [1.0, 0.135335]
    l  = 1.135335,   o = 1.0*10 + 0.135335*20 = 12.706706

   Block 2: s=[1, 4], v=[30, 50] -> m_new = max(2, 4) = 4
    alpha = exp(2 - 4) = 0.135335     (shrink Block 1 to ref m=4!)
    P2    = [exp(1-4), exp(4-4)] = [0.049787, 1.0]
    l     = 0.135335*1.135335 + 1.049787  = 1.203438
    o     = 0.135335*12.706706 + 51.493612 = 53.213278

   Finalize: o / l = 53.213278 / 1.203438 = 44.21771  (EXACT MATCH!)
```

**IO Complexity & Causal Tile Skipping:** With SRAM capacity `M`, FlashAttention picks tile sizes `B_r, B_c = O(M / d)`. Each `K/V` block is re-streamed `T / B_r` times, yielding `O(T² d² / M)` HBM traffic—roughly **25× less HBM IO** than naive attention for `d = 64–128`, with **zero approximation**. For causal LLMs, every tile strictly above the diagonal is masked to `-inf` and skipped outright, cutting both FLOPs and HBM traffic in half:

| Metric | Naive Attention | FlashAttention | Why It Wins |
| :--- | :--- | :--- | :--- |
| **Compute FLOPs** | `O(T² d)` | `O(T² d)` (slightly more) | Same exact dot products |
| **HBM Traffic** | `O(T²)` | `O(T² d² / M)` (~25× less) | `S, P` never touch HBM |
| **Activation Mem** | `O(T²)` (32 GB/hd @ 128K) | `O(T)` (only `O, L`) | Eliminates OOM cliff |
| **Numerical Output** | Exact | Exact (to FP rounding) | Algebraic re-association |

**Backward Pass Recomputation:** Saving `[B, h, T, T]` `P` for backprop would re-introduce the HBM wall. Instead, forward saves only one float per query row—the **logsumexp** `L_i = m_i + log(l_i)` (`[B, h, T]`). Backward re-streams tiles into SRAM and recovers exact probabilities in one subtraction:

```text
  FORWARD SAVES:  Q, K, V, O [B, h, T, d] + L = m + log(l) [B, h, T]
  BACKWARD (per SRAM tile i, j):
    1. Recompute S_ij = Q_i K_j^T / sqrt(d)      (cheap Tensor Cores)
    2. Recover   P_ij = exp(S_ij - L_i)          (exact! no max scan)
    3. Compute   dV_j += P_ij^T dO_i;  dP_ij = dO_i V_j^T
    4. Softmax   dS_ij = P_ij * (dP_ij - rowsum(dO_i * O_i))
    5. Accum     dQ_i += dS_ij K_j;    dK_j += dS_ij^T Q_i
```

Trading cheap Tensor Core recomputation FLOPs to delete quadratic HBM reads makes the backward pass faster *and* `O(T)` in memory.

### 3.4 FlashAttention-1 → 2 → 3 → 4 (2022–2026)

Every generation preserves the exact online-softmax math and rebuilds the hardware schedule for a new GPU microarchitecture:

| Version & Chip | Hardware Primitives | Key Algorithmic / Schedule Win | Peak Throughput |
| :--- | :--- | :--- | :--- |
| **FA-1 (A100)** | Sync `cp.async`, WMMA | SRAM tiling + online softmax + recompute | ~25–40% A100 peak |
| **FA-2 (A100)** | Better warp partition | Parallel over seq len `T`, defer `1/l` | ~50–73% A100 (~2× FA-1) |
| **FA-3 (H100)** | **TMA** + **WGMMA** + FP8 | Producer/consumer overlap + block FP8 | 740–840 BF16 / 1.2–1.3 PF FP8 |
| **FA-4 (B200)** | **`tcgen05` UMMA** + **TMEM** | Poly `exp2` on FMA + cond. rescale (CuTe) | **1,613 BF16 TF** (~71% B200) |

- **FA-2 (A100, 2023):** Parallelized across the **sequence (Q-block) dimension** instead of only `batch × heads`, deferred the `1/l` division to the epilogue, and partitioned Q (rather than K) across warps to eliminate shared-memory cross-warp reductions. Delivered **~2× speedup over FA-1** (~50–73% A100 peak, but only ~35% on H100 because it ignored Hopper's async engines).
- **FA-3 (Hopper H100, 2024):** Rebuilt around **warp-specialized Producer/Consumer pipelining**: producer warps fire async **TMA** loads while consumer warpgroups overlap async **WGMMA** matmuls with FP32 softmax via ping-pong scheduling. Added **block-quantized FP8** with incoherent (Hadamard) processing to slash FP8 error `2.6×`. Hits **75–85% H100 utilization** (~740–840 TFLOP/s BF16, **~1.2–1.3 PFLOP/s FP8**).
- **FA-4 (Blackwell B200/GB200, 2025–2026):** Solved Blackwell's **asymmetric hardware scaling**. Blackwell's 5th-gen async **UMMA (`tcgen05`)** + **256 KB TMEM** + 2-CTA MMA boosted BF16 Tensor Cores ~2.25× over H100, while the **MUFU (`MUFU.EX2`)** Special Function Units computing `exp2` and SMEM bandwidth did *not* scale proportionally. Softmax exponentials became the new bottleneck:

```text
  BLACKWELL ASYMMETRIC SCALING -> FA-4 CO-DESIGN FIX
  ===================================================================
  Tensor Cores (tcgen05 UMMA + TMEM):  2.25x faster than H100
  MUFU Special Function Units (exp2):  ~1.0x (STALLS ATTENTION!)

  FA-4 Solution (written in Python-native CUTLASS CuTe DSL):
   [75-90% of scores] -> Hardware MUFU.EX2    \
                                                +-> Balanced pipeline
   [10-25% of scores] -> Degree-3 poly on FMA /     + Cond. Rescale
   -> 1,613 BF16 TFLOP/s (~71% B200): 1.3x cuDNN 9.13, 2.7x Triton!
```

FA-4 also introduces **conditional rescaling** (skipping the `alpha * o` rescale whenever `m_new` stays within a safe stability threshold of `m_old`, slashing rescale work ~10× with exact outputs) and asymmetric ping-pong scheduling over TMEM—compiling **20–30× faster** in CuTe DSL than C++ templates.

### 3.5 FlashDecoding & PyTorch FlexAttention

Two production variants solve the regimes where standard prefill/training FlashAttention falls short:
- **FlashDecoding (`Split-KV`):** In `batch=1` long-context decode (`T_kv = 128K`, `T_q = 1`), `Q` has a single row. Standard FA-2/3 parallelizes over `B × h × Q_blocks`, launching just `8–64` blocks on a `132–160`-SM GPU—leaving most of the silicon idle. **FlashDecoding** splits the KV cache along the sequence dimension into `S` chunks across all SMs, computes local `(m_k, l_k, o_k)` in parallel, and merges them in a tiny logsumexp reduction kernel:

```text
  BATCH=1 DECODE (T_q=1, T_kv=128K) — SPLIT-KV ACROSS SMs
  ===================================================================
  SM 0: Q x KV[0..16K]   -> (m0, l0, o0) \
  SM 1: Q x KV[16K..32K] -> (m1, l1, o1)  +-> Tiny Reduce -> Final O
  ...                                     |   (exact online merge!)
  SM 7: Q x KV[112..128K]-> (m7, l7, o7) /
```

- **PyTorch `FlexAttention`:** Frontier models constantly mutate attention (sliding windows, ragged document packing, ALiBi slopes, Gemma/Grok logit soft-capping). Rather than hand-writing a new CUDA kernel per combination, `FlexAttention` takes pure-Python `score_mod` and `mask_mod` functions, precomputes a sparse `BlockMask` to skip empty tiles in `O(1)`, and lowers via `torch.compile` to fused Triton or **CuTe-DSL/FA-4** backends:

```python
def softcap_mod(score, b, h, q_idx, kv_idx):
    return 50.0 * torch.tanh(score / 50.0)

def sliding_causal(b, h, q_idx, kv_idx):
    return (q_idx >= kv_idx) & (q_idx - kv_idx <= 4096)

mask = create_block_mask(sliding_causal, B, H, T, T)
out = torch.compile(flex_attention)(
    q, k, v, score_mod=softcap_mod, block_mask=mask
)
```

---

## 4. What Ships in Production (2025–2026)

Modern AI teams climb a strict **kernel abstraction ladder**—never dropping down a rung until profiling (`nsys`/`ncu`) proves the higher rung leaves real performance on the table:

| Stack / Tool | Abstraction & Target | Verified Production Role (2025–2026) | Typical Performance |
| :--- | :--- | :--- | :--- |
| **`torch.compile` / FlexAttention** | Auto-fuses PyTorch → Triton / FA-4 | Default for ~80% of pointwise, norm, loss & custom-mask attention ops | ~85–95% HBM BW; ~1.5–2× over eager |
| **Triton / Helion** | Python block/tile DSL (NV + AMD) | Fused RoPE, MoE router/permute, custom losses, portable PagedAttention | Near-peak HBM BW; ~50–65% Blackwell MMA |
| **TileLang / DeepGEMM** | Explicit tile-sched / JIT FP8 CUDA | Rapid MLA/NSA kernels (~80 LOC) & JIT FP8 dense/MoE GEMMs | DeepGEMM: 1,350–1,550+ FP8 TF (H800) |
| **CuTe DSL / FA-4 / FlashMLA / FlashInfer** | Low-level TMA, WGMMA, TMEM, `tcgen05` | Frontier attention (B200/H100), paged/ragged decode serving (vLLM, SGLang) | FA-4: 1,613 BF16 TF; FlashMLA: 3 TB/s |

How these pieces wire together across 2025–2026 training and serving stacks:
- **Training (`Megatron-Core`, `TorchTitan`, `FSDP2`):** `torch.compile` fuses norms, activations, and AdamW; **FA-3** (Hopper) and **FA-4** (Blackwell) handle dense/causal attention; **FlexAttention** handles packed multimodal or sliding-window masks; **DeepGEMM** and cuBLASLt drive FP8/FP4 GEMMs.
- **Inference (`vLLM`, `SGLang`, `TensorRT-LLM`):** **FlashInfer** acts as the unified serving kernel router—dispatching prefill, paged/ragged KV decode (`Split-KV`), GQA, and FP8 attention to FA-3/FA-4/CuTe backends—while **FlashMLA** (hitting **3,000 GB/s** memory-bound and **580 TFLOP/s** compute-bound on H800) powers DeepSeek-V3/R1 Multi-Head Latent Attention decoding.

---

## 5. Trade-Offs & Production Gotchas

- **CUDA Graph Static-Shape & Graph-Break Traps:** CUDA Graphs freeze exact tensor addresses and shapes at capture time. Any dynamic control flow, CPU-GPU sync (`.item()`, `torch.nonzero()`), or unbucketed batch size triggers either a silent fallback or an expensive re-capture. Production engines pre-capture graphs for padded batch buckets (`B = 1, 2, 4, 8, 16, ..., 256`) and audit `TORCH_LOGS="graph_breaks"` to eliminate hidden `torch.compile` splits.
- **Triton Register Spilling Killing Occupancy:** Choosing an oversized `BLOCK_SIZE` or accumulating too many FP32 tile intermediates inside a Triton loop silently blows past the 255-register-per-thread hardware limit. The compiler spills excess registers to HBM ("local memory"), collapsing occupancy and turning a 20 TB/s SRAM kernel into a 3 TB/s stall. Always inspect `num_warps`, `num_stages`, and `ncu` local-memory spill bytes (`0` bytes is the target).
- **FA-2 / FA-3 Non-Deterministic Backward Passes:** To maximize parallelism, FlashAttention's backward kernel accumulates `dQ` across KV blocks using floating-point `atomicAdd`. Because thread blocks finish in non-deterministic order and FP addition is non-associative, gradients drift slightly across runs—complicating debugging of training loss spikes or RL policy divergence. Toggle `deterministic=True` during repros (expect a ~10–20% backward throughput hit from deterministic split-reduction).
- **`FlexAttention` `BlockMask` Overhead on Short Sequences:** Building and materializing `BlockMask` metadata pays a fixed cost that amortizes cleanly at `T = 8K–128K` but hurts latency on tiny decode sequences (`T < 512`) or masks rebuilt every step. Cache static masks across steps and fall back to cuDNN/FlashInfer for standard short-sequence causal attention (even FA-4 trails cuDNN slightly at `T = 1–2K`).
- **Premature Custom CUDA Engineering:** Spending three weeks hand-writing a CUDA C++ fused LayerNorm or SwiGLU when `torch.compile` already saturates `90%` of HBM bandwidth is negative ROI—and often breaks on the next GPU generation. Reserve CuTe DSL, TileLang, and raw CUDA strictly for **algorithmic boundaries** (attention, MLA), **quantized Tensor Core GEMMs** (FP8/FP4), and **hot inference decode loops** verified by `nsys`/`ncu`.

---

## 6. 60-Second Cheat Sheet

- **Kernel Fusion Rule:** Unfused pointwise chains pay `2k` HBM tensor trips; vertical fusion drops them to `2` (1 read + 1 write), speeding up memory-bound ops `3–5×` without changing a single FLOP.
- **Compiler First, Graphs Always:** `torch.compile` (TorchInductor) auto-generates fused Triton kernels for ~80% of non-matmul ops; **CUDA Graphs** eliminate the `5–10 μs`/op CPU launch tax that destroys `batch=1` decode.
- **2025–2026 Kernel Ladder:** `torch.compile` / `FlexAttention` → **Triton** / **Helion** (tile-level Python) → **TileLang** / **DeepGEMM** (explicit scheduling / JIT FP8) → **CuTe DSL** (Python-native Blackwell TMEM/UMMA control).
- **FlashAttention Core:** Tiles `Q, K, V` in SRAM and tracks running `(m, l, o)` with exact rescaling `alpha = exp(m_old - m_new)`. Never materializes `T × T` in HBM (`O(T)` memory, `O(T² d² / M)` IO, exact output). Backward stores only `[B, h, T]` logsumexp `L` and recomputes `P` in SRAM.
- **FA-2 → FA-3 → FA-4:** **FA-2** added sequence parallelism (`~2×` FA-1); **FA-3** added Hopper TMA + WGMMA warp-specialized overlap + FP8 (`75–85%` H100, `~1.2–1.3 PFLOP/s` FP8); **FA-4** solved Blackwell's MUFU bottleneck via **degree-3 polynomial `exp2` on FMA units**, conditional rescaling, and **TMEM/UMMA (`tcgen05`)** in **CuTe DSL** (`1,613 TFLOP/s` BF16).
- **Decode & Custom Masks:** Use **FlashDecoding (`Split-KV`)** / **FlashInfer** / **FlashMLA** to saturate SMs on `batch=1` long-context decode, and **FlexAttention** to compile custom masks/score mods to FlashAttention speed.

---

**Previous:** [23. GPU Architecture, HBM/SRAM & Hopper → Blackwell → Rubin](23-gpu-architecture-and-memory-hierarchy.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [25. 5D Parallelism (DP, TP, PP, CP, Wide-EP) & Collectives](25-parallelism-5d-dp-tp-pp-cp-ep.md)
