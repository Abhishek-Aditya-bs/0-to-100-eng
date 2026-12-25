[← LLM Engineering Index](../README.md) · Chapter 23 of 44 · Track: GPU Systems & Parallelism

# 23. GPU Architecture, HBM/SRAM & Hopper → Blackwell → Rubin

> **Think of a modern AI GPU as a Ferrari factory (Tensor Cores) fed by a garden hose (HBM): if you fail to batch work or fuse kernels inside on-chip SRAM, you are paying for 989 TFLOP/s of H100 silicon and using 3.**

---

## 1. The Engineering Problem

Tracks 01–04 covered everything that makes a frontier LLM capable: Transformers, GQA/MLA, MoE routing, FP8/FP4 numerics, distributed training, and RLVR/agentic reasoning. Track 05 opens the hood on the physical silicon executing every tensor op underneath.

Nearly every major algorithmic breakthrough in modern LLM engineering is a direct workaround for hardware physics, not mathematical aesthetics:
- **FlashAttention** exists because reading and writing an `N × N` score matrix in HBM costs ~100× more time than computing the dot products.
- **GQA and MLA** exist because reading the KV cache bottlenecks token generation on HBM bandwidth, not floating-point math.
- **FP8 and FP4** exist because halving or quartering weight bit-width cuts HBM traffic proportionally while multiplying Tensor Core throughput.
- **Continuous batching** exists because a lone decoding user leaves >99.5% of Tensor Cores idle waiting on weight reads.
- **Rack-scale Wide-EP** exists because routing tokens across 256 MoE experts stalls immediately on inter-node InfiniBand or Ethernet.

Over the last decade, GPU matrix FLOPs scaled roughly 10× faster than HBM memory bandwidth. As a Senior SWE moving into AI systems, your primary mental shift is simple: **arithmetic is nearly free; moving bytes is the entire bill.**

---

## 2. The Mental Model in One Picture

Modern GPU performance is governed by two coupled pictures: a steep **memory bandwidth cliff** (top) and the **Roofline curve** it forces onto every kernel (bottom).

```text
  GPU MEMORY HIERARCHY (H100 -> B200 -> Vera Rubin)
  ===================================================================
  Tier                  Capacity/GPU     Bandwidth       Latency
  -------------------------------------------------------------------
  Registers             ~33-40 MB        >20 TB/s        ~1 cyc
  SRAM (SMEM + TMEM)    ~30-70 MB        ~19-33 TB/s     ~20-30 cyc
  L2 Cache              50-128 MB        ~10-12 TB/s     ~200 cyc
  HBM3 / HBM3e / HBM4   80-288 GB        3.35-22 TB/s    ~400+ cyc
  NVLink 4/5/6 (Intra)  8-72 GPU domain  0.9-3.6 TB/s    ~1-2 us
  IB / Eth (Inter-Node) Cluster          50-100 GB/s     ~2-10 us
  PCIe 5.0 (Host DRAM)  TBs (CPU)        ~64 GB/s        ~1-5 us

  ROOFLINE MODEL (H100 SXM BF16: 989 TFLOP/s, 3.35 TB/s HBM3)
  ===================================================================
  Achievable
  TFLOP/s (log)
    989 |                  +--------*P-------  Compute-Bound Roof
        |                 /  (ridge I* = 295)  (Tensor Cores full)
        |                /
        |               /   P = Prefill / B=512 MatMul (AI > 400)
        |   Memory-    /    D = Batch=1 Decode MatVec  (AI ~ 1)
        |   Bound     /     E = RMSNorm / Softmax      (AI ~ 1-5)
    3.4 |      *D *E /
        |     /     /       Below I*: Tensor Cores sit idle waiting
        +----+-----+-------------------------+--> AI (FLOPs / Byte)
             1    295 (I* = Peak / BW)     1000
```

Every tier maps cleanly onto the backend storage ladder you already optimize in production:

| GPU Memory Tier | Backend Systems Equivalent | Engineering Rule |
| :--- | :--- | :--- |
| **Registers / SRAM** | CPU L1 + local Redis cache | Load a tile once, reuse 100× |
| **L2 Cache** | Shared in-process cache | Exploit tile locality across SMs |
| **HBM (Global)** | Primary database / SSD | Cut round-trips ruthlessly |
| **NVLink / IB** | Intra-rack vs. cross-AZ RPC | Keep chatty comms inside NVLink |

