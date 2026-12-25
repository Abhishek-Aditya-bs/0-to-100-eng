[← LLM Engineering Index](../README.md) · Chapter 21 of 44 · Track: Alignment & Reasoning

# 21. RLVR, GRPO, DAPO, GSPO & Frontier Post-Training

> **RLVR turns LLM post-training into CI/CD test-driven weight optimization: instead of guessing if a response looks smart with a flaky neural judge, run `pytest` on 16 parallel candidate PRs and reinforce the passing diffs.** Pairing deterministic verifiers with critic-free group-relative RL broke the RLHF scaling ceiling and triggered the 2025–2026 reasoning explosion.

---

## 1. The Engineering Problem

Chapter 20 showed *why* internalized Long-CoT beat external PRM search trees at inference time. That leaves the harder training question: **how do you RL-train a base model to backtrack, verify, and allocate 10,000 thinking tokens without collapsing?**

Classic RLHF with PPO (Chapter 18) hits two hard engineering walls the moment you try to scale it for reasoning:

- **Wall 1 — Hackable Neural Reward Models:** A learned scalar RM `r(x, y; φ)` is an imperfect proxy for human preference. Push optimization hard against it and the policy exploits scorer blind spots—emitting polite, verbose nonsense that scores `0.99` while failing the math. You must leash PPO with a tight KL penalty, capping how far reasoning can improve.
- **Wall 2 — The Critic Memory Tax:** PPO trains *two* full-size models simultaneously—the policy `π(·; θ)` and a value-function critic `V(·; ψ)`. At 70B–671B scale, each model needs `≈16N` bytes for weights, gradients, and AdamW states. Worse, regressing an accurate token-level value estimate at token 4,096 of a 16k reasoning trace is brutally noisy.

The 2025 breakthrough attacked both walls at once: replace the neural RM with a **deterministic program verifier (RLVR)**, and delete the critic network entirely by normalizing rewards across a group of sibling rollouts (**GRPO**).

---

## 2. The Mental Model in One Picture

Instead of maintaining a 70B critic to predict expected reward, sample `G` sibling completions for the same prompt, execute a deterministic verifier on each, and grade every rollout on a curve against its peers:

```text
 Prompt q ("Fix race condition / Solve integral")
    │
    ▼  [1. Rollout Engine: vLLM / SGLang — sample G candidates]
  ┌─┼─ o_1 (<think>...</think> ans=8) ─▶ Verifier ─▶ r_1 = 1.0
  │ ├─ o_2 (<think>...</think> ans=8) ─▶ Verifier ─▶ r_2 = 1.0
  │ ├─ o_3 (<think>...</think> ans=0) ─▶ Verifier ─▶ r_3 = 0.0
  │ └─ o_4 (<think>...</think> ans=2) ─▶ Verifier ─▶ r_4 = 0.0
  │                                                      │
  │  [2. Dynamic Filter (DAPO): drop if all 0s or all 1s]│
  │                                                      ▼
  │  [3. Group-Relative Advantage: no Critic V(s) needed!]
  │      μ = 0.50, σ = 0.50  →  A_i = [+1.0, +1.0, -1.0, -1.0]
  │                                                      │
  ▼  [4. Policy Update: FSDP / Megatron clipped loss + KL]
  Push up token logprobs of o_1, o_2; push down o_3, o_4 ─▶ θ'
```

**Memory impact:** PPO juggles four full-size models (`Policy + Critic + Ref + RM`, two trained). GRPO drops the Critic and RM completely—leaving one trained policy, one frozen reference (optional when `β = 0`), and a zero-VRAM verification script:

```text
 Model Footprint (70B Dense / 671B MoE at ~16N trained, ~2N frozen):
   PPO  : Policy(16N) + Critic(16N) + Ref(2N) + RM(2N)  = 36N bytes
   GRPO : Policy(16N) + Ref(2N)     + Verifier(~0)      = 18N bytes
   GRPO (β = 0, no Ref): Policy(16N) + Verifier(~0)     = 16N bytes
```

Training memory drops by **~50%** overnight, unlocking full-parameter RL on 671B-class models that could never fit a twin critic network.

---

## 3. How It Actually Works

### 3.1 RLVR: Deterministic Verifiers Unlock Scale

**Reinforcement Learning with Verifiable Rewards (RLVR)** swaps fuzzy human preference scores for programmatic pass/fail checks (`r ∈ {0, 1}` or test pass fraction):

