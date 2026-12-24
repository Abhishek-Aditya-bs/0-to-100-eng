# Design a Generative AI Image/Media Rendering & Caching Pipeline (like Adobe Firefly)

> **Target Context:** GenAI Media Infrastructure (Adobe, Meta, Google, Apple)

---

## 1. Problem Overview & Core Architectural Tension

A Generative AI Image & Media Rendering Pipeline powers interactive visual creation—text-to-image, canvas inpainting (Generative Fill), outpainting, style/structure-guided generation, and enterprise brand-tuned LoRAs—alongside asynchronous heavy renders such as 4K upscaling and short-form video diffusion. Unlike stateless web APIs or even autoregressive LLM chat (which streams tiny text tokens sequentially), diffusion inference is **compute-dense, memory-bandwidth-bound, and multi-modal**: a single click inside Photoshop triggers 20–30 neural denoising passes over high-dimensional latent tensors on H100/B200 GPUs, followed by VAE decoding, multi-stage safety screening, cryptographic provenance signing, and global CDN distribution.

Three core architectural tensions make this pipeline uniquely hard at 100M+ generations/day:

1. **Interactive Canvas Latency (`< 3s`, Perceived `< 800ms`) vs. GPU Economics:** Running Diffusion Transformers (DiT) at batch size `1` keeps latency low for live editors, but leaves expensive H100/B200 tensor cores >55% underutilized. Conversely, aggressive batching maximizes GPU throughput while blowing past interactive latency budgets and stalling creative workflows.
2. **Model/LoRA Proliferation vs. VRAM Cold-Start Stalls:** A production creative platform serves multiple model families (fast 4-step distilled drafts, 30-step photorealistic DiTs, ControlNets, video diffusion) plus tens of thousands of custom enterprise brand LoRAs. Loading a 20 GB checkpoint from object storage takes 15–30 seconds—completely unacceptable on a live request path.
3. **Commercial Indemnification & Safety vs. Streaming Speed:** Enterprise platforms legally indemnify customers against copyright claims and must block CSAM, NSFW, and unauthorized IP/celebrity likenesses while embedding tamper-evident C2PA provenance and invisible watermarks. Yet users expect live visual feedback in under a second—creating a tight race between progressive preview streaming and fail-closed safety guarantees.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Interactive Image Generation & Editing:** Support text-to-image, masked inpainting/outpainting (Generative Fill), aspect-ratio control, reference image guidance (ControlNet/IP-Adapter), and tenant-scoped custom brand LoRAs.
2. **Progressive Low-Res Preview Streaming:** Stream intermediate denoising previews over SSE/WebSocket as the image resolves, dropping perceived Time-to-First-Preview (TTFP) below `800ms`.
3. **Multi-Tier Prompt, Latent & Semantic Caching:** Eliminate redundant GPU work via exact deterministic caching, intermediate denoising latent prefix reuse, and semantic stock/template caching.
4. **Asynchronous Batch & Heavy Media Rendering:** Queue and execute high-compute jobs—4K super-resolution upscaling, multi-variant ad campaigns, and 5–10s video diffusion—without degrading interactive traffic.
5. **End-to-End Safety, IP Indemnification & Provenance:** Enforce pre-generation prompt/IP filtering, in-flight preview safety checks, post-generation NSFW/CSAM moderation, cryptographic C2PA Content Credentials, and imperceptible SynthID-style watermarking.
6. **Credit Metering & Cost-Aware Model Routing:** Enforce per-user generative credit budgets atomically and route requests across fast distilled (4-step) vs. high-fidelity (30-step) models based on intent and tier.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Scale** | **100M+ image generations/day** (~1,160 avg, ~3,500 peak req/s) + **2M async video/4K batch jobs/day**. |
| **Interactive Latency** | Exact cache hit: `< 80ms` p95; **TTFP (first preview): `< 800ms` p95**; Final 1024×1024 image: `< 3.0s` p95 (`< 6.0s` p99). |
| **Batch Render Latency** | 4K upscale: `< 15s` p95; 5s 1080p video diffusion: `< 90s` p95 (async with webhook/poll). |
| **Availability** | **99.95%** for Interactive Generation & Streaming; **99.99%** for CDN Media Delivery; durable queue for Batch Jobs. |
| **Consistency Model** | **Strong consistency** for credit holds/settlements and safety blocklists; **eventual consistency (`< 2s`)** for semantic/latent cache writes. |
| **Safety & Provenance** | **Fail-closed** safety (zero unscreened or unwatermarked final assets served); 100% C2PA signed manifests on every export. |
| **Tenant Isolation** | Enterprise brand LoRAs encrypted at rest & isolated in execution; zero cross-tenant prompt/latent cache leakage. |

### Out of Scope
- Foundation model pre-training, licensed dataset ingestion, and legal copyright auditing of training corpora.
- Client-side desktop/web Photoshop canvas layer compositing and brush rendering engines.
- Multi-minute cinema video editing timelines and non-generative audio/SFX mixing suites.

---

## 3. Back-of-the-Envelope Estimations

Assume **Adobe Firefly / Meta Imagine** scale: **100M image requests/day** (70M standard 30-step interactive, 20M fast 4-step drafts, 10M 4K upscales) plus **2M short-form 5s 1080p video renders/day**. Multi-tier caching absorbs **15%** of image requests completely (exact/template hits) and saves **40%** of denoising steps on another **20%** via latent prefix hits (~23% total image GPU compute reduction).

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Image Request QPS** | 100M / 86,400s (3× diurnal + launch spike) | **~1,157 avg / ~3,500 peak QPS** |
| **Batch Video QPS** | 2M / 86,400s (3× peak) | **~23 avg / ~70 peak QPS** |
| **30-Step DiT Cost (H100)** | 12B FP8 DiT, batch=4: 3.6s wall / 4 imgs | **~0.90 H100 GPU-sec / img** |
| **4-Step Distilled (H100)** | LCM/Turbo FP8, batch=4: 0.6s wall / 4 imgs | **~0.15 H100 GPU-sec / img** |
| **5s 1080p Video (H100)** | Video DiT, 8-GPU sequence parallel (~6s wall) | **~48 H100 GPU-sec / video** |
| **Daily GPU-Seconds (Net)** | Img (54M×0.9 + 17M×0.15 + 10M×1.2) + Vid (2M×48) | **~159M H100-sec/day** |
| **GPU Fleet Size** | Avg: 159M / 86,400 (~1,840 H100s); 3× Peak + N+1 | **~5,200 H100s** *(~2,600 B200s)* |
| **Unit GPU Economics** | Blended owned/reserved H100 @ `$2.50/hr` | **0.06¢/30-step, 0.01¢/draft, 3.3¢/vid** |
| **Daily GPU COGS** | 159M GPU-sec × `$0.000694/sec` | **~$110K/day (~$40M/year)** |
| **Generated Media Storage** | 85M new imgs × 1.5 MB (15% user-saved perm) | **127 TB/day ephemeral; ~7 PB/yr saved** |
| **Latent Prefix Cache** | 10M hot `[16,128,128]` FP16 latents × 512 KB | **~5 TB** (fits in distributed NVMe/RAM) |
| **Preview + CDN Egress** | 2.8K peak × 105 KB previews + 4× CDN reads | **~2.4 Gbps SSE; ~120 Gbps CDN** |

