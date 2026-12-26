# 0-to-100-eng

> **An open, mobile-friendly software engineering study hub** — System Design (HLD), Low-Level Design (LLD) & Concurrency, DSA / LeetCode, and deep-dive technical reading docs.

Built for crisp reading on both **desktop browsers** and the **GitHub mobile app**: every guide follows a cohesive engineering narrative with compact plain-text ASCII diagrams (`<= 78` chars wide), concrete back-of-the-envelope math, schemas, trade-off matrices, failure playbooks, and 30-second cheat sheets.

---

## Tracks Overview

| Track | Entry Point | Progress | Focus |
| :--- | :--- | :---: | :--- |
| **System Design (HLD + LLD)** | [`system-design/`](system-design/README.md) | **105 / 105** ✅ | Complete 105-guide staff-level interview library across 10 domains + Company Focus Index |
| **LLM Engineering (2026)** | [`llm-engineering/`](llm-engineering/README.md) | **44 / 44** ✅ | Mobile-friendly 0-to-100 LLM handbook: Foundations, MoE/MLA, FP4, GRPO, Blackwell/vLLM/SGLang, Agents & Safety |
| **Low-Level Design (LLD)** | [`lld/`](lld/README.md) | **10 / 10** ✅ | Class diagrams, design patterns, thread-safe concurrency primitives & production Java skeletons |
| **Reading Docs & Notes** | [`reading-docs/`](reading-docs/README.md) | **2 Masterclasses** | Course-replacing deep-dive handbooks (Data Engineering/PySpark & Kubernetes) |
| **DSA & LeetCode** | [`dsa-leetcode/`](dsa-leetcode/README.md) | Coming Soon | Algorithm pattern playbooks, complexity trade-offs & clean templates |

---

## Repository Map

```text
0-to-100-eng/
├── system-design/
│   ├── README.md                                  # Full 105-guide index
│   ├── 01-fintech-banking-trading-payments/       # Guides 01-16  (16/16)
│   ├── 02-data-platforms-lakehouse-streaming/     # Guides 17-26  (10/10)
│   ├── 03-backup-security-storage-infra/          # Guides 27-35  (9/9)
│   ├── 04-multi-tenant-saas-enterprise/           # Guides 36-44  (9/9)
│   ├── 05-ecommerce-retail-inventory-logistics/   # Guides 45-54  (10/10)
│   ├── 06-realtime-collaboration-media-streaming/ # Guides 55-62  (8/8)
│   ├── 07-messaging-social-search-geospatial/     # Guides 63-73  (11/11)
│   ├── 08-core-distributed-systems/               # Guides 74-83  (10/10)
│   ├── 09-ai-llm-rag-agentic-systems/             # Guides 84-95  (12/12)
│   └── 10-lld-and-concurrency/                    # Guides 96-105 (10/10)
├── lld/
│   └── README.md                                  # Curated LLD quick-index
├── llm-engineering/
│   ├── README.md                                  # Full 44-chapter 2026 LLM index
│   ├── 01-foundations/                            # Chapters 01-05 (5/5)
│   ├── 02-modern-architectures/                   # Chapters 06-11 (6/6)
│   ├── 03-pretraining-and-finetuning/             # Chapters 12-17 (6/6)
│   ├── 04-alignment-and-reasoning/                # Chapters 18-22 (5/5)
│   ├── 05-gpu-systems-and-parallelism/            # Chapters 23-26 (4/4)
│   ├── 06-inference-and-serving/                  # Chapters 27-30 (4/4)
│   ├── 07-rag-agents-and-context-engineering/     # Chapters 31-35 (5/5)
│   ├── 08-diffusion-vision-and-world-models/      # Chapters 36-39 (4/4)
│   ├── 09-deep-rl-foundations/                    # Chapters 40-42 (3/3)
│   └── 10-interpretability-and-safety/            # Chapters 43-44 (2/2)
├── reading-docs/
│   ├── README.md                                  # Reading docs index
│   ├── 01-data-engineering-pyspark-...md          # Data Eng Masterclass
│   └── 02-kubernetes-zero-to-production-...md     # Kubernetes Masterclass
└── dsa-leetcode/                                  # Upcoming DSA track
```

