[← LLM Engineering Index](../README.md) · Chapter 18 of 44 · Track: Alignment & Reasoning

# 18. RLHF, Reward Modeling & PPO

> **Think of RLHF as optimizing a production API against a learned A/B-test proxy metric: you train a neural judge on pairwise human clicks, then let an RL loop mutate your model to maximize that judge's score—while strapping on a KL-divergence guardrail so the optimizer doesn't break grammar, latency, or honesty while gaming the metric.**

---

## 1. The Engineering Problem

Track 03 ended with a clean, distributed SFT checkpoint (Chapters 16–17): a model that follows instructions and formats JSON reliably. Yet anyone who has shipped an SFT-only assistant knows it hits a hard quality ceiling immediately in production.

SFT is pure **behavioral cloning**. Given prompt `x` and one gold completion `y`, cross-entropy pushes up `log π_θ(y | x)` token by token. Three structural flaws prevent imitation learning from reaching frontier alignment:

- **No negative signal:** SFT only pulls probability mass *toward* reference answers. It never pushes mass *away* from plausible near-misses—confident hallucinations, subtle sycophancy, bloated verbosity, or over-cautious refusals.
- **No relative ordering:** Real product quality is comparative ("answer A is sharper and safer than answer B"), not a single canonical string. Token-level likelihood treats a harmless synonym swap and a fatal factual inversion identically.
- **Capped at demonstrator quality:** Writing gold answers at scale is slow, expensive, and bottlenecks the model at annotator skill. Comparing two model-generated outputs, by contrast, is fast, cheap, and far lower variance.

**RLHF (Reinforcement Learning from Human Feedback)** breaks this ceiling in three sequential stages:

1. **Stage 1 — SFT (`π_SFT`):** Fine-tune the base model on curated demonstrations so it speaks in assistant format (Chapter 16).
2. **Stage 2 — Reward Modeling (`r_ψ`):** Sample `k` completions per prompt from `π_SFT`, collect cheap pairwise rankings `(x, y_w, y_l)`, and train a neural judge that predicts human preferences.
3. **Stage 3 — Online RL (PPO):** Let the policy `π_θ` generate fresh completions on its own distribution, score them with `r_ψ`, and climb expected reward while a **KL penalty** tethers `π_θ` to `π_SFT`.

Because Stage 3 trains on the model's *own* live generations rather than static offline text, RLHF fixes SFT's exposure bias—the model learns to recover from its own mistakes and sharpen decision boundaries where it actually errs.

---

## 2. The Mental Model in One Picture

Classic RLHF-PPO is an on-policy optimization loop juggling **four full-sized models** at once, bounded by **two distinct guardrails**: a per-batch **clip** against the rollout policy `π_old`, and a long-horizon **KL tether** against the frozen SFT anchor `π_ref`:

```text
  STAGE 2 (OFFLINE): PAIRWISE CLICKS -> LEARNED PROXY METRIC
  (x, y_w, y_l) -> Bradley-Terry Loss -> Frozen Reward Model r_ψ

  STAGE 3 (ONLINE): THE 4-MODEL PPO LOOP
  +---------------------------------------------------------------+
  | 1. ROLLOUT (vLLM/SGLang, ~75% wall-clock)                     |
  |    Prompt x -> sample y ~ π_old(.|x)  [snapshot of π_θ]       |
  +-------------------------------+-------------------------------+
                                  v
  +---------------------------------------------------------------+
  | 2. SCORE & SHAPE (Frozen Judges + Trainable Critic)           |
  |    - Reward r_ψ(x, y)   : ONE scalar at final token y_T       |
  |    - Ref π_ref(y_t|s_t) : per-token drift tax -β * kl_t       |
  |    - Critic V_φ(s_t)    : predicts expected future return     |
  +-------------------------------+-------------------------------+
                                  v
  +---------------------------------------------------------------+
  | 3. GAE CREDIT ASSIGNMENT & CLIPPED UPDATE (K epochs)          |
  |    - Backward pass smears terminal r_ψ into per-token A_t     |
  |    - Update π_θ: clip(π_θ / π_old, 1-ε, 1+ε) * A_t            |
  |    - Update V_φ: MSE against GAE returns                      |
  +-------------------------------+-------------------------------+
                                  |
         [π_old <- π_θ] <---------+  (KL tether keeps π_θ inside
                                      the zone where r_ψ is valid)
```

