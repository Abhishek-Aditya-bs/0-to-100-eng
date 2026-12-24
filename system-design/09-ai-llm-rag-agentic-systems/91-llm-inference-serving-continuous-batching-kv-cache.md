# Design an LLM Inference Serving & Continuous Batching System (TTFT, KV Cache & Model Router)

> **Target Context:** AI Inference Infrastructure (Google, Meta, Amazon, Microsoft, Databricks)

---

## 1. Problem Overview & Core Architectural Tension

An LLM Inference Serving System runs massive autoregressive transformer models (70B–671B+ parameters) across thousands of GPUs to serve real-time streaming text, coding copilots, RAG pipelines, and multi-turn agent loops. Unlike traditional stateless web microservices or fixed-shape vision models (ResNet/ViT), LLM inference is **autoregressive, stateful, and bifurcated**: every request passes through a compute-heavy **Prefill** phase (processing all input tokens in parallel to produce the first token) followed by a memory-bound **Decode** phase (generating output tokens sequentially, one forward pass per token, while accumulating a gigabyte-scale **KV Cache** in GPU High Bandwidth Memory).

Three core architectural tensions make production LLM serving brutally hard at scale:

1. **Prefill (Compute-Bound) vs. Decode (Memory-Bandwidth-Bound) Interference:** Prefilling a 16K-token prompt saturates GPU Tensor Cores for hundreds of milliseconds; decoding a single token reads hundreds of gigabytes of weights and KV cache from HBM while leaving 95%+ of compute idle. Colocating them naively causes incoming prefills to freeze active streaming responses, blowing Inter-Token Latency (ITL) SLOs.
2. **The KV-Cache Memory Wall vs. Batch Throughput:** Because decode is HBM-bandwidth-bound, batching more concurrent requests yields near-linear throughput gains *almost for free*—until the dynamic, unpredictable KV cache exhausts GPU HBM. Naive contiguous memory reservation wastes **60–80% of VRAM** to fragmentation, capping batch size and crushing GPU utilization.
3. **Stateful KV-Cache Locality vs. Stateless Fleet Load Balancing:** Multi-turn conversations, agent tool definitions, and RAG documents reuse 70–95% of prompt prefixes. Exploiting warm KV caches slashes Time-to-First-Token (TTFT) and compute cost, turning GPU replicas into **cache-stateful nodes**—yet naive sticky routing creates hot-spot OOMs while naive round-robin destroys cache hit rates.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Low-Latency Streaming Inference:** Serve OpenAI-compatible SSE/gRPC streaming chat and completion requests with variable context lengths (1K to 128K+ tokens), tool calling, and constrained JSON/grammar decoding.
2. **Continuous Batching & Automatic Prefix Caching:** Schedule requests at the token-iteration level, dynamically pack variable-length sequences without padding waste, and reuse KV cache across shared system prompts, RAG contexts, and multi-turn turns.
3. **KV-Cache-Aware & Multi-Model Cascade Routing:** Route requests to GPU replicas holding warm KV prefixes while balancing active memory pressure, and dynamically cascade simple vs. complex queries across small/medium/frontier models.
4. **Multi-Tenant Isolation, Priority & Metering:** Enforce per-tenant RPM/TPM rate limits, separate interactive vs. offline batch traffic, prevent cross-tenant KV cache leakage, and emit exact input/cached/output token counts for billing.
5. **Inline Guardrails & Online Telemetry:** Run low-latency prompt-injection/PII safety checks and export per-request TTFT, ITL, prefix hit rate, and goodput telemetry.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **TTFT (Time to First Token)** | `< 300ms` p50 / `< 800ms` p99 (4K uncached prompt); `< 150ms` p99 on warm prefix hit; `< 2.5s` p99 (32K prompt). |
| **ITL / TPOT (Inter-Token Latency)** | `< 25ms` p50 / `< 50ms` p99 (`>= 20–40 tok/s` per stream—comfortably faster than human reading speed). |
| **Goodput & Hardware Efficiency** | `>= 98%` Goodput (requests meeting *both* TTFT & ITL SLOs); `>= 65%` Prefill MFU; `>= 65%` Decode HBM bandwidth utilization (MBU). |
| **Availability** | `99.99%` Control Plane & Fleet Router; `99.95%` Inference Data Plane with graceful node drain and transparent stream recovery. |
| **Security & Isolation** | Zero cross-tenant KV cache sharing (cryptographically tenant-salted prefix keys); encrypted NVLink/RDMA fabric; `< 20ms` guardrail overhead. |

### Out of Scope
- Distributed pre-training, RLHF post-training, and offline dataset curation pipelines.
- Writing custom CUDA/PTX attention kernels from scratch (we build on FlashAttention-3, FlashInfer, vLLM/SGLang, and TensorRT-LLM runtimes).
- End-user RAG document chunking/vector database indexing (we assume assembled prompts arrive at the inference gateway).

---

## 3. Back-of-the-Envelope Estimations

Hardware physics dictates every design choice in LLM serving. Let's anchor on a flagship dense reference model—**Llama-3.1-70B** (`N = 70B` params, `n_layers = 80`, `n_heads = 64`, `n_kv_heads = 8` via 8:1 GQA, `d_head = 128`)—running on **NVIDIA H100 SXM5 (80 GB HBM3)** and **B200 SXM (192 GB HBM3e)** nodes serving **50,000 Peak QPS** globally.

### Hardware & Per-Token Physics
| Parameter | Formula / Hardware Spec | Value |
| :--- | :--- | :--- |
| **H100 SXM5 Compute / BW** | BF16 / FP8 Tensor Cores; HBM3 BW | `989 / 1,979 TFLOPS`; `3.35 TB/s` |
| **B200 SXM Compute / BW** | BF16 / FP8 Tensor Cores; HBM3e BW | `2,250 / 4,500 TFLOPS`; `8.0 TB/s` |
| **H100 Ridge Point (BF16 / FP8)** | `Peak FLOPS / HBM BW` | `295` (BF16) / `591` (FP8) FLOPs/B |
| **Model Weights (70B)** | `70B * 2 B` (BF16) or `1 B` (FP8) | `140 GB` (BF16) / `70 GB` (FP8) |
| **KV Cache / Token (BF16)** | `2 * 80 * 8 * 128 * 2 B` | **`320 KiB / token`** |
| **KV Cache / Token (FP8)** | `2 * 80 * 8 * 128 * 1 B` | **`160 KiB / token`** |
| **4K / 128K Context KV (FP8)** | `4,096 * 160 KiB` / `131,072 * 160 KiB` | **`640 MiB`** / **`20 GiB`** per req |

### Prefill (TTFT) vs. Decode (ITL) Math (4x H100 TP=4, BF16)
Assume effective `60%` MFU (`2,374 TFLOPS` across 4 GPUs) and `70%` MBU (`9.38 TB/s` across 4 GPUs). Total HBM is `320 GB` (`140 GB` weights + `20 GB` activations/graphs = **`160 GB` free for KV cache**, holding up to `524K` BF16 tokens or `~1.05M` FP8 tokens).

