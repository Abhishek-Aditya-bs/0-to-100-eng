[← LLM Engineering Index](../README.md) · Chapter 27 of 44 · Track: Inference & Serving

# 27. KV Cache, Prefill vs. Decode & PagedAttention

> **Autoregressive serving splits every request into two opposite hardware regimes—compute-bound prefill and memory-bandwidth-bound decode—making KV-cache VRAM, not FLOPs, the true bottleneck on throughput and unit cost.**

---

## 1. The Engineering Problem

Chapter 26 showed why frontier labs violate Chinchilla and over-train smaller weights: inference OpEx dominates lifecycle spend. Yet shrinking weights alone will not rescue your `USD/1M` token bill if your serving stack uses 15% of the silicon you already rent.

Deploy a 70B model across four H100 GPUs and serve one user at a time. Prompt processing lights up Tensor Cores at thousands of TFLOPS, then token generation drops compute utilization **below 1%**—streaming 140 GB of weights out of HBM just to emit a single word.

Try to recover utilization by batching 64 concurrent users and you immediately slam into two systems walls:
- **The Scheduling Wall:** Variable output lengths (`8` tokens for a classifier vs. `2,000` tokens for a refactor) turn static batches into barrier-locked pipelines where **50–80% of GPU slots** burn cycles waiting for the slowest `EOS`.
- **The Memory Wall:** Caching intermediate attention states (`K, V`) eliminates cubic recomputation, but naive contiguous allocation wastes **60–80% of KV VRAM** to fragmentation—choking max batch size `B_max` long before Tensor Cores wake up.

Track 06 dissects the serving engine internals that solve both walls. For fleet-level routing, multi-tenant isolation, and global autoscaling built on top of these primitives, pair this chapter with the companion System Design HLD guide [`91-llm-inference-serving-continuous-batching-kv-cache.md`](../../system-design/09-ai-llm-rag-agentic-systems/91-llm-inference-serving-continuous-batching-kv-cache.md).

---

## 2. The Mental Model in One Picture

Every modern serving optimization traces back to two systems models: **Chapter 23's roofline** (prefill = compute-bound GEMM, decode = HBM-bound memory stream) and **Linux virtual memory** (PagedAttention = `mmap` + fixed pages + Copy-on-Write `fork()` ported to GPU HBM).

```text
  PART A: TWO PHASES ON THE H100 ROOFLINE (BF16 RIDGE ~295 FLOP/B)
  ====================================================================
  Arith Intensity (FLOPs/Byte, log scale)
    Decode B=1   |##       ~1   | <1% compute; HBM-bandwidth bound
    Decode B=64  |#######  ~64  | ~22% compute; weights read ONCE
    Prefill T=4k |##############|########## ~4,400 (Tensor Cores full)
                 <-- MEM BOUND -+---------- COMPUTE BOUND ----------->
                             Ridge (~295)

  PART B: PAGEDATTENTION = LINUX VIRTUAL MEMORY FOR GPU KV CACHE
  ====================================================================
  Logical Block Tables (16 tok/blk)      Physical HBM Block Pool
  Req A (Shared Sys + User A):           +-------+-------+-------+
    Log 0 [0..15]  -> Blk 7 (CoW, rc=2)  | Blk 0 | Blk 1 | Blk 2 |
    Log 1 [16..31] -> Blk 2 (private)    | free  | free  | A[1]  |
    Log 2 [32..47] -> Blk 9 (private)    +-------+-------+-------+
                                         | Blk 4 | Blk 7 | Blk 9 |
  Req B (Shared Sys + User B):           | B[1]  | SHRD  | A[2]  |
    Log 0 [0..15]  -> Blk 7 (CoW, rc=2)  +-------+-------+-------+
    Log 1 [16..31] -> Blk 4 (CoW split)  On-demand alloc; <4% waste
```

Hold both halves together: **decode needs a large batch size `B` to climb the roofline**, and **PagedAttention reclaims fragmented HBM so `B` can actually grow**.

---

## 3. How It Actually Works

### 3.1 Prefill vs. Decode: Roofline Physics & Serving Metrics

