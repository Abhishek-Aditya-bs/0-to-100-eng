[← LLM Engineering Index](../README.md) · Chapter 40 of 44 · Track: Deep RL Foundations

# 40. MDPs, Imitation Learning & Policy Gradients

> **SFT teaches a model to imitate an expert along a narrow tightrope; Policy Gradients teach it to climb a reward signal on its own feet — and every modern post-training algorithm from PPO to RLOO, REINFORCE++, and GRPO is just variance-reduction plumbing bolted onto one four-line log-derivative identity.**

---

## 1. The Engineering Problem

Chapter 39 closed Track 08 with interactive world models that simulate physics frame by frame, and earlier chapters deployed RLHF ([Ch. 18](../04-alignment-and-reasoning/18-rlhf-reward-models-and-ppo.md)), GRPO/DAPO ([Ch. 21](../04-alignment-and-reasoning/21-rlvr-grpo-dapo-and-frontier-post-training.md)), and Agentic RL ([Ch. 22](../04-alignment-and-reasoning/22-agentic-rl-and-tool-integrated-reasoning.md)) in production. Those chapters treated the underlying RL equations as working recipes.

Now Track 09 opens the hood. To debug a diverging RLVR run, fix an agent that spirals after one bad bash command, or post-train a robotics policy inside a world model, you have to understand **three structural walls** that separate sequential decision-making from standard supervised learning:

- **Wall 1 — Evaluative, Delayed Feedback:** Supervised pretraining hands you the exact ground-truth next token at every position. RL hands you a single scalar verdict (`pytest` passed or failed) 8,000 tokens later, with zero labels telling you which line of code earned it.
- **Wall 2 — Compounding Distribution Shift:** Supervised fine-tuning (SFT) assumes train and test states come from the same distribution. In sequential generation or multi-turn agents, **your policy generates its own future states**. One small slip pushes the model off the expert's path, where errors compound quadratically (`O(ε · H²)`).
- **Wall 3 — Non-Differentiable Rollouts:** You cannot call `.backward()` through discrete token sampling, a Docker sandbox, or a compiler exit code. You need an unbiased gradient estimator that treats the environment as a pure black box — without drowning in Monte-Carlo variance.

This chapter builds the exact mathematical substrate that breaks all three walls: **MDPs**, **Imitation Learning (BC vs. DAgger)**, and **Policy Gradients (REINFORCE, Baselines, and Importance Sampling)**.

---

## 2. The Mental Model in One Picture

Keep two visuals glued together: **(A)** how an MDP maps directly onto LLM/agent generation, and **(B)** why subtracting a baseline transforms noisy REINFORCE updates into a razor-sharp contrast signal:

```text
  (A) THE MDP LOOP MAPPED TO LLMs & CODING AGENTS
  ====================================================================
              action a_t = next token / tool call
        +----------------------------------------------+
        |                                              v
  +--------------------+                    +---------------------+
  |  POLICY pi_theta   |                    |  ENVIRONMENT (P, R) |
  |  Transformer logits|                    |  Text: append token |
  |  -> softmax over V |                    |  Agent: run bash /  |
  |  (weights = theta) |                    |   pytest in sandbox |
  +--------------------+                    +---------------------+
        ^                                              |
        +----------------------------------------------+
          next state s_{t+1} = prompt + prefix (+ stdout)
          reward r_t         = 0 until done, then verifier score

  (B) WHY RAW REINFORCE IS NOISY vs. BASELINE-CENTERED ADVANTAGE
  ====================================================================
  Same prompt, 2 rollouts with high positive returns (R = 100 vs 102):

    Raw REINFORCE (weight = R)     Centered (weight = R - b, b = 101)
    --------------------------     ----------------------------------
    tau_1: R = +100 -> PUSH UP x100    A_1 = -1 -> PUSH DOWN  (worse)
    tau_2: R = +102 -> PUSH UP x102    A_2 = +1 -> PUSH UP    (better)
    (Huge noise! Both pushed up!)      (Clean signal! Zero bias!)
```

---

## 3. How It Actually Works

### 3.1 MDPs Mapped Directly to LLMs, Agents & Control

A **Markov Decision Process (MDP)** formalizes any sequential decision loop as a 5-tuple `(S, A, P, R, γ)`. Read the symbols as concrete engineering objects rather than abstract math:

| Symbol | Pure-Text LLM | Tool-Using Agent | Robotics / World Model |
| :--- | :--- | :--- | :--- |
| **`S` (State)** | Prompt + token prefix `y_<t` | Repo files + chat + terminal log | Camera frames + joint state |
| **`A` (Action)** | Next token `y_t` in vocab `V` | Token or JSON tool call | Motor torque / velocity chunk |
| **`P(s' ∣ s, a)`** | Deterministic string append | Stochastic (API, shell, tests) | Noisy physics / simulator |
| **`R(s, a)`** | Terminal RM or verifier score | Pass/fail + step/cost penalties | Dense task progress reward |
| **`γ` (Discount)** | `1.0` (short finite episode) | `0.99–1.0` (multi-turn horizon) | `0.99` (`~100`-step horizon) |

**Why the Markov property shapes LLM state:** The Markov assumption states `P(s_{t+1} | s_t, a_t, ..., s_0) = P(s_{t+1} | s_t, a_t)` — the next state depends *only* on the current state and action. Because autoregressive text depends on every prior token, `s_t` must be the **entire prefix** `(prompt, y_1, ..., y_{t-1})`. In an agent harness ([Ch. 32](../07-rag-agents-and-context-engineering/32-agent-architectures-tool-use-and-harnesses.md)), truncating or compacting a needed error log breaks Markovness and turns the task into a harder **POMDP** (partially observable MDP).

**Return `G_t` and the Discount Factor `γ`:** An episode produces a **trajectory** `τ = (s_0, a_0, r_0, s_1, ..., s_H)`. The agent maximizes expected **return** — cumulative discounted future reward from step `t` onward:

```text
  G_t = r_t + γ·r_{t+1} + γ²·r_{t+2} + ...
      = Σ_{k ≥ 0} γ^k · r_{t+k}
```

In continuous control or robotics, episodes run for thousands of steps, so `γ = 0.99` guarantees the sum converges (`|G_t| ≤ R_max / (1 - γ)`) and sets an effective planning horizon of `~1 / (1 - γ) = 100` steps. In LLM post-training, responses are finite and rewards arrive only at EOS, so **`γ = 1.0`** is standard — you want token #12 in a proof to get full credit for passing the verifier at token #4,000.

