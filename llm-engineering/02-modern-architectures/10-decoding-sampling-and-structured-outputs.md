[← LLM Engineering Index](../README.md) · Chapter 10 of 44 · Track: Modern Architectures

# 10. Decoding, Sampling & Structured Outputs

> **Every Transformer block—GQA, MLA, SwiGLU, MoE, and hybrid long-context attention—stops one step short of text, emitting a `[V]` vector of raw logits. Decoding is the weight-free control policy that turns those scores into reliable prose, reasoning traces, or 100%-valid JSON—with production constrained decoding acting as a streaming lexer/parser state machine compiled into a 200k-bit SIMD bitmask applied to GPU logits in microseconds.**

---

## 1. The Engineering Problem

In Chapter 09, we saw how sparse and hybrid attention architectures carry state across million-token contexts. Yet after all 60–120 layers finish, `lm_head` outputs just one thing: a flat vector of unnormalized scores `z` of shape `[V]` (where `V ≈ 128k–256k` tokens). The neural network has an *opinion* over the vocabulary; it does not choose a token.

Picking that token is hard because generation is an **unstable autoregressive feedback loop**. Whatever token `x_{t+1}` you emit is appended to the context and conditions every future prediction. One overly random draw injects an incoherent token that derails the rest of the sequence; one overly rigid rule locks the model into a self-reinforcing loop.

Early sequence-to-sequence systems treated decoding as a pure search problem: find the highest-probability sequence. That split decoding into three distinct regimes:

- **Greedy decoding (`argmax`):** Picks the single highest logit every step. Fast and zero-overhead, but myopic—once a phrase enters the recent context, repeating it becomes locally highest-probability, trapping generation in verbatim loops (`"I am not sure. I am not sure."`).
- **Beam search:** Tracks `B_beam` candidate prefixes in parallel, scoring each by length-normalized cumulative log-probability `Σ log p(x_s | x_<s) / lp(t)`. Because beam search is a *stronger* likelihood maximizer than greedy, it actually makes open-ended text **worse**—finding bland, repetitive attractors more reliably (Holtzman et al., 2019). Worse still for modern LLM serving, `B_beam` multiplies KV-cache footprint and decode bandwidth by `B_beam×` across long contexts. Beam search therefore died for chat and reasoning LLMs, surviving mainly in low-entropy tasks with one right answer: machine translation, ASR transcription, and grammar correction.
- **Stochastic sampling:** Human writing does not sit at the maximum-probability mode—it oscillates through controlled surprise. Production chat and reasoning systems therefore **sample from the reliable head** of the distribution while **amputating the noisy 150k-token tail**—and, for agentic workflows, **masking out syntax-breaking tokens** so tool calls never fail JSON parsing.

```text
  Decoder       Objective     KV Cache   Sweet Spot / Failure Mode
  ===========   ===========   ========   =============================
  Greedy        Local max     1x         Fast, loops on long chains
  Beam Search   Global max    B_beam x   Translation/ASR; bland chat
  Sampling      Head draw     1x         Chat, code, reasoning, agents
```

The clean mental dichotomy: **maximize** when the output distribution is peaked around one right answer; **sample** when the distribution is broad and you want a coherent draw from it.

---

## 2. The Mental Model in One Picture

Every decoding knob—penalties, temperature, grammar constraints, and truncation—is a stateless or stateful transform on the **same logit vector `z`** before drawing one token index. Exact stage order matters:

```text
  context x_1..x_t -----------------------------------------------+
         |                                                        |
         v                                                        |
  +---------------------+                                         |
  | Transformer + lm_hd |  weights frozen; everything below       |
  +----------+----------+  is pure runtime control policy         |
             |  z in R^V (128k-256k raw logits)                   |
             v                                                    |
  1. [Penalties]   Rep / Freq / Pres / DRY edit z from history    |
             |                                                    |
             v                                                    |
  2. [Temperature] z <- z / tau  (rescale gaps, shape entropy)    |
             |                                                    |
             v                                                    |
  3. [FSM Bitmask] z[i] <- -inf if token i breaks JSON/CFG rule   |
             |     (200k-bit SIMD mask on GPU; illegal -> p = 0)  |
             v                                                    |
  4. [Softmax]     p = exp(z - max(z)) / sum(exp(z - max(z)))     |
             |                                                    |
             v                                                    |
  5. [Truncation]  Top-k -> Top-p (Nucleus) -> Min-p prune tail   |
             |                                                    |
             v                                                    |
  6. [Renorm+Draw] p' = p / sum(p_kept); x_{t+1} ~ Multinomial    |
             |                                                    |
             +-------- append x_{t+1} to context -----------------+
```

If you build compilers or backend pipelines, every stage maps directly to a systems primitive:

| Decoding Stage | Systems / Compiler Equivalent |
| :--- | :--- |
| **Penalties (Rep / DRY)** | Stateful bloom/trie filter throttling recent repeats |
| **Temperature (`τ`)** | Entropy gain dial (never deletes, only reshapes) |
| **FSM / PDA Bitmask** | Streaming lexer/parser compiled to a GPU SIMD mask |
| **Top-k / Top-p / Min-p** | Tail-latency outlier cutoff before weighted draw |
| **Jump-Forward Decode** | Constant-folding deterministic AST spans in `O(1)` |

---

## 3. How It Actually Works

### 3.1 The Sampling Pipeline & Concrete 5-Token Trace

Why does stage order matter? Applying penalties before temperature keeps penalty strength anchored to the model's native logit scale. Applying the **FSM grammar bitmask before softmax and truncation** is non-negotiable: illegal tokens become `-∞` (`p = 0.0`), so Top-k and Top-p never waste their candidate quota on syntax-invalid tokens.

Let's unpack each stage's exact math:

- **Repetition, Frequency, Presence & DRY Penalties:**
  - *Multiplicative repetition penalty (CTRL):* For any previously generated token `i`, divide positive logits (`z_i ← z_i / γ`) and multiply negative logits (`z_i ← z_i · γ`) with `γ ≈ 1.05–1.2`. Sign-awareness prevents dividing a negative logit from accidentally *raising* its score.
  - *Additive frequency & presence penalties (OpenAI-style):* `z_i ← z_i - α_freq · c_i - α_pres · 1[c_i > 0]`, where `c_i` is token `i`'s count so far. Presence applies a flat one-time nudge toward novel topics; frequency scales linearly with overuse.
  - *DRY (Don't Repeat Yourself) penalty:* Single-token penalties blindly punish legitimate syntax words (`return`, `the`, `"`). DRY instead scans recent history for multi-token suffix matches exceeding `allowed_length` (default `2`), resetting across sequence breakers (`\n`, `:`, `"`), and subtracts `multiplier · base^(match_len - allowed_len)` (typical `multiplier = 0.8`, `base = 1.75`) strictly from the token that would extend the loop:

```text
  Context ends with "...error in module A, retry"
  History already has "...error in module A, retry failed"
    match_len = 5, allowed_len = 2 -> exponent = 3
    penalty("failed") = 0.8 * (1.75^3) = 4.29 subtracted from z!
```

  Normal vocabulary stays untouched while verbatim paragraph loops die exponentially.
- **Temperature (`τ > 0`):** Divides every logit by `τ` before softmax. Because softmax is shift-invariant (`softmax(z + c) = softmax(z)`), only logit gaps `Δ = z_i - z_j` matter, mapping to probability ratios `exp(Δ / τ)`. As `τ → 0⁺`, mass collapses onto the argmax (greedy); `τ = 1` keeps the model's native distribution; as `τ → ∞`, `p` flattens toward uniform `1 / V`. Crucially, **temperature reshapes but never zeros out the 150k-token tail**—you still need truncation.
- **Truncation Filters (Top-k, Top-p, Min-p):**
  - *Top-k:* Keep the `k` highest-probability tokens. Fixed `k` misfires at both extremes—admitting junk tokens on high-confidence steps while chopping valid options on flat, open-ended steps.
  - *Top-p (Nucleus):* Sort descending and keep the smallest prefix whose cumulative probability reaches `p` (typically `0.90–0.95`). Adapts pool size to entropy, *but* when the model is uncertain or `τ > 1`, flattening pushes mass into the 150k-token tail so hitting `0.95` cumulative mass scoops up hundreds of low-probability junk tokens.
  - *Min-p:* Sets an adaptive floor relative to the top token's confidence: `p_floor = p_min · p_max` (typically `p_min = 0.05–0.10`), keeping every token with `p_i ≥ p_floor`. When the model is confident (`p_max = 0.85`), `p_floor = 0.085` ruthlessly prunes weak runners-up; when uncertain (`p_max = 0.25`), `p_floor = 0.025` widens the pool *without* admitting `0.001` garbage at high temperature.

Here is the core post-penalty sampling step in 10 lines of PyTorch:

```python
# z: [V] penalized logits, valid_mask: [V] bool from FSM/PDA
z = z / tau
z = z.masked_fill(~valid_mask, float("-inf"))     # mask pre-softmax!
p = torch.softmax(z, dim=-1)

# Min-p truncation: scale cutoff relative to peak confidence p_max
p_floor = min_p * p.max(dim=-1, keepdim=True).values
p = torch.where(p >= p_floor, p, torch.zeros_like(p))
p = p / p.sum(dim=-1, keepdim=True)               # renormalize
next_token = torch.multinomial(p, num_samples=1)  # stochastic draw
```

Now trace a **concrete 5-token step** (`τ = 1.25`) where `"the"` already appeared twice (`c = 2`, `α_freq = 0.5`, `α_pres = 0.4` → penalty `-1.4`):

```text
  Token   z_raw  z_pen  z/1.25    p     cum_p   Min-p(0.10)
  ======  =====  =====  ======  =====   =====   ===========
  Paris    4.0    4.0    3.20   0.539   0.539   KEEP (>=0.054)
  Lyon     3.0    3.0    2.40   0.242   0.782   KEEP (>=0.054)
  Nice     2.2    2.2    1.76   0.128   0.909   KEEP (>=0.054)
  the      2.4    1.0    0.80   0.049   0.958   DROP (< 0.054)
  banana   0.8    0.8    0.64   0.042   1.000   DROP (< 0.054)

  Filter verdict on identical probabilities (p_max = 0.539):
    Top-k (k=2):    keeps {Paris, Lyon}        -- chops valid Nice!
    Top-p (p=0.95): keeps {Paris..the} (0.958) -- scoops junk "the"!
    Min-p (0.10):   floor = 0.054 -> keeps {Paris, Lyon, Nice}

  Renormalize Min-p survivors (sum = 0.909):
    p' = [Paris: 0.593, Lyon: 0.266, Nice: 0.141] -> Multinomial()
```

Look closely at `"the"`: `Top-p = 0.95` was forced to admit it because `0.909 < 0.95`, while `Top-k = 2` severed legitimate city `"Nice"`. **Min-p** scaled its floor to `p_max` and drew the cut in the exact semantic gap.

### 3.2 Logprobs & Confidence Calibration

Returning per-token `log p_i = log_softmax(z)_i` alongside emitted text unlocks four core production patterns beyond generation:

- **Zero-shot classifiers & routers:** Extract `log p("Yes")` vs. `log p("No")` (or class label IDs) in a single prefill forward pass (`max_tokens = 1`) to get continuous decision scores instead of brittle string matches.
- **Pointwise & listwise rerankers:** Score candidate RAG chunks by the log-probability of a relevance token, giving smooth recall/precision thresholds.
- **Uncertainty & hallucination signals:** Sequence perplexity `exp(-mean(log p_t))` and per-step Shannon entropy `H = -Σ p_i log p_i` flag low-confidence spans for human escalation or retrieval fallback.
- **On-policy RL (GRPO / PPO):** Policy-gradient updates compute importance ratios `π_new(x_t) / π_old(x_t) = exp(log p_new - log p_old)` directly from rollout logprobs—making exact inference-vs-training logprob alignment essential to prevent training collapse.

**The RLHF calibration trap:** Pretrained base models trained with cross-entropy (a strictly proper scoring rule) are surprisingly well-calibrated—a `0.70` probability token is right ~70% of the time. **Post-trained RLHF/DPO chat models are notoriously overconfident.** Reward optimization sharpens logits onto confident assistant phrasing, collapsing entropy so wrong answers routinely carry `p = 0.98–0.99`:

```text
  Binary classifier prompt -> raw RLHF logits: Yes=3.5, No=0.0
    Raw exp(logprob):     p(Yes) = 0.971  (dangerously overconfident!)
    Post-hoc tau_cal=2.8: p(Yes) = 0.777  (calibrated to true acc.)
```

Never plug raw chat-model `exp(logprob)` into risk thresholds or automated approval gates without fitting a post-hoc **temperature scaler** `τ_cal` on a labeled holdout set.

### 3.3 Constrained Decoding: Compiled FSMs, PDAs & Jump-Forward

In production APIs, prompting `"Output ONLY valid JSON"` still fails ~1–5% of the time on edge-case escaping, truncated keys, or stray markdown fences. **Constrained decoding** eliminates syntax errors by construction: compile the JSON Schema, regex, or EBNF grammar into an automaton, and at every step set `z[i] = -∞` for every token `i` that cannot advance the automaton cleanly.

- **FSM vs. Pushdown Automaton (PDA):** Regular expressions and flat key-value objects compile into a **Finite-State Machine (FSM)**. Arbitrarily nested JSON objects, arrays, and programming languages (SQL, Python) are **Context-Free Grammars (CFGs)** requiring a **Pushdown Automaton (PDA)**—an FSM paired with a recursion stack.
- **The BPE Token-Boundary Problem:** Subword tokenizers do not align with grammar characters. A single BPE token like `": "` or `"},\n"` crosses three grammar transitions at once, while a valid JSON value `"Paris"` may split across `"Pa"` and `"ris"`. A constrained decoder cannot parse character-by-character after sampling; it must know *for every token in the `128k–256k` vocabulary* whether walking its byte sequence from the current automaton state remains valid:

```text
  JSON chars:    {  "  c  i  t  y  "  :     "  P  a  r  i  s  "  }
  BPE tokens:   [{"][city][": "][Pa][ris]["}]
                           ^^^^
            1 token spans 3 grammar transitions (key_end -> val_open)
```
- **How XGrammar hits `< 50 μs/step`:** Checking `200,000` tokens against a PDA stack on every decode step would bottleneck the GPU. **XGrammar** partitions the vocabulary at schema-compilation time:
  1. **Context-independent tokens (>99% of `V`):** Tokens whose validity depends *only* on the current PDA rule state, independent of what sits deeper on the recursion stack. XGrammar precomputes their valid-token sets into a compressed **adaptive token-mask cache** per state.
  2. **Context-dependent tokens (<1% of `V`):** Usually closing delimiters (`}`, `]`, `",`) whose validity depends on inspecting the runtime stack. Only this tiny slice is evaluated dynamically per step.
  The runtime overlaps CPU mask assembly asynchronously behind GPU layer execution, then launches a vectorized kernel applying the packed `[ceil(V/32)]` int32 **SIMD bitmask** (~25 KB for `V = 200k`) straight onto GPU logits:

```text
  GPU Stream: [Transformer Layers 0..L] -> [lm_head] -> [SIMD Mask]
                    (overlapped!)                           ^
  CPU Thread: [Advance PDA stack] -> [Lookup >99% cache] ---+
              [Check <1% ctx-dep] -> [Pack 25 KB bitmask]
```

```python
# Conceptual GPU logit-mask kernel (packed int32 bitmask, ~25 KB)
# logits: [V], bitmask: [ceil(V / 32)] computed async on CPU
word_idx = token_id >> 5          # token_id // 32
bit_pos  = token_id & 31          # token_id % 32
is_valid = (bitmask[word_idx] >> bit_pos) & 1
logits[token_id] = logits[token_id] if is_valid else float("-inf")
```

- **Jump-Forward / Compressed FSM Decoding (SGLang):** Masking prevents invalid tokens, yet still wastes memory-bound GPU forward passes generating 100%-deterministic boilerplate like `{"status": "` or `", "score": `. By **compressing singular-transition edges** in the FSM into multi-character spans, SGLang detects whenever only one valid string can follow, skips the GPU decode steps entirely, appends the deterministic text in `O(1)`, and batches its KV-cache update via **RadixAttention**—cutting structured JSON latency by 2–3× on schema-heavy payloads:

```text
  Normal masked decode:  7 separate GPU forward passes (HBM-bound)
    "{" -> "\"status\"" -> ":" -> " \"" -> "ok" -> "\"" -> "}"

  Compressed FSM Jump-Forward:  1 GPU decode + 1 batched KV extend!
    [JUMP: '{"status": "'] -> GPU samples "ok" -> [JUMP: '"}']
```

- **Token Healing:** When a prompt or forced prefix ends mid-BPE boundary (e.g., `{"url": "https:` where `://` normally merges with `:` into one token), naively continuing from `:` forces a low-probability token split that degrades accuracy. Token healing backs up one token, constrains the next sampled token to start with that prefix, and lets the model emit its natural merged BPE token:

```text
  Naive seam:    [https][:] + [//][site]   (split breaks BPE prior)
  Token healed:  [https]    + [://][site]  (back up 1 tok -> natural!)
```

- **Composability with Speculative Decoding:** Everything above defines the exact *target* next-token distribution (masked or unmasked). In serving engines (Chapter 29), **speculative decoding** accelerates drawing from this exact distribution by running a small draft model (using the same FSM bitmask) and verifying `k` draft tokens in one parallel target forward pass—preserving output semantics provably identically.

---

## 4. What Ships in Production (2025–2026)

Structured outputs and specialized reasoning-model sampling presets are now baseline infrastructure across every frontier serving stack:

| Stack / Provider | Default Engine / Surface | Key Production Capability |
| :--- | :--- | :--- |
| **vLLM** | `auto` (**XGrammar** primary) | Cached PDA bitmasks; `guidance` / `outlines` opts |
| **SGLang** | **XGrammar** + Compressed FSM | Jump-Forward + RadixAttention; `--grammar-backend` |
| **OpenAI API** | `response_format` (`strict`) | Server-side CFG decoding for JSON Schema & tools |
| **Anthropic Claude** | `output_config.format` + Tools | Free-form thinking separated from strict JSON/tools |
| **Google Gemini** | `responseSchema` + MIME type | Broad JSON Schema (`anyOf`, recursive refs, order) |

**Four concrete 2025–2026 production realities to know cold:**

- **XGrammar vs. `llguidance` vs. Outlines:** **XGrammar** (MLC-AI) is the default high-throughput engine in both vLLM (`--structured-outputs-config.backend auto`; legacy `lm-format-enforcer` removed) and SGLang—delivering top per-token speed on recurring schemas and recursive CFGs once cached. **llguidance** (Microsoft's Guidance engine) computes token masks lazily with near-zero compilation overhead, making it the superior choice (`--grammar-backend llguidance` in SGLang, `guidance` in vLLM) for multi-tenant agentic workloads where every request supplies a fresh dynamic schema. **Outlines** (Dottxt) pioneered FSM token indexing but now sits as a secondary backend due to heavier upfront compilation and weaker recursive CFG support.
- **Reasoning-model sampling flipped the old intuition:** Many engineers still instinctively set `τ = 0` for math and code. Frontier RL-trained reasoning models explicitly warn against it:
  - **DeepSeek-R1:** Officially recommends `τ = 0.6` (range `0.5–0.7`), `top_p = 0.95`, `min_p = 0`—warning that greedy (`τ = 0`) triggers infinite `<think>` repetition loops and incoherence. In self-hosted stacks, pair with `--reasoning-parser deepseek_r1` so thinking tokens stay cleanly separated from final payloads.
  - **Qwen3 (Thinking Mode):** Officially recommends `τ = 0.6`, `top_p = 0.95`, `top_k = 20`, `min_p = 0` for precise coding/tool use (and `τ = 1.0` for general reasoning), vs. `τ = 0.7`, `top_p = 0.8`, `top_k = 20`, `presence_penalty = 1.5` in non-thinking mode. Its model card explicitly states **"DO NOT use greedy decoding"** due to accuracy collapse and endless loops.
  - **OpenAI o3 / o4-mini:** Lock sampling knobs server-side (ignoring or rejecting user `temperature`/`top_p`) so misconfigured clients cannot destabilize internal reasoning trajectories.
- **Why reasoning models hate greedy:** At `τ = 0`, one wrong early step inside a 10k-token chain of thought is permanently locked in with zero escape path, and long greedy trajectories slide into repetition attractors. Moreover, test-time scaling via majority voting (self-consistency) requires stochastic diversity across rollouts.
- **Cloud API JSON Schema subsets still diverge:** OpenAI strict mode requires every property listed in `required` with `additionalProperties: false` and restricts keywords like `minLength`; Gemini supports `anyOf` unions, numeric bounds, recursive refs, and preserves declared property order; Anthropic natively decouples extended thinking blocks from strict final JSON/tool schemas.

---

## 5. Trade-Offs & Production Gotchas

**Recommended sampling presets by workload:**

| Workload | `τ` (Temp) | Truncation | Key Notes |
| :--- | :--- | :--- | :--- |
| **Extraction / Tool Calls** | `0.0–0.2` | `top_p = 1.0` | Pair with strict JSON Schema mask |
| **Chat / General Coding** | `0.4–0.7` | `top_p = 0.9` | Mild penalties only if loops appear |
| **Creative Writing** | `0.9–1.2` | `min_p = 0.05–0.1` | Min-p + DRY beats Top-p at high `τ` |
| **Reasoning (`<think>`)** | `0.6` | `top_p = 0.95` | Never greedy; `top_k = 20` on Qwen3 |

**Constrained-decoding backend trade-offs:**

| Backend | Cold-Start TTFT | Per-Token Overhead | Recursive CFGs |
| :--- | :--- | :--- | :--- |
| **XGrammar** | Moderate (cached) | Lowest (`< 50 μs`) | Strong (PDA) |
| **llguidance** | Near-zero (lazy) | Very low | Strong (CFG) |
| **Outlines** | High (FSM build) | Low once cached | Limited (FSM) |
| **Prompt-only** | Zero | Zero | Unreliable (~95–99%) |

**Five production gotchas that catch Senior SWEs off guard:**

- **`temperature = 0` is STILL non-deterministic on GPUs!** Sending the exact same prompt to an inference server at `τ = 0` routinely returns different completions. As Thinking Machines Lab demonstrated in September 2025 (*Defeating Nondeterminism in LLM Inference*), individual GPU kernels are normally run-to-run deterministic—the true culprit is **lack of batch invariance** under continuous dynamic batching. Floating-point addition is non-associative (`(a + b) + c ≠ a + (b + c)`), so RMSNorm, GEMM, and FlashAttention change reduction order depending on how many concurrent requests share your batch (compounded in MoE models by top-k routing tie-breaks!):

```text
  Same prompt, tau=0, different live server load:
    Batch B=1  -> step 14 logits: [A: 6.1002, B: 6.1001] -> picks A
    Batch B=64 -> step 14 logits: [A: 6.1000, B: 6.1002] -> picks B
                  (1-ULP reduction shift flips argmax -> diverges!)
```

  True bit-exact determinism requires **batch-invariant kernels**, which impose a measurable throughput penalty—so only enable them for strict compliance, debugging, or on-policy RL alignment.
- **Schema-induced reasoning degradation ("Let Me Speak Freely"):** Tam et al. (EMNLP) showed that enforcing strict JSON constraints *during* multi-step reasoning measurably drops math and logic accuracy—both because syntax bookkeeping steals capacity and because schemas placing `"answer"` before `"reasoning"` turn Chain-of-Thought into a blind zero-shot guess. **Production rule:** Never constrain the model *before* it thinks. Decouple reasoning from formatting:

```text
  BAD:  [FSM mask from token 0] -> {"answer": "42", "reason": "..."}
  GOOD: <think> free-form CoT </think> -> [FSM mask ON] -> valid JSON
```

  If you do not have native thinking tags, either put `"reasoning"` as the first key in your schema or split hard tasks into a 2-stage Reason (free text) → Extract (strict JSON) pipeline.
- **JSON whitespace & BPE seam traps:** Rigid grammars that disallow optional spaces or newlines force BPE tokenizers off high-probability merged tokens (`": "`, `",\n  "`) onto awkward single-character splits—degrading output quality. Worse, overly permissive whitespace rules can trap a confused model into emitting spaces or `\n` indefinitely until `max_tokens`. Always bound whitespace repetitions in custom grammars and set explicit `max_tokens`.
- **First-request grammar compilation cold-start latency:** Compiling a large recursive JSON Schema into a PDA/FSM index can stall TTFT by hundreds of milliseconds to seconds on the first request. Pre-warm static tool schemas at server startup, key your cache by canonical schema hash, or route high-cardinality dynamic schemas to `llguidance`.
- **Hard-masking refusal deadlocks:** Because `-∞` masking forces the model to choose *some* schema-valid token even when input data is missing or contradictory, strict schemas silently turn honest uncertainty into fabricated values. Always model optional fields as nullable (`string | null`) and include an explicit `error` or `refusal` union variant in production schemas.

---

## 6. 60-Second Cheat Sheet

- **Exact pipeline order:** `Logits → Penalties (Rep/Freq/Pres/DRY) → Temperature (z/τ) → FSM Bitmask (-∞) → Softmax → Truncation (Top-k / Top-p / Min-p) → Renormalize → Multinomial Draw`. Always apply grammar masks *before* softmax and truncation.
- **Maximize vs. sample:** Greedy and beam search maximize likelihood (good for translation/ASR, degenerate + `B_beam×` KV-cache bloat for chat/reasoning). Sample from the head and amputate the tail—**Min-p** (`p_floor = p_min · p_max`) scales with peak confidence and cleanly beats Top-p at high temperatures.
- **Logprobs are powerful but miscalibrated:** Use logprobs for 1-pass classifiers, rerankers, uncertainty flags, and RL ratios—never trust raw RLHF chat probabilities without post-hoc temperature calibration.
- **Constrained decoding at microsecond overhead:** **XGrammar** (default in vLLM/SGLang) precomputes >99% context-independent tokens into an adaptive SIMD bitmask cache; **llguidance** wins cold-start TTFT for dynamic per-request schemas; **SGLang Compressed FSM / Jump-Forward** skips deterministic JSON boilerplate in `O(1)`.
- **Two frontier rules that prevent 80% of incidents:** (1) Never run greedy (`τ = 0`) on DeepSeek-R1/Qwen3 reasoning chains (use `τ = 0.6, top_p = 0.95`), and remember `τ = 0` is still non-deterministic without batch-invariant kernels; (2) Never constrain a model *before* it thinks—decouple free-form reasoning from schema-constrained final output.

---

**Previous:** [09. Long Context, Sparse & Hybrid Linear/SSM Attention](09-long-context-sparse-and-hybrid-attention.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [11. Frontier Architecture Blueprints (2026) & Multimodal Omni](11-frontier-architecture-blueprints-and-multimodal.md)