```text
KV-Cache Bytes/Token = 2 (K&V) * n_layers * n_kv_heads * d_head * bytes
                     = 2 * 80 * 8 * 128 * 2 B = 327,680 B = 320 KiB/tok

PREFILL (4,096 input tokens, batch=1):
  FLOPs = 4,096 * (2 * 70B) + Attn (~44T) = ~617 TFLOPs
  Arith Intensity = 617T / 140 GB = ~4,400 FLOPs/B  (>> 295 -> COMPUTE-BOUND)
  TTFT  = 617 TFLOPs / 2,374 TFLOPS_eff  = ~260 ms  (Meets < 800ms p99 SLO)

DECODE (1 output token, 4K avg context):
  Batch = 1:  Read 140 GB weights + 1.3 GB KV = 141.3 GB
    Arith Intensity = 140G / 141.3 GB = ~1.0 FLOP/B (<< 295 -> MEMORY-BOUND!)
    ITL = (141.3 GB / 9.38 TB/s) + 3ms AllReduce = ~18 ms  (~55 tok/s total)
  Batch = 64: Read 140 GB weights + 81.9 GB KV = 221.9 GB
    ITL = (221.9 GB / 9.38 TB/s) + 3ms AllReduce = ~27 ms  (Still < 50ms SLO!)
    Throughput = 64 / 0.027s = ~2,370 tok/s  (43x higher throughput!)
```

### Global Fleet Sizing (50,000 Peak QPS, Avg 2K Input / 300 Output Tokens)
| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Peak Input Token Rate** | `50K QPS * 2,000 tok` (70% prefix cache hit) | `100M/s` raw (**`30M/s` uncached**) |
| **Peak Output Token Rate** | `50K QPS * 300 tok` | **`15M output tok/s`** |
| **RDMA KV Transfer (4K, FP8)** | `640 MiB` over `400 Gbps` (`50 GB/s`) NIC | **`~12.8 ms`** (pipelined per layer) |
| **Decode Fleet (FP8 on H100/B200)** | `15M tok/s` @ ~`5,000 tok/s` per 4x H100 FP8 | **`~3,000` TP-4 replicas (~12K GPUs)** *(or ~3K B200s)* |
| **Prefill Fleet (FP8 on H100)** | `30M uncached tok/s` @ ~`28K tok/s` per 4x H100 | **`~1,070` TP-4 replicas (~4.3K GPUs)** *(~1:3 P:D ratio)* |

### Architectural Implications
- **Prefill & Decode Must Be Decoupled:** Mixing a `260 ms` prefill into a `27 ms` decode loop immediately causes a 10x ITL stall. Disaggregating Prefill (`~25%` of GPUs) and Decode (`~75%` of GPUs) lets each pool optimize parallelism, batching, and quantization independently while transferring KV cache in `~13 ms` over RDMA.
- **FP8 + PagedAttention Doubles Fleet Capacity:** Moving weights + KV from BF16 to FP8 cuts KV cache from `320 KiB` to `160 KiB/tok` and doubles H100 FLOPS, allowing 2x larger batches and cutting GPU fleet cost by ~45%.
- **Prefix Caching Saves >$10M/yr in Prefill GPUs:** Without a 70% prefix cache hit rate, uncached prefill demand triples from `30M` to `100M tok/s`, forcing ~3x more Prefill GPUs.

---

## 4. Core Entities & Data Model

Unlike web CRUD apps, an LLM serving system splits cleanly into a **Microsecond In-Memory Inference Data Plane** (GPU HBM block tables, radix trees, and router prefix maps) and a **Durable Control & Metering Plane** (model registry, routing policies, quotas, and token usage logs).

### Storage Engine Selection
| Plane / Workload | Engine | Why |
| :--- | :--- | :--- |
| **Active KV Cache & Block Tables** | **GPU HBM (L1) -> Pinned Host DRAM (L2) -> Local NVMe / RDMA Pool (L3)** | Sub-millisecond tensor access; tiered offload preserves warm prefixes across turns without burning scarce HBM. |
| **Fleet Prefix Directory & Load State** | **In-Memory Router State (Rust/Go)** + **NATS / gRPC Delta Stream** | Sub-millisecond routing decisions at 50K+ QPS; zero DB round-trip on the hot inference path. |
| **Rate Limits & Active Concurrency** | **Redis Cluster** (Lua sliding-window token buckets) | Atomic distributed RPM/TPM checks across stateless edge gateways (`< 2ms` p99). |
| **Model Registry, Policies & Quotas** | **PostgreSQL** (cached in-memory at routers) + **S3/GCS** (Safetensors weights) | Strongly consistent deployment configs, cascade thresholds, and versioned model artifacts. |
| **Token Metering, Evals & Traces** | **Kafka -> ClickHouse + S3 Iceberg** | High-volume async ingestion of per-request TTFT, ITL, cached tokens, and shadow-eval scores for billing and drift alerts. |

### Core Data Plane & Control Plane Schemas

```rust
// 1. GPU Engine: Virtual-to-Physical KV Block Table (PagedAttention)
struct SequenceState {
    request_id:       Uuid,
    tenant_id:        u64,
    priority_tier:    u8,          // 0=Interactive, 1=Agent, 2=Batch
    status:           SeqStatus,   // WAITING|PREFILL|RUNNING|SWAPPED|DONE
    logical_blocks:   Vec<u32>,    // Maps logical block i -> physical HBM block_id
    prefix_hashes:    Vec<[u8;32]>,// SHA256(tenant|model|prev_hash|block_tokens)
    num_computed_tok: u32,         // Progress cursor for Chunked Prefill
    max_new_tokens:   u32,
}

struct PhysicalKVBlock {
    block_id:         u32,         // Index into pre-allocated HBM tensor pool
    tier:             MemoryTier,  // L1_HBM | L2_HOST_DRAM | L3_NVME_RDMA
    ref_count:        u32,         // >1 for CoW beam search & shared prefixes
    content_hash:     Option<[u8;32]>, // Set when full (16 tokens) for APC/Radix
    last_accessed_ns: u64,         // LRU eviction timestamp when ref_count == 0
}
```

