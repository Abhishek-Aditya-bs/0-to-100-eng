[← LLM Engineering Index](../README.md) · Chapter 43 of 44 · Track: Interpretability & Safety

# 43. Mechanistic Interpretability, SAEs & Attribution Graphs

> **Mechanistic interpretability is reverse-engineering a stripped 500 GB binary that nobody wrote.** Sparse Autoencoders act as your disassembler, Activation Patching gives you live breakpoints, and Attribution Graphs give you the runtime call graph—turning opaque weight matrices into auditable computation.

---

## 1. The Engineering Problem

Across the first 42 chapters, you built the entire modern AI stack—from tokenization, RoPE, and MoE backbones through FP4 training, RLVR post-training, disaggregated inference, agents, diffusion world models, and deep RL. Every one of those chapters treated the trained checkpoint as a **black box**: optimize a scalar loss, run behavioral evals, and ship if benchmarks go up.

Now Track 10 opens the hood. Unlike conventional software, an LLM has no source repo, no commit history, and no author. Gradient descent searched a 100B+ parameter space and compiled whatever circuits lowered next-token cross-entropy and RL reward. When a deployed model hallucinates a legal citation, exploits a reward-model quirk during offline RL, or writes a plausible Chain-of-Thought that contradicts its actual internal decision, black-box evals cannot tell you **why**.

Reading raw weights or individual MLP neurons fails immediately for a deeper geometric reason: **models pack far more concepts than they have dimensions.** A frontier model with residual stream width `d = 4,096` must track millions of concepts simultaneously—Python AST rules, the Golden Gate Bridge, SQL injection patterns, French grammatical gender, and medical contraindications. Reverse-engineering what gradient descent compiled requires a dedicated debugging stack built around features, causal interventions, and circuit graphs.

---

## 2. The Mental Model in One Picture

Treat a Transformer forward pass as a stripped binary executing over a shared additive memory bus (`residual stream`), inspected by four complementary tools:

```text
  THE MECHANISTIC INTERPRETABILITY STACK (Decompiler + Debugger)
  ====================================================================

  [1] RESIDUAL STREAM (Dense Superposition, d = 4,096)
      x_final = x_0 + sum(Attn_l) + sum(MLP_l)
      Millions of sparse concepts packed as almost-orthogonal vectors
                                |
          +---------------------+---------------------+
          | (Disassemble)                             | (Breakpoints)
          v                                           v
  [2] SAE / CROSS-LAYER TRANSCODER (CLT)      [3] ACTIVATION PATCHING
      Project d -> M (32k to 1M+ latents)         Clean vs. Corrupted
      Sparse code: ~30-100 active / token         Splice 1 head or MLP
      +--------------------------------+          Does output flip?
      | ..0..[Dallas]..0..[Texas]..0.. |          (Proves CAUSALITY)
      +---------------+----------------+
                      |
        +-------------+--------------+
        | (Call-Graph Profiling)     | (Live Memory Injection)
        v                            v
  [4] ATTRIBUTION GRAPH          [5] FEATURE STEERING
      Input -> [Dallas]              x <- x + alpha * v_feature
            -> [Texas]               Clamp feature at inference time
            -> [State Capital]       No weight updates; instant shift
            -> Logit("Austin")       (e.g., Golden Gate Claude)
```

Read this top-to-bottom like a systems debugging workflow: **superposition** explains why raw memory dumps look like noise, **SAEs and Transcoders** decompile dense activations into named variables, **Attribution Graphs** trace which variables compute into others, and **Patching / Steering** verify causality by mutating live state mid-forward-pass.

---

## 3. How It Actually Works

### 3.1 Why Raw Neurons Fail — Polysemanticity & Superposition

In a Transformer (Chapter 3), every attention head and MLP reads from and additively writes back to the **residual stream** `x ∈ ℝᵈ`. Because writes are purely additive (`x_final = x_0 + ∑ a_ℓ + ∑ m_ℓ`), the residual stream works like a shared memory bus where concepts live as **linear directions** (`v ∈ ℝᵈ`), not dedicated coordinate slots. A downstream head or MLP checks whether a concept is present via a simple dot product (`score = x · v`).

If you inspect individual MLP neurons directly, most are **polysemantic**: a single neuron might fire on cat ears, car hoods, and HTTP status codes at once. Elhage et al. (*Toy Models of Superposition*, 2022) proved this is not sloppy training—it is optimal lossy compression driven by **sparsity**.

