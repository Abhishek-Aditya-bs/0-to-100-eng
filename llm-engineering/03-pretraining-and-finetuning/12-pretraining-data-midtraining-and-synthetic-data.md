[← LLM Engineering Index](../README.md) · Chapter 12 of 44 · Track: Pretraining & Fine-Tuning

# 12. Pretraining Data, Mid-Training & Synthetic Flywheels

> **Frontier architectures converged on the same eight Transformer dials (Chapter 11), turning petabyte-scale data engineering into the #1 moat of 2026. Winning a pretraining run is no longer about scraping more web pages—it is about running a lakehouse-grade ETL funnel, timing a high-density mid-training curriculum, and fueling it with verified synthetic flywheels.**

---

## 1. The Engineering Problem

Chapter 11 ended on a revealing convergence: open and closed frontier models share nearly identical backbones (RMSNorm, QK-Norm, GQA/MLA, fine-grained MoE, FP8). Give two labs the same cluster and the same model blueprint, and their outputs still diverge by 10+ benchmark points. The delta is almost entirely the **token stream**.

Pretraining is still the exact same self-supervised next-token cross-entropy loss (`L = -(1/D) · sum log P(x_t | x_<t)`) streamed over `10T–40T` tokens roughly once. Because compute scales as `C ≈ 6 · N · D`, every garbage token you feed a trillion-parameter run burns irreversible GPU-hours.

Two forces turned pretraining data from a messy scraping script into the hardest distributed-systems problem in AI:

- **The Precision-vs-Recall Cliff:** Raw Common Crawl holds petabytes of HTML, SEO spam, cookie banners, and mirrored templates. Keep too much and the model wastes FLOPs memorizing junk; filter too hard (dropping 90%+ of documents) and you run out of unique tokens before a 15T–36T run finishes.
- **The Public-Web Data Wall:** Epoch AI estimates roughly `~300T` tokens of usable public human text exist across the entire open web, while 2025–2026 frontier runs already consume `15T–40T` tokens per checkpoint.
- **Licensing & Provenance as Schema:** The free-scrape era ended with multi-billion-USD settlements and paid publisher/platform deals. Modern pretraining tables carry first-class lineage columns (`source_uri`, `crawl_date`, `license_tier`, `opt_out_hash`) so teams can audit or purge tainted shards without rebuilding petabytes from scratch.

Think of a modern pretraining corpus exactly like a **petabyte-scale data lakehouse**: raw Common Crawl, PDFs, and Git mirrors land in **Bronze**; extraction, language ID, and global deduplication promote clean text to **Silver**; ensemble quality classifiers and grounded synthetic generators produce **Gold**; and a **Mid-Training / Annealing** schedule serves the highest-signal slices right as the learning rate decays to zero.

---

## 2. The Mental Model in One Picture

Every stage in the pretraining lakehouse trades raw volume for higher **signal density per token**, ending in a staged curriculum rather than one flat shuffle:

```text
  BRONZE: RAW INGEST (~100s PB HTML, PDFs, Git, Multimodal)
  ==========================================================
    |  WARC extract (trafilatura / resiliparse) + VLM OCR
    |  FastText LangID + heuristic rules (Gopher / C4)
    v
  SILVER: CLEANED & GLOBALLY DEDUPED (~10-20% of raw bytes)
  ==========================================================
    |  URL/SHA-256 exact + MinHash-LSH fuzzy + suffix-array
    |  PII scrub + eval decontamination (n-gram + embed)
    v
  GOLD: SCORED & ENRICHED CORPUS (Quality Tiers 0..5)
  ==========================================================
    |  +--> Classifier ensemble (FineWeb-Edu / DCLM / NCC)
    |  +--> Synthetic flywheel (rephrasing + verified code)
    v
  3-STAGE TRAINING STREAM (Fixed Compute C ~= 6 * N * D)
  ==========================================================
  [Stage 1: Base Pretrain]   85-95% of tokens | 4K-8K ctx
   Broad web + code + multi-lingual | High/stable LR
                |
                v
  [Stage 2: Mid-Training]    5-15% of tokens  | WSD LR decay
   Math, repo-code, STEM, CoT traces | 4K -> 32K -> 128K+
                |
                v
  [Stage 3: Post-Training]   SFT + RLVR / Preference (Ch. 16+)
```

