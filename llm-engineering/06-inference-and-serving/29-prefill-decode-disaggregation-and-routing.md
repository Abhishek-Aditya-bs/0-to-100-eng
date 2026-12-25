[← LLM Engineering Index](../README.md) · Chapter 29 of 44 · Track: Inference & Serving

# 29. Prefill/Decode Disaggregation (Dynamo, Mooncake) & Routing

> **Prefill/Decode disaggregation is CQRS for GPU clusters: split compute-bound prompt ingestion (heavy batch ETL) from memory-bandwidth-bound token generation (low-latency serving replicas), link them with wire-speed RDMA KV-cache handoff, and front the fleet with a cache-sticky L7 router. Once prompts hit 64K–128K tokens and MoE models scale to Wide-EP, colocating both phases on the same GPUs breaks both your latency SLOs and your unit economics.**

---

## 1. The Engineering Problem

In [Chapter 28](28-prefix-caching-chunked-prefill-and-engines.md), **Prefix Caching** and **Chunked Prefill** pushed single-replica engines (vLLM, SGLang, TensorRT-LLM) close to their theoretical ceiling. Chunked prefill slices long prompts into fixed token budgets so decode steps can piggyback on the same forward pass instead of freezing behind a 32K-token prefill stall.

At frontier fleet scale (`32–1,000+` GPUs serving `64K–128K` RAG prompts, coding agents, and long-thinking reasoning models), **colocated serving still hits three hard structural walls** that chunked prefill cannot remove:

- **Irreconcilable parallelism topologies:** Prefill is compute-bound—it wants **small TP** (`TP=2–4` or modest `EP=32`), high Tensor Core utilization, and low batch size to crush **Time-to-First-Token (TTFT)**. Decode is HBM-bandwidth-bound—it wants **huge batch sizes**, maximum HBM capacity, and **Attention-DP + Wide-EP** (`EP=72–144`) to crush **Inter-Token Latency (ITL)** and cost per million tokens ([Chapter 25](../05-gpu-systems-and-parallelism/25-parallelism-5d-dp-tp-pp-cp-ep.md)). Colocating forces a single static `TP/EP` layout that under-utilizes both phases.
- **Unavoidable TTFT-vs-ITL interference:** Chunked prefill only *trades* interference rather than eliminating it. Shrink the chunk size (`512` tokens) to keep decode ITL smooth and TTFT on a `100K`-token agent prompt explodes; enlarge the chunk (`8,192` tokens) to protect TTFT and every concurrent user on that GPU suffers `50–150 ms` ITL jitter spikes whenever a long prompt arrives.
- **Fleet-wide prefix fragmentation:** Even if every replica runs RadixAttention locally, a stateless Kubernetes Round-Robin or Least-Connections load balancer sprays multi-turn turns across 32 replicas—dropping prefix cache hit rates from `~85%` to `< 5%` and burning `80%+` of cluster FLOPs recomputing identical system prompts and tool schemas.

Backend systems solved this exact contention pattern decades ago with **CQRS and read/write replica separation**: never run heavy analytical ETL scans on the same nodes serving `10 ms` OLTP reads. **Prefill/Decode (P/D) Disaggregation + KV-Aware Routing** is the exact same architectural split for LLM inference.

---

## 2. The Mental Model in One Picture

Split the GPU fleet into two specialized pools plus a cache-aware control plane. Every request flows through four stages: **KV-aware L7 route → Prefill compute → Layer-wise RDMA KV handoff → Independent Decode generation**.

