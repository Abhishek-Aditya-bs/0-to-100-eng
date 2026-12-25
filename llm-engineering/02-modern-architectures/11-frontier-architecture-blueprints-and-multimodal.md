[← LLM Engineering Index](../README.md) · Chapter 11 of 44 · Track: Modern Architectures

# 11. Frontier Architecture Blueprints (2026) & Multimodal Omni

> **Every 2026 frontier LLM—open or closed—is still GPT-2's decoder-only Transformer with eight architectural dials tuned for VRAM, KV cache, and FLOP efficiency. Master those eight dials plus the encoder-projector-codec interface, and you can read any model card or `config.json` in 60 seconds and predict its hardware footprint, latency profile, and multimodal blind spots before running a single benchmark.**

---

## 1. The Engineering Problem

Chapters 06 through 10 isolated one architectural knob at a time: GQA/MLA for KV-cache compression, RMSNorm and SwiGLU for stability and expressivity, MoE for decoupling knowledge from compute, sparse/hybrid attention for long context, and decoding/MTP for throughput.

In production, those knobs never ship in isolation. Every quarter a new frontier checkpoint drops with a dense model card—`397B-A17B`, `3:1 Gated DeltaNet`, `DSA top-2048`, `iRoPE`, `5:1 SWA`, `Thinker-Talker`. Without a unified blueprint, you either trust vendor hype or burn GPU-hours discovering too late that a model's KV cache explodes at 64k tokens or its vision pipeline cannot read 12pt text in an IDE screenshot.

At the same time, text-only LLMs hit a product wall. Real engineering workloads involve UI screenshots, architecture diagrams, PDF tables, live screen shares, and real-time voice conversations. Naively bolting modalities onto a text model breaks in three predictable ways:

- **Visual token explosion:** High-resolution screenshots and 1 fps video flood the context window and KV cache with tens of thousands of tokens.
- **Resolution & aspect-ratio destruction:** Squashing a `1920×1080` screen into a fixed `336×336` ViT grid erases small text, chart ticks, and UI buttons before the LLM ever sees them.
- **Cascaded voice latency:** Chaining `VAD → ASR → LLM → TTS` stacks 1–2 seconds of lag, drops vocal tone and emotion, and turns natural user interruptions (barge-in) into a brittle state-machine nightmare.

This capstone synthesizes Track 02 into two practical superpowers: reading any 2026 frontier blueprint on sight, and understanding how modern **Multimodal & Omni** models ingest and generate pixels, video, and full-duplex speech natively.

---

## 2. The Mental Model in One Picture

A decoder-only Transformer only speaks one wire format: a sequence of vectors in `R^(d_model)`. Every 2026 Omni model maps text, images, video, and audio into that same residual stream, runs one unified sparse/hybrid backbone, and fans out to modality-appropriate output heads:

```text
  TEXT                IMAGE / VIDEO             LIVE AUDIO IN
  "Fix this UI bug"   1920x1080 / frames        24kHz PCM stream
       |                     |                         |
       v                     v                         v
  BPE Tokenizer       NaViT / SigLIP ViT        Streaming Audio Enc
  + Embed Table       + 2x2 Pixel-Shuffle       or Neural Codec
  (128k-256k vocab)   + MLP Projector           (e.g., 12.5-25 Hz)
       |                     |                         |
       +---------------------+-------------------------+
                             |
                             v  interleaved vectors in R^(d_model)
  +----------------------------------------------------------------+
  |  2026 FRONTIER BACKBONE (L blocks, M-RoPE / iRoPE positions)   |
  |  * Norm:   Pre/Peri-RMSNorm + QK-Norm (no bias, no dropout)    |
  |  * Mixers: GQA / MLA + Sparse (DSA) or Hybrid (DeltaNet / SWA) |
  |  * FFN:    Fine-Grained MoE (top-k + shared) in FP8 / MXFP4    |
  +----------------------------------------------------------------+
         |                         |                        |
         v                         v                        v
  LM Head + MTP             Discrete Visual          Streaming Talker
  (text + free draft        Tokens / Diff Head       (multi-codebook
   for spec decode)         (native image out)        audio -> PCM)
```

