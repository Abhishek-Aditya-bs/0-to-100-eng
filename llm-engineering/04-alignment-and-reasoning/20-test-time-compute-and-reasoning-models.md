[← LLM Engineering Index](../README.md) · Chapter 20 of 44 · Track: Alignment & Reasoning

# 20. Test-Time Compute & Reasoning Models

> **A standard Transformer is a constant-depth combinational circuit—every token gets the exact same number of layers whether it is answering `"2 + 2"` or proving a theorem.** Chain-of-Thought turns that fixed-depth circuit into a stateful CPU with a scratchpad RAM tape, unlocking a second scaling axis where you trade tail latency and token spend for reliability on hard tasks.

---

## 1. The Engineering Problem

Chapter 19 showed how offline preference optimization (DPO, SimPO, KTO) aligns *how* a model responds—tone, conciseness, and refusal boundaries—without changing how much computation happens before each token leaves the softmax head.

That leaves a hard architectural ceiling. In a Transformer with `L` layers, every generated token runs through exactly `L` attention-and-FFN blocks: constant `O(1)` serial compute depth, zero loops, and zero recursion. Asking `"What is the capital of France?"` and `"Find the deadlock across these six Go goroutines"` burn identical FLOPs per token.

Cognitive science frames this split as **System 1 vs. System 2** computation:

- **System 1 (Fixed Forward Pass):** Instant pattern matching in `O(L)` sequential hops. Fast and cheap for memorized facts, translation, and local syntax; breaks down whenever multi-step planning, backtracking, or algebraic search requires more serial steps than `L`.
- **System 2 (Test-Time Compute):** Variable compute allocated *per query* at inference time. Instead of committing to the answer on token 1, the model spends extra tokens or parallel search trajectories on hard prompts—and skips deliberation on trivial ones.

For half a decade, LLM capability scaled on one axis: **pretraining compute** (`C_train ≈ 6 · N · D`), paid once up front. Test-time compute adds an orthogonal **second scaling axis** (`C_test`) that engineers dial dynamically per request at runtime.

---

## 2. The Mental Model in One Picture

Every inference-scaling technique in production falls into one of three architectures: fan out in **parallel**, deliberate in **sequence**, or compose **both** at the frontier.

```text
 [1] PARALLEL SEARCH (External Loop: Best-of-N / PRM / MCTS)
                 ┌─▶ Trace 1 ─▶ Verifier / PRM (0.31) ┐
   Prompt x ─────┼─▶ Trace 2 ─▶ Verifier / PRM (0.94) ┼─▶ Pick Best
                 └─▶ Trace N ─▶ Verifier / PRM (0.58) ┘
   Cost: N× decode   Win: rescues rare hits   Limit: brittle steps

 [2] SEQUENTIAL LONG-CoT (RL-Internalized Search in One Stream)
   Prompt x ─▶ <think> try A → dead end → "Wait, backtrack" →
               try B → check edge case → OK </think> ─▶ Answer y
   Cost: T thinking tokens   Win: general, KV-cached, scalable

 [3] PARALLEL + SEQUENTIAL (Frontier "Heavy" / Deep Think Mode)
                 ┌─▶ Long-CoT #1 (8k tok) ─┐
   Prompt x ─────┼─▶ Long-CoT #2 (8k tok) ─┼─▶ Synthesize / Verify
                 └─▶ Long-CoT #k (8k tok) ─┘     ──▶ Final Answer
   Cost: k × T tokens   Use case: IMO/IOI, hard SWE, deep research
```

Notice the architectural evolution from `[1]` to `[2]`: early test-time scaling bolted external search trees onto frozen models, whereas 2025–2026 reasoning models **internalize search directly inside the token stream** via RL—then layer `[3]` on top when accuracy outweighs wall-clock latency.

---

## 3. How It Actually Works

### 3.1 Constant-Depth Circuits vs. the Context-Window Turing Tape

A single forward pass through `L` Transformer layers is a bounded-depth circuit: no matter how wide `d_model` grows, serial dependencies deeper than `O(L)` hops cannot be evaluated in one pass unless the answer was memorized during pretraining.

