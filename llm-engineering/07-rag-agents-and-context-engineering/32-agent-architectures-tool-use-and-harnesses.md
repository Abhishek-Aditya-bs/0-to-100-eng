[← LLM Engineering Index](../README.md) · Chapter 32 of 44 · Track: RAG, Agents & Context Engineering

# 32. Agent Architectures, Tool Use & Execution Harnesses

> **An Agent Harness is a fault-tolerant state machine and POSIX-like syscall interface wrapped around a probabilistic CPU.** In 2026, reliability never comes from a cleverer system prompt—it comes from deterministic control flow, forgiving Agent-Computer Interfaces (ACI), hardware-isolated sandboxes, and automated verifier backpressure.

---

## 1. The Engineering Problem

Chapter 31 gave an LLM live knowledge through hybrid retrieval, reranking, and GraphRAG. Even the sharpest retriever, however, leaves the model **read-only and single-shot**: it can answer questions about your codebase or order database, but it cannot run `pytest`, bisect a regression, inspect a live stack trace, or issue a refund.

Handing a model tools flips control flow inside out. In a RAG pipeline, *your code* calls the retriever and invokes the LLM once. In an agent, *the LLM* drives a `while` loop—deciding which tool to call, reading the environment's observation, and iterating until it emits a stop token.

That inversion introduces four systems failures that toy 2023 prompt loops never survived in production:

- **Compounding step errors:** If each autonomous decision is `95%` accurate, an unchecked 20-step trajectory succeeds only `0.95^20 ≈ 36%` of the time.
- **Unbounded cost and doom loops:** Without hard step caps and cycle detectors, a stuck model retries the same failing shell command until it burns `50 USD` in three minutes.
- **Noisy and hostile environments:** A single `npm install` dump floods the context window, while indirect prompt injection hidden inside a webpage or support ticket tries to hijack privileged tool calls.
- **Ephemeral execution crashes:** Real coding or enterprise support tasks run for minutes or hours—if a worker pod restarts or pauses for human approval, an in-memory loop loses progress or double-fires mutating side effects.

Building reliable production agents is therefore **distributed systems and interface engineering, not prompt poetry**. The model is a stochastic planner; your harness supplies determinism, isolation, persistence, and verification.

---

## 2. The Mental Model in One Picture

Every production 2026 agent draws a hard boundary between the **probabilistic model** (right) and the **deterministic harness** (left)—treating every tool call like an untrusted OS syscall passing through schema validation, policy gates, sandboxing, and durable state.

```text
  DETERMINISTIC HARNESS (code you own)      |  PROBABILISTIC CPU
 -------------------------------------------+----------------------
  +--------------------------------------+  |
  | Durable Checkpointer (State + WAL)   |  |  +----------------+
  | LangGraph / Temporal / Restate       |  |  | Frontier LLM   |
  +------------------+-------------------+  |  | (Planner +     |
                     | resume / persist     |  |  Constrained   |
                     v                      |  |  Tool Decode)  |
  +--------------------------------------+  |  +-------+--------+
  | Agent Loop + Guardrails              |◄-+----------+
  | - Step / Token / USD budgets         |--+--------->|
  | - Doom-loop & no-progress detector   |  |  prompt + truncated
  +------------------+-------------------+  |  tool observations
                     | tool_call / code     |
                     v                      |  Model NEVER executes
  +--------------------------------------+  |  anything; it only
  | ACI Gateway & Policy Hooks           |  |  proposes tokens.
  | - Schema check + Idempotency key     |  |
  | - Read-only vs. HITL Approval Gate   |  |
  +---------+------------------+---------+  |
            |                  |            |
            v                  v            |
  +------------------+  +----------------+  |
  | Sandbox Runtime  |  | Verifier Loop  |  |
  | Firecracker /    |  | Compiler, Lint |  |
  | gVisor / Browser |  | Typecheck,Test |  |
  +------------------+  +----------------+  |
```

