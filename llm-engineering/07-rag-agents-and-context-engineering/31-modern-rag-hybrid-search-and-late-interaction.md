[← LLM Engineering Index](../README.md) · Chapter 31 of 44 · Track: RAG, Agents & Context Engineering

# 31. Modern RAG, Hybrid Search, ColBERT & GraphRAG

> **Modern RAG is not "stuff cosine top-5 into a prompt." It is a classic multi-stage search engine—contextual indexing, hybrid recall, rank fusion, and neural reranking—upgraded with an agentic query planner.**

---

## 1. The Engineering Problem

Track 06 made inference fast and cheap through paged KV caches, prefix caching, disaggregation, and speculative decoding. Speed is useless if the model answers from stale weights or hallucinates private company facts. Track 07 solves the other half of production AI: **putting the exact right grounded tokens into the context window at query time**.

Every team starts with **Naive RAG**: slice documents into fixed 512-token chunks, embed with a single bi-encoder, run cosine top-5 against a vector database, and paste the hits into a prompt. That prototype looks impressive on 20 clean blog posts and fails systematically on real enterprise corpora:

- **Exact identifiers vanish:** Dense bi-encoders compress passages into smooth semantic averages. Queries containing `ERR_CONNECTION_RESET`, `SKU-9042-B`, `JIRA-4821`, or an internal RPC name retrieve vaguely related prose while missing the literal string.
- **Chunking amputates context:** Splitting a 40-page SEC filing or incident runbook into isolated 512-token windows produces orphans like *"It dropped 14% after the failover."* Without the document title, section heading, or antecedent noun, neither the embedder nor the LLM knows what *"It"* refers to.
- **Multi-hop and global queries fail structurally:** Top-5 similarity can fetch one local fact, not synthesize themes across 10,000 incident postmortems or connect Entity A in Doc 1 to Root Cause B in Doc 5.
- **Permissions leak or collapse recall:** A bare vector index has no concept of Google Drive ACLs, private Slack channels, or nested RBAC groups. Enforcing permissions carelessly either leaks restricted tokens or returns zero results.

For the full multi-tenant distributed systems blueprint—Zanzibar ReBAC tuples, tenant sharding, and `< 1.5s` TTFT budgets—pair this chapter with [85. Permission-Aware Enterprise RAG Knowledge Search](../../system-design/09-ai-llm-rag-agentic-systems/85-permission-aware-enterprise-rag-knowledge-search.md). Here we dissect the **retrieval algorithms and 2025–2026 model stack** that make recall actually work.

---

## 2. The Mental Model in One Picture

Think of modern retrieval as a **classic search and recommendation funnel**: cheap, high-recall candidate generators run in parallel, rank fusion reconciles incompatible scores, a neural reranker sharpens precision, and an agent loop iterates when one pass falls short.

```text
  OFFLINE INDEXING (Context-Preserving)
  ===================================================================
  Raw Docs -> Layout/AST Parse -> Contextual Prefix / Late Chunking
                                       |
              +-----------------------+-----------------------+
              v                       v                       v
    [Dense Vector Index]    [BM25 / SPLADE Index]    [Multi-Vec / KG]
    (HNSW/DiskANN + BQ)     (Exact lexical terms)    (ColBERT/Graph)

  ONLINE RETRIEVAL FUNNEL (Per Query)
  ===================================================================
  User Query -> [Agentic Query Planner / Rewrite / Tool Router]
                       |
         (Pre-Filter: tenant_id + ACL / ReBAC security scope)
                       |
       +---------------+---------------+---------------+
       v               v               v               v
   Dense ANN       BM25/SPLADE     ColBERT/ColPali   Graph / Grep
   (Top-100)        (Top-100)       (Token MaxSim)   (Multi-hop)
       |               |               |               |
       +---------------+---------------+               |
                       v                               |
        [Reciprocal Rank Fusion (RRF, k=60)]           |
                       |  (Top-50 candidates)          |
                       v                               |
        [Cross-Encoder / Generative Reranker]          |
                       |  (Top-5 to Top-10)            |
                       +---------------+---------------+
                                       v
        [Parent-Section Expand + Grounded LLM Generation]
                       |
         (Missing evidence? -> Agent refines query & loops)
```

Read the funnel left-to-right by optimization objective: **Stage 1 maximizes Recall** (never miss the right evidence across millions of chunks), **Stage 2 maximizes Precision** (push the exact passages into the top 5 slots), and **Stage 3 adds Agency** (issue follow-up searches when initial evidence is partial).