**Policy, Value, Q-Value, and Advantage:** The agent controls only one object: the **policy `π_θ(a | s)`**, a distribution over actions given the state (for an LLM, literally the Transformer's softmax over vocabulary `V`). Three value functions score behavior under `π`:

```text
  Value:      V^π(s)    = E_π[ G_t | s_t = s ]
                          ("Expected return from state s under π")

  Q-Value:    Q^π(s, a) = E_π[ G_t | s_t = s, a_t = a ]
                          ("Expected return if I take a now, then π")

  Advantage:  A^π(s, a) = Q^π(s, a) - V^π(s)
                          ("How much better was action a than average
                           from state s?")
```

Note the zero-mean property: because `V^π(s) = Σ_a π(a | s) · Q^π(s, a)`, the expected advantage under `π` is **always zero**. Positive `A^π(s, a)` means "do more of this action here"; negative means "do less." Every actor-critic and critic-free RLHF algorithm exists to estimate `A^π(s, a)` cleanly.

---

### 3.2 Imitation Learning: Why SFT Breaks on Long Horizons

Before touching RL, the cheapest way to learn a policy is **Behavioral Cloning (BC)**: collect expert trajectories `D = {(s, a*)}` and run standard supervised cross-entropy MLE to maximize `log π_θ(a* | s)`.

**LLM SFT is literally Behavioral Cloning.** Each demonstration is a `(prompt, expert_response)` pair; the expert action is the next token `y_t*`; and assistant-only loss masking (`ignore_index = -100` on prompt and tool-output tokens, [Ch. 16](../03-pretraining-and-finetuning/16-sft-distillation-and-peft-lora.md)) enforces "clone the expert's actions, not the environment's states."

BC works great on 1-step tasks, yet hits a brutal wall on `H`-step reasoning chains, multi-turn coding agents, and robotics trajectories. The culprit is **covariate shift (compounding error)**:

```text
  EXPERT PATH (training distribution) vs. CLONED POLICY (deployment)
  ------------------------------------------------------------------
  Expert:  s_0 ──▶ s_1 ──▶ s_2 ──▶ s_3 ──▶ s_4   (never makes errors)
  Policy:  s_0 ──▶ s_1 ──▶ s'_2                  (1 slip, prob ε)
                             \
                              s'_3               (unseen OOD state!)
                               \
                                s'_4 ──▶ crash!  (errors compound)
```

**The `O(ε · H²)` Regret Bound (Ross & Bagnell, 2010):** Suppose your cloned policy has a tiny per-step error rate `ε` on expert states over horizon `H`. In i.i.d. supervised learning, errors add linearly to `O(ε · H)`. In sequential control, your *first* mistake at step `t` knocks you into an out-of-distribution state the expert never visited — where you have zero training signal on how to recover, potentially ruining all remaining `(H - t)` steps:

```text
  Total BC error ≤ Σ_{t=1..H} ε · (H - t + 1)
                 ≈ (1/2) · ε · H²  =  O(ε · H²)
```

Double the chain-of-thought or agent horizon, and Behavioral Cloning's failure rate quadruples. More offline SFT data cannot fix this structurally: experts rarely visit the weird broken states your weaker model wanders into.

**DAgger (Dataset Aggregation, Ross et al., 2011)** breaks the quadratic bound inside imitation learning:

1. Roll out the **current policy `π_i`** to collect the messy, off-distribution states *it actually visits*.
2. Query an **interactive expert** for the optimal recovery action `a*` on those exact states.
3. Aggregate `D ← D ∪ {(s, a*)}` and retrain `π_{i+1}` on the expanded dataset.

By training on the policy's own induced state distribution, DAgger collapses regret from **`O(ε · H²)` down to `O(ε · H)`**.

**Direct link to Chapter 16:** **On-Policy Distillation** (GKD, Thinking Machines Lab 2025) is **literally DAgger for LLMs**. Instead of training an 8B student on static teacher logs (off-policy BC), the student generates rollouts on-policy, and the 671B teacher acts as the interactive oracle — scoring every token on the student's *own* prefixes via Reverse KL. That teaches error recovery directly on the student's failure modes, at a fraction of sparse-reward RL compute.

---

### 3.3 Policy Gradients & REINFORCE: The Log-Derivative Trick

DAgger still requires an interactive expert oracle. What if you have no expert — only a black-box score `R(τ)` (e.g., `pytest` pass/fail or a math verifier) and you want the model to *surpass* human demonstrations?

Define the RL objective as expected trajectory return under `π_θ`:

```text
  J(θ) = E_{τ ~ p_θ}[ R(τ) ] = Σ_τ p_θ(τ) · R(τ)
```

You want gradient ascent `θ ← θ + α · ∇_θ J(θ)`, but `θ` sits inside the **sampling distribution `p_θ(τ)`** — and `R(τ)` is a non-differentiable black box. You cannot backprop through drawing discrete tokens or running a shell command.

**The Log-Derivative Trick** (`∇_θ p = p · ∇_θ log p`) rescues you in four clean lines:

```text
  1. ∇_θ J(θ) = Σ_τ ∇_θ p_θ(τ) · R(τ)
  2.          = Σ_τ p_θ(τ) · ∇_θ log p_θ(τ) · R(τ)   (log-deriv)
  3.          = E_{τ ~ p_θ}[ ∇_θ log p_θ(τ) · R(τ) ] (back to E!)
  4.          = E_{τ ~ p_θ}[ Σ_t ∇_θ log π_θ(a_t | s_t) · R(τ) ]
```

**Why step 4 is magic — environment dynamics vanish completely:** Write out the trajectory probability `p_θ(τ) = p(s_0) · Π_t π_θ(a_t | s_t) · P(s_{t+1} | s_t, a_t)`. Take the log, and the product turns into a sum:

```text
  log p_θ(τ) = log p(s_0)
             + Σ_t log π_θ(a_t | s_t)        <-- depends on θ
             + Σ_t log P(s_{t+1} | s_t, a_t) <-- no θ (grad = 0)
```

Differentiating with respect to `θ` kills `p(s_0)` and the unknown environment transition `P(s_{t+1} | s_t, a_t)` completely. That makes policy gradients **100% model-free**: you never need a differentiable model of `pytest`, Linux, or physics.

**Plain-English intuition:** Sample `N` rollouts using `π_θ` (**REINFORCE**, Williams 1992). For every token `a_t` taken in rollout `τ`, compute the exact same log-prob gradient SFT uses — and multiply it by `R(τ)`. **Increase the log-prob of actions that led to high return; decrease the log-prob of actions that led to low return.** In PyTorch, you differentiate a surrogate loss where advantages are detached constants:

```python
# Critic-free RLOO policy gradient (G rollouts per prompt)
# logprobs: [G, T] token log-probs under current policy pi_theta
# rewards:  [G]    scalar verifier score per rollout (detached)
sum_r = rewards.sum()
baseline = (sum_r - rewards) / (G - 1)          # leave-one-out
adv = (rewards - baseline).detach()             # zero-bias A_i
loss = -(logprobs.sum(dim=-1) * adv).mean()     # ascend J(theta)
loss.backward()
```

---

### 3.4 Variance Reduction: Reward-to-Go, Baselines & Worked Math

Vanilla REINFORCE is unbiased — in expectation it points uphill — yet its **gradient variance is catastrophic**. Two zero-bias fixes slash that variance and take us straight to GRPO and PPO.

**Fix 1 — Causality (Reward-to-Go `G_t`):** Action `a_t` at turn 4 of an agent loop cannot change rewards already collected in turns 1–3. Multiplying `∇_θ log π_θ(a_t | s_t)` by earlier rewards injects pure noise whose expectation is zero. Replace full trajectory return `R(τ)` with **reward-to-go** `G_t = Σ_{k ≥ t} γ^{k-t} · r_k`: each action is credited *only* for rewards from `t` onward.

**Fix 2 — State-Dependent Baselines `b(s_t)`:** Subtract any function `b(s_t)` that depends on the state (or prompt), **never on the sampled action `a_t`**:

```text
  ∇_θ J(θ) = E[ Σ_t ∇_θ log π_θ(a_t | s_t) · (G_t - b(s_t)) ]
```

**Why this adds ZERO bias (3-line proof):** For any fixed state `s`, the subtracted term vanishes identically in expectation because probabilities always sum to `1`:

```text
  E_{a~π}[ ∇_θ log π_θ(a|s) · b(s) ]
    = b(s) · Σ_a π_θ(a|s) · (∇_θ π_θ(a|s) / π_θ(a|s))
    = b(s) · ∇_θ (Σ_a π_θ(a|s))  =  b(s) · ∇_θ(1)  =  0
```

**Worked 2-Rollout Numeric Micro-Example:** Suppose a coding prompt yields two rollouts from `π_θ`, with identical log-prob gradient magnitudes `‖g_1‖ = ‖g_2‖ = 1` pointing in opposite directions (`g_1 = -1`, `g_2 = +1`). Rollout 1 scores `R_1 = +100` (slow passing code) and Rollout 2 scores `R_2 = +102` (fast passing code):

```text
  WITHOUT BASELINE (b = 0):
    Rollout 1 grad:  +100 · (-1) = -100  (pushes slow code UP!)
    Rollout 2 grad:  +102 · (+1) = +102  (pushes fast code UP!)
    Mean grad = (-100 + 102) / 2 = +1.0
    Single-rollout grad std ≈ 101.0      <-- 101x noise-to-signal!

  WITH PROMPT BASELINE (b(s) = 101, mean of the two scores):
    Rollout 1 grad:  (100 - 101) · (-1) = +1  (pushes slow DOWN!)
    Rollout 2 grad:  (102 - 101) · (+1) = +1  (pushes fast UP!)
    Mean grad = (+1 + 1) / 2     = +1.0  <-- EXACT unbiased mean!
    Single-rollout grad std      = 0.0   <-- variance crushed!
```

Without a baseline, both rollouts scream `+100` and `+102` in opposite directions, forcing tiny learning rates or massive batches just to cancel the constant offset. Subtracting `b(s) = 101` preserves the exact `+1.0` true gradient while collapsing the noise floor.

**From Baseline to Modern LLM RL:** Setting `b(s_t) = V^π(s_t)` makes `G_t - b(s_t)` an unbiased estimate of the **Advantage `A^π(s_t, a_t)`**. Every modern post-training algorithm is just a different engineering choice for estimating `b(s)`:

- **PPO ([Ch. 18](../04-alignment-and-reasoning/18-rlhf-reward-models-and-ppo.md), [Ch. 41](41-actor-critic-ppo-and-q-learning.md)):** Train a separate neural network critic `V_ψ(s_t)` + GAE for token-level baselines.
- **RLOO (Leave-One-Out):** Sample `G` responses for prompt `x`; use the mean of the *other* `G - 1` responses as a strictly action-independent baseline: `b_i = (1 / (G - 1)) · Σ_{j ≠ i} r_j`.
- **REINFORCE++ / REINFORCE++-baseline:** Subtract a local prompt baseline (or zero) and normalize advantages by the **global batch** mean and standard deviation.
- **GRPO ([Ch. 21](../04-alignment-and-reasoning/21-rlvr-grpo-dapo-and-frontier-post-training.md)):** Sample `G` responses per prompt; use group mean `μ` as baseline and divide by group std `σ`: `A_i = (r_i - μ) / σ`.

---

### 3.5 On-Policy Cost & Importance Sampling (`π_θ / π_old`)

Look closely at the expectation in REINFORCE: `τ ~ π_θ`. The gradient is valid **only** if the rollouts were generated by the *exact* current weights `θ`. The moment AdamW steps to `θ'`, your entire rollout batch becomes stale — vanilla REINFORCE throws it away after **one** gradient update.

For LLMs, autoregressive rollout generation dominates wall-clock cost (`60%–80%` of training time). Burning a 16k-token rollout batch on a single optimizer step wastes huge GPU fleets.

**Importance Sampling (IS)** lets you reuse rollouts collected under `π_old` to compute expectations under updated `π_θ` by reweighting each sampled action by the probability ratio `ρ_t`:

```text
  E_{a ~ π_θ}[ f(a) ]  =  E_{a ~ π_old}[ ρ · f(a) ]

  where   ρ_t(θ) = π_θ(a_t | s_t) / π_old(a_t | s_t)
```

Plug this into the advantage policy gradient and you get the **off-policy surrogate objective** that enables `2–4` mini-epochs of gradient steps per rollout batch:

```text
  J_IS(θ) = E_{τ ~ π_old}[ Σ_t ρ_t(θ) · A_t ]
          = E_{τ ~ π_old}[ Σ_t (π_θ(a_t|s_t) / π_old(a_t|s_t)) · A_t ]
```

**The catch:** When `π_θ` drifts far from `π_old`, `ρ_t` explodes on tokens that used to be rare under `π_old`, sending gradient variance to infinity and collapsing the model. Constraining `ρ_t` inside `[1 - ε, 1 + ε]` is literally **PPO's clipped surrogate** — the exact cliffhanger that opens [Chapter 41](41-actor-critic-ppo-and-q-learning.md).

---

## 4. What Ships in Production (2025–2026)

Between 2024 and 2026, production LLM and robotics teams rediscovered a humbling systems truth: **simple critic-free policy gradients often beat complex actor-critic stacks at frontier scale.**

- **The Critic-Free LLM Comeback (RLOO, REINFORCE++, GRPO/DAPO):** Ahmadian et al. (*Back to Basics*, Cohere For AI, ACL 2024) showed that because LLMs start from strong SFT checkpoints and receive sparse terminal rewards, PPO's twin-size value critic is often dead weight. **RLOO** matched or beat PPO and DPO while cutting training VRAM roughly in half. In 2025, **GRPO** (DeepSeek-R1) and **DAPO** scaled critic-free RLVR to 671B MoEs, while **REINFORCE++** and **REINFORCE++-baseline** (Hu et al., 2025; shipped in **OpenRLHF**) fixed small-group std bias by pairing prompt-level baselines with global-batch advantage normalization and PPO-style clipping:

| Algorithm | Baseline `b(s)` | Advantage Scaling | Critic Net? |
| :--- | :--- | :--- | :--- |
| **RLOO** | Leave-one-out prompt mean | Unnormalized (`r_i - b_i`) | No |
| **GRPO** | Prompt group mean `μ_g` | Local group std `σ_g` | No |
| **REINFORCE++** | Global or prompt group mean | Global batch std `σ_batch` | No |
| **PPO (Ch. 41)** | Learned critic `V_ψ(s_t)` | GAE + batch normalization | Yes (`~2x` VRAM) |
- **DAgger Reborn as On-Policy Distillation:** Rather than choosing between brittle SFT (BC) and expensive sparse-reward RL, 2025–2026 distillation stacks (**GKD**, Google DeepMind; **Thinking Machines Lab**, Oct 2025) run student rollouts on-policy and query a frozen frontier teacher for per-token Reverse-KL supervision. You get DAgger's `O(ε · H)` error-recovery guarantee with dense token-level gradients.
- **Robotics VLAs (`Diffusion Policy`, Physical Intelligence `π₀` → `π₀.6`+):** Modern Vision-Language-Action models like **`π₀`** pretrain flow-matching action experts (`50 Hz` continuous control) via large-scale behavioral cloning on teleoperation demos. Pure BC reliably hits the `O(ε · H²)` compounding-error ceiling on multi-minute dexterous chores (folding laundry, bussing tables). Production VLA pipelines (`π₀.6`+) break past human-demo ceilings by layering **human-gated DAgger** and **online RL post-training** directly on top of the cloned policy.

---

## 5. Trade-Offs & Production Gotchas

| Method | Signal & Distribution | Sample Efficiency | Core Failure Mode |
| :--- | :--- | :--- | :--- |
| **BC (SFT)** | Static expert actions (off-policy) | High | `O(ε · H²)` compounding shift |
| **DAgger / On-Policy KD** | Live oracle / teacher (on-policy) | High | Needs strong interactive oracle |
| **REINFORCE / RLOO** | Scalar `R(τ)` (strictly on-policy) | Low (`1` step/batch) | High variance; zero signal if all fail |
| **IS Policy Gradient** | Scalar `R(τ)` (slightly off-policy) | Medium (`2–4` epochs) | Ratio `π_θ/π_old` explodes unclipped |

**Four production gotchas that burn real GPU clusters:**

- **Forgetting causal reward-to-go in multi-turn agents:** In single-turn RLVR (`r_t = 0` until EOS), `G_t = R(τ)` for every token, so skipping causality is harmless. The instant you add per-turn tool penalties or intermediate step rewards in Agentic RL ([Ch. 22](../04-alignment-and-reasoning/22-agentic-rl-and-tool-integrated-reasoning.md)), crediting turn 5 for turn 1's reward injects massive variance and stalls convergence.
- **Accidental action-dependent baselines:** The zero-bias proof requires `b(s)` to be independent of the sampled action `a`. Including rollout `i`'s own reward `r_i` inside its baseline (as in naive group mean `(1/G)·Σ r_j` vs. RLOO's `(1/(G-1))·Σ_{j≠i} r_j`) scales the gradient by `(G - 1) / G`, and dividing by per-prompt `σ` (vanilla GRPO) introduces question-difficulty bias — which is why Dr. GRPO and REINFORCE++-baseline drop local `σ` division or switch to global batch std.
- **Unclipped importance ratios & async staleness:** In decoupled rollout/trainer fleets (vLLM workers feeding an FSDP trainer asynchronously), even 1–2 steps of policy lag push `π_θ / π_old` past `5x–100x` on low-probability tokens. Without PPO clipping (or token-level IS truncation / sequence-level GSPO ratios), a single stale batch spikes grad norms into `NaN`.
- **Zero-variance groups under sparse binary rewards:** If a prompt is too hard (`r = [0, 0, 0, 0]`) or too easy (`r = [1, 1, 1, 1]`), then `r_i - b(s) = 0` for every rollout — you burn 100% of rollout FLOPs for a literal zero gradient. Production pipelines (DAPO dynamic sampling) filter all-zero / all-one groups and oversample prompts near the `20%–80%` pass-rate frontier.