The vertical divider is the **security and reliability boundary**. Everything right of the line predicts tokens; everything left of the line enforces permissions, caps spend, checkpoints state, runs code in an isolated kernel, and converts raw crashes into structured feedback.

---

## 3. How It Actually Works

### 3.1 Workflows vs. Autonomous Agents

The highest-leverage rule in agent engineering—codified in Anthropic's *Building Effective Agents* guide and proven across enterprise deployments—is simple: **decide who holds the steering wheel, your code or the model.** Start with the simplest deterministic pattern and escalate to open-ended agency only when the execution graph cannot be known ahead of time.

```text
  CODE-DIRECTED (Workflows)               MODEL-DIRECTED (Agents)
  High predictability · Low cost          Open-ended · Higher risk
  =================================================================
  [Chain] -> [Route/Parallel] -> [Orch-Worker] -> [Autonomous Loop]
  Fixed DAG   Dynamic branch     Dynamic fanout   Model owns loop
  + gates     by classifier      + synthesis      + tool selection
```

- **Deterministic Workflows (Code-Directed):** Your application owns control flow; LLMs fill bounded steps. Five composable patterns cover ~80% of real enterprise automation:
  1. **Prompt Chaining:** Fixed sequential steps separated by deterministic programmatic checks (e.g., generate SQL → parse AST & check read-only → execute).
  2. **Routing:** A fast classifier dispatches each request to specialized prompts, cheaper models, or isolated toolsets (e.g., FAQ vs. Billing vs. Security).
  3. **Parallelization:** Fan out independent subtasks (document sectioning, or running 3 policy/PII checks concurrently) and aggregate deterministically.
  4. **Orchestrator-Workers:** A lead model breaks a task into a dynamic number of subtasks, dispatches bounded worker calls, and merges results.
  5. **Evaluator-Optimizer:** One model drafts output; a rubric or deterministic verifier critiques it in a capped retry loop until criteria pass.
- **Autonomous Agents (Model-Directed):** The LLM inspects live tool outputs and chooses its next step until a stop condition fires. Reserve true autonomy for **unpredictable, open-ended tasks**—multi-file debugging, incident root-cause analysis, deep research, or GUI navigation—where any hardcoded DAG breaks on the first unexpected error.

| Pattern | Control Flow | Best Use Case | Primary Risk |
| :--- | :--- | :--- | :--- |
| **Prompt Chain** | Linear DAG + gates | ETL, SQL gen, triage | Rigid on edge cases |
| **Router / Parallel** | Branch or fan-out | Support routing, evals | Router misclassifies |
| **Orch-Workers** | Dynamic fan-out | Multi-file review | Synthesis drops facts |
| **Eval-Optimizer** | Bounded critique loop | Code/copy refinement | Infinite nitpicking |
| **Autonomous Agent** | Model owns `while` | Debugging, research | Cost & doom loops |

### 3.2 Tool Calling, `CodeAct` & the Agent Loop

An agent's action space takes two complementary forms in modern runtimes:

1. **Native JSON Tool Calling:** Tools are exposed as typed JSON Schemas. Serving engines pair them with **strict constrained decoding** (Chapter 10)—compiling each schema into a GPU token bitmask so malformed JSON drops to zero—and **parallel tool calls**, letting the model batch 5 independent file reads or API lookups into one decode pass. Keep the active tool-schema prefix immutable across turns so inference servers preserve KV-cache prefix hits instead of re-prefilling 15k tokens on every iteration.

