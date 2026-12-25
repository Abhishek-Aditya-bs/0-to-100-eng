[← LLM Engineering Index](../README.md) · Chapter 17 of 44 · Track: Pretraining & Fine-Tuning

# 17. Distributed Training at Scale (ZeRO, FSDP2, Checkpointing)

> **Think of ZeRO-3 / FSDP2 as just-in-time streaming scatter-gather over NVLink: every GPU owns only `1/N` of the parameter database and pages in each layer's shard right before executing it. At 10,000+ GPUs, training becomes a synchronous distributed transaction where one slow NIC stalls the entire fleet—making async checkpointing and automated fault recovery just as critical as your optimizer.**

---

## 1. The Engineering Problem

Chapters 12 through 16 built the complete single-model training recipe: curated data pipelines, AdamW/Muon optimizers, BF16/FP8 numerics, quantization, and SFT/LoRA fine-tuning. Now comes the physical wall that stops single-GPU training cold: **memory accounting and cluster reliability.**

Take a standard **70B-parameter dense LLM** trained in mixed-precision BF16 with AdamW (Chapters 13 & 14). Even before processing a single input token, the **static training state** consumes **16 bytes per parameter**:

```text
  70B DENSE LLM — STATIC VRAM BILL (MIXED-PRECISION ADAMW)
  ========================================================
  1. Model weights (BF16)       2 B/p   ->   140 GB
  2. Gradients (BF16)           2 B/p   ->   140 GB
  3. FP32 master weights        4 B/p   ->   280 GB  -+
  4. FP32 Adam momentum (m)     4 B/p   ->   280 GB   | 840 GB
  5. FP32 Adam variance (v)     4 B/p   ->   280 GB  -+ (75%!)
  --------------------------------------------------------
  TOTAL STATIC STATE           16 B/p   -> 1,120 GB (1.12 TB)
  Single H100 (80 GB):   14x too small
  Single B200 (192 GB):  ~6x too small
```

Notice the uncomfortable ratio: **75% of static VRAM (`12 B/param`) is AdamW's FP32 optimizer state**, kept solely so tiny weight updates do not underflow in BF16.

Static state is only half the bill. **Activations**—intermediate tensors retained from forward to compute gradients during backward—scale with `B × T × L × d` (micro-batch × sequence length × layers × hidden dimension). Even after FlashAttention eliminates the quadratic `T²` attention-score matrix, a 70B model (`L = 80, d = 8,192`) at `32K–128K` context easily demands **hundreds of GBs** of activation memory on top of the `1.12 TB` static ledger.

Solving memory unlocks multi-node scaling, which triggers the second wall: **fleet failure physics.** Synchronous data-parallel training forces every GPU to wait at collective barriers every step. Across 16,384 GPUs, hardware faults (HBM3 ECC errors, NVLink flaps, dying optical transceivers, silent bit flips) strike every few hours. Without non-blocking checkpoints and elastic recovery, a frontier cluster burns millions of USD restarting from stale disk snapshots.

---

## 2. The Mental Model in One Picture

Every data-parallel architecture answers two questions: **which rows of the 16-byte ledger are sharded across `N_d` GPUs**, and **how collective traffic overlaps with Tensor Core math**:

```text
  PART A: PER-GPU STATIC VRAM (N_d = 8 GPUs, 16 B/param total)
  [W=weights 2B | G=grads 2B | O=AdamW FP32 opt states 12B]

  DDP     [WW][GG][OOOOOOOOOOOO]  16.00 B/p  (100% replicated)
  ZeRO-1  [WW][GG][O*]             5.50 B/p  (opt sharded /8)
  ZeRO-2  [WW][G*][O*]             3.75 B/p  (+ grads /8)
  ZeRO-3  [W*][G*][O*]             2.00 B/p  (+ weights /8)
  FSDP2   ^--- each GPU owns 1/N_d slice; pages W in per layer

  PART B: FSDP2 / ZeRO-3 ASYNC PREFETCH & OVERLAP TIMELINE
  Forward (streamed layer by layer, 1 -> L):
   Comm:    [AG L1][AG L2][AG L3]...
   Compute:        [Fwd L1][Fwd L2][Fwd L3]...
   HBM:            free L1 free L2 free L3

  Backward (reverse order, L -> 1):
   Comm:    [AG L ][AG L-1][RS L ][AG L-2][RS L-1]...
   Compute:        [Bwd L ][Bwd L-1][Bwd L-2]...
   (AG = All-Gather weights, RS = Reduce-Scatter grads)
```

