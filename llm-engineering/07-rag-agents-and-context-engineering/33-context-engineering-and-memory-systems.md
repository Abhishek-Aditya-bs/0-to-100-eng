[← LLM Engineering Index](../README.md) · Chapter 33 of 44 · Track: RAG, Agents & Context Engineering

# 33. Context Engineering, Compaction & Memory Systems

> **Context Engineering is OS virtual memory management for a probabilistic CPU: the context window is L1 RAM, the filesystem scratchpad is L2 swap, long-term stores are disk, and prompt caching is cache-line alignment.** In 2026, agent quality and unit economics are decided less by clever phrasing than by what enters, stays in, and gets evicted from the active window on every turn.

---

## 1. The Engineering Problem

Chapter 32 gave the model tools, sandboxes, and durable execution loops. Once an agent runs 30 turns of `grep`, `cat`, test runs, and web lookups, a new bottleneck dominates both accuracy and spend: **your context window fills with rotting intermediate debris**.

In 2023–2024, teams treated prompting as static string crafting for single-shot completions. In 2025–2026, autonomous agents run at roughly a `100:1` input-to-output token ratio where **Context Engineering**—dynamically assembling the smallest set of high-signal tokens before every LLM call—has replaced manual prompt engineering.

Even with `200K–1M` advertised context windows, "just stuff everything in" fails for four concrete systems reasons:

- **Context Rot (soft degradation before overflow):** Chroma's July 2025 study across 18 frontier models showed accuracy dropping steadily as input length grows—even on simple lookup and copy tasks well below hard token limits. Attention spreads thinner across long sequences, and semantically similar distractors actively pull weight away from the true answer.
- **Context Poisoning & Clash:** A single early hallucination, stale file read, or superseded hypothesis stays in history and biases every later turn. When two tool outputs disagree (e.g., an outdated doc chunk vs. live code), models often split the difference or follow the wrong source.
- **Context Distraction & Tool Confusion:** Dumping 40KB of raw `npm` logs or 50 overlapping tool schemas buries core user constraints under low-signal tokens, causing skipped instructions and wrong tool picks.
- **Quadratic-Feeling Prefill & Cost Explosion:** Every unpruned turn re-sends the entire prior trajectory. Carrying `150K` dead tokens across a 30-turn agent loop drives `~5–10×` jumps in USD spend and time-to-first-token (TTFT) latency—making long-horizon agents economically unshippable.

Reliable agents therefore manage context like scarce OS memory using four core pillars: **Write** (externalize state to scratchpads/memory), **Select** (page in only relevant facts and tools), **Compress** (prune tool dumps and compact old turns), and **Isolate** (offload noisy search to clean subagents).

---

## 2. The Mental Model in One Picture

A production agent arranges its active window for **prefix cache hits** (immutable head, append-only body) while paging cold, noisy, or cross-session data across four memory tiers.

```text
  L1: WORKING MEMORY (Active Context Window · Prefix-Aligned)
  +----------------------------------------------------------------+
  | [1] Static System Prompt + Frozen Tool Schemas   (KV CACHED)   |
  | [2] Pinned Repo Map / Core Docs / Policy Rules   (KV CACHED)   |
  | [3] Compaction Checkpoint (if compacted)         (KV CACHED)   |
  | [4] Append-Only Turn History (batched pruning)   (KV CACHED)   |
  | [5] Dynamic Tail: Current Query, Time, Live Diff (UNCACHED)    |
  +----------+-----------------------+------------------+----------+
             |                       |                  |
   Write/Swap| (large logs/plans)    | Isolate          | Select/Sync
             v                       v                  v
  +--------------------+  +---------------------+  +---------------+
  | L2: SWAP SPACE     |  | SUBAGENT SANDBOXES  |  | DISK: LONG-   |
  | Filesystem Context |  | Fresh Context RAM   |  | TERM MEMORY   |
  | - plan.md          |  | - 60K noisy grep    |  | - Episodic    |
  | - /tmp/pytest.log  |  | - 10 web pages      |  | - Semantic KG |
  | Pass path+preview  |  | Return 500-tok brief|  | - Procedural  |
  +--------------------+  +---------------------+  +---------------+
```

Read this diagram like a systems architect: **keep L1 lean, immutable at the front, and high-signal.** Oversized observations swap to L2 disk; messy exploration runs in isolated subagent address spaces; cross-session knowledge lives in indexed long-term stores and pages into L1 only when needed.

---

## 3. How It Actually Works