Read the diagram from the middle out. The backbone is modality-agnostic: once pixels and waveforms become `d_model`-dimensional vectors, self-attention (or linear recurrence) mixes across text, vision, and speech with zero special cross-attention wiring.

---

## 3. How It Actually Works

### 3.1 The 8 Architectural Dials (2019 → 2023 → 2026)

Almost every "new architecture" announced in 2025–2026 is the exact same decoder-only skeleton with one or two of these eight dials turned further toward bytes-and-FLOPs efficiency:

| Dial | GPT-2 (2019) | Llama Era (2023–24) | Frontier (2025–26) |
| :--- | :--- | :--- | :--- |
| **1. Norm** | Pre-LayerNorm + bias | Pre-RMSNorm, no bias | Pre/Peri-RMSNorm + **QK-Norm** |
| **2. Positions** | Learned abs (`T=1k`) | 1D **RoPE** + scaling | **M-RoPE**, YaRN, **iRoPE/NoPE** |
| **3. Attn / KV** | MHA (`g = h`) | **GQA** (`g = 4–8`) | **MLA** latent or **5:1 SWA** |
| **4. Hybrid** | All-dense | Dense (or 1:1 SWA) | **3:1 DeltaNet**, Mamba-2, **DSA** |
| **5. FFN / MoE** | Dense GELU (`4d`) | Dense SwiGLU (`2.7d`) | **Fine-grained MoE** (3–10% act) |
| **6. Vocab** | 50k tied + dropout | 32k–128k untied | **128k–256k** + modal specials |
| **7. Objective** | Next token (`t+1`) | Next token (`t+1`) | **MTP** (`t+1..t+k`) + free draft |
| **8. Precision** | FP32 / FP16 | BF16 | **Native FP8** train / **MXFP4** |

Three cross-cutting shifts explain why these eight dials locked into place across labs:

- **Architecture became systems engineering:** QK-Norm stabilizes trillion-parameter MoE runs without logit soft-capping overhead; Peri-LN (sandwiching each sublayer with pre- and post-RMSNorm) keeps residual norms bounded in deep dense models; native FP8 pretraining and MXFP4 MoE serving double effective memory bandwidth.
- **MoE active ratios keep collapsing:** At fixed serving FLOPs, total stored knowledge jumped nearly 10× in two years while active parameter share dropped toward 3–5%:

```text
  Active / Total Parameter Ratio (lower = sparser MoE)
  ---------------------------------------------------------------
  Mixtral 8x7B    (2023) | ############################  ~28.0%
  Qwen3-235B-A22B (2025) | #########                      ~9.4%
  GLM-4.5 355B    (2025) | #########                      ~9.0%
  DeepSeek-V3.2   (2025) | #####                          ~5.4%
  Llama 4 Mav.    (2025) | ####                           ~4.3%
  Qwen3.5-397B    (2026) | ####                           ~4.3%
  Kimi K2 1T      (2025) | ###                            ~3.2%
```

- **MTP pays twice:** Adding one or two Multi-Token Prediction heads (`t+2, t+3`) densifies the training gradient on every forward pass and doubles as a built-in speculative-decoding drafter at inference—yielding `1.5–2×` faster decode on structured code and JSON (Chapter 10).

### 3.2 Reading Any 2026 `config.json` in 60 Seconds

When a new open-weight model hits Hugging Face, open `config.json` before reading the blog post. Here is a representative 2026 MoE + MLA config (DeepSeek-V3/V3.2-shaped):

```text
{
  "hidden_size": 7168,          "num_hidden_layers": 61,
  "num_attention_heads": 128,   "kv_lora_rank": 512,
  "qk_rope_head_dim": 64,       "n_routed_experts": 256,
  "num_experts_per_tok": 8,     "n_shared_experts": 1,
  "vocab_size": 129280,         "num_nextn_predict_layers": 1,
  "quantization_config": { "quant_method": "fp8" }
}
```

Four back-of-the-envelope checks immediately predict its production behavior:

1. **VRAM floor (`Weights`):** Multiply `N_total` by bytes per parameter (`BF16 ≈ 2B`, `FP8 ≈ 1B`, `MXFP4 ≈ 0.5B`). A `671B` model in native FP8 needs `≈ 671 GB` strictly for weights—minimum one `8× H200` or `8× B200` node before KV cache.
2. **Decode speed (`N_active`):** Autoregressive decode is HBM-bandwidth-bound on active weights (`≈ 2 × N_active` FLOPs and `N_active × bytes` memory reads per token). A `397B-A17B` MoE decodes near `17B`-dense speed, provided your cluster fits all `397B` weights and All-to-All dispatch stays balanced (Chapter 08).
3. **KV cache per token (`Attn / Hybrid`):** Check `num_key_value_heads` (GQA), `kv_lora_rank` (MLA), and `layer_types` (SWA / linear hybrid):

```text
  GQA KV bytes/tok = 2 * L_global * n_kv * d_k * bytes
  MLA KV bytes/tok = L * (kv_lora_rank + qk_rope_head_dim) * bytes
  Hybrid / SWA     = local/linear layers cap state at O(1)/token
```

4. **Worked 60-second audit (Cluster MoE vs. Single-GPU Dense at 128k):**

```text
  1) DeepSeek-V3.2 (671B-685B / 37B, L=61, MLA 512+64, FP8 1B):
     Weights: ~685 GB (8x H200/B200) | Decode: ~37B active
     KV/tok : 61 * 576 * 1B = 35.1 KB -> 128k ctx = ~4.5 GB!

  2) Gemma 3 27B (27B dense, L=62, 16 KV, d_k=128, 5:1 SWA, BF16):
     Weights: ~54 GB BF16 / ~27 GB FP8 (1x 80GB GPU)
     Global : 10 layers * 2 * 16 * 128 * 2B = 81.9 KB/tok
     Local  : 52 layers capped at W=1024 -> ~0.44 GB fixed ceiling
     128k KV: ~10.5 GB global + ~0.44 GB local = ~10.9 GB total
              (vs. ~65 GB if all 62 layers were global GQA!)
```

In under a minute, without launching vLLM, you know both models' GPU count, single-stream decode tier, and exact 128k concurrency ceiling.

### 3.3 Vision Pipelines: Late Fusion, Native Resolution & Early Fusion

How does a raw RGB image become vectors in `R^(d_model)`? The dominant vision pipeline has three lean stages:

1. **Patchify & Vision Encoder (ViT / SigLIP / NaViT):** Slice an `H × W` image into `P × P` non-overlapping squares (`P = 14` or `16`). Flatten each patch (`14×14×3 = 588` floats), linearly project to `d_v` (e.g., `1152` for SigLIP-SO400M), add 2D positions, and run a ViT encoder.
2. **Spatial Downsampler & MLP Projector:** Adjacent patches carry redundant texture. Modern VLMs apply a **2×2 spatial merge** (also called **pixel-shuffle** or space-to-depth) that concatenates 4 neighboring patch vectors and projects them via a 2-layer MLP into **1** LLM token—a free `4×` token discount. That projector is tiny: for `d_v = 1280` (`4 × 1280 = 5120` merged) projecting into `d_model = 3584`, the 2-layer MLP is only `≈ 45M` parameters (`< 1%` of a 7B model), which is why simple MLP+merge beat complex Flamingo cross-attention and Q-Former resamplers.
3. **Residual Stream Injection:** Projected vectors are spliced straight into `inputs_embeds` between `[<img>]` delimiters. They **never pass through the vocabulary embedding table**: having no discrete vocab IDs is why late-fusion VLMs can *understand* images but cannot *generate* them.

Why did the simplest adapter win over more elaborate cross-modal architectures?

| Vision Adapter | New Params | Fusion Mechanism | 2026 Status |
| :--- | :--- | :--- | :--- |
| **MLP + 2×2 Merge** | ~10–50M (<1%) | Full LLM self-attn | **Default** |
| **Gated Cross-Attn** | ~Billions | Inserted KV layers | Legacy (Llama 3.2) |
| **Query Resampler** | ~100–200M | Fixed `k` queries | Video cap niche |

