[← LLM Engineering Index](../README.md) · Chapter 19 of 44 · Track: Alignment & Reasoning

# 19. Offline Preference Optimization (DPO, SimPO, KTO)

> **Direct Preference Optimization compiles Chapter 18's four-model distributed RLHF loop down into a static batch ETL job—10× simpler and cheaper to ship, right up until off-policy distribution shift bites you.**

---

## 1. The Engineering Problem

In Chapter 18, PPO-based RLHF solved alignment by standing up an operational circus: a trainable policy `π_θ`, a frozen reference `π_ref`, a separately trained reward model `r_φ`, and a value critic `V_ψ`. Every training step had to sample full autoregressive rollouts from `π_θ`, score them, estimate advantages, and pray the critic did not diverge.

For most engineering teams, that architecture is an infrastructure tax wildly out of proportion to the job. If your goal is making an SFT model concise, safe, well-calibrated, and faithful to your JSON tool schemas, maintaining a distributed actor-critic cluster is massive overkill.

Yet the raw supervision signal behind PPO is dead simple: a static dataset of human or LLM-judge preference pairs `(x, y_w, y_l)`—prompt `x`, winning completion `y_w`, losing completion `y_l`. Compressing those pairs into a lossy reward model only to decompress them back into weights via noisy policy gradients feels like unnecessary serialization overhead.

Offline preference optimization asks a sharp systems question: **can we skip the reward model and the RL loop entirely, and compile preferences straight into a supervised loss?** In 2023–2024, **DPO**, **SimPO**, **ORPO**, and **KTO** proved the answer is yes—and in 2025–2026, frontier post-training pinned down the exact boundary where offline losses plateau and online RL must take over.

---

## 2. The Mental Model in One Picture

Compare the GPU footprint and execution loop of classic PPO against DPO and its reference-free successors (`SimPO` / `ORPO`):

```text
  PPO-RLHF: 4 MODELS + ONLINE ROLLOUT LOOP (HIGH INFRA TAX)
  ==================================================================
  (x, y_w, y_l) -> train r_phi [RM]  (Stage 1)
  Loop every step (Stage 2):
    x -> sample y ~ pi_theta [Actor] -> score r_phi [RM]
      -> advantage via V_psi [Critic] + KL vs pi_ref [Ref]
      -> clipped PPO step on pi_theta

  DPO: 2 MODELS + STATIC BATCH LOSS (OFFLINE ETL)
  ==================================================================
  (x, y_w, y_l) --> forward pi_theta (trainable) --+
                --> forward pi_ref   (frozen)   ---+-> L_DPO -> step
  (No rollouts. No RM. No critic. Pure batched log-prob arithmetic.)

  SimPO / ORPO: 1 MODEL + STATIC BATCH LOSS (SFT VRAM FOOTPRINT)
  ==================================================================
  (x, y_w, y_l) --> forward pi_theta (trainable) -> L_SimPO / L_ORPO
  (Drops pi_ref entirely; ~50% less model weight VRAM than DPO.)
```

Think of these regimes through a backend engineering lens:

| Alignment Method | Systems Analogy | Models Active |
| :--- | :--- | :--- |
| **PPO-RLHF** | Live canary + autoscaling feedback loop | 4 (actor, ref, RM, critic) |
| **Offline DPO** | Static batch ETL over logged A/B pairs | 2 (policy + frozen ref) |
| **SimPO / ORPO** | Single-pass batch job, no shadow copy | 1 (policy only) |
| **KTO** | Batch job on unpaired thumbs-up/down | 2 (policy + frozen ref) |

---

## 3. How It Actually Works

### 3.1 The DPO Insight: Your LLM Is Secretly a Reward Model

Start from the exact KL-constrained RLHF objective from Chapter 18: maximize expected reward while staying within a KL leash of `π_ref`, controlled by scalar `β > 0`.

```text
  max_{pi}  E[ r(x, y) ] - beta * KL( pi(.|x) || pi_ref(.|x) )
```

Here is the algebraic move that reshaped post-training (Rafailov et al., 2023). For any fixed reward function `r(x, y)`, that objective has a **closed-form optimal policy `π*`**:

```text
  pi*(y|x) = (1 / Z(x)) * pi_ref(y|x) * exp( r(x, y) / beta )

  where Z(x) = sum_y pi_ref(y|x) * exp( r(x, y) / beta )
```

You cannot compute `Z(x)` directly—it sums over every possible token sequence in the vocabulary (`V^T` strings). PPO sidesteps `Z(x)` by climbing gradients iteratively. DPO flips the equation inside out: take logarithms and solve for `r(x, y)` in terms of `π*`:

```text
  r(x, y) = beta * log( pi*(y|x) / pi_ref(y|x) ) + beta * log Z(x)
```

Read that line twice. Any policy `π_θ` implicitly defines a reward function via its log-probability ratio against `π_ref`, shifted by a per-prompt constant `β · log Z(x)`.

Now plug that implicit reward into the **Bradley-Terry** pairwise preference model, `P(y_w ≻ y_l | x) = σ( r(x, y_w) - r(x, y_l) )`. Because `y_w` and `y_l` share the same prompt `x`, both carry the exact same `β · log Z(x)` term—and **subtracting them cancels `Z(x)` cleanly to zero**:

```text
  r_hat(x, y) = beta * ( log pi_theta(y|x) - log pi_ref(y|x) )

  margin u    = r_hat(x, y_w) - r_hat(x, y_l)

  L_DPO(theta) = -E[ log sigma( u ) ]
```

What remains is binary cross-entropy over four sequence log-probabilities (each the sum of per-token log-probs over the completion tokens). Zero reward model, zero value network, zero online rollouts—just two forward passes per batch and standard backprop into `θ`.

### 3.2 Concrete DPO Gradient, Micro-Example & PyTorch Implementation

Taking the gradient of `L_DPO` with respect to `θ` reveals why DPO behaves like a self-paced margin classifier:

```text
  grad L_DPO = -beta * E[ w * ( grad log pi_theta(y_w|x)
                              - grad log pi_theta(y_l|x) ) ]

  where weight  w = sigma( -u ) = sigma( r_hat_l - r_hat_w )
```

The gradient pushes **up** `log π_θ(y_w|x)` and pushes **down** `log π_θ(y_l|x)`, scaled by `w = σ(-u)`. When the model currently misranks a pair (`u < 0`), `w` approaches `1.0` and hits hard; once the model separates them cleanly (`u ≫ 0`), `w → 0` and the example stops pulling weights:

```text
  weight w = sigma(-u)
  1.0 | *
      |   *          model is WRONG (u < 0) -> near-full push
  0.5 |       *      tie (u = 0) -> w = 0.5
      |         *
  0.0 |           * --- * --- *   confident win -> gradient fades
      +---+-----+-----+-----+---> margin u = r_hat_w - r_hat_l
         -3    -1     0    +3
```

Let's trace concrete numbers for one pair with `β = 0.1` where `π_θ` currently misranks the losing completion above the winner:

```text
  Inputs (summed completion log-probs, beta = 0.1):
    log pi_theta(y_w|x) = -12.4   log pi_ref(y_w|x) = -12.0
    log pi_theta(y_l|x) = -11.0   log pi_ref(y_l|x) = -12.0

  1. Implicit rewards:
     r_hat_w = 0.1 * (-12.4 - (-12.0)) = -0.04
     r_hat_l = 0.1 * (-11.0 - (-12.0)) = +0.10

  2. Margin & loss:
     u     = r_hat_w - r_hat_l = -0.04 - 0.10 = -0.14
     L_DPO = -log( sigma(-0.14) ) = -log(0.4651) = 0.766 nats

  3. Adaptive gradient weight:
     w = sigma(-u) = sigma(+0.14) = 0.5349  (strong update!)
```

Compare the extremes: if the model is badly wrong (`u = -2.0`), `w = σ(+2.0) ≈ 0.881` (near-full gradient). If the model is already confident (`u = +3.0`), `w = σ(-3.0) ≈ 0.047` (barely moves). Increasing `β` from `0.1` to `1.0` magnifies any deviation from `π_ref` by `10×`, hitting the flat tail of `σ` much sooner—that is the KL leash in action.

