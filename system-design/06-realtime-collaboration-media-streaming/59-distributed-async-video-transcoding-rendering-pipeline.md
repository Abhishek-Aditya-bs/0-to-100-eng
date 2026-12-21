# Design a Distributed Asynchronous Video Transcoding & Rendering Pipeline

> **Target Context:** Media Compute Pipelines (Netflix, Adobe, Google, Amazon, Meta)

---

## 1. Problem Overview & Core Architectural Tension

A Distributed Asynchronous Video Transcoding & Rendering Pipeline ingests raw mezzanine masters (from 4K 10-bit HDR cinema reels to user-generated smartphone clips), splits them into independently decodable segments, transcodes them across dozens of resolution, codec (`H.264`, `HEVC`, `AV1`), and audio profiles, verifies perceptual video quality automatically, and packages adaptive bitrate (`CMAF` / `HLS` / `DASH`) streams for global CDN delivery. Unlike stateless web requests, video transcoding is **CPU/ASIC-bound, multi-hour heavy compute** orchestrated as a stateful Directed Acyclic Graph (DAG) across massive heterogeneous worker fleets.

Three core architectural tensions make this system notoriously hard at scale:

1. **Ultra-Low Turnaround Latency vs. Massive Compression Complexity:** Modern codecs like 10-bit 4K `AV1` or two-pass `x265` run at `0.1x` realtime on a single server—meaning a 2-hour 4K movie takes **20+ hours** sequentially. Delivering that same movie in **`< 5 minutes`** requires splitting the video across **1,500+ parallel workers** without introducing seam artifacts, audio-video drift, or ABR playback glitches.
2. **Compute Cost vs. Global CDN Egress Bandwidth:** Spending 10x more CPU on software `AV1` and Per-Title optimization shrinks bitrates by 30–80%, saving tens of millions in CDN egress on popular titles—but running that same heavy encode on millions of zero-view UGC uploads burns millions in wasted compute. The pipeline must dynamically match silicon tier and codec spend to predicted view velocity.
3. **80% Spot Compute Savings vs. Preemption & Tail-Latency Stragglers:** Running 100K+ concurrent jobs on On-Demand cloud instances is financially untenable. Running on Preemptible/Spot VMs cuts compute bills by 70–85%, yet sudden 30–120s evictions and noisy-neighbor stragglers can stall DAG join barriers unless every chunk is fine-grained, idempotent, checkpointed, and speculatively hedged.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Resumable Multi-Part Ingest & Validation:** Accept massive uploads (10 MB mobile clips up to 500 GB 4K ProRes masters), validate container integrity, extract metadata (`ffprobe`), and detect corrupt streams early.
2. **Parallel Chunked Transcoding & Rendering DAG:** Demux audio/video/subtitles, split video at scene cuts / closed-GOP boundaries, fan out chunk encodes across heterogeneous CPU/GPU/ASIC (VPU) workers, and reassemble seamlessly into `CMAF` (`fMP4`) with dual `HLS` + `DASH` manifests.
3. **Per-Title / Convex-Hull Optimization & Automated VMAF QC:** Dynamically select optimal `(resolution, bitrate)` ladders per video complexity and verify every encoded chunk against perceptual quality (`VMAF`) and audio loudness (`LUFS`) gates before publication.
4. **Progressive Publish & Lazy Codec Tiering:** Make uploads playable in `< 30s` by publishing baseline `360p`/`720p` `H.264` first, then asynchronously attaching `1080p`/`4K` and lazily triggering expensive `HEVC`/`AV1` HDR encodes only once view velocity crosses an ROI threshold.
5. **Multi-Tenant Job Lifecycle & Observability:** Expose real-time stage progress, webhook notifications, priority tiers (Live/Studio/UGC/Backfill), cancellation, and deterministic partial-DAG retries.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Scale & Concurrency** | **100,000+ concurrent encode jobs** (~1.5M–2.0M in-flight chunk tasks); **720,000 hours** of raw video ingested daily. |
| **Turnaround Latency** | **4K 2-hr movie:** `< 5 min` end-to-end (Studio P1/P2); **UGC Time-to-First-Play (TTFP):** `< 30s` for `360p`/`720p` `H.264`. |
| **Perceptual Quality** | Automated **VMAF >= 93** for Studio 4K/1080p ladders (`>= 85` for UGC baseline); zero A/V sync drift (`< 15ms` tolerance). |
| **Reliability & Fault Tolerance** | Survive **5–10% simultaneous Spot VM evictions** with zero job failures and `< 5%` wasted compute work. |
| **Durability & Idempotency** | **Zero lost jobs** (persistent DAG state + outbox); 100% deterministic, idempotent chunk writes safe under duplicate retries. |
| **Security & Content Protection** | Pre-signed direct-to-object-store uploads, envelope encryption (`KMS`), DRM packaging hooks (`Widevine`/`FairPlay`/`PlayReady`), tenant quota isolation. |

### Out of Scope
- Building the global CDN edge delivery network or client-side ABR player buffering heuristics (we produce CDN-ready `CMAF` + `HLS`/`DASH` artifacts).
- Ultra-low-latency (`< 2s`) WebRTC live-streaming ingestion and real-time SFU routing (focus is asynchronous VOD & cloud rendering DAGs).
- AI generative video synthesis or interactive browser-based timeline editing UI (though non-linear render graph nodes plug cleanly into our DAG workers).

---

## 3. Back-of-the-Envelope Estimations

Assume a global media platform at **YouTube / Netflix / Adobe Cloud** scale: **10M uploads/day** (**720,000 video hours/day**, ~500 raw hours/min) plus thousands of 4K studio masters, hitting **100K+ concurrent jobs** at peak.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Ingest Bandwidth** | 720K hrs/day × 3,600s × 15 Mbps avg / 8 | **~4.86 PB/day (~56 GB/s avg, 150 GB/s peak)** |
| **4K 2-Hr Master Size** | 7,200s × 400 Mbps 10-bit ProRes mezzanine / 8 | **~360 GB per master file** |
| **4K 2-Hr Sequential Time** | 7,200s at `0.1x` realtime (4K 10-bit AV1 on 16 vCPU) | **~72,000s (~20 hours single node!)** |
| **4K 2-Hr Parallel DAG** | 1,440 chunks (5s) across 1,500 workers: `35s split + 120s encode + 15s VMAF + 30s mux` | **~200s (~3.3 minutes, < 5 min SLA)** |
| **Concurrent Chunk Tasks** | 100K active jobs × ~15–20 active chunks/job avg | **~1.5M–2.0M concurrent chunk tasks** |
| **DAG State Write QPS** | 10M jobs/day × 100 chunks × 3 transitions / 86,400s | **~35K writes/s avg, ~150K writes/s peak** |
| **Compute Fleet Capacity** | 30K video-hrs/hr × ~15 vCPU-eq/hr (mixed silicon) | **~450K vCPU-eq avg, ~1.2M peak (85% Spot)** |
| **Transcoded Storage** | ~2.5 PB/day net outputs (Per-Title + Lazy AV1) | **~900 PB/yr (~4.5 EB / 5 yrs)** |