```text
  CLIENT REQUESTS (Prompts + Multi-Turn Agent Contexts)
                         |
                         v
  +--------------------------------------------------------------+
  |  KV-AWARE SMART ROUTER (Dynamo / llm-d / sgl-router / Envoy) |
  |  - Global Radix / Block-Hash Index  +  Live Queue Telemetry  |
  |  - Score(r) = alpha * cache_hit_savings - beta * queue_wait  |
  +--------------------------------------------------------------+
            |  (1) Route to warmest /              |  (4) Metadata
            |      least-loaded P-node             |      bootstrap
            v                                      v
  +---------------------------+      +---------------------------+
  |   PREFILL POOL (P-Nodes)  |      |   DECODE POOL (D-Nodes)   |
  |  Compute-bound / Low TTFT |      |  HBM-BW-bound / Low ITL   |
  |  Small TP / Modest EP=32  |      |  Huge Batch / Wide-EP=144 |
  |  (e.g., H100/B200 nodes)  |      |  (e.g., H200 / GB200 NVL) |
  +---------------------------+      +---------------------------+
            |      ^                               ^      |
  (2) Layer |      | (2b) Cache hit        (3) Zero-copy  | (5) Stream
      L KV  |      |      rehydrate            RDMA write |     tokens
      pages |      |                               |      v
            v      |                               |   [CLIENT]
  +--------------------------------------------------------------+
  |   HIGH-SPEED KV FABRIC: NIXL / Mooncake Transfer Engine      |
  |   GPUDirect RDMA over 400-800G IB / RoCE  or  NVLink 5       |
  +--------------------------------------------------------------+
                       ^                       |
                       |  Offload / Rehydrate  v
  +--------------------------------------------------------------+
  |   DISTRIBUTED KV CACHE STORE (Mooncake Store / LMCache)      |
  |   Tiered Cluster Pool: Host CPU DRAM  <-->  Local NVMe SSD   |
  +--------------------------------------------------------------+
```

The critical insight is **state ownership**: the Prefill Pool produces KV pages once and immediately frees its HBM slot after RDMA transfer; the Decode Pool never computes a single prompt matrix multiply and runs tight, jitter-free autoregressive batches at `90%+` HBM saturation.

---

## 3. How It Actually Works

### 3.1 Asymmetric Parallelism & Dynamic `P:D` Sizing

Once Prefill and Decode live in separate pools, you tune **hardware SKU, parallelism strategy, and replica count** independently for each phase:

| Dimension | Prefill Pool (P-Nodes) | Decode Pool (D-Nodes) |
| :--- | :--- | :--- |
| **Primary Bottleneck** | Tensor Core FLOPs (TTFT) | HBM Bandwidth & VRAM (ITL) |
| **Optimal Parallelism** | Small `TP` (`2–4`) or `DP+EP32` | `Attention-DP` + Wide-EP (`72–144`) |
| **Batch & Concurrency** | Small batch (`1–8` prompts) | Huge batch (`64–512+` sequences) |
| **Hardware Affinity** | High-FLOP compute nodes | High-VRAM / NVL72 / H200 nodes |

Heterogeneous clusters push this further: teams routinely run compute-dense **H100 / B200** nodes in the Prefill Pool and memory-rich **H200** (`141 GB` HBM3e, `4.8 TB/s`) or **GB200 NVL72** racks (`EP=36–72` inside a single NVLink domain) in the Decode Pool.

Why does asymmetric parallelism unlock so much throughput on MoE models? During **Prefill**, a single `16K`-token prompt already sends hundreds of tokens to every expert, so small `EP` (`EP=32`) saturates Tensor Cores while avoiding wide cross-node All-to-All hops. During **Decode**, each sequence contributes just `1` token per step—so spreading experts across `EP=144` shrinks active weights per GPU (`2` routed experts instead of `9`), freeing tens of gigabytes of HBM for `5×` larger decode batches and cutting per-step HBM weight reads dramatically.

How many P-nodes do you need per D-node? Match the **`P:D` pool ratio** to your workload's **input-to-output token ratio** and per-node throughput:

```text
  P:D POOL RATIO SIZING RULE
  ==================================================================
  Target ratio:  N_P / N_D  ~=  (T_in / R_prefill) / (T_out / R_dec)

  Workload Profile              Avg In : Out   Typical P:D Ratio
  ------------------------------------------------------------------
  Heavy RAG / Codebase QA       32K : 500      3P : 1D  or  4P : 1D
  Standard Enterprise Chat       4K : 500      1P : 1D  or  2P : 1D
  Long-Thinking Reasoning       2K : 16K       1P : 3D  or  1P : 5D
```

Because reasoning models (DeepSeek-R1, o-series) generate `8K–32K` thinking tokens from tiny prompts, a single Prefill replica easily feeds `3–5` Decode replicas. Conversely, document-heavy RAG or agentic repo-indexing flips the cluster to `3P:1D`.

### 3.2 Concrete KV-Transfer Latency Math: GQA vs. MLA & FP8

The #1 skepticism senior engineers have about P/D disaggregation is obvious: *"Won't shipping gigabytes of KV cache across the network destroy TTFT?"*

Run the exact wire math for a **10,000-token (`10K`) prompt** on two interconnects: **400 Gbps InfiniBand/RoCE** (`50 GB/s` line rate per NIC) vs. **Blackwell NVLink 5** (`1.8 TB/s` aggregate bi-directional; `900 GB/s` uni-directional per GPU):

```text
  10K-TOKEN KV CACHE TRANSFER MATH (PER REQUEST)
  ==================================================================
  1) Llama 3 70B (GQA: 80 layers, 8 kv_heads, head_dim=128)
     BF16 (2 B): 80 * 2(K,V) * 8 * 128 * 2 B = 327.7 KB / tok
       10K tokens -> ~3.28 GB  (~3.2 GB)
       - 400G IB (50 GB/s):      3.2 GB / 50     ~=  64 ms
       - NVLink 5 (1.8 TB/s):    3.2 GB / 1,800  ~=   1.8 ms
         (uni-dir 900 GB/s:                          ~3.6 ms)
     FP8  (1 B): 10K tokens -> ~1.64 GB
       - 400G IB (50 GB/s):                      ~=  32 ms
       - NVLink 5 (1.8 TB/s):                    ~=   0.9 ms

  2) DeepSeek-V3 671B (MLA: 61 layers, 512 latent + 64 RoPE = 576)
     BF16 (2 B): 61 * 576 * 2 B              =  70.3 KB / tok
       10K tokens -> ~0.70 GB  (~0.68 GiB)
       - 400G IB (50 GB/s):      0.70 GB / 50    ~=  14 ms
       - NVLink 5 (1.8 TB/s):    0.70 GB / 1,800 ~=   0.4 ms
         (uni-dir 900 GB/s:                          ~0.8 ms)
     FP8  (1 B): 10K tokens -> ~0.35 GB  (35.1 KB / tok)
       - 400G IB (50 GB/s):                      ~=   7 ms
       - NVLink 5 (1.8 TB/s):                    ~=   0.2 ms
```

Look at that `4.7×` cliff between Llama 3 70B GQA (`~3.2 GB`) and DeepSeek-V3 MLA (`~0.70 GB`)—even though DeepSeek-V3 has **nearly 10× more total parameters** (`671B` vs. `70B`)!

| Model & KV Format | 10K KV Size | 400G IB | NVLink 5 |
| :--- | :---: | :---: | :---: |
| **Llama 3 70B (GQA, BF16)** | `~3.28 GB` | `~64 ms` | `~1.8 ms` |
| **Llama 3 70B (GQA, FP8)** | `~1.64 GB` | `~32 ms` | `~0.9 ms` |
| **DeepSeek-V3 (MLA, BF16)** | `~0.70 GB` | `~14 ms` | `~0.4 ms` |
| **DeepSeek-V3 (MLA, FP8)** | `~0.35 GB` | `~7 ms` | `~0.2 ms` |