An autoregressive Transformer runs two mechanically opposite workloads for every request:

- **Prefill (Prompt Processing):** Evaluates all `T_in` prompt tokens in parallel via `[B, T_in, d] × [d, d]` matrix-matrix multiplies (GEMMs), runs causal FlashAttention over `T_in × T_in`, and writes every layer's `K, V` projections into the KV cache. Because each weight byte fetched from HBM is reused across `T_in` tokens, arithmetic intensity sits in the thousands of FLOPs/byte—far past the H100 BF16 ridge (`~295 FLOPs/byte`, Chapter 23). Prefill is **compute-bound** and governs **TTFT (Time To First Token)**.
- **Decode (Token Generation):** Feeds only the single newest token per sequence as a `[B, 1, d] × [d, d]` matrix-vector multiply (GEMV), appends its `k_t, v_t` to the cache, and attends `q_t` against **all cached keys and values** across every layer. Each step streams the entire weight set plus the entire active KV cache out of HBM. Decode is **memory-bandwidth-bound** and governs **TPOT (Time Per Output Token)** and **ITL (Inter-Token Latency)**.

Keep the decode latency metrics crisp: **TPOT** is the per-request average `(E2E - TTFT) ÷ (T_out - 1)`, whereas **ITL** measures every individual gap `t_i - t_{i-1}` between streamed tokens, exposing tail jitter (`p99 ITL`). Production teams do not maximize raw `tok/s`; they maximize **Goodput**—the highest request or token throughput that simultaneously obeys *both* TTFT and ITL SLAs.

**The decode batching roofline equation:** At batch size `B`, model weights (`N · b` bytes) are read from HBM **once** and reused across `B` sequences, while each sequence reads its own `KV_req` bytes of cache:

```text
  AI_decode(B) = (2 * N * B) / (N * b  +  B * KV_req)

  Short context (B * KV_req << N * b):
    AI_decode ~ 2*B / b  (= B in BF16; = 2*B in FP8) -> linear gain!
  Long context  (B * KV_req >= N * b):
    KV traffic dominates -> AI saturates below hardware ridge!
```

When context is moderate, adding concurrent requests is a near-free lunch: you already paid the HBM bandwidth tax to stream the weights, so extra sequences consume idle Tensor Core cycles.

```text
  70B BF16 ON 4x H100 SXM5 (TP=4, T=4K, 60% MFU / 70% MBU ~9.4 TB/s)
  ====================================================================
  Prefill (B=1, T_in=4,096):
    FLOPs   ~ 617 TFLOPs  | Weights = 140 GB -> AI ~ 4,400 FLOP/B
    TTFT    ~ 617T / 2,374 TFLOPS_eff = ~260 ms   (COMPUTE-BOUND)

  Decode (B=1, 1 step, 1.34 GB KV):
    Traffic = 140 GB weights + 1.34 GB KV = 141.3 GB  (AI ~ 1 FLOP/B)
    ITL     = 141.3 GB / 9.4 TB/s + 3 ms TP AllReduce = ~18 ms
    Output  = ~55 tok/s total (99%+ of Tensor Cores idle!)

  Decode (B=64, 1 step, 85.8 GB KV):
    Traffic = 140 GB weights + 85.8 GB KV = 225.8 GB  (AI ~ 40 FLOP/B)
    ITL     = 225.8 GB / 9.4 TB/s + 3 ms TP AllReduce = ~27 ms
    Output  = 64 / 0.027 s = ~2,370 tok/s  (43x throughput, 1.5x ITL)
```

Notice the asymmetry: scaling `B = 1 → 64` lifts aggregate throughput **43×** while increasing per-user ITL by only `9 ms` (`18 → 27 ms`), staying well inside a `< 50 ms` streaming SLA.

### 3.2 KV Cache Mechanics & Exact Capacity Math

Without a KV cache, generating `T` tokens autoregressively re-runs the full prefix at every step `t = 1..T`. Linear projection work sums to `∑ O(t · d²) = O(T²)` and self-attention sums to `∑ O(t² · d) = O(T³)` total FLOPs.