### Architectural Implications
- **Direct-to-Object-Store Data Plane:** Streaming **150 GB/s** of video bytes through application servers would annihilate gateway bandwidth and RAM. Clients upload directly to Object Storage (S3/GCS) via multipart pre-signed URLs; the Control Plane only passes lightweight **object URIs and byte-range offsets**.
- **Chunked Parallelism is Non-Negotiable for 4K:** Moving a 2-hour 4K AV1 encode from **20 hours** down to **3.3 minutes** demands ~1,500-way parallelism per studio master, which in turn creates **150K writes/sec** of chunk heartbeats and state transitions—forcing a **sharded DAG state store** (never a single monolithic Postgres orchestrator!).
- **Storage Economics Demand CMAF + Lazy AV1:** Storing separate `.ts` files for HLS and `.m4s` files for DASH would double our **4.5 EB** footprint to 9 EB. Packaging once in **CMAF (`fMP4`)** cuts storage and CDN cache miss rates in half, while lazy AV1 avoids burning compute on the 90% long tail of low-view videos.

---

## 4. Core Entities & Data Model

The data model strictly separates the **Control Plane** (DAG topology, job priorities, chunk leases, VMAF scores, manifests) from the **Data Plane** (raw masters, intermediate chunks, packaged CMAF segments in Object Storage).

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Job & Asset Metadata, Tenant Quotas, Rendition Catalog** | **Sharded PostgreSQL** (sharded by `tenant_id` or `job_id`) | Strong ACID transitions for job lifecycle, manifest publication pointers, billing/quota accounting, and transactional outbox. |
| **High-Velocity DAG Chunk States & Leases** | **Cassandra / DynamoDB / Spanner** (partitioned by `job_id`) | Absorbs **150K+ writes/sec** of chunk heartbeats, fencing epochs, and conditional CAS updates (`IF status = RUNNING AND epoch = X`) without hot-table bloat. |
| **Priority Task Queues & View-Velocity Stream** | **Kafka + Redis Priority Queues / Temporal Task Queues** | Sub-second dispatch across weighted priority lanes (`P0`–`P3`) and real-time Flink view-velocity triggers for lazy codec upgrades. |
| **Mezzanine Masters, Intermediate Chunks, CMAF Segments** | **S3 / GCS (Tiered: Standard -> Glacier Instant)** | Infinite throughput (hundreds of GB/s), byte-range reads for zero-copy chunk fetching, deterministic content-addressed paths, lifecycle auto-expiry on scratch chunks. |

### Concrete Schema Outline

```sql
-- 1. Transcode Jobs (PostgreSQL, sharded by job_id)
CREATE TABLE transcode_jobs (
  job_id              UUID         PRIMARY KEY,
  tenant_id           UUID         NOT NULL,
  asset_id            UUID         NOT NULL,
  source_uri          TEXT         NOT NULL,   -- s3://ingest-bucket/raw/...
  source_etag         VARCHAR(128) NOT NULL,   -- Integrity check
  priority_tier       SMALLINT     NOT NULL,   -- 0=Live, 1=TTFP, 2=Studio, 3=Lazy
  profile_policy      VARCHAR(64)  NOT NULL,   -- e.g., "PER_TITLE_CONVEX_HULL"
  status              VARCHAR(24)  NOT NULL,   -- PENDING|SPLIT|ENCODING|QC|READY|FAILED
  progressive_ready   BOOLEAN      DEFAULT FALSE, -- True once 360p/720p H.264 live
  master_manifest_uri TEXT,                    -- Atomic pointer to latest HLS/DASH
  idempotency_key     VARCHAR(128) NOT NULL,
  created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
  UNIQUE (tenant_id, idempotency_key)
);

-- 2. Shot / GOP Chunks Metadata (Partitioned by job_id)
CREATE TABLE video_chunks (
  job_id              UUID         NOT NULL,
  chunk_seq           INT          NOT NULL,   -- 0..N monotonic display order
  byte_start          BIGINT       NOT NULL,   -- Byte-range in source mezzanine
  byte_end            BIGINT       NOT NULL,
  pts_start_us        BIGINT       NOT NULL,   -- Presentation timestamp (microsec)
  duration_us         BIGINT       NOT NULL,
  scene_complexity    REAL,                    -- Spatial/Temporal SI/TI score
  PRIMARY KEY (job_id, chunk_seq)
);

-- 3. Chunk Encode Tasks (DynamoDB / Cassandra / Sharded KV, PK = job_id)
-- Supports atomic CAS on (status, lease_epoch) to fence zombie Spot workers
CREATE TABLE chunk_tasks (
  job_id              UUID         NOT NULL,   -- Partition Key
  task_key            VARCHAR(96)  NOT NULL,   -- "{rendition_id}#chunk_{seq:05d}"
  codec               VARCHAR(16)  NOT NULL,   -- H264 | HEVC | AV1
  target_height       SMALLINT     NOT NULL,   -- 360 | 720 | 1080 | 2160
  target_crf          SMALLINT     NOT NULL,   -- Adjusted on VMAF retry!
  silicon_pool        VARCHAR(16)  NOT NULL,   -- VPU_ASIC | SPOT_GPU | SPOT_CPU
  status              VARCHAR(20)  NOT NULL,   -- QUEUED|LEASED|ENCODED|VMAF_PASS|FAILED
  worker_id           VARCHAR(64),
  lease_epoch         BIGINT       NOT NULL DEFAULT 0, -- Fencing token
  lease_expires_at    TIMESTAMPTZ,
  attempt_count       SMALLINT     NOT NULL DEFAULT 0,
  output_uri          TEXT,        -- s3://chunks/{job}/{rend}/{seq}_e{epoch}.m4s
  vmaf_score          REAL,        -- Automated perceptual quality result
  encoded_bytes       BIGINT,
  PRIMARY KEY (job_id, task_key)
);

-- 4. Published Renditions (Tracks lazy upgrades per asset)
CREATE TABLE asset_renditions (
  asset_id            UUID         NOT NULL,
  rendition_id        VARCHAR(64)  NOT NULL,   -- e.g., "av1_2160p_hdr10_convex"
  codec               VARCHAR(16)  NOT NULL,
  avg_bitrate_kbps    INT          NOT NULL,
  min_vmaf            REAL         NOT NULL,
  manifest_uri        TEXT         NOT NULL,
  status              VARCHAR(16)  NOT NULL,   -- ACTIVE | DEPRECATED
  published_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
  PRIMARY KEY (asset_id, rendition_id)
);
```