For Senior SWEs coming from distributed backend systems, every primitive maps cleanly onto familiar infrastructure patterns:

| Training Primitive | Distributed Backend Equivalent |
| :--- | :--- |
| **DDP** | Full active-active replicas syncing WAL diffs |
| **ZeRO-3 / FSDP2** | Sharded KV store with just-in-time page-in |
| **HSDP (2D Mesh)** | Rack-local sharding + cross-rack gradient sync |
| **Async DCP** | Copy-on-write RAM snapshot + background S3 flush |

---

## 3. How It Actually Works

### 3.1 The Memory Wall Accounting (70B Across 8 vs. 64 GPUs)

With `Ψ` parameters across `N_d` data-parallel GPUs, each ZeRO stage shards one more row of the 16-byte ledger. Watch the hard asymptotic floors for ZeRO-1 (`4 B/p`) and ZeRO-2 (`2 B/p`) versus ZeRO-3's floorless `16 / N_d`:

| Strategy | Bytes / Param | 70B @ `N_d=8` | 70B @ `N_d=64` |
| :--- | :--- | :--- | :--- |
| **DDP** | `16` | `1,120 GB` | `1,120 GB` |
| **ZeRO-1** | `4 + 12/N_d` | `385 GB` | `293 GB` (floor `280`) |
| **ZeRO-2** | `2 + 14/N_d` | `263 GB` | `155 GB` (floor `140`) |
| **ZeRO-3 / FSDP2** | `16/N_d` | `140 GB` | `17.5 GB` (fits 80 GB) |

**The punchline:** No cluster size on earth makes DDP, ZeRO-1, or ZeRO-2 fit a 70B dense model on 80 GB GPUs by themselves—unsharded BF16 weights alone (`140 GB`) blow past HBM. At `N_d = 64`, FSDP2 drops static state to `17.5 GB/GPU`, leaving `~62 GB` for activations, CUDA kernels, and NCCL buffers.

Now account for the **activation ledger**:

```text
  M_act ~= c * L * B * T * d   +   L * B * h * T^2
           \______  _______/       \_____  ______/
                  \/                     \/
         linear in T (FFN,       quadratic attn scores
         norms, QKV; c ~ 20-34B) (killed by FlashAttention)
```

Plug in a 70B model (`L = 80, d = 8,192`) at `B = 1` and `T = 32,768` with FlashAttention enabled and `c ≈ 24 B`: `24 × 80 × 1 × 32,768 × 8,192 ≈ 515 GB` of activations on a single GPU! Two levers cut this down before you ever split layers across GPUs:

- **Gradient accumulation (`K` micro-batches):** Global batch size is fixed by optimization physics (`tokens/step = B_micro × T × N_d × K`). Running `K` sequential micro-batches cuts activation VRAM by `K×` with identical math—as long as you scale each loss by `1/K` and suppress intermediate gradient syncs:

```python
optimizer.zero_grad()
for k in range(K):
    # Skip cross-GPU All-Reduce until the final micro-batch
    sync_ctx = model.no_sync() if k < K - 1 else nullcontext()
    with sync_ctx:
        loss = cross_entropy(model(x[k]), y[k]) / K
        loss.backward()           # accumulates into .grad
optimizer.step()
```

- **Activation checkpointing:** Drops stored intermediate tensors and recomputes them during backward (Section 3.4).

### 3.2 DDP → ZeRO-1 / 2 / 3 & Communication Math (`2·Ψ` vs. `3·Ψ`)

Why do ZeRO-1 and ZeRO-2 give `4×` to `8×` memory savings at **zero extra communication** compared to DDP? Look inside **Ring All-Reduce**:

```text
  DDP Ring All-Reduce = Reduce-Scatter (1*Psi) + All-Gather (1*Psi)
  Total bytes/GPU     = 2 * ((N_d - 1) / N_d) * Psi  ~=  2 * Psi
  (Independent of N_d! Scales cleanly to 10,000+ GPUs.)
```

ZeRO simply inserts the optimizer step *between* those two existing phases instead of duplicating them:

- **ZeRO-1 (`4×` cut at large `N_d`, `2·Ψ` comm):** Each GPU owns `1/N_d` of AdamW's FP32 state. After backward, run **Reduce-Scatter (`1·Ψ`)** on gradients, update only your local `1/N_d` parameter shard, and **All-Gather (`1·Ψ`)** the updated BF16 weights. Identical `2·Ψ` volume to DDP.
- **ZeRO-2 (`8×` cut at large `N_d`, `2·Ψ` comm):** Stream **Reduce-Scatter (`1·Ψ`)** layer-by-layer during backward and immediately free gradients belonging to other ranks, then **All-Gather (`1·Ψ`)** updated weights after the step. Still `2·Ψ`.
- **ZeRO-3 (`N_d×` cut, `3·Ψ` comm):** Weights are sharded too, so no GPU holds the whole model at rest. Every layer executes an **All-Gather (`1·Ψ`)** just before forward, frees the gathered weights right after, runs a second **All-Gather (`1·Ψ`)** before backward, and **Reduce-Scatters (`1·Ψ`)** gradients afterward—totaling `3·Ψ` (`1.5×` DDP).

**How `3·Ψ` stays fast:** FSDP2 / ZeRO-3 issues the All-Gather for layer `l + 1` asynchronously on a dedicated CUDA stream while Tensor Cores execute layer `l`. Communication completely disappears behind compute whenever:

```text
  T_compute(layer) >= T_allgather(layer)
  (2 * B_micro * T * N_layer) / FLOPs_gpu >= (2 * N_layer) / BW_link
  => B_micro * T >= FLOPs_gpu / BW_link   (critical tokens/GPU)
```

Read that ratio carefully: faster GPUs (higher `FLOPs_gpu`) or slower links (lower `BW_link`) force a larger `B_micro × T` per GPU to keep Tensor Cores fed during All-Gather.

### 3.3 PyTorch FSDP2 (`DTensor`) & Hybrid Sharded Data Parallel (HSDP)

Legacy **FSDP1** (now deprecated) packed every parameter in a wrapped module into one contiguous 1D `FlatParameter` buffer. That hack broke clean tensor semantics—triggering extra buffer copies, blocking mixed frozen/trainable LoRA parameters (Chapter 16), causing `torch.compile` graph breaks, and requiring expensive collective gathers just to write checkpoints.

**PyTorch FSDP2** (`fully_shard`, the 2025–2026 default) replaces `FlatParameter` with **per-parameter dim-0 sharding on native `DTensor`** (`Shard(0)`):

| Dimension | Legacy FSDP1 | Modern FSDP2 (`DTensor`) |
| :--- | :--- | :--- |
| **Representation** | Flattened 1D `FlatParameter` | Per-param `DTensor(Shard(0))` |
| **Memory overhead** | Extra copy/padding buffers | Zero flat copy (`~7%` less HBM) |
| **Composability** | Fragile w/ TP, LoRA, FP8 | Native `DeviceMesh` + `compile` |
| **Checkpointing** | Needs gather/re-flatten | Direct comm-free sharded DCP |

When scaling past a single 8-GPU node, pure ZeRO-3 exposes a brutal fabric cliff: intra-node **NVLink/NVSwitch** delivers `~900 GB/s` per GPU (Hopper) to `1.8 TB/s` (Blackwell), whereas inter-node **InfiniBand/RoCE** delivers `~50–100 GB/s` per GPU—a **10×–18× drop**. Streaming layer-by-layer weight All-Gathers across slow inter-node links stalls Tensor Cores.

**HSDP (Hybrid Sharded Data Parallel)** solves this with a 2D `DeviceMesh` using `(Replicate(), Shard(0))` placement—FSDP2 sharding *inside* each fast NVLink node, DDP gradient All-Reduce *across* nodes:

```python
from torch.distributed.device_mesh import init_device_mesh
from torch.distributed.fsdp import fully_shard

# 64 GPUs = 8 nodes x 8 GPUs: DDP across nodes, FSDP2 in-node
mesh = init_device_mesh("cuda", (8, 8), mesh_dim_names=("dp", "fs"))

for layer in model.layers:
    fully_shard(layer, mesh=mesh)   # AG/RS stays inside NVLink
fully_shard(model, mesh=mesh)       # 1x grad sync over IB/RoCE
```

Two practical FSDP2 levers finish the memory picture:

- **Mixed-precision & FP8 collectives (`MixedPrecisionPolicy`):** Keep master weights in FP32, cast parameters to BF16 or FP8 *before* the All-Gather (halving wire bytes under FP8!), and optionally run Reduce-Scatter in FP32 to protect small-gradient precision (Chapter 14).
- **CPU / NVMe offload (`CPUOffloadPolicy` / ZeRO-Offload):** When GPU count is tiny and wall-clock time is cheap, pin optimizer states and inactive shards to host DRAM over PCIe—trading 2×–4× slower steps to fit large fine-tunes on a single workstation.