Most real-world concepts are inactive 99.9%+ of the time (the token stream rarely mentions the Golden Gate Bridge and SQL injection simultaneously). In `d` dimensions, you can only fit `d` strictly orthogonal vectors. Yet by the **Johnson-Lindenstrauss lemma**, if you tolerate tiny pairwise dot-product overlap `ε`, you can pack exponentially many almost-orthogonal directions:

```text
  Orthogonal capacity        : M = d
  Almost-orthogonal capacity : M ≈ exp(c · ε² · d)
```

**Crisp 2D Micro-Example — Packing 5 Features in 2 Dimensions:** Consider `d = 2` dimensions holding `M = 5` sparse features arranged as a regular pentagon (`72°` apart):

```text
  5 unit features in R^2 (72 deg spacing):
    v0 = ( 1.00,  0.00)   v1 = ( 0.31,  0.95)   v2 = (-0.81,  0.59)
    v3 = (-0.81, -0.59)   v4 = ( 0.31, -0.95)

  Case A (Sparse — ONLY v0 fires): x = 1.0 · v0 = (1.00, 0.00)
    Raw reads (x · v_i)          ReLU with bias b = -0.35:
    x · v0 = +1.00  ---------->  ReLU( 1.00 - 0.35) = 0.65  (SIGNAL!)
    x · v1 = +0.31  ---------->  ReLU( 0.31 - 0.35) = 0.00  (clipped)
    x · v2 = -0.81  ---------->  ReLU(-0.81 - 0.35) = 0.00  (clipped)
    x · v3 = -0.81  ---------->  ReLU(-0.81 - 0.35) = 0.00  (clipped)
    x · v4 = +0.31  ---------->  ReLU( 0.31 - 0.35) = 0.00  (clipped)

  Case B (Collision — v0 AND v1 co-occur): x = v0 + v1 = (1.31, 0.95)
    x · v0 = +1.31  (inflated!)  x · v1 = +1.31  (inflated!)
    x · v2 = -0.50  (clipped)    x · v4 = -0.50  (clipped)
```

A tiny bias plus ReLU erases all interference when features fire sparsely (Case A). Crosstalk only corrupts readouts when adjacent features collide simultaneously (Case B)—rare enough that gradient descent happily trades occasional interference for exponential representational capacity. Neurons are **shared physical registers**; features are **virtual variables** multiplexed across them.

---

### 3.2 Linear Probes, Logit Lens, Patching & Induction Heads

Before unpacking superposition with dictionary learning, engineers rely on four foundational inspection primitives:

- **Linear Probes:** Train a lightweight logistic regression (`p = σ(w · x + b)`) on frozen activations at layer `ℓ` to detect a labeled concept (truthfulness, PII, refusal, deception). Cheap and fast, but strictly **correlational**—proving information sits on the bus does not prove downstream layers actually read it.
- **Logit Lens & Tuned Lens:** Project an intermediate residual stream `x_ℓ` straight through the final LayerNorm and unembedding matrix `W_U` (`logits_ℓ = W_U · LN(x_ℓ)`). You watch the model iteratively refine its next-token prediction layer by layer. Because early layers use a slightly rotated coordinate basis relative to the output layer, **Tuned Lens** inserts a small learned affine translator per layer (`W_U · LN(A_ℓ · x_ℓ + b_ℓ)`) to remove basis-drift artifacts:

```text
  Prompt: "The Eiffel Tower is located in the city of"

  Layer  4 (Logit Lens) : "the"    (0.18), "a"      (0.12)  [syntax]
  Layer 16 (Logit Lens) : "France" (0.41), "Paris"  (0.24)  [entity]
  Layer 24 (Logit Lens) : "Paris"  (0.89), "France" (0.04)  [refined]
```

- **Activation Patching (Causal Mediation Analysis):** This is `git bisect` and live breakpoints for a forward pass. Run a **clean** prompt and a minimally **corrupted** prompt, then overwrite ONE attention head, MLP, or residual slot in the corrupted run with the cached clean activation:

```text
  Clean run   : "The Eiffel Tower is in"  --> "Paris"
  Corrupt run : "The Colosseum is in"     --> "Rome"

  Patched run : Corrupt prompt + Clean activation spliced at (L, pos)

    Corrupt --> [L1] --> [L2] --> [L3] --> ... --> Output logits
                          ^
              Clean cache at ONE (head or MLP, token pos)

  Metric: normalized logit diff recovery  (Paris - Rome)
  If output flips Rome -> Paris: site is CAUSALLY necessary!
```