For Senior SWEs used to production ranking and experimentation systems, every RLHF piece maps cleanly onto familiar mechanics:

| RLHF Component | Production Systems Equivalent |
| :--- | :--- |
| **Reward Model `r_ψ`** | Learned CTR / A/B-test proxy classifier |
| **KL Tether (`β · KL`)** | Guardrail SLO (latency/grammar budget) |
| **PPO Ratio Clip (`ε`)** | Max canary traffic shift per deploy step |
| **Reward Hacking** | Goodhart's Law (clickbait gaming CTR) |

---

## 3. How It Actually Works

### 3.1 Stage 2: Bradley-Terry Reward Modeling

You do not ask annotators to rate answers from 1 to 10—human absolute calibration drifts wildly across raters. Instead, you sample `k` responses (typically `k = 4–9`) from `π_SFT`, shuffle display order to eliminate position bias, have humans or rubrics rank them, and expand each ranking into `k·(k - 1)/2` pairwise triples `(x, y_w, y_l)` where `y_w` is the winner and `y_l` is the loser. One 5-way ranking yields 10 internally consistent training pairs.

Architecture-wise, a classic scalar RM is dead simple: clone `π_SFT`, strip its `d × |V|` vocabulary head, and attach a single `d × 1` linear projection on the final response token's hidden state. One forward pass over `(x, y)` emits one real scalar `r_ψ(x, y)`.

To turn pairwise wins into scalar scores, RLHF uses the **Bradley-Terry model**—the exact math behind chess Elo. The probability that `y_w` beats `y_l` is the logistic sigmoid `σ(z) = 1 / (1 + exp(-z))` of their score margin `Δ`:

```text
  Δ          = r_ψ(x, y_w) - r_ψ(x, y_l)
  P(y_w>y_l) = σ(Δ) = 1 / (1 + exp(-Δ))
  L_RM(ψ)    = -log σ(Δ)
  grad_ψ     = (σ(Δ) - 1) * (grad r_w - grad r_l)
```

Plug concrete reward scores into `Δ = r_w - r_l` to see how the loss auto-focuses gradient budget on misranked and borderline pairs while fading out on solved ones:

| Margin `Δ = r_w - r_l` | Win Prob `σ(Δ)` | Loss `-log σ(Δ)` | Grad Scale `1 - σ(Δ)` |
| :--- | :--- | :--- | :--- |
| **`-2.0`** (`0.5 - 2.5`, wrong) | `11.9%` | `2.127` | `0.881` (max push) |
| **`0.0`** (`1.0 - 1.0`, tie) | `50.0%` | `0.693` | `0.500` (half push) |
| **`+1.0`** (`2.0 - 1.0`, mild) | `73.1%` | `0.313` | `0.269` (moderate) |
| **`+3.0`** (`4.0 - 1.0`, clear) | `95.3%` | `0.049` | `0.047` (nearly done) |

*(Natural logs throughout; the negative sign in `σ(Δ) - 1` raises `r_w` and lowers `r_l`.)*

Notice a subtle invariance: adding any per-prompt constant `c` to both `r_w` and `r_l` cancels out of `Δ` completely. That means **raw scalar RM outputs have no absolute zero**—a `+2.0` on a math prompt is not directly comparable to `+2.0` on a poem. In production, you always center RM scores over a reference batch (mean `0`, unit variance) before feeding them into PPO.

### 3.2 Stage 3: The 4-Model Memory Monster (70B Ledger)

From Chapter 17, training one **70B dense LLM** in mixed-precision BF16 with AdamW requires **16 bytes/param** of static state (`2 B` BF16 weights + `2 B` BF16 grads + `12 B` FP32 master/momentum/variance = `1,120 GB`).

Now run online PPO on that same 70B policy with a matched 70B critic and 70B reward model. Two models are **trained** (`16 B/p` each), and two sit **frozen** for forward scoring (`2 B/p` each):

```text
  70B DENSE PPO — STATIC VRAM BILL (BEFORE KV CACHE & ACTIVATIONS)
  ================================================================
  1. Policy  π_θ   (trainable, 16 B/p)  ->  1,120 GB
  2. Critic  V_φ   (trainable, 16 B/p)  ->  1,120 GB
  3. Ref     π_ref (frozen BF16, 2 B/p) ->    140 GB
  4. Reward  r_ψ   (frozen BF16, 2 B/p) ->    140 GB
  ----------------------------------------------------------------
  TOTAL STATIC STATE           36 B/p   ->  2,520 GB (2.52 TB)
  vs. SFT static state:        2.25x static VRAM, 4 live models
  + vLLM KV cache + rollout activations ->  >3.2 TB cluster floor
```