### 3.4 Activation Checkpointing & Selective Recomputation (SAC)

When long contexts (`32K–128K`) still push activations past HBM after FlashAttention and micro-batching, you trade extra FLOPs for VRAM via **rematerialization**:

```text
  FULL CHECKPOINTING (~5-10x VRAM cut, ~+33% FLOPs):
  Forward:  x_l -> [RMSNorm -> QKV GEMM -> Attn -> SwiGLU] -> x_l+1
            SAVE x_l only; DROP everything inside the block
  Backward: Re-run ENTIRE block (all heavy GEMMs!) before dLoss/dx

  SELECTIVE ACTIVATION CHECKPOINTING / SAC (~70% cut, ~+5-10% FLOPs):
  Forward:  SAVE compact expensive GEMM outputs (QKV, O, MLP matmuls)
            DROP memory-heavy cheap ops (softmax, dropout, RMSNorm,
            elementwise SwiGLU gates) -> recompute only those in bwd!
```

Why does **SAC** dominate production runs? Because GEMMs account for `>90%` of Transformer FLOPs while pointwise/normalization ops account for a disproportionate share of activation bytes. Saving the matmuls and discarding the cheap elementwise tensors captures **~70% of full checkpointing's memory savings for only ~5–10% extra FLOPs**:

```python
from torch.utils.checkpoint import (
    CheckpointPolicy, create_selective_checkpoint_contexts,
)

def sac_policy(ctx, op, *args, **kwargs):
    if op == torch.ops.aten.mm.default:
        return CheckpointPolicy.MUST_SAVE       # keep heavy GEMMs
    return CheckpointPolicy.PREFER_RECOMPUTE    # drop cheap ops
```

### 3.5 Cluster Fault Tolerance, Async Checkpointing & Goodput

At single-node scale, hardware failure is an annoyance. At **16,384 GPUs**, assuming each node has a healthy 30-day MTBF, joint cluster MTBF collapses to **hours**. Real production faults span HBM3 uncorrectable ECC errors, liquid-cooling thermal throttling, NVLink/NVSwitch link flaps, failing optical transceivers, and **Silent Data Corruption (SDC)**—where a degraded ALU or memory controller silently corrupts math without raising any driver or OS error.

Four mechanisms turn a fragile 10,000-GPU fleet into a reliable training engine:

```text
  BLOCKING CHECKPOINT (naive torch.save -> 10-15% cluster waste):
  GPU: [Step t][====== IDLE 5-15 min waiting on Lustre/S3 ======][t+1]

  ASYNC DCP + PEER RECOVERY (2025-2026 standard -> <1% overhead):
  GPU: [Step t][D2H 1s][Step t+1][Step t+2][Step t+3]...
  CPU:         [pinned RAM]=====[background flush to Lustre/S3]==>
  Peer:        [mirror shard to neighbor host RAM for fast recovery]
```

1. **Async Non-Blocking Checkpointing (`torch.distributed.checkpoint` / DCP):** Each rank snapshots its local `DTensor` shard from GPU HBM into pinned CPU RAM in **1–2 seconds** via PCIe, resumes GPU training immediately, and flushes to Lustre/S3 on background threads. Always save the **complete state**: weights, FP32 master, Adam `m` and `v`, LR schedule step, RNG seeds, and exact dataloader offset.
2. **In-Memory Peer Recovery & Online Resharding:** Reloading terabytes from cold object storage after every crash still burns 10–20 minutes. Systems like **TorchFT** (`send_checkpoint` / `recv_checkpoint`), **ByteCheckpoint**, and **MegaScale** stream fresh weights directly from surviving replicas' memory into hot-spare nodes and support **topology-agnostic online resharding** so jobs resume cleanly even when node counts change elastically.
3. **Straggler Detection & SDC Defenses:** Because synchronous collectives run at `min(speed_i)`, one thermal-throttled GPU stalls thousands of peers. Production stacks run per-rank step-time skew detectors, PyTorch's **NCCL flight recorder** (capturing recent collectives before timeouts), and two-tier online SDC detectors like ByteDance's **AEGIS** (`cSensor` inline telemetry at `<1%` overhead + `cVerifier` isolated hardware fingerprinting).
4. **Goodput × MFU = Real Fleet Efficiency:** Never celebrate raw step speed alone:

```text
  MFU      = (6 * N * tokens_per_sec) / (N_gpus * Peak_FLOPs_gpu)
  Goodput  = effective_training_time / total_wall_clock_time
  Real Eff = MFU * Goodput   (target: 38-45% MFU, >90-95% Goodput)
```

Notice that `MFU` strictly counts useful model FLOPs (`6N`/token)—excluding activation recompute—while `Goodput` penalizes crashes, rollbacks, stragglers, and blocking checkpoint stalls.

When telemetry catches an anomaly in flight, production training controllers follow a strict escalating runbook instead of paging humans on every blip:

| Trigger Signal | Automated Response | Recovery Cost |
| :--- | :--- | :--- |
| **Mild grad-norm spike** | Global clip (`1.0`), continue | Zero steps lost |
| **Extreme loss / NaN batch** | Drop batch, skip optimizer step | 1 step lost |
| **ECC / NVLink / Straggler** | Cordon node, swap hot spare | Seconds (peer RAM) |
| **SDC / persistent divergence** | Roll back to clean DCP, skip shard | Minutes (1 cadence) |

---

## 4. What Ships in Production (2025–2026)

| Production System | Scale & Stack | Key Verified Telemetry / Design |
| :--- | :--- | :--- |
| **Meta Llama 3 405B** | `16,384` H100s, 54 days | `419` unexpected stops; `>90%` goodput |
| **DeepSeek-V3** | `2,048` H800s, HAI-LLM | ZeRO-1 + DualPipe + 64-EP; `0` rollbacks |
| **ByteDance MegaScale** | `12,288` GPUs, 175B | `55.2%` MFU; AEGIS SDC + ByteCheckpoint |
| **PyTorch TorchTitan** | Native FSDP2 + DCP | `DTensor` + `compile` + `>6×` faster DCP |

- **PyTorch FSDP2 + TorchTitan:** Meta's reference PyTorch-native stack uses `fully_shard` (`DTensor` + `DeviceMesh`) as its default data-parallel engine, stacking cleanly with Tensor/Context/Expert Parallelism, FlexAttention, MXFP8/NVFP4 on Blackwell, and **DCP cached save plans** (cutting background checkpoint overhead by `>6×` on multi-thousand GPU H200 Llama-3-70B runs).
- **NVIDIA Megatron-Core & DeepSpeed ZeRO++:** Megatron-Core remains the dominant engine for giant dense and MoE training via its ZeRO-1-style **Distributed Optimizer**, fine-grained SAC, and `torch_dist` reshardable checkpoints. **DeepSpeed ZeRO++** rescues bandwidth-limited clusters via quantized collectives and hierarchical partitioning (HP) to shrink cross-node ZeRO-3 traffic.
- **Meta's Llama 3 405B Reliability Proof:** Over 54 days on 16,384 H100s, Meta hit **466 total interruptions—419 unexpected** (one crash roughly every **3 hours**). About **78%** were confirmed or suspected hardware failures (GPU/NVLink `~35%`, HBM3 `~17%`). Automated health checks, hot-spare swapping in their MAST scheduler, and NCCL flight recorders limited major manual interventions to just **3 incidents**, sustaining **>90% goodput**.
- **DeepSeek-V3's Bandwidth-Aware Restraint:** Running on export-throttled 2,048 H800s, DeepSeek skipped heavy cross-node ZeRO-3 completely. Pairing **ZeRO-1** with **16-way Pipeline Parallelism (DualPipe)**, **64-way Expert Parallelism**, and custom FP8/DeepEP kernels hid cross-node traffic behind compute—finishing 14.8T tokens (`2.788M` GPU-hours) with **zero irrecoverable loss spikes and zero rollbacks**.
- **TorchFT & ByteCheckpoint:** Elastic recovery matured from bespoke internal scripts into standard libraries: **ByteCheckpoint** decouples storage layout from parallel topology for instant resharding across FSDP/Megatron, while **TorchFT** adds peer-to-peer replica checkpoint transport directly into PyTorch.

---

## 5. Trade-Offs & Production Gotchas

| Mode | Static VRAM / GPU | Comm Volume | Best Hardware Fit |
| :--- | :--- | :--- | :--- |
| **DDP** | `16 B/p` (full) | `2·Ψ` | Small models fitting 1 GPU |
| **ZeRO-2** | `2 + 14/N_d B/p` | `2·Ψ` | 7B–13B across multi-GPU |
| **FSDP2 / ZeRO-3** | `16/N_d B/p` | `3·Ψ` | 70B+ over fast NVLink/IB |
| **HSDP (2D Mesh)** | `16/N_local B/p` | `3·Ψ` in / `2·Ψ` out | Multi-node 70B+ clusters |