Keeping visual features as ordinary sequence tokens preserves 100% of your serving stack—PagedAttention, FlashAttention, prefix caching, and MLA work untouched.

**Why dynamic resolution matters for engineering workloads.** Squashing a `1920×1080` IDE screenshot into a legacy fixed `336×336` ViT forces `≈ 80×45` original pixels into a single patch. A 12pt character (`~16 px` tall) is physically erased—no LLM reasoning can recover text the encoder destroyed. Two modern designs fix this:

- **Dynamic Tiling (AnyRes / InternVL / Gemma 3 Pan & Scan):** Keep a fixed-resolution ViT (`336²`, `448²`, or `896²`), slice wide or high-res inputs into matching aspect-ratio tiles, encode each tile independently, and prepend a downscaled global thumbnail for layout context.
- **Native Dynamic Resolution (NaViT / Qwen-VL + M-RoPE):** Train the ViT with **2D-RoPE** and sequence packing to ingest arbitrary aspect ratios with zero tile seams. With `14×14` patches plus `2×2` pixel-shuffle, every `28×28` pixel block costs one LLM token:

```text
  DYNAMIC TILING (AnyRes)          NATIVE RESOLUTION (NaViT)
  +-------+-------+                +-------------------------+
  | tile1 | tile2 | + [thumb]      | 69 x 39 = 2,691 patches |
  +-------+-------+  (global)      | single grid, zero seams |
  | tile3 | tile4 |  seams cut     | exact aspect ratio kept |
  +-------+-------+  wide tables   +-------------------------+

  1920 x 1080 IDE screenshot token budget comparison
  -----------------------------------------------------------------
  1. Fixed 336x336 (LLaVA-1.5)  :  576 tok  (12pt code unreadable)
  2. AnyRes 4x336^2 + thumb     : 2880 tok  (readable; tile seams)
  3. Native 28px cells (Qwen-VL): 1932x1092 -> (69 x 39) = 2691 tok
```

Inside the Transformer, **M-RoPE** (Multimodal RoPE) splits rotary dimensions into `(temporal, height, width)` slices: text tokens receive identical `(t, t, t)` coordinates (collapsing cleanly to 1D RoPE), image patches hold fixed `t` while varying `(h, w)`, and video frames advance `t` across timestamps so spatial and temporal locality survive inside one flat token stream.

Why does every production VLM API expose `max_pixels` or `detail: low|high` knobs? Run the 128k context-window arithmetic once and you will never forget it:

```text
  128k context window budget under native 28px visual tokens
  -----------------------------------------------------------------
  1x 1080p IDE screenshot     :    ~2,691 tokens (~47 fills 128k)
  100-page dense PDF @ 2k px  :  ~500,000 tokens (4x over 128k!)
  1 min video @ 1 fps (60 fr) :  ~161,000 raw -> 15k-60k downscaled
  1 min speech (25 tok/sec)   :    ~1,500 tokens (cheap vs. video!)
```

Audio is remarkably cheap per minute; raw video is brutal. That asymmetry is why production video stacks combine aggressive frame downscaling, temporal `2×` frame pooling, and keyframe deduplication before pixels ever hit prefill.

**Early-Fusion Native Multimodal & Unified Image Generation.** Late-fusion VLMs bolt a ViT onto a finished text checkpoint via staged training (projector warmup → joint multimodal pretraining with `20–30%` pure text replay so coding/math do not regress). **Early-fusion native models** (Llama 4, Qwen3.5, Gemini) pretrain text, images, and video jointly from step zero so cross-modal representations form in layer 0. To unlock **image output**, frontier unified models either extend the discrete next-token vocabulary with VQ/FSQ image codes (Chameleon-style) or couple the autoregressive Transformer's hidden states to a diffusion/flow-matching image decoder (GPT-4o / Gemini native image generation, covered in Chapter 38).

### 3.4 Audio & Real-Time Full-Duplex Voice