Because causal attention masks future positions, token `i`'s `K_i` and `V_i` depend *solely* on tokens `1..i`—they are pure functions of the prefix. Memoizing `K, V` in HBM drops step `t` to projecting 1 token (`O(d²)`) and attending its 1 query against `t` cached slots (`O(t · d)`). Total generation FLOPs drop from **`O(T³)` to `O(T²)`** (and linear projections from `O(T²)` to `O(T)`). Queries (`Q`) are consumed once and discarded; only `K` and `V` persist.

```text
  WITHOUT KV CACHE (Re-encode full prefix every step -> O(T^3) FLOPs)
    step 1: project [t1]             -> attend 1x1
    step 2: project [t1, t2]         -> attend 2x2  (t1 recomputed!)
    step 3: project [t1, t2, t3]     -> attend 3x3  (t1, t2 redone!)

  WITH KV CACHE (Memoize K, V in HBM -> O(T^2) FLOPs, O(T) HBM)
    step 1: project [t1] -> append k1,v1 -> attend q1 x [k1]
    step 2: project [t2] -> append k2,v2 -> attend q2 x [k1, k2]
    step 3: project [t3] -> append k3,v3 -> attend q3 x [k1, k2, k3]
```

For standard GQA/MHA models, per-token KV storage multiplies `2` (`K` and `V`) by layers `L`, KV heads `g`, head dimension `d_k`, and element width `b` bytes (`2` for BF16, `1` for FP8). Multi-Head Latent Attention (MLA, Chapter 06) replaces separate `K, V` head tensors with one shared compressed latent (`d_c`) plus a decoupled RoPE key (`d_R`):

```text
  GQA KV Bytes / Token = 2 * L * g * d_k * b
  MLA KV Bytes / Token = L * (d_c + d_R) * b    (no 2x: shared latent)

  Llama 3.3 70B (L=80, g=8, d_k=128):
    BF16 (b=2): 2 * 80 * 8 * 128 * 2 = 327,680 B = 320 KiB/tok
    FP8  (b=1): 2 * 80 * 8 * 128 * 1 = 163,840 B = 160 KiB/tok

  DeepSeek-V3 MLA (L=61, d_c=512, d_R=64 -> 576 floats/layer):
    BF16 (b=2): 61 * 576 * 2 = 70,272 B ~ 68.6 KiB/tok (4.66x less)
    FP8  (b=1): 61 * 576 * 1 = 35,136 B ~ 34.3 KiB/tok
```

| Model & Precision | Per Token | 8K Context | 128K Context |
| :--- | :--- | :--- | :--- |
| **Llama 3.3 70B (BF16)** | `320 KiB` | `2.50 GiB` | `40.0 GiB` |
| **Llama 3.3 70B (FP8)** | `160 KiB` | `1.25 GiB` | `20.0 GiB` |
| **DeepSeek-V3 MLA (BF16)** | `68.6 KiB` | `0.54 GiB` | `8.58 GiB` |
| **DeepSeek-V3 MLA (FP8)** | `34.3 KiB` | `0.27 GiB` | `4.29 GiB` |

Despite carrying `671B` total weights, DeepSeek-V3's MLA cache is **4.66× smaller per token** than Llama 3.3 70B's 8-head GQA cache—a structural advantage that translates straight into higher concurrent batch sizes.

### 3.3 Worked Sizing: How KV Cache Caps `B_max` on 4×H100

Weights are a fixed one-time HBM allocation; KV cache grows linearly with `B × T`. Dividing leftover HBM by per-request KV footprint gives `B_max`, the hard cap on concurrency and GPU utilization.

Size **Llama 3.3 70B** on **4×H100 SXM5 (320 GB total HBM3, TP=4)** at the standard `gpu_memory_utilization = 0.90` (`288 GB` engine budget; `32 GB` reserved for CUDA context and allocator headroom, plus `~16 GB` for activations and CUDA graphs):