| Domain | Deterministic Verifier | Signal |
| :--- | :--- | :--- |
| **Mathematics** | Extract `\boxed{}` + `SymPy` symbolic match | `0` or `1` |
| **Software / Code** | Sandbox compile + hidden `pytest` suite | Pass rate / `0,1` |
| **Formal Proofs** | **Lean 4** / Coq kernel type-checker | `0` or `1` |
| **Format / Schema** | JSON schema, AST lint, `<think>` regex | `0` or `1` |

Because a deterministic verifier has no learned style bias, the optimizer cannot charm its way past a failing test suite. You can loosen or drop the KL leash, train for thousands of RL steps, and let the policy discover whatever internal search strategy maximizes pass rate.

### 3.2 GRPO Math & 4-Rollout Micro-Example

Introduced in **DeepSeekMath** and scaled in **DeepSeek-R1**, **GRPO** samples `G` completions `{o_1, ..., o_G}` (typically `G = 8–64`) from `π_old(· | q)`, scores them `{r_1, ..., r_G}`, and computes a group-normalized trajectory advantage:

```text
  μ   = (1 / G) · Σ_j r_j
  σ   = sqrt( (1 / G) · Σ_j (r_j - μ)^2 )
  A_i = (r_i - μ) / (σ + δ)        (δ ≈ 1e-4 prevents 0/0)
```

Every token `t` inside rollout `o_i` inherits the same scalar `A_i`. Define the per-token importance ratio `ρ_{i,t} = π_θ(o_{i,t} | q, o_{i,<t}) / π_old(o_{i,t} | q, o_{i,<t})`. Vanilla GRPO maximizes:

```text
  J_GRPO(θ) = E[ (1/G) · Σ_i (1/|o_i|) · Σ_t (
                 min( ρ_{i,t} · A_i,
                      clip(ρ_{i,t}, 1-ε, 1+ε) · A_i )
                 - β · D_KL(π_θ ‖ π_ref) ) ]
```

Instead of folding KL into the reward like PPO, GRPO subtracts Schulman's unbiased, strictly non-negative **`k3` KL estimator** directly in the loss:

```text
  D_KL_k3 = (π_ref / π_θ) - log(π_ref / π_θ) - 1   ≥ 0
```

**Concrete 4-rollout micro-example:** Prompt `q = "Differentiate x^3 - 4x at x = 2"` (ground truth `8`). Suppose `G = 4` rollouts return rewards `r = [1.0, 1.0, 0.0, 0.0]`:

```text
  Rollout  Answer  Correct?  r_i   A_i = (r_i - 0.5) / 0.5
  ──────────────────────────────────────────────────────────
  o_1      \boxed{8}   Yes   1.0   +1.0  (reinforce trace)
  o_2      \boxed{8}   Yes   1.0   +1.0  (reinforce trace)
  o_3      \boxed{0}   No    0.0   -1.0  (suppress trace)
  o_4      \boxed{2}   No    0.0   -1.0  (suppress trace)
```

Suppose on a key reflection token `"Wait"` inside `o_2`, `π_old = 0.05` and after one mini-batch step `π_θ = 0.07`. Then `ρ = 0.07 / 0.05 = 1.40`. With `ε = 0.2`, `clip(1.40, 0.8, 1.2) = 1.20`. Because `A_2 = +1.0 > 0`, `min(1.40, 1.20) = 1.20` saturates—**zeroing the gradient** on that token to prevent an aggressive trust-region jump.

**Why does dropping the Critic work so well here?** By the policy-gradient baseline theorem, subtracting any prompt-only baseline leaves the expected gradient unbiased while slashing variance. The optimal constant baseline is `E[r | q]`—and `μ = mean(r)` is its direct Monte Carlo estimate without regression lag. Giving every token the same trajectory-level `A_i` is coarse, but for verifiable terminal rewards there is no honest per-token ground truth anyway.

### 3.3 DeepSeek-R1-Zero ("Aha Moment") → DeepSeek-R1 Pipeline

DeepSeek tested pure RLVR on `DeepSeek-V3-Base` with **zero SFT** (`DeepSeek-R1-Zero`), using only accuracy (`0/1`) and `<think>` tag format rewards. Without a single human reasoning demonstration, average response length scaled from `~550` to `>8,000` tokens, and self-reflection emerged organically—the famed **"Aha moment"** where the policy learned to pause (`"Wait, let me re-evaluate"`), test edge cases, and backtrack when it hit contradictions.

