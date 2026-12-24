# Design a Production ChatGPT / Enterprise LLM Q&A Platform (Streaming, Context & Rate Limits)

> **Target Context:** GenAI & LLM Serving (Google, Microsoft, Amazon, Meta, Apple)

---

## 1. Problem Overview & Core Architectural Tension

A Production ChatGPT / Enterprise LLM Q&A Platform serves interactive, multi-turn conversational AI to tens of millions of consumer users and security-sensitive enterprise organizations simultaneously. Unlike traditional stateless REST APIs that compute a response in 20 milliseconds and close the socket, an LLM Q&A platform holds hundreds of thousands of long-lived token streams open for 10–60 seconds while orchestrating multi-turn memory, inline safety classifiers, enterprise data isolation, and multi-billion-parameter GPU inference clusters.

Three core architectural tensions make this system uniquely hard at 100M+ DAU scale:

1. **Sub-300ms Responsiveness vs. Stateful Compute-Heavy Inference:** Users expect the first token in `< 300ms` (TTFT) and smooth reading speed (`40–80 tokens/sec`), yet every follow-up turn re-sends a growing multi-turn conversation history. Naively re-prefilling thousands of tokens on every turn wastes 70%+ of GPU compute, while mixing heavy prefill batches with active decode streams causes noticeable "stuttering" in token delivery.
2. **Variable Token Cost vs. Fair Multi-Tenant Throughput:** Traditional RPM (requests-per-minute) rate limiters are blind to LLM economics: one prompt with 50 tokens costs fractions of a cent, whereas a 128K-token document Q&A prompt consumes 16+ GB of GPU KV-cache HBM and seconds of prefill compute. Without token-aware admission control and priority isolation, a handful of heavy enterprise users can starve or OOM an entire serving pool.
3. **Real-Time Streaming UX vs. Zero-Leak Safety & Enterprise Compliance:** You cannot buffer an entire 800-token response before scanning for PII, secrets, or harmful content without destroying streaming UX—yet scanning one token at a time misses multi-word intent. Simultaneously, enterprise customers demand **Zero-Data-Retention (ZDR)** guarantees where prompts never touch disk logs or training pipelines, colliding directly with the telemetry needed for quality evals and disconnect recovery.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Multi-Turn Conversational Q&A with Token Streaming:** Create conversations, send prompts, and stream assistant tokens incrementally in real time with mid-stream cancellation ("Stop Generating") and seamless recovery from dropped mobile/Wi-Fi connections.
2. **Context Window & Conversation Memory Management:** Maintain coherent long-running conversations that exceed raw model context windows via sliding windows, asynchronous hierarchical summarization, and prefix-cached prompt assembly.
3. **Token-Aware Rate Limiting, Priority Tiers & Model Routing:** Enforce per-user and per-tenant TPM (tokens/min), RPM, and concurrency limits across Free, Pro, and Enterprise tiers, with dynamic routing and graceful fallback across model sizes.
4. **Inline Input & Output Guardrails:** Block prompt injections, redact/tokenize sensitive PII before inference, and inspect streamed output chunks in real time before flushing them to clients.
5. **Enterprise Zero-Data-Retention (ZDR) & Quality Flywheel:** Enforce strict zero-persistence data boundaries for ZDR tenants while supporting conversation history, offline regression evals, and online feedback capture for opted-in tiers.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Latency (Streaming UX)** | **TTFT** (Time To First Token): `< 300ms` p50, `< 600ms` p99 (standard models); **ITL** (Inter-Token Latency): `12–25ms` (`40–80 tokens/sec` decode speed). |
| **Availability** | **99.95%** for Enterprise API & Chat Orchestration (graceful model fallback during regional GPU pool degradation); **99.99%** for conversation history reads. |
| **Consistency Model** | **Strong consistency** for message ordering within a conversation, ZDR policy enforcement, and atomic rate-limit reservations; **eventual consistency** for search indexing, async summaries, and analytics. |
| **Cancellation & Recovery** | Client "Stop" aborts GPU decode within `< 150ms` (preventing wasted GPU cycles); dropped streams resume within `< 500ms` via cursor replay for up to `5 min`. |
| **Security & Compliance** | **Zero cross-tenant KV-cache or data leakage**; ZDR mode guarantees zero prompt/completion writes to persistent logs, S3, or training lakes; SOC 2 / HIPAA / ISO 27001 + CMEK support. |

### Out of Scope
- Pre-training foundation model weights from scratch or low-level CUDA kernel authoring (we deploy serving engines like vLLM / TensorRT-LLM / SGLang on H100/B200 clusters).
- Full enterprise document crawler / vector DB ingestion pipeline for arbitrary SharePoint/Confluence connectors (we expose a clean grounding/context-injection hook in the prompt assembler).
- Voice/video WebRTC multimodal streaming (we focus on text + structured tool/file-context Q&A).

---

## 3. Back-of-the-Envelope Estimations

Assume a global consumer + enterprise platform at **ChatGPT / Gemini / Copilot** scale: **100M DAU** (90M Free, 8M Paid Pro, 2M Enterprise) averaging **10 conversational turns per user per day**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Daily Turns & Avg QPS** | 100M DAU × 10 turns = 1B turns / 86,400s | **~11.6K QPS avg** |
| **Peak Prompt QPS (3x)** | Global US/EU workday overlap spike | **~35K QPS peak** |
| **Avg Stream Duration** | 500 output tokens ÷ 50 tokens/sec | **~10 seconds / turn** |
| **Peak Concurrent Streams** | Little's Law: 35K QPS × 10s duration | **350K open SSE streams** |
| **Peak Decode Throughput** | 35K QPS × 500 output tokens | **17.5M decode tok/s** |
| **Peak Prefill (Raw vs. Cached)** | 35K × 1,500 input tok = 52.5M; w/ 70% KV hit | **15.75M uncached tok/s** |
| **Active KV-Cache HBM** | ~160 KB/tok (FP8 GQA) × 2K tok × 350K streams | **~112 TB GPU HBM** |
| **GPU Inference Fleet** | Decode (~50K H100) + Prefill (~3K H100) + headroom | **~55K–60K H100 GPUs** |
| **Redis Stream Buffer RAM** | 35K/s × 300s retention × 2.5 KB/stream | **~26 GB RAM** |
| **Conversation Storage** | 1B turns/day × 6 KB (~3x Zstd compression) | **~2 TB/day (~3.6 PB / 5 yr)** |
| **Edge Egress Bandwidth** | 17.5M tok/s × ~25 B/SSE frame | **~437 MB/s (~3.5 Gbps)** |