> **Why `output_uri` includes `lease_epoch` (`{seq}_e{epoch}.m4s`):** If Worker A gets preempted or paused by GC right while uploading to S3 and Worker B completes a speculative backup, embedding the epoch guarantees Worker A can **never overwrite** Worker B's committed chunk file—the DAG Orchestrator commits only the URI matching the winning epoch via Conditional Put/CAS.

---

## 5. API & System Interface Contract

All control-plane APIs authenticate via tenant OAuth/JWT tokens, enforce per-tenant concurrency quotas, and require an `Idempotency-Key` on job submission.

### 1. Initiate Direct Multipart Upload (Data Plane Offload)
```http
POST /v1/assets/uploads:init
Authorization: Bearer <JWT>
```
**Request:**
```json
{
  "filename": "dune_part3_4k_hdr_master.mov",
  "size_bytes": 386547056640,
  "content_sha256": "e3b0c44298fc...",
  "part_size_bytes": 104857600
}
```
**Response (`200 OK`):** Returns `asset_id`, `upload_id`, and batched S3/GCS pre-signed part URLs so clients push 360 GB directly to Object Storage in parallel.

### 2. Submit Asynchronous Transcoding / Rendering Job
```http
POST /v1/jobs
Idempotency-Key: job_asset_88412_v1
```
**Request:**
```json
{
  "asset_id": "asset_88412",
  "priority_tier": "P2_STUDIO",
  "encoding_strategy": "PER_TITLE_CONVEX_HULL",
  "progressive_publish": true,
  "quality_policy": { "min_vmaf": 93.0, "max_vmaf_retries": 2 },
  "codec_policy": {
    "immediate": ["h264_baseline", "hevc_4k_hdr"],
    "lazy_on_views": [{ "codec": "av1_4k_hdr", "views_per_hour_threshold": 500 }]
  },
  "drm_systems": ["WIDEVINE", "FAIRPLAY"],
  "webhook_url": "https://cms.studio.example/hooks/transcode"
}
```
**Response (`202 Accepted`):**
```json
{
  "job_id": "job_9f41a2",
  "status": "PENDING",
  "estimated_ttfp_sec": 28,
  "estimated_full_completion_sec": 240
}
```

### 3. Poll Job Status & Rendition Progress
```http
GET /v1/jobs/{job_id}
```
**Response (`200 OK`):**
```json
{
  "job_id": "job_9f41a2",
  "status": "ENCODING",
  "progressive_ready": true,
  "master_manifest_uri": "https://cdn.example/v/asset_88412/master.m3u8",
  "stage_progress": {
    "split_chunks": 1440,
    "h264_720p": { "completed": 1440, "vmaf_avg": 94.2, "state": "PUBLISHED" },
    "hevc_4k_hdr": { "completed": 1120, "vmaf_avg": 95.8, "state": "RUNNING" }
  }
}
```

### 4. Internal Worker Lease & Completion Contract (gRPC)
```http
gRPC: OrchestratorService.CompleteChunkTask
```
```json
{
  "job_id": "job_9f41a2",
  "task_key": "hevc_2160p#chunk_00412",
  "worker_id": "spot-c7g-us-east-9182",
  "lease_epoch": 2,
  "output_uri": "s3://chunks/job_9f41a2/hevc_2160p/00412_e2.m4s",
  "vmaf_score": 95.4,
  "encoded_bytes": 4812032,
  "metrics": { "encode_ms": 47200, "silicon": "SPOT_CPU" }
}
```
*Orchestrator executes an atomic conditional update: `SET status='VMAF_PASS', output_uri=... WHERE lease_epoch == 2 AND status == 'LEASED'`. Stale zombie responses return `ALREADY_COMMITTED` and are safely discarded.*

---

## 6. High-Level Design (HLD) — Working Baseline

The architecture decouples **Direct-to-Object-Store Media I/O** from a **DAG Control Plane**, a **Priority-Aware Heterogeneous Compute Fleet**, and an **Automated Quality & Packaging Plane**.

```text
[Client / Studio Uploader]
   |  1. Pre-signed Multipart Upload (360 GB)       2. POST /v1/jobs
   v                                                     |
+--+--------------------+                                v
| Object Store (S3/GCS) |                     +----------+-----------+
| Raw Mezzanine Bucket  |                     | Job API & Admission  |
+--+--------------------+                     | (Quota, Idempotency) |
   |                                          +----------+-----------+
   | Byte-Range Reads                                    v
   |                                          +----------+-----------+
   |   +------------------------------------->| DAG Orchestrator     |
   |   |  (Chunk State & Epoch CAS)           | (Sharded State DB +  |
   |   |                                      |  WFQ Priority Queue) |
   |   |                                      +---+------+-------+---+
   v   |                                          |      |       |
+--+---+--------------+     +---------------------+      |       |
| Stage 1: Inspect,   |     | (Dispatch by Silicon/Tier) |       |
| Demux & Shot Split  |     v                            v       v
| (GOP / I-Frame Cut) |  +--+-----------+  +-------------+--+ +--+--------+
+--+------------------+  | VPU / ASIC   |  | Spot GPU Pool  | | Spot CPU  |
   | Audio Track         | Fleet (UGC   |  | (Fast H.264 &  | | Fleet     |
   | + Shot Map          |  High-Vol)   |  |  VFX/Filters)  | | (x265/AV1)|
   |                     +------+-------+  +--------+-------+ +-----+-----+
   |                            |                   |               |
   |                            +---------+---------+---------------+
   |                                      v
   |                        +-------------+---------------+
   |                        | Stage 3: VMAF & Perceptual  |
   |                        | QC Gate (Retry Chunk if Low)|
   |                        +-------------+---------------+
   |                                      v
   +----------------------->+-------------+---------------+
     (Sync Audio + Subs)    | Stage 4: CMAF Muxer &       |
                            | HLS/DASH Manifest Packager  |
                            +-------------+---------------+
                                          |
                     +--------------------+--------------------+
                     v                                         v
          +----------+-----------+                  +----------+-----------+
          | Origin Object Store  |                  | View-Velocity Stream |
          | (CMAF fMP4 + DRM +   |                  | (Kafka+Flink -> Lazy |
          |  Progressive Master) |                  |  AV1 4K Re-Enqueue)  |
          +----------+-----------+                  +----------------------+
                     |
                     v
               [Global CDN]
```