### Architectural Implications
- **Every 10% Compute Reduction Saves ~$4M/Year:** At `$40M/yr` in pure GPU COGS, multi-tier caching (exact + latent prefix) and 4-step distillation routing are not micro-optimizations—they are existential gross-margin levers.
- **512 KB Latents Make Intermediate Caching Viable:** Unlike raw 4K RGB bitmaps (25+ MB), a 1024×1024 DiT latent tensor is only **512 KB** in FP16. Storing 10M hot intermediate latents takes just **5 TB** across an NVMe-backed cache cluster and transfers over 100 Gbps NICs in `< 1ms`.
- **Interactive vs. Batch Isolation is Non-Negotiable:** Video diffusion accounts for **60% of total GPU-seconds** (`96M / 159M`) despite being only **2% of request volume**. Mixing 48-GPU-second video jobs onto the same queues as 0.9-GPU-second Photoshop fills will cause catastrophic head-of-line blocking unless GPU pools are physically isolated with controlled overflow.

---

## 4. Core Entities & Data Model

The data model separates **hot mutable control state** (jobs, credits, safety rules), **high-speed cache & tensor artifacts** (exact keys, latent tensors, embeddings), and **immutable rendered media & provenance records**.

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Jobs, Credit Ledger, LoRA Registry, Safety Audit** | **Sharded PostgreSQL / CockroachDB** | ACID invariants for credit accounting, idempotency keys, and tenant RBAC; append-only audit compliance. |
| **Credit Fast-Path Holds, L1 Exact Cache, Pool State** | **Redis Cluster** | Sub-millisecond atomic Lua scripts for credit reservation (`Reserve/Release`) and L1 exact cache metadata lookup. |
| **L2 Intermediate Latent Prefix Store** | **Distributed NVMe Tensor Store (Aerospike / Local NVMe + RDMA)** | High-throughput 512 KB binary blob reads (`< 2ms` p99) with LRU eviction; far cheaper than pure DRAM for 5–20 TB. |
| **L3 Semantic Prompt Cache** | **Qdrant / Milvus (HNSW Vector DB)** | Sub-15ms ANN cosine search over 768-dim CLIP/text embeddings partitioned by `(model_ver, aspect_ratio, tenant_scope)`. |
| **Rendered Media, C2PA Manifests, Checkpoints & LoRAs** | **Object Storage (S3/GCS) + Multi-CDN** | 11-nines durability, 30-day lifecycle TTL on unsaved drafts, byte-range streaming for LoRA weight prefetching. |
| **Async Batch & Audit Event Bus** | **Kafka (Priority Topics)** | Durable buffering for 4K/video batch renders, billing ledger ingestion, and CSAM/safety compliance pipelines. |

### Concrete Schema Outline

```sql
-- 1. Generation Jobs (Sharded by tenant_id)
CREATE TABLE generation_jobs (
  tenant_id         UUID         NOT NULL,
  job_id            UUID         NOT NULL,
  user_id           UUID         NOT NULL,
  idempotency_key   VARCHAR(128) NOT NULL,
  priority_tier     VARCHAR(16)  NOT NULL, -- INTERACTIVE | BATCH_4K | BATCH_VIDEO
  model_id          VARCHAR(64)  NOT NULL, -- e.g., firefly-dit-v3 | lcm-turbo-v3
  lora_id           UUID,                  -- Nullable tenant custom adapter
  shape_bucket      VARCHAR(32)  NOT NULL, -- e.g., "1024x1024:fp8"
  status            VARCHAR(20)  NOT NULL, -- QUEUED|RUNNING|SUCCEEDED|BLOCKED|FAILED
  cache_tier_hit    VARCHAR(16),           -- NONE|L1_EXACT|L2_LATENT|L3_SEMANTIC
  credits_reserved  INT          NOT NULL,
  credits_charged   INT          NOT NULL DEFAULT 0,
  safety_verdict    VARCHAR(24),           -- PASS|BLOCK_PRE|BLOCK_LATENT|BLOCK_POST
  asset_uri         TEXT,                  -- S3 URI of C2PA-signed final asset
  c2pa_manifest_sha CHAR(64),
  created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
  PRIMARY KEY (tenant_id, job_id),
  UNIQUE (tenant_id, idempotency_key)
);

-- 2. Immutable Credit Ledger (Double-entry style metering)
CREATE TABLE credit_ledger (
  tenant_id     UUID        NOT NULL,
  entry_id      UUID        NOT NULL,
  job_id        UUID        NOT NULL,
  entry_type    VARCHAR(16) NOT NULL, -- RESERVE | CAPTURE | REFUND | TOPUP
  delta_credits INT         NOT NULL,
  created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (tenant_id, entry_id)
);

-- 3. Enterprise Custom LoRA Registry (Tenant-scoped adapters)
CREATE TABLE lora_adapters (
  tenant_id       UUID        NOT NULL,
  lora_id         UUID        NOT NULL,
  base_model_id   VARCHAR(64) NOT NULL, -- Must match pinned GPU base weights
  rank            SMALLINT    NOT NULL, -- e.g., 16, 32, 64 (determines VRAM slab)
  weights_s3_uri  TEXT        NOT NULL, -- KMS-encrypted safetensors (~150 MB)
  kms_key_id      VARCHAR(128) NOT NULL,
  sha256_digest   CHAR(64)    NOT NULL,
  PRIMARY KEY (tenant_id, lora_id)
);
```

**Cache Key Layout (Redis & NVMe Tensor Store):**
```text
L1 Exact:  "l1:{scope}:{ver}:{w}x{h}:{sha256(norm_prompt+params+seed)}"
           -> { asset_url, c2pa_sha, watermark_id, safety_verdict }
L2 Latent: "l2:{scope}:{ver}:{w}x{h}:{sha256(prefix_norm+seed)}:s{t}"
           -> 512 KB FP16 tensor z_t (NVMe Tensor Store, TTL 24h)
L3 Vector: Qdrant collection per (model_ver, aspect_ratio)
           -> embedding(prompt) -> Top-K verified template variant pool
```
*(Notice `{scope}`: public consumer requests use `public`; enterprise accounts with custom LoRAs or zero-retention compliance use `tenant:{id}` so cross-tenant data leakage is structurally impossible.)*

---

## 5. API & System Interface Contract

All requests carry `Authorization: Bearer <JWT>` (embedding `tenant_id`, `plan_tier`, and compliance flags) and an `Idempotency-Key` header on writes.

