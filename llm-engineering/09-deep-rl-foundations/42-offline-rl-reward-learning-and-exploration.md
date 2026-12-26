[← LLM Engineering Index](../README.md) · Chapter 42 of 44 · Track: Deep RL Foundations

# 42. Offline RL, Reward Learning & Exploration

> **Online RL assumes a sandbox where bad ideas are cheap and scalar rewards arrive on schedule.** Real production systems hand you immutable Kafka logs you cannot re-roll, human goals you cannot write as a regex, and sparse rewards that trap naive optimizers at zero—forcing you to master pessimism offline, reward inference from behavior, and structured exploration online.

---

## 1. The Engineering Problem

Chapters 40 and 41 built the full online RL engine: policy gradients, GAE, PPO, and off-policy Q-learning. Every one of those algorithms shares a hidden luxury: **whenever the policy guesses wrong, it pokes the live environment and immediately learns the truth**.

Drop that engine into real production software and three walls hit at once:

- **You cannot explore in production (Offline RL):** You cannot A/B-test random ICU dosages, erratic autonomous steering, reckless trading orders, or destructive enterprise agent tool calls just to fill a replay buffer. You inherit a frozen BigQuery or Kafka dump `D` logged by an older behavior policy `π_β`—and your #1 failure mode is **hallucinating massive upside on actions nobody ever logged**.
- **Nobody hands you a clean `r_t` (Reward Learning):** Unit tests and math verifiers (Ch. 21) are the exception. For helpfulness, safe driving, or multi-step enterprise workflows, hand-crafted scalar rewards get ruthlessly Goodharted. You must infer the objective from expert traces, pairwise preferences, or relabeled failures.
- **Sparse rewards starve learning (Exploration):** Even when live rollouts are allowed—in hard robotics or long-horizon LLM reasoning—random noise never stumbles onto a 50-step win. Worse, modern LLM RLVR suffers the mirror failure: **entropy collapse**, where exploiting early wins crushes diversity and kills `pass@k` search.

This capstone closes Track 09 by uniting **Offline RL** (pessimism), **Reward Learning** (where `r` comes from), and **Exploration** (optimism & diversity)—and reveals why the exact same conservatism principle governs RLHF, DPO, and AI safety (Track 10).

---

## 2. The Mental Model in One Picture

One clean duality governs all decision-making under uncertainty: **offline RL demands pessimism** (distrust unseen actions because nothing can refute them), whereas **online exploration demands optimism** (probe uncertain actions because reality immediately corrects you).

```text
  THE UNCERTAINTY DUALITY: OFFLINE PESSIMISM vs. ONLINE OPTIMISM
  ==================================================================

  1) OFFLINE RL (Frozen Log D from π_β — NO live rollouts)
     Predicted Q(s, a) across action space:
       ^                 *  <-- Naive Q: OOD phantom (+10,000!)
       |               /   \    max_{a'} grabs noise; never refuted
       |    ___       /     \
       |  /     \___/        \___   <-- Naive Q(s, a)
       | [  Logged Support D  ]
       |  \_____/             \__   <-- CQL pushes OOD DOWN
       +--------------------------+--> Action space a
            ^
            +-- IQL / AWR: never even query outside logged support!

  2) ONLINE EXPLORATION (Live Env — Immediate Refutation)
     ┌────────────────────────────────────────────────────────────┐
     │ Optimistic Pick (UCB / Thompson / RND / DAPO Clip-Higher)  │
     │  "Uncertain action? Try it!" -> Env gives real r_t -> Fix  │
     └────────────────────────────────────────────────────────────┘
```

Hold one unifying systems invariant as we unpack the mechanics: **Offline RL's support constraint (`-λ · KL(π ‖ π_β)`) is mathematically the exact same safety leash as RLHF's `-β · KL(π ‖ π_ref)` (Ch. 18) and DPO's structural `π_ref` (Ch. 19).** Whenever you optimize against a frozen proxy—whether a Q-network fit on static logs or a frozen Reward Model—drifting outside the training distribution turns neural-net noise into a catastrophic exploit.

---

## 3. How It Actually Works

### 3.1 Offline RL & The OOD Extrapolation Disaster