When you combine **Multi-Head Latent Attention (MLA)** ([Chapter 06](../02-modern-architectures/06-attention-variants-mha-gqa-mla.md)) with **FP8 KV quantization**, shipping a full 10K-token prompt across nodes over commodity 400G InfiniBand takes just **`~7 ms`**—less than half of a single decode step!

### 3.3 Layer-Wise Pipelined Transfer (Hiding the Remaining Milliseconds)

You do not even have to pay those `7–64 ms` sequentially. Modern P/D engines (**NVIDIA NIXL**, **Mooncake Transfer Engine**) use **layer-wise pipelined GPUDirect RDMA** so network transfers disappear behind prefill compute:

1. **Zero-copy pre-allocation:** Before prefill starts, the control plane exchanges lightweight metadata (layout, `TP` rank mapping, `page_size`) so the target D-node reserves physical PagedAttention block addresses in its HBM and returns remote RDMA memory handles.
2. **Async per-layer push/pull:** The instant Prefill finishes Layer `0`, the GPU launches Layer `1` on the compute stream while the NIC's DMA engine asynchronously RDMA-writes Layer `0`'s KV pages (`~11.5 MB` for 10K DeepSeek-V3 BF16, `~5.8 MB` FP8) directly from P-node VRAM into D-node VRAM—zero CPU copies, zero SM stalls.
3. **Single-layer exposed tail:** Because computing one 10K-token layer (`~1.5–4 ms`) takes longer than RDMA-writing `5.8–11.5 MB` over 400G IB (`~0.12–0.23 ms`), layers `0` through `L − 2` arrive **before prefill finishes**. Only the final layer (`L − 1`) sits on the TTFT critical path!

```text
  LAYER-WISE PIPELINED KV TRANSFER (OVERLAPPING COMPUTE & RDMA)
  ==================================================================
  GPU Compute  [ L0 ] [ L1 ] [ L2 ] ... [L60] |--> Free P-node slot
                  \      \      \          \
  RDMA NIC         [KV0]  [KV1]  [KV2] ...  [KV60]
                                            |<-->| Only 1 layer
  D-Node HBM   [--- Pre-allocated blocks ---+----] exposed (~0.3ms!)
                                                   |-> Token #1!
```

That is why **MLA + FP8 KV + layer-wise RDMA pipelining** turns P/D disaggregation from a theoretical paper into a **sub-millisecond-overhead production default**.

Two practical mechanics make asymmetric P-to-D handoff work cleanly when Prefill and Decode use **different parallelism layouts** (for example, `TP=4` on P-nodes feeding `TP=8` or `Attention-DP` on D-nodes):

- **Push vs. Pull negotiation:** Engines either **push** KV blocks from Prefill to pre-allocated Decode slots (SGLang's bootstrap-coordinated NIXL/Mooncake path) or let Decode **pull** completed blocks on demand (vLLM's peer-to-peer connector). Push minimizes TTFT tail latency via layer-wise streaming; pull simplifies decode backpressure when D-nodes are near HBM capacity.
- **Scatter-gather layout mapping:** When P-nodes and D-nodes shard KV heads differently, NIXL / Mooncake Transfer Engine uses the negotiated `(tp_rank, page_size, kv_dtype)` descriptors to issue vectored RDMA scatter-gather writes—re-sharding KV heads directly on the wire without an extra GPU repack kernel. Notice MLA gets another free win here: because its compressed latent vector (`512 + 64` dims) is **head-agnostic**, every Attention-DP rank uses the exact same contiguous KV layout!

### 3.4 KV-Aware Routing & Global Prefix Scheduling

Disaggregating GPUs only solves half the distributed systems problem. Without an intelligent L7 control plane sitting in front of your P-nodes (and colocated replicas), multi-turn chat and agentic loops hammer cold caches.

Consider a `32`-replica cluster serving coding agents that share a `20K`-token system prompt + tool definitions + repository tree:

- **Stateless Round-Robin / Least-Connections:** Each turn lands on a random replica (`1 / 32 ≈ 3.1%` hit chance). The cluster recomputes those `20K` tokens `32` times—destroying TTFT and burning massive FLOPs.
- **KV-Aware / Prefix-Aware Routing:** The router maintains a fleet-wide index mapping token block hashes (e.g., `64–128` token prefix blocks) to the exact workers holding them, combined with live per-worker queue telemetry.

Two indexing strategies ship in production, often paired with a shared distributed KV tier:

| Strategy | State Source | Pros & Caveats |
| :--- | :--- | :--- |
| **Approx. Prefix** (`sgl-router`) | Router history Radix Tree | Zero worker RPCs; minor LRU eviction drift |
| **Precise KV-Aware** (Dynamo / `llm-d`) | Live ZMQ/NATS block events | Exact VRAM view; tracks evictions in real time |
| **Pooled KV Store** (Mooncake / LMCache) | Cluster DRAM + SSD index | Decouples cache hits from a single GPU replica |

Notice the operational trade-off: **approximate routing** adds near-zero control-plane overhead and works out of the box with unmodified workers, while **precise event-driven routing** eliminates wasted cache-miss hops under high HBM churn. Adding a **pooled DRAM/SSD KV store** relaxes routing stickiness further—any idle P-node can RDMA-rehydrate a warm prefix from cluster RAM faster than recomputing `32K` tokens from scratch.

Regardless of indexing mode, the router must never do pure sticky routing—otherwise one viral prompt melts a single worker. Production routers run **two-stage disaggregated selection** (picking a P-node for prefix overlap + prefill queue, and a D-node for HBM headroom + batch balance) using a **bounded-load prefix affinity** cost function:

```text
  KV-AWARE ROUTING SCORE (BOUNDED-LOAD PREFIX AFFINITY)
  ==================================================================
  score(r) = alpha * cache_hit_savings(r) - beta * queue_wait(r)

  Example: 16K-token prompt arrives; Replica A has 12K cached tokens
  ------------------------------------------------------------------
  Replica A (warm):  12K hit saves ~180 ms, but queue = 420 ms wait
                     -> net effective TTFT = 420 + 60 = 480 ms
  Replica B (cold):   0K hit saves    0 ms, but queue =  10 ms wait
                     -> net effective TTFT =  10 + 240 = 250 ms
  Decision: Route to B! (Spills hot prefix cleanly; builds 2nd copy)
```

Notice the self-healing emergent property: as soon as Replica A gets hot, overflow traffic automatically spills to Replica B, warming a **second replica** for that popular prefix without manual sharding rules.

### 3.5 Goodput, Early Rejection & Dynamic Role Rebalancing

In disaggregated fleets, raw cluster throughput (tokens/sec) is a vanity metric. Production SRE teams optimize **Goodput**: the fraction of requests meeting *both* the **TTFT SLO** (e.g., `≤ 500 ms`) and the **ITL SLO** (e.g., `≤ 35 ms`).

Two control-plane loops keep Goodput high under bursty agent traffic:

- **Prediction-based early rejection (Mooncake pattern):** When a sudden traffic spike swamps the Prefill Pool, queueing every request creates a cascading death spiral—each queued prompt consumes full prefill FLOPs only to finish *after* the client's timeout or TTFT SLO has already expired. Instead, the global scheduler estimates `predicted_ttft = queue_wait + uncached_tokens / prefill_rate` on arrival and returns `429` immediately (or sheds low-priority batch tiers) before burning a single Tensor Core cycle.
- **Warm role rebalancing (Dynamo / `llm-d` pattern):** Because cold-loading a 671B MoE checkpoint across nodes takes minutes, modern orchestrators keep model weights pre-loaded across a unified `InferencePool` and switch live worker roles (`P ↔ D`) dynamically—draining active decode sequences or finishing in-flight prefills in seconds as the fleet's input-to-output token ratio shifts throughout the day.

---

## 4. What Ships in Production (2025–2026)