### Write Path Walkthrough (4K 2-Hour Studio Master Transcode)
1. **Direct Ingest & Admission:** The studio client uploads the 360 GB ProRes master directly to S3 via parallel multipart upload, then calls `POST /v1/jobs`. The **Job API** validates tenant quotas, stores the job with its `Idempotency-Key`, and hands it to the **DAG Orchestrator**.
2. **Inspect, Demux & Shot Split (Stage 1, ~35s):** An Inspect Worker streams container headers (`ffprobe`), strips and routes audio/subtitle tracks directly to lightweight audio transcoders (`AAC`/`Dolby Atmos`), and runs a fast scene-cut detector to emit a **Shot/GOP Map** (`~1,440` chunk boundaries averaging 5s each) plus Per-Title complexity probes.
3. **Convex-Hull Ladder Plan & Fan-Out (Stage 2, ~120s):** The Orchestrator computes the Per-Title `(resolution, CRF)` ladder and fans out `1,440 × N` chunk tasks across priority queues. Baseline `360p`/`720p` `H.264` chunks route immediately to **VPU/GPU** pools; `4K HDR` `HEVC`/`AV1` chunks route to **Spot CPU** (`SVT-AV1`/`x265`) pools. Workers read only their exact source byte-range from S3 and write deterministic chunk outputs (`{seq}_e{epoch}.m4s`).
4. **Automated VMAF Verification (Stage 3, Pipelined):** As each chunk finishes, a lightweight VMAF verifier (often co-located on the same worker while raw decoded frames sit in RAM!) computes perceptual VMAF against the source chunk. Any chunk scoring below threshold (e.g., `< 93`) automatically loops back into Stage 2 with a tighter `CRF`—without re-encoding the other 1,439 chunks.
5. **Progressive Publish & CMAF Packaging (Stage 4, ~30s):** The instant `360p`/`720p` `H.264` chunks pass QC, the **CMAF Packager** muxes them into aligned `fMP4` segments, writes `HLS` (`.m3u8`) and `DASH` (`.mpd`) manifests referencing the **same** CMAF files, and flips the master playlist live (`progressive_ready = true`). As `1080p` and `4K HDR` renditions complete, the packager atomically appends them to the master manifest.

### Read / Playback & Lazy Upgrade Path
1. Viewers fetch `master.m3u8` / `manifest.mpd` from the **Global CDN**, smoothly stepping up from `720p` to `4K HDR` as segments become available.
2. Edge playback beacons flow into Kafka -> **Flink View-Velocity Aggregator**. When a UGC video that initially received only `H.264` crosses the view-velocity breakeven threshold (e.g., `500 views/hr`), Flink submits a `P3_LAZY` DAG job to encode `AV1` / `HEVC`, which atomically upgrades the asset's master manifest on completion.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline pipeline works conceptually, yet real media compute platforms break on five subtle engineering walls: seam corruption during splitting, wasted CDN bits on static ladders, silicon economics, Spot VM evictions/stragglers, and long-tail UGC compute burn. Let's engineer through each one.

---

### Deep Dive 1: Scene-Cut / GOP-Aligned Parallel Chunked DAG & Deterministic Reassembly

#### The Bottleneck & Failure Scenario
Splitting a 2-hour movie into 1,440 parallel chunks is the only way to beat the `< 5 minute` SLA. However, video codecs rely on **inter-frame compression**: `I-frames` (keyframes) are self-contained, while `P-frames` and `B-frames` reference frames before and after them inside a **Group of Pictures (GOP)**. If you naively slice a file every 5.000 seconds:
- A slice lands mid-GOP, leaving dangling `B/P` references that corrupt frames at every 5s boundary.
- A slice splits a single static scene in half, forcing an unnecessary keyframe and causing visible **bitrate pumping** (quality suddenly flashes every 5s).
- Worse, encoding audio in sliced chunks introduces codec priming/padding frame offsets (e.g., AAC 1,024-sample priming delay), causing audible clicks and cumulative **A/V desync** over 2 hours!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Single-Machine Serial Encode** | Perfect 2-pass global bitrate allocation; zero seam risk. | 20+ hours for 4K AV1; single Spot eviction loses hours of compute. | Tiny `< 30s` clips only. |
| **B. Naive Fixed-Time Byte/Frame Slicing** | Trivial splitter logic. | Breaks mid-GOP references; quality flashing at cuts; audio clicks & A/V drift. | Unacceptable for production video. |
| **C. Shot/Scene-Cut Closed-GOP Split + Whole-Track Audio Demux + CMAF** | Seamless cuts at natural scene transitions; zero visual pumping; exact sample-accurate A/V sync; 1,500x parallelism. | Requires lightweight pass-1 scene detection and strict PTS/DTS timestamp preservation. | **Chosen Approach** (Netflix Cosmos / YouTube / Amazon Elastic Transcoder). |

#### Concrete Mechanics
1. **Demux First (Never Slice Audio for Encoding!):** Audio is tiny (~1% of compute vs. video). Demux all audio tracks (`5.1`, `Atmos`, stereo) and subtitles intact, encode each audio track sequentially on a single worker in `< 15s`, and segment audio cleanly *only* during final CMAF muxing using exact video segment boundaries.
2. **Scene-Cut + Closed-GOP Chunking:** Run a fast low-resolution proxy pass (or hardware-accelerated decode) computing frame-to-frame luminance histogram delta / Sum of Absolute Differences (SAD) to locate natural **scene cuts**. Place chunk boundaries strictly at scene cuts (clamped to `[2s, 8s]`—splitting long unbroken shots only at exact multiples of the target ABR segment duration, e.g., `4.000s`). Enforce **Closed GOPs** (`--no-open-gop`) on every chunk worker so chunk `K` never references frames in chunk `K-1` or `K+1`.
3. **ABR Keyframe Alignment Across All Renditions:** Every rendition (`360p`, `720p`, `1080p`, `4K`) receives the **exact same Shot/GOP Cut List** (`pts_start_us`, `duration_us`). Consequently, when a viewer's ABR player switches mid-stream from `720p` to `4K` during network recovery, both streams share an identical IDR keyframe timestamp—zero rebuffering or frame skips.
4. **Zero-Copy CMAF Packaging:** Package each chunk as fragmented MP4 (`fMP4` / `CMAF`) with `moof` + `mdat` boxes. Generate both an HLS `.m3u8` playlist and a DASH `.mpd` manifest pointing to the **exact same** `.m4s` URLs, cutting storage and CDN cache fragmentation by 50%.