### Architectural Implications
- **GPU Compute & HBM—Not Network Bandwidth—Dominate Everything:** Egress is only `3.5 Gbps`, trivial for modern CDNs. The real cliffs are **350K persistent HTTP connections** at the edge and **~55K+ H100 GPUs** burning millions of dollars per week. Every optimization that shrinks uncached prefill (prefix KV caching) or aborts abandoned streams instantly directly saves tens of millions annually.
- **Prefill vs. Decode Disaggregation is Mandatory:** Prefill is compute-bound (matrix-matrix multiplication on 1,500+ input tokens), while Decode is memory-bandwidth-bound (reading model weights + KV cache per token). Co-locating them on the same GPU pool causes a single 32K-token prefill to freeze decode ITL across dozens of concurrent users. Splitting into dedicated **Prefill** and **Decode** GPU pools protects both `< 300ms` TTFT and steady `50 tok/s` streaming.
- **26 GB of Redis Eliminates Massive Wasted Re-Inference:** Holding every stream's emitted token frames in a ring-buffered Redis Stream for 5 minutes costs just **26 GB of cluster RAM**—negligible compared to re-running GPU inference when mobile commuters pass through tunnels and drop TCP sockets.

---

## 4. Core Entities & Data Model

Conversation state splits cleanly into **durable multi-turn history** (non-ZDR tenants), **ephemeral streaming & rate-limit state** (in-memory Redis), and **tenant policy/governance metadata** (strictly cached control plane).

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Tenant Policies, Quotas, ZDR Flags, Model Catalog** | **PostgreSQL (Multi-Region Read Replicas + Local Cache)** | Strongly consistent configuration plane; tiny footprint (<10 GB); strict audit logging on enterprise policy edits. |
| **Conversations & Message Tree (Non-ZDR)** | **Sharded PostgreSQL / Vitess** or **DynamoDB / Spanner** (sharded by `tenant_id, user_id`) | Fast point lookups by `conversation_id`, ordered range scans by `seq_no`, clean tenant-level CMEK encryption and GDPR/retention TTL purges. |
| **Active Stream Buffers & Token Rate-Limit State** | **Redis Cluster** (Volatile / `no-persistence` shard for ZDR!) | Sub-millisecond Lua scripts for atomic TPM reserve/refund; `XADD`/`XREAD` streams for cursor-based disconnect resume; zero disk persistence for ZDR pools. |
| **Prompt/Summary Cold Archive & Eval Datasets** | **S3 / GCS (Parquet + Iceberg)** | Cheap storage for opted-in feedback pairs, offline golden benchmarks, and long-term audit trails (strictly partitioned by `data_opt_in = true`). |

### Concrete Schema Outline (Sharded by `(tenant_id, conversation_id)`)

```sql
-- 1. Enterprise Tenant Policy (Control Plane - Strongly Consistent)
CREATE TABLE tenant_policies (
  tenant_id            UUID        PRIMARY KEY,
  tier                 VARCHAR(16) NOT NULL, -- FREE | PRO | ENTERPRISE
  zdr_enabled          BOOLEAN     NOT NULL DEFAULT FALSE,
  cmek_key_arn         TEXT,                 -- Customer-managed KMS key
  allowed_models       TEXT[]      NOT NULL, -- e.g., {'frontier-v4','mini-v4'}
  rpm_limit            INT         NOT NULL,
  tpm_limit            BIGINT      NOT NULL, -- Tokens per minute budget
  max_concurrency      INT         NOT NULL,
  guardrail_profile_id UUID        NOT NULL,
  updated_at           TIMESTAMPTZ NOT NULL
);

-- 2. Conversations (Metadata + Rolling Summary Pointer)
CREATE TABLE conversations (
  tenant_id            UUID        NOT NULL,
  conversation_id      UUID        NOT NULL,
  user_id              UUID        NOT NULL,
  title                VARCHAR(256),
  active_model         VARCHAR(64) NOT NULL,
  latest_summary_text  TEXT,                 -- Encrypted w/ tenant DEK/CMEK
  summary_through_seq  INT         NOT NULL DEFAULT 0,
  total_tokens_used    BIGINT      NOT NULL DEFAULT 0,
  expires_at           TIMESTAMPTZ,          -- Enterprise retention policy TTL
  created_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (tenant_id, conversation_id)
);

-- 3. Messages (DAG via parent_message_id to support edits & regenerations!)
CREATE TABLE messages (
  tenant_id            UUID        NOT NULL,
  conversation_id      UUID        NOT NULL,
  message_id           UUID        NOT NULL,
  parent_message_id    UUID,                 -- NULL for root; enables branching
  seq_no               INT         NOT NULL,
  role                 VARCHAR(16) NOT NULL, -- SYSTEM | USER | ASSISTANT | TOOL
  content_ciphertext   BYTEA       NOT NULL, -- Envelope-encrypted payload
  token_count          INT         NOT NULL,
  finish_reason        VARCHAR(24),          -- STOP | LENGTH | CANCELLED | GUARDRAIL
  model_version        VARCHAR(64),
  created_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (tenant_id, conversation_id, message_id)
);
CREATE INDEX idx_msg_conv_seq ON messages (tenant_id, conversation_id, seq_no);

-- 4. Ephemeral Stream Metadata (Redis Hash + Stream; RAM-only for ZDR)
-- Key: stream:{tenant_id}:{generation_id}  (Redis Stream XADD/XREAD, TTL 300s)
-- Entries: { seq: "42", delta: " token", finish_reason: "" }
-- Control: cancel:{generation_id}          (Redis Pub/Sub + flag, TTL 120s)
```

> **Why `parent_message_id` instead of a flat list:** Users routinely edit an earlier prompt or click "Regenerate." Modeling messages as a lightweight parent-linked DAG lets you switch branches cleanly without mutating or deleting prior assistant turns.

---

## 5. API & System Interface Contract

All requests carry `Authorization: Bearer <JWT>` (encoding `tenant_id`, `user_id`, `tier`, and a short-lived `policy_version`). Mutating generation calls require `Idempotency-Key` so client retries on pre-stream network drops never spawn duplicate GPU jobs.