Four flagship architectures define disaggregated serving and KV-aware routing in 2025–2026:

| Stack | KV Transport | Routing Plane | Standout Capability |
| :--- | :--- | :--- | :--- |
| **Mooncake** | Transfer Engine | Conductor | Cluster DRAM/SSD KV pool + early rejection |
| **NVIDIA Dynamo** | NIXL (RDMA/NVL) | Smart Router | Engine-agnostic P/D + SLA autoscaling |
| **DeepSeek-V3/R1** | RDMA + DeepEP | EPLB + DP/EP | `EP32` P + `EP144` D, 2-microbatch overlap |
| **`llm-d` (K8s)** | NIXL / LMCache | Envoy EPP | CNCF K8s `DisaggregatedSet`, vLLM + SGLang |

### 4.1 Mooncake (Moonshot AI / Kimi)
Winner of the **USENIX FAST 2025 Best Paper Award**, **Mooncake** powers Moonshot AI's Kimi service across thousands of GPUs. Its core thesis is **"trading underutilized storage for less computation"**:

- **KVCache-centric pooled memory (`Mooncake Store`):** Harvests idle CPU DRAM, local NVMe SSDs, and NICs across GPU servers into a single cluster-wide tiered KV cache pool.
- **Mooncake Transfer Engine:** Open-source, zero-copy C++ transport layer supporting GPUDirect RDMA, InfiniBand, RoCE, and TCP—now widely integrated as a KV-transfer backend across **vLLM**, **SGLang**, **LMCache**, and **LMDeploy**.
- **Global Conductor & Early Rejection:** A centralized **Conductor** balances prefix cache locality against prefill/decode queue pressure. Under extreme overload bursts, it uses **prediction-based early rejection** to shed requests guaranteed to breach TTFT SLOs *before* wasting prefill compute on them.

### 4.2 NVIDIA Dynamo & NIXL
**NVIDIA Dynamo** is NVIDIA's open-source distributed inference orchestration framework—engine-agnostic across **vLLM**, **SGLang**, and **TensorRT-LLM**—built specifically for multi-node P/D disaggregation and reasoning models:

- **NIXL (NVIDIA Inference Transfer Library):** Unified, non-blocking data plane that moves KV blocks directly VRAM-to-VRAM over NVLink or GPUDirect RDMA (IB/RoCE) and seamlessly tiers cold blocks to host DRAM / NVMe / object storage without stalling active CUDA streams.
- **Dynamo Smart Router (`PrefillRouter`):** Tracks global KV cache placement via live worker events, routes requests to maximize prefix reuse, and coordinates P-to-D metadata handoffs.
- **Dynamic P/D SLA Planner:** Monitors live TTFT and ITL histograms and dynamically shifts worker roles or scales Prefill vs. Decode pools as traffic shifts between input-heavy and output-heavy workloads.

### 4.3 DeepSeek-V3 / R1 Production Wide-EP Fleet
During DeepSeek's Open Source Week, DeepSeek disclosed its production disaggregated serving architecture for the 671B MoE **DeepSeek-V3/R1** fleet—the cleanest blueprint of asymmetric parallelism in the wild:

- **Prefill Deployment Unit (`4 nodes / 32 GPUs`, `DP32 + EP32`):** Each GPU holds `9` routed experts + `1` shared expert (plus `32` dynamically replicated redundant experts across the unit to smooth hot-expert skew). Modest `EP32` keeps tokens-per-expert high enough to saturate FP8 Tensor Cores.
- **Decode Deployment Unit (`18 nodes / 144 GPUs`, `DP144 + EP144`):** Scales aggressively to Wide-EP (`2` routed experts + `1` shared expert per GPU, with `32` redundant experts; ultra-low-latency clusters push up to `EP320`). Shrinking weights per GPU frees HBM for massive decode batches and slashes HBM read time per step.
- **Two-Microbatch Overlap & DeepEP:** Splits each batch into two alternating microbatches (and a fine-grained **5-stage pipeline** in decode) so cross-node **DeepEP** All-to-All expert dispatch/combine hides completely behind local MLA attention and shared-expert GEMMs, backed by **EPLB** (Expert Parallel Load Balancing).