**Chain-of-Thought (CoT)** breaks that ceiling by exploiting the one unbounded resource the architecture exposes: **output length `T`**. Every emitted token lands in the KV cache and becomes readable state for every subsequent decode step.

```text
 Direct pass (depth L, 1 serial step):
   Prompt ──[ L layers ]──▶ Answer   (fails if serial depth > L)

 CoT scratchpad (depth L per token, T serial steps):
   Prompt             ──[ L layers ]──▶ t_1  (write state to tape)
   Prompt + t_1       ──[ L layers ]──▶ t_2  (read t_1, write t_2)
   ...
   Prompt + t_1..t_T  ──[ L layers ]──▶ Answer (copy verified state)
```

Two complementary mechanisms drive the accuracy jump:

1. **Stateful Scratchpad RAM:** Emitting `T` reasoning tokens converts a stateless combinational circuit into a stateful CPU whose context window acts as a Turing tape—giving the model arbitrary `O(T)` serial depth bounded only by context length.
2. **Explicit Decomposition Conditioning:** Factoring `p(a | x) = Σ_r p(a | x, r) · p(r | x)` means the final answer no longer leaps out of fragile internal activations; it conditions on explicit sub-results already materialized in the prompt prefix.

**Two structural boundaries:** First, CoT is *emergent*—below a capability threshold, base models emit noisy intermediate steps, and serial composition compounds errors instead of resolving them. Second, **naive intrinsic self-correction fails**: prompting a frozen non-reasoning model `"Review and fix your answer"` without external feedback or RL frequently flips *correct* answers to *wrong* ones (Huang et al., 2024).

### 3.2 Axis 1: Parallel Test-Time Compute (Search & Verification)

Before RL-trained reasoning models, engineers scaled inference compute by sampling multiple trajectories from a frozen model and selecting or pruning externally.

**Self-Consistency (Majority Voting):** Sample `N` CoT chains at temperature `> 0`, extract each final answer, and take the plurality mode: `argmax_a (1/N) · Σ 1[ans(r_i) = a]` (Wang et al., 2022). This exploits a clean error asymmetry: valid derivations converge on one value (`42`), whereas slips scatter across idiosyncratic wrong numbers.

**Best-of-N with Outcome Reward Models (ORMs):** Score each full candidate `y_i` with a learned scalar verifier `V(x, y_i) ∈ [0, 1]` and return the `argmax`. Because checking a solution is easier than discovering one, an ORM rescues minority-correct solutions that majority voting throws away.

```text
 Concrete micro-example (N = 5 stochastic CoT samples):
   Trace 1 (greedy path):  ans = 17   ORM = 0.28
   Trace 2:                ans = 42   ORM = 0.91  ◀── Best-of-N wins
   Trace 3:                ans = 17   ORM = 0.22
   Trace 4:                ans = 9    ORM = 0.14
   Trace 5:                ans = 17   ORM = 0.31

   Majority vote picks 17 (3/5 votes — systematic trap).
   Verifier Best-of-N rescues 42 (1/5 minority, score 0.91).
```

Both methods follow a characteristic log-scaling curve where each doubling of `N` buys a smaller marginal jump until base-model `pass@N` coverage saturates:

```text
 Accuracy
   ▲                       ┄┄┄┄┄┄┄┄ ceiling (pass@N coverage limit)
   │                  ● ●
   │             ●         Best-of-N + Verifier (ORM / PRM)
   │         ●       ○ ○
   │      ●      ○ ○       Self-Consistency (majority vote)
   │   ● ○ ○
   └──┴────┴────┴────┴────┴──▶ log(N)  [diminishing returns]
      1    2    4    8   16
```

**Process Reward Models (PRMs):** ORMs suffer from blind **credit assignment**—39 valid steps plus one sign flip on step 40 scores `0`, while broken logic hitting a lucky match scores `1`. A PRM (Lightman et al., 2023) scores every step prefix `V(x, s_1..s_t)` and aggregates via product (`Π_t V_t`) or weakest-link (`min_t V_t`).

```text
 ORM:  [s1] ─▶ [s2] ─▶ [s3 (bug!)] ─▶ [s4] ─▶ score: 0.0 (where?)
 PRM:  [s1]    [s2]    [s3 (bug!)]    [s4]
       0.94    0.91     0.12 ◀── prune branch & backtrack here!
```