```sql
-- 2. Control Plane: Model Pool & Cascade Routing Policy (PostgreSQL)
CREATE TABLE model_pools (
  pool_id         VARCHAR(64) PRIMARY KEY, -- e.g., 'llama70b-fp8-decode-usw2'
  model_id        VARCHAR(64) NOT NULL,
  role            VARCHAR(16) NOT NULL,    -- PREFILL | DECODE | HYBRID
  quantization    VARCHAR(16) NOT NULL,    -- BF16 | FP8 | W4A16_AWQ
  tp_size         SMALLINT    NOT NULL,    -- Tensor Parallelism (e.g., 4)
  max_kv_tokens   INT         NOT NULL,
  cost_per_1m_in  INT         NOT NULL,    -- Micro-dollars for cascade optimizer
  cost_per_1m_out INT         NOT NULL
);

-- 3. Telemetry & Billing Log (ClickHouse, partitioned by day)
CREATE TABLE inference_usage_logs (
  request_id       UUID,
  tenant_id        UInt64,
  model_routed     LowCardinality(String),
  cascade_tier     UInt8,        -- 0=Small(8B), 1=Mid(70B), 2=Frontier(405B)
  prefill_node_id  String,
  decode_node_id   String,
  prompt_tokens    UInt32,
  cached_tokens    UInt32,       -- Prefix cache hit tokens (discounted billing)
  output_tokens    UInt32,
  ttft_ms          Float32,
  p99_itl_ms       Float32,
  preempt_count    UInt16,
  created_at       DateTime64(3)
) ENGINE = MergeTree() PARTITION BY toYYYYMMDD(created_at)
  ORDER BY (tenant_id, created_at, request_id);
```

---

## 5. API & System Interface Contract

### 1. Client Streaming Inference API (OpenAI-Compatible SSE)
```http
POST /v1/chat/completions
Authorization: Bearer sk_live_tenant42_...
Idempotency-Key: req_chat_981a7f
X-Priority-Tier: interactive
```
**Request:**
```json
{
  "model": "auto-cascade-v2",
  "messages": [
    {"role": "system", "content": "You are a Staff SRE assistant..."},
    {"role": "user", "content": "Diagnose this 4K-line k8s crash log..."}
  ],
  "max_tokens": 1024,
  "stream": true,
  "prompt_cache_key": "sre_runbook_v9",
  "response_format": {"type": "json_object"}
}
```
**Streaming SSE Chunks (`200 OK`, `text/event-stream`):**
```json
data: {"id":"cmpl_91","model":"llama-3.1-70b-fp8","choices":[{"delta":{"content":"Root"}}]}
...
data: {"id":"cmpl_91","usage":{"prompt_tokens":4096,"cached_tokens":3200,"completion_tokens":215,"ttft_ms":142,"avg_itl_ms":21.4}}
data: [DONE]
```

### 2. Internal Disaggregated Prefill-to-Decode Coordination (gRPC)
```protobuf
service DecodeCoordinator {
  // Router reserves KV blocks on target Decode replica BEFORE Prefill starts
  rpc ReserveKVSlots(ReserveRequest) returns (ReserveResponse);
  // Prefill signals layer-by-layer RDMA completion + hands off token #1
  rpc StartDecode(StartDecodeRequest) returns (stream TokenChunk);
}
// ReserveResponse carries: decode_node_ip, rdma_qp_num, remote_block_addrs[], rkeys[]
// StartDecodeRequest carries: request_id, first_token_id, kv_transfer_fence_id
```

### 3. Worker-to-Router Prefix & Load Telemetry Event (NATS / gRPC Stream)
```json
{
  "worker_id": "dec-usw2-0412",
  "pool_id": "llama70b-fp8-decode",
  "kv_free_blocks": 4120,
  "kv_total_blocks": 16384,
  "running_reqs": 58,
  "waiting_queue_tokens": 1200,
  "prefix_events": [
    {"op": "ADD", "hash": "0x8a3f...c1", "depth": 128},
    {"op": "EVICT", "hash": "0x19d0...4e"}
  ]
}
```
*Emitted every `25–50ms` (or on batch eviction) so the Fleet Router maintains a near-real-time map of warm KV prefixes and GPU memory headroom.*

---

## 6. High-Level Design (HLD) — Working Baseline

The architecture splits into an **Edge Control Layer** (auth, quotas, guardrails), an **Intelligent KV-Aware & Cascade Router**, and a **Disaggregated Inference Fabric** separating compute-heavy Prefill GPUs from bandwidth-heavy Decode GPUs connected over high-speed GPUDirect RDMA / NVLink.

```text
                      +----------------------------+
                      | Edge API Gateway & Auth    |
                      | (TLS, RPM/TPM Redis Quota) |
                      +-------------+--------------+
                                    |
         +--------------------------+--------------------------+
         | (Async <15ms Guardrail)                             |
         v                                                     v
+--------+-----------+                               +---------+-----------+
| Input/Output       |<----- Streaming Window ------>| KV-Aware & Cascade  |
| Guardrails (PII,   |                               | Fleet Router        |
| Prompt Injection)  |                               | - Cascade Classifier|
+--------------------+                               | - Prefix Radix Map  |
                                                     | - Load/KV Scorer    |
                                                     +---+-----------+-----+
                                                         |           |
          +----------------------------------------------+           |
          | (1) Reserve Decode KV Blocks + RDMA RKeys                |
          | (2) Dispatch Uncached Prefix Suffix                      |
          v                                                          v
+---------+------------------+  Layer-Pipelined RDMA   +-------------+-----+
| PREFILL GPU POOL (Compute) | ==(InfiniBand/NVLink)=> | DECODE GPU POOL   |
| - High MFU, Chunked Prefill|   KV Blocks + Token #1  | (Memory-BW Opt)   |
| - Checks L2/L3 KV Cache    |                         | - Cont. Batching  |
+-------------+--------------+                         | - PagedAttention  |
              |                                        | - Radix APC       |
              +-------------------+--------------------+ - Spec. Decoding  |
                                  |                    +---------+---------+
                                  v                              |
                      +-----------+--------------+     (SSE Token Stream)
                      | Tiered KV Offload Fabric |               |
                      | L2: Host DRAM (PCIe 5)   |               v
                      | L3: NVMe / Dist. RDMA KV |     [Kafka -> ClickHouse
                      +--------------------------+      Telemetry & Billing]
```

### Prefill & First-Token Path (TTFT Walkthrough)
1. **Ingress & Quota:** The **Edge Gateway** authenticates the tenant, enforces sliding-window RPM/TPM budgets in Redis, and tokenizes the prompt prefix into 16-token block hashes (`SHA256(tenant_id || model_id || prev_hash || block)`).
2. **Cascade & Replica Selection:** In parallel with a `< 15ms` input guardrail check, the **Fleet Router** runs the Cascade Classifier to select the target model tier (e.g., 8B vs. 70B) and scores candidate replicas using its in-memory **Prefix Radix Map** and live **KV-Cache Utilization** telemetry.
3. **Warm Hit Fast-Path vs. Disaggregated Prefill:**
   - If the chosen Decode replica already holds `90%+` of the prompt blocks in HBM (e.g., a multi-turn follow-up with only 100 new user tokens), the router routes directly to that Decode replica (piggybacking the tiny 100-token chunk) and skips RDMA transfer completely (`TTFT < 120ms`).
   - If a large uncached suffix remains (`> 512` tokens), the router reserves physical KV blocks on the chosen **Decode replica** (obtaining RDMA memory addresses/RKeys) and dispatches the prefill to the least-loaded **Prefill replica** (which first checks the L2/L3 Tiered KV Offload pool for any warm prefix blocks).