### 1. Send Message & Open Token Stream (SSE)
```http
POST /v1/conversations/{conversation_id}/messages:stream
Authorization: Bearer <jwt>
Idempotency-Key: turn_conv88_9f3a1b
Accept: text/event-stream
```
**Request:**
```json
{
  "parent_message_id": "msg_0041",
  "content": "Compare our Q3 EU churn drivers against Q2.",
  "model": "auto",
  "max_output_tokens": 2048,
  "temperature": 0.2
}
```
**Streaming Response (`200 OK`, `Content-Type: text/event-stream`):**
```text
event: meta
id: 0-1
data: {"generation_id":"gen_77a1","model":"frontier-v4","ttft_ms":215}

event: delta
id: 1-0
data: {"t":"In Q3, EU churn rose 1.4% "}

event: delta
id: 2-0
data: {"t":"primarily in SMB self-serve..."}

event: done
id: 312-0
data: {"finish_reason":"STOP","in_tok":1420,"out_tok":311,"cached_tok":1080}
```

### 2. Resume Dropped Stream (Zero GPU Re-Inference)
```http
GET /v1/generations/{generation_id}/stream
Authorization: Bearer <jwt>
Last-Event-ID: 184-0
Accept: text/event-stream
```
*Replays events `185-0` onward from the Redis Stream buffer and seamlessly tails live tokens until `event: done`.*

### 3. Instant Stream Cancellation ("Stop Generating")
```http
POST /v1/generations/{generation_id}:cancel
Authorization: Bearer <jwt>
```
**Response (`202 Accepted`):** `{"generation_id": "gen_77a1", "status": "CANCELLING"}`
*(Also triggered automatically if the client closes the SSE socket and a short `5s` mobile-reconnect grace timer expires, or immediately on explicit `:cancel`.)*

### 4. Explicit User Feedback (Opted-In Tiers Only)
```http
POST /v1/messages/{message_id}/feedback
```
```json
{ "rating": "THUMBS_DOWN", "category": "HALLUCINATION", "comment": "Wrong Q2 figure" }
```
*(Rejected with `403 ZDR_POLICY_ACTIVE` or silently stripped of payload context for ZDR tenants unless explicitly allowed via zero-content metadata.)*

---

## 6. High-Level Design (HLD) — Working Baseline

The architecture splits cleanly into an **Edge Streaming Layer** (connection termination & resume), a **Stateless Chat Orchestrator** (policy, context, rate limits, guardrails), and a **Prefix-Aware GPU Serving Plane** (disaggregated Prefill and Decode clusters).

```text
  [Web / Mobile / Enterprise API Client]
       |  (HTTPS SSE / Last-Event-ID / Cancel)
       v
+------+---------------------------------------------------------------+
|  Edge Streaming Gateway (Envoy / Go/Rust, Sticky TLS, 350K Conns)    |
+------+------------------------------+--------------------------------+
       | (Start / Cancel)             | (Stream Tail / Resume via XREAD)
       v                              v
+------+----------------------+  +----+--------------------------------+
| Chat Orchestrator (gRPC)    |  | Redis Stream Buffer (26 GB RAM)     |
| 1. Auth & Tenant ZDR Policy |  | - Per-generation XADD / XREAD       |
| 2. Dual-Phase Rate Limiter  |  | - Cancel Pub/Sub Channel            |
|    (Redis Lua: TPM/RPM)     |  | - Isolated RAM-only Pool for ZDR    |
+--+------------+-------------+  +----^--------------------------------+
   |            |                     | (Flushed Safe Token Chunks)
   | (Parallel) |                     |
   v            v                +----+--------------------------------+
+--+---------+ +---------------+ | Output Sliding-Window Guardrail     |
| Input      | | Context & Mem | | (16-32 tok lookahead safety + PII)  |
| Guardrail  | | Assembler     | +----^--------------------------------+
| (Injection | | (History DB + |      | (Raw Token Stream via gRPC)
|  + PII)    | |  Summary)     |      |
+--+---------+ +-------+-------+      |
   |                   |              |
   +---------+---------+              |
             v                        |
+------------+------------------------+--------------------------------+
| Prefix-Aware Model Router (Radix Hash + Priority Queue + Fallback)   |
+-------------------+-----------------------------+--------------------+
                    | (Uncached Prompt Prefill)   | (KV-Transfer RDMA)
                    v                             v
         +----------+------------+     +----------+--------------------+
         | Prefill GPU Pool      |====>| Decode GPU Pool               |
         | (Compute-Bound H100s) | KV  | (HBM-Bound H100s, PagedAttn,  |
         +-----------------------+     |  Radix Prefix KV Cache)       |
                                       +-------------------------------+
             |
             | (Async Post-Stream: Non-ZDR Only!)
             v
  +----------+---------------------------------------------------------+
  | Kafka -> [History Writer] [Async Summarizer] [Online Eval Sampler] |
  +--------------------------------------------------------------------+
```

### Write & Streaming Path Walkthrough (End-to-End Turn)
1. **Ingress & Policy Check:** The client sends `POST .../messages:stream`. The **Edge Streaming Gateway** validates the JWT, checks `Idempotency-Key`, and opens a gRPC stream to the **Chat Orchestrator**, which loads the tenant's cached `tenant_policies` (`zdr_enabled`, `allowed_models`, quotas).
2. **Parallel Pre-Flight (Latency Hiding):** Rather than running checks serially, the Orchestrator fires three operations in parallel:
   - **Dual-Phase Rate Limiter (Redis Lua):** Atomically reserves `input_tokens + estimated_max_output_tokens` against the tenant's TPM/RPM/concurrency budget.
   - **Input Guardrail:** Runs fast prompt-injection classification and PII detection/redaction (`< 30ms`).
   - **Context & Memory Assembler:** Fetches recent messages + rolling summary from the Conversation DB and packs the exact token budget.
3. **Prefix-Aware Routing & Disaggregated Inference:** The **Model Router** selects the target model (or fallback) and hashes the prompt's immutable prefix (system prompt + earlier turns, salted by `tenant_id`) to route to a GPU worker holding a warm KV cache. Uncached suffix tokens are prefilled on the **Prefill Pool**, KV tensors transfer over RDMA/NVLink to the **Decode Pool**, and continuous batching streams output tokens back at `40–80 tok/s`.
4. **Inline Output Guardrail & Buffered Fan-Out:** Raw tokens pass through the **Output Sliding-Window Guardrail**. Safe chunks are written via `XADD` into the **Redis Stream Buffer** and simultaneously pushed over the open SSE connection to the client.
5. **Reconciliation & Async Post-Processing:** When the stream finishes (`STOP`, `CANCELLED`, or `GUARDRAIL`), the Orchestrator refunds unused reserved tokens in Redis. For non-ZDR tenants, it publishes a completion event to Kafka to persist the assistant message, refresh the rolling conversation summary if token thresholds are crossed, and feed sampled quality evals. For **ZDR tenants**, zero payload data touches Kafka or persistent storage, and the ephemeral Redis stream is deleted immediately upon client ACK.

