# Design a Large-Scale Digital Asset Management (DAM) & Media Preview Pipeline (Creative Cloud)

> **Target Context:** Rich Media & Binary Pipelines (Adobe Creative Cloud, Apple iCloud/Photos Pro, Meta, Google)

---

## 1. Problem Overview & Core Architectural Tension

A Large-Scale Digital Asset Management (DAM) & Media Preview Pipeline is the backbone of creative clouds and enterprise media hubs. It ingests multi-gigabyte binary source files—layered Photoshop PSD/PSBs, 16-bit Camera RAW/DNG, 4K/8K ProRes and OpenEXR video clips, Illustrator/PDF layouts, and 3D glTF/USDZ scenes—and transforms them into instantaneously browsable previews, responsive edge renditions, searchable metadata and visual embeddings, non-destructive edit variants, and cryptographically verifiable provenance chains.

Three core architectural tensions make this pipeline uniquely hard at scale:

1. **Multi-Gigabyte Binary Ingestion vs. Sub-3-Second Interactive Previews:** Uploading a 4 GB layered PSD or a 10 GB 4K ProRes clip takes minutes over real-world networks, yet creative teams expect a crisp visual proxy in the workspace within `< 3 seconds`—and expect a 2 MB text-layer tweak not to trigger a full 4 GB re-upload.
2. **Hostile Parser Attack Surface vs. Compute Throughput Economics:** Native C/C++ media decoders (`ImageMagick`, `Ghostscript`, `FFmpeg`, `libraw`, `FreeType`, proprietary PSD/PDF engines) carry decades of memory-corruption CVEs (ImageTragick, heap overflows, pixel/zip bombs). Running them in shared containers risks cross-tenant RCE; isolating every job safely while keeping latency low and GPU utilization high requires microVM sandboxing and priority-laned DAG scheduling.
3. **Combinatorial Rendition Explosion vs. Edge Delivery Latency:** Serving dozens of widths, aspect crops, DPRs, color spaces (sRGB, Display-P3, CMYK), and codecs (AVIF, WebP, JPEG, HLS) across billions of assets creates a petabyte-scale storage bomb if eagerly pre-computed, yet pure on-the-fly rendering from multi-GB masters triggers origin CPU meltdowns and cache stampedes.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Resumable Content-Addressable Multi-GB Ingestion:** Direct-to-object-store multipart uploads with SHA-256 content addressing, cross-version chunk deduplication, and incremental PSD layer-delta uploads.
2. **Heterogeneous DAG Rendition & Enrichment Pipeline:** Automatically produce instant low-res proxies (`< 3s`), full color-managed/CMYK renditions, 4K adaptive HLS/DASH video proxies, EXIF/IPTC/XMP extraction, OCR, AI auto-tagging, and CLIP visual-search embeddings.
3. **Adaptive Edge Delivery & On-The-Fly Transformation:** Serve assets globally with automatic codec negotiation (`AVIF` / `WebP` / `JPEG`), dynamic resize, crop, and format conversion backed by CDN Origin Shield and request coalescing.
4. **Non-Destructive Edit Recipes & Asset Versioning:** Support Lightroom-style parametric edit graphs stored as tiny sidecar recipes without duplicating multi-GB masters, alongside immutable Git-like version history and rollback.
5. **Hybrid Search, Enterprise Rights & C2PA Provenance:** Enable multi-tenant structured metadata + visual similarity search, time-bound DRM/licensing enforcement with rapid global revocation, and C2PA cryptographic Content Credentials verification and re-signing across renditions.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Interactive Preview Latency** | `< 3s` p95 for image/PSD/PDF low-res proxy post-commit (`< 15s` first-frame proxy for 4K video). |
| **Edge Delivery Latency** | `< 30ms` p99 on CDN cache hit; `< 250ms` p99 on Origin Shield on-the-fly transform cache miss. |
| **Search & API Latency** | Metadata CRUD `< 100ms` p99; Hybrid EXIF + CLIP vector search `< 150ms` p99. |
| **Availability** | **99.99%** Media Delivery & CDN Edge; **99.95%** Upload, Version, and Search Control Plane. |
| **Consistency Model** | **Strong consistency (ACID)** for version pointers, CAS manifests, ACLs, rights, and C2PA claims; **eventual consistency** for async renditions (`< 3s` fast-lane, `< 5 min` 4K/AI) and search index (`< 5s`). |
| **Durability & Cost** | **11 nines (`99.999999999%`)** durability on master binaries; renditions are deterministically reproducible and eligible for LRU eviction or lifecycle tiering. |
| **Security & Isolation** | Hard VM-level isolation (**Firecracker / gVisor**) for all untrusted binary parsers; zero network egress inside parser sandboxes; tenant KMS envelope encryption and signed short-lived CDN tokens. |

### Out of Scope
- Real-time multiplayer pixel canvas editing (CRDT/OT brush strokes inside Photoshop/Figma).
- Live broadcast video ingest (RTMP/SRT low-latency streaming).
- Full browser-based non-linear video timeline rendering (multi-track NLE export).

---

## 3. Back-of-the-Envelope Estimations

Assume **Creative Cloud / Enterprise DAM** scale: **50M MAU**, **10M DAU**, **20M new asset versions uploaded/day** (~230 versions/sec avg, ~1,150/sec peak at 5x), and **10B existing historical assets** under management.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Daily Upload Mix (Net)** | 82% RAW/Photo/PDF (16.4M x 20 MB = 328 TB); 15% PSD/3D (3M x 250 MB logical, 60 MB net after ~76% delta dedup = 180 TB); 3% 4K ProRes/EXR (0.6M x 2.5 GB = 1.5 PB) | **~2.0 PB / day net** (~2.6 PB/day logical) |
| **Annual / 5-Yr Raw Growth** | 2.0 PB/day x 365 days (x 5 years) | **~730 PB/yr (~3.65 EB / 5 yr)** |
| **Ingest Bandwidth** | 2.0 PB / 86,400s (~23.1 GB/s avg); 5x peak | **~185 Gbps avg / ~925 Gbps peak** |
| **Canonical Renditions** | Pre-compute 256px thumb + 2048px preview + HLS proxy (~12% of raw net) | **~240 TB/day (~88 PB/yr)** |
| **Delivery Read Traffic** | 10M DAU x 300 previews/day = 3B req/day; 5x peak | **~35K QPS avg / ~175K QPS peak** |
| **Egress & Origin Load** | 175K QPS x 120 KB avg AVIF/WebP; 94% CDN hit rate | **~168 Gbps edge / ~10.5K QPS origin** |
| **Metadata & Vector Index** | 10B assets x 4 KB SQL/NoSQL; 10B x 1.2 KB int8 CLIP + HNSW | **~40 TB metadata / ~12 TB vectors** |
| **DAG Compute Budget** | Fast proxy (~0.5 vCPU-s); GPU CLIP (19.4M x 0.05s) + 4K video (0.6M x 10s) = ~7M GPU-s/day | **~600 vCPU fast-lane / ~80 avg, ~400 peak GPUs** |