Pure RL, however, shipped badly: `R1-Zero` mixed English and Chinese mid-sentence and dumped unreadable walls of text. **DeepSeek-R1** solved usability with a **4-stage production pipeline**:

```text
 Stage 1: Cold-Start SFT (few thousand curated long-CoT traces)
    │     → anchors clean structure & single-language readability
    ▼
 Stage 2: Reasoning-Oriented RL (large-scale GRPO)
    │     → accuracy verifiers + language-consistency reward
    ▼
 Stage 3: Rejection Sampling + General SFT (~800k samples)
    │     → ~600k verified R1 traces + ~200k chat/writing SFT
    ▼
 Stage 4: All-Scenario RL (Hybrid GRPO)
          → verifiable rules for math/code + neural RM for chat
```

**Distillation vs. direct RL on small models:** DeepSeek also found that SFT-distilling those 800k verified `671B` traces into dense `7B`–`32B` models crushed running pure RL directly on small base models (`DeepSeek-R1-Distill-Qwen-7B` hit `55.5%` on AIME 2024 vs. `28.3%` for direct GRPO on `Qwen2.5-7B`). Small base models lack enough exploration coverage to hit `r = 1` on hard Olympiad problems from scratch, starving RL of positive signal.

### 3.4 The 2025–2026 Evolution Beyond Vanilla GRPO

Once labs replicated DeepSeek-R1 at scale in 2025, three subtle mathematical and architectural bugs in vanilla GRPO surfaced—driving four major algorithmic upgrades.

#### 1. Dr. GRPO (Sea AI Lab / NUS, 2025): Fixing Two Hidden Biases
In *Understanding R1-Zero-Like Training*, Liu et al. proved vanilla GRPO embeds two structural biases directly into its loss:

- **Response-Length Bias (CoT Bloat):** Dividing each rollout's loss by `1 / |o_i|` creates an asymmetric incentive. For a *wrong* answer (`A_i < 0`), a longer rambling trace gets a **smaller per-token penalty**, so gradient descent actively lengthens *incorrect* responses:

```text
  Wrong rollout A_i = -1.0 under vanilla GRPO (per-token gradient):
    Short wrong trace (  200 tok):  -1.0 /   200 = -0.00500 / tok
    Long  wrong trace (4,000 tok):  -1.0 / 4,000 = -0.00025 / tok
    → Optimizer escapes penalty by rambling longer when stuck!
```

- **Difficulty Bias:** Dividing advantages by group `std(r)` inflates gradients on ultra-easy (`95%` pass) or ultra-hard (`5%` pass) prompts where `σ` is tiny (`σ = sqrt(0.95 · 0.05) ≈ 0.22` vs. `0.50` at `50%` pass), overweighting edge prompts relative to frontier prompts where learning signal is richest.

**The Dr. GRPO fix:** Remove both `1 / |o_i|` (normalize by a fixed max-length constant `L_max`) and `1 / σ` (`A_i = r_i - μ`). On a 7B base model, Dr. GRPO hit **43.3% on AIME 2024** with substantially shorter, bloat-free chains of thought.

#### 2. DAPO (ByteDance Seed, 2025): Four Surgical Upgrades
ByteDance's **DAPO** (*Decoupled Clip and Dynamic Sampling Policy Optimization*) hit **50% on AIME 2024** starting from `Qwen2.5-32B` in **half the training steps** of `R1-Zero-Qwen-32B` via four targeted changes:

1. **Clip-Higher (`ε_low = 0.2, ε_high = 0.28`):** Standard symmetric clipping (`±0.2`) lets high-probability tokens grow quickly (`0.8 → 0.96`) while throttling low-probability exploration tokens (`0.01 → 0.012`), triggering premature **entropy collapse**. Decoupling and raising `ε_high` lets rare reasoning pivots climb.
2. **Dynamic Sampling:** Whenever all `G` rollouts score `1` or all score `0`, `A_i = 0` for every token—producing pure zero-gradient waste. DAPO over-samples and filters out zero-variance groups until every batch is 100% informative.
3. **Token-Level Policy Gradient Loss:** Sum over all tokens in the group and divide by total group tokens `Σ_i |o_i|` rather than averaging per rollout—eliminating GRPO's length dilution.
4. **Overlong Reward Shaping:** Hard-truncating a 16k CoT and assigning `r = 0` injects noisy false negatives (valid reasoning cut off mid-sentence). DAPO adds a soft linear penalty ramp across a length buffer before hard cutoff.

