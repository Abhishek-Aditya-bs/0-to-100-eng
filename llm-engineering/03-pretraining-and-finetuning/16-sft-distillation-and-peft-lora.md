[← LLM Engineering Index](../README.md) · Chapter 16 of 44 · Track: Pretraining & Fine-Tuning

# 16. SFT, On-Policy Distillation & PEFT (LoRA / QLoRA)

> **Think of LoRA as a hot-swappable git diff patch (`0.1%–2%` size) layered onto a frozen read-only base binary, and On-Policy Distillation as live pair-programming code review on the junior's own PR instead of just making them read senior code.**

---

## 1. The Engineering Problem

In Chapter 15, we compressed model weights down to 8- and 4-bit codecs so serving wouldn't drown in HBM bandwidth. Before a model ever hits production quantization, though, raw pretraining leaves you with an awkward artifact: a fluent, encyclopedia-grade **document completer** that refuses to act like an assistant.

Ask a raw base model `"Explain TCP slow start"` and it happily continues with `"2. Explain BGP route flapping. 3. Compare QUIC and HTTP/3"` because internet exam sheets look like that. It has no concept of user turns, tool schemas, or when to stop generating.

Fixing this in production hits **three compounding engineering walls**:

- **The Behavior Wall (SFT):** How do you convert next-token continuation into reliable instruction-following, JSON tool calls, and clean stop signals without corrupting pretrained knowledge?
- **The Intelligence-vs.-Latency Wall (Distillation):** Frontier 235B–671B reasoning models are too slow and expensive for high-QPS endpoints. How do you compress that reasoning into a 7B–32B student without the student collapsing the first time it deviates from a teacher script?
- **The Memory & Multi-Tenancy Wall (PEFT):** Mixed-precision AdamW costs **16 bytes per trainable parameter** (`~1.12 TB` for a 70B model before activations), and full fine-tuning produces a separate 140 GB monolith for every customer or domain task.

Modern post-training solves all three by combining **assistant-masked SFT**, **on-policy reverse-KL distillation**, and **all-linear LoRA / QLoRA** adapters served over a single shared base weight binary.

---

## 2. The Mental Model in One Picture

Every concept in this chapter fits into two side-by-side systems loops: **how you adapt weights cheaply** (LoRA) and **how you transfer frontier intelligence without exposure bias** (On-Policy Distillation):

```text
  (A) LoRA: HOT-SWAPPABLE GIT DIFF ON A FROZEN BASE BINARY
  ====================================================================
                  x  (input activation, dim d_in)
                  |
        +---------+---------------------+
        |                               |
        v                               v
  +------------------+          +-------------------+
  | W_0 (d_outxd_in) |          |  A (r x d_in)     |  A ~ N(0, s^2)
  |  FROZEN (BF16 or |          |  trainable (BF16) |  compress -> r
  |  4-bit NF4 base) |          +---------+---------+
  +--------+---------+                    |
           |                              v
           |                    +-------------------+
           |                    |  B (d_out x r)    |  B=0 at step 0
           |                    |  trainable (BF16) |  (identity init)
           |                    +---------+---------+
           |                              |  scale by (alpha / r)
           v                              v
         W_0 * x  --------> (+) <---- (alpha/r) * B(A*x)
                             |
                             v
                       output h (dim d_out)

  (B) OFF-POLICY SFT DISTILLATION vs. ON-POLICY DISTILLATION
  ====================================================================
  OFF-POLICY (read senior code):
    Prompt -> [Teacher 671B] -> static trace -> Student CE loss
    Bug: exposure bias! Student drifts off-script at inference time.

  ON-POLICY (live PR review on student's own code):
    Prompt -> [Student 8B] -> student rollout y_1..y_T
                                     |
                                     v (same prefix y_<t)
              [Teacher 671B] grades every token via Reverse-KL:
                KL( p_student(.|y_<t) || p_teacher(.|y_<t) )
    Win: dense per-token signal + on-policy error recovery!
```