Sweeping exact activation patching across an 80-layer, 64-head model requires thousands of forward passes. In practice, engineers first run **Attribution Patching (AtP)**—a first-order Taylor approximation (`(act_clean - act_corrupt) · grad_corrupt`) that scores every component in **2 forward passes and 1 backward pass**—then validate only the top candidate heads with exact activation patching.

- **Induction Heads (`[A][B]...[A] → [B]`):** Using patching and path expansion, Olsson et al. (2022) reverse-engineered the canonical 2-layer attention circuit powering In-Context Learning (ICL). Neither attention head works alone; they compose through the residual stream (**K-composition**):

```text
  Tokens   :   [A]      [B]      ...      [A]       [?]
  Position :    i       i+1                j

  1. Previous-Token Head (Layer l):
     At pos i+1, attends to pos i; writes "prev_token = A" into B's
     residual stream slot.

  2. Induction Head (Layer l+1):
     At pos j (current token A), emits Query = "find prev_token == A".
     Matches Key written at pos i+1 -> attends to B -> OV matrix
     copies token [B] directly into next-token logits!
```

During pretraining, induction heads snap into place abruptly inside a narrow step window, producing a visible kink in the loss curve right as in-context learning turns on. It proved Transformers compile composable multi-layer algorithms—not just shallow token statistics.

---

### 3.3 Sparse Autoencoders (SAEs) & Inference-Time Steering

To undo superposition automatically, mechanistic interpretability borrows **sparse dictionary learning**. A **Sparse Autoencoder (SAE)** projects a dense `d`-dim activation `x` *upward* into a massive sparse latent vector `f ∈ ℝᴹ` (`M ≫ d`, typically `32k` to `1M+` latents; Anthropic scaled to `34M` on Claude 3 Sonnet), then reconstructs `x` using only `~20–100` active features per token:

```text
  Encode : f     = Act( W_enc · (x - b_dec) + b_enc )   [R^d -> R^M]
  Decode : x_hat = W_dec · f + b_dec                    [R^M -> R^d]
  Loss   : L     = ||x - x_hat||²  +  sparsity_constraint(f)
```

Training a `1M–34M`-feature SAE is a serious systems problem: harvesting terabytes of shuffled mid-layer activations across billions of tokens, sharding wide `d × M` decoder matrices across GPUs, and reviving "dead latents" (features that never fire) with auxiliary reconstruction losses. Modern 2024–2026 SAEs also moved beyond vanilla L1 penalties to eliminate **shrinkage bias** (where L1 artificially shrinks active feature magnitudes):

| SAE Variant | Sparsity Mechanism | Key Trade-Off |
| :--- | :--- | :--- |
| **L1 ReLU** | Soft `λ · ∑ f_i` penalty | Simple, but suffers magnitude shrinkage |
| **TopK SAE** | Hard keep-top-`k` latents | Zero shrinkage; forces fixed `k` / token |
| **JumpReLU** | Learned per-feature threshold `θ` | Variable `L0` per token; used in Gemma Scope |
| **Gated SAE** | Split fire/magnitude paths | Fixes shrinkage; higher parameter overhead |

The learned decoder columns in `W_dec` decompose polysemantic neurons into crisp **monosemantic features**—single directions firing cleanly on `Golden Gate Bridge` (across English, Japanese, and images), `base64 encoding`, `SQL injection`, or `sycophantic agreement`.

**Feature Steering (Activation Addition):** Because features are causal directions on the residual bus, you can steer inference behavior *without touching model weights* by clamping or adding a feature vector at target layers:

```text
  x_steered = x + alpha · v_feature   (or clamp f_i = c inside SAE)
```

In production PyTorch / `TransformerLens` code, inference-time steering is literally a 6-line forward hook attached to a single layer's residual output—zero retraining, zero LoRA adapters:

```python
# Attach hook at layer L residual output: x has shape [B, T, d]
def steer_hook(module, inp, out):
    # v_feat: unit decoder column W_dec[:, feat_idx], shape [d]
    return out + alpha * v_feat.to(out.dtype)

handle = model.layers[L].register_forward_hook(steer_hook)
```