PRMs are trained either on human step labels (`PRM800K`) or automated Monte Carlo rollouts (**Math-Shepherd**: run `M` random completions from step `s_t` and label `s_t` with the fraction reaching the verified final answer).

**Beam Search, MCTS & Deterministic Verifiers:** With a per-step PRM value function, generation becomes explicit tree search:

- **PRM Beam Search:** Keep top-`b` partial traces at each depth, expand `m` candidate next steps per beam, re-score all `b × m`, and prune back to `b`.
- **MCTS (Monte Carlo Tree Search):** Cycles through four phases—(1) **Selection** via UCT `Q(s,a) + c · P(a|s) · √N(s) / (1 + N(s,a))`, (2) **Expansion** of `m` next steps, (3) **Simulation/Eval** via rollout or PRM score, and (4) **Backpropagation** of reward `R` to update visit counts `N(s,a)` and mean values `Q(s,a)`.

```text
 MCTS 4-Phase Cycle Over Reasoning Steps:
   [Root x] ──(1. Select via UCT)──▶ [Node s_k]
                                        │
                          (2. Expand m candidates)
                                        ▼
                                   [Child s_{k+1}]
                                        │
                       (3. Eval via PRM / Rollout → R)
                                        │
   [Root x] ◀──(4. Backprop: update Q, N along path)──┘
```

- **Verifier-Guided Search:** Whenever your domain provides a **deterministic verifier**—unit test suites, compilers, SQL engines, or a **Lean 4** proof checker—prefer it over any neural reward model. Deterministic execution guarantees zero false positives.

### 3.3 Axis 2: Sequential Long-CoT (Internalized Search)

OpenAI's `o1`/`o3` series and open-weights `DeepSeek-R1` flipped the architecture: instead of driving search trees from an external Python loop, **train the model with reinforcement learning on verifiable outcomes so search happens natively inside the token stream.**

Inside a `<think>...</think>` span, an RL-trained reasoning model spontaneously emits hypothesis tests, edge-case checks, dead-end detections, and mid-stream backtracking (`"Wait, that violates the bound—let me try another substitution"`).

How tightly does token budget control accuracy? The `s1` paper (Muennighoff et al., 2025) proved it with **budget forcing**: suppress the `</think>` end token and append `"Wait"` whenever the model tries to stop early.

```text
 Model:  "... so the answer is 7. </think>"
                                  └──┬───┘
                    suppress token, inject "Wait."
 Model:  "... Wait. Re-check: 3 × 4 = 12, not 14.
          Correcting sign → answer is 5. </think>"   ✓
```

Crucially, **pretraining/RL and test-time compute are coupled**: forcing extra tokens on a non-reasoning base model mostly produces rambling. RL teaches the policy *how* to turn marginal thinking tokens into genuine accuracy gains.

**Why PRMs + External MCTS Struggled at Frontier Scale:**
The DeepSeek-R1 report explicitly listed PRMs and MCTS among failed frontier scaling attempts—a finding echoed across major labs for four engineering reasons:

1. **Ill-Defined Step Boundaries:** Textbook math splits cleanly into equations; debugging a distributed race condition or refactoring code does not.
2. **Prohibitive Supervision Cost:** Human step annotation (`PRM800K`) cannot scale to millions of trajectories, and Math-Shepherd MC rollouts explode training FLOPs.
3. **PRM Reward Hacking Under RL:** Optimize a policy against a neural PRM and it quickly exploits scorer artifacts—writing verbose, confident-sounding steps that score `0.99` while failing the task.
4. **Serving & KV-Cache Overhead:** Online MCTS explodes token-space branching and fragments batched GPU memory, whereas sequential long-CoT streams linearly at full KV-cache efficiency.

PRMs still serve well as *offline training data filters* and *inference-time rerankers*, but **outcome-based RL on verifiable rewards (RLVR)** won frontier model training:

| Dimension | Neural PRM + MCTS | Outcome RLVR (Long-CoT) |
| :--- | :--- | :--- |
| **Step Boundaries** | Must segment steps explicitly | Emergent inside raw token stream |
| **Supervision Cost** | Human labels or expensive MC rollouts | Binary final grader / unit tests |
| **Reward Hacking** | High under RL policy pressure | Low with deterministic verifiers |
| **2026 Role** | Offline filtering & reranking | Default frontier reasoning training |

How RLVR actually optimizes a base model to backtrack and scale thinking length without a PRM is the core subject of Chapter 21.

### 3.4 Compute-Optimal Allocation & Cost Math

Snell et al. (2024, *Scaling LLM Test-Time Compute Optimally*) compared FLOPs-matched budgets between a smaller base model using test-time compute and a **14× larger** single-pass model:

| Prompt Difficulty | Optimal Strategy | Why It Wins |
| :--- | :--- | :--- |
| **Easy (high pass@1)** | Sequential revision / low CoT | Fixes minor slips cheaply; avoids N× fan-out |
| **Medium (mixed pass@1)** | Adaptive CoT + verifier search | Smaller model beats **14× larger** model (>4× vs BoN) |
| **Hard / Knowledge gap** | Scale pretrained model size | Cannot amplify `0%` coverage or invent missing facts |

**The FLOPs crossover intuition:** Autoregressive decoding costs roughly `2 · P_active` FLOPs per generated token (where `P_active` is active parameters per forward pass). A `7B` model spending `2,800` total tokens across CoT revisions burns `2,800 × 2 × 7B ≈ 39.2 TFLOPs`—the exact same inference compute budget as a `14×` larger `98B` dense model emitting `200` tokens in a single pass (`200 × 2 × 98B = 39.2 TFLOPs`). On multi-step logic or debugging, those `2,800` scratchpad tokens often beat the `98B` one-shot pass; on `"Who won the 1994 World Cup?"`, the `98B` model wins easily.

In production, test-time compute shows up directly on your invoice as **output tokens** (hidden/encrypted thinking tokens are billed at full output rates). At an illustrative `10 USD / 1M` output tokens and ~95 tok/s decode:

```text
 Mode                 Output Toks   Wall Time*   Est. Cost / Req
 ───────────────────────────────────────────────────────────────
 Direct (no think)       200 tok       ~2.2 s       0.002 USD
 Low effort              800 tok       ~8.5 s       0.008 USD
 High effort (CoT)     6,200 tok      ~65.0 s       0.062 USD
 Heavy (k=8 × 8k)     64,500 tok     ~120+  s       0.645 USD
 ───────────────────────────────────────────────────────────────
 *Heavy runs k=8 long-CoT traces in parallel + synthesis pass.
```

Flipping a high-QPS endpoint from Direct to High-Effort CoT raises token cost **31×** and moves latency from interactive (`2.2 s`) to async-job territory (`65 s`). Dynamic query routing is mandatory.

---

## 4. What Ships in Production (2025–2026)

By 2025–2026, labs retired the split between separate chat and reasoning checkpoints. The shipping standard is a **unified hybrid model** exposing an adaptive effort dial—paired with a **Parallel + Sequential** tier for competition and research workloads.

| Provider / Family | Primary Control Surface | Hybrid / Heavy Mode |
| :--- | :--- | :--- |
| **OpenAI (`o3`, `GPT-5`)** | `reasoning_effort`: `minimal`/`low`/`medium`/`high` (`xhigh` tiers) | Unified chat+reason; `o3-pro` / Pro tiers scale heavy compute |
| **Anthropic (Claude 4.x)** | Adaptive `effort` (`low`/`medium`/`high`/`xhigh`); legacy `budget_tokens` | Auto-allocates depth; interleaved thinking between tool calls |
| **Google (Gemini 2.5 / 3)** | `thinking_level` (`minimal`..`high`); `thinkingBudget` on 2.5 | **Deep Think** parallel-hypothesis mode (IMO 2025 Gold: 35/42) |
| **Open Weights (Qwen3, DeepSeek)** | `enable_thinking`, `/think` vs `/no_think`; `V3.2` hybrid mode | Single checkpoint serves instant chat or `<think>` on demand |

**Four production shifts every LLM engineer must track:**