```json
{
  "tool_calls": [
    {"id": "c1", "name": "read_file", "args": {"path": "a.py"}},
    {"id": "c2", "name": "read_file", "args": {"path": "b.py"}}
  ],
  "stop_reason": "tool_use"
}
```
2. **Programmatic Tool Calling (`CodeAct`):** Strict JSON round-trips break down when a task requires looping, filtering, or joining data across multiple endpoints. Calling `list_orders`, dumping 500 JSON records into context, and making 15 sequential `get_shipment` calls burns tens of thousands of input tokens and 15 model latencies. With **CodeAct** (and Anthropic's programmatic tool calling), the model emits a short Python script inside a sandbox that loops, filters, and returns only the final compact slice—cutting billed input tokens by ~37–38% on multi-tool workflows while collapsing 15 turns into 1.

```python
# Programmatic Tool Calling (CodeAct): 1 turn vs. 15 JSON turns
orders = tools.list_orders(status="delayed", limit=200)
late = [o for o in orders if o["days_late"] >= 5]
summary = [
    {"id": o["id"], "carrier": tools.get_carrier(o["id"])}
    for o in late[:10]
]
print(summary)  # only the compact slice enters LLM context
```

Both interfaces run inside a guarded **Observe → Think → Act → Verify** loop. Notice how every real production loop wraps the LLM call in deterministic budget and cycle guards:

```python
seen, spend_usd = set(), 0.0
for step in range(max_steps):
    resp = llm.generate(history, tools=active_tools)
    spend_usd += resp.cost_usd
    if resp.stop_reason == "end_turn":
        return resp.text
    if spend_usd > max_usd:
        raise BudgetExceeded("USD cap hit")

    results = []
    for call in resp.tool_calls:
        sig = (call.name, canonical_json(call.args))
        if sig in seen:
            results.append(doom_loop_warning(call))
            continue
        seen.add(sig)
        out = gateway.execute(call)       # sandbox + policy
        results.append(truncate(out, max_chars=4000))
    history.extend([resp, results])
```

Here is how a single coding-agent episode looks when **Verification Backpressure** drives self-correction:

```text
  Turn 1 [Think+Act]:  grep("TokenBucket", "auth/")
         [Observe]:    auth/rate.py:84 (3 matches)
  Turn 2 [Think+Act]:  str_replace("auth/rate.py", old, new)
         [Verify]:     lint OK; pytest -> 1 FAILED (AssertionError)
  Turn 3 [Think+Act]:  str_replace("auth/rate.py", edge_fix)
         [Verify]:     pytest tests/test_rate.py -> 14 PASSED
  Turn 4 [Stop]:       emit concise PR summary (end_turn)
```

- **Verification Backpressure:** Wire deterministic verifiers—compilers, typecheckers (`mypy`/`tsc`), linters, SQL `EXPLAIN`, and unit tests—directly into tool observations. Verifiers convert open-loop guessing into closed-loop hill climbing (the inference-time mirror of RLVR in Chapter 22) and directly defeat compounding step failure:

```text
  Unverified loop (p = 0.95/step):  0.95^5 = 77%  | 0.95^20 = 36%
  Verified loop   (p = 0.995/step): 0.995^5 = 98% | 0.995^20 = 90%
```
- **Hard Execution Budgets:** Cap `max_steps`, cumulative tokens, wall-clock timeout, and max `USD` spend per run so tail failures terminate gracefully.
- **Doom-Loop Detection:** Track normalized `(tool_name, args)` signatures and repeated error hashes. When an agent loops on the same failing edit or query twice, inject an explicit recovery hint or escalate instead of burning budget.

### 3.3 Agent-Computer Interface (ACI) & Harness Design

On **SWE-bench Verified** and **Terminal-Bench**, changing *nothing except the execution harness* regularly shifts the exact same frontier model by **20–30 percentage points**. Just as humans need thoughtful GUIs (HCI), LLMs need purpose-built **Agent-Computer Interfaces (ACI)**.

| Weak Human API | Production Agent ACI | Why It Moves Accuracy |
| :--- | :--- | :--- |
| 80 raw OpenAPI CRUD calls | Coarse task tools (`get_order_ctx`) | Fewer hops; less drift |
| `edit_line(file, 42, txt)` | `str_replace(old, new)` + lint | Survives line shifts |
| Raw 50k-line stdout dump | Head/tail cap + scratch log path | Prevents context rot |
| `400 Bad Request` | Closest matches + expected format | Instant self-repair |

Five ACI design rules separate reliable harnesses from fragile demos:

- **Design around tasks, not backend tables:** Consolidate multi-step ceremony into intent-level tools so the model spends reasoning budget on decisions rather than pagination and foreign-key joins.
- **Forgiving edit interfaces + post-write lint guards:** Line-number edits break whenever an earlier edit shifts line counts. Production coding harnesses use exact-match `str_replace` or anchored unified diffs paired with an immediate AST/linter check that rejects syntax errors *before* writing broken code to disk.
- **Paginated, bounded tool outputs:** Never pipe 50,000 lines of `npm install` or verbose stack traces into context. Return a capped slice (head + tail + total line count), persist the full output to a scratch path, and let the agent grep selectively.
- **Actionable error diagnostics:** Turn opaque errors into next-step guidance: `"File 'src/auth.py' not found. Closest matches: ['src/auth/jwt.py', 'src/auth/oauth.py']"` or `"Param 'date' requires ISO-8601 YYYY-MM-DD"`.
- **Deferred / lazy tool loading:** Loading 50–100 MCP tool schemas into every turn burns tens of thousands of tokens and degrades tool-choice accuracy. Production runtimes mark niche tools `defer_loading: true` and expose a `ToolSearch` tool (BM25/regex/semantic) that expands only the 3–5 matching schemas on demand—cutting base schema tokens by up to ~85%.

```text
  [120 Registered Tools (hidden)]
         |
         |  1. Model calls ToolSearch("stripe refund")
         v
  [Expand 3 matching JSON Schemas into active turn]
         |
         |  2. Model calls stripe_create_refund(...)
         v
  Result: ~85% lower base prompt tokens + higher precision
```

### 3.4 Multi-Agent Orchestration Patterns

Spawning a committee of roleplay personas ("PM agent + Architect agent + Coder agent + QA agent") almost always underperforms a single well-harnessed agent. Every conversational handoff creates **telephone-game context loss**, duplicated file reads, and compounding latency.

Introduce multiple agents **only for context isolation, parallel fan-out, or strict privilege separation**:

```text
  SUBAGENT CONTEXT ISOLATION (Recommended)
  +------------------+   narrow task    +----------------------+
  | Primary Agent    |----------------->| Ephemeral Subagent   |
  | (clean 12k ctx)  |                  | reads 40 files (60k) |
  |                  |<-----------------| discards raw noise   |
  +------------------+  500-tok JSON    +----------------------+

  NAIVE ROLEPLAY CHAIN (Avoid)
  [PM] --prose--> [Arch] --prose--> [Coder] --prose--> [QA]
         details dropped at each hop; files re-read 4x
```

- **Single-Agent + Subagents (Context Isolation):** The dominant 2026 topology. A lead agent spawns ephemeral subagents—each with a fresh context window—for noisy exploration (grepping a monorepo, fetching 12 docs, scanning logs). The subagent discards its 60k-token scratchpad and returns a crisp structured summary so the parent's context stays surgical (we unpack compaction and memory mechanics in Chapter 33).
- **Planner → Executor → Verifier:** Separates plan synthesis from execution and independent grading. Crucially, the Verifier inspects concrete artifacts (diffs, test logs, policy rules) in a clean context so it never inherits the Executor's confirmation bias.
- **Supervisor vs. Handoff / Swarm:** A **Supervisor** routes subtasks to domain specialists and regains control after every turn (best for audited enterprise workflows). A **Handoff** transfers active control directly to a specialist with a scoped prompt and toolset (best for conversational triage like Billing → Account Security).

### 3.5 Durable Execution, HITL Gates & Sandboxing

Once an agent runs for 20 minutes on a repo migration or pauses 4 hours for supervisor sign-off, an in-memory `while` loop breaks under pod restarts and network retries. Enterprise agents add three distributed-systems layers (see the full end-to-end architecture in [Chapter 87: Autonomous Agentic Customer Support & Refunds Orchestration](../../system-design/09-ai-llm-rag-agentic-systems/87-autonomous-agentic-customer-support-refunds-orchestration.md)):

```text
  Step 1..N (checkpointed WAL) -> Propose issue_refund(order_99)
       |
       v  (Policy Engine flags: amount > auto_cap)
  [HITL Interrupt] -> suspend worker (0 compute) -> Approval Card
       |
       v  (Supervisor approves 3h later -> replay state at Step N)
  [Execute Tool]   -> POST /refunds (Idempotency-Key: wf42_step7)
```

- **Checkpointed Durable State:** Persist every turn's state, messages, and tool results to an append-only execution log (**LangGraph checkpointers**, **Temporal** workflows, **Restate**, or **Cloudflare Durable Objects**). Worker crashes resume deterministically at step `N` without re-paying LLM calls for steps `1..N-1`.
- **HITL Interrupts & Idempotency Keys:** Partition tools into **read-only**, **reversible sandbox writes**, and **irreversible mutations** (payments, deletes, prod deploys). Mutations trigger a durable `interrupt()` for human approval and carry a deterministic **Idempotency Key** (`hash(workflow_id, step_id, payload)`) so retries never double-charge or double-refund.
- **Sandbox Isolation Tiers:** Never run LLM-generated shell or browser commands on the host or inside plain shared-kernel Docker containers for multi-tenant workloads.

| Runtime | Isolation Boundary | Cold Start / Pause | Production Fit |
| :--- | :--- | :--- | :--- |
| **Docker** | Shared host kernel | `< 100ms` / no snap | Trusted internal CI only |
| **gVisor** | User-space Go kernel | `~100–300ms` | K8s / Modal code sandboxes |
| **Firecracker** | Dedicated KVM kernel | `~125ms` + mem snap | Multi-tenant code & GUI VMs |

---

## 4. What Ships in Production (2025–2026)

Production agent systems have converged around separating **harness intelligence**, **durable orchestration**, and **isolated compute**:

- **Coding Agent Harnesses:** **Claude Code** / **Claude Agent SDK** (with native `PreToolUse` / `PostToolUse` lifecycle hooks, built-in bash/edit/search tools, and subagent isolation), OpenAI's **Codex harness**, and open benchmarks/runners like **SWE-agent**, **mini-SWE-agent**, and **Harbor** (for Terminal-Bench) all validate the same lesson: a lean, deterministic loop with crisp ACI tools and automated test verification beats complex multi-agent frameworks. **Claude Managed Agents** and OpenAI's managed container APIs offload sandbox lifecycle and session state entirely.
- **Computer-Use & Browser Agents:** Production web/desktop automation splits cleanly by interface:
  - **DOM / Accessibility-Tree + Playwright agents** inspect compact DOM trees or execute generated Playwright scripts—fast, low-token, and deterministic for standard SaaS apps and E2E testing.
  - **GUI Screenshot agents** (Anthropic Computer Use, OpenAI CUA) read compressed screenshots and emit `(x, y)` mouse/keyboard events inside a virtual display (`Xvfb`) hosted on **Firecracker microVMs** (**E2B**, **Fly.io Sprites**, **Vercel Sandbox**) or **gVisor** (**Modal**). They cost more vision tokens per step, but work universally on native desktop software and canvas UIs. Memory snapshotting pauses idle microVMs between model turns to eliminate idle compute burn.
- **Durable Agent Runtimes:** Teams pair lightweight agent SDKs with proven distributed execution engines: **LangGraph** provides explicit cyclic state machines with PostgreSQL checkpointing and native HITL `interrupt()`; **OpenAI Agents SDK** pairs `Agent`, `Handoff`, and `Guardrail` primitives with official durable integrations for **Temporal** (mapping tool calls to replay-safe Activities) and **Restate** (serverless suspend/resume with embedded KV state).
- **Lifecycle Hooks & Structured Tracing:** Modern harnesses expose interceptors (`PreToolUse`, `PostToolUse`, `OnStop`) to inject policy checks, scrub secrets from observations, enforce per-tool timeouts, and emit per-turn OpenTelemetry spans (latency, token spend, verifier pass/fail)—forming the exact trace dataset needed for offline agent evaluation in Chapter 35.

| Stack Layer | Production Examples (2025–2026) | Core Job |
| :--- | :--- | :--- |
| **Coding Harness** | Claude Agent SDK, Codex, SWE-agent | ACI loop + verifiers |
| **Browser / GUI** | Playwright DOM, Computer Use, CUA | Web & desktop actions |
| **Durable Engine** | LangGraph, Temporal, Restate, CF DO | Checkpoints + HITL |
| **Sandbox VM** | Firecracker (E2B/Fly), gVisor (Modal) | Kernel & net isolation |

---

## 5. Trade-Offs & Production Gotchas

| Pattern | Predictability | Flexibility | Latency & Cost |
| :--- | :--- | :--- | :--- |
| **Deterministic Workflow** | Very high; unit-testable | Fixed paths only | Lowest (1–4 LLM calls) |
| **Single-Agent + Subagents** | Medium-high w/ verifiers | High; open tasks | Medium; isolated ctx |
| **Multi-Agent Swarm** | Low; emergent drift | Cross-domain | Highest; handoff tax |

- **Compounding step failure (`0.95^20 ≈ 36%`):** Every extra unchecked hop compounds failure exponentially. Collapse 5 chatty tool calls into 1 coarse tool or a single `CodeAct` script, and gate progress on deterministic verifiers rather than asking the LLM "are you sure?"
- **Tool-bloat degradation:** Exposing more than ~20–30 overlapping tool schemas degrades selection accuracy and bloats every turn's prompt prefix. Scope toolsets by workflow stage or enable deferred `ToolSearch` loading.
- **Infinite retry / doom loops:** A model fighting a flaky API or misreading a compiler error can spin for 40 turns and burn `50 USD` in 3 minutes. Enforce strict step/token/USD ceilings and identical-call cycle breakers in harness code.
- **Non-idempotent mutating retries:** Durable engines and HTTP clients *will* retry timed-out calls. Any mutating tool (`issue_refund`, `create_ticket`, `send_email`) without a server-verified idempotency key will eventually duplicate financial or user-visible actions.
- **Multi-agent telephone-game drift:** Passing free-text summaries across 3–4 roleplay personas drops exact line numbers, error codes, and constraints while each agent re-reads the same files. Pass structured JSON artifacts or file paths—never prose recaps.
- **Prompt-only security boundaries:** System prompt rules (`"never drop prod tables"`) break under indirect prompt injection embedded in scraped HTML or support tickets. Enforce least-privilege credentials, deterministic policy hooks, and HITL interrupts *outside* the LLM.

---

## 6. 60-Second Cheat Sheet

- **Golden rule:** Ship a deterministic **workflow** first (chaining, routing, parallelization, orchestrator-workers, evaluator-optimizer); use an **autonomous agent** only when the task path is genuinely open-ended.
- **Harness > prompt:** The same frontier model swings `20–30%` on SWE-bench / Terminal-Bench purely from ACI design, `str_replace`/diff editing, post-write lint guards, truncated outputs, and verifier backpressure.
- **JSON vs. `CodeAct`:** Use schema-constrained JSON tools for single/parallel lookups; use programmatic tool calling (`CodeAct`) when looping, filtering, or joining across records to cut turns and ~35–40% input tokens.
- **Scale tools lazily:** Past ~20–30 tools, hide schemas behind `defer_loading` + `ToolSearch` instead of bloating every turn's context.
- **Subagents beat roleplay swarms:** Spawn isolated-context subagents for noisy search/exploration so the lead context stays clean, avoiding multi-persona telephone games.
- **Production trifecta:** Every long-running agent needs **(1) durable checkpoints** (LangGraph / Temporal / Restate), **(2) HITL interrupts + idempotency keys** on mutations, and **(3) microVM / gVisor sandboxes** (Firecracker / E2B / Modal) for code and browser execution.

---

**Previous:** [31. Modern RAG, Hybrid Search, ColBERT & GraphRAG](31-modern-rag-hybrid-search-and-late-interaction.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [33. Context Engineering, Compaction & Memory Systems](33-context-engineering-and-memory-systems.md)