```text
[4K Source Master (7,200s)]
             |
   +---------+----------------------------------------+
   | (Stage 1: Inspect & Demux)                       |
   v                                                  v
[Video Track: Scene-Cut Detector]            [Audio/Subs: Intact]
   | Emits Shot Map:                          | Single-worker encode
   |  C0: 0.00-4.20s  C1: 4.20-9.80s ...      | (AAC/Atmos in ~15s)
   v                                          |
+--+---------------------------------------+  |
| Stage 2: Parallel Closed-GOP Fan-Out     |  |
|  360p H.264:  [C0][C1][C2]...[C1439]     |  |
|  1080p HEVC:  [C0][C1][C2]...[C1439]     |  | (Identical PTS cuts
|  4K HDR AV1:  [C0][C1][C2]...[C1439]     |  |  across all rungs!)
+--+---------------------------------------+  |
   | (Stage 3: Chunk VMAF Gate)               |
   v                                          v
+--+------------------------------------------+--+
| Stage 4: CMAF Muxer (fMP4 + Dual Manifests)    |
|  -> master.m3u8 (HLS)  \__ share 1x .m4s data  |
|  -> manifest.mpd (DASH)/   (50% storage saved) |
+------------------------------------------------+
```

---

### Deep Dive 2: Per-Title / Shot-Level Convex-Hull Optimization & VMAF Quality Gate

#### The Bottleneck & Failure Scenario
Legacy streaming pipelines use a **fixed static bitrate ladder** (e.g., `1080p = 5.8 Mbps`, `720p = 3.0 Mbps` for every title). This breaks catastrophically at both ends of the content spectrum:
- **Over-allocation on Simple Content:** A flat-colored cartoon (*BoJack Horseman*, *The Simpsons*) or a coding screencast hits near-lossless **VMAF 96** at just **1.0 Mbps** in 1080p. Encoding it at a static 5.8 Mbps wastes **~80% of global CDN egress bandwidth** and hurts users on slow cellular connections for zero perceptible gain!
- **Under-allocation on Complex Content:** High-motion action (*Mad Max*, confetti, ocean waves, 35mm film grain) at 5.8 Mbps collapses to **VMAF 72**—riddled with macroblocking and banding.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Fixed Static Bitrate Ladder** | Zero analysis overhead; predictable storage size. | Wastes 60–80% CDN egress on animation/talk shows; poor quality on grainy action. | Low-traffic internal tools. |
| **B. Exhaustive Brute-Force Convex Hull** | Mathematically optimal Pareto frontier (`6 res × 8 CRFs = 48 encodes/shot`). | 48x compute explosion! Economically viable only for top-0.01% Netflix Originals. | Flagship cinema originals. |
| **C. Fast Complexity Probe / ML-Predicted Per-Shot Convex Hull + VMAF Gate** | Captures 95%+ of brute-force bitrate savings at only **1.15–1.3x** compute cost; catches edge-case quality dips per chunk. | Requires training/maintaining lightweight complexity predictors + VMAF calibration. | **Chosen Approach** (Netflix Dynamic Optimizer / Meta / YouTube). |

#### Concrete Mechanics
1. **Computing the Per-Title / Per-Shot Convex Hull:**
   - For each shot (or title), extract cheap spatial/temporal complexity features (`SI`/`TI`, edge density, motion vectors) or run **ultra-fast constant-QP probe encodes** at 3–4 anchor resolutions (`480p`, `720p`, `1080p`, `2160p`) using a fast preset.
   - Plot each `(resolution, CRF)` pair as a point `(bitrate_kbps, VMAF_score)` and compute the **Upper Convex Hull (Pareto Frontier)**—the curve of maximum perceptual quality achievable at every bitrate.
   - Notice a crucial insight: at `1.2 Mbps`, an animation looks sharper at **`1080p`** (clean vector edges), whereas a grainy action scene looks far better at **`480p`/`720p`** (avoiding blocky compression artifacts)! We select ABR ladder rungs strictly along the title's convex hull spaced by noticeable quality steps (`ΔVMAF ≈ 4–6` JND — Just Noticeable Difference), capping once VMAF exceeds `95` (indistinguishable from source).

```text
VMAF Score (Perceptual Quality: 0-100)
100 |             *-------*--------*  Animation / Screencast Convex Hull
 95 |         *---'                   (Hits VMAF 96 at ~1.2 Mbps -> 80%
 90 |      *--'                        bandwidth saved vs static 5.8M!)
 85 |    *'                  *-----*  High-Motion Action / Grain Hull
 80 |   *                *---'        (Needs 6.5+ Mbps for VMAF 92;
 75 |  *             *---'             720p beats 1080p below 2.5 Mbps!)
 70 | *          *---'
    +----+-------+-------+-------+-------+---> Bitrate (Mbps)
        0.5     1.5     3.0     6.0    10.0
```

2. **Closed-Loop Automated VMAF QC Gate:**
   - Immediately after encoding a chunk, compute its **VMAF** score (and harmonic mean + 1st-percentile worst-frame VMAF to catch brief 0.5s artifact spikes) while the decoded source chunk is still hot in worker RAM/local NVMe—avoiding a second S3 read!
   - Also run automated sanity checks: black-frame duration anomalies, frozen-frame detection, HDR10/Dolby Vision SEI metadata integrity, and `ITU-R BS.1770` audio loudness (`-14` to `-24 LUFS`).
   - **Targeted Chunk Self-Healing:** If chunk `#412` (say, a sudden firework explosion) drops below the VMAF floor (`< 93`) or suffers a `> 8` point cliff from chunk `#411`, the worker rejects it and re-enqueues **only chunk `#412`** with `target_crf = target_crf - 3` (capped at `max_vmaf_retries = 2` to prevent infinite bitrate runaway).

---

### Deep Dive 3: Heterogeneous Silicon Routing (CPU vs. GPU vs. ASIC/VPU)

#### The Bottleneck & Failure Scenario
At 720,000 video hours/day, silicon selection is a hundred-million-dollar architectural decision. General-purpose x86/ARM CPUs running software `x265`/`SVT-AV1` deliver the highest bits-per-VMAF efficiency, but encoding 720K hours/day of UGC on CPUs alone requires a city-sized datacenter. Conversely, hardware GPU encoders (`NVENC`) run 20x faster, yet produce **15–30% larger files** at the same VMAF score—meaning using GPU hardware encoders for Netflix's top 100 shows would blow up global CDN egress bills by tens of millions per year!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Software CPU Fleet Only (`x264`/`x265`/`SVT-AV1`)** | Best-in-class compression efficiency (lowest CDN egress); instant codec upgrades via software deploy. | High compute cost & power draw for massive UGC volume; slow per-core throughput. | High-view-count VOD & Studio 4K HDR masters. |
| **B. Hardware GPU Fleet Only (`NVENC` / `VCN`)** | Ultra-fast low-latency encodes; great for Adobe-style GPU VFX/color grading shaders. | 15–30% worse compression efficiency than software encoders; expensive GPU scarcity. | Fast progressive baseline (`P1`) & VFX/3D rendering nodes. |
| **C. Custom VPU ASICs + Spot GPU + Spot CPU Tiered Router** | 10–30x perf/watt on high-volume UGC (VPUs); instant TTFP on GPUs; maximum CDN bit-savings on Spot CPUs for popular titles. | Requires silicon-aware scheduler, dual-calibrated VMAF/CRF tables per hardware type. | **Chosen Approach** (Google Argos VPU, Meta MSVP, AWS/Netflix hybrid). |

