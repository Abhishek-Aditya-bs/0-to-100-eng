[← LLM Engineering Index](../README.md) · Chapter 35 of 44 · Track: RAG, Agents & Context Engineering

# 35. LLM & Agent Evaluation (Benchmarks, Judges & Traces)

> **Evaluation is the CI/CD test pyramid and production APM observability layer for stochastic software.** Put deterministic code checks at the base, calibrated binary rubric judges in the middle, and real trace-driven regression suites at the top—because without automated measurement, every prompt edit or model upgrade is a blind deployment.

---

## 1. The Engineering Problem

Across Chapters 31 through 34, you assembled a full modern agent stack: hybrid retrieval, bounded execution harnesses, context compaction, and MCP/A2A tool protocols. Now comes the hardest question in AI engineering: **when you edit one line of a system prompt, swap a reranker, or upgrade a model snapshot, how do you know the system actually got better?**

Classic software testing assumes determinism: `assert parse(x) == y`. LLMs and multi-turn agents break that contract in four structural ways:

- **Non-deterministic execution:** The same prompt and toolset can take different reasoning paths across identical runs, turning a single green CI run into a false sense of security.
- **Infinite valid phrasings:** Two support replies or code patches can share almost zero words while both solving the user's task, making exact string matching useless for open-ended output.
- **Silent upstream drift:** Model providers silently patch safety filters, decoding kernels, or snapshot weights; a system prompt tuned last quarter can quietly regress on edge cases overnight.
- **Collapse of "vibes-based eval":** Eyeballing 5 cherry-picked prompts in a playground works during a weekend prototype. At 100+ prompts and 10+ tools, fixing one failure mode routinely breaks two others you forgot to re-check.

In 2026, frontier labs and production teams share the same bottleneck: **you can iterate on prompts, harnesses, and weights faster than you can measure whether they improved.** Treating evaluation as a first-class engineering pipeline—not an afterthought—is what separates durable AI systems from fragile demos.

---

## 2. The Mental Model in One Picture

A production evaluation system pairs a **three-layer grading pyramid** (cheapest and strictest at the base) with a **closed production trace flywheel** that turns every real bug into a permanent CI gate.

```text
  THE EVAL PYRAMID (Cost & Latency Up, Determinism Down)
  ===================================================================
                    /\
                   /  \    LAYER 3: HUMAN ERROR ANALYSIS
                  / 1% \   Open/axial coding on 50-100 real traces;
                 /______\  golden sets + judge calibration (kappa)
                /        \
               /  ~15-20% \  LAYER 2: CALIBRATED BINARY LLM JUDGES
              /____________\ Domain rubrics (PASS/FAIL), swapped A/B
             /              \
            /    ~80%+ CI    \  LAYER 1: DETERMINISTIC CODE GRADERS
           /__________________\ Schema, regex, AST, unit tests, DB
                                state, tool policy & budget checks

  PRODUCTION TRACE -> CI REGRESSION FLYWHEEL
  ===================================================================
  [Live Agent + OTel GenAI Spans] --> [Sample 1-5% Online Judges]
                |                                  |
                v (bug ticket / drift)             v (alert)
  [Open & Axial Error Coding] -------> [Add Binary Grader + Case]
                ^                                  |
                |                                  v
  [Deploy to Prod] <-------- [CI Regression Gate (pass^k + diff)]
```

Read the pyramid from the bottom up: **push every checkable invariant down into Layer 1 code.** Reserve Layer 2 LLM judges strictly for semantic qualities code cannot verify, and use Layer 3 human review to discover failure modes and keep your judges honest.

---

## 3. How It Actually Works

### 3.1 Intrinsic Metrics vs. Task Evals (Perplexity, BPB & n-Grams)

During pretraining (Chapter 12), teams track **perplexity** (`PPL = exp(L)`), where `L` is average per-token cross-entropy loss in nats. Intuitively, `PPL` is the model's effective branching factor: `PPL = 5` means the model is as uncertain per token as picking uniformly among 5 equally likely options.

Raw perplexity has a classic trap: **it is tokenizer-dependent.** A fine-grained tokenizer splits text into shorter, easier tokens and scores lower `PPL` with zero intelligence gain. Cross-model comparisons therefore normalize by UTF-8 bytes using **Bits-Per-Byte (`BPB`)**:

```text
  L_bits = L / ln(2)
  BPB    = L_bits × (N_tokens / N_bytes)

  Example: L = 1.6094 nats -> PPL = exp(1.6094) = 5.00
  At 4 UTF-8 bytes/token:  BPB = (1.6094 / 0.6931) × 0.25 = 0.58
```