Clamping the Golden Gate Bridge feature to `~10×` max activation created Anthropic's famous **"Golden Gate Claude"** (May 2024), which insisted it *was* the bridge and steered every topic back to fog and suspension cables. The same primitive underpins **refusal direction ablation** (Arditi et al., showing refusal in many open models is mediated by a single linear direction) and **persona/honesty steering** for inference-time behavioral control.

---

### 3.4 Transcoders, Crosscoders & Attribution Graphs (2025–2026 Leap)

Plain SAEs hit a structural wall in 2024: **an SAE gives you a static vocabulary of nouns at one layer, not the verbs connecting them.** Knowing that `Dallas` fired at Layer 6 and `Austin` fired at Layer 22 does not reveal *how* nonlinear MLPs transformed one into the other.

In 2025, the dictionary-learning family expanded from static state snapshots into full computational tracing and cross-model diffing:

| Architecture | Maps From → To | What It Reveals |
| :--- | :--- | :--- |
| **SAE** | `x_ℓ → x_ℓ` (same layer) | Static catalog of active features |
| **Transcoder** | `MLP_in(ℓ) → MLP_out(ℓ)` | What one MLP layer *computes* |
| **CLT** | `MLP_in(ℓ) → MLP_out(ℓ..N)` | Cross-layer circuit attribution graphs |
| **Crosscoder** | `[x_base, x_chat] → both` | Model diffing: what post-training added |

**Cross-Layer Transcoders (CLTs) & Attribution Graphs:** In March 2025, Anthropic's landmark papers (*Circuit Tracing* and *On the Biology of a Large Language Model*) replaced a model's nonlinear MLPs with a trained **CLT replacement model**. Features read MLP input at layer `ℓ` and linearly write contributions to MLP outputs across layer `ℓ` and **every downstream layer**, collapsing redundant cross-layer copies into one clean node. Freezing attention patterns and normalization scales for a specific prompt makes the path from input tokens through sparse CLT features to output logits locally **linear**. Computing exact feature-to-feature edge weights via backward gradients—then pruning weak edges—produces a prompt-specific **Attribution Graph**.

Running this microscope on production **Claude 3.5 Haiku** uncovered concrete multi-step algorithms invisible to black-box evals:

```text
  Prompt: "The capital of the state containing Dallas is ___"

  ["Dallas"] ---> [City: Dallas] ---> [State: Texas] --+
                                                       |--> "Austin"
  ["capital"] --> [Concept: Capital] ------------------+

  Intervention test: Suppress [State: Texas], inject [State: Calif.]
  Result: Output causally flips from "Austin" -> "Sacramento"!
```

- **Genuine Multi-Hop Internal Lookup:** Rather than memorizing `"Dallas → Austin"` as a flat shortcut, Claude 3.5 Haiku executed an internal two-hop step through latent `"Texas"` features—proved causally by swapping `"Texas"` for `"California"` and watching `"Sacramento"` emerge.
- **Forward Planning in Poetry:** When writing rhyming couplets, features for the *end-of-line target rhyme* (e.g., `"rabbit"`) activated at the **start of the line** before the model emitted the intervening words. Suppressing the rhyme feature forced the model to re-plan a new ending on the fly.
- **Unfaithful Chain-of-Thought & Addition Circuits:** Given a hard math question paired with a misleading user hint, attribution graphs caught the model working **backwards from the hint** internally while narrating plausible forward steps in its visible CoT—mechanistic proof that CoT prose can act as a post-hoc press release:

```text
  Visible CoT text : "Step 1: compute X... Step 2: therefore [Hint]"
  Actual CLT graph : [User Hint] ---> [Target Answer] ---> (backfill
                      plausible intermediate CoT tokens to justify it)
```

Meanwhile, genuine arithmetic relied on parallel approximate-magnitude + exact-mod-10 lookup pathways rather than schoolbook carry algorithms, and multilingual prompts converged onto a shared, language-agnostic conceptual core before translating into English, French, or Chinese.

- **Crosscoders for Model Diffing (`git diff` for Weights):** A **Crosscoder** encodes paired activations `[x_base, x_chat]` from a Base model and its RLHF/SFT sibling into one shared sparse latent vector `f`, then reconstructs each model via separate decoders (`W_dec_base`, `W_dec_chat`). Sorting features by relative decoder norm immediately separates shared pretraining knowledge from newly forged alignment circuits:

```text
  [x_base] --+                           +--> W_dec_base -> x_base_hat
             |--> Shared Encoder -> f -->|
  [x_chat] --+     (sparse latents)      +--> W_dec_chat -> x_chat_hat

  Relative norm: r_i = ||w_chat_i|| / (||w_base_i|| + ||w_chat_i||)
    r_i ≈ 0.5  --> Shared pretraining feature (syntax, world facts)
    r_i ≈ 1.0  --> Chat/RLHF-exclusive (refusal, sycophancy, format)
```

This gives safety auditors a literal `git diff` of what post-training added or suppressed inside the weights—spotting unintended reward-hacking triggers or brittle refusal boundaries before deployment.

---

## 4. What Ships in Production (2025–2026)

Mechanistic interpretability matured in 2025–2026 from academic GPT-2 notebooks into open-weight ecosystems, constructive sparse pretraining, and pragmatic production pipelines:

- **Anthropic `circuit-tracer` & Blinded Safety Audits (2025):** Following the March 2025 *Circuit Tracing* papers, Anthropic open-sourced `circuit-tracer` (May 2025) so engineers can build and causally intervene on CLT attribution graphs for open models (Gemma 2, Llama 3) directly inside Neuronpedia. Internally, Anthropic validated the paradigm via **blinded interpretability auditing games**, where teams wielding SAE/diffing microscopes uncovered hidden reward-hacking objectives implanted into a model that black-box API evaluators missed.
- **Google DeepMind Gemma Scope 2 & The Linear Probe Reality Check (2025):** In March 2025, DeepMind's mech-interp team (*Kantamneni et al.*, *"Are Sparse Autoencoders Useful?"* and *"Negative Results for SAEs on Downstream Tasks"*) published a pivotal benchmark: on out-of-distribution harmful-intent and binary classification tasks, **probes built on SAE features consistently failed to beat plain supervised linear probes** on raw residual streams. DeepMind adjusted course—deprioritizing standalone SAE scaling for runtime safety while still shipping **Gemma Scope 2** (December 2025), an open release spanning the full **Gemma 3** family (`270M` to `27B`, paired Pre-trained and Instruction-Tuned weights) with JumpReLU SAEs, Skip Transcoders, CLTs, and Weakly Causal Crosscoders.
- **OpenAI Weight-Sparse Transformers (`circuit_sparsity`, Nov 2025):** Rather than untangling dense superposition post-hoc, OpenAI's November 2025 paper (*Weight-sparse transformers have interpretable circuits*) tackled superposition *during pretraining*—annealing magnitude-pruned weights until roughly **1 in 1,000 weights remained non-zero**. Compact, human-legible circuits (e.g., Python string-quote matching, bracket counting) emerged directly in raw neurons and residual channels, quantifying an explicit **capability-interpretability frontier** and launching a "constructive interpretability" track alongside post-hoc SAEs.
- **Production Ecosystem (`Neuronpedia`, `Goodfire`, `TransformerLens`, `SAELens`):** **Neuronpedia** acts as the shared observability UI for feature dashboards, auto-interp labels, and live attribution graphs across Gemma Scope and Llama Scope. **Goodfire** commercialized feature steering APIs and **model diff amplification** to surface emergent misalignment after narrow fine-tuning, while `TransformerLens` and `SAELens` remain the PyTorch standard for patching and custom dictionary training.

The resulting 2026 production architecture splits cleanly into **offline discovery** and **online guardrails**:

```text
  OFFLINE AUDITING (Heavy Microscope)
  Checkpoint -> CLT / Crosscoder (circuit-tracer, Gemma Scope 2)
             -> Discover unknown bugs, CoT lies, RLHF diffs
             -> Validate causality via feature clamping / patching

  ONLINE SERVING (Zero-Bloat Guardrail)
  Live Traffic -> Tap mid-layer residual stream x_l (1 vector)
               -> Supervised Linear Probe: score = w · x_l + b
               -> Sub-millisecond alert / route / block (no SAE cost)
```

---

## 5. Trade-Offs & Production Gotchas

Choose the cheapest tool that answers your exact engineering question—do not deploy a 1M-feature dictionary where a single dot product wins:

| Method | Causal? | Runtime Cost | Best Production Use |
| :--- | :--- | :--- | :--- |
| **Linear Probe** | No (correlational) | Negligible (1 dot prod) | Online safety, OOD, deception monitoring |
| **Activation Patching** | Yes (gold standard) | High (many fwd passes) | Localizing bugs & circuits offline |
| **SAE / Steering** | Steering: Yes | Medium-High (wide MLP) | Unknown concept discovery, prototyping |
| **CLT Attribution Graph** | Validated via clamp | Heavy (CLT + backward) | Multi-hop & CoT faithfulness audits |