#### Concrete Mechanics
- **Silicon-Aware Task Router:** Every `chunk_task` carries a `silicon_pool` tag selected by policy:
  1. **Custom VPU / ASIC Pool (or Media-Accelerated Instances):** Absorbs the massive `P1` UGC firehose (`H.264`/`VP9`/`AV1` hardware blocks at 10–30x perf/watt).
  2. **Spot GPU Pool:** Handles latency-critical `P0`/`P1` fast proxies (making 4K uploads playable at `360p`/`720p` in `< 20s`) and GPU-accelerated render nodes (Adobe Premiere/After Effects color LUTs, optical flow, denoising, compositing).
  3. **Spot CPU Pool (ARM Graviton / x86 AVX-512):** Runs high-efficiency software encoders (`SVT-AV1`, `x265` slow preset, 2-pass Per-Title) strictly for **Studio Premium catalogs** and **viral UGC** where `15%` smaller files save 10x the CPU cost in global CDN egress.
- **Cross-Silicon Overflow Fallback:** If Spot GPU capacity dries up in `us-east-1` during an evening upload spike, the Scheduler dynamically spills `P1` tasks onto VPU or fast-preset Spot CPU pools (adjusting the CRF mapping table automatically so VMAF remains consistent across silicon types).

---

### Deep Dive 4: Preemptible Spot Instance Fault Tolerance & Straggler Mitigation

#### The Bottleneck & Failure Scenario
Running 85% of a 1.2M-vCPU fleet on Spot/Preemptible VMs slashes infrastructure spend by **~75%**. However, two distributed-systems monsters immediately surface:
1. **Mass Spot Reclamations:** Cloud providers can reclaim 5–10% of an instance family in a zone with only a **30–120 second termination warning**. If a worker holds a 15-minute task, work is repeatedly lost (livelock!). Worse, a paused/zombie worker whose lease expired may still flush an incomplete file to S3 and race with the replacement worker.
2. **DAG Barrier Stragglers (The 99.9th Percentile Tail):** A 4K movie cannot complete CMAF packaging until **all 1,440 chunks** finish. Even if 1,439 chunks finish in 55 seconds, **one single chunk** stuck on a thermally throttled host, noisy neighbor, or dense confetti scene taking 6 minutes breaches our entire `< 5 minute` SLA!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. On-Demand Instances Only** | Minimal preemptions; simpler orchestration. | 3–5x higher compute bill (financially prohibitive at 100K jobs). | Only for tiny Control Plane & fallback buffer (~10–15%). |
| **B. Spot VMs with Job-Level Retries** | Simple retry loop. | Preemption at 98% wastes hours of compute; impossible to hit `< 5 min` SLA. | Never for chunked media pipelines. |
| **C. Fine-Grained Chunks (4–6s) + Graceful Drain + Epoch Fencing + Speculative Backup** | `< 2%` wasted work on Spot eviction; crushes tail stragglers; zero zombie corruption. | Requires heartbeat daemon, AWS/GCP termination-notice watcher, and conditional CAS commits. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Right-Sizing Chunks to the Termination Window:** Keep chunk duration at `4–6s` so even the heaviest 4K AV1 chunk completes in `30–60s`—strictly shorter than the `120s` Spot interruption warning! A local **Spot Interruption Watcher** polls the cloud instance metadata endpoint (`169.254.169.254/latest/meta-data/spot/instance-action`) every 2s. On receiving a reclaim notice, the worker immediately stops leasing new tasks, **finishes its in-flight chunk**, uploads to S3, commits its CAS completion, and exits cleanly with **zero lost work**.
2. **Lease Heartbeats & Monotonic Epoch Fencing:** Workers renew chunk leases every `15s` (TTL `45s`). If a worker dies abruptly (OOM or instant hard preemption), the lease expires, and the Orchestrator increments `lease_epoch` (`1 -> 2`) before dispatching to a new worker. Output paths embed the epoch (`00412_e2.m4s`), and DB completion requires `WHERE lease_epoch == worker_epoch`, permanently fencing zombie writers.
3. **Speculative Execution for Stragglers:** Once **90–95%** of chunks in a job stage finish, the Orchestrator computes the stage median duration `T_med`. Any remaining in-flight chunk running longer than `max(2.5 * T_med, 45s)` (or showing `< 30%` ffmpeg frame progress via heartbeat telemetry) triggers a **Speculative Backup Task** (`epoch = N+1`, tagged to a *different* availability zone / instance family!). Whichever valid worker commits first wins the CAS lock; the Orchestrator sends an immediate cancel signal to the slower sibling and deletes its orphaned scratch object via S3 lifecycle policy.

```text
Time ->  0s        30s       55s       75s       95s      115s
Chunk 1  [===== Encode (Spot A) =====] (Done)
Chunk 2  [=== Spot B Reclaim Notice -> Drain & Finish! ===] (Done, 0% lost)
Chunk 9  [======== Straggler on Noisy Host (Slow!) ............ X (Killed)
                    |
                    +--(95% barrier hit & >2.5x T_med -> Hedge!)
                               [=== Speculative Backup (Spot C) ===] (WINS!)
                                                                     |
                                                                [Stage Join!]
```

4. **Multi-AZ & Multi-Instance-Family Diversification:** Spread Spot capacity across 6+ instance families (`c7i`, `c7a`, `c7g`, `c6i`, `m7i`) and 3+ Availability Zones using capacity-optimized allocation pools so a Spot price spike in one family never starves the fleet.

---

### Deep Dive 5: Multi-Tier Priority Scheduling, Progressive Publish & Lazy Codec Tiering