### 1. Interactive Image Generation / Generative Fill (SSE Streaming)
```http
POST /v1/images:generate
Idempotency-Key: gen_ps_u882_9f1a3c
Accept: text/event-stream
```
**Request:**
```json
{
  "prompt": "editorial product photo of matte ceramic coffee mug on oak table, morning light",
  "negative_prompt": "blurry, watermark, text",
  "mode": "INPAINT",
  "quality_tier": "AUTO",
  "resolution": { "width": 1024, "height": 1024 },
  "seed": 421988,
  "lora_id": "lora_brand_acme_v2",
  "source_image_uri": "s3://canvas-tmp/u882/crop_1024.webp",
  "mask_uri": "s3://canvas-tmp/u882/mask_1024.png",
  "stream_previews": true
}
```
**SSE Stream Response (`200 OK`, `Content-Type: text/event-stream`):**
```text
event: job_accepted
data: {"job_id":"job_91a","model":"firefly-dit-v3","credits_reserved":2}

event: preview_frame
data: {"step":4,"total":28,"ms":540,"webp_b64":"UklGR...","w":256,"h":256}

event: preview_frame
data: {"step":12,"total":28,"ms":1280,"webp_b64":"UklGR...","w":256,"h":256}

event: final_asset
data: {"job_id":"job_91a","url":"https://cdn.example/a/91a.webp?sig=...",
       "c2pa_verified":true,"cache_hit":"L2_LATENT","ms":2410}
```
*(If post-gen or latent safety trips, the stream immediately emits `event: safety_blocked` with `{"reason":"IP_POLICY","credits_refunded":2}` and closes.)*

### 2. Async Batch Render (4K Upscale / Short Video / Multi-Variant Campaign)
```http
POST /v1/media:render-batch
Idempotency-Key: batch_vid_4419
```
**Request:**
```json
{
  "job_type": "IMAGE_TO_VIDEO_1080P",
  "source_asset_id": "asset_91a",
  "motion_prompt": "slow camera dolly in, subtle steam rising from mug",
  "duration_sec": 5,
  "fps": 24,
  "webhook_url": "https://api.customer.com/hooks/render-done"
}
```
**Response (`202 Accepted`):**
```json
{
  "job_id": "job_vid_7782",
  "status": "QUEUED",
  "estimated_wait_sec": 42,
  "credits_reserved": 25,
  "poll_url": "/v1/jobs/job_vid_7782"
}
```

### 3. Provenance & C2PA Verification API
```http
POST /v1/provenance:verify
```
Accepts an uploaded image/video or `asset_id`; extracts and verifies the cryptographic C2PA JUMBF signature chain and runs the invisible watermark detector, returning `{ "c2pa_valid": true, "watermark_detected": true, "model_version": "firefly-dit-v3", "created_at": "..." }`.

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline separates the **Stateless Orchestration & Guardrail Plane** (CPU) from **Tiered GPU Inference Pools** (H100/B200) and **Post-Processing / Provenance Delivery**.

```text
  [Creative Cloud / Web Client] <====== SSE / WebSocket Previews ======+
                |                                                      |
                v                                                      |
   +-------------------------+                                         |
   | Edge Gateway & Auth     | (JWT, Idempotency, Rate Limit)          |
   +------------+------------+                                         |
                v                                                      |
   +-------------------------+      +-------------------------------+  |
   | Credit Gate & Pre-Gen   +----->| Redis Credit Hold + PG Ledger |  |
   | Safety / IP Guard (CPU) |      +-------------------------------+  |
   +------------+------------+                                         |
                v                                                      |
   +-------------------------+      +-------------------------------+  |
   | Multi-Tier Cache Lookup +----->| L1 Exact (Redis)              |  |
   | & Cost-Aware Router     |      | L2 Latent Prefix (NVMe Store) |  |
   +-----+------------+------+      | L3 Semantic (Vector DB)       |  |
         |            |             +-------------------------------+  |
 (Cache Hit)     (Cache Miss / L2 Partial Hit)                         |
         |            v                                                |
         |   +------------------------------------+                    |
         |   | Priority GPU Scheduler             |                    |
         |   | (Shape Buckets + Micro-Batcher)    |                    |
         |   +--------+------------------+--------+                    |
         |            |                  | (Kafka Async)               |
         |            v                  v                             |
         |   +-----------------+  +--------------------+               |
         |   | Interactive GPU |  | Batch GPU Pool     |               |
         |   | Pool (Pinned    |  | (4K Upscale, Video |               |
         |   | DiT + S-LoRA)   |  |  Spot/Preemptible) |               |
         |   +---+--------+----+  +---------+----------+               |
         |       |        |                 |                          |
         |  (TAESD 256px  | (Full VAE       |                          |
         |   + Latent     |  Final Frame)   |                          |
         |   Guard)       v                 v                          |
         |       |   +-----------------------------+                   |
         |       +-->| Post-Gen Safety Gate        |                   |
         |    (SSE)  | (NSFW/CSAM/PDQ Hash)        |                   |
         |           +--------------+--------------+                   |
         |                          v                                  |
         |           +-----------------------------+                   |
         |           | C2PA Signer (HSM Cert) +    |                   |
         |           | Invisible Watermark Embedder|                   |
         |           +--------------+--------------+                   |
         |                          v                                  |
         +-----------------> [S3 + Multi-CDN] -------------------------+
```

### Interactive Render Path Walkthrough (Write Path)
1. **Admission & Credit Hold:** The API Gateway validates auth and idempotency. The **Credit Gate** executes an atomic Redis Lua reservation (`RESERVE` 2 credits for standard, 0.5 for distilled draft) backed by an async write to the Postgres `credit_ledger`.
2. **Pre-Gen Safety & Prompt Normalization:** A lightweight CPU/small-GPU guardrail screens the prompt for CSAM, self-harm, hate speech, and protected third-party IP/celebrity names (`< 25ms`), then normalizes whitespace, casing, and canonical token order.
3. **Multi-Tier Cache & Model Routing:** The **Cache Lookup** checks L1 Exact (Redis), then L2 Latent Prefix (NVMe Tensor Store), then L3 Semantic (Vector DB, if `seed` is unset and template mode is enabled). On a miss or L2 partial hit, the **Cost-Aware Router** chooses between the 4-step distilled model and the 30-step DiT.
4. **Priority Shape-Bucketed Dispatch:** The request enters the **Interactive GPU Scheduler**, which groups it into a matching `(model_ver, resolution, aspect_ratio)` micro-batch (max wait `25ms`) and routes it with locality affinity to a GPU pod already caching the requested `lora_id`.
5. **Denoising + Progressive Preview Streaming:** The GPU pod runs DiT steps (starting from cached `z_t` if L2 hit, else Gaussian noise `z_0`). At steps `4` and `12`, a parallel CUDA stream runs a **Tiny-VAE (TAESD)** decoder (`< 4ms`) + latent safety probe (`< 2ms`) and pushes low-res WebP frames over SSE to the client.
6. **Post-Gen Safety, Provenance & Settlement:** After the full VAE decode, the **Post-Gen Safety Gate** runs pixel-level NSFW/CSAM classifiers and perceptual hashing (`< 45ms`). Passing assets receive an invisible frequency/latent watermark and a cryptographically signed **C2PA JUMBF manifest**, are uploaded to S3/CDN, and trigger `CAPTURE` on the held credits (or `REFUND` if blocked).

