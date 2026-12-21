# Design an Enterprise Secure Document Management & Search Platform (Upload, Scan, Index)

> **Target Context:** Enterprise Content Storage (JPMorgan Chase, Adobe, Microsoft, Google)

---

## 1. Problem Overview & Core Architectural Tension

An Enterprise Secure Document Management & Search Platform (think Microsoft SharePoint/Purview, Google Workspace Drive, Adobe Document Cloud, or JPMorgan Chase's regulated document vaults) ingests, sanitizes, encrypts, stores, versions, governs, and searches billions of sensitive files across tens of thousands of isolated organizations. Unlike consumer cloud storage where files are mostly static media blobs, an enterprise vault must treat every incoming file as **hostile until proven safe**, enforce **cryptographic tenant isolation and regulatory immutability (SEC 17a-4, FINRA, HIPAA, GDPR)**, extract searchable text and semantics from messy binary formats (scanned PDFs, Office suites, CAD, archives), and serve sub-250ms hybrid search without ever leaking a single unauthorized document—or even revealing that it exists.

Three core architectural tensions make this platform exceptionally hard at petabyte scale:

1. **Zero-Trust Ingestion & Blast-Radius Containment vs. Upload UX & Indexing Freshness:** Untrusted multi-GB binaries routinely harbor zero-day parser exploits, macro malware, zip bombs, and accidentally pasted PII/PCI secrets. You cannot let raw uploads touch production buckets or application-tier parsers, yet users expect resumable gigabyte-speed uploads and searchability within seconds.
2. **Zero-Leakage ACL Search vs. Sub-250ms Retrieval & 10M-Doc Bulk Re-ACL:** Every search query, snippet, and facet count must honor complex hierarchical folder, group, and document ACLs with zero unauthorized leakage. Yet if an admin removes a contractor group from a root folder containing **10 million documents**, re-parsing and re-indexing 10 million PDFs would melt the search cluster for hours while leaking access in the meantime.
3. **Cryptographic Tenant Isolation (CMK) & WORM Immutability vs. Multi-Tenant Search Efficiency:** Regulated enterprises demand Customer-Managed Keys (BYOK/HYOK) with instant revocation, plus Write-Once-Read-Many (WORM) Legal Holds that even root admins cannot delete. Meanwhile, full-text inverted indexes and dense vector indexes require plaintext tokens/embeddings and compact multi-tenant storage to stay fast and economically viable.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Resumable Upload & Zero-Trust Staged Ingestion:** Support direct multipart uploads up to 50 GB into an isolated quarantine zone, followed by sandboxed antivirus/malware scanning, Content Disarm & Reconstruction (CDR), and DLP/PII classification before atomic promotion to production storage.
2. **Tenant-Isolated Encryption & Immutable Versioning:** Encrypt every document version with per-object Data Encryption Keys (DEKs) wrapped by Tenant Customer-Managed Keys (CMKs). Preserve copy-on-write immutable version history alongside WORM retention policies and Legal Holds.
3. **Async Extraction, OCR & Hybrid Search:** Extract text and metadata from PDFs, Office files, emails, and scanned images (OCR), chunk content, and support combined **BM25 keyword + dense semantic vector search** with faceted metadata filters (author, date, MIME type, DLP label).
4. **Fine-Grained ACL Enforcement & Rapid Propagation:** Enforce hierarchical folder, group, role, and document-level permissions (RBAC/ReBAC) across search, preview, and download, propagating permission revocations within seconds without bulk re-parsing.
5. **Secure Watermarked Viewing & Tamper-Evident Audit Trails:** Stream dynamically watermarked page views in the browser for restricted (`VIEW_ONLY`) files without exposing raw binaries, and record every upload, search, view, ACL edit, and Legal Hold in a cryptographically verifiable audit log.

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Security (Top Priority)** | **Zero cross-tenant leakage** and **zero unauthorized search/view leakage** (fail-closed on scan, KMS, or authz ambiguity). |
| **Consistency Model** | **Strong consistency (ACID)** for document metadata, versions, ACL mutations, and Legal Holds; **near-real-time eventual consistency** (`< 30s` p95 text indexing, `< 5s` p99 ACL revocation enforcement in search). |
| **Availability** | **99.99%** for Document View/Download and Search Read APIs; **99.95%** for Upload & Control Plane APIs; durable async queues for Scan/OCR/Index pipelines. |
| **Latency** | Hybrid Search: `< 250ms` p99; Authz check: `< 15ms` p99; Upload Init: `< 150ms` p99; Dynamic Watermarked First-Page Render: `< 400ms` p99. |
| **Durability & Retention** | **99.999999999% (11 nines)** object durability; `RPO = 0` on metadata/audit; **7–10+ year WORM retention** (SEC 17a-4, FINRA) with GDPR erasure workflow when no Legal Hold applies. |
| **Compliance & Isolation** | FIPS 140-3 KMS/HSM CMKs (BYOK/HYOK), SOC 2 Type II, ISO 27001, regional data residency pinning, and strict noisy-neighbor protection. |

### Out of Scope
- Real-time collaborative document co-authoring (OT/CRDT live cursor editing like Google Docs / Office Online).
- Authoring proprietary antivirus heuristic engines or zero-day kernel signatures (we integrate commercial multi-engine AV + YARA + CDR engines inside isolated microVMs).
- Full legal e-Discovery courtroom review and redaction UI (we provide Legal Hold APIs, WORM preservation, and bulk e-Discovery export bundles).

---

## 3. Back-of-the-Envelope Estimations

Assume a global enterprise platform at **Microsoft SharePoint / Google Workspace / Adobe Enterprise** scale: **50,000 enterprise tenants**, **50M active enterprise users**, and **10 Billion logical documents** (average **2 immutable versions/doc = 20B stored object versions**).

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Raw Blob Storage (Current)** | 20B versions × 2 MB avg size (up to 50 GB tail) | **~40 PB** (~30 PB post-compression) |
| **5-Year Blob Storage** | 50M new versions/day × 2 MB × 1,825 days + 40 PB | **~220 PB** (tiered Hot/Warm/Cold) |
| **Daily Uploads & Ingress** | 50M uploads/day (~580/s avg, 5x business peak) | **~3,000 uploads/s peak (~6 GB/s)** |
| **Text Extraction & OCR** | 50M docs/day × 100 KB text; 10% need OCR (~2 pg) | **5 TB/day text; ~500 OCR pg/s peak** |
| **Metadata DB Footprint** | 10B docs + 20B versions × 1 KB + indexes | **~35 TB** (sharded by `tenant_id`) |
| **Inverted Search Index (BM25)** | 10B docs × 100 KB text × 15% index ratio × 2 rep | **~300 TB** (tiered NVMe + S3 warm) |
| **Vector Index (Semantic)** | 2B active docs × 5 chunks = 10B vecs × 768 B (int8) | **~7.7 TB** (vs. 31 TB fp32; DiskANN) |
| **Search Query QPS** | 50M users × 10 searches/day (~5.8K avg, 5x peak) | **~30,000 Search QPS peak** |
| **View / Download QPS** | 50M users × 40 views/day (~23K avg, 4.5x peak) | **~100,000 Read QPS peak** |

### Architectural Implications
- **Direct-to-Object-Store Multipart Uploads are Mandatory:** Proxying **6 GB/s** of raw multi-GB uploads through API gateways would saturate NICs, explode memory, and expose application tiers to malicious payloads. Clients must upload chunks directly to an isolated **Quarantine Object Bucket** via short-lived pre-signed URLs.
- **Separate CPU Text Extraction from GPU OCR & Quantize Vectors:** At **500 OCR pages/sec peak**, GPU OCR takes seconds per file whereas native PDF/DOCX extraction takes milliseconds. Mixing them in one queue causes head-of-line blocking. Likewise, **31 TB** of raw `fp32` embeddings is prohibitively expensive in RAM; we must use **int8/Product Quantization (PQ) + DiskANN on NVMe** (~7.7 TB footprint) and tier cold documents (>12 months untouched) onto searchable S3 snapshots.
- **Tenant-Aware Sharding & Hybrid Silo/Pool Tiers:** A **35 TB** metadata store and **300 TB** search index cannot live on one cluster, nor can a single mega-tenant (e.g., JPMorgan migrating 5M PDFs) starve smaller tenants. Every data store partitions cleanly by `tenant_id`, with dedicated `Silo` shards for regulated whale tenants and routed `Pool` shards for SMBs.

---

## 4. Core Entities & Data Model

Three core invariants govern this data model:
1. **No binary leaves Quarantine unverified:** Every uploaded version starts in `QUARANTINED` and is invisible to search and readers until AV, CDR, and DLP pass and a new CMK-encrypted object is committed in Production.
2. **Versions and Audit Logs are strictly immutable:** Edits append a new `document_versions` row (`version_seq + 1`); deletes only flip a soft-delete pointer unless `legal_hold_count == 0` and `retention_until` has expired.
3. **Search never embeds flattened user lists:** Documents link to lightweight indirect `acl_container_id` / `acl_set_id` tokens rather than arrays of 50,000 user IDs.

### Storage Engine Selection
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Documents, Versions, Legal Holds, Scan Jobs, Outbox** | **Sharded PostgreSQL** (sharded by `tenant_id`) | Strong ACID transactions across version promotion, legal hold counts, and transactional outbox; co-locates a tenant's relational graph on a single shard. |
| **Quarantine & Production Blobs** | **Object Store (S3 / GCS / Blob)** — Separate AWS Accounts/Buckets | 11-nines durability, direct pre-signed multipart upload, lifecycle auto-expiry on Quarantine, and **S3 Object Lock (Compliance WORM)** on Production. |
| **ACL / Permission Graph** | **ReBAC Store (SpiceDB / Google Zanzibar model)** + **Redis Cache** | Sub-15ms transitive folder/group/role checks, monotonic consistency tokens (**Zookies**), and O(1) bulk folder permission updates. |
| **Hybrid Full-Text & Vector Search** | **OpenSearch / Vespa** (Tenant-Routed Shards + DiskANN NVMe) | Native BM25 inverted index + quantized ANN vector search + fast bitmap filtering on `tenant_id`, `acl_tokens`, and DLP tags in one engine. |
| **Event Backbone & Pipeline Buffers** | **Apache Kafka** (Priority-Tiered Topics) | Durable backpressure between Upload, Sandbox Scanning, Extraction, GPU OCR, and Indexing; replayable on parser upgrades. |
| **Tamper-Evident Audit Trail** | **Append-Only WORM S3 Parquet + Hash-Chain Index (ClickHouse)** | Cryptographically chained immutable audit logs queryable by compliance teams and streamed in real time to tenant SIEMs. |

### Concrete Schema Outline (PostgreSQL, Sharded by `tenant_id`)

```sql
-- 1. Logical Documents (Mutable pointer to latest promoted version + folder)
CREATE TABLE documents (
  tenant_id           UUID        NOT NULL,  -- Primary Shard Key
  doc_id              UUID        NOT NULL,
  parent_folder_id    UUID        NOT NULL,  -- Drives inherited ACL token
  acl_set_id          UUID        NOT NULL,  -- Inherited or custom ACL token
  latest_version_id   UUID,                  -- NULL until v1 passes scan!
  title               TEXT        NOT NULL,
  mime_type           VARCHAR(128) NOT NULL,
  dlp_classification  VARCHAR(32) NOT NULL DEFAULT 'INTERNAL', -- PUBLIC|INTERNAL|CONFIDENTIAL|RESTRICTED
  legal_hold_count    INT         NOT NULL DEFAULT 0,          -- >0 blocks physical purge
  retention_until     TIMESTAMPTZ,           -- WORM regulatory lock expiry
  status              VARCHAR(24) NOT NULL,  -- PENDING|ACTIVE|QUARANTINED_RETRO|SOFT_DELETED
  version_lock        BIGINT      NOT NULL DEFAULT 1,          -- Optimistic concurrency
  updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (tenant_id, doc_id)
);
CREATE INDEX idx_docs_folder ON documents (tenant_id, parent_folder_id);

-- 2. Immutable Document Versions (Append-only; envelope encryption metadata)
CREATE TABLE document_versions (
  tenant_id           UUID        NOT NULL,
  version_id          UUID        NOT NULL,
  doc_id              UUID        NOT NULL,
  version_seq         INT         NOT NULL,
  sha256_digest       CHAR(64)    NOT NULL,  -- Integrity + per-tenant dedup check
  size_bytes          BIGINT      NOT NULL,
  prod_bucket_uri     TEXT        NOT NULL,  -- Encrypted object in Prod WORM bucket
  cmk_key_arn         TEXT        NOT NULL,  -- Tenant BYOK/HYOK KMS key reference
  wrapped_dek_b64     TEXT        NOT NULL,  -- AES-256-GCM DEK wrapped by CMK
  cdr_sanitized       BOOLEAN     NOT NULL DEFAULT FALSE,
  scan_state          VARCHAR(24) NOT NULL,  -- QUARANTINED|CLEAN|INFECTED|DLP_BLOCKED
  created_by          UUID        NOT NULL,
  created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (tenant_id, version_id),
  UNIQUE (tenant_id, doc_id, version_seq)
);

-- 3. Legal Holds (Many-to-many matter holds; WORM compliance gate)
CREATE TABLE legal_holds (
  tenant_id           UUID        NOT NULL,
  hold_id             UUID        NOT NULL,
  matter_code         VARCHAR(64) NOT NULL,
  target_type         VARCHAR(16) NOT NULL,  -- DOCUMENT | FOLDER | CUSTODIAN
  target_id           UUID        NOT NULL,
  placed_by           UUID        NOT NULL,
  released_at         TIMESTAMPTZ,
  created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (tenant_id, hold_id)
);

-- 4. ReBAC Relation Tuples (Stored in Zanzibar/SpiceDB, tenant-prefixed)
-- Format: (object_type:object_id#relation @ subject_type:subject_id)
-- Examples:
--   folder:t1_root9#parent       @ folder:t1_root0
--   folder:t1_root9#viewer       @ group:t1_eng#member
--   doc:t1_doc77#parent          @ folder:t1_root9
--   doc:t1_doc77#viewer          @ user:t1_alice        (explicit override)
```

---

## 5. API & System Interface Contract

Every API enforces mTLS/TLS 1.3, derives `tenant_id` and `principal_id` strictly from a verified OIDC/SAML JWT (never trusting client-supplied tenant or ACL headers), and requires an `Idempotency-Key` on all mutating calls.

### 1. Initiate Resumable Multipart Upload (Direct to Quarantine)
```http
POST /v1/uploads:initiate
Authorization: Bearer <OIDC_JWT>
Idempotency-Key: upl_init_9f82c1a
```
**Request:**
```json
{
  "parent_folder_id": "fld_root_9",
  "filename": "Q4_Merger_Valuation.pdf",
  "size_bytes": 48234496,
  "sha256_digest": "e3b0c44298fc1c149afbf4c8996fb924...",
  "part_count": 5
}
```
**Response (`201 Created`):**
```json
{
  "upload_session_id": "usess_88210",
  "doc_id": "doc_7741",
  "version_id": "ver_1001",
  "part_urls": [
    { "part_number": 1, "put_url": "https://quarantine-s3.../part1?X-Amz-Sig=..." }
  ],
  "expires_at": "2026-12-21T17:15:00Z"
}
```

### 2. Complete Upload & Trigger Zero-Trust Scan Pipeline
```http
POST /v1/uploads/{upload_session_id}:complete
Idempotency-Key: upl_done_9f82c1a
```
**Request:** `{ "parts": [{ "part_number": 1, "etag": "\"9b2cf...\"" }] }`
**Response (`202 Accepted`):**
```json
{
  "doc_id": "doc_7741",
  "version_id": "ver_1001",
  "scan_state": "QUARANTINED",
  "status_url": "/v1/ingestion-jobs/ver_1001"
}
```

### 3. ACL-Enforced Hybrid Search (BM25 + Dense Vector + Facets)
```http
POST /v1/search
Authorization: Bearer <OIDC_JWT>
```
**Request:**
```json
{
  "query": "indemnification cap for Series B merger",
  "mode": "HYBRID",
  "filters": { "mime_types": ["application/pdf"], "dlp_max": "CONFIDENTIAL" },
  "page_size": 20,
  "cursor": "eyJzY29yZSI6MTQuMiwiaWQiOiJkb2NfNzc0MSJ9"
}
```
**Response (`200 OK`, `< 250ms` p99):**
```json
{
  "hits": [
    {
      "doc_id": "doc_7741",
      "title": "Q4_Merger_Valuation.pdf",
      "score": 0.94,
      "matched_page": 14,
      "snippet": "...aggregate <em>indemnification cap</em> shall not exceed...",
      "access_mode": "VIEW_ONLY_WATERMARKED"
    }
  ],
  "next_cursor": "eyJzY29yZSI6MTEuOSwiaWQiOiJkb2NfOTAxMiJ9",
  "consistency_token": "zookie_t1_9928412"
}
```

### 4. Atomic Folder/Document ACL Mutation
```http
POST /v1/acls:batchUpdate
Idempotency-Key: acl_upd_5510
```
**Request:**
```json
{
  "operations": [
    { "action": "REVOKE", "object": "folder:fld_root_9", "relation": "viewer", "subject": "group:contractors" }
  ]
}
```
**Response (`200 OK`):** `{ "applied": 1, "zookie": "zookie_t1_9928413", "acl_epoch": 44019 }`

### 5. Create Watermarked View Session / Place Legal Hold
- `POST /v1/documents/{doc_id}/view-session` -> Verifies ReBAC `viewer` permission + checks CMK active status -> returns short-lived (`5 min`) viewer token scoped to `(user_id, session_ip, version_id)` for streaming watermarked page tiles.
- `POST /v1/legal-holds` (`Idempotency-Key` required) -> Atomically increments `legal_hold_count`, applies S3 Object Lock legal-hold flag on target object versions, and writes a signed WORM audit record.

---

## 6. High-Level Design (HLD) — Working Baseline

The architecture strictly isolates the **Untrusted Quarantine Ingestion Zone** from the **Trusted Production Storage & Search Plane**, while placing a **Query Rewrite & Authz Enforcement Proxy** in front of all search and viewing paths.

```text
+------------------------------------------------------------------------+
| Enterprise Clients (Web / Desktop Sync / Mobile / Enterprise API)      |
+-------+-------------------------+-------------------------+------------+
        | 1. Direct Multipart PUT | 2. Metadata/ACL/Hold    | 3. Search /
        | (Pre-Signed URL, TLS)   |    REST/gRPC APIs       |    View APIs
        v                         v                         v
+-------+-----------+   +---------+---------+     +---------+------------+
| QUARANTINE BUCKET |   | Control Plane API |     | Search & View Proxy  |
| (Isolated Account |   | (Upload, Versions,|     | (JWT -> Tenant/ACL   |
|  No Read/Exec,    |   |  Legal Hold, ACL) |     |  Enforcer, Watermark)|
|  24h Auto-Expire) |   +----+----------+---+     +----+--------+--------+
+---------+---------+        |          |              |        |
          | S3 Event         v          v              |        |
          v             +----+----+ +---+-----------+  |        |
+---------+---------+   | Sharded | | ReBAC Authz   |<-+        |
| Kafka: ingest.raw |   | PG DB   | | (SpiceDB +    |           |
+---------+---------+   | +Outbox | |  Redis Cache) |           |
          |             +----+----+ +---------------+           |
          v                  |                                  |
+---------+--------------+   | (Metadata + Audit Events)        |
| Firecracker Sandbox    |   v                                  v
| Workers (No Internet): | [Kafka Event Bus]          +---------+--------+
|  AV -> CDR -> DLP/PII  |   |                        | Hybrid Search    |
+---------+--------------+   +-----------+            | (OpenSearch /    |
          | Clean Binary                 |            |  Vespa: BM25 +   |
          v                              v            |  DiskANN Vector) |
+---------+--------------+   +-----------+----------+ +---------+--------+
| Promotion & KMS Service|   | Async Extraction &   |           ^
| (Per-Ver DEK Wrapped   |   | Indexing Pipeline    |           |
|  by Tenant CMK/HSM)    |   | (Fast CPU / GPU OCR  |-----------+
+---------+--------------+   |  -> Chunk -> Embed)  |  (Index Chunks +
          |                  +----------------------+   ACL Tokens)
          v                              ^
+---------+--------------+               | (Authorized Decrypt via DEK)
| PROD WORM BUCKET       |---------------+------------+
| (CMK Envelope Enc,     |                            v
|  S3 Object Lock,       |                  +---------+--------+
|  Immutable Versions)   |                  | Streaming Render |
+------------------------+                  | & Dynamic        |
                                            | Watermark Svc    |
                                            +------------------+
```

### Write Path Walkthrough (Upload -> Zero-Trust Scan -> Promote -> Index)
1. **Initiate & Direct Upload:** Client calls `POST /v1/uploads:initiate`. Control Plane verifies `editor` permission on `parent_folder_id` via **ReBAC Authz**, creates a `QUARANTINED` version row, and returns short-lived pre-signed PUT URLs pointing exclusively to the **Quarantine Bucket** (separate cloud account, zero read/list access for users).
2. **Seal & Enqueue:** Client uploads parts directly to Quarantine and calls `:complete`. Control Plane validates multipart ETags/SHA-256 and atomically emits an `upload.sealed` outbox event to `Kafka: ingest.raw`.
3. **Zero-Trust Sandbox Scan:** An ephemeral **Firecracker microVM** worker pulls the raw blob from Quarantine (no outbound network egress) and runs multi-engine AV/YARA, **Content Disarm & Reconstruction (CDR)** (stripping weaponized macros/JS), and **DLP/PII classification**. Infected files fail closed (`scan_state = INFECTED`), trigger a SIEM alert, and auto-expire from Quarantine.
4. **CMK Promotion:** For clean files, the **Promotion Service** requests a fresh 256-bit `DEK` wrapped by the tenant's **Customer-Managed Key (CMK)**, encrypts the sanitized binary in memory, writes it atomically to the **Production WORM Bucket**, verifies SHA-256, deletes the Quarantine object, updates `documents.latest_version_id` in PostgreSQL, and emits `document.promoted` via Outbox.
5. **Async Extraction & Indexing:** The **Extraction Pipeline** consumes `document.promoted`, decrypts the binary in memory inside an isolated parser sandbox, extracts text (routing scanned pages to the GPU OCR pool), splits text into layout-aware chunks, generates dense embeddings, and writes both BM25 tokens and quantized vectors—tagged with `tenant_id`, `acl_container_id`, and `dlp_classification`—into **Hybrid Search**.

### Read Path Walkthrough (ACL-Enforced Hybrid Search & Watermarked Viewing)
1. **Query Rewrite & Early-Binding Authz:** User submits `POST /v1/search`. The **Search Proxy** validates the JWT, fetches the user's active tenant, transitive groups, and authorized container tokens from **ReBAC Authz** (plus the tenant's latest `zookie`), and unconditionally injects `tenant_id` + `acl_tokens` filters into the query.
2. **Hybrid Retrieval:** **OpenSearch/Vespa** executes filtered BM25 keyword search and filtered DiskANN vector search across the tenant's routed shards, fusing candidate scores via **Reciprocal Rank Fusion (RRF)**.
3. **Late-Binding Verification:** Before returning results, the Search Proxy runs a single batched `BatchCheck(user, top_K_doc_ids, zookie)` against **ReBAC Authz** to eliminate any sub-second propagation window, strips snippets if DLP requires, logs the search to the **Audit Trail**, and returns the response.
4. **Watermarked Viewing:** When the user opens a restricted document, the **Streaming Render Service** verifies the short-lived viewer session token, decrypts the version via CMK/DEK in memory, renders requested pages into WebP/SVG tiles, composites a dynamic user/IP/timestamp forensic watermark, and streams the tile without exposing the underlying file.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline diagram satisfies every functional requirement on paper, but enterprise scale and adversarial security expose five brutal engineering walls. Let's solve each one concretely.