**Five production gotchas that quietly burn cluster budgets:**

- **Running ZeRO-3 over slow cross-node Ethernet without HSDP:** Streaming `3·Ψ` layer-by-layer All-Gathers across oversubscribed Ethernet or slow TCP links starves Tensor Cores on every layer, collapsing MFU below 15%. Always confine FSDP2 sharding to fast NVLink/IB domains via **HSDP** (or switch to ZeRO-1 + PP/TP).
- **Silent Data Corruption (SDC) poisoning loss without crashing:** Unlike an HBM ECC crash that cleanly evicts a rank, an SDC emits silent numeric garbage from one faulty GPU. `All-Reduce` averages that corruption into every GPU in the cluster—causing mysterious loss spikes or `NaN` divergence hours later and poisoning recent checkpoints. Deploy lightweight inline gradient/norm sensors and isolate suspect nodes immediately.
- **Synchronous checkpoint saves burning 10–15% of GPU-hours:** Calling blocking `torch.save()` or waiting on Lustre/S3 metadata locks stalls thousands of GPUs on every save cadence. Always stage sharded state into pinned CPU RAM asynchronously via DCP so GPU execution never waits on storage I/O.
- **One thermal-throttled straggler stalling 1,000+ GPUs:** Synchronous training advances at `min(speed_i)`. A single GPU dropping clocks from cooling drift—or a flapping optical transceiver triggering RDMA retransmits—taxes the entire cluster equally. Alert on per-rank step-time skew and auto-cordon lagging nodes.
- **Weights-only resume & forgotten `/K` scaling:** Restarting from model weights without AdamW's `m, v` moments and the exact dataloader cursor creates a sharp loss spike and duplicated batches. Likewise, omitting `/ K` during gradient accumulation silently multiplies your effective learning rate by `K×`.

---

## 6. 60-Second Cheat Sheet

- **The 16-byte memory wall:** Mixed-precision AdamW costs `2 B` weights + `2 B` grads + `12 B` FP32 optimizer state (`master, m, v`) = `16 B/param` (`1.12 TB` for 70B) *before* activations (`c · L · B · T · d`).
- **Shard only as deep as needed:** **ZeRO-1** (`4 + 12/N_d`) and **ZeRO-2** (`2 + 14/N_d`) match DDP's `2·Ψ` comm volume for free. Use **ZeRO-3 / FSDP2** (`16/N_d`, `3·Ψ` comm hidden via async prefetch) when weights exceed one GPU, and wrap multi-node fleets in **HSDP** so All-Gathers stay inside NVLink.
- **FSDP2 is the 2026 PyTorch default:** Per-parameter `DTensor` dim-0 sharding (`fully_shard`) eliminates FSDP1's `FlatParameter` copies and composes cleanly with `torch.compile`, FP8/FP4, LoRA, and multi-dimensional `DeviceMesh`.
- **Prefer SAC over full checkpointing:** Selective Activation Checkpointing saves expensive GEMMs and recomputes cheap pointwise ops (RMSNorm, softmax, dropout, SwiGLU)—getting `~70%` of the VRAM savings for `~5–10%` extra FLOPs.
- **Design for failure at 10K+ GPUs:** Defend **>90% Goodput** with 1–2s async GPU→CPU DCP snapshots, full-state (weights + `m, v` + cursor) recovery, peer-RAM elastic resharding (TorchFT / ByteCheckpoint), and automated straggler/SDC eviction.
- **Where we go next:** This closes **Track 03 (Pretraining & Fine-Tuning)**. Next in **Track 04 (Chapter 18)**, these pretrained and SFT checkpoints enter **RLHF, Reward Modeling & PPO**—where juggling policy, reference, reward, and critic models pushes FSDP2 and async orchestration even harder. And when data-parallel sharding alone hits single-layer compute or million-token context ceilings, **Track 05 (Chapter 25)** unlocks full **5D Parallelism (DP, TP, PP, CP, Wide-EP)**.

---

**Previous:** [16. SFT, On-Policy Distillation & PEFT (LoRA / QLoRA)](16-sft-distillation-and-peft-lora.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [18. RLHF, Reward Modeling & PPO](../04-alignment-and-reasoning/18-rlhf-reward-models-and-ppo.md)