---

## 3. How It Actually Works

### 3.1 Pillar 1 — Ingestion, Contextual Retrieval & Late Chunking

Bad chunking sets a hard ceiling on RAG accuracy before a single query executes. Production ingestion replaces fixed-window slicing with three complementary techniques:

- **Structure- and AST-aware chunking:** Split Markdown along heading hierarchies, source code along Tree-sitter AST nodes (functions, classes, methods), and preserve tables as atomic units with repeated headers. Pair this with **small-to-big (parent-child) retrieval**: index tight 200–300 token child chunks for sharp embedding similarity, then swap each winning child for its surrounding 1,000-token parent section before LLM generation.
- **Contextual Retrieval (Anthropic):** Before embedding *and* before BM25 indexing, prompt a fast LLM with the full document plus each chunk to prepend a 50–100 token situating summary (e.g., *"From Acme Q3 2025 earnings filing, Cloud Infra section, discussing gross margin..."*). Because the full document stays identical across every chunk, **Prompt Caching** reuses the document's KV prefix, keeping one-time indexing to fractions of a cent per document. Critically, prepending the summary boosts **both** dense vectors and **Contextual BM25** (now lexical search hits `"Acme Q3 2025"` even if the raw paragraph only said `"the quarter"`). Anthropic reported **49% fewer top-20 retrieval failures** with Contextual Embeddings + Contextual BM25, rising to **67% fewer failures** once paired with a reranker.
- **Late Chunking (Jina AI & Contextual Embedders):** Instead of paying an LLM to write summaries, run the *entire* document (`8K–32K+` tokens) through a long-context embedding Transformer first. Every token attends globally across the document—binding pronouns (`"it"`, `"the service"`) to their real entities—and you slice and mean-pool per-chunk vectors *after* the Transformer layers. Models like `voyage-context-3` and `voyage-context-4` expose this document-aware chunk encoding natively via API.

```text
  RAW CHUNK (Fails Both Dense & BM25 on "Acme Q3 Cloud Margin")
  "Operating margin improved 280 bps sequentially to 31.4% after
   migrating inference clusters off legacy instances."

  CONTEXTUAL CHUNK (Anthropic Contextual Retrieval Prefix)
  "[Context: Acme Corp Q3 2025 10-Q, Cloud Infrastructure segment,
   explaining gross and operating margin gains.] Operating margin
   improved 280 bps sequentially to 31.4% after migrating..."

  LATE CHUNKING (Global Attention First, Pool Second)
  [Full Doc (8K tok)] -> Long-Context Encoder -> Token Hidden States
                                                      |
                            slice spans & mean-pool --+-> Vec 1..N
                            (Vec 4 inherits "Acme Q3 Cloud Margin"!)
```

| Strategy | Preserves Global Context? | Extra Ingest Cost | Best Used For |
| :--- | :--- | :--- | :--- |
| **Fixed 512-tok** | No | Minimal | Throwaway prototypes only |
| **AST / Structure + Parent-Child** | Local headers | Minimal | Codebases, Markdown, docs |
| **Contextual Retrieval** | Explicit summary (Dense+BM25) | Low w/ prompt cache | High-value enterprise wikis |
| **Late Chunking** | Implicit attention (Dense) | Zero LLM calls | Large corpora (`≤ 32K` docs) |

### 3.2 Pillar 2 — Hybrid Search (Dense + BM25 + SPLADE) & RRF

No single index handles both conceptual paraphrases and exact identifiers. Production search runs dense and sparse channels in parallel, compresses vectors aggressively, and fuses ranks without fragile score scaling.

**1. Dense Semantic Recall, ANN & Quantization:** Bi-encoders map query `q` and chunk `d` independently into normalized vectors so similarity becomes dot-product Approximate Nearest Neighbor (ANN) search:
- **Index topologies:** **HNSW** builds an in-memory multi-layer small-world graph (`~O(log N)` hops, `98%+` recall, RAM-heavy). **DiskANN** builds an SSD-friendly graph (`Vamana`) for billion-scale corpora without pinning every float in RAM. **IVF-PQ** clusters vectors into centroids and compresses sub-vectors into 1-byte codes for static mega-indexes.
- **Matryoshka Representation Learning (MRL):** Modern embedders pack coarse semantics into the leading dimensions. Truncating `4096 → 512` dims cuts RAM and latency `8×` while retaining `~98%` of retrieval quality.
- **Binary Quantization (BQ / RaBitQ / BBQ):** Quantizing each `FP32` dimension to 1 bit cuts vector memory **32×** (`96%` RAM savings) and scores via hardware `XOR + POPCNT` Hamming distance. Engines oversample `4×–10×` binary hits and rescore the tiny shortlist from NVMe full-precision vectors to recover `>95%` recall.