---

### Deep Dive 1: Zero-Trust Staged Ingestion Pipeline (Quarantine -> Sandbox/CDR -> DLP -> CMK Promotion)

#### The Bottleneck & Threat Scenario
An attacker (or compromised vendor) uploads a 40 MB "invoice.pdf" that is actually a **polyglot zip bomb + PDFium zero-day heap overflow** designed to escape the text parser and steal AWS IAM credentials or read other tenants' files in memory. Alternatively, an employee accidentally uploads an unencrypted spreadsheet containing 50,000 customer SSNs into a `PUBLIC` company folder. If raw files ever land in the production bucket or run inside shared JVM/Node app servers, a single parser bug becomes a cross-tenant data breach.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Inline Proxy Scanning (Scan During HTTP Upload)** | Immediate sync verdict before `200 OK`. | Breaks on multi-GB files (HTTP timeouts); couples API gateways to slow AV/CDR; huge DoS vector. | Tiny files (<5 MB) in low-scale web apps. |
| **B. Direct to Prod Bucket + Async Post-Scan** | Simplest upload path; fast availability. | **Unacceptable race window:** another user or indexer can download/parse malware before scan completes. | Never in regulated enterprise storage. |
| **C. Quarantine Bucket + Ephemeral Firecracker Sandbox (AV + CDR + DLP) + Atomic CMK Promotion** | Zero blast radius; raw bytes never touch prod or parsers; handles 50 GB resumable files; strips unknown zero-days via CDR. | Extra hop (copy + re-encrypt) adds 1–5s latency before a new file becomes viewable. | **Chosen Approach** (Banking / Defense / Enterprise standard). |