---

## 3. How It Actually Works

### 3.1 CPU vs. GPU: Latency vs. Throughput Silicon

A server **CPU** is engineered for single-thread **latency**. It invests the majority of its die area in giant L3 caches, speculative branch predictors, and deep out-of-order pipelines so one branchy thread finishes as fast as possible.

A **GPU** is engineered for aggregate **throughput**. It strips out branch prediction and out-of-order machinery, spending that transistor budget on hundreds of **Streaming Multiprocessors (SMs)**—132 on H100 SXM, 148–160 on Blackwell B200—each packed with scalar CUDA cores and dedicated **Tensor Cores**.

```text
  CPU DIE (Latency-First)            GPU DIE (Throughput-First)
  ==============================     ==============================
  +------------+ +-------------+     +----------------------------+
  | Branch Pred| | Fat Core 0  |     | [SM][SM][SM][SM][SM][SM]   |
  | & O-o-O    | | Fat Core 1  |     | [SM][SM][SM][SM][SM][SM]   |
  +------------+ +-------------+     |  132-160 SMs (CUDA + TC)   |
  +----------------------------+     +----------------------------+
  |   Giant Shared L3 Cache    |     | Shared L2 Cache (50-128MB) |
  +----------------------------+     +----------------------------+
   "Win one sprint fast"              "Move a mountain per second"
```

Four hardware rules govern how code actually runs on those SMs:
- **SIMT Warps (32 Threads in Lockstep):** The SM never schedules individual threads; it schedules **warps** of 32 threads sharing a single instruction fetch/decode unit. Amortizing control logic across 32 lanes makes arithmetic cheap, but if threads inside a warp split on an `if/else`, the hardware serializes both paths with inactive lanes masked (**warp divergence**).
- **Zero-Overhead Latency Hiding:** Every active warp keeps its registers pinned in the SM's 256 KB register file. When Warp 0 stalls on a ~400-cycle HBM read, the SM scheduler switches to Warp 1 in **one clock cycle**—an async event loop with zero OS context-switch overhead. High **occupancy** (enough active warps per SM) keeps pipelines full; using too many registers or SRAM per block lowers occupancy and exposes HBM latency.
- **Thread Blocks & Grid:** A kernel launches a **grid** of **thread blocks**. Each block runs on one SM, where its warps cooperate via fast Shared Memory and `__syncthreads()` barriers. Blocks execute independently across SMs with no global barrier.
- **Tensor Cores (Matrix Engines):** Scalar CUDA cores do one scalar multiply-add per lane per clock (`67 TFLOP/s` FP32 on H100). **Tensor Cores** execute an entire matrix multiply-accumulate (`D = A · B + C`, from `16×16` tiles up to `64×64` / `128×256` async tiles on Hopper and Blackwell) in a single instruction. On H100, BF16 Tensor Cores deliver **989 TFLOP/s** (~15× scalar FP32), and FP8 hits **1,979 TFLOP/s** (~30×).

```text
  INSIDE ONE STREAMING MULTIPROCESSOR (SM) & WARP EXECUTION
  ===================================================================
  SM (H100: 132/chip | B200: 148-160/chip)
   |-- 4x Warp Schedulers (1-cycle switch among active warps)
   |-- Register File: 256 KB (per-thread private, ~1 cyc)
   |-- CUDA Cores (FP32/INT scalar) + Tensor Cores (matrix MMA)
   |-- Shared Mem / L1 SRAM: up to 228 KB (Hopper) / 128 KB (B200)
   +-- Tensor Memory (TMEM): 256 KB (Blackwell only, MMA accum)

  Warp divergence (32 threads split 16/16 on if/else):
   Step 1: run IF   [16 active | 16 masked] -> 50% wasted lanes
   Step 2: run ELSE [16 masked | 16 active] -> 2x total cycles
```

### 3.2 The Memory Hierarchy (The #1 Concept in AI Systems)