Real-time voice exposes the steepest latency cliff between 2023 stitched pipelines and 2026 Omni architectures:

```text
  LEGACY CASCADE (1.0 - 1.8s lag; strips tone, breaks on barge-in)
  [Mic] -> VAD(400ms) -> ASR(300ms) -> LLM(400ms) -> TTS(300ms)

  NATIVE OMNI / THINKER-TALKER (~200 - 350ms; full-duplex barge-in)
  [Mic] -> Audio Enc/Codec -> [ Thinker LLM ] -> text / tool calls
                                    | (live hidden states + text)
                                    v
                              [ Talker Module ] -> codec -> [Spkr]
```

- **Neural Audio Codecs (Moshi / Mimi):** Raw 24 kHz PCM is 24,000 samples/sec—unusable for sequence attention. Streaming neural codecs like Kyutai's **Mimi** compress 24 kHz audio into `12.5 Hz` multi-codebook RVQ tokens (`1.1 kbps`, 80ms frame hops). **Moshi** runs two parallel audio streams (user in + assistant out) plus an internal text "inner monologue" inside one temporal Transformer—achieving `160ms` theoretical / `~200ms` practical full-duplex latency on a single L4 GPU, natively handling overlaps, sighs, and interruptions.
- **Thinker-Talker Architecture (Qwen2.5-Omni / Qwen3-Omni):** Forcing one LM head to emit both text reasoning and acoustic codec tokens causes modality interference that hurts coding and math. Qwen splits cognition from speech inside one jointly trained Omni model: the **Thinker** (an MoE LLM ingesting text, video, and AuT audio via Time-aligned M-RoPE) generates text and live hidden states, while the **Talker** (a dedicated streaming MoE + MTP audio head) consumes those hidden states on the fly to emit multi-codebook speech tokens into a fast waveform decoder—hitting `~234ms` first-packet audio latency with full prosody and clean text tool-calling.

| Voice Architecture | Typical TTFA | Prosody / Barge-In | Tool-Call Hygiene |
| :--- | :--- | :--- | :--- |
| **Cascaded Pipeline** | 1.0–1.8 s | Lost / brittle VAD | High (clean text) |
| **Codec LM (Moshi)** | ~200 ms | Native full-duplex | Weak (small 7B) |
| **Thinker-Talker** | ~234 ms | Native + streaming | High (Thinker txt) |
| **Realtime APIs*** | 300–500 ms | Native full-duplex | Native tool events |

`*` Commercial native voice APIs (GPT-4o Realtime, Gemini Live) include WebRTC/network round-trip overhead inside end-to-end TTFA.

---

## 4. What Ships in Production (2025–2026)

### 4.1 Verified Open-Weight Frontier Blueprints

Every row below reflects verified public specifications from 2025–2026 releases. Each lab optimizes a distinct point on the VRAM, KV-cache, and long-context trade-off curve:

| Model (2025–26) | Scale (Tot / Act) | Attention & Hybrid | Key Signature |
| :--- | :--- | :--- | :--- |
| **DeepSeek-V3.2** | 671–685B / 37B | MLA + **DSA** (top-2048) | 256+1 MoE, MTP, FP8 |
| **Qwen3-235B** | 235B / 22B | GQA (64Q/4KV) + QK-N | 128+0 MoE, YaRN 262k |
| **Qwen3.5** | 397B / 17B | **3:1 Gated DeltaNet** | 512+1 MoE, native VL |
| **Llama 4 Scout** | 109B / 17B | **iRoPE** (3 chunk:1 NoPE) | 16E, early VL, 10M* |
| **Llama 4 Mav.** | 400B / 17B | **iRoPE** (3 chunk:1 NoPE) | 128+1E, early VL, 1M |
| **Kimi K2** | 1T / 32B | **MLA** (64 heads) | 384+1 MoE, MuonClip |
| **Gemma 3 27B** | 27B dense | **5:1 SWA** (`W=1024`) | Peri-LN, QK-N, SigLIP |
| **GLM-4.5 / 5** | 355B/32B→745B | GQA→**MLA+DSA** (GLM-5) | Deep 92L+, shared+MTP |
| **Nemotron-H** | 8B–56B+ | **Mamba-2** (~92%) + Attn | SSM-heavy, tiny KV |