Mapping post-training primitives to backend systems engineering clarifies every design trade-off immediately:

| ML Primitive | Backend Systems Equivalent |
| :--- | :--- |
| **Chat template** | Wire protocol framing (delimited message envelopes) |
| **Loss masking** | Read-only request headers; assert only on response body |
| **On-Policy Distillation** | Live pair review on the junior's PR vs. reading docs |
| **LoRA adapter (`A, B`)** | Per-tenant config overlay (`~30 MB`) on one base binary |

---

## 3. How It Actually Works

### 3.1 SFT: Chat Templates, Loss Masking & Data Regimes

Mechanically, Supervised Fine-Tuning uses the exact same next-token cross-entropy loss as pretraining. The entire craft lives in **serialization**, **loss masking**, and **data curation**.

**Chat templates as a strict wire protocol.** A Transformer only sees a flat 1D token stream. Chat templates serialize system prompts, tool schemas, user turns, and assistant replies using dedicated **special tokens** (single vocabulary IDs like ChatML's `<|im_start|>` / `<|im_end|>` or Llama 3's `<|start_header_id|>` / `<|eot_id|>`):

```text
  <|im_start|>system
  You have access to tools: [get_order_status].<|im_end|>
  <|im_start|>user
  Where is order 9021?<|im_end|>
  <|im_start|>assistant
  <tool_call>{"name":"get_order","args":{"id":9021}}</tool_call>
  <|im_end|>
```

Special tokens cannot be spoofed by plain user text typing `"Assistant:"`, and `<|im_end|>` gives the model a crisp, trainable **stop signal**—fixing the base model's tendency to ramble forever.

**Assistant-only loss masking.** During the forward pass, causal attention still reads the entire sequence (the assistant must attend to system instructions, user queries, and tool outputs). For the **loss calculation**, however, you set target labels on every non-assistant token to PyTorch's `ignore_index = -100`:

```text
  Loss_SFT = -(1 / R) * sum_{t=1..T} m_t * log p(x_t | x_<t)

  Input   | <|im_start|> user ... <|im_end|> <|im_start|> asst
  Label   |    -100      -100 ...    -100       -100      -100
  --------+-----------------------------------------------------
  Input   |  The   capital   is   Paris   .   <|im_end|>
  Label   |  The   capital   is   Paris   .   <|im_end|>  <-- MUST
                                                              KEEP!
  m_t = 0 for system, user, tool_response tokens (label = -100)
  m_t = 1 for assistant tokens + closing <|im_end|> (count = R)
```

Masking prompt tokens matters for three concrete reasons:
- **Zero wasted capacity:** The user supplies the prompt at runtime; backpropagating into user turns teaches the model to hallucinate follow-up user messages (`User: Thanks! Now also...`).
- **Balanced gradient weight:** A 4,000-token RAG prompt paired with a 20-token JSON answer gives the answer `0.5%` of the unmasked loss, versus `100%` when masked and normalized by `R`.
- **Clean tool-use boundaries:** In multi-turn agent trajectories, tool outputs come from external APIs, never the model—masking them prevents the LLM from learning to fabricate fake API responses.

**LIMA vs. Modern Large-Scale SFT.** In 2023, **LIMA** achieved strong chat quality with just 1,000 hand-curated pairs, popularizing the *Superficial Alignment Hypothesis*: pretraining installs knowledge, while SFT merely surfaces an assistant persona. That rule still holds for tone and formatting, where 1k–10k pristine examples beat 500k noisy ones.

For **hard procedural skills**—multi-step math, repository-scale coding, tool orchestration, and long Chain-of-Thought (CoT)—2025–2026 pipelines shifted back to **curated scale**. Open recipes like Ai2's **Tülu 3** (`~940k` curated + persona-synthetic examples) and **DeepSeek-R1's cold-start SFT** (thousands of human-vetted long-CoT traces applied *before* RLVR to eliminate language mixing and unreadable formatting) proved that SFT is also a vital cold-start compiler for reasoning habits.