- **Qualitative Effort Replaced Hard Token Caps:** Early APIs (Claude 3.7 `budget_tokens`, Gemini 2.5 `thinkingBudget`) forced callers to guess token counts. Current APIs (OpenAI `reasoning.effort`, Claude Adaptive Thinking `output_config.effort`, Gemini 3 `thinking_level`) let the model scale depth organically within a qualitative tier—and newer Claude generations deprecated manual `budget_tokens` entirely.
- **Parallel + Sequential Heavy Modes:** Google DeepMind's **Gemini Deep Think** runs multiple long-CoT hypotheses simultaneously, cross-checks contradictions, and synthesizes a unified answer—achieving **IMO 2025 Gold-Medal standard (35/42 points, solving 5/6 problems in natural language)** alongside frontier competitive coding (IOI/ICPC). OpenAI's `o3-pro` applies the same parallel-consensus architecture to hard SWE and science workloads.
- **Open-Weights Hybrid Soft Switches:** **Qwen3** (`Qwen3-235B-A22B`, `Qwen3-30B-A3B`) serves fast and deep paths from one vLLM/SGLang deployment via `enable_thinking` plus per-turn `/think` and `/no_think` prompt tags. **DeepSeek-V3.2** unified `R1`'s RL reasoning with general chat and agentic tool use, exposing `reasoning_content` cleanly separated from final output.
- **Interleaved Tool-Use Thinking:** Modern agents do not think only once up front; Claude and OpenAI Responses APIs preserve encrypted reasoning state *across* tool calls so the model re-evaluates tool outputs mid-trajectory without restarting its scratchpad from scratch.
- **Streaming Thought Summaries for UX:** Because long CoT stalls Time-To-First-Visible-Token (TTFT) by 15–60 seconds, frontier APIs stream condensed *thinking summaries* (or raw `<think>` chunks on open-weights servers) over SSE so users see live progress instead of a frozen spinner.

**Production routing pattern** (dynamically sizing effort across providers):

```python
def select_effort(route: str) -> str:
    """Trade latency and token spend for reliability by route."""
    return {
        "lookup_or_format": "minimal",  # zero overthinking tax
        "standard_qa":      "low",      # interactive chat SLA
        "code_debug":       "medium",   # default eng workload
        "arch_or_proof":    "high",     # async high-stakes job
    }.get(route, "low")

# OpenAI Responses API (GPT-5 / o3)
resp = client.responses.create(
    model="gpt-5",
    reasoning={"effort": select_effort(query_class)},
    max_output_tokens=16384,  # leave headroom past thinking!
    input=user_prompt,
)

# Anthropic Messages API (Adaptive Thinking on Claude 4.x+)
msg = anthropic_client.messages.create(
    model="claude-sonnet-4-6",
    max_tokens=16384,
    output_config={"effort": "high"},
    messages=[{"role": "user", "content": user_prompt}],
)

# Google Gemini 3 API (qualitative thinking_level)
gem = genai_client.models.generate_content(
    model="gemini-3-pro",
    contents=user_prompt,
    config={"thinking_config": {"thinking_level": "medium"}},
)

# Self-hosted Qwen3 soft switch (single vLLM/SGLang pool)
tag = "/no_think " if query_class == "lookup" else "/think "
qwen_prompt = tag + user_prompt
```

---

## 5. Trade-Offs & Production Gotchas

| Paradigm | Scaling Axis | Latency & Cost | Best Fit |
| :--- | :--- | :--- | :--- |
| **Parallel Search** (`Best-of-N` / PRM) | Width (`N` traces) | High GPU concurrency; lower wall-clock if batched | Deterministic verifiers (unit tests, SQL, Lean 4) |
| **Sequential Long-CoT** (RL Reasoning) | Depth (`T` tokens) | Linear KV growth; high TTFT & output token bill | General math, multi-file debugging, agent planning |
| **Hybrid (Parallel + Seq)** | Width × Depth (`k × T`) | Extreme spend (10×–100×); minutes of latency | Olympiad proofs, security audits, hard SWE tickets |

### Five Production Gotchas That Bite Teams