#### The Bottleneck & Failure Scenario
Two real-world dynamics make naive FIFO queues and eager full-ladder encoding disastrous:
1. **Head-of-Line Blocking:** If a studio drops a 10,000-episode back-catalog migration (`100M` chunks) at 2:00 PM, a FIFO queue stalls every new creator upload for hours, destroying Time-to-First-Play (TTFP).
2. **The Power-Law Compute Burn:** On UGC platforms (YouTube/Meta/TikTok), **90%+ of videos get fewer than 100 views**, while the top 1% drive **80%+ of global watch time**. Encoding every 10-view clip into 4K 10-bit `AV1` + `HEVC` + `H.264` burns **10x more in compute dollars than it will ever save in CDN egress**!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Eager Full-Ladder Encode on Upload** | Simplest pipeline; AV1 ready from view #1. | Slow TTFP (waits on AV1); massive wasted compute on low-view UGC tail. | Small, guaranteed-high-view studio catalogs only. |
| **B. Just-in-Time (JIT) Edge Transcoding** | Zero wasted storage/compute for unviewed videos. | Terrible first-viewer latency; cannot run slow high-efficiency AV1/Per-Title in real time. | Rare legacy archive formats with `< 1` view/month. |
| **C. WFQ Priority Lanes + Progressive Publish + View-Velocity Lazy Codec Tiering** | Sub-30s TTFP; zero head-of-line blocking; mathematically optimal compute-vs-CDN ROI. | Requires dynamic manifest updates and a real-time view-velocity feedback loop. | **Chosen Approach** (YouTube / Meta / Netflix hybrid). |

#### Concrete Mechanics
1. **4-Tier Weighted Fair Queuing (WFQ) with Preemption & Per-Tenant Quotas:**
   - **`P0` (Interactive / Live Proxies):** Dedicated warm reserve pool (`10%` On-Demand + GPU); `< 5s` dispatch latency.
   - **`P1` (Progressive Baseline — `360p`/`720p` `H.264`):** Highest VOD priority (`50%` fleet weight); guarantees creators see a playable link in `< 30s`.
   - **`P2` (Studio SLA / `1080p`–`4K` Masters):** Guaranteed burst capacity (`30%` weight) to hold the `< 5 min` 4K movie SLA; uses Deficit Round Robin (DRR) per tenant so one mega-tenant cannot starve smaller tenants.
   - **`P3` (Lazy `AV1`/`HEVC` Upgrades & Catalog Backfills):** Runs strictly on spare Spot headroom (`10%` guaranteed floor, auto-expands to `90%` during off-peak troughs) and yields instantly when `P0`/`P1` surges.
2. **Progressive Atomic Manifest Publication:**
   - Publish `master.m3u8` / `manifest.mpd` as soon as `P1` (`360p` + `720p` `H.264`) finishes.
   - When `P2` (`1080p`/`4K`) or `P3` (`AV1`) finishes later, write immutable versioned manifests (`master_v2.m3u8`) to S3, then atomically swap the CDN origin alias / short-TTL (`5s`) master pointer. Active viewers seamlessly pick up higher rungs on their next playlist refresh—zero broken segments!
3. **View-Velocity ROI Trigger (Compute-vs-Egress Arbitrage):**
   - For UGC assets, only `H.264` runs on upload. A Kafka + Flink job tracks rolling `views_1h` and `watch_minutes_24h` per `asset_id` and evaluates a continuous break-even equation:

```text
  ROI Condition to Enqueue Lazy Codec Upgrade (e.g., H.264 -> AV1):

  Predicted_Egress_Savings($)  >  Safety_Margin * Encode_Compute_Cost($)

  Where:
    Savings = Forecast_Watch_Hrs * (Bitrate_H264 - Bitrate_AV1) * CDN_$/GB
    Cost    = Video_Duration_Hrs * AV1_Compute_$/Hr

  [Upload] -> P1: 360p/720p H.264 (<30s Live!)
                   |
         (View Velocity < Threshold) -> Stop! Save 90% compute!
                   |
         (Crosses Threshold: e.g., >500 views/hr)
                   v
              P3: Lazy HEVC / AV1 4K HDR -> Atomic Master Manifest Swap!
```

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Poison-Pill / Corrupt Input File** (malformed atom, invalid HEVC NAL causing `ffmpeg` segfault or OOM) | Infinite retry loop crashes worker pool repeatedly; blocks queue. | Run `ffmpeg` inside strict **sandboxed micro-VMs / containers** (`cgroups` RAM/CPU limits + `seccomp` + wall-clock timeout). Classify deterministic non-zero exit codes / OOMs after `2` isolated attempts as `TERMINAL_CORRUPT_MEDIA` -> route to DLQ + notify user with exact timestamp of corruption. |
| **Zone-Wide Spot Capacity Exhaustion** | `P1`/`P2` queues back up; `< 5 min` 4K SLA breached. | Auto-scaler maintains **Multi-AZ, Multi-Family Spot pools** with automated fallback to **On-Demand capacity** strictly for `P0`/`P1`/`P2` when queue wait exceeds `30s`; simultaneously shed/throttle `P3` backfill consumption. |
| **DAG Orchestrator Node Crash** | Active jobs freeze mid-stage; completed chunks never trigger muxing. | Orchestrator nodes are **stateless**; all DAG edges, chunk states, and epoch leases live in the sharded State DB. A background **Orphan Sweeper** scans expired leases (`lease_expires_at < NOW()`) and resumes stalled join barriers automatically within `< 30s`. |
| **Partial VMAF Corruption / Audio Drift** | Visually broken or unwatchable stream published to global CDN (cached at edge!). | **Zero-trust publication gate:** CMAF Packager refuses to emit a manifest unless `100%` of chunks in that rendition carry `status == VMAF_PASS`, continuous contiguous PTS timestamps (`prev_end == next_start ± 1ms`), and valid loudness metadata. |
| **Object Storage S3 Throttling (`503 SlowDown`)** | Thousands of parallel workers reading/writing the same S3 prefix trigger hot-partition rate limits. | Use **high-entropy hashed prefixes** (`s3://bucket/{hash4}/{job_id}/...`) to spread S3 partition load; enable **adaptive exponential backoff + jitter**; co-locate compute workers in the **exact same region** as source/output buckets to eliminate cross-region latency and egress fees. |