**Catastrophic forgetting & data replay.** Pushing gradients aggressively on a narrow SFT slice (e.g., SQL generation only) shifts shared representations and erodes general instruction-following, safety refusals, and coding fluency. Production pipelines mitigate this by mixing **5%–20% general replay data** (broad chat, safety, and diverse tasks) into every domain SFT batch, keeping learning rates conservative, and using LoRA's implicit low-rank regularization.

---

### 3.2 Knowledge Distillation: Off-Policy, White-Box Logits & On-Policy

In 2025–2026, **knowledge distillation** replaced "train small models from scratch with heavy RL" as the primary way frontier capability reaches production latency budgets. Three distinct tiers exist, trading simplicity against signal richness and distribution alignment:

**1. Black-Box / Sequence-Level SFT Distillation (Off-Policy).**
Sample verified responses from a frontier teacher (e.g., DeepSeek-R1 671B), filter with unit tests or math checkers, and run standard assistant-masked SFT on a smaller student (e.g., Qwen-32B).
- **Strengths:** Dirt cheap, needs zero teacher weights or logits, and works across **different model families and tokenizers** (e.g., DeepSeek → Llama).
- **Fatal flaw (Exposure Bias):** The student only ever conditions on pristine *teacher* prefixes. At inference time, one slightly clumsy student token pushes the sequence off the teacher's manifold, causing compounding errors across long reasoning traces.

**2. White-Box Logit Distillation (Off-Policy Soft Targets).**
Run both teacher and student over the same token sequence and minimize KL divergence between their full next-token probability distributions over vocabulary `V` (or a sparse top-k subset):

```text
  L_logit = (1/T) * sum_t KL( p_teacher(.|x_<t) || p_student(.|x_<t) )
```

Instead of one hot bit per position (`token 4182 = 1.0`), the student receives **up to `V×` denser supervision**—learning which runner-up tokens were almost right ("dark knowledge") and how uncertain the teacher is. The constraint: teacher and student must share the **exact same tokenizer**, and you need white-box access to teacher logits.

**3. On-Policy Distillation (The 2025–2026 Gold Standard).**
Introduced via Generalized Knowledge Distillation (**GKD**) and scaled to frontier post-training by **Qwen3** and **Thinking Machines Lab (Tinker)**, On-Policy Distillation kills exposure bias while preserving per-token logit density:

1. **Rollout on-policy:** Sample completions `y = (y_1, ..., y_T)` directly from the **student** given a batch of prompts.
2. **Teacher grades every token in parallel:** Feed each student trajectory through the frozen teacher in **one prefill pass** to obtain `p_teacher(. | x, y_<t)`—no slow autoregressive decoding from the giant teacher!
3. **Minimize Reverse-KL:** Update the student using per-token reverse-KL (`KL(p_student || p_teacher)`), or its policy-gradient equivalent where each student token gets a dense advantage `log p_teacher(y_t | y_<t) - log p_student(y_t | y_<t)`.

Why **reverse-KL** instead of forward-KL? Forward-KL (`teacher || student`) is *mean-seeking*: a small student tries to cover every mode of a huge teacher and smears probability mass across nonsense in between. Reverse-KL (`student || teacher`) is *mode-seeking*: it ruthlessly penalizes the student whenever it puts probability where the teacher puts near-zero mass, forcing the student to commit cleanly to one valid teacher-approved path.

Compare that to RLVR (GRPO): RLVR pays roughly **1 bit of outcome reward** at the end of a 4,000-token trace. On-Policy Distillation pays **full token-level feedback at every step of the student's own trajectory**—yielding on-policy error recovery at roughly **1/10th the compute** of RL.