```text
  BF16 Weights + BF16 KV (4x H100, 288 GB usable):
    KV Pool  = 288 - 140 (weights) - 16 (act/graphs) = 132 GB
    Capacity = 132 GB / 327,680 B ~ 403K total KV tokens
    At T=8K  (2.68 GB/req) -> B_max ~ 49 reqs  (17% of BF16 ridge!)
    At T=32K (10.7 GB/req) -> B_max ~ 12 reqs  ( 4% of BF16 ridge!)

  FP8 Weights + FP8 KV (same 4x H100, 288 GB usable):
    KV Pool  = 288 - 70 (weights) - 16 (act/graphs)  = 202 GB
    Capacity = 202 GB / 163,840 B ~ 1.23M total KV tokens (3.1x!)
    At T=8K  (1.34 GB/req) -> B_max ~ 150 reqs (3x concurrency!)
    At T=32K (5.37 GB/req) -> B_max ~  37 reqs
```

Look at the compounding effect of FP8: halving weights frees `70 GB` of HBM into the KV pool (`132 → 202 GB`), and halving KV precision doubles tokens per GB—**tripling total KV capacity (`403K → 1.23M` tokens)** on the exact same four GPUs.

### 3.4 Static Batching → Continuous (Iteration-Level) Batching (Orca)

Even with room for `B_max = 64` requests, **static batching** leaves most of the GPU dark. Static batching works like a barrier-locked batch job: group `B` requests, step together until the single longest sequence emits `EOS`, and only then admit the next batch. Because output lengths span two orders of magnitude, early finishers hold their slots and KV tensors idle as padding—wasting **50–80% of GPU cycles**.

**Continuous (Iteration-Level) Batching**, introduced by **Orca (OSDI 2022)**, replaces barrier-locked batches with **work-conserving thread-pool scheduling**. The scheduler runs at *single-token iteration granularity*: the exact step any sequence hits `EOS`, the engine reclaims its slot and KV blocks and injects a waiting request on the very next forward pass.

```text
  STATIC BATCHING (Barrier-locked: pad until slowest EOS)
  Slot 1 [P1][D][D][D][D][D][D][D][D][EOS] | Next batch waits here ->
  Slot 2 [P2][D][D][EOS][pad][pad][pad]    | 50-80% wasted GPU cycles
  Slot 3 [P3][D][EOS][pad][pad][pad][pad]  | (idle KV + pad compute)

  CONTINUOUS / ITERATION-LEVEL BATCHING (Orca: work-conserving pool)
  Slot 1 [P1][D][D][D][D][D][D][D][D][EOS][P5][D][D][D]...
  Slot 2 [P2][D][D][EOS][P4][D][D][D][D][EOS][P6][D][D]...
  Slot 3 [P3][D][EOS][P3b][D][D][D][EOS][P7][D][D][D][D]...
                  ^ Freed slot + KV refilled on the VERY NEXT step
```

Two systems details make iteration-level batching fast in CUDA:
- **Selective Batching (Ragged / Varlen Packing):** Token-wise ops (QKV projections, SwiGLU FFNs, LayerNorm) ignore sequence boundaries completely—they pack all active tokens across requests into a single contiguous `[total_tokens, d]` GEMM with zero padding. Only the attention kernel inspects per-sequence metadata (`cu_seqlens` and Block Tables).
- **The Prefill-Decode Stall:** Admitting an unchunked 16K-token prefill directly into an active decode batch monopolizes Tensor Cores for `>500 ms`, freezing every streaming user's ITL. Production engines solve this with **chunked prefill** (Chapter 28) and **Prefill/Decode disaggregation** (Chapter 29).

### 3.5 PagedAttention (vLLM): OS Virtual Memory for GPU HBM

Continuous batching shifts the bottleneck directly to **KV memory management**. Early engines pre-allocated one contiguous HBM tensor sized to `max_model_len` per sequence because output length is unknown at admission. That naive allocator wasted **60–80% of KV VRAM** across three classic fragmentation buckets:
- **Internal fragmentation:** Reserve `4,096` token slots, terminate at token `220`, waste `3,876` slots until completion.
- **Reservation waste:** Future slots sit locked exclusively by active requests even before those tokens are generated.
- **External fragmentation:** Variable-length frees shatter free HBM into non-contiguous holes too small for new requests.