On paper, off-policy Q-learning (Ch. 41) should work out of the box on a static logged dataset `D = {(s, a, r, s')}`—after all, Bellman optimality backups do not require on-policy rollouts:

```text
  Bellman Target:  y = r + γ · max_{a'} Q_θ(s', a')
  TD Loss:         L(θ) = E_{(s,a,r,s')~D}[ (Q_θ(s, a) - y)^2 ]
```

Run vanilla DQN or SAC on static production logs and Q-values routinely explode to `+1e6` while real-world policy performance crashes to zero. The culprit is the lethal pairing of **`max_{a'}`** with **zero online refutation**.

**Worked numeric micro-example:** Suppose at state `s'`, your production Kafka log `D` only ever observed actions `a_1` and `a_2` (both genuinely worth `+1.0`). Actions `a_3` and `a_4` were never executed in `s'`. Because a neural network outputs *some* number for every input, random weight extrapolation creates a wild phantom spike:

```text
  Logged in D at s'?:   [ yes,  yes,    NO,      NO ]
  True Q*(s', a'):      [ 1.0,  1.0,  -5.0,    -1.0 ]
  Net Q_hat(s', a'):    [ 1.0,  0.9,  +10000,  -0.4 ]
                                         ^
                                   untrained OOD noise!

  Backup 1: max_{a'} Q_hat(s', a') = +10,000  (picks bad a_3!)
  Backup 2: Q(s, a) regresses UP toward r + γ · 10,000
  Backup k: Every upstream state inherits +γ^k · 10,000 phantom
```

In online RL, the agent immediately executes `a_3`, gets slapped with `r = -5.0`, and overwrites the hallucination on the very next gradient step. In offline RL, the log is read-only. The `max` operator becomes an adversarial search engine hunting whichever unseen action happens to carry the highest positive noise, and bootstrapping spreads that phantom backward across the entire state graph.

Why bother fixing Bellman backups instead of running plain Behavioral Cloning (BC) on the logs? Because of **trajectory stitching**: if Log A navigates `s_0 → s_1` cleanly before failing, and Log B stumbles into `s_1` before executing a brilliant `s_1 → s_2` finish, BC can only average the two mediocre runs. Value-based offline RL stitches the winning halves into a policy strictly stronger than *any* single episode in `D`.

### 3.2 The Three Clean Fixes: Pessimism, In-Support Estimation & RCSL

Every production-viable offline RL algorithm disarms that OOD `max` via one of three architectures:

**1. CQL (Conservative Q-Learning) — Push OOD Q-Values Down.**
CQL keeps the standard Bellman loss intact, then bolts on a pessimistic regularizer weighted by `α`: push **down** Q-values of actions the learned policy proposes (which may lie outside `D`) and push **up** Q-values of actions actually verified in `D`:

```text
  L_CQL(θ) = L_Bellman(θ)
           + α · ( E_{s~D, a~π}[Q_θ(s,a)] - E_{(s,a)~D}[Q_θ(s,a)] )
                   └─────────┬──────────┘   └──────────┬─────────┘
                    push OOD policy DOWN      push logged data UP
```

With a sufficiently large `α`, CQL provably learns a **conservative lower bound** on the true expected return of `π`. Whenever the policy tries to chase an unseen phantom peak, the regularizer hammers that peak below the logged data—steering `argmax` safely back inside verified support.

**2. IQL (Implicit Q-Learning) — Never Query OOD Actions at All.**
CQL still samples OOD actions in order to penalize them, making `α` notoriously finicky to tune. **IQL** eliminates the OOD `max` altogether by learning a state-value function `V_ψ(s)` strictly on logged `(s, a) ∈ D` using **expectile regression** (`τ ∈ [0.7, 0.9]`):