| Distillation Mode | Rollout Source | Signal / Token | Exposure Bias |
| :--- | :--- | :--- | :--- |
| **Black-Box SFT** | Frozen teacher | 1 hard label | High (drifts) |
| **White-Box Logit** | Fixed corpus | Full / top-k `V` | Medium–High |
| **On-Policy R-KL** | Live student | Dense reverse-KL | Eliminated |

---

### 3.3 PEFT: LoRA, QLoRA, DoRA & Multi-Tenant Serving

**LoRA mechanics & exact-identity init.** Full fine-tuning updates a frozen pretrained matrix `W_0` (shape `d_out × d_in`) into `W_0 + ΔW`. LoRA constrains `ΔW` to a low-rank factorization of rank `r << min(d_out, d_in)`:

```text
  h = W_0 * x + (alpha / r) * B * (A * x)

  W_0 : d_out x d_in   (frozen; zero grads, zero Adam state)
  A   : r x d_in       (init: Gaussian N(0, sigma^2))
  B   : d_out x r      (init: exact 0 -> Delta_W = 0 at step 0!)
```

Two implementation details matter immediately:
- **Never materialize `B · A` during training.** Compute `z = A · x` (`O(r · d_in)`) then `B · z` (`O(d_out · r)`). Initializing `B = 0` and `A` random breaks symmetry while guaranteeing step 0 is bit-for-bit identical to the base model.
- **Scaling with `α / r` and `rsLoRA`.** Dividing by `r` keeps update magnitude stable as you sweep rank (`α = 2r` is the standard default). Past `r = 64`, `1 / r` damps updates too hard; flipping on **rsLoRA** (`α / sqrt(r)`, `use_rslora=True`) restores clean gradient scaling at high rank.

**Concrete parameter & VRAM math (8B vs. 70B).** On one `4096 × 4096` projection, full FT trains `16.78M` weights; rank-16 LoRA trains `16 × (4096 + 4096) = 131k` weights (**128× reduction**). Across all linear layers (`q/k/v/o` + `gate/up/down`) at `r = 16`, LoRA trains `~45M` params on an 8B model (`~0.55%`) and `~210M` on a 70B model (`~0.30%`):

| Footprint (Before Acts) | Full FT (BF16) | LoRA (BF16) | QLoRA (NF4) |
| :--- | :--- | :--- | :--- |
| **8B: Base Weights** | `16.0 GB` | `16.0 GB` frozen | `~4.2 GB` NF4 |
| **8B: Grads + Adam** | `112.0 GB` | `~0.7 GB` | `~0.7 GB` paged |
| **8B: Total VRAM** | **`~128 GB`** | **`~16.7 GB`** | **`~4.9 GB`** |
| **70B: Base Weights** | `140.0 GB` | `140.0 GB` frozen | `~36.4 GB` NF4 |
| **70B: Grads + Adam** | `980.0 GB` | `~3.4 GB` | `~3.4 GB` paged |
| **70B: Total VRAM** | **`~1.12 TB`** | **`~143.4 GB`** | **`~39.8 GB`** |

Read that bottom row as hardware: Full FT on 70B needs **~14× 80 GB H100s** just for optimizer state; BF16 LoRA fits on **2× 80 GB GPUs**; QLoRA fits on **1× 48 GB or 80 GB GPU**.

**Target modules, rank `r`, and *LoRA Without Regret*.** Legacy 2021 tutorials only adapted attention (`q_proj`, `v_proj`). Modern benchmarks—culminating in Thinking Machines Lab's September 2025 *LoRA Without Regret* study—settled the rule: **apply LoRA to ALL linear layers (attention + MLP/FFN + MoE experts)**. Most model capacity resides in FFN blocks; all-linear LoRA at `r = 16` beats attention-only LoRA at `r = 256` with the same parameter budget.