#### Concrete Mechanics
1. **Hard Quarantine Isolation:** The Quarantine Bucket lives in a separate cloud security account with `DenyAll` read/list policies for end-users and application services, `s3:PutObject` granted solely via single-object pre-signed URLs, and a strict 24-hour lifecycle auto-purge.
2. **Ephemeral MicroVM Sandboxing:** Each scan job executes inside a lightweight **Firecracker microVM** (`< 150ms` cold boot from snapshot) with **zero network egress**, read-only rootfs, seccomp filters, and strict cgroup bounds (2 vCPU, 2 GB RAM, 30s hard timeout, max decompression ratio `100:1` to neutralize zip bombs). After scanning a single file (or tenant batch for low-risk MIME), the VM memory is wiped and destroyed.
3. **Defense-in-Depth Scan Chain (AV + CDR + DLP):**
   - **Stage 1 (Static/AV):** True MIME magic-byte verification (reject extension spoofing), multi-engine AV (e.g., ClamAV + commercial engine), and YARA rules.
   - **Stage 2 (CDR — Content Disarm & Reconstruction):** For high-risk formats (PDF, DOCX, XLSX, PPTX), CDR does not merely look for known signatures—it **deconstructs the file into raw primitives** (text, fonts, images), strips embedded JavaScript, VBA macros, external hyperlinks/DDE links, and reconstructs a provably clean file. (Regulated tenants can opt to retain the original raw file in a locked `vault-raw` bucket accessible only to Security Ops.)
   - **Stage 3 (DLP/PII Classification):** Runs deterministic regex + Luhn/checksum validators + lightweight NER models to detect SSNs, PANs, API keys, and IBANs. Tags the document (`CONFIDENTIAL`/`RESTRICTED`) or blocks promotion (`DLP_BLOCKED`) if policy forbids PII in that folder.