```text
  Asymmetric Expectile Loss (u = Q_target(s, a) - V_ψ(s)):
    L_τ(u) = |τ - 1(u < 0)| · u^2
      - u > 0 (Q > V): weight = τ       (e.g., 0.8 -> pull V UP)
      - u < 0 (Q < V): weight = 1 - τ   (e.g., 0.2 -> damp lows)

  1. Fit V_ψ(s) on logged (s, a) ~ D via L_τ   (upper tail of D)
  2. Fit Q_θ(s, a) via target: y = r + γ · V_ψ(s')   (NO max!)
  3. Extract policy via Advantage-Weighted Regression (AWR):
       max_π E_{(s,a)~D}[ exp(β · (Q(s,a) - V(s))) · log π(a | s) ]
```

**Worked expectile + AWR micro-example:** Suppose `D` logs four actions at state `s` with values `Q = [1.0, 2.0, 3.0, 9.0]`. Standard MSE (`τ = 0.5`) settles at the mean `3.75`. Setting `τ = 0.8` penalizes under-predicting the `9.0` action `4×` harder than over-predicting the weak ones (`0.8 / 0.2 = 4`), pulling `V(s)` up to `~6.8`—approximating an **in-dataset soft `max`** without ever evaluating a single OOD action!

```text
  Logged Q(s, a):       [ 1.0,   2.0,   3.0,   9.0 ]
  Expectile V(s)≈6.8 -> Advantage A = Q - V:
                        [-5.8,  -4.8,  -3.8,  +2.2 ]
  AWR weights exp(1·A): [0.003, 0.008, 0.022, 9.025]
                                                ^
                        BC gradient locks onto best logged action!
```

Because `Q` backs up through `V(s')`, IQL still performs **trajectory stitching**—combining the best prefix of episode A with the best suffix of episode B—while staying 100% inside dataset support.

**3. Decision Transformer / Return-Conditioned SL (`RCSL`) & Filtered BC (`RFT`).**
Alternatively, discard Bellman backups completely and reframe offline RL as causal sequence modeling—identical to autoregressive LLM training. Annotate every logged step with its remaining **return-to-go** `R_hat_t = Σ_{k≥t} r_k`:

```text
  Token stream:  [ R_hat_1, s_1, a_1,  R_hat_2, s_2, a_2, ... ]
  Training:      Cross-entropy / MSE predicting logged a_t
  Inference:     Prompt with R_hat_1 = +1 ("act like a winner")
```

No `max` and no TD bootstrap means zero OOD value blow-up. This exact family underpins lightweight LLM post-training: **Rejection Sampling Fine-Tuning (`RFT` / STaR)** filters logged rollouts to `r = +1` (the binary limit of `RCSL` / AWR), while **Offline DPO / KTO** (Ch. 19) bake the KL support leash directly into supervised preference losses.

**The Track 09 Capstone Map — One Leash, Three Costumes:**

| LLM / RL Method | Frozen Proxy | Conservatism Leash | Track Link |
| :--- | :--- | :--- | :--- |
| **Offline RL (CQL/BRAC)** | `Q_θ` fit on static `D` | `-λ · KL(π ‖ π_β)` / CQL | Ch. 42 |
| **RLHF-PPO** | Learned RM `r_φ(x, y)` | `-β · KL(π ‖ π_ref)` | Ch. 18, 41 |
| **Offline DPO / KTO** | Implicit `β·log(π/π_ref)` | `π_ref` baked into loss | Ch. 19 |
| **GRPO / RLVR** | Exact verifier (`0/1`) | Loose / `β ≈ 0` (no proxy!) | Ch. 21, 40 |

Notice why `DeepSeek-R1-Zero` could drop the KL penalty (`β = 0`) in RLVR while RLHF cannot: an exact compiler or math verifier does not hallucinate off-distribution, whereas a learned Q-network or Reward Model always lies outside its training support.

### 3.3 Reward Learning Beyond Hand-Crafted Scalars

When production logs lack a clean scalar `r_t`, three mechanisms reconstruct the objective from demonstrations, comparisons, or failed attempts:

- **Inverse RL (IRL) & GAIL (Inferring Intent From Experts):** Behavioral Cloning (Ch. 40) memorizes surface actions and collapses under slight covariate shift. **IRL** recovers the hidden reward `r(s, a)` explaining expert trajectories so the policy generalizes to unseen states.
- **MaxEnt IRL & GAIL Mechanics:** Because `r ≡ 0` makes every policy trivially optimal, **MaxEnt IRL** breaks ties by modeling humans as noisily optimal: `P(τ) ∝ exp(Σ_t r(s_t, a_t))`—the Boltzmann ancestor of Bradley-Terry and DPO. **GAIL** skips explicit reward weights by training a GAN-style discriminator `D_ω(s, a)` to tell expert logs from policy rollouts, feeding `-log(1 - D_ω(s, a))` back as a dense reward aligning state-action occupancy.
- **Preference-Based RL (PbRL → RLHF):** Demonstrating expert robot control is hard, whereas judging two trajectory clips `(τ_A, τ_B)` is cheap and reliable. **PbRL** trains a reward network `r_φ` via the **Bradley-Terry** pairwise cross-entropy loss:

```text
  Return:      R_φ(τ) = Σ_t r_φ(s_t, a_t)
  Win Prob:    P(τ_w ≻ τ_l) = σ( R_φ(τ_w) - R_φ(τ_l) )
  PbRL Loss:   L(φ) = -E[ log σ( R_φ(τ_w) - R_φ(τ_l) ) ]
```

Swap trajectories `(τ_w, τ_l)` for prompt-response pairs `(y_w, y_l)` and you obtain—symbol for symbol—the **RLHF Reward Model** of Chapter 18. Combined with PPO (Ch. 41) and offline KL pessimism (Section 3.2), the entire RLHF pipeline is classical RL reassembled for text.

- **Hindsight Experience Replay (HER) & Goal-Conditioned RL:** In sparse-reward control (sliding a robot puck to target `g`), early policies fail 99.9% of episodes and receive `r = 0` everywhere. **Goal-Conditioned RL** feeds the target into `π(a | s, g)`, and **HER** recycles every failed rollout into a dense success by relabeling the reached state `s_T` as the virtual goal:

```text
  Original failed trace:  goal g = [10, 0] -> reached s_T = [4, 2]
                          logged reward: r = 0  (zero gradient!)
  HER relabeled trace:    goal g' = [4, 2] -> reached s_T = [4, 2]
                          virtual reward: r = +1 (dense signal!)
```

Instruction-following LLMs follow this exact blueprint: the user prompt acts as the goal condition `g` steering a single general-purpose policy.

| Reward Method | Supervision Input | Core Mechanism | Best Fit |
| :--- | :--- | :--- | :--- |
| **IRL / GAIL** | Expert trajectories | MaxEnt / adversarial `D_ω` | Robotics, driving |
| **PbRL / RLHF** | Pairwise `(τ_w, τ_l)` | Bradley-Terry loss on `R_φ` | Chat, open-ended tasks |
| **HER** | Failed rollouts + `s_T` | Virtual goal relabeling `g'=s_T` | Sparse goal reaching |

### 3.4 Exploration vs. Exploitation: From Bandits to LLM Entropy Collapse

When you *do* have live interaction, greedy exploitation traps the agent in the first mediocre local optimum it finds. Structured exploration deploys **principled optimism** across three regimes:

**1. Contextual Bandits — UCB & Thompson Sampling.**
Strip RL to 1-step routing decisions (observe context `x`, pick arm `a`, observe reward `r` only for the chosen arm—never seeing counterfactuals for unchosen arms):

- **UCB (Upper Confidence Bound):** Pick `argmax_a [ μ_hat(a) + c · sqrt(ln t / N(a)) ]`. The optimism bonus shrinks as visit count `N(a)` grows. Apply UCB recursively inside a search tree and you get **MCTS UCT** (Ch. 20).
- **Thompson Sampling:** Maintain a Bayesian posterior over each arm's reward parameters, **sample one plausible parameter vector** per request, and act greedily on that draw. It needs zero `c` tuning and handles asynchronous, delayed microservice feedback cleanly.

**Worked UCB micro-example (`t = 102`, `c = 0.5`):** Suppose an LLM gateway compares a proven Model A (`N = 100`, win rate `μ = 0.70`) against a newly deployed Model B (`N = 2`, `μ = 0.55`). Greedy routing starves Model B forever; UCB computes confidence bonuses (`ln 102 ≈ 4.62`):