### Architectural Implications
- **Binary Data Plane Must Bypass App Servers:** Pushing **925 Gbps** of multi-GB uploads through stateless API pods would incinerate NAT gateways, load balancers, and memory. Clients must talk to the Control Plane only for metadata/manifests and stream chunks **directly to Object Storage** via presigned multipart URLs.
- **Pre-Computing Every Rendition Matrix Is Financially Fatal:** Eagerly storing 20 sizes x 4 codecs multiplies storage by 5x–10x (**~10–20 PB/day**). We must pre-compute only **canonical intermediates** (256px thumb, 2048px flat preview, HLS video proxy) and synthesize long-tail sizes and codecs on-the-fly behind an **Origin Shield** layer.
- **Hot Previews + Cold Masters Save >75% Storage Cost:** Keeping **3.65 EB** of raw masters on hot S3 Standard (~$84M/month) is untenable. Tiering cold masters to Glacier Instant/Deep Archive after 30–180 days while keeping tiny 2048px previews (`~400 KB`) permanently hot gives instant browsing at a fraction of the cost.

---

## 4. Core Entities & Data Model

The data layer separates **strongly consistent control metadata** (who owns what version, which chunks compose it, what rights apply) from **immutable content-addressed binary storage** (the raw bytes themselves).

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Assets, Versions, Recipes, Rights, C2PA, Outbox** | **Sharded PostgreSQL** (sharded by `org_id`) | ACID updates to `head_version_id`, strict parent-version optimistic locking, co-located Transactional Outbox for guaranteed DAG dispatch. |
| **Master Chunks & Canonical Renditions** | **Object Storage (S3/GCS)** + Lifecycle Tiering | 11-nines durability, direct client multipart PUTs, native SHA-256 checksum enforcement, Glacier archival for old masters. |
| **CAS Chunk Reference Index & DAG State** | **DynamoDB / ScyllaDB** (keyed by `chunk_sha256` / `job_id`) | Single-digit ms high-throughput `BatchGetItem` dedup checks across millions of chunks/sec; linear write scaling for DAG step states. |
| **Hybrid Metadata + Visual Search** | **OpenSearch / Vespa** (tiered by `org_id`) | Combined BM25 (EXIF/IPTC/XMP/OCR/AI tags) + pre-filtered `int8` HNSW CLIP vector search in one query plane. |
| **Edge Policy & Render Coalescing** | **Redis Cluster + CDN Edge KV** | Sub-millisecond revocation lookup, hot manifest cache, and distributed singleflight locks at Origin Shield. |

### Concrete Schema Outline (PostgreSQL, Sharded by `org_id`)

```sql
-- 1. Logical Asset (Mutable head pointer, ACLs, rights, C2PA summary)
CREATE TABLE assets (
  org_id            UUID         NOT NULL,  -- Shard Key
  asset_id          UUID         NOT NULL,
  head_version_id   UUID,                   -- Points to latest immutable version
  mime_type         VARCHAR(128) NOT NULL,  -- e.g., image/vnd.adobe.photoshop
  status            VARCHAR(24)  NOT NULL,  -- UPLOADING|READY|QUARANTINED|DELETED
  rights_expires_at TIMESTAMPTZ,            -- Enforced in signed CDN tokens
  c2pa_status       VARCHAR(24)  NOT NULL DEFAULT 'NONE', -- VERIFIED|TAMPERED|NONE
  version           BIGINT       NOT NULL DEFAULT 1,      -- Optimistic lock
  PRIMARY KEY (org_id, asset_id)
);

-- 2. Immutable Asset Versions (Git-like DAG of binary snapshots)
CREATE TABLE asset_versions (
  org_id            UUID         NOT NULL,
  version_id        UUID         NOT NULL,
  asset_id          UUID         NOT NULL,
  parent_version_id UUID,                   -- Enables branching & rollback
  manifest_sha256   CHAR(64)     NOT NULL,  -- Points to CAS chunk manifest blob
  byte_size         BIGINT       NOT NULL,
  color_profile     VARCHAR(32)  NOT NULL,  -- sRGB|DisplayP3|AdobeRGB|CMYK
  c2pa_claim_hash   CHAR(64),               -- Cryptographic provenance binding
  created_by        UUID         NOT NULL,
  created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
  PRIMARY KEY (org_id, version_id)
);

-- 3. Non-Destructive Edit Recipes (Immutable sidecar parameter graphs)
CREATE TABLE edit_recipes (
  org_id            UUID         NOT NULL,
  recipe_id         UUID         NOT NULL,
  base_version_id   UUID         NOT NULL,
  recipe_hash       CHAR(64)     NOT NULL,  -- sha256(canonical_ops_json)
  ops_json          JSONB        NOT NULL,  -- Exposure, crop, LUT, watermark DAG
  created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
  PRIMARY KEY (org_id, recipe_id),
  UNIQUE (org_id, base_version_id, recipe_hash)
);

-- 4. Materialized Canonical Renditions (Track pre-computed derivatives)
CREATE TABLE renditions (
  org_id            UUID         NOT NULL,
  version_id        UUID         NOT NULL,
  recipe_hash       CHAR(64)     NOT NULL DEFAULT 'raw',
  profile_id        VARCHAR(32)  NOT NULL,  -- thumb_256|preview_2048|hls_1080p
  status            VARCHAR(20)  NOT NULL,  -- PENDING|READY|FAILED
  object_uri        TEXT,
  width             INT,
  height            INT,
  color_space       VARCHAR(24),            -- sRGB|DisplayP3
  PRIMARY KEY (org_id, version_id, recipe_hash, profile_id)
);

-- 5. Transactional Outbox (Atomic DAG trigger on version commit)
CREATE TABLE outbox_events (
  event_id          UUID         PRIMARY KEY,
  org_id            UUID         NOT NULL,
  topic             VARCHAR(64)  NOT NULL,  -- e.g., dam.asset.committed
  payload           JSONB        NOT NULL,
  published_at      TIMESTAMPTZ,
  created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
```