4. **Pipelined KV Transfer:** The Prefill GPU computes the uncached layers and asynchronously streams each layer's KV blocks over GPUDirect RDMA directly into the Decode GPU's reserved PagedAttention blocks. Once the final layer completes, Prefill samples **Token #1**, streams it immediately back to the client (closing TTFT), and hands off the sequence handle to the Decode GPU.

### Decode Streaming & Prefix Reuse Path (ITL Walkthrough)
1. **Iteration-Level Batching:** On the Decode GPU, the **Continuous Batching Scheduler** inserts the sequence into the active running batch on the very next decode step (~25ms cadence), alongside 60–120 other sequences at varying lengths.
2. **Paged Decode + Speculation:** At each step, FlashInfer/PagedAttention reads only the active physical blocks mapped in each sequence's `BlockTable`, runs speculative verification (if batch size is below the compute ridge point), emits the next token into the SSE stream (passing through a tiny 8-token output guardrail buffer), and appends newly filled 16-token blocks to the local **Radix Tree**.
3. **Completion & Async Offload:** On `EOS` or `max_tokens`, the scheduler frees the sequence slot immediately on that iteration. Rather than zeroing out its KV blocks, their `ref_count` drops to `0` and they remain resident in the LRU Radix Tree (and asynchronously spill to L2 Host DRAM if evicted under pressure) for instant reuse on the user's next turn.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline handles clean steady-state traffic. At 50K QPS with 128K-token RAG contexts, multi-turn agents, and sudden load spikes, five specific walls will break a naive serving engine. Let's engineer through each one.

---

### Deep Dive 1: Prefill vs. Decode Physics, Chunked Prefill & Disaggregated Serving

#### The Bottleneck & Failure Scenario
In a traditional colocated continuous-batching engine (e.g., early vLLM), incoming prefills preempt or piggyback onto decode iterations. Suppose 64 active users are smoothly streaming at `25ms/token` ITL, and a single user submits a **32K-token RAG prompt**. That prefill takes **`~1,100 ms`** of pure Tensor Core compute—freezing all 64 streaming users for over a second and wrecking p99 ITL! Even worse, Prefill and Decode want **opposite cluster topologies**: Prefill saturates compute easily on smaller Tensor Parallelism (`TP=2`) with minimal communication, whereas Decode needs high aggregate HBM bandwidth and capacity (`TP=4/8` or wide Expert Parallelism).

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Colocated Static Batching** | Simplest implementation. | Massive padding waste; head-of-line blocking destroys both TTFT and ITL. | Offline batch evals only. |
| **B. Colocated Prefill-First Continuous Batching** | High throughput; zero network KV transfer. | Long prefills cause `500ms–2s` ITL stalls ("generation jitters") for all co-scheduled decode users. | Small single-node deployments. |
| **C. Colocated Chunked Prefill (Sarathi-Serve / vLLM V1)** | Splits 32K prefill into `512-tok` chunks piggybacked onto decode steps; bounds ITL without extra hardware. | Still couples P/D parallelism; attention over chunked prefixes adds repeated KV reads per chunk; hard to hit `< 25ms` ITL under heavy prefill load. | Mid-size clusters (8–64 GPUs) or intra-Prefill-node scheduling. |
| **D. Disaggregated Prefill-Decode (DistServe / Mooncake / Dynamo) + Chunked Prefill** | Complete P/D interference isolation; independent TP/quantization & elastic P:D autoscaling; meets strict TTFT & ITL SLOs simultaneously. | Requires high-bandwidth RDMA/NVLink (`>= 200–400 Gbps`) and KV-transfer coordination; adds ~10–15ms transfer overhead if unpipelined. | **Chosen Approach** (Hyperscale interactive serving). |

#### Concrete Mechanics
1. **Layer-by-Layer Pipelined GPUDirect RDMA:** Waiting until all 80 layers finish prefill before copying `640 MiB` of KV cache adds `13–25ms` dead time to TTFT. Instead, as soon as Prefill GPU finishes **Layer `L`**, a dedicated CUDA transfer stream issues a non-blocking **GPUDirect RDMA Write** (bypassing CPU/OS kernel entirely) of `(K_L, V_L)` directly into the Decode GPU's pre-allocated PagedAttention blocks—overlapping network transfer completely with Layer `L+1` compute!
2. **Hybrid Short-Prefill Bypass:** Disaggregation only pays off when compute time exceeds RDMA transfer setup. For tiny follow-up turns (`< 256` new uncached tokens where the Decode replica already holds the warm prefix), the router bypasses the Prefill pool and lets the Decode node run a single **Chunked Prefill** step locally.
3. **Chunked Prefill Inside the Prefill Pool:** Inside Prefill nodes themselves, chunking 64K prompts into `2,048–4,096` token chunks caps peak activation memory (preventing OOM on huge prompts) and allows urgent interactive prefills to interleave ahead of long background RAG prefills.

```text
PREFILL GPU (TP=2, Compute Opt)         DECODE GPU (TP=4, HBM-BW Opt)
  |                                       |
  |--[Layer 0 Compute]                    |<-- (Slots & RKeys Pre-Reserved)
  |     +--- RDMA Write K0,V0 ----------->| [BlockTable: L0 written]
  |--[Layer 1 Compute]                    |
  |     +--- RDMA Write K1,V1 ----------->| [BlockTable: L1 written]
  |       ... (Pipelined x80) ...         |
  |--[Layer 79 + Sample Tok #1]           |
  |     +--- RDMA K79,V79 + Tok #1 ------>| [Insert into Next Decode Batch]
  |                                       |--> Stream Tok #1 (TTFT Closed!)
  |                                       |--> Decode Tok #2, #3... (25ms ITL)
```

---

### Deep Dive 2: Continuous Batching, PagedAttention & Multi-Tier Radix Prefix Caching