```text
  Model A: 0.70 + 0.5 · sqrt(4.62/100) = 0.70 + 0.11 = 0.81
  Model B: 0.55 + 0.5 · sqrt(4.62/  2) = 0.55 + 0.76 = 1.31 <- Pick!
```

Once Model B collects enough real requests to shrink its uncertainty band, traffic automatically converges onto whichever model genuinely wins.

**2. Intrinsic Motivation & Curiosity (RND — Random Network Distillation).**
In high-dimensional visual or sparse-reward tasks, you cannot count state visits `N(s)`. **RND** freezes a randomly initialized target network `f_rand(s)` and trains a predictor `f_hat(s)` to match its outputs on states the agent has actually visited:

```text
  Intrinsic Bonus:  r_int(s') = || f_hat(s') - f_rand(s') ||^2
  Total Reward:     r_total   = r_extrinsic + β_int · r_int(s')
```

On familiar states, `f_hat` has seen abundant gradient steps so `r_int ≈ 0`. On genuinely novel states, prediction error spikes—pulling sparse-reward agents out of `0.0` plateaus.

**3. LLM RLVR & Entropy Collapse (2025–2026).**
In a `200,000`-token vocabulary over `4,000`-token Chains-of-Thought, RLVR (Ch. 21) suffers a subtle exploration crisis: **entropy collapse**. Standard PPO/GRPO aggressively spikes probabilities onto whichever reasoning template scores `+1` first, collapsing token entropy toward zero. `pass@1` rises rapidly—while **`pass@64` and `pass@128` fall below the raw base model** because the policy stops exploring alternative proof paths! Four levers keep exploration alive:

- **Clip-Higher (DAPO):** Decouple PPO's symmetric clip `[0.8, 1.2]` into asymmetric `[0.8, 1.28]` (`ε_low = 0.2`, `ε_high = 0.28`). For a rare exploratory token (`p = 0.01`), `1.2` caps its step gain at `+0.002`, starving novel forks while dominant `p = 0.8` tokens soak up updates. Raising `ε_high` gives low-probability winning tokens room to climb without sacrificing downward stability.
- **Entropy Regularization:** Add a mild `β_ent · H(π)` bonus or adaptive entropy-floor penalty so logits never freeze into near-deterministic spikes.
- **Pass@k Training:** Instead of scoring every single rollout (`pass@1`), optimize the probability that **at least one of `k` sampled trajectories** succeeds—reshaped into an analytical group advantage that rewards diverse, high-upside search paths.
- **Self-Play Curriculum Generation:** Co-evolve a **Proposer/Challenger** and **Solver** so training tasks continuously sit near the `~50%` pass-rate frontier where RL gradients carry peak signal.

---

## 4. What Ships in Production (2025–2026)

### 4.1 Offline-to-Online RL & VLA Post-Training (`Cal-QL`, `RLPD`)

Pure offline RL plateaus at the skill ceiling of static teleoperation logs, while pure online RL breaks physical hardware. Production robotics in 2025–2026 therefore centers on **Offline-to-Online RL**: pre-train on massive static robot datasets (or generalist Vision-Language-Action backbones like **`π_0`** and **`OpenVLA`**), then adapt online in dozens-to-hundreds of physical trials.

Two algorithmic recipes make that handoff stable:
- **Cal-QL (Calibrated Q-Learning):** Prevents CQL's conservative Q-values from dropping below the behavior policy's Monte Carlo return, eliminating the catastrophic "unlearning dip" when online interaction starts.
- **RLPD (RL with Prior Data):** Mixes `50/50` offline expert demonstrations with live online replay using LayerNorm critics, twin-Q ensembles, and high update-to-data (UTD) ratios.
- **VLA Adaptation (2025–2026):** Residual offline-to-online adapters (**BORA**) and self-supervised action-ranking critics (**RankQ**) layer these recipes directly atop frozen VLM trunks for complex manipulation.

### 4.2 Contextual Bandits in Production LLM Routing

First-generation open routers like LMSYS **RouteLLM** trained static offline classifiers on Chatbot Arena preferences to split prompts between small and frontier models. Because enterprise query distributions drift weekly and new frontier models ship monthly, 2025–2026 AI gateways increasingly run **online contextual bandits**:

- **Preference-Prior LinUCB (`PILOT`) & Multi-Objective Routing (`BaRP`):** Warm-start from offline preference priors, embed incoming prompts in milliseconds, and enforce online knapsack cost budgets—while letting operators dial quality-vs-cost trade-offs at inference time without retraining.
- **Contextual Dueling Bandits (Thompson Sampling):** Learn directly from pairwise preference signals and implicit OpenTelemetry GenAI telemetry (token cost, latency, retries, user thumbs, and automated test passes) rather than brittle scalar proxies.

```text
  PRODUCTION BANDIT LLM GATEWAY (Partial-Feedback Loop)
  Prompt x -> Embed -> LinUCB / Thompson + Budget Cap -> Model Arm
       ^                                                    |
       |                                                    v
  Async Weight Update <-- OTel Span (Cost, Retry, Pass) <---+
```

### 4.3 The LLM RL Exploration Frontier (`pass@k` & Self-Play)

A landmark 2025 study by **Yue et al.** (*Does Reinforcement Learning Really Incentivize Reasoning Capacity in LLMs Beyond the Base Model?*) tested six RLVR algorithms across math, code, and visual reasoning and exposed a sharp paradox: RLVR dramatically improves `pass@1` sampling efficiency, yet at large `k` the **untrained base model frequently achieves higher `pass@k`**. Standard RLVR sharpens latent base paths while narrowing exploration coverage—whereas distillation from a stronger teacher genuinely expands boundaries.

Frontier reasoning pipelines in 2025–2026 counter this limit along two axes:
- **Exploration-Preserving Objectives:** Pairing **DAPO Clip-Higher** with **Pass@k Training** (2025, Renmin & ByteDance Seed), which derives an analytical group advantage directly for `pass@k` so exploration and single-shot exploitation reinforce each other.
- **Zero-Data Proposer-Solver Self-Play:** **Absolute Zero Reasoner (AZR, NeurIPS 2025)** trains a single LLM as both task proposer and solver grounded in a live **Python code executor** across deduction, abduction, and induction. **R-Zero (2025)** co-evolves separate **Challenger** and **Solver** policies via GRPO, rewarding the Challenger for tasks right at the Solver's `~50%` capability edge and synthesizing labels via majority voting.

---

## 5. Trade-Offs & Production Gotchas

| Paradigm | Needs Env? | Can Beat Logs? | Core Failure Mode |
| :--- | :---: | :---: | :--- |
| **BC / SFT** | No | No (capped at `π_β`) | Compounding OOD drift |
| **CQL / Cal-QL** | No (+online) | Yes (stitching) | Over-conservatism stalls tuning |
| **IQL (+ AWR)** | No (+online) | Yes (in-support) | Capped near best logged actions |
| **RCSL / RFT** | No | Weak stitching | Confuses luck with control |
| **Online PPO/SAC** | Yes | Yes (unbounded) | Costly rollouts; entropy collapse |

### Production Gotchas That Silently Break Runs