In production code, the core DPO loss (with optional NLL anchor) is barely a dozen lines of PyTorch:

```python
import torch.nn.functional as F

def dpo_loss(pi_w, pi_l, ref_w, ref_l, beta=0.1, nll_alpha=0.0,
             w_len=1.0):
    # Inputs: summed completion log-probs per sequence [batch]
    r_w = beta * (pi_w - ref_w)
    r_l = beta * (pi_l - ref_l)
    margin = r_w - r_l

    loss = -F.logsigmoid(margin).mean()
    if nll_alpha > 0.0:
        # Anchor chosen token likelihood (avg NLL per token)
        loss = loss + nll_alpha * (-pi_w / w_len).mean()
    return loss
```

Notice how clean the systems boundary is: once you compute completion log-probs for `y_w` and `y_l`, DPO is pure elementwise tensor arithmetic.

### 3.3 The Infamous Likelihood Displacement Bug

Look closely at `dpo_loss` above: it only constrains the **difference** `u = r_w - r_l`, never the absolute value of `log π_θ(y_w|x)`. Nothing stops gradient descent from satisfying the objective by pushing **both** probabilities down, as long as `y_l` craters faster than `y_w`:

```text
  Step   log pi(y_w)   log pi(y_l)   Margin u (b=0.1)   L_DPO
  ----   -----------   -----------   ----------------   -----
     0         -12.0         -12.0              +0.00   0.693
   500         -14.5         -24.5              +1.00   0.313

  Loss fell 55% and accuracy looks great -- yet P(y_w) just
  shrank by exp(-2.5) ~= 12x! Freed probability mass leaks
  into unseen, off-distribution completions.
```

Razin et al. (ICLR 2025, *"Unintentional Unalignment"*) proved this **likelihood displacement** is driven by preference pairs whose hidden representations are too similar (quantified via their **CHES** similarity score). In their safety benchmark on `Llama-3-8B-Instruct`, standard DPO caused refusal rates on unsafe prompts to crash from **74.4% down to 33.4%**—literally unaligning the model while training loss dropped smoothly.

This bug silently wrecks **math and coding** accuracy. In a math or code preference pair, the winning and losing trajectories often share 80–95% of the exact same reasoning tokens and diverge only on a late arithmetic sign error or off-by-one index. Pushing down `y_l` drags down the shared correct prefix of `y_w`, eroding pass@1 performance.