Understanding the bandwidth drop across every rung of the memory ladder explains 90% of AI systems design:
- **Register File (~20+ TB/s, 256 KB/SM):** Fastest storage on chip (~33 MB chip-wide on H100), private to each thread. Exceeding the register budget triggers silent spills to HBM ("local memory"), causing a ~100× slowdown.
- **Shared Memory / L1 SRAM (~19–33 TB/s aggregate):** Programmer-managed on-chip scratchpad—up to **228 KB/SM** on Hopper (~30 MB total). Blackwell adds a dedicated **256 KB Tensor Memory (TMEM)** per SM exclusively for MMA accumulators (`tcgen05` instructions), slashing register pressure so kernels can stage larger matrix tiles on chip.
- **L2 Cache (50 MB on H100, up to 128 MB on Blackwell):** Hardware-managed cache shared across all SMs; acts as the coalescing buffer between HBM and individual SMs.
- **HBM3 / HBM3e / HBM4 (`3.35 → 8.0 → 22` TB/s, `80 → 288` GB):** Vertically stacked DRAM dies bonded right next to the GPU over a wide silicon interposer. Model weights, activations, optimizer states, and KV caches all live here.
- **Host CPU DRAM (`~64 GB/s` PCIe 5.0; `~900 GB/s` NVLink-C2C):** On standard x86 PCIe servers, CPU RAM is 50×–125× slower than HBM—never touch it inside a hot loop. Grace-Blackwell's coherent `NVLink-C2C` narrows that gap for CPU-offloaded KV caches and giant embedding tables.
- **Cross-GPU Fabrics:** Intra-node/rack **NVLink + NVSwitch** delivers **900 GB/s** (NVLink 4), **1.8 TB/s** (NVLink 5), and **3.6 TB/s** (NVLink 6) per GPU. Cross-node **InfiniBand (NDR/XDR) or Spectrum-X Ethernet** delivers **50–100 GB/s** per NIC (`400–800 Gb/s`)—an order-of-magnitude step down that sets every parallelism boundary in Chapter 25.

### 3.3 The Roofline Model & Arithmetic Intensity

Every kernel pays two costs concurrently: Tensor Core math and HBM byte transfers. With ideal overlap, wall-clock time is bounded by whichever finishes last:

```text
  T_op  ≈ max( FLOPs / Peak_FLOPs ,  Bytes_HBM / HBM_BW )

  Arithmetic Intensity:   AI = FLOPs / Bytes_HBM    [FLOPs / byte]
  Hardware Ridge Point:   I* = Peak_FLOPs / HBM_BW  [FLOPs / byte]
```

If `AI < I*`, the op is **memory-bandwidth-bound** (Tensor Cores idle waiting on HBM). If `AI > I*`, it is **compute-bound** (Tensor Cores saturate). Compute the exact ridge points using **dense** Tensor Core specs:

```text
  H100 SXM (BF16):  989 TFLOP/s  ÷ 3.35 TB/s  ≈   295 FLOPs / byte
  H100 SXM (FP8): 1,979 TFLOP/s  ÷ 3.35 TB/s  ≈   591 FLOPs / byte
  B200     (BF16): 2,250 TFLOP/s ÷ 8.00 TB/s  ≈   281 FLOPs / byte
  B200     (FP8):  4,500 TFLOP/s ÷ 8.00 TB/s  ≈   563 FLOPs / byte
  B200     (FP4):  9,000 TFLOP/s ÷ 8.00 TB/s  = 1,125 FLOPs / byte
```

Notice the tightening vise: moving to **FP4** quadruples Blackwell's ridge point to **1,125 FLOPs/byte**. You must reuse every loaded byte over a thousand times just to keep FP4 Tensor Cores busy.

Now run real LLM ops through the roofline. Take a Llama-70B-scale BF16 FFN up-projection (`d = 8,192`, `4d = 32,768`; weight matrix `W` has `268M` params = `537 MB` in BF16):

1. **Batch=1 Decode (`[1, d] × [d, 4d]` MatVec):**
   - `FLOPs = 2 · 1 · 8,192 · 32,768 = 537M` FLOPs.
   - `Bytes ≈ 537 MB` (streaming `W`; activation bytes are tiny).
   - **`AI ≈ 1.0 FLOP/byte`** (`1 << 295` → brutally memory-bound).
   - **H100 time:** `max(0.00054 ms compute, 0.160 ms HBM) = 0.160 ms` → **0.34% Tensor Core utilization.**
   - **B200 time:** `max(0.00024 ms compute, 0.067 ms HBM) = 0.067 ms` → 2.4× faster purely from `8.0` vs. `3.35 TB/s` HBM bandwidth.