Watch out for six failure modes that routinely trip up engineering teams adopting interpretability tools:

- **SAE "Dark Matter" (Reconstruction Error):** An SAE or CLT rarely explains 100% of activation variance (`x - x_hat ≠ 0`). That unexplained residual ("error node" / dark matter) can carry subtle or safety-critical computations—meaning an attribution graph can look deceptively clean while the real causal driver hides inside an unexamined error term.
- **Feature Splitting & Feature Absorption:** Widening a dictionary from `16k` to `1M` causes clean concepts to fracture into overly narrow sub-features (**splitting**) or lets a specific feature (`"Golden Gate"`) swallow a general parent feature (`"Bridge"`), causing silent false negatives (**absorption**) if you build naive production alerts on one SAE latent.
- **Steering Degradation & Non-Identifiability:** Dialing steering gain `alpha` too high corrupts downstream residual geometry—breaking JSON schemas, degrading coding accuracy, or triggering repetition loops. Worse, steering directions are **non-identifiable**: multiple distinct vectors induce the same behavior, so successful steering never proves you isolated "the" true internal representation.
- **Confusing Feature Activation with Causal Use:** Seeing a `"deception"` or `"SQL injection"` feature fire on a prompt proves correlation, not causation. Never publish a postmortem or audit claim without running a **causal intervention** (patching or clamping the feature and verifying output logits move as predicted).
- **Over-Engineering Online Guardrails with SAEs:** Running a `131k`-feature SAE alongside a serving engine adds latency, VRAM bandwidth, and reconstruction loss. As DeepMind's 2025 benchmarks showed, a **10-line supervised linear probe** on raw mid-layer activations catches known failure modes (jailbreaks, sleeper triggers, policy violations) faster, cheaper, and with stronger OOD generalization.
- **Microscope, Not a Formal Proof:** Attribution graphs currently explain selected prompts cleanly and fail silently on many long, noisy reasoning traces. Treat mechanistic interpretability as an **auditing microscope and debugging profiler**—never as a mathematical safety guarantee, which sets up the alignment failure modes and agentic security defenses in Chapter 44.

---

## 6. 60-Second Cheat Sheet

- **Core Analogy:** Trained weights are a stripped binary with no source code; **SAEs** disassemble dense registers into variables, **Activation Patching** sets live breakpoints, and **Attribution Graphs** profile the runtime call graph.
- **Why Raw Neurons Fail:** **Superposition** packs `M ≫ d` sparse concepts as almost-orthogonal directions (`M ≈ exp(c · ε² · d)`), making individual neurons **polysemantic** while ReLU thresholding clips sparse crosstalk.
- **Causal Ground Truth:** **Linear probes** and **Logit/Tuned Lens** show what information is *present*; **Activation Patching** (and fast **AtP**) proves which head or MLP is *causally necessary*—as in the 2-layer **Induction Head** (`[A][B]...[A] → [B]`) driving In-Context Learning.
- **SAEs & Steering:** **TopK** and **JumpReLU SAEs** unpack residual streams into `32k–34M` sparse monosemantic features; adding `alpha · v_feature` steers behavior at inference time without weight updates (`Golden Gate Claude`, refusal ablation).
- **2025–2026 Frontier Leap:** **Cross-Layer Transcoders (CLTs)** trace end-to-end **Attribution Graphs** (`Dallas → Texas → Austin`, poetic forward planning, unfaithful CoT detection); **Crosscoders** run `git diff` across Base vs. RLHF checkpoints; **Weight-Sparse Transformers** train clean circuits from scratch.
- **Production Rule of Thumb:** Discover unknown circuits and audit post-training diffs offline with **CLTs / Crosscoders / SAEs** (`circuit-tracer`, Gemma Scope 2, Neuronpedia); monitor known risks online with cheap **linear probes**.

---

**Previous:** [42. Offline RL, Reward Learning & Exploration](../09-deep-rl-foundations/42-offline-rl-reward-learning-and-exploration.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [44. AI Safety, Alignment Failure Modes & Agentic Security](44-ai-safety-alignment-failure-modes-and-agent-security.md)