### Resiliency, Security & Observability
- **Bulkheads & Sandbox Security (Untrusted Video = Untrusted Code):** Media parsers (`FFmpeg`, `libavcodec`, `libvpx`) are historically notorious CVE/RCE targets. Every untrusted UGC worker runs inside an ephemeral **Firecracker microVM / gVisor sandbox** with zero outbound internet access (only VPC endpoints to scoped S3 buckets via short-lived STS credentials) and read-only root filesystems.
- **Storage Garbage Collection:** Intermediate chunk files (`chunks/{job_id}/...`) and losing speculative outputs accumulate petabytes quickly. Attach aggressive **S3 Lifecycle TTL rules (24–72 hours)** on the scratch chunk prefix so cleanup is automatic even if a job is cancelled mid-flight.
- **Golden SLIs & Dashboards:**
  - *Latency:* `TTFP` (`p50`/`p99` upload-finish to `progressive_ready = true`), Studio 4K 2-hr end-to-end duration (`p99 < 5 min`), and per-tier queue wait time.
  - *Efficiency & Quality:* Spot preemption recovery rate (`wasted_compute_pct < 5%`), speculative hedge hit rate, average VMAF & bitrate reduction % vs. static ladder, and lazy AV1 ROI dollar savings.
  - *Health:* Worker OOM/crash rate by codec/container, VMAF retry rate (spikes catch broken encoder flag deploys immediately!), and DLQ poison-pill count.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: How do you handle Adobe-style complex rendering graphs (color LUTs, overlays, speed ramps, cross-fade transitions across scene cuts) that span chunk boundaries?**
> Splitting cleanly at hard scene cuts breaks down when a **2-second cross-fade dissolve** or **temporal denoiser** spans chunk `K` and `K+1`. We solve this with **Boundary Halo Overlapping**: the splitter assigns each render worker its core range `[T_start, T_end]` plus a small read-only overlap halo (`±16 frames` or transition duration) from adjacent frames. The worker computes temporal filters/transitions accurately across the overlap, then **trims and discards the halo** before final Closed-GOP encoding and CMAF output.

**Q2: How do you guarantee deterministic 2-pass rate control (VBR) across 1,440 independent chunk workers without running a slow serial pass?**
> Classic 2-pass VBR needs global movie complexity stats before allocating bits per second. In our distributed DAG, **Pass 1 is also fully parallelized**: every chunk runs a super-fast Pass-1 analysis (or reuses the Convex-Hull probe stats) emitting a tiny ~50 KB stats file to S3. A single lightweight **Global Bitrate Allocator** (< 2 seconds!) merges all 1,440 stats files, computes the globally optimal target bitrate / CRF per chunk under VBV buffer constraints, and distributes those exact targets to Pass-2 chunk workers.

**Q3: What if a single 4K movie has DRM (Widevine + FairPlay) requirements—do you have to encrypt and store two separate copies of the entire movie?**
> Historically yes (`AES-CTR` for Widevine/PlayReady vs. `AES-CBC` for FairPlay). Modern pipelines solve this by standardizing on **CMAF with `CBCS` (Common Encryption AES-CBC pattern mode)**, which is supported natively by Widevine, PlayReady, and FairPlay. We encrypt each CMAF segment **once** with a single content key (`CEK`) during Stage 4 packaging, and simply emit separate DRM license headers (`PSSH` boxes / `#EXT-X-KEY`) inside the DASH and HLS manifests—preserving our 50% storage savings!

**Q4: How do you prevent a bad encoder release (e.g., upgrading `SVT-AV1` introduces subtle green-tint artifacts or a 20% bitrate regression) from silently corrupting 10M videos?**
> Never roll out codec binaries directly to 100% of production. Use a **Canary Validation Harness**: every new encoder image first runs offline against a curated **Golden Corpus** of 500 diverse clips (animation, dark film grain, HDR10, sports, screen text) verifying strict regressions (`ΔVMAF >= -0.2`, `ΔBitrate <= +1%`, zero pixel-checksum anomalies). In production, shadow-encode 0.1% of live traffic and auto-halt rollout if canary `vmaf_retry_rate` or `avg_bitrate_kbps` drifts beyond 2σ.

**Q5: How do you support HDR10+ and Dolby Vision (dynamic per-frame metadata) through a chunked parallel pipeline?**
> Unlike static HDR10 (single mastering display metadata block for the whole movie), **Dolby Vision and HDR10+** carry **frame-accurate dynamic tone-mapping metadata** (RPU / SEI NAL units). During Stage 1 Demux, we extract the full RPU sidecar binary stream indexed by exact frame number, slice the RPU sidecar identically to the video Shot Map (`[frame_start, frame_end]`), pass each chunk's RPU slice to its worker so the encoder injects it frame-accurately, and verify RPU frame-count continuity at Stage 4 before packaging.

**Q6: If an influencer's video suddenly goes viral at 100,000 views/minute, won't the Lazy AV1 job race with millions of concurrent CDN requests?**
> No, because **progressive manifests are immutable and versioned**. All 100K/min viewers continue hitting CDN-cached `H.264` segments from `master_v1.m3u8` with zero interruption. Once the Lazy `AV1` DAG finishes (~3 minutes later) and writes `master_v2.m3u8` (which lists both `AV1` and `H.264` codecs), the CDN origin flips the alias with a short 5–10s TTL. Clients supporting AV1 smoothly switch to AV1 segments on their next manifest fetch, immediately slashing egress bandwidth by 30–50% during the viral peak.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | Direct-to-Object-Store **Data Plane** (byte-range I/O) decoupled from **DAG Control Plane** (Sharded State DB + WFQ Priority Queues) & **Heterogeneous Compute Plane**. |
| **4K 2-Hr `< 5 min` Math** | Split 7,200s into ~1,440 **5s Closed-GOP scene chunks** -> `35s split + 120s parallel encode (1,500 workers) + 15s VMAF tail + 30s CMAF mux ≈ 3.3 min`. |
| **Splitting & Reassembly** | **Scene-cut + Closed-GOP I-frame alignment** identical across all rungs; **demux audio intact** (zero sync drift); package once in **CMAF (`fMP4` + `CBCS` DRM)** for dual HLS/DASH. |
| **Quality & Bitrate Math** | **Per-Title / Shot Convex Hull** (bitrate-vs-VMAF Pareto frontier saves up to 80% bandwidth on animation) + **in-RAM chunk VMAF gate** with targeted single-chunk CRF retries. |
| **Silicon Arbitrage** | **VPU/ASIC** (high-volume UGC) + **Spot GPU** (fast TTFP & VFX shaders) + **Spot CPU (`x265`/`SVT-AV1`)** (max CDN bit-savings on Studio/viral titles). |
| **Spot Resilience & Tail** | 4–6s chunks (`< 120s` eviction window) + **Graceful Drain watcher** + **`lease_epoch` fenced paths** (`{seq}_e{epoch}.m4s`) + **Speculative Backup** past 95% barrier. |
| **Scheduling & Economics** | **4-Tier WFQ** (`P0` Live -> `P1` 360p/720p Progressive `< 30s` -> `P2` Studio 4K -> `P3` Lazy AV1 triggered by Flink **View-Velocity ROI**). |
| **Security & Operations** | Untrusted `ffmpeg` isolated in **Firecracker/gVisor sandboxes** (no internet); **Golden Corpus** codec canaries; S3 lifecycle TTL on scratch chunks. |
