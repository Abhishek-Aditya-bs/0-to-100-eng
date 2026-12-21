# Design a Fine-Grained Role-Based Access Control (RBAC) & Permission Evaluation System

> **Target Context:** Identity & Access Security (Intuit, Meta, Salesforce, Databricks, Google)

---

## 1. Problem Overview & Core Architectural Tension

A Fine-Grained Role-Based Access Control (RBAC) & Permission Evaluation System is the centralized authorization brain sitting behind every API request in a modern multi-tenant platform—answering *"Can Subject S perform Action A on Resource R right now, under Context C?"* across billions of documents, tables, records, workspaces, and nested user groups (such as Google Drive/IAM Zanzibar, Databricks Unity Catalog, Salesforce Sharing, Intuit QuickBooks multi-company access, and Meta's enterprise/social policy graphs). Unlike coarse gateway checks that inspect a static `role=ADMIN` JWT claim, fine-grained authorization must traverse arbitrary resource hierarchies (`Org -> Workspace -> Folder -> Doc`), expand deeply nested corporate groups, enforce contextual attribute rules (MFA, IP allowlists, geo-fencing), and honor explicit `DENY` overrides in single-digit milliseconds.

Three core architectural tensions make this system uniquely difficult at scale:

1. **Sub-5ms p99 Latency at 10M+ RPS vs. Arbitrary-Depth Graph Traversal:** Authorization sits synchronously on the critical path of *every* product request. Evaluating whether Alice can edit a doc may require walking 10 levels of nested folders and 8 levels of corporate groups—yet the entire check must finish in `< 5ms` p99 without melting the backing database.
2. **Aggressive Caching vs. Zero-Staleness Revocation ("The New Enemy Problem"):** Surviving 10M+ `Check()` RPS requires 99%+ cache hit rates and geo-distributed read replicas. However, if an admin revokes an ex-employee's access to a folder and immediately uploads confidential data, a stale cache or lagging replica that serves old `ALLOW` decisions creates a catastrophic security breach.
3. **Point-Check Speed (`Check`) vs. Reverse-Index Listing (`ListObjects`):** Answering a point query (*"Can Alice view Doc 99?"*) is a bounded targeted graph walk. Answering *"List all documents Alice can view"* or filtering 50M search results by permission is an inverted graph problem that either explodes storage (eager materialization) or times out (full-table scans) if designed naively.

---

## 2. Requirements & Scope

### Functional Requirements
1. **Unified Authorization Model (RBAC + ABAC + ReBAC):** Support role-to-permission bindings (RBAC), relationship-based resource hierarchies and nested groups (`Org -> Folder -> Doc`, `Group -> Group -> User`) (ReBAC), and dynamic contextual conditions like IP CIDR, MFA freshness, or time-of-day (ABAC).
2. **Low-Latency Point Evaluation (`Check` & `BulkCheck`):** Evaluate single or batched permission checks with deterministic `ALLOW` / `DENY` outcomes and optional redacted debug traces.
3. **Causally Consistent Revocation (`Zookie`):** Guarantee that once a permission is revoked or a resource is updated, subsequent `Check()` calls never evaluate against snapshots older than the causal write token.
4. **Reverse-Index Enumeration (`ListObjects` & `Expand`):** Paginate all objects of a given type accessible to a subject (supporting UI sidebars and search authorization), and expand who holds access to a given object (supporting "Share" dialogs and access reviews).
5. **Explicit Deny Precedence & Safe Policy Rollout:** Support organization-wide guardrails and explicit `DENY` rules (e.g., legal hold, suspended contractor, PII column blocks) that unconditionally override any inherited `ALLOW`, plus versioned namespace schema evolution.
6. **Tamper-Evident Audit Logging:** Record every permission mutation, schema change, and security-sensitive access decision into an immutable compliance log (SOC2, HIPAA, FedRAMP, GDPR).

### Non-Functional Requirements (SLOs)
| Dimension | Target / Constraint |
| :--- | :--- |
| **Throughput** | **10M+ `Check()` RPS** globally (15M peak); **50K–150K `WriteTuples()` TPS**; **100B+ active relation tuples** across 500K enterprise tenants. |
| **Latency** | `Check()`: **`< 1.5ms` p50 / `< 5ms` p99**; `WriteTuples()`: `< 50ms` p99; `ListObjects()` (first page): `< 30ms` p99. |
| **Availability** | **99.999%** for `Check()` read plane (if AuthZ is down, every downstream product goes dark); **99.99%** for `WriteTuples()` control plane. |
| **Consistency Model** | **External consistency (linearizable)** for tuple writes via globally monotonic timestamps; **bounded-staleness causal consistency** for reads via `Zookie` tokens (`eval_ts >= zookie_ts`). |
| **Security & Safety** | **Fail-closed by default** (`DENY` on timeout, cycle, or ambiguity); strict `tenant_id` isolation (zero cross-tenant graph traversal); zero existence-oracle leakage. |
| **Audit Durability** | Zero loss on policy mutations & `DENY` logs (`RPO = 0`); **7-year WORM** tamper-evident retention. |

### Out of Scope
- **Authentication (AuthN):** Password/SSO/OIDC login flows and token issuance. Upstream API gateways verify JWTs and pass authenticated `subject_id` plus verified session claims (e.g., `mfa_verified=true`).
- **HRIS / Identity Directory Sync Connectors:** SCIM/Okta/Workday sync workers are external clients calling our `WriteTuples` API.
- **Role Management Admin Console UI:** We expose the control-plane APIs (`WriteTuples`, `Expand`, `WriteSchema`) that the admin UI consumes.

---

## 3. Back-of-the-Envelope Estimations

Assume a hyperscale multi-tenant platform (Google Workspace / Databricks / Salesforce scale): **500K enterprise tenants**, **1B principals** (users, service accounts, groups), and **50B protected objects**.

| Metric | Calculation | Estimate |
| :--- | :--- | :--- |
| **Active Relation Tuples** | 50B objects × avg 2 tuples (owner/parent/shares) | **~100B tuples** |
| **Primary Tuple Storage** | 100B × 120 B (compressed + indexes) × 3x + MVCC | **~12 TB raw / ~50 TB total** |
| **Check() Read QPS** | Global traffic across 10 regions (avg / peak) | **10M avg / 15M peak RPS** |
| **Per-Region Check QPS** | 15M peak / 10 global regions | **~1.5M peak RPS / region** |
| **WriteTuples() TPS** | Routine shares + Okta/SCIM bulk group sync bursts | **50K avg / 150K peak TPS** |
| **Read : Write Ratio** | 10M checks/sec : 50K writes/sec | **~200 : 1** |
| **Network Bandwidth (Check)** | 15M RPS × 400 B (gRPC req + resp) | **~6 GB/s (~48 Gbps global)** |
| **Hot Subproblem Cache RAM** | 500M hot eval keys/region × 128 B | **~64 GB RAM / region** |
| **Leopard Group Index RAM** | 100M groups × avg 200 members (Roaring Bitmaps) | **~40 GB RAM / region** |
| **Audit Log Volume** | 200K/s lossless (writes+denies+sampled allows) × 500 B | **~100 MB/s (~8.6 TB/day raw)** |

### Architectural Implications
- **Database Reads Cannot Survive 10M RPS:** Even a fast distributed SQL cluster struggles past ~500K point reads/sec per region without astronomical cost, and multi-hop graph walks multiply QPS by 5–10x. Because the hot subproblem cache (**64 GB**) and transitive group index (**40 GB**) fit comfortably in RAM across a modest fleet per region, we MUST keep **99%+ of `Check()` traffic entirely in memory** via consistent-hash subproblem caching and precomputed group closures (Leopard).
- **100B Tuples Demand Globally Timestamped Sharded MVCC:** At 50 TB with MVCC history and 150K peak write TPS, a single-primary RDBMS will collapse. We need a horizontally sharded, Raft-replicated MVCC store (Spanner / CockroachDB) partitioned by `(tenant_id, object_type, object_id)` that stamps every commit with a globally monotonic timestamp (`commit_ts`) to power lock-free snapshot reads and `Zookie` tokens.
- **Audit Logging Must Be Asynchronous and Tiered:** Writing 10M audit rows/sec synchronously would add `> 10ms` latency and cost more than the entire authorization engine. We emit audit events asynchronously through a non-blocking ring buffer to Kafka, preserving **100% lossless durability** for policy writes, schema updates, and `DENY` decisions while supporting configurable aggregation/sampling for repetitive low-risk `ALLOW`s.

---

## 4. Core Entities & Data Model

The breakthrough insight popularized by **Google Zanzibar** is that RBAC (roles -> permissions), ReBAC (resource hierarchies & nested groups), and ABAC (contextual caveats) do not need three conflicting engines. All three unify cleanly onto **Relation Tuples** + a **Declarative Namespace Schema** + **Compiled Caveat Expressions (CEL)**.

### Unified Data Model: Relation Tuples + Namespace DSL
Every access relationship is stored as an immutable-versioned **Relation Tuple**:

```text
Tuple Format:
  (tenant_id, object_type:object_id, relation, subject, caveat)

Examples:
  1. Direct RBAC role binding (Org-level):
     (t_acme, org:acme, admin, user:alice, -)
  2. Hierarchy link (Folder -> Doc):
     (t_acme, doc:q4_plan, parent, folder:finance, -)
  3. Nested Group membership (Userset subject):
     (t_acme, group:eng, member, group:backend#member, -)
  4. Conditional ABAC binding (CEL caveat on tuple):
     (t_acme, doc:q4_plan, viewer, user:bob,
      caveat="corp_vpn_and_mfa", ctx={"cidr":"10.0.0.0/8"})
  5. Explicit Deny guardrail:
     (t_acme, org:acme, blocked, user:charlie, -)
```

Permissions are defined declaratively per `object_type` in a versioned **Namespace Schema** using **Userset Rewrite Rules** (`|` union, `&` intersection, `-` exclusion / explicit deny, `->` tuple-to-userset traversal):

```text
namespace org {
  relation admin:   user | group#member
  relation blocked: user | group#member
}

namespace folder {
  relation parent_org: org
  relation parent:     folder
  relation editor:     user | group#member | parent->editor
  relation viewer:     user | group#member | editor | parent->viewer
  relation blocked:    user | parent_org->blocked | parent->blocked
}

namespace doc {
  relation parent:  folder
  relation owner:   user
  relation editor:  user | group#member | owner | parent->editor
  relation viewer:  user | group#member | editor | parent->viewer
  relation blocked: user | parent->blocked

  // Explicit Deny ALWAYS overrides any direct or inherited ALLOW:
  permission view = (viewer | editor) - blocked
  permission edit = editor - blocked
}
```

### Storage Engine Selection & Justification
| Workload | Engine | Why |
| :--- | :--- | :--- |
| **Relation Tuples & MVCC History** | **Google Spanner / CockroachDB** | Globally monotonic HLC/TrueTime `commit_ts` enables lock-free historical snapshot reads (`AS OF SYSTEM TIME`) and `Zookie` causality; range-sharded cleanly by `(tenant_id, object_type, object_id)`. |
| **Namespace Schemas & Policies** | **Same Spanner/CockroachDB + Local Memory Cache** | Tiny dataset (<100 MB), strongly versioned (`schema_version`), compiled into an in-memory DAG + CEL bytecode AST on load. |
| **Transitive Group Index (Leopard)** | **In-Memory Skiplist / Roaring Bitmap Cluster** | Stores precomputed `Member-to-Group (M2G)` and `Group-to-Group (G2G)` closures; collapses 10-hop nested group checks into a `< 0.1ms` sorted integer-set intersection. |
| **Reverse Index (`ListObjects`)** | **Sharded Secondary Index + Search ACL Pushdown** | Partitioned by `(tenant_id, subject_type, subject_id)` to walk `Subject -> Objects` without touching unrelated shards. |
| **Compliance Audit Logs** | **Kafka + Flink + S3 Iceberg/Parquet (WORM)** | Decoupled from `< 5ms` read path; immutable 7-year compliance archive with cryptographic hash chaining. |

### Concrete Schema Outline (Spanner / CockroachDB SQL)

```sql
-- 1. Core Relation Tuples (MVCC append/tombstone with commit_ts)
-- Primary Key colocates all tuples for an object on one range/shard
CREATE TABLE relation_tuples (
  tenant_id        UUID         NOT NULL,
  object_type      VARCHAR(64)  NOT NULL,
  object_id        VARCHAR(128) NOT NULL,
  relation         VARCHAR(64)  NOT NULL,
  subject_type     VARCHAR(64)  NOT NULL,
  subject_id       VARCHAR(128) NOT NULL,
  subject_rel      VARCHAR(64)  NOT NULL DEFAULT '', -- '' or 'member'
  caveat_name      VARCHAR(64)  DEFAULT NULL,        -- Optional ABAC CEL rule
  caveat_ctx       JSONB        DEFAULT NULL,        -- Bound params (CIDR, etc)
  commit_ts        BIGINT       NOT NULL,            -- Monotonic HLC/TrueTime ns
  deleted_ts       BIGINT       NOT NULL DEFAULT 0,  -- 0 = active; >0 = tombstone
  PRIMARY KEY (
    tenant_id, object_type, object_id, relation,
    subject_type, subject_id, subject_rel, commit_ts
  )
);

-- 2. Reverse Index for ListObjects & Group Membership Lookups
-- Partitioned by subject to find all objects/groups a user points to
CREATE INDEX idx_tuples_by_subject ON relation_tuples (
  tenant_id, subject_type, subject_id, subject_rel,
  object_type, relation, object_id
) WHERE deleted_ts = 0;

-- 3. Monotonic Changelog Table (Drives Watch API, Cache Inval & Leopard)
CREATE TABLE tuple_changelog (
  shard_id         INT          NOT NULL,
  commit_ts        BIGINT       NOT NULL,
  tx_seq           INT          NOT NULL,
  tenant_id        UUID         NOT NULL,
  op               CHAR(1)      NOT NULL,  -- 'W' (Write) | 'D' (Delete)
  object_type      VARCHAR(64)  NOT NULL,
  object_id        VARCHAR(128) NOT NULL,
  relation         VARCHAR(64)  NOT NULL,
  subject_key      VARCHAR(256) NOT NULL,
  PRIMARY KEY (shard_id, commit_ts, tx_seq)
);

-- 4. Versioned Namespace Schemas (Compiled DSL + CEL Caveat Definitions)
CREATE TABLE namespace_configs (
  tenant_id        UUID         NOT NULL,
  namespace_name   VARCHAR(64)  NOT NULL,
  schema_version   BIGINT       NOT NULL,
  status           VARCHAR(16)  NOT NULL,  -- SHADOW | ACTIVE | RETIRED
  config_proto     BYTEA        NOT NULL,  -- Compiled Userset AST + CEL rules
  activated_ts     BIGINT       NOT NULL,
  PRIMARY KEY (tenant_id, namespace_name, schema_version)
);
```

> **Why tombstones (`deleted_ts`) instead of hard deletes:** Historical MVCC reads (`AS OF snapshot_ts`) require older snapshots to remain consistent for a short garbage-collection window (e.g., 1–24 hours) so in-flight checks and Watch-API consumers never read torn state. A background compaction job purges tombstones older than the GC watermark.

---

## 5. API & System Interface Contract

Internal product services communicate via **mTLS gRPC** (protobuf over HTTP/2) to avoid JSON parsing overhead at 10M+ RPS. All calls carry a verified `tenant_id` extracted from workload identity + request context.

### 1. Point Permission Check (`Check` & `BulkCheck`)
```http
POST /v1/authz/check   (gRPC: AuthzService.Check)
```
**Request:**
```json
{
  "tenant_id": "t_acme",
  "object": "doc:q4_plan",
  "permission": "edit",
  "subject": "user:bob",
  "context": {
    "client_ip": "10.24.18.5",
    "mfa_verified": true,
    "request_time_epoch": 1797871832
  },
  "consistency": {
    "at_least_as_fresh": "zk_v1_1797871830441_9a8f2c"
  }
}
```
**Response (`< 5ms` p99):**
```json
{
  "allowed": false,
  "decision_code": "EXPLICIT_DENY",
  "checked_at_zookie": "zk_v1_1797871832110_4e1b7a",
  "missing_caveat_fields": []
}
```
*(Consistency modes: `minimize_latency` allows bounded staleness up to ~5s for non-sensitive UI hints; `at_least_as_fresh: <zookie>` enforces `eval_ts >= zookie.ts`; `fully_consistent` forces a fresh quorum timestamp for admin mutations.)*

### 2. Atomic Tuple Mutation (`WriteTuples`)
```http
POST /v1/authz/tuples:write   (gRPC: AuthzService.WriteTuples)
Idempotency-Key: w_acme_revoke_bob_8812
```
**Request:**
```json
{
  "tenant_id": "t_acme",
  "preconditions": [
    { "op": "MUST_MATCH", "tuple": "doc:q4_plan#owner@user:alice" }
  ],
  "updates": [
    { "op": "DELETE", "tuple": "doc:q4_plan#viewer@user:bob" },
    { "op": "TOUCH",  "tuple": "org:acme#blocked@user:bob" }
  ]
}
```
**Response (`200 OK`):**
```json
{
  "written_at_zookie": "zk_v1_1797871832995_7c3d1e"
}
```
*Product services store `written_at_zookie` on their domain record (e.g., `documents.acl_zookie`) to pass back on future reads—closing the New Enemy window.*

### 3. Reverse-Index Listing (`ListObjects`)
```http
POST /v1/authz/objects:list   (gRPC: AuthzService.ListObjects)
```
**Request:**
```json
{
  "tenant_id": "t_acme",
  "subject": "user:alice",
  "permission": "view",
  "object_type": "doc",
  "consistency": { "at_least_as_fresh": "zk_v1_1797871830441_9a8f2c" },
  "page_size": 100,
  "page_cursor": ""
}
```
**Response (`< 30ms` p99):**
```json
{
  "object_ids": ["doc:q4_plan", "doc:roadmap_2027"],
  "next_cursor": "cur_eyJvYmoiOiJkb2M6cm9hZG1hcCJ9",
  "checked_at_zookie": "zk_v1_1797871832110_4e1b7a"
}
```

### 4. Userset Expansion (`Expand`) & Real-Time Changelog (`Watch`)
- **`Expand(tenant_id, object, relation, zookie)`:** Returns a pruned userset tree (`UNION / INTERSECTION / EXCLUSION` leaves) showing exactly which users, groups, and parent folders grant or deny access (used for "Share Settings" and quarterly SOX access reviews).
- **`Watch(tenant_id, start_zookie)`:** Server-streaming gRPC endpoint emitting ordered tuple mutations (`op, tuple, commit_ts`) so caches, Leopard indexers, and search engines stay synchronized in `< 200ms`.

---

## 6. High-Level Design (HLD) — Working Baseline

To achieve **10M+ RPS at `< 5ms` p99** while enforcing causal consistency, the architecture decouples the **In-Memory Check Evaluation Plane** from the **MVCC Tuple Control Plane**, bridged by **Consistent Hashing**, **Leopard Group Indexes**, and the **Watch API**.

```text
               +-------------------------------------------+
               | Product Services (Docs, SQL, Search, API) |
               +-----+-------------------------------+-----+
                     | Check / BulkCheck / List      | WriteTuples
                     v                               v
        +------------+-------------+       +---------+--------------+
        | AuthZ L7 Routing Proxy   |       | AuthZ Write Controller |
        | (Consistent Hash by      |       | (Idempotency, Schema   |
        |  tenant + obj + rel)     |       |  Validate, CAS, Zookie)|
        +------------+-------------+       +---------+--------------+
                     |                               |
                     v                               | Atomic MVCC Tx
     +---------------+-----------------+             | (Tuples + Log)
     | Check Evaluation Engine Fleet   |             v
     | +-----------------------------+ |   +---------+--------------+
     | | Request Coalescer (1-flight)| |   | Spanner / CockroachDB  |
     | | L1 Subproblem Cache (RAM)   | |<--| (MVCC Tuples + Reverse |
     | | Userset DAG + CEL Evaluator | |   |  Index + Changelog)    |
     | +--------------+--------------+ |   +----+--------------+----+
     +----------------|----------------+        |              |
                      |                         |              |
        +-------------+------------+            | CDC / Poll   |
        | G2G/M2G Intersect        | Reverse    v              |
        v                          v       +----+------------+ |
+-------+------------+   +---------+-----+ | Watch API Svr   | |
| Leopard Group      |   | ListObjects   | | (Ordered Stream)| |
| Index Fleet (RAM)  |   | Query Planner | +--+-----+-----+--+ |
| (Roaring Bitmaps)  |   +---------------+    |     |     |    |
+--------------------+     ^                  |     |     |    |
        ^                  |  Push Inval /    |     |     |    |
        +------------------+  Delta Updates --+     |     |    |
                           +------------------------+     |    |
                                                          v    v
                                                +---------+----+----+
                                                | Async Kafka Bus   |
                                                | (Audit & Search   |
                                                |  ACL Token Sync)  |
                                                +---------+---------+
                                                          |
                                                          v
                                                +---------+---------+
                                                | S3 WORM Audit +   |
                                                | Search ACL Index  |
                                                +-------------------+
```

### Write Path Walkthrough (Permission Grant / Revoke)
1. A product service (e.g., Docs Service removing Bob from `doc:q4_plan`) calls `WriteTuples` with an `Idempotency-Key` and optional preconditions.
2. The **AuthZ Write Controller** validates the mutation against the tenant's active compiled `namespace_configs` (rejecting undefined relations or cross-tenant references) and enforces per-tenant write rate limits.
3. In a single ACID transaction on **Spanner / CockroachDB**, it inserts/tombstones rows in `relation_tuples` and appends matching entries to `tuple_changelog`, obtaining a globally monotonic `commit_ts`.
4. The Write Controller signs `commit_ts` into an opaque `Zookie` token and returns it to the caller (`< 50ms` p99).
5. Asynchronously (`< 200ms`), the **Watch API Server** tails `tuple_changelog`, pushing cache invalidations to the exact consistent-hashed Check Engine nodes, applying incremental bitmap updates to the **Leopard Group Index**, syncing ACL tokens to Search, and shipping an immutable mutation event to the **Audit Pipeline**.

### Read Path Walkthrough (`Check()` Evaluation)
1. A product service fetches `doc:q4_plan`'s stored `acl_zookie` (from its own metadata row) and calls `Check(user:bob, edit, doc:q4_plan, ctx, zookie)`.
2. The **AuthZ L7 Routing Proxy** hashes `(tenant_id, doc:q4_plan, edit)` onto a deterministic **Check Evaluation Engine** node so concurrent requests for the same object hit the same hot L1 RAM cache.
3. The Engine validates `zookie` and checks its **L1 Subproblem Cache**: if a cached result exists with `cached_ts >= zookie.snapshot_ts` (and no dynamic ABAC caveats depend on uncached runtime `ctx`), it returns in **`< 0.5ms`**.
4. On cache miss, the **Request Coalescer** deduplicates identical in-flight checks. The **Userset DAG Evaluator** decomposes `edit = editor - blocked` into parallel subproblems (checking `blocked` and `editor` concurrently), delegating nested group membership checks to **Leopard** (`< 0.1ms` bitmap intersection) and parent folder lookups to recursive consistent-hashed sibling Check nodes.
5. Any ABAC caveat attached to a matching leaf tuple is evaluated via the embedded **CEL engine** against `ctx` (`client_ip`, `mfa_verified`).
6. The result (positive or negative) is stamped with `eval_ts`, stored in the L1 cache, emitted asynchronously to the non-blocking audit ring buffer, and returned in **`< 5ms` p99**.

---

## 7. Deep Dives & Architectural Trade-Offs

The baseline diagram looks clean on paper—until real enterprise graphs, clock skew, hot celebrity documents, 50M-object search queries, and noisy tenants hit production. Let's dissect the five hardest bottlenecks.

---

### Deep Dive 1: Unified RBAC + ABAC + ReBAC & Explicit Deny Precedence

#### The Bottleneck & Failure Scenario
Pure RBAC collapses in multi-tenant SaaS into **role explosion** (creating `doc_9812_editor`, `folder_44_viewer` roles for every resource). Pure ReBAC handles resource hierarchies gracefully, yet cannot enforce runtime context like *"Only allow PII table export from corporate VPN with MFA < 4h old."* Worse, naive recursive `OR` evaluators short-circuit as soon as they find one valid `ALLOW` path (`user -> group:eng -> folder:finance -> doc`), completely missing an org-level **Explicit Deny** (`org:acme#blocked@user:contractor`) or a Databricks column-level deny policy—turning a tiny optimization into a severe privilege escalation bug.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Pure RBAC (Static Roles in JWT)** | Zero network latency; simple. | Role explosion on per-object ACLs; no resource inheritance; stale until JWT expires. | Tiny single-tenant apps. |
| **B. Pure Policy Engine (OPA / Rego)** | Arbitrary expressive ABAC logic. | Terrible at traversing 100B-edge graphs; forces app to preload full relationship graph into every request. | CI/CD, K8s admission control, stateless APIs. |
| **C. Pure ReBAC (Vanilla Zanzibar)** | Fast graph traversal (`Org -> Folder -> Doc`). | Cannot evaluate runtime attributes (`IP`, `time`, `MFA`) without dirty workarounds. | Pure document-sharing graphs. |
| **D. Unified ReBAC + Compiled CEL Caveats + Set-Difference Explicit Deny** | One engine for RBAC, hierarchies, nested groups, and contextual ABAC; deterministic deny precedence. | Slightly more complex subproblem caching when caveats depend on runtime `ctx`. | **Chosen Approach** (Databricks, Google IAM, Salesforce scale). |

#### Concrete Mechanics
1. **Explicit Deny via Set Exclusion (`ALLOW - DENY`):** Every permission is compiled into an AST where exclusion (`-`) sits at the root. Unlike `UNION` (`|`), which may short-circuit on the first `ALLOW`, **`EXCLUSION` (`A - B`) MUST evaluate `B` (the `DENY` branch) to completion** (or short-circuit immediately to `EXPLICIT_DENY` the instant `B` returns true!).
2. **Fail-Closed Evaluation Rule:** If the `DENY` branch times out or encounters a missing ABAC context field (e.g., `client_ip` omitted on a deny-by-geo rule), the evaluator **never assumes false**—it fails closed with `DENY`.
3. **Zero-Trust Sandboxed ABAC (CEL):** Caveats are written in **Google CEL** (Common Expression Language)—non-Turing-complete, no loops, no I/O, guaranteed O(N) termination in `< 50µs`. When caching a caveat-guarded subproblem, the cache stores the **conditional result** `(matched_tuple, caveat_ref, bound_ctx)` instead of a bare boolean, allowing subsequent requests with different `client_ip` values to reuse the graph walk and re-run only the 50µs CEL check!

```text
           Check(user:bob, edit, doc:q4_plan, ctx={ip, mfa})
                                  |
                         [ EXCLUSION: A - B ]
                        /                    \
         (Branch A: ALLOW)                 (Branch B: EXPLICIT DENY)
         (Run in parallel;                 (If TRUE -> Immediate DENY;
          CANNOT override B)                If Error -> Fail-Closed!)
                |                                      |
          [ UNION (|) ]                          [ UNION (|) ]
          /           \                          /           \
   doc:q4#editor    parent->editor       doc:q4#blocked   parent->blocked
    (Direct +         (Walk to             (Direct?)       (Walk to
     Leopard G2G)      folder:fin)                          org:acme#blocked)
         |
   [CEL Caveat Check]
   (mfa && ip in CIDR)
```

---

### Deep Dive 2: Solving the "New Enemy Problem" with Zanzibar `Zookie` Causality Tokens

#### The Bottleneck & Failure Scenario
The **New Enemy Problem** is the single most famous correctness trap in distributed authorization. Consider this timeline when an ACL system relies on naive TTL caching or eventually consistent replicas:
1. At `T1`, Alice removes Bob (just terminated) from `doc:merger_plan`.
2. At `T2` (`T2 > T1`), Alice updates `doc:merger_plan` with confidential acquisition pricing.
3. At `T3`, Bob requests `doc:merger_plan`. The Document Service reads the *fresh* `T2` content from its primary DB, then calls `Check(bob, view, doc:merger_plan)`.
4. If the AuthZ service evaluates Bob's check against a lagging read replica or cached entry from `T0` (`T0 < T1`), AuthZ returns **`ALLOW`**—handing Bob secrets that were written *strictly after* he was revoked!

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Short TTL Cache (e.g., 5s TTL)** | Simple; high hit rate. | **Fails New Enemy test**; a 5s window is an eternity for automated exfiltration scripts. | Non-sensitive public feature flags only. |
| **B. Synchronous Global Cache Purge on Write** | Strong consistency if every node ACKs. | One unreachable cache node stalls or fails all writes globally; breaks 99.999% availability. | Small single-region apps. |
| **C. Linearizable Quorum Read on Every `Check()`** | Zero staleness. | Destroys `< 5ms` p99 latency and melts DB at 10M RPS. | Admin billing/root key operations only. |
| **D. Zanzibar `Zookie` Causality Tokens + Bounded-Staleness MVCC** | **Mathematically prevents New Enemy** while keeping 99%+ local cache/replica hits. | Application services must store and forward an opaque ~32-byte `Zookie` string alongside protected objects. | **Chosen Approach** (Zanzibar / SpiceDB / AuthZed standard). |

#### Concrete Mechanics
1. **Opaque Signed `Zookie`:** Every `WriteTuples` returns an opaque, HMAC-signed token encoding `{snapshot_ts: 1797871832995, key_version: 1}` (opaque so clients never parse or forge timestamps).
2. **Causal Chaining in the Application Layer:** Whenever a resource is mutated (e.g., Alice saves new content to `doc:merger_plan` at `T2`) OR its ACL changes (`T1`), the Document Service requests a fresh `Zookie` (or uses the `WriteTuples` response) and stores `acl_zookie = max(current_zookie, new_zookie)` atomically in the document's metadata row.
3. **Snapshot Evaluation Invariant (`eval_ts >= zookie.ts`):** When Bob requests `doc:merger_plan` at `T3`, the Document Service passes the document's `acl_zookie` (`T2`) into `Check()`.
   - If the Check Engine's L1 cache or local read replica has a safe snapshot timestamp `local_ts >= T2`, it serves immediately in `< 1ms`!
   - If `local_ts < T2` (the cache/replica is stale relative to `T2`), the Check Engine **refuses to use the stale entry**, advancing directly to a fresh MVCC snapshot at `>= T2` (or waiting milliseconds for the local replica's HLC safe time to pass `T2`).
   - Result: For the 99.9% of documents not modified in the last 2 seconds, `local_ts >= doc.zookie` is **always true** -> instant cache hit. For freshly revoked/edited documents, Bob is **guaranteed** to be evaluated at `>= T2` (`DENY`).

```text
  Alice         Docs Svc           AuthZ (Check/Write)       MVCC DB (HLC)
    |               |                       |                      |
    |--1. Revoke Bob (doc:M)--------------->|                      |
    |               |                       |--Write Tombstone---->| (T1)
    |<--------------|--Return zookie(T1)----|<---------------------|
    |               |                       |                      |
    |--2. Edit doc:M (w/ zookie T1)-------->| (or get fresh T2)    |
    |               |--Save doc + zookie=T2 |                      |
    |               |                       |                      |
  Bob               |                       |                      |
    |--3. GET doc:M>|                       |                      |
    |               |--4. Check(Bob, doc:M, zookie=T2)------------>|
    |               |                       |                      |
    |               |     [L1 Cache has entry from T0 < T2!]       |
    |               |     [CAUSAL MISS: T0 < T2 -> Bypass Cache!]  |
    |               |                       |--Snapshot Read>=T2-->|
    |               |                       |<--Tombstone (DENY)---|
    |               |<--5. DENY (at T2)-----|                      |
    |<--404 NotFound|                       |                      |
```

---

### Deep Dive 3: Sub-5ms Graph Traversal, Leopard Indexing & Hot-Object Caching

#### The Bottleneck & Failure Scenario
Enterprise identity graphs break naive recursive graph walks in two brutal ways:
1. **Deep Nested Groups:** At Meta, Google, or Salesforce, `user:alice` belongs to `team:payments` -> `suborg:fintech` -> `org:eng` -> `group:all_fte`. Checking a document shared with `group:all_fte` requires walking 6–12 hops—easily 30–50ms of sequential RPCs!
2. **Hot-Object Thundering Herd:** When the CEO emails a link to `doc:all_hands_2027`, 100,000 employees open it within 1 second. If a permission tweak invalidates the cache entry for `doc:all_hands_2027`, 100,000 concurrent cache misses stampede the backing DB simultaneously.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Naive Recursive DB Queries** | Always fresh; minimal RAM. | 20–100ms p99 on deep graphs; DB melts under 10M RPS. | Prototypes (<1K RPS). |
| **B. Full Eager Closure of All `(User, Object)` Pairs** | O(1) lookup for everything. | Storage explodes to `10^13` rows; adding 1 user to `org:all` triggers 10M writes! | Tiny static ACL graphs only. |
| **C. Random Load Balancing + Redis Cache** | Easy to deploy. | Extra network hop to Redis; low L1 locality; poor in-flight coalescing. | General web caching, not sub-5ms graph eval. |
| **D. Consistent-Hash L1 Cache + Request Coalescing + Leopard Group Index + Watch Push Inval** | `< 1.5ms` p50 / `< 5ms` p99; O(1) nested groups; immune to hot-object stampedes; bounded memory (~40 GB). | Stateful routing ring + async Leopard index maintenance. | **Chosen Approach** (Google Zanzibar architecture). |

#### Concrete Mechanics
1. **Consistent Hashing + Request Coalescing (Singleflight):** The L7 proxy routes `(tenant_id, object_type, object_id, relation)` via **Bounded-Load Consistent Hashing** to a specific Check node (with hot-key virtual replication across `K` nodes if a single object exceeds 50K RPS). When 10,000 requests for `doc:all_hands` arrive on a cold cache simultaneously, the node's **Singleflight Coalescer** executes **1** graph evaluation and fans out the result to all 10,000 waiters.
2. **Leopard Transitive Group Indexing:** Rather than eagerly materializing `User -> Document` (which explodes), Leopard materializes **only the group graph**, which is 1,000x smaller than the object graph:
   - **`M2G` (Member-to-Group):** Maps every `user_id` -> sorted Roaring Bitmap of all transitive groups they belong to.
   - **`G2G` (Group-to-Group):** Maps every `target_group_id` -> sorted Roaring Bitmap of all direct/nested subgroups authorized on it.
   - Checking if `user:alice` is in `group:all_fte` becomes `INTERSECT(M2G[alice], G2G[all_fte]) != EMPTY`—a **single `< 0.1ms` in-RAM bitwise operation** regardless of nesting depth!
   - Leopard maintains an immutable base snapshot + an in-memory **delta layer** fed continuously by the Watch API, periodically compacting deltas into a new base snapshot.
3. **Negative Caching, Watch Push Invalidation & Hedged Requests:**
   - Cache **both `ALLOW` and `DENY`** subproblems (preventing unauthorized retry loops from DoSing the DB).
   - The **Watch API** pushes tuple mutations directly to affected consistent-hash nodes so revoked entries are evicted in `< 200ms` rather than waiting for TTL.
   - **Hedged Requests:** On any cache miss hitting a DB replica or sibling Check node, if no reply arrives within **2ms** (above p90), fire a secondary hedged request to another replica and cancel the loser—slashing tail p99 latency by 50–70%.

```text
  10K Checks for doc:all_hands
               |
               v
  [Bounded-Load Consistent Hash] --> Check Node #7 (Hot Locality)
               |
               v
  [Request Coalescer: 10,000 -> 1 in-flight eval]
               |
        +------+------+
        | Cache Miss? |
        +------+------+
               |
     +---------+---------------------------+
     | (Direct/Folder Check)               | (Nested Group Check)
     v                                     v
  [Hedged MVCC Read]              [Leopard RAM Index (< 0.1ms)]
  (Replica A; hedge B @2ms)        M2G[alice] = {12, 48, 91, 405}
                                   G2G[eng]   = {48, 200, 811}
                                   INTERSECT  = {48} -> MATCH!
```

---

### Deep Dive 4: Reverse-Index `ListObjects()` & Authorized Search Without Full-Table Scans

#### The Bottleneck & Failure Scenario
Every SaaS product needs two reverse queries that `Check()` alone cannot serve efficiently:
1. **Workspace Listing (`ListObjects`):** *"Show the first 50 Databricks tables or Salesforce accounts Alice can edit."*
2. **Authorized Full-Text Search:** *"Return the top 20 documents matching `'Q4 EBITDA'` that Alice can view."*

Scanning 50M objects per tenant and calling `Check()` in a loop takes minutes. Eagerly materializing every `(user, object)` edge explodes storage to trillions of rows whenever an enterprise adds 10,000 employees to `org:acme`.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Naive Post-Filtering via `BulkCheck()`** | Always 100% accurate (honors ABAC + Zookie). | Catastrophic if user only has access to 0.01% of matching search docs (must fetch & check 100K docs to find 10 hits!). | Small candidate sets (`< 500` items). |
| **B. Full Eager `(user, object)` Materialization** | Fast SQL `SELECT` for `ListObjects`. | Write amplification storm on org/folder changes; petabyte index bloat; breaks on dynamic ABAC caveats. | Tiny static apps. |
| **C. Search-Only ACL Pre-Filtering** | Fast search pagination. | Stale during Watch lag (risks New Enemy!); cannot evaluate dynamic runtime ABAC (`client_ip`, `mfa`). | Low-sensitivity public search. |
| **D. Hybrid Cardinality-Aware Planner (Reverse-Index Walk + Search ACL Pushdown + `BulkCheck` Verify)** | Fast `< 30ms` p99 listing & search; zero full-table scans; 100% Zookie + ABAC + Explicit Deny correctness. | Requires maintaining Watch-synced ACL tokens in Search and a cost-based query planner. | **Chosen Approach** (Google Drive, Databricks, Glean/Enterprise Search). |

#### Concrete Mechanics
1. **Reverse-Index Graph Walk for `ListObjects(alice, edit, doc)`:**
   - Expand `alice`'s transitive groups from **Leopard `M2G`** (`{user:alice, group:eng, group:fin}`) in `< 0.1ms`.
   - Query the sharded **`idx_tuples_by_subject`** reverse index in parallel for all objects and parent folders referencing those principals (`folder:finance`, `doc:q4_plan`).
   - Expand matching parent folders downward (streaming top-K via cursor pagination) while intersecting against `blocked` (Explicit Deny) sets and filtering out items that fail runtime ABAC caveats.
2. **Authorized Search (Pre-Filter + Post-Verify Pattern):**
   - **Indexing time:** Watch API streams coarse ACL security tokens onto each search document:
     `allow_principals: ["u:alice", "g:fin", "f:finance"]`, `deny_principals: ["u:charlie"]`.
   - **Query time:** Search service fetches Alice's Leopard `M2G` group tokens (`< 1ms`), appends them as a boolean inverted-index filter (reducing 50M docs to the top ~100 candidates in 3ms), then invokes **`BulkCheck()`** with `Zookie` + ABAC `ctx` on those ~100 candidates before returning the top 20.
   - **Why both steps matter:** Pre-filtering eliminates full scans and prevents sparse-result timeouts; Post-verification via `BulkCheck` eliminates Watch-lag New Enemy leaks and enforces dynamic ABAC caveats!

```text
  Search Query ("Q4 EBITDA", user:alice, ctx={ip, mfa})
         |
         +--> [1. Leopard M2G (<1ms)] --> tokens = [u:alice, g:eng, g:fin]
         |
         v
  [2. Search Engine Pre-Filter (3ms)]
      MATCH("Q4 EBITDA") AND allow_principals IN (tokens)
                         AND NOT deny_principals IN (tokens)
         | (Narrows 50M docs -> top 100 candidates)
         v
  [3. AuthZ BulkCheck() Post-Verify (4ms)]
      Verify Zookie freshness + ABAC CEL caveats + Explicit Deny
         |
         v
  Return Top 20 Strictly Authorized & Causally Fresh Docs
```

---

### Deep Dive 5: Multi-Tenant Isolation, Safe Policy Rollout & Compliance Audit Pipeline

#### The Bottleneck & Failure Scenario
In multi-tenant enterprise SaaS (Salesforce, Intuit, Databricks), three Day-2 disasters routinely bring down authorization systems:
1. **Noisy-Neighbor & Malicious Graph Cycles:** Tenant A triggers a bulk Okta sync writing 50K tuples/sec or accidentally links `folder:A -> parent -> folder:B -> parent -> folder:A`, causing infinite recursion that starves CPU threads for Tenant B.
2. **Botched Policy/Schema Deploy:** An engineer edits a namespace rule (`viewer = direct_viewer | parent->viewer`) and accidentally drops an exclusion or reverses a relation, silently exposing private payroll folders or locking out 500K users.
3. **Compliance Audit Overhead vs. Losslessness:** SOX/HIPAA auditors demand proof of *who granted Bob access 18 months ago and why Bob was allowed into Table X*, yet blocking `Check()` on audit DB writes breaks our `< 5ms` SLO.

#### Trade-Off Matrix
| Approach | Pros | Cons | Best Fit |
| :--- | :--- | :--- | :--- |
| **A. Dedicated Cluster per Tenant** | Total blast-radius isolation. | Unmanageable operational cost across 500K tenants. | Top 0.01% GovCloud / sovereign whales only. |
| **B. Shared Pool + Direct Sync Audit Writes** | Simple deployment. | Noisy neighbor outages; audit DB latency kills `< 5ms` `Check()` p99. | Never at scale. |
| **C. Cell-Based Multi-Tenancy + Cycle/Depth Budgets + Shadow Schema Diffing + Async WORM Audit** | Protects `< 5ms` p99; zero noisy-neighbor spillover; catches policy bugs before enforcement; 7-yr immutable compliance. | Requires shadow-eval pipeline and tiered audit retention rules. | **Chosen Approach**. |

#### Concrete Mechanics
1. **Strict Tenant Isolation & Graph Guardrails:**
   - Every table key, cache key, and consistent-hash key is strictly prefixed with `tenant_id`. The evaluation engine enforces a hard compile-time invariant: no tuple-to-userset traversal may ever cross `tenant_id` boundaries.
   - **Cycle & Resource Budgets:** Every `Check()` maintains an evaluation context with `visited_nodes` hash set (immediately pruning cycles), `max_depth = 25`, and `max_subproblems = 500`. Exceeding any budget terminates immediately and **fails closed (`DENY`)** while firing a tenant graph-anomaly alert.
   - **Cell-Based Siloing:** Pack standard tenants onto shared multi-tenant cells with per-tenant token buckets; route top 0.1% mega-tenants ("whales" >100K RPS) onto dedicated isolated cells so their bulk syncs never impact SMB tenants.
2. **Shadow-Mode Policy & Schema Evolution:**
   - Every schema change is uploaded as `status = SHADOW` (`schema_v2`).
   - Check engines asynchronously fork 1–5% of live traffic (plus targeted replay suites) through `schema_v2` in the background, logging any decision divergence (`v1 == DENY && v2 == ALLOW` = privilege escalation warning!) to a Shadow Diff Dashboard.
   - Only after 0 unexpected diffs does an admin atomically promote `v2 -> ACTIVE` (with 1-click instant rollback to `v1`).
3. **Non-Blocking Tiered WORM Audit Pipeline:**
   - **Tier 1 (100% Lossless, Sync-to-Outbox):** Every `WriteTuples` and `namespace_configs` change is atomically committed to the changelog and replicated to **S3 Object Lock (WORM)** Parquet with per-hour SHA-256 hash chaining.
   - **Tier 2 (High-Volume Decision Logs):** Check nodes push decision events into a lock-free in-memory ring buffer flushed in compressed batches to Kafka -> Flink -> S3 WORM. All `DENY`s, admin/privileged-tag checks, and PII-tagged resource accesses are captured **100% losslessly**; high-frequency routine `ALLOW`s (e.g., UI icon checks) are deduplicated/aggregated per `(tenant, user, object, permission, 1-min window)` to slash storage 20x without losing forensic visibility.

---

## 8. Failure Modes, Resiliency & Day-2 Operations

### Failure Scenarios & Recovery
| Failure Scenario | Blast Radius Without Safeguard | Mitigation & Recovery Strategy |
| :--- | :--- | :--- |
| **Watch API Lag / Push Invalidation Stall** | Caches & Leopard bitmaps go stale; revoked users keep access. | Watch API emits monotonic **watermark heartbeats** every 100ms. If `local_watermark < zookie.ts` (or `lag > 5s`), Check Engine automatically bypasses L1 cache / Leopard and reads directly from MVCC DB at `>= zookie.ts` (trading latency for strict security). |
| **Regional MVCC DB Outage** | Cache misses and all tuple writes fail in affected region. | Multi-region Raft/Spanner quorum fails over reads to nearest healthy regional replica (hedged reads); L1 cache continues serving hot `minimize_latency` traffic; writes route to surviving leader region; `fully_consistent` requests fail closed (`DENY`) if quorum unreachable. |
| **Hot Consistent-Hash Node Crash** | 1/N of objects experience sudden cache miss spike. | Bounded-load consistent hashing with virtual nodes redistributes traffic smoothly; **Request Coalescing** collapses thousands of simultaneous misses per object into 1 DB query; warm standby shadows hot keys. |
| **Cyclic Graph / Pathological Nesting** | Stack overflow or CPU starvation across Check fleet. | `visited` set cycle detection + `max_depth = 25` + `max_subproblems = 500` -> abort and **fail closed (`DENY`)**, alerting tenant admin. |
| **Catastrophic Policy Bug (Mass Lockout)** | All users (including SREs!) get `DENY` on critical systems. | Mandatory **Shadow Mode Diff** gate before promotion; instant 1-command rollback to `schema_version - 1`; **Break-Glass Emergency Path** (hardware-key signed, offline-verified short-lived SRE recovery token audited at P0 severity) bypasses broken tenant schemas. |

### Resiliency & Safety Controls
- **Fail-Closed Default Everywhere:** Any RPC timeout, malformed `Zookie`, corrupted CEL caveat, or DB unreachable state MUST return `DENY` (never fail-open).
- **Bulkhead Isolation:** Separate thread pools, gRPC ports, and autoscaling groups for `Check()` (Tier 0, 99.999% SLA), `WriteTuples()` (Tier 1), `ListObjects()` (Tier 2, heavy fan-out), and `Watch()` streams—so an expensive `ListObjects` burst can never add 1ms to `Check()` p99.
- **Zero-Trust Transport:** Strict mTLS (SPIFFE/SPIRE) between all callers and AuthZ nodes; `Zookie` tokens are HMAC-SHA256 signed with rotating KMS keys so malicious clients cannot forge old timestamps to force stale cache reads.

### Observability & Debugging
- **Golden SLIs / Alerts:**
  - *Latency & Cache Health:* `Check()` p50/p99/p99.9, L1 Subproblem Cache hit rate (target `> 95%`), Leopard bitmap hit rate, hedged-request trigger rate, coalescing ratio.
  - *Correctness & Freshness (P0):* Watch API replication lag (`< 200ms` SLO), `Zookie` causal cache-bypass rate, Leopard delta backlog size, Shadow-Mode diff count (`v1 != v2`).
  - *Security Signals:* Sudden spike in `EXPLICIT_DENY` or cycle-budget rejections (indicates misconfig or active credential-stuffing/enumeration attack).
- **Safe Explainability:** Support a gated `DebugCheck()` endpoint (accessible only to authorized admins/SREs) that returns the exact evaluation DAG trace showing which group/folder/caveat granted or denied access—without ever exposing internal tuple IDs to unauthorized end users.

---

## 9. Interviewer Curveballs & Follow-Up Drills

**Q1: An enterprise admin deletes a single group containing 100,000 employees. Won't invalidating all 100,000 users' caches cause a massive write/invalidation storm?**
> No—because we do **not** eagerly materialize `(user, doc)` pairs. Deleting the group writes a single tombstone (or group-epoch bump) in `relation_tuples`. The Watch API pushes one compact update to Leopard (clearing that group's bit in `G2G`/`M2G`) and invalidates the group's subproblem cache key on the Check nodes. Any subsequent `Check()` carrying a post-revocation `Zookie` evaluates cleanly against the updated group epoch in `< 5ms` with zero 100K-row fan-out.

**Q2: How do you prevent Existence Oracle / Information Leakage (where returning `403 Forbidden` vs. `404 Not Found` tells an attacker that a secret resource ID exists)?**
> Inside the AuthZ engine, evaluating a non-existent object and evaluating an unauthorized object both follow the same normalized path and return `allowed: false` (`IMPLICIT_DENY`) without revealing whether tuples exist. At the product API Gateway, unauthorized read requests (`GET /docs/{id}`) are mapped uniformly to **`404 Not Found`** unless the caller already holds `list`/`view` permission on the parent container.

**Q3: Why not bake all user permissions into a signed JWT at login so services verify locally in 0.05ms with zero network calls?**
> JWTs fail fine-grained authorization in three fatal ways: (1) **Size Explosion**—a user with access to 50,000 docs/folders blows past the 4–8 KB HTTP header limit; (2) **No Resource Hierarchy**—JWTs cannot represent dynamic `Folder -> Doc` inheritance; and (3) **Catastrophic Revocation Lag**—a 15-minute JWT TTL violates the New Enemy invariant, letting a fired employee exfiltrate new data for 15 minutes. The right hybrid: short-lived JWTs carry *identity + immutable session ABAC claims* (`user_id`, `mfa_verified`), while fine-grained resource ACLs always go through AuthZ `Check()`.

**Q4: How do you support Databricks Unity Catalog / Salesforce row-level and column-level security without calling `Check()` 10 million times inside a single SQL query?**
> Never put an AuthZ RPC inside a database row scan loop! Instead, call AuthZ **once during query planning/compilation**. AuthZ evaluates table/column/policy-tag permissions (`can_view_pii_columns`, `allowed_region_tags`) and returns a compiled **authorization predicate / masking policy** (e.g., `WHERE region IN ('US', 'EU')` and `MASK(ssn)`). The SQL engine pushes those predicates directly down into Parquet/Delta execution at native scan speed.

**Q5: What happens during a cross-region network partition when an admin revokes access in `us-east` and the revoked user immediately sends a request to `eu-west`?**
> The revocation in `us-east` commits at `T1` and returns `zookie(T1)`. When the application forwards `zookie(T1)` to `eu-west`, the EU Check Engine sees its local replica's safe read timestamp is `T0 < T1`. It refuses to serve stale data: it waits briefly for replication to catch up, routes a cross-region read to a fresh replica if WAN connectivity allows, or **fails closed (`DENY`)** on timeout—preserving strict security over availability during a partition.

**Q6: How do you migrate a 10-year-old monolith full of hardcoded `if (user.isAdmin || doc.ownerId == user.id)` checks onto this system with zero downtime?**
> Use a four-phase **Strangler-Fig + Shadow Verification** rollout: (1) Backfill legacy ACL/role tables into Relation Tuples and wire CDC dual-writes so new mutations stay in sync; (2) Deploy an AuthZ SDK wrapper that runs legacy logic as the source of truth while calling `Check()` asynchronously in **Shadow Mode**, logging every discrepancy; (3) Fix schema/sync bugs until mismatch rate hits `0.000%` over 14 consecutive days; (4) Flip enforcement to AuthZ progressively by endpoint and tenant behind an instant kill switch, then delete legacy ACL code.

---

## 10. 30-Second Quick-Recall Cheat Sheet

| Dimension | Key Design Choice |
| :--- | :--- |
| **Unified AuthZ Model** | **Google Zanzibar ReBAC** (Relation Tuples + Userset Rewrite DSL) + **Compiled CEL Caveats** (ABAC) + **Set-Exclusion `EXPLICIT_DENY`** (`ALLOW - DENY`). |
| **Primary Storage & Sharding** | **Spanner / CockroachDB (MVCC)** with globally monotonic HLC/TrueTime `commit_ts`; primary key sharded by `(tenant_id, object_type, object_id)`. |
| **New Enemy Prevention** | Opaque signed **`Zookie` causality tokens** stored on domain records; `Check()` enforces `eval_ts >= zookie.ts` (99%+ cache hits, zero stale revocations). |
| **Sub-5ms @ 10M+ RPS Stack** | **Bounded-Load Consistent Hashing** -> **L1 Subproblem Cache** (positive + negative) + **Request Coalescing** + **Leopard Roaring-Bitmap Group Index** + **Hedged Reads**. |
| **Cache Invalidation** | **Watch API** tails `tuple_changelog` to push `< 200ms` cache evictions & Leopard delta updates; watermark lag forces direct MVCC fallback. |
| **`ListObjects` & Search** | **Reverse index** `(tenant_id, subject_id)` + Leopard `M2G` expansion; Search uses **ACL Token Pre-Filter + `BulkCheck()` Post-Verify** (zero full-table scans). |
| **Safety & Isolation** | **Fail-closed default (`DENY`)**, `max_depth=25` cycle guard, cell-based whale isolation, **Shadow-Mode Schema Diffing**, and break-glass SRE recovery. |
| **Compliance & Audit** | Non-blocking ring buffer -> Kafka -> **S3 WORM Parquet** (100% lossless policy writes, schema changes, and `DENY`s; aggregated routine `ALLOW`s). |