2. **Batch=256 Decode / Prefill (`[B, d] × [d, 4d]` GEMM):**
   - `FLOPs = 2 · B · d · 4d`; `Bytes = 2 · (B·d + d·4d + B·4d)`.
   - At `B = 256`: `AI = 256 ÷ (1 + 256/8192 + 256/32768) ≈ 246 FLOPs/byte`—climbing right up to H100's `295` and B200's `281` ridge.
   - At `B = 512` (or `T = 2,048` prefill): `AI ≈ 475–1,560 FLOPs/byte` → cleanly **compute-bound**. Same weights `W`, opposite hardware regime, flipped solely by reusing `W` across `B` tokens.
3. **Elementwise / Reduction Ops (RMSNorm, SwiGLU, RoPE, Softmax):**
   - Read tensor from HBM, perform 2–10 scalar ops per element, write back → **`AI ≈ 1–5 FLOPs/byte`**. Forever memory-bound unless fused in SRAM.

This yields the **hard HBM decode latency floor** for a single-user 70B model (reading all weights once per generated token, before KV cache):

```text
  70B Model Decode Ceiling = Weight_Bytes ÷ HBM_BW
  -------------------------------------------------------------------
  BF16 (140 GB) on H100 (3.35 TB/s):  ~41.8 ms/tok -> max ~24 tok/s
  BF16 (140 GB) on B200 (8.00 TB/s):  ~17.5 ms/tok -> max ~57 tok/s
  FP4   (35 GB) on B200 (8.00 TB/s):   ~4.4 ms/tok -> max ~228 tok/s
  FP4   (35 GB) on Rubin (22.0 TB/s):  ~1.6 ms/tok -> max ~625 tok/s
```

Every major LLM optimization maps directly onto this table:

| LLM Operation | Typical AI | Regime | Core Optimization Lever |
| :--- | :--- | :--- | :--- |
| **Prefill / Train GEMM** | `500–2,000+` | Compute-bound | Lower precision (`FP8`/`FP4`), Tensor Cores |
| **Naïve `T×T` Attention** | `~10–50` | Memory-bound | **FlashAttention** (tile in SRAM) |
| **RMSNorm / RoPE / SwiGLU** | `~1–5` | Memory-bound | **Kernel fusion** (Triton / `torch.compile`) |
| **Batch=1 Decode MatVec** | `~1` | Memory-bound | **Continuous batching**, **GQA/MLA**, **FP4** |

**Why SRAM Tiling Works:** Even a large GEMM would starve if every multiply-add read operands directly from HBM. Instead, cuBLAS and Triton break `A` and `B` into small **tiles** (e.g., `128×128` BF16 = `32 KB` per tile, `64 KB` pair), load each tile once into on-chip SRAM (`~19–33 TB/s`), and perform `2 · 128³ ≈ 4.2M` FLOPs before fetching the next tile. That single reuse loop lifts effective HBM arithmetic intensity by `~64×`—the exact foundation of Chapter 24's Triton and FlashAttention kernels.

### 3.4 TMA, TMEM & Warp Specialization

Before Hopper, GPU threads manually computed tile coordinates and issued loads through general registers—burning register budget and stalling math warps. Hopper and Blackwell decouple memory movement from math with hardware async pipelines:
- **TMA (Tensor Memory Accelerator):** A dedicated hardware DMA engine that asynchronously bulk-copies multi-dimensional tensor tiles from HBM directly into SM shared memory—handling bounds checks and bank-conflict swizzling in silicon from a single thread's descriptor.
- **Warp Specialization:** Inside one thread block, **producer warps** exclusively fire TMA loads into ring-buffered SRAM slots, while **consumer warps** drain ready tiles into asynchronous Tensor Core MMA (`wgmma` on Hopper, `tcgen05` UMMA backed by **256 KB TMEM** on Blackwell).

```text
  NAIVE SYNC LOOP:
   [Load Tile 0] -> [MMA 0] -> [Load Tile 1] -> [MMA 1]  (stalled!)

  HOPPER / BLACKWELL TMA + WARP SPECIALIZATION:
   Producer Warps (TMA): [HBM->SMEM 0][HBM->SMEM 1][HBM->SMEM 2]
   Consumer Warps (TC):        [MMA 0 -> TMEM][MMA 1 -> TMEM]
                                ^--- HBM latency completely hidden
```

### 3.5 MFU vs. HFU: Measuring Real Silicon Efficiency

Peak TFLOP/s is an unreachable ceiling. Training engineers measure real hardware efficiency with **MFU (Model FLOPs Utilization)**:

```text
  MFU = Achieved_Model_FLOPs_per_s / Peak_Dense_HW_FLOPs_per_s
      ≈ (6 · N_active · Tok_per_s) / (N_GPUs · Peak_Dense_FLOPs)
```

- **HFU (Hardware FLOPs Utilization)** includes extra forward FLOPs spent on **activation checkpointing** (recomputation), so `HFU ≥ MFU`. HFU measures how hot the Tensor Cores run; **MFU measures actual training progress per dollar.**
- **Why 40–55% MFU is heroic:** Even with FlashAttention and fused Triton kernels, a real training step still pays for memory-bound norms/softmax, AdamW optimizer reads/writes, cross-node gradient all-reduce, pipeline-parallel bubbles, and MoE routing skew. Rule of thumb: **>50% MFU is elite, 35–50% is healthy, <30% signals a systems bottleneck** (CPU dataloader starvation, un-overlapped comms, or unfused graphs).

| MFU Drain | Typical Hit | Primary Engineering Fix |
| :--- | :--- | :--- |
| **Memory-bound ops** | `10–20%` | Kernel fusion (`torch.compile` / Triton), FlashAttention |
| **Cross-node comms** | `10–20%` | Async `AllReduce` overlap, NVL72 rack-scale domains |
| **Pipeline / MoE skew** | `5–15%` | Interleaved 1F1B / DualPipe, auxiliary-loss-free balance |
| **CPU / launch gaps** | `3–10%` | CUDA Graphs, pinned async dataloaders, larger microbatches |

---

## 4. What Ships in Production (2025–2026)

All compute specs below are **per-GPU dense** Tensor/Matrix peak (excluding 2:4 structured sparsity) verified against official 2025–2026 datasheets:

| Platform | Dense Compute (GPU) | HBM Capacity & BW | Scale-Up Fabric |
| :--- | :--- | :--- | :--- |
| **H100 / H200 SXM** | 989 BF16 / 1,979 FP8 TF | 80 GB @ 3.35 TB/s (H200: 141 GB @ 4.8) | NVLink 4: 900 GB/s (8-GPU node) |
| **B200 / GB200 NVL72** | 2,250 BF16 / 4,500 FP8 / 9,000 FP4 TF | 192 GB HBM3e @ 8.0 TB/s (13.4 TB/rack) | NVLink 5: 1.8 TB/s (72-GPU, 130 TB/s) |
| **B300 / GB300 NVL72** | ~2.5 PF BF16 / ~5 PF FP8 / ~15 PF FP4 | 288 GB HBM3e @ 8.0 TB/s (~20 TB/rack) | NVLink 5: 1.8 TB/s (72-GPU, 130 TB/s) |
| **Vera Rubin NVL72** | ~25 PF NVFP4 dense (50 PF sparse) | 288 GB HBM4 @ ~22 TB/s (~20.7 TB/rack) | NVLink 6: 3.6 TB/s (72-GPU, 260 TB/s) |
| **AMD Instinct MI355X** | 2,517 BF16 / 5,033 FP8 / 10,066 FP4 TF | 288 GB HBM3e @ 8.0 TB/s (CDNA 4) | Infinity Fabric (8-GPU UBB node) |
| **Google TPU v7 Ironwood** | 2,307 BF16 / 4,614 FP8 TF (v6e: 918) | 192 GB HBM3e @ 7.38 TB/s (v6e: 32 GB) | ICI: 1.2 TB/s (9,216-chip 3D Torus) |

Four architectural shifts define the 2025–2026 datacenter stack:
- **Rack-Scale Computing (`NVL72`) = One Giant Logical GPU:** On Hopper, fast NVLink stops at 8 GPUs; GPU 9 drops ~10×–18× onto InfiniBand. **GB200 / GB300 NVL72** wires **72 GPUs + 36 Grace CPUs** across a liquid-cooled copper backplane with **130 TB/s aggregate NVLink 5** (**260 TB/s NVLink 6** on Vera Rubin). That collapses the node boundary across an entire rack—turning 72 chips into one logical GPU with 13.4–20.7 TB of unified HBM, which is the exact hardware unlock behind **Wide-EP (Expert Parallelism)** for 671B–1T+ MoEs (DeepSeek-V3/R1 class).