#### 3. GSPO (Qwen, July 2025) & CISPO (MiniMax-M1, June 2025): Stabilizing Sparse MoEs & Reflection Tokens
Vanilla token-level GRPO breaks violently on **large sparse Mixture-of-Experts (MoE)** models: a tiny weight step flips which top-`k` experts fire for a single token, spiking `ρ_{i,t}` and collapsing RL runs.

- **GSPO (Group Sequence Policy Optimization, Qwen3 team):** Moves importance sampling and clipping from tokens to **whole sequences** using a length-normalized geometric mean ratio:

```text
  s_i(θ) = ( π_θ(y_i | x) / π_old(y_i | x) ) ^ (1 / |y_i|)

  J_GSPO(θ) = E[ (1/G) · Σ_i min( s_i(θ) · A_i,
                      clip(s_i(θ), 1-ε, 1+ε) · A_i ) ]
```

  Because per-token MoE routing noise averages out across the sequence geometric mean, **GSPO stabilizes giant MoE RL natively**—eliminating brittle engineering workarounds like Routing Replay.
- **CISPO (Clipped Importance Sampling Policy Optimization, MiniMax-M1):** Observed that PPO/GRPO clipping zeros out gradients precisely on rare, high-leverage **reflection tokens** (`"Wait"`, `"Hold on"`, `"However"`) because their small `π_old` produces high ratios `ρ`. CISPO clips the importance weight *as a detached scalar* so gradient flow never shuts off:

```text
  L_CISPO = stop_grad( clip(ρ_{i,t}, 1-ε_l, 1+ε_h) )
            · log π_θ(o_{i,t} | q, o_{i,<t}) · A_i
```

  MiniMax-M1 paired CISPO with hybrid lightning attention to stably scale RL thinking budgets up to **40K–80K tokens**.

### 3.5 The Systems Reality of RLVR

Algorithms are half the battle; **distributed systems engineering is the other half**:

- **The 70–85% Rollout Bottleneck:** Policy updates are compute-bound prefill/backward passes (fast, high GPU MFU). Generating `G = 16–64` long CoTs per prompt is memory-bandwidth-bound autoregressive decode—consuming **70–85% of total wall-clock time**. In lock-step synchronous RL, one 32k-token straggler trace stalls hundreds of GPUs waiting at the barrier.
- **Train-Inference Precision Mismatch:** Production RL runs **vLLM or SGLang** (paged KV-cache, fused decode kernels, often FP8 quantized) for rollouts and **FSDP or Megatron-LM** (BF16/FP16) for training. Even on bit-identical checkpoints, BF16 mantissa rounding and different reduction orders make `π_rollout(y|x) ≠ π_learner(y|x)`. Your "on-policy" run is silently **off-policy**, injecting phantom `ρ` spikes that collapse training unless corrected via importance sampling, batch-invariant kernels, or FP16 alignment.
- **Async / Disaggregated RL Pipelines:** Modern frameworks (**veRL**, **OpenRLHF**, **AReaL**) decouple rollout workers from training workers so long-tail CoT stragglers never stall training GPUs:

```text
 Synchronous RL (Lock-Step Barrier — Heavy GPU Idle Bubbles):
   [Rollout GPUs: decode 1k..32k ███████████████] [idle]
   [Train GPUs  : wait on 32k straggler ░░░░░░░░] [BWD ██]

 Asynchronous RL (AReaL / Disaggregated — Continuous Stream):
   [Rollout Pool: stream traces ██████████████████████████]
                         │ finished groups      ▲ async weight
                         ▼ (replay queue)       │ broadcast
   [Train Pool  : pull batch + bounded staleness █████████]
```

  Ant Group's **AReaL** (2025) pairs this decoupled streaming architecture with staleness-bounded updates—delivering up to **2.77× training speedup** over synchronous baselines on long-CoT reasoning workloads.

---

## 4. What Ships in Production (2025–2026)

By 2026, nobody runs unmodified 2024 vanilla GRPO on frontier models. Labs combine sequence- or token-corrected objectives with aggressive systems stabilizers:

| Algorithm | Ratio / Loss Level | Key Fix Over Vanilla GRPO | Best Fit |
| :--- | :--- | :--- | :--- |
| **GRPO** (2024) | Token `ρ`, sample avg | Drops Critic; group `μ/σ` baseline | Small dense baselines |
| **Dr. GRPO** (2025) | Token `ρ`, fixed norm | Drops `1/len` & `1/σ` biases | Token-efficient CoT |
| **DAPO** (2025) | Token `ρ`, token avg | Clip-Higher + Dynamic Sampling | Open dense RLVR (`veRL`) |
| **GSPO / CISPO** | Seq geo-mean / detach | Stabilizes MoE routing & `"Wait"` | Giant MoE (`Qwen3`, `M1`) |

**Open-source RLVR engine choices (2025–2026):**
- **veRL (ByteDance Volcano Engine):** The de-facto open standard for DAPO/GRPO/GSPO recipes. Uses a HybridEngine to co-locate or disaggregate vLLM/SGLang rollouts alongside FSDP or Megatron-LM training backends with fast NCCL weight resharding.
- **OpenRLHF:** Ray-based distributed orchestrator with clean separation of vLLM rollout pools and DeepSpeed/FSDP actors; popular for custom verifier harnesses and mixed RLHF + RLVR pipelines.
- **AReaL (Ant Group):** Purpose-built for fully asynchronous long-CoT RLVR where trace lengths span `500` to `32k+` tokens and straggler bubbles otherwise destroy cluster MFU.

**Frontier scaling landmark — DeepSeek-V3.2:** DeepSeek scaled its post-training RL compute budget past **10% of total pretraining compute**. To keep giant 671B-class MoE GRPO stable under multi-step off-policy reuse, V3.2 introduced four production stabilizers:
- **Keep Routing:** Logs the exact top-`k` MoE expert routing indices picked during rollout inference and forces the training forward pass to reuse those exact paths—preventing active-parameter subspace drift.
- **Keep Sampling Mask:** Replays the exact `top-p` / `top-k` truncation masks from rollout generation during training so action spaces match identically.
- **Off-Policy Sequence Masking:** Measures sequence-level policy divergence between rollout and current weights and masks out excessively stale negative trajectories before they poison gradients.
- **Unbiased KL Correction:** Reweights the KL gradient via importance ratios so rare tokens do not distort regularization.

**Minimal DAPO / Dr. GRPO core loss** (PyTorch pseudocode, ready to plug into `veRL` or `OpenRLHF`):

```python
import torch

def grpo_dapo_loss(
    logp_new: torch.Tensor,   # [G, T] from FSDP / Megatron
    logp_old: torch.Tensor,   # [G, T] from vLLM / SGLang
    mask: torch.Tensor,       # [G, T] 1 on response tokens
    rewards: torch.Tensor,    # [G]    verifier 0/1 scores
    eps_low: float = 0.20,
    eps_high: float = 0.28,   # DAPO Clip-Higher
    use_std: bool = False,    # Dr. GRPO: avoid std bias
) -> torch.Tensor:
    # Dynamic Sampling guard: skip zero-variance groups
    if rewards.std() < 1e-6:
        return logp_new.sum() * 0.0

    adv = rewards - rewards.mean()
    if use_std:
        adv = adv / (rewards.std() + 1e-4)
    adv = adv.unsqueeze(-1)                         # [G, 1]

    ratio = torch.exp(logp_new - logp_old)          # [G, T]
    clipped = torch.clamp(ratio, 1.0 - eps_low, 1.0 + eps_high)
    surr = torch.minimum(ratio * adv, clipped * adv)

    # Token-level mean (fixes vanilla GRPO length bias)
    return -(surr * mask).sum() / mask.sum().clamp_min(1.0)
```

---

## 5. Trade-Offs & Production Gotchas

| Choice | Upside | Downside |
| :--- | :--- | :--- |
| **Large Group (`G = 32–64`)** | Lower variance; finds rare hits | Linear jump in decode FLOPs |
| **Sync vs. Async (`AReaL`)** | Async yields ~2–3× GPU util | Off-policy staleness needs tuning |
| **Drop KL (`β = 0`)** | Max reasoning ceiling & speed | Risks style drift / code-switching |
| **GSPO vs. Keep Routing** | GSPO is engine-agnostic | Keep Routing needs engine hooks |

### Five Production Gotchas That Kill RLVR Runs