Where does LoRA match full FT, and where does it lose?
- **Matches Full FT:** Standard SFT (`r = 16`–`64`), distillation, and RL/RLVR (**even `r = 1`–`8`** matches full FT in RL because outcome rewards carry only a few bits of information per episode!), while using **~67% of full-FT FLOPs**.
- **Full FT Wins:** Continued pretraining, brand-new languages, or massive multi-billion-token domain corpora where the true weight delta has high intrinsic rank (*LoRA Learns Less and Forgets Less*, Biderman et al., 2024).

**QLoRA & DoRA.** QLoRA stacks three orthogonal memory wins onto LoRA:
1. **4-bit NormalFloat (`NF4`):** Stores frozen `W_0` using 16 quantization levels spaced along the exact quantiles of a zero-mean Gaussian, matching pretrained weight distributions far better than uniform INT4.
2. **Double Quantization:** Quantizes the per-block FP32 quantization scales themselves to 8-bit floats, clawing back `~0.37 bits/param` (`~3 GB` saved at 70B).
3. **BF16 Compute + Paged Optimizers:** Dequantizes `W_0` blocks to BF16 on the fly for GEMMs, backprops only into BF16 `A, B`, and pages Adam states to CPU RAM during transient activation spikes so OOMs don't crash long runs.

**DoRA** (*Weight-Decomposed Low-Rank Adaptation*) refines vanilla LoRA by factoring each weight column into a learnable scalar magnitude `m` and a unit direction vector, applying the LoRA update strictly to the direction:

```text
  W_DoRA = m * (W_0 + (a/r)*B*A) / ||W_0 + (a/r)*B*A||_c
           ^    \_____________/     \_________________/
       magnitude  direction delta    per-column L2 norm
```

Decoupling magnitude and direction mirrors how full fine-tuning actually moves weights. DoRA consistently edges out plain LoRA at low ranks (`use_dora=True`), costs only `~5%–10%` extra training memory, and still folds cleanly into `W_0` at deploy time for zero inference overhead.

**Weight Merging vs. Multi-Tenant LoRA Serving.** Because the LoRA bypass is linear and parallel, you face a clean deployment choice:
- **Merge offline (`W = W_0 + (α/r) · B · A`):** Zero inference overhead—identical latency and kernels to the base model. Ideal for one high-QPS internal model.
- **Keep unmerged (Multi-LoRA serving):** Keep one frozen base binary in GPU VRAM and store 100+ tenant adapters (`~25–50 MB` each at 70B, `r = 16`) in a paged GPU/CPU pool. Custom **Punica** SGMV (Segmented Gather Matrix-Vector) kernels and **S-LoRA** unified paged memory execute a heterogeneous batch of different customer adapters in a single forward pass—cutting multi-tenant GPU bills by **60%–90%**:

```text
  MULTI-TENANT LoRA SERVING (1 GPU POOL, 100+ TENANT ADAPTERS)
  ====================================================================
     Req 1 (SQL)          Req 2 (Legal)         Req 3 (Support)
          |                     |                      |
          v                     v                      v
  +---------------------------------------------------------------+
  |   Shared Frozen Base W_0 (1 copy in VRAM, batched FP8 GEMM)   |
  +---------------------------------------------------------------+
          +                     +                      +
    [LoRA_SQL 32MB]      [LoRA_Legal 32MB]      [LoRA_Supp 32MB]
    \___________________________________________________________/
       Punica SGMV fused kernel + S-LoRA paged VRAM/CPU pool
```

---

## 4. What Ships in Production (2025–2026)

Every major open-weights release and fine-tuning stack in 2025–2026 validates these exact primitives:

- **DeepSeek-R1 Cold-Start SFT & 800k Distillation (Jan 2025):** Pure RL from a base model (*R1-Zero*) suffered from language mixing and erratic formatting; injecting a few thousand curated cold-start SFT traces stabilized RL immediately. Even more striking: distilling **800,000 verified R1 trajectories** via SFT into `Qwen2.5-32B` and `Llama-3.3-70B` decisively outperformed running direct RL from scratch on the smaller 32B model—proving that small models absorb reasoning far more reliably from a frontier teacher than from solo trial-and-error.
- **Qwen3 Strong-to-Weak Distillation (Apr 2025):** Alibaba trained its entire lightweight lineup (`0.6B`, `1.7B`, `4B`, `8B`, `14B` dense and `30B-A3B` MoE) from flagship teachers (`32B` / `235B-A22B`) in two phases: off-policy SFT to install `/think` and `/no_think` mode-switching, followed by **on-policy logit distillation** on student rollouts. The pipeline beat direct RL while using **~1/10th the GPU hours**.
- **Thinking Machines Lab & Tinker (Sept–Oct 2025):** John Schulman's team published two practitioner blueprints that reset industry defaults. *LoRA Without Regret* proved all-linear LoRA + **10× higher LR** matches full FT across SFT and RL at ~67% FLOPs. *On-Policy Distillation* (shipped in the **Tinker** training API) showed LoRA students graded by per-token reverse-KL match RLVR reasoning gains at **~10× lower compute**—and rapidly recover general capabilities lost during narrow domain SFT.
- **Gemma 3 Sparse Logit Distillation (Mar 2025):** Transferring full 256k-vocab teacher logits across trillions of tokens saturates memory bandwidth. Google DeepMind's Gemma 3 (`1B`–`27B`) instead **samples 256 teacher logits per token** weighted by probability, zeroes the rest, renormalizes, and matches via cross-entropy—powering pretraining, instruction post-training, and even 5,000-step Quantization-Aware Training (QAT).
- **The Production Tooling Stack (Unsloth, Axolotl, vLLM):** For single-GPU QLoRA/LoRA, **Unsloth** replaces vanilla PyTorch autograd with hand-written Triton kernels (fused SwiGLU, QK-RoPE, and manual LoRA backward passes) for **2×–5× speedups** and **30%–80% lower VRAM**. For multi-GPU FSDP2/DeepSpeed pipelines, **Axolotl** integrates those fused kernels behind declarative YAML configs. At serving time, **vLLM** ships native Punica/S-LoRA multi-tenant serving with zero-downtime adapter hot-loading:

```bash
# Serve 1 frozen FP8 base + 16 hot VRAM / 64 paged CPU adapters
VLLM_ALLOW_RUNTIME_LORA_UPDATING=True \
vllm serve meta-llama/Llama-3.3-70B-Instruct \
  --quantization fp8 --tensor-parallel-size 2 \
  --enable-lora --max-loras 16 --max-cpu-loras 64 \
  --max-lora-rank 32

# Hot-load a new customer adapter with zero cluster restart
curl -X POST http://127.0.0.1:8000/v1/load_lora_adapter \
  -H "Content-Type: application/json" \
  -d '{"lora_name":"acme_v3","lora_path":"/nvme/acme_v3"}'
```

---

## 5. Trade-Offs & Production Gotchas

### The Senior SWE Decision Matrix

Before spinning up GPUs, climb the intervention ladder in strict cost-and-reversibility order:

| Technique | Best Use Case | Cost & Effort | Primary Limit |
| :--- | :--- | :--- | :--- |
| **Prompting** | Task framing, persona, quick evals | Minutes; zero GPUs | Fragile; burns prompt tokens every call |
| **RAG / Context** | Private, live, or auditable facts | Hours; index infra | Retrieval recall; cannot fix style/format |
| **LoRA SFT** | Rigid schemas, tone, tool latency, multi-tenant | 1 GPU, hours | Needs clean traces; poor for new bulk facts |
| **On-Policy Distill** | Compress 671B/235B smarts into 7B–32B | Teacher + student GPUs | Needs shared tokenizer & teacher logits |
| **RLVR (Ch. 18–20)** | Push past teacher on verifiable code/math | High compute; verifiers | Sparse reward; slow without SFT cold-start |