Notice the structural shift from 2023 to 2026: **data curation no longer stops at dropping bad rows.** Silver documents that contain useful facts trapped in noisy prose are salvaged via LLM rephrasing, and the final 5–15% of pretraining compute is reserved for an intentional capability surge (mid-training).

---

## 3. How It Actually Works

### 3.1 Bronze → Silver: Extraction, Language ID & Heuristics

Common Crawl distributes two formats: **WARC** (raw HTTP responses with full HTML) and **WET** (CC's pre-extracted plain text). Never train a serious model from WET—it preserves navigation menus, footers, and cookie banners.

- **HTML & PDF Extraction:** Pipelines start from raw WARC using structural extractors like **trafilatura** (higher recall of clean prose, used in FineWeb) or **resiliparse** (faster C++ DOM parsing, used in DCLM). For scientific papers, textbooks, and scanned documents, 2025–2026 labs replaced brittle regex PDF parsers with VLM-based OCR pipelines (such as Qwen2.5-VL extraction and AI2's olmOCR) that preserve LaTeX equations, code indentation, and multi-column reading order.
- **Language ID:** A lightweight **FastText** linear classifier over character n-grams scores every document at CPU line rate (e.g., retaining English at confidence `≥ 0.65`, or routing into per-language buckets like FineWeb2's 1,000+ languages). Low-confidence documents also double as a cheap gibberish filter.
- **Heuristic Pruning:** Fast deterministic rules (from Gopher, C4, and RefinedWeb) drop obvious trash before expensive joins: abnormally short documents, extreme mean word lengths, high symbol-to-word ratios, boilerplate lines without terminal punctuation, or excessive repeated lines. Keep heuristics conservative for code and math domains—C4's famous rule dropping any document containing `{` silently wiped out code snippets.
- **Funnel Math:** Across ~100 Common Crawl snapshots, WARC extraction plus language ID, heuristics, and deduplication shrink raw petabytes down to roughly `10–20%` of original bytes (~15T English tokens in FineWeb). Treat every upstream parser bug as a silent data-corruption incident: once tokenized and written to Parquet/bin shards, bad extraction degrades every downstream checkpoint trained on that lakehouse.

### 3.2 Exact, Fuzzy (MinHash-LSH) & Substring Deduplication

The open web is an echo chamber of syndicated news, MIT licenses, e-commerce templates, and scraped mirrors. Feeding the same paragraph 10× or 1,000× into a language model causes **verbatim memorization**, degrades out-of-distribution generalization, inflates copyright/PII leakage risk, and wastes fixed compute `C`.

Production deduplication runs at three granularities:

1. **Exact Document & URL Dedup:** Normalize URLs and compute `SHA-256` hashes over normalized text. Cheap `O(n)` hash-partitioning eliminates identical mirrors immediately.
2. **Fuzzy Document Dedup (MinHash + LSH):** Catches near-duplicates that differ only by headers, timestamps, or a few edited lines. Pairwise comparison is `O(n^2)` and impossible across billions of pages, so pipelines frame it as a distributed approximate self-join using **Jaccard similarity** `J(A, B) = |A ∩ B| / |A ∪ B|` over 5-word shingles:

```text
  Doc A: "the quick brown fox jumps over..."
    | 5-word shingles -> set S_A
    | k = 100 hash funcs -> keep MIN hash per func
    v
  Signature A: [h1_min, h2_min, ..., h100_min]  (100 ints)
    | Split into b = 20 bands of r = 5 rows each
    v
  Band 1  (rows 0..4)  --hash--> Bucket 7341 --+
  Band 2  (rows 5..9)  --hash--> Bucket 0912 --+-> Candidate?
  ...                                          |   (Verify J)
  Band 20 (rows 95..99)--hash--> Bucket 5566 --+

  Collision prob: P(cand) = 1 - (1 - J^r)^b   [b=20, r=5]
    J = 0.2 -> P ~= 0.006  (almost never compared)
    J = 0.5 -> P ~= 0.470  (transition zone)
    J = 0.8 -> P ~= 0.999  (near-dup almost always caught!)
```

Because `P(min_hash(A) = min_hash(B)) = J(A, B)`, matching even one 5-row band flags a candidate pair in near-linear time. **Scope matters enormously:** FineWeb and DCLM originally deduped per snapshot/shard, whereas NVIDIA's **Nemotron-CC** ran *global* fuzzy deduplication across 99 Common Crawl snapshots and discovered massive cross-snapshot duplication—a classic distributed-systems bug where an invariant holds per partition but fails globally.

3. **Substring Deduplication (Suffix Arrays):** Document-level MinHash misses a 200-word legal disclaimer, license header, or SEO footer embedded inside an otherwise unique 3,000-word article. Distributed **suffix arrays** sort all suffixes of the corpus to detect and excise exact repeated spans (typically `≥ 50` tokens) in near-linear time without discarding the surrounding unique prose—cutting verbatim memorization rates dramatically while preserving clean long-form documents.

### 3.3 Silver → Gold: Model-Based Quality Filtering

Heuristic rules catch broken HTML, not low-value prose. Since 2024, **distilled model-based classifiers** have become the single highest-leverage intervention in the entire data pipeline:

- **The Distillation Pattern:** Prompt a strong judge LLM (e.g., Llama-3-70B or Nemotron-340B) to rate `~500k` sampled documents on a 0–5 rubric ("educational value", "technical depth", or "reasoning clarity"). Distill those labels into a tiny encoder or **FastText** classifier, then score tens of billions of documents at CPU/low-GPU cost.
- **Why Perplexity Filtering Alone Fails:** Early pipelines (like CCNet) filtered web text by keeping documents with low perplexity under a Wikipedia-trained language model. That creates a nasty bias: bland, formulaic Wikipedia-style prose scores great, while **source code, symbolic math, stack traces, and rare domain jargon** look "high perplexity" and get silently purged!
- **Ensembles & Tiering over Hard Drops:** Hard-dropping everything below `score = 3` (like FineWeb-Edu's `15T → 1.3T` cut) delivers huge per-token efficiency for short runs, but starves `15T–36T` runs of unique tokens. Modern pipelines (**DCLM**, **Nemotron-CC**) ensemble multiple classifiers (educational, instruction-like, STEM) and assign documents to **quality buckets** instead of deleting mid-tier data—sampling low tiers once during early base pretraining and reserving top tiers for upsampling and mid-training:

```text
  Judge LLM (~500k docs) --distill--> FastText / Small Encoder
                                              |
                    Scores 50B+ Silver docs at line rate
                                              v
  +------------------+------------------+------------------+
  | Tier 0-1 (Junk)  | Tier 2-3 (Mid)   | Tier 4-5 (Gold)  |
  | Drop outright    | 1x in Stage 1 OR | Upsample <= 4x + |
  |                  | -> LLM Rephrase  | Mid-Train Anneal |
  +------------------+------------------+------------------+
```

### 3.4 Mid-Training & Annealing: The 2025–2026 Secret Weapon

Until 2024, pretraining was treated as one homogeneous stream with cosine LR decay. Today's frontier models use a **Warmup-Stable-Decay (WSD)** learning rate schedule (covered in depth in Chapter 13) tightly coupled to a **multi-stage data curriculum**:

```text
  LR ^    Stage 1: Base Pretrain           Stage 2: Mid-Train
     |    (85-95% tokens, 4K-8K ctx)       (5-15% tokens)
     |   +-------------------------------+
     |  /  Broad web, code, multilingual  \  Math, repo-code,
     | /   (stable LR plateau)             \ STEM, CoT traces,
     |/                                     \ 32K->128K->1M+
     +---------------------------------------+--------------->
     0%                                    ~90%           100%
                                                Tokens Seen
```

Why does shifting the mixture during the final 5–15% LR decay (**annealing / mid-training**) produce outsized benchmark jumps? During the stable high-LR plateau, the optimizer builds broad world representations across diverse web text. Once the learning rate enters steep decay, parameter updates settle into a local basin—spending those final low-noise gradient steps on ultra-clean textbooks, repository-level code, symbolic math, and synthetic chain-of-thought (CoT) reasoning traces steers the final checkpoint far more effectively than diluting them across 30T noisy web tokens.

Three production patterns define 2025–2026 mid-training:

- **Staged Capability Surges:** Qwen3 trains 30T+ tokens at 4K context in Stage 1, shifts to 5T STEM/code/reasoning tokens in Stage 2, and extends to 32K+ context in Stage 3. AI2's OLMo 2/3 separates base pretraining (`4T–6T` tokens) from a curated `50B–300B` **Dolmino** mid-training mix (math, code, QA, reasoning traces) plus a dedicated **Longmino** long-context stage.
- **Cheap Branching & Checkpoint Souping:** Unlike cosine decay—which locks you into one total token horizon upfront—WSD keeps LR flat through Stage 1. Teams save the end-of-plateau checkpoint and launch multiple cheap Stage 2 decay branches to ablate mid-training mixtures in parallel, then average (soup) the top annealed checkpoints (as pioneered in OLMo 2) for free generalization gains.
- **Deferred Long-Context Extension:** Attention scales as `O(T^2)` and most web pages are short, so training at 128K from step zero wastes massive compute. Labs pretrain at `4K–8K`, then run a short mid-training phase increasing RoPE base frequency (or YaRN) on genuinely long documents—e.g., DeepSeek-V3 ran just two 1,000-step YaRN phases (`4K → 32K → 128K`), while Llama 4 pushed context out to `10M` tokens.
- **Sequence Packing, Document Masking & Repo Ordering:** To eliminate padding waste inside fixed `B × T` training tensors, documents are concatenated with `<eos>` delimiters. Modern long-context mid-training applies **block-diagonal document-masked attention** so tokens from Document B never attend across `<eos>` into unrelated Document A—and for coding, packs files from the **same Git repository** in topological import order so the model learns cross-file reasoning natively:

```text
  Packed Row (T = 32K):  [  Doc A  ]<eos>[ Doc B ]<eos>[ Doc C ]
  Block-Diagonal Mask :     A     B     C
                       A [ tri |  0  |  0  ]   tri = causal lower
                       B [  0  | tri |  0  ]    0  = hard masked
                       C [  0  |  0  | tri ]
```

### 3.5 Synthetic Data Flywheels vs. Model Collapse

To break through the public-web data wall, 2025–2026 pretraining mixes rely heavily on synthetic tokens—from **Phi** and **Cosmopedia** textbook generation to **Nemotron-CC** (1.9T synthetic tokens out of 6.3T) and **Qwen3** (using Qwen2.5-Math/Coder to synthesize trillions of STEM/code tokens).

Not all synthetic data behaves the same. Unverified recursive training causes **Model Collapse** (Shumailov et al.): each generation truncates low-probability tails of the distribution, shrinking variance until output collapses into repetitive, homogeneous slop. Grounded and verified flywheels avoid collapse by injecting external entropy or hard truth signals:

```text
  BAD: UNVERIFIED RECURSIVE LOOP (Model Collapse)
  [Model Gen N] --sample--> [Raw Synth] --retrain--> [Gen N+1]
       ^                                                 |
       +--- Tail variance shrinks every generation ------+

  GOOD: GROUNDED / VERIFIED FLYWHEEL (Breaks Data Wall)
  [Real Web / Seed Problems] (external entropy anchor)
       |
       +--> Rephrase into clean Q&A / textbooks (Nemotron-CC)
       |        OR
       +--> Generate code / math reasoning traces
                |
                v
            [HARD VERIFIER: unit tests / compiler / Lean4]
                |  (drop failures, keep verified traces)
                v
            [Anchor with real data] ---> Next Model Gen
```

Three rules separate a winning synthetic flywheel from self-cannibalization:

- **Ground in real source documents:** Rephrasing noisy real web pages into clean Wikipedia-style prose, Q&A pairs, or study guides (Nemotron-CC) preserves real-world facts and long-tail entities while upgrading formatting and density.
- **Verify against external environments:** For code and math, generate candidate solutions and filter strictly via unit test execution, compilers, symbolic math checkers, or formal provers (Lean 4). Verification lets a weaker generator produce training data stronger than its own average output!
- **Never go 100% synthetic:** Always anchor the mixture with fresh real human data and pass synthetic outputs through the same deduplication and diversity checks as web crawls.

| Synthetic Mode | Entropy Anchor | Collapse Risk | Production Example |
| :--- | :--- | :--- | :--- |
| **Web Rephrasing** | Real Silver web docs | Low (fact-grounded) | Nemotron-CC (1.9T) |
| **Textbook Synth** | Curated topic seeds | Med (style drift) | Phi-4, Cosmopedia |
| **Codistillation** | Frontier teacher logits | Low–Med (teacher cap) | Llama 4 Behemoth |
| **Verified Traces** | Compiler / proof check | Very low (ground truth) | Qwen3 Math / Coder |

### 3.6 Mixture Optimization, Scrubbing & Repetition Ceilings

Once Bronze, Silver, Gold, and Synthetic piles sit in your lakehouse, four final decisions determine whether the run succeeds:

- **Automated Mixture Tuning (DoReMi & RegMix):** Natural web proportions are unusable (`>95%` messy web, `<0.1%` Wikipedia). Instead of guessing domain weights by hand, **DoReMi** uses group DRO on a small proxy model to upweight hard domains, while **RegMix** exploits **rank invariance** across scales: train hundreds of tiny proxy models (e.g., `512 × 1M`-param models for `1B` tokens each) across diverse simplex mixtures, fit a regression model (e.g., LightGBM) mapping mixture ratios to held-out validation loss, and pick the predicted optimum. RegMix matches or beats DoReMi at ~10% of the proxy compute and exposes non-linear synergies between web text, code, and curated domains.
- **Tokenizer–Mixture Alignment:** Always fit your BPE vocabulary on a representative sample of the *final* domain and language mixture—including code and target non-English scripts. Training a tokenizer on English-only prose and later adding 25% code or 100+ languages inflates tokens-per-byte (fertility), quietly shrinking effective context length and burning extra FLOPs on every training and inference step.
- **PII & Safety Scrubbing:** Regex + NER pipelines redact emails, phone numbers, IP addresses, API keys, and SSNs before tokenization. Pretraining toxicity filtering stays intentionally *light*—over-scrubbing toxic language blinds the model to harmful concepts it must later recognize and refuse during post-training alignment.
- **Eval Decontamination (Run Last):** Benchmarks like MMLU, GSM8K, SWE-bench, and HumanEval leak constantly into Common Crawl, blog posts, and GitHub forks. Production pipelines run both **n-gram overlap** (e.g., 13-gram matching) and **embedding similarity** checks against every held-out eval set *as the final step*—including over synthetic rewrites—so benchmark paraphrasing cannot silently inflate scores.
- **The ~4-Epoch Repetition Ceiling:** Per Muennighoff et al. ("Scaling Data-Constrained Language Models"), repeating high-quality unique tokens up to **~4 epochs** yields nearly the same loss reduction as fresh unique tokens. Beyond ~4–5 epochs, marginal returns decay sharply and memorization spikes—making global dedup and grounded synthetic expansion far superior to endlessly re-epoching a small clean corpus.

### 3.7 Lakehouse Storage & Streaming Throughput

Once Gold shards are finalized, pre-tokenization turns variable-length UTF-8 text into contiguous flat binary arrays (`uint32` when vocabulary exceeds `65,535`—the 2026 default for `128k–256k` tokenizers):

```text
  Back-of-the-Envelope Footprint (30T Tokens, 128k-256k Vocab)
  ---------------------------------------------------------------
  Raw WARC HTML ingest     : ~300-600 TB compressed (~PB raw)
  Cleaned Gold Parquet     : ~60-90 TB compressed UTF-8
  Pre-tokenized uint32     : 30T * 4 bytes = 120 TB uncompressed
  Cluster ingest (10k GPU) : ~10-50M tok/s -> ~40-200 MB/s read
```

Notice the operational asymmetry: **offline ETL is CPU- and shuffle-bound** (global MinHash-LSH joins and classifier inference over tens of billions of documents), whereas **online training ingest is deterministic sequential streaming**. Pre-shuffling and packing shards into object-storage chunks with deterministic step-index offsets guarantees bit-exact resume after mid-run hardware faults—crucial when a single bad shard triggers a loss spike (Chapter 13) and you must bisect and skip the exact offending batch.

---

## 4. What Ships in Production (2025–2026)

Architecture papers are public; exact frontier pretraining mixes are guarded like trade secrets. Still, open-data releases and 2025–2026 technical reports expose the exact token budgets and staged recipes shipping at scale:

| Model / Corpus | Scale (Tokens) | Filtering & Dedup | Mid-Train / Synth |
| :--- | :--- | :--- | :--- |
| **DeepSeek-V3** | 14.8T | Heavy math/code mix, FP8 | 4K→32K→128K YaRN |
| **Qwen3** | 36T (119 langs) | VLM PDF OCR + multi-stage | 5T STEM + synth |
| **Llama 4** | 22T–40T (200+) | Multimodal web + platform | Codistill + 10M ctx |
| **OLMo 2 / 3** | 4T–6T base | DCLM + Dolma 3 open ETL | Dolmino + Longmino |
| **Nemotron-CC** | 6.3T (4.4T real) | Global dedup + ensembles | 1.9T LLM rephrased |
| **FineWeb-Edu** | 1.3T–5.4T | WARC+trafilatura + edu clf | High-density anneal |
| **FineWeb2** | 3T+ (1k+ langs) | Script-aware lang filters | Open multilingual |
| **DCLM-Baseline** | ~3.8T–4T | Resiliparse + FastText clf | General web base |

Three industry takeaways jump off the table:

- **Token budgets outpaced parameter counts:** Small and mid-sized models are deliberately over-trained far past Chinchilla's `20×` token-to-parameter ratio (`D/N` exceeding `150–60,000` in Qwen3) to minimize inference cost per unit of capability.
- **Open corpora closed the gap on web curation:** Combining **DCLM-Baseline**, **Nemotron-CC**, **FineWeb2**, and **Dolmino** lets any team assemble a competitive trillion-token pipeline without starting from raw Common Crawl.
- **Data access is diverging from open recipes:** Licensing deals (news, Reddit, publishers), platform-native multimodal data (Meta), and VLM-extracted PDF/textbook libraries now differentiate labs as sharply as filtering algorithms.

A representative 2026 domain-share shift from Stage 1 (broad representation building) into Stage 2 (mid-training annealing) illustrates how sharply labs pivot their lakehouse mixtures:

| Domain Slice | Stage 1 (Base) | Stage 2 (Mid-Train) | Primary Capability |
| :--- | :--- | :--- | :--- |
| **Filtered Web** | 55–65% | 20–30% | World knowledge, fluency |
| **Source Code** | 12–20% | 25–35% | Repo coding, logic |
| **Math & STEM** | 5–10% | 15–25% | Quantitative reasoning |
| **Long-Form / Books** | 5–10% | 10–15% | Long-range coherence |
| **Verified Synth / QA** | 5–15% | 15–25% | CoT & RL readiness |

---

## 5. Trade-Offs & Production Gotchas

Every filter in your lakehouse has a failure mode. Compare the core filtering levers before locking thresholds:

| Technique | Primary Win | Failure Mode | Best Stage |
| :--- | :--- | :--- | :--- |
| **Heuristics** | Ultra-cheap trash drop | Breaks code / math syntax | Bronze → Silver |
| **Perplexity** | Drops broken prose | Kills code, jargon, slang | Avoid standalone |
| **Edu Classifier** | Huge MMLU / STEM lift | Starves volume + diversity | Silver → Gold |
| **Ensemble + Tier** | Keeps volume & quality | Higher pipeline complexity | Full lakehouse |

Five production gotchas bite teams building or fine-tuning pretraining pipelines:

- **Over-Filtering Kills Diversity & Code:** Aggressive single-classifier thresholds (like keeping only top-10% educational web pages) boost academic benchmarks at 1T tokens while silently lobotomizing conversational fluency, niche programming languages, and multilingual recall at 10T+ tokens. Bucket by quality tier instead of hard-deleting.
- **Silent Benchmark Contamination via Paraphrasing:** Exact 13-gram matching misses eval questions that were rephrased by a blog post or by your own synthetic-data generator. Run semantic embedding decontamination *after* synthetic expansion, and maintain private, un-indexed internal eval suites.
- **PDF & OCR Garbage Poisoning STEM:** Naive `pdftotext` extraction mangles two-column arXiv papers into interleaved sentences and turns LaTeX integrals into broken Unicode symbols. A single noisy OCR shard can stall math performance—audit extracted math samples visually before scaling ingestion.
- **Self-Eating Synthetic Loops:** Generating synthetic Q&A without source grounding or execution verification steadily erodes vocabulary richness and rare edge-case handling. Track n-gram diversity and tail-token entropy across every synthetic batch.
- **Multi-Epoch Overfitting Past ~4×:** Upsampling a prized 20B-token math or book dataset 20× during a long run causes memorization spikes and brittle eval behavior. Cap repetition near `≤ 4` epochs unless you are actively diversifying representations via grounded rephrasing or new verified solutions.

---

## 6. 60-Second Cheat Sheet

```text
  PRETRAINING DATA ENGINEERING: THE 2026 PLAYBOOK
  ------------------------------------------------------------------
  1. Lakehouse Flow : WARC + trafilatura/VLM-OCR -> LangID ->
                      Global Dedup -> Classifier Ensemble -> Packing
  2. Dedup Scope    : Exact SHA-256 + Global MinHash-LSH + Suffix
                      Array substrings (never dedup per-shard only)
  3. Filtering Rule : Distilled LLM classifiers beat perplexity
                      alone; tier by quality instead of hard-dropping
  4. Mid-Training   : Reserve final 5-15% (WSD LR decay) for math,
                      repo-code, CoT traces, & 4K->128K+ doc-masked
  5. Synth Flywheel : Ground in real docs OR verify via code/math
                      execution; unverified loops -> Model Collapse
  6. Hygiene Limits : Tune mix via RegMix proxies; decontaminate
                      LAST (n-gram + embed); cap repeats at ~4 epochs
```

With the petabyte token stream cleaned, deduplicated, mixed, and scheduled, the next question is how to feed trillions of tokens into massive GPU clusters without loss spikes or divergence. Chapter 13 opens the optimization black box: AdamW, Muon, WSD learning-rate schedules, and training stability at scale.

---

**Previous:** [11. Frontier Architecture Blueprints (2026) & Multimodal Omni](../02-modern-architectures/11-frontier-architecture-blueprints-and-multimodal.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [13. Optimizers (AdamW, Muon), LR Schedules & Stability](13-optimizers-lr-schedules-and-stability.md)