### Cache-Hit & Batch Read Path Walkthrough
1. **L1 Exact / L3 Template Hit:** When a deterministic `(norm_prompt, seed, model_ver, params)` matches in Redis (e.g., an Adobe Express template button or repeated API call), the system skips GPU scheduling entirely, verifies safety policy version freshness, mints a short-lived signed CDN URL, and returns in `< 80ms` p95.
2. **Async Batch Jobs (4K / Video):** Heavy requests publish to partitioned Kafka topics (`render.batch.4k`, `render.batch.video`). Workers on the **Batch GPU Pool** (mostly spot/preemptible H100s) pull jobs, checkpoint intermediate denoising latents every 10 steps to NVMe/S3 for preemption resilience, finalize through the exact same Safety + C2PA pipeline, and fire the customer's webhook.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline diagram works cleanly at low concurrency, but at 3,500 req/s on $40M/yr of GPUs, five brutal engineering walls appear. Let's solve each one systematically.

---

### Deep Dive 1: Interactive vs. Batch Priority GPU Orchestration, Dynamic Micro-Batching & LoRA Hot-Swapping

#### The Bottleneck & Failure Scenario
Three GPU-level pathologies wreck naive diffusion serving clusters:
1. **Head-of-Line Blocking:** A 5-second video job consumes 48 GPU-seconds. If queued alongside interactive Generative Fill (`< 3s` SLO), interactive p99 explodes to 30+ seconds.
2. **Tensor Shape Fragmentation:** Unlike LLM decode (which batches arbitrary sequence lengths via PagedAttention), DiT image batches require identical spatial latent dimensions `(H, W)`. Naively padding a `16:9` banner and a `1:1` square into one batch wastes 35–50% of tensor-core FLOPs and triggers VRAM fragmentation.
3. **Checkpoint & LoRA Cold-Start Thrashing:** Loading a 24 GB base DiT checkpoint from S3 takes ~20s. Even worse, enterprise customers upload **50,000+ custom brand LoRAs** (~150 MB each = 7.5 TB total—far larger than an 80 GB H100). Swapping weights naively pauses the GPU and stalls every concurrent user on that node.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Static Per-Model / Per-LoRA GPU Silos** | Zero cold starts; predictable latency. | Massive GPU stranding (idle pools per model/brand); impossible for 50K LoRAs. | Tiny fixed model set (<3 models, no custom LoRAs). |
| **B. Unified FIFO Queue + On-Demand Model Swapping** | Simple scheduler code. | 20s cold starts; video jobs starve interactive fills; padding wastes GPU FLOPs. | Offline research clusters only. |
| **C. Priority GPU Pools + Shape-Bucketed Micro-Batching + Pinned Base Weights w/ S-LoRA Hot-Swapping** | `< 3s` interactive p95; >80% GPU utilization; `< 15ms` LoRA swap via async PCIe prefetch; zero base-model cold starts. | Complex locality-aware routing and custom segmented-gather CUDA kernels. | **Chosen Approach** (Production GenAI Media Infrastructure). |

#### Concrete Mechanics
1. **Priority Pool Partitioning with Controlled Borrowing:** Maintain two logical GPU pools:
   - **Interactive Pool (Reserved H100/B200s):** Strictly pinned base model replicas (`firefly-dit-v3`, `lcm-turbo-v3`). Never accepts video jobs.
   - **Batch Pool (Spot/Preemptible + Elastic Overflow):** Runs 4K upscalers and video diffusion. During interactive traffic spikes (e.g., product launch), an autoscaler drains batch workers cleanly at step boundaries (or runs elastic warm standbys) to absorb interactive overflow—never the reverse.
2. **Shape-Bucketed Dynamic Micro-Batching:** The scheduler maintains separate in-memory queues keyed by `(model_ver, resolution_bucket, step_bucket)`—for example `(dit-v3, 1024x1024, 28steps)` and `(dit-v3, 1344x768, 28steps)`. A micro-batch flushes as soon as **either** `batch_size == max_batch (4 or 8)` **or** `wait_timer == 25ms` expires, bounding queueing delay strictly under 25ms while capturing ~3× throughput gain at peak load.
3. **Pinned Base Weights + S-LoRA Multi-Adapter Hot-Swapping:**
   - Base DiT weights stay **permanently pinned** in HBM3 VRAM (`~12–16 GB` in FP8).
   - A dedicated **LoRA VRAM Slab** (`~16 GB`) holds ~100 hot LoRA adapters per GPU, backed by a **Host DRAM LRU tier** (`~256 GB` -> ~1,700 LoRAs) and **Local NVMe** (`~4 TB` -> ~26,000 LoRAs).
   - Using **S-LoRA / Punica segmented-gather CUDA kernels**, a single micro-batch of 4 images can execute **4 different enterprise LoRAs simultaneously** against the same pinned base DiT weights (`Y = XW_base + X(A_i B_i)` per item `i`)!
   - **Consistent-Hash Locality Routing:** The scheduler uses bounded-load consistent hashing on `lora_id` to steer requests to GPU nodes that already hold that LoRA in VRAM/DRAM; on a VRAM miss, DMA prefetch streams the 150 MB LoRA over PCIe Gen5 (`~50 GB/s`) in **`~3–5ms`** overlapped with text encoding.

```text
[Incoming Interactive Reqs]
            |
            v
+--------------------------------------------------------+
| Shape-Bucketed Micro-Batcher (Flush: size=4 OR t=25ms) |
|  Bucket A: (dit-v3, 1024x1024) -> [r1, r2, r3, r4]     |
|  Bucket B: (dit-v3, 1344x768)  -> [r5, r6]             |
|  Bucket C: (turbo-4, 1024x1024)-> [r7, r8, r9, r10]    |
+---------------------------+----------------------------+
                            | Consistent-Hash Affinity (lora_id)
                            v
+--------------------------------------------------------+
| H100 80GB VRAM Layout (Zero Base Cold-Starts!)         |
| +--------------------+  +---------------------------+  |
| | Pinned FP8 Base    |  | LoRA LRU Slab (16 GB)     |  |
| | DiT + VAE + TAESD  |  | [BrandA][BrandB][BrandC]  |  |
| | (~18 GB static)    |  | <-- 3ms PCIe DMA prefetch |  |
| +--------------------+  +---------------------------+  |
| +---------------------------------------------------+  |
| | Batch Activations + KV/Latent Workspace (~46 GB)  |  |
| +---------------------------------------------------+  |
+--------------------------------------------------------+
```

---

### Deep Dive 2: Multi-Tier Prompt, Intermediate Latent Prefix & Semantic Caching