**The 2026 rule of thumb:** Put *facts* in RAG/context, put *format, latency, and tenant specialization* in LoRA SFT, use *On-Policy Distillation* to shrink frontier reasoning into cheap serving tiers, and reserve *RLVR* for capabilities where you have automated verifiers and want to surpass every available teacher.

### Five Production Gotchas That Burn Teams

- **Forgetting assistant-only loss masking:** Leaving user tokens unmasked is the number-one silent SFT bug. Training loss looks deceptively low (the model memorizes repeated boilerplate prompts), while at inference the model randomly generates fake `"User: ..."` follow-ups and ignores short assistant replies. Always inspect tokenized labels and verify prompt positions are `-100`.
- **Chat template & EOS token mismatch:** Training with `<|im_end|>` masked out by accident—or serving with a different Jinja template than training—strips the stop signal. Symptoms: the model either loops until `max_tokens` or regresses into base-model continuation. Treat `tokenizer.apply_chat_template()` as a versioned binary contract shared between trainer and vLLM.
- **Attaching LoRA only to `q_proj` and `v_proj`:** Copy-pasting 2021 PEFT snippets starves the MLP/FFN layers where most knowledge routing lives. Always set `target_modules="all-linear"` first; only then tune `r` (`16`–`64` for SFT, `4`–`16` for RL).
- **Using Full-FT learning rates on LoRA:** Running `1e-5` on a freshly initialized LoRA adapter barely moves weights, leading engineers to falsely conclude "LoRA underfits." Per *LoRA Without Regret*, LoRA's optimal LR sits **~10× higher** than full FT (`1e-4` to `3e-4` for SFT; `5e-5` to `1e-4` for RL).
- **Teaching brand-new facts via SFT (Hallucination Amplification):** Fine-tuning a model on factual Q&A pairs it never saw in pretraining rarely installs reliable memory—instead, it trains the model to *confidently guess* whenever it doesn't know an entity, spiking hallucination rates on out-of-domain queries. Pair domain SFT with 5%–20% general replay data, and serve dynamic facts via retrieval.

---

## 6. 60-Second Cheat Sheet

- **SFT hygiene beats magic hyperparameters:** Match chat templates identically across train and serve, mask every non-assistant token with `ignore_index = -100`, include the closing EOS token in the loss, and mix 5%–20% replay data to prevent catastrophic forgetting.
- **LIMA vs. modern scale:** 1k–10k pristine pairs nail persona and formatting; hard coding, tool-use, and reasoning cold-start require curated scale (`100k`–`900k` verified traces).
- **Why On-Policy Distillation won 2025–2026:** Off-policy SFT distillation suffers exposure bias; RLVR suffers sparse 1-bit outcome rewards. Having the **student roll out its own tokens** and grading every token with **teacher reverse-KL** delivers dense per-token guidance + on-policy recovery at **~1/10th RL compute** (Qwen3, Tinker).
- **LoRA Without Regret defaults:** Freeze `W_0`, target **`all-linear`** (attention + MLP/MoE), initialize `A ~ N(0, σ²)` and `B = 0`, set `α = 2r` (use `rsLoRA` above `r = 64`), and scale LR **~10× higher** than full FT.
- **Memory & serving leverage:** QLoRA (`NF4` + double quant + paged Adam) cuts 70B fine-tuning from `~1.12 TB` to `~40 GB` (one GPU). Merge adapters offline for zero latency, or keep them separate in **vLLM multi-LoRA** (Punica SGMV + S-LoRA paging) to host 100+ tenants on one frozen base binary.
- **Senior SWE one-liner:** *Use RAG for facts, all-linear LoRA (`10×` LR) for behavior and multi-tenant economics, and On-Policy Reverse-KL Distillation to pack frontier reasoning into production 7B–32B footprints.*

---

**Previous:** [15. Post-Training Quantization (AWQ, GPTQ, FP8/FP4)](15-post-training-quantization.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [17. Distributed Training at Scale (ZeRO, FSDP2, Checkpointing)](17-distributed-training-at-scale.md)