`*` Llama 4 Scout's 10M context relies on NoPE extrapolation beyond its pretraining length; benchmark retrieval accuracy on your own workload before designing around multi-million-token prompts.

**How each blueprint solves its target bottleneck:**
- **DeepSeek-V3.2:** Pairs compressed MLA latents with **DeepSeek Sparse Attention (DSA)**—an FP8 "lightning indexer" scores all past keys and executes exact attention strictly over the top `2,048` tokens, turning `O(T²)` long-context cost into `O(T · k)`.
- **Qwen3-235B → Qwen3.5 (397B-A17B):** Evolves from clean dense-attention GQA + QK-Norm (no shared expert) to a `3:1` **Gated DeltaNet** linear-attention hybrid with `512+1` ultra-sparse experts (`top-10`) and native early-fusion M-RoPE multimodality.
- **Llama 4 Scout & Maverick:** Alternates 3 chunked-attention RoPE layers (`chunk=8192`) with 1 global **NoPE** layer using logarithmic attention temperature scaling—plus early-fusion MetaCLIP vision from step zero.
- **Kimi K2:** Scales the DeepSeek MLA + shared-expert skeleton to `1T` total / `32B` active (`384+1` experts, `160k` vocab) across `15.5T` tokens with zero loss spikes via the **MuonClip** optimizer (Chapter 13).
- **Gemma 3 27B:** The single-GPU archetype—Peri-LN, QK-Norm, `5:1` SWA (`W=1024`), dual RoPE bases (`10k` local / `1M` global), and a `400M` SigLIP vision encoder (`896²` + Pan & Scan).
- **GLM-4.5 / GLM-5 & Nemotron-H:** GLM bets on depth-over-width (`92` layers at `355B/32B`, scaling to `~745B` with DSA/MLA + MTP in GLM-5); NVIDIA's Nemotron-H swaps ~92% of attention for linear-time **Mamba-2** SSM blocks, leaving ~8% global attention anchors (extended with LatentMoE + MTP in Nemotron 3).
- **Closed Frontier (GPT-4o/5, Claude, Gemini 2.5/3):** Internals stay private, though Google disclosed Gemini 2.5 is a sparse MoE Transformer, and OpenAI's open-weight `gpt-oss-120b` (`117B/5.1B`, 128E, alternating `SWA-128` + dense, learned attention sinks, native MXFP4) confirms closed labs run the exact same toolbox.

### 4.2 Multimodal & Omni Shipping Stacks

- **Vision-Language (Docs, Code UI, Video):** `Qwen3-VL` / `Qwen3.5` (native resolution + Interleaved M-RoPE), `Gemma 3` (`896²` SigLIP + Pan & Scan), `Llama 4` (early-fusion ViT), and `InternVL3.5` (`448²` tiles + pixel-shuffle).
- **Native Voice & Omni:** `Qwen3-Omni` (MoE Thinker-Talker + AuT encoder + MTP, ~234ms), Kyutai `Moshi` (`Mimi` 12.5 Hz codec, ~200ms full-duplex), `GPT-4o Realtime`, and `Gemini Live` (~300–500ms network TTFA).

---

## 5. Trade-Offs & Production Gotchas

### 5.1 Comparing the Three Multimodal Paradigms

| Dimension | Late-Fusion Adapter | Early-Fusion Native | Unified Omni |
| :--- | :--- | :--- | :--- |
| **Wiring** | ViT + MLP → text LLM | Joint pretrain step 0 | Shared core + audio/img out |
| **Training Cost** | Cheap (reuses LLM) | Massive (from scratch) | Highest (multi-modal codecs) |
| **Outputs** | Text only | Text (or hybrid head) | Text + Speech + Image |
| **Best Use Case** | OCR, charts, UI agents | Deep doc/video QA | Voice agents, live copilot |

### 5.2 Five Production Gotchas That Bite Teams