#### The Bottleneck & Failure Scenario
In real creative workloads, massive compute redundancy hides behind slight prompt variations:
- Millions of users click the exact same starter prompt or Adobe Express template (`"minimalist skincare bottle on marble pedestal"`).
- A designer iteratively refines a single composition 8 times in 2 minutes: changing `"golden hour sunset"` -> `"moody studio lighting"` -> `"add soft shadows"`, keeping the exact same seed, mask, and base subject.
- Standard exact-match caching misses on *every single iterative tweak*, forcing 30 full denoising steps from pure noise every time. Yet naive semantic caching that returns someone else's finished pixel image feels broken and uncreative when a user expects a fresh generation.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. L1 Exact Match Only** | 100% faithful; zero visual artifacts; `< 80ms`. | Low hit rate (~5–8%); misses all iterative edits and near-duplicate prompts. | Baseline only. |
| **B. Direct Semantic Image Reuse (Cosine > 0.94)** | High hit rate (20–30%). | Poor UX for pro creators (returns identical/stale image); breaks creative agency; risky on nuance ("cat *not* dog"). | Free-tier stock/template galleries only. |
| **C. 3-Tier Cascade: L1 Exact + L2 Intermediate Latent Prefix Cache + L3 Diversity-Pooled Semantic Cache** | Preserves fresh pixel uniqueness on edits; cuts 33–50% of GPU steps on L2 hits; safe template reuse on L3. | Requires careful step-horizon tuning (`t_branch`) and tenant-scoped cache partitioning. | **Chosen Approach**. |

#### Concrete Mechanics
1. **L1 Exact Deterministic Cache (Redis -> S3/CDN):**
   - Key: `sha256(tenant_scope, model_ver, w, h, canonical_prompt, neg_prompt, seed, guidance_scale, lora_id)`.
   - Canonicalization strips redundant spaces, normalizes Unicode, and sorts unordered style tags (`--style` flags) without changing word order in the main clause.
   - Instant `< 80ms` hit; `0` GPU cost.
2. **L2 Intermediate Denoising Latent Prefix Cache (The GenAI Secret Weapon):**
   - Diffusion builds global layout/geometry in **early steps (`0..10`)** and fine texture/lighting/details in **late steps (`11..28`)** (NIRVANA / DeepCache insight).
   - When a prompt runs with a deterministic or session-locked seed (or matches a high-frequency layout prefix / ControlNet structure map), we asynchronously persist the intermediate FP16 latent `z_t` at step `t = 10` (512 KB) to the **NVMe Tensor Store**.
   - When a subsequent request arrives whose CLIP text embedding is within cosine similarity `0.88–0.96` (or shares the same `(session_id, seed, subject_prefix)` during iterative refinement), we **skip steps `1..10`**, inject cached `z_10` directly onto the GPU, and denoise only steps `11..28` conditioned on the *new* prompt!
   - **Result:** Cuts **35% of GPU compute** and **~1.0s of latency** while producing a **genuinely new, prompt-faithful final image**! Adaptive `t_branch` scales with similarity (`sim 0.95 -> t=12`, `sim 0.88 -> t=6`; never reuse if negation/subject tokens flip).
3. **L3 Semantic Template Cache with Diversity Pools (Qdrant):**
   - Strictly enabled for **explicitly cacheable surfaces** (starter galleries, stock-remix prompts, `allow_semantic_cache=true`, `seed=random`, public scope only).
   - Instead of returning 1 static image per cluster, each vector cluster maintains a **Diversity Pool of `K=4..8` pre-verified variants** and serves an unseen variant per user (`user_seen_bloom_filter`)—preventing repetitive UX while saving 100% of GPU compute.

```text
[Normalized Prompt + Embedding]
         |
         +--> [L1 Exact Cache (Redis)] --Hit (8%)--> [Signed CDN URL (<80ms)]
         |
         +--> [L3 Semantic Pool (Template/No-Seed)] --Hit (7%)--> [Variant #k]
         |
         +--> [L2 Latent Prefix Store (NVMe, 512KB z_t)]
                  |
        +---------+---------+
        | L2 Hit (20%)      | Miss (65%)
        v                   v
  [Load z_10 to GPU]   [Sample Noise z_0]
        |                   |
        | (Skip steps 1-10) | (Steps 1-10 -> async write z_10 to NVMe)
        +---------+---------+
                  v
       [Denoise Steps 11..28 w/ New Prompt Conditioning]
                  |
                  v
       [Fresh Unique Final Image (35% less GPU-sec!)]
```

---

### Deep Dive 3: Progressive Low-Res Preview Streaming & Perceived Latency (`< 800ms`)

#### The Bottleneck & Failure Scenario
Even with FP8 optimization, a 28-step high-resolution DiT image takes **2.4–3.2 seconds** end-to-end. Inside Photoshop or Figma, staring at a blank progress bar for 3 seconds feels sluggish and interrupts creative flow. However, streaming live denoising previews introduces two dangerous traps:
1. **VAE Decode Overhead:** The full high-fidelity VAE decoder takes **~250–350ms** per image. Running it at steps 4, 8, 12, and 28 adds over **1 full second** of GPU latency and slows down total completion!
2. **The Unsafe Preview Flash Bug:** If you stream step-4 and step-12 previews straight to the user's screen *before* the post-generation NSFW/CSAM safety classifier runs at step 28, an adversarial prompt that slipped past text filtering will flash explicit or illegal imagery on screen for 1.5 seconds before getting blocked—a severe trust & legal failure.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Blocking Wait (Final Image Only)** | Simple; zero preview safety risk. | 3s blank spinner; terrible interactive feel. | Batch / headless APIs only. |
| **B. Full VAE Decode Every N Steps** | Crisp previews. | +1s GPU overhead; destroys throughput; still leaks unsafe previews if unscreened. | Never at scale. |
| **C. Tiny-VAE (TAESD) + Latent-Space Safety Probe + Parallel CUDA Stream SSE** | `< 4ms` preview decode; `< 2ms` latent safety gate; `< 800ms` TTFP; zero main-path slowdown. | Slight softness in early 256px previews (actually ideal as "resolving" UX!). | **Chosen Approach**. |

#### Concrete Mechanics
1. **Tiny-VAE (TAESD) on an Async CUDA Stream:** Instead of invoking the 300ms full VAE, we keep a distilled **Tiny AutoEncoder (~5 MB VRAM)** pinned alongside the DiT. At checkpoint steps `t = 4` and `t = 12`, we compute the single-step predicted clean latent `z_0_hat` (free byproduct of Euler/Flow-Matching prediction!) and copy the 512 KB tensor to a **secondary CUDA stream**, decoding a `256×256` RGB preview in **`~3.5ms`** while the main CUDA stream continues step `5` uninterrupted.
2. **In-Flight Latent Safety Probe (Pre-Preview Gate):** Before emitting any preview frame to SSE, a tiny 2-layer MLP/ConvNet **Latent Safety Classifier** evaluates `z_0_hat` directly in latent space (`~1.5ms`, zero pixel decode needed!).
   - If `p(unsafe) > 0.75` (high confidence violation): **abort the remaining denoising steps immediately** (saving 70% wasted GPU compute!), drop the preview, and return `safety_blocked`.
   - If `0.25 < p(unsafe) <= 0.75` (borderline): **suppress the preview frame** (keep client spinner) and defer the final verdict to the full post-gen pixel classifier at step 28.
   - If `p(unsafe) <= 0.25`: WebP-encode on CPU (`~3ms`, ~30 KB) and push over SSE.