```text
  DEEPSEEK-V3/R1 DISAGGREGATED TOPOLOGY & 2-MICROBATCH OVERLAP
  ==================================================================
  PREFILL UNIT (4 Nodes = 32 GPUs)     DECODE UNIT (18 Nodes = 144)
  DP32 + EP32 (9 routed + 1 shared) -> DP144 + EP144 (2 routed + 1)
  High compute density / low TTFT      Massive HBM batch / low ITL

  Inside Decode Step (hiding cross-node DeepEP All-to-All):
  uBatch A: [MLA Attn]--[Dispatch A2A]--[MoE GEMM]--[Combine A2A]
  uBatch B:             [MLA Attn]------[Dispatch]--[MoE GEMM]---
                        |<-- Network hidden behind GPU math -->|
```

### 4.4 `llm-d` (Kubernetes-Native) & Ecosystem Routers
For teams running on Kubernetes rather than bespoke Slurm/bare-metal clusters, **`llm-d`** (CNCF Sandbox, backed by Red Hat, Google Cloud, IBM Research, CoreWeave, and NVIDIA) standardizes disaggregated serving on cloud-native primitives:

- **Disaggregated orchestration:** Uses `DisaggregatedSet` (over Kubernetes *LeaderWorkerSet*) to manage independent `prefill` and `decode` pods joined via **NIXL** over RDMA/RoCE, supporting both **vLLM** (peer-to-peer pull + `OffloadingConnector`) and **SGLang** (`HiCache` + bootstrap NIXL push) as first-class backends.
- **Gateway API Inference Extension & Envoy AI Gateway:** Extends **Envoy Proxy** via an Endpoint Picker (EPP) that combines global prefix-cache indexing, live Prometheus queue metrics, multi-tenant token-rate QoS, and schema normalization at line rate.
- **Standalone high-speed routers:** **SGLang Router (`sgl-router`)** delivers pure-Rust approximate Radix-Tree routing for multi-node SGLang fleets (popular in RL rollout clusters), while **vLLM Production Stack** pairs vLLM with LMCache and load-aware prefix routing.

---

## 5. Trade-Offs & Production Gotchas

Disaggregation is a force multiplier at scale—and an unnecessary complexity tax below it. Compare the two paradigms honestly before re-architecting:

| Dimension | Colocated + Chunked Prefill | P/D Disaggregation + KV Router |
| :--- | :--- | :--- |
| **Best Cluster Scale** | `1–4` nodes, short/medium prompts | `8–1,000+` GPUs, `16K–128K+` / MoE |
| **TTFT vs. ITL Isolation** | Coupled (jitter on long bursts) | Fully decoupled SLOs |
| **Parallelism Tuning** | Single compromise `TP/EP` | Asymmetric (`EP32` P vs. `EP144` D) |
| **Fabric Requirement** | Standard node Ethernet OK | Needs RDMA (IB/RoCE) or NVLink |

Five production gotchas bite teams rolling out P/D disaggregation for the first time:

1. **Premature disaggregation on slow networks:** If you serve a 70B dense model on 2 nodes with `2K`-token prompts over `25 GbE` TCP (no RDMA), shipping `~650 MB` of KV cache over TCP adds `250+ ms` of serialization and jitter—strictly *worse* than colocated chunked prefill. Require **RDMA (≥ 200–400 Gbps IB/RoCEv2)** or **in-rack NVLink** before flipping P/D on.
2. **Fabric contention between KV transfers and TP/EP collectives:** Running bulk NIXL/Mooncake KV transfers across the exact same InfiniBand rail and traffic class as latency-sensitive Decode `All-to-All` (Wide-EP) collectives injects `10–30 ms` tail ITL spikes. Isolate KV transfers onto dedicated NIC ports, separate RoCE priority queues (PFC/ECN + DSCP), or dedicated storage/east-west rails.
3. **Hot-prefix replica meltdown:** Naive prefix-sticky routing pins 100% of a popular agent prompt or shared system context onto one replica until its queue hits seconds of latency while sibling GPUs sit idle. Always tune the queue penalty (`β`) in your router and allow hot prefixes to spill and replicate across `k` replicas automatically.
4. **`P:D` ratio whiplash across traffic regimes:** A static `2P:2D` split wastes GPUs whenever traffic shifts—for example, daytime RAG/coding (`3P:1D`) swinging to overnight reasoning/eval batches (`1P:4D`). Because cold-starting a 671B model takes minutes, production fleets keep warm-standby pods or use dynamic role-switching planners (Dynamo / `llm-d`) that reallocate existing loaded weights between P and D roles.
5. **Orphaned KV leases & router index drift:** If a client disconnects mid-handoff after a D-node pre-allocates `2 GB` of HBM for an incoming RDMA transfer, leaked pages slowly OOM the decode pool unless every reservation carries a strict **lease TTL** (`2–5 s`). Likewise, approximate routers drift under heavy LRU eviction—either wire up engine KV eviction events or add periodic lightweight state reconciliation.

---

## 6. 60-Second Cheat Sheet

- **Why colocated serving breaks:** Prefill is compute-bound (wants small `TP`, low batch, high FLOPs); Decode is HBM-bandwidth-bound (wants huge batch, `Attention-DP`, Wide-EP). Chunked prefill softens interference but still forces one static `TP/EP` layout and leaks ITL jitter on `64K–128K` prompts.
- **The CQRS mental model:** Separate Prefill Pools (batch ETL) from Decode Pools (low-latency serving), connected by zero-copy GPUDirect RDMA KV transfers (**NIXL**, **Mooncake Transfer Engine**) and fronted by a cache-sticky L7 router.
- **Why MLA + FP8 makes P/D nearly free:** For a `10K` prompt on `400 Gbps` IB (`50 GB/s`), Llama 3 70B GQA BF16 ships `~3.28 GB` (`~64 ms`), whereas DeepSeek-V3 MLA ships `~0.70 GB` BF16 (`~14 ms`) and `~0.35 GB` FP8 (`~7 ms`; `~0.2 ms` on NVLink 5).
- **Layer-wise pipelining:** Stream Layer `i`'s KV pages via async RDMA while computing Layer `i + 1`. Only the **final single layer** (`~0.2–0.8 ms`) sits on the TTFT critical path.
- **KV-Aware Routing:** Stateless Round-Robin destroys prefix cache hits across `N` replicas (`1/N` hit rate). Score replicas with `α · cache_hit_savings − β · queue_wait` (bounded-load prefix affinity) so warm hits win without melting hot replicas.
- **Production 2025–2026 stack:** **Mooncake** (cluster DRAM/SSD KV pool + Transfer Engine + Conductor early rejection), **NVIDIA Dynamo + NIXL** (Smart Router + dynamic P/D autoscaling), **DeepSeek-V3/R1** (`4-node EP32` Prefill + `18-node EP144` Decode with 2-microbatch DeepEP overlap), and **`llm-d` / Envoy AI Gateway / `sgl-router`** on Kubernetes.
- **When NOT to disaggregate:** Skip P/D on small clusters (`≤ 4` nodes), short prompts (`< 2K`), or non-RDMA networks—colocated chunked prefill wins on simplicity and cost.

---

**Previous:** [28. Prefix Caching (RadixAttention), Chunked Prefill & Engines](28-prefix-caching-chunked-prefill-and-engines.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [30. Speculative Decoding (Medusa, EAGLE-3), MTP & dLLMs](30-speculative-decoding-and-parallel-generation.md)