**PagedAttention (Kwon et al., SOSP 2023 / vLLM)** eliminates this waste by porting **Linux virtual memory (`mmap` + fixed 4 KB pages + Copy-on-Write `fork()`)** directly to GPU HBM for KV tensors:

- **Fixed-size physical KV blocks (pages):** At engine startup, all leftover HBM is carved into a flat pool of uniform physical blocks holding `B_blk` tokens of `K, V` (typically `16` or `32` tokens per block).
- **Logical-to-physical Block Table:** Each sequence owns a tiny integer array mapping logical block index `pos ÷ B_blk` to an arbitrary physical block ID, with intra-block offset `pos % B_blk`—mechanically identical to an x86 page table lookup. Blocks allocate strictly on demand as tokens append.
- **Why fragmentation drops below 4%:** Every full block is 100% utilized; waste exists *only* in each sequence's final partially filled block, averaging `(B_blk - 1) ÷ 2` tokens (`7.5` tokens at `B_blk = 16`). Across `200`–`4,000`-token sequences, waste drops from `60–80%` down to **`0.2%–3.7%`**, immediately unlocking **2–4× higher serving throughput**.
- **Paged attention CUDA kernels:** Instead of copying scattered blocks into a contiguous buffer, the attention kernel walks each sequence's Block Table directly inside SRAM tiles, streaming physical KV pages on the fly.
- **Block-size trade-off (`16` vs. `32` vs. `64`):** Smaller blocks (`16`) minimize trailing waste (`~7.5` tokens avg/seq) and allow finer prefix-cache hits; larger blocks (`32`/`64`) shrink Block Table lookups and align cleanly with Hopper/Blackwell FlashAttention tile widths.
- **Copy-on-Write (CoW) sharing:** Every physical block tracks a reference count (`rc`). Shared system prompts, parallel sampling (`n > 1`), and beam search map multiple logical tables to the same physical blocks (`rc > 1`). Only when a branch writes a diverging token into a shared block does the engine allocate a new physical block, copy the shared prefix tokens once, decrement `rc`, and write privately—cutting KV memory by `>50%` on parallel sampling workloads.

```text
  COPY-ON-WRITE (CoW) FORK ON PARALLEL SAMPLING (n=2, B_blk=16)
  ====================================================================
  Before divergence (tokens 0..19 identical):
    Sample 0: [Log0 -> Blk7 (rc=2)] [Log1 -> Blk3 (rc=2, 4/16 full)]
    Sample 1: [Log0 -> Blk7 (rc=2)] [Log1 -> Blk3 (rc=2, 4/16 full)]

  At token 20, Sample 1 diverges -> write triggers CoW on Blk3:
    1. Alloc Blk8, copy 4 prefix tokens from Blk3 -> Blk8, dec rc(3)=1
    2. Sample 0 appends tok 20a -> Blk3 (private, rc=1)
    3. Sample 1 appends tok 20b -> Blk8 (private, rc=1)
    4. Blk7 stays shared read-only (rc=2) forever!
```

- **Preemption (Recompute vs. Swap):** Even with `<4%` waste, concurrent decodes can still grow until 100% of physical blocks are consumed. The scheduler then evicts the most recently admitted request (LIFO) via either **Swap** (copying its physical KV blocks over PCIe to host CPU RAM) or **Recompute** (freeing its blocks immediately and re-queueing `prompt + generated_so_far` as a fresh prefill once blocks free up).

---

## 4. What Ships in Production (2025–2026)

By 2025–2026, static batching and contiguous KV caches are obsolete. Every production engine pairs iteration-level scheduling with paged KV pools and native FP8 KV quantization—differing mainly in page geometry, compilation strategy, and preemption defaults:

| Engine (2025–2026) | KV Page / Block Size | FP8 KV Cache | Preemption / Memory Default |
| :--- | :--- | :--- | :--- |
| **vLLM v1** | `16` or `32` tokens | `kv_cache_dtype="fp8"` | `RECOMPUTE` default; `0.90` util |
| **SGLang** | `16` / `32` / `64` (Radix) | Native `fp8_e4m3`/`e5m2` | Tree LRU eviction + recompute |
| **TensorRT-LLM** | `32` / `64` / `128` (AOT) | Native FP8 (Hopper/BW) | Paged KV + compiled CUDA graphs |