```text
  HOPPER ERA (8-GPU NVLink)         BLACKWELL / RUBIN (72-GPU RACK)
  ==============================    =================================
  [8x H100: 900 GB/s NVLink 4]      [ 72x Blackwell / Rubin GPUs   ]
              |                     [ 130 TB/s NVL5 / 260 TB/s NVL6]
      50-100 GB/s InfiniBand        [ 13.4-20.7 TB Unified HBM     ]
        (10-18x cliff!)             [ -> Wide-EP64/72 without IB!  ]
              |                     =================================
  [8x H100: 900 GB/s NVLink 4]        Scale-out: 800 Gb/s CX-8/XDR
```

- **Dual-Die Packaging as One GPU:** Both Blackwell (`B200`/`B300`) and Rubin hit the lithography reticle limit, stitching two dies together via a **10 TB/s NV-HBI** interconnect so CUDA sees one coherent GPU. (Early Rubin roadmaps wrote `NVL144` by counting 144 dies; the official rack product is **Vera Rubin NVL72**: 72 dual-die GPUs + 36 Vera CPUs.)
- **Blackwell Ultra (`B300`) & Vera Rubin (`HBM4`) Target Reasoning Decode:** Long-thinking reasoning models generate 10k–64k output tokens per query, crushing KV-cache capacity and HBM bandwidth. B300 expands to **288 GB HBM3e** (12-Hi stacks) and boosts dense FP4 ~1.5× over B200. **Rubin** adopts **HBM4**, doubling each stack's bus width from 1,024-bit to 2,048-bit to push bandwidth from `8.0 → 22 TB/s` per GPU—directly smashing the decode memory wall.
- **Non-NVIDIA Alternatives:** **AMD Instinct MI355X** matches B300's 288 GB / 8.0 TB/s HBM3e and outperforms B200 on dense BF16/FP8/MXFP4 silicon, shining on 8-GPU inference nodes. **Google TPU v7 (Ironwood)** pairs B200-class HBM3e (`7.38 TB/s`) and native FP8 (`4,614 TFLOP/s`) with a **9,216-chip 3D Torus ICI fabric** and dedicated SparseCores—leading for massive synchronous training and serving inside XLA/JAX.

### 4.1 Why Silicon Generations Reshape Serving Economics

Consider serving a frontier **671B MoE** (e.g., DeepSeek-V3/R1 class, ~37B active params) in production:
- **On 8× H100 SXM (640 GB HBM3 total):** FP8 weights alone need ~671 GB, barely missing a single 8-GPU node. You are forced to split across **two nodes over InfiniBand** (or compress aggressively), adding inter-node `All-to-All` latency to every decode token.
- **On GB200 / GB300 NVL72 (13.4–20 TB HBM3e, 130 TB/s NVLink 5):** You spread 256 experts across **32–72 GPUs inside one NVLink domain** (Wide-EP). Each GPU stores only a few experts, freeing hundreds of gigabytes for long-context KV caches while keeping `All-to-All` dispatch sub-millisecond on copper NVLink.
- **On Vera Rubin NVL72 (20.7 TB HBM4 @ 22 TB/s/GPU, 260 TB/s NVLink 6):** Nearly tripling per-GPU HBM bandwidth directly lifts single-stream decode speed for test-time reasoning chains while doubling NVLink fabric headroom for trillion-parameter MoEs.

Hardware evolution is no longer just "faster FLOPs per chip"—it is **bigger flat memory domains** (`8 → 72 GPUs`) paired with **wider HBM interfaces** (`3.35 → 8.0 → 22 TB/s`) that remove the exact bottlenecks holding back reasoning and MoE workloads.

---

## 5. Trade-Offs & Production Gotchas

