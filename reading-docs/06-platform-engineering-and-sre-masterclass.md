[← Reading Docs Index](README.md) · Masterclass 06 · Late-2026 Edition

# Platform Engineering & SRE Masterclass: IaC, GitOps, Observability, SLOs & FinOps

> **Operating at Staff level means routing any 3 a.m. symptom to the exact owning layer in one hop—and then building the platform guardrail that eliminates the failure class.** Master Terraform/OpenTofu, Crossplane v2, Argo CD/Flux GitOps, OpenTelemetry, Prometheus 3.x Native Histograms, MWMBR SLO alerting, Chaos, IDPs, FinOps, and Java/Spring on Kubernetes.

*(Core Kubernetes control plane, workloads, Helm v4, CNI, autoscaling, and RBAC live in [Kubernetes Masterclass](02-kubernetes-zero-to-production-masterclass.md); Linux cgroup/EEVDF/eBPF internals live in [OS Fundamentals](../os-fundamentals/README.md).)*

## Table of Contents

- [Module 1: Infrastructure as Code & Continuous Control Planes](#module-1-infrastructure-as-code-continuous-control-planes)
- [Module 2: GitOps, CI/CD Pipelines & Progressive Delivery](#module-2-gitops-cicd-pipelines-progressive-delivery)
- [Module 3: Observability Architecture, OpenTelemetry & Prometheus 3.x](#module-3-observability-architecture-opentelemetry-prometheus-3x)
- [Module 4: Logging at Scale, Distributed Tracing & Continuous Profiling](#module-4-logging-at-scale-distributed-tracing-continuous-profiling)
- [Module 5: SRE Core — SLOs, Error Budgets, Capacity, Incidents & Chaos](#module-5-sre-core-slos-error-budgets-capacity-incidents-chaos)
- [Module 6: Internal Developer Platforms, Governance, FinOps & Java on K8s](#module-6-internal-developer-platforms-governance-finops-java-on-k8s)

---

# Module 1: Infrastructure as Code & Continuous Control Planes

## 1.1 Terraform & OpenTofu Internals: Graph, State & Diff

Infrastructure as Code (IaC) tools like Terraform and OpenTofu provision the substrate beneath Kubernetes — Virtual Private Clouds (VPCs), Identity and Access Management (IAM) roles, Amazon Relational Database Service (RDS) clusters, and Kubernetes control planes themselves. Because neither tool runs an always-on server like etcd (see [Kubernetes Masterclass](02-kubernetes-zero-to-production-masterclass.md)), both mediate reality through a **state file** and act as discrete, human-triggered three-way diff engines.

```text
  CONFIGURATION (*.tf)          REAL WORLD (Cloud APIs)
  what you want                 what actually exists
       │                                 │
       │                        (1) REFRESH: ReadResource
       │                            per tracked ID (slow)
       │                                 ▼
       │                       ┌───────────────────┐
       └─── (2) DIFF ─────────▶│    STATE FILE     │
                               │ address → real ID │
                               └─────────┬─────────┘
                                         │ (3) PLAN (DAG)
                                         ▼
                               ┌───────────────────┐
                               │ APPLY via gRPC    │
                               │ (persist per node)│
                               └───────────────────┘
```

Core launches each cloud provider as a local gRPC subprocess (`ReadResource`, `PlanResourceChange`, `ApplyResourceChange`, `ImportResourceState`) and builds a **Directed Acyclic Graph (DAG)** from resource references. Apply walks leaves upward concurrently (`-parallelism=10` default); destroy walks the transposed DAG. Because Core persists state after *each* resource, a failed apply is **not atomic** — it leaves partial commits that you fix by rolling forward.

- **Address = Identity (`count` vs `for_each`):** Diff is set arithmetic over resource *addresses*, not cloud IDs. `count` indexes by list position (`web[0]`); removing element 0 shifts indices `1..4` to `0..3` and triggers four destroy-and-recreates. Always use `for_each` (map keys) for dynamic collections; reserve `count` strictly for `0/1` toggles.
- **Always apply a saved plan in CI:** Run `plan -out=tf.plan` then `apply tf.plan`. Saved plans embed the state `serial` and fail (`Saved plan is stale`) if another merge mutated state between review and apply.

### State File Anatomy, Locking & Secret Hygiene

State (JSON format v4) contains `serial` (monotonic write counter), `lineage` (UUID guarding against cross-environment overwrites), `dependencies`, provider `private` blobs, and **`attributes` storing every resource and `data` source value in plaintext** — including RDS master passwords and private keys. Marking `sensitive = true` only redacts terminal logs; **both state and `.tfplan` files hold raw secrets.**

- **Locking (no lease TTL):** AWS S3 native conditional-write locking (`use_lockfile = true`, using `If-None-Match: *` on `<key>.tflock`) replaces the deprecated `dynamodb_table` pattern. A spot-runner crash leaves the lock held forever: verify via CI logs and CloudTrail that no apply is live before running `force-unlock <ID>`. Never automate `force-unlock` or pass `-lock=false`.
- **Keeping secrets out of state:** Best: let the cloud generate secrets (`manage_master_user_password = true`, IAM Roles for Service Accounts (IRSA)). Next best: `ephemeral` resources plus write-only arguments (`password_wo` + `password_wo_version` generation counter) so credentials never persist. Defense in depth: **OpenTofu native client-side state & plan encryption** (AES-GCM backed by AWS/GCP Key Management Service (KMS)) encrypts payloads before they hit S3, protecting even against `s3:GetObject` leaks.

## 1.2 Drift, Safe Surgery, Blast Radius & OpenTofu vs Terraform

Drift has three distinct types: **Type 1** (Real ≠ State: emergency console edits), **Type 2** (State ≠ Config: merged PR not yet applied), and **Type 3** (Real exists, State does not: unmanaged console resources completely invisible to `plan`). Run nightly read-only jobs with `plan -refresh-only -detailed-exitcode` (exit `0` clean, `2` Type-1 drift) so unmerged PRs never create alert fatigue, and use `ignore_changes` surgically (with comments) only for fields owned by external autoscalers.

**Declarative state surgery** replaces error-prone CLI mutations (`state mv`/`state rm`) with PR-reviewable blocks:
- `moved { from = module.db.aws_db_instance.this; to = module.database.aws_db_instance.this }` rewrites state before diffing so renaming a module never destroys production Postgres.
- `import { to = ...; id = ... }` adopts existing cloud objects (follow with `plan` until the diff is empty).
- `removed { from = ...; lifecycle { destroy = false } }` detaches ownership without deleting cloud infrastructure.

### Blast-Radius State Isolation & Composition

Monolithic state files fail linearly in latency and superlinearly in lock contention: `t_refresh ≈ (n ÷ p) × (t_api + t_retry)`. Above ~20 workers, cloud API throttling drives `t_retry` up 10×. At 3,400+ resources (5-min plans), 12 engineers hit ~10% lock conflicts and share one over-privileged IAM role.

- **Keep root modules ≤300 resources (<90s plan)** split by rate of change, blast radius, and IAM trust: `L0 Account/SCP` ← `L1 Network/VPC` ← `L2 Data/RDS` ← `L3 Platform/EKS` ← `L4 App Stacks`. Dependencies point strictly downward.
- **Never share state via `terraform_remote_state` across teams** — it requires `s3:GetObject` on the producer's entire state (leaking all producer secrets). Publish contracts via AWS Systems Manager (SSM) Parameter Store or cloud `data` lookups by tag.
- **Directory-per-env over CLI workspaces:** Workspaces share credentials, backends, and code paths (one wrong `workspace select` hits prod). Use directory-per-env (`live/prod/eu-west-1/network/`) for real environments; reserve workspaces for ephemeral PR sandboxes. Introduce a composition module at the *second* caller, and adopt **Terragrunt** (`terragrunt.stack.hcl`) only when copy-pasted boilerplate spans 15+ environments.

| Dimension | OpenTofu (v1.12/1.13) | Terraform (HashiCorp/IBM) |
|---|---|---|
| License & gov | MPL-2.0 (Linux Found./CNCF) | BSL 1.1 (source-available) |
| State security | Native client-side KMS enc. | Bucket SSE only; no native |
| Extras | Provider `for_each`, `-exclude`, OCI | HCP Stacks, `query` |
| Ops hygiene | Self-hosted OIDC runners | `HCSEC-2026-64` (Dec 2026)* |

*\*The early-Dec 2026 HCP Terraform security incident (`HCSEC-2026-64`) underscored why state isolation, KMS-backed encryption, and isolated self-hosted ephemeral OIDC runners beat centralized third-party runner blast radii.*

## 1.3 Crossplane v2 & Continuous Control Planes

Terraform fails by **omission** (drifts silently between runs; no per-field RBAC). Crossplane moves desired infrastructure state out of flat files into Kubernetes etcd so controllers continuously converge cloud resources via a level-triggered loop (see [Kubernetes Masterclass](02-kubernetes-zero-to-production-masterclass.md) for controller/informer mechanics).

```text
  PUSH IaC (Terraform / OpenTofu) — discrete, human-gated
  Git ─▶ CI plan ─▶ human reads diff ─▶ apply ─▶ stops
                                           └── drift grows

  PULL CONTROL PLANE (Crossplane v2) — continuous loop
  Team writes 9-line Database XR (ns: team-orders)
       │  API Server: RBAC + OpenAPI + CEL validation
       ▼
  Crossplane Core (Composition function pipeline)
       │  renders MRs + K8s objects via SSA
       ▼
  Provider Pod (e.g. provider-aws-rds, IRSA)
       │  Observe ─▶ Diff ─▶ Create/Update ─▶ sleep T_p
       └────────── heals drift every T_p/2 ────────────┘
```

With default poll interval `T_p = 10 min`, expected drift exposure is `T_p/2 + T_act ≈ 6 min`. Across 40 unlogged on-call console edits/year, exposure drops from **~800 hrs/yr** (nightly Terraform job) to **~4 hrs/yr** — a 200× reduction. However, `T_p` is an API budget: `T_p ≥ (N × k) ÷ R_budget` (5,000 resources × 2 API calls at `T_p = 60s` hits 167 req/s and triggers AWS throttling cascades). By Little's Law (`L = λ × W`), when throttling spikes reconcile time `W` from 0.4s to 5s, queue depth explodes past `--max-reconcile-rate=10` and silently stretches effective drift repair to ~50 min.

### Crossplane v2 GA Architecture & Guardrails

Crossplane v2 simplified the object model and expanded beyond raw cloud primitives:
- **Namespace-scoped XRs & Managed Resources (MRs):** Eliminated mandatory v1 `Claim` ↔ cluster-scoped `XR` boilerplate. Developers create a single namespaced Composite Resource (XR) governed by native Kubernetes RBAC and `ResourceQuota`, and Compositions can now render **any** Kubernetes object (RDS `Instance` + `Deployment` + `ExternalSecret` together).
- **Composite Resource Definitions (XRDs) + CEL:** An XRD is a public API contract generating a CRD. Expanded Common Expression Language (CEL) (`x-kubernetes-validations`, including `metadata.labels`/`annotations`) blocks unapproved requests at admission (e.g., rejecting `size: large` RDS without an approval annotation or missing `cost-centre` label).
- **Compositions as function pipelines (Go/Python/KCL/`function-kro`):** Native patch-and-transform is removed; pipelines execute as a **left fold** over desired state. *Critical trap:* omitting a resource from a function's returned map instructs Crossplane to **delete** that cloud object — enforce golden-file `crossplane composition render` diffs in CI.
- **Operations (`ops.crossplane.io`):** Task-based, one-shot or scheduled workflows executed via function pipelines (e.g., day-2 snapshots, credential rotations, or fleet audits without writing bespoke cron operators).
- **Managed Resource Definitions (MRDs) & Activation Policies:** Full AWS providers ship ~1,000 CRDs (~3.5 MiB apiserver RAM each). MRDs lazy-activate only the kinds you use (shrinking `provider-aws-ec2` from ~600 MiB / 200 CRDs down to ~23 MiB / 3 CRDs).

**Four production survival rules:** (1) `Synced=True` means AWS accepted the HTTP call; gate app startups on `Ready=True` + populated endpoint. (2) Pause before break-glass edits (`crossplane.io/paused=true`) and alert on forgotten pauses. (3) Set `compositionUpdatePolicy: Manual` + `compositionRevisionSelector` (`channel: canary` vs `stable`) so one Composition edit never mutates 300 databases in 30 seconds. (4) Stack 4 deletion layers: `deletionPolicy: Orphan`, cloud `deletionProtection`, RBAC denying `delete`, and `Usage` objects (`ON DELETE RESTRICT`).

### Honest Decision Seam: Terraform/OpenTofu vs Crossplane

| Dimension | Terraform / OpenTofu | Crossplane v2 |
|---|---|---|
| Safety model | Pre-hoc human plan diff | Post-hoc RBAC/CEL + loop |
| Drift handling | Nightly refresh alerts | Auto-heals in ~6 min |
| Failure mode | Omission (asleep) | Commission (obedient) |
| Best layer | VPC, IAM, EKS, bootstrap | App RDS, SQS, S3, Redis |

**The realistic platform seam:** Below ~18 self-service requests/week, Terraform + OPA plan checks + PR automation wins on ownership cost (a dedicated control plane costs ~0.4 FTE). Above that, **never let Crossplane manage what it depends on**: bootstrap accounts, VPCs, KMS keys, EKS clusters, and Crossplane itself with Terraform/OpenTofu, export outputs as a Kubernetes `EnvironmentConfig`, and let Crossplane compose daily per-service resources above that line.

---

# Module 2: GitOps, CI/CD Pipelines & Progressive Delivery

## 2.1 GitOps Internals: Argo CD, Flux & Secrets

The four **OpenGitOps** principles — (1) **Declarative**, (2) **Versioned & Immutable**, (3) **Pulled Automatically**, and (4) **Continuously Reconciled** — turn deployment from a one-shot CI *event* into a closed-loop cluster *invariant*: `live(t+1) = apply(diff(H(git_sha), live(t)))`.

```text
  PUSH CD (Security Liability)
  Git ─▶ CI Runner ──(cluster-admin kubeconfig)──▶ K8s API
         [outside trust boundary; exits after apply]

  PULL GITOPS (Credential Inversion)
  Git / OCI Registry ◀──(outbound 443 read-only)──┐
                                                  │
  ┌── Target Cluster (no inbound ports!) ─────────┴───┐
  │ Reconciler (Argo CD / Flux)                       │
  │  fetch SHA ─▶ hydrate H() ─▶ 3-way diff ─▶ SSA    │
  └───────────────────────────────────────────────────┘
```

**Why Pull beats Push:** CI never holds `cluster-admin` credentials to production, and workload clusters require zero inbound firewall holes. Compromising CI yields at most a pull request, never direct cluster takeover. Note that Git webhooks speed up *Git-side* deploy detection, but *cluster-side* drift healing still depends on the reconcile interval (`I = 180s` default in Argo CD; `E[t_detect] = I/2`).

| Dimension | Argo CD (v3.x) | Flux (v2.8+) |
|---|---|---|
| Architecture | 5 procs + rich Web UI | Composable toolkit, no UI* |
| Multi-tenancy | `AppProject` policy CRD | Native K8s SA impersonation |
| Helm model | `helm template` (no state) | Real Helm v4 + auto-rollback |
| Fleet scale | `ApplicationSet` (matrix) | Flux Operator `ResourceSet` |

*\*Flux Operator adds fleet lifecycle management (`FluxInstance`) and an optional UI.*

- **Argo CD production seatbelts:** Set `application.resourceTrackingMethod: annotation` (avoids Helm label collisions), `allowEmpty: false` (prevents empty renders from pruning prod), `PruneLast=true`, and opt-in `ServerSideDiff=true` (eliminates mutating-webhook phantom diffs). Order rollouts with **sync phases & waves** (`PreSync` Flyway Job at wave `-1` → `Sync` Deployment at wave `1` → `PostSync` smoke test at wave `3`); each wave blocks until every resource reaches `Healthy`. On `ApplicationSet` generators, enforce `goTemplateOptions: ["missingkey=error"]`, `applicationsSync: create-update`, and `preserveResourcesOnDeletion: true` so a bad cluster label selector never deletes 40 prod apps.
- **Stop HPA-vs-Git fight loops:** Omit `spec.replicas` from Git manifests (letting Horizontal Pod Autoscaler (HPA) own the field via Server-Side Apply (SSA)) or set `ignoreDifferences` with `RespectIgnoreDifferences=true`.
- **Secrets in GitOps (never plaintext in Git):** Rank by blast radius if Git leaks: **(1) Workload Identity (IRSA/GKE WI)** — zero static secret; **(2) External Secrets Operator (ESO)** — Git holds a pointer, ESO syncs from AWS Secrets Manager/Vault (watch `refreshInterval` API rate limits); **(3) SOPS** — encrypts values with KMS/`age`, readable key diffs; **(4) Sealed Secrets** — asymmetric cluster key (losing the sealing key orphans every encrypted secret on rebuild).
- **Multi-cluster promotion (directories/OCI, never env branches):** Separate app source repos from deploy repos (avoids CI write-back infinite loops). **Never use branch-per-environment (`dev` → `stage` → `prod`)**: permanent env diffs (`replicas: 1` vs `6`) cause endless merge conflicts, selective cherry-picks diverge commit SHAs until `git diff` is meaningless, and un-backmerged prod hotfixes get silently overwritten. Promote by updating an image digest in `envs/prod/` (or publishing **rendered manifests** as signed OCI artifacts so reviewers inspect the exact expanded YAML and repo-server CPU drops ~70%).

## 2.2 CI/CD Pipeline Design & Progressive Delivery

Slow CI breaks engineering quality mathematically: long feedback latency `L` forces larger PR batch sizes `b`, raising defect probability `P(defect) = 1 − (1−d)^b` (e.g., `d=2%` jumps from 2% at `b=1` to 15% at `b=8`), while serial merge queues hit M/M/1 queueing cliffs (`W = ρ×T_ci ÷ (1−ρ)`) above 75% utilization.

- **Trunk-Based Development vs GitFlow:** Trunk-based development (short-lived branches merging daily into `main` via batched merge queues + feature flags) keeps `b` tiny and Continuous Integration real. GitFlow's long-lived `develop`/`release` branches inflate batch sizes, delay integration conflicts, and force double-merges for hotfixes.
- **Fast, hermetic, reproducible builds:** Build the artifact **once** on merge and promote its digest — never rebuild per environment. Eliminate undeclared inputs: pin base images by digest, set Maven `project.build.outputTimestamp` or Gradle `preserveFileTimestamps = false` + `reproducibleFileOrder = true`, and use Spring Boot layered JARs (`-Djarmode=tools extract --layers`) with `FROM --platform=$BUILDPLATFORM` so multi-arch `amd64/arm64` builds compile bytecode once natively (3× faster than QEMU).
- **Cache economics & poisoning defense:** Verify `E[Δ] = h×(T_cold − T_warm) − T_restore − (1−h)×T_save > 15s` before keeping a cache. Defeat **Cacheract** cache poisoning with one rule: **PR jobs get READ-ONLY cache; only protected post-merge jobs WRITE; release jobs use NO CACHE.**
- **Parallel test sharding:** Total wall time `T(n) = S + P/n + c×n` minimizes at `n* = √(P ÷ c)`. For `P=900s` tests and `c=25s` shard overhead, `n* = 6` shards (6 min); 20 shards runs *slower* (10.1 min) at 3.3× cost! Pack shards by historical JUnit XML duration, not class count, and retry only failed tests (≤2×) with tracked quarantine.
- **Ephemeral OIDC runners:** Persistent runners leak `~/.gradle/init.gradle`, Docker creds, and disk state across jobs. Run single-use pods (GitHub Actions Runner Controller (ARC) with `minRunners` warm pool) or Firecracker microVMs. Delete static cloud keys: use **OpenID Connect (OIDC)** federation conditioned on exact immutable `sub` or reusable `job_workflow_ref`, set `permissions: {}` at workflow top, never splice untrusted PR fields into `run:` shell strings, pin third-party Actions by commit SHA (lesson of the `tj-actions` tag hijack), and rely on `actions/checkout` fork-checkout blocks under `pull_request_target`.

### Progressive Delivery & Feature Flags

Progressive delivery moves blast-radius validation from stale staging environments into real production traffic, while **Feature Flags** (OpenFeature / LaunchDarkly / Unleash) decouple **deploy** (shipping dark code bytes) from **release** (enabling behavior for targeted cohorts with millisecond kill-switches).

```text
  ROLLING UPDATE (K8s default)
   Old [■■■■■] ─▶ [■■■□□] ─▶ [□□□□□] New (no traffic gate)

  BLUE-GREEN (instant flip, 2× compute peak)
   Router ─▶ [Blue 100%]   [Green 0% warm] ─▶ flip 100%

  CANARY + AUTOMATED ANALYSIS (Argo Rollouts + Envoy)
   Traffic ─▶ 5% ─▶ AnalysisTemplate ─▶ 25% ─▶ 50% ─▶ 100%
                    (Prometheus/Datadog:
                     5xx < 0.5%, p99 < 250ms)
                         │ metric breach
                         ▼
                  AUTO-ABORT & ROLLBACK (seconds)
```

- **Rolling Update:** Zero extra capacity, but mixes v1/v2 pods uncontrollably and lacks SLO metric gates.
- **Blue-Green:** Instant cutover and instant rollback (`Service` selector switch), ideal for stateful caches or strict version homogeneity, at the cost of 2× peak compute.
- **Canary with Automated Analysis:** Argo Rollouts (or Flagger) shifts 5% → 25% → 50% traffic via Envoy/Gateway API while querying Prometheus/Datadog (`AnalysisTemplate`) every minute for error rate and tail latency; any breach aborts and shifts 100% back to stable automatically.

## 2.3 Artifact Hygiene, Schema Safety & Release Cadence

**A tag is a mutable symlink; only a SHA-256 digest is an identity.** Repointing `checkout:1.4.2` does not restart running pods — the fleet silently becomes a mixed-version population decaying as `N × e^(−λt)` (at replacement rate `λ=0.12/day`, 34% still run Tuesday's broken binary 9 days later).

- **Pin by digest everywhere:** Deploy `repo/checkout@sha256:9f2a...`, enforce registry tag immutability (ECR `IMMUTABLE_WITH_EXCLUSION`), and alert if distinct `imageID` count per Deployment exceeds 1 outside a rollout.
- **OCI 1.1 Referrers & Supply-Chain Trust:** Cosign v3 attaches keyless OIDC signatures, SLSA provenance attestations, and Software Bill of Materials (SBOMs) directly to the image digest via the OCI 1.1 Referrers API (not legacy `.sig` tags). Copy artifacts across registries with `oras cp -r` or `cosign copy` (plain `crane copy` drops referrers!). Verify issuer + subject at **Kubernetes admission** (Kyverno `ImageValidatingPolicy` / Sigstore `policy-controller`) — see [Security Masterclass](05-security-engineering-masterclass.md) for Fulcio/Rekor/SLSA cryptography.
- **Versioning promises:** Use **SemVer** for libraries with a CI binary-diff gate (`japicmp` — note empirical Maven Central studies still find ~20% of non-major upgrades break consumers via behavioral changes). Use **CalVer** (`26.04`) for time-boxed support matrices. **Never SemVer internal deployables** — tag with monotonic build+SHA, deploy by digest, and version external HTTP APIs separately (`/v1`, `/v2` with RFC 9745 `Deprecation` + RFC 8594 `Sunset` headers and scheduled brownouts).
- **Keep N-1 deployable:** Registry retention is an availability control, not a storage bill. Derive keep count from slow-burn detection tail: `N_keep ≥ ceil(T_detect_p99 ÷ T_deploy_interval) + 5` (e.g., 30 digests ≈ $0.21/mo in ECR saves 51-min rebuild outages). Drill rollbacks quarterly.

### Expand-and-Contract Zero-Downtime DB Migrations

During a canary, rolling update, or emergency GitOps revert, **both app version N-1 and version N run simultaneously against one database schema.** Destructive migrations (`ALTER TABLE DROP COLUMN` or `RENAME COLUMN`) immediately crash N-1 pods and make rollback impossible.

```text
  PHASE 1: EXPAND (Deploy N1 — backward-compatible)
   DB:  ADD COLUMN full_name NULL (keep legacy `name`)
   App: dual-write (`name` + `full_name`), read `name`
        ── safe to roll back to N0 at any moment ──
                         │
                         ▼
  PHASE 2: MIGRATE & SWITCH (Backfill + Deploy N2)
   Job: backfill `full_name` in batched chunks (no lock!)
   App: read `full_name` (fallback `name`), dual-write
                         │
                         ▼
  PHASE 3: CONTRACT (Deploy N3 — after N1/N2 retired)
   App: read/write ONLY `full_name`
   DB:  ADD NOT NULL (NOT VALID → VALIDATE), DROP `name`
```

For JVM services, pair Expand-and-Contract with `@JsonIgnoreProperties(ignoreUnknown = true)` on Redis/Kafka DTOs and `BACKWARD_TRANSITIVE` schema registry compatibility so N-1 never crashes reading payloads written by N.

### Release Trains vs Continuous Deployment

Release cost follows `C(n) = n×F + n×k×(W÷n)^a`. Because debugging and interaction risk scales superlinearly with batch size (`a > 1`), lowering fixed release cost `F` via automation pushes the optimum toward **Continuous Deployment** for internal services (replacing Change Advisory Board (CAB) queues — which DORA associates with 2.6× higher odds of low performance — with Risk Tier 0 pre-authorized automated deploys backed by signed attestations). Use **Release Trains** (fixed date, moving feature cut: Chrome 2-week, Kubernetes 4-month, Spring Boot 6-month) only when *external consumers* pay high upgrade `F`.

```bash
# Live Debugging (IaC, Crossplane, GitOps, OCI)
terraform plan -refresh-only -detailed-exitcode
crossplane resource trace database/orders -n team-orders
argocd app diff payments-api --server-side-generate
flux events --for Kustomization/payments
kubectl get pods -l app=checkout -o json \
  | jq -r '.items[].status.containerStatuses[].imageID' \
  | sort | uniq -c
oras discover -o tree REPO@sha256:9f2a...
```

---

# Module 3: Observability Architecture, OpenTelemetry & Prometheus 3.x

## 3.1 Observability Fundamentals & Signal Economics

**Monitoring** answers known unknowns: you pick fixed metric
labels at *write time* and alert when thresholds breach.
**Observability** answers unknown unknowns: you reconstruct
arbitrary internal state at *read time* without shipping new
code (e.g., *"why do 0.9% of `POST /v2/payments` calls fail
only for 6 migrated merchants with >12 line items when the
FX cache is >90s stale?"*).

The classical "three pillars" (metrics, logs, traces) are
not independent data types — they are three lossy
projections of **one wide structured event** per unit of
work:

```text
  WIDE EVENT (1 row/req, ~150 dims: trace_id, merchant,
              route, status, dur_ms, db_ms, flags...)
         │                 │                │
    COUNT/GROUP BY     DROP fields,     KEEP parent_id,
    (low-card only)    keep message     keep all fields
         ▼                 ▼                ▼
     [METRICS]           [LOGS]          [TRACES]
   Exact & cheap;     Readable text;   Causal tree;
   blind to un-       hard to group    sampled (cannot
   indexed dims       at scale         compute SLIs)
```

Production architectures run **two complementary tiers**:
- **Tier 1 (Derived Aggregates):** Exact, unsampled,
  low-cardinality metrics for alerting, Service Level
  Objectives (SLOs), and 13-month capacity trends.
- **Tier 2 (Wide Events / Traces / Logs):** High-cardinality
  sampled records for slicing arbitrary bug predicates.
  Alert from Tier 1; explain in Tier 2; never invert.

Use **RED** (Rate, Errors, Duration) per service for user
symptoms and **USE** (Utilization, Saturation, Errors) per
resource for root causes. Google's **Four Golden Signals**
are RED + Saturation (the only leading indicator, since
queue wait blows up as `ρ / (1 - ρ)` near 100% utilization).

- **RED latency trap:** Always condition latency Service
  Level Indicators (SLIs) on `outcome="SUCCESS"`. Fast 3 ms
  `500`s from a tripped circuit breaker drag combined p99
  *down*, making an outage look like a latency win.
- **USE on Kubernetes JVMs:** Utilization ≠ saturation. A
  pod with `limits.cpu: 500m` shows 46% CPU while frozen
  88 ms/100 ms; watch `container_cpu_cfs_throttled_seconds`,
  `hikaricp_connections_pending`, `jvm_gc_pause`, and Kafka
  consumer lag.
- **Black-box vs white-box:** White-box telemetry cannot
  detect its own outage, expired Transport Layer Security
  (TLS) certs, or Domain Name System (DNS) breaks. Pair
  external synthetic probes with an always-firing `Watchdog`
  alert to a dead-man's-switch plus `absent_over_time()`.

**Why observability bills hit 10–15% of cloud spend:**
Dimensionality is *additive* on events (a few bytes/row) but
*multiplicative* on metrics (`C = Π |L_i|`). Teams silently
blow budgets via three leaks: unbounded metric labels
(`merchant_id`, untemplated URL paths), forgotten `DEBUG`
logs (15× volume = $2,200+/day on one busy service), and
unsampled `/health` trace chatter (40–60% of span volume).
Track `observability_cost_per_million_requests` per team.

---

## 3.2 OpenTelemetry (OTel) End-to-End

Formally **CNCF Graduated**, **OpenTelemetry (OTel)** is the
vendor-neutral standard for metrics, traces, logs, and
emerging continuous profiles. Its breakthrough is moving the
vendor boundary from *inside your source code* (recompiling
60 microservices to swap APMs) to a *wire protocol* — the
**OpenTelemetry Protocol (OTLP)** over gRPC (`:4317`) or
HTTP/protobuf (`:4318`) — backed by governed **Semantic
Conventions** (`http.route`, `http.response.status_code`).

- **API vs SDK:** Libraries depend only on `opentelemetry-api`
  (SemVer-stable, zero-cost no-op default). Applications wire
  the runtime SDK (or zero-code `-javaagent`, which injects
  ByteBuddy advice and silently skips mismatched library
  versions via Muzzle — diagnose with `-Dotel.javaagent.debug=true`).
- **OTel Collector Pipeline:** Run a two-tier topology — a
  node **DaemonSet Agent** (local `k8sattributes` pod-IP
  enrichment + sub-ms localhost offload) feeding a scaled
  **Gateway Deployment** (central routing, redaction, tail
  sampling, multi-vendor fan-out).

```text
  [App SDK / Auto-Agent] (Spring Boot, Go, Python)
            │ OTLP (gRPC :4317 / HTTP :4318)
            ▼
  ┌───────────────────────────────────────────────────┐
  │ OTel Collector (Agent DaemonSet -> Gateway Pool)  │
  │  1. Receivers:  otlp, prometheus, filelog         │
  │  2. Processors (strict order!):                   │
  │     memory_limiter (FIRST - refuse under OOM)     │
  │     -> k8sattributes / resourcedetection          │
  │     -> filter / transform (OTTL stable v1)        │
  │     -> tail_sampling (Gateway only, trace-routed) │
  │  3. Connectors: spanmetrics (BEFORE sampling!)    │
  │  4. Exporters:  sending_queue.batch (+ file_store)│
  └─────────┬───────────────┬───────────────┬─────────┘
            ▼               ▼               ▼
     Prometheus 3.x       Loki            Tempo
     / Mimir (OTLP)    (Logs/S3)       (Traces/S3)
```

**Collector engineering rules:**
- Put `memory_limiter` **first** so rejected batches waste
  zero enrichment CPU; prefer exporter `sending_queue.batch`
  with `file_storage` persistence over legacy `batch` so
  collector rollouts do not drop in-flight telemetry.
- Generate `spanmetrics` and `service_graph` metrics in the
  Agent **before** Gateway sampling; running them after a 1%
  sampler makes your RED dashboard report 1% of real RPS.
- Set `max_connection_age` on gRPC receivers so HTTP/2
  connections rebalance across Gateway pods behind L4 LBs.

**W3C `traceparent` Context Propagation & Exemplars:**
Every cross-process hop runs `extract → run span → inject`
over HTTP headers, gRPC metadata, or Kafka record headers:

```text
  traceparent: 00-4bf92f...736-00f067aa0ba902b7-01
               │   └─16B trace  └─8B parent-id  └─flags
               └─ver (00)                0x01=sampled
  tracestate:  ot=th:c;rv:d3a1... (consistent sampling)
```

- **Java propagation traps:** Always close `Scope` in
  `try (Scope s = span.makeCurrent())` or pooled Tomcat
  threads attach future users to old traces. Wrap async
  executors via `Context.taskWrapping()`, enable
  `spring.reactor.context-propagation=auto` for WebFlux, use
  auto-configured `RestClient.Builder` (raw `RestClient.create`
  drops `traceparent`!), and add `traceparent, tracestate,
  baggage` to browser CORS `Access-Control-Allow-Headers`.
- **Signal Correlation via Exemplars:** Attach a sampled
  `trace_id`/`span_id` directly to a histogram bucket write
  (`--enable-feature=exemplar-storage` + OpenMetrics/OTLP).
  Clicking a p99 spike dot jumps straight to the slow trace,
  which shares `trace_id` with every correlated log line.

---

## 3.3 Metrics, Prometheus 3.x & PromQL Mastery

Prometheus is a pull-first **Time-Series Database (TSDB)**
designed to stay reliable when monitored targets fail (every
scrape synthesizes `up{job,instance}` liveness for free; use
Pushgateway *only* for short-lived batch jobs pushing a
completion-timestamp gauge with `honor_labels: true`).

```text
  Scrape / OTLP ─► In-Memory Head (0-2h, ~4-8 KiB/series)
                           │ (every append -> 128 MiB WAL)
                           ▼ (compacts every 2h)
                       Immutable 2h Blocks on Disk
                       [chunks (Gorilla XOR ~1.5 B/sample)
                        + postings index + meta.json]
                           │
                           └─► Remote Write 2.0 -> Mimir
```

- **WAL blind spot:** Replaying a 6 GiB Write-Ahead Log
  (WAL) after an OOMKill takes minutes with zero alerting.
  Always run **two identical Prometheus replicas** scraping
  the same targets (Alertmanager deduplicates via gossip).
- **Prometheus 3.x production defaults:**
  1. **Native UTF-8 names:** Directly stores OTel dotted
     names (`{"http.server.request.duration"}`), eliminating
     dot-to-underscore translation friction.
  2. **Native OTLP ingestion:** `--web.enable-otlp-receiver`
     ingests push metrics at `/api/v1/otlp/v1/metrics`.
  3. **Remote Write 2.0:** Interns label strings in a symbol
     table (cutting egress bandwidth up to ~50%) and carries
     native histograms, exemplars, and partial-write headers.
  4. **Native Histograms:** Single sparse exponential-bucket
     series (`upper(i) = (2^(2^-n))^i`; schema 8 ≈ 0.27%
     relative error vs ±60% classic interpolation error),
     enabled via `scrape_native_histograms: true`.

| Metric Type | Storage Shape | Safe Aggregations |
|---|---|---|
| **Counter** | 1 monotonic series | `rate()`, `increase()` |
| **Gauge** | 1 up/down series | `avg_over_time()`, `deriv()` |
| **Summary** | Precomputed quantiles | `_sum/_count` ONLY (dead end) |
| **Classic Hist** | `(#buckets + 2)` series | `histogram_quantile(sum by(le))` |
| **Native Hist** | 1 sparse exp. series | `histogram_quantile(sum(rate()))` |

**Never average pre-computed percentiles across pods:**
If Pod A serves 1,000 reqs at 100 ms (`p99=100 ms`) and Pod B
serves 990 at 100 ms + 10 at 5,000 ms (`p99=5,000 ms`), the
average of pod p99s is **2,550 ms** — while the true fleet
p99 (1,980th of 2,000 reqs) is **100 ms** (25× wrong!).
Summaries (`publishPercentiles`) cannot be aggregated across
pods; always use Native Histograms or classic histograms
with explicit `slo` buckets.

**PromQL traps & exact production fixes:**

```promql
# TRAP 1: rate() window < 4x scrape_interval returns empty
# FIX: Use >= 4x scrape_interval; never irate() in alerts!
sum by (service) (
  rate(http_requests_total{code=~"5.."}[5m]))

# TRAP 2: Aggregating away `le` breaks classic quantiles
# FIX: Always preserve `le` inside sum by (...)
histogram_quantile(0.99,
  sum by (le, service) (
    rate(http_req_seconds_bucket{outcome="SUCCESS"}[5m])))

# Native Histogram (Prom 3.x): no _bucket, no `le` needed!
histogram_quantile(0.99,
  sum by (service) (rate(http_req_duration_seconds[5m])))

# TRAP 3: Div-by-zero gives +Inf -> false 3 AM pages
# FIX: Guard ratios with a minimum traffic floor
(job:http_errors:rate5m / job:http_requests:rate5m) > 0.05
  and job:http_requests:rate5m > 1
```

- **`rate()` vs `irate()`:** `rate()` handles counter resets
  across the entire range and extrapolates smoothly. `irate()`
  only inspects the *last two samples* — useful for spiky
  graphs, catastrophic in alerts (ignores 95% of a 5m window).
- **Recording rules (`level:metric:operations`):** Precompute
  heavy fan-out expressions (e.g., `job:http_requests:rate5m`)
  so dashboards read O(1) series instead of scanning 100M+
  samples; unit-test alerts in CI with `promtool test rules`.

**High-cardinality explosion math & defense:**
Adding `merchant_id` (30,000 active/day) across 10 load-
balanced pods, 4 routes, 2 statuses, and Micrometer's default
73 classic histogram buckets (`73 + 2 = 75` series/combo):

```text
  30,000 x 10 x 4 x 2 = 2,400,000 combos/day
  x 75 buckets = 180,000,000 series -> instant OOM!
  (Single Prom walls at ~2M-5M series @ ~8 KiB RAM/series)
```

Defend at four layers: (1) template routes (`uri="NOT_FOUND"`
for 404 scanners), (2) `MeterFilter.maximumAllowableTags()`,
(3) `metric_relabel_configs` + `sample_limit` + `labeldrop`
on `pod_template_hash`, (4) inspect blocks with
`promtool tsdb analyze /prometheus` and
`topk(10, count by (__name__)({__name__=~".+"}))`.

| Scalable Store | Architecture | Best Fit |
|---|---|---|
| **Grafana Mimir** | Remote-write, S3, Kafka | Multi-tenant platform quotas |
| **Thanos** | Prom sidecar + S3 + 5m/1h | Existing Prom fleet + history |
| **VictoriaMetrics** | Single/cluster custom TSDB | Lowest RAM/CPU per series |

*(Run a HA pair of local Prometheus servers on NVMe if under
1M series — don't buy a distributed DB for a single-node job.)*

---

# Module 4: Logging at Scale, Distributed Tracing & Continuous Profiling

## 4.1 Logging at Scale

Unstructured prose logs force full-corpus regex scans
(`t_scan = Bytes / (scan_rate × workers)` — hours over 16 TB)
and decay silently when a developer edits a string. Declare
the schema at write time: emit **structured JSON** (aligned
with the OTel Log Data Model) carrying:
- **Stable `event.name`** (separate from human `message`) so
  `GROUP BY` and alerts survive prose edits.
- **`Resource` vs `Attributes` split:** Put process-constant
  fields (`service.name`, `k8s.pod.name`) in `Resource` so
  storage engines factor them out; per-request fields go in
  `Attributes`.
- **Three correlation IDs:** `trace_id`/`span_id` (distributed
  hop), `request_id` (edge support ticket), and domain ID
  (e.g., `order_id`, which survives sampled traces & retries).
- **One canonical log line** emitted in `finally{}` per
  request instead of 15 narrow lines; use **debug-on-trace**
  (Logback `TurboFilter` keyed on a propagated debug flag)
  instead of flipping global `DEBUG` in prod.

**The Synchronous Log Appender Latency Trap:**
Logging to `stdout` is crash-survivable, but containerd/CRI
splits lines >16 KiB into `P`/`F` fragments (configure agent
`multiline.parser: cri`), rotates at kubelet's 10 MiB × 5
default (~20 min buffer on busy pods), and feeds a 64 KiB
Linux pipe. If the log backend stalls:

```text
  Log backend 429s -> Agent mem buffer fills (5s default!)
        │
        ▼ (if synchronous appender / full stdout pipe)
  write(2) fd 1 blocks holding Logback OutputStream lock
        │
        ▼ (all 199 other Tomcat threads wait on same lock)
  200 HTTP threads BLOCKED -> 0 RPS -> Liveness CrashLoop!
```

Confirm at 03:00 with `jstack <pid> | grep -A5 writeBytes`
(1 `RUNNABLE` thread in `writeBytes` + 199 `BLOCKED` on
`LogbackLock`). **Mandatory fixes:**
- **Logback:** Wrap in `AsyncAppender` with
  `queueSize=16384`, `neverBlock=true` (switches `put()` to
  non-blocking `offer()`), and `DefaultShutdownHook`.
- **Log4j2:** Use LMAX Disruptor `AsyncLoggerContextSelector`
  with `log4j2.asyncQueueFullPolicy=Discard`, `JsonTemplateLayout`,
  and `locationInfoEnabled="false"` (stack walking costs
  1–10 µs/line!).
- **Agent disk buffers:** Size for hours, not 5-second RAM
  defaults: `t_survive = buffer_bytes / rate_bytes_per_sec`
  (10 GB node disk buffer at 1 MB/s ≈ 2.8 hours). Drop INFO
  before WARN/ERROR under overload; only compliance audit
  logs should ever block on a separate pipeline.

**Log shippers:** **Fluent Bit** (C, 40–80 MB RSS, tight
DaemonSet forwarding + DLQ), **Vector** (Rust, Adaptive
Request Concurrency, rich VRL transforms), or **OTel
Collector** (Go, unified 3-signal pipeline + OTTL field
allowlists & SHA-256 salted PII pseudonymization).

| Storage Engine | Indexing & Expansion | Query Strength & Cost |
|---|---|---|
| **Elasticsearch / OpenSearch** | Full inverted index (`logsdb` ~0.3× raw) | Fast needle search; high RAM & ingest CPU |
| **Grafana Loki** | Low-card labels only; S3 chunks (~0.14×) | ~5–10× cheaper storage; parallel scan on read |
| **ClickHouse** | Columnar ZSTD + skip indexes (~0.09×) | Best compression & fast ad-hoc SQL `GROUP BY` |

- **Loki cardinality trap:** Never put `user_id` or `trace_id`
  in Loki stream labels (creates millions of tiny streams
  and OOMs ingesters); put them in **Structured Metadata**
  (accelerated by bloom filters).
- **Retention tiering:** 96% of log queries hit data <7 days
  old. Keep 3–7 days hot, 30 days warm, and compact 1-year
  archives into 128–512 MB Parquet files on S3 Glacier (~68×
  cheaper than all-NVMe). Never derive SLO counters from
  sampled logs (use instrumented counters).

---

## 4.2 Distributed Tracing

Why healthy per-service dashboards still produce sick user
requests — **tail amplification** (*The Tail at Scale*):

```text
  P(request slow) = 1 - (1 - q)^N
  N = 40 downstream calls, q = 0.01 (each p99 looks fine!)
  -> P(checkout slow) = 1 - 0.99^40 = 33% of checkouts!
```

No per-service aggregate can attribute latency across hops
because aggregation erases per-request joins. A trace is an
emergent read-time join over spans sharing a `trace_id`,
where `SpanKind` (`CLIENT`/`SERVER`, `PRODUCER`/`CONSUMER`)
exposes **gap time** invisible to either service alone:

```text
  POST /checkout (SERVER, gateway)               4,214 ms
  ██████████████████████████████████████████████████████
   ├─ authz.Check (CLIENT gRPC)  12 ms
   │  █
   └─ POST /orders (CLIENT http)                 4,190 ms
      ·█████████████████████████████████████████████████
      └──── GAP: 3,940 ms (caller pool wait / LB) ────┐
      orders POST /orders (SERVER)          243 ms    │
                                            ███████◄──┘
       ├─ db SELECT items (CLIENT)  11 ms    █
       ├─ grpc inventory  (CLIENT)  88 ms     ███
       └─ kafka produce   (PRODUCER) 6 ms        █
```

- **Read Critical Path, not widest bar:** Compute `self_time`
  by subtracting the *union* (not sum!) of child intervals.
  Walk backwards from root end to find the **critical path**
  — parallel calls finishing inside another call's shadow
  contribute **0 ms** to total latency. Aggregate critical
  paths across 1,000 slow traces (Uber CRISP style) to know
  which service actually moves p99.
- **Rule out clock skew:** Bound inter-host skew using
  CLIENT/SERVER timestamps; disable Jaeger's cosmetic skew
  adjustment before running automated latency attribution.
- **Span & Broker discipline:** Span names must stay low-
  cardinality (`GET /orders/{id}`); high-cardinality fields
  (`tenant.id`, `cart.items`) go in span attributes (cap
  `OTEL_ATTRIBUTE_VALUE_LENGTH_LIMIT`!). For message brokers,
  use **parent within one latency budget, Link across latency
  budgets** — batch Kafka consumers call `setNoParent()` per
  record + `.addLink(producerCtx)` (watch the 128-link limit!)
  to avoid 4M-span "forever traces". Note: OTel deprecated
  the Span Events API in favor of trace-correlated logs.
- **Database visibility:** Pair parameterized `db.query.text`
  with **SQLCommenter** (`/*traceparent='...'*/`) to join
  spans to Postgres slow logs (avoid unique comments if using
  driver prepared-statement caches).

**Head-Based vs Tail-Based Sampling:**

| Dimension | Head Sampling (SDK) | Tail Sampling (Gateway) |
|---|---|---|
| Decision point | Span start (ingress) | After trace completes |
| Saves cost on | CPU + network + disk | Storage only |
| Rare 500s / p99 | Misses (`0.5%` @ 1/1k) | Keeps 100% errors/slow |
| Collector state | Stateless | Stateful RAM/disk buffer |

- **Production hybrid:** Head-sample knowably boring traffic
  (`/health` at 1/10k) or use **adaptive remote sampling**
  (`jaeger_remote` keeps rare endpoints at 100%), then route
  remaining spans through a stateless `loadbalancing`
  exporter (`routing_key: traceID`) to a stateful Gateway
  running `tail_sampling` (100% errors, 100% >p99 latency,
  1% baseline carrying OTEP 235 `ot=th:` for unbiased counts).
- **Sizing tail sampling:** Set `decision_wait (W)` above
  your longest client timeout so timeouts aren't decided
  prematurely. Memory is `R (spans/s) × W × 1–2 KiB/span`
  (or enable disk-backed `pebbletailstorage`, cutting Go heap
  ~65% for ~90% more CPU).
- **Backends:** **Grafana Tempo** (Kafka ingest + columnar
  Parquet on S3 + TraceQL + dedicated search columns; ~10×
  cheaper than ES) and **Jaeger v2** (native OTel Collector
  distro with adaptive sampling & ES/Cassandra/ClickHouse).

---

## 4.3 Continuous Profiling & eBPF Observability

When a trace hands you a 340 ms `SERVER` span with zero slow
child calls, tracing has hit its wall. Every latency
investigation starts from one identity:

```text
  wall_time = on_cpu + runq_wait + blocked
  blocked = socket_io + lock_wait + gc_pause + page_fault
```

If pod CPU is flat while p99 spikes, **88% of your latency
is off-CPU** — an on-CPU flame graph will waste your first
hour. Reach for **wall-clock** (`async-profiler -e wall`) or
thresholded **off-CPU** (`perf record --off-cpu --off-cpu-thresh 10`).

**Continuous profiling math (<1% CPU overhead):**
Instrumenting every method call distorts JIT inlining and
hangs hot loops. Periodic stack sampling has *constant* cost:
`overhead = f × cost_per_sample` (99 Hz × ~3 µs ≈ 0.03% CPU;
total agent cost stays **<1% CPU** including symbolization
and 15–60s flushes). Google-Wide Profiling (GWP) cuts fleet
cost below **0.01%** by sampling machines on a duty cycle.

- **Flame graph reading rules:** Width = cost, height = stack
  depth, x-axis = **alphabetical** (NOT time!). Scan the
  **top edge** for wide plateaus (active leaf functions like
  `Pattern.compile` in a loop); use inverted/icicle graphs
  for merged leaf hotspots (`String.equals`).
- **Sample-size discipline:** Relative error on any box is
  `1 / √c` (`c` = samples in that box → need `≥100` samples
  for ±10% accuracy). Always normalize comparisons to
  **CPU-seconds per request** before diffing deploys.
- **Trace-to-profile correlation:** One 340 ms span (38 ms
  on-CPU) yields only ~4 samples at 100 Hz — useless alone.
  Attach `trace_id`/`span_id` pprof labels on the local root
  span and **diff populations** (500 slow spans vs 500 fast
  spans on the same endpoint).

**Production profiling & JVM tooling:**
- **Continuous backends:** **Grafana Pyroscope** (v2 writes
  once to object storage with ~95% symbol deduplication),
  **Parca** (eBPF agent using precompiled `.eh_frame` unwind
  tables in BPF maps — profiles stripped binaries without
  8 KiB DWARF stack copies), and **OTel Profiles** (alpha
  OTLP signal with shared dictionaries, ~40% smaller than
  pprof).
- **JVM safepoint bias & fixes:** Classic JVMTI profilers
  pause threads at safepoints (which JIT elides in tight
  loops), systematically under-counting real CPU hotspots.
  Run **Java Flight Recorder (JFR)** always-on (`default`
  profile <1% CPU; JDK 25 adds JEP 509 CPU-time sampling and
  throttled `ObjectAllocationSample`), and attach
  **async-profiler** (signal-based + VMStructs walking; use
  `-e ctimer` when containers block `perf_event_open`,
  `-e alloc --live` for heap leaks, `-e wall` for latency).
  Always ship JVMs with `-XX:+PreserveFramePointer` and
  `-XX:+UnlockDiagnosticVMOptions -XX:+DebugNonSafepoints`
  (else inlined hotspots vanish into callers!).

**Zero-Instrumentation eBPF Observability:**
eBPF programs are statically verified by the Linux kernel,
JIT-compiled, and **aggregate in per-CPU maps inside the
kernel** (avoiding `strace`'s 100× context-switch penalty).
- **Cilium Hubble:** Zero-code L3/L4/L7 Kubernetes service
  flow maps, DNS latency, TCP resets, and network policy
  drops.
- **OpenTelemetry eBPF Instrumentation (OBI / Grafana Beyla):**
  Hooks socket syscalls and TLS uprobes (`SSL_write`) to emit
  instant RED metrics and wire-level spans for any language
  without code changes — an ideal **coverage floor** for
  legacy binaries, paired with SDKs for domain attributes
  (`merchant_plan`) and in-process trace propagation.
- For deep kernel mechanics (BPF verifier, maps, CO-RE,
  `bpftrace` one-liners, `perf`, and off-CPU flame graphs),
  see [OS Fundamentals Ch 14 & 18](../os-fundamentals/04-ebpf-and-kernel-bypass/14-ebpf-xdp-and-kernel-observability.md).

```bash
# Quick 03:00 JVM + Kernel triage (run on target node/pod)
asprof -d 30 -e wall -t -o flamegraph <pid> > wall.html
asprof -d 30 -e alloc --live -f live.html <pid>
cat /sys/fs/cgroup/cpu.stat   # check nr_throttled first!
```

---

# Module 5: SRE Core — SLOs, Error Budgets, Capacity, Incidents & Chaos

## 5.1 SLIs, SLOs & Error Budgets

A Service Level Indicator (SLI) measures user-perceived reliability as `SLI = good_events ÷ valid_events`. A Service Level Objective (SLO) sets the internal reliability target over a rolling window (prefer 28-day rolling for constant weekday mix), while a Service Level Agreement (SLA) is the external legal contract with penalties — always keep the internal SLO strictly tighter than the SLA (e.g., 99.95% SLO protecting a 99.9% SLA).

Measure SLIs at the **outermost layer you control** (edge/Envoy ingress), not just inside the app pod: if an ingress returns 503 because all pods are unready, app-side metrics see `0 ÷ 0` (`NaN`) and dashboards stay green while revenue stops. Count HTTP `429` rate-limit rejections and every client retry as valid events; exclude only health probes and announced maintenance. For latency SLIs, use an exact histogram bucket at the SLO boundary (`le="0.4"`) and exclude 5xx from the numerator (errors are fast!).

**Why 100% is the wrong target:** Every extra "nine" removes 90% of allowed failure and multiplies architecture cost (~10× jump to multi-region active-active). Reliability also obeys the **human-response floor**: `achievable ≈ 1 − (n × (T_detect + T_mitigate)) ÷ T_window`. With 2 incidents/month, hitting 99.99% (4.3 min/30d) requires `T_detect + T_mitigate ≤ 2.16 min` — faster than unlocking a laptop. Above 99.95%, humans are arithmetically disqualified from the failover path.

| SLO Target | Budget / 30d | Architecture Floor | Rel. Cost |
| :--- | :--- | :--- | :--- |
| 99.0% | 7 h 12 m | Single-AZ, office hours | 1× |
| 99.9% | 43 m 12 s | Multi-AZ, 24/7 paging | 1.5–2× |
| 99.95% | 21 m 36 s | Automated failover | 2–3× |
| 99.99% | 4 m 19 s | Multi-region, zero-touch | 4–10× |
| 99.999% | 25.9 s | Cell-based, N+2, formal | 10×+ |

Serial critical dependencies multiply: `A_serial = Π A_i`. Five 99.95% dependencies yield `0.9995^5 = 99.75%`, making a 99.9% SLO mathematically impossible until you move non-critical calls off the hot path (degrading a Quality SLI instead of Availability) or add redundant failover.

**Multi-Window, Multi-Burn-Rate (MWMBR) Alerting** replaces noisy static CPU/latency thresholds. Burn rate `b = observed_error_ratio ÷ (1 − SLO)` measures how fast you are draining the monthly budget (`b = 1` exhausts 30d in 30d; `b = 14.4` exhausts it in 50h). To alert after losing budget fraction `f` over window `W` of period `P`, set `b = f × P ÷ W`. Pairing a **long window** with a **short window** (`1/12` of long) via logical `AND` delivers both fast detection and fast reset after a fix:

```text
  Error %  Incident starts       Fixed
    ^         |                    |
1.44% - - - - + - - - - - - - - - -+- -  14.4x burn bar
    |        /|   Long win (1h)    |\
    |      /  |  governs DETECT    | \___
    |    /    |                    |     \___
    +--/------+--------------------+---------\--> time
       ^                           ^         ^
    Fires ~52s                Short (5m)   Long alone
    (total outage)            clears fast  stuck 1h!

  FIRE iff burn(long) > b  AND  burn(short) > b
```

| Burn Rate | Long / Short | Budget Used | Route |
| :--- | :--- | :--- | :--- |
| 14.4× | 1 h / 5 m | 2% | Page (SEV2) |
| 6× | 6 h / 30 m | 5% | Page (SEV2) |
| 3× | 1 d / 2 h | 10% | Ticket |
| 1× | 3 d / 6 h | 10% | Ticket |

Pair burn-rate alerts with an **Error Budget Policy** signed by Engineering and Product *while calm*: `> 50%` remaining = normal shipping; `< 25%` = caution/freeze-lite; `0%` = freeze feature launches and redirect ≥ 50% of sprint capacity to reliability work until budget recovers. Always backstop MWMBR with a budget-remaining ticket alert (`< 30%`) to catch ultra-slow leaks (`b ≈ 1.5`) and an `absent()` check on the denominator.

## 5.2 Capacity Planning, Load Testing & Load Shedding

Capacity is not "requests per second"; it is **at what offered load the binding resource crosses its latency knee** — and that resource is rarely CPU. **Little's Law** (`L = λ × W`) is exact for any stable system: average concurrency `L` equals arrival rate `λ` times mean time in system `W`, giving every bounded pool a hard throughput ceiling `λ_max = c ÷ S` (pool size `c` divided by service time `S`).

- **Worked sizing (Spring Boot + HikariCP):** At `λ = 2,000 req/s` with `12 ms` DB time per request, average active DB connections are `L = 2,000 × 0.012 = 24`. A default HikariCP pool of `c = 10` caps out at `10 ÷ 0.012 = 833 req/s` regardless of CPU headroom! Worse, 40 pods × 10 conns = 400 requested connections against PostgreSQL `max_connections = 100` turns pods 11–40 into pure arrival-rate amplifiers (fix via PgBouncer transaction pooling, fewer larger pods, and `hikaricp_connections_pending` alerts).

Queueing latency follows an asymmetric hockey stick: for an M/M/1 queue, `R = S ÷ (1 − ρ)` where utilisation `ρ = λ × S ÷ c`. Above `ρ > 0.7`, latency explodes (`ρ = 0.90 → 10×`, `ρ = 0.95 → 20×`). **Kingman's VUT equation** (`W_q ≈ S × ((Ca² + Cs²) ÷ 2) × (ρ ÷ (1 − ρ))`) proves that variability shifts the knee sharply left: bursty arrivals plus bimodal service times (2 ms cache hit vs 90 ms miss, or STW GC pauses) push a single-threaded shard's knee down to `ρ ≈ 0.22`. Meanwhile, the **Universal Scalability Law (USL)** (`C(N) = N ÷ (1 + α(N−1) + β·N(N−1))`) captures contention `α` and pairwise coherency `β` (hot DB rows, distributed locks, cache broadcasts): past `N_max = √((1−α) ÷ β)`, adding pods *reduces* total throughput.

Size headroom explicitly across four line items (composed, not blindly added): **Queueing** (below knee), **Failure** (`N ÷ (N−1)` → losing 1 of 3 AZs adds **+50%** load to survivors, capping per-AZ steady state at `66.7%` of knee), **Autoscaler lag** (~2–4 min for scrape + HPA + node + JVM warm-up), and **Forecast error** (`p95 ÷ p50`).

```text
  CLOSED-LOOP (JMeter default / naive k6 VUs):
    send -> wait -> think -> send
    (slow server throttles generator -> COORD. OMISSION)

  OPEN-LOOP (k6 ramping-arrival-rate / Gatling Open):
    fire every 1/lambda s regardless of in-flight load
    (exposes true knee, queuing & collapse!)

  Step Ramp:    Linear  |  KNEE  | Saturate | Collapse
  Throughput:    ////   |  ----  |  ------  |  \\\\
  p99 Latency:   ____   |  _/    |    /     |    |
                 ^         ^
              Warm up   SHIP ON THIS (not X_max!)
```

Run **open-loop** stepped ramps (k6 `ramping-arrival-rate`, Gatling `rampUsersPerSec`) with realistic Zipfian key distributions (avoiding 99% synthetic cache-hit lies), HPA disabled, and warm JVMs verified via flat compilation/GC rates. Watch `dropped_iterations == 0` so the generator never saturates silently.

**Graceful Degradation & Priority Load Shedding** beat over-provisioning for rare spikes. Shedding just 10% of low-priority requests at `ρ = 0.95` drops `ρ` to `0.855` — cutting the M/M/1 latency multiplier from **20× to 6.9×** for the 90% served. Shed cheaply at the ingress/edge (CoDel queue-sojourn or Envoy adaptive concurrency) before touching DB pools, propagate request criticality headers, never shed health probes, and pre-wire feature-flag degradation ladders (disable personalization/analytics, serve stale cache).

## 5.3 Incident Response, Postmortems, Chaos & Toil

An incident is a **coordination problem wearing a technical costume**. Track its five timestamps separately (`TTD` detect, `TTE` engage, `TTM` mitigate, `TTR` repair); users only suffer `t4 − t1` (impact start to mitigation). Never manage by mean MTTR — incident durations are heavily right-skewed so one 5-hour outage moves the mean by 60%. Report SEV counts, error-budget burned, and median/p90 of `t4 − t1`.

Adopt the **Incident Command System (ICS)** to protect human working memory (~4 chunks under stress):

```text
           +--------------------------------+
           | Incident Commander (IC)        |
           | Owns plan, severity, priorities|
           | RULE: IC NEVER TYPES COMMANDS! |
           +-------+---------------+--------+
                   |               |
        +----------+----+     +----+-------------+
        | Ops Lead      |     | Comms Lead       |
        | One voice to  |     | Status page +    |
        | prod; directs |     | execs every 30m  |
        | SMEs          |     | (+ Scribe log)   |
        +---------------+     +------------------+
```

- **Mitigate first, diagnose second:** Rolling back a bad release in 2 min vs diagnosing + forward-fixing in 55 min cuts customer harm by > 20×. Roughly 70% of outages follow a live change — make *"what changed in the last 90 min (deploys, config files, feature flags, DNS, IaC)?"* your pinned minute-one query. Reversibility sets the boundary: unilateral rollback/flag-kill/traffic-drain is allowed blind; destructive DB ops or async failover require a hypothesis and two pairs of eyes.
- **Break the silence loop:** Fixed comms cadence ending with *"Next update at HH:MM"* stops stakeholders from DMing responders.

**Blameless Postmortems** are a data-collection protocol, not kindness. Engineers disclose high-value human-context facts only when `benefit > P(blame) × personal_cost`: blaming someone silences the exact telemetry logs cannot capture. Record a **two-track timeline** (`SYS` system state vs `PPL` what responders actually saw) to defeat hindsight bias. Avoid single-branch 5-Whys and counterfactuals ("should have checked"): complex failures arise from multiple **contributing factors** and **latent conditions** aligning (e.g., `@Transactional` spanning an RPC + shared HikariCP readiness probe + unbudgeted retries). Every P0/P1 action item must have a named human owner, a verifiable Definition of Done, and a 90-day expiry rule.

**Chaos Engineering & Metastable Failure:** Chaos treats resilience mechanisms (timeouts, breakers, fallbacks, DR failover) as falsifiable claims. Follow four steps: (1) pick a user-facing steady-state SLI, (2) write a hypothesis *before* injecting, (3) enforce **3 independent abort layers** — a mandatory TTL dead-man switch on the fault itself (`spec.duration: "5m"`), an out-of-band metric halt (AWS FIS CloudWatch stop condition), and a 15-second human kill command — and (4) inject bounded faults (Chaos Mesh, LitmusChaos, AWS FIS) against a control group. Always test both `iptables -j DROP` (silent timeout/pool exhaustion) and `REJECT` (fast `ECONNREFUSED`), plus DNS/clock-skew/gray failures.

Chaos uniquely exposes **metastable failures** — outages where removing the trigger does *not* restore service because a sustaining feedback loop (retry amplification `L = (1+r)^d`, cache stampede, GC pressure) locks work per request at `W_1 > W_0` while offered load exceeds `C ÷ W_1`. Escape requires shedding traffic below `C ÷ W_1`. Break loops using fleet-wide retry budgets (Envoy/Gateway API), bounded queues with deadline checks, and Resilience4j circuit breakers configured with `TIME_BASED` windows, `slowCallRateThreshold`, and randomized retry jitter.

**Toil & Runbooks:** Toil is work that is simultaneously **Manual, Repetitive, Automatable, Tactical, No enduring value, and Scales `O(n)` with service growth**. Without a cap (`< 50%` SRE time), engineering capacity `E(n) = H − t × n` converges mathematically to zero as new services launch. Climb the automation ladder strictly in order (`Tribal → Documented → Scripted → Self-Service → Autonomous`) — or eliminate the failure in code (e.g., Spring Kafka `DeadLetterPublishingRecoverer` replacing manual poison-pill offset skips). Keep runbooks in Git next to code with CI freshness checks. Before enabling **auto-remediation**, compute break-even trigger precision `P* = K ÷ (G + K)`: restarting a stuck pod (`K = 0.1h, G = 0.25h`) needs `P* = 29%`, whereas failing over a database (`K = 24h, G = 2h`) needs `P* = 92.3%` — far above typical 40–70% alert precision! Always wrap remediators in rate limits, dwell-time hysteresis, circuit breakers, and a tested kill switch.

---

# Module 6: Internal Developer Platforms, Governance, FinOps & Java on K8s

## 6.1 Internal Developer Platforms (IDPs) & Team Topologies

Shipping one microservice from `git init` to production involves ~50 recurring decisions (CI, SBOM signing, probes, PDB, HPA, OTel, SLOs, IAM, cost tags) of which ~45 have one right answer for your org. An **Internal Developer Platform (IDP)** converts expert knowledge into machine-executed defaults via **Golden Paths (Paved Roads)**: opinionated, supported templates (via Backstage, Port, or CLI/Git workflows) that make the secure, observable, cost-optimized route the *easiest* path.

Run the platform as a **Product with non-captive users** — never an ivory-tower ticket queue (a human queue at `ρ = 0.88` explodes wait times via `Wq = (ρ ÷ (1−ρ)) × τ`). Build the **API contract before the portal UI**, dogfood your own golden path, and target **~80% coverage with clean, separately escapable off-ramps** (pushing coverage from 80% to 98% adds parameter bloat that taxes every common-case user). Mandate *invariants* (signed images, cost tags), never specific paths — and cut switching cost (`C_switch`) with automated migration PRs/codemods.

**Conway's Law** guarantees your architecture mirrors your communication graph. Use the **Inverse Conway Manoeuvre** and **Team Topologies** to cut cross-team handoffs (which crush flow efficiency `Σ work ÷ (Σ work + Σ wait)` to 5–15%) and bound extraneous cognitive load (`L_team ≤ 1.0`, 5–9 engineers/team):

```text
          +------------------------------------+
          | STREAM-ALIGNED TEAM (default ~90%) |
          | Owns value stream end-to-end       |
          +-----+-----------+------------+-----+
                |           |            |
     Facilitate |      XaaS |       XaaS |
                v           v            v
        +------------+ +----------+ +-------------+
        | ENABLING   | | PLATFORM | | COMPLICATED |
        | Time-boxed | | Self-svc | | SUBSYSTEM   |
        | coaching   | | APIs     | | Deep niche  |
        +------------+ +----------+ +-------------+
```

| Team Type | Owns | Mode | Success Signal |
| :--- | :--- | :--- | :--- |
| Stream-Aligned | Product slice | Consumes XaaS | Ships solo |
| Platform | Paved road API | X-as-a-Service | Voluntary pull |
| Enabling | Skill gap | Facilitating | Dissolves itself |
| Complicated-Sub | Specialist core | XaaS / Collab | Narrow clean API |

## 6.2 Policy-as-Code & Governance

Human PR review queues fail under load (`ρ → 1`) by turning into rubber stamps or getting bypassed. **Policy-as-Code** turns static compliance checks into pure functions (`(Input, Data) → Decision`) enforced across four layers whose blind spots are disjoint: `P(escape) = Π (1 − c_k × d_k)`. Combining CI checks (sees Terraform plans/Helm intent, bypassable via `kubectl`) with Admission control (sees fully defaulted/mutated API objects, non-retroactive) cuts escapes by ~5×; background runtime scans close the retroactive gap, and cloud Organization policies (AWS SCP/RCP, GCP Org Policy, Azure Policy) enforce irreversible guardrails outside cluster-admin reach.

| Engine | Language | Best Scope & Role |
| :--- | :--- | :--- |
| **Native VAP / MAP** | CEL (in-API) | Single-object K8s rules, 0ms hop |
| **Kyverno** (Graduated) | CEL (`v1`) | K8s validate/mutate/generate/reports |
| **OPA / Gatekeeper** | Rego (+ CEL) | Cross-domain CI, Terraform, K8s cache |
| **Conftest** | Rego | Shift-left CI linting (shared lib) |

Kubernetes native **Common Expression Language (CEL)** `ValidatingAdmissionPolicy` (VAP) and `MutatingAdmissionPolicy` (MAP) evaluate in-process inside `kube-apiserver` with zero webhook latency or availability risk (see [Kubernetes Masterclass](02-kubernetes-zero-to-production-masterclass.md)). Both Gatekeeper and Kyverno (which retired legacy YAML/JMESPath `ClusterPolicy` in favor of CEL `ValidatingPolicy` / `MutatingPolicy`) now compile compatible rules down to native VAP/MAP. Keep shared Rego rules in a pure library with thin Conftest + Gatekeeper shims so CI and admission never diverge.

Roll out every policy via **Audit → Warn → Enforce**, flipping only when measured `would-have-denied` drops near zero and violation counts trend down. Require every policy exception to carry an explicit **TTL (`expiresOn ≤ 90d`)**: without expiry, exceptions grow unbounded (`N = λ × t`); with TTL, Little's Law bounds them at `N = λ × T`.

## 6.3 FinOps & Cloud Cost Engineering

A monthly cloud invoice is unactionable; **unit economics** turns money into an engineering metric with an owner (`cost per 1k requests`, `per tenant-month`, or `per 1M LLM tokens`). Factor compute unit cost into four multiplicative levers:

`C_req = p_eff × (1 ÷ η_pack) × (1 ÷ η_alloc) × w`

where `p_eff` is effective rate (commitments/Spot/Graviton), `η_pack` is node bin-packing (`requested ÷ allocatable`), `η_alloc` is pod allocation efficiency (`used ÷ requested`), and `w` is CPU work per request (code/profiling). Follow **Inform** (FOCUS exports, OpenCost `max(req, use)` allocation, ≥ 90% spend-weighted tags, Shapley shared-cost split = equal fixed + proportional variable; start with showback before chargeback) → **Optimize** → **Operate** (budget alerts, CI cardinality/cost diffs).

**The Big 5 Cloud Cost Leaks & Fixes:**

| # | Cost Leak | Root Cause | Concrete Fix |
| :--- | :--- | :--- | :--- |
| 1 | **Idle/Oversized Pods** | Mean K8s CPU ≈ 8%; 24/7 dev | VPA (`P90` CPU, `Max×1.25` RAM), Karpenter consolidation, non-prod scale-to-0 |
| 2 | **Storage Orphans** | Unattached EBS, `gp2`, tiny S3 | Migrate `gp2→gp3`, DLM snapshots, compact to 128 MiB before Glacier, abort MPUs |
| 3 | **Cross-AZ & NAT Egress** | S3 via NAT ($0.135/GB); 67% cross-AZ | S3 Gateway VPC Endpoint ($0); Service `trafficDistribution: PreferSameZone` |
| 4 | **Observability Bloat** | Multiplicative label cardinality (`card_a × card_b`) | OTel Collector drop/filter, tail sampling traces, object-store grep logs |
| 5 | **On-Demand Compute** | Missing SPs/Spot/Arm; 5% GPU util | Commit baseline (`d`-quantile), Spot elastic middle, Graviton (−20%), vLLM batching |

For autoscaling, Karpenter consolidation, and HPA/KEDA configuration details, see [Kubernetes Masterclass](02-kubernetes-zero-to-production-masterclass.md). Remember the **commitment portfolio rule**: buy laddered Compute Savings Plans to the `d`-th quantile of your hourly load curve (newsvendor optimum), cover the elastic middle with diversified Spot pools, and leave spiky peaks on On-Demand.

## 6.4 Production Java & Spring Boot on Kubernetes

Every Java-on-Kubernetes outage stems from a mismatch between the JVM's startup ergonomics (frozen at `t = 0`), Linux cgroup v2 continuous enforcement, and Kubernetes pod lifecycle timing.

**Container-Aware Memory Sizing:** The kernel OOM-kills (`exit 137`) on **total container RSS**, not Java heap (`-Xmx`). Total RSS equals `Heap + Metaspace + CodeCache (~60–240 MB) + (Threads × 1 MB) + GC structures + Direct/NIO Buffers + glibc malloc arenas`. Because `MaxDirectMemorySize` defaults to `MaxHeapSize` and glibc allocates up to `8 × cores` arenas (see [OS Fundamentals Ch 04](../os-fundamentals/01-hardware-and-memory/04-allocators-fragmentation-and-numa.md)), a blind `-XX:MaxRAMPercentage=75` on a 1–2 GiB pod OOMKills while heap dashboards read 40% used! Size dynamically by container limit (`45–50%` at 1 GiB, `60–65%` at 2 GiB, `70–75%` at 4 GiB+), explicitly bound `-XX:MaxDirectMemorySize` and `-XX:MaxMetaspaceSize`, set `MALLOC_ARENA_MAX=2`, and enable `-XX:+ExitOnOutOfMemoryError`. Debug native vs heap leaks live via:

```bash
# Separate native leaks from Java heap inside a pod
kubectl exec deploy/orders -- \
  jcmd 1 VM.native_memory summary
# PromQL: container_memory_working_set_bytes
#         - jvm_memory_committed_bytes{area="heap"}
```

**CPU Throttling Cliffs & GC Selection:** Under Linux cgroup v2 `cpu.max` quotas (see [OS Fundamentals Ch 07](../os-fundamentals/02-kernel-and-concurrency/07-scheduling-eevdf-cgroups-and-isolation.md)), bursty JVM GC and JIT compiler threads burn a 100 ms quota slice in milliseconds and stall every thread for the rest of the period — stretching a 40 ms young GC into a 600 ms STW pause while CPU dashboards read 5%! **Drop `limits.cpu`**, set honest `requests.cpu`, and pin `-XX:ActiveProcessorCount=N` to `ceil(requests.cpu)` (preventing a limitless pod on a 64-core node from spawning 43 GC threads and 64 Virtual Thread carriers). Always pick GC explicitly (`-XX:+UseG1GC` for 1–8 GiB, Generational ZGC `-XX:+UseZGC` for sub-ms pauses on ≥ 4 cores with no CPU limit) — a 1-core limit silently downgrades HotSpot to single-threaded `SerialGC`!

**Cold-Start & Footprint Acceleration:**
- **Project Leyden AOT Cache (JDK 25 LTS / JDK 26+):** Ahead-of-Time class loading, linking, and method profiling (JEPs 483/514/515, plus JEP 516 GC-agnostic AOT object caching in JDK 26) cut Spring Boot cold starts ~40–50% and speed JIT warmup with zero code changes (`-XX:AOTCacheOutput=app.aot` during image build → `-XX:AOTCache=app.aot` at runtime).
- **Compact Object Headers (JDK 27 default, JEP 534; opt-in JDK 25 JEP 519):** Shrinks HotSpot headers from 12 → 8 bytes, cutting heap footprint 10–20% automatically.
- **Virtual Threads (JEP 491):** Unpinned `synchronized` blocks eliminate carrier-thread pinning; remember virtual threads shift bottlenecks from Tomcat threads straight into HikariCP.
- **GraalVM Native Image / CRaC:** Use Native Image (30–50 ms startup, 3–5× lower RSS, no `-javaagent`) or CRaC snapshots for scale-to-zero KEDA/serverless workloads; keep JVM + AOT Cache for steady high-throughput services.

**Zero-Downtime Shutdown Sequence:** Pod deletion runs `SIGTERM` and EndpointSlice/kube-proxy/ingress removal **in parallel**. Without a `preStop` delay, traffic hits a dying JVM and emits 502s on every deploy. Always use exec-form `ENTRYPOINT ["java", ...]` so `sh` never swallows `SIGTERM`:

```text
  t=0  Pod Terminating (TWO PARALLEL PATHS!)
       |                              |
       v Path A (kubelet)             v Path B (Network)
  preStop sleep (8-10s)          EndpointSlice removes pod
       |                              |
       v                         kube-proxy / Envoy / ALB
  SIGTERM -> PID 1 (JVM)         stop routing new traffic
       |                              |
       v (Spring Boot graceful)       +--> traffic = 0
  Stop accepting new reqs
  Drain in-flight (<= 20s) -> Flush Kafka/DB -> Exit 0

  Budget: terminationGracePeriodSeconds >=
          preStop + shutdown_timeout + hooks + margin
```

**Probe Separation:** Run Actuator on a dedicated non-ingress port (`management.server.port=8081`) so traffic spikes never starve probes, and split all three cleanly:
- **`startupProbe`:** Shields slow JVM boot (`failureThreshold × period ≈ 3 × p99_startup`); disables liveness/readiness until context refresh completes.
- **`readinessProbe` (`/actuator/health/readiness`):** Reversible traffic gate; fails fast (~10 s) to drain traffic on overload or shutdown.
- **`livenessProbe` (`/actuator/health/liveness`):** Irreversible restart trigger; set `timeoutSeconds ≥ 5` (above worst GC pause) and check `livenessState` ONLY — **never put DB, Redis, or downstream checks in Liveness**, or a brief DB blip triggers a fleet-wide restart storm.

## 6.5 60-Second Platform & SRE Cheat Sheet

1. **K8s & Scheduling:** `etcd` Raft + watch-driven controllers; protect latency with `requests`, `PodDisruptionBudgets`, `topologySpreadConstraints`, and Karpenter consolidation (drop `limits.cpu` on latency-sensitive apps).
2. **IaC & GitOps:** Pin immutable digests, separate Terraform state by blast radius, and reconcile clusters declaratively via Argo CD/Flux with automated canary analysis and instant rollback.
3. **Observability:** Instrument once with OpenTelemetry; combine RED/USE metrics, structured JSON logs with `trace_id`, tail-sampled traces, and continuous eBPF profiling while guarding label cardinality (`Π |values|`).
4. **SLOs & Alerting:** Measure SLIs at the edge (`good ÷ valid`), never target 100%, replace static thresholds with MWMBR alerts (`14.4×` 1h/5m page), and enforce pre-signed error-budget policies.
5. **Capacity & Chaos:** Size pools with Little's Law (`λ_max = c ÷ S`), test open-loop ramps to find the knee (`ρ < 0.7`), shed load early, and run TTL-bounded chaos experiments to catch metastable retry loops.
6. **Incidents & Toil:** Use ICS (IC never types!), mitigate/rollback before diagnosing, write two-track blameless postmortems, cap toil `< 50%`, and gate auto-remediation on precision `P* = K ÷ (G + K)`.
7. **IDP & Governance:** Build 80%-coverage Golden Paths with clean off-ramps aligned to Stream-Aligned teams; enforce shift-left Policy-as-Code (Conftest + Kyverno/VAP CEL) via Audit → Warn → Enforce with expiring TTL exceptions.
8. **FinOps & Java on K8s:** Optimize unit cost (`p_eff × packing × alloc × work`), plug Cross-AZ/NAT/idle/observability leaks, and run JDK 25–27 with Leyden AOT Cache, Compact Headers, cgroup-aware `MaxRAMPercentage`, `preStop` graceful shutdown, and DB-free Liveness probes.

---

**Index:** [Reading Docs](README.md) | **Related:** [Kubernetes Masterclass](02-kubernetes-zero-to-production-masterclass.md) · [OS Fundamentals](../os-fundamentals/README.md) · [Security Masterclass](05-security-engineering-masterclass.md)