### Read Path Walkthrough (Conversation History Load)
1. Client opens an existing chat (`GET /v1/conversations/{id}/messages?limit=50`).
2. Read service fetches encrypted message rows from the `(tenant_id, conversation_id)` DB shard, decrypts payloads using the tenant's cached DEK (unwrapped via KMS/CMEK), and returns the active branch in `< 40ms` p99.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline handles clean happy-path chats. At 100M DAU and 350K concurrent streams, however, five hard engineering walls break naive implementations. Let's solve each one concretely.

---

### Deep Dive 1: End-to-End Token Streaming, Mid-Stream Disconnect Recovery & Instant Cancel

#### The Bottleneck & Failure Scenario
Mobile users switch from Wi-Fi to 5G mid-response, dropping TCP sockets thousands of times per second. If the GPU worker is directly coupled to the client's HTTP socket, a 1-second blip kills the generation—forcing the client to retry and burn **double GPU compute**. Conversely, when a user intentionally clicks **"Stop Generating"** 2 seconds into a 2,000-token essay, failing to propagate cancellation down to the GPU scheduler wastes 90% of the decode HBM and slots on tokens nobody will ever read.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Direct Client-to-Worker HTTP Chunked** | Minimal hops, lowest memory overhead. | Any mobile blip aborts GPU work; impossible to resume mid-stream; worker IP exposed to gateway churn. | Internal prototypes only. |
| **B. Full Bidirectional WebSockets Everywhere** | Native duplex messaging (cancel over same socket). | Harder load-balancer sticky state, proxy/firewall issues in corporate networks, heavier server state per idle tab. | Real-time voice / collaborative editing. |
| **C. SSE (HTTP/2) + Redis Stream Buffer + Out-of-Band `:cancel` Propagation** | Firewall-friendly, automatic browser `Last-Event-ID` resume, decouples GPU lifecycle from flaky client sockets, `< 150ms` abort via Pub/Sub + gRPC cancel. | Requires ~26 GB Redis RAM and careful distinction between accidental disconnect (5s grace) vs. explicit user cancel. | **Chosen Approach** (ChatGPT / Claude / Gemini standard). |

#### Concrete Mechanics
1. **Decoupled Producer/Consumer Streaming:** The Orchestrator acts as the **Stream Producer**, writing every vetted token chunk to a Redis Stream (`XADD stream:{tid}:{gen_id} * t "<chunk>"`) with a 300s TTL (or immediate `DEL` on `done` ACK for ZDR). The Edge Gateway acts as a lightweight **Stream Consumer** (`XREAD BLOCK`) forwarding frames as SSE events whose `id:` is the exact Redis Stream ID (`1735012000123-0`).
2. **Zero-Recompute Mobile Resume:** When a client reconnects after a Wi-Fi drop, it sends `GET /v1/generations/{gen_id}/stream` with `Last-Event-ID: 1735012000123-0`. Any Edge Gateway pod (no sticky pod affinity required on reconnect!) calls `XREAD` from that exact ID, instantly drains missed tokens, and continues tailing live tokens while the GPU never even noticed the disconnect.
3. **Instant Cancel Propagation (`< 150ms`):**
   - On explicit `POST /v1/generations/{gen_id}:cancel`, the Gateway publishes `gen_id` to Redis Pub/Sub (`cancel:{gen_id}`) AND sets a short-lived cancel key.
   - The owning Orchestrator instance receives the Pub/Sub interrupt in `< 5ms`, cancels its downstream **gRPC Context** to the Decode GPU Engine, and the serving engine (vLLM / TRT-LLM) aborts the sequence at the very next decode iteration (~`20ms`), immediately freeing its PagedAttention KV blocks for waiting requests.
   - On silent TCP drop (no `:cancel` call), the Orchestrator continues generating for a configurable grace window (e.g., `15s`, or until completion for short replies) so the user's reconnect succeeds; if no consumer attaches, it aborts the GPU decode to prevent zombie generations.

```text
[Client]        [Edge Gateway]     [Redis Stream]     [Orchestrator + GPU]
   |                  |                  |                     |
   |-- POST :stream ->|--- Start Gen --->| (XADD chunks) <-----| (Decode)
   |<-- SSE id: 10-0 -|<-- XREAD --------|                     |
   |  (X Wi-Fi Drop!) |                  | (Still buffering    |
   |                  |                  |  11-0 .. 45-0!)     |
   |-- GET + Last-ID->|--- XREAD >10-0 ->|                     |
   |<-- Replay 11..45-|<-----------------|                     |
   |                  |                  |                     |
   |-- POST :cancel ->|-- PUB cancel --->|-- Interrupt (<5ms)->|
   |                  |                  |                     |- Abort KV!
   |<-- 202 Accepted -|                  |                     | (Refund)
```

---

### Deep Dive 2: Context Window Management & Prefix-Aware KV-Cache Routing