`BPB` measures pure compression efficiency independent of vocabulary size—comparable across any two tokenizers on the same text. However, both `PPL` and `BPB` are completely blind to instruction-following, tool accuracy, and safety. Likewise, legacy n-gram overlap metrics (`BLEU`, `ROUGE`) fail on modern LLMs because a perfect paraphrase shares few n-grams (scoring near zero) while a fluent hallucination using reference vocabulary scores high. Production apps require **task-level and behavioral evals**.

### 3.2 Layer 1 — Deterministic Graders, `pass@k` vs. `pass^k`

Deterministic graders run in milliseconds, cost near zero, and have zero variance. Use them to check everything objective: JSON Schema / Pydantic parsing, SQL AST validation (e.g., read-only enforcement), regex citation formats, compiler/linter exit codes, and real sandboxed unit tests (`pytest`) or post-run database state assertions.

Because LLMs are stochastic, running each test case once (`N = 1`) hides flakiness. Following `τ-bench` and Anthropic's *Demystifying Evals for AI Agents*, production teams separate **capability** from **reliability** using two complementary multi-trial metrics:

- **`pass@k` (Capability):** Probability that **at least 1** of `k` independent trials succeeds (`1 - (1 - p)^k`). Rises with `k`. Useful during R&D or human-in-the-loop tools where a user can click "Retry."
- **`pass^k` (Reliability):** Probability that **all `k`** independent trials succeed (`p^k`). Drops sharply with `k`. Required for unattended production agents where users expect consistency every single time.

The numeric gap at a seemingly healthy `p = 0.80` per-trial success rate across `k = 5` runs is brutal:

```text
  Per-trial success rate p = 0.80, trials k = 5:
  -----------------------------------------------------------------
  pass@1 = 0.80           = 80.0%   (single-run CI looks decent)
  pass@5 = 1 - (0.20)^5   = 99.97%  (capability: solved in 5 tries)
  pass^5 = (0.80)^5       = 32.8%   (reliability: fails 2/3 of time!)
```