> **CAS Chunk Manifest (Stored in S3 keyed by `manifest_sha256`):** Maps logical file structure (e.g., PSD `header`, `embedded_preview`, `layer_01..layer_95`, or FastCDC byte ranges for ProRes/RAW) to ordered `chunk_sha256` digests, allowing identical layers across 50 versions to be stored exactly once.

---

## 5. API & System Interface Contract

All control-plane writes require `Authorization: Bearer <JWT>`, tenant context `X-Org-Id`, and an `Idempotency-Key` header (cached 24h) to guarantee retry-safe commits.

### 1. Initiate Resumable / Delta Upload Session
```http
POST /v1/uploads/sessions
Idempotency-Key: up_sess_org42_9b1f0a
X-Org-Id: org_42
```
**Request (Client sends structure-aware or FastCDC chunk hashes):**
```json
{
  "asset_id": "ast_8810",
  "parent_version_id": "ver_004",
  "filename": "campaign_hero_v5.psd",
  "mime_type": "image/vnd.adobe.photoshop",
  "total_bytes": 4294967296,
  "chunks": [
    {"idx": 0, "role": "psd_preview", "sha256": "a1b2...", "size": 3145728},
    {"idx": 1, "role": "psd_layer_1", "sha256": "c3d4...", "size": 16777216},
    {"idx": 2, "role": "psd_layer_2", "sha256": "e5f6...", "size": 8388608}
  ]
}
```
**Response (`201 Created` — Only missing chunks receive presigned S3 PUT URLs):**
```json
{
  "session_id": "sess_5512",
  "deduped_chunks": [1],
  "upload_targets": [
    {
      "idx": 0,
      "priority": "FAST_PREVIEW",
      "put_url": "https://s3-cas.example.com/chunks/a1/b2/...?sig=...",
      "headers": {"x-amz-checksum-sha256": "obJS..."}
    },
    {
      "idx": 2,
      "priority": "NORMAL",
      "put_url": "https://s3-cas.example.com/chunks/e5/f6/...?sig=..."
    }
  ]
}
```

### 2. Commit Upload & Trigger Preview DAG
```http
POST /v1/uploads/sessions/{session_id}:commit
Idempotency-Key: commit_sess_5512
If-Match: "version-4"
```
*Server verifies all chunks exist in CAS/S3, writes the immutable `manifest_sha256`, commits `asset_versions` + `outbox_events` in one PG shard transaction, and returns `202 Accepted` with `version_id` and an SSE/WebSocket progress token.*

### 3. Save Non-Destructive Edit Recipe (Zero Binary Re-Upload)
```http
POST /v1/assets/{asset_id}/versions/{version_id}/recipes
Idempotency-Key: rcp_8810_v5_crop1
```
**Request:**
```json
{
  "ops": [
    {"op": "exposure", "ev": 0.65},
    {"op": "crop", "box": [0.05, 0.10, 0.90, 0.85]},
    {"op": "lut", "id": "kodak_portra_400_v2"},
    {"op": "output_color", "space": "DisplayP3"}
  ]
}
```
*Returns `201 Created` with deterministic `recipe_hash` immediately usable in CDN delivery URLs.*

### 4. Adaptive Edge Media Delivery & On-The-Fly Transform
```http
GET https://cdn.dam.example.com/v1/org_42/ver_005/rcp_7f3a?w=1200&fit=cover&q=82&sig=eyJ...
Accept: image/avif,image/webp,image/png,*/*
```
*Returns `200 OK`, `Content-Type: image/avif`, `Vary: Accept`, `Surrogate-Key: org_42 ast_8810 ver_005`, and `Cache-Control: public, max-age=31536000, immutable` (short-lived Edge JWT enforces access & rights expiration before serving cached bytes).*

### 5. Hybrid Metadata + Visual Semantic Search
```http
POST /v1/search/assets
```
**Request:**
```json
{
  "query_text": "minimalist warm studio sneaker shot",
  "filters": {"mime_family": ["image", "psd"], "rights_active": true, "color_profile": "CMYK"},
  "cursor": "eyJzY29yZSI6MC44OX0=",
  "limit": 40
}
```

---

## 6. High-Level Design (HLD) — Working Baseline

The baseline separates **Control Metadata**, **Direct-to-CAS Binary Storage**, **Sandboxed Heterogeneous DAG Processing**, and **Shielded Edge Delivery** so massive uploads never starve interactive previews or global reads.

```text
  [Desktop/Web Client]
     |            | (1. Direct Presigned PUTs: Chunks -> S3 CAS)
     |            +-----------------------------------------------+
     v (Metadata, Dedup Check, Commit, Search)                    |
+----+-----------------------+         +--------------------------v----+
| API Gateway / Auth / Quota |         | Object Store (S3 CAS + Tier)  |
+----+---------------+-------+         | - Content-Addressed Chunks    |
     |               |                 | - Canonical Previews (2048px) |
     v               v                 | - Cold Masters (Glacier)      |
+----+--------+ +----+-------------+   +------+-----------------+------+
| Upload &    | | Search & Rights  |          ^                 |
| Version Svc | | Service          |          |                 |
+----+--------+ +----+-------------+          | (Read/Write)    |
     |               |                        |                 |
     v               v                        |                 |
+----+--------+ +----+-------------+          |                 |
| Sharded PG  | | Vespa/OpenSearch |          |                 |
| + Outbox    | | (EXIF + CLIP)    |          |                 |
+----+--------+ +------------------+          |                 |
     | (CDC)                ^                 |                 |
     v                      |                 |                 |
+----+----------------------+---+             |                 |
| Kafka Bus + DAG Orchestrator  |             |                 |
+--+------------+------------+--+             |                 |
   | Lane 0     | Lane 1     | Lane 2         |                 |
   | (<3s CPU)  | (Heavy)    | (GPU/AI)       |                 |
   v            v            v                |                 |
+--+---------+ +------------+ +-----------+   |                 |
| Firecracker| | Firecracker| | GPU Pool  |---+                 |
| Fast Proxy | | CMYK/PDF/3D| | Video/CLIP|                     |
+------------+ +------------+ +-----------+                     |
                                                                v
  [Global Users] <--> [CDN Edge PoPs] <--> [Origin Shield + libvips]
                       (Auth, AVIF/WebP     (Singleflight Coalesce,
                        Format Negot.)       On-the-Fly Resize/Edit)
```