#### The Bottleneck & Failure Scenario
In a 40-turn enterprise chat with system instructions, tool schemas, and pasted code, the raw history easily hits `40,000+ tokens`. Two disasters occur if you pass the full history naively: (1) you blow past model context limits or degrade reasoning accuracy ("lost in the middle" attention dilution), and (2) random load balancing sends Turn 15 to GPU Worker B when Worker A already computed the KV cache for Turns 1–14, forcing Worker B to burn **~70% redundant prefill FLOPs** and pushing TTFT from `220ms` to `1,800ms`.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Hard Truncation (Drop Oldest Turns)** | Zero extra compute; keeps prompt prefix partially stable. | Amnesia—forgets early constraints, persona, or user files mentioned in Turn 1. | Stateless single-turn QA. |
| **B. Full History + Random Round-Robin Routing** | Simple load balancing; zero memory loss up to max window. | Massive TTFT spikes; 3x–4x higher prefill GPU fleet cost; breaks on ultra-long chats. | Small low-traffic internal tools. |
| **C. Sliding Window + Async Hierarchical Summary + Prefix-Aware Sticky Routing** | Preserves long-range memory inside a bounded token budget; slashes prefill compute & TTFT by ~70%; keeps recent turns verbatim. | Requires prefix-tree router state and careful cache-prefix stability (don't mutate prefix every turn!). | **Chosen Approach** (Production ChatGPT / Enterprise Scale). |

#### Concrete Mechanics
1. **Strict Token Budget Allocator:** Before every turn, the Context Assembler partitions the model's context window (e.g., `32K` active working budget) into deterministic slots:
   - `[1] System Prompt + Tool Definitions` (Immutable prefix — highest cache hit rate across ALL users!)
   - `[2] Rolling Hierarchical Summary` (Updated **only** at epoch boundaries, e.g., every 10 turns or 8K overflow tokens—**never every turn!**)
   - `[3] Recent Verbatim Turns` (Sliding window of exact recent Q&A pairs)
   - `[4] Current User Prompt + Grounding Snippets`
   - `[5] Reserved Output Headroom` (`max_output_tokens`)
2. **Why Summarization Must Be Epoch-Batched (Not Every Turn):** A subtle killer bug in naive LLM apps is updating the rolling summary on *every* turn. Because KV-cache prefix matching stops at the **first modified token**, changing the summary near the top of the prompt invalidates the entire downstream KV cache on every single turn! By running **Asynchronous Summarization** only when the sliding window overflows a watermark (e.g., compacting oldest 8 turns into a summary block once every ~10 turns), Turns 1–9 enjoy a **100% prefix KV-cache hit**!
3. **Prefix-Aware Sticky Routing (Radix Cache Affinity):**
   - The Model Router maintains a lightweight global view (via gossip/heartbeats every `500ms`) of KV-cache prefix hashes hosted on each Decode/Prefill replica (using vLLM Automatic Prefix Caching / SGLang RadixAttention).
   - For each prompt, the Router computes rolling block hashes (per 64-token KV block) prefixed with **`tenant_id`** (critical security salt—never share KV blocks across different enterprise tenants!).
   - It computes a **Composite Routing Score**: `Score = α * PrefixCacheHitRatio - β * ReplicaQueueDepth`. If the best-matching replica is overloaded (queue > threshold), bounded load shedding overflows to the second-best replica rather than creating a hot-spot bottleneck.

```text
Prompt Layout (Prefix Stability = High KV-Cache Hit Rate):
+-------------------+------------------+-------------------+----------------+
| System + Tools    | Epoch Summary    | Verbatim Turns    | New User Query |
| (Immutable: 100%  | (Updates every   | (Turns k..n-1:    | (Only uncached |
|  KV cache hit!)   |  ~10 turns only) |  KV cache hit!)   |  suffix!)      |
+-------------------+------------------+-------------------+----------------+
|<============ Warm KV Prefix (~70-85% of tokens) =========>|<- Prefill --->|

Prefix-Aware Router:
  hash(tenant_id + block_0..k) --> Matches Replica #14 (82% KV hit, low queue)
                               --> Replica #14 skips prefill on cached blocks!
                               --> TTFT drops from ~1,100ms to ~210ms!
```

---

### Deep Dive 3: Token-Aware Dual-Phase Rate Limiting, Priority Tiers & Model Fallback

#### The Bottleneck & Failure Scenario
Suppose an Enterprise tenant has a `100,000 TPM` quota. If you only check usage *after* a stream finishes, a burst of 50 concurrent API calls arrives at `t = 0`, all 50 pass the check, and they consume `400,000 tokens` before any single stream closes—causing severe noisy-neighbor OOMs. Conversely, if you statically deduct `max_output_tokens = 8,192` permanently when the model only outputs `180 tokens`, you unfairly lock out legitimate users at 2% of their actual token usage.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. RPM-Only Rate Limiting** | Simple standard API gateway middleware. | Completely blind to prompt/output length; trivially abused by 100K-token prompts. | Traditional REST CRUD APIs, not LLMs. |
| **B. Post-Stream Accounting Only** | Exact token counts; zero refund logic. | Massive burst overshoots during 10-second stream windows; allows cluster OOMs. | Offline async batch APIs. |
| **C. Dual-Phase Reserve-Then-Refund (Redis Lua) + Priority Queues + Model Fallback** | Zero burst overshoot, accurate billing/quotas, isolates Enterprise SLAs from Free spikes, degrades gracefully under load. | Needs crash-safe lease TTLs so orphaned reservations auto-expire if an Orchestrator crashes. | **Chosen Approach** (OpenAI / Anthropic / Vertex AI standard). |

#### Concrete Mechanics
1. **Phase 1 — Atomic Upfront Reservation (Redis Lua):**
   - Tokenize the assembled prompt accurately in the Orchestrator (`exact_in_tok` via fast Rust tokenizer like `tiktoken`, `< 2ms`).
   - Estimate reserved output tokens smartly: `est_out_tok = MIN(req.max_output_tokens, tenant_p90_out_tok)` (e.g., cap reservation at `2,048` instead of `16,384` unless explicitly forced, avoiding over-reservation lockouts).
   - Execute an atomic Redis Lua sliding-window / GCRA (Generic Cell Rate Algorithm) script checking **three** limits simultaneously: `RPM`, `TPM (exact_in_tok + est_out_tok)`, and `active_concurrency`. If admitted, increment counters and record a `reservation_id` with a `120s` crash-safety TTL.
2. **Phase 2 — Stream-End Reconciliation (Refund / True-Up):**
   - When the stream terminates (`STOP`, `CANCELLED`, or error), the Orchestrator invokes a second idempotent Lua script with `actual_out_tok`.
   - It computes `delta = actual_out_tok - est_out_tok` (usually negative -> **refunds unused TPM budget immediately!**) and decrements `active_concurrency`. If an Orchestrator pod dies mid-stream, a sweeper / TTL expiration reclaims the concurrency slot automatically.
3. **Priority Tiers & Dynamic Model Fallback:**
   - **Priority Queues:** Admissions into GPU pools use weighted priority lanes: `P0 (Enterprise SLA)` > `P1 (Paid Pro)` > `P2 (Free Interactive)` > `P3 (Async Batch / Summarization)`. Under peak pressure, `P3` pauses and `P2` sheds/downgrades first.
   - **Cost-vs-Latency & Fallback Router:** For `model: "auto"`, a lightweight intent classifier (`< 10ms`) routes simple Q&A/formatting to a fast **Mini/MoE model** (10x cheaper, `< 150ms` TTFT) and complex reasoning/coding to the **Frontier model**. If the Frontier GPU pool's queue wait exceeds `400ms` (circuit breaker open), traffic fails over across regions or (if tenant policy permits) falls back to a secondary high-capacity model with a response header `X-Model-Fallback: true`.

```text
[Request] -> Tokenize Prompt (exact_in_tok)
                |
                v
    +-----------+-------------------------------+
    | Phase 1: Redis Lua (Atomic GCRA Reserve)  |
    | Reserve = exact_in_tok + est_out_tok      |
    | Check: RPM & TPM & Concurrency            |
    +-----+---------------------------+---------+
          | Denied (429 + Retry-After)| Admitted
          v                           v
    [Reject / Shed]         [Priority & Model Router]
                             - P0 Ent -> Frontier Pool (Primary/DR)
                             - P2 Free -> Mini Model / Shed on Spike
                                      |
                               (Stream Runs)
                                      |
                                      v
    +---------------------------------+---------+
    | Phase 2: Redis Lua (Reconcile & Refund)   |
    | Refund = est_out_tok - actual_out_tok     |
    | Release concurrency slot (idempotent!)    |
    +-------------------------------------------+
```

---

### Deep Dive 4: Inline Streaming Guardrails (Parallel Pre-Check & Lookahead Safety)

#### The Bottleneck & Failure Scenario
Enterprise CISOs will not adopt an LLM platform if a prompt injection can exfiltrate internal context, if employees accidentally paste SSNs/API keys into prompts, or if the model streams toxic/copyrighted/secret-leaking text straight to a user's screen. Yet running heavy LLM-based guardrails serially before inference adds `300ms+` to TTFT, and buffering the entire output to check safety kills streaming UX completely.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Full-Response Post-Buffer Check** | 100% context for safety classifier; zero partial leaks. | Destroys streaming UX (user stares at spinner for 10 seconds). | Offline batch generation only. |
| **B. Unbuffered Async Audit (Check After Sending)** | Zero added TTFT/ITL latency. | Unsafe content or leaked secrets already rendered on user's screen before retraction. | Low-stakes internal prototyping. |
| **C. Parallel Input Pre-Check + Sliding-Window Lookahead Output Buffer** | Input check overlaps with context load (`~0ms` net TTFT penalty); catches multi-token unsafe phrases *before* client flush; adds only ~150–300ms tiny lookahead buffer. | Slightly complex sentence-boundary chunking; needs ultra-fast distilled classifier models (`< 15ms`). | **Chosen Approach** (Production Consumer & Enterprise Safety). |

#### Concrete Mechanics
1. **Input Pre-Check (Hidden Behind Context Assembly):**
   - Runs **in parallel** with DB history fetch and rate-limit reservation so it sits off the critical path.
   - Stage 1 (`< 2ms`): Deterministic regex + Aho-Corasick scanner for known API keys (`sk-...`, `AKIA...`), credit cards (Luhn check), SSNs, and enterprise custom blocklists.
   - Stage 2 (`< 25ms`): Fast BERT/DeBERTa-small or distilled Llama-Guard classifier on dedicated CPU/L4 GPU pods detecting prompt injections, jailbreaks, and severe safety categories.
   - **Enterprise PII Tokenization (Vaulting):** Rather than hard-blocking a support agent pasting a customer's email/SSN, Enterprise Guardrails optionally replace PII with reversible placeholders (`<EMAIL_1>`, `<SSN_1>`) in an ephemeral request-scoped map before inference, then safely re-hydrate only if tenant policy allows.
2. **Output Sliding-Window Lookahead Buffer:**
   - Instead of flushing every single token to the client immediately, the **Output Guardrail** buffers a small sliding lookahead window of **`16–32 tokens`** (~1 short clause or ~200ms of generation).
   - Every time `16` new tokens arrive (or on punctuation/newline), a fast distilled safety + secret-leak classifier scores the overlapping window (`[last 64 flushed tokens + 16 buffered tokens]`) in `< 15ms`.
   - **Pass:** Flush the oldest 16 buffered tokens to the Redis Stream -> Client smoothly.
   - **Block:** Immediately drop the buffered unsafe tokens (client never sees them!), fire `:cancel` to abort the GPU decode, emit `event: guardrail_triggered` with a clean policy refusal message, and log a redacted policy-violation metric.

```text
[Decode GPU] --(raw tokens 50 tok/s)--> [Lookahead Buffer: 16-32 tokens]
                                                |
                   +----------------------------+
                   | Score overlapping window: [prev 64 tok + buffered 16 tok]
                   | Fast Distilled Guardrail Classifier (< 15ms on L4 GPU)
                   v
           +-------+-------+
           |  SAFE? (Y/N)  |
           +---+---+---+---+
               |       |
          YES  |       |  NO (Violation / Secret Leak!)
               v       v
  [Flush 16 tok to    [1. Drop buffered tokens (zero leak!)
   Redis Stream ->     2. Abort GPU decode immediately
   SSE Client]         3. Emit guardrail_triggered event]
```

---

### Deep Dive 5: Zero-Data-Retention (ZDR) Isolation, Offline/Online Evals & Feedback Flywheel

#### The Bottleneck & Failure Scenario
LLMs are non-deterministic: upgrading a model checkpoint, tweaking a system prompt, or switching KV-cache quantization from FP16 to FP8 can silently increase hallucination rates by 8% or break JSON tool-calling—while all HTTP status codes still return `200 OK`! You need a relentless **Eval & Feedback Flywheel** to catch quality regressions. Yet at the exact same time, Fortune 500 enterprise contracts legally mandate **Zero-Data-Retention (ZDR)**: their prompts and completions may **never** be logged, stored on disk, inspected by humans, or used to train models. One accidental debug log line violates HIPAA/enterprise MSAs.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Single Shared Pipeline + Post-Hoc Log Scrubbing** | Easy to build initially. | Guaranteed compliance leaks (data already hit disk/Kafka/S3 before scrubbing); fails enterprise security audits. | Unacceptable for Enterprise GenAI. |
| **B. Physically Separate Single-Tenant Clusters Per Customer** | Maximum isolation. | Prohibitive GPU idle waste (10x cost) except for mega-deals. | Dedicated sovereign/gov cloud tiers only. |
| **C. Policy-Enforced ZDR Data-Plane Partitioning + Salted KV Isolation + Opt-In Eval Flywheel** | Cryptographic & architectural zero-retention at shared-pool economics; continuous offline + online eval rigor without touching ZDR payloads. | Requires strict compile-time/runtime telemetry gating (`SafeLog` wrappers) and automated ZDR canary audits. | **Chosen Approach** (Enterprise SaaS + Consumer Scale). |

#### Concrete Mechanics
1. **End-to-End ZDR Enforcement (Defense in Depth):**
   - **Zero-Persistence Routing:** Requests with `zdr_enabled = true` are routed to dedicated **RAM-only, `appendonly no / save ""` Redis pools** for stream buffering (deleted immediately upon stream completion) and bypass the Kafka history/telemetry topics entirely.
   - **Type-Safe Logging:** All Go/Rust/Java orchestrator code wraps prompt/response strings in a `SensitivePayload` struct whose `String()`/`Serialize()` method prints `[REDACTED]` by default, making accidental log leaks structurally impossible.
   - **Tenant-Salted Prefix KV Cache:** Every KV-cache block hash includes `HMAC(tenant_secret, tenant_id)` (or dedicated GPU pool isolation for regulated tiers) so Enterprise Tenant A can never hit or infer Enterprise Tenant B's cached prompts via timing side-channels.
2. **Offline Evals (Pre-Deploy Quality Gates):**
   - Every model checkpoint, quantization build (FP8/INT4), or system-prompt change runs through an automated CI/CD **Offline Eval Suite**: (a) deterministic unit checks (JSON schema adherence, code execution pass@k), (b) curated golden Q&A datasets scored via **LLM-as-a-Judge** rubrics (groundedness, completeness, refusal precision vs. over-refusal), and (c) adversarial red-team jailbreak suites. A regression >1% on safety or >2% on quality auto-blocks rollout.
3. **Online Evals & Opt-In Feedback Flywheel:**
   - **Privacy-Safe Structural Signals (All Tenants, Zero Content):** Measure latency, early-cancel rate (`cancelled < 3s`), regenerate click rate, and finish-reason distribution (`LENGTH` truncation spikes).
   - **Content-Aware Online Evals (Opt-In Consumer/Sandbox Traffic Only):** Sample `1%` of opted-in turns asynchronously into a shadow **Judge Pipeline** scoring live hallucination, tone, and helpfulness; combine with explicit thumbs-up/down and user edits to curate high-signal preference pairs (DPO/RLHF) and automatically promote recurring failure patterns into the Offline Golden Eval Suite.

```text
                +------------------------------------------+
                |            Live Serving Traffic          |
                +--------------------+---------------------+
                                     |
                 +-------------------+-------------------+
                 | (ZDR = true)                          | (Opt-In = true)
                 v                                       v
   +-------------+---------------+        +--------------+---------------+
   | Zero-Retention Fast Path    |        | Opt-In Feedback & Eval Path  |
   | - RAM-only Redis (no AOF)   |        | - Explicit Thumbs / Edits    |
   | - Zero Kafka payload writes |        | - 1% Async LLM-as-a-Judge    |
   | - Numeric SLIs only (TTFT)  |        | - PII Scrubbed -> S3 Iceberg |
   +-----------------------------+        +--------------+---------------+
                                                         |
                                                         v
   +-----------------------------------------------------+---------------+
   | Offline Eval Gate (CI/CD) <--- Curated Failure Cases & DPO Pairs    |
   | Golden Benchmarks + Red-Team Safety + Shadow Replay -> Model Deploy |
   +---------------------------------------------------------------------+
```

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Decode GPU Node Crash / NVLink ECC Error Mid-Stream** | Active streams on that node hang forever or fail with cryptic 500s. | Orchestrator detects gRPC stream reset (`< 1s`), reads tokens already flushed in Redis, and transparently **re-prefills `original_prompt + partial_output`** on a healthy replica to seamlessly finish the sentence (or emits a clean retryable error if ZDR/time-budget exceeded). |
| **KV-Cache OOM / Decode Pool Saturation** | Serving engine preempts/swaps KV blocks to CPU DRAM, causing ITL to spike from `20ms` to `250ms` for everyone. | Enforce **max active KV-HBM watermark (85%)** at the Model Router; shed `P2/P3` low-priority requests first, reroute `P0` Enterprise to overflow regional clusters, and enable fast model fallback (`Frontier -> Mid-Tier`) via circuit breakers. |
| **Input/Output Guardrail Service Timeout** | Either every chat stalls indefinitely (fail-closed) or unsafe content leaks unchecked (fail-open). | Tiered fail-policy: deterministic regex/PII checks run **in-process** (never fail). If ML classifier times out (`> 100ms`), retry once on a fast backup CPU model; Enterprise strict profiles **fail-closed** (`503 Retryable`), while low-risk non-PII fallback runs rule-based checks + strict async alert. |
| **Redis Cluster Shard Outage** | Rate limiting blocks all traffic; stream resume stops working. | **Degrade Gracefully:** (1) Rate limiter falls back to **in-memory local token buckets** per Orchestrator pod (`quota / N_pods` conservative cap) so traffic keeps flowing safely. (2) Streaming falls back to direct Gateway-to-Orchestrator pass-through (temporarily disabling reconnect resume until Redis recovers). |
| **Regional GPU Cluster Outage** | Complete downtime for users pinned to that region. | Geo-DNS / Anycast edge shifts traffic to peer regions; pre-warmed cross-region capacity holds `20–30%` headroom for `P0` Enterprise traffic while throttling `P2` Free traffic during failover. |

### Resiliency Patterns
- **Bulkheads Across Tenant Tiers & Workloads:** Separate GPU node pools and Redis rate-limit/stream partitions for `Enterprise P0`, `Consumer Interactive`, and `Async Summarization / Batch`. A consumer viral launch spike (e.g., new image/reasoning meme) can never degrade Enterprise API TTFT.
- **Strict End-to-End Deadlines & Backpressure:** Bound prefill queue wait (`max_queue_wait = 1.5s`) and total generation time (`max_stream_sec = 180s`). If a client stops reading TCP packets (slow consumer), the Edge Gateway drops the slow socket rather than letting send buffers exhaust gateway RAM; the Redis Stream continues safely until TTL.
- **Automated ZDR Canary Audits:** Run synthetic canary prompts containing unique canary tokens through ZDR test tenants every 15 minutes and continuously scan logs, Kafka topics, and S3 buckets—firing a **P0 security page** if a single canary token ever appears on persistent storage.

### Observability & Golden LLM SLIs
- **User Experience SLIs:** `TTFT` (p50/p95/p99 by model & prompt-length bucket), `ITL / TPOT` (p50/p99 tokens/sec), Stream Completion Rate (excluding user cancels), and Reconnect Resume Success Rate.
- **Inference Efficiency SLIs:** **Prefix KV-Cache Hit Rate (%)** (alert if drops below 60%—signals broken prefix stability or router hash bug!), GPU Model FLOPs Utilization (MFU), KV-Cache HBM Utilization (%), and **Cancel-to-Evict Latency** (`< 150ms` p99).
- **Safety & Quality SLIs:** Guardrail latency (p99 `< 30ms`), Block Rate spikes (detects adversarial attacks OR buggy over-blocking classifier deploys), Online Judge Hallucination Score, and Regenerate / Early-Cancel Ratio.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: Why disaggregate Prefill and Decode GPU pools instead of running continuous batching on a unified pool?**
> Prefill is **compute-bound** (parallel matrix multiplies across thousands of input tokens) while Decode is **memory-bandwidth-bound** (streaming model weights + KV cache for 1 token per step). On a unified GPU, inserting a 16K-token prefill into a batch stalls every co-located decode user for 300–600ms (jarring UI freezes), and you cannot independently scale prefill vs. decode ratios as average prompt lengths shift. Disaggregating them—transferring the KV cache over InfiniBand/RoCE RDMA in `< 20ms`—lets each pool optimize its own batch size, tensor parallelism, and SLO independently.

**Q2: A security researcher claims they can use Prefix KV-Cache timing differences to infer what prompts another enterprise tenant recently sent. How do you stop this?**
> That's a classic **cross-tenant KV-cache timing side-channel**: if Tenant B sends a guess and sees `120ms` TTFT instead of `600ms`, they infer Tenant A recently sent the same prefix. We eliminate this completely by **salting every KV-cache block hash with `tenant_id`** (so Tenant B can never match Tenant A's KV blocks; only the global immutable system prompt is shared, or nothing at all for regulated tiers) and assigning regulated Enterprise tenants to dedicated logical/physical GPU pools.