- **Over-Conservative CQL Collapsing to Boring BC:** Crank CQL's `α` too high to silence Q explosion and every non-logged action gets buried under `-100`. The policy degenerates into timid Behavioral Cloning—and if you later unlock online fine-tuning, depressed Q-values cause a sharp unlearning crash before recovery. **Fix:** default to **IQL** on purely static logs (minimal tuning, zero OOD queries) or **Cal-QL** whenever offline pre-training feeds an online fine-tuning stage.
- **Offline Policy Evaluation (OPE) Lying About Live Impact:** Without live A/B tests, teams trust **Off-Policy Evaluation** estimators like Importance Sampling (`IS`), Doubly Robust (`DR`), or Fitted Q-Evaluation (`FQE`). Across realistic horizons (`T > 20`) or moderate policy shift, importance weights explode in variance and FQE inherits the exact same OOD value hallucination—signing off on policies that fail on day one live! **Fix:** treat OPE strictly as a coarse bug filter, enforce effective-sample-size (`ESS`) floors, and gate launches behind **shadow-mode logging** and tiny-traffic canaries.
- **Decision Transformer / `RCSL` Mistaking Luck for Controllable Skill:** In stochastic environments (trading, flaky APIs, noisy user sessions), the highest-return logged episodes are often lucky outliers rather than optimal choices. Conditioning `RCSL` on `R_hat = +100` teaches it to replicate reckless gambles that happened to win once—and unlike IQL/CQL it struggles to stitch good halves of two mediocre logs. **Fix:** prefer value-based IQL/Cal-QL in stochastic MDPs; reserve `RCSL` / `RFT` for near-deterministic domains (math proofs, deterministic code sandboxes).
- **Entropy Collapse Killing `pass@k` Diversity in LLM RLVR:** Watching only `pass@1` hides silent mode collapse: the model memorizes one rigid Chain-of-Thought template while its `pass@32` or `pass@64` ceiling sinks below the starting SFT checkpoint. **Fix:** log per-token policy entropy alongside `pass@1`, `pass@16`, and `pass@64` on held-out evals; ship **DAPO Clip-Higher**, relax KL penalties when verifiers are exact, or train directly with **Pass@k** group advantages.
- **Reward-Shaping Loopholes & Curiosity "Noisy TV" Traps:** Adding dense proxy rewards to solve sparse exploration invites classic Goodhart exploits (like OpenAI's *CoastRunners* boat looping infinitely over respawning bonus targets instead of finishing the race). Curiosity engines like **RND** hit a parallel trap—the **"noisy TV" problem**: if an agent discovers irreducible randomness (static noise or a random API timestamp), prediction error stays permanently high and the agent stares at it forever! **Fix:** keep shaping rewards potential-based (Ch. 40), normalize intrinsic rewards carefully, and audit traces for specification gaming—the exact frontier we enter next in **Track 10 (Interpretability & Safety)**.

---

## 6. 60-Second Cheat Sheet

- **Why Offline RL Explodes:** Vanilla Bellman `max_{a'} Q(s', a')` hunts positive neural-net noise on unseen OOD actions; with no live environment to refute phantom `+10,000` values, bootstrapping spreads hallucinations globally.
- **The Three Offline Cures:** **CQL** pushes OOD Q-values down and logged Q-values up (guaranteed lower bound; **Cal-QL** calibrates the offline-to-online handoff); **IQL** avoids OOD queries completely via expectile `V(s)` (`τ ≈ 0.7–0.9`) + AWR policy extraction; **Decision Transformer / `RFT`** casts offline RL as return-conditioned sequence modeling.
- **One Leash, Three Costumes:** Offline RL's `-λ · KL(π ‖ π_β)` = RLHF's `-β · KL(π ‖ π_ref)` (Ch. 18) = DPO's structural `π_ref` (Ch. 19). Never let an optimizer outrun the data support of a frozen proxy.
- **Where Rewards Come From:** **MaxEnt IRL / GAIL** infer objectives from expert traces; **Preference-Based RL (Bradley-Terry)** learns rewards from pairwise comparisons (literally RLHF's RM); **HER** turns sparse-reward failures into dense signal by relabeling reached states as goals.
- **Structured Exploration:** Online systems rely on **UCB / Thompson Sampling** (contextual-bandit LLM routers like PILOT/BaRP, MCTS UCT) and **RND** curiosity on novel states.
- **LLM Exploration in 2025–2026:** Vanilla RLVR sharpens `pass@1` while often shrinking `pass@k` via **entropy collapse**; modern reasoning pipelines sustain exploration with **DAPO Clip-Higher**, **Pass@k Training**, and **Self-Play** (**Absolute Zero / R-Zero**).
- **Track 09 → Track 10 Bridge:** You now command the full Deep RL stack behind alignment and reasoning—next, Track 10 opens the weights to inspect *what circuits RL actually carved* (Ch. 43) and *how to defend against reward hacking and alignment failure modes* (Ch. 44).

---

**Previous:** [41. Actor-Critic, PPO & Q-Learning](41-actor-critic-ppo-and-q-learning.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [43. Mechanistic Interpretability, SAEs & Attribution Graphs](../10-interpretability-and-safety/43-mechanistic-interpretability-circuits-and-saes.md)