- **Visual token explosion on high-res screenshots and video:** One `1080p` screenshot burns `≈ 2,691` native tokens. One minute of `1 fps` video (`60` frames) explodes to **15,000–60,000+ tokens** even after aggressive per-frame downscaling (and `> 160k` raw). Always enforce `max_pixels`, cap video sampling (`0.5–1 fps` for UI, scene-change keyframes for slides), and meter visual tokens explicitly in cost and latency budgets.
- **Aspect-ratio distortion & tile seams killing OCR / UI agents:** Fixed square resizing erases small fonts; dynamic tiling fixes resolution but slices wide tables or clickable buttons across independent tile seams. Contrastively trained CLIP encoders also suffer "CLIP-blindness" (missing left/right orientation or exact counts). For dense 100-page PDFs, a dedicated OCR + layout parser feeding text often still beats raw VLM page-image stuffing on both cost and exact-number accuracy.
- **Cross-modal KV-cache pressure & prefill spikes:** Every image patch and audio frame occupies a real KV-cache slot in the LLM. A 20-screenshot multi-turn debugging session pushes `> 50k` visual tokens into KV memory, triggering prefix evictions and multi-second prefill TTFT spikes. Favor MLA or hybrid-attention backbones (DeepSeek/Qwen3.5/Gemma 3) for heavy multimodal chat, and prune or summarize stale image turns out of conversation history.
- **Voice turn-taking, VAD vs. native full-duplex:** External VAD + ASR cascades misfire on background noise, clip users mid-pause, and introduce 1–2s awkward silence. Native full-duplex models (Thinker-Talker / Moshi) hit ~200–300ms barge-in and preserve emotion—but complicate deterministic tool-calling, PII redaction, and audit logging unless your architecture taps the Thinker's parallel text stream for guardrails.
- **Text-only regression & architecture ≠ destiny:** Joint multimodal training without `20–30%` pure text replay silently degrades coding and reasoning. And Llama 4's lukewarm real-world reception next to DeepSeek-V3 and Qwen3 proves a humbling truth: once the eight architectural dials are sensible, **pretraining data quality, mid-training mix, and post-training RL decide who wins.**

---

## 6. 60-Second Cheat Sheet

- **One skeleton, eight dials:** Modern frontier LLMs = GPT-2 + Pre/Peri-RMSNorm + QK-Norm + M-RoPE/iRoPE + MLA/SWA/Linear Hybrid + Fine-Grained MoE (3–10% active) + 128k–256k untied vocab + MTP + FP8/MXFP4.
- **The 60-second `config.json` audit:** `N_total × bytes` = VRAM floor; `N_active` = decode speed; `L_global × KV_per_tok` = long-context memory; `num_nextn_predict_layers` = free speculative draft.
- **How LLMs see:** Pixels → ViT (`SigLIP`/`NaViT`) → `2×2` pixel-shuffle + MLP (`<1%` params) → spliced into `inputs_embeds`. Native resolution (`(H/28) × (W/28)` tokens + M-RoPE) beats fixed crops and avoids tile seams.
- **How Omni models speak:** Replace `VAD → ASR → LLM → TTS` (1–2s lag) with neural audio codecs (`Mimi` 12.5 Hz) or **Thinker-Talker** streaming (`Qwen3-Omni`, ~234ms) for ~200–300ms full-duplex barge-in with tone intact.
- **Multimodal cost rule:** Vision and audio tokens are real KV-cache citizens—budget `~2.7k` tokens per `1080p` screen and `15k–60k` tokens per minute of `1 fps` video.
- **Bridge to Track 03:** Track 02 gave you the machine's blueprints. Track 03 fills it with intelligence—starting in Chapter 12 with pretraining corpora, mid-training, and synthetic data flywheels.

---

**Previous:** [10. Decoding, Sampling & Structured Outputs](10-decoding-sampling-and-structured-outputs.md) | **Index:** [LLM Engineering](../README.md) | **Next:** [12. Pretraining Data, Mid-Training & Synthetic Flywheels](../03-pretraining-and-finetuning/12-pretraining-data-midtraining-and-synthetic-data.md)