Three concrete production patterns govern 2025–2026 serving fleets:

- **Goodput Pareto tuning replaces raw `tok/s`:** Operators sweep concurrency (`--max-num-seqs`, `--max-num-batched-tokens`) against an explicit TTFT + ITL SLA frontier rather than chasing peak offline throughput.

```text
  THE GOODPUT PARETO KNEE (INTERACTIVE CHAT vs. OFFLINE BATCH)
  ====================================================================
  p99 ITL (ms)
     80 |                                         * Offline batch
        |                                       /   (max tok/s)
     40 | - - - - - - - - - - - - - - - - - * - - - Interactive SLA
        |                       Pareto knee/  (Goodput = 0 past here!)
     20 | *--------*---------*-----------*
        +------------------------------------------------------------>
         B=1      B=16      B=64       B=128      B=256   (Throughput)
```

- **vLLM v1 made `RECOMPUTE` the default preemption path:** While vLLM v0 exposed CPU swapping, vLLM v1's unified scheduler defaults cleanly to recomputation (dropping swap overhead for standard requests). Fast Tensor Core recompute with chunked prefill consistently beats PCIe transfer stalls and eliminates host-memory fragmentation.
- **FP8 KV cache (`e4m3` / `e5m2`) is standard on Hopper and Blackwell:** With per-tensor or per-head calibrated scaling factors, FP8 KV halves memory footprint and HBM decode traffic at `<0.1–0.3%` quality delta—immediately turning memory-starved deployments into 2×–3× higher-Goodput replicas.

### Production Configuration Cheat Table (vLLM v1 / SGLang)

| Engine Knob | Typical Default | What It Controls | Watch Out For |
| :--- | :--- | :--- | :--- |
| **`gpu_memory_utilization`** | `0.90` (`90%`) | HBM cap for weights + KV | `>0.95` risks CUDA OOM |
| **`kv_cache_dtype`** | `auto` → `fp8` | KV tensor precision | Calibrate scales on 70B+ |
| **`block_size`** | `16` or `32` | Tokens per KV page | Larger = coarser sharing |
| **`max_num_seqs`** | `128–256` | Max concurrent decodes | Too high → thrashing |
| **`max_model_len`** | Model native | Max `T_in + T_out` cap | Clamp to real p99.9 len |

Once a single replica's paged KV pool and continuous batcher are tuned to the Pareto knee, the next bottleneck moves *above* the single-request lifecycle: reusing KV blocks across requests (RadixAttention / Automatic Prefix Caching) and eliminating prefill-decode interference (Chunked Prefill)—the focus of Chapter 28—followed by multi-node fleet routing and cache-aware autoscaling in Chapter 29 and the companion HLD guide [`91-llm-inference-serving-continuous-batching-kv-cache.md`](../../system-design/09-ai-llm-rag-agentic-systems/91-llm-inference-serving-continuous-batching-kv-cache.md).

---

## 5. Trade-Offs & Production Gotchas

### Prefill vs. Decode Engineering Matrix

| Dimension | Prefill (Prompt) | Decode (Generation) | Primary Optimization |
| :--- | :--- | :--- | :--- |
| **Kernel Shape** | `[B, T_in, d] × [d, d]` GEMM | `[B, 1, d] × [d, d]` GEMV | Chunking / Batching |
| **Bottleneck** | Tensor Core FLOPs | HBM Bandwidth + Capacity | FP8 / PagedAttention |
| **User Metric** | TTFT (`ms` to 1st tok) | ITL / TPOT (`ms/tok`) | P/D Disaggregation |
| **Scaling Lever** | Prefix Cache + FLOPS | Higher `B_max` + SpecDec | MLA/GQA + CoW Blocks |

### Five Production Gotchas That Page On-Call Engineers