3. **Perceived Latency Budget Timeline:**

```text
t=0ms      120ms    540ms              1280ms             2450ms
 |----------|--------|------------------|------------------|
 [Auth+Hold |Step 1-4| Step 5-12        | Step 13-28 + VAE |
  +PreGuard |+TAESD  | +TAESD           | +PostSafety+C2PA |
  +BatchQ]  |+Probe  | +Probe           | +Watermark+CDN]  |
                     |                  |                  |
                     v                  v                  v
              [SSE Frame 1]      [SSE Frame 2]      [Final 1024px]
              (TTFP = 540ms!)    (Refined 256px)    (C2PA Signed)
```

---

### Deep Dive 4: End-to-End Safety, Copyright Indemnification & C2PA Provenance Watermarking

#### The Bottleneck & Failure Scenario
Adobe Firefly's market differentiator is **commercial safety and IP indemnification**: enterprise agencies must trust that generated ad assets contain no accidental Mickey Mouse logos, celebrity likenesses, NSFW artifacts, or unattributed deepfakes. Meanwhile, bad actors relentlessly probe systems with Unicode homoglyphs, multilingual jailbreaks, indirect descriptions (*"red plumber with M cap"*), and screenshot stripping of file metadata. All safety + provenance checks must execute within a strict **`< 150ms`** budget without creating an HSM signing bottleneck at 3,500 req/s.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Regex Blocklist + EXIF Metadata Tag** | Sub-millisecond; easy to maintain. | Trivially bypassed by synonyms/typos; EXIF stripped on first social media upload or screenshot. | Unacceptable for enterprise GenAI. |
| **B. Post-Gen Vision Classifier Only** | Catches visual IP/NSFW even from indirect prompts. | Wastes full GPU render on obvious jailbreaks; cannot prevent unsafe preview flashes. | Insufficient alone. |
| **C. 3-Stage Defense-in-Depth Safety + Dual Provenance (C2PA JUMBF + Invisible Latent/Pixel Watermark)** | Stops jailbreaks pre-GPU; catches emergent IP/NSFW post-GPU; provenance survives both metadata inspection AND screenshots. | ~90–140ms total overhead; requires HSM key hierarchy and continuous red-team calibration. | **Chosen Approach** (Adobe / Google / Meta standard). |

#### Concrete Mechanics
1. **Stage 1 — Pre-Generation Prompt & IP Guard (`< 25ms`):**
   - Multilingual transformer safety classifier + NER/Embedding matcher against a curated **Protected IP & Celebrity Vector Index** (trademarks, living public figures, copyrighted characters).
   - For Inpainting (`Generative Fill`), also scans the input reference image via perceptual hashing (PhotoDNA / PDQ) to block CSAM editing before touching a GPU.
2. **Stage 2 — In-Flight Latent Probe (`< 2ms`):** Described in Deep Dive 3—aborts obvious violations early and gates preview frames.
3. **Stage 3 — Post-Generation Multimodal Moderation (`< 45ms`):**
   - Runs an ensemble of **NSFW, CSAM, Violence, and Visual Trademark/Face-Similarity classifiers** on the decoded pixels (batched on dedicated L4/T4 inference nodes so H100s stay dedicated to DiT!).
   - **Fail-Closed Guarantee:** If the post-gen safety service times out or errors, the asset is **never** written to public CDN—it is quarantined, the job returns `503`, and the user's credits are refunded.
4. **Stage 4 — Dual Provenance (C2PA + Invisible Watermark, `< 30ms`):**
   - **Why BOTH are mandatory:** Cryptographic **C2PA Content Credentials** (embedded in the PNG/WebP/MP4 JUMBF box) provide publicly verifiable chain-of-custody (*who signed it, which model version, exact timestamp, edit history*)—but a simple screenshot strips JUMBF headers. An **Invisible Watermark** (SynthID / Tree-Ring / frequency-domain spread-spectrum payload embedded during VAE decode or post-processing) survives screenshots, JPEG re-compression, 30% cropping, and color grading—linking the image back to our provenance verification API!
   - **Scaling C2PA Signing to 3,500 TPS:** Never call a central Cloud HSM per image (HSMs cap out at ~100–500 signs/sec and add 40ms RTT). Instead, use a **3-tier PKI hierarchy**: Offline Root CA -> Cloud HSM Intermediate CA -> **Short-Lived Regional Ephemeral Signer Certs** (rotated every 4 hours, held in Nitro/TEE enclave memory on signer pods). Each pod performs ECDSA P-256 JUMBF signing locally in **`< 1.5ms`**.

```text
[Prompt] -> [1. Pre-Gen Guard: Toxicity + IP/Celebrity Index (<25ms)]
                   | (Pass)
                   v
            [2. DiT GPU + Latent Safety Probe (<2ms per preview)]
                   | (Final Pixels)
                   v
            [3. Post-Gen Ensemble: NSFW + CSAM(PDQ) + Visual IP (<45ms)]
                   | (Pass; Fail-Closed on Error!)
                   v
            [4. Invisible Watermark (Survives Crop/Screenshot, ~15ms)]
                   |
                   v
            [5. C2PA JUMBF Signer (Regional TEE Ephemeral Cert, ~2ms)]
                   |
                   v
            [Signed Asset -> S3 + Multi-CDN + Immutable Audit Log]
```

---

### Deep Dive 5: Credit Metering, Quota Fairness & Cost-Aware Model Distillation Routing

#### The Bottleneck & Failure Scenario
Compute costs across media modalities span **two orders of magnitude**:
- 4-step distilled draft image: **`0.15 GPU-sec` (`$0.0001`, 0.5 credits)**
- 30-step high-fidelity DiT image: **`0.90 GPU-sec` (`$0.0006`, 2 credits)**
- 5-second 1080p video diffusion: **`48.0 GPU-sec` (`$0.033`, 25 credits)**