#### The Bottleneck & Failure Scenario
Two silent killers sabotage GPU utilization during Decode:
1. **Static Batching Bubbles:** In static batching, if Request A finishes at 40 tokens and Request B runs to 1,500 tokens, A's GPU slot sits completely empty for 1,460 iterations.
2. **60–80% KV-Cache Fragmentation:** Because output length is unknown upfront, pre-allocating a contiguous tensor for `max_seq_len = 32,768` reserves `5.1 GiB` (FP8) per request even if it finishes at 500 tokens—wasting **98% of reserved HBM** to internal fragmentation, plus external fragmentation between variable-sized slabs. Simultaneously, 10,000 customer-support chats sharing the same 4K-token system prompt + tool definitions wastefully duplicate `640 MiB * 10,000 = 6.4 TB` of identical KV states!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Contiguous Pre-Allocated KV Slabs** | Zero indirection overhead in attention kernel. | 60–80% HBM wasted on fragmentation; caps batch size at ~8–16; zero prefix sharing. | Legacy inference (early FasterTransformer). |
| **B. PagedAttention Only (vLLM Core)** | `< 4%` memory waste; zero-copy CoW beam search; 2–4x larger batch sizes. | Only shares prefixes across concurrent requests unless paired with persistent eviction caching. | High-diversity single-turn workloads. |
| **C. PagedAttention + RadixAttention + Multi-Tier Offload (SGLang / LMCache / Mooncake)** | `< 4%` fragmentation; `70–95%` prefix cache hits across turns/users; L2 Host DRAM & L3 NVMe preserve gigabytes of warm prefixes beyond HBM limits. | Requires block-table kernel indirection (~2% overhead), content hashing, and PCIe/RDMA prefetch scheduling. | **Chosen Approach** (Multi-turn chat, agents, RAG). |