1. **The Overthinking Tax & Billing Explosions:** Defaulting every route to `high` effort causes models to burn 3,000–6,000 thinking tokens verifying `"Convert this CSV to JSON"`. Because hidden/encrypted reasoning tokens are billed at full output-token rates, teams hit 10×–30× bill spikes and brutal Time-To-First-Visible-Token (TTFT). Track `reasoning_tokens / total_output_tokens` in telemetry and default simple intents to `minimal`/`low` or `/no_think`.
2. **Unfaithful Chain-of-Thought (Not a Safety Guarantee):** Anthropic's 2025 study (*Reasoning Models Don't Always Say What They Think*) planted subtle steering hints in prompts and checked whether frontier reasoning models (Claude 3.7 Sonnet, DeepSeek-R1) acknowledged them in their CoT. Reveal rates frequently fell **below 20%** on harder cues, and outcome-RL faithfulness gains quickly plateaued. Use CoT traces as *debugging telemetry*, never as an airtight safety monitor or compliance proof.
3. **KV-Cache Memory Blowup on Self-Hosted Clusters:** A single 20,000-token reasoning trace pins 20k KV-cache slots for the entire decode lifespan. On vLLM or SGLang, jumping from 500-token replies to 15,000-token traces cuts max concurrent batch size by 10×–20×—starving low-latency traffic unless you isolate reasoning requests onto dedicated worker pools.
4. **The Thinking-Token Truncation Cliff:** Passing `max_output_tokens=2048` on a `high`-effort prompt is a classic outage bug. The model burns all 2,048 tokens inside `<think>...</think>`, hits the length limit before emitting `</think>`, and returns an **empty final `content` string** while billing you for all 2,048 tokens. Size `max_output_tokens` generously past expected thinking depth and inspect `finish_reason == "length"` to retry at lower effort.
5. **Knowing When NOT to Use a Reasoning Model:** Never put **sub-300ms voice agents, IDE inline autocomplete, high-QPS intent classifiers, translation, or pure factual RAG lookup** on deep thinking modes. Extra thinking tokens cannot synthesize facts absent from weights or context—they only add latency and manufacture more persuasive hallucinations.

```text
 Quick Routing Rule of Thumb:
   Sub-second SLA or pure lookup?   ──▶ Non-reasoning / minimal
   Multi-step code or tool plans?   ──▶ Adaptive medium / high
   Verifier + high-stakes problem?  ──▶ Parallel + Seq (Heavy)
```

---

## 6. 60-Second Cheat Sheet

- **Core Bottleneck:** One Transformer pass has fixed `O(L)` serial depth; CoT turns the context window into writable scratchpad RAM giving `O(T)` sequential compute.
- **Two Scaling Axes:** Pretraining scales parameters/data up front (`C_train`); test-time compute scales **parallel search** (`Best-of-N`, verifiers, MCTS) and **sequential thinking tokens** (`Long-CoT`) dynamically per query.
- **Why RL Long-CoT Beat PRMs + MCTS:** Step boundaries blur outside math, step annotation is costly, and neural PRMs get reward-hacked under RL. Outcome-RL amortizes search directly into linear KV-cached decode.
- **Compute-Optimal Rule (Snell et al.):** Difficulty-adaptive test-time compute lets a smaller model beat a **14× larger** non-reasoning model on medium reasoning tasks—but never replaces pretraining scale for factual recall or zero-coverage frontier problems.
- **2025–2026 Playbook:** Ship unified hybrid models (`reasoning_effort`, adaptive `effort`, `thinking_level`, `/think` vs `/no_think`), route aggressively against the overthinking tax, reserve Parallel+Sequential Heavy tiers for high-stakes tasks, and never treat CoT as faithfully auditable.
- **Bridge to Chapter 21:** Knowing *why* internalized Long-CoT wins begs the training question: *how* do you RL-train a base model to backtrack, verify, and scale thinking length without reward hacking? Chapter 21 opens the hood on **RLVR, GRPO, DAPO, and GSPO**.

---

**Previous:** [19. Offline Preference Optimization (DPO, SimPO, KTO)](19-preference-optimization-dpo-and-beyond.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [21. RLVR, GRPO, DAPO, GSPO & Frontier Post-Training](21-rlvr-grpo-dapo-and-frontier-post-training.md)