**Production fixes for likelihood displacement:**
- **DPO + NLL anchor (`nll_alpha > 0`):** Add a supervised cross-entropy term on `y_w` (`α ≈ 0.1–0.2`, popularized by Llama 3 and TRL's `rpo_alpha`) to explicitly hold `log π_θ(y_w)` high.
- **DPOP penalty (Pal et al.):** Add a hinge term `max(0, log π_ref(y_w) - log π_θ(y_w))` that fires only if the winner's probability drops below `π_ref`.
- **Pair filtering & online refresh:** Drop high-overlap pairs (or mask shared prefixes) and move verifiable math/code tasks to iterative rollouts or online RLVR.

### 3.4 The Preference-Optimization Family

Vanilla DPO exposed four operational weaknesses: reference-model VRAM overhead, sequence-length bias, rigid pairwise data collection, and unbounded margins on unanimous pairs. Four variants targeted each flaw directly:

- **SimPO (Simple Preference Optimization):** Eliminates `π_ref` completely and replaces summed log-probs with **length-normalized average log-prob** plus a target reward margin `γ`:
  ```text
  r_SimPO(x, y) = (beta / |y|) * log pi_theta(y|x)
  L_SimPO = -E[ log sigma( r_SimPO(y_w) - r_SimPO(y_l) - gamma ) ]
  ```
  Because vanilla DPO sums per-token log-probs, it implicitly rewards verbosity whenever chosen completions are longer. Length normalization kills length exploitation, aligns training with inference average-logprob scoring, and cuts model weight VRAM in half. The catch: without `π_ref`, SimPO has no KL anchor and relies much more heavily on small LRs and tight epoch budgets to avoid drifting off the SFT manifold.
- **ORPO (Odds-Ratio Preference Optimization):** Fuses SFT and preference alignment into a **single monolithic stage** with zero `π_ref`. It adds an odds-ratio contrast penalty straight onto standard SFT loss on `y_w`, where `odds(y|x) = π_θ(y|x) / (1 - π_θ(y|x))`:
  ```text
  L_ORPO = L_SFT(y_w) - lambda * log sigma( log(odds_w / odds_l) )
  ```
  Odds ratios preserve strong gradients even when raw probabilities are small, making ORPO a clean single-stage recipe for budget fine-tunes—though frontier labs still separate SFT and preference stages so each stage can be ablated independently.
- **KTO (Kahneman-Tversky Optimization):** Drops the requirement for **paired** `(y_w, y_l)` examples altogether. Borrowing from prospect theory (humans weigh losses more sharply than equal gains), KTO optimizes **unpaired binary feedback** `(x, y, desirable | undesirable)` around a batch-estimated KL reference point `z_0`:
  ```text
  r_hat(x, y) = log pi_theta(y|x) - log pi_ref(y|x)
  z_0         = mean_batch KL( pi_theta || pi_ref )   [stop-grad]

  If y is desirable:    L_KTO = lam_D * (1 - sigma( beta*(r - z_0) ))
  If y is undesirable:  L_KTO = lam_U * (1 - sigma( beta*(z_0 - r) ))
  ```
  If your production chat app logs millions of single-turn thumbs-up / thumbs-down clicks (often 90/10 imbalanced), KTO ingests those logs directly—just set `lam_D` and `lam_U` so `(lam_D · n_D) / (lam_U · n_U)` sits roughly between `1.0` and `1.33`.
- **IPO (Identity Preference Optimization):** Replaces `-log σ(u)` with a squared regression loss targeting a **finite margin**:
  ```text
  L_IPO = E[ ( (r_hat(y_w) - r_hat(y_l)) - 1 / (2 * beta) )^2 ]
  ```
  When annotators unanimously agree on a pair, Bradley-Terry drives the optimal margin to `+∞`, causing vanilla DPO to overfit and yank `π_θ` far from `π_ref`. IPO bounds the margin cleanly, though in practice most teams control overfitting with `1–2` epochs and `β` tuning instead.

### 3.5 Offline vs. Iterative / On-Policy DPO vs. Online RL

Even with length normalization and NLL anchors, **purely offline DPO hits a hard ceiling** on reasoning and coding. Two forces cause that ceiling:

1. **Off-policy distribution shift:** Static pairs `(y_w, y_l)` come from an older checkpoint or a foreign teacher model. After a few hundred steps, `π_θ` stops making the dataset's errors and invents brand-new failure modes that the static dataset never sees or penalizes.
2. **The exploration bottleneck:** Offline DPO can only reweight trajectories that already exist in your JSONL file. It can never let the policy explore a novel chain of thought, run unit tests on the generated code, and reinforce a self-discovered solution.

```text
  OFFLINE DPO       ITERATIVE / ONLINE DPO      ONLINE RLVR (Ch 20)
  =============     ======================      ===================
  Static pairs      Loop R rounds (3..6):       Sample every step:
  from old ckpt       1. Sample y ~ pi_theta      1. Rollout group
  -> 1 DPO pass       2. Rank via RM/judge        2. Run verifier
                      3. DPO; update pi_ref       3. GRPO/DAPO step

  Cheap; blind      Closes shift gap;           Max infra; wins on
  to own errors.    simple supervised loop.     math, code, logic.
```

**Iterative (Online) DPO** closes the distribution shift gap by regenerating candidate pairs from the *current* `π_θ` every round and labeling them with a reward model or LLM judge (RLAIF). You keep DPO's stable supervised update while keeping data on-policy—making it the pragmatic middle ground before standing up full online RLVR.

---

## 4. What Ships in Production (2025–2026)

By 2025–2026, the early "DPO vs. PPO" debate evolved into a clear multi-stage playbook across frontier and open-weights labs:

- **Llama 3 & Llama 4 (Meta):** Llama 3 proved iterative DPO scales to 405B parameters across multiple rounds of SFT, rejection sampling, and DPO. Two surgical engineering fixes from Llama 3 became standard defaults everywhere: adding a **`0.2` NLL loss term** on `y_w` to stop likelihood displacement, and **masking chat formatting tokens** (`<|start_header_id|>`, `<|eot_id|>`) out of the DPO loss so identical headers do not receive conflicting push/pull gradients. By **Llama 4 (2025)**, Meta pivoted to **Lightweight SFT → Intensive Online RL → Lightweight DPO**, discovering that heavy upfront SFT and offline DPO over-constrain the policy and choke off exploration before online RL.
- **Tülu 3 (Allen Institute for AI):** Popularized **length-normalized DPO** (averaging log-probs per token to stop length bloat) inside its fully open **SFT → DPO → RLVR** stack. Ai2's ablations proved that running DPO *before* RLVR beat jumping straight from SFT to RLVR—DPO polishes style, safety, and instruction adherence cheaply before verifiable RL pushes reasoning ceilings.
- **Qwen2.5 & Qwen3:** Similarly decouple preference polish from verifiable reasoning, combining DPO-style preference tuning with online **GRPO** and sequence-level **GSPO** RLVR stages for math, code, and agentic tool use.
- **Enterprise KTO on Production Telemetry:** Application teams tuning internal copilots rarely spend annotation budget generating counterfactual `(y_w, y_l)` pairs. They pipe unpaired thumbs-up / thumbs-down production feedback straight into **KTO** with balanced `λ_D / λ_U` weights.
- **Open-Source Tooling (TRL, Axolotl, LLaMA-Factory):** Modern training frameworks expose the entire family behind one-line config switches, paired with **FlashAttention-2** and **Liger Kernel** fused linear cross-entropy:
  ```yaml
  # Example LLaMA-Factory / Axolotl preference knobs (2026)
  # DPO + NLL anchor (TRL DPOConfig: precompute_ref_log_probs=True)
  stage: dpo
  pref_loss: sigmoid        # sigmoid | ipo | simpo | orpo
  pref_beta: 0.1            # use 2.0-2.5 if pref_loss: simpo
  pref_ftx: 0.2             # auxiliary NLL anchor weight (rpo_alpha)
  simpo_gamma: 1.0          # target margin when using SimPO
  ```
  In Hugging Face **TRL**, `DPOTrainer` handles DPO/IPO with `precompute_ref_log_probs=True` and `rpo_alpha`; **SimPO** runs inside `CPOTrainer` (`loss_type="simpo"`); and `ORPOTrainer` / `KTOTrainer` run single-stage and unpaired jobs out of the box.

**The 2026 Consensus:** Use **DPO / SimPO / KTO** for cheap, rock-solid **style, tone, safety, and chat alignment**; use **Online RLVR (GRPO / DAPO / GSPO)** for **math, code, and verifiable reasoning** (Chapter 20).

---

## 5. Trade-Offs & Production Gotchas

| Method | Data & Ref Needs | Best Fit (2026) | Main Risk |
| :--- | :--- | :--- | :--- |
| **DPO** | Pairs + `π_ref` | Default chat, tone, safety | Displacement, length bias |
| **SimPO** | Pairs, no `π_ref` | Low-VRAM chat, length fix | Policy drift w/o anchor |
| **KTO** | Unpaired + `π_ref` | Thumbs-up/down prod logs | Tuning `λ_D / λ_U` ratio |
| **Online RL** | Prompts + verifier | Math, code, deep reasoning | High rollout & infra cost |

**Five production gotchas that burn teams in real runs:**

1. **Silently wrecking math & code via likelihood displacement:** Watching only `eval/loss` and `rewards/accuracy` will lull you into shipping a broken checkpoint—both look green while `log π_θ(y_w)` free-falls. **Always plot `logps/chosen` and `logps/rejected` separately.** If `logps/chosen` slides downward, enable the NLL anchor (`0.1–0.2`), filter high-overlap pairs, or move reasoning benchmarks to RLVR.
2. **Overfitting stale off-policy pairs:** Running 4–5 epochs on a fixed preference dump memorizes surface phrasing and degrades out-of-distribution generalization. Keep offline runs short (**1–2 epochs**, LR `5e-7` to `1e-6`—about `10×` lower than SFT), or switch to iterative rounds refreshing rollouts from `π_θ`.
3. **`β` misconfiguration collapsing diversity:** Setting `β` too low (`< 0.02` in DPO) snaps the KL leash—margins explode, outputs collapse into repetitive boilerplate, and coding accuracy tanks. Setting `β` too high (`> 0.5` in DPO) freezes weights near `π_ref`. Remember that **SimPO lives on a completely different `β` scale** (`β ≈ 2.0–2.5`, `γ ≈ 0.5–1.5`) because it divides by sequence length `|y|`.
4. **SFT-before-DPO distribution mismatch:** Never run DPO directly on a raw pretrained base model, and watch out when `π_ref` assigns near-zero probability to `y_w` (e.g., aligning a small model on frontier-teacher completions). Run a light SFT warmup on `y_w` first so `π_ref` sits in-distribution, and mask chat template headers from the DPO loss.
5. **Paying 2× VRAM for a frozen reference model:** Keeping a full BF16 `π_ref` resident in GPU HBM during DPO is almost always wasted memory. Either set **`precompute_ref_log_probs=True`** (run one inference pass over the dataset before training, cache scalar log-probs to RAM/disk, and unload `π_ref`), or train with **LoRA** and toggle `disable_adapter()` during the reference forward pass—cutting model weight VRAM roughly in half with identical math.

Keep this diagnostic checklist open on your W&B / TensorBoard dashboard during any preference run:

| Dashboard Metric | Healthy Range | Failure Signal | First-Line Fix |
| :--- | :--- | :--- | :--- |
| **`logps/chosen`** | Flat or rising | Steady decline | Add `0.1–0.2` NLL anchor |
| **`rewards/margins`** | Steady, bounded | Exploding `> 10` | Raise `β` or cut epochs |
| **Eval length** | Matches chosen | Bloat `> 1.5×` | Length-norm DPO / SimPO |
| **Learning rate** | `5e-7`–`1e-6` | Loss spikes | Drop LR `10×` below SFT |

---

## 6. 60-Second Cheat Sheet

- **The DPO heist:** Solve the KL-constrained RLHF objective in closed form (`r(x, y) = β · log(π_θ / π_ref) + β · log Z(x)`), plug into Bradley-Terry, and watch the intractable `Z(x)` cancel. Result: **2 models, 0 RM, 0 critic, 0 RL rollouts**.
- **Gradient intuition:** Pushes `log π_θ(y_w)` up and `log π_θ(y_l)` down, weighted by `σ(-margin)`—hitting hard on misranked pairs and fading to zero once separated.
- **Likelihood displacement:** Because DPO only constrains the *margin*, both `y_w` and `y_l` can drop together, silently wrecking math, coding, and safety refusals. Track `logps/chosen` directly, mask chat formatting tokens, and add a `0.1–0.2` NLL anchor.
- **Choose the right loss:** **Length-normalized DPO + NLL** is the safe default; **SimPO** drops `π_ref` (halving weight VRAM) and fixes length bias; **ORPO** fuses SFT + preference in one stage; **KTO** trains on unpaired binary thumbs-up/down logs; **IPO** caps margins on deterministic pairs.
- **Halve DPO memory for free:** Cache reference log-probs offline (`precompute_ref_log_probs=True`) or toggle LoRA adapters (`disable_adapter()`) instead of holding two full models in HBM.
- **2026 production split:** Use **DPO / SimPO / KTO** for cheap style, tone, and safety polish; use **Iterative DPO** to fight drift; hand math, code, and multi-step reasoning to **Online RLVR (GRPO / DAPO / GSPO)** in Chapter 20.

---

**Previous:** [18. RLHF, Reward Modeling & PPO](18-rlhf-reward-models-and-ppo.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [20. Test-Time Compute & Reasoning Models](20-test-time-compute-and-reasoning-models.md)