Two failures break business economics if left unsolved:
1. **Race Conditions & Unfair Billing:** A bot fires 50 concurrent video requests on an account with 25 credits left. Naive `SELECT balance` -> `UPDATE balance` races allow negative balances (free GPU burn). Conversely, deducting credits *before* rendering without atomic refund steals user credits when a GPU crashes or an over-cautious safety filter falsely triggers.
2. **Over-Provisioning Quality on Drafts:** Roughly **60–70% of user generations in interactive tools are exploratory drafts** (*"let me see if this composition works"*) that users immediately discard. Running a 30-step 12B DiT on every exploratory keystroke burns `$15M+/yr` unnecessarily.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Always-30-Step Model + Async Post-Hoc Billing** | Highest single-shot quality; low write latency. | Bots drain tens of thousands of GPU-seconds before billing catches up; massive COGS waste on drafts. | Internal prototypes only. |
| **B. Strict Synchronous SQL Lock per Request** | Zero overdrafts. | DB lock contention on heavy enterprise orgs sharing a pooled credit wallet (500 designers hitting 1 row!). | Small single-user apps. |
| **C. Redis Lua Atomic Hold + Sharded Org Buckets + Cost-Aware Distillation Router** | Sub-2ms race-free credit holds; supports 500-seat enterprise orgs; cuts GPU COGS 35–45% via automatic 4-step routing. | Requires TTL expiry reaper for crashed jobs and careful routing calibration. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Two-Phase Atomic Credit Metering (`Reserve -> Capture | Refund`):**
   - **Fast-Path Reservation:** A single Redis Lua script atomically checks `available >= cost`, decrements `available`, increments `held`, and records `hold:{job_id}` with a `TTL = 180s` (or `600s` for batch video), returning success in `< 2ms`.
   - **Enterprise Hot-Wallet Sharding:** For mega-orgs with 5,000 seats sharing one credit pool, split the org's Redis balance across `N=16` local sub-buckets (`org:{id}:slot_{0..15}`) with periodic background rebalancing so a single Redis slot never becomes a hot key.
   - **Settlement & Reaper:** On `final_asset`, emit `CAPTURE` (clearing `held` and appending to the Postgres `credit_ledger`). On GPU crash, timeout, or `safety_blocked` (unless repeated abusive spam), emit `REFUND` immediately. A background reaper scans expired `hold:{job_id}` keys whose jobs never settled and reconciles against `generation_jobs`—guaranteeing **zero leaked holds and zero double-deductions**.
2. **Cost-Aware Model Distillation Router (`quality_tier = AUTO`):**
   - A fast CPU intent classifier (`< 5ms`) evaluates prompt complexity, user surface, and subscription tier:
     - **Route to 4-Step Distilled (`LCM / SDXL-Turbo / Firefly Fast`, 0.15 GPU-sec):** Rapid interactive ideation, multi-thumbnail grid exploration (generating 4 layout options at once!), free-tier users during peak congestion, or simple background fills.
     - **Route to 30-Step High-Fidelity DiT (`0.90 GPU-sec`):** Explicit typography/text rendering inside images (*"neon sign reading 'OPEN'"*—distilled models struggle with text), photorealistic human portraits/hands, enterprise custom brand LoRAs, or explicit `"Refine / Upscale"` clicks.
   - **Seamless Latent Handoff ("Draft-then-Refine"):** When a user generates 4 cheap 4-step drafts (`4 × 0.15s = 0.60 GPU-sec` total—cheaper than *one* 30-step image!) and clicks "Upscale / High-Res" on Favorite #2, we feed Draft #2's cached latent into the 30-step DiT at `t = 14` (SDEdit / img2img refinement), delivering full flagship fidelity in just **~0.45 GPU-sec**!

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **GPU Node Crash / NVLink XID Error Mid-Render** | Interactive user sees dead SSE stream; 80s video job loses all progress; held credits leaked. | **Interactive:** Orchestrator detects stream drop, auto-retries once on a healthy GPU pod (`Idempotency-Key` prevents double hold). **Video Batch:** Worker checkpoints FP16 latents to NVMe/S3 every 10 steps (`~12 MB`), resuming from the last checkpoint on a replacement spot GPU! |
| **Regional GPU Exhaustion / Viral Launch Spike** | Queue depth spirals; interactive latency hits 20s+; OOM crashes cascade. | **Graceful Degradation Ladder:** (1) Pause batch-to-interactive overflow & reclaim elastic batch GPUs -> (2) Auto-downgrade `AUTO` & free-tier requests to 4-step distilled model (**6× instant capacity boost!**) -> (3) Enable aggressive L3 semantic cache for stock templates -> (4) Return `429 Retry-After` for free tier while strictly protecting Paid Enterprise SLAs. |
| **Safety Classifier Outage / Timeout** | Either complete API outage OR (worse) unscreened NSFW/CSAM images leak to CDN. | **Strictly Fail-Closed**—never bypass safety! Maintain a warm **local ONNX lightweight fallback classifier** on GPU/post-proc nodes for degraded mode; if both fail, drop asset, return `503`, and immediately release credit holds. |
| **LoRA S3 Bucket Slowdown / Cold Miss Storm** | 150 MB LoRA downloads stall PCIe prefetch and choke micro-batches. | 3-tier adapter cache (`HBM3 VRAM -> Host DRAM -> Local NVMe SSD`) absorbs >99% of fetches; consistent-hash routing pins each tenant's LoRA to 2 warm replicas; circuit breaker sheds cold LoRA fetches past 500ms timeout rather than stalling other batch items. |
| **Redis Cache / Credit Cluster Partition** | Credit checks fail; L1 exact cache misses spike GPU load by +15%. | L1 cache miss fails open smoothly to GPU/L2; Credit Gate falls back to **Postgres sharded ledger** for paid enterprise orgs (with slightly higher 20ms latency) and local token-bucket caps for free tier until Redis heals. |

### Resiliency Patterns
- **Bulkhead Isolation:** Physically separate Interactive GPU clusters, Batch Video/4K clusters, and Post-Gen Safety CPU/L4 clusters so a video backlog or safety spike never steals H100 cycles from live Photoshop users.
- **Poison-Pill Dead-Letter Queues (DLQs):** Malformed masks, corrupt 16-bit TIFF inputs, or CUDA NaN outputs fail fast (max 2 retries) and route to a DLQ with sanitized metadata so one bad asset cannot crash-loop an entire GPU worker pod.
- **Shadow Traffic & Canary Model Rollouts:** Route 1% of live prompts asynchronously to candidate distilled/DiT weights in shadow mode to compare latency, VRAM footprint, safety false-positive rates, and visual aesthetics before shifting user traffic.

### Observability, Offline/Online Evals & Security
- **Golden SLIs:**
  - *Latency:* `TTFP` (`< 800ms` p95), Interactive final `p50/p95/p99`, micro-batch queue wait (`< 25ms`), TAESD decode time, safety pipeline latency.
  - *GPU Efficiency:* Tensor-Core SM utilization (`> 75%` target), effective batch size per shape bucket, LoRA VRAM hit rate (`> 95%`), cost per 1,000 images.
  - *Cache & Quality:* Hit rate by tier (`L1 / L2 / L3`), L2 average step savings, `safety_block_rate` by stage (`Pre / Latent / Post`), credit reconciliation drift (`0` tolerance).