- **The 2:4 Sparsity Spec-Sheet Trap:** Vendors headline **2:4 structured sparsity** numbers (exact 2× multiplier: H100 "1,979 BF16 / 3,958 FP8", B200 "18–20 PFLOPS", Rubin "50 PFLOPS"). Nearly zero frontier LLMs run 2:4 weight pruning due to accuracy loss. Always divide sparse claims by 2 to get **dense** TFLOP/s before computing rooflines or MFU.
- **Wave Quantization & Unaligned Matrix Shapes:** Launching **133 thread blocks** onto a **132-SM** H100 fills wave 1 completely and runs block 132 alone in wave 2 while 131 SMs sit idle—cutting throughput nearly in half. Unpadded shapes not divisible by `64` or `128` (like raw vocab size `50,257`) waste Tensor Core lanes and break vectorized loads. Always pad hidden dims, vocabularies, and tile sizes to multiples of `64` or `128`.
- **PCIe vs. SXM / NVLink Cliff:** Cheaper PCIe H100/B200 instances look attractive on hourly billing until you turn on Tensor Parallelism or MoE All-to-All. Dropping from `900–1,800 GB/s` NVLink to `~64 GB/s` PCIe 5.0 creates a `14×–28×` interconnect cliff that tanks multi-GPU throughput.
- **Uncoalesced Global Reads & SRAM Bank Conflicts:** HBM fetches happen in aligned 32-byte/128-byte cache sectors; strided reads across a warp waste up to 97% of fetched bytes. Inside SMEM, memory is split into 32 parallel banks; if threads in a warp hit the same bank simultaneously (e.g., transposing a power-of-two tile without padding or XOR swizzling), accesses serialize up to 32×. Inspect both directly with NVIDIA Nsight Compute (`ncu`).
- **Thermal Throttling & Straggler Amplification:** Blackwell Ultra and MI355X draw **1,100–1,400W per GPU** (120–140+ kW per NVL72 rack). Because collectives (`AllReduce`, `All-to-All`) barrier-synchronize all peers, one GPU throttling clocks by 15% from a clogged liquid-cooling manifold drags the entire 72-GPU rack—or 10,000-GPU training run—down by 15%. Continuously monitor per-GPU clock throttle reasons, ECC pages, and NVLink CRC retries.

**60-Second Bottleneck Triage (`nsys` + `ncu`):** When a GPU job feels slow, classify it before touching code:

```text
  Open Nsight Systems (nsys) timeline on 1 training/decode step:
   |-- Big white gaps between GPU kernels?
   |    -> CPU launch-bound     -> Fix: CUDA Graphs, async loader
   |-- `ncclKernel` dominates wall-clock time?
   |    -> Comm-bound           -> Fix: overlap comms, stay NVLink
   +-- GPU stream packed solid  -> inspect top op in Nsight (ncu):
        |-- HBM BW > 70%, Tensor Core < 30%?
        |    -> Memory-bound    -> Fix: fuse in SRAM, batch, FP8/4
        +-- Tensor Core > 70%, HBM BW < 50%?
             -> Compute-bound   -> Fix: lower precision or scale
```

---

## 6. 60-Second Cheat Sheet

- **First Law of AI Hardware:** Compute grew ~10× faster than memory bandwidth. Optimize **HBM bytes moved**, not FLOPs saved.
- **Memory Cliff to Memorize:** Registers (`>20 TB/s`) → SRAM/TMEM (`~19–33 TB/s`, ~10× HBM) → L2 (`~10 TB/s`) → **HBM (`3.35` H100 → `8.0` B200/B300/MI355X → `22 TB/s` Rubin)** → NVLink (`0.9–3.6 TB/s`) → IB/Eth (`50–100 GB/s`) → PCIe (`~64 GB/s`).
- **Roofline Ridge Points (`Peak_Dense ÷ HBM_BW`):** **~295** (H100 BF16), **~281** (B200 BF16), **~563** (B200 FP8), **1,125** (B200 FP4). Below `I*` = memory-bound; above `I*` = compute-bound.
- **Why LLM Ops Split in Two:** Prefill and large-batch GEMMs (`AI > 300`) saturate Tensor Cores; `Batch=1` decode (`AI ≈ 1`) and elementwise ops like RMSNorm/Softmax (`AI ≈ 1–5`) leave Tensor Cores >99% idle.
- **Hopper → Blackwell → Rubin Pillars:** **TMA** async DMA + **warp specialization** hide HBM latency; Blackwell's **256 KB TMEM** relieves register pressure; **NVL72** turns 72 GPUs into one logical GPU (`130 → 260 TB/s`); **HBM4** jumps bandwidth to `22 TB/s`.
- **Production Rules:** Never use 2:4 sparse TFLOP/s in MFU math, pad matmul dims to multiples of `64/128`, expect **40–55% MFU** on healthy frontier runs, and keep Tensor Parallelism / Wide-EP strictly inside NVLink.

---

**Previous:** [22. Agentic RL & Tool-Integrated Reasoning](../04-alignment-and-reasoning/22-agentic-rl-and-tool-integrated-reasoning.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [24. Custom Kernels, Triton & FlashAttention-2/3/4](24-custom-kernels-triton-and-flashattention.md)