### 3.1 Prompt Caching Economics & Prefix Hygiene

Chapter 28 covered how inference engines reuse prefilled KV blocks via RadixAttention and prefix caching. At the application layer, **KV-cache hit rate is the #1 cost and TTFT latency lever in agent engineering**.

Autoregressive KV caches match strictly from token `0` onward. Mutating a **single token** near the front of the prompt—a live timestamp (`2026-04-12 14:02:11`), a per-request UUID, unsorted JSON dictionary keys in tool definitions, or dynamically adding/removing tools mid-session—invalidates the cache for every downstream token.

To sustain `80%–95%` cache hit rates in production, enforce four prefix-hygiene rules:

1. **Freeze the prefix head:** Place static system instructions, deterministically sorted tool schemas, and stable repo/policy context at the top, adding explicit cache breakpoints where the provider API requires them.
2. **Keep conversation history append-only:** Never mutate earlier turns in place on normal steps; move volatile metadata (current clock, git branch, retry count) to the **tail** of the latest user or tool turn.
3. **Serialize deterministically:** Sort JSON keys, tool arrays, and injected memory blocks in a fixed canonical order so byte-for-byte tokenization never drifts across turns.
4. **Mask actions instead of mutating tools:** When workflow state restricts legal actions, keep the tool-schema prefix frozen and block disallowed tools via decode-time logit masking (Manus's state-machine trick) or harness-side validation. On self-hosted clusters (Chapter 29), pair this with prefix-aware sticky routing so turn `t+1` lands on the replica holding the warm KV blocks.

| Provider | Read Discount | Write / Storage | TTL & Mode |
| :--- | :--- | :--- | :--- |
| **Anthropic** | `90%` off (`0.1×`) | `1.25×` / `2.0×` write | Explicit; 5m or 1h |
| **OpenAI** | `50%–90%` off | No extra write fee | Automatic; ~5m–24h |
| **Gemini Implicit** | `75%–90%` off | No storage fee | Automatic; best-effort |
| **Gemini Explicit** | Up to `90%` off | Hourly storage fee | Pinned custom TTL |

Even with Anthropic's `1.25×` write markup, break-even happens on the **second turn**. Watch TTL economics on slow loops, too: if a Human-in-the-Loop approval (Chapter 32) or a long test suite pauses execution for 6 minutes on a 5-minute TTL cache, the prefix evicts and the next turn re-pays write cost. Paying `2.0×` upfront for a 1-hour TTL wins whenever sessions span multiple pauses or human reviews.

Across a 30-turn coding agent starting with a `20K`-token static prefix and adding `4K` tokens per turn (`136K` tokens on turn 30; `2.34M` cumulative input tokens at a `3.00 USD / 1M` base rate), prefix hygiene transforms unit economics:

```text
  30-Turn Agent Input Spend (20K prefix + 4K/turn = 2.34M total)
  =================================================================
  Case A: Cache-Busted (live timestamp in system prompt)
    Uncached prefill : 2.340M x 3.00 USD = 7.02 USD  (0% hit rate)

  Case B: Prefix-Cached (append-only, 90% read off, 1.25x write)
    Cache writes     : 0.136M x 3.75 USD = 0.51 USD
    Cache reads      : 2.204M x 0.30 USD = 0.66 USD
    Total input cost :                     1.17 USD (94.2% hit!)
  -----------------------------------------------------------------
  Result: 6.0x (83%) cheaper + 3-5x faster TTFT. On 150K repo
  sessions, busting cache jumps spend by ~8-10x per trajectory.
```

### 3.2 Observation Pruning, Compaction & Filesystem-as-Context

Prefix caching cuts cost per token, but it **does not cure Context Rot**. Attention still degrades as dead tool outputs pile up. Production harnesses therefore combine three compression layers—timed carefully so they do not thrash the KV cache on every turn:

```text
  Cache-Friendly Compression Lifecycle (Watermarks, Not Every Turn)
  =================================================================
  Turns 1-12   : Append-only -> ~90%+ KV cache hits every turn
  Turn 13      : Hit soft watermark (~50K) -> batch-clear old tool
                 results from turns 1-8 (1 cache rebuild, -55% tok)
  Turns 14-24  : Append-only again -> high KV hit rate resumes
  Turn 25      : Hit hard watermark (~75-85% budget) -> structured
                 compaction checkpoint -> fresh clean L1 segment
```

- **Observation Pruning (Tool-Result Clearing):** The cheapest, highest-ROI compression step. Once the model has parsed a `15KB` file dump or search result and recorded its next step, future turns rarely need the raw bytes. Replace tool outputs older than the last `k` turns with a one-line structural placeholder (`[cleared: read_file auth.py, 412 lines]`). This typically cuts `40%–65%` of context tokens with zero accuracy loss while preventing the model from hallucinating that it never ran the tool.
- **Structured Compaction (Rolling Summarization):** When active tokens reach `70%–85%` of your effective quality ceiling (often `80K–150K` tokens—well below a `1M` hard cap), pause and fold older turns into a **typed handoff schema** rather than vague prose:

```text
  Structured Compaction Handoff Schema (preserve exact handles!)
  +--------------------------------------------------------------+
  | goal           : Exact user objective & acceptance criteria  |
  | verified_facts : Proven findings with file:line citations    |
  | files_touched  : Paths edited + current diff / test status   |
  | constraints    : Negative rules ("do NOT modify billing/")   |
  | open_blockers  : Exact error codes, failing tests, unknowns  |
  | next_steps     : Concrete ordered actions to resume cleanly  |
  +--------------------------------------------------------------+
```

- **Filesystem-as-Context (L2 Swap & Scratchpads):** Never stream a `40KB` build log, SQL export, or HTML scrape straight into RAM. Write oversized payloads to disk and return only a compact pointer + head/tail preview so the agent can `grep` or slice specific lines on demand:

```text
  Tool Output Offloaded to L2 Swap (220 tokens vs. 12,000 raw)
  +--------------------------------------------------------------+
  | status : exit_code=1 (3 failed, 142 passed)                  |
  | file   : /tmp/run_014_pytest.log (48.2 KB, 1,180 lines)      |
  | tail   : FAILED tests/auth_test.py::test_jwt_expiry - ...    |
  | hint   : Use read_file(path, start, end) or grep for details |
  +--------------------------------------------------------------+
```

Pair output offloading with explicit agent scratchpad files (`plan.md`, `findings.md`). Writing structured state to disk survives compaction cleanly and lets the agent recover exact decisions after a window reset.

Three engineering invariants separate clean compaction from amnesia:

- **Pre-compaction memory flush:** Before compacting, give the agent one silent turn to flush key findings or decisions to disk (`notes.md`) or long-term memory so nothing valuable vanishes.
- **Verbatim root-goal anchoring:** Never summarize the original user specification repeatedly across 3–4 compactions (iterative summarization drifts like JPEG re-compression); re-pin the original goal and hard constraints verbatim.
- **Tool-pair boundary safety:** Always cut compacted spans *between* complete `(assistant tool_use, user tool_result)` pairs—splitting a pair causes strict provider APIs to reject the next request with schema errors.

### 3.3 Context Isolation via Subagents

Noisy exploration is the fastest trigger of Context Rot. Grepping 40 files to trace one middleware path, or reading 10 docs pages to confirm a flag, dumps `40K–80K` tokens of dead-end debris into the orchestrator's working memory.

The fix is **context isolation**: spawn a subagent with a **fresh context window**, a tight read-only toolset, and a hard step budget. The subagent absorbs the entire 60K-token search storm inside its ephemeral RAM and returns only a `~500`-token structured synthesis (verified answer + exact `file:line` citations or URLs) to the parent.

```text
  Orchestrator L1 (Clean)            Subagent L1 (Ephemeral)
  +------------------------+         +-----------------------------+
  | Task + Clean Plan (18K)|--brief->| Fresh window (0K prior)     |
  |                        |         | - 14 grep calls     (+22K)  |
  |                        |         | - 9 file reads      (+38K)  |
  | Appends crisp brief    |<-500tok-| Distills structured answer  |
  | Total L1: 18.5K (sharp)|         | Process exits; 60K freed!   |
  +------------------------+         +-----------------------------+
```

Know when *not* to isolate: when multiple steps tightly share evolving edits to the same module, splitting them across subagents causes the telephone-game drift warned about in Chapter 32. Isolate **high-fanout, read-heavy, or independent verification** tasks; keep tightly coupled editing in one clean context backed by filesystem scratchpads.

### 3.4 Long-Term Memory Systems & Temporal Validity

Compaction and L2 scratchpads solve **within-session** state; production assistants also need continuity **across sessions, days, and teams**. Engineering memory systems map cleanly onto four cognitive tiers:

| Memory Tier | Scope & TTL | Storage Backing | Injection Pattern |
| :--- | :--- | :--- | :--- |
| **Working** | Active session | Context + KV cache | Direct L1 prompt |
| **Episodic** | Past sessions | Vector + trace DB | Top-k task recall |
| **Semantic** | User/org facts | Hybrid vec + temp KG | Session-start block |
| **Procedural** | Rules & skills | Repo files / registry | Pinned prefix / load |

- **Working Memory:** The active window (L1 RAM)—ephemeral, bounded, zero-latency.
- **Episodic Memory:** Distilled trajectories of past tasks and resolved incidents (*"Last Tuesday we fixed the Redis timeout by raising pool size to 64"*).
- **Semantic Memory:** Extracted user preferences, domain facts, and entity links (*"Team deploys on EKS in `us-west-2`; strict SOC2 logging"*).
- **Procedural Memory:** Durable instructions, repo rules (`CLAUDE.md`, `AGENTS.md`), learned skills (Chapter 34), and verified few-shot examples.

Naive long-term memory—embedding every chat turn into an append-only vector DB—**silently rots**. When a user migrates from ECS to EKS or deprecates API v1, cosine similarity retrieves both old and new chunks, forcing the model to guess which fact is current.

Production memory engines split **write** and **read** paths to prevent rot without adding chat latency:

1. **Async Write Path (Consolidation):** Out of band (after turn or session end), a lightweight extractor pulls atomic facts, searches existing memories for the same entity/relation, and emits `ADD`, `UPDATE`, or `NOOP`.
2. **Bi-Temporal Invalidation:** Rather than deleting old facts or letting duplicates pile up, edges carry both **event validity** (`valid_from`, `valid_until`) and **ingestion time** (`recorded_at`):

```text
  Bi-Temporal Edge Update (Fact Evolution Without Silent Rot)
  ================================================================
  Old edge: (User) -[DEPLOYS_ON]-> (ECS)
            valid_from: 2024-03-01 | valid_until: 2026-01-14
            recorded_at: 2024-03-02 (invalidated, NOT deleted)

  New edge: (User) -[DEPLOYS_ON]-> (EKS)
            valid_from: 2026-01-15 | valid_until: NULL (active)
            recorded_at: 2026-01-15
```

3. **Bounded Read Path:** Normal queries filter `WHERE valid_until IS NULL` (preserving historical auditability when asked *"what did we run in Q4?"*), rank by `semantic_relevance × recency_decay`, cap output to a tight token budget (`~1K–2K` tokens), and inject at **session start** so the prompt prefix remains cacheable for all turns in that session.

Apply the same discipline to **procedural memory**: stuffing a `15K`-token engineering handbook into every prompt wastes attention and causes instruction conflicts. Production harnesses use **progressive disclosure**—pinning a compact root `AGENTS.md` / `CLAUDE.md` at startup and loading directory-scoped rules or specialized skills only when the task enters that domain (Chapter 34).

### 3.5 Declarative Context Optimization (`DSPy`, `MIPROv2` & `GEPA`)

Even with clean memory and compaction, hand-editing prompt strings across a multi-step pipeline is brittle: changing models or adding one verifier step often breaks painstakingly tuned instructions.

**DSPy** replaces manual prompt tweaking with a compiler—mapping PyTorch concepts directly onto LLM pipelines (`Modules` = layers, `Instructions + Demos` = parameters, `Eval Metric` = loss function, `Optimizer` = trainer). You declare typed `Signature` contracts (`inputs -> outputs`), connect `Predict` / `ChainOfThought` / `ReAct` modules, supply a quantitative metric, and compile:

- **`MIPROv2`:** Generates candidate instructions from execution traces, bootstraps verified multi-hop few-shot demonstrations, and uses Bayesian optimization (TPE) to jointly search `(instruction, demo_set)` combinations across every module.
- **`GEPA` (Genetic-Pareto, 2025–2026):** Replaces scalar-only search with **reflective prompt evolution**. Instead of compressing a complex trace to a single number, a reflection LM reads full execution trajectories alongside textual failure feedback—acting like a high-bandwidth natural-language gradient—proposes targeted instruction mutations, and maintains a **Pareto frontier** of diverse candidates excelling on distinct sub-tasks. On multi-hop reasoning and agentic benchmarks, `GEPA` outperforms `MIPROv2` while matching or beating RL (`GRPO`) with `~35×` fewer rollouts.

```python
import dspy

class TriageSig(dspy.Signature):
    """Classify incident severity from verified runbook rules."""
    logs: str = dspy.InputField()
    severity: str = dspy.OutputField(desc="SEV1, SEV2, or SEV3")

def triage_metric(gold, pred, trace=None):
    ok = gold.severity == pred.severity
    fb = "" if ok else f"Want {gold.severity}, got {pred.severity}"
    return {"score": float(ok), "feedback": fb}

opt = dspy.GEPA(metric=triage_metric)
app = opt.compile(dspy.ChainOfThought(TriageSig), trainset=train)
```

Once compiled, teams either deploy the optimized prompts/demos directly or distill verified execution traces into LoRA weights on a smaller, lower-latency serving model (Chapter 16).

| Approach | Optimizes | Signal Used | Production Fit |
| :--- | :--- | :--- | :--- |
| **Manual Prompt** | Hand-edited text | Ad-hoc eyeball tests | Rapid prototypes only |
| **`BootstrapFewShot`** | Verified demos | Binary metric pass | Simple single-module |
| **`MIPROv2`** | Prompts + demos | Scalar Bayesian TPE | Multi-hop RAG / extract |
| **`dspy.GEPA`** | Reflective prompts | Trace + text feedback | Agents & reasoning |

---

## 4. What Ships in Production (2025–2026)

Production context stacks have converged around server-side pruning, cache-first harness layouts, specialized memory layers, and trace-driven prompt compilers:

- **Anthropic Context Engineering & Server-Side APIs:** Anthropic's *Effective Context Engineering for AI Agents* framed context as a finite attention budget requiring active curation. The Claude API exposes native `context_management` controls—including server-side **tool-result clearing** (`clear_tool_uses_20250919`), **thinking-block clearing** (`clear_thinking_20251015`), and **automatic compaction** (`compact_20260112`, triggered past configurable thresholds like `50K+` tokens)—while **Claude Code** pairs `/compact` directives with repo-scoped procedural memory in `CLAUDE.md`.
- **Manus KV-Cache Prefix Engineering:** Yichao "Peak" Ji's production breakdown from Manus established `>80%` KV-cache hit rate as a primary agent SLO under `~100:1` input-to-output ratios—enforcing strictly append-only traces, deterministic JSON serialization, zero prefix timestamps, filesystem offloading for heavy tool results, and state-machine logit masking instead of mutating tool definitions mid-session.
- **Long-Term Memory Platforms:** Three clear architectural patterns lead production deployments:
  - **Letta (formerly MemGPT):** *Agent-governed* virtual memory—explicit core memory blocks inside the context window that the agent self-edits via native tool calls, backed by archival `pgvector` paging.
  - **Mem0:** *Application-governed* memory API—low-latency (`<30ms` P95) extraction, conflict reconciliation, and retrieval of user/session facts across vector, full-text, and graph backends.
  - **Zep / Graphiti:** *Service-governed* bi-temporal knowledge graph (Neo4j / FalkorDB)—continuously synthesizes conversation episodes asynchronously, tracks `valid_at` / `expired_at` edge windows to resolve contradictions cleanly, and serves sub-second hybrid graph+vector context blocks.
- **Declarative Compilers (`DSPy`):** Production extraction, triage, and multi-hop RAG pipelines compile with `MIPROv2` (strongest when joint few-shot demonstration selection drives gains) or `dspy.GEPA` (ICLR 2026 Oral; preferred for complex agentic instructions where rich textual evaluator feedback accelerates evolution on modest data budgets).
- **Memory-as-MCP & Context Telemetry:** Modern memory layers increasingly expose read/write operations via standard **MCP** tool interfaces (Chapter 34) so coding and desktop agents share one user memory fabric across runtimes. Mature harnesses emit per-turn OpenTelemetry metrics—`cache_hit_ratio`, active window `%`, compaction count, and memory-recall hit rate—feeding directly into Chapter 35's offline trace evaluations.

| Memory Engine | Control Plane | Time & State Model | Best Production Fit |
| :--- | :--- | :--- | :--- |
| **Letta (MemGPT)** | Agent-governed | Self-edited RAM blocks | Long-horizon coding |
| **Mem0** | App-governed | Vector + graph facts | Low-latency chat apps |
| **Zep / Graphiti** | Service-governed | Bi-temporal KG edges | Enterprise & audits |

| Layer | Production Systems (2025–2026) | Core Mechanism |
| :--- | :--- | :--- |
| **In-Session Pruning** | Claude `context_management`, `/compact` | Tool clearing + compaction |
| **Prefix Hygiene** | Manus pattern, vLLM/SGLang RadixCache | Append-only + logit masks |
| **Long-Term Memory** | Letta, Mem0, Zep / Graphiti | Self-edit, hybrid, bi-temp KG |
| **Context Compiler** | DSPy `MIPROv2`, `dspy.GEPA` | Trace-driven prompt search |

---

## 5. Trade-Offs & Production Gotchas

| Strategy | Token Savings | Cache / Latency | Primary Failure Mode |
| :--- | :--- | :--- | :--- |
| **Tool Clearing** | `40%–65%` | Safe if batched | Drops output needed later |
| **Structured Compact** | `70%–85%` | 1 summary call | Lossy detail/path erosion |
| **Filesystem Swap** | `60%–90%` | Minimal overhead | Extra `grep`/read turns |
| **Subagent Isolate** | `80%+` in L1 | Parallelizable | Brief omits subtle edge |
| **Bi-Temp Memory KG** | Bounded top-k | Async write cost | Extraction entity drift |

- **Silent KV-cache busting:** Putting `Current time: HH:MM:SS`, a rotating trace ID, unsorted dict keys, or dynamically toggled tool schemas in the prompt prefix destroys your `75%–90%` cache discount on every turn. Always log `cached_tokens / total_input_tokens` per turn and alert if hit rate drops below `70%`.
- **Per-turn pruning cache thrash:** Deleting old tool outputs on *every* turn mutates the middle of the message list and forces a full re-prefill every step. Trigger clearing or compaction at coarse watermarks (e.g., every 10–15 turns or at `80%` budget), or rely on server-side post-cache context editing.
- **Lossy compaction amnesia:** Asking a model to "summarize our chat" in free prose drops exact file paths, line numbers, exit codes, and negative constraints (`"never touch migrations"`), causing the agent to repeat failed edits. Always enforce a structured compaction schema and pin immutable constraints outside the compacted span.
- **Stale & contradictory memory poisoning:** Appending uncurated facts into a vector DB without async consolidation or temporal invalidation injects conflicting user state into future prompts. Require confidence gates, deduplication, and explicit superseding timestamps before writing to semantic memory.
- **Cross-tenant memory leakage:** Shared enterprise memory indexes without mandatory `tenant_id`, `user_id`, and ACL metadata filters—or agents blindly copying credentials/PII into persistent memory—create catastrophic security incidents. Enforce tenant scoping in the storage query layer and run PII/secret scrubbers prior to ingestion.
- **DSPy prompt overfitting on tiny eval sets:** Running `MIPROv2` or `GEPA` on 15–20 hand-picked examples memorizes quirks of that toy split and regresses on live production traffic. Maintain strict train / validation / held-out test splits (`100+` diverse production traces) and gate deployment on held-out eval metrics (Chapter 35).

---

## 6. 60-Second Cheat Sheet

- **Think like an OS kernel:** Context window = L1 RAM (scarce, suffers Context Rot well before overflow); filesystem scratchpad = L2 swap; subagents = isolated worker processes; long-term memory = indexed disk.
- **Apply the 4 pillars:** **Write** large payloads/plans to disk, **Select** only relevant memories/tools, **Compress** stale tool logs & compact into typed schemas, and **Isolate** messy search inside subagents.
- **Guard your prefix like a cache line:** Keep system prompt + sorted tool schemas + history strictly append-only; move timestamps to the tail and mask restricted tools instead of mutating schemas to lock in `75%–90%` cache discounts (`6×–10×` lower agent input spend).
- **Clear before you compact:** Batch-clear verbose raw tool outputs at soft watermarks (`40%–65%` savings); trigger structured compaction (`goal`, `verified_facts`, `files_touched`, `constraints`, `open_blockers`, `next_steps`) at `70%–85%` capacity.
- **Give memory a clock:** Separate working, episodic, semantic, and procedural memory; use async consolidation and bi-temporal intervals (`valid_from`, `valid_until`) so new facts cleanly supersede stale ones without deleting audit history.
- **Compile instead of hand-tweaking:** For multi-stage pipelines or recurring prompts, replace brittle string edits with **DSPy** (`MIPROv2` or `dspy.GEPA` reflective evolution) validated on a strict held-out test set.

---

**Previous:** [32. Agent Architectures, Tool Use & Execution Harnesses](32-agent-architectures-tool-use-and-harnesses.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [34. Agent Protocols: MCP (Streamable HTTP), A2A & Agent Skills](34-agent-protocols-mcp-a2a-and-skills.md)