**Q3: How do reasoning / "thinking" models (e.g., o1/o3/Gemini Thinking that emit 15,000 hidden reasoning tokens before the first visible token) break your rate limiter and streaming design?**
> Three breaks happen immediately: (1) **TTFT** for visible text becomes 15–30 seconds—so we stream `event: thinking_progress` heartbeats every 1–2s to keep proxies/HTTP load balancers alive and show UI progress; (2) **Dual-Phase Rate Limiting** must reserve and bill *both* hidden reasoning tokens and visible output tokens (`reasoning_tok + visible_tok`), using a higher tier-specific reservation cap; and (3) **Context Memory** strips raw hidden reasoning chains from subsequent turns (storing only the final verified answer) so follow-up prompts don't explode the context window.

**Q4: How do you handle a user uploading a 200-page PDF (120,000 tokens) and asking 15 follow-up questions about it?**
> Never re-prefill 120K tokens on every follow-up! For single-document deep Q&A that fits in the model's long-context window, we pin the document as an **Explicit Context Cache** (offloading its ~19 GB KV cache to high-speed CPU DRAM / NVMe KV-cache tier like LMCache/Mooncake when idle between turns, and reloading it to GPU HBM in `< 150ms` via PCIe/RDMA on the next turn). If the user uploads 50 documents exceeding the context window, the Context Assembler automatically switches to **Hybrid RAG** (BM25 + Dense Vector retrieval + Cross-Encoder Reranking) to inject only the top-K grounded chunks.