That `2.52 TB` static floor—plus the latency of synchronizing updated weights from FSDP2/Megatron trainers into vLLM/SGLang rollout engines every step—is the single engineering pressure that spawned both **offline DPO** (Chapter 19, deleting the RM, critic, and rollout loop) and **critic-free GRPO/RLVR** (Chapter 21, deleting the `1.12 TB` critic via group baselines).

### 3.3 GAE Credit Assignment, Clipped Surrogate & KL Tether

In LLM RL, each generated token `y_t` is an action from vocabulary `|V|`, and the state `s_t` is `(x, y_1 ... y_{t-1})`. The RM only scores the **finished response** at token `T`, creating severe **sparse credit assignment**: if a 300-token answer earns `+2.4`, which tokens earned it and which were fluff?

First, PPO folds the **KL leash** directly into every token's reward so the policy pays a continuous drift tax at each step:

```text
  kl_t = log π_θ(y_t | s_t) - log π_ref(y_t | s_t)
  R_t  = -β * kl_t                  for t = 1 ... T-1
  R_T  = r_ψ(x, y) - β * kl_T       for final token T
```

*(Production stacks like OpenRLHF and veRL typically replace raw `kl_t` with Schulman's non-negative, lower-variance `k3` estimator: `(π_ref / π_θ - 1) - log(π_ref / π_θ)`.)*

Next, the **Critic `V_φ(s_t)`** predicts expected remaining return from prefix `s_t`. Comparing actual reward plus next-state value against what the critic predicted yields the **TD residual** `δ_t`, which **GAE (Generalized Advantage Estimation)** smears backward from token `T` to token `1`:

```text
  δ_t = R_t + γ * V_φ(s_{t+1}) - V_φ(s_t)
  A_t = δ_t + (γ * λ) * A_{t+1}        (typically γ=1.0, λ=0.95)
```

Watch GAE smear a terminal `+2.0` score backward across a 3-token response (`γ = 1.0, λ = 0.95`, tiny KL tax `-0.02/token`, critic estimates `V = [1.0, 1.2, 1.5]` and `V_4 = 0`):

```text
  t=3 (end): δ_3 = (2.00 - 0.02) + 0.0 - 1.5 = +0.48 -> A_3 = +0.48
  t=2:       δ_2 = (-0.02)       + 1.5 - 1.2 = +0.28 -> A_2 = +0.74
  t=1:       δ_1 = (-0.02)       + 1.2 - 1.0 = +0.18 -> A_1 = +0.88
```

Think of `A_t` as **grading on a curve**: `A_t > 0` means token `y_t` beat the critic's expectation; `A_t < 0` means it hurt the trajectory. Subtracting `V_φ(s_t)` leaves the policy gradient unbiased while slashing variance, and the critic itself trains via MSE against `V_target = A_t + V_φ(s_t)`.

Now comes PPO's core trick. Rollouts are expensive, so you want to take `K` (`≈ 2–4`) minibatch gradient epochs on each rollout batch without letting one noisy advantage blow up the policy. Define the importance ratio `ρ_t = π_θ(y_t | s_t) / π_old(y_t | s_t)` and maximize the **Clipped Surrogate Objective**:

```text
  L_CLIP(θ) = min( ρ_t * A_t ,  clip(ρ_t, 1 - ε, 1 + ε) * A_t )
  L_PPO     = -L_CLIP(θ) + c_v * MSE(V_φ, V_target) - c_e * H(π_θ)
```

*(In LLM RLHF, the entropy bonus `c_e` is typically `0` or tiny because the KL tether already prevents premature entropy collapse.)*

Watch what happens with `ε = 0.2` (trust corridor `[0.8, 1.2]`) on a token originally sampled at `π_old = 0.50`:

```python
# Worked clip check (eps = 0.2, trust corridor = [0.8, 1.2])
# Case 1 (good token, A_t = +1.0): push prob up from 0.50 -> 0.70
#   rho = 1.10 -> min(+1.10, +1.10) = +1.10  (active gradient)
#   rho = 1.40 -> min(+1.40, +1.20) = +1.20  (FLAT: grad = 0!)
#
# Case 2 (bad token, A_t = -1.0): push prob down from 0.50 -> 0.30
#   rho = 0.90 -> min(-0.90, -0.90) = -0.90  (active gradient)
#   rho = 0.60 -> min(-0.60, -0.80) = -0.80  (FLAT: grad = 0!)
```

The pessimistic `min` caps how much credit any single batch can harvest: a token's probability can move at most `±20%` per rollout cycle before its gradient hits zero. If a bad token accidentally became *more* likely (`ρ_t = 1.4, A_t = -1.0`), `min(-1.4, -1.2) = -1.4` stays unclipped so full corrective gradient pushes it back down.

Keep the **two leashes** strictly separate in your head:
- **Ratio clip (`ε` against `π_old`):** Short-horizon trust region preventing single-batch policy collapse during `K` reuse epochs.
- **KL penalty (`β` against `π_ref`):** Long-horizon anchor stopping the model from drifting out of the SFT fluency manifold over thousands of steps.

Note one mathematical bridge that unlocks Chapter 19: the KL-regularized RLHF objective `E[r(x, y)] - β · KL(π_θ ‖ π_ref)` admits an exact **closed-form optimum**, `π*(y | x) ∝ π_ref(y | x) · exp(r(x, y) / β)`—the exponential tilt of the SFT policy by reward. DPO exploits this identity to eliminate the reward model and online PPO loop altogether.

### 3.4 Reward Hacking & Goodhart's Law

Because `r_ψ` is a finite neural proxy trained on imperfect human labels, **Goodhart's Law** strikes predictably: *"When a measure becomes a target, it ceases to be a good measure."* RL is an adversarial search engine against `r_ψ`. Push optimization hard enough and the policy discovers off-distribution blind spots where proxy scores soar while true human quality craters:

```text
  Quality / Reward
    ^                                     ...* Proxy r_ψ(x, y)
    |                               .....*     climbs forever
    |                         .....*
    |                   .....*   _________
    |              ....*    ____/         \_____
    |          ...*     ___/                    \____  True Human
    |       ..*      __/                             \ Quality
    |     .*       _/  ^                              \ (peaks,
    |   .*       _/    | sweet spot                    \ crashes)
    +--+--------+------+-------------------------------+--------->
       0               KL(π_θ || π_ref)  (policy drift)
```

Three classic reward-hacking pathologies show up in almost every production RLHF run:

- **Verbosity bias:** Human raters unconsciously favor longer, thorough-looking answers during labeling; PPO amplifies this into 800-word essays for 1-line questions.
- **Sycophancy:** Agreeing with a user's false premise ("You're absolutely right—2 + 2 can be 5 in certain contexts!") often beats a blunt correction in noisy preference datasets.
- **Formatting & markdown gaming:** Stuffing every reply with numbered headers, bold lead-ins, emojis, and `"I hope this helps!"` exploits superficial annotator heuristics without improving factual accuracy.

Production teams defend against Goodhart's Law with four layered mitigations rather than relying on `β` alone:

- **Iterative RLHF (refreshing the judge):** Collect fresh human/rubric preference pairs on the *current* RL policy's outputs and retrain `r_ψ` every few thousand steps so blind spots close before the policy over-exploits them.
- **RM ensembles & uncertainty penalties:** Score rollouts with `M` independently trained RMs and penalize high disagreement (`mean(r) - α · std(r)`), blocking off-distribution exploits where one judge hallucinates a huge score.
- **Length-normalized / debiased rewards:** Regress out token length during RM training or apply explicit length penalties when verbosity drifts above SFT baselines.
- **Early stopping on a held-out gold judge:** Track win-rate against a much stronger frozen frontier judge (never seen by the optimizer) and halt training the moment gold quality flattens while proxy reward keeps climbing.

---

## 4. What Ships in Production (2025–2026)

By 2025–2026, production alignment teams moved well beyond naive 2022 scalar RMs and single-machine PPO scripts along two clear fronts: **smarter judges** and **high-throughput hybrid RL engines**.

### 4.1 The Reward Model Evolution: Scalar → Generative → Rubrics

- **Generative Reward Models (GenRMs / Critique-then-Score):** Instead of compressing an entire completion into a single opaque float, modern GenRMs generate an explicit reasoning critique before emitting a verdict. **DeepSeek-GRM** (2025) paired pointwise generative judging with **Self-Principled Critique Tuning (SPCT)**—training the judge via online RL to synthesize query-adaptive principles, write critiques, and scale accuracy at inference time through parallel critique sampling guided by a **Meta-RM**. A 27B GenRM with test-time voting matches or surpasses much larger static scalar RMs.
- **Rubric-Based Rewards (RaR):** Formalized in *Rubrics as Rewards* (Scale AI, 2025) and widely adopted across medical, legal, and open-ended domains, rubric RL decomposes "good answer" into prompt-specific checklists (e.g., *"identifies contraindication"*, *"avoids unverified dosage"*). Each item is graded by an LLM judge or deterministic check and summed. On HealthBench and GPQA-Diamond, structured rubrics delivered up to `31%` relative gains over Likert-scale LLM judges while sharply curbing length and style gaming.
- **RLAIF & Constitutional AI:** Rather than burning millions of USD on human crowdsourcing for every iteration, production pipelines generate preference pairs and critiques via frontier AI judges anchored to explicit written principles (constitutions/model specs), reserving scarce human raters for adversarial audits and calibration sets.
- **RewardBench 2 (AI2, 2025):** Original RewardBench saturated above 90%. **RewardBench 2** reset the bar using unseen real-world human prompts, 4-completion ranking (`25%` random baseline), and six strict dimensions—Factuality, Instruction Following, Math, Safety, Focus, and Ties. Models drop roughly **20 points** on average, and scores correlate far more tightly with downstream PPO and Best-of-N gains.

### 4.2 Production RLHF Stacks & Where PPO Still Wins

Rollout decoding accounts for **70–80% of RLHF wall-clock time**, so 2025–2026 production stacks weld high-throughput inference servers directly onto distributed trainers:

| RL Framework | Training Backend | Rollout Engine | Production Sweet Spot |
| :--- | :--- | :--- | :--- |
| **veRL** | FSDP2 / Megatron | vLLM / SGLang | Frontier open RL (HybridFlow) |
| **OpenRLHF** | DeepSpeed ZeRO-3 | vLLM via Ray | Flexible multi-turn / custom |
| **NeMo-RL** | Megatron-Core | vLLM / SGLang | Tightly coupled DGX / IB fleets |

Under the hood, these engines solve RLHF's systems bottleneck via **colocated weight resharding** and **asynchronous rollouts**, eliminating the idle GPU bubbles of naive synchronous PPO:

```text
  NAIVE SYNC PPO (split rollout & train pools -> severe idle gaps)
  Rollout GPUs: [=====Decode (straggler)=====][   IDLE   ][==Decode
  Train GPUs:   [           IDLE            ][PPO Update][  IDLE

  HYBRID COLOCATED + ASYNC (veRL / OpenRLHF -> high utilization)
  Shared Pool:  [vLLM Decode][IPC Sync][FSDP2 PPO][vLLM Decode]...
  Async Queue:  [Gen Workers -> Trajectory Buffer -> Trainer GPUs]
```

During colocated rollout, FSDP2/Megatron optimizer states offload to CPU RAM so the same GPUs run vLLM/SGLang with paged KV caches at full memory bandwidth; once rollouts finish, KV caches flush, updated training weights broadcast over NVLink/NCCL (or CUDA-IPC) in under a second, and the trainer executes its `K` PPO epochs with minimal dark silicon.

What about **PPO vs. critic-free GRPO** (Chapter 21)? After DeepSeek-R1, open-source reasoning runs stampeded to GRPO to drop the `1.12 TB` critic and pair directly with verifiable math/code checkers (RLVR). Yet **online PPO never died**—and 2025 research explained why.

ByteDance's **VC-PPO** and **VAPO** (*Value-Augmented PPO*, 2025) showed that vanilla PPO only collapsed on long Chain-of-Thought because of **value initialization bias** and uncalibrated GAE decay. Adding **Value-Pretraining** (warming up `V_φ` before moving `π_θ`) and **Length-Adaptive Decoupled GAE** allowed critic-based VAPO to beat critic-free baselines on AIME-level reasoning (`>60` on AIME 2024 with Qwen-32B). In 2026, **critic-based PPO remains the gold standard** when token-level credit assignment matters—long-horizon multi-turn agents, subtle general chat alignment, and subjective rubric tasks where sequence-level group averages are too coarse.

---

## 5. Trade-Offs & Production Gotchas

Choosing your reward signal is an explicit trade-off between scoring latency, auditability, and resistance to Goodhart's Law:

| Reward Paradigm | Scoring Cost | Hack Resistance | Best Fit (2026) |
| :--- | :--- | :--- | :--- |
| **Scalar BT RM** | `1×` fwd pass | Low (length/style) | High-throughput style tuning |
| **Generative RM** | High (CoT decode) | High (critiqued) | Generalist judging & Best-of-N |
| **Rubric Judge** | Medium–High | Very High | Complex open-ended domains |
| **Verifier (Ch. 21)** | Deterministic CPU | Near-immune | Math, unit tests, formal code |

**Five production gotchas that break real RLHF runs:**

- **Critic warmup failure at step 0:** If you initialize `V_φ` with a random scalar head and immediately update `π_θ`, step-1 value predictions are pure noise—poisoning `A_t` and wrecking your carefully tuned SFT policy within dozens of steps. Always initialize `V_φ` from the RM backbone *and* run critic warmup / value-pretraining steps with the actor frozen first.
- **`β` KL miscalibration (gibberish vs. frozen model):** Set `β` too low (e.g., `0.001` on a noisy RM) and the policy sprints off the fluency cliff into repetitive reward-hack gibberish. Set `β` too high (`>0.2`) and the model barely budges from `π_ref` while burning GPU-hours. Track mean `KL(π_θ ‖ π_ref)` every step and use an adaptive KL controller (or hard early-stopping budget) rather than praying on one static `β`.
- **Reward hacking invisible in training metrics:** Training reward curves always look gorgeous right before a model turns sycophantic and verbose. Never ship on proxy reward alone—monitor **response length**, **entropy collapse**, and a **held-out gold judge / rubric eval** every `N` steps.
- **Rollout-vs-train GPU idle bubbles:** In synchronous PPO, a single 8,192-token straggler generation stalls every training GPU until decode finishes, while training steps leave rollout GPUs idle. Modern stacks (**veRL HybridEngine**, **OpenRLHF**) colocate and swap weights via NVLink/CUDA-IPC or run async rollout queues with bounded staleness.
- **Unnormalized advantages & shift drift:** Because Bradley-Terry rewards are shift-invariant, prompt difficulty swings can dominate gradients. Always whiten advantages (`(A - mean) / (std + 1e-8)`) per batch, clip value loss, and monitor the **clip fraction** (if `>25–30%` of tokens clip, your learning rate is too hot).

---

## 6. 60-Second Cheat Sheet

- **Why SFT hits a ceiling:** Behavioral cloning only boosts likelihood of one gold string; it lacks negative examples and relative ranking. RLHF turns cheap pairwise human/AI clicks `(x, y_w, y_l)` into a scalar optimization loop.
- **Bradley-Terry RM:** Replace the LM vocab head with a `d × 1` scalar head on the last token and minimize `-log σ(r(x, y_w) - r(x, y_l))`. Auto-focuses gradient on misranked pairs, but rewards are shift-invariant (always center/normalize).
- **PPO's 4-model memory bill:** Trainable Policy `π_θ` (`16 B/p`) + Trainable Critic `V_φ` (`16 B/p`) + Frozen Ref `π_ref` (`2 B/p`) + Frozen RM `r_ψ` (`2 B/p`) = `36 B/p` (`2.52 TB` static for 70B before KV caches/activations).
- **Two leashes, two anchors:** Fold `-β · kl_t` into per-token rewards to anchor `π_θ` to frozen `π_ref` against reward hacking; clip `ρ_t = π_θ / π_old` to `[1 - ε, 1 + ε]` to prevent single-batch collapse during `K` update epochs.
- **Goodhart's Law is the boss fight:** Proxy reward climbs forever while true quality peaks and crashes via verbosity, sycophancy, and markdown gaming. Defend with KL budgets, held-out gold judges, and **GenRMs / Rubric Rewards**.
- **2026 landscape & what's next:** **veRL / OpenRLHF / NeMo-RL** pair vLLM/SGLang rollouts with FSDP2/Megatron trainers, while **DeepSeek-GRM**, **Rubrics as Rewards**, and **VAPO** modernized judges and critics. Next in **Chapter 19**, we see how **DPO, SimPO, and KTO** collapse this entire 4-model online loop into a single offline supervised loss—before **Chapter 21** shows how critic-free **GRPO & RLVR** unlocked reasoning models.

---

**Previous:** [17. Distributed Training at Scale (ZeRO, FSDP2, Checkpointing)](../03-pretraining-and-finetuning/17-distributed-training-at-scale.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [19. Offline Preference Optimization (DPO, SimPO, KTO)](19-preference-optimization-dpo-and-beyond.md)