---

## 6. 60-Second Cheat Sheet

- **MDP `(S, A, P, R, γ)` for LLMs:** `s_t` = prompt + prefix, `a_t` = next token, `P` = deterministic append (or stochastic shell/API in agents), `R` = terminal RM/verifier score, `γ = 1.0` for finite text episodes (`0.99` for long robotics control).
- **Advantage `A^π(s, a) = Q^π(s, a) - V^π(s)`:** Measures how much better action `a` performed than the policy's average from state `s`; zero-mean under `π`.
- **BC = SFT fails as `O(ε · H²)`:** One slip moves the model into unseen states where errors snowball. **DAgger** queries an expert on the *policy's own states* to restore `O(ε · H)` — **On-Policy Distillation** is DAgger for LLMs.
- **Log-Derivative Trick:** `∇_θ J(θ) = E[ Σ_t ∇_θ log π_θ(a_t | s_t) · (G_t - b(s_t)) ]`. Dynamics `P` vanish (model-free); any state-only baseline `b(s_t)` is **100% unbiased** and crushes variance.
- **Critic-free lineage:** Reward-to-Go + Baseline → **RLOO** (leave-one-out mean) → **REINFORCE++** (global batch norm) → **GRPO / DAPO** (group-relative norm).
- **Importance Sampling (`ρ = π_θ / π_old`):** Lets you reuse expensive rollouts for multiple gradient steps, *provided* you bound `ρ` — which leads straight into **Actor-Critic, PPO & Q-Learning** next.

---

**Previous:** [39. Video Generation & Interactive World Models](../08-diffusion-vision-and-world-models/39-video-generation-and-world-models.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [41. Actor-Critic, PPO & Q-Learning](41-actor-critic-ppo-and-q-learning.md)