### Write Path Walkthrough (Multi-GB Asset Commit -> Instant Proxy -> Full DAG)
1. **Local Chunking & Dedup:** The client chunks the file (structure-aware PSD layers or FastCDC blocks), computes SHA-256 hashes, and calls `POST /v1/uploads/sessions`. The Upload Service checks the CAS Index and returns presigned S3 PUT URLs **only for missing chunks**.
2. **Preview-First Upload:** The client uploads the small `psd_preview` / header chunk first (enabling an optimistic draft preview immediately) and streams remaining multi-GB chunks in parallel directly to S3.
3. **Atomic Commit:** On completion, the client calls `:commit`. The Version Service verifies chunk hashes, persists the immutable CAS manifest, updates `assets.head_version_id`, and inserts `dam.asset.committed` into `outbox_events` inside one Postgres shard transaction.
4. **Fast-Lane Proxy (`< 3s`):** The DAG Orchestrator routes the commit first to **Lane 0 (Firecracker Fast Proxy)**. A pre-warmed microVM extracts the embedded preview or decodes the header, writes `thumb_256` and `preview_2048` (sRGB) to S3, updates `renditions`, and pushes an SSE notification to the UI.
5. **Background Enrichment:** In parallel, **Lane 1** runs full CMYK/ICC rasterization, PDF page fan-out, EXIF/IPTC/XMP extraction, and C2PA signature verification; **Lane 2 (GPU)** generates GOP-parallel HLS video proxies, 768-dim CLIP embeddings, and AI tags, indexing results into Vespa/OpenSearch.

### Read Path Walkthrough (Global Adaptive Asset Delivery)
1. A browser or app requests a signed CDN URL with target dimensions (`w=1200`) and sends `Accept: image/avif,image/webp,*/*`.
2. **CDN Edge Worker** validates the short-lived HMAC/JWT signature and checks `rights_expires_at` + Edge revocation list (`< 2ms`), normalizes `Accept` into `avif | webp | jpeg`, and checks the Edge cache (~94% hit rate, `< 30ms`).
3. On cache miss, Edge forwards to the regional **Origin Shield**, which uses **singleflight request coalescing** so 1,000 concurrent misses trigger only one backend transform.
4. The **On-The-Fly Image Resizer (`libvips`)** fetches the hot `2048px` canonical preview (not the 4 GB PSD!), applies any sidecar `edit_recipe` ops, resizes, encodes to AVIF/WebP, preserves/appends C2PA metadata if required, and streams the result back to Shield + Edge for caching.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline handles clean happy-path uploads. At Creative Cloud scale, five brutal realities break naive pipelines: multi-GB re-saves, weaponized binary files, rendition stampedes, non-destructive edits with legal provenance, and exabyte storage economics. Let's solve each one systematically.

---

### Deep Dive 1: Content-Addressable Multi-Gigabyte Resumable Ingestion & PSD Layer-Delta Uploads

#### The Bottleneck & Failure Scenario
A senior designer opens a **4 GB layered PSD** with 120 layers, adjusts a single 2 MB headline text layer, and hits Cmd+S ten times an hour. Naive file uploads re-transmit **40 GB/hour** over hotel Wi-Fi, fail midway on TCP resets, and bloat storage by 10x. Worse, even standard fixed-block chunking (splitting every 8 MB) breaks on binary formats like PSD or TIFF: inserting 4 KB inside Layer 3 shifts every byte offset after Layer 3, invalidating the hashes of all 117 unchanged layers.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. App-Proxied Upload** | Easy auth/checksum inspection. | Melts API servers at 925 Gbps; doubles network egress cost. | Tiny `< 10 MB` avatars. |
| **B. Standard S3 Multipart (Fixed 8 MB)** | Resumable; direct to S3. | Byte-shift invalidates all subsequent chunks on minor edits; zero cross-version dedup. | Immutable one-shot video uploads. |
| **C. Content-Addressable Storage (CAS) with Structure-Aware PSD Layer Chunking + FastCDC** | 75–98% bandwidth & storage savings on edits; instant resume across disconnects; preview-first upload. | Requires client SDK chunker, CAS reference index, and safe async garbage collection. | **Chosen Approach** (Creative Cloud / Dropbox / Frame.io). |

#### Concrete Mechanics
1. **Two-Tier Client Chunking:**
   - **Structure-Aware Chunking (PSD/PSB/PDF/glTF):** The desktop/web SDK parses lightweight binary container headers locally. For PSD/PSB, each layer record and channel image data block becomes an independent content-addressed chunk (`sha256(layer_bytes)`). Editing Layer 47 leaves Layers 1–46 and 48–120 byte-identical—the client uploads only **1 delta chunk + updated header**.
   - **FastCDC (Content-Defined Chunking) for RAW/ProRes/Unstructured Blobs:** Uses a fast Gear rolling hash (min 4 MB, avg 8 MB, max 16 MB) to place chunk boundaries on content patterns rather than fixed offsets, localizing byte insertions to 1–2 chunks.
2. **Preview-First Optimistic Pipeline:** The SDK tags Chunk 0 (`psd_preview` composite, EXIF JPEG thumbnail, or first MP4 `moov`/IDR keyframe) as `FAST_PREVIEW` and uploads it first. The server renders a draft UI thumbnail within 1–2 seconds *while* the remaining 4 GB streams in parallel.
3. **End-to-End Integrity & Resumability:** Every presigned PUT carries `x-amz-checksum-sha256` so S3 rejects corrupted transit bytes at the edge. If Wi-Fi drops at 78%, the client resumes by re-querying `GET /uploads/{id}` and uploading only uncommitted chunks.

```text
  [4 GB PSD v5: Only Layer 47 Edited]
                 |
                 v  (Local Structure-Aware Chunker)
  +--------------+--------------+--------------+---------------+
  | Preview (3MB)| Layers 1..46 | Layer 47 NEW | Layers 48..120|
  | sha: a1b2    | (UNCHANGED)  | sha: f9e8    | (UNCHANGED)   |
  +------+-------+------+-------+------+-------+-------+-------+
         |              |              |               |
         +--------------+--------------+---------------+
                        v
          [POST /uploads/sessions: Batch CAS Check]
            -> Layers 1..46 & 48..120 ALREADY IN S3!
            -> Presigned PUTs returned ONLY for a1b2 & f9e8
                        |
                        v
    [Upload 11 MB Total Instead of 4,096 MB (99.7% Saved!)]
                        |
                        v
     [Commit: New Immutable Manifest -> PG Outbox -> DAG]
```

---