**Q5: How do you support branching conversations (editing Turn 3 in a 10-turn chat and regenerating) without corrupting history or wasting KV cache?**
> Because our `messages` table uses a **`parent_message_id` DAG**, editing Turn 3 simply creates a sibling message node whose parent is Turn 2—leaving the original branch intact if the user toggles `< 1/2 >`. Better yet, because Turns 1–2 remain completely identical, our **Prefix-Aware KV Router** still hits the warm KV cache for Turns 1–2 and only prefills the edited Turn 3!

**Q6: We quantized our Frontier model from FP16 to FP8 to cut GPU costs by 40%, and all latency/error dashboards look green—yet Enterprise customers complain answers got "dumber." How do you catch and prevent this?**
> Standard infrastructure APM cannot detect semantic degradation. We gate every quantization or serving-engine upgrade behind (1) our **Offline Golden Eval Suite** measuring exact delta on coding (`pass@k`), structured JSON tool-calling, needle-in-a-haystack long-context recall, and calibrated LLM-as-a-Judge scores; (2) a **1% Shadow Traffic Replay** comparing FP16 vs. FP8 outputs head-to-head via pairwise judge preference before serving a single user; and (3) canary monitoring of online implicit quality proxies (**regenerate rate**, **early-cancel rate**, and **thumbs-down rate**) with automated rollback on >2σ drift.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | Split **Edge Streaming Gateway** (SSE, 350K conns), **Stateless Orchestrator** (policy, guardrails, rate limits), and **Disaggregated Prefill + Decode GPU Pools**. |
| **Streaming & Recovery** | **SSE + Redis Streams (`XADD`/`XREAD`, 26 GB RAM)** for zero-recompute mobile resume via `Last-Event-ID`; **Redis Pub/Sub + gRPC Cancel** aborts GPU decode in `< 150ms`. |
| **Context & KV Caching** | Bounded token budget + **epoch-batched async summarization** (preserves prefix stability!) + **tenant-salted Prefix-Aware KV Routing** (cuts prefill compute & TTFT by ~70%). |
| **Token Rate Limiting** | **Dual-Phase Redis Lua (GCRA):** Reserve `exact_in + est_out` upfront (RPM/TPM/concurrency) -> refund `est_out - actual_out` at stream end; priority queues + model fallback. |
| **Inline Guardrails** | **Parallel input pre-check** (regex PII vault + injection classifier hidden behind context load) + **16–32 token sliding-window output lookahead buffer** before client flush. |
| **Enterprise ZDR** | RAM-only non-persistent Redis pool, zero Kafka/disk payload writes, compile-safe redacted log types, CMEK encryption, tenant-salted KV isolation + 15-min canary leak audits. |
| **Data Model** | Sharded by `(tenant_id, conversation_id)`; messages stored as **`parent_message_id` DAG** (clean edits/regenerations); separate strongly consistent `tenant_policies` plane. |
| **Evals & Quality** | CI/CD **Offline Eval Gates** (golden benchmarks + red-team + shadow FP8/checkpoint replay) + **Opt-In Online Judge Sampling** & implicit signals (regen/cancel rate) flywheel. |