---

## System Design & LLD Roadmap (`105 / 105` — 100% ✅)

Browse every individual problem statement and the **Company Focus Quick-Index** in [`system-design/README.md`](system-design/README.md).

| # | Domain | Guides | Done | Browse |
| :---: | :--- | :---: | :---: | :--- |
| 01 | **FinTech, Banking, Trading & Payments** | `01–16` | **16 / 16** ✅ | [Index](system-design/README.md#1-fintech-banking-trading--payments) · [Folder](system-design/01-fintech-banking-trading-payments) |
| 02 | **Data Platforms, Lakehouse, Streaming & Big Data** | `17–26` | **10 / 10** ✅ | [Index](system-design/README.md#2-data-platforms-lakehouse-streaming--big-data-infrastructure) · [Folder](system-design/02-data-platforms-lakehouse-streaming) |
| 03 | **Backup, Security, Storage & Core Infrastructure** | `27–35` | **9 / 9** ✅ | [Index](system-design/README.md#3-backup-security-storage--core-infrastructure) · [Folder](system-design/03-backup-security-storage-infra) |
| 04 | **Multi-Tenant SaaS, Enterprise Platforms & Workflows** | `36–44` | **9 / 9** ✅ | [Index](system-design/README.md#4-multi-tenant-saas-enterprise-platforms--cloud-workflows) · [Folder](system-design/04-multi-tenant-saas-enterprise) |
| 05 | **E-Commerce, Retail, Inventory & Logistics** | `45–54` | **10 / 10** ✅ | [Index](system-design/README.md#5-e-commerce-retail-inventory--logistics) · [Folder](system-design/05-ecommerce-retail-inventory-logistics) |
| 06 | **Real-Time Collaboration, Creative Assets & Media** | `55–62` | **8 / 8** ✅ | [Index](system-design/README.md#6-real-time-collaboration-creative-assets--media-streaming) · [Folder](system-design/06-realtime-collaboration-media-streaming) |
| 07 | **Messaging, Social Feeds, Search & Geospatial** | `63–73` | **11 / 11** ✅ | [Index](system-design/README.md#7-messaging-social-feeds-search--geospatial-systems) · [Folder](system-design/07-messaging-social-search-geospatial) |
| 08 | **Core Distributed Systems Building Blocks** | `74–83` | **10 / 10** ✅ | [Index](system-design/README.md#8-core-distributed-systems-building-blocks) · [Folder](system-design/08-core-distributed-systems) |
| 09 | **Modern AI, LLM, RAG & Agentic Systems (2025–2026)** | `84–95` | **12 / 12** ✅ | [Index](system-design/README.md#9-modern-ai-llm-rag--agentic-systems-20252026) · [Folder](system-design/09-ai-llm-rag-agentic-systems) |
| 10 | **High-Frequency LLD & Concurrency Systems** | `96–105` | **10 / 10** ✅ | [Index](system-design/README.md#10-high-frequency-low-level-design-lld--concurrency-systems) · [Folder](system-design/10-lld-and-concurrency) |

---

## LLM Engineering Handbook (`44 / 44` — 100% ✅, 2026 Edition)

Browse every chapter and goal-based reading path in [`llm-engineering/README.md`](llm-engineering/README.md). Zero raw LaTeX — engineered for crisp single-flow reading on GitHub Mobile and Desktop.

| # | Track | Chapters | Done | Folder |
| :---: | :--- | :---: | :---: | :--- |
| 01 | **Foundations** (Tokens, Attention, Transformer, RoPE, Backprop) | `01–05` | **5 / 5** ✅ | [Browse](llm-engineering/01-foundations) |
| 02 | **Modern Architectures** (GQA/MLA, SwiGLU, MoE, Sparse/Hybrid, Omni) | `06–11` | **6 / 6** ✅ | [Browse](llm-engineering/02-modern-architectures) |
| 03 | **Pretraining & Fine-Tuning** (Data, Muon, FP8/FP4, PTQ, LoRA, FSDP2) | `12–17` | **6 / 6** ✅ | [Browse](llm-engineering/03-pretraining-and-finetuning) |
| 04 | **Alignment & Reasoning** (RLHF/PPO, DPO, Test-Time Compute, GRPO/DAPO, Agentic RL) | `18–22` | **5 / 5** ✅ | [Browse](llm-engineering/04-alignment-and-reasoning) |
| 05 | **GPU Systems & Parallelism** (Hopper→Rubin, Triton/FA-4, 5D/Wide-EP, Economics) | `23–26` | **4 / 4** ✅ | [Browse](llm-engineering/05-gpu-systems-and-parallelism) |
| 06 | **Inference & Serving** (PagedAttention, RadixAttention, P/D Disagg, EAGLE-3/dLLMs) | `27–30` | **4 / 4** ✅ | [Browse](llm-engineering/06-inference-and-serving) |
| 07 | **RAG, Agents & Context Engineering** (Hybrid/ColBERT, Harnesses, Memory, MCP/A2A, Evals) | `31–35` | **5 / 5** ✅ | [Browse](llm-engineering/07-rag-agents-and-context-engineering) |
| 08 | **Diffusion, Vision & World Models** (Diffusion, Flow Matching, DiT/MMDiT, Video/Genie) | `36–39` | **4 / 4** ✅ | [Browse](llm-engineering/08-diffusion-vision-and-world-models) |
| 09 | **Deep RL Foundations** (MDPs/PG, Actor-Critic/PPO/SAC, Offline RL & Exploration) | `40–42` | **3 / 3** ✅ | [Browse](llm-engineering/09-deep-rl-foundations) |
| 10 | **Interpretability & Safety** (SAEs/Attribution Graphs, Alignment & Agentic Security) | `43–44` | **2 / 2** ✅ | [Browse](llm-engineering/10-interpretability-and-safety) |

---

## Featured Reading Docs (`reading-docs/`)

- [01. Distributed Data Engineering, PySpark, Hadoop, Iceberg & Talend Migrations](reading-docs/01-data-engineering-pyspark-hadoop-iceberg-talend-masterclass.md) — PySpark internals, HDFS/YARN, Hive vs. Iceberg V3, Talend-to-PySpark migrations, Databricks vs. Snowflake, Airflow 3.0 / dbt / Flink.
- [02. Kubernetes Zero-to-Production Masterclass](reading-docs/02-kubernetes-zero-to-production-masterclass.md) — Complete course-replacing handbook with 17 ASCII diagrams covering Control Plane/etcd, Workloads & Lifecycle, eBPF/Cilium & Gateway API, Istio Ambient Mesh, Helm v4 & Argo CD GitOps, Karpenter/KEDA, RBAC/Supply-Chain Security, K8s v1.32–v1.38 releases & AI/GPU workloads (DRA, Kueue, LWS).

---

## How Each System Design Guide Is Structured

1. **Problem Overview & Core Architectural Tensions** — what makes the system hard at scale
2. **Requirements & SLOs** — functional scope, latency/availability targets, and intentional exclusions
3. **Back-of-the-Envelope Estimations** — math tied directly to architectural choices *(replaced by Core Entities & Class Diagrams in LLD guides)*
4. **Core Entities & Data Model** — storage engine selection, sharding keys, and concrete schemas
5. **API & Protocol Contracts** — REST/gRPC/binary/event interfaces with idempotency semantics
6. **High-Level Design (HLD)** — ASCII architecture diagram + numbered write/read walkthroughs
7. **Deep Dives & Trade-Off Matrices** — 4–5 hardest bottlenecks compared cleanly with chosen designs
8. **Failure Modes, Resiliency & Day-2 Ops** — outages, bulkheads, observability, security & compliance *(plus clean thread-safe Java skeletons in LLD guides)*
9. **Interviewer Curveballs** — 6 sharp follow-up questions with crisp answers
10. **30-Second Quick-Recall Cheat Sheet** — high-signal table for fast pre-interview revision