### Deep Dive 2: Heterogeneous DAG Rendition Pipeline & Untrusted Parser Sandboxing

#### The Bottleneck & Failure Scenario
Two production disasters constantly threaten media pipelines:
1. **Weaponized Media Exploits:** Creative platforms accept arbitrary files from external agencies and untrusted clients. Parsing PSD, PDF, SVG, TIFF, EPS, or embedded TrueType fonts invokes millions of lines of unsafe C/C++ code (`ImageMagick`, `Ghostscript`, `libvips/libraw`, `FFmpeg`). A crafted 50 KB file can trigger an RCE (like ImageTragick) to steal IAM credentials from instance metadata (`169.254.169.254`), or detonate a **decompression/pixel bomb** (e.g., 100K x 100K 16-bit PNG expanding to 80 GB of RAM) that OOM-kills co-located worker pods.
2. **Head-of-Line Blocking Across Media Types:** A single 50 GB 4K ProRes video transcode or 300-page print PDF takes 2–5 minutes, while a photo thumbnail takes 150ms. Putting both in one shared queue destroys the `< 3s` preview SLO whenever a studio dumps a batch of video rushes.

#### Trade-Off Matrix (Untrusted Parser Isolation)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Shared Docker / K8s Pods** | Sub-50ms startup; zero virtualization overhead. | Shared Linux kernel; single kernel/seccomp bypass yields host & cross-tenant RCE. | Never for untrusted multi-tenant binary decoders. |
| **B. Dedicated EC2 VM per Job** | Strong hypervisor boundary. | 30–60s cold boot obliterates `< 3s` SLO; terrible bin-packing cost. | Long-running batch jobs only. |
| **C. Pre-Warmed Firecracker microVMs (CPU) + gVisor/Dedicated Sandboxed GPU Workers** | Hardware KVM boundary (separate kernel per job); `< 125ms` snapshot boot; zero network; cheap density. | Needs snapshot manager and virtio/vsock data proxy to pass bytes safely. | **Chosen Approach** (AWS Lambda / Adobe / Figma grade). |

#### Concrete Mechanics
1. **Zero-Trust MicroVM Sandbox Design:**
   - Every parser execution runs inside an ephemeral **Firecracker microVM** restored from a pre-warmed memory snapshot (`< 125ms`) and **destroyed after a single untrusted asset** (never reused across tenants).
   - **No Network Interface (`eth0` absent):** The microVM cannot reach the internet, VPC, or metadata service. The host daemon fetches input chunks from S3, exposes them read-only over a bounded `virtio-vsock` / `tmpfs` buffer, and reads rendered output pixels back after validating magic bytes and dimensions.
   - **Hard Resource Ceilings:** Pre-parse header dimensions before pixel allocation (`max_pixels <= 250MP`, `max_ram = 2 GB`, `wall_timeout = 10s` on Lane 0). If a bomb trips limits, the host hypervisor `SIGKILL`s the microVM cleanly with zero neighbor impact.
2. **Heterogeneous Priority-Laned DAG:**
   - **Lane 0 — Instant Preview (CPU Firecracker, `< 3s` SLO):** Extracts embedded preview/first keyframe -> `256px` thumb + `2048px` sRGB smart preview. Reserved capacity; bulk migrations cannot enter Lane 0.
   - **Lane 1 — Heavy CPU / Color & Document Fan-Out (`< 60s`):** Full PSD compositing, 16-bit RAW demosaicing, ICC color-profile conversion (CMYK/AdobeRGB -> Display-P3/sRGB), EXIF/IPTC/XMP parsing, C2PA verification, and **parallel PDF page fan-out** (a 200-page PDF splits into 20 workers x 10 pages each).
   - **Lane 2 — GPU Video & AI Enrichment (`< 5 min`, Spot-Friendly):** For 4K ProRes/EXR, a lightweight splitter probes GOP keyframes and fans out 10s segments across NVENC/NVDEC GPU workers (**split-and-stitch** cuts a 10-min transcode to ~25 seconds), while a batched TensorRT/Triton GPU pool runs **CLIP ViT-L/14 embeddings**, auto-tagging, and OCR.

```text
                    [Kafka: dam.asset.committed]
                                 |
                    [DAG Orchestrator & Router]
          +----------------------+----------------------+
          | Priority 0           | Priority 1           | Priority 2
          | (< 3s SLO)           | (Heavy CPU)          | (GPU / Spot)
          v                      v                      v
  +-------+--------+     +-------+--------+     +-------+--------+
  | Lane 0: CPU    |     | Lane 1: CPU    |     | Lane 2: GPU    |
  | Firecracker VM |     | Firecracker VM |     | Split-Stitch   |
  | (No eth0, 10s) |     | CMYK/RAW/XMP/  |     | 4K HLS + CLIP  |
  | -> 256 & 2048  |     | PDF Fan-Out    |     | AI Auto-Tags   |
  +-------+--------+     +-------+--------+     +-------+--------+
          |                      |                      |
          v                      v                      v
   [UI Live SSE!]         [S3 Renditions]      [Vespa Hybrid Index]
```

---

### Deep Dive 3: On-The-Fly Edge Image Resizing & Format Negotiation vs. Pre-Computed Renditions

#### The Bottleneck & Failure Scenario
A global e-commerce brand stores 10M product assets in our DAM and embeds them across web, iOS, Android, email, and print portals. Each surface wants a different width (`w=240, 480, 720, 1200, 1920`), crop, DPR (`1x/2x`), and modern codec (`AVIF` saves ~50% bytes over JPEG; `WebP` saves ~30%). Pre-computing all permutations explodes storage by 5x–10x and wastes compute on sizes nobody ever views. Conversely, rendering on-the-fly directly from a 4 GB PSD or 80 MB RAW on cache miss takes 5–10 seconds and triggers **cache stampedes** when a viral campaign page launches across 300+ global CDN PoPs simultaneously.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Eager Full Pre-Computation** | Zero origin CPU on read; predictable read latency. | 5x–10x PB storage explosion; adding a new codec (AVIF/JXL) forces re-rendering 10B assets. | Fixed small thumbnail grids only. |
| **B. Pure On-The-Fly from Raw Masters** | Zero rendition storage overhead; instant codec rollout. | Catastrophic tail latency (seconds to decode PSD/RAW); extreme origin CPU & stampede risk. | Tiny low-traffic internal tools. |
| **C. Hybrid: Pre-Computed Canonical Intermediate (`2048px`) + Shielded On-The-Fly Resizer (`libvips`) + Edge Negotiation** | 90% storage savings vs eager; `< 40ms` resize latency; seamless AVIF/WebP rollout; stampede-proof. | Requires Origin Shield coalescing, URL signature enforcement, and dimension bucketing. | **Chosen Approach** (Adobe AEM Dynamic Media / Cloudflare / Meta). |