#### Concrete Mechanics
1. **Iteration-Level Continuous Batching:** The engine scheduler runs at **every token step** (~20–25ms). Any sequence emitting `EOS` releases its slot on that exact iteration, and a waiting request immediately steps in—achieving near-100% slot occupancy with zero padding tokens.
2. **PagedAttention (Virtual Memory for GPUs):** Divide KV HBM into fixed-size **Physical KV Blocks** of `B = 16` tokens (`16 * 160 KiB = 2.5 MiB` per block in FP8). Each sequence holds only a tiny `BlockTable` mapping logical block index -> non-contiguous physical block IDs. Allocation happens lazily one block at a time as tokens generate -> internal fragmentation is bounded to at most `B - 1 = 15` tokens (`< 4%` waste). For beam search or `n=4` parallel sampling, all branches share physical prompt blocks (`ref_count = 4`) and perform **Copy-on-Write (CoW)** only on the single diverging trailing block.
3. **RadixAttention / Automatic Prefix Caching (APC):** Whenever a 16-token block fills up, compute a chained cryptographic hash:
   `H_i = SHA256(tenant_id || model_id || lora_id || H_{i-1} || token_ids[0..16])`
   *(Including `tenant_id` guarantees cryptographic tenant isolation—Tenant B can never hit or time-probe Tenant A's cached prefix!)* Finished blocks keep `ref_count = 0` inside an **LRU Radix Tree** in HBM; new requests walk the tree from root to longest matching prefix in `O(prompt_blocks)` time and immediately reuse those physical blocks by incrementing `ref_count`.
4. **Multi-Tier KV Offload (L1 HBM -> L2 Pinned DRAM -> L3 NVMe / Distributed RDMA):** An 8x H100 node has `640 GB` HBM (`L1`) but **`2 TB` of CPU DRAM (`L2`)** and `30 TB` of NVMe (`L3`). When LRU evicts a cold-but-valuable prefix block from `L1`, an async DMA engine spills it to `L2` over PCIe Gen5 (`64 GB/s`). Reloading a 4K-token (`640 MiB`) prefix from `L2` takes **`~10 ms`** vs. `~260 ms` to recompute prefill—a **25x TTFT win**!

```text
  [Req A: SysPrompt + Turn1]  --> BlockTable: [P1, P2, P7]
  [Req B: SysPrompt + Turn2]  --> BlockTable: [P1, P2, P9]  (Zero-Copy Share!)
                                               ^   ^
         Radix Prefix Tree (LRU)               |   |
       +-------------------------+             |   |
       | Root (tenant_42, 70B)   |             |   |
       +------------+------------+             |   |
                    | H1("SysPrompt")          |   |
           +--------+--------+                 |   |
           | [P1, P2] ref=2  +-----------------+---+
           +---+---------+---+
               |         |
       H2("Turn1")     H3("Turn2")
      [P7] ref=1      [P9] ref=1     (Evicted ref=0 blocks spill L1->L2->L3)
                                     L1 HBM (3.35 TB/s) -> L2 DRAM (64 GB/s)
                                                        -> L3 NVMe/RDMA Pool
```

---

### Deep Dive 3: KV-Cache-Aware Fleet Routing & Multi-Model Cascade Routing

#### The Bottleneck & Failure Scenario
Even with perfect single-node RadixAttention, a 100-replica cluster collapses under naive routing:
- **Round-Robin / Least-Connections Disaster:** Turn 2 of a 16K-token conversation lands on a different replica 99% of the time, dropping prefix cache hit rate from `85%` to `< 1%` and tripling Prefill GPU spend.
- **Sticky Hashing Hot-Spot Disaster:** Hashing strictly by `prefix_hash` sends all 5,000 concurrent enterprise users sharing the same company system prompt to **one single replica**, causing instant VRAM OOM and queuing meltdown while 99 replicas sit idle.
- **Model Over-Provisioning:** Routing trivial queries (*"Fix typo in this sentence"*) to a 405B frontier model burns **15x–30x** more GPU FLOPs than an 8B/FP8 model with identical user quality.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Stateless Round-Robin / Least-Requests** | Uniform request count; zero router state. | Destroys KV prefix cache across replicas; ignores prompt length (100 tok vs 64K tok look identical!). | Stateless short-prompt APIs only. |
| **B. Strict Consistent Hash on Prefix / Session** | High cache affinity. | Severe skew on shared system prompts / viral RAG docs; ignores live KV memory saturation. | Uniform private single-user sessions only. |
| **C. KV-Cache-Aware + Bounded-Load Composite Scorer + Cascade Classifier** | Preserves `80–90%` fleet prefix hit rate; dynamically replicates hot prefixes when load spikes; slashes cost 40–65% via model cascades. | Requires lightweight async prefix/load gossip (`25–50ms`) from workers to routers. | **Chosen Approach** (Hyperscale multi-tenant serving). |

#### Concrete Mechanics
1. **Composite KV-Aware + Load-Aware Scoring Function:** Each Router maintains an in-memory distributed Radix Directory updated by worker delta events. For every incoming request `q`, the router scores candidate replicas `r` in the target pool:
```text
Score(r, q) = w_hit  * PrefixOverlapRatio(r, q)   // 0..1 (e.g., 0.65)
            - w_mem  * KVBlockUtilization(r)      // 0..1 (e.g., 0.25)
            - w_wait * (WaitingQueueTok(r) / Cap) // Penalize prefill lag
```
   - **Bounded-Load Hot-Prefix Replication:** If the top-affinity replica `r*` exceeds `KVBlockUtilization > 0.80` or `WaitingQueue > SLO_budget`, it is disqualified by the hard load guard. Traffic spills to the next-best least-loaded replica `r2`, which warms the same prefix on its first request and joins the router's Radix Directory—automatically replicating hot shared prefixes across `k` replicas proportional to traffic!
2. **Two-Stage Multi-Model Cascade Router:**
   - **Pre-Generation Semantic Router (`< 5ms`):** A lightweight fine-tuned DeBERTa / embedding classifier predicts query difficulty (`easy | medium | hard`) and routes directly to **Tier 0 (8B FP8)**, **Tier 1 (70B FP8)**, or **Tier 2 (405B/MoE Frontier)** while honoring explicit user overrides.
   - **Confidence-Gated Escalation (Optional Non-Streaming / Tool Calls):** For low-confidence Tier 0 responses (high token log-prob entropy or failed JSON/tool verifier), transparently escalate to Tier 1 before returning.

```text
  [Incoming Request]
          |
          v
  [Cascade Classifier (<5ms)] ---> Easy (45%) ---> [Tier 0: 8B FP8 Pool]
          |                                         ($0.05/1M, 120 tok/s)
          +-----------------------> Med  (40%) ---> [Tier 1: 70B FP8 Pool]
          |                                         ($0.40/1M, 45 tok/s)
          +-----------------------> Hard (15%) ---> [Tier 2: Frontier Pool]
                                                        |
                                                        v
                                        [KV-Aware Composite Scorer]
                                         1. Lookup Prefix Hashes in Radix Map
                                         2. Filter out KV_Util > 80% (Guard!)
                                         3. Pick argmax(Score(r, q))
```

---

### Deep Dive 4: Speculative Decoding, FP8/INT4 Quantization & Preemption Under VRAM Pressure

#### The Bottleneck & Failure Scenario
Two hardware realities collide on Decode GPUs:
1. **The Single-Stream Bandwidth Ceiling:** Latency-sensitive coding copilots and low-batch enterprise tenants hit the hard HBM wall (`18–27ms/tok` on 70B BF16). You cannot buy faster single-stream ITL by adding more batching—batching only *increases* ITL!
2. **Unpredictable VRAM OOM Livelock:** Suppose 100 active decode sequences each unexpectedly generate 2,000 tokens. Total KV blocks silently climb past 100% HBM capacity mid-generation. Without a deterministic **Preemption Policy**, PyTorch/CUDA throws `OutOfMemoryError`, crashing the engine process and killing all 100 live user streams at once!

#### Trade-Off Matrix (Decode Speedup & Compression)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. BF16 Baseline** | Exact reference accuracy; zero calibration effort. | 2x memory footprint; half the Tensor Core FLOPS on H100/B200. | Accuracy gold-standard benchmarking. |
| **B. FP8 Weights + FP8 KV Cache (W8A8 / KV8)** | Native H100/B200 Tensor Core support (2x FLOPS, 2x batch capacity, `< 0.5%` quality delta). | Requires per-tensor/per-block scaling factors (dynamic or static calibration); Hopper/Blackwell hardware only. | **Chosen Default** (High-throughput production fleet). |
| **C. INT4 Weight-Only (AWQ / GPTQ W4A16)** | 4x smaller weights -> up to 3x faster low-batch decode on memory-bound GPUs (A100/L40S). | Dequantization overhead hurts compute-bound prefill and large batches (`B > 32`); higher quality drift on reasoning/coding. | Edge / small-batch dedicated GPUs. |
| **D. Speculative Decoding (EAGLE-2 / Draft Model) + FP8** | **2x–3x lower ITL** with **100% mathematically identical output distribution** (lossless!). | Consumes extra compute per step; loses ROI and hurts latency at very high batch sizes (`B > 32–48`). | **Chosen for Low-Latency / Interactive Tiers** (adaptive!). |

#### Concrete Mechanics
1. **Lossless Speculative Decoding (Draft-then-Verify):**
   - A tiny draft model (e.g., Llama-3.2-1B or an **EAGLE-2** lightweight autoregressive head reusing the 70B model's penultimate hidden states) proposes `K = 5` draft tokens in `~3 ms`.
   - The 70B target model scores all `K + 1 = 6` positions in **one single parallel forward pass** (same `70 GB` FP8 weight read from HBM!).
   - Modified rejection sampling accepts prefix tokens matching the target probability distribution and samples one bonus token at the first divergence—yielding `~3.2` accepted tokens per target forward pass (**2.5x faster ITL** with zero quality loss!).
   - **Adaptive Speculation Gate:** Because verification multiplies compute FLOPs by `K+1`, the scheduler dynamically reduces `K` as batch size grows (e.g., `K=5` for `B<=8`, `K=3` for `B<=24`, `K=0` for `B>32`) so speculation never turns a high-throughput decode batch compute-bound.
2. **Preemption Policy (Recompute vs. Swap-Out) Under VRAM Pressure:**
   When free HBM blocks drop below a `5%` safety watermark during decode:
   - **Victim Selection:** Evict the lowest `priority_tier` sequence first, breaking ties by **LIFO** (most recently admitted sequence, preserving nearly-finished streams and avoiding starvation of old requests).
   - **Recompute vs. Swap Decision:** Compare estimated `recompute_time` (Prefill FLOPs for `prompt + generated_so_far`) against `swap_time` (`2 * kv_bytes / PCIe_BW`).
     - Short sequences (`< 2K` tokens): **Recompute** (drop KV blocks immediately, zero PCIe contention, re-enqueue with generated tokens appended to prompt).
     - Long contexts (`> 4K` tokens): **Swap-Out** physical KV blocks asynchronously to pinned Host DRAM (`L2`) and **Swap-In** once an active request finishes.

```text
                  +-----------+
     New Req ---> |  WAITING  | <-----(Preempt: RECOMPUTE if len < 2K)----+
                  +-----+-----+                                           |
                        | (Admit if KV_Util < 90%)                        |
                        v                                                 |
                  +-----+-----+     (RDMA / Local)     +-----------+      |
                  |  PREFILL  | ---------------------> |  RUNNING  +------+
                  +-----------+                        +--+-----+--+      |
                                                          |     |         |
                     +---(Swap-In when free > 15%)--------+     |         |
                     |                                          | (Preempt:
                     v                                          |  SWAP if
               +-----+-----+ <----(Async PCIe to Host RAM)------+  len >= 2K)
               |  SWAPPED  |
               +-----------+          RUNNING --(EOS / MaxTok)--> [FINISHED]
```

---

### Deep Dive 5: Guardrails, Multi-Tenant Fairness (VTC) & Online Evals

#### The Bottleneck & Failure Scenario
In a shared multi-tenant inference cloud, two non-hardware failures break SLAs and trust:
1. **Noisy-Neighbor Starvation:** Under FCFS queuing, Tenant A firing 200 concurrent 64K-token batch prompts hogs 90% of Prefill compute and HBM blocks, driving Tenant B's 500-token interactive chat TTFT from `200ms` to `15s`.
2. **Streaming Safety & Silent Quality Drift:** Running a heavy LLM safety judge *after* generating 1,000 tokens ruins streaming UX; skipping output checks leaks PII or toxic content mid-stream. Meanwhile, a subtle FP8 calibration bug or cascade threshold shift can silently degrade coding accuracy by 8% before anyone notices.

#### Trade-Off Matrix (Multi-Tenant Scheduling)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. First-Come-First-Served (FCFS)** | Zero scheduling overhead. | Trivial noisy-neighbor starvation by long-prompt or high-QPS tenants. | Single-tenant dedicated clusters. |
| **B. Hard Per-Tenant Static GPU Partitioning** | Perfect isolation. | Massive stranded idle GPU capacity during diurnal troughs. | Strict sovereign/FedRAMP tenants. |
| **C. Priority Lanes + Virtual Token Counter (VTC) Fair Scheduling** | Work-conserving (100% GPU use when idle); mathematically prevents heavy tenants from starving light interactive tenants. | Requires maintaining per-tenant virtual service counters in the scheduler. | **Chosen Approach** (Multi-tenant SaaS & Cloud APIs). |

#### Concrete Mechanics
1. **Virtual Token Counter (VTC) Fair Queueing:** Track each active tenant's `virtual_service_tokens += (1 * input_tokens) + (4 * output_tokens)` (reflecting actual GPU cost ratio). When admitting from `WAITING` within the same priority tier, always pick the tenant with the **lowest** virtual token counter—resetting idle tenants' counters to the current minimum so they cannot bank infinite priority credits.
2. **Zero-Latency-Tax Streaming Guardrails:**
   - **Input Path:** Execute fast regex/NER PII detection + DistilBERT prompt-injection classifier (`< 12ms`) **in parallel** with Edge tokenization and Router prefix lookup—adding ~0ms to critical-path TTFT.
   - **Output Path:** Maintain an `8–16` token sliding lookahead buffer (`~150–250ms` initial cushion) inside the Edge Gateway streaming to a fast safety classifier. Clean tokens flush immediately; a policy hit aborts the SSE stream cleanly with `finish_reason: "content_filter"` before violating tokens reach the user.
3. **Continuous Offline + Online Evals:**
   - **Offline Gate (CI):** Every quantization checkpoint (FP8/AWQ) or speculative draft head must pass MMLU-Pro, HumanEval, and KL-divergence (`< 0.01` vs BF16) before rollout.
   - **Online Shadow Evals:** Async-mirror `1%` of Tier-0/Tier-1 cascade traffic to the Tier-2 frontier model + LLM-as-a-Judge in Kafka/ClickHouse to alert if cascade quality agreement drops below `97%`.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Decode GPU Crash (XID 79 / NVLink / ECC)** | All ~64–128 active SSE streams abort mid-sentence. | Router detects gRPC EOF; **Graceful Stream Resume** replays `original_prompt + emitted_tokens_so_far` to a healthy replica (hitting L2/L3 distributed KV cache if present) so the user sees only a brief ~250ms pause instead of a hard `500` error. |
| **Prefill -> Decode RDMA Timeout / Drop** | Request hangs indefinitely waiting on KV fence; Decode reserved blocks leak! | Strict `100ms` RDMA fence timeout + lease TTL on reserved Decode blocks. On timeout, Decode releases blocks, Prefill aborts, and Router falls back to a colocated hybrid replica. |
| **Preemption Thrashing (OOM Livelock)** | Engine enters infinite swap-out/swap-in loop; throughput drops to `0 tok/s`. | **Admission Control Hysteresis:** Stop admitting new requests at `85%` HBM utilization; enforce a minimum residency time (`>= 50` decode steps) before a newly swapped-in request can be preempted again. |
| **Router Prefix Directory Staleness** | Router sends traffic to a replica that already evicted the prefix -> unexpected TTFT spike. | Keep staleness `< 50ms` via push deltas + periodic full snapshot sync; graceful degradation—a cache miss simply triggers Prefill without failing the request. |
| **Cold-Start Model Load Storm (140 GB Weights)** | Autoscaling a new replica takes 4–6 minutes downloading weights from S3, missing traffic spikes. | Pre-warm weights on local NVMe RAID via peer-to-peer cluster broadcast (Dragonfly/BitTorrent over 400G Ethernet) + **Tensorizer / Run:ai Model Streamer** loading Safetensors directly into GPU HBM in `< 12 seconds`, plus pre-captured **CUDA Graphs** cached on disk. |
| **Cross-Tenant Timing Side-Channel** | Attacker probes whether Victim asked about "Project X" via fast TTFT on shared prefix cache. | Mandatory `tenant_id` cryptographic salting in every Radix block hash (`H_i`)—zero cross-tenant prefix sharing unless explicitly opted into an org-wide public namespace. |

### Resiliency Patterns & Day-2 Operations
- **Early Load Shedding (TTFT-Budget Admission Control):** Never queue requests endlessly when all GPUs are saturated. If `estimated_queue_wait_ms > 0.6 * ttft_slo_ms`, reject new Tier-2/Batch requests immediately at the Router with `HTTP 429/503 + Retry-After` (or cascade overflow traffic to a lighter model/secondary region) to protect Goodput for admitted requests.
- **Bulkheads:** Strictly isolate **Interactive Real-Time Pools** (`priority 0`) from **Offline Batch API Pools** (`priority 2`). Offline batch jobs can opportunistically borrow idle interactive GPUs overnight, but are instantly preempted/drained when morning interactive traffic ramps up.
- **Zero-Downtime Rolling Deploys:** Mark node `DRAINING` in Router (stops new Prefill/Decode admissions), let active streaming generations finish naturally up to a 60s drain window, migrate any ultra-long stragglers via stream resume, then swap containers.
- **Golden SLIs & Alerts:**
  - *User Experience (P0):* **Goodput %** (`TTFT <= SLO AND p99_ITL <= SLO`), TTFT p50/p99 by prompt length bucket, ITL p50/p99, stream error/abort rate.
  - *Efficiency & Memory:* Prefix Cache Hit Rate (L1 HBM vs L2 DRAM vs L3), KV Block Utilization %, Preemption/Swap Rate (`> 2%` pages on-call), Speculative Acceptance Length, Prefill MFU & Decode MBU.
  - *End-to-End Tracing:* Propagate `x-request-id` across Gateway -> Cascade Classifier -> Router Score -> Prefill GPU -> RDMA Transfer -> Decode GPU so any slow p99 request pinpoints whether time was spent in queue, prefill compute, RDMA transfer, or preemption.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How does your serving architecture change for a Sparse Mixture-of-Experts (MoE) model like DeepSeek-V3 (671B total, 37B active) vs. Dense 70B?**
> MoE changes two fundamental bottlenecks: (1) **Memory vs. Compute Split:** All 671B weights must live in HBM (`~671 GB` in FP8 -> spans multiple 8-GPU nodes!), even though each token activates only 37B params. We replace pure Tensor Parallelism with **Wide Expert Parallelism (EP=32/64)** on Decode nodes—sharding experts across GPUs and routing tokens via low-latency **NVLink/InfiniBand All-to-All** dispatch/combine kernels—while Prefill uses smaller EP + Data Parallelism. (2) **KV Compression via MLA:** Modern MoEs like DeepSeek-V3 use **Multi-Head Latent Attention (MLA)**, projecting K/V into a shared low-rank latent vector that shrinks KV cache per token by **>90%**, unlocking massive batch sizes (`B = 256+`) on Decode!

**Q2: How do you serve ultra-long contexts (1M–2M tokens) where even a single request's KV cache exceeds one GPU's 80–192 GB HBM?**
> A 1M-token context in FP8 on Llama-70B takes `~160 GiB` of KV cache alone. We introduce **Context Parallelism (CP / Ring Attention)** across a dedicated Long-Context GPU pool (e.g., 8x H100/B200 over NVLink), partitioning sequence KV blocks across GPUs and overlapping K/V block exchange with FlashAttention compute. Prefill is aggressively chunked (`4K–8K` chunks) to bound activation peaks, and the Router pins `prompt_tokens > 128K` exclusively to the Long-Context bulkhead so giant contexts never evict 500 interactive users' prefixes from the standard pool.

**Q3: Why can Speculative Decoding actually *hurt* latency and cost during peak traffic, and how do you prevent it?**
> Speculative decoding trades **unused Tensor Core FLOPS** for **fewer HBM weight reads**. At low batch sizes (`B = 1–12`), Decode is deeply memory-bound (`AI << 295`), so verifying 5 draft tokens in parallel is nearly free. At high batch sizes (`B = 64`), the batch approaches the compute ridge point; verifying 5 tokens per sequence multiplies total tokens per forward pass to `64 * 6 = 384`, pushing the GPU into compute-bound territory, spiking ITL, and burning FLOPS on rejected tokens. Our **Adaptive Speculation Controller** continuously monitors active batch size and token acceptance rate, dynamically stepping `K` down (`5 -> 3 -> 1 -> 0`) under peak load.

**Q4: How do you serve 1,000+ custom enterprise fine-tuned LoRA adapters on a shared GPU fleet without 1,000x VRAM cost?**
> Use **S-LoRA / Punica** dynamic multi-LoRA serving: keep one frozen base model (`70 GB` FP8) resident in HBM and store active LoRA `(A, B)` low-rank adapters (`~50–200 MB` each) in a **paged GPU adapter pool** backed by Host DRAM/NVMe. During continuous batching, heterogeneous requests targeting *different* LoRAs still share the exact same batched base-model GEMMs, then branch into a fused **Segmented Gather Matrix-Vector (SGMV)** kernel that applies each request's specific LoRA delta in one launch. Add `lora_id` as an affinity term in the Fleet Router to minimize adapter swap thrashing.

**Q5: How do you prevent a single malicious or buggy coding agent from running an infinite prompt-chaining loop that drains both its budget and GPU capacity?**
> Enforce defense-in-depth across three layers: (1) **Edge Sliding-Window TPM + Spend Caps** in Redis with real-time token deduction on stream completion (pre-reserving estimated `prompt + max_tokens` upfront and reconciling actuals on `EOS`), (2) **Prefix-Loop Detection** at the Router (flagging identical or near-identical repeating tool-call hashes within a short window), and (3) **VTC Fair Queueing** in the GPU scheduler so even a high-spend tenant under quota cannot starve other tenants' interactive TTFT.

**Q6: How do you auto-scale and dynamically rebalance the Prefill-to-Decode (`P:D`) GPU ratio when traffic patterns shift throughout the day?**
> Daytime enterprise traffic (long-prompt RAG, short answers -> `10:1` input:output ratio) needs a ~`1:1` `P:D` ratio, whereas evening coding/reasoning traffic (short prompt, 4K chain-of-thought output -> `1:4` ratio) needs a ~`1:4` `P:D` ratio. Rather than statically locking GPUs forever, we maintain an **elastic hybrid buffer pool** (~20% of fleet) with identical model weights pre-loaded in HBM. A regional Capacity Controller computes live **Goodput headroom** (`TTFT_p99 / TTFT_SLO` vs. `ITL_p99 / ITL_SLO`) every 60 seconds and gracefully flips buffer replicas between Prefill and Decode roles (zero weight reload, `< 30s` drain)—keeping both pools balanced without over-provisioning peak capacity for both simultaneously.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice & Headline Numbers |
| :--- | :--- |
| **Core Physics** | **Prefill = Compute-Bound** (`AI >> 295`, drives TTFT); **Decode = HBM-BW-Bound** (`AI ~ 1` at B=1, drives ITL). Batching scales Decode throughput ~40x until KV cache hits VRAM wall. |
| **KV-Cache Formula** | `2 * n_layers * n_kv_heads * d_head * bytes` -> Llama-70B: **`320 KiB/tok` (BF16)** / **`160 KiB/tok` (FP8)** (`640 MiB` per 4K ctx). |
| **P/D Isolation** | **Disaggregated Prefill-Decode** pools (`~1:3` P:D ratio) w/ **Layer-Pipelined GPUDirect RDMA** (`~13ms` for 4K FP8) + **Chunked Prefill** inside Prefill nodes & tiny-turn Decode bypass. |
| **Batching & Memory** | **Continuous (Iteration-Level) Batching** + **PagedAttention** (16-tok blocks -> `< 4%` fragmentation, CoW beam search) + **RadixAttention APC** + **L1 HBM / L2 DRAM / L3 NVMe** offload. |
| **Fleet Routing** | **KV-Cache-Aware + Bounded-Load Composite Scorer** (`PrefixHit - KVUtil - QueueWait`, hot-prefix spillover at `>80%` KV) + **Multi-Model Cascade** (8B -> 70B -> Frontier, 40–65% cost cut). |
| **Decode Speed & Safety** | **FP8 (W8A8/KV8)** default (2x FLOPS & 2x batch); **Adaptive Speculative Decoding (EAGLE-2)** (2–3x lower ITL, lossless, auto-disabled at high `B`); **LIFO Recompute (<2K) vs. Swap (>=2K)** under VRAM pressure. |
| **Fairness & Isolation** | Cryptographically **tenant-salted prefix hashes** (`SHA256(tenant|model|...)`); **VTC Fair Queueing** + Priority Lanes; parallel input + 8-tok sliding-window output guardrails. |
| **North-Star Metric** | Optimize **Goodput** (`% reqs meeting BOTH TTFT <= 800ms & ITL <= 50ms`), not raw tok/s; elastic P:D role flipping + `< 12s` weight streaming + stream resume on GPU crash. |