4. **Atomic Promotion with CMK Envelope Encryption:** Only upon receiving a cryptographically signed `ScanAttestation` from the sandbox coordinator does the Promotion Service stream-encrypt the sanitized binary with a fresh AES-256-GCM DEK (wrapped by the tenant's CMK), write to the Prod Bucket, verify SHA-256, delete the Quarantine copy, and flip `documents.latest_version_id` in PostgreSQL.

```text
[Client] --Pre-Signed PUT--> [Quarantine S3 (No Read, 24h TTL)]
                                      | (S3 Event -> Kafka)
                                      v
                  +-------------------+-------------------+
                  | Ephemeral Firecracker MicroVM         |
                  | (No Egress, seccomp, Max Ratio 100:1) |
                  |  1. Magic-Byte + Multi-AV + YARA      |
                  |  2. CDR (Strip JS/Macros -> Rebuild)  |
                  |  3. DLP/PII Classifier (Tag / Block)  |
                  +---------+-------------------+---------+
                            | INFECTED /        | CLEAN + Signed
                            | DLP_BLOCKED       | ScanAttestation
                            v                   v
                    [SIEM Alert +       [Promotion Service]
                     Purge Object]       (Gen DEK -> Wrap w/ Tenant CMK
                                          -> Encrypt -> Prod WORM S3
                                          -> Commit PG + Delete Quar.)
```

---

### Deep Dive 2: Async Extraction, OCR & Hybrid Indexing Pipeline (BM25 + Dense Vector at 10B Scale)

#### The Bottleneck & Failure Scenario
Once promoted, 50 million heterogeneous files per day must become searchable within `< 30s` p95. Three bottlenecks immediately crush naive pipelines:
1. **Head-of-Line Blocking:** A 400-page scanned legal binder requiring GPU OCR takes 45 seconds, whereas a 50 KB Word doc takes 20 milliseconds. Putting both in one Kafka topic stalls interactive enterprise uploads behind batch OCR jobs.
2. **Keyword vs. Semantic Recall Gap:** Legal and financial teams search both **exact identifiers** (`"Contract #JPM-2026-8841"`, `"Section 14.2(b)"`—where pure vector search fails miserably) and **conceptual queries** (`"liability cap if vendor suffers ransomware"`—where pure BM25 misses exact synonyms).
3. **Vector Memory Explosion:** Storing 10 billion 768-dim `fp32` vectors in RAM costs **~31 TB of RAM** (~$300K+/month in memory alone before replicas).

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Pure BM25 Inverted Index** | Exact ID/code matching; mature compression; cheap RAM/disk. | Poor semantic recall on paraphrased natural-language queries. | Log search, exact SKU lookup. |
| **B. Pure Dense Vector DB (In-Memory HNSW)** | Great conceptual recall. | Fails exact contract/policy IDs; 31 TB RAM cost at 10B chunks; poor ACL pre-filtering at high selectivity. | Small semantic-only RAG corpora (<50M chunks). |
| **C. Priority-Tiered Extraction + Hybrid BM25 + Quantized DiskANN Vector + RRF Fusion** | Exact + semantic precision; 4x–8x lower RAM via int8/PQ + NVMe DiskANN; OCR never blocks fast text. | Dual indexing pipeline and score calibration (RRF) tuning. | **Chosen Approach** (Enterprise Search at 10B scale). |

#### Concrete Mechanics
1. **Three-Lane Priority Kafka Routing:** The Extraction Router inspects `mime_type`, `size_bytes`, and whether PDF pages contain embedded text layers:
   - **Lane 1 (`extract.fast.cpu`):** Native text/Office/digital PDFs (`< 50 MB`) -> sandboxed CPU parsers (PDFium/Apache Tika in Firecracker), indexed in `< 5s`.
   - **Lane 2 (`extract.ocr.gpu`):** Scanned PDFs/TIFFs/images -> split into page batches and dispatched to auto-scaling GPU OCR workers (PaddleOCR / cloud Vision OCR). For immediate UX, filename + metadata are indexed in `< 2s` while OCR text backfills incrementally!
   - **Lane 3 (`extract.bulk.slow`):** Oversized files (`> 50 MB`), nested ZIP archives, and overnight tenant migrations -> strictly rate-limited bulkhead so they never affect live SLAs.
2. **Layout-Aware Chunking & Quantized Hybrid Storage:** Extracted text is segmented into **~400-token layout-aware chunks** preserving `(doc_id, version_id, page_no, section_heading)` so search hits jump directly to the exact highlighted page. Embeddings (768-dim) are compressed with **Scalar Quantization (`int8`) + Product Quantization (PQ)** stored on **NVMe-backed DiskANN graphs** (~7.7 TB total across hot shards, cutting RAM by ~75% with <1.5% recall@10 drop).
3. **Hot/Warm/Cold Index Tiering:** Documents modified or accessed in the last 12 months live in the **Hot NVMe Hybrid Tier** (BM25 + Vectors). Older archival documents (`1–10 years`) drop dense vectors and move to a **Warm/Cold BM25 Searchable Snapshot Tier on S3**, slashing cluster costs by >60% while maintaining full regulatory keyword searchability.
4. **Query-Time Reciprocal Rank Fusion (RRF):** Both BM25 and DiskANN execute with identical mandatory `tenant_id` + `acl_tokens` pre-filters, returning their top-100 candidates and fusing ranks cleanly without fragile score normalization:
   `RRF_score(d) = 1 / (60 + rank_BM25(d)) + 1 / (60 + rank_Vector(d))`

```text
[document.promoted] --> [Extraction Router]
                         |       |        \
             (Fast CPU)  |       | (OCR)   \ (Oversized / Migration)
                         v       v          v
                 [CPU Sandbox] [GPU OCR]  [Bulk Pool]
                         \       |         /
                          v      v        v
                 [Layout-Aware Chunker + Embedder]
                          |               |
               (Tokens +  |               | (int8 Quantized
                Metadata) v               v  Vectors)
               +----------+---------------+----------+
               | Hybrid Index (OpenSearch / Vespa)   |
               |  - BM25 Inverted Index (Hot + Cold) |
               |  - DiskANN Vector Graph (Hot NVMe)  |
               +------------------+------------------+
                                  | (Query: Pre-Filtered BM25 + Vector)
                                  v
                       [RRF Rank Fusion -> Top-K]
```

---

### Deep Dive 3: ACL-Enforced Search Without Leakage & Fast 10M-Doc Bulk Permission Changes

#### The Bottleneck & Failure Scenario
This is the single classic interview killer in enterprise search. Consider two scenarios:
1. **Zero-Leakage & Existence Oracle Prevention:** User Alice searches `"layoff plan"`. Even if you filter results *after* ranking (late-binding), what if the top 1,000 hits are all HR-confidential documents Alice cannot see? Late-binding post-filtering returns `0` results even though 5 authorized docs ranked at #1,050—or worse, leaks `total_hits: 1005` or facet counts (`HR: 1000`), revealing confidential files exist!
2. **The 10M-Document Re-ACL Storm:** If you fix late-binding by indexing flattened user IDs on every document (`allowed_users: [u1, u2, ..., u50000]`), then adding or removing 1 employee from `All-Employees`, or removing `Group: Contractors` from root folder `/Projects` (10M docs), triggers **10 million full document re-index writes**—overwhelming the search cluster for hours and leaving stale permissions exposed during the backlog.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Early-Binding Flattened User Lists in Index** | Fast single-hop queries; exact facets. | **Catastrophic write amplification** on group/folder changes (10M re-indexes); huge index bloat for 100K-user orgs. | Small consumer apps with static per-doc sharing. |
| **B. Pure Late-Binding Post-Filtering** | Zero index updates on ACL change; always strongly consistent. | **Empty-page problem** when top-K is unauthorized; breaks pagination and facet counts; leaks via timing/counts. | Tiny result sets where most docs are public. |
| **C. Hybrid: Early-Binding Indirect ACL Tokens (Folder/Group/ACL-Set IDs) + Late-Binding ReBAC Verification** | **O(1) instant bulk folder/group Re-ACL** (0 doc re-indexes!); accurate pre-filtered top-K & facets; zero stale leakage even during lag. | Requires bounded principal expansion (`<= 5K` tokens) and a fast ReBAC graph store (SpiceDB/Zanzibar). | **Chosen Approach** (Google Drive / SharePoint / Enterprise Search standard). |

#### Concrete Mechanics
1. **Indirection via `acl_tokens` (Never Index User IDs for Inherited Permissions):** Every indexed document stores only a tiny list (typically 1–5 entries) of **indirect ACL tokens**:
   - Its **ACL inheritance boundary** (`acl_set_id`, e.g., `folder:fld_root_9` for all 10M inherited docs, or a unique `acl_set_441` if a subfolder broke inheritance).
   - Direct explicit overrides (`user:alice`, `group:m_and_a`) and explicit `deny_tokens` (`deny:group:contractors`).
2. **Why Removing a Group from a 10M-Doc Folder is O(1):**
   - When an admin revokes `group:contractors` from `folder:fld_root_9`, we write **1 single tuple deletion** in **ReBAC Authz (SpiceDB)** and bump the tenant's `acl_epoch` in Redis.
   - **Zero documents in OpenSearch/Vespa are touched, re-parsed, or re-embedded!**
   - One millisecond later, when a contractor searches, the Search Proxy asks ReBAC Authz for the contractor's reachable `acl_tokens`: `folder:fld_root_9` is **no longer returned** in their principal token set. All 10M documents instantly vanish from their search results!
3. **Handling Deep Inheritance & High-Cardinality Users (Token Cap):** What if a super-user belongs to 50,000 nested folders (exceeding OpenSearch's ~4,096 boolean-clause efficiency ceiling)?
   - Normalize shared permission profiles into **Security Descriptor / ACL-Set IDs** (just like Windows NTFS / SharePoint): 100,000 folders sharing identical permissions map to **1** `acl_set_id`, collapsing 50,000 folder IDs to ~50 unique ACL-Set tokens.
   - For rare super-admins exceeding the token threshold, automatically switch to an **inverted exclusion filter** (search tenant-wide minus explicit `deny` tokens) verified by late-binding.
   - When a single document breaks inheritance (custom share), issue a lightweight **metadata-only partial update** (updating only the `acl_tokens` doc-value / sidecar field) without re-running text extraction or embeddings.
4. **Late-Binding Double-Check & Anti-Oracle Guardrails:** Even with `< 1s` ACL-Set sync, an enterprise CISO asks: *"What about the 200ms replication gap after we terminate an executive?"*
   - Before serializing the final top-20 results, the Search Proxy executes a single batched `< 10ms` `BatchCheck(user, top_20_doc_ids, min_zookie)` against the strongly consistent ReBAC primary. Any revoked document is stripped and backfilled from candidates `#21..#50`.
   - Total hit counts are reported strictly as bounded approximations (`"100+"`) computed *after* early-binding filtering, eliminating unauthorized existence oracles.

```text
[User Search: "merger"] --> [Search Proxy (Verifies JWT -> User U, Tenant T)]
                                    |
         1. Expand U's active       |  (O(1) after 10M-doc folder Re-ACL!)
            ACL-Set / Group Tokens  v
                           [ReBAC Authz + Redis] --> Returns:
                            (SpiceDB / Zanzibar)      tokens=[set_12, grp_9]
                                    |                 zookie=9928413
         2. Inject Mandatory Filter |
            (tenant=T AND           |
             acl_token IN tokens    |
             AND NOT deny_token)    v
                           [Hybrid Search Engine] --> Top-50 Pre-Filtered
                            (BM25 + DiskANN RRF)      Candidates
                                    |
         3. Late-Binding Verify     v
            BatchCheck(U, top_20, zookie) against ReBAC Primary (<10ms)
                                    |
                                    v
                       [Zero-Leakage Top-20 Hits +
                        ACL-Scoped Facets & Snippets]
```

---

### Deep Dive 4: Multi-Tenant Cryptographic Isolation (CMK Envelope Encryption & Crypto-Shredding)

#### The Bottleneck & Failure Scenario
JPMorgan Chase and European banks will fail a vendor security review on Day 1 if their documents share an encryption key with other tenants—or if the SaaS vendor can still decrypt their data after the bank revokes access in their own Hardware Security Module (HYOK / Hold Your Own Key). At the same time, calling an external customer KMS API on every single one of **100,000 read QPS** would breach AWS KMS/Azure Key Vault TPS quotas (typically 500–5,000 RPS per account) and add 40ms of latency to every page view.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Platform-Managed Single Key (SSE-S3)** | Zero KMS latency/cost; trivial ops. | Fails Fortune 500 compliance; no tenant revocation or crypto-shredding. | Consumer file sharing. |
| **B. Direct Customer KMS Call Per Read/Write** | Immediate revocation per request. | Hits KMS rate limits (`ThrottlingException`) instantly at 100K QPS; high latency & KMS bill. | Ultra-low-QPS cold archives (<50 RPS). |
| **C. Per-Version CMK Envelope Encryption + Short-TTL In-Memory DEK Cache + KMS Revocation Kill-Switch** | 99.9% KMS call reduction; sub-ms decryption; seconds-level revocation via pub/sub; enables crypto-shredding. | Must ensure plaintext DEKs never touch disk/swap/logs and handle KMS outages cleanly. | **Chosen Approach** (AWS/Microsoft/Google Enterprise standard). |

#### Concrete Mechanics
1. **Per-Version Envelope Encryption:** Every immutable document version is encrypted with a unique 256-bit AES-GCM **Data Encryption Key (DEK)**. The plaintext `DEK` is wrapped using the tenant's **Customer-Managed Key (CMK)** in AWS KMS / Azure Key Vault / external HYOK HSM. Only `wrapped_dek_b64` and `cmk_key_arn` are persisted in PostgreSQL/object metadata.
2. **Bounded In-Memory DEK Caching & Instant Kill-Switch:** Rendering and extraction nodes cache unwrapped DEKs strictly in **locked non-swappable RAM (`mlock`)** with a short TTL (e.g., **60 seconds**) and strict LRU eviction. A dedicated **KMS Health & Revocation Poller** pings each active tenant CMK every 15 seconds (and subscribes to CloudTrail/EventBridge `DisableKey`/`ScheduleKeyDeletion` events). If a tenant revokes their CMK, a `tenant.cmk.revoked` broadcast immediately flushes all in-memory DEKs across every worker node within **< 2 seconds** and blocks all views, downloads, and indexing (fail-closed).
3. **Silo vs. Pool Search Index Isolation:**
   - **Regulated Tier-1 Tenants (`Silo`):** Dedicated OpenSearch/Vespa index shards backed by EBS/NVMe volumes encrypted with the **tenant's own CMK**, ensuring even disk-level search tokens are cryptographically isolated and revocable.
   - **Standard Enterprise Tenants (`Pool`):** Shared index shards with `routing = tenant_id`, plus a **mandatory Query Rewrite Proxy** that strips any client-supplied tenant clauses and hard-injects `tenant_id = JWT.tenant_id` (verified by continuous synthetic cross-tenant canary probes).
4. **Crypto-Shredding for Offboarding / Deletion:** When a tenant offboards (with zero active Legal Holds), revoking/destroying their CMK—or deleting a document's `wrapped_dek` after WORM expiry—renders petabytes of encrypted blobs and cold snapshots mathematically unrecoverable without costly full-bucket rewrites.

---

### Deep Dive 5: Immutable Versioning, WORM Legal Hold, Watermarked Viewing & Tamper-Evident Audits

#### The Bottleneck & Failure Scenario
Two opposing legal forces collide in enterprise content vaults:
1. **Insider Deletion & Spoliation:** During an SEC investigation or litigation, a rogue employee or even a compromised tenant admin tries to delete incriminating emails/PDFs or silently edit version 1 of a signed contract. Under **SEC Rule 17a-4(f)**, the platform must mathematically prevent deletion or mutation—even by cloud infrastructure operators.
2. **Screenshot / Exfiltration Leakage & Audit Non-Repudiation:** Giving an external auditor or M&A banker a raw PDF download lets them leak it to the press with zero traceability. Meanwhile, regulators require cryptographic proof that the access audit log itself was never altered.

#### Trade-Off Matrix (Restricted Document Viewing)
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Pre-Signed S3 Download URL** | Zero compute cost; fast CDN delivery. | Raw binary leaves control instantly; no per-viewer forensic watermark; revoking access doesn't revoke local copies. | Public / `DOWNLOAD_ALLOWED` files. |
| **B. Pre-Render Static Watermarked PDFs Per User** | Simple caching. | Storage explosion (`N_docs × M_users`); stale watermarks without live timestamp/IP. | Never at enterprise scale. |
| **C. On-Demand Streaming Page Tiles + Dynamic Forensic Watermark + WORM Object Lock** | Zero raw binary exposure; instant per-session viewer/IP/timestamp watermark; sub-400ms first-page render via encrypted page cache. | Compute cost for page rasterization (mitigated by caching clean rendered tiles in memory/ephemeral encrypted SSD). | **Chosen Approach** (Virtual Data Rooms / Banking / DLP Viewer). |

#### Concrete Mechanics
1. **Copy-on-Write Immutability & S3 Object Lock (Compliance Mode):** Every upload writes a brand-new immutable object key (`s3://prod/{tenant}/{doc}/{ver_seq}`). When a **Legal Hold** or regulatory **Retention Policy** is placed, the Control Plane atomically increments `legal_hold_count` in Postgres AND invokes `PutObjectLegalHold(Status=ON)` / `PutObjectRetention(Mode=COMPLIANCE)` on the underlying S3 object. Even a compromised root AWS IAM principal cannot delete a Compliance-mode object before its retention date or while a hold is active.
2. **Streaming Dynamic Watermarked Viewer:**
   - For documents tagged `VIEW_ONLY` or `DLP = RESTRICTED`, the client viewer never receives the raw file.
   - The **Streaming Render Service** fetches the encrypted version, renders requested pages (1–3 first for `< 400ms` Time-to-First-Page) inside a sandboxed renderer into clean raster tiles (cached encrypted by `(version_id, page_no)`), and overlays a **dynamic forensic watermark** (`alice@acme.com | 203.0.113.42 | 2026-12-21T16:50Z | sess_91a`) plus subtle steganographic micro-dots before streaming WebP tiles over a short-lived (`5 min`) viewer token.
3. **Hash-Chained WORM Audit Trail:** Every upload, search query (including the exact returned `doc_ids`), tile view, download, ACL edit, and Legal Hold mutation publishes to `Kafka: audit.events`. An **Audit Sealing Service** batches events per tenant into 1-minute blocks, builds a **Merkle Hash Chain** (`block_hash_n = SHA256(block_hash_{n-1} || merkle_root_n)`), signs each block header with a FIPS 140-3 HSM key, writes the immutable Parquet block to a WORM S3 bucket, and streams real-time JSON events to customer SIEMs (Splunk, Microsoft Sentinel, Datadog).

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Customer HYOK / KMS Outage (External HSM Down)** | Reads/writes fail for that tenant; thread pools block waiting on external KMS, starving other tenants! | **Per-Tenant Circuit Breaker + Bulkhead:** Isolate KMS calls in per-tenant bounded worker pools with 1.5s timeouts. Fail closed cleanly (`503 KMS_UNAVAILABLE`) for the affected tenant without impacting any other tenant; short-TTL DEK cache absorbs brief (<60s) blips unless key was explicitly revoked. |
| **Malware / CDR Scanner Crash or Zero-Day Poison Pill** | Corrupted 10 GB archive crashes workers repeatedly, blocking Kafka partitions for all tenants. | Ephemeral Firecracker VMs contain every crash to 1 VM. After 2 bounded retries, poison-pill files move to a **Security DLQ** (`scan_state = SCAN_FAILED`, never promoted—strict fail-closed!) and trigger a Security Ops ticket. |
| **ReBAC Authz Store Partition / Cache Stale** | Unauthorized search leakage or 100% search outage. | **Fail-closed on Authz errors** (never skip ACL checks). Multi-AZ replicated SpiceDB/Zanzibar cluster with local read replicas; if Redis token cache is unreachable, fall back directly to SpiceDB read replicas with degraded search rate limits. |
| **Vector Tier Degradation (NVMe Node Failure)** | Hybrid search latency spikes past 250ms or fails completely. | **Graceful Degradation:** Circuit breaker detects vector shard p99 > 150ms and automatically falls back to **BM25-only ACL-filtered search**, returning exact keyword matches with `"search_mode": "KEYWORD_FALLBACK"` while DiskANN replicas rebuild. |
| **Search Index Lag During Bulk Tenant Migration** | Newly uploaded documents aren't searchable for hours. | Strict **Priority Kafka Bulkheads** separate interactive user uploads (`extract.fast.cpu`) from overnight migrations (`extract.bulk.slow`), with per-tenant indexing rate limits and OpenSearch merge throttling. |

### Resiliency Patterns & Safety Guardrails
- **Fail-Closed Security Posture:** Every security gate—AV/CDR scan, DLP check, Tenant CMK unwrap, and ReBAC authorization—defaults strictly to **DENY** on timeout or ambiguity. Availability degrades gracefully; confidentiality never degrades.
- **Per-Tenant Fair-Scheduling & Token Buckets:** Enforce independent per-tenant quotas on upload bandwidth (MB/s), OCR pages/min, search QPS, and bulk re-indexing so a noisy neighbor never impacts global p99 SLOs.
- **Automated Cross-Tenant Isolation Canaries:** Continuously run synthetic "honey-token" probe queries every 60 seconds across tenants (attempting to search Tenant A's known canary UUID using Tenant B's JWT). Any non-zero match triggers an immediate **P0 automated search circuit-breaker** and incident page.

### Observability & Security Telemetry
- **Golden SLIs / P0 Alerts:**
  - *Security (P0 Page):* Cross-tenant canary hit count (`must == 0`), unpromoted Quarantine object leaked to Prod (`0`), late-binding authz rejection rate spike (signals ACL sync lag!), and audit Merkle chain verification mismatch (`0`).
  - *Pipeline Health:* Scan-to-Promote lag (`p95 < 5s`), Fast-Lane Extraction-to-Index lag (`p95 < 30s`), GPU OCR queue depth, KMS unwrap error rate per tenant, and Hybrid Search p99 latency (`< 250ms`).
- **End-to-End Distributed Tracing:** Propagate `ingestion_trace_id` from `uploads:initiate` -> Quarantine S3 event -> Firecracker Scan -> KMS Promotion -> Extraction/OCR -> Search Commit so engineers can pinpoint exactly why any single document hasn't appeared in search in seconds.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: An employee is abruptly terminated, but their browser still holds a valid OIDC JWT for another 15 minutes. How do you revoke document viewing and search access instantaneously?**
> Never rely solely on stateless JWT expiry for enterprise revocation. When HR/IdP (Okta/Entra ID) fires a SCIM `user.deactivated` webhook, we publish a `principal.revoked` event to Redis pub/sub and delete the user's ReBAC tuples. Every search request's late-binding `BatchCheck` and every watermarked viewer tile request validates against this real-time revocation set (`< 1s` global propagation), cutting off page-2 rendering and new searches immediately.

**Q2: A zero-day malware signature is published 3 days AFTER a malicious PDF already passed scanning and was promoted to Production. How do you contain it?**
> Trigger an **Asynchronous Retroactive Threat Hunt** job scoped to recently promoted objects matching the vulnerable MIME type or YARA heuristic. Read objects into isolated Firecracker scanners; for any newly detected match, atomically flip `documents.status = QUARANTINED_RETROACTIVE` (instantly blocking all views/downloads and hiding the doc from search via a lightweight metadata filter), revoke active viewer sessions, and query the WORM Audit Trail to deliver a blast-radius report listing every user who viewed or downloaded the file during the 3-day window.

**Q3: How do you resolve a legal conflict where GDPR "Right to be Forgotten" demands deleting a document, but an active SEC 17a-4 Legal Hold forbids deleting it?**
> Under GDPR Article 17(3)(b)/(e), statutory retention and active litigation holds legally supersede erasure requests. Our Compliance Policy Engine evaluates deterministic precedence: it marks the document `ERASURE_PENDING_HOLD`, removes it from active user search indexes/caches if permitted by legal counsel, preserves the WORM-locked blob untouched, and registers an automated trigger that executes verified purge + DEK crypto-shredding—and issues a signed Erasure Certificate—the moment the last Legal Hold and retention window expire.

**Q4: A single Fortune 100 tenant migrates 5 million PDFs overnight from legacy SharePoint. How do you prevent them from starving real-time uploads and searches for other tenants?**
> Route migrations through a dedicated **Bulk Migration Ingestion Lane** (`extract.bulk.slow` Kafka topic and isolated worker autoscaling group) completely bulkheaded from interactive uploads. Enforce per-tenant token buckets on OCR GPUs and OpenSearch bulk-indexing throughput (`index.requests.per_sec`), deferring dense vector embedding on archival migrated docs (>12 months old) to the off-peak batch tier so live search latency stays `< 250ms`.

**Q5: How do you prevent autocomplete, spell-check, or "Did you mean?" suggestions from leaking confidential terms across tenants or unauthorized folders?**
> Never build shared global autocomplete or spell-check dictionaries from raw document text across tenants or ACL boundaries (a notorious covert leakage channel). Scope query-completion suggestions strictly to static public language dictionaries, user-owned recent query history, or pre-filtered titles/facets queried live through the exact same early-binding `tenant_id` + `acl_tokens` Search Proxy gate.

**Q6: How do you support strict Data Residency (EU files must never leave Frankfurt; US files stay in Virginia) while letting a global M&A executive search across both regions?**
> Deploy self-contained **Regional Data Cells** (`eu-central-1`, `us-east-1`), pinning each workspace's Quarantine/Prod S3 buckets, PostgreSQL shards, KMS keys, Firecracker scanners, and OpenSearch/Vespa clusters strictly inside its home region. For cross-region authorized users, a stateless **Federated Search Coordinator** fans out the ACL-filtered query in parallel to each permitted regional cell, merges only the ephemeral top-K results in memory via RRF without persisting any cross-region index copies, and returns signed regional viewer session URLs.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Core Architecture** | Strict isolation of **Untrusted Quarantine Ingestion** vs. **Trusted Production WORM & Hybrid Search Plane**, fronted by a **Fail-Closed Authz/Query Rewrite Proxy**. |
| **Zero-Trust Ingestion** | Direct pre-signed multipart upload -> **Quarantine S3** -> Ephemeral **Firecracker MicroVM** (AV + YARA + **CDR** + **DLP/PII**) -> Atomic **CMK Promotion** to Prod Bucket. |
| **Encryption & Isolation** | Per-version AES-256-GCM **DEK wrapped by Tenant CMK (BYOK/HYOK)**; `mlock` 60s RAM cache + `< 2s` revocation kill-switch; **Silo** shards for regulated whales, **Pool** shards for SMBs. |
| **Storage & Sharding** | **PostgreSQL sharded by `tenant_id`** (metadata, immutable versions, holds, outbox); **S3 Object Lock (Compliance WORM)**; **SpiceDB/Zanzibar** ReBAC graph; **WORM Merkle-Chained Audit Log**. |
| **Extraction & Search** | Priority-tiered Kafka (**Fast CPU** vs. **GPU OCR** vs. **Bulk Slow**) -> layout-aware chunking -> **BM25 + int8/PQ DiskANN Vectors** on NVMe + **RRF Fusion** + Hot/Cold snapshot tiering. |
| **ACL-Safe Search & Bulk Re-ACL** | **Hybrid Early + Late Binding:** index indirect `acl_set_id`/folder tokens (making 10M-doc folder Re-ACL **O(1)** with 0 re-indexing!) + `< 10ms` late-binding ReBAC `BatchCheck` with `zookie`. |
| **Compliance & Viewing** | Copy-on-write immutable versions + S3 Object Lock Legal Holds; **on-demand streaming page tiles** with **dynamic forensic watermarks** (zero raw binary exposure for `VIEW_ONLY`). |
| **Failure Safety** | **Fail-closed** on AV/CDR, KMS, and Authz errors; graceful fallback to BM25-only if Vector tier degrades; per-tenant bulkheads + automated cross-tenant leakage canary probes. |