| Format (`100M` × `1024d`) | Raw Vector RAM | Compression | Typical Recall@10 |
| :--- | :--- | :--- | :--- |
| **`FP32` HNSW** | `409.6 GB` (+ graph) | `1×` | `98–99%` |
| **`Int8` Scalar (SQ8)** | `102.4 GB` | `4×` | `97–98%` |
| **MRL `512d` + SQ8** | `51.2 GB` | `8×` | `95–97%` |
| **1-bit BQ + NVMe Rescore** | `12.8 GB` | `32×` | `95–97%` (oversampled) |

**2. Lexical BM25 & Learned Sparse (SPLADE):** **BM25** remains unbeatable on exact identifiers (`ERR_CONNECTION_RESET`, `JIRA-4821`, part numbers, proper nouns) via inverted-index TF-IDF with term-frequency saturation and length normalization. **SPLADE** (and BGE-M3's sparse head) uses a masked-LM head to emit sparse vocabulary weights—expanding `"oom"` to `"memory"` and `"killed"` so an inverted index gains synonym awareness without losing exact lexical hits.

**3. Reciprocal Rank Fusion (RRF):** BM25 outputs unbounded positive scores (`0` to `40+`), while cosine similarity lives in `[-1, 1]`. Weighted linear blending breaks across query types. **RRF discards raw scores** and fuses only each document's ordinal rank:

```text
  RRF(d) = sum over channels i of:  1 / (k + rank_i(d))
  (Standard damping constant: k = 60; unranked channel adds 0)
```

**Concrete 3-Doc RRF Worked Example (`k = 60`):** Query: `"fix ERR_CONNECTION_RESET ingress timeout"`:

```text
  Doc  Description                   Dense Rank  BM25 Rank
  ---------------------------------------------------------------
  D1   Runbook with exact error str     #12         #1
  D2   Postmortem: error + ingress       #2         #3
  D3   Generic TCP networking blog       #1      unranked

  RRF Calculations (k = 60):
    D2: 1/(60+2)  + 1/(60+3) = 0.01613 + 0.01587 = 0.03200  -> #1
    D1: 1/(60+12) + 1/(60+1) = 0.01389 + 0.01639 = 0.03028  -> #2
    D3: 1/(60+1)  + 0        = 0.01639 + 0       = 0.01639  -> #3
```

Notice the engineering magic: `D2` wins because **both** channels agree. `D1` climbs from Dense `#12` to `#2` on exact lexical evidence, while `D3`—a plausible-sounding decoy ranked `#1` by dense vectors alone—drops cleanly to `#3`.

### 3.3 Pillar 3 — Late Interaction (ColBERT / ColPali) & Reranking

Packing 500 diverse tokens into one vector causes **vector smearing**: dates, version numbers, negations (`"not supported in v2"`), and rare qualifiers get averaged away. Two architectures recover token-level precision.

**1. ColBERT Late Interaction (`MaxSim`):** Keep one compact normalized vector *per token* (`d = 128`) for both query `Q` and document `D`. Document token matrices are still precomputed offline like a bi-encoder. At query time, every query token finds its single highest dot product across all document tokens, and you sum those maxima:

```text
  Score(Q, D) = sum_{i in Q}  max_{j in D}  (q_i · d_j)

  Query: "ingress timeout"    Doc tokens: [nginx, proxy, 504, drop]
    "ingress" max dot -> "nginx" (0.88)
    "timeout" max dot -> "504"   (0.91)
    MaxSim Score = 0.88 + 0.91 = 1.79
```

Naive multi-vector storage inflates disk usage `100×`, so production deployments use **PLAID** (k-means centroid clustering + 1–2 bit residual compression + centroid candidate pruning) or Qdrant's quantized multi-vector indexes to score `MaxSim` in `< 20ms`.

**2. ColPali & ColQwen2 (Visual Late Interaction for PDFs):** Real enterprise documents are full of multi-column tables, slide decks, and financial charts where OCR scrambles reading order. **ColPali** and **ColQwen2** (built on Qwen2-VL with dynamic image resolution) throw out OCR entirely: render every PDF page as an image, encode visual patches into token-like multi-vectors with a VLM, and run `MaxSim` directly between query text tokens and image patches.

```text
  VISUAL RAG PIPELINE (ColQwen2 / ColPali - Zero OCR)
  ===================================================================
  Offline: PDF Page -> Render PNG -> VLM Encoder -> Patch Vectors
  Online:  Query Text -> Text Tokens --[MaxSim]--> Top-3 Page PNGs
                                                        |
                                                        v
                                           Multimodal LLM -> Answer
```

Querying *"EMEA Q3 margin in the stacked bar chart"* matches the chart patches directly—then you hand the top 2–3 raw page images straight to a multimodal LLM, preserving every axis label and merged table cell.

**3. Cross-Encoder & Generative Reranking:** Once RRF (or ColBERT) produces the top 50 candidates, a **Cross-Encoder** concatenates `[query ; SEP ; doc]` so every query token attends to every passage token across all Transformer layers. Modern **generative rerankers** (like `Qwen3-Reranker`) run a causal LLM over the pair and score the `yes` vs. `no` next-token logits. Running this on 50 chunks takes `~50–130ms` batched on a single GPU and delivers the highest precision boost per dollar in the entire RAG stack.

| Scoring Architecture | Precompute Docs? | Query Cost | Role in Funnel |
| :--- | :--- | :--- | :--- |
| **Bi-Encoder (Dense)** | Yes (`1` vec/chunk) | `1` encode + ANN | Stage-1 recall (millions) |
| **Late Interaction (ColBERT / ColQwen2)** | Yes (`1` vec/token or patch) | `1` encode + `MaxSim` | High-precision recall / PDFs |
| **Cross-Encoder / Gen. Rerank** | No (joint attention) | `K` forward passes | Stage-2 rerank (top-50 → 5) |

### 3.4 Pillar 4 — GraphRAG & Agentic Search (The 2025–2026 Shift)

Even flawless hybrid + rerank search breaks when no single chunk contains the answer. Two 2025–2026 architectures fill that gap.

**1. GraphRAG, LightRAG & HippoRAG 2 (Global & Multi-Hop Retrieval):**
- **Microsoft GraphRAG:** During offline indexing, an LLM extracts entities, relationships, and factual claims into a Knowledge Graph, runs **hierarchical Leiden community detection**, and generates LLM **community summaries** at micro, meso, and macro levels. For **global sensemaking** (*"What are the top systemic failure modes across 10,000 incident reports?"*), it executes a Map-Reduce synthesis across Level-1 community summaries rather than sampling 5 random chunks.
- **LightRAG:** Eliminates GraphRAG's painful full-graph rebuilds with lightweight dual-level indexing (fine-grained entity keys + high-level theme keys) that supports fast incremental updates as documents arrive.
- **HippoRAG 2:** Inspired by hippocampal memory indexing, it links extracted entity nodes directly to raw source passages and runs **Personalized PageRank (PPR)** from query seed entities—solving multi-hop bridges (`"Alice leads Project X"` + `"Project X cut due to GPU quota"`) in one graph walk while preserving exact passage grounding.

```text
  GRAPHRAG QUERY MODES
  ===================================================================
  Global Sensemaking (Microsoft GraphRAG):
    Query -> Map over Leiden Community Reports -> Reduce Synthesis

  Multi-Hop Associative (HippoRAG 2 / LightRAG):
    Query -> Seed Entities -> PPR Graph Walk -> Linked Raw Passages
```

**2. Agentic RAG / Search-as-a-Tool (The Dominant Shift):**
Static single-shot `retrieve → stuff → generate` pipelines assume the first query is well-formed and complete. In 2025–2026, coding and research agents (**Claude Code**, **Cursor**, **Deep Research**) flipped the architecture: make search a **set of tools** controlled by an iterative LLM loop.

```text
  AGENTIC SEARCH LOOP (Search-as-a-Tool)
  ===================================================================
  Query -> [LLM Planner]
                 |
      +----------+----------+-----------+
      v          v          v           v
   grep()   semantic()  read_file()  sql_query()
      |          |          |           |
      +----------+----------+-----------+
                 v
          [Inspect Evidence]
                 |
     Missing symbol / unverified claim? --(Yes)--> Refine & Loop
                 | (No)
                 v
       [Synthesize Cited Answer]
```

Why does this crush rigid RAG on codebases and enterprise investigations? Because code and operational wikis have exact symbol names, imports, and ticket cross-references: a fast local `grep` or `read_file` on a live repo never suffers from stale embeddings, and when `semantic_search` surfaces an RFC ID or table name, the agent follows the trail autonomously—directly setting up Chapter 32's agent harnesses.

---

## 4. What Ships in Production (2025–2026)

### Leading Embedding, Visual & Reranker Models

| Model Family | Type / License | Key Capabilities | Typical Production Role |
| :--- | :--- | :--- | :--- |
| **Qwen3-Embedding** (`0.6B/4B/8B`) | Dense / Apache 2.0 | `32K` ctx, `100+` langs, MRL (`32–4096`), top MTEB | Self-hosted enterprise default |
| **Qwen3-Reranker** (`0.6B/4B/8B`) | Gen. Rerank / Apache 2.0 | Causal `yes`/`no` logits, `32K` ctx, elite code | Self-hosted stage-2 reranker |
| **Voyage (`3.5` / `4`, `context-3/4`, `rerank-2.5`)** | Dense + Rerank / API | Doc-aware contextual chunks; `32K` instr. reranker | High-accuracy managed RAG |
| **Cohere Embed 4 & Rerank 3.5** | Multimodal + Rerank / API | Unified text+image vectors; semi-structured rerank | Cloud enterprise (Bedrock/Azure) |
| **BGE-M3** (`568M`) | Tri-modal / MIT | Dense + Sparse + ColBERT multi-vec in 1 pass | Compact all-in-one hybrid |
| **ColQwen2 / ColPali** | Visual Late-Int / Open | Dynamic-res VLM page patches + MaxSim; zero OCR | PDFs, charts, slide libraries |

### Production Hybrid & Vector Search Engines

| Engine | Index & Quantization | Hybrid Capabilities | Best Architectural Fit |
| :--- | :--- | :--- | :--- |
| **Qdrant** (Rust) | HNSW + Binary/Scalar/PQ; native multi-vector | Named dense + sparse IDF + RRF + ColBERT | Self-hosted control & multi-vec |
| **Turbopuffer** | Object-storage backed + **RaBitQ** binary quant | Native server-side vector + BM25 + RRF | Massive scale, serverless economics |
| **pgvectorscale + `pg_textsearch`** | **StreamingDiskANN** + binary quantization | Unified ACID Postgres vectors + BM25 + RRF | Postgres teams avoiding ETL sync |
| **Elasticsearch / OpenSearch** | **BBQ** (`bbq_hnsw`/`bbq_disk`, 32× RAM cut) | Mature BM25 + dense + RRF + rerank pipelines | Existing enterprise search fleets |

### Opinionated 2026 Default Stacks

- **Self-Hosted Open-Weights Default:** `Qwen3-Embedding-4B` (MRL `1024d`) + BM25 in **Qdrant** (binary quantization + NVMe rescore) + `Qwen3-Reranker-4B` on top-50.
- **Fastest Managed / Low-Ops Stack:** `voyage-context-4` (or `Cohere Embed 4`) + **Turbopuffer** (built-in RaBitQ + BM25 + RRF) + `Cohere Rerank 3.5` or `voyage-rerank-2.5`.
- **PDF, Chart & Slide-Heavy Corpora:** Add a parallel **ColQwen2** page-image index alongside text hybrid search so visual tables never touch brittle OCR.

---

## 5. Trade-Offs & Production Gotchas

### Long-Context vs. Hybrid RAG vs. GraphRAG vs. Agentic Search

| Approach | Sweet Spot | Breaks Down When | Cost & Latency |
| :--- | :--- | :--- | :--- |
| **Long-Context + Prompt Cache** | `10–50` docs, 1 contract, or small repo (`≤ 200K–1M` tok) | Millions of docs, live churn, per-user RBAC ACLs | High prefill USD on miss; zero index ops |
| **Hybrid RAG + Rerank** | Millions of docs, fresh writes, strict RBAC, `< 1.5s` TTFT | Corpus-wide themes or 4-hop synthesis across files | Lowest per-query USD; sub-second search |
| **GraphRAG / LightRAG / HippoRAG 2** | Global sensemaking & dense entity multi-hop | High-churn logs/chat where KG extraction lags | High index USD (LLM extract); slower global |
| **Agentic Search (Tool Loop)** | Codebases, incident triage, deep research | `< 1s` autocomplete or tight per-query token caps | `3–10×` latency/tokens; highest accuracy |

**The 2026 verdict on Long Context vs. RAG:** When a corpus fits cleanly in a `200K–1M` window, changes slowly, and shares the same access scope (e.g., a 150-page M&A agreement or a single service repo), **skip the vector DB**—pin it in Prompt Cache and avoid months of chunking edge cases. The moment you hit millions of documents, minute-by-minute freshness, tight per-query token budgets, or per-user ACLs, **Hybrid Retrieval is non-negotiable**.

### Five Production Gotchas That Break Live Systems

- **Post-filtering RBAC permissions (the silent killer):** Running ANN top-20 first and dropping unauthorized chunks afterward collapses when an employee can only read `0.5%` of the corporate corpus—you return zero results (or leak confidential data if any code path skips the filter). Always **pre-filter** by `tenant_id` and coarse security groups inside the index, then run a fail-closed real-time check against a ReBAC/Zanzibar service before reranking.
- **Embedding-model drift and mixed vector spaces:** Switching from `embed-v3` to `Qwen3-Embedding` for newly ingested docs while old chunks retain legacy vectors silently destroys recall—two models' embedding geometries are incompatible. Version every index by `(embedding_model, chunker_version)` and run blue-green dual indexing before flipping query traffic.
- **Naive PDF extraction shredding tables and charts:** Basic `pypdf` reads two-column financial reports left-to-right across column gaps, scrambling numbers and labels into nonsense. Use layout-aware parsers that emit structured Markdown/HTML tables, or bypass OCR completely with **ColQwen2** visual retrieval.
- **Underestimating GraphRAG's indexing bill and update lag:** Running LLM entity extraction over 10M chunks for full Microsoft GraphRAG communities burns large token budgets and stalls on rapid edits. Reserve full Leiden community graphs for periodic analytical corpora, and choose **LightRAG** or **HippoRAG 2** when incremental ingestion matters.
- **Evaluating generation before measuring Retrieval `Recall@k`:** Teams burn weeks tuning system prompts when the ground-truth passage was never inside the retrieved top-5. Always decouple **Retrieval evals** from **Generation evals (Faithfulness, Citation Grounding)**—and sanitize retrieved text against indirect prompt injection before stuffing it into an agent loop.

### Minimum Viable Retrieval Metrics for CI (Preview of Chapter 35)

- **`Recall@k`:** Fraction of ground-truth relevant docs appearing anywhere in your Stage-1 top-k (`k = 20–100`). Optimize this first—rerankers cannot promote documents Stage-1 never fetched.
- **`MRR` (Mean Reciprocal Rank):** Average of `1 / rank` of the *first* relevant result; exposes whether exact answers sit at `#1` vs. buried at `#9`.
- **`NDCG@10`:** Graded ranking quality that rewards putting the most authoritative passages at the very top of the reranked prompt window.
- **ACL Leakage Rate (`0.0%` hard gate):** Automated adversarial queries verifying unauthorized principals receive zero restricted tokens under live permission revocations.

---

## 6. 60-Second Cheat Sheet

- **Naive RAG fails on 4 axes:** exact identifiers (`ERR_*`, SKUs), amputated chunk context, multi-hop/global queries, and RBAC permission filtering.
- **Fix context at ingest:** Use structure/AST-aware chunking + parent-child expansion, **Anthropic Contextual Retrieval** (`49%` fewer retrieval failures with hybrid; `67%` with rerank), or **Late Chunking** (long-context attention before pooling).
- **Never ship dense-only search:** Pair dense ANN (MRL + **Binary Quantization** for `32×` RAM savings + rescore) with **BM25 / SPLADE**, and fuse ranks via **RRF (`k = 60`)** so cross-channel consensus beats single-channel outliers.
- **Defeat vector smearing:** Use **ColBERT `MaxSim`** (`Σ max(q_i · d_j)`) for token-level matching, **ColQwen2** for OCR-free PDF/chart search, and a **Cross-Encoder / Generative Reranker** to sharpen top-50 → top-5.
- **Go beyond single-shot top-k:** Reach for **GraphRAG / LightRAG / HippoRAG 2** on global sensemaking and multi-hop graphs, and **Agentic Search (`grep` + `semantic_search` + `read_file`)** when iterative verification beats fixed pipelines.
- **Long Context vs. RAG:** Small, static, shared corpus → Long Context + Prompt Cache. Large, fresh, permissioned corpus → Hybrid Retrieval + Rerank.
- **Measure retrieval first:** Gate deployments on `Recall@k` and pre-filtered ACL tests before touching generator prompts.

---

**Previous:** [30. Speculative Decoding (Medusa, EAGLE-3), MTP & dLLMs](../06-inference-and-serving/30-speculative-decoding-and-parallel-generation.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [32. Agent Architectures, Tool Use & Execution Harnesses](32-agent-architectures-tool-use-and-harnesses.md)