- **Leaving `max_model_len` uncapped starves your KV pool:** Shipping a model's native `131,072` context limit when 99% of traffic fits in `8,192` tokens forces the engine to reserve oversized activation buffers, worst-case CUDA graph captures, and scheduler headroom—shrinking physical KV blocks and lowering `B_max`. Always clamp `--max-model-len` to your real p99.9 workload bound.
- **Preemption thrashing under reasoning-model 20K-token bursts:** Reasoning models (o3, DeepSeek-R1, Qwen3 thinking) routinely expand a 200-token prompt into `15K–30K` hidden chain-of-thought tokens. Admitting too many concurrent requests triggers 100% KV exhaustion and cascading LIFO recompute loops—the GPU equivalent of OS swap thrashing. Cap `max_num_seqs` conservatively and isolate reasoning tiers on dedicated replicas.
- **Batching past the latency-throughput Pareto knee:** Extra decode sequences are cheap only while `2·B ÷ b` sits below the hardware ridge and KV reads stay modest. Push `B` past the knee on long contexts (`32K+`) and KV-cache HBM reads blow past weight reads, pushing p99 ITL past SLA—aggregate `tok/s` still rises while **Goodput drops straight to zero**.
- **Assuming CPU-swap beats recompute during OOM pressure:** Swapping `2.5 GiB` of KV blocks over PCIe Gen5 (`~50–64 GB/s` effective) stalls for `~40–50 ms` each way while contending on pinned host RAM. Recomputing an `8K` prompt on Hopper/Blackwell Tensor Cores runs compute-bound in parallel with zero host bookkeeping; reserve CPU/NVMe KV offloading for explicit cross-request prefix caching (Chapters 28–29), not emergency decode preemption.
- **Over-sharding TP past the KV-head count `g`:** Tensor Parallelism shards KV heads cleanly only while `TP ≤ g`. Llama 3.3 70B (`g = 8`) shards cleanly up to `TP=8` (`1` KV head/GPU); forcing `TP=16` replicates KV heads across ranks, doubling aggregate KV HBM usage with zero capacity gain. (Similarly, DeepSeek-V3's MLA has a single shared `576`-dim latent that TP cannot split, which is why production deployments pair Data-Parallel attention with Wide-EP experts from Chapter 25.)

---

## 6. 60-Second Cheat Sheet

- **Two opposite workloads:** Prefill is parallel GEMM (**compute-bound**, governs **TTFT**); decode is serial GEMV streaming all weights + KV (**HBM-bandwidth-bound**, governs **ITL/TPOT**).
- **KV cache = causal memoization:** Caching `K, V` cuts autoregressive generation from `O(T³)` to `O(T²)` total FLOPs (`O(T²) → O(T)` projections), trading FLOPs for linear `O(B · T)` HBM growth.
- **Exact per-token KV math (BF16 / FP8):** Llama 3.3 70B GQA = **`320 KiB` / `160 KiB`**; DeepSeek-V3 MLA (`61 × 576`) = **`68.6 KiB` / `34.3 KiB`** (**4.66× smaller**).
- **Batching climbs the roofline:** Decode AI scales as `(2·N·B) ÷ (N·b + B·KV_req)`. On 4×H100 (70B BF16, 4K ctx), `B=1 → 64` lifts output **43×** (`55 → 2,370 tok/s`) for just `1.5×` ITL (`18 → 27 ms`).
- **KV VRAM bounds `B_max`:** On 4×H100 at 8K ctx, BF16 caps Llama 70B at `B_max ≈ 49`; FP8 weights + FP8 KV triple KV token capacity (`403K → 1.23M`) and push `B_max ≈ 150`.
- **Continuous batching (Orca):** Work-conserving, iteration-level scheduling + ragged varlen packing eliminate the `50–80%` `EOS` padding waste of static batches.
- **PagedAttention (vLLM):** Linux virtual memory for HBM—`16`/`32`-token physical pages + per-sequence Block Tables slash fragmentation from `60–80%` to **`<4%`**, unlock zero-copy **CoW** sharing, and pair with **recompute-over-swap** preemption in vLLM v1.

---

**Previous:** [26. Scaling Laws & Compute Unit Economics](../05-gpu-systems-and-parallelism/26-scaling-laws-and-compute-economics.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [28. Prefix Caching (RadixAttention), Chunked Prefill & Engines](28-prefix-caching-chunked-prefill-and-engines.md)