#### Concrete Mechanics
1. **The `2048px` Canonical Intermediate Secret Weapon:** Lane 0/1 always pre-computes a flat, color-corrected `2048px` lossless/near-lossless intermediate (~400 KB–1.5 MB). When a user asks for `w=800&fmt=avif`, the Origin Shield resizer reads the tiny `2048px` intermediate—never the 4 GB PSD—and streams it through **`libvips`** (demand-driven horizontal pixel pipeline using ~25 MB RAM vs ImageMagick's full-image frame buffer), finishing in **20–45ms**. Requests larger than `2048px` or requesting print CMYK fall back to the master (or a cached high-res intermediate).
2. **CDN Edge Format Negotiation & Cache-Busting Defense:**
   - **Normalized Cache Key:** Edge Workers parse `Accept` into strictly 3 buckets (`avif` > `webp` > `jpeg`) and include the bucket in the cache key so `Vary: Accept` never fragments caches across browser user-agents.
   - **Signed Transform URLs + Width Bucketing:** Every transform URL is HMAC-signed (or restricted to predefined tenant transform profiles / quantized width steps like `320, 640, 960, 1280, 1920`) so attackers cannot DoS the resizer by crawling `?w=501`, `?w=502`, `?w=503`...
3. **Origin Shield + Singleflight Request Coalescing:** All 300+ global Edge PoPs funnel misses to 3–4 regional **Origin Shields**. When 5,000 Edge PoPs simultaneously miss on a newly launched hero banner, Origin Shield collapses all 5,000 requests for `(ver_005, rcp_7f3a, w=1200, avif)` into **one** `libvips` render and fans the resulting bytes back to every waiter.

```text
  [5,000 Concurrent Users -> 300 Global Edge PoPs]
                         |  (Cache Miss on Cold Hero Banner)
                         v
         +---------------+---------------+
         | Regional CDN Origin Shield    |
         | Singleflight Coalescer:       |
         | 5,000 reqs -> 1 Backend Call! |
         +---------------+---------------+
                         | (1 Render Request)
                         v
         +---------------+---------------+
         | Stateless libvips Resizer     | <-- Reads 2048px Canonical
         | (Crop + Recipe + AVIF Encode) |     Preview from S3 (~35ms)
         +---------------+---------------+
                         | (Streamed Response)
                         v
         [Cached at Origin Shield + All 300 Edge PoPs]
```

---

### Deep Dive 4: Non-Destructive Edit Recipes, Versioning & Enterprise Rights / C2PA Content Credentials

#### The Bottleneck & Failure Scenario
Creative teams rarely settle on one version: photographers tweak exposure, white balance, and crops across 20 Lightroom presets; marketing localizes 15 aspect ratios with regional watermarks. Materializing a full 150 MB binary per tweak destroys storage and forfeits editability. At the same time, enterprise DAMs carry strict legal requirements: (1) an expired stock-photo license must stop serving immediately, and (2) AI-assisted edits and authentic camera captures must preserve cryptographically verifiable **C2PA Content Credentials** so downstream publishers can prove origin and edit history.

#### Trade-Off Matrix (Non-Destructive Editing)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Destructive Overwrite / Full Binary Copy per Edit** | Simple read path (static file). | Massive storage blowup; irreversible edits; slow save latency. | Consumer throwaway photo filters. |
| **B. Pure Client-Side WebGL Rendering** | Zero server compute for edits. | Browser must download 100 MB RAW; breaks SEO/HTML `<img>` tags & mobile performance. | Local desktop/WebGL editor viewport only. |
| **C. Immutable Base Version + Sidecar JSON Edit Recipe + Deterministic Materialized Cache** | 2 KB per variant; instant undo/branching; renders seamlessly at Origin Shield; full edit history. | Recipe evaluator must be deterministic & versioned across engine upgrades. | **Chosen Approach** (Lightroom Cloud / AEM). |

#### Concrete Mechanics
1. **Deterministic Edit Recipe DAG:** An edit recipe is a small, immutable, canonicalized JSON document (`{engine_ver: "v4", ops: [...]}`) hashed to `recipe_hash`. Lightweight parametric ops (exposure, contrast, crop, LUT, watermark) run dynamically at the Origin Shield Resizer on top of the `2048px` canonical preview and cache immutably under `(version_id, recipe_hash, w, fmt)`. Heavy pixel-mutating ops (PSD layer synthesis, Generative AI Fill) commit a new immutable `asset_version` pointing to `parent_version_id`, forming a Git-like DAG where rollback is a single ACID update to `assets.head_version_id`.
2. **Rights Expiration & Sub-Second Revocation:** Never issue unauthenticated infinite URLs for rights-managed assets. Cache objects at CDN with long immutable TTLs (`max-age=31536000`) for high hit rates, **gated by an Edge Worker JWT check** (`exp = min(now + 15m, rights_expires_at)`). On emergency legal takedown or rights revocation, push `asset_id` to global Edge KV (`< 5s` propagation) AND fire a CDN **`Surrogate-Key: ast_8810`** purge—instantly invalidating every width, format, and recipe variant derived from that asset in one call.
3. **C2PA Content Credentials (Chain of Custody):** On ingest (Lane 1), verify the asset's embedded **C2PA JUMBF manifest** (X.509 certificate chain + SHA-256 hard binding of binary bytes) and store verification status (`VERIFIED | TAMPERED | NONE`) plus perceptual soft-binding fingerprint. When the pipeline generates a rendition or applies an edit recipe (including AI generative edits), the **C2PA Signer Service** (backed by HSM/KMS signing keys + RFC 3161 Timestamp Authority) embeds a new signed manifest referencing the parent asset as a `c2pa.parentOf` ingredient and declaring exact actions (`c2pa.cropped`, `c2pa.color_adjustments`, `c2pa.ai_generated`).

```text
  [Master RAW v1 (Camera C2PA Cert)]
          |
          +--> [Edit Recipe A: 2 KB JSON (Crop + Exposure)]
          |        -> Rendered on-the-fly from 2048px preview
          |        -> HSM C2PA Signer appends "c2pa.edited" claim
          |
          +--> [Heavy AI GenFill -> Immutable Asset Version v2]
                   -> parent_version_id = v1
                   -> HSM C2PA Signer appends "c2pa.ai_generated"
```

---

### Deep Dive 5: Multi-Tenant Hybrid Search (EXIF/XMP + CLIP Vectors) & Exabyte Lifecycle Tiering

#### The Bottleneck & Failure Scenario
Creative Cloud spans 1M+ small agencies and mega-enterprises (Disney, Nike) managing 10B total assets. Two problems collide here:
1. **Multi-Tenant Vector Search Skew:** Putting all 10B CLIP embeddings into one shared HNSW graph with post-filtering fails catastrophically: if Tenant X owns 0.001% of assets, top-100 global ANN search returns 0 results for Tenant X! Conversely, spinning up 1M isolated OpenSearch clusters is operationally impossible.
2. **Exabyte Cold Storage Economics:** Retaining 5 years of 2.0 PB/day raw masters (**3.65 EB**) on S3 Standard would cost **~$84M/month**, crushing gross margins even though 90% of master binaries are rarely downloaded after 90 days.

#### Trade-Off Matrix (Multi-Tenant Vector + Metadata Search)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Single Global HNSW + Post-Filter** | Simple single index. | Near-zero recall for small tenants; noisy-neighbor latency; ACL leakage risk. | Single-tenant consumer apps only. |
| **B. Dedicated Cluster per Tenant** | Perfect isolation & recall. | Unmanageable operational & memory overhead across 1M SMB orgs. | Top 0.1% enterprise whales only. |
| **C. Tiered Multi-Tenant Vespa/OpenSearch: Tenant-Routed Shards + Pre-Filtered `int8` HNSW/IVF + Dedicated Enterprise Pools** | High recall for both tiny and whale tenants; 4x RAM reduction via `int8`; strict `org_id` routing. | Requires tenant-tier routing directory and re-sharding promotion when SMBs grow. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Hybrid Retrieval & Ranking:** SMB tenants share pooled clusters routed by `hash(org_id)` with **pre-filtered** tenant-scoped inverted lists + quantized `int8` 768-dim CLIP vectors (4x less RAM, `< 1%` recall drop). Enterprise whales (>50M assets) get dedicated index partitions. Queries execute structured filter + BM25 lexical search (EXIF camera/lens, IPTC rights, XMP keywords, OCR text, AI tags) in parallel with pre-filtered CLIP ANN similarity, merging top-K via **Reciprocal Rank Fusion (RRF)** in `< 150ms` p99.
2. **Hot-Proxy / Cold-Master Storage Tiering:**
   - **Days 0–30:** Master CAS chunks live in **S3 Standard** (active editing).
   - **Days 30–180:** Unaccessed chunks auto-transition to **S3 Infrequent Access**.
   - **Days 180+:** Cold master chunks transition to **Glacier Instant Retrieval / Deep Archive** (6x–23x cheaper per GB!).
   - **Zero-Latency Browsing Illusion:** Because `thumb_256` (~15 KB), `preview_2048` (~400 KB), metadata, and CLIP vectors remain **permanently hot**, creators can search, preview, zoom, share, and apply non-destructive recipes to 5-year-old 4K/PSD archives instantaneously. Glacier thaw is triggered asynchronously *only* when a user explicitly downloads the original multi-GB master or requests a >2048px print export.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Poison-Pill / Malicious Asset (CVE or 80 GB Pixel Bomb)** | OOM-kills worker pool; consumer lag stalls all previews; potential RCE. | Ephemeral **Firecracker microVM** (no network, 2 GB RAM, 10s wall cap) kills job cleanly. Bounded retry (max 2 on distinct host) -> move to **Quarantine DLQ**, mark asset `QUARANTINED`, alert SecOps; queue never stalls. |
| **GPU Spot Preemption During 4K ProRes Transcode** | 40-min video restarts from 0%; wastes GPU spend. | **GOP-aligned split-and-stitch** writes each 10s HLS segment idempotently to S3; preempted worker loses at most 10s of compute and another spot GPU resumes only missing segments. |
| **Enterprise Bulk Migration (50M Assets Overnight)** | Floods DAG & DB; breaks `< 3s` preview SLO for interactive users. | **Strict Priority Bulkheads:** Separate Kafka topics & worker pools (`Tier 0 Interactive > Tier 1 Team Sync > Tier 2 Bulk Migration`) + per-org token bucket quotas; Tier 2 scales only on idle/spot capacity. |
| **Origin Shield / Resizer Overload or Outage** | Dynamic URLs return 502/504; broken images across customer sites. | CDN serves `stale-while-revalidate` / `stale-if-error`; on hard miss, Edge Worker falls back gracefully to serving the pre-computed static `2048px` canonical preview directly from S3 (slightly larger bytes, zero broken images!). |
| **Abandoned Multipart Uploads & Orphaned CAS Chunks** | Petabytes of leaked S3 storage billing. | S3 Lifecycle aborts incomplete multipart uploads after 7 days; async **Mark-and-Sweep CAS GC** reclaims unreferenced chunks only after a **14-day grace period** (see Curveball Q4). |
| **Regional Cloud Outage** | Uploads or metadata reads fail in affected region. | Multi-AZ synchronous Postgres standby (`RPO = 0`, failover `< 30s`); async cross-region S3 replication (`RPO < 15m`) for enterprise masters; Active-Active global CDN continues serving cached hot assets unaffected. |

### Resiliency Patterns
- **Circuit Breakers on Enrichment Dependencies:** If the external AI tagging cluster, OCR service, or C2PA Timestamp Authority (TSA) degrades, circuit breakers trip so core Lane 0 previews and uploads succeed immediately while failed enrichment stages queue for async backfill.
- **Deterministic Idempotency Everywhere:** Every DAG node writes outputs keyed by `(version_id, profile_id)` and checks `renditions.status == 'READY'` before executing, making Kafka redeliveries and workflow retries completely safe.

### Observability, Security & Compliance
- **Golden SLIs & Alerts:**
  - *User Experience:* `time_to_first_preview` (p95 `< 3s`), Edge TTFB (`< 30ms`), Origin Shield coalescing ratio (`> 5:1` during spikes), CDN cache hit ratio (`> 94%`).
  - *Pipeline Health & Cost:* Firecracker sandbox kill/OOM/timeout rate (spike signals active attack or bad decoder deploy!), Lane 0 vs Lane 2 queue lag, CAS deduplication ratio (`bytes_saved / logical_bytes`), and GPU utilization.
- **Distributed Tracing:** Propagate `asset_trace_id` from Upload Session -> Commit Outbox -> Kafka -> Firecracker Host -> S3 Put -> Search Indexer so on-call engineers can trace any stuck multi-GB asset in seconds.
- **Security & Compliance:** Tenant-isolated KMS envelope encryption (BYOK for enterprise tiers), immutable audit logs for every download/share/rights override, and automated malware/CSAM perceptual hash scanning on ingest before public sharing is enabled.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: A malicious user uploads a 50 KB "decompression bomb" PNG/SVG/PDF that expands to 50 GB in RAM—how do you stop it from taking down your pipeline?**
> Defend in depth across three layers: (1) **Header Pre-Flight Gate** outside the decoder rejects files whose declared pixel dimensions (`width * height > 250MP`), SVG entity expansion depth, or compressed-to-uncompressed ratio exceed hard thresholds before allocating frame buffers. (2) **Firecracker microVM Isolation** caps guest RAM (2 GB), disk, and wall time (10s) with zero network access so an undetected bomb crashes only its throwaway microVM. (3) **Poison-Pill Quarantine** limits retries to 2 attempts before quarantining the asset so it can never poison-loop a partition.

**Q2: How do you handle an enterprise customer migrating 50 million legacy assets over a weekend without degrading `< 3s` previews for everyone else?**
> Enforce **Priority Bulkheads and Per-Org Quotas**. Ingestion APIs tag bulk migration sessions as `priority=BULK`, routing their commits to a dedicated `dam.bulk.committed` Kafka topic consumed exclusively by an autoscaling spot worker pool—never sharing queues or CPU/GPU slots with `Lane 0 Interactive`. Simultaneously, apply per-org rate limits on PG/Vespa indexing writes and temporarily defer low-priority CLIP/AI enrichment until off-peak hours.

**Q3: Why not run 100% of image resizing directly inside CDN Edge Workers (WebAssembly) instead of a regional Origin Shield cluster?**
> Two hard limits: **Compute/Memory Ceiling & Cache Efficiency**. Edge Worker isolates (Cloudflare Workers / Fastly Compute) enforce tight CPU time (`10–50ms`) and memory (`128 MB`) caps—decoding a 16-bit Display-P3 image, running a 3D LUT edit recipe, and encoding **AVIF** (which is 5x–10x heavier than JPEG) easily exceeds Edge limits. Furthermore, doing transforms at 300+ Edge PoPs duplicates work 300x on a cold viral asset, whereas a regional **Origin Shield** runs native SIMD `libvips`, coalesces all 300 PoPs into 1 render, and caches the result centrally.

**Q4: How do you safely garbage-collect deduplicated CAS chunks without accidentally deleting a chunk that another user is referencing in an in-flight upload?**
> Never rely on naive synchronous `ref_count == 0 -> DELETE` (classic ABA race where User A deletes version 1 right as User B's dedup check sees the chunk exists and omits uploading it!). Instead, use **Two-Phase Lease-Protected Mark-and-Sweep GC**: (1) When a dedup check returns `chunk_exists`, stamp a `last_referenced_at` lease (`+24h`) on the chunk metadata. (2) An offline GC sweep marks chunks unreferenced by any live `asset_version` manifest AND whose `last_referenced_at` is older than a **14-day grace period**, moving them to a soft-deleted state before final S3 expiry.

**Q5: Legal revokes talent usage rights on a global hero photo at 2:00 PM—how do you guarantee it disappears globally in seconds despite `max-age=31536000, immutable` CDN headers?**
> Separate **byte caching** from **authorization**. Every rights-managed asset is gated at the CDN Edge Worker by a short-lived signed JWT (`<= 15m` TTL) plus a globally replicated Edge KV revocation set (`< 5s` propagation). The moment legal revokes rights, the Rights Service (1) writes `ast_8810` to the Edge KV blocklist (blocking even cached edge hits immediately) and (2) fires an asynchronous CDN **`Surrogate-Key: ast_8810`** purge to evict every derived width, format, and edit recipe globally.

**Q6: How do you preserve accurate color reproduction (CMYK print files, 16-bit Display-P3/HDR RAW) across web browsers that mostly expect 8-bit sRGB?**
> Never naively strip ICC profiles or perform linear RGB math on gamma-encoded pixels! Lane 1 reads the embedded **ICC color profile** (e.g., `US Web Coated SWOP v2` CMYK or `ProPhoto RGB`), performs color-space conversion in linear 16-bit floating-point space using LittleCMS (`lcms2`) with perceptual rendering intent, and outputs the `2048px` canonical preview in **Display-P3** (with embedded ICC profile) or **sRGB** depending on the client's color-gamut negotiation (`Sec-CH-Prefers-Color-Gamut` / profile parameter), ensuring print-accurate web proofs without neon CMYK color shifts.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | Split **Control Plane** (Sharded PG + Outbox), **Direct-to-S3 CAS Data Plane**, **Sandboxed DAG Pipeline**, and **Shielded CDN Delivery**. |
| **Ingestion & Dedup** | Direct-to-S3 presigned multipart PUTs + **Structure-Aware PSD Layer Chunking / FastCDC** + SHA-256 CAS + Preview-First chunk ordering. |
| **Untrusted Isolation** | Ephemeral pre-warmed **Firecracker microVMs** (`< 125ms` boot, zero network, 2 GB RAM / 10s cap) + header pixel-bomb pre-flight gate. |
| **DAG Scheduling** | 3 Priority Lanes: **Lane 0** (`< 3s` CPU fast proxy), **Lane 1** (CMYK/ICC/XMP/C2PA/PDF page fan-out), **Lane 2** (GPU GOP split-stitch 4K HLS + CLIP). |
| **Hybrid Delivery** | Pre-compute **`2048px` canonical intermediate**; run on-the-fly **`libvips`** resize + Edge `AVIF/WebP` negotiation behind **Origin Shield singleflight coalescing**. |
| **Edits & Provenance** | Immutable version DAG + 2 KB sidecar **Non-Destructive Edit Recipes** (`recipe_hash`); **C2PA JUMBF** cryptographic verification & HSM re-signing. |
| **Rights & Revocation** | Short-lived Edge JWTs (`exp <= rights_expires_at`) + Edge KV blocklist (`< 5s`) + CDN **`Surrogate-Key`** instant purge across all variants. |
| **Search & Storage Cost** | Tiered **Vespa/OpenSearch** (pre-filtered `int8` CLIP HNSW + BM25 EXIF/XMP); tier cold masters to **Glacier** while keeping `2048px` previews hot (>75% savings). |