An `80%` agent looks "almost solved" under `pass@5`, yet fails consistency two-thirds of the time under `pass^5`. Always attach confidence intervals to eval deltas as well: for pass rate `p` across `n` test cases, standard error is `SE = sqrt(p · (1 - p) / n)` and the `95%` interval is `p ± 1.96 × SE`. On `n = 100` items at `p = 0.80`, `SE = 4.0%` (`±7.8%` CI)—meaning a `3%` prompt gain is statistically indistinguishable from noise unless tested paired across items (e.g., McNemar's test).

### 3.3 Layer 2 — Model-Based Graders & Human Calibration

When outputs are open-ended (groundedness, tone, policy reasoning, synthesis quality), use an **LLM-as-a-Judge**: pass the prompt, context, agent output, and a strict rubric to a strong model to emit a structured verdict.

- **Pointwise Binary Rubrics (`O(n)`):** Grade one trace at a time as **`PASS` or `FAIL`** against a single concrete criterion (e.g., *"Does every factual claim cite a provided context chunk?"*). Avoid vague 1–5 Likert scales—LLMs cluster everything between `3.5` and `4.2`, hiding real regressions inside averaging noise.
- **Pairwise Comparison (`O(n)` vs. baseline):** Show Output A and Output B side by side and pick the winner. Both humans and LLMs make far more reliable relative judgments than absolute scores; pairwise battles feed Bradley-Terry / Elo rankings (used in LMArena and offline model shootouts).

LLM judges inherit systematic biases that will silently corrupt your CI dashboard unless explicitly mitigated:

| Judge Bias | Failure Mode | Production Defense |
| :--- | :--- | :--- |
| **Position Bias** | Favors slot 1 (or 2) regardless of quality | Swap A/B order; count win only if both agree, else tie |
| **Verbosity / Style** | Prefers longer, bulleted, markdown-heavy prose | Binary pass/fail rubrics; reference answers; penalize fluff |
| **Self-Preference** | Model favors outputs from its own family | Use a different model family or multi-family jury |
| **Capability Ceiling** | Grades surface plausibility on tasks it cannot solve | Ground with reference solutions or Layer 1 code checks |

Position bias is shockingly easy to miss. On `100` pairwise prompts, putting Candidate A first might score `A: 62, B: 38`—only for the swapped B-first run to flip to `A: 41, B: 59`. Counting a win only when both orderings agree collapses the apparent blowout into `A: 34, B: 31, Tie/Flip: 35`, exposing a coin flip and warning you that your judge prompt is too noisy.

**Structuring a High-Signal Judge Prompt:** Force the judge to emit **evidence before verdict** inside a strict JSON schema so chain-of-thought grounds the boolean rather than rationalizing a snap decision:

```text
  CRITERION : Policy Groundedness (Binary PASS / FAIL)
  PASS      : Every stated refund window/fee matches context docs.
  FAIL      : Any invented exception, wrong day count, or uncited fee.
  SCHEMA    : { "evidence": "<quote or gap>", "pass": true | false }
```

**Human Calibration (Validate the Judge Before Trusting It):** Never deploy an LLM judge in CI without measuring its alignment against a human-labeled golden set of `~100` real traces (`PASS` / `FAIL`). Do **not** rely on raw percent agreement: if your app passes `80%` of the time, a broken judge that blindly outputs `PASS` scores `80%` accuracy while catching zero bugs.

Measure **Cohen's Kappa (`κ`)**—which corrects observed agreement `p_o` for chance agreement `p_e`—alongside **Precision and Recall** on the `FAIL` class:

```text
  100-Trace Golden Set (Human: 20 FAIL, 80 PASS)
  -----------------------------------------------------------------
  Lazy "Always-PASS" Judge:
    p_o = 0.80, p_e = 0.80 -> kappa = 0.00 | Fail Recall = 0.0%

  Calibrated Binary Rubric Judge (TP=17, FP=2, FN=3, TN=78):
    p_o   = (17 + 78) / 100                  = 0.950
    p_e   = (0.20 × 0.19) + (0.80 × 0.81)    = 0.686
    kappa = (p_o - p_e) / (1 - p_e)          = 0.841  (>= 0.80!)
    Fail Precision = 17/19 (89.5%) | Fail Recall = 17/20 (85.0%)
```

Use a strict calibration ladder: `κ < 0.40` means your rubric is broken; `0.41–0.79` needs sharper boundary definitions and few-shot failure examples; **`κ ≥ 0.80`** is the production bar for automated CI gates. Split your `~100` human-labeled traces into a dev split (for prompt iteration) and a held-out test split (to compute final `κ` without overfitting).

### 3.4 Layer 3 — Trajectory & Agentic Evals (Beyond Final Text)

For a multi-turn agent, grading only the final assistant message is like checking that a PR compiles without reading the diff or running migrations. An agent can luck into a plausible final answer after mutating the wrong database row, leaking PII into a tool call, or burning `4 USD` in a 15-step retry loop.

Evaluate every agent run across **two orthogonal axes** directly on the captured execution trace and sandbox state:

```text
  AGENT EXECUTION TRACE                 DUAL-AXIS GRADERS
  -----------------------------------+-----------------------------
  1. get_order(id="ord_91")          | OUTCOME (World State):
  2. check_refund_policy("ord_91")   |  [x] DB status == REFUNDED
  3. issue_refund("ord_91", 49.00)   |  [x] Amount == 49.00 USD
  4. reply("Refund initiated...")    |
                                     | TRAJECTORY (Process/Policy):
  Telemetry:                         |  [x] policy_check < refund
   steps = 4 | tokens = 6,120        |  [x] steps <= 6 (no loop)
   cost  = 0.03 USD | p95 = 2.8s     |  [x] cost <= 0.08 USD
                                     |  [x] 0 PII leaks in args
```

1. **Outcome Verification (World State):** Inspect the final environment state after the harness terminates—git diff + unit tests passing, SQLite/Postgres row state matching expected mutations, or expected files written inside a sandbox. Outcome grading stays resilient when an agent finds a valid alternative path.
2. **Trajectory Verification (Process & Guardrails):** Parse every `tool_call`, argument payload, observation, and token count to assert **policy ordering** (never call `issue_refund()` before `check_refund_policy()`), **tool selection accuracy** (zero redundant retry loops), and **latency/USD SLA caps**.

For multi-turn conversational agents (like customer support), pair your agent with an LLM **simulated user** that holds hidden constraints and interacts over 5–10 turns, as pioneered in `τ-bench` and `τ²-bench` (where both agent and user mutate a shared world state). Split tests into **fast mocked-tool replays** on every PR and **isolated containerized sandboxes** (Docker, Kubernetes, or Firecracker) for nightly runs.

**Decomposing RAG Pipelines (Isolate Retrieval vs. Generation):** When evaluating RAG systems (Chapter 31), never score only end-to-end answer quality—you will waste days editing prompts when the retriever missed the document:

- **Retrieval Layer (Layer 1 Deterministic):** Measure `Recall@k`, `MRR`, or `NDCG@k` against known golden chunk/doc IDs—fast, zero-variance, and completely independent of the LLM.
- **Generation Layer (Layer 2 Binary Judges):** Given the retrieved context, grade **Faithfulness** (zero unsupported claims) and **Answer Completeness** (addressed the user's actual question) separately so failures point immediately to either the index or the prompt.

### 3.5 The Production Eval Flywheel (Error Analysis First)

The most common mistake engineering teams make is **metric-first theater**: wiring up 15 off-the-shelf evaluators (`coherence`, `helpfulness`, `tone`, `conciseness`) before ever reading a single failed trace. Those generic metrics stay permanently green at `0.87` while real users churn over domain-specific bugs.

Invert the workflow using **Error Analysis First** (grounded-theory open and axial coding):

1. **Collect Real Traces:** Sample `50–100` production or staging interactions spanning inputs, retrieved RAG chunks, full tool trajectories, and final responses.
2. **Open Coding:** A domain-fluent engineer reads every trace end-to-end and writes blunt, free-form notes on the first upstream failure (e.g., *"Ignored user's 'next Tuesday' constraint"*, *"Called `cancel_order` without verifying order status"*).
3. **Axial Coding:** Cluster those raw notes into `5–10` concrete, named failure modes (`date_grounding_error`, `skipped_policy_tool`, `stale_chunk_citation`) ranked by frequency and business severity.
4. **Build Targeted Binary Graders:** Fix obvious prompt/harness bugs first; for every recurring failure mode, ship either a Layer 1 deterministic assertion or a `κ ≥ 0.80` calibrated binary judge.
5. **Close the Ticket-to-Eval Loop:** Every production bug ticket adds a minimal reproducer to your golden CI suite. In production, stream traces asynchronously, run online judges on a `1–5%` traffic sample to catch silent model or data drift, and reserve ultra-fast inline classifiers strictly for hard safety/PII guardrails.

A concrete error-analysis session maps messy trace notes straight into executable CI coverage:

```text
  OPEN CODING NOTE            AXIAL FAILURE CODE    TARGET GRADER
  --------------------------  --------------------  -----------------
  "Booked today, not Tue"     date_grounding_err    L1: ISO date diff
  "Refunded w/o policy chk"   skipped_policy_tool   L1: trace order
  "Quoted 2024 fee table"     stale_doc_citation    L2: binary judge
  "Retried 500 error 9x"      tool_retry_doom_loop  L1: step budget
```

Notice the punchline: **three of the four highest-impact production bugs collapse into zero-variance Layer 1 code checks** once you actually read the traces. Only the subtle semantic failure (`stale_doc_citation`) ever needs an LLM judge.

---

## 4. What Ships in Production (2025–2026)

### 4.1 The 2025–2026 Frontier Benchmark Zoo

Every public static benchmark follows a predictable shelf life: introduced too hard → discriminative window → **saturated and contaminated**. By 2026, classic 2023 benchmarks (**MMLU**, **GSM8K**, **HumanEval**, **HellaSwag**) are completely retired for frontier comparison—models cluster at `92–99%` while web crawls have leaked verbatim items, translations, and blog walkthroughs that bypass n-gram decontamination. Treat them strictly as cheap sanity checks when fine-tuning small open models.

Modern benchmarks fight saturation and leakage through **expert hardness**, **multi-step sandboxed execution**, **private commercial splits**, and **continuous post-cutoff refresh** (alongside canary strings and option-order permutation checks):

| Benchmark | What It Measures | Anti-Leak / Design Signal | 2026 Practical Role |
| :--- | :--- | :--- | :--- |
| **GPQA Diamond** | PhD-level science QA | Google-proof 4-way MC | Reasoning floor (nearing ceiling) |
| **AIME 2025/2026** | Olympiad math | Fresh yearly numeric sets | Test-time compute scaling check |
| **HLE** | Frontier multi-field QA | Expert-written stumpers | Headroom check; still low unassisted |
| **LiveCodeBench** | Competitive coding | Time-stamped new problems | Contamination-free code synthesis |
| **SWE-bench Verified / Pro / Multilingual** | Real repo issue fixing | Unit-test execution; Pro adds 1,865 enterprise/private repos | Gold standard for coding agents (Python + polyglot) |
| **Terminal-Bench** | Live Linux/CLI tasks | Sandboxed shell execution | Ops, containers & debugging agility |
| **τ-bench / τ²-bench** | Support tool agents | Dual-control user + DB state; scores `pass^k` | Production agent policy reliability |
| **ARC-AGI-2** | Fluid abstraction | Compositional grid puzzles | Generalization beyond memorization |
| **LMArena (Arena)** | Human chat preference | Live pairwise Bradley-Terry Elo | Broad vibe check; style/gaming bias |

Watch closely for two evaluation traps when reading public model cards. First, **scoring methodology shifts scores by several points**: multiple-choice items scored by log-likelihood ("cloze" `argmax log p(option)`) produce different numbers than generative letter parsing—cross-paper comparisons are invalid unless the harness, template, and shot count match. Second, **LMArena's *Leaderboard Illusion* caveats** (documented in 2025) show that crowdsourced voters reward verbose, markdown-heavy prose over terse correctness, and selective testing of private pre-release variants can inflate public Elo. Use public benchmarks strictly to **shortlist 2–3 candidate models**; decide what ships using your **private, held-out production eval suite**.

### 4.2 Production Eval & Observability Stack (2025–2026)

In 2026, **OpenTelemetry (OTel) GenAI semantic conventions** (`gen_ai.*` span attributes over OTLP) serve as the vendor-neutral wire protocol connecting agent runtimes, MCP tool servers, and evaluation backends—preventing SDK lock-in when you swap model providers or observability tools:

```text
  TRACE: support_agent.handle_ticket (trace_id=9f2a...)
   +-- SPAN: retrieve_policy       (retrieval.top_k=5, 42ms)
   +-- SPAN: gen_ai.chat           (gen_ai.request.model=...,
   |         gen_ai.usage.input_tokens=2140, output_tokens=185)
   +-- SPAN: gen_ai.execute_tool   (gen_ai.tool.name="issue_refund",
   |         mcp.server="billing", status=OK, 190ms)
   +-- SPAN: gen_ai.evaluation     (eval.name="policy_order", PASS)
```

| Tool / Standard | Primary Layer | Standout 2026 Capability | Best Fit |
| :--- | :--- | :--- | :--- |
| **OTel GenAI (`gen_ai.*`)** | Instrumentation | Standardized spans for LLMs, tokens, MCP & agents | Vendor-neutral prod telemetry |
| **UK AISI Inspect AI** | Agent Eval Harness | Modular Python tasks + Docker/K8s/VM Sandbox Toolkit | High-rigor & safety agent evals |
| **Promptfoo** | CI & Red-Teaming | Fast CLI prompt/model matrix + security scans | PR gates & prompt regression CI |
| **Langfuse** | Tracing + Evals | Open-source ClickHouse tracing, prompts & online judges | Self-hosted prod observability |
| **Braintrust** | Eval & Experiment OS | Side-by-side CI diffs, prod logs & human annotation | Product teams iterating daily |
| **Arize Phoenix** | OTel Observability | Native OpenInference/OTel trace collector & RAG RCA | Open-source trace-to-dataset ops |

A clean production deployment splits evaluation across **three cadences** so developers get fast PR feedback without sacrificing deep agent reliability:

```text
  CADENCE 1: PR GATE (< 3 min · Promptfoo / Braintrust CI)
    Mocked tools + 100 golden cases -> Layer 1 code + binary judges
    Blocks merge on regression or broken schema/policy invariant.

  CADENCE 2: NIGHTLY SUITE (30-60 min · Inspect AI + Sandboxes)
    Live Docker/K8s sandboxes + k=5 trials -> pass^5 reliability,
    trajectory budgets, and automated red-team prompt injections.

  CADENCE 3: ONLINE PROD (Continuous · OTel -> Langfuse / Phoenix)
    Inline fast guardrails (< 50ms PII/policy block) + async 1-5%
    trace sampling with online judges -> drift alerts -> new PR case.
```

---

## 5. Trade-Offs & Production Gotchas

Different grader tiers optimize for completely different constraints—combine them deliberately rather than forcing one tier to do every job.

| Grader Tier | Cost & Variance | Best For | Primary Blind Spot |
| :--- | :--- | :--- | :--- |
| **Deterministic Code** | ~0 USD · Zero var | Schemas, tests, DB state, policy | Misses nuance & semantics |
| **Binary Rubric Judge** | Low USD · Low-Med | Groundedness, policy, error tags | Biases unless `κ`-calibrated |
| **Pairwise Judge** | 2× Judge · Low var | Comparing prompt/model A vs. B | No absolute pass/fail bar |
| **Human Expert** | High USD · Slow | Error discovery & golden sets | Cannot run per PR at scale |

Five failure modes repeatedly burn Senior SWE teams building their first real eval pipeline:

- **1. Uncalibrated 1–5 Likert Judges Hiding Regressions in `3.8 vs. 4.0` Noise:** Asking an LLM to "rate helpfulness from 1 to 5" produces compressed, unactionable averages where a catastrophic hallucination drops a score from `4.1` to `3.9`. Always decompose into concrete **binary `PASS`/`FAIL` checks** and verify `κ ≥ 0.80` against human labels before gating CI.
- **2. Goodharting Public Leaderboards & Contaminated Benchmarks:** Choosing a model solely because it leads MMLU or LMArena Elo ignores your prompt distribution, tool schemas, and latency budget. Furthermore, benchmark scores depend heavily on the tuple `(model, prompt template, scoring mode, shot count)`—a formatting tweak alone can swing scores more than a model generation.
- **3. Grading Final Text While Ignoring Broken Trajectories & Cost Explosions:** A customer-support agent that retries a failing API 11 times, burns `3.50 USD`, and calls `issue_refund()` before `verify_identity()` can still write a polite final reply that passes a text judge. Always assert tool order, step caps, and world-state diffs directly on the trace.
- **4. Running `N = 1` on Stochastic Agents Without `pass^k` or CIs:** Shipping a prompt change after one lucky run hides `pass^5` flake rates and statistical noise. Run `k = 3` to `5` trials on high-stakes agent benchmarks, report `pass^k` alongside `pass@1`, and treat deltas inside `±1.96 × SE` as ties.
- **5. Skipping Manual Trace Inspection:** Dashboards never tell you *why* a failure cluster started. Teams that outsource quality to generic library metrics without reading 50 raw traces every sprint end up optimizing proxies while users silently abandon the product.

---

## 6. 60-Second Cheat Sheet

- **Test pyramid for stochastic software:** Push every checkable invariant into deterministic Layer 1 code (schemas, unit tests, DB state, tool order); use calibrated binary LLM judges only for semantics code cannot parse.
- **Capability vs. reliability:** `pass@k` (`1 - (1 - p)^k`) measures peak capability; **`pass^k` (`p^k`)** measures production reliability. At `p = 0.80` and `k = 5`, `pass@5 = 99.97%` while `pass^5 = 32.8%`.
- **Calibrate every judge:** Prefer crisp binary `PASS`/`FAIL` rubrics over 1–5 Likert scales, swap A/B order to kill position bias, use a cross-family judge, and require **Cohen's `κ ≥ 0.80`** on a `~100`-item human golden set.
- **Grade both Outcome and Trajectory:** Verify final environment state (passing tests, exact DB mutations) *and* execution path (policy ordering, zero doom loops, token/USD budgets).
- **Error Analysis First:** Read `50–100` real traces (open coding), cluster recurring bugs into `5–10` failure modes (axial coding), build one targeted grader per mode, and turn every prod ticket into a permanent CI test.
- **Public vs. private evals:** 2023 static benchmarks (`MMLU`, `GSM8K`, `HumanEval`) are saturated/leaked. Use 2025–2026 suites (`SWE-bench Pro`, `Terminal-Bench`, `τ²-bench`, `LiveCodeBench`, `HLE`, `ARC-AGI-2`) to shortlist models—and your **private trace-derived suite** to ship.
- **Standardize telemetry:** Emit **OTel GenAI (`gen_ai.*`)** spans so traces flow cleanly into Langfuse, Braintrust, or Arize Phoenix while Promptfoo or Inspect AI gates every PR.

With evaluation in place, Track 07 is complete: you can now retrieve live knowledge, execute sandboxed tools, engineer long-horizon context, wire MCP/A2A protocols, and *prove* your agent gets more reliable with every release. Next, Track 08 steps beyond discrete next-token prediction into continuous generative modeling—starting with **Diffusion & Score Matching** for images, video, and interactive world models.

---

**Previous:** [34. Agent Protocols: MCP (Streamable HTTP), A2A & Agent Skills](34-agent-protocols-mcp-a2a-and-skills.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [36. Diffusion & Score Matching Intuition](../08-diffusion-vision-and-world-models/36-diffusion-and-score-matching-intuition.md)