- **Offline + Online Evals (Mandatory Gate for Every Model/Cache Change):**
  - *Offline:* Automated nightly suite scoring **GenEval** (prompt-object adherence), **CLIPScore**, **ImageReward / HPSv2** (human aesthetic preference), **Typography OCR accuracy**, and a **10,000-prompt Adversarial Red-Team Benchmark** (NSFW, CSAM, celebrity/IP leakage). Zero regression on safety recall is a hard deploy blocker.
  - *Online:* Track **Implicit Creative Acceptance Rate** (did the user *keep/download/commit* the Generative Fill layer vs. immediately hitting Undo/Regenerate?) and A/B test L2 latent similarity thresholds (`0.88` vs. `0.92`) against acceptance rate so aggressive caching never silently degrades artistic quality.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: In Photoshop Generative Fill, a user selects a tiny 300×300 mask inside a massive 6000×4000 (24 MP) photo. How do you avoid OOMing the GPU or sending 60 MB over the wire?**
> Never run diffusion over the full 6000×4000 canvas! The client crops a **context-padded bounding box** around the mask (e.g., 2× mask dimensions, resampled to the model's native `1024×1024` shape bucket) plus the feathered alpha mask, transmitting only ~400 KB WebP. After the GPU inpaints the `1024×1024` patch, an optional lightweight 2×/4× tile upscaler restores native pixel density, and the client Poisson-blends the patch seamlessly back onto the untouched 24 MP original—preserving 100% original pixels outside the mask.

**Q2: Doesn't Intermediate Latent Prefix Caching (L2) make outputs look suspiciously repetitive across different users?**
> Not if you strictly bound **both scope and branch depth**. First, L2 prefix reuse is gated by high semantic overlap (`cosine >= 0.88`) and an adaptive branch step (`t <= 10` of 28), which only anchors coarse composition while leaving the final 65% of denoising steps—where textures, faces, lighting, and fine objects form—completely conditioned on the new prompt and noise schedule. Second, we inject controlled stochasticity (`churn` / small noise re-injection at `t_branch`) and cap reuse count per cached latent (`max_reuse = 5`) before evicting and re-seeding fresh layouts.

**Q3: How do you guarantee an enterprise brand's custom LoRA (e.g., Nike's unreleased shoe line) never leaks into a competitor's generation on the same shared H100?**
> Enforce **four-layer isolation**: (1) LoRA weights are encrypted in S3 with tenant-owned KMS keys (`envelope encryption`) and decrypted only inside verified worker RAM; (2) Every L1/L2/L3 cache key is strictly prefixed with `tenant_id` (and enterprise zero-retention tenants bypass shared L2/L3 caches completely); (3) S-LoRA segmented-gather kernels index strict per-request adapter pointers inside isolated activation slices—zero shared hidden states across batch items; and (4) VRAM LoRA slabs are zeroed on eviction, with dedicated single-tenant GPU pools available as a premium enterprise SKU.

**Q4: How do you run 50-GPU-second Video Diffusion jobs on cheap Spot/Preemptible GPUs without throwing away 45 seconds of compute on a 2-minute cloud reclamation notice?**
> Video DiT denoising is naturally iterative across discrete timesteps (`t = 0..40`). Workers asynchronously stream the compact FP16 video latent tensor (`~15–25 MB` for 5s 1080p) to a regional **NVMe/Redis checkpoint store** every 8–10 steps (~10ms async write off the critical path). On receiving a cloud Spot termination signal (`SIGTERM` / metadata notice), the worker flushes the exact current step `z_t` and re-enqueues the job metadata; a replacement GPU picks up at step `t+1` with <5% lost work, capturing 60–70% Spot GPU cost savings safely.

**Q5: What happens when a user screenshots a generated image—stripping C2PA metadata—and posts it online claiming it is a real photograph?**
> This is exactly why we deploy **Dual Provenance**. C2PA JUMBF metadata is cryptographically verifiable by browsers, newsrooms, and social platforms whenever the original file is preserved, but screenshots strip file containers. Our **invisible frequency/latent watermark** (embedded directly into the image's signal spectrum during generation) survives screenshots, WhatsApp/X JPEG re-compression, resizing, and mild cropping. Calling `/v1/provenance:verify` extracts the hidden watermark payload (mapping to model family + generation epoch/ID) even when C2PA headers are completely gone.

**Q6: How do you roll out a major new foundation model (e.g., Firefly Image 4) without invalidating your entire L1/L2 cache overnight and triggering a GPU thundering herd?**
> Never flip 100% traffic on a cold cache! First, every cache key includes `model_ver`, so `v3` and `v4` coexist cleanly without poisoning each other. Second, 48 hours before launch, run an **Offline Cache Pre-Warming Job** on idle overnight Batch GPUs over the top 100K starter prompts, Express templates, and popular style presets—populating `v4` L1, L2 latent prefixes, and L3 diversity pools in advance. Third, canary-ramp live traffic (`1% -> 10% -> 50% -> 100%`) over 72 hours while autoscaling pinned `v4` Interactive GPU replicas ahead of demand.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Scale & Economics** | **100M+ imgs/day + 2M videos/day**; ~159M H100-sec/day (~5.2K H100s / ~2.6K B200s peak); `$40M/yr` GPU COGS makes caching & distillation critical. |
| **GPU Orchestration** | Isolated **Interactive Pool** (pinned FP8 base DiT) vs. **Batch Pool** (4K/video on Spot GPUs); **Shape-Bucketed Micro-Batching** (`max_wait=25ms`). |
| **LoRA Serving** | **S-LoRA / Punica** segmented-gather kernels execute heterogeneous brand LoRAs in one batch; 3-tier cache (`VRAM -> DRAM -> NVMe`, 3ms PCIe DMA). |
| **Multi-Tier Caching** | **L1 Exact** (Redis, `< 80ms`) -> **L2 Intermediate Latent Prefix** (512 KB `z_10` on NVMe, cuts 35% GPU steps!) -> **L3 Semantic Diversity Pool** (Qdrant). |
| **Progressive Previews** | **Tiny-VAE (TAESD, ~3.5ms)** on parallel CUDA stream + **Latent Safety Probe (~1.5ms)** -> SSE frames achieve **`< 800ms` TTFP** without leaking unsafe pixels. |
| **Safety & Provenance** | **Fail-Closed 3-Stage Guard** (Pre-gen IP/text -> Latent probe -> Post-gen NSFW/CSAM/PDQ) + **Dual Provenance** (Regional TEE C2PA JUMBF + Invisible Watermark). |
| **Credits & Routing** | **Redis Lua Atomic Hold** (`Reserve -> Capture/Refund`) + sharded enterprise wallets; **Cost-Aware Router** splits 4-step drafts (`0.01¢`) vs. 30-step DiT (`0.06¢`). |
| **Evals & Resiliency** | Offline GenEval/CLIP/Red-Team gates + Online Undo/Accept rate; Spot video step-checkpointing; 4-step auto-downgrade ladder under traffic spikes. |