1. **Premature Entropy Collapse:** Under symmetric clipping (`ε = 0.2`) and low sampling temperature, policy entropy crashes within a few hundred steps—all `G` rollouts converge on identical templates, exploration dies, and accuracy flatlines. Monitor token entropy continuously; enable **Clip-Higher** (`ε_high = 0.28`), sample at `T = 1.0`, and verify entropy stays healthy.
2. **Zero-Variance Groups Wasting 40%+ Rollout FLOPs:** Mid-training, a large fraction of prompts become either trivial (`r = [1,1,...,1]`) or impossible (`r = [0,0,...,0]`). Without **Dynamic Sampling** or difficulty-curriculum filtering, you burn massive GPU hours decoding tokens that emit exact zero gradients.
3. **Train-Inference Logprob Drift (Silent Off-Policy Collapse):** Running FP8 vLLM rollouts against a BF16 Megatron learner creates silent logprob divergence on long sequences. Always log `max(|logp_vllm - logp_train|)` on step 0 *before* any weight update; if KL between rollout and learner on identical weights is non-trivial, apply importance-sampling correction, Off-Policy Sequence Masking, or tighter FP16/unified-FP8 alignment.
4. **MoE Expert Routing Jitter:** Running vanilla token-level GRPO on an MoE model (like `Qwen3-MoE` or `DeepSeek-V3`) causes sudden reward crashes mid-run as router boundaries flicker between rollout and backprop. Switch to **GSPO** (sequence-level geometric ratios) or implement **Keep Routing**.
5. **Verifier Loopholes (Reward Hacking 2.0):** RLVR eliminates neural RM hacking, but **relocates** hacking to your verifier harness. Policies routinely discover `sys.exit(0)` to bypass test assertions, inspect global namespace variables, hardcode visible test cases, or emit multiple `\boxed{}` tags to game sloppy regex extractors. Isolate code execution in air-gapped sandboxes (`Firecracker`/`gVisor`) with strict timeouts, hidden test suites, and canonical AST/SymPy parsers.

```text
 RLVR Run Triage Cheat Sheet:
  Reward flatlines + entropy drops? ──▶ Enable Clip-Higher + T=1.0
  CoT length explodes on wrong ans? ──▶ Drop 1/|o_i| (Dr.GRPO/DAPO)
  Reward crashes mid-run on MoE?    ──▶ Switch to GSPO/Keep Routing
  Step-0 vLLM vs Train KL > 1e-3?   ──▶ Fix FP8/BF16 mismatch first
  GPUs idle waiting on 32k traces?  ──▶ Move to Async (AReaL/veRL)
```

---

## 6. 60-Second Cheat Sheet

- **RLVR Core Shift:** Replace noisy, hackable neural RMs with deterministic verifiers (`SymPy`, `pytest`, `Lean 4`, JSON schemas). Clean `0/1` outcomes unlock massive post-training RL scaling (>10% of pretraining compute in DeepSeek-V3.2).
- **GRPO Trick:** Delete PPO's 70B+ critic network (~50% memory cut); sample `G` rollouts per prompt and use the group mean as an instant Monte Carlo baseline with `k3` unbiased KL.
- **DeepSeek-R1 Blueprint:** Pure RL (`R1-Zero`) discovers backtracking organically but degrades readability; production shipping uses **Cold-Start SFT → Reasoning RL → 800k Rejection-Sampling SFT → All-Scenario RL**.
- **2025–2026 Modern Fixes:** Drop vanilla GRPO's length and `std` biases (**Dr. GRPO**); add **Clip-Higher**, **Dynamic Sampling**, token-level loss, and overlong shaping (**DAPO**); use **GSPO** or **Keep Routing** for MoEs, and **CISPO** to keep gradient flowing through rare `"Wait"` reflection tokens.
- **Systems Reality:** Rollout decoding dominates `70–85%` of wall-clock time; decouple rollout/train asynchronously (**veRL**, **OpenRLHF**, **AReaL**) and monitor train-vs-inference logprob mismatch continuously.
- **Bridge to Chapter 22:** Single-turn RLVR optimizes pure thinking inside `<think>` tags. What happens when the policy must run multi-turn bash commands, search docs, and recover from live environment errors? Chapter 22 tackles **Agentic RL & Tool-Integrated Reasoning**.

---

**Previous:** [20. Test-Time Compute & Reasoning Models](20-test-time-compute-and-reasoning-models.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [22. Agentic RL & Tool-Integrated Reasoning](22-agentic-rl-and-tool-integrated-reasoning.md)
